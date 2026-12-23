"""The carpentry of a shrine in the woods: a roof of cypress bark that has turned to moss, old posts and beams, lattice doors, and a god's house by the
way.

The roof is built of stairs, as the towns' are ({@code Roof} in town.py): a slope that runs on from stair to stair. Bark is laid in hundreds of thin
layers, so there are no rows of tiles on it but fine courses, and its edge is as thick as an arm, cut square, every layer to be seen. How to build it:

  the slope    {@code bark_roof_stairs[half=bottom]}, facing the way it climbs; hips and valleys by its shape
  the eave     {@code bark_roof_stairs[half=top]}, one lower and one further out than the lowest of them, facing the same way: it climbs half as
               steeply, which makes the curve, has rafters under it, and turns up at the corners
  the ridge    {@code bark_roof_slab[type=bottom]} in a row on top of the slopes; where the row ends a board with a boss, and under that a pendant
  flat         {@code bark_roof_slab[type=top]}, and slabs that have others of them on two sides
"""
from __future__ import annotations

import json
import math
from dataclasses import replace

import numpy as np

from ..marks import *
from ..marks import runs as weep
from ..materials import *
from ..solid import Mat, Patch, Solid, num
from ..stuff import named
from ..surface import SS, Paint, Tone, seed_of, step
from . import FACINGS, makes
from .mast import facing, shared
from .nature import Growth
from .town import BY, CLIMB, SIDES, Face, Roof, at, axis_states, bar, cube, grouped, model, tex

BARK = Tone('#3e3a33', '#5a554b', '#767064', '#918b7d', '#aaa596', of='wood')
CUT = Tone('#332c25', '#4d4439', '#685d4f', '#837767', of='wood')
OLDWOOD = Tone('#2f2a24', '#453e35', '#5b5145', '#766b5b', '#928672', of='wood')
SOOTED = Tone('#26221d', '#37312a', '#4a4238', '#5f5649', '#786d5d', of='wood')      # lattice and doors: once black with lacquer and smoke
CHALK = Tone('#7d776a', '#9d9788', '#b9b3a3', of='paint')
GREENCOPPER = Tone('#33382f', '#4a5046', '#636a5c', '#7f8674', '#9aa08c', of='zinc')
CUSHIONS = Tone('#2d3325', '#3d4531', '#4e583b', '#606a48', '#777f5a', of='moss')

# The bark's thickness, the board under it, how high the roof's face lies over the stair's own line.
THICK, BOARD, HIGH = 4.4, 1.4, 5.8
# How far the bark's outermost edge lies under the rest. Beside a hip, which faces another way and so counts for no neighbour, a slope has such an edge too:
# there it must lie well under the hip's face, or the two would flicker from afar.
LIP = .45


# --- Paint ---------------------------------------------------------------------------------------------------------------


def mossy(p: Paint, amount: float, key: str = 'moss', cell: float = 22, where=0) -> np.ndarray:
    """Cushions of moss: they stand up from what they grow on, light above and dark at their lower rim."""
    n = p.cloud(cell, key, octaves=5, rough=.58) + (p.cloud(cell * 3.4, key, 'where', octaves=2) - .5) * .8 + where
    q = np.quantile(n, 1 - amount)
    m = step(n, q - .012, q + .012)
    deep = step(n, q, q + .22)
    p.lay(CUSHIONS, step(n, q - .11, q) * .42, .5)                      # a green film first
    p.lift(-np.clip(p.shift(m, .5, 1.1) - m, 0, 1) * .12)
    p.lay(CUSHIONS, m, np.clip(.34 + deep * .30 + (p.cloud(4.6, key, 'light', octaves=3) - .5) * .8, 0, 1), up=.8)
    return m


def bark(along: str, w: int = 8, h: int = 8, courses: int = 6, moss: float = .44) -> Paint:
    """The slope from above; its courses run along {@code along}. A course is a hand's breadth, its lower edge ragged and in shade: no more, for bark
    lies nearly smooth."""
    p = Paint(w, h, 'bark roof')
    x, y = (p.x, p.y)
    deep = 32 / courses
    wob = (p.cloud(26, 'wob', octaves=3) - .5) * 4.2 + (p.cloud(5, 'rag', octaves=2) - .5) * 2.6
    row = np.floor((y + wob) / deep)
    b = (y + wob) / deep - row
    own = p.rng('row').random(64)[row.astype(int) % (h * courses) % 64]
    piece = 25.6
    off = p.rng('off').random(64)[row.astype(int) % (h * courses) % 64] * piece
    col = np.floor((x + off) / piece).astype(int)
    a = ((x + off) / piece) % 1
    luck = p.rng('strip').random((64, 64))[row.astype(int) % (h * courses) % 64, col % int(p.w / piece) % 64]
    p.fill(BARK, np.clip(.50 + (own - .5) * .12 + (luck - .5) * .20 + (p.cloud(60, 'broad', octaves=2) - .5) * .26 + (p.cloud(8, 'strips', octaves=3, stretch=.35) - .5) * .28, 0, 1))
    p.lift(-step(np.abs(b - .5), .36, .47) * .085)                      # where one course ends on the next
    p.lift(-step(np.abs(a - .5), .475, .495) * .04 * step(luck, .55, .65))
    p.lift((p.cloud(2.2, 'fine', octaves=2, stretch=.5) - .5) * .03, flat=True)
    lost = step(luck, .972, .978)                                       # strips that slid off: darker, younger bark
    p.lay(CUT, lost * step(b, .1, .2) * .8, .45)
    p.lay(Tone('#6f7266', '#8b8e80', '#a5a797', of='moss'), p.patches(.13, 9, 'lichen', edge=.05) * .6, .5)
    mossy(p, moss, where=step(np.abs(b - .5), .3, .5) * .05)
    if along == 'z':
        q = Paint(h, w, 'bark roof z')
        q.lab, q.alpha = np.rot90(p.lab).copy(), np.rot90(p.alpha).copy()
        return q
    return p


def courses_side() -> Paint:
    """Bark on a side: courses hung one over another, wet streaks down them."""
    p = Paint(4, 4, 'bark side')
    y = p.y + (p.cloud(7, 'rag', octaves=3) - .5) * 2.4
    row, b = np.floor(y / 8).astype(int), (y / 8) % 1
    own = p.rng('row').random(16)[row % 16]
    p.fill(BARK, np.clip(.44 + (own - .5) * .2 + (p.cloud(11, 'strip', octaves=3, stretch=3) - .5) * .5, 0, 1))
    p.lift(-step(b, .12, 0) * .13 + step(b, .72, .98) * .05)
    p.lay(CUSHIONS, p.patches(.12, 13, 'moss', edge=.05) * .9, .42)
    return p


def trims() -> Paint:
    """The narrow pieces, one under another, each 32 sixteenths long: the cut edge of the bark, the barge board, the bark rolled over an edge, a board's
    edge, a rafter's side, a rafter's end."""
    p = Paint(2, 2, 'bark trim')
    x, y = p.x, p.y
    u = (x % 32)
    wrap_ = lambda cell, key, **kw: p.cloud(cell, key, **kw)
    band_ = lambda a, b: step(y, a * 2 - .01, a * 2 + .01) * step(y, b * 2 + .01, b * 2 - .01)
    p.fill(CUT, .4)
    # the cut edge: 0 to 5. Layers of a texel and a half, each its own shade, a few stepped back
    t = y + (wrap_(20, 'sag', octaves=2, stretch=.4) - .5) * 1.2
    lay = np.floor(t / 1.9).astype(int)
    f = (t / 1.9) % 1
    shade = p.rng('layers').random(40)[lay % 40]
    edge = np.clip(.52 + (shade - .5) * .5 - step(np.abs(f - .5), .28, .48) * .42 + (wrap_(5, 'e', octaves=3, stretch=.3) - .5) * .35 - y * .02, 0, 1)
    p.lay(CUT, band_(0, 5), edge)
    drip = 1.6 + 4.6 * step(wrap_(8, 'drip', octaves=3), .45, .95)[0][None] * np.ones_like(y)
    m = step(y, drip + .3, drip - .3) * band_(0, 5) * step(wrap_(13, 'some', octaves=2)[0][None] * np.ones_like(y), .38, .5)
    p.lay(CUSHIONS, m, np.clip(.55 - y * .05 + (wrap_(3, 'ml', octaves=3) - .5) * .7, 0, 1))
    # the barge board: 6 to 12
    n = y - 12
    p.lay(OLDWOOD, band_(6, 12), np.clip(.5 + (wrap_(5, 'g', octaves=4, stretch=.1) - .5) * .8, 0, 1))
    p.lift((step(n, 2.4, 1.2) * .06 - step(np.abs(n - 2.4), .8, .2) * .16 - step(np.abs(n - 10.2), .7, .2) * .10) * band_(6, 12))
    # rolled bark: 13 to 19
    n = y - 26
    p.lay(BARK, band_(13, 19), np.clip(.5 + (wrap_(4, 'roll', octaves=3, stretch=.6) - .5) * .5, 0, 1))
    p.lift(np.interp(n, [0, 3, 6, 9, 12], [-.09, .02, .06, .02, -.09]) * band_(13, 19))
    m = p.patches(.55, 12, 'roll moss', edge=.06, octaves=4) * band_(13, 19)
    p.lay(CUSHIONS, m, np.clip(.45 + (wrap_(3, 'rl', octaves=3) - .5) * .8, 0, 1))
    # the board under the bark: 20 to 22; a rafter: 23 to 26
    for a, b, t_ in ((20, 22, .42), (23, 26, .5)):
        p.lay(OLDWOOD, band_(a, b), np.clip(t_ + (wrap_(6, f'g{a}', octaves=4, stretch=.12) - .5) * .7, 0, 1))
    p.lift(-step(np.abs(y - 41), .9, .3) * .06)
    # rafters' ends, once painted white against the wet: 27 to 30
    p.lay(CHALK, band_(27, 30), np.clip(.5 + (wrap_(3, 'c', octaves=3) - .5) * .9, 0, 1))
    p.lay(OLDWOOD, band_(27, 30) * step(wrap_(4, 'gone', octaves=4), .5, .6), .5)
    return p


U = lambda v: v / 2                                                     # from sixteenths to the uv of the trim sheet, two blocks wide


def copper() -> Paint:
    """The sheet over the ridge, brown copper gone green where the rain stands: a fold every half block."""
    p = Paint(1, 1, 'ridge copper')
    p.fill(GREENCOPPER, np.clip(.5 + (p.cloud(9, 'g', octaves=4) - .5) * .7, 0, 1))
    p.lay(Tone('#3a2f26', '#54463a', '#6d5d4e', of='zinc'), p.patches(.4, 9, 'brown', edge=.16) * .8, .5)
    e = p.every(16, 1.0, 'x', 8.5)
    p.lift(-e * .10 + p.shift(e, 1, 0) * .06)
    p.lay(CUSHIONS, p.patches(.14, 7, 'moss', edge=.05), .45)
    return p


