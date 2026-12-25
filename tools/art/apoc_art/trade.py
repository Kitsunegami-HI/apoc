"""apoc-trade's interface icons (16x16): what the recycler and shelf screens show in their locked slots, today vanilla
items (gold ingot = balance, emerald = sell, paper = info, clock = restock, arrows = pages, grey dye = can't, barrier =
missing, grey glass = filler), plus a mark for the trade point itself.

The versions differ in what money looks like, and the rest of the set follows its colours:

  A 铜徽  a copper coin struck with the ark's ring
  B 晶券  a sliver of amethyst in a copper clip: money as stored mana
  C 票据  a printed scrip, calcite paper with a copper stamp (the design doc's 票据)
"""
from __future__ import annotations

import math

from . import palette as P
from .icons import ink_outline
from .palette import Ramp
from .px import Canvas, mix

VERSIONS = (('A', '铜徽'), ('B', '晶券'), ('C', '票据'))
ICONS = (('balance', '余额'), ('sell', '卖出'), ('info', '今日额度'), ('unavailable', '付不了'), ('restock', '补货'),
         ('previous', '上一页'), ('next', '下一页'), ('missing', '货架丢失'), ('filler', '空格'), ('point', '交易点'),
         ('inspect', '调查'), ('mark', '标记'))


def accent(version: str) -> Ramp:
    return {'A': P.COPPER, 'B': P.AMETHYST, 'C': P.CALCITE}[version]


def coin(c: Canvas, cx: float, cy: float, r: float, ramp: Ramp, mark: Ramp) -> None:
    """A struck coin: lit rim, darker field, a ring stamped in the middle."""
    for y in range(16):
        for x in range(16):
            d = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
            if d > r:
                continue
            lit = -((x + 0.5 - cx) + (y + 0.5 - cy)) / (r * 1.4)
            if d > r - 1.2:
                i = 5 if lit > 0.1 else 3 if lit > -0.3 else 2
            else:
                i = 4 if lit > 0.2 else 3
            c.put(x, y, ramp[i])
            if abs(d - r * 0.45) < 0.55:
                c.put(x, y, mark[2] if lit < 0 else mark[5])
    c.put(round(cx - r * 0.5), round(cy - r * 0.55), ramp[6])


def chit(c: Canvas, x0: int, y0: int, scale: int = 1) -> None:
    """A sliver of amethyst held in a copper clip."""
    am, cu = P.AMETHYST, P.COPPER
    shape = ['...XX...', '..XXXX..', '.XXXXXX.', '.XXXXXX.', '.XXXXXX.', '.XXXXXX.', '..XXXX..', '...XX...']
    for y, row in enumerate(shape):
        for x, ch in enumerate(row):
            if ch == 'X':
                i = 6 if x < 3 and y < 4 else 5 if x < 4 else 3 if x < 6 else 2
                if x == 3 and 1 <= y <= 5:
                    i = 7 if y < 3 else 6
                c.put(x0 + x, y0 + y + 2, am[i])
    for x in range(1, 7):
        c.put(x0 + x, y0 + 6, cu[5] if x < 4 else cu[3])
        c.put(x0 + x, y0 + 7, cu[2])


def scrip(c: Canvas, x0: int, y0: int) -> None:
    """A printed scrip: calcite paper, a copper border print and stamp."""
    ca, cu = P.CALCITE, P.COPPER
    for y in range(8):
        for x in range(12):
            c.put(x0 + x, y0 + y, ca[5] if y < 4 else ca[4])
    for x in range(12):
        c.put(x0 + x, y0, cu[4])
        c.put(x0 + x, y0 + 7, cu[2])
    for y in range(8):
        c.put(x0, y0 + y, cu[4])
        c.put(x0 + 11, y0 + y, cu[2])
    for x, y in ((7, 2), (8, 2), (6, 3), (9, 3), (6, 4), (9, 4), (7, 5), (8, 5)):
        c.put(x0 + x, y0 + y, cu[3])
    for x in (2, 3, 4):
        c.put(x0 + x, y0 + 3, ca[2])
        c.put(x0 + x, y0 + 5, ca[2])


def money(c: Canvas, version: str, dx: int = 0, dy: int = 0) -> None:
    if version == 'A':
        coin(c, 8 + dx, 8 + dy, 6.2, P.COPPER, P.AMETHYST)
    elif version == 'B':
        chit(c, 4 + dx, 2 + dy)
    else:
        scrip(c, 2 + dx, 4 + dy)


def arrow(c: Canvas, ramp: Ramp, pointing: int) -> None:
    """A thick chevron; pointing 1 = right, -1 = left."""
    for y in range(3, 13):
        k = 4 - abs(y - 7.5) + 0.5
        for t in range(3):
            x = round(5 + k + t) if pointing > 0 else round(10 - k - t)
            c.put(x, y, ramp[5 - t] if y < 8 else ramp[4 - t])


