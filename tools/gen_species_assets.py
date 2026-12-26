"""
Generates the assets for the nine species: dragon egg textures, models, blockstate, item and loot table; the Haven
Charter item; wild spawn biome modifiers; and the species names in the lang file.

    python3 -I tools/gen_species_assets.py
"""
import json, math, os, random, struct, zlib

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "skyborne")
DATA = os.path.join(RES, "data", "skyborne")

# id, display name, shell base, shell dark, speckle, glow (matches DragonSpecies order)
SPECIES = [
    ("nightglide", "Nightglide", (36, 42, 74),   (14, 18, 38),  (150, 170, 255), (127, 168, 255)),
    ("cinderhorn", "Cinderhorn", (128, 48, 40),  (62, 18, 30),  (255, 160, 60),  (255, 122, 58)),
    ("tidewyrm",   "Tidewyrm",   (22, 118, 124), (6, 56, 66),   (190, 245, 235), (63, 214, 200)),
    ("rimeback",   "Rimeback",   (190, 220, 232), (110, 130, 190), (255, 255, 255), (207, 244, 255)),
    ("twinstorm",  "Twinstorm",  (70, 68, 100),  (32, 30, 50),  (242, 228, 107), (242, 228, 107)),
    ("thornquill", "Thornquill", (78, 128, 62),  (44, 88, 40),  (232, 236, 170), (155, 210, 90)),
    ("duneskate",  "Duneskate",  (214, 168, 102), (132, 86, 52), (250, 228, 176), (240, 194, 116)),
    ("mirehood",   "Mirehood",   (86, 100, 54),  (40, 48, 34),  (206, 186, 92),  (155, 224, 106)),
    ("lumenmoth",  "Lumenmoth",  (240, 228, 196), (176, 132, 96), (248, 172, 120), (255, 224, 138)),
]

# Where each species lives in the wild: (biome tag, weight)
SPAWNS = {
    "dragons_snowy":    (["#c:is_snowy"], 3),
    "dragons_coast":    (["#minecraft:is_beach", "#minecraft:is_river"], 2),
    "dragons_ember":    (["#minecraft:is_badlands", "#minecraft:is_savanna"], 3),
    "dragons_peaks":    (["#minecraft:is_mountain", "#c:is_windswept"], 3),
    "dragons_meadows":  (["#c:is_plains", "#c:is_flower_forest"], 2),
    "dragons_forests":  (["#minecraft:is_forest", "#minecraft:is_taiga"], 2),
    "dragons_dunes":    (["#c:is_desert"], 3),
    "dragons_mire":     (["#c:is_swamp", "#minecraft:is_jungle"], 3),
}


def write_png(path, rows, w, h):
    raw = b"".join(b"\x00" + bytes(c for px in row for c in px) for row in rows)
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=2)


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


