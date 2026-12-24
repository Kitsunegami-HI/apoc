"""The power line that crosses the country: masts of angle iron in three pieces, their ropes, and the one that went over.

A mast is met from a hundred blocks off as often as from three, so its bars are few and each as wide as one can see from there: legs a quarter of a
block, one big cross to a side, not the small ones that turn to grain. Near by they are angle iron with a fold in it, plates and bolts at the joints,
grey zinc gone brown.

All masts stand on one sheet of paint: the fallen one is drawn by the same hands, leaning.

Where the ropes go ({@code Rope} in apoc-land, a mast that faces north, its arms from west to east; {@code RopeBlock} in Java says the same): they run along
z, through the middle of the cells in line with the ends of the arms. In the middle row of the head, z 1, each lies at height 0 of its cell, that is with its
underside on the floor: lower arms [0, 0, 1] and [8, 0, 1], upper arms [1, 2, 1] and [7, 2, 1], where the head has a piece of rope already; over the peak
[4, 5, 1], the first cell above the head, where one lays {@code steel_cable[height=0,rise=0]}. So a rope begins at the borders of z 1, on either side alike,
north into z 0 and south into z 2, and one that falls from there begins one cell lower, at its top: x 0 and 8 at y -1, x 1 and 7 at y 1, x 4 at y 4. The head
leaves these cells free.
"""
from __future__ import annotations

import math
import re
from dataclasses import replace

import numpy as np

from ..marks import *
from ..marks import runs as weep
from ..materials import *
from ..solid import Hull, Mat, Patch, Solid
from ..surface import Paint, Tone, seed_of, step
from . import FACINGS, makes
from .nature import Growth

ZINC = Tone('#4b4640', '#645f56', '#7c766b', '#938d81', '#aaa496', of='zinc')
OXIDE = Tone('#33231d', '#4c342a', '#654637', '#7d5a48', '#96735e', of='rust')     # as in the towns, not orange: it is all over the thing
BROWNISH = Tone('#483b33', '#61524a', '#77675b', '#8d7d70', '#a39485', of='rust')
GLAZE_BROWN = Tone('#2c1d17', '#45302a', '#5f4338', '#85655a', '#b39c90', of='tile')
FOOTING = Tone('#4e4f48', '#6a6a61', '#87877c', '#a09f93', '#b5b3a6', of='concrete')
CLODS = Tone('#2e271f', '#443a2f', '#5b4f41', '#746655', '#8d7f6c', of='soil')
PALE = Tone('#76766a', '#97968a', '#b3b1a3', '#c5c3b5', of='enamel')
STRAND = Tone('#2f2d2a', '#46433e', '#5e5a52', '#777267', of='rust')

LEG, FOLD = 4.2, .7                                                     # a leg's two flanges, and how thick they are
BAR, LIP = 2.4, 1.7                                                     # a brace's face, and the flange behind it


def _iron(key: str, rust: float) -> Paint:
    """Zinc that held for some of the thirty years: brown where water stands and runs, grey where the wind dries it."""
    p = Paint(4, 4, 'mast', key)
    p.fill(BROWNISH, np.clip(.46 + (p.cloud(34, 'broad', octaves=2) - .5) * .4, 0, 1))
    n = p.cloud(20, 'rust', octaves=4, rough=.55)
    lo, hi = np.quantile(n, .17), np.quantile(n, 1 - rust)
    p.lay(ZINC, step(n, lo + .05, lo - .05) * .8, np.clip(.5 + (p.cloud(9, 'dry', octaves=3) - .5) * .5, 0, 1))
    p.lay(OXIDE, step(n, hi - .05, hi + .06) * .9, np.clip(.5 + (p.cloud(6, 'deep', octaves=3) - .5) * .7, 0, 1))
    return p


def _footing() -> Paint:
    p = Paint(2, 2, 'mast footing').fill(FOOTING, .5)
    p.lift((p.cloud(20, 'broad', octaves=3) - .5) * .11 + (p.cloud(2, 'grit', octaves=2) - .5) * .04)
    p.lay(MOSS, p.patches(.22, 13, 'moss', edge=.1) * .75, .36)
    return p


def _clod() -> Paint:
    p = Paint(2, 2, 'mast clod')
    p.fill(CLODS, np.clip(.44 + (p.cloud(8, 'clods', octaves=5, rough=.66) - .5) * .8, 0, 1))
    p.lift(p.spots('stones', count=34, size=(.7, 1.9)) * .11)
    return p


def _strand() -> Paint:
    """Twisted wire, long out in the rain."""
    p = Paint(2, 2, 'strand').fill(STRAND, .5)
    p.lift((p.cloud(20, 'b', octaves=2) - .5) * .1 + np.sin((p.y * 1.0 + p.x * 2) * math.pi / 4) * .06)
    return p


