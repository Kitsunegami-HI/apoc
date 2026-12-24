"""Stone out in the country, and the ground between: rock, walls laid dry, the dressed stone of a shrine, flagstones, moss,
earth a slope let go of, a boulder, loose stones.

Every stone is one shape with a few flat faces, each of them light or dark as it looks to the sky ({@link pieces}); between
them it is black, and moss sits where water stays. What a wall ends in (turf and stones on its top, earth at its foot) is a
cut-out laid over the wall itself, so that the stones under it go on. Steps are stones of their own that stand a little out
of line ({@link _steps}).
"""
from __future__ import annotations

import math

import numpy as np

from .. import materials
from ..few import fresh
from ..solid import Mat, Solid, num
from ..surface import SS, Paint, Tone, seed_of, step
from . import makes
from .nature import BROWN, CUSHION, EARTH, FRINGE, GRASS, RED, SEDGE, SIDE, STRAW, SWARD, TWIG, LICHEN, _litter, _tussock, fibres, pebbles, ragged, save_kit, sward

# Weathered stone, green in its shade and warm in its light; never the blue grey of a fresh break.
ROCK = Tone('#33332d', '#4b4b43', '#626259', '#797970', '#919085', '#a8a699', of='stone')
FIELD = Tone('#35332c', '#4e4b41', '#686459', '#827d70', '#9b9687', '#b1ab9b', of='stone')
GRANITE = Tone('#3c3d36', '#56574e', '#707166', '#8a8b7f', '#a3a396', '#b9b8aa', of='stone')
SUBSOIL = Tone('#3f3428', '#5a4b3b', '#74614c', '#8b745a', '#a08a6e', '#b5a287', of='soil')
GAP = Tone('#1f1f1a', '#2c2b24', '#3a382f', of='soil')            # what one sees between two stones
MOULD = Tone('#2c2e20', '#3e4230', '#525841', '#697052', '#828766', of='moss')       # moss in the shade: the darker half of CUSHION
SIDES = ('north', 'south', 'west', 'east')
LIGHT = np.array((-.36, -.74, .57))                                     # where the light comes from, in a sheet's own right, down and out


def materials_once(fn):
    kept = []

    def again():
        if not kept: kept.append(fn())
        return kept[0]
    return again


def pieces(p: Paint, key: str, wide: float, high: float, vary: float = .3, square: float = 2.6, jitter: float = .7, warp: float = 2.0, lean: float = 0.0, faces: int = 4, steep: float = .8,
           sites: list | None = None):
    """The sheet as stones about {@code wide} by {@code high} texels, no two of a size ({@code vary}), that fit against each other; {@code square}: how
    boxy they are, {@code lean}: how far they slant. Gives: how far (texels) each place is from the edge of its stone, how much light its face of the stone
    takes (0 to 1), how near it is to an edge between two of those faces, and a function for each stone's own 0..1."""
    nx, ny = max(2, round(p.w / wide)), max(2, round(p.h / high))
    cw, ch = p.w / nx, p.h / ny
    r = p.rng('pieces', key)
    if sites is None:
        push = r.random(ny)
        sites = [((i + .5 + push[j] + (r.random() - .5) * jitter) * cw % p.w, (j + .5 + (r.random() - .5) * jitter) * ch, math.exp(r.normal(0, vary)), math.exp(r.normal(0, vary * .5))) for j in range(ny) for i in range(nx)]
    n = len(sites)
    x = p.x + (p.cloud(19, key, 'wx', octaves=3) - .5) * 2 * warp + (p.cloud(5, key, 'rx', octaves=2) - .5) * warp * .6
    y = p.y + (p.cloud(19, key, 'wy', octaves=3) - .5) * 2 * warp + (p.cloud(5, key, 'ry', octaves=2) - .5) * warp * .6
    one, two, who = np.full_like(x, 1e9), np.full_like(x, 1e9), np.zeros(x.shape, int)
    u, v = np.zeros_like(x), np.zeros_like(x)
    for k, (sx, sy, a, b) in enumerate(sites):
        dy = (y - sy + p.h / 2) % p.h - p.h / 2
        dx = (x - sx + lean * dy + p.w / 2) % p.w - p.w / 2
        du, dv = dx / (cw * .5 * a * b), dy / (ch * .5 * a / b)
        d = (np.abs(du) ** square + np.abs(dv) ** square) ** (1 / square)
        near = d < one
        two = np.where(near, one, np.minimum(two, d))
        one, who = np.where(near, d, one), np.where(near, k, who)
        u, v = np.where(near, du, u), np.where(near, dv, v)
    size = np.array([min(cw, ch) * .5 * s[2] for s in sites])[who]
    edge = (two - one) * .5 * size
    # Its faces: planes that fall away to all sides from somewhere near its middle; the lowest of them is the one that shows.
    turn = r.random((n, 1)) * 6.283 + (np.arange(faces) + r.uniform(-.3, .3, (n, faces))) * 6.283 / faces
    fall = steep * r.uniform(.25, 1.1, (n, faces))
    gx, gy, c = np.cos(turn) * fall, np.sin(turn) * fall, r.uniform(.0, .5, (n, faces))
    gx, gy, c = np.c_[gx, r.normal(0, .16, n)], np.c_[gy, r.normal(-.05, .16, n)], np.c_[c, np.full(n, .0)]        # and the flat one between them
    low, next_, light = np.full_like(x, 1e9), np.full_like(x, 1e9), np.zeros_like(x)
    for j in range(faces + 1):
        h = c[who, j] - (gx[who, j] * u + gy[who, j] * v)
        shine = ((gx[:, j] * LIGHT[0] + gy[:, j] * LIGHT[1] + LIGHT[2]) / np.sqrt(gx[:, j] ** 2 + gy[:, j] ** 2 + 1))[who]
        near = h < low
        next_ = np.where(near, low, np.minimum(next_, h))
        low, light = np.where(near, h, low), np.where(near, shine, light)
    ridge = step((next_ - low) * size, 1.0, .2)
    return edge, np.clip(light, 0, 1), ridge, lambda *k: p.rng('own', key, *k).random(n)[who]


def mossy(p: Paint, mask, key: str, tn: Tone = CUSHION, t: float = .5, strength: float = .94, cell: float = 6.5) -> np.ndarray:
    """Moss where the mask is: low cushions grown into each other, light on their heads and dark where they meet, its rim soft and thin. Gives where it lies."""
    n = p.cloud(cell, 'moss', key, octaves=2, rough=.45)
    rag = p.cloud(3.2, 'moss rim', key, octaves=3)
    m = step(np.asarray(mask) + (n - .5) * .5 + (rag - .5) * .3, .44, .56)
    p.lift(-np.clip(p.shift(m, .3, 1.2) - m, 0, 1) * .11)
    slope = np.clip(n - p.shift(n, 1.2, 2.2), -.35, .35)
    p.lay(tn, m * strength, np.clip(t + (n - .5) * .3 + slope * 1.1 + (p.cloud(1.7, 'pile', key, octaves=2) - .5) * .16, 0, 1), up=.4)
    return m


def ledges(p: Paint, edge, key: str, where, deep: float = 5.5, tn: Tone = CUSHION, t: float = .52) -> None:
    """Moss that sits on the upper rim of stones and comes a little way down their faces."""
    n = p.cloud(9, 'down', key, octaves=3)
    rim_ = np.zeros_like(edge)
    for d in (1.5, 3, 4.5, 6):                                          # how near above it is another stone
        rim_ = np.maximum(rim_, step(p.shift(edge, 0, d), .9, .1) * (1 - d / 9))
    mossy(p, rim_ * step(deep * (.3 + n) - edge, -1, 1.5) * where * 1.25, 'ledge ' + key, tn, t, cell=4.5)


def gaps(p: Paint, edge, key: str, least: float = .4, most: float = 1.7, dark: float = .34, cell: float = 13, deep: float = 1.6) -> np.ndarray:
    """The dark between stones: here a line, there a hole."""
    gap = least + (most - least) * p.cloud(cell, 'gape', key, octaves=3) ** 1.7
    open_ = step(edge, gap + .35, gap - .25)
    p.lay(GAP, open_ * .96, dark)
    p.raise_(-open_ * deep)
    return open_


def worn(p: Paint, edge, light: float = .12, dark: float = .13, wide: float = 2.6) -> None:
    """Stones round at the rim: lit along their upper edge, in shade along the lower one."""
    top = step(edge, 0, wide)
    p.lift(np.clip(top - p.shift(top, .2, 1.3), 0, 1) * light - np.clip(top - p.shift(top, -.3, -1.5), 0, 1) * dark)


def hue(p: Paint, own, by: float = .0018) -> None:
    """One stone browner, one greener than the next; none bluer. A little of it goes a long way: beside a brown one a grey one looks blue."""
    p.lab[..., 1] += (own - .8) * by
    p.lab[..., 2] += own * by


def wet(p: Paint, key: str, count: int, strength: float = .4, length=(30, 120), width=(3, 13), xs=None, top=None) -> None:
    """Where water runs down a face: dark, a little green."""
    p.lay(Tone('#34372c', '#4a4e40', of='damp'), p.runs('wet', key, count=count, length=length, width=width, soft=2.2, xs=xs, top=top) * strength, .5)


def roots(p: Paint, key: str, count: int, length=(14, 60), width=(.8, 1.9), down: float = .5, tn: Tone = TWIG, t: float = .5, top=None) -> np.ndarray:
    """Roots that have found the joints, thinner towards their ends."""
    r = p.rng('roots', key)
    lines = []
    for _ in range(count):
        x, y = r.random() * p.w, r.random() * p.h if top is None else r.uniform(*top)
        a, left, w = 1.57 + r.normal(0, .5) if down else r.random() * 6.283, r.uniform(*length), r.uniform(*width)
        whole = left
        while left > 0:
            q = a + r.normal(0, .35)
            a = q + (1.57 - q) * down * .25
            x1, y1 = x + math.cos(a) * 2.6, y + math.sin(a) * 2.6
            lines.append((x, y, x1, y1, max(.55, w * (.35 + .65 * left / whole))))
            x, y, left = x1, y1, left - 2.6
    m = p.draw(lambda d, to: [(d.line([to(a, b), to(c, e)], fill=255, width=max(2, round(w * SS))), d.ellipse([*to(a - w / 2, b - w / 2), *to(a + w / 2, b + w / 2)], fill=255)) for a, b, c, e, w in lines])
    p.lift(-np.clip(p.shift(m, .5, .9) - m, 0, 1) * .13)
    p.lay(tn, m * .95, t, up=.5)
    p.lift(np.clip(m - p.shift(m, .4, .5), 0, 1) * .1)
    return m


def field_wall(p: Paint) -> None:
    """Field stones laid without mortar, moss in the joints that stay wet, a root here and there."""
    edge, light, ridge, own = pieces(p, 'wall', 22, 16, .3, 2.7, .66, 1.7, faces=4, steep=.6)
    p.fill(FIELD, np.clip(.5 + (own(1) - .5) * .2 + (light - .56) * .62, 0, 1))
    hue(p, own(2))
    p.lift(ridge * .03 * step(edge, .8, 2), flat=True)
    p.lift((p.cloud(4.5, 'grain', octaves=3) - .5) * .06, flat=True)
    p.lift((p.cloud(60, 'broad', octaves=2) - .5) * .05, flat=True)
    worn(p, edge, .1, .11)
    gaps(p, edge, 'wall', .3, 1.5)
    wet(p, 'wall', 7, .3)
    damp = step(p.cloud(40, 'damp', octaves=3), .42, .72)
    ledges(p, edge, 'wall', damp)
    mossy(p, step(edge, 2.6, .4) * damp * step(p.cloud(12, 'some', octaves=3), .4, .7) * .85, 'joints', MOULD, .5, cell=4)
    roots(p, 'wall', 5, (20, 60), (.8, 1.5))


def field_top(p: Paint) -> None:
    """What a wall of them ends in, seen from above: flat stones, earth and moss between."""
    edge, light, ridge, own = pieces(p, 'top', 30, 22, .2, 2.7, .5, 1.6, faces=3, steep=.22)
    p.fill(FIELD, np.clip(.6 + (own(1) - .5) * .18 + (light - .57) * .5, 0, 1))
    hue(p, own(2))
    p.lift((p.cloud(5, 'grain', octaves=3) - .5) * .06, flat=True)
    worn(p, edge, .06, .1, 2)
    gaps(p, edge, 'top', .8, 3.6, .55, deep=1)
    mossy(p, np.maximum(step(edge, 4.5, .4) * .75, p.patches(.2, 22, 'cushions', edge=.12)) * step(p.cloud(26, 'some', octaves=3), .2, .6), 'top', CUSHION, .5)
    pebbles(p, 'grit', 90, (.5, 1.2), t=(.1, .7), shadow=.07)