# ------------------------------------------------------------------ egg textures
def egg_texture(base, dark, speckle, glow, stage, seed):
    rnd = random.Random(seed)
    px = [[(0, 0, 0, 255)] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            # darker toward the bottom, a soft highlight on the upper left
            t = y / 15
            c = mix(base, dark, t * 0.55)
            hl = max(0.0, 1 - math.hypot(x - 5, y - 4) / 7)
            c = shade(c, 1 + 0.25 * hl + rnd.uniform(-0.06, 0.06))
            # overlapping scale pattern
            if (x + (y // 2) * 2) % 4 == 0 and y % 2 == 0:
                c = shade(c, 0.85)
            if rnd.random() < 0.07:
                c = speckle
            px[y][x] = (*c, 255)
    # cracks grow with the hatch stage, and the light inside shows through them
    cracks = [
        [],
        [(7, 3), (8, 4), (8, 5), (9, 6)],
        [(7, 3), (8, 4), (8, 5), (9, 6), (9, 7), (10, 8), (8, 6), (7, 7), (6, 8)],
        [(7, 3), (8, 4), (8, 5), (9, 6), (9, 7), (10, 8), (8, 6), (7, 7), (6, 8), (5, 9), (11, 9), (11, 10),
         (4, 10), (3, 6), (4, 5), (12, 5), (13, 6), (10, 3)],
    ][stage]
    for x, y in cracks:
        px[y][x] = (*glow, 255)
        if x + 1 < 16:
            px[y][x + 1] = (*shade(dark, 0.6), 255)
    return px


EGG_MODEL_ELEMENTS = [
    {"from": [4, 0, 4], "to": [12, 10, 12], "faces": {
        "north": {"uv": [4, 4, 12, 14], "texture": "#shell"},
        "south": {"uv": [4, 4, 12, 14], "texture": "#shell"},
        "east": {"uv": [4, 4, 12, 14], "texture": "#shell"},
        "west": {"uv": [4, 4, 12, 14], "texture": "#shell"},
        "up": {"uv": [4, 4, 12, 12], "texture": "#shell"},
        "down": {"uv": [4, 8, 12, 16], "texture": "#shell", "cullface": "down"}}},
    {"from": [5, 10, 5], "to": [11, 12, 11], "faces": {
        "north": {"uv": [5, 2, 11, 4], "texture": "#shell"},
        "south": {"uv": [5, 2, 11, 4], "texture": "#shell"},
        "east": {"uv": [5, 2, 11, 4], "texture": "#shell"},
        "west": {"uv": [5, 2, 11, 4], "texture": "#shell"},
        "up": {"uv": [5, 0, 11, 6], "texture": "#shell"}}},
    {"from": [6, 12, 6], "to": [10, 13, 10], "faces": {
        "north": {"uv": [6, 1, 10, 2], "texture": "#shell"},
        "south": {"uv": [6, 1, 10, 2], "texture": "#shell"},
        "east": {"uv": [6, 1, 10, 2], "texture": "#shell"},
        "west": {"uv": [6, 1, 10, 2], "texture": "#shell"},
        "up": {"uv": [6, 0, 10, 4], "texture": "#shell"}}},
]

variants = {}
for i, (sid, name, base, dark, speckle, glow) in enumerate(SPECIES):
    for stage in range(4):
        tex = f"dragon_egg_{sid}_{stage}"
        write_png(os.path.join(ASSETS, "textures", "block", tex + ".png"),
                  egg_texture(base, dark, speckle, glow, stage, 31 * i + 7), 16, 16)
        write_json(os.path.join(ASSETS, "models", "block", tex + ".json"), {
            "parent": "minecraft:block/block",
            "textures": {"particle": f"skyborne:block/{tex}", "shell": f"skyborne:block/{tex}"},
            "elements": EGG_MODEL_ELEMENTS,
        })
        variants[f"hatch={stage},species={i}"] = {"model": f"skyborne:block/{tex}"}
write_json(os.path.join(ASSETS, "blockstates", "dragon_egg.json"), {"variants": variants})

write_json(os.path.join(ASSETS, "items", "dragon_egg.json"), {"model": {
    "type": "minecraft:select",
    "property": "minecraft:block_state",
    "block_state_property": "species",
    "cases": [{"when": str(i), "model": {"type": "minecraft:model", "model": f"skyborne:block/dragon_egg_{s[0]}_0"}}
              for i, s in enumerate(SPECIES)],
    "fallback": {"type": "minecraft:model", "model": "skyborne:block/dragon_egg_nightglide_0"},
}})

write_json(os.path.join(DATA, "loot_table", "blocks", "dragon_egg.json"), {
    "type": "minecraft:block",
    "pools": [{
        "rolls": 1,
        "entries": [{
            "type": "minecraft:item",
            "name": "skyborne:dragon_egg",
            "modifier": [{"type": "minecraft:copy_state", "block": "skyborne:dragon_egg", "properties": ["species"]},
                         {"type": "minecraft:copy_components", "source": "block_entity", "include": ["skyborne:egg_lineage"]}],
        }],
    }],
    "random_sequence": "skyborne:blocks/dragon_egg",
})

# ------------------------------------------------------------------ haven charter (a sealed scroll)
rnd = random.Random(5)
PAPER, PAPER_DARK, ROD, SEAL, INK = (232, 214, 170), (196, 170, 120), (110, 70, 40), (170, 30, 36), (70, 50, 40)
scroll = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
for y in range(2, 14):
    for x in range(3, 13):
        c = shade(PAPER if 3 < x < 12 else PAPER_DARK, 1 + rnd.uniform(-0.05, 0.05))
        scroll[y][x] = (*c, 255)
for x in range(2, 14):  # rods at both ends
    scroll[1][x] = (*ROD, 255)
    scroll[14][x] = (*shade(ROD, 0.8), 255)
for x, y in [(5, 5), (6, 4), (7, 5), (8, 4), (9, 5), (10, 4), (6, 7), (7, 7), (8, 7), (9, 7), (5, 9), (6, 9), (7, 9)]:
    scroll[y][x] = (*INK, 255)  # a little wing-and-line sketch
for x, y in [(9, 10), (10, 10), (9, 11), (10, 11), (8, 11), (11, 11), (9, 12), (10, 12)]:
    scroll[y][x] = (*SEAL, 255)
write_png(os.path.join(ASSETS, "textures", "item", "haven_charter.png"), scroll, 16, 16)
write_json(os.path.join(ASSETS, "models", "item", "haven_charter.json"),
           {"parent": "minecraft:item/generated", "textures": {"layer0": "skyborne:item/haven_charter"}})
write_json(os.path.join(ASSETS, "items", "haven_charter.json"),
           {"model": {"type": "minecraft:model", "model": "skyborne:item/haven_charter"}})


# ------------------------------------------------------------------ dragon codex (a leather field guide with a gold eye)
rnd = random.Random(9)
LEATHER, LEATHER_DARK, PAGES, GOLD, EYE = (120, 62, 40), (78, 38, 26), (236, 226, 200), (232, 186, 70), (40, 24, 16)
book = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
for y in range(1, 15):
    for x in range(2, 14):
        if x >= 12:
            c = PAGES if y % 2 else shade(PAGES, 0.88)   # page edges
        elif x <= 3:
            c = LEATHER_DARK                             # spine
        else:
            c = shade(LEATHER, 1 + rnd.uniform(-0.08, 0.08))
        book[y][x] = (*c, 255)
for x in range(2, 14):
    book[1][x] = (*shade(LEATHER_DARK, 1.1), 255)
    book[14][x] = (*shade(LEATHER_DARK, 0.9), 255)
for y in (3, 12):  # gold bands on the spine
    for x in (2, 3):
        book[y][x] = (*GOLD, 255)
for x, y in [(6, 7), (7, 6), (8, 6), (9, 6), (10, 7), (6, 8), (7, 9), (8, 9), (9, 9), (10, 8)]:
    book[y][x] = (*GOLD, 255)   # an eye outline
for x, y in [(7, 7), (9, 7), (7, 8), (9, 8)]:
    book[y][x] = (*shade(GOLD, 0.75), 255)
for y in (7, 8):
    book[y][8] = (*EYE, 255)    # slit pupil
write_png(os.path.join(ASSETS, "textures", "item", "dragon_codex.png"), book, 16, 16)
write_json(os.path.join(ASSETS, "models", "item", "dragon_codex.json"),
           {"parent": "minecraft:item/generated", "textures": {"layer0": "skyborne:item/dragon_codex"}})
write_json(os.path.join(ASSETS, "items", "dragon_codex.json"),
           {"model": {"type": "minecraft:model", "model": "skyborne:item/dragon_codex"}})
write_json(os.path.join(DATA, "recipe", "dragon_codex.json"), {
    "show_notification": False,  # everybody has it from the start; a pop-up then would spoil the first minute
    "type": "minecraft:crafting_shapeless",
    "category": "misc",
    "ingredients": ["minecraft:book", "minecraft:gold_ingot", "minecraft:feather"],
    "result": {"id": "skyborne:dragon_codex", "count": 1},
})

# ------------------------------------------------------------------ wild spawns
for name, (biomes, weight) in SPAWNS.items():
    write_json(os.path.join(DATA, "neoforge", "biome_modifier", name + ".json"), {
        "type": "neoforge:add_spawns",
        "biomes": {"type": "neoforge:or", "values": biomes} if len(biomes) > 1 else biomes[0],
        "spawners": [{"type": "skyborne:dragon", "count": 1, "weight": weight}],
    })
# and the places other world packs bring along that don't say what they are
write_json(os.path.join(DATA, "neoforge", "biome_modifier", "dragons_elsewhere.json"), {
    "type": "neoforge:add_spawns",
    "biomes": {"type": "neoforge:and", "values": ["#minecraft:is_overworld", {"type": "neoforge:not", "value": {"type": "neoforge:or", "values": [
        t for biomes, _ in SPAWNS.values() for t in biomes] + ["#minecraft:is_ocean", "#c:is_cave", "#c:is_underground", "#c:is_mushroom", "minecraft:deep_dark"]}}]},
    "spawners": [{"type": "skyborne:dragon", "count": 1, "weight": 2}],
})

# ------------------------------------------------------------------ lang
lang_path = os.path.join(ASSETS, "lang", "en_us.json")
lang = json.load(open(lang_path))
for sid, name, *_ in SPECIES:
    lang[f"species.skyborne.{sid}"] = name
lang.update({
    "block.skyborne.dragon_egg": "Dragon Egg",
    "item.skyborne.dragon_egg": "Dragon Egg",
    "item.skyborne.dragon_egg.named": "%s Egg",
    "item.skyborne.haven_charter": "Haven Charter",
    "item.skyborne.dragon_codex": "Dragon Codex",
    "key.category.skyborne.dragons": "Underwing: Dragons",
    "key.skyborne.skill": "Dragon Skill",

    # personalities
    "personality.skyborne.brave": "Brave",
    "personality.skyborne.brave.desc": "Never backs down. One extra breath shot, and loves flying into a fight.",
    "personality.skyborne.shy": "Shy",
    "personality.skyborne.shy.desc": "Slow to trust, but quick and twitchy in the air.",
    "personality.skyborne.playful": "Playful",
    "personality.skyborne.playful.desc": "Bounces around you. Stunts build flow faster.",
    "personality.skyborne.lazy": "Lazy",
    "personality.skyborne.lazy.desc": "A little slower, but gets its breath back fast.",
    "personality.skyborne.greedy": "Greedy",
    "personality.skyborne.greedy.desc": "Food is the way to its heart. Brings home more gifts.",

    # the bond
    "bond.skyborne.ride": "%s trusts you enough to carry you. Saddle up!",
    "bond.skyborne.breath": "%s will now breathe fire for you when you ride.",
    "bond.skyborne.skill": "%s has learned its skill for you: %s! Press the skill key while riding.",
    "bond.skyborne.max": "%s would follow you anywhere. Your bond is complete.",
    "bond.skyborne.need_ride": "%s shies away from the saddle. It doesn't trust you enough yet. Feed it, fly with it, give it a home.",
    "bond.skyborne.need_breath": "%s holds its fire. It isn't sure about you yet.",
    "bond.skyborne.need_skill": "%s isn't ready to show you that yet.",
    "flock.skyborne.curious": "A wild %s breaks away from its flock and follows you. Maybe it would take a fish.",
    "habit.skyborne.shares_catch": "%s shares its catch with you.",
    "bond.skyborne.feeling.0": "wary of you",
    "bond.skyborne.feeling.1": "warming up to you",
    "bond.skyborne.feeling.2": "trusts you",
    "bond.skyborne.feeling.3": "loyal to you",
    "bond.skyborne.feeling.4": "would follow you anywhere",

    # skills
    "skill.skyborne.shadow_veil": "Shadow Veil",
    "skill.skyborne.shadow_veil.desc": "Skill: melts into the dark. You and your dragon turn invisible, anything hunting you loses the trail, and it surges forward.",
    "skill.skyborne.magma_quake": "Magma Quake",
    "skill.skyborne.magma_quake.desc": "Skill: drops out of the sky like a meteor. Where it lands the ground erupts and throws enemies away.",
    "skill.skyborne.tidal_roar": "Tidal Roar",
    "skill.skyborne.tidal_roar.desc": "Skill: a roaring wave that throws enemies back, puts out fires and heals you and your dragons.",
    "skill.skyborne.winters_wake": "Winter's Wake",
    "skill.skyborne.winters_wake.desc": "Skill: for ten seconds it flies on frost alone. Boosting costs nothing, water freezes beneath it and enemies slow down.",
    "skill.skyborne.storm_blink": "Storm Blink",
    "skill.skyborne.storm_blink.desc": "Skill: becomes lightning for a heartbeat, flashes forward and strikes where it lands.",
    "skill.skyborne.quill_nova": "Quill Nova",
    "skill.skyborne.quill_nova.desc": "Skill: shakes out every quill at once, a ring of spines in all directions.",
    "skill.skyborne.dust_devil": "Dust Devil",
    "skill.skyborne.dust_devil.desc": "Skill: spins a whirlwind out of nothing. It carries the two of you straight up and throws everything else about.",
    "skill.skyborne.mire_fog": "Mire Fog",
    "skill.skyborne.mire_fog.desc": "Skill: breathes out the whole swamp. Whatever is hunting you gets lost in it, coughing.",
    "skill.skyborne.lullaby": "Lullaby",
    "skill.skyborne.lullaby.desc": "Skill: hums something its mother hummed. Everything that wanted to hurt you sits down instead.",

    # breath
    "breath.skyborne.plasma": "Plasma bolts",
    "breath.skyborne.lava": "Lava globs",
    "breath.skyborne.steam": "Scalding steam",
    "breath.skyborne.frost": "Frost breath",
    "breath.skyborne.lightning": "Chain lightning",
    "breath.skyborne.spines": "Spine volleys",
    "breath.skyborne.sand": "Blasts of sand",
    "breath.skyborne.spores": "Clouds of spores",
    "breath.skyborne.glimmer": "Too much light",

    # the codex
    "codex.skyborne.new_entry": "You sketch a %s into your Codex.",
    "codex.skyborne.complete": "Your Dragon Codex is complete. You have met every kind of dragon.",
    "codex.skyborne.unknown": "Not yet seen. Carry this book near one to fill in its page.",
    "codex.skyborne.breath": "Breath",
    "codex.skyborne.home": "Lives in",
    "codex.skyborne.skill": "Skill",
    "codex.skyborne.speed": "Speed",
    "codex.skyborne.agility": "Agility",
    "codex.skyborne.health": "Health",
    "codex.skyborne.shots": "Shots",
    "codex.skyborne.nightglide.home": "Forests and the open night",
    "codex.skyborne.nightglide.lore": "A sleek night hunter that rides the wind on huge wings. You rarely hear it coming. Its plasma bolts hit hard and fly true.",
    "codex.skyborne.nightglide.hint": "Watch the skies over dark forests.",
    "codex.skyborne.cinderhorn.home": "Badlands, savanna and the Nether",
    "codex.skyborne.cinderhorn.lore": "A heavy, horned brute with lava in its veins. Slow to turn, impossible to stop. Fire doesn't hurt it.",
    "codex.skyborne.cinderhorn.hint": "Look where the ground is red and hot.",
    "codex.skyborne.tidewyrm.home": "Oceans, beaches and rivers",
    "codex.skyborne.tidewyrm.lore": "A long, finned serpent of the coast that swims as well as it flies. Its glowing spots shine in deep water.",
    "codex.skyborne.tidewyrm.hint": "Follow the coastline and the rivers.",
    "codex.skyborne.rimeback.home": "Snowy plains and cold taiga",
    "codex.skyborne.rimeback.lore": "Crusted with ice crystals that glow in the dark. Sturdy and patient, it can glide for ages on cold air.",
    "codex.skyborne.rimeback.hint": "Climb into the snow.",
    "codex.skyborne.twinstorm.home": "Windswept hills and mountains",
    "codex.skyborne.twinstorm.lore": "Two heads that never agree on anything, except where the lightning should go.",
    "codex.skyborne.twinstorm.hint": "Go where the wind howls and the peaks are high.",
    "codex.skyborne.thornquill.home": "Plains and open hills",
    "codex.skyborne.thornquill.lore": "Small, round and covered in quills. It puffs up when it's excited and fires spines in fans.",
    "codex.skyborne.thornquill.hint": "Search the open plains.",
    "codex.skyborne.duneskate.home": "Deserts",
    "codex.skyborne.duneskate.lore": "Wide, flat and quick. It lies just under the sand with only its eyes out, and slides over the dunes a hand's width up. If you've trodden on one, you'll know.",
    "codex.skyborne.duneskate.hint": "Walk the desert. Watch where you put your feet.",
    "codex.skyborne.mirehood.home": "Swamps and jungles",
    "codex.skyborne.mirehood.lore": "It puts its hood up when it's cross, when it's pleased, and when it rains. It would rather sit in a warm puddle than fight, but what it breathes out hangs about for a good while.",
    "codex.skyborne.mirehood.hint": "Follow the smell. Somewhere warm, wet and quiet.",
    "codex.skyborne.lumenmoth.home": "Cherry groves, flower forests, meadows and birch woods",
    "codex.skyborne.lumenmoth.lore": "Four soft wings, and a light of its own. It weighs next to nothing and turns on the spot. Cats like it. It's very patient about that.",
    "codex.skyborne.lumenmoth.hint": "Look for a lamp moving between the blossoms, where nobody has hung one.",
})
write_json(lang_path, lang)
print("species assets written:", len(variants), "egg variants")
