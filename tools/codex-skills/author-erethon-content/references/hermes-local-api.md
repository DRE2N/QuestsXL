# Local Hermes authoring API

Use only a loopback address by default:

```text
http://127.0.0.1:8081
```

Hermes must be enabled locally. Publishing, drafts, content reads, administration, and every non-authoring endpoint retain normal Hermes authentication and role checks.

Check the unauthenticated local process health endpoint before requesting authoring metadata:

```http
GET /api/health
```

It returns `{"service":"hermes","status":"ready"}`. The server lifecycle helper requires this response before reporting a successful start.

## Read the authoring manifest

```http
GET /api/authoring/manifest
```

The managed local server enables `allowLoopbackAuthoring`, so this manifest and bundle validation are available without a session token only when the TCP peer itself is loopback. The option defaults to false and must remain false on non-local deployments.

The response combines:

- schema version;
- supported content types;
- registered QXL components and parameters;
- live mobs, items, quests, events, dialogues, worlds, materials, spells, Factions regions/alliances/metas, Hecate trials/masteries, `worldPoints`, `explorationSets`, `eventChains`, and related assets;
- safe authoring capabilities and route templates;
- the current file-backed `QuestsXL/locations.yml` registry.

Use this response instead of copying component or asset lists into prompts.

## Manage named locations

List or search locations:

```http
GET /api/locations
GET /api/locations?prefix=event.Arvisburg_
```

Create or update a location with `POST /api/locations`, supplying `id`, `world`, `x`, `y`, `z`, optional `yaw`/`pitch`, and a description. Delete one with:

```http
DELETE /api/locations?id=event.Arvisburg_OverchargedWarden.center
```

Loopback writes are available only when the local helper enabled `allowLoopbackAuthoring`. On other installations they require an authenticated Hermes editor. Prefer IDs under `event.<event-id>.<name>` for event-local positions and use `center` for the event center. Content refers to them as:

```yaml
location:
  ref: event.Arvisburg_OverchargedWarden.center
```

Successful writes update `plugins/QuestsXL/locations.yml` atomically and queue the file for Hermes Git export. The registry is authored configuration and is intentionally independent from the local runtime database.

Example with PowerShell (`Invoke-RestMethod`):

```powershell
Invoke-RestMethod "http://127.0.0.1:8081/api/locations?prefix=event.Arvisburg_"
Invoke-RestMethod -Method Post "http://127.0.0.1:8081/api/locations" -ContentType "application/json" -Body '{"id":"event.Arvisburg_OverchargedWarden.center","world":"Erethon","x":120.5,"y":64,"z":-80.5,"description":"Copper warden event center"}'
Invoke-RestMethod -Method Delete "http://127.0.0.1:8081/api/locations?id=event.Arvisburg_OverchargedWarden.center"
```

## Validate a bundle

```http
POST /api/content/batch/validate
Content-Type: application/json

{
  "items": [
    {"type": "quests", "path": "example.yml", "yaml": "..."},
    {"type": "dialogues", "path": "example_intro.yml", "yaml": "..."}
  ]
}
```

This route requires only the viewer role and does not write, reload, or publish anything. It validates related QXL overlays together and returns per-file plus aggregate errors and warnings.

## Draft and publication boundaries

Existing single-content draft routes remain available under:

```text
POST /api/content/{type}/draft
```

Do not use publish routes unless the user explicitly approves publication. The bundled local helper supports manifest retrieval, validation, and named-location CRUD, but deliberately has no content publish operation.
