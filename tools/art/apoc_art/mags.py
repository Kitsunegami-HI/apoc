"""apoc-guns' magazines (弹匣): six shapes, each in three sizes, with how full it is to be seen.

An icon is three pictures, one over another: the body; a band in shades of grey, which the game dyes the calibre's colour, so
that any gun pack's calibre has one; and the rounds, through a slot in the side (none, some, most of them), the next one
at the lips. The rounds point to the left, so a magazine's front is its left.
"""
from __future__ import annotations

import json
import math
from dataclasses import dataclass
from typing import Callable

from . import palette as P
from .icons import INK, RED, ink_outline
from .merchants import BRASS
from .px import Canvas, Colour, mix

SHAPES = ('pistol', 'smg', 'rifle', 'sniper', 'shotgun', 'mg')
SIZES = ('standard', 'extended', 'drum')
FILLS = {'empty': 0.0, 'half': 0.5, 'full': 1.0}
FROM = {'empty': 0, 'half': 0.001, 'full': 0.7}
"""How full a magazine looks so from."""

GREY = P.ramp('mag', '#1b1d20', '#2a2d31', '#3b3f44', '#4f545a', '#676d74', '#868d94', '#a7adb3')
CASE, TIP = BRASS, P.COPPER
SHELL = [RED[i] for i in (0, 0, 0, 1, 2, 3, 4)]
HOLE: Colour = (14, 15, 17, 255)


@dataclass
class Mag:
    """What goes where. {@code body}: each texel's shade; {@code band}: the calibre's, in shades; {@code slot}: the slot's
    texels, the first to empty last; {@code lips}: the round that shows at the top."""
    body: dict
    band: dict
    slot: list
    lips: dict
    rounds: object = CASE


