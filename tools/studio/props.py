"""Land, trees, water, the village, goats and baskets: everything that stands around while a dragon has its picture taken."""
from stage import *                                      # noqa: F401,F403
from stage import HERE, ROOT

HAVEN = os.path.join(HERE, "haven.csv.gz")
PAINT = {
    "dirt": "#7a5a3c", "grass_block": "#77a848", "coarse_dirt": "#6e5037", "spruce_planks": "#8a6238", "spruce_log": "#4a3420", "spruce_slab": "#86602f", "spruce_fence": "#6a4c2c",
    "podzol": "#6f4d28", "stone_bricks": "#8b8984", "dark_oak_stairs": "#4d3422", "stripped_spruce_log": "#a07c4c", "mossy_stone_bricks": "#77805f", "cobblestone": "#7f7d7a",
    "cracked_stone_bricks": "#7f7d78", "hay_block": "#cfa52c", "dirt_path": "#a98d58", "gravel": "#8a8480", "sand": "#dccfa0", "spruce_stairs": "#86602f", "lantern": "#ffc46a", "campfire": "#ff8a30",
    "gold_block": "#f7c93d", "clay": "#a0a6b2", "stone_brick_wall": "#85837e", "dark_oak_planks": "#4d3422", "iron_bars": "#8c8c90", "yellow_wool": "#f2c433", "stone_brick_slab": "#8b8984",
    "red_wool": "#b3312c", "pink_wool": "#ee9cb8", "orange_wool": "#ee7a1f", "lime_wool": "#78c02a", "light_blue_wool": "#49b4dd", "green_wool": "#5a7a24", "cyan_wool": "#1a8a92", "blue_wool": "#3a46a8",
    "feeding_trough": "#8a6238", "chiseled_stone_bricks": "#908e88", "ladder": "#9a7440", "glass_pane": "#ffd898", "gale_ring": "#a9f0ff", "roost": "#a5834c", "diamond_block": "#6ceadf", "lily_pad": "#2f7a35",
    "dragon_egg": "#6a5acd", "dark_oak_log": "#3b2817", "fish_trap": "#8a6238", "target": "#e8d8d0", "chest": "#8f6424", "updraft_vent": "#b9c4cc", "dark_oak_fence": "#4d3422", "smithing_table": "#3a3d4a",
    "grindstone": "#8c8c90", "blast_furnace": "#5a5a5e", "bell": "#f2c040", "barrel": "#7a5a33", "anvil": "#454549",
    # the rest: the average colour of each block in the game
    "acacia_fence": "#c1612f", "allium": "#ad99c5", "amethyst_block": "#9370cc", "andesite": "#959596", "azalea": "#7aa03a", "azure_bluet": "#b8d891", "basalt": "#525158",
    "birch_door": "#e8e0c6", "birch_planks": "#cdbc89", "birch_trapdoor": "#dbd0b0", "blackstone": "#322930", "blue_bed": "#3339b5", "blue_carpet": "#3339b5", "bone_block": "#efe9d6",
    "bookshelf": "#876a3e", "bricks": "#aa6958", "brown_bed": "#854f28", "brown_carpet": "#854f28", "brown_wool": "#854f28", "bush": "#77a844", "cake": "#d7a78b",
    "calcite": "#e4e2dc", "candle": "#f1d7b1", "cartography_table": "#766248", "cherry_leaves": "#f2bcd0", "cherry_log": "#412534", "cherry_planks": "#edc8c3", "cherry_slab": "#edc8c3",
    "cobbled_deepslate": "#56565a", "cobblestone_slab": "#8c8c8c", "cobblestone_stairs": "#8c8c8c", "composter": "#844f1e", "copper_trapdoor": "#cb775c", "cornflower": "#5387a6", "crafting_table": "#937341",
    "cut_copper": "#cc785e", "cut_sandstone": "#e5dcb4", "cyan_bed": "#0fa1ab", "dandelion": "#a8c727", "dark_oak_door": "#5c3c19", "dark_oak_slab": "#513214", "dark_oak_trapdoor": "#5b3917",
    "dark_prismarine": "#376a56", "decorated_pot": "#a5553c", "deepslate_tiles": "#3f3f3f", "diorite_wall": "#cdcccd", "exposed_cut_copper": "#a78671", "fern": "#6f9f48", "flowering_azalea": "#7e814f",
    "flowering_azalea_leaves": "#717f40", "furnace": "#848484", "green_bed": "#628119", "green_carpet": "#628119", "iron_chain": "#394156", "lava": "#ff8a2a", "lava_cauldron": "#5b5b60",
    "lectern": "#ba965f", "light_blue_bed": "#48bce6", "light_gray_wool": "#9b9b94", "lightning_rod": "#d17d61", "loom": "#a66f4b", "magma_block": "#c4501f", "mangrove_planks": "#883831",
    "mangrove_trapdoor": "#81302b", "melon": "#83ab1a", "moss_block": "#6d8a34", "moss_carpet": "#657f2e", "mossy_cobblestone": "#7a8467", "mud": "#454145", "muddy_mangrove_roots": "#4f4336",
    "netherrack": "#722727", "orange_bed": "#fe821f", "orange_carpet": "#fe821f", "orange_stained_glass_pane": "#dd873c", "oxeye_daisy": "#c2d7a1", "packed_ice": "#aac8ff", "pink_petals": "#fcd2ea",
    "polished_andesite": "#919393", "polished_andesite_slab": "#919393", "polished_basalt": "#626266", "polished_blackstone": "#3d3742", "polished_blackstone_bricks": "#38313a", "polished_blackstone_slab": "#3d3742", "polished_blackstone_wall": "#3d3742",
    "poppy": "#964624", "potted_azalea_bush": "#6d8a2f", "prismarine": "#6faf9e", "prismarine_bricks": "#70b8ab", "pumpkin": "#e37f0f", "red_bed": "#bb231e", "red_stained_glass_pane": "#aa2f2f",
    "rooted_dirt": "#a37150", "sandstone": "#e4d9b0", "sea_lantern": "#bed6ce", "short_grass": "#7fb045", "shroomlight": "#fba159", "smoker": "#746653", "smooth_basalt": "#515158",
    "smooth_sandstone": "#ebe3c0", "snow": "#ecfdfd", "snow_block": "#f4fbff", "soul_lantern": "#4c6f82", "spruce_door": "#7b5a32", "spruce_leaves": "#4f7d4c", "spruce_trapdoor": "#785932",
    "stone": "#8b8a88", "stripped_dark_oak_log": "#564127", "stripped_spruce_wood": "#856536", "sweet_berry_bush": "#4e5a38", "tuff": "#7c7d74", "warped_planks": "#2c7a73", "water": "#2a6fa8",
    "waxed_copper_block": "#cd795d", "waxed_cut_copper": "#cc785e", "waxed_cut_copper_slab": "#cc785e", "waxed_exposed_copper": "#ae8a74", "weathered_cut_copper": "#799e77", "white_bed": "#f3f5f5", "white_stained_glass_pane": "#f4f4f4",
    "white_wool": "#f3f5f5", "yellow_bed": "#ffcf3c", "yellow_stained_glass_pane": "#e9e93d"}
