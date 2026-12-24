"""What stands on the way to a god's house in the woods: the gate, stone lanterns, stone figures, the box for coins, the rack of
wishes. Stone that was cut by hand and timber that was painted red, thirty years after the last who looked after them.

They are painted by where each spot lies on the whole thing ({@link Carved}), so moss, rain and worn paint run on round every
corner; what one of them is made of is said by a painter that is handed that place, the way the face looks and how deep in a
corner it lies.
"""
from __future__ import annotations

import math
from dataclasses import replace

import numpy as np

from .. import materials
from ..solid import Mat, Patch, Solid, _spread
from ..surface import SS, Paint, Tone, seed_of, step
from . import makes
from .nature import CUSHION, FERN, GRASS, IVY, STRAW, Growth

STONE = Tone('#3b3c36', '#53544b', '#6b6c61', '#828377', '#99998c', '#afaea0', '#c1bfb0', of='stone')
PALE = Tone('#7d8073', '#989b8b', '#b0b2a1', '#c3c4b4', of='stone')                                # lichen: old, pale, in rounds
TIMBER = Tone('#322d26', '#494338', '#61594a', '#7b705d', '#928774', '#aaa08c', of='wood')         # bare, silvered by the weather
RED = Tone('#44241f', '#642f28', '#7f3f33', '#96503f', '#a9634f', '#b87a65', of='paint')
CAP = Tone('#24241f', '#36362f', '#4a4a42', '#5f5e54', '#77756a', of='wood')
MOSS = Tone('#2b2f1c', '#3d4427', '#505834', '#636c42', '#798152', '#919768', of='moss')
ROPE = Tone('#4a412c', '#685c40', '#877957', '#a39570', '#bcaf8b', of='straw')
CLOTH = Tone('#74736a', '#929187', '#adaba0', '#c5c3b7', '#d6d4c8', of='cloth')
WET = '#33362b'


def _plain(of: str, colour: str, **kw):
    return lambda: Mat(lambda: Paint(1, 1, 'plain', of).fill(colour), **{'edge': 0, 'grime': .22, 'ao': .8, 'of': of, **kw})


for _n, _m in {'hewn': _plain('stone', '#828377'), 'silvered': _plain('wood', '#7b705d'), 'strawed': _plain('straw', '#a39570', grime=.1, ao=.7),
               'ragged': _plain('cloth', '#adaba0', grime=.15, ao=.6), 'mossed': _plain('moss', '#505834', grime=0, ao=.6)}.items():
    materials.PLAIN.setdefault(_n, _m)


# --- Painting by the place ------------------------------------------------------------------------------------------------


_GRID = {}


def field3(at: np.ndarray, cell, *key, octaves: int = 3, rough: float = .5) -> np.ndarray:
    """Noise in space, 0 to 1 and .5 in the middle: the same place has the same number on whatever face it lies. {@code cell}: how
    large its blobs are, in sixteenths; three numbers for ones drawn out along an axis."""
    if key not in _GRID:
        _GRID[key] = np.random.default_rng(seed_of('field3', *key)).random((32, 32, 32))
    g, out, amp, total = _GRID[key], 0.0, 1.0, 0.0
    q = at / np.array(cell, float) + 7.3
    for o in range(octaves):
        i = np.floor(q).astype(int)
        f = q - i
        f = f * f * (3 - 2 * f)
        v = 0.0
        for a in (0, 1):
            for b in (0, 1):
                for c in (0, 1):
                    w = (f[..., 0] if a else 1 - f[..., 0]) * (f[..., 1] if b else 1 - f[..., 1]) * (f[..., 2] if c else 1 - f[..., 2])
                    v = v + w * g[(i[..., 0] + a) % 32, (i[..., 1] + b) % 32, (i[..., 2] + c) % 32]
        out, total, amp, q = out + amp * v, total + amp, amp * rough, q * 2.03 + 11.7
    return np.clip((out / total - .5) * 1.75 + .5, 0, 1)


class Bent(Patch):
    """A face whose corners need not quite lie in one plane: it is painted as if they did and reaches to where they are, so nothing gapes beside it."""
    real: list | None = None                                            # its corners' places, in the order of its outline

    def corner(self, a: float, b: float) -> np.ndarray:
        if self.real is None:
            return super().corner(a, b)
        at = self.poly or [(0, 0), (0, 1), (1, 1), (1, 0)]
        return self.real[min(range(len(at)), key=lambda i: abs(at[i][0] - a) + abs(at[i][1] - b))]


class Carved(Solid):
    """A {@link Solid} whose painters know where they are: in {@code p.at} the place of each of their texels (x, y, z in the drawing's
    sixteenths), in {@code p.n} the way the face looks, in {@code p.dark} how deep in a corner it lies (0 to 1), in {@code p.rim} how near a
    sharp edge (1 on it); {@code p.f(cell, key)} is {@link field3} there. {@code weather}: a painter that goes over every face last."""

    def __init__(self, name: str, weather=None, **kw):
        super().__init__(name, **{'dirt': .7, **kw})
        self.weather, self.known = weather, {}

    def quad(self, q, mat, on=None, both: bool = False, **kw) -> None:
        """As ever; but the back of a sheet seen from both sides is its front's picture again, turned about."""
        n = len(self.patches)
        super().quad(q, mat, on, both, **kw)
        if both:
            self.patches[n].two, self.patches[n + 1].same = True, self.patches[n]

    def _bake(self, pa: Patch, mats) -> None:
        if hasattr(pa, 'same'):
            return
        was = pa.on

        def on(p: Paint):
            self._place(p, pa)
            if was:
                was(p)
            if self.weather and pa.mat not in ('growth', 'mossed', 'ragged', 'strawed'):
                self.weather(p)
        pa.on = on
        try:
            super()._bake(pa, mats)
        finally:
            pa.on = was
            self.known.pop(id(pa), None)

    def _pack(self) -> None:
        every = self.patches
        self.patches = [pa for pa in every if not hasattr(pa, 'same')]
        super()._pack()
        self.patches = every
        for pa in every:
            if hasattr(pa, 'same'):
                x0, y0, x1, y1 = pa.same.uv
                pa.uv = (x1, y0, x0, y1)

    def _place(self, p: Paint, pa: Patch) -> None:
        k = p.k
        uh, vh = pa.u / np.linalg.norm(pa.u), pa.v / np.linalg.norm(pa.v)
        coarse = lambda: ((np.arange(p.h) + .5)[:, None, None] / k * vh + (np.arange(p.w) + .5)[None, :, None] / k * uh + pa.p)
        texels, wide = coarse(), (p.H, p.W)
        p.at = pa.p + p.x[..., None] / k * uh + p.y[..., None] / k * vh
        p.n_ = pa.n
        big = lambda a: _spread(np.pad(a, ((0, 1), (0, 1)), mode='edge')[:max(2, p.h), :max(2, p.w)], *wide) if min(p.h, p.w) < 2 else _spread(a, *wide)
        p.f = lambda cell, *key, **kw: big(field3(texels, cell, *key, **kw))
        lu, lv = np.linalg.norm(pa.u), np.linalg.norm(pa.v)
        gw, gh = max(3, min(48, math.ceil(lu / 1.0) + 1)), max(3, min(48, math.ceil(lv / 1.0) + 1))
        s, t = np.meshgrid((np.arange(gw) + .5) / gw, (np.arange(gh) + .5) / gh)
        at = pa.p + s.reshape(-1, 1) * pa.u + t.reshape(-1, 1) * pa.v
        dark = super()._dark(at + pa.n * .06, pa, uh)
        if hasattr(pa, 'two'):                                          # one picture for both sides: as light as the lighter
            dark = np.minimum(dark, super()._dark(at - pa.n * .06, replace(pa, n=-pa.n), uh))
        self.known[id(pa)] = dark
        p.dark = _spread(dark.reshape(gh, gw), *wide)
        pts = np.array(pa.poly or [(0, 0), (0, 1), (1, 1), (1, 0)]) * (lu * k, lv * k)
        sharp = getattr(pa, 'sharp', None) or [1] * len(pts)
        p.rim = np.zeros_like(p.x)
        for i in range(len(pts)):                                       # edge i runs from corner i to the next
            a, b = pts[i], pts[(i + 1) % len(pts)]
            e = b - a
            far = np.abs((p.x - a[0]) * e[1] - (p.y - a[1]) * e[0]) / max(1e-6, np.hypot(*e))
            p.rim = np.maximum(p.rim, sharp[i] * step(far, 2.2, .3))

    def _dark(self, q, pa, uh):
        return self.known[id(pa)] if id(pa) in self.known else super()._dark(q, pa, uh)

    def models(self, texture, size=None, free=False):
        """Faces that reach out of their block take no corner shading from the game: it is worked out from inside the cube."""
        out = super().models(texture, size, free)
        for m in out.values():
            for q in m.get('quads', []):
                if any(not -.01 <= c <= 16.01 for pt in q['points'] for c in pt[:3]):
                    q['ambientocclusion'] = False
        return out

    def again(self, back: str, front: str) -> None:
        """The face of one name has the picture of the other's, turned about: the back of a beam, which nobody sees together with its front."""
        by = {pa.name: pa for pa in self.patches}
        by[back].same = by[front]

    # -- shapes ---------------------------------------------------------------------------------------------------------
    def face(self, pts, mat: str, on=None, along=None, sharp=None, hull: int = -1, both: bool = False, toward=None, detail: float = 1.0, name: str = 'face', lit: int = 0,
             keep: bool = False) -> None:
        """A flat face by its corners, seen from the side round which they turn left, or from {@code toward}, a way to look out. {@code along}: which way its
        picture runs (level, if not said); {@code sharp}: for each edge, from corner to corner, how much of an edge it is."""
        m, t = self.stack[-1]
        c = np.array([m @ np.array(p, float) + t for p in pts])
        n = np.cross(c[1] - c[0], c[2] - c[0])
        for i in range(1, len(c) - 1):                                  # the widest of its corners says best which way it looks
            o = np.cross(c[i] - c[0], c[i + 1] - c[0])
            n = o if np.linalg.norm(o) > np.linalg.norm(n) else n
        n = n / np.linalg.norm(n)
        if toward is not None and n @ (m @ np.array(toward, float)) < 0:
            c, n = c[::-1], -n
            sharp = sharp and [sharp[(len(c) - 2 - i) % len(c)] for i in range(len(c))]
        for back in (False, True) if both else (False,):
            w = -n if back else n
            uh = np.cross((0, 1, 0), w) if along is None else m @ np.array(along, float)
            uh = uh - w * (uh @ w)
            for other in ((1.0, 0, 0), (0, 0, -1.0)):                   # it looks along it: some other way then
                uh = uh if np.linalg.norm(uh) > .05 else np.array(other) - w * (w @ other)
            uh = uh / np.linalg.norm(uh)
            vh = np.cross(uh, w)
            if along is not None and vh[1] > .2:                        # the picture's top is up
                uh, vh = -uh, -vh
            a, b = (c - c[0]) @ uh, (c - c[0]) @ vh
            size = max(.05, np.ptp(a)), max(.05, np.ptp(b))
            poly = [(float((x - a.min()) / size[0]), float((y - b.min()) / size[1])) for x, y in zip(a, b)]
            box = len(poly) == 4 and all(min(q, 1 - q) < 1e-3 for v in poly for q in v)
            pa = Bent(c[0] + uh * a.min() + vh * b.min(), uh * size[0], vh * size[1], w, mat, on, hull, -1, '', None if box else poly, detail,
                       lit=lit, keep=keep, name=f'{name}{" back" if back else ""}', cond=self.conds[-1])
            order = [min(range(4), key=lambda i: abs(poly[i][0] - x) + abs(poly[i][1] - y)) for x, y in ((0, 0), (0, 1), (1, 1), (1, 0))] if box else range(len(c))
            pa.real = [c[i] for i in order]                             # a rectangle's go top left, bottom left, bottom right, top right
            if box and sharp:
                pa.sharp = [sharp[i if (i + 1) % 4 == j else j] for i, j in zip(order, order[1:] + order[:1])]
            elif sharp:
                pa.sharp = list(sharp)
            if back:                                                    # its front's picture, turned about
                pa.same, self.patches[-1].two = self.patches[-1], True
            self.patches.append(pa)

    def loft(self, rings, mat, on=None, caps=(True, True), along=None, sharp=(1.0, 1.0), solid: bool = True, skip=(), detail: float = 1.0, ends: float = 1.0, name: str = 'loft') -> None:
        """A body through outlines of as many corners each, one after another. {@code sharp}: how much of an edge there is between its sides and
        between one outline and the next; {@code skip}: sides left out, by their number or (between outlines, side); {@code on} may take the
        face's paint and (between outlines, side); {@code ends}: how fine the two ends are drawn, beside the rest."""
        m, t = self.stack[-1]
        rings = [np.array(r, float) for r in rings]
        mid = np.mean([r.mean(0) for r in rings], 0)
        paint = (lambda i, j: on(i, j)) if getattr(on, 'by', False) else (lambda i, j: on)
        for i, (r0, r1) in enumerate(zip(rings, rings[1:])):
            hull = -1
            c = (r0.mean(0) + r1.mean(0)) / 2
            faces = []
            for j in range(len(r0)):
                a, b, d, e = r0[j], r0[(j + 1) % len(r0)], r1[(j + 1) % len(r0)], r1[j]
                q = [p for n_, p in enumerate((a, b, d, e)) if np.linalg.norm(p - (a, b, d, e)[n_ - 1]) > 1e-3]
                if len(q) < 3:
                    continue
                n = np.cross(q[1] - q[0], q[2] - q[0]) + (np.cross(q[2] - q[0], q[3] - q[0]) if len(q) == 4 else 0)
                n = n / np.linalg.norm(n)
                if n @ (np.mean(q, 0) - c) < 0:
                    n = -n
                faces.append((j, (a, b, d, e), q, n))
            two = [(i == 0, r0, r0.mean(0) - r1.mean(0)), (i == len(rings) - 2, r1, r1.mean(0) - r0.mean(0))]
            planes = [(n, np.mean(q, 0)) for _, _, q, n in faces]
            for _, r, way in two:
                n = np.cross(r[1] - r[0], r[2] - r[0])
                if np.linalg.norm(n) > 1e-6:
                    planes.append((n / np.linalg.norm(n) * (1 if n @ way > 0 else -1), r.mean(0)))
            if solid:
                hull = self._hull([(m @ n, m @ p + t) for n, p in planes], [m @ p + t for p in (*r0, *r1)])
            for j, (a, b, d, e), q, n in faces:
                if j in skip or (i, j) in skip:
                    continue
                fn, edge = paint(i, j), (sharp[1], sharp[0], sharp[1], sharp[0])
                flat = len(q) == 3 or abs((q[3] - q[0]) @ n) + abs((q[2] - q[1]) @ n) < .2
                turn = lambda v, s_: (v, s_) if np.cross(v[1] - v[0], v[2] - v[0]) @ n > 0 else (v[::-1], [s_[(len(v) - 2 - k) % len(v)] for k in range(len(v))])
                if flat and len(q) == 4:
                    v, s_ = turn([a, b, d, e], list(edge))
                    self.face(v, mat, fn, along, s_, hull, detail=detail, name=f'{name} {i} {j}')
                elif flat:
                    v, s_ = turn(q, [max(sharp) * .5] * 3)
                    self.face(v, mat, fn, along, s_, hull, detail=detail, name=f'{name} {i} {j}')
                else:
                    for v, s_, h in (([a, b, d], [edge[0], edge[1], 0], 'one'), ([a, d, e], [0, edge[2], edge[3]], 'two')):
                        v, s_ = turn(v, s_)
                        self.face(v, mat, fn, along, s_, hull, detail=detail, name=f'{name} {i} {j} {h}')
            for (last, r, way), cap, k_ in zip(two, caps, (0, 1)):
                if last and cap:
                    v = list(r)
                    if np.cross(v[1] - v[0], v[2] - v[0]) @ way < 0:
                        v = v[::-1]
                    self.face(v, cap if isinstance(cap, str) else mat, paint(-1 - k_, 0), None, [sharp[1]] * len(v), hull, detail=detail * ends, name=f'{name} end {k_}')

    def block(self, lo, hi, mat, on=None, along=None, skip=(), sharp: float = 1.0, taper: float = 0, solid: bool = True, detail: float = 1.0, ends: float = 1.0, name: str = 'block') -> None:
        """A box, its top {@code taper} narrower all round; {@code skip}: 0 south, 1 east, 2 north, 3 west, 'top', 'foot'."""
        (x0, y0, z0), (x1, y1, z1) = lo, hi
        k = taper
        self.loft([[(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)], [(x0 + k, y1, z1 - k), (x1 - k, y1, z1 - k), (x1 - k, y1, z0 + k), (x0 + k, y1, z0 + k)]],
                  mat, on, ('foot' not in skip, 'top' not in skip), along, (sharp, sharp), solid, [s for s in skip if isinstance(s, int)], detail=detail, ends=ends, name=name)


