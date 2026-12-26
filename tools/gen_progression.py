"""Writes Underwing's progression data: the advancement tree, wild dragon nests (worldgen and their hoard loot),
the Dragon Treat item, extra dragon foods, and the lang lines for all of it.

Run from the repo root:  python3 -I tools/gen_progression.py
"""
import json
import os
import random
import struct
import zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
ASSETS = os.path.join(ROOT, "assets", "skyborne")
DATA = os.path.join(ROOT, "data", "skyborne")
SPECIES = ["nightglide", "cinderhorn", "tidewyrm", "rimeback", "twinstorm", "thornquill", "duneskate", "mirehood", "lumenmoth"]


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def write_png(path, rows, w, h):
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    raw = b"".join(b"\x00" + bytes(v for px in row for v in px) for row in rows)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


lang = {}

# ------------------------------------------------------------------ the advancement tree
# id, parent, icon, title, description, frame, criteria (None = one "done")
TREE = [
    ("root", None, "skyborne:dragon_egg", "Underwing", "Find a wild dragon, earn its trust, and fly.", "task", "tick"),
    ("tame", "root", "minecraft:cod", "A Wary Friend", "Win over a wild dragon with food", "task", None),
    ("way_to_its_heart", "tame", "minecraft:salmon", "Way to Its Heart", "Find out what a dragon loves to eat", "task", None),
    ("first_flight", "tame", "skyborne:dragon_saddle", "Wings", "Take off on your own dragon", "task", None),
    ("above_clouds", "first_flight", "minecraft:feather", "Above the Clouds", "Climb up through the cloud deck", "task", None),
    ("needle", "first_flight", "minecraft:oak_sapling", "Thread the Needle", "Fly through a narrow gap at speed", "task", None),
    ("sound_barrier", "first_flight", "minecraft:firework_rocket", "Sound Barrier", "Fly fast enough to break it", "goal", None),
    ("breach", "first_flight", "minecraft:prismarine_shard", "Breach", "Dive under the sea on a Tidewyrm and burst back out", "task", None),
    ("lava_skim", "first_flight", "minecraft:magma_cream", "Firewalker", "Skim across lava on a Cinderhorn", "task", None),
    ("storm_rider", "first_flight", "minecraft:lightning_rod", "Storm Rider", "Fly a Twinstorm through a thunderstorm", "goal", None),
    ("slipstream", "first_flight", "minecraft:phantom_membrane", "Slipstream", "Fly alongside a wild flock", "task", None),
    ("follow_me_home", "slipstream", "minecraft:tropical_fish", "Follow Me Home", "Tame a dragon that left its flock to follow you", "goal", None),
    ("signature_move", "first_flight", "minecraft:blaze_powder", "Signature Move", "Use your dragon's skill", "task", None),
    ("every_trick", "signature_move", "minecraft:nether_star", "Every Trick They Know", "Use the skill of every species", "challenge", SPECIES),
    ("a_place_to_sleep", "tame", "skyborne:roost", "A Place to Sleep", "Give your dragon a roost", "task", None),
    ("sky_citadel", "a_place_to_sleep", "minecraft:gold_block", "Sky Citadel", "Build a roost worthy of a Sky Citadel", "goal", None),
    ("bonded", "tame", "minecraft:golden_apple", "Would Follow You Anywhere", "Earn a dragon's complete trust", "goal", None),
    ("buried_treasure", "tame", "minecraft:gold_nugget", "Buried Treasure", "Have your dragon dig something up for you", "task", None),
    ("leap_of_faith", "bonded", "minecraft:white_wool", "Leap of Faith", "Jump off in mid-air, and be caught", "challenge", None),
    ("caught_you", "bonded", "minecraft:feather", "It Was Watching", "Fall, and have your dragon catch you without being asked", "goal", None),
    ("sky_isle", "above_clouds", "skyborne:sky_turf", "Land Above the Clouds", "Set your dragon down on a sky isle", "goal", None),
    ("rising_air", "first_flight", "minecraft:feather", "They Know Where", "Find birds going round and round with their wings still, and go up with them", "task", None),
    ("eye", "needle", "minecraft:ender_eye", "Eye of the Needle", "Out at sea there are rocks with holes in them. Go through one", "goal", None),
    ("warm_valley", "first_flight", "minecraft:flowering_azalea", "The Middle of Somewhere", "Find out what a ring of cliffs is keeping to itself", "goal", None),
    ("elder", "above_clouds", "minecraft:heart_of_the_sea", "Older Than the Isles", "Keep the Elder company for a while", "challenge", None),
    ("catch_a_star", "first_flight", "skyborne:fallen_star", "Catch a Falling Star", "On a starfall night, fly into one before it burns out", "goal", None),
    ("starlit", "catch_a_star", "minecraft:end_rod", "Starlit", "Share a fallen star with your dragon", "goal", None),
    ("cut_loose", "root", "minecraft:shears", "Cut Loose", "Free a dragon from a trapper's ropes", "task", None),
    ("it_came_back", "cut_loose", "minecraft:lead", "It Came Back", "Befriend a dragon you once set free", "goal", None),
    ("open_hand", "tame", "minecraft:poppy", "Open Hand", "Crouch down with nothing in your hand, look away, and wait", "goal", None),
    ("the_hollow", "elder", "skyborne:hollow_crystal", "Where They Went", "Follow the Elder's song all the way through", "goal", None),
    ("unbound", "the_hollow", "skyborne:hollow_horn", "Unbound", "Undo what was done to it", "challenge", None),
    ("claws", "first_flight", "minecraft:lead", "Got You", "Pick something up in your dragon's claws", "task", None),
    ("air_mail", "claws", "minecraft:emerald", "Air Mail", "Take a villager somewhere they weren't expecting to go", "task", None),
    ("express_delivery", "claws", "minecraft:creeper_head", "Express Delivery", "Return something nasty to the ground, from a height", "goal", None),
    ("room_for_one_more", "first_flight", "skyborne:saddlebags", "Room for One More", "Take somebody from Haven up behind you", "task", None),
    ("everybody_up", "room_for_one_more", "minecraft:oak_boat", "What They Came Up For", "Show all five of them the one thing they've always wanted to see", "challenge", ["maren", "tobb", "isla", "oren", "pip"]),
    ("snatched", "claws", "minecraft:goat_horn", "All's Fair", "Take a goat out of somebody else's claws", "task", None),
    ("goat_run", "claws", "skyborne:goat_basket", "Gold Has It", "Win the goat run at Haven", "goal", None),
    ("old_marigold", "goat_run", "skyborne:flower_garland", "Nobody Ever Has", "Get Old Marigold into your basket", "challenge", None),
    ("many_claws", "a_place_to_sleep", "minecraft:furnace", "Many Claws", "Find one of your dragons helping out at home", "task", None),
    ("crossing", "above_clouds", "minecraft:clock", "The Great Crossing", "Go with them for a while, on the morning they all go over", "goal", None),
    ("little_one", "crossing", "minecraft:turtle_egg", "One Too Small", "Help somebody keep up", "goal", None),
    ("old_friend", "unbound", "minecraft:sunflower", "In Its Proper Place", "See who's at the front", "challenge", None),
    ("under_the_wing", "tame", "minecraft:leather", "Under the Wing", "Stand quietly beside a dragon that trusts you, in the rain or after dark", "task", None),
    ("wasnt_asked", "under_the_wing", "minecraft:wet_sponge", "It Wasn't Asked", "Stand out in the rain, and have it come over", "goal", None),
    ("night_under_the_wing", "under_the_wing", "minecraft:campfire", "The Best Bed There Is", "Crouch down under a wing after dark, and sleep till morning", "goal", None),
    ("fetch", "tame", "skyborne:woolly_ball", "Again", "Throw a ball, and get it back. Eventually", "task", None),
    ("out_of_thin_air", "fetch", "minecraft:elytra", "Out of Thin Air", "Throw the ball off something high, and have it caught before it lands", "goal", None),
    ("a_light_for_them", "root", "skyborne:sky_lantern", "A Light for Them", "Let a lantern go at Haven, on the night of the full moon", "task", None),
    ("between_the_lights", "a_light_for_them", "minecraft:lantern", "Between the Lights", "Fly through a sky full of lanterns", "goal", None),
    ("hatch", "root", "skyborne:dragon_egg", "It Chose You", "Hatch a dragon egg", "task", None),
    ("on_your_head", "hatch", "minecraft:egg", "Mind the Hair", "Carry a hatchling about on your head", "task", None),
    ("doing_its_best", "on_your_head", "minecraft:feather", "It's Doing Its Best", "Step off something high with a hatchling on your head", "goal", None),
    ("egg_thief", "root", "minecraft:bone", "Egg Thief", "Take an egg from under a wild dragon's nose", "task", None),
    ("field_notes", "root", "skyborne:dragon_codex", "Field Notes", "Sketch a dragon into your Codex", "task", None),
    ("naturalist", "field_notes", "skyborne:dragon_codex", "Naturalist", "Fill every page of the Dragon Codex", "challenge", None),
]
for aid, parent, icon, title, desc, frame, crit in TREE:
    if crit == "tick":
        criteria = {"done": {"trigger": "minecraft:tick"}}
        reqs = [["done"]]
    elif crit:
        criteria = {c: {"trigger": "minecraft:impossible"} for c in crit}
        reqs = [[c] for c in crit]
    else:
        criteria = {"done": {"trigger": "minecraft:impossible"}}
        reqs = [["done"]]
    display = {
        "icon": {"id": icon},
        "title": {"translate": f"advancements.skyborne.{aid}.title"},
        "description": {"translate": f"advancements.skyborne.{aid}.description"},
        "frame": frame,
    }
    if parent is None:
        display.update({"background": "minecraft:gui/advancements/backgrounds/stone", "show_toast": False, "announce_to_chat": False})
    if aid in ("unbound", "old_friend", "old_marigold"):
        display["hidden"] = True  # find out for yourself
    adv = {"criteria": criteria, "display": display, "requirements": reqs}
    if parent:
        adv = {"parent": f"skyborne:{parent}", **adv}
    old = os.path.join(DATA, "advancement", aid + ".json")
    if os.path.exists(old):
        with open(old, encoding="utf-8") as f:
            was = json.load(f)
        if "rewards" in was:
            adv["rewards"] = was["rewards"]  # the recipes it unlocks are written by hand
    write_json(old, adv)
    lang[f"advancements.skyborne.{aid}.title"] = title
    lang[f"advancements.skyborne.{aid}.description"] = desc

