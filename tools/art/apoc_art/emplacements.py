"""apoc-facility's emplacements: the heavy machine gun (重机枪), the mast lamp (高杆灯) and the searchlight (探照灯).

  heavy machine gun   the classic heavy gun on its tripod: a long barrel in a pierced sleeve, a square receiver, two spade
                      grips, an ammunition box on its left. The barrel lies at y 19.6, over the two courses of sandbags in
                      the block before it. Mount and gun are two models: the gun turns (AXIS)
  mast lamp           poles to stack, and a head whose ring of lamps, looking down and out, fills 3 by 1 by 3
  searchlight         a drum with a glass at one end and fins at the other, so its way is plain
"""
from __future__ import annotations

import math

from . import palette as P
from .arkkit import bevelled, flat
from .blockmodel import Block, Painter, Tx, turned
from .generator import hazard, olive
from .merchants import BRASS
from .px import Colour, h01, mix

STATES = ('on', 'off', 'broken')
WARM = (255, 244, 214, 255)
HOT = (255, 253, 244, 255)


# --- Surfaces ------------------------------------------------------------------------------------------------------------

def gunmetal(base: int = 2) -> Painter:
    """Blued steel, worn bright along its edges."""
    def paint(tx: Tx) -> Colour:
        r = h01('emp', 'gun', tx.face, tx.i, tx.j, tx.w, tx.h)
        i = base + bevelled(tx) - (r < 0.1)
        return P.IRON[5] if tx.edge == 0 and r > 0.92 else P.IRON[max(0, i)]
    return paint


