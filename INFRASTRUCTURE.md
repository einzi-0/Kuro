# Kuro infrastructure setup

This repository contains the Android client and a Cloudflare Worker that brokers short-lived R2 upload and playback URLs for Watch Parties.

## Architecture

- Android authenticates users with Firebase Authentication.
- Android sends Firebase ID tokens to the Cloudflare Worker.
- The Worker verifies Firebase ID tokens and checks Watch Room membership/host ownership in Firestore.
- Media bytes travel directly between Android and the private Cloudflare R2 bucket using short-lived presigned S3 multipart PUT and GET URLs. The Worker does not proxy media bytes.
- Hourly Worker cleanup enforces per-room retention; R2 lifecycle rules are a separate safety net.

## Cloudflare resources

| Resource | Value |
| --- | --- |
| R2 bucket | `kuro-watchparty-media` |
| Worker | `kuro-r2-worker` |
| Worker binding | `MEDIA_BUCKET` -> `kuro-watchparty-media` |
| Worker URL | `https://kuro-r2-worker.<your-workers-subdomain>.workers.dev` |
| Cron | Hourly, configured in `cloudflare-worker/wrangler.toml` |

Keep this R2 bucket private. Do not enable public `r2.dev` access or attach a public R2 custom domain. The Worker authorizes playback before issuing a short-lived signed GET URL.

## One-time Cloudflare setup

Install Node.js LTS, then:

```bash
cd cloudflare-worker
npm install
npx wrangler login
npx wrangler whoami
npx wrangler r2 bucket create kuro-watchparty-media
```

If the bucket already exists, do not create a duplicate. Confirm it belongs to the intended Cloudflare account.

In Cloudflare Dashboard -> R2 -> bucket -> Settings, configure lifecycle rules for prefix `rooms/`:
1. Expire objects after 1 day.
2. Abort incomplete multipart uploads after 1 day.

Confirm the dashboard supports both rules before relying on them. These are safety nets, not the primary retention mechanism.

Create an R2 API token with Object Read & Write permission scoped to this bucket only. Store its Access Key ID and Secret Access Key only as Worker secrets.

## Worker secrets and deployment

From `cloudflare-worker/`, run:

```bash
npx wrangler secret put R2_ACCOUNT_ID
npx wrangler secret put R2_ACCESS_KEY_ID
npx wrangler secret put R2_SECRET_ACCESS_KEY
npx wrangler secret put FIREBASE_SERVICE_ACCOUNT_JSON
npm run typecheck
npm test
npm run deploy
```

Set `FIREBASE_SERVICE_ACCOUNT_JSON` to the full JSON key of a dedicated service account for the Firebase project configured in `wrangler.toml`. Grant only the Firestore/Datastore read permission needed to read Watch Room documents. Do not commit the JSON key. Never place R2 credentials or the service-account private key in Android, Gradle config, GitHub variables, or committed files.

The Worker needs the R2 binding from `wrangler.toml` and all four secrets above. The Firebase project and named Firestore database IDs in `wrangler.toml` must match the actual Firebase project.

Smoke test after deployment:

```bash
curl -fsS https://kuro-r2-worker.<your-workers-subdomain>.workers.dev/v1/health
```

The public health endpoint confirms reachability only. It does not verify that secrets, Firestore access, or R2 operations are configured correctly.

## Firebase / Firestore

The current Worker config targets the project and named Firestore database declared in `cloudflare-worker/wrangler.toml`. Verify both in Firebase Console before deploying.

The service account needs read access to `rooms/{roomCode}`. It should not have project-admin, Firebase Auth-admin, or Firestore write permissions. The Worker verifies Firebase ID tokens itself.

To deploy Firestore rules, first verify the project and database target. From the repository root:

```bash
firebase login
firebase projects:list
firebase use <verified-project-id>
firebase deploy --only firestore:rules
```

Do not deploy rules until you have confirmed the selected Firebase project is the intended one.

## Android app configuration

In Kuro, open **Settings -> Studio & Sources -> Cloudflare R2 Watch-Party Worker URL**. Enter the Worker HTTPS URL, save it, and tap **Test Worker**. The app stores this URL locally. Use the HTTPS `workers.dev` URL unless you intentionally configure a custom domain.

The Android app must never contain an R2 account secret, R2 access key, R2 secret key, or Firebase service-account private key.

## GitHub Actions

`.github/workflows/cloudflare-worker.yml` runs Worker typechecking and tests for relevant changes. Pushes to `main` deploy the Worker after validation.

To enable automatic deployment:

1. Create a Cloudflare API token limited to the account and Worker deployment permissions Wrangler requires. Do not use the Global API Key.
2. In GitHub repository Settings -> Secrets and variables -> Actions, add `CLOUDFLARE_API_TOKEN` as a secret.
3. Configure the GitHub environment named `production`. Add required reviewers if you want a manual approval gate.
4. Keep the repository's default branch set to `main`.

The workflow installs dependencies from `cloudflare-worker/package.json`; commit a lockfile in a later dependency-maintenance pass to make installs fully reproducible.

## Local validation

```bash
cd cloudflare-worker
npm install
npm run typecheck
npm test
npx wrangler dev
```

The health route is `GET /v1/health`. All upload/playback routes require a valid Firebase ID token and appropriate Firestore room authorization.

## Operational checklist

- [ ] Private R2 bucket created in the intended Cloudflare account.
- [ ] Lifecycle expiration and incomplete multipart cleanup configured.
- [ ] Bucket-scoped Object Read & Write R2 credentials stored as Worker secrets.
- [ ] Dedicated Firestore read-only service-account JSON stored as a Worker secret.
- [ ] Firebase project ID and named Firestore database ID verified.
- [ ] Worker deployed and health endpoint returns `ok: true`.
- [ ] Android app configured with Worker HTTPS URL and health test succeeds.
- [ ] GitHub Actions secret and `production` environment configured.
- [ ] Worker CI passes on `main`.
- [ ] No credentials are committed to Git.
