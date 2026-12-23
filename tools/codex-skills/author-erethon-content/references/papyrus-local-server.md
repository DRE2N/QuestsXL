# Local Papyrus authoring server

The workspace manages the local Papyrus 26.3, Postgres, and Hermes stack via Docker and `erethon.bat` (see `README.md` at the workspace root).

## Lifecycle

From the workspace root (`C:\Dev\Erethon-Workspace`):

- **Start the server stack**: `.\erethon.bat startImageServer` (creates/starts the container with Papyrus 26.3, Postgres, and Hermes on `http://127.0.0.1:8081`).
- **Rebuild & reload all plugins + Hermes**: `.\erethon.bat reloadImageServer`
- **Rebuild & reload a single plugin**: `.\erethon.bat reloadQuestsXL`, `.\erethon.bat reloadHermes`, `.\erethon.bat reloadAether`, `.\erethon.bat reloadHecate`, `.\erethon.bat reloadFactions`, `.\erethon.bat reloadHephaestus`
- **Stop gracefully**: `docker stop --timeout 60 erethon-dev`
- **Resume**: `docker start -ai erethon-dev`

## Verification

1. Check Hermes readiness: `GET http://127.0.0.1:8081/api/health` → `{"service":"hermes","status":"ready"}`.
2. Inspect `server/logs/latest.log` for `QXL-*`, Aether, Hephaestus, Hecate, or Factions startup warnings/errors.
3. For live event inspection, use `/qxl event <id> trace` in-game or `GET /api/events/run?id=<id>` in Hermes.
4. Only start/stop/reload the server when live validation is needed or requested by the user.