def steel(base: int = 4) -> Painter:
    """Galvanised steel: pale, mottled."""
    def paint(tx: Tx) -> Colour:
        r = h01('emp', 'zinc', tx.face, tx.i // 2, tx.j // 2)
        return P.IRON[base + bevelled(tx) + (r > 0.75) - (r < 0.2)]
    return paint


def wood(tx: Tx) -> Colour:
    return P.WOOD[(4 if tx.i == 0 else 3) - (tx.j % 3 == 2)]


def brass_rounds(tx: Tx) -> Colour:
    """A belt of rounds, side by side."""
    k = tx.i if tx.w >= tx.h else tx.j
    return (BRASS[5], BRASS[3])[k % 2]


def burnt(under: Painter) -> Painter:
    """{@code under}, blackened."""
    def paint(tx: Tx) -> Colour:
        c = under(tx)
        return mix(c, P.CHARCOAL[0], 0.35 + 0.35 * h01('emp', 'burn', tx.face, tx.i, tx.j)) if c else c
    return paint


def tube(b: Block, axis: str, centre, r: float, t: float, lo: float, hi: float, outside: Painter, inside: Painter | None = None,
         rim: Painter | None = None, between: Painter | None = None, **kw) -> None:
    """An eight-sided tube along y or z: plates {@code t} thick round a hollow {@code r} from middle to flat, from
    {@code lo} to {@code hi}. {@code centre}: the other two coordinates; {@code between}: every other plate's painter."""
    half = (r + t) * math.tan(math.pi / 8)
    u, v = centre
    for turned in (False, True):
        for k in range(4):
            side = {0: ((u - half, v + r), (u + half, v + r + t)), 1: ((u - half, v - r - t), (u + half, v - r)),
                    2: ((u + r, v - half), (u + r + t, v + half)), 3: ((u - r - t, v - half), (u - r, v + half))}[k]
            (u0, v0), (u1, v1) = side
            if axis == 'z':
                a, c = (u0, v0, lo), (u1, v1, hi)
                out, inn = (('up', 'down'), ('down', 'up'), ('east', 'west'), ('west', 'east'))[k]
                ends, origin = ('north', 'south'), (u, v, 8)
            else:
                a, c = (u0, lo, v0), (u1, hi, v1)
                out, inn = (('south', 'north'), ('north', 'south'), ('east', 'west'), ('west', 'east'))[k]
                ends, origin = ('up', 'down'), (u, 8, v)
            paint = {out: between if between and turned else outside}
            if inside:
                paint[inn] = inside
            if rim:
                paint.update({e: rim for e in ends})
            b.box(a, c, paint, turn=(axis, 45, origin) if turned else None, **kw)


# --- The heavy machine gun ---------------------------------------------------------------------------------------------------

AXIS = 19.6
"""How high the barrel lies. The gun turns and tilts about (8, AXIS, 8): its rounds leave along the barrel from there, so
the barrel has to run through it. MachineGun.PIVOT in apoc-facility is the same place, in blocks."""
MUZZLE = -16
"""The barrel's end: 8 - MUZZLE out from there (MachineGun.BARREL)."""
PIN = (8, 16.4, 8)
"""The top of the mount, inside the gun's cradle however it points."""


def mount(b: Block) -> None:
    """The tripod: one leg forward, two back, a bar across the back pair. Nothing of it stands where the gun's tail
    comes down when the muzzle goes up."""
    b.box((6.4, 11.4, 6.4), (9.6, 13.6, 9.6), gunmetal(3))
    b.box((7.1, 13.6, 7.1), (8.9, PIN[1], 8.9), gunmetal(2), skip=('down',))
    reach = 13 / math.cos(math.radians(26.6)), 13 / math.cos(math.radians(35.3))
    for name, lean, way, long in (('fore', 26.6, 0, reach[0]), ('left', 35.3, 135, reach[1]), ('right', 35.3, 225, reach[1])):
        part = b.part(name, ('x', lean, (8, 13, 8)), ('y', way, (8, 13, 8)))
        b.box((7, 13 - long * 0.5, 7), (9, 13, 9), olive(2, 'leg'), part=part)
        b.box((6.8, 13 - long * 0.56, 6.8), (9.2, 13 - long * 0.47, 9.2), gunmetal(3), part=part)
        b.box((7.3, 13 - long + 0.6, 7.3), (8.7, 13 - long * 0.5, 8.7), gunmetal(2), part=part, skip=('up',))
    for x, z in ((8, 1.5), (1.9, 14.1), (14.1, 14.1)):                  # the spades
        b.box((x - 1.4, 0, z - 1.4), (x + 1.4, 0.9, z + 1.4), gunmetal(3))
    b.box((3.4, 4.6, 11.4), (12.6, 5.6, 12.4), gunmetal(3))
    b.box((7.5, 5.6, 11.5), (8.5, 7.4, 12.3), gunmetal(4), skip=('down',))
    b.box((6.9, 7.4, 10.9), (9.1, 8.2, 12.9), gunmetal(3))              # a hand wheel
    # A spare box of rounds under it.
    b.box((11.4, 0, 3.4), (15, 4, 9), olive(3, 'can'), skip=('down',))
    b.box((11.2, 4, 3.2), (15.2, 4.8, 9.2), olive(2, 'lid'))
    b.box((12.6, 4.8, 5.4), (13.8, 5.4, 7), gunmetal(4), skip=('down',))


def receiver(b: Block, part: str, under=gunmetal) -> None:
    """What the gun is without its barrel, its box and its lid."""
    put = lambda *a, **k: b.box(*a, part=part, **k)
    put((6.3, 15.6, 5.4), (9.7, 16.8, 11.6), under(3))                  # the cradle
    put((5.6, 16.4, 6.6), (6.4, 18.8, 9.4), under(3), skip=('east',))
    put((9.6, 16.4, 6.6), (10.4, 18.8, 9.4), under(3), skip=('west',))

    def flank(tx: Tx) -> Colour:
        c = under(3)(tx)
        if tx.j == 2 and 1 < tx.i < tx.w - 2:
            return P.IRON[0]                                            # the handle's slot
        if (tx.i, tx.j) in ((1, 1), (tx.w - 2, 1), (1, tx.h - 2), (tx.w - 2, tx.h - 2)):
            return P.IRON[5]                                            # bolts
        return c
    put((6.4, 16.8, 4.4), (9.6, 22, 16), {'west': flank, 'east': flank, 'all': under(3)})
    put((6.8, 18, 2.8), (9.2, 21.2, 4.4), under(3), skip=('south',))    # where the barrel goes in
    # The back plate, the spade grips, the trigger between them.
    put((6.1, 16.6, 16), (9.9, 22.2, 17), under(3))
    for y in (17, 21):
        put((4.5, y, 17), (11.5, y + 0.8, 17.9), under(3))
    for x in (4.4, 10.2):
        put((x, 16.6, 17.9), (x + 1.4, 22.2, 19.3), wood)
    put((7.1, 18.6, 17), (8.9, 20.2, 17.7), flat(BRASS[4]), skip=('north',))
    put((9.6, 19, 11.4), (11.2, 20, 12.4), under(4), skip=('west',))    # the charging handle


def lid(b: Block, part: str, under=gunmetal) -> None:
    b.box((6.6, 22, 5), (9.4, 22.9, 14), under(4), part=part)
    b.box((7.5, 22.9, 11.4), (8.5, 24.8, 12), {'north': lambda tx: P.IRON[0] if tx.j == 1 else P.IRON[4], 'south':
          lambda tx: P.IRON[0] if tx.j == 1 else P.IRON[4], 'all': under(4)}, part=part)
    b.box((7.2, 22.9, 6), (8.8, 23.3, 8), under(4), part=part, skip=('down',))


def sleeve(b: Block, part: str, under=gunmetal) -> None:
    """The pierced sleeve round the barrel, its hoops, the bead of the front sight, the carrying grip."""
    def pierced(odd: int) -> Painter:
        def paint(tx: Tx) -> Colour:
            if int(tx.z + 16) % 2 == odd and -4.4 < tx.z < 2.2:
                return P.IRON[0]                                        # a hole
            return under(4)(Tx(tx.face, 1, 1, 4, 4, tx.x, tx.y, tx.z))
        return paint
    tube(b, 'z', (8, AXIS), 1.1, 0.45, -5, 2.8, pierced(0), rim=under(4), between=pierced(1), part=part)
    for z in (-5.4, -0.9):
        tube(b, 'z', (8, AXIS), 1.3, 0.5, z, z + 0.8, under(4), rim=under(4), part=part)
    b.box((7.7, AXIS + 1.7, -5.2), (8.3, AXIS + 3.2, -4.7), under(4), part=part)
    for z in (-3, 0.6):
        b.box((9.4, AXIS - 0.3, z), (10.6, AXIS + 0.3, z + 0.6), under(4), part=part)
    b.box((10.2, AXIS - 0.6, -3.4), (11.2, AXIS + 0.5, 1.6), wood, part=part)


def barrel(b: Block, part: str, under=gunmetal) -> None:
    b.box((7.4, AXIS - 0.6, MUZZLE + 2.4), (8.6, AXIS + 0.6, -5), under(3), part=part)
    b.box((7.4, AXIS - 0.6, MUZZLE + 2.4), (8.6, AXIS + 0.6, -5), under(3), part=part, turn=('z', 45, (8, AXIS, 8)), skip=('north', 'south'))
    tube(b, 'z', (8, AXIS), 0.7, 0.4, MUZZLE, MUZZLE + 2.6, under(3), inside=flat(P.IRON[0]), rim=under(4), part=part)


def box_of_rounds(b: Block, part: str, under: Painter | None = None) -> None:
    """The ammunition box on the gun's left (a gunner looks north, so to the west), its belt running into the gun."""
    can = under or olive(3, 'box')

    def side(tx: Tx) -> Colour:
        if tx.j == 2:
            return P.OLIVE[1]
        return (BRASS[4] if tx.i % 2 else can(tx)) if tx.j == tx.h - 2 and 1 < tx.i < tx.w - 2 else can(tx)
    b.box((1, 14.8, 6.6), (5.2, 20, 13.4), {'side': side, 'all': can}, part=part)
    b.box((0.8, 19.6, 6.4), (4, 20.6, 13.6), olive(4, 'boxlid'), part=part)
    b.box((1.9, 20.6, 9), (2.9, 21.1, 11), gunmetal(4), part=part, skip=('down',))
    b.box((5.2, 16.6, 9.6), (6.4, 17.6, 12.4), gunmetal(3), part=part, skip=('west', 'east'))
    b.box((4, 20, 8.6), (6.6, 21, 11.4), brass_rounds, part=part)


def gun(b: Block) -> None:
    receiver(b, '')
    lid(b, '')
    sleeve(b, '')
    barrel(b, '')
    box_of_rounds(b, '')


def wreck(b: Block) -> None:
    """The gun broken: slumped on its pin with its muzzle down, blackened, its lid sprung open, its barrel bent, its box
    on the ground with the rounds spilt."""
    under = lambda base: burnt(gunmetal(base + 1))
    slump = (('x', -15, (8, 15.6, 8)), ('z', 9, (8, 15.6, 8)), ('y', 14, (8, 15.6, 8)))
    body = b.part('body', *slump)
    receiver(b, body, under)
    sleeve(b, body, under)
    lid(b, b.part('lid', ('x', -62, (8, 22, 5)), *slump), under)
    barrel(b, b.part('barrel', ('y', -16, (8, AXIS, -5)), ('x', -12, (8, AXIS, -5)), *slump), under)
    for x, z in ((2.6, 4.4), (3.6, 6.2), (4.6, 4.8), (1.6, 6.6), (3, 8)):   # the rounds
        b.box((x, 0, z), (x + 1.4, 0.5, z + 0.5), flat(BRASS[4]), skip=('down',))
    can = b.part('can', ('z', -14, (3, 0, 9)), ('y', 18, (3, 0, 11)))
    b.box((0.6, 0.6, 8.4), (5, 4.8, 13.6), {'up': flat(P.IRON[0]), 'all': burnt(olive(3, 'box'))}, part=can)


def heavy_machine_gun(which: str) -> Block:
    b = Block('apoc_facility:block/heavy_machine_gun_' + which)
    {'mount': mount, 'gun': gun, 'gun_broken': wreck, 'whole': lambda m: (mount(m), gun(m))}[which](b)
    return b


# --- The mast lamp ----------------------------------------------------------------------------------------------------------

def zinc(tx: Tx) -> Colour:
    return steel(4)(Tx(tx.face, 1, 1, 4, 4, tx.x, tx.y, tx.z)) if h01('emp', 'run', int(tx.x * 2), int(tx.y), int(tx.z * 2)) > 0.12 else P.IRON[4]


def pole(b: Block, lo: float = 0, hi: float = 16) -> None:
    def skin(tx: Tx) -> Colour:
        if tx.y > 15 or tx.y < 1:
            return P.IRON[3 if tx.y < 1 else 6]                         # where one length meets the next
        return zinc(tx)
    tube(b, 'y', (8, 8), 2.6, 0.6, lo, hi, skin)


def mast_pole(base: bool = False) -> Block:
    """One length of the mast: an eight-sided steel tube with rungs up its back. The lowest stands on a footing."""
    b = Block('apoc_facility:block/mast_pole' + ('_base' if base else ''))
    pole(b)
    for y in (2.5, 7.8, 13.2):
        if base and y < 5:
            continue
        b.box((5.6, y, 12.4), (10.4, y + 0.8, 13.2), steel(3))
        for x in (5.6, 9.6):
            b.box((x, y, 10.6), (x + 0.8, y + 0.8, 12.4), steel(3), skip=('south',))
    b.box((7.4, 0, 4), (8.6, 16, 4.9), flat(P.CHARCOAL[2]), skip=('south', 'up', 'down'))   # the cable
    if base:
        from .facility import CONCRETE

        def concrete(tx: Tx) -> Colour:
            return CONCRETE[(5 if tx.face == 'up' else 4) - (h01('emp', 'con', tx.face, tx.i // 2, tx.j // 2) < 0.25) - (tx.j == tx.h - 1)]
        b.box((1.5, 0, 1.5), (14.5, 3, 14.5), concrete)
        b.box((3, 3, 3), (13, 4, 13), steel(3), skip=('down',))
        for x, z in ((3.6, 3.6), (11.4, 3.6), (3.6, 11.4), (11.4, 11.4)):
            b.box((x, 4, z), (x + 1, 4.8, z + 1), steel(5), skip=('down',))
        b.box((4.4, 4, 0.8), (11.6, 12.5, 4), {'north': lambda tx: hazard(tx) if tx.j >= tx.h - 2 else olive(3, 'cab')(tx), 'all': olive(3, 'cab')})
        b.box((10, 8, 0.5), (10.6, 9.6, 0.8), steel(5), skip=('south',))
    return b


def lamp(b: Block, name: str, st: str, way: float, tip: float = 44) -> None:
    """One of the ring's lamps, hung from its rim and looking out and down; {@code way}: round the mast."""
    part = b.part(name, ('x', tip, (8, 10.6, -6.6)), ('y', way, (8, 8, 8)))
    put = lambda *a, **k: b.box(*a, part=part, **k)
    shell = burnt(steel(3)) if st == 'broken' else steel(3)
    put((3.4, 8, -13.6), (12.6, 11, -7.4), shell)
    for x in (4.4, 6.4, 8.8, 10.8):
        put((x, 11, -13), (x + 0.8, 12, -8), steel(2), skip=('down',))  # fins
    put((2.8, 7, -14.2), (13.2, 8, -6.8), steel(5) if st != 'broken' else burnt(steel(4)))
    put((7, 9.6, -7.4), (9, 11.4, -5.6), steel(3))

    def glass(tx: Tx) -> Colour:
        if tx.edge == 0:
            return P.IRON[2]
        if st == 'on':
            return HOT if tx.edge > 1 else WARM
        if st == 'off':
            return P.CALCITE[3 if tx.i - tx.j in (0, 1) else 2]
        return P.CHARCOAL[0] if h01('emp', 'crack', name, tx.i, tx.j) < 0.55 else P.CALCITE[1]
    b.plane((3.2, 6.9, -13.8), (12.8, 7, -7.2), 'down', glass, part=part, lit=st == 'on')


def mast_head(st: str) -> Block:
    b = Block('apoc_facility:block/mast_head_' + st)
    pole(b, 0, 9)
    b.box((4, 9, 4), (12, 13, 12), steel(3))
    b.box((5, 13, 5), (11, 14, 11), steel(4), skip=('down',))
    for k in range(8):
        ring = b.part(f'ring{k}', ('y', 45 * k, (8, 8, 8)))
        b.box((1.9, 10 + k % 2 * 0.06, -7), (14.1, 11.2 - k % 2 * 0.06, -5.8), steel(4), part=ring)   # the rim
        b.box((7.3, 10.2, -5.8), (8.7, 11, 4 if k % 2 == 0 else 2.4), steel(3), part=ring, skip=('north', 'south'))
        if k % 2 == 0:                                                                       # stays, up to the hub
            stay = b.part(f'stay{k}', ('x', -19, (8, 11, -6)), ('y', 45 * k, (8, 8, 8)))
            b.box((7.7, 10.8, -6), (8.3, 11.4, 4.6), steel(2), part=stay)
        if st == 'broken' and k == 5:
            continue                                                                         # one has fallen off
        lamp(b, f'lamp{k}', st, 45 * k, -72 if st == 'broken' and k == 2 else 44)
    # A warning light on top.
    b.box((7.4, 14, 7.4), (8.6, 17, 8.6), steel(3), skip=('down',))
    red = (255, 92, 78, 255) if st == 'on' else (92, 24, 24, 255)
    b.box((6.9, 17, 6.9), (9.1, 19, 9.1), flat(red), lit=st == 'on')
    return b


# --- The searchlight --------------------------------------------------------------------------------------------------------

RISE = 6
"""How far the searchlight stands up on its post: it looks out over two courses of sandbags, as the gun does."""


def searchlight_base() -> Block:
    b = Block('apoc_facility:block/searchlight_base')
    b.box((2.5, 0, 2.5), (13.5, 1.6, 13.5), gunmetal(3))
    b.box((4.5, 1.6, 4.5), (11.5, 3.2, 11.5), olive(2, 'turn'), skip=('down',))
    tube(b, 'y', (8, 8), 1.8, 0.6, 3.2, RISE + 3.2, lambda tx: P.IRON[4 if tx.j == tx.h - 1 else 3])
    b.box((5, RISE + 1.6, 5), (11, RISE + 3.2, 11), gunmetal(3))
    return b


def searchlight_head(st: str) -> Block:
    b = Block('apoc_facility:block/searchlight_head_' + st)
    broken = st == 'broken'
    coat = burnt(olive(3, 'drum')) if broken else olive(3, 'drum')
    # The yoke.
    b.box((1, RISE + 3.2, 6.6), (15, RISE + 4.8, 9.4), gunmetal(3))
    for x in (1, 13.4):
        b.box((x, RISE + 4.8, 6.8), (x + 1.6, RISE + 12, 9.2), gunmetal(3), skip=('down',))
    middle = (8, RISE + 10.6)
    part = b.part('drum', ('x', -24, (8, RISE + 10.6, 8)), ('z', 7, (8, RISE + 10.6, 8))) if broken else ''
    put = lambda *a, **k: b.box(*a, part=part, **k)
    for x in (2.2, 12.4):
        put((x, RISE + 9.8, 7.2), (x + 1.4, RISE + 11.4, 8.8), gunmetal(4))     # the pins it tips on

    def drum(tx: Tx) -> Colour:
        return coat(Tx(tx.face, 1, 1, 4, 4, tx.x, tx.y, tx.z)) if int(tx.z) not in (5, 10) else P.OLIVE[1]
    tube(b, 'z', middle, 4.6, 0.6, 3, 12, drum, inside=flat(P.IRON[0]), part=part)
    tube(b, 'z', middle, 5, 0.7, 0.6, 3, lambda tx: P.IRON[4 if tx.z < 1.6 else 3], inside=flat(P.IRON[1]), rim=gunmetal(4), part=part)  # the hood
    tube(b, 'z', middle, 3.2, 0.6, 12, 13.6, gunmetal(3), part=part)

    def disc(r: float, face: Painter) -> Painter:
        def paint(tx: Tx) -> Colour | None:
            dx, dy = abs(tx.i - (tx.w - 1) / 2), abs(tx.j - (tx.h - 1) / 2)
            return face(tx) if max(dx, dy, (dx + dy) * 0.7071) <= r else None
        return paint

    def glass(tx: Tx) -> Colour:
        dx, dy = tx.i - (tx.w - 1) / 2, tx.j - (tx.h - 1) / 2
        r = math.hypot(dx, dy)
        if st == 'on':
            return HOT if r < 3 else WARM
        if st == 'off':
            return P.CALCITE[4] if tx.i - tx.j in (1, 2) else P.IRON[4] if r > 3.5 else P.IRON[5] if r < 1.5 else P.IRON[3]
        return P.CHARCOAL[0] if h01('emp', 'lens', tx.i, tx.j) < 0.5 or abs(dx - dy) < 0.8 else P.IRON[4]
    b.plane((3, RISE + 5.6, 2.8), (13, RISE + 15.6, 2.9), 'north', disc(5, glass), part=part, lit=st == 'on')
    b.plane((3, RISE + 5.6, 3), (13, RISE + 15.6, 3.1), 'south', disc(5, flat(P.IRON[0])), part=part)
    cx, cy = middle
    for k, (w, h) in enumerate(((5, 2.1), (2.1, 5), (3.6, 3.6))):       # its back, closed
        put((cx - w, cy - h, 11.4), (cx + w, cy + h, 12 + 0.1 * k), {'south': coat})
    for k in range(4):                                                  # fins on its back
        y = RISE + 8.2 + k * 1.4
        put((5.4, y, 12), (10.6, y + 0.6, 14.4), gunmetal(4))
    if not broken:
        for x in (3.6, 11.6):
            put((x, RISE + 8.4, 12.2), (x + 0.8, RISE + 12.8, 14.8), gunmetal(2))     # its handles
    return b


# --- Automatic grenade launcher, field mortar, recoilless rifle, and ordnance projectiles -----------------------

MORTAR_AXIS = 4.0


def gl_gun(b: Block, part: str = '', under=gunmetal) -> None:
    """Automatic 40mm grenade launcher: boxy olive receiver, stubby finned barrel, left 40mm drum, spade grips."""
    put = lambda *a, **k: b.box(*a, part=part, **k)
    body = (lambda base: burnt(olive(base, 'gl'))) if under is not gunmetal else (lambda base: olive(base, 'gl'))
    put((6.2, 15.6, 5.2), (9.8, 16.8, 11.8), under(3))                  # cradle
    put((5.8, 16.8, 3.0), (10.2, 22.8, 15.6), body(3))                  # boxy armored receiver
    put((6.2, 22.8, 4.2), (9.8, 23.8, 14.0), body(4))                  # hinged feed cover
    put((7.4, 23.8, 11.0), (8.6, 26.2, 11.8), flat(BRASS[4]))          # flip-up ladder quadrant sight
    # Stubby heavy 40mm barrel & cooling fins (muzzle at Z = -11 -> barrel = 19/16)
    tube(b, 'z', (8, AXIS), 1.35, 0.5, -4.5, 3.0, under(3), rim=under(4), part=part)
    tube(b, 'z', (8, AXIS), 0.95, 0.45, -11.0, -4.5, under(2), inside=flat(P.IRON[0]), rim=under(4), part=part)
    put((6.8, AXIS - 1.2, -10.8), (9.2, AXIS + 1.2, -9.2), under(4))   # muzzle collar
    # Rear twin spade grips
    put((5.0, 17.2, 15.6), (11.0, 18.0, 16.5), under(3))
    put((5.0, 21.0, 15.6), (11.0, 21.8, 16.5), under(3))
    for x in (4.8, 10.0):
        put((x, 16.8, 16.5), (x + 1.2, 22.0, 17.8), wood)
    put((7.2, 18.8, 15.6), (8.8, 20.2, 16.4), flat(BRASS[4]))
    # Left cylindrical 40mm grenade drum & brass feed belt chute
    tube(b, 'z', (3.0, 18.0), 2.1, 0.55, 5.2, 12.2, body(3), rim=under(4), part=part)
    put((1.2, 15.6, 5.4), (4.8, 20.4, 12.0), body(2))                  # drum core
    put((4.8, 19.2, 7.0), (5.8, 21.0, 10.6), brass_rounds)             # 40mm belted gold-nosed shells


def gl_wreck(b: Block) -> None:
    under = lambda base: burnt(gunmetal(base + 1))
    slump = (('x', -14, (8, 15.6, 8)), ('z', 8, (8, 15.6, 8)))
    gl_gun(b, b.part('body', *slump), under)
    b.box((1.5, 0, 5.0), (5.5, 4.2, 10.5), burnt(olive(2, 'glcan')), turn=('y', 22.5, (3.5, 0, 7.8)))
    for x, z in ((6.0, 3.5), (4.5, 11.2), (6.8, 12.5)):
        b.box((x, 0, z), (x + 1.4, 0.8, z + 0.8), flat(BRASS[5]), skip=('down',))


def grenade_launcher(which: str) -> Block:
    b = Block('apoc_facility:block/grenade_launcher_' + which)
    {'mount': mount, 'gun': gl_gun, 'gun_broken': gl_wreck, 'whole': lambda m: (mount(m), gl_gun(m))}[which](b)
    return b


def mortar_base(b: Block) -> None:
    """Heavy baseplate around ball socket (8, 4, 8), split forward A-frame bipod legs clear of tube elevation, sight."""
    b.box((2.5, 0, 3.0), (13.5, 1.8, 13.0), {'up': olive(3, 'mplate'), 'all': gunmetal(2)}, skip=('down',))
    b.box((4.5, 1.8, 5.0), (11.5, 2.8, 11.0), gunmetal(3), skip=('down',))
    b.box((6.2, 2.8, 6.2), (9.8, 4.2, 9.8), gunmetal(4), skip=('down',))   # ball socket cup
    # Split A-frame bipod legs straddling center X = 6.0..10.0 so pitching tube never intersects them
    for side_x, angle in ((3.2, -10.0), (11.4, 10.0)):
        leg = b.part(f'leg_{side_x}', ('z', angle, (side_x + 0.7, 1.8, 3.5)), ('x', 18.0, (side_x + 0.7, 1.8, 3.5)))
        b.box((side_x, 1.8, 2.8), (side_x + 1.4, 11.5, 4.2), olive(3, 'mleg'), part=leg)
        b.box((side_x - 0.5, 0, 1.4), (side_x + 1.9, 1.0, 3.0), gunmetal(3), skip=('down',))
    # Lower horizontal shock cylinder & split collar below minimum 45-deg tube path (Y=5.2..6.6)
    b.box((4.2, 5.4, 3.8), (11.8, 6.8, 5.0), gunmetal(4))
    b.box((5.2, 6.8, 4.0), (6.4, 10.0, 5.2), olive(3, 'msight'))
    b.box((9.6, 6.8, 4.0), (10.8, 10.0, 5.2), olive(3, 'msight'))
    # Left brass elevation handwheel & collimator optical sight
    b.box((2.8, 9.2, 3.8), (5.2, 11.6, 5.8), gunmetal(3))
    b.box((2.0, 10.2, 4.2), (2.8, 12.6, 5.4), flat(BRASS[4]))
    b.box((3.2, 11.6, 3.2), (4.6, 13.0, 6.2), gunmetal(4))


def mortar_tube(b: Block, part: str = '', under=olive) -> None:
    """82mm mortar barrel authored flat along -Z through (8, 4, 8); tilted -45..-85 deg by EmplacementRenderer."""
    put = lambda *a, **k: b.box(*a, part=part, **k)
    coat = (lambda base: burnt(olive(base, 'mtube'))) if under is not olive else (lambda base: olive(base, 'mtube'))
    # Rear breech cup & ball trunnion around (8, MORTAR_AXIS, 8)
    put((6.5, MORTAR_AXIS - 1.5, 7.2), (9.5, MORTAR_AXIS + 1.5, 10.6), gunmetal(3))
    put((7.2, MORTAR_AXIS - 0.8, 10.6), (8.8, MORTAR_AXIS + 0.8, 11.8), flat(BRASS[4]))
    # Lower finned cooling rings (Z = 1..7)
    tube(b, 'z', (8, MORTAR_AXIS), 1.45, 0.55, -2.0, 7.2, coat(3), rim=gunmetal(3), part=part)
    for z in (1.0, 2.8, 4.6, 6.2):
        tube(b, 'z', (8, MORTAR_AXIS), 1.6, 0.6, z, z + 0.7, gunmetal(3), rim=gunmetal(3), part=part)
    # Upper tube & flared brass-banded muzzle (muzzle at Z = -10 -> barrel = 18/16)
    tube(b, 'z', (8, MORTAR_AXIS), 1.35, 0.5, -10.0, -2.0, coat(4), inside=flat(P.IRON[0]), rim=gunmetal(4), part=part)
    put((6.45, MORTAR_AXIS - 1.55, -9.8), (9.55, MORTAR_AXIS + 1.55, -8.6), flat(BRASS[4]))


def mortar_wreck(b: Block) -> None:
    slump = (('x', -24, (8, 4.0, 8)), ('z', 16, (8, 4.0, 8)), ('y', 20, (8, 4.0, 8)))
    mortar_tube(b, b.part('tube', *slump), burnt)
    b.box((10.5, 0, 7.5), (13.2, 2.2, 12.2), burnt(olive(2, 'mshell')), turn=('y', -22.5, (11.8, 0, 9.8)))


def mortar(which: str) -> Block:
    b = Block('apoc_facility:block/mortar_' + which)
    if which == 'whole':
        mortar_base(b)
        b.part('tilted', ('x', 62, (8, MORTAR_AXIS, 8)))
        mortar_tube(b, 'tilted')
    else:
        {'base': mortar_base, 'tube': mortar_tube, 'tube_broken': mortar_wreck}[which](b)
    return b


def rr_mount(b: Block) -> None:
    """Reinforced anti-armor tripod + strapped spare conical HEAT round at base."""
    mount(b)
    b.box((1.5, 0, 10.5), (7.5, 2.4, 13.0), olive(3, 'rr_spare'), turn=('y', 22.5, (4.5, 0, 11.8)), skip=('down',))
    b.box((0.2, 0.3, 11.0), (1.5, 2.1, 12.5), flat(BRASS[4]), turn=('y', 22.5, (4.5, 0, 11.8)))


def rr_gun(b: Block, part: str = '', under=gunmetal) -> None:
    """73mm/106mm recoilless rifle: long barrel (Z=-14), central cradle collar, flared Venturi breech (Z=+22)."""
    put = lambda *a, **k: b.box(*a, part=part, **k)
    coat = (lambda base: burnt(olive(base, 'rr'))) if under is not gunmetal else (lambda base: olive(base, 'rr'))
    put((6.0, 15.6, 4.8), (10.0, 16.9, 11.6), under(3))
    # Central tube collar (Z = 2..14)
    tube(b, 'z', (8, AXIS), 1.55, 0.55, 2.0, 14.2, coat(3), rim=under(4), part=part)
    # Long rifled barrel & muzzle flare (muzzle at Z = -14 -> barrel = 22/16)
    tube(b, 'z', (8, AXIS), 1.15, 0.5, -13.0, 2.0, under(3), inside=flat(P.IRON[0]), rim=under(4), part=part)
    tube(b, 'z', (8, AXIS), 1.45, 0.5, -14.0, -12.6, under(4), inside=flat(P.IRON[0]), rim=under(4), part=part)
    # Iconic flared conical Venturi rear blast nozzle (Z = 14.2..22.0 -> breechBack = 14/16)
    tube(b, 'z', (8, AXIS), 1.35, 0.5, 14.2, 18.5, coat(2), inside=flat(P.IRON[0]), rim=under(4), part=part)
    tube(b, 'z', (8, AXIS), 1.85, 0.55, 18.5, 22.0, under(3), inside=flat(P.IRON[0]), rim=under(4), part=part)
    put((9.8, AXIS - 0.6, 14.8), (11.6, AXIS + 0.6, 17.5), flat(BRASS[4]))   # breech locking handle
    # Left-side optical telescopic rangefinder sight & brass handwheels (for side-offset gunner)
    put((4.2, AXIS - 0.4, 7.0), (6.0, AXIS + 0.6, 10.2), under(4))
    put((3.8, AXIS + 0.6, 4.5), (5.8, AXIS + 2.4, 12.0), coat(3))
    put((4.1, AXIS + 0.9, 3.8), (5.5, AXIS + 2.1, 4.5), P.GLASS[0] if hasattr(P, 'GLASS') else flat((120, 210, 235, 255)))
    put((3.2, 17.0, 8.2), (4.2, 19.2, 10.4), flat(BRASS[4]))                # elevation handwheel


def rr_wreck(b: Block) -> None:
    under = lambda base: burnt(gunmetal(base + 1))
    slump = (('x', -12, (8, 15.6, 8)), ('z', -11, (8, 15.6, 8)), ('y', -16, (8, 15.6, 8)))
    rr_gun(b, b.part('body', *slump), under)


def recoilless_rifle(which: str) -> Block:
    b = Block('apoc_facility:block/recoilless_rifle_' + which)
    {'mount': rr_mount, 'gun': rr_gun, 'gun_broken': rr_wreck, 'whole': lambda m: (rr_mount(m), rr_gun(m))}[which](b)
    return b


def projectile_model(kind: str) -> Block:
    b = Block('apoc_facility:block/ordnance_' + kind)
    if kind == 'grenade':
        b.box((6.5, 6.5, 6.2), (9.5, 9.5, 10.2), flat(BRASS[4]))
        b.box((6.8, 6.8, 4.2), (9.2, 9.2, 6.2), olive(4, 'proj_gl'))
        b.box((7.3, 7.3, 3.6), (8.7, 8.7, 4.2), flat(BRASS[5]))
    elif kind == 'mortar_shell':
        b.box((6.2, 6.2, 5.2), (9.8, 9.8, 10.2), olive(3, 'proj_m'))
        b.box((6.8, 6.8, 3.2), (9.2, 9.2, 5.2), gunmetal(4))
        b.box((7.4, 7.4, 2.2), (8.6, 8.6, 3.2), flat(BRASS[5]))          # impact fuze nose
        b.box((7.2, 7.2, 10.2), (8.8, 8.8, 13.5), gunmetal(3))          # tail boom
        b.box((5.6, 7.6, 11.2), (10.4, 8.4, 13.2), gunmetal(4))         # horizontal tail fins
        b.box((7.6, 5.6, 11.4), (8.4, 10.4, 13.4), gunmetal(4))         # vertical tail fins
    else:  # recoilless_round
        b.box((6.6, 6.6, 4.5), (9.4, 9.4, 11.0), olive(3, 'proj_rr'))
        b.box((7.0, 7.0, 2.4), (9.0, 9.0, 4.5), flat(P.COPPER[4]))      # copper HEAT cone probe
        b.box((7.4, 7.4, 1.4), (8.6, 8.6, 2.4), flat(BRASS[5]))
        b.box((5.8, 7.6, 11.2), (10.2, 8.4, 13.0), gunmetal(4))
        b.box((7.6, 5.8, 11.4), (8.4, 10.2, 13.2), gunmetal(4))
    return b


# --- What apoc-facility ships -----------------------------------------------------------------------------------------------

BLK = 'apoc_facility:block/'
TURNS = {'north': 0, 'east': 90, 'south': 180, 'west': 270}


def _applied(model: str, facing: str) -> dict:
    return {'model': BLK + model, **({'y': TURNS[facing]} if TURNS[facing] else {})}


def export(root) -> list:
    import json

    from .export import assets, model_json
    a = assets(root, 'facility', 'apoc_facility')
    out = []

    def put(path: str, text: str) -> None:
        out.append(a / path)
        out[-1].write_text(text, encoding='utf-8')

    def state(name: str, obj: dict) -> None:
        put(f'blockstates/{name}.json', json.dumps(obj, indent=2) + '\n')

    def item(name: str, parts: list[str], view: dict, transforms: dict | None = None) -> None:
        """The item of a block that is drawn in several models."""
        children = {
            p: {'parent': BLK + p, **({'transform': transforms[p]} if transforms and p in transforms else {})}
            for p in parts
        }
        put(f'models/item/{name}.json', model_json({'parent': 'minecraft:block/block', 'loader': 'neoforge:composite',
                                                    'textures': {'particle': BLK + parts[0]},
                                                    'children': children, 'display': view}))

    for which in ('mount', 'gun', 'gun_broken'):
        out.extend(heavy_machine_gun(which).write(a, 'heavy_machine_gun_' + which))
    # The gun itself is not in the block state: the block entity draws it, and turns it.
    state('heavy_machine_gun', {'multipart': [part for f in TURNS for part in (
        {'when': {'facing': f}, 'apply': _applied('heavy_machine_gun_mount', f)},
        {'when': {'facing': f, 'broken': 'true'}, 'apply': _applied('heavy_machine_gun_gun_broken', f)})]})
    item('heavy_machine_gun', ['heavy_machine_gun_mount', 'heavy_machine_gun_gun'], heavy_machine_gun('whole').view())

    for which in ('mount', 'gun', 'gun_broken'):
        out.extend(grenade_launcher(which).write(a, 'grenade_launcher_' + which))
    state('grenade_launcher', {'multipart': [part for f in TURNS for part in (
        {'when': {'facing': f}, 'apply': _applied('grenade_launcher_mount', f)},
        {'when': {'facing': f, 'broken': 'true'}, 'apply': _applied('grenade_launcher_gun_broken', f)})]})
    item('grenade_launcher', ['grenade_launcher_mount', 'grenade_launcher_gun'], grenade_launcher('whole').view())

    for which in ('base', 'tube', 'tube_broken'):
        out.extend(mortar(which).write(a, 'mortar_' + which))
    state('mortar', {'multipart': [part for f in TURNS for part in (
        {'when': {'facing': f}, 'apply': _applied('mortar_base', f)},
        {'when': {'facing': f, 'broken': 'true'}, 'apply': _applied('mortar_tube_broken', f)})]})
    item('mortar', ['mortar_base', 'mortar_tube'], mortar('whole').view(),
         transforms={'mortar_tube': {'matrix': turned(('x', 62, (8, MORTAR_AXIS, 8)))}})

    for which in ('mount', 'gun', 'gun_broken'):
        out.extend(recoilless_rifle(which).write(a, 'recoilless_rifle_' + which))
    state('recoilless_rifle', {'multipart': [part for f in TURNS for part in (
        {'when': {'facing': f}, 'apply': _applied('recoilless_rifle_mount', f)},
        {'when': {'facing': f, 'broken': 'true'}, 'apply': _applied('recoilless_rifle_gun_broken', f)})]})
    item('recoilless_rifle', ['recoilless_rifle_mount', 'recoilless_rifle_gun'], recoilless_rifle('whole').view())

    for proj in ('grenade', 'mortar_shell', 'recoilless_round'):
        out.extend(projectile_model(proj).write(a, 'ordnance_' + proj))

    out.extend(searchlight_base().write(a, 'searchlight_base'))
    for st in STATES:
        out.extend(searchlight_head(st).write(a, 'searchlight_head_' + st))
    state('searchlight', {'multipart': [{'when': {'facing': f}, 'apply': _applied('searchlight_base', f)} for f in TURNS]
                          + [{'when': {'facing': f, 'state': st}, 'apply': _applied('searchlight_head_' + st, f)} for st in STATES for f in TURNS]})
    whole = searchlight_head('on')
    whole.elements += searchlight_base().elements
    item('searchlight', ['searchlight_base', 'searchlight_head_on'], whole.view())

    for st in STATES:
        out.extend(mast_head(st).write(a, 'mast_head_' + st, item='mast_head' if st == 'on' else ''))
    state('mast_head', {'variants': {f'state={st}': {'model': f'{BLK}mast_head_{st}'} for st in STATES}})
    out.extend(mast_pole().write(a, 'mast_pole', item='mast_pole'))
    out.extend(mast_pole(True).write(a, 'mast_pole_base'))
    state('mast_pole', {'variants': {f'facing={f},foot={foot}': _applied('mast_pole' + ('_base' if foot == 'true' else ''), f)
                                     for f in TURNS for foot in ('false', 'true')}})
    return out