def rock_face(p: Paint) -> None:
    """A cliff: great slanting blocks that split again, ledges with light on them, black joints, water down from some."""
    edge, light, ridge, own = pieces(p, 'cliff', 74, 88, .22, 3.6, .7, 4.5, lean=.26, faces=5, steep=.95)
    small, light2, ridge2, own2 = pieces(p, 'again', 34, 40, .3, 3.2, .8, 3, lean=.3, faces=3, steep=.75)
    split = own(3) > .3
    p.fill(ROCK, np.clip(.5 + (own(1) - .5) * .12 + (np.maximum(light, .3) - .55) * .5 + np.where(split, (light2 - .55) * .36 + (own2(1) - .5) * .12, 0), 0, 1))
    hue(p, own(2))
    p.lift((p.cloud(9, 'grain', octaves=4, stretch=1.8) - .5) * .07, flat=True)
    p.lift(ridge * .045 * step(edge, 1, 3) + np.where(split, ridge2 * .03 * step(small, .8, 2), 0), flat=True)
    inner = np.where(split, small, 99)
    worn(p, np.minimum(edge, inner + .5), .11, .13, 3)
    line = step(inner, .75, .25)
    p.joint(line * step(p.cloud(20, 'shut', octaves=2), .2, .5), .19, .7)
    gaps(p, edge, 'cliff', .5, 2.4, .42, 24)
    for i in range(16):                                                 # lesser cracks, along the grain of it
        r = p.rng('crack', i)
        p.lift(-p.crack(r.random() * p.w, r.random() * p.h, r.uniform(10, 34), float(r.choice((75, 80, 100, 10, 165))), i, width=.7, wander=.22, fork=.06) * .13)
    wet(p, 'cliff', 7, .42, (60, 150), (5, 18))
    ledges(p, edge, 'cliff', step(p.cloud(30, 'some', octaves=3), .36, .6), 8)
    mossy(p, step(edge, 2.6, .4) * step(p.cloud(18, 'deep', octaves=3), .5, .75) * .8, 'joints', MOULD, .45)


def rock_top(p: Paint) -> None:
    """The same rock where it lies open to the sky: worn flatter, moss in its hollows, grit."""
    edge, light, ridge, own = pieces(p, 'open', 58, 52, .26, 2.8, .75, 5, lean=.12, faces=5, steep=.4)
    p.fill(ROCK, np.clip(.6 + (own(1) - .5) * .12 + (light - .57) * .62, 0, 1))
    hue(p, own(2))
    p.lift((p.cloud(8, 'grain', octaves=4) - .5) * .07, flat=True)
    p.lift(ridge * .03 * step(edge, 1, 3), flat=True)
    worn(p, edge, .06, .1, 2.4)
    gaps(p, edge, 'open', .4, 2.4, .4, 20)
    for i in range(9):
        r = p.rng('crack', i)
        p.lift(-p.crack(r.random() * p.w, r.random() * p.h, r.uniform(16, 44), r.random() * 360, i, width=.7, wander=.3, fork=.1) * .12)
    low = step(edge, 5, .4)
    mossy(p, np.maximum(low * .7, p.patches(.22, 26, 'hollows', edge=.12)) * step(p.cloud(30, 'some', octaves=3), .3, .6), 'open', CUSHION, .5)
    pebbles(p, 'grit', 120, (.5, 1.3), t=(.2, .8), shadow=.07)


# --- What a wall ends in ------------------------------------------------------------------------------------------------


def hang(p: Paint, key: str, line, count: int, long, tn: Tone = SWARD, t=(.16, .7), stand: float = .15, bend: float = .3, straw: float = .1) -> None:
    """Blades from an edge ({@code line}: its height at each column), most down over it, a few up."""
    r = p.rng('hang', key)
    some_ = p.cloud(17, 'long', key, octaves=3)[0]
    for band in range(9):
        f, some = band / 8, []
        for _ in range(count // 9):
            x = r.random() * p.w
            c = some_[int(x * SS) % p.W]
            up = r.random() < stand
            z = r.uniform(*long) * (.35 + 1.1 * step(c, .3, .75)) * (1 - .3 * f) * (.45 if up else 1)
            if z < 1.2: continue
            y = line(x) + r.uniform(-1, 1) + (0 if up else r.uniform(0, 3) * c)
            b = r.normal(0, bend) * z
            some.append((x, y, x + b * .3, y + (-z if up else z) * .55, x + b, max(.4, min(p.h - .5, y + (-z if up else z))), r.uniform(.42, .72)))
        m = p.draw(lambda d, to: [d.polygon([to(x - w, y), to(mx - w * .8, my), to(tx, ty), to(mx + w * .8, my), to(x + w, y)], fill=255) for x, y, mx, my, tx, ty, w in some])
        p.lift(-np.clip(p.shift(m, .5, .6) - m, 0, 1) * .13)
        p.lay(STRAW if r.random() < straw else tn, m, np.clip(t[0] + (t[1] - t[0]) * f + r.uniform(-.08, .08) - np.clip(p.y, 0, 24) * .008, 0, 1))
        p.alpha = np.maximum(p.alpha, m)


@materials_once
def lip() -> Paint:
    """Turf that comes over the edge of a wall or a cliff and hangs down it: moss first, then grass; here a hand deep, there only a rim."""
    p = Paint(8, 1, 'stone lip')
    h = moss_bed(p, 'lip', .54)
    n = p.cloud(30, 'deep', octaves=3)[:1]
    far = 2 + 11 * step(n, .25, .9) + 6 * (p.cloud(6, 'rag', octaves=3) - .5) * (.4 + n) + np.clip(h, 0, 1.4) * 2
    m = step(p.y, far + .4, far - .4)
    p.lift(-step(p.y, far - 4, far - 1) * .1 - step(p.y, 2, 9) * .03, flat=True)
    p.cut(1 - m)
    hang(p, 'grass', lambda x: 1, 190, (5, 17), t=(.16, .62), straw=.03)
    p.cut(p.y > 24)
    return p


@materials_once
def foot() -> Paint:
    """Where a wall stands in the ground: earth washed against it, moss, grass that leans on it."""
    p = Paint(8, 1, 'stone foot')
    n = p.cloud(34, 'high', octaves=3)[:1]
    up = 32 - p.y
    high = .6 + 9 * step(n, .3, .95) + 4 * (p.cloud(5, 'rag', octaves=3) - .5) * (.3 + n)
    p.fill(EARTH, np.clip(.4 + (p.cloud(4, 'clod', octaves=3) - .5) * .6, 0, 1))
    m = step(up, high + .4, high - .4)
    pebbles(p, 'chips', 40, (.8, 2.2), t=(.3, .9), where=m)
    p.alpha = m
    g = p.cloud(26, 'green', octaves=3)[:1]
    q = Paint(8, 1, 'stone foot', 'moss')
    h = moss_bed(q, 'foot', .5)
    top = 1 + 12 * step(g, .5, .95) * (.5 + p.cloud(7, 'crown', octaves=3)[:1])
    c = step(up - np.clip(h, 0, 1.4) * 2.4, top + .4, top - .4) * step(g, .45, .52)
    p.lift(-np.clip(p.shift(c, .3, 1.2) - c, 0, 1) * .1)
    p.lab = p.lab * (1 - c[..., None]) + q.lab * c[..., None]
    p.alpha = np.maximum(p.alpha, c)
    hang(p, 'grass', lambda x: 32, 230, (6, 23), stand=1, bend=.22, t=(.18, .62))
    p.cut(p.y < 6)
    return p


# --- The dressed stone of a shrine ----------------------------------------------------------------------------------------


def slabs(p: Paint, rows: list[tuple[float, float, list[float]]], soft: float = 2.2, wander: float = .8):
    """Dressed stones in rows ({@code (from, to, [where one ends and the next begins])}, in texels): how far each place is from the edge of its stone, where in
    it (0 to 1, across and down), a number for each stone, and how many there are. Their corners are worn round."""
    x = p.x + (p.cloud(14, 'wx', octaves=3) - .5) * wander * 2
    y = p.y + (p.cloud(14, 'wy', octaves=3) - .5) * wander * 2
    edge, who, u, v, n = np.full_like(x, -1.0), np.zeros(x.shape, int), np.zeros_like(x), np.zeros_like(x), 0
    for y0, y1, ends in rows:
        dy = (y - y0) % p.h
        for a, b in zip(ends, [*ends[1:], ends[0] + p.w]):
            dx = (x - a) % p.w
            w, h = b - a, y1 - y0
            here = (dx < w) & (dy < h)
            qx, qy = np.abs(dx - w / 2) - w / 2 + soft, np.abs(dy - h / 2) - h / 2 + soft
            d = soft - np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) - np.minimum(np.maximum(qx, qy), 0)
            edge, who = np.where(here, d, edge), np.where(here, n, who)
            u, v = np.where(here, dx / w, u), np.where(here, dy / h, v)
            n += 1
    return edge, u, v, who, n


def ends(r, wide: float, least: float = 32, most: float = 50) -> list[float]:
    """Where stones between these lengths meet along {@code wide} texels, which wrap."""
    n = max(2, round(wide / ((least + most) / 2)))
    cut = np.cumsum(r.uniform(least, most, n))
    return list((cut / cut[-1] * wide + r.uniform(0, wide)) % wide) if False else [float(c) for c in np.r_[0, cut[:-1]] / cut[-1] * wide + r.uniform(0, least)]


def dressed(p: Paint, rows, t: float = .56, key: str = 'dressed', moss: float = .5, gap: float = .5) -> tuple:
    """Granite squared by hand long ago: each stone of its own shade, chisel marks all but gone, a corner off here and there."""
    edge, u, v, who, n = slabs(p, rows)
    r = p.rng('stones', key)
    own, tint, slope = r.random(n)[who], r.random(n)[who], r.normal(0, 1, n)[who]
    p.fill(GRANITE, np.clip(t + (own - .5) * .2 + np.where(slope > .8, (v > .5) * .07, 0), 0, 1))
    hue(p, tint)
    p.lift((p.cloud(17, 'stain', key, octaves=4, rough=.62) - .5) * .06 + (p.cloud(4, 'grain', key, octaves=3) - .5) * .05, flat=True)
    worn(p, edge, .1, .12, 3)
    open_ = step(edge, gap + .9 * p.cloud(11, 'gape', key, octaves=2), gap - .5)
    p.lay(GAP, open_ * .95, .35)
    p.raise_(-open_ * 1.2)
    # A corner that broke off.
    for i in range(round(n * .3)):
        k = int(r.integers(n))
        at = np.argwhere((who == k) & (edge > 1) & (edge < 2) & ((u < .1) | (u > .9)))
        if not len(at): continue
        cy, cx = at[int(r.integers(len(at)))] / SS
        q = p.disc(cx, cy, r.uniform(2.4, 5), .6) * step(p.cloud(4, 'chip', i, octaves=2), .2, .45) * (who == k)
        p.lift(-q * .07)
        p.lift(np.clip(q - p.shift(q, .5, .7), 0, 1) * -.09 + np.clip(p.shift(q, -.5, -.7) - q, 0, 1) * .05)
    for i in range(5):
        p.lift(-p.crack(r.random() * p.w, r.random() * p.h, r.uniform(12, 30), float(r.choice((70, 95, 110, 20))), key, i, width=.6, wander=.25, fork=.05) * .13)
    if moss:
        some = step(p.cloud(24, 'some', key, octaves=3), .78 - moss * .5, 1.02 - moss * .5)
        mossy(p, step(edge, 3.4, .2) * .9 * some, 'joints ' + key, CUSHION, .5, cell=5)
    return edge, v, who


def grown(p: Paint, edge, key: str, much: float = 1) -> None:
    """What thirty years without a broom leave on dressed stone: a dark skin of algae that comes out of the joints, and crusts of lichen, small and round."""
    dark = p.cloud(15, 'algae', key, octaves=4)
    p.lay(Tone('#373b2f', '#4d5240', of='stone'), np.clip(step(dark, .44, .7) * .55 + step(edge, 6, 0) * .55 * p.cloud(9, 'creep', key, octaves=3), 0, .8) * much, np.clip(.5 + (p.cloud(3, 'skin', key, octaves=2) - .5) * .9, 0, 1))
    p.lift((step(p.cloud(4.4, 'pits', key, octaves=3), .62, .7) * -.05 + step(p.cloud(5.2, 'bare', key, octaves=3), .66, .74) * .045) * (edge > 1.5))
    p.lay(LICHEN, p.patches(.06, 4, 'lichen', key, edge=.06) * (edge > 1.6) * .6, np.clip(.36 + (p.cloud(2.2, 'l', key, octaves=2) - .5) * .8, 0, 1))


def broken_edges(p: Paint, who, u, n: int, row: int, key: str, share: float = .34) -> None:
    """Front edges that frost took a piece out of, of one stone in three: the hole is dark towards the tread and pale below, where the break looks up. {@code row}: where the
    front of that step begins, in texels."""
    r = p.rng('broken', key, row)
    for k in range(n):
        here = who == k
        if not here[int((row - 4) * SS)].any() or r.random() > share: continue
        at, wide, deep = r.choice((r.uniform(.0, .1), r.uniform(.9, 1), r.uniform(.25, .75))), r.uniform(7, 15), r.uniform(2.4, 4.4)
        x = np.abs(u - at) * (here.sum() / here.any(1).sum() / SS) / wide        # how far to the side of it, of its own breadth
        to = np.clip(1 - x, 0, 1) ** .6 * (.35 + 1.3 * p.cloud(5, 'rag', key, k, octaves=3)[:1]) * (x < 1)      # how deep it is there
        up, down = step(row - p.y, to * deep + .3, to * deep - .3) * here * (p.y < row) * (to > .15), step(p.y - row, to * deep * .7 + .3, to * deep * .7 - .3) * here * (p.y >= row) * (to > .15)
        p.lift(-up * .12 + down * .05).raise_(-(up + down) * 1.4)
        p.lift(-np.clip(p.shift(down, 0, 1.1) - down, 0, 1) * .09 + np.clip(p.shift(up, 0, -1.1) - up, 0, 1) * .05)


