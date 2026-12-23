"""
Follows every reference in the mod's resources and reports the ones that lead nowhere: textures, models, sounds, text,
advancements, loot tables, recipes, tags and worldgen. Quick, and needs neither the game nor a build.

    python3 -I tools/check_assets.py [vanilla jar]      (give it a Minecraft jar to check minecraft: ids as well)
"""
import glob, json, os, re, sys, zipfile

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main")
RES, JAVA = os.path.join(ROOT, "resources"), os.path.join(ROOT, "java")
bad = []
names = set(zipfile.ZipFile(sys.argv[1]).namelist()) if len(sys.argv) > 1 else None


def say(where, what):
    bad.append(f"{os.path.relpath(where, ROOT)}: {what}")


def exists(kind, rid, ext, where, side="assets"):
    ns, path = rid.split(":", 1) if ":" in rid else ("minecraft", rid)
    rel = f"{side}/{ns}/{kind}/{path}{ext}"
    ok = os.path.exists(os.path.join(RES, rel)) if ns == "skyborne" else ns != "minecraft" or names is None or rel in names
    if not ok:
        say(where, f"no such {kind}: {rid}")


def walk(o):
    if isinstance(o, dict):
        for k, v in o.items():
            yield k, v
            yield from walk(v)
    elif isinstance(o, list):
        for v in o:
            yield from walk(v)


files = {}
for p in glob.glob(os.path.join(RES, "**", "*.json"), recursive=True):
    try:
        files[p] = json.load(open(p))
    except ValueError as e:
        say(p, f"not valid JSON: {e}")
java = {p: open(p).read() for p in glob.glob(os.path.join(JAVA, "**", "*.java"), recursive=True)}
code = "\n".join(java.values())
lang = files[os.path.join(RES, "assets", "skyborne", "lang", "en_us.json")]

registered = set(re.findall(r'register(?:Item|SimpleItem|Block)\("([a-z_]+)"', code))
for p, d in files.items():
    rel = os.path.relpath(p, RES)
    if "/models/" in rel and "geckolib" not in rel:
        if "parent" in d:
            exists("models", d["parent"], ".json", p)
        for t in d.get("textures", {}).values():
            if not t.startswith("#"):
                exists("textures", t, ".png", p)
    if "/items/" in rel or "/blockstates/" in rel:
        for k, v in walk(d):
            if k == "model" and isinstance(v, str):
                exists("models", v, ".json", p)
    if rel.endswith("sounds.json"):
        for name, ev in d.items():
            for s in ev["sounds"]:
                exists("sounds", s if isinstance(s, str) else s["name"], ".ogg", p)
            if "subtitle" in ev and ev["subtitle"] not in lang:
                say(p, f"no text for {ev['subtitle']}")
    if rel.startswith("data"):
        for k, v in walk(d):
            if k == "translate" and v not in lang:
                say(p, f"no text for {v}")
            if k in ("name", "id", "item") and isinstance(v, str) and v.startswith("skyborne:") and v[9:] not in registered:
                say(p, f"no such item or block: {v}")
            if k in ("name", "id") and isinstance(v, str) and v.startswith("minecraft:") and names and "/advancement/" in rel + "/" and f"assets/minecraft/items/{v[10:]}.json" not in names:
                say(p, f"no such item: {v}")
            if k == "name" and isinstance(v, str) and v.startswith("minecraft:") and names and "loot_table/" in rel and f"assets/minecraft/items/{v[10:]}.json" not in names:
                say(p, f"no such item: {v}")
        if "/placed_feature/" in rel:
            exists("worldgen/feature", d["feature"], ".json", p, "data")
        if "/biome_modifier/" in rel and isinstance(d.get("features"), str):
            exists("worldgen/placed_feature", d["features"], ".json", p, "data")
        if "/advancement/" in rel and "parent" in d:
            exists("advancement", d["parent"], ".json", p, "data")
        if "/recipe/" in rel:
            for v in list(d.get("key", {}).values()) + d.get("ingredients", []):
                if v.startswith("skyborne:") and v[9:] not in registered:
                    say(p, f"no such ingredient: {v}")
                elif names and v.startswith("minecraft:") and f"assets/minecraft/items/{v[10:]}.json" not in names:
                    say(p, f"no such ingredient: {v}")

