# Aether behavior AI

Use the current Aether checkout at `C:\Users\malte\IdeaProjects\Aether` as technical authority.

Read:

- `docs\behavior-ai-examples.md`
- the Advanced Behavior AI section of `docs\npc-configuration.md`
- `src\main\java\de\erethon\aether\ai\behavior\BehaviorLoader.java`

The source loader wins when generated or copied documentation disagrees.

## Selection rule

Prefer `ai.behavior` for:

- bosses and named enemies;
- elites and champions;
- small encounter groups whose roles should be legible;
- mobs with phases, enrage, retreat, kiting, target changes, or QXL-aware activation.

Prefer classic `ai.goals`, `ai.targets`, and ordinary spell triggers for:

- ambient creatures;
- disposable horde or wave mobs spawned in large counts;
- mobs whose only intended behavior is standard melee or ranged pressure.

Do not add a state machine merely for format consistency. It should create an observable gameplay decision.

## Authoring guardrails

1. Keep baseline `ai.goals` and `ai.targets` valid even when behavior is configured.
2. Use `goalProfiles` when states intentionally change movement or combat style.
3. Add `minStateTicks`, cooldowns, or one-way health thresholds so transitions cannot thrash.
4. Use only conditions and actions parsed by the current `BehaviorLoader`.
5. Verify every `cast_spell` ID in the production Spellbook content or current registered library.
6. Avoid duplicating the same spell in legacy `spells` triggers and behavior actions unless both triggers are deliberate.
7. Account for execution order: targeting, goal profiles, and approach movement run before goals; casts, retreat movement, and look actions run afterward.
8. Keep high-frequency `onTick` actions cheap. `tickInterval: 2` is the normal default; increase it when immediate reactions are unnecessary.
9. Preserve a clear target-acquisition path. Behavior cannot act on `TARGET` without a current target.
10. For QXL-spawned mobs, consider `qxl_spawn` or `qxl_visibility` only when their state logic truly depends on those conditions.

## Validation

Hermes validation catches YAML/content-type problems but may not prove runtime behavior. After applying drafts locally:

- start the skill-managed Papyrus server when needed;
- inspect Aether startup diagnostics for unsupported behavior rows, profiles, spells, or states;
- test phase transitions, target acquisition, movement ownership, cleanup, and spell cadence in-game for bosses and elites.