def shrine_side(p: Paint) -> None:
    """A plinth of it: courses half a block high, long stones, each course set off from the one below; damp under every joint, moss low down."""
    r = p.rng('courses')
    grown(p, dressed(p, [(y, y + 16, ends(r, p.w)) for y in range(0, p.h, 16)], .54, moss=.8)[0], 'side', .8)
    wet(p, 'side', 10, .4, (24, 80), (4, 14))


def shrine_top(p: Paint) -> None:
    """What the feet of three hundred years went over, and nobody's for thirty: broad slabs, hollow in the middle, gone dark; moss in all the joints, needles in the corners."""
    r = p.rng('floor')
    rows, y = [], 0
    while y < p.h:
        h = int(r.choice((20, 24, 28, 32)))
        if p.h - y - h < 18: h = p.h - y
        rows.append((y, y + h, ends(r, p.w, 34, 56)))
        y += h
    edge, v, who = dressed(p, rows, .55, 'floor', moss=.5, gap=.7)
    grown(p, edge, 'floor', .5)
    out = p.cloud(17, 'wide', octaves=3)                                # out of the joints it comes over the stones, here a finger's breadth, there a hand's
    mossy(p, step(edge, 5 * step(out, .4, .75) + .2, 0) * 1.1, 'joints', CUSHION, .48, cell=5)
    needles(p, 'floor', 230, where=np.clip(step(edge, 7, 1) + p.patches(.18, 26, 'drift', edge=.2), 0, 1))


def needles(p: Paint, key: str, count: int, where=None, tn: Tone = BROWN, t=(.35, .8), long=(2.2, 4.6), leaves: int = 0) -> None:
    """Cedar needles that lie where the wind left them, in twos and threes."""
    r = p.rng('needles', key)
    at = [(r.random() * p.w, r.random() * p.h) for _ in range(count)]
    if where is not None: at = [q for q in at if where[int(q[1] * SS) % p.H, int(q[0] * SS) % p.W] > r.random()]
    for band in range(3):
        some = []
        for x, y in at[band::3]:
            a = r.random() * 3.14
            for _ in range(int(r.integers(1, 4))):
                b, z = a + r.normal(0, .5), r.uniform(*long) / 2
                x1, y1 = x + r.normal(0, 1.4), y + r.normal(0, 1.4)
                some.append((x1 - math.cos(b) * z, y1 - math.sin(b) * z, x1 + math.cos(b) * z, y1 + math.sin(b) * z))
        m = p.draw(lambda d, to: [d.line([to(a, b), to(c, e)], fill=255, width=round(SS * .62)) for a, b, c, e in some])
        p.lift(-np.clip(p.shift(m, .3, .7) - m, 0, 1) * .07, flat=True)
        p.lay(tn, m * .85, t[0] + (t[1] - t[0]) * band / 2)
    if leaves:
        for tn_, t_, share in ((BROWN, .55, .5), (RED, .55, .25), (STRAW, .3, .25)):
            some = [(r.random() * p.w, r.random() * p.h, r.random() * 6.283, r.uniform(1.0, 1.9)) for _ in range(round(leaves * share))]
            m = p.draw(lambda d, to: [d.polygon([to(x + math.cos(a) * z * 1.3, y + math.sin(a) * z * 1.3), to(x - math.sin(a) * z * .6, y + math.cos(a) * z * .6), to(x - math.cos(a) * z * 1.2, y - math.sin(a) * z * 1.2), to(x + math.sin(a) * z * .6, y - math.cos(a) * z * .6)], fill=255) for x, y, a, z in some])
            p.lift(-np.clip(p.shift(m, .4, .7) - m, 0, 1) * .12)
            p.lay(tn_, m * .9, t_)


# --- Ground ---------------------------------------------------------------------------------------------------------------


def moss_bed(p: Paint, key: str = 'bed', t: float = .5) -> np.ndarray:
    """Deep moss: cushions of all sizes grown together, each round, the hollows between them dark. Gives how high it stands."""
    r = p.rng('cushions', key)
    h = np.zeros_like(p.x)
    some = [(r.random() * p.w, r.random() * p.h, r.uniform(2, 4.4) if i % 5 else r.uniform(5, 9.5), r.uniform(.7, 1.05)) for i in range(round(p.w * p.h / 17))]
    x = p.x + (p.cloud(7, key, 'wx', octaves=2) - .5) * 5
    y = p.y + (p.cloud(7, key, 'wy', octaves=2) - .5) * 5
    for cx, cy, w, q in some:                                           # each only where it can reach
        n = int((w + 4) * SS)
        ys, xs = (np.arange(int(cy * SS) - n, int(cy * SS) + n) % p.H)[:, None], (np.arange(int(cx * SS) - n, int(cx * SS) + n) % p.W)[None]
        dx, dy = (x[ys, xs] - cx + p.w / 2) % p.w - p.w / 2, (y[ys, xs] - cy + p.h / 2) % p.h - p.h / 2
        h[ys, xs] = np.maximum(h[ys, xs], np.sqrt(np.clip(1 - (dx / w) ** 2 - (dy / w / q) ** 2, 0, 1)) * (.4 + .6 * w / 9.5) * w / 5)
    broad = p.cloud(48, key, 'broad', octaves=3)
    slope = np.clip((h - p.shift(h, .9, 1.7)), -.4, .5)
    p.fill(CUSHION, np.clip(t - .1 + (broad - .5) * .26 + slope * .5 + np.clip(h, 0, 1) * .18 - step(h, .3, .05) * .16 + (p.cloud(1.6, key, 'pile', octaves=2) - .5) * .3, 0, 1), of='moss')
    p.lay(SWARD, p.patches(.2, 34, key, 'light', edge=.4) * .4, np.clip(.45 + slope * .5, 0, 1), of='moss')
    p.raise_(np.clip(h, 0, 1.6) * .8)
    return h


def moss_top(p: Paint) -> None:
    """The floor of an old wood where moss has closed over everything: needles in its hollows, a root under it that one sees by its rise alone."""
    h = moss_bed(p)
    r = p.rng('under')
    way = []
    for i in range(3):                                                  # roots under it
        x, y, a = r.random() * p.w, r.random() * p.h, r.random() * 6.283
        for _ in range(22):
            a += r.normal(0, .3)
            x1, y1 = x + math.cos(a) * 5, y + math.sin(a) * 5
            way.append((x, y, x1, y1))
            x, y = x1, y1
    ridge = p.draw(lambda d, to: [(d.line([to(a, b), to(c, e)], fill=255, width=round(4.6 * SS)), d.ellipse([*to(c - 2.3, e - 2.3), *to(c + 2.3, e + 2.3)], fill=255)) for a, b, c, e in way], 1.5)
    p.lift(np.clip(ridge - p.shift(ridge, 1.4, 2.4), 0, 1) * .11 - np.clip(p.shift(ridge, 1.4, 2.6) - ridge, 0, 1) * .12, flat=True).raise_(ridge * 1.2)
    low = step(h, .7, .15)
    p.lay(EARTH, p.patches(.05, 9, 'bare', edge=.12) * low * .8, .4)
    needles(p, 'moss', 520, where=np.clip(low * .8 + p.patches(.25, 30, 'drift', edge=.3), 0, 1), leaves=26)
    sward(p, p.patches(.06, 13, 'blades', edge=.05, octaves=4), 130, 'blades', (1.8, 4), t=(.35, .8), blades=5)


def flags(p: Paint, wide: float = 33, high: float = 27, sunk: float = .22, whole: tuple | None = None) -> tuple:
    """Flat stones of all shapes set into the ground: worn light and a little hollow, moss and earth between, some half under."""
    edge, light, ridge, own = pieces(p, 'flags', wide, high, .2, 2.7, .62, 1.6, faces=4, steep=.2)
    moss_bed(p, 'between', .42)
    p.lay(EARTH, p.patches(.4, 18, 'soil', edge=.12) * .85, np.clip(.46 + (p.cloud(4, 'clods', octaves=3) - .5) * .7, 0, 1))
    pebbles(p, 'grit', 260, (.5, 1.3), t=(.1, .7), shadow=.08)
    gap = .7 + 1.7 * p.cloud(20, 'gape', octaves=3) + step(own(4), .8, .97) * 2
    over = p.cloud(12, 'over', octaves=3)                               # how far the ground has crept over it
    m = step(edge - np.where(own(5) < sunk, step(p.cloud(26, 'sunk', octaves=2), .35, .8) * 9, 0) - (over - .5) * 1.4, gap - .35, gap + .35)
    if whole:                                                           # of a strip: only stones that lie within it from here to there
        own_ = own(9)
        for v in np.unique(own_):
            ys = np.nonzero(((own_ == v) & (m > .5)).any(1))[0]
            if len(ys) and (ys[0] / SS < whole[0] or ys[-1] / SS > whole[1] or np.random.default_rng(seed_of('left', float(v))).random() < .35): m = np.where(own_ == v, 0, m)
    q = p.crop(0, 0, p.w, p.h, 'flag')
    q.wrap = True
    q.fill(FIELD, np.clip(.6 + (own(1) - .5) * .22 + (light - .57) * .5, 0, 1))
    hue(q, own(2))
    q.lift((q.cloud(16, 'stain', octaves=3) - .5) * .08 + (q.cloud(4.5, 'grain', octaves=3) - .5) * .05, flat=True)
    q.lift(step(edge, gap + 3, gap + 11) * -.02)
    q.lift(np.clip(m - q.shift(m, .3, 1.1), 0, 1) * .1 - np.clip(m - q.shift(m, -.3, -1.3), 0, 1) * .1)
    r = q.rng('cracked')
    for i in range(9):
        q.lift(-q.crack(r.random() * q.w, r.random() * q.h, r.uniform(12, 30), r.random() * 360, i, width=.65, wander=.28, fork=.08) * .13)
    p.lift(-np.clip(p.shift(m, .5, 1.3) - m, 0, 1) * .12)
    p.lab = p.lab * (1 - m[..., None]) + q.lab * m[..., None]
    p.raise_(m * 1.0)
    return m, edge


def flag_top(p: Paint) -> None:
    m, edge = flags(p)
    mossy(p, m * step(edge, 7, 2) * step(p.cloud(22, 'some', octaves=3), .5, .8), 'creep', CUSHION, .5, cell=5)
    sward(p, 1 - step(p.cloud(16, 'thin', octaves=3) + m, .5, .44), 520, 'joints', (1.6, 3.6), t=(.3, .75), blades=6, dry=.12)
    needles(p, 'flags', 170, leaves=22)


def slip_side(p: Paint) -> None:
    """Where the slope came down: subsoil laid open, yellow brown, stones in it, furrows the rain washed since."""
    p.fill(SUBSOIL, np.clip(.56 + (p.cloud(46, 'broad', octaves=3, stretch=.6) - .5) * .4 + (p.cloud(9, 'clod', octaves=3, rough=.5) - .5) * .3, 0, 1))
    beds = p.cloud(16, 'beds', octaves=3, stretch=.2)
    p.lift((beds - .5) * .08, flat=True)
    p.lay(EARTH, p.patches(.16, 26, 'dark', edge=.3) * .45, .7)
    n = p.cloud(22, 'furrow', octaves=2, stretch=2.2) + (p.cloud(6, 'crumb', octaves=2) - .5) * .3      # furrows, each a little way down
    where = step(p.cloud(40, 'washed', octaves=2), .3, .7)
    p.lift(np.clip(n - p.shift(n, 1.6, .5), -.16, .16) * .8 * (.35 + .65 * where), flat=True).raise_((n - .5) * 1.2)
    p.lift(-step(n, .3, .12) * .08 * where)
    edge, light, ridge, own = pieces(p, 'in it', 22, 20, .3, 2.3, .9, 1.4, faces=4, steep=.6)
    size = own(6)
    m = step(edge - np.where(size > .42, 1.4 + size * 4.5, 99), -.3, .4)
    p.lift(-np.clip(p.shift(m, .5, 1.6) - m, 0, 1) * .14)
    p.lay(FIELD, m, np.clip(.52 + (own(1) - .5) * .2 + (light - .56) * .7, 0, 1), up=1)
    p.lift(np.clip(m - p.shift(m, .2, 1.2), 0, 1) * .08 - np.clip(m - p.shift(m, -.2, -1.2), 0, 1) * .1)
    p.lift(-step(np.abs(p.cloud(11, 'gap', octaves=4) - .5), .03, .006) * step(p.cloud(26, 'gaps', octaves=2), .5, .62) * (1 - m) * .09)
    pebbles(p, 'small', 330, (.6, 1.8), t=(.2, .85), shadow=.09)
    pebbles(p, 'clods', 260, (.9, 2.6), SUBSOIL, (.4, .9), .1)
    roots(p, 'broken', 6, (8, 30), (.7, 1.6), t=.55)


