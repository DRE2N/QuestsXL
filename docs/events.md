**Events** sind ein wichtiger Bestandteil von QXL und ein guter Weg, Erethon lebendig wirken zu lassen. Events können so gut wie alle Actions, Objectives und Conditions nutzen. Im Gegensatz zu Quests sind Events nicht an einen Spieler (oder eine Gruppe) gebunden. Tatsächlich brauchen sie gar keinen Spieler und können theoretisch ganz von alleine ablaufen und abgeschlossen werden.

Events werden erstellt, in dem eine Datei im Ordner `events` angelegt wird. Der Datei-Name ist dabei - wie bei Quests auch - die ID des Events. Dateien im `events`-Ordner können wie gewohnt in Unterordnern sortiert werden.

## Grundlagen & Beteiligung
Events haben eine Position in der Welt und einen Radius. Spieler, die sich innerhalb des Radius des Events befinden, bekommen das Event angezeigt. Standardmäßig werden alle Actions des Events für alle Spieler innerhalb des Radius ausgeführt.

Durch Teilnehmen am Event sammeln Spieler Teilnahmepunkte. Diese können mithilfe der ``event_participation``-Action einem Spieler gegeben werden:
`event_participation: <event ID>;<Wert>`

In vielen Fällen ist es wahrscheinlich sinnvoller, Actions nur für Spieler auszuführen, die aktiv am Event teilnehmen. Dies kann mithilfe der ``run_as``-Action getan werden:
```yaml
sendMsgToGreatPlayers:
  type: run_as
  mode: event_participants
  value: 100 # Minimum-Participation-Wert
  actions:
    message: "<green>Du machst das toll!"
```
Events sind - genauso wie Quests - abgeschlossen, sobald sämtliche Objectives in der letzten Stage erfüllt sind. Genau wie bei Quests kann die `stage`-Action genutzt werden, um die aktuelle Stage zu ändern. 

Event-Belohnungen können über die ``rewards``-Sektion der Eventdatei vergeben werden, wobei sich diese auch nach der erreichten Beteiligung eines Spielers richten. Die Reward-Actions werden für alle Spieler ausgeführt, die sich je am Event beteiligt haben - sie müssen nicht in der Nähe sein. 

Es ist möglich, mit der ``start_event``-Action ein Event zu starten. Damit lassen sich Event-Ketten erstellen, in dem man diese einfach bei Abschluss eines Events aufruft. Genauso ist es so möglich, das das Abschließen einer Quest ein Event triggered. 

Mithilfe der ``stage``-Action ist es auch möglich, die Stage eines *anderen* Events zu ändern. So lassen sich z.B. große Meta-Events erstellen, die fortschreiten, wenn mehrere kleine Sub-Events abgeschlossen werden.

# Beispiel-Datei

Im Folgen eine sehr einfache Beispieldatei für ein Event:
```yaml
startLocation: # Position des Events in der Welt
  world: Erethon
  x: 1337
  y: 69
  z: 420
cooldown: 600 # Cooldown in Sekunden, bis das Event wieder spawnen kann. 
range: 32 # Größe des Events. Siehe oben bei der Begriffserklärung.
startConditions: # Diese Conditions müssen erfüllt sein, um das Event zu starten.
state: # Diese Sektion dient zum Speichern des Event-Status und sollte nicht geändert werden.
  state: NOT_STARTED
rewards:
  0: # Benötigte Event-Participation, um diese Actions auszuführen.
    # Actions
onUpdate:
 # Actions hier werden bei jedem Update (standardmäßig 5 Sekunden) des Events ausgeführt.
stages:
 # Wie Quests
```
## Procedural incidents

QuestsXL reads the optional `incidents.yml` beside `locations.yml`. It applies tags to existing named locations, then fills the slots in a recipe with compatible sites. A recipe has an ordinary QXL event body. The framework supplies its center and resolves each `incidentSite` location before the event loads.

```yaml
sites:
  - ref: example.ford
    tags: [roadside]
  - ref: example.clearing
    tags: [hideout]
siteGroups:
  - prefix: roadside.
    tags: [roadside]

recipes:
  missing-courier:
    automatic: false
    activationRange: 24
    durationSeconds: 300
    cooldownSeconds: 180
    slots:
      center:
        tags: [roadside]
      shelter:
        tags: [hideout]
        minDistance: 8
        within: 40
    event:
      displayName: "Missing Courier"
      range: 48
      stages:
        0:
          objectives:
            location:
              location:
                incidentSite: shelter
              range: 5
```

