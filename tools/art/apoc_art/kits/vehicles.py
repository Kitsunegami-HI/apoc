"""Wrecked vehicles, whole: nose to the north, cut into a model a cell."""
from __future__ import annotations

import math

from ..marks import *
from ..marks import runs as weep
from ..materials import tone
from ..solid import Solid
from ..surface import step
from . import makes


@makes('kei_car')
def kei_car(k):
    """3.4 blocks long, 1.5 wide, 1.6 high, in the middle of its 2 x 2 x 4; nose to the north."""
    s = Solid('kei_car')
    with s.turned(move=(4, 0, 5)):
        _kei(s)
    k.big('kei_car', (2, 2, 4), s, shape=[(4, 0, 5, 28, 16, 60), (5, 16, 22, 27, 26, 59)])


def _kei(s):
    W, L = 24, 54
    body = 'paint:sky'
    def side(p):
        k = 2
        for x in (17, 34): seam(p, x * k, 2, x * k, p.h - 4)
        seam(p, 0, 5, p.w, 5, .6, .07)
        panel(p, 28 * k, 6, 32 * k, 8.4, 'silver', .07)
        weep(p, (20, 38, 70, 90), 6, (5, 14))
    s.box((0, 6, 1), (W, 15, L), body, on={'west': side, 'east': side, 'north': lambda p: (vent(p, 12, 6, 36, 11, 2.4), panel(p, 14, 12, 34, 16, 'white', .05), text(p, '580 た 47-02', 24, 12.2, 3.6, 'green', anchor='middle', worn=0)),
        'south': lambda p: (seam(p, 4, 3, p.w - 4, 3), panel(p, 15, 7, 33, 12, 'white', .05))})
    s.box((.6, 3.4, 0), (W - .6, 7, 2), 'plastic:grey')
    s.box((.6, 3.4, L - 1), (W - .6, 7, L + 1), 'plastic:grey')
    s.box((1.2, 3, 3), (W - 1.2, 6, L - 2), 'iron')
    # bonnet slope, cabin
    s.box((.8, 15, 3), (W - .8, 16.4, 16), body, on={'up': lambda p: (seam(p, 4, 0, 4, p.h), seam(p, p.w - 4, 0, p.w - 4, p.h), leaves(p, .22, 'right'))})
    s.box((1.6, 15, 17.5), (W - 1.6, 25, L - 2), 'glass', on={'west': _sill, 'east': _sill, 'south': lambda p: frame(p, 1, 1, p.w - 1, p.h - 3)})
    s.box((1, 24.6, 17), (W - 1, 26, L - 1.4), body, on={'up': lambda p: (leaves(p, .3, 'foot'), dent(p, 20, 20, 9))})
    with s.turned(('x', 32, (0, 16, 16))):
        s.box((1.4, 15.6, 15.4), (W - 1.4, 26.6, 16), 'glass', on={'north': lambda p: (pane(p, 1.5, 1.5, p.w - 1.5, p.h - 1, .55, seed=3))}, hollow=True)
    for x in (.9, W - .9 - 1):
        s.box((x, 15, L - 4.2), (x + 1, 25, L - 1.8), body)
        s.box((x, 15, 33.6), (x + 1, 25, 35), body)
    # lights
    for x in (2, W - 6): s.box((x, 9.5, .5), (x + 4, 13, 1), 'plastic:cream', on={'north': lambda p: (p.lift(p.disc(4, 3.5, 2.2) * .12), frame(p, .5, .5, 7.5, 6.5, .6, .1))})
    for x in (.8, W - 3.8): s.box((x, 9, L), (x + 3, 14, L + .5), 'plastic:red')
    # wheels
    for z in (10.5, 43):
        for x0, x1 in ((.2, 3.4), (W - 3.4, W - .2)):
            s.cyl('x', (4.6, z), 4.6, x0, x1, ('rubber', 'rubber'), sides=10, cap=_hub, caps=(x0 < 5, x0 > 5))
        for x in (-.3, W - .5):
            s.box((x, 9.3, z - 5.6), (x + .8, 10.2, z + 5.6), 'plastic:dark')
    # mirrors
    for x in (-2, W): s.box((x, 15, 16), (x + 2, 17, 17.4), 'plastic:dark')


def _sill(p):
    p.lift(-p.box(0, p.h - 2, p.w, p.h, .2) * .1)


def _hub(p):
    c = p.w / 2
    p.lay(tone('silver'), p.disc(c, c, p.w * .3), .45); p.lift(-p.disc(c, c, p.w * .3 + .8) * (1 - p.disc(c, c, p.w * .3)) * .1)
    for k in range(5):
        a = k * 2 * math.pi / 5; bolt(p, c + math.cos(a) * p.w * .15, c + math.sin(a) * p.w * .15, .7)
    p.lift(-p.disc(c, c, 1.2) * .12)
