const MIN_R2_PART_SIZE = 5 * 1024 * 1024;       // 5 MiB (Cloudflare R2 minimum)
export const DEFAULT_R2_PART_SIZE = 8 * 1024 * 1024; // 8 MiB uniform chunk size
const MAX_R2_PART_SIZE = 5 * 1024 * 1024 * 1024; // 5 GiB (Cloudflare R2 maximum)
export const MAX_R2_PARTS = 10_000;

export interface MultipartLayout {
  partSizeBytes: number;
  totalParts: number;
}

/**
 * Computes a uniform part size that satisfies Cloudflare R2's strict equal-part-size rule:
 * all parts except the final part MUST have the exact same byte length (>= 5 MiB, <= 5 GiB, <= 10,000 parts).
 */
export function computeR2MultipartLayout(
  fileSizeBytes: number,
  preferredPartSizeBytes = DEFAULT_R2_PART_SIZE
): MultipartLayout {
  if (!Number.isFinite(fileSizeBytes) || fileSizeBytes <= 0) {
    throw new Error("File size must be a positive integer.");
  }
  const basePartSize = Math.max(MIN_R2_PART_SIZE, Math.min(preferredPartSizeBytes, MAX_R2_PART_SIZE));
  if (fileSizeBytes <= basePartSize) {
    return { partSizeBytes: basePartSize, totalParts: 1 };
  }

  const minRequiredForPartCap = Math.ceil(fileSizeBytes / MAX_R2_PARTS);
  const mib = 1024 * 1024;
  const roundedUpMiB = Math.ceil(minRequiredForPartCap / mib) * mib;
  const partSizeBytes = Math.max(basePartSize, roundedUpMiB);

  if (partSizeBytes > MAX_R2_PART_SIZE) {
    throw new Error("File exceeds Cloudflare R2 multipart maximum size.");
  }

  const totalParts = Math.ceil(fileSizeBytes / partSizeBytes);
  return { partSizeBytes, totalParts };
}

function toHex(bytes: ArrayBuffer | Uint8Array): string {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let out = "";
  for (let i = 0; i < arr.length; i++) {
    out += arr[i].toString(16).padStart(2, "0");
  }
  return out;
}

export function encodeRfc3986(str: string): string {
  return encodeURIComponent(str).replace(
    /[!'()*]/g,
    (c) => `%${c.charCodeAt(0).toString(16).toUpperCase()}`
  );
}

/**
 * Builds an AWS Signature Version 4 CanonicalQueryString:
 * 1. RFC 3986-encodes every parameter name and value.
 * 2. Sorts strictly by binary/UTF-8 code point order (uppercase 'X' = 0x58 BEFORE lowercase 'p' = 0x70 / 'u' = 0x75).
 *    NEVER use localeCompare(), which is case-insensitive and breaks multipart PUT signatures containing partNumber & uploadId.
 */
export function buildCanonicalQueryString(entries: Array<[string, string]>): string {
  const encoded: Array<[string, string]> = entries.map(([k, v]) => [encodeRfc3986(k), encodeRfc3986(v)]);
  encoded.sort((a, b) => {
    if (a[0] !== b[0]) return a[0] < b[0] ? -1 : 1;
    if (a[1] !== b[1]) return a[1] < b[1] ? -1 : 1;
    return 0;
  });
  return encoded.map(([k, v]) => `${k}=${v}`).join("&");
}

function encodeS3Path(path: string): string {
  return path
    .replace(/^\/+/, "")
    .split("/")
    .map((segment) => encodeRfc3986(segment))
    .join("/");
}

async function hmacSha256(key: ArrayBuffer | Uint8Array, message: string): Promise<Uint8Array> {
  const cryptoKey = await crypto.subtle.importKey(
    "raw",
    key,
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", cryptoKey, new TextEncoder().encode(message));
  return new Uint8Array(sig);
}

async function sha256Hex(message: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(message));
  return toHex(digest);
}

function formatAmzTimestamps(date: Date): { amzDate: string; dateStamp: string } {
  const iso = date.toISOString().replace(/[:-]|\.\d{3}/g, "");
  return {
    amzDate: iso,               // YYYYMMDDTHHMMSSZ
    dateStamp: iso.slice(0, 8), // YYYYMMDD
  };
}

export interface PresignR2Params {
  method: "GET" | "PUT" | "HEAD";
  accountId: string;
  bucketName: string;
  objectKey: string;
  accessKeyId: string;
  secretAccessKey: string;
  expiresInSeconds: number;
  queryParams?: Record<string, string>;
  now?: Date;
}

/**
 * Generates an AWS Signature Version 4 presigned URL targeting the Cloudflare R2 S3 API endpoint:
 * https://<ACCOUNT_ID>.r2.cloudflarestorage.com/<bucket>/<objectKey>
 *
 * Only the `host` header is signed (`X-Amz-SignedHeaders=host`), allowing Media3 ExoPlayer to issue
 * arbitrary HTTP `Range` requests on presigned GET URLs and OkHttp to stream PUT parts directly.
 */
export async function presignR2S3Url(params: PresignR2Params): Promise<string> {
  const accountId = params.accountId.trim();
  const bucketName = params.bucketName.trim();
  const objectKey = params.objectKey.trim().replace(/^\/+/, "");
  const accessKeyId = params.accessKeyId.trim();
  const secretAccessKey = params.secretAccessKey.trim();

  if (!accountId || !bucketName || !objectKey || !accessKeyId || !secretAccessKey) {
    throw new Error("Missing required R2 S3 signing parameters.");
  }

  const region = "auto";
  const service = "s3";
  const host = `${accountId}.r2.cloudflarestorage.com`;
  const canonicalUri = `/${encodeS3Path(`${bucketName}/${objectKey}`)}`;

  const clampedExpiry = Math.max(60, Math.min(Math.floor(params.expiresInSeconds), 604_800));
  const { amzDate, dateStamp } = formatAmzTimestamps(params.now ?? new Date());
  const credentialScope = `${dateStamp}/${region}/${service}/aws4_request`;

  const allQuery: Array<[string, string]> = [
    ["X-Amz-Algorithm", "AWS4-HMAC-SHA256"],
    ["X-Amz-Credential", `${accessKeyId}/${credentialScope}`],
    ["X-Amz-Date", amzDate],
    ["X-Amz-Expires", String(clampedExpiry)],
    ["X-Amz-SignedHeaders", "host"],
  ];

  if (params.queryParams) {
    for (const [k, v] of Object.entries(params.queryParams)) {
      allQuery.push([k, v]);
    }
  }

  const canonicalQueryString = buildCanonicalQueryString(allQuery);

  const canonicalHeaders = `host:${host}\n`;
  const canonicalRequest = [
    params.method,
    canonicalUri,
    canonicalQueryString,
    canonicalHeaders,
    "host",
    "UNSIGNED-PAYLOAD",
  ].join("\n");

  const stringToSign = [
    "AWS4-HMAC-SHA256",
    amzDate,
    credentialScope,
    await sha256Hex(canonicalRequest),
  ].join("\n");

  const kDate = await hmacSha256(new TextEncoder().encode(`AWS4${secretAccessKey}`), dateStamp);
  const kRegion = await hmacSha256(kDate, region);
  const kService = await hmacSha256(kRegion, service);
  const kSigning = await hmacSha256(kService, "aws4_request");
  const signature = toHex(await hmacSha256(kSigning, stringToSign));

  return `https://${host}${canonicalUri}?${canonicalQueryString}&X-Amz-Signature=${signature}`;
}