MATS_ = {'angle': lambda: Mat(lambda: _iron('angle', .30), edge=.07, chip=OXIDE, chips=.2, grime=.2, ao=.5, of='zinc'),
         'plate': lambda: Mat(lambda: _iron('plate', .5), edge=.09, grime=.2, ao=.5, of='rust'),
         'footing': lambda: Mat(_footing, edge=.06, grime=.35, ao=.5, of='concrete'), 'clod': lambda: Mat(_clod, edge=.04, grime=.1, of='soil'),
         'string': lambda: Mat(lambda: Paint(1, 1, 'string').fill(GLAZE_BROWN, .4), edge=0, grime=0, ao=0, of='tile', clear=True),
         'strand': lambda: Mat(_strand, edge=0, grime=0, ao=.2, of='rust'),
         'number': lambda: Mat(lambda: Paint(1, 1, 'number').fill(PALE, .6), edge=.05, chip=OXIDE, chips=.5, grime=.4, of='enamel')}
_had: dict[str, Mat] = {}


def _mats(name: str) -> Mat:
    if name not in _had:
        _had[name] = MATS_[name]() if name in MATS_ else mat(name)
    return _had[name]


# --- Bars ----------------------------------------------------------------------------------------------------------------


def unit(v) -> np.ndarray:
    v = np.array(v, float)
    return v / np.linalg.norm(v)


def facing(q, out) -> list:
    """Four corners the way round that shows its front to {@code out}, the picture still upright along the bar."""
    a, b, c, d = (np.array(p, float) for p in q)
    return [a, b, c, d] if np.cross(b - a, d - a) @ np.array(out, float) > 0 else [d, c, b, a]


def leg(s: Solid, a, b, inx: float, inz: float, wide: float = LEG, thick: float = FOLD, name: str = 'leg', on=None, cuts=(), foot: bool = False) -> None:
    """Angle iron from {@code a} to {@code b}, both on its outer edge; its flanges go off that way ({@code inx}, {@code inz}: 1 or -1). {@code cuts}:
    where along it, 0 to 1, a new face begins (none is longer than the game likes). {@code foot}: its lower end shows too."""
    a, b = np.array(a, float), np.array(b, float)
    ring_ = [(0, 0), (wide, 0), (wide, thick), (thick, thick), (thick, wide), (0, wide)]
    outs = [(0, 0, -inz), (inx, 0, 0), (0, 0, inz), (inx, 0, 0), (0, 0, inz), (-inx, 0, 0)]
    at = lambda f: [a + (b - a) * f + np.array((x * inx, 0, z * inz)) for x, z in ring_]
    ends = [0, *cuts, 1]
    for n, (f, g) in enumerate(zip(ends, ends[1:])):
        low, high = at(f), at(g)
        for i, kind in enumerate(('a', 'rim@0', 'in@0', 'in@1', 'rim@1', 'b')):
            j = (i + 1) % 6
            s.quad(facing([high[i], low[i], low[j], high[j]], outs[i]), 'angle', on=on if kind in 'ab' and g == 1 else None, name=f'{name} {n} {kind}' if kind in 'ab' else f'{re.sub("[0-9]", "", name)} {n} {kind}')
    for i, end, out in ((1, at(1), b - a), (0, at(0), a - b))[:2 if foot else 1]:
        for n, q in enumerate(((0, 1, 2, 3), (0, 3, 4, 5))): s.quad(facing([end[m] for m in q], out), 'angle', name=f'end@{i}{n}')


def bar(s: Solid, a, b, out, wide: float = BAR, lip: float = LIP, edge: float = 1, name: str = 'bar', on=None) -> None:
    """A brace from {@code a} to {@code b}, its face looking {@code out}: a strip, and a second one folded back from its edge ({@code edge}: which).
    Sheets without thickness, seen from both sides: the fold is what one sees of thin angle iron."""
    a, b, out = np.array(a, float), np.array(b, float), unit(out)
    side = unit(np.cross(b - a, out)) * wide / 2
    s.quad(facing([b - side, a - side, a + side, b + side], out), 'angle', both=True, on=on, name=f'{name} face')
    if lip:
        e = side * edge
        s.quad([b + e, a + e, a + e - out * lip, b + e - out * lip], 'angle', both=True, name=f'{re.sub("@.*", "", name)}@9 lip')


def plate(s: Solid, at, u, v, name: str = 'plate') -> None:
    """A flat plate with bolts: its middle, and half of it across and up."""
    at, u, v = (np.array(q, float) for q in (at, u, v))
    s.quad([at - u + v, at - u - v, at + u - v, at + u + v], 'plate', both=True, on=lambda p: bolts(p, 2.4, r=.9, colour=OXIDE), name=name)


def rope(s: Solid, a, b, name: str = 'rope') -> None:
    """A piece of cable, square, its ends cut upright, so that one meets the next whatever each climbs; or straight up."""
    a, b = np.array(a, float), np.array(b, float)
    across = np.array((1, 0, 0) if abs(b[2] - a[2]) > abs(b[0] - a[0]) else (0, 0, 1), float) * ROPE / 2
    up = np.array((0, ROPE / 2, 0) if abs(b - a)[[0, 2]].max() > 0 else (ROPE / 2, 0, 0))
    ring_ = [across + up, across - up, -across - up, -across + up]
    for i in range(4):
        p, q = ring_[i], ring_[(i + 1) % 4]
        s.quad(facing([b + p, a + p, a + q, b + q], p + q), 'strand', name=f'{name}@{i}')
    for i, (at_, out) in enumerate(((a, a - b), (b, b - a))): s.quad(facing([at_ + q for q in ring_], out), 'strand', name=f'cut@{i}')


