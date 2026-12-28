# Erethon Auth

The login of erethon.de and erethon.net, a Bun service. Players type /web in the game and get a link and a code, both of which log them in once within 10 minutes. There is no sign-up: the Minecraft account is the account. The team can also use its Hermes password, which works while the Minecraft server is down. New passwords are set up in Hermes. Hermes takes the codes from /web as well, but only from the team.

Logins last 30 days, are separate per host and are stored in the database, so restarts do not end them. /web logout in the game, and logging out of Hermes, ends all of them.

## Using it for another page

Add one of the middlewares from player-auth.yaml to the ingress of the page and read the player from the request headers. See [API.md](API.md).

## Pages for the team

The middleware docs-auth protects the pages listed as internal in server.ts. It wants one of the roles VIEWER, AUTHOR, EDITOR or ADMIN and a login from the last 12 hours.

## Setup

bootstrap.sh was run once against mc-dev PostgreSQL. Do not repeat it. players.sql has to be run once as the owner of the database before the first deployment of this version, and can be repeated:

    kubectl -n mc-dev exec -i deploy/postgres -- sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d dev' < players.sql

Hecate needs `webLoginUrl: https://erethon.de/_auth` in the environment.yml of the Minecraft server. Without it /web says that there is no website.

Run bash erethon-auth/deploy.sh from QuestsXL with the correct kubectl context to update the service, its middlewares and the redirect of the old docs.

## Tests

With an empty database, for example from `docker run --rm -e POSTGRES_PASSWORD=test -p 55439:5432 postgres:17`:

    AUTH_TEST_OWNER_URL=postgres://postgres:test@127.0.0.1:55439/postgres bun test erethon-auth

Without AUTH_TEST_OWNER_URL only the password test runs. After deployment verify that anonymous requests for /argus and /wiki redirect to login on both hosts, and that a member of the team can load pages and sign out.

## Docs

The docs are written and read in Hermes. docs-redirect.yaml sends the old addresses below /docs there.

The old site from DRE2N/erethon-docs is switched off: docs-sync is suspended and no address leads to erethon-docs, which can be scaled to 0. Its last build is still in the volume docs-releases. To bring it back, resume docs-sync, scale erethon-docs to 1 and give the ingress the middlewares docs-auth, docs-private and docs-strip again. Never use docs-strip without docs-auth.
