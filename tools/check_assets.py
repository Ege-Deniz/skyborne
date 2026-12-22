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

for p, src in java.items():
    if p.endswith("Achievements.java"):
        continue
    for a in re.findall(r'grant\([^;]*?"([a-z_]+)"\)', src) + re.findall(r'clientAchieve\.accept\("([a-z_]+)"\)', src):
        exists("advancement", f"skyborne:{a}", ".json", p, "data")
    for key in re.findall(r'remember\((?:\w+ \? )?"([a-z_]+)"', src):
        if f"story.skyborne.{key}" not in lang:
            say(p, f"no story text for {key}")
    for key in re.findall(r'translatable\("([a-z_.]+)"', src):
        if ".skyborne" in key and key not in lang and not any(k.startswith(key) for k in lang):
            say(p, f"no text for {key}")
sounds = files[os.path.join(RES, "assets", "skyborne", "sounds.json")]
species = re.findall(r'^    [A-Z]+\("([a-z]+)"', next(s for p, s in java.items() if p.endswith("DragonSpecies.java")), re.M)
for s in [f"dragon.{sp}.{k}" for sp in species for k in ("call", "roar")] + re.findall(r'= sound\("([a-z_.]+)"\)', code):
    if s not in sounds:
        say(JAVA, f"sound {s} is not in sounds.json")
coats = re.findall(r'\{((?:"[a-z]+"(?:, )?){5})\}', next(s for p, s in java.items() if p.endswith("Coat.java")))
for sp, row in zip(species, coats):
    for i, c in enumerate(re.findall(r'"([a-z]+)"', row)):
        exists("textures/entity", f"skyborne:dragon_{sp}" + (f"_{c}" if i else ""), ".png", JAVA)
        exists("textures/entity", f"skyborne:dragon_{sp}" + (f"_{c}" if i else "") + "_glowmask", ".png", JAVA)
        if f"coat.skyborne.{sp}.{c}" not in lang:
            say(JAVA, f"no name for coat {sp} {c}")
    exists("textures/entity", f"skyborne:dragon_{sp}_stars", ".png", JAVA)

print("\n".join(sorted(set(bad))) or f"all good: {len(files)} JSON files, {len(registered)} items and blocks, {len(species)} species, {len(coats) * 5} coats, {len(sounds)} sounds, {len(lang)} lines of text")
sys.exit(1 if bad else 0)