ROPE = 1.5


class Mast:
    """The four sides of a piece, about the middle of its box. {@code tall}: how far up the mast it is, which only its paint asks."""

    def __init__(self, s: Solid, middle: float, deep: float):
        self.s, self.x, self.z = s, middle, deep

    def side(self, n: int):
        return self.s.turned(('y', -90 * n, (self.x, 0, self.z)))

    def legs(self, y0: float, w0: float, y1: float, w1: float, cuts=(), name: str = 'leg', wide: float = LEG, foot: bool = False) -> None:
        """Four legs, their outer edges {@code w0} from the middle below and {@code w1} above."""
        for n in range(4):
            with self.side(n):
                leg(self.s, (self.x - w0, y0, self.z - w0), (self.x - w1, y1, self.z - w1), 1, 1, wide, cuts=cuts, foot=foot, name=f'{name}{n % 2}', on=lambda p: weep(p, (p.w * .3, p.w * .7), 1, (14, 44), (1, 2.6), OXIDE, .75))

    def across(self, y: float, w: float, wide: float = BAR, name: str = 'ring', by: float = .15) -> None:
        """A bar round all four sides."""
        for n in range(4):
            with self.side(n):
                x = w - LEG * .5
                ends = (-x, 0, x) if x > 28 else (-x, x)                # no longer than the game likes
                for i, (a, b) in enumerate(zip(ends, ends[1:])): bar(self.s, (self.x + a, y, self.z - w - by), (self.x + b, y, self.z - w - by), (0, 0, -1), wide, name=f'{name} {i}@{n}', edge=1)

    def cross(self, y0: float, w0: float, y1: float, w1: float, name: str = 'cross', cut: bool = True, wide: float = BAR, size: float = 4.2, ties: float = 0) -> None:
        """One big cross on each side, from corner to corner, with a plate where its bars meet; each bar in two pieces if {@code cut}. {@code ties}: how
        far up its lower arms a short level bar holds them to the legs, 0: none."""
        s, inn = self.s, LEG * .55
        out = unit((0, w1 - w0, -(y1 - y0)))                            # the side leans in
        for n in range(4):
            with self.side(n):
                P = lambda x, f, by: np.array((self.x + x, y0 + (y1 - y0) * f, self.z - (w0 + (w1 - w0) * f))) + out * by
                a, b = w0 - inn, w1 - inn
                m = a / (a + b)                                         # how high they meet
                for way, by in ((1, .25), (-1, -.55)):                  # one bar passes behind the other
                    foot, head, mid = P(-way * a, 0, by), P(way * b, 1, by), P(0, m, by)
                    for part, (g, h) in enumerate(((foot, mid), (mid, head)) if cut else ((foot, head),)):
                        bar(s, g, h, out, wide, edge=way, name=f'{name} {way} {part}@{n % 2}')
                    if ties:
                        f = m * ties
                        x = a * (1 - ties)
                        bar(s, P(-way * x, f, by), P(-way * (w0 + (w1 - w0) * f - inn), f, by), out, wide * .8, 0, name=f'{name} tie@{n}{way}')
                up = unit(P(0, 1, 0) - P(0, 0, 0))
                plate(s, P(0, m, .55), (size, 0, 0), up * size, name=f'{name} plate@{n}')

    def corners(self, y: float, w: float, half=(3.6, 4.6), name: str = 'corner', lean: float = 0) -> None:
        """Plates where braces meet the legs."""
        for n in range(4):
            with self.side(n):
                for way in (-1, 1):
                    plate(self.s, (self.x + way * (w - half[0] - .2), y, self.z - w - .34), (half[0], 0, 0), (0, half[1], half[1] * lean), name=f'{name}@{n}{way}')

    def diamond(self, y: float, w: float, name: str = 'diamond') -> None:
        """Level bars from the middle of each side to the next: what one sees looking up inside."""
        for n in range(4):
            with self.side(n):
                h = y - .3 * (n % 2)                                    # one pair lies on the other
                bar(self.s, (self.x, h, self.z - w), (self.x + w, h, self.z), (0, -1, 0), BAR * .9, 0, name=f'{name}@{n}')


# --- The pieces ----------------------------------------------------------------------------------------------------------

EDGE = 23                                                               # from the middle of the body to the outer edge of its legs
FOOT = 51                                                               # and at the foot, where they come out of the concrete
KNEE = 74                                                               # where the base has its level bars
at_base = lambda y: FOOT - (FOOT - EDGE) * (y - 10) / 118
at_head = lambda y: EDGE - 14 * y / 56 if y < 56 else 9 - 6.3 * (y - 56) / 22
LOWER, UPPER = (65, 18, 34), (49, 50, 61)                               # the arms: how far out (a string hangs one short of it, in the middle of a cell), and how
                                                                        # high their lower and their upper bars begin


