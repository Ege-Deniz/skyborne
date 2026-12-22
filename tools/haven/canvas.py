"""A box of blocks to build in, the bits of maths that make it look grown rather than stacked, and what each block looks like from far off."""
import io, json, os, re, struct, subprocess, tempfile, zipfile, glob
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..", "..")
LEAVE, AIR = 0, 1                       # LEAVE: whatever the world has there
R, LOW, HIGH = 80, -14, 62              # from the middle to the edges, and the lowest and highest block


def h3(x, y, z=0):
    """The same number every time for the same place, 0..1."""
    x, y, z = (np.asarray(v).astype(np.int64) for v in (x, y, z))
    h = ((x * 73856093) ^ (y * 19349663) ^ (z * 83492791)) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 0x5bd1e995) & 0xFFFFFFFF
    return ((h ^ (h >> 15)) & 0xFFFFFF) / 0x1000000


def noise(x, z, size, seed=0):
    """Smooth value noise, 0..1."""
    x, z = np.asarray(x) / size, np.asarray(z) / size
    x0, z0 = np.floor(x), np.floor(z)
    f, g = x - x0, z - z0
    f, g = f * f * (3 - 2 * f), g * g * (3 - 2 * g)
    a, b, c, d = (h3(x0 + i, z0 + j, seed) for i, j in ((0, 0), (1, 0), (0, 1), (1, 1)))
    return (a * (1 - f) + b * f) * (1 - g) + (c * (1 - f) + d * f) * g


def smooth(t):
    t = np.clip(t, 0, 1)
    return t * t * (3 - 2 * t)


def bezier(*p, n=60):
    p = [np.array(q, float) for q in p]
    t = np.linspace(0, 1, n)[:, None]
    while len(p) > 1:
        p = [a * (1 - t) + b * t for a, b in zip(p, p[1:])]
    return p[0]


class Canvas:
    def __init__(self):
        self.g = np.zeros((2 * R + 1, HIGH - LOW + 1, 2 * R + 1), np.uint16)
        self.names, self.ids, self.notes = ["", "air"], {"": 0, "air": 1}, []

    def id(self, name):
        if name not in self.ids:
            self.ids[name] = len(self.names)
            self.names.append(name)
        return self.ids[name]

    def inside(self, x, y, z):
        return -R <= x <= R and LOW <= y <= HIGH and -R <= z <= R

    def set(self, x, y, z, name, only=None):
        """only: 'air' to go nowhere something already is, 'solid' to only ever replace something."""
        x, y, z = int(round(x)), int(round(y)), int(round(z))
        if not self.inside(x, y, z):
            return
        was = self.g[x + R, y - LOW, z + R]
        if only == "air" and was > 1 or only == "solid" and was <= 1:
            return
        self.g[x + R, y - LOW, z + R] = self.id(name)

    def get(self, x, y, z):
        x, y, z = int(round(x)), int(round(y)), int(round(z))
        return self.names[self.g[x + R, y - LOW, z + R]] if self.inside(x, y, z) else ""

    def solid(self, x, y, z):
        n = self.get(x, y, z)
        return bool(n) and n != "air" and not n.startswith("water")

    def fill(self, x1, y1, z1, x2, y2, z2, name, only=None):
        for x in range(min(x1, x2), max(x1, x2) + 1):
            for y in range(min(y1, y2), max(y1, y2) + 1):
                for z in range(min(z1, z2), max(z1, z2) + 1):
                    self.set(x, y, z, name(x, y, z) if callable(name) else name, only)

    def top(self, x, z, start=HIGH):
        """The first free block above the ground, looking down from start."""
        for y in range(start, LOW, -1):
            if self.solid(x, y - 1, z):
                return y
        return LOW

    def tube(self, pts, radii, paint, only=None):
        """Along a line of points: paint(x, y, z, direction, how far along 0..1)."""
        pts = np.asarray(pts, float)
        radii = np.broadcast_to(np.interp(np.linspace(0, 1, len(pts)), np.linspace(0, 1, np.size(radii)), np.atleast_1d(radii)), (len(pts),))
        best = {}
        for i, (p, r) in enumerate(zip(pts, radii)):
            d = pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]
            k = int(np.ceil(r + 0.5))
            c = np.round(p).astype(int)
            for dx in range(-k, k + 1):
                for dy in range(-k, k + 1):
                    for dz in range(-k, k + 1):
                        q = (c[0] + dx, c[1] + dy, c[2] + dz)
                        far = np.linalg.norm(np.array(q) - p) - r
                        if far <= 0.12 and far < best.get(q, (9,))[0]:
                            best[q] = (far, d, i / max(1, len(pts) - 1))
        for q, (_, d, t) in best.items():
            self.set(*q, paint(*q, d, t), only)
        return best

    def note(self, *what):
        self.notes.append(" ".join(str(int(round(w)) if isinstance(w, (float, np.floating)) else w) for w in what))