SHINES = {"lantern": 2.2, "campfire": 1.6, "gale_ring": 0.35, "glass_pane": 0.9, "lava": 3.0, "magma_block": 0.5, "shroomlight": 2.2, "sea_lantern": 1.2, "soul_lantern": 1.4, "candle": 1.2}
PLANTS = {"short_grass", "fern", "bush", "dandelion", "oxeye_daisy", "cornflower", "azure_bluet", "poppy", "allium", "sweet_berry_bush"}
WALK = ("grass_block", "podzol", "dirt_path")


def water_mat(color="#1f5f8f", rough=0.06):
    m = bpy.data.materials.new("water")
    m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*rgb(color), 1)
    b.inputs["Roughness"].default_value = rough
    b.inputs["Specular IOR Level"].default_value = 0.8
    return m


def haven(at=(0, 0, 0), heading=0, lit=1.0):
    """The village, block for block as the mod's own builder puts it up: only what can be seen, and which of its faces can."""
    import gzip
    order = [5, 4, 2, 3, 1, 0]                             # the game's down, up, north, south, west, east among FACES
    lo, hi, col, glow, keep, wet, lights = [], [], [], [], [], [], []
    leaf = np.random.default_rng(4)
    for line in gzip.open(HAVEN, "rt"):
        x, y, z, name, _, hidden, bs = line.rstrip("\n").split(",", 6)
        x, y, z, hidden = int(x), int(y), int(z), int(hidden)
        n = name.split("[")[0].split(":")[-1]
        if n == "goat_basket":
            team = ("gold", "blue", "orange", "pink")[int(name.split("team=")[1][0])]
            basket(team, (x + 0.5, -z - 0.5, y))
        if n in ("goat_basket", "gale_ring", "light"):
            continue
        if n == "water":
            wet.append((x, y, z))
            continue
        if n in ("lantern", "campfire", "lava", "shroomlight"):
            lights.append((x + 0.5, -(z + 0.5), y + 0.4))
        base = np.array(rgb(PAINT.get(n, "#888888")))
        shine = SHINES.get("glass_pane" if n.endswith("glass_pane") else n, 0) * lit
        if n.endswith("_leaves"):
            base = base * leaf.uniform(0.82, 1.14)
        cut = [f for d, f in enumerate(order) if hidden >> d & 1]
        for b in filter(None, bs.split(";")):
            a = [float(v) for v in b.split()]
            if n in PLANTS:                                # a tuft, not a box
                a = [0.28, 0, 0.28, 0.72, 0.55 * a[4], 0.72]
            lo.append((x + a[0], -(z + a[5]), y + a[1]))
            hi.append((x + a[3], -(z + a[2]), y + a[4]))
            for f in range(6):
                keep.append(f not in cut)
                col.append(rgb(PAINT["dirt"]) if n in WALK and f != 4 else tuple(base))
                glow.append(shine)
    keep = np.array(keep)
    ob = quads("haven", boxes(lo, hi)[keep], col=np.array(col)[keep], glow=np.array(glow)[keep], mat=block_mat())
    place(ob, at, (heading, 0, 0))
    w, full = np.array(wet, float), set(wet)
    top = w[[(x, y + 1, z) not in full for x, y, z in wet]]
    top = top[top[:, 1] >= 0]                              # the sea is somebody else's
    if len(top):
        V = boxes(np.stack([top[:, 0], -top[:, 2] - 1, top[:, 1]], 1), np.stack([top[:, 0] + 1, -top[:, 2], top[:, 1] + 0.88], 1))
        place(quads("pond", V, mat=water_mat("#2a6fa8")), at, (heading, 0, 0))
    return ob, lights