# ------------------------------------------------------------------ wild nests
write_json(os.path.join(DATA, "worldgen", "feature", "dragon_nest.json"), {"type": "skyborne:dragon_nest"})
write_json(os.path.join(DATA, "worldgen", "placed_feature", "dragon_nest.json"), {
    "feature": "skyborne:dragon_nest",
    "placement": [
        {"type": "minecraft:rarity_filter", "chance": 140},
        {"type": "minecraft:in_square"},
        {"type": "minecraft:heightmap", "heightmap": "WORLD_SURFACE_WG"},
        {"type": "minecraft:biome"},
    ],
})
write_json(os.path.join(DATA, "neoforge", "biome_modifier", "dragon_nests.json"), {
    "type": "neoforge:add_features",
    "biomes": "#minecraft:is_overworld",
    "features": "skyborne:dragon_nest",
    "step": "surface_structures",
})


def item(name, lo=1, hi=1, weight=10):
    e = {"type": "minecraft:item", "name": name, "weight": weight}
    if hi > 1:
        e["modifier"] = {"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}}
    return e


write_json(os.path.join(DATA, "loot_table", "chests", "dragon_nest.json"), {
    "type": "minecraft:chest",
    "pools": [
        {"rolls": {"type": "minecraft:uniform", "min": 3, "max": 6}, "entries": [
            item("minecraft:gold_nugget", 4, 12, 20), item("minecraft:gold_ingot", 1, 3, 10), item("minecraft:bone", 2, 6, 15),
            item("minecraft:emerald", 1, 3, 8), item("minecraft:amethyst_shard", 2, 5, 8), item("minecraft:salmon", 2, 5, 10),
            item("skyborne:dragon_treat", 1, 3, 8), item("minecraft:diamond", 1, 1, 3), item("minecraft:name_tag", 1, 1, 4),
        ]},
        {"rolls": 1, "entries": [
            item("skyborne:dragon_saddle", 1, 1, 3), item("skyborne:dragon_codex", 1, 1, 3), item("minecraft:golden_apple", 1, 1, 2),
            {"type": "minecraft:empty", "weight": 8},
        ]},
    ],
})

# ------------------------------------------------------------------ dragon treat (a fish rolled in berries)
rnd = random.Random(12)
treat = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
FISH, FISH_DARK, BERRY, BERRY_HI, GLOW = (226, 140, 96), (176, 96, 64), (178, 34, 52), (230, 80, 90), (255, 210, 110)
for y in range(4, 13):
    for x in range(2, 14):
        dx, dy = (x - 7.5) / 6.0, (y - 8.5) / 4.5
        if dx * dx + dy * dy <= 1.0:
            c = FISH if dy < 0.3 else FISH_DARK
            treat[y][x] = (*[max(0, min(255, int(v * rnd.uniform(0.92, 1.06)))) for v in c], 255)
for x, y in [(4, 6), (7, 5), (10, 6), (5, 9), (9, 8), (12, 9), (7, 11), (3, 8)]:
    treat[y][x] = (*BERRY, 255)
    if y > 0:
        treat[y - 1][x] = (*BERRY_HI, 255)
for x, y in [(8, 7), (6, 8), (11, 10)]:
    treat[y][x] = (*GLOW, 255)
write_png(os.path.join(ASSETS, "textures", "item", "dragon_treat.png"), treat, 16, 16)
write_json(os.path.join(ASSETS, "models", "item", "dragon_treat.json"),
           {"parent": "minecraft:item/generated", "textures": {"layer0": "skyborne:item/dragon_treat"}})
write_json(os.path.join(ASSETS, "items", "dragon_treat.json"),
           {"model": {"type": "minecraft:model", "model": "skyborne:item/dragon_treat"}})
write_json(os.path.join(DATA, "recipe", "dragon_treat.json"), {
    "type": "minecraft:crafting_shapeless",
    "category": "misc",
    "ingredients": ["minecraft:cod", "minecraft:salmon", "minecraft:sweet_berries", "minecraft:sugar"],
    "result": {"id": "skyborne:dragon_treat", "count": 4},
})

# ------------------------------------------------------------------ what dragons will eat
write_json(os.path.join(DATA, "tags", "item", "dragon_food.json"), {"values": [
    "minecraft:cod", "minecraft:salmon", "minecraft:tropical_fish", "minecraft:pufferfish", "minecraft:cooked_cod",
    "minecraft:cooked_salmon", "minecraft:beef", "minecraft:cooked_beef", "minecraft:porkchop", "minecraft:mutton",
    "minecraft:chicken", "minecraft:dried_kelp", "minecraft:glow_berries", "minecraft:sweet_berries", "skyborne:dragon_treat",
]})

# ------------------------------------------------------------------ lang
lang.update({
    "item.skyborne.dragon_treat": "Dragon Treat",
    "bond.skyborne.loves": "%s loves %s!",
    "bond.skyborne.loves_short": "loves %s",
    "nest.skyborne.angry": "The dragons saw you take that.",
    "habit.skyborne.dug_up": "%s digs up %s.",
})
lang_path = os.path.join(ASSETS, "lang", "en_us.json")
merged = json.load(open(lang_path))
merged.update(lang)
write_json(lang_path, merged)
print("progression written:", len(TREE), "advancements")
