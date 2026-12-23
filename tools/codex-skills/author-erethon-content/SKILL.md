---
name: author-erethon-content
description: Create or revise local Erethon content as coherent, validated bundles across QuestsXL quests, events, dialogues, interactions and translations, Aether mobs, Hephaestus items, Hecate trials/masteries, and Factions metas. Use when a user asks to turn lore, narrative, encounter, reward, NPC, mob, or item requirements into working Erethon YAML content or Hermes drafts.
---

# Author Erethon Content

Create content from the local `Erethon-Workspace` repositories, `server/plugins` data, and `worlds/Erethon` world files. Never use `hermes.erethon.de`.

## Establish the authoring roots

1. Resolve all paths relative to the workspace root (`C:\Dev\Erethon-Workspace`):
   - **QXL & Hermes source**: `sources/QuestsXL`
   - **Aether source**: `sources/Aether`
   - **Factions source**: `sources/Factions`
   - **Hecate & Spellbook source**: `sources/ErethonSkills`
   - **Hephaestus source**: `sources/Hephaestus`
   - **Local runtime content & docs**: `server/plugins` (lore baseline at `server/plugins/docs/lore.md`)
   - **World region/entity files**: `worlds/Erethon/dimensions/minecraft/overworld`
2. Preserve existing content IDs and persisted references. Do not rename an existing ID merely to improve style.
3. For every Erethon project, expose new or changed content configuration in the Hermes web interface in `sources/QuestsXL` (editor, validation, and publish integration) in the same change.

## Inspect the world and existing assets first

Before inventing coordinates or IDs:

1. **Query the world offline** with `tools/world-query.bat`:
   - `.\tools\world-query.bat places --query <name>` or `--near <x,z> --radius <r>` — find settlements, Factions regions, markers, POIs, respawns, watchtowers, and existing `locations.yml` entries.
   - `.\tools\world-query.bat walkable --x <x> --z <z> --radius 2` — find true walkable floor `Y` levels (separating roofs from streets, interiors, and caves).
   - `.\tools\world-query.bat blocks --x <x> --z <z> --radius 32 --match chest,barrel,bell,sign,cauldron,campfire` — find exact coordinates of interactable blocks and sign/container metadata.
   - `.\tools\world-query.bat entities --x <x> --z <z> --radius 48` — inspect placed entities.
   - `.\tools\world-query.bat scan --x <x> --z <z> --radius 48 --png <out.png>` — render an ASCII + PNG top-down map (or `--source atlas --radius 320` for macro terrain).
   - The workspace copy in `worlds/Erethon` can lag behind the dev server. Copy the needed `r.<x>.<z>.mca` files out of the container (`docker cp erethon-dev:/state/run/Erethon/dimensions/minecraft/overworld/region/<file> build/live-world/dimensions/minecraft/overworld/region/`) and add `--world build/live-world`. The void tutorial island (around 60000, 60050) only exists there.
   - Heights go far above vanilla: floating Theanor rises to about Y 620. Keep cutscene cameras above the tallest `walkable` level along their path.
2. **Read existing catalogs**:
   - When local Hermes is running at `http://127.0.0.1:8081`, read `GET /api/authoring/manifest` (includes QXL components, mobs, items, spells, trials, masteries, Factions regions/alliances/metas, `worldPoints`, `explorationSets`, `eventChains`, and `locations.yml`). See [hermes-local-api.md](references/hermes-local-api.md).
   - Otherwise inspect `server/plugins/` directly.

## Follow the bundle workflow

1. Convert the request into an artifact plan:
   - files to add or change;
   - IDs and cross-file references;
   - reused mobs, items, dialogues, locations, and translations;
   - unresolved creative or world-specific choices.
2. Read [content-contracts.md](references/content-contracts.md). For narrative, NPC, mob, faction, location, or lore work, also read [lore-and-local-docs.md](references/lore-and-local-docs.md). For any new or revised Aether combat mob, read [aether-behavior-ai.md](references/aether-behavior-ai.md).
3. Search `server/plugins/docs/lore.md` and `server/plugins/` before authoring. Confirm implemented IDs and conventions in live YAML.
4. Separate canon supplied by the user from reasonable design choices. Flag canonical gaps that cannot be inferred safely, especially NPC identity, faction relationships, and unique reward balance.
5. Generate the whole dependency bundle together. Keep quest/event progression, dialogue, mobs, items, and translations mutually consistent.
6. Use `tools/world-query.bat` to ground coordinates in real world geometry, or register `event.<event-id>.<name>` in `server/plugins/QuestsXL/locations.yml` (via `POST /api/locations` or YAML) when an in-game builder will capture the exact spot later. **Never** write placeholder coordinates like `(1000, 1000, 1000)` or `(9999, 1, 9999)`.
7. Validate the complete bundle, not each file in isolation. Repair every error and assess warnings before handing off.
8. Save or present drafts only by default. Require explicit user approval before publication, server reload, or Git push.

## Authoring rules

- Reuse an existing asset only after verifying its current ID.
- Never substitute vanilla-mob assumptions for Aether mob behavior.
- Prefer Aether `ai.behavior` state machines for bosses, elites, named enemies, and small authored encounters. Keep classic goals for ambient creatures and large horde/wave mobs unless stateful behavior materially improves gameplay.
- Give behavior-enabled mobs deliberate, observable states with valid transitions and cooldowns. Verify every condition, action, goal, and spell against `sources/Aether`.
- Use Hephaestus IDs and formats for custom items.
- Prefer stable named QLocation references (`{ref: event.<event-id>.<name>}`) for event centers, spawn points, patrol anchors, and interaction points.
- Prefer clear multi-line YAML for complex or nested components. Quote strings when YAML punctuation, MiniMessage, namespaced IDs, or variable expressions could be misread.
- Add translation entries alongside new player-visible keys.
- Give every stage a deliberate completion path. Check that optional, impossible, instant, and delayed objectives cannot accidentally stall or skip progression.
- Preserve established German names, spelling, social relationships, and tone from `lore.md`. Report contradictions instead of silently rewriting them.

## Validate locally

1. **With local Hermes running (`http://127.0.0.1:8081`):**
   - Use `POST /api/content/batch/validate` to validate QXL overlays + cross-plugin links (`Factions` metas, `Hecate` trials, `QuestsXL` worldPoints/respawns) against live server catalogs.
2. **Offline standalone QXL validator** (from `sources/QuestsXL`):
   ```powershell
   .\gradlew.bat --offline :plugin:validateQxlContent `
     "-PqxlContentDir=C:\Dev\Erethon-Workspace\server\plugins\QuestsXL" `
     "-PqxlValidationJson=C:\Dev\Erethon-Workspace\build\qxl-validation.json"
   ```
   Returns non-zero when error diagnostics exist (including unresolved references, placeholder/out-of-bounds coordinates, out-of-range event objectives, and invalid `periodicQuests.yml` / `eventChains.yml` / `incidents.yml` entries).

## Local server & verification

See [papyrus-local-server.md](references/papyrus-local-server.md) for starting/reloading the local Docker dev server (`.\erethon.bat startImageServer`, `.\erethon.bat reloadImageServer`, `.\erethon.bat reloadQuestsXL`) and verifying `server/logs/latest.log`.

## Report the result

Summarize:
- created and modified content files;
- reused and newly introduced IDs;
- validation errors and warnings resolved;
- assumptions or lore decisions;
- remaining live gameplay checks.
