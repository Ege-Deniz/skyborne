"""Nothing should come up out of the floor at night. Works out how light it is everywhere, the way the game does, and puts lights
that can't be seen wherever the lanterns don't reach."""
import numpy as np
from canvas import LOW, R

SHINE = {"lantern": 15, "campfire": 15, "lava": 15, "shroomlight": 15, "sea_lantern": 15, "lava_cauldron": 15, "soul_lantern": 10, "magma_block": 3}
OPEN = ("air", "water", "lava", "lantern", "soul_lantern", "campfire", "short_grass", "fern", "ladder", "iron_chain", "lily_pad", "snow", "bell", "light", "lightning_rod", "anvil",
        "lectern", "grindstone", "allium", "poppy", "dandelion", "cornflower", "bush", "azalea", "flowering_azalea", "lava_cauldron", "cake", "chest", "decorated_pot")
ENDS = ("_slab", "_stairs", "_fence", "_pane", "_wall", "_carpet", "_trapdoor", "_door", "_bed", "_petals", "_leaves", "_bush", "_daisy", "_bluet", "candle")


def shine(n):
    kind = n.split("[")[0]
    if kind == "light":
        return int(n.split("level=")[1].split(",")[0].rstrip("]"))
    if kind == "candle":
        return 3 * int(n.split("candles=")[1][0]) if "lit=true" in n else 0
    return 15 if kind == "@W" else 0 if "lit=false" in n else SHINE.get(kind, 0)


def dark(c, out=66):
    """Every place something could stand with no light on it at all."""
    base = [n.split("[")[0] for n in c.names]
    thin = np.array([n in OPEN or n == "" or n[:1] == "@" and n[1:2] in "WFEHY" or n.startswith("skyborne:") or n.endswith(ENDS) for n in base])
    free = np.array([n in ("", "air", "short_grass", "fern", "light") or n.endswith("_carpet") for n in base])
    own = np.array([shine(n) for n in c.names], np.int8)[c.g]
    shut, L = ~thin[c.g], own.copy()
    for _ in range(15):
        m = L.copy()
        for axis in range(3):
            for d in (1, -1):
                m = np.maximum(m, np.roll(L, d, axis) - 1)
        m = np.maximum(np.where(shut, 0, m), own)
        if (m == L).all():
            break
        L = m
    f = free[c.g]
    spot = np.zeros_like(shut)
    spot[:, 1:-1] = shut[:, :-2] & f[:, 1:-1] & f[:, 2:]
    at = np.argwhere(spot & (L == 0)) + (-R, LOW, -R)
    return at[(np.hypot(at[:, 0], at[:, 2]) < out) & (at[:, 1] >= 0)]


def light(c):
    put = 0
    for _ in range(12):
        at = dark(c)
        if not len(at):
            break
        near = []
        for x, y, z in at[np.lexsort((at[:, 0] // 3, at[:, 2] // 3, at[:, 1]))]:
            if any(abs(x - a) + abs(y - b) + abs(z - d) < 9 for a, b, d in near[-400:]):
                continue
            up = 1 if c.get(x, y + 1, z) in ("", "air") else 0
            if c.get(x, y + up, z) in ("", "air", "short_grass", "fern"):
                c.set(x, y + up, z, "light[level=8,waterlogged=false]")
                near.append((x, y, z))
                put += 1
    return put
