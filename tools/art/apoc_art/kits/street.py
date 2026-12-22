"""What stands along a street: poles and wires, lamps, signals, rails, machines, bins, benches."""
from __future__ import annotations

import math

from ..marks import *
from ..marks import runs as weep
from ..materials import tone
from ..solid import Solid
from ..surface import step
from . import makes


@makes('drink_machine_red', 'drink_machine_white', 'drink_machine_blue')
def drink_machine(k):
    for colour in ('red', 'white', 'blue'):
        k.big(f'drink_machine_{colour}', (1, 2, 1), _machine(colour), shape=[(0, 0, 1, 16, 29, 16)])


def _machine(colour):
    s = Solid(f'drink_machine_{colour}')
    s.box((1, 0, 3), (15, 1, 15), 'iron')
    s.box((.5, 1, 2.5), (15.5, 29, 15.5), f'paint:{colour}', on={
        'east': lambda p: (seam(p, 3, 0, 3, p.h), dent(p, 14, 40, 6), weep(p, (8, 20), 0, (10, 30)), text(p, '冷たい', 8, 8, 13, 'white', down=True)),
        'west': lambda p: (seam(p, p.w - 3, 0, p.w - 3, p.h), leaves(p, .3, 'foot')), 'up': lambda p: leaves(p, .5, 'all')})
    # the front stands proud: window, buttons, coin box, flap
    s.box((.5, 1, 1.7), (15.5, 29, 2.5), 'paint:white', only=('north', 'up', 'down', 'west', 'east'), on={'north': _front})
    s.box((2, 3.2, 1.2), (10.5, 6.4, 1.7), 'iron', on={'north': lambda p: (seam(p, 0, 1.4, p.w, 1.4), vent(p, 1, 2, p.w - 1, p.h - 1, 2.4))})
    s.box((11.8, 8, 1.3), (14.6, 14, 1.7), 'zinc', on={'north': lambda p: (seam(p, 1.4, 2, 1.4, 5), bolt(p, 3.6, 3), screen(p, .8, 6, 4.8, 9, lit='#7fae7a'))})
    return s


def _front(p):
    w = p.w
    panel(p, 2, 3, w - 2, 27, 'dark', -.12)
    for row in range(2):
        y = 5 + row * 11
        for i in range(8):
            c = ('red', 'blue', 'green', 'yellow', 'white', 'brown', 'teal', 'orange')[(i * 3 + row * 5) % 8]
            x = 4 + i * (w - 8) / 8
            if (i * 7 + row * 3) % 9 == 4: continue
            patch(p, x, y, x + 2.5, y + 6.5, c, 0, .6); p.lift(p.box(x + .3, y, x + .8, y + 6.5, .2) * .08)
        p.lay(tone('silver'), p.box(3, y + 6.8, w - 3, y + 8, .2), .5)
    pane2 = p.box(2, 3, w - 2, 27, .1)
    p.lift(pane2 * step((p.x + p.y * .6) % 40, 6, 8) * step((p.x + p.y * .6) % 40, 17, 15) * .06)
    text(p, 'あったか〜い', w / 2, 28.5, 7, 'red', anchor='middle', squeeze=.8)
    for i in range(8):
        patch(p, 4 + i * 2.6, 37, 5.8 + i * 2.6, 38.5, 'sky', 0, .7)
    seam(p, 0, 36, w, 36)
