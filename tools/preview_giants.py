"""
Pictures of the Elder, the Tyrant and the gate, made from the files the game loads.

    python3 tools/preview_giants.py --out <file.png> name[:animation[:time[:yaw[:pitch[:cracks]]]]] ...

idle+roar lays a roar over standing still, the way the game does. cracks 1..4 puts the light in the Tyrant's cracks and takes off the plates that would be gone by then.
"""
import argparse, json, os
import numpy as np
from PIL import Image
import preview_dragons as P

LOOSE = [("plate_a",), ("plate_b", "plate_c"), ("plate_d", "plate_e")]


def load(name):
    e = os.path.join(P.ROOT, "geckolib")
    geo = json.load(open(os.path.join(e, "models", "entity", f"{name}.geo.json")))["minecraft:geometry"][0]
    anim = json.load(open(os.path.join(e, "animations", "entity", f"{name}.animation.json")))["animations"]
    tex, glow = (np.array(Image.open(os.path.join(P.ROOT, "textures", "entity", f"{name}{s}.png")).convert("RGBA")) for s in ("", "_glowmask"))
    return geo, anim, tex, glow


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("shots", nargs="+")
    ap.add_argument("--out", required=True)
    ap.add_argument("--size", type=int, default=520)
    ap.add_argument("--cols", type=int, default=3)
    ap.add_argument("--night", action="store_true")
    a = ap.parse_args()
    cache, ims = {}, []
    for shot in a.shots:
        name, anim, t, yaw, pitch, cracks = (shot.split(":") + ["", "", "", "", "", ""])[:6] if shot.count(":") >= 5 else (shot.split(":") + ["", "0", "35", "15", "0"][shot.count(":"):])[:6]
        geo, anims, tex, glow = cache.setdefault(name, load(name))
        cracks, hide, layers = int(cracks or 0), ["lids"], []
        if cracks:
            lit = np.array(Image.open(os.path.join(P.ROOT, "textures", "entity", f"{name}_cracks{cracks}.png")).convert("RGBA"))
            layers = [lit]
            glow = np.where(lit[..., 3:] > 0, lit, glow)
            hide += [b for row in LOOSE[:min(cracks, 3)] for b in row]
            if cracks == 4:
                hide += ["collar", "chain1", "chain2", "chain3"]
        find = lambda n: next((v for k, v in anims.items() if k.split(".")[-1] == n), next(iter(anims.values())))
        one = P.layered(find(anim.split("+")[0]), find(anim.split("+")[1]), float(t)) if "+" in anim else find(anim)
        if anim == "sleep":
            hide.remove("lids")
        ims.append(P.render(geo, tex, glow, one, float(t), float(yaw), float(pitch), a.size, hide=hide, overlays=layers, night=a.night))
    cols = min(a.cols, len(ims))
    sheet = Image.new("RGB", (cols * a.size, -(-len(ims) // cols) * a.size))
    for i, im in enumerate(ims):
        sheet.paste(im, (i % cols * a.size, i // cols * a.size))
    sheet.save(a.out)
