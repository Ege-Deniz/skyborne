"""
Everything above the clouds, and the words that go with it: skystone and turf, the star lantern, the fallen star, sky isle
worldgen, what riders left in the ruins (loot and their journals), coat names, and the sentences in each dragon's story.

    python3 -I tools/gen_sky_assets.py
"""
import json, math, os, random, struct, zlib

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "skyborne")
DATA = os.path.join(RES, "data", "skyborne")
MC = os.path.join(RES, "data", "minecraft")
lang = {}


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


def write_png(path, px):
    h, w = len(px), len(px[0])
    raw = b"".join(b"\x00" + bytes(v for p in row for v in p) for row in px)

    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def tone(c, k, a=255):
    return (*[max(0, min(255, int(v * k))) for v in c[:3]], a)


def mix(a, b, t):
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def tex(kind, name, fn, seed):
    rng = random.Random(seed)
    write_png(os.path.join(ASSETS, "textures", kind, name + ".png"), [[fn(x, y, rng) for x in range(16)] for y in range(16)])


# a small tiling noise, so faces join up
def tiling(seed, cells=4):
    r = random.Random(seed)
    g = [[r.random() for _ in range(cells)] for _ in range(cells)]

    def at(x, y):
        u, v = x / 16 * cells, y / 16 * cells
        i, j, fu, fv = int(u) % cells, int(v) % cells, u % 1, v % 1
        fu, fv = fu * fu * (3 - 2 * fu), fv * fv * (3 - 2 * fv)
        a = g[j][i] + (g[j][(i + 1) % cells] - g[j][i]) * fu
        b = g[(j + 1) % cells][i] + (g[(j + 1) % cells][(i + 1) % cells] - g[(j + 1) % cells][i]) * fu
        return a + (b - a) * fv
    return at


# ------------------------------------------------------------------ blocks
PALE, DEEP, VEIN = (182, 196, 214), (138, 152, 178), (226, 238, 250)
n1, n2 = tiling(3), tiling(8, 8)


def skystone(x, y, r):
    n = n1(x, y) * 0.65 + n2(x, y) * 0.35
    c = mix(DEEP, PALE, max(0, min(1, (n - 0.25) * 1.7)))
    if abs(n - 0.52) < 0.022:  # thin bright veins, as if light were caught in it
        c = VEIN
    return tone(c, r.uniform(0.96, 1.04))