def _box(y0: int, y1: int, width: int, left: Callable[[int], float], long: int = 4, slot_w: int = 2, ribs: bool = False, foot: int = 1,
         flare: int = 0, rounds=CASE) -> Mag:
    """A box magazine, its left edge at {@code left(y)}, from {@code y0} to {@code y1}; {@code foot}: how many rows its base
    plate is, {@code flare}: how far out that is (the game's bar of what is left covers the rows below 12: the band is over them); {@code long}: the round at the lips, its case."""
    m = Mag({}, {}, [], {}, rounds)
    for y in range(y0, y1 + 1):
        x0 = round(left(y))
        plate = y > y1 - foot
        wide = width + (2 * flare if plate else 0)
        x0 -= flare if plate else 0
        for x in range(x0, x0 + wide):
            i = 5 if x == x0 else 4 if x == x0 + 1 else 2 if x == x0 + wide - 1 else 3
            if ribs and (y - y0) % 3 == 2 and x0 < x:
                i -= 1
            m.body[x, y] = GREY[(5 if y == y1 - foot + 1 else 2) if plate else i]
        if y1 - foot - 2 < y <= y1 - foot:
            for x in range(x0, x0 + wide):
                m.band[x, y] = 6 if x == x0 else 3 if x == x0 + wide - 1 else 5 if y == y1 - foot - 1 else 4
        elif y0 < y <= y1 - foot - 2:
            c = x0 + (wide - slot_w + 1) // 2
            m.slot += [((x, y), y - y0) for x in range(c, c + slot_w)]
    x0 = round(left(y0))
    for j in (0, 1):
        for k in range(long):
            brass = rounds is CASE or k >= long - 2
            m.lips[x0 + width - long + k, y0 - 2 + j] = (CASE if brass else rounds)[(6 - j * 2) if k < long - 1 else 3]
        for k in range(max(1, long // 2 - j + (long > 4)) if rounds is CASE else 0):
            m.lips[x0 + width - long - 1 - k, y0 - 2 + j] = TIP[5 - j]
    for x in (x0, x0 + width - 1):                                      # the lips
        m.body[x, y0 - 1] = GREY[5 if x == x0 else 2]
    return m


def _drum(m: Mag, cx: float, cy: float, rx: float, ry: float, ramp=GREY, start: float = -90) -> Mag:
    """A drum, over what {@code m} has already: a rim, a ring of rounds, a hub in the calibre's colour."""
    for y in range(16):
        for x in range(16):
            dx, dy = x - cx, y - cy
            r = math.hypot(dx / rx, dy / ry)
            if r > 1:
                continue
            lit = -(dx / rx + dy / ry)
            for d in (m.body, m.band):
                d.pop((x, y), None)
            m.slot[:] = [s for s in m.slot if s[0] != (x, y)]
            if r > 0.8:
                m.body[x, y] = ramp[5 if lit > 0.7 else 3 if lit > -0.5 else 2]
            elif r > 0.41:
                m.slot.append(((x, y), 100 + (math.degrees(math.atan2(dy, dx)) - start) % 360))
                m.body[x, y] = ramp[1]
            else:
                m.band[x, y] = 6 if lit > 0.15 else 5 if lit > -0.2 else 4
    return m


def magazine(shape: str, size: str) -> Mag:
    n = SIZES.index(size)
    if shape == 'pistol':
        if size == 'drum':
            return _drum(_box(4, 12, 5, lambda y: 5 + (y - 4) * 0.1, long=3), 7.5, 10, 4.9, 4.9)
        return _box(4 - 2 * n, 12 + 2 * n, 5, lambda y: 4.4 + (y - 4) * 0.24, long=3, foot=1 + n, flare=n)
    if shape == 'smg':
        if size == 'drum':
            return _drum(_box(3, 8, 4, lambda y: 6, long=3), 7.5, 8.8, 5.9, 5.9)
        return _box(4 - 2 * n, 12 + 2 * n, 4, lambda y: 6, long=3, slot_w=2, ribs=True, foot=1 + n, flare=n)
    if shape == 'rifle':
        if size == 'drum':
            m = _box(3, 9, 5, lambda y: 5.5, long=4)
            return _drum(_drum(m, 4.2, 10, 3.9, 3.9, start=0), 11.2, 10, 3.9, 3.9, start=180)
        return _box(4 - 2 * n, 12 + 2 * n, 5 + n, lambda y: 8 - ((y - 4 + 2 * n) ** 2) * (0.028 if n else 0.045), long=4, foot=1 + n)
    if shape == 'sniper':
        if size == 'drum':
            return _drum(_box(4, 10, 9, lambda y: 4, long=6, slot_w=5), 7.5, 10.4, 7, 4.4)
        return _box(5 - 2 * n, 12 + n * 2, 9, lambda y: 4, long=6, slot_w=5, foot=1 + n)
    if shape == 'shotgun':
        if size == 'drum':
            return _drum(_box(4, 8, 7, lambda y: 4, long=7, slot_w=4, rounds=SHELL), 7.5, 9.2, 5.8, 5.6)
        return _box(5 - 2 * n, 12 + n * 2, 7, lambda y: 4, long=7, slot_w=4, foot=1 + n, rounds=SHELL)
    # The machine gun's: a box with a lid, its belt coming out over the edge; the pan on top of one.
    if size == 'drum':
        m = Mag({}, {}, [], {})
        for y in range(16):                                             # its thickness, below
            for x in range(16):
                if math.hypot((x - 7.5) / 7, (y - 10) / 4.6) <= 1:
                    m.body[x, y] = P.OLIVE[2 if x < 9 else 1]
        return _drum(m, 7.5, 7.6, 7, 4.8, ramp=P.OLIVE)
    x0, x1, y0, y1 = (3, 12, 6, 13) if n == 0 else (1, 14, 5, 14)
    body, band, slot, lips = {}, {}, [], {}
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            i = 4 if x == x0 or y == y0 else 2 if x == x1 or y == y1 else 3
            if y == y0 + 1:
                i = 1                                                   # under the lid
            body[x, y] = P.OLIVE[i]
            if y in (y1 - 3, y1 - 2):
                band[x, y] = 6 if x == x0 else 3 if x == x1 else 5 if y == y1 - 3 else 4
            elif y0 + 2 <= y < y1 - 3 and x0 + 2 <= x <= x1 - 2:
                slot.append(((x, y), x - x0))
    for k in range(3 + n):                                              # the belt
        x = x0 + 1 + 2 * k
        lips[x, y0 - 4 + (k == 0)] = TIP[5]
        for j in range(3):
            lips[x, y0 - 3 + j + (k == 0)] = CASE[5 - j]
        if k:
            lips[x - 1, y0 - 2] = P.CHARCOAL[4]
    return Mag(body, band, slot, lips)


def icon(shape: str, size: str, fill: str, colour: Colour | None = None) -> Canvas:
    """The three pictures together; {@code colour}: the calibre's."""
    m, c = magazine(shape, size), Canvas(16, 16)
    share = FILLS[fill]
    for at, col in m.body.items():
        c.put(*at, col)
    ranks = sorted({rank for _, rank in m.slot})
    for (x, y), rank in m.slot:
        full = ranks.index(rank) < round(share * len(ranks))
        step = int(rank) // 30 if rank >= 100 else x if shape == 'mg' else y
        c.put(x, y, m.rounds[(6, 4)[step % 2]] if full else HOLE)
    if share:
        for at, col in m.lips.items():
            c.put(*at, col)
    for at, i in m.band.items():
        t = (i - 3) / 3
        base = colour or (214, 219, 222, 255)
        c.put(*at, mix(mix(base, INK, 0.45), base, min(1, t * 1.4)) if t < 0.8 else mix(base, (255, 255, 255, 255), 0.3))
    ink_outline(c)
    return c


def layers(shape: str, size: str) -> dict[str, Canvas]:
    """What the game puts an icon together from: the body, the band, and the rounds when there are some, or most of them."""
    m, whole = magazine(shape, size), {f: icon(shape, size, f) for f in FILLS}
    out = {'body': Canvas(16, 16), 'band': Canvas(16, 16), 'half': Canvas(16, 16), 'full': Canvas(16, 16)}
    for y in range(16):
        for x in range(16):
            empty = whole['empty'].get(x, y)
            if (x, y) in m.band:
                v = {6: 255, 5: 235, 4: 205, 3: 160}[m.band[x, y]]
                out['band'].put(x, y, (v, v, v, 255))
            elif empty[3]:
                out['body'].put(x, y, empty)
            for f in ('half', 'full'):
                if (c := whole[f].get(x, y)) != empty and (x, y) not in m.band:
                    out[f].put(x, y, c)
    return out


def export(root) -> list:
    """The textures, a model for each look, and the item's own, which tells them apart by three properties of the game's:
    {@code apoc_guns:shape} (a tenth for each before it in SHAPES), {@code size} (0, 0.5, 1) and {@code fill} (0 to 1)."""
    from .export import assets, model_json
    a = assets(root, 'guns', 'apoc_guns')
    out, overrides = [], []
    for k, shape in enumerate(SHAPES):
        for n, size in enumerate(SIZES):
            for name, c in layers(shape, size).items():
                out.append(c.save(a / 'textures/item/magazine' / f'{shape}_{size}_{name}.png'))
            for fill, at in FROM.items():
                look = f'magazine/{shape}_{size}_{fill}'
                tex = [f'apoc_guns:item/magazine/{shape}_{size}_{t}' for t in ('body', 'band', *([fill] if at else []))]
                out.append(a / 'models/item' / f'{look}.json')
                out[-1].parent.mkdir(parents=True, exist_ok=True)
                out[-1].write_text(model_json({'parent': 'minecraft:item/generated', 'textures': {f'layer{i}': t for i, t in enumerate(tex)}}), encoding='utf-8')
                overrides.append({'predicate': {'apoc_guns:shape': k / 10, 'apoc_guns:size': n / 2, 'apoc_guns:fill': at}, 'model': f'apoc_guns:item/{look}'})
    lines = ',\n'.join('    ' + json.dumps(o) for o in overrides)
    out.append(a / 'models/item/magazine.json')
    out[-1].write_text('{\n  "parent": "apoc_guns:item/magazine/rifle_standard_empty",\n  "overrides": [\n' + lines + '\n  ]\n}\n', encoding='utf-8')
    return out
