"""apoc-ark's fixtures: the berth desk (泊位台), the warehouse cabinet (仓库柜), the delivery machine (送货机), the chart
table (航图台), the cabin lift (舱室电梯) and the repair station (维修台); a cabin's walls (舱室墙板) and skylight
(舱室天窗); and the ark's fuel, the fuel canister (燃料罐). The cabinet, lift and repair station use the ark style
(decision 74). Other fixtures retain their original copper palette.

  berth desk         a slanted chart table with a lit pin for every place the ferry goes, a throttle, and a model of the
                     ferry flying over it
  warehouse cabinet  a wall of deposit boxes, one of them yours: ivory, with a lit jade lock
  delivery machine   an open chamber with a parcel hanging in mana light, a tray and a coin slot under it, a crystal on
                     top to send it up by
  chart table        a square table with the regions round the ark inked on its top, one of them marked, a model of the
                     ark hanging over it in mana light, and the fuel tank's inlet and gauge on its front
  cabin lift         a walk-in car with a gilded arch and a luminous house key
  cabin wall         plated shell, oak flooring and linen on the inside (cabin_wall.py)
  cabin skylight     a continuous glazed roof in an ivory reveal with four star lights (cabin_skylight.py)
  repair station     an ivory console on a stone plinth: a keyboard of lit keys on its gold-edged top, and a screen at
                     the back with the three modules' bars
  fuel canister      a white-copper can with the office's navy band, a window on the mana fuel inside, a brass cap
"""
from __future__ import annotations

from . import palette as P
from .ark_palette import CHAMPAGNE, GRAPHITE, IVORY, JADE, MILK, STONE
from .blockmodel import Block, Painter, Tx
from .ferry import AMBER, WHITE_COPPER
from .icons import art as icon, write_items
from .merchants import BRASS, MARINE
from .px import Canvas, Colour, h01, mix

NS = 'apoc_ark:block/'
GREEN = P.ramp('safe_green', '#0b2a18', '#12472a', '#1c7a41', '#2fb35f', '#5fe08b', '#b4ffd0')

# The ark style (design doc: art and atmosphere, the ark style; decision 74): ivory and light stone for the big faces,
# champagne gold only for thin trim, graphite for small working parts, cyan for what is lit and what is shown.
HOLO = P.ramp('ark_holo', '#06303a', '#0b5464', '#11819a', '#22b5cf', '#55dcef', '#9df1fb', '#e2fcff')
WARN = P.ramp('ark_warn', '#5a3a04', '#8f6208', '#c88c0b', '#f2b705', '#ffd34d', '#ffeaa0')
DANGER = P.ramp('ark_danger', '#4a0e0c', '#7c1814', '#b0241d', '#e53935', '#ff6f61', '#ffb4ab')


# --- Surfaces -----------------------------------------------------------------------------------------------------------