def slip_top(p: Paint) -> None:
    """The same, fallen and lying: lumps, stones, a few blades that have found it."""
    p.fill(SUBSOIL, np.clip(.54 + (p.cloud(40, 'broad', octaves=3) - .5) * .4 + (p.cloud(6, 'clod', octaves=5, rough=.64) - .5) * .5, 0, 1))
    p.lay(EARTH, p.patches(.22, 24, 'dark', edge=.3) * .5, .66)
    p.lift(-step(np.abs(p.cloud(10, 'gap', octaves=4) - .5), .035, .006) * step(p.cloud(26, 'gaps', octaves=2), .45, .6) * .08)
    pebbles(p, 'clods', 420, (1.2, 3.6), SUBSOIL, (.35, .95), .12)
    pebbles(p, 'grit', 420, (.5, 1.3), t=(.15, .8), shadow=.08)
    pebbles(p, 'stones', 46, (2, 4.6), FIELD, (.4, .85), .15)
    fibres(p, 'roots', 26, (8, 26), t=(.4, .8))
    sward(p, p.patches(.04, 15, 'first', edge=.05, octaves=4), 90, 'first', (1.8, 4), t=(.35, .75))


# --- Putting them out -----------------------------------------------------------------------------------------------------


def side_at(side: str, a: float, y: float, out: float) -> tuple:
    """A place on a side of the block: {@code a} sixteenths to the right as one looks at it, {@code y} up, {@code out} before it."""
    return {'north': (16 - a, y, -out), 'south': (a, y, 16 + out), 'west': (-out, y, a), 'east': (16 + out, y, 16 - a)}[side]


def every(side: str, i: int, n: int) -> list:
    """Where the {@code i}th of {@code n} blocks along a side stands in the world, so that a sheet runs on to the right."""
    return ['z' if side in ('west', 'east') else 'x', n, i if side in ('south', 'west') else (-1 - i) % n]


def quad(texture: str, points, uvs, cull: str | None = None, **more) -> dict:
    """Corners top left, bottom left, bottom right, top right, each with its place on the texture (0 to 16)."""
    return {'texture': texture, 'points': [[*(num(c) for c in q), num(u), num(v)] for q, (u, v) in zip(points, uvs)], **({'cullface': cull} if cull else {}), **more}


def laid_on(texture: str, out: float, when: dict) -> list[dict]:
    """A cut-out laid over the sides of a block, {@code out} before them: a sheet that runs on over the world, one block high. It is as wide as the block and no
    wider, or two beside each other would lie in one plane; where it stands far out it goes round the corner (by its last column of texels)."""
    e, parts = num(out), []
    plane = {'north': lambda a, b: ([a, 0, -e], [b, 16, -e]), 'south': lambda a, b: ([a, 0, 16 + e], [b, 16, 16 + e]), 'west': lambda a, b: ([-e, 0, a], [-e, 16, b]), 'east': lambda a, b: ([16 + e, 0, a], [16 + e, 16, b])}
    for side in SIDES:
        one = lambda a, b: [dict(zip(('from', 'to', 'faces'), (*plane[side](num(a), num(b)), {side: {'texture': texture, 'cullface': side}})))]
        parts.append({'when': {**when, side: False}, 'elements': one(0, 16)})
        if out > 1:
            for to, a, b in (('west', -e, 0), ('east', 16, 16 + e)) if side in ('north', 'south') else (('north', -e, 0), ('south', 16, 16 + e)):
                parts.append({'when': {**when, side: False, to: False}, 'elements': one(a, b)})
    return parts


def _pix(n: float, size: float) -> float:
    """Texels as a model's u and v."""
    return n / size * 16


def coping(p: Paint) -> list[tuple[float, float, float, float]]:
    """The last course of a wall laid dry: flat stones that stand out over it, no two of one height, painted on the upper half of the sheet. Gives each:
    from, to, how high, how far out (sixteenths)."""
    r = p.rng('coping')
    cuts = ends(r, p.w, 18, 40)
    out = []
    p.fill(GAP, .3)
    grain, stain = p.cloud(4.5, 'grain', octaves=3), p.cloud(13, 'stain', octaves=3)
    edge = np.zeros_like(p.x)
    for a, b in zip(cuts, [*cuts[1:], cuts[0] + p.w]):
        h, own = r.uniform(9.5, 14.5), r.random()
        x = (p.x - a) % p.w
        here = (x < b - a) & (p.y < h)
        u, v = x / (b - a), p.y / h
        slope = r.uniform(-.5, .5)
        t = .56 + (own - .5) * .2 + (stain - .5) * .16 + (grain - .5) * .16 + np.where(u + slope * v > r.uniform(.35, .8), r.uniform(-.13, .05), 0) - (v > r.uniform(.5, .75)) * .13
        p.lab[..., :3] = np.where(here[..., None], FIELD(np.clip(t, 0, 1)), p.lab[..., :3])
        edge = np.where(here, np.minimum(np.minimum(x, b - a - x), np.minimum(p.y + 1, h - p.y)), edge)
        out.append((a / 2, b / 2, h / 2, r.uniform(.5, 1.6)))
    p.be('stone')
    worn(p, edge, .1, .11)
    p.lay(GAP, step(edge, 1.1, .3) * (p.y > 1) * .9, .4)
    mossy(p, step(p.y, 1 + 9 * p.cloud(15, 'over', octaves=3)[:1], 0) * step(p.cloud(26, 'some', octaves=2)[:1], .3, .5) * (p.y < 16), 'coping', CUSHION, .5, cell=5)
    return out


def standing_out(texture: str, stones, wide: int, high: int, when: dict) -> list[dict]:
    """{@link coping} as shapes: each stone's front, its top and its shaded underside, at the top of the block, on every free side."""
    parts = []
    for side in SIDES:
        for i in range(wide):
            quads = []
            for a, b, h, out in stones:
                for shift_ in (0, -16 * wide):                         # the last one goes on at the beginning
                    x0, x1 = max(a + shift_, i * 16) - i * 16, min(b + shift_, i * 16 + 16) - i * 16
                    if x1 - x0 < .05: continue
                    u0, u1, e = _pix((x0 + i * 16) * 2, wide * 32), _pix((x1 + i * 16) * 2, wide * 32), lambda v: _pix(v * 2, high)
                    g = lambda *q: side_at(side, *q)
                    y = 16 - h
                    quads += [quad('#coping', (g(x0, 16, out), g(x0, y, out), g(x1, y, out), g(x1, 16, out)), ((u0, 0), (u0, e(h)), (u1, e(h)), (u1, 0)), side),
                              quad('#coping', (g(x0, 16, -.02), g(x0, 16, out), g(x1, 16, out), g(x1, 16, -.02)), ((u0, e(1.4)), (u0, 0), (u1, 0), (u1, e(1.4))), 'up'),
                              quad('#coping', (g(x0, y, out), g(x0, y, 0), g(x1, y, 0), g(x1, y, out)), ((u0, e(h - .6)), (u0, e(h)), (u1, e(h)), (u1, e(h - .6))), None)]
                    if x0 > .01: quads.append(quad('#coping', (g(x0, 16, 0), g(x0, y, 0), g(x0, y, out), g(x0, 16, out)), ((u0, 0), (u0, e(h)), (u0 + .02, e(h)), (u0 + .02, 0))))
                    if x1 < 15.99: quads.append(quad('#coping', (g(x1, 16, out), g(x1, y, out), g(x1, y, 0), g(x1, 16, 0)), ((u1 - .02, 0), (u1 - .02, e(h)), (u1, e(h)), (u1, 0))))
            parts.append({'when': {**when, side: False}, 'every': every(side, i, wide), 'quads': quads})
    # Where two sides meet, a stone that closes the corner.
    far, h = 1.75, 6.2
    for x, z in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
        a, b = [(-far, .05) if c < 0 else (15.95, 16 + far) for c in (x, z)]
        t, e, y = _pix(40, wide * 32), _pix(2 * h, high), 16 - h
        w = _pix(2 * far + .1, wide * 32)
        flat_ = lambda *q: quad('#coping', q, ((t, 0), (t, e), (t + w, e), (t + w, 0)))
        parts.append({'when': {**when, 'west' if x < 0 else 'east': False, 'north' if z < 0 else 'south': False}, 'quads': [
            flat_((a[1], 16, b[0]), (a[1], y, b[0]), (a[0], y, b[0]), (a[0], 16, b[0])), flat_((a[0], 16, b[1]), (a[0], y, b[1]), (a[1], y, b[1]), (a[1], 16, b[1])),
            flat_((a[0], 16, b[0]), (a[0], y, b[0]), (a[0], y, b[1]), (a[0], 16, b[1])), flat_((a[1], 16, b[1]), (a[1], y, b[1]), (a[1], y, b[0]), (a[1], 16, b[0])),
            quad('#coping', ((a[0], 16.03, b[0]), (a[0], 16.03, b[1]), (a[1], 16.03, b[1]), (a[1], 16.03, b[0])), ((t, 0), (t, 5), (t + w, 5), (t + w, 0))),
            quad('#coping', ((a[0], y, b[1]), (a[0], y, b[0]), (a[1], y, b[0]), (a[1], y, b[1])), ((t, e - 1), (t, e), (t + w, e), (t + w, e - 1)))]})
    return parts


def fronds(k) -> None:
    """Ferns that hang over an edge, seen from before it: a spray of fronds that part and droop, and a smaller one to stand before it."""
    from PIL import Image
    from .nature import Growth, frond
    p = Paint(2, 1, 'rough_rock_fern', res=64, wrap=False)
    p.cut(1)
    r = np.random.default_rng(seed_of('hanging fern'))
    for i, some in enumerate((((-68, .6, .05), (62, .62, .1), (-40, .8, .2), (38, .84, .16), (-14, .95, .36), (13, .9, .42)), ((-52, .5, .4), (47, .52, .5), (-20, .7, .6), (16, .64, .7)))):
        for j, (turn, long, light) in enumerate(some):
            q = Paint(.42, .95, 'frond', i, j, res=64, wrap=False)
            g = Growth(q, i, j)
            frond(g, g.r, t=(light * .4, .3 + light * .55))
            g.done()
            # Turned about its foot, bent down towards its tip, laid over those behind it.
            a, w, h = math.radians(turn + r.normal(0, 4)), q.w, q.h
            x, y = p.x - 32 - 64 * i, p.y - 3
            down = np.clip(y / 60, 0, 1)
            a_ = a * (1.15 - .85 * down)
            along, across = x * np.sin(a_) + y * np.cos(a_), x * np.cos(a_) - y * np.sin(a_)
            u, v = across + w / 2, h - along / (long * .95)
            here = (u > 0) & (u < w) & (v > 0) & (v < h) & (along > 0)
            iy, ix = np.clip((v * SS).astype(int), 0, q.H - 1), np.clip((u * SS).astype(int), 0, q.W - 1)
            m = here * q.alpha[iy, ix]
            p.lift(-np.clip(p.shift(m, .8, 1.2) - m, 0, 1) * p.alpha * .1)
            p.lab = np.where((m > .5)[..., None], q.lab[iy, ix], p.lab)
            p.alpha = np.maximum(p.alpha, m)
    p.be('leaf')
    k.picture('textures/block/rough_rock_fern.png', p)


def hanging_fern(side: str, a: float, seed: int = 0) -> list[dict]:
    """A fern that grows out of the edge and hangs down before the rock: two upright sheets, one before the other. Upright, for the game takes the light of
    what is at a slant from inside the block."""
    r = np.random.default_rng(seed_of('fern on the rock', seed))
    out = []
    for far, i, w, h, dx in ((1.6, 0, 15, 14, 0), (3.1, 1, 11, 10, r.uniform(-2, 2))):
        x, y = a + dx - w / 2, 17.2 - .5 * i
        out.append(quad('#fern', (side_at(side, x, y, far), side_at(side, x, y - h, far), side_at(side, x + w, y - h, far), side_at(side, x + w, y, far)), ((8 * i, 0), (8 * i, 16), (8 * i + 8, 16), (8 * i + 8, 0)), side, shade=False, ambientocclusion=False))
    return out


