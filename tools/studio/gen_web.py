"""
Packs the dragons for the website: the game's own models and animations, with the air squeezed out.

    python3 tools/studio/gen_web.py

Writes docs/site/dragons/<species>.json (bones, boxes, animations) and <species>.png, one sheet with every coat in a row, the pixels
that glow underneath each, and the saddle and its cloth in the last column.
"""
import json, os, re, sys
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..", "..")
A = os.path.join(ROOT, "src", "main", "resources", "assets", "skyborne")
OUT = os.path.join(ROOT, "docs", "site", "dragons")
KEEP = ("idle", "walk", "run", "sit", "sleep", "fly", "glide", "dive", "hover", "roar", "roar_air", "shake", "nuzzle", "stretch", "blink")
FACES = ("north", "south", "west", "east", "up", "down")
THIN = ("web", "finger", "wing", "forearm", "fin", "ear", "hood", "sail")
SPECIES = ("nightglide", "cinderhorn", "tidewyrm", "rimeback", "twinstorm", "thornquill", "duneskate", "mirehood", "lumenmoth")


def r(v, n=3):
    v = round(float(v), n)
    return int(v) if v == int(v) else v


def keys(ch):
    if ch is None:
        return 0
    if isinstance(ch, list):
        return [0] + [r(x) for x in ch]
    out = []
    for t, v in sorted((float(k), v["vector"] if isinstance(v, dict) else v) for k, v in ch.items()):
        out += [r(t)] + [r(x, 2) for x in v]
    return out


def model(name, keep):
    g = json.load(open(os.path.join(A, "geckolib", "models", "entity", name + ".geo.json")))["minecraft:geometry"][0]
    index = {b["name"]: i for i, b in enumerate(g["bones"])}
    bones, cubes = [], []
    for b in g["bones"]:
        bones.append([b["name"], index.get(b.get("parent"), -1)] + [r(v) for v in b["pivot"]] + [r(v) for v in b.get("rotation", (0, 0, 0))])
        assert index.get(b.get("parent"), -1) < index[b["name"]], "a bone comes before its parent"
        for c in b.get("cubes", []):
            row = [index[b["name"]], int(any(k in b["name"] for k in THIN) and min(c["size"]) <= 1.01), r(c.get("inflate", 0))]
            row += [r(v) for v in c["origin"]] + [r(v) for v in c["size"]]
            row += [r(v) for v in c.get("pivot", (0, 0, 0))] + [r(v) for v in c.get("rotation", (0, 0, 0))]
            for f in FACES:
                q = c["uv"].get(f)
                row += [r(v) for v in q["uv"] + q["uv_size"]] if q else [0, 0, 0, 0]
            cubes.append(row)
    anims = {}
    for k, a in json.load(open(os.path.join(A, "geckolib", "animations", "entity", name + ".animation.json")))["animations"].items():
        k = k.split(".")[-1]
        if k in keep:
            anims[k] = [r(a.get("animation_length", 1)), int(a.get("loop") is True), {index[b]: [keys(ch.get("rotation")), keys(ch.get("position")), keys(ch.get("scale"))] for b, ch in a["bones"].items() if b in index}]
    return {"size": g["description"]["texture_width"], "bones": bones, "cubes": cubes, "anims": anims}


def rider(who="folk_isla", lean=20):
    """A player-shaped person sitting in a saddle, baked: the website doesn't need to move them."""
    import math
    import numpy as np
    sys.path.insert(0, os.path.join(ROOT, "tools"))
    from preview_dragons import rot_zyx
    parts = {"head": ((0, 0), (32, 0), 8, 8, 8, (0, 24, 0), (-4, 0, -4), (-4, 0, 0)), "body": ((16, 16), (16, 32), 8, 12, 4, (0, 24, 0), (-4, -12, -2), (0, 0, 0)),
             "arm_r": ((40, 16), (40, 32), 4, 12, 4, (-5, 22, 0), (-3, -10, -2), (-46, -10, 0)), "arm_l": ((32, 48), (48, 48), 4, 12, 4, (5, 22, 0), (-1, -10, -2), (-46, 10, 0)),
             "leg_r": ((0, 16), (0, 32), 4, 12, 4, (-2, 12, 0), (-2, -12, -2), (-81, 18, 5)), "leg_l": ((16, 48), (0, 48), 4, 12, 4, (2, 12, 0), (-2, -12, -2), (-81, -18, -5))}
    out = []
    L = rot_zyx(math.radians(-lean), 0, 0)
    for part, (inner, outer, w, h, d, pivot, off, turn) in parts.items():
        rx, ry, rz = (math.radians(v) for v in turn)
        R = rot_zyx(-rx, ry, -rz)
        for (u, v), g in ((inner, 0), (outer, 0.5 if part == "head" else 0.28)):
            x0, y0, z0 = (o - g for o in off)
            x1, y1, z1 = x0 + w + 2 * g, y0 + h + 2 * g, z0 + d + 2 * g
            for c, uu, vv, fw, fh in (([(x0, y1, z1), (x0, y1, z0), (x0, y0, z0), (x0, y0, z1)], u, v + d, d, h), ([(x0, y1, z0), (x1, y1, z0), (x1, y0, z0), (x0, y0, z0)], u + d, v + d, w, h),
                                      ([(x1, y1, z0), (x1, y1, z1), (x1, y0, z1), (x1, y0, z0)], u + d + w, v + d, d, h), ([(x1, y1, z1), (x0, y1, z1), (x0, y0, z1), (x1, y0, z1)], u + 2 * d + w, v + d, w, h),
                                      ([(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)], u + d, v, w, d), ([(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)], u + d + w, v, w, d)):
                for p, (a, b) in zip(c, ((0, 0), (1, 0), (1, 1), (0, 1))):
                    q = L @ (R @ np.array(p, float) + np.array(pivot) - np.array([0, 12, 0]))
                    out += [r(x * 0.0586, 3) for x in q] + [uu + a * fw, vv + b * fh]
    return out


