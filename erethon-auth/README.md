# Erethon Auth

The login of erethon.de and erethon.net, a Bun service. Players type /web in the game and get a link and a code, both of which log them in once within 10 minutes. There is no sign-up: the Minecraft account is the account. The team can also use its Hermes password, which works while the Minecraft server is down. New passwords are set up in Hermes.

Logins last 30 days, are separate per host and are stored in the database, so restarts do not end them. /web logout in the game, and logging out of Hermes, ends all of them.

## Using it for another page

Add one of the middlewares from player-auth.yaml to the ingress of the page and read the player from the request headers. See [API.md](API.md).

## Docs

The middleware docs-auth protects /docs and /argus, the pages listed as internal in server.ts. It wants one of the roles VIEWER, AUTHOR, EDITOR or ADMIN and a login from the last 12 hours.

## Setup

bootstrap.sh was run once against mc-dev PostgreSQL. Do not repeat it. players.sql has to be run once as the owner of the database before the first deployment of this version, and can be repeated:

    kubectl -n mc-dev exec -i deploy/postgres -- sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d dev' < players.sql

Hecate needs `webLoginUrl: https://erethon.de/_auth` in the environment.yml of the Minecraft server. Without it /web says that there is no website.

Run bash erethon-auth/deploy.sh from QuestsXL with the correct kubectl context to update the service, its middlewares and the protection of the existing erethon-docs ingress. Preserve its middleware annotation when redeploying docs. Never leave docs-strip enabled without docs-auth.

## Tests

With an empty database, for example from `docker run --rm -e POSTGRES_PASSWORD=test -p 55439:5432 postgres:17`:

    AUTH_TEST_OWNER_URL=postgres://postgres:test@127.0.0.1:55439/postgres bun test erethon-auth

Without AUTH_TEST_OWNER_URL only the password test runs. After deployment verify that anonymous requests for /docs/, deep links and assets redirect to login on both hosts, and that a member of the team can load pages and sign out.

## Docs updates

OVH runs docs-sync every five minutes. It fetches DRE2N/erethon-docs master with the read-only erethon-docs-reader SSH secret and pinned GitHub host key. Keep this key when making the repo private. Only the fetch container mounts it. The build runs npm ci --legacy-peer-deps and npm run build, then switches /site/current to the completed release. Treat master as trusted deployment code. The old GitHub workflow is independent and still pushes its Docker image.

Reapply with kubectl -n erethon apply -f docs-sync.yaml. After the first successful build, use kubectl -n erethon patch deployment erethon-docs --type strategic --patch-file docs-runtime.patch.json. Verify with kubectl -n erethon exec deploy/erethon-docs -- readlink /site/current and compare with master. Inspect the latest docs-sync job logs for fetch and build failures.
