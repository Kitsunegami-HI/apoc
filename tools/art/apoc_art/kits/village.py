"""House and yard of the mountain villages: what people built there of wood, straw and stone, and what thirty years have made of it."""
from __future__ import annotations

import math
import re

import numpy as np

from .. import materials
from ..solid import Mat
from ..surface import SS, Paint, Tone, seed_of, step
from . import makes
from .forest import MOSSY, Grown, even, share
from .nature import Growth

BOARD = Tone('#2e2923', '#453e35', '#5f564a', '#7a7061', '#958a79', '#aca18e', of='wood')                    # wood that has lain in the rain: grey, a little brown left in it
POLE = Tone('#2a241e', '#3f372e', '#574c40', '#706354', '#897b69', of='wood')
BEARD = Tone('#2b301d', '#3f472a', '#575f3f', '#6f7756', '#878e6b', of='moss')


def planed(tn: Tone, key: str, across: bool = False, light: float = .5) -> Paint:
    """Old wood with its grain along the sheet's width ({@code across}: down it): long fibres that stand out, splits, darker where it stays wet."""
    p = Paint(3, 3, 'village', key)
    stretch = 11 if across else 1 / 11
    cell = lambda c: c if across else c * 11
    grain, fine = p.cloud(cell(1.8), 'grain', octaves=3, stretch=stretch) - .5, p.cloud(cell(1.2), 'fine', octaves=2, stretch=stretch) - .5
    p.fill(tn, np.clip(light + grain * .5 + fine * .16 + (p.cloud(34, 'broad', octaves=3) - .5) * .3, 0, 1))
    r = p.rng('splits')
    for i in range(16):
        c = p.crack(r.random() * p.w, r.random() * p.h, r.uniform(9, 30), (90 if across else 0) + r.normal(0, 2.4), i, width=r.uniform(.6, 1.0), wander=.04, fork=0)
        p.lift(-c * r.uniform(.1, .2))
    return p


for _n, _s in (('bridgeboard', lambda: planed(BOARD, 'board')), ('bridgebeam', lambda: planed(POLE, 'beam', light=.44)), ('bridgepost', lambda: planed(POLE, 'post', True, .56)), ('bridgerail', lambda: planed(BOARD, 'rail', light=.54))):
    materials.PLAIN.setdefault(_n, lambda s=_s: Mat(s, edge=.075, grime=.4, ao=.8, of='wood'))
materials.PLAIN.setdefault('bridgebeard', lambda: Mat(lambda: Paint(1, 1, 'village').fill('#4b5a3b'), edge=0, grime=0, ao=0, of='moss'))


def green(p: Paint, key, much: float, sides: float = .5) -> None:
    """Moss on what looks up: over a share {@code much} of it, more towards its ends, where nobody treads."""
    end = np.clip(np.abs(p.x / p.w * 2 - 1) ** 3, 0, 1)
    lies = even(p.cloud(9, 'moss', key, octaves=5, rough=.65)) + end * sides
    m, m2 = step(lies, 1 - much, 1 - much + .05), step(np.roll(lies, (4, 3), (0, 1)), 1 - much, 1 - much + .05)
    p.lift(-np.clip(m2 - m, 0, 1) * .1, flat=True)
    p.lay(MOSSY, m, np.clip(.5 + (p.cloud(2.6, 'pile', key, octaves=3) - .5) * .8, 0, 1), up=.6)


#: Of each look: which boards are gone, and which has broken through; of those the other has there and it has not, which board is another like it; on which side
#: and between which posts the rail has come down.
BRIDGES = {'variant=0': dict(gone=(12,), through=6, like={8: 9, 16: 15}, down=(1, 2)), 'variant=1': dict(gone=(8, 16), through=13, like={12: 11, 6: 7}, down=(-1, 0))}