def spot(tx: Tx, seed: str, scale: float = 3.0) -> float:
    """Smooth noise over the block's surface, so a stain runs on round a corner."""
    u, v = (tx.x + tx.z, tx.y) if tx.face not in ('up', 'down') else (tx.x, tx.z)
    u, v = u / scale, v / scale
    x0, y0 = int(u // 1), int(v // 1)
    fx, fy = u - x0, v - y0
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    a, b, c, d = (h01('kit', seed, x0 + dx, y0 + dy) for dy in (0, 1) for dx in (0, 1))
    return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy


def bevelled(tx: Tx) -> int:
    """A plate's edges: +1 where the light catches (top, left), -1 in the shade (bottom, right)."""
    if tx.w < 3 or tx.h < 3:
        return 1 if tx.j == 0 and tx.h > 1 else 0
    if tx.j == 0 or tx.i == 0:
        return 1
    return -1 if tx.j == tx.h - 1 or tx.i == tx.w - 1 else 0


def copper(base: int = 4, green: float = 0.28, rivets: bool = True, seed: str = 'cu') -> Painter:
    """Riveted copper plate, going green in patches."""
    def paint(tx: Tx) -> Colour:
        i = base + bevelled(tx)
        if rivets and tx.w >= 6 and tx.h >= 5 and tx.i in (1, tx.w - 2) and tx.j in (1, tx.h - 2):
            return P.COPPER[6]
        if h01('kit', seed, tx.face, tx.i, tx.j) < 0.06:
            i -= 1
        s = spot(tx, seed, 3.2) * 0.65 + spot(tx, seed + '2', 1.6) * 0.35
        if s > 1.02 - green:
            return P.VERDIGRIS[min(5, i)]
        return mix(P.COPPER[i], P.VERDIGRIS[i], 0.45) if s > 0.95 - green else P.COPPER[i]
    return paint


def white(base: int = 4, notch: bool = True) -> Painter:
    """White copper: a frame's bar or plate, lit along its top and left, a joint now and then."""
    def paint(tx: Tx) -> Colour:
        i = base + bevelled(tx)
        if notch and max(tx.w, tx.h) >= 8 and min(tx.w, tx.h) <= 3:
            along = tx.i if tx.w > tx.h else tx.j
            if along in (3, max(tx.w, tx.h) - 4):
                return WHITE_COPPER[i - 2]
        return WHITE_COPPER[i - (h01('kit', 'wh', tx.face, tx.i, tx.j, tx.w) < 0.05)]
    return paint


def navy(base: int = 3) -> Painter:
    """The office's navy lacquer, chipped to copper here and there."""
    def paint(tx: Tx) -> Colour:
        if h01('kit', 'chip', tx.face, round(tx.x), round(tx.y), round(tx.z)) < 0.025:
            return P.COPPER[3]
        return MARINE[base + bevelled(tx)]
    return paint


def brass(base: int = 4) -> Painter:
    return lambda tx: BRASS[base + bevelled(tx)]


def iron(base: int = 3) -> Painter:
    def paint(tx: Tx) -> Colour:
        return P.IRON[base + bevelled(tx) - (h01('kit', 'fe', tx.face, tx.i, tx.j) < 0.1)]
    return paint


def flat(c: Colour) -> Painter:
    return lambda tx: c


def banded(under: Painter, y0: float, y1: float) -> Painter:
    """The old painted line round a block, over {@code under}: white, navy, white, its navy from y0 to y1."""
    blue = navy()

    def paint(tx: Tx) -> Colour:
        if tx.face in ('up', 'down') or not y0 - 1 <= tx.y < y1 + 1:
            return under(tx)
        return blue(Tx(tx.face, 1, 1, 9, 9, tx.x, tx.y, tx.z)) if y0 <= tx.y < y1 else WHITE_COPPER[4]
    return paint


def art(rows: list[str], legend: dict[str, Colour], under: Painter | None = None) -> Painter:
    """Pixel art, a row of text per row of texels: each letter's colour from {@code legend}, '.' what is under it."""
    def paint(tx: Tx) -> Colour | None:
        ch = rows[tx.j][tx.i] if tx.j < len(rows) and tx.i < len(rows[tx.j]) else '.'
        return legend[ch] if ch != '.' else under(tx) if under else None
    return paint


def mana(level: int = 4) -> Painter:
    """Blue-violet light, white-hot in the middle."""
    def paint(tx: Tx) -> Colour:
        return P.MANA[min(6, level + min(2, tx.edge))]
    return paint


# --- The berth desk ------------------------------------------------------------------------------------------------------

CHART = [                              # the desk's slanted top as one standing at it sees it: the far edge first
    'wwwwwwwwwwwwwwww',
    'wppppppppppppppw',
    'wpcppppppsspp.pw',
    'wpppppppsssrrppw',
    'wp.rppppssrppppw',
    'wpprrpppprppppsw',
    'wppppr..rpppppsw',
    'wpppppppprppppsw',
    'wppppppppprppppw',
    'wssppppppppr.ppw',
    'wsssppppppppppsw',
    'wssppppppppppssw',
    'wwwwwwwwwwwwwwww',
]


def ferry_desk() -> Block:
    b = Block(NS + 'ferry_desk')
    post, trim = white(), white(5)
    # Foot, pedestal, the four posts of its frame.
    b.box((1, 0, 3), (15, 2, 15), {'side': iron(3), 'up': iron(4), 'down': iron(2)})
    b.box((2, 2, 4.5), (14, 9, 14), banded(copper(), 4, 7), only=('north', 'south', 'west', 'east'))
    b.box((2, 9, 8), (14, 12, 14), copper(rivets=False), only=('south', 'west', 'east'))
    for x in (1, 13):
        b.box((x, 2, 4), (x + 2, 8.4, 6), post)
        b.box((x, 2, 13), (x + 2, 13, 15), post)
    # The gauge on its front.
    b.box((5, 3, 4), (11, 8, 4.5), {
        'north': art(['nbbbbn', 'bppprb', 'bpprpb', 'bprppb', 'nbbbbn'],
                     {'n': MARINE[2], 'b': BRASS[4], 'p': P.LINEN[5], 'r': P.RUST[3]}),
        'all': brass(3)}, skip=('south',))
    # The slanted top and what lies on it.
    lean = ('x', -22.5, (8, 11, 8.5))
    legend = {'w': WHITE_COPPER[5], 'p': P.LINEN[5], 's': P.LINEN[3], 'r': P.RUST[3], 'c': BRASS[2]}

    def chart(tx: Tx) -> Colour:
        ch = CHART[tx.h - 1 - tx.j][tx.w - 1 - tx.i]
        if ch == 'w':
            return trim(tx)
        c = legend.get(ch, P.LINEN[4])
        return mix(c, P.LINEN[4], 0.5) if ch == 'p' and (tx.i * 3 + tx.j * 5) % 11 == 0 else c
    b.box((0, 10, 2), (16, 12, 15), {'up': chart, 'down': iron(2), 'side': white()}, turn=lean)

    def pin(col, row, paint):
        x, z = 15 - col, 14 - row
        b.box((x, 12, z), (x + 1, 13, z + 1), paint, skip=('down',), lit=True, turn=lean)
    pin(12, 9, flat(P.MANA[5]))                       # the berth
    for col, row in ((2, 4), (13, 2)):                # the safehouses
        pin(col, row, flat(GREEN[4]))
    pin(6, 6, flat(AMBER[3]))                         # the camp
    pin(7, 6, flat(AMBER[3]))
    # The throttle.
    b.box((14, 12, 6), (15, 15, 7), iron(5), turn=lean, skip=('down',))
    b.box((13.5, 15, 5.5), (15.5, 17, 7.5), brass(4), turn=lean)
    # The ferry's model, on a rod from the back.
    b.box((7.5, 13, 13.5), (8.5, 18, 14.5), brass(3), skip=('down',))
    roof, belly = copper(5, 0.2, rivets=False), iron(3)

    def hull(tx: Tx) -> Colour:
        return MARINE[4] if tx.j == 1 else P.COPPER[4] if tx.j == 2 else WHITE_COPPER[5]
    b.box((6, 18, 8), (10, 21, 16), {'up': roof, 'down': belly, 'side': hull,
                                     'north': art(['wwww', 'wggw', 'cccc'],
                                                  {'w': WHITE_COPPER[5], 'g': P.MANA[4], 'c': P.COPPER[3]})})
    b.box((7, 21, 10), (9, 22, 15), copper(4, rivets=False), skip=('down',))
    b.box((6.5, 18, 7), (9.5, 20, 8), {'north': art(['ggg', 'www'], {'g': P.MANA[4], 'w': WHITE_COPPER[4]}),
                                       'all': white(4)}, skip=('south',))
    b.box((7.5, 17.5, 6.6), (8.5, 18.5, 7.6), flat(AMBER[4]), lit=True)
    for x in (3, 10):
        b.box((x, 20, 11), (x + 3, 20.8, 13), copper(5, 0.1, rivets=False), skip=('east', 'west'))
    for x in (0, 12):
        ring = white(4)
        b.box((x, 19.4, 10), (x + 4, 21, 11), ring)
        b.box((x, 19.4, 13), (x + 4, 21, 14), ring)
        b.box((x, 19.4, 11), (x + 1, 21, 13), ring, only=('west', 'east', 'up', 'down'))
        b.box((x + 3, 19.4, 11), (x + 4, 21, 13), ring, only=('west', 'east', 'up', 'down'))
        b.box((x + 1.25, 18.6, 11.25), (x + 2.75, 21.8, 12.75), mana(4), lit=True)
    return b


# --- The warehouse cabinet -----------------------------------------------------------------------------------------------

def rosette(tx: Tx) -> Colour:
    """A four-petalled inlay shared by the cabinet lid and lift floor."""
    x, z = abs(tx.i - 7.5), abs(tx.j - 7.5)
    if tx.edge == 1 and min(x, z) <= 5:
        return CHAMPAGNE[4 + (tx.i < tx.j)]
    if x + z == 4 or x == z == 2.5:
        return CHAMPAGNE[4]
    if x + z <= 2:
        return JADE[2 if x + z == 2 else 4]
    if min(x, z) < 1 and max(x, z) < 6:
        return CHAMPAGNE[5]
    return IVORY[5 if tx.edge else 4]


def warehouse_cabinet() -> Block:
    b = Block(NS + 'warehouse_cabinet')
    b.box((0, 0, 0), (16, 2, 16), {'side': trimmed(stone(3)), 'up': stone(), 'down': stone(3)})
    side = art(['..............', '......gg......', '.....g..g.....', '....g....g....',
                '...g..gg..g...', '..g..g..g..g..', '....g....g....', 'gggg......gggg'],
               {'g': CHAMPAGNE[4]}, ivory(5))
    b.box((0.5, 2, 1), (15.5, 13, 15.5), {'north': flat(STONE[1]), 'all': side},
          only=('north', 'south', 'west', 'east'))
    b.box((0, 13, 0), (16, 16, 16), {'side': art(['w' * 16, 'g' * 16, 's' * 16],
          {'w': IVORY[6], 'g': CHAMPAGNE[4], 's': IVORY[4]}), 'down': stone(3), 'up': rosette})
    for x in (0, 15):
        for z in (0, 14):
            b.box((x, 2, z), (x + 1, 13, z + 2), ivory(5), skip=('up', 'down'))
    plaque = art(['sggggs', 'gwwwwg', 'sggggs'], {'s': CHAMPAGNE[3], 'g': CHAMPAGNE[5], 'w': MILK[5]})
    b.box((5, 13, -0.5), (11, 16, 0), {'north': plaque, 'all': stone()}, skip=('south',))
    for row in range(3):
        for col in range(3):
            x, y = 1 + 5 * col, 2.5 + 3.5 * row
            mine = row == col == 1
            door = art(['gggg', 'jttj', 'dddd'] if mine else ['wwww', 'iggi', 'ssss'],
                       {'w': IVORY[6], 'i': IVORY[5], 's': STONE[4], 'g': CHAMPAGNE[4],
                        'j': JADE[1], 't': JADE[3], 'd': CHAMPAGNE[3]})
            b.box((x, y, 0.4), (x + 4, y + 3, 1), {'north': door, 'all': stone(4)}, skip=('south',))
    b.box((7, 6.9, -0.2), (9, 8.1, 0.4), flat(JADE[5]), lit=True, skip=('south',))
    return b


# --- The delivery machine -------------------------------------------------------------------------------------------------

def delivery_machine() -> Block:
    b = Block(NS + 'delivery_machine')
    post = white()
    # Plinth and the lower half: the tray's door, the coin slot.
    b.box((0, 0, 0), (16, 1, 16), {'side': iron(3), 'up': iron(3), 'down': iron(2)})
    b.box((0.5, 1, 0.5), (15.5, 7, 15.5), {'side': banded(copper(), 3, 5), 'up': iron(2)}, skip=('down',))
    b.box((2, 1.5, 0), (10, 6, 0.5), {'north': art([
        'wwwwwwww', 'wiiaaiiw', 'wiaiiaiw', 'waiiiiaw', 'wwwwwwww'],
        {'w': WHITE_COPPER[4], 'i': MARINE[2], 'a': BRASS[5]}), 'all': white(3)}, skip=('south',))
    b.box((11, 2, 0), (14, 6, 0.5), {'north': art(['bbb', 'bkb', 'bkb', 'bbb'], {'b': BRASS[4], 'k': BRASS[0]}), 'all': brass(3)},
          skip=('south',))
    # The sending chamber: open in front and at the sides, a wall behind.
    inside = P.IRON

    def wall(tx: Tx) -> Colour:
        if tx.face == 'south':
            return copper(4, 0.3)(tx)
        return mix(inside[2 if tx.i % 4 else 1], P.MANA[2], 0.35)
    b.box((2, 7, 14.5), (14, 13, 15), wall, only=('north', 'south'))
    for x in (0, 14):
        for z in (0, 14):
            b.box((x, 7, z), (x + 2, 13, z + 2), post, skip=('up', 'down'))
    for x in (0.4, 15.1):                                           # a rail across each side, so it reads as a cage
        b.box((x, 9.5, 2), (x + 0.5, 10.5, 14), brass(3), skip=('north', 'south'))
    # The rings of light above and below, the parcel hanging between them.
    def ring(tx: Tx) -> Colour | None:
        d = ((tx.i - (tx.w - 1) / 2) ** 2 + (tx.j - (tx.h - 1) / 2) ** 2) ** 0.5
        return P.MANA[5] if 3.4 < d <= 4.8 else P.MANA[3] if d <= 1.2 else P.MANA[1] if d <= 3.4 else None
    b.plane((3, 7, 3), (13, 7.1, 13), 'up', ring, lit=True)
    b.plane((3, 12.9, 3), (13, 13, 13), 'down', ring, lit=True)

    def parcel(tx: Tx) -> Colour:
        string = tx.i == tx.w // 2 or (tx.face in ('up', 'down') and tx.j == tx.h // 2)
        return P.LINEN[6] if string else P.WOOD[(6 if tx.j == 0 else 5) - (tx.i == 0 or tx.j == tx.h - 1)]
    b.box((5.5, 7.8, 5), (10.5, 11.8, 10), parcel)
    # The head: a white-copper cap with the navy band, and the crystal in its collar.
    b.box((0, 13, 0), (16, 16, 16), {'side': art(['w' * 16, 'n' * 16, 'd' * 16], {
        'w': WHITE_COPPER[5], 'n': MARINE[3], 'd': WHITE_COPPER[3]}), 'down': iron(2),
        'up': lambda tx: white()(tx) if tx.edge < 2 else copper(4, 0.25)(Tx(tx.face, tx.i - 2, tx.j - 2, 12, 12, tx.x, tx.y, tx.z))})
    b.box((5, 13, -0.5), (11, 16, 0), {'north': art(['bbmmbb', 'bmmmmb', 'bbmmbb'], {'b': BRASS[4], 'm': MARINE[1]}), 'all': brass(3)},
          skip=('south',))
    b.plane((7, 13.6, -0.6), (9, 15.6, -0.5), 'north', flat(P.MANA[5]), lit=True)
    b.box((5, 16, 5), (11, 17, 11), {'side': copper(5, 0.1, False), 'up': copper(3, 0.1, False)}, skip=('down',))
    # The crystal, a corner to the front.
    lean = ('y', 45, (8, 8, 8))
    b.box((6.5, 16.5, 6.5), (9.5, 20, 9.5), lambda tx: P.AMETHYST[(6 if tx.face in ('north', 'up') else 5) - (tx.j > 2) + (tx.i == 1)],
          lit=True, skip=('down',), turn=lean)
    b.box((7.25, 20, 7.25), (8.75, 21.5, 8.75), lambda tx: P.AMETHYST[7 if tx.face in ('north', 'up') else 6], lit=True, skip=('down',),
          turn=lean)
    for x, z in ((4, 4), (11, 4), (4, 11), (11, 11)):               # the crystal's prongs
        b.box((x, 16, z), (x + 1, 19, z + 1), brass(4), skip=('down',))
    return b


# --- The chart table -----------------------------------------------------------------------------------------------------

REGIONS = [                            # the table's top from above, north at the top: regions in their ground's colours
    'wwwwwwwwwwwwwwww',
    'wggg:fff:sss:ggw',
    'wgGg:fFf:sss:gGw',
    'wggg:fff:sSs:ggw',
    'w::::::::::::::w',
    'wbbb:ggg:ggg:ffw',
    'wbBb:gAA:gGg:fFw',
    'wbbb:gAA:ggg:ffw',
    'w::::::::::::::w',
    'wbbb:bbb:ggg:ggw',
    'wbbb:bbb:gGg:gxw',
    'wbBb:bbb:ggg:ggw',
    'w::::::::::::::w',
    'wsss:ggg:fff:ffw',
    'wsSs:ggg:fFf:ffw',
    'wwwwwwwwwwwwwwww',
]


def chart_table() -> Block:
    b = Block(NS + 'chart_table')
    post = white()
    # Foot, body with the navy band, four posts.
    b.box((1, 0, 1), (15, 2, 15), {'side': iron(3), 'up': iron(4), 'down': iron(2)})
    b.box((2, 2, 2), (14, 10, 14), banded(copper(), 6, 8), only=('north', 'south', 'west', 'east'))
    for x in (1, 13):
        for z in (1, 13):
            b.box((x, 2, z), (x + 2, 10, z + 2), post, skip=('up', 'down'))
    # The fuel tank's inlet on the front: a brass cap over a pipe, and its gauge beside it.
    b.box((3.5, 3, 1.4), (8.5, 6.5, 2), {'north': art(['bbbbb', 'bpprb', 'bprpb', 'bbbbb'],
                                                     {'b': BRASS[4], 'p': P.LINEN[5], 'r': P.RUST[3]}), 'all': brass(3)}, skip=('south',))
    b.box((10, 2.5, 1.2), (12, 7, 2), iron(4), skip=('south',))
    b.box((9.5, 7, 0.8), (12.5, 8.5, 2.5), brass(5), skip=('south',))
    b.box((10.5, 8.5, 1.3), (11.5, 9, 2), flat(P.MANA[4]), lit=True, skip=('south', 'down'))
    # The top: white-copper trim round the chart, the ark's region in the middle marked in amber.
    legend = {'w': WHITE_COPPER[5], ':': P.LINEN[2], 'g': P.VERDIGRIS[4], 'G': P.VERDIGRIS[3], 'f': P.OLIVE[5], 'F': P.OLIVE[4],
              's': P.LINEN[5], 'S': P.LINEN[4], 'b': MARINE[5], 'B': MARINE[4], 'A': AMBER[4], 'x': P.RUST[3]}
    b.box((0, 10, 0), (16, 12, 16), {'up': art(REGIONS, legend), 'down': iron(2), 'side': white(5)})
    # A pin on a corpse's region, lit.
    b.box((13, 12, 10), (14, 12.6, 11), flat(P.RUST[5]), lit=True, skip=('down',))
    # The ark's model on a brass rod, over the marked region: a round deck, grass in the middle, rooms round it, a glow under.
    b.box((7.5, 12, 7.5), (8.5, 15.5, 8.5), brass(3), skip=('down',))
    deck = {'up': lambda tx: GREEN[3] if abs(tx.x - 8) < 1.1 and abs(tx.z - 8) < 1.1 else P.CALCITE[4 + (tx.i + tx.j) % 2],
            'down': flat(P.IRON[2]), 'side': white(4, notch=False)}
    b.box((6.5, 15.5, 5.5), (9.5, 16.5, 10.5), deck)
    b.box((5.5, 15.5, 6.5), (6.5, 16.5, 9.5), deck, skip=('east',))
    b.box((9.5, 15.5, 6.5), (10.5, 16.5, 9.5), deck, skip=('west',))
    for x, z in ((7.5, 5.5), (7.5, 9.5), (5.5, 7.5), (9.5, 7.5)):
        b.box((x, 16.5, z), (x + 1, 17, z + 1), white(6, notch=False), skip=('down',))
    b.plane((6.5, 15.3, 6.5), (9.5, 15.4, 9.5), 'down', lambda tx: P.MANA[5] if tx.edge > 0 else P.MANA[3], lit=True)
    return b


# --- The repair station -------------------------------------------------------------------------------------------------

def ivory(base: int = 4) -> Painter:
    """An ivory panel, lit along its top and left, with a faint seam now and then."""
    def paint(tx: Tx) -> Colour:
        return IVORY[base + bevelled(tx) - (h01('kit', 'iv', tx.face, tx.i, tx.j, tx.w) < 0.04)]
    return paint


def stone(base: int = 4) -> Painter:
    def paint(tx: Tx) -> Colour:
        return STONE[base + bevelled(tx) - (h01('kit', 'st', tx.face, tx.i, tx.j) < 0.08)]
    return paint


def trimmed(under: Painter, top: bool = True) -> Painter:
    """{@code under} with a line of champagne gold along its top edge (a face's first row)."""
    def paint(tx: Tx) -> Colour:
        if top and tx.j == 0 and tx.face not in ('up', 'down'):
            return CHAMPAGNE[5]
        return under(tx)
    return paint


SCREEN = [                             # the station's screen, a texel a letter: the three modules, a label and a bar each
    'w.cccccccc',
    'w.aaaaa...',
    'w.rr......',
    '..........',
]


def repair_station() -> Block:
    b = Block(NS + 'repair_station')
    # The plinth: light stone, a line of gold round its top.
    b.box((1, 0, 1), (15, 1.5, 15), {'side': trimmed(stone(3)), 'up': stone(4), 'down': stone(2)})
    # The body: an ivory cabinet, its front a framed panel with a rune line across it and a gold pull.
    front = ['gggggggggggg',
             'g..........g',
             'g..........g',
             'g.cccccccc.g',
             'g..........g',
             'g....pp....g',
             'g..........g',
             'gggggggggggg']

    def panel(tx: Tx) -> Colour:
        ch = front[min(len(front) - 1, tx.j * len(front) // max(1, tx.h))][min(11, tx.i * 12 // max(1, tx.w))]
        return {'g': CHAMPAGNE[4], 'c': HOLO[4], 'p': CHAMPAGNE[6]}.get(ch) or IVORY[4 + bevelled(tx)]
    b.box((2, 1.5, 3), (14, 10, 14), {'north': panel, 'side': ivory(4), 'down': stone(2)}, skip=('up',))
    b.box((4.5, 5, 2.9), (11.5, 5.5, 3), flat(HOLO[5]), lit=True, only=('north',))
    # The worktop: an ivory slab over the cabinet, its edge gold, a graphite keyboard with lit keys on it.
    b.box((1.5, 10, 2), (14.5, 11, 14.5), {'up': ivory(5), 'side': lambda tx: CHAMPAGNE[4 + (tx.j == 0)], 'down': ivory(2)})
    b.box((4, 11, 4), (12, 11.5, 8), {'up': lambda tx: HOLO[3 + (tx.i + tx.j) % 2] if tx.edge > 0 and (tx.i + 2 * tx.j) % 3 else GRAPHITE[3],
                                      'side': flat(GRAPHITE[2])}, skip=('down',))
    # The screen at the back: an ivory frame with a gold top, the three modules' bars lit on dark glass.
    b.box((2, 11, 11), (14, 16, 13), {'side': trimmed(ivory(4)), 'up': flat(CHAMPAGNE[5]), 'north': ivory(4)}, skip=('down',))
    legend = {'w': HOLO[5], 'c': HOLO[4], 'a': WARN[4], 'r': DANGER[4]}

    def screen(tx: Tx) -> Colour:
        ch = SCREEN[min(len(SCREEN) - 1, tx.j)][min(9, tx.i)]
        return legend.get(ch) or HOLO[1]
    b.plane((3, 11.5, 10.9), (13, 15.5, 10.9), 'north', screen, lit=True)
    return b


# --- The cabin lift and the cabin's boundary ---------------------------------------------------------------------------

def cabin_lift() -> Block:
    """Full car for the inventory. Every piece belongs to one half, split below for the placed blocks."""
    b = Block(NS + 'cabin_lift')
    b.box((0, 0, 0), (16, 1, 16), {'up': rosette, 'side': flat(CHAMPAGNE[4]), 'down': stone()})
    b.box((0, 31, 0), (16, 32, 16), {'up': rosette, 'side': flat(CHAMPAGNE[5]), 'down': ivory(5)})
    b.plane((4, 30.7, 4), (12, 30.7, 12), 'down', lambda t: MILK[4 + min(2, t.edge)], lit=True)

    def panel(t: Tx) -> Colour:
        # Slim flutes and a continuous chair rail, with a fan of gold leaves at its centre.
        y, x = int(t.y), abs(t.i - (t.w - 1) / 2)
        if y in (2, 14, 29) or (y in range(9, 14) and x == 13.5 - y):
            return CHAMPAGNE[4 + (t.i < t.w / 2)]
        if y in (1, 13, 28, 30):
            return STONE[3 if y == 13 else 4]
        if y < 13:
            return STONE[5 - (t.i % 4 == 1)]
        return IVORY[4 if t.i in (1, t.w - 2) else 5]

    for lo, hi in ((1, 16), (16, 31)):
        b.box((0, lo, 14), (16, hi, 16), panel, skip=('up', 'down'))
        for x in (0, 14):
            b.box((x, lo, 2), (x + 2, hi, 14), panel, skip=('up', 'down', 'north', 'south'))
            # Pilasters, their bases and capitals, and the warm strips in the reveals.
            def post(t: Tx) -> Colour:
                y = int(t.y)
                if y in (2, 4, 26, 28, 30):
                    return CHAMPAGNE[5 if y in (4, 28) else 3]
                return IVORY[5 + (t.i == 0)] if 4 < y < 26 else STONE[4]
            b.box((x, lo, 0), (x + 2, hi, 2), post, skip=('up', 'down', 'south'))
            edge = 2 if x == 0 else 13.7
            b.box((edge, max(4, lo), 2), (edge + 0.3, min(hi, 26), 3), flat(MILK[4]), lit=True,
                  skip=('west' if x == 0 else 'east', 'up' if lo == 1 else 'down'))
    # The arch springs from the side posts. Keep the central ten texels clear for a standing player.
    for x in (2, 13):
        b.box((x, 27, 0), (x + 1, 31, 2), trimmed(ivory(5)), skip=('up',))
    for x in (3, 12):
        b.box((x, 29.9, 0), (x + 1, 31, 2), flat(CHAMPAGNE[5]), skip=('up',))
    b.box((4, 30, 0), (12, 31, 2), ivory(5), skip=('up',))
    b.box((7, 30, -0.25), (9, 32, 0), flat(MILK[4]), lit=True, skip=('south',))
    # The two keys on the back wall match CabinLiftBlock's hit surface at z=13.
    b.box((3, 17, 13.5), (13, 29, 14), {'north': lambda t: CHAMPAGNE[5 if t.j == 0 or t.i == 0 else 3],
          'all': stone(4)}, skip=('south',))
    keys = art(['........', '...ww...', '..wwww..', '.ww..ww.', '..w..w..',
                '..wwww..', '........', '========', '.o.oo.o.', '........'],
               {'w': JADE[5], 'o': MILK[4], '=': CHAMPAGNE[4]}, lambda t: JADE[1 if t.j < 7 else 0])
    b.box((4, 18, 13), (12, 28, 13.5), {'north': keys, 'all': flat(GRAPHITE[3])}, lit=True, skip=('south',))
    return b


def lift_halves(assets) -> list:
    import json
    from .export import model_json
    whole = json.loads((assets / 'models/block/cabin_lift.json').read_text(encoding='utf-8'))
    paths, variants = [], {}
    for half, dy in [('lower', 0), ('upper', 16)]:
        name = 'cabin_lift_' + half
        pieces = []
        for el in whole['elements']:
            if not dy <= el['from'][1] < dy + 16:
                continue
            assert el['to'][1] <= dy + 16
            for key in ('from', 'to'):
                el[key][1] -= dy
            pieces.append(el)
        path = assets / 'models/block' / (name + '.json')
        path.write_text(model_json({**whole, 'elements': pieces}), encoding='utf-8')
        paths.append(path)
        for i, front in enumerate(('north', 'east', 'south', 'west')):
            variants[f'facing={front},half={half}'] = {'model': NS + name, **({'y': i * 90} if i else {})}
    path = assets / 'blockstates/cabin_lift.json'
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(model_json({'variants': variants}), encoding='utf-8')
    return paths + [path]


def cabin_wall() -> Block:
    b = Block(NS + 'cabin_wall')

    def plate(tx: Tx) -> Colour:
        i = 4 + bevelled(tx)
        if tx.i in (1, tx.w - 2) and tx.j in (1, tx.h - 2):
            return BRASS[5] if (tx.i, tx.j) == (1, 1) else BRASS[3]
        if h01('kit', 'cw', tx.face, tx.i, tx.j) < 0.05:
            i -= 1
        return WHITE_COPPER[i] if spot(tx, 'cw', 4.0) < 0.78 else mix(WHITE_COPPER[i], P.LINEN[i], 0.35)
    b.box((0, 0, 0), (16, 16, 16), plate)
    return b


def fuel_canister() -> Canvas:
    w, n, b, m = WHITE_COPPER, MARINE, BRASS, P.MANA
    return icon("""
................
.....hhhhh......
....h.....h.....
....hTTTTTh.cc..
...TTTTTTTTTCCc.
...Twwwwwwwwwwt.
...Twmmmmmmmmwt.
...TwmMMMMMMmwt.
...TwmMXXXXMmwt.
...TwmMMMMMMmwt.
...Twmmmmmmmmwt.
...Tnnnnnnnnnnt.
...Twwwwwwwwwwt.
...Tttttttttttt.
....tttttttttt..
................
""", {'h': b[3], 'T': w[5], 't': w[3], 'w': w[4], 'n': n[3], 'm': m[2], 'M': m[4], 'X': m[6], 'c': b[3], 'C': b[5]})


BLOCKS = {'ferry_desk': ferry_desk, 'warehouse_cabinet': warehouse_cabinet, 'delivery_machine': delivery_machine, 'chart_table': chart_table,
          'cabin_lift': cabin_lift, 'cabin_wall': cabin_wall, 'repair_station': repair_station}
# Blocks with no item model of their own here: the warehouse cabinet's is written by hand; a cabin's walls and skylight have no item.
NO_ITEM = {'warehouse_cabinet', 'cabin_wall'}


def export(root) -> list:
    from . import cabin_skylight, cabin_wall as interiors
    from .export import assets
    a = assets(root, 'ark', 'apoc_ark')
    return [f for name, draw in BLOCKS.items() for f in draw().write(a, name, item='' if name in NO_ITEM else name)] \
        + lift_halves(a) + interiors.export(a) + cabin_skylight.export(a) + write_items(a, [('fuel_canister', fuel_canister)])
