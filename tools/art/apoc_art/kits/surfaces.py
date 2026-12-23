"""Whole blocks: walls, floors, ceilings, roads, with their stairs and slabs.

Each material has its own sheets, 8 x 8 blocks: a wall, a floor and a ceiling are not the same picture, and the top course of
a wall is drawn with what the rain has washed down from its edge ({@link _block}). What is put on is quiet and far apart, so
that eight blocks go by before it comes again. {@link asphalt_sheet} is the road's own painter, for the blocks that are laid
into it."""
from __future__ import annotations

import copy
import functools
import json

import numpy as np

from ..marks import *
from ..materials import *
from ..solid import Solid
from ..surface import SS, Paint, Tone, noise, seed_of, step
from . import makes

SIDES = ('north', 'south', 'west', 'east')
RUST = Tone('#2f221c', '#4c3529', '#674836', '#806049', '#99805f')          # browner than a thing's: it covers walls
MOSS = Tone('#2f3626', '#444e33', '#5c6742', '#788055', '#969a70')          # and duller
N = 8                                                   # blocks to a sheet, each way
Z = N * 32                                              # its size in texels


def once(fn):
    """A sheet that several others start from is painted once a run; each gets a copy to go on with."""
    kept: dict = {}

    @functools.wraps(fn)
    def again(*a, **kw) -> Paint:
        key = (*a, *sorted(kw.items()))
        if key not in kept:
            kept[key] = fn(*a, **kw)
        p = copy.copy(kept[key])
        p.lab, p.alpha = p.lab.copy(), p.alpha.copy()
        return p
    return again


# --- Marks of large surfaces ---------------------------------------------------------------------------------------


def joints(p: Paint, axis: str, at, width: float = 1.0, depth: float = 0.13, lip: float = 0.04, fade: float = 0.0, key='', span=None) -> np.ndarray:
    """Lines right across the sheet at these texels. {@code fade}: how much of them has all but closed up; {@code span}: only from
    here to there. Gives their mask."""
    c = p.x if axis == 'x' else p.y
    size = p.w if axis == 'x' else p.h
    live = 1 - fade * step(p.cloud(26, 'joint', axis, key, octaves=3), 0.35, 0.75) if fade else 1.0
    m, l = np.zeros_like(c), np.zeros_like(c)
    for a in np.atleast_1d(at):
        d = (c - a - (.5 if width <= 1.2 else 0) + size / 2) % size - size / 2      # a thin one on one texel
        m = np.maximum(m, step(np.abs(d), width / 2 + .2, width / 2 - .15))
        l = np.maximum(l, step(np.abs(d - width / 2 - .45), .55, .1))
    if span:
        o = p.y if axis == 'x' else p.x
        live = live * step(o, span[0] - .1, span[0] + .1) * step(o, span[1] + .1, span[1] - .1)
    m, l = m * live, l * live
    p.joint(m, depth, .65 * step(depth, .03, .09))
    p.lift(l * (1 - m) * lip, flat=True)
    return m


