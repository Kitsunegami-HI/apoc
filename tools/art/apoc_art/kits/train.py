"""The last train of a line in the snow country: a railcar of the kind that ran alone through the fields, cream with a faded red band, stopped where it is and never moved again.

One walks through it. It is put together of pieces three blocks wide and three high, on a track one lower: a cab end (4 deep, the other end is the same turned round), a vestibule
with a door on each side (2) and a saloon of box seats (4): end, door, saloon, saloon, door, end are twenty blocks. In all of them the floor is at {@code F}, the walls and the roof are
where the next piece's are, and the wheels stand on the rails of {@code rail_track} below."""
from __future__ import annotations

import math

import numpy as np

from .. import materials
from ..materials import Mat
from ..surface import Paint, step
from . import makes
from .barriers import prism
from .medical import Solid
from .snow import SNOW
from .vehicles import _glass, dent, rust, words

materials.PLAIN.setdefault('snow', lambda: Mat(_snow, edge=.02, grime=0))

CREAM, BAND, ROOF, INSIDE, CEILING, DARK = 'enamel:#c4b899', '#94483a', 'enamel:#7d8179', 'enamel:#9ba48f', 'enamel:#c3c2ae', 'flat:#2c2d2b'
MOQUETTE, FRAME = 'cloth:#41586b', 'enamel:#7f8478'
X0, X1, T = 1.5, 46.5, 2.0                                              # the walls' outer faces, and how thick they are
LOW, F, SILL, HEAD, TOP, ROOFED = -4.0, 6.0, 21.0, 34.0, 41.5, 43.0      # skirt, floor, a window's foot and head, ceiling, where the roof begins
RAIL = -10.6                                                            # the head of the rails below


def _snow() -> Paint:
    p = Paint(2, 2, 'snow thing')
    p.fill(SNOW, np.clip(.72 + (p.cloud(9, 'soft', octaves=3) - .5) * .2, 0, 1))
    p.lift((p.cloud(1.6, 'grain', octaves=2) - .5) * .05, flat=True)
    return p


def heap(s, x: float, z: float, r: float, y: float, high: float, flat: float = .4, sides: int = 9) -> None:
    """Snow that came in, or lies against something: a low round heap."""
    s.cyl('y', (x, z), r, y - .4, y + high * .55, 'snow', sides=sides, r2=r * (.5 + flat * .5))
    s.cyl('y', (x + r * .08, z - r * .06), r * (.5 + flat * .5) * .96, y + high * .5, y + high, 'snow', sides=sides, r2=r * .3)


def icicles(s, z0: float, z1: float, y: float, key: int, many: int = 7) -> None:
    """From the eaves on both sides, no two as long."""
    r = np.random.default_rng([77, key])
    for x in (X0 - .3, X1 + .3):
        for i in range(many):
            z, long, w = z0 + (z1 - z0) * (i + r.uniform(.1, .9)) / many, r.uniform(1.5, 7.5), r.uniform(.35, .6)
            s.cyl('y', (x, z), .06, y - long, y + .3, 'plastic:#c3d2d8', sides=5, r2=w)


# --- What all pieces have ------------------------------------------------------------------------------------------------


def paintwork(hi: float, lo: float, key: str, text: tuple = ()):
    """The outside of a wall from {@code hi} down to {@code lo}: the red band under the windows, rust along the foot and under the sills, what ran down from them."""
    def on(p: Paint):
        y = lambda v: (hi - v) * p.h / (hi - lo)
        worn = 1 - p.patches(.14, 13, 'worn', key, edge=.1) * .9
        p.lay(BAND, p.box(-9, y(17.6), p.w + 9, y(12.4), .2) * worn * .95)
        p.lay('#d8ceb4', p.box(-9, y(12.0), p.w + 9, y(11.4), .2) * worn * .5)
        for z in np.arange(p.w * .5 / max(1, round(p.w / 64)), p.w, p.w / max(1, round(p.w / 64))): p.lift(-p.box(z - .5, y(20.6), z + .5, p.h, .2) * .1)
        rust(p, np.maximum(step(p.y, p.h - 9, p.h) * .92, step(np.abs(p.y - y(20.6)), 3, 0) * .6), key, .5)
        p.lay('#6d5b46', p.runs('down', key, count=max(4, int(p.w / 13)), top=1, length=(8, 34), width=(1, 4)) * .34)
        for t, at_, size in text: words(p, t, p.w * at_, y(8.0), size, '#5a4a3a', False, worn=.3, strength=.85, gap=1)
        rime(p, .5)
    return on


