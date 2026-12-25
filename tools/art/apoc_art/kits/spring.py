"""Hot springs: the ground they come up through, crusted with what the water leaves behind, the dark stones round a pool, and what somebody put down at its edge."""
from __future__ import annotations

import numpy as np
from PIL import Image

from ..surface import Paint, Tone, seed_of, step
from . import makes
from .medical import Solid
from .snow import SNOW
from .stone import gaps, pieces, worn
from .vehicles import rust

LAVA = Tone('#1d1f21', '#2c2f31', '#3e4243', '#525656', '#686b69', '#7f817c', of='stone')       # what the mountain is of: black, full of small holes
CRUST = Tone('#5f8583', '#7ea39d', '#9dbdb3', '#b7cec2', '#cfdccf', '#e3e6d9', of='stone')      # what the water lays down: milk with a breath of green in it
SULPHUR = Tone('#8d8553', '#a69d68', '#bdb584', '#d0caa4', of='stone')


def holes(p: Paint, much: float, key: str) -> None:
    """Lava was foam once."""
    for i, (count, size) in enumerate(((p.w * p.h / 300, (.5, 1.1)), (p.w * p.h / 900, (1.1, 2.2)))):
        m = p.spots(key, 'hole', i, count=round(count * much), size=size)
        p.lift(-m * .16, flat=True).raise_(-m * .8)
        p.lift(np.clip(p.shift(m, .7, .9) - m, 0, 1) * .05, flat=True)


@makes('spring_stone')
def spring_stone(k):
    """The floor of a hot spring: the water has laid its milk over the black rock in thin rims, one inside another, and comes up through small mouths that are yellow round their lips."""
    p = Paint(8, 8, 'spring_stone')
    h = p.cloud(40, 'basins', octaves=2) * .8 + p.cloud(14, 'basins', 'small', octaves=2) * .2
    p.fill(CRUST, np.clip(.60 + (p.cloud(6, 'soft', octaves=3) - .5) * .14 + (h - .5) * .8, 0, 1))
    rims = np.zeros_like(h)
    for at_ in np.arange(.26, .76, .07):                                # each rim a line of equal height, lit on one side
        line = step(np.abs(h - at_), .010, .003)
        rims = np.maximum(rims, line)
    p.lift(rims * .06, flat=True).raise_(rims * .3)
    p.lift(-np.clip(p.shift(rims, .8, 1.1) - rims, 0, 1) * .05, flat=True)
    bare = step(h, .30, .24)
    p.lay(LAVA, bare * .92, np.clip(.45 + (p.cloud(5, 'rock', octaves=3) - .5) * .5, 0, 1))
    # The mouths: sheets run on over eight blocks, so they must come round.
    r = np.random.default_rng(seed_of('spring_stone', 'mouths'))
    for i in range(17):
        x, y, q = r.random() * p.w, r.random() * p.h, r.uniform(.9, 2.3)
        dx, dy = np.abs(p.x - x), np.abs(p.y - y)
        d = np.hypot(np.minimum(dx, p.w - dx), np.minimum(dy, p.h - dy)) + (p.cloud(4, 'lip', i, octaves=2) - .5) * 1.6
        p.lay(SULPHUR, step(d, q * 3.2, q * 1.2) * .5, np.clip(.75 - d / (q * 6), 0, 1))
        p.lay('#2b3433', step(d, q + .3, q - .3), .5)
        p.lift(step(np.abs(d - q - .7), .8, .2) * .10, flat=True)
    side = Paint(8, 4, 'spring_stone', 'side')
    side.fill(LAVA, np.clip(.46 + (side.cloud(7, 'rock', octaves=4) - .5) * .5, 0, 1))
    holes(side, 1.2, 'side')
    runs = side.runs('milk', count=34, top=0, length=(8, 56), width=(2, 7))
    side.lay(CRUST, np.maximum(step(side.y, 5 + 4 * side.cloud(9, 'lip', octaves=2)[:1], 3), runs * .92), np.clip(.66 + (side.cloud(4, 'm', octaves=3) - .5) * .3, 0, 1), up=.4)
    k.cube('spring_stone', {'up': p, 'side': side}, {'up': (8, 8), 'side': (8, 4)})
    k.show('spring_stone', *[('spring_stone', x, 0, z) for x in range(4) for z in range(4)])


