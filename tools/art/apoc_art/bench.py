"""apoc-guns' reloading benches (复装台): one to stand at, its front north, a press with a long lever on it, spent cases, a tin
of powder. Three, each better than the one before:

  wooden   a soldier's bench of planks: a cast press bolted to it, everything within reach
  steel    the arsenal's: an olive cabinet, a turret press with a powder hopper, a belt of rounds over the edge
  arcane   a magitech one: riveted copper and navy, the die a crystal, the powder in glass

The lever is a model of its own, on the right hand of whoever stands at it (the block's west), standing straight up: the game
turns it about PIVOT, along x. At rest it leans back by REST; drawn down, towards them, it has come round by PULL.
"""
from __future__ import annotations

from . import palette as P
from .arkkit import banded, bevelled, brass, copper, flat, iron, navy, white
from .blockmodel import Block, Painter, Tx, turned
from .emplacements import TURNS, gunmetal, steel, tube
from .generator import hazard, olive
from .icons import RED
from .merchants import BRASS
from .px import Colour, h01

LOOKS = ('wooden', 'steel', 'arcane')
PIVOT = (2.75, 15.25, 7.5)
"""What the lever turns about, the same on all three, in sixteenths."""
REST, PULL = 14, 95


# --- Surfaces ---------------------------------------------------------------------------------------------------------------

