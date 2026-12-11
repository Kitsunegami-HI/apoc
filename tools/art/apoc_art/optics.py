"""apoc-optics' gear for the night (夜里的装备): a flashlight, a headlamp, five pairs of night vision goggles, a thermal imager, and
a light for a gun.

Each is an icon (16x16, drawn like apoc-raid's goods, see {@code icons}) and a model of boxes, which comes in two looks:

  off   a lamp that is out; goggles flipped up, off the eyes
  on    a lamp that is lit; goggles down, in front of the eyes

The two share a sheet. What is worn shows as its model on the head, the flashlight as its model in a hand; everywhere else
an item is its icon. The gun's light has no model: the game does not draw it on the gun.

A worn model is twice as fine as the head it sits on: the head is the model's whole cube, 16 to a side, and its face is the
north side. The game draws an item on a head at 5/8 of a block to 16, and the head is half a block: hence HEAD, 0.8. The
outer layer of a skin stands 1 off the head, a helmet 2 (a hood's mask 3). So the strap, 1.25 thick, is over the hair and
under a helmet, and what is screwed to the front of it comes through the helmet's front, where a helmet has its mount.
"""
from __future__ import annotations

import math
from dataclasses import replace

from PIL import Image

from . import palette as P
from .blockmodel import Block, Painter, Tx, no_flicker
from .emplacements import tube
from .goods import GLASS, PHOSPHOR
from .icons import RED, art, ink_outline, keys
from .merchants import HAZARD
from .palette import Ramp, ramp
from .px import Canvas, Colour, h01, mix

COYOTE = ramp('coyote', '#2b2013', '#43341f', '#5f4b2e', '#7d6640', '#9a8155', '#b69d6f', '#cfb98e')
BLACK = ramp('gear_black', '#0c0d0f', '#15171a', '#202327', '#2d3136', '#3d4248', '#535960', '#737a82')
WEBBING = ramp('webbing', '#241d12', '#39301f', '#52462f', '#6d5f42', '#887957', '#a4956f', '#bfb189')
PALE = ramp('white_phosphor', '#10202f', '#1f4058', '#4a86a8', '#86c2e0', '#bde7f8', '#e6f8ff', '#ffffff')
GERMANIUM = ramp('germanium', '#1d0c2e', '#47145a', '#8a1f5c', '#cf3a34', '#f2742a', '#ffb44a', '#ffeaa8')
LAMP = ramp('lamp', '#b8742a', '#e09a35', '#f0b548', '#ffd476', '#ffeeb4', '#fffadf', '#ffffff')
"""A lit lamp's glass."""

HEAD = 0.8
LAMPS = ('flashlight', 'headlamp', 'weapon_light')


# --- Icons ------------------------------------------------------------------------------------------------------------------

def _lamp_glass(on: bool) -> dict[str, Colour]:
    """A lamp's glass, for a picture in letters: W its glint, then 6 to 3."""
    return {'W': LAMP[6] if on else GLASS[6], **{str(k): LAMP[k] if on else GLASS[k - 1] for k in range(3, 7)}}


def flashlight(on: bool = False) -> Canvas:
    c, iron, glass = Canvas(16, 16), P.IRON, _lamp_glass(on)
    for y in range(16):
        for x in range(16):
            dx, dy = x - 10.6, y - 4.4
            back, side = (dy - dx) / math.sqrt(2), (dx + dy) / math.sqrt(2)                          # from the middle of its glass
            if math.hypot(back / 1.5, side / 3.5) <= 1:
                c.put(x, y, glass['W' if (x, y) == (9, 3) else '6' if side < -1.2 else '5' if side < 1 else '4' if side < 2.2 else '3'])
            elif math.hypot(back / 2.4, side / 4.5) <= 1:
                c.put(x, y, iron[6 if side < -1 else 5 if side < 2 else 4])
            elif 0 < back < 12 and abs(side) <= (1.6 if back > 11 else max(2.1, 5.15 - 0.75 * max(1, back))):
                grooved = 6.2 < back < 10.4 and (x - y) % 2
                c.put(x, y, iron[(5 if side < -1 else 4 if side < 0.4 else 3 if side < 1.5 else 2) - grooved + (back > 10.4)])
    c.put(6, 7, RED[3])
    ink_outline(c)
    return c


