# Dragon Rider Mod: research and design

Goal: a Minecraft Java dragon mod that takes the best ideas from every existing dragon mod and fixes what players hate about them.

---

## 1. What's already out there

| Mod | What it does well | Where it falls short |
|---|---|---|
| **Ice and Fire** | The most content: huge dragons, five growth stages, dragon caves full of gold, lots of other mythical creatures | Buggy dragon AI. Community "fix" patches exist just to make dragons fly properly. Dragons grow to 50 blocks long, so they're hard to use as companions. Stuck on old Forge versions. |
| **Dragon Mounts: Legacy** | Simple, popular (30M+ downloads), works on Forge and Fabric | Very basic. A 2026 community fork had to add breath attacks, a second rider, armor and a chest inventory, because players kept asking for them. |
| **Dragon Mounts Remastered** | Better models and animations, breeding | Still a "mount", not a companion with personality |
| **Isle of Berk** | The main HTTYD fan mod, with many dragon species | **Development stopped.** Bug: dragons don't spawn in modded biomes. Stuck on 1.18.2. |
| **Book of Dragons** | HTTYD-themed, 1.20.1 and 1.21.1. Real flight feel: acceleration, boost, braking, barrel rolls, per-dragon breath. Taming by feeding the right food. | The 3D flight mode comes with a motion sickness warning. You have to buy the book from a traveling merchant. |
| **Dragon Survival** | You *become* the dragon | Different fantasy from riding your own dragon |
| **Dragon Barrel Roll / Dynamic Flight** | Flight-sim controls (pitch, yaw, roll) | Too complex for many players |

### What players keep complaining about
1. **Flying feels bad.** It's either stiff like a flying boat, or so free it makes people feel sick. Nobody has nailed a mode that feels good *and* is easy.
2. **Dragon AI is dumb.** Dragons get stuck, lose track of you, fly into walls and grief your base.
3. **Dragons are mounts, not friends.** "Taming" is a single switch. There's no bond, no personality, nothing that makes *your* dragon feel like yours.
4. **Mods die.** Isle of Berk stopped, and Ice and Fire lags behind new versions. Players are stuck on old Minecraft versions to keep their dragons.
5. **Missing basics:** passenger seat, armor, saddlebags, calling your dragon, sensible sizes.

---

## 2. Our pillars: how we beat everyone

### Pillar 1: The best flying in Minecraft
- **Momentum physics:** diving builds speed, climbing costs speed, and a sharp pull-up turns that speed into height.
- **Auto-banking:** the dragon leans into turns on its own, so it looks cinematic with no complex controls.
- **Two modes:** *Easy* (WASD + look, default) and *Ace* (full roll and barrel rolls, opt-in). Both avoid motion sickness by not rolling the camera unless you turn that on.
- **Game feel:** wind particles, FOV stretch at high speed, wing-flap sounds synced to animation, and a skid when you land.
- Takeoff leap, hover, glide, dive, landing roll. Every state has its own animation.

### Pillar 2: A real bond, not a tame switch
- **Trust meter (0–100):** raise it by feeding, flying together, healing it and playing. Trust unlocks things: riding at 30, breath on command at 50, tricks at 80.
- **Personality traits**, rolled at hatch: Brave, Shy, Playful, Lazy, Greedy. They change behavior. A Shy dragon hides in storms, and a Playful one chases light spots and brings you fish.
- **Whistle item:** call your dragon from anywhere you've been in the last few minutes.
- Your dragon has a name tag, remembers you, sleeps by your bed, and purrs when you pet it.

### Pillar 3: Smart, base-friendly AI
- Commands: Follow, Stay, Wander nearby, Guard area, Go home.
- **No griefing by default.** Breath doesn't break blocks unless you turn it on in config.
- Custom flying pathfinding: route around obstacles, perch on high blocks, never get stuck in a 1-block hole.
- In combat, the dragon defends you and goes for your target without hitting you or your pets.

### Pillar 4: Eggs, growth and breeding
- Egg → Hatchling (shoulder-sized) → Juvenile (rideable, slow) → Adult (full speed). Sizes stay companion-friendly: adults are horse-to-small-house size, not 50 blocks.
- Eggs only hatch in the right conditions (fire, water, cold, depending on species).
- **Genetics:** color and pattern are inherited, with rare mutations, so every dragon looks a bit different.

### Pillar 5: Species that feel different
Original species we design ourselves, each with **one breath attack + one mobility skill**:

