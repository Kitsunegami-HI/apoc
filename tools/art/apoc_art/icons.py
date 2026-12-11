"""Item icons (16x16): apoc-medical's bandage, tourniquet and painkiller, and apoc-trade's interface icons.

Rules every icon keeps, so a set reads as one family next to vanilla's items: light from the top left; a 1-texel outline
in a dark shade of whatever it outlines (never flat black); three or four tones per material; the silhouette fills
about 12-14 of the 16 texels; one accent colour per icon at most.
"""
from __future__ import annotations

import math

from . import palette as P
from .palette import Ramp, ramp, rgb
from .px import Canvas, Colour, mix, outline

INK: Colour = rgb('#151219')


def ink_outline(c: Canvas, k: float = 0.72) -> None:
    """The outline: each line texel a dark mix of the texel it borders."""
    outline(c, lambda x, y: mix(c.get(x, y), INK, k))


def keys(low: Ramp | None = None, up: Ramp | None = None, dig: Ramp | None = None, **extra: Colour) -> dict[str, Colour]:
    """A legend for {@link art}: the letters a…, A… and the digits 0… stand for three ramps, darkest first."""
    out = {}
    for first, r in (('a', low), ('A', up), ('0', dig)):
        for i in range(len(r.hexes) if r else 0):
            out[chr(ord(first) + i)] = r[i]
    return out | extra


def art(rows: str, legend: dict[str, Colour], outlined: bool = True) -> Canvas:
    """An icon from a picture in letters: sixteen rows, a dot for nothing."""
    c = Canvas(16, 16)
    lines = rows.strip('\n').split('\n')
    assert len(lines) == 16 and max(map(len, lines)) <= 16, rows
    for y, row in enumerate(lines):
        for x, ch in enumerate(row):
            if ch != '.':
                c.put(x, y, legend[ch])
    if outlined:
        ink_outline(c)
    return c


