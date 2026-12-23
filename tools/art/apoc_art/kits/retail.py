"""What stands in shops: shelves and what is left on them, coolers, tills, machines, signs, carts."""
from __future__ import annotations

import math
from functools import partial

import numpy as np

from ..marks import *
from ..marks import runs as weep
from ..materials import DUST, GRIME, RUST, tone
from ..solid import Solid
from ..surface import seed_of, step
from . import makes

CREAM, SHEET, RED, LIP = 'enamel:#bdb8a6', 'enamel:#a9aba1', 'enamel:#8a4a40', 'plastic:#b9b5a4'


# --- Hands for all of them -----------------------------------------------------------------------------------------


def looks(k, id: str, by: dict[str, list[Solid | tuple[Solid, int]] | Solid], facing: bool = True, item: str | None = None) -> None:
    """A block with several looks for one state, one of them at random where it stands: the first is called id_state, the
    others id_state_b, _c, ... (a Solid, a number) comes that many times as often. The item is the first look of the first
    state, or of the one named."""
    names, first = {}, None
    for key, solids in by.items():
        solids = solids if isinstance(solids, list) else [solids]
        stem = '_'.join([id] + [p.split('=')[1] for p in key.split(',') if p])
        out = []
        for n, s in enumerate(solids):
            s, often = s if isinstance(s, tuple) else (s, 1)
            name = stem if n == 0 else f'{stem}_{"abcdefgh"[n]}'
            k.solid(name, s)
            out += [name] * often
            first = (s, name) if first is None or key == item and n == 0 else first
        names[key] = out if len(out) > 1 else out[0]
        k._row(id, key, facing, solids[0])
    k.state(id, names, facing)
    k.item(id, *first)


def run(s: Solid, lo, hi, mat, on=None, skip=(), end: float = 0, **kw) -> None:
    """A box that goes on through a row: its ends are there only where the row ends, {@code end} in from the block's side."""
    s.box(lo, hi, mat, on, skip=('west', 'east', *skip), **kw)
    own = s.patches[-1].hull
    for side in ('west', 'east'):
        if side not in skip:
            with s.only(**{side: False}):
                s.box((lo[0] + end, *lo[1:]), (hi[0] - end, *hi[1:]), mat, on if isinstance(on, dict) else None, only=(side,), **{**kw, 'hollow': True})
            if s.patches[-1].face == side:
                s.patches[-1].hull = own                                # or it would hide its own end


def loop(s: Solid, points, r: float, mat: str, sides: int = 4) -> None:
    """A tube that lies in one plane and comes back to where it began. Its legs lie a hair before and behind each other, so that
    no two of their sides share a plane where they meet."""
    q = [np.array(p, float) for p in dict.fromkeys(points)]
    legs = list(zip(q, [*q[1:], q[0]]))
    out = np.cross(q[1] - q[0], q[2] - q[1])
    out = out / np.linalg.norm(out) * .09
    for i, (a, b) in enumerate(legs):
        by = out * (2 if i == len(legs) - 1 and i % 2 == 0 else i % 2)
        s.tube([tuple(a + by), tuple(b + by)], r, mat, sides=sides, ends=False)


def every_other(s: Solid):
    """Where the row's inner uprights go: at the west edge of every second block."""
    return s.only(west=True, every=('x', 2))


def dust(p, *shadows, much: float = .55) -> None:
    """A shelf's years of dust, with the clean places where goods stood until lately (boxes in texels)."""
    m = .62 + .5 * (p.cloud(13, 'dust', octaves=3) - .4)
    for x0, y0, x1, y1 in shadows:
        m = m * (1 - p.box(x0, y0, x1, y1, .9) * .8)
    p.lay(DUST, np.clip(m, 0, 1) * much, .35 + .4 * p.cloud(20, 'dust shade', octaves=2))


def rail(seed: int, lost: float = .35, colours=('white', 'white', 'yellow', 'white', 'white', 'red')):
    """A price rail: a plastic lip with tags in it, some gone."""
    def fn(p):
        r = p.rng('tags', seed)
        p.lift(-p.box(-9, 0, p.w + 9, .9, .2) * .1), p.lift(-p.box(-9, p.h - 1, p.w + 9, p.h, .2) * .13)
        x = 1.5 + r.random() * 3
        while x < p.w - 5:
            w = 4 + int(r.random() * 2)
            if r.random() > lost:
                c = colours[int(r.random() * len(colours))]
                p.lift(-p.box(x + .6, 1, x + w + .6, p.h - .4, .2) * .08)
                p.lay(tone(c), p.box(x, .7, x + w, p.h - .8, .1) * .9, .7 if c == 'white' else .6)
                p.lay(tone('dark'), p.box(x + 1, p.h * .5, x + w - 1, p.h * .5 + .7, .1) * .6, .4)
            x += w + 1.5 + r.random() * 6
    return fn


def slots(p, x: float, y0: float = 0, pitch: float = 4) -> None:
    """The row of slots a bracket hooks into."""
    p.lift(-p.box(x - .5, y0, x + .5, p.h, .1) * p.every(pitch, pitch * .5, 'y', pitch / 2, .1) * .13)


# --- Goods ---------------------------------------------------------------------------------------------------------


def carton(s: Solid, at, size, turn: float = 0, brand=None, open_: bool = False, crushed: float = 0) -> None:
    """A cardboard box standing at (x, y, z), its middle at the foot. {@code brand}: a coloured print on its sides."""
    x, y, z = at
    w, h, d = size

    def side(p):
        if brand:                                                       # a printed band with a round mark and two lines beside it
            a, b, r = round(p.h * .34), round(p.h * .84), min(p.h * .2, p.w * .2)
            p.lay(tone(brand), p.box(-1, a, p.w + 1, b, .1) * .82, .5)
            p.lay(tone('cream'), p.disc(r + 1.4, (a + b) / 2, r, .4) * .85, .6)
            for i in range(2): p.lay(tone('cream'), p.box(2 * r + 3, a + 1 + 2 * i, p.w - 1.5 - 2 * i, a + 2 + 2 * i, .1) * .75 * (a + 2.5 + 2 * i < b), .6)
        else:
            p.lay(tone('dark'), p.box(p.w * .62, p.h * .55, p.w * .9, p.h * .8, .3) * .4, .4)
        if crushed:
            dent(p, p.w * .4, p.h * .4, p.w * .4, .1)

    def top(p):
        if open_:
            p.lay('#2a241b', p.box(.8, .8, p.w - .8, p.h - .8, .6) * .9)
        else:
            p.lift(-p.box(p.w / 2 - .35, 0, p.w / 2 + .35, p.h, .2) * .14)
            p.lay('#a99a72', p.box(p.w / 2 - 1.6, 0, p.w / 2 + 1.6, p.h, .3) * .55)
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-w / 2, 0, -d / 2), (w / 2, h, d / 2), 'card', on={'side': side, 'up': top}, skip=('down',), loose=True)
        if open_:
            f = w * .42
            s.quad([(-w / 2 - f * .8, h - f * .45, -d / 2), (-w / 2 - f * .8, h - f * .45, d / 2), (-w / 2, h, d / 2), (-w / 2, h, -d / 2)], 'card', both=True)
            s.quad([(w / 2, h, -d / 2), (w / 2, h, d / 2), (w / 2 + f * .55, h + f * .7, d / 2), (w / 2 + f * .55, h + f * .7, -d / 2)], 'card', both=True)


def tin(s: Solid, at, colour: str = 'red', r: float = .95, h: float = 2.3, lying: float | None = None) -> None:
    """A tin with a paper label; {@code lying}: on its side, turned so many degrees."""
    x, y, z = at

    def side(p):
        patch(p, -1, p.h * .16, p.around + 1, p.h * .84, colour, .1, .5)
        p.lay(tone('cream'), p.box(-1, p.h * .42, p.around + 1, p.h * .62, .3) * (int(p.left / p.w) % 3 != 1) * .8, .6)
    if lying is None:
        s.cyl('y', (x, z), r, y, y + h, 'zinc', sides=6, on=side, caps=(False, True), cap=lambda p: p.lift(-(p.disc(p.w / 2, p.h / 2, p.w * .4) - p.disc(p.w / 2, p.h / 2, p.w * .3)) * .12))
    else:
        with s.turned(('y', lying, (0, 0, 0)), move=(x, y + r * .87, z)):
            s.cyl('x', (0, 0), r, -h / 2, h / 2, 'zinc', sides=6, on=side)


def noodles(s: Solid, at, colour: str = 'red', lying: float | None = None) -> None:
    """A noodle cup, wider at its lid."""
    x, y, z = at

    def side(p):
        patch(p, -1, p.h * .2, p.around + 1, p.h * .8, colour, 0, .5)
        p.lay(tone('cream'), p.box(-1, p.h * .42, p.around + 1, p.h * .58, .3) * (int(p.left / p.w) % 3 != 1) * .8, .6)
    if lying is None:
        s.cyl('y', (x, z), .85, y, y + 2.4, 'plastic:cream', sides=6, r2=1.25, on=side, caps=(False, True))
    else:
        with s.turned(('y', lying, (0, 0, 0)), move=(x, y + 1.0, z)):
            s.cyl('x', (0, 0), .85, -1.2, 1.2, 'plastic:cream', sides=6, r2=1.2, on=side)


def packet(s: Solid, at, colour: str = 'orange', size=(3, 3.8), turn: float = 0, flat: bool = True, lean: float = 12) -> None:
    """A bag of crisps: flat on its back, or leaning."""
    x, y, z = at
    w, h = size

    def front(p):
        p.lift((p.cloud(3, 'crease', octaves=2) - .5) * .12)
        p.lay(tone('cream'), p.disc(p.w / 2, p.h * .42, p.w * .26, .6) * .75, .6)
        p.lay(tone('cream'), p.box(p.w * .2, p.h * .72, p.w * .8, p.h * .8, .3) * .7, .6)
    c, e = f'plastic:{colour}', .55
    with s.turned(*([] if flat else [('x', 90 - lean, (0, 0, 0))]), ('y', turn, (0, 0, 0)), move=(x, y + (0 if flat else h / 2), z)):
        s.box((-w / 2, 0, -h / 2 + e), (w / 2, .8, h / 2 - e), c, on={'up': front}, skip=('down',), loose=True)
        for a in (-1, 1):
            q = [(-w / 2, .4, a * h / 2), (-w / 2, .4, a * (h / 2 - e)), (w / 2, .4, a * (h / 2 - e)), (w / 2, .4, a * h / 2)]
            s.quad(q if a < 0 else [q[1], q[0], q[3], q[2]], c, on=lambda p: p.lift(p.every(2, .8, 'x') * .12 - .05), both=not flat)


def bottle(s: Solid, at, colour: str = 'green', h: float = 5, r: float = .8, lying: float | None = None, label_: str = 'white') -> None:
    x, y, z = at

    def side(p):
        patch(p, -1, p.h * .3, p.around + 1, p.h * .72, label_, 0, .5)
        p.lift(p.every(p.w, .6, 'x', .8) * .1)
    m = f'plastic:{colour}'
    with s.turned(*([] if lying is None else [('z', 90, (0, 0, 0)), ('y', lying, (0, 0, 0))]), move=(x, y + (0 if lying is None else r * .87), z)):
        s.cyl('y', (0, 0), r, 0, h * .62, m, sides=6, on=side, caps=(lying is not None, False))
        s.cyl('y', (0, 0), r, h * .62, h * .84, m, sides=6, r2=r * .42, caps=(False, False))
        s.cyl('y', (0, 0), r * .48, h * .84, h, 'plastic:cream', sides=5, caps=(False, True))


def tray(s: Solid, at, size=(6, 1.6, 4), turn: float = 0, colour: str = 'red') -> None:
    """A torn display tray: a low open carton."""
    x, y, z = at
    w, h, d = size
    ink = lambda p: patch(p, 0, p.h * .25, p.w, p.h, colour, .2, .5)
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-w / 2, 0, -d / 2), (w / 2, .3, d / 2), 'card', only=('up',), loose=True)
        s.quad([(w / 2, h, -d / 2), (w / 2, 0, -d / 2), (-w / 2, 0, -d / 2), (-w / 2, h * .8, -d / 2)], 'card', on=ink, both=True)
        s.quad([(-w / 2, h * 1.6, d / 2), (-w / 2, 0, d / 2), (w / 2, 0, d / 2), (w / 2, h * 1.6, d / 2)], 'card', both=True)
        s.quad([(-w / 2, h * .8, -d / 2), (-w / 2, 0, -d / 2), (-w / 2, 0, d / 2), (-w / 2, h * 1.6, d / 2)], 'card', both=True)
        s.quad([(w / 2, h * 1.6, d / 2), (w / 2, 0, d / 2), (w / 2, 0, -d / 2), (w / 2, h, -d / 2)], 'card', both=True)


# --- Shelves -------------------------------------------------------------------------------------------------------


def _gondola(name: str, upper: bool = True, shadows=((), ()), seed: int = 0, lost: float = .4) -> Solid:
    """A supermarket's shelf: a sheet back on slotted posts, the bottom board on a plinth, one more half way up; three
    boards to a block and a half. {@code upper}: the board half way up is still on its brackets."""
    s = Solid(name, along='xy', dirt=.8, ground=False)

    def front(p):                                                       # sheets pressed with a row of holes, one over the other
        p.lift(-p.every(4, 1, 'x', 2.5, .1) * p.every(4, 1, 'y', 1.5, .1) * .1)
        seam(p, -9, 15.6, p.w + 9, 15.6, .8, .1)
        m = p.cloud(26, 'where goods rubbed', seed, octaves=2)
        p.lay(GRIME, step(m, .62, .95) * .2 * step(p.y % 16, 3, 13), .7)
        if seed % 3 == 1: weep(p, (6 + seed % 19,), 16, (6, 13), (1, 2.6), GRIME, .32)

    def back(p):
        for y in (.5, 16): seam(p, 0, y, p.w, y, .8, .12)
        dent(p, 21, 23, 5, .05)
    run(s, (0, 0, 14.2), (16, 16, 15), {'north': CREAM, 'all': SHEET}, {'north': front, 'south': back}, skip=('up', 'down'), end=.05)
    with s.only(up=False):
        run(s, (0, 14.9, 12.9), (16, 16, 15.8), RED, skip=('down',))
    with s.only(down=False):
        run(s, (0, 0, 3), (16, 1.3, 14.2), 'enamel:#4a4c49', {'north': lambda p: (seam(p, 0, .6, p.w, .6), dent(p, 11, 1.4, 3))}, skip=('up',))
        run(s, (0, 1.3, 1.5), (16, 2, 14.2), SHEET, {'up': lambda p: dust(p, *shadows[0])})
        run(s, (0, .7, 1), (16, 2.6, 1.5), LIP, {'north': rail(seed + 1, lost)})
    with s.only(down=True):
        run(s, (0, 1.3, 4), (16, 2, 14.2), SHEET, {'up': lambda p: dust(p, *shadows[0])})
        run(s, (0, .7, 3.5), (16, 2.6, 4), LIP, {'north': rail(seed + 1, lost)})
    if upper:
        run(s, (0, 9.3, 4), (16, 10, 14.2), SHEET, {'up': lambda p: dust(p, *shadows[1])})
        run(s, (0, 8.7, 3.5), (16, 10.6, 4), LIP, {'north': rail(seed + 2, lost)})

    def post(x):
        s.box((x, 0, 13.2), (x + 1.5, 16, 14.2), SHEET, {'north': lambda p: slots(p, 1.5), 'side': lambda p: None}, skip=('up', 'down', 'south'))
        s.box((x, 0, 15), (x + 1.5, 16, 15.5), SHEET, skip=('up', 'down', 'north'))
        for y in ((1.3, 9.3) if upper else (1.3,)):
            a = x + .2
            s.quad([(a, y, 13.2), (a, y - 2.6 if y > 2 else 0, 13.2), (a, y - .7, 6), (a, y, 6)], SHEET, both=True)
    with s.only(west=False): post(.05)
    with every_other(s): post(0)
    with s.only(east=False): post(14.45)
    return s


def _market_empty(n: int) -> Solid:
    name = f'supermarket_shelf_empty{n}'
    if n == 0:                                                          # a crushed carton, a packet, a lone tin
        s = _gondola(name, True, (((3, 6, 11, 16), (20, 9, 27, 15)), ((2, 5, 9, 12), (13, 6, 17, 12), (23, 4, 29, 13))), 3)
        carton(s, (5, 2, 9), (6, 4.2, 5), 14, 'brown', open_=True, crushed=1)
        packet(s, (11.6, 2, 7.2), '#a8743c', turn=35)
        tin(s, (12.4, 10, 8), '#8a4038')
        tin(s, (3.4, 10, 11), '#4f6e5a', lying=30)
    elif n == 1:                                                        # the board has come off its left hooks
        s = _gondola(name, False, (((4, 8, 12, 17), (18, 5, 25, 12)), ()), 11, .55)
        with s.turned(('z', 24, (15.6, 9.4, 0)), ('x', -5, (0, 9.4, 14))):
            s.box((.2, 9.3, 4), (15.6, 10, 14), SHEET, {'up': lambda p: dust(p, (17, 6, 24, 13), much=.4)})
            s.box((3.4, 8.7, 3.5), (15.6, 10.6, 4), LIP, {'north': rail(5, .5)})
            packet(s, (4.4, 10, 9), '#7d8f55', turn=70)
        noodles(s, (12.7, 2, 8.4), '#9a4a3c')
        tin(s, (10.2, 2, 6), '#b08a44', lying=-50)
        s.quad([(.4, 3.4, 3), (.4, 1.2, 3), (3.2, .9, 2.4), (3.4, 3.1, 2.6)], LIP, rail(8), both=True)
    elif n == 2:                                                        # stripped: tags, dust, a sheet of card
        s = _gondola(name, True, (((2, 5, 7, 12), (9, 5, 14, 12), (17, 5, 22, 12), (24, 6, 29, 13)), ((3, 4, 12, 13), (17, 5, 22, 12))), 19, .25)
        s.quad([(3.2, 2.1, 12.2), (2.2, 2.4, 5.4), (8.4, 2.15, 4.6), (9.6, 2.8, 11.4)], 'card', lambda p: (weep(p, (4, 9), 0, (3, 6), colour=GRIME), patch(p, 2, 3, 8, 7, 'blue', .3, .5)), both=True)
        noodles(s, (13.4, 10, 9.4), '#55707a', lying=65)
    elif n == 4:                                                        # nothing at all
        s = _gondola(name, True, (((5, 4, 11, 10), (12, 4, 18, 10), (22, 9, 28, 15)), ((2, 3, 8, 9), (9, 3, 15, 9), (16, 4, 22, 9))), 37, .5)
    elif n == 5:                                                        # the board taken down and left on the one below
        s = _gondola(name, False, (((2, 5, 9, 12),), ()), 43, .5)
        with s.turned(('y', 9, (8, 0, 9)), ('x', -4, (8, 2, 13))):
            s.box((.8, 2.6, 5), (15.2, 3.3, 13), SHEET, {'up': lambda p: dust(p, (12, 4, 19, 10), much=.45)})
            s.box((.8, 2, 4.5), (15.2, 3.9, 5), LIP, {'north': rail(44, .5)})
    else:                                                               # display trays, a bottle, bags slid to the front
        s = _gondola(name, True, (((2, 4, 14, 13), (20, 7, 26, 13)), ((2, 6, 8, 13), (18, 4, 30, 13))), 29)
        tray(s, (11.2, 10, 9.4), (7, 1.7, 4.6), -8, '#8d4a3c')
        noodles(s, (10, 10.3, 9.2), '#a4483a')
        bottle(s, (4.2, 2, 8.6), '#5f7a62', 5.4, .95, label_='#b9b39c')
        packet(s, (12, 2, 9.8), '#8e4a3e', turn=-20)
        packet(s, (9.4, 2.1, 6.4), '#6f8a8d', (2.6, 3.4), 55)
    return s


def ware(s: Solid, x0: float, x1: float, y: float, z0: float, z1: float, h: float, n: int, colours, seed: int = 0) -> None:
    """A row of boxed goods, front to the shelf's edge: one box painted as {@code n} packs."""
    def front(p):
        w = p.w / n
        for i in range(n):
            c = colours[(i * 2 + seed) % len(colours)]
            patch(p, i * w + .3, .4, (i + 1) * w - .3, p.h, c, 0, .5)
            p.lay(tone('cream'), p.box(i * w + 1, p.h * .22, (i + 1) * w - 1, p.h * .4, .3) * .85, .65)
            p.lay(tone('dark'), p.box(i * w + 1.2, p.h * .27, (i + 1) * w - 1.8, p.h * .33, .3) * .6, .4)
            p.lay(tone(('cream', 'yellow', 'orange')[(i + seed) % 3]), p.disc(i * w + w / 2, p.h * .68, min(w, p.h) * .22) * .75, .6)
            if i: p.lift(-p.box(i * w - .4, 0, i * w + .4, p.h, .2) * .2)
    end = lambda p: patch(p, 0, .4, p.w, p.h, colours[seed % len(colours)], 0, .42)

    def top(p):
        w = p.w / n
        for i in range(1, n): p.lift(-p.box(i * w - .4, 0, i * w + .4, p.h, .2) * .16)
        for i in range(n): patch(p, i * w + .5, .5, (i + 1) * w - .5, p.h, colours[(i * 2 + seed) % len(colours)], 0, .55)
    s.box((x0, y, z0), (x1, y + h, z1), 'card', on={'north': front, 'south': front, 'west': end, 'east': end, 'up': top}, skip=('down',), loose=True)


def _market_full() -> Solid:
    s = _gondola('supermarket_shelf_stocked', True, (((14, 4, 30, 12),), ((2, 4, 13, 12),)), 41, .12)
    ware(s, 1.8, 7.4, 2, 4.4, 12, 5.4, 3, ('#9a4a3c', '#b8994e', '#5d7a66'))
    noodles(s, (9.2, 2, 5), '#a8483a'), noodles(s, (11.9, 2, 5), '#b8944a'), noodles(s, (14.5, 2, 5.2), '#a8483a')
    noodles(s, (10.5, 2, 8), '#b8944a'), noodles(s, (13.3, 2, 8), '#54707c')
    for x, z, c in ((1.9, 5.6, '#7a8b52'), (4.2, 5.6, '#7a8b52'), (3.1, 8, '#a5673c')): tin(s, (x + .4, 10, z), c, 1.1, 2.9)
    tin(s, (3.6, 12.9, 6.6), '#a5673c', 1.1, 2.9)
    ware(s, 8.2, 11.4, 10, 5.4, 12.4, 4.6, 2, ('#4f6d7e', '#b0a27a'), 1)
    ware(s, 12, 14.6, 10, 5, 12, 3.5, 1, ('#8c5a3a', '#b8994e'))
    packet(s, (9.6, 14.6, 8.2), '#a8743c', turn=12)
    return s


