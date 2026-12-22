"""
The trailer. It takes the pictures in shots.py and lets them run.

    zsh tools/studio/film.sh <folder> <scale> scenes...      (the way to render several; see there for why)
    blender -b -P tools/studio/film.py -- --out <folder> [--scale 0.5] [--only 12,40] [--part 0/2] [--samples 24] hand key ...

Every scene builds its picture once, then says where everybody is at any moment. Frames land in <folder>/<scene>/0001.png,
and frames that are already there are left alone, so it can be stopped and started again. cut.py puts them together.
"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np                                       # noqa: E402
import bpy, math                                         # noqa: E402,E401
from mathutils import Vector                             # noqa: E402
import stage, shots as S                                 # noqa: E402,E401
from stage import CAST, act, camera, reshape, spot       # noqa: E402

FPS = 24
FILM = {}
_wet, _lit = [], []


def scene(seconds, w=1280, h=720, traced=False):
    """traced: worth following every ray for (clouds with light inside them, a wing with the sun behind it)."""
    def wrap(f):
        FILM[f.__name__] = (f, seconds, w, h, traced)
        return f
    return wrap


def engine(traced, samples=None):
    sc = bpy.context.scene
    if traced:
        c = sc.cycles
        c.samples, c.adaptive_threshold, c.denoising_use_gpu = samples or 20, 0.04, True
        c.max_bounces, c.diffuse_bounces, c.glossy_bounces, c.transmission_bounces, c.volume_bounces = 5, 2, 2, 3, min(3, c.volume_bounces)
        return
    sc.render.engine = "BLENDER_EEVEE_NEXT"
    e = sc.eevee
    e.taa_render_samples, e.use_shadows, e.use_raytracing, e.ray_tracing_method = samples or 24, True, True, "SCREEN"
    e.volumetric_tile_size, e.volumetric_samples, e.use_volumetric_shadows, e.volumetric_end = "4", 64, True, 400
    for m in bpy.data.materials:
        m.use_transparent_shadow = True


# ---- small tools
def ease(t, a, b):
    u = min(1, max(0, (t - a) / (b - a)))
    return u * u * (3 - 2 * u)


def mix(a, b, u):
    return tuple(np.array(a, float) * (1 - u) + np.array(b, float) * u)


def who(name, i=0):
    return [c for c in CAST if c.get("who", c.get("name")) in (name, "dragon_" + name)][i]


def ahead(turn):
    """The way somebody with this heading and climb is going."""
    h, c = math.radians(turn[0]), math.radians(turn[1])
    return np.array([-math.sin(h) * math.cos(c), math.cos(h) * math.cos(c), math.sin(c)])


def alive(t, *but):
    """Everybody's animation goes on, from the moment the picture caught it."""
    for c in CAST:
        if c["kind"] != "person" and c not in but:
            c.setdefault("first", c["layers"])
            act(c, layers=[(n, t0 + t, k) for n, t0, k in c["first"]])


def lamps():
    return [(o, np.array(o.matrix_world.translation)) for o in bpy.context.scene.objects if o.type == "LIGHT" and o.data.type != "SUN"]


def shift(pairs, by):
    for o, p in pairs:
        o.matrix_world.translation = Vector(p + np.array(by))


def corners(ob):
    v = np.empty(len(ob.data.vertices) * 3, np.float32)
    ob.data.vertices.foreach_get("co", v)
    return v.reshape(-1, 4, 3).astype(float)


def named(prefix):
    return [o for o in bpy.context.scene.objects if o.name.startswith(prefix)]


# ---- things the pictures make once and a film has to keep hold of
_rain, _lanterns = S.rain, S.lanterns


def rain(n, box, keep, **kw):
    ob = _rain(n, box, lambda *q: True, **kw)
    _wet.append((ob, corners(ob), keep, np.array(box, float)))
    return ob


def lanterns(where, **kw):
    ob = _lanterns(where, **kw)
    _lit.append((ob, corners(ob).reshape(len(where), 9, 4, 3), np.array([w[:3] for w in where], float)))
    return ob


S.rain, S.lanterns = rain, lanterns
_cloud = S.cloud_mat