| Species idea | Breath | Mobility skill |
|---|---|---|
| Shadow-type (sleek, black, fast) | Charged plasma bolt | Night stealth dive |
| Boulder-type (heavy, armored) | Lava spit | Ground slam landing |
| Tidal-type (sea serpent) | Scalding water jet | Swims and dives underwater |
| Frost-type | Ice breath that freezes water into a path | Glides forever in snow biomes |
| Storm-type (two-headed) | Lightning arc | Short teleport-dash through clouds |
| Spike-type | Tail spine volley | Spins to block arrows |

**Limited shots:** each dragon has a shot count that refills over time, so fights are about timing, not spamming.

### Pillar 6: A world worth exploring
- Wild dragon nests on sea stacks and cliffs, flocks flying overhead, and rare species in rare biomes.
- A **Rider's Academy** structure where you learn about species and get your first saddle.
- **Dragon Field Guide:** a journal that fills in pages as you discover and study each species (no merchant needed).
- Gear: saddle tiers, dragon armor, saddlebags (chest), a second seat for a friend, and a riding helmet.

### Pillar 7: Built to last
- Latest Minecraft version, NeoForge, clean code, and multiplayer tested from day one.
- Compatible with JEI/EMI and Jade, and config for everything.

---

## 3. A note on names
For your own world, a Toothless skin is fine. For a public release, the species, names and look stay original. DreamWorks-branded mods get taken down, and Isle of Berk-style fan mods can't be put on every platform. Original dragons inspired by the *feel* of HTTYD are safe, and they're ours.

---

## 4. Tech stack
- **Minecraft Java, latest release (26.x line)** on **NeoForge**. Isle of Berk is stuck on 1.18.2, Ice and Fire on old Forge, and Book of Dragons on 1.20.1/1.21.1. Being on the newest version is an advantage by itself.
- **GeckoLib 5** for dragon animations (supports the 26.x line).
- **Blockbench** (free, Mac) for models, textures and animations.
- **Java (JDK)** version as required by the NeoForge MDK, with IntelliJ IDEA Community or just this chat plus Gradle.

---

## 5. Roadmap

| Phase | What you get | Playable result |
|---|---|---|
| **0. Setup** | NeoForge project, builds and launches | Minecraft opens with our mod loaded |
| **1. First dragon** | One species: entity, placeholder model, walk/follow AI | A dragon follows you around |
| **2. Flight** | Saddle, riding, Easy flight mode with momentum and banking | You fly your dragon |
| **3. Bond** | Feeding, trust meter, commands, whistle | It feels like *your* dragon |
| **4. Breath** | Charged attack, limited shots, no griefing by default | Dogfights |
| **5. Life cycle** | Eggs, growth stages, breeding, genetics | Raise a dragon from an egg |
| **6. Real art** | Proper Blockbench model and GeckoLib animations | It looks amazing |
| **7. More species** | 2–3 more species with unique skills | Variety |
| **8. World** | Nests, academy structure, field guide | Exploration |
| **9. Ace mode + polish** | Advanced flight, sounds, particles, config | Ready to release |

Phases 0–2 are the big ones. Once flying feels great, everything else is fun to add.

---

## 6. Notes from the "above the clouds" pass

What people say they love in this kind of game is collecting, hatching and bonding, and what they remember are moments, not meters. So this pass added things that happen, and none of them put a number on the screen.

- **Being caught.** Trust is easiest to feel when you need it. A loyal dragon catches you when you fall; one that would follow you anywhere does it even when told to stay.
- **A story per dragon.** The codex page is a diary, not a stat sheet. It keeps firsts for good, and only the first and latest of things that repeat.
- **Two coats per dragon.** A hidden second coat makes breeding a guess worth making. Two carriers of the rare coat have a rare baby about one time in four; wild rares are under one in a hundred.
- **A reason to go up.** Isles are reachable only by flying. Their stone lets daylight through, so the land below doesn't go dark.
- **Rare things you can miss.** Starfall on about one clear night in four; the Elder only for riders already up high, then not again for a couple of days.
- **Original sound.** Every voice is synthesised in `tools/gen_sounds.py`.

---

## 7. Notes from the "whole journey" pass

The mod had a lot to do and no reason to do it in any order. This pass gave it a beginning, a middle and an end, and no quest log.