def plank(base: int = 4, wide: float = 4, along: str = 'z') -> Painter:
    """Boards side by side, the seams along {@code along}."""
    def paint(tx: Tx) -> Colour:
        if tx.face in ('up', 'down'):
            u, v = (tx.x, tx.z) if along == 'z' else (tx.z, tx.x)
        else:
            u, v = (tx.y, tx.x + tx.z)
        n = int(u // wide)
        if u - n * wide < 1 and tx.face in ('up', 'down'):
            return P.WOOD[base - 2]
        g = h01('bench', 'grain', n, int(v // 3), int(u))
        i = base + (n * 7 % 3 == 0) - (g < 0.22) + (g > 0.9)
        return P.WOOD[max(1, i - (tx.face not in ('up', 'down') and tx.j == tx.h - 1) + (tx.j == 0 and tx.face != 'up'))]
    return paint


def post(base: int = 3) -> Painter:
    return lambda tx: P.WOOD[base + (tx.i == 0) - (h01('bench', 'post', tx.face, tx.i, tx.j // 3) < 0.25)]


def cast(ramp, base: int = 2) -> Painter:
    """Painted cast iron, chipped along its edges."""
    def paint(tx: Tx) -> Colour:
        r = h01('bench', 'cast', tx.face, tx.i, tx.j, tx.w)
        if tx.edge == 0 and r > 0.95:
            return P.IRON[4]
        return ramp[max(0, base + (tx.i == 0 or tx.j == 0) - (r < 0.06))]
    return paint


def round_case(tx: Tx) -> Colour:
    return BRASS[6 if tx.face == 'up' else 5 if tx.i == 0 else 4]


def powder(tx: Tx) -> Colour:
    return P.CHARCOAL[3 if h01('bench', 'powder', tx.face, tx.i, tx.j) > 0.6 else 2]


def label(tx: Tx) -> Colour:
    """The powder tin's side: red, a flame on it, between two black hoops."""
    if tx.j in (0, tx.h - 1):
        return P.CHARCOAL[3]
    rows = ('rrrr', 'ryrr', 'rYyr', 'yYYy')
    ch = rows[min(3, tx.j - 1)][min(3, tx.i * 4 // tx.w)]
    return {'r': RED[3 if tx.i == 0 else 2], 'Y': BRASS[6], 'y': (232, 136, 44, 255)}[ch]


# --- What every bench has -----------------------------------------------------------------------------------------------------

def tin(b: Block, x: float, y: float, z: float, w: float = 3.6, h: float = 5.6) -> None:
    """A tin of powder."""
    b.box((x, y, z), (x + w, y + h, z + w), {'side': label, 'all': iron(3)}, skip=('down',))
    b.box((x + 0.3, y + h, z + 0.3), (x + w - 0.3, y + h + 0.7, z + w - 0.3), iron(4), skip=('down',))
    b.box((x + 1.2, y + h + 0.7, z + 1.2), (x + w - 1.2, y + h + 1.4, z + w - 1.2), iron(2), skip=('down',))


def cases(b: Block, x: float, y: float, z: float, nx: int, nz: int, tall: float = 2.2, loaded=()) -> None:
    """Empty cases standing in rows; {@code loaded}: those with a bullet in."""
    for i in range(nx):
        for k in range(nz):
            at = x + i * 1.5, z + k * 1.5
            b.box((at[0], y, at[1]), (at[0] + 1, y + tall, at[1] + 1), {'up': flat(BRASS[1]), 'all': round_case}, skip=('down',))
            if (i, k) in loaded:
                b.box((at[0] + 0.1, y + tall, at[1] + 0.1), (at[0] + 0.9, y + tall + 1, at[1] + 0.9), flat(P.COPPER[5]), skip=('down',))


def lever(look: str) -> Block:
    """The lever, standing up."""
    b = Block(f'apoc_guns:block/{look}_reloading_bench_lever')
    rod, ball, thick, r = {'wooden': (bright, knob, 1.2, 1.4), 'steel': (bright, knob, 1.4, 1.6), 'arcane': (brass(5), crystal, 1.2, 1.5)}[look]
    x, y, z = PIVOT
    h, top = thick / 2, y + 16.2
    low = top - 2 * r
    b.box((x - h - 0.4, y - 1.4, z - h - 0.4), (x + h + 0.4, y + 2.4, z + h + 0.4), rod)
    b.box((x - h, y + 2.4, z - h), (x + h, low, z + h), rod, skip=('up', 'down'))
    b.box((x - r, low, z - r), (x + r, top, z + r), ball)
    b.box((x - r - 0.4, low + 0.5, z - r + 0.5), (x + r + 0.4, top - 0.5, z + r - 0.5), ball, skip=('up', 'down', 'north', 'south'))
    b.box((x - r + 0.5, low + 0.5, z - r - 0.4), (x + r - 0.5, top - 0.5, z + r + 0.4), ball, skip=('up', 'down', 'west', 'east'))
    b.box((x - r + 0.5, top, z - r + 0.5), (x + r - 0.5, top + 0.4, z + r - 0.5), ball, skip=('down',))
    b.box((x - r + 0.5, low - 0.4, z - r + 0.5), (x + r - 0.5, low, z + r - 0.5), ball, skip=('up',))
    return b


def bright(tx: Tx) -> Colour:
    """Steel polished by hands."""
    return P.IRON[6 if tx.i == 0 else 5]


def crystal(tx: Tx) -> Colour:
    return P.AMETHYST[6 if tx.face in ('up', 'north', 'west') else 4]


def knob(tx: Tx) -> Colour:
    """A red ball, a light on it."""
    if tx.face != 'down' and (tx.i, tx.j) == (1, 0 if tx.face != 'up' else 1):
        return RED[4]
    return RED[3 if tx.face in ('up', 'north', 'west') else 2]


def axle(b: Block, x: float, skin: Painter = iron(3)) -> None:
    """What the lever turns on, out from the press's side at {@code x}."""
    b.box((PIVOT[0] - 0.3, PIVOT[1] - 0.7, PIVOT[2] - 0.7), (x, PIVOT[1] + 0.7, PIVOT[2] + 0.7), skin, skip=('east',))


def press(b: Block, y: float, frame: Painter, die: Painter, x: float = 8, z: float = 7.5) -> None:
    """The press: two pillars, a head with the die in it, a ram with a case on it coming up from below."""
    b.box((x - 3.6, y, z - 3), (x + 3.6, y + 1.2, z + 3), frame)
    for s in (-1, 1):
        a, c = sorted((x + s * 3.2, x + s * 1.8))
        b.box((a, y + 1.2, z - 1.1), (c, y + 8.6, z + 1.1), frame, skip=('down',))
    b.box((x - 3.6, y + 8.6, z - 1.7), (x + 3.6, y + 10.8, z + 1.7), frame)
    tube(b, 'y', (x, z), 0.8, 0.4, y + 6.4, y + 12.4, die, rim=lambda tx: P.IRON[1])
    b.box((x - 0.9, y + 1.2, z - 0.9), (x + 0.9, y + 3.2, z + 0.9), iron(5), skip=('down',))
    b.box((x - 1.3, y + 3.2, z - 1.3), (x + 1.3, y + 3.8, z + 1.3), iron(4))
    b.box((x - 0.6, y + 3.8, z - 0.6), (x + 0.6, y + 6.6, z + 0.6), round_case, skip=('down',))
    axle(b, x - 3.6)


# --- The benches ----------------------------------------------------------------------------------------------------------------

def wood_bench() -> Block:
    b = Block('apoc_guns:block/wooden_reloading_bench')
    for px in (0.6, 13):
        for pz in (0.6, 13):
            b.box((px, 0, pz), (px + 2.4, 12, pz + 2.4), post(), skip=('up',))
    b.box((1.2, 2.6, 1.2), (14.8, 3.8, 14.8), plank(3, 4.5, 'x'))
    for pz in (1, 14.2):
        b.box((3, 9.6, pz), (13, 12, pz + 0.8), plank(3), skip=('west', 'east'))
    b.box((0, 12, 0), (16, 14.2, 16), plank(4, 4, 'z'))
    # The drawer under the top, its brass pull.
    b.box((4.6, 9.8, 0.6), (11.4, 11.8, 1), lambda tx: P.WOOD[5 + bevelled(tx)], skip=('south',))
    b.box((7.2, 10.4, 0.1), (8.8, 11, 0.6), brass(4), skip=('south',))
    # On the shelf: an ammunition box, a crate of cases.
    b.box((2.2, 3.8, 4), (6.2, 8.4, 12), {'side': lambda tx: BRASS[4] if tx.j == 2 and 1 < tx.i < tx.w - 2 else olive(3, 'can')(tx), 'all': olive(3, 'can')}, skip=('down',))
    b.box((2, 8.4, 3.8), (6.4, 9.2, 12.2), olive(4, 'lid'))
    b.box((8.2, 3.8, 5), (13.4, 7, 11), {'up': lambda tx: BRASS[3 + int(h01('bench', 'heap', tx.i, tx.j) * 4)], 'all': plank(4, 1.6)}, skip=('down',))
    press(b, 14.2, cast(P.VERDIGRIS, 2), lambda tx: P.IRON[6 if tx.i == 0 else 5])
    tin(b, 11.8, 14.2, 11, 3.6, 5.2)
    b.box((10.6, 14.2, 1.4), (15.4, 15, 6.2), lambda tx: P.WOOD[6 + bevelled(tx)], skip=('down',))     # a block drilled for cases
    cases(b, 11, 15, 1.8, 3, 3, 2, loaded=((0, 0), (0, 1), (1, 0)))
    for x, z, w, d in ((2.2, 1.4, 1, 2.4), (4.4, 2, 2.4, 1), (3, 12.2, 2.4, 1)):                          # some lying about
        b.box((x, 14.2, z), (x + w, 15.2, z + d), round_case, skip=('down',))
    b.box((6, 14.2, 12.4), (9.6, 15.2, 15), lambda tx: P.WOOD[2], skip=('down',))                        # a tray of bullets
    for k in range(3):
        b.box((6.4 + 1.1 * k, 15.2, 12.9), (7.2 + 1.1 * k, 16.2, 13.7), flat(P.COPPER[5]), skip=('down',))
    return b


def belt(b: Block, x0: float, n: int) -> None:
    """A belt of rounds over the front edge of the bench."""
    for k in range(n):
        y = 12.6 - 1.5 * k
        b.box((x0, y, -0.8), (x0 + 3, y + 1, 0.2), {'all': round_case, 'up': flat(BRASS[6])}, skip=('south',))
        b.box((x0 - 1.4, y + 0.1, -0.7), (x0, y + 0.9, 0.1), flat(P.COPPER[5]), skip=('south', 'east'))
        b.box((x0 + 1, y + 1, -0.6), (x0 + 2, y + 1.5, 0.1), flat(P.CHARCOAL[3]), skip=('south', 'up', 'down'))


def steel_bench() -> Block:
    b = Block('apoc_guns:block/steel_reloading_bench')

    def front(tx: Tx) -> Colour:
        c = olive(3, 'cab')(tx)
        if tx.i == tx.w // 2 and tx.j > 4 or tx.j == 4:
            return P.OLIVE[1]
        if tx.j == 2 and 5 <= tx.i <= tx.w - 6:
            return P.IRON[5]                                        # the drawer's handle
        if tx.j in (7, 8) and tx.i in (tx.w // 2 - 2, tx.w // 2 + 2):
            return P.IRON[5]
        return c
    b.box((0.8, 1, 1), (15.2, 12.2, 15.2), {'north': front, 'all': olive(3, 'cab')}, skip=('up',))
    b.box((1.6, 0, 1.8), (14.4, 1, 14.4), gunmetal(2), skip=('up',))
    b.box((0, 12.2, 0), (16, 13.8, 16), {'north': hazard, 'up': lambda tx: P.IRON[4 if (tx.i + tx.j * 2) % 6 else 5] if tx.edge else P.IRON[5], 'all': steel(3)})
    # The turret press: a column, a turret of four dies over it, a hopper of powder over that.
    y = 13.8
    b.box((4.4, y, 4.6), (11.6, y + 1.4, 11), gunmetal(3))
    b.box((6.4, y + 1.4, 9.3), (9.6, y + 10.6, 11), gunmetal(3), skip=('down',))
    b.box((3.6, y + 8, 4), (12.4, y + 9.6, 11.4), lambda tx: P.IRON[5 + bevelled(tx)])
    b.box((4, y + 7.9, 3.4), (12, y + 9.7, 12), lambda tx: P.IRON[4 + bevelled(tx)], skip=('up', 'down'))
    for dx, dz in ((5, 5), (9.4, 5), (4.8, 9.2), (9.6, 9.2)):
        b.box((dx, y + 6.6, dz), (dx + 1.6, y + 11, dz + 1.6), brass(4))
    b.box((7.1, y + 1.4, 5), (8.9, y + 3.4, 6.8), iron(5), skip=('down',))
    b.box((6.7, y + 3.4, 4.6), (9.3, y + 4, 7.2), iron(4))
    b.box((7.4, y + 4, 5.3), (8.6, y + 6.4, 6.5), round_case, skip=('down',))
    b.box((6.6, y + 9.6, 6.4), (9.4, y + 11, 9.2), gunmetal(3), skip=('down',))
    tube(b, 'y', (8, 7.8), 1.6, 0.4, y + 11, y + 16, lambda tx: (120, 140, 140, 255) if tx.j < 2 else powder(tx), rim=iron(4))
    b.box((6, y + 16, 5.8), (10, y + 16.8, 9.8), RED_CAP)
    axle(b, 4.4)
    # An open ammunition box of cases, a tin of powder, the belt.
    b.box((11.6, y, 1), (15.4, y + 3.6, 6.6), {'up': lambda tx: BRASS[3 + int(h01('bench', 'heap2', tx.i, tx.j) * 4)] if tx.edge else P.OLIVE[2], 'all': olive(3, 'box')}, skip=('down',))
    b.box((15.4, y + 0.4, 1), (15.9, y + 5, 6.6), olive(4, 'lid'))
    tin(b, 12, y, 11.2, 3.2, 5)
    belt(b, 4.2, 5)
    for k in range(3):
        b.box((4.2 + 1.5 * k, y, 1.2), (5.2 + 1.5 * k, y + 2.2, 2.2), round_case, skip=('down',))
    return b


RED_CAP = cast(RED, 2)


def copper_bench() -> Block:
    b = Block('apoc_guns:block/arcane_reloading_bench')
    for px in (0.8, 13):
        for pz in (0.8, 13):
            b.box((px, 0, pz), (px + 2.2, 11.6, pz + 2.2), white(4))
    b.box((1.6, 2, 1.6), (14.4, 11.6, 14.4), copper(4, 0.3), skip=('up',))
    b.box((1.5, 4, 1.4), (14.5, 10, 1.6), {'north': drawers, 'all': navy()}, only=('north',))
    b.box((0, 11.6, 0), (16, 13.8, 16), {'side': banded(white(4), 12.2, 13.2), 'up': navy_top, 'all': white(3)})
    y = 13.8
    # The press: a brass arch, a crystal for its die, hanging over the case.
    b.box((4, y, 5), (12, y + 1.2, 10.4), copper(4, 0.15))
    for x in (4.2, 10.2):
        b.box((x, y + 1.2, 6.4), (x + 1.6, y + 9, 9), brass(4), skip=('down',))
    b.box((3.8, y + 9, 5.8), (12.2, y + 11, 9.6), brass(4))
    b.box((6.4, y + 11, 6.2), (9.6, y + 11.8, 9.2), white(4), skip=('down',))
    b.box((7, y + 5.6, 6.7), (9, y + 9, 8.7), lambda tx: P.AMETHYST[(6 if tx.face in ('north', 'up') else 5) - (tx.j > 1) + (tx.i == 1)], lit=True,
          turn=('y', 45, (8, y, 7.7)), skip=('up',))
    b.box((7.5, y + 4.4, 7.2), (8.5, y + 5.6, 8.2), lambda tx: P.AMETHYST[7], lit=True, turn=('y', 45, (8, y, 7.7)), skip=('up',))
    b.box((7, y + 1.2, 6.7), (9, y + 1.8, 8.7), white(5), skip=('down',))
    b.box((7.4, y + 1.8, 7.1), (8.6, y + 4.2, 8.3), round_case, skip=('down',))
    tube(b, 'y', (13, 11.6), 1.5, 0.4, y + 0.8, y + 6.6, lambda tx: (150, 178, 182, 255) if tx.j < 2 else powder(tx), rim=brass(4))
    b.box((10.8, y, 9.4), (15.2, y + 0.8, 13.8), brass(3), skip=('down',))
    b.box((11.2, y + 6.6, 9.8), (14.8, y + 7.6, 13.4), brass(5))
    axle(b, 4.2, brass(3))
    b.box((10.8, y, 1.2), (15.2, y + 0.8, 5.6), navy(), skip=('down',))
    cases(b, 11.1, y + 0.8, 1.6, 3, 3, 2, loaded=((0, 0), (1, 0)))
    for x, z, w, d in ((4.4, 1.8, 2.4, 1), (7.2, 2.6, 1, 2.2)):
        b.box((x, y, z), (x + w, y + 1, z + d), round_case, skip=('down',))
    return b


def drawers(tx: Tx) -> Colour:
    """Two navy drawers in a white-copper frame, a brass knob to each."""
    half = tx.h // 2
    j = tx.j % half
    if tx.i in (0, tx.w - 1) or j == 0 or tx.j == tx.h - 1:
        return white(4)(Tx(tx.face, 1, 1, 4, 4, tx.x, tx.y, tx.z))
    if j == half // 2 + (half > 2) - 1 and abs(tx.i - (tx.w - 1) / 2) < 1:
        return BRASS[6]
    return navy(4 if j == 1 else 3)(Tx(tx.face, 1, 1, 9, 9, tx.x, tx.y, tx.z))


def navy_top(tx: Tx) -> Colour:
    if tx.edge == 0:
        return BRASS[5]
    return navy(3)(Tx(tx.face, 1, 1, 9, 9, tx.x, tx.y, tx.z))


BENCHES = {'wooden': wood_bench, 'steel': steel_bench, 'arcane': copper_bench}


def export(root) -> list:
    """The models of the benches and their levers; block states, by facing (the way whoever stands at it looks back from it); the items, which have the
    lever on."""
    from .export import assets, model_json
    a = assets(root, 'guns', 'apoc_guns')
    out = []
    for look, draw in BENCHES.items():
        name = f'{look}_reloading_bench'
        body, arm = draw(), lever(look)
        out += body.write(a, name) + arm.write(a, name + '_lever')
        whole = draw()
        part = whole.part('lever', ('x', REST, PIVOT))
        whole.elements += [(sheet, el, part) for sheet, el, _ in arm.elements]
        for path, obj in ((f'models/item/{name}.json', {
                'parent': 'minecraft:block/block', 'loader': 'neoforge:composite', 'textures': {'particle': f'apoc_guns:block/{name}'},
                'children': {'bench': {'parent': f'apoc_guns:block/{name}'}, 'lever': {'parent': f'apoc_guns:block/{name}_lever', 'transform': {'matrix': turned(('x', REST, PIVOT))}}},
                'display': whole.view()}), (f'blockstates/{name}.json', {'variants': {f'facing={f}': {'model': f'apoc_guns:block/{name}', **({'y': TURNS[f]} if TURNS[f] else {})} for f in TURNS}})):
            out.append(a / path)
            out[-1].parent.mkdir(parents=True, exist_ok=True)
            out[-1].write_text(model_json(obj), encoding='utf-8')
    return out
