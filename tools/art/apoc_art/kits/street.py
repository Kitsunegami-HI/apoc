"""What stands along a street: poles and wires, lamps, signals, rails, machines, bins, benches."""
from __future__ import annotations

import math
import re
from contextlib import contextmanager
from functools import lru_cache, partial

import numpy as np

from ..marks import *
from ..marks import runs as weep
from ..materials import DUST, MOSS, RUST, _wood, mat, tone
from ..solid import Mat, Patch, Solid
from ..stuff import named
from ..surface import SS, Paint, Tone, noise, seed_of, step
from . import FACINGS, makes

STRAW = Tone('#5a5133', '#7d7248', '#a0945f', '#bcb07b', '#cfc598')


# --- This file's own materials ------------------------------------------------------------------------------------


def _spun() -> Paint:
    """The concrete of a pole, cast in a spinning mould: close and even, only weather on it."""
    p = Paint(3, 3, 'spun').fill(Tone('#4d5250', '#676c68', '#81857f', '#989a91', '#aeada1'), .52)
    p.lift((p.cloud(40, 'broad', octaves=2) - .5) * .07 + (p.cloud(9, 'mid', octaves=3, stretch=3) - .5) * .06)
    p.lay('#3f423c', p.runs('wet', count=16, length=(24, 60), width=(1.5, 5), soft=1) * .3)
    return p


def _beam() -> Paint:
    """White paint on pressed steel, thin and grey with traffic."""
    p = Paint(3, 3, 'beam').fill(tone('#b4b6ad'), .5)
    p.lift((p.cloud(30, 'broad', octaves=2) - .5) * .07 + (p.cloud(8, 'rub', octaves=3) - .5) * .04)
    p.lay('#6d7270', p.patches(.3, 16, 'worn', edge=.4) * .3)
    return p


def _ballast() -> Paint:
    """Crushed stone gone brown with the dust of brakes: each stone lit from one side, earth and moss filling the gaps."""
    p = Paint(3, 3, 'ballast').fill('#39322a')
    n = 24                                                              # stones to a side, four texels each
    r = p.rng('stones')
    jx, jy, shade, size, hue = (r.random((n, n)) for _ in range(5))
    s = p.w / n
    cx, cy = (p.x / s).astype(int), (p.y / s).astype(int)
    near, second = np.full_like(p.x, 9.0), np.full_like(p.x, 9.0)
    who, dx_, dy_ = np.zeros((*p.x.shape, 2), int), np.zeros_like(p.x), np.zeros_like(p.x)
    for dy in range(-1, 2):
        for dx in range(-1, 2):
            ix, iy = (cx + dx) % n, (cy + dy) % n
            ax, ay = p.x / s - (cx + dx + .12 + .76 * jx[iy, ix]), p.y / s - (cy + dy + .12 + .76 * jy[iy, ix])
            d = np.hypot(ax, ay) + (.5 - size[iy, ix]) * .3
            closer = d < near
            second = np.where(closer, near, np.minimum(second, d))
            who[closer] = np.stack([iy, ix], -1)[closer]
            near, dx_, dy_ = np.where(closer, d, near), np.where(closer, ax, dx_), np.where(closer, ay, dy_)
    a, b = who[..., 0], who[..., 1]
    stone = step(second - near, .05, .2) * step(near, .78, .6)
    p.lay(Tone('#4b443b', '#665e53', '#81786b', '#9b9284'), stone, .2 + .6 * shade[a, b])
    p.lay('#7a5c48', stone * (hue[a, b] < .22) * .45)
    p.lift(-stone * (dx_ + dy_) * .085)                                 # the light from one side on each
    p.lift((p.cloud(40, 'broad', octaves=2) - .5) * .07)
    p.lay('#4a4334', p.patches(.3, 22, 'earth', edge=.35) * .55)
    return p


def _grass() -> Paint:
    p = Paint(2, 2, 'grass').fill(MOSS, .5)
    p.lift((p.cloud(5, 'n', octaves=3) - .5) * .1)
    return p


def _film() -> Paint:
    """Greenhouse plastic gone milky: long soft folds, algae in them."""
    p = Paint(3, 3, 'film').fill(Tone('#8b9793', '#abb5b0', '#c6cec8', '#dbe1da', '#e9ece4'), .56)
    c = p.cloud(7, 'fold', octaves=3, stretch=6)
    p.lift((c - .5) * .11); p.lift(step(c, .66, .74) * step(c, .86, .78) * .06)
    p.lift((p.cloud(28, 'broad', octaves=2) - .5) * .07)
    p.lay('#8c9674', p.patches(.3, 20, 'algae', edge=.5) * .26)
    return p


def _bagged(colour: str) -> Paint:
    """Thin plastic pulled over lumps: soft hollows, long creases with a shine beside each."""
    p = Paint(2, 2, 'bag', colour).fill(tone(colour), .49)
    c = p.cloud(9, 'crease', octaves=3, stretch=2.4)
    f = np.abs((c * 4) % 1 - .5) * 2                                    # 0 along each crease
    p.lift(-step(f, .22, .05) * .07); p.lift((step(f, .2, .34) - step(f, .34, .55)) * .07)
    p.lift((p.cloud(15, 'lump', octaves=2) - .5) * .07)
    return p


BROWN = Tone('#26201f', '#3e332f', '#57473d', '#745f50', '#95816d')      # iron rusted for decades: dark, hardly orange


def _browned() -> Paint:
    p = Paint(2, 2, 'browned').fill(BROWN, .2 + .5 * Paint(2, 2, 'browned', 'n').cloud(11, 'n', octaves=5, rough=.6))
    p.lay(RUST, p.patches(.2, 8, 'fresh', edge=.3) * .35, .45)
    p.lay('#33383a', p.patches(.2, 9, 'dark', edge=.2) * .4)
    return p


OWN = {
    'beam': lambda: Mat(_beam, edge=.02, grime=.5),
    'slat': lambda: Mat(lambda: _wood(tone('#66786f'), 'slat', board=64), edge=.03, chip=Tone('#5a5348', '#7b7365', '#999180', '#b0a894'), chips=.42, grime=.4),      # green once
    'spun': lambda: Mat(_spun, edge=.04, grime=.5),
    'browned': lambda: Mat(_browned, edge=.08, grime=.3),
    'ballast': lambda: Mat(_ballast, edge=0, grime=.3, ao=.6), 'grass': lambda: Mat(_grass, edge=0, grime=0, ao=.5),
    'film': lambda: Mat(_film, edge=.03, grime=.22, ao=.22),
}


@named
@lru_cache(None)
def _mat(name: str) -> Mat:
    if name.startswith('bag:'):
        return Mat(lambda: _bagged(name[4:]), edge=.05, grime=.4)
    return OWN[name]() if name in OWN else mat(name)


class Thing(Solid):
    """A Solid that knows the materials above. A face that reaches out of its block takes no corner shade from the game: that
    is worked out from inside the block's cube, and comes out black beyond it."""

    def bake(self, mats=None):
        return super().bake(mats or _mat)

    def quad(self, q, *args, **kw):
        """As ever, but begun at the corner from which the other three span the face: a fourth corner out beyond them would show
        what lies next to its picture on the sheet."""
        for n in (0, 2, 1, 3):
            c = [np.array(a, float) for a in (*q[n:], *q[:n])]
            k = np.linalg.lstsq(np.stack([c[3] - c[0], c[1] - c[0]], 1), c[2] - c[0], rcond=None)[0]
            if k.max() < 1.001:
                break
        super().quad([tuple(a) for a in c], *args, **kw)

    def skin(self, q, mat, on=None):
        """A face of something moulded: four corners as in {@link #quad}, two triangles where they do not lie in one plane."""
        a, b, c, d = (np.array(p, float) for p in q)
        n = np.cross(b - a, d - a)
        if abs((c - a) @ n) / np.linalg.norm(n) < .02:
            return self.quad(q, mat, on=on)
        m, t = self.stack[-1]
        for p, l, r in ((a, b, d), (c, d, b)):
            p, l, r = (m @ v + t for v in (p, l, r))
            k = np.cross(l - p, r - p)
            self.patches.append(Patch(p, r - p, l - p, k / np.linalg.norm(k), mat, on, poly=[(0, 0), (0, 1), (1, 0)], name='skin', cond=self.conds[-1]))

    def _cells(self, size, free=False):
        out = super()._cells(size, free)
        for _, quads in out.values():
            for q in quads:
                if any(c < -.5 or c > 16.5 for at in q['points'] for c in at[:3]):
                    q['ambientocclusion'] = False
        return out


# --- Marks and pieces used by several -----------------------------------------------------------------------------


@contextmanager
def _local(p: Paint):
    """On one side of a round thing painted unrolled: back to that side's own columns, which weep, text and draw want."""
    x, p.x = p.x, p.x - getattr(p, 'left', 0)
    try:
        yield getattr(p, 'left', 0)
    finally:
        p.x = x


def _field(p, key, cell: float, **kw) -> np.ndarray:
    """Noise that runs on round a whole pipe, over all its sides: this side's piece of it."""
    wide = round(getattr(p, 'around', p.w) * SS)
    f = noise(p.H, max(wide, p.W), cell * SS, key, **kw)
    at = round(getattr(p, 'left', 0) * SS)
    return f[:, (np.arange(p.W) + at) % f.shape[1]]


def _rot(p, foot: float = 0, top: float = 0, sides: float = 0, seed=0, cell: float = 9) -> None:
    """Rust that comes in from a sheet's edges, so many texels deep on the whole, ragged, a stain ahead of it."""
    near = np.zeros_like(p.x)
    for deep, d in ((foot, p.h - p.y), (top, p.y), (sides, np.minimum(p.x, p.w - p.x))):
        if deep: near = np.maximum(near, 1 - d / deep)
    f = near + (p.cloud(cell, 'rot', seed, octaves=4) - .5) * 1.5
    p.lay(RUST, step(f, .25, .8) * .3 * (near > -1), .6)
    p.lay(RUST, step(f, .62, .8) * .85, np.clip(.3 + (p.cloud(3, 'rot tone', seed, octaves=2) - .5) * .5, 0, 1))
    m = step(f, .62, .8)
    p.lift(np.clip(p.shift(m, 0, 1) - m, 0, 1) * .06)                   # the paint's edge above it


def _blades(seed, n: int = 12, straw: float = .25):
    """A tuft of grass, cut out: thin blades from one foot, the outer ones shorter and bent over, dry ones among them."""
    def on(p):
        r, hole = p.rng('blades', seed), np.ones_like(p.x)
        n_ = round(n * 1.05)
        for i in range(n_):
            out = (i + r.random()) / n_ * 2 - 1                         # how far to the side it leans
            x = p.w * (.5 + .34 * out + .03 * r.normal())
            h = p.h * (1.02 - .45 * abs(out) ** 1.6) * (.45 + .55 * r.random())
            bend, w = p.w * (.2 * out + .07 * r.normal()), .5 + .18 * r.random()
            at_ = lambda t: (x + bend * t ** 1.9, p.h - h * t * (1 - .1 * abs(out) * t))
            pts, wide = [at_(t) for t in (0, .35, .7, 1)], (w, w, w * .9, w * .6)
            m = p.draw(lambda d, at: d.polygon([at(a - k, b) for (a, b), k in zip(pts, wide)] + [at(a + k, b) for (a, b), k in reversed(list(zip(pts, wide)))], fill=255))
            p.lay(STRAW if r.random() < straw else MOSS, m, np.clip(.16 + .42 * (1 - p.y / p.h) + r.normal(0, .13), 0, .86))
            hole = hole * (1 - m)
        p.cut(hole)
    return on


def _hanging(seed, strands: int = 2, size: float = 1.7):
    """Ivy that hangs down, cut out: a stem with leaves to either side, smaller to the tip."""
    def on(p):
        r, hole = p.rng('ivy', seed), np.ones_like(p.x)
        for k in range(strands):
            x, y, end = p.w * (k + .5 + .3 * (r.random() - .5)) / strands, -1.0, p.h * (.6 + .4 * r.random()) if k else p.h - 1
            side = 1
            while y < end:
                x = min(p.w - 2, max(2, x + r.normal(0, .5)))
                z = size * (1.15 - .55 * y / p.h) * (.8 + .4 * r.random())
                lx, ly = x + side * z * .8, y + z * .3
                m = p.draw(lambda d, at: (d.line([at(x, y - 1), at(x, y + 2.4)], fill=255, width=2),
                                          d.polygon([at(lx - z, ly - z * .4), at(lx, ly - z), at(lx + z, ly - z * .3), at(lx + z * .3, ly + z), at(lx - z * .4, ly + z * .9)], fill=255)))
                p.lay(MOSS, m, np.clip(.45 + r.normal(0, .16), 0, 1))
                p.lift(m * np.clip((lx - p.x) * .02, -.04, .04))
                hole = hole * (1 - m)
                y, side = y + 1.5 + r.random(), -side
        p.cut(hole)
    return on


def _shards(gone: float, seed):
    """A pane with most of it knocked out: what is left sits in the frame, cut out."""
    def on(p):
        r = p.rng('hole', seed)
        cx, cy, n = p.w * (.35 + .3 * r.random()), p.h * (.35 + .3 * r.random()), 13
        a = (np.arange(n) + .7 * r.random(n)) / n * 2 * np.pi
        k = gone * (.5 + .75 * r.random(n))
        pts = [(cx + np.cos(t) * p.w * .8 * q, cy + np.sin(t) * p.h * .8 * q) for t, q in zip(a, k)]
        hole = p.draw(lambda d, at: d.polygon([at(*q) for q in pts], fill=255))
        lines = p.draw(lambda d, at: [d.line([at(*q), at(cx + (q[0] - cx) * 2.6, cy + (q[1] - cy) * 2.6)], fill=255, width=2) for q in pts[::2]])
        p.lift(lines * .16)
        p.lift(np.clip(sum(p.shift(hole, i, j) for i, j in ((.8, 0), (-.8, 0), (0, .8), (0, -.8))), 0, 1) * (1 - hole) * .16)
        p.cut(hole)
    return on


def _mesh(pitch: float = 4, bar: float = .9, diamond: bool = False, torn: float = 0):
    """Wire mesh, cut out; {@code torn}: how much of it is gone."""
    def on(p):
        a, b = (p.x + p.y, p.x - p.y + 999 * pitch) if diamond else (p.x, p.y)
        way = lambda v: np.abs((v - .5 + pitch / 2) % pitch - pitch / 2)    # each wire on a texel of its own, not across two
        hole = step(np.minimum(way(a), way(b)), bar / 2 - .1, bar / 2 + .1)
        p.cut(np.maximum(hole, p.patches(torn, 14, 'torn', edge=.02)) if torn else hole)
    return on


def _tuft(s: Solid, x, z, w: float = 7, h: float = 6, turn: float = 20, y: float = 0, seed=0, straw: float = .25, n: int = 12) -> None:
    """Grass: two cut-out sheets across each other."""
    for a in (turn, turn + 80):
        c, d = math.cos(math.radians(a)) * w / 2, math.sin(math.radians(a)) * w / 2
        s.quad([(x - c, y + h, z - d), (x - c, y, z - d), (x + c, y, z + d), (x + c, y + h, z + d)], 'grass', on=_blades((seed, a), n, straw), both=True)


def _ivy(s: Solid, a, b, h: float, seed=0, strands: int = 2) -> None:
    """Ivy hanging {@code h} down from the line a to b, in the duller green of what grows on the walls."""
    s.quad([a, (a[0], a[1] - h, a[2]), (b[0], b[1] - h, b[2]), b], 'grass', on=lambda p: (_hanging(seed, strands)(p), p.lay('#566040', .6)), both=True)


def _ring(s: Solid, axis: str, centre, r: float, thick: float, material, n: int = 10, sides: int = 3) -> None:
    """A hoop round an axis (a tyre, a rim)."""
    k = 'xyz'.index(axis)
    a, b = [i for i in range(3) if i != k]
    pts = []
    for i in range(n):
        q = list(centre)
        q[a] += r * math.cos(2 * math.pi * i / n)
        q[b] += r * math.sin(2 * math.pi * i / n)
        pts.append(q)
    seam_ = [(u + v) / 2 for u, v in zip(pts[0], pts[-1])]              # it closes halfway along a side, where nothing bends
    s.tube([seam_, *pts, seam_], thick, material, sides=sides, ends=False)


def _bag(s: Solid, at, r: float, h: float, colour: str, seed, sides: int = 7, lean=(0, 0), says=None) -> None:
    """A full rubbish bag slumped on its foot, gathered in pleats to the knot at its neck. {@code says}: printed on one side."""
    g = np.random.default_rng(abs(seed_of(seed)))
    levels = ((0, .84), (.15, 1.02), (.44, .98), (.7, .72), (.87, .34), (.94, .15)) if not says else ((0, .86), (.12, 1), (.6, .94), (.78, .66), (.9, .3), (.95, .15))
    turn = g.random() * 6.28 if not says else -1.5708 - 6.2832 / sides * 2.5       # the printed side looks north
    # every ring has the same corners, only wider or narrower, so that each facet is flat
    ray = [(turn + 6.2832 * (i + (g.random() - .5) * (.5 if not says else .2)) / sides, r * (1 + (g.random() - .5) * (.3 if not says else .16))) for i in range(sides)]
    rings = [[(at[0] + lean[0] * t + c * k * math.cos(a), at[1] + h * t, at[2] + lean[1] * t + c * k * math.sin(a)) for a, c in ray] for t, k in levels]
    dark = says is None and int(colour[1:3], 16) < 100
    def pleats(i, n):
        def on(p):
            u = p.x / p.w - .5                                          # they fan out from the neck
            a = p.rng('pleats', seed, n).random(3) - .5
            for q in a:
                d = u - q * (.75 + .25 * p.y / p.h)
                p.lift(-step(np.abs(d), .09, .02) * (.12, .1, .06)[i] * (1 - .5 * p.y / p.h)); p.lift(step(np.abs(d - .13), .1, .02) * (.09, .07, .04)[i])
        return on
    def shine(p):
        p.lift(step(np.abs(p.x - p.w * .4 + (p.y - p.h / 2) * .3 + (p.cloud(4, 'glint', octaves=2) - .5) * 3), 1.5, .4) * .13 * step(p.y, 0, 3) * step(p.y, p.h, p.h - 3))
    def print_(p):
        text(p, says, p.w / 2, p.h * .1, p.h * .56, 'green', anchor='middle', worn=0, squeeze=.95)
        for y in (.72, .86): p.lay(tone('green'), p.box(p.w * .2, p.h * y, p.w * .8, p.h * y + 1, .2) * .7, .5)
    for i, (low, up) in enumerate(zip(rings, rings[1:])):
        for m in range(sides):
            j = (m + 1) % sides
            printed = says and i == 1 and m == 2
            s.quad([up[j], low[j], low[m], up[m]], f'bag:{colour}', on=print_ if printed else pleats(4 - i, m) if i > 1 else shine if dark and i == 1 and m % 2 else None, detail=2 if printed else 1)
    x, y, z = at[0] + lean[0], at[1] + h * .92, at[2] + lean[1]
    for a in (turn, turn + 1.6):
        c, d = math.cos(a) * r * .3, math.sin(a) * r * .3
        s.quad([(x - c, y + h * .26, z - d), (x - c * .3, y, z - d * .3), (x + c * .3, y, z + d * .3), (x + c, y + h * .2, z + d)], f'bag:{colour}', both=True)
    s.box((at[0] - r * .5, at[1], at[2] - r * .5), (at[0] + r * .5, at[1] + h * .35, at[2] + r * .5), 'iron', only=())      # it casts shade


# --- Poles and wires ----------------------------------------------------------------------------------------------

POLE = 2.9                              # its corners; its flats lie 2.68 out
CUSP = 4.4                              # the wires hang from the crossarm, in front of the pole
WIRES = ((-12, 14.95, 17, .3), (-3.5, 14.95, 20, .3), (19.5, 14.95, 22, .3), (28, 14.95, 16, .3), (3.5, 3.6, 13, .55))      # x, height at a pole, sag, radius


