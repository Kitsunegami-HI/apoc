"""apoc-facility's safehouse generator (安全屋发电机), in the military base's own kit: olive plate on a dark iron skid, hazard
stripes, a mana core behind bars as in the base's magitech cores, green for working.

  on       the core burns blue-violet, the fan turns, the beacon on top and the panel are lit green, the stack glows
  off      the same machine, all of it dark
  broken   the core cracked and dead, soot up its front, the lid knocked up, the panel hanging by its wires, the beacon
           smashed; a few embers
"""
from __future__ import annotations

import math

from . import palette as P
from .arkkit import GREEN, bevelled, flat
from .blockmodel import Block, Painter, Tx
from .facility import HAZARD, LED_RED
from .ferry import AMBER
from .px import Colour, h01, mix

STATES = ('on', 'off', 'broken')
FRAMES = 4


def olive(base: int = 3, seed: str = 'ol') -> Painter:
    """Painted plate, as the base's: a light edge, a few scratches."""
    def paint(tx: Tx) -> Colour:
        r = h01('gen', seed, tx.face, tx.i, tx.j)
        return P.OLIVE[base + bevelled(tx) - (r < 0.06) + (r > 0.96)]
    return paint


def dark(base: int = 2) -> Painter:
    def paint(tx: Tx) -> Colour:
        r = h01('gen', 'dark', tx.face, tx.i, tx.j)
        return P.IRON[base + bevelled(tx) - (r < 0.08) + (r > 0.94)]
    return paint


def hazard(tx: Tx) -> Colour:
    return HAZARD[3 if tx.j == 0 else 2] if (tx.i + tx.j) % 6 < 3 else P.CHARCOAL[1]


def sooty(under: Painter, x: float, y: float, reach: float) -> Painter:
    """{@code under} with soot over it, thickest at x, y."""
    def paint(tx: Tx) -> Colour:
        c = under(tx)
        d = math.hypot(tx.x - x, (tx.y - y) * 0.8) / reach
        t = 0.85 - d + 0.3 * (h01('gen', 'soot', round(tx.x), round(tx.y), round(tx.z)) - 0.5)
        return mix(c, P.CHARCOAL[0], max(0.0, min(0.85, t)))
    return paint


def louvres(tx: Tx) -> Colour:
    if tx.edge == 0:
        return P.OLIVE[2]
    return (P.OLIVE[4], P.CHARCOAL[0])[tx.j % 2]


def core(st: str) -> Painter:
    """The mana core: white-hot and pulsing; dark; cracked, with embers in it."""
    def paint(tx: Tx) -> Colour:
        r = math.hypot(tx.i - (tx.w - 1) / 2, tx.j - (tx.h - 1) / 2)
        if st == 'on':
            beat = (0, 1, 1, 0)[tx.frame]
            return P.MANA[6 if r < 0.9 + beat * 0.6 else 5 if r < 2.0 else 4 if r < 2.9 else 3]
        if st == 'off':
            return P.CRYSTAL[1 if r < 1.2 else 0] if (tx.i, tx.j) != (1, 1) else P.CRYSTAL[2]
        crack = (tx.i, tx.j) in ((2, 0), (2, 1), (3, 2), (2, 3), (1, 3), (3, 3), (4, 4))
        return P.CHARCOAL[3] if crack else P.CRYSTAL[0]
    return paint


def fan(turning: bool) -> Painter:
    """A four-bladed fan in its ring, eight texels across."""
    def paint(tx: Tx) -> Colour | None:
        dx, dy = tx.i - 3.5, tx.j - 3.5
        r = math.hypot(dx, dy)
        if r > 4.4:
            return None
        if r > 3.6:
            return P.IRON[4 if dx + dy < 0 else 2]
        if r < 1:
            return P.IRON[6 if dx + dy < 0 else 5]
        a = (math.degrees(math.atan2(dy, dx)) - (22.5 * tx.frame if turning else 10) + r * 10) % 90
        return (P.IRON[5] if a < 20 else P.IRON[3]) if a < 46 else P.CHARCOAL[0]
    return paint


