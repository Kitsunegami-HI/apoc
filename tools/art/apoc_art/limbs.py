"""apoc-medical's limbs that come off (#125): the cautery iron, the dressing round a stump, the two wounds' marks; and the
mechanical arm and leg that take their place.

The dressing is the texture of ``client/Stumps``' cube, 4 wide, 3 tall and 4 deep in model units, at two texels to a unit
(so 32x32 for a sheet of 16x16): linen turned slantwise round the limb, its end folded over. ``raw`` is soaked through and
dark at the end; ``bound`` is clean, with a little brown where it was seared. No flesh is shown in either.
"""
from __future__ import annotations

from . import hud
from . import palette as P
from .icons import art, ink_outline, write_items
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

# --- The mechanical limbs ---------------------------------------------------------------------------------------------------

BRASS = ramp('brass', '#33240f', '#573f1a', '#7d5d28', '#a07c3a', '#bd9a52', '#d8ba78')
RUBBER = P.CHARCOAL
PLATE = P.OLIVE
SHEET = (64, 32)
"""The sheet's size in model units."""

ARM = [
    # what, texture place, box (x, y, z, w, h, d) of the right arm, in its own units: x out is less, y down, grown by
    ('plate', (0, 0), (-3, -2, -2, 4, 3, 4), 0.1),
    ('dark', (16, 0), (-3, 1, -2, 4, 1, 4), -0.45),
    ('steel', (32, 0), (-1, 1, -1, 2, 4, 2), -0.15),
    ('brass', (40, 0), (-3, 1, -1, 1, 4, 1), -0.12),
    ('brass', (44, 0), (-3, 1, 0, 1, 4, 1), -0.12),
    ('joint', (48, 0), (-3, 4, -1, 4, 2, 2), -0.05),
    ('shell', (0, 7), (-3, 6, -2, 4, 3, 4), -0.1),
    ('dark', (16, 7), (-2, 8, -1, 2, 1, 2), 0.2),
    ('plate', (24, 7), (-3, 9, -2, 4, 1, 4), -0.3),
    ('steel', (40, 7), (-3, 10, -2, 1, 1, 1), -0.05),
    ('steel', (44, 7), (-3, 10, 0, 1, 1, 1), -0.05),
    ('steel', (48, 7), (0, 10, -1, 1, 1, 1), -0.05),
]
LEG = [
    ('plate', (0, 14), (-2, 0, -2, 4, 4, 4), 0.1),
    ('dark', (16, 14), (-2, 4, -2, 4, 1, 4), -0.4),
    ('steel', (32, 14), (-1, 4, -1, 2, 4, 2), -0.1),
    ('brass', (40, 14), (-2, 4, 1, 1, 5, 1), -0.12),
    ('brass', (44, 14), (1, 4, 1, 1, 5, 1), -0.12),
    ('joint', (48, 14), (-2, 5, -2, 4, 2, 3), -0.25),
    ('shell', (0, 22), (-2, 7, -2, 4, 3, 4), -0.2),
    ('dark', (16, 22), (-1, 10, -1, 2, 1, 2), 0.25),
    ('tread', (24, 22), (-2, 11, -3, 4, 1, 5), 0.0),
]
"""The boxes ``client/MechanicalLimbs`` builds, place for place. The left limb is the right one mirrored, texture and all."""


