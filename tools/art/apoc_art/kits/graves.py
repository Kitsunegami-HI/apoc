"""A family's graves on a rise by the fields: stones on two steps, their letters worn to strokes, wooden posts that stand for a stone until
there is one, and the lilies people set round them. Nobody's name is on any of them.
"""
from __future__ import annotations

import math

import numpy as np

from ..surface import Paint, Tone, seed_of, step
from . import makes
from .nature import BUSH, FERN, GRASS, STRAW, Growth, Thin, icon, sheet, shoot, tuft, upright
from .sacred import STONE, Carved, grain, grass, hewn, moss, ring, shag, sprig
from .things import WARE, blue_and_white, coat, hollow, leaves

ANCESTORS = '先祖代々'                                                     # "all of ours before us": what stands on a family's stone that bears no name
LILY = Tone('#4d211c', '#6d2e27', '#8c3c32', '#9c4a3f', '#ab5a4c', '#bd7261', of='leaf')
LILY_OLD = Tone('#5a3f36', '#785749', '#946f5e', '#aa8a77', of='leaf')
LILY_STEM = Tone('#38402a', '#4c5637', '#626d47', '#7c855e', of='leaf')
POST = Tone('#514b40', '#6d6657', '#8a8271', '#a39b88', '#b8b09d', '#c8c1af', of='wood')     # planed cedar, silvered by the rain
BRUSHED = '#2f2c27'


# --- The stones ----------------------------------------------------------------------------------------------------------------


def _glyph(ch: str) -> np.ndarray:
    from PIL import Image
    from ..marks import glyph
    return np.asarray(glyph(ch).resize((64, 64), Image.LANCZOS), float) / 255


def cut(p: Paint, words: str, top: float, size: float, left: float = 0) -> np.ndarray:
    """Where letters lie that were cut one under another into a face that looks north: from {@code top} down, {@code size} high each, in sixteenths.
    {@code left}: how much the years have left of them, 1 all."""
    if p.n_[2] > -.7:
        return np.zeros_like(p.x)
    out = np.zeros_like(p.x)
    for i, ch in enumerate(words):
        u, v = (8 - p.at[..., 0]) / size + .5, (top - i * size * 1.04 - p.at[..., 1]) / size
        a = _glyph(ch)
        out = np.maximum(out, np.where((u > 0) & (u < 1) & (v > 0) & (v < 1), a[np.clip((v * 64).astype(int), 0, 63), np.clip((u * 64).astype(int), 0, 63)], 0))
    if left < 1:
        out = out * step(p.f((1.6, 2.2, 1.6), 'gone', words, octaves=2), .98 - left * .75, 1.1 - left * .75)
    return out


def lettered(stone, words: str, top: float, size: float, left: float, deep: float = .22):
    """The stone's own painter, and letters cut into its front."""
    def on(p):
        stone(p)
        m = cut(p, words, top, size, left)
        if m.any():
            p.lift(-m * deep).raise_(-m * .5)
            p.lift(np.clip(p.shift(m, .7, .9) - m, 0, 1) * .06, flat=True)
    return on


def rinsed(key):
    """Granite that was scrubbed and rinsed: as pale as the day it was cut, nothing grows on it, and the water has not dried yet. Its back and
    its sides nobody has thought of."""
    old = hewn(.62, .46, key, foot=0, lichen=.6)

    def on(p: Paint):
        n = p.n_
        if n[2] > .5:
            old(p)
            return
        x, y, z = (p.at[..., i] for i in range(3))
        broad, mid = p.f(8, key, 'clean', octaves=2), p.f(2.6, key, 'mid', octaves=2)
        p.fill(STONE, np.clip(.7 + (broad - .5) * .12 + (mid - .5) * .1 + .05 * n[1], 0, 1))
        p.lift(p.rim * .05, flat=True)
        # Wet: it stands on what is level, and runs down the front in fingers from the top edge.
        run = p.f((1.5, 15, 1.5), key, 'run', octaves=2)
        wet = step(run, .5, .6) if n[1] < .6 else step(p.f(3, key, 'pool', octaves=2), .46, .54)
        p.lay('#70726a', wet * .62, of='damp')
        new = p.lab.copy()
        if abs(n[0]) > .5:                                              # of the sides only as far as a hand goes round the corner
            old(p)
            edge = 5.4 + (p.f(2.4, key, 'reach', octaves=3) - .5) * 3.2
            m = step(z, edge + .3, edge - .3)
            p.lab = p.lab * (1 - m[..., None]) + new * m[..., None]
    return on