def _pole_paint(p):
    """Spun concrete: two mould lines, water marks."""
    for u in (6.5, 26.5): seam(p, u, 0, u, p.h, .7, .08)
    with _local(p) as left:
        if left % 3 == 0: weep(p, (p.w * .5,), 0, (p.h * .7, p.h), (1, 2.6), '#3b3c37', .4)


def _shaft(s, lo=0, hi=16):
    s.cyl('y', (8, 8), POLE, lo, hi, 'spun', on=_pole_paint, caps=(False, False))


def _strap(s, y, h=1.0, r=POLE + .22, material='zinc'):
    s.cyl('y', (8, 8), r, y, y + h, material, on=lambda p: weep(p, (), 0), name='strap')


def _step_bolt(s, side, y):
    lo, hi = (10.6, 13.8) if side > 0 else (2.2, 5.4)
    s.box((lo, y, 7.6), (hi, y + .7, 8.4), 'browned', skip=('west' if side > 0 else 'east',))
    tip = (13.1, 13.8) if side > 0 else (2.2, 2.9)
    s.box((tip[0], y + .7, 7.6), (tip[1], y + 1.3, 8.4), 'browned', skip=('down',))


def _pole_top(s):
    s.cyl('y', (8, 8), POLE + .15, 15, 16.4, 'zinc', on=lambda p: None, caps=(True, True), name='cap')


@makes('utility_pole')
def utility_pole(k):
    k.states('utility_pole', {f'sheet={i}': _pole(i) for i in range(6)}, shape=[(5, 0, 5, 11, 16, 11)])


def _pole(sheet: int):
    """A length of a pole. Most are bare; the rest have a sign let to somebody on them ({@link _LET}), or the plate that says where one is."""
    s = Thing('utility_pole', along='y', ground=False)
    _shaft(s)
    s.box((7.3, 0, 10.65), (8.7, 16, 11.8), 'plastic:grey', only=('south', 'east', 'west'), on=lambda p: seam(p, 0, 9, p.w, 9, .6, .1))        # a riser up its back
    for how in (dict(down=True), dict(down=False, up=False)):
        with s.only(**how):
            _step_bolt(s, 1, 2.5)
            _step_bolt(s, -1, 10.5)
    if sheet in _LET:
        lo, hi = _LET[sheet][0]
        s.cyl('y', (8, 8), POLE + .3, lo, hi, f'enamel:{_LET[sheet][1]}', on=partial(_let, sheet), name='sign', detail=2)
    elif sheet == 5:                                                    # the plate with the address: narrow, green, only on the front
        s.box((6.1, 3, 4.6), (9.9, 15, 5.0), 'enamel:teal', on={'north': _address}, detail=2, name='plate')
    with s.only(down=True, every=('y', 3)):
        _strap(s, 6.4)
    with s.only(up=False):
        _pole_top(s)
    return s


# from where to where up the length, its ground, its bands, what it says and in what; {@code torn}: how much of it is gone
_LET = {1: ((1.5, 14.5), 'cream', 'teal', '質店', 'maroon', 0), 2: ((0, 13), 'white', 'green', '内科', 'green', 0),
        3: ((2.5, 15.5), 'cream', 'maroon', '学習塾', 'dark', 0), 4: ((1, 14), 'white', 'teal', '歯科', 'teal', .55)}


def _let(sheet: int, p):
    """A sign rented on a pole, read from the front: a trade downwards, an arrow, how far."""
    _, _, bands, says, ink, torn = _LET[sheet]
    band(p, 0, 4, bands, .2); band(p, p.h - 9, p.h, bands, .2)
    mid = p.w * 3.5
    with _local(p) as left:
        i = round(left / p.w)
        if i in (2, 3, 4):
            size = 18 if len(says) < 3 else 12.4
            text(p, says, mid - left - size * .55, 5, size, ink, down=True, worn=.08)
        if i == 3: p.lay(tone('white'), p.box(1, p.h - 5.4, p.w - 1, p.h - 3.6, .2) * .8)
        if i == 0: label(p, 0, 12, p.w, 34, 'white', 'dark', 5)
        weep(p, (p.w * .5,), 0, (12, 36), (1.6, 4), strength=.35)
        if torn:                                                        # the tin has come away on one side, the lower half first
            p.cut((p.y > p.h * (.95 - torn * ((i + 5) % 8) / 7) + (noise(p.H, p.W, 8, 'torn', i, octaves=3) - .5) * 14) * 1.0)


def _address(p):
    text(p, '日ノ出町', p.w / 2 - 3.2, 1.6, 6.2, 'white', down=True, worn=.05)
    text(p, '3-12', p.w / 2, p.h - 8, 5, 'white', anchor='middle', worn=.05)
    weep(p, (2, p.w - 3), 0, (8, 20), (1, 2), strength=.5)


@makes('utility_pole_base')
def utility_pole_base(k):
    k.states('utility_pole_base', {f'band={b}': _pole_base(b == 'true') for b in ('false', 'true')}, shape=[(5, 0, 5, 11, 16, 11)])


def _pole_base(marked: bool):
    s = Thing('utility_pole', along='y')
    _shaft(s)
    s.cyl('y', (8, 8), 2.7, 15, 16, 'spun', caps=(False, True), name='top')
    if marked: s.cyl('y', (8, 8), POLE + .32, 2.4, 14.6, 'plastic:yellow', name='sleeve', on=lambda p: (stripes(p, -99, 0, 999, p.h, 'yellow', 'dark', 20, 1, .22), p.lift(-p.box(-99, p.h - 3, 999, p.h) * .05)))
    s.cyl('y', (8, 8), 4.6, 0, .9, 'concrete', r2=4.1, sides=8, name='footing', caps=(False, True))
    s.box((7.3, 0, 11.05), (8.7, 16, 12.2), 'plastic:grey', only=('south', 'east', 'west'))
    _tuft(s, 4.4, 5.2, 7, 6.5, 30, seed=1)
    _tuft(s, 11.6, 10.8, 6, 5, 75, seed=2)
    return s


def _insulator(s, x, y, z):
    """A pin insulator: a porcelain bell and its head."""
    s.box((x - .3, y, z - .3), (x + .3, y + .9, z + .3), 'iron', only=('north', 'south', 'east', 'west'))
    s.cyl('y', (x, z), 1.5, y + .7, y + 1.7, 'plastic:white', r2=1.05, sides=6, name='bell')
    s.cyl('y', (x, z), .85, y + 1.7, y + 2.6, 'plastic:white', sides=6, caps=(False, True), name='head')


def _hang(top, sag, z):
    t = ((z - CUSP) % 256) / 256
    return top - 4 * sag * t * (1 - t)


def _run(s, z0, z1, wires=WIRES):
    """The wires from z0 to z1 (counted from the pole's block, sixteen blocks round), drawn in the block z0 lies in."""
    o = z0 // 16 * 16
    for x, top, sag, r in wires:
        cut = [z0, CUSP, z1] if z0 < CUSP < z1 else [z0, z1]
        s.tube([(x, _hang(top, sag, z), z - o) for z in cut], r, 'rubber', sides=3, ends=False)


@makes('utility_pole_arms')
def utility_pole_arms(k):
    s = Thing('utility_pole', along='y', ground=False)
    _shaft(s)
    # the high arm, its braces, the bolts through the pole
    s.box((-14, 10.8, 3.7), (30, 12.2, 5.1), 'zinc', on={'north': lambda p: (weep(p, (7, 26, 63, 82), 0, (2, 3), strength=.7), [bolt(p, x, 1.4, .7) for x in (4, 21, 67, 84)])})
    s.box((5.4, 9.9, 4.7), (10.6, 13.1, 5.4), 'browned', skip=('south',))
    _strap(s, 10.6, 1.2)
    for x in (-5.5, 21.5):
        s.tube([(x, 10.9, 4.3), (8 + (1.6 if x > 8 else -1.6), 3.9, 5.2)], .42, 'browned', ends=False)
    _strap(s, 3.2, 1.2, material='browned')
    for x, *_ in WIRES[:4]: _insulator(s, x, 12.2, CUSP)
    # the low arm behind, with the house wires' switches
    s.box((-3, 5.6, 10.9), (19, 6.9, 12.2), 'zinc')
    for x in (-1, 17):
        s.box((x - .9, 2.6, 11), (x + .9, 6, 12.6), 'plastic:white', on={'side': lambda p: (seam(p, 0, 3, p.w, 3), panel(p, 0, 4.4, p.w, p.h, 'dark', 0, t=.3))})
    s.tube([(-1, 6.9, 11.7), (-2, 9.5, 11), (-3.5, 14.6, 5.2)], .22, 'rubber', sides=3, ends=False)
    s.tube([(17, 6.9, 11.7), (18, 9, 11.4), (19.5, 14.6, 5.2)], .22, 'rubber', sides=3, ends=False)
    s.tube([(-1, 2.6, 11.8), (1, -.5, 12), (5.5, 1.5, 11.4), (8, -1, 11.4)], .22, 'rubber', sides=3, ends=False)
    # the telephone cable's hook, and the wires over the arm
    s.box((3.1, 3.2, 4), (6, 4.4, 4.9), 'browned')
    _run(s, 0, 16)
    with s.only(down=True): _step_bolt(s, 1, 1.2)
    with s.only(up=False): _pole_top(s)
    k.prop('utility_pole_arms', s, shape=[(5, 0, 5, 11, 16, 11)])
    _straight(k, 'utility_pole_arms')


def _straight(k, id):
    """Wires run the same seen from either end: only the axis turns the model, so that they always meet."""
    turned = {'north': 0, 'south': 0, 'west': 270, 'east': 270}
    k.raw_state(id, {'variants': {f'facing={f}': {'model': f'{k.ns}:block/{id}', **({'y': y} if y else {})} for f, y in turned.items()}})


@makes('utility_pole_transformer')
def utility_pole_transformer(k):
    s = Thing('utility_pole', along='y', ground=False)
    _shaft(s)
    cx, cz, r = 8, -.6, 4.7
    for y in (2.6, 10.2):
        s.box((6.2, y, 3), (9.8, y + 1.1, 5.6), 'browned')
        _strap(s, y - .1, 1.3, material='browned')
    def can(p):
        p.lift(-p.box(-99, 0, 999, 1.5) * .05)
        with _local(p) as left:
            i = round(left / p.w)
            if i % 2: weep(p, (p.w * .4,), 0, (5, 15), (1, 2.4), strength=.6)
            if i == 4: label(p, .6, 5, p.w - .6, 11, 'white', 'dark', 2)
    s.cyl('y', (cx, cz), r, 1.6, 12.4, 'paint:#7d8583', sides=10, on=can, name='can')
    s.cyl('y', (cx, cz), r + .35, 1, 2, 'paint:#7d8583', sides=10, name='foot')
    s.cyl('y', (cx, cz), r + .45, 11.6, 12.5, 'paint:#7d8583', sides=10, caps=(True, True), name='rim')
    s.cyl('y', (cx, cz), r - .1, 12.5, 13.4, 'paint:#7d8583', r2=2.6, sides=10, caps=(False, True), name='lid')
    for a in (-155, -125, -55, -25, 20, 160):                                    # cooling fins
        c, d = math.cos(math.radians(a)), math.sin(math.radians(a))
        s.quad([(cx + c * (r - .3), 10.6, cz + d * (r - .3)), (cx + c * (r - .3), 3.2, cz + d * (r - .3)), (cx + c * (r + 1.2), 3.2, cz + d * (r + 1.2)), (cx + c * (r + 1.2), 10.6, cz + d * (r + 1.2))], 'paint:#7d8583', both=True)
    for x in (5.9, 10.1):
        s.cyl('y', (x, cz - .4), .95, 13, 14.4, 'plastic:white', r2=.7, sides=6, name='bushing')
        s.cyl('y', (x, cz - .4), .5, 14.4, 15.4, 'brass', sides=6, caps=(False, True), name='stud')
        out = -1 if x < 8 else 1
        s.tube([(x, 15.2, cz - .4), (x + out * 1.6, 17.5, cz + 1), (x + out * 2.2, 21, 3), (x + out * 2.6, 26.6, 4.2)], .22, 'rubber', sides=3, ends=False)
    s.tube([(4.6, 8.4, 2.6), (3.6, 6, 4.4), (4.4, 1, 6), (5.2, -6, 7.4)], .3, 'rubber', sides=3, ends=False)
    with s.only(down=True): _step_bolt(s, 1, 6.8)
    with s.only(up=False): _pole_top(s)
    k.prop('utility_pole_transformer', s, shape=[(5, 0, 5, 11, 16, 11), (3, 1, -5, 13, 14, 5)])


@makes('overhead_wires')
def overhead_wires(k):
    """Laid in a line from one pole to the next, sixteen blocks on, where the world's count is a round sixteen: four bare wires
    and a telephone cable, their sag cut into sixteen."""
    s = Thing('overhead_wires', ground=False, along='')
    for n in range(16):
        with s.only(every=('z', 16, n)):
            _run(s, n * 16, n * 16 + 16)
            at = lambda i, z: (WIRES[i][0], _hang(*WIRES[i][1:3], n * 16 + z), z)
            if n == 1:                                                  # a joint in the telephone cable
                x, y, z = at(4, 8)
                s.cyl('z', (x, y - .3), 1.1, 3, 13, 'plastic:dark', sides=6, on=lambda p: (seam(p, 0, 3, 99, 3), seam(p, 0, p.h - 3, 99, p.h - 3)), name='joint')
            if n == 6:                                                  # one that came down and hangs
                x, y, z = at(2, 9)
                s.tube([(x, y, z), (x + .8, y - 5, z + .8), (x + .5, y - 12, z + .5), (x + 1.6, y - 17, z + 1.4)], .24, 'rubber', sides=3, ends=False)
    # Ivy has come up every sixth pole and along the wires from there, thinner the further.
    for n, (h, many) in enumerate(((26, 4), (20, 3), (12, 2), (7, 1))):
        with s.only(every=('z', 96, n + 1)):
            at = lambda i, z: (WIRES[i][0], _hang(*WIRES[i][1:3], (n + 1) * 16 + z), z)
            _ivy(s, at(0, 0), at(0, 16 if n < 3 else 10), h, f'wire{n}', many)
            if n < 2: _ivy(s, at(2, 0), at(2, 16 if n < 1 else 9), h * .6, f'wire low{n}', many)
    item = Thing('overhead_wires_item', ground=False)                   # in a slot: a coil of it, tied, with its insulators
    for i, (r, z) in enumerate(((5.6, 7.2), (6.3, 8), (5.6, 8.8), (4.9, 8), (6.2, 9.2), (6.2, 6.8))): _ring(item, 'z', (8 + (i % 3 - 1) * .3, 8 + (i % 2) * .3, z), r, .55, 'rubber', 12, 4)
    for a in (40, 160, 280):
        with item.turned(('z', a, (8, 8, 8))): item.box((12.6, 7.2, 6), (15.2, 8.8, 10), 'cloth:khaki')
    item.tube([(13, 5, 9.4), (14.4, 1.6, 9.8), (12.6, .6, 10), (10, 1.2, 10)], .5, 'rubber')
    for x, y in ((5.4, 2.4), (9, 1.2)):
        with item.turned(('z', -14 if x < 8 else 10, (x, y, 5))):
            item.cyl('y', (x, 4.6), 1.9, y, y + 1.4, 'plastic:white', r2=1.3, sides=8, name='bell'); item.cyl('y', (x, 4.6), 1.5, y + 1.4, y + 2.4, 'plastic:white', r2=1, sides=8, name='bell 2'); item.cyl('y', (x, 4.6), .9, y + 2.4, y + 3.6, 'plastic:white', sides=8, name='head')
    k.prop('overhead_wires', s, item=item, shape=[])
    _straight(k, 'overhead_wires')
    k.show('pole and wires', *_line())


def _line(length=17, high=5):
    """Two poles sixteen blocks apart and the wires between them."""
    out = []
    for z in (0, 16):
        out += [('utility_pole_base[facing=north]', 0, 0, z)] + [('utility_pole[facing=north]', 0, y, z) for y in range(1, high - 1)] + [('utility_pole_transformer[facing=north]' if z == 0 else 'utility_pole[facing=north]', 0, high - 1, z), ('utility_pole_arms[facing=north]', 0, high, z)]
    return out + [('overhead_wires[facing=north]', 0, high, z) for z in range(1, 16)]


@makes('service_drop')
def service_drop(k):
    """The pair of wires that comes in to a house, from the pole in front (north) to the wall behind."""
    s = Thing('service_drop', ground=False, along='z')
    y = 10
    for d in (-.38, .38):
        s.tube([(8 + d, y, 0), (8 - d, y - .25, 8), (8 + d, y, 16 if d < 9 else 0)], .3, 'rubber', sides=3, ends=False)
    with s.only(north=False):                                           # a hook round the pole
        for d in (-.38, .38): s.tube([(8 + d, y, 0), (8 + d * .4, y + .4, -3.4)], .3, 'rubber', sides=3, ends=False)
        s.cyl('y', (8, -4), 1, y - .8, y + 1.4, 'plastic:white', sides=6, name='spool')
        s.box((7.5, y - 1.6, -5.4), (8.5, y + 2.2, -4.6), 'browned')
    with s.only(south=False):                                           # the bracket on the wall, a loop the rain drips from, a pipe down
        s.box((5.6, y - 3, 15.3), (10.4, y + 3, 16), 'wood_up', on={'north': lambda p: bolts(p, 1.6)})
        s.box((7.4, y + 1.4, 11), (8.6, y + 2.2, 15.3), 'browned')
        s.cyl('y', (8, 11.8), 1.15, y - 1.2, y + 1.4, 'plastic:white', sides=6, name='spool')
        s.box((7.4, y - 2, 11), (8.6, y - 1.2, 15.3), 'browned')
        s.tube([(8.4, y, 12.6), (9, y - 5, 13.2), (10.4, y - 6.6, 14), (11.7, y - 4.6, 14.9)], .28, 'rubber', sides=3, ends=False)
        s.cyl('y', (11.8, 15), .8, 0, y - 4.8, 'zinc', sides=6, name='pipe')
        s.cyl('y', (11.8, 15), 1.2, y - 5, y - 3.8, 'plastic:grey', sides=6, r2=.7, name='hood')
        s.box((10.4, 1.6, 15.2), (13.2, 2.4, 16), 'browned')
    k.prop('service_drop', s, shape=[(6, 8, 0, 10, 12, 16)])
    k.show('service_drop at a wall', *[('minecraft:smooth_stone', x, y_, 3) for x in (-1, 0, 1) for y_ in (0, 1)], *[('service_drop[facing=north]', 0, 1, z) for z in range(3)])


# --- Lamps and signals --------------------------------------------------------------------------------------------


@makes('street_lamp_head')
def street_lamp_head(k):
    """Tops a pole: a pipe that bends out over the road (north), its lamp's glass broken."""
    s = Thing('street_lamp_head', ground=False)
    s.cyl('y', (8, 8), 3.4, -.2, 1, 'zinc', sides=8, name='collar')
    s.cyl('y', (8, 8), 1.9, 1, 3.4, 'zinc', sides=8, r2=1.5, name='socket')
    s.tube([(8, 3, 8), (8, 9, 8), (8, 12.8, 6.6), (8, 15.2, 3), (8, 16.2, -1.5), (8, 16.6, -5)], 1.05, 'zinc', sides=6, ends=False)
    with s.turned(('x', -5, (8, 16.6, -5))):
        s.box((6.5, 15.4, -7.4), (9.5, 17.8, -4), 'zinc')
        s.box((5, 15.6, -17.4), (11, 17.6, -7), 'zinc', on={'side': lambda p: (seam(p, 0, 1, p.w, 1, .6), weep(p, (4, 13), 0, (3, 4)))})
        s.box((5.9, 17.6, -16.2), (10.1, 18.6, -8), 'zinc', skip=('down',), on={'up': lambda p: dent(p, 4, 9, 4)})
        s.box((5.6, 14.6, -16.9), (10.4, 15.6, -9), 'plastic:cream', skip=('up',), on={'down': lambda p: (panel(p, 1, 1, p.w - 1, p.h - 1, 'dark', -.1, t=.4), pane(p, 1.5, 1.5, p.w - 1.5, p.h - 1.5, .5, seed=2), p.lift(p.box(3, 3, 6, 8, 2) * .15))})
    _ivy(s, (8, 14.4, 5), (8, 16.4, -4), 12, 'lamp', 2)
    k.prop('street_lamp_head', s, shape=[(5, 0, 5, 11, 16, 11), (5, 13, -8, 11, 16, 5)])