@makes('spring_rock')
def spring_rock(k):
    """The stones round a pool: black, wet, broken small, a pale line all along where the water stood, and nothing white on top: here the snow melts."""
    side = Paint(8, 8, 'spring_rock')
    edge, light, ridge, own = pieces(side, 'round', 30, 24, .3, 2.8, .7, 4, lean=.1, faces=4, steep=.7)
    side.fill(LAVA, np.clip(.40 + (own(1) - .5) * .16 + (light - .55) * .4, 0, 1))
    side.lift((side.cloud(6, 'grain', octaves=4) - .5) * .08, flat=True)
    holes(side, 1.5, 'side')
    worn(side, edge, .1, .13, 3)
    gaps(side, edge, 'round', .6, 1.8, .5, 14)
    side.lay(CRUST, step(side.cloud(14, 'crust', octaves=4), .74, .80) * .4, np.clip(.4 + (side.cloud(3, 'c', octaves=3) - .5) * .4, 0, 1))
    k.cube('spring_rock', side, (8, 8))
    k.show('spring_rock', *[('spring_rock', x, y, z) for x in range(4) for z in range(3) for y in range(2) if z + y < 3])


def vessel(s, x: float, z: float, r0: float, r1: float, y0: float, y1: float, mat: str, sides: int, on=None, thick: float = .5) -> None:
    """The wall of an open round thing, seen from outside and in, with a rim: {@code r0} wide at its foot, {@code r1} at its top; and its floor."""
    at_ = lambda i, r, y: (x + np.cos(2 * np.pi * i / sides) * r, y, z + np.sin(2 * np.pi * i / sides) * r)
    for i in range(sides):
        s.quad([at_(i + 1, r1, y1), at_(i + 1, r0, y0), at_(i, r0, y0), at_(i, r1, y1)], mat, on=on)
        s.quad([at_(i, r1 - thick, y1), at_(i, r0 - thick, y0 + .5), at_(i + 1, r0 - thick, y0 + .5), at_(i + 1, r1 - thick, y1)], mat, on=lambda p: (on(p) if on else None, p.lift(-.10 - .12 * p.y / p.h)))
        s.quad([at_(i, r1, y1), at_(i, r1 - thick, y1), at_(i + 1, r1 - thick, y1), at_(i + 1, r1, y1)], mat, on=lambda p: p.lift(.06))
    s.cyl('y', (x, z), r0 - .1, y0, y0 + .5, mat, sides=sides, caps=(True, True), cap=lambda p: p.lift(-.2))


def pail(s, x: float, z: float, r: float, high: float, water: bool) -> None:
    """Staves, two hoops."""
    vessel(s, x, z, r * .9, r, 0, high, 'timber_up:#8c7354', 12)
    for y in (1.4, high - 2.2): s.cyl('y', (x, z), r * (.9 + .1 * y / high) + .2, y, y + .8, 'rust_old', sides=12, caps=(False, False), hollow=True)
    if water: s.cyl('y', (x, z), r * .82, high - 1.9, high - 1.7, 'plastic:#8fb0a6', sides=12, caps=(False, True))


@makes('bath_bucket')
def bath_bucket(k):
    """Two pails by a pool: one stands, one lies as it was dropped."""
    s = Solid('bath_bucket', ground=False)
    pail(s, 5.4, 6.4, 3.8, 6.4, True)
    with s.turned(('z', 90, (0, 0, 0)), ('y', 28, (0, 0, 0)), move=(14.6, 3.2, 12.2)): pail(s, 0, 0, 3.1, 5.2, False)
    k.prop('bath_bucket', s, shape=[(1, 0, 2, 10, 7, 11)])