def bricks(x, y, r):
    row = y // 8
    bx = (x + (4 if row else 0)) % 16
    if y % 8 == 7 or bx % 8 == 7:
        return tone((116, 130, 156), r.uniform(0.95, 1.05))
    k = 1.1 if y % 8 == 0 or bx % 8 == 0 else 0.93 if y % 8 == 6 or bx % 8 == 6 else 1.0
    c = mix(DEEP, PALE, 0.55 + 0.35 * math.sin(row * 5 + (x + (4 if row else 0)) // 8 * 3))
    return tone(c, k * r.uniform(0.96, 1.04))


def soil(x, y, r):
    c = mix((112, 84, 66), (142, 110, 88), n2(x, y))
    if r.random() < 0.06:
        c = PALE
    return tone(c, r.uniform(0.93, 1.07))


def turf_top(x, y, r):
    c = mix((78, 140, 96), (122, 184, 118), n2(x, y) * 0.6 + r.random() * 0.4)
    return tone(c, r.uniform(0.94, 1.06))


FRINGE = [3, 4, 3, 5, 4, 3, 3, 4, 6, 4, 3, 4, 5, 3, 4, 3]


def turf_side(x, y, r):
    if y < FRINGE[x]:
        return tone(mix((78, 140, 96), (122, 184, 118), 0.7 - y * 0.12), r.uniform(0.94, 1.06))
    return soil(x, y, r)


tex("block", "skystone", skystone, 1)
tex("block", "skystone_bricks", bricks, 2)
tex("block", "sky_soil", soil, 3)
tex("block", "sky_turf_top", turf_top, 4)
tex("block", "sky_turf_side", turf_side, 5)
COPPER, COPPER_D = (206, 124, 88), (140, 76, 54)


def lantern_frame(x, y, r):
    return tone(COPPER if (x + y) % 5 else COPPER_D, r.uniform(0.92, 1.08))


def lantern_core(x, y, r):
    d = math.hypot(x - 7.5, y - 7.5)
    ray = abs(x - 7.5) < 1 or abs(y - 7.5) < 1 or abs(abs(x - 7.5) - abs(y - 7.5)) < 0.6
    return tone(mix((255, 255, 246), (166, 200, 255), min(1, d / (9 if ray else 6))), 1)


tex("block", "star_lantern_frame", lantern_frame, 6)
tex("block", "star_lantern_core", lantern_core, 7)


def star(x, y, r):
    dx, dy = x - 7.5, y - 7.5
    ax, ay = abs(dx), abs(dy)
    d = math.hypot(dx, dy)
    spike = (ax < 1 and ay < 7.8 - ax * 5) or (ay < 1 and ax < 7.8 - ay * 5) or (abs(ax - ay) < 0.6 and d < 5.6) or d < 3.2
    if not spike:
        return (0, 0, 0, 0)
    c = mix((255, 255, 244), (128, 170, 255), max(0, min(1, (d - 1.2) / 6)))
    return tone(c, 1)


tex("item", "fallen_star", star, 8)


def block(name, model, item=True):
    write_json(os.path.join(ASSETS, "models", "block", name + ".json"), model)
    write_json(os.path.join(ASSETS, "blockstates", name + ".json"), {"variants": {"": {"model": f"skyborne:block/{name}"}}})
    write_json(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": f"skyborne:block/{name}"}})
    write_json(os.path.join(DATA, "loot_table", "blocks", name + ".json"), {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "name": f"skyborne:{name}"}]}],
        "random_sequence": f"skyborne:blocks/{name}"})


for b in ("skystone", "skystone_bricks", "sky_soil"):
    block(b, {"parent": "minecraft:block/cube_all", "textures": {"all": f"skyborne:block/{b}"}})
block("sky_turf", {"parent": "minecraft:block/cube_bottom_top", "textures": {
    "top": "skyborne:block/sky_turf_top", "side": "skyborne:block/sky_turf_side", "bottom": "skyborne:block/sky_soil"}})


def box(a, b, t, shade=True, light=0):
    e = {"from": a, "to": b, "faces": {f: {"texture": t, "uv": [0, 0, 16, 16] if t == "#core" else [a[0], 0, max(b[0], a[0] + 1), 16]} for f in ("north", "south", "east", "west", "up", "down")}}
    if not shade:
        e["shade"] = False
    if light:
        e["light_emission"] = light
    return e


block("star_lantern", {
    "parent": "minecraft:block/block",
    "textures": {"frame": "skyborne:block/star_lantern_frame", "core": "skyborne:block/star_lantern_core", "particle": "skyborne:block/star_lantern_frame"},
    "elements": [
        box([3, 0, 3], [13, 1, 13], "#frame"), box([3, 11, 3], [13, 12, 13], "#frame"), box([6, 12, 6], [10, 14, 10], "#frame"),
        box([3, 1, 3], [4, 11, 4], "#frame"), box([12, 1, 3], [13, 11, 4], "#frame"), box([3, 1, 12], [4, 11, 13], "#frame"), box([12, 1, 12], [13, 11, 13], "#frame"),
        box([5.5, 3.5, 5.5], [10.5, 8.5, 10.5], "#core", False, 15),
        box([7.5, 2, 7.5], [8.5, 10, 8.5], "#core", False, 15), box([4, 5.5, 7.5], [12, 6.5, 8.5], "#core", False, 15), box([7.5, 5.5, 4], [8.5, 6.5, 12], "#core", False, 15),
    ]})
