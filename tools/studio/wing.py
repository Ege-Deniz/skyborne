"""The wing over the name: one dragon's wing on the same grid of blocks as the letters, held out so the word stays dry under it.

wordmark() in export.py sets it in pictures; svg() is the one on the website, where one block is a twelfth of an em.
"""
from PIL import Image, ImageDraw

WORD = 61                                                # how many blocks wide "Underwing" is
LEFT, RIGHT, TOP = 7, 9, 17                              # blocks of wing past the word on each side, and above it
W, H = LEFT + WORD + RIGHT, TOP + 12
X = LEFT + WORD
WRIST, ELBOW, SHOULDER, HIP = (X - 6, 4.2), (X + 7, 8), (X + 12, 26), (X + 9, 19.5)
# each finger: where it ends, how it bends on the way, and how far the skin hangs back between it and the next
FINGERS = [((.6, 19.4), (.45, -.12), 2.8), ((LEFT + 12, 15.5), (.38, .1), 2.2), ((LEFT + 28, 15), (.3, .12), 2.0), ((LEFT + 42, 15.2), (.2, .2), 1.4)]
K = 8


def curve(a, c, b, n=300):
    return [((1 - t) ** 2 * a[0] + 2 * t * (1 - t) * c[0] + t * t * b[0], (1 - t) ** 2 * a[1] + 2 * t * (1 - t) * c[1] + t * t * b[1])
            for t in (i / n for i in range(n + 1))]


def blocks(draw, over):
    big = Image.new("L", (W * K, H * K))
    draw(ImageDraw.Draw(big))
    return big.resize((W, H), Image.BOX).point(lambda v: 255 if v > over else 0)


def wing():
    """Two sheets of blocks, W by H: the skin, and the bones on top of it."""
    bones = [curve(WRIST, (WRIST[0] + (t[0] - WRIST[0]) * bend[0], WRIST[1] + (t[1] - WRIST[1]) * bend[1]), t) for t, bend, _ in FINGERS]
    arm = curve(WRIST, ELBOW, SHOULDER)

    def skin(d):
        edge = list(bones[0])
        tips = [f[0] for f in FINGERS] + [HIP]
        for a, b, (_, _, hang) in zip(tips, tips[1:], FINGERS):
            edge += curve(a, ((a[0] + b[0]) / 2 + hang * .4, (a[1] + b[1]) / 2 - hang * 2), b)
        d.polygon([(x * K, y * K) for x, y in edge + arm[::-1]], fill=255)

    def bone(d):
        def stroke(p, t0, t1):
            for i, (x, y) in enumerate(p):
                r = (t0 + (t1 - t0) * i / len(p)) * K / 2
                d.ellipse((x * K - r, y * K - r, x * K + r, y * K + r), fill=255)
        stroke(bones[0], 1.9, 1.0)
        for b in bones[1:]:
            stroke(b[30:], 1.0, 1.0)
        stroke(arm, 2.0, 2.8)
        x, y = WRIST
        stroke(curve((x + .4, y), (x + 3.2, y - 1.2), (x + 3.6, y - 3.2)), 1.7, .8)          # the claw
    return blocks(skin, 110), blocks(bone, 112)


def svg(skin="#4a58be", bone="#ced8ff", side="#323a8e", under="#3a245c"):
    s, b = wing()
    s, b = s.load(), b.load()

    def path(on):
        out = []
        for y in range(H + 1):
            x = 0
            while x < W:
                if on(x, y):
                    x0 = x
                    while x < W and on(x, y):
                        x += 1
                    out.append(f"M{x0} {y}h{x - x0}v1h-{x - x0}z")
                else:
                    x += 1
        return "".join(out)
    is_s, is_b = (lambda x, y: 0 <= y < H and s[x, y] > 0), (lambda x, y: 0 <= y < H and b[x, y] > 0)
    layers = [(under, lambda x, y: not is_s(x, y) and not is_b(x, y) and is_s(x, y - 1) and not is_b(x, y - 1)),
              (skin, lambda x, y: is_s(x, y) and not is_b(x, y) and not is_b(x, y - 1)),
              (side, lambda x, y: not is_b(x, y) and is_b(x, y - 1)), (bone, is_b)]
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H + 1}" shape-rendering="crispEdges">'
            + "".join(f'<path fill="{c}" d="{path(on)}"/>' for c, on in layers) + "</svg>\n")
