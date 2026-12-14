"""
Generates the placeholder dragon: GeckoLib model, texture, animations, and the spawn egg texture.

    python3 tools/gen_placeholder_dragon.py

This is a stand-in until a proper Blockbench model replaces it. Units are pixels (16 = one block).
The front of the dragon faces -Z. Bone names are what DragonEntity / future code refers to, so keep them
when you remake the model in Blockbench: root, body, neck, head, jaw, tail1-3, tail_fin, *_leg, *_wing.
"""
import json, os, random, struct, zlib

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "skyborne")
TEX_W, TEX_H = 128, 128
random.seed(7)

# ------------------------------------------------------------------ palette
SCALE = (38, 40, 48)       # near-black scales with a blue tint
SCALE_DARK = (24, 25, 31)
BELLY = (62, 66, 80)
MEMBRANE = (44, 46, 60)
SPIKE = (90, 92, 104)
EYE = (150, 220, 70)
PUPIL = (10, 12, 8)
TOOTH = (225, 222, 205)

# ------------------------------------------------------------------ geometry
# Each cube: (origin xyz, size whd, paint style). Sizes are whole pixels so box UV stays clean.
bones = []

def bone(name, parent, pivot, cubes):
    bones.append({"name": name, "parent": parent, "pivot": pivot, "cubes": cubes})

bone("root", None, [0, 0, 0], [])
bone("body", "root", [0, 13, 0], [
    ([-5, 9, -8], [10, 9, 17], "body"),          # torso
    ([-4, 8, -6], [8, 2, 12], "belly"),          # belly
    ([-0.5, 18, -6], [1, 2, 2], "spike"),        # back spikes
    ([-0.5, 18, -1], [1, 2, 2], "spike"),
    ([-0.5, 18, 4], [1, 2, 2], "spike"),
])
bone("neck", "body", [0, 15, -7], [
    ([-3, 13, -13], [6, 6, 6], "body"),
    ([-2.5, 16, -17], [5, 5, 5], "body"),
])
bone("head", "neck", [0, 19, -16], [
    ([-4, 17, -24], [8, 7, 8], "body"),          # skull
    ([-3, 17, -29], [6, 4, 5], "body"),          # snout
    ([3.5, 20, -23], [1, 2, 2], "eye"),          # eyes
    ([-4.5, 20, -23], [1, 2, 2], "eye"),
    ([1.5, 24, -19], [2, 2, 5], "spike"),        # horns sweeping back
    ([-3.5, 24, -19], [2, 2, 5], "spike"),
    ([4, 21, -17], [1, 3, 3], "membrane"),       # ear frills
    ([-5, 21, -17], [1, 3, 3], "membrane"),
])
bone("jaw", "head", [0, 17, -22], [
    ([-2.5, 15, -28], [5, 2, 7], "belly"),
    ([-2.5, 17, -28], [5, 1, 1], "tooth"),
])
bone("tail1", "body", [0, 15, 9], [([-3, 12, 8], [6, 5, 8], "body"), ([-0.5, 17, 11], [1, 1, 2], "spike")])
bone("tail2", "tail1", [0, 14.5, 16], [([-2, 12.5, 16], [4, 4, 8], "body"), ([-0.5, 16.5, 19], [1, 1, 2], "spike")])
bone("tail3", "tail2", [0, 14, 24], [([-1.5, 13, 24], [3, 3, 8], "body")])
bone("tail_fin", "tail3", [0, 14.5, 31], [([-4, 14, 29], [8, 1, 4], "membrane")])