def _face(c: Canvas, what: str, face: str, u: int, v: int, w: int, h: int, seed: str) -> None:
    """One face of a box, w by h texels at u,v."""
    base = {'plate': PLATE, 'shell': PLATE, 'steel': STEEL, 'dark': RUBBER, 'joint': STEEL, 'brass': BRASS, 'tread': RUBBER}[what]
    i0 = {'top': 5, 'front': 4, 'back': 3, 'side': 3, 'bottom': 1}[face]
    if what in ('dark', 'tread'):
        i0 = max(1, i0 - 1)
    for y in range(h):
        for x in range(w):
            i = i0
            if w > 2 and (x == 0 or y == 0):
                i += 1
            elif w > 2 and (x == w - 1 or y == h - 1):
                i -= 1
            if h01('limb', seed, x, y) > 0.84:
                i -= 1
            col = base[max(0, min(len(base.hexes) - 1, i))]
            c.put(u + x, v + y, col)
    if what == 'plate' and w >= 8 and h >= 6 and face in ('front', 'back', 'side'):
        # Rivets in the corners, and paint worn off along the lower edge.
        for x, y in ((1, 1), (w - 2, 1), (1, h - 2), (w - 2, h - 2)):
            c.put(u + x, v + y, STEEL[5])
            c.put(u + x, v + y + 1, PLATE[1])
        for x in range(2, w - 2):
            if h01('worn', seed, x) > 0.6:
                c.put(u + x, v + h - 1, STEEL[4])
    if what == 'shell' and w >= 8:
        # A band of warning yellow, and slots to let the heat out.
        if face in ('front', 'back', 'side'):
            for x in range(w):
                c.put(u + x, v + 1, BRASS[4] if (x // 2) % 2 == 0 else RUBBER[1])
            for x in range(1, w - 1, 2):
                c.vline(u + x, v + 3, v + h - 2, RUBBER[1])
    if what == 'steel' and h >= 6:
        c.vline(u + w // 2, v + 1, v + h - 2, STEEL[6])
    if what == 'brass' and h >= 6:
        # The rod slides in and out of the cylinder: bright steel below.
        for y in range(h // 2, h):
            for x in range(w):
                c.put(u + x, v + y, STEEL[5 if x == 0 else 4])
        c.hline(u, u + w - 1, v + h // 2, BRASS[1])
    if what == 'joint':
        cx, cy = (w - 1) / 2, (h - 1) / 2
        if face == 'side':
            for y in range(h):
                for x in range(w):
                    if abs(x - cx) <= 1 and abs(y - cy) <= 1:
                        c.put(u + x, v + y, BRASS[4 if x + y <= cx + cy else 2])
        else:
            for x in range(1, w, 3):
                c.vline(u + x, v, v + h - 1, STEEL[2])
    if what == 'tread' and face in ('front', 'side', 'back'):
        for x in range(0, w, 2):
            c.put(u + x, v + h - 1, RUBBER[0])


def limbs_sheet() -> Canvas:
    s = SCALE
    c = Canvas(SHEET[0] * s, SHEET[1] * s)
    for name, boxes in (('arm', ARM), ('leg', LEG)):
        for n, (what, (u, v), (_, _, _, w, h, d), _) in enumerate(boxes):
            at = {'top': (u + d, v, w, d), 'bottom': (u + d + w, v, w, d), 'side': (u, v + d, d, h), 'front': (u + d, v + d, w, h),
                  'inner': (u + d + w, v + d, d, h), 'back': (u + 2 * d + w, v + d, w, h)}
            for face, (fu, fv, fw, fh) in at.items():
                assert fu + fw <= SHEET[0] and fv + fh <= SHEET[1], (name, n, face)
                _face(c, what, 'side' if face == 'inner' else face, fu * s, fv * s, fw * s, fh * s, f'{name}{n}{face}')
    return c


LEGEND = {'a': PLATE[1], 'b': PLATE[3], 'c': PLATE[4], 'd': PLATE[5], 's': STEEL[2], 't': STEEL[4], 'u': STEEL[5], 'v': STEEL[6],
          'k': RUBBER[1], 'l': RUBBER[3], 'x': BRASS[2], 'y': BRASS[4], 'z': BRASS[5]}


def mechanical_arm() -> Canvas:
    """The arm lying corner to corner: the shoulder's plate at the top right, the open hand at the bottom left."""
    return art('''
................
..........cdd...
.........bcddc..
........kbccdcb.
.......utkbccba.
......xzutkbba..
.....yzxtsska...
....tuyxs.......
...bctkt........
..kbyktb........
..cbkybk........
.tubbkb.........
tu.tkb..........
t.tu............
..t.............
................
''', LEGEND)


def mechanical_leg() -> Canvas:
    """The leg standing: the socket, two pistons down to the knee, the shin, and the sole."""
    return art('''
.....cddddc.....
.....bcdddb.....
.....bccccb.....
.....abbbba.....
......kllk......
.....yutuz......
.....xustx......
.....ttkkt......
.....kltlk......
.....bcccb......
.....ykyky......
.....bkbkb......
.....abkba......
......kts.......
...kllllllk.....
...kkkkkkkk.....
''', LEGEND)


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
    out.append(limbs_sheet().save(a / 'textures/entity/mechanical_limbs.png'))
    out += write_items(a, [('mechanical_arm', mechanical_arm), ('mechanical_leg', mechanical_leg)])
    return out
