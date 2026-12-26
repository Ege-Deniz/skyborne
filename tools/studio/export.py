"""Turns the finished renders into every picture the site, the stores and the socials ask for.

    python3 tools/studio/export.py <folder with the renders>

Only makes what it has a render for, so it can run while others are still cooking.
"""
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import wing as over

ROOT = Path(__file__).resolve().parents[2]
SRC = Path(sys.argv[1] if len(sys.argv) > 1 else ".")
WEB, KIT = ROOT / "docs/site/img", ROOT / "docs/site/press"
FONT = str(ROOT / "docs/fonts/underwing-block.ttf")
SCENES = "key nine village goats crossing elder hollow hand pip shelter lights hatchling fetch".split()
CREAM, EDGE = (255, 246, 232), (58, 36, 92)
NAME = "Underwing"


def load(name):
    f = SRC / f"{name}.png"
    return Image.open(f).convert("RGB") if f.exists() else None


def fill(im, w, h, x=.5, y=.5):
    """Covers w by h; x and y say which part to keep."""
    k = max(w / im.width, h / im.height)
    im = im.resize((round(im.width * k), round(im.height * k)), Image.LANCZOS)
    l, t = round((im.width - w) * x), round((im.height - h) * y)
    return im.crop((l, t, l + w, t + h))


def wordmark(px, face=CREAM, edge=EDGE, skin=(74, 88, 190), bone=(206, 216, 255), side=(50, 58, 142), wing=True):
    """The name, cut from blocks, with a wing held out over it. Everything has a lit face with one block of side under it. px is the size of one block."""
    f = ImageFont.truetype(FONT, 12)  # the font is twelve blocks to the em, so this is one pixel to the block
    word = Image.new("L", (over.WORD, 12))
    d = ImageDraw.Draw(word)
    d.fontmode = "1"
    d.text((0, 0), NAME, font=f, fill=255)
    letters = Image.new("L", (over.W, over.H))
    letters.paste(word, (over.LEFT, over.TOP))
    out = Image.new("RGBA", (over.W * px, (over.H + 1) * px))

    def lay(sheet, top, under):
        m = sheet.resize((over.W * px, over.H * px), Image.NEAREST)
        for i in range(1, px + 1):
            out.paste(Image.new("RGBA", m.size, under + (255,)), (0, i), m)
        out.paste(Image.new("RGBA", m.size, top + (255,)), (0, 0), m)
    if wing:
        a, b = over.wing()
        lay(a, skin, edge)
        lay(b, bone, side)
    lay(letters, face, edge)
    return out.crop(out.getbbox())


def put(im, mark, x, y, soft=.55):
    """Sets the name into a picture, with the air behind it darkened a little so it always reads."""
    a = mark.getchannel("A")
    pad = 80
    glow = Image.new("L", (im.width, im.height))
    glow.paste(a, (x, y))
    glow = glow.filter(ImageFilter.GaussianBlur(pad / 2.6)).point(lambda v: min(255, int(v * 1.5 * soft)))
    im.paste(Image.new("RGB", im.size, (30, 18, 62)), (0, 0), glow)
    im.paste(mark, (x, y), mark)
    return im


def save(im, path, q=86):
    path.parent.mkdir(parents=True, exist_ok=True)
    im.save(path, quality=q, optimize=True, progressive=True) if path.suffix == ".jpg" else im.save(path, optimize=True)
    print(f"{path.relative_to(ROOT)}  {im.width}x{im.height}  {path.stat().st_size // 1024} KB")


def main():
    for n in SCENES:
        im = load(n)
        if im is None:
            continue
        save(im.resize((1920, 1080), Image.LANCZOS), WEB / f"{n}.jpg", 84)
        save(im.resize((960, 540), Image.LANCZOS), WEB / f"{n}-s.jpg", 82)

    icon = load("icon")
    if icon is not None:
        icon = icon.crop((24, 16, 964, 956))
        for s in (64, 180):
            save(icon.resize((s, s), Image.LANCZOS), WEB / f"icon-{s}.png")
        for s in (400, 512, 1024):
            save(icon.resize((s, s), Image.LANCZOS), KIT / f"icon-{s}.png")
        save(icon.resize((256, 256), Image.LANCZOS), ROOT / "src/main/resources/logo.png")

    save(wordmark(16), KIT / "wordmark.png")
    save(wordmark(16, wing=False), KIT / "wordmark-plain.png")
    save(wordmark(16, face=(36, 24, 66), edge=(180, 160, 214), skin=(120, 126, 204), bone=(52, 48, 112), side=(98, 100, 184)), KIT / "wordmark-dark.png")
    (WEB / "wing.svg").write_text(over.svg())

    # the name goes where the sky is open, never over somebody's face
    key = load("key")
    if key is not None:
        m = wordmark(7)
        a = fill(key, 1280, 640, .5, .3)
        save(put(a, m, 1280 - 40 - m.width, 186), WEB / "social.jpg", 88)
        m = wordmark(14)
        a = fill(key, 2560, 1280, .5, .3)
        save(put(a, m, 2560 - 80 - m.width, 372), KIT / "header.jpg", 86)
        m = wordmark(8)
        a = fill(key, 1500, 500, .5, .25)
        save(put(a, m, 1500 - 84 - m.width, 236), KIT / "banner-x.jpg", 88)
    crossing = load("crossing")
    if crossing is not None:
        # YouTube only promises the middle 1546x423 on every screen: 507 to 2053 across, 508 to 931 down
        a = crossing.copy()
        save(put(a, wordmark(7), 590, 752), KIT / "banner-youtube.jpg", 86)


if __name__ == "__main__":
    main()