# everything registered needs a name, and every block a blockstate and a loot table
for n in sorted(registered):
    if f"item.skyborne.{n}" not in lang and f"block.skyborne.{n}" not in lang:
        say(JAVA, f"no name for {n}")
    exists("items", f"skyborne:{n}", ".json", JAVA)
for n in re.findall(r'registerBlock\("([a-z_]+)"', code):
    exists("blockstates", f"skyborne:{n}", ".json", JAVA)
    exists("loot_table/blocks", f"skyborne:{n}", ".json", JAVA, "data")

species = re.findall(r'^    [A-Z]+\("([a-z]+)"', next(s for p, s in java.items() if p.endswith("DragonSpecies.java")), re.M)
FOLK = ("maren", "tobb", "isla", "oren", "pip")
for p, src in java.items():
    if p.endswith("Achievements.java"):
        continue
    for a in re.findall(r'grant\([^;]*?"([a-z_]+)"\)', src) + re.findall(r'clientAchieve\.accept\("([a-z_]+)"\)', src):
        exists("advancement", f"skyborne:{a}", ".json", p, "data")
    for key in re.findall(r'remember\((?:\w+ \? )?"([a-z_]+)"', src):
        # "work_" + species, "passenger_" + who
        for k in [key] if not key.endswith("_") else [key + x for x in (species if key == "work_" else FOLK)]:
            if f"story.skyborne.{k}" not in lang:
                say(p, f"no story text for {k}")
    if p.endswith("RideTalk.java"):
        for what in set(re.findall(r'(?:say|first)\(rider, "([a-z_]+)"\)', src)) | {"off", "changed_mind", "ask", "gift", "gift.note", "idle.0", "idle.1", "idle.2", "idle.3"}:
            for w in FOLK:
                if f"ride.skyborne.{w}.{what}" not in lang:
                    say(p, f"{w} has nothing to say about {what}")
    if p.endswith("Rival.java"):
        for what in set(re.findall(r'say\("([a-z_]+)"\)', src)) | {"in.0", "in.1", "in.2", "won", "won_her"}:
            for w in ("isla", "tobb", "pip"):
                if f"run.skyborne.{w}.{what}" not in lang:
                    say(p, f"{w} has nothing to say about {what} in the goat run")
    for key in re.findall(r'translatable\("([a-z_.]+)"', src):
        if ".skyborne" in key and key not in lang and not any(k.startswith(key) for k in lang):
            say(p, f"no text for {key}")
sounds = files[os.path.join(RES, "assets", "skyborne", "sounds.json")]
for s in [f"dragon.{sp}.{k}" for sp in species for k in ("call", "roar")] + re.findall(r'= sound\("([a-z_.]+)"\)', code):
    if s not in sounds:
        say(JAVA, f"sound {s} is not in sounds.json")
coats = re.findall(r'\{((?:"[a-z_]+"(?:, )?){5})\}', next(s for p, s in java.items() if p.endswith("Coat.java")))
for sp, row in zip(species, coats):
    for i, c in enumerate(re.findall(r'"([a-z_]+)"', row)):
        exists("textures/entity", f"skyborne:dragon_{sp}" + (f"_{c}" if i else ""), ".png", JAVA)
        exists("textures/entity", f"skyborne:dragon_{sp}" + (f"_{c}" if i else "") + "_glowmask", ".png", JAVA)
        if f"coat.skyborne.{sp}.{c}" not in lang:
            say(JAVA, f"no name for coat {sp} {c}")
    exists("textures/entity", f"skyborne:dragon_{sp}_stars", ".png", JAVA)


