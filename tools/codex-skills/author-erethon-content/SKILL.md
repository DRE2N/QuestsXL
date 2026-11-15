---
name: author-erethon-content
description: Create or revise local Erethon content as coherent, validated bundles across QuestsXL quests, events, dialogues, interactions and translations, Aether mobs, and Hephaestus items. Use when a user asks Codex to turn lore, narrative, encounter, reward, NPC, mob, or item requirements into working Erethon YAML content or Hermes drafts.
---

# Author Erethon Content

Create content from the local repositories and server data on this computer. Never use `hermes.erethon.de`.

## Establish the authoring roots

1. Treat the user's explicitly named checkout or content directory as authoritative.
2. For QXL implementation work, default to `C:\Users\malte\IdeaProjects\QuestsXL`.
3. For production-backed content authoring, update and edit `C:\Dev\Erethon\.codex\erethon-dev`, which must track `DRE2N/Erethon` branch `dev`. Use `scripts\Sync-ErethonProductionContent.ps1`.
4. Treat `C:\Dev\Erethon\plugins` as the applied local runtime copy. Fall back to `plugin\run\plugins` only when the local Papyrus environment is unavailable.
5. Treat `C:\Dev\Erethon\plugins\docs\lore.md` as the primary local lore baseline when it exists. Use the adjacent `qxl` and `aether` documentation for relevant technical guidance.
6. Do not write directly into a live plugin data directory, publish, reload, deploy, or start a server unless the workflow calls for the local helpers or the user explicitly requests the action.
7. Preserve existing content IDs and persisted references. Do not rename an existing ID merely to improve style.

Run `scripts/Get-ErethonAuthoringContext.ps1` to locate content and search for relevant names or lore before inventing IDs.

## Follow the bundle workflow

1. Convert the request into an artifact plan:
   - files to add or change;
   - IDs and cross-file references;
   - reused mobs, items, dialogues, locations, and translations;
   - unresolved creative or world-specific choices.
2. Read `references/content-contracts.md`. For narrative, NPC, mob, faction, location, or lore work, also read `references/lore-and-local-docs.md`. For any new or revised Aether combat mob, read `references/aether-behavior-ai.md`.
3. Search the local lore and documentation before existing content. Then inspect relevant live YAML to confirm implemented IDs and conventions.
4. Separate canon supplied by the user from reasonable design choices. Flag canonical gaps that cannot be inferred safely, especially coordinates, NPC identity, faction relationships, and unique reward balance.
5. Generate the whole dependency bundle together. Keep quest/event progression, dialogue, mobs, items, and translations mutually consistent.
6. Use current component and asset metadata when local Hermes is available. See `references/hermes-local-api.md`. Use the file-backed `QuestsXL\locations.yml` registry for coordinates that still need in-game placement; do not invent placeholder coordinates.
7. If live metadata or bundle validation is needed and local Papyrus is stopped, use `references/papyrus-local-server.md` to prepare and start it automatically. Reuse a pre-existing server; stop only a server started for this task.
8. Apply source-checkout changes to the local plugin runtime with `Sync-ErethonProductionContent.ps1 -Action Apply` only when live validation needs them.
9. Validate the complete bundle, not each QXL file in isolation. Include chains, incidents, participation profiles, and named locations when authoring regional events. Repair every error and assess warnings before handing off.
10. Save or present drafts only by default. Require explicit user approval before publication, reload, deployment, Git push, or other live activation.

## Authoring rules

- Reuse an existing asset only after verifying its current ID.
- Never substitute vanilla-mob assumptions for Aether mob behavior.
- Prefer Aether `ai.behavior` state machines for bosses, elites, named enemies, and small authored encounters. Keep classic goals for ambient creatures and large horde/wave mobs unless stateful behavior materially improves gameplay.
- Give behavior-enabled mobs deliberate, observable states with valid transitions and cooldowns. Verify every condition, action, goal, and spell against the current Aether checkout; do not copy unsupported example syntax.
- Use Hephaestus IDs and formats for custom items.
- Keep runtime content and Hermes editor support aligned when changing the content model itself.
- Prefer stable named QLocation references for event centers, spawn points, patrol anchors, interaction points, and other authored positions. Use descriptive IDs and descriptions so both humans and AI can choose them safely.
- Treat `QuestsXL\locations.yml` as authored configuration. Include it in the same validated and pushed content change as the quests or events that reference it; never copy named locations from the runtime database.
- Prefer clear multi-line YAML for complex or nested components. Use concise syntax only where it remains unambiguous.
- Quote strings when YAML punctuation, MiniMessage, namespaced IDs, or variable expressions could be misread.
- Add translation entries alongside new player-visible keys.
- Give every stage a deliberate completion path. Check that optional, impossible, instant, and delayed objectives cannot accidentally stall or skip progression.
- Keep rewards, encounter difficulty, and narrative claims traceable to the brief or existing content. Label speculative balancing choices.
- Preserve established German names, spelling, social relationships, and tone from the lore source. Do not silently resolve contradictions between lore and existing content; report them.

## Validate locally

Prefer the local Hermes bundle validator because it overlays related QXL files and uses the running server's current catalogs:

```powershell
.\scripts\Invoke-LocalHermesAuthoring.ps1 -Action ValidateBundle -BundlePath C:\path\to\bundle.json -SessionToken $token
```

Use only `http://127.0.0.1:8081` unless the user explicitly supplies another local address. The helper deliberately has no publish operation.

When local Hermes is unavailable, run the QXL content validator described in `references/content-contracts.md`. State that standalone validation cannot fully prove live Aether, Hephaestus, dialogue presentation, or gameplay behavior.

## Push validated content to dev

Only after the user explicitly asks to publish the authored content, push the managed content paths from the dedicated `dev` checkout:

```powershell
.\scripts\Sync-ErethonProductionContent.ps1 -Action Push -CommitMessage "Describe the content change"
```

Run complete local validation first. The push action fetches `origin/dev`, requires the local checkout to be based exactly on it, rejects unrelated staged files, stages only Hermes-managed content roots, creates one commit, and uses a normal non-forced push. Never push automatically after authoring or validation, and never use the live Hermes publish endpoint as a substitute for this workflow.

## Report the result

Summarize:

- created and modified content files;
- reused and newly introduced IDs;
- validation errors and warnings resolved;
- assumptions or lore decisions;
- remaining live gameplay checks;
- whether files are staged drafts, applied locally, or pushed to `dev`.
