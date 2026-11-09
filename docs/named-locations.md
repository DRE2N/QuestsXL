# Named locations

Named locations are reusable world positions stored in `plugins/QuestsXL/locations.yml`. They can be edited in game, in Hermes, through the local Hermes authoring API, or directly as authored content. The file is part of the Hermes-managed Git content set, so positions can move between local and dev servers without copying player or event state.

A valid `ref` found while QXL loads quest or event content also creates a derived **not set** entry. It appears in command completion, `/q location list`, event-location commands, Hermes location pickers, and the Hermes Named Locations workspace even though it has no coordinates yet. Derived entries are not written to `locations.yml`; setting one creates the normal file-backed entry. If its coordinates are deleted while content still references it, it returns to the not-set state.

## File format

```yaml
locations:
  - id: event.Arvisburg_OverchargedWarden.center
    world: Erethon
    x: 120.5
    y: 64.0
    z: -80.5
    yaw: 90.0
    pitch: 0.0
    description: Center of the copper warden event
```

Entries are written in stable ID order. Invalid or duplicate entries do not replace the last working in-memory registry.
Only resolved entries are stored. Referenced placeholders are rediscovered from loaded content on every QXL reload.

## QLocation syntax

Use a named location wherever a QLocation is accepted:

```yaml
location:
  ref: event.Arvisburg_OverchargedWarden.boss_spawn
```

Optional coordinates are offsets from the stored position:

```yaml
location:
  ref: event.Arvisburg_OverchargedWarden.center
  x: 8
  y: 0
  z: -3
```

Inline `world`/`w`, `x`, `y`, and `z` locations remain supported.

An event center is automatically overridden by the file-backed location named `event.<event-id>.center`. This lets an editor position a legacy event without changing its event YAML. Other event-local names use the same namespace.

## In-game editing

```text
/q location set <id>
/q location tp <id>
/q location info <id>
/q location list [prefix]
/q location delete <id>

/q event <event-id> location set <name>
/q event <event-id> location tp <name>
/q event <event-id> location info <name>
/q event <event-id> location list
/q event <event-id> location delete <name>
```

The event command expands `<name>` to `event.<event-id>.<name>`. The reserved `center` name controls the live event center.
Both `/q location set` and `/q event <event-id> location set` tab-complete unresolved references. Teleporting to an unresolved reference fails with a specific “not set” message.

## Hermes and local AI API

Hermes has a **Named Locations** workspace with searchable CRUD, descriptions, world and rotation fields, copyable YAML references, and a visible **Not set** state. Selecting an unresolved entry lets an editor enter coordinates directly or copy the matching in-game command. Location fields in structured QXL editors can select both resolved and unresolved registry entries or retain inline coordinates.

The local API is:

```http
GET /api/locations
GET /api/locations?prefix=event.Arvisburg_
POST /api/locations
DELETE /api/locations?id=event.Arvisburg_OverchargedWarden.center
```

Example write:

```json
{
  "id": "event.Arvisburg_OverchargedWarden.center",
  "world": "Erethon",
  "x": 120.5,
  "y": 64,
  "z": -80.5,
  "yaw": 90,
  "pitch": 0,
  "description": "Center of the copper warden event"
}
```

Writes require the Hermes editor role. They are also available without a session only from loopback when `allowLoopbackAuthoring` is enabled, which is the local Codex workflow. Production defaults remain authenticated.

Every successful in-game or Hermes write updates `locations.yml` immediately and queues that file for Hermes Git export. A Hermes Git pull replaces the file together with the other managed QuestsXL content and reloads QXL.

Unresolved API entries contain `id`, `set: false`, and `yaml`, but omit coordinate fields. Resolved entries contain `set: true` and the complete position.
