"""The iron watch tower of a village's fire brigade (hi-no-mi yagura): its legs, what stands on them, and the bell under its hat.

What one knows it by from far off: four legs that stand wide and run together in a curve, big crosses with a ring in the middle of each, an
arch under the lowest; a platform that comes out over them on brackets, a rail, and a small pointed hat with a curl at each corner. It is
slender where the pylon is square. Paint of an old silver, more rust than paint where water stands. Ivy has gone up one leg as far as the
platform: turned by quarters the legs have it on another corner, whatever is on top of them.

The column in the middle is free from the ground up, through the platform and under the hat: there goes a ladder ({@code caged_ladder}, up to the
platform's own row) and, in the row under the hat, the bell, which hangs from the hat's crossbar.
"""
from __future__ import annotations

import math

import numpy as np

from ..marks import *
from ..marks import runs as weep
from ..materials import *
from ..solid import Mat, Patch, Solid
from ..surface import SS, Paint, Tone, step
from . import makes, mast
from .mast import OXIDE, Mast, bar, facing, plate, shared, unit
from .nature import mass, sheet, shoot

SILVER = Tone('#524f49', '#6a675f', '#827e75', '#979388', '#aca89c', of='enamel')
UNDERCOAT = Tone('#40322a', '#57453b', '#6d584c', '#826c5e', '#998372', of='rust')
TIN = Tone('#4d514c', '#666a63', '#7e8279', '#949889', '#a9ac9e', of='zinc')
CAST = Tone('#23211e', '#36332e', '#4b4740', '#645f55', '#837d70', of='iron')      # the bell: dark, a little brown
SCRATCH = Tone('#b9ad92', '#cbbfa3', '#d8cdb3', of='wood')
BOARD = Tone('#3f372d', '#574c3e', '#6e6151', '#867865', '#9c8e7a', of='wood')

M = 40                                                                  # the middle of both
HIGH = 176                                                              # of the legs, and 112 on them
FOOT, NECK = 37.5, 17.5                                                 # from the middle to a leg's outer edge, at the ground and under the platform
at = lambda y: NECK + (FOOT - NECK) * max(0, (HIGH - y) / HIGH) ** 1.65
RINGS = (46, 84, 118, 148, 175)                                         # where level bars go round
JOINTS = (0, 23, *RINGS[:-1], HIGH)                                     # a leg is straight from one to the next
edge = lambda y: float(np.interp(y, JOINTS, [at(j) for j in JOINTS]))


def _iron(key: str, rust: float) -> Paint:
    """Silver paint somebody put on every few years, and then nobody: chalky, and brown where it is off. In large pieces, one close to the other: on a thin
    bar small ones turn to grain."""
    p = Paint(4, 4, 'fire tower', key)
    p.fill(SILVER, np.clip(.46 + (p.cloud(34, 'broad', octaves=2) - .5) * .4, 0, 1))
    n = p.cloud(24, 'off', octaves=4, rough=.5)
    lo, hi = np.quantile(n, 1 - rust), np.quantile(n, 1 - rust * .35)
    p.lay(UNDERCOAT, step(n, lo - .05, lo + .05) * .92, np.clip(.56 + (p.cloud(9, 'under', octaves=3) - .5) * .5, 0, 1))
    p.lay(OXIDE, step(n, hi - .05, hi + .06) * .85, np.clip(.52 + (p.cloud(7, 'deep', octaves=3) - .5) * .5, 0, 1))
    return p


def _tin() -> Paint:
    p = Paint(4, 4, 'fire tower hat').fill(TIN, .52)
    p.lift((p.cloud(26, 'broad', octaves=3) - .5) * .11)
    n = p.cloud(20, 'rust', octaves=4, rough=.55)
    lo, hi = np.quantile(n, .66), np.quantile(n, .88)
    p.lay(UNDERCOAT, step(n, lo - .05, lo + .07) * .8, .6)
    p.lay(OXIDE, step(n, hi - .05, hi + .07) * .8, np.clip(.56 + (p.cloud(7, 'deep', octaves=3) - .5) * .5, 0, 1))
    return p


