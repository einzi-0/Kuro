package com.example.data.s3

import com.example.data.model.StorageProfile
import java.net.URI
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class SignedS3Request(
    val url: String,
    val headers: Map<String, String>
)

/**
 * Pure-Kotlin AWS Signature Version 4 implementation for universal S3-compatible storage:
 * Cloudflare R2, AWS S3, DigitalOcean Spaces, Backblaze B2, Wasabi, MinIO, and Custom S3.
 *
 * Strictly follows AWS SigV4 canonicalization rules:
 * - RFC 3986 percent-encoding (uppercase hex)
 * - Canonical query parameters sorted by raw UTF-8 code-point order (name, then value)
 * - Unsigned payload hash (`UNSIGNED-PAYLOAD`) for streaming/multipart compatibility
 */
object S3SigV4Signer {

    private const val ALGORITHM = "AWS4-HMAC-SHA256"
    private const val SERVICE = "s3"
    private const val UNSIGNED_PAYLOAD = "UNSIGNED-PAYLOAD"

    fun validateEndpointUrl(rawUrl: String): Result<URI> {
        return runCatching {
            val trimmed = rawUrl.trim().trimEnd('/')
            require(trimmed.isNotEmpty()) { "Endpoint URL is required." }
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            require(host.isNotEmpty()) { "Endpoint URL must include a valid host." }
            val isLocalLan = host == "localhost" ||
                host == "127.0.0.1" ||
                host.startsWith("192.168.") ||
                host.startsWith("10.") ||
                host.endsWith(".local")
            require(scheme == "https" || (scheme == "http" && isLocalLan)) {
                "Only HTTPS endpoints are allowed (HTTP is permitted only for local LAN/MinIO)."
            }
            uri
        }
    }

    /**
     * Computes target URI (host, path) for either path-style (`https://endpoint/bucket/key`)
     * or virtual-hosted-style (`https://bucket.endpoint/key`).
     */
    fun buildTargetUrl(
        endpointUrl: String,
        bucketName: String,
        objectKey: String,
        pathStyle: Boolean
    ): Triple<String, String, String> {
        val uri = validateEndpointUrl(endpointUrl).getOrThrow()
        val scheme = uri.scheme.lowercase(Locale.US)
        val rawHost = uri.host.lowercase(Locale.US)
        val portSuffix = if (uri.port != -1 &&
            !((scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80))
        ) ":${uri.port}" else ""
        val cleanBucket = bucketName.trim().trim('/')
        val cleanKey = objectKey.trimStart('/')
        val basePath = uri.rawPath.orEmpty().trimEnd('/')

        return if (pathStyle || cleanBucket.isBlank()) {
            val hostHeader = "$rawHost$portSuffix"
            val segments = buildList {
                if (basePath.isNotEmpty()) {
                    basePath.split('/').filter { it.isNotEmpty() }.forEach { add(encodeUriSegment(it)) }
                }
                if (cleanBucket.isNotEmpty()) add(encodeUriSegment(cleanBucket))
                if (cleanKey.isNotEmpty()) {
                    cleanKey.split('/').forEach { add(encodeUriSegment(it)) }
                }
            }
            val canonicalPath = "/" + segments.joinToString("/")
            Triple("$scheme://$hostHeader", hostHeader, canonicalPath)
        } else {
            val hostHeader = "${cleanBucket}.${rawHost}$portSuffix"
            val segments = buildList {
                if (basePath.isNotEmpty()) {
                    basePath.split('/').filter { it.isNotEmpty() }.forEach { add(encodeUriSegment(it)) }
                }
                if (cleanKey.isNotEmpty()) {
                    cleanKey.split('/').forEach { add(encodeUriSegment(it)) }
                }
            }
            val canonicalPath = "/" + segments.joinToString("/")
            Triple("$scheme://$hostHeader", hostHeader, canonicalPath)
        }
    }

