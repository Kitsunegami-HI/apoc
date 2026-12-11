"""apoc-facility's heavy machine gun (重机枪): the classic heavy gun on its tripod, a long barrel in a pierced sleeve, a
square receiver, two spade grips, an ammunition box on its left. The barrel lies at y 19.6, over the two courses of
sandbags in the block before it. Mount and gun are two models, for the gun turns (AXIS).
"""
from __future__ import annotations

import math

from . import palette as P
from .arkkit import bevelled, flat
from .blockmodel import Block, Painter, Tx
from .generator import olive
from .merchants import BRASS
from .px import Colour, h01, mix


# --- Surfaces ------------------------------------------------------------------------------------------------------------

def gunmetal(base: int = 2) -> Painter:
    """Blued steel, worn bright along its edges."""
    def paint(tx: Tx) -> Colour:
        r = h01('emp', 'gun', tx.face, tx.i, tx.j, tx.w, tx.h)
        i = base + bevelled(tx) - (r < 0.1)
        return P.IRON[5] if tx.edge == 0 and r > 0.92 else P.IRON[max(0, i)]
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

    def item(name: str, parts: list[str], view: dict) -> None:
        """The item of a block that is drawn in several models."""
        put(f'models/item/{name}.json', model_json({'parent': 'minecraft:block/block', 'loader': 'neoforge:composite',
                                                    'textures': {'particle': BLK + parts[0]},
                                                    'children': {p: {'parent': BLK + p} for p in parts}, 'display': view}))

    for which in ('mount', 'gun', 'gun_broken'):
        out.extend(heavy_machine_gun(which).write(a, 'heavy_machine_gun_' + which))
    # The gun itself is not in the block state: the block entity draws it, and turns it.
    state('heavy_machine_gun', {'multipart': [part for f in TURNS for part in (
        {'when': {'facing': f}, 'apply': _applied('heavy_machine_gun_mount', f)},
        {'when': {'facing': f, 'broken': 'true'}, 'apply': _applied('heavy_machine_gun_gun_broken', f)})]})
    item('heavy_machine_gun', ['heavy_machine_gun_mount', 'heavy_machine_gun_gun'], heavy_machine_gun('whole').view())
    return out