def _deck() -> Paint:
    """Plates one walks on: the paint is long off where he stood."""
    p = Paint(5, 5, 'fire tower deck').fill(UNDERCOAT, .5)
    p.lift((p.cloud(24, 'broad', octaves=3) - .5) * .13 + (p.cloud(3, 'grain', octaves=2) - .5) * .05)
    p.lay(SILVER, step(p.cloud(19, 'left', octaves=4), .60, .70) * .6, .42)
    for i in range(1, 5): p.lift(-p.box(i * 32 - 1, 0, i * 32, p.h) * .12)      # where plate meets plate
    return p


def _cast() -> Paint:
    p = Paint(2, 2, 'fire bell').fill(CAST, .46)
    p.lift((p.cloud(14, 'broad', octaves=3) - .5) * .13 + (p.cloud(2, 'sand', octaves=2) - .5) * .05)
    n = p.cloud(9, 'rust', octaves=4)
    p.lay(OXIDE, step(n, np.quantile(n, .80), np.quantile(n, .9)) * .6, .42)
    return p


def _board() -> Paint:
    p = Paint(2, 2, 'fire tower board').fill(BOARD, .52)
    p.lift((p.cloud(5, 'grain', octaves=3, stretch=.12) - .5) * .22 + (p.cloud(20, 'broad', octaves=2) - .5) * .08)
    return p


MATS_ = {'angle': lambda: Mat(lambda: _iron('angle', .42), edge=.08, chip=UNDERCOAT, chips=.35, grime=.18, ao=.45, of='enamel'),
         'plate': lambda: Mat(lambda: _iron('plate', .62), edge=.08, grime=.2, ao=.45, of='rust'),
         'footing': mast.MATS_['footing'],
         'tin': lambda: Mat(_tin, edge=.07, chip=OXIDE, chips=.4, grime=.2, ao=.4, of='zinc'),
         'deck': lambda: Mat(_deck, edge=.06, grime=.15, ao=.5, of='rust'),
         'cast': lambda: Mat(_cast, edge=.12, grime=.1, ao=.4, of='iron'),
         'slat': lambda: Mat(_board, edge=.08, grime=.15, ao=.3, of='wood')}
_had: dict[str, Mat] = {}


def _mats(name: str) -> Mat:
    if name not in _had:
        _had[name] = MATS_[name]() if name in MATS_ else mat(name)
    return _had[name]


# --- The legs ------------------------------------------------------------------------------------------------------------


def hoop(s: Solid, middle, u, v, r: float, wide: float, name: str, n: int = 8) -> None:
    """A flat ring in the plane of u and v, both unit vectors."""
    middle, u, v = (np.array(q, float) for q in (middle, u, v))
    P = lambda i, k: middle + (u * math.cos(2 * math.pi * (i + .5) / n) + v * math.sin(2 * math.pi * (i + .5) / n)) * k
    for i in range(n):
        s.quad([P(i, r), P(i, r - wide), P(i + 1, r - wide), P(i + 1, r)], 'angle', both=True, name=f'{name}@{i} hoop')


def ringed(m: Mast, y0: float, w0: float, y1: float, w1: float, name: str, r: float, wide: float) -> None:
    """A cross on each side whose four bars end in a ring, by which they were once drawn tight."""
    s, inn = m.s, 2.2
    out = unit((0, w1 - w0, -(y1 - y0)))
    for n in range(4):
        with m.side(n):
            P = lambda x, f: np.array((m.x + x, y0 + (y1 - y0) * f, m.z - (w0 + (w1 - w0) * f))) + out * .3
            a, b = w0 - inn, w1 - inn
            mid = P(0, a / (a + b))
            for i, end in enumerate((P(-a, .02), P(a, .02), P(-b, .98), P(b, .98))):
                near = mid + unit(end - mid) * (r - .5)
                bar(s, end, near, out, wide, 0, name=f'{name} {i // 2}@{n}{i}')
            hoop(s, mid + out * .12, (1, 0, 0), unit(P(0, 1) - P(0, 0)), r, 1.5, f'{name} ring', 6)


def arch(m: Mast, top: float, wide: float) -> None:
    """Under the lowest bars, from leg to leg: one walks in through it."""
    s = m.s
    for n in range(4):
        with m.side(n):
            for way in (-1, 1):
                pts = []
                for i in range(5):
                    t = i / 4 * math.pi / 2
                    y = top - 24 + 23 * math.sin(t)
                    x = (at(y) - 2.6) * math.cos(t) + 4 * (1 - math.cos(t))
                    pts.append(np.array((m.x + way * x, y, m.z - at(y) - .25)))
                for i, (a, b) in enumerate(zip(pts, pts[1:])):
                    bar(s, a, b, (0, 0, -1), wide, 0, name=f'arch {i}@{n}{way}')