@makes('village_speaker')
def village_speaker(k):
    """Tops a pole: a steel pipe with the horns of the municipal radio, one to the north, east and west; the fourth has come off its bracket and hangs
    by its wire. A box for the wires on the pipe, a lightning rod over it all."""
    s = Thing('village_speaker', ground=False)
    grey, dark = 'paint:#92968e', 'paint:#5b615d'
    s.cyl('y', (8, 8), 3.4, -.2, 1, 'zinc', sides=8, name='collar')
    s.patches[-1].keep = True                                           # what is seen of its top is a narrow ring
    s.cyl('y', (8, 8), 2.4, 1, 3.4, 'zinc', sides=8, r2=1.8, name='socket')
    s.patches[-1].keep = True
    s.cyl('y', (8, 8), 1.5, 3.4, 27, 'zinc', sides=8, caps=(False, True), on=lambda p: weep(p, (p.w * .5,), 0, (6, 16), (1, 2), strength=.35), name='pipe')
    s.tube([(8, 26.6, 8), (8, 31.6, 8)], .34, 'browned')
    s.cyl('y', (8, 8), .8, 27, 27.7, 'browned', sides=6, name='rod foot')

    def horn(dented=False):
        """Along z, its mouth at 0 to the north: two flares, a throat, the driver behind; inside, the plug sound comes out round."""
        rings = ((4.3, 0), (2.7, 2.3), (1.3, 5.1))
        inner = ((3.95, .02), (2.4, 2.4), (1.15, 4.6))
        n = 8
        at = lambda r, z, i: (r * math.cos(2 * math.pi * (i + .5) / n), r * math.sin(2 * math.pi * (i + .5) / n), z)
        for (r0, z0), (r1, z1) in zip(rings, rings[1:]):
            s.cyl('z', (0, 0), r0, z0, z1, grey, sides=n, r2=r1, caps=(False, False), hollow=True, name=f'flare {z0}',
                  on=lambda p, z0=z0: weep(p, (p.w * .5,), 0, (2, 5), (1, 2), strength=.4) if round(getattr(p, 'left', 0) / p.w) % 3 == 1 else None)
        for (r0, z0), (r1, z1) in zip(inner, inner[1:]):
            for i in range(n):
                s.quad([at(r0, z0, i + 1), at(r0, z0, i), at(r1, z1, i), at(r1, z1, i + 1)], grey, name='bell',
                       on=lambda p, i=i, z0=z0: (p.lift(-.05 - .13 * (p.y / p.h + (z0 > 1))), dent(p, 3, 3, 4, .16) if dented and i == 2 else None))
        for i in range(n):                                              # the lip
            s.quad([at(4.3, 0, i + 1), at(4.3, 0, i), at(3.95, .02, i), at(3.95, .02, i + 1)], grey, name='lip')
        s.cyl('z', (0, 0), 1.16, 4.59, 4.7, 'plastic:#1d2122', sides=n, caps=(True, False), name='dark')
        s.cyl('z', (0, 0), .5, 1.9, 4.6, grey, sides=6, r2=.8, caps=(True, False), name='plug')
        s.cyl('z', (0, 0), 1.45, 4.7, 6, grey, sides=8, caps=(False, False), name='throat')
        s.cyl('z', (0, 0), 2.1, 5.9, 9, dark, sides=8, on=lambda p: seam(p, 0, p.h * .6, p.w, p.h * .6, .6), name='driver')

    def bracket(y):
        _strap(s, y - .6, 1.2, r=1.75, material='browned')

    # two to the sides, one ahead and higher: each on a bracket, bowed a little to the ground
    for turn, y, out in ((-90, 19.2, 4.6), (90, 19.2, 4.6), (0, 23.6, 4.6)):
        with s.turned(('x', -7, (0, 0, 7)), ('y', turn, (0, 0, 7 + out)), move=(8, y, 8 - 7 - out)):
            horn()
            s.box((-.7, -.6, 8.9), (.7, .6, 7 + out - 1.2), 'browned')
        if turn >= 0: bracket(y)
    # the fourth: its bracket is empty, and it hangs from the wire, mouth to the ground
    s.box((7.3, 18.6, 9.3), (8.7, 19.8, 12.4), 'browned', on={'up': lambda p: bolt(p, p.w / 2, p.h - 2, .7)})
    with s.turned(('x', -78, (0, 0, 9)), ('y', 24, (0, 0, 9)), ('z', 6, (0, 0, 9)), move=(9.2, 13.4, 6.6)):
        horn(True)
    s.tube([(8, 18.7, 11.9), (8.1, 17, 14), (9, 15.4, 15.4), (9.2, 13.6, 15.6)], .26, 'rubber', sides=3, ends=False)
    # the box the wires come out of
    s.box((4.2, 5, 6.2), (6.7, 11.4, 9.8), 'plastic:#8d8f86', on={'west': lambda p: (seam(p, 0, 2, p.w, 2), panel(p, 1, 3, p.w - 1, p.h - 1, 'dark', 0, t=.3), weep(p, (2,), 3, (3, 6), strength=.5)), 'up': lambda p: p.lift(.03)})
    s.tube([(5.4, 11.3, 8), (5.6, 13.6, 7.8), (6.3, 15.6, 7.7), (6.4, 22, 7.6)], .24, 'rubber', sides=3, ends=False)
    s.tube([(5.4, 5.1, 8), (5.2, 3.4, 8.2), (4.9, 1.5, 8.4), (4.7, -1, 8.6)], .24, 'rubber', sides=3, ends=False)
    k.big('village_speaker', (1, 2, 1), s, shape=[(6, 0, 6, 10, 28, 10), (2, 15, 0, 14, 28, 16)])


@makes('signal_arm')
def signal_arm(k):
    """A pipe out from a pole, which stands to the west; the light goes at its other end."""
    s = Thing('signal_arm', ground=False, along='x')
    s.cyl('x', (8, 8), 1.2, 0, 16, 'paint:#7b6b5c', sides=8, caps=(False, False), on=lambda p: None)
    s.tube([(0, 6.9, 8), (8, 5.6, 8.3), (16, 6.9, 8)], .32, 'rubber', sides=3, ends=False)
    with s.only(west=False):
        s.cyl('x', (8, 8), 1.2, -5, 0, 'paint:#7b6b5c', sides=8, caps=(False, False))
        s.cyl('x', (8, 8), 2.1, -5, -4, 'browned', sides=8, name='flange')
        for y in (6, -5.4): s.cyl('y', (-8, 8), 3.55, y, y + 3.4, 'zinc', sides=8, name='clamp')
        s.tube([(-5, -3.6, 8), (4, 1.6, 8), (13, 7.2, 8)], .75, 'paint:#7b6b5c', sides=6, ends=False)
        s.box((11.6, 6.4, 6.6), (14.4, 9.6, 9.4), 'browned', on=lambda p: bolts(p, 1))
    with s.only(east=False):
        s.cyl('x', (8, 8), 1.45, 14.8, 16.2, 'browned', sides=8, name='end')
    k.prop('signal_arm', s, shape=[(0, 6, 6, 16, 10, 10)])


def _visor(s, x, y, z, r, deep, material='paint:dark'):
    """The hood over a lamp: the upper two thirds of a short pipe, open below."""
    n = 6
    at = [math.radians(-28 + 236 * i / n) for i in range(n + 1)]
    for a, b in zip(at, at[1:]):
        (px, py, pz), (qx, qy, qz) = [(x + r * math.cos(t), y + r * math.sin(t), z - deep * (.62 + .38 * max(-.6, math.sin(t)))) for t in (a, b)]
        s.quad([(px, py, z), (px, py, pz), (qx, qy, qz), (qx, qy, z)], material, both=True)


def _lens(colour, state='dead', seed=1):
    """A signal's glass: ribbed, dull, dust on its lower half; cracked, or knocked out so that the dull bowl and the bulb show."""
    def on(p):
        c, r, k = p.w / 2, p.w / 2, p.w / 11
        p.lay(tone(colour), p.disc(c, c, r + 2), .3)
        p.lift(p.every(3, 1, 'x') * .035 + p.every(3, 1, 'y') * .025)
        q = np.hypot(p.x - c, p.y - c)
        p.lift(step(np.hypot(p.x - c * .66, p.y - c * .56), r * .5, 0) * .15 - step(q, r * .62, r) * .12)
        p.lay(DUST, step(p.y + (p.cloud(5 * k, 'dust', octaves=3) - .5) * r, c * 1.1, c * 2) * .4, .3)
        if state == 'broken':
            g = p.rng('hole', seed)
            a = np.arange(11) * 6.2832 / 11
            pts = [(c + r * .16 + math.cos(t) * r * v, c + r * .12 + math.sin(t) * r * v) for t, v in zip(a, .5 + .42 * g.random(11))]
            hole = p.draw(lambda d, at: d.polygon([at(*v) for v in pts], fill=255))
            p.lay(Tone('#1b1f20', '#33393a', '#565c5a', '#7f847e'), hole, np.clip(.15 + .75 * (p.x + p.y - c * 1.1) / (2 * r), 0, 1))      # the bowl: its far side catches the light
            p.lift(-np.clip(hole - p.shift(hole, .7 * k, .7 * k), 0, 1) * .16)
            p.lift(np.clip(p.shift(hole, -.5 * k, -.5 * k) - hole, 0, 1) * .12)
            m = p.disc(c + .2 * r, c + .2 * r, 1.5 * k)                 # the bulb in its socket
            p.lay('#2b2a26', p.disc(c + .28 * r, c + .3 * r, 2 * k) * .8); p.lay('#a9a48f', m * .85); p.lift(p.disc(c + .1 * r, c + .1 * r, .5 * k) * .15)
        elif state == 'cracked':
            m = p.draw(lambda d, at: [d.line([at(c * .8, c * .7), at(c * (.8 + .4 * math.cos(t + .3)), c * (.7 + .4 * math.sin(t + .3))), at(c + math.cos(t) * r, c + math.sin(t) * r)], fill=255, width=3) for t in (.3, 1.9, 2.8, 4.4, 5.5)])
            p.lift(-m * .2); p.lift(np.clip(p.shift(m, .8, .8) - m, 0, 1) * .1)
    return on


@makes('traffic_light')
def traffic_light(k):
    car = Thing('traffic_light_car', ground=False)
    body = 'paint:#6f6c62'
    car.cyl('x', (8, 8), 1.2, 0, 16, 'paint:#7b6b5c', sides=8)
    for x in (2.6, 13.4): car.box((x - .9, 5.6, 4.9), (x + .9, 10.4, 9.6), 'browned', on={'west': lambda p: bolts(p, 1), 'east': lambda p: bolts(p, 1)})
    car.box((-2.6, 4.4, 1.6), (18.6, 11.6, 4.9), body, on={'north': lambda p: (seam(p, p.w / 3, 0, p.w / 3, p.h), seam(p, p.w * 2 / 3, 0, p.w * 2 / 3, p.h), frame(p, .8, .8, p.w - .8, p.h - .8, .5, .07)),
        'south': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2), [bolt(p, x, y) for x in (4, p.w - 4) for y in (4, p.h - 4)], weep(p, (9, 30), 2, (6, 11)))})
    for x, c, st in ((15, '#3b6462', 'dead'), (8, '#94793f', 'cracked'), (1, '#84392f', 'broken')):
        car.cyl('z', (x, 8), 2.75, 1, 1.6, ('paint:dark', 'glass'), sides=8, caps=(True, False), cap=_lens(c, st), detail=2)
        _visor(car, x, 8, 1.6, 3.25, 4.2, body)
    car.tube([(8, 4.4, 4), (8.4, 2.4, 5), (9.5, 1.6, 6.5), (11, 7, 8)], .28, 'rubber', sides=3, ends=False)
    walk = Thing('traffic_light_walk', ground=False)
    walk.box((3.6, .6, 3), (12.4, 15.4, 6.6), body, on={'north': lambda p: (seam(p, 0, p.h / 2, p.w, p.h / 2), weep(p, (3, 14), p.h / 2, (6, 12))), 'south': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2), bolts(p, 3.4)), 'west': lambda p: seam(p, p.w / 2, 0, p.w / 2, p.h)})
    for y, c, man in ((8.6, '#84392f', 'stand'), (1.4, '#3b6462', 'go')):
        walk.box((5, y, 2.6), (11, y + 6, 3), 'glass', skip=('south',), on={'north': _man(c, man)}, detail=2)
        for lo, hi in (((4.4, y + 6, .2), (11.6, y + 6.5, 3)), ((4.4, y + 1.4, .8), (4.9, y + 6, 3)), ((11.1, y + 1.4, .8), (11.6, y + 6, 3))): walk.box(lo, hi, body)
    for y in (3.4, 11.4):
        walk.box((6.9, y, 6.6), (9.1, y + 1.4, 20.6), 'zinc')
        walk.cyl('y', (8, 24), 3.75, y - .6, y + 2, 'zinc', sides=8, name='clamp')
    walk.tube([(10, 1, 6.6), (10.4, -1.6, 10), (10, -.6, 16), (9.4, 2.4, 20.4)], .28, 'rubber', sides=3, ends=False)
    k.states('traffic_light', {'kind=car': car, 'kind=walk': walk}, shape={'kind=car': [(0, 4, 1, 16, 12, 10)], 'kind=walk': [(3, 0, 1, 13, 16, 16)]})
    k.show('signals on a pole', *[('mast_pole', 0, y, 0) for y in range(5)], ('street_lamp_head[facing=north]', 0, 5, 0), *[(f'signal_arm[facing=north]', x, 4, 0) for x in (1, 2)], ('traffic_light[facing=north,kind=car]', 3, 4, 0), ('traffic_light[facing=north,kind=walk]', 0, 2, -1))


def _man(colour, pose):
    """The man on a walker's signal, light on the dark glass (drawn twice as fine), dust along its foot."""
    def on(p):
        c = p.w / 2
        p.lay(tone(colour), p.box(0, 0, p.w, p.h), .16)
        p.lift(p.every(3, 1, 'y') * .02)
        limb = (((c - 1.7, 13), (c - 1.7, 21.4)), ((c + 1.7, 13), (c + 1.7, 21.4)), ((c - 4, 8.6), (c - 4.2, 14.4)), ((c + 4, 8.6), (c + 4.2, 14.4))) if pose == 'stand' else \
            (((c, 13), (c - 2.2, 17), (c - 5, 21.4)), ((c + .4, 13), (c + 3.4, 16.6), (c + 3.2, 21.4)), ((c - 1.4, 8.8), (c - 4.6, 11), (c - 5.4, 14)), ((c + 1.4, 8.8), (c + 4.4, 11.4), (c + 6.4, 9.8)))
        fig = p.draw(lambda d, at: (d.ellipse([*at(c - 2.1, 2.4), *at(c + 2.1, 6.6)], fill=255), d.polygon([at(c - 3, 7.4), at(c + 3, 7.4), at(c + 2.5, 14), at(c - 2.5, 14)], fill=255),
                                    [d.line([at(*a) for a in part], fill=255, width=9, joint='curve') for part in limb]))
        p.lay(tone(colour), fig * .9, .92)
        p.lay(DUST, step(p.y + (p.cloud(7, 'dust', octaves=3) - .5) * 10, p.h * .6, p.h) * .4, .3)
        d = (p.x + p.y * .7) % 48
        p.lift(step(d, 10, 14) * step(d, 24, 20) * .06)
    return on


# --- Rails ---------------------------------------------------------------------------------------------------------


@makes('guardrail')
def guardrail(k):
    """A pressed steel beam, white once, on posts three blocks apart; its ends curl round."""
    s = Thing('guardrail', along='x')
    line = ((4.6, 12.9), (3.1, 12.3), (2.6, 11.4), (3.1, 10.5), (4.6, 9.8), (4.6, 9.0), (3.1, 8.3), (2.6, 7.4), (3.1, 6.5), (4.6, 5.9))
    field = [noise(128, 128, 34, 'guardrail', v, octaves=4) for v in range(3)]
    def beam(i, back, v):                                               # three lengths, each rusted its own way; none is cut off at a block's edge
        def on(p):
            down = 2 * sum(math.dist(a, b) for a, b in zip(line[:i], line[1:i + 1]))      # one field over the whole beam, bends and all
            n = field[v][np.minimum(((down + p.y) * 4).astype(int), 127), np.minimum((p.x * 4).astype(int), 127)]
            free = step(p.x, 0, 5) * step(p.x, p.w, p.w - 5)
            low = {0: .04, 8: .12, 3: .04, 7: .04}.get(i, 0) + (.02, -.06, .08)[v] + .06 * back
            p.lay(RUST, step(n + low, .9, 1.0) * free * .85, .2 + n * .35)
            p.lay(RUST, step(n + low, .78, 1.05) * free * .28, .6)
            if i in (0, 8): p.lay(RUST, p.box(-9, p.h - 1 if i else 0, p.w + 9, p.h if i else 1, .6) * .35, .5)
            if i == 4 and not back: [bolt(p, x, p.h / 2, .8) for x in (8, 24)]
        return on
    for v in range(3):
        with s.only(every=('x', 3, v)):
            for i, ((z0, y0), (z1, y1)) in enumerate(zip(line, line[1:])):
                s.quad([(16, y0, z0), (16, y1, z1), (0, y1, z1), (0, y0, z0)], 'beam', on=beam(i, False, v))
                s.quad([(0, y0, z0 + .25), (0, y1, z1 + .25), (16, y1, z1 + .25), (16, y0, z0 + .25)], 'zinc', on=beam(i, True, v))
    with s.only(east=True, every=('x', 3)):                             # where two lengths lap, a step and its bolts
        s.box((15.3, 9.0, 4.2), (17.2, 9.8, 4.6), 'browned', skip=('south',))
    def post(x, lamp=False):
        s.cyl('y', (x, 7.2), 1.75, 0, 14.2, 'paint:white', sides=8, caps=(False, False), on=lambda p: weep(p, (), 0), name='post')
        s.cyl('y', (x, 7.2), 1.95, 14.2, 14.9, 'paint:white', sides=8, caps=(False, True), r2=1.5, name='cap')
        s.box((x - 1.1, 7.9, 4.8), (x + 1.1, 10.9, 5.7), 'zinc', skip=('south',))
        if lamp:
            s.cyl('z', (x, 16.6), 1.5, 6.8, 7.6, ('plastic:grey', 'plastic:orange'), sides=8, name='reflector', cap=lambda p: p.lift(p.disc(p.w / 2, p.h / 2, 1.8) * .12))
            s.box((x - .3, 14.9, 6.9), (x + .3, 15.6, 7.5), 'zinc')
    with s.only(west=False): post(3.4, True)
    with s.only(east=False): post(12.6, True)
    with s.only(west=True, east=True, every=('x', 3)): post(8)
    for side, x in (('west', 0), ('east', 16)):
        with s.only(**{side: False}):
            w = -1 if x == 0 else 1
            s.cyl('y', (x, 4.4), 2.1, 5.7, 13.1, 'paint:white', sides=8, name='end', on=lambda p: weep(p, (), 0))
            s.box((x + w * .4, 7.6, 6.1) if w > 0 else (x - .8, 7.6, 6.1), (x + .8, 11.2, 7) if w > 0 else (x - .4, 11.2, 7), 'browned')
    k.prop('guardrail', s, shape=[(0, 0, 2, 16, 15, 9)])
    k.show('guardrail five', *[('guardrail[facing=north]', x, 0, 0) for x in range(5)])


