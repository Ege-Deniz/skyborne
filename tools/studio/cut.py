"""
Puts the trailer together: frames from film.py, words in the mod's own letters, sound from score.py.

    python3 tools/studio/cut.py <folder with the frames> <out folder> [--tall]

Makes trailer.mp4 (1920x1080), or with --tall trailer-tall.mp4 (1080x1920, for phones). Scenes that aren't rendered yet are
shown as its still picture, so a rough cut can be watched any time. --look=3,10.5 only saves those moments as pictures.
"""
import os, subprocess, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import score
HERE = os.path.dirname(os.path.abspath(__file__))
import export as X

FPS = 24
args = [a for a in sys.argv[1:] if not a.startswith("--")]
SRC, OUT, TALL = args[0], args[1], "--tall" in sys.argv
W, H = (1080, 1920) if TALL else (1920, 1080)
SAYS = {"hand": "It starts with an empty hand.", "pip": "There's room for one more.", "goats": "There are goats to steal.", "hatchling": "There's somebody to carry.",
        "fetch": "And somebody who won't stop.", "shelter": "And when it rains,", "elder": ""}
SAYS2 = {"shelter": (2.3, "it holds up a wing."), "village": (1.75, "That isn't a hill.")}
RIGHT = {"hatchling"}                                    # somebody is standing where the words would go
FOCUS = {"hand": .3, "key": .3, "pip": .5, "village": .36, "goats": .5, "hatchling": .36, "fetch": .52, "shelter": .46, "crossing": .4, "elder": .22, "lights": .48, "hollow": .5}
CREAM, NIGHT = (255, 246, 232), (22, 20, 58)


def face(size):
    return ImageFont.truetype(X.FONT, size)