def base(s: Solid, torn: bool = False) -> None:
    """{@code torn}: only the first two of its legs still have their concrete."""
    m = Mast(s, 56, 56)
    lean = (FOOT - EDGE) / 118
    m.legs(8, at_base(8), 128, EDGE, (.275, .55, .775), foot=torn)
    m.cross(16, at_base(16), KNEE, at_base(KNEE), 'low', size=5.2, ties=.5, wide=2.7)
    m.across(KNEE, at_base(KNEE), 2.7, 'knee')
    m.corners(KNEE, at_base(KNEE), (4, 5.4), 'knee corner', lean)
    m.diamond(KNEE - .6, at_base(KNEE))
    m.cross(KNEE, at_base(KNEE), 126, at_base(126), 'high')
    m.across(126.6, at_base(126.6))
    m.corners(125, at_base(125), lean=lean)
    for n in range(2 if torn else 4):
        with m.side(n): foot(s, 7.6, 7.6, n)
    with m.side(0):                                                     # whose mast it was, and which: nobody can say
        s.quad([(24.5, 42, 9.6), (24.5, 34.5, 8.0), (13.5, 34.5, 8.0), (13.5, 42, 9.6)][::-1], 'number', both=True, name='number',
               on=lambda p: (bolts(p, 1.6, r=.7, colour=OXIDE), weep(p, (2, p.w - 3), 2, (5, 12), (1, 2), OXIDE, .7)))


def foot(s: Solid, x: float, z: float, n: int) -> None:
    """The concrete a leg stands in: wider below, rounded by the frost."""
    r = math.sqrt(2)
    s.cyl('y', (x, z), 7.3 * r, -.5, 10.4, 'footing', sides=4, r2=5.0 * r, caps=(False, True), name=f'foot {n % 2}')


def body(s: Solid, open_: bool = False) -> None:
    """{@code open_}: one sees its lower ends."""
    m = Mast(s, 24, 24)
    m.legs(0, EDGE, 64, EDGE, (.5,), foot=open_)
    m.cross(0, EDGE, 64, EDGE)
    m.across(62.6, EDGE)
    m.corners(61.4, EDGE)


def arm(s: Solid, way: int, reach: float, y: float, top: float, name: str) -> None:
    """One arm: two bars level below, two that come down to them from above, laced."""
    X, Z = 72, 24
    tip = 1.1
    for side in (-1, 1):
        low = [np.array((X + way * at_head(y), y, Z + side * at_head(y))), np.array((X + way * reach, y, Z + side * tip))]
        high = [np.array((X + way * at_head(top), top, Z + side * at_head(top))), np.array((X + way * reach, y + 1.6, Z + side * tip))]
        n = f'@{way}{side}'
        out = unit(np.cross(low[1] - low[0], high[0] - low[0])) * way * -side
        out = out if out[2] * side > 0 else -out
        high[1] = low[1] + unit(np.array((0, 1, 0)) - out * out[1]) * 1.6     # all of a side lies in one plane
        bar(s, *low, out, 2.6, 2.0, name=f'{name} low{n}', edge=-side * way)
        bar(s, *(q - out * .2 for q in high), out, 2.6, 2.0, name=f'{name} high{n}', edge=side * way)
        on = lambda q, f: q[0] + (q[1] - q[0]) * f
        for i, (f, g) in enumerate(((.02, .30), (.33, .30), (.33, .62), (.64, .62))):
            bar(s, on(high, f) - out * (.45 + .25 * (i % 2)), on(low, g) - out * (.45 + .25 * (i % 2)), out, 1.8, 0, name=f'{name} lace {i}{n}')
    low = lambda side, f: np.array((X + way * (at_head(y) + (reach - at_head(y)) * f), y - .3, Z + side * (at_head(y) + (tip - at_head(y)) * f)))
    for i, (f, g) in enumerate(((.02, .34), (.34, .66))):
        bar(s, low(-1, f), low(1, g), (0, -1, 0), 1.8, 0, name=f'{name} floor {i}@{way}')
    plate(s, (X + way * (reach - 1), y - .8, Z + tip + .5), (3, 0, 0), (0, 2.2, 0), name='tip@0')
    plate(s, (X + way * (reach - 1), y - .8, Z - tip - .5), (3, 0, 0), (0, 2.2, 0), name='tip@1')