def edging(stones: list, row: int, top: float, when: dict, whole: bool = False) -> list[dict]:
    """The stones along the free edges of a plinth, a landing, a slab: each a little higher or further out than the next, its upper edge worn off. They are
    the ones of the steps ({@link step_stones}): {@code row} says of which; 8 sixteenths high up to {@code top}. {@code whole}: they lie on a full block.
    There each must be square to it and keep its edge: the game lights what is at a slant from inside the block, where it is dark."""
    n, ch, deep = 8, .7, 3.4
    wide, parts = n * 16, []
    for s_, side in enumerate(SIDES):
        left, right = {'north': ('east', 'west'), 'south': ('west', 'east'), 'west': ('north', 'south'), 'east': ('south', 'north')}[side]
        g = lambda a, y, o: side_at(side, a, y, o)
        for i in range(n):
            quads, ends_ = [], {left: [], right: []}
            u, v = (lambda x: num((i * 16 + x) / 8)), (lambda t: num((t + 32 * row) / 4))
            for a, b, ha, oa, hb, ob in stones:
                for way in (0, -wide):
                    x0, x1 = max(a + .25 + way, i * 16) - i * 16, min(b - .25 + way, i * 16 + 16) - i * 16
                    if x1 - x0 < .05: continue
                    at = (lambda x, p, q: p) if whole else (lambda x, p, q: p + (q - p) * (x + i * 16 - a - way) / (b - a))
                    (h0, o0), (h1, o1) = ((top + .06 + .3 * (s_ > 1) + abs(at(x, ha, hb)) * .6, .24 + .55 * at(x, oa, ob)) for x in (x0, x1))        # where two sides meet, one lies over the other
                    y, c = top - 8, 0 if whole else ch
                    quads.append(quad('#edge', (g(x0, h0 - c, o0), g(x0, y, o0), g(x1, y, o1), g(x1, h1 - c, o1)), ((u(x0), v(15.6 if whole else 17)), (u(x0), v(32)), (u(x1), v(32)), (u(x1), v(15.6 if whole else 17)))))
                    if c: quads.append(quad('#edge', (g(x0, h0, o0 - c), g(x0, h0 - c, o0), g(x1, h1 - c, o1), g(x1, h1, o1 - c)), ((u(x0), v(15)), (u(x0), v(17)), (u(x1), v(17)), (u(x1), v(15))), None, ambientocclusion=False))
                    quads += [quad('#edge', (g(x0, h0, -deep), g(x0, h0, o0 - c), g(x1, h1, o1 - c), g(x1, h1, -deep)), ((u(x0), v(8)), (u(x0), v(15)), (u(x1), v(15)), (u(x1), v(8)))),
                              quad('#edge', (g(x1, h1, -deep), g(x1, top - .1, -deep), g(x0, top - .1, -deep), g(x0, h0, -deep)), ((u(x1), v(18)), (u(x1), v(19)), (u(x0), v(19)), (u(x0), v(18))), None, ambientocclusion=False)]
                    for x, h, o, to in ((x0, h0, o0, left), (x1, h1, o1, right)):
                        low = top if x < .01 or x > 15.99 else top - .1   # there the block's own side begins
                        for k_, q in enumerate(((g(x, h, -deep), g(x, low, -deep), g(x, low, o - c), g(x, h, o - c)), (g(x, h - c if c else top - .1, -.1), g(x, y, -.1), g(x, y, o), g(x, h - c if c else top - .1, o)),
                                  *([(g(x, h, o - c), g(x, min(top, h - c), o - c), g(x, h - c, o), g(x, h - c / 2, o - c / 2))] if c else []))):
                            q = quad('#edge', q if to == left else q[::-1], ((u(x), v(17)), (u(x), v(31)), (u(x) + .02, v(31)), (u(x) + .02, v(17))), None, ambientocclusion=False)
                            # What stands up over a slab is closed at each end: round an inner corner the next one has no edge there, and one would see in.
                            (ends_[to] if (x < .01 or x > 15.99) and not (c and k_ != 1) else quads).append(q)
            parts.append({'when': {**when, side: False}, 'every': every(side, i, n), 'quads': quads})
            for to, q in ends_.items():
                if q: parts.append({'when': {**when, side: False, to: False}, 'every': every(side, i, n), 'quads': q})
    return parts


def stone_block(k, id: str, sheets: dict[str, Paint | str], sizes: dict[str, tuple[int, int]], parts: list[dict], stairs: bool = False, slab: bool = False, over: tuple = (), order: tuple = (0,), edge: tuple | None = None) -> None:
    """A full block with a sheet for its sides and its top, and what shows only where it ends; {@code over}: what lies on the top of one or another;
    {@code edge}: of a slab, the sheet of {@link edging} and its stones."""
    from .surfaces import _face, _stairs
    tex = {}
    for key, p in sheets.items():
        name = p if isinstance(p, str) else id if key == 'side' else f'{id}_{key}'
        if not isinstance(p, str): k.picture(f'textures/block/{name}.png', p)
        tex[key] = name
    shell, sheets_ = [_face('up', '#up'), _face('down', '#side'), *(_face(f, '#side') for f in SIDES)], {n: list(v) for n, v in sizes.items()}
    save_kit(k, id, {'particle': tex['side'], **tex}, sheets_, parts=parts, elements=shell)
    names = [id]
    for n, fn in enumerate(over, 1):
        p = Paint(1, 1, f'{id}_over_{n}', wrap=False)
        fn(p)
        p.unless_said('leaf')
        k.picture(f'textures/block/{id}_over_{n}.png', p)
        names.append(f'{id}_{n}')
        save_kit(k, names[-1], {'particle': tex['side'], **tex, 'over': f'{id}_over_{n}', **({'edge': f'{tex["edge"]}_b'} if edge and n > 1 else {})}, sheets_, [LYING], parts, shell)
    k.state(id, {'': [names[n] for n in order] if over else id}, False)
    k.json(f'models/item/{id}.json', {'parent': f'{k.ns}:block/{id}'})
    k.show(id, *[(id, x, y, z) for x in range(4) for y in range(4) for z in range(3) if z == 0 or x == 0 or x == 3 or y == 3])
    plain = {n: tex[n] for n in ('side', 'up')}
    faces = lambda els: [{**e, 'faces': {f: {**v, 'texture': '#side' if v['texture'] == '#down' else v['texture']} for f, v in e['faces'].items()}} for e in els]
    if stairs:
        sid = f'{id}_stairs'
        for kind in ('', '_inner', '_outer'):
            k.json(f'models/block/{sid}{kind}.json', solid_kit(k, plain, sizes, faces(_stairs(False, kind))))
        k.raw_state(sid, {'variants': k._stairs(sid)})
        k.json(f'models/item/{sid}.json', {'parent': f'{k.ns}:block/{sid}'})
        k.show(sid, *[(f'{sid}[facing=south,half=bottom,shape=straight]', x, y, y) for x in range(3) for y in range(3)])
    if slab:
        sid = f'{id}_slab'
        half = lambda lo, hi: [_face('up', '#up', lo, hi), _face('down', '#side', lo, hi), *(_face(f, '#side', lo, hi) for f in SIDES)]
        low = solid_kit(k, plain, sizes, half((0, 0, 0), (16, 8, 16)))
        if edge:
            low['textures']['edge'] = f'{k.ns}:block/{edge[0]}'
            low['parts'], low['render_type'] = edging(edge[1], 0, 8, {}) + cornered(0), 'minecraft:cutout_mipped'
            low['textures']['corner'] = f'{k.ns}:block/{id}_corner'
            k.json(f'models/block/{sid}_b.json', {**low, 'textures': {**low['textures'], 'edge': f'{k.ns}:block/{edge[0]}_b'}})
        k.json(f'models/block/{sid}.json', low)
        k.json(f'models/block/{sid}_top.json', solid_kit(k, plain, sizes, half((0, 8, 0), (16, 16, 16))))
        k.raw_state(sid, {'variants': {'type=bottom': [{'model': f'{k.ns}:block/{sid}'}, {'model': f'{k.ns}:block/{sid}_b'}] if edge else {'model': f'{k.ns}:block/{sid}'},
                                       'type=top': {'model': f'{k.ns}:block/{sid}_top'}, 'type=double': {'model': f'{k.ns}:block/{id}'}}})
        k.json(f'models/item/{sid}.json', {'parent': f'{k.ns}:block/{sid}'})
        k.show(sid, *[(f'{sid}[type=bottom]', x, 0, z) for x in range(3) for z in range(2)])


LYING = quad('#over', ((0, 16.45, 0), (0, 16.45, 16), (16, 16.45, 16), (16, 16.45, 0)), ((0, 0), (0, 16), (16, 16), (16, 0)), 'up', shade=False, ambientocclusion=False)


def solid_kit(k, textures: dict, sheets: dict, elements: list) -> dict:
    return {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'textures': {'particle': f'{k.ns}:block/{textures["side"]}', **{n: f'{k.ns}:block/{t}' for n, t in textures.items()}},
            'sheets': {n: list(sheets[n]) for n in textures}, 'elements': elements}


def spread(p: Paint) -> None:
    """Moss that has closed over a slab or two: it lies on single blocks, for one would know it again."""
    r = p.rng('spread')
    h = np.zeros_like(p.x)
    for _ in range(15):
        a, q, w = r.random() * 6.283, r.random() ** .7 * 9, r.uniform(3, 6)
        h = np.maximum(h, np.sqrt(np.clip(1 - ((p.x - 16 - q * math.cos(a)) / w) ** 2 - ((p.y - 16 - q * math.sin(a)) / w) ** 2, 0, 1)) * w / 6)
    n = p.cloud(3, 'rag', octaves=3)
    m = step(h + (n - .5) * .35, .22, .3) * step(np.minimum(np.minimum(p.x, 32 - p.x), np.minimum(p.y, 32 - p.y)), .5, 1.2)
    p.lay(CUSHION, np.ones_like(m), np.clip(.36 + h * .2 + (h - p.shift(h, .9, 1.6)) * .9 + (p.cloud(1.7, 'pile', octaves=2) - .5) * .3, 0, 1))
    p.cut(1 - m)


def shared(k, **pictures) -> None:
    """Sheets that several blocks have. Each of them draws them, before its own and by themselves: their few colours must not hang on what was drawn before, or
    the last to be done would decide."""
    for name, p in pictures.items():
        fresh()
        k.picture(f'textures/block/{name}.png', p)
    fresh()


@makes('dry_stone_wall', 'dry_stone_wall_stairs', 'dry_stone_wall_slab')
def dry_stone_wall(k):
    """A wall laid dry of field stones: its last course flat stones that stand out, turf hanging over them; earth and grass at its foot."""
    side, up, top = Paint(8, 6, 'dry_stone_wall'), Paint(6, 4, 'dry_stone_wall', 'up'), Paint(8, 1, 'dry_stone_wall', 'coping')
    field_wall(side), field_top(up)
    stones = coping(top)
    top = top.crop(0, 0, 256, 16, 'dry_stone_wall', 'coping')
    top.wrap = (False, True)
    shared(k, stone_lip=lip(), stone_foot=foot())
    k.picture('textures/block/dry_stone_wall_coping.png', top)
    parts = standing_out('#coping', stones, 8, 16, {'up': False}) + laid_on('#lip', 1.8, {'up': False}) + laid_on('#foot', .2, {'down': False})
    stone_block(k, 'dry_stone_wall', {'side': side, 'up': up, 'coping': 'dry_stone_wall_coping', 'lip': 'stone_lip', 'foot': 'stone_foot'},
                {'side': (8, 6), 'up': (6, 4), 'lip': (8, 1), 'foot': (8, 1)}, parts, True, True)


@makes('rough_rock')
def rough_rock(k):
    """The living rock: great slanting blocks. Where it ends above, turf hangs over it and now and then a fern."""
    side, up = Paint(8, 8, 'rough_rock'), Paint(8, 6, 'rough_rock', 'up')
    rock_face(side), rock_top(up)
    shared(k, stone_lip=lip(), stone_foot=foot())
    fronds(k)
    parts = laid_on('#lip', .1, {'up': False}) + laid_on('#foot', .2, {'down': False})
    for n, side_ in enumerate(SIDES):
        for i, a in ((1, 6.5), (5, 10.5)):
            parts.append({'when': {'up': False, side_: False}, 'every': every(side_, (i + 2 * n) % 8, 8), 'quads': hanging_fern(side_, a, seed=n * 2 + (i > 2))})
    stone_block(k, 'rough_rock', {'side': side, 'up': up, 'fern': 'rough_rock_fern', 'lip': 'stone_lip', 'foot': 'stone_foot'},
                {'side': (8, 8), 'up': (8, 6), 'lip': (8, 1), 'foot': (8, 1)}, parts)


def risers_and_treads(p: Paint, low: list, high: list, look: int) -> None:
    """The steps' stones unrolled: of the lower step the tread, its back at the top, then the front; then the same of the upper one. Each 16 texels.
    {@code look}: the stones are the same in all, what has grown on them is not."""
    rows = [(0, 32, [a * 2 for a, *_ in low]), (32, 64, [a * 2 for a, *_ in high])]
    edge, _, who = dressed(p, rows, .58, 'steps', moss=1.05, gap=.3)
    v = p.y % 32
    p.lift((v > 16.5) * -.05, flat=True)                                # the front looks at the ground
    p.lift(step(np.abs(v - 15.6), 2.2, .4) * .06 * (.2 + p.cloud(11, 'nose', octaves=2)), flat=True)        # feet have worn the edge pale
    wet(p, 'steps', 12, .42, (12, 26), (4, 12))
    grown(p, edge, 'steps', .8)
    u, n = slabs(p, rows)[1], int(who.max()) + 1
    for row in (15.6, 47.6): broken_edges(p, who, u, n, row, 'steps')
    some = p.cloud(19, 'corner', octaves=3)
    mossy(p, np.maximum(step(v, 11 * some + 1, 0), step(v, 31.5 - 9 * some, 32)) * step(some, .2, .42), 'corners', CUSHION, .5, cell=5)
    within = step(np.minimum(p.x % 32, 32 - p.x % 32), .6, 3)            # the block beside may have the other look
    mossy(p, step(p.cloud(26, 'over', look, octaves=3) * .7 + step(edge, 9, 1) * .38, .7, .84) * within * .95, f'over {look}', CUSHION, .54, cell=5)       # it comes out of the joints
    needles(p, f'steps {look}', 260, where=step(v, 12, 1))


