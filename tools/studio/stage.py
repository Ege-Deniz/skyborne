"""
The studio: puts the mod's own models in front of a camera. Runs inside Blender.

    blender -b -P tools/studio/shots.py -- <shot> ...

Dragons, riders and the flock are read from the same files the game loads, posed with the game's animations. What isn't in
those files is the light. The house rule is one sun per picture, low and behind, so that it comes through the wings.
"""
import bpy, json, math, os, sys, types
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..", "..")
for n in ("PIL",):                                       # Blender's Python hasn't got it, and only the previews need it
    if n not in sys.modules:
        m = types.ModuleType(n)
        m.Image = m.ImageDraw = m.ImageFont = None
        sys.modules[n] = m
sys.path[:0] = [os.path.join(ROOT, "tools"), HERE]
import preview_dragons as P                              # noqa: E402
import gen_font_glyphs as G                              # noqa: E402

TEX = os.path.join(P.ROOT, "textures", "entity")
PX = 1.75 / 16                                           # a grown dragon: blocks to a model pixel, before the species' own size
SPECIES = {  # size, seat height, seat depth
    "nightglide": (1.0, 17.4, -1.2), "cinderhorn": (1.25, 22.6, -1.0), "tidewyrm": (1.1, 17.0, -1.2), "rimeback": (1.05, 21.2, -1.0), "twinstorm": (1.0, 17.2, -0.6),
    "thornquill": (0.9, 16.4, -0.4), "duneskate": (1.1, 12.0, -1.0), "mirehood": (1.15, 14.4, -0.6), "lumenmoth": (0.95, 17.4, 0.2)}


