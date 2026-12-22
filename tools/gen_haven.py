"""
Haven: a village that grew up in the bones of a dragon that lay down one night and never got up again.

    python3 tools/gen_haven.py                      builds it, checks it and writes what the game reads
    python3 tools/gen_haven.py look out.jpg "6,60,112,180,32" "4,16,60,180,10,75@21"
                                                    and takes pictures: x,y,z,yaw,pitch[,field of view][@hour]

The dragon is in haven/bones.py, what people have done to it since is in haven/village.py. x is east and z is south, y 0 is the
first block above the water, and its mouth is in the south; the game turns the whole thing round so that that's where the sea is.
"""
import gzip, io, os, re, struct, sys, time

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "haven"))
import dark
from village import *

OUT = os.path.join(ROOT, "src/main/resources/data/skyborne/haven/haven.bin")
EDGE = 14                               # how far outside it the land is eased up or down to meet it
FAR = R + EDGE


def tidy(c):
    """Nothing that hangs off nothing, and nothing planted in the air."""
    held = re.compile(r"(lantern|chain|bell)")
    for _ in range(3):
        for x, y, z in np.argwhere(np.isin(c.g, [i for i, n in enumerate(c.names) if n.startswith(("lantern", "soul_lantern", "iron_chain[axis=y", "candle", "lily_pad", "moss_carpet", "snow[")) or n.split("[")[0] in PLANTS])):
            X, Y, Z = x - R, y + LOW, z - R
            n = c.get(X, Y, Z)
            if "hanging=true" in n or n.startswith("iron_chain"):
                ok = c.solid(X, Y + 1, Z)
            elif n == "lily_pad":
                ok = c.get(X, Y - 1, Z).startswith("water")
            elif n.split("[")[0] in PLANTS:
                ok = c.get(X, Y - 1, Z).split("[")[0] in ("grass_block", "moss_block", "dirt", "podzol", "mud", "muddy_mangrove_roots", "rooted_dirt", "coarse_dirt")
            else:
                ok = c.solid(X, Y - 1, Z) and not c.get(X, Y - 1, Z).split("[")[0] in PLANTS
            if not ok:
                c.set(X, Y, Z, "air")


PLANTS = {"short_grass", "fern", "dandelion", "oxeye_daisy", "cornflower", "azure_bluet", "poppy", "allium", "azalea", "flowering_azalea", "bush", "sweet_berry_bush", "firefly_bush", "brown_mushroom", "pink_petals"}


def home_score(c, i, x, y, z):
    """The same sum the game does (AerieScore), for a home with everything in it."""
    warm = bed = hoard = air = cells = 0
    food = False
    for dx in range(-8, 9):
        for dz in range(-8, 9):
            for dy in range(-3, 9):
                n = c.get(x + dx, y + dy, z + dz)
                base, d = n.split("[")[0], dx * dx + dz * dz
                if d <= 36 and 0 <= dy <= 5:
                    cells += 1
                    air += n in ("", "air")
                warm += 4 if base in ("campfire", "soul_campfire") or n.startswith("@W") else 3 if base == "lava" else 2 if base == "magma_block" else 0
                if d <= 25 and dy <= 3:
                    bed += 2 if base == "hay_block" or n.startswith("@Y") else 1 if base.endswith(("_wool", "moss_block", "moss_carpet")) else 0
                hoard += 6 if n.startswith("@B") else 3 if n.startswith("@H") else 0
                food |= n.startswith("@F") and d <= 100
    lines = sum(all(c.get(x + a * k, y + 2, z + b * k) in ("", "air") for k in range(1, 13)) for a, b in STEP.values())
    sky = not any(c.solid(x, k, z) for k in range(y + 1, HIGH + 1))
    parts = (round(20 * min(1, max(0, (air / cells - 0.35) / 0.55))), min(15, 7 * sky + 2 * lines), min(15, warm), min(15, bed), min(25, hoard), 0, 10 * food)
    return round(sum(parts) * 100 / 110), parts