def icon(version: str, name: str) -> Canvas:
    c = Canvas(16, 16)
    a = accent(version)
    if name == 'balance':
        money(c, version)
    elif name == 'sell':
        money(c, version, -1, 1)
        # An arrow coming in at the top right: items in, money out.
        for i in range(4):
            c.put(11 + i, 1 + i, P.CALCITE[6])
            c.put(11 + i, 2 + i, P.CALCITE[4])
        for x, y in ((13, 4), (14, 4), (14, 3), (12, 4)):
            c.put(x, y, P.CALCITE[6])
    elif name == 'unavailable':
        money(c, version)
        grey(c)
        for i in range(12):
            c.put(2 + i, 13 - i, P.FISSURE[2])
            c.put(3 + i, 13 - i, P.FISSURE[1])
    elif name == 'info':
        # A ledger page, lines of figures, the money's colour on the total.
        for y in range(1, 15):
            for x in range(3, 13):
                c.put(x, y, P.LINEN[5] if x < 11 else P.LINEN[4])
        for y in (4, 6, 8, 10):
            for x in range(5, 11):
                if (x + y) % 5:
                    c.put(x, y, P.LINEN[2])
        for x in range(5, 11):
            c.put(x, 12, a[3])
        for y in range(1, 15):
            c.put(3, y, P.LINEN[6])
    elif name == 'restock':
        # An hourglass in a copper frame; the sand is the money's colour.
        sand = a if version != 'C' else P.LINEN
        for x in range(3, 13):
            c.put(x, 1, P.COPPER[5])
            c.put(x, 14, P.COPPER[2])
        for y in range(2, 14):
            w = abs(y - 7.5) * 0.7 + 0.5
            for x in range(16):
                dx = abs(x + 0.5 - 8)
                if dx <= w:
                    full = (4 <= y <= 5) or (y == 6 and dx < 1.5) or (x == 7 and 7 <= y <= 11) or                         (y >= 11 and dx < (y - 9.5))
                    glass = P.CALCITE[5] if x < 8 else P.CALCITE[3]
                    c.put(x, y, sand[5 if x < 8 else 3] if full else mix(glass, P.IRON[3], 0.35))
        for y in range(2, 14):
            c.put(3, y, P.COPPER[4])
            c.put(12, y, P.COPPER[2])
    elif name in ('previous', 'next'):
        arrow(c, a if version != 'C' else P.COPPER, 1 if name == 'next' else -1)
    elif name == 'missing':
        # A broken seal: amethyst cracked across.
        for y in range(16):
            for x in range(16):
                d = math.hypot(x + 0.5 - 8, y + 0.5 - 8)
                if d <= 6:
                    c.put(x, y, P.AMETHYST[4 if x + y < 15 else 3] if d < 5 else P.AMETHYST[2])
        for x, y in ((4, 3), (5, 4), (6, 6), (7, 7), (8, 7), (9, 9), (10, 10), (11, 12)):
            c.put(x, y, None)
            c.put(x + 1, y, P.FISSURE[1])
    elif name == 'filler':
        # No outline: a dark tile that reads as "nothing here".
        for y in range(16):
            for x in range(16):
                c.put(x, y, P.PANEL[2] if (x in (0, 15) or y in (0, 15)) else P.PANEL[1])
        c.put(1, 1, P.PANEL[4])
        return c
    elif name == 'point':
        # A hanging sign with a balance on it.
        for x in range(2, 14):
            c.put(x, 1, P.IRON[4])
        for y in (2, 3):
            c.put(4, y, P.IRON[3])
            c.put(11, y, P.IRON[3])
        for y in range(4, 14):
            for x in range(2, 14):
                c.put(x, y, P.WOOD[4] if y < 6 else P.WOOD[3])
        for x in range(2, 14):
            c.put(x, 13, P.WOOD[1])
        cu = a if version != 'C' else P.COPPER
        for x in range(4, 12):
            c.put(x, 7, cu[5])
        for y in range(6, 12):
            c.put(8, y, cu[4])
        for x in (4, 5, 10, 11):
            c.put(x, 10, cu[4])
        c.put(4, 9, cu[3])
        c.put(11, 9, cu[3])
        for x in range(6, 11):
            c.put(x, 12, cu[3])
    elif name == 'inspect':
        # A copper hand lens: what floats where a commission wants something looked into.
        for i in range(5):
            c.put(9 + i, 9 + i, P.WOOD[4])
            c.put(10 + i, 9 + i, P.WOOD[2])
        for y in range(16):
            for x in range(16):
                d = math.hypot(x + 0.5 - 6.5, y + 0.5 - 6.5)
                if d < 5:
                    lit = x + y < 12
                    c.put(x, y, (P.COPPER[6] if lit else P.COPPER[3]) if d > 3.6 else P.CALCITE[6] if lit else P.CALCITE[4])
        c.put(5, 4, P.CALCITE[7])
        c.put(4, 5, P.CALCITE[7])
    elif name == 'mark':
        # A copper pennant on a stake: what floats where a commission wants a mark left.
        for y in range(2, 15):
            c.put(4, y, P.WOOD[4])
            c.put(5, y, P.WOOD[2])
        for x in range(6, 14):
            half = (13 - x) * 0.5
            for y in range(2, 11):
                if abs(y + 0.5 - 6.5) <= half + 0.5:
                    c.put(x, y, P.COPPER[6] if y < 5 else P.COPPER[4] if y < 8 else P.COPPER[3])
    ink_outline(c)
    return c


def grey(c: Canvas) -> None:
    """Drains an icon to grey: "can't pay here"."""
    for y in range(16):
        for x in range(16):
            col = c.get(x, y)
            if col[3]:
                v = round(0.3 * col[0] + 0.59 * col[1] + 0.11 * col[2])
                c.put(x, y, mix((v, v, v, 255), P.FISSURE[2], 0.25))


def export(root) -> list:
    """apoc-trade's icon items in the chosen money look, C 票据 (decision 34; #91): ``textures/item/icon_<name>.png``."""
    from .export import assets
    out = assets(root, 'trade', 'apoc_trade') / 'textures/item'
    return [icon('C', name).save(out / f'icon_{name}.png') for name, _ in ICONS]