def _footbridge(key: str, gone: tuple, through: int, like: dict, down: tuple) -> Grown:
    s = Grown(f'wooden_footbridge_{key[-1]}', dirt=.7, wear=1)
    r = np.random.default_rng(seed_of('wooden_footbridge'))
    high = lambda z: 2.6 + 13.4 * (1 - ((z - 56) / 56) ** 2)            # how high one walks
    slope = lambda z: -math.degrees(math.atan(-2 * 13.4 * (z - 56) / 56 ** 2))
    n, deep = 21, 112 / 21

    def across(at: float, x0: float, x1: float, up: float, thick: float, wide: float, m: str, on=None, yaw: float = 0, roll: float = 0, **kw) -> None:
        """A piece that lies along the arch at {@code at}, so far above it."""
        c = ((x0 + x1) / 2, high(at) + up, at)
        with s.turned(('z', roll, c), ('y', yaw, c), ('x', slope(at), c)):
            for only, detail in ((('north', 'south', 'west', 'east', 'up') if m == 'bridgeboard' else ('north', 'south', 'west', 'east'), 1), (('down',) if m == 'bridgeboard' else ('up', 'down'), .66)):       # from below one sees it from the brook, and in the dark
                s.box((x0, c[1] - thick, at - wide / 2), (x1, c[1], at + wide / 2), m, on, only=only, detail=detail, hollow=detail < 1, keep=detail < 1 and m == 'bridgebeam', **kw)     # one sees a beam's top between the boards
    # The beams, each hewn from one crooked trunk.
    cut = np.linspace(-3, 115, 8)
    for x in (9.5, 34.5):
        for j, (a, b) in enumerate(zip(cut, cut[1:])):
            at, long = (a + b) / 2, math.hypot(b - a, high(b) - high(a)) + 1.1
            sag = max(0, abs(at - 56) - 40) * .06
            w = .14 * (j % 2)                                           # one hewn a little stouter than the next, or their sides would lie in one plane
            across(at, x - w, x + 4 + w, -1.7 - sag, 4.6, long, 'bridgebeam', name=f'beam {x} {at}', loose=True)
    for z in (2.4, 109.6):                                              # what they lie on
        s.box((3, -1, z - 2.6), (45, 1.1, z + 2.6), 'bridgebeam', {'up': lambda p: green(p, 'sill', .5)}, skip=('down',), name=f'sill {z}')
    r_ = np.random.default_rng(seed_of('boards')).random(n)
    for i in range(n):
        at = deep * (i + .5)
        if i in gone: continue
        if i == through:                                                # broken: one end hangs into the hole
            tread = lambda p: green(p, 'through', .3)
            across(at, 5.6, 25.5, 0, 1.5, deep - .5, 'bridgeboard', {'up': tread}, .4, 0, loose=True, name='broken')
            across(at, 27, 41.4, -3.2, 1.5, deep - .7, 'bridgeboard', {'up': tread}, 5, 15, loose=True, name='broken b')
            continue
        own, of = np.random.default_rng(seed_of('board', i)), like.get(i, i)
        b = np.random.default_rng(seed_of('board is', of))
        x0, x1 = 6 + b.uniform(-1.4, .8), 42 + b.uniform(-.8, 1.4)
        across(at, x0, x1, own.uniform(-.16, .16), 1.5, deep - b.uniform(.3, .9), 'bridgeboard', {'up': lambda p, of=of: green(p, of, .16 + .3 * r_[of])}, own.normal(0, .8), own.normal(0, .5), loose=True, name=f'board {of}')
    # The rail.
    posts = (7, 31.5, 56, 80.5, 105)
    for x, side in ((4.4, -1), (43.6, 1)):
        tops = []
        for j, z in enumerate(posts):
            lean, tip = side * r.uniform(-1, 4), r.uniform(-2, 2.5)
            foot = high(z)
            c = (x, foot, z)
            with s.turned(('z', -lean, c), ('x', tip, c)):
                s.box((x - 1.4, foot - 6.4, z - 1.4), (x + 1.4, foot + 14.2 + r.uniform(-.4, .8), z + 1.4), 'bridgepost', {'up': lambda p: green(p, 'post', .7)}, name=f'post {x} {z}', loose=True)
            a, b = math.radians(-lean), math.radians(tip)
            tops.append(np.array((x + 12.4 * math.sin(math.radians(lean)), foot + 12.4 * math.cos(a) * math.cos(b), z + 12.4 * math.sin(b))))
        for low, thick in ((0, 1.25), (6.2, .85)):
            for j in range(4):
                p, q = (t - (0, low, 0) for t in tops[j:j + 2])
                if (side, j) == down:                                   # this length has come off its post and lies with its end on the boards
                    if low: continue
                    q = np.array((24 + side * 12.5, high(posts[j + 1] - 3.5) + 1.4, posts[j + 1] - 2.0))
                over = (q - p) / np.linalg.norm(q - p) * 1.1   # its ends are within the posts
                bow = (p + q) / 2 + (0, .5 if not low else .2, 0)
                first = len(s.patches)
                s.tube([p - over, bow, q + over], thick + .1 * (j % 2), 'bridgerail', sides=4 if low else 5)
                for m, pa in enumerate(s.patches[first:]): pa.name = f'rail {x} {low} {j} {m}'

    def beard(key, thick: float):
        """Moss that hangs from an edge in tufts, long ones and short ones."""
        def on(p: Paint) -> None:
            g = Growth(p, key)
            q = g.r
            for f in (0, 1):
                for i in range(round(g.w * .95 * thick)):
                    x = q.random() * g.w
                    long = g.h * np.clip(.2 + .8 * (.5 + .5 * math.sin(x * .31 + seed_of(key) % 9)) ** 1.5 * q.uniform(.5, 1.1), .1, .97)
                    g.blade(x, -.5, min(g.w - .4, max(.4, x + q.normal(0, .8))), long, 1.5, BEARD, .55 + .15 * f, .2 + .3 * f, .1)
            g.done()
        return on
    for x, out in ((5.4, -1), (42.6, 1)):
        for i, (z0, z1) in enumerate(((1, 19), (19, 37), (37, 55), (60, 77), (77, 94), (94, 111))):
            y0, y1, long = high(z0) - .9, high(z1) - .9, r.uniform(5, 9)
            t0, t1, b1, b0 = (x, y0, z0), (x, y1, z1), (x + out * .7, y1 - long, z1), (x + out * .7, y0 - long, z0)
            s.face([t0, b0, b1, t1], lambda p, c, on=beard((x, i), 1.0): on(p), n=[(out, 0, 0)] * 4, m='bridgebeard', both=True, detail=1.25, name=f'beard {x} {i}')
    s.high = high
    return s