def terrain(w, d, height, paint, at=(0, 0, 0), cell=1.0, deep=6, grain=0.12, res=16):
    """height, paint: functions of whole-number grids. Shows only what can be seen. Gives back the heights."""
    x, y = np.meshgrid(np.arange(w), np.arange(d), indexing="ij")
    h = np.round(height(x - w / 2, y - d / 2)).astype(int)
    hp = np.pad(h, 1, constant_values=h.min() - deep)
    V, C = [], []
    top = np.stack([x, y, h], -1).reshape(-1, 3).astype(float)
    ok = h.reshape(-1) > h.min() - 1
    col = np.array([rgb(c) if isinstance(c, str) else c for c in paint(x - w / 2, y - d / 2, h).reshape(-1)])
    q = np.array(FACES[4][1], float)
    q[:, 2] = 0
    V.append(top[ok][:, None] + q[None])
    C.append(col[ok])
    soil, rock = np.array(rgb("#76573b")), np.array(rgb("#7d7b78"))
    for k, ((dx, dy, _), cs) in enumerate(FACES[:4]):
        nb = hp[1 + dx:hp.shape[0] - 1 + dx, 1 + dy:hp.shape[1] - 1 + dy]
        drop = np.clip(h - nb, 0, 40).reshape(-1)
        for s in range(int(drop.max())):
            i = (drop > s) & ok
            b = top[i] - np.array([0, 0, s + 1.0])
            V.append(b[:, None] + np.array(cs, float)[None])
            C.append(col[i] * 0.92 if s == 0 else np.broadcast_to(soil if s < 4 else rock, (i.sum(), 3)))
    V = np.concatenate(V)
    V[..., 0] -= w / 2
    V[..., 1] -= d / 2
    ob = quads("land", V * cell + np.array(at), col=np.concatenate(C), mat=block_mat(grain, res))
    return h


