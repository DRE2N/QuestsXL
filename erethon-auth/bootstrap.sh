#!/bin/bash
set -euo pipefail
# One-time provisioning. Never print the generated credential.
pw=$(openssl rand -hex 32)
kubectl -n mc-dev exec -i deploy/postgres -- sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d dev' <<SQL
BEGIN;
CREATE ROLE erethon_auth LOGIN PASSWORD '$pw' CONNECTION LIMIT 15;
CREATE SCHEMA auth_docs;
CREATE VIEW auth_docs.accounts AS
SELECT player_id,last_known_name,web_password_hash,coalesce(web_session_version,0) AS version
FROM (SELECT DISTINCT ON (lower(last_known_name)) *
      FROM public.players ORDER BY lower(last_known_name),last_online DESC NULLS LAST,player_id) p
WHERE upper(trim(web_role)) IN ('VIEWER','AUTHOR','EDITOR','ADMIN')
AND length(web_password_hash)>0;
GRANT USAGE ON SCHEMA auth_docs TO erethon_auth;
GRANT SELECT ON auth_docs.accounts TO erethon_auth;
SET LOCAL ROLE erethon_auth;
SELECT count(*) FROM auth_docs.accounts;
COMMIT;
SQL
printf 'postgres://erethon_auth:%s@postgres.mc-dev.svc.cluster.local:5432/dev' "$pw" |
kubectl -n erethon create secret generic erethon-auth --from-file=AUTH_DATABASE_URL=/dev/stdin