def _market_left() -> Solid:
    """What nobody wanted: cartons at the back, a tray of tins, washing powder."""
    s = _gondola('supermarket_shelf_stocked_b', True, (((3, 4, 11, 12),), ((18, 4, 30, 12),)), 58, .2)
    carton(s, (11.6, 2, 10), (6, 5, 5), -4, '#4f6d7e'), carton(s, (4.4, 2, 9.4), (5, 3.6, 5.4), 7, '#8d4a3c', open_=True)
    bottle(s, (7.9, 2, 6), '#5f7a62', 5.2, .95, label_='#b9b39c'), bottle(s, (12.4, 2, 5), '#7a5a3c', 4.6, .85, lying=12)
    tray(s, (11, 10, 8.6), (7, 1.6, 5), 3, '#5d7a66')
    for x, z, c in ((8.8, 7.4, '#8a4038'), (11, 7.4, '#8a4038'), (13.2, 9.8, '#b08a44'), (11, 9.8, '#8a4038')): tin(s, (x, 10.3, z), c, 1, 2.6)
    ware(s, 1.8, 6.4, 10, 5, 9.4, 4.8, 2, ('#4f6d7e', '#8f9b94', '#5d7a66'), 2)
    return s


def _market_down(n: int = 0) -> Solid:
    """The whole bay has come down on its plinth."""
    s = Solid('supermarket_shelf_collapsed' + ('_b' if n else ''), along='x')

    def torn(p):
        seam(p, 0, 7, p.w, 7, .7, .1)
        line = 3.2 + 2.4 * np.abs(((p.x / 8) % 2) - 1) + (p.cloud(5, 'tear', octaves=3) - .5) * 3
        p.cut(p.y < line)
        p.lay(RUST, step(p.y - line, 2.2, 0) * .6, .5)
    run(s, (0, 0, 14.2), (16, 8, 15), {'north': CREAM, 'all': SHEET}, {'north': torn}, skip=('up', 'down', 'south'), hollow=True, end=.15)
    s.quad([(0, 8, 15), (0, 0, 15), (16, 0, 15), (16, 8, 15)], SHEET, torn, both=True)       # torn lower in front than behind: one sees its inner side
    s.box((0, 4.2, 14.2 + .05), (16, 4.4, 15 - .05), SHEET, only=('up',), hollow=True, keep=True)        # and no slot between the two
    run(s, (0, 0, 3), (16, 1.3, 14.2), 'enamel:#4a4c49', skip=('up',))
    run(s, (0, 1.3, 1.5), (16, 2, 14.2), SHEET, {'up': dust})
    run(s, (0, .7, 1), (16, 2.6, 1.5), LIP, {'north': rail(3, .6)})
    for x, h, side in ((.05, 7.6, 'west'), (14.45, 5.6, 'east')):
        with s.only(**{side: False}):
            s.box((x, 0, 13.2), (x + 1.5, h, 15.5), SHEET, {'north': lambda p: slots(p, 1.5)}, skip=('down',))
    if n:                                                               # both boards slid off to the front, one leans in the corner
        with s.turned(('x', -31, (0, 2, 13)), ('y', 5, (8, 0, 8)), move=(0, 4.6, 0)):
            s.box((.6, 2, 3), (15.2, 2.7, 13), SHEET, {'up': lambda p: dust(p, (3, 5, 11, 12), (17, 4, 25, 11), much=.4)})
            s.box((.6, 1.4, 2.5), (15.2, 3.3, 3), LIP, {'north': rail(16, .5)})
        with s.turned(('z', 71, (0, 0, 0)), ('y', -14, (0, 0, 0)), move=(13.6, 1.8, 6.4)):
            s.box((0, 0, 0), (12.4, .6, 6.6), SHEET, {'up': lambda p: dust(p, much=.3)})
        noodles(s, (4.2, 2, 3.6), '#9a4a3c', lying=-20), noodles(s, (6.6, 0, .6), '#b8944a', lying=50)
        carton(s, (9.2, 2, 4.4), (5, 2.2, 3.6), -14, '#4f6d7e', crushed=1)
        return s
    with s.turned(('z', -19, (0, 2, 0)), ('y', 7, (8, 0, 8)), move=(-.3, 5.2, .6)):
        s.box((.8, 2, 3), (15.4, 2.7, 12.6), SHEET, {'up': lambda p: dust(p, (6, 4, 13, 12), much=.4)})
        s.box((.8, 1.4, 2.5), (15.4, 3.3, 3), LIP, {'north': rail(6, .5)})
    with s.turned(('x', -38, (0, 2, 2)), ('y', -9, (8, 0, 8)), move=(.6, .1, 1)):
        s.box((1.4, 2, 2), (15.2, 2.6, 10.6), SHEET, {'up': lambda p: dust(p, much=.3)})
    carton(s, (12.4, 2, 5), (4.6, 3.2, 4), 24, 'brown', crushed=1)
    tin(s, (3, 2, 3.6), '#8a4038', lying=20)
    packet(s, (7, 2, 3.4), '#7d8f55', turn=-30)
    return s


@makes('supermarket_shelf')
def supermarket_shelf(k):
    looks(k, 'supermarket_shelf', {'condition=empty': [*map(_market_empty, range(4)), (_market_empty(4), 3), _market_empty(5)], 'condition=stocked': [_market_full(), _market_left()], 'condition=collapsed': [_market_down(), _market_down(1)]}, item='condition=stocked')


# A home centre's rack: slotted uprights before and behind, orange beams, two boards laid across, open to the other side.
SLATE, ORANGE = 'paint:#5b686c', 'paint:#a0663a'


def _rack(name: str, seed: int, upper=(True, True), shadows=((), ()), spill=None) -> Solid:
    """{@code upper}: whether the front and the back board of the upper level still lie there."""
    s = Solid(name, along='xy', dirt=.85, ground=False)

    def upright(p):
        slots(p, 1.4, 0, 4)
        weep(p, (1.4,), 6, (6, 14), strength=.4)

    def beam(n):
        def fn(p):
            p.lift(p.box(0, p.h - .9, p.w, p.h, .3) * -.1)
            for x in (1.5, p.w - 1.5): bolt(p, x, p.h / 2, .8)
            r = p.rng('card', seed, n)
            x = 5 + r.random() * 12
            patch(p, x, .3, x + 5.5, p.h - .3, 'white', .1, .7)
            p.lay(tone('dark'), p.box(x + .8, .3, x + 3, p.h - .8, .1) * p.every(1.1, .5, 'x', x) * .8, .3)
            if n: weep(p, (3, 26), 0, (2, 4), strength=.5)
        return fn
    for n, y in enumerate((1.4, 9.4)):
        for z0, z1 in ((1, 1.8), (14.2, 15)):
            run(s, (0, y, z0), (16, y + 1.5, z1), ORANGE, {'north' if z0 == 1 else 'south': beam(n)})
        for m, (z0, z1) in enumerate(((1.8, 7.8), (8.2, 14.2))):
            if n and not upper[m]: continue
            def up(p, n=n, m=m):
                dust(p, *shadows[n][m:m + 1], much=.42)
                if spill and spill[0] == (n, m): spill[1](p)
            run(s, (0, y + .5, z0), (16, y + 1.1, z1), 'ply', {'up': up})

    def post(x):
        for z in (.8, 13.9):
            s.box((x, 0, z), (x + 1.4, 16, z + 1.3), SLATE, upright, skip=('up', 'down'))
        with s.only(down=False):
            for z in (.5, 13.6): s.box((x - .1, 0, z), (x + 1.7, .4, z + 1.9), 'steel', skip=('down',))
        with s.only(up=False):
            for z in (.7, 13.8): s.box((x - .1, 15.6, z), (x + 1.5, 16, z + 1.5), 'plastic:dark', skip=('down',))
    with s.only(west=False): post(.15)
    with every_other(s): post(.15)
    with s.only(east=False): post(14.4)
    for odd in (0, 1):                                                  # the straps that keep it from leaning, crossed over two blocks
        with s.only(every=('x', 2, odd)):
            for n, y in enumerate((14.6, 1)):
                a, b = (y, 7.8) if not odd else (7.8, 15.6 - y)
                z = 15.32 + (n + odd) % 2 * .14
                s.quad([(0, a + .4, z), (0, a - .4, z), (16, b - .4, z), (16, b + .4, z)], 'zinc', both=True)
    return s


def pot(s: Solid, at, colour: str = 'white', r: float = 1.9, h: float = 3.8, lid: bool = True, lying: float | None = None) -> None:
    """A tin of paint: dribbles over its label, a wire handle."""
    x, y, z = at

    def side(p):
        patch(p, -1, p.h * .3, p.around + 1, p.h * .8, '#a9a592', .1, .6)
        patch(p, -1, p.h * .36, p.around + 1, p.h * .56, colour, .1, .5)
        p.lay(tone(colour), p.runs('dribble', xs=[p.w * .4, p.w * 2.3, p.w * 4.6], top=0, length=(3, 7), width=(1, 2)) if not p.left else 0, .6)
        p.lift(-p.every(p.h * .5, .6, 'y', .8) * .1)

    def top(p):
        c = p.w / 2
        if lid:
            p.lift(-(p.disc(c, c, c * .82) - p.disc(c, c, c * .68)) * .14)
        else:
            p.lay('#1f2223', p.disc(c, c, c * .82)), p.lay(tone(colour), p.disc(c + .4, c + .6, c * .7) * .8, .4)
    with s.turned(*([] if lying is None else [('z', 90, (0, 0, 0)), ('y', lying, (0, 0, 0))]), move=(x + (0 if lying is None else h / 2), y + (0 if lying is None else r * .92), z)):
        s.cyl('y', (0, 0), r, 0, h, 'zinc', sides=8, on=side, cap=top, caps=(lying is not None, True))
        if lying is None:
            s.tube([(-r, h * .8, 0), (-r * .7, h * .35, -r * 1.06), (r * .7, h * .35, -r * 1.06), (r, h * .8, 0)], .12, 'steel', sides=3, ends=False)


def _hard_empty(n: int) -> Solid:
    name = f'hardware_shelf_empty{n}'
    if n == 0:
        s = _rack(name, 2, shadows=(((4, 2, 12, 9), (16, 2, 27, 10)), ((3, 2, 9, 9), (18, 3, 28, 11))), spill=((0, 0), lambda p: p.lay(tone('#8f8d7e'), p.disc(22, 6, 4.5, 2) * .8, .6)))
        pot(s, (11.6, 2.5, 5.2), '#5d7f83', lid=False)
        carton(s, (4.4, 10.5, 10.6), (4, 2.6, 3.4), -12, '#a0663a', open_=True)
    elif n == 1:                                                        # a board gone, a length of pipe through the gap
        s = _rack(name, 7, (True, False), (((14, 3, 24, 10), (4, 2, 15, 9)), ((5, 2, 13, 9), ())))
        with s.turned(('z', 21, (0, 0, 0)), ('y', 12, (0, 0, 0)), move=(1.8, 3.2, 11.6)):
            s.cyl('x', (0, 0), .7, 0, 15, 'plastic:grey', sides=6, cap=lambda p: p.lay('#1f2223', p.disc(p.w / 2, p.h / 2, p.w * .3)))
        with s.turned(('y', -8, (0, 0, 0)), move=(9, 2.5, 5)):
            s.box((-5, 0, -.9), (4.6, 1.2, .9), 'timber:#8d7a5c', skip=('down',), loose=True)
    elif n == 2:                                                        # bare: dust, a torn price card, a few screws
        s = _rack(name, 13, shadows=(((3, 2, 9, 10), (12, 3, 20, 10)), ((12, 2, 20, 9), (3, 2, 13, 9))), spill=((1, 0), lambda p: [scratch(p, x, y, x + 1.6 * math.cos(a), y + 1.6 * math.sin(a), '#8f9491', .7) for x, y, a in ((7, 5, .4), (9.4, 7, 2), (10.6, 4.4, 1.2), (12, 8, .1), (6, 8, 2.6), (13.6, 5.6, .9))]))
        carton(s, (11.4, 2.5, 10.4), (6.4, 1.6, 4.6), 9, open_=False, crushed=1)
        s.quad([(3, 9.6, .7), (3.2, 6.9, .5), (6.4, 7.1, .5), (6.2, 9.8, .7)], 'paper', lambda p: label(p, .3, .3, p.w - .3, p.h - .3, 'white', 'dark', 2, 'red'), both=True)
    elif n == 4:                                                        # nothing at all
        s = _rack(name, 33, shadows=(((5, 2, 14, 9), (17, 2, 26, 10)), ((18, 2, 27, 9), (6, 3, 14, 10))))
    else:                                                               # a split sack of plaster, a pot on its side
        s = _rack(name, 21, shadows=(((22, 2, 30, 9), (20, 2, 29, 9)), ((3, 2, 10, 9), (12, 2, 24, 9))), spill=((0, 0), lambda p: p.lay('#b5b0a0', step(np.hypot((p.x - 12) / 11, (p.y - 5) / 6) + (p.cloud(5, 'powder', octaves=3) - .5) * .6, 1, .7) * .85)))
        with s.turned(('y', 11, (0, 0, 0)), move=(5.6, 2.5, 7.6)):
            s.box((-3.8, 0, -2.6), (3.8, 1.9, 2.6), 'sack', {'up': lambda p: (patch(p, 3, 2, p.w - 3, p.h - 2, '#8c5b44', .25, .45), p.lay(tone('cream'), p.box(4, 4, p.w - 5, 5.6, .3) * .7, .6))}, skip=('down',), loose=True)
            s.box((-3, 1.9, -2), (3.2, 2.5, 2.1), 'sack', skip=('down',), loose=True)
        pot(s, (10, 10.5, 5.4), '#a8a28c', 1.7, 3.4, lying=24)
        s.tube([(3, 10.7, 12), (5, 10.8, 10.4), (7.6, 10.8, 11), (7, 10.8, 12.8), (4.4, 10.9, 12.9), (3.6, 11.2, 11), (5.8, 11.2, 9.8), (9.6, 10.8, 9.6)], .3, 'rubber', sides=3, ends=False)
    return s


def _hard_full() -> Solid:
    s = _rack('hardware_shelf_stocked', 31)
    pot(s, (3.6, 2.5, 4.6), '#5d7f83'), pot(s, (8, 2.5, 4.8), '#96503f'), pot(s, (5.8, 6.3, 4.8), '#a08a52', 1.7, 3)
    ware(s, 10.8, 14.6, 2.5, 3, 7.4, 5, 2, ('#a0663a', '#5b686c'), 1)
    with s.turned(('y', 4, (0, 0, 0)), move=(6, 2.5, 11)):
        s.box((-4.6, 0, -2.6), (4.6, 2, 2.6), 'sack', {'up': lambda p: patch(p, 3, 2, p.w - 3, p.h - 2, '#8c5b44', .15, .45), 'south': lambda p: patch(p, 3, 1, p.w - 3, p.h, '#8c5b44', .15, .45)}, skip=('down',), loose=True)
        s.box((-4.2, 2, -2.4), (4.7, 3.8, 2.6), 'sack', {'up': lambda p: patch(p, 3, 2, p.w - 3, p.h - 2, '#8c5b44', .15, .45), 'south': lambda p: patch(p, 3, 1, p.w - 3, p.h, '#8c5b44', .15, .45)}, skip=('down',), loose=True)
    # screws by the box, a red tool case, a bundle of pipe behind
    for i, (x, c) in enumerate(((2.8, '#a0663a'), (5.4, '#47677c'), (8, '#a0663a'))):
        ware(s, x - .9, x + 1.4, 10.5, 3, 5.6, 1.7, 1, (c,), i)
    ware(s, 3, 6.4, 12.2, 3.2, 5.4, 1.6, 1, ('#5d7f63',), 2)
    s.box((10.2, 10.5, 3), (15, 13.2, 6), 'paint:red', {'north': lambda p: (seam(p, 0, 2.4, p.w, 2.4), panel(p, 2, 1.6, 3.4, 3.6, 'silver', .1), panel(p, 6.2, 1.6, 7.6, 3.6, 'silver', .1))}, skip=('down',), loose=True)
    s.tube([(11.4, 13.2, 4.5), (11.4, 14.2, 4.5), (13.8, 14.2, 4.5), (13.8, 13.2, 4.5)], .3, 'steel', ends=False)
    for y, z in ((11.2, 10), (11.2, 11.5), (12.5, 10.8)):
        s.cyl('x', (y, z), .7, .4, 15.4, 'plastic:grey', sides=6, cap=lambda p: p.lay('#1f2223', p.disc(p.w / 2, p.h / 2, p.w * .3)))
    return s


def _hard_down() -> Solid:
    s = Solid('hardware_shelf_collapsed', along='x')
    up = lambda p: slots(p, 1.4, 0, 4)
    for x, side in ((.05, 'west'), (14.55, 'east')):
        with s.only(**{side: False}):
            for z, h in ((.8, 5 if x < 1 else 7.8), (13.9, 7.4)):
                s.box((x, 0, z), (x + 1.4, h, z + 1.3), SLATE, up, skip=('down',))
    run(s, (0, .2, 14.2), (16, 1.7, 15), ORANGE)
    with s.turned(('z', -20, (0, 0, 0)), ('y', 3, (0, 0, 0)), move=(.4, 6.4, 1.2)):
        s.box((0, 0, 0), (16, 1.5, .8), ORANGE, {'north': lambda p: (bolts(p, 1.4), patch(p, 9, .4, 14, 2.6, 'white', .1, .7))})
    with s.turned(('z', -17, (0, 0, 0)), move=(.6, 5.7, 2)):
        s.box((0, 0, 0), (15.6, .6, 5.8), 'ply', {'up': lambda p: dust(p, (5, 2, 14, 9), much=.35)})
    with s.turned(('x', 24, (0, 0, 0)), ('y', -6, (0, 0, 0)), move=(.6, 5.4, 8.6)):
        s.box((.4, 0, 0), (15.6, .6, 5.8), 'ply', {'up': lambda p: dust(p, much=.35)})
    pot(s, (11.6, 0, 3), '#5d7f83', lying=-30, lid=False)
    carton(s, (4, 0, 4.4), (5, 3, 4), 16, '#a0663a', crushed=1)
    s.box((8, 0, 11), (13, .5, 13), 'timber:#8d7a5c', skip=('down',))
    return s


@makes('hardware_shelf')
def hardware_shelf(k):
    looks(k, 'hardware_shelf', {'condition=empty': [*map(_hard_empty, range(4)), (_hard_empty(4), 3)], 'condition=stocked': _hard_full(), 'condition=collapsed': _hard_down()}, item='condition=stocked')


# An electrical shop's: a grooved wall with hooks in it over locked cabinets, one deep shelf to a block.
NIGHT, LAMINATE = 'plastic:#4a5559', 'plastic:#b4b2a6'