write_json(os.path.join(ASSETS, "models", "item", "fallen_star.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "skyborne:item/fallen_star"}})
write_json(os.path.join(ASSETS, "items", "fallen_star.json"), {"model": {"type": "minecraft:model", "model": "skyborne:item/fallen_star"}})

write_json(os.path.join(DATA, "recipe", "skystone_bricks.json"), {
    "type": "minecraft:crafting_shaped", "category": "building", "pattern": ["SS", "SS"], "key": {"S": "skyborne:skystone"},
    "result": {"id": "skyborne:skystone_bricks", "count": 4}})
write_json(os.path.join(DATA, "recipe", "star_lantern.json"), {
    "type": "minecraft:crafting_shaped", "category": "misc", "pattern": [" C ", "GSG", " C "],
    "key": {"C": "minecraft:copper_ingot", "G": "minecraft:glass_pane", "S": "skyborne:fallen_star"},
    "result": {"id": "skyborne:star_lantern", "count": 1}})


def tag(path, values):
    """Adds to a tag file without dropping what other generators put there."""
    old = json.load(open(path))["values"] if os.path.exists(path) else []
    write_json(path, {"values": old + [v for v in values if v not in old]})


tag(os.path.join(MC, "tags", "block", "mineable", "pickaxe.json"), ["skyborne:skystone", "skyborne:skystone_bricks", "skyborne:star_lantern"])
tag(os.path.join(MC, "tags", "block", "mineable", "shovel.json"), ["skyborne:sky_soil", "skyborne:sky_turf"])
tag(os.path.join(MC, "tags", "block", "supports_vegetation.json"), ["skyborne:sky_soil", "skyborne:sky_turf"])

# ------------------------------------------------------------------ worldgen
write_json(os.path.join(DATA, "worldgen", "feature", "sky_isle.json"), {"type": "skyborne:sky_isle"})
write_json(os.path.join(DATA, "worldgen", "placed_feature", "sky_isle.json"), {"feature": "skyborne:sky_isle", "placement": []})
write_json(os.path.join(DATA, "neoforge", "biome_modifier", "sky_isles.json"), {
    "type": "neoforge:add_features", "biomes": "#minecraft:is_overworld", "features": "skyborne:sky_isle", "step": "top_layer_modification"})

# ------------------------------------------------------------------ the riders' journals
JOURNALS = [
    ("On the Stone", [
        "The sun goes straight through it. We lived up here eleven years and the barley under our island never once stood in shade.",
        "My father built his roof from it. You could read indoors until the stars came out.",
        "If you are ever lost, look for water falling out of an empty sky, and fly up it. Somebody will have left a lamp on."]),
    ("On Falling", [
        "Nobody jumps the first time. You only let go.",
        "She folded her wings and dropped beside me the whole way down, and she was watching my face. When I had had enough, she was simply there.",
        "Do it high. Do it with one who is loyal to you, and never with one who is only used to you. They know the difference, and so will the ground."]),
    ("On the Stars", [
        "Some clear nights they come down. Not many. You will know, because every dragon on the island stops eating and looks up.",
        "Fly to where it is going to be, not to where it is. The ones that reach the ground are mostly ash.",
        "I gave mine to the old grey one instead of selling it. That winter we could find him in any storm."]),
    ("On the Old One", [
        "It came out of the haze as slowly as weather. There were trees on its back. We put our bows down without anyone saying to.",
        "Keep to its side. Don't cross in front and don't hurry it. Go at its pace for a while and it will turn one eye on you.",
        "My grandmother saw it twice. She said the second time it knew her."]),
    ("On Coats", [
        "Two plain greys on the nest, and out of the egg came one as white as milk. My sister was sure there had been some mistake.",
        "Every dragon has two coats and wears one. The other it carries, and may give away. The plainest always covers the rarest.",
        "So look at the page of a dull one twice before you laugh at it. The finest coat I ever saw came out of a pair the colour of mud."]),
    ("On Leaving", [
        "We went down one family at a time. Nobody was driven out. It is only that the young ones wanted to know what rain sounds like from underneath.",
        "I left the roost made up, and something in the chest. You will be somebody's grandchild, I expect.",
        "Whoever you are: the wind is best off the end of the jetty, just after dawn. Run."]),
]
books = []
for n, (title, pages) in enumerate(JOURNALS):
    key = f"journal.skyborne.{n + 1}"
    for i, page in enumerate(pages):
        lang[f"{key}.{i + 1}"] = page
    books.append({"type": "minecraft:item", "name": "minecraft:written_book", "weight": 1, "modifier": {
        "type": "minecraft:set_components", "components": {"minecraft:written_book_content": {
            "title": title, "author": "a rider", "pages": [{"translate": f"{key}.{i + 1}"} for i in range(len(pages))]}}}})


def item(name, lo=1, hi=1, weight=10):
    e = {"type": "minecraft:item", "name": name, "weight": weight}
    if hi > 1:
        e["modifier"] = {"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}}
    return e


write_json(os.path.join(DATA, "loot_table", "chests", "sky_ruin.json"), {
    "type": "minecraft:chest",
    "pools": [
        {"rolls": 1, "entries": books},
        {"rolls": {"type": "minecraft:uniform", "min": 4, "max": 7}, "entries": [
            item("skyborne:dragon_treat", 2, 6, 14), item("minecraft:feather", 2, 7, 12), item("minecraft:leather", 1, 4, 10), item("minecraft:lantern", 1, 2, 8),
            item("minecraft:gold_ingot", 1, 4, 10), item("minecraft:amethyst_shard", 2, 6, 8), item("minecraft:map", 1, 1, 6), item("minecraft:bread", 1, 3, 8),
            item("minecraft:spyglass", 1, 1, 4), item("minecraft:name_tag", 1, 1, 6), item("skyborne:gale_ring", 1, 2, 6), item("minecraft:diamond", 1, 2, 3)]},
        {"rolls": 1, "entries": [item("skyborne:dragon_saddle", 1, 1, 4), item("skyborne:dragon_whistle", 1, 1, 3), item("skyborne:fallen_star", 1, 1, 2),
                                 item("minecraft:golden_apple", 1, 1, 3), {"type": "minecraft:empty", "weight": 4}]},
    ]})

# ------------------------------------------------------------------ words
COATS = {
    "nightglide": ["Midnight", "Ashwing", "Duskrose", "Mosslight", "Moonpale"],
    "cinderhorn": ["Basalt", "Ochre", "Rust", "Slate", "Soulfire"],
    "tidewyrm": ["Lagoon", "Coral", "Kelp", "Abyss", "Pearl"],
    "rimeback": ["Snowfall", "Stormcloud", "Fawn", "Glacier", "Aurora"],
    "twinstorm": ["Thunderhead", "Verdigris", "Dustdevil", "Nightstorm", "Sunstorm"],
    "thornquill": ["Meadow", "Autumn", "Berry", "Cactus", "Blossom"],
    "duneskate": ["Dune", "Redrock", "Saltpan", "Oasis", "Mirage"],
    "mirehood": ["Bog", "Peat", "Lily", "Blackwater", "Wisp"],
    "lumenmoth": ["Luna", "Rosy", "Bark", "Bluebell", "Midnight Sun"],
}
for sp, coats in COATS.items():
    for c in coats:
        lang[f"coat.skyborne.{sp}.{c.lower().replace(' ', '_')}"] = c
STORY = {
    "met": "%s. It took food from your hand, and this time it stayed.",
    "met_flying": "%s. It left its own flock to follow you down.",
    "hatched": "It hatched in front of you. You were the first thing it ever saw.",
    "haven": "It was waiting for you at Haven.",
    "named": "You gave it a name: %s.",
    "saddle": "It let you put a saddle on it. It sniffed the straps for a long time first.",
    "first_flight": "%s. The first time it carried you. The ground just fell away.",
    "above_clouds": "You went up through the clouds together and came out in the sun.",
    "storm": "You flew through a thunderstorm. Neither of you would admit to being scared.",
    "breach": "Down into the dark water and up again, all in one breath.",
    "lava_skim": "It showed you that you can skim a lake of fire, if you're quick.",
    "favorite": "You found out what it loves: %s.",
    "skill": "It showed you %s for the first time.",
    "devoted": "Somewhere along the way it stopped being a dragon you ride. It would follow you anywhere.",
    "treasure": "It dug up something (%s) and dropped it at your feet, very pleased with itself.",
    "home": "%s. You built it a place to sleep.",
    "fought": "It stood between you and danger (%s).",
    "struck": "You struck it. It has not forgotten.",
    "nearly_lost": "You nearly lost it. It got up again.",
    "caught": "%s. You fell, and it was already there.",
    "caught_unasked": "You told it to stay. You fell. It didn't stay.",
    "leap": "You jumped off, just to see. It dropped beside you all the way down and caught you.",
    "flutter": "It flapped as hard as it could and left the ground, for about a second.",
    "grown": "It isn't small any more.",
    "egg": "There is an egg. The other parent is %s.",
    "star": "You caught a falling star, the two of you.",
    "starlit": "It swallowed a fallen star. It has shone ever since.",
    "elder": "You flew beside the Elder, and it looked at you both.",
    "isle": "You landed on an island in the sky and sat there for a while.",
    "somewhere": "Somewhere",
}
lang.update({f"story.skyborne.{k}": v for k, v in STORY.items()})
lang.update({
    "story.skyborne.page.title": "What you've been through",
    "story.skyborne.page.empty": "Nothing yet. Go somewhere.",
    "story.skyborne.page.day": "Day %s",
    "story.skyborne.page.coat": "%s %s",
    "story.skyborne.page.loves": "Loves %s.",
    "story.skyborne.page.parents": "Young of %s and %s.",
    "story.skyborne.page.hidden": "Under its scales, a trace of %s.",
    "story.skyborne.page.temper.brave": "It has never backed away from anything.",
    "story.skyborne.page.temper.shy": "It startles easily, and forgets nothing.",
    "story.skyborne.page.temper.playful": "Everything is a game, including you.",
    "story.skyborne.page.temper.lazy": "It would rather be asleep, thank you.",
    "story.skyborne.page.temper.greedy": "It has already checked your pockets.",
    "story.skyborne.page.feeling.0": "It is still wary of you.",
    "story.skyborne.page.feeling.1": "It is warming up to you.",
    "story.skyborne.page.feeling.2": "It trusts you.",
    "story.skyborne.page.feeling.3": "It is loyal to you, and would catch you if you fell.",
    "story.skyborne.page.feeling.4": "It would follow you anywhere.",
    "story.skyborne.page.age.0": "Just hatched. Mostly head.",
    "story.skyborne.page.age.1": "Small, and into everything.",
    "story.skyborne.page.age.2": "Learning what wings are for.",
    "story.skyborne.page.age.3": "Nearly grown.",
    "bond.skyborne.need_leap": "%s isn't sure enough of you for that yet.",
    "bond.skyborne.leap_low": "Not from down here. Go higher.",
    "growth.skyborne.grown": "%s has grown up.",
    "starfall.skyborne.tonight": "The stars are coming down tonight.",
    "elder.skyborne.noticed": "It turned one great eye to look at you, and sang.",
    "key.skyborne.leap": "Jump Off (your dragon catches you)",
    "item.skyborne.dragon_egg.parents": "Laid by %s and %s",
    "item.skyborne.fallen_star": "Fallen Star",
    "block.skyborne.skystone": "Skystone",
    "block.skyborne.skystone_bricks": "Skystone Bricks",
    "block.skyborne.sky_soil": "Sky Soil",
    "block.skyborne.sky_turf": "Sky Turf",
    "block.skyborne.star_lantern": "Star Lantern",
    "entity.skyborne.falling_star": "Falling Star",
    "entity.skyborne.elder": "The Elder",
    "skyborne.configuration.highAirMusic": "Music Above the Clouds",
})
path = os.path.join(ASSETS, "lang", "en_us.json")
merged = json.load(open(path))
merged.update(lang)
write_json(path, merged)
print("sky assets written:", len(lang), "lines of text,", len(JOURNALS), "journals")