# everything the code spells out a piece at a time
def text(*keys):
    for k in keys:
        if k not in lang:
            say(JAVA, f"no text for {k}")


moods = ("brave", "shy", "playful", "lazy", "greedy")
for who in ("maren", "tobb", "isla", "oren", "pip"):
    text(f"folk.skyborne.{who}", *[f"folk.skyborne.{who}.{stage}.{i}" for stage in range(5) for i in (0, 1)])
    exists("textures/entity/person", f"skyborne:folk_{who}", ".png", JAVA)
text(*["folk.skyborne." + k for k in ("maren.codex", "tobb.saddle", "tobb.bags", "oren.fish.0", "oren.fish.1", "pip.treat", "isla.caught", "isla.isle")],
     *[f"folk.skyborne.pip.dragon.{m}" for m in moods], *[f"personality.skyborne.{m}{e}" for m in moods for e in ("", ".desc")], *[f"story.skyborne.page.temper.{m}" for m in moods],
     *[f"trapper.skyborne.{k}.{i}" for k, n in (("tangled", 2), ("rider", 3), ("spotted", 3), ("gives_up", 4), ("captain_gives_up", 1)) for i in range(n)],
     *[f"way.skyborne.{w}" for w in ("south", "southwest", "west", "northwest", "north", "northeast", "east", "southeast")],
     *[f"journey.skyborne.chain.{i}" for i in range(3)], *[f"trust.skyborne.{k}" for k in ("stare", "watching", "closer")],
     *[f"bond.skyborne.feeling.{i}" for i in range(5)], *[f"story.skyborne.page.feeling.{i}" for i in range(5)],
     *[f"{k}.skyborne.{sp}{e}" for sp in species for k, e in (("species", ""), ("codex", ".home"), ("codex", ".lore"), ("codex", ".hint"))],
     *[k for i in re.findall(r'^    [A-Z_]+\("([a-z_]+)", \d+ \* 20\)', next(s for p, s in java.items() if p.endswith("DragonSkill.java")), re.M) for k in (f"skill.skyborne.{i}", f"skill.skyborne.{i}.desc")],
     *[f"breath.skyborne.{b.strip().lower()}" for b in re.search(r"enum Breath \{([^}]*)\}", code)[1].split(",")])
# dreams, and the night of the lanterns
sleep = next(s for p, s in java.items() if p.endswith("/Shelter.java"))
text(*[f"dream.skyborne.{k}" for k in re.findall(r'"([a-z_]+)"', re.search(r"DREAMS = List.of\(([^)]*)\)", sleep)[1])], *[f"dream.skyborne.{sp}.{i}" for sp in species for i in (0, 1)],
     *[f"lanterns.skyborne.{w}.{e}" for w in ("maren", "pip", "tobb", "oren") for e in ("before", "after")])
for n in ("sky_lantern", "sky_lantern_glow"):
    exists("textures/entity", f"skyborne:{n}", ".png", JAVA)
for n in ("trapper_0", "trapper_1", "trapper_2", "trapper_captain"):
    exists("textures/entity/person", f"skyborne:{n}", ".png", JAVA)
for sp in species:
    for part in ("tack", "cloth", "bags", "ropes"):
        exists("textures/entity", f"skyborne:dragon_{sp}_{part}", ".png", JAVA)
for sp in species:                                       # the light ones that cross the sky (tools/gen_flock.py)
    f = os.path.join(RES, "assets", "skyborne", "flock", sp + ".bin")
    raw = open(f, "rb").read() if os.path.exists(f) else b"\0" * 4
    sides, moments = int.from_bytes(raw[:2], "big"), int.from_bytes(raw[2:4], "big")
    if not sides or len(raw) != 4 + sides * (17 + moments * 18):
        bad.append(f"flock: {sp} is missing or cut short, run tools/gen_flock.py")