def strung(p: Paint) -> None:
    """A string of brown insulators: bells one under another, their rims catching the light."""
    g = Growth(p, 'strung')
    w, h, n = g.w, g.h, 8
    tone_ = lambda t: g.colour(GLAZE_BROWN, t)
    g.poly([(w * .44, 0), (w * .56, 0), (w * .56, h), (w * .44, h)], g.colour(ZINC, .3))
    pitch = (h - 4) / n
    for i in range(n):
        y = 1.6 + i * pitch
        a, b = w * .5, w * .16
        g.poly([(a - b, y), (a + b, y), (a + b, y + pitch), (a - b, y + pitch)], tone_(.12))
        g.poly([(a - b * 1.1, y), (a + b * 1.1, y), (w - .3, y + pitch * .52), (w - .3, y + pitch * .74), (.3, y + pitch * .74), (.3, y + pitch * .52)], tone_(.40))
        g.poly([(a - b, y + .2), (a - b * .1, y + .2), (a - w * .12, y + pitch * .5), (w * .12, y + pitch * .5)], tone_(.78))
        g.poly([(.3, y + pitch * .62), (w - .3, y + pitch * .62), (w - .3, y + pitch * .76), (.3, y + pitch * .76)], tone_(.16))
    g.done()


def string(s: Solid, long: float = 14.6) -> None:
    """Hangs from (0, 0, 0): three sheets through one line."""
    for i in range(3):
        a = math.radians(20 + 60 * i)
        c, d = math.cos(a) * 2.7, math.sin(a) * 2.7
        s.quad([(-c, 0, -d), (-c, -long, -d), (c, -long, d), (c, 0, d)], 'string', on=strung, both=True, detail=1.5, name=f'string@{i}', shade=False)
    s.box((-1.1, -long - 1.4, -1.5), (1.1, -long + .6, 1.5), 'plate', name='clamp')


def head(s: Solid, bent: dict | None = None) -> list[np.ndarray]:
    """{@code bent}: arms that no longer stand straight out, by (reach, side), each with its turns. Gives where the strings hang from, in the world."""
    m, ends = Mast(s, 72, 24), []
    m.legs(0, EDGE, 56, 9, (.5,), 'top leg', 3.8)
    m.legs(56, 9, 78, 2.7, (), 'peak leg', 2.4)
    for i, (a, b) in enumerate(((1, 30), (30, 56))):
        m.cross(a, at_head(a), b, at_head(b), f'top {i}', cut=False, wide=2.2, size=3.4 - .6 * i)
        m.across(b, at_head(b), 2.1, f'top ring {i}')
    for reach, y, top in (LOWER, UPPER):
        for way in (-1, 1):
            with s.turned(*(bent or {}).get((reach, way), ())):
                arm(s, way, reach, y, top, f'arm {reach}')
                turn, by = s.stack[-1]
                ends.append(turn @ np.array((72 + way * (reach - 1), y - .8, 24)) + by)
    s.box((68.9, 77.4, 20.9), (75.1, 80, 27.1), 'plate', name='cap')
    return ends


def hung(s: Solid, at, stub: bool = True) -> None:
    """A string of insulators straight down from there, and the piece of rope in its clamp."""
    with s.turned(move=tuple(at)):
        string(s)
        if stub:
            rope(s, (0, -16.45, -8), (0, -16.45, 8), 'stub')


# --- One sheet of paint for all ------------------------------------------------------------------------------------------


def lopsided(pa: Patch) -> bool:
    """Whether its holes would lie elsewhere in a mirror."""
    a = np.asarray(pa.image.getchannel('A')) > 127
    return (a != a[:, ::-1]).mean() > .04


def shared(*solids: Solid, mats=None) -> None:
    """As {@link apoc_art.solid#together}, and more: a sheet's back shows its front's picture, and so do parts named alike up to what follows an
    {@code @} (the inner sides of four legs), or one mast alone would take a quarter of what all may. Earth is a piece of one picture everywhere."""
    known: dict[tuple, Patch] = {}
    ground_, mats = None, mats or _mats
    for s in solids:
        s._seen()
        for pa in s.patches:
            if pa.mat == 'clod':
                if ground_ is None:                                     # far from everything, so that nothing darkens it
                    ground_ = known['clod'] = Patch(np.array((0, 9e3, 0.)), np.array((EARTH, 0, 0.)), np.array((0, 0, EARTH)), np.array((0, 1, 0.)), 'clod', name='earth')
                    s._bake(ground_, mats)
                pa.twin = ground_
                continue
            name, *rest = pa.alike()
            key = (re.sub(r'@-?\d+', '', name.removesuffix(' back')), *rest)
            pa.twin = known.get(key)
            if pa.twin is not None and name.endswith(' back') and lopsided(pa.twin):
                key = (name, *rest)                                     # one with holes is another from behind
                pa.twin = known.get(key)
            if pa.twin is None:
                known[key] = pa
                s._bake(pa, mats)
    first = solids[0]
    own, first.patches = first.patches, list(known.values())
    first._pack()
    first.patches = own
    for s in solids:
        s.sheet, s.maps, s.clear = first.sheet, first.maps, first.clear
        for pa in s.patches:
            if pa.twin is ground_ and ground_ is not None:
                r, (x, y, *_) = np.random.default_rng(seed_of('earth', pa.name)), ground_.uv
                w, h = (min(EARTH, float(np.linalg.norm(v))) * 2 for v in (pa.u, pa.v))
                a, b = x + r.random() * (EARTH * 2 - w), y + r.random() * (EARTH * 2 - h)
                pa.uv = (a, b, a + w, b + h)
            elif pa.twin is not None:
                pa.uv = pa.twin.uv


