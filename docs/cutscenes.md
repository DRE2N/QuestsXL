# Cutscenes

Cutscenes are camera paths made from keyframes. Each keyframe stores a world
location, yaw, pitch, and a time in server ticks. QuestsXL interpolates the
position and rotation between them every tick. Twenty ticks are about one
second at normal server speed.

## Create a path in game

Stand at the desired starting camera position and look in the desired direction:

```text
/q cutscene create arrival
/q cutscene add 0
```

Move to the next camera position, then add a timed keyframe:

```text
/q cutscene add 40
/q cutscene add 100
/q cutscene overlay on
/q cutscene subtitle 20 50 <white>Welcome to the city
/q cutscene subtitle 72 25 <white>The gates are open
/q cutscene list
/q cutscene play
/q cutscene stop
/q cutscene save
```

Each tick must be greater than the previous one, and all keyframes must be in
the same world. A saved cutscene needs at least two keyframes. Use
`/q cutscene edit arrival` to make a draft of an existing path, then save it
again. `/q cutscene remove <index>` removes a point from the draft.
`/q cutscene removeSubtitle <index>` removes a subtitle.
`/q cutscene listScenes` lists saved paths.

Subtitles start at the specified tick and remain on the action bar for their
duration. They cannot overlap or extend beyond the last keyframe. Subtitle
text supports the same MiniMessage and translation syntax as other QuestsXL
messages. The overlay is optional and starts disabled. With it, subtitles are
larger and centered on the bottom bar. Keep them below about 60 characters.

To play a saved path for a player, use `/q cutscene play arrival` or the
`play_cutscene` action:

```yaml
play_cutscene:
  cutscene: arrival
```

The action's `runAfter` actions run after playback completes. Stopping a
cutscene early does not run them.

## File format

Cutscenes are stored in `plugins/QuestsXL/animations/cutscene_<id>.yml`.
The old `points` format is no longer loaded. A minimal path looks like:

```yaml
keyframes:
  - tick: 0
    world: world
    x: 0.0
    y: 80.0
    z: 0.0
    yaw: 0.0
    pitch: 0.0
  - tick: 40
    world: world
    x: 10.0
    y: 85.0
    z: 10.0
    yaw: 90.0
    pitch: -20.0
cameraOverlay: true
subtitles:
  - tick: 5
    duration: 30
    text: '<white>Welcome to the city'
```

The overlay item uses `questsxl:misc/cinematic_239` as its camera texture.
Merge `plugin/src/main/resources/resourcepack/assets/questsxl/textures/misc/cinematic_239.png`
into the active client resource pack at
`assets/questsxl/textures/misc/cinematic_239.png`. The bundled mask gives
approximately 2.39:1 framing on a 16:9 display. Minecraft stretches this
static texture to other display shapes, so their visible aspect ratio varies.
The player's original helmet is restored on normal completion and from the
saved recovery marker after an unexpected shutdown.

Every cutscene fades to black before it starts, waits behind the black screen
until the client has received the chunks the camera looks at, fades in and only then starts to move. The end
does the same on the way back, and `runAfter` actions run once the screen is
clear. Start and end take at most three seconds each, longer only if the client does not see the camera yet. The
fade is a title, so a title sent at the same moment replaces it. Players without
the resource pack see no fade, but the flight still waits for the chunks.

The player returns to their previous location and game mode when playback
finishes or is stopped. The camera entity is removed on completion, logout,
world change, death, or plugin shutdown.

Before switching to spectator mode, QuestsXL saves a recovery marker with the
player's previous game mode and location in their player data. If the server
stops unexpectedly, the next join restores that state and clears the marker.
