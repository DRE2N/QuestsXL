# Local Papyrus authoring server

Use `scripts\Manage-PapyrusAuthoringServer.ps1` when content authoring needs the live Hermes manifest, external asset catalogs, or bundle validation and the local server is not already running.

## Lifecycle

Check before starting:

```powershell
.\scripts\Manage-PapyrusAuthoringServer.ps1 -Action Status
```

Start and prepare everything automatically:

```powershell
.\scripts\Manage-PapyrusAuthoringServer.ps1 -Action Start
```

The start action:

1. synchronizes the dedicated local content checkout with `DRE2N/Erethon` branch `dev`;
2. applies Hermes-managed content, translations, docs, and static warps to `C:\Dev\Erethon\plugins` without touching plugin configuration, caches, generated output, tickets, region state, or other runtime-owned data;
3. runs `:plugin:preparePapyrusServer`, `:plugin:shadowJar`, and `:hermes:shadowJar`;
4. moves every existing jar declaring itself as QuestsXL or Hermes into a recoverable backup;
5. installs exactly one freshly built, normally versioned QuestsXL jar and one normally versioned Hermes jar;
6. enforces `enabled: true`, `host: 127.0.0.1`, `port: 8081`, and loopback-only authoring access in the runtime Hermes config;
7. launches `plugin\build\server.jar` in `C:\Dev\Erethon` using Java 25 or newer;
8. waits for the Minecraft ready message and a successful Hermes `/api/health` response;
9. records only the exact wrapper and Java processes it owns.

The Papyrus jar is the same `server.jar` configured for QXL's Gradle `runServer` task. The helper launches it directly and does not invoke `runServer`, because run-paper also injects the current plugin jar and would duplicate a copy already present in `plugins`.

Hermes is enabled in `plugins\Hermes\config.yml`, not by the legacy `qxlWeb*` values in the QuestsXL config. `git.enabled` remains independent and may stay false because this workflow synchronizes production content itself.

Stop gracefully:

```powershell
.\scripts\Manage-PapyrusAuthoringServer.ps1 -Action Stop
```

The helper sends the Minecraft `stop` command through a local named pipe and waits for shutdown. Use `-Force` only after graceful shutdown fails; forced termination can damage world data.

## Ownership rules

- If the server was already running before the task, reuse it and do not stop it.
- If the Skill started the server solely for the task, stop it after authoring and validation are complete.
- Treat a listener on the configured Minecraft port without a matching helper state file as an externally managed server. Reuse it and never stop it.
- An external server is reusable only when its Hermes health endpoint is ready. The helper refuses to mask a running server whose Hermes plugin is disabled or outdated.
- Never target a Java process that is not recorded in `C:\Dev\Erethon\.codex\papyrus-authoring-server.json`.
- Never run the helper against the shared server.
- Inspect `C:\Dev\Erethon\logs\latest.log` plus the paths returned by `Status` when startup fails.

## Production content checkout

The helper owns a separate checkout at:

```text
C:\Dev\Erethon\.codex\erethon-dev
```

It must remain on `dev` with origin `https://github.com/DRE2N/Erethon`. The existing `C:\Dev\Erethon\git_repo` checkout is not used because it may be on another branch or contain unrelated local changes.

Use `scripts\Sync-ErethonProductionContent.ps1` directly to inspect, update, apply, or explicitly push it:

```powershell
.\scripts\Sync-ErethonProductionContent.ps1 -Action Status
.\scripts\Sync-ErethonProductionContent.ps1 -Action Sync
.\scripts\Sync-ErethonProductionContent.ps1 -Action Push -CommitMessage "Add Arvisburg events"
```

When the checkout is clean, synchronization fetches and fast-forwards to `origin/dev`. When it contains draft changes, it permits synchronization only while its base commit still equals `origin/dev`. It refuses to overwrite plugin files changed since the previous apply. Existing files overwritten during the first import are backed up under `C:\Dev\Erethon\.codex\content-sync-backups`.

`Push` is an explicit publication step, never part of server start or validation. It fetches first, refuses a checkout whose `HEAD` differs from `origin/dev`, refuses unrelated staged files, stages only the managed content roots, creates one commit, and performs a normal non-forced push to `dev`. If the remote moves between the fetch and push, Git rejects the push; update and reconcile instead of force-pushing.