def rime(p: Paint, much: float) -> None:
    """Snow that was blown on to it and stayed where something held it: thick at the foot, thin in patches higher up."""
    h = step(p.y, p.h * (1 - .34 * much) + 10 * (p.cloud(16, 'rime', octaves=3) - .5), p.h + 2)
    p.lay(SNOW, np.maximum(h * .9, p.patches(.07 * much, 9, 'spray', edge=.05) * .75), np.clip(.7 + (p.cloud(3, 'r', octaves=3) - .5) * .4, 0, 1))


def frosted(state: str, seed: int):
    """A pane: old glass with ice flowers from its corners."""
    def on(p: Paint):
        p.alpha = np.full_like(p.alpha, 1.0)
        _glass(p, state, seed, (), .4)
        edge = np.minimum(np.minimum(p.x, p.w - p.x) * 1.2, np.minimum(p.y * 1.6, p.h - p.y))
        f = step(edge + 9 * (p.cloud(8, 'ice', seed, octaves=4) - .5), 8.5, 3.5)
        p.lay(SNOW, f * .85, np.clip(.55 + (p.cloud(2.4, 'i', seed, octaves=3) - .5) * .8, 0, 1))
    return on


def wall(s, side: str, z0: float, z1: float, windows, key: str, text=()) -> None:
    """A side from {@code z0} to {@code z1}. {@code windows}: from, to, and how its glass is: whole, crazed, broken or none."""
    a, b = (X0, X0 + T) if side == 'west' else (X1 - T, X1)
    out, in_ = side, 'east' if side == 'west' else 'west'
    mat = {out: CREAM, in_: INSIDE, 'all': CREAM}
    s.box((a, LOW, z0), (b, SILL, z1), mat, on={out: paintwork(SILL, LOW, key + side, text)}, skip=('north', 'south'))
    s.box((a, HEAD, z0), (b, ROOFED, z1), mat, on={out: lambda p: (rust(p, step(p.y, 4, 0) * .7, key + 'u' + side, .4), p.lay('#6d5b46', p.runs('u', key, side, count=int(p.w / 12), top=0, length=(6, 20), width=(1, 3)) * .3))}, skip=('north', 'south'))
    at_ = z0
    for w0, w1, state in [*windows, (z1, z1, '')]:
        if w0 > at_: s.box((a, SILL, at_), (b, HEAD, w0), mat, skip=[f for f, v in (('north', z0), ('south', z1)) if (at_ if f == 'north' else w0) == v] + ['up', 'down'])
        at_ = w1
        if not state: continue
        m = (a + b) / 2
        for q in (((m - .7, SILL, w0), (m + .7, SILL + .9, w1)), ((m - .7, HEAD - .9, w0), (m + .7, HEAD, w1)), ((m - .9, 27.1, w0 + .9), (m + .9, 28.2, w1 - .9)), ((m - .7, SILL + .9, w0), (m + .7, HEAD - .9, w0 + .9)), ((m - .7, SILL + .9, w1 - .9), (m + .7, HEAD - .9, w1))):
            s.box(*q, 'zinc', loose=True)
        if state != 'none':
            for n, (lo, hi) in enumerate(((SILL + .9, 27.1), (28.2, HEAD - .9))):
                q = [(m, hi, w0 + .9), (m, lo, w0 + .9), (m, lo, w1 - .9), (m, hi, w1 - .9)]
                s.quad(q, 'glass', on=frosted(state if n else 'whole' if state == 'crazed' else state, round(w0) + 31 * n + (7 if side == 'west' else 0)), both=True, name=f'pane {side} {w0} {n}')


