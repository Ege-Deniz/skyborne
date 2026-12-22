"""Everything people have done to it since."""
from bones import *

COMPASS = {(1, 0): "east", (-1, 0): "west", (0, 1): "south", (0, -1): "north"}
STEP = {v: k for k, v in COMPASS.items()}
BACKWARDS = {"east": "west", "west": "east", "north": "south", "south": "north"}


def facing(dx, dz):
    return COMPASS[(int(np.sign(dx)), 0) if abs(dx) >= abs(dz) else (0, int(np.sign(dz)))]


def stairs(kind, way, top=False):
    return f"{kind}_stairs[facing={way},half={'top' if top else 'bottom'}]"


def stones(x, y, z):
    r = h3(x, y, z)
    return "cobblestone" if r < 0.45 else "stone_bricks" if r < 0.72 else "mossy_cobblestone" if r < 0.88 else "andesite"


def G(c, x, z):
    return int(c.h[int(round(x)) + R, int(round(z)) + R])


def footing(c, x, z, y):
    """Stone from y down to the ground."""
    for k in range(y, max(LOW + 1, G(c, x, z) - 2), -1):
        if c.solid(x, k, z) and k < G(c, x, z) - 1:
            break
        c.set(x, k, z, stones(x, k, z))


def post(c, x, z, y, tall=3, wood="spruce_fence", light="lantern"):
    for k in range(tall):
        c.set(x, y + k, z, wood)
    c.set(x, y + tall, z, light)


def hang(c, x, y, z, long, light="lantern"):
    """From whatever is at y, downwards."""
    for k in range(1, long + 1):
        c.set(x, y - k, z, "iron_chain[axis=y]", "air")
    c.set(x, y - long - 1, z, light + "[hanging=true]", "air")


# ------------------------------------------------------------------ ways to get about

def path(c, pts, wide=1.6, stuff=("dirt_path", "dirt_path", "gravel", "coarse_dirt")):
    line = bezier(*pts, n=120) if len(pts) > 2 else np.linspace(pts[0], pts[1], 90)
    cells = set()
    for x, z in line:
        for i in range(-3, 4):
            for j in range(-3, 4):
                X, Z = int(round(x + i)), int(round(z + j))
                if np.hypot(X - x, Z - z) <= wide + (h3(X, 7, Z) - 0.5) * 0.9:
                    cells.add((X, Z))
    for X, Z in cells:
        g = G(c, X, Z)
        if c.get(X, g - 1, Z) in ("grass_block", "moss_block", "dirt", "sand", "gravel") and not c.solid(X, g, Z):
            c.set(X, g - 1, Z, stuff[int(h3(X, 8, Z) * len(stuff))])
            c.walked.add((X, Z))
    for X, Z in cells:                                              # half a step wherever there's a whole one
        g = G(c, X, Z)
        if (X, Z) in c.walked and any(G(c, X + a, Z + b) == g + 1 and (X + a, Z + b) in cells for a, b in STEP.values()) and not c.solid(X, g, Z):
            c.set(X, g, Z, "cobblestone_slab[type=bottom]")


def ramp(c, a, b, wide=1, steps="spruce", under=True, rail=True, open_above=5):
    """Stairs from one place to another, in a straight line along x or along z. a and b are x, y, z of where you stand."""
    a, b = np.array(a, int), np.array(b, int)
    k = 0 if abs(b[0] - a[0]) >= abs(b[2] - a[2]) else 2
    n = abs(b[k] - a[k])
    way = np.zeros(3, int)
    way[k] = np.sign(b[k] - a[k])
    up = facing(way[0], way[2])
    if b[1] < a[1]:
        up = BACKWARDS[up]
    was = a[1]
    for i in range(n + 1):
        y = a[1] + (b[1] - a[1]) * i / n
        q, now = a + way * i, int(round(y))
        for w in range(-wide, wide + 1):
            x, z = q[0] + (w if k == 2 else 0), q[2] + (w if k == 0 else 0)
            for t in range(0, open_above):
                c.set(x, now + t, z, "air")
            if now != was:
                hi = max(now, was)
                c.set(x, hi - 1, z, stairs(steps, up))
                if now < was:
                    c.set(x, now, z, "air")
                    c.set(x, now - 1 if hi - 1 != now - 1 else now - 2, z, "spruce_planks")
            else:
                c.set(x, now - 1, z, f"{steps}_planks" if steps in ("spruce", "dark_oak") else "stone_bricks")
            if under and i % 4 == 0 and abs(w) == wide:
                for t in range(now - 2, LOW, -1):
                    if c.solid(x, t, z):
                        break
                    c.set(x, t, z, "spruce_log[axis=y]")
            if rail and abs(w) == wide and i % 4 == 0:
                c.set(x + (0 if k == 0 else np.sign(w)) * 0, max(now, was), z, "spruce_fence")
        was = now


def bridge(c, a, b, sag=2.0, wide=1, deck="spruce_slab[type={}]", rope="spruce_fence"):
    """A rope bridge: it hangs, and there's a hand rail."""
    a, b = np.array(a, float), np.array(b, float)
    n = int(np.hypot(*(b - a)[[0, 2]]) * 2.5)
    side = np.array([-(b - a)[2], 0, (b - a)[0]])
    side /= np.linalg.norm(side)
    for i in range(n + 1):
        t = i / n
        p = a * (1 - t) + b * t
        p[1] -= sag * np.sin(np.pi * t)
        for w in np.arange(-wide, wide + 0.1, 0.5):
            q = p + side * w
            half = q[1] - np.floor(q[1]) >= 0.5
            c.set(np.round(q[0]), np.floor(q[1]), np.round(q[2]), deck.format("top" if half else "bottom"))
        if i % 2 == 0:
            for w in (-wide - 0.6, wide + 0.6):
                q = p + side * w
                c.set(np.round(q[0]), np.floor(q[1]), np.round(q[2]), rope, "air")
                c.set(np.round(q[0]), np.floor(q[1]) + 1, np.round(q[2]), rope, "air")


# ------------------------------------------------------------------ houses

WALLS = {"red": ("mangrove_planks", "stripped_spruce_log", "birch"), "tar": ("spruce_planks", "dark_oak_log", "spruce"), "lime": ("calcite", "stripped_dark_oak_log", "dark_oak"), "oak": ("oak_planks", "spruce_log", "spruce"),
         "yellow": ("birch_planks", "dark_oak_log", "spruce"), "blue": ("warped_planks", "stripped_spruce_log", "birch")}


