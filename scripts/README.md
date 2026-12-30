# Automatic release

The main push workflow runs tests and publishes both public GHCR images. Enable deployment only on a trusted main branch. Anyone who can edit the workflow or deployment scripts on main can control the server. Restrict repository write access and use a dedicated deployment key. The Ubuntu user needs Docker access, Bash, OpenSSL, curl, tar, flock, timeout and Compose supporting up --wait.

Configure repository secrets EC2_SSH_PRIVATE_KEY (the dedicated multiline private key) and EC2_KNOWN_HOSTS (verified stock99.duckdns.org host key line). Configure repository variable DEPLOY_ENABLED=true before pushing. The server must allow SSH from the runner. Never disable host checking. If the server allows only your laptop IP, use a trusted runner with approved egress.

Optional variables are STOCKFLOW_ADMIN_EMAIL (first boot only) and EC2_MONITORING (metrics by default, alerts, full or off). Review the memory and disk warnings in deployment/README.md before enabling full mode. Do not follow manual transfer instructions for this workflow. The runner sends only runtime files and metadata. The server generates private .env files on first launch. Never commit or print those files in CI.

The server refuses deployment while TaskBoard runs. A release pins both images by digest. Compose readiness and a local HTTPS check against the configured domain must pass. Failed activation attempts restore the last successful application configuration if available. Rollback cannot undo database changes. Keep database backups and backward-compatible migrations. A monitoring failure is reported separately after application promotion. No automated image or volume deletion is performed. Watch free disk before repeated releases.
