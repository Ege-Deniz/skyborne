<p align="center">
  <img src="docs/art/hero.gif" alt="Skyborne: a block-pixel dragon breathing embers across a halftone sky" width="100%">
</p>

<p align="center">
  <code>[ MINECRAFT JAVA 26.3 ]</code>&nbsp;
  <code>[ NEOFORGE 26.3.0 ]</code>&nbsp;
  <code>[ GECKOLIB 5.5 ]</code>&nbsp;
  <code>[ JAVA 25 ]</code>&nbsp;
  <code>[ PHASE 01 / 09 ]</code>
</p>

<h3 align="center"><em>Not a mount. A dragon that is yours.</em></h3>

<p align="center">
Skyborne is a Minecraft mod about finding a wild dragon, earning its trust,<br>
raising it from an egg, and learning to fly together.
</p>

---

## The idea

There are a lot of dragon mods. Players keep telling the same three stories about them:

| What players say | What Skyborne does about it |
|---|---|
| *"Flying feels like steering a boat"* | Momentum flight: dives build speed, climbs spend it, the dragon banks into turns on its own. An **Easy** mode for everyone, an **Ace** mode for barrel rolls. |
| *"My dragon is a dumb horse with wings"* | A **trust bond** from 0 to 100, earned by feeding, flying and healing. Personalities rolled at hatch: Brave, Shy, Playful, Lazy, Greedy. |
| *"It burned my base down"* | **No griefing by default.** Breath leaves blocks alone unless a server turns it on. |

## Seven pillars

```
01  FLIGHT     the best flying in Minecraft: momentum, auto-banking, no motion sickness
02  BOND       trust unlocks riding (30), breath on command (50), tricks (80)
03  BRAINS     follow, stay, wander, guard, go home; never stuck in a 1-block hole
04  LIFE       egg → hatchling → juvenile → adult, with inherited colours and rare mutations
05  SPECIES    one breath and one mobility skill each, so every dragon flies differently
06  WORLD      sea-stack nests, wild flocks, a riders' academy, a field guide that fills in
07  BUILT      newest Minecraft, multiplayer-safe, config for everything
```

## Field guide

Six species on the drawing board. Every one has its own sky, its own weather and its own way of moving.

<p align="center">
  <img src="docs/art/field-guide.png" alt="Six collectible species cards: Nightglide, Cinderhorn, Tidewyrm, Rimeback, Twinstorm, Thornquill" width="100%">
</p>

| No. | Species | Class | Breath | Skill | Hatches in |
|---|---|---|---|---|---|
| 01 | **Nightglide** | Shadow | Plasma bolt | Stealth dive | Night cliffs |
| 02 | **Cinderhorn** | Boulder | Lava spit | Ground slam | Volcano rims |
| 03 | **Tidewyrm** | Tidal | Scalding jet | Deep dive | Open ocean |
| 04 | **Rimeback** | Frost | Ice path | Endless glide | Snow peaks |
| 05 | **Twinstorm** | Storm | Lightning arc | Cloud dash | Thunderheads |
| 06 | **Thornquill** | Spike | Spine volley | Spin shield | Meadow hills |

> Species are concepts for now. Names and stats will change as they get built.

## Flight plan

<p align="center">
  <img src="docs/art/flight-plan.png" alt="Roadmap drawn as a dotted flight path through ten waypoints" width="100%">
</p>

| | Phase | You get |
|---|---|---|
| ■ | **00 Setup** | The mod loads in Minecraft 26.3 |
| ■ | **01 First dragon** | A dragon you can tame, sit, breed and walk with |
| ◆ | **02 Flight** | Saddle, riding, Easy flight with momentum and banking |
| □ | **03 Bond** | Trust meter, commands, the whistle |
| □ | **04 Breath** | Charged breath, limited shots, dogfights |
| □ | **05 Life cycle** | Eggs, growth stages, genetics |
| □ | **06 Real art** | Hand-made Blockbench model and animations |
| □ | **07 Species** | The field guide comes to life |
| □ | **08 World** | Nests, the academy, wild flocks |
| □ | **09 Ace + polish** | Advanced flight, sound, particles |

## What works today

- **Find one:** spawn egg in the *Skyborne Dragons* creative tab.
- **Tame it:** offer raw or cooked fish. About one in three tries wins it over (hearts mean yes, smoke means not yet).
- **Keep it:** right-click with an empty hand to make it sit or stand. Fish heals it.
- **Raise more:** feed two tamed dragons to breed them. The baby is already yours.
- **It has your back:** it attacks what hurts you and what you hit, and it leaves your other pets, creepers and armor stands alone.
- **Clumsy-proof:** hitting your own dragon does nothing unless you sneak.

The current model is a placeholder; Phase 6 replaces it.

## Run it

You need **Java 25** (on a Mac: `brew install openjdk@25`).

```bash
git clone https://github.com/Ege-Deniz/skyborne.git
cd skyborne
./gradlew runClient
```

On macOS, point Gradle at Java 25 first:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@25
```

`./gradlew build` puts the mod jar in `build/libs/`. It needs [GeckoLib](https://modrinth.com/mod/geckolib) 5.5.7 or newer next to it in your `mods` folder.

## How it's made

```
src/main/java/dev/skyborne/
  entity/      DragonEntity: AI, taming, breeding, animation states
  client/      GeckoLib renderer
  registry/    entities, items, creative tab, tags
  config/      server-synced settings (griefing is off by default)
src/main/resources/assets/skyborne/
  geckolib/    model and animations
tools/
  gen_placeholder_dragon.py   writes the placeholder model, texture and animations
  art/                        writes every image in this README
docs/
  DESIGN.md    research, pillars and the full plan
  art/         generated art
```

### The art is code

Every image here is drawn by [`tools/art/make_art.py`](tools/art/make_art.py): no stock art and no AI images. A dragon silhouette is built from curves, sliced into Minecraft-style block pixels and set against a sky of halftone dots. The idea in one line: **the dragon is made of blocks, the sky is made of light.**

```bash
python3 tools/art/make_art.py --fonts <folder with the fonts>
```

It needs Python 3 with Pillow and NumPy, plus [Instrument Serif](https://fonts.google.com/specimen/Instrument+Serif) and [Geist Mono](https://fonts.google.com/specimen/Geist+Mono) (both under the SIL Open Font License, not included here).

## Credits

- Built on [NeoForge](https://neoforged.net) and [GeckoLib](https://github.com/bernie-g/geckolib).
- Type: Instrument Serif and Geist Mono.
- Visual direction drawn from halftone-sky, pixel-sky and serif-plus-mono editorial references in my design library.
- Inspired by the feeling of the dragon films everyone grew up with. All species, names and art here are original.

Skyborne is a fan project. It is not affiliated with Mojang, Microsoft or DreamWorks.

<p align="center"><br><img src="docs/art/icon.png" width="96" alt="Skyborne icon"><br><code>[ SEE YOU IN THE SKY ]</code></p>

---

<sub>© 2026 Ege Deniz. All rights reserved.</sub>