def block_(s: Carved, r: float, y0: float, y1: float, stone, name: str, top: float = 0, foot: bool = False, crown: float = 0, fine: float = 1.0) -> None:
    """A squared stone, its upper edge taken off by {@code top}; {@code crown}: how much higher it swells to its middle."""
    q = lambda y, a: [(8 + x * (r - a), y, 8 + z * (r - a)) for x, z in ((1, 1), (-1, 1), (-1, -1), (1, -1))]
    rings = [q(y0, 0), q(y1 - top, 0)] + ([q(y1, top)] if top else []) + ([q(y1 + crown, r * .62)] if crown else [])
    s.loft(rings, 'hewn', stone, (foot, True), sharp=(1, .8), detail=fine, name=name)


def steps(s: Carved, stone, key) -> None:
    """What a stone stands on: a broad one in the ground, a smaller one on that."""
    block_(s, 7.0, -.6, 3.4, stone, 'base', .35)
    with s.turned(('y', 1.5, (8, 0, 8))): block_(s, 5.1, 3.3, 7.6, stone, 'step', .3)


def tubes(s: Carved, stone) -> None:
    """Two little stone tubes for flowers on the lower step."""
    for i, x in enumerate((3.9, 12.1)):
        s.loft([ring(x, y, 2.35, r, 6) for y, r in ((3.2, .85), (6.0, .95))], 'hewn', lambda p, x=x: (stone(p), p.n_[1] > .9 and p.lift(-step(np.hypot(p.at[..., 0] - x, p.at[..., 2] - 2.35), .6, .4) * .3)), (False, True), sharp=(0, .8), name=f'tube {i}')


def _grass_round(s: Carved, key, n: int = 3) -> None:
    for i, (x, z, a) in enumerate(((1.6, 4.0, 80), (13.9, 11.4, 65), (6.0, 14.6, -8), (14.2, 2.4, 30))[:n]):
        c, d = 3.4 * math.cos(math.radians(a)), 3.4 * math.sin(math.radians(a))
        sprig(s, (x - c, 0, z - d), (x + c, 0, z + d), 0, 5.6 - .7 * i, grass(17, (GRASS, FERN)[i % 2], .1), ('grass', key, i))