def solid_cloud(density=0.35, tint="#ffffff", name="cloud", forward=0.35):
    """For the quick engine, which can't light the inside of a cloud: blocks, lit through a little, like the game's own."""
    if name == "fog":
        return _cloud(density, tint, name=name, forward=forward)
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt, L = m.node_tree, m.node_tree.links.new
    nt.nodes.clear()
    out, add, mix2 = (stage.node(nt, "ShaderNode" + k) for k in ("OutputMaterial", "AddShader", "MixShader"))
    d, t, e = (stage.node(nt, "ShaderNode" + k) for k in ("BsdfDiffuse", "BsdfTranslucent", "Emission"))
    for n in (d, t, e):
        n.inputs["Color"].default_value = (*stage.rgb(tint), 1)
    e.inputs["Strength"].default_value, mix2.inputs[0].default_value = 0.22, 0.45
    L(d.outputs[0], mix2.inputs[1]); L(t.outputs[0], mix2.inputs[2]); L(mix2.outputs[0], add.inputs[0]); L(e.outputs[0], add.inputs[1]); L(add.outputs[0], out.inputs["Surface"])
    return m


def pour(t, speed=13.0):
    for ob, V, keep, (lo, hi) in _wet:
        deep = hi[2] - lo[2]
        foot = V[:, 0].copy()
        z = lo[2] + (foot[:, 2] - lo[2] - speed * t) % deep
        W = V + np.stack([0 * z, 0 * z, z - foot[:, 2]], -1)[:, None]
        for i, (x, y, _) in enumerate(foot):
            if not keep(x, y, z[i]):
                W[i, :, 2] -= 100
        reshape(ob, W)


# ---------------------------------------------------------------- the scenes

@scene(4.5, traced=True)
def hand():
    """It makes up its mind."""
    kw = S.hand(None)
    d, p = who("rimeback"), who("folk_isla")

    def step(t):
        u, back = ease(t, 0.5, 2.9), ease(t, 3.3, 4.3)
        d["tweak"] = dict(neck=mix((-4, 0, 0), (22, 0, 0), u), neck2=mix((-6, 0, 0), (16, 0, 0), u), head=mix((4, 8, 5), (10, 0, 0), ease(t, 0.2, 2.6)))
        alive(t)
        act(p, turns={"head": mix((6, 34, 0), (4, 2, 0), back), "arm_r": mix((-72, 4, 0), (-77, 4, 0), back), "arm_l": (-8 + 1.5 * math.sin(t * 1.7), 0, 0)})
        k = t / 4.5
        camera(mix((-0.7, -11.6, 2.6), (-0.1, -9.0, 2.1), k), mix((0.7, 0.5, 1.5), (0.0, 0.5, 1.2), k), lens=30, focus=(-1.6, 0.6, 1.5), fstop=2.4)
    return step, kw


@scene(5.0, traced=True)
def key():
    """Up."""
    kw = S.key(None)
    d, lit = who("nightglide"), lamps()
    go = ahead((-24, 0, 0)) * 11

    def step(t):
        s = go * (t - 1.0) + np.array([0, 0, 0.8 * math.sin(t * 1.1)])
        glide = ease(t, 1.5, 2.4)
        act(d, layers=[("fly", t * 0.92, 1 - glide), ("glide", 0.3 + t, glide)], at=s + np.array([-1.2, 0, 0]), turn=(-24 - 6 * ease(t, 1, 5), 9 - 7 * ease(t, 2, 4.5), 20 - 26 * ease(t, 1.6, 4.6)),
            tweak={"head": (4, 20 - 14 * ease(t, 2.4, 3.6), 0)})
        act(who("folk_isla"), turns={"head": (0, 22 + 24 * ease(t, 2.4, 3.6), 0)}, lean=24 - 8 * ease(t, 2.0, 3.0))
        shift(lit, s)
        stage.FLOCKS[0].fly(20 + t * 20, on=14.4 * t)
        k = ease(t, 0, 5)
        camera(s * np.array([1, 1, 0.6]) + mix((0.2, -13.0, 4.6), (3.4, -10.4, 2.4), k), s * np.array([1, 1, 0.8]) + mix((1.8, 0, 1.6), (0.6, 0, 1.7), k), lens=25)
    return step, kw


