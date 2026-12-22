"""
The Hollow, the trappers and the people of Haven, minus the models: the dimension and its air, the crystal it grows, the nets,
saddlebags and horn, where snares and camps and ships turn up, what's in the chests, and everything anybody says.

    python3 -I tools/gen_hollow_assets.py
"""
import json, math, os, random, struct, zlib

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS, DATA, MC = (os.path.join(RES, *p) for p in (("assets", "skyborne"), ("data", "skyborne"), ("data", "minecraft")))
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


def tone(c, k=1.0, a=255):
    return (*[max(0, min(255, int(v * k))) for v in c[:3]], a)


def item_art(name, rows, colours, seed=1, noise=0.06):
    """A picture spelled out in letters. A dot is empty; everything gets a little grain so it doesn't look flat."""
    r = random.Random(seed)
    assert len(rows) == 16 and all(len(row) == 16 for row in rows), name
    write_png(os.path.join(ASSETS, "textures", "item", name + ".png"),
              [[(0, 0, 0, 0) if ch == "." else tone(colours[ch], 1 + r.uniform(-noise, noise)) for ch in row] for row in rows])
    write_json(os.path.join(ASSETS, "models", "item", name + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": f"skyborne:item/{name}"}})
    write_json(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": f"skyborne:item/{name}"}})


# ==================================================================== things you can hold
item_art("saddlebags", [
    "................",
    ".....ssssss.....",
    "...sshhhhhhss...",
    "..shsssssssshs..",
    "..ss........ss..",
    ".oooooo..oooooo.",
    ".oLLLLo..oLLLLo.",
    ".oLllLo..oLllLo.",
    ".olbblo..olbblo.",
    ".oldblo..oldblo.",
    ".odggdo..odggdo.",
    ".ollllo..ollllo.",
    ".olkklo..olkklo.",
    ".oddddo..oddddo.",
    "..oooo....oooo..",
    "................"],
    {"o": (62, 36, 24), "L": (188, 124, 76), "l": (150, 94, 56), "d": (112, 68, 42), "b": (92, 56, 36), "g": (226, 182, 84), "k": (128, 78, 48),
     "s": (78, 48, 32), "h": (134, 86, 52)}, 3)


def drawn(name, fn, seed):
    r = random.Random(seed)
    px = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    fn(px, r)
    write_png(os.path.join(ASSETS, "textures", "item", name + ".png"), px)
    write_json(os.path.join(ASSETS, "models", "item", name + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": f"skyborne:item/{name}"}})
    write_json(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": f"skyborne:item/{name}"}})


def net(px, r):
    """Spread out, as it is in the air: mesh in the middle and an iron weight at every corner."""
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if d > 7.1:
                continue
            over, under = (x + y) % 4 == 3, (x - y) % 4 == 0
            if d > 6.0:
                px[y][x] = tone((150, 114, 68), r.uniform(0.92, 1.05))
            elif over or under:
                px[y][x] = tone((214, 184, 126) if over else (176, 142, 90), r.uniform(0.94, 1.05))
    for i in range(8):
        a = i * math.pi / 4 + math.pi / 8
        x, y = round(7.5 + math.cos(a) * 6.9), round(7.5 + math.sin(a) * 6.9)
        px[y][x] = tone((156, 160, 172))
        for dx, dy in ((1, 0), (0, 1)):
            if 0 <= x + dx < 16 and 0 <= y + dy < 16:
                px[y + dy][x + dx] = tone((74, 76, 86))


def horn(px, r):
    """Pale, curved like a new moon, banded with gold at the wide end and lit from somewhere inside."""
    for y in range(16):
        for x in range(16):
            best = None
            for i in range(81):
                t = i / 80
                a = math.radians(200 - 150 * t)  # round from the mouth at the lower left to the tip
                cx, cy = 9.2 + math.cos(a) * 6.4, 11.2 - math.sin(a) * 8.2
                w = 2.7 * (1 - t) ** 0.8 + 0.55
                d = math.hypot(x - cx, y - cy)
                if d <= w and (best is None or d / w < best[0]):
                    best = (d / w, t, (x - cx) + (y - cy))
            if best is None:
                continue
            d, t, side = best
            c = (240, 230, 206) if side < 0.4 else (204, 186, 154)
            if d > 0.72 and side > 0:
                c = (140, 116, 90)
            if t < 0.17:
                c = (232, 184, 92) if side < 0.4 else (160, 112, 54)
            elif 0.3 < t < 0.37 or 0.52 < t < 0.58:
                c = (120, 240, 232) if side < 0.4 else (50, 156, 168)
            px[y][x] = tone(c, r.uniform(0.96, 1.04))


drawn("net", net, 4)
drawn("hollow_horn", horn, 5)


# ==================================================================== the crystal
def crystal(lit):
    """Leaning facets, with a brighter edge where one stops and the next starts. Drawn on a wrap-around grid so blocks join."""
    r = random.Random(41)
    pts = [(r.uniform(0, 16), r.uniform(0, 16), r.random()) for _ in range(6)]
    deep, mid, high = ((104, 206, 218), (168, 240, 240), (240, 255, 252)) if lit else ((26, 74, 92), (40, 104, 120), (88, 168, 178))
    px = []
    for y in range(16):
        row = []
        for x in range(16):
            near = sorted((math.hypot(((x - px_ + 8) % 16) - 8, (((y - py) + 8) % 16 - 8) * 0.55), k) for px_, py, k in pts)
            (a, k), (b, _) = near[0], near[1]
            c = tuple(deep[i] + (mid[i] - deep[i]) * k for i in range(3))
            edge = max(0.0, 1 - (b - a) / 0.7) * (0.35 + 0.65 * k)
            c = tuple(c[i] + (high[i] - c[i]) * edge * (0.85 if lit else 0.6) for i in range(3))
            row.append(tone(c, 1 + r.uniform(-0.025, 0.025)))
        px.append(row)
    return px


for name, lit in (("hollow_crystal", True), ("hollow_crystal_dim", False)):
    write_png(os.path.join(ASSETS, "textures", "block", name + ".png"), crystal(lit))
    write_json(os.path.join(ASSETS, "models", "block", name + ".json"), {"parent": "minecraft:block/cube_all", "textures": {"all": f"skyborne:block/{name}"}})
write_json(os.path.join(ASSETS, "blockstates", "hollow_crystal.json"), {"variants": {
    "lit=true": {"model": "skyborne:block/hollow_crystal"}, "lit=false": {"model": "skyborne:block/hollow_crystal_dim"}}})
write_json(os.path.join(ASSETS, "items", "hollow_crystal.json"), {"model": {"type": "minecraft:model", "model": "skyborne:block/hollow_crystal"}})
write_json(os.path.join(DATA, "loot_table", "blocks", "hollow_crystal.json"), {
    "type": "minecraft:block", "random_sequence": "skyborne:blocks/hollow_crystal",
    "pools": [{"rolls": 1, "condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "name": "skyborne:hollow_crystal"}]}]})
tag_path = os.path.join(MC, "tags", "block", "mineable", "pickaxe.json")
tag = json.load(open(tag_path))
if "skyborne:hollow_crystal" not in tag["values"]:
    tag["values"].append("skyborne:hollow_crystal")
write_json(tag_path, tag)

# ==================================================================== recipes
write_json(os.path.join(DATA, "recipe", "saddlebags.json"), {
    "type": "minecraft:crafting_shaped", "category": "equipment", "key": {"L": "minecraft:leather", "S": "minecraft:string", "C": "minecraft:chest"},
    "pattern": ["LSL", "C C", "LLL"], "result": {"count": 1, "id": "skyborne:saddlebags"}})
write_json(os.path.join(DATA, "recipe", "net.json"), {
    "type": "minecraft:crafting_shaped", "category": "equipment", "key": {"S": "minecraft:string", "N": "minecraft:iron_nugget"},
    "pattern": ["NSN", "SSS", "NSN"], "result": {"count": 2, "id": "skyborne:net"}})

# ==================================================================== the Hollow
AWAKE = {"can_set_spawn": "never", "can_sleep": "never", "error_message": {"translate": "journey.skyborne.too_awake"}}
write_json(os.path.join(DATA, "dimension_type", "the_hollow.json"), {
    "ambient_light": 0.24,
    "attributes": {
        "minecraft:audio/ambient_sounds": {
            "loop": "skyborne:ambient.hollow",
            "additions": {"sound": "skyborne:ambient.hollow_far", "tick_chance": 0.0016},
        },
        "minecraft:audio/background_music": {"default": {"max_delay": 2400, "min_delay": 600, "replace_current_music": True, "sound": "skyborne:music.hollow"}},
        "minecraft:gameplay/bed_rule": AWAKE,
        "minecraft:gameplay/straw_bed_rule": AWAKE,
        "minecraft:gameplay/can_start_raid": False,
        "minecraft:gameplay/can_pillager_patrol_spawn": False,
        "minecraft:gameplay/respawn_anchor_works": False,
        "minecraft:gameplay/nether_portal_spawns_piglin": False,
        # a haze you can see a long way into, the colour of deep water, and daylight that only comes in at one place
        "minecraft:visual/ambient_light_color": "#3e5f70",
        "minecraft:visual/fog_color": "#1d4a57",
        "minecraft:visual/fog_start_distance": 36.0,
        "minecraft:visual/fog_end_distance": 300.0,
        "minecraft:visual/sky_color": "#a9e4ee",
        "minecraft:visual/sky_light_color": "#dcf4ff",
        "minecraft:visual/sky_light_factor": 1.0,
    },
    "coordinate_scale": 1.0,
    "has_ceiling": False,
    "has_ender_dragon_fight": False,
    "has_fixed_time": True,
    "has_skylight": True,
    "height": 256,
    "infiniburn": "#minecraft:infiniburn_overworld",
    "logical_height": 256,
    "min_y": 0,
    "monster_spawn_block_light_limit": 0,
    "monster_spawn_light_level": 0,
    "skybox": "overworld",
    "timelines": "#minecraft:universal",
})
NOBODY = {k: [] for k in ("ambient", "axolotls", "creature", "misc", "monster", "underground_water_creature", "water_ambient", "water_creature")}
write_json(os.path.join(DATA, "worldgen", "biome", "the_hollow.json"), {
    "attributes": {
        "minecraft:gameplay/natural_mob_spawns": {"argument": {"spawn_costs": {}, "spawns_by_category": NOBODY}, "modifier": "overlay"},
        "minecraft:visual/ambient_particles": {"modifier": "append", "argument": [
            {"particle": {"type": "minecraft:spore_blossom_air"}, "probability": 0.003},
            {"particle": {"type": "minecraft:end_rod"}, "probability": 0.0004}]},
    },
    "carvers": [],
    "downfall": 0.8,
    "effects": {"water_color": "#3fd0c8", "grass_color": "#4fae8e", "foliage_color": "#4fae8e"},
    "features": [],
    "has_precipitation": False,
    "temperature": 0.7,
})
write_json(os.path.join(DATA, "dimension", "the_hollow.json"), {
    "type": "skyborne:the_hollow", "generator": {"type": "skyborne:hollow", "biome": "skyborne:the_hollow"}})
lang["biome.skyborne.the_hollow"] = "The Hollow"

# ==================================================================== where the trappers have been
for what, chance in (("snare", 260), ("camp", 850), ("ship", 2400)):
    write_json(os.path.join(DATA, "worldgen", "feature", what + ".json"), {"type": "skyborne:trappings", "what": what})
    write_json(os.path.join(DATA, "worldgen", "placed_feature", what + ".json"), {"feature": f"skyborne:{what}", "placement": [
        {"type": "minecraft:rarity_filter", "chance": chance}, {"type": "minecraft:in_square"},
        {"type": "minecraft:heightmap", "heightmap": "WORLD_SURFACE_WG"}, {"type": "minecraft:biome"}]})
write_json(os.path.join(DATA, "neoforge", "biome_modifier", "trappings.json"), {
    "type": "neoforge:add_features", "biomes": "#minecraft:is_overworld",
    "features": ["skyborne:snare", "skyborne:camp", "skyborne:ship"], "step": "top_layer_modification"})


def item(name, lo=1, hi=1, weight=10):
    e = {"type": "minecraft:item", "name": name, "weight": weight}
    if hi > 1:
        e["modifier"] = {"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}}
    return e


NOTES = [
    ("Ledger", "the captain's clerk", [
        "Two greens, sold. One grey, sold. One red, sank the boat. Rope: more. Nets: more. Fingers: Hob has lost another.",
        "The buyer up north wants the big ones only and will not say what for. Captain says we don't ask, so I am writing here that I did not ask.",
        "Somebody is going round cutting them loose. That is four this month. Captain says when we find them they can pay for the rope."]),
    ("Letter, not sent", "a trapper", [
        "Dear Mam. The work is steady and I am eating well.",
        "We had a small one in the cage last week that sang. Not roared, sang. Nobody slept. In the morning the door was open and nobody had seen a thing, and nobody looked at me either.",
        "I may be home for the spring."]),
    ("On the Big One", "the captain's clerk", [
        "Captain's grandfather was the one who did it. Went down a hole in the sky with sixty men and three chains and came back with nine men.",
        "He put them on it while it slept and it has been asleep, mostly, ever since. Says so on his gravestone, and he was proud of it.",
        "I asked what it had done to him. Captain said I ask a lot of questions."]),
]
books = []
for n, (title, author, pages) in enumerate(NOTES):
    for i, page in enumerate(pages):
        lang[f"note.skyborne.{n + 1}.{i + 1}"] = page
    books.append({"type": "minecraft:item", "name": "minecraft:written_book", "weight": 1, "modifier": {
        "type": "minecraft:set_components", "components": {"minecraft:written_book_content": {
            "title": title, "author": author, "pages": [{"translate": f"note.skyborne.{n + 1}.{i + 1}"} for i in range(len(pages))]}}}})
write_json(os.path.join(DATA, "loot_table", "chests", "trapper_camp.json"), {
    "type": "minecraft:chest",
    "pools": [
        {"rolls": 1, "entries": books},
        {"rolls": {"type": "minecraft:uniform", "min": 4, "max": 7}, "entries": [
            item("skyborne:net", 2, 5, 14), item("minecraft:string", 3, 9, 12), item("minecraft:lead", 1, 3, 8), item("minecraft:iron_chain", 2, 6, 8),
            item("minecraft:leather", 2, 6, 10), item("minecraft:salmon", 3, 8, 10), item("minecraft:iron_ingot", 2, 6, 10), item("minecraft:emerald", 2, 7, 8),
            item("minecraft:shears", 1, 1, 6), item("minecraft:bread", 2, 5, 8), item("skyborne:dragon_treat", 2, 5, 6)]},
        {"rolls": 1, "entries": [item("skyborne:dragon_saddle", 1, 1, 4), item("skyborne:saddlebags", 1, 1, 4), item("skyborne:gale_ring", 1, 2, 3),
                                 item("minecraft:spyglass", 1, 1, 3), item("minecraft:diamond", 1, 3, 2), {"type": "minecraft:empty", "weight": 4}]},
    ]})

# ==================================================================== names
lang.update({
    "item.skyborne.saddlebags": "Saddlebags",
    "item.skyborne.net": "Trapper's Net",
    "item.skyborne.hollow_horn": "Horn of the Hollow",
    "item.skyborne.hollow_horn.no_sky": "It hums, and nothing comes. It wants the open sky.",
    "block.skyborne.hollow_crystal": "Hollow Crystal",
    "entity.skyborne.net": "Net",
    "entity.skyborne.trapper": "Trapper",
    "entity.skyborne.haven_folk": "Haven Folk",
    "entity.skyborne.sky_gate": "Way Through",
    "entity.skyborne.tyrant": "The Bound One",
    "container.skyborne.saddlebags": "%s's Saddlebags",
    "bond.skyborne.bags": "It needs a saddle on before the bags have anything to hang from.",
    **{f"way.skyborne.{w}": w for w in ("south", "southwest", "west", "northwest", "north", "northeast", "east", "southeast")},
})

# ==================================================================== trappers
lang.update({f"trapper.skyborne.{k}": v for k, v in {
    "tangled.0": "That's MY net! That's my own net!",
    "tangled.1": "Oh, very funny. Hob! HOB! Bring the knife!",
    "rider.0": "Rider! There's a rider up there!",
    "rider.1": "Bring it down! Mind the wings, they pay for the wings!",
    "rider.2": "That's one of ours! Probably!",
    "spotted.0": "Oi! Get away from there!",
    "spotted.1": "Who's that? Is that who's been at the ropes?",
    "spotted.2": "You're a long way from anywhere, friend.",
    "gives_up.0": "Keep it! Keep the lot! I never even liked fish!",
    "gives_up.1": "Not worth it, not worth it, not worth it.",
    "gives_up.2": "They don't pay me enough for this. They don't pay me!",
    "gives_up.3": "I'm going home. I'm going to be a baker.",
    "captain_gives_up.0": "Take them, then. You've no idea what they turn into. I've seen the big one.",
}.items()})

# ==================================================================== the journey
lang.update({f"journey.skyborne.{k}": v for k, v in {
    "cry": "Something cries out, off to the %s. It doesn't sound like it's hunting. It sounds like it's stuck.",
    "freed": "The last rope falls. It could do anything it wants to you now. It looks at you a little longer than it needs to.",
    "returns": "A shadow goes over, and comes back round. You've seen that one before.",
    "netted": "A net! It can hardly move its wings. Roll it off!",
    "hollow": "So this is where they went.",
    "hollow_free": "It's lighter in here than people say.",
    "too_awake": "With all of this to look at?",
    "tyrant_wakes": "The island moves. It was never an island.",
    "they_came": "Something drops in through the hole in the roof, and then something else. The ones you let go. They came back.",
    "tyrant_down": "It isn't getting up. There are chains round its neck, and they are very old, and somebody put them there.",
    "chain.2": "One. It has stopped growling.",
    "chain.1": "Two. It's holding quite still for you.",
    "chain.0": "The last one was holding everything.",
    "tyrant_free": "It breathes in, all the way, for the first time in longer than there have been people to count it. Then it lets the light out.",
}.items()})
lang.update({
    "elder.skyborne.opens": "It sings again, lower, and the air ahead of you comes open. Go on.",
    "elder.skyborne.not_yet": "It looks at you as if it is waiting to hear something about you.",
    "trust.skyborne.stare": "It doesn't like being stared at. Look somewhere else.",
    "trust.skyborne.watching": "It's watching your hand.",
    "trust.skyborne.closer": "Closer. Don't move.",
    "story.skyborne.met_snare": "%s. You cut it loose, and it left. Then it came back, and that was its own idea.",
    "story.skyborne.met_hand": "%s. You held out your hand and looked away. It did the rest.",
})

# ==================================================================== the people of Haven
# what they say, by how far your story has got: 0 no dragon has carried you yet, 1 you fly, 2 you've cut one loose, 3 you've
# seen the Hollow, 4 it's over
FOLK = {
    "maren": ("Maren", [
        ["Nobody here owns a dragon. We've just all agreed to live in the same place.",
         "You'll want to go slowly with them. Crouch down, empty hand, and look at something else. They can't bear to be left out."],
        ["I saw you go over. You were holding on far too tight. You'll stop.",
         "There's one that flies above the clouds, as big as a hill. It doesn't come to just anybody. Go up and let it look at you."],
        ["So you've cut one loose. It'll remember. They're terrible at names, but they remember hands.",
         "Now go and fly beside the old one up there, and don't rush it. I think it might have something to show you."],
        ["You've been down there. Then you've seen it, asleep on the shore. My grandmother said it was the kindest of them, before the chains.",
         "When it breathes in, everything goes with it, and you don't want to be in front. But look at its throat when it does. It's lit up from inside, and that's where it's thin."],
        ["I dreamed about it last night. It wasn't doing anything. It was just lying in the sun.",
         "People will say you beat it. You and I know what you did."]]),
    "tobb": ("Tobb", [
        ["A saddle's not for sitting on, it's for asking politely.",
         "Feed it first. Then the saddle. Do it the other way round and you'll be sewing one of these yourself."],
        ["Bring it by. I like to see how the leather's settling. And I like to see the dragon.",
         "Any dye you've got, rub it into the cloth. They do notice. The vain ones notice most."],
        ["Trappers' rope, that is. I can smell it on you. Shears go through it quicker than a sword.",
         "Good rope, badly used. I've got a coil of it here now. It's holding up my beans."],
        ["Three chains, was it? They'll be iron, then, and old. You'll not cut those while it's up and about. Tire it out first.",
         "I couldn't make a saddle for that one. I've thought about it. I've done drawings."],
        ["I melted down a link of that chain, and made a gate hinge out of it. It squeaks. Serves it right.",
         "Sit down. You look like somebody who's had a year."]]),
    "isla": ("Isla", [
        ["You can see everything from up there. It's mostly goats.",
         "Different dragons like different places. Hot ones where it's hot. You'd be surprised how many people never work that out."],
        ["Go up through the clouds some time. There's land up there. Honestly. I'm not making it up.",
         "Fly low over water, fast. You'll see. I'm not going to spoil it."],
        ["Those red sails belong to the trappers. If you go in on a dragon they'll see you from miles off. On foot, crouched down, they're as good as blind.",
         "If they get a net on you up there, roll. Twice. It comes right off."],
        ["You found a way through? What was it like? No, don't tell me. Tell me. No, don't.",
         "It'll go for you when it's angry. Let it. Then don't be there, and be somewhere a big crystal is. It can't turn like you can."],
        ["There are more of them in the sky now. I counted. Then I lost count, and that's never happened before.",
         "I'm coming with you next time. I've already told Maren."]]),
    "oren": ("Oren", [
        ["Take it a fish. It'll work or it won't, but either way somebody's had a fish.",
         "They've each got a favourite. Won't tell you what. You've got to go through the whole larder."],
        ["I used to fish on my own out there. Now I've got four of them sitting on the jetty, looking at me.",
         "Put a trap in the water, and go and do something else. That's the whole of fishing."],
        ["Cut one loose, did you? Good. My brother was on one of those ships for a while. He doesn't talk about it.",
         "The ones that come back to you bring you things. I had one bring me a boot. My boot."],
        ["I shouldn't think there's fish down there. Is there fish down there?",
         "If it knocks you off, don't fret. Yours will come for you. I've seen them do it. I've seen one do it asleep."],
        ["Big fellow went over the bay on Tuesday, blue as anything. I took my hat off.",
         "Well. That's that, then. Fish?"]]),
    "pip": ("Pip", [
        ["Have you got one yet? You can share mine. None of them's mine. You can share them anyway.",
         "If you look at them they won't come. You've got to pretend you're really interested in a rock."],
        ["Do a loop! Do a loop! Do it over the house!",
         "I'm going to have one when I'm ten. Maren says twelve. I'm going to have one when I'm ten."],
        ["Did you really cut it out of a trap? Did it bite you? Can I see?",
         "I threw a net at Tobb. It was for practice."],
        ["Is it bigger than the tower? Is it bigger than TWO towers?",
         "If you go in there you should bring everybody. All the ones you helped. I would come, if I was them."],
        ["I drew it. That's you, that's your dragon, and that's it. I ran out of blue.",
         "Will it come here? If it comes here, can it have the big field?"]]),
}
for who, (name, stages) in FOLK.items():
    lang[f"folk.skyborne.{who}"] = name
    for i, lines in enumerate(stages):
        for j, line in enumerate(lines):
            lang[f"folk.skyborne.{who}.{i}.{j}"] = line
lang.update({f"folk.skyborne.{k}": v for k, v in {
    "maren.codex": "You'll be wanting this. Carry it about with you, and when you get near one, draw what you see. There are nine kinds. I've met eight.",
    "tobb.saddle": "Here, first one's on me. Let it have a good sniff before you try anything clever.",
    "tobb.bags": "You'll be going further now, I expect. Hang these over the back and stop carrying everything in your arms.",
    "oren.fish.0": "Morning's catch. Don't say thank you, there was too much of it.",
    "oren.fish.1": "Here. If I don't give them to you, that one behind me's going to have them.",
    "pip.treat": "I made these! It's fish and berries and sugar. You're not supposed to eat them. I ate one.",
    "pip.dragon.brave": "%s isn't scared of anything. I hid and jumped out. It just looked at me.",
    "pip.dragon.shy": "%s lets me sit next to it if I don't talk. I didn't talk for AGES.",
    "pip.dragon.playful": "%s stole my hat. I stole it back. That's the game.",
    "pip.dragon.lazy": "%s has been asleep since breakfast. I put a flower on it.",
    "pip.dragon.greedy": "%s knows which pocket. Don't ever let it know which pocket.",
    "isla.caught": "There's one down, off to the %s. Ropes on it, by the look of it. I'd go now, if I were going.",
    "isla.isle": "See that smudge, high up, to the %s? That isn't a cloud. It hasn't moved in a week.",
}.items()})

path = os.path.join(ASSETS, "lang", "en_us.json")
merged = json.load(open(path))
merged.update(lang)
write_json(path, merged)
print("hollow assets written:", len(lang), "lines of text")