def headlamp(on: bool = False) -> Canvas:
    return art("""
................
....xxxxxxxx....
..xx........xx..
.x............x.
.Y............y.
.Y............y.
.YY..EFFFFE..yy.
.cYYEFGGGGFEyyc.
.ccYFEW665EDycc.
..ccE666655Dcc..
...cE665554Dc...
....E655543D....
....DE4443DC....
....DDDDDDCC....
.....CCCCCC.....
................
""", keys(P.CHARCOAL, P.IRON, Y=HAZARD[3], y=HAZARD[2], x=HAZARD[1]) | _lamp_glass(on))


def old_monocular() -> Canvas:
    return art("""
................
.......FEED.....
.......E..D.....
...fggfDEDC.....
..geddfgffee....
.gfcbbddfeeedkk.
.fcb122bdfeedKkj
.fb13443bfeDdKkj
.eb24564bfeddKkj
.eb34654bfeddkkj
.db24443beeddkkj
.dcb232bceddckkj
..dcbbbcdddc.jj.
...dcccccccc....
.....bbbbb......
................
""", keys(P.OLIVE, P.IRON, PHOSPHOR, k=P.CHARCOAL[3], K=P.CHARCOAL[5], j=P.CHARCOAL[2]))


def old_binocular() -> Canvas:
    return art("""
................
..Kkkj....Kkkj..
..kkkj.EE.kkkj..
..gfed.FD.gfed..
..gfedgffegfec..
..gfEdfeedgfec..
..gfedfccdgfec..
.ggfedd..gfeEdc.
.gfeddc..gfeddc.
.fd111c..fd111c.
.e13442..e13442.
.e24653..e24653.
.d13442..d13442.
..c222b...c222b.
..bbbb....bbbb..
................
""", keys(P.OLIVE, P.IRON, PHOSPHOR, K=P.CHARCOAL[5], k=P.CHARCOAL[3], j=P.CHARCOAL[2]))


def new_binocular() -> Canvas:
    return art("""
................
......FGFE......
..ge..FEED..ge..
..fecGEDDCBfdc..
..gedFEDDCBged..
..gedc.DC..ged..
.ggfed....ggfed.
.gfeddc..gfeddc.
.FEEEDC..FEEEDC.
FE3443DBFE3443DB
E346543CE346543C
E466543CE466543C
E355443BE355443B
D344332BD344332B
.CB32BB..CB32BB.
................
""", keys(BLACK, P.IRON, PHOSPHOR))


def _four(body: Ramp, lens: Ramp) -> Canvas:
    return art("""
................
......EFFE......
......EDDC......
.....GEDDCB.....
.gfeddddddddddc.
.gfedddddddddcb.
.gfegfed.gfefec.
.gfegfed.gfefec.
.gfegfed.gfefec.
.kjkgfed.gfekjk.
.354gfed.gfe354.
.465kjjk.kjk465.
.354.354.354354.
....465..465....
....354..354....
................
""", keys(body, P.IRON, lens, k=P.CHARCOAL[1], j=P.CHARCOAL[2]))


def quad() -> Canvas:
    return _four(COYOTE, PHOSPHOR)


def white_phosphor() -> Canvas:
    return _four(BLACK, PALE)


def thermal() -> Canvas:
    return art("""
................
.....EFFED......
......DDC.......
..eeeefeeeeed...
.gfeeeeeeeedddc.
.feeDEEEEDcdGEc.
.fdDCBBBBCCdFDc.
.fEDB5543BDCccc.
.eEC566543CDrcb.
.eEC565433CDccb.
.eEC544332CDccb.
.dDC443321CCccb.
.ddDB3321BCcbb..
..ccDCCCCCbbb...
.....CBBBB......
................
""", keys(P.CHARCOAL, P.IRON, GERMANIUM, r=RED[3]))


