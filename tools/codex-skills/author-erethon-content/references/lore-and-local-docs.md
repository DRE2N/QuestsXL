# Lore and local documentation

## Source priority

Use sources in this order:

1. Treat the user's current brief and explicit corrections as authoritative for the requested work.
2. Use `server/plugins/docs/lore.md` as the primary local baseline for Erethon canon.
3. Use existing live content in `server/plugins/` to confirm implemented IDs, locations, voices, relationships, rewards, and precedents.
4. Treat new connective details, names, balance, and motivations as proposals unless supported by one of the sources above.

Do not interpret absence from `lore.md` as permission to invent a major canonical fact. Ask or clearly label the choice when it affects alliances, rulers, history, religion, slavery, war, geography, or named characters.

## Documentation map

The local documentation roots are `server/plugins/docs/` and `sources/QuestsXL/docs/`:

- `server/plugins/docs/lore.md`: alliances, Greel, political and military context, named people, and the NPC atlas.
- `server/plugins/docs/design-proposal-2026-12.md`, `war-economy-deep-dive-2026-12.md`, `progression-concept-2026-12.md`, `game-design-review-2026-12-18.md`: current design decisions and open findings.
- `sources/QuestsXL/docs/agent-onboarding.md`: broad QXL lifecycle, syntax, variables, macros, and design patterns.
- `sources/QuestsXL/docs/`: `actions.md`, `conditions.md`, `objectives.md`, `events.md`, `periodic-quests.md`, `world-interactions.md`, `ibc.md`, `cutscenes.md`, `named-locations.md`.
- `sources/Aether/`: Aether mob/NPC YAML, goals, targets, and `BehaviorLoader.java`.

- The Docs section of Hermes (https://hermes.erethon.de/?view=docs) is where the team keeps its guides, and it is newer than the files above. To read it, ask the user for the link under "Link for AI tools" there, an llms.txt with every page. Never write that link into a file: it contains a key.

Search long documents by relevant terms and headings instead of loading every file.

## Freshness and conflict handling

For technical truth, prefer:

1. the local Hermes authoring manifest (`GET http://127.0.0.1:8081/api/authoring/manifest`) when the server is running;
2. current registrations, validators, and loaders in `sources/` (`QRegistries.java`, `ContentCompiler.java`, `BehaviorLoader.java`);
3. local or repository Markdown for explanation and examples.

When sources disagree:

- report the conflicting files and values;
- use the current runtime/source contract for syntax and IDs;
- use `lore.md` for narrative canon unless the user overrides it;
- do not rewrite lore or live content merely to make the sources agree.