def rgb(h):
    """'#rrggbb' as linear light."""
    c = [int(h[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    return tuple(v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in c)


def to_b(v):
    """game (x, y up, z) to Blender (x, y, z up). What faces north in the game faces +y here."""
    v = np.asarray(v, float)
    return np.stack([v[..., 0], -v[..., 2], v[..., 1]], -1)


# ------------------------------------------------------------------ meshes

def quads(name, V, uv=None, col=None, thin=None, glow=None, mat=None, parent=None):
    """V: (n, 4, 3) in Blender space."""
    V = np.asarray(V, np.float32)
    n = len(V)
    me = bpy.data.meshes.new(name)
    me.vertices.add(n * 4)
    me.vertices.foreach_set("co", V.reshape(-1))
    me.loops.add(n * 4)
    me.loops.foreach_set("vertex_index", np.arange(n * 4, dtype=np.int32))
    me.polygons.add(n)
    me.polygons.foreach_set("loop_start", np.arange(0, n * 4, 4, dtype=np.int32))
    if uv is not None:
        me.uv_layers.new(name="uv").data.foreach_set("uv", np.asarray(uv, np.float32).reshape(-1))
    if col is not None:
        a = me.color_attributes.new("col", "FLOAT_COLOR", "CORNER")
        a.data.foreach_set("color", np.repeat(np.concatenate([np.asarray(col, np.float32), np.ones((n, 1), np.float32)], 1), 4, 0).reshape(-1))
    for key, val in (("thin", thin), ("glow", glow)):
        if val is not None:
            a = me.attributes.new(key, "FLOAT", "FACE")
            a.data.foreach_set("value", np.asarray(val, np.float32))
    me.update(calc_edges=True)
    ob = bpy.data.objects.new(name, me)
    bpy.context.scene.collection.objects.link(ob)
    if mat:
        me.materials.append(mat)
    if parent:
        ob.parent = parent
    return ob


_px = {}


def pixels(path):
    if path not in _px:
        im = bpy.data.images.load(path)
        a = np.empty(im.size[0] * im.size[1] * 4, np.float32)
        im.pixels.foreach_get(a)
        _px[path] = a.reshape(im.size[1], im.size[0], 4)[::-1].copy()
        bpy.data.images.remove(im)
    return _px[path]


def picture(name, a):
    im = bpy.data.images.new(name, a.shape[1], a.shape[0], alpha=True)
    im.alpha_mode = "CHANNEL_PACKED"
    im.pixels.foreach_set(a[::-1].astype(np.float32).reshape(-1))
    im.pack()
    return im


def node(nt, kind, **kw):
    n = nt.nodes.new(kind)
    for k, v in kw.items():
        setattr(n, k, v)
    return n


def skin(name, tex, glow=None, shine=4.0, through=0.65, tint=None):
    """Painted hide: matt, but light comes through whatever is thin. Glowing pixels glow."""
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.clear()
    L = nt.links.new
    out, clear, cut = node(nt, "ShaderNodeOutputMaterial"), node(nt, "ShaderNodeBsdfTransparent"), node(nt, "ShaderNodeMixShader")
    t = node(nt, "ShaderNodeTexImage", interpolation="Closest", image=picture(name, tex))
    color = t.outputs["Color"]
    if tint:
        c, mul = node(nt, "ShaderNodeAttribute", attribute_name="col"), node(nt, "ShaderNodeMix", data_type="RGBA", blend_type="MULTIPLY")
        mul.inputs[0].default_value = 1
        L(color, mul.inputs[6]); L(c.outputs["Color"], mul.inputs[7])
        color = mul.outputs[2]
    body, web, thin, both = node(nt, "ShaderNodeBsdfPrincipled"), node(nt, "ShaderNodeBsdfTranslucent"), node(nt, "ShaderNodeAttribute", attribute_name="thin"), node(nt, "ShaderNodeMixShader")
    body.inputs["Roughness"].default_value = 0.72
    body.inputs["Specular IOR Level"].default_value = 0.35
    L(color, body.inputs["Base Color"])
    warm = node(nt, "ShaderNodeHueSaturation")
    warm.inputs["Saturation"].default_value, warm.inputs["Value"].default_value = 1.25, 2.6
    L(color, warm.inputs["Color"]); L(warm.outputs[0], web.inputs["Color"])
    amt = node(nt, "ShaderNodeMath", operation="MULTIPLY")
    amt.inputs[1].default_value = through
    L(thin.outputs["Fac"], amt.inputs[0]); L(amt.outputs[0], both.inputs[0]); L(body.outputs[0], both.inputs[1]); L(web.outputs[0], both.inputs[2])
    last = both.outputs[0]
    if glow is not None:
        g, em, mg = node(nt, "ShaderNodeTexImage", interpolation="Closest", image=picture(name + "_glow", glow)), node(nt, "ShaderNodeEmission"), node(nt, "ShaderNodeMixShader")
        em.inputs["Strength"].default_value = shine
        L(g.outputs["Color"], em.inputs["Color"]); L(g.outputs["Alpha"], mg.inputs[0]); L(last, mg.inputs[1]); L(em.outputs[0], mg.inputs[2])
        last = mg.outputs[0]
    hard = node(nt, "ShaderNodeMath", operation="GREATER_THAN")
    hard.inputs[1].default_value = 0.5
    L(t.outputs["Alpha"], hard.inputs[0]); L(hard.outputs[0], cut.inputs[0]); L(clear.outputs[0], cut.inputs[1]); L(last, cut.inputs[2]); L(cut.outputs[0], out.inputs["Surface"])
    return m


_block = {}


def block_mat(grain=0.12, res=16, name="block", glow=0.0):
    """Coloured blocks with sixteen little squares to a side, like everything else in that world."""
    key = (grain, res, name, glow)
    if key in _block:
        return _block[key]
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    b, L = nt.nodes["Principled BSDF"], nt.links.new
    b.inputs["Roughness"].default_value = 0.85
    b.inputs["Specular IOR Level"].default_value = 0.2
    c, geo, tc = node(nt, "ShaderNodeAttribute", attribute_name="col"), node(nt, "ShaderNodeNewGeometry"), node(nt, "ShaderNodeTexCoord")
    back, mul, flo, rnd = node(nt, "ShaderNodeVectorMath", operation="MULTIPLY_ADD"), node(nt, "ShaderNodeVectorMath", operation="SCALE"), node(nt, "ShaderNodeVectorMath", operation="FLOOR"), node(nt, "ShaderNodeTexWhiteNoise")
    back.inputs[1].default_value = (-0.01,) * 3
    L(tc.outputs["Normal"], back.inputs[0]); L(tc.outputs["Object"], back.inputs[2]); L(back.outputs[0], mul.inputs[0])
    mul.inputs["Scale"].default_value = res
    L(mul.outputs[0], flo.inputs[0]); L(flo.outputs[0], rnd.inputs[0])
    hsv, rng = node(nt, "ShaderNodeHueSaturation"), node(nt, "ShaderNodeMapRange")
    rng.inputs[3].default_value, rng.inputs[4].default_value = 1 - grain, 1 + grain
    L(rnd.outputs[0], rng.inputs[0]); L(rng.outputs[0], hsv.inputs["Value"]); L(c.outputs["Color"], hsv.inputs["Color"]); L(hsv.outputs[0], b.inputs["Base Color"])
    g, k = node(nt, "ShaderNodeAttribute", attribute_name="glow"), node(nt, "ShaderNodeMath", operation="MULTIPLY")
    k.inputs[1].default_value = 6.0
    L(g.outputs["Fac"], k.inputs[0]); L(k.outputs[0], b.inputs["Emission Strength"]); L(hsv.outputs[0], b.inputs["Emission Color"])
    _block[key] = m
    return m


FACES = [((1, 0, 0), [(1, 0, 0), (1, 1, 0), (1, 1, 1), (1, 0, 1)]), ((-1, 0, 0), [(0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)]),
         ((0, 1, 0), [(1, 1, 0), (0, 1, 0), (0, 1, 1), (1, 1, 1)]), ((0, -1, 0), [(0, 0, 0), (1, 0, 0), (1, 0, 1), (0, 0, 1)]),
         ((0, 0, 1), [(0, 0, 1), (1, 0, 1), (1, 1, 1), (0, 1, 1)]), ((0, 0, -1), [(0, 1, 0), (1, 1, 0), (1, 0, 0), (0, 0, 0)])]


def boxes(lo, hi):
    """Corner pairs to faces: (n*6, 4, 3)."""
    lo, hi = np.asarray(lo, np.float32), np.asarray(hi, np.float32)
    out = np.empty((len(lo), 6, 4, 3), np.float32)
    for f, (_, cs) in enumerate(FACES):
        for i, c in enumerate(cs):
            out[:, f, i] = np.where(np.array(c, bool), hi, lo)
    return out.reshape(-1, 4, 3)


def grid_faces(on):
    """The skin of a solid grid of cells: (faces in cell units, index of the cell each belongs to)."""
    pad = np.pad(on, 1)
    V, own = [], []
    for (dx, dy, dz), cs in FACES:
        near = pad[1 + dx:pad.shape[0] - 1 + dx, 1 + dy:pad.shape[1] - 1 + dy, 1 + dz:pad.shape[2] - 1 + dz]
        idx = np.argwhere(on & ~near)
        V.append(idx[:, None, :] + np.array(cs)[None])
        own.append(idx)
    return np.concatenate(V).astype(np.float32), np.concatenate(own)


# ------------------------------------------------------------------ the cast

_geo = {}


def model(name):
    if name not in _geo:
        e = os.path.join(P.ROOT, "geckolib")
        _geo[name] = (json.load(open(os.path.join(e, "models", "entity", f"{name}.geo.json")))["minecraft:geometry"][0],
                      {k.split(".")[-1]: v for k, v in json.load(open(os.path.join(e, "animations", "entity", f"{name}.animation.json")))["animations"].items()})
    return _geo[name]


FLOCKS = []
CAST = []                                                # everybody in the picture, in the order they came on, so a film can move them


def reshape(ob, V):
    """The same model, held differently."""
    ob.data.vertices.foreach_set("co", np.asarray(V, np.float32).reshape(-1))
    ob.data.update()


def act(c, layers=None, tweak=None, at=None, turn=None, turns=None, lean=None):
    """Moves somebody who is already on stage. Only what is named changes."""
    if c["kind"] == "person":
        c["turns"], c["lean"] = {**c["turns"], **(turns or {})}, c["lean"] if lean is None else lean
        reshape(c["mesh"], person_shape(c["who"], c["turns"], c["size"], c["lean"], c["hips"])[0])
        return
    if layers is not None or tweak is not None:
        c["layers"], c["tweak"] = layers or c["layers"], {**(c["tweak"] or {}), **(tweak or {})}
        a = pose(model(c["name"])[1], c["layers"], c["tweak"])
        reshape(c["mesh"], shape(c["name"], a, c["k"], c["hide"])[0])
        c["root"]["anim"] = json.dumps(a)
    if at is not None or turn is not None:
        c["at"], c["turn"] = c["at"] if at is None else tuple(at), c["turn"] if turn is None else tuple(turn)
        place(c["root"], c["at"], c["turn"])


def pose(anims, layers, tweak=None):
    """
    One still frame out of several animations laid over each other: [(name, seconds, how much)], plus turns by hand: bone ->
    (x, y, z) or (x, y, z, size). A name that starts with "=" takes over the bones it moves instead of adding to them.
    """
    out = {}
    mine = {b for n, _, _ in layers if n[0] == "=" for b in anims[n[1:]]["bones"]}
    names = {b for n, _, _ in layers for b in anims[n.lstrip("=")]["bones"]} | set(tweak or {})
    for b in names:
        rot, pos, sc = np.zeros(3), np.zeros(3), np.ones(3)
        for n, t, k in layers:
            if b in mine and n[0] != "=":
                continue
            a = anims[n.lstrip("=")]
            ln = a.get("animation_length", 1)
            ch = a["bones"].get(b, {})
            at = t % ln if a.get("loop", True) is True else min(t, ln)
            for key, v in (("rotation", rot), ("position", pos)):
                if ch.get(key) is not None:
                    v += np.array(P.sample(ch[key], at, ln), float) * k
            if ch.get("scale") is not None:
                sc = sc * (1 + (np.array(P.sample(ch["scale"], at, ln), float) - 1) * k)
        if tweak and b in tweak:
            rot += np.array(tweak[b][:3], float)
            sc = sc * (tweak[b][3] if len(tweak[b]) > 3 else 1)
        out[b] = {k: {"0": {"vector": [float(x) for x in v]}} for k, v in (("rotation", rot), ("position", pos), ("scale", sc))}
    return {"loop": True, "animation_length": 1, "bones": out}


def shape(name, anim, scale, hide=("lids",)):
    """(faces, uvs, thin?) of a model in a pose, in Blender space, feet at the origin."""
    geo, _ = model(name)
    tw, th = geo["description"]["texture_width"], geo["description"]["texture_height"]
    mats = P.bone_matrices(geo, anim, 0)
    V, U, T = [], [], []
    for b in geo["bones"]:
        if b["name"] in hide:
            continue
        thin = any(k in b["name"] for k in ("web", "finger", "wing", "forearm", "fin", "ear", "hood", "sail"))
        for c in b.get("cubes", []):
            C = np.eye(4)
            if c.get("rotation"):
                pv = np.array([-c["pivot"][0], c["pivot"][1], c["pivot"][2]])
                C = P.affine(t=pv) @ P.affine(P.mc_rot(c["rotation"])) @ P.affine(t=-pv)
            M = mats[b["name"]] @ C
            A = M[:3, :3] @ P.MIRROR
            flat = thin and min(c["size"]) <= 1.01
            for f, (o, du, dv) in P.face_frames(c).items():
                if f not in c["uv"]:
                    continue
                (u, v), (fw, fh) = c["uv"][f]["uv"], c["uv"][f]["uv_size"]
                o2, a, d = A @ o + M[:3, 3], A @ du, A @ dv
                V.append([o2, o2 + a, o2 + a + d, o2 + d])
                e = 0.02
                x0, x1, y0, y1 = (u + e) / tw, (u + fw - e) / tw, 1 - (v + e) / th, 1 - (v + fh - e) / th
                U.append([(x0, y0), (x1, y0), (x1, y1), (x0, y1)])
                T.append(1.0 if flat else 0.0)
    return to_b(np.array(V)) * scale, np.array(U), np.array(T)


def over(base, top, color=None):
    a = top[..., 3:] * 1.0
    c = top[..., :3] * (np.array(color) if color is not None else 1)
    out = base.copy()
    out[..., :3] = base[..., :3] * (1 - a) + c * a
    out[..., 3:] = np.maximum(base[..., 3:], a)
    return out


def dragon(sid, layers, at=(0, 0, 0), turn=(0, 0, 0), coat=None, wear=("tack", "cloth"), cloth="#d8452e", tweak=None, size=1.0, shine=4.0, through=0.65, hide=("lids",), young=None):
    """
    turn: heading, climb, bank in degrees. Heading 0 looks along +y. Gives back an empty that everything hangs from.
    young: 0 just hatched, 1 nearly grown; small, and mostly head, by the same rule as in the game.
    """
    if young is not None:
        size, tweak = size * (0.32 + 0.6 * young), dict(tweak or {})
        for b in ("head", "head2"):
            if any(x["name"] == b for x in model("dragon_" + sid)[0]["bones"]):
                tweak[b] = (*tweak.get(b, (0, 0, 0))[:3], 1.5 - 0.45 * young)
    root = bpy.data.objects.new(sid, None)
    bpy.context.scene.collection.objects.link(root)
    k = PX * SPECIES[sid][0] * size
    anims = model("dragon_" + sid)[1]
    V, U, T = shape("dragon_" + sid, pose(anims, layers, tweak), k, hide)
    c = f"_{coat}" if coat else ""
    tex = pixels(os.path.join(TEX, f"dragon_{sid}{c}.png"))
    for w in wear:
        tint = [int(cloth[i:i + 2], 16) / 255 for i in (1, 3, 5)] if w == "cloth" else None
        tex = over(tex, pixels(os.path.join(TEX, f"dragon_{sid}_{w}.png")), tint)
    body = quads(sid, V, U, thin=T, parent=root, mat=skin(f"{sid}{c}", tex, pixels(os.path.join(TEX, f"dragon_{sid}{c}_glowmask.png")), shine, through))
    place(root, at, turn)
    root["k"], root["seat_y"], root["seat_z"] = k, SPECIES[sid][1], SPECIES[sid][2]
    root["anim"], root["model"] = json.dumps(pose(anims, layers, tweak)), "dragon_" + sid
    CAST.append(dict(kind="dragon", name="dragon_" + sid, root=root, mesh=body, layers=layers, tweak=tweak, k=k, hide=hide, at=tuple(at), turn=tuple(turn)))
    return root


def spot(d, bone, off=(0, 0, 0)):
    """Where a part of a posed dragon is, to point a camera at. off: this many model pixels further, the way that part is turned (-z is ahead)."""
    from mathutils import Vector
    geo, _ = model(d["model"])
    b = next(b for b in geo["bones"] if b["name"] == bone)
    p = P.bone_matrices(geo, json.loads(d["anim"]), 0)[bone] @ np.array([-b["pivot"][0] + off[0], b["pivot"][1] + off[1], b["pivot"][2] + off[2], 1.0])
    return np.array(d.matrix_world @ Vector(to_b(p[:3]) * d["k"]))


def place(ob, at, turn=(0, 0, 0)):
    from mathutils import Euler, Matrix, Vector
    h, c, b = (math.radians(v) for v in turn)
    ob.matrix_world = Matrix.Translation(Vector(at)) @ Euler((0, 0, h)).to_matrix().to_4x4() @ Euler((c, 0, 0)).to_matrix().to_4x4() @ Euler((0, b, 0)).to_matrix().to_4x4()


def giant(name, layers, scale, at=(0, 0, 0), turn=(0, 0, 0), tweak=None, shine=4.0, hide=("lids",), cracks=0, through=0.65):
    root = bpy.data.objects.new(name, None)
    bpy.context.scene.collection.objects.link(root)
    V, U, T = shape(name, pose(model(name)[1], layers, tweak), scale / 16, hide)
    tex, glow = pixels(os.path.join(TEX, f"{name}.png")), pixels(os.path.join(TEX, f"{name}_glowmask.png"))
    if cracks:
        lit = pixels(os.path.join(TEX, f"{name}_cracks{cracks}.png"))
        tex, glow = over(tex, lit), over(glow, lit)
    body = quads(name, V, U, thin=T, parent=root, mat=skin(name, tex, glow, shine, through))
    place(root, at, turn)
    CAST.append(dict(kind="giant", name=name, root=root, mesh=body, layers=layers, tweak=tweak, k=scale / 16, hide=hide, at=tuple(at), turn=tuple(turn)))
    return root


PARTS = {"head": ((0, 0), (32, 0), 8, 8, 8, (0, 24, 0)), "body": ((16, 16), (16, 32), 8, 12, 4, (0, 24, 0)), "arm_r": ((40, 16), (40, 32), 4, 12, 4, (-5, 22, 0)),
         "arm_l": ((32, 48), (48, 48), 4, 12, 4, (5, 22, 0)), "leg_r": ((0, 16), (0, 32), 4, 12, 4, (-2, 12, 0)), "leg_l": ((16, 48), (0, 48), 4, 12, 4, (2, 12, 0))}
OFF = {"head": (-4, 0, -4), "body": (-4, -12, -2), "arm_r": (-3, -10, -2), "arm_l": (-1, -10, -2), "leg_r": (-2, -12, -2), "leg_l": (-2, -12, -2)}
SIT = {"leg_r": (-81, 18, 5), "leg_l": (-81, -18, -5), "arm_r": (-46, -10, 0), "arm_l": (-46, 10, 0)}


def person_shape(who, turns, size=1.0, lean=0, hips=False):
    V, U = [], []
    for part, (inner, outer, w, h, d, pivot) in PARTS.items():
        rx, ry, rz = (math.radians(v) for v in turns.get(part, (0, 0, 0)))
        R = P.rot_zyx(-rx, ry, -rz) @ np.eye(3)
        for (u, v), g in ((inner, 0), (outer, 0.5 if part == "head" else 0.28)):
            x0, y0, z0 = (o - g for o in OFF[part])
            x1, y1, z1 = x0 + w + 2 * g, y0 + h + 2 * g, z0 + d + 2 * g
            # front is -z here; the person's right hand is on -x
            F = [([(x0, y1, z1), (x0, y1, z0), (x0, y0, z0), (x0, y0, z1)], u, v + d, d, h), ([(x0, y1, z0), (x1, y1, z0), (x1, y0, z0), (x0, y0, z0)], u + d, v + d, w, h),
                 ([(x1, y1, z0), (x1, y1, z1), (x1, y0, z1), (x1, y0, z0)], u + d + w, v + d, d, h), ([(x1, y1, z1), (x0, y1, z1), (x0, y0, z1), (x1, y0, z1)], u + 2 * d + w, v + d, w, h),
                 ([(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)], u + d, v, w, d), ([(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)], u + d + w, v, w, d)]
            for c, uu, vv, fw, fh in F:
                V.append((R @ np.array(c, float).T).T + np.array(pivot))
                e = 0.02
                U.append([((uu + e) / 64, 1 - (vv + e) / 64), ((uu + fw - e) / 64, 1 - (vv + e) / 64), ((uu + fw - e) / 64, 1 - (vv + fh - e) / 64), ((uu + e) / 64, 1 - (vv + fh - e) / 64)])
    V = np.array(V)
    if hips:
        V = V - np.array([0, 12, 0])
    if lean:
        V = (P.rot_zyx(math.radians(-lean), 0, 0) @ V.reshape(-1, 3).T).T.reshape(-1, 4, 3)
    return to_b(V) * 0.0586 * size, U


def person(who, turns, at=(0, 0, 0), heading=0, size=1.0, parent=None, lean=0, hips=False):
    """A player-shaped person. turns: part -> (x, y, z) degrees; x swings it forward when negative, as in the game."""
    V, U = person_shape(who, turns, size, lean, hips)
    ob = quads(who, V, U, mat=skin(who, pixels(os.path.join(TEX, "person", who + ".png"))), parent=parent)
    CAST.append(dict(kind="person", who=who, root=ob, mesh=ob, turns=dict(turns), size=size, lean=lean, hips=hips))
    from mathutils import Matrix, Vector
    m = Matrix.Translation(Vector(at)) @ Matrix.Rotation(math.radians(heading), 4, "Z")
    if parent:
        ob.matrix_parent_inverse = Matrix()
        ob.matrix_basis = m
    else:
        ob.matrix_world = m
    return ob


def rider(d, who, turns=None, seat=0, lean=18, size=1.0):
    """On the saddle, the way the game seats them."""
    k = d["k"]
    return person(who, {**SIT, **(turns or {})}, at=(0, -(d["seat_z"] + seat * 7.5) * k, d["seat_y"] * k + 0.06), parent=d, lean=lean, hips=True, size=size)


class Flock:
    """
    The Great Crossing: who flies where is read from a list written by the mod itself, and they move by the same rules (see
    CrossingRenderer.one). Heading 0 goes along +y, like everybody else on this stage, and that's the end their noses are on.
    """
    PIXEL, _made = 1.75 / 16, {}

    def __init__(self, csv, at=(0, 0, 0), heading=0, through=0.6, keep=None, shine=4.0):
        import csv as C
        self.at, self.heading, self.skins = np.array(at, float), heading, {}
        rows = [{k: v if k in ("kind", "coat") else float(v) for k, v in r.items()} for r in C.DictReader(open(csv))]
        for r in rows:
            if keep is None or keep(r):
                self.skins.setdefault((r["kind"], r["coat"]), []).append(r)
        self.obs = {}
        for (kind, coat), birds in self.skins.items():
            S, uv, flags = self.model(kind)
            n = len(birds)
            u0, v0, u1, v1 = uv.T
            U = np.stack([np.stack(c, -1) for c in ((u0, 1 - v0), (u1, 1 - v0), (u1, 1 - v1), (u0, 1 - v1))], 1)
            f = os.path.join(TEX, f"dragon_{kind}{coat}")
            self.obs[kind, coat] = quads(f"flock_{kind}{coat}", self.corners(kind, birds, 0), np.tile(U, (n, 1, 1)), thin=np.tile((flags & 2) / 2.0, n),
                                         mat=skin(f"flock_{kind}{coat}", pixels(f + ".png"), pixels(f + "_glowmask.png"), shine, through))
            self.obs[kind, coat].active_material.cycles.emission_sampling = "NONE"  # their markings glow, but from up there they light nothing
        self.fly(20)

    @classmethod
    def model(cls, kind):
        if kind not in cls._made:
            import gen_flock
            geo, anims = model("dragon_" + kind)
            glow = pixels(os.path.join(TEX, f"dragon_{kind}_glowmask.png"))
            cls._made[kind] = gen_flock.baked(kind, files=(geo, {"animation.dragon." + k: v for k, v in anims.items()}, None, glow))[:3]
        return cls._made[kind]

    def corners(self, kind, birds, t):
        S, _, _ = self.model(kind)
        beats, out = len(S) - 1, []
        for r in birds:
            w = t * 0.011 + r["phase"] * math.tau
            side, up, ahead = r["side"] + math.sin(w * 1.3 + 1) * 1.2, r["up"] + math.sin(w * 1.7 + 2) * 1.2, r["ahead"] + math.sin(w) * 1.6
            turn, bank, climb = -math.cos(w * 1.3 + 1) * 0.08, -math.cos(w * 1.3 + 1) * 0.2, math.cos(w * 1.7 + 2) * 0.07
            g = min(1, max(0, math.sin(t * 0.02 + r["rest"]) * 2.2 - 0.9))
            g = g * g * (3 - 2 * g)
            m = ((t * r["rate"] + r["phase"]) % 1) * beats
            i, k = min(int(m), beats - 1), m - min(int(m), beats - 1)
            p = (S[i] * (1 - k) + S[(i + 1) % beats] * k) * (1 - g) + S[beats] * g
            cb, sb, cp, sp, ct, st = math.cos(bank), math.sin(bank), math.cos(climb), math.sin(climb), math.cos(turn), math.sin(turn)
            # right, up, ahead: banked, then tipped up, then turned
            R = np.array([[ct, 0, -st], [0, 1, 0], [st, 0, ct]]) @ np.array([[1, 0, 0], [0, cp, sp], [0, -sp, cp]]) @ np.array([[cb, -sb, 0], [sb, cb, 0], [0, 0, 1]])
            q = p @ R.T * (self.PIXEL * SPECIES[kind][0] * r["size"])
            o = q[:, 0] + (side, up, ahead)
            out.append(np.stack([o, o + q[:, 1], o + q[:, 1] + q[:, 2], o + q[:, 2]], 1))
        return np.concatenate(out)[..., (0, 2, 1)]

    def fly(self, t, on=0):
        """t: ticks. on: how far they have come, the way their noses point; there's no other way for them to go."""
        h = math.radians(self.heading)
        at = self.at + np.array([-math.sin(h), math.cos(h), 0]) * on
        for (kind, coat), birds in self.skins.items():
            reshape(self.obs[kind, coat], self.corners(kind, birds, t))
            place(self.obs[kind, coat], at, (self.heading, 0, 0))
        return self


def flock(csv, **kw):
    f = Flock(csv, **kw)
    FLOCKS.append(f)
    return f


# ------------------------------------------------------------------ made of blocks

def fbm(shape, cells, seed, octaves=4, fall=0.5):
    """Smooth noise in 0..1 over a grid of any number of dimensions."""
    r = np.random.default_rng(seed)
    out, amp, tot = np.zeros(shape), 1.0, 0.0
    for o in range(octaves):
        n = [max(1, int(math.ceil(s / (c / 2 ** o)))) + 2 for s, c in zip(shape, cells)]
        g = r.random(n)
        for ax, (s, c) in enumerate(zip(shape, cells)):
            x = np.arange(s) / (c / 2 ** o)
            i = x.astype(int)
            f = x - i
            f = f * f * (3 - 2 * f)
            f = f.reshape([-1 if a == ax else 1 for a in range(len(shape))])
            g = np.take(g, i, ax) * (1 - f) + np.take(g, i + 1, ax) * f
        out += g * amp
        tot += amp
        amp *= fall
    return out / tot


def cloud_mat(density=0.35, tint="#ffffff", name="cloud", forward=0.35):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.clear()
    o, v = node(nt, "ShaderNodeOutputMaterial"), node(nt, "ShaderNodeVolumeScatter")
    v.inputs["Color"].default_value = (*rgb(tint), 1)
    v.inputs["Density"].default_value = density
    v.inputs["Anisotropy"].default_value = forward
    nt.links.new(v.outputs[0], o.inputs["Volume"])
    m.cycles.homogeneous_volume = True
    return m


def cloud(on, cell, at, mat, name="cloud"):
    V, _ = grid_faces(on)
    return quads(name, V * cell + np.array(at, np.float32), mat=mat)


def cloud_sea(w, d, h, cell, seed, cover=0.5, at=(0, 0, 0), mat=None, near=None):
    """A floor of cloud with towers in it. near(x, y) can push it down or up, in cells."""
    top = fbm((w, d), (w / 5, d / 5), seed, 4) * 1.6 - 0.45 + cover - 0.5
    if near is not None:
        top = top + near(*np.meshgrid(np.arange(w), np.arange(d), indexing="ij"))
    lump = fbm((w, d, h), (9, 9, 5), seed + 1, 3)
    z = np.arange(h)[None, None]
    on = z < (np.clip(top, 0, 1.4) * h * 0.8)[..., None] + (lump - 0.5) * 7
    on[..., 0] = top > 0.02
    return cloud(on, cell, (at[0] - w * cell / 2, at[1] - d * cell / 2, at[2]), mat)


def puff(seed, size=(14, 9, 5), cell=2.0, at=(0, 0, 0), mat=None):
    w, d, h = size
    x, y, z = np.meshgrid(*(np.linspace(-1, 1, n) for n in size), indexing="ij")
    r = np.sqrt(x ** 2 + y ** 2 + (z + 0.35) ** 2 * 1.2)
    on = r + (fbm(size, (5, 5, 3), seed, 2) - 0.5) * 1.1 < 0.8
    return cloud(on, cell, (at[0] - w * cell / 2, at[1] - d * cell / 2, at[2] - h * cell / 2), mat)


def letters(text, px, at, mat, depth=2, face="xz", gap=1):
    """The mod's typeface as real blocks."""
    lo, x = [], 0
    for ch in text:
        if ch == " ":
            x += 4
            continue
        g = G.GLYPHS[ch]
        for r, row in enumerate(g):
            for c, v in enumerate(row):
                if v == "#":
                    lo.append((x + c, 0, 8 - r))
        x += len(g[0]) + gap
    lo = np.array(lo, float)
    hi = lo + np.array([1, depth, 1])
    lo[:, 0] -= x / 2
    hi[:, 0] -= x / 2
    return quads("letters", boxes(lo * px, hi * px) + np.array(at), col=np.ones((len(lo) * 6, 3)), mat=mat)


# ------------------------------------------------------------------ light and camera

def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    _px.clear()
    _block.clear()
    CAST.clear()
    FLOCKS.clear()


def sun_dir(az, el):
    """Where the sun stands: az clockwise from +y, in degrees."""
    a, e = math.radians(az), math.radians(el)
    return np.array([math.sin(a) * math.cos(e), math.cos(a) * math.cos(e), math.sin(e)])


def sky(stops, sun=(0, 8), sun_color="#ffd9a0", glow="#ffb070", power=3.0, soft=1.2, fill=1.0, disc=True, stars=0.0, halo=1.0):
    """stops: [(height -1..1, colour)] from below the horizon to straight up. One sun, with its glow in the sky round it."""
    sc = bpy.context.scene
    w = sc.world = bpy.data.worlds.new("sky")
    w.use_nodes = True
    nt, L = w.node_tree, w.node_tree.links.new
    nt.nodes.clear()
    out, bg, tc = node(nt, "ShaderNodeOutputWorld"), node(nt, "ShaderNodeBackground"), node(nt, "ShaderNodeTexCoord")
    sep, mr, ramp = node(nt, "ShaderNodeSeparateXYZ"), node(nt, "ShaderNodeMapRange"), node(nt, "ShaderNodeValToRGB")
    mr.inputs[1].default_value = -1
    L(tc.outputs["Generated"], sep.inputs[0]); L(sep.outputs[2], mr.inputs[0]); L(mr.outputs[0], ramp.inputs[0])
    el = ramp.color_ramp.elements
    for i, (h, c) in enumerate(stops):
        e = el[i] if i < 2 else el.new((h + 1) / 2)
        e.position, e.color = (h + 1) / 2, (*rgb(c), 1)
    d = sun_dir(*sun)
    dot = node(nt, "ShaderNodeVectorMath", operation="DOT_PRODUCT")
    dot.inputs[1].default_value = d
    L(tc.outputs["Generated"], dot.inputs[0])
    last = ramp.outputs[0]
    for sharp, amount in ((5, 0.35 * halo), (40, 0.55 * halo), (400, 1.2 * halo)) + (((60000, 14.0),) if disc else ()):
        cl, pw, mul, add = node(nt, "ShaderNodeMath", operation="MAXIMUM"), node(nt, "ShaderNodeMath", operation="POWER"), node(nt, "ShaderNodeMath", operation="MULTIPLY"), node(nt, "ShaderNodeMix", data_type="RGBA", blend_type="ADD")
        cl.inputs[1].default_value, pw.inputs[1].default_value, mul.inputs[1].default_value = 0, sharp, amount
        L(dot.outputs["Value"], cl.inputs[0]); L(cl.outputs[0], pw.inputs[0]); L(pw.outputs[0], mul.inputs[0]); L(mul.outputs[0], add.inputs[0])
        add.clamp_factor = False
        L(last, add.inputs[6])
        add.inputs[7].default_value = (*rgb(glow if sharp < 1000 else sun_color), 1)
        last = add.outputs[2]
    if stars:
        # square ones, of course
        sc1, fl, wn, gt, mul, add = node(nt, "ShaderNodeVectorMath", operation="SCALE"), node(nt, "ShaderNodeVectorMath", operation="FLOOR"), node(nt, "ShaderNodeTexWhiteNoise"), node(nt, "ShaderNodeMapRange"), node(nt, "ShaderNodeMath", operation="MULTIPLY"), node(nt, "ShaderNodeMix", data_type="RGBA", blend_type="ADD")
        sc1.inputs["Scale"].default_value = 210
        gt.inputs[1].default_value, gt.inputs[2].default_value = 0.9975, 1.0
        L(tc.outputs["Generated"], sc1.inputs[0]); L(sc1.outputs[0], fl.inputs[0]); L(fl.outputs[0], wn.inputs[0]); L(wn.outputs[0], gt.inputs[0]); L(gt.outputs[0], mul.inputs[0])
        mul.inputs[1].default_value = stars
        add.clamp_factor = False
        L(mul.outputs[0], add.inputs[0]); L(last, add.inputs[6])
        add.inputs[7].default_value = (0.9, 0.95, 1, 1)
        last = add.outputs[2]
    L(last, bg.inputs[0]); L(bg.outputs[0], out.inputs[0])
    bg.inputs[1].default_value = fill
    lamp = bpy.data.lights.new("sun", "SUN")
    lamp.energy, lamp.angle, lamp.color = power, math.radians(soft), rgb(sun_color)
    ob = bpy.data.objects.new("sun", lamp)
    sc.collection.objects.link(ob)
    from mathutils import Vector
    ob.rotation_euler = Vector(d).to_track_quat("Z", "Y").to_euler()
    return ob


def lamp(at, color, watts, size=0.5):
    l = bpy.data.lights.new("lamp", "POINT")
    l.energy, l.color, l.shadow_soft_size = watts, rgb(color), size
    o = bpy.data.objects.new("lamp", l)
    o.location = at
    o.visible_camera = o.visible_glossy = False
    bpy.context.scene.collection.objects.link(o)
    return o


def panel(at, look, color, watts, size=10):
    l = bpy.data.lights.new("panel", "AREA")
    l.energy, l.color, l.size = watts, rgb(color), size
    o = bpy.data.objects.new("panel", l)
    from mathutils import Vector
    o.location = at
    o.rotation_euler = (Vector(look) - Vector(at)).to_track_quat("-Z", "Y").to_euler()
    bpy.context.scene.collection.objects.link(o)
    return o


def camera(at, look, lens=35, roll=0, focus=None, fstop=2.8):
    from mathutils import Matrix, Vector
    sc = bpy.context.scene
    ob = sc.camera
    if ob is None:
        ob = bpy.data.objects.new("camera", bpy.data.cameras.new("camera"))
        sc.collection.objects.link(ob)
        sc.camera = ob
    ob.data.lens, ob.data.clip_end, ob.data.clip_start = lens, 5000, 0.05
    q = (Vector(look) - Vector(at)).to_track_quat("-Z", "Y").to_matrix().to_4x4()
    ob.matrix_world = Matrix.Translation(Vector(at)) @ q @ Matrix.Rotation(math.radians(roll), 4, "Z")
    ob.data.dof.use_dof = focus is not None
    if focus is not None:
        ob.data.dof.focus_distance = (Vector(focus) - Vector(at)).length
        ob.data.dof.aperture_fstop = fstop
    return ob


def shoot(path, w, h, samples=96, bloom=0.5, haze=None, clear=False, exposure=0.0, look="Medium High Contrast", steps=6, view="AgX", go=True):
    """haze: (colour, starts, ends, how much) for the air in between."""
    sc = bpy.context.scene
    r = sc.render
    r.engine = "CYCLES"
    pr = bpy.context.preferences.addons["cycles"].preferences
    pr.compute_device_type = "METAL"
    pr.get_devices()
    for d in pr.devices:
        d.use = d.type == "METAL"
    c = sc.cycles
    c.device, c.samples, c.use_denoising, c.denoiser = "GPU", samples, True, "OPENIMAGEDENOISE"
    c.use_adaptive_sampling, c.adaptive_threshold = True, 0.02
    c.max_bounces, c.diffuse_bounces, c.volume_bounces, c.transparent_max_bounces = 10, 3, steps, 24
    c.sample_clamp_indirect = 8
    c.use_fast_gi = False
    r.resolution_x, r.resolution_y, r.resolution_percentage = w, h, 100
    r.film_transparent = clear
    r.image_settings.file_format, r.image_settings.color_mode = "PNG", "RGBA" if clear else "RGB"
    r.use_persistent_data = True
    sc.view_settings.view_transform = view
    if view == "AgX":
        sc.view_settings.look = "AgX - " + look
    sc.view_settings.exposure = exposure
    sc.use_nodes = True
    nt, L = sc.node_tree, sc.node_tree.links.new
    nt.nodes.clear()
    rl, out = node(nt, "CompositorNodeRLayers"), node(nt, "CompositorNodeComposite")
    last = rl.outputs["Image"]
    if haze:
        color, near, far, amount = haze
        vl = sc.view_layers[0]
        vl.use_pass_mist = True
        ms = (sc.world or bpy.data.worlds.new("w")).mist_settings
        ms.start, ms.depth, ms.falloff = near, far - near, "LINEAR"
        mul, mix, sub = node(nt, "CompositorNodeMath", operation="MULTIPLY"), node(nt, "CompositorNodeMixRGB"), node(nt, "CompositorNodeMath", operation="LESS_THAN")
        mul.inputs[1].default_value = amount
        sub.inputs[1].default_value = 0.9999                 # leave the sky itself alone
        gate = node(nt, "CompositorNodeMath", operation="MULTIPLY")
        L(rl.outputs["Mist"], mul.inputs[0]); L(rl.outputs["Mist"], sub.inputs[0]); L(mul.outputs[0], gate.inputs[0]); L(sub.outputs[0], gate.inputs[1])
        L(gate.outputs[0], mix.inputs[0]); L(last, mix.inputs[1])
        mix.inputs[2].default_value = (*rgb(color), 1)
        last = mix.outputs[0]
    if bloom:
        g = node(nt, "CompositorNodeGlare")
        g.glare_type = "BLOOM"
        for k, v in (("Threshold", 1.2), ("Strength", bloom), ("Size", 0.6)):
            if k in g.inputs:
                g.inputs[k].default_value = v
        L(last, g.inputs[0])
        last = g.outputs[0]
    L(last, out.inputs[0])
    r.filepath = os.path.abspath(path)
    if go:
        bpy.ops.render.render(write_still=True)