def weapon_light(on: bool = False) -> Canvas:
    return art("""
................
................
......GF.GF.GF..
......FEEEEEEED.
...FFE..CDDDC...
..F66FE.CCCCB...
.FW66FEDgffffff.
.F6665EDfeeeeeed
.F6655EDfekkeked
.F6655EDfdkkdkdd
.F5554EDfdddddd.
.E5543EDdcccccc.
..E43ED.........
...DDC..........
................
................
""", keys(COYOTE, P.IRON, k=P.CHARCOAL[2]) | _lamp_glass(on))


ITEMS = (flashlight, headlamp, weapon_light, old_monocular, old_binocular, new_binocular, quad, white_phosphor, thermal)


# --- Surfaces ---------------------------------------------------------------------------------------------------------------

def coat(r: Ramp, base: int, chips: float = 0.0) -> Painter:
    """Painted metal: lit along the top, dark along the bottom; {@code chips} of its edges are down to the metal."""
    def paint(tx: Tx) -> Colour:
        n = h01('optics', 'coat', tx.face, tx.i, tx.j, tx.w, tx.h)
        if tx.edge == 0 and n < chips:
            return P.IRON[5]
        side = tx.face not in ('up', 'down') and tx.h > 2
        return r[base + (side and tx.j == 0) - (side and tx.j == tx.h - 1) - (n > 0.9)]
    return paint


def turned_metal(*bands, chips: float = 0.0) -> Painter:
    """Round a tube along z: {@code bands} are (as far back as, ramp, shade), the front one first."""
    def paint(tx: Tx) -> Colour:
        r, base = next(((r, base) for z, r, base in bands if tx.z < z), bands[-1][1:])
        n = h01('optics', 'tube', tx.face, tx.i, round(tx.z * 2), tx.w)
        if n < chips:
            return P.IRON[5]
        return r[base + (tx.face == 'up') - (n > 0.92)]
    return paint


def flat(c: Colour) -> Painter:
    return lambda tx: c


def rubber(tx: Tx) -> Colour:
    return P.CHARCOAL[2 + (tx.face == 'up') - (round(tx.z * 2) % 2)]


def cloth(r: Ramp, base: int, stripe: Colour | None = None) -> Painter:
    """Webbing: a stitched edge each side; {@code stripe}: a coloured line along the middle."""
    def paint(tx: Tx) -> Colour:
        across, n, along = (tx.j, tx.h, tx.i) if tx.w >= tx.h else (tx.i, tx.w, tx.j)
        if n >= 3 and across == n // 2 and stripe:
            return stripe
        return r[base + (across == 0) - (across == n - 1) - (along % 3 == 2 and 0 < across < n - 1)]
    return paint


def lens(r: Ramp, on: bool) -> Painter:
    """Coated glass: brightest at its top left, as you look at it."""
    def paint(tx: Tx) -> Colour:
        k = 5.4 - 1.8 * (tx.i + tx.j + 1) / tx.w - 1.6 * abs(tx.i - tx.j) / tx.w
        if tx.i == tx.j == 1:
            k = 6 if tx.w > 3 else 5
        return r[round(k)] if on else mix(r[round(k) - 2], P.CHARCOAL[1], 0.25)
    return paint


def lamp_glass(on: bool) -> Painter:
    def paint(tx: Tx) -> Colour:
        d = math.hypot((tx.i + 0.5) / tx.w - 0.5, (tx.j + 0.5) / tx.h - 0.5)
        if on:
            return LAMP[6 if d < 0.22 else 5 if d < 0.4 else 4]
        return GLASS[5 if (tx.i, tx.j) == (1, 1) else 1 if d < 0.2 else 4 if tx.i + tx.j < tx.w - 1 else 3]
    return paint


# --- What goes into most of them --------------------------------------------------------------------------------------------

def strap(b: Block, paint: Painter) -> None:
    """A band round the head, and one over the top of it."""
    o, y0, y1 = 1.25, 11, 14
    b.box((-o, y0, -o), (16 + o, y1, 0), paint, skip=('south',))
    b.box((-o, y0, 16), (16 + o, y1, 16 + o), paint, skip=('north',))
    b.box((-o, y0, 0), (0, y1, 16), paint, only=('west', 'up', 'down'))
    b.box((16, y0, 0), (16 + o, y1, 16), paint, only=('east', 'up', 'down'))
    b.box((6.5, y1, -o), (9.5, 16 + o, 0), paint, only=('north', 'west', 'east', 'up'))
    b.box((6.5, 16, 0), (9.5, 16 + o, 16), paint, only=('west', 'east', 'up'))
    b.box((6.5, y1, 16), (9.5, 16 + o, 16 + o), paint, only=('south', 'west', 'east', 'up'))