@makes('guard_pipe')
def guard_pipe(k):
    """The white pipe fence of a pavement's edge."""
    s = Thing('guard_pipe', along='x')
    for y in (13.6, 9.2, 4.8):
        s.cyl('x', (y, 6.4), .75, 0, 16, 'paint:white', sides=6, caps=(False, False), name=f'pipe {y}')
    def post(x):
        s.cyl('y', (x, 8.4), 1.25, 0, 14.6, 'paint:white', sides=8, caps=(False, True), name='post')
        for y in (13.6, 9.2, 4.8): s.box((x - .8, y - .8, 5.4), (x + .8, y + .8, 7.6), 'zinc', skip=('south',))
    with s.only(west=False): post(2.6)
    with s.only(east=False): post(13.4)
    with s.only(west=True, east=True, every=('x', 2)): post(8)
    for side, x, w in (('west', 0, -1), ('east', 16, 1)):
        with s.only(**{side: False}):
            s.tube([(x, 13.6, 6.4), (x + w * 1.7, 12.9, 6.4), (x + w * 2.4, 11.2, 6.4), (x + w * 2.4, 7.2, 6.4), (x + w * 1.7, 5.5, 6.4), (x, 4.8, 6.4)], .75, 'paint:white', sides=6, ends=False)
    k.prop('guard_pipe', s, shape=[(0, 0, 5, 16, 15, 10)])
    k.show('guard_pipe five', *[('guard_pipe[facing=north]', x, 0, 0) for x in range(5)])


@makes('rail_track')
def rail_track(k):
    """Narrow gauge on sunk timber sleepers, its ballast full of weeds; it runs the way it faces."""
    s = Thing('rail_track', along='z')
    s.quad([(9, 2, 0), (9, 2, 16), (39, 2, 16), (39, 2, 0)], 'ballast')
    s.quad([(0, .1, 0), (0, .1, 16), (9, 2, 16), (9, 2, 0)], 'ballast')
    s.quad([(39, 2, 0), (39, 2, 16), (48, .1, 16), (48, .1, 0)], 'ballast')
    for side, z in (('north', 0), ('south', 16)):                       # where the bed ends
        with s.only(**{side: False}):
            for x0, x1 in ((0, 9), (48, 39)):
                q = [(x1, 2, z), (x1, 0, z), (x0, 0, z), (x0, .1, z)]
                s.quad(q if (x0 < x1) == (z == 0) else [q[3], q[2], q[1], q[0]], 'ballast')
            s.quad([(39 if z == 0 else 9, 2, z), (39 if z == 0 else 9, 0, z), (9 if z == 0 else 39, 0, z), (9 if z == 0 else 39, 2, z)], 'ballast')
    def sleeper(p):
        for u in (p.w * .245, p.w * .755):
            panel(p, u - 4, 0, u + 4, p.h, None, .05); p.lay(RUST, p.box(u - 5, -1, u + 5, p.h + 1, 2.5) * .5, .4)
            for dx in (-3, 3): bolt(p, u + dx, p.h / 2, .8, 'dark')
        c = p.crack(p.w * .4, p.h * .5, 18, 3, width=.6, wander=.12, fork=0); p.lift(-c * .2)
    for z, off in ((4, .5), (12, -.6)):
        s.box((7 + off, 1.4, z - 1.65), (41 + off, 2.6, z + 1.65), 'timber:#62564a', on={'up': sleeper}, skip=('down',), loose=True)
    for x in (15.6, 32.4):
        s.box((x - 1.5, 2.7, 0), (x + 1.5, 3.2, 16), 'browned', only=('up', 'west', 'east'))
        s.box((x - .35, 3.2, 0), (x + .35, 4.4, 16), 'browned', only=('west', 'east'), on=lambda p: p.lift(-.06))
        s.box((x - .85, 4.4, 0), (x + .85, 5.4, 16), {'up': 'steel', 'side': 'browned', 'down': 'browned'}, only=('up', 'west', 'east', 'down'), on={'up': lambda p: (p.lay('#5d4a40', .5 + .3 * p.patches(.5, 9, 'r', edge=.4)), p.lift(p.box(.9, -9, p.w - .9, p.h + 9, .8) * .13))})
        for side, z in (('north', 0), ('south', 16)):
            with s.only(**{side: False}):
                zz = (z - .01, z + .02) if z == 0 else (z - .02, z + .01)
                s.box((x - .85, 2.7, zz[0]), (x + .85, 5.4, zz[1]), 'browned', only=(side,))
    with s.only(every=('z', 6, 2)):                                     # a joint: fishplates
        for x in (15.6, 32.4): s.box((x - .8, 3.2, 4.6), (x + .8, 4.3, 11.4), 'iron', only=('west', 'east'), on=lambda p: [bolt(p, u, p.h / 2, .7) for u in (2, 5, 9, 12)])
    with s.only(every=('z', 3, 0)):
        _tuft(s, 21, 8, 10, 6, 15, 1.6, 'r0', .2, 14); _tuft(s, 42, 5, 11, 9, 60, .8, 'r1', .3, 16)
    with s.only(every=('z', 3, 1)):
        _tuft(s, 11, 8, 7, 5, 70, 1.6, 'r2'); _tuft(s, 5, 12, 10, 8, 15, .8, 'r3', .4, 14); _tuft(s, 26.5, 8, 7, 4, 40, 1.6, 'r5')
    with s.only(every=('z', 3, 2)):
        _tuft(s, 27, 8.4, 11, 6, 65, 1.6, 'r4', .5, 14); _tuft(s, 37.5, 8, 6, 5, 20, 1.6, 'r6')
    k.big('rail_track', (3, 1, 1), s, shape=[(6, 0, 0, 42, 3, 16)])
    k.show('rail_track five', *[(f'rail_track[facing=north,part={x}]', x, 0, z) for x in range(3) for z in range(5)])


# --- Machines ------------------------------------------------------------------------------------------------------

DRINKS = {'r': 'red', 'b': 'blue', 'g': 'green', 'y': 'yellow', 'w': 'white', 'n': 'brown', 't': 'teal', 'o': 'orange'}


def _cans(kinds):
    """Cans and bottles side by side, each round, with a label and a lid."""
    def on(p):
        n = len(kinds)
        w = p.w / n
        for i, c in enumerate(kinds):
            x = i * w
            m = p.box(x + .2, 0, x + w - .2, p.h, .2)
            p.lay(tone(c), m, .5)
            u = (p.x - x) / w
            p.lift(m * (np.clip(1 - np.abs(u - .32) * 3, 0, 1) * .15 - step(u, .55, 1) * .16))
            p.lay(tone('white' if c != 'white' else 'red'), p.box(x + .4, p.h * .4, x + w - .4, p.h * .66, .3) * .75, .5)
            p.lay(tone('silver'), p.box(x + .5, 0, x + w - .5, p.h * .1, .2), .6)
            p.lift(-p.box(x - .3, 0, x + .3, p.h, .3) * .2)
    return on


def _price(n, sold=()):
    """The strip under a shelf: a tag and a button to each drink, a red lamp where it is sold out."""
    def on(p):
        for i in range(n):
            x = (i + .5) * p.w / n
            patch(p, x - p.w / n * .36, .5, x + p.w / n * .36, p.h * .55, 'white', .1)
            p.lay('#4d5558', p.box(x - p.w / n * .22, p.h * .2, x + p.w / n * .2, p.h * .36, .2) * .7)
            p.lay('#a2473a' if i in sold else '#5d7f92', p.box(x - p.w / n * .2, p.h * .66, x + p.w / n * .2, p.h * .95, .2), 1)
    return on


@makes('drink_machine_red', 'drink_machine_white', 'drink_machine_blue')
def drink_machine(k):
    for colour in ('red', 'white', 'blue'):
        k.big(f'drink_machine_{colour}', (1, 2, 1), _machine(colour), shape=[(0, 0, 1, 16, 29, 16)])
    k.show('drink machines', *[(f'drink_machine_{c}[facing=north,part={p}]', x, p, 0) for x, c in enumerate(('red', 'white', 'blue')) for p in (0, 1)])


def _machine(colour):
    """Red: whole, its lights long out, ivy on the roof. White: its glass is in, its door hangs from the hinge. Blue: robbed; the flap
    hangs open and half its drinks are gone."""
    s = Thing(f'drink_machine_{colour}')
    front = {'red': 'enamel:red', 'white': 'enamel:white', 'blue': 'enamel:blue'}[colour]
    trim = 'enamel:cream' if colour != 'white' else 'enamel:#8f9a94'
    for x in (1.6, 12):
        for z in (4, 13): s.box((x, 0, z), (x + 2.4, 1.2, z + 1.8), 'iron', skip=('up',))
    s.box((.8, .8, 3.8), (15.2, 1.6, 15), 'browned', skip=('up',))
    side = {'red': ('冷たい', 'white'), 'white': ('飲みもの', 'blue'), 'blue': ('自販機', 'white')}[colour]
    s.box((.5, 1.4, 3.6), (15.5, 28.4, 15.6), front, on={
        'east': lambda p: (seam(p, 3, 0, 3, p.h), text(p, side[0], 7.5, 5, 13 if len(side[0]) < 4 else 11, side[1], down=True, worn=.24), dent(p, 15, 43, 6), weep(p, (4, 9, 20), 0, (8, 26), strength=.4), _rot(p, 9, 3, 2.4, 'e')),
        'west': lambda p: (seam(p, p.w - 3, 0, p.w - 3, p.h), dent(p, 9, 36, 5, .07), weep(p, (3, 16), 0, (10, 30), strength=.4), _rot(p, 12, 4, 2.4, 'w'), label(p, 7, 14, 15, 24, 'white', 'dark', 4) if colour == 'blue' else None),
        'south': _machine_back, 'north': _machine_inside})
    s.box((.2, 28.4, 3), (15.8, 29.2, 15.9), front, on={'up': lambda p: (dent(p, 12, 12, 7), _rot(p, 5, 4, 4, 'roof'), leaves(p, .32, 'foot') if colour == 'red' else None)}, keep=True)

    def door():
        z0, z1 = 1.6, 3.4
        s.box((.5, 26.4, z0), (15.5, 28.4, z1), trim, on={'north': lambda p: (patch(p, 2, .8, p.w - 2, p.h - .8, {'red': 'maroon', 'white': 'teal', 'blue': 'navy'}[colour], .2),
                                                                             p.lay(tone('cream'), p.box(6, 1.7, 13, 2.3, .2) + p.box(15, 1.7, p.w - 6, 2.3, .2), .7))})
        s.box((.5, 13, z0), (1.7, 26.4, z1), trim)
        s.box((14.3, 13, z0), (15.5, 26.4, z1), trim)
        s.box((.5, 1.4, z0), (15.5, 13, z1), trim, on={'north': _machine_front(colour)}, detail=2, only=('north',))
        s.box((.5, 1.4, z0), (15.5, 13, z1), trim, skip=('north',), hollow=True)
        s.box((1.7, 13, 3.0), (14.3, 26.4, 3.3), 'plastic:dark', only=('north', 'south') if colour == 'white' else ('north',), on={'north': lambda p: (p.lift(-.03), p.lift(p.box(0, 0, p.w, 2) * .05))}, name='back of the window')
        # ten to a shelf: a letter a drink, a dot where it is gone
        rows = {'red': ('rrwgt.nbyb', 'og.wwrn.tb'), 'white': ('gww.ynrb..', 'bbr.wtgo.n'), 'blue': ('w.....rg..', '..y....n..')}[colour]
        for row, shelf in zip((20.4, 14.2), rows):
            s.box((1.7, row - 1.2, 2.1), (14.3, row, 3), 'zinc', skip=('south', 'east', 'west'), on={'north': _price(10, (3, 6) if row > 18 else (1, 7, 8))}, detail=2)
            for at, run in ((m.start(), m.group()) for m in re.finditer(r'[a-z]+', shelf)):
                x, tall = 14.2 - at * 1.24, 4.6 if row > 18 else 4.1
                s.box((x - 1.24 * len(run) + .06, row, 2.3), (x - .06, row + tall, 3), 'plastic:grey', on={'north': _cans([DRINKS[c] for c in run]), 'up': lambda p: p.lift(-.05)}, skip=('south', 'down'), detail=2, name=f'cans {at} {row}')
        if colour == 'blue':                                            # what is left of its glass
            s.quad([(14.3, 26.4, 1.9), (14.3, 13, 1.9), (1.7, 13, 1.9), (1.7, 26.4, 1.9)], 'glass', on=_shards(.86, 'blue'), both=True)
        # the coin plate, its slot and window
        s.box((2, 6.6, 1.1), (5, 12.4, 1.6), 'zinc', skip=('south',), on={'north': lambda p: (seam(p, 1.6, 2, 1.6, 4.6), bolt(p, 4, 3, .9), screen(p, 1, 6, 5, 8.4, lit=None), panel(p, 1.4, 9.4, 4.6, 11, 'dark', -.1))})
        # the flap below
        s.box((5.6, 3, 1.2), (14, 3.6, 1.6), 'iron'); s.box((5.6, 6.6, 1.2), (14, 7.2, 1.6), 'iron')
        s.box((5.6, 3.6, 1.2), (6.2, 6.6, 1.6), 'iron'); s.box((13.4, 3.6, 1.2), (14, 6.6, 1.6), 'iron')
        with s.turned(('x', 52 if colour == 'blue' else 8 if colour == 'red' else 0, (0, 6.5, 1.5)), move=(0, 0, 0)):
            s.box((6.3, 3.7, 1.35), (13.3, 6.5, 1.55), 'plastic:#59615f', on={'north': lambda p: (seam(p, 0, 1.4, p.w, 1.4), text(p, '取出口', p.w / 2, 1.6, 3.6, 'white', anchor='middle', worn=.1))})
    if colour == 'white':
        with s.turned(('y', -13, (15.5, 0, 3.4))): door()
    else:
        door()
    if colour == 'red':
        _ivy(s, (15.75, 29.3, 8), (15.75, 29.3, 15.4), 15, 'machine', 3)
        _ivy(s, (9, 29.35, 2.9), (15.5, 29.35, 2.9), 6, 'machine2', 2)
        _tuft(s, 1.5, 2.6, 7, 6, 10, seed='m1')
    return s


def _machine_front(colour):
    def on(p):                                                          # drawn twice as fine, for the lettering
        seam(p, 0, 2, p.w, 2, 1.4)
        words, c = {'red': ('つめたい', 'blue'), 'white': ('あったかい', 'red'), 'blue': ('ドリンク', 'white')}[colour]
        if colour == 'blue': patch(p, 3, 5, 39, 21, 'blue', .15)
        text(p, words, 21, 5.4, 15, c, anchor='middle', squeeze=.6 if len(words) < 5 else .47, worn=.03)
        weep(p, (8, 24, 54), 23, (8, 18), (1.6, 4), strength=.6)
        _rot(p, 12, 0, 3, 'front', 16)
    return on


def _machine_back(p):
    seam(p, 0, 30, p.w, 30); vent(p, 4, 33, p.w - 4, 49, 2.6); bolts(p, 2, 13)
    label(p, 18, 8, 27, 15, 'white', 'dark', 3); weep(p, (6, 24), 31, (8, 18)); panel(p, 5, 6, 12, 12, None, .08); _rot(p, 8, 2, 2, 'b')


def _machine_inside(p):
    """Behind the door: racks for the cans, dark."""
    p.lay('#23282a', p.box(1, 1, p.w - 1, p.h - 1) * .85)
    p.lift(p.every(5, 1, 'x', 2) * .06 * p.box(2, 2, p.w - 2, 34)); p.lift(p.every(4, .8, 'y', 2) * .05 * p.box(2, 2, p.w - 2, 34))
    vent(p, 4, 38, p.w - 4, 50, 3)


@makes('fuel_pump')
def fuel_pump(k):
    """A filling station's pump, the same from both sides: its number wheels stopped at the last sale, one nozzle in its boot, the
    other hose lying where it was dropped."""
    s = Thing('fuel_pump')
    red = 'enamel:#8a463c'
    s.box((.5, 0, 2.5), (15.5, 1.6, 13.5), 'concrete', on={'side': lambda p: weep(p, (6, 22), 0, (2, 3)), 'up': lambda p: p.lay('#3f3a30', p.patches(.4, 8, 'oil', edge=.3) * .5)})
    def low(p):                                                         # twice as fine, for the lettering
        frame(p, 2.6, 3, p.w - 2.6, p.h - 3, 1.3, .13)
        p.lay('#b9948a', step(p.cloud(16, 'chalk', octaves=3) + .5 * (1 - p.y / p.h), .75, 1.25) * .4)
        patch(p, 7, 7, p.w - 7, 17, 'white', .1); text(p, '火気厳禁', p.w / 2, 7.2, 9.4, 'red', anchor='middle', squeeze=.86, worn=.02, t=.4)
        vent(p, 10, p.h - 14, p.w - 10, p.h - 6, 3); bolt(p, p.w - 6, p.h * .52, 1.6, 'silver')
        dent(p, 13, 27, 9); weep(p, (7, 24, 37), 4, (12, 30), (1.6, 4), strength=.6); _rot(p, 15, 0, 5, 'low', 14)
    s.box((2.6, 1.6, 4.4), (13.4, 13, 11.6), red, on={'side': lambda p: (weep(p, (4, 11), 0, (6, 18)), _rot(p, 8, 3, 2, 'side'))}, skip=('north', 'south'))
    s.box((2.6, 1.6, 4.4), (13.4, 13, 11.6), red, on=low, only=('north', 'south'), detail=2, hollow=True)
    s.box((2.2, 13, 3.8), (13.8, 14, 12.2), 'chrome', on={'side': lambda p: weep(p, (5, 17), .6, (1, 2))})
    s.box((2.4, 14, 4), (13.6, 24.4, 12), 'enamel:cream', on={'side': lambda p: (seam(p, 0, 5, p.w, 5), weep(p, (3, 9), 5, (4, 12)), _rot(p, 4, 0, 2, 'head'))}, skip=('north', 'south'))
    s.box((2.4, 14, 4), (13.6, 24.4, 12), 'enamel:cream', on=_dials, only=('north', 'south'), detail=2, hollow=True)
    for z0, z1, face in ((3.4, 4, 'north'), (12, 12.6, 'south')):       # the window's frame
        for lo, hi in (((3.2, 16.8, z0), (12.8, 17.5, z1)), ((3.2, 23.1, z0), (12.8, 23.8, z1)), ((3.2, 17.5, z0), (3.9, 23.1, z1)), ((12.1, 17.5, z0), (12.8, 23.1, z1))):
            s.box(lo, hi, 'chrome', skip=('south' if face == 'north' else 'north',))
    s.box((3.4, 24.4, 6), (4.4, 25.4, 10), 'iron'); s.box((11.6, 24.4, 6), (12.6, 25.4, 10), 'iron')
    name = lambda p: (band(p, 0, 2, 'red', .2), text(p, 'レギュラー', p.w / 2, 2, 12, 'red', anchor='middle', squeeze=.7, worn=.04), weep(p, (9, 40), 0, (6, 12), (1.6, 3)))
    s.box((1.8, 25.4, 5.4), (14.2, 29, 10.6), 'enamel:white', on={'up': lambda p: leaves(p, .3, 'left')}, skip=('north', 'south'))
    s.box((1.8, 25.4, 5.4), (14.2, 29, 10.6), 'enamel:white', on={'north': name, 'south': name}, only=('north', 'south'), detail=2, hollow=True)
    # west: the nozzle in its boot; east: a hose that lies where it was dropped
    s.box((1, 8.4, 6), (2.6, 12.8, 10), 'zinc', on={'west': lambda p: panel(p, 1.4, 1, p.w - 1.4, 5.4, 'dark', -.12)})
    s.box((.1, 9.4, 7.4), (1, 12.4, 8.6), 'plastic:dark'); s.box((-.6, 11.6, 7.5), (.6, 13.4, 8.5), 'plastic:dark'); s.box((.2, 10, 6), (.8, 10.7, 7.4), 'zinc')
    s.tube([(2.4, 22.6, 9), (.4, 23, 9.2), (-1.3, 20.6, 9.4), (-1.9, 13, 10.2), (-1.7, 5.4, 10.6), (-1, 3, 9.8), (-.4, 4.6, 8.6), (0, 11.4, 8)], .5, 'rubber', ends=False)
    s.box((13.4, 8.4, 6), (15, 12.8, 10), 'zinc', on={'east': lambda p: panel(p, 1.4, 1, p.w - 1.4, p.h - 1.4, 'dark', -.14)})
    s.tube([(13.6, 22.6, 7), (15.6, 23, 6.8), (17.1, 20.4, 6.4), (17.4, 10, 5), (17, 2.6, 2.6), (15.6, .6, .8), (12.8, .5, -.6), (10.6, .5, -.2)], .5, 'rubber', ends=False)
    with s.turned(('y', 24, (10, 0, 0)), move=(0, 0, -.2)):
        s.box((6.6, .1, -.6), (10.6, 1.2, .5), 'plastic:dark'); s.box((4.4, .3, -.3), (6.6, .8, .2), 'zinc'); s.box((7.4, .1, .5), (9.6, .5, 1.5), 'zinc')
    _tuft(s, 13.6, 13.8, 8, 7, 5, seed='p1'); _tuft(s, 1.2, 3, 7, 6, 60, seed='p2')
    k.big('fuel_pump', (1, 2, 1), s, shape=[(1, 0, 3, 15, 29, 13)])