def cells(p: Paint, w: float, h: float, *key, shift: float = 0.0):
    """Each panel's own number: a function that gives the sheet a random 0..1 by panel, ({@code w}, {@code h}) texels in size, every
    other row pushed along by {@code shift} of a panel."""
    nx, ny = round(p.w / w), round(p.h / h)
    iy = (p.y // h).astype(int) % ny
    ix = ((p.x / w + (iy % 2) * shift) // 1).astype(int) % nx
    return lambda *k: p.rng('cells', *key, *k).random((ny, nx))[iy, ix]


def tint(p: Paint, by: float = .009, cell: float = 70, *key) -> None:
    """Browner here, a little greener there, never towards violet: no old surface is of one colour."""
    p.lab[..., 2] += (p.cloud(cell, 'warm', *key, octaves=3) - .3) * by
    p.lab[..., 1] -= (p.cloud(cell * .7, 'green', *key, octaves=3) - .4) * by * .4


def bloom(p: Paint, colour, amount: float, cell: float, *key, inner: float = 0.25, rim: float = 0.5, wide: float = 0.05, stretch: float = 1.0, t: float = 0.5, mask=1.0) -> np.ndarray:
    """Where water stood and dried: a faint wash that ends in a darker, uneven rim, as in a watercolour."""
    n = p.cloud(cell, 'bloom', *key, octaves=4, rough=.45, stretch=stretch)
    q = np.quantile(n, 1 - amount)
    m = step(n, q, q + .02)
    edge = m * step(n, q + wide, q + .01) * (.35 + .65 * step(p.cloud(cell * .7, 'rim', *key, octaves=2), .3, .7))
    p.lay(colour, np.maximum(m * inner * (.4 + .6 * step(n, q + .3, q)), edge * rim) * mask, t)
    return m


def hair(p: Paint, *key, count: int = 3, length=(40, 110), angles=(80, 100, 95, 60, 130), width: float = .5, depth: float = .13, lip: float = .035, wander: float = .3, fork: float = .06, weep=None) -> np.ndarray:
    """Fine cracks, few and long; {@code weep}: a colour that seeps out of them."""
    g = p.rng('hair', *key)
    m = np.zeros_like(p.x)
    for k in range(count):
        m = np.maximum(m, p.crack(g.random() * p.w, g.random() * p.h, g.uniform(*length), float(g.choice(angles)), *key, k, width=width * g.uniform(.8, 1.2), wander=wander, fork=fork))
    if weep is not None:
        soft = sum(p.shift(m, 0, d) * (1 - d / 9) for d in range(0, 9)) / 4
        p.lay(weep, np.clip(soft, 0, 1) * .4, .6)
    p.lift(-m * depth)
    p.lift(np.clip(p.shift(m, .7, .7) - m, 0, 1) * lip)
    return m


def drips(p: Paint, *key, top: float = 0.0, count: int = 60, length=(6, 60), width=(.8, 3.2), colour=GRIME, strength: float = .4, soft: float = .4, t: float = .6, xs=None) -> None:
    """What the rain carries down from an edge: many thin streaks, thick and thin, with bare places between."""
    g = p.rng('drips', *key)
    if xs is None:
        thick = p.cloud(34, 'dripwhere', *key, octaves=2)[0]
        xs = [x for x in g.random(count * 3) * p.w if g.random() < thick[int(x * SS) % p.W] ** 1.5][:count]
    p.lay(colour, p.runs('drips', *key, xs=list(xs), top=top, length=length, width=width, soft=soft) * strength, t)


def spalls(p: Paint, *key, at, r=(3, 7), deep: float = .1, tone_: Tone = CONCRETE, t: float = .3, bar: bool = False) -> np.ndarray:
    """Where the skin has come off: a ragged shallow hollow with the stones showing, now and then a rusted bar in it."""
    g = p.rng('spall', *key)
    out = np.zeros_like(p.x)
    for k, (x, y) in enumerate(at):
        a = np.sort(g.random(13)) * 2 * np.pi
        rad, sq = g.uniform(*r), g.uniform(.55, 1)
        pts = [(x + np.cos(q) * rad * (.6 + .5 * g.random()) * 1.2, y + np.sin(q) * rad * sq * (.6 + .5 * g.random())) for q in a]
        out = np.maximum(out, p.draw(lambda d, to, pts=pts: d.polygon([to(*q) for q in pts], fill=255)))
    p.lay(tone_, out * .85, np.clip(t + (p.cloud(2.2, 'spalled', *key, octaves=2) - .5) * .4, 0, 1))
    if bar:
        for x, y in at:
            b = p.box(x - 9, y - .7, x + 9, y + .7, .3) * out
            p.lay(RUST, b, .45)
            p.lift(-np.clip(p.shift(b, 0, .9) - b, 0, 1) * .12)
    p.lift(-np.clip(out - p.shift(out, 1, 1), 0, 1) * deep * 1.5)
    p.lift(np.clip(p.shift(out, .8, .8) - out, 0, 1) * deep * .7)
    return out


def _hex(at, r: float) -> list:
    """A bolt's head on a canvas."""
    return [(at[0] + r * SS * np.cos(k * np.pi / 3), at[1] + r * SS * np.sin(k * np.pi / 3)) for k in range(6)]


def rust_at(p: Paint, where, amount: float, cell: float = 12, *key, strength: float = .85, mask=1.0) -> np.ndarray:
    """Rust that has a reason: it grows out of the places {@code where} is high (a seam, a bolt, a foot) over {@code amount} of
    the sheet, dark and scabbed inside, a brown stain round it."""
    n = p.cloud(cell, 'rusts', *key, octaves=5, rough=.6) * .55 + np.asarray(where) * .6
    q = np.quantile(n, 1 - amount)
    m = step(n, q, q + .05) * mask
    p.lay(RUST, step(n, q - .13, q + .02) * mask * .3, .42)
    p.lay(RUST, m * strength, np.clip(.12 + (p.cloud(3, 'scab', *key, octaves=3) - .3) * .6 + step(n, q + .1, q) * .16, 0, 1))
    p.lift(-np.clip(p.shift(m, .6, .7) - m, 0, 1) * .05)
    return m


def moss(p: Paint, mask, *key, strength: float = .85, cell: float = 3.0) -> None:
    """Moss where the mask is: clumped, each clump with a dark side."""
    n = p.cloud(cell, 'mossy', *key, octaves=3)
    m = step(np.asarray(mask) * (.55 + .9 * n), .38, .62)
    p.lift(-np.clip(p.shift(m, .7, 1.0) - m, 0, 1) * .07)
    p.lay(MOSS, m * strength, np.clip(.25 + (n - .3) * .75, 0, 1))


def worley(p: Paint, cell: float, *key, jitter: float = .85, warp: float = 0.0, warp_cell: float = 24, size=None, ragged: float = 0.0):
    """The sheet broken into irregular plates about {@code cell} texels big (chips of stone, a net of cracks). Gives the distance to
    the nearest border and a function for each plate's own random 0..1. {@code warp}: how far the borders wander; {@code ragged}:
    how far they tremble on the way."""
    cell = cell if size is None else 1
    nx, ny = (round(p.w / cell), round(p.h / cell)) if size is None else (round(p.w / size[0]), round(p.h / size[1]))
    cw, ch = p.w / nx, p.h / ny
    r = p.rng('plates', *key).random((2, ny, nx))
    x, y = p.x, p.y
    if warp:
        x = x + (p.cloud(warp_cell, 'warp x', *key, octaves=3) - .5) * 2 * warp
        y = y + (p.cloud(warp_cell, 'warp y', *key, octaves=3) - .5) * 2 * warp
    if ragged:
        x = x + (p.cloud(5.5, 'ragged x', *key, octaves=3, rough=.6) - .5) * 2 * ragged
        y = y + (p.cloud(5.5, 'ragged y', *key, octaves=3, rough=.6) - .5) * 2 * ragged
    gx, gy = np.floor(x / cw).astype(int), np.floor(y / ch).astype(int)
    d1, d2 = np.full_like(x, 1e9), np.full_like(x, 1e9)
    x1, y1, x2, y2 = np.zeros_like(x), np.zeros_like(x), np.zeros_like(x), np.zeros_like(x)
    who = np.zeros(x.shape, int)
    for dy in (-1, 0, 1):
        for dx in (-1, 0, 1):
            ix, iy = gx + dx, gy + dy
            a, b = iy % ny, ix % nx
            cx, cy = (ix + .5 + (r[0][a, b] - .5) * jitter) * cw, (iy + .5 + (r[1][a, b] - .5) * jitter) * ch
            d = (x - cx) ** 2 + (y - cy) ** 2
            near = d < d1
            next_ = ~near & (d < d2)
            d2 = np.where(near, d1, np.where(next_, d, d2))
            x2, y2 = np.where(near, x1, np.where(next_, cx, x2)), np.where(near, y1, np.where(next_, cy, y2))
            x1, y1, d1 = np.where(near, cx, x1), np.where(near, cy, y1), np.where(near, d, d1)
            who = np.where(near, a * nx + b, who)
    border = (d2 - d1) / (2 * np.maximum(np.hypot(x2 - x1, y2 - y1), 1e-6))
    return border, lambda *k: p.rng('plate', *key, *k).random(nx * ny)[who]


def gaps(p: Paint, xs, ys, width: float = 1.5, depth: float = .2, lip: float = .05) -> np.ndarray:
    """Open joints between plates: a dark slot, shaded on the side the light comes from and lit on the other."""
    m = np.zeros_like(p.x)
    for c, at, size in ((p.x, xs, p.w), (p.y, ys, p.h)):
        for a in np.atleast_1d(at):
            d = (c - a + size / 2) % size - size / 2
            m = np.maximum(m, step(np.abs(d), width / 2 + .2, width / 2 - .2))
    p.lift(-m * depth)
    p.lift(np.clip(p.shift(m, 0, 1.0) - m, 0, 1) * lip)
    p.lift(np.clip(p.shift(m, 1.0, 0) - m, 0, 1) * lip * .6)
    p.lift(-np.clip(p.shift(m, 0, -1.0) - m, 0, 1) * lip * .7)
    return m


def stones(p: Paint, *key, per: float = 30, size=(.5, 1.3), light: float = .05, dark: float = .05) -> None:
    """Gravel in the mix, some lighter, some darker than the rest, denser here than there."""
    where = p.cloud(30, 'stones', *key, octaves=3)
    for k, by in ((0, light), (1, -dark)):
        m = p.spots('stone', k, *key, count=int(per * p.w * p.h / 1024), size=size, soft=.1) * (.3 + .7 * step(where, .25, .8))
        p.lift(m * by)
        if by > 0:
            p.lift(-np.clip(p.shift(m, .5, .5) - m, 0, 1) * by * .7)


# --- Putting a block out -------------------------------------------------------------------------------------------


def _face(side: str, texture: str, lo=(0, 0, 0), hi=(16, 16, 16)) -> dict:
    """One face of a box as an element of its own."""
    axis, top = {'north': (2, 0), 'south': (2, 1), 'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1)}[side]
    a, b = list(lo), list(hi)
    a[axis] = b[axis] = hi[axis] if top else lo[axis]
    return {'from': a, 'to': b, 'faces': {side: {'texture': texture, **({'cullface': side} if a[axis] == top * 16 else {})}}}


def _stairs(edge: bool, kind: str) -> list[dict]:
    """The faces of stairs that go up to the east ({@code kind}: '', '_inner', '_outer'), the tread's front strip and the riser's
    top edge painted with '#edge' if there is one."""
    e = 1.5
    out = [_face('down', '#down'), _face('east', '#side')]
    side = lambda f, lo, hi: out.append(_face(f, '#side', lo, hi))

    def tread(x0, y, z0, x1, z1, west=False, north=False):
        """A tread, with its worn strip along the edges that are free."""
        xa, za = x0 + (e if west and edge else 0), z0 + (e if north and edge else 0)
        out.append(_face('up', '#up', (xa, y, za), (x1, y, z1)))
        if xa > x0:
            out.append(_face('up', '#edge', (x0, y, z0), (xa, y, z1)))
        if za > z0:
            out.append(_face('up', '#edge', (xa, y, z0), (x1, y, za)))

    def riser(f, lo, hi):
        if edge:
            out.append(_face(f, '#edge', (lo[0], hi[1] - 1, lo[2]), hi))
            hi = (hi[0], hi[1] - 1, hi[2])
        out.append(_face(f, '#side', lo, hi))
    riser('west', (0, 0, 0), (16, 8, 16))
    if kind == '':
        side('north', (0, 0, 0), (16, 8, 16)), side('south', (0, 0, 0), (16, 8, 16))
        side('north', (8, 8, 0), (16, 16, 16)), side('south', (8, 8, 0), (16, 16, 16))
        tread(0, 8, 0, 8, 16, west=True), tread(8, 16, 0, 16, 16, west=True)
        riser('west', (8, 8, 0), (16, 16, 16))
    elif kind == '_inner':                              # the upper half also fills the south west
        side('north', (0, 0, 0), (16, 8, 16)), side('south', (0, 0, 0), (16, 16, 16)), side('north', (8, 8, 0), (16, 16, 16)), side('west', (0, 8, 8), (16, 16, 16))
        tread(0, 8, 0, 8, 8, west=True), tread(8, 16, 0, 16, 8, west=True), tread(0, 16, 8, 8, 16, north=True), tread(8, 16, 8, 16, 16)
        riser('west', (8, 8, 0), (16, 16, 8)), riser('north', (0, 8, 8), (8, 16, 16))
    else:                                               # only the south east quarter is high
        riser('north', (0, 0, 0), (16, 8, 16)), side('south', (0, 0, 0), (16, 8, 16)), side('south', (8, 8, 0), (16, 16, 16))
        out[1] = _face('east', '#side', (0, 0, 0), (16, 8, 16))
        side('east', (8, 8, 8), (16, 16, 16))
        tread(0, 8, 0, 8, 16, west=True, north=True), tread(8, 8, 0, 16, 8, north=True), tread(8, 16, 8, 16, 16, west=True, north=True)
        riser('west', (8, 8, 8), (16, 16, 16)), riser('north', (8, 8, 8), (16, 16, 16))
    return out


def _block(k, id: str, side: Paint | str, up: Paint | str | None = None, down: Paint | str | None = None, top: Paint | None = None, foot: Paint | None = None, only: Paint | None = None, edge: Paint | str | None = None, size: dict | None = None, odd: tuple | None = None,
           stairs: str | bool = False, slab: str | bool = False, risers: Paint | None = None) -> None:
    """A full block with a sheet for its sides, its top and its underside (a sheet, or the name of one already drawn; the sides'
    own if not said). {@code top}: the sides' sheet once more, as it looks where the same block does not go on above: it takes
    the plain one's place there, so that no face lies on another; {@code foot}: the same for where it does not go on below;
    {@code only}: for a course that has it neither above nor below ({@code top}'s if not said).
    {@code edge}: what the front of a stair's tread is worn to.
    {@code odd}: (name, one in how many, sheets): now and then a block shows these instead, at random, so that the damage has no
    pattern.
    {@code risers}: the stairs' sides have a sheet of their own.
    {@code size}: a sheet's blocks if they are not 8 x 8, by its name."""
    textures, laid = {}, {}
    for key, p in (('side', side), ('up', up), ('down', down), ('top', top), ('foot', foot), ('only', only), ('edge', edge)):
        if p is None:
            continue
        name = p if isinstance(p, str) else id if key == 'side' else f'{id}_{key}'
        if not isinstance(p, str):
            k.picture(f'textures/block/{name}.png', p)
        textures[key] = f'{k.ns}:block/{name}'
        laid[key] = list((size or {}).get(key, (N, N)) if isinstance(p, str) or key in (size or {}) else (round(p.w / 32), round(p.h / 32)))
    for key in ('up', 'down'):
        textures.setdefault(key, textures['side']), laid.setdefault(key, laid['side'])
    base = {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'textures': {**textures, 'particle': textures['side']}, 'sheets': laid}
    ends = [_face('up', '#up'), _face('down', '#down')]
    if top is None:
        whole = {'elements': ends + [_face(f, '#side') for f in SIDES]}
    else:
        all_ = lambda tex: [_face(f, tex) for f in SIDES]
        whole = {'elements': ends, 'parts': [{'when': {'up': True, **({'down': True} if foot else {})}, 'elements': all_('#side')}, {'when': {'up': False, **({'down': True} if only else {})}, 'elements': all_('#top')},
                                             *([{'when': {'up': False, 'down': False}, 'elements': all_('#only')}] if only else []),
                                             *([{'when': {'up': True, 'down': False}, 'elements': all_('#foot')}] if foot else [])]}
    k.json(f'models/block/{id}.json', {**base, **whole})
    if odd is None:
        k.state(id, {'': id}, False)
    else:
        name, rare, sheets = odd
        alike = {}
        for key, p in sheets.items():
            alike[key] = f'{k.ns}:block/{id}_{name}' + ('' if key == 'side' else f'_{key}')
            k.picture(f'textures/block/{id}_{name}{"" if key == "side" else "_" + key}.png', p)
        k.json(f'models/block/{id}_{name}.json', {**base, **whole, 'textures': {**base['textures'], **alike}})
        k.raw_state(id, {'variants': {'': [{'model': f'{k.ns}:block/{id}', 'weight': rare - 1}, {'model': f'{k.ns}:block/{id}_{name}'}]}})
    k.json(f'models/item/{id}.json', {'parent': f'{k.ns}:block/{id}'})
    k.show(id, *[(id, x, y, z) for x in range(4) for y in range(4) for z in range(3) if z == 0 or x == 0 or x == 3 or y == 3])
    if stairs:
        sid = stairs if isinstance(stairs, str) else f'{id}_stairs'
        own = base
        if risers is not None:
            k.picture(f'textures/block/{sid}.png', risers)
            own = {**base, 'textures': {**base['textures'], 'side': f'{k.ns}:block/{sid}'}, 'sheets': {**laid, 'side': [round(risers.w / 32), round(risers.h / 32)]}}
        for kind in ('', '_inner', '_outer'):
            k.json(f'models/block/{sid}{kind}.json', {**own, 'elements': _stairs(edge is not None, kind)})
        k.raw_state(sid, {'variants': k._stairs(sid)})
        k.json(f'models/item/{sid}.json', {'parent': f'{k.ns}:block/{sid}'})
        k.show(sid, *[(f'{sid}[facing=south,half=bottom,shape=straight]', x, y, y) for x in range(4) for y in range(4)])
    if slab:
        sid = slab if isinstance(slab, str) else f'{id}_slab'
        half = lambda lo, hi: [_face('up', '#up', lo, hi), _face('down', '#down', lo, hi)] + [_face(f, '#top' if top is not None else '#side', lo, hi) for f in SIDES]
        k.json(f'models/block/{sid}.json', {**base, 'elements': half((0, 0, 0), (16, 8, 16))})
        k.json(f'models/block/{sid}_top.json', {**base, 'elements': half((0, 8, 0), (16, 16, 16))})
        k.raw_state(sid, {'variants': {'type=bottom': {'model': f'{k.ns}:block/{sid}'}, 'type=top': {'model': f'{k.ns}:block/{sid}_top'}, 'type=double': {'model': f'{k.ns}:block/{id}'}}})
        k.json(f'models/item/{sid}.json', {'parent': f'{k.ns}:block/{sid}'})


# --- Concrete ------------------------------------------------------------------------------------------------------

WARM = Tone('#4b4d49', '#686a63', '#86877e', '#a2a196', '#bab8aa')


DAMP = Tone('#3c4038', '#565a4e', '#6f7265')          # where water runs: dark, a little green
LIME = Tone('#a9a99c', '#c0bfb1', '#d2d0c2')          # what it leaves when it dries


def _skin(p: Paint, fine: float = .03, pores: int = 260) -> None:
    """The surface seen close: sand, and the bubbles that sat against the boards, in clusters."""
    p.lift((p.cloud(1.5, 'sand', octaves=2, rough=.7) - .5) * fine)
    where = step(p.cloud(22, 'porous', octaves=3), .5, .8)
    dots = p.spots('pores', count=pores, size=(.28, .62), soft=.08) * where
    p.lift(-dots * .13)
    p.lift(np.clip(p.shift(dots, .5, .5) - dots, 0, 1) * .035)


def _ties(p: Paint, at, open_: float, r: float = 1.35, colour=DAMP, long=(8, 26), strength: float = .4) -> None:
    """Tie holes at these places: {@code open_} of them are dark and weep, the others were plugged and hardly show."""
    g = p.rng('ties')
    dark, plug = [], []
    for q in at:
        v = g.random()
        (dark if v < open_ else plug if v < .8 else []).append(q)
    m = p.draw(lambda d, to: [d.ellipse([*to(x - r, y - r), *to(x + r, y + r)], fill=255) for x, y in dark], .1)
    p.lift(-m * .12)
    p.lift(np.clip(p.shift(m, .6, .7) - m, 0, 1) * .05)
    if dark:
        p.lay(colour, p.runs('ties', xs=[q[0] for q in dark], top=[q[1] + 1 for q in dark], length=long, width=(.7, 1.6)) * strength, .5)
    m = p.draw(lambda d, to: [d.ellipse([*to(x - r, y - r), *to(x + r, y + r)], fill=255) for x, y in plug], .1)
    p.lift(m * .03)
    p.lift(-np.clip(m - p.shift(m, .7, .7), 0, 1) * .05)


@once
def weathered_wall(top: bool = False) -> Paint:
    """Cast wall of the ordinary kind: boards 1 wide and 2 high have left the faintest of lines, a lift line each four
    blocks, tie holes, and what the rain wrote on it since."""
    if top:
        p = weathered_wall()
        _washed(p, 'weathered')
        return p
    p = Paint(N, N, 'weathered wall')
    p.fill(WARM, .62)
    tint(p, .011, 80)
    p.lift((p.cloud(110, 'pour', octaves=2, stretch=.6) - .5) * .07)
    p.lift((p.cloud(30, 'mid', octaves=4, stretch=1.6) - .5) * .065)
    p.lift((p.cloud(6, 'mottle', octaves=3) - .5) * .03)
    c = cells(p, 32, 64, 'board')
    p.lift((c(1) - .5) * .024)
    # each board's foot is a shade darker, where the fines settled
    p.lift(-step(p.y % 64, 46, 64) * .012)
    joints(p, 'x', np.arange(0, Z, 32), .7, .055, .022, fade=.9, key='v')
    joints(p, 'y', np.arange(0, Z, 64), .7, .06, .022, fade=.7, key='h')
    joints(p, 'y', (0, 128), 1.1, .1, .04, fade=.25, key='lift')
    _ties(p, [(x, y) for y in np.arange(16, Z, 32) for x in np.arange(16, Z, 32)], .28)
    _skin(p)
    bloom(p, DAMP, .22, 62, 'a', inner=.17, rim=.3, stretch=1.8, wide=.03)
    drips(p, 'lift', top=[0, 128], count=46, length=(6, 46), width=(.7, 3), colour=DAMP, strength=.34)
    p.lay(DAMP, p.runs('wash', count=9, length=(50, 130), width=(5, 15), soft=2.5) * .3, .45)
    p.lay(LIME, p.runs('lime', count=8, length=(16, 60), width=(1, 3.4), soft=.6) * .34, .5)
    p.lay(RUST, p.runs('bar', count=5, length=(24, 80), width=(1.2, 4.5), soft=1) * .3, .55)       # a bar too near the skin
    hair(p, count=3, length=(40, 90), width=.45, depth=.1, lip=.03, weep=DAMP)
    return p


def _washed(p: Paint, *key, colour=DAMP, green: float = .5, edge: float = .05, strength: float = .5, rust: int = 0, count: int = 60, reach=(4, 44), lip: float = 2.2) -> None:
    """The top course: the edge knocked pale and uneven, dark under it, streaks of all lengths in groups, a clump of moss here
    and there. Drawn into every row of the sheet, since the wall may end at any height."""
    y = p.y % 32
    n, w = p.cloud(9, 'topedge', *key, octaves=3), p.cloud(46, 'where', *key, octaves=2)
    p.lay(colour, step(y, 5 + 26 * w * n, 0) * (.12 + .34 * w), .5)
    g, where = p.rng('top', *key), w[4 * SS::32 * SS]
    xs, tops = [], []
    for r in range(p.h // 32):
        for x in g.random(count * 4) * p.w:
            if len(xs) < count * (r + 1) and g.random() < where[r][int(x * SS)] ** 2:
                xs.append(x), tops.append(r * 32 + .5)
    fine = [i for i in range(len(xs)) if i % 4]
    p.lay(colour, p.runs('fine', *key, xs=[xs[i] for i in fine], top=[tops[i] for i in fine], length=reach, width=(.5, 1.5), soft=.25) * strength, .35)
    p.lay(colour, p.runs('broad', *key, xs=xs[::4], top=tops[::4], length=(12, 60), width=(2, 6.5), soft=1.2) * strength * .75, .45)
    if rust:
        at = g.choice(len(xs), rust * p.h // 32)
        p.lay(RUST, p.runs('rust', *key, xs=[xs[i] for i in at], top=[tops[i] for i in at], length=(5, 34), width=(.6, 2.2)) * .5, .5)
    p.lift(step(y, lip * (.4 + n * 1.1), lip * (.1 + n * .6)) * edge)
    if green:
        q = p.cloud(20, 'greenwhere', *key, octaves=3)
        moss(p, step(q, 1 - green * .5, 1 - green * .5 + .2) * step(y, 2 + 13 * n * w, 0), 'top', *key)


def weathered_floor(tone_: Tone = WARM, base: float = .5, *key) -> Paint:
    """A floor of the same concrete: trowelled in bays of four blocks with a sawn joint, walked grey, crazed and dusty."""
    p = Paint(N, N, 'weathered floor', *key)
    p.fill(tone_, base)
    p.lift((p.cloud(100, 'broad', octaves=2) - .5) * .06)
    p.lift((p.cloud(26, 'mid', octaves=4) - .5) * .06)
    p.lift((np.sin((p.x * .5 + p.y * .87 + p.cloud(40, 'swirl', octaves=2) * 60) * .5) * .5) * .012)     # the trowel's sweep
    p.lift((p.cloud(5, 'mottle', octaves=3) - .5) * .03)
    c = cells(p, 128, 128, 'bay')
    p.lift((c(1) - .5) * .03)
    _skin(p, .032, 160)
    bloom(p, DAMP, .22, 48, 'puddle', inner=.2, rim=.4, wide=.03)
    bloom(p, LIME, .12, 40, 'dried', inner=.1, rim=.3, wide=.03, t=.2)
    joints(p, 'x', (0, 128), 1.0, .14, .04, fade=.2, key='v')
    joints(p, 'y', (0, 128), 1.0, .14, .04, fade=.2, key='h')
    hair(p, count=5, length=(40, 120), angles=(20, 70, 130, 160, 200, 290), width=.5, depth=.13, fork=.12, wander=.42)
    p.lay(DUST, p.patches(.3, 50, 'dust', edge=.5) * .2, .55)
    return p


def weathered_ceiling() -> Paint:
    """The underside: board sheets 2 x 1, rings where water came through, lime along a crack, a little rust from the bars."""
    p = Paint(N, N, 'weathered ceiling')
    p.fill(WARM, .54)
    p.lift((p.cloud(90, 'broad', octaves=2) - .5) * .05)
    p.lift((p.cloud(24, 'mid', octaves=4) - .5) * .05)
    c = cells(p, 64, 32, 'board')
    p.lift((c(1) - .5) * .035)
    joints(p, 'x', np.arange(0, Z, 64), .7, .07, .025, fade=.6, key='v')
    joints(p, 'y', np.arange(0, Z, 32), .7, .07, .025, fade=.7, key='h')
    _skin(p, .026, 300)
    for k, (a, t) in enumerate(((.14, .6), (.05, .4))):
        bloom(p, DAMP, a, 60, 'ring', k, inner=.16, rim=.34, wide=.025, t=t)
    bloom(p, RUST, .03, 50, 'rustring', inner=.1, rim=.34, wide=.04, t=.35)
    m = hair(p, count=3, length=(60, 130), angles=(10, 80, 170, 100), width=.5, depth=.12, fork=.08)
    near = np.clip(sum(p.shift(m, a, b) for a in (-1.5, 0, 1.5) for b in (-1.5, 0, 1.5)) / 3, 0, 1)
    p.lay(LIME, near * step(p.cloud(12, 'limewhere', octaves=2), .4, .7) * .4, .7)
    return p


@makes('weathered_concrete', 'weathered_concrete_stairs', 'weathered_concrete_slab')
def weathered_concrete(k):
    """The wall of half the world: quiet, its marks far apart."""
    _block(k, 'weathered_concrete', weathered_wall(), weathered_floor(), weathered_ceiling(), top=weathered_wall(True), edge=_worn_edge(WARM, .84, 'weathered'), stairs=True, slab=True)


@makes('weathered_concrete_wall')
def weathered_concrete_wall(k):
    """The low wall: the same concrete with a coping on it that stands out a little."""
    k.picture('textures/block/weathered_concrete_wall_cap.png', _coping())
    base = {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'sheets': {'wall': [N, N], 'low': [N, N], 'cap': [4, 4]},
            'textures': {'particle': f'{k.ns}:block/weathered_concrete', 'wall': f'{k.ns}:block/weathered_concrete', 'low': f'{k.ns}:block/weathered_concrete', 'cap': f'{k.ns}:block/weathered_concrete_wall_cap'}}

    def box(lo, hi, tex, skip=()):
        at = {'north': (2, 0), 'south': (2, 1), 'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1)}
        return {'from': list(lo), 'to': list(hi), 'faces': {f: {'texture': tex, **({'cullface': f} if (hi if t else lo)[a] == t * 16 else {})} for f, (a, t) in at.items() if f not in skip}}
    put = lambda name, *els: k.json(f'models/block/weathered_concrete_wall_{name}.json', {**base, 'elements': list(els)})
    put('post', box((4, 0, 4), (12, 14.2, 12), '#wall', ('up',)), box((3.4, 14.2, 3.4), (12.6, 16, 12.6), '#cap'))
    put('side', box((5, 0, 0), (11, 12.4, 8), '#wall', ('up', 'south')), box((4.5, 12.4, 0), (11.5, 14, 8), '#cap', ('south',)))
    put('side_tall', box((5, 0, 0), (11, 16, 8), '#wall', ('south',)))
    k.json('models/item/weathered_concrete_wall.json', {**base, 'elements': [box((5, 0, 0), (11, 12.4, 16), '#wall', ('up',)), box((4.5, 12.4, 0), (11.5, 14, 3.4), '#cap'), box((4.5, 12.4, 12.6), (11.5, 14, 16), '#cap'),
           box((4, 0, 4), (12, 14.2, 12), '#wall', ('up',)), box((3.4, 14.2, 3.4), (12.6, 16, 12.6), '#cap')],
           'display': {'gui': {'rotation': [30, 135, 0], 'scale': [.625] * 3}, 'fixed': {'rotation': [0, 90, 0], 'scale': [.5] * 3}}})
    k.show('weathered_concrete_wall', *[(f'weathered_concrete_wall[up={"true" if x in (0, 4) else "false"},west={"none" if x == 0 else "low"},east={"none" if x == 4 else "low"},north=none,south=none]', x, 0, 0) for x in range(5)])


def _coping() -> Paint:
    p = Paint(4, 4, 'coping').fill(WARM, .7)
    p.lift((p.cloud(20, 'mid', octaves=4) - .5) * .1)
    _skin(p, .035, 60)
    p.lay(DAMP, p.patches(.3, 12, 'damp', edge=.2) * .35, .5)
    p.lay(LIME, p.patches(.12, 9, 'lichen', edge=.06) * .3, .3)
    moss(p, p.patches(.12, 20, 'moss', edge=.3), 'coping', strength=.7)
    return p


# --- The quay ------------------------------------------------------------------------------------------------------

PALE = Tone('#5b5d56', '#7c7d73', '#9a998b', '#b4b1a0', '#c9c5b3')
TAR = Tone('#1f2122', '#2c2e2e', '#3b3d3b')


def _quay(name: str) -> Paint:
    """Coarse pale concrete: sea salt in it, gravel showing where the skin has worn off."""
    p = Paint(N, N, 'quay', name)
    p.fill(PALE, .64)
    tint(p, .009, 76)
    p.lift((p.cloud(96, 'broad', octaves=2) - .5) * .055)
    p.lift((p.cloud(24, 'mid', octaves=4) - .5) * .055)
    p.lift((p.cloud(1.6, 'sand', octaves=2, rough=.7) - .5) * .05)
    stones(p, per=34, size=(.4, 1.05), light=.05, dark=.055)
    return p


def quay_floor() -> Paint:
    p = _quay('top')
    c = cells(p, 128, 128, 'bay')
    p.lift((c(1) - .5) * .04)
    # brushed across while it was wet
    p.lift((p.cloud(2.4, 'broom', octaves=2, stretch=14) - .5) * .03)
    bloom(p, DAMP, .2, 60, 'wet', inner=.2, rim=.32, wide=.03)
    bloom(p, LIME, .16, 46, 'salt', inner=.2, rim=.5, wide=.03, t=.8)
    # tyres that turned here for years
    g = p.rng('tyres')
    for k in range(3):
        x, y, r, a = g.random() * Z, g.random() * Z, g.uniform(70, 150), g.uniform(0, 360)
        arc = p.draw(lambda d, to: [d.arc([*to(x - r - q, y - r - q), *to(x + r + q, y + r + q)], a, a + g_, fill=255, width=round(5.5 * SS)) for q, g_ in ((0, 80), (24, 74))], .7)
        p.lay(TAR, arc * (.03 + .2 * step(p.cloud(18, 'rub', k, octaves=3), .3, .9)) * (.75 + .25 * p.every(1.6, .8, 'y')), .6)
    # joints: a dark filler gone hard, the edges crumbled
    crumb = p.cloud(5, 'crumb', octaves=3)
    d = np.minimum(np.abs((p.x + 64) % 128 - 64), np.abs((p.y + 64) % 128 - 64))
    broken = step(d, .9 + 2.6 * step(crumb, .62, .9), .5 + 1.6 * step(crumb, .62, .9))
    p.lay(PALE, broken * .8, .22)
    p.lay(TAR, step(d, 1.0, .6) * .62, .9)
    p.lift(np.clip(p.shift(broken, .8, .8) - broken, 0, 1) * .05)
    hair(p, count=3, length=(40, 90), angles=(30, 80, 150, 200), width=.5, depth=.12, fork=.1)
    bloom(p, RUST, .03, 30, 'rust', inner=.12, rim=.3, wide=.05, t=.35)
    return p


@once
def quay_wall(top: bool = False) -> Paint:
    """The face of the quay: big blocks set in two courses, washed by salt water, rust from the ironware above."""
    if top:
        p = quay_wall()
        _washed(p, 'quay', lip=4.2, edge=.075, rust=5, green=.35)
        return p
    p = _quay('side')
    c = cells(p, 128, 64, 'block', shift=.5)
    p.lift((c(1) - .5) * .03)
    joints(p, 'y', (0, 64, 128, 192), 1.4, .13, .05, fade=.25, key='bed')
    for r in range(4):
        joints(p, 'x', (0, 128) if r % 2 == 0 else (64, 192), 1.3, .14, .05, fade=.25, key=r, span=(r * 64, r * 64 + 64))
    p.lay(DAMP, p.runs('wash', count=16, length=(40, 110), width=(4, 14), soft=2) * .3, .5)
    p.lay(LIME, p.runs('lime', count=16, length=(16, 60), width=(1, 4.5), soft=.7) * .42, .7)
    drips(p, 'bed', top=[0, 64, 128, 192], count=60, length=(6, 40), width=(.7, 3), colour=DAMP, strength=.4)
    p.lay(RUST, p.runs('rust', count=7, length=(20, 60), width=(1, 3.4), soft=.6) * .36, .55)
    return p


def _worn_edge(colour: Tone, t: float, *key) -> Paint:
    """The nosing of a step: rubbed pale, bitten here and there."""
    p = Paint(4, 4, 'nosing', *key).fill(colour, t)
    p.lift((p.cloud(8, 'mid', octaves=3) - .5) * .09)
    p.lift((p.cloud(1.6, 'sand', octaves=2) - .5) * .04)
    p.lay(colour, p.patches(.16, 6, 'bite', edge=.05) * .8, max(0, t - .42))
    return p


@makes('quay_concrete', 'quay_concrete_stairs', 'quay_concrete_slab')
def quay_concrete(k):
    _block(k, 'quay_concrete', quay_wall(), quay_floor(), 'weathered_concrete_down', top=quay_wall(True), edge=_worn_edge(PALE, .84, 'quay'), stairs=True, slab=True)


def _hazard(p: Paint, along: str, a='#a8884a', b='#393a37', band=(0, 32), of: float = 32, worn: float = .38, pitch: float = 32) -> np.ndarray:
    """Slanting stripes in a band that runs along {@code along}, rubbed off by feet and tyres down its middle."""
    u, v = (p.x, p.y) if along == 'x' else (p.y, p.x)
    w = v % of
    m = step(w, band[0], band[0] + .4) * step(w, band[1], band[1] - .4)
    n = p.cloud(9, 'worn', along, octaves=4, rough=.6)
    n = n + .22 * step(np.abs(w - (band[0] + band[1]) / 2), (band[1] - band[0]) * .5, 0)
    keep = 1 - step(n, 1 - worn + .1, 1 - worn + .2)
    k = ((u + w) % pitch) / pitch
    p.lay(tone(a), m * keep * .86, .5 + (p.cloud(16, 'faded', octaves=2) - .5) * .5)
    p.lay(tone(b), m * keep * .86 * step(k, .5 - .015, .5 + .015) * step(k, 1, .985), .5)
    return m


def _curb(along: str) -> Paint:
    p = _quay('curb')
    _hazard(p, along, band=(4.2, 27.8))
    v = (p.y if along == 'x' else p.x) % 32
    # an angle iron let into each edge
    for lo, hi in ((0, 3.4), (28.6, 32)):
        m = step(v, lo - .01, lo) * step(v, hi, hi - .3) if lo else step(v, hi, hi - .3)
        p.lay(STEEL, m * .95, .45 + (p.cloud(12, 'iron', octaves=3) - .5) * .5)
        p.lay(RUST, m * step(p.cloud(9, 'rusty', octaves=4), .42, .6) * .8, .15 + p.cloud(3, 'rt', octaves=2) * .38)
        p.lift(-(step(np.abs(v - (hi if not lo else lo)), .9, .3)) * .13)
    p.lay(TAR, p.patches(.12, 22, 'rubber', edge=.3) * .35, .4)
    bloom(p, DAMP, .2, 40, 'wet', inner=.16, rim=.3)
    return p


def _curb_front() -> Paint:
    p = quay_wall()
    _hazard(p, 'x', band=(3.4, 24), worn=.36)
    v = p.y % 32
    m = step(v, 3.4, 3.1)
    p.lay(STEEL, m * .95, .5 + (p.cloud(12, 'iron', octaves=3) - .5) * .5)
    p.lay(RUST, m * step(p.cloud(9, 'rusty', octaves=4), .4, .6) * .8, .15 + p.cloud(3, 'rt', octaves=2) * .38)
    p.lift(-step(np.abs(v - 3.7), .7, .2) * .16)
    g = p.rng('weep')
    xs, tops = g.random(120) * Z, g.integers(0, 8, 120) * 32 + 3.4
    p.lay(RUST, p.runs('weep', xs=list(xs), top=list(tops), length=(5, 24), width=(.7, 2)) * .55, .5)
    drips(p, 'foot', count=40, top=[r * 32 + 24 for r in range(8)], length=(3, 8), colour=DAMP)
    return p


@makes('quay_hazard_curb')
def quay_hazard_curb(k):
    """The kerb along the quay's edge, of the concrete round it, an angle iron on both edges; the stripes run on from block to
    block, so each way it can lie has a picture of its own instead of being turned."""
    for along in 'xz':
        k.picture(f'textures/block/quay_hazard_curb_top{"" if along == "x" else "_z"}.png', _curb(along))
    k.picture('textures/block/quay_hazard_curb_front.png', _curb_front())
    tex = lambda t: f'{k.ns}:block/{t}'
    for along in 'xz':
        front, ends = (('north', 'south'), ('west', 'east')) if along == 'x' else (('west', 'east'), ('north', 'south'))
        k.json(f'models/block/quay_hazard_curb{"" if along == "x" else "_z"}.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block',
               'textures': {'particle': tex('quay_hazard_curb_front'), 'up': tex(f'quay_hazard_curb_top{"" if along == "x" else "_z"}'), 'front': tex('quay_hazard_curb_front'), 'side': tex('quay_concrete')},
               'sheets': {t: [N, N] for t in ('up', 'front', 'side')}, 'elements': [_face('up', '#up'), _face('down', '#side')] + [_face(f, '#front') for f in front] + [_face(f, '#side') for f in ends]})
    k.raw_state('quay_hazard_curb', {'variants': {f'facing={f}': {'model': tex('quay_hazard_curb' + ('' if f in ('north', 'south') else '_z'))} for f in ('north', 'east', 'south', 'west')}})
    k.json('models/item/quay_hazard_curb.json', {'parent': tex('quay_hazard_curb')})
    k.show('quay_hazard_curb', *[(f'quay_hazard_curb[facing=north]', x, 0, 0) for x in range(5)])


# --- The bunker ----------------------------------------------------------------------------------------------------

HEAVY = Tone('#30332f', '#474a45', '#61645c', '#7b7d73', '#96978b')


@once
def bunker_wall(top: bool = False, ceiling: bool = False) -> Paint:
    """Poured against rough boards: every board is there, with its grain and the fin where two met."""
    if top:
        p = bunker_wall()
        _washed(p, 'bunker', colour=TAR, strength=.45, rust=3, edge=.06, lip=3)
        return p
    p = Paint(N, N, 'bunker', 'ceiling' if ceiling else 'wall')
    p.fill(HEAVY, .56)
    p.lift((p.cloud(100, 'pour', octaves=2) - .5) * .07)
    p.lift((p.cloud(26, 'mid', octaves=4) - .5) * .05)
    c = cells(p, 128, 8, 'board', shift=.37)
    p.lift((c(1) - .5) * .05)
    g = p.cloud(26, 'bend', octaves=3) * 10 + c(2) * 40
    grain = np.sin((p.y + g * .5) * 2.1 + np.sin(p.x * .02 + c(3) * 9) * 3) * .5 + (p.cloud(3, 'grain', octaves=2, stretch=.1) - .5) * 1.6
    p.lift(grain * .017)
    v = (p.y + (p.cloud(30, 'waver', octaves=2) - .5) * .8) % 8
    fin = p.cloud(30, 'fin', octaves=3, stretch=.25)
    p.lift(-step(np.minimum(v, 8 - v), .85, .2) * (.03 + .075 * fin))
    p.lift(step(np.abs(v - 1.2), .7, .1) * (.012 + .04 * fin))
    u = ((p.x / 128 + ((p.y // 8) % 2) * .37) % 1) * 128
    p.lift(-step(np.minimum(u, 128 - u), .8, .2) * .06)
    _skin(p, .026, 260)
    if ceiling:
        bloom(p, DAMP, .16, 56, 'ring', inner=.2, rim=.34, wide=.03, t=.4)
        bloom(p, LIME, .04, 36, 'lime', inner=.12, rim=.4, wide=.05, t=.3)
        return p
    joints(p, 'y', (0, 128), 1.6, .1, .05, fade=.2, key='lift')
    _ties(p, [(x, y) for y in np.arange(20, Z, 64) for x in np.arange(32, Z, 64)], .6, 2.0, RUST, (14, 50), .5)
    # honeycomb: where the mix was too dry the stones show
    honey = step(p.cloud(20, 'honey', octaves=4) + .5 * step((-p.y) % 128, 14, 0), 1.1, 1.3)
    b, r = worley(p, 3.4, 'honey')
    p.lift(-honey * step(b, .6, .1) * .09)
    p.lift(honey * (r(1) - .5) * .08)
    drips(p, 'lift', top=[0, 128], count=60, length=(10, 80), width=(.8, 4), colour=TAR, strength=.36, t=.6)
    p.lay(LIME, p.runs('lime', count=12, top=[0, 128], length=(12, 60), width=(.8, 3), soft=.5) * .34, .3)
    p.lay(TAR, p.runs('wash', count=8, length=(50, 130), width=(6, 16), soft=3) * .22, .5)
    return p


@makes('reinforced_bunker_concrete')
def reinforced_bunker_concrete(k):
    _block(k, 'reinforced_bunker_concrete', bunker_wall(), weathered_floor(HEAVY, .5, 'bunker'), bunker_wall(ceiling=True), top=bunker_wall(True))


def coat(p: Paint, colour, mask, *key, peel: float = .12, cell: float = 24, t: float = .5, gloss: float = .0, thick: float = 1.0) -> np.ndarray:
    """Old paint through a mask over what is there: it has come off in torn flakes, with a shadow under the edge of what is left."""
    n = p.cloud(cell, 'peel', *key, octaves=5, rough=.6)
    off = step(n, np.quantile(n, 1 - peel), np.quantile(n, 1 - peel) + .015)
    m = np.clip(mask * (1 - off), 0, 1)
    tt = t + (p.cloud(30, 'coat', *key, octaves=3) - .5) * .4
    p.lay(colour, m * .96, np.clip(tt, 0, 1))
    p.lift(-np.clip(p.shift(m, .9, .9) - m, 0, 1) * .11 * thick)
    p.lift(np.clip(m - p.shift(m, .7, .7), 0, 1) * .05 * thick)
    # it curls: the rim of the flake that is left catches light
    return m


def bunker_dado(course: str = 'only') -> Paint:
    """The wall's foot, painted shoulder high long ago: the wall's own sheet, so that it runs on into what is above it. {@code course}:
    'top' has the paint's upper edge, 'foot' what boots and trolleys did to it, 'only' both and 'mid' (or a flight's risers) neither."""
    p = weathered_wall()
    y = p.y % 32
    edge, foot = course in ('top', 'only'), course in ('foot', 'only')
    line = 7 + (p.cloud(60, 'hand', octaves=2)[:1] - .5) * .5
    m = step(y, line - .15, line + .15) if edge else np.ones_like(y)
    n = p.cloud(26, 'peeldado', octaves=6, rough=.56) + (step(y, 12, 34) * .2 if foot else .05)
    off = step(n, .87, .882)
    old = tone('#7a8987')
    keep = m * (1 - off)
    p.lay(old, keep * .95, .5 + (p.cloud(50, 'coat', octaves=2) - .5) * .26 + (p.cloud(3, 'brush', octaves=2, stretch=7) - .5) * .12)
    if edge:
        p.lay(tone('#546462'), step(y, line - .15, line + .15) * step(y, line + 2.5, line + 2.2) * (1 - off) * .9, .45)
    p.lift(-np.clip(p.shift(keep, .9, .9) - keep, 0, 1) * .12)
    p.lift(np.clip(keep - p.shift(keep, .7, .7), 0, 1) * .05)
    g = p.rng('scuffs')
    lines = [(g.random() * Z, int(g.integers(0, 8)) * 32 + g.uniform(17, 28), g.uniform(4, 22), g.normal(0, 1)) for _ in range(70 if foot else 16)]
    scuff = p.draw(lambda d, to: [d.line([to(x, y0), to(x + ln, y0 + dy)], fill=255, width=2) for x, y0, ln, dy in lines], .15)
    p.lift(scuff * .05)
    if foot:
        p.lay(GRIME, step(y, 22, 34) * (.25 + .55 * p.cloud(16, 'foot', octaves=3)), .4)
    p.lay(GRIME, p.runs('dado', xs=list(g.random(80) * Z), top=list(g.integers(0, 8, 80) * 32 + (9.5 if edge else 0)), length=(5, 30), width=(.6, 2)) * .3, .6)
    return p


@makes('bunker_dado_concrete', 'bunker_dado_concrete_stairs')
def bunker_dado_concrete(k):
    """One high it is a painted foot with its line; two high the lower course is all paint and the line is at the top."""
    _block(k, 'bunker_dado_concrete', bunker_dado('mid'), 'weathered_concrete_up', 'weathered_concrete_down', top=bunker_dado('top'), foot=bunker_dado('foot'), only=bunker_dado('only'),
           edge='weathered_concrete_edge', size={'edge': (4, 4)}, stairs=True, risers=bunker_dado('foot'))


# --- The harbour office --------------------------------------------------------------------------------------------

LYSIN = Tone('#6b6a60', '#8d8b7e', '#adab9c', '#c4c1b0', '#d6d2c0')


@once
def panel_wall(top: bool = False) -> Paint:
    """Light concrete planks stood on end, one block wide and four high, under a sprayed coat; the filler in the joints has
    dried out and lets the water in."""
    if top:
        p = panel_wall()
        _washed(p, 'planks', rust=3, green=.4)
        return p
    p = Paint(N, N, 'planks')
    p.fill(LYSIN, .62)
    p.lift((p.cloud(100, 'broad', octaves=2) - .5) * .05)
    p.lift((p.cloud(30, 'mid', octaves=4, stretch=1.8) - .5) * .05)
    b, r = worley(p, 2.2, 'spray')                       # the coat was thrown on: it lies in beads
    p.lift((r(1) - .5) * .035 - step(b, .5, .1) * .012)
    c = cells(p, 32, 128, 'plank')
    p.lift((c(1) - .5) * .035)
    u = p.x % 32
    p.lift(-step(np.minimum(u, 32 - u), 2.2, .6) * .035)     # each edge is bevelled
    joints(p, 'x', np.arange(0, Z, 32), 1.0, .13, .05, fade=.35, key='v')
    joints(p, 'y', (0, 128), 1.6, .17, .06, fade=.1, key='h')
    drips(p, 'joint', top=[1, 129], count=70, length=(8, 70), width=(.7, 3.4), colour=DAMP, strength=.42)
    p.lay(DAMP, p.runs('edge', xs=list(np.arange(0, Z, 32) + 1.0), length=(60, 150), width=(2, 5), soft=1) * .3, .5)
    p.lay(RUST, p.runs('rust', count=4, top=[1, 129], length=(20, 60), width=(.8, 2.4)) * .4, .5)
    # the coat has let go along a joint
    off = p.patches(.03, 34, 'off', edge=.012, octaves=4) * step(np.minimum(u, 32 - u) + 7 * p.cloud(8, 'offedge', octaves=3), 11, 9)
    p.lay(WARM, off * .8, .62 + (p.cloud(3, 'under', octaves=2) - .5) * .3)
    p.lift(-np.clip(off - p.shift(off, .9, .9), 0, 1) * .11)
    p.lift(np.clip(p.shift(off, -.7, -.7) - off, 0, 1) * .05)
    hair(p, count=2, length=(30, 60), width=.45, depth=.09, weep=DAMP)
    return p


@once
def metal_panels(colour, *key, w: float = 64, h: float = 64, bolts_: bool = False, top: bool = False, chalk: float = .3, rusty: int = 7, contrast: float = 1.0) -> Paint:
    """Sheets of aluminium, painted at the works, hung with an open joint between. The rain has drawn on them ever since: dirt lies
    under each joint and runs from it, here thick, there hardly at all; where a bracket behind has rusted, a brown stain goes down a
    whole sheet; along some edges the paint has let go."""
    t = tone(colour, contrast)
    if top:
        p = metal_panels(colour, *key, w=w, h=h, bolts_=bolts_, chalk=chalk, rusty=rusty, contrast=contrast)
        y = p.y % 32
        n = p.cloud(9, 'cap', octaves=3)
        # a folded cap along the top, and what runs from under it
        _washed(p, 'sheets', colour=GRIME, green=.25, edge=0, rust=5, strength=.5)
        fold = step(y, 5.4, 5.1)
        p.lay(t, fold * .92, .6 + (n - .5) * .2 + (p.cloud(60, 'capbroad', octaves=2) - .5) * .14)
        p.lay(GRIME, fold * step(p.cloud(15, 'capdirt', octaves=4, stretch=.4), .4, .9) * .3, .7)
        p.lift(-step(np.abs(y - 5.9), .9, .2) * .2)
        p.lift(step(y, 1.2, .3) * .06)
        p.lift(-fold * p.every(64, .8, 'x', 20) * .13)      # one length of it laps the next
        lip = step(y, 3.2, 5.0) * fold
        p.lay(RUST, lip * step(p.cloud(22, 'caprust', octaves=5, stretch=.5), .56, .74) * .75, .36 + n * .2)
        return p
    p = Paint(N, N, 'sheets', *key)
    p.fill(t, .5)
    c = cells(p, w, h, 'sheet')
    p.lift((c(1) - .5) * .034)
    p.lab[..., 2] += (c(5) - .5) * .006                     # no two came out of the same bath
    tint(p, .008, 90)
    u, v = (p.x % w) / w - .5, (p.y % h) / h - .5
    a = c(2) * 2 * np.pi
    p.lift((np.cos(a) * u + np.sin(a) * v) * .035)
    p.lift((p.cloud(80, 'broad', octaves=2) - .5) * .03)
    p.lift((p.cloud(11, 'streaked', octaves=4, stretch=8) - .5) * .034)
    p.lift((p.cloud(7, 'mottle', octaves=3) - .5) * .014)
    # chalked where the sun got at it
    p.lay('#b4b3a6', step(p.cloud(90, 'chalk', octaves=2), .2, 1) * chalk * .5)
    # the paint is off along an edge: primer, and rust at the rim of what is left
    d = np.minimum(np.minimum(p.x % w, w - p.x % w), np.minimum(p.y % h, h - p.y % h))
    n = p.cloud(26, 'off', octaves=5, rough=.5) + step(d, 13, 0) * .22
    q = np.quantile(n, .99)
    off = step(n, q, q + .014)
    p.lay(RUST, step(n, q - .05, q + .01) * .24, .55)
    bare = copy.deepcopy(t)                                 # the primer: the same, with the colour gone
    bare.lab = t.lab * [1, .4, .4] - [.05, 0, -.008]
    p.lay(bare, off * .9, .5 + (p.cloud(4, 'primer', octaves=3) - .5) * .5)
    p.lift(-np.clip(off - p.shift(off, .8, .8), 0, 1) * .09 + np.clip(p.shift(off, .7, .7) - off, 0, 1) * .04)
    m = gaps(p, np.arange(0, Z, w), np.arange(0, Z, h), 1.35, .19, .04)
    if bolts_:
        at = [(x + dx, y + dy) for x in np.arange(0, Z, w) for y in np.arange(0, Z, h) for dx in (3.5, w - 3.5) for dy in (4, h - 4)]
        b = p.draw(lambda d, to: [d.ellipse([*to(x - .7, y - .7), *to(x + .7, y + .7)], fill=255) for x, y in at], .1)
        p.lift(-np.clip(p.shift(b, .5, .6) - b, 0, 1) * .11 + np.clip(b - p.shift(b, .5, .5), 0, 1) * .05)
    # what comes out of the joints
    ys = np.arange(0, Z, h) + 1.0
    y = (p.y % h)
    where, fine = p.cloud(52, 'dirty', octaves=2), p.cloud(8, 'dirtedge', octaves=3, stretch=2.4)
    p.lay(GRIME, step(y, 3 + 30 * where * fine, 0) * (.06 + .34 * where), .6)
    g = p.rng('joint')
    xs, tops = [], []
    for y0 in ys:
        here = [x for x in g.random(200) * Z if g.random() < where[int(y0 * SS)][int(x * SS)] ** 4][:22]      # in groups, bare between
        xs += here
        tops += [y0] * len(here)
    p.lay(GRIME, p.runs('thin', xs=xs[::2], top=tops[::2], length=(8, 90), width=(.6, 1.8), soft=.4) * .44, .5)
    p.lay(GRIME, p.runs('broad', xs=xs[1::2], top=tops[1::2], length=(20, 120), width=(2.5, 9), soft=1.6) * .26, .55)
    # brackets rusting behind
    src = [(g.random() * Z, float(g.choice(ys))) for _ in range(rusty)]
    p.lay(RUST, p.runs('stain', xs=[q_[0] for q_ in src], top=[q_[1] for q_ in src], length=(24, 100), width=(3, 9), soft=1.4) * .36, .62)
    p.lay(RUST, p.runs('rust', xs=[q_[0] for q_ in src], top=[q_[1] for q_ in src], length=(14, 70), width=(.8, 2.6), soft=.4) * .55, .42)
    halo = p.draw(lambda d, to: [d.ellipse([*to(x - 2 - x % 5, y0 - 1.6), *to(x + 2 + x % 4, y0 + 1.6 + x % 2)], fill=255) for x, y0 in src], 1.6)
    rust_at(p, halo, .0045, 7, mask=halo * (1 - m * .5))
    for k in range(3):
        dent(p, g.uniform(20, Z - 20), g.uniform(20, Z - 20), g.uniform(7, 13), .045)
    return p


def _roof_of(colour: Tone, t: float, *key) -> Paint:
    """The top of a wall of sheets: the cap laid flat, lapped each two blocks. It is what the sky falls on: bleached, silt in rings
    where the puddles dried, a brown line at the laps and a little moss in some of them."""
    p = Paint(N, N, 'cap', *key).fill(colour, t)
    p.lift((p.cloud(70, 'broad', octaves=3) - .5) * .07)
    p.lay('#b4b3a6', .16 + .14 * p.cloud(60, 'chalk', octaves=2))
    bloom(p, GRIME, .5, 40, 'silt', inner=.22, rim=.2, wide=.03, t=.9)
    bloom(p, GRIME, .16, 24, 'silt2', inner=.18, rim=.24, wide=.04, t=.7)
    p.lay(DUST, p.patches(.4, 30, 'dust', edge=.5) * .3, .4)
    m = gaps(p, np.arange(16, Z, 64), np.arange(16, Z, 64), 1.0, .13, .05)
    d = np.minimum(np.abs((p.x + 16) % 64 - 32), np.abs((p.y + 16) % 64 - 32))
    rust_at(p, step(d, 5, 0), .022, 16, strength=.6)
    moss(p, step(d, 6, 1) * step(p.cloud(30, 'mosswhere', octaves=3), .66, .86) * .9, 'cap', strength=.6)
    return p


def office_floor(broken: bool = False) -> Paint:
    """Hard vinyl squares, two to a block, laid with their marbling crosswise; the wax has yellowed, some have come up and the
    black glue shows."""
    p = Paint(N, N, 'office floor')
    t = Tone('#5c5e52', '#7b7d6e', '#979886', '#aeae9b', '#c0beab')
    p.fill(t, .52)
    c = cells(p, 16, 16, 'square')
    ix, iy = (p.x // 16).astype(int), (p.y // 16).astype(int)
    turn = (ix + iy) % 2 == 0
    fleck = np.where(turn, p.cloud(3.4, 'fleck a', octaves=3, stretch=.22), p.cloud(3.4, 'fleck b', octaves=3, stretch=4.5))
    p.lift((fleck - .5) * .05 + (c(1) - .5) * .045)
    p.lift((p.cloud(80, 'broad', octaves=2) - .5) * .05)
    lost = (c(2) < .6) * 1.0 * broken
    line = np.maximum(p.every(16, .75, 'x', .5), p.every(16, .75, 'y', .5))
    p.joint(line, .06, .4)
    p.lay(TAR, lost * .6, .9 + p.cloud(5, 'glue', octaves=3) * .5)
    p.lift(np.clip(p.shift(lost, -.8, -.8) - lost, 0, 1) * .05 - np.clip(lost - p.shift(lost, 1.1, 1.1), 0, 1) * .1)
    split = (c(3) < .035) * (1 - lost)
    d = np.abs((p.x % 16) * np.where(c(4) > .5, 1, -1) + (p.y % 16) + np.where(c(4) > .5, -16, 0) + (p.cloud(4, 'split', octaves=2) - .5) * 5)
    p.lift(-split * step(d, .8, .3) * .17)
    p.lay('#a08c5c', p.patches(.4, 50, 'wax', edge=.5) * .14)
    walk = step(np.abs((p.y - 128 + (p.cloud(90, 'path', octaves=1) - .5) * 120)), 44, 10)
    p.lay(GRIME, walk * .16 * (.5 + p.cloud(18, 'walk', octaves=3)), .9)
    bloom(p, GRIME, .14, 44, 'stain', inner=.2, rim=.34, wide=.03, t=.8)
    g = p.rng('scuffs')
    at = [(g.random() * Z, g.random() * Z, g.uniform(3, 13), g.random() * 3.1) for _ in range(46)]
    p.lift(-p.draw(lambda d_, to: [d_.line([to(x, y), to(x + np.cos(a) * ln, y + np.sin(a) * ln)], fill=255, width=2) for x, y, ln, a in at], .15) * .06)
    p.lay(DUST, p.patches(.3, 40, 'dust', edge=.5) * .24, .5)
    return p


def board_ceiling() -> Paint:
    """Plaster boards, 1 x 1/2, butted and staggered, with the worm-eaten pattern every office had; brown rings where the roof let
    go, a board that sags."""
    p = Paint(N, N, 'board ceiling')
    t = Tone('#75736a', '#98968a', '#b4b1a3', '#c7c3b3', '#d6d2c2')
    p.fill(t, .56)
    c = cells(p, 32, 16, 'board', shift=.5)
    p.lift((c(1) - .5) * .035 + (p.cloud(70, 'broad', octaves=2) - .5) * .05)
    b, r = worley(p, 4.4, 'worm', warp=1.4, warp_cell=5)
    worm = step(b, .75, .3) * (r(1) > .45) * step(p.cloud(3, 'wormlen', octaves=2), .35, .6)
    u, v = ((p.x / 32 + ((p.y // 16) % 2) * .5) % 1) * 32, p.y % 16
    inside = step(np.minimum(np.minimum(u, 32 - u), np.minimum(v, 16 - v)), .8, 1.8)
    p.lift(-worm * inside * .075)
    line = np.maximum(step(np.minimum(u, 32 - u), .55, .2), step(np.minimum(v, 16 - v), .55, .2))
    p.lift(-line * .12)
    p.lift(np.maximum(step(np.abs(u - 1.1), .6, .1), step(np.abs(v - 1.1), .6, .1)) * (1 - line) * .03)
    brown = Tone('#5b4a33', '#7c6848', '#9c875f')
    for k, a in enumerate((.09, .03)):
        bloom(p, brown, a, 52, 'ring', k, inner=.22, rim=.5, wide=.035, t=.4)
    sag = (c(2) < .06) * 1.0
    p.lift(-sag * (.012 + .03 * v / 16))
    p.lay(GRIME, p.patches(.2, 40, 'smoke', edge=.5) * .22, .8)
    p.lay(Tone('#33372c', '#4c5141'), p.patches(.012, 14, 'mould', edge=.1) * .28, .7)
    return p


@makes('reinforced_architectural_wall', 'reinforced_architectural_panel', 'reinforced_architectural_floor', 'reinforced_architectural_ceiling')
def harbour_office(k):
    _block(k, 'reinforced_architectural_wall', panel_wall(), weathered_floor(PALE, .5, 'roof'), 'weathered_concrete_down', top=panel_wall(True))
    _block(k, 'reinforced_architectural_panel', metal_panels('#838f8d', 'office', w=32, h=64, bolts_=True, chalk=.45, rusty=5), _roof_of(tone('#838f8d'), .4, 'office'), 'weathered_concrete_down',
           top=metal_panels('#838f8d', 'office', w=32, h=64, bolts_=True, chalk=.45, rusty=5, top=True))
    _block(k, 'reinforced_architectural_floor', panel_wall_edge(), office_floor(), 'weathered_concrete_down', odd=('broken', 30, {'up': office_floor(True)}))
    _block(k, 'reinforced_architectural_ceiling', 'reinforced_architectural_floor', 'weathered_concrete_up', board_ceiling())


def panel_wall_edge() -> Paint:
    """A floor's edge: plain render, dirty."""
    p = Paint(N, N, 'slab edge').fill(LYSIN, .45)
    p.lift((p.cloud(40, 'mid', octaves=4) - .5) * .08)
    _skin(p, .03, 200)
    drips(p, 'edge', top=[r * 32 for r in range(8)], count=200, length=(6, 30), width=(.7, 3), colour=DAMP, strength=.4)
    return p


# --- Vault steel ---------------------------------------------------------------------------------------------------

GUNMETAL = Tone('#2d3230', '#434a47', '#5d6560', '#7a827b', '#979d94')
FLOORPLATE = Tone('#262a2a', '#3b4140', '#545b58', '#737973', '#979a90')


def _plates(p: Paint, w: float, h: float, *key, shift: float = 0.0, seam_: float = 1.3) -> np.ndarray:
    """Thick plates welded edge to edge: each its own shade, the bead between them rippled and proud."""
    c = cells(p, w, h, 'plate', *key, shift=shift)
    p.lift((c(1) - .5) * .04)
    u, v = ((p.x / w + ((p.y // h) % 2) * shift) % 1) * w, p.y % h
    a = c(2) * 2 * np.pi
    p.lift((np.cos(a) * (u / w - .5) + np.sin(a) * (v / h - .5)) * .035)
    d = np.minimum(np.minimum(u, w - u), np.minimum(v, h - v))
    along = np.where(np.minimum(u, w - u) < np.minimum(v, h - v), p.y, p.x)
    bead = step(d, seam_, seam_ * .5)
    p.lift(bead * (np.sin(along * 3.4) * .035 + .02))
    p.lift(-step(np.abs(d - seam_ - .4), .7, .2) * .1)
    p.lift(-step(d, 5, 1.4) * .02)                        # scorched beside the weld
    return d


def armour_wall() -> Paint:
    """The vault's lining: plates two blocks square, welded, with countersunk bolts, a coat of works green that the crates rubbed
    off."""
    p = Paint(N, N, 'armour')
    p.fill(GUNMETAL, .52)
    p.lift((p.cloud(90, 'broad', octaves=2) - .5) * .05)
    p.lift((p.cloud(10, 'mottle', octaves=3, stretch=1.6) - .5) * .025)
    # bare where it was rubbed
    rub = p.patches(.16, 34, 'rub', edge=.25) * p.cloud(4, 'rubfine', octaves=3, stretch=.4)
    p.lay(STEEL, rub * .4, .7)
    seam_ = _plates(p, 64, 64)
    at = [(x + dx, y + dy) for x in range(0, Z, 64) for y in range(0, Z, 64) for dx in (6, 58) for dy in (6, 32, 58)] + [(x + 32, y + dy) for x in range(0, Z, 64) for y in range(0, Z, 64) for dy in (6, 58)]
    b = p.draw(lambda d, to: [d.ellipse([*to(x - 1.5, y - 1.5), *to(x + 1.5, y + 1.5)], fill=255) for x, y in at], .1)
    p.lift(-b * .05)
    p.lift(-np.clip(b - p.shift(b, .6, .6), 0, 1) * .12)
    p.lift(np.clip(b - p.shift(b, -.6, -.6), 0, 1) * .09)
    g = p.rng('weep')
    some = [q for q in at if g.random() < .3]
    p.lay(RUST, p.runs('weep', xs=[q[0] for q in some], top=[q[1] + 1 for q in some], length=(8, 34), width=(.7, 2)) * .5, .4)
    lines = [(g.random() * Z, g.random() * Z, g.uniform(6, 34), g.normal(0, .25)) for _ in range(34)]
    sc = p.draw(lambda d, to: [d.line([to(x, y), to(x + ln * np.cos(a), y + ln * np.sin(a))], fill=255, width=1) for x, y, ln, a in lines], .08)
    p.lift(sc * .09)
    p.lift(-p.shift(sc, .4, .6) * .04)
    halo = p.draw(lambda d, to: [d.ellipse([*to(x - 3, y - 2), *to(x + 3, y + 7)], fill=255) for x, y in some], 1.5)
    rust_at(p, np.maximum(step(seam_, 6, 0) * .8, halo), .022, 16)
    p.lay(TAR, p.runs('wash', count=10, length=(40, 120), width=(4, 14), soft=2.4) * .26, .5)
    return p


def tread_floor() -> Paint:
    """Chequer plate in sheets of two blocks, the lugs worn flat and bright where people walk, oil and grit between them."""
    p = Paint(N, N, 'tread')
    p.fill(FLOORPLATE, .5)
    p.lift((p.cloud(90, 'broad', octaves=2) - .5) * .05)
    p.lift((p.cloud(20, 'mid', octaves=4) - .5) * .04)
    c = cells(p, 64, 64, 'sheet')
    p.lift((c(1) - .5) * .04)
    walk = step(p.cloud(70, 'walk', octaves=2), .35, .85)
    # lugs: short bars, each at right angles to its neighbours
    s_ = 8.0
    ix, iy = np.floor(p.x / s_), np.floor(p.y / s_)
    x, y = p.x - (ix + .5) * s_, p.y - (iy + .5) * s_
    way = np.where((ix + iy) % 2 == 0, 1, -1)
    a, b = (x + y * way) * .7071, (y - x * way) * .7071
    lug = step((a / 3.9) ** 2 + (b / 1.05) ** 2, 1.15, .75)
    p.lift(lug * (.03 + .1 * walk))
    p.lift(-np.clip(p.shift(lug, .7, .7) - lug, 0, 1) * .12)
    p.lift(np.clip(lug - p.shift(lug, .6, .6), 0, 1) * .05)
    p.lay(GRIME, (1 - lug) * .3 * (1 - walk), .3)
    u, v = p.x % 64, p.y % 64
    d = np.minimum(np.minimum(u, 64 - u), np.minimum(v, 64 - v))
    p.lay(FLOORPLATE, step(d, 3.0, 2.6), .5 + .1 * walk)      # the lugs are ground off along the seams
    p.lift(-step(d, .9, .35) * .16)
    p.lift(step(np.abs(d - 1.5), .7, .1) * .03)
    at = [(x0 + dx, y0 + dy) for x0 in range(0, Z, 64) for y0 in range(0, Z, 64) for dx in (6, 58) for dy in (6, 58)]
    q = p.draw(lambda d_, to: [d_.ellipse([*to(x0 - 1.7, y0 - 1.7), *to(x0 + 1.7, y0 + 1.7)], fill=255) for x0, y0 in at], .1)
    p.lay(FLOORPLATE, q, .42)
    p.lift(-np.clip(q - p.shift(q, .6, .6), 0, 1) * .12 + np.clip(q - p.shift(q, -.6, -.6), 0, 1) * .08)
    bloom(p, TAR, .06, 40, 'oil', inner=.34, rim=.2, wide=.05, t=.4)
    rust_at(p, step(d, 9, 0) * .7 + (1 - walk) * .4 - lug * .12, .06, 20, strength=.7)
    p.lay(DUST, p.patches(.25, 40, 'dust', edge=.5) * .2 * (1 - lug), .4)
    return p


def deck_ceiling() -> Paint:
    """Overhead: folded steel deck, its ribs running east and west, over a beam each four blocks whose lower flange is bolted up in
    pairs."""
    p = Paint(N, N, 'deck')
    p.fill(GUNMETAL, .46)
    p.lift((p.cloud(80, 'broad', octaves=2) - .5) * .06)
    v = (p.y % 16) / 16
    # one fold: flat below, slope, flat above, slope; light comes from the room
    low = step(v, .04, .12) * step(v, .56, .48)
    p.lift(low * .055 - (1 - low) * .055)
    p.lift(-step(np.abs(v - .56), .09, .02) * .1 + step(np.abs(v - .04), .06, .01) * .045)
    p.lift(-low * p.every(16, .8, 'y', 4.8) * .03)        # a stiffener down the middle
    lap = p.every(64, .9, 'x', 32)
    p.lift(-lap * .09)
    rust_at(p, step(np.abs((p.x - 32 + 32) % 64 - 32), 16, 0) * .8 + step(np.abs(v - .3), .25, .1) * .15, .05, 22)
    # the beams' flanges
    u = (p.x + 64) % 128 - 64
    f = step(np.abs(u), 6.3, 6.0)
    p.lift(-(1 - f) * step(np.abs(u), 13, 6) * .14)       # the shade they throw on the deck
    p.lay(GUNMETAL, f, .62 + (p.cloud(12, 'flange', octaves=3) - .5) * .25)
    p.lift(f * step(np.abs(u + 5.4), .8, .2) * .07 - f * step(np.abs(u - 5.5), .7, .2) * .1)
    p.lift(-f * step(np.abs(u), 1.0, .4) * .03)
    at = [(x0 + dx, y0) for x0 in (0, 128) for dx in (-3.6, 3.6) for y0 in np.arange(8, Z, 32)]
    q = p.draw(lambda d_, to: [d_.polygon(_hex(to(x0, y0), 1.5), fill=255) for x0, y0 in at])
    p.lift(q * .03 - np.clip(p.shift(q, .7, .8) - q, 0, 1) * .16 + np.clip(q - p.shift(q, .5, .5), 0, 1) * .08)
    halo = p.draw(lambda d_, to: [d_.ellipse([*to(x0 - 3, y0 - 3), *to(x0 + 3, y0 + 3)], fill=255) for x0, y0 in at], 1.2)
    rust_at(p, halo * .7 + f * .4, .02, 14, 'flange', mask=f)
    return p


def jamb() -> Paint:
    """The steel round a vault door: warning stripes that every load has scraped, over the same grey green."""
    p = Paint(N, N, 'jamb')
    p.fill(GUNMETAL, .5)
    p.lift((p.cloud(60, 'broad', octaves=2) - .5) * .06)
    p.lift((p.cloud(8, 'mottle', octaves=3, stretch=2) - .5) * .03)
    n = p.cloud(30, 'worn', octaves=6, rough=.55, stretch=1.7)
    keep = 1 - step(n, .66, .7)
    k = ((p.x + p.y) % 32) / 32
    p.lay(tone('#a48548'), keep * .84, .45 + (p.cloud(22, 'faded', octaves=2) - .5) * .4)
    p.lay(tone('#343632'), keep * .84 * step(k, .485, .515) * step(k, 1, .985), .5)
    p.lift(-np.clip(p.shift(keep, .7, .7) - keep, 0, 1) * .07)
    rust_at(p, step(n, .7, .95), .05, 14)
    lines = p.rng('sc').random((40, 4))
    sc = p.draw(lambda d, to: [d.line([to(a * Z, b * Z), to(a * Z + (c - .5) * 6, b * Z + 6 + e * 24)], fill=255, width=2) for a, b, c, e in lines], .1)
    p.lay(STEEL, sc * .5, .85)
    p.lay(TAR, p.runs('wash', count=14, length=(30, 90), width=(2, 9), soft=1.6) * .3, .5)
    return p


def _rim() -> Paint:
    """The rolled edge of a frame: bare, bright where hands and loads go."""
    p = Paint(4, 4, 'rim').fill(STEEL, .62)
    p.lift((p.cloud(14, 'mid', octaves=3) - .5) * .14)
    p.lay(RUST, p.patches(.26, 8, 'rust', edge=.12) * .75, .3)
    p.lift((p.cloud(1.6, 'fine', octaves=2) - .5) * .04)
    return p


UP_RIGHT = {'north': ('up', 'west'), 'south': ('up', 'east'), 'west': ('up', 'south'), 'east': ('up', 'north'), 'up': ('north', 'east'), 'down': ('south', 'east')}
OTHER = {'up': 'down', 'down': 'up', 'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}


def _edged(sides=SIDES, w: float = 3, inner: str = '#side', rim: str = '#rim', corners: bool = True) -> tuple[list, list]:
    """The faces of a block that has a border only where the same block does not go on: elements for the middle, and parts for the
    strips along the four edges and the corners. Nothing lies on anything else."""
    span = {'north': (0, True), 'south': (0, False), 'west': (2, False), 'east': (2, True), 'up': (0, False), 'down': (0, False)}

    def piece(f, a0, a1, b0, b1, tex):
        """A piece of a face, a to the right and b down as one looks at it."""
        lo, hi = [0, 0, 0], [16, 16, 16]
        ax, back = span[f]
        lo[ax], hi[ax] = (16 - a1, 16 - a0) if back else (a0, a1)
        if f == 'up':
            lo[2], hi[2] = b0, b1
        elif f == 'down':
            lo[2], hi[2] = 16 - b1, 16 - b0
        else:
            lo[1], hi[1] = 16 - b1, 16 - b0
        return _face(f, tex, lo, hi)
    els, parts = [], []
    for f in sides:
        up, right = UP_RIGHT[f]
        down, left = OTHER[up], OTHER[right]
        els.append(piece(f, w, 16 - w, w, 16 - w, inner))
        for side, box in ((left, (0, w, w, 16 - w)), (right, (16 - w, 16, w, 16 - w)), (up, (w, 16 - w, 0, w)), (down, (w, 16 - w, 16 - w, 16))):
            parts += [{'when': {side: True}, 'elements': [piece(f, *box, inner)]}, {'when': {side: False}, 'elements': [piece(f, *box, rim)]}]
        for a, b, box in ((left, up, (0, w, 0, w)), (right, up, (16 - w, 16, 0, w)), (left, down, (0, w, 16 - w, 16)), (right, down, (16 - w, 16, 16 - w, 16))):
            parts += [{'when': {a: True, b: True}, 'elements': [piece(f, *box, inner)]}, {'when': {a: False}, 'elements': [piece(f, *box, rim)]},
                      {'when': {a: True, b: False}, 'elements': [piece(f, *box, rim)]}]
    return els, _together(parts)


def _together(parts: list) -> list:
    """Parts that show in the same places, as one."""
    out: dict = {}
    for q in parts:
        out.setdefault(tuple(sorted(q['when'].items())), {'when': q['when'], 'elements': []})['elements'] += q['elements']
    return list(out.values())


@makes('reinforced_armor_lining', 'reinforced_ceiling_beam', 'reinforced_floor_plate', 'reinforced_door_frame')
def vault_steel(k):
    _block(k, 'reinforced_armor_lining', armour_wall())
    _block(k, 'reinforced_floor_plate', 'reinforced_armor_lining', tread_floor(), 'reinforced_armor_lining')
    _block(k, 'reinforced_ceiling_beam', 'reinforced_armor_lining', 'reinforced_armor_lining', deck_ceiling())
    k.picture('textures/block/reinforced_door_frame.png', jamb())
    k.picture('textures/block/reinforced_door_frame_rim.png', _rim())
    els, parts = _edged(w=1.75)
    tex = lambda t: f'{k.ns}:block/{t}'
    k.json('models/block/reinforced_door_frame.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'textures': {'particle': tex('reinforced_door_frame'), 'side': tex('reinforced_door_frame'),
           'rim': tex('reinforced_door_frame_rim'), 'end': tex('reinforced_armor_lining')}, 'sheets': {'side': [N, N], 'rim': [4, 4], 'end': [N, N]},
           'elements': [_face('up', '#end'), _face('down', '#side')] + els, 'parts': parts})
    k.state('reinforced_door_frame', {'': 'reinforced_door_frame'}, False)
    k.json('models/item/reinforced_door_frame.json', {'parent': tex('reinforced_door_frame')})
    k.show('reinforced_door_frame', *[('reinforced_door_frame', x, y, 0) for x in range(5) for y in range(4) if x in (0, 4) or y == 3])


# --- The pier ------------------------------------------------------------------------------------------------------

DRIFT = Tone('#3b372f', '#5b564a', '#7d7869', '#9d9786', '#b9b2a0')


def _boards(p: Paint, width: float, long: float, *key, along: str = 'x', gap: float = 1.0, joist: float = 64, nails: bool = True, base: float = .56) -> None:
    """Planks bleached by salt: grain that opens and closes round the knots, uneven gaps, butted over a joist, two nails to each
    end and a rust stain from most of them."""
    x, y = (p.x, p.y) if along == 'x' else (p.y, p.x)
    W, H = (p.w, p.h) if along == 'x' else (p.h, p.w)
    turn = (lambda a: a) if along == 'x' else (lambda a: a.T)
    rows, runs_ = round(H / width), round(W / long)
    g = p.rng('boards', *key)
    off = g.integers(0, round(long / joist), rows) * joist
    row = (y // width).astype(int) % rows
    u = (x - off[row]) % W
    col = (u // long).astype(int) % runs_
    val, other = g.random((rows, runs_)), g.random((rows, runs_))
    v = y % width
    bend = turn(noise(p.H if along == 'x' else p.W, p.W if along == 'x' else p.H, 40 * SS, *p.key, 'bend', *key, octaves=3, stretch=.3))
    knot = turn(noise(p.H if along == 'x' else p.W, p.W if along == 'x' else p.H, 14 * SS, *p.key, 'knot', *key, octaves=2, stretch=.6))
    line = v + bend * 7 + other[row, col] * 50 + step(knot, .8, 1) * 3.5
    grain = np.sin(line * 2.6) * .55 + np.sin(line * 5.3 + 1.7) * .45
    fine = turn(noise(p.H if along == 'x' else p.W, p.W if along == 'x' else p.H, 7 * SS, *p.key, 'fine', *key, octaves=3, stretch=.09))
    p.fill(DRIFT, np.clip(base + (val[row, col] - .5) * .34 + grain * .05 + (fine - .5) * .16, 0, 1))
    p.lift((v / width - .5) * -.03)
    edge = np.minimum(v, width - v)
    open_ = gap * (.55 + .9 * turn(noise(p.H if along == 'x' else p.W, p.W if along == 'x' else p.H, 60 * SS, *p.key, 'gap', *key, octaves=2, stretch=.2)))
    p.lay('#1e1f1c', step(edge, open_ * .5 + .15, open_ * .5 - .15) * .85)
    p.lift(step(np.abs(v - open_ * .5 - .7), .7, .1) * .045)
    end = np.minimum(u % long, long - u % long)
    p.lay('#1e1f1c', step(end, .5, .2) * .8)
    p.lift(-step(end, 7, .5) * .035)                      # the ends drink water
    # knots: small, oval, a dark ring round a brown heart
    at = [(g.random() * W, (r + g.uniform(.3, .7)) * width, g.uniform(1.3, 2.3), g.uniform(.8, 1.25)) for r in range(rows) for _ in range(int(g.integers(0, 4)))]
    q = at if along == 'x' else [(b, a, d, c) for a, b, c, d in at]
    ring = p.draw(lambda d, to: [d.ellipse([*to(a - c, b - e), *to(a + c, b + e)], fill=255) for a, b, c, e in q], .1)
    heart = p.draw(lambda d, to: [d.ellipse([*to(a - c * .55, b - e * .5), *to(a + c * .55, b + e * .5)], fill=255) for a, b, c, e in q], .12)
    p.lift(-ring * .1 + heart * .04)
    p.lay('#5a4a38', heart * .4)
    if nails:
        at = []
        for r in range(rows):
            for j in np.arange(joist / 2, W, joist):
                for dv in (.28, .72):
                    at.append(((j + off[r] + g.normal(0, .5)) % W, (r + dv) * width + g.normal(0, .25)))
            for j in range(runs_):
                for du in (-2.4, 2.4):
                    for dv in (.28, .72):
                        at.append(((off[r] + j * long + du) % W, (r + dv) * width))
        q = at if along == 'x' else [(b, a) for a, b in at]
        m = p.draw(lambda d, to: [d.ellipse([*to(a - .55, b - .55), *to(a + .55, b + .55)], fill=255) for a, b in q], .08)
        halo = p.draw(lambda d, to: [d.ellipse([*to(a - 1.7, b - 1.3), *to(a + 1.7, b + 1.3)], fill=255) for a, b in q[::2]], .6)
        p.lay(RUST, halo * .28, .4)
        p.lay(TAR, m * .6, .5)


def pier_deck() -> Paint:
    p = Paint(N, N, 'pier deck')
    _boards(p, 8, 128)
    p.lift((p.cloud(80, 'broad', octaves=2) - .5) * .06)
    bloom(p, DAMP, .22, 50, 'wet', inner=.3, rim=.3, wide=.04, stretch=.6)
    p.lay(LIME, p.patches(.2, 60, 'salt', edge=.5) * .16, .5)
    p.lay(DAMP, p.patches(.3, 46, 'algae', edge=.5) * .2, .5)
    # one board split along its length
    g = p.rng('split')
    for k in range(2):
        r = int(g.integers(0, 32))
        p.lift(-p.crack(g.random() * Z, r * 8 + 4, 70, 0, 'split', k, width=.7, wander=.06, fork=.02) * .2)
    return p


def pier_side() -> Paint:
    """The edge: squared timbers laid on one another, bolted through, wet and green towards the foot."""
    p = Paint(N, N, 'pier side')
    _boards(p, 16, 128, 'beam', gap=1.3, nails=False, base=.44)
    at = [(x + 28 + 8 * (r % 2), r * 16 + 8) for r in range(16) for x in (0, 128)]      # through a post every fourth block
    m = p.draw(lambda d, to: [d.polygon(_hex(to(a, b), 1.7), fill=255) for a, b in at], .05)
    p.lay(RUST, m * .9, .3)
    p.lift(np.clip(m - p.shift(m, .6, .6), 0, 1) * .12 - np.clip(p.shift(m, .6, .8) - m, 0, 1) * .16)
    p.lay(RUST, p.runs('weep', xs=[a for a, _ in at], top=[b + 1.5 for _, b in at], length=(4, 14), width=(.8, 2.2)) * .5, .4)
    p.lay(DAMP, p.runs('wet', count=30, length=(16, 60), width=(2, 9), soft=1.2) * .4, .3)
    v = p.y % 16
    moss(p, step(np.minimum(v, 16 - v), 3.5, .5) * step(p.cloud(40, 'wetwhere', octaves=3), .6, .85), 'beam', strength=.5)
    return p


@makes('pier_timber_planks', 'pier_timber_slab')
def pier_timber(k):
    _block(k, 'pier_timber_planks', pier_side(), pier_deck(), None, slab='pier_timber_slab')


# --- The road ------------------------------------------------------------------------------------------------------

ROAD = Tone('#343532', '#4b4b46', '#64635c', '#7d7b71', '#979486')


@once
def asphalt_sheet() -> Paint:
    """The road's surface, 8 x 8 blocks: worn down to its gravel, broken into plates by long cracks that open and close again; where
    they meet it has gone to small pieces, a few of them lost, and the green has a hold. The blocks that carry a line, a patch or a
    manhole paint on this one and lie in it unseen."""
    p = Paint(N, N, 'road')
    p.fill(ROAD, .49)
    tint(p, .007, 70)
    p.lift((p.cloud(110, 'broad', octaves=2) - .5) * .045)
    p.lift((p.cloud(34, 'mid', octaves=5) - .5) * .06)
    # the black binder is still closed here, there it is gone and the stones stand bare
    b, r = worley(p, 1.9, 'gravel')
    bare = step(p.cloud(44, 'bare', octaves=4), .3, .8)
    p.lift((r(1) - .5) * (.03 + .04 * bare) + bare * .022)
    p.lift(((r(2) > .965) * .075 - (r(2) < .04) * .05) * step(b, .1, .5) * (.35 + .65 * bare))
    # small pieces, only where the ground under it gave way
    big, own = worley(p, 74, 'plates', warp=17, warp_cell=40, jitter=.95, ragged=1.7)
    small, bit = worley(p, 19, 'pieces', warp=5, warp_cell=17, ragged=1.1)
    weak = p.cloud(58, 'weak', octaves=3)
    on = step(weak + step(big, 13, 2) * .14, .74, .82)
    p.lift((own(1) - .5) * .035 + (bit(1) - .5) * .055 * on - on * .012)
    lost = step(small, .5, 1.1) * (bit(2) > .84) * step(on, .7, .95)
    p.lay(Tone('#3a3833', '#5b574d', '#7c7667'), lost * .8, np.clip(.46 + (r(3) - .5) * .6, 0, 1))
    p.lift(-np.clip(lost - p.shift(lost, 1.1, 1.1), 0, 1) * .13 + np.clip(p.shift(lost, .7, .7) - lost, 0, 1) * .06)
    # the cracks, each as wide as it happens to be there
    wide = step(p.cloud(30, 'open', octaves=3), .22, .7) * (.45 + 1.0 * p.cloud(9, 'wide', octaves=3)) + .01
    m = np.maximum(step(big, wide, wide * .35) * step(wide, .1, .3), step(small, .75 * (.4 + .6 * wide), .15) * on * step(p.cloud(11, 'part', octaves=2), .2, .4) * .8)
    p.lift(-m * .2)
    p.lift(np.clip(p.shift(m, .9, .9) - m, 0, 1) * .05)                 # the far lip catches the light, the near one is broken off
    p.lift(-step(big, 4.5, 0) * step(wide, .1, .5) * (1 - m) * .03)
    p.lay(DUST, step(big, 5, 1.2) * step(wide, .2, .6) * (1 - m) * step(p.cloud(8, 'silt', octaves=3), .4, .7) * .22, .4)
    wet = step(p.cloud(54, 'wet', octaves=2), .56, .8)
    near = np.maximum(step(big, 6, .6) * step(wide, .1, .4), step(small, 2.6, .3) * on)
    moss(p, near * wet * step(p.cloud(10, 'tuft', octaves=3), .3, .62), 'road', strength=.8)
    bloom(p, TAR, .07, 34, 'oil', inner=.18, rim=.1, wide=.05, t=.5)
    p.lay(DUST, p.patches(.35, 60, 'dust', edge=.5) * .16, .5)
    return p


def road_side() -> Paint:
    """What a cut through the road shows: the black course, then broken stone in dirt."""
    p = Paint(N, N, 'road side')
    y = p.y % 32
    p.fill(Tone('#42403a', '#5f5b51', '#7d776a'), .5)
    b, r = worley(p, 4.2, 'ballast', warp=.8)
    p.lift((r(1) - .5) * .1 - step(b, .6, .1) * .07 + step(b, .4, 1.6) * .02)
    line = 9 + (p.cloud(12, 'line', octaves=3) - .5) * 3
    top = step(y, line + .3, line - .3)
    p.lay(ROAD, top, .4)
    b, r = worley(p, 1.9, 'black')
    p.lift(top * (r(1) - .5) * .1)
    p.lift(-step(np.abs(y - line - .6), 1.0, .2) * .1)
    p.lift((p.cloud(30, 'mid', octaves=3) - .5) * .05)
    return p


def painted_line(p: Paint, along: str, colour='#b08f4e', at: float = 16, width: float = 5, worn: float = .34, of: float = 32, strength: float = .84) -> np.ndarray:
    """A line of road paint down the middle of every row (or column) of blocks, thick enough to have cracked with the road and worn
    through to the stones."""
    v = (p.y if along == 'x' else p.x) % of
    m = step(np.abs(v - at + (p.cloud(5, 'ragged', along, octaves=2) - .5) * .5), width / 2 + .15, width / 2 - .15)
    n = p.cloud(10, 'linewear', along, octaves=5, rough=.68)
    keep = m * (1 - step(n, 1 - worn, 1 - worn + .09))
    dark = p.lab[..., 0].copy()
    p.lay(tone(colour), keep * strength, .52 + (p.cloud(16, 'faded', along, octaves=2) - .5) * .3)
    p.lab[..., 0] += keep * np.clip(dark - np.median(dark), -.2, .06) * .8       # the cracks and stones come through
    p.lift(-np.clip(p.shift(keep, .6, .6) - keep, 0, 1) * .05)
    return keep


@makes('asphalt_road', 'asphalt_slab', 'asphalt_yellow_line')
def road(k):
    _block(k, 'asphalt_road', road_side(), asphalt_sheet(), 'weathered_concrete_down', slab='asphalt_slab')
    tex = lambda t: f'{k.ns}:block/{t}'
    for along, end in (('z', ''), ('x', '_x')):
        p = asphalt_sheet()
        painted_line(p, along)
        k.picture(f'textures/block/asphalt_yellow_line{end}.png', p)
        k.json(f'models/block/asphalt_yellow_line{end}.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'textures': {'particle': tex('asphalt_road_up'), 'up': tex(f'asphalt_yellow_line{end}'),
               'side': tex('asphalt_road'), 'down': tex('weathered_concrete_down')}, 'sheets': {t: [N, N] for t in ('up', 'side', 'down')}, 'elements': [_face('up', '#up'), _face('down', '#down')] + [_face(f, '#side') for f in SIDES]})
    k.raw_state('asphalt_yellow_line', {'variants': {f'facing={f}': {'model': tex('asphalt_yellow_line' + ('' if f in ('north', 'south') else '_x'))} for f in ('north', 'east', 'south', 'west')}})
    k.json('models/item/asphalt_yellow_line.json', {'parent': tex('asphalt_yellow_line')})
    k.show('asphalt_yellow_line', *[(f'asphalt_yellow_line[facing={"north" if x == 2 else "east"}]' if x == 2 or z == 3 and x < 2 else 'asphalt_road', x, 0, z) for x in range(5) for z in range(5)])


# --- The mall ------------------------------------------------------------------------------------------------------

STONE = Tone('#6f6c60', '#8f8b7c', '#aca796', '#c2bcaa', '#d2ccba')


def _terrazzo(name: str) -> Paint:
    """Ground stone: chips of every size close together in a grey green paste, none of them loud."""
    p = Paint(N, N, 'terrazzo', name)
    p.fill(STONE, .5)
    tint(p, .008, 80)
    b, r = worley(p, 2.3, 'chips', jitter=.95, warp=.5, warp_cell=4)
    big = step(b, .28, .5) * (r(1) > .22)
    kind = r(2)
    p.lay(STONE, big * .85, np.clip(.48 + (r(3) - .5) * .32, 0, 1))
    p.lay(Tone('#6b665b', '#827a6b'), big * (kind > .95) * .42, r(4))
    p.lay(Tone('#8f7a66', '#a38f79'), big * ((kind > .88) & (kind <= .95)) * .5, r(4))
    p.lay(Tone('#cfc9b8', '#dcd7c8'), big * (kind < .07) * .42, r(4))
    b, r = worley(p, 1.7, 'crumbs')
    p.lift((r(1) - .5) * .045 * (1 - big))
    p.lift((p.cloud(100, 'broad', octaves=2) - .5) * .06)
    p.lift((p.cloud(28, 'mid', octaves=4) - .5) * .045)
    return p


def terrazzo_floor() -> Paint:
    """The mall's floor: ground tiles a block square, no two quite level or quite alike, black dirt in the joints; now and then one is
    cracked across or has lost a corner. Dirt blew in and dried in rings; where the roof leaks a little green has begun."""
    p = _terrazzo('floor')
    u, v = p.x % 32, p.y % 32
    c = cells(p, 32, 32, 'tile')
    a = c(2) * 2 * np.pi
    p.lift((c(1) - .5) * .05 + (np.cos(a) * (u / 32 - .5) + np.sin(a) * (v / 32 - .5)) * .025)
    p.lab[..., 2] += (c(8) - .5) * .009
    d = np.minimum(np.minimum(u, 32 - u), np.minimum(v, 32 - v))
    # cracked across: a line that hardly wavers, one side of it a shade lower
    ang = c(3) * np.pi
    side = (u - 16) * np.cos(ang) + (v - 16) * np.sin(ang) + (c(4) - .5) * 12 + (p.cloud(9, 'crackway', octaves=3) - .5) * 5
    split = (c(5) < .1) * 1.0
    p.lift(-split * step(np.abs(side), .7, .25) * .17 - split * (side > 0) * .025 + split * step(np.abs(side - .9), .6, .1) * .04)
    # a corner lost, the bed under it
    cu, cv = np.where(c(6) > .5, u, 32 - u), np.where(c(7) > .5, v, 32 - v)
    gone = (c(9) < .035) * step(cu * (.7 + .6 * c(4)) + cv + (p.cloud(7, 'cornerway', octaves=3) - .5) * 5, 15.2, 14.6)
    p.lay(WARM, gone * .9, .42 + (p.cloud(3, 'bed', octaves=3) - .5) * .4)
    p.lift(-np.clip(gone - p.shift(gone, .9, .9), 0, 1) * .12 + np.clip(p.shift(gone, .6, .6) - gone, 0, 1) * .05)
    grime = p.cloud(30, 'jointdirt', octaves=3)
    p.lift(-step(d, .7, .2) * (.07 + .09 * grime))
    p.lay(GRIME, step(d, 2.6, .5) * .22 * step(grime, .4, .9), .6)
    p.lift(step(np.abs(np.minimum(u, v) - 1.0), .5, .1) * .022)
    bloom(p, GRIME, .3, 60, 'dirt', inner=.22, rim=.34, wide=.03, t=.75)
    bloom(p, GRIME, .07, 34, 'spill', inner=.24, rim=.36, wide=.04, t=.6)
    p.lay(DUST, p.patches(.4, 70, 'dust', edge=.6) * .26, .55)
    n = p.cloud(44, 'green', octaves=5, rough=.55) + step(d, 5, .3) * .16
    q = np.quantile(n, .965)
    p.lay(GRIME, step(n, q - .12, q) * .24, .5)
    moss(p, step(n, q - .02, q + .1) * .95, 'floor', strength=.62)
    return p


@once
def terrazzo_side(top: bool = False) -> Paint:
    """The same stone stood up as facing: slabs two wide and one high, streaked."""
    if top:
        p = terrazzo_side()
        _washed(p, 'terrazzo', colour=GRIME, rust=6, strength=.6, lip=2.6)
        return p
    p = _terrazzo('side')
    p.lift((cells(p, 64, 64, 'bay')(1) - .5) * .03)
    joints(p, 'x', np.arange(0, Z, 64), .9, .11, .04, fade=.2, key='v')
    joints(p, 'y', np.arange(0, Z, 64), .9, .11, .04, fade=.2, key='h')
    drips(p, 'side', count=90, top=[0, 64, 128, 192], length=(8, 56), width=(.7, 3), colour=GRIME, strength=.45)
    p.lay(GRIME, p.runs('wash', count=12, length=(40, 110), width=(4, 12), soft=2) * .22, .6)
    p.lay(RUST, p.runs('rust', count=6, length=(16, 44), width=(.7, 2.6)) * .4, .5)
    return p


def _nosing() -> Paint:
    """A strip let into the tread against slipping: black grit, worn grey."""
    p = Paint(4, 4, 'strip').fill(TAR, .7)
    p.lift((p.cloud(1.5, 'grit', octaves=2) - .5) * .09)
    p.lay(DUST, p.patches(.45, 7, 'worn', edge=.3) * .45, .3)
    return p


@makes('mall_terrazzo_tile', 'mall_terrazzo_stairs', 'mall_terrazzo_slab')
def terrazzo(k):
    _block(k, 'mall_terrazzo_tile', terrazzo_side(), terrazzo_floor(), 'weathered_concrete_down', top=terrazzo_side(True), edge=_nosing(), stairs='mall_terrazzo_stairs', slab='mall_terrazzo_slab')


CLADDING = {'ivory': '#b2ae99', 'blue': '#738a91', 'yellow': '#ab9562', 'red': '#8c6256', 'green': '#768974'}


@makes(*(f'mall_cladding_{c}' for c in CLADDING))
def cladding(k):
    """The mall's skin, inside and out: composite sheets four wide and two high with a shadow in the joints."""
    for c, colour in CLADDING.items():
        kw = dict(w=128, h=64, rusty=9 if c == 'ivory' else 6)
        _block(k, f'mall_cladding_{c}', metal_panels(colour, c, **kw), _roof_of(tone(colour), .42, c), None, top=metal_panels(colour, c, top=True, **kw))


# --- The garage ----------------------------------------------------------------------------------------------------


def _pillar(course: str, label: bool = False) -> Paint:
    """A column of the car park: cast against narrow boards on end; round its foot a sheet of black and yellow foam, torn by
    bumpers; a band of the level's colour higher up, and on the first block of each side the level's name ({@code label})."""
    p = Paint(N, N, 'pillar')
    p.fill(PALE, .56)
    p.lift((p.cloud(40, 'mid', octaves=4, stretch=1.6) - .5) * .07)
    c = cells(p, 8, 64, 'board')
    p.lift((c(1) - .5) * .03 + (p.cloud(2.4, 'grain', octaves=2, stretch=9) - .5) * .03)
    p.lift(-step(np.minimum(p.x % 8, 8 - p.x % 8), .7, .2) * .035)
    _skin(p, .03, 200)
    # the corners are knocked: pale, with stones showing
    u = p.x % 32
    e = np.minimum(u, 32 - u)
    n = p.cloud(8, 'corner', octaves=4)
    p.lift(step(e, 1.4 * n + .3, .1) * .06)
    bite = step(e + 6 * n, 3.2, 2.8)
    p.lay(PALE, bite * .85, .3 + (p.cloud(2.2, 'stones', octaves=2) - .5) * .3)
    p.lift(np.clip(p.shift(bite, -.8, .3) - bite, 0, 1) * .05)
    drips(p, 'pillar', count=40, length=(20, 70), top=[0, 64, 128, 192], width=(.7, 3), colour=DAMP, strength=.36)
    y = p.y % 32
    if course == 'foot':
        top = 5.5
        m = step(y, top - .1, top + .1)
        k = ((p.x + p.y) % 32) / 32
        p.lay(tone('#a88d54'), m * .94, .5 + (p.cloud(20, 'faded', octaves=2) - .5) * .35)
        p.lay(tone('#353632'), m * .94 * step(k, .49, .51) * step(k, 1, .99), .5)
        # it is a cushion two fingers thick: rounded top, a shadow over it, tied round twice
        p.lift(step(np.abs(y - top - 1.3), 1.2, .2) * .1 - step(np.abs(y - top + .7), .9, .2) * .17)
        for at in (12, 26):
            p.lift(-step(np.abs(y - at), 1.1, .3) * .1)
        torn = p.patches(.13, 14, 'torn', edge=.02, octaves=5) * m
        p.lay(Tone('#6e664e', '#8d8466', '#a79c7b'), torn * .9, p.cloud(3, 'foam', octaves=2))
        p.lift(-np.clip(torn - p.shift(torn, .8, .8), 0, 1) * .12)
        g = p.rng('paint')
        for colour, count in (('#c2c0b4', 26), ('#7b4a40', 9), ('#4d5f6c', 9)):
            lines = [(g.random() * Z, int(g.integers(0, 8)) * 32 + g.uniform(11, 24), g.uniform(4, 15), g.normal(0, 1)) for _ in range(count)]
            p.lay(colour, p.draw(lambda d, to, lines=lines: [d.line([to(a, b), to(a + ln, b + dy)], fill=255, width=3) for a, b, ln, dy in lines], .15) * m * .55)
        p.lay(GRIME, step(y, 22, 34) * .5, .4)
        p.lay(TAR, m * p.patches(.2, 20, 'dirty', edge=.4) * .3, .5)
    elif course == 'top':
        n = p.cloud(16, 'bandworn', octaves=5, rough=.6)
        keep = 1 - step(n, .68, .72)
        p.lay(tone('#6f8a7c'), step(y, 5, 5.2) * step(y, 12.2, 12) * keep * .85, .5)
        if label:
            for row in range(N):
                for col in range(N):
                    text(p, 'B1', col * 32 + 16, row * 32 + 15.5, 11, '#4a504c', anchor='middle', worn=.3, strength=.8)
        _washed(p, 'pillar', count=26, green=0, strength=.4, edge=.02)
    return p


@makes('parking_bumper_column')
def parking_bumper_column(k):
    """The cushion where it does not go on below, the level's colour where it does not go on above; one alone has its cushion."""
    looks = {'side': _pillar('mid'), 'top': _pillar('top'), 'name': _pillar('top', label=True), 'foot': _pillar('foot')}
    tex = {t: f'{k.ns}:block/parking_bumper_column' + ('' if t == 'side' else f'_{t}') for t in looks}
    for t, p in looks.items():
        k.picture(f'textures/block/{tex[t].split("/")[1]}.png', p)
    left = {f: OTHER[UP_RIGHT[f][1]] for f in SIDES}
    all_ = lambda t: [_face(f, t) for f in SIDES]
    parts = [{'when': {'up': True, 'down': True}, 'elements': all_('#side')}, {'when': {'down': False}, 'elements': all_('#foot')}]
    for f in SIDES:
        parts += [{'when': {'up': False, 'down': True, left[f]: on}, 'elements': [_face(f, '#top' if on else '#name')]} for on in (False, True)]
    k.json('models/block/parking_bumper_column.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'textures': {**tex, 'particle': tex['side'], 'up': f'{k.ns}:block/weathered_concrete_up', 'down': f'{k.ns}:block/weathered_concrete_down'},
           'sheets': {t: [N, N] for t in (*looks, 'up', 'down')}, 'elements': [_face('up', '#up'), _face('down', '#down')], 'parts': parts})
    k.state('parking_bumper_column', {'': 'parking_bumper_column'}, False)
    k.json('models/item/parking_bumper_column.json', {'parent': tex['side']})
    k.show('parking_bumper_column', *[('parking_bumper_column', x, y, 0) for x in (0, 1) for y in range(3)], ('parking_bumper_column', 3, 0, 0), ('parking_bumper_column', 3, 1, 0), ('parking_bumper_column', 5, 0, 0))


# --- The hospital --------------------------------------------------------------------------------------------------

GLAZE = Tone('#74766b', '#95978a', '#b1b3a4', '#c5c6b7', '#d6d6c8')
MINT = Tone('#4c5d53', '#677b6f', '#83988b', '#9bada0', '#b3c0b3')


def glazed(p: Paint, w: float, h: float, *key, box=None, tone_: Tone = GLAZE, t: float = .66, grout: float = .07, cracked: float = .014, lost: float = 0, top: float = 0) -> np.ndarray:
    """Glazed tiles {@code w} by {@code h} texels over the sheet, or only where {@code box} is: each fired a little differently,
    lit along its upper edge, set a hair out of true; the joints only a shade darker. {@code lost}: the share that came off."""
    m = np.ones_like(p.x) if box is None else box
    ny = int(np.ceil(p.h / h))
    v_, u_ = p.y - top - .5, p.x - .5                                    # each joint on one texel
    iy, ix = np.floor(v_ / h).astype(int) % ny, np.floor(u_ / w).astype(int) % round(p.w / w)
    c = lambda *a: p.rng('tiles', *key, *a).random((ny, round(p.w / w)))[iy, ix]
    u, v = u_ % w, v_ % h
    new = tone_(np.clip(t + (c(1) - .5) * .13 + (c(2) - .5) * (u / w - .5) * .16 + (.5 - v / h) * .05 + (p.cloud(60, 'broad', *key, octaves=2) - .5) * .12, 0, 1))
    p.lab = p.lab[..., :3] * (1 - m[..., None]) + new * m[..., None]
    p.be('tile', m)
    d = np.minimum(np.minimum(u, w - u), np.minimum(v, h - v))
    line = step(d, .55, .25)
    p.lift(m * step(np.abs(v - 1.05), .6, .15) * (1 - line) * .035, flat=True)
    p.lift(-m * step(np.abs(h - v - 1.0), .6, .15) * (1 - line) * .02, flat=True)
    p.joint(m * line, grout * (.6 + .6 * p.cloud(24, 'grout', *key, octaves=3)))
    k = (c(3) < cracked) * m
    if cracked:
        lean = np.where(c(4) > .5, 1, -1)
        q = np.abs((u - w / 2) * lean * h / w * (.4 + c(5)) + (v - h / 2) + (p.cloud(5, 'split', *key, octaves=2) - .5) * 1.6)
        p.lift(-k * step(q, .6, .2) * .12)
    if lost:
        out = (c(6) < lost) * m
        p.lay(WARM, out * .95, np.clip(.5 + (p.cloud(3, 'bed', *key, octaves=3) - .5) * .4 + .07 * np.sin(v * 2.2) - line * .1, 0, 1))
        p.lift(-np.clip(out - p.shift(out, .9, .9), 0, 1) * .11)
        p.lift(np.clip(p.shift(out, .7, .7) - out, 0, 1) * .05)
    return line * m


BROWN = Tone('#4b3c2b', '#6b563d', '#8b7455')


@once
def _ward_wall(lost: float = 0) -> Paint:
    p = Paint(N, N, 'ward')
    glazed(p, 16, 8, 'white', lost=lost)
    return p


def _ward_dirt(p: Paint) -> None:
    p.lay(BROWN, p.runs('brown', count=9, length=(20, 70), width=(.8, 2.6)) * .34, .5)
    p.lay(GRIME, p.runs('wash', count=14, length=(40, 120), width=(4, 13), soft=2) * .17, .7)
    bloom(p, BROWN, .05, 50, 'damp', inner=.1, rim=.22, wide=.03, t=.6)
    p.lay(GRIME, p.patches(.3, 60, 'haze', edge=.5) * .12, .8)


def ward_wall(lost: float = 0) -> Paint:
    """Hospital tile, 1/2 by 1/4, in straight rows."""
    p = _ward_wall(lost)
    _ward_dirt(p)
    return p


def ward_floor(broken: bool = False) -> Paint:
    """Hard sheet floor in squares of a block: flecked, mopped in arcs for years, then left; a grey path down the ward."""
    p = Paint(N, N, 'ward floor')
    p.fill(GLAZE, .55)
    c = cells(p, 32, 32, 'square')
    p.lift((c(1) - .5) * .028 + (p.cloud(90, 'broad', octaves=2) - .5) * .05 + (p.cloud(24, 'mid', octaves=4) - .5) * .035)
    b, r = worley(p, 1.8, 'fleck')
    p.lift((r(1) - .5) * .035 - (r(2) < .05) * .05)
    if broken:                                          # a corner of the square gone, the screed under it
        n = np.hypot(p.x % 32 - 32 * (c(5) > .5), p.y % 32 - 32 * (c(6) > .5)) - 11 - 15 * c(7) + (p.cloud(12, 'gone', octaves=5) - .5) * 22
        gone = step(n, .4, -.4)
        p.lay(WARM, gone, .5 + (p.cloud(4, 'screed', octaves=3) - .5) * .5)
        p.lift(-np.clip(gone - p.shift(gone, .9, .9), 0, 1) * .12 + np.clip(p.shift(gone, -.8, -.8) - gone, 0, 1) * .05)
    line = np.maximum(p.every(32, .8, 'x', .5), p.every(32, .8, 'y', .5))
    p.joint(line, .06 * (.6 + .8 * p.cloud(20, 'grout', octaves=3)))
    p.lay(BROWN, line * step(p.cloud(40, 'brownjoint', octaves=3), .55, .8) * .4, .4)
    g = p.rng('mop')
    arcs = [(g.random() * Z, g.random() * Z, g.uniform(16, 40), g.uniform(0, 360)) for _ in range(26)]
    m = p.draw(lambda d, to: [d.arc([*to(x - q, y - q), *to(x + q, y + q)], a, a + 100, fill=255, width=6) for x, y, q, a in arcs], .7)
    p.lift(m * .012)
    lines = [(g.random() * Z, g.random() * Z, g.uniform(4, 20), g.random() * 3.1) for _ in range(40)]
    p.lift(-p.draw(lambda d_, to: [d_.line([to(x, y), to(x + np.cos(a) * ln, y + np.sin(a) * ln)], fill=255, width=2) for x, y, ln, a in lines], .15) * .06)
    bloom(p, BROWN, .05, 40, 'dried', inner=.1, rim=.26, wide=.03, t=.6)
    bloom(p, GRIME, .22, 54, 'dirt', inner=.18, rim=.18, wide=.04, t=.8)
    p.lay(DUST, p.patches(.4, 60, 'dust', edge=.6) * .24, .6)
    hair(p, count=2, length=(30, 70), angles=(20, 100, 160), width=.45, depth=.1, fork=.1)
    return p


def ward_risers() -> Paint:
    """The mint tile alone, for a flight of steps."""
    p = Paint(N, N, 'ward')
    glazed(p, 16, 8, 'mint', tone_=MINT, t=.56, grout=.08, cracked=.02)
    _ward_dirt(p)
    p.lay(GRIME, step(p.y % 16, 9, 17) * (.15 + .4 * p.cloud(14, 'foot', octaves=3)), .5)
    return p


def ward_dado(lost: float = 0) -> Paint:
    """The wall's foot: two rows of mint tile under a rounded cap, the white one above running on into the wall."""
    p = _ward_wall()
    y = p.y % 32
    m = step(y, 11.6, 11.8)
    for r in range(N):
        glazed(p, 16, 10.2, 'mint', r, box=m * (p.y // 32 == r), tone_=MINT, t=.56, grout=.08, cracked=.02, lost=lost, top=r * 32 + 11.8)
    cap = step(y, 8.1, 8.3) * step(y, 11.9, 11.7)
    p.lay(MINT, cap, .5 + (cells(p, 16, 32, 'cap')(1) - .5) * .16)
    p.lift(cap * (step(np.abs(y - 9.1), .9, .1) * .1 - step(np.abs(y - 11.2), .9, .1) * .09))
    p.lift(-step(np.abs(y - 12.5), 1.0, .1) * .1)
    p.lift(-cap * p.every(16, .7, 'x') * .08)
    _ward_dirt(p)
    p.lay(GRIME, step(y, 25, 34) * (.25 + .6 * p.cloud(14, 'foot', octaves=3)), .5)
    g = p.rng('scuff')
    lines = [(g.random() * Z, int(g.integers(0, 8)) * 32 + g.uniform(16, 29), g.uniform(4, 20), g.normal(0, .8)) for _ in range(60)]
    p.lift(-p.draw(lambda d, to: [d.line([to(a, b), to(a + ln, b + dy)], fill=255, width=2) for a, b, ln, dy in lines], .15) * .07)
    p.lay(RUST, p.runs('cap', count=12, top=[r * 32 + 11.8 for r in range(8)], length=(6, 18), width=(.7, 1.8)) * .45, .5)
    return p


@makes('clinical_tile', 'clinical_tile_stairs', 'clinical_tile_slab', 'hospital_dado_tile', 'hospital_dado_tile_stairs')
def ward_tile(k):
    _block(k, 'clinical_tile', ward_wall(), ward_floor(), None, edge=_nosing(), odd=('broken', 40, {'side': ward_wall(.5), 'up': ward_floor(True)}), stairs=True, slab=True)
    _block(k, 'hospital_dado_tile', ward_risers(), 'clinical_tile_up', 'clinical_tile', top=ward_dado(), edge='clinical_tile_edge', size={'edge': (4, 4)}, odd=('broken', 18, {'top': ward_dado(.4)}), stairs=True, risers=ward_risers())


def grid_ceiling() -> Paint:
    """Mineral boards a block square lying in a white metal grid: pitted, brown where water stood on them."""
    p = Paint(N, N, 'grid ceiling')
    t = Tone('#6f6e65', '#929186', '#b0aea1', '#c5c2b4', '#d5d2c4')
    p.fill(t, .58)
    c = cells(p, 32, 32, 'board')
    u, v = p.x % 32, p.y % 32
    a = c(2) * 2 * np.pi
    p.lift((c(1) - .5) * .05 + (np.cos(a) * (u / 32 - .5) + np.sin(a) * (v / 32 - .5)) * .03)
    d = np.minimum(np.minimum(u, 32 - u), np.minimum(v, 32 - v))
    pits = p.spots('pits', count=2600, size=(.25, .7), soft=.08) * step(d, 2.6, 3.6)
    p.lift(-pits * .07 * (.5 + p.cloud(20, 'pitwhere', octaves=2)))
    p.lift((p.cloud(2, 'felt', octaves=2) - .5) * .02)
    for k, q in enumerate((.12, .05)):
        bloom(p, BROWN, q, 46, 'ring', k, inner=.2, rim=.5, wide=.04, t=.55)
    # the grid stands lower than the boards and throws a line of shade on them
    p.lift(-step(d, 3.0, 1.4) * .07)
    bar = step(d, 1.35, 1.15)
    p.lay(t, bar, .74 + (p.cloud(30, 'bar', octaves=3) - .5) * .2)
    p.lift(-step(d, .5, .2) * bar * .03)
    p.lay(BROWN, bar * step(p.cloud(26, 'wet', octaves=4), .62, .8) * .6, .6)
    p.lay(GRIME, p.patches(.25, 60, 'smoke', edge=.5) * .16, .8)
    return p


@makes('acoustic_ceiling_tile')
def acoustic_ceiling_tile(k):
    """A hung ceiling. Here and there a board is gone and one looks into the dark over it, or it has been pushed up and lies
    askew: one block in so many, at random, so that no pattern comes of it."""
    _block(k, 'acoustic_ceiling_tile', panel_wall_edge(), 'weathered_concrete_up', grid_ceiling())
    void = Paint(2, 2, 'void').fill('#1d1f1d')
    void.lift((void.cloud(9, 'n', octaves=3) - .5) * .05)
    for y0 in (9, 41):                                  # a duct and a cable up there
        m = void.box(-9, y0, 80, y0 + 7, .4)
        void.lift(m * .07), void.emboss(m, .05, .05)
        void.lift(-m * void.every(8, .8, 'x') * .05)
    void.lay('#33302a', void.box(-9, 24, 80, 25.4, .3)), void.lay('#3a342a', void.box(-9, 27, 80, 28, .3))
    k.picture('textures/block/acoustic_ceiling_tile_void.png', void)
    tex = lambda t: f'{k.ns}:block/{t}'
    base = {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block',
            'textures': {'particle': tex('acoustic_ceiling_tile_down'), 'side': tex('acoustic_ceiling_tile'), 'up': tex('weathered_concrete_up'), 'down': tex('acoustic_ceiling_tile_down'), 'void': tex('acoustic_ceiling_tile_void')},
            'sheets': {**{t: [N, N] for t in ('side', 'up', 'down')}, 'void': [2, 2]}}
    b, h = .7, 6.0                                       # the bar's half width, and how high the space is

    def hole(*more):
        shell = [_face('up', '#up')] + [_face(f, '#side') for f in SIDES]
        ring = [_face('down', '#down', *box) for box in (((0, 0, 0), (16, 16, b)), ((0, 0, 16 - b), (16, 16, 16)), ((0, 0, b), (b, 16, 16 - b)), ((16 - b, 0, b), (16, 16, 16 - b)))]
        inside = [{'from': [b, 0, b], 'to': [16 - b, h, b], 'faces': {'south': {'texture': '#void'}}}, {'from': [b, 0, 16 - b], 'to': [16 - b, h, 16 - b], 'faces': {'north': {'texture': '#void'}}},
                  {'from': [b, 0, b], 'to': [b, h, 16 - b], 'faces': {'east': {'texture': '#void'}}}, {'from': [16 - b, 0, b], 'to': [16 - b, h, 16 - b], 'faces': {'west': {'texture': '#void'}}},
                  {'from': [b, h, b], 'to': [16 - b, h, 16 - b], 'faces': {'down': {'texture': '#void'}}}]
        return {**base, 'elements': shell + ring + inside + list(more)}
    k.json('models/block/acoustic_ceiling_tile_gone.json', hole())
    k.json('models/block/acoustic_ceiling_tile_pushed.json', hole({'from': [b, 1.4, 6.5], 'to': [14.2, 1.4, 16 - b], 'faces': {'down': {'texture': '#down'}}}, {'from': [b, 1.4, 6.5], 'to': [14.2, 2.4, 6.5], 'faces': {'north': {'texture': '#side'}}}))
    k.raw_state('acoustic_ceiling_tile', {'variants': {'': [{'model': tex('acoustic_ceiling_tile'), 'weight': 46}, {'model': tex('acoustic_ceiling_tile_gone')}, {'model': tex('acoustic_ceiling_tile_pushed')}]}})


# --- The laboratory ------------------------------------------------------------------------------------------------

LABWHITE = Tone('#6f7876', '#8f9995', '#acb5b0', '#c0c7c1', '#d2d7d0')
ALLOY = Tone('#474e4f', '#6a7374', '#8d9695', '#aab0ac', '#c6cac4')


def _lab_sheets(p: Paint) -> None:
    """Steel faced panels two blocks wide from floor to ceiling, an aluminium strip over each joint."""
    p.fill(LABWHITE, .56)
    c = cells(p, 64, 256, 'panel')
    u = p.x % 64
    p.lift((c(1) - .5) * .03)
    a = u / 64 + c(2) * .3
    p.lift((step(a, .12, .3) * step(a, .52, .34) * .03 + step(a, .56, .62) * step(a, .74, .68) * .018) + (p.cloud(80, 'broad', octaves=2) - .5) * .035)
    p.lift((p.cloud(10, 'mottle', octaves=2, stretch=3) - .5) * .012)
    p.lay(Tone('#8a7f5f', '#a4987a'), p.patches(.35, 80, 'yellowed', edge=.6) * .16, .6)
    e = np.minimum(u, 64 - u)
    strip = step(e, 2.1, 1.9)
    p.lay(ALLOY, strip, .6 + (p.cloud(20, 'alloy', octaves=3, stretch=3) - .5) * .2)
    p.lift(step(np.abs(u - 1.4), .7, .1) * strip * -.08 + step(np.abs(64 - u - 1.5), .6, .1) * strip * .08)
    p.lift(-step(np.abs(e - 2.5), .7, .15) * .12)


def _lab_dirt(p: Paint) -> None:
    g = p.rng('lab')
    lines = [(g.random() * Z, g.random() * Z, g.uniform(3, 22), g.normal(0, .5)) for _ in range(30)]
    sc = p.draw(lambda d, to: [d.line([to(x, y), to(x + ln * np.cos(a), y + ln * np.sin(a))], fill=255, width=1) for x, y, ln, a in lines], .08)
    p.lift(-sc * .1)
    p.lay(BROWN, p.runs('dried', count=6, length=(16, 60), width=(.8, 2.4)) * .4, .4)
    p.lay(GRIME, p.runs('wash', count=9, length=(40, 120), width=(5, 14), soft=2.4) * .16, .8)
    # what is left of tape and notices
    for k in range(5):
        x, y, w, h = g.random() * Z, g.random() * Z, g.uniform(3, 9), g.uniform(4, 8)
        p.lay(Tone('#8f8871', '#aaa38b'), p.box(x, y, x + w, y + h, .3) * (.18 + .3 * step(p.cloud(3, 'glue', k, octaves=2), .4, .7)), .6)
    p.lay(GRIME, p.patches(.25, 60, 'haze', edge=.5) * .12, .9)


def lab_wall(course: str = 'mid') -> Paint:
    p = Paint(N, N, 'lab wall')
    _lab_sheets(p)
    _lab_dirt(p)
    y = p.y % 32
    if course != 'mid':
        v = y if course == 'top' else 32 - y
        m = step(v, 2.3, 2.1)
        p.lay(ALLOY, m, .6 + (p.cloud(16, 'trim', octaves=3) - .5) * .2)
        p.lift(m * (step(np.abs(v - .7), .6, .1) * (.07 if course == 'top' else -.05)))
        p.lift(-step(np.abs(v - 2.6), .7, .15) * .13)
        if course == 'top':
            p.lay(GRIME, p.runs('trim', count=70, top=[r * 32 + 2.4 for r in range(8)], length=(4, 30), width=(.6, 2)) * .4, .6)
        else:
            p.lay(GRIME, step(v, 11, 2) * (.1 + .3 * p.cloud(14, 'sill', octaves=3)) * (1 - m), .7)
    return p


def lab_dado() -> Paint:
    """The foot of the wall: a grey rubber rail for the trolleys, a faded line, steel below that they have scored anyway."""
    p = Paint(N, N, 'lab wall')
    _lab_sheets(p)
    y = p.y % 32
    low = step(y, 13.9, 14.1)
    p.lay(ALLOY, low, .52 + (p.cloud(5, 'brush', octaves=2, stretch=.2) - .5) * .16 + (p.cloud(40, 'sheen', octaves=2) - .5) * .4)
    p.lay(tone('#5f7f7b'), step(y, 4.1, 4.3) * step(y, 6.3, 6.1) * (1 - step(p.cloud(12, 'line', octaves=4), .72, .78) * .8) * .85, .5)
    rail = step(y, 8.1, 8.3) * step(y, 14.1, 13.9)
    rubber = Tone('#2f3333', '#474c4b', '#626765', '#7d827e')
    p.lay(rubber, rail, .5 + (p.cloud(24, 'rubber', octaves=3) - .5) * .3)
    p.lift(rail * (step(np.abs(y - 9.6), 1.4, .2) * .12 - step(np.abs(y - 13.4), 1.3, .2) * .1))
    p.lift(-step(np.abs(y - 15.0), 1.4, .2) * .17)
    p.lift(-rail * p.every(128, 1.0, 'x', 40) * .12)
    g = p.rng('score')
    lines = [(g.random() * Z, int(g.integers(0, 8)) * 32 + g.uniform(17, 29), g.uniform(8, 46), g.normal(0, .7)) for _ in range(70)]
    sc = p.draw(lambda d, to: [d.line([to(a, b), to(a + ln, b + dy)], fill=255, width=1) for a, b, ln, dy in lines], .08)
    p.lift(-sc * .11), p.lift(p.shift(sc, 0, .5) * .06)
    dents = [(g.random() * Z, int(g.integers(0, 8)) * 32 + 21, g.uniform(4, 8)) for _ in range(9)]
    for x, yy, q in dents:
        dent(p, x, yy, q, .06)
    foot = step(y, 28.4, 28.7)
    p.lay(rubber, foot * .95, .35)
    p.lift(step(np.abs(y - 28.9), .6, .1) * .07)
    p.lay(GRIME, step(y, 22, 33) * (.15 + .4 * p.cloud(14, 'foot', octaves=3)), .5)
    p.lay(BROWN, p.runs('dried', count=14, top=[r * 32 + 14 for r in range(8)], length=(6, 18), width=(.7, 2)) * .4, .4)
    return p


def lab_floor(burst: bool = False) -> Paint:
    """Poured resin, one skin with a sealed joint each four blocks: shine left in patches, wheel tracks, dried spills.
    {@code burst}: in each block a blister burst down to the concrete."""
    p = Paint(N, N, 'lab floor')
    t = Tone('#5f6b66', '#7f8b84', '#9ba69d', '#b1bab0', '#c5ccc1')
    p.fill(t, .5)
    p.lift((p.cloud(100, 'broad', octaves=2) - .5) * .05 + (p.cloud(26, 'mid', octaves=3) - .5) * .025)
    p.lift((p.cloud(1.5, 'fleck', octaves=2) - .5) * .022)
    shine = step(p.cloud(60, 'shine', octaves=3), .55, .8)
    p.lift(shine * .03)
    g = p.rng('wheels')
    for k in range(5):
        x, y, r, a = g.random() * Z, g.random() * Z, g.uniform(60, 220), g.uniform(0, 360)
        w = p.draw(lambda d, to: [d.arc([*to(x - q, y - q), *to(x + q, y + q)], a, a + 60, fill=255, width=6) for q in (r, r + 13)], .25)
        p.lift(-w * (.03 + .04 * p.cloud(16, 'wheel', k, octaves=2)))
    d = np.minimum(np.abs((p.x + 64) % 128 - 64), np.abs((p.y + 64) % 128 - 64))
    p.lay(Tone('#59625f', '#717b76'), step(d, 1.15, .85) * .8, .6)
    p.lift(step(np.abs(d - 1.6), .6, .1) * .03)
    bloom(p, BROWN, .035, 34, 'spill', inner=.13, rim=.34, wide=.03, t=.55)
    bloom(p, GRIME, .2, 60, 'dirt', inner=.18, rim=.2, wide=.03, t=.8)
    c = cells(p, 32, 32, 'burst')
    a = c(1) * np.pi
    u, v = p.x % 32 - 16 - (c(3) - .5) * 5, p.y % 32 - 16 - (c(4) - .5) * 5
    n = np.hypot((u * np.cos(a) + v * np.sin(a)) / (5 + 3 * c(5)), (v * np.cos(a) - u * np.sin(a)) / (3 + 2.5 * c(6))) + (p.cloud(9, 'ragged', octaves=5, rough=.6) - .5) * 2.2
    off = step(n, 1, .9) * step(np.maximum(np.abs(p.x % 32 - 16), np.abs(p.y % 32 - 16)), 15, 14.4) * burst
    p.lay(WARM, off, .42 + (p.cloud(3, 'under', octaves=2) - .5) * .4)
    p.lift(-np.clip(off - p.shift(off, .9, .9), 0, 1) * .14)
    p.lift(np.clip(p.shift(off, -.8, -.8) - off, 0, 1) * .06)
    lines = [(g.random() * Z, g.random() * Z, g.uniform(4, 26), g.random() * 3.1) for _ in range(44)]
    p.lift(-p.draw(lambda d_, to: [d_.line([to(x, y), to(x + np.cos(a) * ln, y + np.sin(a) * ln)], fill=255, width=1) for x, y, ln, a in lines], .1) * .07)
    p.lay(DUST, p.patches(.35, 60, 'dust', edge=.6) * .22, .6)
    return p


def lab_ceiling() -> Paint:
    """Overhead: the same panels laid flat, two blocks square, between alloy strips; each fourth is a filter behind a punched
    plate."""
    p = Paint(N, N, 'lab ceiling')
    p.fill(LABWHITE, .54)
    c = cells(p, 64, 64, 'panel')
    u, v = p.x % 64, p.y % 64
    p.lift((c(1) - .5) * .03 + (p.cloud(80, 'broad', octaves=2) - .5) * .04)
    d = np.minimum(np.minimum(u, 64 - u), np.minimum(v, 64 - v))
    unit = 1.0 * ((p.x // 64).astype(int) % 2 == 0) * ((p.y // 64).astype(int) % 2 == 0)
    inside = unit * step(d, 6.6, 7.0)
    dots = p.every(3.2, 1.3, 'x', soft=.6) * p.every(3.2, 1.3, 'y', soft=.6)
    p.lift(-inside * dots * .16 - inside * .025)
    p.lift(-unit * step(np.abs(d - 6.6), .8, .2) * .1)
    p.lay(GRIME, inside * p.patches(.5, 24, 'filter', edge=.5) * .4, .6)
    strip = step(d, 1.6, 1.4)
    p.lay(ALLOY, strip, .62)
    p.lift(-step(np.abs(d - 2.0), .7, .15) * .12)
    bloom(p, BROWN, .06, 50, 'ring', inner=.14, rim=.4, wide=.03, t=.5)
    p.lay(GRIME, p.patches(.25, 60, 'haze', edge=.5) * .14, .8)
    return p


@makes('cleanroom_wall_panel', 'cleanroom_dado_panel', 'cleanroom_floor_tile')
def laboratory(k):
    _block(k, 'cleanroom_wall_panel', lab_wall(), 'weathered_concrete_up', lab_ceiling(), top=lab_wall('top'), foot=lab_wall('foot'))
    _block(k, 'cleanroom_dado_panel', lab_dado(), 'cleanroom_floor_tile_up', 'cleanroom_wall_panel_down')
    _block(k, 'cleanroom_floor_tile', 'cleanroom_wall_panel', lab_floor(), 'cleanroom_wall_panel_down', odd=('burst', 45, {'up': lab_floor(True)}))


# --- The mall's moving stairs --------------------------------------------------------------------------------------


def _comb(yellow: bool | None = None):
    """A tread, going up to the right: cast grooves the way one rides, shoe dirt down in them, worn bright at the lip."""
    def on(p: Paint):
        g = step(np.abs(p.y % 2 - 1.5), .6, .3)
        p.lift(-g * .09)
        p.lift(step(p.x, 2.4, .3) * .07)
        p.lay(GRIME, g * p.patches(.5, 7, 'shoes', edge=.5) * .5, .5)
        p.lay(tone('#ab8a48'), step(p.x, .85, .65) * (1 - p.patches(.25, 4, 'lip', edge=.1) * .9) * .9, .5)
        if yellow:
            p.lay(tone('#ab8a48'), (1 - p.patches(.2, 4, 'rim', edge=.1) * .9) * .9, .5)
    return on


def _riser(p: Paint):
    p.lift(-step(np.abs(p.x % 2 - 1.5), .6, .3) * .075)
    p.lift((.5 - p.y / p.h) * .08)
    p.lay(GRIME, step(p.y, p.h * .45, p.h) * .4, .4)


def _truss(way: int):
    """The painted sheet that hides the escalator's works, on a slope: the rain on it runs straight down, so across the sheet
    ({@code way}: to which side), and has eaten its lower edge."""
    def on(p: Paint):
        at = ((p.x - way * p.y) * SS).astype(int)
        n, m = p.cloud(3.2, 'streak', octaves=3)[0][at % p.W], p.cloud(9, 'long', octaves=2)[0][at % p.W]
        p.lay(GRIME, step(n, .5, .95) * step(p.y, 3 + p.h * 1.1 * m, 1) * .5, .5)
        p.lay(RUST, step(p.cloud(6, 'brown', octaves=2)[0][at % p.W], .7, .95) * step(p.y, p.h * (.4 + m), 2) * .5, .5)
        p.lay(GRIME, step(p.y, p.h * .35, p.h) * .3, .7)
        low = step(p.h - p.y, 6, 0) + step(np.minimum(p.x, p.w - p.x), 2.4, .4) * .4
        rust_at(p, low, .13, 9, strength=.8, mask=step(low, 0, .3))
        p.lift(-step(np.abs(p.x - .5), .7, .2) * .16)
        p.lift(step(np.abs(p.y - .6), .7, .2) * .08 - step(np.abs(p.y - 2.2), .8, .3) * .12)
    return on


def _baluster(state: str):
    """A pane of the balustrade, mostly not there: bands of light across it, dust in its foot, a bright cut edge. {@code state}:
    'whole', 'cracked' (from a blow, it holds) or 'broken' (what stands in the channel and hangs at the posts)."""
    def on(p: Paint):
        p.fill(tone('#94aaa6'), .55)
        d = (p.x + p.y * 1.0) % 37
        gleam = np.maximum(step(d, 8, 8.3) * step(d, 14.4, 14), step(d, 17, 17.2) * step(d, 18.8, 18.5))
        film = step(p.h * .1 + p.h * .3 * p.cloud(15, 'film', octaves=2) ** 2 - (p.h - p.y), 0, .4)
        p.lay('#8b9489', film)
        rim = np.maximum(step(p.y, 1, .8), step(p.h - p.y, .9, .7))
        p.lay('#b9c8c1', rim)
        keep = np.maximum(np.maximum(gleam, film), rim)
        if state == 'cracked':
            r = p.rng('crack')
            cx, cy, a, lines = p.w * .62, p.h * .4, r.random() * 6.3, []
            for i in range(9):
                a, n, q = a + .45 + r.random() * .5, r.uniform(6, 22), [(cx, cy)]
                for j in range(3):
                    b = a + r.normal(0, .2)
                    q.append((q[-1][0] + np.cos(b) * n / 3, q[-1][1] + np.sin(b) * n / 3))
                lines.append(q)
            m = np.maximum(p.draw(lambda d, to: [d.line([to(*c) for c in q], fill=255, width=4) for q in lines]), p.disc(cx, cy, 1.6))
            p.lay('#c0cdc6', m)
            keep = np.maximum(keep, m)
        if state == 'broken':
            n = p.cloud(6.5, 'teeth', octaves=4, rough=.62)
            left = np.maximum(step(n * 9 + 2.0 - (p.h - p.y), 0, .3), step(n * 8 + 6 - p.x - p.y * .55, 0, .3))
            left = np.maximum(left, step(n * 8 + 4 - (p.w - p.x) - (p.h - p.y) * .5, 0, .3))
            p.lay('#c3d0c9', np.clip(left - p.shift(left, -.7, .7), 0, 1) + np.clip(left - p.shift(left, .7, .7), 0, 1))
            keep = left
        p.cut(1 - step(keep, .3, .5))
    return on


def _escalator(kind: str, rails: bool = True) -> Solid:
    s = Solid(f'escalator_{kind}{"" if rails else "_bare"}', ground=False, dirt=.7)
    al, sheet = 'plastic:#858b88', 'plastic:#aaa28f'

    def flight(x0, y, z0=0.0, z1=16.0, x1=16.0):
        """One step: its body, and the tread in a middle and two rims, the outer one yellow."""
        low = y - 8
        s.box((x0, low, z0), (x1, y - .6, z1), {'west': al, 'all': sheet}, {'west': _riser})
        a, b = z0 + (2 if z0 == 0 else 0), z1 - (2 if z1 == 16 else 0)
        s.box((x0, y - .6, a), (x1, y, b), {'west': 'brass', 'all': al}, {'up': _comb()})
        for z, zz, side in ((0, 2, 'north'), (14, 16, 'south')):
            if (side == 'north' and z0 > 0) or (side == 'south' and z1 < 16):
                continue
            for on in (False, True):
                with s.only(**{side: on}):
                    s.box((x0, y - .6, z), (x1, y, zz), {'west': 'brass', 'all': al}, {'up': _comb(not on)})
    if kind == 'straight':
        flight(0, 8, x1=8), flight(8, 16)
        s.box((8, 0, 0), (16, 8, 16), sheet)
    elif kind == 'inner':
        flight(0, 8), flight(8, 16), flight(0, 16, 8, 16, 8)
    else:
        flight(0, 8), flight(8, 16, 8, 16)
    if not rails or kind != 'straight':
        return s
    half = 8 * 2 ** .5
    a, b = 8 - half, 8 + half                           # from joint to joint along the slope; its height is counted from it
    for side, z in (('north', 0), ('south', 16)):
        w, inner = (1, 'south') if side == 'north' else (-1, 'north')

        def bar(x0, x1, y0, y1, out, in_, mat, **kw):
            zz = sorted((z + w * out, z + w * in_))
            s.box((x0, y0, zz[0]), (x1, y1, zz[1]), mat, **kw)
        with s.only(**{side: False}), s.turned(('z', 45, (8, 16, 0))):
            bar(a, b, 6.6, 18.2, -.4, .9, {side: sheet, inner: 'steel', 'all': 'zinc'}, on={side: _truss(-w), inner: lambda p: (scratch(p, 4, 9, 20, 6), scratch(p, 26, 14, 40, 9))})
            bar(a, b, 18.2, 19, -.15, .65, 'zinc', skip=('down',))
            bar(a, b, 26, 26.7, -.1, .6, 'zinc', skip=('up',))
            bar(a, b, 26.7, 28, -.6, 1.1, 'rubber')
            for x0, x1 in ((a, a + .4), (b - .4, b)):   # half a post at each joint: whole where it goes on, a clean end where not
                bar(x0, x1, 19, 26, -.05, .55, 'zinc', skip=('up', 'down'))
            for x0, x1 in ((a - .12, a + .9), (b - .9, b + .12)):   # the belt comes round and down
                bar(x0, x1, 25, 26.7, -.45, .95, 'rubber', skip=('up',))
            y = z + w * .25
            for k, state in enumerate(('whole', 'broken', 'whole', 'cracked')):
                with s.only(every=('x', 4, (k + 2 * (w < 0)) % 4)):
                    s.quad([(a + .4, 26, y), (a + .4, 19, y), (b - .4, 19, y), (b - .4, 26, y)], 'glass', on=_baluster(state), both=True)
    return s


@makes('escalator_stairs')
def escalator_stairs(k):
    """Stopped years ago: grooved steps between two balustrades, each a painted sheet with a pane and a rubber belt on it. They stand
    on the lane that has none beside it; of four panes one is gone and one starred."""
    for kind in ('straight', 'inner', 'outer'):
        k.solid('escalator_stairs' + ('' if kind == 'straight' else f'_{kind}'), _escalator(kind))
    k.solid('escalator_stairs_hung', _escalator('straight', rails=False))
    v = k._stairs('escalator_stairs')
    for key, one in v.items():
        if 'half=top' in key and 'straight' in key:
            one['model'] += '_hung'
    k.raw_state('escalator_stairs', {'variants': v})
    k.item('escalator_stairs', _escalator('straight'), 'escalator_stairs')
    st = 'escalator_stairs[facing=south,half=bottom,shape=straight]'
    k.show('escalator_stairs', *[(st, x, y, y) for x in (0, 1) for y in range(6)], *[('mall_cladding_ivory', x, y, z) for x in (0, 1) for z in range(1, 6) for y in range(z)])


# --- The old magic's pipe ------------------------------------------------------------------------------------------


def _conduit(state: str) -> Solid:
    """A riser of thick glass in a cage of copper: bands on the block's joint and at its middle, four stays, a column of
    something pale and violet inside. Off it is only dark glass; broken the glass is burst and the inside a black crust."""
    s = Solid(f'magitech_conduit_{state}', along='y', ground=False)
    c = (8, 8)

    def old(p):
        """Copper gone brown, green where the wet stood on it."""
        p.lay(Tone('#33271f', '#54412f', '#776048', '#94805f'), .62, .4 + (p.cloud(7, 'brown', octaves=4) - .5) * .7)
        p.lay(Tone('#40574e', '#5f7a6d', '#84998a'), step(p.cloud(8, 'green', octaves=5, rough=.6) + step(p.y, p.h - 1.6, p.h) * .14, .6, .74) * .6, .5)

    def rivets(p):
        old(p)
        p.lift(p.every(max(p.w / 2, 1), .9, 'x', p.w / 4, soft=.3) * step(np.abs(p.y - p.h / 2), .6, .3) * .12)
    with s.only(down=False):
        s.cyl('y', c, 4, 0, 1.6, 'iron')
        s.cyl('y', c, 3.6, 1.6, 2.4, 'copper', on=old, cap=old)
    with s.only(up=False):
        s.cyl('y', c, 4, 14.4, 16, 'iron')
        s.cyl('y', c, 3.6, 13.6, 14.4, 'copper', on=old, cap=old)
    with s.only(down=True):
        s.cyl('y', c, 3.7, 0, 1.3, 'copper', caps=(False, True), on=rivets, cap=old)
    with s.only(up=True):
        s.cyl('y', c, 3.7, 14.7, 16, 'copper', caps=(True, False), on=rivets, cap=old)
    s.cyl('y', c, 3.5, 7, 9, 'copper', on=rivets, cap=old)
    for x, z in ((4.9, 4.9), (11.1, 4.9), (4.9, 11.1), (11.1, 11.1)):
        if state == 'broken' and (x, z) == (11.1, 4.9):
            s.tube([(x, 0, z), (x, 4.6, z), (x + .5, 6.2, z - .7)], .42, 'copper')
            continue
        s.box((x - .4, 0, z - .4), (x + .4, 16, z + .4), 'copper', old)
    # a gauge on its front, on the band
    s.box((6.5, 6.3, 3.4), (9.5, 9.7, 4.7), 'iron', {'north': lambda p: (p.lay('#b9b4a0', p.disc(p.w / 2, p.h / 2, 2.1, .2)), p.lift(-p.draw(lambda d, to: d.line([to(p.w / 2, p.h / 2), to(p.w / 2 + (1.4 if state == 'on' else -1.4), p.h / 2 + (-1 if state == 'on' else 1))], fill=255, width=4), .1) * .5))}, detail=2)
    if state == 'broken':
        def burst(p):
            n = p.cloud(6, 'burst', octaves=4)
            d = np.minimum(p.y, p.h - p.y)
            keep = step(n * 7 + .6, d - .2, d + .2)
            p.cut(1 - keep), p.lift(np.abs(keep - p.shift(keep, .5, .5)) * .2), p.lay('#4b4358', keep * .5)
        for y0, y1 in ((0, 7), (9, 16)):
            for i in range(8):                                          # thick, and seen from within where the near side is gone
                (xa, za), (xb, zb) = ((8 + 2.9 * np.cos(q), 8 + 2.9 * np.sin(q)) for q in (np.pi * (i + .5) / 4, np.pi * (i + 1.5) / 4))
                s.quad([(xb, y1, zb), (xb, y0, zb), (xa, y0, za), (xa, y1, za)], 'glass', burst, both=True, name=f'glass {i}')
        crust = Tone('#1f1c22', '#34303a', '#524b59', '#766d7c')
        cr = lambda p: (p.lay(crust, 1, .1 + p.cloud(3, 'crust', octaves=4) * .8), p.lay('#75668f', step(p.cloud(5, 'vein', octaves=3), .72, .8) * .6))
        s.cyl('y', c, 1.5, .3, 4.4, 'iron', sides=6, r2=.8, on=cr, cap=cr)
        s.cyl('y', c, .8, 10.6, 15.7, 'iron', sides=6, r2=1.5, on=cr, cap=cr)
        s.tube([(8.4, 10.8, 7.8), (8.9, 9.6, 7.0), (9.8, 5.6, 6.0), (9.4, 3.6, 5.2)], .3, 'rubber')
        return s
    live = state == 'on'

    def core(p):
        """Slow threads that rise and cross behind the eight flats of the glass."""
        u = (p.x / p.w * 8) % 1 - .5
        n = p.cloud(4.4, 'thread', octaves=4, rough=.6, stretch=3)
        th = step(np.abs(n - .5), .06, .01)
        if live:
            p.lay(Tone('#6d6180', '#9185a3', '#b5aac2', '#d3cbd8', '#efebec'), 1, np.clip(.4 + (n - .5) * 1.1 + th * .5, 0, 1))
        else:
            p.lay(Tone('#24222c', '#36333f', '#4d4957', '#6c6775'), 1, np.clip(.36 + (n - .5) * .6 + th * .1, 0, 1))
        p.lift(step(np.abs(u), .5, .36) * (-.03 if live else -.05) + step(np.abs(u + .2), .12, .04) * (.05 if live else .1))
        d = np.minimum(p.y, p.h - p.y)
        p.lay(GRIME, step(d, 1.8, 0) * .45, .2)
    for y0, y1 in ((0, 7), (9, 16)):
        s.cyl('y', c, 2.8, y0, y1, 'glow:#c4bbd0' if live else 'glass', caps=(False, False), on=core, lit=12 if live else 0, shade=not live)
    return s


@makes('magitech_conduit')
def magitech_conduit(k):
    looks = {f'state={v}': _conduit(v) for v in ('on', 'off', 'broken')}
    for s in looks.values():                            # the rims of the bands: too narrow for the test of what is hidden
        for pa in s.patches:
            pa.keep = pa.keep or ' end ' in pa.name
    k.states('magitech_conduit', looks)