    /**
     * Generates SigV4 Authorization headers for direct S3 REST API calls
     * (`ListObjectsV2`, `InitiateMultipartUpload`, `CompleteMultipartUpload`, `AbortMultipartUpload`, `DeleteObject`).
     */
    fun signHeaders(
        method: String,
        profile: StorageProfile,
        objectKey: String = "",
        queryParams: Map<String, String> = emptyMap(),
        payloadBytes: ByteArray? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        nowUtcMs: Long = System.currentTimeMillis()
    ): SignedS3Request {
        val (origin, hostHeader, canonicalPath) = buildTargetUrl(
            endpointUrl = profile.endpointUrl,
            bucketName = profile.bucketName,
            objectKey = objectKey,
            pathStyle = profile.pathStyleEnabled
        )
        val region = profile.region.trim().ifBlank { "auto" }
        val (amzDate, dateStamp) = formatAmzTimestamps(nowUtcMs)
        val payloadHash = if (payloadBytes != null) sha256Hex(payloadBytes) else UNSIGNED_PAYLOAD

        val canonicalQuery = buildCanonicalQuery(queryParams)

        val headersToSign = linkedMapOf<String, String>()
        headersToSign["host"] = hostHeader
        headersToSign["x-amz-content-sha256"] = payloadHash
        headersToSign["x-amz-date"] = amzDate
        extraHeaders.forEach { (k, v) ->
            headersToSign[k.lowercase(Locale.US).trim()] = v.trim()
        }

        val sortedHeaders = headersToSign.entries.sortedBy { it.key }
        val canonicalHeaders = sortedHeaders.joinToString("\n") { "${it.key}:${it.value}" } + "\n"
        val signedHeadersStr = sortedHeaders.joinToString(";") { it.key }

        val canonicalRequest = buildString {
            append(method.uppercase(Locale.US)).append('\n')
            append(canonicalPath).append('\n')
            append(canonicalQuery).append('\n')
            append(canonicalHeaders).append('\n')
            append(signedHeadersStr).append('\n')
            append(payloadHash)
        }

        val credentialScope = "$dateStamp/$region/$SERVICE/aws4_request"
        val stringToSign = buildString {
            append(ALGORITHM).append('\n')
            append(amzDate).append('\n')
            append(credentialScope).append('\n')
            append(sha256Hex(canonicalRequest.toByteArray(Charsets.UTF_8)))
        }

        val signingKey = deriveSigningKey(profile.secretAccessKey.trim(), dateStamp, region, SERVICE)
        val signature = hmacSha256Hex(signingKey, stringToSign)
        val authHeader = "$ALGORITHM Credential=${profile.accessKeyId.trim()}/$credentialScope, SignedHeaders=$signedHeadersStr, Signature=$signature"

        val finalHeaders = linkedMapOf<String, String>()
        extraHeaders.forEach { (k, v) -> finalHeaders[k] = v }
        finalHeaders["x-amz-date"] = amzDate
        finalHeaders["x-amz-content-sha256"] = payloadHash
        finalHeaders["Authorization"] = authHeader

        val fullUrl = if (canonicalQuery.isEmpty()) "$origin$canonicalPath" else "$origin$canonicalPath?$canonicalQuery"
        return SignedS3Request(url = fullUrl, headers = finalHeaders)
    }

