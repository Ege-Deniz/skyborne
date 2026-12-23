"""
Draws the crafting grids on the website's "Your first day" page straight from the mod's own recipes, so the page can't disagree with the game.

    python3 tools/studio/gen_first_day.py            rewrites docs/first-day/index.html between its recipe marks, and docs/site/img/items/
    python3 tools/studio/gen_first_day.py --check    changes nothing; says so and stops with an error if the page is out of date

The things you end up with have the mod's own icons. The things you put in are plain tiles with a letter on them: Minecraft's own
pictures aren't ours to use. Other folders: --root <project> --docs <docs>.
"""
import argparse, json, os, re, sys
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
# what goes in: letter, name, how many are called what, tile colour, letter colour
THINGS = {
    "minecraft:leather": ("L", "leather", "leather", "#8a4a26", "#fff4ea"),
    "minecraft:string": ("S", "string", "string", "#efe9df", "#1c1838"),
    "minecraft:iron_ingot": ("I", "iron ingot", "iron ingots", "#c3c8d2", "#1c1838"),
    "minecraft:stick": ("S", "stick", "sticks", "#6b4a26", "#fff4ea"),
    "minecraft:hay_block": ("H", "hay bale", "hay bales", "#e0b23a", "#1c1838"),
    "minecraft:bone": ("B", "bone", "bones", "#efe9df", "#1c1838"),
    "minecraft:gold_ingot": ("G", "gold ingot", "gold ingots", "#ffc64f", "#1c1838"),
    "minecraft:feather": ("F", "feather", "feathers", "#ffffff", "#1c1838"),
}
COUNT = ["no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"]


def words(items, joiner="and"):
    return items[0] if len(items) == 1 else ", ".join(items[:-1]) + f" {joiner} " + items[-1]


def grid(recipe, name):
    """One recipe as a figure: nine squares, an arrow, and what comes out."""
    shaped = recipe["type"] == "minecraft:crafting_shaped"
    if shaped:
        rows = [[recipe["key"].get(c) for c in row.ljust(3)] for row in recipe["pattern"]]
        rows = [[None] * 3] * (3 - len(rows)) + rows
    else:
        assert recipe["type"] == "minecraft:crafting_shapeless", recipe["type"]
        got = recipe["ingredients"] + [None] * (9 - len(recipe["ingredients"]))
        rows = [got[i:i + 3] for i in (3, 0, 6)]         # any order will do, so they sit in the middle row
    flat = [t for row in rows for t in row if t]
    assert all(t in THINGS for t in flat), f"{name}: no tile for {set(flat) - set(THINGS)}"
    kinds = sorted(set(flat), key=flat.index)
    said = "; ".join(", ".join(THINGS[t][1] if t else "nothing" for t in row) for row in rows if any(row)) if shaped else words([THINGS[t][1] for t in kinds]) + ", in any order"
    cells = "".join(f'<i style="background:{THINGS[t][3]};color:{THINGS[t][4]}">{THINGS[t][0]}</i>' if t else "<i></i>" for row in rows for t in row)
    need = words([f"<b>{THINGS[t][0]}</b> {COUNT[flat.count(t)]} {THINGS[t][1 if flat.count(t) == 1 else 2]}" for t in kinds])
    out = recipe["result"]["id"].split(":")[1]
    return (f'<figure class="make" id="{name.split("_")[-1]}"><div class="table" role="img" aria-label="Crafting grid: {said}">'
            f'<div class="grid">{cells}</div><span class="arrow"></span><img src="../site/img/items/{out}.png" width="80" height="80" alt=""></div>'
            f'<figcaption>{need}{"" if shaped else ", in any order"}</figcaption></figure>')


def block(model, assets, px=5):
    """A block the way the game shows it in your hand, from its own model and textures."""
    size = 32 * px
    im = Image.new("RGBA", (size, size))
    d = ImageDraw.Draw(im)
    tex = {k: Image.open(os.path.join(assets, "textures", v.split(":")[1] + ".png")).convert("RGBA") for k, v in model["textures"].items()}
    at = lambda x, y, z: ((x - z + 16) * px, (x + z) * px / 2 + (16 - y) * px * .98 - px * 2)
    top = max(e["to"][1] for e in model["elements"])

    def face(e, side, shade):
        (x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
        t = tex[e["faces"][side]["texture"][1:]]
        a, b = (range(x0, x1), range(z0, z1)) if side == "up" else (range(x0, x1), range(y0, y1)) if side == "south" else (range(z0, z1), range(y0, y1))
        for i in a:
            for j in b:
                if side == "up":
                    uv, q = (i, j), [(i, y1, j), (i + 1, y1, j), (i + 1, y1, j + 1), (i, y1, j + 1)]
                elif side == "south":
                    uv, q = (i, 15 - j), [(i, j, z1), (i + 1, j, z1), (i + 1, j + 1, z1), (i, j + 1, z1)]
                else:
                    uv, q = (15 - i, 15 - j), [(x1, j, i), (x1, j, i + 1), (x1, j + 1, i + 1), (x1, j + 1, i)]
                c = t.getpixel(uv)
                d.polygon([at(*p) for p in q], fill=tuple(int(v * shade) for v in c[:3]) + (c[3],))

    for e in sorted(model["elements"], key=lambda e: (e["from"][1], e["to"][0] + e["to"][2])):
        face(e, "up", 1), face(e, "south", .82), face(e, "east", .66)
    box = im.getbbox()                                    # in the middle of its square
    out = Image.new("RGBA", (size, size))
    out.paste(im.crop(box), ((size - box[2] + box[0]) // 2, (size - box[3] + box[1]) // 2))
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=os.path.join(HERE, "..", ".."))
    ap.add_argument("--docs")
    ap.add_argument("--check", action="store_true")
    a = ap.parse_args()
    docs = a.docs or os.path.join(a.root, "docs")
    res = os.path.join(a.root, "src", "main", "resources")
    assets = os.path.join(res, "assets", "skyborne")
    page = os.path.join(docs, "first-day", "index.html")
    items = os.path.join(docs, "site", "img", "items")
    old = open(page).read()
    made = []

    def fill(m):
        name = m.group(1)
        recipe = json.load(open(os.path.join(res, "data", "skyborne", "recipe", name + ".json")))
        made.append(recipe["result"]["id"].split(":")[1])
        return f"<!-- recipe {name} -->{grid(recipe, name)}<!-- /recipe -->"

    new = re.sub(r"<!-- recipe (\w+) -->.*?<!-- /recipe -->", fill, old, flags=re.S)
    if a.check:
        if new != old:
            sys.exit("docs/first-day/index.html no longer matches the recipes. Run gen_first_day.py.")
        print("The page and the recipes agree:", ", ".join(made))
        return
    os.makedirs(items, exist_ok=True)
    for name in made:
        flat = os.path.join(assets, "textures", "item", name + ".png")
        if os.path.exists(flat):
            im = Image.open(flat).convert("RGBA").resize((160, 160), Image.NEAREST)   # big enough that a printer keeps the corners
        else:
            im = block(json.load(open(os.path.join(assets, "models", "block", name + ".json"))), assets)
        im.save(os.path.join(items, name + ".png"), optimize=True)
    open(page, "w").write(new)
    print("Drawn:", ", ".join(made))


if __name__ == "__main__":
    main()
