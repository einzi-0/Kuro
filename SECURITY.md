# Security Policy

## Reporting a vulnerability

Please do not report security vulnerabilities in public GitHub issues.

Use GitHub's **Report a vulnerability** feature on the repository's Security tab to send a private report. Include the affected version or commit, impact, reproduction steps, and any relevant logs or proof of concept.

Do not include live credentials, access tokens, Firebase service-account keys, R2 keys, private user data, or production room contents in a report.

## Scope and secrets

Security-sensitive components include:
- Firebase Authentication and Firestore room authorization.
- Cloudflare Worker authentication and authorization.
- R2 object access, presigned upload/download URLs, and retention cleanup.
- Watch Party chat/voice signaling and any end-to-end encryption implementation.

Never commit secrets. Revoke and rotate any credential accidentally exposed in repository history, even if the commit is later removed.