def _stone(kind: str) -> Carved:
    s = Carved(f'gravestone_{kind}')
    green = {'worn': .92, 'leaning': .84, 'broken': .98, 'tablets': .74, 'washed': .7}[kind]
    st = hewn(green, .37, kind, foot=5, lichen=.7)                      # the one that is washed is to stand out among them
    if kind != 'washed':
        steps(s, st, kind)
    if kind == 'worn':                                                  # the oldest: narrow, its top cut to a low point
        s.loft([[(8 + x * r, y, 8 + z * r) for x, z in ((1, 1), (-1, 1), (-1, -1), (1, -1))] for y, r in ((7.4, 3.05), (22.6, 3.05), (25.2, .5))], 'hewn', lettered(st, ANCESTORS, 21.6, 3.5, .3), (False, True),
               sharp=(1, .8), detail=2, name='shaft')
        sprig(s, (4.9, 7.6, 2.7), (11.1, 7.6, 2.7), 4.0, 1.0, shag(2.0, 'step', .4), 'shag')
        _grass_round(s, kind)
    elif kind == 'leaning':
        with s.turned(('z', 6.5, (11.4, 7.6, 8)), ('x', -4, (8, 7.6, 11)), ('y', -7, (8, 0, 8))):
            block_(s, 3.35, 7.2, 24.6, lettered(st, ANCESTORS, 23.2, 3.7, .42), 'shaft', .4, crown=.5, foot=True, fine=2)
        tubes(s, st)
        _grass_round(s, kind, 4)
    elif kind == 'broken':                                              # its upper half came down, and leans against the step it stood on
        y0, y1, y2, y3 = 15.6, 13.2, 14.4, 17.2
        r = 3.3
        low = [(8 + r, 7.4, 8 + r), (8 - r, 7.4, 8 + r), (8 - r, 7.4, 8 - r), (8 + r, 7.4, 8 - r)]
        s.loft([low, [(a, y, c) for (a, _, c), y in zip(low, (y0, y1, y2, y3))]], 'hewn', lettered(st, ANCESTORS[2:], 14.6, 3.6, .35), (False, True), sharp=(1, .5), detail=2, name='stump')
        with s.turned(('x', -62, (0, 0, 0)), ('y', 24, (0, 0, 0)), move=(4.2, 1.1, 4.6)):
            s.loft([[(x * r * .98, y, z * r * .98) for x, z in ((1, 1), (-1, 1), (-1, -1), (1, -1))] for y in (-1.8, 6.8)], 'hewn', st, (True, True), sharp=(1, .7), name='piece')
        sprig(s, (3.1, 7.6, 2.72), (12.9, 7.6, 2.72), 3.6, 1.0, shag(2.0, 'broken', .5), 'shag')
        _grass_round(s, kind, 3)
    elif kind == 'tablets':                                             # boards for the dead, set in a rack behind it at each festival
        block_(s, 3.3, 7.4, 23.6, lettered(st, ANCESTORS, 22.4, 3.6, .5), 'shaft', .4, crown=.5, fine=2)
        tubes(s, st)
        wood = lambda key: (lambda p: _board(p, key))
        for y in (9.6, 17.2):
            s.box((1.1, y, 13.5), (14.9, y + 1.0, 14.0), 'silvered', wood(('rail', y)))
            s.box((1.1, y, 15.0), (14.9, y + 1.0, 15.5), 'silvered', wood(('rail b', y)))
        for x in (.5, 14.5):
            s.box((x, -.4, 13.4), (x + 1.0, 18.8, 15.6), 'silvered', wood(('foot', x)))
        for i, (x, high, lean) in enumerate(((3.7, 28.8, -1.5), (6.6, 30.6, 1.0), (9.1, 26.2, -2.5), (12.2, 29.6, 3.5))):
            with s.turned(('z', lean, (x, 9, 14.5)), move=(0, 0, (-.18, .18)[i % 2])):
                w = .95                                                 # its head is notched twice on both sides and pointed: _tablet cuts it out
                mask = lambda p, x=x, i=i, high=high: _tablet(p, x, high, i)
                for z, look in ((14.28, (0, 0, -1)), (14.72, (0, 0, 1))):
                    s.face([(x - w, 0, z), (x + w, 0, z), (x + w, high, z), (x - w, high, z)], 'silvered', mask, toward=look, detail=2, name=f'tablet {i}')
                for a in (-w, w):
                    s.face([(x + a, 0, 14.28), (x + a, 0, 14.72), (x + a, high - 5.2, 14.72), (x + a, high - 5.2, 14.28)], 'silvered', wood(('edge', i, a)), toward=(a, 0, 0), name=f'edge {i}')
        _grass_round(s, kind, 1)
    else:                                                               # somebody has washed it
        new = rinsed('washed')
        def spilt(p):
            st(p)
            x, z = p.at[..., 0], p.at[..., 2]
            if p.n_[1] > .6: p.lay('#5b5d55', step(p.f(2.6, 'spilt', octaves=2) + .5 * step(np.hypot((x - 8) / 1.6, z - 2.2), 3.2, 1.0), .78, .86) * .7, of='damp')
        block_(s, 7.0, -.6, 3.4, spilt, 'base', .35)
        block_(s, 5.1, 3.3, 7.6, new, 'step', .3)
        block_(s, 3.35, 7.4, 24.8, lettered(new, ANCESTORS, 23.4, 3.75, 1, .3), 'shaft', .4, crown=.5, fine=2)
        tubes(s, new)
        # A sprig of green in each, a cup that is full, the ladle laid across the step
        for i, x in enumerate((3.9, 12.1)):
            for a in (20, 100):
                c, d = 2.6 * math.cos(math.radians(a + 40 * i)), 2.6 * math.sin(math.radians(a + 40 * i))
                sprig(s, (x - c, 5.8, 2.35 - d), (x + c, 5.8, 2.35 + d), 0, 6.4, _green, ('green', i, a))
        with s.turned(move=(2.0, 3.4, -4.2)):
            hollow(s, 6.4, 6.0, ((0, .8), (.5, .8), (2.1, 1.2)), 'glazed ware', blue_and_white('cup', 6.4, 6), coat(WARE, 'in', .4, .1), 1.4)
            s.face(ring(6.4, 1.75, 6.0, 1.12, 8), 'glazed ware', lambda p: (p.fill('#8b979a'), p.lay('#b9c1c0', step(p.f(1.2, 'sky', octaves=1), .5, .62) * .8), p.be('glass', 1)), toward=(0, 1, 0), keep=True, name='water')
        with s.turned(('y', -8, (8, 0, 1.6))):
            s.tube([(9.9, 3.75, 1.35), (15.2, 3.7, .9)], .22, 'silvered', sides=4)
        with s.turned(('y', 14, (0, 0, 0)), move=(10.4, 3.4, 1.5)):
            cane = lambda p: coat(Tone('#6b6248', '#87805f', '#a19a78', '#b8b192', of='wood'), 'ladle', .5, .2, 0)(p)
            hollow(s, 0, 0, ((0, .95), (1.7, 1.0)), 'turned wood', cane, lambda p: (cane(p), p.lift(-.12)), 1.3, name='ladle')
        _grass_round(s, kind, 2)
    return s