def mount(b: Block, r: Ramp) -> None:
    """The plate on the forehead and its hinge."""
    def plate(tx: Tx) -> Colour:
        if tx.face == 'north' and tx.i in (0, tx.w - 1) and tx.j in (1, tx.h - 2):
            return P.IRON[6]
        return coat(r, 3)(tx)
    b.box((5, 10.8, -3.8), (11, 16.2, 0), plate, skip=('south',))
    b.box((6.3, 12.2, -5.2), (9.7, 15.4, -3.8), coat(P.IRON, 2), skip=('south',))
    b.box((5.5, 13.1, -5), (10.5, 14.5, -3.9), coat(P.IRON, 4), only=('west', 'east', 'up', 'down', 'north'))


def tipped(b: Block, on: bool, degrees: float, middle, to):
    """Where a device goes: what it gives back names the part for the boxes that make it up. When it is on they stay as
    they are; off, they are tipped up by {@code degrees}, so that {@code middle} (its y and z) comes to {@code to}."""
    c, s = math.cos(math.radians(degrees)), math.sin(math.radians(degrees))
    y, z = to[0] - c * middle[0] + s * middle[1], to[1] - s * middle[0] - c * middle[1]
    n = (1 - c) ** 2 + s ** 2
    flip = () if on else (('x', degrees, (8, ((1 - c) * y - s * z) / n, (s * y + (1 - c) * z) / n)),)

    def part(name: str = 'up', *turns) -> str:
        """{@code turns}: the device's own, before it is tipped up."""
        return b.part(name, *turns, *flip) if turns or flip else ''
    return part


def arm(b: Block, on: bool, y: float, z: float) -> None:
    """What holds a device to the hinge: down to {@code y}, its front at {@code z}; or up."""
    b.box(*(((7.2, y, z), (8.8, 14.4, z + 1.3)) if on else ((7.2, 13.4, -7.2), (8.8, 16.5, -5))), coat(P.IRON, 3))


def barrel(b: Block, x: float, y: float, z0: float, z1: float, r: float, t: float, paint: Painter, rim: Painter | None = None,
           glass: Painter | None = None, back: Painter | None = None, sunk: float = 0.8, part: str = '', lit: bool = False) -> None:
    """A round tube from {@code z0} back to {@code z1}, hollow to {@code r}; {@code glass} in its front, {@code back} in its other end."""
    tube(b, 'z', (x, y), r, t, z0, z1, paint, inside=flat(P.CHARCOAL[0]), rim=rim or (lambda tx: paint(replace(tx, i=1, w=3))), part=part)
    if glass:
        b.plane((x - r, y - r, z0 + sunk), (x + r, y + r, z0 + sunk), 'north', glass, part=part, lit=lit)
    if back:
        b.plane((x - r, y - r, z1 - 0.4), (x + r, y + r, z1 - 0.4), 'south', back, part=part)


# --- Worn -------------------------------------------------------------------------------------------------------------------

EYES = (4, 12)
"""How far across the eyes are."""
EYE = 7
"""And how high: the skin's fifth row of eight."""


def worn_headlamp(b: Block, on: bool) -> None:
    strap(b, cloth(P.CHARCOAL, 4, HAZARD[3]))
    b.box((4.5, 10, -4.6), (11.5, 15.4, -1.5), coat(P.IRON, 3), skip=('south',))
    b.box((3.7, 11.6, -4), (12.3, 13.8, -2.6), coat(P.IRON, 5), only=('west', 'east', 'up', 'down'))
    barrel(b, 8, 12.7, -6.8, -4.6, 2, 1, turned_metal((0, P.IRON, 5)), rim=flat(P.IRON[5]), glass=lamp_glass(on), sunk=0.7, lit=on)
    b.box((7.2, 15.4, -4), (8.8, 16, -2.6), flat(RED[3]), skip=('down',))
    b.box((4.5, 10, 17.5), (11.5, 15, 20.5), coat(P.CHARCOAL, 3), skip=('north',))                  # the batteries


