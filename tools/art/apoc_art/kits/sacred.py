"""What stands on the way to a god's house in the woods: the gate, stone lanterns, stone figures, the box for coins, the rack of
wishes. Stone that was cut by hand and timber that was painted red, thirty years after the last who looked after them.

They are painted by where each spot lies on the whole thing ({@link Carved}), so moss, rain and worn paint run on round every
corner; what one of them is made of is said by a painter that is handed that place, the way the face looks and how deep in a
corner it lies.
"""
from __future__ import annotations

import math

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
            self.patches[n + 1].same = self.patches[n]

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
        dark = super()._dark(pa.p + s.reshape(-1, 1) * pa.u + t.reshape(-1, 1) * pa.v + pa.n * .06, pa, uh)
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

    # -- shapes ---------------------------------------------------------------------------------------------------------
    def face(self, pts, mat: str, on=None, along=None, sharp=None, hull: int = -1, both: bool = False, detail: float = 1.0, name: str = 'face', lit: int = 0) -> None:
        """A flat face by its corners, in order either way round, seen from the side its first three turn left. {@code along}: which way its
        picture runs (level, if not said); {@code sharp}: for each edge, from corner to corner, how much of an edge it is."""
        m, t = self.stack[-1]
        c = np.array([m @ np.array(p, float) + t for p in pts])
        n = np.cross(c[1] - c[0], c[2] - c[0])
        for i in range(1, len(c) - 1):                                  # the widest of its corners says best which way it looks
            o = np.cross(c[i] - c[0], c[i + 1] - c[0])
            n = o if np.linalg.norm(o) > np.linalg.norm(n) else n
        n = n / np.linalg.norm(n)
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
                       lit=lit, name=f'{name}{" back" if back else ""}', cond=self.conds[-1])
            order = [min(range(4), key=lambda i: abs(poly[i][0] - x) + abs(poly[i][1] - y)) for x, y in ((0, 0), (0, 1), (1, 1), (1, 0))] if box else range(len(c))
            pa.real = [c[i] for i in order]                             # a rectangle's go top left, bottom left, bottom right, top right
            if box and sharp:
                pa.sharp = [sharp[i if (i + 1) % 4 == j else j] for i, j in zip(order, order[1:] + order[:1])]
            elif sharp:
                pa.sharp = list(sharp)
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

    def block(self, lo, hi, mat, on=None, along=None, skip=(), sharp: float = 1.0, taper: float = 0, detail: float = 1.0, ends: float = 1.0, name: str = 'block') -> None:
        """A box, its top {@code taper} narrower all round; {@code skip}: 0 south, 1 east, 2 north, 3 west, 'top', 'foot'."""
        (x0, y0, z0), (x1, y1, z1) = lo, hi
        k = taper
        self.loft([[(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)], [(x0 + k, y1, z1 - k), (x1 - k, y1, z1 - k), (x1 - k, y1, z0 + k), (x0 + k, y1, z0 + k)]],
                  mat, on, ('foot' not in skip, 'top' not in skip), along, (sharp, sharp), skip=[s for s in skip if isinstance(s, int)], detail=detail, ends=ends, name=name)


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
    p.lay(tn, m, np.clip(.24 + .3 * thick + (pile - .5) * .5 + .12 * (p.n_[1] > .5), 0, 1), up=.5)
    return m


def hewn(green: float = .5, base: float = .5, key='stone', foot: float = 5, lichen: float = .5, wet: float = 1.0):
    """Granite cut by hand and left in the rain: mottled in broad flat patches, edges worn round and pale, dark where water runs down from
    an edge, pale lichen in rounds, moss on what lies level, in corners and up from the ground. {@code green}: how much of that."""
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
        f = p.f(5.5, key, 'moss', octaves=4, rough=.55) * .62 + .3 * max(0, up) + .3 * np.clip(p.dark, 0, .8) + .26 * step(y, foot, 0) - .1 * max(0, -up) * 2 - p.rim * .05
        moss(p, f, 1.02 - .52 * green, key)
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


def shag(up: float, key=0, fern: float = .5):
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
                t = (.1, .26, .42, .58)[f] + r.normal(0, .05)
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
    s = Carved(name, dirt=.5, res=32 if whole else 24)                  # nobody comes as near to the one in the lake
    low = (lambda p: 1.1 * step(p.at[..., 1], 42, 13) - .1) if whole else (lambda p: .16)
    # turns round the post (.75 is its front), height, how thick it stands there
    vines = [[(.7, 0, 1), (.62, 16, .9), (.72, 32, .5), (.6, 48, .3), (.68, 62, .12), (.6, 76, 0)], [(.9, 0, .9), (.84, 12, .6), (.92, 26, .2), (.88, 36, 0)], [(.2, 0, .9), (.28, 18, .6), (.2, 34, .1)]]
    climb = lambda i: (lambda p: creeper(p, POSTS[i] + LEAN[i] * p.at[p.H // 2, 0][1] / 90, 8, 5.7, vines, key=name)) if whole and i == 1 else None if whole else drowned
    post = [painted(1, (name, 'post', i), low, green=.5 if whole else 0, after=climb(i)) for i in (0, 1)]
    beam = painted(0, (name, 'beam'), lambda p: .2 * max(0, p.n_[1]) + (.17 if whole else .2))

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
    for i, (x, w, h) in enumerate(((27, 9, 7), (90, 7, 5.5))):
        for a in (15, 100):
            c, d = w / 2 * math.cos(math.radians(a)), w / 2 * math.sin(math.radians(a))
            sprig(s, (x - c, 101.6 + lintel(x), 8 - d), (x + c, 101.6 + lintel(x), 8 + d), 0, h, grass(15, FERN if i else GRASS), ('seeded', i, a), detail=1.5)
    return s