HORN = ((0, 1.7), (1.1, 3.4), (2.9, 3.9), (4.7, 3.2), (6.7, 3.7), (9.0, 6.2), (11.4, 8.0))      # the ridge's end board: how far down, half how wide
LEAF_ = ((0, 5.6), (1.6, 6.6), (3.4, 5.4), (5.0, 3.0), (6.4, 4.4), (8.6, 4.9), (10.4, 2.7), (12, .3))   # the pendant


def carved(p: Paint) -> None:
    """Two blocks wide: the board at the ridge's end, copper over wood, a boss on it; and the pendant under the gable's peak, cut out of plank."""
    p.fill(OLDWOOD, np.clip(.50 + (p.cloud(5, 'g', octaves=3, stretch=4) - .5) * .7, 0, 1))
    a, b = (p.x - 16.5) / 2, p.y / 2
    half = np.interp(b, *zip(*HORN))
    left = p.x < 34
    p.lay(GREENCOPPER, left, np.clip(.5 + (p.cloud(7, 'c', octaves=4) - .5) * .9, 0, 1))
    p.lay(Tone('#3a2f26', '#54463a', '#6d5d4e', of='zinc'), p.patches(.3, 8, 'brown', edge=.2) * left * .7, .5)
    p.lift(step(half - np.abs(a), 1.0, .5) * left * .07 - step(np.abs(half - np.abs(a) - 1.2), .4, .15) * left * .14)
    p.emboss(p.disc(16.5, 9.6, 5.0) * left, .12, .16)
    p.lift(-np.clip(p.disc(16.5, 9.6, 3.4) - p.disc(16.5, 9.6, 2.4), 0, 1) * .13)
    p.lift(-p.box(3, 18.4, 30, 19.4, .3) * .14)
    a = (p.x - 49) / 2
    half = np.interp(b, *zip(*LEAF_))
    keep = step(np.abs(a), half + .12, half - .12) * step(b, 12, 11.9) * (1 - p.disc(49, 15.4, 1.7))
    right = ~left
    p.lift(-step(half - np.abs(a), .9, .4) * right * .13 + step(np.abs(half - np.abs(a) - 1.4), .4, .1) * right * .08)
    p.emboss(p.disc(49, 5.6, 2.9) * right, .12, .16)
    p.lay(CUSHIONS, p.patches(.10, 7, 'moss', edge=.05), .4)
    p.cut(right * (1 - keep))


def sprouts(p: Paint) -> None:
    """What has seeded itself in the moss: a cedar a span high, and a tuft of fern."""
    g = Growth(p, 'sprouts')
    r = g.r
    pine = Tone('#2c3524', '#3f4a33', '#566246', '#6f7b5b', '#8a9474', of='leaf')
    g.stalk([(8, 32), (8.4, 20), (8, 6)], 1.1, OLDWOOD, .5)
    for i in range(11):
        y = 8 + i * 2.0
        l = 1.6 + i * .52
        for way in (-1, 1):
            for k_ in range(3): g.blade(8.2, y, 8.2 + way * l * (1 - .25 * k_), y - 1.8 + k_ * 1.6 + r.normal(0, .5), 1.5, pine, .15, .5 + .05 * (way < 0) + r.normal(0, .06), .2)
    for i in range(9):
        a = -90 + (i - 4) * 19 + r.normal(0, 4)
        n = r.uniform(11, 16)
        c, d = math.cos(math.radians(a)), math.sin(math.radians(a))
        pts = [(24 + c * n * f, 32 + d * n * f + 5 * f * f * abs(c)) for f in np.linspace(0, 1, 7)]
        g.stalk(pts, .8, CUSHIONS, .3)
        for j, (x, y) in enumerate(pts[1:], 1):
            z = 3.4 * (1 - j / 7.5)
            for way in (-1, 1): g.leaf(x, y, a + way * 62, z, CUSHIONS, .42 + .05 * j + r.normal(0, .05), 'long', .14)
    g.done()


# --- The slope -----------------------------------------------------------------------------------------------------------


class Bark(Roof):
    high = HIGH
    fold = [(3.1, -3.3), (1.8, -.4), (0, .5), (-1.8, -.4), (-3.1, -3.3)]     # the bark bent over a hip: across, up
    #: the face of the covering, from its low edge to its high one: along, up
    line = ((0, HIGH), (16, 16 + HIGH))
    plank = (5.6, 5.6)                                                  # how deep the barge board is, at the low edge and at the high one
    foot = 0.0                                                          # how high the wood reaches down at the low edge

    def up(self, z: float) -> float:
        return float(np.interp(z, *zip(*self.line)))

    def pieces(self):
        return list(zip(self.line, self.line[1:]))

    def slope(self):
        return [Face([(0, b, z1), (0, a, z0), (16, a, z0), (16, b, z1)], '@', (0, 1, -.99)) for (z0, a), (z1, b) in self.pieces()]

    def low(self) -> list[Face]:
        """The eave: the bark's edge cut square, and the board it lies on, a little behind."""
        y = self.up(0)
        a, b = y - THICK, y - THICK - BOARD
        return [Face([(16, y, 0, U(0), U(0)), (16, a, 0, U(0), U(THICK)), (0, a, 0, U(16), U(THICK)), (0, y, 0, U(16), U(0))], 'trim', (0, 0, -1)),
                Face([(0, a, 0, U(0), U(20)), (0, a, 1.2, U(0), U(21.2)), (16, a, 1.2, U(16), U(21.2)), (16, a, 0, U(16), U(20))], 'trim', (0, -1, 0)),
                Face([(16, a, 1.2, U(0), U(20)), (16, b, 1.2, U(0), U(20 + BOARD)), (0, b, 1.2, U(16), U(20 + BOARD)), (0, a, 1.2, U(16), U(20))], 'trim', (0, 0, -1))]

    def edge(self, west: bool) -> list[Face]:
        """Where the roof ends over a gable: the bark goes out past the wall, a barge board under it."""
        s = -1 if west else 1
        wall, out, plank = (0, -1.8, -.7) if west else (16, 17.8, 16.7)
        faces = []
        for (z0, a), (z1, b) in self.pieces():
            u = lambda z: U(z if west else 16 - z)
            strip = lambda x, hi, lo, v0, v1: Face([(x, a + hi, z0, u(z0), U(v0)), (x, a + lo, z0, u(z0), U(v1)), (x, b + lo, z1, u(z1), U(v1)), (x, b + hi, z1, u(z1), U(v0))], 'trim', (s, 0, 0))
            lo0, lo1 = (THICK + float(np.interp(z, (0, 16), self.plank)) for z in (z0, z1))
            board = lambda x, w: Face([(x, a - THICK, z0, u(z0), U(6)), (x, a - lo0, z0, u(z0), U(6 + lo0 - THICK)), (x, b - lo1, z1, u(z1), U(6 + lo1 - THICK)), (x, b - THICK, z1, u(z1), U(6))], 'trim', (w, 0, 0))
            faces += [strip(out, -LIP, -THICK, LIP, THICK), board(plank, s), board(wall + .15 * s, -s),
                      Face([(out, a - LIP, z0, u(z0), U(13.4)), (wall, a - LIP, z0, u(z0), U(15.2)), (wall, b - LIP, z1, u(z1), U(15.2)), (out, b - LIP, z1, u(z1), U(13.4))], 'trim', (0, 1, -.99)),
                      Face([(out, a - THICK, z0, 0, U(20)), (wall, a - THICK, z0, 0, U(21.8)), (wall, b - THICK, z1, U(16), U(21.8)), (out, b - THICK, z1, U(16), U(20))], 'trim', (0, -1, .9)),
                      Face([(plank, a - lo0, z0, 0, U(11)), (wall, a - lo0, z0, 0, U(11.7)), (wall, b - lo1, z1, U(16), U(11.7)), (plank, b - lo1, z1, U(16), U(11))], 'trim', (0, -1, .9))]
            for z, y, w in ((z0, a, -1), (z1, b, 1)):                   # its ends, where the slope begins and where it stops
                if (w < 0) == (z == 0) or (w > 0) == (z == 16):
                    if z in (0, 16):
                        e = .05 if z == 0 else 15.95                        # a hair behind a hip's own front, for the same reason
                        faces += [Face([(out, y - LIP, e, U(0), 0), (out, y - THICK, e, U(0), U(THICK)), (wall, y - THICK, e, U(1.8), U(THICK)), (wall, y - LIP, e, U(1.8), 0)], 'trim', (0, 0, w)),
                                  Face([(plank, y - THICK, e, U(0), U(6)), (plank, y - (lo0 if w < 0 else lo1), e, U(0), U(11.6)), (wall, y - (lo0 if w < 0 else lo1), e, U(.7), U(11.6)), (wall, y - THICK, e, U(.7), U(6))], 'trim', (0, 0, w))]
        return faces

    def side(self, side: str) -> list[Face]:
        """What lies under the covering at its west or east end: boards, up to the bark."""
        x = 0 if side == 'west' else 16
        u = (lambda z: z) if side == 'west' else (lambda z: 16 - z)
        out = []
        for (z0, a), (z1, b) in self.pieces():
            lo0, lo1 = self.under(z0), self.under(z1)
            front = [(0, a - THICK), (1.2, a - THICK), (1.2, lo0)] if z0 == 0 else [(z0, lo0)]     # its board stands back under the bark
            out.append(Face([(x, y, z, u(z), 16 - y) for z, y in [(z0, a), *front, (z1, lo1), (z1, b)]], 'wood', (x - 8, 0, 0)))
        return out

    def under(self, z: float) -> float:
        return self.foot

    def tall(self) -> list[Face]:
        """The back."""
        y, low = self.up(16), self.under(16)
        return [Face([(0, y, 16, 0, 16 - y), (0, low, 16, 0, 16 - low), (16, low, 16, 16, 16 - low), (16, y, 16, 16, 16 - y)], 'wood', (0, 0, 1))]

    def below(self) -> list[Face]:
        return [Face([(0, 0, 16, 0, 0), (0, 0, 0, 0, 16), (16, 0, 0, 16, 16), (16, 0, 16, 16, 0)], 'wood', (0, -1, 0), 'down')]

    # -- as the kit wants them: climbing south
    def straight(self) -> list[Face]:
        faces = self.slope() + self.low() + self.tall() + self.below()
        for side in ('west', 'east'):
            for f in self.side(side) + self.edge(side == 'west'):
                f.when = {side: False}
                faces.append(f)
        return faces

    def corner(self, inner: bool) -> list[Face]:
        south, east = self.slope() + self.low() + self.lowside(), [f.turned(3) for f in self.slope() + self.low() + self.lowside()]
        k = -1 if inner else 1
        faces = [f for f in ([g.cut((-k, k)) for g in south] + [g.cut((k, -k)) for g in east]) if f]
        for f in faces: f.look = f.look.replace('@', 'south')
        back = self.tall()
        if inner:
            faces += back + [f.turned(3) for f in back] + self.side('west') + [f.turned(3) for f in self.side('east')]
            faces += self.seam(True)
        else:
            faces += self.side('east') + [f.turned(3) for f in self.side('west')] + self.seam(False)
        return faces + self.below()

    def lowside(self) -> list[Face]:
        """What of the underside is cut at a corner too."""
        return []

    def seam(self, inner: bool) -> list[Face]:
        """Over the joint of two slopes, from (0, 0) to (16, 16): bark bent over it, or laid into it."""
        out = []
        for (z0, a), (z1, b) in self.pieces():
            if inner:
                w, v = 2.6, 2.6 if z0 else 0                            # it begins in a point
                out += [Face([(z1 - w, b + .05, z1, U(0), U(13)), (z0 - v, a + .05, z0, U(16), U(13)), (z0, a + .3, z0, U(16), U(16)), (z1, b + .3, z1, U(0), U(16))], 'trim', (.3, 1, 0)),
                        Face([(z1, b + .3, z1, U(0), U(16)), (z0, a + .3, z0, U(16), U(16)), (z0, a + .05, z0 - v, U(16), U(19)), (z1, b + .05, z1 - w, U(0), U(19))], 'trim', (0, 1, .3))]
            else:
                out += rolled((z0, a - .3, z0), (z1, b - .3, z1), self.fold, (z0 == 0, z1 == 16), True)
        return out