def _dials(p):
    """Behind the window (drawn twice as fine): litres and yen on number wheels, white on black, between two what each is; a stripe
    of the grade's colour below."""
    x0, x1 = 6.4, p.w - 6.4
    panel(p, x0, 2.6, x1, 28.4, '#8f8b7c', -.05)
    for y, digits, size in ((4, ' 1840', 8.6), (13, ' 12.6', 6.6), (20.4, '  146', 6.6)):
        w, right = size * .66, x1 - 3
        n = len(digits.strip().replace('.', ''))
        panel(p, right - 5 * (w + .5), y, right, y + size, '#202527', -.1)
        for i, ch in enumerate(digits.replace('.', '')[::-1]):
            x = right - (i + 1) * (w + .5) + .3
            p.lift(p.box(x + w - .2, y, x + w + .3, y + size, .1) * .07)
            if ch != ' ': text(p, ch, x + w / 2 - .2, y + .2, size - .6, 'cream', anchor='middle', worn=0, squeeze=.95, t=.62)
        p.lay('#4a4a44', p.box(x0 + 2, y + size * .35, x0 + 5.6 + size * .2, y + size * .35 + 1.1, .2) * .8)
    p.lay('#8b2f2a', p.disc(x1 - 3 - (6.6 * .66 + .5), 18.8, .8))
    d = (p.x + p.y * .6) % 40                                           # the glass over it: sky in it, dust at its foot
    m = p.box(x0, 2.6, x1, 28.4)
    p.lay('#9db0b0', m * step(d, 12, 14) * step(d, 25, 23) * .22)
    p.lay(DUST, m * step(p.y + (p.cloud(8, 'dust', octaves=3) - .5) * 9, 19, 30) * .6, .4)
    band(p, 33, 37.4, 'red', .22); weep(p, (7, 33), 29, (5, 10), (1.6, 3))
    seam(p, 0, 31, p.w, 31, 1.2)


def _segments(p, digits, x, y, w, h, gap=1.2, dead='#3a2320', lit='#8c4a3a', seed=0):
    """Numbers of seven bars each, most of them out; a dot for a bar that is gone."""
    on = {'0': 'abcdef', '1': 'bc', '2': 'abged', '3': 'abgcd', '4': 'fgbc', '5': 'afgcd', '6': 'afgedc', '7': 'abc', '8': 'abcdefg', '9': 'abcdfg', '-': 'g', ' ': ''}
    r, t = p.rng('segments', seed, digits), w * .22
    for ch in digits:
        bars = {'a': (x + t, y, x + w - t, y + t), 'b': (x + w - t, y + t, x + w, y + h / 2), 'c': (x + w - t, y + h / 2, x + w, y + h - t), 'd': (x + t, y + h - t, x + w - t, y + h),
                'e': (x, y + h / 2, x + t, y + h - t), 'f': (x, y + t, x + t, y + h / 2), 'g': (x + t, y + h / 2 - t / 2, x + w - t, y + h / 2 + t / 2)}
        for b, box in bars.items():
            p.lay(lit if b in on[ch] and r.random() > .12 else dead, p.box(*box, .25))
        x += w + gap


@makes('price_sign')
def price_sign(k):
    """A filling station's prices, from both sides; its lowest board has slipped."""
    s = Thing('price_sign')
    s.box((.8, 0, 5), (15.2, 1.6, 11), 'concrete')
    for x in (1.4, 13.2): s.box((x, 1.6, 7.2), (x + 1.4, 44.6, 8.8), 'browned')
    def board(y0, y1, material, on, z0=6.2, z1=9.8):
        s.box((1, y0, z0), (15, y1, z1), material, on={'north': on, 'south': on}, detail=2)
    def crest(p):
        frame(p, 2, 2, p.w - 2, p.h - 2, 1.2, .1)
        p.lay(tone('red'), p.disc(p.w / 2, 19, 11) * (p.y < 19.4), .55)
        for y in (21.6, 25.2): p.lay(tone('red'), p.box(p.w / 2 - 10.8 + (y - 21) * .6, y, p.w / 2 + 10.8 - (y - 21) * .6, y + 1.8, .2), .5)
        text(p, '日ノ出石油', p.w / 2, 30.5, 13, 'red', anchor='middle', squeeze=.74, worn=.06)
        weep(p, (10, 44), 2, (16, 40), (1.6, 4)); weep(p, (26,), 4, (8, 18), (1.6, 4))
    board(33, 45, 'enamel:white', crest, 5.6, 10.4)
    s.box((.6, 45, 5.2), (15.4, 46, 10.8), 'browned', keep=True)
    def price(word, colour, digits, seed):
        def on(p):
            patch(p, 2, 2, p.w - 2, 13.4, colour, .1)
            text(p, word, p.w / 2, 2.2, 11, 'white', anchor='middle', squeeze=.8, worn=.04)
            panel(p, 3, 14.6, p.w - 3, p.h - 2, '#23282a', -.1)
            _segments(p, digits, 10, 16.6, 9, p.h - 20.4, 4, seed=seed)
            weep(p, (8, 48), 0, (12, 28), (1.6, 4), strength=.6)
        return on
    board(24.6, 32.4, 'enamel:cream', price('レギュラー', 'red', '1 8', 1))
    board(16.2, 24, 'enamel:cream', price('ハイオク', 'yellow', '19 ', 2))
    with s.turned(('z', 9, (2, 15, 8)), move=(0, 0, -.15)):
        board(7.4, 15.2, 'enamel:cream', price('軽油', 'green', ' 47', 3))
    s.tube([(12.6, 16.2, 8), (13, 13, 9), (12.4, 9, 10.2), (12.8, 6, 10)], .22, 'rubber', sides=3, ends=False)
    _ivy(s, (.9, 33, 5.4), (6, 33, 5.4), 13, 'price', 2)
    _tuft(s, 3, 4.4, 8, 8, 12, seed='s1'); _tuft(s, 12.4, 11.6, 7, 6, 70, seed='s2')
    k.big('price_sign', (1, 3, 1), s, shape=[(1, 0, 5, 15, 46, 11)])


@makes('phone_booth')
def phone_booth(k):
    """A public telephone's glass box: most panes out, the folding door stuck half open, the green phone off its hook."""
    s = Thing('phone_booth')
    alu, band_ = 'zinc', 'paint:#8a4038'
    s.box((0, 0, 0), (16, 1.2, 16), 'concrete')
    s.box((1.6, 1.2, 1.6), (14.4, 1.5, 14.4), 'rubber', only=('up',), on=lambda p: (vent(p, 0, 0, p.w, p.h, 3, depth=.08), leaves(p, .16, 'left')))
    for x in (.6, 14.2):
        for z in (.6, 14.2): s.box((x, 1.2, z), (x + 1.2, 38, z + 1.2), alu, on=lambda p: weep(p, (1,), 40, (8, 24)))
    def head(p):
        band(p, 0, p.h, 'cream', .1)
        text(p, '公衆電話', p.w / 2, 1.6, 12.6, 'green', anchor='middle', worn=.08)
        weep(p, (8, 40), 0, (6, 14), (1.6, 4))
    s.box((.9, 33.4, .9), (15.1, 37.4, 15.1), 'enamel:cream', on={'side': head}, skip=('up',), detail=2)
    s.box((0, 37.4, 0), (16, 39.4, 16), band_, on={'up': lambda p: leaves(p, .35, 'left'), 'side': lambda p: weep(p, (6, 25), 0, (3, 4))})
    s.box((1.6, 39.4, 1.6), (14.4, 40.4, 14.4), band_, on={'up': lambda p: (leaves(p, .5, 'left'), dent(p, 18, 9, 6))}, skip=('down',))
    # sills and rails
    kick = lambda p: (frame(p, 1, 1, p.w - 1, p.h - 1, .7, .1), weep(p, (4, 19), 0, (3, 8)))
    for lo, hi in (((.8, 1.2, 1.8), (1.6, 6.4, 14.2)), ((14.4, 1.2, 1.8), (15.2, 6.4, 14.2)), ((1.8, 1.2, 14.4), (14.2, 6.4, 15.2))): s.box(lo, hi, alu, on=kick)
    for y in (18.6,):
        for lo, hi in (((.8, y, 1.8), (1.6, y + .8, 14.2)), ((14.4, y, 1.8), (15.2, y + .8, 14.2)), ((1.8, y, 14.4), (14.2, y + .8, 15.2))): s.box(lo, hi, alu)
    for i, (a, b, y0, y1, gone) in enumerate((((1.2, 14.2), (1.2, 1.8), 6.4, 18.6, .8), ((1.2, 14.2), (1.2, 1.8), 19.4, 33.4, 1.0), ((14.8, 1.8), (14.8, 14.2), 6.4, 18.6, .5), ((14.8, 1.8), (14.8, 14.2), 19.4, 33.4, .95),
                                              ((14.2, 14.8), (1.8, 14.8), 19.4, 33.4, .75), ((14.2, 14.8), (1.8, 14.8), 6.4, 18.6, .35))):
        s.quad([(a[0], y1, a[1]), (a[0], y0, a[1]), (b[0], y0, b[1]), (b[0], y1, b[1])], 'glass', on=_shards(gone, ('booth', i)), both=True)
    # the folding door, half open
    for turn, at, wide, seed in ((-62, (1.9, 0, 1.3), 6.2, 'd1'), (62, (5.1, -.1, 6.9), 6.2, 'd2')):
        with s.turned(('y', turn, (0, 0, 0)), move=at):
            for lo, hi in (((0, 1.6, -.35), (.7, 33, .35)), ((wide - .7, 1.6, -.35), (wide, 33, .35)), ((.7, 1.6, -.35), (wide - .7, 6, .35)), ((.7, 32, -.35), (wide - .7, 33, .35)), ((.7, 18.6, -.35), (wide - .7, 19.3, .35))):
                s.box(lo, hi, alu)
            s.quad([(wide - .7, 32, 0), (wide - .7, 19.3, 0), (.7, 19.3, 0), (.7, 32, 0)], 'glass', on=_shards(.8, seed), both=True)
    # the phone on its shelf
    s.box((3, 14.6, 9.6), (13, 15.4, 14.4), 'zinc'); s.box((3.6, 9.4, 10.6), (12.4, 10, 14.4), 'zinc')
    s.box((4.2, 10, 11), (8.4, 11.6, 14), 'paper', on={'north': lambda p: vent(p, 0, 0, p.w, p.h, 1.2, depth=.12)}, loose=True); s.box((4.6, 11.6, 11.4), (8.8, 12.4, 14.2), 'plastic:yellow', loose=True)
    s.box((5, 15.4, 10.8), (11.6, 22.6, 14.4), 'plastic:#65704a', on={'north': _telephone, 'side': lambda p: seam(p, 3, 0, 3, p.h)})
    s.box((10.2, 16.4, 9.8), (11.4, 17.2, 10.8), 'iron'); s.box((10.2, 20.8, 9.8), (11.4, 21.6, 10.8), 'iron')
    s.tube([(11.2, 16.2, 10.6), (12.2, 13, 9), (11.4, 9.6, 7.8), (11, 11.4, 7.4), (10.4, 8.4, 7)], .3, 'plastic:dark', sides=3, ends=False)
    with s.turned(('z', 14, (10.4, 8, 7))):
        s.box((9.8, 3.4, 6.6), (10.8, 8.2, 7.4), 'plastic:#65704a'); s.box((9.6, 7, 5.8), (11, 8.4, 6.6), 'plastic:#65704a'); s.box((9.6, 3.2, 5.8), (11, 4.6, 6.6), 'plastic:#65704a')
    _ivy(s, (.1, 38, 4), (.1, 38, 13), 24, 'booth', 3)
    _ivy(s, (.4, 37.5, -.15), (4, 37.5, -.15), 19, 'booth2', 1)
    _tuft(s, 14, .2, 8, 8, 10, seed='b1')
    k.big('phone_booth', (1, 3, 1), s, shape=[(0, 0, 0, 16, 40, 16)])


def _telephone(p):
    panel(p, 1.4, 1.2, p.w - 4.6, 4.8, 'dark', -.08); p.lay('#6d7f5a', p.box(2, 2, p.w - 5.4, 4, .2) * .6)
    for r in range(4):
        for c in range(3): panel(p, 2 + c * 2.2, 6 + r * 1.9, 3.6 + c * 2.2, 7.3 + r * 1.9, 'silver', .05)
    seam(p, 9, 6, 9, 9); panel(p, 1.6, p.h - 1.6, 6, p.h - .4, 'dark', -.1)


@makes('guard_booth')
def guard_booth(k):
    """A sentry's cabin of sheet steel, tipped over with its footing where the road sank: windows out, its door folded in at the
    back, its corner given over to ivy."""
    s = Thing('guard_booth')
    shell, trim = 'enamel:#87918a', 'paint:#737c77'
    with s.turned(('z', 5.2, (2, 1.2, 16)), ('x', 1.4, (16, 1.2, 2)), move=(1.3, .5, .2)):
        def cast(p):
            c = p.crack(p.w * .3, 0, 9, 75, width=.7, fork=0)
            p.lift(-c * .2); p.lay('#3b3c36', step(p.y, p.h * .45, p.h) * .4)
        s.box((1.6, -4, 1.6), (30.4, 1.2, 30.4), 'concrete', on={'side': cast, 'up': lambda p: leaves(p, .12, 'right')})
        X0, X1, Z0, Z1, SILL, HEAD, TOP = 3, 29, 3, 29, 16, 33, 37
        s.box((X0 - .4, 1.2, Z0 - .4), (X1 + .4, 2.2, Z1 + .4), 'iron', on={'up': lambda p: (p.lay('#6a6457', .35), p.lay(DUST, p.patches(.5, 12, 'dust', edge=.4) * .4, .4), leaves(p, .1, 'left'), label(p, 30, 26, 39, 33, 'cream', 'dark', 4)), 'side': lambda p: p.lay(RUST, p.patches(.5, 7, 'r', edge=.3) * .6, .4)})
        for x in (X0, X1 - 1.6):
            for z in (Z0, Z1 - 1.6): s.box((x, 2.2, z), (x + 1.6, TOP, z + 1.6), trim, on=lambda p: weep(p, (1.4,), 0, (20, 50)))
        def low(seed, seams=(.33, .67)):
            """The sheets below the windows: rust eats up from the foot and comes down from the sill's screws."""
            def on(p):
                for x in seams: seam(p, p.w * x, 2, p.w * x, p.h, .7, .1)
                g = np.random.default_rng(seed)
                weep(p, tuple(g.random(6) * p.w), 0, (10, 28), (1.2, 4), strength=.75)
                _rot(p, 13, 5, 3, seed, 11)
                if seed == 1:
                    dent(p, p.w * .72, p.h * .55, 7); patch(p, p.w * .42, 7, p.w * .58, 16, 'white', .2); p.lay(tone('dark'), p.box(p.w * .45, 9, p.w * .55, 9.8) + p.box(p.w * .45, 11.6, p.w * .53, 12.4), .5)
            return on
        inner = 'enamel:cream'
        s.box((X0 + 1.6, 2.2, Z0 + .3), (X1 - 1.6, SILL, Z0 + 1.2), {'south': inner, 'all': shell}, on={'north': low(1)})
        s.box((X0 + .3, 2.2, Z0 + 1.6), (X0 + 1.2, SILL, Z1 - 1.6), {'east': inner, 'all': shell}, on={'west': low(2)})
        s.box((X1 - 1.2, 2.2, Z0 + 1.6), (X1 - .3, SILL, Z1 - 1.6), {'west': inner, 'all': shell}, on={'east': low(3)})
        s.box((X0 + 1.6, 2.2, Z1 - 1.2), (15.4, HEAD, Z1 - .3), {'north': inner, 'all': shell}, on={'south': low(4)})
        # sills and lintels all round, bars between the panes
        for lo, hi in (((X0 + 1.6, SILL, Z0 - .4), (X1 - 1.6, SILL + 1, Z0 + 1.6)), ((X0 - .4, SILL, Z0 + 1.6), (X0 + 1.6, SILL + 1, Z1 - 1.6)), ((X1 - 1.6, SILL, Z0 + 1.6), (X1 + .4, SILL + 1, Z1 - 1.6))): s.box(lo, hi, 'zinc', on={'side': lambda p: weep(p, (), 0)})
        for lo, hi in (((X0 + 1.6, HEAD, Z0 + .2), (X1 - 1.6, TOP, Z0 + 1.4)), ((X0 + .2, HEAD, Z0 + 1.6), (X0 + 1.4, TOP, Z1 - 1.6)), ((X1 - 1.4, HEAD, Z0 + 1.6), (X1 - .2, TOP, Z1 - 1.6)), ((X0 + 1.6, HEAD, Z1 - 1.4), (X1 - 1.6, TOP, Z1 - .2))): s.box(lo, hi, shell, on={'side': lambda p: weep(p, tuple(np.arange(4, p.w, 13)), 0, (3, 8), (1, 3), strength=.6)})
        s.box((15.4, SILL + 1, Z0 + .3), (16.6, HEAD, Z0 + 1.2), trim)
        for x in (X0 + .3, X1 - 1.2): s.box((x, SILL + 1, 15.4), (x + .9, HEAD, 16.6), trim)
        zf, zl, zr = Z0 + .75, X0 + .75, X1 - .75
        for a, b, gone, seed in (((X1 - 1.6, zf), (16.5, zf), .8, 1), ((15.5, zf), (X0 + 1.6, zf), .45, 2), ((zl, Z0 + 1.6), (zl, 15.5), .55, 3), ((zl, 16.5), (zl, Z1 - 1.6), .95, 4), ((zr, Z1 - 1.6), (zr, 16.5), .6, 5), ((zr, 15.5), (zr, Z0 + 1.6), .9, 6)):
            s.quad([(a[0], HEAD, a[1]), (a[0], SILL + 1, a[1]), (b[0], SILL + 1, b[1]), (b[0], HEAD, b[1])], 'glass', on=_shards(gone, ('cabin', seed)), both=True)
        # the roof hangs over: a deep fascia of rusted sheet, tin on top, a lamp under it
        def fascia(p):
            seam(p, 0, 1.4, p.w, 1.4, .7, .1); seam(p, p.w * .5, 1.4, p.w * .5, p.h, .7, .14)
            _rot(p, 5, 3, 5, 'fascia', 9); weep(p, tuple(np.arange(5, p.w, 9)), 1, (3, 6), (1, 3), strength=.7)
        s.box((.8, TOP, .8), (31.2, TOP + 3, 31.2), 'paint:#857a6e', on={'side': fascia, 'down': lambda p: (panel(p, 14, 26, 46, 34, 'cream', .06), p.lift(-.04))}, skip=('up',))
        s.box((.4, TOP + 3, .4), (31.6, TOP + 3.7, 31.6), 'browned', keep=True, on={'up': lambda p: (ribs(p, 8, 1.4, high=.05), leaves(p, .42, 'right'))})
        # inside: a counter under the front window, a telephone, a calendar, the chair fallen over
        s.box((X0 + 1.6, 14, Z0 + 1.2), (X1 - 1.6, 15, 11), 'ply', on={'up': lambda p: (label(p, 14, 5, 22, 12, 'white', 'dark', 4), leaves(p, .06, 'left'))})
        s.box((21, 15, 5.4), (25, 16.8, 9), 'plastic:cream', loose=True); s.box((20.6, 16.8, 6.4), (25.4, 17.8, 7.8), 'plastic:cream', loose=True)
        with s.turned(('y', 28, (20, 2.2, 19)), ('z', 0, (0, 0, 0))):
            s.box((17, 2.3, 15), (23, 3.5, 21), 'vinyl:#5b4a40', loose=True); s.box((17, 3.5, 20), (23, 10, 21.2), 'vinyl:#5b4a40', loose=True)
            for x in (17.3, 22.1): s.box((x, 3.5, 15.4), (x + .6, 9, 16), 'iron')
        # the door, folded in against the wall, off its lower hinge
        with s.turned(('y', 171, (0, 0, 0)), ('z', -2, (0, 0, 0)), move=(15.6, .5, Z1 - 2)):
            s.box((0, 2, -.4), (10.6, 32, .4), {'south': inner, 'all': shell}, on={'north': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .7, .1), weep(p, (4, 15), 30, (10, 26)), _rot(p, 9, 0, 2, 'door')), 'south': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .7, .1), label(p, 7, 14, 16, 26, 'white', 'dark', 5))})
            s.box((9, 15, .4), (9.8, 18, 1.1), 'zinc')
        _ivy(s, (31.8, TOP + 3.2, 17), (31.8, TOP + 3.2, 30), 30, 'cabin', 4)
        _ivy(s, (31.6, TOP + 3.2, .2), (25, TOP + 3.2, .2), 38, 'cabin3', 2)
        _ivy(s, (22, TOP + 3.2, .2), (14, TOP + 3.2, .2), 11, 'cabin2', 2)
    for x, z, w, h, a, i in ((3, 1.4, 10, 9, 10, 1), (28, 1.6, 11, 10, 40, 2), (31.4, 20, 10, 11, 80, 3), (30.6, 8, 8, 7, 60, 4)): _tuft(s, x, z, w, h, a, seed=f'g{i}', n=14)
    k.big('guard_booth', (2, 3, 2), s, shape=[(2, 0, 2, 30, 2, 30), (2, 2, 2, 30, 38, 4), (2, 2, 4, 4, 38, 30), (28, 2, 4, 30, 38, 30), (4, 2, 28, 16, 38, 30), (1, 38, 1, 31, 41, 31)])