def worn_old_monocular(b: Block, on: bool) -> None:
    strap(b, cloth(WEBBING, 3))
    mount(b, P.OLIVE)
    x, olive, iron = EYES[1], coat(P.OLIVE, 3, chips=0.12), coat(P.IRON, 3)
    at = tipped(b, on, 65, (EYE, -6), (17.6, -7.6))
    p = at()
    barrel(b, x, EYE, -2.8, -1.3, 1.9, 1.1, rubber, back=flat(PHOSPHOR[4 if on else 1]), part=p)
    barrel(b, x, EYE, -7, -2.8, 2, 0.9, turned_metal((-5.6, P.OLIVE, 3), (-4.6, P.IRON, 3), (0, P.OLIVE, 3), chips=0.06), part=p)
    barrel(b, x, EYE, -10.6, -7, 2.4, 1.1, turned_metal((-10, P.CHARCOAL, 2), (0, P.OLIVE, 2), chips=0.08), rim=flat(P.CHARCOAL[2]),
           glass=lens(PHOSPHOR, on), part=p)
    b.box((14.6, 5.8, -6.4), (16.4, 8.2, -3.4), iron, part=p)                                         # where its battery goes
    b.box((7, 9.6, -5.8), (13.2, 11.2, -4.2), olive, part=p)
    arm(b, on, 11.2, -6.4)


def worn_old_binocular(b: Block, on: bool) -> None:
    strap(b, cloth(WEBBING, 3))
    mount(b, P.OLIVE)
    olive, iron = coat(P.OLIVE, 3, chips=0.12), coat(P.IRON, 3)
    at = tipped(b, on, 65, (EYE, -6), (17.6, -7.6))
    p = at()
    for x in EYES:
        barrel(b, x, EYE, -2.6, -1.3, 1.9, 1.1, rubber, back=flat(PHOSPHOR[4 if on else 1]), part=p)
        b.box((x - 3.4, 3.7, -6.6), (x + 3.4, 10.3, -2.6), olive, part=p)
        barrel(b, x, EYE, -10.2, -6.6, 2, 1, turned_metal((-9.4, P.CHARCOAL, 2), (0, P.OLIVE, 2), chips=0.08),
               rim=flat(P.CHARCOAL[2]), glass=lens(PHOSPHOR, on), part=p)
    b.box((7.4, 6.6, -6.2), (8.6, 10, -3), coat(P.OLIVE, 2), part=p)
    b.box((3, 10.3, -5.8), (13, 11.6, -3.4), iron, part=p)                                            # the battery's tube
    b.box((13, 10.4, -5.7), (13.8, 11.5, -3.5), flat(RED[2]), part=p)
    arm(b, on, 11.6, -6)


def worn_new_binocular(b: Block, on: bool) -> None:
    strap(b, cloth(P.CHARCOAL, 3))
    mount(b, BLACK)
    at = tipped(b, on, 70, (EYE, -5.4), (17.4, -7.2))
    p = at()
    for x in EYES:
        barrel(b, x, EYE, -2.8, -1.3, 1.6, 1, rubber, back=flat(PHOSPHOR[4 if on else 1]), part=p)
        barrel(b, x, EYE, -5.8, -2.8, 1.5, 0.9, turned_metal((-4.8, BLACK, 4), (0, BLACK, 3)), part=p)
        barrel(b, x, EYE, -9.2, -5.8, 2, 0.9, turned_metal((-8.4, P.IRON, 4), (0, BLACK, 3)), rim=flat(P.IRON[4]),
               glass=lens(PHOSPHOR, on), part=p)
    b.box((3.4, 9.3, -5.4), (12.6, 10.7, -3.2), coat(BLACK, 3), part=p)
    b.box((6.4, 8.7, -6), (9.6, 11.6, -2.8), coat(P.IRON, 2), part=p)
    b.plane((7.4, 9.6, -6.05), (8.4, 10.6, -6.05), 'north', flat(PHOSPHOR[4 if on else 1]), part=p)
    arm(b, on, 11.6, -5.8)