class Blocks:
    """A pile of coloured blocks, put down one by one and turned into one mesh."""

    def __init__(self):
        self.c, self.g = {}, {}

    def put(self, x, y, z, color, glow=0.0):
        self.c[(int(x), int(y), int(z))] = rgb(color)
        if glow:
            self.g[(int(x), int(y), int(z))] = glow

    def build(self, at=(0, 0, 0), cell=1.0, name="blocks", grain=0.14, thin=False):
        V, C, L = [], [], []
        for (x, y, z), c in self.c.items():
            for (dx, dy, dz), cs in FACES:
                if (x + dx, y + dy, z + dz) not in self.c:
                    V.append([(x + a, y + b, z + e) for a, b, e in cs])
                    C.append(c)
                    L.append(self.g.get((x, y, z), 0))
        return quads(name, np.array(V, float) * cell + np.array(at), col=np.array(C), glow=np.array(L), mat=block_mat(grain))


def spruce(b, x, y, z, h, r, leaf=("#2f5a3a", "#3a6b42", "#27503a"), trunk="#4a3420"):
    for k in range(h):
        b.put(x, y, z + k, trunk)
    for k in range(3, h + 2):
        u = (h + 2 - k) / (h - 1)
        rad = 0 if k > h else (1.2 + 2.6 * u) * (1.0 if k % 2 == 0 else 0.62)
        for dx in range(-4, 5):
            for dy in range(-4, 5):
                if dx * dx + dy * dy <= rad * rad + 0.3 and (dx or dy or k >= h) and r.random() < 0.95:
                    b.put(x + dx, y + dy, z + k, leaf[r.integers(len(leaf))])


def blossom(b, x, y, z, h, r, leaf=("#f4a9c4", "#f8c3d6", "#e98fb2"), trunk="#4b2f3a"):
    for k in range(h):
        b.put(x + (k > h * 0.6), y, z + k, trunk)
    for cx, cy, cz, rad in ((1, 0, h, 3.6), (3, 1, h - 1, 2.6), (-2, -1, h, 2.8)):
        for dx in range(-4, 5):
            for dy in range(-4, 5):
                for dz in range(-2, 4):
                    if dx * dx + dy * dy + dz * dz * 1.8 < rad * rad * (0.75 + r.random() * 0.4):
                        b.put(x + cx + dx, y + cy + dy, z + cz + dz, leaf[r.integers(len(leaf))])


def goat(at=(0, 0, 0), heading=0, size=1.0, coat="#eee6d8", parent=None, legs=0, tilt=0):
    """Not everybody's best side."""
    horn, hoof, eye = "#8a7a66", "#5c4a3c", "#2a2230"
    px = [((-4.5, -8, 7), (4.5, 6, 16), coat), ((-5, 3, 8), (5, 9, 19), coat), ((-2.5, 8, 15), (2.5, 14, 23), coat), ((-2, 13, 14), (2, 17, 19.5), coat), ((-0.6, 13, 10), (0.6, 15.5, 14), "#d8ccb8"),
          ((-2.4, 9, 23), (-0.6, 11, 29), horn), ((0.6, 9, 23), (2.4, 11, 29), horn), ((-5, 9.5, 20), (-2.4, 11, 21.6), coat), ((2.4, 9.5, 20), (5, 11, 21.6), coat),
          ((-2.7, 11.6, 19), (-2.4, 13, 20.6), eye), ((2.4, 11.6, 19), (2.7, 13, 20.6), eye), ((-1, -10, 13), (1, -8, 16), coat)]
    for x in (-3, 3):
        for y, s in ((6, 1), (-6, -1)):
            px += [((x - 1.5, y - 1.5 + s * legs, 1.5), (x + 1.5, y + 1.5 + s * legs, 9), coat), ((x - 1.6, y - 1.6 + s * legs * 1.6, 0), (x + 1.6, y + 1.6 + s * legs * 1.6, 1.6), hoof)]
    lo, hi = np.array([p[0] for p in px]), np.array([p[1] for p in px])
    ob = quads("goat", boxes(lo, hi) * 0.0625 * size, col=np.repeat([rgb(p[2]) for p in px], 6, 0), mat=block_mat(0.08), parent=parent)
    from mathutils import Euler, Matrix, Vector
    m = Matrix.Translation(Vector(at)) @ Euler((math.radians(tilt), 0, math.radians(heading))).to_matrix().to_4x4()
    if parent:
        ob.matrix_parent_inverse = Matrix()
        ob.matrix_basis = m
    else:
        ob.matrix_world = m
    return ob


