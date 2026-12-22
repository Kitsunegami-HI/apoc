"""apoc-raid's extraction beacon (design doc: apoc-raid, sortie and extraction): burning on the ground, an entity, and its icon.

The ark's own make, so ivory shell, champagne trim and jade light: a squat drum on three feet, with a mast out of its top
that carries two rings. The rings are parts of their own, for the renderer to lift and turn. Everything is in "up" space
(see partmodel).
"""
from __future__ import annotations

import math

from .ark_palette import CHAMPAGNE, GRAPHITE, IVORY, JADE
from .icons import art, write_items
from .partmodel import TOP, Lit, Model, Texel
from .px import Canvas, Colour, h01
from .supply import model_class

SIZE = 128


def shell(tx: Texel) -> Colour | Lit:
    if tx.face == TOP:
        out = max(abs(tx.x), abs(tx.z))
        if out < 2.6:
            return GRAPHITE[2]
        if out < 3.6:
            return Lit(JADE[1], JADE[4])
        return IVORY[5] if out < 5 else CHAMPAGNE[4]
    if tx.face == 'UP':
        return GRAPHITE[1]
    if tx.j == 0:
        return CHAMPAGNE[5 if tx.i % 4 else 6]
    if tx.j == tx.h - 1:
        return GRAPHITE[3]
    if tx.j == 2 and 2 <= tx.i < tx.w - 2 and tx.i % 3:
        return Lit(JADE[1], JADE[3])
    return IVORY[5 - (tx.i in (0, tx.w - 1)) - (h01('shell', tx.face, tx.i, tx.j) > 0.85)]


def foot(tx: Texel) -> Colour:
    return CHAMPAGNE[4] if tx.face == TOP else GRAPHITE[4 - (tx.j == tx.h - 1)]


def mast(tx: Texel) -> Colour | Lit:
    if tx.face == TOP:
        return Lit(JADE[2], JADE[5])
    return Lit(JADE[1], JADE[4]) if tx.j % 3 == 1 else GRAPHITE[5]


def hoop(tx: Texel) -> Colour | Lit:
    return Lit(JADE[1], JADE[4]) if tx.face in ('NORTH', 'SOUTH') else CHAMPAGNE[5]


def ring(m: Model, name: str, h: float, radius: float, sides: int) -> None:
    part = m.group(name, (0, h, 0))
    pts = [(radius * math.cos(math.tau * k / sides), h, radius * math.sin(math.tau * k / sides)) for k in range(sides)]
    for a, b in zip(pts, pts[1:] + pts[:1]):
        m.beam(part, a, b, 1, 1, hoop, share=name)


def build() -> Model:
    m = Model()
    body = m.group('body')
    for turn in (0, 120, 240):
        a = math.radians(turn)
        m.beam(body, (4 * math.sin(a), 1.4, -4 * math.cos(a)), (7.5 * math.sin(a), 0.5, -7.5 * math.cos(a)), 2, 1, foot, share='foot')
    m.box(body, (-5, 5), (1, 5), (-5, 5), shell)
    m.box(m.group('mast', (0, 5, 0)), (-1, 1), (-1, 5), (-1, 1), mast)
    ring(m, 'ring', 5, 6, 10)
    ring(m, 'halo', 5, 3.5, 8)
    return m


def extraction_beacon() -> Canvas:
    i, c, g, j = IVORY, CHAMPAGNE, GRAPHITE, JADE
    return art("""
.......JJ.......
......JXXJ......
.......XX.......
...jjjJXXJjjj...
..jj...gG...jj..
..j...JXXJ...j..
..jj...gG...jj..
...jjjjXXjjjj...
.......gG.......
...ccCCCCCCcc...
...IWWjjjjWWi...
...IWWWWWWWWi...
...IIIIIIIIii...
...kkkkkkkkkk...
..kKk..kk..kKk..
..kk...kk...kk..
""", {'J': j[4], 'j': j[3], 'X': j[6], 'g': g[4], 'G': g[6], 'c': c[3], 'C': c[5], 'I': i[4], 'i': i[2], 'W': i[5], 'k': g[2], 'K': g[5]})


def export(root) -> list:
    from .export import assets
    m = build()
    texture, glow = m.paint(SIZE)
    out = assets(root, 'raid', 'apoc_raid')
    java = model_class(root, 'BeaconModel', m, SIZE, '''The extraction beacon, burning. Written by tools/art (beacon.py): change that, not this.
 *
 * <p>As {@link SupplyCrateModel} is: {@code body}; {@code mast}, {@code ring} (the wide one) and {@code halo} (the narrow),
 * all lying down in the body until {@link LitBeaconRenderer} lifts them.''')
    return [texture.save(out / 'textures/entity/extraction_beacon.png'), glow.save(out / 'textures/entity/extraction_beacon_glow.png'), java,
            *write_items(out, [('extraction_beacon', extraction_beacon)])]