def rolled(a, b, shape: list, ends=(True, True), closed: bool = False) -> list[Face]:
    """A roll of bark from a to b: {@link bar} with its paint on the trim sheet."""
    faces = bar(a, b, shape, 'trim', ends=ends, closed=closed)
    for f in faces:
        us, vs = [q[3] for q in f.p], [q[4] for q in f.p]
        for q in f.p: q[3], q[4] = U(min(16, max(0, q[4] - min(vs)))), U(13 + min(6, q[3] * 6 / 6.4 if max(us) < 7 else q[3] - min(us)))
    return faces


class Eave(Bark):
    """The lowest course: half as steep, on rafters. It stands in the cell under its neighbour's."""
    line = ((0, 13.4), (7, 16.4), (16, 16 + HIGH))
    plank = (BOARD + 1.9, 5.6)
    fold = [(2.6, -2.0), (1.6, -.1), (0, .7), (-1.6, -.1), (-2.6, -2.0)]
    RAFTERS = (2.67, 8.0, 13.33)

    def under(self, z: float) -> float:
        return self.up(z) - THICK - BOARD

    def below(self) -> list[Face]:
        return []

    def lowside(self) -> list[Face]:
        out = []
        for (z0, a), (z1, b) in self.pieces():
            z = max(z0, 1.2)
            y0, y1 = self.under(0) if z0 == 0 else self.under(z), self.under(z1)
            out.append(Face([(0, y1, z1, 0, 16 - z1), (0, y0, z, 0, 16 - z), (16, y0, z, 16, 16 - z), (16, y1, z1, 16, 16 - z1)], 'wood', (0, -1, .5)))
        r, d = .95, 2.0
        z0, z1 = 2.6, 16
        y0, y1 = self.under(z0) + .2, self.under(z1) + .2
        for n, x in enumerate(self.RAFTERS):
            for s in (-1, 1):
                out.append(Face([(x + s * r, y1, z1, U(0), U(23)), (x + s * r, y0, z0, U(13), U(23)), (x + s * r, y0 - d, z0, U(13), U(25)), (x + s * r, y1 - d, z1, U(0), U(25))], 'trim', (s, 0, 0)))
            out.append(Face([(x - r, y1 - d, z1, U(16), U(23)), (x - r, y0 - d, z0, U(3), U(23)), (x + r, y0 - d, z0, U(3), U(24.9)), (x + r, y1 - d, z1, U(16), U(24.9))], 'trim', (0, -1, .5)))
            u = n * 5 + 2
            out.append(Face([(x + r, y0, z0, U(u), U(27.3)), (x + r, y0 - d, z0, U(u), U(27.3 + d)), (x - r, y0 - d, z0, U(u + 2 * r), U(27.3 + d)), (x - r, y0, z0, U(u + 2 * r), U(27.3))], 'trim', (0, 0, -1)))
            out.append(Face([(x - r, y1 - .2, z1, 0, U(23)), (x - r, y1 - d, z1, 0, U(25)), (x + r, y1 - d, z1, U(1.9), U(25)), (x + r, y1 - .2, z1, U(1.9), U(23))], 'trim', (0, 0, 1)))
        return out

    def straight(self) -> list[Face]:
        return super().straight() + self.lowside()

    def corner(self, inner: bool) -> list[Face]:
        faces = super().corner(inner)
        y0, y1 = self.under(2), self.under(16)
        beam = bar((2, y0 - 1.4, 2), (16, y1 - 1.4, 16), [(1.5, 1.3), (1.5, -1.5), (-1.5, -1.5), (-1.5, 1.3)], 'trim')
        for f in beam:
            for q in f.p: q[3], q[4] = U(q[4] % 16.01), U(23 + min(3, q[3] * .45))
        faces += beam
        if not inner:                                                   # it turns up towards its corner
            for f in faces:
                for q in f.p: q[1] += 3.0 * (max(0, 1 - max(0, q[0]) / 16) * max(0, 1 - max(0, q[2]) / 16)) ** .8
            faces = [g for f in faces for g in planar(f)]
        return faces


def planar(f: Face) -> list[Face]:
    """A face whose corners no longer lie in one plane, as its triangles."""
    p = f.p
    n = np.cross(p[1][:3] - p[0][:3], p[2][:3] - p[0][:3])
    if len(p) == 3 or all(abs((q[:3] - p[0][:3]) @ n) < .02 * np.linalg.norm(n) for q in p[3:]): return [f]
    return [Face([p[0], a, b], f.look, f.out, f.cull, f.when) for a, b in zip(p[1:], p[2:])]


# --- The ridge -----------------------------------------------------------------------------------------------------------


def grown(roof: Bark, at_, kind: int, size: float, turn: float) -> list[Face]:
    """A seedling in the moss there: two sheets crossed. {@code kind}: 0 a cedar, 1 a fern."""
    x, z = at_
    y, out = roof.up(z) - .6, []
    for a in (turn, turn + 90):
        c, d = math.cos(math.radians(a)) * size / 2, math.sin(math.radians(a)) * size / 2
        for s in (-1, 1):
            u0, u1 = (8 * kind, 8 * kind + 8)[::s]
            out.append(Face([(x - s * c, y + size * 2 - .4, z - s * d, u0, 0), (x - s * c, y, z - s * d, u0, 16), (x + s * c, y, z + s * d, u1, 16), (x + s * c, y + size * 2 - .4, z + s * d, u1, 0)], 'sprouts', (s * -d, 0, s * c)))
    return out


def horn(x0: float, x1: float, y: float) -> list[Face]:
    """The north half of the board that ends a ridge, from {@code y} down, its two faces and its rim."""
    uv = lambda b, h: ((16.5 / 2 - h) / 2, b)
    out = []
    for (b, h), (c, w) in zip(HORN, HORN[1:]):
        for x, s in ((x0, -1), (x1, 1)):
            out.append(Face([(x, y - b, 8, *uv(b, 0)), (x, y - c, 8, *uv(c, 0)), (x, y - c, 8 - w, *uv(c, w)), (x, y - b, 8 - h, *uv(b, h))], 'carved', (s, 0, 0)))
        out.append(Face([(x0, y - b, 8 - h, 1, 6), (x0, y - c, 8 - w, 1, 6 + math.hypot(c - b, w - h)), (x1, y - c, 8 - w, 2.6, 6 + math.hypot(c - b, w - h)), (x1, y - b, 8 - h, 2.6, 6)], 'copper', (0, w - h, -(c - b))))
    out.append(Face([(x0, y, 8 - HORN[0][1], 1, 0), (x0, y, 8, 1, 1.7), (x1, y, 8, 2.6, 1.7), (x1, y, 8 - HORN[0][1], 2.6, 0)], 'copper', (0, 1, 0)))
    return out