def carriage(s, z0: float, z1: float, key: str, floor=((X0 + T, X1 - T),)) -> None:
    """Floor, ceiling, roof, and the snow on that; the frame under the floor."""
    grit = lambda p: (p.lay('#38372f', p.patches(.3, 10, 'dirt', key, edge=.3) * .5), p.lay(SNOW, p.patches(.12, 13, 'blown', key, edge=.04) * .9, .72))
    for a, b in floor: s.box((a, 3, z0), (b, F, z1), {'up': 'rubber', 'all': DARK}, on={'up': grit}, skip=('north', 'south'))
    s.box((4, LOW, z0), (44, 3, z1), DARK, skip=('north', 'south', 'up'), detail=.25)
    s.box((X0 + T, TOP, z0), (X1 - T, ROOFED, z1), {'down': CEILING, 'all': CEILING}, on={'down': lambda p: rust(p, p.patches(.12, 20, 'wet', key, edge=.2) * .6, key + 'c', .4)}, skip=('north', 'south', 'up'), detail=.5)
    prism(s, 'z', [(X1 + .4, ROOFED), (X0 - .4, ROOFED), (X0 + 1, 45.8), (8, 48.2), (24, 49.4), (40, 48.2), (X1 - 1, 45.8)], z0, z1, ROOF, skip=(7, 8), detail=.5)
    r = np.random.default_rng([31, *map(ord, key)])
    a, b = r.uniform(3.4, 5.2), r.uniform(3.4, 5.2)
    prism(s, 'z', [(X1 + 1.2, 44.4), (X0 - 1.2, 44.4), (X0 - 1.0, 46.4), (5, 49.2 + a * .3), (14, 49.6 + a), (33, 49.8 + b), (43, 49 + b * .3), (X1 + 1.0, 46.4)], z0, z1, 'snow', detail=.5)
    icicles(s, z0 + 1, z1 - 1, 44.6, sum(map(ord, key)), round((z1 - z0) / 8))


def bench(s, x0: float, x1: float, z: float, way: int, key: int) -> None:
    """Half of a box: a seat that looks along the train, its back at {@code z}. The white cloth over its head is grey now."""
    at_ = lambda a, b: sorted((z + way * a, z + way * b))
    (a, b), (c, d), (e, f) = at_(1.6, 10.6), at_(0, 1.9), at_(2.4, 9.4)
    s.box((x0 + .8, F, e), (x1 - .8, 10.4, f), FRAME, detail=.4)
    s.box((x0, 10.4, a), (x1, 13.4, b), MOQUETTE, on={'up': lambda p: p.lay('#7d7a6a', p.patches(.3, 9, 'sat', key, edge=.4) * .4)}, loose=True, detail=.6)
    s.box((x0, F, c), (x1, 25.4, d), MOQUETTE, loose=True, detail=.6)
    g, h = at_(.1, 2.05)
    s.box((x0 + .6, 20.2, g), (x1 - .6, 25.65, h), 'cloth:#a9a695', loose=True, detail=.6)
    s.box((x1 if x0 < 24 else x0 - .9, 10, c), (x1 + .9 if x0 < 24 else x0, 26, d), FRAME)


def rack(s, side: str, z0: float, z1: float, *left) -> None:
    """Over the windows, for what people had with them."""
    a, way = (X0 + T, 1) if side == 'west' else (X1 - T, -1)
    for off in (2.6, 5.4, 8.2): s.tube([(a + way * off, 35.6, z0), (a + way * off, 35.6, z1)], .32, 'zinc', sides=4)
    for z in (z0 + 1, z1 - 1): s.tube([(a, 36.8, z), (a + way * 8.6, 35.4, z)], .4, 'zinc', sides=4)
    for z, long, high, mat in left: s.box((min(a + way * 1.4, a + way * 8), 35.95, z), (max(a + way * 1.4, a + way * 8), 35.95 + high, z + long), mat, loose=True)


def wheelset(s, z: float) -> None:
    r = 6.9
    s.cyl('x', (RAIL + r, z), 1.1, 9, 39, 'iron', sides=8)
    for x in (13.9, 31.6):
        s.cyl('x', (RAIL + r, z), r, x, x + 2.5, 'rust_old', sides=14)
        s.cyl('x', (RAIL + r, z), r * .72, x - .25 if x < 24 else x + 2.4, x + .1 if x < 24 else x + 2.75, 'browned', sides=14)


# --- The pieces ------------------------------------------------------------------------------------------------------------

def hull(z1: float, open_=(), doors=()) -> list[tuple]:
    """What one bumps into: floor, walls, roof. {@code open_}: windows without glass (side, from, to), {@code doors}: where one goes in."""
    out = [(4, 0, 0, 44, 6, z1), (1, 42, 0, 47, 48, z1)]
    for side, a, b in (('west', 1, 4), ('east', 44, 47)):
        holes = sorted([(p, q, 21, 34) for w, p, q in open_ if w == side] + [(p, q, 2, 38) for w, p, q in doors if w == side])
        at_ = 0
        for p, q, lo, hi in holes:
            if p > at_: out.append((a, 0, at_, b, 42, p))
            out += [(a, 0, p, b, lo, q), (a, hi, p, b, 42, q)]
            at_ = q
        if at_ < z1: out.append((a, 0, at_, b, 42, z1))
    return out