@scene(3.2)
def pip():
    """Low over the water, with somebody screaming in your ear."""
    kw = S.pip(None)
    d, p, lit = who("tidewyrm"), who("folk_pip"), lamps()
    spray = [(o, np.array(o.matrix_world.translation)) for o in named("spray")]
    go = ahead((128, 0, 0)) * 13

    def step(t):
        s = go * (t - 3.0)
        act(d, layers=[("glide", 0.3 + t, 0.8), ("fly", 0.42 + 0.03 * math.sin(t * 3), 0.2)], at=s + np.array([0, 0, 0.35 * math.sin(t * 2.1)]), turn=(128 + 5 * math.sin(t), 3 + 3 * math.cos(t * 2.1), 4 + 7 * math.sin(t * 1.5 - 0.4)))
        up = 10 * math.sin(t * 9)
        act(p, turns={"arm_r": (-168 + up, 0, 14 + 6 * math.sin(t * 7)), "arm_l": (-168 - up, 0, -14 + 6 * math.sin(t * 8)), "head": (-16 + 5 * math.sin(t * 9), -20, 0)})
        shift(lit, s)
        shift(spray, s)
        k = t / 3.2
        camera(s + mix((2.2, -10.6, 1.3), (0.2, -9.0, 2.6), k), s + mix((0.1, 0, 0.8), (-0.5, 0, 1.1), k), lens=26, focus=tuple(s + np.array([0, -0.5, 1])), fstop=8)
    return step, kw


@scene(4.2)
def village():
    """Out from under the ribs, until you can see whose they are."""
    kw = S.village(None)
    fly = [(c, np.array(c["at"]), c["turn"]) for c in (who("rimeback"), who("twinstorm"), who("lumenmoth"), who("nightglide"))]

    def step(t):
        alive(t)
        for (c, at, turn), fast in zip(fly, (7.5, 5, 2.5, 5)):
            act(c, at=at + ahead(turn) * fast * (t - 3.2), turn=(turn[0], turn[1], turn[2] + 5 * math.sin(t * 1.6)))
        k = ease(t, -0.9, 4.3)
        camera(mix((13, -50, 21), (40, -133, 54), k), mix((-4, 24, 15), (0, -2, 13), ease(t, 0, 3.4)), lens=32 - 6 * (1 - k))
    return step, kw


@scene(3.8)
def goats():
    """In it goes."""
    kw = S.goats(None)
    d, others = who("rimeback"), [who("thornquill"), who("tidewyrm")]
    prey = named("goat")[0]
    d0, o0 = np.array(d["at"]), [np.array(c["at"]) for c in others]
    drop, land, mem = 2.05, 2.75, {}

    def step(t):
        r = t - 2.1
        alive(r)
        act(d, at=d0 + ahead((-118, 0, 0)) * 6.2 * min(r, 0.5 + 0.55 * (r - 0.5)) + np.array([0, 0, 0.28 * r * r]), turn=(-118 - 7 * r, -5 + 4 * r, 24 - 16 * max(0, r)), tweak={"head": (10 + 18 * ease(t, 1.7, 2.2) - 26 * ease(t, 2.7, 3.2), 14, 0)})
        for c, p, h in zip(others, o0, ((-140, -4, -14), (150, -8, -22))):
            act(c, at=p + ahead(h) * 5.4 * r, turn=(h[0], h[1], h[2] + 7 * math.sin(t * 2)))
        if t >= drop:                                    # worked out afresh, since frames may be shared out between two of these
            if not mem:
                at = d0 + ahead((-118, 0, 0)) * 6.2 * (drop - 2.1)
                m = prey.matrix_world.copy()
                prey.parent = None
                prey.matrix_world = m
                mem["from"] = at + np.array([0, 0, -1.6])
            u = min(1, (t - drop) / (land - drop))
            a, b = mem["from"], np.array([8.5, 9.5, 9.35])
            prey.matrix_world.translation = Vector((*(a[:2] * (1 - u) + b[:2] * u), a[2] + (b[2] - a[2]) * u * u))
        k = ease(t, 0, 3.8)
        camera(mix((13.6, -6.2, 11.6), (10.6, -3.6, 12.0), k), mix((1.5, 13, 14.8), (9.0, 10.5, 13.2), ease(t, 0.3, 2.6)), lens=24)
    return step, kw