def house(c, x, z, y, along, L, W, door, walls="tar", roof="turf", stilts=False, tall=3, inside=(), bed="red"):
    """L and W are odd-ish lengths to the outside of the walls; y is what you stand on indoors; door is which way it looks."""
    plank, beam, trim = WALLS[walls]
    hl, hw = L // 2, W // 2

    def P(u, v):
        return (x + u, z + v) if along == "x" else (x + v, z + u)
    pu, mu, pv, mv = ("east", "west", "south", "north") if along == "x" else ("south", "north", "east", "west")
    ax = "x" if along == "x" else "z"
    for u in range(-hl - 1, hl + 2):
        for v in range(-hw - 1, hw + 2):
            X, Z = P(u, v)
            for k in range(0, tall + hw + 4):
                c.set(X, y + k, Z, "air")
    for u in range(-hl, hl + 1):
        for v in range(-hw, hw + 1):
            X, Z = P(u, v)
            corner, edge = abs(u) == hl and abs(v) == hw, abs(u) == hl or abs(v) == hw
            if stilts:
                c.set(X, y - 1, Z, "spruce_planks")
                if abs(u) == hl and abs(v) == hw or u == 0 and abs(v) == hw:
                    for k in range(y - 2, LOW, -1):
                        if c.solid(X, k, Z):
                            break
                        c.set(X, k, Z, "stripped_spruce_log[axis=y]")
            else:
                footing(c, X, Z, y - 1)
                if not edge:
                    c.set(X, y - 1, Z, "spruce_planks")
            if edge:
                for k in range(tall):
                    c.set(X, y + k, Z, f"{beam}[axis=y]" if corner or (abs(v) == hw and L > 9 and u == 0) else plank)
                window = tall > 2 and ((abs(v) == hw and abs(u) == hl - 2 and L > 5) or (abs(u) == hl and v == 0))
                if window and not corner:
                    c.set(X, y + 1, Z, "glass_pane")
    # the roof, a block out all round, steeper than it needs to be
    for k in range(hw + 2):
        v = hw + 1 - k
        ry = y + tall - 1 + k
        for u in range(-hl - 1, hl + 2):
            end = abs(u) == hl + 1
            for s in ((-1, 1) if v else (1,)):
                X, Z = P(u, v * s)
                if roof == "turf" and not end:
                    c.set(X, ry, Z, "grass_block" if h3(X, ry, Z) > 0.22 else "moss_block")
                    if v == hw + 1:
                        c.set(X, ry, Z, "spruce_slab[type=top]")
                    elif v:
                        c.set(X, ry - 1, Z, "spruce_planks") if abs(v) < hw else None
                elif v:
                    c.set(X, ry, Z, stairs("dark_oak" if roof != "shingle" or end else "spruce", mv if s > 0 else pv))
                else:
                    c.set(X, ry, Z, "dark_oak_slab[type=bottom]" if not end else f"dark_oak_log[axis={ax}]")
        for u in (-hl, hl):                                         # gables
            for w in range(-(v - 1), v):
                if v - 1 >= 0 and k > 0:
                    X, Z = P(u, w)
                    c.set(X, ry, Z, plank)
    top = y + tall + hw
    for e in (-1, 1):                                               # the prows, crossed
        X, Z = P((hl + 2) * e, 0)
        c.set(X, top, Z, f"dark_oak_log[axis={ax}]")
        c.set(X, top + 1, Z, "dark_oak_fence")
        X, Z = P(hl * e, 0)
        if tall + hw > 4:
            c.set(X, y + tall, Z, "glass_pane")
    # the door
    dv = {pv: (0, hw), mv: (0, -hw), pu: (hl, 0), mu: (-hl, 0)}[door]
    X, Z = P(*dv)
    for k, half in enumerate(("lower", "upper")):
        c.set(X, y + k, Z, f"{trim}_door[facing={BACKWARDS[door]},half={half},hinge=left,open=false]")
    sx, sz = STEP[door]
    g = G(c, X + sx, Z + sz)
    for k in range(3):
        c.set(X + sx, y + k, Z + sz, "air")
    if stilts or g < y:
        for k in range(1, max(2, y - g + 1)):
            c.set(X + sx * k, y - k, Z + sz * k, stairs("spruce" if stilts else "cobblestone", BACKWARDS[door]) if y - k >= g - 1 else "air", None if y - k >= g - 1 else "air")
            footing(c, X + sx * k, Z + sz * k, y - k - 1) if not stilts else None
    c.set(X + sx + (sz != 0), y + 2, Z + sz + (sx != 0), f"spruce_slab[type=top]", "air")
    # chimney
    X, Z = P(hl - 1, hw - 1 if door != pv else -(hw - 1))
    for k in range(0, tall + hw + 1):
        c.set(X, y + k, Z, "cobblestone" if h3(X, k, Z) > 0.3 else "bricks")
    c.set(X, y, Z, f"furnace[facing={mu},lit=true]")
    c.set(X, y + tall + hw + 1, Z, "campfire[lit=true,signal_fire=false,facing=north,waterlogged=false]")
    # indoors
    hang(c, x, y + tall + hw - (2 if roof == "turf" else 1), z, max(0, hw - 2))
    bx, bz = P(-hl + 1, -(hw - 1) if door != mv else hw - 1)
    fx, fz = P(-hl + 2, -(hw - 1) if door != mv else hw - 1)
    c.set(bx, y, bz, f"{bed}_bed[facing={mu},part=head,occupied=false]")
    c.set(fx, y, fz, f"{bed}_bed[facing={mu},part=foot,occupied=false]")
    spots = [P(-hl + 1, 0), P(hl - 1, 0), P(1, hw - 1 if door != pv else -(hw - 1)), P(0, hw - 1 if door != pv else -(hw - 1))]
    for (qx, qz), what in zip(spots, list(inside) + ["barrel[facing=up,open=false]", "crafting_table"]):
        if what:
            c.set(qx, y, qz, what)
    if inside:
        c.set(x, y, z, f"{bed}_carpet")
    c.houses.append((x, y, z, hl, hw, along))


def boat_house(c, x, z, y, along="x"):
    """A ship that's done with the sea, turned over and lived in."""
    for u in range(-8, 9):
        for v in range(-5, 6):
            X, Z = (x + u, z + v) if along == "x" else (x + v, z + u)
            for k in range(-1, 8):
                q = np.sqrt((abs(u) / 7.6) ** 2.4 + (abs(v) / 4.3) ** 2 + (max(0, k - 1) / 5.4) ** 2)
                inner = np.sqrt((abs(u) / 6.6) ** 2.4 + (abs(v) / 3.3) ** 2 + (max(0, k - 1) / 4.4) ** 2)
                if q > 1:
                    if k >= 0 and q < 1.35:
                        c.set(X, y + k, Z, "air")
                    continue
                if k == -1:
                    footing(c, X, Z, y - 1)
                    if inner <= 1:
                        c.set(X, y - 1, Z, "spruce_planks")
                elif inner > 1:
                    c.set(X, y + k, Z, stones(X, k, Z) if k == 0 else ("spruce_planks" if k % 2 else "dark_oak_planks"))
                else:
                    c.set(X, y + k, Z, "air")
    line = np.linspace(-8.4, 8.4, 60)
    ky = y + 1 + 5.4 * np.maximum(0, 1 - (np.abs(line) / 7.8) ** 2.4) ** 0.5
    ky = np.where(np.abs(line) > 7.6, y + 1, ky)
    for u, k in zip(line, ky):                                      # the keel, along the ridge
        c.set(x + u if along == "x" else x, k + 0.4, z if along == "x" else z + u, f"dark_oak_log[axis={along}]")
    e = -7 if along == "x" else -7
    for w in (-1, 0, 1):
        for k in range(3 if w == 0 else 2):
            for t in (e - 1, e, e + 1):
                X, Z = (x + t, z + w) if along == "x" else (x + w, z + t)
                c.set(X, y + k, Z, "air")
    hang(c, x, y + 6, z, 1)
    for u, w, n in ((4, 2, "red_bed[facing=east,part=head,occupied=false]"), (3, 2, "red_bed[facing=east,part=foot,occupied=false]"), (5, 0, "furnace[facing=west,lit=true]"), (0, -2, "barrel[facing=up,open=false]"), (1, -2, "barrel[facing=up,open=false]"), (2, -2, "smoker[facing=south,lit=true]"), (-3, 2, "loom[facing=north]")):
        c.set(*((x + u, y, z + w) if along == "x" else (x + w, y, z + u)), n)


# ------------------------------------------------------------------ the great hall

