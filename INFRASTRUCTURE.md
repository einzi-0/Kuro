# Kuro infrastructure setup

This repository contains the Android client and the Cloudflare Worker that brokers short-lived R2 upload and playback URLs for Watch Parties.

## Architecture

- Android app authenticates users with Firebase Authentication.
- Android sends Firebase ID tokens to the Cloudflare Worker.
- The Worker verifies Firebase ID tokens and checks Watch Room membership/host ownership in the configured Firestore database.
- Media bytes are transferred directly between Android and the private Cloudflare R2 bucket using short-lived, presigned S3 multipart PUT and GET URLs. The Worker does not proxy media bytes.
- The Worker runs scheduled cleanup. An R2 lifecycle rule provides a separate safety net for room objects and abandoned multipart uploads.

## Cloudflare resources

Create the following resources in the same Cloudflare account:

| Resource | Name / value |
| --- | --- |
| R2 bucket | `kuro-watchparty-media` |
| Worker | `kuro-r2-worker` |
| Worker binding | `MEDIA_BUCKET` -> `kuro-watchparty-media` |
| Worker route | `https://kuro-r2-worker.<your-workers-subdomain>.workers.dev` |
| Cron | Hourly, configured in `cloudflare-worker/wrangler.toml` |

Keep the R2 bucket private. Do not enable public `r2.dev` access or attach a public R2 custom domain to this bucket. Playback authorization is performed by the Worker before it issues a short-lived signed GET URL.

## One-time Cloudflare setup

Install Node.js (LTS) and run:

```bash
cd cloudflare-worker
npm ci
npx wrangler login
npx wrangler whoami
npx wrangler r2 bucket create kuro-watchparty-media
```

If the bucket already exists, do not create a duplicate. Confirm it is in the intended account.

Configure the bucket lifecycle rules in the Cloudflare dashboard (R2 -> bucket -> Settings -> Object lifecycle rules):

1. Prefix `rooms/`: expire objects after 1 day.
2. Prefix `rooms/`: abort incomplete multipart uploads after 1 day.

These are safety nets. The Worker enforces shorter per-room retention using object metadata and its hourly Cron cleanup. Confirm the lifecycle UI supports both rules for the account before relying on them.

Create an R2 API token scoped to this bucket only, with Object Read & Write permission. Use its Access Key ID and Secret Access Key only as Worker secrets. Never put them in the Android app, Git repository, build config, or GitHub Actions variables.

## Worker secrets

From `cloudflare-worker/`, set these encrypted secrets:

```bash
npx wrangler secret put R2_ACCOUNT_ID
npx wrangler secret put R2_ACCESS_KEY_ID
npx wrangler secret put R2_SECRET_ACCESS_KEY
npx wrangler secret put FIREBASE_SERVICE_ACCOUNT_JSON
```

`FIREBASE_SERVICE_ACCOUNT_JSON` must be the full JSON key for a dedicated service account belonging to the Firebase project configured in `wrangler.toml`. Grant it only the Firestore/Datastore read permission needed to read Watch Room documents (the existing Worker uses Firestore REST reads). Do not commit the service-account JSON. Prefer workload identity where supported; otherwise rotate the key periodically and restrict its IAM role.

The Worker must have:
- R2 binding `MEDIA_BUCKET` configured by `wrangler.toml`.
- `R2_ACCOUNT_ID`, `R2_ACCESS_KEY_ID`, and `R2_SECRET_ACCESS_KEY` secrets.
- `FIREBASE_SERVICE_ACCOUNT_JSON` secret.
- The Firestore database and project IDs in `wrangler.toml` matching the Firebase project.

Deploy and smoke-test:

```bash
npx wrangler deploy
curl -fsS https://kuro-r2-worker.<your-workers-subdomain>.workers.dev/v1/health
```

The health endpoint is intentionally public and does not validate credentials. It only confirms that the Worker is reachable.

## Firebase / Firestore requirements

The Worker config currently targets the Firebase project and named Firestore database declared in `cloudflare-worker/wrangler.toml`. Confirm both IDs are correct in Firebase Console before deployment.

The service account needs read access to Watch Room documents at `rooms/{roomCode}`. It should not have broad project-admin, Firebase Auth-admin, or Firestore write permissions. The Worker verifies Firebase ID tokens itself; it does not need permission to mint or manage user tokens.

Deploy Firestore rules from the repository root only after reviewing the target project/database:

```bash
firebase login
firebase projects:list
firebase use <verified-project-id>
firebase deploy --only firestore:rules
```

Do not assume the currently hard-coded project IDs are the intended production project without checking the Firebase console. The Firebase CLI database/rules target should be verified before deploying.

## Android app configuration

In Kuro, open **Settings -> Studio & Sources -> Cloudflare R2 Watch-Party Worker URL**. Enter the Worker HTTPS URL, save it, then use **Test Worker**. The app persists this URL locally. Use the HTTPS `workers.dev` URL unless you intentionally configure a custom domain.

The Android app should contain no R2 account secret, access key, secret key, or Firebase service-account private key.

## GitHub Actions

The workflow at `.github/workflows/cloudflare-worker.yml` runs Worker typechecking and unit tests for changes to `cloudflare-worker/`. Pushes to `main` deploy the Worker after validation.

To enable deployment:

1. In Cloudflare, create an API token limited to the account and Worker deployment permissions required by Wrangler. Avoid an unrestricted Global API Key.
2. In GitHub repository Settings -> Secrets and variables -> Actions, add repository/environment secret `CLOUDFLARE_API_TOKEN`.
3. Create or configure the GitHub environment named `production`. Add required reviewers if you want an approval gate.
4. Ensure `cloudflare-worker/package-lock.json` is committed. The workflow deliberately uses `npm ci`; regenerate it with `npm install --package-lock-only` from the Worker directory if absent or stale.

Do not add Cloudflare secrets to `wrangler.toml`, workflow YAML, or any committed `.env` file.

## Local validation

```bash
cd cloudflare-worker
npm ci
npm run typecheck
npm test
npx wrangler dev
```

The Worker health check is `GET /v1/health`. Authenticated routes require a valid Firebase ID token, an active Firestore Watch Room, and appropriate host/member authorization.

## Operational checklist

- [ ] Private R2 bucket created in the intended Cloudflare account.
- [ ] Lifecycle expiration and incomplete multipart cleanup rules configured.
- [ ] Bucket-scoped Object Read & Write R2 credentials stored as Worker secrets.
- [ ] Dedicated Firestore read-only service account JSON stored as Worker secret.
- [ ] Firebase project ID and named Firestore database ID verified.
- [ ] Worker deployed and `/v1/health` returns `ok: true`.
- [ ] Android app configured with the Worker HTTPS URL and health test succeeds.
- [ ] GitHub Actions secret and `production` environment configured.
- [ ] Worker CI passes on the default branch.
- [ ] No credentials are committed to Git.