def _green(g: Growth, r) -> None:
    """A few twigs of an evergreen, as one brings them to a grave: they were cut not long ago."""
    for i, a in enumerate((-.34, .02, .3)):
        x = g.w * .5
        shoot(g, r, [(x + a * 2, g.h), (x + a * g.w * .5, g.h * .55), (x + a * g.w * .95, g.h * (.1 + .16 * abs(a)))], size=(3.4, 2.4), t=(.3, .58), tn=BUSH, kind='oval', every=1.5)


def _board(p: Paint, key) -> None:
    grain(p, 1 if abs(p.n_[1]) < .9 else 0, key, POST, .42, .8)
    moss(p, p.f(2.8, key, 'moss', octaves=3) * .6 + .34 * step(p.at[..., 1], 6, .5) + .2 * max(0, p.n_[1]), .84, key)


def _tablet(p: Paint, x: float, high: float, i: int) -> None:
    grain(p, 1, ('tablet', i), POST, .5 + .05 * (i % 3), .7)
    y, a = p.at[..., 1], np.abs(p.at[..., 0] - x)
    top = high - y
    notch = np.maximum(step(np.abs(top - 2.9), .5, .3), step(np.abs(top - 4.8), .5, .3)) * step(a, .5, .62)
    point = step(a - top * .68, -.05, .08)
    if p.n_[2] < 0:                                                     # the brush went down in one breath; what it wrote has run
        m = np.zeros_like(y)
        q = np.random.default_rng(seed_of('tablet', i))
        for k in range(9):
            b = high - 6.6 - 1.75 * k
            m = np.maximum(m, step(np.abs(y - b - (p.at[..., 0] - x) * q.uniform(-.4, .4)), .2, .1) * step(a, .62, .5))
            m = np.maximum(m, step(np.abs(p.at[..., 0] - x - q.uniform(-.3, .3)), .17, .08) * step(np.abs(y - b + .2), .75, .55))
        p.lay(BRUSHED, m * step(p.f((1, 5, 1), 'ran', i, octaves=2), .36, .6) * .75, of='char')
    p.lay('#4c4a3a', step(y, 7, 1) * .4)
    p.cut(np.maximum(notch, point))


