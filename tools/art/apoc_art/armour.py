"""apoc-guns' armour (M3.5): three helmets and four pieces of body armour, their icons and how each looks worn.

Worn, each is vanilla's first armour sheet (64 by 32): a helmet is a shell over the head box, open at the face; body armour
covers the trunk only, the arms bare, except the heavy armour's shoulder guards. Plain military kit, worn but not filthy.
"""
from __future__ import annotations

from . import palette as P
from .icons import art, write_items
from .palette import ramp
from .px import Canvas, h01, mix

COYOTE = ramp('coyote', '#2b2418', '#3f3524', '#574a33', '#726145', '#8d7a58', '#a8946e', '#c2ae88')
STRAP = P.CHARCOAL
WHITE = P.CALCITE


def legend(body, **extra):
    """Letters a… for the body's ramp, darkest first; the rest as given."""
    out = {chr(ord('a') + i): body[i] for i in range(len(body.hexes))}
    return out | extra


# --- Icons ------------------------------------------------------------------------------------------------------------

def steel_helmet() -> Canvas:
    return art("""
................
................
................
.....cddddc.....
...cdeeeeeedc...
..cdeeffeeeedc..
..ddeffeeeeedd..
.cdeeeeeeeeeedc.
.cdeeeeeeeeeedc.
bbcccccccccccccb
abbbbbbbbbbbbbba
...k........k...
....k......k....
.....kkkkkk.....
................
................
""", legend(P.OLIVE, k=P.LEATHER[2]))


def kevlar_helmet() -> Canvas:
    return art("""
................
................
................
.....cddddc.....
...cdeeeeeedc...
..cdeeffeeeedc..
..ddeffeeeeedd..
.cdeeeeeeeeeedc.
.cKKKKKKKKKKKKc.
.cdeeeeeeeeeedc.
.bdeeedccdeeedb.
.bdeeb....beedb.
..bdb......bdb..
...k........k...
....kkkkkkkk....
................
""", legend(COYOTE, K=P.OLIVE[2], k=STRAP[2]))


def combat_helmet() -> Canvas:
    return art("""
................
................
.......mm.......
.....cdMMdc.....
...cdeeMMeedc...
..cdeeffeeeedc..
..ddeffeeeeedd..
.cSssssssssssSc.
.cdeeeeeeeeeedc.
.cdeeeeeeeeeedc.
.bdeeb....beedb.
.bddb......bddb.
..k..........k..
...k........k...
....kkkkkkkk....
................
""", legend(P.CHARCOAL, M=P.IRON[4], m=P.IRON[2], S=P.IRON[5], s=P.IRON[3], k=STRAP[1]))


def soft_vest() -> Canvas:
    return art("""
................
....cc....cc....
...cddc..cddc...
...cdddccdddc...
..ccdddddddddc..
..cdddeeeedddc..
..cdddeeeedddc..
..cdddddddddddc.
..cFFFFFFFFFFFc.
..cdddddddddddc.
..cdddddddddddc.
..cdddddddddddc.
...ccccccccccc..
................
................
................
""", legend(P.CHARCOAL, F=P.CHARCOAL[1]))


def police_vest() -> Canvas:
    return art("""
................
....cc....cc....
...cddc..cddc...
...cdddccdddc...
..ccdddddddddc..
..cWWWWWWWWWWc..
..cWkWkWkkWkWc..
..cWWWWWWWWWWc..
..cdddddddddddc.
..cFFFFFFFFFFFc.
..cdddddddddddc.
..cdddddddddddc.
...ccccccccccc..
................
................
................
""", legend(P.NAVY, W=WHITE[6], k=P.NAVY[1], F=P.NAVY[1]))


def plate_carrier() -> Canvas:
    return art("""
................
....bb....bb....
...bddb..bddb...
...bdddbbdddb...
..bbddddddddbb..
..bdeeeeeeeedb..
..bdcccccccccb..
..bdeeeeeeeedb..
..bdcccccccccb..
..bdeeeeeeeedb..
..bfffbfffbfffb.
..bfggbfggbfggb.
..bfffbfffbfffb.
..bbbbbbbbbbbbb.
................
................
""", legend(COYOTE))


def heavy_armor() -> Canvas:
    return art("""
................
...ccccccccc....
.ccdgggggggdcc..
cddcdddddddcddc.
cdddeeeeeeedddc.
cdd.eeeeeeed.ddc
cdd.eSSSSSSd.ddc
.c..eeeeeeed..c.
....eSSSSSSd....
....eeeeeeed....
....dddddddd....
.....deeeed.....
.....deeeed.....
......dddd......
................
................
""", legend(P.OLIVE, S=P.OLIVE[2]))


ICONS = (steel_helmet, kevlar_helmet, combat_helmet, soft_vest, police_vest, plate_carrier, heavy_armor)


# --- Worn -------------------------------------------------------------------------------------------------------------

