"""The streets of the little town: its walls, roofs and roads, and the slabs, caps and mouldings that finish them.

A wall here is laid by the ten thousand, so it costs one face a side: big sheets that go on over the world. What tells a wall
from wallpaper is where it ends, so the sheets come in three: the wall's middle, its top course (rain runs down from it) and
its foot (splashed, mossy); {@link tiers} picks by the neighbours. The peeling blocks are the plain wall itself with pieces of
its coat gone, drawn so that a lone one is a flake in a sound wall and a crowd of them is one big bare place.
"""
from __future__ import annotations

import json
import math

import numpy as np

from ..marks import *
from ..marks import runs as weep
from ..materials import *
from ..materials import tone
from ..solid import Solid, num
from ..stuff import named
from ..surface import SS, Paint, Tone, hexes, noise, seed_of, step, to_lab
from . import FACINGS, makes

SIDES = ('north', 'south', 'west', 'east')
BY = {'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}
OVER = .1                                # how far, in sixteenths, a second coat lies above the first: enough not to flicker

GREY = Tone('#565a56', '#777b75', '#959790', '#adaea4', '#c3c2b6')
OCHRE = Tone('#675a43', '#8a7b5e', '#a89879', '#bdaf90', '#cfc4a8')
WHITE = Tone('#6f716a', '#94968d', '#b3b4a9', '#cac9bd', '#dbd9cc')
DAMP = Tone('#33362f', '#464a40', '#5c5f52')
# Duller than the common ones: whole walls and roofs carry them.
MOSS = Tone('#2f3724', '#465133', '#616c42', '#7d8656', '#9b9e72')
RUST = Tone('#2d1f1a', '#4b3228', '#6b4837', '#89654e', '#a7886f')
LIME = Tone('#a9aaa0', '#c3c3b8', '#dad9ce')
MUD = Tone('#4a3b2b', '#665239', '#826b4b', '#9a8361', '#ae9a78')
LATH = Tone('#463f36', '#645a4c', '#837866', '#a0957f')


# --- Models that are more than one sheet ---------------------------------------------------------------------------


def tex(k, name: str, p: Paint) -> str:
    k.picture(f'textures/block/{name}.png', p)
    return f'{k.ns}:block/{name}'


def at(k, name: str) -> str:
    return f'{k.ns}:block/{name}'


def cube(faces: dict[str, str], out: float = 0.0, lo=(0, 0, 0), hi=(16, 16, 16)) -> dict:
    """A box with a texture a face ({@code {'north': '#side'}}), by so much bigger; what lies on the block's border is hidden by a neighbour."""
    edge = {'north': (2, 0), 'west': (0, 0), 'down': (1, 0), 'south': (2, 16), 'east': (0, 16), 'up': (1, 16)}
    return {'from': [num(v - out) for v in lo], 'to': [num(v + out) for v in hi],
            'faces': {f: {'texture': t, **({'cullface': f} if (hi if edge[f][1] else lo)[edge[f][0]] == edge[f][1] else {})} for f, t in faces.items()}}


def model(k, id: str, textures: dict[str, str], sheets: dict[str, tuple[int, int] | str], elements=(), quads=(), parts=(), clear: bool = False, item: str | None = None) -> None:
    """A model of our own; {@code sheets}: which textures go on over the world. Also the item of that name (or of {@code item})."""
    m = {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block'}
    if clear:
        m['render_type'] = 'minecraft:cutout_mipped'
    m['textures'] = {'particle': textures.get('particle') or next(iter(textures.values())), **textures}
    m['sheets'] = {n: s if isinstance(s, str) else list(s) for n, s in sheets.items()}
    for name, v in (('elements', elements), ('quads', quads), ('parts', parts)):
        if v:
            m[name] = list(v)
    k.json(f'models/block/{id}.json', m)
    if item != '':
        k.json(f'models/item/{item or id}.json', {'parent': at(k, id)})


def wall(k, id: str, wide: int = 4, high: int = 4) -> None:
    """Look at a corner of it."""
    k.show(id, *[(id, x, y, z) for x in range(wide) for y in range(high) for z in range(3) if z == 0 or x in (0, wide - 1) or y == high - 1])


def tiers(top: str = '#top', side: str = '#side', foot: str = '#foot', out: float = 0.0) -> list[dict]:
    """The four sides of a wall as three looks: its top course, its middle, its foot."""
    return [{'when': w, 'elements': [cube({f: t for f in SIDES}, out)]} for w, t in
            (({'up': True, 'down': True}, side), ({'up': False}, top), ({'up': True, 'down': False}, foot))]


# --- Weather, as sheets take it ------------------------------------------------------------------------------------


def wash(p: Paint, amount: float = 1.0) -> Paint:
    """The slow drift of a wall's shade, and rain drawn down it in broad pale and dark bands."""
    p.lift((p.cloud(96, 'broad', octaves=2) - .5) * .045 * amount)
    p.lift((p.cloud(30, 'mid', octaves=3) - .5) * .035 * amount)
    p.lift((p.cloud(13, 'rain', octaves=3, stretch=9) - .5) * .034 * amount)
    p.lift((p.cloud(3, 'fine', octaves=2) - .5) * .016 * amount)
    return p


def drips(p: Paint, name: str, count: int, length, width, strength: float, tone_=DAMP, t: float = .6, soft: float = 1.0) -> None:
    p.lay(tone_, p.runs(name, count=count, length=length, width=width, soft=soft) * strength, t)


def cells(p: Paint, key: str):
    """The blocks of a sheet, each with its top left texel and its own luck. What a wall's end does to it (streaks from above, dirt from
    below) is drawn block by block and kept within each: the block beside may not be at the end, and a stain cut off upright shows."""
    g = p.rng('cells', key)
    for row in range(p.h // p.res):
        for col in range(p.w // p.res):
            yield col * p.res, row * p.res, np.random.default_rng(g.integers(1 << 40))


def aside(p: Paint, soft: float = 5) -> np.ndarray:
    """1 within each block, 0 at its upright borders."""
    u = p.x % p.res
    return step(np.minimum(u, p.res - u), .4, soft)


def from_top(p: Paint, strength: float = .5, tone_=DAMP, each: float = 3, length=(5, 27), width=(.8, 3.0)) -> None:
    """What the rain leaves under a coping or a sill: streaks that start at the edge, many at one place and none at the next; at the top
    of every block of the sheet (it shows only where the wall ends)."""
    xs, tops = [], []
    for x, y, g in cells(p, 'top'):
        for _ in range(round(each * g.choice([0, .5, 1, 1, 1.9]))):
            xs.append(x + g.uniform(2 + width[1] / 2, p.res - 2 - width[1] / 2))
            tops.append(y)
    m = np.maximum(p.runs('top', xs=xs, top=tops, length=length, width=width, soft=.7),
                   p.runs('top wide', xs=xs[::3], top=tops[::3], length=(4, 14), width=(4, 9), soft=2.2) * .55)
    y = p.y % p.res
    p.lay(tone_, np.clip(m * (1 + step(y, 7, 0) * .5), 0, 1) * strength * aside(p, 3), .5)


def at_foot(p: Paint, strength: float = .6, moss: float = .35) -> None:
    """Splashed earth and damp at the foot of the wall, moss where it stays wet; in heaps, each within its block."""
    r = p.res
    n, fine = p.cloud(15, 'splash', octaves=4), p.cloud(4, 'splash2', octaves=3)
    up, side = r - p.y % r, aside(p, 8)
    p.lift(-step(up, 9, 0) * .022)
    dirt, green = np.zeros_like(p.x), np.zeros_like(p.x)
    for x, y, g in cells(p, 'foot'):
        a, b = slice(y * SS, (y + r) * SS), slice(x * SS, (x + r) * SS)
        u, w = p.x[a, b] - x, up[a, b]
        high = g.choice([3, 8, 13, 18]) * (.7 + .6 * g.random())
        cx, half = g.uniform(8, 24), g.uniform(9, 20)
        dirt[a, b] = step(w + (n[a, b] - .5) * 12, high, high * .15) * step(np.abs(u - cx), half, half * .4)
        if g.random() < moss * 1.3:
            cx, half, high = g.uniform(9, 23), g.uniform(5, 14), g.choice([2.5, 4, 6, 9])
            reach = np.clip(1 - ((u - cx) / half) ** 2, 0, 1) ** .7                                # a low ragged fringe, seldom a cushion
            crown = high * reach * np.clip(fine[a, b][-1:] * 1.7 - .35, 0, 1.2)
            green[a, b] = step(w + (n[a, b] - .5) * 3, crown + .4, crown - .4) * (crown > .9) * (1 - step(fine[a, b], .72, .8) * (w > 1.5))
    p.lay(Tone('#3f3b30', '#57503f', '#6d6550'), dirt * side * strength * .8, .45)
    p.lift(-np.clip(p.shift(green, .6, .5) - green, 0, 1) * .06)
    p.lay(MOSS, green * .9, np.clip(.34 + (p.cloud(2.6, 'ml', octaves=3) - .5) * .8, 0, 1))


def like(p: Paint) -> Paint:
    """The same sheet once more, to go on with by itself."""
    q = p.crop(0, 0, p.w, p.h, *p.key)
    q.wrap = p.wrap
    return q


# --- Walls ---------------------------------------------------------------------------------------------------------


@makes()
def shared(k):
    """What several of these show from above or below: a wall's top, the boards under a roof."""
    p = concrete(8, 8, 'walltop', form=None, age=.8, base=.52)
    p.lay(DUST, p.patches(.4, 26, 'dust', edge=.5) * .3, .4)
    n = p.cloud(19, 'moss', octaves=5, rough=.6) + (p.cloud(80, 'where', octaves=2) - .5) * .7
    q = np.quantile(n, .88)
    m = step(n, q, q + .04)
    p.lift(-np.clip(p.shift(m, .6, .9) - m, 0, 1) * .06)
    p.lay(MOSS, m * .85, np.clip(.3 + (p.cloud(3, 'ml', octaves=3) - .5) * .7, 0, 1))
    tex(k, 'town_wall_top', p)
    p = concrete(4, 4, 'wallunder', form=None, age=.6, base=.5)
    p.lay(DAMP, p.patches(.3, 24, 'damp', edge=.4) * .35, .5)
    p.lay(LIME, p.patches(.12, 14, 'lime', edge=.3) * .25, .5)
    tex(k, 'town_wall_under', p)
    tex(k, 'town_roof_boards', boards_under())


def stones(p: Paint, key: str, count: int, size, tone_: Tone, box=None, t=(.2, .9), shadow: float = .12) -> np.ndarray:
    """Loose stones, each with its own shade, a lit top and a shadow; gives back where they lie."""
    x0, y0, x1, y1 = box or (0, 0, p.w, p.h)
    r = p.rng('stones', key)
    all_ = np.zeros((p.H, p.W))
    for band in range(5):                                               # a few shades, each laid in one go
        at_ = [(x0 + r.random() * (x1 - x0), y0 + r.random() * (y1 - y0), r.uniform(*size), r.random() * 6.3, r.random(5)) for _ in range(count // 5)]

        def fn(d, to, at_=at_):
            for cx, cy, s, a, e in at_:
                d.polygon([to(cx + math.cos(a + i * 1.2566) * s * (.7 + e[i] * .5), cy + math.sin(a + i * 1.2566) * s * (.6 + e[i] * .4)) for i in range(5)], fill=255)
        m = p.draw(fn)
        p.lift(-np.clip(p.shift(m, .4, .7) - m, 0, 1) * shadow)
        p.lay(tone_, m, t[0] + (t[1] - t[0]) * band / 4)
        p.lift(np.clip(m - p.shift(m, .5, .6), 0, 1) * .07)
        all_ = np.maximum(all_, m)
    return all_


def render(colour: str) -> Paint:
    """Painted render, sound: sprayed on rough, a pale wash, a few long stains, a hair crack here and there, old repairs."""
    t = {'grey': GREY, 'ochre': OCHRE, 'white': WHITE}[colour]
    p = Paint(8, 8, 'town-render', colour).fill(t, .6)
    wash(p)
    p.lift((p.cloud(1.5, 'spray', octaves=2) - .5) * .034 + (p.cloud(6, 'float', octaves=3) - .5) * .016)
    p.lift(-p.spots('pit', count=230, size=(.3, .6)) * .06)
    drips(p, 'long', 26, (50, 150), (3, 11), .17, DAMP, .8, 2.0)
    drips(p, 'thin', 26, (24, 80), (.8, 2.0), .24, DAMP, .6, .5)
    drips(p, 'pale', 12, (30, 100), (2, 7), .16, LIME, .5, 1.6)
    r = p.rng('repair')                                                 # made good once, in not quite the same colour
    for i in range(4):
        x, y, w, h = r.random() * p.w, r.random() * p.h, 18 + r.random() * 34, 12 + r.random() * 26
        m = p.draw(lambda d, at_: d.polygon([at_(x, y + 2), at_(x + w * .4, y), at_(x + w, y + 3), at_(x + w - 2, y + h), at_(x + 3, y + h - 2)], fill=255), .4)
        p.lift(m * r.choice([-.017, .015]))
    for i, (x, y, n, a) in enumerate([(40, 30, 46, 75), (170, 96, 60, 105), (96, 190, 40, 160), (222, 214, 34, 80), (18, 150, 30, 20)]):
        g = p.rng('at', i)
        c = p.crack(x + g.random() * 30, y + g.random() * 30, n, a, colour, i, width=.45, wander=.4, fork=.07)
        p.lift(-c * .13)
        p.lift(np.clip(p.shift(c, .6, .6) - c, 0, 1) * .035)
        p.lay(DAMP, step(p.cloud(5, 'seep', i, octaves=2), .3, .8) * np.maximum(p.shift(c, 0, 1.5), p.shift(c, 0, 3) * .6) * .16, .5)
    return p


def _plaster(k, colour: str):
    id = f'town_plaster_{colour}'
    side = render(colour)
    top, foot = like(side), like(side)
    from_top(top, .46, each=2.6)
    at_foot(foot, .36, .14)
    textures = {'side': tex(k, id, side), 'top': tex(k, f'{id}_top', top), 'foot': tex(k, f'{id}_foot', foot), 'cap': at(k, 'town_wall_top'), 'under': at(k, 'town_wall_under')}
    sheets = {'side': (8, 8), 'top': (8, 8), 'foot': (8, 8), 'cap': (8, 8), 'under': (4, 4)}
    ends = [cube({'up': '#cap', 'down': '#under'})]
    model(k, id, textures, sheets, ends, parts=tiers())
    k.state(id, {'': id}, False)
    wall(k, id)
    return textures, sheets, ends


@makes('town_plaster_grey', 'town_plaster_grey_worn')
def town_plaster_grey(k):
    _worn(k, 'grey', *_plaster(k, 'grey'))


@makes('town_plaster_ochre', 'town_plaster_ochre_worn')
def town_plaster_ochre(k):
    _worn(k, 'ochre', *_plaster(k, 'ochre'))


@makes('town_plaster_white', 'town_plaster_white_worn')
def town_plaster_white(k):
    _worn(k, 'white', *_plaster(k, 'white'))


def _worn(k, colour: str, textures, sheets, ends):
    """The same wall with its coat off in places: three ways by luck, two more by where the block stands."""
    id = f'town_plaster_{colour}_worn'
    side = render(colour)
    w = side.y % side.res
    xs, tops = [], []
    for x, y, g in cells(side, 'ran'):
        for _ in range(4):
            xs.append(x + g.uniform(5, 27))
            tops.append(y + 14)
    fade = aside(side) * step(side.res - w, .3, 7)                      # nothing at the block's borders: plain wall goes on there
    side.lay(DAMP, side.runs('ran', xs=xs, top=tops, length=(12, 26), width=(1.2, 5), soft=.9) * fade * .42, .6)
    side.lay(RUST, side.runs('rust', xs=xs[::3 if colour == 'grey' else 7], top=tops[::3 if colour == 'grey' else 7], length=(10, 22), width=(.8, 2.2), soft=.7) * fade * .5, .6)
    textures = {**{a: b for a, b in textures.items() if a not in ('top', 'foot')}, 'side': tex(k, f'{id}_side', side)}
    sheets = {a: b for a, b in sheets.items() if a not in ('top', 'foot')}
    ends = ends + [cube({f: '#side' for f in SIDES})]
    names = []
    for v in range(3):
        name = id if not v else f'{id}_{v + 1}'
        looks = {'flake': tex(k, name, flakes(colour, v)), 'flake2': tex(k, f'{id}_{"def"[v]}', flakes(colour, v + 3))}
        parts = [{'every': [axis, 2, n], 'elements': [cube({f: t for f in faces}, OVER)]} for n, t in enumerate(('#flake', '#flake2')) for axis, faces in (('x', SIDES[:2]), ('z', SIDES[2:]))]
        model(k, name, {**textures, **looks}, {**sheets, **{t: 'joined' for t in looks}}, ends, parts=parts, clear=True, item=None if not v else '')
        names.append(name)
    k.state(id, {'': names}, False)
    p = f'town_plaster_{colour}'
    lone = {(1, 1), (4, 2), (6, 0), (5, 3), (3, 3), (2, 3), (3, 2)}
    k.show(id, *[(id if (x, y) in lone else p, x, y, 0) for x in range(8) for y in range(5)])


def within(mask: np.ndarray, dx: float, dy: float, r: int) -> np.ndarray:
    """A mask pushed along, each picture of a joined set by itself: what comes in at a border is what was there."""
    n, a, b = r * SS, round(dy * SS), round(dx * SS)
    y, x = np.arange(mask.shape[0]), np.arange(mask.shape[1])
    return mask[y // n * n + np.clip(y % n - a, 0, n - 1)][:, x // n * n + np.clip(x % n - b, 0, n - 1)]


def flakes(colour: str, v: int) -> Paint:
    """The bared places, as a joined set (16 pictures by which neighbours are peeling too). First the paint goes, then the render under it,
    and where that is wide enough one sees what the wall is made of; the coat's broken edge round it, cracks out of it, nothing elsewhere."""
    p = Paint(4, 4, 'flakes', colour, v, wrap=False)
    r = p.res
    coat = {'grey': GREY, 'ochre': OCHRE, 'white': WHITE}[colour]
    u, w = p.x % r, p.y % r                                             # in the block's own texels
    n = (p.x // r + 4 * (p.y // r)).astype(int)
    tile1 = lambda key, cell, **kw: np.tile(noise(r * SS, r * SS, cell * SS, 'flake', key, **kw), (4, 4))    # the same in every block
    edge = np.minimum(np.minimum(u, r - u), np.minimum(w, r - w))
    inner = step(edge, 0, 8)                                            # 0 on the block's border, where every picture must agree
    own = lambda key, cell, **kw: tile1((colour, key), cell, **kw) * (1 - inner) + p.cloud(cell, key, **kw) * inner
    # Each has its own build: broad and low, tall, a slanting one, a small one; and none sits in the middle of its block.
    dx, dy, wide, lean, size = [(3, 2, 1.0, .0, .36), (-4, -2, .72, .25, .40), (4, -3, 1.35, -.2, .34), (-3, 4, 1.3, .3, .44), (5, 5, .8, -.35, .40), (-2, -4, 1.1, .1, .52)][v]
    s = step(edge, 0, 13)
    a, b = u - 16 + dx * s, w - 16 + dy * s
    a, b = (a + b * lean * s) / (1 + (wide - 1) * s), b * (1 + (wide - 1) * s)
    uu, ww = a + 16, b + 16
    far = np.zeros_like(u)
    for bit, d in ((1, ww), (2, r - uu), (4, r - ww), (8, uu)):
        far += np.where(n & bit, 0, 1 / np.maximum(d, .5) ** 3)
    far = np.minimum(np.maximum(far, 1e-9) ** (-1 / 3), 12) / 12         # as the nearest side, but round at the corners
    far = np.where(n == 15, .92, far)
    shape = own('shape', 11, octaves=5, rough=.55)
    m = far - (shape - .5) * 1.12
    size = .46 + (size - .46) * inner
    clear_ = step(np.where(n == 15, 9, far * 13), 1.2, 3.0)               # never quite to a sound neighbour
    thin = step(m, size - .13, size - .11) * clear_                      # the paint off
    hole = step(m, size, size + .02) * clear_                            # the render off
    deep = step(m, size + .20, size + .23) * hole
    grain, grit = own('grain', 7, octaves=5, rough=.62), own('grit', 1.6, octaves=2)
    # cracks where the coat has come loose, out from the hole
    g = p.rng('cracks')
    lines = np.zeros_like(u)
    for c in range(16):
        x0, y0 = (c % 4) * r, (c // 4) * r
        for i in range(3):
            t = g.random() * 6.3
            q = p.crack(x0 + 16 - dx + math.cos(t) * 5, y0 + 16 - dy + math.sin(t) * 5, 11 + g.random() * 5, math.degrees(t), c, i, width=.45, wander=.35, fork=.1)
            lines = np.maximum(lines, q * (np.floor(p.x / r) == c % 4) * (np.floor(p.y / r) == c // 4))
    lines = lines * step(edge, 1, 3) * (1 - hole)
    lines = (lines > .45) * 1.0
    p.fill(coat, .40 + (grain - .5) * .25)                              # what the paint lay on
    p.lift((grit - .5) * .05 - lines * .10)
    dirt = lambda c0, c1, c2, c3: Tone(c0, c1, c2, c3)
    if colour == 'grey':
        under, core = dirt('#5b5b55', '#74736b', '#8b897f', '#9d9b90'), dirt('#4f514d', '#686a65', '#80827b', '#959689')
    elif colour == 'ochre':
        under, core = dirt('#6b583f', '#84704f', '#9b8663', '#b09d7a'), MUD
    else:
        under, core = dirt('#6c6a60', '#848177', '#9a978b', '#adaa9d'), dirt('#595b55', '#73756e', '#8b8d84', '#a0a197')
    p.lay(under, hole, .5 + (grain - .5) * .7 + (grit - .5) * .2)
    p.lay(core, deep, .5 + (grain - .5) * .8 + (grit - .5) * .25)
    if colour == 'grey':
        p.lift(-p.spots('hole', count=90, size=(.4, 1.0)) * deep * .1)
        p.lift(p.spots('stone', count=150, size=(.5, 1.1)) * deep * .06)
        if v in (0, 4):                                                 # a bar near the surface, that pushed the coat off
            x = 12 if v == 0 else 19
            bars = Tone('#33271f', '#523d2f', '#705341', '#8d6d57')
            bar = step(np.abs(u - x - (shape - .5)), .95, .5) * deep
            p.lay(bars, step(np.abs(u - x - .6), 4.5, 0) * deep * .3, .7)
            p.lift(-step(np.abs(u - x - 1.4), 1.2, .4) * deep * .09)
            p.lay(bars, bar * .9, .5 + (grain - .5) * .5)
    elif colour == 'ochre':                                             # split bamboo behind the clay
        show = deep * step(m, size + .30, size + .34)
        lath = np.maximum(step(np.abs((w + (shape - .5)) % 8 - 4), 1.5, 1.0), step(np.abs((u + (shape - .5)) % 16 - 7), 1.3, .8) * .9)
        p.lift(-show * .10)
        p.lay(dirt('#5f5540', '#7b7056', '#958a6d', '#aba083'), lath * show, .5 + (grain - .5) * .4 + (4 - w % 8) * .06)
    else:                                                               # built of hollow blocks
        row = np.floor(p.y / 8)
        x = (p.x + (row % 2) * 8) % 16
        joint = np.maximum(step(np.minimum(x, 16 - x), .8, .4), step(np.minimum(p.y % 8, 8 - p.y % 8), .8, .4))
        shade = tile1('blocks', 1.0)[(np.floor(w / 8).astype(int) * 8 + 4) * SS, (np.floor(((u + (row % 2) * 8) % 32) / 16).astype(int) * 16 + 8) * SS]
        p.lift((shade - .5) * .07 * deep - joint * deep * .10)
        p.lift(step(p.y % 8, 2, .9) * (1 - joint) * deep * .04)
    up = lambda q, x, y: within(q, x, y, r)
    p.lift(-np.clip(hole - up(hole, .6, 1.3), 0, 1) * .085)              # the coat's shadow falls in, below and right of its edge
    p.lift(-np.clip(hole - up(hole, 1.6, 3.4), 0, 1) * .04)
    p.lift(-np.clip(deep - up(deep, .5, 1.1), 0, 1) * .055)
    p.lay(coat, np.clip(hole - up(hole, -.4, -.8), 0, 1) * .75, .82)    # and its broken edge is bright where it faces up
    p.lay(coat, np.clip(thin - up(thin, -.3, -.6), 0, 1) * (1 - hole) * .5, .72)
    p.lift(-np.clip(thin - up(thin, .3, .6), 0, 1) * (1 - hole) * .06)
    p.lift(np.clip(deep - up(deep, -.4, -.7), 0, 1) * .05)
    return p.cut(1 - np.maximum(thin, lines))


# --- Masonry, boards, sheets ---------------------------------------------------------------------------------------


def courses(p: Paint, w: float, h: float, bond: float = .5, key: str = 'c') -> tuple[np.ndarray, np.ndarray, np.ndarray, np.ndarray, np.ndarray]:
    """Rows of pieces {@code w} by {@code h} texels, each row set on by {@code bond} of a piece: which row and column each texel is in,
    a number of the piece's own in 0..1, and how far the texel is from its piece's upright and level edges."""
    row = np.floor((p.y - .5) / h).astype(int)                            # each joint on one texel, not half on two
    x = p.x - .5 + (row % 2) * w * bond
    nx, ny = round(p.w / w), round(p.h / h)
    col = np.floor(x / w).astype(int) % nx
    own = p.rng('pieces', key).random((ny, nx))[row % ny, col]
    return row, col, own, np.minimum(x % w, w - x % w), np.minimum((p.y - .5) % h, h - (p.y - .5) % h)


def bevel(p: Paint, w: float, h: float, bond: float, joint: float, up: float = .05, down: float = .07) -> np.ndarray:
    """The edges of such pieces: under each joint the piece catches light, over it one is dark at its foot. Gives the joints."""
    row = np.floor((p.y - .5) / h)
    x, y = (p.x - .5 + (row % 2) * w * bond) % w, (p.y - .5) % h
    j = np.maximum(step(np.minimum(x, w - x), joint / 2 + .2, joint / 2 - .2), step(np.minimum(y, h - y), joint / 2 + .2, joint / 2 - .2))
    face = 1 - j
    p.lift(step(y, joint / 2 + 1.1, joint / 2 + .4) * face * up + step(x, joint / 2 + 1.0, joint / 2 + .4) * face * up * .5, flat=True)
    p.lift(-step(h - y, joint / 2 + 1.0, joint / 2 + .4) * face * down - step(w - x, joint / 2 + 1.0, joint / 2 + .4) * face * down * .5, flat=True)
    return j


def tiered(k, id: str, side: Paint, top=None, foot=None, up: str = 'town_wall_top', high: int = 8) -> None:
    """A wall of one of these sheets, with its top course and its foot painted by {@code top}, {@code foot}."""
    textures = {'side': tex(k, id, side), 'cap': at(k, up), 'under': at(k, 'town_wall_under')}
    sheets = {'side': (side.w // 32, side.h // 32), 'cap': (8, 8) if up == 'town_wall_top' else (4, 4), 'under': (4, 4)}
    looks = {'top': '#side', 'foot': '#side'}
    for name, fn in (('top', top), ('foot', foot)):
        if fn:
            q = like(side)
            fn(q)
            textures[name], sheets[name], looks[name] = tex(k, f'{id}_{name}', q), sheets['side'], f'#{name}'
    ends = [cube({'up': '#cap', 'down': '#under'})]
    model(k, id, textures, sheets, ends, parts=tiers(**looks))
    k.state(id, {'': id}, False)
    wall(k, id)


@makes('town_block_wall')
def town_block_wall(k):
    """Hollow concrete blocks, 40 by 20 centimetres, four courses to a block of ours; near the top of the wall every fourth one is pierced."""
    p = Paint(8, 8, 'blockwall').fill(CONCRETE, .56)
    wash(p, .8)
    row, col, own, dx, dy = courses(p, 16, 8)
    p.lift((own - .5) * .075)
    p.lift((p.cloud(1.7, 'grit', octaves=2) - .5) * .05)
    p.lift(-p.spots('pit', count=520, size=(.3, .7)) * .07)
    lost = own > .982                                                   # a face knocked off
    p.lift(lost * (dx > 1.2) * (dy > 1.2) * -.1)
    j = bevel(p, 16, 8, .5, .9, .035, .05)
    p.joint(j, .08)
    p.lay(Tone('#6f716b', '#85877f'), j * step(p.cloud(9, 'mortar', octaves=3), .5, .75) * .6, .5)
    drips(p, 'long', 26, (30, 100), (2, 7), .3, DAMP, .7, 1.4)
    p.lay(LIME, p.runs('lime', count=20, top=[8 * n for n in range(1, 30, 3)], length=(6, 22), width=(1, 4)) * .3, .5)
    for i, (x, y) in enumerate(((70, 60),)):                            # settled: it cracks along the joints, in steps
        pts, a = [(x, y)], 1 if i % 2 else -1
        for n in range(4):
            pts += [(pts[-1][0], pts[-1][1] + 8), (pts[-1][0] + a * 8, pts[-1][1] + 8)]
        p.lift(-p.draw(lambda d, to: d.line([to(*q) for q in pts], fill=255, width=3), .2) * .11)
    # its top course: open blocks, moss on them and down from them
    def top(q):
        for y0 in range(8, 256, 32):                                    # the second course: openings to let the wind through
            for x0 in range(8, 256, 64):
                q.lift(q.box(x0 + 1.2, y0 + .9, x0 + 14.8, y0 + 7.1, .3) * .04)
                for n in range(3):
                    hole = step(np.hypot(np.maximum(np.abs(q.x - x0 - 3.7 - 4.3 * n) - .35, 0), np.maximum(np.abs(q.y - y0 - 4) - 1.2, 0)), 1.35, 1.0)
                    q.lay(Tone('#24251f', '#33342d', '#45463d'), hole * .95, .3 + np.clip((q.y - y0 - 4) / 6, -.3, .4))
                    q.lift(np.clip(q.shift(hole, -.3, -.7) - hole, 0, 1) * .07)
        from_top(q, .7, each=5, length=(6, 24))
        n = q.cloud(11, 'top moss', octaves=5, rough=.6)
        y = q.y % 32
        m = step(y, 1 + n * 11 - 2, n * 11 - 3.2) * step(q.cloud(30, 'where', octaves=2), .35, .5)
        q.lay(MOSS, m * .92, np.clip(.36 + (q.cloud(3, 'ml', octaves=3) - .5) * .8, 0, 1))
        q.lift(-np.clip(q.shift(m, .4, 1.3) - m, 0, 1) * .07)
    open_ = Paint(4, 4, 'blocktop').fill(CONCRETE, .52)
    wash(open_, .8)
    _, _, own, _, _ = courses(open_, 16, 8, 0, 'top')
    open_.lift((own - .5) * .06)
    x, y = open_.x % 16, open_.y % 8
    cell = np.maximum(step(np.abs(x - 4.2), 2.3, 1.9), step(np.abs(x - 11.8), 2.3, 1.9)) * step(np.abs(y - 4), 2.2, 1.8)
    open_.lift(-cell * .3)
    open_.lay(Tone('#37352b', '#4d4a3b', '#66614e'), cell * step(open_.cloud(13, 'fill', octaves=3), .4, .55), .4)
    open_.joint(bevel(open_, 16, 8, 0, .8, .02, .03), .08)
    m = open_.patches(.34, 14, 'moss', edge=.06)
    open_.lay(MOSS, m * .9, np.clip(.36 + (open_.cloud(3, 'ml', octaves=3) - .5) * .8, 0, 1))
    tex(k, 'town_block_wall_up', open_)
    tiered(k, 'town_block_wall', p, top, lambda q: at_foot(q, .8, .5), 'town_block_wall_up')


@makes('town_tile_white')
def town_tile_white(k):
    """Small square tiles, half glazed, that come off in crowds."""
    p = Paint(8, 8, 'tilewhite').fill(Tone('#7a7b72', '#a0a197', '#bcbcb0', '#d0cfc2', '#dfddd0'), .62)
    row, col, own, dx, dy = courses(p, 4, 4, 0)
    p.lift((own - .5) * .05)
    wash(p, .9)
    j = bevel(p, 4, 4, 0, .75, .02, .03)
    p.joint(j, .09, .17)                                                # so many: shallow, or each tile is a stud under shaders
    p.lay(DUST, p.patches(.3, 34, 'grimy', edge=.5) * .3, .45)
    _bare(p, 4, 4, 0, .0055, 15, Tone('#74746b', '#8e8d82', '#a5a397'), .7)
    drips(p, 'long', 34, (30, 120), (1.4, 6), .36, DAMP, .7, 1.2)
    p.lay(RUST, p.runs('rust', count=7, length=(20, 60), width=(1, 3)) * .32, .6)
    tiered(k, 'town_tile_white', p, lambda q: from_top(q, .8, each=5), lambda q: at_foot(q, .7, .3))


def _bare(p: Paint, w: float, h: float, bond: float, amount: float, cell: float, under: Tone, t: float) -> None:
    """Tiles gone, a crowd at a time: the bed they lay in, combed."""
    row = np.floor((p.y - .5) / h)
    x = p.x - .5 + (row % 2) * w * bond
    n = p.cloud(cell, 'gone', octaves=2, rough=.35)
    f = n[np.clip(((row + .5) * h * SS).astype(int), 0, p.H - 1), (((np.floor(x / w) + .5) * w - (row % 2) * w * bond) * SS).astype(int) % p.W]
    gone = (f > np.quantile(n, 1 - amount)).astype(float)
    p.lay(under, gone, np.clip(t + (p.cloud(5, 'bed', octaves=4) - .5) * .7 + p.every(2, .8, 'x') * .1, 0, 1))
    p.lift(-np.clip(gone - p.shift(gone, .8, 1.2), 0, 1) * .15)
    p.lift(np.clip(gone - p.shift(gone, -.6, -.7), 0, 1) * .07)


@makes('town_tile_brown')
def town_tile_brown(k):
    """Long narrow facing tiles, each fired a little differently."""
    p = Paint(8, 8, 'tilebrown').fill(Tone('#3b2c25', '#553f34', '#6f5445', '#886a58', '#a08370'), .56)
    row, col, own, dx, dy = courses(p, 8, 4)
    p.lift((own - .5) * .11)
    p.lay('#5b4a45', step(own, .82, .84) * .5)
    p.lay('#8c7357', step(own, .14, .12) * .45)
    wash(p, .9)
    p.lift((p.cloud(2, 'drag', octaves=2, stretch=.4) - .5) * .03)
    j = bevel(p, 8, 4, .5, .8, .035, .05)
    p.lay(Tone('#4a4740', '#66625a', '#807c72', of='concrete'), j, .3)
    p.joint(j, .05, .17)
    p.lay('#4a3a33', p.patches(.3, 40, 'sooty', edge=.5) * .3)
    _bare(p, 8, 4, .5, .010, 13, Tone('#4f4841', '#655d54', '#7b7267'), .58)
    drips(p, 'long', 26, (30, 110), (1.4, 6), .3, DAMP, .5, 1.2)
    p.lay(LIME, p.runs('lime', count=18, length=(14, 50), width=(1, 4)) * .28, .45)
    tiered(k, 'town_tile_brown', p, lambda q: from_top(q, .7, each=4), lambda q: at_foot(q, .7, .4))


@makes('town_wood_siding')
def town_wood_siding(k):
    """Lapped boards held by battens, silvered by the weather; one slipped, one split, one gone."""
    p = Paint(8, 8, 'siding')
    n = (p.y // 8).astype(int)
    bay = (p.x // 64).astype(int)                                       # a batten each two blocks, boards butted behind it
    r = p.rng('boards').random((3, 32, 4))
    own, grain, age = r[0][n, bay], r[1][n, bay], r[2][n, bay]
    y = p.y % 8
    bend = p.cloud(26, 'bend', octaves=2, stretch=.4) * 4
    wave = np.sin((p.y + bend + grain * 50) * 2.3) * .5 + np.sin((p.y + bend * 1.6 + grain * 90) * 1.05) * .5
    streak = p.cloud(5, 'streak', octaves=4, stretch=.12)
    p.fill(Tone('#3a322a', '#574c40', '#746858', '#8f8575', '#a8a090'), np.clip(.5 + (own - .5) * .5 + wave * .1 + (streak - .5) * .3, 0, 1))
    p.lay('#7f8079', np.clip(age * 1.3 - .5, 0, 1) * .45)               # silvered
    p.lay('#6d4d35', np.clip(.32 - age, 0, 1) * 1.3)                    # still brown where the paint held longest
    wash(p, 1.2)
    p.lift(step(y, 1.3, .4) * .05 - step(y, 6.0, 7.8) * .15)
    p.lift(-p.spots('knot', count=60, size=(.6, 1.2)) * .1)
    for i, (x, row, w) in enumerate(((158, 13, 19),)):    # gone: the dark behind, a lath, the broken ends
        y0 = row * 8
        a, b = p.cloud(3, 'jag', i, octaves=2) * 5, p.cloud(3, 'jag2', i, octaves=2) * 5
        m = step(p.x, x + a, x + a + .4) * step(p.x, x + w - b, x + w - b - .4) * (p.y >= y0 + .3) * (p.y < y0 + 7.6)
        p.lay('#352f27', m * .85)
        p.lay(LATH, m * p.box(x + w * .45, y0, x + w * .45 + 3, y0 + 8, .2), .22)
        p.lift(np.clip(p.shift(m, 0, -.8) - m, 0, 1) * .08)
    for i, (x, y0, n_) in enumerate(((36, 60, 24), (120, 148, 30), (232, 92, 20), (170, 204, 26))):    # split along the grain
        p.lift(-p.crack(x, y0, n_, 2, 'split', i, width=.5, wander=.06, fork=0) * .2)
    for x in range(0, 256, 64):
        m = p.box(x - 2.4, 0, x + 2.4, 256, .2) if x else np.maximum(p.box(-1, 0, 2.4, 256, .2), p.box(253.6, 0, 258, 256, .2))
        p.lift(-np.clip(p.shift(m, 1.2, .3) - m, 0, 1) * .16)
        p.lay(Tone('#443b31', '#62574a', '#7f7565', '#979080'), m, np.clip(.5 + (p.cloud(4, 'bat', x, octaves=4, stretch=7) - .5) * .7, 0, 1))
        p.emboss(m, .05, .07)
        for y0 in range(4, 256, 16):
            p.lift(-p.disc(x % 256, y0, .55, .3) * .2)
            p.lay(RUST, p.box(x - .5, y0, x + .5, y0 + 4, .5) * .35, .5)
    drips(p, 'wet', 24, (30, 90), (2, 7), .3, DAMP, .5, 1.4)

    def foot(q):
        at_foot(q, .9, .4)
        m = q.cloud(6, 'rot', octaves=4)
        q.lay('#25221c', step(32 - q.y % 32, m * 9 - 3, m * 9 - 4.4) * .85)
    tiered(k, 'town_wood_siding', p, lambda q: from_top(q, .5), foot)


# --- burnt


CHAR = Tone('#0f0e0d', '#1c1a18', '#2b2826', '#423e3a', '#666059')
ASH = Tone('#6d6961', '#8f8b81', '#b1ada1')
SCORCH = Tone('#241c16', '#3e3227', '#5b4c3c', '#7a6b58', '#968974')


def charred(p: Paint, key: str, wide: float = 6.0, high: float = 4.6, along: str = 'x') -> np.ndarray:
    """Wood burnt to charcoal: its grain still there, cracked into scales like a hide, each with a dull shine where it faces up; gives the cracks."""
    d, own = plates(p, wide, key, high)
    big, _ = plates(p, wide * 3.1, key + ' big', high * 2.6)
    flat = .16 if along == 'x' else 6
    grain = p.cloud(3.2, 'grain', key, octaves=3, stretch=flat)
    p.fill(CHAR, np.clip(.36 + (own - .5) * .12 + (p.cloud(34, 'broad', key, octaves=3) - .5) * .36 + (grain - .5) * .52, 0, 1))
    deep = .12 + .88 * step(p.cloud(26, 'deep', key, octaves=2), .42, .74)                 # here it only crazed, there it gapes: scales all over would be a wall of stones
    crack = np.maximum(step(d, .95 * deep, .30 * deep) * deep, step(big, .9, .4))
    top = step(d, .5, 1.5)
    p.emboss(top * deep, .055, .05, .8)
    shine = step(p.cloud(24, 'shine', key, octaves=4), .46, .74)
    p.lay('#747774', (.35 + .65 * top) * shine * (.10 + .26 * own) * step(grain, .35, .65), .5)      # charcoal shines like slate
    p.lay('#070605', crack * .74)
    return crack


@makes('burnt_siding')
def burnt_siding(k):
    """The same boards after a fire: charcoal, cracked like a hide, ash on each lap; where the flames went through one looks into the wall. Beside boards
    that did not burn it begins with those boards themselves, then they are scorched, then black."""
    p = Paint(8, 8, 'burnt siding')
    n, bay = (p.y // 8).astype(int), (p.x // 64).astype(int)
    r = p.rng('boards').random((3, 32, 4))
    own, luck = r[0][n, bay], r[1][n, bay]
    y = p.y % 8
    crack = charred(p, 'boards')
    heat = p.cloud(74, 'heat', octaves=3)                               # where it burnt less the wood is still there
    lick = p.cloud(9, 'lick', octaves=4)
    f = heat + (lick - .5) * .30 + (own - .5) * .20
    q = np.quantile(f, .13)
    brown = step(f, q, q - .012)
    grain = np.sin((p.y + p.cloud(26, 'bend', octaves=2, stretch=.4) * 5 + luck * 60) * 2.2) * .5
    p.lay(SCORCH, brown * .96, np.clip(.40 - (q - f) * -2.2 + grain * .13 + (p.cloud(4, 'g', octaves=3, stretch=.15) - .5) * .5, 0, 1))
    p.lay(CHAR, brown * step(p.cloud(7, 'blister', octaves=3, stretch=.5), .56, .66) * .6, .4)
    p.lay(ASH, step(np.abs(f - q - .006), .012, .003) * .62, np.clip(.45 + (p.cloud(3, 'rim', octaves=2) - .5) * .8, 0, 1))
    # the laps: eaten ragged at their lower edges, ash lying on each
    p.lift((own - .5) * .085)
    ragged = p.cloud(5.5, 'eaten', octaves=4) * 3.8
    under = step(y, 8.9 - ragged, 9.3 - ragged)
    p.lay('#080706', np.maximum(under, step(y, 6.9, 7.5)) * .9)
    p.lift(-step(y, 4.8, 7.6) * .07 + step(y, 1.5, .5) * .05)
    lying = step(y + (p.cloud(6, 'lying', octaves=3) - .5) * 5.4, 2.0, .2)
    p.lay(ASH, lying * step(p.cloud(17, 'ash', octaves=3), .44, .62) * .66, np.clip(.30 + (p.cloud(1.8, 'al', octaves=2) - .5) * .9, 0, 1))
    white = p.cloud(22, 'white', octaves=5)
    p.lay(ASH, step(white, .60, .78) * (1 - crack) * (1 - brown) * .46, np.clip(.4 + (p.cloud(2, 'wl', octaves=2) - .5) * .8, 0, 1))      # burnt white in places
    # battens: thin sticks of charcoal, one fallen off that kept the wood behind it brown
    for x in range(0, 256, 64):
        d = np.abs((p.x - x + 128) % 256 - 128)
        nib = p.cloud(5, 'nib', x, octaves=3) * 1.9
        if x == 128:
            m = step(d, 2.4, 2.0)
            p.lay(SCORCH, m * .9, np.clip(.62 + (p.cloud(4, 'g', x, octaves=3, stretch=6) - .5) * .7, 0, 1))
            p.lay(ASH, step(np.abs(d - 2.3), .5, .2) * .5, .3)
            for y0 in range(12, 256, 32):
                p.lay(RUST, p.disc(x, y0, .7, .3) * .9, .5)
            continue
        m = step(d, 2.9 - nib, 2.5 - nib)
        p.lift(-np.clip(p.shift(m, 1.3, .4) - m, 0, 1) * .10)
        p.lay(CHAR, m, np.clip(.44 + (p.cloud(4, 'bat', x, octaves=3, stretch=3) - .5) * .8, 0, 1))
        p.lift(-m * step((p.y + p.cloud(6, 'cut', x, octaves=2) * 6) % 5, .8, .3) * .10)
        p.emboss(m, .07, .05)
    # burnt through: the dark inside, a stud and laths across it, the broken ends of the boards pale with ash
    for i, (x, row, w, rows) in enumerate(((22, 4, 30, 2), (150, 2, 26, 1), (208, 12, 30, 3), (84, 17, 28, 2), (140, 25, 36, 1), (12, 27, 20, 1))):
        y0, h = row * 8, rows * 8
        edge = np.hypot(np.maximum(np.abs(p.x - x - w / 2) - w / 2 + 6, 0) / 6, np.maximum(np.abs(p.y - y0 - h / 2) - h / 2 + 2.4, 0) / 2.4) + (p.cloud(6, 'hole', i, octaves=4) - .5) * 1.1
        near_ = (np.abs(p.x - x - w / 2) < w) * (np.abs(p.y - y0 - h / 2) < h)
        m = step(edge, 1.0, .9) * near_
        p.lay(ASH, step(edge, 1.36, 1.1) * near_ * .75, np.clip(.5 + (p.cloud(2, 'ha', i, octaves=2) - .5) * .9, 0, 1))
        p.lay(SCORCH, step(edge, 1.75, 1.4) * step(edge, 1.25, 1.4) * near_ * .55, .35)
        p.lay('#0c0b0a', m)
        stud = step(np.abs(p.x - x - w * .55), 2.6, 2.2) * m
        p.lay(CHAR, stud * .9, np.clip(.42 + (p.cloud(4, 'stud', i, octaves=3, stretch=3) - .5) * .7, 0, 1))
        lath = step(np.abs((p.y - y0 - 3) % 8 - 2), 1.0, .6) * m * (1 - stud) * step(p.cloud(12, 'lath', i, octaves=2), .36, .42)
        p.lay(LATH, lath * .75, .12)
        p.lift(-step(p.y - y0, 4, 0) * m * .05)
    drips(p, 'wet', 22, (24, 80), (2, 6), .28, Tone('#100f0e', '#1d1b19'), .5, 1.5)
    drips(p, 'grey', 16, (16, 60), (1, 3.4), .20, ASH, .3, 1.0)
    id = 'burnt_siding'
    textures = {'side': tex(k, id, p), 'board': at(k, 'town_wood_siding'), 'cap': tex(k, f'{id}_up', _burnt_top()),
                'rim0': tex(k, f'{id}_rim', singed(0)), 'rim1': tex(k, f'{id}_rim_2', singed(1))}
    parts = []
    for m, t in enumerate(('#rim0', '#rim1')):                          # by where the battens stand
        for axis, faces in (('x', (('north', 1), ('south', 0))), ('z', (('west', 0), ('east', 1)))):
            for f, flip in faces:
                turn = [axis, 2, (m + flip) % 2]
                parts += [*inlaid(f, 'side', 'board', lambda t_, m=m: unburnt(t_, m), turn), {'every': turn, 'elements': coat({f: t})}]
    parts = [q for i, q in enumerate(parts) if q not in parts[:i]]      # what has no border is the same for both
    model(k, id, textures, {'side': (8, 8), 'board': (8, 8), 'cap': (4, 4), 'rim0': 'joined', 'rim1': 'joined'}, [cube({'up': '#cap', 'down': '#cap'}), *coat({f: '#side' for f in SIDES}, -OVER)], parts=parts, clear=True)
    k.state(id, {'': id}, False)
    wall(k, id)
    burnt = {(x, y) for x in range(2, 7) for y in range(1, 5)} | {(3, 0), (4, 0), (7, 3), (7, 4), (1, 4)}
    k.show('burnt_siding in its wall', *[(id if (x, y) in burnt else 'town_wood_siding', x, y, 0) for x in range(9) for y in range(5)])


def _burnt_top() -> Paint:
    p = Paint(4, 4, 'burnt top')
    charred(p, 'top')
    p.lay(ASH, step(p.cloud(12, 'ash', octaves=4), .42, .72) * .6, np.clip(.35 + (p.cloud(2, 'al', octaves=2) - .5) * .9, 0, 1))
    return p


def unburnt(t: float, half: int) -> float:
    """How far in from a burnt block's border the boards are still there."""
    return border(t, 1.5, .9, half)


def singed(half: int) -> Paint:
    """What lies over the border of the burnt boards wherever something else is beside them, as a joined set: on the boards that are still there nothing but
    licks of brown, then wood scorched brown and black, then ash and nothing (the charcoal shows). {@code half}: whether a batten stands on the
    block's left border (0) or its right one."""
    p = Paint(4, 4, 'singed', half, wrap=False)
    r = p.res
    u, w = p.x % r, p.y % r
    same = lambda key, cell, **kw: np.tile(noise(r * SS, r * SS, cell * SS, 'singed', half, key, **kw), (4, 4))
    far, off = into(p, lambda t: unburnt(t, half))
    speck = same('speck', 1.9, octaves=2)
    lick = same('lick', 8, octaves=4, rough=.6, stretch=.5)
    row = np.tile(np.repeat(p.rng('row').random(4), 8 * SS), 4)[:, None]  # each board took it in its own way
    m = far + (row - .5) * 2.4
    outer = far + (lick - .42) * 11 + (row - .5) * 2                     # tongues of brown over what is left of the boards; from the line on in, all of it
    keep = np.maximum(step(far, -.6, -.3), step(outer, -.2, .1) * step(off, .4, 1.2)) * np.maximum(step(m + (lick - .5) * 8, 5.0, 4.7), step(m, 8.5, 8.2) * step(speck, .56, .61))
    keep = np.where(far > 90, 0, keep)
    grain = np.sin((w + same('bend', 16, octaves=2) * 5) * 2.2) * .5
    p.fill(SCORCH, np.clip(.52 - np.clip(m, -5, 6) * .055 + grain * .12 + (same('g', 4, octaves=3, stretch=.15) - .5) * .45, 0, 1))
    p.lay(CHAR, np.clip(step(m + (lick - .5) * 6, .6, 4.4) * .9 + step(same('spot', 6, octaves=3), .60, .68) * step(m, -2, 1) * .5, 0, .94), np.clip(.45 + (speck - .5) * .5, 0, 1))
    p.lay(ASH, step(same('rim', 6, octaves=3), .5, .66) * step(np.abs(m - 4.4), 1.3, .5) * .4, .3)
    y = w % 8
    p.lift(step(y, 1.3, .4) * .05 - step(y, 6.0, 7.8) * .15)
    x = u if half == 0 else r - u
    bat = step(x, 2.4, 2.1) * step(m, 4.4, 3.4)
    p.lift(-step(x, 3.6, 2.4) * (1 - bat) * .10)
    p.lay(SCORCH, bat * .8, np.clip(.50 - np.clip(m, 0, 4) * .1 + (same('bat', 4, octaves=3, stretch=5) - .5) * .6, 0, 1))
    p.lift(step(np.abs(x - 2.1), .6, .2) * bat * -.08)
    return p.cut(1 - keep)


@makes('burnt_beam')
def burnt_beam(k):
    """What fire leaves of a beam: thinner than it was, its corners gone, waisted where it burnt longest; at an end one sees that its heart is still wood."""
    s = Solid('burnt_beam', along='y', ground=False, dirt=.6)
    ring = [(4.3, 3.1), (11.2, 3.0), (12.9, 4.5), (13.0, 11.0), (11.5, 12.9), (4.9, 13.0), (3.1, 11.6), (3.0, 4.9)]

    def at_(y, by, shift=(0, 0)):
        return [(8 + (x - 8) * by + shift[0], y, 8 + (z - 8) * by + shift[1]) for x, z in ring]
    waists = (((5.2, .985, (.1, -.1)), (10.6, .955, (.2, .1))), ((4.4, .99, (-.1, .1)), (11.8, .975, (-.1, -.1))), ((6.8, .94, (-.1, .2)), (12.0, .985, (.1, .1))))
    for v, mid in enumerate(waists):
        with s.only(every=('y', 3, v)):
            rings = [at_(0, 1)] + [at_(y, by, sh) for y, by, sh in mid] + [at_(16, 1)]
            for i, (lo, hi) in enumerate(zip(rings, rings[1:])):
                for j in range(8):
                    a, b = j, (j + 1) % 8
                    s.quad([hi[b], lo[b], lo[a], hi[a]], 'char', name=f'beam {v} {i} {j}')
                    pa = s.patches[-1]                                  # its paint goes round the beam and on along it, three blocks long
                    round_ = sum(math.dist(ring[n], ring[(n + 1) % 8]) for n in range(j + 1, 8)) * 2
                    pa.offset = (round_ - pa.p @ pa.u / np.linalg.norm(pa.u) * 2 - seed_of('char', *(round(float(c), 1) + 0.0 for c in pa.n)) % 61,
                                 ((2 - v) * 16 + 16 - hi[0][1]) * 2 - pa.p @ pa.v / np.linalg.norm(pa.v) * 2 - seed_of('burnt_beam', 'char') % 53)
    for side, y, order in (('up', 16, 1), ('down', 0, -1)):
        c = at_(y, 1)
        for part in ((0, 1, 2, 7), (7, 2, 3, 6), (6, 3, 4, 5)):         # always there: what goes on beyond may be a beam across this one
            q = [c[i] for i in part]
            q = q if order < 0 else q[::-1]
            s.quad(q, 'char', name=f'end {side} {part}')
        with s.only(**{side: False}):
            s.cyl('y', (8.1, 7.9), 3.5, y + (.12 if order > 0 else -.12) - (.1 if order > 0 else 0), y + (.12 if order > 0 else -.12) + (0 if order > 0 else .1), 'char', sides=9,
                  caps=(order < 0, order > 0), cap=_heart, detail=1.5, hollow=True)
    arms(s, 3.6, 12.4, 3.6, 'char')
    s.bake(_mats)
    k.solid('burnt_beam', s)
    axis_states(k, 'burnt_beam', 'burnt_beam')
    k.shape('burnt_beam', [(3, 0, 3, 13, 16, 13)])
    k.item('burnt_beam', s, 'burnt_beam')
    k.show('burnt_beam', *[('burnt_beam[axis=y,waterlogged=false]', 0, y, 0) for y in range(4)], *[('burnt_beam[axis=x,waterlogged=false]', x, 4, 0) for x in range(-1, 4)])


def arms(s: Solid, lo: float, hi: float, to: float, look: str, detail: float = 1) -> None:
    """What joins a thing that runs along an axis to one beside it that runs another way: from its sides to the block's border, or a post would end
    in the air under the beam it carries. Two that run side by side have a rung between them."""
    for side, axis, y in (('west', 'z', 16 - to), ('east', 'z', 0), ('north', 'x', 0), ('south', 'x', 16 - to)):
        with s.only(**{side: True}), s.turned((axis, 90, (8, 8, 8))):     # drawn upright and laid down, so that its grain runs along it
            s.box((lo, y, lo), (hi, y + to, hi), look, skip=('up', 'down'), detail=detail, name=f'arm {side}', on=lambda p: p.lift(-.03))


def _heart(p: Paint) -> None:
    c = p.w / 2
    r_, a = np.hypot(p.x - c, p.y - c) + (p.cloud(8, 'round', octaves=3) - .5) * 2.4, np.arctan2(p.y - c, p.x - c)
    p.fill(SCORCH, np.clip(.62 + np.sin(r_ * 2.1) * .10 - r_ / c * .28 + (p.cloud(3, 'g', octaves=2) - .5) * .2, 0, 1))
    for i, (t, long) in enumerate(((.7, .95), (3.4, .6), (4.6, .35))):    # one long split through the heart, two short ones: not a star
        p.lay('#0d0c0b', p.crack(c * .92, c * 1.06, c * long, math.degrees(t), 'star', i, width=.7, wander=.25, fork=.1) * .85)
    p.lay(ASH, step(r_, c * .70, c * .82) * .7, .5)
    p.lay(CHAR, step(r_, c * .80, c * .92), .35)


def axis_states(k, id: str, upright: str, level: str | None = None) -> None:
    """The states of a thing that runs along an axis and is drawn upright; {@code level}: another model for when it lies."""
    m, lying = at(k, upright), at(k, level or upright)
    k.raw_state(id, {'variants': {'axis=x': {'model': lying, 'x': 90, 'y': 90}, 'axis=y': {'model': m}, 'axis=z': {'model': lying, 'x': 90}}})


# --- posts


@makes('timber_post')
def timber_post(k):
    """A slim post under an eave: one piece of cedar gone grey, split down one side, on its stone; brackets nailed on where it meets the beam."""
    def post(foot: bool) -> Solid:
        s = Solid('timber_post' if foot else 'timber_post_level', along='y', ground=False)

        def grain(face):
            def on(p):
                p.lift((p.cloud(9, 'shade', face, octaves=3, stretch=4) - .5) * .07)
                if face == 'north':
                    c = p.crack(p.w * .58, 0, p.h * 1.1, 90, 'check', width=.8, wander=.05, fork=0)
                    p.lift(-c * .20), p.lift(np.clip(p.shift(c, .8, 0) - c, 0, 1) * .05)
                if face == 'west':
                    p.lift(-p.crack(p.w * .35, p.h * .2, p.h * .5, 90, 'check w', width=.6, wander=.06, fork=0) * .15)
            return on
        s.box((6, 0, 6), (10, 16, 10), 'cedar', on={f: grain(f) for f in SIDES}, skip=('up', 'down'), detail=2)
        for side, y0, y1 in (('up', 15.9, 16), ('down', 0, .1))[:1 if foot else 2]:
            with s.only(**{side: False}):
                s.box((6, y0, 6), (10, y1, 10), 'cedar', on={side: lambda p: _rings(p)}, only=(side,), detail=2, hollow=True)
        with s.only(up=False):                                          # where it is nailed to what it carries
            for f, lo, hi in (('west', (5.75, 9.5, 7.2), (6, 15.2, 8.8)), ('east', (10, 9.5, 7.2), (10.25, 15.2, 8.8))):
                s.box(lo, hi, 'strap', on={f: lambda p: [bolt(p, p.w / 2, y, .8, RUST) for y in (3, p.h / 2, p.h - 3)] and None}, skip=('up',), detail=2)
        if foot:
            with s.only(down=False):                                    # damp has climbed the wood; the stone it stands on
                s.box((4.6, 0, 4.4), (11.4, 1.3, 11.5), 'footstone')
                s.box((5.0, 1.3, 4.9), (11.0, 2.2, 11.1), 'footstone', skip=('down',), on={'up': lambda p: p.lay(MOSS, step(p.cloud(7, 'moss', octaves=4), .52, .62) * .85, .45)})
                for f, q in (('north', [(10, 9, 5.95), (10, 2.2, 5.95), (6, 2.2, 5.95), (6, 9, 5.95)]), ('south', [(6, 9, 10.05), (6, 2.2, 10.05), (10, 2.2, 10.05), (10, 9, 10.05)]),
                             ('west', [(5.95, 9, 6), (5.95, 2.2, 6), (5.95, 2.2, 10), (5.95, 9, 10)]), ('east', [(10.05, 9, 10), (10.05, 2.2, 10), (10.05, 2.2, 6), (10.05, 9, 6)])):
                    s.quad(q, 'rot', on=lambda p, f=f: p.cut(step(p.y + (p.cloud(5, 'edge', f, octaves=3) - .5) * 13, p.h * .55, p.h * .5)), detail=2, name=f'damp {f}')
        arms(s, 6, 10, 6, 'cedar', 2)
        return s
    a, b = post(True), post(False)
    a.bake(_mats), b.bake(_mats)
    k.solid('timber_post', a), k.solid('timber_post_level', b)
    axis_states(k, 'timber_post', 'timber_post', 'timber_post_level')
    k.shape('timber_post', [(6, 0, 6, 10, 16, 10)])
    k.item('timber_post', a, 'timber_post')
    k.show('timber_post', *[('timber_post[axis=y,waterlogged=false]', 0, y, 0) for y in range(3)], *[('timber_post[axis=x,waterlogged=false]', x, 3, 0) for x in (-1, 0, 1)])


def _rings(p: Paint) -> None:
    r_ = np.hypot(p.x - p.w * .4, p.y - p.h * .55)
    p.lift(np.sin(r_ * 2.4) * .05 - .03)
    p.lift(-p.crack(p.w * .4, p.h * .55, p.w * .6, 20, 'heart', width=.7, wander=.1, fork=0) * .16)


@makes('steel_post')
def steel_post(k):
    """The pipe that holds up an outside stair or a carport: grey-green paint, coat over coat, rust coming through at the foot; a plate at either end."""
    def post(foot: bool) -> Solid:
        s = Solid('steel_post' if foot else 'steel_post_level', along='y', ground=False)

        def coat(p):
            x = p.x / p.around * 2 * math.pi if hasattr(p, 'around') else p.x / p.w * 2 * math.pi
            p.lift(np.cos(x - 1.0) * .03)
        s.cyl('y', (8, 8), 1.6, 0, 16, 'postpaint', sides=8, caps=(False, False), on=coat, detail=2)
        with s.only(every=('y', 4, 2)):                                 # a joint: the sleeve and its weld
            s.cyl('y', (8, 8), 1.95, 6.6, 9.0, 'postpaint', sides=8, detail=2, hollow=True, on=lambda p: p.lay(RUST, step(np.minimum(p.y, p.h - p.y), 1.6, .4) * .75, .4))
        with s.only(up=False):
            s.box((5, 15.3, 5), (11, 16, 11), 'postpaint', detail=2, on={'down': lambda p: bolts(p, 2.2, r=.9)})
        if foot:
            with s.only(down=False):
                s.box((4.7, 0, 4.7), (11.3, .7, 11.3), 'postrust', detail=2, on={'up': lambda p: bolts(p, 2.4, r=1.1)})
                for a in (45, 135, 225, 315):                           # ribs from the plate to the pipe
                    with s.turned(('y', a, (8, 8, 8))):
                        s.quad([(9.4, 3.6, 8), (9.4, .7, 8), (11.6, .7, 8), (9.7, 3.6, 8)], 'postrust', both=True, detail=2, name=f'rib {a}')
                s.cyl('y', (8, 8), 1.72, .7, 6.2, 'postrust', sides=8, caps=(False, False), detail=2, hollow=True,
                      on=lambda p: p.cut(step(p.h - p.y + (p.cloud(5, 'climb', octaves=4) - .5) * 13, p.h * .56, p.h * .62)))
        else:
            with s.only(down=False):
                s.box((5, 0, 5), (11, .7, 11), 'postpaint', detail=2, on={'up': lambda p: bolts(p, 2.2, r=.9)})
        for side, axis, a, b in (('west', 'x', 0, 7), ('east', 'x', 9, 16), ('north', 'z', 0, 7), ('south', 'z', 9, 16)):     # welded to the one beside it
            with s.only(**{side: True}):
                s.cyl(axis, (8, 8), 1.6, a, b, 'postpaint', sides=8, caps=(False, False), detail=2, name=f'arm {side}')
                weld = (a, a + .9) if a else (b - .9, b)
                s.cyl(axis, (8, 8), 1.95, *weld, 'postrust', sides=8, caps=(a > 0, a == 0), detail=2, hollow=True, name=f'weld {side}')
        return s
    a, b = post(True), post(False)
    a.bake(_mats), b.bake(_mats)
    k.solid('steel_post', a), k.solid('steel_post_level', b)
    axis_states(k, 'steel_post', 'steel_post', 'steel_post_level')
    k.shape('steel_post', [(6.5, 0, 6.5, 9.5, 16, 9.5)])
    k.item('steel_post', a, 'steel_post')
    k.show('steel_post', *[('steel_post[axis=y,waterlogged=false]', 0, y, 0) for y in range(4)], *[('steel_post[axis=x,waterlogged=false]', x, 4, 0) for x in (-1, 0, 1)])


# --- boards indoors


BOARDS = Tone('#231f1a', '#3a332b', '#51483d', '#6a5f51', '#857a69')     # smoked and trodden: browner than what the weather has silvered, never red
UNDERFOOT = Tone('#544b40', '#746a5b', '#8f8574')


def planks(p: Paint, a: np.ndarray, b: np.ndarray, wide: float, long: float, key: str, t: float = .5, joints: bool = True) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Old boards that run along {@code a}, {@code wide} texels each across {@code b}: each its own shade and grain, the odd one split. Gives how far
    each texel is into its board, and two numbers of the board's own."""
    na, nb = round(p.w / long), round(p.w / wide)
    row = np.floor(b / wide).astype(int) % nb
    r = p.rng('planks', key).random((6, nb, na))
    set_on = p.rng('planks on', key).integers(0, max(1, int(long // 8)), nb)[row] * 8
    col = np.floor((a + set_on) / long).astype(int) % na
    if not joints:                                                      # one length: no seam where the next begins
        col = col * 0
    own, grain, luck = r[0][row, col], r[1][row, col], r[2][row, col]
    u, v = (a + set_on) % long, b % wide
    flip = a is p.y                                                     # clouds are drawn out along x or y
    n = lambda cell, name, k_, octaves=4: p.cloud(cell, name, key, octaves=octaves, stretch=1 / k_ if not flip else k_)
    bend = n(24, 'bend', 2.6, 2) * 5 * (1 + (grain > .7))
    wave = np.sin((v + bend + grain * 60) * 1.9) * .5 + np.sin((v + bend * 1.7 + grain * 95) * .85) * .5
    fine = n(3.0, 'fine', 9, 3)
    p.fill(BOARDS, np.clip(t + (own - .5) * .34 + wave * .085 + (fine - .5) * .34, 0, 1))
    p.lay('#6b6557', np.clip(luck * 1.4 - .75, 0, 1) * .4)               # some gone grey
    p.lay('#4c3b2c', np.clip(.26 - luck, 0, 1) * 1.5)                    # one still warm from its varnish
    p.lift(-step(n(5, 'pores', 14, 2), .70, .84) * .05)
    gap = np.maximum(step(np.minimum(v, wide - v), .62, .3), step(np.minimum(u, long - u), .5, .25) * joints)
    p.lift(step(v, 1.5, .7) * (1 - gap) * .04 - step(wide - v, 1.6, .6) * (1 - gap) * .06)
    p.lay('#17140f', gap * .82)
    if joints:
        for e in (2.6, long - 2.6):                                     # a nail at each end, with its spot of rust
            d = np.hypot(u - e, v - wide * (.3 + .4 * (luck > .5)))
            p.lay(RUST, step(d, 1.7, .5) * .22, .3)
            p.lay('#1d1a17', step(d, .6, .3) * .7)
    return v, own, luck


def splits(p: Paint, key: str, places, along: str = 'x') -> None:
    """Boards that have opened along their grain."""
    for i, (x, y, n) in enumerate(places):
        c = p.crack(x, y, n, 1 if along == 'x' else 91, 'split', key, i, width=.5, wander=.05, fork=0)
        p.lift(-c * .16)
        p.lift(np.clip(p.shift(c, .5, .5) - c, 0, 1) * .05)


def tread(way: str) -> Paint:
    """The steps from above, for stairs that climb that way: one thick board each, its front edge worn round and pale in the middle of where feet fell, dust
    in the corner behind them."""
    p = Paint(4, 4, 'tread', way)
    along = 'x' if way in ('south', 'north') else 'y'
    a, b = (p.x, p.y) if along == 'x' else (p.y, p.x)
    b = b if way in ('south', 'east') else 128 - b                      # from the front of the step back
    v, own, luck = planks(p, a, b, 16, 64, 'tread', .48, joints=False)
    long = lambda cell, name, k_=2.5: p.cloud(cell, name, octaves=4, stretch=1 / k_ if along == 'x' else k_)
    feet = step(long(30, 'feet', 1.4), .34, .62)
    p.lay(UNDERFOOT, step(v, 11, 3) * feet * .62, np.clip(.45 + (long(4, 'rub', 6) - .5) * .9, 0, 1))
    p.lift(step(v, 2.6, 1.0) * (.045 + feet * .05) - step(v, .9, .2) * .10)
    chip = step(v + (long(3.4, 'chip', 1.2) - .5) * 9, .6, -.4)         # splinters gone from the edge
    p.lay('#2b251e', chip * .7)
    p.lay(UNDERFOOT, np.clip((p.shift(chip, 0, .9) if along == 'x' else p.shift(chip, .9, 0)) - chip, 0, 1) * .5, .8)
    dust = step(v + (long(9, 'dust', 1.5) - .5) * 9, 9, 15.5)
    p.lay(DUST, dust * .5, np.clip(.35 + (p.cloud(2.4, 'dl', octaves=3) - .5) * .9, 0, 1))
    p.lift(-step(v, 13.6, 16) * .09)
    p.lay(DUST, p.patches(.5, 24, 'film', edge=.7) * .20, .5)
    p.lift(-p.spots('dent', count=26, size=(.4, .9)) * .06)
    splits(p, way, ((20, 25, 22), (84, 74, 26)) if along == 'x' else ((25, 20, 22), (74, 84, 26)), along)
    return p


def riser(under: bool) -> Paint:
    """What closes the steps in front ({@code under} the nose of the one above: dark there, scuffed by toes) and at their sides: the board's edge two
    sixteenths high, and the board below it."""
    p = Paint(4, 2, 'riser', under)
    planks(p, p.x, p.y, 16, 64, 'riser', .36 if under else .40, joints=False)
    v = p.y % 16
    edge = step(v, 4.2, 3.8)
    fine = p.cloud(2.6, 'edge', octaves=3, stretch=.2)
    p.lay(BOARDS, edge, np.clip(.62 + (fine - .5) * .6 + (p.cloud(18, 'worn', octaves=2, stretch=.6) - .5) * .5, 0, 1))
    p.lift(edge * (step(v, 1.7, .5) * .05 - step(v, 2.5, 3.8) * .10))
    p.lift(-step(np.abs(v - 4.3), .6, .2) * .16)
    if under:
        p.lift(-step(v, 9.5, 4.4) * (1 - edge) * .13)
        toes = p.cloud(7, 'toes', octaves=3, stretch=.5)
        p.lay(UNDERFOOT, step(toes, .56, .8) * step(v, 8, 12) * .3, .45)
        for i in range(9):                                              # toes knocked it
            g = p.rng('kick', i)
            p.lift(p.crack(g.random() * p.w, 10 + 16 * g.integers(0, 4) + g.random() * 3, 2 + g.random() * 5, g.uniform(-14, 14), 'kick', i, width=.5, wander=.1, fork=0) * .10)
    else:
        p.lift(-step(v, 7, 4.4) * (1 - edge) * .06)
    p.lay(DUST, step(v + (p.cloud(8, 'dusty', octaves=3) - .5) * 5, 13, 16) * .4, .4)
    p.lift(-step(v, 15.2, 15.9) * .08)
    drips(p, 'wet', 7, (4, 12), (1.5, 5), .22, DAMP, .4, 1.2)
    splits(p, 'riser', ((30, 11, 16), (90, 25, 20)))
    return p


def in_the_shade() -> Paint:
    """The strip of floor before the foot of a step, under its nose."""
    p = Paint(2, 2, 'in the shade').fill(Tone('#14110e', '#231e19', '#342d26'), .45)
    p.lift((p.cloud(4, 'g', octaves=3) - .5) * .08)
    return p


def floorboards() -> Paint:
    """The same boards laid as a floor: a hand wide, butted here and there, polished along the way people went, dust everywhere else."""
    p = Paint(8, 8, 'floorboards')
    v, own, luck = planks(p, p.x, p.y, 8, 64, 'floor', .48)
    p.lift((p.cloud(60, 'broad', octaves=2) - .5) * .05)
    went = step(np.abs(p.cloud(90, 'went', octaves=2) - .5), .10, .03)
    p.lay(UNDERFOOT, went * .34, np.clip(.5 + (p.cloud(4, 'rub', octaves=3, stretch=.2) - .5) * .8, 0, 1))
    p.lay(DUST, step(p.cloud(26, 'dust', octaves=4), .45, .85) * (1 - went) * .42, np.clip(.4 + (p.cloud(2.4, 'dl', octaves=2) - .5) * .7, 0, 1))
    p.lay(DAMP, p.patches(.10, 34, 'wet', edge=.12) * .42, .3)           # the roof leaked: a dark stain, its tide mark
    p.lay(LIME, (p.patches(.115, 34, 'wet', edge=.02) - p.patches(.10, 34, 'wet', edge=.02)).clip(0, 1) * .16, .4)
    low = step(p.rng('low').random((32,))[np.floor(p.y / 8).astype(int)], .93, .94) * step(p.x, 90, 91) * step(p.x, 150, 149)
    p.lift(-low * .05)
    p.lift(-p.spots('dent', count=70, size=(.3, .9)) * .07)
    splits(p, 'floor', ((30, 52, 34), (150, 116, 40), (214, 20, 30), (96, 204, 36), (12, 228, 24)))
    return p


def wooden_stairs(k, id: str, textures: dict, sheets: dict) -> None:
    """Stairs of boards: each tread stands out a sixteenth over the riser under it. As with roofs there is a model for each way they climb, for the grain
    runs along the step and the sheets do not turn with a block. Made climbing south, or south and east at a corner."""
    def box(x0, z0, x1, z1, y0, y1, look, faces):
        """The upright faces of a box."""
        P = {'north': [(x1, y1, z0), (x1, y0, z0), (x0, y0, z0), (x0, y1, z0)], 'south': [(x0, y1, z1), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1)],
             'west': [(x0, y1, z0), (x0, y0, z0), (x0, y0, z1), (x0, y1, z1)], 'east': [(x1, y1, z1), (x1, y0, z1), (x1, y0, z0), (x1, y1, z0)]}
        on = {'north': z0 == 0, 'south': z1 == 16, 'west': x0 == 0, 'east': x1 == 16}
        return [Face(P[f], look, BY[f], f if on[f] else None) for f in faces]

    def flat(points, y, look, way=1):
        return Face([(x, y, z) for x, z in points], look, (0, way, 0), {(1, 16): 'up', (-1, 0): 'down'}.get((way, y)))
    rect = lambda x0, z0, x1, z1: [(x0, z0), (x1, z0), (x1, z1), (x0, z1)]
    S, E = 'tread:0', 'tread:3'
    base = [flat(rect(0, 0, 16, 16), 0, 'under', -1)]                  # what stands under a step is not drawn: the strip before its riser is the step's own, in the shade
    straight = base + [flat(rect(0, 0, 16, 1), 0, 'shade'), flat(rect(0, 0, 16, 1), 6, 'under', -1), flat(rect(0, 8, 16, 9), 14, 'under', -1),
                       flat(rect(0, 0, 16, 9), 8, S), flat(rect(0, 8, 16, 16), 16, S)]
    straight += box(0, 1, 16, 16, 0, 6, 'riser', ['north']) + box(0, 0, 16, 16, 6, 8, 'riser', ['north']) + box(0, 9, 16, 16, 8, 14, 'riser', ['north']) + box(0, 8, 16, 16, 14, 16, 'riser', ['north'])
    for z0, y0, y1 in ((1, 0, 6), (0, 6, 8), (9, 8, 14), (8, 14, 16)):
        straight += box(0, z0, 16, 16, y0, y1, 'side', ['west', 'east'])
    straight += box(0, 0, 16, 16, 0, 16, 'side', ['south'])
    outer = base + [flat(rect(0, 0, 16, 1), 0, 'shade'), flat(rect(0, 1, 1, 16), 0, 'shade'), flat(rect(0, 0, 16, 1), 6, 'under', -1), flat(rect(0, 1, 1, 16), 6, 'under', -1),
                    flat(rect(8, 8, 16, 9), 14, 'under', -1), flat(rect(8, 9, 9, 16), 14, 'under', -1),
                    flat([(0, 0), (16, 0), (16, 9), (9, 9)], 8, S), flat([(0, 0), (9, 9), (9, 16), (0, 16)], 8, E),
                    flat([(8, 8), (16, 8), (16, 16)], 16, S), flat([(8, 8), (16, 16), (8, 16)], 16, E)]
    for lo, y0, y1 in ((1, 0, 6), (0, 6, 8), (9, 8, 14), (8, 14, 16)):
        outer += box(lo, lo, 16, 16, y0, y1, 'riser', ['north', 'west']) + box(lo, lo, 16, 16, y0, y1, 'side', ['south', 'east'])
    inner = base + [flat(rect(0, 0, 1, 1), 0, 'shade'), flat(rect(0, 0, 1, 1), 6, 'under', -1), flat(rect(0, 8, 9, 9), 14, 'under', -1), flat(rect(8, 0, 9, 8), 14, 'under', -1),
                    flat([(0, 0), (9, 9), (0, 9)], 8, S), flat([(0, 0), (9, 0), (9, 9)], 8, E),
                    flat([(0, 8), (8, 8), (16, 16), (0, 16)], 16, S), flat([(8, 0), (16, 0), (16, 16), (8, 8)], 16, E)]
    inner += box(0, 0, 16, 16, 6, 8, 'side', ['north', 'west']) + box(0, 0, 16, 16, 0, 16, 'side', ['south', 'east'])
    inner += box(1, 0, 16, 16, 0, 6, 'side', ['north']) + box(0, 1, 16, 16, 0, 6, 'side', ['west']) + box(0, 1, 1, 16, 0, 6, 'riser', ['north']) + box(1, 0, 16, 1, 0, 6, 'riser', ['west'])   # where the shade under both noses meets
    for c, y0, y1 in ((9, 8, 14), (8, 14, 16)):
        inner += box(0, c, c, 16, y0, y1, 'riser', ['north']) + box(c, 0, 16, c, y0, y1, 'riser', ['west'])
        inner += box(0, c, 16, 16, y0, y1, 'side', ['west']) + box(c, 0, 16, 16, y0, y1, 'side', ['north'])
    ring, corner = ('south', 'west', 'north', 'east'), {}
    for n, way in enumerate(ring):
        for kind, made in (('', straight), ('_inner', inner), ('_outer', outer)):
            faces = [f.turned(n) for f in made]
            for f in faces:
                if ':' in f.look:
                    f.look = 'tread_' + ring[(int(f.look[-1]) + n) % 4]
            used = {f.look for f in faces}
            name = f'{id}{kind}_{way}'
            model(k, name, {'particle': textures['floor'], **{t: v for t, v in textures.items() if t in used}}, {t: v for t, v in sheets.items() if t in used},
                  quads=grouped(faces)[0], item=id if not kind and way == 'east' else '')
            if kind:
                corner[kind, frozenset((way, ring[(n + 3) % 4]))] = name
    pick = ('floor', 'side', 'under')
    stairs_under(k, id, {t: textures[t] for t in pick}, {t: sheets[t] for t in pick}, '#side', '#floor', '#under')
    stair_states(k, id, corner)


@makes('town_wood_stairs', 'town_wood_slab')
def town_wood_stairs(k):
    """Stairs and floors of an old wooden house: thick dark boards, dusty, worn pale where they were trodden."""
    textures = {'floor': tex(k, 'town_wood_slab', floorboards()), 'riser': tex(k, 'town_wood_stairs_riser', riser(True)), 'side': tex(k, 'town_wood_stairs_side', riser(False)),
                'under': at(k, 'town_roof_boards'), 'shade': tex(k, 'town_wood_stairs_shade', in_the_shade()), **{f'tread_{w}': tex(k, f'town_wood_stairs_{w}', tread(w)) for w in ('south', 'west', 'north', 'east')}}
    sheets = {'floor': (8, 8), 'riser': (4, 2), 'side': (4, 2), 'under': (4, 4), 'shade': (2, 2), **{f'tread_{w}': (4, 4) for w in ('south', 'west', 'north', 'east')}}
    wooden_stairs(k, 'town_wood_stairs', textures, sheets)
    pick = ('floor', 'side', 'under')
    faces = {**{f: '#side' for f in SIDES}, 'up': '#floor', 'down': '#under'}
    for name, lo, hi in (('', 0, 8), ('_top', 8, 16), ('_double', 0, 16)):
        model(k, f'town_wood_slab{name}', {t: textures[t] for t in pick}, {t: sheets[t] for t in pick}, [cube(faces, lo=(0, lo, 0), hi=(16, hi, 16))], item='' if name else None)
    k.raw_state('town_wood_slab', {'variants': {f'type={t}': {'model': at(k, f'town_wood_slab{m}')} for t, m in (('bottom', ''), ('top', '_top'), ('double', '_double'))}})
    st = lambda f, x, y, z, shape='straight', half='bottom': (f'town_wood_stairs[facing={f},half={half},shape={shape},waterlogged=false]', x, y, z)
    slab = lambda x, y, z, t='top': (f'town_wood_slab[type={t},waterlogged=false]', x, y, z)
    k.show('town_wood_stairs', *[st('south', x, n, n) for x in range(2) for n in range(3)], *[slab(x, 2, z) for x in range(2) for z in (3, 4)])
    k.show('stairs all round', *[st('south', x, 0, 0) for x in (1, 2)], *[st('north', x, 0, 3) for x in (1, 2)], *[st('east', 0, 0, z) for z in (1, 2)], *[st('west', 3, 0, z) for z in (1, 2)],
           st('south', 0, 0, 0, 'outer_left'), st('west', 3, 0, 0, 'outer_left'), st('east', 0, 0, 3, 'outer_left'), st('north', 3, 0, 3, 'outer_left'), *[slab(x, 0, z, 'double') for x in (1, 2) for z in (1, 2)])
    k.show('stairs in a corner', st('east', 1, 0, 0), st('south', 0, 0, 1), st('south', 1, 0, 1, 'inner_left'), st('south', 0, 1, 1, half='top'), st('east', 1, 1, 0, half='top'))
    k.show('town_wood_slab', *[slab(x, 0, z, 'bottom') for x in range(6) for z in range(6)])


def tin(key: str, coat: Tone, rust: float, bw: int = 8, bh: int = 8, pitch: float = 4, wide: float = 32, long: float = 64) -> Paint:
    """A wall of corrugated sheets, each nailed up at another time: its own shade, its own rust; some never painted."""
    p = Paint(bw, bh, 'tin', key)
    off = (p.x // wide).astype(int)
    r = p.rng('sheets')
    nx, ny = round(p.w / wide), round(p.h / long)
    drop = r.choice([0, 0, 0, 3, 8, 20], nx)                            # hung in courses, more or less
    col = off % nx
    y = p.y + drop[col] + 5
    row = (y // long).astype(int) % ny
    own, old, kind = r.random((3, ny, nx))[:, row, col]
    v = y % long
    p.fill(coat, .52)
    p.lay(Tone('#4d5453', '#6f7674', '#8e938e', '#a9aca4'), (kind > .84) * 1.0, .5)     # one of another roof, bare zinc
    p.lift((own - .5) * .075)
    p.lift((p.cloud(40, 'fade', octaves=3) - .5) * .05)
    p.lay(LIME, p.cloud(18, 'chalk', octaves=3, stretch=3) * .14, .3)
    # rust: from the laps and the nails down, eating whole sheets where it has had time
    n = p.cloud(12, 'rust', octaves=5, rough=.58, stretch=2.6)
    f = n * .75 + (1 - v / long) * .22 + (old - .5) * .40 + step(v, 7, 0) * .15
    q = np.quantile(f, 1 - rust)
    p.lay(Tone('#6d4a36', '#94694d', '#b18a6b'), step(f, q - .24, q) * .36, .55)
    p.lay(RUST, step(f, q - .03, q + .05) * .9, np.clip(.62 - (f - q) * .9 + (p.cloud(4, 'rt', octaves=3) - .5) * .5, .08, .9))
    turn = p.x / pitch * 2 * np.pi
    p.lift(np.cos(turn) * .042 + np.clip(np.cos(turn + .9) - .7, 0, 1) * .12 - np.clip(np.cos(turn - 2.2) - .6, 0, 1) * .12)
    # laps: the sheet above over the one below, each sheet's edge over its neighbour's
    p.lift(-step(v, 1.5, .2) * .17 + step(np.abs(v - long + .8), .7, .2) * .07)
    p.lift(-step(p.x % wide, 1.3, .3) * .13)
    for i in range(nx):
        for y0 in (3, long / 2 + 3):
            for j in range(ny):
                for x in np.arange(pitch, wide, pitch * 2):
                    cy = (j * long + y0 - drop[i] - 5) % p.h
                    p.lift(-p.disc(i * wide + x, cy, .6, .3) * .14)
    p.lay(RUST, p.runs('nail', count=int(9 * bw), length=(6, 26), width=(.8, 2)) * .5, .5)
    return p


@makes('town_corrugated_rust')
def town_corrugated_rust(k):
    p = tin('old', Tone('#474c49', '#646964', '#80847d', '#9a9c93'), .55, 16)
    tiered(k, 'town_corrugated_rust', p, None, lambda q: at_foot(q, .6, .25), 'town_corrugated_up')


@makes('town_corrugated_blue')
def town_corrugated_blue(k):
    p = tin('blue', Tone('#353f46', '#4b5a63', '#647680', '#83939a', '#a3aeb0'), .28, 16)
    tiered(k, 'town_corrugated_blue', p, None, lambda q: at_foot(q, .6, .25), 'town_corrugated_up')


@makes()
def sheds(k):
    """The top of a tin wall: the batten and the sheet's folded edge."""
    p = Paint(4, 4, 'tintop').fill(Tone('#4a443c', '#655d50', '#7d7567'), .5)
    wash(p, 1.5)
    p.lift(-p.every(16, 1, 'y') * .1)
    p.lay(RUST, p.patches(.45, 14, 'rust', edge=.2) * .6, .4)
    p.lay(MOSS, p.patches(.1, 10, 'moss', edge=.06) * .8, .4)
    tex(k, 'town_corrugated_up', p)


@makes('town_roof_felt')
def town_roof_felt(k):
    """A flat roof's covering: sheets of green-grey felt, welded where they lap; blisters, dried puddles, moss in the low places."""
    p = Paint(8, 8, 'felt').fill(Tone('#40453f', '#595f58', '#72776e', '#8a8d83', '#a2a397'), .46)
    own = p.rng('sheets').random(8)[(p.x // 32).astype(int)]
    p.lift((own - .5) * .055)
    wash(p, .9)
    p.lift((p.cloud(1.5, 'grain', octaves=1) - .5) * .035)
    for i, (x, y, r) in enumerate(((60, 70, 44), (190, 160, 56), (120, 230, 30))):    # where water stood: a pale rim, dark silt
        d = np.hypot(((p.x - x + 128) % 256 - 128), ((p.y - y + 128) % 256 - 128) * 1.3) / r + (p.cloud(26, 'pond', i, octaves=3) - .5) * .8
        p.lay(Tone('#4b493d', '#625e4e'), step(d, 1, .6) * .4, .5)
        p.lay(LIME, step(np.abs(d - 1), .09, .02) * .28, .4)
    for x in range(0, 256, 32):
        w = x + (p.cloud(20, 'weld', x, octaves=2, stretch=2) - .5) * 1.2
        d = (p.x - w + 128) % 256 - 128
        p.lift(-step(np.abs(d), .8, .3) * .14 + step(np.abs(d - 1.2), .8, .2) * .05)
        p.lift(-step(np.abs(d + 3), 3, 1) * .03)
    for i, (x, y, w, h) in enumerate(((20, 120, 36, 22), (140, 40, 26, 34), (200, 210, 30, 20))):    # patched with tar
        m = p.draw(lambda d, to: d.rounded_rectangle([*to(x, y), *to(x + w, y + h)], 8, fill=255), .4)
        p.lay(Tone('#2f3331', '#454a46', '#5d625c'), m * .8, .5 + (p.cloud(6, 'tar', i, octaves=3) - .5) * .4)
        p.emboss(m, .06, .08)
    for i in range(9):
        g = p.rng('wrinkle', i)
        c = p.crack(g.random() * 256, g.random() * 256, 16 + g.random() * 26, g.choice([85, 95, 10]), i, width=1.0, wander=.12, fork=0)
        p.lift(np.clip(c - p.shift(c, .8, .8), 0, 1) * .08 - np.clip(p.shift(c, .8, .8) - c, 0, 1) * .1)
    # moss along the welds where they hold the dirt, and in broad mats where the roof stays wet
    where = p.cloud(70, 'where', octaves=2)
    weld = step(np.abs((p.x - 1.5 + 16) % 32 - 16), 4.5, 0)
    n = p.cloud(9, 'moss', octaves=5, rough=.62) * .6 + where * .5 + weld * .34
    q = np.quantile(n, .92)
    p.lay(Tone('#3d4132', '#56593f', '#6d6f50'), step(n, q - .10, q) * .45, .4)
    m = step(n, q, q + .04)
    p.lift(-np.clip(p.shift(m, .6, .8) - m, 0, 1) * .06)
    p.lay(MOSS, m * .85, np.clip(.24 + (p.cloud(3, 'ml', octaves=3) - .5) * .7, 0, 1))
    side = concrete(8, 1, 'feltside', form=None, age=1, base=.5)
    m = step(side.y, 9, 8.4)                                            # turned up over the edge, held by a metal strip
    side.lay(Tone('#3f4742', '#59625b', '#737b72'), m, .4 + (side.cloud(12, 'fold', octaves=3) - .5) * .5)
    side.lay(STEEL, side.box(-9, 7.6, 300, 9.2, .2), .6)
    side.lift(-side.box(-9, 9.2, 300, 11, .6) * .14)
    side.lay(RUST, side.runs('strip', count=26, top=9, length=(6, 20), width=(1, 3)) * .5, .5)
    side.lay(DAMP, side.runs('damp', count=20, top=9, length=(8, 23), width=(2, 6)) * .4, .5)
    model(k, 'town_roof_felt', {'side': tex(k, 'town_roof_felt_side', side), 'up': tex(k, 'town_roof_felt', p)}, {'side': (8, 1), 'up': (8, 8)},
          [cube({**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#side'})])
    k.state('town_roof_felt', {'': 'town_roof_felt'}, False)
    k.show('town_roof_felt', *[('town_roof_felt', x, 0, z) for x in range(8) for z in range(8)])


# --- Shop fronts' bands --------------------------------------------------------------------------------------------


def fascia(k, id: str, p: Paint, trim: str) -> None:
    """A band of panels along a roof's edge, one block high: the sheet runs along it; where it ends above and below it is held in a folded metal
    rail that stands out from it, the upper one with a gutter's lip."""
    top = Solid(f'{id}_trim', along='x', ground=False, dirt=1.0, wear=.5)
    top.box((0, 14.5, -1.0), (16, 16, 0), trim, only=('north', 'up', 'down'))
    b = Solid(f'{id}_drip', along='x', ground=False, dirt=1.0, wear=.5)
    b.box((0, 0, -.7), (16, 1.2, 0), trim, only=('north', 'up', 'down'))
    parts = []
    textures = {'side': tex(k, id, p), 'cap': at(k, 'town_wall_top'), 'under': at(k, 'town_wall_under')}
    sheets = {'side': (p.w // 32, 1), 'cap': (8, 8), 'under': (4, 4)}
    for name, one, when in (('trim', top, 'up'), ('drip', b, 'down')):
        one.bake(_mats)
        k._png(f'textures/block/{id}_{name}.png', one)
        textures[name] = at(k, f'{id}_{name}')
        els = one.models('x')[0, 0, 0]['elements']
        for f in SIDES:
            parts.append({'when': {when: False, f: False}, 'elements': [spun(renamed(e, name), f) for e in els]})
        # where two of them meet round a corner
        lo, hi, front = els[0]['from'], els[0]['to'], els[0]['faces']['north']
        u, v, u2, v2 = front['uv']
        bit = {**{a: c for a, c in front.items() if a != 'cullface'}, 'texture': f'#{name}', 'uv': [u, v, num(u + (u2 - u) * -lo[2] / 16), v2]}
        for f, g in (('north', 'east'), ('east', 'south'), ('south', 'west'), ('west', 'north')):
            parts.append({'when': {when: False, f: False, g: False}, 'elements': [spun({'from': [16, lo[1], lo[2]], 'to': [16 - lo[2], hi[1], 0], 'faces': {a: bit for a in ('north', 'east', 'up', 'down')}}, f)]})
    model(k, id, textures, sheets, [cube({**{f: '#side' for f in SIDES}, 'up': '#cap', 'down': '#under'})], parts=parts)
    k.state(id, {'': id}, False)
    k.show(id, *[(id, x, 0, z) for x in range(8) for z in range(3) if z == 0 or x in (0, 7)])


def renamed(e: dict, name: str) -> dict:
    return {**e, 'faces': {f: {**{a: b for a, b in v.items() if a != 'cullface'}, 'texture': f'#{name}'} for f, v in e['faces'].items()}}


def spun(e: dict, to: str) -> dict:
    """An element made for the north side, turned to another."""
    n = {'north': 0, 'east': 1, 'south': 2, 'west': 3}[to]
    lo, hi, faces = e['from'], e['to'], e['faces']
    for _ in range(n):                                                  # a quarter turn, seen from above: north to east
        lo, hi = [16 - hi[2], lo[1], lo[0]], [16 - lo[2], hi[1], hi[0]]
        turned = {'north': 'east', 'east': 'south', 'south': 'west', 'west': 'north', 'up': 'up', 'down': 'down'}
        faces = {turned[f]: ({**v, 'rotation': (v.get('rotation', 0) + (90 if f == 'up' else 270)) % 360} if f in ('up', 'down') else v) for f, v in faces.items()}
    return {**e, 'from': [num(v) for v in lo], 'to': [num(v) for v in hi], 'faces': faces}


@makes('town_fascia_stripes')
def town_fascia_stripes(k):
    """The band of a corner shop: a long lamp box behind sheets of striped plastic, one to a block, sun-bleached and grey with exhaust. One is
    split and the tubes show, one was changed for a plain one."""
    p = Paint(8, 1, 'stripes').fill(Tone('#7f7d70', '#a3a192', '#c0beae', '#d2d0c1'), .62)
    n = (p.x // 32).astype(int)
    plain = n == 5
    fade = p.rng('fade').random(8)[n] * .5 + p.cloud(26, 'fade', octaves=3) * .5
    for y0, y1, c, t in ((5.6, 11, '#a4714f', .55), (13.4, 20.4, '#65796c', .5), (22.6, 24.6, '#a4714f', .5)):
        p.lay(tone(c), p.box(-9, y0, 300, y1, .3) * (.96 - .5 * step(fade, .35, .95)) * np.where(plain, .06, 1), t + (fade - .5) * .35)
    p.lift((p.rng('panel').random(8)[n] - .5) * .035)
    p.lift(np.clip(1 - np.hypot((p.x % 32 - 12) / 26, (p.y - 14) / 15), 0, 1) * .035)      # it still bulges a little
    # split: the box behind, a tube across it
    x0 = 2 * 32
    pts = [(4, 2), (21, 2), (18, 7), (25, 12), (19, 14.5), (21, 21), (14.5, 17), (11, 25), (9, 16), (3.5, 13), (7, 8)]
    hole = p.draw(lambda d, to: d.polygon([to(x0 + x, y) for x, y in pts], fill=255))
    p.lay(Tone('#343835', '#474c47', '#5d625b'), hole, .15 + p.y / 40)
    p.lay(Tone('#7d7f78', '#a2a49b', '#bfc0b6'), hole * p.box(x0, 11.6, x0 + 32, 13.4, .3), .5)
    p.lay(STEEL, hole * p.box(x0 + 19.5, 10.6, x0 + 21.5, 14.6, .2), .55)
    p.lift(-np.clip(hole - p.shift(hole, .8, 1.3), 0, 1) * .10 + np.clip(p.shift(hole, -.6, -.6) - hole, 0, 1) * .10)
    for i, (x, y, a, long) in enumerate(((24, 13, -10, 8), (12, 22, 110, 7), (9, 4, 200, 7), (32 * 4 + 6, 6, 60, 22))):
        x += x0 if i < 3 else 0
        p.lift(-p.crack(x, y, long, a, i, width=.5, wander=.2, fork=.1) * .16)
    grime = p.cloud(9, 'grime', octaves=4)
    p.lay(DAMP, step(p.y, 9, 2) * (.25 + .4 * grime), .55)
    p.lay(DAMP, step(32 - p.y, 7, 2) * (.10 + .5 * step(grime, .4, .9)), .5)
    xs = [32 * i + d for i in range(8) for d in (1.5, 30.5)] + list(p.rng('at').random(14) * 256)
    p.lay(DAMP, p.runs('damp', xs=xs, top=2, length=(10, 29), width=(.8, 3.2)) * .42, .5)
    p.lay(RUST, p.runs('rust', xs=[0, 64, 96, 192, 224, 77, 140], top=2, length=(10, 24), width=(.8, 2.2)) * .55, .55)
    # the strip that covers each joint
    m = p.every(32, 2.6, 'x', 0, .2)
    p.lift(-np.clip(p.shift(m, 1, 0) - m, 0, 1) * .14)
    p.lay(Tone('#4b4f4b', '#6c706a', '#8b8e86'), m, .5 + (p.cloud(4, 'strip', octaves=3) - .5) * .5)
    p.lay(RUST, m * step(p.cloud(8, 'strip rust', octaves=3), .5, .8) * .7, .5)
    fascia(k, 'town_fascia_stripes', p, 'rail:grey')


@makes('town_fascia_red')
def town_fascia_red(k):
    """The edge of a filling station's roof: painted sheet, white over red, that rusts through from the rails that hold it."""
    p = Paint(8, 1, 'fasciared').fill(Tone('#7f7c70', '#a19e91', '#bebbac', '#cfccbd'), .6)
    n = (p.x // 64).astype(int)
    fade = p.rng('fade').random(8)[n] * .45 + p.cloud(24, 'fade', octaves=4) * .55
    red = Tone('#4d2b27', '#6b3d36', '#874f45', '#a06a5c', '#b58a7c')
    p.lay(red, p.box(-9, 13.4, 300, 27.4, .3) * (.95 - .42 * step(fade, .5, .95)), .48 + (fade - .5) * .5)
    p.lay(red, p.box(-9, 9.8, 300, 11.4, .3) * (.9 - .5 * step(fade, .5, .95)), .5)
    p.lift((p.rng('panel').random(8)[n] - .5) * .045 + (p.cloud(34, 'oilcan', octaves=2) - .5) * .05)
    each = np.abs((p.x + 32) % 64 - 32)
    # rust: sheets of it, from above and below and out of the joints, not alike at any two
    where = p.cloud(44, 'where', octaves=2)
    f = p.cloud(8, 'eaten', octaves=5, rough=.6, stretch=1.4) * .62 + where * .42 + np.maximum(step(p.y, 15, 1) * .42, step(32 - p.y, 9, 1) * .34) + step(each, 6, 0) * .10
    q = np.quantile(f, .80)
    p.lay(Tone('#6d4a36', '#8f6850', '#ac8a70'), step(f, q - .20, q) * .42, .6)
    p.lay(RUST, step(f, q, q + .04) * .9, np.clip(.62 - (f - q) * 1.1 + (p.cloud(3, 'rt', octaves=3) - .5) * .5, .1, .92))
    p.lay(RUST, p.runs('weep', count=30, top=2, length=(10, 28), width=(.8, 2.6)) * .5, .55)
    p.lay(DAMP, p.runs('damp', count=24, top=2, length=(8, 30), width=(1, 4)) * .34, .55)
    p.lift(-step(each, .9, .4) * .22 + step(np.abs((p.x + 32) % 64 - 33.4), .6, .2) * .06)
    for y in (6, 24):
        for x in range(0, 256, 64):
            for d in (-3.5, 3.5):
                bolt(p, (x + d) % 256, y, .8)
    fascia(k, 'town_fascia_red', p, 'rail:white')


# --- Roofs ---------------------------------------------------------------------------------------------------------
#
# A sloping roof is built of stairs. Theirs is no staircase here but a real slope: a face at 45 degrees that runs on from
# stair to stair, with rows of tiles (or battens of a tin roof) on it. Which way it climbs is part of the painting (shadows
# lie under each row), so there is a sheet for each way; the sheet goes on over the world, over hips and valleys too.
#
# A face is a list of corners (x, y, z, u, v) and what it is painted with. All is first made climbing south (z grows with
# the height), then turned.

CLIMB = {'south': 0, 'west': 1, 'north': 2, 'east': 3}


class Face:
    def __init__(self, points, look: str, out, cull: str | None = None, when: dict | None = None):
        self.p, self.look, self.out, self.cull, self.when = [np.array([*q, 0, 0][:5], float) for q in points], look, np.array(out, float), cull, when or {}

    def turned(self, n: int) -> 'Face':
        """By quarter turns, seen from above clockwise: south to west."""
        p, out, cull = self.p, self.out, self.cull
        when = self.when
        ring = ('south', 'west', 'north', 'east')
        for _ in range(n % 4):
            p = [np.array([16 - q[2], q[1], q[0], q[3], q[4]]) for q in p]
            out = np.array([-out[2], out[1], out[0]])
            go = lambda f: ring[(ring.index(f) + 1) % 4] if f in ring else f
            cull = go(cull) if cull else None
            when = {go(f): v for f, v in when.items()}
        look = self.look.replace('@', ring[n % 4]) if '@' in self.look else self.look
        return Face(p, look, out, cull, when)

    def cut(self, n, d: float = 0.0) -> 'Face | None':
        """What of it lies where n . (x, z) <= d."""
        side = lambda q: q[0] * n[0] + q[2] * n[1] - d
        out = []
        for a, b in zip(self.p, self.p[1:] + self.p[:1]):
            sa, sb = side(a), side(b)
            if sa <= 1e-6:
                out.append(a)
            if (sa < -1e-6 and sb > 1e-6) or (sa > 1e-6 and sb < -1e-6):
                out.append(a + (b - a) * (sa / (sa - sb)))
        slim = [q for i, q in enumerate(out) if np.abs(q[:3] - out[i - 1][:3]).max() > 1e-4]
        if len(slim) < 3:
            return None
        area = sum((np.cross(slim[i][:3] - slim[0][:3], slim[i + 1][:3] - slim[0][:3]) for i in range(1, len(slim) - 1)), np.zeros(3))
        return Face(slim, self.look, self.out, self.cull, self.when) if np.linalg.norm(area) > .05 else None

    def quads(self) -> list[dict]:
        p = self.p
        n = sum((np.cross(p[i][:3] - p[0][:3], p[i + 1][:3] - p[0][:3]) for i in range(1, len(p) - 1)), np.zeros(3))
        if n @ self.out < 0:
            p = p[::-1]
        fans = [p] if len(p) == 4 else [[p[0], p[i], p[i + 1], p[min(i + 2, len(p) - 1)]] for i in range(1, len(p) - 1, 2)]
        axis = int(np.argmax(np.abs(self.out)))                         # the game's corner shading goes wrong for what lies beside the block
        wild = any(q[i] < -.01 or q[i] > 16.01 for q in p for i in range(3) if i != axis)
        return [{'texture': f'#{self.look}', 'points': [[num(c) for c in q] for q in f], **({'cullface': self.cull} if self.cull else {}), **({'ambientocclusion': False} if wild else {})} for f in fans]


def grouped(faces: list[Face]) -> tuple[list[dict], list[dict]]:
    """Free faces, and those that show only beside some neighbours, as a model has them."""
    quads, parts = [], {}
    for f in faces:
        if f.when:
            parts.setdefault(json.dumps(f.when, sort_keys=True), []).extend(f.quads())
        else:
            quads.extend(f.quads())
    return quads, [{'when': json.loads(w), 'quads': q} for w, q in parts.items()]


class Roof:
    """How one kind of roof is made: {@code slope()} gives its covering, climbing south; {@code high}: how high the covering
    lies over the slope's own line at the low edge; the rest is common to all."""
    high = 5.0                                                          # under the covering, at z = 0
    lip = 0.0                                                           # how much of the eave's board the covering's own edge hides
    barge, over = (1.3, -3.6), 1.6                                      # the barge board's top and foot about the slope's line; the capping's middle
    cap: list = []                                                      # the capping's outline, across and up

    def slope(self) -> list[Face]:
        raise NotImplementedError

    def hip(self) -> list[Face]:
        """What covers the joint where two slopes meet, along the diagonal from (0, 0) to (16, 16)."""
        raise NotImplementedError

    def valley(self) -> list[Face]:
        raise NotImplementedError

    def verge(self, west: bool) -> list[Face]:
        """The finished edge where the roof ends beside a gable: a barge board, a capping over it."""
        h, (a, b) = self.high, (-1.1, .2) if west else (15.8, 17.1)
        s, out = (-1, a) if west else (1, b)
        line = lambda z, up: z + h + up
        u = (lambda z: z) if west else (lambda z: 16 - z)
        top, low = self.barge
        faces = [Face([(out, line(0, top), 0, u(0), 0), (out, line(0, low), 0, u(0), 7), (out, line(16, low), 16, u(16), 7), (out, line(16, top), 16, u(16), 0)], 'board', (s, 0, 0)),
                 Face([(a, line(0, low), 0, 0, 7), (b, line(0, low), 0, 1.3, 7), (b, line(16, low), 16, 1.3, 7.5), (a, line(16, low), 16, 0, 7.5)], 'board', (0, -1, 1)),
                 Face([(b, line(0, top), 0, 0, 0), (b, line(0, low), 0, 0, 4), (a, line(0, low), 0, 1.3, 4), (a, line(0, top), 0, 1.3, 0)], 'board', (0, 0, -1)),
                 Face([(a, line(16, top), 16, 0, 0), (a, line(16, low), 16, 0, 4), (b, line(16, low), 16, 1.3, 4), (b, line(16, top), 16, 1.3, 0)], 'board', (0, 0, 1))]
        x = -.3 if west else 16.3
        return faces + bar((x, line(0, self.over), 0), (x, line(16, self.over), 16), self.cap, 'cap', closed=True)

    def body(self, side: str, kind: str) -> list[Face]:
        """A side of what lies under the covering: {@code kind} 'low' (the eave), 'tall' (the back), 'up' (rising to the south
        for west and east sides), as made for a stair that climbs south."""
        h = self.high
        if side == 'north':
            h -= self.lip
            return [Face([(16, h, 0, 0, 16 - h), (16, 0, 0, 0, 16), (0, 0, 0, 16, 16), (0, h, 0, 16, 16 - h)], 'wood', (0, 0, -1), 'north')]
        if side == 'south':
            return [Face([(0, 16, 16, 0, 0), (0, 0, 16, 0, 16), (16, 0, 16, 16, 16), (16, 16, 16, 16, 0)], 'wood', (0, 0, 1), 'south'),
                    Face([(0, 16 + h, 16, 0, 0), (0, 16, 16, 0, h), (16, 16, 16, 16, h), (16, 16 + h, 16, 16, 0)], 'back', (0, 0, 1))]
        x = 0 if side == 'west' else 16
        u = (lambda z: z) if side == 'west' else (lambda z: 16 - z)
        return [Face([(x, h, 0, u(0), 16 - h), (x, 0, 0, u(0), 16), (x, 0, 16 - h, u(16 - h), 16), (x, 16, 16 - h, u(16 - h), 0)], 'wood', (x - 8, 0, 0), side),
                Face([(x, 16, 16 - h, u(16 - h), 0), (x, 0, 16 - h, u(16 - h), 16), (x, 0, 16, u(16), 16), (x, 16, 16, u(16), 0)], 'wood', (x - 8, 0, 0), side),
                Face([(x, 16 + h, 16, u(16), 0), (x, 16, 16 - h, u(16 - h), h), (x, 16, 16, u(16), h)], 'back', (x - 8, 0, 0))]

    def straight(self) -> list[Face]:
        faces = self.slope() + self.body('north', 'low') + self.body('south', 'tall')
        for side in ('west', 'east'):
            for f in self.body(side, 'up') + self.verge(side == 'west'):
                f.when = {side: False}
                faces.append(f)
        return faces + [Face([(0, 0, 16, 0, 0), (0, 0, 0, 0, 16), (16, 0, 0, 16, 16), (16, 0, 16, 16, 0)], 'wood', (0, -1, 0), 'down')]

    def corner(self, inner: bool) -> list[Face]:
        """Two slopes, one climbing south and one east, that meet along the diagonal: a hip, or a valley if {@code inner}."""
        south, east = self.slope(), [f.turned(3) for f in self.slope()]
        k = -1 if inner else 1
        faces = [f for f in ([g.cut((-k, k)) for g in south] + [g.cut((k, -k)) for g in east]) if f]
        for f in faces:
            f.look = f.look.replace('@', 'south')
        low, tall, up = lambda s: self._side(s, 'low'), lambda s: self._side(s, 'tall'), lambda s: self._side(s, 'up')
        if inner:
            faces += tall('south') + tall('east') + up('north') + up('west') + self.valley()
        else:
            faces += low('north') + low('west') + up('south') + up('east') + self.hip()
        return faces + [Face([(0, 0, 16, 0, 0), (0, 0, 0, 0, 16), (16, 0, 0, 16, 16), (16, 0, 16, 16, 0)], 'wood', (0, -1, 0), 'down')]

    def _side(self, side: str, kind: str) -> list[Face]:
        """A side for a corner: low or tall along its whole length, or rising (to the south, or to the east)."""
        if kind == 'low':
            return self.body('north', 'low') if side == 'north' else [f.turned(3) for f in self.body('north', 'low')]
        if kind == 'tall':
            return self.body('south', 'tall') if side == 'south' else [f.turned(3) for f in self.body('south', 'tall')]
        if side in ('west', 'east'):
            return self.body(side, 'up')
        # north or south sides that rise to the east: a side of a stair that climbs east
        return [f.turned(3) for f in self.body('east' if side == 'north' else 'west', 'up')]


def roof_stairs(k, id: str, roof: Roof, textures: dict[str, str], sheets: dict, climb: dict[str, str], under: dict[str, str]) -> None:
    """The stairs' models and states: four straight ones, four hips, four valleys, and plain ones for those upside down (eaves seen from
    below). {@code climb}: which texture a slope climbing that way takes."""
    ring = ('south', 'west', 'north', 'east')
    corner = {}
    for n, way in enumerate(ring):
        for kind, made in (('', roof.straight()), ('_inner', roof.corner(True)), ('_outer', roof.corner(False))):
            faces = [f.turned(n) for f in made]
            used = {'particle': climb[way]}
            for f in faces:
                if f.look in ring:
                    # The slope's own way: its outside leans against its climb.
                    f.look = 'c_' + max(ring, key=lambda w: -np.dot(f.out, BY[w])) if kind else 'c_' + way
                    used[f.look] = climb[f.look[2:]]
                else:
                    used[f.look] = textures[f.look]
            quads, parts = grouped(faces)
            name = f'{id}{kind}_{way}'
            model(k, name, used, {t: (8, 8) for t in used if t.startswith('c_')}, quads=quads, parts=parts, clear=True, item=id if not kind and way == 'east' else '')
            if kind:                                                    # which two ways it climbs: the canonical south and east, turned
                corner[kind, frozenset((way, ring[(n + 3) % 4]))] = name
    # Upside down: a boxed eave.
    stairs_under(k, id, {'wood': under['wood'], 'top': under['top']}, {'wood': (4, 4), 'top': (8, 8)}, '#wood', '#top', '#wood')
    stair_states(k, id, corner)


def stairs_under(k, id: str, textures: dict, sheets: dict, side: str, up: str, down: str) -> None:
    """Stairs upside down, as plain boxes: straight, inner and outer, climbing south."""
    slab = cube({**{f: side for f in SIDES}, 'down': down, 'up': up}, lo=(0, 8, 0), hi=(16, 16, 16))
    half = lambda x0, z0, x1, z1: cube({**{f: side for f in ('north', 'south', 'east', 'west')}, 'down': down}, lo=(x0, 0, z0), hi=(x1, 8, z1))
    for kind, boxes in (('', [half(0, 8, 16, 16)]), ('_inner', [half(0, 8, 16, 16), half(8, 0, 16, 8)]), ('_outer', [half(8, 8, 16, 16)])):
        model(k, f'{id}_under{kind}', textures, sheets, [slab] + boxes, item='')


def stair_states(k, id: str, corner: dict) -> None:
    """Which model each of a stair's states has: {@code id_way} the straight ones, {@code corner} those that climb two ways."""
    ring = ('south', 'west', 'north', 'east')
    right = {'south': 'west', 'west': 'north', 'north': 'east', 'east': 'south'}
    left = {b: a for a, b in right.items()}
    out = {}
    for f in ring:
        for half_ in ('bottom', 'top'):
            for shape in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right'):
                kind, _, side = shape.partition('_')
                ways = frozenset((f, (right if side == 'right' else left)[f]))
                if half_ == 'bottom':
                    v = {'model': at(k, f'{id}_{f}' if kind == 'straight' else corner[f'_{kind}', ways])}
                elif kind == 'straight':
                    v = {'model': at(k, f'{id}_under'), 'y': 90 * ring.index(f)}
                else:
                    n = next(n for n in range(4) if frozenset((ring[n], ring[(n + 3) % 4])) == ways)
                    v = {'model': at(k, f'{id}_under_{kind}'), 'y': 90 * n}
                out[f'facing={f},half={half_},shape={shape}'] = {a: b for a, b in v.items() if b}
    k.raw_state(id, {'variants': out})


def house(k, id: str, wide: int, body: str = 'town_plaster_ochre', name: str = '', slab: bool = True) -> None:
    """Look at a roof as it is built: a hipped end, a gable, a ridge of slabs."""
    s, b, d, l = f'{id}_stairs', [], 5, wide
    st = lambda f, x, y, z, shape='straight': b.append((f'{s}[facing={f},half=bottom,shape={shape},waterlogged=false]', x, y, z))
    for r in range(2):
        for x in range(l):
            st('south', x, 2 + r, r)
            st('north', x, 2 + r, d - 1 - r)
    for x in range(l):
        b.append((id, x, 3, 2))
        if slab:
            b.append((f'{id}_slab[type=bottom,waterlogged=false]', x, 4, 2))
    for x in range(l):
        for y in range(3):
            for z in range(1, d - 1):
                if (x in (0, l - 1) or z in (1, d - 2)) and (y < 2 or z == 2):
                    b.append((body, x, y, z))
    k.show(name or f'{id} gable', *b)
    b = []
    for r in range(2):
        for x in range(r, 5 - r):
            for z in range(r, 5 - r):
                ex, ez = {r: 'east', 4 - r: 'west'}.get(x), {r: 'south', 4 - r: 'north'}.get(z)
                if ex and ez:
                    right = {'south': 'west', 'west': 'north', 'north': 'east', 'east': 'south'}
                    st(ez, x, r, z, 'outer_right' if right[ez] == ex else 'outer_left')
                elif ex or ez:
                    st(ex or ez, x, r, z)
    b.append((f'{id}_slab[type=bottom,waterlogged=false]', 2, 2, 2))
    b.append((id, 2, 1, 2))
    # a valley beside it
    for x, z, f, shape in ((7, 0, 'east', 'straight'), (7, 1, 'east', 'straight'), (7, 2, 'east', 'inner_right'), (6, 2, 'south', 'straight')):
        st(f, x, 0, z, shape)
    b.append((id, 7, 0, 3))
    b.append((id, 8, 0, 2))
    k.show(f'{id} hip', *b)


# --- tiles


TILE, ROWS = 4.0, 3                                                     # sixteenths a tile is wide; rows of them to a block
BUTT, WAVE = 1.7, 1.0                                                   # how thick a row's edge is, how high its rolls


class Tiled(Roof):
    high = 4.3
    #: the wave across a tile: (how far along, how high); each row lies on the one before
    PROFILE = ((0, .0), (.56, .0), (.82, 1.0), (1, .0))
    cap = [(1.5 * math.cos(t), 1.5 * math.sin(t)) for t in np.linspace(-.35, math.pi + .35, 5)]

    def slope(self):
        out, deep = [], 16 / ROWS
        for c in range(ROWS):
            z0, z1 = c * deep, (c + 1) * deep + .4
            y0, y1 = c * deep + self.high + BUTT, (c + 1) * deep + self.high + .4 * (deep - BUTT) / deep
            for t in range(int(16 / TILE)):
                for (a, ha), (b, hb) in zip(self.PROFILE, self.PROFILE[1:]):
                    xa, xb, ha_, hb_ = (t + a) * TILE, (t + b) * TILE, ha * WAVE, hb * WAVE
                    out.append(Face([(xa, y1 + ha_, z1), (xa, y0 + ha_, z0), (xb, y0 + hb_, z0), (xb, y1 + hb_, z1)], '@', (0, 1, -1)))
            # the row's edge: a strip with the wave cut out of its top
            top, foot = y0 + WAVE, y0 - BUTT - (.1 if c else 0)          # down to the row before, or to the eave's board
            out.append(Face([(16, top, z0, 0, 0), (16, foot, z0, 0, 5.6), (0, foot, z0, 16, 5.6), (0, top, z0, 16, 0)], 'butt', (0, 0, -1)))
        return out

    def hip(self):
        h = self.high
        return bar((.3, h + 1.5, .3), (16, 16 + h + 1.2, 16), [(1.15 * a, 1.15 * b) for a, b in self.cap], 'cap', ends=(True, False))

    def valley(self):
        h = self.high + 1.75
        w = 1.5
        return [Face([(16 - w, 16 + h + .5, 16, 0, 0), (-w, h + .5, 0, 0, 16), (0, h, 0, 2, 16), (16, 16 + h, 16, 2, 0)], 'metal', (0, 1, 0)),
                Face([(16, 16 + h, 16, 2, 0), (0, h, 0, 2, 16), (0, h + .5, -w, 4, 16), (16, 16 + h + .5, 16 - w, 4, 0)], 'metal', (0, 1, 0))]


def bar(a, b, shape: list, look: str, ends=(True, True), closed: bool = False) -> list[Face]:
    """A capping from a to b with an outline (across, up), open below unless {@code closed}; the texture runs along it (v) and over it (u)."""
    a, b = np.array(a, float), np.array(b, float)
    d = b - a
    long = np.linalg.norm(d)
    across = np.cross((0, 1, 0), d)
    across = across / np.linalg.norm(across)
    up = np.cross(d, across)
    up = up / np.linalg.norm(up)
    ring = [across * x + up * y for x, y in shape]
    out, k, v = [], 6.4 / (len(ring) - 1), min(16, long)
    for i, (p, q) in enumerate(zip(ring, ring[1:])):
        out.append(Face([(*(b + p), i * k, 0), (*(a + p), i * k, v), (*(a + q), i * k + k, v), (*(b + q), i * k + k, 0)], look, np.cross(q - p, d) * np.sign(np.cross(q - p, d) @ (p + q + up * .01))))
    for e, c, o in ((ends[0], a, -d), (ends[1], b, d)):
        if e:
            out.append(Face([(*(c + p), 8 + x, 3 - y) for p, (x, y) in zip(ring, shape)], look, o))
    if closed:
        p, q = ring[0], ring[-1]
        out.append(Face([(*(b + p), 0, 0), (*(a + p), 0, v), (*(a + q), 3, v), (*(b + q), 3, 0)], look, -up))
    return out


KAWARA = Tone('#2d2f2e', '#474a48', '#636662', '#82837d', '#a4a59c')


def kawara(way: str) -> Paint:
    """The rows from above, climbing that way: each tile its own shade of smoked grey, a bright roll, a dark hollow, the shadow of
    the row above; lichen, moss in the hollows, a few slipped tiles."""
    p = Paint(8, 8, 'kawara')
    along, up = {'south': (p.x, p.y), 'west': (p.y, p.w - p.x), 'north': (p.w - p.x, p.h - p.y), 'east': (p.h - p.y, p.x)}[way]
    w, deep = TILE * 2, 32 / ROWS
    a, b = (along % w) / w, (up % deep) / deep
    tx, ty = np.floor(along / w).astype(int) % 32, np.floor(up / deep).astype(int) % 24
    # A tile keeps its shade from sheet to sheet only by where it lies, which is all one sees over a hip.
    own, kind = p.rng('tiles', way).random((2, 24, 32))[:, ty, tx]
    p.fill(KAWARA, .46)
    p.lift((own - .5) * .10)
    p.lay('#6b6a62', step(kind, .93, .95) * .4)
    p.lay('#4a4641', step(kind, .05, .03) * .5)
    p.lift((p.cloud(90, 'broad', octaves=2) - .5) * .06 + (p.cloud(24, 'mid', octaves=3) - .5) * .05)
    roll = np.interp(a, [0, .06, .22, .5, .62, .74, .82, .9, 1], [-.115, -.10, -.03, .0, -.02, .05, .10, .02, -.115])
    p.lift(roll)
    p.lift(step(b, .13, .02) * .05 - step(b, .66, 1.0) * .15 - step(b, .88, 1.0) * .10)
    lichen = p.cloud(9, 'lichen', octaves=5, rough=.62) + (p.cloud(48, 'where', octaves=2) - .5) * .7
    q = np.quantile(lichen, .86)
    p.lay(Tone('#7d8276', '#9aa090', '#b4b8a6'), step(lichen, q, q + .05) * .55, .5)
    hollow = step(np.abs(((a - .12 + .5) % 1) - .5), .34, .1)
    moss = p.cloud(15, 'moss', octaves=5, rough=.6) + (p.cloud(60, 'moss where', octaves=2) - .5) * .6 + hollow * .10 + step(b, .5, 1) * .08
    q = np.quantile(moss, .90)
    m = step(moss, q, q + .03)
    p.lay(MOSS, m * .92, np.clip(.32 + (p.cloud(3, 'ml', octaves=3) - .5) * .8 + roll * 1.2 - step(b, .7, 1) * .2, 0, 1))
    slip = step(kind, .497, .4985) * step(kind, .5065, .505)            # a tile gone: the clay and lath under it
    p.lay(Tone('#38322a', '#4f473b', '#685e4e', '#7f7462'), slip * step(b, .12, .2), .4 + (p.cloud(4, 'clay', octaves=3) - .5) * .6)
    p.lift(-slip * (step(b, .5, .95) * .12 + step(a, .25, .05) * .1))
    return p


def _edge_sheet() -> tuple[Paint, ...]:
    """The small fixed pieces of a tile roof: a row's edge, the capping, the barge board, the back of the last row."""
    n = 8
    butt = Paint(1, .5, 'butt', wrap=False).fill(KAWARA, .4)            # 32 by 16 texels, the least there may be; the strip is 5.6 of them high
    a = ((32 - butt.x) % n) / n                                         # seen from the front the wave runs the other way
    wave = np.interp(a, [0, .56, .82, 1], [0, 0, 1, 0]) * 2.0
    y = butt.y
    top = 1.6 - wave * 1.05
    butt.lift(np.interp(a, [0, .1, .5, .8, .92, 1], [-.1, -.04, .02, .07, 0, -.12]))
    butt.lift(-step(y, top + 1.6, top + 4.2) * .16 + step(y, top + 1.0, top + .3) * .07)
    butt.cut(1 - step(y, top - .1, top + .1))
    cap = Paint(1, 1, 'cap').fill(KAWARA, .46)
    cap.lift((cap.cloud(12, 'c', octaves=3) - .5) * .08)
    own = cap.rng('own').random(8)[(cap.y // 8).astype(int)]
    cap.lift((own - .5) * .09)
    cap.lift(-step(np.abs(cap.y % 8 - .5), 1.0, .3) * .17 + step(np.abs(cap.y % 8 - 1.8), .8, .2) * .06)
    cap.lift(np.interp(cap.x, [0, 3, 6.4, 9.6, 12.8, 16], [-.12, -.02, .06, .03, -.05, -.13]) * (cap.x < 13))
    cap.lay(MOSS, cap.patches(.13, 7, 'moss', edge=.06) * .85, .4)
    board = Paint(1, 1, 'barge')
    board.fill(Tone('#3f372e', '#5c5246', '#7a6f60', '#958b7a'), np.clip(.46 + (board.cloud(6, 'g', octaves=4, stretch=.12) - .5) * .6, 0, 1))
    board.lift(-step(board.y, 2.2, 0) * .12 - step(np.abs(board.y - 7), .6, .2) * .12)
    board.lay(DAMP, board.runs('d', count=9, top=0, length=(4, 14), width=(1, 4)) * .4, .5)
    back = Paint(1, 1, 'back').fill(KAWARA, .38)                        # the back of the last row: flat tiles bedded in mortar
    back.lift((back.cloud(9, 'b', octaves=3) - .5) * .08)
    back.lift(-back.every(3, .8, 'y') * .13 - back.every(16, .8, 'x', 3) * .08)
    boss = Paint(1, 1, 'boss').fill(KAWARA, .5)                          # the ridge's end tile: a plate with a rim and a round boss
    boss.lift((boss.cloud(7, 'b', octaves=3) - .5) * .07)
    boss.emboss(boss.disc(16, 13, 4.6), .10, .14)
    boss.emboss(boss.disc(16, 13, 2.6), .06, .1)
    boss.emboss(boss.box(9.5, 18.5, 22.5, 20.0, .3), .07, .1)
    boss.lay(MOSS, boss.patches(.12, 6, 'moss', edge=.06) * .8, .4)
    return butt, cap, board, back, boss


def boards_under() -> Paint:
    """The boards under an eave and on a gable: old brown planks, damp."""
    p = Paint(4, 4, 'soffit')
    n = (p.y // 8).astype(int)
    own = p.rng('b').random(16)[n]
    p.fill(Tone('#3a322a', '#544a3e', '#6f6455', '#897e6d'), np.clip(.46 + (own - .5) * .4 + (p.cloud(6, 'g', octaves=4, stretch=.14) - .5) * .4, 0, 1))
    p.lift(-p.every(8, .9, 'y') * .15 + p.every(8, .7, 'y', 1.1) * .04)
    p.lay(DAMP, p.patches(.3, 22, 'damp', edge=.4) * .4, .5)
    return p


@makes('roof_tile_grey', 'roof_tile_grey_stairs', 'roof_tile_grey_slab')
def roof_tile_grey(k):
    id = 'roof_tile_grey'
    climb = {way: tex(k, f'{id}_{way}', kawara(way)) for way in CLIMB}
    butt, cap, board, back, boss = _edge_sheet()
    small = {n: tex(k, f'{id}_{n}', p) for n, p in (('butt', butt), ('cap', cap), ('board', board), ('back', back), ('boss', boss))}
    small['wood'] = at(k, 'town_roof_boards')
    small['metal'] = small['back']
    side = hung()
    tex(k, id, side)
    model(k, id, {'side': at(k, id), 'up': climb['south'], 'down': small['wood']}, {'side': (8, 8), 'up': (8, 8), 'down': (4, 4)},
          [cube({**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#down'})])
    k.state(id, {'': id}, False)
    roof = Tiled()
    roof_stairs(k, f'{id}_stairs', roof, small, {}, climb, {'wood': small['wood'], 'top': climb['south']})
    ridge(k, f'{id}_slab', id, roof, small, climb)
    house(k, id, 7)


def hung() -> Paint:
    """Tiles hung on a wall: the sides of a whole block of them."""
    p = Paint(8, 8, 'hung')
    w, deep = 8, 16
    row = np.floor((p.h - p.y) / deep).astype(int)
    a, b = (p.x % w) / w, ((p.h - p.y) % deep) / deep
    own = p.rng('tiles').random((16, 32))[row % 16, np.floor(p.x / w).astype(int) % 32]
    p.fill(KAWARA, .44)
    p.lift((own - .5) * .09)
    p.lift((p.cloud(40, 'broad', octaves=3) - .5) * .06)
    roll = np.interp(a, [0, .1, .5, .68, .82, .92, 1], [-.11, -.06, .0, .02, .09, 0, -.11])
    p.lift(roll)
    edge = b - np.interp(a, [0, .56, .82, 1], [.12, .12, .0, .12])
    p.lift(-step(edge, .0, -.02) * .2 + step(np.abs(edge - .07), .06, .01) * .05 - step(b, .75, 1) * .10)
    drips(p, 'wet', 26, (24, 80), (2, 6), .3, DAMP, .5, 1.3)
    m = p.patches(.06, 15, 'moss', edge=.05)
    p.lay(MOSS, m * .9, .4)
    return p


def ridge(k, id: str, full: str, roof: Roof, small: dict, climb: dict) -> None:
    """The half slab: on the top of a roof, a ridge; where a floor of them lies, a flat piece of roof. A row of them along x or along
    z is a ridge along it, by its neighbours."""
    def crest(turn: int, when: list[dict]) -> list[Face]:
        out = []
        for w in when:
            for f in roof.crest():
                g = f.turned(turn)
                out.append(Face(g.p, g.look, g.out, g.cull, {**g.when, **w}))
        return out
    faces = crest(0, [{'north': False, 'south': False}]) + crest(1, [{'east': False, 'west': False, 'north': True}, {'east': False, 'west': False, 'north': False, 'south': True}])
    used = {}
    for f in faces:
        if f.look in CLIMB:
            f.look = 'c_' + max(CLIMB, key=lambda w: -np.dot(f.out, BY[w]))
            used[f.look] = climb[f.look[2:]]
        else:
            used[f.look] = small[f.look]
    flat = [{'when': w, 'elements': [cube({**{f: '#wood' for f in SIDES}, 'up': '#flat', 'down': '#wood'}, hi=(16, 8, 16))]} for w in
            ({'east': True, 'north': True}, {'east': True, 'north': False, 'south': True}, {'east': False, 'west': True, 'north': True}, {'east': False, 'west': True, 'north': False, 'south': True})]
    quads, parts = grouped(faces)
    used.update(particle=climb['south'], flat=climb['south'], wood=small['wood'])
    model(k, id, used, {**{t: (8, 8) for t in used if t.startswith('c_')}, 'flat': (8, 8), 'wood': (4, 4)}, quads=quads, parts=parts + flat, clear=True)
    model(k, f'{id}_top', {'flat': climb['south'], 'wood': small['wood']}, {'flat': (8, 8), 'wood': (4, 4)},
          [cube({**{f: '#wood' for f in SIDES}, 'up': '#flat', 'down': '#wood'}, lo=(0, 8, 0))], item='')
    k.raw_state(id, {'variants': {'type=bottom': {'model': at(k, id)}, 'type=top': {'model': at(k, f'{id}_top')}, 'type=double': {'model': at(k, full)}}})


def _tiled_crest(self) -> list[Face]:
    """A ridge along x: the last of both slopes, three courses of flat tiles, a round capping; an ornament where it ends."""
    h, out = self.high, []
    for turn in (0, 2):
        for f in self.slope():
            g = f.cut((0, 1), 6.2)
            if g:
                # it climbs less steeply up here
                g.p = [np.array([q[0], h + (q[1] - h) * .62 + .6, *q[2:]]) for q in g.p]
                if f.look == 'butt' and g.p[0][2] < .1:                 # its lowest edge comes down on the slope below, or the sky shows under it
                    low = min(q[1] for q in g.p)
                    g.p = [np.array([q[0], h if q[1] < low + .01 else q[1], *q[2:]]) for q in g.p]
                out.append(g.turned(turn))
    for y0, y1, w in ((h, h + 3.6, 2.9), (h + 3.6, h + 5.2, 2.3)):
        for s in (-1, 1):
            z = 8 + s * w
            q = [(16, y1, z, 0, 0), (16, y0, z, 0, (y1 - y0) * 1.0), (0, y0, z, 16, (y1 - y0) * 1.0), (0, y1, z, 16, 0)]
            out.append(Face(q, 'back', (0, 0, s)))
        out.append(Face([(0, y1, 8 - w, 0, 0), (0, y1, 8 + w, 0, 3), (16, y1, 8 + w, 16, 3), (16, y1, 8 - w, 16, 0)], 'back', (0, 1, 0)))
        for x, side in ((0, 'west'), (16, 'east')):
            e = x + (x - 8) / 50                                        # clear of the gable
            out.append(Face([(e, y1, 8 - w, 0, 0), (e, y0, 8 - w, 0, 4), (e, y0, 8 + w, 5, 4), (e, y1, 8 + w, 5, 0)], 'back', (x - 8, 0, 0), when={side: False}))
    out += [f for f in bar((0, h + 5.6, 8), (16, h + 5.6, 8), [(1.25 * a, 1.25 * b) for a, b in self.cap], 'cap', ends=(False, False))]
    for x, side in ((0, 'west'), (16, 'east')):
        s = -1 if side == 'west' else 1
        x0, x1 = x + s * .8, x - s * .6
        # the end tile: a plate a little higher than the ridge, with a round boss
        shape = [(4.2, 0), (4.2, 3.4), (3.0, 6.0), (1.6, 8.6), (-1.6, 8.6), (-3.0, 6.0), (-4.2, 3.4), (-4.2, 0)]
        plate = lambda x_, o: Face([(x_, h + .4 + b, 8 + a, 8 + a, 10.6 - b) for a, b in shape], 'boss', (o, 0, 0), when={side: False})
        out += [plate(x0, s), plate(x1, -s)]
        for (a, b), (c, d) in zip(shape, shape[1:]):
            n = (0, (b + d) / 2 - 3, (a + c) / 2)
            out.append(Face([(x0, h + .4 + b, 8 + a, 0, 12), (x1, h + .4 + b, 8 + a, 1.4, 12), (x1, h + .4 + d, 8 + c, 1.4, 14), (x0, h + .4 + d, 8 + c, 0, 14)], 'boss', n, when={side: False}))
        # the gable under it
        out.append(Face([(x, h, 0, 0, 16 - h), (x, 0, 0, 0, 16), (x, 0, 16, 16, 16), (x, h, 16, 16, 16 - h)], 'wood', (s, 0, 0), side, {side: False}))
        out.append(Face([(x, h, 0, 0, 5), (x, h, 16, 16, 5), (x, h + 4.4, 8, 8, 0)], 'wood', (s, 0, 0), None, {side: False}))
    for z, side in ((0, 'north'), (16, 'south')):
        out.append(Face([(0, h, z, 0, 16 - h), (0, 0, z, 0, 16), (16, 0, z, 16, 16), (16, h, z, 16, 16 - h)], 'back', (0, 0, z - 8), side))
    out.append(Face([(0, 0, 16, 0, 0), (0, 0, 0, 0, 16), (16, 0, 0, 16, 16), (16, 0, 16, 16, 0)], 'wood', (0, -1, 0), 'down'))
    return out


Tiled.crest = _tiled_crest


# --- a tin roof

TINRED = Tone('#38261f', '#553a30', '#714f43', '#8c685a', '#a88b7b')


class Tin(Roof):
    """Flat sheets between battens that run up the slope, a folded box over each."""
    high, lip = 4.6, 1.0
    barge, over = (.6, -3.4), .5
    cap = [(1.0, -.4), (1.0, 1.0), (-1.0, 1.0), (-1.0, -.4)]
    PITCH, WIDE, TALL = 8, .65, 1.15

    def slope(self):
        h = self.high
        flat = lambda x0, x1, up, look='@': Face([(x0, 16 + h + up, 16), (x0, h + up, 0), (x1, h + up, 0), (x1, 16 + h + up, 16)], look, (0, 1, -1))
        out = [flat(0, 16, 0), Face([(16, h, 0, 0, 0), (16, h - 1, 0, 0, 1), (0, h - 1, 0, 16, 1), (0, h, 0, 16, 0)], 'cap', (0, 0, -1))]
        for x in np.arange(self.PITCH / 2, 16, self.PITCH):
            a, b, t = x - self.WIDE, x + self.WIDE, self.TALL
            out.append(flat(a, b, t))
            for e, s in ((a, -1), (b, 1)):
                out.append(Face([(e, 16 + h + t, 16, 0, 0), (e, h + t, 0, 0, 16), (e, h, 0, 1.2, 16), (e, 16 + h, 16, 1.2, 0)], 'cap', (s, 0, 0)))
            out.append(Face([(b, h + t, 0, 0, 0), (b, h, 0, 0, 1.2), (a, h, 0, 1.3, 1.2), (a, h + t, 0, 1.3, 0)], 'cap', (0, 0, -1)))
        return out

    def hip(self):
        h = self.high
        return bar((.2, h + .5, .2), (16, 16 + h + .4, 16), [(1.4 * a, 1.1 * b) for a, b in self.cap], 'cap', ends=(True, False))

    def valley(self):
        h, w = self.high + .25, 1.6
        return [Face([(16 - w, 16 + h, 16, 0, 0), (-w, h, 0, 0, 16), (0, h - .1, 0, 2, 16), (16, 16 + h - .1, 16, 2, 0)], 'cap', (0, 1, 0)),
                Face([(16, 16 + h - .1, 16, 2, 0), (0, h - .1, 0, 2, 16), (0, h, -w, 4, 16), (16, 16 + h, 16 - w, 4, 0)], 'cap', (0, 1, 0))]

    def crest(self):
        h, out = self.high, []
        for turn in (0, 2):
            for f in self.slope():
                g = f.cut((0, 1), 8)
                if g:
                    g.p = [np.array([q[0], h + (q[1] - h) * .55, *q[2:]]) for q in g.p]
                    out.append(g.turned(turn))
        out += bar((0, h + 4.6, 8), (16, h + 4.6, 8), [(2.2, -1.6), (2.0, .9), (-2.0, .9), (-2.2, -1.6)], 'cap', ends=(False, False))
        for x, side in ((0, 'west'), (16, 'east')):
            s = -1 if side == 'west' else 1
            e = {side: False}
            out.append(Face([(x + s * .5, h + 5.9, 5.6, 5.6, 0), (x + s * .5, h + 2.4, 5.6, 5.6, 3.5), (x + s * .5, h + 2.4, 10.4, 10.4, 3.5), (x + s * .5, h + 5.9, 10.4, 10.4, 0)], 'cap', (s, 0, 0), when=e))
            out.append(Face([(x, h, 0, 0, 16 - h), (x, 0, 0, 0, 16), (x, 0, 16, 16, 16), (x, h, 16, 16, 16 - h)], 'wood', (s, 0, 0), side, e))
            out.append(Face([(x, h, 0, 0, 5), (x, h, 16, 16, 5), (x, h + 4.4, 8, 8, 0)], 'wood', (s, 0, 0), None, e))
        e = h - self.lip * .55
        for z, side in ((0, 'north'), (16, 'south')):
            out.append(Face([(0, e, z, 0, 16 - e), (0, 0, z, 0, 16), (16, 0, z, 16, 16), (16, e, z, 16, 16 - e)], 'back', (0, 0, z - 8), side))
        out.append(Face([(0, 0, 16, 0, 0), (0, 0, 0, 0, 16), (16, 0, 0, 16, 16), (16, 0, 16, 16, 0)], 'wood', (0, -1, 0), 'down'))
        return out


def tin_red(along: str) -> Paint:
    """Painted tin from above, its battens running along z ('y') or x: strips between them, each repainted at another time, lapped
    here and there; rust from the laps and beside the battens."""
    p = Paint(8, 8, 'tinred')
    u, v = (p.x, p.y) if along == 'y' else (p.y, p.x)
    n = np.floor((u - 8) / 16).astype(int) % 16                         # the battens lie in the middle of each half block
    r = p.rng('strips')
    drop, long = r.random(16) * 96, 96
    y = (v + drop[n]) % 256
    m = np.minimum((y // long).astype(int), 2)
    lap = y - m * long
    own, old = r.random((2, 16, 3))[:, n, m]
    p.fill(TINRED, np.clip(.5 + (own - .5) * .34, 0, 1))
    p.lay('#8a7f76', step(own, .86, .9) * .35)
    p.lift((p.cloud(70, 'broad', octaves=2) - .5) * .05 + (p.cloud(18, 'mid', octaves=4) - .5) * .05)
    p.lay(LIME, step(p.cloud(26, 'chalk', octaves=4), .5, 1) * .22, .3)
    d = np.abs((u - 8 + 8) % 16 - 8)                                    # from the nearest batten
    # Water runs along the strips, so the rust is drawn out along them; whole strips are far gone, others hold.
    fall = lambda cell, key, octaves: Paint(8, 8, 'tinred', key).cloud(cell, octaves=octaves, rough=.58, stretch=3.2)
    long_ = lambda n: n if along == 'y' else np.rot90(n)
    f = long_(fall(8, 'rust', 5)) * .62 + long_(fall(26, 'rust where', 2)) * .34 + step(d, 4, 1) * .12 + step(lap, 12, 0) * .22 + (old - .5) * .40
    q = np.quantile(f, .70)
    p.lay(Tone('#5b4133', '#7b5a47', '#9a7a63'), step(f, q - .22, q) * .5, .55)
    p.lay(RUST, step(f, q, q + .07) * .85, np.clip(.60 - (f - q) + (p.cloud(3.5, 'rt', octaves=3) - .5) * .5, .05, .9))
    streak = long_(fall(3, 'streak', 3))
    p.lay(DAMP, step(streak, .62, .95) * .30, .6)
    p.lay(LIME, step(streak, .30, .05) * .16, .3)
    p.lift(-step(lap, 1.6, .2) * .17 + step(np.abs(lap - 2.2), .7, .2) * .05)
    p.lift(-step(d, 2.6, 1.3) * (d > 1.3) * .10 + step(d, 1.3, .9) * .06)
    n = p.cloud(6, 'moss', octaves=4, rough=.6) * .5 + p.cloud(60, 'moss where', octaves=2) * .4 + step(np.abs(d - 1.6), 1.6, .2) * .22     # only in the corner along a batten
    q = np.quantile(n, .975)
    p.lay(MOSS, step(n, q, q + .03) * .8, .24)
    return p


@makes('roof_tin_red', 'roof_tin_red_stairs', 'roof_tin_red_slab')
def roof_tin_red(k):
    id = 'roof_tin_red'
    ns, ew = tex(k, f'{id}_ns', tin_red('y')), tex(k, f'{id}_ew', tin_red('x'))
    climb = {'south': ns, 'north': ns, 'east': ew, 'west': ew}
    cap = Paint(1, 1, 'tincap').fill(TINRED, .5)
    cap.lift((cap.cloud(12, 'c', octaves=3) - .5) * .09)
    cap.lay(RUST, cap.patches(.5, 9, 'rust', edge=.4) * .7, .5)
    cap.lift(-cap.every(32, 1, 'y', 1) * .16)
    board = Paint(1, 1, 'tinboard').fill(TINRED, .4)
    board.lift((board.cloud(9, 'c', octaves=3, stretch=.3) - .5) * .1 - step(board.y, 1.6, 0) * .1)
    board.lay(RUST, board.patches(.35, 7, 'rust', edge=.2) * .7, .4)
    board.lay(RUST, board.runs('w', count=8, top=0, length=(4, 14), width=(1, 3)) * .5, .4)
    small = {n: tex(k, f'{id}_{n}', p) for n, p in (('cap', cap), ('board', board))}
    small.update(back=small['board'], wood=at(k, 'town_roof_boards'))
    model(k, id, {'side': ns, 'up': ns, 'down': small['wood']}, {'side': (8, 8), 'up': (8, 8), 'down': (4, 4)},
          [cube({**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#down'})])
    k.state(id, {'': id}, False)
    roof = Tin()
    roof_stairs(k, f'{id}_stairs', roof, small, {}, climb, {'wood': small['wood'], 'top': ns})
    ridge(k, f'{id}_slab', id, roof, small, climb)
    house(k, id, 7, 'town_wood_siding')


# --- Roads ---------------------------------------------------------------------------------------------------------
#
# All of them are asphalt_road's own sheet with something in it, so a line or a patch lies in the road unseen at its edges.
# What has a way (a line) has a sheet for each way: the sheet stays where it is in the world, whatever way the block faces.

ALONG = {'z': ('north', 'south'), 'x': ('east', 'west')}
LINE, YELLOW = Tone('#74756e', '#95968d', '#b1b1a7', '#c6c6bb', '#d6d5ca'), Tone('#6b5f40', '#887850', '#a39163', '#b9a878', '#ccbd92')


def asphalt() -> Paint:
    from .surfaces import asphalt_sheet
    return asphalt_sheet()


ROADSIDE = {'side': 'asphalt_road', 'down': 'asphalt_road'}             # surfaces.py paints these


def road(k, id: str, sheets: dict[str, Paint], facing: bool = True) -> None:
    """A road block for each way it can lie: {@code sheets} by axis ('z', 'x') or facing, or '' for one without a way."""
    states = {}
    for way, p in sheets.items():
        name = id if way in ('', 'z', 'north') else f'{id}_{way}'
        textures = {'up': tex(k, name, p), **{f: at(k, t) for f, t in ROADSIDE.items()}}
        model(k, name, textures, {t: (8, 8) for t in textures}, [cube({**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#down'})], item=None if name == id else '')
        for f in ALONG.get(way, (way,) if way else FACINGS):
            states[f] = name
    k.raw_state(id, {'variants': {f'facing={f}': {'model': at(k, states[f])} for f in FACINGS} if facing else {'': {'model': at(k, id)}}})


def onto(p: Paint, mask: np.ndarray, colour: Tone, key: str, worn: float = .3, strength: float = .86) -> np.ndarray:
    """Road paint through a mask: gone in flakes, most where the wheels run; the road's cracks and stones come through it."""
    was = p.lab[..., 0].copy()
    deep = was - np.median(was)
    n = p.cloud(5, 'worn', key, octaves=4, rough=.6) * .62 + p.cloud(24, 'worn2', key, octaves=3) * .5 + (p.cloud(60, 'wheels', key, octaves=2) - .5) * .5 + step(deep, -.03, -.09) * .5
    q = np.quantile(n, 1 - worn)
    m = np.clip(mask, 0, 1)
    keep = m * step(n, q + .03, q - .03)
    thin = step(n, q - .16, q)                                          # thin before it is gone
    p.lay(colour, np.maximum(keep * strength * (1 - thin * .3), m * (1 - keep) * .16), np.clip(.54 + (p.cloud(20, 'faded', key, octaves=3) - .5) * .4 - thin * .16, 0, 1))
    p.lab[..., 0] += keep * np.clip(deep, -.2, .05) * .8
    p.lift(-np.clip(p.shift(keep, .6, .6) - keep, 0, 1) * .06)
    return keep


def ways(p: Paint, axis: str) -> tuple[np.ndarray, np.ndarray]:
    """Across and along a road that runs along this axis, in texels."""
    return (p.x, p.y) if axis == 'z' else (p.y, p.x)


def lined(k, id: str, mask, colour: Tone, worn: float = .3) -> None:
    """A line in the middle of its blocks: {@code mask(p, across, along)}."""
    sheets = {}
    for axis in 'zx':
        p = asphalt()
        a, b = ways(p, axis)
        onto(p, mask(p, a + (p.cloud(6, 'ragged', id, axis, octaves=2) - .5) * .7, b), colour, f'{id}{axis}', worn)
        sheets[axis] = p
    road(k, id, sheets)


def strip(v: np.ndarray, middle: float, width: float, of: float = 32) -> np.ndarray:
    d = np.abs((v - middle + of / 2) % of - of / 2)
    return step(d, width / 2 + .25, width / 2 - .25)


def stretch(k, id: str, wide: int = 3, long: int = 8, others: str = 'asphalt_road', at_: int = 1) -> None:
    k.show(id, *[(f'{id}[facing=north]' if x == at_ else others, x, 0, z) for x in range(wide) for z in range(long)])


@makes('road_line_white')
def road_line_white(k):
    lined(k, 'road_line_white', lambda p, a, b: strip(a, 16, 5), LINE)
    stretch(k, 'road_line_white')


@makes('road_line_yellow')
def road_line_yellow(k):
    lined(k, 'road_line_yellow', lambda p, a, b: strip(a, 16, 5), YELLOW, .36)
    stretch(k, 'road_line_yellow')


@makes('road_line_dashed')
def road_line_dashed(k):
    """Two blocks of line, two without, by where it stands in the world: a row of them is a dashed line."""
    lined(k, 'road_line_dashed', lambda p, a, b: strip(a, 16, 5) * strip(b, 32, 62, 128), LINE, .3)
    stretch(k, 'road_line_dashed')


@makes('road_line_edge')
def road_line_edge(k):
    """The line along the road's edge; it lies on the side the block faces."""
    sheets = {}
    for way in FACINGS:
        p = asphalt()
        v = {'north': p.y, 'south': -p.y, 'west': p.x, 'east': -p.x}[way] + (p.cloud(6, 'ragged', way, octaves=2) - .5) * .7
        onto(p, strip(v, 7, 5), LINE, f'edge{way}', .32)
        sheets[way] = p
    road(k, 'road_line_edge', sheets)
    k.show('road_line_edge', *[(f'road_line_edge[facing={"west" if x == 0 else "east"}]' if x in (0, 4) else 'asphalt_road', x, 0, z) for x in range(5) for z in range(6)])


@makes('road_crossing')
def road_crossing(k):
    """Bars a block apart, along the way the traffic goes (the way the block faces); a row of these side by side crosses the road."""
    lined(k, 'road_crossing', lambda p, a, b: strip(a, 16, 16), LINE, .24)
    k.show('road_crossing', *[('road_crossing[facing=north]' if 1 <= z <= 3 else 'road_stop_line[facing=north]' if z == 5 else 'asphalt_road', x, 0, z) for x in range(7) for z in range(7)])


@makes('road_stop_line')
def road_stop_line(k):
    """A broad line across the way the block faces."""
    lined(k, 'road_stop_line', lambda p, a, b: strip(b, 16, 14), LINE, .28)


def plates(p: Paint, cell: float, key: str, high: float | None = None) -> tuple[np.ndarray, np.ndarray]:
    """The plates something has cracked into, about {@code cell} texels each ({@code high}: if they are not as high as wide): how far each texel is
    from the nearest crack, and a number of the plate's own."""
    n = max(2, round(p.w / cell))
    m = max(2, round(p.h / high)) if high else n
    r = p.rng('plates', key).random((3, m, n))
    warp = (p.cloud(cell * .8, 'warp', key, octaves=3) - .5) * cell * .3, (p.cloud(cell * .8, 'warp2', key, octaves=3) - .5) * cell * .3
    x, y = (p.x + warp[0]) / p.w * n, (p.y + warp[1]) / p.h * m
    ix, iy = np.floor(x).astype(int), np.floor(y).astype(int)
    near, second, own = np.full_like(x, 9.0), np.full_like(x, 9.0), np.zeros_like(x)
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            a, b = (iy + dy) % m, (ix + dx) % n
            d = np.hypot(ix + dx + .15 + .7 * r[0][a, b] - x, iy + dy + .15 + .7 * r[1][a, b] - y)
            closer = d < near
            second = np.where(closer, near, np.minimum(second, d))
            own = np.where(closer, r[2][a, b], own)
            near = np.where(closer, d, near)
    return (second - near) * p.w / n / 1.6, own


def tufts(p: Paint, where: np.ndarray, count: int, key: str, size=(2.0, 4.6)) -> None:
    """Grass seen from above, in tufts that stand where the mask says."""
    r = p.rng('tufts', key)
    ys, xs = np.nonzero(where[::SS * 2, ::SS * 2] > .5)
    if not len(ys):
        return
    pick = r.integers(0, len(ys), count)
    at_ = [(xs[i] * 2 + r.random() * 2, ys[i] * 2 + r.random() * 2, r.uniform(*size)) for i in pick]
    for shade, t, n in ((-.02, .18, 9), (0, .42, 8), (0, .66, 6)):
        blades = [(x, y, r.random() * 6.3, s * (.55 + .6 * r.random())) for x, y, s in at_ for _ in range(n)]

        def fn(d, to, blades=blades):
            for x, y, a, s in blades:
                c, q = math.cos(a), math.sin(a)
                d.polygon([to(x - q * .5, y + c * .5), to(x + c * s, y + q * s), to(x + q * .5, y - c * .5)], fill=255)
        m = p.draw(fn)
        p.lift(-np.clip(p.shift(m, .4, .8) - m, 0, 1) * .1)
        p.lay(GRASS, m * .95, t)


def border(t: float, off: float = 2.2, wild: float = 1, kind: int = 0) -> float:
    """How far a torn or mended place stays off its block's border, along it (0 to 16): a line more or less ragged, {@code off} from the border at
    either end so that it goes on in the next block, whichever {@code kind} it has."""
    waves = ((.75, -.55, .5, .35, -.3), (-.65, .6, .35, -.5, .25))[kind]
    return max(.3, off + wild * sum(a * math.sin(math.pi * (i + 1) * t / 16) for i, a in enumerate(waves)))


CORNER = 4.8                                                            # how far in from its corners a face is cut into pieces, more than any border's line goes


def clip(poly: list, n, d: float) -> list:
    """What of a flat outline lies where n . q <= d."""
    out = []
    for a, b in zip(poly, poly[1:] + poly[:1]):
        sa, sb = a[0] * n[0] + a[1] * n[1] - d, b[0] * n[0] + b[1] * n[1] - d
        if sa <= 1e-9: out.append(a)
        if sa * sb < -1e-12: out.append(tuple(p + (q - p) * sa / (sa - sb) for p, q in zip(a, b)))
    return out


def into(p: Paint, *lines) -> tuple[np.ndarray, np.ndarray]:
    """On a joined set, how far each texel is in from the line of {@link let_in} (less than nothing: beyond it), and from the block's border, wherever
    there is one; {@code lines}: for each side, or one for all."""
    r = p.res
    u, w, n = p.x % r, p.y % r, (p.x // r + 4 * (p.y // r)).astype(int)
    far, off = np.full_like(u, 99.0), np.full_like(u, 99.0)
    for i, (d, t) in enumerate(((w, u), (r - u, w), (r - w, r - u), (u, r - w))):
        on = np.interp(t / r * 16, np.linspace(0, 16, 129), [lines[i % len(lines)](x) * r / 16 for x in np.linspace(0, 16, 129)])
        far, off = np.where(n >> i & 1, far, np.minimum(far, d - on)), np.where(n >> i & 1, off, np.minimum(off, d))
    return far, off


def let_in(line) -> list[tuple[dict, bool, list]]:
    """One look let into another on a face: the second wherever a neighbour is something else, as deep as {@code line} says (0 to 16 along the
    border, clockwise), the first everywhere else. They lie edge to edge in the one plane the neighbours have too: a second coat over the first would
    show its thickness as a dark hair along the border. Gives pieces: when they show, by sides (0 above, 1 right, 2 below, 3 left: whether the
    same block is there), whether they are of the second look, and their outline, across from the left and down."""
    M, end = CORNER, 16 - CORNER
    steps, middle = [0, M / 2, M], [M, 8, end]
    place = (lambda t, o: (t, o), lambda t, o: (16 - o, t), lambda t, o: (16 - t, 16 - o), lambda t, o: (o, 16 - t))
    rect = lambda a0, b0, a1, b1: [(a0, b0), (a1, b0), (a1, b1), (a0, b1)]
    out, least = [({}, False, rect(M, M, end, end))], .9 * min(line(16 * i / 64) for i in range(65))
    for n in range(4):
        before = (n + 3) % 4
        put = lambda when, second, poly, n=n: out.append((when, second, [place[n](*q) for q in poly]))
        put({n: False}, True, rect(0, 0, 16, least))                    # once more in one piece, on what is there already: against the next block's whole edge a cut one lets specks of sky through
        put({n: True}, False, rect(M, 0, end, M))
        for a, b in zip(middle, middle[1:]):
            put({n: False}, True, [(a, 0), (b, 0), (b, line(b)), (a, line(a))]), put({n: False}, False, [(a, line(a)), (b, line(b)), (b, M), (a, M)])
        # the corner between this side, where it begins, and the one before it, where that ends
        put({n: True, before: True}, False, rect(0, 0, M, M))
        for a, b in zip(steps, steps[1:]):
            put({n: False}, True, [(a, 0), (b, 0), (b, line(b)), (a, line(a))])
            under = [(a, line(a)), (b, line(b)), (b, M), (a, M)]
            put({n: False, before: True}, False, under)
            put({n: True, before: False}, True, [(0, a), (line(16 - a), a), (line(16 - b), b), (0, b)]), put({n: True, before: False}, False, [(line(16 - a), a), (M, a), (M, b), (line(16 - b), b)])
            for c, d in zip(steps, steps[1:]):
                part = clip(clip(under, (0, -1), -c), (0, 1), d)
                p, q = (line(16 - c), c), (line(16 - d), d)
                across = (q[1] - p[1], p[0] - q[0])
                for sign in (1, -1):
                    piece = clip(part, (sign * across[0], sign * across[1]), sign * (across[0] * p[0] + across[1] * p[1]))
                    if len(piece) > 2 and abs(sum(u[0] * v[1] - u[1] * v[0] for u, v in zip(piece, piece[1:] + piece[:1]))) > .02:
                        put({n: False, before: False}, sign > 0, piece)
    return out


ON = {                                                                  # a face's points by how far across it and how far down, and what lies above it, right of it, below it and left of it
    'up': (lambda a, b: (a, 16, b), ('north', 'east', 'south', 'west')), 'north': (lambda a, b: (16 - a, 16 - b, 0), ('up', 'west', 'down', 'east')),
    'south': (lambda a, b: (a, 16 - b, 16), ('up', 'east', 'down', 'west')), 'west': (lambda a, b: (0, 16 - b, a), ('up', 'south', 'down', 'north')),
    'east': (lambda a, b: (16, 16 - b, 16 - a), ('up', 'north', 'down', 'south'))}


def inlaid(side: str, first: str, second: str, line, every: list | None = None, edge: str | None = None) -> list[dict]:
    """A side of a block as {@link let_in} has it, as parts of its model; {@code every}: those with a border only at each so many blocks; {@code edge}:
    another look for what lies next to the second."""
    parts, (where, round_) = {}, ON[side]
    for when, other, poly in let_in(line):
        turn = every if every and not all(when.values()) else None
        near = edge if edge and not all(when.values()) else first
        key = json.dumps([{round_[n]: v for n, v in when.items()}, turn], sort_keys=True)
        parts.setdefault(key, []).extend(Face([where(a, b) for a, b in poly], second if other else near, BY[side], side).quads())
    return [{**({'when': w} if w else {}), **({'every': e} if e else {}), 'quads': q} for (w, e), q in ((json.loads(k_), q) for k_, q in parts.items())]


def under(look: str) -> list[dict]:
    """What lies behind the seam between two such blocks side by side, on their tops."""
    y, w = 16 - OVER, 2
    strips = {'north': ((0, 0), (0, -w), (16, -w), (16, 0)), 'south': ((0, 16 + w), (0, 16), (16, 16), (16, 16 + w)), 'west': ((-w, 0), (0, 0), (0, 16), (-w, 16)), 'east': ((16, 0), (16 + w, 0), (16 + w, 16), (16, 16))}
    return [{'when': {side: True}, 'quads': Face([(x, y, z) for x, z in q], look, BY['up'], 'up').quads()} for side, q in strips.items()]


def coat(faces: dict[str, str], by: float = OVER) -> list[dict]:
    """Faces a hair before a block's own ({@code by} less than nothing: behind them, so that no light comes through between the pieces a face is made
    of), no wider than the block, or they would flicker with the next one's."""
    out = []
    for f, t in faces.items():
        axis = [i for i in range(3) if BY[f][i]][0]
        lo, hi = [0, 0, 0], [16, 16, 16]
        (hi if sum(BY[f]) > 0 else lo)[axis] += sum(BY[f]) * by
        e = cube({f: t}, lo=lo, hi=hi)
        if by < 0: e['faces'][f]['cullface'] = f
        out.append(e)
    return out


GRASS = Tone('#2f3825', '#465236', '#626d48', '#7f875f', '#9fa27c')


@makes('road_cracked')
def road_cracked(k):
    """The road where the ground under it gave way: plates, holes down to the bed, grass in every crack."""
    p = asphalt()
    d, own = plates(p, 21, 'plates')
    where = step(p.cloud(70, 'where', octaves=2) + (p.cloud(18, 'where2', octaves=3) - .5) * .3, .12, .28)
    p.lift((own - .5) * .045 * where)
    # plates that went down, and the odd one gone to crumbs
    low = step(own, .20, .17) * where
    p.lift(-low * .018 - np.clip(low - p.shift(low, 1.0, 1.4), 0, 1) * .10 + np.clip(low - p.shift(low, -.8, -1.0), 0, 1) * .05)
    p.lay(SILT, low * step(p.cloud(9, 'silt', octaves=3), .35, .7) * .26, .5)
    crumbs = step(own, .955, .96) * where * step(d, .8, 1.6)
    p.lay(Tone('#3c3a34', '#575248', '#746d5e'), crumbs, .45 + (p.cloud(2.2, 'crumbs', octaves=2) - .5) * .9)
    p.lift(-np.clip(crumbs - p.shift(crumbs, .9, 1.3), 0, 1) * .13)
    wide = .6 + 1.5 * p.cloud(16, 'wide', octaves=3)
    crack = step(d, wide, wide * .45) * where
    p.lay(Tone('#26261f', '#37362c', '#4a483b'), crack * .92, .3)
    p.lift(np.clip(p.shift(crack, .9, .9) - crack, 0, 1) * .07)
    p.lay(DUST, step(d, 4.5, 1) * where * (1 - crack) * .22, .3)
    for i, (cx, cy, r_) in enumerate(((48, 80, 11.5), (176, 48, 13), (112, 176, 12), (240, 208, 10.5), (208, 144, 8), (16, 240, 9.5))):     # each within its own block
        q = np.hypot(p.x - cx, (p.y - cy) * 1.1) / r_ + (p.cloud(9, 'hole', i, octaves=4) - .5) * .7
        m = step(q, 1.0, .94)
        bed = step(q, .78, .7)
        p.lay(Tone('#393935', '#4d4c46', '#63615a'), m, .45 + (p.cloud(2.5, 'edge', i, octaves=2) - .5) * .5)
        p.lay(Tone('#4b4437', '#675d4b', '#847962'), bed, .42 + (p.cloud(5, 'bed', i, octaves=4) - .5) * .7)
        g = p.rng('hole stones', i)
        at_ = [(cx + (g.random() - .5) * r_ * 1.3, cy + (g.random() - .5) * r_ * 1.2, .7 + g.random() * 1.1) for _ in range(22)]
        st = p.draw(lambda dr, to: [dr.ellipse([*to(x - s, y - s * .8), *to(x + s, y + s * .8)], fill=255) for x, y, s in at_]) * m
        p.lift(-np.clip(p.shift(st, .4, .6) - st, 0, 1) * .12)
        p.lay(CONCRETE, st * .85, .34)
        p.lift(-np.clip(m - p.shift(m, 1.0, 1.6), 0, 1) * .16 + np.clip(m - p.shift(m, -.8, -1.0), 0, 1) * .09)
    damp = step(p.cloud(52, 'damp', octaves=2), .38, .6)
    p.lay(MOSS, step(d, 2.0, .4) * where * damp * .72, np.clip(.32 + (p.cloud(3, 'ml', octaves=3) - .5) * .7, 0, 1))
    tufts(p, step(d, 1.6, .8) * where * step(p.cloud(40, 'green', octaves=3), .36, .46), 190, 'cracks', (2.0, 5.4))
    textures = {'up': tex(k, 'road_cracked', p), 'road': at(k, 'asphalt_road_up'), **{f: at(k, t) for f, t in ROADSIDE.items()}}
    model(k, 'road_cracked', textures, {t: (8, 8) for t in textures}, [cube({**{f: '#side' for f in SIDES}, 'down': '#down'}), *coat({'up': '#road'}, -OVER)], parts=inlaid('up', 'up', 'road', border) + under('road'))
    k.state('road_cracked', {'': 'road_cracked'}, False)
    k.show('road_cracked', *[('road_cracked' if x < 5 and 1 < z < 7 or (x, z) == (6, 3) else 'asphalt_road', x, 0, z) for x in range(8) for z in range(8)])


@makes('road_patched')
def road_patched(k):
    """Where the road was opened and closed again: newer asphalt with tar run round its edge; blocks of it side by side are one patch."""
    p = asphalt()
    each = lambda cell, *key, n=8, **kw: np.tile(noise(32 * SS, 32 * SS, cell * SS, 'patched', *key, **kw), (n, n))    # the same in every block: where the sheet and that of its border meet nothing may show
    p.lay(Tone('#373834', '#4d4e49', '#62625c', '#78776f'), .95, np.clip(.45 + (p.cloud(1.6, 'grit', octaves=1) - .5) * .30 + (each(13, 'mid', octaves=3) - .5) * .30, 0, 1))
    p.lay(DUST, step(each(15, 'dust', octaves=3), .45, .8) * .22, .4)
    q = p.crop(0, 0, 128, 128, 'tar')                                   # its border, on a sheet of its own: thin lines on a clear one turn black from afar
    q.wrap = False
    for i in range(4):
        g = p.rng('cr', i)
        c = p.crack(g.random() * 256, g.random() * 256, 40 + g.random() * 40, g.random() * 360, i, width=.6, wander=.4, fork=.08)
        p.lift(-c * .12 + np.clip(p.shift(c, .7, .7) - c, 0, 1) * .04)
    edge = lambda t: border(t, 1.7, .28)
    far, _ = into(q, edge)
    m = step(np.abs(far - .3 - (each(9, 'wide', n=4, octaves=2) - .5) * 1.5), .95, .6)
    m = m * step(each(12, 'worn', n=4, octaves=3), .30, .38)                  # wheels have taken the tar off here and there
    q.lay(Tone('#292c2c', '#3a3e3d', '#50544f'), m * .92, np.clip(.46 + (each(4, 'g', n=4, octaves=3) - .5) * .8, 0, 1))
    textures = {'up': tex(k, 'road_patched', p), 'edge': tex(k, 'road_patched_edge', q), 'road': at(k, 'asphalt_road_up'), **{f: at(k, t) for f, t in ROADSIDE.items()}}
    model(k, 'road_patched', textures, {**{t: (8, 8) for t in textures}, 'edge': 'joined'},
          [cube({**{f: '#side' for f in SIDES}, 'down': '#down'}), *coat({'up': '#road'}, -OVER)], parts=inlaid('up', 'up', 'road', edge, edge='edge') + under('road'))
    k.state('road_patched', {'': 'road_patched'}, False)
    hit = {(1, 1), (2, 1), (3, 1), (4, 1), (2, 2), (3, 2), (6, 3), (5, 5), (5, 6), (5, 7)}
    k.show('road_patched', *[('road_patched' if (x, z) in hit else 'asphalt_road', x, 0, z) for x in range(8) for z in range(8)])


@makes('road_gravel_shoulder')
def road_gravel_shoulder(k):
    """Beside the road: crushed stone trodden into dirt, crumbs of the road, grass that comes up through it."""
    p = Paint(8, 8, 'shoulder').fill(Tone('#46433a', '#5e5a4e', '#777264', '#908a79'), .46)
    wash(p, .8)
    p.lift((p.cloud(5, 'dirt', octaves=5, rough=.65) - .5) * .11)
    stones(p, 'fine', 3200, (.5, 1.1), Tone('#4a4c49', '#6a6b65', '#8b8a80', '#a5a397'), t=(.1, .8), shadow=.07)
    stones(p, 'mid', 900, (1.0, 2.0), Tone('#4a4c49', '#6d6e68', '#8f8e84', '#aaa89c'), t=(.15, .85), shadow=.11)
    stones(p, 'big', 90, (2.0, 3.2), Tone('#54564f', '#787971', '#98978b'), t=(.3, .9), shadow=.14)
    stones(p, 'crumbs', 60, (1.8, 3.6), Tone('#303332', '#454846', '#595b57'), t=(.2, .8), shadow=.14)
    n = p.cloud(40, 'green', octaves=3)
    p.lay(MOSS, step(n + (p.cloud(5, 'green2', octaves=3) - .5) * .5, .72, .86) * .75, np.clip(.36 + (p.cloud(3, 'ml', octaves=3) - .5) * .8, 0, 1))
    tufts(p, step(n, .6, .7), 90, 'shoulder', (2.4, 5.2))
    side = Paint(8, 1, 'shoulderside').fill(Tone('#3d352a', '#54493a', '#6d604c'), .46)
    side.lift((side.cloud(8, 'b', octaves=4, rough=.62) - .5) * .13)
    stones(side, 'side', 260, (.8, 2.2), Tone('#4d4e4a', '#6b6b65', '#8b8a81'))
    model(k, 'road_gravel_shoulder', {'up': tex(k, 'road_gravel_shoulder', p), 'side': tex(k, 'road_gravel_shoulder_side', side)}, {'up': (8, 8), 'side': (8, 1)},
          [cube({**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#side'})])
    k.state('road_gravel_shoulder', {'': 'road_gravel_shoulder'}, False)
    k.show('road_gravel_shoulder', *[('road_gravel_shoulder' if x < 3 else 'road_line_edge[facing=west]' if x == 3 else 'asphalt_road', x, 0, z) for x in range(7) for z in range(7)])


# --- things let into the road


@named
def _mats(name: str) -> Mat:
    """The common materials, and bars from inside concrete: rust gone brown, not orange."""
    if name == 'cast':                                                  # cast iron, polished black by wheels
        def cast() -> Paint:
            p = Paint(2, 2, 'cast').fill(Tone('#1f2122', '#303334', '#444746', '#5b5e5b', '#767871'), .5)
            p.lift((p.cloud(5, 'n', octaves=3) - .5) * .05)
            return p
        return Mat(cast, edge=.09, grime=.3)
    if name.startswith('rail:'):                                        # a folded edge: quiet, a little rust that spreads along it
        def rail() -> Paint:
            p = Paint(2, 2, name).fill(Tone('#4a4e4a', '#686c66', '#868981', '#a2a49a') if name == 'rail:grey' else Tone('#6b6a60', '#8b897d', '#a9a698', '#c0bdae'), .5)
            p.lift((p.cloud(14, 'n', octaves=3) - .5) * .07)
            f = p.cloud(16, 'rust', octaves=4)
            p.lay(Tone('#4a3a30', '#6a5444', '#877060'), step(f, .5, 1) * .55, .5)
            return p
        return Mat(rail, edge=.05, grime=.45)
    if name in ('char', 'cedar', 'rot', 'strap', 'footstone', 'postpaint', 'postrust'):
        return MATS[name]()
    if name != 'rebar':
        return mat(name)

    def bars() -> Paint:
        p = Paint(2, 2, 'rebar').fill(RUST, .42)
        p.lift((p.cloud(4, 'n', octaves=4) - .5) * .16)
        return p
    return Mat(bars, edge=.05, grime=.2)


def _char() -> Paint:
    p = Paint(2.25, 3, 'char')                                          # as far as it is round the beam
    charred(p, 'beam', 4.2, 9.0, 'y')
    long = p.cloud(3.4, 'long', octaves=3, stretch=12)                  # it opens along its grain first
    p.lay('#080706', step(long, .30, .24) * .7)
    p.lift(step(long, .62, .78) * .05)
    f = p.cloud(9, 'left', octaves=5, stretch=3.2)                      # slivers where there is wood left
    p.lay(SCORCH, step(f, .285, .25) * .8, np.clip(.24 + (p.cloud(3, 'g', octaves=3, stretch=6) - .5) * .7, 0, 1))
    p.lay(ASH, step(p.cloud(8, 'ash', octaves=5, stretch=2.2), .62, .80) * .42, np.clip(.22 + (p.cloud(2, 'al', octaves=2) - .5) * .7, 0, 1))
    return p


def _cedar() -> Paint:
    """One piece, its grain upright."""
    p = Paint(2, 2, 'cedar')
    bend = p.cloud(22, 'bend', octaves=2, stretch=3) * 6
    wave = np.sin((p.x + bend) * 2.1) * .5 + np.sin((p.x + bend * 1.6) * .8 + 2) * .5
    p.fill(Tone('#352d25', '#514638', '#6e614f', '#8a7d69', '#a59984'), np.clip(.5 + wave * .13 + (p.cloud(3, 'fine', octaves=3, stretch=9) - .5) * .4, 0, 1))
    p.lay('#80807a', p.cloud(16, 'silver', octaves=3, stretch=3) * .4)
    p.lift(-p.spots('knot', count=4, size=(.8, 1.5)) * .12)
    return p


def _rotten() -> Paint:
    p = Paint(2, 2, 'rot').fill(Tone('#1f1a15', '#332b22', '#4a4033'), .4)
    p.lift((p.cloud(3, 'fine', octaves=3, stretch=7) - .5) * .10)
    p.lay(MOSS, p.patches(.25, 9, 'moss', edge=.1) * .7, .35)
    return p


def _postpaint() -> Paint:
    p = Paint(2, 2, 'postpaint').fill(Tone('#444a43', '#626a60', '#7f877b', '#9ca395'), .52)
    p.lift((p.cloud(26, 'broad', octaves=2) - .5) * .07 + (p.cloud(5, 'brush', octaves=2, stretch=5) - .5) * .03)
    p.lay('#a5a798', step(p.cloud(9, 'chalk', octaves=4), .6, .8) * .35)
    n = p.cloud(6, 'flake', octaves=5, rough=.62, stretch=2.4)
    m = step(n, .725, .74)
    p.lay(RUST, step(n, .62, .74) * .30, .6)
    p.lift(np.clip(p.shift(m, -.6, -.6) - m, 0, 1) * .10)
    p.lay(RUST, m * .9, np.clip(.4 + (p.cloud(3, 'rl', octaves=3) - .5) * .8, 0, 1))
    p.lay(RUST, p.runs('weep', count=12, length=(14, 44), width=(.6, 1.5)) * .32, .5)
    return p


def _postrust() -> Paint:
    p = Paint(2, 2, 'postrust')
    p.fill(RUST, np.clip(.17 + p.cloud(7, 'n', octaves=5, rough=.6) * .5, 0, 1))
    p.lay('#2c2622', p.patches(.3, 7, 'scab', edge=.08) * .55)
    p.lift(p.spots('grain', count=60, size=(.4, .9)) * .05)
    return p


def _footstone() -> Paint:
    p = Paint(2, 2, 'footstone').fill(Tone('#3f413b', '#585a52', '#74756b', '#908f83'), .46)
    p.lift((p.cloud(9, 'b', octaves=4) - .5) * .10 + (p.cloud(1.5, 'grit', octaves=2) - .5) * .06)
    p.lay(MOSS, p.patches(.2, 11, 'moss', edge=.08) * .75, .4)
    return p


MATS = {'char': lambda: Mat(_char, edge=.05, grime=.1, ao=.5), 'cedar': lambda: Mat(_cedar, edge=.07, grime=.35), 'rot': lambda: Mat(_rotten, edge=0, grime=.1, clear=True),
        'strap': lambda: mat('rust'), 'footstone': lambda: Mat(_footstone, edge=.05, grime=.4), 'postpaint': lambda: Mat(_postpaint, edge=.06, chip=RUST, chips=.4, grime=.4),
        'postrust': lambda: Mat(_postrust, edge=.05, grime=.3, clear=True)}


def things(k, id: str, s: Solid, textures: dict, sheets: dict) -> tuple[list, list, list]:
    """A {@link Solid}'s boxes, faces and parts, to go into a model of ours; its texture is added to the model's as 'all'."""
    s.bake(_mats)
    k._png(f'textures/block/{id}_things.png', s)
    textures['all'] = at(k, f'{id}_things')
    m = s.models(textures['all'])[0, 0, 0]
    return m.get('elements', []), m.get('quads', []), m.get('parts', [])


@makes('road_manhole')
def road_manhole(k):
    """A cast-iron cover in its ring, flowers and waves on it as every town has its own; the road round it was laid again."""
    s = Solid('road_manhole', dirt=.5, ground=False)
    s.cyl('y', (8, 8), 7.7, 15, 16.12, 'asphalt', sides=12, caps=(False, True), cap=lambda p: p.lift(-step(np.hypot(p.x - p.w / 2, p.y - p.h / 2), p.w * .44, p.w * .5) * .1))
    s.cyl('y', (8, 8), 6.5, 15, 16.32, 'cast', sides=12, caps=(False, True), detail=1.5, cap=_cover)
    textures = {'up': at(k, 'asphalt_road_up'), **{f: at(k, t) for f, t in ROADSIDE.items()}}
    els, quads, parts = things(k, 'road_manhole', s, textures, {})
    model(k, 'road_manhole', textures, {'up': (8, 8), 'side': (8, 8), 'down': (8, 8)}, [cube({**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#down'})] + els, quads, parts, clear=s.clear)
    k.state('road_manhole', {'': 'road_manhole'}, False)
    k.show('road_manhole', *[('road_manhole' if (x, z) == (1, 1) else 'asphalt_road', x, 0, z) for x in range(3) for z in range(3)])


def _cover(p: Paint) -> None:
    c, R = p.w / 2, p.w / 2
    r, a = np.hypot(p.x - c, p.y - c) / R, np.arctan2(p.y - c, p.x - c)
    p.lay(Tone('#2c231e', '#45372e', '#5d4c40'), step(p.cloud(12, 'rust', octaves=4), .45, 1) * .5, .5)
    up = np.zeros_like(r)
    up = np.maximum(up, step(np.abs(r - .93), .055, .035))              # the ring, and the gap within it
    up = np.maximum(up, step(np.abs(r - .77), .03, .015))
    wave = .60 + .075 * np.cos(a * 10)
    up = np.maximum(up, step(np.abs(r - wave), .035, .018))
    up = np.maximum(up, step(np.abs(r - wave + .12), .028, .012))
    petal = .30 * np.abs(np.cos(a * 2.5)) ** .6 + .05
    up = np.maximum(up, step(np.abs(r - petal), .035, .015))
    up = np.maximum(up, step(r, .08, .05))
    p.lift(-.03)
    p.emboss(up, .2, .16, .7)
    p.lift(up * .05)
    p.lift(-step(np.abs(r - .85), .035, .02) * .16)
    for t in (0, math.pi):
        p.lift(-p.disc(c + math.cos(t) * R * .68, c + math.sin(t) * R * .68, 1.5, .4) * .2)
    p.lay(SILT, step(p.cloud(9, 'silt', octaves=3), .5, .9) * (1 - up) * .45, .5)


SILT = Tone('#4a4537', '#635c4a', '#7d7560')


# --- pavements


def flags(p: Paint, size: float = 16, off=(5, 3), key: str = 'flags', wide: float = .65) -> tuple[np.ndarray, np.ndarray]:
    """Concrete flags: each its own shade and tilt; the joints wide with earth and moss. Gives their number and the joints."""
    n = round(p.w / size)
    x, y = p.x + off[0], p.y + off[1]
    ix, iy = np.floor(x / size).astype(int) % n, np.floor(y / size).astype(int) % n
    r = p.rng(key).random((4, n, n))[:, iy, ix]
    u, v = x % size, y % size
    p.lift((r[0] - .5) * .075 + (u / size - .5) * (r[1] - .5) * .05 + (v / size - .5) * (r[2] - .5) * .05)
    e = np.minimum(np.minimum(u, size - u), np.minimum(v, size - v))
    joint = step(e, wide + .2, wide - .2)
    p.lift((step(np.minimum(u, v), 1.7, .9) * .045 - step(np.minimum(size - u, size - v), 1.7, .9) * .05) * (1 - joint), flat=True)
    p.raise_(-joint * .8)
    return r[3], joint


@makes('sidewalk_paver', 'sidewalk_paver_stairs', 'sidewalk_paver_slab')
def sidewalk_paver(k):
    p = Paint(8, 8, 'paver').fill(Tone('#53554f', '#6d6f67', '#898a80', '#a2a196', '#b6b4a7'), .52)
    wash(p, .8)
    p.lift((p.cloud(1.6, 'grit', octaves=2) - .5) * .05)
    own, joint = flags(p)
    n, off = 16, (5, 3)
    luck = p.rng('luck').random((n, n))[np.floor((p.y + off[1]) / 16).astype(int) % n, np.floor((p.x + off[0]) / 16).astype(int) % n]
    u, v = (p.x + off[0]) % 16, (p.y + off[1]) % 16
    p.lift((own > .86) * .035 - (own < .10) * .05)                      # one laid later, one darker with wet
    sunk = (luck > .93) * (1 - joint)                                   # gone down on one side: its neighbours' edges stand over it
    p.lift(sunk * (-.03 - step(v, 4, .8) * .13 - step(u, 3, .8) * .08 + step(16 - v, 2.2, .8) * .06))
    p.lay(SILT, sunk * step(v, 9, 1) * .5, .5)
    hurt = np.zeros_like(p.x)
    for iy, ix in np.argwhere(p.rng('hurt').random((n, n)) < .13):      # cracked across, or a corner off and the bed showing
        g = p.rng('slab', int(iy), int(ix))
        x0, y0 = ix * 16 - off[0], iy * 16 - off[1]
        a, b = g.uniform(3, 13), g.uniform(3, 13)
        ends = [((a, 0), (b, 16)), ((0, a), (16, b)), ((a, 0), (16, b)), ((0, a), (b, 16))][g.integers(4)]
        mid = (ends[0][0] + ends[1][0]) / 2 + g.normal(0, 1.6), (ends[0][1] + ends[1][1]) / 2 + g.normal(0, 1.6)
        c = p.draw(lambda d, to: d.line([to(x0 + ends[0][0], y0 + ends[0][1]), to(x0 + mid[0], y0 + mid[1]), to(x0 + ends[1][0], y0 + ends[1][1])], fill=255, width=3), .1)
        p.lift(np.clip(p.shift(c, .8, .8) - c, 0, 1) * .025)
        hurt = np.maximum(hurt, c * .9)
        if g.random() < .5:
            cx, cy, k_ = g.choice([0, 16]), g.choice([0, 16]), g.uniform(3.5, 6.5)
            c = p.draw(lambda d, to: d.polygon([to(x0 + cx, y0 + cy), to(x0 + abs(cx - k_), y0 + cy), to(x0 + abs(cx - k_ * .7), y0 + abs(cy - k_ * .5)), to(x0 + cx, y0 + abs(cy - k_ * .9))], fill=255), .1)
            hurt = np.maximum(hurt, c)
    lost = step(own, .0075, .0070)                                      # one lifted out, the sand it lay in
    hurt = np.maximum(hurt, lost)
    p.lift(-np.clip(hurt - p.shift(hurt, .8, 1.2), 0, 1) * .12)
    p.lay(Tone('#37352b', '#4e4b3d', '#666150', '#7c7663'), hurt * .88, .42 + (p.cloud(5, 'sand', octaves=4) - .5) * .7)
    p.lay(Tone('#34332a', '#4a483b', '#5f5c4b'), joint * .82, .45 + (p.cloud(12, 'fill', octaves=3) - .5) * .7)
    seam_ = step(np.minimum(np.minimum(u, 16 - u), np.minimum(v, 16 - v)), 3.4, .4)
    green = p.cloud(46, 'green', octaves=3) * .7 + p.cloud(7, 'green2', octaves=4, rough=.6) * .3
    p.lay(Tone('#4b4c3b', '#626248', '#78775a'), step(green + seam_ * .22, .74, .96) * .55, .5)       # dust and the first green on it
    m = np.maximum(np.maximum(joint, hurt * .9) * step(green, .40, .52), step(green + seam_ * .26, .97, 1.03))
    p.lay(MOSS, m * .82, np.clip(.26 + (p.cloud(3, 'ml', octaves=3) - .5) * .7, 0, 1))
    tufts(p, np.maximum(joint, hurt) * step(green, .50, .58), 62, 'joints', (1.8, 4.2))
    p.lay(DAMP, p.patches(.2, 40, 'wet', edge=.3) * .22, .5)
    side = Paint(8, 4, 'paverside').fill(CONCRETE, .54)
    wash(side)
    _, _, own, dx, dy = courses(side, 32, 16, .5, 'kerb')
    side.lift((own - .5) * .06)
    side.joint(bevel(side, 32, 16, .5, .9, .06, .06), .1)
    side.lay(DAMP, side.runs('d', count=60, top=[0, 32, 64, 96], length=(6, 28), width=(1, 5)) * .35, .5)
    seams = np.maximum(step(dy, 2.6, .3), step(dx, 1.6, .3) * .8)        # moss sits on the ledge of a joint, not on a sheer face
    n = side.cloud(15, 'moss', octaves=4, rough=.6) * .6 + seams * .5
    q = np.quantile(n, .965)
    side.lay(MOSS, step(n, q, q + .04) * .8, np.clip(.28 + (side.cloud(3, 'ml', octaves=3) - .5) * .7, 0, 1))
    k.cube('sidewalk_paver', {'side': side, 'up': p, 'down': side}, {'side': (8, 4), 'up': (8, 8), 'down': (8, 4)}, stairs=True, slab=True)
    st = lambda x, z, y, i: (f'sidewalk_paver_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]', x, y, z)
    k.show('sidewalk_paver steps', *[(st(x, z, z, 0)) for x in range(4) for z in range(3)], *[('sidewalk_paver', x, y, z) for x in range(4) for z in range(1, 6) for y in range(min(z, 3))])


@makes('tactile_bars', 'tactile_dots')
def tactile(k):
    """The yellow path for the blind: bars that lead, dots that warn; worn grey where feet went."""
    def pad(kind: str, axis: str) -> Paint:
        p = Paint(8, 8, 'tactile', kind).fill(Tone('#665d43', '#837853', '#a09365', '#b8ab80', '#c9be9a'), .5)
        wash(p, .8)
        p.lift((p.cloud(1.8, 'grit', octaves=2) - .5) * .045)
        own, joint = flags(p, 16, (0, 0), 'pads', .55)
        p.lay(Tone('#6b6d65', '#888980', '#a3a398'), step(own, .90, .905) * .92, .5)               # made good with plain ones
        a, b = ways(p, axis)
        if kind == 'bars':
            up = strip(a, 2, 1.7, 4) * strip(b, 8, 12.4, 16)
        else:
            up = step(np.hypot((p.x % 4) - 2, (p.y % 4) - 2), 1.3, .9)
        up = up * (1 - joint)
        faded = p.cloud(30, 'faded', octaves=4) * .7 + p.cloud(5, 'faded2', octaves=3) * .3
        p.lay(Tone('#72726a', '#8d8c82', '#a5a498'), step(faded + up * .22, .52, .92) * .72, .5)    # the colour is gone first where feet touched
        p.lift(up * .035)
        p.emboss(up, .075, .12, .6)
        p.lay(SILT, step(p.cloud(13, 'silt', octaves=4), .45, .95) * (1 - up) * .5, .35)
        p.lay(Tone('#34332a', '#4a483b', '#5f5c4b'), joint * .8, .4)
        p.lay(MOSS, joint * step(p.cloud(20, 'm', octaves=3), .55, .65) * .8, .4)
        return p
    for id, kind in (('tactile_bars', 'bars'), ('tactile_dots', 'dots')):
        states = {}
        for axis in ('zx' if kind == 'bars' else 'z'):
            name = id if axis == 'z' else f'{id}_x'
            model(k, name, {'up': tex(k, name, pad(kind, axis)), 'side': at(k, 'sidewalk_paver')}, {'up': (8, 8), 'side': (8, 4)}, [cube({**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#side'})],
                  item=None if axis == 'z' else '')
            for f in ALONG[axis] if kind == 'bars' else FACINGS:
                states[f] = name
        k.raw_state(id, {'variants': {f'facing={f}': {'model': at(k, states[f])} for f in FACINGS}})
    k.show('tactile', *[('tactile_dots[facing=north]' if x == 2 and z == 3 else 'tactile_bars[facing=north]' if x == 2 else 'tactile_bars[facing=east]' if z == 3 and x > 2 else 'sidewalk_paver', x, 0, z) for x in range(6) for z in range(6)])


# --- Edges of roads ---


def every_of(parts: list[dict], axis: str, step_: int, at_: list[int]) -> list[dict]:
    """The same parts at some of each so many blocks along an axis."""
    return [{**p, 'every': [axis, step_, n]} for n in at_ for p in parts]


@makes('road_curb')
def road_curb(k):
    """The kerb, the road on the side it faces: a concrete gutter, a row of kerbstones that stand up from it, earth behind them with grass
    in it. One stone in four is knocked askew, one has lost a corner."""
    s = Solid('road_curb', along='x', ground=False, dirt=.6)
    s.box((0, 15, 1.6), (16, 16.2, 7.4), 'concrete', only=('up', 'north'), hollow=True, on={'up': lambda p: (p.lift(-step(p.y, p.h - 4, p.h) * .1), p.lay(SILT, step(p.y + p.cloud(9, 'silt', octaves=3) * 6, p.h - 1, p.h + 3) * .8, .4),
              p.lay(MOSS, step(p.y + p.cloud(6, 'moss', octaves=3) * 8, p.h + 1, p.h + 3) * .9, .4), seam(p, 0, 1.6, p.w, 1.6, .7, .1))})
    joint = lambda p: (p.lift(-(p.box(-1, 0, 1.0, p.h, .4) + p.box(p.w - 1, 0, p.w + 1, p.h, .4)) * .12), p.lay(MOSS, (p.box(-1, p.h * .3, 1.4, p.h, .6) + p.box(p.w - 1.4, p.h * .4, p.w + 1, p.h, .6)) * .8, .35))

    def face(p):
        p.lay(DAMP, step(p.y + p.cloud(7, 'damp', octaves=3) * 3, p.h - 1.5, p.h + 1.5) * .35, .5)
        p.lay(MOSS, step(p.y + p.cloud(9, 'moss', octaves=3) * 5, p.h + .4, p.h + 2) * .9, .38)
        joint(p)
    for n in range(4):
        with s.only(every=('x', 4, n)):
            tilt = {1: ('z', 1.6, (8, 16, 9.5)), 3: ('y', 2.2, (8, 16, 9.5))}.get(n, ('y', 0, (8, 16, 9.5)))
            down = {1: -.35}.get(n, 0)
            with s.turned(tilt, move=(0, down, 0)):
                end = 12.4 if n == 2 else 15.8
                s.box((.2, 15.9, 7.6), (end, 18.2, 11.8), 'concrete', skip=('down',), on={'side': face}, loose=True)
                s.box((.2, 18.2, 8.3), (end, 19, 11.8), 'concrete', skip=('down',), on={'up': joint}, loose=True)
                if n == 2:                                              # its corner went under a wheel
                    s.box((12.4, 15.9, 8.6), (15.8, 17.1, 11.8), 'concrete', skip=('down', 'west'), loose=True, on=lambda p: p.lift((p.cloud(3, 'rough', octaves=3) - .5) * .2))
                    s.box((12.9, 16.1, 5.0), (14.8, 17.2, 6.6), 'concrete', skip=('down',), loose=True)
    textures = {'up': at(k, 'asphalt_road_up'), **{f: at(k, t) for f, t in ROADSIDE.items()}, 'verge': tex(k, 'road_curb_verge', _verge())}
    els, quads, parts = things(k, 'road_curb', s, textures, {})
    model(k, 'road_curb', textures, {'up': (8, 8), 'side': (8, 8), 'down': (8, 8), 'verge': (4, 4)},
          [cube({**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#down'}), cube({'up': '#verge'}, lo=(0, 15, 11.8), hi=(16, 16.15, 16))] + els, quads, parts, clear=s.clear)
    k.state('road_curb', {'': 'road_curb'})
    k.shape('road_curb', [(0, 0, 0, 16, 16, 16), (0, 16, 8, 16, 19, 12)])
    row = lambda z, id, f='north': [(f'{id}[facing={f}]' if f else id, x, 0, z) for x in range(6)]
    k.show('road_curb', *row(0, 'asphalt_road', ''), *row(1, 'road_line_edge', 'south'), *row(2, 'road_curb'), *row(3, 'sidewalk_paver', ''), *row(4, 'sidewalk_paver', ''))


def _verge() -> Paint:
    """The strip of earth between kerb and pavement: washed-in dirt with grit in it, moss where it stays wet, a blade here and there."""
    p = Paint(4, 4, 'verge').fill(Tone('#3d382e', '#544d40', '#6b6353', '#857c69'), .44)
    p.lift((p.cloud(5, 'dirt', octaves=5, rough=.6) - .5) * .12)
    stones(p, 'grit', 260, (.4, .9), Tone('#54544e', '#737269', '#918f84'), t=(.2, .8), shadow=.06)
    m = step(p.cloud(17, 'm', octaves=4), .47, .56)
    p.lay(MOSS, m * .82, np.clip(.36 + (p.cloud(3.5, 'ml', octaves=2) - .5) * .4, 0, 1))
    p.lift(np.clip(m - p.shift(m, .8, .8), 0, 1) * .04 - np.clip(p.shift(m, .8, .8) - m, 0, 1) * .05)
    tufts(p, m, 14, 'verge', (1.6, 3.2))
    return p


@makes('gutter_grate')
def gutter_grate(k):
    """A side ditch under concrete lids, two to a block, each with its hand hole; at every fourth block a steel grating over the dark of it."""
    s = Solid('gutter_grate', along='x', ground=False, dirt=.8)
    rim = lambda p: (p.lay(SILT, step(p.cloud(8, 'silt', octaves=3), .55, .9) * .5, .5),)
    for z0, z1 in ((1.4, 3.4), (12.6, 14.6)):
        s.box((0, 14.8, z0), (16, 16.3, z1), 'concrete', only=('up', 'north', 'south'), on={'up': rim})

    def lid(side):
        def on(p):
            p.lift((p.cloud(14, 'own', side, octaves=2) - .5) * .09)
            p.lay(DAMP, step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)) + p.cloud(5, 'e', side, octaves=3) * 3, 3.4, 1.4) * .5, .4)
            x = p.w if side == 'a' else 0
            for y in (p.h * .3, p.h * .7):
                hole = step(np.maximum(np.abs(p.x - x) - 1.0, np.abs(p.y - y) - 1.6), .55, .15)
                p.lay(Tone('#2c2d29', '#3b3c36', '#4b4b43'), hole * .92, .35)
                p.lift(np.clip(p.shift(hole, -.4 if x else .4, -.7) - hole, 0, 1) * .08)
            p.lay(MOSS, step(p.cloud(8, 'moss', side, octaves=4) - step(np.abs(p.x - x), 7, 3) * .3, .80, .90) * .85, .4)
        return on
    for n in range(4):
        with s.only(every=('x', 4, n)):
            if n != 2:
                s.box((0, 13.9, 3.4), (16, 14.1, 12.6), 'soil', only=('up',), on={'up': lambda p: p.lift(-.2)})      # seen only through the gaps
                for side, x0, x1 in (('a', .15, 7.9), ('b', 8.1, 15.85)):
                    sunk = -.45 if (n, side) == (1, 'b') else 0
                    with s.turned(('z', {(1, 'b'): 1.3, (3, 'a'): -.9}.get((n, side), 0), ((x0 + x1) / 2, 16, 8)), move=(0, sunk, 0)):
                        s.box((x0, 14.6, 3.6), (x1, 16.2, 12.4), 'concrete', skip=('down',), on={'up': lid(side)}, loose=True)
            else:
                s.box((0, 9, 3.4), (16, 9.2, 12.6), 'soil', only=('up',), on={'up': lambda p: (p.lift(-.16), p.lay('#1d2324', step(p.cloud(12, 'wet', octaves=3), .4, .55) * .8))})
                s.box((0, 9, 3.2), (16, 14.8, 3.4), 'concrete', only=('south',), on={'south': lambda p: p.lift(-p.y / p.h * .2 - .1)})
                s.box((0, 9, 12.6), (16, 14.8, 12.8), 'concrete', only=('north',), on={'north': lambda p: p.lift(-p.y / p.h * .2 - .1)})
                s.box((0, 9, 3.4), (.2, 16.1, 12.6), 'concrete', only=('east', 'up'), on={'east': lambda p: p.lift(-p.y / p.h * .2 - .1)})
                s.box((15.8, 9, 3.4), (16, 16.1, 12.6), 'concrete', only=('west', 'up'), on={'west': lambda p: p.lift(-p.y / p.h * .2 - .1)})
                for z in (3.5, 11.9):
                    s.box((.2, 14.9, z), (15.8, 16.15, z + .6), 'iron', skip=('down',))
                for x in range(9):
                    s.box((.95 + x * 1.72, 14.7, 4.1), (1.55 + x * 1.72, 16.05, 11.9), 'steel', only=('up', 'west', 'east'), hollow=True, on={'up': lambda p: p.lay(RUST, step(p.cloud(9, 'r', octaves=3), .35, .8) * .7, .45)})
                s.box((.2, 15.4, 7.7), (15.8, 15.9, 8.2), 'iron', only=('up', 'north', 'south'), hollow=True)
    textures = {'up': at(k, 'asphalt_road_up'), **{f: at(k, t) for f, t in ROADSIDE.items()}}
    els, quads, parts = things(k, 'gutter_grate', s, textures, {})
    base = [cube({**{f: '#side' for f in SIDES}, 'down': '#down'})] + [{**cube({'up': '#up'}, lo=(0, 15, a), hi=(16, 16, b))} for a, b in ((0, 3.4), (12.6, 16))]
    model(k, 'gutter_grate', textures, {'up': (8, 8), 'side': (8, 8), 'down': (8, 8)}, base + els, quads, parts, clear=s.clear)
    k.state('gutter_grate', {'': 'gutter_grate'})
    k.show('gutter_grate', *[(f'gutter_grate[facing=north]' if z == 1 else 'asphalt_road' if z == 0 else 'sidewalk_paver', x, 0, z) for x in range(6) for z in range(3)])


# --- Trim: slabs, caps, mouldings, the highway ---------------------------------------------------------------------
#
# These run for tens of blocks, so they too take their paint from sheets that go on over the world.


@makes()
def trim(k):
    """The pale cast stuff of ledges and edges, 8 blocks to a sheet, with and without what runs down it from above."""
    p = Paint(8, 8, 'trim').fill(Tone('#555853', '#757771', '#959790', '#aeafa5', '#c4c3b7'), .58)
    wash(p, 1.1)
    p.lift((p.cloud(1.8, 'grit', octaves=2) - .5) * .035)
    p.lift(-p.spots('pit', count=260, size=(.3, .7)) * .09)
    for i, (x, y, n, a) in enumerate(((30, 40, 30, 80), (150, 100, 40, 100), (210, 200, 30, 60), (80, 170, 26, 130))):
        c = p.crack(x, y, n, a, i, width=.5, wander=.4, fork=.1)
        p.lift(-c * .15 + np.clip(p.shift(c, .6, .6) - c, 0, 1) * .05)
    drips(p, 'long', 24, (30, 110), (2, 7), .26, DAMP, .7, 1.4)
    top = like(p)
    from_top(top, .8, each=5, length=(5, 24))
    top.lay(RUST, top.runs('rust', count=26, top=[32 * n for n in range(8)], length=(8, 26), width=(.8, 2.6)) * .5, .5)
    m = step(top.cloud(13, 'moss', octaves=5, rough=.6) - (top.y % 32) / 32 * .55, .62, .68)
    top.lay(MOSS, m * .9, np.clip(.36 + (top.cloud(3, 'ml', octaves=3) - .5) * .8, 0, 1))
    foot = like(p)
    at_foot(foot, .7, .35)
    lee = like(p)                                                       # the outside of a wall under a coping two sixteenths thick: what drips off that
    lee.lift(-(lee.every(128, 1.2, 'x') * .2) + lee.every(128, .8, 'x', 1.3) * .05)
    xs, tops = [], []
    for x, y, g in cells(lee, 'lee'):
        for _ in range(g.integers(2, 8)):
            xs.append(x + g.uniform(1, 31)), tops.append(y + 4)
    m = lee.runs('lee', xs=xs, top=tops, length=(8, 27), width=(1, 4.5), soft=.8)
    lee.lay(DAMP, m * .6, .5)
    lee.lay(DAMP, step(lee.y % 32, 10, 3) * step(lee.cloud(17, 'band', octaves=3), .3, .8) * .4, .5)
    lee.lay(RUST, lee.runs('lee rust', xs=[1, 129] + xs[::14], top=tops[:1] * 2 + tops[::14], length=(12, 27), width=(.8, 2.4)) * .5, .55)
    tex(k, 'town_trim_lee', lee)
    tex(k, 'town_trim', p)
    tex(k, 'town_trim_top', top)
    tex(k, 'town_trim_foot', foot)


TRIM = {'trim': 'town_trim', 'lee': 'town_trim_lee', 'top': 'town_trim_top', 'foot': 'town_trim_foot', 'cap': 'town_wall_top', 'under': 'town_wall_under'}


def trims(k, *names: str) -> tuple[dict, dict]:
    return {n: at(k, TRIM[n]) for n in names}, {n: (4, 4) if n == 'under' else (8, 8) for n in names}


def prism(profile: list[tuple], ends: list[list[int]] | None = None, end: str = 'trim', x0: float = 0, x1: float = 16) -> list[Face]:
    """What has the same outline all along x: {@code profile} is its corners (z, y, look of the side that starts there or None), going round so
    that the outside is on the left as seen from the east. {@code ends}: the outline as convex pieces (by corner), closed only where the row ends."""
    out, n = [], len(profile)
    for i, (z, y, look) in enumerate(profile):
        z2, y2, _ = profile[(i + 1) % n]
        if look:
            o = (0, z2 - z, -(y2 - y))
            on = lambda v: 'north' if v == 0 else 'south' if v == 16 else None
            cull = on(z) if z == z2 else ('down' if y == 0 else 'up' if y == 16 else None) if y == y2 else None
            out.append(Face([(x0, y, z), (x1, y, z), (x1, y2, z2), (x0, y2, z2)], look, o, cull))
    for x, side, s in ((x0, 'west', -1), (x1, 'east', 1)):
        for piece in ends or [list(range(n))]:
            out.append(Face([(x, profile[i][1], profile[i][0]) for i in piece], end, (s, 0, 0), side, {side: False}))
    return out


def extruded(k, id: str, faces: list[Face], textures: dict, sheets: dict, shape: list, more: Solid | None = None, elements=()) -> None:
    quads, parts = grouped(faces)
    els = list(elements)
    if more:
        e, q, p = things(k, id, more, textures, sheets)
        els, quads, parts = els + e, quads + q, parts + p
    model(k, id, textures, sheets, els, quads, parts, clear=bool(more and more.clear))
    k.state(id, {'': id})
    k.shape(id, shape)


@makes('parapet_cap')
def parapet_cap(k):
    """The coping on a parapet: a slab with a fall both ways, wider than the wall, that drips clear of it."""
    faces = prism([(17, 0, 'under'), (-1, 0, 'top'), (-1, 2.2, 'cap'), (1.5, 3, 'cap'), (14.5, 3, 'cap'), (17, 2.2, 'top')], end='top')
    textures, sheets = trims(k, 'top', 'cap', 'under')
    extruded(k, 'parapet_cap', faces, textures, sheets, [(0, 0, -1, 16, 3, 17)])
    k.show('parapet_cap', *[('parapet_cap[facing=north]', x, 2, 0) for x in range(6)], *[('town_plaster_white', x, y, 0) for x in range(6) for y in range(2)])


@makes('cornice')
def cornice(k):
    """A moulding along a wall: three steps out, the top one with a drip."""
    p = [(16, 4.5, 'under'), (14.2, 4.5, 'trim'), (14.2, 8, 'under'), (12.6, 9.6, 'trim'), (12.6, 11.4, 'under'), (9.6, 12.6, 'top'), (9.6, 15.2, 'cap'), (10.4, 16, 'cap'), (16, 16, 'trim')]
    faces = prism(p, [[0, 1, 2, 8], [2, 3, 4, 8], [4, 5, 6, 7, 8]], 'top')
    textures, sheets = trims(k, 'trim', 'top', 'cap', 'under')
    extruded(k, 'cornice', faces, textures, sheets, [(0, 5, 14, 16, 12, 16), (0, 12, 10, 16, 16, 16)])
    k.show('cornice', *[('cornice[facing=north]', x, 2, -1) for x in range(5)], *[('town_plaster_ochre', x, y, 0) for x in range(5) for y in range(4)])


@makes('concrete_pilaster')
def concrete_pilaster(k):
    """A pier on a wall's face: a plinth where it stands, a head where it ends."""
    side = lambda look, lo, hi, faces=('north', 'west', 'east', 'south'): cube({f: look for f in faces}, lo=lo, hi=hi)
    whole = lambda look: [side(look, (3.5, 0, 12), (12.5, 16, 16))]
    # plinth and head: their backs only beside the pier's own, which reaches from top to bottom
    wide = lambda look, y0, y1: [side(look, (2.4, y0, 10.8), (13.6, y1, 16), ('north', 'west', 'east')), side(look, (2.4, y0, 10.8), (3.5, y1, 16), ('south',)), side(look, (12.5, y0, 10.8), (13.6, y1, 16), ('south',))]
    parts = [{'when': {'up': True, 'down': True}, 'elements': whole('#trim')}, {'when': {'up': False}, 'elements': whole('#top')}, {'when': {'up': True, 'down': False}, 'elements': whole('#foot')},
             {'when': {'down': False}, 'elements': wide('#foot', 0, 4.4) + [side('#under', (2.4, 0, 10.8), (13.6, 4.4, 16), ('down',)), side('#cap', (2.4, 0, 10.8), (13.6, 4.4, 16), ('up',))]},
             {'when': {'up': False}, 'elements': wide('#top', 13, 16) + [side('#cap', (2.4, 13, 10.8), (13.6, 16, 16), ('up',)), side('#under', (2.4, 13, 10.8), (13.6, 16, 16), ('down',))]}]
    textures, sheets = trims(k, 'trim', 'top', 'foot', 'cap', 'under')
    model(k, 'concrete_pilaster', textures, sheets, parts=parts)
    k.state('concrete_pilaster', {'': 'concrete_pilaster'})
    k.shape('concrete_pilaster', [(3, 0, 12, 13, 16, 16)])
    k.show('concrete_pilaster', *[('concrete_pilaster[facing=north]', x, y, -1) for x in (0, 3) for y in range(3)], *[('town_tile_brown', x, y, 0) for x in range(4) for y in range(3)])


@makes('concrete_canopy')
def concrete_canopy(k):
    """The slab over a door or under a balcony, in the upper half of its block, its front and ends free. At every fourth block the lower edge
    has burst: the bars show, rusted, one hanging."""
    whole = [(16, 8, 'under'), (1.6, 8, 'under'), (0, 9.2, 'top'), (0, 16, 'cap'), (16, 16, 'top')]
    burst = [(16, 8, 'under'), (3.4, 8, 'bare'), (2.2, 10.2, 'bare'), (0, 12.4, 'top'), (0, 16, 'cap'), (16, 16, 'top')]
    textures, sheets = trims(k, 'top', 'cap', 'under')
    rough = Paint(4, 4, 'burst').fill(Tone('#3f403c', '#5b5c56', '#77776f', '#929187'), .45)
    rough.lift((rough.cloud(4, 'r', octaves=4, rough=.65) - .5) * .22)
    stones(rough, 'aggregate', 260, (.7, 1.6), CONCRETE, t=(.2, .8))
    rough.lay(RUST, rough.patches(.2, 9, 'rust', edge=.4) * .4, .5)
    textures['bare'], sheets['bare'] = tex(k, 'town_concrete_bare', rough), (4, 4)

    def group(profile, at_):
        q, p = grouped(prism(profile, end='top'))
        return every_of([{'when': {}, 'quads': q}] + p, 'x', 4, at_)
    # where the burst edge meets a sound one, the broken end of that
    lost = [(1.6, 8), (0, 9.2), (0, 12.4), (2.2, 10.2), (3.4, 8)]
    broken = [Face([(x, y, z) for z, y in lost], 'bare', (o, 0, 0), None, {side: True}) for x, o, side in ((.02, 1, 'west'), (15.98, -1, 'east'))]
    parts = [{a: b for a, b in p.items() if b or a != 'when'} for p in group(whole, [0, 1, 3]) + group(burst, [2]) + every_of(grouped(broken)[1], 'x', 4, [2])]
    s = Solid('concrete_canopy', along='x', ground=False)
    with s.only(every=('x', 4, 2)):
        s.tube([(0, 11.0, 1.5), (6, 10.9, 1.4), (12, 11.1, 1.5), (16, 11.0, 1.5)], .36, 'rebar', ends=False)
        s.tube([(0, 9.0, 3.0), (5.2, 8.9, 2.9), (8.2, 8.4, 2.2), (10.0, 5.6, 1.4), (10.3, 3.6, .8)], .36, 'rebar')
        s.tube([(14.2, 9.0, 3.0), (16, 9.0, 3.0)], .36, 'rebar', ends=False)
        for x in (3.4, 11.6):
            s.tube([(x, 8.8, 3.3), (x + .1, 11.6, .9)], .28, 'rebar', ends=False)
    e, q, p = things(k, 'concrete_canopy', s, textures, sheets)
    model(k, 'concrete_canopy', textures, sheets, e, q, parts + p, clear=s.clear)
    k.state('concrete_canopy', {'': 'concrete_canopy'})
    k.shape('concrete_canopy', [(0, 8, 0, 16, 16, 16)])
    k.show('concrete_canopy', *[('concrete_canopy[facing=north]', x, 2, 0) for x in range(6)], *[('town_plaster_grey', x, y, 1) for x in range(6) for y in range(4)])


# --- the highway


TEAL = Tone('#36403b', '#4e5c54', '#69786e', '#879488', '#a6afa2')


@makes('highway_girder')
def highway_girder(k):
    """A plate girder of the elevated road: a web set back between flanges, a stiffener every two blocks, splice plates with their bolts.
    Flanges show at its top and foot, however many blocks high it is; it looks the same from every side."""
    p = Paint(8, 8, 'girder').fill(TEAL, .52)
    wash(p, 1.4)
    p.lay('#8fa093', step(p.cloud(30, 'chalk', octaves=4), .5, 1) * .3)
    for x in (56, 184):                                                 # spliced: a plate over the joint, its bolts in rows
        m = p.box(x - 11, 0, x + 11, 256, .2)
        p.lift(m * .02)
        p.emboss(m, .10, .13)
        p.lift(-p.box(x - .5, 0, x + .5, 256, .2) * .2)
        dots = np.zeros_like(p.x)
        for dx in (-8, -4.4, 4.4, 8):
            dots = np.maximum(dots, step(np.hypot(p.x - x - dx, (p.y % 4) - 2), 1.05, .6))
        p.emboss(dots, .08, .12, .6)
        p.lay(RUST, dots * step(p.cloud(9, 'bolts', x, octaves=3), .55, .8) * .5, .5)
    # it starts where water stands: at the stiffeners, at the splices, and runs down from there
    near = np.maximum(step(np.abs((p.x - 16 + 32) % 64 - 32), 8, 1), step(np.abs((p.x - 56 + 64) % 128 - 64), 15, 9))
    f = p.cloud(9, 'rust', octaves=5, rough=.6, stretch=2.4) * .75 + near * .22 + p.cloud(50, 'rust where', octaves=2) * .25
    q = np.quantile(f, .955)
    p.lay(Tone('#5d3d2b', '#7f553b', '#9d7150'), step(f, q - .16, q) * .35, .5)
    p.lay(RUST, step(f, q, q + .05) * .85, np.clip(.55 - (f - q) + (p.cloud(4, 'rt', octaves=3) - .5) * .5, .05, .9))
    drips(p, 'long', 40, (24, 90), (1.4, 5), .36, DAMP, .5, 1.2)
    drips(p, 'rusty', 16, (20, 70), (.8, 2.4), .3, RUST, .6, .6)
    top, foot = like(p), like(p)
    from_top(top, .8, each=4, length=(6, 28))
    top.lay(RUST, top.runs('joint', count=40, top=[32 * n for n in range(8)], length=(8, 28), width=(1, 4)) * .55, .5)
    y = 32 - foot.y % 32
    f = foot.cloud(13, 'eaten', octaves=5, rough=.6) + step(y, 17, 2) * .55
    foot.lay(Tone('#5d3d2b', '#7f553b', '#9d7150'), step(f, .66, 1.05) * .5, .5)
    foot.lay(RUST, step(f, 1.0, 1.08) * .9, np.clip(.5 + (foot.cloud(4, 'rt', octaves=3) - .5) * .6, 0, 1))
    foot.lift(-step(y, 6, 2) * .09)
    flange = Paint(4, 4, 'flange').fill(TEAL, .46)
    wash(flange, 1.4)
    f = flange.cloud(11, 'rust', octaves=5, rough=.6)
    q = np.quantile(f, .74)
    flange.lay(RUST, step(f, q - .1, q + .05) * .85, np.clip(.5 - (f - q) * .8 + (flange.cloud(4, 'rt', octaves=3) - .5) * .5, .05, .9))
    textures = {'side': tex(k, 'highway_girder', p), 'top': tex(k, 'highway_girder_top', top), 'foot': tex(k, 'highway_girder_foot', foot), 'flange': tex(k, 'highway_girder_flange', flange)}
    sheets = {'side': (8, 8), 'top': (8, 8), 'foot': (8, 8), 'flange': (4, 4)}
    parts = []
    IN, LIP = 2.4, 1.7
    for look, when in (('#side', {'up': True, 'down': True}), ('#top', {'up': False}), ('#foot', {'up': True, 'down': False})):
        web = []
        for lo, hi, sides, more in (((IN, 0, IN), (16 - IN, 16, 16 - IN), SIDES, {}), ((0, 0, IN), (IN, 16, 16 - IN), ('north', 'south'), {'west': True}), ((16 - IN, 0, IN), (16, 16, 16 - IN), ('north', 'south'), {'east': True}),
                                    ((IN, 0, 0), (16 - IN, 16, IN), ('west', 'east'), {'north': True}), ((IN, 0, 16 - IN), (16 - IN, 16, 16), ('west', 'east'), {'south': True})):
            e = cube({f: look for f in sides}, lo=lo, hi=hi)
            for f in e['faces']:
                e['faces'][f]['cullface'] = f
            parts.append({'when': {**when, **more}, 'elements': [e]})
    parts.append({'when': {'up': False}, 'elements': [cube({f: '#flange' for f in SIDES + ('up', 'down')}, lo=(0, 16 - LIP, 0))]})
    parts.append({'when': {'down': False}, 'elements': [cube({f: '#flange' for f in SIDES + ('up', 'down')}, hi=(16, LIP, 16))]})
    for f in SIDES:
        lo, hi = {'north': ((7.4, 0, .5), (8.6, 16, IN)), 'south': ((7.4, 0, 16 - IN), (8.6, 16, 15.5)), 'west': ((.5, 0, 7.4), (IN, 16, 8.6)), 'east': ((16 - IN, 0, 7.4), (15.5, 16, 8.6))}[f]
        faces = [f] + (['west', 'east'] if f in ('north', 'south') else ['north', 'south'])
        e = cube({g: '#side' for g in faces}, lo=lo, hi=hi)
        for g in e['faces']:
            e['faces'][g]['cullface'] = f
        parts.append({'when': {f: False}, 'every': ['x' if f in ('north', 'south') else 'z', 2, 0], 'elements': [e]})
    model(k, 'highway_girder', textures, sheets, parts=parts)
    k.state('highway_girder', {'': 'highway_girder'}, False)
    k.show('highway_girder', *[('highway_girder', x, y, 0) for x in range(8) for y in range(2)])


@makes('highway_soffit')
def highway_soffit(k):
    """The deck between the girders, seen from below: cast on boards, wet through at its joints, white with lime where it drips."""
    p = Paint(8, 8, 'soffit deck').fill(CONCRETE, .55)
    wash(p, 1)
    n = (p.x // 8).astype(int)
    p.lift((p.rng('boards').random(32)[n] - .5) * .035 - p.every(8, .7, 'x') * .05)
    p.lift(-p.every(128, 1.4, 'y') * .2 + p.every(128, .9, 'y', 1.4) * .06 - p.every(64, .9, 'x', 32) * .12)
    d = np.abs((p.y + 64) % 128 - 64)
    wet = step(d + (p.cloud(16, 'wet', octaves=4) - .5) * 40, 17, 9)
    p.lay(DAMP, wet * .45, .55)
    for i in range(7):
        g = p.rng('lime', i)
        c = p.crack(g.random() * 256, g.random() * 256, 40 + g.random() * 60, g.random() * 360, i, width=.8, wander=.35, fork=.12)
        near = p.shift(c, 0, 0)
        for w in (1, 2, 3):
            near = np.maximum(near, np.maximum(np.maximum(p.shift(c, w, 0), p.shift(c, -w, 0)), np.maximum(p.shift(c, 0, w), p.shift(c, 0, -w))) * (1 - w * .2))
        p.lay(LIME, near * step(p.cloud(12, 'limewhere', i, octaves=3), .3, .6) * .5, .75)
        p.lift(-c * .16)
    f = p.cloud(20, 'spall', octaves=5, rough=.6)
    q = np.quantile(f, .972)
    m = step(f, q, q + .02)
    p.lay(Tone('#4b4c47', '#676860', '#84847a'), m, .5 + (p.cloud(4, 'rough', octaves=4) - .5) * .8)
    p.lay(RUST, m * step(np.abs(p.x % 9 - 4.5), 1.0, .6), .45)
    p.lift(-np.clip(m - p.shift(m, 1, 1.4), 0, 1) * .15)
    p.lay(RUST, step(f, q - .08, q) * (1 - m) * .3, .6)
    textures, sheets = trims(k, 'trim', 'cap')
    textures['deck'], sheets['deck'] = tex(k, 'highway_soffit', p), (8, 8)
    model(k, 'highway_soffit', {'particle': textures['deck'], **textures}, sheets, [cube({'up': '#cap', 'down': '#deck'})], parts=[{'elements': [cube({f: '#trim' for f in SIDES})]}])
    k.state('highway_soffit', {'': 'highway_soffit'}, False)
    k.show('highway_soffit', *[('highway_soffit', x, 1, z) for x in range(8) for z in range(6)])


@makes('highway_parapet')
def highway_parapet(k):
    """The crash wall at the edge of the elevated road; the traffic is on the side it faces. A sloped foot, a coping, a steel rail on posts."""
    prof = [(16, 0, None), (0, 0, None), (0, 1.6, 'cap'), (4.4, 2.2, 'foot'), (7.6, 6.4, 'foot'), (9.4, 14, 'trim'), (8.6, 14, 'top'), (8.6, 15.6, 'cap'), (9.2, 16, 'cap'), (16.8, 16, 'trim'), (16.8, 14, 'under'), (16, 14, 'lee')]
    faces = prism(prof, [[0, 1, 2, 3], [0, 3, 4], [0, 4, 5, 11], [6, 7, 8, 9, 10]], 'top')
    faces = [f for f in faces if len(f.p) > 2]
    faces.append(Face([(16, 1.6, 0), (16, 0, 0), (0, 0, 0), (0, 1.6, 0)], 'trim', (0, 0, -1), 'north'))
    faces.append(Face([(0, 0, 16), (0, 0, 0), (16, 0, 0), (16, 0, 16)], 'under', (0, -1, 0), 'down'))
    s = Solid('highway_parapet', along='x', ground=False)
    with s.only(up=False):
        s.cyl('x', (21, 12.7), .9, 0, 16, 'zinc', sides=8, caps=(False, False))
        with s.only(west=False):
            s.cyl('x', (21, 12.7), 1.0, -.3, .1, 'zinc', caps=(True, False))
        with s.only(east=False):
            s.cyl('x', (21, 12.7), 1.0, 15.9, 16.3, 'zinc', caps=(False, True))
        with s.only(every=('x', 2, 0)):
            s.box((7.3, 16, 11.9), (8.7, 20.6, 13.5), 'steel', skip=('down',))
            s.box((6.2, 16, 10.8), (9.8, 16.6, 14.6), 'steel', skip=('down',), on={'up': lambda p: bolts(p, 1.3, colour=RUST)})
    with s.only(every=('x', 4, 1)):                                     # a reflector
        with s.turned(('x', 13, (8, 10, 8.6))):
            s.box((6.9, 9, 7.6), (9.1, 11.2, 8.3), 'plastic:orange', skip=('south',), on={'north': lambda p: (frame(p, .6, .6, p.w - .6, p.h - .6, .6, .12), p.lift(p.box(1.4, 1.4, 2.6, 2.6, .3) * .12))})
    textures, sheets = trims(k, 'trim', 'top', 'foot', 'lee', 'cap', 'under')
    extruded(k, 'highway_parapet', faces, textures, sheets, [(0, 0, 0, 16, 2, 16), (0, 2, 7, 16, 16, 16), (0, 16, 11, 16, 22, 14)], s)
    k.show('highway_parapet', *[('highway_parapet[facing=north]', x, 2, 2) for x in range(6)], *[('highway_girder', x, y, 2) for x in range(6) for y in range(2)], *[('asphalt_road', x, 1, z) for x in range(6) for z in range(2)])
