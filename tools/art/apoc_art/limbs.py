"""apoc-medical's limbs that come off (#125): the cautery iron, the dressing round a stump, and the two wounds' marks.

The dressing is the texture of ``client/Stumps``' cube, 4 wide, 3 tall and 4 deep in model units, at two texels to a unit
(so 32x32 for a sheet of 16x16): linen turned slantwise round the limb, its end folded over. ``raw`` is soaked through and
dark at the end; ``bound`` is clean, with a little brown where it was seared. No flesh is shown in either.
"""
from __future__ import annotations

from . import hud
from . import palette as P
from .icons import art, ink_outline
from .palette import ramp
from .px import Canvas, h01, mix

LINEN = P.LINEN
SOAKED = ramp('soaked', '#1d0708', '#320c0d', '#4c1213', '#681a19', '#822421', '#96342d')
GRIP = P.WORK
STEEL = P.IRON
HOT = ramp('hot', '#4a1410', '#8a2414', '#c4431c', '#ea7a2c', '#fbb552', '#ffe39a')

SCALE = 2
"""Texels to a model unit."""
W, H, D = 4, 3, 4


def cautery_iron() -> Canvas:
    """A cautery iron, corner to corner: a turned wooden grip, a steel rod, and a bar of a head still glowing."""
    c = art('''
................
.........hh.....
.........yyh....
..........oyh...
...........royh.
..........lsroy.
.........lsd.ro.
........lsd.....
.......lsd......
......lsd.......
.....fsd........
...bbfd.........
..bmmb..........
.bmmd...........
.mmd............
................
''', {'h': HOT[4], 'y': HOT[5], 'o': HOT[3], 'r': HOT[2], 'l': STEEL[4], 's': STEEL[3], 'd': STEEL[1], 'f': STEEL[2],
          'b': GRIP[4], 'm': GRIP[2]}, outlined=False)
    # The grip's shaded edge is wood, not steel.
    for x, y in ((4, 13), (3, 14)):
        c.put(x, y, GRIP[1])
    ink_outline(c)
    return c


def _soak(x: float, y: float, kind: str) -> float:
    """How far a texel is soaked, 0-1: from the end up; the seared one only at the end."""
    noise = h01('stump', kind, int(x), int(y))
    if kind == 'raw':
        return max(0.0, min(1.0, (y - 0.4) / 3.2 + 0.35 * (noise - 0.5)))
    return max(0.0, min(0.45, (y - 4.6) * 0.25 + 0.2 * (noise - 0.5)))


def dressing(kind: str) -> Canvas:
    """The dressing's sheet, laid out as Minecraft lays out a cube's faces at 0,0."""
    c = Canvas(16 * SCALE, 16 * SCALE)
    s = SCALE
    around = 2 * (W + D) * s
    # The four sides, in one strip: turns of linen slanting down round the limb, each lit at its upper edge.
    for y in range(H * s):
        for x in range(around):
            turn = (y * 2 + x * (2 / (W * s)) * 1.5) % 4
            i = 5 if turn < 1 else 4 if turn < 2.4 else 3 if turn < 3.4 else 1
            face = x // (W * s)
            i = max(0, i - (1 if face in (0, 2) else 0))
            if h01('weave', x, y) > 0.86:
                i = max(0, i - 1)
            wet = _soak(x, y, kind)
            cloth = LINEN[i]
            c.put(x, D * s + y, mix(cloth, SOAKED[i], wet) if kind == 'raw' else mix(cloth, GRIP[i], wet))
    # The top (hidden by the limb) and the end: the linen folded over in a cross.
    for y in range(D * s):
        for x in range(W * s):
            c.put(W * s + x, y, LINEN[2])
            dx, dy = x - (W * s - 1) / 2, y - (D * s - 1) / 2
            r = max(abs(dx), abs(dy))
            i = 2 + (1 if abs(dx) > abs(dy) else 0) + (1 if (x + y) % 3 == 0 else 0)
            if abs(abs(dx) - abs(dy)) < 0.6:
                i = 1
            if kind == 'raw':
                col = mix(SOAKED[max(0, i - 1)], LINEN[i], max(0.0, (r - 2.4) * 0.25))
            else:
                col = mix(LINEN[i], GRIP[i], max(0.0, 0.55 - r * 0.16))
            c.put(2 * W * s + x, y, col)
    return c


MARKS = {
    'hemorrhage': ['XXXXX', 'XXXXX', 'X.X.X', 'X.X.X', '..X..'],
    'stump_pain': ['XXX..', '..X..', '.XXX.', '..X..', '..XXX'],
}
"""The wounds' marks beside hud's own, 5x5."""


def export(root) -> list:
    from .export import assets
    a = assets(root, 'medical', 'apoc_medical')
    out = [dressing(k).save(a / 'textures/entity' / f'stump_{k}.png') for k in ('raw', 'bound')]
    was = dict(hud.WOUND_GLYPHS)
    hud.WOUND_GLYPHS.update(MARKS)
    try:
        out += [hud.wound_mark(k).save(a / 'textures/gui/sprites/hud/wound' / f'{k}.png') for k in MARKS]
    finally:
        hud.WOUND_GLYPHS.clear()
        hud.WOUND_GLYPHS.update(was)
    out.append(cautery_iron().save(a / 'textures/item/cautery_iron.png'))
    return out