def hall_front(c):
    """Timber and window between the ribs, set back so that they stand out in front of it."""
    x, z = np.meshgrid(np.arange(-R, R + 1), np.arange(-R, R + 1), indexing="ij")
    turns = np.array([s * a for s in (-1, 1) for a in np.linspace(6.6, 42.4, 5)])
    for ix, iz in np.argwhere((np.abs(c.deg) <= HALL + 0.4) & (c.d < 0) & (c.d > -20)):
        X, Z, deg, d = ix - R, iz - R, float(c.deg[ix, iz]), float(c.d[ix, iz])
        gap = np.min(np.abs(turns - deg)) * np.pi / 180 * (CURVE + d)
        for y in range(FLOOR, 16):
            s, n = float(shell(deg, d, y)), c.get(X, y, Z)
            if n.startswith("bone") or n in ("calcite",) or s < -3.4:
                continue
            if s < -2.0:
                door = abs(X) <= 2 and y < 12
                pane = gap > 1.15 and 8 <= y <= 12
                c.set(X, y, Z, "air" if door else ("yellow", "orange", "yellow", "white", "yellow", "red")[int(h3(X + Z, y // 2, X) * 6)] + "_stained_glass_pane" if pane and s > -3.0 else "air" if pane else stones(X, y, Z) if y < 8 else "stripped_spruce_log[axis=y]" if gap < 1.1 else "spruce_planks" if y < 14 else "dark_oak_planks")
            elif s < 1.6:
                c.set(X, y, Z, "air" if y < 14 else "dark_oak_slab[type=bottom]" if y == 14 and s < -0.6 else "air" if y == 14 else n)
    # the way in: steps, two carved prows, a light each side
    f = int(np.ceil(-(CURVE - 15)))
    for s in (-1, 1):
        for y in range(FLOOR, FLOOR + 8):
            c.set(3 * s, y, f + 2, "stripped_dark_oak_log[axis=y]")
        c.tube([(3 * s, FLOOR + 8, f + 2), (0, FLOOR + 11, f + 3), (-2.4 * s, FLOOR + 14, f + 5)], [0.6, 0.55, 0.5], lambda *q: "dark_oak_log[axis=y]")
        c.set(4 * s, FLOOR + 5, f + 2, "spruce_fence")
        hang(c, 4 * s, FLOOR + 5, f + 2, 0)
        post(c, 5 * s, f + 6, G(c, 5 * s, f + 6), 2, "stone_brick_wall", "campfire[lit=true,signal_fire=false,facing=north,waterlogged=false]")
    for w in range(-2, 3):
        c.set(w, FLOOR + 7, f + 2, "stripped_dark_oak_log[axis=x]")


def hall_inside(c):
    # the ribs, from underneath: this is the thing you came in to see
    for deg in [s * a for s in (-1, 1) for a in np.linspace(6.6, 42.4, 5)]:
        k = 1 - 0.13 * (abs(deg) / HALL) ** 2
        A, B = 14.0 * k - 3.3, 27.0 * k - 3.4
        for side in (-1, 1):
            u = np.linspace(0, 1, 90) * np.pi / 2
            dd, yy = side * A * np.cos(u) ** (2 / 2.3), FLOOR - 1 + B * np.sin(u) ** (2 / 2.3)
            rx, rz = ring(deg, CURVE + dd)
            c.tube(np.stack([rx, yy, rz], 1), [1.0, 0.85, 1.0], bone)
    a = np.linspace(-43, 43, 160)                                   # and the backbone they hang from
    rx, rz = ring(a)
    c.tube(np.stack([rx, FLOOR - 1 + 27.0 * (1 - 0.13 * (np.abs(a) / HALL) ** 2) - 3.4, rz], 1), 1.3, bone)
    # where its heart was
    hx, hz = 0, -int(CURVE)
    for i in range(-5, 6):
        for j in range(-5, 6):
            q = np.hypot(i, j)
            X, Z = hx + i, hz + j
            if q <= 5.2:
                c.set(X, FLOOR - 1, Z, "polished_andesite" if q > 4.2 else stones(X, 0, Z))
            if q <= 3.2:
                c.set(X, FLOOR - 1, Z, "magma_block" if h3(X, 2, Z) > 0.6 and q < 2.6 else "stone_bricks")
            if 2.7 < q <= 3.7:
                c.set(X, FLOOR, Z, "stone_brick_slab[type=bottom]" if (i + j) % 2 else "polished_andesite_slab[type=bottom]")
            for y in range(24, 46):                                 # and out through its back
                if q < 3.3:
                    c.set(X, y, Z, "air")
    for i, j in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, -1), (1, -1), (-1, 1)):
        c.set(hx + i, FLOOR, hz + j, "campfire[lit=true,signal_fire=true,facing=north,waterlogged=false]" if (i, j) != (0, 0) else "skyborne:updraft_vent[lit=true]")
    # two long tables that bend with the room
    for s in (-1, 1):
        for d in (-6.5, 4.5):
            for deg in np.arange(9, 34, 0.55):
                X, Z = ring(s * deg, CURVE + d)
                c.set(X, FLOOR, Z, "spruce_slab[type=top]")
                for k, w in ((-1.6, 1), (1.6, -1)):
                    bx, bz = ring(s * deg, CURVE + d + k)
                    out = np.array(ring(s * deg, 1.0)) * w
                    if not c.solid(np.round(bx), FLOOR, np.round(bz)):
                        c.set(bx, FLOOR, bz, stairs("spruce", facing(-out[0], -out[1])))
            for n, deg in enumerate(np.arange(11, 33, 4.4)):
                X, Z = ring(s * deg, CURVE + d)
                c.set(X, FLOOR + 1, Z, ("candle[candles=3,lit=true,waterlogged=false]", "decorated_pot[facing=north,cracked=false,waterlogged=false]", "cake[bites=0]", "candle[candles=4,lit=true,waterlogged=false]", "potted_azalea_bush")[n % 5])
        for deg in (14, 24, 34):                                    # lights, off the ribs
            for d in (-7, 7):
                X, Z = ring(s * deg, CURVE + d)
                y = next((y for y in range(FLOOR + 6, 40) if c.solid(X, y, Z)), 26)
                hang(c, np.round(X), y, np.round(Z), y - 16)
        for d in (-6.5, 4.5):                                       # and along the tables, between the plates
            for deg in (13.2, 22, 30.8):
                X, Z = ring(s * deg, CURVE + d)
                c.set(X, FLOOR + 1, Z, "lantern")
        for d in (-8, 8):                                           # and where the big doors are
            X, Z = ring(s * 41, CURVE + d)
            if not c.solid(np.round(X), FLOOR, np.round(Z)):
                post(c, int(np.round(X)), int(np.round(Z)), FLOOR, 2)
    # the high seat, against the far wall, with all nine behind it
    sx, sz = 0, -int(CURVE + 9)
    c.fill(-4, FLOOR, sz - 1, 4, FLOOR, sz + 2, "dark_oak_planks")
    for i in range(-4, 5):
        c.set(i, FLOOR, sz + 3, stairs("dark_oak", "north"))
        for y in range(FLOOR + 1, FLOOR + 7 - abs(i) // 2):
            c.set(i, y, sz - 2, f"@D{i + 4}" if y > FLOOR + 1 else "dark_oak_planks")
    c.set(0, FLOOR + 1, sz, stairs("dark_oak", "north"))
    for s in (-1, 1):
        c.set(s, FLOOR + 1, sz, "@HS")
        c.set(s, FLOOR + 2, sz, "lantern")
        c.set(3 * s, FLOOR + 1, sz + 1, "lantern")
    # the hatchery, close to the fire
    for n, (i, j) in enumerate(((-6, -4), (6, -4), (-6, 4), (6, 4))):
        for p in range(-1, 2):
            for q in range(-1, 2):
                c.set(hx + i + p, FLOOR - 1, hz + j + q, "hay_block[axis=y]")
        c.set(hx + i, FLOOR, hz + j, f"@E{n}")
    for deg, name in ((-26, "supplies"), (26, "eggs")):
        X, Z = ring(deg, CURVE + 9)
        c.note("chest", name, np.round(X), FLOOR, np.round(Z), "south")
        for k in (-1, 1):
            X2, Z2 = ring(deg + k * 2, CURVE + 9)
            c.set(X2, FLOOR, Z2, "barrel[facing=up,open=false]")
            c.set(X2, FLOOR + 1, Z2, "lantern")


# ------------------------------------------------------------------ the forge in its head

def forge(c):
    def at(u, v, w, n, only=None):
        c.set(*head_at(u, v, w), n, only)
    for u in np.arange(-3, 20, 0.5):
        for w in np.arange(-6, 6.1, 0.5):
            x, y, z = head_at(u, 0, w)
            if c.get(x, 2, z) == "air":
                c.set(x, 1, z, "blackstone" if h3(x, 0, z) > 0.35 else "polished_blackstone_bricks")
    for u in (11, 12, 13, 14, 15, 16):                              # the fire goes down its throat
        for w in (-0.8, 0, 0.8):
            at(u, 0, w, "lava[level=0]" if u < 16 else "magma_block")
    for u, w, n in ((-1.5, 3.6, "blast_furnace[facing=north,lit=true]"), (0, 4, "blast_furnace[facing=north,lit=true]"), (1.6, 4, "smithing_table"), (3.4, 4, "barrel[facing=up,open=false]"), (6, 3.6, "lava_cauldron"), (4, 0.2, "anvil[facing=east]"),
                    (7.4, -3.2, "grindstone[face=floor,facing=east]"), (-2, -2.4, "cauldron"), (9, 3.2, "polished_blackstone")):
        at(u, 1, w, n)
    x, y, z = head_at(4.5, 13, 0)
    hang(c, np.round(x), next((k for k in range(9, 22) if c.solid(x, k, z)), 14), np.round(z), 1)
    for w in (-1.7, 1.7):                                           # breathing
        at(25.6, 5.0, w, "hay_block[axis=y]")
        at(25.6, 6.0, w, "campfire[lit=true,signal_fire=true,facing=north,waterlogged=false]")
    # in at the cheek, on the side the village is
    for u in (2, 3, 4):
        for w in np.arange(-10, -4, 0.5):
            for v in (1, 2, 3, 4):
                if not (v == 4 and u != 3):
                    at(u, v, w, "air")
        for w in np.arange(-11, -5, 0.5):
            x, y, z = head_at(u, 0, w)
            c.set(x, 1, z, "polished_blackstone_bricks" if h3(x, 3, z) > 0.4 else "blackstone")
    for u in (1, 5):
        for v in (1, 2, 3, 4):
            at(u, v, -8.4, "stripped_dark_oak_log[axis=y]")
        x, y, z = head_at(u, 5, -9.4)
        c.set(x, y, z, "dark_oak_slab[type=bottom]")
        hang(c, np.round(x), np.round(y), np.round(z), 0)
    for u in np.arange(0, 6.1, 0.5):
        for w in (-8.4, -9.4, -10.2):
            at(u, 5 if w > -9 else 4.5, w, "dark_oak_slab[type=bottom]" if w < -9 else "dark_oak_slab[type=top]", "air")
    x, y, z = (int(np.round(v)) for v in head_at(-3, 1, 0.6))
    c.note("chest", "forge", x, y, z, "south")
    x, y, z = head_at(3, 1, -13)
    c.note("folk", "tobb", np.round(x), G(c, x, z), np.round(z), 6)


# ------------------------------------------------------------------ the water

def harbour(c):
    # boards along the shore, on posts
    for x in range(-13, 27):
        for z in range(4, 18):
            s = c.shore[x + R, z + R]
            if -2.6 < s < 1.4 and not c.get(x, 1, z).startswith("bone"):
                if G(c, x, z) > 1:
                    for y in range(1, G(c, x, z)):
                        c.set(x, y, z, "air")
                    c.h[x + R, z + R] = 1
                c.set(x, 0, z, "spruce_planks" if (x + z) % 5 else "stripped_spruce_log[axis=x]")
                c.walked.add((x, z))
                if s < -1.2 and (x * 3 + z) % 5 == 0:
                    for y in range(-1, LOW, -1):
                        if c.solid(x, y, z):
                            break
                        c.set(x, y, z, "spruce_log[axis=y]")
                    if (x + z) % 2 == 0:
                        c.set(x, 1, z, "spruce_fence")
                        if (x * 3 + z) % 4 == 0:
                            c.set(x, 2, z, "lantern")
    for z in range(9, 31):                                          # the long jetty
        for x in (3, 4, 5):
            if not c.solid(x, 0, z):
                c.set(x, 0, z, "spruce_planks" if z % 6 else "stripped_spruce_log[axis=x]")
            c.walked.add((x, z))
        if z % 5 == 0:
            for x in (2, 6):
                for y in range(1, -8, -1):
                    if y < 0 and c.solid(x, y, z):
                        break
                    c.set(x, y, z, "spruce_log[axis=y]" if y < 1 else "spruce_fence")
                c.set(x, 2, z, "lantern") if z % 10 == 0 else None
    for x, z in ((3, 29), (5, 27), (3, 22), (5, 16)):
        c.set(x, 1, z, "barrel[facing=up,open=false]")
    c.set(5, 1, 28, "barrel[facing=east,open=false]")
    # fish traps, and the troughs they fill
    for x in (-8, -6, -4):
        z = next((z for z in range(6, 20) if c.shore[x + R, z + R] < -2.6), 12)
        c.set(x, -1, z, "skyborne:fish_trap[waterlogged=true]")
        c.set(x, 0, z, "@F")
    # a rack of drying fish
    for x in range(12, 18):
        g = G(c, x, 5)
        if x in (12, 17):
            c.fill(x, g, 5, x, g + 2, 5, "spruce_fence")
        c.set(x, g + 2, 5, "spruce_fence")
        if x not in (12, 17):
            c.set(x, g + 1, 5, "iron_chain[axis=y]" if x % 2 else "iron_chain[axis=y]")


def ship(c, x, z, long=21):
    """Moored at the jetty with its sail up, looking out to sea."""
    for i in range(long + 1):
        t = i / long * 2 - 1                                        # -1 stern, 1 bow, which is south
        half = 3.3 * max(0, 1 - abs(t) ** 2.6) ** 0.7
        lift = 3.6 * abs(t) ** 4
        zz = z - long // 2 + i
        for w in range(-4, 5):
            if abs(w) > half + 0.2:
                continue
            deep = -1 + lift * 0.75 + (1.3 if abs(w) > half - 0.9 else 0)
            gun = 1.2 + lift
            side = abs(w) > half - 0.95
            for y in range(int(round(deep)), int(round(gun)) + 1):
                if side or y <= round(deep):
                    c.set(x + w, y, zz, "dark_oak_planks" if y >= round(gun) else "spruce_planks" if (y % 2) else "stripped_spruce_wood[axis=z]")
                else:
                    c.set(x + w, y, zz, "air")
            if not side:
                c.set(x + w, 0, zz, "spruce_slab[type=bottom]" if abs(t) < 0.75 else "spruce_planks")
        if abs(t) < 0.62 and i % 2 == 0:
            for s in (-1, 1):
                c.set(x + s * (round(half) + 1), 1, zz, f"{('dark_oak', 'mangrove', 'birch')[i // 2 % 3]}_trapdoor[facing={'east' if s > 0 else 'west'},half=top,open=true,powered=false,waterlogged=false]", "air")
    for e, s in ((z + long // 2 + 1, 1), (z - long // 2 - 1, -1)):   # its own dragon, at both ends
        neck = bezier((x, 3, e - s), (x, 6, e + s * 0.5), (x, 7.5, e + s * 0.4), (x, 9.4, e - s * 0.4), n=30)
        c.tube(neck, [0.62, 0.55], lambda *q: "stripped_dark_oak_log[axis=y]")
        if s > 0:
            c.set(x, 10, e, stairs("dark_oak", "north"))
            c.set(x, 9, e + 1, "dark_oak_slab[type=top]")
            c.set(x, 10, e - 1, "dark_oak_fence")
    c.fill(x, 1, z, x, 15, z, "stripped_spruce_log[axis=y]")
    c.set(x, 16, z, "lantern")
    c.fill(x - 5, 14, z, x + 5, 14, z, "stripped_dark_oak_log[axis=x]")
    for w in range(-5, 6):                                          # the sail, full
        for y in range(5, 14):
            out = 1.9 * np.sin((y - 4) / 10 * np.pi) * np.cos(w / 6 * np.pi / 2)
            c.set(x + w, y, z + 1 + int(round(out)), "red_wool" if (w + 55) // 2 % 2 else "white_wool", "air")


def lantern_tree(c, x, z):
    """An island with one tree on it. Somebody hung a light in it once, and then everybody did."""
    for i in range(-8, 9):
        for j in range(-8, 9):
            q = np.hypot(i, j * 1.1) + (noise(x + i, z + j, 3, 61) - 0.5) * 2.4
            if q < 6.6:
                H = 1 + int(q < 5.2) + int(q < 2.8)
                X, Z = x + i, z + j
                for y in range(-8, H):
                    c.set(X, y, Z, "grass_block" if y == H - 1 and H > 1 else "sand" if H == 1 and y > -2 else "dirt" if y > H - 4 else "stone")
                c.h[X + R, Z + R] = H
                if H > 1 and h3(X, 5, Z) > 0.45:
                    c.set(X, H, Z, f"pink_petals[facing=north,flower_amount={1 + int(h3(X, 6, Z) * 4)}]")
    wood = lambda X, Y, Z, d, t: f"cherry_log[axis={'xyz'[int(np.argmax(np.abs(d)))]}]"
    c.tube(bezier((x, 2, z), (x + 1.5, 7, z - 1), (x - 1, 12, z), (x, 15, z), n=50), [2.1, 1.3, 1.1], wood)
    for a in range(5):                                              # roots
        q = a * 1.257 + 0.4
        c.tube([(x, 4, z), (x + 3 * np.cos(q), 2.6, z + 3 * np.sin(q)), (x + 4.5 * np.cos(q), 1.4, z + 4.5 * np.sin(q))], [0.8, 0.5], wood)
    puffs = [(0, 18, 0, 5.5, 3.4)]
    for a, (rad, y, s) in enumerate(((7, 14, 4.2), (6.5, 16, 4.0), (7.5, 13, 4.4), (6, 17, 3.8), (7.2, 14.5, 4.2), (6.4, 12.5, 3.6))):
        q = a * 1.047 + 0.3
        ex, ez = rad * np.cos(q), rad * np.sin(q)
        c.tube(bezier((x, 9 + a % 3, z), (x + ex * 0.6, y - 2, z + ez * 0.6), (x + ex, y, z + ez), n=24), [0.95, 0.5], wood)
        puffs.append((ex, y + 1, ez, s, s * 0.62))
    for px, py, pz, a, b in puffs:
        for i in range(-7, 8):
            for j in range(-5, 6):
                for k in range(-7, 8):
                    q = (i / a) ** 2 + (j / b) ** 2 + (k / a) ** 2
                    if q < 1 - 0.28 * h3(px + i, j, pz + k):
                        c.set(x + px + i, py + j, z + pz + k, "cherry_leaves[distance=1,persistent=true,waterlogged=false]", "air")
    for n in range(22):
        q, rad = n * 2.4, 2.8 + 6.4 * h3(n, 71)
        X, Z = int(round(x + rad * np.cos(q))), int(round(z + rad * np.sin(q)))
        y = next((y for y in range(6, 22) if c.get(X, y, Z).startswith("cherry_leaves")), None)
        if y:
            hang(c, X, y, Z, int(h3(n, 72) * 4), "soul_lantern" if n % 7 == 3 else "lantern")
    # somebody sleeps in the top of it
    for i in range(-4, 5):
        for k in range(-4, 5):
            if np.hypot(i, k) < 4.4:
                c.set(x + i, 20, z + k, "cherry_planks" if np.hypot(i, k) < 3.4 else "cherry_slab[type=top]")
                for y in range(21, 32):
                    c.set(x + i, y, z + k, "air")
    home(c, 8, x, 21, z, yaw=180, hay=((2, -1), (2, 0), (2, 1), (-2, 1), (-2, 0), (-2, -1), (1, 2), (0, 2)), fire=((3, -2), (-3, -2), (0, -3), (-1, 3)), hoard=((3, 1), (-3, 1), (3, 0), (-3, 0), (1, 3), (2, 2), (-2, 2)), best=(0, 3), food=(2, -2), bed="pink_wool")


# ------------------------------------------------------------------ nine homes, one for each of them

def home(c, i, x, y, z, yaw, hay, fire, hoard, best, food, bed=None):
    """What any dragon wants, laid out round a roost. Letters because who lives here decides what's really there."""
    c.set(x, y, z, "skyborne:roost")
    for n, (a, b) in enumerate(hay):
        c.set(x + a, y, z + b, f"@Y{i}" if not bed or n % 3 else bed)
    for a, b in fire:
        c.set(x + a, y, z + b, f"@W{i}")
    for a, b in hoard:
        c.set(x + a, y, z + b, f"@H{i}")
    c.set(x + best[0], y, z + best[1], f"@B{i}")
    c.set(x + food[0], y, z + food[1], f"@F{i}")
    c.note("roost", i, x, y, z, yaw)


def pad(c, x, z, y, rad, stuff, clear=9, under=None):
    """A level place, held up if it has to be."""
    for i in range(-int(rad) - 1, int(rad) + 2):
        for j in range(-int(rad) - 1, int(rad) + 2):
            X, Z = x + i, z + j
            if np.hypot(i, j) > rad + (h3(X, 9, Z) - 0.5) * 0.9:
                continue
            for k in range(clear):
                if not c.get(X, y + k, Z).startswith(("bone", "calcite")):
                    c.set(X, y + k, Z, "air")
            c.set(X, y - 1, Z, stuff(X, Z) if callable(stuff) else stuff)
            for k in range(y - 2, max(LOW, y - 16), -1):
                if c.solid(X, k, Z):
                    break
                c.set(X, k, Z, under(X, k, Z) if under else rock(X, k, Z))
            c.h[X + R, Z + R] = y
            c.walked.add((X, Z))


def crag(c, x, z, y, rad, stuff=rock, down=18):
    """What a ledge stands on: wider and rougher the further down it goes, so that it grew there."""
    for k in range(1, down):
        w = rad - 0.6 + k * 0.34
        for i in range(-int(w) - 3, int(w) + 4):
            for j in range(-int(w) - 3, int(w) + 4):
                X, Z = x + i, z + j
                edge = w + (noise(X * 1.0, Z + k * 0.6, 4, 131) - 0.5) * (1.5 + k * 0.45)
                if np.hypot(i, j) <= edge and c.get(X, y - 1 - k, Z) in ("", "air", "short_grass", "fern"):
                    c.set(X, y - 1 - k, Z, "grass_block" if np.hypot(i, j) > edge - 1.2 and k > 3 and h3(X, k, Z) > 0.55 else stuff(X, y - 1 - k, Z))


STAND = dict(hay=((-2, -1), (-2, 0), (-2, 1), (2, -1), (2, 0), (2, 1), (-1, 2), (1, 2)), fire=((-3, -3), (3, -3), (-3, 3), (3, 3)), hoard=((-1, 3), (0, 3), (1, 3), (-2, 3), (2, 3), (-3, 2), (3, 2)), best=(0, 4), food=(0, -3))


def turned(d, way):
    """The same furniture, with its back to somewhere else. 'south' is as written."""
    f = {"south": lambda a, b: (a, b), "north": lambda a, b: (-a, -b), "east": lambda a, b: (b, a), "west": lambda a, b: (-b, a)}[way]
    return {k: tuple(f(*q) for q in v) if isinstance(v[0], tuple) else f(*v) for k, v in d.items()}


def homes(c):
    # 0 nightglide: outside, on the far side of the neck, where it can see everything and nobody can see it
    x, z = (int(round(v)) for v in ring(-97, CURVE + 11))
    crag(c, x, z, 8, 5.4, down=20)
    pad(c, x, z, 8, 5.4, lambda X, Z: "deepslate_tiles" if h3(X, 1, Z) > 0.4 else "cobbled_deepslate")
    for i in range(-5, 6):
        for k in range(8):
            X, Z = x + 5, z + i
            if c.solid(X, 8 + k, Z) and h3(X, k, Z) > 0.55:
                c.set(X, 8 + k, Z, "amethyst_block" if h3(X, k, Z + 3) > 0.7 else "smooth_basalt")
    home(c, 0, x, 8, z, yaw=90, bed="blue_wool", **turned(STAND, "east"))
    for i in (-4, 4):
        post(c, x - 2, z + i, 8, 2, "polished_blackstone_wall", "soul_lantern")
    # 1 cinderhorn: next to the forge, for the company and the coal
    x, z = -26, 22
    y = max(2, G(c, x, z))
    pad(c, x, z, y, 5.6, lambda X, Z: ("blackstone", "magma_block", "basalt[axis=y]", "blackstone", "gravel", "polished_blackstone")[int(h3(X, 1, Z) * 6)])
    home(c, 1, x, y, z, yaw=0, bed="orange_wool", **turned(STAND, "north"))
    for i, j in ((-5, 1), (5, 0), (-4, -4), (4, -4)):
        t = 2 + int(h3(i, j) * 4)
        for k in range(t):
            c.set(x + i, y + k, z + j, "basalt[axis=y]")
        c.set(x + i, y + t, z + j, "magma_block" if t % 2 else "polished_blackstone_slab[type=bottom]")
    # 2 tidewyrm: where the sea comes in under the tail
    x, z = (int(round(v)) for v in ring(126, CURVE - 2))
    for i in range(-16, 17):
        for j in range(-16, 17):
            X, Z = x + i, z + j
            a = np.radians(126 - 90)
            along, across = i * np.cos(a) + j * np.sin(a), -i * np.sin(a) + j * np.cos(a)
            if abs(across) < 5.2 - 0.012 * along ** 2 + (noise(X, Z, 3, 81) - 0.5) * 1.5:
                for y in range(-4, 12):
                    n = c.get(X, y, Z)
                    if y < 8 - abs(across) * 0.6 or np.hypot(along, across) < 5.5:
                        if not n.startswith(("bone", "calcite")):
                            c.set(X, y, Z, "water" if y < 0 else "air")
                c.set(X, -5, Z, "prismarine" if h3(X, 1, Z) > 0.6 else "gravel")
                c.h[X + R, Z + R] = -4
    pad(c, x, z, 1, 4.3, lambda X, Z: "dark_prismarine" if h3(X, 1, Z) > 0.6 else "prismarine_bricks", clear=8, under=lambda X, Y, Z: "prismarine")
    home(c, 2, x, 1, z, yaw=-90, bed="cyan_wool", hay=((-1, 2), (0, 2), (1, 2), (-1, -2), (0, -2), (1, -2), (2, 1), (2, -1)), fire=((-3, 1), (-3, -1), (3, 1), (3, -1)), hoard=((2, 2), (-2, 2), (2, -2), (-2, -2), (3, 2), (3, 0), (0, 3)), best=(3, -2), food=(-3, 0))
    for i, j in ((-3, 2), (-3, -2), (1, 3), (1, -3)):
        c.set(x + i, 1, z + j, "sea_lantern")
    # 3 rimeback: up on the shoulder, where the snow stays
    x, z = (int(round(v)) for v in ring(-75, CURVE + 4))
    y = 24
    crag(c, x, z, y, 5.6)
    pad(c, x, z, y, 5.6, lambda X, Z: "packed_ice" if h3(X, 1, Z) > 0.72 else "snow_block")
    home(c, 3, x, y, z, yaw=60, bed="light_blue_wool", **turned(STAND, "west"))
    for i in range(-13, 14):
        for j in range(-13, 14):
            X, Z, q = x + i, z + j, np.hypot(i, j)
            g = c.top(X, Z, 40)
            if q < 13 and 14 < g < 36 and h3(X, 2, Z) > (q - 6) / 8:
                n = c.get(X, g - 1, Z)
                if n in ("grass_block", "moss_block", "stone", "andesite", "tuff", "dirt", "mossy_cobblestone", "cobblestone"):
                    c.set(X, g - 1, Z, "snow_block" if q < 8 else n if n != "grass_block" else "snow_block")
                    if q > 5:
                        c.set(X, g, Z, f"snow[layers={1 + int(h3(X, 3, Z) * 3)}]", "air")
    # 4 twinstorm: the top of everything, under a crown of copper
    x, z = (int(round(v)) for v in ring(75, CURVE + 5))
    y = 32
    for i in range(-6, 7):
        for j in range(-6, 7):
            q = np.hypot(i, j)
            if q < 5.7:
                H = y - (0 if q < 4.6 else int(3 + 7 * h3(x + i, 4, z + j)))
                for k in range(H - 1, 14, -1):
                    c.set(x + i, k, z + j, "smooth_basalt" if k == H - 1 else "basalt[axis=y]" if (i * 2 + j) % 5 else "polished_basalt[axis=y]")
                c.h[x + i + R, z + j + R] = H
                c.walked.add((x + i, z + j))
    for i in range(-4, 5):
        for j in range(-4, 5):
            if np.hypot(i, j) < 4.6:
                c.set(x + i, y - 1, z + j, "cut_copper" if h3(x + i, 1, z + j) > 0.5 else "exposed_cut_copper" if h3(x + i, 2, z + j) > 0.4 else "weathered_cut_copper")
    home(c, 4, x, y, z, yaw=-105, bed="yellow_wool", hay=((-1, 2), (0, 2), (1, 2), (2, 1), (2, 0), (2, -1), (-1, -2), (0, -2)), fire=((3, 2), (3, -2), (-3, 1), (-3, -1)), hoard=((2, 2), (2, -2), (3, 1), (3, 0), (3, -1), (1, 3), (1, -3)), best=(4, 0), food=(-2, 2))
    for n in range(7):
        q = n * 0.9 + 0.2
        i, j = 5.2 * np.cos(q), 5.2 * np.sin(q)
        t = 4 + int(5 * h3(n, 91))
        for k in range(-8, t):
            c.set(x + i, y + k, z + j, "waxed_cut_copper" if k < 0 else "waxed_copper_block" if k < 2 else "lightning_rod[facing=up,powered=false,waterlogged=false]" if k == t - 1 else "waxed_exposed_copper" if k < t - 2 else "lightning_rod[facing=up,powered=false,waterlogged=false]", "air" if k < 0 else None)
    # 5 thornquill: a garden nobody else is allowed to weed
    x, z = 17, -23
    y = G(c, x, z)
    pad(c, x, z, y, 5.8, lambda X, Z: "moss_block" if h3(X, 1, Z) > 0.35 else "rooted_dirt")
    home(c, 5, x, y, z, yaw=180, bed="lime_wool", **turned(STAND, "north"))
    for n in range(46):
        q, rad = n * 2.4, 4.6 + 2.2 * h3(n, 95)
        X, Z = int(round(x + rad * np.cos(q))), int(round(z + rad * np.sin(q)))
        if Z > z + 3 and abs(X - x) < 3:
            continue
        g = c.top(X, Z, y + 4)
        if abs(g - y) < 3 and c.get(X, g, Z) in ("", "air"):
            c.set(X, g - 1, Z, "moss_block")
            c.set(X, g, Z, ("sweet_berry_bush[age=3]", "flowering_azalea", "azalea", "flowering_azalea_leaves[distance=1,persistent=true,waterlogged=false]", "pumpkin", "allium", "sweet_berry_bush[age=2]")[int(h3(n, 96) * 7)])
    # 6 duneskate: the sunny side of the tail, with the sand carried up in buckets
    x, z = (int(round(v)) for v in ring(99, CURVE + 3))
    y = 15
    crag(c, x, z, y, 5.7, lambda X, Y, Z: ("sandstone", "smooth_sandstone", "cut_sandstone")[int(Y + h3(X, Y, Z) * 1.2) % 3] if h3(X, Y, Z) > 0.012 * (15 - Y) ** 2 else rock(X, Y, Z))
    pad(c, x, z, y, 5.7, lambda X, Z: "sand" if h3(X, 1, Z) > 0.25 else "smooth_sandstone", under=lambda X, Y, Z: ("sandstone", "smooth_sandstone", "cut_sandstone")[int(Y + h3(X, Y, Z) * 1.2) % 3])
    home(c, 6, x, y, z, yaw=-90, bed="red_wool", **turned(STAND, "east"))
    for i in range(-4, 5):
        for k in (2, 3, 4):
            c.set(x + k, y + 5 - (k - 2) // 2, z + i, "red_wool" if i % 2 else "white_wool")
    for i in (-4, 4):
        for k in range(5):
            c.set(x + 2, y + k, z + i, "acacia_fence")
            c.set(x + 4, y + k, z + i, "acacia_fence") if k < 4 else None
    # 7 mirehood: the wet place under the fall
    x, z = 27, -14
    y = G(c, x, z)
    c.bog = (x, y, z)
    for i in range(-8, 9):
        for j in range(-8, 9):
            X, Z = x + i, z + j
            q = np.hypot(i, j) + (noise(X, Z, 3, 83) - 0.5) * 3
            if q < 7.4 and abs(G(c, X, Z) - y) < 6:
                for k in range(max(y, 0), G(c, X, Z) + 1):
                    if not c.get(X, k, Z).startswith("bone"):
                        c.set(X, k, Z, "air")
                wet = q > 3.6 and noise(X, Z, 4, 84) > 0.30 or 3.6 < q < 5
                c.set(X, y - 1, Z, "water" if wet and q < 6.4 else "mud" if h3(X, 1, Z) > 0.4 else "muddy_mangrove_roots[axis=y]" if h3(X, 2, Z) > 0.4 else "moss_block")
                c.set(X, y - 2, Z, "mud")
                c.set(X, y - 3, Z, "dirt")
                c.h[X + R, Z + R] = y
                c.walked.add((X, Z))
                if wet and q < 6.4 and h3(X, 3, Z) > 0.72:
                    c.set(X, y, Z, "lily_pad")
                elif not wet and q > 4 and h3(X, 3, Z) > 0.6:
                    c.set(X, y, Z, ("fern", "brown_mushroom", "moss_carpet", "firefly_bush")[int(h3(X, 4, Z) * 4)])
    home(c, 7, x, y, z, yaw=135, bed="moss_block", hay=((-2, 0), (2, 0), (-1, -2), (0, -2), (1, -2), (2, -1), (-2, -1), (2, 1)), fire=((-3, 1), (3, 1), (-2, 2), (2, 2)), hoard=((-3, 0), (3, 0), (-3, -1), (3, -1), (-2, -2), (2, -2), (0, -3)), best=(-1, -3), food=(0, 3))


def fall(c):
    """Off its hip, into the bog, and away through the grass to the harbour."""
    bx, by, bz = c.bog
    deg = 70.5
    for d in np.arange(-3, -20, -0.3):                              # a groove down the side of the hill
        X, Z = ring(deg, CURVE + d)
        for w in np.arange(-1.5, 1.6, 0.5):
            tx, tz = X + w * np.cos(np.radians(deg)), Z + w * np.sin(np.radians(deg))
            g = c.top(tx, tz, 27)
            if g > by + 1 and not c.get(tx, g - 1, tz).startswith(("bone", "calcite", "basalt", "cut", "exposed", "weath")):
                edge = abs(w) > 0.8
                c.set(tx, g - 1, tz, rock(int(tx), g, int(tz)) if edge else "water" if not edge else None)
    line = bezier((bx - 4, bz + 3), (18, -6), (22, 2), (15, 6), (13, 12), n=160)
    low = by
    for X, Z in line:
        for w in ((0, 0), (1, 0), (0, 1)):
            x, z = int(round(X)) + w[0], int(round(Z)) + w[1]
            if c.shore[x + R, z + R] < 0 or c.get(x, G(c, x, z) - 1, z).startswith(("water", "spruce")):
                continue
            g = G(c, x, z)
            low = min(low, g)
            for y in range(low, g + 1):
                c.set(x, y, z, "air")
            c.set(x, low - 1, z, "water")
            c.set(x, low - 2, z, "gravel" if h3(x, 1, z) > 0.5 else "clay")
            c.h[x + R, z + R] = low
            c.walked.add((x, z))
            c.stream.add((x, z))


# ------------------------------------------------------------------ under the wing

def market(c):
    # the fire where it gets told
    x, z = -17, 1
    y = G(c, x, z)
    pad(c, x, z, y, 6.2, lambda X, Z: stones(X, 0, Z) if h3(X, 1, Z) > 0.35 else "gravel", clear=5)
    c.set(x, y - 1, z, "netherrack")
    for i, j in ((0, 0), (1, 0), (0, 1), (-1, 0), (0, -1)):
        c.set(x + i, y, z + j, "campfire[lit=true,signal_fire=false,facing=north,waterlogged=false]")
    for n in range(16):
        q = n * np.pi / 8
        if n % 4 == 0:
            continue
        i, j = int(round(4.3 * np.cos(q))), int(round(4.3 * np.sin(q)))
        c.set(x + i, y, z + j, stairs("spruce", facing(i, j)))
    c.note("folk", "maren", x + 3, y, z + 4, 14)
    # stalls
    for n, (sx, sz, col, goods) in enumerate(((-29, -6, 4, "hay_block[axis=y]"), (-30, 3, 1, "barrel[facing=up,open=false]"), (-12, -11, 2, "melon"), (-25, 12, 8, "pumpkin"))):
        g = G(c, sx, sz)
        for i in range(-2, 3):
            for j in range(-1, 2):
                for k in range(g, g + 5):
                    c.set(sx + i, k, sz + j, "air")
                footing(c, sx + i, sz + j, g - 1)
                c.set(sx + i, g - 1, sz + j, "spruce_planks")
                c.set(sx + i, g + 3 if j else g + 3, sz + j, f"@D{col}" if i % 2 else "white_wool")
            c.set(sx + i, g, sz + 1, goods if i % 2 == 0 else "spruce_trapdoor[facing=south,half=top,open=false,powered=false,waterlogged=false]")
        for i in (-2, 2):
            for j in (-1, 1):
                c.fill(sx + i, g, sz + j, sx + i, g + 2, sz + j, "spruce_fence")
        c.set(sx, g + 2, sz, "lantern[hanging=true]")
    # lights off the canvas, at all sorts of heights
    n = 0
    for k in range(400):
        X, Z = int(-36 + 38 * h3(k, 101)), int(-18 + 34 * h3(k, 102))
        y = next((y for y in range(12, 46) if c.get(X, y, Z).endswith("_wool") or c.get(X, y, Z).startswith("@D")), None)
        if y is None or c.solid(X, y - 1, Z) or any(abs(X - a) + abs(Z - b) < 5 for a, b in c.lamps):
            continue
        c.lamps.append((X, Z))
        hang(c, X, y, Z, 2 + int(h3(k, 103) * min(9, max(1, y - 13))), "soul_lantern" if k % 9 == 0 else "lantern")
        n += 1
        if n > 22:
            break
    # the pole that holds the wrist up, and what's on top of it
    wx, wy, wz = WRIST
    px, pz = wx - 2, wz - 2
    g = G(c, px, pz)
    top = wy + 4
    for y in range(g - 1, top):
        if not c.get(px, y, pz).startswith("bone"):
            c.set(px, y, pz, "stripped_spruce_log[axis=y]")
    for y in range(g, top + 1):
        c.set(px, y, pz - 1, "ladder[facing=north,waterlogged=false]")
        if not c.solid(px, y, pz):
            c.set(px, y, pz, "stripped_spruce_log[axis=y]")
    for i in range(-4, 5):
        for j in range(-4, 5):
            q = np.hypot(i, j)
            if q < 4.3 and not (i == 0 and j == -1):
                c.set(px + i, top, pz + j, "spruce_planks" if q < 3.4 else "dark_oak_planks")
                for k in range(1, 5):
                    c.set(px + i, top + k, pz + j, "air")
                if q > 3.4 and not (abs(i) < 2 and j > 0):
                    c.set(px + i, top + 1, pz + j, "spruce_fence")
                    if (i, j) in ((-3, -3), (3, -3), (-3, 3), (3, 3)):
                        c.set(px + i, top + 2, pz + j, "lantern")
    c.set(px + 2, top + 1, pz + 1, "campfire[lit=true,signal_fire=false,facing=north,waterlogged=false]")
    c.set(px + 2, top + 2, pz + 1, "skyborne:updraft_vent[lit=true]")


def goat_run(c):
    """Four baskets in the open, and the bell."""
    for team, (x, z, t) in enumerate(((8, -9, 7), (-2, 21, 9), (-7, -27, 8), (23, -6, 8))):
        g = max(G(c, x, z), 0)
        for y in range(G(c, x, z), g + t):
            c.set(x, y, z, "spruce_log[axis=y]" if y < g + t - 1 else "stripped_spruce_log[axis=y]")
        c.set(x, g + t, z, f"skyborne:goat_basket[team={team}]")
        for a, b in STEP.values():
            c.set(x + a, g, z + b, "spruce_fence", "air") if g else None
    x, z = -2, -3
    g = G(c, x, z)
    for i in (-1, 1):
        c.fill(x + i, g, z, x + i, g + 3, z, "stripped_spruce_log[axis=y]")
    c.fill(x - 2, g + 4, z, x + 2, g + 4, z, "dark_oak_slab[type=bottom]")
    c.set(x, g + 3, z, "stripped_dark_oak_log[axis=x]")
    c.set(x, g + 2, z, "bell[attachment=ceiling,facing=north,powered=false]")
    c.note("bell", x, g + 2, z)


def yard(c):
    """Something to breathe fire at, among the bare ribs."""
    for n, deg in enumerate((50, 55, 60)):
        X, Z = (int(round(v)) for v in ring(deg, CURVE + 5))
        c.set(X, FLOOR, Z, "hay_block[axis=y]")
        c.set(X, FLOOR + 1, Z, "target[power=0]")
        X, Z = (int(round(v)) for v in ring(deg - 2, CURVE - 4))
        c.note("dummy", X, FLOOR, Z, 45)


def back_walk(c):
    """Up over the shoulder and along its spine, for the view."""
    for deg in np.arange(-78, 71, 0.4):
        for d in (2.6, 3.4, 4.2):
            X, Z = (int(round(v)) for v in ring(deg, CURVE + d))
            if abs(deg) < 63:
                y = int(round(np.interp(abs(deg), (0, HALL, 50, 63), (33, 29, 27, 25))))
            else:
                continue
            for k in range(1, 4):
                if not c.get(X, y + k - 1, Z).startswith(("bone", "calcite")):
                    c.set(X, y + k - 1, Z, "air")
            c.set(X, y - 1, Z, "spruce_planks" if h3(X, 1, Z) > 0.3 else "stripped_spruce_wood[axis=y]")
            c.walked.add((X, Z))
            if d == 4.2 and int(round(deg * 2.5)) % 14 == 0:
                c.set(X, y, Z, "spruce_fence")
                c.set(X, y + 1, Z, "lantern")


def ways(c):
    path(c, [(0, -29), (1, -18), (-3, -8), (2, 2), (3, 9)], 1.9)
    path(c, [(-1, -8), (-8, -3), (-15, -1)], 1.5)
    path(c, [(-20, 3), (-24, 8), (-22, 15), (-24, 21), (-28, 25)], 1.5)
    path(c, [(-20, -3), (-28, -14), (-31, -25), (-30, -33)], 1.5)
    path(c, [(3, -7), (12, -8), (20, -7), (26, -4)], 1.4)
    path(c, [(4, -16), (12, -20), (17, -20)], 1.2)
    path(c, [(8, 6), (18, 6), (24, 8), (28, 12)], 1.4)
    # up to the shelves
    ramp(c, (-25, G(c, -25, 0), 7), (-31, 6, 7), 1)
    ramp(c, (22, G(c, 22, 8), 8), (28, 7, 8), 1)
    c.note("arrive", 2, G(c, 2, 4), 4)


def dam(c):
    """Water stays where it's put, until somebody digs. What it would run out into is banked up, except down a step to more water."""
    wet = [i for i, n in enumerate(c.names) if n == "water"]
    open_ = lambda n: n == "air" or n.split("[")[0] in ("short_grass", "fern", "lily_pad", "moss_carpet", "brown_mushroom", "firefly_bush")
    left = 0
    for x, y, z in np.argwhere(np.isin(c.g, wet)):
        X, Y, Z = x - R, y + LOW, z - R
        if open_(c.get(X, Y - 1, Z)):
            c.set(X, Y - 1, Z, "stone")
            left += 1
        for a, b in STEP.values():
            if open_(c.get(X + a, Y, Z + b)) and c.get(X + a, Y - 1, Z + b) != "water":
                c.set(X + a, Y, Z + b, "mossy_cobblestone" if h3(X, Y, Z) > 0.6 else "moss_block" if Y >= 0 else "sand")
                if c.get(X + a, Y + 1, Z + b) in ("lily_pad",):
                    c.set(X + a, Y + 1, Z + b, "air")
                left += 1
    return left


def lights(c):
    # all down its back, so that you can see what it is from a long way off, and so can anybody trying to get home
    for p in c.tips:
        x, z = int(round(p[0])), int(round(p[2]))
        y = c.top(x, z)
        if c.get(x, y - 1, z).startswith(("bone", "calcite", "moss", "mossy")):
            c.set(x, y, z, "lantern")
    for x, z in ((3, -24), (-3, -17), (4, -13), (-6, -7), (5, 1), (11, 5), (19, -9), (9, -21), (-24, -11), (-29, -20), (-27, 9), (-21, 18), (24, 5)):
        g = c.top(x, z, 14)
        if not c.solid(x, g, z) and c.get(x, g - 1, z) in ("grass_block", "moss_block", "dirt_path", "gravel", "coarse_dirt", "dirt"):
            post(c, x, z, g, 2)
    b = c.light
    c.set(b[0], b[1] + 6, b[2], "shroomlight")                      # the light on the end of its tail
    for a, d in STEP.items():
        c.set(b[0] + d[0], b[1] + 6, b[2] + d[1], f"copper_trapdoor[facing={a},half=bottom,open=true,powered=false,waterlogged=false]")
    c.set(b[0], b[1] + 7, b[2], "waxed_cut_copper_slab[type=bottom]")
    c.set(b[0], b[1] + 5, b[2], "waxed_cut_copper_slab[type=top]")
    for k in range(8, 13):
        c.set(b[0], b[1] + k, b[2], "iron_chain[axis=y]", "air")


def course(c):
    """Rings: in past its nose, under the wing, in between the ribs, round the fire where its heart was, and out over its tail."""
    for x, y, z, way in ((3, 13, 70, "north"), (3, 10, 50, "north"), (-1, 12, 33, "north"), (-10, 13, 18, "north"), (-17, 14, 6, "north"), (-22, 14, -8, "north"), (-29, 15, -23, "north"), (-29, 15, -36, "east"), (-15, 16, -44, "east"), (15, 16, -44, "east"), (30, 15, -35, "east"),
                         (32, 17, -23, "south"), (30, 26, -4, "south"), (40, 28, 12, "south"), (40, 22, 36, "south"), (24, 16, 56, "west")):
        for k in range(8):
            if c.get(x, y, z) in ("", "air"):
                break
            y += 1
        c.set(x, y, z, f"skyborne:gale_ring[facing={way}]")


def spruce(c, x, z, tall):
    g = c.top(x, z, 40)
    if c.get(x, g - 1, z) not in ("grass_block", "moss_block", "snow_block") or c.get(x, g, z) not in ("", "air") and not c.get(x, g, z).startswith("snow["):
        return
    c.fill(x, g, z, x, g + tall - 1, z, "spruce_log[axis=y]")
    for k in range(2, tall + 2):
        rad = (tall + 2 - k) * 0.36 * (1.0 if k % 2 else 0.62) + 0.4
        for i in range(-4, 5):
            for j in range(-4, 5):
                if np.hypot(i, j) <= rad:
                    c.set(x + i, g + k, z + j, "spruce_leaves[distance=1,persistent=true,waterlogged=false]", "air")


def grow(c):
    """What came up by itself."""
    n = 0
    for k in range(900):
        q, rad = 360 * h3(k, 111) - 180, CURVE + 6 + 12 * h3(k, 112)
        if -154 > q or q > 150 or abs(q) < 48 and rad < CURVE + 11 or abs(q + 97) < 12 or abs(q - 99) < 10 or abs(abs(q) - 75) < 9 or abs(q - 126) < 12:
            continue
        x, z = (int(round(v)) for v in ring(q, rad))
        if any(np.hypot(x - a, z - b) < 5 for a, b in c.trees) or (x, z) in c.walked:
            continue
        g = c.top(x, z, 40)
        if g < 2 or max(abs(c.top(x + a, z + b, 40) - g) for a, b in STEP.values()) > 1:
            continue
        c.trees.append((x, z))
        spruce(c, x, z, 6 + int(5 * h3(k, 113)))
        n += 1
        if n > 26:
            break
    for x in range(-R, R + 1):
        for z in range(-R, R + 1):
            if not c.ours[x + R, z + R]:
                continue
            for g in {c.top(x, z, 45), c.h[x + R, z + R]}:
                n, over = c.get(x, g - 1, z), c.get(x, g, z)
                if n not in ("grass_block", "moss_block") or over not in ("", "air") or (x, z) in c.walked:
                    continue
                r, bed = h3(x, 121, z), noise(x, z, 5, 122)
                if r < 0.16:
                    c.set(x, g, z, "short_grass")
                elif r < 0.20:
                    c.set(x, g, z, "fern")
                elif r < 0.30 and bed > 0.55:
                    c.set(x, g, z, ("dandelion", "oxeye_daisy", "cornflower", "azure_bluet", "poppy", "allium")[int(noise(x, z, 8, 123) * 5.99)])
                elif r > 0.985:
                    c.set(x, g, z, "azalea" if r > 0.993 else "bush")
    # moss and creepers on the bones
    for x, y, z in np.argwhere(np.isin(c.g, [i for i, n in enumerate(c.names) if n.startswith("bone")])):
        X, Y, Z = x - R, y + LOW, z - R
        if Y > 3 and c.get(X, Y + 1, Z) in ("", "air") and h3(X, Y, Z + 5) > 0.93:
            c.set(X, Y + 1, Z, "moss_carpet")


def village(c):
    c.walked, c.stream, c.houses, c.lamps, c.trees = set(), set(), [], [], []
    hall_front(c)
    hall_inside(c)
    forge(c)
    homes(c)
    fall(c)
    market(c)
    lantern_tree(c, 21, 27)
    harbour(c)
    ship(c, 11, 24)
    yard(c)
    back_walk(c)
    ways(c)
    # the shelf under the neck
    house(c, -36, -3, 6, "z", 9, 7, "east", "blue", "turf", inside=("bookshelf", "crafting_table"), bed="orange")
    house(c, -35, 13, 6, "z", 7, 5, "east", "yellow", "shingle", bed="yellow")
    # the shelf along the tail
    house(c, 35, -5, 7, "z", 9, 7, "west", "red", "turf", inside=("cartography_table", "lectern[facing=west,has_book=false,powered=false]"), bed="green")
    house(c, 35, 5, 7, "z", 7, 7, "west", "lime", "shingle", inside=("loom[facing=west]",), bed="blue")
    house(c, 33, 15, 7, "z", 7, 5, "west", "tar", "turf", bed="white")
    # on the green, and on legs in the water
    boat_house(c, 17, 1, 2)
    house(c, -13, -20, G(c, -13, -20), "x", 9, 7, "south", "lime", "turf", inside=("smoker[facing=south,lit=true]", "composter[level=8]"), bed="brown")
    house(c, 27, 17, 2, "x", 7, 5, "west", "red", "shingle", stilts=True, bed="cyan")
    house(c, 29, 24, 2, "x", 7, 5, "north", "yellow", "shingle", stilts=True, bed="light_blue")
    bridge(c, (5, 1, 26), (15, 2, 27), sag=0.4)
    goat_run(c)
    course(c)
    lights(c)
    for who, x, z, roam in (("isla", 14, 7, 8), ("oren", 24, -8, 8), ("pip", -12, 6, 22)):
        c.note("folk", who, x, c.top(x, z, 9), z, roam)
    for x, z in ((-5, -44), (6, -40), (-24, -4), (30, 10)):
        c.note("villager", x, c.top(x, z, 9), z)
    while dam(c):
        pass
    grow(c)