def ring(x: float, y: float, z: float, r: float, n: int = 8, phase: float = .5, rz: float | None = None, dent: float = 0, key=0) -> list:
    """Corners round an upright axis; {@code dent}: how uneven it is."""
    g = np.random.default_rng(seed_of('ring', key, n))
    k = 1 + (g.random(n) - .5) * 2 * dent
    return [(x + r * k[i] * math.cos(2 * math.pi * (i + phase) / n), y, z + (rz or r) * k[i] * math.sin(2 * math.pi * (i + phase) / n)) for i in range(n)]


# --- Stone ----------------------------------------------------------------------------------------------------------------


def moss(p: Paint, f: np.ndarray, line: float, key='moss', tn: Tone = MOSS, soft: float = .05) -> np.ndarray:
    """Moss where {@code f} is over the line: thickest in its middle, a shade under its lower edge, lit where it swells."""
    m = step(f, line, line + soft)
    if not m.any():
        return m
    pile = p.f(1.6, key, 'pile', octaves=2)
    thick = np.clip((f - line) / .4, 0, 1)
    p.lift(-np.clip(p.shift(m, 0, 1.1) - m, 0, 1) * .11)
    p.lay(tn, m, np.clip(.24 + .3 * thick + (pile - .5) * .5 + .18 * max(0, p.n_[1]), 0, 1), up=.5)
    return m


def hewn(green: float = .5, base: float = .43, key='stone', foot: float = 5, lichen: float = .5, wet: float = 1.0):
    """Granite cut by hand and left in the rain: mottled in broad flat patches, edges worn round and pale, dark where water runs down from
    an edge, pale lichen in rounds, moss on what lies level, in corners and up from the ground. {@code green}: how much of that; {@code foot}: how high the
    damp of the ground comes up, 0 for a piece that is as damp all over."""
    def on(p: Paint):
        up, y = p.n_[1], p.at[..., 1]
        broad, mid = p.f(9, key, 'broad', octaves=3), p.f(3.2, key, 'mid', octaves=2)
        p.fill(STONE, np.clip(base + (broad - .5) * .32 + (mid - .5) * .16 + .07 * up, 0, 1))
        p.lift(p.rim * (.5 + mid) * .085, flat=True)
        if up < .6:                                                     # water comes down in streaks that keep their place round the whole thing
            run = p.f((1.7, 13, 1.7), key, 'run', octaves=2)
            p.lay(WET, step(run, .6, .78) * .42 * wet)
            p.lift(step(run, .3, .16) * .05)
        spot = p.f(2.6, key, 'spot', octaves=1)
        where = step(p.f(11, key, 'where', octaves=2), .62 - .2 * lichen, .8 - .2 * lichen)
        p.lay(PALE, step(spot, .77, .81) * where * .8, .35 + mid * .5)
        f = p.f(5.5, key, 'moss', octaves=4, rough=.55) * .62 + .3 * max(0, up) + .3 * np.clip(p.dark, 0, .8) + (.26 * step(y, foot, 0) if foot else .26) - .1 * max(0, -up) * 2 - p.rim * .05
        moss(p, f, .95 - .6 * green, key)
    return on


# --- What grows on them -----------------------------------------------------------------------------------------------------


def over(p: Paint, fn, shade: float = .12) -> None:
    """What {@code fn(growth)} draws, laid on what is painted there already, with its shade under it. Places are in the face's own texels."""
    was, clear = p.lab.copy(), p.alpha.copy()
    g = Growth(p, 'over')
    fn(g)
    g.done()
    a, new = p.alpha.copy(), p.lab.copy()
    p.lab, p.alpha = was, clear
    p.lift(-np.clip(p.shift(a, .6, 1.2) - a, 0, 1) * shade, flat=True)
    p.lab = p.lab * (1 - a[..., None]) + new * a[..., None]
    p.be('leaf', a)