def monitor(s: Solid, at, size=(9, 6), turn: float = 0, cracked: bool = True, lit: str | None = None, stand: bool = True, tip: float = 0) -> None:
    """A flat screen, its glass to the north."""
    x, y, z = at
    w, h = size
    b = 1.6 if stand else 0

    def glass(p):
        screen(p, 1, 1, p.w - 1, p.h - 1.6, '#1e2729', lit)
        if cracked:
            cx, cy = p.w * .36, p.h * .42
            for a, n in ((.35, .8), (1.9, .5), (2.8, .36), (4.3, .4), (5.5, .55)):
                scratch(p, cx, cy, cx + math.cos(a) * p.w * n * .7, cy + math.sin(a) * p.h * n, '#8ea0a0', .4, .5)
            p.lay('#0d1213', p.disc(cx, cy, 1, .8) * .8)
        p.lay('#8f9a94', p.box(p.w / 2 - 1, p.h - 1.1, p.w / 2 + 1, p.h - .6, .2) * .8)
    with s.turned(('x', tip, (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-w / 2, b, -.5), (w / 2, b + h, .4), 'plastic:#35393a', {'north': glass}, loose=True)
        s.box((-w * .32, b + h * .2, .4), (w * .32, b + h * .8, 1.1), 'plastic:#35393a', {'south': lambda p: (vent(p, 1, 1, p.w - 1, p.h * .5, 2), label(p, p.w * .55, p.h * .6, p.w - 1, p.h - 1, 'white', 'dark', 2))}, skip=('north',), loose=True)
        if stand:
            s.box((-.8, .3, 0), (.8, b + 1.4, .9), 'plastic:dark', skip=('up', 'down'), loose=True)
            s.box((-2.6, 0, -1.4), (2.6, .4, 1.6), 'plastic:#35393a', skip=('down',), loose=True)


def blister(s: Solid, at, size=(2.4, 3.6), colour: str = '#55707a', turn: float = 0) -> None:
    """Something small in a plastic shell on a card, hung by its hole."""
    x, y, z = at
    w, h = size

    def face(p):
        patch(p, 0, 0, p.w, p.h * .34, colour, 0, .5)
        panel(p, p.w * .2, p.h * .42, p.w * .8, p.h * .9, '#2f3638', .12, t=.5)
        p.lay(tone('cream'), p.box(1, p.h * .16, p.w - 1.4, p.h * .24, .2) * .8, .6)
        p.cut(p.box(p.w / 2 - .7, .4, p.w / 2 + .7, 1.2, .1))
    with s.turned(('z', turn, (0, 0, 0)), move=(x, y, z)):
        s.quad([(w / 2, 0, 0), (w / 2, -h, 0), (-w / 2, -h, 0), (-w / 2, 0, 0)], 'paper', on=face, both=True)


def hook(s: Solid, x: float, y: float, long: float = 4, droop: float = 0) -> None:
    s.tube([(x, y, 13.7), (x, y - .15 - droop, 13.7 - long), (x, y + .7 - droop, 13.3 - long)], .15, 'steel', sides=3, ends=False)


def _slatwall(name: str, seed: int = 0, shadows=(), ajar: bool = False) -> Solid:
    s = Solid(name, along='xy', dirt=.85, ground=False)

    def slats(p):
        p.lift(-p.every(4, .9, 'y', 2) * .13), p.lift(p.every(4, .7, 'y', 2.8) * .07)

    def back(p):
        seam(p, 16, 0, 16, p.h, .7, .1)
        weep(p, (10, 25), 0, (8, 20), (2, 4), GRIME, .3)
    run(s, (0, 0, 13.7), (16, 16, 14.6), {'north': NIGHT, 'all': 'timber_up:#8b8270'}, {'north': slats, 'south': back}, skip=('up', 'down'), end=.3)

    def doors(p):
        seam(p, 16, .5, 16, p.h, .8, .2), seam(p, 0, 1, p.w, 1, .6, .1)
        for x in (12.6, 18): panel(p, x, 3, x + 1.4, 4.6, 'silver', .1)
        dent(p, 24, 6, 4, .06)
    with s.only(down=False):
        run(s, (0, 0, 3.6), (16, .9, 13.7), 'plastic:dark', skip=('up',))
        run(s, (0, .9, 2.8), (16, 5, 13.7), LAMINATE, {'north': doors}, skip=('up',))
        run(s, (0, 5, 2.2), (16, 5.7, 13.7), LAMINATE, {'up': lambda p: dust(p, *shadows), 'north': rail(seed, .6)})
        if ajar:
            with s.turned(('y', -28, (.4, 0, 2.8))):
                s.box((.4, 1.1, 2.2), (7.8, 4.9, 2.7), LAMINATE, {'north': lambda p: panel(p, 2, 2, 3.4, 3.6, 'silver', .1)})
    with s.only(down=True):
        run(s, (0, 5, 4.4), (16, 5.7, 13.7), LAMINATE, {'up': lambda p: dust(p, *shadows), 'north': rail(seed, .6)})
    with s.only(up=False):
        s.box((0, 15.9, 13.65), (16, 16, 14.6), 'timber_up:#8b8270', only=('up',))        # the back's own edge, behind it
        run(s, (0, 12.6, 11.4), (16, 16, 13.6), 'enamel:#50697a', {'north': lambda p: band(p, p.h - 1, p.h, '#b3a06a', .3)})
        with s.only(every=('x', 3)):
            s.quad([(15.6, 15.9, 11.28), (15.6, 13.1, 11.28), (.4, 13.1, 11.28), (.4, 15.9, 11.28)], 'enamel:#50697a', on=lambda p: text(p, '家電・パソコン', p.w / 2, .2, 10.6, 'cream', anchor='middle', squeeze=.8, worn=.1), detail=2)

    def post(x):
        s.box((x, 0, 13), (x + .9, 16, 15.1), 'zinc', {'north': lambda p: slots(p, .9, 0, 3)}, skip=('up', 'down'))
    with s.only(west=False): post(.05)
    with every_other(s): post(.05)
    with s.only(east=False): post(15.05)
    return s


def _tether(s: Solid, x: float, z: float, bend: float = 1) -> None:
    """The wire a demonstration model was locked to, cut."""
    s.cyl('y', (x, z), .5, 5.7, 6.2, 'plastic:dark', sides=6, caps=(False, True))
    s.tube([(x, 6.2, z), (x + .3 * bend, 7.4, z - .8), (x + 1.4 * bend, 7.2, z - 2), (x + 2 * bend, 6, z - 2.6), (x + 1 * bend, 5.9, z - 4)], .16, 'rubber', sides=3, ends=False)


def _electric_empty(n: int) -> Solid:
    name = f'electronics_shelf_empty{n}'
    if n == 0:
        s = _slatwall(name, 4, ((3, 4, 14, 14), (22, 6, 30, 15)))
        monitor(s, (9.4, 5.8, 9.6), (9.4, 6), -9, tip=-24)
        for x in (3, 6.4, 12.6): hook(s, x, 12.1)
        blister(s, (6.4, 12, 10.6), turn=8)
    elif n == 1:
        s = _slatwall(name, 9, ((2, 4, 13, 13), (18, 4, 29, 13)), ajar=True)
        _tether(s, 4, 10.4), _tether(s, 11.6, 10.6, -1)
        hook(s, 9.6, 12.1), hook(s, 13, 12.1, 3.4, 1.4)
        s.quad([(9.4, 7.4, 6.2), (9.6, 5.7, 5.4), (6.8, 5.7, 5.2), (6.6, 7.4, 6)], 'paper', lambda p: label(p, .2, .2, p.w - .2, p.h - .2, 'white', 'dark', 2, 'red'), both=True)
    elif n == 3:                                                        # nothing at all
        s = _slatwall(name, 22, ((4, 5, 16, 14), (19, 5, 27, 12)))
        hook(s, 5, 12.1), hook(s, 11.6, 12.1, 3.2, 1.6)
    else:
        s = _slatwall(name, 15, ((17, 4, 29, 14), (3, 9, 8, 14)))
        carton(s, (5.2, 5.7, 9), (6.2, 3, 4.6), 12, '#47677c', open_=True)
        with s.turned(('y', -28, (0, 0, 0)), move=(11.8, 5.7, 7.4)):
            s.box((-2, 0, -1.1), (2, 1.2, 1.1), 'plastic:#bdbbb0', {'up': lambda p: p.lift(-p.box(2, 1.2, p.w - 2, p.h - 1.2, .4) * .16)}, skip=('down',), loose=True)
        for x in (2.6, 8.4, 11.2): hook(s, x, 12.1)
        s.tube([(8.4, 11.9, 10.6), (7.2, 10.8, 10.6), (7, 9.4, 10.6)], .26, 'plastic:dark', sides=3, ends=False)
        s.tube([(8.4, 11.9, 10.6), (9.6, 10.8, 10.6), (9.8, 9.4, 10.6)], .26, 'plastic:dark', sides=3, ends=False)
        for x in (6.9, 9.9): s.box((x - .35, 8, 9.8), (x + .35, 9.8, 11.4), 'plastic:#35393a')
    return s


def _electric_full() -> Solid:
    s = _slatwall('electronics_shelf_stocked', 22)
    monitor(s, (10.4, 5.7, 9.2), (8.4, 5.4), 6, cracked=False)
    ware(s, 1.4, 5.4, 5.7, 5, 11, 4.4, 2, ('#47677c', '#8a4a40'), 0)
    ware(s, 1.8, 4.6, 10.1, 5.4, 9.2, 1.6, 1, ('#5d7a66',), 1)
    for x, c in ((2.6, '#8a4a40'), (5.6, '#55707a'), (13.2, '#b0944c')):
        hook(s, x, 12.1), blister(s, (x, 12, 10.4), colour=c), blister(s, (x + .1, 12, 11.4), colour=c)
    return s


def _electric_down() -> Solid:
    s = Solid('electronics_shelf_collapsed', along='x')

    def torn(p):
        p.lift(-p.every(4, .9, 'y', 2) * .13), p.lift(p.every(4, .7, 'y', 2.8) * .07)
        line = 2.5 + 3 * np.abs(((p.x / 11) % 2) - 1) + (p.cloud(4, 'tear', octaves=3) - .5) * 3
        p.cut(p.y < line), p.lay('#a08a62', step(p.y - line, 1.8, .6) * .8)
    run(s, (0, 0, 13.7), (16, 8, 14.6), {'north': NIGHT, 'all': 'timber_up:#8b8270'}, {'north': torn}, skip=('up', 'down', 'south'), hollow=True, end=.15)
    s.quad([(0, 8, 14.6), (0, 0, 14.6), (16, 0, 14.6), (16, 8, 14.6)], 'timber_up:#8b8270', torn, both=True)       # torn lower in front than behind: one sees its inner side
    s.box((0, 4.2, 13.7 + .05), (16, 4.4, 14.6 - .05), 'timber_up:#8b8270', only=('up',), hollow=True, keep=True)        # and no slot between the two
    run(s, (0, 0, 3.6), (16, .9, 13.7), 'plastic:dark', skip=('up',))
    s.box((.1, .9, 2.8), (8, 5, 13.7), LAMINATE, {'north': lambda p: panel(p, 2, 3, 3.4, 4.6, 'silver', .1)})
    s.box((8, .9, 12.6), (15.9, 5, 13.7), LAMINATE), s.box((15.2, .9, 2.8), (15.9, 4.9, 12.6), LAMINATE), s.box((8, .9, 3), (15.2, 1.3, 12.6), LAMINATE)
    with s.turned(('z', -16, (0, 0, 0)), ('y', 4, (0, 0, 0)), move=(.2, 5.3, 2.4)):
        s.box((0, 0, 0), (15.6, .7, 10.6), LAMINATE, {'up': lambda p: dust(p, (4, 4, 14, 14)), 'north': rail(3, .6)})
    monitor(s, (6.4, 5.6, 5), (8.4, 5.2), 14, tip=-74, stand=False)
    blister(s, (12.8, 4.6, 2.5), colour='#8a4a40', turn=30)
    return s


@makes('electronics_shelf')
def electronics_shelf(k):
    looks(k, 'electronics_shelf', {'condition=empty': [*map(_electric_empty, range(3)), (_electric_empty(3), 2)], 'condition=stocked': _electric_full(), 'condition=collapsed': _electric_down()}, item='condition=stocked')


# --- Glass one sees through ----------------------------------------------------------------------------------------


def clear(seed: int = 0, dirt: float = .35, down: bool = True, crack: tuple | None = None, gleam_: bool = True):
    """A pane that is mostly not there: two bands of light across it (none, {@code gleam_}, where a lamp behind drowns them), dust in its low corners (in all four if it does not
    stand, {@code down}), and cracks from a point (in parts of it)."""
    def fn(p):
        d = (p.x + p.y + seed * 31) % 88
        gleam = np.maximum(step(d, 12, 12.2) * step(d, 15.2, 15), step(d, 18, 18.2) * step(d, 19.5, 19.3))
        gleam = gleam_ * gleam * (p.cloud(20, 'gap', seed, octaves=2) > .36) * ((p.y < p.h * .74) if down else 1)
        far = np.minimum(p.x, p.w - p.x) ** 1.3 * .5 + ((p.h - p.y) if down else np.minimum(p.y, p.h - p.y)) ** 1.3 * .8
        film = step(min(p.w, p.h) * dirt * (.25 + 1.1 * p.cloud(11, 'film', seed, octaves=3)) - far, 0, .4)
        p.fill(tone('#9db1ae'), .6)
        p.lay(DUST, film, .5)
        keep = np.maximum(gleam, film)
        if crack:
            r, (cx, cy) = p.rng('crack', seed), (crack[0] * p.w, crack[1] * p.h)
            a, lines = r.random() * 6.3, []
            for i in range(7):
                a, n, q = a + .55 + r.random() * .7, (.25 + .75 * r.random()) * p.w * .7, [(cx, cy)]
                for j in range(3): q.append((q[-1][0] + math.cos(a + r.normal(0, .16)) * n / 3, q[-1][1] + math.sin(a + r.normal(0, .16)) * n / 3))
                lines.append(q)
            m = np.maximum(p.draw(lambda d, to: [d.line([to(*c) for c in q], fill=255, width=4) for q in lines]), p.disc(cx, cy, 1.4))
            p.lay('#bac8c2', m), p.lay('#39474a', p.disc(cx, cy, .8))
            keep = np.maximum(keep, m)
        p.cut(1 - step(keep, .3, .5))
    return fn


def shards(s: Solid, q, seed: int = 0, n: int = 9, deep: float = .55, lost: float = .2) -> None:
    """What is left of a broken pane (its corners as for a quad): teeth of glass all round its frame."""
    tl, bl, br, tr = (np.array(c, float) for c in q)
    r, wide, tall = np.random.default_rng(seed_of('shards', s.name, seed)), np.linalg.norm(tr - tl), np.linalg.norm(bl - tl)
    way = lambda t: ((t / wide, 0) if t < wide else (1, (t - wide) / tall) if t < wide + tall else (1 - (t - wide - tall) / wide, 1) if t < 2 * wide + tall else (0, 1 - (t - 2 * wide - tall) / tall))
    corners, round_ = [0, wide, wide + tall, 2 * wide + tall], 2 * (wide + tall)
    cuts = sorted(corners + [c for c in ((np.arange(n) + r.random(n) * .8) / n * round_) if min(abs(c - k) for k in (*corners, round_)) > .6])
    mid, out = np.array([.4 + .2 * r.random(), .4 + .2 * r.random()]), np.cross(tr - tl, bl - tl) / (wide * tall)

    def on(p):                                                          # its point is the texture's top left: the cut edges are the left and the top
        p.fill(tone('#8fa6a4'), .46)
        p.lay('#c0cdc7', np.maximum(p.x < .9, p.y < .9) * .8)
    for i, a in enumerate(cuts):
        b = cuts[i + 1] if i + 1 < len(cuts) else round_
        if r.random() < lost: continue
        A, B = np.array(way(a)), np.array(way(b - 1e-9))
        at_corner = min(abs(a - k) for k in corners) < 1e-6 or min(abs(b - k) for k in (*corners, round_)) < 1e-6
        tip = (A + B) / 2 + (mid - (A + B) / 2) * deep * ((.7 if at_corner else .3) + .8 * r.random()) + r.normal(0, .035, 2)
        P = lambda c: tuple(tl + (tr - tl) * c[0] + (bl - tl) * c[1] + out * (i % 4 * .06))      # long ones cross: each lies a little behind the last
        for a_, b_ in ((A, B), (B, A)): s.quad([P(tip), P(a_), P(b_), P(b_)], 'plastic:#8fa6a4', on=on, detail=2)


def mesh(pitch: float = 3, wire: float = 1, edge: float = 1):
    """Wire: everything but the bars is a hole."""
    def fn(p):
        k = np.maximum(p.every(pitch, wire, 'x', .5), p.every(pitch, wire, 'y', .5))
        k = np.maximum(k, 1 - p.box(edge, edge, p.w - edge, p.h - edge, .1))
        p.cut(1 - step(k, .4, .6))
    return fn


def wires(p) -> None:
    """A wire shelf: bars from front to back, two across."""
    k = np.maximum(p.every(2, .9, 'x', .5), p.every(p.h * .8, 1, 'y', p.h * .1))
    p.cut(1 - step(k, .4, .6))


def bottles(n: int, colours, seed: int = 0, gone: float = 0, kind: str = 'bottle'):
    """A row of bottles (or cans), cut out along their outline."""
    def fn(p):
        r, w, keep = p.rng('row', seed), p.w / n, np.zeros((p.H, p.W))
        p.fill(tone('dark'), .5)
        for i in range(n):
            c, lost = colours[int(r.random() * len(colours))], r.random() < gone
            if lost: continue
            x, b = (i + .5) * w, w * .4
            h = p.h * (.96 if kind == 'bottle' else .8) * (.9 + .1 * r.random())
            top = p.h - h
            if kind == 'bottle':
                m = np.maximum(p.box(x - b, top + h * .36, x + b, p.h, .1), p.box(x - b * .42, top, x + b * .42, top + h * .4, .1))
                m = np.maximum(m, step(np.hypot((p.x - x) / b, (p.y - top - h * .4) / (h * .14)), 1.05, .95))
            else:
                m = p.box(x - b, top, x + b, p.h, .1)
            keep = np.maximum(keep, m)
            p.lay(tone(c), m, np.clip(.62 - (p.x - x) / b * .22, 0, 1))
            if kind == 'bottle':
                p.lay(tone(('white', 'cream', 'yellow')[int(r.random() * 3)]), p.box(x - b, top + h * .55, x + b, top + h * .8, .1) * .85, np.clip(.62 - (p.x - x) / b * .25, 0, 1))
                p.lay(tone('white'), p.box(x - b * .5, top, x + b * .5, top + h * .09, .1), .6)
            else:
                p.lay(tone('cream'), p.box(x - b * .8, top + h * .3, x + b * .5, top + h * .5, .2) * .8, .6), p.lay(tone('silver'), p.box(x - b, top, x + b, top + 1, .1), .6)
            p.lift(p.box(x - b * .62, top + h * .4, x - b * .3, p.h - 1, .2) * .1)
        p.cut(1 - step(keep, .4, .6))
    return fn


def row(s: Solid, x0: float, x1: float, y: float, z: float, h: float, on, lit: int = 0, detail: float = 2) -> None:
    """A flat cut-out standing across, seen from the north."""
    s.quad([(x1, y + h, z), (x1, y, z), (x0, y, z), (x0, y + h, z)], 'plastic:white', on=on, lit=lit, detail=detail)


def castor(s: Solid, x: float, z: float, h: float = 1.4) -> None:
    s.box((x - .2, h * .5, z - .5), (x + .2, h, z + .5), 'steel', skip=('up',))
    s.cyl('x', (h * .45, z), h * .45, x - .35, x + .35, 'rubber', sides=6)


# --- Machines ------------------------------------------------------------------------------------------------------

DRINKS = ('#5f7a55', '#7a4a34', '#b0924e', '#8d9a94', '#a14e3e', '#4f7280')


def tall(k, id: str, by: dict[str, list[Solid]]) -> None:
    """A machine two blocks high, its halves id_lower_state and id_upper_state off one sheet; of its several looks (_b, _c,
    ...) both halves take the same, which is the block's doing (TallMachineBlock)."""
    names = {}
    for state, solids in by.items():
        for n, s in enumerate(solids):
            end = f'{state}_{"abcdefgh"[n]}' if n else state
            k._bake(s), k._png(f'textures/block/{id}_{end}.png', s)
            cells = s.models(f'{k.ns}:block/{id}_{end}', (1, 2, 1))
            for y, half in enumerate(('lower', 'upper')):
                k.json(f'models/block/{id}_{half}_{end}.json', cells[0, y, 0])
                names.setdefault(f'half={half},state={state}', []).append(f'{id}_{half}_{end}')
        k.show(f'{id} {state}', *[(f'{id}[facing=north,half={half},state={state}]', x, y, 0) for x in range(3) for y, half in enumerate(('lower', 'upper'))])
    k.state(id, {key: v if len(v) > 1 else v[0] for key, v in names.items()})
    state, solids = next(iter(by.items()))
    k.item(id, solids[0], None, f'{id}_{state}')


def _cooler(state: str) -> Solid:
    """A glass-doored drinks fridge, two blocks high."""
    s = Solid(f'display_cooler_{state}', dirt=.9)
    on, broken = state == 'on', state == 'broken'
    glow, H = (12 if on else 0), 31
    body, liner = 'enamel:#a5aaa3', 'plastic:#b3b8b2' if not broken else 'plastic:#8d908a'
    wall = lambda inner: {inner: liner, 'all': body}

    def flank(p):
        seam(p, 0, p.h - 3, p.w, p.h - 3, .7, .1), dent(p, p.w * .55, p.h * .6, 5, .07)
        weep(p, (4, p.w - 5), p.h - 14, (6, 12), strength=.4)
    s.box((1, 1.2, 2), (1.8, H, 15.4), wall('east'), {'west': flank}, lit=0)
    s.box((14.2, 1.2, 2), (15, H, 15.4), wall('west'), {'east': flank})

    def rear(p):
        grille(p, 3, 3, p.w - 3, p.h * .55, 2, .9, .16)
        panel(p, 3, p.h * .62, p.w - 3, p.h - 3, '#3a3f40', -.1), vent(p, 5, p.h * .66, p.w - 5, p.h - 5, 2.4)
        label(p, 5, 4, 13, 9.6, 'white', 'dark', 2)
    s.box((1.8, 1.2, 14.6), (14.2, H, 15.4), {'north': liner, 'all': body}, {'south': rear}, lit=0)
    s.box((1.8, H - .9, 2), (14.2, H, 14.6), body, {'up': dust})
    s.box((1.8, 1.2, 2.4), (14.2, 3, 14.6), {'up': liner, 'all': 'plastic:dark'}, {'north': lambda p: vent(p, 1, .4, p.w - 1, p.h, 1.6), 'up': (lambda p: p.lay('#4e3a26', p.patches(.3, 9, 'leak', edge=.2) * .7)) if not on else None})
    for x in (2, 13): s.box((x, 0, 3), (x + 1, 1.2, 14.4), 'plastic:dark', skip=('up',))
    # the lit sign over the door
    s.box((1, H - 2.9, 1.2), (15, H, 2), 'plastic:#7e9299' if not on else 'glow:#9fb6b8', {'north': lambda p: (band(p, p.h - 1.6, p.h, '#4f7280', .1), text(p, '冷たいのみもの', p.w / 2, .3, 9.2, '#3c5a68', anchor='middle', worn=.06 if on else .25, squeeze=.92))}, detail=2, lit=glow)
    # shelves and what stands on them
    n = 5
    step_ = (H - 6.2) / n
    for i in range(n):
        y = 3 + i * step_
        if i:
            s.quad([(1.9, y - .1, 14.5), (1.9, y - .1, 3.6), (14.1, y - .1, 3.6), (14.1, y - .1, 14.5)], 'zinc', on=wires, both=True)
            s.box((1.8, y - .5, 3), (14.2, y + .4, 3.4), LIP, {'north': rail(i + 3, .2)})
        h = min(step_ - .9, 4.4)
        if on:
            row(s, 2, 14, y + .02, 4.2, h, bottles(6, DRINKS, i), 9), row(s, 2.3, 13.7, y + .02, 6.6, h, bottles(6, DRINKS, i + 7, .1), 7)
            row(s, 2.1, 13.9, y + .02, 9.6, h, bottles(6, DRINKS, i + 14), 5)
        elif not broken:
            row(s, 2, 14, y + .02, 4.6, h, bottles(6, ('#5a3f2c', '#4f4a3a', '#6e6a5a'), i, .5)), row(s, 2.3, 13.7, y + .02, 8, h, bottles(6, ('#5a3f2c', '#4f4a3a', '#6e6a5a'), i + 7, .6))
        else:
            if i % 3 != 2: bottle(s, (4 + i * 6 % 11, y + .02, 7.5), '#6e5a3c', 4, .7, lying=35 - 80 * (i % 2))
    if on:
        for x in (1.9, 13.6): s.box((x, 3.2, 2.2), (x + .4, H - 3.2, 2.6), 'glow:white', lit=15)
    if broken:                                                          # one tube still flickers in it
        s.box((13.6, 3.2, 2.2), (14, H - 3.2, 2.6), 'glow:white', lit=15), s.box((2, 3.2, 2.2), (2.4, H - 3.2, 2.6), 'plastic:#9d9f96')

    def door():
        for x in (1, 14): s.box((x, 2.8, 1), (x + 1, H - 3.1, 1.9), 'plastic:#4a4f4f')
        for y in (2.8, H - 4.1): s.box((2, y, 1), (14, y + 1, 1.9), 'plastic:#4a4f4f')
        q = [(14, H - 4.1, 1.4), (14, 3.8, 1.4), (2, 3.8, 1.4), (2, H - 4.1, 1.4)]
        shards(s, q, 4, 7) if broken else s.quad(q, 'glass', on=clear(1, .22 if on else .34, gleam_=not on), both=True, detail=2)
        s.box((1.3, 5, .2), (1.8, H - 5, .6), 'chrome')
        for y in (5.4, H - 5.8): s.box((1.35, y, .6), (1.75, y + .4, 1), 'chrome', skip=('north', 'south'))
    if broken:
        with s.turned(('y', -38, (15, 0, 1.5)), ('z', -3, (15, 3, 1)), move=(-.2, -.6, -.1)): door()
        for i, q in enumerate((((6, 5.4), (5, 3), (8, 3.6)), ((10.6, 5), (10, 3.2), (12, 3.4)), ((8.6, 8), (8, 6), (9.8, 6.4)))):
            s.quad([(x, 3.1 + i * .02, z) for x, z in (*q, q[2])], 'plastic:#8fa6a4')
        s.quad([(3, .04, .6), (2.2, .04, -1.6), (5, .04, -.6), (5, .04, -.6)], 'plastic:#8fa6a4'), s.quad([(8, .05, .4), (7.4, .05, -1), (9.6, .05, -1.2), (9.6, .05, -1.2)], 'plastic:#8fa6a4')
    else:
        door()
    return s


@makes('display_cooler')
def display_cooler(k):
    tall(k, 'display_cooler', {x: [_cooler(x)] for x in ('on', 'off', 'broken')})


def samples(n: int, colours, seed: int = 0, gone: float = 0):
    """The dummies in a drinks machine's window: tins short and tall and bottles, cut out along their outline."""
    def fn(p):
        r, w, keep = p.rng('row', seed), p.w / n, np.zeros((p.H, p.W))
        p.fill(tone('dark'), .5)
        for i in range(n):
            c, c2, kind, lost = colours[int(r.random() * len(colours))], ('cream', 'white', 'yellow')[int(r.random() * 3)], r.random(), r.random() < gone
            if lost: continue
            x, b, h = (i + .5) * w, w * (.36 if kind < .75 else .33), p.h * (.66 if kind < .3 else .86 if kind < .6 else .97)
            top, shade = p.h - h, lambda q: np.clip(.68 - (q.x - x) / b * .26, 0, 1)
            if kind < .6:                                               # a tin: silver rims, a mark on its colour
                m = p.box(x - b, top, x + b, p.h, .1)
                p.lay(tone(c), m, shade(p)), p.lay(tone('silver'), m * (np.maximum(p.y < top + 1, p.y > p.h - 1)), shade(p))
                p.lay(tone(c2), np.maximum(p.box(x - b * .55, top + h * .24, x + b * .55, top + h * .52, .1), p.box(x - b, top + h * .7, x + b, top + h * .8, .1)) * m * .9, shade(p))
            else:                                                       # a bottle: neck, cap, a paper sleeve
                m = np.maximum.reduce([p.box(x - b, top + h * .34, x + b, p.h, .1), p.box(x - b * .5, top, x + b * .5, top + h * .4, .1), step(np.hypot((p.x - x) / b, (p.y - top - h * .36) / (h * .13)), 1.05, .95)])
                p.lay(tone(c if kind > .8 else '#7d6a3c'), m, shade(p)), p.lay(tone(c2), p.box(x - b * .5, top, x + b * .5, top + h * .1, .1), .6)
                p.lay(tone(c2 if kind > .8 else c), p.box(x - b, top + h * .46, x + b, top + h * .82, .1) * m, shade(p)), p.lay(tone(c), p.box(x - b, top + h * .58, x + b, top + h * .68, .1) * (kind > .8) * m, shade(p))
            keep = np.maximum(keep, m)
        p.cut(1 - step(keep, .4, .6))
    return fn


VENDED = ('#a34638', '#a34638', '#4f7280', '#5f7a4e', '#6b4a34', '#b08f45', '#8d9a94', '#3f566b')


def _vending(state: str, pale: bool = False) -> Solid:
    """A drinks machine two blocks high: its whole front is a door as thick as a hand, with a lit window of sample tins over
    a row of buttons each, coins and notes at the right, the flap below. {@code pale}: the white one that stands beside the red."""
    s = Solid(f'vending_machine_{state}{"_b" if pale else ""}', dirt=.95)
    on, broken = state == 'on', state == 'broken'
    H, L, n = 30.4, 15.2, 3
    body, other = ('paint:#aeaca0', '#8c4238') if pale else ('paint:#8a4339', '#b5b1a2')
    lit = 13 if on else 0

    def flank(p):
        seam(p, 0, 4.5, p.w, 4.5, .7, .1), dent(p, p.w * .4, p.h * .66, 5, .08)
        weep(p, (3, p.w * .55, p.w - 4), 5, (8, 20), strength=.4), leaves(p, .1, 'foot')
        p.lay(tone(other), p.box(-1, p.h - 9, p.w + 1, p.h - 6.6, .2) * .8, .5)

    def rear(p):
        frame(p, 3, 3, p.w - 3, p.h - 14), bolts(p, 1.8), panel(p, 3, p.h - 12, p.w - 3, p.h - 2, '#3f4443', -.1), vent(p, 5, p.h - 11, p.w - 5, p.h - 3, 2.6), label(p, 5, 5, 13, 11, 'white', 'dark', 2)
    # the cabinet; one sees into it past a forced door: chutes of tins, a cooled dark
    inside = lambda p: (panel(p, 1.6, 1.6, p.w - 1.6, p.h - 1.6, '#23292a', -.16), [p.lift(p.box(x, 3, x + .9, p.h - 9, .1) * .16) for x in np.arange(4, p.w - 3, 3.6)],
        [p.lay(tone(('silver', '#a34638', 'silver', '#4f7280', '#b08f45')[int(p.rng('tin', i, j).random() * 5)]), p.box(5.1 + i * 3.6, p.h - 11.4 - j * 1.9, 7.4 + i * 3.6, p.h - 9.9 - j * 1.9, .1) * .9, .5) for i in range(6) for j in range(int(p.rng('left', i).random() * 5))],
        p.lay(tone('grey'), p.box(3, p.h - 8.6, p.w - 3, p.h - 7.2, .2) * .6, .4))
    s.box((1, .9, 4.4), (15, H, 15.2), body, {'west': flank, 'east': flank, 'up': dust, 'south': rear, 'north': inside if broken else None})
    for x in (1.5, 12.7):
        for z in (4.8, 12.6): s.box((x, 0, z), (x + 1.8, .9, z + 1.8), 'iron', skip=('up', 'down'))

    def door():
        def low(p):                                                     # a coloured sweep over the painted front
            m = p.y > p.h * .52 + np.sin(p.x / p.w * 5.2 + .6) * p.h * .1
            p.lay(tone(other), m * (1 - step(p.cloud(8, 'worn', octaves=3), .84, .93) * .8) * .92, .5)
            weep(p, (2.5, p.w - 3), 1, (4, p.h * .7), strength=.45), dent(p, p.w * .62, p.h * .5, 4, .06)
        s.box((1, 1, 1.6), (15, L, 4.1), body, {'north': low, 'west': lambda p: weep(p, (3,), 0, (3, 7)), 'east': None})
        s.box((1, H - 1.4, 1.6), (15, H, 4.1), body, {'up': dust})
        for x in (1, 14.2): s.box((x, L, 1.6), (x + .8, H - 1.4, 4.1), body, {'north': lambda p: weep(p, (.9,), 0, (4, 12), strength=.5)}, skip=('up', 'down'))
        s.box((1.4, 1.3, 4.1), (14.6, H - .3, 4.4), 'rubber', skip=('north', 'south', 'down') if not broken else ('north', 'down'))
        # the window: a lit back, on each ledge a row of dummies over its prices and buttons
        s.box((1.8, L, 3.5), (14.2, H - 1.4, 4.1), 'glow:#c3c8ba' if on else 'plastic:#5d6463', only=('north',), lit=lit)
        if broken: s.box((2.2, L + 1.1, 3), (2.7, H - 1.7, 3.4), 'glow:#d3d6c6', skip=('up', 'south', 'down'), lit=14)     # its tube still flickers
        rise = (H - 1.4 - L) / n
        for i in range(n):
            y = L + i * rise

            def keys(p, i=i):
                w = p.w / 6
                for j in range(6):
                    hot = i == 0 and j > 3
                    p.lay(tone('white'), p.box(j * w + 1, .8, (j + 1) * w - 1, p.h * .5, .1) * .85, .6), p.lay(tone('dark'), p.box(j * w + 1.8, 1.5, (j + .7) * w, 2.1, .1) * .7, .4)
                    p.lay(tone('#a34638' if hot else '#45708a'), p.box(j * w + 1.4, p.h * .58, (j + 1) * w - 1.4, p.h - .7, .1) * .95, .7 if on else .45)
                    if on and (i + j) % 4 != 1: p.lay('#c9e0b4', p.box((j + 1) * w - 3, p.h * .66, (j + 1) * w - 2.1, p.h * .84, .1))
            s.box((1.8, y, 1.9), (14.2, y + 1.1, 3.5), {'up': 'plastic:#b9bab0', 'all': 'plastic:#4b5051'}, {'north': keys}, skip=('south', 'west', 'east', 'down'), detail=2)
            h = min(rise - 1.4, 3.6)
            for z in (2.9, 2.65):                                       # twice, so that they have a side
                s.quad([(14.1, y + 1.1 + h, z), (14.1, y + 1.1, z), (1.9, y + 1.1, z), (1.9, y + 1.1 + h, z)], 'plastic:white', on=samples(6, VENDED, (i, pale), 0 if on else .12 if not broken else .55), lit=10 if on else 0, detail=2)
        q = [(x, y, 1.65) for x, y in ((14.2, H - 1.4), (14.2, L), (1.8, L), (1.8, H - 1.4))]
        shards(s, q, 2, 9, .5) if broken else s.quad(q, 'glass', on=clear(5, .12 if on else .2, gleam_=not on), detail=2)
        # beside and under it: the strip that says it is cold, notes and coins, the flap
        a = L - 2.4
        s.box((5.6, a, 1.3), (14.4, a + 1.4, 1.6), 'plastic:#45708a', {'north': lambda p: text(p, 'つめた〜い', p.w / 2, .3, p.h - .6, 'cream', anchor='middle', worn=.06, gap=1)}, skip=('south',), detail=3)
        m = 6.6

        def coins(p):
            bolts(p, .9, r=.6), panel(p, 1.2, 1.4, p.w - 1.2, p.h * .3, '#1d2526', -.1), p.lay('#8fbf7a' if on else '#33403a', p.box(2, p.h * .1 + .8, p.w * .72, p.h * .3 - .7, .1) * .9)
            p.lay('#15191a', p.box(1.4, p.h * .42, p.w - 1.4, p.h * .42 + 1, .1)), p.lift(p.box(1, p.h * .42 - 1, p.w - 1, p.h * .42 - .2, .1) * .1)
            p.lay('#15191a', p.box(p.w * .3, p.h * .58, p.w * .3 + .8, p.h * .7, .1)), panel(p, p.w * .56, p.h * .56, p.w * .84, p.h * .72, 'silver', .12)
            panel(p, p.w * .22, p.h * .79, p.w * .78, p.h - 1.4, '#1d2324', -.14)
        if broken:                                                      # levered out of its hole
            s.box((1.9, m, 1.5), (4.7, L - .4, 1.7), 'plastic:#1b1f20', only=('north',))
            with s.turned(('z', 13, (3.3, m, 1.4)), ('x', -17, (3.3, m, 1.4)), move=(-.1, -.6, -.2)): s.box((1.9, m, .9), (4.7, L - .4, 1.3), 'zinc', {'north': coins})
            s.tube([(3, m + 2, 1.5), (3.6, m + .6, .6), (3.1, m - .8, .9)], .14, 'copper', sides=3, ends=False)
        else:
            s.box((1.8, m, 1.1), (4.8, L - .4, 1.6), 'zinc', {'north': coins}, skip=('south',))
        b = 2.8
        s.box((5.8, b, 1.2), (14, b + 2.2, 1.6), 'steel', {'north': lambda p: (panel(p, 1.2, 1, p.w - 1.2, p.h - .8, '#191d1e', -.14))}, skip=('south',))
        with s.turned(('x', -26 if broken else -8, (0, b + 2, 1.3))): s.box((6.3, b + .3, 1), (13.5, b + 2, 1.2), 'plastic:#6b7170', {'north': lambda p: (p.lift(p.box(1, 1, p.w - 1, 1.8, .2) * .12), p.lift(-p.box(p.w * .3, p.h - 1.6, p.w * .7, p.h - .8, .2) * .16))})
        s.quad([(13.9, 12.2, 1.5), (13.9, 6.2, 1.5), (6, 6.2, 1.5), (6, 12.2, 1.5)], body, on=lambda p: (text(p, '冷', p.w / 2, -1, 17, other, worn=.1, anchor='middle'), text(p, 'ドリンク', p.w / 2, 15.6, 7.6, other, worn=.08, anchor='middle')), detail=2)
        s.cyl('z', (14.6, L - 1), .32, 1.2, 1.6, 'chrome', sides=6, caps=(True, False)), s.box((14.45, L - 2.2, 1), (14.75, L - .8, 1.3), 'chrome')
    if broken:
        with s.turned(('y', -24, (15, 0, 4.4))): door()
        for (x, z), a, c in (((5.6, 1.8), 25, '#a34638'), ((3.4, -.6), -40, '#4f7280'), ((8.4, .2), 70, '#b08f45')): tin(s, (x, 0, z), c, .75, 2.1, lying=a)
        s.tube([(14, H - 3, 4.3), (13.2, H - 5, 3.4), (13.4, H - 7, 3.9)], .14, 'rubber', sides=3, ends=False)
    else:
        door()
    return s


@makes('vending_machine')
def vending_machine(k):
    tall(k, 'vending_machine', {x: [_vending(x), _vending(x, True)] for x in ('on', 'off', 'broken')})


# --- The pachinko parlour ------------------------------------------------------------------------------------------

GAMES = (                                                               # what a parlour's three makes of machine look like: frame, its trim, the board, and what is painted on it
    dict(frame='#4f6a72', trim='#a9a28c', board='#7d9a98', deep='#33505b', name='大波', art='sea'),
    dict(frame='#7c463e', trim='#a88c54', board='#b0874f', deep='#6a3730', name='花火', art='sun'),
    dict(frame='#4c4a5e', trim='#8f9a7c', board='#76806c', deep='#33403c', name='竹林', art='bamboo'))

NUMBERS = '21 22 23 25 26 27 28 30 31 32 33 35'.split()                 # a parlour leaves out the fours and the nines, nobody would sit there


def _balls(p, x0, y0, x1, y1, seed=0, much: float = .8, r: float = 1.05) -> None:
    """Steel balls lying in a trough, rusted together here and there."""
    g = p.rng('balls', seed)
    for j, y in enumerate(np.arange(y0 + r, y1 - r * .4, r * 1.75)):
        for x in np.arange(x0 + r + (j % 2) * r, x1 - r * .4, r * 2):
            if g.random() > much: continue
            x_, y_ = x + g.normal(0, .12), y + g.normal(0, .12)
            p.lay('#2b2c2b', p.disc(x_ + .3, y_ + .4, r, .3) * .7)
            p.lay(tone('#8f958f') if g.random() > .22 else RUST, p.disc(x_, y_, r * .86, .25), .5), p.lift(p.disc(x_ - .35, y_ - .4, .4, .2) * .22)


def _pinfield(p, g: dict, on: bool, broken: bool) -> None:
    """The board behind the glass: a round track, the picture, hundreds of brass pins in their rows, the pockets."""
    w, h = p.w, p.h
    cx, cy, R = w / 2, h / 2 + .4, w / 2 - .9
    d = np.hypot(p.x - cx, p.y - cy)
    disc_ = step(d, R, R - .4)
    p.lay(tone(g['deep']), 1, .45), p.lay(tone(g['board']), disc_, np.clip(.62 - d / R * .3 + (p.cloud(12, 'b', octaves=3) - .5) * .3, 0, 1))
    if g['art'] == 'sea':                                               # waves below, a red bream leaping over them
        for row in range(4):
            y = h * .60 + row * h * .11
            for i in range(-1, 7):
                c = np.hypot(p.x - (i * 7 + (row % 2) * 3.5), (p.y - y - 4) * 1.1)
                m = disc_ * (p.y < y + 1.6 + row)
                p.lay(tone('#3f6977'), step(c, 4.4, 4.0) * m, .4), p.lay(tone('#b9c2b5'), step(np.abs(c - 3.9), .6, .2) * m * .8, .6), p.lay(tone('#8fa7a4'), step(np.abs(c - 2), .5, .2) * m * .6, .5)
        for x, y, q in ((w * .15, h * .37, 1), (w * .86, h * .45, -1)):
            p.lay(tone('#a8513f'), disc_ * np.clip(step(np.hypot((p.x - x) / 3.4, (p.y - y) / 2), 1, .85) + step(np.abs(p.y - y), np.abs(p.x - x - q * 2.4) * .8, np.abs(p.x - x - q * 2.4) * .8 - .4) * p.box(min(x + q * 2.4, x + q * 5), y - 3, max(x + q * 2.4, x + q * 5), y + 3, .1), 0, 1), .55)
            p.lay('#1d1b1a', p.disc(x - q * 1.6, y - .4, .5, .2))
    elif g['art'] == 'sun':                                             # rays of red and gold from behind the screen
        a = np.arctan2(p.y - cy, p.x - cx)
        p.lay(tone('#9c4436'), step(np.sin(a * 9), -.05, .05) * disc_ * .9, .5), p.lay(tone('#b59552'), step(np.abs(np.sin(a * 9)), .16, .06) * disc_ * .8, .6)
        for i in range(6):
            t = math.radians(35 + i * 58)
            x, y = cx + math.cos(t) * R * .8, cy + math.sin(t) * R * .8
            for j in range(5): p.lay(tone('#c3a6a0'), p.disc(x + 1.3 * math.cos(j * 1.257), y + 1.3 * math.sin(j * 1.257), 1.0, .3) * .9, .6)
            p.lay(tone('#a88c54'), p.disc(x, y, .7, .2))
    else:                                                               # bamboo, and the moon
        p.lay(tone('#c2bc9a'), p.disc(w * .80, h * .24, 4.6, .3) * disc_ * .9, .6)
        for i, x in enumerate((2.6, 6.6, 10.4, w - 10, w - 5.6, w - 2.4)):
            m = p.box(x - 1.1, 0, x + 1.1, h, .2) * disc_
            p.lay(tone(('#6f8a5c', '#54704e')[i % 2]), m * .95, np.clip(.6 - (p.x - x) * .18, 0, 1)), p.lift(-p.every(8, .9, 'y', i * 2.7) * m * .16)
            for y in (6 + i * 3.1, 24 - i * 1.7): p.lay(tone('#7f9a66'), disc_ * step(np.abs(p.y - y - (p.x - x) * .5), .9, .3) * p.box(x, y - 4, x + 5, y + 5, .1) * .85, .55)
    # pins, in rows that lean to and fro; each throws a shadow
    keep = np.zeros_like(p.x)
    for x0, y0, x1, y1 in ((w * .22, h * .14, w * .78, h * .60),): keep = np.maximum(keep, p.box(x0, y0, x1, y1, .1))
    r = p.rng('pins')
    for j, y in enumerate(np.arange(3.4, h - 2.4, 2.7)):
        for x in np.arange(2.2 + (j % 2) * 1.6, w - 1.6, 3.2):
            x_, y_ = x + math.sin(j * .9 + x * .4) * .5, y
            if math.hypot(x_ - cx, y_ - cy) > R - 2.4 or w * .19 < x_ < w * .81 and h * .11 < y_ < h * .64 or r.random() < .12: continue
            p.lay('#191816', p.disc(x_ + .7, y_ + .8, .55, .3) * .55), p.lay(tone('#b09a63'), p.disc(x_, y_, .52, .2), .75)
    for t in np.arange(-150, -28, 14):                                  # and along the top of the track
        p.lay(tone('#b09a63'), p.disc(cx + math.cos(math.radians(t)) * (R - 3.4), cy + math.sin(math.radians(t)) * (R - 3.4), .5, .2), .75)
    ring_ = step(np.abs(d - R), .95, .55)
    p.lay(tone('#9aa09a'), ring_, np.clip(.55 + (p.y - cy) / R * -.25 + (p.cloud(4, 'rr', octaves=2) - .5) * .5, 0, 1)), p.lift(-step(np.abs(d - R + 1.4), .7, .2) * .14)
    # pockets at the sides, the way out at the foot
    for x in (w * .20, w * .80):
        p.lay('#171918', p.box(x - 1.6, h * .70, x + 1.6, h * .70 + 2, .2)), p.lay(tone(g['trim']), p.box(x - 2.2, h * .70 + 2, x + 2.2, h * .70 + 3.2, .2), .65)
    p.lay('#0e1010', p.disc(cx, h - 2.6, 1.3, .3))
    p.lay(DUST, np.clip(p.cloud(10, 'film', octaves=3) - .42, 0, 1) * (.7 if not on else .3), .5)
    if broken: p.lay('#15191a', step(p.cloud(7, 'soot', octaves=4), .60, .74) * .6)


def _reels(p, g: dict, state: str) -> None:
    """The little screen in the middle: three figures that never lined up; dead glass; or a panel that bled out in coloured lines."""
    w, h = p.w, p.h
    if state == 'on':
        p.fill(tone(g['deep']), .55), p.lay(tone(g['board']), np.clip(1 - np.abs(p.y / h - .5) * 2.2, 0, 1), .8)
        for i, (ch, c) in enumerate(zip('737', ('#d0705a', '#d8cf9e', '#d0705a'))):
            text(p, ch, w * (.2 + .3 * i) + .5, h * .10 + .5, h * .80, '#1e2322', anchor='middle', worn=0), text(p, ch, w * (.2 + .3 * i), h * .10, h * .80, c, anchor='middle', worn=0, t=.75)
        p.lift(-p.every(2, .6, 'y', 0) * .04)
        return
    screen(p, 0, 0, w, h, '#161b1d')
    p.lay(DUST, np.clip(p.cloud(9, 'film', octaves=3) - .34, 0, 1) * .55 + step(h - p.y, 2.4, .4) * .25, .45)
    if state == 'broken':
        r = p.rng('bled')
        for i in range(9):
            x = r.random() * w
            p.lay(('#a35a78', '#5f9a83', '#7b86b4', '#b8b7a6')[int(r.random() * 4)], p.box(x, 0, x + .5 + r.random() * .9, h, .1) * (.35 + .5 * r.random()))
        x0, y0 = w * .62, h * .55
        for i in range(8): scratch(p, x0, y0, x0 + math.cos(i * .8 + .3) * 9, y0 + math.sin(i * .8 + .3) * 9, '#a9b2ad', .5, .8)
        p.lay('#08090a', np.clip(p.disc(x0, y0, 2.4, 1.2) + step(np.hypot(p.x - w, p.y - h), 6 + 3 * p.cloud(4, 'ink'), 5) , 0, 1))


SEGMENTS = {'0': 'abcdef', '1': 'bc', '2': 'abged', '3': 'abgcd', '4': 'fgbc', '5': 'afgcd', '6': 'afgedc', '7': 'abc', '8': 'abcdefg', '9': 'abcdfg', '-': 'g'}


def digits(p, words: str, x: float, y: float, h: float, on: str | None, off: str = '#3a2a28', gap: float = 1.6) -> None:
    """Seven-segment figures {@code h} texels high; the unlit bars show as dark ones."""
    w, t = max(4, round(h * .55)), 1
    for ch in words:
        bars = {'a': (x, y, x + w, y + t), 'g': (x, y + h / 2 - t / 2, x + w, y + h / 2 + t / 2), 'd': (x, y + h - t, x + w, y + h), 'f': (x, y, x + t, y + h / 2), 'b': (x + w - t, y, x + w, y + h / 2),
                'e': (x, y + h / 2, x + t, y + h), 'c': (x + w - t, y + h / 2, x + w, y + h)}
        for k, b in bars.items():
            lit = on and k in SEGMENTS.get(ch, '')
            p.lay(on if lit else off, p.box(*b, .1) * (1 if lit else .7))
        x += w + gap


def _pachinko(state: str, n: int) -> Solid:
    """A pachinko machine in its island: at the foot boards kicked by thousands of shoes, a ledge for boxes of balls, on it the machine, its glass and trays;
    over it the counter that called the boy. What goes on through the row (foot, ledge, the panels over the machines) has ends only at the row's ends."""
    s = Solid(f'pachinko_machine_{state}{"_" + "abc"[n] if n else ""}', dirt=.95)
    on, broken, g = state == 'on', state == 'broken', GAMES[n]
    frame_, trim = f'plastic:{g["frame"]}', f'plastic:{g["trim"]}'
    boards, dark = 'plastic:#8b8474', 'plastic:#33363a'

    def grimy(p, much: float = .5):
        p.lay('#4b463c', step(p.h - p.y, 5, 0) * (.25 + .5 * p.cloud(7, 'grime', octaves=3)) * much), p.lay(DUST, np.clip(p.cloud(11, 'dust', octaves=4) - .40, 0, 1) * 1.3 * much, .5)

    # the island
    def foot(p):
        seam(p, 0, 0, 0, p.h, .8, .14), seam(p, 0, 2.6, p.w, 2.6, .7, .1)
        p.lay('#4c463b', step(p.h - p.y + (p.cloud(8, 'kick', octaves=4) - .5) * 9, 6, 2) * .5)       # shoes
        for i in range(4):
            r = p.rng('scuff', n, i); x, y = r.random() * p.w, p.h * (.45 + .4 * r.random()); scratch(p, x, y, x + 3 + 4 * r.random(), y + r.normal(0, 1), '#4a4339', .6, .5)
        weep(p, (p.w * .3, p.w * .8), 2, (5, 14), strength=.35)
        swollen = step(p.cloud(9, 'swell', octaves=4) * .7 + step(p.h - p.y + (p.cloud(5, 'sw', octaves=3) - .5) * 5, 6, 1) * .35, .66, .70)         # chipboard shows where the wet got in
        p.lay(tone('#77654a'), swollen * .9, np.clip(.5 + (p.cloud(2, 'chips', octaves=2) - .5), 0, 1)), p.lift(np.clip(p.shift(swollen, .8, .8) - swollen, 0, 1) * .10)
    run(s, (0, 0, 5), (16, 1.3, 16), 'iron', skip=('up', 'down'))
    run(s, (0, 1.3, 4.2), (16, 8.2, 16), boards, {'north': foot, 'west': lambda p: weep(p, (6, 14), 0, (4, 12), strength=.3), 'east': None, 'south': None}, skip=('up',))
    run(s, (0, 8.2, 1.2), (16, 9, 16), {'north': 'steel', 'all': 'plastic:#5b5348'}, {'up': lambda p: (dust(p, much=.6), p.lay('#2c2723', p.disc(p.w * .8, p.h * .16, 1.2, .3) * .8)), 'north': lambda p: p.lift(step(np.abs(p.y - p.h * .3), .5, .1) * .14)})
    back = lambda p: (frame(p, 1.6, 2, p.w - 1.6, p.h * .5), frame(p, 1.6, p.h * .5 + 2, p.w - 1.6, p.h - 2), vent(p, 6, 6, p.w - 6, 16, 2.4), bolts(p, 2.4), label(p, 5, p.h * .5 + 5, 14, p.h * .5 + 11, 'white', 'dark', 2), weep(p, (5, 21), 4, (10, 26), strength=.3))
    run(s, (0, 9, 6.2), (16, 31.2, 16), {'south': 'enamel:#7d8078', 'all': dark}, {'south': back, 'up': lambda p: dust(p, much=.8)})

    # the machine's own wooden case, and its door: a frame of moulded plastic with lamps in it
    x0, x1 = .7, 13.1
    s.box((x0, 9, 4.6), (x1, 25.2, 6.2), 'timber:#6a563f', skip=('down', 'south'))

    def wing(i):
        def fn(p):
            for y in np.arange(2.4, p.h - 3, 5.4):
                hot = on and int(y) % 2 == i % 2
                p.lay(tone('#d9c98c' if hot else '#8c8672'), p.box(p.w * .24, y, p.w * .76, y + 3.6, .5), .8 if hot else .42), p.lift(p.box(p.w * .3, y + .4, p.w * .5, y + 1.2, .3) * .12)
            p.lift(step(p.x, 1, .3) * .1 - step(p.w - p.x, 1, .3) * .1), scratch(p, 1, p.h * .6, p.w - 1, p.h * .7, '#c9c5b4', .4, .5), grimy(p)
        return fn
    for i, (a, b) in enumerate(((x0 + .2, x0 + 2.0), (x1 - 2.0, x1 - .2))):
        if broken and i == 0:                                           # one side of it is torn off: lamps on their board
            s.box((a, 14.8, 3.9), (b, 23.4, 4.6), 'plastic:#4e5a4c', {'north': lambda p: [(p.lay('#c4bfae', p.disc(p.w / 2, y, .9, .2)), p.lay('#1b1c1b', p.box(p.w / 2 - .3, y + 1.2, p.w / 2 + .3, y + 2.4, .1))) for y in np.arange(3, p.h - 2, 4.4)]}, skip=('south',))
            continue
        s.box((a, 14.8, 2.9), (b, 23.4, 4.6), frame_, {'north': wing(i)}, skip=('south', 'down', 'up'), lit=0)
        bulge = (a - .15, a + .55) if i == 0 else (b - .55, b + .15)
        s.box((bulge[0], 15.6, 2.4), (bulge[1], 22.8, 2.9), 'glow:#d8b46a' if on else trim, skip=('south',), lit=12 if on else 0)
    # over the glass its name, on a crest that sticks out
    s.box((x0 + .2, 23.4, 2.9), (x1 - .2, 25.0, 4.6), frame_, {'north': grimy, 'up': dust}, skip=('south',))
    s.box((x0 + 2.2, 23.1, 2.2), (x1 - 2.2, 25.3, 2.9), {'north': 'glow:#c9b98a' if on else trim, 'all': trim}, {'north': lambda p: (text(p, g['name'], p.w / 2, .5, p.h - 1, '#7c3128' if n != 2 else '#2f4637', anchor='middle', worn=.05, gap=3 if len(g['name']) > 1 else 0), p.lift(-step(p.y, .9, .3) * .1), grimy(p, .2 if on else .7), None if on else weep(p, (p.w * .2, p.w * .7), 0, (3, 8), strength=.35))}, skip=('south',), detail=3, lit=11 if on else 0)
    s.box((x0 + .2, 13.6, 2.9), (x1 - .2, 14.8, 4.6), frame_, {'north': grimy}, skip=('south',))
    # the board, its screen in a carved surround, a flap over the big pocket
    g0, g1, h0, h1 = x0 + 2.0, x1 - 2.0, 14.8, 23.4
    s.box((g0, h0, 4.2), (g1, h1, 4.6), 'plastic:white', {'north': lambda p: _pinfield(p, g, on, broken)}, only=('north',), hollow=True, detail=2)
    mx = (g0 + g1) / 2
    a0, a1, b0, b1 = mx - 2.2, mx + 2.2, 18.5, 21.6
    s.box((a0, b0, 3.9), (a1, b1, 4.2), 'plastic:#2a2d2f', only=('north',), lit=(12 if on else 8 if broken else 0), on={'north': lambda p: _reels(p, g, state)}, detail=2)
    for lo, hi in (((a0 - .5, b1, 3.4), (a1 + .5, b1 + .6, 4.2)), ((a0 - .5, b0 - .5, 3.4), (a1 + .5, b0, 4.2)), ((a0 - .5, b0, 3.5), (a0, b1, 4.2)), ((a1, b0, 3.5), (a1 + .5, b1, 4.2))):
        s.box(lo, hi, 'plastic:#a88c54' if n != 1 else 'plastic:#b09a63', skip=('south',))
    s.box((mx - .7, b1 + .6, 3.6), (mx + .7, b1 + 1.0, 4.2), 'plastic:#a3503f', skip=('south', 'down'))
    with s.turned(('x', -20 if broken else 0, (0, 15.9, 4.0))): s.box((mx - 1.5, 15.7, 3.6), (mx + 1.5, 16.5, 4.0), trim, {'north': lambda p: p.lay(tone('#a3503f'), p.box(1, 1, p.w - 1, p.h - 1, .2) * .9)}, skip=('south',))
    s.box((mx - .6, 17.3, 3.6), (mx + .6, 17.8, 4.2), 'plastic:#a3503f', skip=('south',))
    q = [(g1, h1, 3.1), (g1, h0, 3.1), (g0, h0, 3.1), (g0, h1, 3.1)]
    shards(s, q, n + 3, 6, .32, .3) if broken else s.quad(q, 'glass', on=clear(n + 2, .13 if on else .26, crack=(.3, .7) if n == 1 and not on else None, gleam_=False), detail=2)

    # trays: the upper full of balls, the lower with its lever, the wheel one held for hours
    def scoop(p):
        p.lay('#26282a', p.box(1.4, 1.4, p.w - 1.4, p.h - 1.2, .4)), p.lift(-p.box(1.4, 1.4, p.w - 1.4, 2.4, .3) * .1)
        _balls(p, 2, 2, p.w - (2 if not broken else p.w * .55), p.h - 1.4, n, .86 if not broken else .5)
    s.box((x0 + .2, 11.7, 2.0), (x1 - .2, 13.6, 4.6), frame_, {'north': lambda p: (p.lay(tone(g['trim']), p.box(2, p.h * .55, p.w - 2, p.h * .55 + .9, .2) * .9, .6), scratch(p, 4, 1, 12, 2.4, '#c9c5b4', .4, .5), grimy(p, .8)), 'up': scoop}, skip=('south',))
    s.cyl('y', (mx, 2.9), .95, 13.6, 14.0, 'glow:#c9705a' if on else 'plastic:#8c4a40', sides=8, r2=.75, caps=(False, True), lit=13 if on else 0)
    if broken:                                                          # the lower tray hangs by one corner
        with s.turned(('z', -7, (x1 - .4, 11, 3.4)), ('x', 10, (0, 11.4, 4.4)), move=(0, -.25, 0)): s.box((4.2, 9.5, 1.8), (x1 - .4, 11.3, 4.4), frame_, {'up': scoop, 'north': lambda p: (dust(p, much=.3), scratch(p, 3, 1, 14, 2, '#c9c5b4'))})
        s.box((x0 + .3, 9.1, 4.2), (x1 - .4, 11.6, 4.6), 'plastic:#1d1f21', only=('north',))
    else:
        s.box((4.2, 9.2, 1.8), (x1 - .4, 11.1, 4.6), frame_, {'up': scoop, 'north': lambda p: (dust(p, much=.3), p.lay('#1b1c1d', p.box(p.w * .42, p.h * .62, p.w * .58, p.h * .8, .2)))}, skip=('south', 'down'))
        s.box((x0 + .2, 9, 3.0), (4.2, 11.7, 4.6), frame_, skip=('south', 'down', 'up'))
        s.box((8.8, 10.9, 1.5), (9.8, 11.4, 1.8), 'chrome')
        s.cyl('z', (2.4, 10.2), 1.25, 2.2, 3.0, 'plastic:#2b2d2f', sides=10, caps=(True, False)), s.cyl('z', (2.4, 10.2), 1.35, 1.7, 2.2, 'chrome', sides=10, r2=1.35, caps=(True, True)), s.cyl('z', (2.4, 10.2), .95, 1.0, 1.7, 'plastic:#3a3d3f', sides=8, r2=.75, caps=(True, False))
        s.box((2.1, 11.2, 1.6), (2.6, 11.9, 2.1), 'plastic:#a3503f')
    # beside it the slot that ate thousand-yen notes
    def feeder(p):
        w = p.w
        p.lay('#15191a', p.box(1, p.h * .16, w - 1, p.h * .16 + 1.2, .1)), p.lift(p.box(.8, p.h * .16 - .9, w - .8, p.h * .16, .1) * .16)
        for i, c in enumerate(('#a3503f', '#9fae7f', '#b09a63')):
            p.lay(tone(c), p.disc(w / 2, p.h * (.30 + .07 * i), .9, .2), .8 if on else .4)
        panel(p, 1, p.h * .55, w - 1, p.h * .55 + 5, '#1b1f20', -.12), label(p, .9, p.h * .74, w - .9, p.h * .86, 'yellow', 'dark', 2), weep(p, (w * .4,), p.h * .2, (5, 12), strength=.4), bolts(p, .8, r=.4)
    s.box((13.5, 9, 3.4), (15.6, 25.2, 6.2), 'enamel:#8b8f8a', {'north': feeder}, skip=('down', 'south'))
    s.box((13.8, 10.2, 2.7), (15.3, 11.0, 3.4), 'chrome', skip=('south',))

    # over the machines: a board on through the row, on each its number, its counter and its lamp
    run(s, (0, 25.4, 4.2), (16, 31.2, 6.2), 'plastic:#6b3f3b', {'north': lambda p: (p.lay(tone('#a88c54'), np.maximum(p.box(-1, .8, p.w + 1, 1.7, .1), p.box(-1, p.h - 1.8, p.w + 1, p.h - .9, .1)) * .85, .5), dust(p, much=.4)), 'up': lambda p: dust(p, much=.8)}, skip=('south',))
    run(s, (0, 31.2, 3.6), (16, 31.8, 16), 'plastic:#4f4a44', {'up': lambda p: dust(p, much=.85), 'north': lambda p: p.lift(step(p.y, .6, .1) * .1)})

    def counter(p):
        w, h = p.w, p.h
        panel(p, 1, 1, w - 1, h * .56, '#1a1413' if not on else '#20100e', -.1)
        if not on: digits(p, '3', 3, 2, 6, None), digits(p, '128', w - 20, 2, 6, None)
        for i, x in enumerate((w * .14, w * .32, w * .50)): p.lay(tone(('#a3503f', '#9fae7f', '#b09a63')[i]), p.box(x, h * .68, x + 3.4, h * .84, .3), .75 if on else .45)
        p.lay(DUST, np.clip(p.cloud(8, 'film', octaves=3) - .4, 0, 1) * (.2 if on else .6), .5)
        if broken: [scratch(p, w * .3, h * .3, w * .3 + math.cos(i * 1.3) * 9, h * .3 + math.sin(i * 1.3) * 7, '#8c918c', .5, .8) for i in range(6)]
    with s.turned(('z', 6 if broken else 0, (11.4, 29.6, 3.4))):
        s.box((2.6, 26.2, 3.1), (12.2, 29.8, 4.2 if not broken else 4.1), 'plastic:#25282a', {'north': counter}, skip=('south',) if not broken else (), detail=2, lit=0)
    if on: s.quad([(11.9, 29.5, 3.0), (11.9, 27.8, 3.0), (2.9, 27.8, 3.0), (2.9, 29.5, 3.0)], 'plastic:#20100e', on=lambda p: (p.fill('#20100e'), digits(p, '3', 2, 0, p.h, '#e8806a', '#3a1f1b'), digits(p, '128', p.w - 19, 0, p.h, '#e8806a', '#3a1f1b')), detail=2, lit=13)
    s.box((12.7, 26.6, 3.7), (15.7, 29.4, 4.2), 'enamel:#b9b39c', skip=('south', 'north'), detail=2)
    for i, no in enumerate(NUMBERS):                                    # numbered along the row
        with s.only(every=('x', len(NUMBERS), i)):
            s.box((12.7, 26.6, 3.7), (15.7, 29.4, 4.2), 'enamel:#b9b39c', {'north': lambda p, no=no: (frame(p, 1, 1, p.w - 1, p.h - 1, .5, .10), text(p, no, p.w / 2, -.4, p.h + .6, '#6d2f28', anchor='middle', worn=.03, squeeze=.86))}, only=('north',), detail=2, hollow=True)
    lens = ('#83453b', '#a08848', '#4c6a7a')[n]
    s.box((5.2, 29.8, 3.2), (9.6, 30.3, 4.2), 'plastic:#25282a', skip=('south', 'down'))
    hot = on and n == 1
    s.cyl('x', (30.3, 4.2), 1.25, 5.6, 9.2, f'glow:{lens}' if hot else f'plastic:{lens}', sides=8, on=lambda p: (p.lift(p.every(2, .9, 'x', 0) * -.11), None if hot else p.lay(DUST, .32 + .3 * (p.cloud(6, 'dl', octaves=2) - .5), .45)), lit=13 if hot else 0)
    if broken:                                                          # balls all over the ledge and the floor
        r = np.random.default_rng(seed_of('spilt', n))
        for i in range(16):
            x, z = (.8 + 2.8 * i, 1.3) if i < 5 else (.6 + 1.3 * (i - 5), -.6)
            x, z = x + r.random() * (2 if i < 5 else .7), z + r.random() * (.5 if i < 5 else 4)
            y = 9.0 if i < 5 else 0
            s.box((x, y, z), (x + .5, y + .5, z + .5), 'chrome' if r.random() > .3 else 'rust', skip=('down',))
        s.tube([(x0 + 1, 22, 3.8), (x0 + .4, 19.4, 2.6), (x0 + 1.2, 17, 2.9), (x0 + .6, 15.4, 3.4)], .14, 'rubber', sides=3, ends=False)
    return s


@makes('pachinko_machine')
def pachinko_machine(k):
    tall(k, 'pachinko_machine', {x: [_pachinko(x, n) for n in range(3)] for x in ('off', 'on', 'broken')})
    k.shape('pachinko_machine', {'half=lower': [(0, 0, 4, 16, 8, 16), (0, 8, 2, 16, 16, 16)], 'half=upper': [(0, 0, 3, 16, 16, 16)]})


@makes('chest_freezer')
def chest_freezer(k):
    looks(k, 'chest_freezer', {'': [_chest(0), _chest(1)]})


def _chest(n: int) -> Solid:
    """An ice-cream chest: two sliding lids, one pushed back over the other; or shut, with a carton put down on it."""
    s = Solid('chest_freezer' + ('_b' if n else ''), dirt=.95)
    white, inner = 'enamel:#b9bab0', 'plastic:#a9aca4'

    def front(p):
        band(p, 5, 9.4, '#5d7f8a', .22), band(p, 9.4, 10.2, '#a3554a', .22)
        dent(p, 42 if p.w > 40 else 20, 14, 6, .08), weep(p, (3, 28), 13, (4, 9), strength=.55)
        vent(p, 3, p.h - 5, p.w * .45, p.h - 1, 1.7)
    wall = lambda inside: {inside: inner, 'all': white}
    s.box((.4, 1.6, .6), (15.6, 12.4, 1.8), wall('south'), {'north': front})
    s.box((.4, 1.6, 14.2), (15.6, 12.4, 15.4), wall('north'), {'south': lambda p: (panel(p, 3, 6, p.w - 3, p.h - 2, '#4a4e4d', -.1), vent(p, 5, 8, p.w - 5, p.h - 4, 2.6), seam(p, 0, 4, p.w, 4))})
    side = lambda p: (band(p, 5, 9.4, '#5d7f8a', .22), band(p, 9.4, 10.2, '#a3554a', .22), weep(p, (6, 22), 12, (4, 8), strength=.4))
    s.box((.4, 1.6, 1.8), (1.6, 12.4, 14.2), wall('east'), {'west': side}), s.box((14.4, 1.6, 1.8), (15.6, 12.4, 14.2), wall('west'), {'east': side})
    s.box((1.6, 1.6, 1.8), (14.4, 4.6, 14.2), {'up': inner, 'all': white}, {'up': lambda p: (p.lay('#5b432c', p.patches(.42, 13, 'melt', edge=.12) * .85), p.lay('#c4cbc6', p.patches(.12, 9, 'rime', edge=.2) * .5))}, skip=('north', 'south', 'east', 'west'))
    s.quad([(12.6, 9.6, .48), (12.6, 6.4, .48), (3.4, 6.4, .48), (3.4, 9.6, .48)], 'enamel:#b9bab0', lambda p: (text(p, 'アイス', p.w / 2, .6, 11, '#8a463c', anchor='middle', worn=.14, gap=1)), detail=2)
    # rounded rim: a grey bead that stands out all round
    for lo, hi in (((0, 12.2, .2), (16, 13.2, 1.6)), ((0, 12.2, 14.4), (16, 13.2, 15.8)), ((0, 12.2, 1.6), (1.4, 13.2, 14.4)), ((14.6, 12.2, 1.6), (16, 13.2, 14.4))): s.box(lo, hi, 'plastic:#7d8483', {'up': dust})

    def lid(x0, y, seed, **kw):
        x1 = x0 + 7.2
        for z in (1.2, 14): s.box((x0, y, z), (x1, y + .5, z + .8), 'plastic:#5c6566')
        for x in (x0, x1 - .8): s.box((x, y, 2), (x + .8, y + .5, 14), 'plastic:#5c6566')
        s.quad([(x0 + .8, y + .3, 2), (x0 + .8, y + .3, 14), (x1 - .8, y + .3, 14), (x1 - .8, y + .3, 2)], 'glass', on=clear(seed, down=False, **{'dirt': .3, **kw}), both=True, detail=2)
    if n == 0:
        lid(7.8, 13.2, 2), lid(5.2, 13.75, 6)
        s.box((6.6, 13.9, .8), (9.4, 14.5, 1.2), 'plastic:dark')
        ware(s, 2.4, 6.2, 4.6, 8.4, 13, 2.6, 2, ('#7f97a0', '#b58884'), 3)     # what melted: tubs, wrappers
        tin(s, (4, 4.6, 5), '#b58884', 1.3, 1.8)
    else:
        lid(7.9, 13.2, 3, dirt=.55), lid(.9, 13.75, 8, dirt=.5, crack=(.42, .3))
        s.box((8.1, 13.7, 5.4), (8.7, 14.3, 9.8), 'plastic:dark'), s.box((6.6, 14.25, 6.4), (7.2, 14.8, 10.8), 'plastic:dark')
        carton(s, (11.9, 13.72, 9.6), (5.4, 3.8, 5.2), 14, brand='#6d8891', crushed=1)
        packet(s, (4.4, 14.3, 4.6), '#8e4a3e', (2.4, 3.6), 32)
    tin(s, (11.2, 4.6, 9), '#7f97a0', 1.3, 1.8, lying=40)
    packet(s, (8.8, 4.65, 4.8), '#8e4a3e', (2.2, 3.4), 65)
    for x in (2, 14):
        for z in (3, 13): castor(s, x, z, 1.6)
    return s


@makes('cash_register_counter')
def cash_register_counter(k):
    looks(k, 'cash_register_counter', {'': [_till(0), _till(1)]})


def _till(n: int) -> Solid:
    """A checkout: the customer to the north, the cashier's drawer and screen to the south. The second was closed before the
    end: its sign is out, somebody's basket still on the plate, the screen torn off its foot."""
    s = Solid('cash_register_counter' + ('_b' if n else ''))
    lam = 'plastic:#a8a28f'

    def front(p):
        band(p, 3, 5.6, '#8a4a40', .2), band(p, 6.2, 7, '#8a4a40', .2)
        seam(p, 17, 0, 17, p.h), scratch(p, 4, 13, 12, 12.4), weep(p, (25,), 7, (4, 9), colour=GRIME, strength=.4)
    s.box((1, 0, 3.6), (15, 1.4, 14.4), 'plastic:dark', skip=('up',))
    s.box((.4, 1.4, 2.6), (15.6, 10.4, 15), lam, {'north': front, 'west': lambda p: band(p, 3, 5.6, '#8a4a40', .2), 'east': lambda p: band(p, 3, 5.6, '#8a4a40', .2),
        'south': lambda p: (panel(p, 3, 2, 15, p.h - 2, '#2b2f30', -.12), seam(p, 3, 9, 15, 9, 1, -.1), frame(p, 18, 2, p.w - 3, 9), panel(p, 22, 4.6, 26, 5.8, 'silver', .1))}, skip=('up',))
    s.box((.2, 7.5, 2), (15.8, 8.5, 2.6), 'rubber', {'north': lambda p: (p.lift(p.box(-1, .5, p.w + 1, 1.1, .1) * .08), scratch(p, 9, .4, 14, 1.4, '#8a8a82'))}, skip=('south',))     # carts knock against this
    s.box((0, 10.4, 2), (16, 11.2, 16), 'steel', {'up': lambda p: (dust(p, (9, 15, 28, 28), much=.35), seam(p, 0, 12.8, p.w, 12.8))})
    # belt between two rails, a plate of scanner glass
    s.box((5.2, 11.2, 2.8), (15.8, 11.6, 7.8), 'rubber', {'up': lambda p: (seam(p, 13, 0, 13, p.h, .8, .16), p.lift(p.every(3, .6, 'x') * .02), scratch(p, 2, 7, 9, 6, '#5a5d5d'))})
    for z in (2.3, 7.8): s.box((.2, 11.2, z), (15.8, 11.9, z + .5), 'zinc')
    s.box((.6, 11.2, 2.8), (4.8, 11.5, 7.8), 'zinc', {'up': lambda p: (panel(p, 1.4, 2, p.w - 1.4, p.h - 2, '#20282b', -.12), p.lay('#9c3b32', p.box(2.2, p.h / 2 - .3, p.w - 2.2, p.h / 2 + .3, .1) * .9), p.lay('#9c3b32', p.box(p.w / 2 - .3, 3, p.w / 2 + .3, p.h - 3, .1) * .9))})
    # the till: drawer left open and empty, keys, a tilted screen, the customer's little display on its pole
    s.box((4.4, 11.2, 8.8), (13, 13, 14.6), 'plastic:#8f8c7f', {'north': lambda p: (vent(p, 3, 1, 10, p.h - .6, 1.2), label(p, p.w - 7, .6, p.w - 2, p.h - .4, 'white', 'dark', 1))})
    s.box((5, 11.4, 14.6), (12.4, 12.7, 16.9), 'plastic:#4b4f4e', {'up': lambda p: (panel(p, .8, .8, p.w - .8, p.h - .8, '#1d2122', -.1), [seam(p, x, 1, x, p.h - 1, .5, -.12) for x in (4, 7.4, 11)])})
    if n == 0:
        with s.turned(('x', 14, (0, 13, 14.6))):
            s.box((5.2, 13, 10.6), (12.2, 13.6, 14.4), 'plastic:#75736a', {'up': lambda p: [patch(p, 1.2 + i * 1.75, 1 + j * 1.6, 2.4 + i * 1.75, 2.1 + j * 1.6, 'red' if (i, j) == (6, 2) else 'blue' if i == 6 else 'cream', 0, .7) for i in range(7) for j in range(4)]})
        s.box((8, 13, 9.6), (9.4, 15, 10.4), 'plastic:dark')
        with s.turned(('x', -16, (0, 14.4, 10)), ('y', 9, (8.7, 0, 10))):
            s.box((5.6, 14, 9.6), (11.8, 18, 10.3), 'plastic:#8f8c7f', {'south': lambda p: (screen(p, 1, 1, p.w - 1, p.h - 1, '#1c2628'), scratch(p, 3, 6, 9, 2, '#8ea0a0', .5, .6))})
    else:
        with s.turned(('y', 17, (0, 0, 0)), ('z', 5, (0, 0, 0)), move=(8.9, 13.35, 11.8)):
            s.box((-3.1, 0, -2.1), (3.1, .7, 2.1), 'plastic:#8f8c7f', {'up': lambda p: (screen(p, 1, 1, p.w - 1, p.h - 1, '#1c2628'), scratch(p, 3, 6, 9, 2, '#8ea0a0', .5, .6), scratch(p, 6, 4, 8, 7, '#8ea0a0', .5, .6))})
        s.box((8, 13, 9.4), (9.4, 13.8, 10.1), 'plastic:dark'), s.tube([(8.6, 13.7, 9.7), (7.8, 14.8, 9.2), (6.6, 14.2, 9.8)], .14, 'rubber', sides=3, ends=False)
        # out of service
        with s.turned(('y', -7, (11, 0, 5))):
            s.box((7.9, 11.6, 4.5), (14.1, 15.2, 4.9), 'enamel:#b3aea0', {'north': lambda p: (p.lay(tone('#8a4a40'), p.box(1, 1, p.w - 1, p.h - 1, .2) * .95), text(p, '休止中', p.w / 2, p.h / 2 - 6, 11.4, 'cream', anchor='middle', worn=.07, gap=.6)), 'south': None}, detail=3)
            s.box((8.4, 11.6, 4.9), (13.6, 12, 6.4), 'plastic:dark')
        c = 'plastic:#6c443b'                                           # the basket
        with s.turned(('y', 9, (3.4, 0, 5.2))):
            for q in (((6, 3.2), (1, 3.2)), ((1, 7.2), (6, 7.2)), ((1, 3.2), (1, 7.2)), ((6, 7.2), (6, 3.2))):
                (x0, z0), (x1, z1) = q
                s.quad([(x0, 14.4, z0), (x0, 11.95, z0), (x1, 11.95, z1), (x1, 14.4, z1)], c, on=mesh(2, 1, 1), both=True)
            for lo, hi in (((.8, 14.4, 3), (6.2, 14.9, 3.4)), ((.8, 14.4, 7), (6.2, 14.9, 7.4)), ((.8, 14.4, 3.4), (1.2, 14.9, 7)), ((5.8, 14.4, 3.4), (6.2, 14.9, 7))): s.box(lo, hi, c)
            s.quad([(1, 11.95, 3.2), (1, 11.95, 7.2), (6, 11.95, 7.2), (6, 11.95, 3.2)], c)
            s.tube([(1, 14.8, 5), (1.3, 16.6, 4.4), (5.7, 16.6, 4.4), (6, 14.8, 5)], .2, 'zinc', sides=3, ends=False)
        tin(s, (2.6, 11.98, 5.8), '#5f7a55', .85, 2.1), packet(s, (4.5, 12, 4.8), '#b08f45', (2.4, 3), 40)
    s.cyl('y', (2.6, 11), .35, 11.2, 15.4, 'chrome', sides=6, caps=(False, False))
    s.box((.8, 15.2, 10.5), (4.4, 16.8, 11.6), 'plastic:#4b4f4e', {'north': lambda p: screen(p, .7, .7, p.w - .7, p.h - .7, '#22302a')})
    s.box((13.6, 11.2, 9.4), (15.2, 12.2, 12.4), 'plastic:dark', {'up': lambda p: (screen(p, .5, .6, p.w - .5, 2, '#3a4a44'), [patch(p, .6 + i, 2.8 + j, 1.2 + i, 3.4 + j, 'cream', 0, .7) for i in range(2) for j in range(3)])})
    # bags still on their hooks
    s.tube([(10, 10.2, 2.6), (10, 10.2, 1.7), (10, 10.7, 1.4)], .2, 'chrome', sides=3), s.tube([(13.6, 10.2, 2.6), (13.6, 10.2, 1.7), (13.6, 10.7, 1.4)], .2, 'chrome', sides=3)
    if n == 0: s.quad([(14.2, 10.3, 1.6), (14.4, 4.6, 1.8), (9.2, 4.4, 1.7), (9.4, 10.3, 1.6)], 'plastic:#b7b4a6', on=_shop_bag, both=True, detail=2)
    return s


def _shop_bag(p):
    """A thin white carrier bag: two handles, a green leaf in a ring, creases where it hangs."""
    c, w = '#64805f', p.w
    p.lift((p.cloud(6, 'crease', octaves=3, stretch=4) - .5) * .2)
    p.lay(tone(c), np.clip(p.disc(w / 2, p.h * .62, w * .27) - p.disc(w / 2, p.h * .62, w * .2), 0, 1) * .9)
    p.lay(tone(c), np.minimum(p.disc(w * .44, p.h * .68, w * .15), p.disc(w * .56, p.h * .56, w * .15)) * .95)
    p.lay(tone(c), p.box(w * .2, p.h * .88, w * .8, p.h * .92, .1) * .8)
    line = p.h - 1.5 + (p.cloud(5, 'hem', octaves=2) - .5) * 3
    p.cut(np.maximum(p.box(w * .3, -1, w * .7, p.h * .27, .1), p.y > line))


@makes('commercial_safe')
def commercial_safe(k):
    s = Solid('commercial_safe')
    green, edge = 'paint:#46544c', 'paint:#3b4742'

    def door(p):
        panel(p, 2.2, 2.2, p.w - 2.2, p.h - 2.2, up=.1), seam(p, 1.4, 1.4, p.w - 1.4, 1.4, .5, -.12), seam(p, 1.4, p.h - 1.4, p.w - 1.4, p.h - 1.4, .5, -.12)
        for x, y in ((8.6, 6.4), (10.6, 5.2), (7.6, 8.4)):               # where someone tried a drill
            p.lay('#15191a', p.disc(x, y, .8)), p.lift(p.disc(x - .3, y - .4, 1.3) * .1)
        p.lay('#1f2223', np.clip(p.disc(7.8, 7, 4.5, 6) * .5, 0, 1)), scratch(p, 5, 13, 12, 9), scratch(p, 6, 14.4, 10, 12)
    s.box((1.2, 1, 3), (14.8, 14, 15), green, {'up': lambda p: (dust(p, (5, 4, 15, 13)), frame(p, 2, 2, p.w - 2, p.h - 2, .5, -.1)), 'side': lambda p: (seam(p, 2, 2, p.w - 2, 2, .5, -.1), weep(p, (5, 17), 3, (6, 16), strength=.35)),
        'south': lambda p: (bolts(p, 3), label(p, 9, 6, 17, 11.6, '#a39a7a', 'dark', 2)), 'north': lambda p: p.lift(-p.box(1.2, 1.2, p.w - 1.2, p.h - 1.2, .4) * .16)}, skip=('down',))
    s.box((2.4, 2.2, 1.7), (13.6, 12.8, 3), edge, {'north': door})
    for y in (3.4, 9.4): s.cyl('y', (14.1, 2.7), .75, y, y + 2.6, 'steel', sides=8)
    # dial with its ring of ticks, the three-armed wheel, the maker's plate
    s.cyl('z', (6, 9.4), 1.7, 1.2, 1.7, 'chrome', sides=12, cap=lambda p: (p.lift(-(p.disc(p.w / 2, p.h / 2, 2.9) - p.disc(p.w / 2, p.h / 2, 2.2)) * .2), p.lay('#22282a', p.disc(p.w / 2, p.h / 2, 2) * .85)), caps=(True, False))
    s.cyl('z', (6, 9.4), .7, .6, 1.2, 'chrome', sides=8, caps=(True, False))
    s.cyl('z', (6, 5.6), .8, .5, 1.7, 'plastic:#7f7150', sides=8, caps=(True, False))
    for a in (100, 220, 340):
        dx, dy = math.cos(math.radians(a)), math.sin(math.radians(a))
        s.tube([(6 + dx * .5, 5.6 + dy * .5, 1), (6 + dx * 2.4, 5.6 + dy * 2.4, .8)], .3, 'plastic:#7f7150')
        s.cyl('z', (6 + dx * 2.6, 5.6 + dy * 2.6), .5, .4, 1.2, 'plastic:#7f7150', sides=6, caps=(True, True))
    s.box((8.8, 10.6, 1.5), (12.4, 11.9, 1.7), 'plastic:#7f7150', {'north': lambda p: (bolt(p, .8, p.h / 2, .5), bolt(p, p.w - .8, p.h / 2, .5), p.lay('#3b2f1a', p.box(1.8, 1, p.w - 1.8, 1.5, .1) * .7))})
    for x in (1.6, 12.4):
        for z in (3.4, 12.6): s.box((x, 0, z), (x + 2, 1, z + 2), 'iron', skip=('up', 'down'))
    k.prop('commercial_safe', s)


def _atm(state: str) -> Solid:
    """A cash machine, a head higher than its block: screen under a hood, keys on a ledge, cheeks that keep eyes off."""
    s = Solid(f'atm_kiosk_{state}', dirt=.95)
    on, broken = state == 'on', state == 'broken'
    grey, blue = 'enamel:#9ea29b', 'enamel:#4d6878'

    def rear(p):
        frame(p, 3, 5, p.w - 3, p.h - 6), vent(p, 7, 9, p.w - 7, 16, 2.2), panel(p, p.w - 7, 24, p.w - 5, 28, 'silver', .1), weep(p, (6, 20), 6, (8, 18), strength=.35), label(p, 6, 30, 14, 36, 'white', 'dark', 2)
    flank = lambda p: (weep(p, (4, 18), p.h - 14, (5, 12), strength=.45), dent(p, p.w * .5, p.h * .7, 5, .06), seam(p, 0, p.h - 17.5, p.w, p.h - 17.5))
    s.box((1.6, 0, 3), (14.4, 1, 14.6), 'iron', skip=('up',))
    s.box((1, 1, 6), (15, 23, 15), {'north': 'plastic:#4b5152', 'all': grey}, {'south': rear, 'side': flank, 'up': dust, 'north': None})
    # the lower cabinet with its lock, or its door prised open on an empty cassette bay
    def low(p):
        frame(p, 2, 2.4, p.w - 2, p.h - 1.4), panel(p, p.w - 6, 7, p.w - 4, 9.4, 'silver', .12), scratch(p, 6, 11, 11, 8)
        if broken: panel(p, 3, 3.4, p.w - 3, p.h - 2.4, '#1b2021', -.16)
    s.box((1, 1, 2.4), (15, 9.2, 6), grey, {'north': low, 'west': flank, 'east': flank}, skip=('south',))
    with s.turned(('x', -24, (0, 9.2, 2.4))):                           # the ledge with the keys
        s.box((1.05, 8.4, 2.4), (14.95, 9.2, 6.6), 'plastic:#5c6262', {'up': lambda p: (panel(p, 9, 1.4, 18, p.h - 1, 'silver', .1), [patch(p, 10 + i * 2, 2.1 + j * 1.5, 11.3 + i * 2, 3.1 + j * 1.5, ('white', 'white', 'white', 'red')[i], 0, .75) for i in range(4) for j in range(4)],
            panel(p, 2, 3, 6.6, 4.4, 'dark', -.1), panel(p, 20.6, 2.6, 26, 4.2, 'dark', -.1))})
    for x0, x1 in ((1, 2), (14, 15)):                                   # cheeks
        s.box((x0, 9.2, 2.6), (x1, 20, 6), {'all': grey}, {'west': lambda p: weep(p, (3,), 0, (6, 12), strength=.4), 'east': None})
    s.box((2, 11, 5.2), (14, 12.6, 6), 'plastic:#5c6262', {'north': lambda p: [(panel(p, x, .7, x + 7, 2.2, '#15191a', -.1), p.lay('#7fae7a', p.box(x, 2.5, x + 7, 2.9, .1) * .9) if on else None) for x in (2, 14)]})

    def glass(p):
        if on:
            screen(p, 0, 0, p.w, p.h, '#28454f'), band(p, 0, 3, '#7ea4ad', 0, .7), text(p, 'ようこそ', p.w / 2, 3.4, 9, '#c9dcd8', anchor='middle', worn=0)
            for i in range(4): panel(p, 3 + (i % 2) * (p.w / 2), 13.6 + i // 2 * 5, p.w / 2 - 3 + (i % 2) * (p.w / 2), 17 + i // 2 * 5, '#7ea4ad', .1)
        else:
            screen(p, 0, 0, p.w, p.h, '#1a2224')
            if broken:
                for a, n in ((.4, 1.1), (1.5, .8), (2.7, .8), (3.8, 1), (5.2, .8)): scratch(p, 16, 9, 16 + math.cos(a) * 22 * n, 9 + math.sin(a) * 18 * n, '#8ea0a0', .6, .7)
                p.lay('#0c1011', p.disc(16, 9, 3, 1))
    s.box((2, 12.6, 5.6), (14, 13.2, 6), 'plastic:dark'), s.box((2, 13.2, 5.6), (2.8, 19.4, 6), 'plastic:dark'), s.box((13.2, 13.2, 5.6), (14, 19.4, 6), 'plastic:dark')
    s.quad([(13.2, 19.2, 5.85), (13.2, 13.2, 5.85), (2.8, 13.2, 5.85), (2.8, 19.2, 5.85)], 'plastic:dark', on=glass, lit=13 if on else 0, detail=2)
    if broken: s.box((11.8, 12.8, 5.4), (12.8, 13.1, 5.6), 'glow:#b0604e', skip=('south',), lit=11)       # out of order, it says
    # hood and its sign, a lens under it
    s.box((1, 20, 1.6), (15, 23, 6), blue, {'up': dust, 'side': lambda p: weep(p, (4,), 0, (3, 5))}, skip=('south', 'north'))
    s.box((1, 20, 1), (15, 23, 1.6), 'glow:#7d9fae' if on else blue, {'north': lambda p: (text(p, 'ATM', p.w * .3, .6, 10.6, 'white', anchor='middle', worn=.04, gap=.6), text(p, '現金', p.w * .74, .8, 10, 'cream', anchor='middle', worn=.03))}, detail=2, lit=12 if on else 0)
    s.cyl('y', (8, 4), .9, 19.4, 20, 'plastic:black', sides=8, r2=1.1, caps=(True, False))
    s.box((3.4, 20, 2.4), (6.4, 20.02, 3.4), 'plastic:grey', only=())
    if broken:
        with s.turned(('y', -52, (14.6, 0, 2.2)), ('z', 4, (14.6, 1, 2.2))):
            s.box((2, 2, 1.7), (14.6, 8.6, 2.3), grey, {'north': lambda p: (panel(p, p.w - 6, 6, p.w - 4, 8.4, 'silver', .12), scratch(p, 2, 9, 9, 5)), 'south': lambda p: ribs(p, 8, 1.6)})
        for i, (x, z, a) in enumerate(((5, .6, 20), (3.4, 1.8, -35), (7.6, 1.4, 70))):
            with s.turned(('y', a, (0, 0, 0)), move=(x, .06 + i * .05, z)):
                s.quad([(-1.4, 0, -.7), (-1.4, 0, .7), (1.4, 0, .7), (1.4, 0, -.7)], 'paper', lambda p: (panel(p, .8, .8, p.w - .8, p.h - .8, '#8d9a80', .05, t=.6), p.lay('#5f6b56', p.disc(p.w * .72, p.h / 2, .8))))
    return s


@makes('atm_kiosk')
def atm_kiosk(k):
    k.states('atm_kiosk', {f'state={x}': _atm(x) for x in ('on', 'off', 'broken')})


# --- What stands about ---------------------------------------------------------------------------------------------


def _cart(s: Solid) -> None:
    """A wire basket on a tube frame that runs back under it, red grips, a flap for a child's seat."""
    a, b, y0, y1 = (3.8, 12.2), (2.7, 13.3), 5.4, 12.4                   # the basket is wider at its rim
    z0, z1, f0, f1 = 3.4, 12.4, 1.6, 13.2
    wire = mesh(5, 1.5, 1.5)
    s.quad([(b[1], y1, f0), (a[1], y0, z0), (a[0], y0, z0), (b[0], y1, f0)], 'chrome', on=wire, both=True, detail=2)
    s.quad([(b[0], y1, f1), (a[0], y0, z1), (a[1], y0, z1), (b[1], y1, f1)], 'chrome', on=wire, both=True, detail=2)
    s.quad([(b[0], y1, f0), (a[0], y0, z0), (a[0], y0, z1), (b[0], y1, f1)], 'chrome', on=wire, both=True, detail=2)
    s.quad([(b[1], y1, f1), (a[1], y0, z1), (a[1], y0, z0), (b[1], y1, f0)], 'chrome', on=wire, both=True, detail=2)
    s.quad([(a[0], y0, z0), (a[0], y0, z1), (a[1], y0, z1), (a[1], y0, z0)], 'chrome', on=wire, both=True, detail=2)
    for x in b: s.box((x - .3, y1 - .3, f0 - .3), (x + .3, y1 + .3, f1 + .3), 'chrome')
    for z in (f0, f1): s.box((b[0] + .3, y1 - .3, z - .3), (b[1] - .3, y1 + .3, z + .3), 'chrome', skip=('west', 'east'))
    for x in (3, 13):
        s.tube([(x, 13.6, 15), (x, 9, 14.4), (x, 4.2, 13.6), (x, 2.4, 11), (x, 2.2, 3)], .38, 'zinc')
    s.box((3, 2, 6.6), (13, 2.6, 7.2), 'zinc', skip=('west', 'east')), s.box((3, 5, 12.8), (13, 5.4, 13.3), 'zinc', skip=('west', 'east'))
    s.cyl('x', (13.8, 15), .6, 2.4, 13.6, 'plastic:#8f4238', sides=8, on=lambda p: p.lay(tone('cream'), p.box(-1, p.h * .3, p.around, p.h * .7, .3) * (int(p.left / p.w) == 3) * .7, .6))
    s.quad([(4.2, 12, 11.4), (4.4, 7.6, 12), (11.6, 7.6, 12), (11.8, 12, 11.4)], 'plastic:#8f4238', on=lambda p: p.cut(np.maximum(p.box(3, 5.6, 6.4, p.h - 1, .2), p.box(p.w - 6.4, 5.6, p.w - 3, p.h - 1, .2))), both=True)
    for x in (3, 13):
        for z in (3.4, 11):
            with s.turned(('y', 38 if (x, z) == (3, 3.4) else -14 if x > 5 and z < 5 else 0, (x, 0, z))): castor(s, x, z, 2.2)


@makes('shopping_cart')
def shopping_cart(k):
    up = Solid('shopping_cart')
    _cart(up)
    up.quad([(9.6, 9.4, 4.8), (10.6, 5.6, 4.2), (5.4, 5.6, 4.4), (6, 9, 5.4)], 'plastic:#b7b4a6', on=_shop_bag, both=True)
    up.quad([(10.6, 8.6, 7.8), (10.6, 5.6, 4.2), (9.6, 9.4, 4.8), (9.4, 8.2, 8)], 'plastic:#b7b4a6', both=True)
    tin(up, (6.4, 5.5, 9.2), '#8a4038', lying=25)
    down = Solid('shopping_cart_b')
    with down.turned(('z', 90, (8, 0, 0)), ('y', 9, (8, 0, 8)), move=(6.4, 5.3, 0)): _cart(down)
    down.quad([(3.4, .1, 3), (2.4, .1, 7), (6.8, .12, 7.6), (7.2, .1, 3.4)], 'plastic:#b7b4a6', on=_shop_bag)
    looks(k, 'shopping_cart', {'': [up, down]})


@makes('security_eas_gate')
def security_eas_gate(k):
    """Two pedestals one walks between: loops of aerial in a white frame, a lamp on top; one was leant on."""
    s = Solid('security_eas_gate')
    white, dark = 'plastic:#b3b4aa', 'plastic:#3a4042'

    def one(live):
        s.box((.4, 0, 2.4), (3.2, .7, 13.6), 'iron', {'up': lambda p: bolts(p, 1.3)}, skip=('down',))
        s.box((1, .7, 3), (2.6, 7.4, 13), white, {'side': lambda p: (seam(p, 0, p.h - 3.4, p.w, p.h - 3.4), scratch(p, 3, 6, 10, 5.2), scratch(p, 5, 7.4, 9, 7.8), p.lift(-p.box(-1, p.h - 3, p.w + 1, p.h, .3) * .05))})
        for z in (3, 11.9): s.box((1.3, 7.4, z), (2.3, 19.6, z + 1.1), white, skip=('up', 'down'))
        s.box((1.3, 20.5, 4.9), (2.3, 21.6, 11.1), white)
        for a, z in ((45, 3.55), (-45, 12.45)):                         # its rounded shoulders
            with s.turned(('x', a, (1.8, 19.5, z))): s.box((1.38, 19.2, z - .5), (2.22, 21.9, z + .5), white, skip=('up', 'down'))
        # two loops of aerial cable on clips; the shop's plate between
        for y0, y1 in ((8.2, 12.6), (15, 19.6)):
            c = y1 > 16
            loop(s, [(1.8, y0, 5.2), (1.8, y0, 10.8), (1.8, y1 - 1.5 * c, 10.8), (1.8, y1, 10.8 - 1.2 * c), (1.8, y1, 5.2 + 1.2 * c), (1.8, y1 - 1.5 * c, 5.2)], .22, dark)
        for y in (10.4, 16.8):
            for z in (4.1, 10.8): s.box((1.45, y, z), (2.15, y + .5, z + 1.1), dark, skip=('north', 'south'))
        s.box((1.5, 13, 4.1), (2.1, 14.6, 11.9), 'enamel:#7d463d', {'side': lambda p: text(p, '防犯ゲート', p.w / 2, .5, p.h - 1, 'cream', anchor='middle', worn=.05, squeeze=.92, gap=.4)}, skip=('north', 'south'), detail=3)
        s.box((1.35, 21.6, 6.4), (2.25, 22.5, 9.6), 'glow:#a8564a' if live else 'plastic:#64403a', {'side': lambda p: p.lift(p.every(2, .7, 'x', 1) * -.05)}, lit=9 if live else 0)
    one(True)
    with s.turned(('z', -4, (14.4, 0, 8)), ('y', 180, (7.2, 0, 8)), move=(1.6, 0, 0)): one(False)
    k.prop('security_eas_gate', s)


@makes('display_showcase')
def display_showcase(k):
    looks(k, 'display_showcase', {'': [_showcase(False), _showcase(True)]})


def _showcase(smashed: bool) -> Solid:
    """A jeweller's counter: a wooden plinth with locked drawers, a glass box with cloth stands in it."""
    s = Solid('display_showcase' + ('_b' if smashed else ''))
    wood = 'timber:#7a624a'

    def drawers(p):
        for x in (1.6, p.w / 2 + .6): frame(p, x, 1.6, x + p.w / 2 - 2.4, p.h - 1.4), panel(p, x + 4.6, 5.6, x + 8.6, 6.8, '#8d7d58', .14), bolt(p, x + 6.6, 3.4, .7, 'silver')
        if smashed: scratch(p, 4, 3, 9, 7), scratch(p, 5, 8, 11, 7)
    s.box((1, 0, 1), (15, 1, 15), 'plastic:dark', skip=('up',))
    s.box((.3, 1, .3), (15.7, 7, 15.7), wood, {'north': drawers, 'south': lambda p: (seam(p, p.w / 2, 0, p.w / 2, p.h), frame(p, 3, 2, p.w / 2 - 2, p.h - 2)), 'west': lambda p: weep(p, (6, 20), 0, (4, 9), colour=GRIME, strength=.4), 'east': lambda p: weep(p, (11,), 0, (4, 9), colour=GRIME, strength=.4)}, skip=('up',))
    s.box((0, 7, 0), (16, 7.8, 16), 'zinc')
    s.box((.6, 7.4, .6), (15.4, 7.92, 15.4), 'cloth:#46505c', {'up': lambda p: (p.lay(DUST, (p.cloud(12, 'd', octaves=3)) * .4, .5), [p.lay('#33404e', p.box(x, y, x + 5, y + 4.4, .8) * .5) for x, y in ((4, 18), (13, 19), (21, 17))])}, only=('up',))
    for x in (.1, 15.4):
        for z in (.1, 15.4): s.box((x, 7.8, z), (x + .5, 13.5, z + .5), 'chrome', skip=('up', 'down'))
    for z in (.1, 15.4): s.box((.1, 13.5, z), (15.9, 14, z + .5), 'chrome')
    for x in (.1, 15.4): s.box((x, 13.5, .6), (x + .5, 14, 15.4), 'chrome')
    pane_ = lambda n, **kw: clear(n, .16, **kw)
    front, top = [(15.4, 13.5, .35), (15.4, 7.8, .35), (.6, 7.8, .35), (.6, 13.5, .35)], [(.6, 13.8, .6), (.6, 13.8, 15.4), (15.4, 13.8, 15.4), (15.4, 13.8, .6)]
    if smashed: shards(s, front, 1, 8, .5, .3), shards(s, [(x, 13.55, z) for x, _, z in top], 2, 9, .42, .25)
    else: s.quad(front, 'glass', on=pane_(1), both=True, detail=2), s.quad(top, 'glass', on=pane_(5, down=False), both=True, detail=2)
    s.quad([(.6, 13.5, 15.65), (.6, 7.8, 15.65), (15.4, 7.8, 15.65), (15.4, 13.5, 15.65)], 'glass', on=pane_(2), both=True, detail=2)
    s.quad([(.35, 13.5, .6), (.35, 7.8, .6), (.35, 7.8, 15.4), (.35, 13.5, 15.4)], 'glass', on=pane_(3, crack=(.7, .3) if smashed else None), both=True, detail=2)
    s.quad([(15.65, 13.5, 15.4), (15.65, 7.8, 15.4), (15.65, 7.8, .6), (15.65, 13.5, .6)], 'glass', on=pane_(4), both=True, detail=2)
    velvet = 'cloth:#55606b'

    def stand(x, z, watch, a=0):
        with s.turned(('y', a, (0, 0, 0)), move=(x, 7.8, z)):
            s.cyl('x', (.9, 0), 1, -.9, .9, velvet, sides=8)
            if watch:
                s.cyl('x', (.9, 0), 1.1, -.4, .4, watch, sides=8, caps=(False, False))
                s.cyl('z', (0, 1.1), .8, -1.35, -1, 'brass' if watch == 'brass' else 'chrome', sides=8, cap=lambda p: (p.lay('#d0ccb8', p.disc(p.w / 2, p.h / 2, p.w * .36)), p.lay('#22282a', p.box(p.w / 2 - .3, p.h * .22, p.w / 2 + .3, p.h / 2, .1))), caps=(True, False))
    def card(x, z, w=2.2):
        s.quad([(x + w / 2, 9.2, z + .5), (x + w / 2, 7.8, z), (x - w / 2, 7.8, z), (x - w / 2, 9.2, z + .5)], 'paper', on=lambda p: p.lay(tone('dark'), p.box(.8, p.h * .4, p.w - 1, p.h * .4 + .7, .1) * .7, .3), both=True)
    if not smashed:
        stand(12.4, 5, 'brass', 8), stand(8, 5.4, 'plastic:#4a3a30'), stand(3.6, 5, None, -14)
        for x in (12.4, 8, 3.6): card(x, 2.4)
        s.box((9.6, 7.8, 9.4), (14, 10.6, 13), velvet, {'north': lambda p: [p.lift(-p.box(x, 1, x + .8, p.h - 1, .3) * .15) for x in (2, 4.4, 6.8)]})
        s.box((2.6, 7.8, 9), (6.8, 8.5, 13), velvet, {'up': lambda p: (panel(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, '#38424c', -.1), [bolt(p, 2.6 + i * 1.7, 3 + j * 2, .5, 'yellow') for i in range(2) for j in range(3) if (i, j) != (1, 1)])})
    else:
        stand(4, 8, None, 40), card(12.6, 3.2)
        with s.turned(('z', 82, (0, 0, 0)), ('y', 20, (0, 0, 0)), move=(9.6, 8.4, 9.6)): s.box((-.4, 0, -1), (1, 3.4, 1), velvet)
        with s.turned(('y', 28, (0, 0, 0)), move=(9.6, 7.8, 4.6)): s.box((-1.6, 0, -.9), (1.6, 1.3, .9), 'concrete', skip=('down',), loose=True)
        for i, q in enumerate((((6, 3), (4.6, 5), (6.6, 5.6)), ((12, 6), (11, 8), (13, 8.4)), ((3, 11), (2, 13), (4.4, 12.4)), ((8, 12), (7, 13.6), (9.4, 13.4)))):
            (a, b), (c, d), (e, g) = q
            s.quad([(a, 7.86 + i * .01, b), (c, 7.86 + i * .01, d), (e, 7.86 + i * .01, g), (e, 7.86 + i * .01, g)], 'plastic:#8fa6a4')
    return s


def _garment(s: Solid, x: float, colour: str, long: float = 6, turn: float = 0, kind: str = 'shirt', slip: float = 0) -> None:
    """Clothes on a hanger from a rail along x at y = 14.4: thin at the shoulders, open and heavy at the hem."""
    c, w, b, y0, y1 = f'cloth:{colour}', 2.35, {'shirt': .75, 'coat': 1.05, 'dress': 1.15}[kind], -1.75, -1.3 - long

    def cloth(back):
        def fn(p):
            p.lift((p.cloud(3, 'folds', octaves=2, stretch=6) - .5) * .24)
            for i in range(3):                                          # folds that run down from the shoulders and widen
                a, d = (.2 + .3 * i) * p.w, (p.rng('fold', i).random() - .5) * 3
                p.lift(-step(np.abs(p.x - a - d * p.y / p.h), .9, .2) * step(p.y, 0, p.h * .6) * .12)
            if kind == 'dress': p.lay(tone('cream'), np.maximum(p.every(6, 1, 'y', 5), p.box(-1, p.h * .3, p.w + 1, p.h * .3 + 1, .1)) * .45, .5)
            elif not back:
                p.lift(-p.box(p.w / 2 - .3, -1, p.w / 2 + .3, p.h, .2) * .16)
                for y in np.arange(1.6, p.h - 2, 3): p.lay(tone('cream' if kind == 'shirt' else 'dark'), p.box(p.w / 2 + .5, y, p.w / 2 + 1.3, y + .8, .1) * .8)
                if kind == 'coat': [p.lift(-p.box(q, p.h * .62, q + 2.6, p.h * .62 + .7, .1) * .16) for q in (1, p.w - 3.6)]
            p.lift(-p.box(-1, p.h - 1.8, p.w + 1, p.h - 1.3, .2) * .08)
            p.cut(p.y > p.h - .2 - 1.1 * (.5 + .5 * np.sin(p.x * 1.1 + x * 7)))
        return fn

    def yoke(p): p.lift(-.1 * ((p.y > p.h - .6) | (np.abs(p.x - p.w / 2) < p.y * .35 + .3)))
    with s.turned(('x', slip, (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(x, 14.4 - int(x * 10) % 4 * .07, 8)):
        s.tube([(0, .45, 0), (0, -.9, 0)], .13, 'chrome', sides=3, ends=False)
        for a in (-1, 1):                                               # front and back: a sloping yoke, then straight down
            s.quad([(a * .18, -.95, a * .8), (a * .3, y0, a * w), (a * .3, y0, -a * w), (a * .18, -.95, -a * .8)], c, on=yoke)
            s.quad([(a * .3, y0, a * w), (a * b, y1, a * w), (a * b, y1, -a * w), (a * .3, y0, -a * w)], c, on=cloth(a > 0))
            q = [(a * .3, y0, a * w), (a * b, y1 + .3, a * w), (-a * b, y1 + .3, a * w), (-a * .3, y0, a * w)]
            s.quad(q[::-1], c, on=lambda p: p.lift(-.06))
            n = {'shirt': 3.1, 'coat': 5.6, 'dress': 2}[kind]
            with s.turned(('x', a * -9, (0, y0, a * w))): s.box((-.5, y0 - n, a * w - .3 - .5 * (a < 0)), (.5, y0 + .22, a * w + .3 + .5 * (a > 0)), c, {'side': lambda p: (p.lift((p.cloud(3, 'sl', octaves=2, stretch=4) - .5) * .2), p.lift(-p.box(-1, p.h - 1.7, p.w + 1, p.h - 1.1, .1) * .12)), 'down': lambda p: p.lift(-.25)}, hollow=True)
        s.quad([(-b, y1 + .35, -w), (-b, y1 + .35, w), (b, y1 + .35, w), (b, y1 + .35, -w)][::-1], 'cloth:#2c2e2c')


def _hanger(s: Solid, x: float, turn: float) -> None:
    with s.turned(('y', turn, (0, 0, 0)), move=(x, 14.4 - int(x * 10) % 4 * .07, 8)):
        s.tube([(0, .45, 0), (0, -.8, 0)], .13, 'chrome', sides=3, ends=False)
        loop(s, [(0, -.8, 0), (0, -1.9, 2.5), (0, -1.9, -2.5)], .19, 'timber:#8d7350')


@makes('clothing_rack')
def clothing_rack(k):
    looks(k, 'clothing_rack', {'': [_clothes(0), _clothes(1)]})


def _clothes(n: int) -> Solid:
    s = Solid('clothing_rack' + ('_b' if n else ''))
    s.cyl('x', (14.4, 8), .4, 1.6, 14.4, 'chrome', sides=6)
    for x in (2.2, 13.8):
        s.box((x - .35, 1.4, 7.65), (x + .35, 15.2, 8.35), 'chrome', skip=('down',))
        s.box((x - .45, 1.1, 3.2), (x + .45, 1.8, 12.8), 'zinc')
        for z in (3.8, 12.2): castor(s, x, z, 1.1)
    s.box((2.65, 1.2, 7.7), (13.35, 1.7, 8.3), 'zinc', skip=('west', 'east'))
    if n == 0:
        for x, c, long, turn, kind in ((3.5, '#6b7a84', 6.6, 6, 'shirt'), (5.5, '#8d8672', 9, -8, 'coat'), (7.5, '#7b4a42', 6.2, 9, 'shirt'), (9.3, '#59684f', 9.8, -4, 'dress'), (12, '#4f5a63', 8.4, 24, 'coat')):
            _garment(s, x, c, long, turn, kind)
        _hanger(s, 10.6, -20)
    else:
        _garment(s, 11, '#7a7f6a', 9, 68, 'coat'), _garment(s, 3.9, '#7b4a42', 6.2, -12, 'shirt', slip=16)
        for x, a in ((5.6, 24), (7, 6), (8, -14)): _hanger(s, x, a)
        for (x, z), a, c, y in (((6.8, 5.6), 24, '#5f6e78', .1), ((10.2, 10.4), 160, '#857d69', .26)):          # and what fell: spread on the floor, crumpled in the middle
            with s.turned(('y', a, (0, 0, 0)), move=(x, 0, z)):
                for i, q in enumerate((((-1.7, -2.8), (-2.2, 3.5), (2, 3.2), (1.6, -3)), ((-1.6, -2.8), (-4, .6), (-2.8, 1.4), (-1, -1)), ((3.9, -.4), (1.5, -2.9), (1.2, -.9), (3.1, .6)))):
                    s.quad([(x_, y + i * .05, z_) for x_, z_ in q], f'cloth:{c}', on=lambda p: p.lift((p.cloud(3, 'folds', octaves=3) - .5) * .3))
                with s.turned(('y', 33, (0, 0, 0)), ('z', 7, (0, 0, 0))): s.box((-2, 0, -1.5), (1.7, .9, 1.7), f'cloth:{c}', {'up': lambda p: p.lift((p.cloud(3, 'heap', octaves=3) - .5) * .35)}, skip=('down',), loose=True)
                with s.turned(('y', -21, (0, 0, 0)), ('z', -9, (0, 0, 0))): s.box((-.4, 0, -2.4), (2.4, .7, .6), f'cloth:{c}', {'up': lambda p: p.lift((p.cloud(3, 'heap2', octaves=3) - .5) * .35)}, skip=('down',), loose=True)
    return s


@makes('food_court_table')
def food_court_table(k):
    looks(k, 'food_court_table', {'': [_table(0), _table(1)]})


def _table(n: int) -> Solid:
    s = Solid('food_court_table' + ('_b' if n else ''))

    def top(p):
        ring = lambda x, y, r: (p.disc(x, y, r, .6) - p.disc(x, y, r - .9, .6))
        p.lay('#5a4630', ring(9 if n else 25, 9, 2.6) * .5), p.lay('#5a4630', ring(12 if n else 27, 11.6, 2.6) * .35)
        p.lay('#4c3b2a', p.patches(.05, 12, 'burn', edge=.1) * .5)
        scratch(p, 6, 24, 14, 26, '#b9b19a', .5, .5), scratch(p, 20, 27, 25, 21, '#b9b19a', .5, .5), dust(p, much=.3)
    y0, y1 = 12.6, 13.6
    lam = {'up': 'plastic:#a69a80', 'side': 'plastic:#5d4f40', 'down': 'ply'}
    s.box((.5, y0, 0), (15.5, y1, 16), lam, {'up': top}), s.box((0, y0, .5), (.5, y1, 15.5), lam, skip=('east',)), s.box((15.5, y0, .5), (16, y1, 15.5), lam, skip=('west',))
    s.box((4, 12, 4), (12, 12.6, 12), 'iron', skip=('up',))
    s.cyl('y', (8, 8), .95, 1.6, 12, 'steel', sides=8, caps=(False, False))
    s.cyl('y', (8, 8), 5.5, 0, .7, 'iron', sides=8, caps=(False, False)), s.cyl('y', (8, 8), 5.5, .7, 1.8, 'iron', sides=8, r2=.95, caps=(False, False))
    if n == 0:                                                          # a tray nobody took back
        with s.turned(('y', 14, (0, 0, 0)), move=(7, 13.6, 7.4)):
            s.box((-4.6, 0, -3.2), (4.6, .3, 3.2), 'plastic:#7a4a3a', {'up': lambda p: (panel(p, 1, 1, p.w - 1, p.h - 1, up=-.09), dust(p, much=.35))}, skip=('down',))
            for lo, hi in (((-4.6, .3, -3.2), (4.6, .8, -2.8)), ((-4.6, .3, 2.8), (4.6, .8, 3.2)), ((-4.6, .3, -2.8), (-4.2, .8, 2.8)), ((4.2, .3, -2.8), (4.6, .8, 2.8))): s.box(lo, hi, 'plastic:#7a4a3a')
            s.cyl('y', (-1.6, .2), 1.2, .3, 1.9, 'plastic:#7d3a30', sides=8, r2=2, caps=(False, True), cap=lambda p: (p.lay('#1f2324', p.disc(p.w / 2, p.h / 2, p.w * .43)), p.lay('#4a3a26', p.disc(p.w / 2 + .4, p.h / 2 + .3, p.w * .3) * .8)))
            s.cyl('y', (2.4, -1), .8, .3, 2.7, 'plastic:#b5b2a4', sides=6, r2=1.1, caps=(False, True), cap=lambda p: p.lay('#24292a', p.disc(p.w / 2, p.h / 2, p.w * .38)))
            for z in (1.6, 2.1): s.box((-.2, .3, z), (3.6, .5, z + .22), 'timber:#a08758', skip=('down',))
    else:                                                               # a cup on its side, a number on a stand
        noodles(s, (5, 13.6, 10.6), '#5d7a66', lying=35)
        s.quad([(12.6, 16.4, 4.8), (12.6, 13.6, 3.8), (10, 13.6, 3.8), (10, 16.4, 4.8)], 'plastic:#b0aa94', on=lambda p: text(p, '12', p.w / 2, 1.2, 8, '#8a4a40', anchor='middle', worn=.05), detail=2)
        s.quad([(10, 16.4, 4.8), (10, 13.6, 5.8), (12.6, 13.6, 5.8), (12.6, 16.4, 4.8)], 'plastic:#b0aa94', on=lambda p: text(p, '12', p.w / 2, 1.2, 8, '#8a4a40', anchor='middle', worn=.05), detail=2)
        s.quad([(6.8, 13.68, 2.4), (6.2, 13.68, 5), (9, 13.68, 5.6), (9.4, 13.68, 3)], 'paper', on=lambda p: p.lay('#8a4a40', p.box(1, 1, p.w - 1, 2, .2) * .6))
    return s


@makes('mall_trash_bin')
def mall_trash_bin(k):
    looks(k, 'mall_trash_bin', {'': [_bin(0), _bin(1)]})


def _bin(n: int) -> Solid:
    """An eight-sided steel bin; its hood on, or gone and heaped over."""
    s = Solid('mall_trash_bin' + ('_b' if n else ''))
    body = 'paint:#6a7a70'

    def side(p):
        seam(p, -1, p.h - 2, p.around + 1, p.h - 2, .8, .12), seam(p, -1, 2, p.around + 1, 2, .8, .12)
        weep(p, (p.w * .4, p.w * 2.6, p.w * 5.3), 2, (6, 15), strength=.5)
        if int(p.left / p.w) == 5: dent(p, p.left + p.w / 2, 12, 4, .1)
    s.cyl('y', (8, 8), 5.4, 0, .8, 'iron', sides=8, caps=(False, False))
    s.cyl('y', (8, 8), 5.7, .8, 11.4, body, sides=8, on=side, caps=(False, True), cap=lambda p: p.lay('#191d1e', p.disc(p.w / 2, p.h / 2, p.w * .42)))
    s.quad([(9.9, 9.6, 2.6), (9.9, 2.6, 2.6), (6.1, 2.6, 2.6), (6.1, 9.6, 2.6)], 'plastic:#b0aa94', on=lambda p: text(p, 'ゴミ', 1.2, .6, 13, '#4c6156', down=True, worn=.05), detail=2)
    if n == 0:
        s.cyl('y', (8, 8), 6, 10, 12.3, 'plastic:#2e3233', sides=8, caps=(False, False), on=lambda p: p.cut(p.y > p.h - 1.2 + np.sin(p.x * .7) * .9))     # the bag's edge, turned over
        s.cyl('y', (8, 8), 5.8, 12.3, 13.2, 'steel', sides=8, caps=(False, False)), s.cyl('y', (8, 8), 5.8, 13.2, 15.6, 'steel', sides=8, r2=2.8, on=lambda p: weep(p, (p.w * 1.5, p.w * 4.5), 0, (3, 7), strength=.5))
        s.quad([(10.2, 15, 4.35), (10.5, 12.5, 2.3), (5.5, 12.5, 2.3), (5.8, 15, 4.35)], 'plastic:#15191a', on=lambda p: p.lift(p.box(0, 0, p.w, .8, .2) * .2))
        s.quad([(10, 14.4, 3.3), (10.3, 12.9, 1.5), (5.7, 12.9, 1.5), (6, 14.4, 3.3)], 'steel', both=True)
        with s.turned(('z', 24, (0, 0, 0)), move=(7.2, 12.4, 2.4)): s.cyl('y', (0, 0), .75, -.5, 1.8, 'plastic:#b5b2a4', sides=6, r2=1, caps=(False, True))
        tin(s, (4, 0, 2.6), '#8a4038', .8, 2, lying=30), packet(s, (12.6, 0, 3), '#7d8f55', (2, 2.8), 50)
    else:
        s.cyl('y', (8, 8), 6.1, 10.6, 12.2, 'plastic:#2e3233', sides=8, r2=5.6, on=lambda p: p.lift((p.cloud(3, 'c', octaves=2) - .5) * .2), caps=(False, False))
        s.cyl('y', (8, 8), 5.3, 11.4, 13.2, 'plastic:#34393a', sides=7, r2=3.4, on=lambda p: p.lift((p.cloud(3, 'c', octaves=2) - .5) * .24), caps=(False, True), cap=lambda p: p.lift((p.cloud(4, 'c', octaves=2) - .5) * .24))
        bottle(s, (5.4, 12.6, 6.6), '#7d8f88', 4, .7, lying=60)
        with s.turned(('z', -30, (0, 0, 0)), move=(9.6, 12.6, 6.2)): s.cyl('y', (0, 0), .85, -.6, 1.9, 'plastic:#b5b2a4', sides=6, r2=1.15, caps=(False, True), on=lambda p: patch(p, -1, 1.6, p.around, 3.6, '#5d7a66', 0, .5))
        carton(s, (8.6, 12.6, 9.4), (4, 2, 2.6), 34, '#8d4a3c', crushed=1)
        packet(s, (4, 0, 3), '#a8743c', (2, 2.8), -30), tin(s, (12.6, 0, 11.6), '#4f7280', .8, 2, lying=70)
        s.quad([(3, .06, 11), (2.4, .06, 13.2), (5.4, .08, 13.6), (5.6, .06, 11.4)], 'paper', on=lambda p: [p.lay(tone('dark'), p.box(1, y, p.w - 1.4, y + .5, .1) * .5, .3) for y in (1, 2.2, 3.4)])
    return s


@makes('pallet_cargo')
def pallet_cargo(k):
    looks(k, 'pallet_cargo', {'': [_pallet(0), _pallet(1)]})


def _pallet(n: int) -> Solid:
    """Cartons on a wooden pallet, strapped; the odd one opened."""
    s = Solid('pallet_cargo' + ('_b' if n else ''))
    w = 'timber:#8f7a5a'
    for z in (.4, 6.9, 13.4): s.box((.2, .7, z), (15.8, 2.1, z + 2.2), 'timber:#7d6a4e')
    for x in (.2, 6.6, 13): s.box((x, 0, .2), (x + 2.8, .7, 15.8), w, skip=('down',))
    for i, x in enumerate((.1, 3.4, 6.7, 10, 13.3)): s.box((x, 2.1, .1), (x + 2.6, 2.7, 15.9), w, {'up': lambda p: [bolt(p, p.w / 2, y, .6, '#6b6257') for y in (3, 16, 29)]})

    def print_(kind):
        """What stands on a carton, painted at twice the fineness: oranges, this way up and fragile, an address, water, rice."""
        def fn(p):
            c, y, ink = p.w / 2, p.h, '#4a463c'
            p.lay('#a99a72', p.box(c - 3.4, 0, c + 3.4, 6.4, .3) * .6)
            if kind == 'orange':
                p.lay(tone('#a8693a'), p.disc(c, y * .42, 5.4, .6) * .9), p.lay(tone('#5f7a4e'), p.box(c - .4, y * .42 - 7, c + 4, y * .42 - 5.2, .2) * .9)
                text(p, 'みかん', c, y - 11.4, 10, '#8a5230', anchor='middle', worn=.06)
            if kind in ('水', '米'):
                k = '#45687a' if kind == '水' else '#85463c'
                p.lay(tone(k), p.box(-1, y - 5, p.w + 1, y - 2.6, .2) * .8), text(p, kind, c, y * .5 - 9, 15, k, anchor='middle', worn=.06)
            if kind == 'up':
                for x in (c - 9.4, c - 3.4): p.lay(ink, np.maximum(p.box(x + 1, y * .5 - 2, x + 3, y * .5 + 6, .1), p.draw(lambda d, at, x=x: d.polygon([at(x - 1.4, y * .5 - 1), at(x + 2, y * .5 - 5.4), at(x + 5.4, y * .5 - 1)], fill=255))) * .8)
                x = c + 7.6                                             # a glass
                p.lay(ink, np.maximum.reduce([p.draw(lambda d, at: d.polygon([at(x - 3.4, y * .5 - 5), at(x + 3.4, y * .5 - 5), at(x + 1.4, y * .5 + 1), at(x - 1.4, y * .5 + 1)], fill=255)), p.box(x - .6, y * .5, x + .6, y * .5 + 5, .1), p.box(x - 2.8, y * .5 + 4.6, x + 2.8, y * .5 + 6, .1)]) * .8)
                p.lay(ink, p.box(c - 11, y * .5 + 7.6, c + 11, y * .5 + 8.8, .1) * .8)
            if kind == 'label':
                x0, y0, x1, y1 = p.w - 15, y - 14, p.w - 3, y - 3
                p.lay(tone('white'), p.box(x0, y0, x1, y1, .1), .6), [p.lay('#55564e', p.box(x0 + 1.4, y0 + 1.6 + 2 * q, x1 - 1.4 - 3 * (q % 2), y0 + 2.6 + 2 * q, .1) * .8) for q in range(2)]
                p.lay('#33342f', p.box(x0 + 1.4, y1 - 4.6, x1 - 1.4, y1 - 1.2, .1) * p.every(1.9, .9, 'x', .3, .1) * .9)
        return fn

    def box(lo, hi, a, b, turn=0, dented=False):
        def lid(p):
            p.lift(-p.box(p.w / 2 - .35, 0, p.w / 2 + .35, p.h, .2) * .14), p.lay('#a99a72', p.box(p.w / 2 - 1.8, 0, p.w / 2 + 1.8, p.h, .3) * .55), dust(p, much=.32)
        sides = lambda q: (lambda p: (print_(q)(p), dent(p, p.w * .6, p.h * .35, 9, .12) if dented else None))
        mid = [(lo[i] + hi[i]) / 2 for i in range(3)]
        with s.turned(('y', turn, mid)):
            s.box(lo, hi, 'card', {'north': sides(a), 'south': sides(a), 'west': sides(b), 'east': sides(b)}, skip=('down', 'up'), loose=True, detail=2)
            s.box(lo, hi, 'card', {'up': lid}, only=('up',), loose=True)
    box((.5, 2.7, .5), (8.1, 8.7, 8.3), 'orange', 'label'), box((8.3, 2.7, .4), (15.5, 8.9, 7), '水', 'up', .8), box((.5, 2.7, 8.5), (9.6, 8.6, 15.5), 'up', '米', -.6), box((9.8, 2.7, 7.3), (15.5, 8.5, 15.4), 'label', '水')
    if n == 0:
        box((.7, 8.95, .7), (9.9, 14.2, 7.6), 'up', 'label', -1.6), box((1, 8.95, 8), (7.4, 15.4, 15.2), 'label', 'orange', 3), box((8.6, 8.95, 8.2), (15, 13, 14.8), '米', '米', -4, True)
        for z in (4.4, 11.6):                                           # the straps that held it
            s.box((.3, 2.5, z), (.36, 9.2, z + .6), 'plastic:#49504f', only=('west',)), s.box((15.6, 2.5, z), (15.66, 9.2, z + .6), 'plastic:#49504f', only=('east',))
    else:
        box((.8, 8.95, 7.8), (9.4, 14.6, 15.2), '米', 'up', 2.4)
        carton(s, (5, 8.95, 3.9), (6.6, 4.6, 5.6), -11, open_=True, crushed=1)
        with s.turned(('z', -13, (15.4, 8.9, 0)), ('y', 5, (12, 0, 6))): s.box((9.6, 8.9, 1.6), (15.4, 13, 7.4), 'card', {'side': print_('水')}, skip=('down', 'up'), loose=True, detail=2), s.box((9.6, 8.9, 1.6), (15.4, 13, 7.4), 'card', {'up': lambda p: p.lay('#a99a72', p.box(p.w / 2 - 1.8, 0, p.w / 2 + 1.8, p.h, .3) * .55)}, only=('up',), loose=True)
    return s


# --- Signs and lights ----------------------------------------------------------------------------------------------


def _picture(p, kind: str) -> None:
    """A pictogram 22 texels high in the middle of a 53 texel wide plate."""
    c, ink = p.w / 2, tone('cream')
    p = _Up(p, 1.6)
    poly = lambda *q: p.draw(lambda d, at: d.polygon([at(c + x, y - 1.6) for x, y in q], fill=255))
    lay = lambda m, t=.62: p.lay(ink, m, t)
    hole = np.zeros((p.H, p.W))
    if kind == 'anchor_blue':                                           # an armchair under a lamp
        m = np.maximum.reduce([p.box(c - 9, 9, c + 5, 19, 1.6), p.box(c - 12, 15, c - 8, 25, 1.4), p.box(c + 4, 15, c + 8, 25, 1.4), p.box(c - 12, 19.6, c + 8, 25, .6), p.box(c - 11, 25, c - 9, 27.4, .1), p.box(c + 5, 25, c + 7, 27.4, .1), p.box(c + 12.4, 9, c + 13.6, 27.4, .1), poly((9.6, 10), (11, 4.6), (15, 4.6), (16.4, 10)), p.box(c + 10.6, 26.4, c + 15.4, 27.4, .1)])
        hole = p.box(c - 8, 18.8, c + 4, 19.6, .1)
    elif kind == 'anchor_red':                                          # a basket of food
        m = np.maximum.reduce([poly((-13, 15), (13, 15), (10, 27), (-10, 27)), p.box(c - 14, 13, c + 14, 15.4, .3), p.disc(c - 5.5, 9.6, 4), p.box(c + 1, 6.4, c + 5.4, 13, .4), p.box(c + 2.2, 3.6, c + 4.2, 7, .2), poly((7, 13), (9.6, 5.4), (12.2, 13))])
        hole = np.maximum.reduce([p.box(c + x, 17.4, c + x + 1.4, 25, .1) for x in (-8.6, -4.4, -.6, 3.4, 7.4)] + [p.box(c - 5.9, 5, c - 5, 7.4, .1)])
    elif kind == 'anchor_green':                                        # hammer and spanner crossed
        import math as M
        def bar(a, w, y0, y1):
            q = [(-w, y0), (w, y0), (w, y1), (-w, y1)]
            return [(x * M.cos(a) - y * M.sin(a), 16 + x * M.sin(a) + y * M.cos(a)) for x, y in q]
        m = np.maximum.reduce([poly(*bar(.78, 1.5, -9, 12)), poly(*bar(.78, 4.8, -11.4, -6.6)), poly(*bar(-.78, 1.6, -7, 12)), p.disc(c - 7.6, 8.4, 4.4)])
        hole = np.maximum(poly((-13, 5.6), (-10.4, 3), (-6.6, 7), (-9, 9.4)), 0)
    elif kind == 'electronics':
        m = np.maximum.reduce([p.box(c - 13, 5, c + 13, 21.6, .8), p.box(c - 2, 21, c + 2, 25, .1), p.box(c - 7, 24.6, c + 7, 26.6, .4)])
        hole = p.box(c - 11, 7, c + 11, 19.6, .2)
        flash = poly((2.4, 8), (-4, 14), (-.4, 14), (-2.4, 18.8), (4, 12.6), (.4, 12.6))
        hole = np.maximum(hole - flash, 0)
    elif kind == 'food':                                                # a bowl of noodles, steam, chopsticks
        bowl = p.disc(c - 1, 15.6, 11.4) * (p.y > 14)
        steam = np.maximum.reduce([step(np.abs(p.x - c - x - np.sin(p.y * .9) * 1.1), .95, .6) * p.box(0, 6.4, p.w, 13.6, .1) for x in (-6, -1, 4)])
        m = np.maximum.reduce([bowl, p.box(c - 5, 26, c + 3, 27.8, .1), steam, poly((9, 15), (14.6, 4), (15.8, 4.6), (10.6, 15))])
        hole = p.box(c - 9, 18, c + 7, 18.9, .1)
    else:
        disc = p.box(c - 11.4, 4.4, c + 11.4, 27.4, 2)
        lay(disc)
        p.lay('#3f5c72', text_mask(p._p, 'P', c, 3.6, 21.6))
        return
    lay(np.clip(m - hole, 0, 1))


def text_mask(p, words: str, x: float, y: float, size: float) -> np.ndarray:
    """Where big letters would lie, as a mask."""
    from ..surface import Paint
    q = Paint.__new__(Paint)
    q.__dict__.update(p.__dict__)
    q.lab, q.alpha = np.zeros_like(p.lab), p.alpha
    text(q, words, x, y, size, '#ffffff', anchor='middle', worn=0)
    return np.clip(q.lab[..., 0] / max(1e-6, q.lab[..., 0].max()), 0, 1)


class _Up:
    """A paint whose boxes and discs lie a little higher."""

    def __init__(self, p, by): self._p, self._by = p, by
    def __getattr__(self, name): return getattr(self._p, name)
    def box(self, x0, y0, x1, y1, *a): return self._p.box(x0, y0 - self._by, x1, y1 - self._by, *a)
    def disc(self, x, y, *a): return self._p.disc(x, y - self._by, *a)


SIGNS = {'anchor_blue': ('#4f6672', '家具'), 'anchor_red': ('#85544a', '食品'), 'anchor_green': ('#566a5a', '工具'), 'electronics': ('#4b5457', '家電'), 'food': ('#8d6d4b', 'グルメ'), 'parking': ('#4a606d', '駐車場')}


def _wayfinding(kind: str) -> Solid:
    s = Solid(f'mall_wayfinding_sign_{kind}', ground=False)
    colour, words = SIGNS[kind]

    def face(p):
        p.lift(step(p.y, p.h * .8, 0) * .07), p.lift((p.cloud(16, 'sun', octaves=3) - .5) * .08)     # bleached from above, unevenly
        frame(p, 2, 2, p.w - 2, p.h - 2, .7, -.12)
        _picture(p, kind)
        p.lay(tone('cream'), p.box(3.4, p.h - 16.4, p.w - 3.4, p.h - 3, .3) * .92, .6)
        text(p, words, p.w / 2, p.h - 16.2, 13, colour, anchor='middle', worn=.08)
        for x in (4.4, p.w - 4.4): bolt(p, x, 4.4, 1.1, 'silver'), weep(p, (x,), 5, (8, 18), (1, 2.4), strength=.55)
        scratch(p, p.w * .6, 9, p.w * .74, 6, 'cream', .5, .4)
        edge = np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y))
        p.lay(RUST, step(p.cloud(9, 'chip', octaves=4) - edge * .06, .47, .51) * (edge < 6.5) * .9, .4)     # the enamel goes from the edges
    s.box((1, 2, 15.3), (15, 14, 16), 'zinc', skip=('south',))
    s.box((1.4, 2.4, 15), (14.6, 13.6, 15.3), f'enamel:{colour}', {'north': face}, skip=('south',), detail=2)
    return s


@makes('mall_wayfinding_sign')
def mall_wayfinding_sign(k):
    k.states('mall_wayfinding_sign', {f'symbol={x}': _wayfinding(x) for x in SIGNS})


def _neon(state: str) -> Solid:
    """A coffee house's sign: a cup in glass tube with its steam, カフェ beside it, on a board with its transformer. Lit tubes
    throw their colour on the board; dead ones are milky glass."""
    s = Solid(f'mall_neon_sign_{state}', ground=False)
    on, broken = state == 'on', state == 'broken'
    amber, teal, pink = '#e0b57e', '#b9d6cc', '#db9086'
    # seen from the front: u to the right, v up; the last number is how far each tube stands off the board
    cup = [(2.6, 9), (3, 6.4), (4.1, 4.9), (7.5, 4.9), (8.6, 6.4), (9, 9), (2.6, 9)]
    tubes = [(cup, amber, 0), ([(8.8, 8.2), (10.3, 8.2), (10.7, 7), (9.9, 5.9), (8.4, 5.9)], amber, .12), ([(1.7, 3.6), (10, 3.6)], amber, 0)]
    tubes += [([(u, 9.9), (u + .75, 10.7), (u, 11.7), (u + .7, 12.7)], teal, 0) for u in (3.8, 5.5, 7.2)]
    ka = [[(11.9, 12.5), (14.3, 12.5), (14, 10.4), (13.2, 10.1)], [(13.1, 13.3), (12.9, 11.6), (11.9, 10.1)]]
    fu = [[(11.9, 8.9), (14.3, 8.9), (13.8, 7.4), (12.3, 6.2)]]
    e_ = [[(12.2, 5), (14.1, 5)], [(13.15, 5), (13.15, 3.5)], [(11.9, 3.5), (14.4, 3.5)]]
    tubes += [(q, pink, .14 * (i % 2)) for i, q in enumerate((*ka, *fu, *e_))]
    dead = {2, 4, 8} if broken else set() if on else set(range(len(tubes)))

    def board(p):
        frame(p, 1, 1, p.w - 1, p.h - 1, .5, -.07), weep(p, (4, 26), 2, (6, 14), strength=.4)
        for x, y in ((2.6, 2.6), (p.w - 2.6, 2.6), (p.w - 2.6, p.h - 2.6)): bolt(p, x, y, .7, '#6d7573')
        for i, (q, c, _) in enumerate(tubes):                           # the glow, or the pale line where a tube kept the soot off
            px = [((u - .3) * 2, (14.6 - v) * 2) for u, v in q]
            if i not in dead:
                p.lay(tone(c), p.draw(lambda d, at: d.line([at(*c_) for c_ in px], fill=255, width=14), 1.5) * .34, .4)
    s.box((.3, 1.4, 15), (15.7, 14.6, 16), 'enamel:#39434a', {'north': board, 'up': dust}, skip=('south',))
    s.box((12.2, 1.7, 14), (15.2, 3, 15), 'plastic:#4e5452', {'north': lambda p: vent(p, 1, .6, p.w - 1, p.h - .4, 1.2)}, skip=('south',))
    r = .27
    for i, (q, c, off) in enumerate(tubes):
        lit = i not in dead
        if broken and i == 2: continue                                  # hangs by one end, below
        for j, ((u0, v0), (u1, v1)) in enumerate(zip(q, q[1:])):
            x0, x1 = 16 - u0, 16 - u1
            with s.turned(('z', math.degrees(math.atan2(v1 - v0, x1 - x0)), (0, 0, 0)), move=(x0, v0, 14.35 - off - j % 2 * .06)):
                s.box((-r * .7, -r, -r), (math.hypot(x1 - x0, v1 - v0) + r * .7, r, r), f'glow:{c}' if lit else 'plastic:#9aa09a', on=(lambda p: p.lift(p.box(-9, p.h * .3, p.w + 9, p.h * .7, .2) * .07)) if lit else None, lit=15 if lit else 0, shade=not lit, skip=('south', 'west', 'east'), hollow=True)
        for u, v in (q[0], q[-1]):                                      # the black ends go through the board
            if i in (1, 2, 3, 4, 5): s.box((16 - u - .2, v - .2, 14.5 - off), (16 - u + .2, v + .2, 15), 'plastic:#565d5c', skip=('south', 'north'), hollow=True)
    s.tube([(12.6, 3, 14.5), (12.8, 4.4, 14.8), (13.2, 6, 14.85), (13.6, 9, 14.8)], .13, 'rubber', sides=3, ends=False)
    if broken:
        with s.turned(('z', 66, (0, 0, 0)), move=(14.2, 3.6, 14.1)): s.box((-7.4, -r, -r), (0, r, r), 'plastic:#9aa09a', skip=('south',))
        s.tube([(6, 3.6, 14.8), (6.2, 2, 14.2), (5.7, .8, 14)], .12, 'rubber', sides=3, ends=False)
    return s


@makes('mall_neon_sign')
def mall_neon_sign(k):
    k.states('mall_neon_sign', {f'state={x}': _neon(x) for x in ('on', 'off', 'broken')})


@makes('mall_ceiling_light')
def mall_ceiling_light(k):
    lamps = {f'state={x}': _ceiling(x) for x in ('on', 'off', 'broken')}
    k.states('mall_ceiling_light', lamps)
    # in a slot one looks up at it: from above it is a white plate
    k.json('models/item/mall_ceiling_light.json', {'parent': f'{k.ns}:block/mall_ceiling_light_on', 'display': {**lamps['state=on'].view(), 'gui': {'rotation': [-38, 225, 0], 'translation': [0, -3.9, 0], 'scale': [.7] * 3}}})


def _ceiling(state: str) -> Solid:
    """An office light let into the ceiling: two tubes in a white tray behind crossed blades."""
    s = Solid(f'mall_ceiling_light_{state}', ground=False, dirt=.8)
    on, broken = state == 'on', state == 'broken'
    white, tray_ = 'enamel:#b3b3a8', 'enamel:#c3c4b8'
    lit = 14 if on else 0

    def body(y):
        rim = lambda p: weep(p, (6, 22), 0, (2, 4), strength=.4)
        s.box((1, y + .2, 1), (15, y + 2, 2.2), white, {'north': rim}), s.box((1, y + .2, 13.8), (15, y + 2, 15), white, {'south': rim})
        s.box((1, y + .2, 2.2), (2.2, y + 2, 13.8), white, {'west': rim}), s.box((13.8, y + .2, 2.2), (15, y + 2, 13.8), white, {'east': rim})
        s.box((2.2, y + 1.6, 2.2), (13.8, y + 2, 13.8), {'down': tray_, 'all': white}, {'down': lambda p: (p.lift(np.abs((p.y / p.h * 2) % 1 - .5) * -.12 + .03), p.lay('#7a6a4c', p.patches(.1, 9, 'damp', edge=.2) * .35))}, lit=lit, keep=True)
        for z in (5, 11):
            gone = broken and z == 11
            for x in (2.2, 13.2): s.box((x, y + .7, z - .5), (x + .6, y + 1.6, z + .5), 'plastic:white')
            if not gone: s.cyl('x', (y + 1.1, z), .42, 2.8, 13.2, 'glow:#e6e6d2' if on or broken else 'plastic:#9d9f96', sides=6, caps=(False, False), lit=15 if on or broken else 0, shade=not (on or broken))     # the last one of a broken lamp still flickers

    def blades(y, edge=False):                                          # a grid of blades under the tubes
        glow = {'lit': 9 if on else 0}
        a, b = (2.5, 13.5) if edge else (2.2, 13.8)
        s.box((a, y, 7.85), (b, y + .9, 8.15), 'plastic:silver', skip=('west', 'east') if edge else ('up', 'west', 'east'), **glow)
        for x in (4.5, 6.8, 9.1, 11.4): s.box((x - .15, y + .06, a), (x + .15, y + .84, b), 'plastic:silver', skip=('north', 'south') if edge else ('up', 'north', 'south'), **glow)
        if edge:
            for z in (2.2, 13.5): s.box((2.2, y, z), (13.8, y + .9, z + .3), 'plastic:silver')
            for x in (2.2, 13.5): s.box((x, y, 2.5), (x + .3, y + .9, 13.5), 'plastic:silver')
    if not broken:
        body(14), blades(14.2)
    else:                                                               # fallen out of the ceiling: it hangs by its east edge, the grid from its hinge
        def hole(p):
            p.lift((p.cloud(8, 'void', octaves=2) - .5) * .07), p.lay('#8d8878', (1 - p.box(1.4, 1.4, p.w - 1.4, p.h - 1.4, .3)) * .8)
            for z in (9, 19): p.lay('#4c514f', p.box(1.4, z, p.w - 1.4, z + 1.6, .2) * .8)
        s.box((1, 15.6, 1), (15, 16, 15), 'plastic:#1f2324', {'down': hole}, skip=('up',))
        with s.turned(('z', 19, (15, 15.6, 8)), ('x', -3, (8, 15.6, 8)), move=(-.2, -.5, 0)): body(13.6)
        with s.turned(('z', 81, (13.6, 13.6, 8)), ('x', 5, (0, 13.6, 13.6)), move=(.5, -.5, -.2)): blades(13.1, True)
        for z in (3.6, 12): s.tube([(3.4, 15.6, z), (3.1, 13.4, z + .3), (3.3, 11.6, z)], .12, 'zinc', sides=3, ends=False)
        s.tube([(7, 15.6, 7.4), (5.8, 13.8, 8.4), (7.2, 13, 9), (7, 13.6, 8.4)], .16, 'rubber', sides=3, ends=False)
    return s