@makes('gravestone')
def gravestone(k):
    """A family's stone on two steps, as high as one's chest: worn; leaning; its upper half down; with boards for the dead behind it; and one somebody has washed."""
    looks = {f'kind={n}': _stone(n) for n in ('worn', 'leaning', 'broken', 'tablets', 'washed')}
    body = lambda high: [(1, 0, 1, 15, 3, 15), (3, 3, 3, 13, 8, 13), (5, 8, 5, 11, high, 11)]
    k.big('gravestone', (1, 2, 1), None, states=looks, shape={'': body(25), 'kind=broken': body(15), 'kind=tablets': [*body(24), (1, 8, 13, 15, 27, 16)]})


# --- The posts -----------------------------------------------------------------------------------------------------------------


def _post(kind: str) -> Carved:
    s = Carved(f'grave_post_{kind}')
    high, r = {'tall': (22.4, 1.55), 'short': (15.0, 1.3), 'blank': (21.6, 1.5)}[kind]
    lean = {'tall': (1.2, -1), 'short': (-4.2, 2), 'blank': (.6, 1)}[kind]

    def wood(p):
        y = p.at[..., 1]
        grain(p, 1, kind, POST, .58, .8)
        if p.n_[2] < -.7 and kind != 'blank':                           # written down its front with a brush; the rain has had it since
            q = np.random.default_rng(seed_of('written', kind))
            x, m = 8 - p.at[..., 0], np.zeros_like(y)
            for i in range(int((high - 6) / 2.3)):
                b = high - 4.4 - 2.3 * i
                for _ in range(2 + int(q.integers(0, 2))):
                    c, slant = b + q.uniform(-.65, .65), q.uniform(-.35, .1)
                    m = np.maximum(m, step(np.abs(y - c - slant * x), .2, .1) * step(np.abs(x - q.uniform(-.12, .12)), q.uniform(.75, 1.0), .6))
                m = np.maximum(m, step(np.abs(x - q.uniform(-.3, .3) - .06 * (y - b)), .19, .09) * step(np.abs(y - b), 1.0, .8))
            p.lay(BRUSHED, m * step(p.f((1.2, 6, 1.2), 'ran', kind, octaves=2), .3, .56) * .85, of='char')
            p.lay('#5b564a', p.shift(m, 0, 1.6) * step(p.f((.9, 9, .9), 'drip', octaves=2), .5, .7) * .4)
        p.lay('#4a4739', step(y, 5.4 + (p.f(1.6, 'damp', octaves=2) - .5) * 3, 1.5) * .55)
        moss(p, p.f(2.2, kind, 'moss', octaves=3) * .6 + .4 * step(y, 4.6, .4) + .22 * max(0, p.n_[1]), .84, kind)
    with s.turned(('z', lean[0], (8, 0, 8)), ('x', lean[1], (8, 0, 8)), ('y', lean[0] * 2, (8, 0, 8))):
        q = lambda y, a: [(8 + x * a, y, 8 + z * a) for x, z in ((1, 1), (-1, 1), (-1, -1), (1, -1))]
        s.loft([q(-.6, r), q(high - 1.9, r), q(high, .12)], 'silvered', wood, (False, True), sharp=(1, .9), detail=2, name='post')
    # Field stones round its foot, so that it stands
    g = np.random.default_rng(seed_of('foot', kind))
    st = hewn(.75, .46, ('foot', kind), foot=3)
    for i in range(5):
        a, d, w, h = 1.257 * i + g.uniform(-.25, .25), g.uniform(2.9, 3.6), g.uniform(1.1, 1.7), g.uniform(1.0, 1.7)
        with s.turned(('y', float(g.uniform(0, 90)), (0, 0, 0)), move=(8 + d * math.cos(a), -.4, 8 + d * math.sin(a))):
            s.loft([ring(0, 0, 0, w, 6, dent=.14, key=(kind, i)), ring(0, h * .7, 0, w * .92, 6, dent=.14, key=(kind, i)), ring(0, h, 0, w * .5, 6, dent=.14, key=(kind, i))], 'hewn', st, (False, True), sharp=(.5, .6), name=f'stone {i}')
    sprig(s, (4.6, 0, 11.4), (11.6, 0, 12.2), 0, 4.6, grass(16, GRASS, .15), 'grass')
    leaves(s, (4.2, 5.2, 40, .12), (12.4, 6.4, 100, .14))
    return s


