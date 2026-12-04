# Kuro Cloudflare R2 Watch-Party Worker

Control-plane Cloudflare Worker for Kuro's direct-to-R2 Watch Party streaming extension.
Large video uploads (`PUT`) and Media3 playback (`GET` / HTTP `Range`) flow **directly between Android and Cloudflare R2** via short-lived AWS SigV4 presigned URLs — media bytes never pass through the Worker.

## Prerequisites
- Cloudflare account with R2 enabled
- `wrangler` CLI authenticated (`npx wrangler login`)
- Least-privilege GCP service account JSON key for Firebase project `gen-lang-client-0844384853` with `Cloud Datastore Viewer` (`roles/datastore.viewer`)

## 1. Create Private R2 Bucket & Safety-Net Lifecycle Rules
```bash
wrangler r2 bucket create kuro-watchparty-media

# Safety net: expire any leftover room media after 1 day
wrangler r2 bucket lifecycle add kuro-watchparty-media \
  --id "expire-room-media-1d" \
  --prefix "rooms/" \
  --expire-days 1

# Safety net: abort abandoned multipart uploads after 1 day (instead of 7-day default)
wrangler r2 bucket lifecycle add kuro-watchparty-media \
  --id "abort-incomplete-uploads-1d" \
  --prefix "rooms/" \
  --abort-multipart-days 1
```
Keep `r2.dev` public access and public Custom Domains **disabled** on `kuro-watchparty-media`.

## 2. Create Bucket-Scoped R2 S3 API Token
In Cloudflare Dashboard → **R2** → **Manage R2 API Tokens**:
- Permission: **Object Read & Write**
- Bucket scope: `kuro-watchparty-media` only

## 3. Configure Encrypted Worker Secrets & Deploy
```bash
cd cloudflare-worker
npm install
npx wrangler secret put R2_ACCOUNT_ID
npx wrangler secret put R2_ACCESS_KEY_ID
npx wrangler secret put R2_SECRET_ACCESS_KEY
npx wrangler secret put FIREBASE_SERVICE_ACCOUNT_JSON
npm run deploy
```

## 4. Connect Kuro Android App
Open **Kuro → Settings → Studio & Sources → Cloudflare R2 Watch-Party Worker URL**, enter your deployed `https://kuro-r2-worker.<subdomain>.workers.dev` URL, and tap **Test Worker**.