The IDs above are examples. Replace them with IDs from the named location registry. Prefix rules let a set of locations share tags without listing every location. A slot requires all its tags. Supporting slots select distinct sites in the same world and inside the event radius. Use `incidentSite` in a structured location section, including the `location` of an Aether `spawn_mob` action. Each binding is fixed for that run.

Use **Preview an incident** on the Hermes dashboard or `/qxl incident preview <recipe> [seed] [center]` to see the selected locations and the centers examined and rejected. `/qxl incident start <recipe> [seed] [center]` starts a run on currently available sites. Pass the preview seed and center to reproduce the choice when those sites are available. Both commands use the event admin permission.

Set `automatic: true` after testing. Automatic incidents require a nearby public adventurer and loaded sites. At most four incidents run at once. A run reserves its sites, expires after its configured duration or 45 seconds without nearby participants, and releases its event-owned mobs when it ends. Used sites then enter the recipe cooldown. Active runs and site cooldowns are in-memory. Reloading QuestsXL retires the active runs and reloads the catalog.

The preview checks tags and layout. Live starts also check availability, and Aether validates terrain and local population when a mob action executes.

### Incidents in living regions

A recipe with a `regional` section happens in the regions of Factions that nobody can claim, and can appear on the contract boards. Factions picks the region, the place and the enemies, so the recipe is not tied to named locations. It cannot be `automatic` as well.

```yaml
recipes:
  living_example:
    regional:
      task: hunt          # hunt, escort, rescue, scout, repair, recover, defend
      side: any           # any, home (the alliance of the region) or foreign (the others)
      group: any          # any, solo or group
      minThreat: 0        # 0 calm, 1 uneasy, 2 threatened, 3 occupied
      maxThreat: 3
      minutes: 8
      leader: false       # true if it needs a named leader
      themes: [bandits]   # empty for all enemies
      weight: 10
      abandonSeconds: 180
      reason: "en=Enemies were seen in {{region}}.; de=In {{region}} wurden Feinde gesehen."
```

`center` uses the tag `site`, all other slots the tag `spot`. These texts are filled in anywhere in the event: `{{enemy}}`, `{{archer}}`, `{{friend}}`, `{{level}}`, `{{count}}`, `{{few}}`, `{{region}}`, `{{theme_en}}`, `{{theme_de}}`, and with a leader `{{leader}}`, `{{leader_name}}`, `{{leader_name_en}}`, `{{leader_name_de}}`, `{{leader_health}}`, `{{leader_damage}}`, `{{leader_speed}}`, `{{leader_traits}}`. Anything else is an error.

The objective `use_prop` shows a block that is not part of the world and is done when someone right-clicks it, with `holdTime` after some seconds. It suits places that are picked at random. `escort_mob` lets a mob walk to a place while someone is with it.

Edit recipes in Hermes under **Incidents**. Regions, contracts and leaders are in **Factions → Living Regions**.

## Timed defense in Hermes

In **Events → New → Timed defense**, choose a named event center, approved attacker
approaches, defender positions, and Aether rosters. An optional rally point acts
as the attackers' home. Choose mobs whose existing Aether goals and teams suit
the encounter. Set the wave and level bounds, deadline, defender loss limit,
reward tiers, and optional follow-ups. A follow-up that should only start as
part of a chain can set `autoStart: false`.

The draft contains one `timed_defense` objective and uses the standard event
reward and outcome hooks. QXL derives the kill goal from the selected wave plan.
The event succeeds when every planned attacker is defeated before the deadline.
It fails when the deadline or defender loss limit is reached, or when a planned
mob cannot spawn. Safe footing is checked near each approved spawn point.

Use **Dry run** to validate the draft and see its planned waves, participation
tiers, and follow-ups. A fixed signed 32-bit seed repeats the same wave plan.
With no fixed seed, each live run chooses a new one. Enter the seed from a
reported run in the dry-run preview to reproduce its wave plan.

After publishing and starting a defense, use **Live run** in Hermes or
`/q event <id> trace` in game. The inspector shows the latest run's seed, progress,
queued work, death decisions, and participation. The trace is kept in memory
until the event starts again or its definition reloads.