def box(c: Canvas, u: int, v: int, w: int, h: int, d: int, paint) -> None:
    """A cuboid's six faces, where vanilla has them; paint(face, i, j, w, h) gives a colour or None."""
    for face, x0, y0, fw, fh in (('up', u + d, v, w, d), ('down', u + d + w, v, w, d), ('right', u, v + d, d, h), ('front', u + d, v + d, w, h),
                                 ('left', u + d + w, v + d, d, h), ('back', u + 2 * d + w, v + d, w, h)):
        for j in range(fh):
            for i in range(fw):
                col = paint(face, i, j, fw, fh)
                if col:
                    c.put(x0 + i, y0 + j, col)


def shade(body, face, i, j, key, base=4):
    """The body colour, lit from above and the front, with a little wear."""
    n = base + (face == 'up') - (face == 'down') - (face == 'back') - (face in ('left', 'right') and i == 0)
    n += (h01('armour', key, face, i, j) > 0.9) - (h01('armour', key, face, i, j) < 0.08)
    return body[max(0, min(len(body.hexes) - 1, n))]


def helmet(name: str, body, low: int, brow: int, band=None, rails=None, shroud=False) -> Canvas:
    """A shell over the head: down to row {@code low} at the sides and back, {@code brow} at the front."""
    c = Canvas(64, 32)

    def shell(face, i, j, w, h):
        if face == 'down':
            return None
        if face == 'up':
            return shade(body, face, i, j, name)
        edge = brow if face == 'front' else low
        if j > edge:
            return None
        if j == edge:
            return body[2]                                              # the rim
        if band is not None and j == edge - 2:
            return band
        if rails is not None and face in ('left', 'right') and j == edge - 1 and 1 <= i <= w - 2:
            return rails[i % 2]
        return shade(body, face, i, j, name)
    box(c, 0, 0, 8, 8, 8, shell)

    if shroud:                                                          # the mount for night vision, on the hat's layer
        def mount(face, i, j, w, h):
            if face == 'front' and i in (3, 4) and j in (0, 1):
                return P.IRON[4 if j == 0 else 2]
            return None
        box(c, 32, 0, 8, 8, 8, mount)
    return c


def vest(name: str, body, rows: int, paint_front=None, straps=STRAP[2], shoulders=False) -> Canvas:
    """Body armour over the trunk, rows 0 to {@code rows} - 1 of it; the arms bare unless it has shoulder guards."""
    c = Canvas(64, 32)

    def trunk(face, i, j, w, h):
        if face == 'down':
            return None
        if face == 'up':
            return straps if i in (1, 2, 5, 6) else None                  # over the shoulders, the neck left out
        if j >= rows:
            return None
        if j == rows - 1:
            return body[2]
        if face == 'front' and paint_front is not None:
            col = paint_front(i, j)
            if col:
                return col
        if face in ('left', 'right') and j in (5, 6):
            return straps                                               # the side straps
        return shade(body, face, i, j, name)
    box(c, 16, 16, 8, 12, 4, trunk)

    if shoulders:
        def guard(face, i, j, w, h):
            if face == 'down' or face != 'up' and j > 3:
                return None
            if face != 'up' and j == 3:
                return body[2]
            return shade(body, face, i, j, name + 'arm')
        box(c, 40, 16, 4, 12, 4, guard)
    return c


def worn() -> dict[str, Canvas]:
    def police(i, j):
        if j in (2, 3, 4):
            if j == 3 and i in (1, 3, 4, 6):
                return P.NAVY[1]                                         # the word, too small to read
            return WHITE[6 if j != 4 else 5]
        return None

    def carrier(i, j):
        if j in (2, 4):
            return COYOTE[2]                                             # webbing
        if 6 <= j <= 8:
            if i in (0, 3, 6) or i == 7:
                return COYOTE[2]
            return COYOTE[5 if j == 6 else 4]                            # three pouches
        return None

    def plates(i, j):
        if j in (3, 6) and 1 <= i <= 6:
            return P.OLIVE[2]
        if j == 0:
            return P.OLIVE[6]                                            # the collar
        return None

    return {
        'steel_helmet': helmet('steel_helmet', P.OLIVE, low=4, brow=1),
        'kevlar_helmet': helmet('kevlar_helmet', COYOTE, low=5, brow=1, band=P.OLIVE[2]),
        'combat_helmet': helmet('combat_helmet', P.CHARCOAL, low=3, brow=1, rails=(P.IRON[5], P.IRON[3]), shroud=True),
        'soft_vest': vest('soft_vest', P.CHARCOAL, rows=9),
        'police_vest': vest('police_vest', P.NAVY, rows=10, paint_front=police),
        'plate_carrier': vest('plate_carrier', COYOTE, rows=10, paint_front=carrier),
        'heavy_armor': vest('heavy_armor', P.OLIVE, rows=12, paint_front=plates, shoulders=True),
    }


def export(root) -> list:
    from .export import assets
    a = assets(root, 'guns', 'apoc_guns')
    out = write_items(a, [(f.__name__, f) for f in ICONS])
    return out + [c.save(a / 'textures/models/armor' / f'{name}.png') for name, c in worn().items()]