def words(text, size, width, edge=(30, 20, 60)):
    """A line or two, cut from blocks, with a soft dark behind it so it reads on anything."""
    f, lines = face(size), [""]
    for w in text.split():
        t = (lines[-1] + " " + w).strip()
        if f.getlength(t) > width and lines[-1]:
            lines.append(w)
        else:
            lines[-1] = t
    lead, px, pad = round(size * 1.05), max(1, size // 12), size
    w = round(max(f.getlength(t) for t in lines)) + pad * 2
    m = Image.new("L", (w, lead * len(lines) + pad * 2))
    d = ImageDraw.Draw(m)
    d.fontmode = "1"
    for i, t in enumerate(lines):
        d.text(((w - f.getlength(t)) / 2 if TALL else pad, pad + i * lead), t, font=f, fill=255)
    out = Image.new("RGBA", m.size, edge + (0,))
    out.putalpha(m.filter(ImageFilter.GaussianBlur(size / 3)).point(lambda v: min(200, int(v * 1.5))))
    low = Image.new("L", m.size)
    low.paste(m, (0, px))
    out.paste(Image.new("RGBA", m.size, edge + (255,)), (0, 0), low)
    out.paste(Image.new("RGBA", m.size, CREAM + (255,)), (0, 0), m)
    return out


def ease(t, a, b):
    u = min(1, max(0, (t - a) / (b - a)))
    return u * u * (3 - 2 * u)


def over(im, top, xy, k):
    if k <= 0:
        return
    if k < 1:
        top = top.copy()
        top.putalpha(top.getchannel("A").point(lambda v: int(v * k)))
    im.paste(top, xy, top)


_last = {}


def frame(name, t):
    """The picture this far into a scene; the last one there is, if it has run out."""
    folder = os.path.join(SRC, name)
    if name not in _last:
        _last[name] = len([f for f in os.listdir(folder) if f.endswith(".png")]) if os.path.isdir(folder) else 0
    if _last[name] < 24:                                 # not filmed yet: the still picture, coming slowly closer
        still = Image.open(os.path.join(HERE, "../../docs/site/img", name + ".jpg")).convert("RGB")
        k = 1 - 0.012 * t
        w, h = still.width * k, still.height * k
        x, y = (still.width - w) * .5, (still.height - h) * .5
        return still.resize((1600, 900), Image.BICUBIC, (x, y, x + w, y + h))
    n = min(_last[name], max(1, round(t * FPS) + 1))
    p = os.path.join(folder, f"{n:04}.png")
    return Image.open(p).convert("RGB") if n and os.path.exists(p) else Image.new("RGB", (1280, 720), (14, 12, 34))


def fit(im, name):
    if not TALL:
        return im.resize((W, H), Image.LANCZOS) if im.size != (W, H) else im
    w = round(im.height * 4 / 5)                         # a tall window; above and below it the picture runs on, out of focus
    x = round((im.width - w) * FOCUS[name])
    small = im.crop((x, 0, x + w, im.height)).resize((108, 135), Image.LANCZOS)
    page = Image.new("RGB", (108, 192))
    up = small.transpose(Image.FLIP_TOP_BOTTOM)
    page.paste(up, (0, 29 - 135))
    page.paste(small, (0, 29))
    page.paste(up, (0, 29 + 135))
    page = Image.blend(page.filter(ImageFilter.GaussianBlur(7)), Image.new("RGB", page.size, NIGHT), .35).resize((W, H), Image.BICUBIC)
    page.paste(im.crop((x, 0, x + w, im.height)).resize((1080, 1350), Image.LANCZOS), (0, 285), EDGE)
    return page


EDGE = Image.new("L", (1080, 1350), 255)                 # the window's top and bottom melt into it
for _y in range(90):
    for _r in (_y, 1349 - _y):
        EDGE.paste(round(255 * (_y / 90) ** 1.2), (0, _r, 1080, _r + 1))
FOOT = Image.new("L", (W, H))                            # a little dark for the small print to stand on
for _y in range(H // 4):
    FOOT.paste(round(190 * ((_y + 1) / (H // 4)) ** 1.3), (0, H - H // 4 + _y, W, H - H // 4 + _y + 1))


def cards():
    mark = X.wordmark(12 if TALL else 14, ("Skyborne", "Dragons") if TALL else ("Skyborne Dragons",))
    sub = words("A free mod for Minecraft Java", 48, W * .9)
    small = ImageFont.truetype("/System/Library/Fonts/Avenir Next.ttc", 26 if TALL else 24)
    note = Image.new("RGBA", (W, 130), (0, 0, 0, 0))
    d = ImageDraw.Draw(note)
    for i, t in enumerate(("Rendered from the mod's own models. Not gameplay footage.", "NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR", "ASSOCIATED WITH MOJANG OR MICROSOFT.") if TALL else
                          ("Rendered from the mod's own models. Not gameplay footage.", "NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.")):
        d.text(((W - small.getlength(t)) / 2, i * 38), t, font=small, fill=CREAM + (225,))
    return mark, sub, note


def main():
    at, B = score.starts(), score.BEAT
    os.makedirs(OUT, exist_ok=True)
    wav = os.path.join(OUT, "trailer.wav")
    if not os.path.exists(wav) or os.path.getmtime(wav) < os.path.getmtime(score.__file__):
        score.main(wav)
    dest = os.path.join(OUT, "trailer-tall.mp4" if TALL else "trailer.mp4")
    size = 64 if TALL else 60
    said = {n: words(t, size, W * (.86 if TALL else .7)) for n, t in SAYS.items() if t}
    more = {n: (t0, words(t, size, W * (.86 if TALL else .7))) for n, (t0, t) in SAYS2.items()}
    mark, sub, note = cards()
    where = lambda c, n: ((W - c.width) // 2, 1920 - 270 - 40 - c.height // 2 + 60) if TALL else (W - 110 - c.width + size if n in RIGHT else 110 - size, H - 110 - c.height + size)
    look = next((a.split("=")[1] for a in sys.argv if a.startswith("--look=")), None)
    if not look:
        p = subprocess.Popen(["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-i", wav, "-c:v", "libx264", "-preset", "medium", "-crf", "21",
                              "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", "-shortest", dest], stdin=subprocess.PIPE)
    for i in ([round(float(v) * FPS) for v in look.split(",")] if look else range(round(at["end"] * FPS))):
        t = i / FPS
        name = next((n for n, _, _ in reversed(score.CUT) if t >= at[n] - 1e-6), "hand")
        into = next(s for n, _, s in score.CUT if n == name)
        if t >= at["hollow"]:
            u = t - at["hollow"]
            im = fit(frame("hollow", u), "hollow") if u < score.STING else Image.new("RGB", (W, H), (0, 0, 0))
        elif t >= at["title"] + score.TITLE * B:
            im = Image.new("RGB", (W, H), (0, 0, 0))
        else:
            im = fit(frame(name, t - at[name] + into), name)
            k = t - at[name]
            if name in said:
                gone = more[name][0] - 0.1 if name in more else at_next(at, name) - at[name]
                over(im, said[name], where(said[name], name), ease(k, 0.25, 0.55) * (1 - ease(k, gone - 0.3, gone)))
            if name in more:
                over(im, more[name][1], where(more[name][1], name), ease(k, more[name][0], more[name][0] + 0.3) * (1 - ease(k, at_next(at, name) - at[name] - 0.25, at_next(at, name) - at[name])))
            q = t - at["title"]
            if q > -0.6:
                over(im, mark, ((W - mark.width) // 2, round(H * .42) - mark.height // 2), ease(q, -0.6, 0.6))
                over(im, sub, ((W - sub.width) // 2, round(H * .42) + mark.height // 2 - 10), ease(q, 0.7, 1.5))
                k = ease(q, 1.2, 2.0)
                im.paste(Image.new("RGB", (W, H), NIGHT), (0, 0), FOOT.point(lambda v: int(v * k)))
                over(im, note, (0, H - (230 if TALL else 120)), k)
                im = Image.blend(im, Image.new("RGB", (W, H), (0, 0, 0)), ease(q, score.TITLE * B - 0.9, score.TITLE * B - 0.05))
            if t < 0.6:
                im = Image.blend(Image.new("RGB", (W, H), (0, 0, 0)), im, ease(t, 0, 0.6))
        if look:
            im.save(os.path.join(OUT, f"look-{t:05.2f}{'-tall' if TALL else ''}.jpg"))
            continue
        p.stdin.write(im.tobytes())
    if look:
        return
    p.stdin.close()
    p.wait()
    print(dest, os.path.getsize(dest) // 1024, "KB")


def at_next(at, name):
    names = [n for n, _, _ in score.CUT] + ["title"]
    return at[names[names.index(name) + 1]]


if __name__ == "__main__":
    main()