def write_items(assets, icons) -> list:
    """Item icons and their models: {@code textures/item/<name>.png}, {@code models/item/<name>.json}."""
    from .export import model_json
    out = []
    for name, draw in icons:
        out.append(draw().save(assets / 'textures/item' / f'{name}.png'))
        out.append(assets / 'models/item' / f'{name}.json')
        out[-1].write_text(model_json({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{assets.name}:item/{name}'}}), encoding='utf-8')
    return out


# --- Palettes for the medical set ---------------------------------------------------------------------------------------

RED = ramp('med_red', '#4e1714', '#7a241e', '#a3352b', '#c75544', '#e28370')
ASH_TAG = ramp('ash_tag', '#2a2523', '#3c3532', '#564c46', '#756860', '#958779')
CYAN = ramp('med_cyan', '#12303a', '#1c4a58', '#296a7a', '#3f909e', '#68b9c2', '#a2dedf')

MEDICAL = {
    'A': {'name': '制式', 'gauze': P.CALCITE, 'accent': RED, 'strap': P.CHARCOAL, 'rod': P.IRON, 'cap': RED,
          'buckle': P.IRON, 'foil': P.IRON, 'pill': P.CALCITE, 'pill2': P.CALCITE, 'bottle': P.RUST},
    'B': {'name': '灰烬', 'gauze': P.LINEN, 'accent': ASH_TAG, 'strap': P.CHARCOAL, 'rod': P.LEATHER, 'cap': P.COPPER,
          'buckle': P.IRON, 'foil': P.IRON, 'pill': P.LINEN, 'pill2': P.LINEN, 'bottle': P.WORK},
    'C': {'name': '魔导', 'gauze': P.CALCITE, 'accent': CYAN, 'strap': P.NAVY, 'rod': P.COPPER, 'cap': P.AMETHYST,
          'buckle': P.COPPER, 'foil': P.IRON, 'pill': P.AMETHYST, 'pill2': CYAN, 'bottle': P.AMETHYST},
}


def bandage(pal: dict) -> Canvas:
    """A roll of gauze on its side, its end towards you, the loose end trailing off the right."""
    g, a = pal['gauze'], pal['accent']
    top = len(g) - 1
    c = Canvas(16, 16)
    # The roll's side, x 6..13, y 4..11, lit from the top.
    for y in range(4, 12):
        for x in range(6, 14):
            i = top - (0 if y == 4 else 1 if y <= 6 else 2 if y <= 9 else 3)
            if (x + y) % 2 == 0 and 5 <= y <= 9:
                i -= 1 if x % 4 == 0 else 0
            c.put(x, y, g[i])
    # Far end, rounded.
    for y in range(5, 11):
        c.put(14, y, g[top - 3])
    # The label band round the roll.
    for y in range(4, 12):
        c.put(10, y, a[3] if y < 7 else a[2])
        c.put(11, y, a[2] if y < 7 else a[1])
    # The near end: an ellipse with the spiral of layers.
    cx, cy, rx, ry = 5.5, 7.5, 3.3, 4.3
    for y in range(16):
        for x in range(16):
            dx, dy = (x + 0.5 - cx) / rx, (y + 0.5 - cy) / ry
            r = math.hypot(dx, dy)
            if r <= 1.0:
                i = top - 1 if dx + dy < 0 else top - 2
                if 0.55 < r < 0.72 or 0.86 < r < 0.98:
                    i -= 2
                if r < 0.28:
                    i = 0
                c.put(x, y, g[max(0, i)])
    # The loose end, trailing.
    for x, y, i in ((12, 12, 3), (13, 12, 2), (12, 13, 2), (13, 13, 3), (14, 13, 2), (13, 14, 2), (14, 14, 3)):
        c.put(x, y, g[top - i + 1])
    ink_outline(c)
    return c


def tourniquet(pal: dict) -> Canvas:
    """A windlass tourniquet: a strap looped through its buckle, the rod across the top, a tag hanging off."""
    s, rod, cap, b, a = pal['strap'], pal['rod'], pal['cap'], pal['buckle'], pal['accent']
    c = Canvas(16, 16)
    cx, cy, rx, ry = 8.0, 9.5, 6.6, 4.6
    for y in range(16):
        for x in range(16):
            dx, dy = (x + 0.5 - cx) / rx, (y + 0.5 - cy) / ry
            r = math.hypot(dx, dy)
            if 0.6 <= r <= 1.0:
                i = 4 if dy < -0.3 else 3 if dy < 0.35 else 2
                if r > 0.9:
                    i -= 1
                c.put(x, y, s[i])
    # Stitching along the top of the strap.
    for x in range(4, 13, 2):
        c.put(x, 6, s[5])
    # The buckle on the left.
    for y in range(8, 12):
        c.put(1, y, b[5])
        c.put(2, y, b[3])
        c.put(3, y, b[2])
    c.put(2, 9, b[1])
    c.put(2, 10, b[1])
    # The rod, across and a little up to the right, capped at both ends.
    for t in range(0, 11):
        x = 3 + t
        y = 5 - t // 4
        c.put(x, y, rod[4])
        c.put(x, y + 1, rod[2])
    for x, y in ((2, 5), (2, 6), (3, 5), (3, 6)):
        c.put(x, y, cap[3] if y == 5 else cap[2])
    for x, y in ((13, 3), (14, 3), (13, 4), (14, 4)):
        c.put(x, y, cap[4] if y == 3 else cap[2])
    # The time tag.
    for x, y, i in ((12, 12, 4), (13, 12, 3), (12, 13, 3), (13, 13, 2), (12, 14, 2), (13, 14, 1)):
        c.put(x, y, a[i])
    ink_outline(c)
    return c


def painkiller(pal: dict) -> Canvas:
    """A blister pack: six tablets in foil, one already pressed out."""
    f, p, a = pal['foil'], pal['pill'], pal['accent']
    c = Canvas(16, 16)
    for y in range(3, 14):
        for x in range(1, 15):
            if (x, y) in ((1, 3), (14, 3), (1, 13), (14, 13)):
                continue
            i = 5 if x + y < 9 else 4 if x + y < 20 else 3
            c.put(x, y, f[i])
    # Sheen.
    for x, y in ((3, 4), (4, 4), (2, 5)):
        c.put(x, y, f[6])
    # Print strip along the bottom.
    for x in range(2, 14):
        c.put(x, 12, a[2])
    for x in (3, 5, 6, 8, 11):
        c.put(x, 12, a[4])
    # Tablets: 3 across, 2 down.
    pills = [(2, 4), (6, 4), (10, 4), (2, 8), (6, 8), (10, 8)]
    for n, (px, py) in enumerate(pills):
        alt = pal['pill2'] if n % 2 else p
        top = len(alt) - 1
        for dy in range(3):
            for dx in range(3):
                corner = dx in (0, 2) and dy in (0, 2)
                if n == 5:
                    # Pressed out: a dark pocket, a flap of torn foil.
                    col = f[1] if not corner else f[3]
                elif corner:
                    # Rounded: the corners are the blister's plastic catching the foil.
                    col = mix(alt[top - 3], f[4], 0.5)
                else:
                    i = top if (dx, dy) in ((1, 0), (0, 1)) else top - 1 if (dx, dy) == (1, 1) else top - 2
                    col = alt[max(0, i)]
                c.put(px + dx, py + dy, col)
        if n == 5:
            c.put(px + 2, py + 3, f[6])
    ink_outline(c)
    return c


def pill_bottle(pal: dict) -> Canvas:
    """The other shape for the painkiller: an amber bottle with a white cap and a label."""
    btl, a = pal['bottle'], pal['accent']
    cap = P.CALCITE
    c = Canvas(16, 16)
    for y in range(2, 5):
        for x in range(5, 11):
            c.put(x, y, cap[5] if y == 2 else cap[4] if x < 8 else cap[3])
    for x in range(5, 11):
        c.put(x, 4, cap[2])
    for y in range(5, 15):
        for x in range(4, 12):
            i = 5 if x == 5 else 4 if x < 8 else 3 if x < 10 else 2
            c.put(x, y, btl[i])
    for y in range(8, 13):
        for x in range(4, 12):
            c.put(x, y, cap[5] if x < 9 else cap[4])
    for x in range(5, 10):
        c.put(x, 9, a[3])
    for x in (5, 6, 8):
        c.put(x, 11, cap[2])
    c.put(5, 6, btl[6])
    c.put(5, 7, btl[6])
    ink_outline(c)
    return c


MEDICAL_ITEMS = (('bandage', '绷带', bandage), ('tourniquet', '止血带', tourniquet), ('painkiller', '止痛片', painkiller))