def _worn_four(b: Block, on: bool, body: Ramp, base: int, glass: Ramp) -> None:
    """Two tubes ahead, and one out to each side."""
    strap(b, cloth(body, base - 1))
    mount(b, body)
    at = tipped(b, on, 70, (EYE, -5.4), (17.6, -7.2))
    p = at()
    tubes = [(x, p) for x in (5.3, 10.7)]
    for name, x, degrees in (('left', 0.3, 20), ('right', 15.7, -20)):
        tubes.append((x, at(name, ('y', degrees, (x, EYE, -2)))))
    for x, part in tubes:
        barrel(b, x, EYE, -3, -1.3, 1.4, 0.9, rubber, back=flat(glass[4 if on else 1]), part=part)
        barrel(b, x, EYE, -9, -3, 1.5, 0.8, turned_metal((-8.2, P.CHARCOAL, 2), (-7.2, body, base - 1), (-4.6, body, base), (0, body, base - 1)),
               rim=flat(P.CHARCOAL[2]), glass=lens(glass, on), part=part)
    b.box((-1.4, 9, -5.6), (17.4, 10.6, -3.2), coat(body, base), part=p)
    b.box((5.8, 8.8, -6.2), (10.2, 11.6, -2.8), coat(body, base - 1), part=p)
    b.plane((7.5, 9.6, -6.25), (8.5, 10.6, -6.25), 'north', flat(glass[4 if on else 1]), part=p)
    b.box((4.4, 9.5, 17.5), (11.6, 15, 20.4), coat(body, base), skip=('north',))                     # the batteries
    b.box((6.5, 15, 17.5), (9.5, 15.6, 19.6), coat(P.IRON, 3), skip=('down',))
    arm(b, on, 11.6, -5.8)


def worn_quad(b: Block, on: bool) -> None:
    _worn_four(b, on, COYOTE, 4, PHOSPHOR)


def worn_white_phosphor(b: Block, on: bool) -> None:
    _worn_four(b, on, BLACK, 3, PALE)


def worn_thermal(b: Block, on: bool) -> None:
    strap(b, cloth(P.CHARCOAL, 3))
    mount(b, P.CHARCOAL)
    box, iron = coat(P.CHARCOAL, 4), coat(P.IRON, 3)
    at = tipped(b, on, 65, (EYE, -5), (17.6, -7.4))
    p = at()
    b.box((1.6, 4.6, -2.6), (14.4, 9.6, -1.3), rubber, part=p)
    b.box((1, 3.6, -7.4), (15, 10.6, -2.6), box, part=p)
    b.box((2.4, 10.6, -6.6), (13.6, 11.6, -3.4), coat(P.CHARCOAL, 3), skip=('down',), part=p)
    barrel(b, 7.2, EYE, -9.6, -7.4, 3, 1.2, turned_metal((0, P.IRON, 3)), rim=flat(P.IRON[4]), glass=lens(GERMANIUM, True), part=p)
    b.plane((12.6, 8.2, -7.45), (13.6, 9.2, -7.45), 'north', flat(RED[3 if on else 0]), part=p)
    for x0, x1, face in ((0.4, 1, 'east'), (15, 15.6, 'west')):
        b.box((x0, 5, -6.6), (x1, 9, -3.6), iron, skip=(face,), part=p)
    arm(b, on, 11.6, -6)


# --- Held -------------------------------------------------------------------------------------------------------------------