EARTH = 40.0                                                            # how large, in sixteenths, the picture of earth is


# --- The one that went over ----------------------------------------------------------------------------------------------

LEAN, SAG = 50, 3                                                       # degrees from upright; and how much more it leans above where it buckled
STEM = (46, -4)                                                         # where its middle line leaves the ground: along, up
HALF = (192, 128)                                                       # how long and high the lower piece is; the upper one goes on from there


TWIST, WRUNG = 15, 7                                                    # degrees round itself, and how much more above


def tri(s: Solid, a, b, c, out, look: str, name: str) -> None:
    """A face with three corners, its paint square on it."""
    m, by = s.stack[-1]
    a, b, c = (m @ np.array(p, float) + by for p in (a, b, c))
    n = np.cross(b - a, c - a)
    if n @ (m @ np.array(out, float)) < 0: b, c, n = c, b, -n
    n, e = unit(n), unit(b - a)
    f = np.cross(n, e)                                                  # down the picture is away from a-b, so that n looks out of it
    q = np.array([((p - a) @ e, -((p - a) @ f)) for p in (a, b, c)])
    lo, size = q.min(0), np.ptp(q, 0)
    s.patches.append(Patch(a + e * lo[0] - f * lo[1], e * size[0], -f * size[1], n, look, poly=[tuple(float(v) for v in (p - lo) / size) for p in q], name=name))


def rock(s: Solid, at, size, look: str, seed, sides: int = 7, turn=(0, 0), squat: float = .55) -> None:
    """A lump with a flat top and foot, no side like another: earth or concrete, as it came out of the ground."""
    r = np.random.default_rng(seed_of('mast rock', seed))
    a = (np.arange(sides) + r.uniform(-.25, .25, sides)) / sides * 2 * math.pi
    rings = []
    for y, wide in ((-1, squat + .1), (r.uniform(-.25, .1), 1), (1, squat)):
        w = wide * r.uniform(.82, 1.12, sides)
        rings.append(np.stack([np.cos(a) * w * size[0], np.full(sides, y) * size[1] + r.normal(0, .07, sides) * size[1] * (abs(y) < 1), np.sin(a) * w * size[2]], 1))
    with s.turned(('x', turn[0], (0, 0, 0)), ('z', turn[1], (0, 0, 0)), move=tuple(at)):
        for low, high in zip(rings, rings[1:]):
            for i in range(sides):
                j = (i + 1) % sides
                mid = (low[i] + low[j] + high[i] + high[j]) / 4
                for n, q in enumerate(((high[i], low[i], low[j]), (high[i], low[j], high[j]))): tri(s, *q, (mid[0], mid[1] * .3, mid[2]), look, f'rock {seed} {i} {n} {mid[1] > 0}')
        for ring_, way in ((rings[2], 1), (rings[0], -1)):
            for i in range(sides):
                tri(s, ring_.mean(0) + (0, way * size[1] * .12, 0), ring_[i], ring_[(i + 1) % sides], (0, way, 0), look, f'rock {seed} cap {way} {i}')


def heap(s: Solid, xs, zs, high, seed) -> None:
    """Earth thrown up: a skin over heights at the crossings of {@code xs} and {@code zs}, open below."""
    h = np.array(high, float)
    r = np.random.default_rng(seed_of('mast heap', seed))
    off = r.uniform(-.34, .34, (len(zs), len(xs), 2)) * (np.min(np.diff(xs)), np.min(np.diff(zs)))
    for j, i in ((0, 0), (0, -1), (-1, 0), (-1, -1)): off[j, i] += (np.array((xs[1], zs[1])) - (xs[0], zs[0])) * .55 * (1 if i == 0 else -1, 1 if j == 0 else -1)     # no corners on the ground
    P = lambda i, j: np.array((xs[i] + off[j, i, 0], h[j][i], zs[j] + off[j, i, 1]), float)
    for j in range(len(zs) - 1):
        for i in range(len(xs) - 1):
            a, b, c, d = P(i, j), P(i, j + 1), P(i + 1, j + 1), P(i + 1, j)
            for n, q in enumerate(((a, b, c), (a, c, d)) if a[1] + c[1] > b[1] + d[1] else ((a, b, d), (b, c, d))):
                if max(p[1] for p in q) > 0: tri(s, *q, (0, 1, 0), 'clod', f'heap {seed} {i} {j} {n}')


