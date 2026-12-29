# Local content contracts

## QXL documentation

Use the checkout at `sources/QuestsXL`.

- Prefer the local Hermes authoring manifest (`GET http://127.0.0.1:8081/api/authoring/manifest`) when available.
- Start with `sources/QuestsXL/docs/agent-onboarding.md` for lifecycle, file layout, syntax, variables, stages, and authoring patterns.
- Search `sources/QuestsXL/docs` and `server/plugins/docs` by component ID.
- Inspect the registered implementation in `sources/QuestsXL/plugin/src/main/java/de/erethon/questsxl/common/QRegistries.java` when documentation and validation disagree.
- Read [lore-and-local-docs.md](lore-and-local-docs.md) before lore, NPC, or Aether authoring.

## Primary content locations

All content lives under `server/plugins/`:

| Content | Path below `server/plugins/` |
|---|---|
| Quests | `QuestsXL\quests` |
| Events | `QuestsXL\events` |
| Dialogues | `QuestsXL\dialogues` |
| Interactions | `QuestsXL\interactions` |
| Macros | `QuestsXL\macros` |
| Named locations | `QuestsXL\locations.yml` |
| Incident recipes & site tags | `QuestsXL\incidents.yml` |
| Event chains | `QuestsXL\eventChains.yml` |
| Participation profiles | `QuestsXL\participationProfiles.yml` |
| Incident patterns | `QuestsXL\incidentPatterns.yml` |
| Periodic quests & Chronicle | `QuestsXL\periodicQuests.yml` |
| Watchtowers & courses | `QuestsXL\worldPoints.yml` |
| Aether mobs | `Aether\creatures` |
| Hephaestus items | `Hephaestus\items` |
| Hecate masteries & trials | `Hecate\masteries.yml`, `Hecate\trials.yml` |
| Factions war & metas | `Factions\war\*.yml` |

## Aether implementation source

For combat-mob behavior, use `sources/Aether` as the current implementation source. Read [aether-behavior-ai.md](aether-behavior-ai.md) before creating or revising bosses, elites, or stateful combat mobs.

## Named QLocations & world coordinates

Use `.\tools\world-query.bat` to inspect real terrain, walkable floors, placed blocks, and entities in `worlds/Erethon/dimensions/minecraft/overworld` before authoring coordinates.

Named locations are stored in `server/plugins/QuestsXL/locations.yml` and exposed by local Hermes (`GET /api/locations`).

- Use `event.<event-id>.center` for an event center.
- Use `event.<event-id>.<descriptive-name>` for other event-local points.
- Add a concise description explaining the location's gameplay purpose.
- Use `{ref: <id>}` wherever a QLocation is accepted. Optional `x`/`y`/`z` values are offsets.
- Never invent placeholder coordinates like `(1000, 1000, 1000)` or `(9999, 1, 9999)`. Either ground coordinates with `tools/world-query.bat` or create a named location reference to be captured in-game with `/q location set <id>`.
- Keep `locations.yml` in the same change as its consuming events or quests.

## Regional events

- Declare every chain step's success and failure targets in `eventChains.yml`. Use `reset` for terminal outcomes.
- Point `participationProfile` at a shared profile in `participationProfiles.yml`. Remove matching scripted participation awards to avoid double credit. `support` gives points for healing somebody who takes part, at most every 10 seconds.
- Pay events with `rewardBudget` instead of fixed `rewards`: `size` (`none`, `small`, `side_quest`, `event`, `story_quest`, `dungeon`), `herone` and `shares`, which map the participation needed to a percentage, for example `{1: 40, 5: 100}`. Players get the highest share they reached. `rewards` still work for unique grants and come on top.
- Mark events for training or tests with `purpose: training` or `purpose: test`, so that they never count for daily and weekly quests.
- Let `complete_event` objectives pick events with `select: world_events`, `fixed_events` or `incidents`, plus `exclude` for exceptions, instead of listing IDs that go stale.
- For the story of a broken road, fill in a pattern: `pattern: restore_route`, `version: <number>`, `values`, and `overrides` for exceptions. The parameters are in `incidentPatterns.yml`. Never change a version that is in use, add the next number.
- Use `incidentSite` for recipe location slots. Populate tags using existing named locations.
- Everything a goal mentions has to be visible. Give `use_prop` and `location` a `scenery`, show camps, posts and meeting points with `place_scenery` in `onStart`, and leave repaired things behind with `place_scenery` in `onComplete`. Builders add scenery in the game: build it, select it with WorldEdit, `/q scenery save <name>`; `/q scenery` explains the steps. Every Daedalus model works as `scenery` too, by its file name in lower case. `rotation` turns it and `animated: true` plays its animation. In quests, only the player sees the scenery, until the stage is over.
- Mark a stage `validateSpawnBudget: true` when its required kills are supplied by direct, fixed `spawn_mob` actions in that stage's `onStart`.
- Keep generated `event-chain-state.yml` and `event-runs.tsv` out of authoring bundles.

## Standalone QXL validation

Run from `sources/QuestsXL`:

```powershell
.\gradlew.bat --offline :plugin:validateQxlContent `
  "-PqxlContentDir=C:\Dev\Erethon-Workspace\server\plugins\QuestsXL" `
  "-PqxlValidationJson=C:\Dev\Erethon-Workspace\build\qxl-validation.json"
```

The task returns a non-zero exit code when error diagnostics exist. It checks YAML syntax, component types/scopes, stage links, event chains, incidents, spawn budgets, placeholder/out-of-bounds coordinates, out-of-range event locations, and `periodicQuests.yml` `questPool` references.

## Bundle shape for local Hermes

```json
{
  "items": [
    {
      "type": "quests",
      "path": "story/example.yml",
      "yaml": "displayName: questsxl.quest.example.name\nstages:\n  1:\n    objectives:\n      instant: {}\n"
    },
    {
      "type": "dialogues",
      "path": "story/example_intro.yml",
      "yaml": "stages:\n  1:\n    id: 1\n    messages:\n      - Hello.\n"
    }
  ]
}
```

Supported type IDs are returned by `GET /api/authoring/manifest`. Do not guess them.