@scene(3.4)
def hatchling():
    """It has seen something."""
    kw = S.hatchling(None)
    small, big, p = who("thornquill", 0), who("thornquill", 1), who("folk_isla")

    def step(t):
        alive(t)
        look = ease(t, 0.5, 1.1) - ease(t, 1.9, 2.4)
        act(small, tweak={"head": (-6 + 30 * look, 6 + 26 * ease(t, 2.3, 2.7), 12 - 22 * look, 1.5)}, at=(0.02, 0.26, 1.87 + 0.03 * abs(math.sin(t * 5)) * ease(t, 2.4, 2.6)))
        act(big, tweak={"head": (3 * math.sin(t * 1.3), 22 + 8 * math.sin(t * 0.9), 6 + 8 * ease(t, 1.2, 1.9))})
        act(p, turns={"head": (4 - 5 * look, -6 + 4 * math.sin(t), 0), "arm_r": (-152 + 3 * math.sin(t * 2), -8, 30)})
        k = t / 3.4
        camera(mix((-1.1, -5.6, 1.3), (-0.45, -4.5, 1.5), k), mix((0.8, 0, 1.5), (0.55, 0, 1.68), k), lens=35, focus=(0, -0.3, 1.9), fstop=2.2)
    return step, kw


@scene(2.8)
def fetch():
    """Got it got it got it."""
    kw = S.fetch(None)
    d, p, toy = who("nightglide"), who("folk_pip"), named("ball")[0]
    end = np.array([0.4, 1.4, 0.0])

    def step(t):
        run = 1 - ease(t, 1.45, 1.95)
        far = 9.5 * max(0, 1 - t / 1.8) ** 1.15
        act(d, layers=[("run", t, run), ("idle", t * 1.3, 1 - run)], at=end - ahead((200, 0, 0)) * far + np.array([0, 0, 0.55 * run * abs(math.sin(math.pi * t / 0.62)) + 0.02]), turn=(200, -5 * run * math.cos(math.pi * t / 0.31), 5 * run),
            tweak={"head": (-6 + 6 * (1 - run), -8 * run + 4, 7 * run + 14 * ease(t, 2.0, 2.3)), "neck": (6, 0, 0), "jaw": (14, 0, 0)})
        bpy.context.view_layer.update()
        toy.matrix_world.translation = Vector(spot(d["root"], "jaw", (0, 1.9, -6.6)))
        act(p, turns={"arm_r": (-160 + 14 * math.sin(t * 9), 0, 16), "arm_l": (-160 - 14 * math.sin(t * 9), 0, -16)})
        camera(mix((-1.1, -6.6, 0.95), (-0.8, -5.5, 1.2), t / 2.8), mix((0.7, 3, 1.5), (0.55, 0.6, 1.6), ease(t, 0, 1.8)), lens=27, focus=tuple(np.array(d["at"]) + np.array([0, -1.4, 1.2])), fstop=3.2)
    return step, kw


@scene(4.6)
def shelter():
    """Nobody asked it to."""
    kw = S.shelter(None)
    d, small, p, wet = who("nightglide"), who("lumenmoth"), who("folk_isla"), named("splash")[0]
    V = corners(wet)
    c = V.mean(1)
    phase = np.random.default_rng(1).random(4096)[(np.round(c[:, 0] / 0.12).astype(int) * 73 + np.round(c[:, 1] / 0.12).astype(int) * 151) % 4096]

    def step(t):
        alive(t)
        look = ease(t, 1.6, 2.5)
        act(d, tweak={"neck": mix((-4, 14, 0), (0, 22, 0), look), "neck2": mix((0, 8, 0), (4, 18, 0), look), "head": mix((14, 34, 4), (18, 46, 10), look)})
        act(small, tweak={"head": (6 + 5 * math.sin(t * 1.6), 24 - 30 * ease(t, 2.6, 3.3), 10 * ease(t, 2.7, 3.3), 1.4775)})
        act(p, turns={"head": mix((6, 26, 0), (2, 52, 0), ease(t, 2.4, 3.2))})
        pour(t)
        W = V.copy()
        W[((phase + t * 1.9) % 1.0) > 0.28, :, 2] -= 100
        reshape(wet, W)
        k = t / 4.6
        camera(mix((0.5, -9.6, 1.35), (1.0, -7.4, 1.2), k), mix((0.5, 0, 1.55), (0.7, 0, 1.3), k), lens=31)
    return step, kw