def step_stones(r, wide: float) -> list[tuple]:
    """Stones of one step along {@code wide} sixteenths: from, to, and how much higher and further out than it should each end of it is now."""
    cuts = [c + (2.2 if c % 16 < 1.6 else -2.2 if c % 16 > 14.4 else 0) for c in ends(r, wide, 15, 25)]        # none just at a block's border
    tilt = lambda: (r.uniform(-.38, .38), r.uniform(.02, .6))
    return [(a, b, *tilt(), *tilt()) for a, b in zip(cuts, [*cuts[1:], cuts[0] + wide])]


def _steps(k, id: str, low: list, high: list, sheets: dict, tex: dict, overs: list[str]) -> None:
    """Stairs of stones that each went their own way a little: some lean, some have come forward; between them one sees into the dark. A straight flight
    only; a corner, or stairs under a ceiling, are cut from the wall's own sheets."""
    N, CH, DEEP = 8, .75, 1.1
    wide = N * 16
    names = {}
    for facing, front in (('north', 'south'), ('east', 'west'), ('south', 'north'), ('west', 'east')):
        right = {'south': 'east', 'north': 'west', 'west': 'south', 'east': 'north'}[front]
        left = {'north': 'south', 'south': 'north', 'west': 'east', 'east': 'west'}[right]
        g = lambda a, y, d: side_at(front, a, y, -d)
        parts = cornered(0, 5, (front,))
        for i in range(N):
            quads, sides, under = [], {left: [], right: []}, {}
            for n, (stones, y0, d0, d1) in enumerate(((low, 0, 0, 9), (high, 8, 8, 16))):
                u = lambda x, i=i: num((i * 16 + x) / 8)
                v = lambda row, n=n: num((row + 32 * n) / 4)
                for a, b, ha, oa, hb, ob in stones:
                    for way in (0, -wide):
                        x0, x1 = max(a + .3 + way, i * 16) - i * 16, min(b - .3 + way, i * 16 + 16) - i * 16
                        if x1 - x0 < .05: continue
                        at = lambda x, p, q: p + (q - p) * (x + i * 16 - a - way) / (b - a)
                        (h0, o0), (h1, o1) = ((at(x, ha, hb), at(x, oa, ob)) for x in (x0, x1))
                        y, foot_ = y0 + 8, y0 - 1.2
                        quads += [quad('#steps', (g(x0, y + h0 - CH, d0 - o0), g(x0, foot_, d0 - o0), g(x1, foot_, d0 - o1), g(x1, y + h1 - CH, d0 - o1)), ((u(x0), v(17)), (u(x0), v(32)), (u(x1), v(32)), (u(x1), v(17))), front if n == 0 else None),
                                  quad('#steps', (g(x0, y + h0, d0 - o0 + CH), g(x0, y + h0 - CH, d0 - o0), g(x1, y + h1 - CH, d0 - o1), g(x1, y + h1, d0 - o1 + CH)), ((u(x0), v(15)), (u(x0), v(17)), (u(x1), v(17)), (u(x1), v(15))), None, ambientocclusion=False),
                                  quad('#steps', (g(x0, y + h0, d1), g(x0, y + h0, d0 - o0 + CH), g(x1, y + h1, d0 - o1 + CH), g(x1, y + h1, d1)), ((u(x0), v(0)), (u(x0), v(15)), (u(x1), v(15)), (u(x1), v(0))), 'up' if n else None)]
                        if n: quads.append(quad('#steps', (g(x1, y + h1, 16), g(x1, y - .5, 16), g(x0, y - .5, 16), g(x0, y + h0, 16)), ((u(x1), v(18)), (u(x1), v(19)), (u(x0), v(19)), (u(x0), v(18)))))
                        for x, h, o, side in ((x0, h0, o0, left), (x1, h1, o1, right)):
                            edge = x < .01 if side == left else x > 15.99
                            if edge and n == 0: under[side] = y + h
                            y1, d2 = (foot_, d1) if not edge else (0 if n == 0 else under[side], 16)
                            q = (g(x, y + h, d2), g(x, y1, d2), g(x, y1, d0 - o), g(x, y + h, d0 - o))
                            q = q if side == left else q[::-1]
                            if edge:                                    # worn off as the edge is, or a tip of it would stand out before that
                                nose = d0 - o + CH
                                for four in ((g(x, y + h, d2), g(x, y1, d2), g(x, y1, nose), g(x, y + h, nose)), (g(x, y + h, nose), g(x, y1, nose), g(x, y1, d0 - o), g(x, y + h - CH, d0 - o))):
                                    sides[side].append(quad('#side', four if side == left else four[::-1], ((0, 0), (0, 16), (16, 16), (16, 0)), side))
                            else: quads.append(quad('#steps', q, ((u(x), v(0)), (u(x), v(30)), (u(x) + .02, v(30)), (u(x) + .02, v(0)))))
                    x = (b - i * 16) % wide                             # what one sees between it and the next
                    if .3 < x < 15.7:
                        x0, x1, y = x - .4, x + .4, y0 + 8
                        w = ((u(x0), v(24)), (u(x0), v(30)), (u(x1), v(30)), (u(x1), v(24)))
                        quads += [quad('#steps', (g(x0, y - DEEP, d0 + DEEP), g(x0, y0 - 1.2, d0 + DEEP), g(x1, y0 - 1.2, d0 + DEEP), g(x1, y - DEEP, d0 + DEEP)), w),
                                  quad('#steps', (g(x0, y - DEEP, d1), g(x0, y - DEEP, d0 + DEEP), g(x1, y - DEEP, d0 + DEEP), g(x1, y - DEEP, d1)), w),
                                  *([quad('#steps', c, w) for q in [(g(x0, y - .5, 15.95), g(x0, y - DEEP, 15.95), g(x1, y - DEEP, 15.95), g(x1, y - .5, 15.95))] for c in (q, q[::-1])] if n else [])]
            parts.append({'every': every(front, i, N), 'quads': quads})
            for side in (left, right):
                if sides[side]: parts.append({'when': {side: False}, 'every': every(front, i, N), 'quads': sides[side]})
        from .surfaces import _face
        back = {'south': 'north', 'north': 'south', 'west': 'east', 'east': 'west'}[front]
        shell = [_face('down', '#side'), _face(back, '#side', (0, 0, 0), (16, 15.5, 16))]
        names[facing] = []
        for j, over_ in enumerate([None, *overs]):
            name = f'{id}_{facing}' + (f'_{j}' if j else '')
            more = []
            if over_:
                for n, (y, d0, d1) in enumerate(((8.62, .8, 8), (16.62, 8.8, 16))):
                    more.append(quad('#over', (g(0, y, d1), g(0, y, d0), g(16, y, d0), g(16, y, d1)), ((0, 8 * n), (0, 8 * n + 8), (16, 8 * n + 8), (16, 8 * n)), None, shade=False, ambientocclusion=False))
            save_kit(k, name, {'particle': tex['side'], 'side': tex['side'], 'corner': f'{tex["side"]}_corner', 'steps': f'{id}_b' if j % 2 else id, **({'over': over_} if over_ else {})}, {'side': list(sheets['side'])}, more, parts, shell)
            names[facing].append(name)
    states = k._stairs(id)
    for facing, looks in names.items():
        states[f'facing={facing},half=bottom,shape=straight'] = [{'model': f'{k.ns}:block/{looks[j]}', **({'weight': w} if w > 1 else {})} for j, w in ((0, 2), (1, 2), (2, 1), (3, 1))]
    k.raw_state(id, {'variants': states})


def corner(p: Paint) -> None:
    """What sits where a riser stands on a tread, unrolled: above, six texels of it go up the riser, below, ten out over the tread. Cushions of moss, and between them needles and
    leaves the wind has swept together."""
    p.cut(1)
    y, r = p.y - 6, p.rng('corner')
    long, rag = p.cloud(30, 'long', octaves=3)[:1], p.cloud(4, 'rag', octaves=3) - .5
    high = 5.4 * step(long, .14, .56)
    out = 8.6 * step(long, .1, .74) + 1.6 * p.cloud(9, 'out', octaves=2)[:1]
    m = step(np.where(y < 0, -y, y) + rag * 3.4, np.where(y < 0, high, out) + .4, np.where(y < 0, high, out) - .4) * (long > .2)
    h = p.cloud(4.6, 'cushion', octaves=2)
    keep = m.copy()
    # Mould under the needles, where no moss is.
    mould = step(y + rag * 4, 4.6 * p.cloud(14, 'mould', octaves=3)[:1] + 1.2, .4) * (y >= 0)
    p.lay(EARTH, mould, np.clip(.35 + (p.cloud(2, 'crumbs', octaves=2) - .5) * .5, 0, 1))
    p.lay(CUSHION, m, np.clip(.47 + (h - p.shift(h, .8, 1.4)) * 1.4 + (h - .5) * .4 - .2 * step(np.abs(y), 1.6, 0) + (p.cloud(1.7, 'pile', octaves=2) - .5) * .24, 0, 1), up=.4)
    keep = np.maximum(keep, mould)
    for band in range(3):
        some = [(r.uniform(0, p.w), 6 + abs(r.normal(0, 3.2)), r.normal(0, .8), r.uniform(1.4, 2.8)) for _ in range(150)]
        q = p.draw(lambda d, to: [d.line([to(x - math.cos(a) * z, y_ - math.sin(a) * z), to(x + math.cos(a) * z, y_ + math.sin(a) * z)], fill=255, width=round(SS * .7)) for x, y_, a, z in some]) * (y > .2)
        p.lay(BROWN, q * .95, (.3, .5, .72)[band])
        keep = np.maximum(keep, q)
    for tn_, t_, many in ((BROWN, .5, 34), (RED, .55, 16), (STRAW, .3, 14)):
        some = [(r.uniform(0, p.w), 7 + abs(r.normal(0, 3.4)), r.random() * 6.283, r.uniform(1.1, 1.9)) for _ in range(many)]
        q = p.draw(lambda d, to: [d.polygon([to(x + math.cos(a) * z * 1.3, y_ + math.sin(a) * z * 1.3), to(x - math.sin(a) * z * .6, y_ + math.cos(a) * z * .6), to(x - math.cos(a) * z * 1.2, y_ - math.sin(a) * z * 1.2), to(x + math.sin(a) * z * .6, y_ - math.cos(a) * z * .6)], fill=255) for x, y_, a, z in some]) * (y > .2)
        p.lift(-np.clip(p.shift(q, .4, .7) - q, 0, 1) * .1)
        p.lay(tn_, q, t_)
        keep = np.maximum(keep, q)
    p.alpha = keep


def cornered(y: float, on: int = 0, sides=SIDES) -> list[dict]:
    """{@link corner} laid where a riser of ours stands on a tread at the height {@code y} of this block: one sheet up against the riser and one on the tread, square to each other,
    for the game lights what is at a slant from inside the block. {@code on}: how many blocks further the sheet goes on, so that no two steps one over the other are alike."""
    n, parts = 8, []
    for s_, side in enumerate(SIDES):
        if side not in sides: continue
        g = lambda a, h, d: side_at(side, a, h, d)
        for i in range(n):
            u0, u1 = num(((i + on) % n) * 2), num(((i + on) % n) * 2 + 2)
            up, flat_ = num(.72 + .06 * (s_ > 1)), num(y + .66 + .08 * (s_ > 1))      # before and over the stones, which stand out .6; where two sides meet one lies over the other
            parts.append({'when': {side: False}, 'every': every(side, i, n), 'quads': [
                quad('#corner', (g(0, y + 3, up), g(0, y, up), g(16, y, up), g(16, y + 3, up)), ((u0, 0), (u0, 6), (u1, 6), (u1, 0)), side),
                quad('#corner', (g(0, flat_, up - .1), g(0, flat_, 5.4), g(16, flat_, 5.4), g(16, flat_, up - .1)), ((u0, 6), (u0, 16), (u1, 16), (u1, 6)), side, shade=False, ambientocclusion=False)]})
    return parts