def fallen(s: Solid) -> None:
    """The mast as it leans: two feet torn out and standing in the air with what they stood in, the other two gone into the ground. It has wrung itself round by a
    quarter above: of each pair of arms one stands up into the sky and one hangs down, for one sees it from the side, where they would be nothing else."""
    ends = []
    with s.turned(('y', TWIST, (56, 0, 56)), ('x', LEAN, (56, 0, 56)), move=(16, STEM[1], STEM[0] - 56)):
        base(s, torn=True)
        for x, seed in ((8, 'a'), (104, 'b')):                          # the ground came with them
            rock(s, (x, -5, 9), (15, 9, 15), 'clod', seed, turn=(4, -6 if x > 50 else 7))
        with s.turned(move=(32, 128, 32)): body(s)
        with s.turned(('y', WRUNG, (56, 192, 56)), ('x', SAG, (56, 192, 79))):
            for i in (1, 2):
                with s.turned(move=(32, 128 + 64 * i, 32)): body(s, i == 1)
            with s.turned(('y', 90, (72, 0, 24)), move=(-16, 320, 32)):
                ends += head(s, {(LOWER[0], 1): [('z', -24, (90, 26, 24)), ('y', 9, (90, 26, 24))], (UPPER[0], -1): [('z', 10, (60, 55, 24))]})
    for i, at in enumerate(ends):
        with s.turned(('y', 90, tuple(at))): hung(s, at, stub=i != 2)
    heap(s, (14, 30, 46, 62, 80, 98, 118), (0, 12, 26, 44, 62), ((0, 0, 0, 0, 0, 0, 0), (0, 9, 24, 26, 13, 5, 0), (3, 15, 29, 27, 16, 9, 0), (0, 8, 14, 17, 12, 6, 0), (0, 0, 0, 0, 0, 0, 0)), 'front 2')
    s.quad([(-2, -1.5, -4), (-2, -1.5, 118), (144, -1.5, 118), (144, -1.5, -4)], 'clod', both=True, name='under')     # they are closed from below, where the mast goes on
    for x, z in ((21, 90), (120, 80)):                                  # where the other two went in
        heap(s, (x - 20, x - 7, x + 8, x + 20), (z - 25, z - 9, z + 6, z + 26), ((0, 0, 0, 0), (0, 11, 8, 0), (0, 7, 11, 0), (0, 0, 0, 0)), f'in {x}')


def along(z: float) -> tuple[float, float]:
    """How high its back is there, and how wide."""
    c, u = math.sin(math.radians(LEAN)), math.cos(math.radians(LEAN))
    d, v = math.sin(math.radians(LEAN + SAG)), math.cos(math.radians(LEAN + SAG))
    up = lambda m, w: (STEM[0] + m * c - w * u, STEM[1] + m * u + w * c)
    z1, y1 = up(192, EDGE)
    on = lambda m, w: (z1 + (m - 192) * d + (EDGE - w) * v, y1 + (m - 192) * v - (EDGE - w) * d)
    line = [(*up(10, FOOT), FOOT), (*up(128, EDGE), EDGE), (z1, y1, EDGE), (*on(320, EDGE), EDGE), (*on(376, 9), 9), (*on(400, 3), 3)]
    zs, ys, ws = zip(*line)
    return float(np.interp(z, zs, ys)), float(np.interp(z, zs, ws))


def halves(whole: Solid) -> tuple[Solid, Solid]:
    """What of it lies in the lower piece and what in the upper: each face goes whole to the one it is nearer to."""
    out = []
    for n, name in enumerate(('pylon_fallen_foot', 'pylon_fallen_head')):
        by = np.array((0, HALF[1], HALF[0]), float) * n
        s = Solid(name, ground=not n, dirt=.5)
        for pa in whole.patches:
            c = pa.p + (pa.u + pa.v) / 2 - pa.n * (16 if pa.name.startswith('end@') else 0)     # the end of a leg goes with the leg
            off = [max(0, c[2] - HALF[0]) + max(0, c[1] - HALF[1]), max(0, HALF[0] - c[2]) + max(0, HALF[1] - c[1])]
            if (off[1] < off[0]) == bool(n):
                s.patches.append(replace(pa, p=pa.p - by, hull=-1))
        s.hulls = [Hull(h.n, h.d - h.n @ by, h.lo - by, h.hi - by, h.cond) for h in whole.hulls]
        out.append(s)
    return tuple(out)


def back() -> tuple[list, list]:
    """What one climbs on: its back in steps, and up to that the heap before its feet."""
    foot_, head_ = [(72, 0, 4, 92, 14, 46), (36, 0, 4, 72, 27, 44)], []
    for z in range(16, 368, 16):
        y, w = along(z + 8)
        w, y, first = max(5, round(w)), round(y), z < HALF[0]
        lo, hi = (72 - w, y - 9), (72 + w, y)
        if first: foot_.append((*lo, z, hi[0], min(hi[1], HALF[1]), z + 16))
        else: head_.append((lo[0], max(0, lo[1] - HALF[1]), z - HALF[0], hi[0], hi[1] - HALF[1], z - HALF[0] + 16))
    return [b for b in foot_ if b[1] < b[4]], [b for b in head_ if b[1] < b[4]]