def overgrown(m: Mast) -> None:
    """Ivy on one leg: as thick as a man at the ground, two or three shoots under the platform."""
    s = m.s
    ys = (-.2, 23, 46, 65, 84, 101, 118, 133, 148, 163, 178)
    full = (1.15, .8, 1, .55, .75, .42, .62, .3, .42, .2)               # how much of it there is: not the same all the way, or it would look like a plait
    with m.side(0):
        for i, (lo, hi) in enumerate(zip(ys, ys[1:])):
            k = full[i]

            def leaves(g, r, k=k, last=hi > HIGH):
                for _ in range(2): shoot(g, r, [(g.w * r.uniform(.25, .75), g.h), (g.w * r.uniform(.25, .75), g.h * .5), (g.w * r.uniform(.3, .7), g.h * (.25 if last else 0))], size=(3.4, 2.4), t=(.14, .5), every=1.6)
                for j in range(max(2, round(g.w * g.h * k / 150))):
                    mass(g, r, g.w * r.uniform(.24, .76), g.h * r.uniform(.34 if last else .06, .94), g.w * r.uniform(.17, .27) * (.6 + .5 * k), r.uniform(3, 6.4), size=(2.5, 4), t=(.02, .5))
            a, b = edge(lo), edge(hi)
            wide = 5 + 12 * k
            for side in (0, 1):                                         # over both its outer faces, round the edge
                P = lambda y, w, x: (M - w + x, y, M - w - .7 - .25 * (i % 2)) if side == 0 else (M - w - .7 - .25 * (i % 2), y, M - w + x)
                q = [P(hi, b, -3.4), P(lo, a, -3.4), P(lo, a, wide - 3.4), P(hi, b, wide - 3.4)]
                sheet(s, facing(q, (0, 0, -1) if side == 0 else (-1, 0, 0)), leaves, f'ivy@{side}', i, both=True, detail=1)
            c, d = a - 1.5, b - 1.5                                     # and one across, that stands out from it
            e = wide * .36
            sheet(s, [(M - d - e, hi, M - d + e), (M - c - e, lo, M - c + e), (M - c + e, lo, M - c - e), (M - d + e, hi, M - d - e)], leaves, 'ivy out', i, both=True, detail=1)
        w = at(RINGS[0])                                                # along the lowest bars, and down from them
        for name, long, high, far in (('low', 24, 19, 1), ('low side', 17, 15, .8)):
            def hangs(g, r, far=far):                                   # less of it the further from the leg; there (x 0) it is full
                for i in range(round(g.w / 4)):
                    x = min(g.w - 2, 4 * i + r.uniform(1, 3))
                    e = g.h * far * (1 - .8 * x / g.w) * r.uniform(.7, 1)
                    shoot(g, r, [(x, 0), (x + r.normal(0, .8), e * .5), (min(g.w - 1.5, max(1.5, x + r.normal(0, 1.4))), e)], size=(3.4, 1.8), t=(.1, .46), down=True, every=1.6)
                    mass(g, r, max(3.2, min(g.w - 3.2, x)), 2.4, r.uniform(2.4, 3.6), 3, size=(2.4, 3.6), t=(.04, .5))
            a, y = M - w - .8, RINGS[0] + 1
            P = (lambda x, y: (a + 3 + x, y, a)) if name == 'low' else (lambda x, y: (a, y, a + 3 + x))
            sheet(s, [P(0, y), P(0, y - high), P(long, y - high), P(long, y)], hangs, name, both=True, detail=1)