def basket(team="gold", at=(0, 0, 0), size=1.0):
    """The block model the game uses, textures and all."""
    A = os.path.join(P.ROOT, "models", "block", "goat_basket.json")
    j = json.load(open(A))
    t = lambda n: pixels(os.path.join(P.ROOT, "textures", "block", n + ".png"))
    straw = np.ones((16, 16, 4), np.float32)
    straw[..., :3] = np.array([0.80, 0.63, 0.16]) * (0.85 + 0.3 * np.random.default_rng(1).random((16, 16, 1)))
    pics = {"#weave": t("goat_basket"), "#rim": t("goat_basket_rim"), "#cloth": t("goat_basket_" + team), "#straw": straw}
    side = {"east": 0, "west": 1, "south": 3, "north": 2, "up": 4, "down": 5}
    for key, pic in pics.items():
        V, U = [], []
        for e in j["elements"]:
            a, b = e["from"], e["to"]
            f6 = boxes([(a[0], -b[2], a[1])], [(b[0], -a[2], b[1])])
            for f, d in e["faces"].items():
                if d["texture"] == key:
                    u0, v0, u1, v1 = (v / 16 for v in d["uv"])
                    V.append(f6[side[f]])
                    U.append([(u0, 1 - v1), (u1, 1 - v1), (u1, 1 - v0), (u0, 1 - v0)])
        if V:
            quads("basket", (np.array(V) - np.array([8, -8, 0])) / 16 * size + np.array(at), np.array(U), mat=skin("basket" + key + team, pic))


def ball(at=(0, 0, 0), turn=(20, 30, 10), size=0.42):
    """The woolly ball, from the model the game uses."""
    from mathutils import Euler, Matrix, Vector
    j = json.load(open(os.path.join(P.ROOT, "models", "item", "woolly_ball.json")))
    side, V, U = {"east": 0, "west": 1, "south": 3, "north": 2, "up": 4, "down": 5}, [], []
    for e in j["elements"]:
        a, b = e["from"], e["to"]
        f6 = boxes([(a[0], -b[2], a[1])], [(b[0], -a[2], b[1])])
        for f, d in e["faces"].items():
            u0, v0, u1, v1 = (v / 16 for v in d["uv"])
            V.append(f6[side[f]])
            U.append([(u0, 1 - v1), (u1, 1 - v1), (u1, 1 - v0), (u0, 1 - v0)])
    ob = quads("ball", (np.array(V) - np.array([8, -8, 8])) / 10 * size, np.array(U), mat=skin("ball", pixels(os.path.join(P.ROOT, "textures", "item", "woolly_ball.png"))))
    ob.matrix_world = Matrix.Translation(Vector(at)) @ Euler([math.radians(v) for v in turn]).to_matrix().to_4x4()
    return ob


PAPER = ("#ffb347", "#ffb347", "#ffc46b", "#ff9a4d", "#ffd98a", "#ff8c6b", "#f7a8c4", "#9fd8ff")