@scene(4.0)
def crossing():
    """All of them."""
    kw = S.crossing(None)

    def step(t):
        alive(t)
        stage.FLOCKS[0].fly(20 + t * 20, on=14.4 * (t - 2))
        act(who("tidewyrm"), tweak={"head": (-8 - 8 * ease(t, 0.8, 2.2), 6 * math.sin(t * 0.9), 0)})
        act(who("folk_pip"), turns={"arm_r": (-150 + 12 * math.sin(t * 8), 0, 14)})
        k = ease(t, 0, 4)
        camera(mix((-9.0, -8.4, 0.7), (-8.0, -6.0, 0.6), k), mix((-4.6, 12, 7.0), (-2.6, 12, 9.6), k), lens=20)
    return step, kw


@scene(4.4)
def elder():
    """No hurry at all."""
    kw = S.elder(None)
    e, d, p = who("dragon_elder"), who("lumenmoth"), who("folk_oren")
    near = [x for x in lamps() if x[1][0] > -20]
    for o, _ in near:
        o.data.energy *= 0.3

    def step(t):
        r = t - 2.2
        alive(t)
        a, b = ahead((118, 0, 0)) * 1.7 * r, ahead((112, 0, 0)) * 2.3 * r + np.array([0, 0, 0.3 * math.sin(t * 1.9)])
        act(e, at=np.array([0, 30, 4.0]) + a)
        act(d, at=np.array([-9.5, 9, -3.4]) + b, turn=(112, 8, 14 - 6 * math.sin(t * 0.9)))
        act(p, turns={"head": (-16, -40 - 10 * ease(t, 1, 3), 0)})
        shift(near, b)
        k = ease(t, 0, 4.4)
        camera(mix((4.4, -25, -1.6), (-0.6, -27, 0.4), k), mix((3.0, 26, 7.6), (-0.4, 26, 10.0), k), lens=24)
    return step, kw


@scene(8.0)
def lights():
    """Up, between them, and then only them."""
    kw = S.lights(None)
    d, p = who("nightglide"), who("folk_isla")
    ob, V, at = _lit[-1]
    r = np.random.default_rng(5)
    quick, ph = r.uniform(0.75, 1.3, len(at)), r.uniform(0, 6.28, len(at))
    d0, lit = S.RIDER, lamps()
    close = lambda x: np.linalg.norm(x[1] - d0) < 9 or x[0].data.type == "AREA"
    mine, theirs = [x for x in lit if close(x)], [x for x in lit if x[1][2] > 14 and not close(x)]
    others = [(c, np.array(c["at"]), c["turn"]) for c in (who("lumenmoth"), who("rimeback"))]

    def path(t):
        s = t - 1.6
        return d0 + np.array([-(0.65 + 2.1 * ease(t, 2, 6)) * s, 5.2 * s, 1.7 * s - 0.6 + 0.3 * max(0, t - 2.5) ** 2])

    def step(t):
        now = path(t)
        glide = ease(t, 1.2, 2.0) - ease(t, 3.4, 4.0)
        alive(t, d)
        act(d, layers=[("fly", t * 0.95, 1 - glide), ("glide", t, glide)], at=now, turn=(14 + 12 * ease(t, 2, 6), 30 + 8 * ease(t, 2.5, 5), -20 + 26 * ease(t, 1.4, 3.4) - 16 * ease(t, 4, 6)))
        act(p, turns={"arm_r": (-150 + 60 * ease(t, 2.6, 3.4), 0, 26), "head": (-14, -20 + 24 * ease(t, 2.0, 3.0), 0)})
        for c, a, tn in others:
            act(c, at=a + ahead(tn) * 4.6 * (t - 3), turn=tn)
        rise = np.stack([0.22 * np.sin(t * 0.7 + ph), 0.22 * np.cos(t * 0.6 + ph), 0.75 * quick * t], -1)
        off = at + rise - now
        gap = np.linalg.norm(off / np.array([1.25, 1, 0.8]), axis=1)
        push = off / np.maximum(gap, 0.1)[:, None] * np.maximum(0, 5.2 - gap)[:, None]
        up, follow = ease(t, 3.6, 7.2), (now - path(1.6)) * 0.55
        eye = S.EYE + follow * np.array([0.6, 0.7, 0.5])
        line = now + np.array([0, 0, 1.0]) - eye         # and none of them between us and you
        far = np.linalg.norm(line)
        u = np.clip((at + rise + push - eye) @ line / far ** 2, 0, 1)
        side = at + rise + push - eye - u[:, None] * line
        w = np.linalg.norm(side, axis=1)
        push += side / np.maximum(w, 0.1)[:, None] * (np.maximum(0, 3.4 - w) * (u < 0.98) * (u > 0.02))[:, None]
        reshape(ob, V + (rise + push)[:, None, None])
        shift(mine, now - d0)
        shift(theirs, (0, 0, 0.75 * t))
        camera(eye, np.array(mix((1.0, -20, 41.0), (-2.0, -14, 92.0), up)) + follow * (1 - up) * np.array([0.6, 0.8, 0.9]), lens=27)
    return step, kw