- **It begins by being needed.** The first dragon you meet can't get away from you. What you do about that is the first thing the game learns about you.
- **Nobody gives you a quest.** People talk about what they've seen, and what they say changes with your story. Your progress is kept as a few facts (you've flown, you've freed one, you've been there), never shown as a number.
- **Trust without a fish.** Crouching, looking away and waiting is slower than feeding, and it's the version people will tell their friends about.
- **Trappers who are bad at it.** They throw nets instead of doing damage, and they run when hurt. Being caught is a flying problem with a flying answer: roll.
- **The debt is repaid.** Dragons you freed are remembered by species, coat and temper. Some come back to you, and they come to the one fight where you need them.
- **The boss isn't the villain.** Beating it means wearing it out, then walking up and cutting three chains.
- **Fights you read, not grind.** Every attack has a tell in the body first: the throat lights, the wings pull up. There is no health bar; its armour cracks and light shows through.
- **Species should do what the book says.** If the codex says a Duneskate hides in the sand and a Mirehood raises its hood in the rain, they do.

---

## 8. Notes from the "Haven" pass

The first Haven was a square of wooden buildings behind a fence. It had everything in it and nothing to remember. The second one starts from one idea: a village that lives with dragons should *be* one.

- **She's the landmark, the wall and the roof.** An enormous dragon lay down here in a storm, put her wing over the people on the beach, and never got up. The hall is under her ribs, the forge in her mouth, the market under her wing. One shape gives every building a reason to be where it is.
- **You find it out for yourself.** From the ground it's a hill with odd white trees. From high up it's a dragon. Nobody tells you before you've looked.
- **Real people have done this.** Thule families on the Arctic coast built winter houses out of whale ribs and jaws, roofed with skins and turf. Norwegian stave churches carry dragon heads on their gables. Faroese villages sit round the notch where the boats come in. Haven borrows how those places work, not how they look.
- **Three things you can see from anywhere.** The wing in its blankets, the pink lantern tree and the copper crown on its black rock, each in its own colour, so you always know which way you're facing.
- **Nine homes, nine characters.** A bog, a snowy shoulder, a hot hearth, lightning rods, the top of a tree. Every one of them scores as a top home by the same rules as the ones players build, so it's also nine things to copy.
- **It faces the sea.** The game looks for a coast first and turns the whole village so that the harbour opens on it. You're meant to arrive from the water.
- **The generator has to pass its own checks.** Every home is good enough, no water runs out, every folk has floor to stand on, and there's nowhere dark enough for a monster.

---

## Sources
- [Designing Trico, The Last Guardian (Game Developer)](https://gamedeveloper.com/design/calling-trico-in-the-last-guardian)
- [Flight in AER (Kotaku)](https://kotaku.com/aer-has-some-of-the-best-flight-in-video-games-1820667655)
- [Best dragon mods (CurseForge blog)](https://blog.curseforge.com/best-minecraft-dragon-mods/)
- [10 Best Dragon Mods 2026 (8bittoast)](https://8bittoast.com/minecraft-dragon-mods/)
- [Dragon Mounts Remastered](https://modrinth.com/project/dmr)
- [Isle of Berk (Modrinth)](https://modrinth.com/mod/isle-of-berk)
- [Isle of Berk Addons](https://modrinth.com/mod/isle-of-berk-addons)
- [Book of Dragons (Modrinth)](https://modrinth.com/mod/book-of-dragons)
- [Book of Dragons flight controls guide](https://www.minecraft-guides.com/mod/book-of-dragons/wiki/flying-riding-controls/)
- [Ice and Fire Dragons Fix](https://www.curseforge.com/minecraft/mc-mods/ice-and-fire-dragons-fix)
- [Ice and Fire issues (GitHub)](https://www.github.com/AlexModGuy/Ice_and_Fire/issues)
- [Dragon Barrel Roll](https://www.curseforge.com/minecraft/mc-mods/dragon-barrel-roll)
- [GeckoLib](https://geckolib.org/)
- [Building a Thule whale bone house (Simon Fraser University)](https://www.sfu.ca/inuithousing/academic-journal-articles/authors--a-to-l/construction--use--and-abandonment-of-a-thule-whale-bone-house--.html)
- [Thule winter houses (The Canadian Encyclopedia)](https://thecanadianencyclopedia.ca/en/article/thule-winter-house)
- [Borgund stave church (Wikipedia)](https://www.wikipedia.com/wiki/Borgund_stavkirke)
- [Gjógv (Wikipedia)](https://en.wikipedia.org/wiki/Gj%C3%B3gv)
- [Faroese architecture (Visit Faroe Islands)](https://visitfaroeislands.com/en/see-do/activities/architecture)
- [Landmarks that lead you, and Ghost of Tsushima (Game Developer)](https://gamedeveloper.com/design/a-taxonomy-of-weenies-the-landmarks-that-define-i-ghost-of-tsushima-i-)