def lanterns(where, seed=1, size=1.0, bright=5.0):
    """where: [(x, y, z, how far it has been knocked over in degrees, towards where, which paper)]. The shape SkyLanternRenderer draws, all in one mesh."""
    from mathutils import Euler, Vector
    r, rings = np.random.default_rng(seed), ((0, 0.27), (0.78, 0.41), (1.0, 0.30))
    V, U, C = [], [], []
    for x, y, z, tilt, way, paper in where:
        turn = Euler((math.radians(tilt), 0, math.radians(way))).to_matrix() @ Euler((0, 0, r.uniform(0, 6.28))).to_matrix()
        put = lambda q: [tuple(np.array(turn @ Vector(p)) * size + np.array([x, y, z])) for p in q]
        for sx, sy in ((1, 0), (0, 1), (-1, 0), (0, -1)):
            ax, ay = -sy, sx
            for (h0, w0), (h1, w1) in zip(rings, rings[1:]):
                V.append(put([(sx * w0 - ax * w0, sy * w0 - ay * w0, h0), (sx * w0 + ax * w0, sy * w0 + ay * w0, h0), (sx * w1 + ax * w1, sy * w1 + ay * w1, h1), (sx * w1 - ax * w1, sy * w1 - ay * w1, h1)]))
                U.append([(0, h0), (0.5, h0), (0.5, h1), (0, h1)])
        w = rings[2][1]
        V.append(put([(-w, -w, 1), (w, -w, 1), (w, w, 1), (-w, w, 1)]))
        U.append([(0.5, 0.5), (1, 0.5), (1, 1), (0.5, 1)])
        C += [rgb(PAPER[paper % len(PAPER)])] * 9
    m = bpy.data.materials.new("paper")
    m.use_nodes = True
    nt, L = m.node_tree, m.node_tree.links.new
    nt.nodes.clear()
    out, em = node(nt, "ShaderNodeOutputMaterial"), node(nt, "ShaderNodeEmission")
    t = node(nt, "ShaderNodeTexImage", interpolation="Closest", image=picture("paper", pixels(os.path.join(P.ROOT, "textures", "entity", "sky_lantern.png"))))
    c, mul = node(nt, "ShaderNodeAttribute", attribute_name="col"), node(nt, "ShaderNodeMix", data_type="RGBA", blend_type="MULTIPLY")
    mul.inputs[0].default_value = 1
    L(t.outputs["Color"], mul.inputs[6]); L(c.outputs["Color"], mul.inputs[7]); L(mul.outputs[2], em.inputs["Color"]); L(em.outputs[0], out.inputs["Surface"])
    em.inputs["Strength"].default_value = bright
    return quads("lanterns", np.array(V), np.array(U), col=np.array(C), mat=m)


def rain(n, box, keep, seed=3, fall=0.7, width=0.012, bright=0.5, color="#a9c4ff", look=(0, 1, 0)):
    """Strings of rain in a box ((x0, y0, z0), (x1, y1, z1)). keep(x, y, z) is False wherever something is in the way."""
    r = np.random.default_rng(seed)
    lo, hi = np.array(box[0], float), np.array(box[1], float)
    p = lo + r.random((n, 3)) * (hi - lo)
    p = p[[bool(keep(*q)) for q in p]]
    ln, across = fall * r.uniform(0.5, 1.3, len(p)), np.cross(np.array(look, float), (0, 0, 1)) * width / 2
    slant = np.array([0.05, 0.0, 1.0])
    V = np.stack([p - across, p + across, p + across + slant * ln[:, None], p - across + slant * ln[:, None]], 1)
    m = bpy.data.materials.new("rain")
    m.use_nodes = True
    nt, L = m.node_tree, m.node_tree.links.new
    nt.nodes.clear()
    out, em, clear, mix = node(nt, "ShaderNodeOutputMaterial"), node(nt, "ShaderNodeEmission"), node(nt, "ShaderNodeBsdfTransparent"), node(nt, "ShaderNodeMixShader")
    em.inputs["Color"].default_value, em.inputs["Strength"].default_value, mix.inputs[0].default_value = (*rgb(color), 1), bright, 0.45
    L(clear.outputs[0], mix.inputs[1]); L(em.outputs[0], mix.inputs[2]); L(mix.outputs[0], out.inputs["Surface"])
    ob = quads("rain", V, mat=m)
    ob.visible_diffuse = ob.visible_shadow = False
    return ob


def campfire(at=(0, 0, 0), seed=2, cell=1 / 16):
    """Four logs and something to look at."""
    r, b = np.random.default_rng(seed), Blocks()
    bark = ("#5a4028", "#6b4c30", "#4a331f")
    for i in range(-8, 8):
        for w in range(4):
            for h in range(4):
                for k in (-7, 3):
                    b.put(i, k + w, h, bark[(i + w) % 3])
                    b.put(k + w, i, 3 + h, bark[(i + h) % 3])
    for x in range(-5, 5):
        for y in range(-5, 5):
            b.put(x, y, 1, "#ff6a1c" if r.random() < 0.6 else "#3a2a20", 0.7 if r.random() < 0.6 else 0)
            top = 15 - 2.1 * math.hypot(x + 0.5, y + 0.5) + r.uniform(-4, 3)
            for z in range(7, int(7 + top)):
                k = (z - 7) / 15
                b.put(x, y, z, "#fff0b0" if k < 0.25 else "#ffc04a" if k < 0.55 else "#ff7a26", 1.6 - k)
    return b.build(at=at, cell=cell, grain=0.05)