for model in [f"dragon_{sp}" for sp in species] + ["dragon_elder", "tyrant", "sky_gate"]:
    exists("geckolib/models/entity", f"skyborne:{model}", ".geo.json", JAVA)
    exists("geckolib/animations/entity", f"skyborne:{model}", ".animation.json", JAVA)
    exists("textures/entity", f"skyborne:{model}", ".png", JAVA)
    have = files.get(os.path.join(RES, "assets/skyborne/geckolib/animations/entity", model + ".animation.json"), {}).get("animations", {})
    geo = files.get(os.path.join(RES, "assets/skyborne/geckolib/models/entity", model + ".geo.json"), {})
    bones = {b["name"] for g in geo.get("minecraft:geometry", []) for b in g["bones"]}
    for a, anim in have.items():
        for b in set(anim.get("bones", {})) - bones:
            say(JAVA, f"{model}: {a} moves a bone that isn't there: {b}")
    if model in ("tyrant", "dragon_elder", "sky_gate"):
        src = next(s for p, s in java.items() if p.endswith({"tyrant": "TyrantEntity", "dragon_elder": "ElderEntity", "sky_gate": "SkyGateEntity"}[model] + ".java"))
        for a in re.findall(r'"(animation\.[a-z_.]+[a-z_])"', src) + ["animation.dragon." + n for n in re.findall(r'loop\("([a-z_]+)"\)', src)]:
            if a not in have:
                say(JAVA, f"{model} has no {a}")
# every movement DragonEntity asks for, in every dragon that is asked for it
OWN = {"buried": ["duneskate"], "hood_up": ["mirehood"], "hood_down": ["mirehood"]}
src = next(s for p, s in java.items() if p.endswith("/DragonEntity.java"))
moves = {n for n in re.findall(r'"animation\.dragon\.([a-z_]+)"', src) if not n.endswith("_")} | set(re.findall(r'"([a-z_]+)"', re.search(r"ACTIONS = \{([^}]*)\}", src)[1]))
lidded = re.search(r'"([^;]*?)\}\) \{\s*EYES_FOR', src) # these come with something for the eyes to do
moves |= {"eyes_" + n for n in re.findall(r'"([a-z_]+)"', '"' + lidded[1])} if lidded else set()
for n in sorted(moves):
    for sp in OWN.get(n, species):
        if f"animation.dragon.{n}" not in files.get(os.path.join(RES, "assets/skyborne/geckolib/animations/entity", f"dragon_{sp}.animation.json"), {}).get("animations", {}):
            say(JAVA, f"dragon_{sp} can't {n}")
for i in range(1, 5):
    exists("textures/entity", f"skyborne:tyrant_cracks{i}", ".png", JAVA)
# the Hollow: sounds in its air, and the three files that have to agree with each other
for p, d in files.items():
    rel = os.path.relpath(p, RES)
    if "/dimension" in rel or "/worldgen/biome/" in rel:
        for k, v in walk(d):
            if k in ("sound", "loop") and isinstance(v, str) and v.startswith("skyborne:") and v[9:] not in sounds:
                say(p, f"no such sound: {v}")
    if "/dimension/" in rel:
        exists("dimension_type", d["type"], ".json", p, "data")
        exists("worldgen/biome", d["generator"]["biome"], ".json", p, "data")
    if "/biome_modifier/" in rel and isinstance(d.get("features"), list):
        for v in d["features"]:
            exists("worldgen/placed_feature", v, ".json", p, "data")
    if "/recipe/" in rel and d["result"]["id"].startswith("skyborne:") and d["result"]["id"][9:] not in registered:
        say(p, f"makes something that isn't there: {d['result']['id']}")

print("\n".join(sorted(set(bad))) or f"all good: {len(files)} JSON files, {len(registered)} items and blocks, {len(species)} species, {len(coats) * 5} coats, {len(sounds)} sounds, {len(lang)} lines of text")
sys.exit(1 if bad else 0)