# ------------------------------------------------------------------ what blocks look like

JAR = next(iter(glob.glob(os.path.join(ROOT, "build/moddev/artifacts/*merged.jar"))), None)
TINT = {"grass": (0.52, 0.76, 0.34), "leaves": (0.42, 0.66, 0.26)}
TEX = {"grass_block": ("grass_block_top*g", "dirt"), "dirt_path": ("dirt_path_top", "dirt_path_side"), "podzol": ("podzol_top", "podzol_side"), "campfire": ("campfire_log_lit",) * 2, "soul_campfire": ("soul_campfire_log_lit",) * 2,
       "water": ("water_still",) * 2, "lava": ("lava_still",) * 2, "hay_block": ("hay_block_top", "hay_block_side"), "magma_block": ("magma",) * 2, "snow_block": ("snow",) * 2, "snow": ("snow",) * 2,
       "vine": ("vine*l",) * 2, "short_grass": ("short_grass*g",) * 2, "fern": ("fern*g",) * 2, "tall_grass": ("tall_grass_top*g",) * 2, "large_fern": ("large_fern_top*g",) * 2, "lily_pad": ("lily_pad*l",) * 2, "bell": ("bell_bottom",) * 2, "barrel": ("barrel_top", "barrel_side"),
       "chest": ("oak_planks",) * 2, "bed": ("red_wool",) * 2, "candle": ("candle_lit",) * 2, "torch": ("torch",) * 2, "cave_vines": ("cave_vines_lit",) * 2, "cave_vines_plant": ("cave_vines_plant_lit",) * 2, "smithing_table": ("smithing_table_top", "smithing_table_side"),
       "moss_carpet": ("moss_block",) * 2, "cauldron": ("cauldron_side",) * 2, "lava_cauldron": ("lava_still", "cauldron_side"), "big_dripleaf": ("big_dripleaf_top",) * 2, "sweet_berry_bush": ("sweet_berry_bush_stage3",) * 2, "pink_petals": ("pink_petals",) * 2,
       "crafting_table": ("crafting_table_top", "crafting_table_side"), "target": ("target_top", "target_side"), "blast_furnace": ("blast_furnace_top", "blast_furnace_front_on"), "furnace": ("furnace_top", "furnace_front_on"), "smoker": ("smoker_top", "smoker_front_on"),
       "cartography_table": ("cartography_table_top", "cartography_table_side1"), "decorated_pot": ("terracotta",) * 2, "bee_nest": ("bee_nest_top", "bee_nest_front_honey"), "composter": ("composter_top", "composter_side"), "loom": ("loom_top", "loom_side"), "lectern": ("lectern_top", "lectern_sides"),
       "sugar_cane": ("sugar_cane*l",) * 2, "carved_pumpkin": ("pumpkin_top", "carved_pumpkin"), "jack_o_lantern": ("pumpkin_top", "jack_o_lantern"), "leaf_litter": ("leaf_litter",) * 2, "red_bed": ("red_wool",) * 2, "player_head": ("bone_block_side",) * 2, "potted": ("terracotta",) * 2,
       "seagrass": ("seagrass",) * 2, "kelp": ("kelp",) * 2, "kelp_plant": ("kelp_plant",) * 2, "bubble_column": ("water_still",) * 2, "sweet_berries": ("sweet_berry_bush_stage3",) * 2, "wall_torch": ("torch",) * 2}
