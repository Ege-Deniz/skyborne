"""
Generates everything the aerie blocks and the saddle need besides code: 16x16 textures, block and item models,
blockstates, loot tables, mining tags, recipes and the English names.

    python3 -I tools/gen_aerie_assets.py

Textures are drawn from a few lines of noise and pattern each, so they are easy to restyle: change a palette here
and run it again.
"""
import json, os, random, struct, zlib

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "skyborne")
DATA = os.path.join(RES, "data")
NS = "skyborne"


# ------------------------------------------------------------------ io
def write_png(path, px):
    h, w = len(px), len(px[0])
    raw = b"".join(b"\x00" + b"".join(struct.pack("BBBB", *p) for p in row) for row in px)
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))

def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


# ------------------------------------------------------------------ drawing helpers
def canvas(c=(0, 0, 0, 0)):
    return [[c] * 16 for _ in range(16)]

def tone(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + ((c[3] if len(c) == 4 else 255),)

def noisy(base, rng, amount=0.12):
    return tone(base, 1 + rng.uniform(-amount, amount))

def tex(name, fn, seed=1):
    rng = random.Random(seed)
    px = canvas()
    fn(px, rng)
    write_png(os.path.join(ASSETS, "textures", name + ".png"), px)


# ------------------------------------------------------------------ textures
STRAW, STRAW_D, TWIG, TWIG_D = (196, 160, 82), (150, 112, 52), (112, 80, 48), (72, 50, 30)
PLANK, PLANK_D = (150, 108, 64), (104, 72, 40)
COPPER, COPPER_D, VERDIGRIS = (196, 112, 80), (138, 72, 50), (90, 168, 140)
FISH, FISH_B, FISH_O = (176, 186, 196), (110, 122, 138), (226, 128, 70)
SKY, SKY_W = (140, 200, 240), (236, 248, 255)

def roost_top(px, rng):
    for y in range(16):
        for x in range(16):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            # concentric woven rings of straw, a darker hollow in the middle
            ring = int(d * 1.3 + rng.random() * 0.8) % 3
            base = STRAW if ring else STRAW_D
            if d < 3.2:
                base = tone(STRAW_D, 0.7)
            px[y][x] = noisy(base, rng, 0.15)
    for _ in range(7):  # stray twigs across the weave
        x, y, dx = rng.randrange(16), rng.randrange(16), rng.choice((-1, 1))
        for i in range(rng.randrange(3, 6)):
            xx, yy = x + i * dx, y + (i // 2)
            if 0 <= xx < 16 and 0 <= yy < 16:
                px[yy][xx] = noisy(TWIG, rng)

def roost_side(px, rng):
    for y in range(16):
        for x in range(16):
            # diagonal basket weave
            band = ((x + y) // 3 + (x - y) // 3) % 2
            px[y][x] = noisy(TWIG if band else TWIG_D, rng, 0.14)
            if y < 3 and rng.random() < 0.6:
                px[y][x] = noisy(STRAW, rng, 0.2)  # straw spilling over the rim

def planks(px, rng):
    for y in range(16):
        for x in range(16):
            row = y // 4
            seam = y % 4 == 3 or (x + row * 5) % 16 == 0
            px[y][x] = noisy(PLANK_D if seam else PLANK, rng, 0.08)

def trough_inner(px, rng):
    for y in range(16):
        for x in range(16):
            px[y][x] = noisy(tone(PLANK_D, 0.7), rng, 0.08)

def fish_pile(px, rng):
    for y in range(16):
        for x in range(16):
            px[y][x] = noisy(FISH_B, rng, 0.1)
    for _ in range(9):  # little fish, head to tail
        x, y = rng.randrange(-2, 14), rng.randrange(0, 15)
        body = FISH_O if rng.random() < 0.3 else FISH
        for i in range(4):
            if 0 <= x + i < 16:
                px[y][x + i] = noisy(body, rng, 0.08)
                if y + 1 < 16 and i in (1, 2):
                    px[y + 1][x + i] = noisy(tone(body, 0.8), rng, 0.08)
        if 0 <= x + 4 < 16:
            px[y][x + 4] = (20, 22, 26, 255)  # eye
        if 0 <= x - 1 < 16 and y + 1 < 16:
            px[y + 1][x - 1] = noisy(tone(body, 0.7), rng)  # tail

def fish_trap(px, rng):
    for y in range(16):
        for x in range(16):
            frame = x in (0, 15) or y in (0, 15)
            lattice = (x % 5 == 0) or (y % 5 == 0)
            if frame:
                px[y][x] = noisy(PLANK_D, rng, 0.1)
            elif lattice:
                px[y][x] = noisy((168, 150, 110), rng, 0.12)  # cord netting
            else:
                px[y][x] = (0, 0, 0, 0)

def vent_top(lit):
    def f(px, rng):
        for y in range(16):
            for x in range(16):
                edge = x in (0, 15) or y in (0, 15)
                slot = (x % 3 == 1) and 2 <= y <= 13 and 2 <= x <= 13
                if slot:
                    glow = (255, 170, 60) if lit else (40, 30, 26)
                    if lit and rng.random() < 0.3:
                        glow = (255, 220, 120)
                    px[y][x] = noisy(glow, rng, 0.06)
                else:
                    base = COPPER_D if edge else COPPER
                    if rng.random() < 0.12:
                        base = VERDIGRIS
                    px[y][x] = noisy(base, rng, 0.1)
    return f

def vent_side(px, rng):
    for y in range(16):
        for x in range(16):
            rivet = y == 2 and x % 5 == 2
            base = (220, 200, 170) if rivet else (COPPER_D if y in (0, 15) else COPPER)
            if rng.random() < 0.1:
                base = VERDIGRIS
            px[y][x] = noisy(base, rng, 0.1)

def gale_core(px, rng):
    for y in range(16):
        for x in range(16):
            d = abs(x - 7.5) + abs(y - 7.5)
            c = SKY_W if d < 4 else SKY if d < 9 else tone(SKY, 0.75)
            px[y][x] = noisy(c, rng, 0.06)
    for i in range(16):  # swirl
        px[i][(i * 2) % 16] = SKY_W + (255,)

def saddle(px, rng):
    leather, leather_d, strap, buckle = (128, 72, 40), (88, 48, 26), (60, 36, 22), (214, 182, 90)
    rows = [
        "................",
        "................",
        "...LLLLLLLLLL...",
        "..LLllllllllLL..",
        ".LLllLLLLLLllLL.",
        ".LllLLLLLLLLllL.",
        ".LlLLLLLLLLLLlL.",
        ".LLLLLLLLLLLLLL.",
        "..LLLLLLLLLLLL..",
        "...SS......SS...",
        "...SS......SS...",
        "...SS......SS...",
        "..BBB......BBB..",
        "..B.B......B.B..",
        "..BBB......BBB..",
        "................",
    ]
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == "L": px[y][x] = noisy(leather, rng, 0.08)
            elif ch == "l": px[y][x] = noisy(leather_d, rng, 0.06)
            elif ch == "S": px[y][x] = noisy(strap, rng, 0.05)
            elif ch == "B": px[y][x] = noisy(buckle, rng, 0.05)

tex("block/roost_top", roost_top, 3)
tex("block/roost_side", roost_side, 4)
tex("block/trough_wood", planks, 5)
tex("block/trough_inner", trough_inner, 6)
tex("block/trough_fish", fish_pile, 7)
tex("block/fish_trap", fish_trap, 8)
tex("block/updraft_vent_top", vent_top(False), 9)
tex("block/updraft_vent_top_lit", vent_top(True), 9)
tex("block/updraft_vent_side", vent_side, 10)
tex("block/gale_ring", gale_core, 11)
tex("item/dragon_saddle", saddle, 12)


# ------------------------------------------------------------------ models
def model(name, data):
    write_json(os.path.join(ASSETS, "models", "block", name + ".json"), data)

def t(name):
    return f"{NS}:block/{name}"

def face(tex_key, uv=None, cull=None):
    f = {"texture": "#" + tex_key}
    if uv: f["uv"] = uv
    if cull: f["cullface"] = cull
    return f

def box(frm, to, textures):
    """textures: dict side -> texture key, or one key for every side"""
    sides = ["north", "south", "east", "west", "up", "down"]
    if isinstance(textures, str):
        textures = {s: textures for s in sides}
    return {"from": frm, "to": to, "faces": {s: face(k) for s, k in textures.items()}}

# Roost: a low woven nest (matches the 16x6 collision box).
model("roost", {
    "parent": "minecraft:block/block",
    "textures": {"particle": t("roost_side"), "top": t("roost_top"), "side": t("roost_side")},
    "elements": [
        box([0, 0, 0], [16, 4, 16], {"north": "side", "south": "side", "east": "side", "west": "side", "up": "top", "down": "side"}),
        box([0, 4, 0], [16, 6, 2], "side"), box([0, 4, 14], [16, 6, 16], "side"),
        box([0, 4, 2], [2, 6, 14], "side"), box([14, 4, 2], [16, 6, 14], "side"),
    ],
})

# Feeding trough: four plank walls, a dark floor, and a fish pile that rises with the FOOD level.
def trough(level):
    els = [
        box([1, 0, 1], [15, 1, 15], {"up": "inner", "down": "wood", "north": "wood", "south": "wood", "east": "wood", "west": "wood"}),
        box([1, 1, 1], [15, 7, 2], "wood"), box([1, 1, 14], [15, 7, 15], "wood"),
        box([1, 1, 2], [2, 7, 14], "wood"), box([14, 1, 2], [15, 7, 14], "wood"),
    ]
    if level:
        top = 1 + level * 1.5
        els.append(box([2, 1, 2], [14, top, 14], {"up": "fish", "north": "fish", "south": "fish", "east": "fish", "west": "fish"}))
    return {"parent": "minecraft:block/block",
            "textures": {"particle": t("trough_wood"), "wood": t("trough_wood"), "inner": t("trough_inner"), "fish": t("trough_fish")},
            "elements": els}

for lvl in range(4):
    model(f"feeding_trough_{lvl}", trough(lvl))

model("fish_trap", {
    "parent": "minecraft:block/block", "ambientocclusion": False,
    "textures": {"particle": t("fish_trap"), "net": t("fish_trap")},
    "elements": [
        box([1, 0, 1], [15, 12, 15], "net"),
        box([4, 12, 4], [12, 14, 12], {"up": "net", "north": "net", "south": "net", "east": "net", "west": "net"}),
    ],
})

for lit in (False, True):
    model("updraft_vent" + ("_lit" if lit else ""), {
        "parent": "minecraft:block/block",
        "textures": {"particle": t("updraft_vent_side"), "side": t("updraft_vent_side"),
                     "top": t("updraft_vent_top_lit" if lit else "updraft_vent_top")},
        "elements": [box([0, 0, 0], [16, 6, 16], {"up": "top", "down": "side", "north": "side", "south": "side", "east": "side", "west": "side"})],
    })

model("gale_ring", {
    "parent": "minecraft:block/block", "ambientocclusion": False,
    "textures": {"particle": t("gale_ring"), "core": t("gale_ring")},
    "elements": [
        box([5, 5, 5], [11, 11, 11], "core"),
        {"from": [7, 2, 7], "to": [9, 14, 9], "rotation": {"angle": 45, "axis": "y", "origin": [8, 8, 8]},
         "faces": {s: face("core") for s in ("north", "south", "east", "west", "up", "down")}},
    ],
})


# ------------------------------------------------------------------ blockstates
def blockstate(name, variants):
    write_json(os.path.join(ASSETS, "blockstates", name + ".json"), {"variants": variants})

blockstate("roost", {"": {"model": t("roost")}})
blockstate("feeding_trough", {f"food={f}": {"model": t(f"feeding_trough_{0 if f == 0 else 1 if f <= 3 else 2 if f <= 6 else 3}")} for f in range(9)})
blockstate("fish_trap", {f"waterlogged={w}": {"model": t("fish_trap")} for w in ("false", "true")})
blockstate("updraft_vent", {"lit=false": {"model": t("updraft_vent")}, "lit=true": {"model": t("updraft_vent_lit")}})
rot = {"north": {}, "south": {"y": 180}, "east": {"y": 90}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
blockstate("gale_ring", {f"facing={d}": {"model": t("gale_ring"), **r} for d, r in rot.items()})


# ------------------------------------------------------------------ item definitions
def item_def(name, model_ref):
    write_json(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": model_ref}})

item_def("roost", t("roost"))
item_def("feeding_trough", t("feeding_trough_3"))
item_def("fish_trap", t("fish_trap"))
item_def("updraft_vent", t("updraft_vent_lit"))
item_def("gale_ring", t("gale_ring"))
item_def("dragon_saddle", f"{NS}:item/dragon_saddle")
write_json(os.path.join(ASSETS, "models", "item", "dragon_saddle.json"),
           {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/dragon_saddle"}})


# ------------------------------------------------------------------ loot, tags
for name in ("roost", "feeding_trough", "fish_trap", "updraft_vent", "gale_ring"):
    write_json(os.path.join(DATA, NS, "loot_table", "blocks", name + ".json"), {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "condition": {"type": "minecraft:survives_explosion"},
                   "entries": [{"type": "minecraft:item", "name": f"{NS}:{name}"}]}],
        "random_sequence": f"{NS}:blocks/{name}",
    })
write_json(os.path.join(DATA, "minecraft", "tags", "block", "mineable", "axe.json"),
           {"values": [f"{NS}:roost", f"{NS}:feeding_trough", f"{NS}:fish_trap"]})
write_json(os.path.join(DATA, "minecraft", "tags", "block", "mineable", "pickaxe.json"),
           {"values": [f"{NS}:updraft_vent", f"{NS}:gale_ring"]})


# ------------------------------------------------------------------ recipes
def shaped(name, pattern, key, result, count=1):
    write_json(os.path.join(DATA, NS, "recipe", name + ".json"), {
        "type": "minecraft:crafting_shaped", "category": "misc", "pattern": pattern, "key": key,
        "result": {"id": result, "count": count}})

def shapeless(name, ingredients, result, count=1):
    write_json(os.path.join(DATA, NS, "recipe", name + ".json"), {
        "type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": ingredients,
        "result": {"id": result, "count": count}})

shaped("dragon_saddle", ["LLL", "LSL", "I I"], {"L": "minecraft:leather", "S": "minecraft:string", "I": "minecraft:iron_ingot"}, f"{NS}:dragon_saddle")
shaped("roost", ["S S", "HHH"], {"S": "minecraft:stick", "H": "minecraft:hay_block"}, f"{NS}:roost")
shaped("feeding_trough", ["P P", "PPP"], {"P": "#minecraft:planks"}, f"{NS}:feeding_trough")
shaped("fish_trap", ["SXS", "XKX", "SXS"], {"S": "minecraft:stick", "X": "minecraft:string", "K": "minecraft:dried_kelp"}, f"{NS}:fish_trap")
shaped("updraft_vent", ["BBB", "CCC"], {"B": "minecraft:iron_bars", "C": "minecraft:copper_ingot"}, f"{NS}:updraft_vent")
shaped("gale_ring", [" F ", "FAF", " G "], {"F": "minecraft:feather", "A": "minecraft:amethyst_shard", "G": "minecraft:gold_nugget"}, f"{NS}:gale_ring", 2)
shapeless("dragon_whistle", ["minecraft:bone", "minecraft:gold_ingot", "minecraft:feather"], f"{NS}:dragon_whistle")


# ------------------------------------------------------------------ English names (merged into the existing file)
lang_path = os.path.join(ASSETS, "lang", "en_us.json")
lang = json.load(open(lang_path))
lang.update({
    "item.skyborne.dragon_saddle": "Dragon Saddle",
    "block.skyborne.roost": "Roost",
    "block.skyborne.feeding_trough": "Feeding Trough",
    "block.skyborne.fish_trap": "Fish Trap",
    "block.skyborne.updraft_vent": "Updraft Vent",
    "block.skyborne.gale_ring": "Gale Ring",
    "key.category.skyborne.flight": "Underwing: Flying",
    "skyborne.configuration.section.skyborne.client.toml": "Flight Feel",
    "skyborne.configuration.section.skyborne.client.toml.title": "Flight Feel",
    "skyborne.configuration.cameraRoll": "Camera Lean in Turns",
    "skyborne.configuration.speedFov": "Speed Widens View",
    "skyborne.configuration.cameraShake": "Camera Shake",
    "skyborne.configuration.flightHud": "Flight HUD",
})
write_json(lang_path, lang)

print("aerie assets written")