def safehouse_generator(st: str) -> Block:
    b = Block('apoc_facility:block/safehouse_generator_' + st)
    on, broken = st == 'on', st == 'broken'
    body: Painter = sooty(olive(), 6.5, 8, 11) if broken else olive()
    live = b.sheet('live', frames=FRAMES, ticks=2) if on else ''           # what moves
    # The skid: two runners under a bed, hazard stripes along its front and back.
    b.box((0, 0, 1), (16, 1, 15), dark(1))
    b.box((0.5, 1, 1.5), (15.5, 3, 14.5), {'north': hazard, 'south': hazard, 'all': dark(2)}, skip=('down',))
    # The housing, and the lid on it.
    b.box((1, 3, 2), (15, 11, 14), {'side': body, 'up': sooty(dark(1), 5, 8, 8)}, skip=('down',) if broken else ('up', 'down'))
    lid = sooty(olive(3, 'lid'), 7, 12, 9) if broken else olive(3, 'lid')
    blown = ('z', 22.5, (0.5, 11, 8)) if broken else None            # half the lid, thrown up from inside
    b.box((8.5 if broken else 0.5, 11, 1.5), (15.5, 13, 14.5), {'up': lid, 'side': lid, 'down': dark(1)})
    if broken:
        b.box((0.5, 11, 1.5), (8.5, 13, 14.5), {'up': lid, 'side': lid, 'down': flat(P.CHARCOAL[0])}, turn=blown)
        for x, z in ((6, 4), (7, 8), (4.5, 6), (6.5, 11)):          # what still burns inside
            b.box((x, 11, z), (x + 1, 11.6, z + 1), flat(AMBER[3 if z > 5 else 2]), lit=True, skip=('down',))
    # The core's chamber on the front: a round port with bars across it.
    port = dark(3)
    if broken:
        port = sooty(port, 6, 7, 6)

    def rim(tx: Tx) -> Colour | None:
        corner = min(tx.i, tx.w - 1 - tx.i) + min(tx.j, tx.h - 1 - tx.j) < 1
        if tx.edge >= 1:
            return P.CHARCOAL[0]
        return None if corner else port(tx)
    b.box((2, 3.5, 1), (9, 10.5, 2), {'north': rim, 'all': port}, skip=('south',))
    b.box((3, 4.5, 0.8), (8, 9.5, 1), core(st), only=('north',), lit=on, sheet=live)
    for x in (4, 6):
        b.box((x, 4, 0.3), (x + 1, 10, 0.8), dark(4), skip=('south',),
              turn=('z', 22.5, (x + 1, 4, 0.5)) if broken and x == 4 else None)
    if broken:
        for x, y in ((3.5, 5), (5, 4.6), (7.2, 7.5)):
            b.box((x, y, 0.6), (x + 1, y + 1, 0.8), flat(AMBER[2 if y > 6 else 3]), only=('north', 'up', 'west', 'east'), lit=True)
    # The control panel beside it: a dial, two lamps, a switch. Broken, it hangs off its wires.

    def panel(tx: Tx) -> Colour:
        if tx.edge == 0:
            return P.IRON[4 if tx.j == 0 or tx.i == 0 else 1]
        if tx.j in (1, 2) and tx.i in (1, 2):
            return P.LINEN[5] if on else P.LINEN[1]
        if tx.j == 4 and tx.i in (1, 3):
            return P.COPPER[4] if tx.i == 1 else LED_RED[2]
        return P.CHARCOAL[1]
    if broken:
        b.box((10, 4, 1.5), (14, 10, 2), {'north': lambda tx: P.IRON[1] if tx.edge == 0 else P.CHARCOAL[0]}, only=('north',))
        b.box((10.2, 2.4, 0.4), (14.2, 8.4, 1.4), {'north': panel, 'all': dark(3)}, turn=('z', -22.5, (14, 8, 1)))
        for x, c in ((10.6, LED_RED[2]), (11.8, HAZARD[3]), (13, P.COPPER[4])):
            b.box((x, 6.5, 0.6), (x + 0.6, 9.6, 1.5), flat(c), only=('north', 'west', 'east', 'up'))
    else:
        b.box((10, 4, 1), (14, 10, 2), {'north': panel, 'all': dark(3)}, skip=('south',))
        b.box((10.5, 5, 0.6), (13.5, 6, 1), lambda tx: (GREEN[4] if on else GREEN[0]) if tx.face == 'north' and tx.i != 1 else P.CHARCOAL[1],
              skip=('south',), lit=on)
    # A fan in each side, louvres at the back.
    for face, lo, hi in (('west', 0.8, 1), ('east', 15, 15.2)):
        b.box((lo, 3, 4), (hi, 11, 12), fan(on), only=(face,), sheet=live)
    b.box((4, 5, 14), (12, 10, 14.2), louvres, only=('south',))
    # The stack: a pipe with a copper collar and a rain cap, red-hot inside. Broken, its stump stands on the thrown lid.
    b.box((2, 13, 9), (5, 15.5 if broken else 19, 12), {'side': dark(2), 'up': flat(P.CHARCOAL[0])}, skip=('down',), turn=blown)
    b.box((1.5, 13 if broken else 14.5, 8.5), (5.5, 14 if broken else 15.5, 12.5), lambda tx: P.COPPER[(2 if broken else 4) + bevelled(tx)],
          turn=blown)
    if broken:
        b.box((2, 15.5, 9), (3, 17, 11), dark(2), skip=('down',), turn=blown)
    else:
        b.box((1.5, 20, 8.5), (5.5, 20.8, 12.5), dark(3))
        for x, z in ((2, 9), (4.4, 9), (2, 11.4), (4.4, 11.4)):
            b.box((x, 19, z), (x + 0.6, 20, z + 0.6), dark(3), skip=('up', 'down'))
    if on:
        b.plane((2.5, 19, 9.5), (4.5, 19.1, 11.5), 'up', flat(AMBER[4]), lit=True)
        b.plane((1.5, 19.9, 8.5), (5.5, 20, 12.5), 'down', flat(AMBER[2]), lit=True)
    # The beacon: what tells from across the hall whether it runs.
    if broken:
        b.box((10, 13, 5), (15, 14, 10), dark(3), skip=('down',))
        for x, z, h in ((11, 6, 1.8), (13, 8, 0.9), (13, 6, 0.5), (11, 8, 0.7)):     # the glass, what is left of it
            b.box((x, 14, z), (x + 1, 14 + h, z + 1), flat(GREEN[1]), skip=('down',))
        b.box((10.2, 14, 5.2), (11, 17.5, 6), dark(4), skip=('down',))
        b.box((14, 14, 9), (14.8, 17.5, 9.8), dark(4), skip=('down',), turn=('z', 45, (14.4, 14, 9.4)))
        b.box((10.2, 14, 9), (11, 15.2, 9.8), dark(4), skip=('down',))
    else:
        b.box((10, 13, 5), (15, 14, 10), dark(3), skip=('down',))

        def dome(tx: Tx) -> Colour:
            if on:
                hot = tx.edge >= 1 and tx.face == 'up' or tx.face != 'up' and 0 < tx.i < tx.w - 1 and tx.j < 2
                return GREEN[5 if hot else 4]
            return GREEN[2 if (tx.i, tx.j) == (0, 0) else 1 if tx.face == 'up' else 0]
        b.box((11, 14, 6), (14, 17, 9), dome, lit=on, skip=('down',))
        for x, z in ((10.2, 5.2), (14, 5.2), (10.2, 9), (14, 9)):       # its cage
            b.box((x, 14, z), (x + 0.8, 17.5, z + 0.8), dark(4), skip=('down',))
        b.box((10.2, 17.5, 5.2), (14.8, 18.2, 9.8), lambda tx: dark(4)(tx) if tx.face not in ('up', 'down') or tx.edge == 0 or tx.i == tx.j else None)
    # A lifting bar along the lid.
    if not broken:
        for z in (3, 12):
            b.box((7, 13, z), (8, 14, z + 1), dark(3), skip=('down',))
        b.box((7, 14, 3), (8, 15, 13), dark(4))
    return b


def export(root) -> list:
    from .export import assets
    a = assets(root, 'facility', 'apoc_facility')
    return [f for st in STATES for f in safehouse_generator(st).write(a, f'safehouse_generator_{st}',
                                                                      item='safehouse_generator' if st == 'off' else '')]