@makes('clothes_basket')
def clothes_basket(k):
    """Somebody's clothes, folded, in a basket of split bamboo; his boots beside it, side by side, their toes to the water. The snow has not lain on them long."""
    s = Solid('clothes_basket', ground=False)
    def weave(p):
        a, b = np.floor(p.x / 2.2), np.floor(p.y / 1.5)
        over = (a + b) % 2
        p.lift((over - .5) * .16, flat=True)
        p.lift(-step(np.abs((p.y / 1.5) % 1 - .5), .5, .38) * .0 - step((p.y / 1.5) % 1, .16, .02) * .16, flat=True)
        p.lift(-step((p.x / 2.2) % 1, .12, .02) * .12, flat=True)
    vessel(s, 6.2, 9, 4.7, 5.9, 0, 5.6, 'timber:#a08455', 14, on=weave)
    s.cyl('y', (6.2, 9), 6.15, 5.1, 5.9, 'timber:#8b7046', sides=14, caps=(False, False), hollow=True)
    for i, (y, c, w, d) in enumerate(((3.4, 'cloth:#4c5344', 7.4, 6.6), (5.0, 'cloth:#6b665a', 7.0, 6.2), (6.5, 'cloth:#3f4a55', 6.6, 6.0))):
        with s.turned(('y', (-6, 5, -2)[i], (6.2, 0, 9))): s.box((6.2 - w / 2, y, 9 - d / 2), (6.2 + w / 2, y + 1.5, 9 + d / 2), c, on={'side': lambda p: [p.lift(-step(np.abs(p.y - p.h * q), .5, .1) * .14) for q in (.36, .68)]}, loose=True, detail=2)
    with s.turned(('y', 12, (6.2, 0, 9))): s.box((3.6, 8.0, 6.6), (8.2, 8.7, 8.4), 'cloth:#c9c4b4', loose=True)       # a towel, never used
    for x in (12.2, 14.5):                                              # boots
        s.box((x - .95, 0, 3.4), (x + .95, .7, 8.6), 'rubber', loose=True)
        s.box((x - .85, .7, 3.6), (x + .85, 2.4, 8.4), 'vinyl:#4a3b2d', loose=True); s.box((x - .85, 2.4, 5.8), (x + .85, 6.2, 8.4), 'vinyl:#4a3b2d', on={'north': lambda p: [p.lay('#2a221b', p.box(.4, y, p.w - .4, y + .5, .1)) for y in (1, 2.2, 3.4)]}, loose=True)
        s.box((x - .55, 6.0, 6.1), (x + .55, 6.25, 8.1), 'flat:#1b1713', only=('up',))
    s.box((3.2, 8.02, 9.2), (6.4, 8.5, 11.4), 'snow', skip=('down',))
    k.prop('clothes_basket', s, shape=[(0, 0, 3, 12, 8, 15), (11, 0, 3, 16, 6, 9)])


@makes('steam')
def steam(k):
    """Four puffs of steam for the client to let rise ({@code particle/steam_n}): white, soft all round, each torn another way."""
    n = 32
    y, x = np.mgrid[0:n, 0:n] + .5
    for i in range(4):
        r = np.random.default_rng(seed_of('steam', i))
        a = np.zeros((n, n))
        lean = r.uniform(-.9, .9)
        for _ in range(16):                                             # wisps, drawn out all one way, that run into one another
            q, t = r.uniform(0, 8.5), r.random() * 2 * np.pi
            cx, cy, s = 16 + np.cos(t) * q, 16 + np.sin(t) * q * .7, r.uniform(1.6, 4.4)
            u, v = (x - cx) * np.cos(lean) + (y - cy) * np.sin(lean), (y - cy) * np.cos(lean) - (x - cx) * np.sin(lean)
            a = 1 - (1 - a) * (1 - r.uniform(.2, .5) * np.exp(-(u * u / (s * s * 5) + v * v / (s * s))))
        a *= np.clip((15.4 - np.hypot(x - 16, y - 16)) / 6, 0, 1)
        a = np.round(a * 12) / 12                                       # few steps, as all else is drawn
        picture = np.dstack([np.full((n, n, 3), 255.0), a * 255]).round().astype(np.uint8)
        path = k.assets / f'textures/particle/steam_{i}.png'
        path.parent.mkdir(parents=True, exist_ok=True)
        Image.fromarray(picture, 'RGBA').save(path, optimize=True)
        k.made.append(path)
    k.json('particles/steam.json', {'textures': [f'{k.ns}:steam_{i}' for i in range(4)]})