def check(c):
    """Everything the rest of the mod relies on being true here."""
    wrong = []
    L = Looks()
    mod = {f[:-5] for f in os.listdir(os.path.join(ROOT, "src/main/resources/assets/skyborne/blockstates"))}
    used = {n for i, n in enumerate(c.names) if (c.g == i).any()}
    for n in sorted(used):
        base = n.split("[")[0]
        if base and base != "air" and base[0] != "@" and (base[9:] not in mod if base.startswith("skyborne:") else base not in L.states):
            wrong.append(f"no such block: {n}")
    at = {}
    for n in c.notes:
        w = n.split()
        at.setdefault(w[0], []).append(w[1:])
    roosts = {int(r[0]): tuple(map(int, r[1:4])) for r in at["roost"]}
    if sorted(roosts) != list(range(9)):
        wrong.append(f"roosts: {sorted(roosts)}")
    for i, p in sorted(roosts.items()):
        total, parts = home_score(c, i, *p)
        print(f"  home {i} at {p}: {total} {parts}")
        if total < 80:
            wrong.append(f"home {i} is only worth {total}: {parts}")
    bell = tuple(map(int, at["bell"][0]))
    teams = {}
    for x, y, z in np.argwhere(np.isin(c.g, [i for i, n in enumerate(c.names) if n.startswith("skyborne:goat_basket")])):
        X, Y, Z = x - R, y + LOW, z - R
        teams[c.get(X, Y, Z)[-2]] = (X, Y, Z)
        if max(abs(X - bell[0]), abs(Z - bell[2])) > 26 or not -4 <= Y - bell[1] <= 14:
            wrong.append(f"the bell can't find the basket at {(X, Y, Z)}")
        roof = [(X + a, Z + b) for a in range(-2, 3) for b in range(-2, 3) if any(c.solid(X + a, k, Z + b) for k in range(Y + 1, HIGH + 1))]
        if roof:
            wrong.append(f"there's something over the basket at {(X, Y, Z)}")
    if sorted(teams) != list("0123"):
        wrong.append(f"baskets: {teams}")
    for kind, k in (("folk", 1), ("villager", 0), ("dummy", 0), ("arrive", 0)):
        for w in at[kind]:
            x, y, z = map(int, w[k:k + 3])
            thin = lambda n: n in ("", "air") or n.split("[")[0] in PLANTS | {"light"} or n.endswith("_carpet")
            if not (thin(c.get(x, y, z)) and thin(c.get(x, y + 1, z)) and c.solid(x, y - 1, z)):
                wrong.append(f"{kind} {w} would be standing in {c.get(x, y, z)} on {c.get(x, y - 1, z)}")
    for x, y, z in np.argwhere(np.isin(c.g, [i for i, n in enumerate(c.names) if n == "water"])):
        X, Y, Z = x - R, y + LOW, z - R
        thin = lambda n: n == "air" or n.split("[")[0] in PLANTS | {"lily_pad", "moss_carpet"}
        if thin(c.get(X, Y - 1, Z)) or any(thin(c.get(X + a, Y, Z + b)) and c.get(X + a, Y - 1, Z + b) != "water" for a, b in STEP.values()):
            wrong.append(f"the water at {(X, Y, Z)} would run out")
    if len(dark.dark(c)):
        wrong.append(f"{len(dark.dark(c))} places dark enough for a zombie, such as {tuple(dark.dark(c)[0])}")
    if len(at["folk"]) != 5:
        wrong.append("somebody's missing")
    for w in wrong:
        print("WRONG", w)
    return not wrong


def write(c):
    """What the game reads: a palette, then every column from the bottom up in runs, then the land round it, then who goes where."""
    used = np.unique(c.g)
    place = np.zeros(len(c.names), int)
    names = ["", "air"] + [c.names[i] for i in used if i > 1]
    place[used[used > 1]] = np.arange(2, len(names))
    place[1] = 1
    f = io.BytesIO()
    def text(s):
        b = s.encode()
        f.write(struct.pack(">H", len(b)) + b)
    f.write(struct.pack(">6sHbbH", b"HAVEN1", R, LOW, HIGH, EDGE))
    f.write(struct.pack(">H", len(names)))
    for n in names:
        text(n)
    h = np.clip(c.h, LOW, HIGH)
    for ix in range(2 * R + 1):
        for iz in range(2 * R + 1):
            col = place[c.g[ix, :, iz]]
            over = not c.ours[ix, iz] and (col > 1).any()             # only something in the air: a ring, or the end of a horn
            ours = bool(c.ours[ix, iz]) or over
            # the skirts of the hill, which give way to whatever land is there already
            low = ours and not over and c.d[ix, iz] > 4 and h[ix, iz] <= 1 and not c.wet[ix, iz] and not (col[max(0, h[ix, iz]) - LOW + 1:] > 1).any()
            cut = np.flatnonzero(np.diff(col)) + 1
            runs = list(zip(np.concatenate([[0], cut]), np.concatenate([cut, [len(col)]])))
            f.write(struct.pack(">BbB", 0 if not ours else 3 if over else 2 if low else 1, h[ix, iz], len(runs) if ours else 0))
            if ours:
                for a, b in runs:
                    f.write(struct.pack(">HB", col[a], b - a))
    # for everywhere just outside: which way the nearest bit of it is
    here = np.zeros((2 * FAR + 1,) * 2, bool)
    here[EDGE:-EDGE, EDGE:-EDGE] = c.ours
    pts = np.argwhere(here & ~(np.roll(here, 1, 0) & np.roll(here, -1, 0) & np.roll(here, 1, 1) & np.roll(here, -1, 1))) - FAR
    for ix in range(2 * FAR + 1):
        for iz in range(2 * FAR + 1):
            a = b = 0
            if not here[ix, iz]:
                off = pts - (ix - FAR, iz - FAR)
                q = (off ** 2).sum(1)
                k = int(np.argmin(q))
                if q[k] <= EDGE * EDGE:
                    a, b = off[k]
            f.write(struct.pack(">bb", a, b))
    f.write(struct.pack(">H", len(c.notes)))
    for n in c.notes:
        text(n)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "wb") as out:
        out.write(gzip.compress(f.getvalue(), 9, mtime=0))
    print(f"{os.path.getsize(OUT) // 1024} KB, {len(names)} kinds of block, {int((c.g > 1).sum())} of them placed")


def make():
    c = Canvas()
    dragon(c)
    village(c)
    tidy(c)
    dark.light(c)
    return c


if __name__ == "__main__":
    t = time.time()
    c = make()
    if os.environ.get("KEEP"):
        import pickle
        pickle.dump(c, open(os.environ["KEEP"], "wb"))
    if sys.argv[1:2] == ["look"]:
        look(c, sys.argv[2], *sys.argv[3:])
    else:
        fine = check(c)
        write(c)
        print(f"{time.time() - t:.0f} s")
        sys.exit(0 if fine else 1)