def words():
    """The game's own words for d/index.html: names, coats, tempers, and the diary without its places and details."""
    lang = json.load(open(os.path.join(A, "lang", "en_us.json")))
    part = lambda pre: {k[len(pre):]: v for k, v in lang.items() if k.startswith(pre)}
    diary = {}
    for k, v in part("story.skyborne.").items():
        if k == "somewhere" or k == "struck" or k.startswith("page."):
            continue                                         # nobody sends a stranger the day they hit it
        v = re.sub(r"^%s\. ", "", v).replace(" (%s)", "")
        if k == "named":
            v = v.replace("%s", "{name}")
        if "%" not in v:
            diary[k] = v
    out = {"species": {s: lang["species.skyborne." + s] for s in SPECIES}, "coat": {s: part(f"coat.skyborne.{s}.") for s in SPECIES},
           "temper": part("story.skyborne.page.temper."), "age": [lang[f"story.skyborne.page.age.{i}"] for i in range(4)], "diary": diary,
           "marks": {k: v.replace("%s ", "") for k, v in part("marks.skyborne.").items() if "%s " in v and k != "both"}, "shade": {k: v for k, v in part("marks.skyborne.shade.").items() if "." not in k}}
    json.dump(out, open(os.path.join(OUT, "..", "words.json"), "w"), ensure_ascii=False, separators=(",", ":"))
    print(len(diary), "diary lines")


def main():
    os.makedirs(OUT, exist_ok=True)
    tex = os.path.join(A, "textures", "entity")
    total = 0
    for sid in SPECIES:
        m = model("dragon_" + sid, KEEP)
        pre = f"dragon_{sid}"
        coats = [""] + sorted(f[len(pre) + 1:-len("_glowmask.png")] for f in os.listdir(tex) if f.startswith(pre + "_") and f.endswith("_glowmask.png") and f != pre + "_glowmask.png")
        sheet = Image.new("RGBA", (256 * (len(coats) + 1), 512))
        for i, c in enumerate(coats):
            n = pre + ("_" + c if c else "")
            sheet.paste(Image.open(os.path.join(tex, n + ".png")).convert("RGBA"), (i * 256, 0))
            sheet.paste(Image.open(os.path.join(tex, n + "_glowmask.png")).convert("RGBA"), (i * 256, 256))
        for y, n in ((0, "_tack"), (256, "_cloth")):
            sheet.paste(Image.open(os.path.join(tex, pre + n + ".png")).convert("RGBA"), (len(coats) * 256, y))
        m["coats"] = coats
        sheet.save(os.path.join(OUT, sid + ".png"), optimize=True)
        json.dump(m, open(os.path.join(OUT, sid + ".json"), "w"), separators=(",", ":"))
        marks = Image.new("RGB", (256 * 3, 256))             # where each marking goes, three to a picture; engine.js paints them on
        for i in range(3):
            marks.paste(Image.open(os.path.join(tex, f"{pre}_marks{i}.png")).convert("RGB"), (i * 256, 0))
        marks.save(os.path.join(OUT, sid + "_marks.png"), optimize=True)
        kb = [os.path.getsize(os.path.join(OUT, sid + e)) // 1024 for e in (".json", ".png")]
        total += sum(kb)
        print(f"{sid:11} {len(m['bones'])} bones {len(m['cubes'])} boxes {kb[0]} KB + {kb[1]} KB  coats {', '.join(c or 'plain' for c in coats)}")
    Image.open(os.path.join(tex, "person", "folk_isla.png")).convert("RGBA").save(os.path.join(OUT, "rider.png"), optimize=True)
    json.dump(rider(), open(os.path.join(OUT, "rider.json"), "w"), separators=(",", ":"))
    print(total, "KB in all")
    words()


if __name__ == "__main__":
    main()
