"""
Everything for the goat run and the Great Crossing that isn't code: the basket (four cloths, one enormous model), the flower
garland, and the little picture the hundreds of far-off dragons are drawn with.

    python3 -I tools/gen_goatrun_assets.py
"""
import json, math, os, random, struct, zlib

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS, DATA = os.path.join(RES, "assets", "skyborne"), os.path.join(RES, "data")
TEAMS = [("gold", (242, 194, 48)), ("blue", (60, 111, 208)), ("orange", (232, 134, 46)), ("pink", (231, 127, 176))]


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def write_png(name, px):
    path = os.path.join(ASSETS, "textures", name + ".png")
    h, w = len(px), len(px[0])
    raw = b"".join(b"\x00" + b"".join(struct.pack("BBBB", *p) for p in row) for row in px)
    chunk = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def tone(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + (255,)


# ------------------------------------------------------------------ the basket
r = random.Random(5)
WEAVE, DARK = (184, 142, 84), (108, 76, 42)
wicker = [[None] * 64 for _ in range(64)]
for y in range(64):
    for x in range(64):
        upright = x % 6 == 0                            # stakes, and withies going in front of one and behind the next
        over = (y // 2 + x // 6) % 2 == 0
        k = (1.12 if y % 2 == 0 else 0.86) * (1.0 - 0.16 * abs((x % 6) - 3) / 3)
        c = tone(WEAVE, k * r.uniform(0.92, 1.08))
        if upright and not over:
            c = tone(DARK, r.uniform(0.95, 1.2))
        elif (x % 6 in (1, 5)) and over:
            c = tone(WEAVE, 0.72 * r.uniform(0.95, 1.05))
        wicker[y][x] = c
write_png("block/goat_basket", wicker)
rim = [[tone(WEAVE, (0.78 if (x + y) % 4 == 0 else 1.14 if (x + y) % 4 == 2 else 1.0) * r.uniform(0.95, 1.05)) for x in range(64)] for y in range(64)]  # a plait
write_png("block/goat_basket_rim", rim)

GOAT = ["#..........#", "##........##", ".##......##.", "..##.##.##..", "...######...", "###########.", "..#.####.#..", "...######...", "....####....", "....####....", ".....##....."]
for name, c in TEAMS:
    px = [[None] * 32 for _ in range(32)]
    for y in range(32):
        for x in range(32):
            k = (1.05 if (x + y) % 2 else 0.97) * r.uniform(0.97, 1.03)
            if y in (17, 18) or x in (1, 22):
                px[y][x] = tone((250, 242, 220), k)
            else:
                px[y][x] = tone(c, k * (0.9 if y > 18 else 1))
    for j, row in enumerate(GOAT):
        for i, ch in enumerate(row):
            if ch == "#":
                px[4 + j][6 + i] = tone((250, 244, 226), r.uniform(0.95, 1.02))
    write_png(f"block/goat_basket_{name}", px)


def box(a, b, tex, scale, faces="north south east west up down", off=(0, 0)):
    """scale: how many model pixels to a unit of texture."""
    w, h, d = (b[i] - a[i] for i in range(3))
    size = {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h), "up": (w, d), "down": (w, d)}
    out = {}
    for f in faces.split():
        u, v = size[f]
        out[f] = {"uv": [off[0], off[1], min(16, off[0] + u / scale), min(16, off[1] + v / scale)], "texture": tex}
    return {"from": list(a), "to": list(b), "faces": out}


els = [box((-12, 0, -12), (28, 2, 28), "#weave", 4), box((-10, 2, -10), (26, 3, 26), "#straw", 4, "up")]
for lo, hi, y0, y1 in ((-13, -10.4, 2, 8), (-14, -11.2, 8, 13)):              # it leans out a little towards the top
    a, b = 16 - hi, 16 - lo
    els += [box((lo, y0, lo), (b, y1, hi), "#weave", 4, off=(0, y0 / 4)), box((lo, y0, a), (b, y1, b), "#weave", 4, off=(0, y0 / 4)),
            box((lo, y0, hi), (hi, y1, a), "#weave", 4, "east west up down", (1, y0 / 4)), box((a, y0, hi), (b, y1, a), "#weave", 4, "east west up down", (1, y0 / 4))]
els += [box((-15, 13, -15), (31, 15, -10.6), "#rim", 4), box((-15, 13, 26.6), (31, 15, 31), "#rim", 4),
        box((-15, 13, -10.6), (-10.6, 15, 26.6), "#rim", 4, "east west up down"), box((26.6, 13, -10.6), (31, 15, 26.6), "#rim", 4, "east west up down")]
for z0, z1, f in ((-15.4, -15.1, "north"), (31.1, 31.4, "south")):             # a cloth over each side, with a goat on it
    els.append(box((-3.5, 5, z0), (19.5, 15.4, z1), "#cloth", 2, f"{f} up down east west"))
    els[-1]["faces"][f]["uv"] = [0, 0, 11.5, 9.6]
    els[-1]["faces"]["south" if f == "north" else "north"] = {"uv": [0, 0, 11.5, 9.6], "texture": "#cloth"}
for x0, x1, f in ((-15.4, -15.1, "west"), (31.1, 31.4, "east")):
    els.append(box((x0, 5, -3.5), (x1, 15.4, 19.5), "#cloth", 2, f"{f} up down north south"))
    els[-1]["faces"][f]["uv"] = [0, 0, 11.5, 9.6]
    els[-1]["faces"]["east" if f == "west" else "west"] = {"uv": [0, 0, 11.5, 9.6], "texture": "#cloth"}
for a, b in (((-3.5, 15, -15.4), (19.5, 15.4, -10)), ((-3.5, 15, 26), (19.5, 15.4, 31.4)), ((-15.4, 15, -3.5), (-10, 15.4, 19.5)), ((26, 15, -3.5), (31.4, 15.4, 19.5))):
    els.append(box(a, b, "#cloth", 2, off=(0, 9.6) if b[0] - a[0] > 10 else (12, 0)))
for e in els:
    for face in e["faces"].values():
        face["uv"] = [round(min(16, v), 3) for v in face["uv"]]
write_json(os.path.join(ASSETS, "models", "block", "goat_basket.json"), {
    "parent": "minecraft:block/block",
    "textures": {"weave": "skyborne:block/goat_basket", "rim": "skyborne:block/goat_basket_rim", "straw": "minecraft:block/hay_block_top", "cloth": "skyborne:block/goat_basket_gold", "particle": "skyborne:block/goat_basket"},
    "elements": els,
    "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, 2.4, 0], "scale": [0.31, 0.31, 0.31]}, "ground": {"translation": [0, 3, 0], "scale": [0.15, 0.15, 0.15]},
                "fixed": {"scale": [0.3, 0.3, 0.3]}, "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2, 0.2, 0.2]},
                "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.2, 0.2, 0.2]}, "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.2, 0.2, 0.2]}},
})
for name, _ in TEAMS[1:]:
    write_json(os.path.join(ASSETS, "models", "block", f"goat_basket_{name}.json"), {"parent": "skyborne:block/goat_basket", "textures": {"cloth": f"skyborne:block/goat_basket_{name}"}})