@makes('pylon_base', 'pylon_body', 'pylon_head', 'pylon_fallen_foot', 'pylon_fallen_head')
def pylon(k):
    b, c, h, w = (Solid(n, ground=g, dirt=.5) for n, g in (('pylon_base', True), ('pylon_body', False), ('pylon_head', False), ('pylon_fallen', True)))
    base(b), body(c), fallen(w)
    for at in head(h): hung(h, at)
    for pa in h.patches:                                                # what is of the arms is drawn in the middle row: beside it the ropes come down
        q = pa.p + (pa.u + pa.v) / 2
        if abs(q[0] - 72) > 24: pa.near = np.array((q[0], q[1], 24))
    f, g = halves(w)
    shared(c, b, h, f, g)
    legs = lambda y0, w0, y1, w1, x, z, n: [(round(x + i * (w0 + (w1 - w0) * (t + .5) / n) - (5 if i > 0 else 0)), round(y0 + (y1 - y0) * t / n), round(z + j * (w0 + (w1 - w0) * (t + .5) / n) - (5 if j > 0 else 0)),
                                             round(x + i * (w0 + (w1 - w0) * (t + .5) / n) + (0 if i > 0 else 5)), round(y0 + (y1 - y0) * (t + 1) / n), round(z + j * (w0 + (w1 - w0) * (t + .5) / n) + (0 if j > 0 else 5))) for t in range(n) for i in (-1, 1) for j in (-1, 1)]
    k.big('pylon_base', (7, 8, 7), b, shape=[(x, 0, z, x + 14, 10, z + 14) for x in (1, 97) for z in (1, 97)] + legs(10, FOOT, 128, EDGE, 56, 56, 7), hollow=True, texture='pylon')
    k.big('pylon_body', (3, 4, 3), c, shape=legs(0, EDGE, 64, EDGE, 24, 24, 1), hollow=True, texture='pylon')
    k.big('pylon_head', (9, 5, 3), h, shape=legs(0, EDGE, 56, 9, 72, 24, 4) + [(66, 56, 18, 78, 80, 30)] + [(7, 18, 20, 56, 22, 28), (88, 18, 20, 137, 22, 28), (23, 50, 20, 62, 54, 28), (82, 50, 20, 121, 54, 28)], hollow=True, texture='pylon')
    one, two = back()
    k.big('pylon_fallen_foot', (9, 8, 12), f, shape=one, hollow=True, texture='pylon')
    k.big('pylon_fallen_head', (9, 8, 12), g, shape=two, hollow=True, texture='pylon')


@makes('steel_cable')
def steel_cable(k):
    """A rope through its cell from the middle of its back to the middle of its front, by eighths of a block: from {@code height} at the back to {@code rise}
    more at the front. 9: straight down at the front, from the top of the cell to {@code height}. All lengths show the beginning of one picture."""
    looks = {}
    for h in range(8):
        for rise in range(10):
            s = looks[h, rise] = Solid(f'steel_cable_{h}_{rise}', ground=False, dirt=0)
            if rise < 9: rope(s, (8, 2 * h + ROPE / 2, 16), (8, 2 * (h + rise) + ROPE / 2, 0))
            else: rope(s, (8, 2 * h, 0), (8, 16, 0))
    whole = looks[0, 8]                                                 # the longest
    shared(whole)
    of = {re.sub(r'@.*', '', pa.name): (pa.uv, float(np.linalg.norm(pa.v))) for pa in whole.patches}
    for (h, rise), s in looks.items():
        s.sheet, s.maps, s.clear = whole.sheet, whole.maps, whole.clear
        for pa in s.patches:
            (x0, y0, x1, y1), long = of[re.sub(r'@.*', '', pa.name)]
            pa.uv = (x0, y0, x1, y0 + (y1 - y0) * min(1, float(np.linalg.norm(pa.v)) / long))
        k.solid(f'steel_cable/{h}_{rise}', s, 'steel_cable')
    k.state('steel_cable', {f'height={h},rise={rise}': f'steel_cable/{h}_{rise}' for h, rise in looks})
    k.shape('steel_cable', [])
    coil = Solid('steel_cable_item', ground=False, dirt=0)              # in a slot: a coil of it, tied
    for i, (r, y) in enumerate(((5.8, 0), (6.4, 1.4), (5.6, 2.8), (6.2, 4.2))):
        ring_ = [(8 + r * math.cos(t), y + 1 + .5 * j / 10, 8 + r * math.sin(t)) for j, t in enumerate(np.linspace(i, i + 2 * math.pi, 11))]
        coil.tube(ring_, .75, 'strand', ends=False, detail=.5)
    coil.bake(_mats)
    k._png('textures/block/steel_cable_item.png', coil)
    k.item('steel_cable', coil, None, 'steel_cable_item')
    line = [round(t * t * 8 / 9) for t in range(8)]                     # a curve, and where one tore
    k.show('steel_cable', *[(f'steel_cable[facing=north,height={a % 8},rise={b - a}]', 0, a // 8, -z) for z, (a, b) in enumerate(zip(line, line[1:]))],
           ('steel_cable[facing=north,height=0,rise=8]', 2, 2, 0), ('steel_cable[facing=north,height=0,rise=9]', 2, 1, 1), ('steel_cable[facing=north,height=3,rise=9]', 2, 0, 1))
