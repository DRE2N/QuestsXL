-- Run once by the database owner, see README.md. Safe to run again.
BEGIN;
-- Hecate writes the codes from /web and creates the same table if it starts first.
CREATE TABLE IF NOT EXISTS public.web_logins (
  player_id UUID PRIMARY KEY,
  code_hash TEXT NOT NULL,
  expires_at TIMESTAMPTZ NOT NULL
);
CREATE SCHEMA IF NOT EXISTS auth_site;
CREATE TABLE IF NOT EXISTS auth_site.sessions (
  token_hash TEXT PRIMARY KEY,
  player_id UUID NOT NULL,
  version INT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  expires_at TIMESTAMPTZ NOT NULL
);
-- Without password hashes. auth_docs.accounts has those of the team only.
CREATE OR REPLACE VIEW auth_site.players AS
SELECT player_id, last_known_name AS name, coalesce(web_session_version, 0) AS version,
       upper(trim(coalesce(web_role, ''))) IN ('VIEWER', 'AUTHOR', 'EDITOR', 'ADMIN') AS docs
FROM public.players;
GRANT USAGE ON SCHEMA auth_site TO erethon_auth;
GRANT SELECT ON auth_site.players TO erethon_auth;
GRANT SELECT, INSERT, DELETE ON auth_site.sessions TO erethon_auth;
GRANT SELECT, DELETE ON public.web_logins TO erethon_auth;
COMMIT;