def legs(s: Solid) -> None:
    m = Mast(s, M, M)
    for i, (a, b) in enumerate(zip(JOINTS, JOINTS[1:])):
        m.legs(a + (2 if i == 0 else 0), at(a), b, at(b), name=f'leg{i}', wide=4.4 if i < 3 else 3.8)
    arch(m, RINGS[0] - 1.6, 2.2)
    for i, y in enumerate(RINGS):
        m.across(y, at(y), 2.5 if i < 2 else 2.2, f'ring{i}')
        m.corners(y - .4, at(y), (3.4, 3.8) if i < 2 else (2.8, 3.2), f'corner{i}')
    for i, (a, b) in enumerate(zip(RINGS, RINGS[1:])):
        ringed(m, a + 1, at(a + 1), b - 1, at(b - 1), f'cross{i}', 4.6 - .5 * i, 1.9 if i < 2 else 1.7)
    for n in range(4):
        with m.side(n): s.cyl('y', (M - FOOT + 2.2, M - FOOT + 2.2), 7.4, -.5, 4.6, 'footing', sides=4, r2=5.8, caps=(False, True), name=f'foot {n % 2}')
    for i, y in enumerate(RINGS[:-1]):                                  # what holds the ladder, whichever way that faces: a frame round the middle
        w = at(y)
        for n in range(4):
            with m.side(n):
                h = y - 1.2 - .3 * (n % 2)
                for part, (a, b) in enumerate(((-w, -8), (-8, 8), (8, w))): bar(s, (M + a, h, M - 9.4), (M + b, h, M - 9.4), (0, 0, -1), 1.8, 0, name=f'tie{i}@{n}{part}')
    overgrown(m)


# --- What stands on them -------------------------------------------------------------------------------------------------

DECK = 16                                                               # one stands so high in it
EDGE = 36                                                               # half of the platform
EAVE, HAT = 39.5, ((62, 39.5), (69, 25.5), (80, 12.5), (95, 2.2))       # the hat: how high, how wide
BAR_AT = 64.6                                                           # what the bell hangs from