def crest() -> list[Face]:
    """A ridge along x: the last of both slopes, a box of boards on them, a cover of copper over it; a board with a boss where it ends, a pendant under
    the peak of the gable."""
    h, out = HIGH, []
    z1, y1 = 5.2, h + 5.2 * .72
    base, top, w = y1 - 1.2, y1 + 5.0, 3.4
    for turn in (0, 2):
        f = [Face([(0, y1, z1), (0, h, 0), (16, h, 0), (16, y1, z1)], '@', (0, 1, -.99)),
             Face([(16, top, 8 - w, U(0), U(6)), (16, base, 8 - w, U(0), U(12)), (0, base, 8 - w, U(16), U(12)), (0, top, 8 - w, U(16), U(6))], 'trim', (0, 0, -1)),
             Face([(0, top + 2.2, 8, 0, 0), (0, top + .7, 8 - w - 1.3, 0, 5), (16, top + .7, 8 - w - 1.3, 16, 5), (16, top + 2.2, 8, 16, 0)], 'copper', (0, 1, -.4)),
             Face([(16, top + .7, 8 - w - 1.3, 0, 5), (16, top - .4, 8 - w - 1.3, 0, 6.1), (0, top - .4, 8 - w - 1.3, 16, 6.1), (0, top + .7, 8 - w - 1.3, 16, 5)], 'copper', (0, 0, -1)),
             Face([(0, top - .4, 8 - w - 1.3, 0, 8), (0, top - .4, 8 - w, 0, 9.3), (16, top - .4, 8 - w, 16, 9.3), (16, top - .4, 8 - w - 1.3, 16, 8)], 'copper', (0, -1, 0))]
        # where the row ends, over a gable (made for the west end; the other half and the other end are this one turned)
        a = [Face([(-1.8, h - LIP, 0, U(0), U(LIP)), (-1.8, h - THICK, 0, U(0), U(THICK)), (-1.8, y1 + 2.0 - THICK, 8, U(8), U(THICK)), (-1.8, y1 + 2.0 - LIP, 8, U(8), U(LIP))], 'trim', (-1, 0, 0)),
             Face([(-.7, h - THICK, 0, U(0), U(6)), (-.7, h - THICK - 5.6, 0, U(0), U(11.6)), (-.7, y1 + 2.0 - THICK - 5.6, 8, U(8), U(11.6)), (-.7, y1 + 2.0 - THICK, 8, U(8), U(6))], 'trim', (-1, 0, 0)),
             Face([(-1.8, h - THICK, 0, 0, U(20)), (0, h - THICK, 0, 0, U(21.8)), (0, y1 + 2.0 - THICK, 8, U(8), U(21.8)), (-1.8, y1 + 2.0 - THICK, 8, U(8), U(20))], 'trim', (0, -1, .9)),
             Face([(-.7, h - THICK - 5.6, 0, 0, U(11)), (0, h - THICK - 5.6, 0, 0, U(11.7)), (0, y1 + 2.0 - THICK - 5.6, 8, U(8), U(11.7)), (-.7, y1 + 2.0 - THICK - 5.6, 8, U(8), U(11))], 'trim', (0, -1, .9)),
             *(Face([(-1.8, b - LIP, z, U(z), U(13.4)), (0, b - LIP, z, U(z), U(15.2)), (0, d - LIP, w_, U(w_), U(15.2)), (-1.8, d - LIP, w_, U(w_), U(13.4))], 'trim', (0, 1, -.9)) for (z, b), (w_, d) in (((0, h), (8, y1 + 2.0)),)),
             Face([(.12, h, 0, 0, 16 - h), (.12, 0, 0, 0, 16), (.12, 0, 8, 8, 16), (.12, y1 + 2.0, 8, 8, 16 - y1 - 2.0)], 'wood', (-1, 0, 0)),
             Face([(0, h - THICK, 0, U(0), U(6)), (0, h - THICK - 5.6, 0, U(0), U(11.6)), (0, y1 + 2.0 - THICK - 5.6, 8, U(8), U(11.6)), (0, y1 + 2.0 - THICK, 8, U(8), U(6))], 'trim', (1, 0, 0)),
             Face([(-1.8, h, 0, 0, 0), (-1.8, h - THICK, 0, 0, U(THICK)), (0, h - THICK, 0, U(1.8), U(THICK)), (0, h, 0, U(1.8), 0)], 'trim', (0, 0, -1)),
             Face([(-.7, h - THICK, 0, 0, U(6)), (-.7, h - THICK - 5.6, 0, 0, U(11.6)), (0, h - THICK - 5.6, 0, U(.7), U(11.6)), (0, h - THICK, 0, U(.7), U(6))], 'trim', (0, 0, -1)),
             *horn(-1.1, .5, top + 4.6),
             *(Face([(-1.3 + e, y, 8, 12.25, .1), (-1.3 + e, y - 12, 8, 12.25, 12.1), (-1.3 + e, y - 12, 8 - 6.8, 8.85, 12.1), (-1.3 + e, y, 8 - 6.8, 8.85, .1)], 'carved', (s, 0, 0)) for y in (y1 - THICK + 1.0,) for e, s in ((0, -1), (.02, 1)))]
        mirror = lambda g: Face([np.array([16 - q[0], *q[1:]]) for q in g.p], g.look, (-g.out[0], g.out[1], g.out[2]))
        for g, side in [(g, 'west') for g in a] + [(mirror(g), 'east') for g in a]:
            g.when = {side: False}
            f.append(g)
        out += [g.turned(turn) for g in f]
    c = w + 1.3
    for x, s in ((0, -1), (16, 1)):
        a, b, y = 8 - w, 8 + w, h + (8 - w) * .72                       # at these the box goes through the slopes
        out += [*(Face([(x, 8, z0, z0, U(6)), (x, y, z1_, z1_, U(8)), (x, 8, z1_, z1_, U(6))], 'trim', (s, 0, 0)) for z0, z1_ in ((3.05, a), (12.95, b))),
                Face([(x, base, a, 5, U(8)), (x, 8, a, 5, U(9)), (x, 8, b, 11, U(9)), (x, base, b, 11, U(8))], 'trim', (s, 0, 0)),
                Face([(x, top - .4, a, 0, U(6.4)), (x, base, a, 0, U(12)), (x, base, b, U(2 * w), U(12)), (x, top - .4, b, U(2 * w), U(6.4))], 'trim', (s, 0, 0)),
                Face([(x, top + .7, 8 - c, 0, 5), (x, top - .4, 8 - c, 0, 6.1), (x, top - .4, 8 + c, 2 * c, 6.1), (x, top + .7, 8 + c, 2 * c, 5)], 'copper', (s, 0, 0)),
                Face([(x, top + 2.2, 8, c, 3.5), (x, top + .7, 8 - c, 0, 5), (x, top + .7, 8 + c, 2 * c, 5)], 'copper', (s, 0, 0))]
    for z, s in ((0, -1), (16, 1)):
        out.append(Face([(0, h, z, 0, 16 - h), (0, 0, z, 0, 16), (16, 0, z, 16, 16), (16, h, z, 16, 16 - h)], 'wood', (0, 0, s)))
    out.append(Face([(0, 0, 16, 0, 0), (0, 0, 0, 0, 16), (16, 0, 0, 16, 16), (16, 0, 16, 16, 0)], 'wood', (0, -1, 0), 'down'))
    return out


def plain(lo: float, hi: float, when: dict | None = None) -> list[Face]:
    """A flat piece: bark over boards, its cut edge where it ends."""
    out = [Face([(0, hi, 0), (0, hi, 16), (16, hi, 16), (16, hi, 0)], 'flat', (0, 1, 0), when=when),
           Face([(0, lo, 16), (0, lo, 0), (16, lo, 0), (16, lo, 16)], 'wood', (0, -1, 0), 'down' if lo == 0 else None, when=when)]
    m = hi - THICK
    for n in range(4):
        for f in (Face([(16, hi, 0, U(0), 0), (16, m, 0, U(0), U(THICK)), (0, m, 0, U(16), U(THICK)), (0, hi, 0, U(16), 0)], 'trim', (0, 0, -1), when={'north': False}),
                  Face([(16, m, 0, U(0), U(20)), (16, lo, 0, U(0), U(20 + min(2, m - lo))), (0, lo, 0, U(16), U(20 + min(2, m - lo))), (0, m, 0, U(16), U(20))], 'trim', (0, 0, -1), when={'north': False})):
            g = f.turned(n)
            if when: g.when = when                                      # beside a ridge it stands higher than that: closed all round
            out.append(g)
    return out


# --- Written -------------------------------------------------------------------------------------------------------------

RING = ('south', 'west', 'north', 'east')


def put(k, name: str, faces: list[Face], textures: dict, climb: dict, way: str | None = None, item: str = '') -> None:
    """A model of faces; one that shows the slope ('@', or a way) takes the sheet of the way it leans."""
    used = {'particle': climb['south']}
    for f in faces:
        if f.look in RING:
            f.look = 'c_' + max(RING, key=lambda w: -np.dot(f.out, BY[w])) if way is None else 'c_' + way
            used[f.look] = climb[f.look[2:]]
        else:
            used[f.look] = textures[f.look]
    quads, parts = grouped(faces)
    for q in quads:
        if q['texture'] == '#sprouts': q.update(shade=False, ambientocclusion=False)
    sheets = {t: (8, 8) for t in used if t.startswith('c_') or t == 'flat'}
    if 'wood' in used: sheets['wood'] = (4, 4)
    model(k, name, used, sheets, quads=quads, parts=parts, clear=True, item=item)