@makes('tetrapod')
def tetrapod(k):
    """A wave breaker's four-legged block: thick legs with a bevelled end, the seam of its mould down each. What the sea did shows by
    height and by side: weed on its feet, a dark band above, moss on what faces up, pale and washed where the rain falls."""
    s = Thing('tetrapod')
    c, n, long, r0, r1 = np.array((16, 9.8, 16)), 10, 13.4, 7.0, 5.2
    down = math.sin(math.radians(19.5))
    def leg(low, key):
        def on(p):
            i = round(getattr(p, 'left', 0) / p.w)
            up = -math.cos(2 * math.pi * (i + 1) / n) if low else 0     # how far this side of the leg looks up
            t = 1 - p.y / p.h                                           # along the leg, 0 at the middle
            y = c[1] - t * long * down + up * (r0 + (r1 - r0) * t) * .94 if low else c[1] + t * long      # how high above the ground
            f, g = _field(p, (key, 'broad'), 11, octaves=4), _field(p, (key, 'fine'), 5, octaves=4, rough=.6)
            p.lay('#8d8371', .3 + .25 * f)                              # sea-worn, sand showing: warmer than a wall
            p.lift((f - .5) * .09)
            p.lay('#3e4037', step(y + (f - .5) * 5, 8.4, 5) * .6)    # where the water stood
            p.lay('#556034', step(y + (g - .5) * 5, 5.4, 3) * .7)
            if low: p.lay(MOSS, step(up * .75 + g * .75 - .25 * t, .92, 1.02) * .85, .2 + .4 * g)
            else: p.lay(MOSS, step(p.y / p.h + (g - .5) * .5, .84, .98) * .8, .2 + .4 * g)
            if i in (1, 6): p.lift(-p.box(p.left - .6, 0, p.left + .5, p.h, .3) * .12); p.lift(p.box(p.left + .5, 0, p.left + 1.3, p.h, .3) * .06)
        return on
    def end(low):
        def cap(p):
            p.lay('#8d8371', .35)
            p.lay(MOSS, p.patches(.5 if not low else .12, 8, 'top', edge=.12) * .75, .4)
            if not low: weep(p, (p.w * .5, p.w * .56), p.h * .5, (3, 5), (1, 2))
        return cap
    def arm(low, key):
        s.cyl('y', (16, 16), r0, c[1], c[1] + long, 'concrete', r2=r1, sides=n, caps=(False, False), on=leg(low, key), name=f'leg {key}')
        s.cyl('y', (16, 16), r1, c[1] + long, c[1] + long + 1.5, 'concrete', r2=r1 - 1.6, sides=n, caps=(False, True), on=lambda p: (p.lay('#8d8371', .35), p.lift(.03)), cap=end(low), name=f'end {key}')
    with s.turned(('y', 13, (16, 0, 16))):
        arm(False, 'up')
        for a in (0, 120, 240):
            with s.turned(('y', a, (16, 0, 16)), ('x', 0, (0, 0, 0))):
                with s.turned(('x', 109.5, tuple(c))): arm(True, a)
    _tuft(s, 26.4, 5, 10, 9, 20, seed='t1', n=14); _tuft(s, 4.6, 20, 9, 7, 70, seed='t2')
    k.big('tetrapod', (2, 2, 2), s, shape=[(3, 0, 3, 29, 12, 29), (10, 12, 10, 22, 26, 22)])


@makes('level_crossing_signal')
def level_crossing_signal(k):
    """A level crossing's post with its cross, bell and two lamps; beside it the gear that worked the bar, which stands open."""
    s = Thing('level_crossing_signal')
    crossing_signal(s)
    k.big('level_crossing_signal', (3, 3, 1), s, shape=[(9, 0, 5, 17, 3, 13), (11, 3, 7, 15, 48, 11), (33, 0, 5, 42, 19, 13)])


def crossing_signal(s, green: bool = True):
    """{@code green}: with what has grown up on it and round its foot."""
    px, pz = 13, 9
    s.box((px - 4.5, 0, pz - 4.5), (px + 4.5, 2.4, pz + 4.5), 'concrete', on={'up': lambda p: leaves(p, .2, 'left')})
    s.cyl('y', (px, pz), 3, 2.4, 6.4, 'iron', r2=2, sides=8, caps=(False, False), name='foot')
    def bands(p):
        for y in np.arange(0, p.h, 20): p.lay(tone('dark'), p.box(-99, y + 10, 999, y + 20, .3), .4)
        with _local(p) as left:
            p.lay(RUST, step(p.cloud(8, 'rust', left, octaves=4, stretch=1.8), .72, .84) * .85, .4)
    s.cyl('y', (px, pz), 1.5, 6.4, 47, 'paint:#b0904a', sides=8, on=bands, caps=(False, True), name='post')
    # the cross: two boards, a plate where they meet
    def cross(p):
        for x in np.arange(0, p.w, 12): p.lay(tone('dark'), p.box(x + 6, 0, x + 12, p.h, .3), .4)
        frame(p, .6, .6, p.w - .6, p.h - .6, .6, .08); weep(p, (5, 20, 31), 0, (3, 7))
    for a, z in ((45, pz - 2.5), (-45, pz - 3.1)):
        with s.turned(('z', a, (px, 39, 0))): s.box((px - 11, 37.4, z), (px + 11, 40.6, z + .55), 'paint:#b0904a', on={'north': cross, 'south': lambda p: p.lay(tone('grey'), np.ones_like(p.x), .5)})
    s.box((px - 1.7, 37.3, pz - 3.6), (px + 1.7, 40.7, pz - 3.1), 'iron', on={'north': lambda p: bolts(p, 1.6)}); s.box((px - .9, 38, pz - 2), (px + .9, 40, pz - 1), 'iron')
    # the bell
    with s.turned(('x', 14, (px, 46, pz))):
        s.box((px - .7, 45, pz - 2.4), (px + .7, 46.4, pz), 'browned')
        s.cyl('z', (px, 45.8), 2.4, pz - 5.4, pz - 2.4, 'zinc', r2=1.3, sides=8, cap=lambda p: (p.lift(-p.disc(p.w / 2, p.h / 2, 4) * .16), p.lift(p.disc(p.w / 2, p.h / 2, 1.4) * .14)), name='bell')
    # the lamps on their bar
    s.cyl('x', (27.6, pz), .8, px - 7, px + 7, 'iron', sides=6, caps=(True, True), name='bar')
    s.box((px - 2, 26.2, pz - 1.9), (px + 2, 29, pz + 1.9), 'iron')
    for x, st in ((px + 6, 'dead'), (px - 6, 'broken')):
        s.box((x - .7, 24, pz - 1), (x + .7, 27.2, pz + .6), 'iron')
        s.cyl('z', (x, 23.4), 4.1, pz - 2, pz - 1.2, 'paint:dark', sides=10, name='target', cap=lambda p: weep(p, (4, 9), 9, (4, 8)))
        s.cyl('z', (x, 23.4), 2.2, pz - 2.5, pz - 2, ('iron', 'glass'), sides=8, caps=(True, False), cap=_lens('#84392f', st, 4), detail=2, name='lamp')
        s.cyl('z', (x, 23.4), 2.6, pz - 1.2, pz + 1, 'iron', r2=1.8, sides=6, caps=(False, True), name='can')
        _visor(s, x, 23.4, pz - 2, 2.75, 3.6, 'paint:dark')
    # a box of relays on the post, its lid open
    s.box((px - 2.4, 12, pz + 1.3), (px + 2.4, 18.6, pz + 4.4), 'paint:#8a7464', on={'south': lambda p: (frame(p, 1, 1, p.w - 1, p.h - 1), bolt(p, p.w - 2.6, p.h / 2)), 'up': lambda p: p.lift(.02)})
    s.tube([(px, 12, pz + 3), (px + .6, 6, pz + 3.4), (px + 5, 2.6, pz + 2.6), (30, .5, pz + 1.4), (35, 2.6, pz + 1)], .4, 'rubber', sides=3, ends=False)
    # the bar's gear
    bx = 37.5
    s.box((bx - 4.4, 0, pz - 4.4), (bx + 4.4, 2, pz + 4.4), 'concrete')
    strip = lambda p: stripes(p, 0, 0, p.w, p.h, '#b0904a', 'dark', 11, 1, .22)
    s.box((bx - 1.9, 2, pz - 1.9), (bx + 1.9, 10, pz + 1.9), 'paint:#b0904a', on={'side': strip})
    s.box((bx - 2.8, 2, pz - 2.8), (bx + 2.8, 2.8, pz + 2.8), 'iron', on={'up': lambda p: bolts(p, 1.4)})
    s.box((bx - 4, 10, pz - 3), (bx + 4, 18, pz + 3), 'paint:#b0904a', on={'north': lambda p: (strip(p), frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4), weep(p, (4, 12), 1, (5, 12))), 'south': strip, 'side': lambda p: frame(p, 2, 2, p.w - 2, p.h - 2)})
    s.box((bx - 4.4, 18, pz - 3.4), (bx + 4.4, 18.8, pz + 3.4), 'paint:#b0904a', on={'up': lambda p: leaves(p, .3, 'right')})
    s.cyl('z', (bx + 1.4, 14.4), 1.9, pz + 3, pz + 5.4, 'iron', sides=6, caps=(False, True), cap=lambda p: bolts(p, 1.9), name='hub')
    with s.turned(('z', -2.4, (bx + 1.4, 14.4, 0))):
        x, z = bx + 1.4, pz + 4.4
        s.box((x - 1.5, 9.4, z - .7), (x + 1.5, 20, z + .7), 'iron', on={'south': lambda p: bolts(p, 1.4, 9)})
        s.box((x - 2.4, 4.2, z - .9), (x + 2.4, 9.4, z + 1.3), 'browned', on={'south': lambda p: (seam(p, 0, p.h / 2, p.w, p.h / 2), bolts(p, 1.6))})
        s.cyl('y', (x, z + .2), 1.35, 20, 22.4, 'browned', sides=6, name='socket', caps=(False, True))
        s.cyl('y', (x, z + .2), .9, 22.4, 40.4, 'paint:#b0904a', sides=6, on=bands, r2=.78, caps=(False, False), name='boom')
        s.cyl('y', (x, z + .2), 1.05, 40.4, 41.6, 'iron', sides=6, name='ferrule')
        with s.turned(('z', 2.2, (x, 41, 0))): s.cyl('y', (x, z + .2), .74, 41.6, 58, 'paint:#b0904a', sides=6, on=bands, r2=.6, caps=(False, True), name='boom end')
        if green: _ivy(s, (x - 1.3, 37, z - 1.1), (x + 1.1, 37, z - 1.1), 15, 'boom', 1)
    if not green: return
    for y, a in ((36.6, 200), (31, 320), (22, 100), (17.4, 230)):       # it winds up the post
        c, d = math.cos(math.radians(a)), math.sin(math.radians(a))
        o = (px + c * 1.75, pz + d * 1.75)
        _ivy(s, (o[0] - d * 1.5, y, o[1] + c * 1.5), (o[0] + d * 1.5, y, o[1] - c * 1.5), 11 if y > 20 else 14, ('post', a), 1)
    for x, z, w, h, a in ((6, 6, 9, 9, 20), (20, 13, 10, 8, 60), (31, 6, 9, 7, 5), (43, 12, 9, 10, 70)): _tuft(s, x, z, w, h, a, seed=x)