@scene(3.0)
def hollow():
    """Oh."""
    kw = S.hollow(None)
    e, d = who("tyrant"), who("nightglide")

    def step(t):
        act(e, layers=[("idle", 1.0 + t, 1), ("roar", max(0, t - 1.7), ease(t, 1.7, 2.0))], tweak={"neck": mix((20, 0, 0), (2, 0, 0), ease(t, 0.6, 1.8))})
        act(d, layers=[("hover", 0.2 + t, 1)], at=np.array([11.3, -7, 5]) - ahead((36, 0, 0)) * 1.6 * ease(t, 1.7, 2.6))
        bpy.context.scene.view_settings.exposure = -7 + 7.3 * ease(t, 0.0, 2.1) ** 0.6
        shake = 0.10 * ease(t, 1.8, 2.1)
        camera(np.array(mix((12.4, -19, 5.2), (11.6, -16.5, 5.6), t / 3)) + shake * np.array([math.sin(t * 71), 0, math.cos(t * 83)]), (-5.5, 22, 9.8), lens=25)
    return step, kw


if __name__ == "__main__":
    import argparse, time
    ap = argparse.ArgumentParser()
    ap.add_argument("scenes", nargs="*")
    ap.add_argument("--out", required=True)
    ap.add_argument("--scale", type=float, default=1.0)
    ap.add_argument("--samples", type=int)
    ap.add_argument("--only", help="frames, by number: 1,30,60")
    ap.add_argument("--part", default="0/1", help="0/2 and 1/2 share the frames between two of these")
    a = ap.parse_args(sys.argv[sys.argv.index("--") + 1:])
    me, of = (int(v) for v in a.part.split("/"))
    for name in a.scenes or FILM:
        f, seconds, w, h, traced = FILM[name]
        folder = os.path.join(a.out, name)
        os.makedirs(folder, exist_ok=True)
        frames = [int(v) for v in a.only.split(",")] if a.only else range(1, round(seconds * FPS) + 1)
        todo = [i for i in frames if i % of == me and not os.path.exists(os.path.join(folder, f"{i:04}.png"))]
        if not todo:
            continue
        stage.reset()
        _wet.clear(), _lit.clear()
        t0 = time.time()
        S.cloud_mat = _cloud if traced else solid_cloud
        step, kw = f()
        stage.shoot("x.png", round(w * a.scale), round(h * a.scale), 20, go=False, **kw)
        engine(traced, a.samples)
        built = time.time() - t0
        for i in todo:
            step((i - 1) / FPS)
            bpy.context.scene.cycles.seed = i
            bpy.context.scene.render.filepath = os.path.join(folder, f"{i:04}.png")
            bpy.ops.render.render(write_still=True)
        print(f"SCENE {name} built in {built:.1f}s, {len(todo)} frames, {(time.time() - t0 - built) / len(todo):.2f}s each", flush=True)