def _tallies(p: Paint) -> None:
    """Days somebody counted with the point of a knife: five strokes make a sign; the last one was begun."""
    r = p.rng('tallies')
    strokes = (((-1, -1), (1, -1)), ((0, -1), (0, 1)), ((0, 0), (.85, 0)), ((-.62, -.1), (-.62, 1)), ((-1.15, 1), (1.15, 1)))
    lines, cols, rows = [], 6, 2
    for n in range(cols * rows - 1):
        x, y = p.w * (.05 + .9 * (n % cols + .5) / cols), p.h * (.06 + .88 * (n // cols + .5) / rows)
        a, b = round(p.w * .9 / cols * .32), round(p.h * .88 / rows * .34)
        for one in strokes[:2 if n == cols * rows - 2 else 5]: lines.append([(round(x) + .5 + u * a + r.normal(0, .18), round(y) + .5 + v * b + r.normal(0, .18)) for u, v in one])
    p.lay(SCRATCH, p.draw(lambda d, q: [d.line([q(*c) for c in pts], fill=255, width=round(1.0 * SS)) for pts in lines]) * .85, .45)


def deck(s: Solid) -> None:
    m, lo = Mast(s, M, M), 13.2
    hole = 8.0
    # Four plates round the hatch, and what holds them up: a frame below, two brackets from each leg
    for n in range(4):
        x0, z0, x1, z1 = (-EDGE, -EDGE, EDGE, -hole) if n % 2 == 0 else (-hole, -EDGE, hole, -hole)
        with m.side(n):
            s.box((M + x0, lo, M + z0), (M + x1, DECK, M + z1), {'side': 'angle', 'up': 'deck'}, name='plate')
            s.box((M + x0, lo, M + z0), (M + x1, DECK, M + z1), 'deck', only=('down',), detail=.5, name='plate from below')
    for n in range(4):
        with m.side(n):
            for way in (-1, 1):
                x = M + way * (NECK - 1.2)
                a, b, c = (x, .6, M - NECK), (x, 7.6, M - NECK - 7), (x, lo, M - EDGE + 2.5)
                for i, (p, q) in enumerate(((a, b), (b, c))): bar(s, p, q, (way, 0, 0), 2.4, 1.6, name=f'bracket {i}@{n}{way}')
            bar(s, (M - EDGE + 1, lo - 1, M - EDGE + 1.4), (M, lo - 1, M - EDGE + 1.4), (0, 0, -1), 2.2, 0, name=f'under@{n}0')
            bar(s, (M, lo - 1, M - EDGE + 1.4), (M + EDGE - 1, lo - 1, M - EDGE + 1.4), (0, 0, -1), 2.2, 0, name=f'under@{n}1')
    m.legs(0, NECK, 32, NECK, name='post low', wide=3.6)
    m.legs(32, NECK, BAR_AT + 1, NECK, name='post high', wide=3.6)
    m.corners(2, NECK, (2.8, 3), 'post plate')


def rail(s: Solid) -> None:
    """Waist high and of thin rods, with a ring in the middle of each side: as much care as a village's smith had for it."""
    e = EDGE - 1.2
    top, low = DECK + 15.4, DECK + 2.4
    m = Mast(s, M, M)
    for n in range(4):
        with m.side(n):
            z = M - e
            s.box((M - e - .9, top - 1.1, z - .9), (M + e - .9, top + .5, z + .9), 'angle', name=f'top rail@{n}')
            s.box((M - e, low - .5, z - .45), (M + e, low + .5, z + .45), 'angle', name=f'low rail@{n}', skip=('west', 'east'))
            s.box((M - e - .9, DECK - .4, z - .9), (M - e + .9, top - 1.1, z + .9), 'angle', name=f'rail post@{n}', skip=('up', 'down'))
            for i, x in enumerate((-29, -23, -17, -11, 11, 17, 23, 29)):
                s.box((M + x - .4, low + .5, z - .4), (M + x + .4, top - 1.1, z + .4), 'angle', name=f'rod@{n}{i}', skip=('up', 'down'))
            y = (top + low) / 2 - .3
            hoop(s, (M, y, z), (1, 0, 0), (0, 1, 0), 6.1, 1.3, 'big')
            for way in (-1, 1): s.box((M + way * 8.4 - .4, low + .5, z - .4), (M + way * 8.4 + .4, top - 1.1, z + .4), 'angle', name=f'rod@{n}{way}', skip=('up', 'down'))
            for i, (c, d) in enumerate(((1, 1), (-1, 1), (-1, -1), (1, -1))): bar(s, (M + c * 4.1, y + d * 4.1, z), (M + c * 8.4, y + d * 6.1, z), (0, 0, -1), 1.1, 0, name=f'stay@{n}{i}')
    # A slat somebody tied to it inside, to count on: what one sees first coming up the ladder
    z = M + e - 1.5
    s.box((M - 12, low + 4.4, z - .7), (M + 12, low + 13.4, z), 'slat', name='slat')
    s.quad([(M + 11.7, low + 13.1, z - .82), (M + 11.7, low + 4.7, z - .82), (M - 11.7, low + 4.7, z - .82), (M - 11.7, low + 13.1, z - .82)], 'slat', on=_tallies, detail=2, name='count')


def seams(first: float, apart: float):
    """Sheets folded over one another, from the eave to the top."""
    def on(p: Paint):
        xs = np.arange(first, p.w, apart)
        for x in xs: p.lift(p.box(x - 1, 0, x, p.h) * .09 - p.box(x, 0, x + 1, p.h) * .13)
        weep(p, [x + apart * .4 for x in xs], p.h * .45, (4, 14), (1, 2.4), OXIDE, .4)
    return on


def pane(s: Solid, pts, out, mat_: str, on, name: str, behind: str | None = None) -> None:
    """A flat sheet of any outline, seen from both sides, its picture upright. {@code behind}: the name its back goes by, if that has the outline of another's front."""
    m, by = s.stack[-1]
    pts = [m @ np.array(q, float) + by for q in pts]
    n = unit(np.cross(pts[1] - pts[0], pts[2] - pts[0]))
    n = n if n @ (m @ np.array(out, float)) > 0 else -n
    v = unit(n * n[1] - np.array((0, 1, 0)))                            # down the slope
    for n, called in ((n, name), (-n, behind or name + ' back')):
        u = np.cross(n, v)
        q = np.array([(c @ u, c @ v) for c in pts])
        lo, size = q.min(0), np.ptp(q, 0)
        poly = [tuple(float(k) for k in (c - lo) / size) for c in q]
        area = sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(poly, poly[1:] + poly[:1]))
        s.patches.append(Patch(u * lo[0] + v * lo[1] + n * (pts[0] @ n), u * size[0], v * size[1], n, mat_, on, poly=poly if area < 0 else poly[::-1], name=called))


def hat(s: Solid) -> None:
    m = Mast(s, M, M)
    for n in range(4):
        with m.side(n):
            for i, ((y0, w0), (y1, w1)) in enumerate(zip(HAT, HAT[1:])):
                P = lambda x, y, w: (M + x, y, M - w)
                if i == 0:                                              # its lowest sheet in two, one of them bent up by a gale
                    lift = 2.6 if n == 1 else 0
                    pane(s, [P(0, y1, w1), P(-w1, y1, w1), P(-w0, y0, w0), P(0, y0, w0)], (0, 1, -1), 'tin', seams(7, 16), 'sheet 0', 'sheet 1')
                    if lift: pane(s, [P(w1, y1, w1), P(w0, y0, w0), P(0, y0 + lift, w0)], (0, 1, -1), 'tin', seams(13, 16), 'sheet bent'), pane(s, [P(0, y1, w1), P(w1, y1, w1), P(0, y0 + lift, w0)], (0, 1, -1), 'tin', seams(13, 16), 'sheet bent up')
                    else: pane(s, [P(0, y1, w1), P(w1, y1, w1), P(w0, y0, w0), P(0, y0, w0)], (0, 1, -1), 'tin', seams(7, 16), 'sheet 1', 'sheet 0')
                else:
                    pane(s, [P(-w1, y1, w1), P(-w0, y0, w0), P(w0, y0, w0), P(w1, y1, w1)], (0, 1, -1), 'tin', seams(13, 12), f'sheet {i + 1}')
            # Its edge, turned down
            for i, (a, b) in enumerate(((-EAVE, 0), (0, EAVE))):
                if (n, i) == (1, 1): continue                           # torn off where the sheet stands up
                s.quad(facing([(M + a, 62.1, M - EAVE), (M + a, 59.6, M - EAVE), (M + b, 59.6, M - EAVE), (M + b, 62.1, M - EAVE)], (0, 0, -1)), 'tin', both=True, name=f'edge@{n}{i}')
            # A curl at the corner
            c = np.array((M - EAVE, 62, M - EAVE), float)
            o = np.array((-1, 0, -1)) / math.sqrt(2)
            pts = [c - o * 5 + (0, 1.6, 0)] + [c + o * (1.2 + 4.0 * math.sin(math.radians(a))) + (0, 3.9 - 3.9 * math.cos(math.radians(a)), 0) for a in (0, 60, 120, 180, 235)]
            s.tube([tuple(q) for q in pts], .75, 'angle', sides=4)
            # Rafters, and the frame the posts hold up
            bar(s, (M - NECK, BAR_AT - .4, M - NECK - .3), (M + NECK, BAR_AT - .4, M - NECK - .3), (0, 0, -1), 2.4, 0, name=f'frame@{n}')
            bar(s, (M - NECK + 1, BAR_AT, M - NECK + 1), (M - EAVE + 2, 60.6, M - EAVE + 2), (1, 0, -1), 2, 0, name=f'hip@{n}')
    s.box((M - NECK, BAR_AT, M - 1.1), (M + NECK, BAR_AT + 2.2, M + 1.1), 'angle', name='crossbar', skip=('west', 'east'))
    s.box((M - 2.5, 93.2, M - 2.5), (M + 2.5, 96.2, M + 2.5), 'plate', name='cap')
    s.box((M - .55, 96.2, M - .55), (M + .55, 109, M + .55), 'angle', name='spike', skip=('down',))
    for i, (r, y) in enumerate(((2.3, 100.4),)): s.cyl('y', (M, M), r, y - 1.6, y + 1.6, 'plate', sides=6, caps=(True, True), name=f'ball {i}')


@makes('fire_tower_legs', 'fire_tower_top')
def fire_tower(k):
    a, b = Solid('fire_tower_legs', ground=True, dirt=.4), Solid('fire_tower_top', ground=False, dirt=.3)
    legs(a), deck(b), rail(b), hat(b)
    shared(a, b, mats=_mats)
    body = [(round(M + i * w - (4 if i > 0 else 0)), y0, round(M + j * w - (4 if j > 0 else 0)), round(M + i * w + (0 if i > 0 else 4)), y1, round(M + j * w + (0 if j > 0 else 4)))
            for y0, y1 in zip(JOINTS, JOINTS[1:]) for w in [at((y0 + y1) / 2)] for i in (-1, 1) for j in (-1, 1)]
    k.big('fire_tower_legs', (5, 11, 5), a, shape=body, hollow=True, texture='fire_tower')
    e, n, t = M - EDGE, round(M - NECK), DECK + 16
    floor = [(e, 13, e, 80 - e, 16, 32), (e, 13, 48, 80 - e, 16, 80 - e), (e, 13, 32, 32, 16, 48), (48, 13, 32, 80 - e, 16, 48)]
    rails = [(e, 16, e, 80 - e, t, e + 2), (e, 16, 78 - e, 80 - e, t, 80 - e), (e, 16, e + 2, e + 2, t, 78 - e), (78 - e, 16, e + 2, 80 - e, t, 78 - e)]
    posts = [(x, 16 if y else 0, z, x + 3, 62 if y else 13, z + 3) for y in (0, 1) for x in (n, 77 - n) for z in (n, 77 - n)]
    roof = [(1, 60, 1, 79, 64, 12), (1, 60, 68, 79, 64, 79), (1, 60, 12, 12, 64, 68), (68, 60, 12, 79, 64, 68), (8, 64, 8, 72, 68, 72), (16, 68, 16, 64, 76, 64), (27, 76, 27, 53, 84, 53), (35, 84, 35, 45, 96, 45)]
    k.big('fire_tower_top', (5, 7, 5), b, shape=floor + rails + posts + roof, hollow=True, texture='fire_tower')


# --- The bell ------------------------------------------------------------------------------------------------------------


@makes('fire_bell')
def fire_bell(k):
    """Cast iron, as high as an arm is long: a loop, a shoulder, a long waist with bands round it, a lip that is worn bright where it was struck; beside it
    the mallet on its string. It hangs from what is over its cell, by an iron hook."""
    s = Solid('fire_bell', ground=False, dirt=0)
    x = z = 8
    turn = [(13.4, 1.5), (12.7, 3.0), (11.3, 3.8), (6.4, 4.2), (4.0, 4.6), (2.7, 5.3), (1.8, 5.3)]

    def bands(p):
        for y in (.16, .30, .9): p.lift(p.box(0, p.h * y - 1, p.w, p.h * y) * .13 - p.box(0, p.h * y, p.w, p.h * y + 1) * .16)

    def struck(p):
        p.lift(p.disc(p.w * .5, p.h * .5, 2.6, 1.6) * .16)
    for i, ((y1, r1), (y0, r0)) in enumerate(zip(turn, turn[1:])):
        s.cyl('y', (x, z), r0, y0, y1, 'cast', sides=10, r2=r1, caps=(False, i == 0), name=f'bell {i}', hollow=True, on={2: bands, 4: struck}.get(i))
    P = lambda t, r, y: (x + r * math.cos(t), y, z + r * math.sin(t))
    for i in range(10):                                                 # it is open below: its inner side, dark further up
        a, b = (2 * math.pi * (i + q + .5) / 10 for q in (0, 1))
        c = (a + b) / 2
        s.quad(facing([P(a, 3.3, 9), P(a, 4.5, 1.8), P(b, 4.5, 1.8), P(b, 3.3, 9)], (-math.cos(c), 0, -math.sin(c))), 'cast', on=lambda p: p.lift(-np.clip(1 - p.y / p.h, 0, 1) * .16), name=f'inner@{i}')
        s.quad(facing([P(a, 5.3, 1.8), P(a, 4.5, 1.8), P(b, 4.5, 1.8), P(b, 5.3, 1.8)], (0, -1, 0)), 'cast', name=f'lip@{i}')
    s.cyl('y', (x, z), 3.4, 8.9, 9.1, 'cast', sides=10, caps=(True, False), hollow=True, name='dark')
    # The dragon's back it hangs by, plain, and the hook
    s.box((x - 1.7, 13.2, z - .55), (x - .8, 14.6, z + .55), 'cast', name='loop a')
    s.box((x + .8, 13.2, z - .55), (x + 1.7, 14.6, z + .55), 'cast', name='loop b')
    s.box((x - 1.7, 14.6, z - .55), (x + 1.7, 15.5, z + .55), 'cast', name='loop top')
    s.box((x - .45, 14.1, z - .95), (x + .45, 16.7, z + .95), 'plate', name='hook')
    # The mallet: a head of hard wood on a short handle, by a string from the same bar
    s.tube([(x - .2, 16.4, z + 1), (14.2, 15.2, 9.4), (14.5, 9.6, 9.6)], .22, 'flat:#6d6350', sides=4)
    s.box((14.1, 4.6, 9.2), (14.9, 9.8, 10), 'slat', name='handle')
    s.cyl('z', (14.5, 5.2), 1.15, 7.3, 11.9, 'slat', sides=6, name='head')
    s.bake(_mats)
    k.prop('fire_bell', s, shape=[(3, 2, 3, 13, 14, 13)])