BAYS = ((5, 27), (37, 59))


def saloon(variant: int):
    s = Solid(f'railcar_saloon_{variant}', ground=False, along='z')
    glass = {0: ('whole', 'crazed', 'whole', 'whole'), 1: ('broken', 'whole', 'none', 'whole')}[variant]
    for n, side in enumerate(('west', 'east')): wall(s, side, 0, 64, [(a, b, glass[2 * n + i]) for i, (a, b) in enumerate(BAYS)], f'saloon{variant}')
    carriage(s, 0, 64, f'saloon{variant}')
    for z in (0, 32):
        for x0, x1 in ((X0 + T, 17), (31, X1 - T)):
            bench(s, x0, x1, z, 1, z)
            bench(s, x0, x1, z + 32, -1, z + 1)
    bags = {0: (((8, 11, 5.4, 'cloth:#5d5140'), (40, 8, 6, 'card')), ((20, 13, 4.6, 'cloth:#4b5548'),)), 1: ((), ((44, 10, 5, 'cloth:#6a4f44'),))}[variant]
    rack(s, 'west', 0, 64, *bags[0])
    rack(s, 'east', 0, 64, *bags[1])
    for z in (6, 38):
        s.box((21.4, 40.4, z), (26.6, TOP, z + 20), 'paint:white', on={'down': lambda p: p.lay('#e6e6da', p.box(3, 2, p.w - 3, p.h - 2, 1) * .8)})
    s.cyl('y', (24, 32), 1.2, 39.6, TOP, 'zinc', sides=8)
    s.cyl('y', (24, 32), 5.2, 37.6, 39.6, 'zinc', sides=12, r2=4.6)      # a fan, for the two weeks of summer
    if variant:
        heap(s, 40, 14, 6.6, 13.2, 3.2); heap(s, 35, 15, 8, F, 4.6); heap(s, 9, 16, 5.4, 13.2, 2.4)
    # Under the floor: the engine, the tank for its oil.
    s.box((6, -11.5, 8), (21, LOW, 40), 'paint:#4a4f4c', on={'west': lambda p: (rust(p, .5 * np.ones_like(p.x), 'tank', .5), rime(p, .7))}, loose=True, detail=.5)
    s.box((25, -12.4, 14), (43, LOW, 54), 'iron', on={'east': lambda p: (rust(p, .6 * np.ones_like(p.x), 'engine', .6), rime(p, .6))}, loose=True, detail=.5)
    s.tube([(23, -6, 0), (23, -6, 64)], .8, 'rust_old', ends=False)
    return s, hull(64, [('west', 5, 27), ('east', 5, 27)] if variant else ()) + [b for x0, x1 in ((4, 17), (31, 44)) for z in (0, 32) for b in ((x0, 6, z, x1, 13, z + 11), (x0, 6, z + 21, x1, 13, z + 32), (x0, 13, z, x1, 25, z + 2), (x0, 13, z + 30, x1, 25, z + 32))]