@makes('wooden_footbridge')
def wooden_footbridge(k):
    """A footbridge over a brook, arched: two bent beams, boards across them, a rail on short posts. Moss has closed over what nobody treads on and hangs from the edges; a board or two are
    gone, another has broken through, and a length of the rail has come down. Two looks on one sheet: other boards, another length."""
    looks, shape = {key: _footbridge(key, **of) for key, of in BRIDGES.items()}, {}
    for s in looks.values():                                            # what lies in both alike is one picture
        for pa in s.patches: pa.name, pa.mark = re.sub(r' \(.*\)-\(.*\)', '', pa.name), tuple(round(float(np.linalg.norm(v)), 1) for v in (pa.u, pa.v))
    share(*looks.values())
    for key, s in looks.items():
        high, open_ = s.high, {round((i + .5) * 112 / 21 / 8 - .5) * 8 for i in BRIDGES[key]['gone']}
        walk = [(7, max(0, math.floor(high(z + 4) - 2)), z, 41, max(2, round(high(z + 4))), z + 8) for z in range(0, 112, 8) if z not in open_]
        rail = [(x, max(0, math.floor(high(z + 8)) - 2), z, x + 3, round(high(z + 8)) + 13, z + 16) for x in (3, 42) for z in range(0, 112, 16)]
        shape[key] = [(a, b, c, d, max(e, b + 2), f) for a, b, c, d, e, f in walk] + rail
    k.big('wooden_footbridge', (3, 3, 7), None, states=looks, shape=shape, texture='wooden_footbridge', hollow=True)