@makes('grave_post')
def grave_post(k):
    """A squared post with a point, written on with a brush in strokes nobody can read: tall; a shorter one; one that nobody has written on yet."""
    k.states('grave_post', {f'kind={n}': _post(n) for n in ('tall', 'short', 'blank')}, shape=[])


# --- The lilies ----------------------------------------------------------------------------------------------------------------


def _head(g: Growth, r, x: float, y: float, size: float, tn: Tone, wide: float = 1.0) -> None:
    """One head from the side: flowers in a ring, each of narrow petals that roll back on themselves, and threads twice as long that rise in a bow."""
    for i in range(13):                                                 # the threads, behind and over all
        a = math.radians(-172 + 164 * (i + .5) / 13 + r.normal(0, 4))
        c, d = math.cos(a), math.sin(a)
        q = [(x + c * size * f * wide * 1.12, y + d * size * f * 1.02 - size * .34 * math.sin(math.pi * f) * (1 - abs(d) * .4) + size * .3 * f ** 3) for f in (.2, .5, .8, 1)]
        g.stalk(q, .34, tn, .56 + .2 * r.random())
        g.dot(*q[-1], .34, tn, .3)
    for i in range(22):
        a = math.radians(-196 + 212 * (i + .5) / 22 + r.normal(0, 6))
        c, d = math.cos(a), math.sin(a)
        long = size * r.uniform(.56, .76)
        out = (x + c * long * wide, y + d * long * .86)
        tip = (out[0] + c * size * .1 - d * size * .05, out[1] + size * r.uniform(.12, .26) - .1 * d * size)      # rolled back
        t = .22 + .3 * (.5 - .5 * d) + r.normal(0, .09)
        g.poly([(x - d * .5, y + c * .5), (x + d * .5, y - c * .5), (out[0] + d * .62, out[1] - c * .62), (out[0] - d * .62, out[1] + c * .62)], g.colour(tn, t - .1))
        g.poly([(out[0] + d * .62, out[1] - c * .62), (out[0] - d * .62, out[1] + c * .62), tip], g.colour(tn, t + .14))
    g.dot(x, y + .3, size * .16, tn, .2)


def _above(g: Growth, r, tn: Tone) -> None:
    """The same head from over it: a wheel of flowers."""
    x, y, size = g.w / 2, g.h / 2, g.w / 2 - .4
    for i in range(18):
        a = 2 * math.pi * (i + r.uniform(-.2, .2)) / 18
        g.stalk([(x, y), (x + math.cos(a) * size, y + math.sin(a) * size)], .34, tn, .6)
    for i in range(24):
        a = 2 * math.pi * (i + r.uniform(-.25, .25)) / 24
        c, d, long = math.cos(a), math.sin(a), size * r.uniform(.55, .82)
        g.poly([(x - d * .4, y + c * .4), (x + d * .4, y - c * .4), (x + c * long + d * .6, y + d * long - c * .6), (x + c * long - d * .6, y + d * long + c * .6)], g.colour(tn, .32 + .24 * r.random()))
    g.dot(x, y, size * .2, tn, .22)