def creeper(p: Paint, x: float, z: float, r: float, stems, size=(2.6, 4.2), tn: Tone = IVY, key='ivy') -> None:
    """Ivy up a round post: {@code stems} are paths of (turns round it, height); the same leaves on whichever of its sides they lie."""
    k = p.k
    turn = lambda q: math.atan2(q[2] - z, q[0] - x) / (2 * math.pi)
    a0, a1 = turn(p.at[p.H // 2, 0]), turn(p.at[p.H // 2, -1])
    way = 1 if (a1 - a0 + .5) % 1 - .5 > 0 else -1
    round_ = 2 * math.pi * r * k
    top = p.at[0, 0][1]
    fall = (p.at[0, 0][1] - p.at[-1, 0][1]) / p.h * 1.0 or 1

    def fn(g):
        rng = np.random.default_rng(seed_of('creeper', key))
        lines = [[np.array(q, float) for q in pts] for pts in stems]
        for line in lines:
            for off in (-1, 0, 1):
                g.stalk([(way * (a - a0 + off) * round_, (top - y) / fall) for a, y, _ in line], .9, t=.36)
        for k_ in range(3):                                             # the lower leaves are the darker
            for q0, q1 in (two for line in lines for two in zip(line, line[1:])):
                for _ in range(max(1, int(abs(q1[1] - q0[1]) * (.3 + .55 * (q0[2] + q1[2]) / 2)))):
                    a, y, w = q0 + (q1 - q0) * rng.random()
                    a, y, side = a + rng.normal(0, .012 + .05 * w), y + rng.normal(0, .6), rng.choice((-1, 1))
                    ang, s, t = 90 - side * rng.uniform(20, 70), rng.uniform(*size), (.24, .44, .62)[k_] + rng.normal(0, .06)
                    for off in (-1, 0, 1):
                        g.leaf(way * (a - a0 + off) * round_, (top - y) / fall, ang, s, tn, t, shade=.2)
    over(p, fn)


def sprig(s: Carved, a, b, down: float, up: float, fn, key, detail: float = 2) -> None:
    """A cut-out sheet that stands along the line a to b, from {@code up} above it to {@code down} below, seen from both sides; {@code fn(growth, random)}
    draws on it in texels of a wall."""
    a, b = np.array(a, float), np.array(b, float)

    def on(p):
        g = Growth(p, s.name, key)
        fn(g, g.r)
        g.done()
    s.quad([a + (0, up, 0), a - (0, down, 0), b - (0, down, 0), b + (0, up, 0)], 'growth', on, both=True, detail=detail, shade=False, name=f'sprig {key}')


def shag(up: float, key=0, fern: float = .5, t0: float = 0):
    """Moss that has crept over an edge {@code up} texels under the sheet's top: a mat along it here and there, and rags of that which hang down as far as the
    sheet goes; between them the edge is bare."""
    def fn(g, r):
        q = np.random.default_rng(seed_of('shag', key))
        a, b, c = q.random(3) * 6.28
        much = lambda x: .5 + .3 * math.sin(x * .16 + a) + .2 * math.sin(x * .37 + b) + .16 * math.sin(x * .9 + c)
        for f in range(4):
            for x in np.arange(.5, g.w, 1.15):
                m = (much(x) - .34) / .66 * min(1, x / 3, (g.w - x) / 3)
                if m <= 0: continue
                deep, w = 1.6 + (g.h - up) * m * r.uniform(.45, 1.05) * (1 - .24 * f), r.uniform(.9, 1.7)
                t = t0 + (.1, .26, .42, .58)[f] * (1 + t0 * 2) + r.normal(0, .05)
                g.poly([(x - w, up - .8 * m), (x + w, up - .8 * m), (x + w * .6, up + deep * .6), (x + r.normal(0, .3), up + deep), (x - w * .6, up + deep * .55)], g.colour(MOSS, t))
                g.dot(x, up - .2 - .9 * m * r.random(), w * .7, MOSS, t + .14)
                if f == 3 and r.random() < fern * .12: g.blade(x, up, x + r.normal(0, 2.5), up * r.uniform(0, .5), .9, FERN, .2, .7)
    return fn


def grass(n: int, tn: Tone = GRASS, straw: float = .2, high: float = 1.0):
    """A tuft of blades from the middle of the sheet's foot."""
    from .nature import tuft
    return lambda g, r: tuft(g, r, n, tn, straw=straw, high=high, foot=.2)


# --- The gate ---------------------------------------------------------------------------------------------------------------


POSTS = (22.9, 89.1)                                                    # so far apart that a post and its shoe stand in one column of cells each
LEAN = (1.5, -2.1)                                                      # how far in each has come at the height of the lintel


def lintel(x: float) -> float:
    """How much higher the lintel is there than in its middle: level at first, then it climbs to its ends."""
    return 7.6 * abs((x - 56) / 56) ** 2.3


def grain(p: Paint, axis: int, key, tn: Tone = TIMBER, base: float = .5, checks: float = 1.0) -> None:
    """Bare timber: grain along {@code axis} (0 to 2) and the long cracks it dries into."""
    cell = lambda a, b: tuple(b if i == axis else a for i in range(3))
    long, fine = p.f(cell(2.4, 34), key, 'long', octaves=3), p.f(cell(.95, 15), key, 'fine', octaves=2)
    p.fill(tn, np.clip(base + (long - .5) * .5 + (fine - .5) * .36, 0, 1))
    crack = p.f(cell(1.5, 26), key, 'crack', octaves=1)
    p.lift(-step(np.abs(crack - .5), .045, .015) * step(p.f(cell(3, 18), key, 'here', octaves=1), .5, .62) * .17 * checks)


def painted(axis: int, key, worn=.3, t: float = .5, green: float = 0, after=None):
    """Red paint on timber, going: it is off low down where the rain splashes, along the edges, and in flakes along the grain that run together;
    what is under it has turned grey. {@code worn}: how much of it is gone, a number or a function of the face; {@code green}: what grows on it."""
    cell = lambda a, b: tuple(b if i == axis else a for i in range(3))

    def on(p: Paint):
        y = p.at[..., 1]
        grain(p, axis, key)
        bare = p.lab.copy()
        broad = p.f(12, key, 'sheet', octaves=2)
        p.lay(RED, 1, np.clip(t + (broad - .5) * .42 + (p.f(cell(1.5, 26), key, 'wash', octaves=2) - .5) * .26 + .08 * p.n_[1], 0, 1))
        if axis == 1 and p.n_[1] < .5:                                  # soot and rain in long runs down from the beams
            p.lay('#3f2621', step(p.f((1.5, 40, 1.5), key, 'run', octaves=2), .6, .8) * .5)
        w = worn(p) if callable(worn) else worn
        off = p.f(cell(1.7, 7.5), key, 'flake', octaves=3) * .5 + p.f(cell(6.5, 10), key, 'off', octaves=3) * .5 + w * .5 + p.rim * .16
        m = step(off, .75, .78)
        p.lift(step(off, .67, .75) * .05 * (1 - m), flat=True)          # where it is about to go it is pale
        p.lab = p.lab * (1 - m[..., None]) + bare * m[..., None]
        p.lift(-np.clip(p.shift(1 - m, .8, 1) - (1 - m), 0, 1) * .12)    # its broken edge stands over the wood
        if green:
            p.lay('#5c6140', step(p.f(4, key, 'algae', octaves=3) * .6 + green * step(y, 34, 4), .62, 1.0) * .5)
        if after:
            after(p)
    return on


def drowned(p: Paint) -> None:
    """What the lake left on it: bare and pale below where the water stood so long, dried mud on that, and its levels in lines up to the highest."""
    y = p.at[..., 1]
    edge = 47 + (p.f(9, 'lake', 'edge', octaves=3) - .5) * 5
    under = step(y, edge, edge - 1.4)
    bare = p.lab.copy()
    grain(p, 1 if abs(p.n_[1]) < .9 else 0, 'lake', TIMBER, .6)
    p.lab = bare * (1 - under[..., None]) + p.lab * under[..., None]
    silt = p.f(5, 'lake', 'silt', octaves=4) * .7 + .55 * step(y, 40, 2)
    p.lay(Tone('#6e6655', '#8d8470', '#a89f89', '#bab29c', of='mud'), step(silt, .62, .68) * under * .85, .25 + p.f(2.4, 'lake', 'crust', octaves=2) * .5)
    p.lay('#4a4a3a', step(np.abs(y - edge), 2.2, .5) * .55)              # the highest line is dark with weed
    for level in (39, 33.5, 25):
        p.lay('#5b5847', step(np.abs(y - level - (p.f(7, 'lake', level, octaves=2) - .5) * 1.6), .7, .2) * under * .42)


def twisted(centre, across: int, r: float, strands: int = 3, pitch: float = 7.5, t: float = .5, key='rope'):
    """Straw rope: {@code strands} laid round each other, dark between them, each of many straws. {@code centre(p)}: how far along it a place is, and
    how far that lies from the rope's middle in its own two directions."""
    def on(p: Paint):
        s_, a, b = centre(p)
        turn = np.arctan2(b, a) / (2 * math.pi)
        f = (s_ / pitch + turn) * strands % 1                           # across one strand
        p.fill(ROPE, np.clip(t + .34 * np.sin(np.pi * f) - .2 + (p.f(4, key, 'old', octaves=2) - .5) * .3, 0, 1))
        p.lift(-step(np.minimum(f, 1 - f), .13, .04) * .11)
        p.lift(np.sin((f * 5.5 + s_ * .5) * 2 * np.pi) * .028)
        p.lay('#5d5a42', p.f(3, key, 'damp', octaves=3) ** 2 * .5 * (p.n_[1] > -.2))
    return on


def paper(torn: float, key):
    """A strip of paper cut and folded in steps, yellow and grey now; {@code torn}: how much of it is gone from below."""
    def on(p: Paint):
        k, w, h = p.k, p.w, p.h
        r = np.random.default_rng(seed_of('paper', key))
        n = 4
        i = np.clip((p.y / h * n).astype(int), 0, n - 1)
        x = p.x / w
        p.fill(CLOTH, np.clip(.62 - .16 * (i % 2) + (p.f(3, key, 'old', octaves=2) - .5) * .3, 0, 1), of='paper')
        p.lift(-step(p.y / h * n % 1, .22, 0) * .1 * (i > 0))
        p.lay('#8a7c5c', p.f(2.4, key, 'damp', octaves=3) ** 2 * .55)
        shift_ = np.array([.18, .42, .1, .36])[i]
        keep = step(x, shift_ - .02, shift_ + .02) * step(x, shift_ + .56, shift_ + .5)
        end = h * (1 - torn) + (p.f(1.6, key, 'torn', octaves=2) - .5) * h * .16
        keep = np.maximum(keep * step(p.y, end + .3, end - .3), p.box(w * .4, 0, w * .56, 2))
        p.cut(1 - keep)
    return on


def straws(g: Growth, r) -> None:
    """A tassel of straw, bound at its top."""
    for i in range(16):
        x = g.w * (.5 + .1 * (i / 15 * 2 - 1))
        out = (r.random() * 2 - 1)
        g.stalk([(x, 1), (g.w * (.5 + .22 * out), g.h * .45), (g.w * (.5 + .34 * out), g.h * r.uniform(.72, .99))], .8, ROPE, .25 + .5 * r.random())
    g.poly([(g.w * .36, 1.4), (g.w * .64, 1.4), (g.w * .64, 3), (g.w * .36, 3)], g.colour(ROPE, .18))


@makes('torii')
def torii(k):
    """The gate at the foot of the steps, seven wide. {@code red}: the mountain god's: its posts lean in a little, the paint is off them where the
    rain splashes, moss sits on the cap, a straw rope hangs across with what is left of its paper. {@code faded}: the one that stood in the lake:
    above the water line it is red still, below it bare and grey with mud."""
    red, faded = _gate('torii', True), _gate('torii_faded', False)
    shape = [(17, 0, 2, 29, 90, 14), (83, 0, 2, 95, 90, 14), (6, 71, 5, 106, 79, 11), (51, 79, 6, 61, 90, 10), (0, 90, 2, 112, 110, 14)]
    k.big('torii', (7, 7, 1), None, states={'make=red': red, 'make=faded': faded}, shape=shape, hollow=True)


def _gate(name: str, whole: bool) -> Carved:
    s = Carved(name, dirt=.5, res=32 if whole else 27)                  # nobody comes as near to the one in the lake
    low = (lambda p: 1.1 * step(p.at[..., 1], 42, 13) - .03) if whole else (lambda p: .16)
    # turns round the post (.75 is its front), height, how thick it stands there
    vines = [[(.7, 0, 1), (.62, 16, .9), (.72, 32, .5), (.6, 48, .3), (.68, 62, .12), (.6, 76, 0)], [(.9, 0, .9), (.84, 12, .6), (.92, 26, .2), (.88, 36, 0)], [(.2, 0, .9), (.28, 18, .6), (.2, 34, .1)]]
    climb = lambda i: (lambda p: creeper(p, POSTS[i] + LEAN[i] * p.at[p.H // 2, 0][1] / 90, 8, 5.7, vines, key=name)) if whole and i == 1 else None if whole else drowned
    post = [painted(1, (name, 'post', i), low, green=.5 if whole else 0, after=climb(i)) for i in (0, 1)]
    beam = painted(0, (name, 'beam'), lambda p: .2 * max(0, p.n_[1]) + (.24 if whole else .22))

    def shoe(i):
        def on(p):
            grain(p, 1, (name, 'shoe'), CAP, .42)
            if whole:
                moss(p, p.f(4, name, 'shoe', octaves=3) * .7 + .5 * step(p.at[..., 1], 9, 0) + .3 * max(0, p.n_[1]), .82, 'shoe')
                if i: creeper(p, POSTS[1], 8, 6.8, vines, key=name)
            else:
                drowned(p)
        return on

    def cap(p):
        grain(p, 0, (name, 'cap'), CAP, .5)
        x = p.at[..., 0]
        for at_ in (33, 79):                                            # it is of three timbers
            p.lift(-step(np.abs(x - at_), .5, .15) * .16)
        if whole:
            moss(p, p.f((9, 4, 4), name, 'cap', octaves=4) * .75 + .34 * max(0, p.n_[1]) + .12 * p.rim, .66, 'cap')

    for i, x in enumerate(POSTS):
        at_ = lambda y, r: ring(x + LEAN[i] * y / 90, y, 8, r, 10)
        s.loft([ring(x, 0, 8, 6.9, 10), ring(x + LEAN[i] * .13, 12.4, 8, 6.7, 10), ring(x + LEAN[i] * .15, 13.6, 8, 6.1, 10)], 'silvered', shoe(i), (False, False), (0, 1, 0), (0, .6), name=f'shoe {i}')
        s.loft([at_(12.8, 6.25), at_(48, 5.65), at_(88, 5.35)], 'silvered', post[i], (False, False), (0, 1, 0), (0, 0), name=f'post {i}')
        s.loft([at_(87.2, 6.3), at_(90.2, 6.5)], 'silvered', beam, (True, True), None, (0, .8), ends=.5, name=f'collar {i}')
        for side in (-1, 1):                                            # wedges hold the tie beam in the post
            a, b = sorted((x + LEAN[i] * .85 + side * 5.2, x + LEAN[i] * .85 + side * 8.6))
            h0, h1 = (81.4, 79.9) if side > 0 else (79.9, 81.4)
            s.loft([[(a, 79.2, 6.2), (a, h0, 6.2), (a, h0, 9.8), (a, 79.2, 9.8)], [(b, 79.2, 6.2), (b, h1, 6.2), (b, h1, 9.8), (b, 79.2, 9.8)]], 'silvered', beam, along=(1, 0, 0), name=f'wedge {i} {side}')
    s.block((6.5, 71.4, 5.2), (105.5, 79.3, 10.8), 'silvered', beam, (1, 0, 0), ends=.6, name='tie')
    s.block((51.6, 79.3, 6), (60.4, 91, 10), 'silvered', painted(1, (name, 'strut'), .1), (0, 1, 0), skip=('top', 'foot'), name='strut')
    xs = (0, 9, 20, 36, 56, 76, 92, 103, 112)

    def across(x, y, z, short, y0):
        """Where a line along the beams is cut off: level with its middle, or at an end, which is cut aslant, on the last piece's own slope."""
        if 0 < x < 112:
            return x, y + lintel(x), z
        near, k = (xs[1], -1) if x == 0 else (xs[-2], 1)
        to = min(112, max(0, x + k * ((y - y0) * .28 - short)))
        return to, y + lintel(near) + (to - near) * (lintel(x) - lintel(near)) / (x - near), z
    red_ = [[across(x, y, z, 5.4, 90) for y, z in ((90, 4), (97.3, 4), (97.3, 12), (90, 12))] for x in xs]
    s.loft(red_, 'silvered', beam, along=(1, 0, 0), sharp=(1, 0), skip=(1,), name='lintel')
    dark = [[across(x, y, z, 0, 102.6) for y, z in ((97, 2.6), (100.2, 1.7), (102.3, 8), (100.2, 14.3), (97, 13.4), (97, 11.8), (97, 4.2))] for x in xs]
    s.loft(dark, 'silvered', cap, along=(1, 0, 0), sharp=(1, 0), skip=[(i, 5) for i in range(1, 7)], name='cap')
    s.again('tie 0 0', 'tie 0 2')
    for i in range(8):
        for back, front in ((f'lintel {i} 2', f'lintel {i} 0'), (f'cap {i} 3', f'cap {i} 0'), (f'cap {i} 2', f'cap {i} 1')): s.again(back, front)
    if not whole:
        return s

    # the rope: it has slipped down one post, and hangs lower to that side
    x0, x1 = POSTS[0] + 6.4, POSTS[1] - 6.6
    hang = lambda x: 67 + (62.5 - 67) * (x - x0) / (x1 - x0) - 10.5 * (1 - ((x - 58) / (58 - x0 if x < 58 else x1 - 58)) ** 2)
    thick = lambda x: 1.15 + 1.35 * math.sin(math.pi * (x - x0) / (x1 - x0)) ** .8
    n = 8
    line = [x0 + (x1 - x0) * i / n for i in range(n + 1)]
    rings = []
    for x in line:
        d = np.array((1, (hang(x + .1) - hang(x - .1)) / .2, 0))
        up = np.array((-d[1], d[0], 0)) / np.linalg.norm(d)
        rings.append([np.array((x, hang(x), 7)) + thick(x) * (up * math.cos(a) + np.array((0, 0, 1)) * math.sin(a)) for a in (2 * math.pi * (j + .5) / 6 for j in range(6))])
    hang_ = np.vectorize(hang)
    s.loft(rings, 'strawed', twisted(lambda p: (p.at[..., 0] * 1.1, p.at[..., 1] - hang_(p.at[..., 0]), p.at[..., 2] - 7), 0, 2), along=(1, 0, 0), sharp=(0, 0), name='rope')
    for i, y in ((0, 67), (1, 62.5)):                                   # tied round each post
        x = POSTS[i] + LEAN[i] * y / 90
        band = twisted(lambda p, x=x, y=y: (np.arctan2(p.at[..., 2] - 8, p.at[..., 0] - x) * 7, p.at[..., 1] - y, np.full_like(p.x, .6)), 1, 1.4, key=('tie', i))
        s.loft([ring(x, y - 1.7, 8, 5.7, 10), ring(x, y + (.6 if i else -.4), 8, 6.9, 10), ring(x, y + 1.7, 8, 5.6, 10)], 'strawed', band, (False, False), sharp=(0, 0), name=f'tied {i}')
    for i, (x, torn, turn) in enumerate(((36.5, .1, 9), (48.5, .55, -13), (62.5, 0, 7), (74, .72, 16))):
        y, w, h = hang(x) - thick(x) * .8, 5.6, 14.5
        with s.turned(('y', turn, (x, 0, 7)), ('z', (3, -5, -2, 6)[i], (x, y, 7))):
            s.quad([(x - w / 2, y, 6.6), (x - w / 2, y - h, 6.2), (x + w / 2, y - h, 6.2), (x + w / 2, y, 6.6)], 'ragged', paper(torn, i), both=True, shade=False, name=f'paper {i}')
    for i, x in enumerate((42.3, 55.4, 68.6)):
        y = hang(x) - thick(x) * .7
        for a in (20, 110):
            c, d = 2.6 * math.cos(math.radians(a + 25 * i)), 2.6 * math.sin(math.radians(a + 25 * i))
            sprig(s, (x - c, y, 7 - d), (x + c, y, 7 + d), 8.6 - i % 2, 0, straws, ('tassel', i, a), detail=1.5)

    # moss that hangs over the cap's edge, and what has seeded itself on it
    for i, (a, b, z) in enumerate(((1.5, 30, 1.3), (30, 62, 1.35), (70, 110.5, 1.3), (12, 44, 14.7), (60, 104, 14.65))):
        sprig(s, (a, 100.3 + lintel(a), z), (b, 100.3 + lintel(b), z), 7.5, 1.6, shag(3.2, i), ('shag', i), detail=1)
    def strings(g, r):                                                  # and creepers that let themselves down from there
        for k_ in range(2):
            x, end = g.w * (.35 + .3 * k_), g.h * (.97 if k_ == 0 else .6)
            pts = [(x + (r.normal(0, .8) if y else 0), y) for y in np.linspace(0, end, 9)]
            g.stalk(pts, .6, t=.3)
            for a, b in pts[1:]:
                for side in (-1, 1):
                    if r.random() < .72: g.leaf(a, b + r.normal(0, .8), 90 - side * r.uniform(25, 75), r.uniform(2.0, 3.2), IVY, r.uniform(.34, .66), shade=.16)
    for i, (x, z, long, y) in enumerate(((11, 1.2, 21, 100), (80, 1.25, 15, 100), (98.5, 3.4, 26, 97), (30, 14.8, 18, 100))):
        sprig(s, (x - 2.4, y + lintel(x), z), (x + 2.4, y + lintel(x), z), long, 0, strings, ('string', i), detail=1)
    for i, (x, w, h) in enumerate(((27, 9, 7), (90, 7, 5.5))):
        for a in (15, 100):
            c, d = w / 2 * math.cos(math.radians(a)), w / 2 * math.sin(math.radians(a))
            sprig(s, (x - c, 101.6 + lintel(x), 8 - d), (x + c, 101.6 + lintel(x), 8 + d), 0, h, grass(15, FERN if i else GRASS), ('seeded', i, a), detail=1.5)
    return s


# --- Lanterns ---------------------------------------------------------------------------------------------------------------


def hexagon(r: float, y: float, turn: float = 0) -> list:
    """Six corners, one of the sides between them facing the front."""
    return ring(0, y, 0, r, 6, turn / 60)


def petals(stone, n: int = 1, up: bool = False):
    """Lotus petals cut into the sloping sides of a foot or a table, over the stone's own painter."""
    def on(p):
        stone(p)
        if abs(p.n_[1]) > .92 or abs(p.n_[1]) < .2:
            return
        u, v = (p.x / p.w * n) % 1 - .5, p.y / p.h if up else 1 - p.y / p.h
        d = np.hypot(u / .47, np.clip(v - .35, 0, 1) / .62)
        p.lift(-step(np.abs(d - .92), .16, .05) * .13)
        p.lift(step(d, .86, .5) * .035, flat=True)
    return on


class Lantern:
    """A stone lantern in the five parts it was stacked of, each built with the middle of its foot at (0, 0, 0): so it stands, or lies about."""

    def __init__(self, s: Carved, green: float = .5, foot: float = 5, lies: bool = False):
        self.s, self.stone = s, lambda key, more=0.0, base=.43: hewn(green + (.04 if lies else more), base, (s.name, key), foot=foot)

    def base(self):
        st = self.stone('base', .12)
        self.s.loft([hexagon(6.7, 0), hexagon(6.5, 2.1), hexagon(5.7, 2.3), hexagon(3.6, 4.4)], 'hewn', petals(st, 2, True), (False, True), name='base')

    def shaft(self, foot: bool = False):
        st = self.stone('shaft', -.1)
        self.s.loft([hexagon(2.75, 0), hexagon(2.5, 9.8)], 'hewn', st, (foot, foot), name='shaft')
        self.s.loft([hexagon(3.15, 4.4), hexagon(3.15, 5.7)], 'hewn', st, name='band')

    def table(self, foot: bool = False):
        self.s.loft([hexagon(2.9, 0), hexagon(5.7, 1.9), hexagon(5.9, 3.4)], 'hewn', petals(self.stone('table'), 2), (foot, True), name='table')

    def house(self, closed: bool = False):
        """Where the light stood: two of its sides have a window cut through."""
        s, st, r, q, h = self.s, self.stone('house', -.12, .47), 4.7, 3.7, 5.3
        a, b, inner, outer = hexagon(r, 0), hexagon(r, h), hexagon(q, 0), hexagon(q, h)
        dim = lambda p: (st(p), p.lift(-.2, flat=True))
        m, t = s.stack[-1]
        ways = [np.array((math.cos(math.pi / 6 + math.pi / 3 * i), 0, math.sin(math.pi / 6 + math.pi / 3 * i))) for i in range(6)]
        hull = s._hull([(m @ v, m @ (v * r * .866) + t) for v in ways] + [(m @ np.array((0, 1.0, 0)), m @ np.array((0, h, 0)) + t), (m @ np.array((0, -1.0, 0)), t)], [m @ np.array(c) + t for c in (*a, *b)])
        for j in range(6):
            k = (j + 1) % 6
            if j not in (1, 4):
                s.face([a[k], a[j], b[j], b[k]], 'hewn', st, hull=hull, name=f'house {j}')
                s.face([inner[j], inner[k], outer[k], outer[j]], 'hewn', dim, hull=hull, name=f'within {j}', detail=.75)
                continue
            z, zi = a[j][2], inner[j][2]                                # its plane, and that of the wall's other side
            w, lo, hi = 1.55, 1.1, 4.1
            for wall, at, flip in ((r / 2, z, j == 4), (q / 2, zi, j == 1)):
                for i, (x0, y0, x1, y1) in enumerate(((-wall, 0, -w, h), (w, 0, wall, h), (-w, 0, w, lo), (-w, hi, w, h))):
                    c = [(x0, y0, at), (x1, y0, at), (x1, y1, at), (x0, y1, at)]
                    s.face(c[::-1] if flip else c, 'hewn', st if at == z else dim, sharp=[.6] * 4, hull=hull, name=f'window {j} {i} {at == z}')
            for i, (p0, p1) in enumerate((((-w, lo), (w, lo)), ((w, lo), (w, hi)), ((w, hi), (-w, hi)), ((-w, hi), (-w, lo)))):
                c = [(*p0, z), (*p1, z), (*p1, zi), (*p0, zi)]
                s.face(c if j == 1 else c[::-1], 'hewn', dim, hull=hull, name=f'reveal {j} {i}')
        if closed:
            up = lambda v, y: [(c[0], y, c[2]) for c in v]
            s.face(up(inner, .8)[::-1], 'hewn', dim, hull=hull, name='house floor'), s.face(up(inner, h - .8), 'hewn', dim, hull=hull, name='house ceiling')
            s.face(a, 'hewn', st, hull=hull, name='house foot'), s.face(b[::-1], 'hewn', st, hull=hull, name='house top')

    def roof(self, gone: int | None = None, under: float = .6):
        """The cap: steep above, its six corners drawn out and up. {@code gone}: one of them has broken off."""
        s, st = self.s, self.stone('roof', .36, .46)
        top, low = [np.array(c) for c in hexagon(1.9, 5.3)], []
        for i in range(12):
            t, corner = math.pi / 6 * i, i % 2 == 0
            r, y = (8.2, 3.0) if corner else (6.6, 1.6)
            if gone is not None and i == 2 * gone: r, y = 5.6, 1.9
            low.append((np.array((r * math.cos(t), y, r * math.sin(t))), np.array(((r - .7) * math.cos(t), 0, (r - .7) * math.sin(t)))))
        m_, t_ = s.stack[-1]
        ways = [np.array((math.cos(a), 1.0, math.sin(a))) / math.sqrt(2) for a in (math.pi / 6 + math.pi / 3 * i for i in range(6))]
        hull = s._hull([(m_ @ v, m_ @ np.array((v[0] * 2.66, 5.3, v[2] * 2.66)) + t_) for v in ways] + [(m_ @ np.array((0, -1.0, 0)), t_)], [m_ @ p + t_ for p, _ in low] + [m_ @ p + t_ for p in top])
        out = lambda q: q[::-1] if np.cross(np.array(q[1]) - q[0], np.array(q[2]) - q[0]) @ (np.mean(q, 0) - (0, -9, 0)) < 0 else q
        for i in range(6):
            a, b, (c, _), (m, _), (d, _) = top[i], top[(i + 1) % 6], low[2 * i], low[2 * i + 1], low[(2 * i + 2) % 12]
            for n, q in enumerate(((a, c, m), (a, m, b), (b, m, d))):
                s.face(out(list(q)), 'hewn', st, sharp=[.9, .3, .3], hull=hull, name=f'roof {i} {n}')
        for i in range(12):
            (a, a0), (b, b0) = low[i], low[(i + 1) % 12]
            for n, (q, e) in enumerate((((a, b, b0), [1, 0, 0]), ((a, b0, a0), [0, 1, 0]))):
                if np.cross(q[1] - q[0], q[2] - q[0]) @ ((a + b) * (1, 0, 1)) < 0: q, e = q[::-1], [e[1], e[0], e[2]]
                s.face(q, 'hewn', st, sharp=e, hull=hull, name=f'eave {i} {n}')
        s.face([v for _, v in low], 'hewn', st, hull=hull, name='roof under', detail=under)
        s.face([top[i] for i in range(5, -1, -1)], 'hewn', st, hull=hull, name='roof top', detail=.6)

    def knob(self, foot: bool = False):
        st = self.stone('knob', .1)
        self.s.loft([hexagon(2.4, 0, 14), hexagon(2.2, .8, 14)], 'hewn', st, (foot, True), name='seat')
        self.s.loft([hexagon(1.2, .7, 14), hexagon(2.0, 1.9, 14), hexagon(1.5, 2.9, 14), hexagon(.2, 4.1, 14)], 'hewn', st, (False, True), name='knob')

    def fringe(self, i: int, key, down: float = 3.6):
        """Moss that hangs from the cap's edge between two of its corners."""
        at_ = lambda n, r, y: np.array((r * math.cos(math.pi / 6 * n), y, r * math.sin(math.pi / 6 * n)))
        a, b, d = at_(2 * i, 8.0, 3.0), at_(2 * i + 1, 6.72, 1.6), at_(2 * i + 2, 8.0, 3.0)
        for n, (p, q) in enumerate(((a, b), (b, d))):
            sprig(self.s, p, q, down, .9, shag(1.8, (key, n), 0, -.17), ('fringe', i, n), detail=1)


@makes('stone_lantern')
def stone_lantern(k):
    """A stone lantern as high as one who goes by. {@code broken}: somebody or the frost has shifted its cap, a corner of that is gone, and so is the knob."""
    looks = {}
    for look in ('whole', 'broken'):
        s = Carved(f'stone_lantern_{look}')
        ln = Lantern(s, .5)
        c = (8, 0, 8)
        lean = (1.3, -.8) if look == 'whole' else (-1.9, 1.4)
        with s.turned(('z', lean[0], (0, 0, 0)), ('x', lean[1], (0, 0, 0)), move=c):
            ln.base()
            with s.turned(('y', 9, (0, 0, 0)), move=(0, 4.3, 0)): ln.shaft()
            with s.turned(('y', -3, (0, 0, 0)), move=(0, 13.9, 0)): ln.table()
            with s.turned(('y', 2, (0, 0, 0)), move=(0, 17.3, 0)): ln.house(look == 'broken')
            if look == 'whole':
                with s.turned(('y', -4, (0, 0, 0)), move=(0, 22.55, 0)):
                    ln.roof()
                    for i in (1, 3, 5): ln.fringe(i, i)
                with s.turned(move=(0, 27.6, 0)): ln.knob()
            else:
                with s.turned(('y', 21, (0, 0, 0)), ('z', -7.5, (0, 0, 0)), ('x', 3, (0, 0, 0)), move=(1.5, 22.85, -.5)):
                    ln.roof(gone=4)
                    for i in (0, 2): ln.fringe(i, i + 7)
        looks[f'condition={look}'] = s
    k.big('stone_lantern', (1, 2, 1), None, states=looks, shape=[(2, 0, 2, 14, 30, 14)])


@makes('stone_lantern_fallen')
def stone_lantern_fallen(k):
    """The same lantern in its parts, as they came to lie on the bank: half sunk, moss over them, grass between."""
    s = Carved('stone_lantern_fallen')
    ln = Lantern(s, .6, foot=4, lies=True)
    with s.turned(('y', 20, (0, 0, 0)), ('z', -13, (0, 0, 0)), ('x', 9, (0, 0, 0)), move=(24.5, -1.7, 23.5)): ln.base()
    with s.turned(('z', 82, (0, 0, 0)), ('y', -38, (0, 0, 0)), move=(22, .9, 15.5)): ln.shaft(True)
    with s.turned(('x', 180, (0, 0, 0)), ('z', 9, (0, 0, 0)), ('y', 12, (0, 0, 0)), move=(8.2, 2.1, 23.6)): ln.table(True)
    with s.turned(('z', 90, (0, 0, 0)), ('y', 27, (0, 0, 0)), ('x', -7, (0, 0, 0)), move=(10.4, 2.0, 8.4)): ln.house(True)
    with s.turned(('x', -58, (0, 0, 0)), ('y', -22, (0, 0, 0)), ('z', 5, (0, 0, 0)), move=(23.6, 3.0, 9.0)): ln.roof(gone=2)
    with s.turned(('z', -104, (0, 0, 0)), ('y', 30, (0, 0, 0)), move=(3.6, 1.1, 15.2)): ln.knob(True)
    for i, (x, z, w, h, a) in enumerate(((16.5, 9.5, 10, 7.5, 20), (16.5, 9.5, 10, 6.5, 105), (28, 17, 9, 7, 60), (4, 27.6, 9, 6, -15), (17, 26.5, 9, 6.5, 35))):
        c, d = w / 2 * math.cos(math.radians(a)), w / 2 * math.sin(math.radians(a))
        sprig(s, (x - c, 0, z - d), (x + c, 0, z + d), 0, h, grass(26, (GRASS, FERN)[i % 2], .05), ('grass', i))
    k.big('stone_lantern_fallen', (2, 1, 2), s, shape=[(3, 0, 3, 29, 6, 29)])


# --- Stone figures ------------------------------------------------------------------------------------------------------------


def bodied(rows, deep: float = .85, cx: float = 8, n: int = 8) -> list:
    """Outlines round an upright body, front to the north: (height, half its width, where its middle lies) each, all as {@code deep} beside their
    width, so that every side of it is flat."""
    return [[(cx + r * math.cos(2 * math.pi * (i + .5) / n), y, z + r * deep * math.sin(2 * math.pi * (i + .5) / n)) for i in range(n)] for y, r, z in rows]


def slit(x, y, x0: float, y0: float, half: float, bow: float, thick: float = .3) -> np.ndarray:
    """A short curved line: a shut eye, a mouth."""
    u = (x - x0) / half
    return step(np.abs(y - (y0 - bow * u * u)), thick, thick * .45) * step(np.abs(u), 1.12, .9)


def child(stone, worn: float = 0, y: float = 16.7, x: float = 8):
    """The face of a monk who is a child, eyes shut: as much of it as the rain has left. Drawn twice as fine as the rest, as letters are."""
    def on(p):
        stone(p)
        if p.n_[2] > -.2: return
        px, py = p.at[..., 0], p.at[..., 1]
        k = 1 - worn
        for side in (-1, 1):
            p.lift(-slit(px, py, x + side * 1.22, y, .68, -.32, .24) * .24 * k)
            p.lift(-slit(px, py, x + side * 1.2, y + .95, .8, .22, .2) * .1 * k)
        p.lift(-step(np.abs(px - x), .62, .3) * step(np.abs(py - y + .78), .26, .12) * .13 * k)
        p.lift(step(np.abs(px - x), .4, .2) * step(np.abs(py - y + .2), .6, .4) * .05 * k, flat=True)
        p.lift(-slit(px, py, x, y - 1.42, .72, -.3, .2) * .22 * k)
    return on


def folds(stone, key):
    """Folds of a robe that fall from the shoulders, over the stone's own painter."""
    def on(p):
        stone(p)
        if abs(p.n_[1]) > .7: return
        a = np.arctan2(p.at[..., 2] - 8.4, p.at[..., 0] - 8)
        f = np.sin(a * 7 + (p.at[..., 1] - 6) * .22 * np.sign(np.cos(a)) + seed_of(key) % 5)
        p.lift(-step(f, .72, .97) * .085)
        p.lift(step(f, .1, -.6) * .02, flat=True)
        p.lift(-step(np.abs(p.at[..., 1] - 6.5), .4, .2) * .08)
    return on


def woven(tn: Tone, key, worn: float = .4, foot: float | None = None, hem: Tone | str | None = None, stitched: str | None = None, clean: bool = False, scallop: float = 0):
    """A piece of cloth sewn by hand: faded where the light gets at it, damp below. {@code foot}: the height of its lower edge, along which goes a {@code hem} of
    another colour, or a line of stitches; {@code scallop}: how deep it is cut in rounds there, in texels."""
    def on(p):
        fold = p.f((1.5, 6, 1.5), key, 'fold', octaves=2)
        p.fill(tn, np.clip(.5 + (fold - .5) * (.34 if not clean else .22) + .1 * p.n_[1], 0, 1), of='cloth')
        if not clean:
            p.lay('#8b7f6c', step(p.f(4, key, 'faded', octaves=3), .5, .85) * worn)
            p.lay('#4c4a38', step(p.f(2.6, key, 'damp', octaves=3) * .6 + .5 * p.y / p.h, .62, .95) * .55 * worn * 1.6)
        if foot is None: return
        turn = np.arctan2(p.at[..., 2] - 8.2, p.at[..., 0] - 8)
        up = (p.at[..., 1] - foot) * 2 - (scallop * (1 - np.abs(np.sin(turn * 4.5)) ** .8) if scallop else 0) - 2.4 * np.abs(np.cos(turn)) ** 3
        if hem is not None: p.lay(hem, step(up, 2.5, 2.2) * .95, .5, of='cloth')
        if stitched:
            for at_ in (2.6, (14.2 - foot) * 2 - 2.6):
                p.lay(stitched, step(np.abs(up - at_), .75, .6) * step(np.sin(turn * 17), -.45, -.3), of='cloth')
        p.cut(step(up, .15, -.15))
    return on


BIB = Tone('#4c231e', '#6d312a', '#8f3f35', '#a65a4c', '#b97a6a', of='cloth')
ROSE = Tone('#5f4238', '#7d594c', '#987063', '#ab897b', '#bca193', of='cloth')
WOOL = Tone('#5a4a2c', '#7a663f', '#978054', '#ad9a6f', '#c0b18d', of='cloth')
LINEN = Tone('#8f8d84', '#adaba1', '#c8c6bb', '#d9d7cd', '#e3e1d8', of='cloth')


def bib(s: Carved, cloth, foot: float = 9.1) -> None:
    """A bib tied round the neck: three breadths of it over the breast; {@code cloth} is given its foot."""
    at_ = lambda a, r, y: (8 + r * math.cos(math.radians(a)), y, 8.2 + r * .95 * math.sin(math.radians(a)))
    turns = (205, 250, 290, 335)
    for i, (a, b) in enumerate(zip(turns, turns[1:])):
        s.face([at_(a, 2.35, 14.3), at_(b, 2.35, 14.3), at_(b, 4.55, foot), at_(a, 4.55, foot)], 'ragged', cloth, both=True, name=f'bib {i}')


def _figure(name: str) -> Carved:
    s = Carved(f'jizo_{name}')
    green = {'moss': .98, 'headless': .72, 'new_bib': .34, 'cap': .5}.get(name, .56)
    st = hewn(green, .45, name, foot=5)
    lean = {'bib': (1.5, 0), 'cap': (-1.8, 1), 'headless': (2.6, -1.5), 'moss': (-2.2, 2), 'new_bib': (.4, 0)}[name]
    z0 = 5.1 if name in ('moss', 'headless') else 6.0                    # under a bib they lie close
    s.block((3.0, 0, 3.4), (13.0, 3.4, 13.0), 'hewn', hewn(green + .1, .43, (name, 'base'), foot=5), skip=('foot',), taper=.35, name='base')
    with s.turned(('z', lean[0], (8, 3, 8)), ('x', lean[1], (8, 3, 8))):
        s.loft(bodied(((3.3, 4.3, 8.2), (4.6, 4.9, 8.2), (5.8, 4.1, 8.2)), .9), 'hewn', petals(st, 1), (False, True), sharp=(0, .8), name='lotus')
        s.loft(bodied(((5.6, 3.8, 8.4), (9.0, 3.45, 8.4), (12.2, 3.5, 8.5), (13.4, 2.95, 8.4), (14.5, 1.6, 8.2)), .82), 'hewn', folds(st, name), (False, name == 'headless'), sharp=(0, .1), name='robe')
        arm = [[(x, y, z) for y, z in ((y0, z1), (y1, z1), (y1 - .5, z0), (y0 + .3, z0))] for x, y0, y1, z0, z1 in ((4.3, 8.4, 11.6, 7.4, 9), (6.4, 9.4, 12.0, z0, 8), (9.6, 9.4, 12.0, z0, 8), (11.7, 8.4, 11.6, 7.4, 9))]
        s.loft(arm, 'hewn', st, sharp=(.6, .2), name='arms')
        disc = [(8 + 4.75 * math.cos(2 * math.pi * i / 10), 17.2 + 4.75 * math.sin(2 * math.pi * i / 10)) for i in range(10)]
        if name == 'headless':                                          # half of the halo went with it
            disc = [(3.3, 16.0), (4.4, 14.0), (11.6, 14.0), (12.6, 15.6), (11.0, 16.4), (5.4, 18.9), (3.9, 18.2)]
            for i, (x, y, z, r) in enumerate(((8.1, 15.1, 8.3, 1.35), (7.8, 16.6, 8.2, .95), (8.0, 17.6, 8.4, .6))):
                s.loft([ring(x, y - r * .62, z, r * .6, 5, i), ring(x, y, z, r, 5, i), ring(x, y + r * .55, z, r * .55, 5, i)], 'hewn', hewn(.1, .62 - .1 * i, ('pebble', i), foot=0), (False, True), sharp=(.3, .3), name=f'pebble {i}')
        else:
            face_ = child(hewn(green - .22, .5, (name, 'head'), foot=0), {'moss': .55, 'bib': .15}.get(name, 0))
            s.loft(bodied(((14.0, 1.5, 8.1), (15.1, 2.4, 8.0), (16.9, 2.9, 8.0), (19.0, 2.5, 8.1), (20.4, 1.05, 8.2)), .95), 'hewn', face_, (False, True), sharp=(0, 0), detail=2, ends=.5, name='head')
        s.loft([[(x, y, z) for x, y in disc] for z in (11.8, 10.7)], 'hewn', hewn(green - .1, .47, (name, 'halo'), foot=0), sharp=(0, 1), name='halo')
        if name == 'bib': bib(s, woven(BIB, name, .5, 9.0, scallop=2.2), 9.0)
        if name == 'new_bib': bib(s, woven(LINEN, name, foot=8.9, clean=True, stitched='#96463b'), 8.9)
        if name == 'cap':
            bib(s, woven(ROSE, name, .6, 9.5, hem=CLOTH), 9.5)
            knit = lambda p: (woven(WOOL, 'knit', .45)(p), p.lift(-step(np.sin(p.at[..., 1] * math.pi * 1.5), .2, .7) * .07), p.lay(CLOTH, step(np.abs(p.at[..., 1] - 18.4), .75, .55) * .8, .4))
            s.loft(bodied(((17.7, 3.0, 8.0), (18.2, 3.35, 8.1), (19.7, 2.95, 8.2), (21.1, 1.5, 8.3), (21.6, .4, 8.3)), .95), 'ragged', knit, (True, True), sharp=(0, 0), name='cap')
        if name == 'moss':
            for i, (a, b, y, z) in enumerate(((4.4, 11.6, 5.4, 3.55), (12.0, 4.0, 14.6, 12.15))):
                sprig(s, (a, y, z), (b, y, z), 4.4, .8, shag(1.6, ('fur', i, 2), .4, -.04), ('fur', i))
    return s


def _field_god() -> Carved:
    """The god of the rice fields in the far south: a stout stone peasant under a lid of straw, a rice scoop in one hand and a bowl in the other, who laughs."""
    s = Carved('jizo_field_god')
    st = hewn(.55, .44, 'field', foot=5)
    s.loft([ring(8, 0, 8.4, 6.0, 7, .2, 5.4, .1, 'rock'), ring(8, 2.6, 8.4, 5.6, 7, .2, 5.0, .1, 'rock'), ring(8.2, 4.4, 8.6, 4.2, 7, .2, 3.8, .1, 'rock')], 'hewn', st, (False, True), sharp=(.7, .7), name='rock')
    with s.turned(('z', -2, (8, 4, 8))):
        s.loft(bodied(((4.0, 4.0, 8.4), (6.4, 4.4, 8.4), (9.8, 3.9, 8.4), (12.6, 3.5, 8.5), (13.8, 1.7, 8.3)), .8), 'hewn', folds(st, 'field'), (False, False), sharp=(0, .1), name='robe')
        for i, (x, w) in enumerate(((4.3, 1.5), (11.5, 1.5))):          # its forearms, held out before it
            s.loft([[(x - w, 9.2, 8), (x + w, 9.2, 8), (x + w, 11.6, 8.4), (x - w, 11.6, 8.4)], [(x - w * .7, 8.6, 4.6), (x + w * .7, 8.6, 4.6), (x + w * .7, 10.4, 4.5), (x - w * .7, 10.4, 4.5)]], 'hewn', st, sharp=(.7, .7), name=f'arm {i}')
        s.block((3.5, 7.2, 3.9), (4.5, 12.0, 4.7), 'hewn', st, sharp=.7, name='handle')
        s.loft([[(4.0 + 1.6 * math.cos(2 * math.pi * i / 7), 13.0 + 2.0 * math.sin(2 * math.pi * i / 7), z) for i in range(7)] for z in (4.8, 3.8)], 'hewn', hewn(.2, .55, 'scoop', foot=0), sharp=(0, 1), name='scoop')
        s.loft([ring(11.5, 9.8, 4.2, 1.1, 6), ring(11.5, 11.1, 4.2, 1.9, 6)], 'hewn', hewn(.3, .5, 'bowl', foot=0), sharp=(0, .9), name='bowl')

        def laughs(p):
            hewn(-.2, .54, 'field head', foot=0)(p)
            x, y = p.at[..., 0], p.at[..., 1]
            p.lay('#a08c7a', step(p.f(2.4, 'white', octaves=3), .42, .6) * .35 * (p.n_[2] < -.2))      # what is left of the paint it gets each spring
            if p.n_[2] > -.2: return
            for side in (-1, 1):
                p.lay('#8d5a4c', p.f(1.4, 'cheek', octaves=1) * step(np.hypot(x - 8 - side * 1.75, y - 15.7), 1.0, .4) * .7)
                p.lift(-slit(x, y, 8 + side * 1.25, 16.7, .75, .42, .26) * .26)
            p.lift(-step(np.abs(x - 8), .6, .35) * step(np.abs(y - 15.7), .3, .15) * .13)
            p.lift(-slit(x, y, 8, 14.65, 1.2, -.55, .28) * .27)
        s.loft(bodied(((13.2, 1.7, 8.2), (14.4, 2.75, 8.0), (16.2, 3.05, 8.0), (18.6, 2.5, 8.2)), .92), 'hewn', laughs, (False, True), sharp=(0, 0), detail=2, ends=.5, name='head')

        def plait(p):
            hewn(.62, .42, 'lid', foot=0)(p)
            r = np.hypot(p.at[..., 0] - 8, p.at[..., 2] - 8.8)
            p.lift(-step(np.sin(r * math.pi * 1.25), .5, .95) * .09 * (abs(p.n_[1]) > .2))
        with s.turned(('x', 9, (8, 18, 9))):
            s.loft([ring(8, 17.3, 8.8, 5.9, 10), ring(8, 18.2, 8.8, 6.1, 10), ring(8, 20.6, 8.8, 2.0, 10), ring(8, 21.4, 8.8, 1.5, 10)], 'hewn', plait, (True, True), sharp=(0, .9), name='lid')
    return s


def rolled(p: Paint) -> None:
    """A stone out of the brook: ground smooth, a white vein through it; green has come up from the ground and sits on its shoulder."""
    broad, mid = p.f(5, 'river', 'broad', octaves=3), p.f(1.9, 'river', 'mid', octaves=2)
    p.fill(STONE, np.clip(.38 + (broad - .5) * .44 + (mid - .5) * .16 + .12 * p.n_[1], 0, 1))
    x, y, z = (p.at[..., i] for i in range(3))
    off = np.abs((y - 2.6) * .8 - (x - 8) * .5 + (z - 8) * .2 + (p.f(4, 'river', 'bend', octaves=2) - .5) * 1.8)
    p.lay(PALE, step(off, .34, .16) * .75, .6)
    f = p.f(3.6, 'river', 'moss', octaves=4, rough=.55) * .62 + .34 * max(0, p.n_[1]) + .36 * step(y, 3.2, 0) + .22 * max(0, p.n_[2]) + .16 * step(x, 7, 11)
    moss(p, f, .66, 'river')


def _river_stone() -> Carved:
    """The seventh, that nobody was told of: no figure, but a stone from the brook set upright. It has a doll's bib round it, and before it stands a
    paper windmill, as one gives to a child too small for anything else."""
    s = Carved('jizo_river_stone')
    z = 9.2
    outline = lambda r, y, x=8.0, dz=.0: ring(x, y, z + dz, r, 9, .5, r * .78, .2, 'river stone')          # each as uneven as the next, so all its sides are flat
    with s.turned(('y', -16, (8, 0, z)), ('z', 5, (8, 0, z)), ('x', -4, (8, 0, z))):
        s.loft([outline(3.9, -.5), outline(4.25, 1.8), outline(4.1, 5.0, 8.1), outline(3.45, 7.8, 8.3, .1), outline(2.2, 9.5, 8.6, .15)], 'hewn', rolled, (False, True), sharp=(.12, .2), name='stone')
        s.loft([outline(3.78, 7.0, 8.22, .06), outline(3.66, 7.4, 8.26, .08)], 'ragged', woven(ROSE, 'tie', .6), (False, False), sharp=(0, 0), solid=False, name='tie')
        for i, (a, b) in enumerate((((6.2, 7.2, 6.2), (7.2, 7.3, 5.75)), ((7.2, 7.3, 5.75), (8.9, 7.3, 5.75)), ((8.9, 7.3, 5.75), (9.9, 7.2, 6.2)))):     # it hangs from the string, clear of the stone
            low = [(8 + (q[0] - 8) * 1.45 + .1, 3.9 + (.45, 0, .1, .6)[i + n], q[2] - .8 - (0, .3, 0, .35)[i + n]) for n, q in enumerate((a, b))]
            s.face([a, b, low[1], low[0]], 'ragged', gingham, both=True, detail=2, name=f'bib {i}')
    for i, (x, zz, r) in enumerate(((12.4, 5.6, 1.0), (10.8, 3.9, .7), (2.8, 8.0, .9))):          # laid round it
        s.loft([ring(x, 0, zz, r, 6, i), ring(x, r * .8, zz, r * .75, 6, i)], 'hewn', hewn(.3, .56 - .08 * i, ('laid', i), foot=0), (False, True), sharp=(.3, .3), name=f'laid {i}')
    with s.turned(('y', -34, (3.6, 0, 4.4)), ('z', 7, (3.6, 0, 4.4)), ('x', -5, (3.6, 0, 4.4))):
        s.block((3.4, 0, 4.4), (3.8, 7.8, 4.8), 'silvered', lambda p: p.fill(TIMBER, .52), skip=('foot',), name='stick')
        for i in range(4):                                              # one of its four vanes is gone
            if i == 1: continue
            t = math.radians(90 * i + 24)
            out = lambda a, r, zz: (3.6 + r * math.cos(t + a), 7.2 + r * math.sin(t + a), zz)
            s.face([out(0, .1, 4.1), out(0, 3.0, 3.95), out(math.pi / 4, 2.6, 3.4)], 'ragged', lambda p, i=i: vane(p, i), both=True, detail=2, name=f'vane {i}')
            s.face([out(0, .1, 4.1), out(math.pi / 4, 2.6, 3.4), out(math.pi / 5, .45, 3.35)], 'ragged', lambda p, i=i: vane(p, i + 1), both=True, detail=2, name=f'fold {i}')
        s.block((3.3, 6.9, 3.15), (3.9, 7.5, 3.45), 'silvered', lambda p: p.fill(TIMBER, .8), name='pin')
    sprig(s, (13.4, 0, 9.4), (10.6, 0, 5.4), 0, 3.4, grass(12), 'left')
    sprig(s, (5.8, 0, 13.4), (2.2, 0, 11.0), 0, 5.2, grass(12), 'right')
    sprig(s, (5.0, 0, 13.2), (9.4, 0, 13.6), 0, 5.0, grass(12), 'behind')
    return s


def gingham(p: Paint) -> None:
    """The bib of a doll: small checks that were red, washed out by the years, and a hem of lace."""
    k, low = p.k, p.h - 2.6
    p.fill(LINEN, np.clip(.24 + (p.f(1.6, 'gingham', octaves=2) - .5) * .4 - .1 * p.y / p.h, 0, 1), of='cloth')
    a, b = (step(np.sin((q / k) * 2 * math.pi / 1.0 + .6), -.1, .1) for q in (p.x, p.y))
    p.lay(BIB, np.clip(a * .5 + b * .5, 0, 1) * step(p.y, low, low - .2) * .6, .66, of='cloth')
    p.lay('#6b6450', step(p.f(2.2, 'gingham', 'damp', octaves=3) * .6 + .5 * p.y / p.h, .5, .9) * .6)
    edge = p.h - .2 - 1.3 * (1 - np.abs(np.sin(p.x * math.pi / 4.2)) ** .7)
    p.cut(step(p.y, edge - .15, edge + .15))


def vane(p: Paint, n: int) -> None:
    p.fill('#a5766c' if n % 2 else '#bdb8a8', of='paper')
    p.lay('#7d725e', step(p.f(1.4, 'vane', n, octaves=2), .5, .7) * .55)


@makes('jizo')
def jizo(k):
    """Those who look after travellers and children: small monks of stone by the way, each dressed by somebody. The fifth's bib is new. And a seventh that is none."""
    looks = {f'figure={n}': _figure(n) for n in ('bib', 'cap', 'headless', 'moss', 'new_bib')}
    k.big('jizo', (1, 2, 1), None, states={**looks, 'figure=field_god': _field_god(), 'figure=river_stone': _river_stone()}, shape={'': [(3, 0, 3, 13, 21, 13)], 'figure=river_stone': [(4, 0, 5, 12, 9, 13)]})


# --- What people brought ------------------------------------------------------------------------------------------------------


BOARD = Tone('#2f2921', '#463d31', '#5e5343', '#776a57', '#8f826c', '#a69a83', of='wood')         # planed once, brown under the grey


def boards(axis: int, key, tn: Tone = BOARD, base: float = .5, wide: float = 0, over: int = 1, green: float = 0, after=None):
    """Old boards, grain along {@code axis}, {@code wide} sixteenths each across the axis {@code over}, dark where one meets the next."""
    def on(p):
        grain(p, axis, key, tn, base, .8)
        if wide:
            v = p.at[..., over] / wide
            i = np.floor(v)
            p.lift((np.sin(i * 12.9898 + 4.1) * .5) * .07, flat=True)
            p.lift(-step(np.abs(v - np.round(v)) * wide * p.k, .75, .35) * .17)
        p.lift(p.rim * .07, flat=True)
        if green: moss(p, p.f(4.5, key, 'moss', octaves=4) * .62 + .3 * max(0, p.n_[1]) + .3 * np.clip(p.dark, 0, .8)
                       + .34 * step(p.at[..., 1], 6, 0) * (green > .3), .95 - .6 * green, key)
        if after: after(p)
    return on


def iron(key):
    """Straps and corners of iron, rusted through."""
    from ..materials import RUST
    def on(p):
        p.fill(Tone('#26211d', '#3b322b', '#54443a', '#6d5747', '#84705c', of='rust'), np.clip(.45 + (p.f(1.6, key, octaves=3) - .5) * .6, 0, 1))
        p.lift(p.rim * .08, flat=True)
    return on


def letter(p: Paint, ch: str, x: float, y: float, size: float, tn='#241f19', strength: float = .9) -> None:
    """A letter cut into a face that looks north and inked: its middle {@code x} to the right of the block's as one reads it, {@code y} up, {@code size} high,
    all in sixteenths."""
    from PIL import Image
    from ..marks import glyph
    a = np.asarray(glyph(ch).resize((64, 64), Image.LANCZOS), float) / 255
    u, v = ((8 - p.at[..., 0]) - x) / size + .5, (y - p.at[..., 1]) / size + .5
    m = np.where((u > 0) & (u < 1) & (v > 0) & (v < 1), a[np.clip((v * 64).astype(int), 0, 63), np.clip((u * 64).astype(int), 0, 63)], 0)
    m = m * (.45 + .55 * step(p.f(1.8, 'ink', octaves=2), .28, .5))
    p.lay(tn, m * strength, of='char')
    p.lift(np.clip(p.shift(m, .7, .9) - m, 0, 1) * .08, flat=True).raise_(-m * .4)


@makes('offering_box')
def offering_box(k):
    """The box for coins before the hall: a grate over a chest of old boards, iron on its corners; one of the bars is broken out."""
    s = Carved('offering_box')
    side = boards(0, 'chest', wide=3.4, base=.46)

    def front(p):
        boards(0, 'front', base=.5)(p)
        for ch, x in (('納', 10.5), ('奉', 5.5)):                      # as such things are written, from the right; the front looks north, so its right is west
            letter(p, ch, 8 - x, 5.4, 4.9)
    with s.turned(('y', 2, (8, 0, 8.5))):
        s.block((1.6, 1.2, 3.8), (14.4, 9.6, 13.4), 'silvered', side, (1, 0, 0), skip=(2, 'top'), solid=False, name='chest')
        s.face([(1.6, 1.2, 3.8), (1.6, 9.6, 3.8), (14.4, 9.6, 3.8), (14.4, 1.2, 3.8)], 'silvered', front, (1, 0, 0), detail=2, name='front')
        for x in (1.0, 12.6):                                           # it stands on two sills
            s.block((x, 0, 3.0), (x + 2.4, 1.3, 14.2), 'silvered', boards(2, 'sill', base=.4, green=.7), (0, 0, 1), name='sill')
        for i, (lo, hi) in enumerate((((1.0, 9.4, 3.2), (15.0, 10.9, 4.6)), ((1.0, 9.4, 12.6), (15.0, 10.9, 14.0)))):
            s.block(lo, hi, 'silvered', boards(0, ('rim', i), base=.54), (1, 0, 0), name='rim')
        for i, (lo, hi) in enumerate((((1.0, 9.4, 4.5), (2.4, 10.9, 12.7)), ((13.6, 9.4, 4.5), (15.0, 10.9, 12.7)))):
            s.block(lo, hi, 'silvered', boards(2, ('rim', i), base=.52), (0, 0, 1), skip=(0, 2), name='rim side')
        dark = lambda p: (boards(0, 'within', base=.12)(p), p.lift(-.14 * np.clip((9.6 - p.at[..., 1]) / 3, 0, 1), flat=True))
        for q in (((2.2, 9.6, 4.5), (13.8, 9.6, 4.5), (13.8, 5.4, 8.6), (2.2, 5.4, 8.6)), ((2.2, 5.4, 8.6), (13.8, 5.4, 8.6), (13.8, 9.6, 12.7), (2.2, 9.6, 12.7))):   # two boards slope down to the slot
            s.face(q[::-1], 'silvered', dark, (1, 0, 0), name='slope')
        for x, w in ((2.2, 1), (13.8, -1)):
            q = [(x, 9.6, 4.5), (x, 5.4, 8.6), (x, 9.6, 12.7)]
            s.face(q if w < 0 else q[::-1], 'silvered', dark, name='slope end')
        for i in range(7):
            x = 3.3 + 1.42 * i
            bar = boards(2, ('bar', i), base=.55 + .06 * (i % 3 - 1))
            if i == 4:                                                  # this one has gone: a stump of it is left
                s.loft([[(x, 9.5, 12.6), (x + .8, 9.5, 12.6), (x + .8, 10.6, 12.6), (x, 10.6, 12.6)], [(x, 9.5, 10.9), (x + .8, 9.5, 10.2), (x + .8, 10.4, 9.8), (x, 10.5, 11.0)]], 'silvered', bar, (False, True), (0, 0, 1), name='stump')
                continue
            s.block((x, 9.6 - .12 * (i == 2), 4.4), (x + .8, 10.6 - .12 * (i == 2), 12.8), 'silvered', bar, (0, 0, 1), skip=(0, 2), name=f'bar {i}')
        for i, (x, z) in enumerate(((.85, 3.05), (12.95, 3.05), (.85, 11.95), (12.95, 11.95))):
            s.block((x, 9.25, z), (x + 2.2, 11.05, z + 2.2), 'hewn', iron(i), name=f'corner {i}')
        for i, x in enumerate((1.45, 13.15)):
            s.block((x, 1.6, 3.62), (x + 1.4, 9.2, 4.6), 'hewn', iron(i + 4), skip=(0,), name=f'strap {i}')
    k.prop('offering_box', s, shape=[(0, 0, 3, 16, 11, 14)])


@makes('choishi')
def choishi(k):
    """A stone by the way to a shrine that says how far it is still: three, two, one times a hundred steps."""
    looks = {}
    for n, says in ((3, 'three'), (2, 'two'), (1, 'one')):
        s = Carved(f'choishi_{says}')
        st = hewn(.7, .45, says, foot=6)

        def cut(p, n=n):
            st(p)
            if p.n_[2] > -.7: return
            x, y = 8 - p.at[..., 0], p.at[..., 1]                       # to the right as one reads it
            bar = lambda x0, x1, y0, h=.42: step(np.abs(y - y0), h, h * .55) * step(x, x0 - .1, x0 + .15) * step(x, x1 + .1, x1 - .15)
            m = np.zeros_like(x)
            for i in range(n):
                y0 = 10.2 - (1.25 * i if n > 1 else .9)
                w = (1.55, 1.2, 1.9)[i] if n == 3 else (1.35, 1.9)[i] if n == 2 else 1.95
                m = np.maximum(m, bar(-w, w, y0))
            m = np.maximum(m, bar(-1.9, 1.9, 6.4))                      # and the measure
            m = np.maximum(m, step(np.abs(x - .1), .45, .25) * step(y, 2.9, 3.2) * step(y, 6.5, 6.2))
            m = np.maximum(m, step(np.abs((y - 3.2) - (x + 1.1) * -.35), .5, .3) * step(x, -1.3, -1.1) * step(x, .3, .1))
            p.lift(-m * .24)
            p.lift(np.clip(p.shift(m, .8, .9) - m, 0, 1) * .07, flat=True)
        lean = {'three': (3.4, -2), 'two': (-2.2, 3), 'one': (1.2, 1.4)}[says]
        with s.turned(('z', lean[0], (8, 0, 8)), ('x', lean[1], (8, 0, 8)), ('y', lean[0] * 2, (8, 0, 8))):
            q = lambda y, r, x=0, z=0: [(8 + a * r + x, y, 8 + b * r + z) for a, b in ((1, 1), (-1, 1), (-1, -1), (1, -1))]
            s.loft([q(-.6, 3.25), q(11.4, 2.95), q(13.2, .5, .1, .1)], 'hewn', cut, (False, True), sharp=(1, .8), name='post')
        for i, (x, z, a) in enumerate(((4.6, 6.5, 70), (11.2, 5.2, 25), (9.5, 11.6, -10))):
            c, d = 3.6 * math.cos(math.radians(a)), 3.6 * math.sin(math.radians(a))
            sprig(s, (x - c, 0, z - d), (x + c, 0, z + d), 0, 5.4 - i, grass(18, (GRASS, FERN, GRASS)[i], .06), ('grass', i, says))
        looks[f'says={says}'] = s
    k.states('choishi', looks, shape=[(5, 0, 5, 11, 13, 11)])


PLAQUE = Tone('#4d4133', '#6c5c49', '#8b7961', '#a6937a', '#bcab92', of='wood')


def wish(kind: str, key, wide: float, high: float):
    """A wooden plaque, cut to a house's gable: what is painted on it, a horse or a child's pumpkin, or a wish of which the rain has left strokes; on nearly
    all of them an arrow that points up, in the ink of the shrine's own brush; one or two had red."""
    def on(p):
        grain(p, 0, key, PLAQUE, .5 + .1 * math.sin(hash_(key)), .7)
        x, y = p.x / p.k, high + CORD - p.y / p.k                       # from its left lower corner
        q = lambda a, b, r, s_=1.0: step(np.hypot((x - a) / s_, y - b), r + .16, r - .16)
        line = lambda a, b, c, d, w=.22: step(_near(x, y, a, b, c, d), w + .1, w - .1)
        ink = '#2f2a23'
        if kind == 'horse':
            # It walks to the right: a long body, four legs one can count, a neck held up, a tail; a cloth on its back.
            body = np.maximum.reduce([line(wide * .3, high * .5, wide * .62, high * .5, .5), line(wide * .62, high * .54, wide * .76, high * .74, .28), line(wide * .74, high * .76, wide * .92, high * .66, .22),
                                      *(line(wide * a, high * .42, wide * b, high * .08, .13) for a, b in ((.24, .18), (.36, .36), (.56, .54), (.67, .72))), line(wide * .22, high * .54, wide * .1, high * .3, .12)])
            p.lay('#54402f' if hash_(key) % 2 else '#403a31', body * .9, of='paint')
            p.lay('#8a7f68', line(wide * .4, high * .6, wide * .52, high * .6, .2) * .75, of='paint')
        elif kind == 'pumpkin':
            p.lay('#a0643a', np.maximum.reduce([q(wide * a, high * .36, .85, .75) for a in (.36, .5, .64)]) * .85, of='paint')
            p.lift(-np.maximum(line(wide * .43, high * .16, wide * .43, high * .56, .08), line(wide * .57, high * .16, wide * .57, high * .56, .08)) * .1)
            p.lay('#56603c', line(wide * .5, high * .58, wide * .56, high * .76, .2), of='paint')
        else:
            r = np.random.default_rng(seed_of('wish', key))
            for i in range(3):
                a = wide * (.9 - .17 * i)
                top_, n = high * (.66 - .05 * i), 2 + int(r.integers(0, 3))
                for k in range(n):
                    b = top_ - (k + .2) * .62
                    p.lay(ink, line(a - .2, b, a + .18, b - .1 + .1 * r.normal(), .12) * .55)
                    p.lay(ink, line(a, b + .2, a - .06, b - .3, .1) * .4)
        if kind != 'horse':                                             # up, by the same way, all of them
            a = wide * (.3 if kind == 'strokes' else .86)
            tip, foot_ = high * .8, high * .2
            m = np.maximum.reduce([line(a, foot_, a, tip, .2), line(a, tip, a - .62, tip - .72, .18), line(a, tip, a + .62, tip - .72, .18)])
            p.lay('#7a4a3e' if key in (6, 13) else '#35302a', m * (.55 + .4 * step(p.f(1.3, key, 'dry', octaves=2), .3, .5)), of='paint')
        p.lay(WET, step(p.f((1.2, 6, 1.2), key, 'run', octaves=2), .62, .85) * .4)
        p.lift(p.rim * .07, flat=True)
        p.lift(-step(np.hypot(x - wide / 2, y - high * .9), .3, .15) * .3)
        p.lift(-step(y, .32, .1) * .12)
        p.lift(step(p.f(5, key, 'light', octaves=1), .3, .7) * .06 - .03, flat=True)
        cut = np.maximum(np.abs(x - wide / 2) - (high - y) * 1.5 - .5, y - high)
        cord = np.maximum(line(wide / 2, high * .88, wide / 2 - .5, high + CORD, .1), line(wide / 2, high * .88, wide / 2 + .4, high + CORD, .1))
        p.lay('#8f8160', cord, of='straw')
        p.cut(step(cut, -.12, .12) * (1 - step(cord, .4, .6)))
    return on


CORD = 1.5                                                              # of the string a plaque hangs by, above it


def hash_(key) -> int:
    return seed_of('hash', key) % 97


def _near(x, y, a, b, c, d) -> np.ndarray:
    """How far from the line (a, b) to (c, d)."""
    n = max(1e-6, (c - a) ** 2 + (d - b) ** 2)
    t = np.clip(((x - a) * (c - a) + (y - b) * (d - b)) / n, 0, 1)
    return np.hypot(x - a - t * (c - a), y - b - t * (d - b))


@makes('ema_rack')
def ema_rack(k):
    """The rack of wishes: under a little roof rows of wooden plaques, a third of them fallen. Those hung up last all say the same: up."""
    s = Carved('ema_rack')
    post = boards(1, 'post', base=.5, green=.35)
    for i, x in enumerate((2.6, 27.2)):
        s.block((x, 0, 7.7), (x + 2.2, 27.4, 9.9), 'silvered', post, (0, 1, 0), skip=('top', 'foot'), name=f'post {i}')
        s.block((x - .5, 0, 5.2), (x + 2.7, 1.8, 12.4), 'silvered', boards(2, ('sill', i), base=.4, green=.6), (0, 0, 1), name=f'sill {i}')
    for i, (y, sag) in enumerate(((9.0, .2), (16.2, -.3), (23.2, 0))):
        rail = boards(0, ('rail', i), base=.46)
        s.loft([[(x, y + a + d, z) for a, z in ((0, 8.1), (1.3, 8.1), (1.3, 9.3), (0, 9.3))] for x, d in ((4.2, 0), (16, sag), (27.8, 0))], 'silvered', rail, (False, False), (1, 0, 0), (1, 0), name=f'rail {i}')
    # the roof: two slopes of boards on a ridge, one end of it down a little
    over_ = lambda x: -.5 * (x / 32) ** 2
    for i, z in enumerate((3.0, 14.6)):
        t, e = (31.2, 27.1)
        q = [(x, y + over_(x), zz) for x, y, zz in ((.4, e, z), (31.6, e, z), (31.6, t, 8.8), (.4, t, 8.8))]
        thick = 1.1
        ring_ = lambda x: [(x, e + over_(x), z), (x, t + over_(x), 8.8), (x, t - thick * 1.3 + over_(x), 8.8), (x, e - thick + over_(x), z + (.35 if i == 0 else -.35))]
        s.loft([ring_(.3), ring_(31.7)], 'silvered', boards(0, ('roof', i), CAP, .56, wide=1.95, over=2, green=.62), along=(1, 0, 0), skip=(1,), name=f'roof {i}')
    s.loft([[(x, y + over_(x), z) for y, z in ((30.4, 7.5), (31.9, 8.1), (31.9, 9.5), (30.4, 10.1))] for x in (0, 32)], 'silvered', boards(0, 'ridge', base=.42, green=.95), along=(1, 0, 0), skip=(3,), name='ridge')
    for i, (a, b, z) in enumerate(((2, 13, 2.85), (15, 30, 2.85), (6, 22, 14.75))):
        sprig(s, (a, 27.3 + over_(a), z), (b, 27.3 + over_(b), z), 3.0, .7, shag(1.4, ('rack', i), .2, -.09), ('shag', i), detail=1)
    # the wishes, one over another on each of three rails; where some are gone the hooks are bare
    kinds = 'strokes horse strokes strokes strokes pumpkin strokes strokes strokes horse strokes strokes strokes strokes pumpkin strokes strokes'.split()
    r = np.random.default_rng(seed_of('wishes'))
    wide, high, n = 5.9, 4.5, 0
    for row, y in enumerate((9.3, 16.4, 23.4)):
        for layer, xs in enumerate(((4.7, 9.0, 13.4, 17.8, 22.0), (6.6, 11.3, 15.4, 20.1))):
            for i, x in enumerate(xs):
                if (row, layer, i) in ((0, 0, 1), (0, 1, 1), (0, 1, 2), (0, 0, 4), (0, 1, 3), (1, 1, 0), (1, 0, 3), (1, 1, 3), (2, 1, 1), (2, 0, 0)): continue
                x, z = min(21.6, x + r.uniform(-.4, .4)), 7.62 - .66 * layer - .12 * i
                swing, out = r.normal(0, 3.5) + (27 if (row, layer, i) == (0, 0, 3) else 0), 1.6 + .3 * i + 2.6 * layer
                with s.turned(('z', swing, (x + wide / 2, y, z)), ('x', out, (0, y, z))):
                    top_, low = y - .2, y - .2 - high - CORD
                    s.face([(x + wide, top_, z), (x + wide, low, z), (x, low, z), (x, top_, z)], 'silvered', wish(kinds[n % len(kinds)], n, wide, high), (-1, 0, 0), detail=2, both=True, name=f'wish {n}')
                n += 1
    for i, (x, z, turn, kind) in enumerate(((8.6, 4.6, 24, 'strokes'), (14.6, 3.2, -63, 'horse'), (22.4, 5.2, 8, 'strokes'), (18.2, 12.6, 130, 'strokes'))):       # and some on the ground
        with s.turned(('x', 87, (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(x, .42 + .1 * i, z)):
            a, b = wide / 2, (high + CORD) / 2
            s.face([(a, b, 0), (a, -b, 0), (-a, -b, 0), (-a, b, 0)], 'silvered', wish(kind, 20 + i, wide, high), (-1, 0, 0), detail=2, both=True, name=f'lying {i}')
    k.big('ema_rack', (2, 2, 1), s, shape=[(1, 0, 6, 31, 30, 12)])