def held_flashlight(b: Block, on: bool) -> None:
    """Along z, its lamp to the front."""
    def grip(tx: Tx) -> Colour:
        return P.IRON[3 + (tx.face == 'up') - ((tx.i + round(tx.z)) % 2)]
    barrel(b, 8, 8, 0, 3, 2.1, 0.9, turned_metal((1, P.IRON, 5), (4, P.IRON, 3)), rim=flat(P.IRON[5]), glass=lamp_glass(on), sunk=0.7, lit=on)
    barrel(b, 8, 8, 3, 5, 1.4, 0.9, turned_metal((4, P.IRON, 3), (6, P.IRON, 4)))
    barrel(b, 8, 8, 5, 13.5, 0.9, 0.9, grip)
    barrel(b, 8, 8, 13.5, 16, 1.2, 0.9, turned_metal((14.4, P.IRON, 5), (17, P.IRON, 3)), back=flat(RED[2]))
    b.box((7.2, 9.7, 5.6), (8.8, 10.4, 8), flat(LAMP[2] if on else RED[2]), skip=('down',), lit=on)


MODELS = {'flashlight': held_flashlight, 'headlamp': worn_headlamp, 'old_monocular': worn_old_monocular, 'old_binocular': worn_old_binocular,
          'new_binocular': worn_new_binocular, 'quad': worn_quad, 'white_phosphor': worn_white_phosphor, 'thermal': worn_thermal}

HANDS = ('thirdperson_righthand', 'thirdperson_lefthand', 'firstperson_righthand', 'firstperson_lefthand')
WORN = {'head': {'scale': [HEAD] * 3}}
HELD = {
    # Level, when the arm hangs as it does with something in the hand (18 degrees forward).
    'thirdperson_righthand': {'rotation': [72, 0, 0], 'translation': [0, 0.5, 2], 'scale': [0.5] * 3},
    'firstperson_righthand': {'rotation': [4, 8, 0], 'translation': [-0.5, 2.8, -1], 'scale': [0.5] * 3},
}
"""How a model is put on a head, and in a hand (the left is the right's mirror image)."""


def build(name: str) -> tuple[dict, dict, Image.Image]:
    """The model off, the model on, and the sheet both are painted on."""
    off, on = (Block(f'apoc_optics:item/gear/{name}') for _ in range(2))
    on.sheets = off.sheets
    for b, lit in ((off, False), (on, True)):
        MODELS[name](b, lit)
    models = []
    for b in (off, on):
        m, textures, _ = b.build()
        for part in m.get('children', {'': m}).values():
            no_flicker(part['elements'])
        del m['parent']                                                     # a block's: what it says is how a block is held
        models.append({**m, 'display': HELD if name == 'flashlight' else WORN})
    return *models, textures['']


def item(name: str, on: bool) -> dict:
    """The item's own model: its icon, but where it is worn or held its {@link build} model, if it has one. When the item's property
    {@code apoc_optics:on} is 1, the game takes the one that is on instead."""
    look = name + '_on' * on
    icon = look if name in LAMPS else name
    m = {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'apoc_optics:item/{icon}'}}
    if name in MODELS:
        m = {'parent': 'neoforge:item/default', 'loader': 'neoforge:separate_transforms', 'textures': {'particle': f'apoc_optics:item/{icon}'},
             'base': m, 'perspectives': {k: {'parent': f'apoc_optics:item/gear/{look}'} for k in (HANDS if name == 'flashlight' else ('head',))}}
    if not on:
        m['overrides'] = [{'predicate': {'apoc_optics:on': 1}, 'model': f'apoc_optics:item/{name}_on'}]
    return m


def export(root) -> list:
    from .export import assets, model_json
    a = assets(root, 'optics', 'apoc_optics')
    out = []

    def write(path: str, m: dict) -> None:
        out.append(a / 'models/item' / f'{path}.json')
        out[-1].parent.mkdir(parents=True, exist_ok=True)
        out[-1].write_text(model_json(m), encoding='utf-8')

    for draw in ITEMS:
        name = draw.__name__
        out.append(draw().save(a / 'textures/item' / f'{name}.png'))
        if name in LAMPS:
            out.append(draw(True).save(a / 'textures/item' / f'{name}_on.png'))
        for lit in (False, True):
            write(name + '_on' * lit, item(name, lit))
        if name in MODELS:
            off, on, sheet = build(name)
            out.append(a / 'textures/item/gear' / f'{name}.png')
            out[-1].parent.mkdir(parents=True, exist_ok=True)
            sheet.save(out[-1])
            for lit, m in ((False, off), (True, on)):
                write(f'gear/{name}' + '_on' * lit, m)
    return out
