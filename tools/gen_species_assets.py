"""
Generates the assets for the six species: dragon egg textures, models, blockstate, item and loot table; the Haven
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
]

# Where each species lives in the wild: (biome tag, weight)
SPAWNS = {
    "dragons_snowy":    (["#c:is_snowy"], 3),
    "dragons_coast":    (["#minecraft:is_beach", "#minecraft:is_river"], 2),
    "dragons_ember":    (["#minecraft:is_badlands", "#minecraft:is_savanna"], 3),
    "dragons_peaks":    (["#minecraft:is_mountain", "#c:is_windswept"], 3),
    "dragons_meadows":  (["#c:is_plains", "#c:is_flower_forest"], 2),
    "dragons_forests":  (["#minecraft:is_forest", "#minecraft:is_taiga"], 2),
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
            "modifier": [{"type": "minecraft:copy_state", "block": "skyborne:dragon_egg", "properties": ["species"]}],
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

# ------------------------------------------------------------------ wild spawns
for name, (biomes, weight) in SPAWNS.items():
    write_json(os.path.join(DATA, "neoforge", "biome_modifier", name + ".json"), {
        "type": "neoforge:add_spawns",
        "biomes": {"type": "neoforge:or", "values": biomes} if len(biomes) > 1 else biomes[0],
        "spawners": [{"type": "skyborne:dragon", "count": 1, "weight": weight}],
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
})
write_json(lang_path, lang)
print("species assets written:", len(variants), "egg variants")