for side, x in (("right", 1), ("left", -1)):
    def ox(a, w):
        # mirror an x origin for the left side
        return a if x == 1 else -a - w
    bone(f"front_{side}_leg", "body", [4 * x, 10, -5], [
        ([ox(3, 3), 3, -6.5], [3, 8, 3], "body"),
        ([ox(2.5, 4), 0, -8], [4, 3, 5], "body"),
    ])
    bone(f"back_{side}_leg", "body", [4 * x, 12, 5], [
        ([ox(3, 4), 5, 3], [4, 8, 5], "body"),
        ([ox(3, 3), 1, 4], [3, 5, 3], "body"),
        ([ox(2.5, 4), 0, 2], [4, 2, 5], "body"),
    ])
    # Folded wings: arm bone along the top of the flank, membrane draped down the side.
    bone(f"{side}_wing", "body", [5 * x, 18, -5], [
        ([ox(5, 2), 17, -6], [2, 2, 13], "body"),
        ([ox(5.5, 1), 11, -4], [1, 6, 15], "membrane"),
        ([ox(5.5, 1), 12, 11], [1, 5, 3], "membrane"),
    ])
    bone(f"{side}_wing_tip", f"{side}_wing", [6 * x, 18, 7], [
        ([ox(5, 2), 17, 7], [2, 1, 6], "spike"),
    ])

# ------------------------------------------------------------------ UV packing (box UV, shelf packer)
pixels = [[(0, 0, 0, 0)] * TEX_W for _ in range(TEX_H)]
cursor_x, cursor_y, shelf_h = 0, 0, 0

def alloc(w, h, d):
    global cursor_x, cursor_y, shelf_h
    need_w, need_h = 2 * (d + w), d + h
    if cursor_x + need_w > TEX_W:
        cursor_x, cursor_y, shelf_h = 0, cursor_y + shelf_h, 0
    if cursor_y + need_h > TEX_H:
        raise SystemExit("texture too small")
    uv = [cursor_x, cursor_y]
    cursor_x += need_w
    shelf_h = max(shelf_h, need_h)
    return uv

def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)

def put(x, y, c):
    if 0 <= x < TEX_W and 0 <= y < TEX_H:
        pixels[y][x] = (*c, 255)

