# Erethon Auth

Traefik checks /docs on erethon.de and erethon.net through this Bun service before stripping /docs for the existing Astro server. Login and logout are at /_auth/login and /_auth/logout on each host. Sessions are separate per host and expire after 12 hours or a pod restart. Keep one replica with this in-memory store.

The auth_docs.accounts view reads the latest player record by name and permits only explicit VIEWER, AUTHOR, EDITOR and ADMIN roles. Each request checks current eligibility and web_session_version. New accounts still need Hecate setup. No shared Hermes session secret is required.

On OVH, bootstrap.sh was run once against mc-dev PostgreSQL. Do not repeat it for updates. Run bash erethon-auth/deploy.sh from QuestsXL with the correct kubectl context to update the auth service and protect the existing erethon-docs ingress. Preserve its middleware annotation when redeploying docs. Never leave docs-strip enabled without docs-auth.

Run bun test erethon-auth/password.test.ts locally. After deployment verify anonymous requests for /docs/, deep links and assets redirect to login on both hosts. Check an authorized user can load pages and sign out.

## Account setup and docs updates

The setup link uses /_auth/setup and the mc-dev Hermes endpoints. Join the dev server, start setup, run /web confirm for your own request and set the password. Membership still requires an explicit docs role. Regular login works during Minecraft downtime.

OVH runs docs-sync every five minutes. It fetches DRE2N/erethon-docs master with the read-only erethon-docs-reader SSH secret and pinned GitHub host key. Keep this key when making the repo private. Only the fetch container mounts it. The build runs npm ci --legacy-peer-deps and npm run build, then switches /site/current to the completed release. Treat master as trusted deployment code. The old GitHub workflow is independent and still pushes its Docker image.

Reapply with kubectl -n erethon apply -f docs-sync.yaml. After the first successful build, use kubectl -n erethon patch deployment erethon-docs --type strategic --patch-file docs-runtime.patch.json. Verify with kubectl -n erethon exec deploy/erethon-docs -- readlink /site/current and compare with master. Inspect the latest docs-sync job logs for fetch and build failures.