@makes('bark_roof', 'bark_roof_stairs', 'bark_roof_slab')
def bark_roof(k):
    id = 'bark_roof'
    ns, ew = tex(k, f'{id}_ns', bark('x')), tex(k, f'{id}_ew', bark('z'))
    climb = {'south': ns, 'north': ns, 'east': ew, 'west': ew}
    end = Paint(2, 1, 'bark carved', wrap=False)
    carved(end)
    green = Paint(1, 1, 'bark sprouts', wrap=False)
    sprouts(green)
    green.be('leaf')
    small = {'trim': tex(k, f'{id}_trim', trims()), 'copper': tex(k, f'{id}_copper', copper()), 'carved': tex(k, f'{id}_carved', end), 'sprouts': tex(k, f'{id}_sprouts', green),
             'wood': at(k, 'town_roof_boards'), 'flat': ns, 'top': ns}
    tex(k, id, courses_side())
    model(k, id, {'side': at(k, id), 'up': ns, 'down': small['wood']}, {'side': (4, 4), 'up': (8, 8), 'down': (4, 4)}, [cube({**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#down'})])
    k.state(id, {'': id}, False)
    sid, out = f'{id}_stairs', {}
    names = {}
    for half, roof in (('bottom', Bark()), ('top', Eave())):
        for n, way in enumerate(RING):
            for kind, made in (('', roof.straight()), ('_inner', roof.corner(True)), ('_outer', roof.corner(False))):
                name = f'{sid}{"_eave" if half == "top" else ""}{kind}_{way}'
                put(k, name, [f.turned(n) for f in made], small, climb, None if kind else way, item=sid if name == f'{sid}_east' else '')
                names[half, kind, way if not kind else frozenset((way, RING[(n + 3) % 4]))] = name
            for v, some in enumerate((((5.2, 6.5), 0, 5.4, 20), ((10.6, 9.5), 1, 7.4, 50))):
                put(k, f'{sid}{"_eave" if half == "top" else ""}_grown{v}_{way}', [f.turned(n) for f in roof.straight() + grown(roof, *some)], small, climb, way)
    right = {'south': 'west', 'west': 'north', 'north': 'east', 'east': 'south'}
    left = {b: a for a, b in right.items()}
    for f in RING:
        for half in ('bottom', 'top'):
            for shape in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right'):
                kind, _, side = shape.partition('_')
                key = f if kind == 'straight' else frozenset((f, (right if side == 'right' else left)[f]))
                v = {'model': at(k, names[half, '' if kind == 'straight' else f'_{kind}', key])}
                if kind == 'straight':                                  # on one in seven something has seeded itself
                    v = [{**v, 'weight': 12}] + [{'model': at(k, f'{sid}{"_eave" if half == "top" else ""}_grown{n}_{f}')} for n in (0, 1)]
                out[f'facing={f},half={half},shape={shape}'] = v
    k.raw_state(sid, {'variants': out})
    # the slab
    lid, faces = f'{id}_slab', []
    for turn, whens in ((0, [{'north': False, 'south': False}]), (1, [{'east': False, 'west': False, 'north': True}, {'east': False, 'west': False, 'north': False, 'south': True}])):
        for w in whens:
            for f in crest():
                g = f.turned(turn)
                faces.append(Face(g.p, g.look, g.out, g.cull, {**g.when, **w}))
    for w in ({'east': True, 'north': True}, {'east': True, 'north': False, 'south': True}, {'east': False, 'west': True, 'north': True}, {'east': False, 'west': True, 'north': False, 'south': True}):
        faces += plain(0, 8, w)
    put(k, lid, faces, small, climb, item=lid)
    put(k, f'{lid}_top', plain(9.4, 16), small, climb)
    k.raw_state(lid, {'variants': {'type=bottom': {'model': at(k, lid)}, 'type=top': {'model': at(k, f'{lid}_top')}, 'type=double': {'model': at(k, id)}}})


# --- Posts and lattices --------------------------------------------------------------------------------------------------


def _grain(key: str, tone_: Tone, up: bool, silver: float = .35, moss: float = 0) -> Paint:
    """One old piece of wood: long grain, the soft wood of each year washed out, silver where the rain gets at it."""
    p = Paint(3, 3, 'shrine wood', key)
    x, y = (p.x, p.y) if up else (p.y, p.x)
    a = dict(stretch=8) if up else dict(stretch=1 / 8)
    bend = (p.cloud(30, 'bend', octaves=2, **({'stretch': 3} if up else {'stretch': 1 / 3})) - .5) * 9
    ring_ = np.sin((x + bend) * .9) * .5 + np.sin((x + bend * 1.5) * 2.2 + 1) * .3
    p.fill(tone_, np.clip(.53 + ring_ * .16 + (p.cloud(3.4, 'grain', octaves=3, **a) - .5) * .5 + (p.cloud(26, 'broad', octaves=2) - .5) * .25, 0, 1))
    p.lay(Tone('#6f6b60', '#8a857a', '#a29d90', of='wood'), step(p.cloud(14, 'silver', octaves=3, **a), .45, .95) * silver, .5)
    if moss: p.lay(CUSHIONS, p.patches(moss, 9, 'moss', edge=.06) * .85, np.clip(.42 + (p.cloud(3, 'ml', octaves=3) - .5) * .7, 0, 1))
    return p


def _stone() -> Paint:
    p = Paint(2, 2, 'shrine stone').fill(Tone('#4a4b44', '#64655c', '#7f7f74', '#99988b', of='stone'), .5)
    p.lift((p.cloud(12, 'b', octaves=4) - .5) * .14 + (p.cloud(1.8, 'grit', octaves=2) - .5) * .05)
    p.lay(CUSHIONS, p.patches(.42, 10, 'moss', edge=.06) * .95, np.clip(.45 + (p.cloud(3, 'ml', octaves=3) - .5) * .8, 0, 1), up=.6)
    return p


def _damp() -> Paint:
    p = Paint(2, 2, 'shrine damp').fill(Tone('#26241d', '#36342a', '#49463a', of='damp'), .45)
    p.lift((p.cloud(3, 'fine', octaves=3, stretch=5) - .5) * .10)
    p.lay(CUSHIONS, p.patches(.45, 7, 'moss', edge=.08) * .9, .36)
    return p


def _layers() -> Paint:
    """The bark's cut edge."""
    p = Paint(2, 2, 'bark layers')
    t = p.y + (p.cloud(20, 'sag', octaves=2, stretch=.4) - .5) * 1.6
    f, lay_ = (t / 2) % 1, np.floor(t / 2).astype(int)
    own = p.rng('layers').random(40)[lay_ % 32]
    p.fill(CUT, np.clip(.5 + (own - .5) * .5 - step(np.abs(f - .5), .28, .48) * .4 + (p.cloud(5, 'e', octaves=3, stretch=.3) - .5) * .35, 0, 1))
    p.lay(CUSHIONS, p.patches(.2, 9, 'moss', edge=.06) * .9, np.clip(.45 + (p.cloud(3, 'ml', octaves=3) - .5) * .7, 0, 1))
    return p


def _planks(up: bool) -> Paint:
    """Boards a hand and a half wide, grey, each a little askew in shade."""
    p = _grain('planks', OLDWOOD, up, .5, .06)
    a = p.x if up else p.y
    n = np.floor(a / 8).astype(int)
    p.lift((p.rng('b').random(16)[n % 12] - .5) * .10)
    e = np.abs((a + 4) % 8 - 4 - .5)
    p.joint(step(e, .75, .3), .17, .5)
    p.lift(step(np.abs((a + 4) % 8 - 4 - 1.6), .6, .2) * .045, flat=True)
    return p


def _straw() -> Paint:
    """Rope of rice straw, twisted, long out in the rain."""
    p = Paint(2, 2, 'straw rope').fill(Tone('#4c4636', '#6a6350', '#89816a', '#a49b83', of='straw'), .5)
    p.lift(np.sin((p.x + p.y * 1.0) * math.pi / 4) * .09 + (p.cloud(3, 'f', octaves=2) - .5) * .06)
    return p


OWN = {'post': lambda: Mat(lambda: _grain('post', OLDWOOD, True, .55), edge=.08, grime=.3, of='wood'), 'beam': lambda: Mat(lambda: _grain('beam', OLDWOOD, False, .55), edge=.08, grime=.3, of='wood'),
       'lattice_up': lambda: Mat(lambda: _grain('lattice', SOOTED, True, .22), edge=.09, grime=.2, ao=.5, of='wood'), 'lattice': lambda: Mat(lambda: _grain('lattice', SOOTED, False, .22), edge=.09, grime=.2, ao=.5, of='wood'),
       'boarding': lambda: Mat(lambda: _grain('boarding', OLDWOOD, True, .2, .05), edge=.07, grime=.4, of='wood'), 'stone': lambda: Mat(_stone, edge=.05, grime=.2, of='stone'),
       'damp': lambda: Mat(_damp, edge=0, grime=0, ao=.3, clear=True, of='damp'),
       'roofing': lambda: Mat(lambda: bark('x', 4, 4, moss=.55), edge=0, grime=0, ao=.35, of='wood'), 'layers': lambda: Mat(_layers, edge=0, grime=.1, ao=.5, of='wood'),
       'planking': lambda: Mat(lambda: _planks(False), edge=.07, grime=.5, of='wood'), 'planking_up': lambda: Mat(lambda: _planks(True), edge=.07, grime=.5, of='wood'),
       'inside': lambda: Mat(lambda: Paint(1, 1, 'inside').fill('#1b1a17'), edge=0, grime=0, ao=.6, of='hole'),
       'straw': lambda: Mat(_straw, edge=0, grime=.3, ao=.5, of='straw'), 'copper_': lambda: Mat(copper, edge=.05, grime=.2, of='zinc'),
       'mirror': lambda: Mat(lambda: Paint(1, 1, 'mirror').fill(Tone('#4a5049', '#6d746a', '#929a8c'), .5), edge=.1, grime=.3, ao=.2, of='brass'),
       'ware': lambda: Mat(lambda: Paint(1, 1, 'ware').fill(Tone('#8a887c', '#a9a798', '#c4c2b3'), .6), edge=.05, grime=.3, of='enamel'),
       'strip_': lambda: Mat(lambda: Paint(1, 1, 'strip').fill(Tone('#8d8a7c', '#aeab9c', '#c9c6b6'), .6), edge=0, grime=.2, ao=.2, of='paper')}
_had: dict[str, Mat] = {}


@named
def _mats(name: str) -> Mat:
    if name not in _had: _had[name] = OWN[name]() if name in OWN else mat(name)
    return _had[name]


def polygon(s: Solid, points, out, look: str, on=None, name: str = 'polygon', detail: float = 1.0) -> None:
    """A flat face with any number of corners in turn (none turned in), its paint square on it."""
    m, by = s.stack[-1]
    pts, out = [m @ np.array(q, float) + by for q in points], m @ np.array(out, float)
    n = np.cross(pts[1] - pts[0], pts[2] - pts[0])
    if n @ out < 0: pts = pts[::-1]
    n = out / np.linalg.norm(out)
    e = np.cross((0, 1, 0), n) if abs(n[1]) < .9 else np.array((1, 0, 0.)) - n * n[0]
    e = e / np.linalg.norm(e)
    f = np.cross(e, n)                                                  # e to the right and f down, seen from its front
    q = np.array([((p - pts[0]) @ e, (p - pts[0]) @ f) for p in pts])
    lo, size = q.min(0), np.ptp(q, 0)
    s.patches.append(Patch(pts[0] + e * lo[0] + f * lo[1], e * size[0], f * size[1], n, look, on, poly=[tuple(float(v) for v in (p - lo) / size) for p in q], detail=detail, name=name, cond=s.conds[-1]))


def split(p: Paint, key, top: tuple, foot: tuple, wide: float = 1.2) -> None:
    """A split the drying wood opened, from {@code top} to {@code foot}: dark, one lip lit. Where it runs off the piece it is in the middle of nothing: it
    goes on at the same place in the next."""
    r, n = p.rng('split', key), 7
    pts = [(top[0] + (foot[0] - top[0]) * f + r.normal(0, .55) * math.sin(math.pi * f) ** .5, top[1] + (foot[1] - top[1]) * f) for f in np.linspace(0, 1, n)]
    w = [wide * (1 if 0 < y < p.h else .8) for _, y in pts]
    c = p.draw(lambda d, to: [d.line([to(*a), to(*b)], fill=255, width=max(2, round(v * SS))) for a, b, v in zip(pts, pts[1:], w)], .1)
    p.lift(-c * .24).raise_(-c * 1.2)
    p.lift(np.clip(p.shift(c, 1, 0) - c, 0, 1) * .06)


def peg(p: Paint, x: float, y: float, r: float = 1.6) -> None:
    """A square hole with the end of its peg in it."""
    m = p.box(x - r, y - r, x + r, y + r, .3)
    p.lift(-m * .22), p.lift(p.box(x - r + .7, y - r + .9, x + r - .4, y + r - .2, .3) * .15)


@makes('heavy_timber')
def heavy_timber(k):
    """A squared post or beam a man's shoulders wide, its corners planed off, split by the years; it has carried another house before this one."""
    lo, hi, c = 3.0, 13.0, 1.0
    ring_ = [(hi - c, lo), (lo + c, lo), (lo, lo + c), (lo, hi - c), (lo + c, hi), (hi - c, hi), (hi, hi - c), (hi, lo + c)]      # from the north side on, west about

    LONG = {'n': (.38, .30, .46), 's': (.60, .68, .56)}

    def face(v: int, j: int):
        def on(p):
            if j % 2: return p.lift(.05)
            side = 'nwse'[j // 2]
            if side in LONG:                                            # one split goes on through all three pieces
                split(p, (v, side), (p.w * LONG[side][(v + 1) % 3], -2), (p.w * LONG[side][v], p.h + 2))
            if (v, side) in ((0, 'w'), (1, 'e'), (2, 's')): split(p, (v, side, 'short'), (p.w * .72, p.h * .18), (p.w * .68, p.h * .8), .9)
            if (v, side) in ((1, 's'), (2, 'n')):
                for y in (p.h * .34, p.h * .66): peg(p, p.w * .5 + 2, y)
            if (v, side) == (0, 'e'):                                   # a mortise nothing sits in any more
                p.lay('#1d1a16', p.box(p.w * .34, p.h * .3, p.w * .66, p.h * .74, .4) * .92)
                p.lift(p.box(p.w * .34, p.h * .74 - 1.2, p.w * .66, p.h * .74, .3) * .12)
        return on

    def made(foot: bool) -> Solid:
        s = Solid('heavy_timber' if foot else 'heavy_timber_level', along='y', ground=False)
        for v in range(3):
            with s.only(every=('y', 3, v)):
                for j in range(8):
                    (x0, z0), (x1, z1) = ring_[j], ring_[(j + 1) % 8]
                    s.quad([(x0, 16, z0), (x0, 0, z0), (x1, 0, z1), (x1, 16, z1)], 'post', on=face(v, j), offset=(0, (2 - v) * 32), name=f'post {v} {j}')
        out = [(q[1] - p_[1], p_[0] - q[0]) for p_, q in zip(ring_, ring_[1:] + ring_[:1])]
        s._hull([((-u, 0, -w), (p_[0], 0, p_[1])) for (u, w), p_ in zip(out, ring_)] + [((0, 1, 0), (0, 16, 0)), ((0, -1, 0), (0, 0, 0))], [(x, y, z) for x, z in ring_ for y in (0, 16)])
        for side, y, order in (('up', 16, 1), ('down', 0, -1)):
            polygon(s, [(x, y, z) for x, z in ring_], (0, order, 0), 'post', rings_end, f'end {side}')      # always there: what goes on beyond may be a beam across this one
        for side, axis, y in (('west', 'z', 12), ('east', 'z', 0), ('north', 'x', 0), ('south', 'x', 12)):      # to a beam or a post beside it
            with s.only(**{side: True}), s.turned((axis, 90, (8, 8, 8))):
                e = .15 if axis == 'z' else .3                          # each way a hair thinner than the post, and than the other way
                s.box((lo + e, y, lo + e), (hi - e, y + 4, hi - e), 'post', skip=('up', 'down'), name=f'arm {side}', on=lambda p: p.lift(-.03))
        if foot:
            with s.only(down=False):                                    # the stone it stands on, and how far the damp has climbed
                s.cyl('y', (8, 8), 8.6, 0, 1.2, 'stone', sides=9, caps=(False, False), phase=.2, name='stone')
                s.cyl('y', (8, 8), 8.6, 1.2, 2.4, 'stone', sides=9, r2=7.4, caps=(False, True), phase=.2, name='stone')
                for j in range(0, 8, 2):
                    (x0, z0), (x1, z1) = ring_[j], ring_[(j + 1) % 8]
                    n = np.array(((0, -1), (-1, 0), (0, 1), (1, 0))[j // 2]) * .06
                    s.quad([(x0 + n[0], 10, z0 + n[1]), (x0 + n[0], 2.4, z0 + n[1]), (x1 + n[0], 2.4, z1 + n[1]), (x1 + n[0], 10, z1 + n[1])], 'damp', name=f'damp {j}',
                           on=lambda p, j=j: p.cut(step(p.y + (p.cloud(5, 'edge', j, octaves=3) - .5) * 13, p.h * .55, p.h * .5)))
        return s
    a, b = made(True), made(False)
    a.bake(_mats), b.bake(_mats)
    k.solid('heavy_timber', a), k.solid('heavy_timber_level', b)
    axis_states(k, 'heavy_timber', 'heavy_timber', 'heavy_timber_level')
    k.shape('heavy_timber', [(3, 0, 3, 13, 16, 13)])
    k.item('heavy_timber', a, 'heavy_timber')
    T = 'heavy_timber[axis=%s,waterlogged=false]'
    k.show('heavy_timber', *[(T % 'y', x, y, 0) for x in (0, 4) for y in range(4)], *[(T % 'x', x, 4, 0) for x in range(-1, 6)])


def rings_end(p: Paint) -> None:
    """The end of a beam: rings round a heart that lies aside, splits from it."""
    x, y = p.w * .42, p.h * .56
    r_ = np.hypot(p.x - x, (p.y - y) * 1.1) + (p.cloud(9, 'round', octaves=3) - .5) * 3
    p.lift(np.sin(r_ * 1.7) * .05 - .06)
    for i, (a, long) in enumerate(((25, .62), (160, .4), (262, .3))): p.lift(-p.crack(x, y, p.w * long, a, 'heart', i, width=1.0, wander=.12, fork=0) * .18)


@makes('lattice_panel')
def lattice_panel(k):
    """A door, a shutter, the vent in a gable: square bars half let into one another in a frame that goes round all of the panels that stand together."""
    frame_, at_ = 2.2, (2, 6, 10, 14)
    A, B = (6.6, 8.1), (7.2, 8.7)                                       # the upright bars stand before the level ones
    r = .62

    def framed(s: Solid) -> None:
        for side, lo, hi in (('west', (0, 0, 6), (frame_, 16, 9)), ('east', (16 - frame_, 0, 6), (16, 16, 9))):
            with s.only(**{side: False}): s.box(lo, hi, 'lattice_up', skip=('up', 'down'), name=f'stile {side}')
            for end in ('up', 'down'):                                  # its ends, where another panel goes on but has no frame there
                with s.only(**{side: False, end: True}): s.box(lo, hi, 'lattice_up', only=(end,), hollow=True, name=f'stile {side} {end}')
        for side, y in (('up', 16 - frame_), ('down', 0)):
            with s.only(**{side: False}): s.box((0, y, 6.06), (16, y + frame_, 8.94), 'lattice', skip=('west', 'east'), name=f'rail {side}')
            for end in ('west', 'east'):
                with s.only(**{side: False, end: True}): s.box((0, y, 6.06), (16, y + frame_, 8.94), 'lattice', only=(end,), hollow=True, name=f'rail {side} {end}')
        for pa in s.patches: pa.cull = False                            # an end shows past the like panel it stands against

    def up(s, x, y0, y1, tip=(), n=0):
        s.box((x - r, y0, A[0]), (x + r, y1, A[1]), 'lattice_up', skip=tuple({'up', 'down'} - set(tip)), name=f'up {x} {n}')

    def level(s, y, x0, x1, tip=(), n=0):
        s.box((x0, y - r, B[0]), (x1, y + r, B[1]), 'lattice', skip=tuple({'west', 'east'} - set(tip)), name=f'level {y} {n}')
    whole = Solid('lattice_panel', along='xy', ground=False)
    framed(whole)
    for v in at_: up(whole, v, 0, 16), level(whole, v, 0, 16)
    broken = Solid('lattice_panel_broken', along='xy', ground=False)
    framed(broken)
    # kicked in: what is left of the bars at the edges, one that hangs
    for x, a, b in ((2, 3.4, 11.2), (6, 2.1, 13.0), (10, 4.6, 14.1), (14, 5.2, 12.4)):
        up(broken, x, 0, a, ('up',), 0), up(broken, x, b, 16, ('down',), 1)
    for y, a, b in ((2, 5.0, 11.8), (6, 2.4, 14.4), (10, 1.2, 14.8), (14, 4.2, 11.0)):
        level(broken, y, 0, a, ('east',), 0), level(broken, y, b, 16, ('west',), 1)
    with broken.turned(('z', 24, (10, 14, 7.4)), move=(.2, -1.0, .2)): broken.box((10 - r, 5.6, A[0]), (10 + r, 13.4, A[1]), 'lattice_up', name='hanging')
    with broken.turned(('z', -13, (4, 1, 8)), ('x', -9, (4, 0, 8))): broken.box((3.2, 1.0, 8.9), (4.4, 7.4, 10.1), 'lattice_up', name='leaning')
    for s in (whole, broken): s.bake(_mats)
    k.states('lattice_panel', {'condition=whole': whole, 'condition=broken': broken}, shape={'condition=broken': [], '': [(0, 0, 6, 16, 16, 9)]})
    L = 'lattice_panel[facing=north,condition=%s]'
    k.show('lattice doors', *[(L % ('broken' if (x, y) in ((2, 0), (2, 1)) else 'whole'), x, y, 0) for x in range(4) for y in range(2)])


# --- A god's house by the way --------------------------------------------------------------------------------------------

# The roof from the side, front to back: (along, up). It runs far out over the steps, and flattens as it goes.
SWEEP = ((.6, 35.2), (6.5, 37.0), (13, 40.2), (20, 45.0), (26, 50.6), (30, 55.4))
BEHIND = ((30, 55.4), (36, 49.4), (42, 44.4), (47.4, 41.2))
GONE = 33.5                                                             # east of here the front corner has come down
TORN = ((.6, 30.6), (3.6, 34.6), (6.5, 29.4), (9.6, 33.4), (13, 26.6))  # along that line


def over(s: Solid, line, x0: float, x1: float, look: str, off: float, out: int, name: str = 'roof', detail: float = 1) -> None:
    """A skin over the roof's line, {@code off} above it; {@code out}: 1 seen from above, -1 from below."""
    for i, ((z0, a), (z1, b)) in enumerate(zip(line, line[1:])):
        s.quad(facing([(x0, b + off, z1), (x0, a + off, z0), (x1, a + off, z0), (x1, b + off, z1)], (0, out, 0)), look, detail=detail, name=f'{name} {i}')


def greened(p: Paint) -> None:
    """Moss that climbs a post from its foot, and the wet under it."""
    d = p.h - p.y + (p.cloud(6, 'climb', octaves=4) - .5) * 20
    p.lay(Tone('#26241d', '#36342a', '#49463a', of='damp'), step(d, 20, 6) * .6, .5)
    p.lay(CUSHIONS, step(d, 12, 9.5), np.clip(.45 + (p.cloud(3, 'ml', octaves=3) - .5) * .8, 0, 1), up=.5)


@makes('hokora')
def hokora(k):
    """A house for a god who gets few visitors: three strides wide, boards on a footing of field stones, doors of lattice that somebody opened and did not
    shut, a roof of bark that is more moss than bark. One corner of it has gone through."""
    s = Solid('hokora', dirt=.8)
    # stones, and two steps
    r = np.random.default_rng(seed_of('hokora stones'))
    for n, (x0, x1, z0, z1, unseen) in enumerate(((3, 15.2, 15.5, 25, ''), (33.0, 45, 15.2, 24, ''), (3.4, 12, 25.2, 36, 'north south'), (36, 44.6, 24.2, 37, 'north south'), (3.0, 20, 36.2, 45.4, 'north'), (20.2, 45.2, 37.2, 45.8, 'north'))):
        h = 6.0 + r.uniform(-.6, .6)
        with s.turned(('y', r.normal(0, 1.5), ((x0 + x1) / 2, 0, (z0 + z1) / 2)), ('z', r.normal(0, 1.2), ((x0 + x1) / 2, 0, 0))): s.box((x0, 0, z0), (x1, h, z1), 'stone', skip=('down', *unseen.split()), loose=True, detail=.8, name=f'stone {n}')
    s.box((3.7, 0, 16.7), (44.3, 4.9, 44.9), 'inside', skip=('down',), detail=.2, name='between the stones')
    s.box((14, 0, 3.6), (34, 3.6, 9.6), 'stone', skip=('down',), loose=True, name='step 0')
    s.box((15.4, 0, 9.4), (32.8, 7.0, 15.4), 'stone', skip=('down',), loose=True, name='step 1')
    # the floor on its short posts, open and dark below
    s.box((12, 5, 24), (36, 10, 40), 'inside', skip=('up', 'down'), detail=.2, name='dark')
    for x in (7.5, 22.7, 38):
        for z in (17.5, 40):
            with s.turned(move=(x, 0, z)): s.box((0, 5.6, 0), (2.6, 10, 2.6), 'post', skip=('up', 'down'), name=f'short@{round(x + z)}')
    s.box((5, 10, 14.4), (43, 11.6, 44), {'side': 'beam'}, name='floor')
    for n, (x0, z0, x1, z1) in enumerate(((5, 14.4, 43, 23.2), (5, 23.2, 10.6, 41.2), (37.4, 23.2, 43, 41.2), (5, 41.2, 43, 44))):      # its boards, where one sees them
        s.quad([(x0, 11.6, z0), (x0, 11.6, z1), (x1, 11.6, z1), (x1, 11.6, z0)], 'planking', name=f'floor top {n}')
    s.quad(facing([(5, 10, 14.4), (5, 10, 44), (43, 10, 44), (43, 10, 14.4)], (0, -1, 0)), 'inside', detail=.2, name='floor below')
    s.box((4.2, 9.2, 13.6), (43.8, 10.9, 14.8), 'beam', name='edge')
    # the body: corner posts, boards between
    X0, X1, Z0, Z1, Y0, Y1 = 9.4, 38.6, 20.4, 42, 11.6, 37.5
    for x in (X0, X1 - 3):
        for z in (Z0, Z1 - 3):
            with s.turned(move=(x, 0, 0)): s.box((0, Y0, z), (3, Y1 + (4 if z > 30 else 2), z + 3), 'post', skip=('down',), on={'side': greened}, name=f'post {z}@{round(x)}')
    s.box((X0 + .8, Y0, Z0 + 2.9), (X0 + 1.8, 40, Z1 - 2.9), 'planking', only=('west',), name='west wall')
    s.box((X1 - 1.8, Y0, Z0 + 2.9), (X1 - .8, 40, Z1 - 2.9), 'planking', only=('east',), name='east wall')
    s.box((X0 + 2.9, Y0, Z1 - 1.8), (X1 - 2.9, 41, Z1 - .8), 'planking', only=('south',), name='back wall')
    for x, d in ((X0 + .2, 'west'), (X1 - 1.4, 'east')): s.box((x, 23.6, Z0 + 2.9), (x + 1.2, 25.6, Z1 - 2.9), 'beam', skip=('north', 'south'), name=f'rail {d}')
    # gables: boards up to the roof
    for x, way in ((X0 + 1.3, -1), (X1 - 1.3, 1)):
        wall_ = [(39, 21.5), (39, 41.6), (42.0, 41.6), (43.8, 39.6), (49.8, 33), (51.6, 30), (48.2, 27), (43.2, 21.5)]
        polygon(s, [(x, y, z) for y, z in wall_], (way, 0, 0), 'planking_up', name=f'gable {way}')
        polygon(s, [(x - way * .1, y, z) for y, z in wall_], (-way, 0, 0), 'inside', name=f'gable in@{way}', detail=.2)
    # the front: sill, lintel, boards beside the doors
    s.box((X0 + 2.9, Y0, Z0 + .3), (X1 - 2.9, 13.2, Z0 + 2.6), 'beam', skip=('west', 'east', 'down'), name='sill')
    s.box((X0 - 1.6, 32.6, Z0 - .5), (X1 + 1.6, 35.2, Z0 + 2.7), 'beam', name='lintel')
    s.box((X0 + 2.9, 35.2, Z0 + .8), (X1 - 2.9, 42.8, Z0 + 1.8), 'planking', only=('north',), name='over the lintel')
    for x0, x1 in ((X0 + 2.9, 15.0), (33.0, X1 - 2.9)): s.box((x0, 13.2, Z0 + .8), (x1, 32.6, Z0 + 1.8), 'planking_up', only=('north',), name=f'beside {x0}')
    for x in (15.0, 31.6): s.box((x, 13.2, Z0 + .2), (x + 1.4, 32.6, Z0 + 2.4), 'post', skip=('up', 'down'), name=f'jamb {x}')
    # within: dark, a shelf, a mirror nobody has polished, a cup and a bottle
    for q, name in (([(16, 33, 32.5), (16, 12, 32.5), (32, 12, 32.5), (32, 33, 32.5)], 'back'), ([(12.2, 33, 23), (12.2, 12, 23), (16, 12, 32.5), (16, 33, 32.5)], 'left'), ([(32, 33, 32.5), (32, 12, 32.5), (35.8, 12, 23), (35.8, 33, 23)], 'right')):
        c = np.cross(np.subtract(q[1], q[0]), np.subtract(q[3], q[0]))
        s.quad(q if c @ (24 - q[0][0], 0, 22 - q[0][2]) > 0 else [q[3], q[2], q[1], q[0]], 'inside', detail=.2, name=f'within {name}')
    for y, way in ((32.7, -1), (12.2, 1)): s.quad(facing([(12.2, y, 22.6), (12.2, y, 32.6), (35.8, y, 32.6), (35.8, y, 22.6)], (0, way, 0)), 'inside', detail=.2, name=f'within {y}')
    s.box((16.6, 17.4, 27.2), (31.4, 18.6, 32.4), 'planking', skip=('south',), name='shelf')
    for x in (17.4, 29.4): s.box((x, 11.6, 28.2), (x + 1.2, 17.4, 29.4), 'post', skip=('up', 'down'), name=f'leg {x}')
    s.cyl('z', (24, 24.4), 3.4, 30.2, 31.2, 'mirror', sides=10, caps=(True, False), name='mirror')
    s.box((21.8, 18.6, 29.6), (26.2, 21.2, 31.6), 'post', skip=('down', 'south'), name='stand')
    s.cyl('y', (18.8, 29.6), 1.2, 18.6, 21.6, 'ware', sides=6, caps=(False, True), r2=.8, name='bottle')
    with s.turned(('z', 90, (28.8, 19.6, 29))): s.cyl('y', (28.8, 29), 1.0, 18.4, 21.4, 'ware', sides=6, r2=.7, name='bottle 2')
    # the doors: one stands wide open, one hangs by its lower hinge
    def door(name: str) -> None:
        w, h = 8.0, 19.2                                                # its hinge at (0, 0, 0), its leaf to the east
        for a, b in (((0, 0, 0), (1.1, h, 1)), ((w - 1.1, 0, 0), (w, h, 1))): s.box(a, b, 'lattice_up', name=f'door stile@{name}')
        for y in (0, 6.2, h - 1.2): s.box((1.1, y, .04), (w - 1.1, y + 1.2, .96), 'lattice', skip=('west', 'east'), name=f'door rail@{name}')
        s.box((1.1, 1.2, .3), (w - 1.1, 6.2, .7), 'boarding', only=('north', 'south'), name=f'door board@{name}')
        for x in (2.9, 4.6): s.box((x - .05, 7.4, .2), (x + .65, h - 1.2, .8), 'lattice_up', skip=('up', 'down'), name=f'door bar@{name}')
        for y in (9.6, 12.2, 14.8): s.box((1.1, y, .3), (w - 1.1, y + .7, .9), 'lattice', skip=('west', 'east'), name=f'door bar@{name}')
    with s.turned(('y', 104, (0, 0, 0)), move=(16.2, 13.3, Z0 - .2)): door('0')
    with s.turned(('y', 180, (0, 0, 0)), ('z', -6, (0, 0, 0)), ('y', -128, (0, 0, 0)), move=(31.8, 12.3, Z0 - .4)): door('1')
    # the porch: two posts on stones, a beam, ties back to the body
    for x in (6.4, 38.6):
        s.cyl('y', (x + 1.5, 5.0), 3.6, 0, 1.8, 'stone', sides=7, r2=3.0, caps=(False, True), name=f'pad {x}')
        with s.turned(move=(x, 0, 0)): s.box((0, 1.6, 3.5), (3, 31.4, 6.5), 'post', skip=('up', 'down'), on=greened, name=f'porch post@{round(x)}')
        for z0, z1, y0, y1 in ((6.5, Z0 - .4, 28.6, 31.0),):
            s.box((x + .5, y0, z0), (x + 2.5, y1, z1 + 1), 'beam', skip=('north',), name=f'tie {x}')
    s.box((2.4, 31.4, 3.4), (45.6, 34.2, 6.6), 'beam', name='porch beam')
    for x in (6.4, 38.6): s.box((x - 1.6, 29.6, 3.9), (x + 4.6, 31.4, 6.1), 'beam', skip=('up',), name=f'bracket {x}')
    roof = [len(s.patches)]                                             # from here on what lies the other way round in the second look
    # the roof
    T = 3.8
    front = [i for i in range(len(SWEEP) - 1)]
    for i, ((z0, e), (z1, f)) in enumerate(zip(TORN, TORN[1:])):        # torn off on a jagged line, all its layers to be seen
        a, b = (float(np.interp(z, *zip(*SWEEP))) for z in (z0, z1))
        up = np.array((0, z1 - z0, a - b))
        polygon(s, [(0, b, z1), (0, a, z0), (e, a, z0), (f, b, z1)], up, 'roofing', name=f'front low {i}')
        polygon(s, [(0, b - T, z1), (0, a - T, z0), (e, a - T, z0), (f, b - T, z1)], -up, 'planking', name=f'under low {i}')
        s.quad(facing([(e, a, z0), (e, a - T, z0), (f, b - T, z1), (f, b, z1)], (1, 0, 0)), 'layers', name=f'torn {i}')
    over(s, SWEEP[2:], 0, 48, 'roofing', 0, 1, name='front high')
    for i, ((z0, a), (z1, b)) in enumerate(zip(BEHIND, BEHIND[1:])): s.quad(facing([(48, a, z0), (48, b, z1), (0, b, z1), (0, a, z0)], (0, 1, 0)), 'roofing', name=f'behind {i}')
    over(s, SWEEP[2:], 0, 48, 'planking', -T, -1, name='under high', detail=.6)
    for i, ((z0, a), (z1, b)) in enumerate(zip(BEHIND, BEHIND[1:])): s.quad(facing([(48, a - T, z0), (48, b - T, z1), (0, b - T, z1), (0, a - T, z0)], (0, -1, 0)), 'planking', detail=.6, name=f'under behind {i}')
    for (z0, a), (z1, b), n in [(*q, n) for n, q in enumerate([*zip(SWEEP, SWEEP[1:]), *zip(BEHIND, BEHIND[1:])])]:
        for x, way in ((0, -1), (48, 1)):
            if way > 0 and n < 2: continue
            q = [(x, a, z0), (x, a - T, z0), (x, b - T, z1), (x, b, z1)]
            s.quad(q if way < 0 else q[::-1], 'layers', name=f'edge {way} {n}')
            i_, tall = x - way * 1.0, lambda z: float(np.interp(z, (2, 14, 40, 46), (1.3, 2.9, 2.9, 1.3)))      # a barge board under it, seen from both sides
            f, g = max(z0, 2.4), min(z1, 46.2)
            c, d = (float(np.interp(z, (z0, z1), (a, b))) for z in (f, g))
            s.quad(facing([(i_, c - T + .3, f), (i_, c - T - tall(f), f), (i_, d - T - tall(g), g), (i_, d - T + .3, g)], (way, 0, 0)), 'beam', both=True, name=f'barge {way} {n}')
    z, y = SWEEP[0]
    s.quad([(TORN[0][1], y, z), (TORN[0][1], y - T, z), (0, y - T, z), (0, y, z)], 'layers', name='eave')
    z, y = SWEEP[2]
    s.quad([(48, y, z), (48, y - T, z), (TORN[-1][1], y - T, z), (TORN[-1][1], y, z)], 'layers', name='broken eave')
    z, y = BEHIND[-1]
    s.quad([(0, y, z), (0, y - T, z), (48, y - T, z), (48, y, z)], 'layers', name='eave behind')
    # rafters: under the eave, and bare where the corner is gone
    for n, x in enumerate((4, 12.4, 20.8, 29.2, 37.6, 44.6)):
        bare = x > 26
        for i, ((z0, a), (z1, b)) in enumerate(zip(SWEEP[:3], SWEEP[1:4])):
            if n == 5 and i == 0: continue                              # broken off short
            if i == 0: z0 = .95 if bare else 2.2
            a = float(np.interp(z0, *zip(*SWEEP)))
            hi, lo = -T - .02, -T - 2.0
            if bare: hi, lo = -T + 1.4, -T - .8
            for w in (-.9, .9):
                q = [(x + w, a + hi, z0), (x + w, a + lo, z0), (x + w, b + lo, z1), (x + w, b + hi, z1)]
                s.quad(facing(q, (w, 0, 0)), 'beam', name=f'rafter {x} {i} {w}')
            s.quad(facing([(x - .9, b + lo, z1), (x - .9, a + lo, z0), (x + .9, a + lo, z0), (x + .9, b + lo, z1)], (0, -1, 0)), 'post', name=f'rafter {x} {i} low')
            if bare: s.quad(facing([(x - .9, b + hi, z1), (x - .9, a + hi, z0), (x + .9, a + hi, z0), (x + .9, b + hi, z1)], (0, 1, 0)), 'post', name=f'rafter {x} {i} high')
            if i == (1 if n == 5 else 0): s.quad([(x + .9, a + hi, z0), (x + .9, a + lo, z0), (x - .9, a + lo, z0), (x - .9, a + hi, z0)], 'beam', name=f'rafter {x} end')
    for n, (z, x0, x1) in enumerate(((3.6, 33, 39.4), (8.2, 32, 47.0), (11.4, 31, 46.2))):      # battens that held the bark
        y = float(np.interp(z, *zip(*SWEEP))) - T + 1.4
        with s.turned(('x', -16 - 5 * n, (0, y, z)), ('y', (2, -3, 1)[n], (36, y, z))): s.box((x0, y, z - .7), (x1, y + .7, z + .7), 'beam', name=f'batten {n}')
    # the ridge: boards, a cover of copper, a board at either end
    s.box((-.6, 50.8, 26.6), (48.6, 57.8, 33.4), 'beam', only=('north', 'south', 'west', 'east'), name='ridge')
    for way, z in ((-1, 25.4), (1, 34.6)):
        q = [(-1.2, 59.8, 30), (-1.2, 58.4, z), (49.2, 58.4, z), (49.2, 59.8, 30)]
        s.quad(facing(q, (0, 1, 0)), 'copper_', name=f'cover {way}')
        q = [(49.2, 58.4, z), (49.2, 57.4, z), (-1.2, 57.4, z), (-1.2, 58.4, z)]
        s.quad(facing(q, (0, 0, way)), 'copper_', name=f'cover edge {way}')
    s.quad([(-1.2, 57.4, 25.4), (49.2, 57.4, 25.4), (49.2, 57.4, 34.6), (-1.2, 57.4, 34.6)], 'copper_', detail=.4, name='cover under')
    for x, way in ((-1.2, -1), (49.2, 1)): polygon(s, [(x, 59.8, 30), (x, 58.4, 25.4), (x, 57.4, 25.4), (x, 57.4, 34.6), (x, 58.4, 34.6)], (way, 0, 0), 'copper_', name=f'cover end@{way}')
    for x0, x1, way in ((-1.6, .3, -1), (47.7, 49.6, 1)):
        shape = [(30 + a * w, 62.4 - b) for a, side in ((-1, HORN), (1, HORN[::-1])) for b, w in side]
        for x, o in ((x0, -1), (x1, 1)):
            for (b, w), (c, v) in zip(HORN, HORN[1:]):
                polygon(s, [(x, 62.4 - b, 30 - w * .8), (x, 62.4 - c, 30 - v * .8), (x, 62.4 - c, 30 + v * .8), (x, 62.4 - b, 30 + w * .8)], (o, 0, 0), 'copper_', name=f'horn {b}@{way}{o}')
        for n, ((z0, y0), (z1, y1)) in enumerate(zip(shape, shape[1:] + shape[:1])):
            z0, z1 = 30 + (z0 - 30) * .8, 30 + (z1 - 30) * .8
            out = (0, 1, 0) if y0 == y1 > 60 else (0, -1, 0) if y0 == y1 else (0, 0, -1 if n < len(HORN) else 1)
            s.quad(facing([(x0, y1, z1), (x0, y0, z0), (x1, y0, z0), (x1, y1, z1)], out), 'copper_', name=f'horn rim {way} {n}')
    roof.append(len(s.patches))
    # the rope over the way in, its papers rotted to two
    pts = [(9.0, 30.4, 3.0), (15, 28.4, 2.8), (21, 27.5, 2.7), (27, 27.5, 2.7), (33, 28.6, 2.8), (39.0, 30.4, 3.0)]
    s.tube(pts, 1.15, 'straw', sides=6)
    for n, (x, y, tall) in enumerate(((18, 27.0, 7.4), (30.4, 27.2, 4.4))):
        def paper(p, n=n):
            i = np.floor(p.y / (p.h / (4 if n == 0 else 2.4))).astype(int)
            c = p.w * np.where(i % 2 == 0, .34, .66)
            p.lift(-np.where(i % 2 == 0, 0, .06)), p.cut(1 - step(np.abs(p.x - c), p.w * .30, p.w * .27))
        s.quad([(x + 2, y, 2.6), (x + 2.2, y - tall, 2.2), (x - 1.8, y - tall, 2.4), (x - 2, y, 2.6)], 'strip_', on=paper, both=True, name=f'paper {n}')
    for x in (22.6, 26.0): s.quad([(x + .8, 26.6, 2.7), (x + 1.3, 22.0, 2.5), (x - 1.3, 22.0, 2.5), (x - .8, 26.6, 2.7)], 'straw', on=lambda p: p.cut(step(np.abs((p.x % 3) - 1.5), 1.1, 1.3) * step(p.y, 3, 4)), both=True, name=f'tassel {x}')
    # what came down from the corner, and what grows
    roof.append(len(s.patches))
    with s.turned(('y', 32, (40, 0, 10)), ('x', 0, (0, 0, 0))): s.box((33, .2, 9), (46, 1.6, 11), 'beam', name='fallen rafter')
    with s.turned(('y', -22, (40, 0, 8)), ('x', -9, (40, 1, 8))): s.box((36, 1.2, 4), (45, 3.4, 11), {'up': 'roofing', 'side': 'layers', 'down': 'layers'}, name='fallen bark')
    a, b, c = roof
    turns = {id(pa) for pa in s.patches[a:b] + s.patches[c:]}
    shared(s, mats=_mats)
    body = [(3, 0, 15, 45, 6, 46), (14, 0, 3, 34, 4, 10), (15, 0, 9, 33, 7, 16), (5, 6, 14, 43, 12, 44), (9, 12, 20, 39, 40, 42), (6, 0, 3, 10, 34, 7), (38, 0, 3, 42, 34, 7),
            (0, 32, 1, 34, 38, 13), (0, 38, 13, 48, 46, 47), (0, 46, 21, 48, 54, 39), (0, 54, 26, 48, 60, 34)]
    k.big('hokora', (3, 4, 3), None, states={'variant=0': s, 'variant=1': other_way(s, turns, 48)}, shape={'variant=0': body, 'variant=1': [(48 - q[3], *q[1:3], 48 - q[0], *q[4:]) if q == (0, 32, 1, 34, 38, 13) else q for q in body]},
          texture='hokora', hollow=True)


def other_way(s: Solid, these: set, wide: float) -> Solid:
    """It again, with its pictures, but {@code these} faces (by id) as in a mirror across its width."""
    out = Solid(f'{s.name} other way', dirt=s.dirt)
    out.boxes, out.sheet, out.maps, out.clear = list(s.boxes), s.sheet, s.maps, s.clear
    m = np.array((-1.0, 1, 1))
    for pa in s.patches:
        if id(pa) not in these:
            out.patches.append(pa)
            continue
        out.patches.append(replace(pa, p=pa.p * m + (wide, 0, 0), u=pa.u * m, v=pa.v * m, n=pa.n * m, box=-1, hull=-1))     # as a free face, if it was one of a box
    return out