def fill(x0, y0, w, h, base, noise=0.12, scales=True):
    for yy in range(h):
        for xx in range(w):
            k = 1 + random.uniform(-noise, noise)
            if scales and (xx + (yy // 2) * 2) % 4 == 0 and yy % 2 == 0:
                k *= 0.82  # scale pattern
            put(x0 + xx, y0 + yy, shade(base, k))

def paint(uv, size, style):
    w, h, d = (int(s) for s in size)
    u, v = uv
    base = {"body": SCALE, "belly": BELLY, "membrane": MEMBRANE, "spike": SPIKE, "eye": EYE, "tooth": TOOTH}[style]
    scales = style in ("body", "belly")
    fill(u + d, v, w, d, shade(base, 0.8) if style == "body" else base, scales=scales)          # top
    fill(u + d + w, v, w, d, BELLY if style == "body" else base, scales=scales)                 # bottom
    fill(u, v + d, 2 * (d + w), h, base, scales=scales)                                         # sides
    if style == "body":
        # darker ridge on the upper row of each side
        for xx in range(2 * (d + w)):
            put(u + xx, v + d, shade(SCALE_DARK, 1 + random.uniform(-0.1, 0.1)))
    if style == "eye":
        for yy in range(h):  # slit pupil down the middle of each side face
            put(u + d // 2, v + d + yy, PUPIL)
            put(u + d + w + d // 2, v + d + yy, PUPIL)

painted = []
geo_bones = []
for b in bones:
    entry = {"name": b["name"], "pivot": b["pivot"]}
    if b["parent"]:
        entry["parent"] = b["parent"]
    cubes = []
    for origin, size, style in b["cubes"]:
        uv = alloc(*size)
        painted.append((uv, size, style))
        cubes.append({"origin": origin, "size": size, "uv": uv})
    if cubes:
        entry["cubes"] = cubes
    geo_bones.append(entry)

geo = {
    "format_version": "1.12.0",
    "minecraft:geometry": [{
        "description": {
            "identifier": "geometry.skyborne.dragon",
            "texture_width": TEX_W, "texture_height": TEX_H,
            "visible_bounds_width": 4, "visible_bounds_height": 3, "visible_bounds_offset": [0, 1, 0],
        },
        "bones": geo_bones,
    }],
}

# ------------------------------------------------------------------ animations
def kf(*frames):
    """frames: (time, [x, y, z]) -> GeckoLib keyframe dict"""
    return {f"{t:g}": {"vector": v, "easing": "easeInOutSine"} for t, v in frames}

def loop(length, bones_):
    return {"loop": True, "animation_length": length, "bones": bones_}

def sway(amp, length, phase=0.0, axis=1):
    """Smooth back-and-forth on one axis. phase is a fraction of the cycle (0.25 = a quarter behind)."""
    wave = [0, 1, 0, -1]
    shift = round(phase * 4)
    pts = []
    for i in range(5):
        val = [0, 0, 0]
        val[axis] = amp * wave[(i - shift) % 4]
        pts.append((length * i / 4, val))
    return kf(*pts)

idle = loop(4.0, {
    "body": {"scale": kf((0, [1, 1, 1]), (2, [1.02, 1.03, 1.0]), (4, [1, 1, 1]))},       # breathing
    "neck": {"rotation": kf((0, [0, 0, 0]), (2, [4, 0, 0]), (4, [0, 0, 0]))},
    "head": {"rotation": kf((0, [0, 0, 0]), (1, [0, 6, 0]), (2, [-3, 0, 0]), (3, [0, -6, 0]), (4, [0, 0, 0]))},
    "jaw": {"rotation": kf((0, [0, 0, 0]), (3.4, [0, 0, 0]), (3.6, [-8, 0, 0]), (4, [0, 0, 0]))},
    "tail1": {"rotation": sway(6, 4.0)},
    "tail2": {"rotation": sway(9, 4.0, 0.25)},
    "tail3": {"rotation": sway(12, 4.0, 0.5)},
    "tail_fin": {"rotation": sway(8, 4.0, 0.75)},
    "right_wing": {"rotation": kf((0, [0, 0, 0]), (2, [0, 0, 3]), (4, [0, 0, 0]))},
    "left_wing": {"rotation": kf((0, [0, 0, 0]), (2, [0, 0, -3]), (4, [0, 0, 0]))},
})

L = 1.0
walk = loop(L, {
    "body": {"position": kf((0, [0, 0, 0]), (0.25, [0, 0.6, 0]), (0.5, [0, 0, 0]), (0.75, [0, 0.6, 0]), (1, [0, 0, 0])),
             "rotation": sway(2, L, 0, axis=2)},
    "neck": {"rotation": kf((0, [3, 0, 0]), (0.25, [-2, 0, 0]), (0.5, [3, 0, 0]), (0.75, [-2, 0, 0]), (1, [3, 0, 0]))},
    "head": {"rotation": kf((0, [-3, 0, 0]), (0.25, [2, 0, 0]), (0.5, [-3, 0, 0]), (0.75, [2, 0, 0]), (1, [-3, 0, 0]))},
    "front_right_leg": {"rotation": kf((0, [25, 0, 0]), (0.5, [-25, 0, 0]), (1, [25, 0, 0]))},
    "back_left_leg": {"rotation": kf((0, [25, 0, 0]), (0.5, [-25, 0, 0]), (1, [25, 0, 0]))},
    "front_left_leg": {"rotation": kf((0, [-25, 0, 0]), (0.5, [25, 0, 0]), (1, [-25, 0, 0]))},
    "back_right_leg": {"rotation": kf((0, [-25, 0, 0]), (0.5, [25, 0, 0]), (1, [-25, 0, 0]))},
    "tail1": {"rotation": sway(8, L)},
    "tail2": {"rotation": sway(10, L, 0.25)},
    "tail3": {"rotation": sway(12, L, 0.5)},
    "tail_fin": {"rotation": sway(10, L, 0.75)},
    "right_wing": {"rotation": sway(3, L, 0, axis=2)},
    "left_wing": {"rotation": sway(3, L, 0.5, axis=2)},
})

lie = {"rotation": kf((0, [80, 0, 0]))}
sit = loop(4.0, {
    # Sphinx pose: body lowered, legs tucked forward, tail curled to one side.
    "body": {"position": kf((0, [0, -7, 0])), "scale": kf((0, [1, 1, 1]), (2, [1.02, 1.03, 1]), (4, [1, 1, 1]))},
    "front_right_leg": lie, "front_left_leg": lie, "back_right_leg": lie, "back_left_leg": lie,
    "neck": {"rotation": kf((0, [-6, 0, 0]), (2, [-3, 0, 0]), (4, [-6, 0, 0]))},
    "head": {"rotation": kf((0, [4, 0, 0]), (2, [2, 4, 0]), (4, [4, 0, 0]))},
    "tail1": {"rotation": kf((0, [0, 20, 0]))},
    "tail2": {"rotation": kf((0, [0, 25, 0]), (2, [0, 30, 0]), (4, [0, 25, 0]))},
    "tail3": {"rotation": kf((0, [0, 30, 0]))},
    "tail_fin": {"rotation": kf((0, [0, 15, 0]), (2, [0, 25, 0]), (4, [0, 15, 0]))},
})

# ---- flight. Wings swing out about Z (right wing +, left wing -) and stretch along their folded height,
# which becomes the span once spread. Legs tuck back (the opposite of the sphinx "lie" pose), tail streams out.
WING_SPAN = [1, 2.8, 1.15]
tuck = {"rotation": kf((0, [-70, 0, 0]))}

def wings(frames_right):
    """frames_right: [(time, z_degrees)] for the right wing; the left wing mirrors it."""
    r = kf(*[(t, [0, 0, z]) for t, z in frames_right])
    l = kf(*[(t, [0, 0, -z]) for t, z in frames_right])
    span = kf((0, WING_SPAN))
    return {"right_wing": {"rotation": r, "scale": span}, "left_wing": {"rotation": l, "scale": span}}

def tips(frames_right):
    r = kf(*[(t, [0, 0, z]) for t, z in frames_right])
    l = kf(*[(t, [0, 0, -z]) for t, z in frames_right])
    return {"right_wing_tip": {"rotation": r}, "left_wing_tip": {"rotation": l}}

def flight_body(length, tail_amp=4):
    return {
        "front_right_leg": tuck, "front_left_leg": tuck, "back_right_leg": tuck, "back_left_leg": tuck,
        "neck": {"rotation": kf((0, [-4, 0, 0]))},
        "tail1": {"rotation": sway(tail_amp, length)},
        "tail2": {"rotation": sway(tail_amp * 1.2, length, 0.25)},
        "tail3": {"rotation": sway(tail_amp * 1.5, length, 0.5)},
        "tail_fin": {"rotation": sway(tail_amp * 1.2, length, 0.75)},
    }

# Powered flight: a full wingbeat every 0.7 s (14 ticks, matched to the flap sound). Fast downstroke, slower recovery.
FL = 0.7
fly = loop(FL, {**flight_body(FL),
    **wings([(0, 55), (0.28, 125), (0.7, 55)]),
    **tips([(0, -25), (0.28, 30), (0.7, -25)]),
    "body": {"position": kf((0, [0, -0.6, 0]), (0.28, [0, 0.8, 0]), (0.7, [0, -0.6, 0]))},
})

# Glide: wings locked out, a slow ripple in the membrane.
GL = 3.0
glide = loop(GL, {**flight_body(GL, 3),
    **wings([(0, 92), (1.5, 96), (3.0, 92)]),
    **tips([(0, 4), (1.5, -4), (3.0, 4)]),
})

# Dive: wings swept half-closed, nose forward, tail straight.
DL = 0.5
dive = loop(DL, {**flight_body(DL, 2),
    **wings([(0, 38), (0.25, 42), (0.5, 38)]),
    **tips([(0, -40), (0.5, -40)]),
    "neck": {"rotation": kf((0, [-10, 0, 0]))},
})

# Hover: quick deep beats, body upright-ish, legs hanging.
HL = 0.55
hang = {"rotation": kf((0, [-20, 0, 0]))}
hover = loop(HL, {**flight_body(HL, 6),
    **wings([(0, 40), (0.22, 135), (0.55, 40)]),
    **tips([(0, -35), (0.22, 35), (0.55, -35)]),
    "front_right_leg": hang, "front_left_leg": hang, "back_right_leg": hang, "back_left_leg": hang,
    "body": {"position": kf((0, [0, -1, 0]), (0.22, [0, 1, 0]), (0.55, [0, -1, 0]))},
})

animations = {"format_version": "1.8.0", "animations": {
    "animation.dragon.idle": idle,
    "animation.dragon.walk": walk,
    "animation.dragon.sit": sit,
    "animation.dragon.fly": fly,
    "animation.dragon.glide": glide,
    "animation.dragon.dive": dive,
    "animation.dragon.hover": hover,
}}

# ------------------------------------------------------------------ write files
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

write_json(os.path.join(ROOT, "geckolib", "models", "entity", "dragon.geo.json"), geo)
write_json(os.path.join(ROOT, "geckolib", "animations", "entity", "dragon.animation.json"), animations)

# One skin per species (the field guide palettes). Same model, same UV layout, different colours.
SPECIES_PALETTES = {
    #              scale            dark            belly            membrane         spike            eye
    "nightglide": ((30, 36, 62),   (12, 16, 34),   (58, 66, 104),   (36, 44, 86),    (120, 132, 190), (150, 220, 70)),
    "cinderhorn": ((120, 44, 40),  (59, 16, 32),   (214, 128, 74),  (170, 70, 46),   (255, 210, 168), (255, 200, 40)),
    "tidewyrm":   ((18, 110, 118), (4, 52, 63),    (150, 220, 210), (30, 140, 150),  (191, 243, 238), (250, 240, 120)),
    "rimeback":   ((150, 190, 205), (91, 111, 174), (225, 240, 240), (190, 225, 230), (255, 255, 255), (80, 170, 255)),
    "twinstorm":  ((64, 62, 92),   (29, 27, 46),   (120, 118, 150), (91, 88, 120),   (242, 228, 107), (242, 228, 107)),
    "thornquill": ((70, 120, 58),  (47, 93, 42),   (200, 220, 140), (120, 170, 90),  (246, 240, 194), (230, 120, 40)),
}
for i, (sid, pal) in enumerate(SPECIES_PALETTES.items()):
    SCALE, SCALE_DARK, BELLY, MEMBRANE, SPIKE, EYE = pal
    random.seed(100 + i)
    pixels[:] = [[(0, 0, 0, 0)] * TEX_W for _ in range(TEX_H)]
    for uv, size, style in painted:
        paint(uv, size, style)
    write_png(os.path.join(ROOT, "textures", "entity", f"dragon_{sid}.png"), pixels, TEX_W, TEX_H)
SCALE, SCALE_DARK, BELLY, MEMBRANE, SPIKE, EYE = SPECIES_PALETTES["nightglide"]

# Spawn egg: dark speckled egg with green spots.
egg = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
for y in range(16):
    for x in range(16):
        dx, dy = (x - 7.5) / 5.5, (y - 8.5) / (7.0 if y > 8 else 7.5)
        if dx * dx + dy * dy <= 1.0:
            c = shade(SCALE, 1.25 + random.uniform(-0.12, 0.12) - 0.35 * dx)
            if random.random() < 0.13:
                c = EYE
            egg[y][x] = (*c, 255)
write_png(os.path.join(ROOT, "textures", "item", "dragon_spawn_egg.png"), egg, 16, 16)
print(f"bones={len(geo_bones)} cubes={sum(len(b.get('cubes', [])) for b in geo_bones)} texture rows used={cursor_y + shelf_h}/{TEX_H}")
