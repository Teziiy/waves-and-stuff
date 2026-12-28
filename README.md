<div align="center">

<img src="branding/page/logo.webp" alt="Waves & Stuff" width="100%">

**Calm waves for every ocean beach in Minecraft.**

[**Get it on Modrinth**](https://modrinth.com/mod/waves-and-stuff)

<img src="branding/page/hero.webp" alt="Waves rolling up a beach at sunrise" width="100%">

</div>

A swell rises offshore, breaks into foam, slides up the sand and drains away, leaving the beach damp behind it.
The waves are simulated as moving water: they pile up, flow around what you build and run back when something is in the way.
Run through one and it foams and splashes around your feet. Only water that belongs to an ocean gets them. Ponds and lakes stay still.

<div align="center">

<img src="branding/page/feet.webp" alt="Slow motion: foam bursts around the feet of a player running through a wave" width="100%">

<img src="branding/page/build.webp" alt="Time lapse: a sandcastle goes up while the waves keep coming" width="100%">

<img src="branding/page/rock.webp" alt="Slow motion: a wave breaks on a rock" width="100%">

<img src="branding/page/net.webp" alt="Foam spreading over the sand, seen from above" width="49%"> <img src="branding/page/stand.webp" alt="A wave parts around the legs of a player standing on the beach" width="49%">

<img src="branding/page/moon.webp" alt="Waves washing round a campfire on the beach under the moon" width="49%"> <img src="branding/page/jetty.webp" alt="Waves rolling in under a wooden jetty at dusk" width="49%">

<img src="branding/page/shaders.webp" alt="The same wave with and without shaders" width="100%">

<img src="branding/page/race.webp" alt="Two players sprint side by side, one with the mod on and one with it off, and stay level" width="100%">

</div>

## Requirements

- Minecraft Java Edition 26.4 or 26.4.1
- Fabric Loader 0.20.0 or newer, on Java 25
- [Fabric API](https://modrinth.com/mod/fabric-api)
- Optional: Sodium and Iris. With a shader pack on, the waves use that pack's own water
- Optional: Mod Menu, for a settings button in its list
- Optional: Water & Stuff (not released yet). The waves become part of its water

Client-side only. No blocks change, nothing is sent to or needed on the server, and the waves never affect how players move.

## Settings

Press **H** in a world, or use the settings button in Mod Menu. Every setting is there in one scrolling list, and changes
count straight away. The key can be changed in the game's controls.

The settings are kept in `config/waves-and-stuff.json`, which can also be edited by hand: it is re-read within two seconds
of saving.

| Setting | Default | Meaning |
| --- | --- | --- |
| `enabled` | `true` | Turn the waves on or off |
| `waveHeight` | `0.8` | Tallest swell, in blocks (0 to 2) |
| `secondsBetweenWaves` | `9` | Time between waves (7 to 60) |
| `spillDistance` | `6` | How far water slides over land, in blocks (0 to 9) |
| `foam` | `1` | Amount of white water (0 to 2) |
| `radius` | `44` | Distance around you that has waves (16 to 80) |
| `splashes` | `true` | Droplets where waves hit walls and feet |
| `footsteps` | `true` | Foam around players' feet as they go through the waves |
| `quietShore` | `true` | Mutes the game's own sand and water sounds within 16 blocks of the waves |

## Building

`./gradlew build` makes the mod's jar in `build/libs`. Raise `mod_version` in `gradle.properties` for a new version;
`./gradlew release` then keeps a copy in `releases` and never overwrites an old one.

`./gradlew runWaveTest` (add `-Pshaders` for Iris) builds a test beach in the game and saves pictures of it.

`./gradlew runWaveTest -Psettings` works the settings menu instead, with real key presses, scrolling and clicks,
by itself and through Mod Menu.

`bash src/offlinetest/run.sh` checks without the game that the waves never blink and that feet leave foam (first run
`./gradlew testCommand` and `bash branding/tide/build.sh`).

`bash src/devtest/walk.sh` plays the same key presses in the game with the mod and without it (walking, sprinting, jumping,
sneaking, swimming, standing still) and checks that the player is in exactly the same place on every tick.

## The page's pictures

[`MODRINTH.md`](MODRINTH.md) is the source of the Modrinth page, and `python branding/curseforge.py` makes the CurseForge
page, [`CURSEFORGE.html`](CURSEFORGE.html), from it. Its clips are filmed in the game by scripts in
[`branding/capture`](branding/capture), then graded and framed by [`branding/tide`](branding/tide), which also draws the
section headers and the icon with the mod's own wave code.

```
./gradlew testCommand                # once, and after changing any Java
bash branding/capture/all.sh         # shoots every clip (needs a shader pack in run-test/shaderpacks)
bash branding/tide/build.sh          # the wave code, for the artwork
python branding/tide/finish.py       # clips
python branding/tide/paint.py --save # headers
python branding/tide/signs.py        # wooden signs and the closing picture
python branding/tide/icon.py --save  # icon
python branding/capture/flicker.py branding/page/*.webp  # nothing may blink
```

Footage filmed with [Complementary Reimagined](https://modrinth.com/shader/complementary-reimagined) by EminGT.

## Licence

[MIT](LICENSE)