@makes('railcar_saloon')
def railcar_saloon(k):
    """Four boxes of seats, their windows blind with frost. 0 as it was left, bags still on the racks; 1 two windows out and the snow in on the seats."""
    one, other = saloon(0), saloon(1)
    k.big('railcar_saloon', (3, 3, 4), None, states={'variant=0': one[0], 'variant=1': other[0]}, shape={'': one[1], 'variant=1': other[1]}, hollow=True)
    k.show('railcar_saloon', *[(f'railcar_saloon[facing=north,variant=1,part={n}]', n % 3, n // 3 % 3, n // 9) for n in range(36)])


def vestibule(variant: int):
    s = Solid(f'railcar_door_{variant}', ground=False, along='z')
    carriage(s, 0, 32, f'door{variant}', floor=((9.5, 38.5),))
    for side in ('west', 'east'):
        a, b = (X0, X0 + T) if side == 'west' else (X1 - T, X1)
        out, in_ = side, 'east' if side == 'west' else 'west'
        mat = {out: CREAM, in_: INSIDE, 'all': CREAM}
        lo, hi = (X0 + T, 9.5) if side == 'west' else (38.5, X1 - T)
        for z0, z1 in ((0, 8), (24, 32)):
            s.box((a, LOW, z0), (b, ROOFED, z1), mat, on={out: tall(f'v{variant}{side}{z0}')}, skip=('north',) if z0 == 0 else ('south',))
            s.box((lo, 3, z0), (hi, F, z1), {'up': 'rubber', 'all': DARK}, skip=('north',) if z0 == 0 else ('south',))
        s.box((a, 38, 8), (b, ROOFED, 24), mat)
        s.box((min(a, lo), LOW - .4, 8), (max(b, hi), 2, 24), {'up': 'steel', 'all': CREAM}, on={'up': lambda p: (p.lay('#a98f3c', p.box(0, 0, p.w, 4, .5) * .6), p.lay(SNOW, p.patches(.4, 10, 'tread', edge=.04), .74)), out: lambda p: rime(p, .8)}, skip=(in_,))
        open_ = variant == 0 and side == 'east'
        m = (a + b) / 2
        z0, z1 = (8.2, 12.4) if open_ else (8.2, 23.8)
        s.box((m - .6, 2, z0), (m + .6, 38, z1), {out: CREAM, 'all': INSIDE}, on={f: leaf_(f, z0, z1, f'{variant}{side}{f}', f == out) for f in ('west', 'east')})
        for z in (6.6, 25.4):
            x = lo + 1.4 if side == 'west' else hi - 1.4
            s.tube([(x, F, z), (x, 34, z)], .55, 'zinc', sides=6)
        s.tube([(16 if side == 'west' else 32, 37.6, 0), (16 if side == 'west' else 32, 37.6, 32)], .4, 'zinc', sides=4, ends=False)
        for z in (5, 13, 21, 29):                                       # straps
            x = 16 if side == 'west' else 32
            s.tube([(x, 37.4, z), (x, 33.4, z)], .28, 'plastic:#b9b39d', sides=4)
            s.tube([(x, 33.4, z), (x, 31, z - 1.5), (x, 31, z + 1.5), (x, 33.4, z)], .3, 'plastic:#b9b39d', sides=4, ends=False)
    s.box((21.4, 40.4, 6), (26.6, TOP, 26), 'paint:white')
    # The box that gave out numbered slips, for the fare.
    s.box((33.6, F, 26.6), (38, 19, 31), 'enamel:#6f7a72', on={'north': lambda p: (p.lay('#24282a', p.box(p.w * .2, p.h * .14, p.w * .8, p.h * .3, .5)), words(p, '整理券', p.w * .5 - 7, p.h * .62, 5.4, '#e0d8c0', False, worn=.2, strength=.9, gap=.4))}, loose=True)
    if variant == 0:
        heap(s, 39, 16, 8.4, 2, 7); heap(s, 29, 17, 9, F, 4.4); heap(s, 17, 13, 6, F, 1.6)
    s.box((10, -10, 6), (22, LOW, 26), 'paint:#4a4f4c', on=lambda p: rime(p, .7), loose=True)
    s.cyl('z', (32, -7.4), 3, 4, 28, 'paint:#50554f', sides=10)
    s.tube([(23, -6, 0), (23, -6, 32)], .8, 'rust_old', ends=False)
    way = [('east', 13, 24)] if variant == 0 else []
    return s, [(10, 0, 0, 38, 6, 32), (1, 42, 0, 47, 48, 32), *[(a, 0, z, b, 6, z + 8) for a, b in ((4, 10), (38, 44)) for z in (0, 24)], (1, 0, 8, 10, 2, 24), (38, 0, 8, 47, 2, 24),
               *[(a, 0, z, b, 42, z + 8) for a, b in ((1, 4), (44, 47)) for z in (0, 24)], *[(a, 38, 8, b, 42, 24) for a, b in ((1, 4), (44, 47))], (2, 2, 8, 4, 38, 24), (44, 2, 8, 46, 38, 13 if way else 24), (34, 6, 27, 38, 19, 31)]


def tall(key: str):
    """The outside of a wall without a window, from the skirt to the roof."""
    def on(p: Paint):
        y = lambda v: (ROOFED - v) * p.h / (ROOFED - LOW)
        p.lay(BAND, p.box(-9, y(17.6), p.w + 9, y(12.4), .2) * (1 - p.patches(.14, 13, 'worn', key, edge=.1) * .9) * .95)
        p.lay('#d8ceb4', p.box(-9, y(12.0), p.w + 9, y(11.4), .2) * .4)
        rust(p, np.maximum(step(p.y, p.h - 9, p.h) * .92, step(p.y, 5, 0) * .7), key, .5)
        p.lay('#6d5b46', p.runs('down', key, count=max(2, int(p.w / 10)), top=2, length=(10, 40), width=(1, 3)) * .34)
        rime(p, .28)
    return on


def leaf_(face: str, z0: float, z1: float, key: str, outside: bool):
    """A sliding door: a deep-set window with rounded corners, a hollow to pull it by."""
    def on(p: Paint):
        y = lambda v: (38 - v) * p.h / 36
        if outside:
            p.lay(BAND, p.box(-9, y(17.6), p.w + 9, y(12.4), .2) * (1 - p.patches(.14, 13, 'worn', key, edge=.1) * .9) * .95)
            rust(p, step(p.y, p.h - 8, p.h) * .9, key, .5)
        if z1 - z0 > 10:
            a, b = p.w * .24, p.w * .76
            p.lift(-p.box(a - 1.4, y(34.4), b + 1.4, y(20.6), 1.2) * .16)
            p.lay('#69767a', p.box(a, y(33.8), b, y(21.2), 1.2), np.clip(.7 - p.y / p.h * .4, 0, 1), of='glass')
            f = step(np.minimum(np.minimum(p.x - a, b - p.x), np.minimum(p.y - y(33.8), y(21.2) - p.y)) + 9 * (p.cloud(8, 'ice', key, octaves=4) - .5), 8, 3) * p.box(a, y(33.8), b, y(21.2), 1.2)
            p.lay(SNOW, f * .85, .7)
            p.lift(-p.box(p.w * .08, y(19), p.w * .15, y(13.6), .6) * .2)
        if outside: rime(p, .4)
    return on


@makes('railcar_door')
def railcar_door(k):
    """Where one gets on: a step, a sliding door on each side, straps, the machine with the numbered slips. 0 one door stands open and the snow has come in; 1 both are shut."""
    one, other = vestibule(0), vestibule(1)
    k.big('railcar_door', (3, 3, 2), None, states={'variant=0': one[0], 'variant=1': other[0]}, shape={'': one[1], 'variant=1': other[1]}, hollow=True)
    k.show('railcar_door', *[(f'railcar_door[facing=north,variant=0,part={n}]', n % 3, n // 3 % 3, n // 9) for n in range(18)])


def cab_end(variant: int):
    s = Solid(f'railcar_end_{variant}', ground=False, along='z')
    glass = ('crazed', 'whole') if variant == 0 else ('whole', 'broken')
    wall(s, 'west', 5.5, 64, [(9.5, 18.5, 'whole'), (37, 59, glass[1])], f'end{variant}', (('汐見鉄道', .56, 12),))
    wall(s, 'east', 5.5, 64, [(9.5, 18.5, glass[0]), (37, 59, 'whole')], f'end{variant}', (('キ31', .62, 12),))
    carriage(s, 3.5, 64, f'end{variant}')
    front = lambda lo, hi, key: lambda p: (p.lay(BAND, p.box(-9, (hi - 17.6) * p.h / (hi - lo), p.w + 9, (hi - 12.4) * p.h / (hi - lo), .2) * (1 - p.patches(.12, 12, 'worn', key, edge=.1) * .9) * .95) if lo < 12 else None,
                                           rust(p, np.maximum(step(p.y, p.h - 8, p.h), step(p.y, 4, 0)) * .8, key, .5), p.lay('#6d5b46', p.runs('f', key, count=4, top=0, length=(8, 30), width=(1, 3)) * .34), rime(p, .5 if lo < 0 else 0))
    # The nose: flat, its corners cut off; two windows and between them the door through which one went from one car to the next.
    for prof in ([(X0, 5.5), (5, 1.5), (5, 3.5), (X0 + T, 5.5)], [(43, 1.5), (X1, 5.5), (X1 - T, 5.5), (43, 3.5)]):
        prism(s, 'y', prof, LOW, ROOFED, CREAM, on={0: tall(f'corner{variant}{prof[0][0]}')})
    for a, b, lo, hi in ((5, 17.4, LOW, 22), (30.6, 43, LOW, 22), (5, 17.4, 35.4, ROOFED), (30.6, 43, 35.4, ROOFED), (17.4, 30.6, 38.6, ROOFED), (15.6, 17.4, 22, 35.4), (30.6, 32.4, 22, 35.4)):
        s.box((a, lo, 1.5), (b, hi, 3.5), {'north': CREAM, 'all': INSIDE}, on={'north': front(lo, hi, f'n{variant}{a}{lo}')})
    s.box((17.4, LOW, 2.3), (30.6, 38.6, 3.3), {'north': CREAM, 'all': INSIDE}, on={'north': nose_door(variant)})
    for n, (a, b) in enumerate(((5, 15.6), (32.4, 43))):
        s.quad([(b, 35.4, 2.6), (b, 22, 2.6), (a, 22, 2.6), (a, 35.4, 2.6)], 'glass', on=frosted(('whole', 'crazed') [n] if variant == 0 else ('broken', 'whole')[n], 90 + n + 5 * variant), both=True, name=f'screen {n}')
        s.tube([(a + 3, 22.4, 1.3), (a + 7.4, 31.5, 1.3)], .25, 'rubber', sides=4)
    for x in (10, 38):                                                  # lamps over the windows, and the red ones low down
        s.cyl('z', (x, 39.2), 3.0, .4, 1.6, 'zinc', sides=12)
        s.cyl('z', (x, 39.2), 2.3, .25, .5, 'plastic:#b9bfb4', sides=12)
    for x in (8, 40): s.cyl('z', (x, 9.2), 1.5, .8, 1.6, 'plastic:#7c2f29', sides=10)
    s.box((18.4, 39.3, .9), (29.6, 42.6, 1.6), 'paint:#30353a', on={'north': lambda p: (p.lay('#cfcab4', p.box(1.5, 1, p.w - 1.5, p.h - 1, .5)), words(p, '汐見', p.w * .5 - 5.6, p.h * .5, 5.4, '#33373a', False, worn=.2, strength=.95, gap=1))}, detail=2)
    # Coupler, hoses, the plate that pushed the snow away.
    s.box((21, -7.4, -4), (27, -2.4, 3), 'iron', loose=True)
    s.box((22.2, -8.2, -6.4), (25.8, -1.6, -3.6), 'browned', loose=True)
    for x, y in ((16.5, -3), (31.5, -3)): s.tube([(x, y, 1.6), (x, y - .6, -1), (x + .6, y - 4, -1.8), (x + 1, y - 5.6, -.4)], .7, 'rubber', sides=6)
    s.box((5, -12, 2), (43, LOW, 3.4), 'paint:#565a55', on={'north': lambda p: (rust(p, .5 * np.ones_like(p.x), 'plough', .6), rime(p, .9))})
    # The cab: a wall with a doorway, the desk, a stool.
    for a, b in ((X0 + T, 17), (31, X1 - T)):
        s.box((a, F, 21), (b, TOP, 22.6), INSIDE, detail=.6, on={'south': lambda p: (p.lay('#69767a', p.box(p.w * .16, 12, p.w * .84, 38, 1), .5, of='glass'), rust(p, step(p.y, p.h - 6, p.h) * .8, 'part', .4))})
    s.box((17, 37, 21), (31, TOP, 22.6), INSIDE)
    s.box((31, F, 4.4), (44, 17.4, 10.6), 'paint:#59625a', on={'south': desk, 'up': lambda p: p.lay(SNOW, p.patches(.2, 8, 'dust', edge=.05), .7)})
    s.tube([(35, 17.2, 8), (35, 20.4, 8.4), (37.6, 20.8, 8.4)], .5, 'steel', sides=6)
    s.box((34, 11, 14), (41.6, 13.4, 19.6), 'vinyl:#33383a', loose=True); s.cyl('y', (37.8, 16.8), .8, F, 11, 'steel', sides=6)
    s.cyl('z', (9.5, 20), 3.2, 4.4, 5.4, 'iron', sides=10)
    # Long seats, back to the wall.
    for x0, x1, back in ((X0 + T, 12, X0 + T), (36, X1 - T, X1 - T - 1.6)):
        s.box((x0 + .5, F, 27), (x1 - .5, 10.4, 63), FRAME, detail=.4)
        s.box((x0, 10.4, 26), (x1, 13.4, 64), MOQUETTE, on={'up': lambda p: p.lay('#7d7a6a', p.patches(.3, 9, 'sat', edge=.4) * .4)}, loose=True, skip=('south',), detail=.5)
        s.box((back, 13.4, 26), (back + 1.6, 20.6, 64), MOQUETTE, loose=True, skip=('south',), detail=.5)
    s.box((21.4, 40.4, 34), (26.6, TOP, 54), 'paint:white')
    for side in ('west', 'east'): rack(s, side, 28, 64, *(((36, 9, 5, 'cloth:#51493c'),) if (side == 'west') == (variant == 0) else ()))
    if variant: heap(s, 9, 46, 5.4, 13.2, 2.8); heap(s, 14, 46, 8, F, 3.6)
    # The bogie.
    for z in (30, 50): wheelset(s, z)
    for x in (9.4, 36.6):
        s.box((x, -7, 24), (x + 2, -2.6, 56), 'browned', loose=True, on=lambda p: rime(p, .5), detail=.5)
        for z in (30, 50): s.box((x - .6, -7.6, z - 3), (x + 2.6, .2, z + 3), 'iron', loose=True)
        for z in (37, 43): s.cyl('y', (x + 1, z), 1.7, -4, 2.6, 'steel', sides=8)
    s.tube([(23, -6, 8), (23, -6, 64)], .8, 'rust_old', ends=False)
    return s, hull(64, [('west', 37, 59)] if variant else ()) + [(1, 0, 1, 47, 42, 4), (4, 6, 21, 17, 42, 23), (31, 6, 21, 44, 42, 23), (31, 6, 4, 44, 17, 11), (4, 6, 26, 12, 13, 64), (36, 6, 26, 44, 13, 64)]


def nose_door(variant: int):
    def on(p: Paint):
        y = lambda v: (38.6 - v) * p.h / (38.6 - LOW)
        p.lay(BAND, p.box(-9, y(17.6), p.w + 9, y(12.4), .2) * (1 - p.patches(.12, 12, 'worn', edge=.1) * .9) * .95)
        for x in (1.2, p.w - 1.2): p.lift(-p.box(x - .6, 0, x + .6, p.h, .2) * .2)
        a, b = p.w * .2, p.w * .8
        p.lift(-p.box(a - 1.4, y(35.4), b + 1.4, y(22), 1.2) * .16)
        p.lay('#5d6a6e', p.box(a, y(34.8), b, y(22.6), 1.2), np.clip(.7 - p.y / p.h * .5, 0, 1), of='glass')
        p.lay(SNOW, step(p.y, y(25) + 6 * (p.cloud(7, 'lies', octaves=2) - .5), y(23)) * p.box(a, y(34.8), b, y(22.6), 1.2), .72)
        rust(p, np.maximum(step(p.y, p.h - 9, p.h), step(np.abs(p.y - y(22)), 3, 0) * .7) * .9, f'nd{variant}', .5)
        dent(p, p.w * .6, y(6), 7, .08)
        rime(p, .5)
    return on


def desk(p: Paint) -> None:
    """Two round dials, a row of switches, a plate nobody reads."""
    for x in (.3, .62):
        d = np.hypot(p.x - p.w * x, p.y - p.h * .26)
        p.lay('#1f2324', step(d, 4.6, 4.2)); p.lay('#c9c6b4', step(d, 3.8, 3.4)); p.lift(-step(np.abs(p.x - p.w * x - (p.y - p.h * .26) * .5), .5, .2) * step(d, 3.2, 2.9) * .5)
    for i in range(6): p.lay('#2a2f30', p.box(p.w * .14 + i * 3.4, p.h * .56, p.w * .14 + i * 3.4 + 1.6, p.h * .68, .3))


@makes('railcar_end')
def railcar_end(k):
    """One of its two ends, both alike: the driver's cab behind two windows and a door, long seats, the bogie. 0 whole; 1 a window out."""
    one, other = cab_end(0), cab_end(1)
    k.big('railcar_end', (3, 3, 4), None, states={'variant=0': one[0], 'variant=1': other[0]}, shape={'': one[1], 'variant=1': other[1]}, hollow=True)
    k.show('railcar_end', *[(f'railcar_end[facing=north,variant=0,part={n}]', n % 3, n // 3 % 3, n // 9) for n in range(36)])
    show_all(k)


def show_all(k) -> None:
    """The whole car on its track."""
    cells = []
    z = 0
    for id, deep, var, turn in (('railcar_end', 4, 0, False), ('railcar_door', 2, 0, False), ('railcar_saloon', 4, 0, False), ('railcar_saloon', 4, 1, False), ('railcar_door', 2, 1, False), ('railcar_end', 4, 1, True)):
        for n in range(9 * deep):
            x, y, d = n % 3, n // 3 % 3, n // 9
            cells.append((f'{id}[facing={"south" if turn else "north"},variant={var},part={n}]', 2 - x if turn else x, y + 1, z + (deep - 1 - d if turn else d)))
        z += deep
    k.show('railcar whole', *cells, *[(f'rail_track[facing=north,part={x}]', x, 0, z) for x in range(3) for z in range(-2, 22)])