write_json(os.path.join(ASSETS, "blockstates", "goat_basket.json"),
           {"variants": {f"team={i}": {"model": "skyborne:block/goat_basket" + (f"_{n}" if i else "")} for i, (n, _) in enumerate(TEAMS)}})
write_json(os.path.join(ASSETS, "items", "goat_basket.json"), {"model": {"type": "minecraft:model", "model": "skyborne:block/goat_basket"}})
write_json(os.path.join(DATA, "skyborne", "loot_table", "blocks", "goat_basket.json"), {
    "type": "minecraft:block", "pools": [{"rolls": 1, "condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "name": "skyborne:goat_basket"}]}],
    "random_sequence": "skyborne:blocks/goat_basket"})
write_json(os.path.join(DATA, "skyborne", "recipe", "goat_basket.json"), {
    "type": "minecraft:crafting_shaped", "category": "misc", "key": {"S": "minecraft:stick", "W": "#minecraft:wool", "H": "minecraft:hay_block"},
    "pattern": ["S S", "SWS", "SHS"], "result": {"id": "skyborne:goat_basket", "count": 1}})
axe = os.path.join(DATA, "minecraft", "tags", "block", "mineable", "axe.json")
tag = json.load(open(axe))
if "skyborne:goat_basket" not in tag["values"]:
    tag["values"].append("skyborne:goat_basket")
    write_json(axe, tag)

# ------------------------------------------------------------------ the garland
px = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
for k in range(64):                                                             # leaves all the way round
    a = k / 64 * 2 * math.pi
    for rr in (5.0, 5.9):
        x, y = round(7.5 + math.cos(a) * rr), round(7.5 + math.sin(a) * rr * 0.96)
        if r.random() < 0.9:
            px[y][x] = tone(((74, 122, 58), (98, 146, 70), (58, 100, 52))[k % 3], r.uniform(0.92, 1.08))
PETALS = [((236, 92, 80), (250, 214, 110)), ((250, 250, 244), (246, 200, 72)), ((246, 196, 64), (150, 92, 40)), ((112, 142, 226), (250, 244, 214)), ((240, 150, 190), (255, 236, 180))]
for k in range(7):
    a = k / 7 * 2 * math.pi - 0.4
    x, y = round(7.5 + math.cos(a) * 5.3), round(7.5 + math.sin(a) * 5.2)
    petal, eye = PETALS[k % 5]
    for dx, dy in ((0, -1), (1, 0), (0, 1), (-1, 0)):
        if 0 <= x + dx < 16 and 0 <= y + dy < 16:
            px[y + dy][x + dx] = tone(petal, 1.05 if dy < 0 or dx < 0 else 0.88)
    px[y][x] = tone(eye, 1)
write_png("item/flower_garland", px)
write_json(os.path.join(ASSETS, "models", "item", "flower_garland.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "skyborne:item/flower_garland"}})
write_json(os.path.join(ASSETS, "items", "flower_garland.json"), {"model": {"type": "minecraft:model", "model": "skyborne:item/flower_garland"}})
write_json(os.path.join(DATA, "skyborne", "recipe", "flower_garland.json"), {
    "type": "minecraft:crafting_shaped", "category": "misc", "key": {"F": "#minecraft:small_flowers", "S": "minecraft:string"},
    "pattern": ["FFF", "FSF", "FFF"], "result": {"id": "skyborne:flower_garland", "count": 1}})

# ------------------------------------------------------------------ hide on the left (back over belly), a wing on the right
W, H = 128, 64
sky = [[(0, 0, 0, 0)] * W for _ in range(H)]
for y in range(H):
    for x in range(W // 2):
        belly = y >= H // 2
        k = (1.32 if belly else 0.92) * (0.9 if (x + (y // 4) * 3) % 6 == 0 or y % 4 == 0 else 1.0) * r.uniform(0.95, 1.05)
        sky[y][x] = tone((178, 178, 178), k)
BONES = [0.02, 0.27, 0.50, 0.74, 0.99]                                         # where the fingers run
for y in range(H):
    for x in range(W // 2, W):
        u, v = (x - W // 2) / (W // 2 - 1), y / (H - 1)
        i = max(k for k in range(len(BONES)) if BONES[k] <= max(u, 0.02))
        lo, hi = BONES[i], BONES[min(i + 1, len(BONES) - 1)]
        m = 0 if hi == lo else (u - lo) / (hi - lo)
        if v > 1 - 0.30 * max(0.0, math.sin(math.pi * m)) ** 0.8:                         # scallops between them
            continue
        finger = min(abs(u - b) for b in BONES) < 0.012 or v < 0.07
        sky[y][x] = tone((120, 120, 120) if finger else (214, 214, 214), (1.04 - 0.30 * v) * r.uniform(0.97, 1.03))
write_png("entity/crossing", sky)
print("goat run and crossing assets written")