LILIES = (                                                              # where each stands, how high its head is and how large, how it is: in flower, faded, a bud
    ((5.2, 6.4, 10.6, 3.4, 'red'), (10.2, 5.0, 11.8, 3.3, 'red'), (8.6, 11.0, 9.2, 3.5, 'red')),
    ((4.2, 9.6, 11.2, 3.3, 'red'), (8.2, 4.4, 9.4, 3.4, 'red'), (11.8, 8.8, 12.2, 3.5, 'red'), (7.4, 12.2, 10.2, 3.0, 'red'), (12.0, 3.6, 8.4, 0, 'bud')),
    ((6.4, 8.6, 11.4, 3.6, 'red'), (11.2, 10.2, 9.4, 3.1, 'red')),
    ((4.6, 5.0, 9.6, 3.3, 'red'), (9.8, 7.2, 11.6, 3.5, 'red'), (6.4, 11.8, 10.8, 3.1, 'old'), (12.4, 11.6, 8.2, 0, 'bud')),
)


def _lily(n: int) -> Thin:
    s = Thin(f'spider_lily_{n}')
    r = np.random.default_rng(seed_of('spider_lily', n))
    for i, (x, z, high, size, how) in enumerate(LILIES[n]):
        tn = {'red': LILY, 'old': LILY_OLD, 'bud': LILY}[how]
        lean, turn = r.uniform(-1.1, 1.1, 2), r.uniform(0, 90)
        wide, top = (2 * size * 1.16 if size else 3.2), (high + size * 1.5 if size else high + 2.2)

        def fn(g, q, high=high, top=top, size=size, tn=tn, how=how, i=i):
            y = (top - high) * 2
            g.stalk([(g.w / 2 - .3, g.h), (g.w / 2 + .25, (g.h + y) / 2), (g.w / 2, y)], .85, LILY_STEM, .42)
            if how == 'bud':
                for a in (-24, 0, 26): g.leaf(g.w / 2, y + .4, -90 + a, 3.9, LILY, .5 + .004 * a, 'long', shade=0)
            else: _head(g, q, g.w / 2, y, size * 2 * .95, tn)
        for j, a in enumerate((turn, turn + 90)):
            q = upright(x, z, wide, 0, top, a)
            q = [(a_ + lean[0] * (b_ / top), b_, c_ + lean[1] * (b_ / top)) for a_, b_, c_ in q]
            sheet(s, q, fn, 'stem', i, j, both=True)
        if size:
            h, e = high + size * .28, size * .98
            cx, cz = x + lean[0] * h / top, z + lean[1] * h / top
            sheet(s, [(cx - e, h, cz - e), (cx - e, h, cz + e), (cx + e, h, cz + e), (cx + e, h, cz - e)], lambda g, q, tn=tn: _above(g, q, tn), 'head', i, both=True)
    # Old grass at their feet: they have no leaves of their own while they flower
    for i, a in enumerate((35, 125)):
        sheet(s, upright(8, 8, 13, 0, 4.4, a + 20 * n), lambda g, q: tuft(g, q, 15, STRAW if n % 2 else GRASS, .8, straw=.45, high=.95, foot=.4, low=.6), 'foot', i, both=True)
    return s


@makes('spider_lily')
def spider_lily(k):
    """Red spider lilies: bare stalks, each with one red head of thin petals rolled back and threads that stand out all round it."""
    looks = [_lily(n) for n in range(4)]
    for n, s in enumerate(looks): k.solid(f'spider_lily_{n}', s)
    k.shape('spider_lily', [])
    k.state('spider_lily', {f'variant={n}': f'spider_lily_{n}' for n in range(4)})

    def held(g, r):
        for x, y, size in ((g.w * .34, g.h * .34, 8.4), (g.w * .68, g.h * .24, 7.6)):
            g.stalk([(g.w * .5, g.h), (x, g.h * .66), (x, y)], 1.5, LILY_STEM, .46)
            _head(g, r, x, y, size, LILY)
    icon(k, 'spider_lily', held)
    for n in range(4): k.show(f'spider_lily {n}', (f'spider_lily[facing=north,variant={n}]', 0, 0, 0))