@makes('greenhouse_hoop')
def greenhouse_hoop(k):
    """A greenhouse of bent pipe and plastic, a block of its length: its hoop, and the plastic to the next one, torn another way in
    each of four. The gable has a door's frame, and what is left of its plastic clings to the hoop and trails on the ground."""
    n = 12
    arch = [(40 - 38.5 * math.copysign(abs(math.cos(a)) ** .72, math.cos(a)), 1 + 45 * math.sin(a) ** .86) for a in (math.pi * i / n for i in range(n + 1))]
    arch[0], arch[-1] = (1.5, 0), (78.5, 0)

    def rags(left, seed, flip):
        """The gable's plastic on one side, on a sheet from the hoop's foot to its crown: near the hoop it holds, below it hangs out
        further, and ends in tatters. {@code flip}: seen with the hoop to the right."""
        def on(p):
            u = p.x / p.w * (26 if left else 26)
            u = 26 - u if flip else u                                   # sixteenths in from the hoop's foot
            y = (1 - p.y / p.h) * 45
            xs, ys = np.array([a for a, _ in arch[:n // 2 + 1]]) - 1.5, np.array([b for _, b in arch[:n // 2 + 1]])
            edge = np.interp(y, ys, xs)                                 # where the hoop is at this height
            a, b = p.cloud(9, 'rag', seed, octaves=4), p.cloud(5, 'tail', seed, octaves=2, stretch=5)
            hold = 3.5 + 11 * step(y, 30, 2) ** 1.4 + (a - .5) * 11 + (b - .5) * 5
            m = np.maximum(step(u - edge, -.1, .1) * 0 + step(u - edge, .05, -.05), step(u - edge - hold, -.15, .15))
            p.lift((b - .5) * .12); p.lift(np.clip(p.shift(m, -1.2 if not flip else 1.2, -.6) - m, 0, 1) * .09)
            p.cut(np.maximum(m, step(y, .1, 0)))
        return on

    def crown(seed):
        """Over the door: a strip that hangs from the hoop's top, long at one side."""
        def on(p):
            x, y = 14 + p.x / p.w * 52, 31 + (1 - p.y / p.h) * 15
            top = np.interp(x, [a for a, _ in arch], [b for _, b in arch])
            drop = 1 + 12 * step(p.cloud(17, 'drop', seed, octaves=2), .3, 1) + 5 * p.cloud(4, 'tatter', seed, octaves=2, stretch=4) ** 2
            p.cut(np.maximum(step(y - top, -.05, .05), step(top - y - drop, -.15, .15)))
        return on

    def build(name, only=None):
        s = Thing(name, along='z', dirt=.5)
        s.tube([(x, y, 1) for x, y in arch], .7, 'browned', ends=False)
        for i in (1, 3, 6, 9, 11):
            x, y = arch[i]
            u = np.array((40 - x, 18 - y)); u = u / np.linalg.norm(u) * 1.1
            s.tube([(x + u[0], y + u[1], 0), (x + u[0], y + u[1], 16)], .5, 'browned', sides=4, ends=False)
        with s.only(south=False): s.tube([(x, y, 15) for x, y in arch], .7, 'browned', ends=False)
        # the plastic lies on the hoops; what is left of it, side by side: from the left foot over the top to the right
        whole = {0: 'rTTTt-TTtTTr', 1: 'TTTTTTTTTTTT', 2: 'r-tTTTTt--rT', 3: 'TTTrtTTTT-r-'}
        def out(x, y): return (x - 40) * 1.02 + 40, y + (.8 if y > 1 else .1)
        for v in range(4):
            if only is not None and v != only: continue
            with s.only(every=('z', 4, v)) if only is None else s.only():
                for i, c in enumerate(whole[v]):
                    if c == '-': continue
                    left = i < n // 2
                    (x0, y0), (x1, y1) = (out(*arch[i + 1]), out(*arch[i])) if left else (out(*arch[i]), out(*arch[i + 1]))      # its upper edge, its lower
                    z0, z1 = (0, 16) if left else (16, 0)
                    # its folds run on over the hoops from sheet to sheet: down the texture is down the arch
                    fall = np.array((x1 - x0, y1 - y0)) / math.hypot(x1 - x0, y1 - y0)
                    way = (fall[1], -fall[0], 0) if left else (-fall[1], fall[0], 0)
                    run = sum(math.dist(out(*arch[j]), out(*arch[j + 1])) for j in (range(i + 1, n // 2) if left else range(n // 2, i)))
                    s.quad([(x0, y0, z0), (x1, y1, z0), (x1, y1, z1), (x0, y0, z1)], 'film', on=_plastic(c, (v, i), left), both=True,
                           offset=(-(seed_of('film', *(round(float(a), 1) + 0.0 for a in way)) % 61), (run - (x0 * fall[0] + y0 * fall[1])) * 2))
                if v == 1: _ivy(s, (69.8, 28.4, 2), (69.8, 28.4, 13), 26, 'hoop', 2)
                if v == 3: _ivy(s, (22, 40.5, 1), (30, 43.2, 1), 27, 'hoop2', 2)
        # the gable: a door's frame and bars, rags to either side and over the door
        for side, z in (('north', 1.2), ('south', 14.8)):
            with s.only(**{side: False}):
                for x in (28, 52): s.box((x - .7, 0, z - .7), (x + .7, 43, z + .7), 'browned', skip=('down', 'up'))
                for x, h in ((14, 34.5), (66, 34.5)): s.box((x - .5, 0, z - .5), (x + .5, h, z + .5), 'browned', skip=('down', 'up'))
                s.box((3.4, 15.4, z - .45), (27.3, 16.6, z + .45), 'browned', skip=('east', 'west')); s.box((52.7, 15.4, z - .45), (76.6, 16.6, z + .45), 'browned', skip=('east', 'west'))
                s.box((7, 29.4, z - .45), (73, 30.6, z + .45), 'browned', skip=('east', 'west'))
                w = -1 if side == 'north' else 1
                zz = z + 1.15 * w
                for left in (True, False):
                    a, b = (1.5, 27.5) if left else (52.5, 78.5)
                    if side == 'north': a, b = b, a
                    s.quad([(a, 45, zz), (a, 0, zz), (b, 0, zz), (b, 45, zz)], 'film', on=rags(left, (side, left), (side == 'north') == left), both=True)
                a, b = (66, 14) if side == 'north' else (14, 66)
                zz = z + .78 * w
                s.quad([(a, 46, zz), (a, 31, zz), (b, 31, zz), (b, 46, zz)], 'film', on=crown(side) if side == 'south' else (lambda p: (p.mirror(), crown(side)(p), p.mirror())), both=True)
        for x, z, v in ((20, 9, 0), (58, 6, 1), (36, 11, 2), (68, 10, 3), (10, 7, 2), (47, 9, 3), (28, 6, 1), (70, 5, 0)):
            if only is not None and v != only: continue
            with s.only(every=('z', 4, v)) if only is None else s.only(): _tuft(s, x, z, 13, 10 + x % 5, x * 7 % 90, seed=x, n=14)
        return s
    s = build('greenhouse_hoop')
    k.big('greenhouse_hoop', (5, 3, 1), s, shape=[(0, 0, 0, 3, 24, 16), (77, 0, 0, 80, 24, 16), (3, 24, 0, 10, 36, 16), (70, 24, 0, 77, 36, 16), (10, 36, 0, 70, 47, 16)])
    one = build('greenhouse_hoop_item', 0)
    k.item('greenhouse_hoop', one, None, 'greenhouse_hoop_item')
    k._png('textures/block/greenhouse_hoop_item.png', one)
    k.show('greenhouse six', *[(f'greenhouse_hoop[facing=north,part={x + 5 * y}]', x, y, z) for x in range(5) for y in range(3) for z in range(6)])


def _plastic(kind, seed, left=True):
    """The cover from one hoop to the next: a cord holds it down halfway, it shines where it is drawn over the hoop, which is on
    the texture's {@code left} or its right. T: whole, or with one slit; t: torn through; r: rags that hang from its upper edge."""
    def on(p):
        r = p.rng('torn', seed)
        x = 2 if left else p.w - 2
        p.lift(p.box(x - 1.4, -9, x + 1.4, p.h + 9, 1.4) * .08)
        x = p.w / 2
        p.lift(-p.box(x - .5, -9, x + .5, p.h + 9, .2) * .15); p.lift(p.box(x + .5, -9, x + 1.6, p.h + 9, .6) * .06)
        n = p.cloud(9, 'edge', octaves=4)
        if kind == 'r':
            long = .35 + .6 * p.cloud(7, 'rags', octaves=2, stretch=8)
            p.cut(step(p.y / p.h - long + (n - .5) * .3, -.01, .01))
            return
        m = np.zeros_like(p.x)
        if kind == 'T' and r.random() < .3:                             # a slit, its edges curled
            cx, cy, a, long = p.w * (.2 + .5 * r.random()), p.h * r.random() * .5, .35 + r.random() * .5, 6 + r.random() * 7
            d = (p.y - cy) / long
            m = step(np.abs(p.x - cx - (p.y - cy) * a) - 1.5 * np.sqrt(np.clip(1 - (2 * d - 1) ** 2, 0, 1)) - (n - .5) * .8, .1, -.1) * (d > 0) * (d < 1)
        if kind == 't':
            for _ in range(2):
                cx, cy, a, b = p.w * (.1 + .8 * r.random()), r.random() * p.h, 5 + r.random() * 6, 6 + r.random() * 8
                m = np.maximum(m, step(np.hypot((p.x - cx) / a, (p.y - cy) / b) + (n - .5) * 1.3, 1.02, .98))
        p.lift(np.clip(p.shift(m, 1, 1) + p.shift(m, -1, -1) - m, 0, 1) * .08)
        p.cut(m)
    return on


# --- Small things -------------------------------------------------------------------------------------------------


@makes('post_box')
def post_box(k):
    """The round iron box of old towns, its red gone pale and chalky."""
    s = Thing('post_box')
    red = 'enamel:#8b453a'
    s.cyl('y', (8, 8), 5.4, 0, 1.4, 'concrete', sides=10, name='footing', on=lambda p: p.lay(MOSS, step(_field(p, 'moss', 6, octaves=3), .55, .7) * .8, .3))
    s.cyl('y', (8, 8), 4.7, 1.4, 3, red, sides=10, name='foot', r2=4.3)
    def body(p):
        with _local(p) as left:
            i = round(left / p.w)                                       # the fourth and fifth look north
            f, g = _field(p, 'post box', 12, octaves=4, stretch=1.8), _field(p, 'post box foot', 7, octaves=4)
            p.lay('#b98d80', step(f + .25 * (1 - p.y / p.h), .55, 1.05) * .5)      # red goes pale and chalky where the sun gets it
            p.lay('#5b2f2a', step(f, .4, .05) * .4)
            if i in (0, 3, 6, 8): weep(p, (p.w * .5,), 0, (8, 20), (1, 2.4), strength=.55)
            p.lay(RUST, step(p.y / p.h + (g - .5) * .8, .9, 1.06) * .9, .25 + .4 * g)
    s.cyl('y', (8, 8), 4.1, 3, 14.6, red, sides=10, on=body, caps=(False, False), name='body')
    s.cyl('y', (8, 8), 4.6, 14.6, 15.4, red, sides=10, name='rim')
    s.cyl('y', (8, 8), 4.2, 15.4, 17.4, red, sides=10, caps=(False, False), name='neck')
    s.cyl('y', (8, 8), 5.1, 17.4, 18.3, red, sides=10, caps=(True, True), name='brim')
    pale = lambda p: (p.lay('#b98d80', .22 + .3 * step(_field(p, 'dome', 9, octaves=3), .4, .9)), p.lay(DUST, step(p.y, p.h * .7, 0) * .2, .5))
    s.cyl('y', (8, 8), 4.8, 18.3, 19.9, red, r2=3.2, sides=10, caps=(False, False), name='dome', on=pale)
    s.cyl('y', (8, 8), 3.2, 19.9, 20.8, red, r2=1.1, sides=10, caps=(False, True), name='crown', on=pale)
    # the slot under its lip, the plate with the hours, the door with its lock
    s.box((5.2, 15.7, 3.5), (10.8, 17, 4.6), 'iron', on={'north': lambda p: panel(p, 1.4, .8, p.w - 1.4, p.h - .8, 'black', -.12)})
    s.box((4.9, 16.9, 3), (11.1, 17.3, 4.4), red)
    s.box((5.7, 10.4, 3.7), (10.3, 14.4, 4.4), 'enamel:cream', skip=('south',), detail=2, on={'north': lambda p: (text(p, '〒', p.w / 2, .4, 11, 'red', anchor='middle', worn=0), [p.lay('#5a5a50', p.box(3, y, p.w - 3 - (y % 3), y + .9, .2) * .7) for y in (12, 14)])})
    s.box((5.6, 3.8, 3.65), (10.4, 9.8, 4.4), red, skip=('south',), on={'north': lambda p: (frame(p, .8, .8, p.w - .8, p.h - .8, .6, .1), bolt(p, p.w - 2.2, p.h / 2, 1, 'silver'), scratch(p, 2, 8, 5, 10))})
    for y in (4.6, 8.4): s.box((10.4, y, 3.8), (11, y + .9, 4.8), 'browned')
    _tuft(s, 3.6, 5, 8, 7, 25, seed='pb1'); _tuft(s, 12.6, 11, 7, 5, 70, seed='pb2')
    k.prop('post_box', s, shape=[(3, 0, 3, 13, 20, 13)])


@makes('street_bench')
def street_bench(k):
    """Slats on cast legs; a longer seat for benches in a row, with an arm at either end."""
    s = Thing('street_bench', along='x')
    wood = 'slat'
    def slat(n):
        return lambda p: (p.lift((((n * 37) % 10) / 10 - .5) * .07), [bolt(p, x, p.h / 2, .8, 'dark') for x in (4.6, p.w - 4.6)])
    for i, z in enumerate((3.2, 5.7, 8.2, 10.7)): s.box((0, 7.6, z), (16, 8.6, z + 2.1), wood, on={'up': slat(i)}, skip=('east', 'west'))
    with s.turned(('x', 14, (8, 9, 13))):
        for i, y in enumerate((10.2, 12.9, 15.6)):
            s.box((0, y, 12.6), (16, y + 2.2, 13.5), wood, on={'north': slat(i + 5), 'south': slat(i + 5)}, skip=('east', 'west'))
            for side in ('west', 'east'):
                with s.only(**{side: False}): s.box((0, y, 12.6), (16, y + 2.2, 13.5), wood, only=(side,), hollow=True)
        def back(x): s.box((x - .6, 7, 13.5), (x + .6, 17.6, 14.3), 'iron')
        with s.only(west=False): back(2.3)
        with s.only(east=False): back(13.7)
    def legs(x, arm):
        s.box((x - .85, 6.4, 2.9), (x + .85, 7.6, 14), 'iron')
        with s.turned(('x', -9, (x, 7, 4))): s.box((x - .7, 0, 3.4), (x + .7, 6.6, 4.9), 'iron', skip=('up',))
        with s.turned(('x', 12, (x, 7, 13))): s.box((x - .7, -.2, 12.2), (x + .7, 6.6, 13.7), 'iron', skip=('up',))
        if arm:
            s.tube([(x, 7.6, 3.6), (x, 12.2, 3.2), (x, 13, 4.6), (x, 12.8, 12.6)], .6, 'iron')
    with s.only(west=False): legs(2.3, True)
    with s.only(east=False): legs(13.7, True)
    with s.only(west=True, east=True, every=('x', 2)): legs(8, False)
    for side, x in (('west', 0), ('east', 16)):
        with s.only(**{side: False}):
            for z in (3.2, 5.7, 8.2, 10.7): s.quad([(x, 8.6, z), (x, 7.6, z), (x, 7.6, z + 2.1), (x, 8.6, z + 2.1)] if side == 'west' else [(x, 8.6, z + 2.1), (x, 7.6, z + 2.1), (x, 7.6, z), (x, 8.6, z)], wood)
    with s.only(every=('x', 3, 1)): _tuft(s, 9, 13.6, 9, 9, 15, seed='bench')
    k.prop('street_bench', s, shape=[(0, 0, 3, 16, 9, 13), (0, 9, 12, 16, 17, 16)])
    k.show('street_bench three', *[('street_bench[facing=north]', x, 0, 0) for x in range(3)])


@makes('traffic_cone')
def traffic_cone(k):
    s = Thing('traffic_cone')
    with s.turned(('y', 14, (8, 0, 8))):
        s.box((3.2, 0, 3.2), (12.8, 1, 12.8), 'rubber', on={'up': lambda p: (p.lay(DUST, p.patches(.4, 7, 'mud', edge=.4) * .5, .4), [bolt(p, x, y, 1) for x in (3, p.w - 3) for y in (3, p.h - 3)])})
        s.cyl('y', (8, 8), 3.9, 1, 1.7, 'plastic:#a8623c', r2=3.5, sides=8, caps=(False, False), name='skirt')
        with s.turned(('z', 2.5, (8, 1.7, 8)), ('x', -2, (8, 1.7, 8))):
            r = lambda y: 3.2 - (y - 1.7) * .2
            sleeve = lambda p: (p.lift((p.every(1.6, .5, 'x') - .3) * .03), p.lay(tone('grey'), step(p.cloud(6, 'peel', octaves=3), .66, .74) * .8, .35))
            for y0, y1, m in ((1.7, 5.4, 'o'), (5.4, 8.2, 'w'), (8.2, 10, 'o'), (10, 12, 'w'), (12, 14.6, 'o')):
                s.cyl('y', (8, 8), r(y0), y0, y1, 'plastic:#a8623c' if m == 'o' else 'plastic:white', r2=r(y1), sides=8, caps=(False, y1 > 14), on=sleeve if m == 'w' else (lambda p: p.lay('#c99a7c', step(p.cloud(8, 'fade', octaves=3), .5, .95) * .35)),
                      cap=lambda p: p.lift(-p.disc(p.w / 2, p.h / 2, .9) * .2), name=f'cone {y0}')
    k.prop('traffic_cone', s, shape=[(4, 0, 4, 12, 14, 12)])


@makes('trash_bags')
def trash_bags(k):
    """Household rubbish nobody came for: four bags in the town's milky plastic and one black, a box, a bottle."""
    s = Thing('trash_bags')
    _bag(s, (4.6, 0, 9.4), 4.2, 8.6, '#a9aea2', 'a', lean=(.5, -.3))
    _bag(s, (11.6, 0, 10.4), 4.4, 9.6, '#3f464b', 'b', 7, (-.6, .4))
    _bag(s, (8.2, 0, 4.8), 4, 7.4, '#a7aea4', 'c', 6, (.5, -.3), says='ごみ')
    _bag(s, (8, 6.2, 9.4), 3.5, 7, '#b0a98e', 'd', 7, (-.8, .6))
    with s.turned(('y', 24, (13.4, 0, 3.4)), ('z', 0, (0, 0, 0))):
        s.box((11.4, 0, 1.4), (15.6, 3.6, 5), 'card', on={'side': lambda p: seam(p, 0, 1, p.w, 1, .5, .06), 'up': lambda p: (seam(p, 0, p.h / 2, p.w, p.h / 2), p.lift(-.02))})
        s.quad([(11.4, 3.6, 1.4), (10.2, 2.4, .4), (14.6, 2.4, .2), (15.6, 3.6, 1.4)], 'card', both=True)
    with s.turned(('y', 50, (2.6, 0, 3))): s.cyl('x', (.9, 3), .85, 1, 4.2, 'plastic:green', sides=6, name='bottle'); s.cyl('x', (.9, 3), .4, 4.2, 5.2, 'plastic:white', sides=6, name='neck')
    _tuft(s, 1.6, 13, 7, 7, 30, seed='tb1'); _tuft(s, 14.6, 14.4, 6, 6, 60, seed='tb2')
    k.prop('trash_bags', s, shape=[(1, 0, 1, 15, 9, 14)])


@makes('trash_cage')
def trash_cage(k):
    """The wire box a street puts its rubbish out in, against crows; its lid no longer shuts."""
    s = Thing('trash_cage', along='x')
    bar = 'zinc'
    # rails and mesh run on along the row; posts stand at its ends
    for y, z in ((1, 1.4), (1, 14.6), (11.4, 1.4), (14.4, 14.6)): s.box((0, y - .5, z - .5), (16, y + .5, z + .5), bar, skip=('east', 'west'))
    net = _mesh(4, 1)
    s.quad([(16, 11, 1.4), (16, 1.4, 1.4), (0, 1.4, 1.4), (0, 11, 1.4)], 'zinc', on=net, both=True)
    s.quad([(0, 14, 14.6), (0, 1.4, 14.6), (16, 1.4, 14.6), (16, 14, 14.6)], 'zinc', on=net, both=True)
    s.box((0, .6, 1.8), (16, 1.2, 14.2), 'browned', only=('up', 'down'), on={'up': lambda p: (vent(p, 0, 0, p.w, p.h, 4, 'x', .1), p.lay('#5a5038', p.patches(.3, 9, 'litter', edge=.1) * .6))})
    def end(x):
        for z in (1.4, 14.6): s.box((x - .6, 0, z - .6), (x + .6, 12.2 if z < 8 else 15.2, z + .6), bar)
        a, b = (1.4, 14.6) if x < 8 else (14.6, 1.4)
        ya, yb = (11.4, 14.4) if x < 8 else (14.4, 11.4)
        s.quad([(x, ya, a), (x, 1, a), (x, 1, b), (x, yb, b)], 'zinc', on=net, both=True)
        s.tube([(x, 11.4, 1.4), (x, 14.4, 14.6)], .5, bar, ends=False)
    with s.only(west=False): end(.6)
    with s.only(east=False): end(15.4)
    with s.turned(('x', 21, (8, 14.8, 14.4))):                          # the lid
        for z in (1.4, 14.2): s.box((.3, 14.6, z - .45), (15.7, 15.5, z + .45), bar)
        for x in (.75, 15.25): s.box((x - .45, 14.6, 1.85), (x + .45, 15.5, 13.75), bar)
        s.quad([(.75, 15, 1.4), (.75, 15, 14.2), (15.25, 15, 14.2), (15.25, 15, 1.4)], 'zinc', on=_mesh(4, 1, torn=.12), both=True)
        s.box((6.4, 14.5, .6), (9.6, 15.3, 1), 'browned')
    with s.only(west=False): s.box((3.6, 5.4, .7), (12.4, 10, 1.1), 'enamel:cream', detail=2, on={'north': lambda p: (text(p, 'ごみ', p.w / 2, 1, 11, 'green', anchor='middle', worn=.05),
                                                                                            [p.lay('#5a5a50', p.box(4, y, p.w - 4 - y % 4, y + .9, .2) * .75) for y in (13, 15.4)], weep(p, (4, 30), 0, (8, 16), (1.4, 3)))})
    with s.only(every=('x', 2, 0)):
        _bag(s, (5, 1.3, 8.2), 3.7, 7.6, '#a9aea2', 'e', 6)
        _bag(s, (11, 1.3, 9.4), 3.5, 6.4, '#8f9a8f', 'f', 6)
    with s.only(every=('x', 2, 1)):
        _bag(s, (10.6, 1.3, 9), 4, 8.4, '#3f464b', 'g', 7, (-.6, 0))
        with s.turned(('y', 20, (4, 0, 7))): s.box((1.8, 1.3, 4.6), (6.2, 5.4, 9.8), 'card', on={'up': lambda p: (seam(p, p.w / 2, 0, p.w / 2, p.h), p.lay('#8f8468', p.box(p.w / 2 - 1.6, 0, p.w / 2 + 1.6, p.h, .3) * .5)), 'side': lambda p: weep(p, (3,), 0, (3, 6), (2, 4), '#5a4a34', .4)})
    with s.only(every=('x', 2)): _tuft(s, 3, 15.4, 9, 8, 8, seed='tc')
    k.prop('trash_cage', s, shape=[(0, 0, 1, 16, 15, 15)])
    k.show('trash_cage three', *[('trash_cage[facing=north]', x, 0, 0) for x in range(3)])


@makes('planter')
def planter(k):
    """A concrete trough by the pavement; the shrub in it died, the weeds did not."""
    s = Thing('planter', along='x')
    s.box((0, 0, 3.6), (16, 1, 12.4), 'concrete', skip=('east', 'west'))
    def wash(v):
        """Washed concrete: gravel showing faintly, dark where it drains, moss from the foot; every other trough ends in a joint."""
        def on(p):
            p.lift((p.cloud(2.4, 'gravel', octaves=2) - .5) * .055)
            p.lay('#8d8778', p.patches(.4, 20, 'warm', edge=.6) * .3)
            weep(p, {0: (4, 21), 1: (12, 28), 2: (8, 17)}.get(v, (9,)), 0, (7, 15), (1.4, 4), '#3f4238', .4)
            p.lay(MOSS, step(p.y / p.h * .8 + p.cloud(7, 'moss', octaves=4) * .5, .98, 1.06) * .85, .15 + .4 * p.cloud(4, 'moss tone', octaves=2))
            if v == 0: seam(p, .4, 0, .4, p.h, .9, .2)
            if v == 2:
                c = p.crack(p.w * .42, 0, 17, 78, width=.8, wander=.3)
                p.lift(-c * .2); p.lay(RUST, p.shift(c, 0, 1) * .3, .5)
        return on
    s.box((0, 1, 3), (16, 8.4, 13), 'concrete', only=('down',))
    for v in range(3):
        with s.only(every=('x', 3, v)):
            s.quad([(16, 8.4, 3), (16, 1, 3), (0, 1, 3), (0, 8.4, 3)], 'concrete', on=wash(v)); s.quad([(0, 8.4, 13), (0, 1, 13), (16, 1, 13), (16, 8.4, 13)], 'concrete', on=wash((v + 1) % 3))
            if v < 2: s.box((0, 8.4, 2.6), (16, 10, 4.2), 'concrete', skip=('east', 'west'))
            else:                                                       # a piece knocked out of the rim, its iron showing
                s.box((0, 8.4, 2.6), (5.2, 10, 4.2), 'concrete', skip=('west',)); s.box((9.6, 8.4, 2.6), (16, 10, 4.2), 'concrete', skip=('east',))
                s.box((5.2, 8.4, 2.9), (7.6, 9, 4.2), 'concrete', skip=('west',), on={'up': lambda p: p.lift(.05)}); s.quad([(9.6, 9.5, 4.2), (9.6, 8.4, 2.7), (7.6, 8.4, 2.9), (7.6, 9, 4.2)], 'concrete')
                s.tube([(5, 9.3, 3.4), (7.4, 9.5, 3.2), (9.8, 9.3, 3.4)], .2, 'browned', sides=3, ends=False)
    s.box((0, 8.4, 11.8), (16, 10, 13.4), 'concrete', skip=('east', 'west'))
    s.box((0, 8.5, 4.2), (16, 8.9, 11.8), 'soil', only=('up',), on=lambda p: p.lay(MOSS, p.patches(.25, 9, 'green', edge=.15) * .7, .3))
    for side, x0, x1 in (('west', 0, 1.6), ('east', 14.4, 16)):
        with s.only(**{side: False}):
            s.box((x0, 8.4, 4.2), (x1, 10, 11.8), 'concrete', skip=('north', 'south'))
            x = x0 if side == 'west' else x1
            a, b = (3, 13) if side == 'west' else (13, 3)
            s.quad([(x, 8.4, a), (x, 1, a), (x, 1, b), (x, 8.4, b)], 'concrete', on=wash(3))
            a, b = (2.6, 4.2) if side == 'west' else (4.2, 2.6)
            for a, b in ((a, b), (a + 9.2, b + 9.2)): s.quad([(x, 10, a), (x, 8.4, a), (x, 8.4, b), (x, 10, b)], 'concrete')
            a, b = (3.6, 12.4) if side == 'west' else (12.4, 3.6)
            s.quad([(x, 1, a), (x, 0, a), (x, 0, b), (x, 1, b)], 'concrete')
    def twigs(x, z, h, seed):                                           # a dead shrub: a stem, boughs, twigs on them
        g = np.random.default_rng(seed)
        for i in range(4):
            a, l = i * 1.57 + g.random() * .9, 2 + g.random() * 2
            mid, tip = (x + math.cos(a) * l * .55, 8.8 + h * (.4 + .1 * g.random()), z + math.sin(a) * l * .55), (x + math.cos(a + .4) * l * 1.2, 8.8 + h * (.75 + .3 * g.random()), z + math.sin(a + .4) * l * 1.2)
            s.tube([(x + math.cos(a) * .3, 8.7, z + math.sin(a) * .3), mid, tip], .24, 'wood', sides=3, ends=False)
            for b in (-1, 1):
                u = .35 + .3 * g.random()
                fork = tuple(m + (t - m) * u for m, t in zip(mid, tip))
                s.tube([fork, (fork[0] + math.cos(a + b * 1.1) * 2.2, fork[1] + 1.6 + 1.4 * g.random(), fork[2] + math.sin(a + b * 1.1) * 2.2)], .14, 'wood', sides=3, ends=False)
    with s.only(every=('x', 2, 0)):
        twigs(5, 8, 10, 3); _tuft(s, 11.5, 7.4, 11, 9, 25, 8.8, 'pl1', .4, 16)
    with s.only(every=('x', 2, 1)):
        _tuft(s, 4.6, 8.6, 9, 7, 65, 8.8, 'pl2', .3, 14); _tuft(s, 11, 8, 9, 11, 10, 8.8, 'pl3', .35, 14)
    with s.only(every=('x', 3, 1)): _ivy(s, (2, 10.05, 2.5), (12, 10.05, 2.5), 8, 'planter', 3)
    with s.only(every=('x', 3, 0)): _ivy(s, (15, 10.05, 13.5), (4, 10.05, 13.5), 9, 'planter2', 2)
    k.prop('planter', s, shape=[(0, 0, 3, 16, 10, 13)])
    k.show('planter four', *[('planter[facing=north]', x, 0, 0) for x in range(4)])


def _shell(s, x, line, mat, thick: float = .5, ons=()) -> None:
    """A moulded seat round x: {@code line} is its middle from the lip to the top as (z, y, half its width, how far its edges
    stand up); one skin in front, one behind, a rim between. {@code ons}: painters for the middle of each strip."""
    pts, n = [np.array(q[:2], float) for q in line], []
    for i in range(len(line)):
        t = pts[min(i + 1, len(line) - 1)] - pts[max(i - 1, 0)]
        n.append(np.array((-t[1], t[0])) / np.linalg.norm(t))           # (z, y): forward and up
    def at(i, dx, off): return x + dx, pts[i][1] + n[i][1] * off, pts[i][0] + n[i][0] * off
    for i in range(len(line) - 1):
        j, (w0, r0), (w1, r1) = i + 1, line[i][2:], line[i + 1][2:]
        on = ons[i] if i < len(ons) else None
        a, b = .95, .95
        s.quad([at(j, w1 - b, 0), at(i, w0 - a, 0), at(i, a - w0, 0), at(j, b - w1, 0)], mat, on=on)
        s.skin([at(j, w1, r1), at(i, w0, r0), at(i, w0 - a, 0), at(j, w1 - b, 0)], mat); s.skin([at(j, b - w1, 0), at(i, a - w0, 0), at(i, -w0, r0), at(j, -w1, r1)], mat)
        s.quad([at(j, -w1, -thick), at(i, -w0, -thick), at(i, w0, -thick), at(j, w1, -thick)], mat, on=lambda p: p.lift(-.04))
        s.skin([at(j, w1, -thick), at(i, w0, -thick), at(i, w0, r0), at(j, w1, r1)], mat); s.skin([at(j, -w1, r1), at(i, -w0, r0), at(i, -w0, -thick), at(j, -w1, -thick)], mat)
    e, w = len(line) - 1, line[-1][2]
    s.quad([at(e, -w, 0), at(e, -w, -thick), at(e, w, -thick), at(e, w, 0)], mat)
    s.quad([at(0, -line[0][2], -thick), at(0, -line[0][2], 0), at(0, line[0][2], 0), at(0, line[0][2], -thick)], mat)


@makes('bus_shelter_seat')
def bus_shelter_seat(k):
    """Moulded seats on a beam, two to a block, each its own colour gone pale; one in six has broken off and left its foot."""
    s = Thing('bus_shelter_seat', along='x')
    s.box((0, 5.2, 7.5), (16, 6.8, 9.3), 'zinc', skip=('east', 'west'), on={'side': lambda p: weep(p, (7, 23), 0, (2, 3), strength=.7)})
    def leg(x):
        s.box((x - .8, .7, 7.8), (x + .8, 5.2, 9), 'zinc', skip=('up', 'down'), on=lambda p: _rot(p, 4, 0, 0, 'leg', 5)); s.box((x - 1.3, 0, 4.4), (x + 1.3, .7, 12.4), 'browned', on={'up': lambda p: bolts(p, 1.3)})
    with s.only(west=False):
        leg(2.4); s.box((-.3, 5, 7.3), (0, 7, 9.5), 'plastic:dark')
    with s.only(east=False):
        leg(13.6); s.box((16, 5, 7.3), (16.3, 7, 9.5), 'plastic:dark')
    with s.only(west=True, east=True, every=('x', 2)): leg(8)
    line = ((3.2, 7.2, 3.1, 0), (3.3, 8.5, 3.45, .5), (9.4, 7.8, 3.5, 1.1), (11.2, 9, 3.45, 1.4), (12.4, 13.4, 3.3, .9), (13, 15.6, 2.9, .35), (13.1, 16.3, 1.9, 0))
    def seat(x, colour, story=None):
        def pan(p):
            p.lay('#4b463a', np.exp(-(((p.x - p.w / 2) / (p.w * .42)) ** 2 + ((p.y - p.h * .28) / (p.h * .32)) ** 2)) * .42 * (.5 + p.cloud(6, 'silt', x, colour, octaves=3)))        # what the rain left where it stands
            for u in (p.w / 2 - 2.2, p.w / 2 + 2.2): bolt(p, u, p.h * .52, .7, 'dark')
            if story == 'crack': p.lift(-p.crack(1, p.h * .7, 14, -24, width=.7, wander=.25) * .22)
            if story == 'leaves': leaves(p, .3, 'top', 5)
        def back(p):
            p.lay('#cdc8b6', step(p.cloud(9, 'bleached', x, octaves=3), .5, .95) * .28)
            if colour != IVORY: p.lay('#cdc8b6', np.clip(1 - p.y / p.h, 0, 1) * .16)
            weep(p, (3, p.w - 3), 0, (4, 9), (1, 2.4), '#4b463a', .35)
        def grip(p): p.lift(-p.box(p.w / 2 - 2.4, p.h * .2, p.w / 2 + 2.4, p.h * .52, .2) * .3)
        _shell(s, x, line, f'plastic:{colour}', ons=(None, pan, None, back, grip))
        s.box((x - 1.6, 6.8, 6.8), (x + 1.6, 7.6, 9.8), 'iron', skip=('up', 'down'))
    def stub(x):
        s.box((x - 1.6, 6.8, 6.8), (x + 1.6, 7.5, 9.8), 'browned', on={'up': lambda p: [bolt(p, u, p.h / 2, .8) for u in (1.6, p.w - 1.6)]}, skip=('down',))
        s.quad([(x - 2.4, 7.7, 7.2), (x - 2.7, 7.55, 9.6), (x + .8, 7.55, 9.1), (x + .2, 8, 7.4)], f'plastic:{BLUE}', both=True)
    BLUE, IVORY, ORANGE = '#566d76', '#9b9684', '#796456'
    with s.only(every=('x', 3, 0)): seat(4, BLUE); seat(12, IVORY, 'leaves')
    with s.only(every=('x', 3, 1)): seat(4, ORANGE, 'crack'); stub(12)
    with s.only(every=('x', 3, 2)): seat(4, IVORY, 'crack'); seat(12, BLUE)
    k.prop('bus_shelter_seat', s, shape=[(0, 0, 3, 16, 9, 12), (0, 9, 11, 16, 16, 14)])
    k.show('bus_shelter_seat three', *[('bus_shelter_seat[facing=north]', x, 0, 0) for x in range(3)])


@makes('bicycle')
def bicycle(k):
    """A shopping bicycle on its stand, rusted through, ivy in the back wheel."""
    s = Thing('bicycle')
    front, back, hub, r = (6.4, 5.5, 8), (24.4, 5.5, 8), 5.5, 5
    frame_, bare = 'paint:#604338', 'browned'
    def spokes(seed):
        def on(p):
            c = p.w / 2
            d = np.hypot(p.x - c, p.y - c)
            rg = p.rng('spokes', seed)
            sp = p.draw(lambda q, at: [q.line([at(c, c), at(c + math.cos(a) * c, c + math.sin(a) * c)], fill=255, width=3) for i, a in enumerate(np.arange(14) * .4488 + .2) if rg.random() > .16])
            rim = step(np.abs(d - c * .93), 1.2, .9)
            p.lift(rim * .06)
            p.cut(1 - np.maximum(rim, np.maximum(sp * (d < c * .93), step(d, 2.4, 2))))
        return on
    for name, (x, y, z) in (('front', front), ('back', back)):
        turn = 24 if name == 'front' else 0                             # the bars fell to one side
        with s.turned(('y', turn, (8.8, 0, 8))):
            _ring(s, 'z', (x, y, z), r, .6, 'rubber', 12, 3)
            s.quad([(x - r, y + r, z), (x - r, y - r, z), (x + r, y - r, z), (x + r, y + r, z)], 'zinc', on=spokes(name), both=True, detail=1.6)
            s.cyl('z', (x, y), .7, z - 1.3, z + 1.3, bare, sides=6, name='axle')
            guard = [(x + (r + 1.1) * math.cos(a), y + (r + 1.1) * math.sin(a)) for a in np.radians(np.arange(20, 171, 30) if name == 'front' else np.arange(-10, 171, 30))]
            for (xa, ya), (xb, yb) in zip(guard, guard[1:]): s.quad([(xa, ya, z - .9), (xa, ya, z + .9), (xb, yb, z + .9), (xb, yb, z - .9)], frame_, both=True)
            if name == 'front':
                for d in (-1.2, 1.2): s.tube([(x, y, z + d), (x + 2.2, 13, z + d * .8)], .35, bare, sides=3, ends=False)
                s.tube([(x + 2, 12.6, z), (x + 3.2, 17.4, z)], .6, bare, sides=3, ends=False)
                s.tube([(x + 3.2, 17.4, z), (x + 4.6, 18.3, z - 4.4), (x + 8.4, 18, z - 5)], .4, 'chrome', sides=3)
                s.tube([(x + 3.2, 17.4, z), (x + 4.6, 18.3, z + 4.4), (x + 8.4, 18, z + 5)], .4, 'chrome', sides=3)
                for d in (-5, 5): s.tube([(x + 7, 18.1, z + d), (x + 10, 17.9, z + d * 1.02)], .62, 'plastic:dark')
                s.cyl('x', (14.4, z), 1, x - .6, x + 1.6, 'chrome', sides=6, r2=.7, name='lamp')
                # the basket, dented
                q = lambda p: _mesh(3.2, 1)(p)
                x0, x1, y0, y1, a, b = x - 4.4, x + 1.8, 13.4, 18.6, 3.4, 2.4
                pts = {(i, j, l): ((x0 - .8 * l if i == 0 else x1), (y0, y1)[l] - (.9 if (i, j, l) == (0, 0, 1) else 0), z + (-1 if j == 0 else 1) * (b, a)[l]) for i in (0, 1) for j in (0, 1) for l in (0, 1)}
                for (i, j), (m, n) in (((0, 0), (0, 1)), ((0, 1), (1, 1)), ((1, 1), (1, 0)), ((1, 0), (0, 0))):
                    s.quad([pts[i, j, 1], pts[i, j, 0], pts[m, n, 0], pts[m, n, 1]], 'zinc', on=q, both=True)
                s.quad([pts[0, 0, 0], pts[0, 1, 0], pts[1, 1, 0], pts[1, 0, 0]], 'zinc', on=q, both=True)
                for (i, j), (m, n) in (((0, 0), (0, 1)), ((0, 1), (1, 1)), ((1, 1), (1, 0)), ((1, 0), (0, 0))): s.tube([pts[i, j, 1], pts[m, n, 1]], .3, 'zinc', ends=False, sides=3)
    head, crank, seat = (9.8, 13, 8), (15.4, 5, 8), (18.6, 13, 8)
    s.tube([head, (11.4, 9, 8), crank], .65, frame_, sides=3, ends=False)           # a low step-through frame
    s.tube([(9.6, 11.4, 8), (12.2, 7.6, 8), (16.6, 7.8, 8)], .5, frame_, sides=3, ends=False)
    s.tube([crank, seat, (18.9, 14.4, 8)], .6, frame_, sides=3, ends=False)
    for d in (-1, 1):
        s.tube([(back[0], back[1], 8 + d * 1.2), (15.6, 5, 8 + d * .8)], .35, frame_, sides=3, ends=False)
        s.tube([(back[0], back[1], 8 + d * 1.2), (18.4, 12.4, 8 + d * .5)], .35, frame_, sides=3, ends=False)
        s.tube([(back[0], back[1], 8 + d * 1.5), (back[0] + 1.4, 12, 8 + d * 1.6)], .28, bare, sides=3, ends=False)
    s.box((14, 4, 6.1), (24.6, 6.4, 6.7), frame_, on={'north': lambda p: (panel(p, 1, 1, p.w - 1, p.h - 1, None, .06), weep(p, (4, 13), 0, (2, 4)))})      # chain guard
    with s.turned(('z', 28, crank)):
        s.box((15, 1.4, 5.2), (15.8, 5.4, 5.9), 'zinc'); s.box((15, 4.6, 9.6), (15.8, 8.6, 10.3), 'zinc')
        s.box((14.5, 1, 3), (16.3, 1.6, 5.3), 'plastic:dark'); s.box((14.5, 8.3, 10.3), (16.3, 8.9, 12.6), 'plastic:dark')
    # saddle, carrier, stand
    hide, y0, y1 = 'vinyl:#4e4038', 14.7, 15.8
    top = [(21.8, 6.3), (19, 6), (17, 7.1), (14.8, 7.4)]                # the saddle's edge, from its tail to its nose
    for (xa, za), (xb, zb) in zip(top, top[1:]):
        lift = lambda x: .35 if x > 21 else .3 if x < 16 else 0         # it sags in the middle
        a, b = y1 + lift(xa), y1 + lift(xb)
        s.quad([(xb, b, zb), (xb, b, 16 - zb), (xa, a, 16 - za), (xa, a, za)], hide, on=(lambda p: (p.lift(.03), scratch(p, 2, 3, 5, 5, '#a08c68'))) if xa == 21.8 else None)
        s.quad([(xa, a, za), (xa, y0, za + .3), (xb, y0, zb + .3), (xb, b, zb)], hide); s.quad([(xb, b, 16 - zb), (xb, y0, 15.7 - zb), (xa, y0, 15.7 - za), (xa, a, 16 - za)], hide)
        s.quad([(xa, y0, za + .3), (xa, y0, 15.7 - za), (xb, y0, 15.7 - zb), (xb, y0, zb + .3)], hide)
    s.quad([(21.8, y1 + .35, 9.7), (21.8, y0, 9.4), (21.8, y0, 6.6), (21.8, y1 + .35, 6.3)], hide); s.quad([(14.8, y1 + .3, 7.4), (14.8, y0, 7.7), (14.8, y0, 8.3), (14.8, y1 + .3, 8.6)], hide)
    for d in (-1, 1): s.tube([(20.8, y0, 8 + d), (20.6, 13.4, 8 + d), (18.8, 13.6, 8 + d * .4)], .32, bare, sides=3, ends=False)      # its springs
    s.box((21.2, 11.8, 6), (30, 12.4, 10), 'zinc', only=('north', 'south', 'east', 'west'))
    s.quad([(21.2, 12.4, 6), (21.2, 12.4, 10), (30, 12.4, 10), (30, 12.4, 6)], 'zinc', on=_mesh(4, 1.3), both=True)
    for d in (-1, 1): s.tube([(back[0], back[1], 8 + d * 1.7), (back[0] + 1, .3, 8 + d * 3.4)], .4, bare, sides=3, ends=False)
    s.box((29.6, 9.4, 7.3), (30.4, 10.8, 8.7), 'plastic:red')
    s.quad([(20.6, 10.6, 8.75), (20.6, .2, 9.4), (29.4, .2, 9.4), (29.4, 9.4, 8.75)], 'grass', on=_hanging('bike', 3, 1.5), both=True)
    _tuft(s, 24, 10.4, 11, 8, 12, seed='bk1'); _tuft(s, 7, 6, 10, 7, 50, seed='bk2')
    k.big('bicycle', (2, 1, 1), s, shape=[(1, 0, 5, 31, 15, 11)])
