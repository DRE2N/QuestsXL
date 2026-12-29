# QuestsXL — AI Agent Onboarding Guide

This document is the **primary reference for AI agents** implementing quests, events, and world content in QuestsXL. Read it fully before generating any YAML files.

> **For the complete lists of all actions, conditions, and objectives with their parameters, always refer to:**
> - [`/docs/actions.md`](actions.md)
> - [`/docs/conditions.md`](conditions.md)
> - [`/docs/objectives.md`](objectives.md)

---

## Table of Contents

1. [Architecture Overview](#1-architecture-overview)
2. [File Organisation](#2-file-organisation)
3. [YAML Config Formats — The Syntax Rules](#3-yaml-config-formats--the-syntax-rules)
4. [Variables — Runtime Substitution](#4-variables--runtime-substitution)
5. [Macros — Reusable Snippets](#5-macros--reusable-snippets)
6. [Quests](#6-quests)
7. [Events](#7-events)
8. [Stages](#8-stages)
9. [Objectives Deep Dive](#9-objectives-deep-dive)
10. [Locations (QLocation)](#10-locations-qlocation)
11. [Scores — Tracking State](#11-scores--tracking-state)
12. [World Features](#12-world-features)
    - 12.1 [Regions](#121-regions)
    - 12.2 [Instanced Block Collections (IBCs)](#122-instanced-block-collections-ibcs)
    - 12.3 [World Interactions](#123-world-interactions)
    - 12.4 [Points of Interest & Explorables](#124-points-of-interest--explorables)
    - 12.5 [Instanced Areas](#125-instanced-areas)
13. [Dialogues & Cutscenes](#13-dialogues--cutscenes)
14. [Periodic Quests (Daily / Weekly)](#14-periodic-quests-daily--weekly)
15. [Design Patterns](#15-design-patterns)
16. [Complete Examples](#16-complete-examples)
17. [Common Mistakes](#17-common-mistakes)

---

## 1. Architecture Overview

QuestsXL is a **composable scripting system**. Every piece of logic is built from three kinds of primitive building blocks:

| Concept | What it is | Where it lives |
|---|---|---|
| **Action** | Something that *happens* | `onStart`, `onFinish`, `onUpdate`, objective callbacks, reward sections |
| **Condition** | A boolean check that *gates* something | `conditions`, action/objective conditions |
| **Objective** | A *goal* a player or event must fulfil | `stages.N.objectives` |

These primitives are **fully composable**: every objective can contain actions, every action can have conditions, and every action can call other actions.

### Two top-level content types

| Type | Bound to | Use for |
|---|---|---|
| **Quest** | A single player (or group) | Narrative quests, personal storylines, character progression |
| **Event** | The world itself | World bosses, server-wide events, ambient activity, timed challenges |

Both share the same stage/objective/action machinery. Almost everything that works in a quest works identically in an event.

---

## 2. File Organisation

```
plugins/QuestsXL/
├── quests/          # *.yml quest files (subdirectories allowed)
├── events/          # *.yml event files (subdirectories allowed)
├── interactions/    # *.yml world-interaction files
├── macros/          # *.yml global macro libraries
├── regions.yml      # All QXL regions (managed via /q region)
└── periodicQuests.yml
```

- **File name = ID.** A file `quests/forest/ancient_tree.yml` has the ID `ancient_tree`.
- Subdirectories are for organisation only — the flat name is always the ID.
- Reload changes with `/q sync` on the server.

---

## 3. YAML Config Formats — The Syntax Rules

The loader accepts **three equivalent formats** for any list of actions, conditions, or objectives. You may mix them freely within the same file.

### Format A — Inline Short Syntax (one-liner, `key: value`)

```yaml
onStart:
  message: Welcome to the quest!
  title: title=Greetings; subtitle=Welcome, %player_name%!
```

> When the value contains **no `=` sign**, the entire string is automatically treated as the primary parameter (e.g. `message: Hello` → `message=Hello`). This is the most concise form and should be preferred for simple actions.

### Format B — Multi-line Section (explicit type key)

```yaml
onStart:
  greetPlayer:          # arbitrary unique key (the ID within this section)
    type: message       # explicit type declaration
    message: Welcome to the quest!
  spawnGuard:
    type: spawn_mob
    mob: forest_guardian
    location:
      x: 100
      y: 64
      z: 200
```

When the section **key itself is a valid action/condition/objective type**, the `type:` field is optional:

```yaml
onStart:
  message:
    message: Welcome to the quest!
  spawn_mob:
    mob: forest_guardian
    location:
      x: 100
      y: 64
      z: 200
```

### Format C — List Syntax (`- 'type: key=val; key=val'`)

```yaml
onFinish:
  - 'message: message=Quest complete!'
  - 'give_item: item=erethon:reward_coin; amount=5'
  - 'title: title=Congratulations!'
```

### Nesting actions inside actions

Actions like `delay`, `repeat`, and `run_as` take a nested `actions` list — always use **list syntax** for those nested actions:

```yaml
onStart:
  introDelay:
    type: delay
    duration: 3
    actions:
      - 'message: message=<yellow>Three seconds have passed.'
      - 'title: title=<bold>Now!'
```

### Key-value parameter string reference

Inline parameters use `key=value` separated by `;`:
```
spawn_mob: mob=forest_troll; x=~10; y=~0; z=~5
```
Relative coordinates are prefixed with `~` (offset from the **executing entity's position**).

---

## 4. Variables — Runtime Substitution

Variables are **resolved at execution time** and substituted into any string value using `%variable_name%` syntax. They also support **math expressions**.

### Built-in variables (always available)

| Variable | Value |
|---|---|
| `%player_name%` | Player's name |
| `%player_health%` | Current health |
| `%player_max_health%` | Max health |
| `%player_level%` | XP level |
| `%player_x%`, `%player_y%`, `%player_z%` | Player block coordinates |
| `%player_world%` | World name |
| `%quester_name%` | Name of the executing quester (player or event) |
| `%quester_x%`, `%quester_y%`, `%quester_z%` | Quester coordinates |
| `%quester_world%` | Quester world |

### Math expressions in variable slots

Numeric parameters accept full arithmetic on resolved variables:

```yaml
message: message=You have %player_max_health% max HP. Double is %player_max_health% * 2!
score:
  score: kill_count
  value: "%group_size% * 2"
  operation: add
```

Supported operators: `+ - * / % ( )` and unary minus.

### VariableProvider components

Some conditions (like `group_size`) publish additional variables **after they run**. These become available to sibling and child actions in the same execution frame. For example, after a `group_size` condition succeeds, `%group_size%` is available in actions that follow it.

### Usage example

```yaml
stages:
  1:
    onStart:
      - 'message: message=Hello, %player_name%! You are at %player_x%, %player_y%, %player_z%.'
    objectives:
      kill_mob:
        mob: goblin
    onFinish:
      - 'message: message=<green>Well done, %player_name%!'
```

---

## 5. Macros — Reusable Snippets

Macros allow you to define a **reusable YAML fragment** and invoke it multiple times, optionally with positional parameters. This is the modern way to avoid repetition.

### Defining macros

**In-file** (top-level `macros:` section, removed at load-time):

```yaml
macros:
  send_welcome:           # macro name
    message: "<green>Welcome to %player_name%'s instance!"
    title: title=<bold>Welcome

  launch:                 # macro with positional parameters $1, $2, $3
    velocity:
      x: $1
      y: $2
      z: $3
```

**Globally** (in `plugins/QuestsXL/macros/*.yml`):

```yaml
# macros/combat.yml
give_combat_reward:
  give_item: item=erethon:combat_coin; amount=$1
  message: message=<gold>You earned $1 combat coins!
```

File-local macros override globals with the same name.

### Invoking macros

Use `call_<macroName>` as a YAML key. Positional args are a comma-separated string value.

```yaml
onStart:
  call_send_welcome:          # zero-arg call
  call_launch: "0, 5, 0"     # $1=0, $2=5, $3=0

onFinish:
  call_give_combat_reward: "10"   # $1=10
```

**To call the same macro multiple times in one section**, add an arbitrary numeric suffix after another `_`:

```yaml
onStart:
  call_launch: "0, 3, 0"
  call_launch_2: "1, 2, -1"    # second call — the _2 is the disambiguator
```

### Parameter substitution

`$1`, `$2`, … are replaced in **both keys and values** of the macro body.

```yaml
macros:
  spawn_wave:
    spawn_mob:
      mob: $1
      location:
        x: ~0
        y: ~0
        z: ~0
```

```yaml
onStart:
  call_spawn_wave: "goblin_archer"
  call_spawn_wave_2: "goblin_warrior"
```

---

## 6. Quests

Quests are player-bound and stored in `plugins/QuestsXL/quests/`.

### Complete quest file structure

```yaml
# quests/my_quest.yml

displayName: "questsxl.quest.my_quest.name"   # Translation key (optional)
description: "A short description shown to the player."

# --- Gate: conditions that must be met BEFORE the quest can start ---
conditions:
  completed_quest: quest=prerequisite_quest
  attribute: id=player_level; min_value=10

# --- Fired once when the quest is accepted ---
onStart:
  - 'message: message=<yellow>Your quest has begun!'
  - 'play_dialogue: dialogue=intro_dialogue'

# --- The quest stages (numbered, executed in order) ---
stages:
  1:
    # stage content — see Section 8

  2:
    # next stage...

# --- Fired once when ALL stages are complete ---
onFinish:
  - 'message: message=<green>Quest complete!'
  - 'give_item: item=erethon:quest_reward; amount=1'
  - 'job_exp: min=500; max=500'
```

### Quest lifecycle

```
canStartQuest() checks conditions
    ↓  (all pass)
onStart fires
    ↓
Stage 1 begins (objectives register, onStart fires)
    ↓  (all objectives complete)
Stage 1 onFinish fires → Stage 2 begins
    ↓  (all objectives complete)
Stage N onFinish fires → quest completes
    ↓
Quest onFinish (rewards) fires
```

### Starting quests

Quests can be started:
- By a player directly (if start conditions pass)
- Via the `start_quest` action from another quest, event, or interaction
- Via the `play_dialogue` system with a quest-start choice

---

## 7. Events

Events are **world-bound**, not player-bound. They live in `plugins/QuestsXL/events/` and have a physical location and radius.

### Complete event file structure

```yaml
# events/forest_raid.yml

displayName: "questsxl.event.forest_raid.name"

startLocation:
  world: Erethon
  x: 1200
  y: 64
  z: -800

cooldown: 3600      # seconds before the event can restart after completion
range: 64           # radius; players inside this range "see" the event
canActivateRange: 32  # optional, inner radius that triggers auto-start (default = range)

# --- Conditions checked before auto-start ---
startConditions:
  time: minHour=20; maxHour=24
  players_in_range: event=forest_raid; min_players=2; max_players=999; mode=in_range_event

# --- Fires every update tick (default 5 s) while the event is ACTIVE ---
onUpdate:
  run_as:
    mode: event_in_range
    value: 0
    actions:
      - 'objective_display: id=forest_raid; text=<red>Defend the forest!'

# --- Fires once when the event transitions from NOT_STARTED → ACTIVE ---
onStart:
  - 'title: title=<red><bold>RAID BEGINS!'
  - 'spawner: spawner=forest_raid_wave1'

# --- Participation-gated rewards; key = minimum participation required ---
rewards:
  0:                # everyone who was nearby gets this
    - 'message: message=<gray>The raid has ended.'
  100:              # players with ≥100 participation points get this too
    - 'give_item: item=erethon:forest_token; amount=1'
  500:
    - 'give_item: item=erethon:hero_chest; amount=1'

giveAllRewards: true  # give ALL reward tiers the player qualifies for (default true)
                      # set to false to give only the HIGHEST matching tier

stages:
  1:
    objectives:
      kill_mob:
        mob: forest_raider
        radius: 80
    onFinish:
      - 'message: message=<green>Wave 1 defeated!'

  2:
    onStart:
      - 'spawn_mob: mob=forest_boss; x=~0; y=~0; z=~0'
    objectives:
      kill_mob:
        mob: forest_boss
        radius: 80
```

### Event participation

Players earn participation points via the `event_participation` action. These points determine which reward tier they receive.

```yaml
# Typically placed in an objective's onComplete or a repeating onUpdate
event_participation: id=forest_raid; amount=25
```

### Targeting players inside an event

Use `run_as` to execute actions for all players in range or with a minimum participation:

```yaml
run_as:
  mode: event_participants   # only players who participated
  value: 50                  # minimum participation required
  actions:
    - 'message: message=<gold>Top participant bonus!'

run_as:
  mode: event_in_range       # all players physically in range
  value: 0
  actions:
    - 'title: title=<red>Danger!'
```

`mode` values:
- `event_in_range` — players within the event's range (+ `value` extra blocks)
- `event_participants` — players with at least `value` participation points
- `online` — all online players

### Event states

| State | Meaning |
|---|---|
| `NOT_STARTED` | Waiting for conditions + cooldown |
| `ACTIVE` | Running |
| `COMPLETED` | Finished successfully, cooldown counting |
| `FAILED` | Stopped with failure, cooldown counting |
| `DISABLED` | Permanently disabled until re-enabled |

Check state with the `event_state` condition. Trigger manually with `start_event`.

### Cross-event orchestration

```yaml
# Chain: completing event A starts event B
onFinish:  # or in a stage's onFinish
  start_event: event=event_b

# Meta-event: advance a parent event's stage from a sub-event
onFinish:
  stage: id=meta_event; stage=2
```

---

## 8. Stages

Stages are numbered sections inside `stages:`. They execute **in ascending numeric order** (1 → 2 → 3 …). The stage number is arbitrary — gaps are allowed; the system finds the next-highest ID.

### Stage structure

```yaml
stages:
  1:
    # Optional message sent to the player/event when this stage starts
    startMessage: "<yellow>Stage 1 begins!"
    # Optional message sent when this stage completes
    completeMessage: "<green>Stage 1 done!"

    # Conditions that must pass for this stage to be completable (rarely needed)
    conditions:
      permission: permission=questsxl.vip

    # Actions fired when this stage starts
    onStart:
      - 'show_ibc: ibc=dungeon_door_open'
      - 'message: message=<aqua>Find the ancient artifact.'

    # The objectives for this stage
    objectives:
      location:
        location:
          x: 350
          y: 72
          z: -1200
          world: Erethon
        range: 5
        onComplete:
          - 'message: message=<green>You found it!'

    # Actions fired when ALL objectives are complete (just before advancing)
    onFinish:
      - 'hide_ibc: ibc=dungeon_door_open'
```

### Objective callbacks

Every objective supports `onComplete` (and some support `onFail`). These are lists of actions:

```yaml
objectives:
  kill_mob:
    mob: goblin
    onComplete:
      - 'event_participation: id=goblin_hunt; amount=10'
      - 'message: message=<green>Goblin slain! +10 participation'
  location:
    location:
      x: 100
      y: 64
      z: 200
    range: 3
    onComplete:
      - 'play_dialogue: dialogue=npc_arrival_speech'
```

### Optional objectives

Mark an objective as optional so stage completion doesn't require it:

```yaml
objectives:
  kill_mob:
    mob: bonus_enemy
    optional: true    # does not block stage completion
    onComplete:
      - 'give_item: item=erethon:bonus_loot; amount=1'
```

---

## 9. Objectives Deep Dive

### Blocking vs. flowing progression

| Objective | Use case |
|---|---|
| `instant` | Stage fires `onFinish` the moment it starts (pure action stage) |
| `impossible` | Stage never auto-completes; use `stage` action to advance manually |
| `wait: duration=30` | Wait 30 seconds then advance |
| `kill_mob`, `location`, etc. | Standard player-driven completion |

### Cancellable objectives

Several objectives support `cancel: true` to **prevent the triggering event** from happening in the vanilla world:

```yaml
objectives:
  pickup_item:
    item: 'erethon:key_fragment'
    cancel: true   # item does NOT go into the player's inventory
```

Objectives with cancel support: `block_interact`, `consume_item`, `drop_item`, `pickup_item`, `sleep`, `location`.

### The `server_command` objective

Allows command blocks or external plugins to trigger objective completion:

```yaml
objectives:
  server_command:
    identifier: q trigger minecart_arrived
```

Then in a command block: `/q trigger minecart_arrived`

---

## 10. Locations (QLocation)

Most actions and objectives accept a `location` parameter. Prefer named locations for authored world positions that will be placed or adjusted in game. Named locations live in the source-controlled `locations.yml` content file; they are not runtime database state.

### Named locations

Named locations live in `plugins/QuestsXL/locations.yml` and are shared by runtime content, Hermes, in-game editors, local AI tooling, and the dev-branch content workflow:

```yaml
spawn_mob:
  mob: copper_warden
  location:
    ref: event.Arvisburg_OverchargedWarden.boss_spawn
```

Coordinates alongside `ref` are offsets from the stored point. Use `event.<event-id>.center` for the event center and `event.<event-id>.<descriptive-name>` for other event points. Never invent final coordinates when an editor can capture them:

```text
/q event <event-id> location set center
/q event <event-id> location set boss_spawn
/q location set <global-id>
```

References are registered while content loads, even before coordinates exist. These IDs appear as **Not set** in Hermes and in command completion, so content can be authored first and positioned later. They remain runtime-invalid until an editor captures or enters coordinates.

See [named-locations.md](named-locations.md) for the complete command and local API reference.

### Absolute coordinates

```yaml
location:
  world: Erethon   # optional; defaults to server's main world
  x: 1337
  y: 64
  z: 420
```

Short inline form:
```
spawn_mob: mob=troll; x=1337; y=64; z=420; w=Erethon
```
(`w` = world in short form)

### Relative coordinates (offset from executing entity)

Prefix any coordinate with `~` to make it relative to the player's / event's current position:

```yaml
spawn_mob:
  mob: shadow_clone
  location:
    x: ~0
    y: ~0
    z: ~5    # 5 blocks ahead on Z axis

teleport: x=~0; y=~1; z=~0   # teleport one block up
```

### Random scatter

```yaml
spawn_mob:
  mob: forest_animal
  location:
    x: 1000
    y: 64
    z: 1000
    randomxz: 30   # random offset up to ±30 blocks on X and Z
    randomy: 5     # random offset up to ±5 blocks on Y
```

---

## 11. Scores — Tracking State

Scores are integer counters used to track progress, trigger branching, and gate rewards.

### Scopes

| Scope | Lifetime | Use for |
|---|---|---|
| `player` | Per-player, permanent | Player-specific progress, reputation, unlock flags |
| `event` | Per-event-instance, reset on restart | Kill counters, threat meters, damage tallies |
| `global` | Server-wide, permanent | World state, server-wide flags, meta-progress |

### Modifying scores

```yaml
# Add 1 to event score 'threat'
score: score=threat; value=1; operation=add; scope=event

# Set global score 'dragon_defeated' to 1
score:
  score: dragon_defeated
  value: 1
  operation: set
  scope: global
```

Operations: `add`, `remove`, `set`, `reset`

### Checking scores

```yaml
conditions:
  player_score: score=reputation; value=50    # player has ≥50 reputation
  global_score: score=dragon_defeated; value=1  # dragon has been defeated
```

### Example: escalating event threat

```yaml
# In objectives' onComplete:
onComplete:
  - 'score: score=threat; value=10; operation=add; scope=event'

# In onUpdate (checks every 5s):
onUpdate:
  checkThreat:
    type: spawn_mob
    mob: reinforcement
    location:
      x: ~0; y: ~0; z: ~0
    conditions:
      event_score: score=threat; value=50  # spawn reinforcements if threat ≥ 50
```

> **Note:** For counters of a single event run, use the `score` action with `scope: event` and the `event_score` condition. They start at 0 in every run, while global scores keep their value when a run is interrupted.

---

## 12. World Features

### 12.1 Regions

Regions are **named 3D bounding boxes** defined in `regions.yml` and managed via `/q region`. They are different from Factions regions.

#### Region flags

| Flag | Effect |
|---|---|
| `PROTECTED` | Players cannot build or destroy blocks inside (default for new regions) |
| `INVINCIBLE` | Entities inside are immune to damage |
| `INVISIBLE` | Players inside the region are invisible to players outside |
| `INSTANCED` | All players outside the quest group are invisible to players inside |

#### Using regions in scripts

```yaml
# Objective: player must enter a region
objectives:
  enter_region: region=throne_room

# Objective: player must leave a region
objectives:
  leave_region: region=starting_zone

# Condition: is the player currently in a region?
conditions:
  region: region=safe_zone
```

#### Instanced regions

A region with `instanced: true` uses an `InstanceTemplate` (ID: `region_<regionId>`). Each quest group gets an isolated copy of the region's block state. Changes one player makes are invisible to other players. Set up via `/q region`.

### 12.2 Instanced Block Collections (IBCs)

An **IBC** is a set of pre-captured block states that can be sent to individual players, creating a **client-side only** illusion of block changes without modifying the actual world.

Players **collide with** IBC blocks as if they were real; the IBC is their complete reality.

#### States

- **Shown** — the "changed" state (e.g., gate open, door blown off hinges)
- **Hidden** — the "default" state (e.g., gate closed)
- **Reset** — restores the real world blocks

#### IBC actions

```yaml
# Show the "open" state
show_ibc: ibc=castle_gate

# Show the "closed/original" state
hide_ibc: ibc=castle_gate

# Restore real-world blocks (removes the illusion)
reset_ibc: ibc=castle_gate
```

#### Creating IBCs in-game

1. `/q ibc create <name>`
2. `/q ibc pos1` and `/q ibc pos2` (like WorldEdit)
3. Build the **shown** state in-world, then `/q ibc saveShown`
4. Build the **hidden** state, then `/q ibc saveHidden`
5. `/q ibc save`

> **Keep IBC bounds as tight as possible** — every block (including air) is sent to the client.

#### Typical quest usage

```yaml
stages:
  1:
    onStart:
      - 'show_ibc: ibc=ruin_walls'      # player sees a ruined version
    objectives:
      location:
        location: { x: 400, y: 65, z: -300 }
        range: 3
    onFinish:
      - 'reset_ibc: ibc=ruin_walls'     # restore the real world view
```

### 12.3 World Interactions

World Interactions are **location-based objective holders** stored in `plugins/QuestsXL/interactions/*.yml`. They are always active (not tied to a quest/event) and activate when any player enters their radius.

```yaml
# interactions/docks_crane.yml

crane_lever:
  world: Erethon
  x: 450.5
  y: 72.0
  z: 880.0
  radius: 8.0
  repeatable: true          # can be used repeatedly (default)
  objectives:
    block_interact:
      location:
        x: 450
        y: 72
        z: 880
        world: Erethon
      onComplete:
        - 'show_ibc: ibc=crane_arm_up'
        - 'message: message=<gray>The crane arm rises.'

ancient_altar:
  world: Erethon
  x: 1000.0
  y: 80.0
  z: -500.0
  radius: 15.0
  repeatable: false         # one-time discovery per character
  objectives:
    location:
      location:
        x: 1000
        y: 80
        z: -500
        world: Erethon
      range: 3
      onComplete:
        - 'message: message=<light_purple>You sense ancient power here...'
        - 'start_quest: quest=ancient_altar_quest'
```

- `repeatable: false` — once all objectives complete, the interaction is locked for that character forever.
- Multiple interactions can be in the same file.
- Radius should be **as small as reasonable** for performance.

### 12.4 Points of Interest & Explorables

Points of Interest (POIs) are discoverable world locations. They belong to **ExplorationSets** and are tracked per-character.

POIs are created and managed via commands (`/q poi`). They have:
- A `displayName` translation key
- A `flavourText` translation key
- A `parentSet` (the ExplorationSet they belong to)
- A `radius` for discovery detection
- Optional `conditions` (gate discovery)
- Optional `rewardActions` (fired on discovery)

When a player enters a POI's radius and all conditions pass, discovery is triggered and the level-up sound plays.

### 12.5 Instanced Areas

For the short content-team workflow for rentable apartments, see [Creating and Managing Apartments](apartments.md).

Instanced areas give each player (or group) their **own isolated copy** of a region's block state. Block changes made inside an instance are persisted per-character and invisible to other players.

- Enabled by setting `instanced: true` on a QRegion.
- The `InstanceTemplate` ID is automatically `region_<regionId>`.
- Use this for personal housing, solo dungeons, or persistent world state per character.
- Managed via `/q region` commands.

---

## 13. Dialogues & Cutscenes

Dialogues and cutscenes are separate content systems referenced from actions.

```yaml
# Start a dialogue (defined in a separate dialogue file)
play_dialogue: dialogue=blacksmith_intro

# Play a cutscene (defined via the cutscene tool)
play_cutscene: cutscene=city_arrival_cinematic
```

Next to the NPC (`npcId`, 8 blocks) a click shows the next line. Without a click it follows after its delay, but never before there was time to read it. Without the NPC, the delay counts exactly, or the reading time if there is none. Answers always wait for the player. Keep lines below 190 characters, at most four options per stage, and hints to a few words.

Dialogues can contain branching choices that trigger `start_quest` or `stage` actions internally. If a referenced dialogue does not exist, loading will fail with an error.

---

## 14. Periodic Quests (Daily / Weekly)

Configured in `plugins/QuestsXL/periodicQuests.yml`. All players share the same rotation.

```yaml
daily:
  enabled: true
  count: 3
  resetTime: "06:00"
  questPool:
    - daily_kill_goblins
    - daily_gather_herbs
    - daily_patrol_roads
  completionRewards:
    - 'message: message=<gold>All daily quests complete! Bonus reward earned.'
    - 'give_item: item=erethon:daily_chest; amount=1'

weekly:
  enabled: true
  count: 2
  resetDay: "MONDAY"
  resetTime: "06:00"
  questPool:
    - weekly_dungeon_clear
    - weekly_crafting_challenge
  completionRewards:
    - 'give_item: item=erethon:weekly_chest; amount=1'
```

Quests in the pools must exist as normal quest files. Players view their daily/weekly quests via `/qxl daily`.

---

## 15. Design Patterns

### Pattern 1 — Linear narrative quest

The simplest structure: speak to NPC → go somewhere → kill something → return → reward.

```yaml
stages:
  1:
    onStart:
      - 'play_dialogue: dialogue=merchant_start'
    objectives:
      instant:          # stage completes immediately; dialogue handled the "task"
  2:
    objectives:
      kill_mob:
        mob: bandit_camp_leader
    onFinish:
      - 'message: message=<green>You defeated the bandit leader!'
  3:
    objectives:
      location:
        location: { x: 200, y: 64, z: 300 }
        range: 5
```

### Pattern 2 — Branching quest via `stage` action

Use an `impossible` objective to block auto-progression and let a dialogue or action choose the branch.

```yaml
stages:
  1:
    objectives:
      impossible:       # never auto-completes
    onStart:
      - 'play_dialogue: dialogue=choice_dialogue'
      # The dialogue internally calls:
      # stage: id=branching_quest; stage=10  (good path)
      # stage: id=branching_quest; stage=20  (evil path)

  10:                   # good path
    objectives:
      location: ...
  20:                   # evil path
    objectives:
      kill_mob: ...
```

### Pattern 3 — Event with participation rewards

```yaml
onUpdate:
  run_as:
    mode: event_in_range
    value: 0
    actions:
      - 'objective_display: id=my_event; text=<red>Defeat the horde!'

stages:
  1:
    objectives:
      kill_mob:
        mob: horde_grunt
        radius: 60
        onComplete:
          - 'event_participation: id=my_event; amount=20'
          - 'score: score=kills; value=1; operation=add; scope=event'
```

### Pattern 4 — Multi-stage event with escalation

```yaml
stages:
  1:
    onStart:
      - 'spawner: spawner=wave_1'
    objectives:
      kill_mob: { mob: wave_1_enemy, radius: 80 }
    onFinish:
      - 'message: message=<red>Wave 2 incoming!'
      - 'run_as: { mode: event_in_range, value: 0, actions: ["title: title=<bold><red>WAVE 2"] }'
  2:
    onStart:
      - 'spawner: spawner=wave_2'
    objectives:
      kill_mob: { mob: wave_2_boss, radius: 80 }
```

### Pattern 5 — IBC-gated area reveal

Show a "ruined" version of a building to a player on a quest, hide it from everyone else.

```yaml
stages:
  1:
    onStart:
      - 'show_ibc: ibc=village_before_attack'  # player sees pre-attack state
    objectives:
      location:
        location: { x: 500, y: 65, z: -200 }
        range: 5
    onFinish:
      - 'hide_ibc: ibc=village_before_attack'  # show the current (attacked) state
      - 'play_dialogue: dialogue=village_elder_horror'
```

### Pattern 6 — Delayed atmospheric actions

```yaml
onStart:
  intro:
    type: delay
    duration: 2
    actions:
      - 'title: title=<dark_red>Something stirs...'
  ambience:
    type: repeat
    delay: 30
    repetitions: 5
    actions:
      - 'run_as: { mode: event_in_range, value: 0, actions: ["message: message=<gray><italic>You hear distant growls."] }'
```

### Pattern 7 — Score-driven boss spawn

```yaml
# In stage objectives' onComplete:
onComplete:
  - 'score: score=altars_lit; value=1; operation=add; scope=event'

# In a separate stage triggered manually:
stages:
  1:
    objectives:
      impossible:
    onStart:
      - 'message: message=<aqua>Light all three altars to summon the guardian.'
  # A separate action (e.g. run_as in onUpdate) checks the score and calls:
  # stage: id=altar_event; stage=2
  2:
    onStart:
      - 'spawn_mob: mob=altar_guardian; x=~0; y=~0; z=~0'
    objectives:
      kill_mob: { mob: altar_guardian }
```

### Pattern 8 — Global macros for common rewards

Define once in `macros/rewards.yml`:
```yaml
# macros/rewards.yml
give_gold_reward:
  give_item: item=erethon:gold_coin; amount=$1
  message: message=<gold>You received $1 gold coins!

give_exp_reward:
  job_exp: min=$1; max=$1
  message: message=<aqua>+$1 job experience!
```

Use everywhere:
```yaml
onFinish:
  call_give_gold_reward: "50"
  call_give_exp_reward: "200"
```

---

## 16. Complete Examples

### Example A — Complete quest: "The Lost Shipment"

```yaml
# quests/trade/lost_shipment.yml

displayName: "questsxl.quest.lost_shipment.name"
description: "Recover stolen trade goods from the bandits."

conditions:
  completed_quest: quest=merchant_introduction
  attribute: id=character_level; min_value=5

onStart:
  - 'message: message=<yellow>Merchant Aldric: Find my stolen goods at the bandit camp!'
  - 'set_tracked_quest: quest=lost_shipment; priority=5'

stages:
  1:
    startMessage: "<aqua>Travel to the bandit camp."
    onStart:
      - 'show_ibc: ibc=bandit_camp_active'
    objectives:
      location:
        location:
          world: Erethon
          x: 1500
          y: 75
          z: -600
        range: 15
        onComplete:
          - 'message: message=<gray>You spot the stolen crates.'

  2:
    startMessage: "<red>Defeat the bandit captain."
    objectives:
      kill_mob:
        mob: bandit_captain
        onComplete:
          - 'message: message=<green>The bandit captain has fallen!'
          - 'show_ibc: ibc=bandit_camp_defeated'

  3:
    startMessage: "<aqua>Retrieve the shipment crate."
    objectives:
      block_interact:
        location:
          world: Erethon
          x: 1498
          y: 76
          z: -602
        onComplete:
          - 'message: message=<green>Shipment recovered!'

  4:
    startMessage: "<aqua>Return to Merchant Aldric."
    objectives:
      location:
        location:
          world: Erethon
          x: 200
          y: 64
          z: 150
        range: 5
    onFinish:
      - 'reset_ibc: ibc=bandit_camp_active'
      - 'reset_ibc: ibc=bandit_camp_defeated'

onFinish:
  - 'message: message=<gold>Quest complete! Aldric thanks you warmly.'
  - 'give_item: item=erethon:gold_coin; amount=30'
  - 'job_exp: min=400; max=400'
  - 'permission: permission=questsxl.faction.merchant_trusted; action=add'
```

### Example B — Complete event: "Goblin Raid"

```yaml
# events/goblin_raid.yml

displayName: "questsxl.event.goblin_raid.name"

startLocation:
  world: Erethon
  x: 800
  y: 64
  z: -400

cooldown: 7200
range: 80
canActivateRange: 40

startConditions:
  players_in_range:
    event: goblin_raid
    min_players: 1
    max_players: 100
    mode: in_range_event
  time: minHour=18; maxHour=23

onStart:
  run_as:
    mode: event_in_range
    value: 0
    actions:
      - 'title: title=<red><bold>GOBLIN RAID; subtitle=<gray>Defend the village!'
      - 'message: message=<red>A goblin horde charges from the forest!'

onUpdate:
  run_as:
    mode: event_in_range
    value: 0
    actions:
      - 'objective_display: id=goblin_raid; text=<red>Slay the goblin horde!'

rewards:
  0:
    - 'message: message=<gray>The raid has ended.'
  50:
    - 'give_item: item=erethon:goblin_ear; amount=1'
    - 'job_exp: min=100; max=200'
  200:
    - 'give_item: item=erethon:hero_medal; amount=1'
    - 'job_exp: min=300; max=500'

stages:
  1:
    onStart:
      - 'spawner: spawner=goblin_wave_1'
    objectives:
      kill_mob:
        mob: goblin_grunt
        radius: 100
        onComplete:
          - 'event_participation: id=goblin_raid; amount=15'
      kill_mob_2:
        type: kill_mob
        mob: goblin_archer
        radius: 100
        onComplete:
          - 'event_participation: id=goblin_raid; amount=20'
    onFinish:
      - 'run_as: { mode: event_in_range, value: 0, actions: ["message: message=<yellow>The first wave is down!"] }'

  2:
    onStart:
      - 'spawner: spawner=goblin_wave_2'
      - 'run_as: { mode: event_in_range, value: 0, actions: ["title: title=<dark_red>Elite Goblins!"] }'
    objectives:
      kill_mob:
        mob: goblin_shaman
        radius: 100
        onComplete:
          - 'event_participation: id=goblin_raid; amount=50'
      kill_mob_2:
        type: kill_mob
        mob: goblin_warchief
        radius: 100
        onComplete:
          - 'event_participation: id=goblin_raid; amount=100'
```

---

## 17. Common Mistakes

| Mistake | Fix |
|---|---|
| Using legacy `&a` colour codes | Use MiniMessage: `<green>`, `<gold>`, `<bold>` etc. |
| Forgetting to quote item IDs with colons | `item: 'erethon:my_sword'` — the colon requires quotes |
| Relative coords without `~` | `x: ~5` means 5 blocks offset; `x: 5` means absolute coordinate 5 |
| Calling the same macro key twice | Add a numeric suffix: `call_my_macro_2: "args"` |
| Large IBC bounding boxes | Minimise the selected area to only changed blocks |
| Mismatched stage IDs | Stage numbers are unique integers; any gap is fine but there must be a next-highest to auto-progress |
| `run_as` in a quest (vs event) | `run_as` modes `event_in_range` / `event_participants` only work in events |
| Forgetting `scope` on the `score` action | Default scope is `player`; for event-scoped counters use `scope=event` |
| Not using `impossible` for manual-advance stages | Without `impossible`, the stage will auto-complete if objectives are empty |
| Putting translation keys without plugin prefix | Translation keys in code must be prefixed: `questsxl.quest.my_quest.name` |
| Nested macro disambiguation | Use `_2`, `_3` suffix on `call_` keys, never duplicate bare `call_` keys |
| Setting `giveAllRewards: false` unintentionally | The default is `true`; only set it to `false` if you want exclusive tier rewards |

---

## Quick-Reference Checklist

Before submitting a quest or event file, verify:

- [ ] File name matches the intended ID (no spaces, lowercase with underscores)
- [ ] All item IDs with colons are quoted in YAML (`'namespace:id'`)
- [ ] MiniMessage is used for all colour/formatting (not `&`)
- [ ] All `call_*` macro invocations have unique keys in their section
- [ ] All referenced dialogues, cutscenes, mobs, items, IBCs, and spawners exist
- [ ] Stages are numbered starting from 1 and have at least one objective
- [ ] Events have a valid `startLocation` with an existing world
- [ ] Conditions reference valid quest IDs, region IDs, etc.
- [ ] Rewards in events are under numbered keys (participation thresholds)
- [ ] Translation keys use the full `questsxl.` prefix

---

*For the complete, authoritative lists of all available actions, conditions, and objectives with full parameter documentation, see `/docs/actions.md`, `/docs/conditions.md`, and `/docs/objectives.md`.*