def drift(k, id: str, n: int) -> str:
    """What has gathered in the corners of a step, of the lower one and the upper: needles, leaves, a cushion of moss."""
    p = Paint(1, 1, id, 'over', n, wrap=False)
    p.cut(1)
    v = p.y % 16
    keep = np.zeros_like(p.x)
    if n != 2:                                                          # moss that came down from the next one
        c = 7.5 * step(p.cloud(17, 'where', octaves=2)[:1], .1, .8) * step(np.abs(p.x - (9 if n else 22)), 12, 5)
        m = step(v + (p.cloud(5, 'rag', octaves=2) - .5) * 3, c + .4, c - .4) * (c > .8)
        h = p.cloud(4, 'cushion', octaves=2)
        p.lay(CUSHION, m, np.clip(.5 + (h - p.shift(h, .8, 1.4)) * 1.4 + (h - .5) * .4, 0, 1))
        keep = np.maximum(keep, m)
    r = p.rng('leaves')
    for band in range(4):
        some = [(r.uniform(2, 30), abs(r.normal(0, 4.5)) % 14 + 1.2 + 16 * int(r.integers(2)), r.random() * 6.283, r.uniform(1.2, 2.2)) for _ in range((7, 9, 16)[n])]
        m = p.draw(lambda d, to: [d.polygon([to(x + math.cos(a) * z * 1.3, y + math.sin(a) * z * 1.3), to(x - math.sin(a) * z * .6, y + math.cos(a) * z * .6), to(x - math.cos(a) * z * 1.2, y - math.sin(a) * z * 1.2), to(x + math.sin(a) * z * .6, y - math.cos(a) * z * .6)], fill=255) for x, y, a, z in some])
        p.lift(-np.clip(p.shift(m, .4, .7) - m, 0, 1) * .1)
        p.lay((BROWN, RED, BROWN, STRAW)[band], m, (.5, .55, .7, .35)[band])
        keep = np.maximum(keep, m)
    p.alpha = keep
    k.picture(f'textures/block/{id}_over_{n}.png', p)
    return f'{id}_over_{n}'


@makes('shrine_stone', 'shrine_stone_stairs', 'shrine_stone_slab')
def shrine_stone(k):
    """The dressed granite of an approach: plinth, paving and steps, each step of its own stones."""
    side, up = Paint(8, 3, 'shrine_stone'), Paint(6, 4, 'shrine_stone', 'up')
    shrine_side(side), shrine_top(up)
    shared(k, stone_foot=foot())
    sizes, id = {'side': (8, 3), 'up': (6, 4), 'foot': (8, 1)}, 'shrine_stone_stairs'
    r = np.random.default_rng(seed_of(id))
    low, high = step_stones(r, 128), step_stones(r, 128)
    for look, name in enumerate((id, f'{id}_b')):
        p = Paint(8, 2, id)
        risers_and_treads(p, low, high, look)
        k.picture(f'textures/block/{name}.png', p)
    p = Paint(8, .5, 'shrine_stone', 'corner')
    corner(p)
    p.unless_said('moss')
    k.picture('textures/block/shrine_stone_corner.png', p)
    stone_block(k, 'shrine_stone', {'side': side, 'up': up, 'foot': 'stone_foot', 'edge': id, 'corner': 'shrine_stone_corner'}, sizes,
                laid_on('#foot', .2, {'down': False}) + edging(high, 1, 16, {'up': False}, True) + cornered(8, 3), True, True,
                (spread, _litter(.24, 1), spread, _litter(.1, 0)), (0, 0, 1, 0, 2, 0, 3, 4, 0), edge=(id, low))
    _steps(k, id, low, high, sizes, {'side': 'shrine_stone', 'up': 'shrine_stone_up'}, [drift(k, id, n) for n in range(3)])


# --- Ground, put out ------------------------------------------------------------------------------------------------------

# How high above the ground their edges lie, to the north, south, west and east (nature.FRINGE): flagstones under the grass of the next one, moss over it.
# Those of the flagstones lie between the heights of what is strewn on them (litter .28, moss .31 and .40), or both would flicker.
RIM = {'flagstone_path': (.355, .355, .45, .45), 'moss_ground': (1.08, 1.13, 1.18, 1.23)}
FRINGE.update(RIM)
LINE = 6


def rim(k, id: str, over: Paint, hang_: Paint, out_: float = 8, in_: float = 12) -> list[dict]:
    """Where this ground ends, as nature's {@code fringe} has it: strips that lie over the next one, and one that hangs down where that is lower."""
    sheet_ = Paint(4, 3, id, 'rim')
    sheet_.cut(1)
    for p, row in ((over, 0), (hang_, 48)):
        a = slice(row * SS, row * SS + p.H)
        sheet_.lab[a] = np.where((p.alpha > .5)[..., None], p.lab, p.lab[p.alpha > .5].mean(0))
        sheet_.alpha[a] = p.alpha
    sheet_.lab[slice(40 * SS, 48 * SS)] = sheet_.lab[slice(0, 40 * SS)].mean((0, 1))
    sheet_.lab[slice(80 * SS, None)] = sheet_.lab[slice(48 * SS, 80 * SS)].mean((0, 1))
    k.picture(f'textures/block/{id}_rim.png', sheet_)
    parts, down = [], 16 / 3
    for side, high in zip(SIDES, RIM[id]):
        y = 16 + high
        for i in range(4):
            u0, u1 = i * 4, i * 4 + 4
            g = lambda a, o: side_at(side, a, y, o)
            parts.append({'when': {side: False}, 'every': every(side, i, 4), 'quads': [quad('#rim', (g(0, -in_), g(0, out_), g(16, out_), g(16, -in_)),
                          ((u0, (out_ + in_) / 16 * down), (u0, 0), (u1, 0), (u1, (out_ + in_) / 16 * down)), 'up', shade=False, ambientocclusion=False)]})
            g, top = lambda a, y_: side_at(side, a, y_, 1.1), 16 + LINE / 2
            parts.append({'when': {side: False, 'up': False}, 'every': every(side, i, 4), 'quads': [quad('#rim', (g(0, top), g(0, top - 16), g(16, top - 16), g(16, top)),
                          ((u0, 1.5 * down), (u0, 2.5 * down), (u1, 2.5 * down), (u1, 1.5 * down)), side, shade=False, ambientocclusion=False)]})
    return parts


def earth_block(k, id: str, up: Paint, high: int, side: str, under: str, edge: list[dict], over_: list, order: tuple) -> None:
    """A block of ground: {@code under} is its side where the same ground is on it, {@code over_}: what lies on one or another."""
    k.picture(f'textures/block/{id}.png', up)
    faces = lambda tex: [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {f: {'texture': tex, 'cullface': f} for f in SIDES}}]
    names = []
    for n, fn in enumerate(over_):
        quads, more = [], {}
        if fn:
            p = Paint(1, 1, f'{id}_over_{n}', wrap=False)
            fn(p)
            p.unless_said('leaf')
            k.picture(f'textures/block/{id}_over_{n}.png', p)
            more = {'over': f'{id}_over_{n}'}
            quads = [LYING]
        names.append(f'{id}_{n}')
        save_kit(k, names[-1], {'particle': id, 'up': id, 'side': side, 'under': under, 'rim': f'{id}_rim', **more}, {'up': [round(up.w / 32), high], 'side': [8, 1], 'under': [8, 4]}, quads,
                 [{'when': {'up': False}, 'elements': faces('#side')}, {'when': {'up': True}, 'elements': faces('#under')}] + edge,
                 [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {'up': {'texture': '#up', 'cullface': 'up'}, 'down': {'texture': '#under', 'cullface': 'down'}}}])
    k.state(id, {'': [names[i] for i in order]}, False)
    k.json(f'models/item/{id}.json', {'parent': f'{k.ns}:block/{names[0]}'})
    k.show(id, *[(id, x, y, z) for x in range(3) for z in range(3) for y in range(2) if x + z < 4 - y], *[('town_turf' if x > z else 'town_soil', x, 0, z) for x in range(4) for z in range(4) if x + z >= 4])


def tufts_down(q: Paint, count: int = 300, long=(3, 11), t=(.14, .64), straw: float = .1) -> None:
    """Grass over the edge of a bank."""
    hang(q, 'bank', lambda x: LINE, count, long, t=t, straw=straw)


@makes('flagstone_path')
def flagstone_path(k):
    """A path of flat stones in moss and earth: none is square, some are half under, and the last ones lie out in the grass."""
    mossy_side(k)
    p = Paint(8, 6, 'flagstone_path')
    flag_top(p)
    q = Paint(4, 1.25, 'flagstone_path', 'rim')
    m, edge = flags(q, 26, 17, whole=(1.6, 30))
    a, b = ragged(q, (.6, 9))
    sward(q, 1 - m, 170, 'joints', (1.6, 3.8), t=(.3, .75))
    keep = np.maximum(step(np.minimum(np.minimum(a, b), q.y - 1), 0, .5), step(edge, -.6, .2) * m)
    q.cut(1 - keep)
    h = Paint(4, 1, 'flagstone_path', 'hang')
    moss_bed(h, 'hang', .4)
    far = LINE + 1 + 6 * h.cloud(13, 'far', octaves=3)[:1] + (h.cloud(4, 'rag', octaves=3) - .5) * 4
    h.cut(1 - step(h.y, LINE - 1.2, LINE - .6) * step(h.y, far + .4, far - .4))
    tufts_down(h, 260)
    h.cut(h.y > 27)
    earth_block(k, 'flagstone_path', p, 6, 'moss_ground_side', 'town_soil_side', rim(k, 'flagstone_path', q, h), [None, _litter(.16, 1), _tussock(1, SEDGE, .14, size=(4, 6.5))], (0, 0, 0, 1, 0, 2, 1, 0))


def mossy_side(k) -> None:
    """Earth with a deep edge of moss over it; the path has it too."""
    from .nature import dug
    under = Paint(8, 4, 'town_soil_side')
    dug(under)
    side = under.crop(0, 0, 256, 32, 'moss_ground', 'side')
    side.wrap = True
    over = Paint(8, 1, 'moss_ground', 'over side')
    h = moss_bed(over, 'side', .52)
    high = 5 + 17 * side.cloud(17, 'high', octaves=3)[:1] + (side.cloud(5, 'rag', octaves=3) - .5) * 8
    m = step(high - side.y, -.4, .5)
    fibres(side, 'under the moss', 80, (5, 16), (.3, .7), t=(.4, .8), down=1, top=12)
    side.lift(-np.clip(side.shift(m, .4, 2.2) - m, 0, 1) * .14)
    side.lab = side.lab * (1 - m[..., None]) + over.lab * m[..., None]
    side.lift(-m * step(high - side.y, 6, 0) * .07, flat=True)
    shared(k, moss_ground_side=side)


@makes('moss_ground')
def moss_ground(k):
    """The floor of an old wood: moss over everything, deep and quiet."""
    p = Paint(8, 6, 'moss_ground')
    moss_top(p)
    mossy_side(k)
    q = Paint(4, 1.25, 'moss_ground', 'rim')
    h = moss_bed(q, 'rim', .5)
    needles(q, 'rim', 60, where=step(h, .7, .15))
    a, b = ragged(q, (1, 9))
    m = step(np.minimum(np.minimum(a + np.clip(h, 0, 1.2) * 3 - 1.5, b), q.y - 1), 0, .5)
    q.lift(np.clip(m - q.shift(m, 0, 1.2), 0, 1) * .06 - np.clip(m - q.shift(m, 0, -1.6), 0, 1) * .1, flat=True)
    q.cut(1 - m)
    d = Paint(4, 1, 'moss_ground', 'hang')
    h = moss_bed(d, 'hang', .46)
    far = LINE + 2 + 13 * step(d.cloud(17, 'far', octaves=3)[:1], .2, .9) + (np.clip(h, 0, 1.2) - .5) * 4
    m = step(d.y, LINE - 2.2 - h, LINE - 1.4 - h) * step(d.y, far + .4, far - .4)
    d.lift(-step(d.y, far - 5, far) * .1, flat=True)
    d.cut(1 - m)
    d.cut(d.y > 29)
    earth_block(k, 'moss_ground', p, 6, 'moss_ground_side', 'town_soil_side', rim(k, 'moss_ground', q, d), [None, _litter(.2, 2), _tussock(2, SEDGE, .1, size=(4, 7)), _tussock(1, SWARD, .06, clover=22)], (0, 0, 1, 0, 2, 0, 0, 3, 1, 0))


@makes('slip_earth')
def slip_earth(k):
    """What a slope is made of, where it came down: yellow brown, stones in it, torn roots over its edge."""
    side, up, q = Paint(8, 5, 'slip_earth'), Paint(8, 4, 'slip_earth', 'up'), Paint(8, 1, 'slip_earth', 'roots')
    slip_side(side), slip_top(up)
    q.fill(EARTH, .4)
    q.cut(1)
    n = q.cloud(26, 'deep', octaves=3)[:1]
    far = 1 + 8 * step(n, .3, .95) + (q.cloud(5, 'rag', octaves=3) - .5) * 4
    m = step(q.y, far + .4, far - .4)
    q.fill(EARTH, np.clip(.44 + (q.cloud(4, 'clod', octaves=3) - .5) * .7, 0, 1))
    q.lift(-step(q.y, far - 2, far) * .08)
    keep = np.maximum(m, roots(q, 'torn', 30, (5, 22), (.7, 1.7), .7, t=.55, top=(0, 1)))
    q.alpha = keep
    hang(q, 'grass', lambda x: .4, 150, (2.5, 8))
    q.cut(q.y > 28)
    k.picture('textures/block/slip_earth_roots.png', q)
    stone_block(k, 'slip_earth', {'side': side, 'up': up, 'roots': 'slip_earth_roots'}, {'side': (8, 5), 'up': (8, 4), 'roots': (8, 1)}, laid_on('#roots', .5, {'up': False}))