    /**
     * Generates a query-string SigV4 presigned URL for direct part PUT uploads or
     * expiring Watch-Party GET playback links without exposing secret keys.
     */
    fun presignUrl(
        method: String,
        profile: StorageProfile,
        objectKey: String,
        expiresSeconds: Int = 3600,
        queryParams: Map<String, String> = emptyMap(),
        nowUtcMs: Long = System.currentTimeMillis()
    ): String {
        val (origin, hostHeader, canonicalPath) = buildTargetUrl(
            endpointUrl = profile.endpointUrl,
            bucketName = profile.bucketName,
            objectKey = objectKey,
            pathStyle = profile.pathStyleEnabled
        )
        val region = profile.region.trim().ifBlank { "auto" }
        val (amzDate, dateStamp) = formatAmzTimestamps(nowUtcMs)
        val clampedExpiry = expiresSeconds.coerceIn(60, 604_800) // AWS max 7 days
        val credentialScope = "$dateStamp/$region/$SERVICE/aws4_request"

        val allParams = LinkedHashMap<String, String>(queryParams)
        allParams["X-Amz-Algorithm"] = ALGORITHM
        allParams["X-Amz-Credential"] = "${profile.accessKeyId.trim()}/$credentialScope"
        allParams["X-Amz-Date"] = amzDate
        allParams["X-Amz-Expires"] = clampedExpiry.toString()
        allParams["X-Amz-SignedHeaders"] = "host"

        val canonicalQuery = buildCanonicalQuery(allParams)
        val canonicalHeaders = "host:$hostHeader\n"

        val canonicalRequest = buildString {
            append(method.uppercase(Locale.US)).append('\n')
            append(canonicalPath).append('\n')
            append(canonicalQuery).append('\n')
            append(canonicalHeaders).append('\n')
            append("host").append('\n')
            append(UNSIGNED_PAYLOAD)
        }

        val stringToSign = buildString {
            append(ALGORITHM).append('\n')
            append(amzDate).append('\n')
            append(credentialScope).append('\n')
            append(sha256Hex(canonicalRequest.toByteArray(Charsets.UTF_8)))
        }

        val signingKey = deriveSigningKey(profile.secretAccessKey.trim(), dateStamp, region, SERVICE)
        val signature = hmacSha256Hex(signingKey, stringToSign)

        return "$origin$canonicalPath?$canonicalQuery&X-Amz-Signature=$signature"
    }

    /**
     * Builds the shareable Watch-Party / Player playback URL for an uploaded S3 object:
     * Uses the profile's optional Public/CDN Custom Domain if configured, otherwise mints an
     * expiring SigV4 presigned GET URL using `profile.presignedUrlExpiryHours`.
     */
    fun buildPlaybackUrl(
        profile: StorageProfile,
        objectKey: String,
        nowUtcMs: Long = System.currentTimeMillis()
    ): String {
        val cdn = profile.publicCdnBaseUrl.trim().trimEnd('/')
        if (cdn.startsWith("https://", ignoreCase = true)) {
            val encodedPath = objectKey.trimStart('/').split('/').joinToString("/") { encodeUriSegment(it) }
            return "$cdn/$encodedPath"
        }
        val ttlSeconds = (profile.presignedUrlExpiryHours.coerceIn(1, 168)) * 3600
        return presignUrl(
            method = "GET",
            profile = profile,
            objectKey = objectKey,
            expiresSeconds = ttlSeconds,
            nowUtcMs = nowUtcMs
        )
    }

    fun buildCanonicalQuery(params: Map<String, String>): String {
        if (params.isEmpty()) return ""
        return params.entries
            .map { (k, v) -> encodeUriSegment(k) to encodeUriSegment(v) }
            .sortedWith(compareBy<Pair<String, String>>({ it.first }, { it.second }))
            .joinToString("&") { (k, v) -> "$k=$v" }
    }

    fun encodeUriSegment(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            val isUnreserved = (c in 'A'.code..'Z'.code) ||
                (c in 'a'.code..'z'.code) ||
                (c in '0'.code..'9'.code) ||
                c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
            if (isUnreserved) {
                sb.append(c.toChar())
            } else {
                sb.append('%')
                sb.append(HEX_CHARS[c ushr 4])
                sb.append(HEX_CHARS[c and 0x0F])
            }
        }
        return sb.toString()
    }

    fun formatAmzTimestamps(nowUtcMs: Long): Pair<String, String> {
        val date = Date(nowUtcMs)
        val amzFmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return amzFmt.format(date) to dayFmt.format(date)
    }

    private fun deriveSigningKey(secretKey: String, dateStamp: String, region: String, service: String): ByteArray {
        val kDate = hmacSha256("AWS4$secretKey".toByteArray(Charsets.UTF_8), dateStamp)
        val kRegion = hmacSha256(kDate, region)
        val kService = hmacSha256(kRegion, service)
        return hmacSha256(kService, "aws4_request")
    }

    private fun hmacSha256(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
    }

    private fun hmacSha256Hex(key: ByteArray, data: String): String = bytesToHex(hmacSha256(key, data))

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return bytesToHex(digest)
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = LOWER_HEX[v ushr 4]
            out[i * 2 + 1] = LOWER_HEX[v and 0x0F]
        }
        return String(out)
    }

    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()
    private val LOWER_HEX = "0123456789abcdef".toCharArray()
}
