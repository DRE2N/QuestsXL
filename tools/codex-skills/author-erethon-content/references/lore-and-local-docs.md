# Lore and local documentation

## Source priority

Use sources in this order:

1. Treat the user's current brief and explicit corrections as authoritative for the requested work.
2. Use `C:\Dev\Erethon\plugins\docs\lore.md` as the primary local baseline for Erethon canon.
3. Use existing live content to confirm implemented IDs, locations, voices, relationships, rewards, and precedents.
4. Treat new connective details, names, balance, and motivations as proposals unless supported by one of the sources above.

Do not interpret absence from `lore.md` as permission to invent a major canonical fact. Ask or clearly label the choice when it affects alliances, rulers, history, religion, slavery, war, geography, or named characters.

## Documentation map

The local documentation root is:

```text
C:\Dev\Erethon\plugins\docs
```

Use these sources conditionally:

- `lore.md`: alliances, Greel, political and military context, named people, and the NPC atlas.
- `aether\npc-configuration.md`: Aether mob/NPC YAML, interaction, combat teams, QXL integration, goals, targets, and behavior states.
- `aether\ai_goals.md`: supported Aether goal rows and parameters.
- `aether\behavior-ai-examples.md`: advanced behavior patterns and QXL-aware examples.
- `qxl\dialogue.md`: dialogue structure and translations.
- `qxl\events.md`, `periodic-quests.md`, `world-interactions.md`, and `ibc.md`: focused QXL authoring examples.
- `agent-onboarding.md`: broad QXL lifecycle and design patterns.

Search long documents by relevant terms and headings instead of loading every file.

## Freshness and conflict handling

The local generated QXL action, condition, and objective documents can be broader than the repository copies, but generated documentation may describe an older running plugin. For technical truth, prefer:

1. the local Hermes authoring manifest for the running server;
2. current registrations, validators, and loaders in the checkout being changed;
3. local or repository Markdown for explanation and examples.

When sources disagree:

- report the conflicting files and values;
- use the current runtime/source contract for syntax and IDs;
- use `lore.md` for narrative canon unless the user overrides it;
- do not rewrite lore or live content merely to make the sources agree.

