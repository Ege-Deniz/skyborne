"""
The close moments, minus the code: a woolly ball, sky lanterns, what goes in the story, what you dream about under a wing, and
what they say at Haven on the night of the lanterns.

    python3 -I tools/gen_close_assets.py
"""
import json, math, os, random, struct, zlib

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS, DATA = os.path.join(RES, "assets", "skyborne"), os.path.join(RES, "data")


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


def tone(c, k, a=255):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + (a,)


r = random.Random(11)

# ------------------------------------------------------------------ the ball: strands wound one way, then the other
RED, CREAM = (196, 62, 52), (240, 222, 190)
yarn = [[None] * 16 for _ in range(16)]
for y in range(16):
    for x in range(16):
        turn = (x // 8 + y // 8) % 2                          # each patch is wound across the one before it
        along = (x + y) if turn else (x - y)
        strand = along % 3
        c = CREAM if along % 12 in (4, 5) else RED
        yarn[y][x] = tone(c, (1.12, 0.96, 0.74)[strand] * r.uniform(0.95, 1.05))
write_png("item/woolly_ball", yarn)


def box(a, b):
    faces = {}
    for f, (i, j) in {"north": (0, 1), "south": (0, 1), "east": (2, 1), "west": (2, 1), "up": (0, 2), "down": (0, 2)}.items():
        faces[f] = {"uv": [a[i], a[j], b[i], b[j]], "texture": "#wool"}
    return {"from": list(a), "to": list(b), "faces": faces}


write_json(os.path.join(ASSETS, "models", "item", "woolly_ball.json"), {
    "gui_light": "side",
    "textures": {"wool": "skyborne:item/woolly_ball", "particle": "skyborne:item/woolly_ball"},
    "elements": [box((4, 4, 4), (12, 12, 12)), box((3, 5, 5), (13, 11, 11)), box((5, 3, 5), (11, 13, 11)), box((5, 5, 3), (11, 11, 13))],
    "display": {"gui": {"rotation": [30, 225, 0], "scale": [1.05, 1.05, 1.05]}, "ground": {"translation": [0, 1, 0], "scale": [0.68, 0.68, 0.68]},
                "fixed": {"scale": [1, 1, 1]}, "thirdperson_righthand": {"translation": [0, 2.5, 1], "scale": [0.6, 0.6, 0.6]},
                "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 3, 0], "scale": [0.62, 0.62, 0.62]}},
})
write_json(os.path.join(ASSETS, "items", "woolly_ball.json"), {"model": {"type": "minecraft:model", "model": "skyborne:item/woolly_ball"}})
write_json(os.path.join(DATA, "skyborne", "recipe", "woolly_ball.json"), {
    "type": "minecraft:crafting_shaped", "category": "misc", "key": {"W": "#minecraft:wool", "S": "minecraft:string"},
    "pattern": [" W ", "WSW", " W "], "result": {"id": "skyborne:woolly_ball", "count": 1}})

# ------------------------------------------------------------------ the lantern, lit: sides on the left (top of the paper at the top), its lid on the right
W, H = 32, 32
paper = [[(0, 0, 0, 0)] * W for _ in range(H)]
for y in range(H):
    v = y / (H - 1)                                               # 0 at the top, 1 down by the flame
    for x in range(16):
        flame = math.exp(-(((x - 7.5) / 5.2) ** 2 + ((v - 0.80) / 0.30) ** 2))
        k = 0.50 + 0.26 * v + 0.42 * flame
        if x in (0, 15):                                          # split bamboo at the corners
            k *= 0.62
        elif y in (0, 7, 31) or (x + y * 3) % 13 == 0:              # hoops, and creases in the paper
            k *= 0.84
        warm = (255, 246 - 18 * (1 - flame), 226 - 64 * (1 - flame))
        paper[y][x] = tone(warm, min(1.06, k * r.uniform(0.97, 1.03)), 246)
    for x in range(16, 32):
        if y < 16:
            edge = x in (16, 31) or y in (0, 15)
            paper[y][x] = tone((255, 232, 190), (0.42 if edge else 0.60) * r.uniform(0.95, 1.05), 246)
write_png("entity/sky_lantern", paper)
N = 32
glow = [[(255, 226, 178, 0)] * N for _ in range(N)]                # see-through, not black: the game lays it over the sky, it does not add it
for y in range(N):
    for x in range(N):
        dx, dy = (x - 15.5) / 16, (y - 15.5) / 16
        d = 0.75 * math.hypot(dx, dy) + 0.25 * max(abs(dx), abs(dy))    # round, but not forgetting it's made of squares
        k = max(0.0, 1 - d) ** 2.4
        glow[y][x] = (255, 226, 178, int(255 * k * 0.9))
write_png("entity/sky_lantern_glow", glow)

ART = ["......kkkk......", "....kkaaaakk....", "...kabbbbbbak...", "..kabbbccbbbak..", "..kbbbbccbbbbk..", "..kbbbbbbbbbbk..", "..kbbcbbbbcbbk..", "..kbbbbbbbbbbk..",
       "...kbbbddbbbk...", "...kbbddddbbk...", "...kbdddeddbk...", "....kddeeddk....", "....kddeeddk....", "....kkdeedkk....", ".....kkffkk.....", "................"]
INK = {"k": (122, 62, 28), "a": (214, 132, 62), "b": (240, 164, 78), "c": (226, 140, 64), "d": (255, 208, 122), "e": (255, 246, 212), "f": (86, 52, 30)}
write_png("item/sky_lantern", [[(0, 0, 0, 0) if ch == "." else tone(INK[ch], r.uniform(0.97, 1.03)) for ch in row] for row in ART])
write_json(os.path.join(ASSETS, "models", "item", "sky_lantern.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "skyborne:item/sky_lantern"}})
write_json(os.path.join(ASSETS, "items", "sky_lantern.json"), {"model": {"type": "minecraft:model", "model": "skyborne:item/sky_lantern"}})
write_json(os.path.join(DATA, "skyborne", "recipe", "sky_lantern.json"), {
    "type": "minecraft:crafting_shaped", "category": "misc", "key": {"P": "minecraft:paper", "T": "minecraft:torch"},
    "pattern": ["PPP", "PTP"], "result": {"id": "skyborne:sky_lantern", "count": 2}})

# ------------------------------------------------------------------ words
lang = {
    "item.skyborne.woolly_ball": "Woolly Ball",
    "item.skyborne.sky_lantern": "Sky Lantern",
    "entity.skyborne.ball": "Woolly Ball",
    "entity.skyborne.sky_lantern": "Sky Lantern",
    "key.skyborne.circle": "Circle the camera around you",

    "shelter.skyborne.sleepy": "It's warm under here. Crouch down and keep still, and you could sleep.",
    "shelter.skyborne.not_yet": "%s is listening to something. Not yet.",
    "carry.skyborne.too_big": "%s is too big for your head now. It would like you to try anyway.",
    "carry.skyborne.grown": "%s has got too big for your head. You both noticed at the same moment.",
    "fetch.skyborne.lazy": "%s watched it go. Very nice throw.",
    "fetch.skyborne.greedy": "%s has a ball now. Offer it something better.",

    "lanterns.skyborne.gone": "%s. You can't tell it from the stars any more.",
    "lanterns.skyborne.nobody": "There's nobody here to light them. Go to Haven.",
    "lanterns.skyborne.maren.before": "One for every dragon that hasn't come home. Here, two of them are yours. You needn't say who they're for.",
    "lanterns.skyborne.pip.before": "Mine's got a dragon on it. You can't see it from here. You can't really see it from close up.",
    "lanterns.skyborne.tobb.before": "My grandfather made the first of these. Took his eyebrows clean off. We leave that out when we tell it.",
    "lanterns.skyborne.oren.before": "My brother used to see them from the ship. He told me that once, and then he went and mended a net.",
    "lanterns.skyborne.maren.after": "We used to light one for each that hadn't come home. They came home. Nobody could think of a reason to stop. Here.",
    "lanterns.skyborne.pip.after": "That one's mine! No, THAT one! They're all mine!",
    "lanterns.skyborne.tobb.after": "Hold it till it pulls. There. You always want to let go too early.",
    "lanterns.skyborne.oren.after": "My brother's come out to watch, this year. Don't look. He's by the boats.",
}
STORY = {
    "wing": "It was raining. It lifted one wing, and you got in under it.",
    "came_over": "You were standing out in the rain. It got up, walked all the way over, and put itself between you and the weather.",
    "night": "You slept out in the open, under its wing. In the morning it hadn't moved.",
    "on_head": "It rode about on your head and held on to your hair.",
    "too_big": "It got too big to sit on your head. It still looks at your head sometimes.",
    "fetch": "You threw a ball. Nothing that good had ever happened to it before.",
    "lanterns": "You flew in among the lanterns, the two of you, and they moved over to let you through.",
}
lang.update({f"story.skyborne.{k}": v for k, v in STORY.items()})
# shown on black, while you're asleep. %s is whoever's wing it is
DREAMS = {
    "met_snare": "You dream about a rope. You cut it, and cut it, and somebody on the other end is very glad to see you.",
    "storm": "You dream about thunder, a long way off. Something warm has got in between.",
    "isle": "You dream about an island with no sea. You're both sitting on the edge of it, and neither of you wants to go first.",
    "treasure": "You dream that %s has dug up something wonderful, and won't let you see it until you close your eyes.",
    "leap": "You dream that you're falling. You look to your left, and there's %s, falling too, having a lovely time.",
    "star": "You dream you've got a star in your pocket. It's warm, and you mustn't tell anybody.",
    "flutter": "You dream about %s when it was small, flapping as hard as it could, an inch off the ground.",
    "grown": "You dream that %s is small again and fits in your two hands. Then it yawns, and it's the size of the house.",
    "caught_unasked": "You dream that you've told %s to stay where it is. It's pretending not to have heard.",
    "fetch": "You dream that you throw the ball and it keeps going up. After a while %s comes back with the moon.",
    "lanterns": "You dream about lanterns. You fly between them for hours, and not one of them goes out.",
    "on_head": "You dream there's something asleep on your head, so you stand very still. You stand still for years.",
    "nightglide.0": "You dream that you can see in the dark. It's been full of friendly things all this time.",
    "nightglide.1": "You dream you're gliding over a town at night without a sound, and every window has somebody asleep in it.",
    "cinderhorn.0": "You dream about the inside of a mountain. It's bright in there, and everybody's asleep on something warm.",
    "cinderhorn.1": "You dream you're a fireplace. People keep coming over and holding out their hands.",
    "tidewyrm.0": "You dream about rain, seen from underneath. Every drop is a ring of light.",
    "tidewyrm.1": "You dream you're a long way down. Something enormous goes past and says good evening.",
    "rimeback.0": "You dream about snow that has been falling for a thousand years. You know all of it by name.",
    "rimeback.1": "You dream that your back is a hill, and there are children sledging down it.",
    "twinstorm.0": "You dream the same dream twice, from two sides. In one of them you're the one telling it.",
    "twinstorm.1": "You dream about an argument. You're losing it. You're also winning it.",
    "thornquill.0": "You dream you've been standing in a wood for so long that there's a nest in your hair.",
    "thornquill.1": "You dream about roots. Under all that grass, they're holding hands.",
    "duneskate.0": "You dream that the sand is water, and you swim home through it under the stars.",
    "duneskate.1": "You dream you've buried something very carefully. You can't remember what, and it doesn't matter.",
    "mirehood.0": "You dream about a pond with the moon in it. You drink the moon. It tastes of pond.",
    "mirehood.1": "You dream that you're a stone, and that a frog has chosen you.",
    "lumenmoth.0": "You dream about a flower as big as a house, with the lamp left on inside.",
    "lumenmoth.1": "You dream that you've got wings as thin as paper, and somebody is reading them.",
}
lang.update({f"dream.skyborne.{k}": v for k, v in DREAMS.items()})
path = os.path.join(ASSETS, "lang", "en_us.json")
merged = json.load(open(path))
merged.update(lang)
with open(path, "w") as f:
    json.dump(merged, f, indent=2, ensure_ascii=False)
    f.write("\n")
print("close assets written:", len(lang), "lines of text")