MARK = {"H": "gold_block", "B": "diamond_block", "F": "barrel", "W": "campfire", "Y": "hay_block", "E": "purpur_block"}
MODDED = {"roost": (190, 150, 90), "gale_ring": (170, 240, 255), "updraft_vent": (185, 196, 204), "feeding_trough": (138, 98, 56), "fish_trap": (138, 98, 56), "goat_basket": (222, 176, 80), "star_lantern": (255, 240, 180), "skystone": (132, 150, 186)}
DYES = "blue orange cyan light_blue yellow lime red green pink".split()
LIGHT = {"lantern": 15, "campfire": 15, "soul_campfire": 10, "soul_lantern": 10, "glowstone": 15, "shroomlight": 15, "lava": 15, "magma_block": 4, "sea_lantern": 15, "froglight": 15, "torch": 14, "cave_vines": 14, "candle": 9, "jack_o_lantern": 15, "blast_furnace": 13, "furnace": 13,
         "smoker": 13, "lava_cauldron": 15, "end_rod": 14, "amethyst_cluster": 5, "copper_bulb": 15, "star_lantern": 13, "glow_lichen": 6, "crying_obsidian": 10, "sea_pickle": 9, "firefly_bush": 3, "lightning_rod": 0, "redstone_lamp": 15}


