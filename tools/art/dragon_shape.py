"""
The Skyborne dragon silhouette, drawn from simple shapes so it can flap.

silhouette(phase, size) returns a greyscale PIL image (255 = dragon) of a dragon flying to the right.
phase 0..1 is one wingbeat: 0 = wings up, 0.5 = wings down.
"""
import math
from PIL import Image, ImageDraw

# Design space: 600 x 360 units, dragon faces right (+x), y grows downward.
W, H = 600, 440
OFFSET_Y = 72  # room above for the raised wing
SWEEP = math.radians(14)  # wings sweep back a little


def _bezier(p0, p1, p2, p3, n=24):
    pts = []
    for i in range(n + 1):
        t = i / n
        a, b, c, d = (1 - t) ** 3, 3 * (1 - t) ** 2 * t, 3 * (1 - t) * t * t, t ** 3
        pts.append((a * p0[0] + b * p1[0] + c * p2[0] + d * p3[0], a * p0[1] + b * p1[1] + c * p2[1] + d * p3[1]))
    return pts


def _tube(center, w0, w1):
    """Polygon around a centre line, width tapering from w0 to w1."""
    left, right = [], []
    for i, (x, y) in enumerate(center):
        j = min(i + 1, len(center) - 1)
        k = max(i - 1, 0)
        dx, dy = center[j][0] - center[k][0], center[j][1] - center[k][1]
        ln = math.hypot(dx, dy) or 1
        nx, ny = -dy / ln, dx / ln
        w = (w0 + (w1 - w0) * i / (len(center) - 1)) / 2
        left.append((x + nx * w, y + ny * w))
        right.append((x - nx * w, y - ny * w))
    return left + right[::-1]


def _wing(shoulder, k, scale=1.0):
    """Bat-style wing membrane. k = +1 fully raised, negative = below the body."""
    sx, sy = shoulder
    # Shoulder-relative points for a raised wing (x right, y up).
    shoulder_p, elbow, wrist = (0, 0), (34, 72), (-4, 152)
    tips = [(-58, 206), (-138, 182), (-204, 122), (-222, 46)]  # finger tips, top to back
    root = (-126, 2)                                           # membrane meets the back

    def scallop(a, b, depth=0.34):
        mx, my = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2
        return (mx + (wrist[0] - mx) * depth, my + (wrist[1] - my) * depth)

    pts = [shoulder_p, elbow, wrist, tips[0]]
    for a, b in zip(tips, tips[1:]):
        pts += [scallop(a, b), b]
    last = ((tips[-1][0] + root[0]) / 2 + 6, (tips[-1][1] + root[1]) / 2 + 22)
    pts += [last, root]
    return [_place(sx, sy, x, y, k, scale) for x, y in pts]


def _place(sx, sy, x, y, k, scale):
    # sweep the raised wing backward, then squash it vertically for the wingbeat
    rx = x * math.cos(SWEEP) - y * math.sin(SWEEP)
    ry = x * math.sin(SWEEP) + y * math.cos(SWEEP)
    return (sx + rx * scale, sy - ry * k * scale)


def _finger_bones(shoulder, k, scale=1.0):
    """Thin lines from wrist to each tip, drawn dark so the membrane reads as stretched skin."""
    sx, sy = shoulder
    wrist = (-4, 152)
    tips = [(-58, 206), (-138, 182), (-204, 122), (-222, 46)]
    f = lambda p: _place(sx, sy, p[0], p[1], k, scale)
    return [(f(wrist), f(t)) for t in tips]


def _wing_k(phase):
    # Smooth flap: up at 0, down at 0.5. The downstroke is a bit snappier than the upstroke.
    c = math.cos(2 * math.pi * phase)
    return 0.18 + 0.92 * (c if c > 0 else c * 0.75)


def parts(phase=0.0, size=(W, H), body_bob=True):
    """Separate greyscale masks: far_wing, body, near_wing, bones, plus the eye centre in output pixels."""
    ss = 4  # supersample for smooth edges
    big = (W * ss, H * ss)
    layers = {n: Image.new("L", big, 0) for n in ("far_wing", "body", "near_wing", "bones")}
    dr = {n: ImageDraw.Draw(im) for n, im in layers.items()}
    bob = -6 * math.cos(2 * math.pi * phase) if body_bob else 0  # body rises on the downstroke

    def P(pts):
        return [(x * ss, (y + bob + OFFSET_Y) * ss) for x, y in pts]

    k = _wing_k(phase)
    k_far = _wing_k(phase - 0.06)
    dr["far_wing"].polygon(P(_wing((338, 150), k_far, 0.82)), fill=255)

    d = dr["body"]
    tail = _bezier((232, 170), (150, 196), (78, 206), (10, 172), 40)
    d.polygon(P(_tube(tail, 30, 5)), fill=255)
    d.polygon(P([(14, 168), (-4, 146), (30, 162)]), fill=255)   # tail fins
    d.polygon(P([(14, 170), (-2, 192), (32, 178)]), fill=255)
    d.ellipse(P([(214, 146), (390, 200)]), fill=255)            # body and chest
    d.ellipse(P([(318, 136), (412, 198)]), fill=255)
    neck = _bezier((388, 168), (420, 150), (440, 120), (468, 108), 24)
    d.polygon(P(_tube(neck, 40, 24)), fill=255)
    d.polygon(P([(452, 94), (476, 86), (506, 90), (548, 104), (546, 111), (514, 116), (500, 124), (470, 128), (456, 116)]), fill=255)
    d.polygon(P([(462, 96), (430, 70), (476, 90)]), fill=255)   # horns
    d.polygon(P([(474, 92), (452, 66), (488, 90)]), fill=255)
    d.polygon(P([(352, 186), (378, 188), (388, 206), (410, 212), (404, 220), (376, 216), (360, 204)]), fill=255)  # legs
    d.polygon(P([(236, 180), (272, 186), (250, 206), (214, 222), (184, 226), (186, 216), (212, 206)]), fill=255)

    dr["near_wing"].polygon(P(_wing((330, 154), k, 1.0)), fill=255)
    arm = [(0, 0), (34, 72), (-4, 152)]
    dr["bones"].line(P([_place(330, 154, x, y, k, 1.0) for x, y in arm]), fill=255, width=6 * ss)
    for a, b in _finger_bones((330, 154), k, 1.0):
        dr["bones"].line(P([a, b]), fill=255, width=3 * ss)

    out = {n: im.resize(size, Image.LANCZOS) for n, im in layers.items()}
    sx, sy = size[0] / W, size[1] / H
    out["eye"] = (498.5 * sx, (100 + bob + OFFSET_Y) * sy)
    return out


def silhouette(phase=0.0, size=(W, H), body_bob=True):
    """Whole dragon as one mask (255 = dragon)."""
    p = parts(phase, size, body_bob)
    from PIL import ImageChops
    m = ImageChops.lighter(p["far_wing"], p["body"])
    return ImageChops.lighter(m, p["near_wing"])


if __name__ == "__main__":
    import sys
    out = sys.argv[1] if len(sys.argv) > 1 else "dragon_test.png"
    strip = Image.new("L", (W * 2, H * 2), 0)
    for i, p in enumerate((0.0, 0.25, 0.5, 0.75)):
        strip.paste(silhouette(p), ((i % 2) * W, (i // 2) * H))
    strip.save(out)