# --- Loose stone ----------------------------------------------------------------------------------------------------------


def _grain(tn: Tone, key: str, t: float = .55) -> Paint:
    """Stone seen close, of one shade: what its faces have in common."""
    p = Paint(4, 4, 'grain', key).fill(tn, t)
    p.lift((p.cloud(28, 'broad', octaves=3) - .5) * .06 + (p.cloud(8, 'mid', octaves=4) - .5) * .07 + (p.cloud(2, 'fine', octaves=2) - .5) * .03, flat=True)
    p.lab[..., 2] += (p.cloud(20, 'warm', octaves=2) - .4) * .006
    return p


for _n, _tn in (('boulderstone', ROCK), ('fieldstone', FIELD), ('cutstone', GRANITE)):
    materials.PLAIN.setdefault(_n, lambda tn=_tn, n=_n: Mat(lambda: _grain(tn, n), edge=.05, grime=.3, ao=.8, of='stone'))


def _field(key: str, cell: float) -> np.ndarray:
    from ..surface import noise
    return noise(256, 256, cell, 'loose stone', key, octaves=3)


def through(key: str, cell: float, at: np.ndarray, *mix) -> np.ndarray:
    """Noise that goes through a thing, so that it runs on from one of its faces to the next: {@code at} its places in sixteenths; 8 blots of {@code cell} texels to 64 of them."""
    a, b = (at @ np.array(m) * 4 for m in (mix or ((1, .31, .23), (-.27, .37, 1))))
    n = _field(key, cell * 2)
    i, j = np.floor(a).astype(int), np.floor(b).astype(int)
    fa, fb = a - i, b - j
    g = lambda u, v: n[v % 256, u % 256]
    return (g(i, j) * (1 - fa) + g(i + 1, j) * fa) * (1 - fb) + (g(i, j + 1) * (1 - fa) + g(i + 1, j + 1) * fa) * fb


def stone_face(key: str, moss: float, bright: float = 0, water: bool = False, foot: float = 1.5):
    """How the faces of a loose stone are painted: each as light as it looks to the sky (the game's own shade by side taken back first: it knows six sides
    only). Moss lies as a cap over all that looks up and hangs down from there by {@code moss} sixteenths at most, further on the north, with bare places; and
    it stands {@code foot} high where the stone meets the ground."""
    def face(i: int):
        def on(p):
            n = p.normal
            ax = np.abs(n * (1, 1.002, 1.001))
            game = (1.0 if n[1] > 0 else .5) if ax[1] >= ax.max() else .8 if ax[2] >= ax[0] else .6
            r = np.random.default_rng(seed_of(key, i))
            want = .67 + .33 * max(0, n[1]) - .16 * max(0, -n[1]) + r.uniform(-.05, .05) + bright
            p.lab[..., 0] *= (want / game) ** .75
            p.lift((through(key + 'blot', 26, p.at) - .5) * .09, flat=True)
            for c in range(1 + (p.w * p.h > 500)):
                if r.random() < .6: p.lift(-p.crack(r.random() * p.w, r.random() * p.h, r.uniform(8, 22), r.random() * 360, i, c, width=.6, wander=.3, fork=.12) * .13)
            if water and n[1] < .4:
                p.lay(Tone('#34372c', '#4a4e40', of='damp'), p.runs('wet', i, count=max(1, p.w // 26), length=(p.h * .5, p.h * 1.2), width=(2, 6), soft=1.8, top=0) * .36, .5)
            if not moss: return
            deep = np.full_like(p.x, 99.0)                              # how far under the faces that look up
            for m_, d in p.planes:
                if m_[1] > .45: deep = np.minimum(deep, np.maximum(0, d - p.at @ m_))
            where, rag = through(key + 'where', 34, p.at), through(key + 'rag', 9, p.at)
            reach = moss * (step(where, .25, .85) * (1.25 if n[2] < -.3 else .8) + (rag - .5) * .5) + (.4 if where.mean() > .4 else 0)
            y = p.at[..., 1] - p.low
            mask = np.maximum(step(deep - reach, .5, -.6), step(y - foot * (.3 + 1.6 * rag), .5, -.5))
            h = through(key + 'cushion', 10, p.at)
            m = step(mask + (h - .5) * .4, .42, .58)
            p.lift(-np.clip(p.shift(m, .2, 1.2) - m, 0, 1) * .12)
            p.lay(CUSHION, m * .95, np.clip(.4 + .2 * max(0, n[1]) + (h - .5) * .36 + (h - p.shift(h, .9, 1.6)) * 1.2 + (p.cloud(1.7, 'pile', i, octaves=2) - .5) * .2 - (.1 if n[1] < .3 else 0), 0, 1), up=.5)
        return on
    return face


def stone_lump(s: Solid, planes, mat: str, face, name: str, **kw) -> None:
    """{@code nature.lump}, whose painter also finds the way the face looks ({@code p.normal})."""
    from .nature import lump
    unit = [np.array(n, float) / np.linalg.norm(n) for n, _ in planes]
    far = [d / np.linalg.norm(n) for n, d in planes]
    m = s.stack[-1][0]

    def on(i: int):
        fn = face(i)

        def paint(p):
            p.normal, p.low = m @ unit[i], -far[1]                      # as it lies; in its own frame: how far down it goes, and all its faces
            p.planes = [(u, d) for u, d in zip(unit, far)]
            fn(p)
        return paint
    lump(s, planes, mat, on, name=name, **kw)


def round_planes(r, size, sides: int = 7, tops: int = 4, flat_: float = .75, under: bool = True) -> list:
    """A field stone about {@code size} (wide, high, deep), its middle at 0: worn round, so many faces about, so many leaning in above."""
    w, h, d = (v / 2 for v in size)
    far = lambda n: math.sqrt((n[0] * w) ** 2 + (n[1] * h) ** 2 + (n[2] * d) ** 2)
    planes = [((r.normal(0, .1), 1, r.normal(0, .1)), h * r.uniform(.82, .95)), ((0, -1, 0), h * (.8 if under else 1))]
    turn = r.random() * 6.283
    for i in range(sides):
        a = turn + 2 * math.pi * (i + r.uniform(-.25, .25)) / sides
        n = np.array((math.cos(a), r.uniform(-.25, .3), math.sin(a)))
        n = n / np.linalg.norm(n)
        planes.append((n, far(n) * r.uniform(.84, .98)))
    for i in range(tops):
        a = turn + 2 * math.pi * (i + .5 + r.uniform(-.25, .25)) / tops
        n = np.array((math.cos(a), r.uniform(.8, 1.4), math.sin(a)))
        n = n / np.linalg.norm(n)
        planes.append((n, far(n) * r.uniform(flat_, .93)))
    return planes


def cut_planes(r, size) -> list:
    """A stone somebody squared, with a corner or two gone."""
    w, h, d = (v / 2 for v in size)
    planes = [((0, 1, 0), h), ((0, -1, 0), h), ((1, r.normal(0, .03), 0), w), ((-1, r.normal(0, .03), 0), w), ((0, r.normal(0, .03), 1), d), ((0, r.normal(0, .03), -1), d)]
    for _ in range(2):
        a, b, c = r.choice((-1, 1)), r.choice((-1, 1)), r.choice((-.5, 1))
        n = np.array((a * r.uniform(.6, 1), c * r.uniform(.3, 1), b * r.uniform(.6, 1)))
        n = n / np.linalg.norm(n)
        planes.append((n, (abs(n[0]) * w + abs(n[1]) * h + abs(n[2]) * d) * r.uniform(.72, .86)))
    return planes


@makes('boulder')
def boulder(k):
    """A rock that split long ago: the smaller half has slid down a hand and leans away; moss on all that lies level, more to the north."""
    looks = {}
    for make in ('mossy', 'grey'):
        from .nature import Heap
        s = Heap(f'boulder_{make}')
        moss = 8 if make == 'mossy' else 0
        whole = [((-.1, 1, .07), 20.4), ((0, -1, 0), 0),
                 ((1, .12, .2), 13.4), ((.7, .04, 1), 15.6), ((-.22, .16, 1), 13.2), ((-1, .1, .5), 13.8), ((-1, .2, -.5), 14.0), ((-.14, .06, -1), 13.0), ((.74, .16, -.8), 14.6),
                 ((.8, 1, .5), 23.2), ((-.9, 1, .5), 22.8), ((-.2, 1, -1), 23.4), ((.9, .9, -.4), 22.6)]
        crack = np.array((1, .22, -.5)) / np.linalg.norm((1, .22, -.5))
        face = lambda key: stone_face(f'{make} {key}', moss, .0 if moss else .02, water=True)
        with s.turned(move=(15.6, 0, 16)):
            stone_lump(s, [*whole, (crack, 5.6)], 'boulderstone', face('big'), 'big')
        with s.turned(('z', -4, (18, 0, 0)), ('y', -4, (6, 0, 0)), move=(16.2, -.5, 15.7)):
            stone_lump(s, [*[(n, d - (3.6 if i == 0 else 3.2 if i > 8 else 0)) for i, (n, d) in enumerate(whole)], (-crack, -5.6)], 'boulderstone', face('small'), 'small')
        r = np.random.default_rng(seed_of('boulder', 'chips'))
        for i, (x, z, w) in enumerate(((27.6, 25.4, 5.2), (24.4, 28.6, 3.6), (3.6, 26.4, 4.2))):
            with s.turned(('y', 40 * i, (0, 0, 0)), ('x', 8, (0, 0, 0)), move=(x, w * .26, z)):
                stone_lump(s, round_planes(r, (w, w * .66, w * .8), 5, 0), 'boulderstone', stone_face(f'{make} chip {i}', moss * .3, .02, foot=.8), f'chip {i}')
        looks[f'make={make}'] = s
    k.big('boulder', (2, 2, 2), None, states=looks, shape=[(3, 0, 4, 28, 15, 28), (5, 15, 6, 22, 20, 26)])


@makes('stone_rubble')
def stone_rubble(k):
    """Stones off a wall: half of them as the field gave them, half squared, one on another, moss on their heads."""
    from .nature import Heap, crumbs
    looks = {}
    heaps = {'small': ((5.2, 1.4, 9.6, 6.4, 3.4, 5.2, 'f'), (11, 1.1, 5.6, 5, 2.6, 4.2, 'c'), (10.8, .9, 11.8, 3.6, 2.2, 3.2, 'f'), (4.4, .7, 4, 3, 1.8, 2.6, 'f')),
             'medium': ((5.2, 2.2, 10, 8, 5, 7, 'f'), (11.6, 2, 9.8, 7, 4.2, 5.4, 'c'), (8, 1.8, 4, 6.4, 4.2, 5, 'f'), (8.6, 5.2, 8.4, 6.6, 3.2, 5, 'c'), (13.4, 1.2, 4, 4, 2.8, 3.4, 'f'), (2.6, 1, 4.4, 3.2, 2.4, 2.8, 'f')),
             'large': ((4.8, 3, 10.6, 9.6, 7, 8.6, 'f'), (11.8, 2.8, 10.4, 8.4, 5.8, 7, 'c'), (7.6, 2.6, 4, 8, 6, 6.4, 'f'), (13.2, 1.8, 3.6, 5, 4, 4.4, 'f'), (7.4, 7.4, 9.4, 8.6, 4.2, 6.2, 'c'), (10.4, 7, 5.8, 6, 4.6, 5.2, 'f'),
                       (8.2, 10.8, 7.8, 6, 3.4, 4.8, 'f'), (1.8, 1.4, 4, 3.4, 2.8, 3, 'f'), (14.2, 1.2, 14.2, 3, 2.4, 2.8, 'f'))}
    for size, stones in heaps.items():
        s = Heap(f'stone_rubble_{size}')
        r = np.random.default_rng(seed_of('stone rubble', size))
        crumbs(s, 0, 0, 16, 16, amount=.32, stones=40, seed=f'stones {size}', tn=EARTH)
        for i, (x, y, z, w, h, d, of) in enumerate(stones):
            lean = 6 if y < 3 else 17
            with s.turned(('y', r.uniform(0, 360) if of == 'f' else r.uniform(-34, 34), (0, 0, 0)), ('x', r.uniform(-lean, lean), (0, 0, 0)), ('z', r.uniform(-lean, lean), (0, 0, 0)), move=(x, y, z)):
                planes = round_planes(r, (w, h, d), 6 if w > 4 else 5, 3 if w > 5 else 0) if of == 'f' else cut_planes(r, (w, h, d))
                stone_lump(s, planes, 'fieldstone' if of == 'f' else 'cutstone', stone_face(f'{size} {i}', (1.6, 0, 3.2, 0)[i % 4] * (1 if w > 4 else .5), .05, foot=(.5, 0, .9, .2)[i % 4]), f'stone {i}', skip=(1,) if y < 3 else ())
        looks[f'size={size}'] = s
    k.states('stone_rubble', {f'size={n}': looks[f'size={n}'] for n in ('medium', 'small', 'large')},
             shape={'size=small': [(2, 0, 3, 14, 2, 13)], 'size=medium': [(1, 0, 1, 15, 5, 14)], 'size=large': [(1, 0, 1, 16, 6, 15), (3, 6, 4, 13, 11, 13)]})