class Looks:
    def __init__(self):
        self.z = zipfile.ZipFile(JAR)
        self.have = {n.split("/")[-1][:-4] for n in self.z.namelist() if n.startswith("assets/minecraft/textures/block/") and n.endswith(".png")}
        self.states = {n.split("/")[-1][:-5] for n in self.z.namelist() if n.startswith("assets/minecraft/blockstates/")}
        self.memo = {}

    def colour(self, tex):
        if tex not in self.memo:
            name, _, tint = tex.partition("*")
            a = np.asarray(Image.open(io.BytesIO(self.z.read(f"assets/minecraft/textures/block/{name}.png"))).convert("RGBA"), float) / 255
            c = (a[..., :3] * a[..., 3:]).sum((0, 1)) / max(1e-6, a[..., 3].sum())
            self.memo[tex] = c * np.array(TINT["grass" if tint == "g" else "leaves"]) * 1.35 if tint else c
        return self.memo[tex]

    def of(self, name):
        """colours of the top and the sides, how brightly it shines, and its boxes"""
        if name in ("", "air"):
            return (0, 0, 0), (0, 0, 0), 0, ""
        if name[0] == "@":
            name = MARK.get(name[1]) or DYES[int(name[2:])] + "_wool"
        base, _, props = name.partition("[")
        p = dict(kv.split("=") for kv in props.rstrip("]").split(",")) if props else {}
        light = next((v for k, v in LIGHT.items() if base == k or base.endswith("_" + k)), 0)
        if p.get("lit") == "false" or base in ("cave_vines", "cave_vines_plant") and p.get("berries") != "true":
            light = 0
        if base.startswith("skyborne:"):
            c = np.array(MODDED.get(base[9:], (200, 60, 200))) / 255
            return c, c, light, "0 0 0 1 .5 1" if "roost" in base else ".2 .2 .2 .8 .8 .8" if "ring" in base else "0 0 0 1 1 1"
        base = base.removeprefix("waxed_")
        t = TEX.get(base) or (TEX["potted"] if base.startswith("potted_") else (base[:-4] + "_wool",) * 2 if base.endswith("_bed") else None)
        if t is None:
            s = re.sub(r"_(stairs|slab|wall|fence_gate|fence|carpet|pane|button|pressure_plate|trapdoor|wood|hyphae|shelf|sign|wall_banner|wall_hanging_sign|hanging_sign)$", "", base)
            for a in ([base, base + "_top"] if not base.endswith(("_carpet", "_pane", "_wall_banner")) else []) + [s, s + "_planks", s + "s", s + "_block", s + "_wool", s + "_top", s + "_log", s + "_side", s.removeprefix("smooth_") + "_top"]:
                if a in self.have:
                    tint = "*l" if a.endswith("leaves") and not a.startswith(("cherry", "azalea", "flowering", "pale")) else ""
                    top = a + "_top" if a + "_top" in self.have and not a.endswith("_top") else a
                    if p.get("axis") in ("x", "z"):
                        top = a
                    t = (top + tint, (a if not a.endswith("_top") else a.replace("_top", "_side") if a.replace("_top", "_side") in self.have else a) + tint)
                    break
        if t is None:
            print("no picture for", base)
            t = ("magenta_wool",) * 2
        return self.colour(t[0]), self.colour(t[1]), light, self.shape(base, p)

    @staticmethod
    def shape(b, p):
        if b.endswith("_slab"):
            return {"top": "0 .5 0 1 1 1", "double": "0 0 0 1 1 1"}.get(p.get("type"), "0 0 0 1 .5 1")
        if b.endswith("_stairs"):
            up = p.get("half") == "top"
            f = {"east": ".5 {a} 0 1 {b} 1", "west": "0 {a} 0 .5 {b} 1", "south": "0 {a} .5 1 {b} 1", "north": "0 {a} 0 1 {b} .5"}[p.get("facing", "north")]
            return ("0 .5 0 1 1 1;" if up else "0 0 0 1 .5 1;") + f.format(a="0" if up else ".5", b=".5" if up else "1")
        if b.endswith(("_fence", "_wall")) or b in ("iron_bars",) or b.endswith(("_bars", "_pane", "_fence_gate")):
            return ".32 0 .32 .68 1 .68"
        if b.endswith("_trapdoor"):
            if p.get("open") == "true":
                return {"north": "0 0 .82 1 1 1", "south": "0 0 0 1 1 .18", "west": ".82 0 0 1 1 1", "east": "0 0 0 .18 1 1"}[p.get("facing", "north")]
            return "0 .82 0 1 1 1" if p.get("half") == "top" else "0 0 0 1 .18 1"
        if b.endswith(("_carpet", "_petals", "_litter", "_pad")) or b == "snow":
            return "0 0 0 1 .1 1"
        if b.endswith("chain"):
            return {"x": "0 .42 .42 1 .58 .58", "z": ".42 .42 0 .58 .58 1"}.get(p.get("axis"), ".42 0 .42 .58 1 .58")
        if b.endswith("lantern") and b not in ("sea_lantern", "jack_o_lantern"):
            return ".3 .1 .3 .7 .7 .7"
        if b.endswith(("campfire", "bed")):
            return "0 0 0 1 .5 1"
        if b in ("short_grass", "fern", "dandelion", "poppy", "azure_bluet", "oxeye_daisy", "cornflower", "allium", "lily_of_the_valley", "tall_grass", "large_fern", "sweet_berry_bush", "torch", "end_rod", "lightning_rod", "dead_bush", "seagrass", "firefly_bush", "bush", "wildflowers", "sugar_cane",
                 "pink_tulip", "orange_tulip", "red_tulip", "white_tulip", "blue_orchid", "ladder", "vine", "bell", "candle", "sea_pickle", "cave_vines", "cave_vines_plant", "hanging_roots", "glow_lichen", "small_dripleaf", "big_dripleaf_stem", "pointed_dripstone", "rose_bush", "lilac", "peony", "wheat", "carrots", "potatoes", "beetroots") or b.startswith("potted_") or "amethyst_" in b and b != "amethyst_block" or b.endswith(("_banner", "_door", "_sign", "_rod", "_torch", "_button", "_sapling")):
            return ".34 0 .34 .66 .8 .66"
        if b == "water":
            return "0 0 0 1 .88 1" if p.get("level", "0") == "0" else "0 0 0 1 1 1"
        return "0 0 0 1 1 1"


def look(c, out, *views, size="800x450", hour=15.5):
    """views: 'x,y,z,yaw,pitch[,fov][@hour]'"""
    L = Looks()
    with tempfile.TemporaryDirectory() as tmp:
        with open(os.path.join(tmp, "b.vox"), "wb") as f:
            f.write(struct.pack("<6i", 2 * R + 1, HIGH - LOW + 1, 2 * R + 1, -R, LOW, -R))
            f.write(c.g.transpose(0, 2, 1).astype("<u2").tobytes())
        with open(os.path.join(tmp, "b.txt"), "w") as f:
            for n in c.names:
                t, s, e, b = L.of(n)
                f.write(f"{n}|{' '.join('%.3f' % v for v in t)}|{' '.join('%.3f' % v for v in s)}|{e}|{b}\n")
        java = os.path.join(os.environ["JAVA_HOME"], "bin", "java") if os.environ.get("JAVA_HOME") else "java"
        subprocess.run([java, "-Djava.awt.headless=true", "-Djava.util.concurrent.ForkJoinPool.common.parallelism=5", os.path.join(HERE, "Look.java"), os.path.join(tmp, "b.vox"), os.path.join(tmp, "b.txt"), out, size, str(hour), *views], check=True)
