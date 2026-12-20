"""Alternate cabin finishes and the pattern rolls sold by the ark merchants."""
from __future__ import annotations

from .ark_palette import CHAMPAGNE, IVORY, MILK
from .blockmodel import Block
from .cabin_wall import FLAX, OAK, floor, paper
from .icons import write_items
from .palette import ramp
from .px import Canvas, h01, mix

MOSS = ramp('cabin_moss', '#617b65', '#849a7a', '#aac2a0', '#c6d7b6', '#dae3ca', '#eff2db')
INDIGO = ramp('cabin_indigo', '#394353', '#46586b', '#596d83', '#788ba4', '#91a6bd', '#c3d4de')


def fabric(name):
    base, _, detail = name.partition('_')
    colours = MOSS if base == 'sage' else INDIGO
    c = paper(detail)
    for x in range(16):
        for y in range(16):
            if (detail == 'rail' and y >= 13) or (detail == 'cornice' and y <= 4):
                continue
            v = 0.08 + 0.11 * h01(name, x, y) + 0.04 * (x % 4 == 0)
            idx = 3 if base == 'sage' else 2
            c.put(x, y, mix(colours[idx], colours[idx - 1], v))
    if detail == 'leaf':
        for y, row in enumerate(('....1..', '.1..12.', '.21.1..', '..21.11', '...121.', '...1...', '...1...')):
            for x, tone in enumerate(row):
                if tone != '.':
                    c.put(4 + x, 4 + y, MOSS[int(tone)])
    if detail == 'star':
        c.vline(7, 5, 9, CHAMPAGNE[5])
        c.hline(6, 8, 7, MILK[5])
        c.points([(4, 10), (10, 5), (12, 11)], INDIGO[5])
    return c


def ceiling(name, variant=0):
    if name == 'maple':
        return floor(variant)
    c = Canvas(16, 16)
    for x in range(16):
        for z in range(16):
            d = min(x, z, 15 - x, 15 - z)
            if name == 'ivory':
                c.put(x, z, mix(IVORY[5 if d == 0 else 6], FLAX[3], h01(name, x, z) * 0.55))
            else:
                c.put(x, z, mix(INDIGO[0], INDIGO[1], h01(name, x, z, variant) * 0.45))
    if name == 'stars':
        for x, y in (((4, 3), (9, 9), (7, 14)), ((8, 4), (12, 11)), ((2, 12),), ())[variant]:
            c.put(x, y, CHAMPAGNE[6])
        if variant == 0:
            c.vline(9, 7, 11, CHAMPAGNE[5])
            c.hline(8, 10, 9, MILK[5])
            c.line(4, 3, 7, 6, INDIGO[2])
    return c


def lamp():
    b = Block('apoc_ark:block/cabin_wall_pendant')
    # Suspend the glass lantern inside a deep, gilded ceiling recess. Keep the room's building volume free.
    b.box((0, 14, 0), (16, 16, 16), lambda t: IVORY[4] if t.edge else CHAMPAGNE[4], only=('up', 'down'), shade=False)
    for lo, hi, inside in (((0, 0, 0), (16, 14, 1), 'south'), ((0, 0, 15), (16, 14, 16), 'north'),
                           ((0, 0, 1), (1, 14, 15), 'east'), ((15, 0, 1), (16, 14, 15), 'west')):
        b.box(lo, hi, lambda t: CHAMPAGNE[4] if t.face == 'down' or t.j == 12 else IVORY[4], only=(inside, 'down'), shade=False)
    for size, bottom, top in ((8, 13, 14), (2, 10, 13), (6, 9, 10), (10, 8, 9), (10, 2, 3), (4, 1, 2)):
        r = size // 2
        b.box((8-r, bottom, 8-r), (8+r, top, 8+r), lambda t: CHAMPAGNE[3 if t.face == 'down' else 5], shade=False)
    b.box((4, 3, 4), (12, 8, 12), lambda t: MILK[2 if t.edge == 0 else 5], lit=True)
    b.box((5, 0, 5), (11, 1, 11), lambda t: MILK[3 if t.edge == 0 else 6], lit=True)
    return b


def window():
    b = Block('apoc_ark:block/cabin_port')
    for lo, hi, inner in (((0, 0, 0), (16, 2, 16), 'up'), ((0, 14, 0), (16, 16, 16), 'down'),
                          ((0, 2, 0), (2, 14, 16), 'east'), ((14, 2, 0), (16, 14, 16), 'west')):
        b.box(lo, hi, lambda t: IVORY[6] if t.face in ('north', 'south') else OAK[6],
              only=('north', 'south', inner), shade=False)
    def frame(t):
        u, v = min(t.i, 11-t.i), min(t.j, 11-t.j)
        if u + v < 2 or u == 0 or v == 0:
            return CHAMPAGNE[5 if v == 0 else 4]
        if t.j == 4:
            return IVORY[6]
        return None
    b.box((2, 2, 0.5), (14, 14, 1.5), frame, only=('north', 'south'), shade=False)
    glass = b.sheet('glass', layer='minecraft:translucent')
    b.box((2, 2, 2), (14, 14, 2.2), lambda t: (231, 250, 255, 157) if t.i+t.j in (8, 11) and 1 < t.i < 7
          else (166, 210, 236, 47), only=('north', 'south'), sheet=glass, shade=False)
    return b


def swatch(name):
    c = Canvas(16, 16)
    c.rect(2, 3, 12, 14, OAK[1])
    c.rect(3, 3, 11, 13, FLAX[3])
    sample = fabric(name) if name in ('sage_leaf', 'twilight_star') else ceiling(name)
    for x in range(4, 11):
        for y in range(5, 12):
            c.put(x, y, sample.get(x, y-1))
    c.rect(1, 1, 13, 4, OAK[2])
    c.rect(2, 2, 12, 3, OAK[6])
    c.hline(3, 11, 2, FLAX[4])
    c.rect(10, 10, 14, 13, CHAMPAGNE[2])
    c.rect(11, 9, 13, 14, CHAMPAGNE[3])
    c.rect(11, 10, 13, 13, CHAMPAGNE[5])
    c.vline(12, 11, 12, MILK[6])
    return c


def blueprint(name):
    c = Canvas(16, 16)
    ink = INDIGO if name == 'library' else MOSS if name == 'permit' else CHAMPAGNE
    c.rect(1, 2, 14, 13, OAK[1])
    c.rect(2, 3, 13, 12, FLAX[3])
    c.rect(3, 4, 12, 11, ink[1])
    c.hline(4, 10, 5, ink[5])
    c.vline(4, 6, 9, ink[4])
    c.vline(8, 5, 8, ink[5])
    c.hline(5, 9, 9, ink[4])
    c.rect(10, 9, 14, 13, OAK[3])
    c.rect(11, 10, 13, 12, MILK[2])
    c.put(12, 11, MILK[6])
    return c


def details(assets):
    paths = lamp().write(assets, 'cabin_wall_pendant') + window().write(assets, 'cabin_port')
    paths.extend(write_items(assets, [('cabin_' + name, lambda n=name: blueprint(n)) for name in ('library', 'palace', 'permit')]))
    return paths + write_items(assets, [('cabin_' + name.split('_')[0], lambda n=name: swatch(n))
                                        for name in ('sage_leaf', 'twilight_star', 'maple', 'stars')])
