# Local content contracts

## QXL documentation

Use the checkout at `C:\Users\malte\IdeaProjects\QuestsXL`.

- Prefer the local Hermes authoring manifest when it is available.
- Start with `docs\agent-onboarding.md` for the content lifecycle, file layout, syntax, variables, stages, and authoring patterns.
- Search both the repository docs and `C:\Dev\Erethon\plugins\docs\qxl` by component ID.
- Inspect the registered implementation when documentation and validation disagree. Registrations live in `plugin\src\main\java\de\erethon\questsxl\common\QRegistries.java`.
- Read `references\lore-and-local-docs.md` before lore, NPC, or Aether authoring.

Useful searches:

```powershell
rg -n "^## |component_id|parameter_name" docs plugin\src\main\java\de\erethon\questsxl
rg -n "existing_id_or_lore_term" C:\Dev\Erethon\plugins\docs C:\Dev\Erethon\plugins
```

## Primary content locations

Use `C:\Dev\Erethon\.codex\erethon-dev` as the production-backed source checkout for content authoring. Synchronize it from the `dev` branch with `scripts\Sync-ErethonProductionContent.ps1`. Treat `C:\Dev\Erethon\plugins` as the applied local runtime copy.

| Content | Local path below the plugin root |
|---|---|
| Quests | `QuestsXL\quests` |
| Events | `QuestsXL\events` |
| Dialogues | `QuestsXL\dialogues` |
| Interactions | `QuestsXL\interactions` |
| Macros | `QuestsXL\macros` |
| Named locations | `QuestsXL\locations.yml` |
| Aether mobs | `Aether\creatures` |
| Hephaestus items | `Hephaestus\items` |

Do not assume that the development fixture data is current production canon.

## Aether implementation source

For combat-mob behavior, use `C:\Users\malte\IdeaProjects\Aether` rather than copied production docs as the current implementation source. Read `references\aether-behavior-ai.md` before creating or revising bosses, elites, or other stateful combat mobs.

## Named QLocations

Named locations are stored in `QuestsXL\locations.yml` and exposed by local Hermes. Read `GET /api/locations` before choosing or creating an ID.

- Use `event.<event-id>.center` for an event center.
- Use `event.<event-id>.<descriptive-name>` for other event-local points.
- Add a concise description explaining the location's gameplay purpose.
- Use `{ref: <id>}` wherever a QLocation is accepted. Optional x/y/z values are offsets.
- Do not invent final coordinates. Create the reference and let an in-game editor capture it with `/q event <event-id> location set <name>` or `/q location set <id>`.
- Keep `locations.yml` in the same authored Git change as its consuming events or quests. In-game and Hermes edits save the file immediately and queue it for Hermes Git export.
- Legacy inline locations remain valid.

## Standalone QXL validation

Run from the QXL repository:

```powershell
.\gradlew.bat :plugin:validateQxlContent `
  -PqxlContentDir=C:\path\to\plugins\QuestsXL `
  -PqxlValidationJson=C:\path\to\qxl-validation.json
```

The task returns a non-zero exit code when error diagnostics exist. Its JSON file is the preferred repair input.

This validator is side-effect-free, but it is QXL-focused. Without a running plugin context, some external item, mob, world, and registry checks may be unavailable. Record that boundary.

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

Supported type IDs are returned by the local authoring manifest. Do not guess them.
