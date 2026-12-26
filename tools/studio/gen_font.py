"""
Underwing Block: the mod's own typeface. Thick uprights, thin crossbars, all of it on a grid, like something cut into a door.

    python3 tools/studio/gen_font.py          writes docs/fonts/underwing-block.ttf and .woff

Every letter is drawn in gen_font_glyphs.py, so the font is as much ours as the dragons are. It needs fontTools.
"""
import os
from gen_font_glyphs import GLYPHS
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "docs", "fonts")
PX, ASC, DESC = 100, 9, 3                                # units to a block; blocks above and below the line


def outlines(g):
    """The edge of every filled patch as closed loops of corners, in blocks, y up."""
    on = {(x, ASC - 1 - y) for y, row in enumerate(g) for x, c in enumerate(row) if c == "#"}
    nxt = {}
    for x, y in on:                                       # walk each block's open sides, keeping the block on the right
        for near, a, b in (((x, y + 1), (x, y + 1), (x + 1, y + 1)), ((x + 1, y), (x + 1, y + 1), (x + 1, y)),
                           ((x, y - 1), (x + 1, y), (x, y)), ((x - 1, y), (x, y), (x, y + 1))):
            if near not in on:
                nxt.setdefault(a, []).append(b)
    loops = []
    while nxt:
        start = p = next(iter(nxt))
        loop, d = [], None
        while True:
            opts = nxt[p]
            # at a corner where two blocks only touch, turn right, so they stay separate shapes
            q = opts[0] if len(opts) == 1 or d is None else max(opts, key=lambda o: d[1] * (o[0] - p[0]) - d[0] * (o[1] - p[1]))
            opts.remove(q)
            if not opts:
                del nxt[p]
            nd = (q[0] - p[0], q[1] - p[1])
            if nd != d:
                loop.append(p)
            p, d = q, nd
            if p == start:
                break
        loops.append(loop)
    return loops


def main():
    gs = GLYPHS
    names = {c: "uni%04X" % ord(c) for c in gs}
    order = [".notdef", "space"] + [names[c] for c in gs]
    fb = FontBuilder(PX * 12, isTTF=True)
    fb.setupGlyphOrder(order)
    fb.setupCharacterMap({32: "space", 0xA0: "space", **{ord(c): n for c, n in names.items()}})
    table, metrics = {}, {}
    empty = TTGlyphPen(None).glyph()
    table[".notdef"] = table["space"] = empty
    metrics[".notdef"] = metrics["space"] = (PX * 4, 0)
    for c, g in gs.items():
        pen = TTGlyphPen(None)
        for loop in outlines(g):
            pen.moveTo((loop[0][0] * PX, loop[0][1] * PX))
            for x, y in loop[1:]:
                pen.lineTo((x * PX, y * PX))
            pen.closePath()
        table[names[c]] = pen.glyph()
        metrics[names[c]] = (len(g[0]) * PX + PX, 0)
    fb.setupGlyf(table)
    fb.setupHorizontalMetrics(metrics)
    fb.setupHorizontalHeader(ascent=ASC * PX, descent=-DESC * PX)
    fb.setupNameTable({"familyName": "Underwing Block", "styleName": "Regular", "copyright": "(c) 2026 Ege Deniz"})
    fb.setupOS2(sTypoAscender=ASC * PX, sTypoDescender=-DESC * PX, usWinAscent=ASC * PX, usWinDescent=DESC * PX, sxHeight=6 * PX, sCapHeight=9 * PX)
    fb.setupPost()
    os.makedirs(OUT, exist_ok=True)
    fb.save(os.path.join(OUT, "underwing-block.ttf"))
    fb.font.flavor = "woff"
    fb.save(os.path.join(OUT, "underwing-block.woff"))
    print(len(gs), "letters")


if __name__ == "__main__":
    main()
