"""What stands in the rooms: of offices and stores, and of homes and small shops as they were lived in from the 1980s on, then left.

Everything has its front to the north: the side one uses it from (the drawers of a desk, the screen of a television, the open side of a
shelf); a chair looks that way. Tables and worktops are 14 high, and what is put on one (the monitor) hangs 2 below its own block to
stand on them. Most come in several looks, one of them at random where it stands, so that two side by side are not twins.
"""
from __future__ import annotations

import math
from contextlib import contextmanager

import numpy as np

from .. import materials
from ..marks import *
from ..marks import runs as weep
from ..materials import DUST, GRIME, MOSS, RUST, mat, tone
from ..solid import Mat, Patch, Solid
from ..surface import Paint, Tone, seed_of, step
from . import makes
from .retail import bottle, castor, clear, dust, looks, loop, tin

# --- Materials of these rooms ---------------------------------------------------------------------------------------

BROWNED = Tone('#2a201b', '#43332a', '#5e493b', '#7a6150', '#968069')      # rust of a dry room: dark, hardly orange


def _indoor(colour: Tone, key: str) -> Paint:
    """Painted steel that never stood in the rain: even, handled, a few long scratches."""
    p = Paint(3, 3, 'indoor', key).fill(colour, .5)
    p.lift((p.cloud(34, 'broad', octaves=2) - .5) * .07 + (p.cloud(8, 'rub', octaves=3) - .5) * .028)
    p.lay('#6b6148', p.patches(.3, 22, 'hands', edge=.5) * .14)
    r = p.rng('scratch')
    at_ = [(r.random() * p.w, r.random() * p.h, r.normal(0, .4), 4 + r.random() * 12) for _ in range(9)]
    p.lift(p.draw(lambda d, at: [d.line([at(x, y), at(x + np.cos(a) * n, y + np.sin(a) * n)], fill=255, width=1) for x, y, a, n in at_], .1) * .06)
    return p


def _veneer(colour: Tone, key: str, along: str = 'x', boards: float = 0) -> Paint:
    """Wood in one sheet, or in wide boards: long fine grain, a slow figure in it."""
    p = Paint(3, 3, 'veneer', key)
    x = p.x + (p.cloud(30, 'bend', octaves=2, stretch=3) - .5) * 9
    row = np.zeros_like(p.x)
    if boards:
        k = (p.x // boards).astype(int)
        r = p.rng('boards').random((2, int(p.w / boards) + 1))
        row, x = r[0][k] - .5, x + r[1][k] * 60
    figure = np.sin(x * 1.15) * .5 + np.sin(x * .43 + 1) * .5
    p.fill(colour, np.clip(.5 + row * .3 + figure * .075 + (p.cloud(2.4, 'grain', octaves=2, stretch=11) - .5) * .24 + (p.cloud(26, 'broad', octaves=2, stretch=2) - .5) * .2, 0, 1))
    if boards: p.lift(-p.every(boards, .9, 'x') * .15), p.lift(p.every(boards, .7, 'x', 1) * .035)
    if along == 'x': p.lab = p.lab.transpose(1, 0, 2).copy()
    return p


def _stainless() -> Paint:
    """Brushed sheet, dull with years of wiping, spotted by water."""
    p = Paint(3, 3, 'stainless').fill(Tone('#434b4b', '#697170', '#8d938f', '#acb0a8', '#cbccc2'), .52)
    p.lift((p.cloud(26, 'broad', octaves=2) - .5) * .1 + (p.cloud(2.2, 'brush', octaves=2, stretch=9) - .5) * .045)
    p.lab = p.lab.transpose(1, 0, 2).copy()
    p.lay('#6d654f', p.patches(.2, 10, 'spots', edge=.35) * .2)
    return p


def _glazed(colour: Tone, key: str) -> Paint:
    """Porcelain and enamel: smooth, a soft shine that comes and goes."""
    p = Paint(3, 3, 'glazed', key).fill(colour, .55)
    p.lift((p.cloud(24, 'broad', octaves=2) - .5) * .07)
    p.lay('#8f805c', p.patches(.3, 18, 'yellow', edge=.5) * .12)
    return p


def _soft(colour: Tone, key: str, fold: float = .1) -> Paint:
    """Bedding, cushions, clothes: folds, no weave one could see."""
    p = Paint(3, 3, 'soft', key).fill(colour, .52)
    c = p.cloud(11, 'fold', octaves=3, stretch=1.6)
    p.lift((c - .5) * fold + step(np.abs(c - .5), .05, 0) * -.035)
    p.lay('#6b5a3c', p.patches(.16, 18, 'stain', edge=.3) * .2)
    return p


def _felt(colour: Tone, key: str) -> Paint:
    """The cloth of an office screen: a tight coarse weave."""
    p = Paint(3, 3, 'felt', key).fill(colour, .5)
    p.lift((p.cloud(30, 'broad', octaves=2) - .5) * .06 + (p.cloud(1.4, 'nap', octaves=1) - .5) * .02)
    p.lift((p.x % 2 < 1) * (p.y % 2 < 1) * -.036, flat=True)            # every other thread of every other row, a shade down
    p.lay(GRIME, p.patches(.2, 22, 'grey', edge=.5) * .08)
    return p


def _hide(colour: Tone, key: str) -> Paint:
    """Artificial leather: a dull shine, fine creases where one sat."""
    p = Paint(2, 2, 'hide', key).fill(colour, .5)
    p.lift((p.cloud(16, 'shine', octaves=2) - .5) * .11)
    c = p.cloud(6, 'crease', octaves=3)
    p.lift(-step(np.abs(c - .52), .035, 0) * .06)
    return p


def _board(colour: Tone, key: str) -> Paint:
    """Cardboard: soft, buckled by damp, the flutes just showing."""
    p = Paint(2, 2, 'board', key).fill(colour, .52)
    p.lift((p.cloud(18, 'buckle', octaves=3) - .5) * .09 - p.every(2, .5, 'x') * .012)
    p.lay('#5a4c36', p.patches(.16, 13, 'damp', edge=.25) * .28)
    return p


def _leaves_edge(key: str) -> Paint:
    """The cut edges of paper in a pile."""
    p = Paint(2, 2, 'edges', key).fill(Tone('#7f7a68', '#a19b86', '#bfb9a3', '#d2ccb7'), .62)
    p.lift((p.cloud(3, 'sheet', octaves=2, stretch=.3) - .5) * .12 - p.every(2, .5, 'y') * .05)
    return p


for _n, _m in {
    'stainless': lambda: Mat(_stainless, edge=.09, grime=.4), 'pages': lambda: Mat(lambda: _leaves_edge('pages'), edge=.02, grime=.3),
    'void': lambda: Mat(lambda: Paint(1, 1, 'void').fill(Tone('#0e1112', '#1b2021'), .5), edge=0, grime=.2, ao=.5),
}.items(): materials.PLAIN.setdefault(_n, _m)
for _n, _m in {
    'alu': lambda c: Mat(lambda: _indoor(tone(c), c), edge=.075, grime=.45),
    'office': lambda c: Mat(lambda: _indoor(tone(c), c), edge=.075, chip=BROWNED, chips=.13, grime=.45),
    'veneer': lambda c: Mat(lambda: _veneer(tone(c, 1.1), c), edge=.07, grime=.42), 'veneer_up': lambda c: Mat(lambda: _veneer(tone(c, 1.1), c, 'y'), edge=.07, grime=.42),
    'boards': lambda c: Mat(lambda: _veneer(tone(c, 1.2), c + 'b', boards=8), edge=.07, grime=.45), 'boards_up': lambda c: Mat(lambda: _veneer(tone(c, 1.2), c + 'b', 'y', 8), edge=.07, grime=.45),
    'glazed': lambda c: Mat(lambda: _glazed(tone(c), c), edge=.05, chip=Tone('#3a3630', '#5a554b'), chips=.05, grime=.42),
    'soft': lambda c: Mat(lambda: _soft(tone(c), c), edge=.03, grime=.42, ao=.62), 'felt': lambda c: Mat(lambda: _felt(tone(c), c), edge=.03, grime=.4),
    'board': lambda c: Mat(lambda: _board(tone(c), c), edge=.045, grime=.42, of='paper'), 'hide': lambda c: Mat(lambda: _hide(tone(c), c), edge=.08, grime=.4),
}.items(): materials.FAMILIES.setdefault(_n, _m)

GREY, BEIGE, ALU = 'office:#7f8680', 'plastic:#aca58f', 'alu:#9b9f98'


# --- Shapes a block's box does not give ------------------------------------------------------------------------------


class Thing(Solid):
    """A {@link Solid} with faces of any number of corners, and round, soft and cut-out bodies made of them. What reaches out of
    its block takes no corner shading from the game, which would come out black there; nor does what has its light painted on, or its
    panes would show again."""

    body = None                                                         # what is being built is the skin of this, see smooth

    @contextmanager
    def smooth(self, body):
        """{@code with s.smooth(body): ...}: the faces built inside are the skin of one soft body, and no edge between them is to show.
        The game would light each by where it looks and so draw every one; they take the same light everywhere instead, and theirs is
        painted: from the slope of {@code body(x, y, z)}, which grows from within outwards. The same from all four sides, as the block
        may be turned."""
        was, self.body = self.body, body
        try: yield self
        finally: self.body = was

    def face(self, pts, mat: str, on=None, both: bool = False, detail: float = 1.0, lit: int = 0, bent: bool = True, name: str = 'face') -> None:
        """A flat face by its corners, counter-clockwise seen from its front, its material laid level on it however it leans. {@code on}
        may ask the paint where each texel lies: {@code p.wx, p.wy, p.wz}, in sixteenths, before any turn. {@code bent}: it is a piece
        of something round or soft, whose edges do not wear."""
        m, t = self.stack[-1]
        c = np.array(pts, float)
        n = sum(np.cross(c[i] - c[0], c[i + 1] - c[0]) for i in range(1, len(c) - 1))
        n = n / np.linalg.norm(n)
        for way in ((1, -1) if both else (1,)):
            nn, q = n * way, c if way > 0 else c[::-1]
            uh = np.array((1.0, 0, 0)) - nn * nn[0] if abs(nn[1]) > .8 else np.cross((0, 1, 0), nn)
            uh = uh / np.linalg.norm(uh)
            vh = np.cross(uh, nn)
            a, b = (q - q[0]) @ uh, (q - q[0]) @ vh
            wide, tall = max(1e-3, np.ptp(a)), max(1e-3, np.ptp(b))
            o, u, v = q[0] + uh * a.min() + vh * b.min(), uh * wide, vh * tall
            poly = [(float((x - a.min()) / wide), float((y - b.min()) / tall)) for x, y in zip(a, b)]
            if len(poly) == 4 and all(min(abs(x), abs(x - 1)) < 1e-4 and min(abs(y), abs(y - 1)) < 1e-4 for x, y in poly): poly = None

            def paint(p, o=o, u=u, v=v, body=self.body, way=way):
                g, h = p.x / p.w, p.y / p.h
                p.wx, p.wy, p.wz = (o[i] + g * u[i] + h * v[i] for i in range(3))
                if on: on(p)
                if body is None: return
                e, at = .12, (p.wx, p.wy, p.wz)
                d = [(body(*(c + e * (i == j) for j, c in enumerate(at))) - body(*(c - e * (i == j) for j, c in enumerate(at)))) * way for i in range(3)]
                up = d[1] / np.maximum(1e-6, np.sqrt(d[0] ** 2 + d[1] ** 2 + d[2] ** 2))
                p.lab[..., 0] *= (.7 + up * np.abs(up) * np.where(up > 0, .3, .2)) ** .75
            self.patches.append(Patch(m @ o + t, m @ u, m @ v, m @ nn, mat, paint if on or self.body else None, poly=poly, detail=detail, round=bent, lit=lit, shade=self.body is None, name=name, cond=self.conds[-1]))

    def skin(self, a, b, c, d, mat: str, on=None, **kw) -> None:
        """Four corners, counter-clockwise: one face, or two where they do not lie in a plane."""
        a, b, c, d = (np.array(q, float) for q in (a, b, c, d))
        n = np.cross(b - a, c - a)
        long = np.linalg.norm(n)
        if long < 1e-6: return self.face((a, c, d), mat, on, **kw) if np.linalg.norm(np.cross(c - a, d - a)) > 1e-6 else None
        if np.linalg.norm(np.cross(c - a, d - a)) < 1e-6: return self.face((a, b, c), mat, on, **kw)
        off = abs((d - a) @ n) / long
        if off < .05:                                                   # nearly level: one face, a hair larger where it is not quite, or light shows at its seams
            mid = (a + b + c + d) / 4
            return self.face([q + (q - mid) * (.03 / max(.5, np.linalg.norm(q - mid)) if off > .004 else 0) for q in (a, b, c, d)], mat, on, **kw)
        self.face((a, b, d), mat, on, **kw), self.face((c, d, b), mat, on, **kw)

    def prism(self, axis: str, pts, lo: float, hi: float, mat, on=None, cap=None, caps=(True, True), detail: float = 1.0, bent: bool = True, hollow: bool = False, lit: int = 0) -> None:
        """A convex outline (its corners in the other two axes, in the order x, y, z) drawn out along an axis. {@code mat}: a name, or
        (sides, ends)."""
        side, end = (mat, mat) if isinstance(mat, str) else mat
        k = 'xyz'.index(axis)
        a, b = [i for i in range(3) if i != k]

        def at(c, h):
            q = np.zeros(3)
            q[k], q[a], q[b] = h, c[0], c[1]
            return q
        pts = [tuple(c) for c in pts]
        if np.cross(at(pts[1], 0) - at(pts[0], 0), at(pts[2], 0) - at(pts[1], 0))[k] < 0: pts = pts[::-1]      # now counter-clockwise from the far end
        low, up = [at(c, lo) for c in pts], [at(c, hi) for c in pts]
        n = len(pts)
        if not hollow:
            m, t = self.stack[-1]
            planes = []
            for i in range(n):
                j = (i + 1) % n
                planes.append((m @ np.cross(low[j] - low[i], up[i] - low[i]), m @ low[i] + t))
            e = np.eye(3)[k]
            planes += [(m @ -e, m @ low[0] + t), (m @ e, m @ up[0] + t)]
            self._hull(planes, [m @ q + t for q in low + up])
        for i in range(n):
            j = (i + 1) % n
            if np.linalg.norm(low[i] - low[j]) > 1e-3: self.face((low[i], low[j], up[j], up[i]), side, on, detail=detail, bent=bent, lit=lit, name=f'prism {axis} side {i}')
        if caps[1]: self.face(up, end, cap, detail=detail, lit=lit, name=f'prism {axis} far end')
        if caps[0]: self.face(low[::-1], end, cap, detail=detail, lit=lit, name=f'prism {axis} near end')

    def loft(self, rings, mat, on=None, inside: bool = False, top: str | None = None, foot: str | None = None, cap=None, detail: float = 1.0, lit: int = 0) -> None:
        """A round body through rings of as many corners each, from its foot up (each going round the same way); {@code inside}: seen
        from within. {@code top}, {@code foot}: what closes its ends."""
        rings = [[np.array(q, float) for q in r] for r in rings]
        n = len(rings[0])
        mid = [np.mean(r, 0) for r in rings]
        for r0, r1, c0, c1 in zip(rings, rings[1:], mid, mid[1:]):
            for i in range(n):
                j = (i + 1) % n
                q = [r0[i], r0[j], r1[j], r1[i]]
                out = np.cross(q[2] - q[0], q[3] - q[1])
                if (out @ (np.mean(q, 0) - (c0 + c1) / 2) < 0) != inside: q = q[::-1]
                self.skin(*q, mat, on, detail=detail, lit=lit)
        for ring, m, up in ((rings[-1], top, 1), (rings[0], foot, -1)):
            if m:
                ax = mid[-1] - mid[0] if np.linalg.norm(mid[-1] - mid[0]) > 1e-6 else np.array((0, 1.0, 0))
                n_ = np.cross(ring[1] - ring[0], ring[2] - ring[1])
                self.face(ring if n_ @ ax * up > 0 else ring[::-1], m, cap, detail=detail)

    def drape(self, xs, zs, h, mat: str, on=None, foot=None, detail: float = 1.0) -> None:
        """Something soft that lies: a sheet over a grid, {@code h(x, z)} high; its border goes down to {@code foot} (a height) if given."""
        P = lambda x, z: (x, h(x, z), z)
        for x0, x1 in zip(xs, xs[1:]):
            for z0, z1 in zip(zs, zs[1:]): self.skin(P(x0, z0), P(x0, z1), P(x1, z1), P(x1, z0), mat, on, detail=detail)
        if foot is None: return
        F = lambda x, z: (x, foot, z)
        (a, b), (c, d) = (zs[0], zs[-1]), (xs[0], xs[-1])
        for x0, x1 in zip(xs, xs[1:]):
            self.skin(P(x1, a), F(x1, a), F(x0, a), P(x0, a), mat, on, detail=detail), self.skin(P(x0, b), F(x0, b), F(x1, b), P(x1, b), mat, on, detail=detail)
        for z0, z1 in zip(zs, zs[1:]):
            self.skin(P(c, z0), F(c, z0), F(c, z1), P(c, z1), mat, on, detail=detail), self.skin(P(d, z1), F(d, z1), F(d, z0), P(d, z0), mat, on, detail=detail)

    def shade(self, lo, hi) -> None:
        """Something that is not seen but keeps the light off: inside bodies made of faces."""
        self.box(lo, hi, 'iron', only=())

    def _cells(self, size, free=False):
        out = super()._cells(size, free)
        for _, quads in out.values():
            for q in quads:
                if q.get('shade') is False or any(c < -.5 or c > 16.5 for at in q['points'] for c in at[:3]): q['ambientocclusion'] = False
        return out


def run(s: Solid, lo, hi, mat, on=None, skip=(), end: float = 0, **kw) -> None:
    """A box that goes on through a row: its ends are there only where the row ends, {@code end} in from the block's side."""
    s.box(lo, hi, mat, on, skip=('west', 'east', *skip), **kw)
    own = s.patches[-1].hull
    for side in ('west', 'east'):
        if side in skip: continue
        with s.only(**{side: False}): s.box((lo[0] + end, *lo[1:]), (hi[0] - end, *hi[1:]), mat, on if isinstance(on, dict) else None, only=(side,), **{**kw, 'hollow': True})
        s.patches[-1].hull = own                                        # or it would hide its own end


def drift(p, seed: int, cell: float, octaves: int = 2) -> np.ndarray:
    """Soft clouds, 0 to 1, laid out in the room and not on the face, so that they run on over the edges of a body made of many."""
    g = np.random.default_rng(seed_of('drift', seed)).random((16, 16, 16))
    out, sum_ = 0, 0
    for o in range(octaves):
        q = [np.asarray(c) * 2 ** o / cell + 7.3 + 3.1 * o for c in (p.wx, p.wy, p.wz)]
        i = [np.floor(c).astype(int) for c in q]
        f = [(c - k) ** 2 * (3 - 2 * (c - k)) for c, k in zip(q, i)]
        v = 0
        for a in range(8):
            b = (a & 1, a >> 1 & 1, a >> 2)
            v = v + g[tuple((k + d) % 16 for k, d in zip(i, b))] * np.prod([t if d else 1 - t for t, d in zip(f, b)], 0)
        out, sum_ = out + v * .5 ** o, sum_ + .5 ** o
    return np.clip((out / sum_ - .5) * 1.5 + .5, 0, 1)


def cloth(p, colour: str, seed: int = 0, fold: float = .07, stain: float = .22, size: float = 1.0) -> None:
    """Old cotton: gone pale here, dark there, slack folds, a stain that dried."""
    p.lay(tone(colour), 1, np.clip(.52 + (drift(p, seed, 6 * size) - .5) * .3, 0, 1))
    c = drift(p, seed + 1, 2.4 * size)
    p.lift((c - .5) * fold - step(np.abs(c - .5), .045, .01) * fold * .5)
    p.lay('#6b5a3c', step(drift(p, seed + 2, 4.5 * size), .66, .84) * stain)


def bag(half, puff: float, low: float = .5, dip: float = .5, wide: float = .2, power: float = 2.6):
    """The shape of something stuffed, as {@link Thing#smooth} takes it: {@code half} its two half widths, {@code low} the height of
    its seam, {@code puff} its top; {@code dip} deep where a button or a head pressed it in."""
    def gauge(x, z): return (np.abs(x / half[0]) ** 5 + np.abs(z / half[1]) ** 5) ** .2

    def body(x, y, z):
        r = gauge(x, z)
        top = low + (puff - low) * np.clip(1 - np.minimum(r, .97) ** power, 0, 1) ** .62 - np.maximum(0, r - .97) * 9 - dip * np.exp(-(r / wide) ** 2)
        return np.where(y > low + .04, y - top, r * 4 - y * .8)
    body.gauge = gauge
    return body


def rounded(x0, y0, x1, y1, r: float, n: int = 1) -> list:
    """An oblong's corners, each cut off in {@code n} steps."""
    out = []
    for cx, cy, a in ((x1 - r, y1 - r, 0), (x0 + r, y1 - r, 90), (x0 + r, y0 + r, 180), (x1 - r, y0 + r, 270)):
        for i in range(n + 1):
            t = math.radians(a + 90 * i / n)
            out.append((cx + r * math.cos(t), cy + r * math.sin(t)))
    return out


def ring(cx, y, cz, rx, rz=None, n: int = 10, phase: float = .5) -> list:
    """A level oval."""
    rz = rx if rz is None else rz
    return [(cx + rx * math.cos(2 * math.pi * (i + phase) / n), y, cz + rz * math.sin(2 * math.pi * (i + phase) / n)) for i in range(n)]


# --- Small things that lie about -------------------------------------------------------------------------------------


def sheet(s: Solid, x, y, z, turn: float = 0, size=(2.6, 3.6), kind: int = 0, curl: float = .3) -> None:
    """A sheet of paper that has lain here for years: print on it, a corner come up."""
    w, h = size[0] / 2, size[1] / 2

    def on(p):
        r = p.rng('print', x, z)
        p.lay('#8c7c56', p.patches(.3, 6, 'foxed', edge=.4) * .3)
        for q in np.arange(1.2, p.h - 1, 1.15): p.lay('#3f403c', p.box(.9, q, .9 + (p.w - 1.8) * (.45 + .55 * r.random()), q + .5, .1) * .42)
        if kind == 1: p.lay('#7a8d94', p.box(1, p.h * .5, p.w - 1, p.h * .86, .1) * .7)
        if kind == 2: p.lay('#8a4a3e', p.disc(p.w * .72, p.h * .82, .9) * .75)
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.quad([(-w, .05, -h), (-w, .05, h), (w, .05, h), (w, .05 + curl, -h)] if abs(curl) < 1e-6 else [(-w, .05, -h), (-w, .05, h), (w, .05, h), (w, .05, -h)], 'paper', on=on, detail=2)


def mug(s: Solid, x, y, z, colour='#7a8f8c', r: float = .75, h: float = 1.6, turn: float = 0, lying: bool = False) -> None:
    m = f'glazed:{colour}'
    with s.turned(*([('z', 90, (0, 0, 0))] if lying else []), ('y', turn, (0, 0, 0)), move=(x, y + (r * .88 if lying else 0), z)):
        s.cyl('y', (0, 0), r, 0, h, m, sides=8, cap=lambda p: p.lay('#2b2622', p.disc(p.w / 2, p.h / 2, p.w * .37)), on=lambda p: p.lay(tone('cream'), p.box(-1, p.h * .3, p.around + 1, p.h * .42, .1) * .5))
        s.tube([(r * .8, h * .82, 0), (r * 1.75, h * .72, 0), (r * 1.75, h * .35, 0), (r * .8, h * .22, 0)], .17, m, sides=3, ends=False)


def books(s: Solid, x0, x1, y, z0, z1, seed: int = 0, kind: str = 'binder', lean: float = 0, gap: float = .12) -> None:
    """A row of binders or books from {@code x0} to {@code x1}, spines to the north, as they were left; the last leans if there is
    room for it."""
    r = np.random.default_rng(seed_of('books', seed))
    hues = ('#4f6474', '#6b7a5c', '#8a5a4c', '#7f7a6c', '#4c5250', '#9a8a5c', '#5a6f78', '#7a4c4a') if kind == 'binder' else ('#8a8270', '#5f4a3c', '#6d7a70', '#a39a80', '#7c4a40', '#4a5a66', '#938057', '#59594f')
    x = x1
    while True:
        n = int(1 + r.integers(3)) if kind == 'book' else int(1 + r.integers(2))
        w = n * (.62 + .3 * r.random() if kind == 'book' else 1.25 + .25 * r.random())
        if x - w < x0: break
        h = (3.4 + 1.3 * r.random()) if kind == 'book' else 4.9 + .15 * r.random()
        c = [hues[int(r.integers(len(hues)))] for _ in range(n)] if kind == 'book' else [hues[int(r.integers(len(hues)))]] * n
        deep = z0 + r.random() * .7

        def front(p, c=c, n=n, q=int(r.integers(99))):
            g = p.rng('spine', q)
            for i in range(n):
                a, b = p.w * i / n, p.w * (i + 1) / n
                p.lay(tone(c[i]), p.box(a, -1, b, p.h + 1, .1), .5 + (p.x - (a + b) / 2) / (b - a) * -.12)
                if kind == 'binder':
                    if g.random() < .85:
                        p.lay(tone('#b9b39d'), p.box(a + .7, p.h * .1, b - .7, p.h * .52, .1), .6)
                        for y in np.arange(p.h * .16, p.h * .48, 1.6): p.lay('#3b3c38', p.box(a + 1.2, y, b - 1.2, y + .7, .1) * .6)
                    p.lay('#15181a', p.disc((a + b) / 2, p.h * .78, min(1.2, (b - a) * .3), .4)), p.lift(p.disc((a + b) / 2, p.h * .78 + .3, 1.5, .3) * .05)
                else:
                    y = p.h * (.12 + .1 * g.random())
                    p.lay(tone('cream'), p.box(a + .5, y, b - .5, y + p.h * .3, .1) * .55, .55)
                    p.lay(tone('#b0924e'), p.box(a, p.h * .84, b, p.h * .84 + .7, .1) * .5)
                if i: p.lift(-p.box(a - .35, -1, a + .35, p.h + 1, .1) * .22)
        body = f'office:{c[0]}' if kind == 'binder' else f'soft:{c[0]}'
        s.box((x - w, y, deep), (x - gap * (r.random() < .5), y + h, z1), {'up': 'pages', 'south': 'pages', 'all': body}, {'north': front, 'up': lambda p: dust(p, much=.4), 'south': lambda p, n=n: (p.lay('#77725f', .5, .5), [p.lift(-p.box(p.w * i / n - .5, -1, p.w * i / n + .5, p.h + 1, .1) * .22) for i in range(n + 1)])}, skip=('down',), loose=True, detail=2)
        x -= w
    if lean and x - x0 > 1.5:
        c = hues[int(r.integers(len(hues)))]
        w, h = (1.3, 4.9) if kind == 'binder' else (.7, 4)
        with s.turned(('z', -lean, (x, y, 0))):
            s.box((x - w - .05, y, z0 + .3), (x - .05, y + h, z1 - .2), {'up': 'pages', 'south': 'pages', 'all': f'office:{c}'}, {'north': lambda p: p.lay(tone('#b9b39d'), p.box(.7, p.h * .1, p.w - .7, p.h * .5, .1), .6)}, loose=True, detail=2)


def pile(s: Solid, x, y, z, h: float = 1.2, size=(3, 4), turn: float = 0) -> None:
    """Papers in a pile, not quite square."""
    w, d = size[0] / 2, size[1] / 2
    for i, (a, b, t) in enumerate(((0, .55, 0), (.55, 1, 7))):
        with s.turned(('y', turn + t, (0, 0, 0)), move=(x + .15 * i, y, z)):
            s.box((-w, h * a, -d), (w, h * b, d), {'up': 'paper', 'all': 'pages'}, {'up': lambda p: [p.lay('#3f403c', p.box(1, q, p.w - 1.5, q + .5, .1) * .35) for q in np.arange(1.6, p.h - 1, 1.3)]}, skip=('down',), loose=True, detail=2)


# --- Offices ---------------------------------------------------------------------------------------------------------


def _grip(s: Solid, x0, x1, y, z, metal: str = 'zinc') -> None:
    """A bar one pulls a drawer by."""
    s.box((x0, y, z - .4), (x1, y + .45, z), metal, skip=('south',))


def _pull(s: Solid, x0, x1, y0, y1, z, out: float, face: str, on=None, grip=None, fill=None, inner: str = 'office:#767d77', tip: float = 0, detail: float = 1) -> None:
    """A drawer, its front .4 before {@code z}, pulled {@code out} so far. {@code fill}: what is in it, as (height, material, painter)."""
    with s.turned(('x', tip, (0, y0, z))):
        s.box((x0, y0, z - .4 - out), (x1, y1, z - out), face, {'north': on} if on else None, skip=() if out else ('south',), detail=detail)
        if grip: grip(z - .4 - out)
        if not out: return
        a, b, t = x0 + .25, x1 - .25, .35
        for q in (a, b - t): s.box((q, y0 + .3, z - out), (q + t, y1 - .5, z + .5), inner, skip=('north', 'south', 'down'))
        s.box((a + .05, y0 + .1, z - out), (b - .05, y0 + .35, z + .5), inner, skip=('north', 'south'))
        if fill: s.box((a + t, y0 + .4, z - out + .1), (b - t, y0 + .4 + fill[0], z + .5), fill[1], {'up': fill[2]}, only=('up', 'north'), detail=2)


def _folders(p) -> None:
    """Hanging folders seen from above: edges close together, a tab here and there."""
    p.lift(-p.every(1.7, .6, 'y') * .2)
    r = p.rng('tabs')
    for y in np.arange(1, p.h, 3.4): p.lay(tone(('cream', '#6d8290', '#8f6a4c')[int(r.integers(3))]), p.box(1 + r.random() * (p.w - 6), y, 5 + r.random() * (p.w - 5), y + 1, .1) * .8)


@makes('office_desk')
def office_desk(k):
    looks(k, 'office_desk', {'': [_desk(n) for n in range(3)]})
    k.shape('office_desk', [(0, 12, 2, 16, 14, 16), (0, 0, 2, 6, 12, 16), (15, 0, 2, 16, 12, 16)])


def _desk(n: int) -> Solid:
    """The grey steel desk of every office: three drawers to one side, a flat one over the knees. Left in the middle of a call; tidy, with
    its files; or cleared, two drawers gone through."""
    s = Thing(f'office_desk{n}')
    z = 2.6
    open_ = {0: ((0, 1, 4.6),), 1: ((0, 0, 1.6),), 2: ((0, 2, 99), (0, 0, 5.2))}[n]
    rows = ((.9, 5.5), (5.8, 9.2), (9.5, 12.7))

    def carcass(p):
        for _, i, _ in open_:
            a, b = rows[i]
            p.lay('#141718', p.box(1, (12.9 - b) * 2 + .4, p.w - 1, (12.9 - a) * 2 - .4, .2))
    flank = lambda p: (seam(p, 0, 2, p.w, 2, .6, .08), dent(p, p.w * .4, p.h * .6, 5, .05), scratch(p, 4, p.h - 6, 12, p.h - 5, '#a5a89f'))
    s.box((.1, .6, z), (5.7, 12.9, 15.4), GREY, {'west': flank, 'east': None, 'north': carcass}, skip=('up',))
    s.box((14.9, .6, z), (15.9, 12.9, 15.4), GREY, {'east': flank}, skip=('up',))
    s.box((5.7, 4.4, 14.2), (14.9, 12.9, 14.8), GREY, {'south': lambda p: (frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .7, .09), label(p, 3, 3, 9, 7, 'white', 'dark', 2))}, skip=('up', 'west', 'east'))
    for x0, x1 in ((.4, 5.4), (15.1, 15.7)): s.box((x0, 0, 3), (x1, .6, 15), 'plastic:dark', skip=('up',))
    for i, (a, b) in enumerate(rows):
        out = next((o for _, j, o in open_ if j == i), 0)
        if out == 99: continue
        def plate(p, i=i):
            panel(p, p.w / 2 - 3, p.h * .5, p.w / 2 + 3, p.h * .5 + 2.6, '#a9aba0', .08), p.lay(tone('cream'), p.box(p.w / 2 - 2.2, p.h * .5 + .6, p.w / 2 + 2.2, p.h * .5 + 2, .1) * .8, .6)
            if i == 2: p.lay('#26292a', p.disc(p.w - 2.4, 2.6, .8)), p.lift(p.disc(p.w - 2.7, 2.3, .4) * .2)
        _pull(s, .3, 5.5, a, b, z, out, GREY, plate, lambda q, b=b: _grip(s, 1.9, 3.9, b - 1.2, q), fill=(2.6, 'paper', _folders) if i == 0 else (1.4, 'paper', lambda p: (p.lay('#6b5a44', p.box(1, 2, 5, p.h - 2, .3) * .7), p.lay('#8a4a3e', p.box(6, 1, 7, 6, .1)))), tip=-4 if n == 2 and i == 0 else 0)
    _pull(s, 5.9, 14.7, 11.2, 12.8, z, 1.1 if n == 2 else 0, GREY, lambda p: p.lift(-p.box(p.w / 2 - 4, p.h - 1, p.w / 2 + 4, p.h, .1) * .1), lambda q: _grip(s, 9.2, 11.4, 11.4, q), fill=(.7, 'paper', None))
    s.box((5.9, 11.2, z + .5), (14.7, 12.8, 12), GREY, only=('down',), hollow=True)

    def top(p):                                                         # a green mat under the hands, dust with clean places on it
        p.lay(tone('#5e6f61'), p.box(3, 2.6, p.w - 5, 19, .3) * .85, .5 + (p.cloud(14, 'mat', octaves=2) - .5) * .3)
        p.lift((p.box(3, 2.6, p.w - 5, 19, .2) - p.box(3.8, 3.4, p.w - 5.8, 18.2, .2)) * .07)
        for x, y in ((9, 8), (21, 12)): p.lift(-(p.disc(x, y, 2.1) - p.disc(x, y, 1.6)) * .09)
        dust(p, *({0: ((9, 3, 23, 9), (24, 6, 31, 15)), 1: ((0, 15, 9, 27),), 2: ((8, 9, 24, 24), (25, 3, 31, 9))}[n]), much=.42)
    s.box((0, 12.9, 1.7), (16, 14, 16), {'up': 'plastic:#8d9088', 'all': 'office:#959990'}, {'up': top, 'north': lambda p: p.lift(-p.box(0, p.h - .8, p.w, p.h, .1) * .12)})

    def keys(p):
        for j in range(4):
            for i in range(14):
                if (j, i) not in ((1, 9), (2, 4)): p.lay(tone('#c4bfa9' if 0 < i < 12 else '#8f8b7a'), p.box(1 + i * 1.94, 1 + j * 1.85, 2.4 + i * 1.94, 2.3 + j * 1.85, .1), .55)
        p.lay(tone('#c4bfa9'), p.box(9, 8.5, 20, 9.6, .1), .5)
    if n == 0:
        with s.turned(('y', 4, (8, 0, 4)), ('x', 3, (8, 14, 5))): s.box((4.6, 14.05, 2.7), (11.6, 14.6, 5.5), BEIGE, {'up': lambda p: (p.lay('#6f6b5b', p.box(.6, .6, p.w - .6, p.h - .6, .2) * .8), keys(p))}, skip=('down',), detail=2)
        sheet(s, 3.2, 14, 4.6, 22), sheet(s, 2.6, 14.06, 8.4, -13, kind=1)
        _telephone(s, 13.4, 14, 6.4, off=True)
        mug(s, 1.8, 14, 12.4, '#8a5a4c', turn=60)
    if n == 1:
        books(s, .3, 5.2, 14, 9.8, 14.9, 21, lean=13)
        s.box((.1, 14, 9.6), (.35, 17, 12.6), 'zinc')
        _month(s, 13.2, 14, 9.4, -16)
        pile(s, 3.2, 14, 4.8, 1.1, (3.2, 4.2), 5)
        mug(s, 13.8, 14, 4.6, '#7d8f8a', turn=-40)
        with s.turned(('y', 35, (0, 0, 0)), move=(10.4, 14.05, 4.4)): s.box((-1.8, 0, -.14), (1.8, .28, .14), 'plastic:#3d5262', skip=('down',))
    if n == 2:
        sheet(s, 12.4, 14, 5, -31, kind=2), sheet(s, 3.4, 14, 6.6, 12)
        with s.turned(('y', 20, (0, 0, 0)), move=(4, 14, 11.4)): s.box((-1.6, 0, -1.6), (1.6, .9, 1.6), 'glazed:#5b6a66', {'up': lambda p: (panel(p, 1, 1, p.w - 1, p.h - 1, '#4b4a44', -.12), p.lay('#8c887a', p.patches(.3, 2, 'ash', edge=.1) * p.box(1.4, 1.4, p.w - 1.4, p.h - 1.4) * .8), p.lay('#b98f5c', p.box(2.4, 3, 4.4, 3.8, .1)))}, skip=('down',))
        sheet(s, 9.5, 0, 1.2, 70)
    return s


def _telephone(s: Solid, x, y, z, off: bool = False) -> None:
    """A push-button telephone; {@code off}: its receiver hangs over the desk's edge by the cord."""
    c = 'plastic:#a9a28b'

    def keys(p):
        panel(p, 1.4, p.h * .38, p.w - 1.4, p.h - 1, '#77725f', -.06)
        for j in range(4):
            for i in range(3): p.lay(tone('#cbc6b2'), p.box(2.2 + i * 2.6, p.h * .44 + j * 1.75, 4 + i * 2.6, p.h * .44 + 1.1 + j * 1.75, .1), .6)
    with s.turned(('y', 8, (x, 0, z)), ('x', 7, (x, y, z + 2))):
        s.box((x - 1.6, y, z - 2), (x + 1.6, y + .95, z + 2), c, {'up': keys}, skip=('down',), detail=2)
        if off:
            for q in (-1.5, .7): s.box((x + q, y + .95, z + .7), (x + q + .8, y + 1.3, z + 1.8), c, skip=('down',))
        else: s.box((x - 2, y + 1.1, z + .7), (x + 2, y + 1.9, z + 1.7), c)
    if not off: return
    s.tube([(x + 1.4, y + .4, z - 1.8), (x + 1.6, y + .3, z - 3.6), (x + 1.7, y - 1.4, 1), (x + 1.2, y - 5, .9), (x + 1.3, y - 6.2, 1)], .2, 'plastic:#8d8672', sides=3, ends=False)
    with s.turned(('z', 78, (0, 0, 0)), ('y', 20, (0, 0, 0)), move=(x + 1.3, y - 8, 1)):
        s.box((-1.7, .2, -.45), (1.7, .8, .45), c)
        for q in (-2, 1.1): s.box((q, -.5, -.55), (q + .9, .5, .55), c)


def _month(s: Solid, x, y, z, turn: float) -> None:
    """A desk calendar, a tent of card, open at an August."""
    def leaf(p):
        p.lay(tone('#6e8591'), p.box(0, 0, p.w, 2.6, .1) * .85), text(p, '8', 1.4, -.6, 10, '#8a463c', worn=.05)
        for j in range(5):
            for i in range(7):
                if 3 <= j * 7 + i < 34: p.lay(tone('#8a463c' if i == 0 else '#3b4043'), p.box(1.4 + i * 2, 8.4 + j * 2, 2.5 + i * 2, 9.4 + j * 2, .1) * .75)
        p.lay('#8c7c56', p.patches(.3, 7, 'foxed', edge=.4) * .3)
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.quad([(2, 3.2, .1), (2, 0, -1.2), (-2, 0, -1.2), (-2, 3.2, .1)], 'paper', on=leaf, both=True, detail=2)
        s.quad([(-2, 3.2, .1), (-2, 0, 1.4), (2, 0, 1.4), (2, 3.2, .1)], 'card', both=True)


@makes('crt_monitor')
def crt_monitor(k):
    looks(k, 'crt_monitor', {'': [_crt(0), _crt(1)]})
    k.shape('crt_monitor', [(4, 0, 3, 12, 8, 13)])


def _crt(n: int) -> Solid:
    """A computer's screen, as deep as it is wide, on a foot that turns; its case gone yellow. It stands on something 14 high. The other
    has been knocked round and its glass is in."""
    s = Thing(f'crt_monitor{n}', ground=False)
    case, dark = 'plastic:#aea68d', 'plastic:#8c856f'
    with s.turned(('y', (-6, 27)[n], (8, 0, 9)), ('z', (0, -2)[n], (8, 0, 9))):
        s.cyl('y', (8, 8.8), 3.1, -2, -1.3, case, sides=10, caps=(False, True))
        s.cyl('y', (8, 8.8), 1.8, -1.3, .6, dark, sides=8, caps=(False, False))
        with s.turned(('x', 6, (8, 0, 8.8))):
            z0, z1 = 3.7, 5.3

            def under(p):
                for i in range(4): panel(p, p.w - 4 - i * 2, 1, p.w - 2.8 - i * 2, 2, '#8c856f', .08)
                p.lay('#31402f', p.disc(2.2, 1.6, .5)), p.lay('#5d5a4c', p.box(p.w / 2 - 2.4, .9, p.w / 2 + 2.4, 1.6, .1) * .7)
            s.box((3.8, 0, z0), (12.2, 1.4, z1), case, {'north': under})
            s.box((3.8, 6.9, z0), (12.2, 7.8, z1), case, {'up': dust})
            for x in (3.8, 11.3): s.box((x, 1.4, z0), (x + .9, 6.9, z1), case, skip=('up', 'down'))
            q = [(11.3, 6.9, 4.35), (11.3, 1.4, 4.35), (4.7, 1.4, 4.35), (4.7, 6.9, 4.35)]

            def tube(p):
                screen(p, .2, .2, p.w - .2, p.h - .2, '#27312f')
                p.lift(-(1 - p.box(1.6, 1.6, p.w - 1.6, p.h - 1.6, 2.6)) * .08)
                p.lay('#7f938d', step(np.hypot(p.x - 6, p.y - 5), 5, 1.4) * .2), p.lay(DUST, step(p.y / p.h + (p.cloud(8, 'film', octaves=3) - .5) * .5, .55, 1.1) * .4, .5)
            if n == 0:
                s.quad(q, 'void', on=tube, detail=2)
                s.quad([(12, 7.4, 3.6), (12, 5.7, 3.45), (10.4, 5.7, 3.4), (10.4, 7.4, 3.6)], 'paper', on=lambda p: (p.lay(tone('#b9a457'), .85), [p.lay('#4a463a', p.box(.7, y, p.w - .9, y + .5, .1) * .6) for y in (1.4, 2.8, 4.2)]), both=True, detail=2)
            else:
                _burst(s, q, 3, 'crt')
            grid = lambda p: vent(p, 3, 3, p.w - 3, p.h - 2, 2, 'x', .2)
            s.box((4.1, .2, z1), (11.9, 7.5, 7.6), case, {'up': lambda p: (vent(p, 3, 1, p.w - 3, p.h - 1, 2, 'x', .2), dust(p, much=.4)), 'side': lambda p: vent(p, 1, 3, p.w - 1, 8, 2, 'y', .16)}, skip=('north',), hollow=n == 1)
            box = lambda a, b, u, v, z: [(a, b, z), (u, b, z), (u, v, z), (a, v, z)]
            s.loft([box(4.5, .5, 11.5, 7.1, 7.6), box(5.3, 1, 10.7, 6.1, 11), box(6.1, 1.5, 9.9, 5.2, 13)], case, on=lambda p: p.lift(-p.box(2, 1.6, p.w - 2, p.h - 1.6) * p.every(2, .9, 'y') * .13 if p.h > 5 else 0), top=dark, cap=lambda p: (panel(p, 1.4, 1.6, p.w - 1.4, p.h - 1.6, '#3a3b36', -.1), label(p, 2, 2, 5.6, 4.6, 'white', 'dark', 2)))
            s.shade((5.6, 1.6, 7.6), (10.4, 5.4, 12))
    s.tube([(8.2, 1.4, 12.4), (9.4, .6, 13.8), (10.4, -1.7, 14.4), (12.8, -1.75, 15.8)], .22, 'plastic:#55564f', sides=3, ends=False)
    return s


@makes('swivel_chair')
def swivel_chair(k):
    looks(k, 'swivel_chair', {'': [_swivel(0), _swivel(1)]})
    k.shape('swivel_chair', [(3, 0, 3, 13, 9, 13), (3, 9, 11, 13, 16, 14)])


def _swivel(n: int) -> Solid:
    """An office chair on five castors, turned the way someone got up from it; the other's seat split, taped and split again."""
    s = Thing(f'swivel_chair{n}')
    black, cloth = 'plastic:#3a3e3f', ('felt:#4e6472', 'hide:#4a4640')[n]
    for a in range(5):
        with s.turned(('y', 72 * a + 14, (8, 0, 8))):
            s.prism('x', [(1.9, 8.4), (2.6, 8.4), (2, 13.6), (1.3, 13.6)], 7.45, 8.55, black)
            s.cyl('x', (.68, 13), .68, 7.5, 8.5, 'rubber', sides=6, on=lambda p: None)
    s.cyl('y', (8, 8), 1.1, 1.6, 4.4, black, sides=8, caps=(False, True)), s.cyl('y', (8, 8), .55, 4.4, 6.6, 'chrome', sides=6, caps=(False, False))
    with s.turned(('y', (-24, 33)[n], (8, 0, 8)), ('z', (0, 2.5)[n], (8, 6, 8))):
        s.box((5.6, 6, 5.4), (10.4, 6.8, 11.4), 'iron')
        s.tube([(10.2, 6.4, 7), (12, 6.3, 6.8), (13, 6.3, 6.7)], .22, black, sides=4)

        def seat(p):
            m = p.disc(p.w / 2, p.h * .55, p.w * .3, 6)
            p.lift(m * .07), p.lay('#8b8a7c', m * .16)
            p.lift(-(1 - p.box(1, 1, p.w - 1, p.h - 1, .6)) * .08)
            if n:
                tear = p.draw(lambda d, at: d.polygon([at(p.w * .3, p.h * .3), at(p.w * .52, p.h * .36), at(p.w * .74, p.h * .5), at(p.w * .56, p.h * .56), at(p.w * .36, p.h * .46)], fill=255))
                p.lift(-np.clip(p.shift(tear, .7, .7) - tear, 0, 1) * .14), p.lay(tone('#a89a6e'), tear * .95, .55 + (p.cloud(2, 'foam', octaves=2) - .5) * .5)
                for x, y in ((p.w * .3, p.h * .62), (p.w * .62, p.h * .22)): p.lay('#858779', p.box(x, y, x + 5, y + 1.8, .1) * .8)
            dust(p, much=.24)
        s.prism('y', rounded(3.5, 3.4, 12.5, 12.4, 1.7), 6.8, 8.5, cloth, on=lambda p: (p.lift(-p.box(-1, p.h - 1.1, p.w + 1, p.h, .3) * .1), p.lift(p.box(-1, .8, p.w + 1, 1.4, .2) * .06)), cap=seat)
        s.tube([(8, 6.4, 11), (8, 6.6, 13.6), (8, 8.4, 14.7), (8, 11.5, 14.6)], .5, 'iron')
        with s.turned(('x', 9, (8, 9, 12.6))):
            s.prism('z', rounded(3.9, 9.6, 12.1, 16.3, 1.7), 12.4, 13.7, (black, cloth), cap=lambda p: (p.lift(p.disc(p.w / 2, p.h * .5, p.w * .3, 5) * .05), p.lift(-(1 - p.box(1, 1, p.w - 1, p.h - 1, .6)) * .08), scratch(p, 4, 4, 9, 5, '#8b8a7c', .5, .3)))
    return s


@makes('cubicle_partition')
def cubicle_partition(k):
    """Cloth on a frame, a post each second block; notes pinned to it here and there. More of them go on top."""
    s = Thing('cubicle_partition', along='xy', ground=False)
    cloth = 'felt:#76857f'

    def body(p):
        for x in (0, p.w): p.lift(-p.box(x - .7, 0, x + .7, p.h, .3) * .07)
    s.box((0, 0, 7.4), (16, 16, 8.6), cloth, skip=('west', 'east', 'up', 'down'))
    with s.only(down=False):
        s.box((0, 0, 7.2), (16, 3, 8.8), ALU, {'side': lambda p: (weep(p, (7, 23), 1, (2, 3), colour=GRIME, strength=.3), dent(p, 20, 2, 3, .05))}, skip=('west', 'east'))
        s.quad([(16, 6.6, 7.34), (16, 3, 7.34), (0, 3, 7.34), (0, 6.6, 7.34)], cloth, on=lambda p: (p.lay('#5a5442', step(p.y / p.h + (p.cloud(9, 'damp', octaves=3) - .5) * .8, .5, 1.1) * .45), p.cut(p.y / p.h + (p.cloud(9, 'damp', octaves=3) - .5) * .8 < .34)))
    with s.only(up=False): s.box((0, 15.2, 7), (16, 16, 9), ALU, {'up': lambda p: dust(p, much=.3)}, skip=('west', 'east'))

    def post(x):
        s.box((x, 0, 6.9), (x + 1.2, 16, 9.1), ALU, {'north': lambda p: seam(p, p.w / 2, 0, p.w / 2, p.h, .5, .1), 'south': lambda p: seam(p, p.w / 2, 0, p.w / 2, p.h, .5, .1)}, skip=('up', 'down'))
        with s.only(up=False): s.box((x - .02, 16, 6.88), (x + 1.22, 16.3, 9.12), 'plastic:dark', skip=('down',))
        with s.only(down=False): s.box((x + .1, 0, 4), (x + 1.1, .8, 12), ALU, skip=('down',))
    with s.only(west=False): post(0)
    with s.only(west=True, every=('x', 2)): post(-.6)
    with s.only(east=False): post(14.8)

    def pin(x, y, w, h, z, on, lean=0, mat='paper'):
        a = -1 if z < 8 else 1
        q = [(x - a * w / 2, y, z), (x - a * w / 2 + lean, y - h, z + a * .3), (x + a * w / 2 + lean, y - h, z + a * .12), (x + a * w / 2, y, z)]
        s.quad(q, mat, on=on, both=True, detail=2)
    memo = lambda c: (lambda p: (p.lay(tone(c), .8), [p.lay('#46443a', p.box(1, y, p.w - 1 - (y * 3) % 4, y + .5, .1) * .55) for y in np.arange(1.6, p.h - 1, 1.4)], p.lay('#8a463c', p.disc(p.w / 2, .8, .6))))
    with s.only(up=False, every=('x', 3, 1)):
        pin(6, 13.6, 3.4, 4.4, 7.3, _roster, .15), pin(10.8, 12.8, 1.8, 1.8, 7.3, memo('#b0a35e')), pin(11.4, 10.2, 1.8, 1.8, 7.28, memo('#9aa583'), .2)
    with s.only(up=False, every=('x', 4, 2)): pin(9.4, 13, 3, 3.9, 8.7, memo('#c1bba6'), -.2)
    k.prop('cubicle_partition', s, shape=[(0, 0, 7, 16, 16, 9)])
    k.show('cubicle_partition five', *[('cubicle_partition[facing=north]', x, 0, 0) for x in range(5)])


def _roster(p) -> None:
    """Who comes in when: a table with names struck off."""
    p.lay('#8c7c56', p.patches(.3, 7, 'foxed', edge=.4) * .3), p.lay(tone('#5f7c8a'), p.box(1, 1.2, p.w - 1, 2.8, .1) * .8)
    for y in np.arange(4, p.h - 1, 1.8): p.lay('#5a5a50', p.box(1, y, p.w - 1, y + .35, .1) * .5)
    for x in np.arange(1, p.w, 2.6): p.lay('#5a5a50', p.box(x, 4, x + .35, p.h - 1, .1) * .45)
    for y in (6.2, 9.8, 11.6): p.lay('#8a463c', p.box(1.4, y - .6, p.w * .62, y - .1, .1) * .8)


@makes('photocopier')
def photocopier(k):
    """A copier as high as one's chest: its lid up on the sheet that jammed it, a paper drawer out, the copies in the tray at its side."""
    s = Thing('photocopier')
    case, dark = 'plastic:#aaa593', 'plastic:#5b5e59'
    for x in (1.8, 11.4):
        for z in (3.4, 13.4): castor(s, x, z, 1.4)
    trace = lambda p: (seam(p, 0, p.h - 5.4, p.w, p.h - 5.4, .7, .1), frame(p, 4, 4, p.w - 4, p.h - 9, .7, .08), vent(p, p.w - 12, p.h - 4.4, p.w - 4, p.h - 1, 1.6))

    def well(p):
        p.lay('#15181a', p.box(1.2, 2, p.w - 1.2, 9.4, .2))
    s.box((.8, 1.4, 2.4), (12.8, 10.4, 15), case, {'north': well, 'side': trace})
    size = lambda p: (panel(p, p.w / 2 - 4, p.h - 2.6, p.w / 2 + 4, p.h - .8, '#5b5e59', -.09), patch(p, p.w - 6, 1.6, p.w - 2.6, 3.6, 'cream', 0, .6), p.lay('#4b4d47', p.box(p.w - 5.4, 2.2, p.w - 3.4, 3, .1) * .8))
    _pull(s, 1.2, 12.4, 6, 9.7, 2.4, 3.4, case, size, fill=(1.6, 'paper', None), inner='plastic:#7f7c6d')
    _pull(s, 1.2, 12.4, 1.8, 5.6, 2.4, 0, case, size)
    s.box((1, 10.4, 2.7), (12.6, 11.4, 14.8), dark, skip=('up', 'down'))
    s.box((.6, 11.4, 2.4), (13, 13.4, 15.2), case, {'up': lambda p: (panel(p, 2, 3.4, p.w - 2, p.h - 3, '#46504f', -.1), p.lay('#a9b9b4', step(np.abs(p.x - p.y * .7 - 2), 2.6, 1.8) * p.box(2.4, 3.8, p.w - 2.4, p.h - 3.4) * .3), dust(p, (5, 7, 17, 22), much=.3)), 'south': lambda p: vent(p, 3, 1, p.w - 3, p.h - 1, 1.5)})

    def keys(p):                                                        # digits, a green start, a dead display
        panel(p, 2, 1.2, 9, 4.4, '#33403a', -.1), p.lay('#4f6b5a', p.box(2.6, 1.8, 6.4, 2.6, .1) * .5)
        for i in range(12): p.lay(tone('#d0ccb8'), p.box(12 + i % 3 * 1.9, 1 + i // 3 * 1.05, 13.3 + i % 3 * 1.9, 1.7 + i // 3 * 1.05, .1))
        p.lay(tone('#5f8a62'), p.disc(p.w - 3, 2.6, 1.3)), p.lay(tone('#a0584a'), p.disc(p.w - 6, 3.2, .8))
        p.lift(-p.box(0, 0, p.w, .5, .1) * .1)
    s.prism('x', [(11.6, .5), (12.2, .5), (13.4, 2.4), (11.4, 2.4)], .6, 13, (dark, case))
    s.quad([(12.9, 13.46, 2.35), (12.9, 12.26, .45), (.7, 12.26, .45), (.7, 13.46, 2.35)], case, on=keys, detail=1.5)
    sheet(s, 6.4, 13.4, 8.6, 6, (5, 7), 1)
    with s.turned(('x', 41, (0, 13.4, 14.6))):
        s.box((1, 13.4, 3), (12.6, 14.5, 14.6), {'down': 'plastic:#b9b5a5', 'all': case}, {'down': lambda p: (panel(p, 1.6, 1.6, p.w - 1.6, p.h - 1.6, '#c6c3b4', .06), p.lay('#7d7660', p.patches(.2, 9, 'stain', edge=.3) * .3)), 'up': lambda p: (dust(p, much=.5), seam(p, 2, p.h * .7, p.w - 2, p.h * .7, .6, .07))})
    for x in (2.4, 10): s.box((x, 13.4, 14.2), (x + 1.2, 14.6, 15.4), dark, skip=('down',))
    # the tray the copies come out on
    s.box((12.8, 8.4, 4), (13, 10.2, 13), 'void', only=('east',), hollow=True)
    with s.turned(('z', 14, (12.8, 7.6, 0))):
        s.box((12.8, 7.6, 4), (17, 8, 13), dark, {'up': lambda p: ribs(p, 4, 1.2, 'y')})
        for i, a in enumerate((3, -6)):
            with s.turned(('y', a, (14.8, 0, 8.5))): s.box((13, 8.05 + i * .25, 5.4 - i * .4), (16.8, 8.3 + i * .25, 11.2 - i * .4), {'up': 'paper', 'all': 'pages'}, {'up': lambda p: [p.lay('#44443e', p.box(1, y, p.w - 2, y + .5, .1) * .4) for y in np.arange(2, p.h - 2, 1.4)]}, skip=('down',))
    s.tube([(4, 3, 15), (3.4, 1, 15.7), (2, .3, 15.8), (.2, .25, 15.9)], .25, 'rubber', sides=3, ends=False)
    k.prop('photocopier', s, shape=[(1, 0, 2, 13, 14, 16), (13, 7, 4, 16, 10, 13)])


# --- Stores ----------------------------------------------------------------------------------------------------------


def _file_box(s: Solid, x, y, z, turn: float = 0, lid: float | None = 0, c: str = '#a08a62', seed: int = 0, crushed: bool = False, tip: float = 0) -> None:
    """A box files are kept in: a hole to lift it by, a label; its lid on, turned askew by so many degrees, or (None) gone."""
    w, h, d = 3.2, 5, 4.2

    def end(p):
        p.lay('#1b1814', np.maximum.reduce([p.box(p.w / 2 - 2, 3.6, p.w / 2 + 2, 5.4, .2), p.disc(p.w / 2 - 2, 4.5, .9), p.disc(p.w / 2 + 2, 4.5, .9)]))
        r = p.rng('label', seed)
        p.lay(tone('cream'), p.box(2.4, 6.6, p.w - 2.4, p.h - .8, .1) * .92, .62), p.lay(tone(('#6e8591', '#8a5a4c', '#66785f')[seed % 3]), p.box(2.4, 6.6, p.w - 2.4, 7.4, .1) * .85)
        for q in (8.1, 9): p.lay('#3f403c', p.box(3.2, q, 3.2 + (p.w - 6.4) * (.5 + .5 * r.random()), q + .45, .1) * .6)
        if crushed: dent(p, p.w * .3, p.h * .4, 5, .13)
    side = lambda p: (dent(p, p.w * .5, p.h * .5, 7, .1) if crushed else None)
    with s.turned(('z', tip, (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-w, 0, -d), (w, h, d), f'board:{c}', {'north': end, 'south': end, 'side': side, 'up': lambda p: (p.lay('#17150f', p.box(.8, .8, p.w - .8, p.h - .8, .1)), _inside(p)) if lid is None else None}, skip=('down',), loose=True)
        if lid is not None:
            with s.turned(('y', lid, (0, 0, 0)), ('x', lid * .4, (0, h, 0))):
                s.box((-w - .22, h - 1.25, -d - .22), (w + .22, h + .2, d + .22), f'board:{c}', {'up': lambda p: dust(p, much=.4)}, skip=('down',), loose=True)
        else:
            for q, a, m in ((-2.6, 14, '#7a8d6a'), (-.6, 4, '#b5ab8a'), (.5, -5, '#6d8290'), (2.4, -11, '#b5ab8a')):
                with s.turned(('x', a, (0, h - 1, q))): s.quad([(2.7, h + 1.1, q), (2.7, h - .8, q), (-2.7, h - .8, q), (-2.7, h + 1.1, q)], f'board:{m}', on=lambda p: p.cut(p.box(p.w * .45, -1, p.w + 1, .9, .1)), both=True)


def _inside(p) -> None:
    p.lay(tone('cream'), p.box(1.4, 1.4, p.w - 1.4, p.h - 1.4, .1) * (1 - p.every(1.5, .7, 'y')) * .7, .4)


@makes('paper_box_stack')
def paper_box_stack(k):
    looks(k, 'paper_box_stack', {'': [_paper_boxes(0), _paper_boxes(1)]})
    k.shape('paper_box_stack', [(1, 0, 4, 15, 11, 14), (2, 11, 5, 14, 15, 14)])


def _paper_boxes(n: int) -> Solid:
    """Files nobody will look up again."""
    s = Thing(f'paper_box_stack{n}')
    kraft, white, blue = '#9b845c', '#b3ab93', '#8f9a94'
    if n == 0:
        _file_box(s, 4.4, 0, 9.4, 2, 0, kraft, 1), _file_box(s, 11.5, 0, 9, -3, 0, white, 2)
        _file_box(s, 4.2, 5.25, 9, -4, 0, white, 3), _file_box(s, 11.4, 5.25, 9.3, 5, 9, kraft, 4)
        _file_box(s, 5.6, 10.5, 9, 14, None, kraft, 5)
    else:
        _file_box(s, 4.3, 0, 9.2, -5, 0, kraft, 6, crushed=True), _file_box(s, 11.6, 0, 9.4, 2, 0, kraft, 7)
        _file_box(s, 11.2, 5.25, 9.2, 92, 0, white, 8), _file_box(s, 11.6, 10.5, 9.4, -6, None, blue, 9, tip=0)
        with s.turned(('y', 14, (4, 0, 9)), ('z', -3, (4, 5, 9))): pile(s, 3.8, 5.2, 8.6, 2.4, (3.6, 5), 0)
        sheet(s, 5.6, 0, 2.6, 25), sheet(s, 2.6, .1, 3.4, -40, kind=1), sheet(s, 9.4, .05, 2.8, 80, kind=2)
    return s


def _angle_holes(p) -> None:
    p.lay('#1d2122', p.box(p.w / 2 - .7, -1, p.w / 2 + .7, p.h + 1, .1) * p.every(8, 2.6, 'y', 4, .1) * .85)


@makes('steel_bookshelf')
def steel_bookshelf(k):
    looks(k, 'steel_bookshelf', {'condition=stocked': [_steel_shelf(n) for n in range(3)], 'condition=empty': [_steel_shelf(n) for n in range(3, 6)]})
    k.shape('steel_bookshelf', [(0, 0, 8, 16, 16, 16)])
    k.show('steel_bookshelf five', *[(f'steel_bookshelf[facing=north,condition={"stocked" if x % 3 else "empty"}]', x, y, 0) for x in range(5) for y in range(2)])


def _steel_shelf(n: int) -> Solid:
    """Shelves of slotted angle, a bay to a block, two boards high; more of them go on top."""
    s = Thing('steel_bookshelf', along='xy', dirt=.9)
    grey, leg = 'office:#7d857c', 'office:#6d766e'
    shadows = {3: (((4, 2, 12, 13), (22, 4, 29, 13)), ((3, 3, 15, 12),)), 4: (((6, 3, 24, 13),), ((4, 2, 9, 12), (20, 2, 29, 12))), 5: (((3, 2, 9, 12), (12, 2, 18, 12)), ((8, 2, 26, 13),))}.get(n, ((), ()))
    for y, sh in ((1.2, shadows[0]), (9.2, shadows[1])):
        run(s, (0, y, 8.5), (16, y + .5, 15.7), grey, {'up': lambda p, sh=sh: dust(p, *sh)}, end=.2)
        run(s, (0, y - .5, 8.2), (16, y + .75, 8.5), grey, end=.2)
    with s.only(up=False):
        run(s, (0, 15.3, 8.5), (16, 15.8, 15.7), grey, {'up': dust}, end=.2)
        run(s, (0, 14.8, 8.2), (16, 16, 8.5), grey, end=.2)

    def posts(x):
        for z in (8, 15): s.box((x, 0, z), (x + .9, 16, z + .9), leg, {'north': _angle_holes, 'west' if x < 8 else 'east': _angle_holes}, skip=('up', 'down'), detail=2)
        with s.only(down=False):
            for z in (7.8, 14.8): s.box((.08 if x < 8 else 14.9, 0, z), (1.1 if x < 8 else 15.92, .4, z + 1.2), 'iron', skip=('down',))
    posts(0)
    with s.only(east=False): posts(15.1)
    with s.only(every=('x', 2)):
        for a, b in ((1, 15), (15, 1)): s.quad([(b, 15.6, 15.96 - (a > 8) * .12), (b, 14.6, 15.96 - (a > 8) * .12), (a, .6, 15.96 - (a > 8) * .12), (a, 1.6, 15.96 - (a > 8) * .12)], leg, both=True)
    low, up = 1.7, 9.7
    if n == 0:
        books(s, 6.6, 15, up, 9, 14.8, 31, lean=11), books(s, 1.2, 9.2, low, 9, 14.8, 32), pile(s, 12.6, low, 11.8, 2.6, (4, 5), 6), pile(s, 3.6, up, 11.8, 1.3, (3.6, 5), -8)
    if n == 1:
        books(s, 1.2, 8.6, up, 9.2, 14.6, 41, 'book', lean=16), books(s, 5, 15, low, 9, 14.8, 42, lean=9)
        _file_box_small(s, 12.2, up, 11.8, 6)
    if n == 2:
        books(s, 1.2, 15, up, 9, 14.8, 51), books(s, 9, 15, low, 9.2, 14.4, 52, 'book')
        _file_box_small(s, 4.4, low, 12, -9), books(s, 7.2, 9, low, 9.2, 14.4, 54, 'book', lean=20)
    if n == 3:
        books(s, 11, 15, up, 9, 14.8, 61, lean=24)
        with s.turned(('y', 24, (0, 0, 0)), move=(5, low, 11.6)): s.box((-2.4, 0, -1.8), (2.4, 1.2, 1.8), {'south': 'pages', 'west': 'pages', 'all': 'office:#5f7480'}, loose=True)
    if n == 4:
        sheet(s, 11, low, 11.4, 40), sheet(s, 5, up, 11.6, -15, kind=1)
        with s.turned(('z', 90, (0, 0, 0)), ('y', -12, (0, 0, 0)), move=(8.4, low, 11.8)): mug(s, 0, .4, -2, '#8a5a4c', turn=30)
    if n == 5:
        with s.turned(('y', -10, (0, 0, 0)), move=(11.8, low, 12)): _file_box_small(s, 0, 0, 0, 0, open_=True)
        books(s, 1.2, 3.4, up, 9.2, 14.4, 63, 'book', lean=30)
    return s


def _file_box_small(s: Solid, x, y, z, turn: float, open_: bool = False) -> None:
    """A carton of odds and ends for a shelf."""
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-2.4, 0, -2.6), (2.4, 3.6, 2.6), 'board:#9b845c', {'north': lambda p: (p.lay('#1b1814', p.box(p.w / 2 - 1.6, 1.8, p.w / 2 + 1.6, 2.8, .2) * .9), p.lay(tone('cream'), p.box(1.4, 3.8, p.w - 1.4, p.h - .8, .1) * .85, .6), p.lay('#3f403c', p.box(2, 4.6, p.w - 2.6, 5.1, .1) * .6)),
            'up': (lambda p: p.lay('#17150f', p.box(.7, .7, p.w - .7, p.h - .7, .1))) if open_ else (lambda p: (p.lift(-p.box(p.w / 2 - .3, 0, p.w / 2 + .3, p.h, .2) * .15), dust(p, much=.35)))}, skip=('down',), loose=True)


@makes('cctv_console')
def cctv_console(k):
    looks(k, 'cctv_console', {'': [_console(0), _console(1)]})
    k.shape('cctv_console', [(0, 0, 5, 16, 10, 16), (0, 9, 1, 16, 10, 5), (0, 10, 8, 16, 16, 16)])


def _console(n: int) -> Solid:
    """Where somebody watched the cameras: four small screens over a slope of keys; one has been pulled out, one is cracked. At the other
    desk they are all there, one hanging forward out of its frame, the book of the night watch by the telephone."""
    s = Thing(f'cctv_console{n}')
    shell, dark, trim = 'office:#59625f', 'plastic:#33393a', 'office:#7f867e'

    def doors(p):
        frame(p, 2, 2, p.w * .56, p.h - 1.4, .8, .12), vent(p, 4, p.h - 6.6, p.w * .5, p.h - 3, 1.7), panel(p, p.w * .5, 5.6, p.w * .5 + 1.4, 8, '#8e938b', .12)
        p.lay('#131617', p.box(p.w * .6, 2, p.w - 1.6, p.h - 1.4, .1))
    s.box((.8, 0, 5.8), (15.2, .8, 15), 'iron', skip=('up',))
    s.box((.4, .8, 5.2), (15.6, 8.8, 15.4), shell, {'north': doors, 'south': lambda p: (vent(p, 4, 4, p.w - 4, 9, 1.8), bolts(p, 1.8)), 'side': lambda p: (vent(p, 4, 9, p.w - 4, 13, 1.8), seam(p, 0, 1.6, p.w, 1.6))})
    s.box((1, 8.8, 8.9), (15, 12.6, 14.6), shell, {'south': lambda p: vent(p, 3, 1.4, p.w - 3, p.h - 1.4, 1.8)}, skip=('down',))
    for i, y in enumerate((1.6, 3.8, 6)):                               # the recorders in the open bay
        with s.turned(('y', (3, 0, -7)[i], (3.6, 0, 9))): s.box((1.2, y, 4.7 - .4 * (i == 2)), (6, y + 1.8, 6), 'plastic:#4b5150', {'north': lambda p, i=i: (p.lay('#121516', p.box(1, .8, p.w * .62, 1.9, .1)), p.lay('#5d8a8a' if i else '#26302f', p.box(p.w * .68, .8, p.w - 1, 1.7, .1) * .6), [p.lay(tone('grey'), p.box(1.4 + q * 1.4, 2.5, 2.2 + q * 1.4, 3, .1)) for q in range(5)])}, skip=('south',))
    # the desk
    s.prism('x', [(8.6, 1.6), (9.4, 1), (11.3, 8.4), (8.6, 8.4)], .2, 15.8, (shell, shell))

    def slope(p):
        panel(p, 1, 1, p.w - 1, p.h - 1.4, '#3a4142', -.07)
        for b, (x0, n, m, c) in enumerate(((2.6, 6, 3, '#b9b49f'), (13.5, 3, 4, '#8f9c94'), (24, 2, 3, '#a98a4e'))):
            for i in range(n):
                for j in range(m): p.lay(tone('#8f4a3c' if (b, i, j) == (2, 1, 0) else c), p.box(x0 + i * 1.7, 3 + j * 1.8, x0 + i * 1.7 + 1.1, 4.1 + j * 1.8, .1), .5)
        dust(p, much=.34), p.lay('#7d745a', p.disc(21, 11, 2.2, .3) * .5 - p.disc(21, 11, 1.7, .3) * .5)
    s.quad([(15.7, 11.36, 8.36), (15.7, 9.46, .98), (.3, 9.46, .98), (.3, 11.36, 8.36)], shell, on=slope, detail=1.5)
    with s.turned(('x', -14.4, (0, 0, 0)), move=(3.4, 10, 3)):
        s.cyl('y', (0, 0), .8, -.2, .3, dark, sides=8, caps=(False, True)), s.cyl('y', (0, 0), .2, .3, 1.7, 'chrome', sides=5, caps=(False, False)), s.cyl('y', (0, 0), .45, 1.6, 2.4, dark, sides=6)
    if n == 0: mug(s, 13.8, 9.7, 2.8, '#8f8a78', .7, 1.4, 20)
    else:
        with s.turned(('x', -14.4, (0, 0, 0)), move=(11.4, 10.08, 3.4)):
            with s.turned(('y', -14, (0, 0, 0))):
                s.box((-1.9, .04, -2.4), (1.9, .3, 2.4), 'board:#4f5a55', skip=('down',))
                s.quad([(-1.6, .36, -2), (-1.6, .36, 2.2), (1.7, .36, 2.2), (1.7, .36, -2)], 'paper', on=lambda p: ([p.lay('#5a5d58', p.box(1, y, p.w - 1, y + .5, .1) * .45) for y in np.arange(3, p.h - 1, 1.9)], p.lay('#5a5d58', p.box(p.w * .34, 2, p.w * .34 + .5, p.h - 1, .1) * .4), [p.lay('#34506a', p.box(p.w * .42, y - 1.3, p.w * (.6 + .3 * ((y * 7) % 1)), y - .5, .1) * .7) for y in np.arange(4.9, p.h * .62, 1.9)]), detail=2)
                s.cyl('x', (.55, -.6), .14, -.4, 2.2, 'plastic:#2f3a44', sides=4)
    # the bank of screens
    with s.turned(('x', 9, (0, 11, 8.2))):
        s.box((.6, 11, 8.6), (15.4, 20, 14.8), shell, {'up': dust, 'north': lambda p: p.lift(-p.box(1, 1, p.w - 1, p.h - 1) * .1), 'south': lambda p: (vent(p, 3, 3, p.w - 3, 8, 1.8), bolts(p, 1.6)), 'side': lambda p: (vent(p, 2, 5, p.w - 2, 11, 1.8), seam(p, 0, p.h / 2, p.w, p.h / 2))}, skip=('down',))
        for x in (.12, 15.18): s.box((x, 10.8, 7.9), (x + .7, 20.3, 15), trim, skip=('down',))
        s.box((.9, 19.8, 7.9), (15.1, 20.3, 8.7), trim), s.box((.9, 15.2, 8.1), (15.1, 15.7, 8.6), trim, skip=('south',)), s.box((7.75, 11, 8.1), (8.25, 19.8, 8.6), trim, skip=('south',))
        for i, (x, y) in enumerate(((8.4, 15.8), (1, 15.8), (8.4, 11.2), (1, 11.2))):
            x1, y1 = x + 6.6, y + 3.9
            if i == 2 and n == 0:                                       # the hole where one was, its cable hanging out
                s.quad([(x1, y1, 8.55), (x1, y, 8.55), (x, y, 8.55), (x, y1, 8.55)], 'void', on=lambda p: p.lift(p.cloud(6, 'in', octaves=2) * .05), detail=1)
                s.tube([(x + 3, y + 2.6, 8.4), (x + 2.6, y + 2.2, 7.4), (x + 2.2, y + .2, 6.8), (x + 3, y - .1, 5.6)], .17, 'rubber', sides=3, ends=False)
                continue

            def glass(p, i=i):
                panel(p, 0, 0, p.w, p.h, '#4a4f4c', 0), screen(p, 1.8, 1.4, p.w - 1.8, p.h - 2.6, '#232c2b'), p.lay('#83968f', step(np.hypot(p.x - 5, (p.y - 4) * 1.3), 4, 1) * .25)
                p.lay('#8a8b7c', p.box(p.w / 2 - 3, p.h - 2, p.w / 2 + 3, p.h - 1, .1) * .7), p.lay(DUST, step(p.y / p.h + (p.cloud(8, 'film', octaves=3) - .5) * .6, .6, 1.2) * .4, .5)
                if i == (1, 2)[n]:
                    for a, b in ((14, 1.6), (24, 5), (19, 12), (8, 11), (4, 3)): scratch(p, 13, 6.4, a, b, '#a3b3ab', .5, .6)
                    p.lay('#0c0f10', p.disc(13, 6.4, 1.2))
            out = n and i == 1                                          # hangs by its lower screws
            with s.turned(*([('x', -13, (0, y, 8)), ('z', -2, (x, y, 0))] if out else [])): s.box((x, y, 7.7), (x1, y1, 8.6 - .3 * bool(out)), dark, {'north': glass}, skip=() if out else ('south',), detail=2)
            if out: s.quad([(x1, y1, 8.55), (x1, y, 8.55), (x, y, 8.55), (x, y1, 8.55)], 'void')
    return s


@makes('pallet_rack')
def pallet_rack(k):
    looks(k, 'pallet_rack', {'condition=loaded': [_racking(n) for n in range(3)], 'condition=empty': [_racking(3), _racking(4)]})
    k.shape('pallet_rack', {'': [(0, 0, 1, 16, 16, 15)], 'condition=empty': [(0, 13, 1, 16, 16, 15), (0, 0, 1, 1, 13, 2), (0, 0, 14, 1, 13, 15), (15, 0, 1, 16, 13, 2), (15, 0, 14, 16, 13, 15)]})
    k.show('pallet_rack five', *[(f'pallet_rack[facing=north,condition={"loaded" if (x + y) % 3 else "empty"}]', x, y, 0) for x in range(5) for y in range(3)])


def _pallet(s: Solid, x0=1.9, x1=14.1, z0=2, z1=14) -> None:
    w = 'timber:#86735a'
    for z in (z0, (z0 + z1) / 2 - .8, z1 - 1.6): s.box((x0, .2, z), (x1, 1.2, z + 1.6), w, skip=('down',))
    n = 4
    for i in range(n):
        x = x0 + (x1 - x0 - 2.2) * i / (n - 1)
        s.box((x, 1.2, z0 - .1), (x + 2.2, 1.7, z1 + .1), w, skip=('down',))


def _racking(n: int) -> Solid:
    """Heavy racking: blue uprights every third block and at both ends, orange beams under boards that carry what stands in the block
    above. Loaded with cartons in film, sacks, or drums."""
    s = Thing('pallet_rack', along='xy', dirt=.9)
    beam, post = 'office:#94674a', 'office:#51636f'
    plate = lambda p: (p.lift(-p.box(-1, p.h * .4, p.w + 1, p.h * .6, .3) * .07), weep(p, (9, 26), p.h * .6, (1, 3), strength=.4))
    run(s, (0, 13, 1.1), (16, 15.3, 1.9), beam, {'north': plate}, end=.2), run(s, (0, 13, 14.1), (16, 15.3, 14.9), beam, {'south': plate}, end=.2)
    for i, z in enumerate((1.5, 4.9, 8.3, 11.8)):
        if n == 4 and i == 2: continue                                  # a board has gone
        run(s, (0, 15.3, z), (16, 15.9, z + 2.7), 'boards:#8d7a5d', {'up': lambda p: dust(p, much=.4)}, end=.2)
    with s.only(every=('x', 2)): s.quad([(9.6, 14.9, 1.05), (9.6, 13.5, 1.05), (6.4, 13.5, 1.05), (6.4, 14.9, 1.05)], 'plastic:#b9a45e', on=lambda p: [p.lay('#33342f', p.box(1, y, p.w - 1 - y % 3, y + .8, .1) * .8) for y in (.8, 2.2)], detail=2)

    def upright(x):
        for z in (.7, 13.7):
            s.box((x, 0, z), (x + 1.5, 16, z + 1.6), post, {'north': _angle_holes, 'south': _angle_holes}, skip=('up', 'down'), detail=1.5)
            with s.only(down=False):
                s.box((x - .3, 0, z - .3), (x + 1.8, .4, z + 1.9), 'iron', skip=('down',))
        with s.only(down=False): s.box((x - .25, .4, .3), (x + 1.75, 5, .75), 'office:#b0913f', {'north': lambda p: (dent(p, 2, 5, 2.4, .1), stripes(p, 0, 0, p.w, p.h, 'yellow', 'black', 5, worn=.4))}, skip=('south', 'down'))
        for a, b in (((2, 1.4), (13.8, 7.4)), ((13.8, 8), (2, 14))): s.tube([(x + .75, a[1], a[0]), (x + .75, b[1], b[0])], .32, post, ends=False)
    with s.only(west=False): upright(.02)
    with s.only(west=True, every=('x', 3)): upright(-.75)
    with s.only(east=False): upright(14.48)
    if n < 3: _pallet(s)
    if n == 0: _cartoned(s)
    if n == 1: _sacks(s)
    if n == 2:
        for i, (x, z, c) in enumerate(((5, 5.1, '#53666f'), (11, 5.2, '#53666f'), (5.1, 11, '#6f5a48'), (11, 10.9, '#53666f'))): _drum(s, x, 1.7, z, c, i)
    if n == 3:
        _pallet(s, 2.6, 14.2, 2.6, 13.6), tin(s, (11, 1.7, 5), '#8d9a94', .9, 2.2)
    if n == 4: s.quad([(4, .1, 3), (3, .1, 9), (9, .1, 10), (10.4, .1, 3.6)], 'board:#9b845c', on=lambda p: (seam(p, 0, p.h * .4, p.w, p.h * .4), weep(p, (4, 9), 0, (4, 9), colour=GRIME)), both=True)
    return s


def _sacks(s: Thing) -> None:
    """Sacks of fertiliser, two across and three high, the way they were stacked; three have been taken."""
    for x0, x1, y, z, seed, t, tilt in ((2.1, 13.9, 1.7, 5, 0, 1.5, 0), (2.3, 14, 1.7, 10.9, 1, -2, 0), (2.5, 13.8, 4.15, 5.3, 2, -3, 0), (2, 13.7, 4.15, 11, 3, 2.5, 0), (3, 14.2, 6.6, 8.6, 5, -9, 1.5)):
        _sack(s, x0, x1, y, z, seed, turn=t, tilt=tilt)
    s.shade((3.4, 1.9, 3.4), (12.6, 5.6, 12.6))


def _cartoned(s: Solid) -> None:
    """Cartons in rows on a pallet, stretch film round them, torn open at one corner; the top layer already half gone."""
    def stack(rows, cols, seed):
        def fn(p):
            for i in range(cols):
                for j in range(rows):
                    x, y = p.w * i / cols, p.h * j / rows
                    r = p.rng('c', seed, i, j)
                    p.lift(p.box(x, y, x + p.w / cols, y + p.h / rows, .1) * (r.random() - .5) * .06)
                    a, b = x + 2, y + p.h / rows * .5
                    p.lay('#4c4436', p.box(a, b, a + p.w / cols * .4, b + 1, .1) * .6), p.lay('#4c4436', p.box(a, b + 1.8, a + p.w / cols * .28, b + 2.4, .1) * .5)
                    p.lay('#b3a57f', p.box(x + p.w / cols / 2 - 1, y, x + p.w / cols / 2 + 1, y + 2.4, .1) * .6)
            for i in range(1, cols): p.lift(-p.box(p.w * i / cols - .4, 0, p.w * i / cols + .4, p.h, .1) * .2)
            for j in range(1, rows): p.lift(-p.box(0, p.h * j / rows - .4, p.w, p.h * j / rows + .4, .1) * .2)
            f = p.cloud(5, 'film', seed, octaves=3, stretch=.25)        # film: level streaks of light
            m = step(p.cloud(16, 'torn', seed, octaves=3) + p.x / p.w * .3, .42, .48)
            p.lay('#c3cbc4', m * (.13 + step(f, .62, .72) * .3))
        return fn
    top = lambda p: ([p.lift(-p.box(p.w * i / 2 - .4, 0, p.w * i / 2 + .4, p.h, .1) * .2) for i in (1,)], p.lift(-p.box(0, p.h / 2 - .4, p.w, p.h / 2 + .4, .1) * .2), dust(p, much=.4))
    s.box((2.3, 1.7, 2.5), (13.7, 8.9, 13.5), 'board:#9b845c', {'side': stack(2, 2, 1), 'up': top}, skip=('down',))
    s.box((2.4, 8.9, 2.7), (8, 12.4, 13.3), 'board:#9b845c', {'side': stack(1, 2, 2), 'up': top, 'north': stack(1, 1, 3), 'south': stack(1, 1, 3)}, skip=('down',))
    with s.turned(('y', 12, (11, 0, 9))): s.box((8.6, 8.9, 7.6), (13.6, 12.2, 12.6), 'board:#9b845c', {'side': stack(1, 1, 4)}, skip=('down',), loose=True)
    s.quad([(12.9, 9, 2.4), (13.4, 3.6, 1.7), (9.9, 4.6, 1.5), (9, 9, 2.35)], 'plastic:#8d9489', on=lambda p: (p.lift((p.cloud(3, 'crease', octaves=2) - .5) * .25), p.cut(p.y > p.h * .7 + np.sin(p.x * .9) * 2)), both=True)


def _sack(s: Thing, x0, x1, y, z, seed: int, ink: str = '#5b7480', words: str = '肥料', turn: float = 0, tilt: float = 0) -> None:
    """A full paper sack lying across: round and slack, drawn flat to a sewn seam at either end."""
    h, d, c, mid = 2.6, 5.7, ('#a39b83', '#9b927a')[seed % 2], (x0 + x1) / 2
    wide = (x1 - x0) / 2
    swell = lambda x: np.sqrt(np.clip(1 - np.maximum(0, (np.abs(x) - wide + 2.3) / 2.3) ** 2, .015, 1))
    body = lambda x, y, z: (np.abs(y - h * .46) / (h * .54 * swell(x))) ** 2.6 + (np.abs(z) / (d / 2 * (.9 + .1 * swell(x)))) ** 5

    def ring_(x):
        k = float(swell(x))
        e = d / 2 * (.9 + .1 * k)
        return [(x, h * .46 + v * h * .54 * k, w * e) for v, w in ((-1, -.78), (.1, -1), (1, -.6), (1, .6), (.1, 1), (-1, .78))]

    def on(p):
        cloth(p, c, 70 + seed, .06, .1)
        a, b = np.abs(p.wx), p.wz
        p.lay(tone(ink), step(np.abs(a - 2.9), .55, .45) * (p.wy > .5) * .6), p.lay(tone(ink), step(np.abs(a - 2.05), .16, .06) * (p.wy > .5) * .5)
        if p.wy.min() > h * .94 and p.w > 24:                           # what is in it, to be read from the front
            p.lab = p.lab[::-1, ::-1].copy()
            text(p, words, p.w / 2, p.h / 2 - 4.6, 9.2, ink, anchor='middle', worn=.2, gap=1, strength=.85)
            p.lab = p.lab[::-1, ::-1].copy()
        p.lift(-step(a, wide - 1.4, wide - .3) * step(np.sin(b * 5 + np.sin(a * 2)), .1, .6) * .07)       # gathers by the seam
    rings = [ring_(x) for x in (-wide + .1, -wide + 1.1, wide - 1.1, wide - .1)]
    for r in (0, -1): rings[r] = [(x, h * .46, w) for x, _, w in rings[r]]
    with s.turned(('z', tilt, (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(mid, y, z)):
        with s.smooth(body):
            for r0, r1 in zip(rings, rings[1:]):
                for i in range(5): s.skin(r0[i + 1], r1[i + 1], r1[i], r0[i], f'board:{c}', on, detail=2 if i == 2 else 1)
        for q in (-1, 1):
            a, b = q * (wide - .2), q * (wide + .5)
            s.quad([(a, h * .47, -2.6), (a, h * .47, 2.6), (b, h * .34, 2.5), (b, h * .34, -2.5)], f'board:{c}', on=lambda p: (p.lay('#5f5846', p.every(1.6, .8, 'y') * p.box(p.w * .4, 0, p.w * .4 + .8, p.h, .1) * .7)), both=True, detail=2)


def _drum(s: Solid, x, y, z, c: str, seed: int = 0) -> None:
    def side(p):
        for q in (p.h * .33, p.h * .67): p.lift(p.box(-1, q - .7, p.around + 1, q, .2) * .1), p.lift(-p.box(-1, q, p.around + 1, q + .7, .2) * .1)
        if int(p.left / p.w) == (seed * 3 + 1) % 8: weep(p, (p.left + p.w * .5,), 0, (6, 14), (1, 2.4), strength=.55)
        p.lay(BROWNED, step(p.y / p.h + (p.cloud(5, 'foot', octaves=3) - .5) * .4, .9, 1.02) * .7, .4)
    lid = lambda p: (p.lift(-(p.disc(p.w / 2, p.h / 2, p.w * .45) - p.disc(p.w / 2, p.h / 2, p.w * .4)) * .16), p.lay('#2a2c2b', p.disc(p.w * .5, p.h * .24, 1.1)), p.lay(BROWNED, p.disc(p.w / 2, p.h / 2, p.w * .4) * p.patches(.35, 6, 'pool', edge=.2) * .7, .5))
    s.cyl('y', (x, z), 2.8, y, y + 8.6, f'paint:{c}', sides=8, on=side, cap=lid, caps=(False, True))


@makes('crate_stack')
def crate_stack(k):
    looks(k, 'crate_stack', {'': [_crates(n) for n in range(3)]}, facing=False)
    k.show('crate_stack heap', *[('crate_stack', x, y, z) for x in range(4) for y in range(3) for z in range(2) if y < 3 - z and x + y < 5])


def _crates(n: int) -> Solid:
    """A block full of wooden crates: one, two flat ones, or a flat one under two small. Laths stand out from their boards."""
    s = Thing(f'crate_stack{n}', wear=1.1)
    a, b, c = '#8f7855', '#7c6a4f', '#94866a'
    if n == 0: _crate(s, (0, 0, 0), (16, 16, 16), a, 'cross')
    if n == 1: _crate(s, (0, 0, 0), (16, 8.4, 16), b, 'long'), _crate(s, (0, 8.4, 0), (16, 16, 16), c, 'mark')
    if n == 2: _crate(s, (0, 0, 0), (16, 7.6, 16), c, 'long'), _crate(s, (0, 7.6, 0), (8.2, 16, 16), a, 'band'), _crate(s, (8.2, 7.6, 0), (16, 16, 16), b, 'plain')
    return s


def _crate(s: Solid, lo, hi, c: str, kind: str) -> None:
    boards, lath = f'boards:{c}', f'veneer:{c}'
    (x0, y0, z0), (x1, y1, z1) = lo, hi

    def mark(p):                                                        # stencils, by hand and a brush: this way up, breaks easily; numbers
        ink, m, y = Tone('#26251f', '#33322a', '#4a483c'), p.w / 2, p.h / 2
        worn = 1 - step(p.cloud(5, 'brush', kind, octaves=3), .68, .8) * .55
        put = lambda mask, much=.8: p.lay(ink, np.clip(mask, 0, 1) * worn * much, .5)
        if kind == 'mark':
            for x in (m - 17.5, m - 4): put(np.maximum(p.box(x - 1.9, y - .5, x + 1.9, y + 5.6, .1), p.draw(lambda d, at, x=x: d.polygon([at(x - 6, y - .4), at(x, y - 7), at(x + 6, y - .4)], fill=255))))
            put(p.box(m - 23, y + 6.8, m + 1.5, y + 8.6, .1))
            x = m + 15                                                  # a glass on its stem
            put(np.maximum.reduce([p.draw(lambda d, at: d.polygon([at(x - 5, y - 7), at(x + 5, y - 7), at(x + 4.6, y - 1), at(x + 1.2, y + 2.2), at(x - 1.2, y + 2.2), at(x - 4.6, y - 1)], fill=255)), p.box(x - 1, y + 1, x + 1, y + 7, .1), p.box(x - 4.4, y + 6.8, x + 4.4, y + 8.6, .1)]))
            put(-p.box(x + 1.2, y - 5.6, x + 2.6, y - 1.6, .1)), p.lay(tone(c), p.box(x + 1.6, y - 5.6, x + 3, y - 1.8, .1) * .8, .6)
        if kind == 'long': text(p, '27', p.w * .73, y - 5, 10, ink, anchor='middle', worn=.12, strength=.75)
        if kind == 'band': p.lay('#7a4238', np.maximum(p.box(m - 6, y - 1.6, m + 6, y + 1.6, .2), (p.disc(m, y, 8.4, .3) - p.disc(m, y, 6.2, .3))) * .45)
    nails = lambda p: [(bolt(p, x, y, .6, '#5a4c3c'), weep(p, (x,), y, (2, 5), (.5, 1.1), strength=.35)) for x in ((1.6, p.w - 1.6) if p.w >= p.h else (p.w / 2,)) for y in ((p.h / 2,) if p.w >= p.h else (1.8, p.h - 1.8))]
    s.box(lo, hi, boards, {'side': mark, 'up': lambda p: dust(p, much=.4)}, detail=2)
    e, t = .55, 1.9

    def slant(p):
        nails(p)
        p.lift(step(p.x, .9, .3) * .07 - step(p.w - p.x, 1.1, .3) * .12)

    def laths(f):
        u0, u1 = (x0, x1) if f in ('north', 'south') else (z0, z1)
        P = {'north': lambda a, b: ((a[0], a[1], -e), (b[0], b[1], 0)), 'south': lambda a, b: ((a[0], a[1], 16), (b[0], b[1], 16 + e)),
             'west': lambda a, b: ((-e, a[1], a[0]), (0, b[1], b[0])), 'east': lambda a, b: ((16, a[1], a[0]), (16 + e, b[1], b[0]))}[f]
        back = {'north': 'south', 'south': 'north', 'west': 'east', 'east': 'west'}[f]
        for q0, q1 in ((y0 + .05, y0 + t), (y1 - t, y1 - .05)): s.box(*P((u0 + .05, q0), (u1 - .05, q1)), lath, {f: nails}, skip=(back,), loose=True)
        ups = [u0 + .05, u1 - t - .05] + ([(u0 + u1 - t) / 2] if kind in ('long',) and u1 - u0 > 15 else [])
        for u in ups: s.box(*P((u, y0 + t), (u + t, y1 - t)), f'veneer_up:{c}', {f: nails}, skip=(back, 'up', 'down'), loose=True)
        if kind == 'cross':
            w, g = (u1 - u0) - 2 * t, (y1 - y0) - 2 * t
            with s.turned(({'north': 'z', 'south': 'z', 'west': 'x', 'east': 'x'}[f], 45 * (1 if f in ('north', 'west') else -1), (8, 8, 8))):
                # Its face alone, close to the boards, the edges painted: the game lights an edge that slants from within the block, black.
                low, high = P((8 - t / 2, 8 - w * .705 + .9), (8 + t / 2, 8 + g * .705 - .9))
                i, near = (2 if f in ('north', 'south') else 0), 1 if f in ('north', 'west') else 0
                lo_, hi_ = list(low), list(high)
                (lo_ if near else hi_)[i] = -.2 if near else 16.2
                s.box(lo_, hi_, f'veneer_up:{c}', {f: slant}, skip=tuple(d for d in ('north', 'south', 'west', 'east', 'up', 'down') if d != f), loose=True)
    for f in ('north', 'south', 'west', 'east'):
        if (f == 'west' and x0 > 0) or (f == 'east' and x1 < 16): continue
        with s.only(**{f: False}): laths(f)


@makes('workbench_vise')
def workbench_vise(k):
    looks(k, 'workbench_vise', {'': [_bench(0), _bench(1)]})
    k.shape('workbench_vise', [(0, 12, 1, 16, 14, 16), (1, 0, 2, 3, 12, 15), (13, 0, 2, 15, 12, 15), (10, 14, 1, 15, 18, 8)])


def _bench(n: int) -> Solid:
    """A bench of thick planks, black with oil, a vice at its corner with a pipe left in it; tools where they were put down. On the
    other the pipe is sawn off, there is a drill, a coil of wire, a box of odds and ends below."""
    s = Thing(f'workbench_vise{n}')
    wood, leg = 'boards:#7d6a50', 'veneer_up:#6b5a44'
    for x in (.8, 13):
        for z in (2.2, 12.8): s.box((x, 0, z), (x + 2.2, 11.8, z + 2.2), leg, skip=('up', 'down'))
        s.box((x + .4, 3, 4.4), (x + 1.8, 4.3, 12.8), 'veneer:#6b5a44', skip=('north', 'south'))
    s.box((3, 9.8, 2.8), (13, 11.8, 3.6), 'veneer:#6b5a44', {'north': lambda p: [bolt(p, x, p.h / 2, .8, '#4c5250') for x in (1.6, p.w - 1.6)]}, skip=('west', 'east', 'up'))
    s.box((1.2, 4.4, 3), (14.8, 5.1, 14.6), wood, {'up': lambda p: dust(p, (4, 6, 14, 14), much=.45)})

    def top(p):                                                         # oil, saw cuts, a burnt ring, drill holes
        p.lay('#2b2620', p.patches(.3, 12, 'oil', n, edge=.3) * .5), p.lay('#2b2620', p.disc(8, 11, 7, 6) * .5)
        for a in (((20, 3, 24, 13), (22, 2, 27, 12)), ((17, 4, 26, 9), (13, 20, 20, 22)))[n]: scratch(p, *a, '#2a251d', .6, .7)
        for x, y in ((18, 8), (15, 17), (26, 18), (27, 20)): p.lay('#1c1915', p.disc(x, y, .7))
        dust(p, (17, 4, 30, 14), much=.26)
    s.box((0, 11.8, 1.2), (16, 14, 15.8), wood, {'up': top, 'north': lambda p: (scratch(p, 18, 1, 25, 2.4, '#ac9670', .8, .5), p.lay('#2b2620', p.patches(.2, 7, 'oil', edge=.3) * .5))})
    s.box((0, 14, 14.8), (16, 16.4, 15.8), wood, {'north': lambda p: [p.lay('#1c1915', p.box(x, 1.4, x + 3, 2.4, .1) * .7) for x in (4, 10, 16)]}, skip=('down',))
    _vise(s, 12.1, 14, 1.5, n)
    bare = 'steel'
    if n == 0:                                                          # a hammer, a spanner, tins with brushes in one, a tool chest and an oil can below
        with s.turned(('y', -28, (0, 0, 0)), move=(5.4, 14, 5.8)):
            s.prism('x', [(.3, -.3), (.62, -.36), (.92, 0), (.62, .36), (.3, .3)], -3.4, 2.2, 'veneer:#a08a66')
            s.box((2, .1, -.5), (3, 1.1, .6), 'iron', skip=('down',)), s.box((1.95, .05, -1.5), (3.05, 1.15, -.5), 'iron', skip=('down', 'south')), s.prism('x', [(.2, .6), (1, .6), (.65, 1.6), (.5, 1.6)], 2.1, 2.9, 'iron')
        with s.turned(('y', 40, (0, 0, 0)), move=(3.4, 14.02, 10.6)):
            s.box((-2, 0, -.3), (1.9, .3, .3), bare, {'up': lambda p: p.lift(-p.box(1.4, p.h * .3, p.w - 1, p.h * .7, .1) * .12)}, skip=('down',))
            for q in (1, -1): s.prism('y', [(1.7, q * .15), (2.2, q * .8), (2.9, q * .85), (3.3, q * .45), (2.6, q * .3)][::q], 0, .4, bare, caps=(False, True))
        tin(s, (13.6, 14, 12.4), '#8f6a4c', 1.2, 2.6)
        for a, c in ((-12, '#8a4a3c'), (15, '#b0924e'), (4, '#4d6470')):
            with s.turned(('z', a, (13.6, 15, 12.4)), ('y', a * 6, (13.6, 0, 12.4))): s.box((13.35, 16.2, 12.15), (13.85, 18.6 - a * .03, 12.65), f'plastic:{c}', skip=('down',))
        tin(s, (10.6, 14, 12.8), '#7d8f8a', .9, 1.9)
        s.box((3.2, 5.1, 5.4), (9.6, 8.2, 9.2), 'paint:#6e4a42', {'north': lambda p: (seam(p, 0, 2, p.w, 2, .7, .12), panel(p, p.w / 2 - 1.4, 1.2, p.w / 2 + 1.4, 3, '#8f948c', .1), scratch(p, 2, 4, 5, 4.6)), 'up': lambda p: (dust(p, much=.4), dent(p, 5, 4, 2.4))}, skip=('down',))
        s.tube([(4.6, 8.2, 7.3), (4.8, 9.1, 7.3), (8, 9.1, 7.3), (8.2, 8.2, 7.3)], .22, 'iron', sides=3)
        s.cyl('y', (12, 9.4), 1.3, 5.1, 7, 'copper', sides=8, r2=1.3, caps=(False, False)), s.cyl('y', (12, 9.4), 1.3, 7, 8, 'copper', sides=8, r2=.4, caps=(False, True)), s.tube([(12, 7.8, 9.4), (11.4, 9, 8.8), (10.4, 9.7, 7.8)], .14, 'copper', sides=3)
    else:                                                               # a hand drill on its side, wire, a jar of screws; planks and a crate of scrap
        with s.turned(('y', -58, (0, 0, 0)), move=(4.6, 14, 6.6)):
            c = 'paint:#7d6a3e'
            s.cyl('x', (1.05, 0), .95, -1.6, 1.4, c, sides=7, on=lambda p: vent(p, p.w * .5, -1, p.w * .9, p.h + 1, 1.4, 'x', .16)), s.cyl('x', (1.05, 0), .8, 1.4, 2.2, 'iron', sides=7, r2=.5, caps=(False, False)), s.cyl('x', (1.05, 0), .5, 2.2, 3, bare, sides=5, r2=.35, caps=(False, True)), s.cyl('x', (1.05, 0), .13, 3, 5, bare, sides=3)
            s.prism('y', [(-1.6, .6), (-.4, .6), (-.9, 3.4), (-2.2, 3.2)], .55, 1.5, 'plastic:#2f3334')
            s.tube([(-1.6, .9, 3.2), (-2.4, .3, 4.4), (-1, .22, 5.6), (1.6, .22, 5.2), (3.4, .22, 3.4)], .2, 'rubber', sides=3)
        for i, r in enumerate((1.7, 1.55)):                             # wire in a ring
            loop(s, ring(11.6 + i * .12, 14.3 + i * .5, 12.2 - i * .1, r, n=7), .24, 'copper', sides=3)
        s.cyl('y', (5.4, 12.9), .85, 14, 15.7, 'glazed:#6f8078', sides=6, caps=(False, False)), s.cyl('y', (5.4, 12.9), .9, 15.7, 16.2, 'steel', sides=6, caps=(False, True))
        sheet(s, 8.8, 14, 10.6, 24, (2.8, 3.6), 1)
        s.box((3, 5.1, 6), (9.4, 5.5, 12.4), 'veneer:#7c6a4f'), [s.box((a, 5.5, c), (b, 8, d), 'veneer:#7c6a4f', {f: lambda p: [p.lift(-p.box(-1, p.h * .5 - .4, p.w + 1, p.h * .5 + .4, .1) * .24)]}) for a, b, c, d, f in ((3, 9.4, 6, 6.4, 'north'), (3, 9.4, 12, 12.4, 'south'), (3, 3.4, 6.4, 12, 'west'), (9, 9.4, 6.4, 12, 'east'))]
        for (a, b, c), (d, e, f), r, m in (((4, 6, 7), (8.6, 9.6, 11), .4, 'rust'), ((8.4, 6, 7.4), (4.6, 8.8, 11.4), .3, 'zinc'), ((5, 6, 11.4), (7.4, 9, 7.2), .35, 'iron')): s.tube([(a, b, c), (d, e, f)], r, m, sides=4)
        s.shade((3.6, 5.5, 6.6), (8.8, 6.6, 11.8))
        s.cyl('y', (12, 9), 1.5, 5.1, 8, 'plastic:#4f6470', sides=7, caps=(False, True), on=lambda p: p.lay(tone('cream'), p.box(-1, 2, p.w * 5, p.h - 2, .1) * .5)), s.cyl('y', (12, 9), .5, 8, 8.8, 'plastic:#8a4a3c', sides=5, caps=(False, True))
    return s


def _vise(s: Thing, x: float, y: float, z: float, n: int = 0) -> None:
    """An engineer's vice, its screw to the front: a foot bolted down, the body with its anvil behind, two jaws faced with bare steel and
    open on a pipe, the bar one turns it by hanging down before the bench. {@code z}: where its front jaw begins."""
    c, bare = 'paint:#4f5f66', 'steel'
    rub = lambda p: (p.lay('#8f9791', step(p.y, 1.4, .5) * .55), p.lift(-p.box(-1, p.h - .7, p.w + 1, p.h + 1, .2) * .08))
    s.prism('y', rounded(x - 2.4, z + 1.6, x + 2.4, z + 6.2, 1.3), y, y + .6, c, caps=(False, True), cap=lambda p: [bolt(p, a, b, 1, '#6d736f') for a in (1.7, p.w - 1.7) for b in (2, p.h - 2)])
    s.cyl('y', (x, z + 3.9), 1.5, y + .6, y + 1.2, c, sides=6, caps=(False, False))
    s.prism('x', [(y + 1.2, z + 2.3), (y + 1.2, z + 6), (y + 2, z + 6.6), (y + 2.9, z + 6.6), (y + 2.9, z + 5), (y + 2.6, z + 2.3)], x - 1.15, x + 1.15, c, cap=lambda p: scratch(p, 3, 2, 7, 3, '#8f9791', .5, .4))
    s.box((x - .85, y + 2.9, z + 5.1), (x + .85, y + 3.15, z + 6.5), bare)                             # the anvil
    # the jaws: a cheek wider than the body, the bare plate screwed to it
    for a, b, p0, p1 in ((z + 2.95, z + 4.3, z + 2.7, z + 2.95), (z, z + 1.25, z + 1.25, z + 1.5)):
        s.box((x - 2.1, y + 2.1, a), (x + 2.1, y + 4.1, b), c, {'up': rub, 'north': lambda p: (rub(p), p.lift(p.box(2, 2.4, p.w - 2, p.h - 1.2, .2) * .05)), 'south': rub})
        s.box((x - 2.2, y + 2.9, p0), (x + 2.2, y + 4.15, p1), bare, {'side': lambda p: p.lift(-p.every(1.4, .5, 'x') * .12)})
    s.box((x - .8, y + 1.25, z + .1), (x + .8, y + 2.15, z + 3), c, {'side': lambda p: p.lay('#8f9791', p.box(p.w * .35, -1, p.w + 1, 1, .2) * .5)})             # the slide
    s.cyl('z', (x, y + 1.75), .85, z - .5, z + .1, bare, sides=6, caps=(True, False)), s.cyl('z', (x, y + 1.75), .5, z - 1.3, z - .5, bare, sides=5, caps=(True, False))
    with s.turned(('z', (68, 24)[n], (x, y + 1.75, 0))):
        s.tube([(x - 2.7, y + 1.75, z - .95), (x + 1.9, y + 1.75, z - .95)], .2, bare, sides=4, ends=False)
        for q in (x - 3, x + 1.8): s.box((q, y + 1.42, z - 1.28), (q + .55, y + 2.08, z - .62), bare)
    # what is held in it
    w = lambda p: p.lay(BROWNED, np.clip(.5 + .8 * (p.cloud(5, 'rust', octaves=3) - .5), 0, 1) * .8, .55)
    ends = (x - 6.6, x + 3.4) if n == 0 else (x - 3.4, x + 2.7)
    s.cyl('x', (y + 3.4, z + 2.1), .6, *ends, 'zinc', sides=7, on=w, cap=lambda p: p.lay('#141616', p.disc(p.w / 2, p.h / 2, p.w * .36, .2)))


@makes('cable_reel')
def cable_reel(k):
    looks(k, 'cable_reel', {'': [_reel(0), _reel(1)]})
    k.shape('cable_reel', [(0, 1, 2, 16, 15, 14), (3, 0, 2, 13, 16, 14)])


def _reel(n: int) -> Solid:
    """A drum of cable on its rims, held by two wedges: most of the cable still on it, its end on the floor. Or all but the last turns
    gone, a plank broken out of the front."""
    s = Thing(f'cable_reel{n}')
    R, y, back = 7.9, 7.75, False

    def flange(p):                                                      # planks nailed up from the back, four bolts, a steel hub
        m, u = p.w / 2, p.w / 2 / R                                     # u: texels to a sixteenth
        r, k = np.hypot(p.x - m, p.y - m) / u, 2.85
        for i in range(-3, 3):
            x = m + i * k * u
            p.lift(p.box(x, 0, x + k * u, p.h, .1) * ((i * 37 % 10) / 10 - .45) * .07 - p.box(x - .1 * u, 0, x + .14 * u, p.h, .2) * .24)
            for y_ in (-4.6, 4.6): p.lay('#4c443a', p.disc(x + k * u * .5, m + y_ * u, .8, .3) * .7)
        p.lift(-step(np.abs(r - 7.1), .22, .1) * .06)
        for i in range(4):
            a = i * math.pi / 2 + .6
            bx, by = m + 3.5 * u * math.cos(a), m + 3.5 * u * math.sin(a)
            weep(p, (bx,), by + .5 * u, (4 * u, 8 * u), (.5 * u, .8 * u), strength=.5)
            p.lift(-p.disc(bx + .16 * u, by + .16 * u, .85 * u, .4) * .14), p.lay(tone('#6f756f'), p.disc(bx, by, .74 * u, .3), of='steel'), p.lift(-p.disc(bx + .1 * u, by + .1 * u, .42 * u, .3) * .1), p.lay(tone('#959a91'), p.disc(bx, by, .36 * u, .3))
        p.lift(-p.disc(m + .2 * u, m + .2 * u, 2.05 * u, .5) * .14), p.lay(tone('#6a6f69'), p.disc(m, m, 1.9 * u, .3), .5 + .16 * (m - p.x + m - p.y) / (2 * u), of='steel'), p.lay('#0f1111', p.disc(m, m, .9 * u, .3)), p.lift(step(np.abs(r - 1), .12, .05) * .1)
        ink = Tone('#26251f', '#33322a', '#4a483c')
        text(p, '電線', m, m - 6.9 * u, 3.7 * u, ink, anchor='middle', worn=.22, strength=.8)
        worn = 1 - step(p.cloud(5, 'worn', octaves=3), .64, .76) * .6    # which way to roll it
        p.lay(ink, np.maximum(p.box(m - 3 * u, m + 5.2 * u, m + 1.3 * u, m + 5.75 * u, .2), p.draw(lambda d, at: d.polygon([at(m + 1.2 * u, m + 4.5 * u), at(m + 3 * u, m + 5.5 * u), at(m + 1.2 * u, m + 6.5 * u)], fill=255))) * .75 * worn)
        dust(p, much=.12)

    def split(p):
        flange(p)
        m, u = p.w / 2, p.w / 2 / R                                     # one plank gone from the front, a stub of it left
        p.cut(p.box(m + 2.85 * u, -1, m + 5.7 * u, p.h + 1) * (p.y > m - 3.6 * u + np.abs((p.x / u * 1.7) % 1.6 - .8) * 1.3 * u))
    def rim(p, gone):
        p.lift(-p.box(-1, p.h / 2 - .5, p.around + 1, p.h / 2 + .5, .1) * .1)
        if gone:                                                        # the plank took its bit of the rim along
            x = R * np.cos((p.x / p.w + .5) * 2 * math.pi / 14)
            p.cut((x > -5.7) & (x < -2.85) & (p.x > p.around / 2))
    for z0, z1 in ((2.4, 3.8), (12.2, 13.6)):
        gone = n == 1 and z0 < 4
        s.cyl('z', (8, y), R, z0, z1, ('veneer:#8a775b', 'veneer_up:#8a775b'), sides=14, cap=split if gone else flange, caps=(True, not gone), hollow=gone, detail=2, on=lambda p, gone=gone: rim(p, gone))
    if n:                                                               # its other side; the edges of the boards beside the gap
        def behind(p): flange(p), p.cut((p.wx > 2.3) & (p.wx < 5.15) & (p.wy < y + 3.2))
        s.face([(8 + R * math.cos((i + .5) * math.pi / 7), y + R * math.sin((i + .5) * math.pi / 7), 3.8) for i in range(14)], 'veneer_up:#8a775b', behind, detail=2)
        for x, q in ((5.35, -1), (2.1, 1)):
            foot = y - math.sqrt(R * R * .96 - (8 - x) ** 2)
            c_ = [(x, y + 3.2, 3.8), (x, foot, 3.8), (x, foot, 2.4), (x, y + 3.2, 2.4)]
            s.quad(c_[::q], 'veneer_up:#8a775b', on=lambda p: p.lift(-.08))
    lay = lambda p: (p.lift(np.cos(p.y / 1.55 * 2 * np.pi) * .1), p.lay(DUST, .12))
    if n == 0:
        s.cyl('z', (8, y), 6, 3.8, 9.4, 'rubber', sides=12, on=lay, caps=(False, True)), s.cyl('z', (8, y), 5.2, 9.4, 12.2, 'rubber', sides=12, on=lay, caps=(False, False))
        s.tube([(2.4, 9.8, 6.4), (1.3, 5, 6.8), (1, 1, 6.6), (.4, .35, 5), (1.2, .33, 2.6), (3.4, .33, 1), (6.6, .35, .5), (8.6, .4, 1.4)], .36, 'rubber', sides=4)
        s.tube([(8.6, .4, 1.4), (9.2, .4, 1.7)], .2, 'copper', sides=4)
    else:
        s.cyl('z', (8, y), 3.4, 3.8, 12.2, 'veneer:#7c6a50', sides=10, caps=(False, False), on=lambda p: p.lift(-p.box(-.5, -1, .5, p.h + 1, .1) * .24))
        s.cyl('z', (8, y), 3.95, 7.4, 12.2, 'rubber', sides=10, on=lay, caps=(True, False))
        s.tube([(4.4, 7, 7.9), (4, 4, 7.6), (4.6, 1.4, 6.8), (6.4, .36, 6.2), (8.6, .36, 7), (9.6, .36, 9), (12.6, .36, 10)], .36, 'rubber', sides=4)
        with s.turned(('y', 22, (0, 0, 0)), move=(6.4, 0, .9)): s.box((-4.4, 0, -.9), (4.4, .7, .8), 'veneer:#8a775b', {'up': lambda p: (bolt(p, 3, p.h / 2, .8, '#5a4c3c'), dust(p, much=.3))}, skip=('down',), loose=True)
    for x, a in ((10.8, 1), (5.2, -1)):
        for z in (2.3, 12.1): s.prism('z', [(x, 0), (x + 4 * a, 0), (x + 4 * a, 3.3)], z, z + 1.6, 'veneer:#9a8664')
    return s


@makes('high_bay_lamp')
def high_bay_lamp(k):
    lamps = {f'state={x}': _bay_lamp(x) for x in ('on', 'off', 'broken')}
    k.states('high_bay_lamp', lamps, shape=[(4, 9, 4, 12, 16, 12), (1, 3, 1, 15, 9, 15)])
    k.json('models/item/high_bay_lamp.json', {'parent': f'{k.ns}:block/high_bay_lamp_on', 'display': {**lamps['state=on'].view(), 'gui': {'rotation': [-24, 225, 0], 'translation': [0, -.6, 0], 'scale': [.72] * 3}}})


def _bay_lamp(state: str) -> Solid:
    """A warehouse's lamp: a deep bell under its ballast, on a hook and a chain. Broken: it hangs askew by its cable, the bell buckled."""
    s = Thing(f'high_bay_lamp_{state}', ground=False)
    on, broken = state == 'on', state == 'broken'
    bell, box_ = 'office:#76807a', 'office:#6b736e'
    s.box((6.6, 15.4, 6.6), (9.4, 16, 9.4), 'iron', skip=('up',))
    if broken: s.tube([(8, 15.5, 8), (7.6, 14.4, 8.3), (7.9, 13, 7.9)], .24, 'rubber', sides=4, ends=False), s.tube([(8.6, 15.5, 8.4), (9.2, 14, 8.8), (8.9, 13.4, 9)], .16, 'zinc', sides=3)
    else:
        s.tube([(8, 15.5, 8), (8, 14.7, 8)], .3, 'iron'), s.tube([(8, 14.8, 7.4), (8, 13.9, 7.1), (8, 13, 7.6), (8, 13, 8.4), (8, 13.9, 8.9), (8, 14.8, 8.6)], .22, 'iron', sides=3, ends=False)
        s.tube([(9, 15.6, 8.8), (10.6, 14.4, 9), (9.4, 13, 8.8)], .22, 'rubber', sides=3, ends=False)
    with s.turned(*([('z', 21, (8, 13, 8)), ('x', -9, (8, 13, 8))] if broken else [])):
        s.cyl('y', (8, 8), .9, 12.4, 13.2, 'zinc', sides=6, caps=(False, True))
        fins = lambda p: (vent(p, -1, p.h * .3, p.around + 1, p.h * .72, 1.7), weep(p, (p.left + p.w / 2,), 0, (2, 5), strength=.4 if int(p.left / p.w) % 3 == 0 else 0))
        s.cyl('y', (8, 8), 2.5, 9.6, 12.4, box_, sides=8, on=fins, caps=(False, True), cap=lambda p: dust(p))
        n, rs = 12, ((2.7, 9.6), (4.6, 8.6), (6.6, 6), (7.5, 3.4))
        rings = [ring(8, y, 8, r, n=n) for r, y in rs[::-1]]
        if broken:                                                      # knocked in on one side
            for r, k_ in ((rings[0], .7), (rings[1], .84)):
                for i in (7, 8): r[i] = (8 + (r[i][0] - 8) * k_, r[i][1] + .5, 8 + (r[i][2] - 8) * k_)
        spun = lambda x, y, z: np.hypot(x - 8, z - 8) - np.interp(y, [3.4, 6, 8.6, 9.6], [7.5, 6.6, 4.6, 2.7])
        with s.smooth(spun): s.loft(rings, bell, on=lambda p: (p.lay(DUST, step(p.wy, 7, 9.6) * .3, .5), p.lay(BROWNED, step(p.wy, 4.4, 3.4) * step(p.cloud(5, 'rim', octaves=3), .45, .6) * .7, .4)))
        warm = 'glow:#ece5c8'
        s.loft(rings, warm if on else 'glazed:#a8aaa0', on=(lambda p: p.lift(-step(p.wy, 9, 3.4) * .08)) if on else (lambda p: (p.lay(DUST, .2, .4), p.lay('#4a4a42', step(p.wy, 7, 9.6) * .4))), inside=True, lit=11 if on else 0)
        s.cyl('y', (8, 8), 2.7, 9.35, 9.6, 'iron', sides=8, caps=(True, False))
        s.cyl('y', (8, 8), .7, 8.4, 9.4, 'brass', sides=6, caps=(False, False))
        if on or broken: s.loft([ring(8, 4.9, 8, .5, n=6), ring(8, 5.6, 8, 1.25, n=6), ring(8, 7.2, 8, 1.1, n=6), ring(8, 8.5, 8, .55, n=6)], 'glow:#efead0', foot='glow:#efead0', lit=15)     # the last of a broken one still flickers
        else: s.loft([ring(8, 4.9, 8, .5, n=6), ring(8, 5.6, 8, 1.25, n=6), ring(8, 7.2, 8, 1.1, n=6), ring(8, 8.5, 8, .55, n=6)], 'plastic:#c3c3b4', foot='plastic:#c3c3b4')
        s.shade((6, 6.4, 6), (10, 9.3, 10))
    return s


# --- Homes: the room with the mats -----------------------------------------------------------------------------------

RUSH = Tone('#4f4c33', '#736e4b', '#968f66', '#b3aa7f', '#cbc299')


def _mats() -> Paint:
    """Straw mats a block wide and two long, side by side with their joints staggered: rush woven across, dark cloth along both long
    sides. Each has gone its own way from green to straw; tea, a burn, mould where the roof let in, the feet of a chest."""
    p = Paint(8, 8, 'tatami')
    col = (p.x // 32).astype(int)
    y = p.y + 32 * (col % 2)
    row = ((y // 64) % 4).astype(int)
    r = p.rng('mats').random((3, 8, 4))
    shade, green = r[0][col, row], r[1][col, row]
    along, across = y % 64, p.x % 32
    p.fill(RUSH, np.clip(.56 + (shade - .5) * .2 + (p.cloud(60, 'sun', octaves=2) - .5) * .24 + (p.cloud(3, 'rush', octaves=2, stretch=.16) - .5) * .08, 0, 1), of='mat')
    p.lay('#76806a', (green > .55) * (green - .4) * .75)
    p.lift(np.sin(p.y * np.pi) * .045 + np.cos(p.x * np.pi / 2) * .008, flat=True).raise_(np.sin(p.y * np.pi) * .25)  # the rushes, and the warp that holds them
    worn = step(p.cloud(26, 'worn', octaves=4), .7, .9)
    p.lay('#b9ae84', worn * .3), p.lift(-worn * step(p.cloud(2, 'frayed', octaves=2, stretch=.2), .6, .8) * .07)
    p.lay('#5a4a30', step(p.cloud(30, 'tea', octaves=5), .74, .98) * .24)
    damp = step(p.cloud(56, 'damp', octaves=5), .7, 1)
    p.lay('#3c4231', damp * (.2 + .4 * step(p.cloud(5, 'mould', octaves=4), .45, .75))), p.lift(-damp * .03)
    for i in range(3):                                                  # where a chest stood
        g = p.rng('feet', i).random(2)
        x0, y0 = 8 + 32 * int(g[0] * 7), 10 + 32 * int(g[1] * 7)
        for a in (0, 26):
            for b in (0, 14): p.lift(-p.box(x0 + a, y0 + b, x0 + a + 3, y0 + b + 3, .3) * .09)
    p.lay('#1f1913', p.disc(150, 86, 1.6, 1) * .8), p.lay('#6b5230', (p.disc(150, 86, 3.4, 2) - p.disc(150, 86, 1.4, 1)) * .4)
    near = np.minimum(across, 32 - across)                              # the cloth, its little pattern, the crack between two mats
    cloth = step(near + (p.cloud(5, 'edge', octaves=2) - .5) * .5, 2.5, 2.2)
    p.lay(Tone('#262d2a', '#39423d', '#525b52', of='cloth'), cloth, .45 + (p.cloud(12, 'cloth', octaves=3) - .5) * .5)
    p.lay('#7a765a', cloth * step(np.hypot((p.y % 4) - 2, near - 1.4), .75, .45) * .5)
    p.lift(cloth * p.box(-9, -9, 999, 999) * step(near, 1.9, 2.3) * .06)
    p.lift(-step(near, .75, .35) * .15)
    end = np.minimum(along, 64 - along)
    p.lift(-step(end, .9, .4) * .16), p.lift(step(np.abs(end - 1.3), .6, .2) * .04)
    return p


@makes('tatami')
def tatami(k):
    """Mats that lie the way the block faces. A block of floor: seen from its side, the mat on its boards."""
    side = Paint(4, 1, 'tatami side')
    side.lab[:] = mat('boards:#77654c').paint().crop(0, 0, 32, 32).lab[:, np.arange(side.W) % 128]
    side.lift(-side.box(-9, 4, 999, 8, .3) * .1)
    side.lay(RUSH, side.box(-9, -9, 999, 4, .1), .3 + .3 * side.every(1.4, .7, 'y')), side.lay('#2f3834', side.box(-9, -9, 999, 1.1, .1)), side.lift(-side.box(-9, 4, 999, 4.8, .1) * .2)
    top = _mats()
    turned = Paint(8, 8, 'tatami x')
    turned.lab = top.lab.transpose(1, 0, 2).copy()
    k.picture('textures/block/tatami.png', top), k.picture('textures/block/tatami_x.png', turned), k.picture('textures/block/tatami_side.png', side)
    at = lambda n: f'{k.ns}:block/{n}'
    for name in ('tatami', 'tatami_x'):
        tex = {'particle': at(name), 'up': at(name), 'side': at('tatami_side'), 'down': 'minecraft:block/spruce_planks'}
        faces = {f: {'texture': {'up': '#up', 'down': '#down'}.get(f, '#side'), 'cullface': f} for f in ('north', 'south', 'east', 'west', 'up', 'down')}
        k.json(f'models/block/{name}.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'textures': tex, 'sheets': {'up': [8, 8], 'side': [4, 1]}, 'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces}]})
    k.json('models/item/tatami.json', {'parent': at('tatami')})
    k.raw_state('tatami', {'variants': {f'facing={f}': {'model': at('tatami' if f in ('north', 'south') else 'tatami_x')} for f in ('north', 'east', 'south', 'west')}})
    k.show('tatami', *[('tatami[facing=north]' if x < 5 else 'tatami[facing=east]', x, 0, z) for x in range(8) for z in range(8)])


def _flowers(base: str, petal: str, at, big: float = 3.2):
    """A bedding print: large washed-out flowers, the ground dark round them; laid by {@code p.at}, where the cloth would be if it lay flat."""
    def on(p):
        X, Z = getattr(p, 'at', None) or (p.wx, p.wz)
        for i, (x, z, r0) in enumerate(at):
            r0 = r0 * big / 3
            dx, dz = X - x, Z - z
            r, a = np.hypot(dx, dz), np.arctan2(dz, dx)
            for k, (size, much, t) in enumerate(((1, .5, .4), (.62, .5, .6))):      # two rows of petals, the inner paler
                lobe = np.abs(np.cos(a * (3.5 - k) + i + k * .8))
                m = step(r - r0 * size * (.74 + .26 * lobe), .2, -.1)
                p.lay(tone(petal), m * much, t + .12 * (1 - r / r0) - .3 * step(lobe, .3, .1))
            p.lay(tone('#a8945c'), step(r, r0 * .2, r0 * .12) * .8)
            for q in (-1, 1):                                          # a leaf to either side
                b = i * 1.3 + q * 1.4
                u, v = dx * math.cos(b) + dz * math.sin(b) - r0 * 1.28, dz * math.cos(b) - dx * math.sin(b)
                leaf = step((u / (r0 * .42)) ** 2 + (v / (r0 * .19)) ** 2, 1.15, .8)
                p.lay(tone('#6f7f68'), leaf * (1 - step(r, r0, r0 * .92)) * .6, .5 - .25 * step(np.abs(v), .14, .06))
    return on


@makes('futon')
def futon(k):
    """Bedding on the mats as someone got out of it, or as it was half put away. Either half has two looks that go with both of the
    other, so there are four beds."""
    one, two = _bed(0, 'futon'), _bed(1, 'futon_b')
    k.big('futon', (1, 1, 2), one, shape=[(0, 0, 0, 16, 3, 32)])
    k._bake(two), k._png('textures/block/futon_b.png', two)
    for (_, _, z), m in two.models(f'{k.ns}:block/futon_b', (1, 1, 2)).items(): k.json(f'models/block/futon_b/part_{z}.json', m)
    k.raw_state('futon', {'variants': {f'facing={f},part={n}': [{'model': f'{k.ns}:block/{m}/part_{n}', **({'y': 90 * i} if i else {})} for m in ('futon', 'futon_b')]
                                       for i, f in enumerate(('north', 'east', 'south', 'west')) for n in range(2)}})


def _bed(n: int, name: str) -> Solid:
    s = Thing(name, dirt=.8)
    linen = '#aea894'
    # the mattress, with its sheet, in two halves that meet where the blocks do
    x0, x1, z0, z1, r = .9, 15.1, .7, 31.4, 1.3
    levels = ((.02, .4), (.95, 0), (1.7, .22), (2, .85))

    def around(inset, head):
        q = rounded(x0 + inset, z0 + inset, x1 - inset, z1 - inset, r, n=2)
        return [(x1 - inset, 16), *q[:6], (x0 + inset, 16)] if head else [(x0 + inset, 16), *q[6:], (x1 - inset, 16)]

    def bed(x, y, z):
        d = np.maximum(np.maximum(x0 + .9 - x, x - x1 + .9), np.maximum(z0 + .9 - z, z - z1 + .9))
        hollow = .35 * np.exp(-((x - 8) / 4.5) ** 2 - ((z - 21) / 7) ** 2)
        return np.where(y > 1.05, y + hollow + np.maximum(0, d) ** 2 * 1.1, d * 3 - y * 1.2)

    def sheet_(p):
        cloth(p, linen, 11, .08, .3)
        p.lay('#7d6a45', step(np.hypot(p.wx - 8.6, (p.wz - 19.5) * .8), 4.8, 2.4) * .2)
        p.lay('#66798a', step(np.abs((p.wx + 1.4) % 7 - 3.5), .3, .18) * .4)
        p.lift(-step(np.abs(p.wy - .95), .14, .04) * .07)
    for head in (True, False):
        if not head and n == 0: continue                                # the quilt covers that half to the floor
        rings = [[(x, y, z) for x, z in around(i, head)] for y, i in levels]
        with s.smooth(bed):
            for a, b in zip(rings, rings[1:]):
                for i in range(len(a) - 1): s.skin(a[i + 1], a[i], b[i], b[i + 1], f'soft:{linen}', sheet_)
            s.face(rings[-1][::-1], f'soft:{linen}', sheet_)
    s.shade((1.6, .1, 1.4), (14.4, 1.8, 30.7))
    _quilt(s) if n == 0 else _folded(s)
    # the pillow: where it lay, or pushed aside, a book left open on the sheet
    stripe = _striped((0, .1, '#66798a', .5), (.35, .05, '#66798a', .4))
    stain = lambda p: (stripe(p), p.lay('#7d6a45', step(np.hypot(p.wx, p.wz * 1.3), 2.6, 1) * .22))
    if n == 0: cushion(s, 7.8, 1.9, 26.6, (5, 2.9), 4, '#b5af9b', stain, 2.5, low=.7, dip=.55, wide=.5, seed=21)
    else:
        cushion(s, 9.4, 1.9, 26.8, (5, 2.9), -17, '#b5af9b', stain, 2.6, low=.7, dip=.3, wide=.5, seed=22)
        with s.turned(('y', 32, (0, 0, 0)), move=(4.2, 2, 20)):         # face down, its spine up
            cover = lambda p: (p.lay(tone('#7a4c42'), .9, .5), p.lay(tone('#b5a98a'), p.box(p.w * .22, p.h * .2, p.w * .78, p.h * .44, .1) * .7), dust(p, much=.3))
            for q in (1, -1):
                a, b = (0, .62), (q * 2, .06)
                c = [(a[0], a[1], -1.45), (a[0], a[1], 1.45), (b[0], b[1], 1.45), (b[0], b[1], -1.45)]
                s.quad(c if q > 0 else c[::-1], 'board:#7a4c42', on=cover, detail=2)
                for z in (1.42, -1.42): s.face([(a[0], a[1] - .02, z), (b[0], b[1], z), (0, .06, z)][::(1 if z * q > 0 else -1) * -1], 'pages')
    return s


def _quilt(s: Thing) -> None:
    """The quilt over the lower half, down to the floor on three sides, thrown open: it turns back on itself and shows its lining, more
    of it on the side one got out."""
    X0, X1, Z0, Z1, out = 1.5, 14.5, 1.5, 14.9, 1.5
    lie = lambda x, z: 3.35 + .3 * np.sin(x * .5 + .4) + .55 * np.exp(-((x - 7) / 3.4) ** 2 - ((z - 4) / 2.4) ** 2) + .16 * np.sin(z * .85 + x * .2)
    far = lambda x, z, end: np.hypot(np.maximum(0, np.maximum(X0 - x, x - X1)), np.maximum(0, np.maximum(Z0 - z, z - Z1 if end else -1)))
    fall = lambda d: np.where(d < .95, .85 * (np.maximum(d, 0) / .95) ** 2, .85 + (d - .95) * 6)
    folds = lambda x, z: .42 * np.sin(x * 1.25 + 1) * np.sin(z * 1.1)
    under = lambda x, y, z: y - lie(x, z) + fall(far(x, z, False) - folds(x, z) * np.clip((3 - y) / 3, 0, 1))
    over = lambda x, y, z: y - lie(x, z) - .7 + fall(far(x, z, True))
    print_ = _flowers('#55626b', '#a59c8c', ((4.5, 5.2, 3.1), (12.4, 3.4, 2.7), (10.6, 9.8, 3), (1, 12, 2.6), (8, -1.4, 2.4), (18.6, 8.2, 3), (-3.4, 4.4, 2.9)), 3)

    def face(p):
        drop = np.maximum(0, 2.9 - p.wy)
        w, e, nn = p.wx < X0 - .1, p.wx > X1 + .1, p.wz < Z0 - .1
        p.at = (p.wx + drop * (e * 1.0 - w * 1.0), p.wz - drop * nn)
        cloth(p, '#55626b', 41, .07, .1), print_(p)
        for a, b in ((5.2, 4.4), (10.8, 4.4), (5.2, 9.4), (10.8, 9.4)):     # tied through with thread
            r = np.hypot(p.at[0] - a, p.at[1] - b)
            p.lift(-step(r, 1.1, .1) * .07), p.lay('#a3978a', step(r, .2, .1) * .8)
        p.lift(step(p.wy, .5, .3) * -.05)

    def lining(p):
        cloth(p, '#9f967f', 43, .09, .3)
        p.lift(-step(np.abs((p.wx + p.wz * .1 + 40) % 4.4 - 2.2), .16, .05) * .06)
    xs, m = (X0, 4.4, 7.6, 11, X1), 'soft:#55626b'
    turn = lambda x: 12.4 - 5.4 * ((x - X0) / (X1 - X0)) ** 1.3        # where the turned-back part ends
    zs = lambda x, i: Z0 + (turn(x) + .3 - Z0) * i / 3
    P = lambda x, z, up=0.0: (x, float(lie(x, z)) + up, z)
    with s.smooth(under):
        for a, b in zip(xs, xs[1:]):
            for i in range(3): s.skin(P(a, zs(a, i)), P(a, zs(a, i + 1)), P(b, zs(b, i + 1)), P(b, zs(b, i)), m, face)
        # its rim: down the west side, along the foot, up the east side
        rim = [((X0, 15.78), (-1, 0)), *[((X0, zs(X0, i)), (-1, 0)) for i in (3, 2, 1)], ((X0, Z0), (-.75, -.75)), *[((x, Z0), (0, -1)) for x in xs[1:-1]], ((X1, Z0), (.75, -.75)),
               *[((X1, zs(X1, i)), (1, 0)) for i in (1, 2, 3)], ((X1, 15.78), (1, 0))]
        def down(i, d, y):
            (x, z), (u, v) = rim[i]
            d = d + (float(folds(x, z)) if d > 1 else 0)
            return x + u * d, (float(lie(x, z)) - .8 if y is None else y), z + v * d
        for i in range(len(rim) - 1):
            a, b = P(*rim[i][0]), P(*rim[i + 1][0])
            c, d, e, f = down(i, .95, None), down(i + 1, .95, None), down(i, out, .03), down(i + 1, out, .03)
            s.skin(b, d, c, a, m, face)
            s.skin(d, f, e, c, m, face)
    # what is turned back lies on it, its edge bound, and rolls over at the pillow's end
    up = .7
    with s.smooth(over):
        for a, b in zip(xs, xs[1:]):
            mid = lambda x: (turn(x) + Z1) / 2
            s.skin(P(a, turn(a), up), P(a, mid(a), up), P(b, mid(b), up), P(b, turn(b), up), 'soft:#9f967f', lining), s.skin(P(a, mid(a), up), P(a, Z1, up), P(b, Z1, up), P(b, mid(b), up), 'soft:#9f967f', lining)
        ends = lambda x, y, d: (x, y, Z1 + d)
        lo = [(-.9, X0, -1, 0), *[(0, x, 0, 0) for x in xs[1:-1]], (.9, X1, 1, 0)]
        for (_, a, u, _), (_, b, v, _) in zip(lo, lo[1:]):
            h, g = float(lie(a, Z1)) + up, float(lie(b, Z1)) + up
            top0, top1, r0, r1, f0, f1 = (a, h, Z1), (b, g, Z1), (a + u, h - .9, Z1 + .9), (b + v, g - .9, Z1 + .9), (a + u * 1.52, .04, Z1 + .9), (b + v * 1.52, .04, Z1 + .9)
            s.skin(top0, r0, r1, top1, 'soft:#9f967f', lining), s.skin(r0, f0, f1, r1, m, face)
        for x, q in ((X0, -1), (X1, 1)):                                # the two sides of it
            for a, b in ((turn(x), (turn(x) + Z1) / 2), ((turn(x) + Z1) / 2, Z1)):
                A, B = P(x, a, up), P(x, b, up)
                k0, k1 = .95, .95 if b < Z1 else 1
                C, D = (x + q * k0, A[1] - .9, a), (x + q * k1, B[1] - .9, b + (0 if b < Z1 else .9))
                s.skin(*((A, C, D, B) if q < 0 else (B, D, C, A)), 'soft:#9f967f', lining)
    band = lambda p: (p.lay(tone('#6f4a44'), 1, .5), p.lift(-p.box(-1, p.h * .8, p.w + 1, p.h + 1, .2) * .1))
    edge = [(X0 - .92, .9), *[(x, 0) for x in xs], (X1 + .92, .9)]
    for (a, da), (b, db) in zip(edge, edge[1:]):
        t0, t1 = turn(min(max(a, X0), X1)), turn(min(max(b, X0), X1))
        y0, y1 = float(lie(a, t0)) - da, float(lie(b, t1)) - db
        s.quad([(b, y1 + up + .02, t1 + .02), (b, y1 - .2, t1 - .1), (a, y0 - .2, t0 - .1), (a, y0 + up + .02, t0 + .02)], 'soft:#6f4a44', on=band)
    s.shade((1.8, .1, 1.8), (14.2, 2.7, 15.6))


def _folded(s: Thing) -> None:
    """The quilt folded in three and laid at the foot of the bed, soft at its folds."""
    c, x0, x1, z0, z1 = '#74604f', 1.6, 14.4, 1.6, 8.6
    check = lambda p: ([p.lay(tone('#a48f70'), step(np.abs((v + 40) % 3.2 - 1.6), .34, .22) * .4) for v in (p.wx, p.wz + p.wy)], [p.lay(tone('#4a3b36'), step(np.abs((v + 38.4) % 3.2 - 1.6), .5, .36) * .3) for v in (p.wx, p.wz + p.wy)])
    # from the side it is a bun with two creases: three thicknesses
    pro = [(1.95, z0 + .35), (2.5, z0), (3.2, z0 + .12), (3.35, z0 + .38), (3.5, z0 + .1), (4.4, z0 + .05), (5, z0 + .8), (5.35, (z0 + z1) / 2), (5.05, z1 - .9), (4.4, z1 - .1), (3.5, z1), (2.6, z1 + .05), (1.95, z1 - .3)]

    def body(x, y, z):
        side = np.maximum(0, np.maximum(x0 + .9 - x, x - x1 + .9))
        r = np.maximum(0, np.maximum(z0 + 1.1 - z, z - z1 + 1.1)) / 1.1
        return np.where(y > 4.5, (y - 5.3) + .1 * (z - 5.1) ** 2 * .25, 0) + r ** 2 * 1.4 + side ** 2 * 1.5 + np.where(y < 4.5, y * .25, 0)

    def paint(p):
        cloth(p, c, 51, .07, .12), check(p)
        for h in (3.35, ): p.lift(-step(np.abs(p.wy - h), .2, .05) * step(np.abs(p.wz - 5.1), 2.9, 3.2) * .16)

    def end(p):                                                         # the layers from the side: each a soft roll
        cloth(p, c, 52, .06, .12), check(p)
        for h in (3.05, 4.15): p.lift(-step(np.abs(p.wy - h - .12 * np.sin(p.wz * .8)), .24, .04) * .2)
    with s.smooth(body):
        inn = [(y if y < 2.2 else y - (y - 1.95) * .06, z + (5.1 - z) * .08) for y, z in pro]
        for (a, b), (e, f) in zip(zip(pro, pro[1:]), zip(inn, inn[1:])):
            s.skin((x0 + .5, *a), (x0 + .5, *b), (x1 - .5, *b), (x1 - .5, *a), f'soft:{c}', paint)
            for x, q, o in ((x0 + .5, -.5, 0), (x1 - .5, .5, 1)):
                w = [(x, *b), (x, *a), (x + q, *e), (x + q, *f)]
                s.skin(*(w[::-1] if o else w), f'soft:{c}', paint)
        for x, o in ((x0, 0), (x1, 1)): s.face([(x, *q) for q in (inn if o else inn[::-1])], f'soft:{c}', end)
    s.shade((2.4, 2, 2.2), (13.6, 4.8, 8))


def cushion(s: Thing, x, y, z, half, turn: float, c: str, on=None, puff: float = 2.3, tilt=(0, 0), low: float = .55, dip: float = .5, wide: float = .17, seed: int = 0, cord: str | None = None) -> None:
    """Something stuffed, square or oblong: full in the middle, its sides drawn in a little between the corners, a corded seam all
    round. {@code on} paints its cloth by {@code p.wx, p.wz} from its middle; {@code cord}: with tassels of that colour."""
    half = half if isinstance(half, tuple) else (half, half)
    body = bag(half, puff, low, dip, wide)
    a, b = half
    r = .13 * min(half)
    out = []
    for i, q in enumerate(rounded(-a, -b, a, b, r)):
        out.append(q)
        if i % 2: out.append(((0, b * .955), (-a * .955, 0), (0, -b * .955), (a * .955, 0))[i // 2])
    at = lambda k, h: [(u * k, h, v * k) for u, v in out]
    top = lambda k: low + (puff - low) * (1 - k ** 2.6) ** .62

    def paint(p):
        cloth(p, c, seed, .05, .18)
        if on: on(p)
        q, t = body.gauge(p.wx, p.wz), np.arctan2(p.wz * a / b, p.wx)
        if dip and wide < .3:                                           # gathers that run to the button
            p.lift(-step(np.abs(np.sin(t * 4 + .5 * np.sin(t * 3 + seed))), .34, .05) * step(q, .62, .2) * .075)
            p.lay('#23211d', step(q, .075, .045) * .6)
        p.lift(-step(np.abs(q - .925), .035, .015) * .07 + step(q, .945, .965) * (p.wy > low - .12) * .06)
    with s.turned(('x', tilt[0], (0, 0, 0)), ('z', tilt[1], (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(x, y, z)):
        with s.smooth(body):
            s.loft([at(.9, .02), at(1, low), at(.86, top(.86)), at(.58, top(.58))], f'soft:{c}', paint, detail=1.5)
            s.face(at(.58, top(.58))[::-1], f'soft:{c}', paint, detail=1.5)
        s.shade((-a * .76, .05, -b * .76), (a * .76, puff * .52, b * .76))
        for u, v in ((-1, -1), (1, -1), (1, 1), (-1, 1)) if cord else ():
            with s.turned(('y', math.degrees(math.atan2(-v, u)), (0, 0, 0)), move=(u * (a - r * .42), 0, v * (b - r * .42))):
                s.quad([(-.05, low, -.17), (-.05, low, .17), (.95, .07, .34), (.95, .07, -.34)], f'soft:{cord}', on=lambda p: (p.lift(-p.every(1.5, .6, 'x', .2) * .16), p.lift(-p.box(-1, p.h * .28, p.w + 1, p.h * .4, .1) * .2)), both=True, detail=2)


def _lattice(base: str, line: str):
    """A woven check."""
    def on(p):
        p.lay(tone(base), .8)
        for v in (p.wx, p.wz): p.lay(tone(line), step(np.abs((v + 40) % 2.6 - 1.3), .34, .2) * .5)
        p.lay('#26231f', step(np.hypot(p.wx, p.wz), .5, .3) * .6)
    return on


def _waves(base: str, line: str):
    """Overlapping fans, the old cushion print."""
    def on(p):
        p.lay(tone(base), .82)
        u, v = p.wx + 40, p.wz + 40
        for i in range(2):
            a, b = (u + i * 1.6) % 3.2 - 1.6, (v + i * .8) % 1.6
            r = np.hypot(a, b - 1.6)
            p.lay(tone(line), np.maximum(step(np.abs(r - 1.5), .22, .1), step(np.abs(r - .9), .2, .1)) * (b < 1.55) * .33)
        p.lay('#26231f', step(np.hypot(p.wx, p.wz), .5, .3) * .6)
    return on


@makes('floor_cushion')
def floor_cushion(k):
    looks(k, 'floor_cushion', {'': [_zabuton(n) for n in range(3)]})
    k.shape('floor_cushion', [(3, 0, 3, 13, 2, 13)])


def _zabuton(n: int) -> Solid:
    """Cushions for sitting on the mats: one gone flat in the middle; two put away on top of each other; one with the paper left on it."""
    s = Thing(f'floor_cushion{n}', dirt=.9)
    if n == 0: cushion(s, 8, 0, 8, 5, 9, '#47586a', _kasuri('#a9ab9c'), 2.2, cord='#8f866d')
    if n == 1:
        cushion(s, 7.8, 0, 8.2, 4.9, -12, '#7c6b4c', _striped((0, .28, '#5a4a37', .75), (.75, .07, '#a89a78', .6), (-.75, .07, '#a89a78', .6)), 2, seed=3, dip=.2, cord='#6d5f48')
        cushion(s, 8.4, 1.85, 7.8, 4.8, 21, '#7c6b4c', _striped((0, .28, '#5a4a37', .75), (.75, .07, '#a89a78', .6), (-.75, .07, '#a89a78', .6)), 2.1, tilt=(1.5, -3), seed=5, cord='#6d5f48')
    if n == 2:
        cushion(s, 8, 0, 8, 5, -28, '#6f5150', _striped((0, .05, '#a08c74', .4), (1.2, .05, '#a08c74', .4)), 1.6, seed=7, dip=.35, cord='#8a7b62')
        with s.turned(('y', 30, (8, 0, 8))): s.quad([(5, 1.75, 5.4), (5.2, 1.72, 9.6), (9.1, 1.74, 9.9), (9.3, 1.7, 5.2)], 'paper', on=_news, both=True, detail=2)
    return s


def _kasuri(line: str):
    """Indigo with small crosses left white in the dyeing, each a little out of true."""
    def on(p):
        k = 2.5
        row = np.floor((p.wz + 40) / k)
        u, v = (p.wx + 40 + (row % 2) * k / 2) % k - k / 2, (p.wz + 40) % k - k / 2
        m = np.maximum(step(np.abs(u), .62, .45) * step(np.abs(v), .24, .12), step(np.abs(v), .62, .45) * step(np.abs(u), .24, .12))
        p.lay(tone(line), m * (.5 + .3 * drift(p, 31, 1.1)))
    return on


def _striped(*lines):
    """A striped cotton: each line (at, half width, colour, how strong), across a repeat of 2.4."""
    def on(p):
        for at, w, c, much in lines: p.lay(tone(c), step(np.abs((p.wx + 48 - at + 1.2) % 2.4 - 1.2), w + .07, w - .07) * much)
    return on


def _news(p) -> None:
    """A newspaper: a black headline, columns, a grey photograph."""
    p.lay('#8c7c56', p.patches(.4, 9, 'foxed', edge=.5) * .35)
    p.lay('#34332e', p.box(1, 1, p.w * .62, 3.4, .1) * .75), p.lay('#6f6e66', p.box(p.w * .66, 1, p.w - 1, p.h * .42, .2) * .8), p.lift(p.disc(p.w * .82, p.h * .24, 1.8, 1) * .12)
    m = np.maximum(p.box(1, 4.6, p.w * .62, p.h - 1, .1), p.box(1, p.h * .48, p.w - 1, p.h - 1, .1))
    p.lay('#45443d', m * p.every(1.3, .55, 'x', .4) * (1 - p.every(6, .8, 'y')) * .55), p.lift(-p.box(p.w / 2 - .4, 0, p.w / 2 + .4, p.h, .4) * .06)


def bowl(s: Thing, x, y, z, r: float = 1.3, h: float = 1.1, c: str = '#8f9c97', inner: str = '#a9aaa0', tip: float = 0, turn: float = 0, n: int = 8) -> None:
    """A rice bowl; tipped over if {@code tip}."""
    with s.turned(('z', tip, (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(x, y, z)):
        out = [ring(0, 0, 0, r * .45, n=n), ring(0, h * .22, 0, r * .5, n=n), ring(0, h * .6, 0, r * .86, n=n), ring(0, h, 0, r, n=n)]
        s.loft(out, f'glazed:{c}', on=lambda p: p.lay('#4f6474', step(np.abs(p.wy - h * .8), .16, .06) * .7), foot=f'glazed:{c}' if tip else None)
        s.loft([ring(0, h * .3, 0, r * .4, n=n), ring(0, h, 0, r - .06, n=n)], f'glazed:{inner}', inside=True), s.face(ring(0, h * .3, 0, r * .4, n=n)[::-1], f'glazed:{inner}', lambda p: p.lay('#4a3c2a', .5))


def teapot(s: Thing, x, y, z, c: str = '#6b4a3c', turn: float = 0) -> None:
    """A small brown pot with its handle out to one side."""
    m = f'glazed:{c}'
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.loft([ring(0, 0, 0, .95, n=8), ring(0, .5, 0, 1.45, n=8), ring(0, 1.3, 0, 1.4, n=8), ring(0, 1.8, 0, .85, n=8)], m, top=m)
        s.cyl('y', (0, 0), .8, 1.8, 2, m, sides=8, caps=(False, True)), s.cyl('y', (0, 0), .28, 2, 2.4, m, sides=5, caps=(False, True))
        s.cyl('x', (1.1, 0), .32, 1.3, 3.1, m, sides=5, r2=.42), s.tube([(0, .9, -1.3), (0, 1.3, -1.9), (0, 1.8, -2.2)], .24, m, sides=4)
        s.shade((-1, .1, -1), (1, 1.6, 1))


@makes('low_table')
def low_table(k):
    looks(k, 'low_table', {'': [_chabudai(0), _chabudai(1), _kotatsu()]})
    k.shape('low_table', [(1, 0, 1, 15, 6, 15)])


def _chabudai(n: int) -> Solid:
    """The round table a family sat about, its varnish ringed by cups. Tea for two; or a last supper with the paper."""
    s = Thing(f'low_table{n}')
    wood = 'veneer:#6b4a34'

    def top(p):
        for x, y in ((14, 10), (30, 26), (12, 30), (33, 14)): p.lay('#b39a74', np.clip(p.disc(x, y, 2.2, .4) - p.disc(x, y, 1.6, .4), 0, 1) * .4)
        r = np.hypot(p.x - p.w / 2, p.y - p.h / 2)
        p.lift(-step(np.abs(r - p.w * .44), .8, .3) * .1), p.lay('#a48c69', step(p.cloud(10, 'dry', octaves=4), .62, .8) * .28), scratch(p, 18, 32, 27, 30, '#b39a74', .5, .5)
        dust(p, (9, 6, 19, 15), much=.3)
    s.cyl('y', (8, 8), 7.3, 5.1, 5.9, wood, sides=14, cap=top, on=lambda p: p.lift(p.box(-1, 0, p.around + 1, .7, .2) * .1), caps=(True, True))
    for a in range(4):
        with s.turned(('y', 90 * a, (8, 0, 8))):
            s.box((4.7, 4, 3.7), (11.3, 5.1, 4.3), wood, skip=('up', 'west', 'east'))
            s.prism('y', rounded(3.2, 3.2, 4.8, 4.8, .5), 0, 5.1, 'veneer_up:#5f4230', caps=(False, False))
    y = 5.9
    if n == 0:
        s.cyl('y', (6.6, 6.8), 2.7, y, y + .35, 'glazed:#5a3a30', sides=10, caps=(False, True), cap=lambda p: (p.lift(-(p.disc(p.w / 2, p.h / 2, p.w * .47) - p.disc(p.w / 2, p.h / 2, p.w * .42)) * -.1), dust(p, much=.4)))
        teapot(s, 6.8, y + .35, 6.6, turn=35), mug(s, 10.6, y, 10.4, '#8d9a90', .62, 1.3), mug(s, 11.8, y, 6, '#7a8c94', .62, 1.3, lying=True, turn=50)
        s.cyl('y', (5, 11.4), 1.1, y, y + .5, 'glazed:#7f8a86', sides=8, caps=(False, True), cap=lambda p: (p.lay('#4b4a44', p.disc(p.w / 2, p.h / 2, p.w * .36)), p.lay('#c2b48c', p.box(p.w * .4, p.h * .35, p.w * .8, p.h * .35 + .8, .1))))
        s.cyl('y', (4.2, 7.6), .75, y, y + .9, 'plastic:#8a5f38', sides=6, r2=.55, caps=(False, True)), s.cyl('y', (3.6, 9), .7, y, y + .8, 'plastic:#7d5a3a', sides=6, r2=.5, caps=(False, True))
    else:
        with s.turned(('y', -14, (8, 0, 8))): s.quad([(8.4, y + .1, 5), (8.4, y + .3, 9.6), (14, y + .12, 9.4), (13.8, y + .5, 5.2)], 'paper', on=_news, both=True, detail=2)
        bowl(s, 5.6, y, 5.4), bowl(s, 4.6, y, 9.4, 1.2, 1, '#6b4a3c', '#4a3630'), s.cyl('y', (8, 11), 1.7, y, y + .3, 'glazed:#a4a79c', sides=9, caps=(False, True), r2=1.9, cap=lambda p: (p.lay('#5d7486', (p.disc(p.w / 2, p.h / 2, p.w * .46) - p.disc(p.w / 2, p.h / 2, p.w * .38)) * .6), p.lay('#5a4a34', p.disc(p.w * .55, p.h * .5, 1.4, 1) * .5)))
        bowl(s, 11.6, y + 1.05, 11.6, 1.2, 1, tip=180, turn=20)
        for i, a in enumerate((24, 31)):
            with s.turned(('y', a, (0, 0, 0)), move=(6.4 + i * .8, y + .02 + i * .1, 8 - i * .5)): s.box((-2, 0, -.12), (2, .22, .12), 'glazed:#6e3a32', skip=('down',))
        bottle(s, (10.6, y, 3.8), '#5f4a30', 4.2, .75, label_='#b9b39c')
    return s


def _kotatsu() -> Solid:
    """The heated table with its quilt: square, the cloth out over the floor all round in slack folds, a board on top."""
    s = Thing('low_table2')
    base, top_y = '#6b5450', 5.75
    wave = lambda t: np.cos((t - 8) * math.pi / 3.1)

    def body(x, y, z):
        a, b = np.abs(x - 8), np.abs(z - 8)
        h = np.clip(1 - y / top_y, 0, 1)
        return (a ** 7 + b ** 7) ** (1 / 7) - 6 - 1.75 * h ** 1.8 - .34 * h * wave(np.where(a > b, z, x)) + np.where(y > 5.2, (y - 5.2) * 2, 0)

    def round_(y, half, much):
        out = []
        for i, (x, z) in enumerate(rounded(-1, -1, 1, 1, .16)):
            out.append((x, z))
            if i % 2: out += [((q * f, 1), (-1, q * f), (-q * f, -1), (1, -q * f))[i // 2] for q, f in ((.42, 1), (0, 1), (-.42, 1))]
        k = lambda x, z: half + much * float(wave((z if abs(x) > abs(z) else x) * half + 8))
        return [(8 + x * k(x, z), y, 8 + z * k(x, z)) for x, z in out]

    def quilt(p):
        cloth(p, base, 61, .06, .12)
        side = np.abs(p.wx - 8) > np.abs(p.wz - 8)
        t = np.where(side, p.wz, p.wx) + 40                             # round the table, and down it
        for v, much in ((t, .42), (p.wy * 1.05 + 41.2, .36)):
            p.lay(tone('#a3957a'), step(np.abs(v % 4.2 - 2.1), .42, .28) * much), p.lay(tone('#43504f'), step(np.abs((v + 1.5) % 4.2 - 2.1), .22, .1) * much)
        p.lift(-step(np.abs(p.wy - .75), .16, .05) * .08)
    with s.smooth(body):
        s.loft([round_(.02, 7.75, .32), round_(2.3, 6.68, .18), round_(4.9, 6.08, 0), round_(top_y - .1, 5.8, 0)], f'soft:{base}', quilt)
    s.box((2.35, 5.2, 2.35), (13.65, 5.66, 13.65), f'soft:{base}', skip=('down',), hollow=True)
    s.shade((2.8, .1, 2.8), (13.2, 5, 13.2))

    def top(p):
        p.lift(-(1 - p.box(1.2, 1.2, p.w - 1.2, p.h - 1.2, .4)) * .1), p.lay('#b39a74', np.clip(p.disc(20, 9, 2.2, .4) - p.disc(20, 9, 1.6, .4), 0, 1) * .4), dust(p, (4, 14, 13, 22), much=.4)
    s.box((1.9, 5.7, 1.9), (14.1, 6.5, 14.1), 'veneer:#7f5f42', {'up': top})
    bowl(s, 5.6, 6.5, 6.2, 1.9, 1.3, '#7a5c44', '#5f4735', n=7)
    for x, z in ((5.1, 5.8), (6.3, 6.4), (5.4, 7)): s.cyl('y', (x, z), .8, 7, 7.9, 'plastic:#7f5c3a', sides=6, r2=.5, caps=(False, True))
    mug(s, 10.8, 6.5, 9.8, '#8d9a90', .62, 1.3, 40)
    with s.turned(('y', 28, (0, 0, 0)), move=(10.4, 6.5, 5)): s.box((-.7, 0, -2), (.7, .5, 2), 'plastic:#4a4f50', {'up': lambda p: [p.lay(tone('grey'), p.box(.7 + i * .8, 1 + j * 1.2, 1.2 + i * .8, 1.7 + j * 1.2, .1)) for i in range(2) for j in range(5)]}, skip=('down',), detail=2)
    return s


def _burst(s: Thing, q, deep: float, key: str, tint: str = '#4d5a57') -> None:
    """A picture tube with its face knocked in: what is left of thick grey glass round a jagged hole, its broken edge pale; behind it the
    black funnel, and at its end the neck with the gun."""
    q = [np.array(c, float) for c in q]                                 # top left, bottom left, bottom right, top right
    r = np.random.default_rng(seed_of('burst', key))
    n = 11
    hole = [(.5 + .02 + math.cos(a) * w, .5 + math.sin(a) * w) for a, w in ((2 * math.pi * (i + .6 * r.random()) / n, (.27 if i % 2 else .42) + .07 * r.random()) for i in range(n))]

    def glass(size, back):
        def on(p):
            pts = lambda k: [(p.w * (.5 + (x - .5) * k), p.h * (.5 + (y - .5) * k)) for x, y in hole]
            fill = lambda k: p.draw(lambda d, at: d.polygon([at(*c) for c in pts(k)], fill=255))
            p.fill(tone('#8b9c95' if back else tint), .5)
            if not back:
                p.lift(-step(np.hypot((p.x / p.w - .5) * 1.9, (p.y / p.h - .5) * 1.9), .75, 1.25) * .1), p.lay('#8fa29b', p.box(p.w * .08, p.h * .08, p.w * .2, p.h * .3, .8) * .35)
                for i, (x, y) in enumerate(pts(1)):
                    if i % 2 == 0: scratch(p, x, y, p.w / 2 + (x - p.w / 2) * (1.5 + .5 * r.random()), p.h / 2 + (y - p.h / 2) * (1.4 + .4 * r.random()), '#a9b7b0', .45, .6)
                p.lay(tone('#a9bab2'), np.clip(fill(1.07) - fill(1), 0, 1) * .8), p.lay(DUST, step(p.y / p.h + (p.cloud(9, 'film', octaves=3) - .5) * .5, .6, 1.1) * .4, .5)
            p.cut(fill(size))
        return on
    into = np.cross(q[1] - q[0], q[3] - q[0])
    into = -into / np.linalg.norm(into)
    s.quad(q, 'void', on=glass(1, False), detail=2, name='tube')
    s.quad([c + into * .3 for c in q], 'void', on=glass(.93, True), detail=2, name='tube glass')
    mid = sum(q) / 4
    far = [mid + (c - mid) * .3 + into * deep for c in q]
    coat = lambda p: (p.fill(Tone('#121516', '#1d2122', '#2a2f30', '#3a4040'), .5), p.lift((p.cloud(6, 'coat', octaves=2) - .5) * .08))
    s.loft([[c + into * .34 for c in q], far], 'void', coat, inside=True), s.face(far, 'void', lambda p: (p.fill(tone('#15191a')), p.lay(tone('#4e4438'), p.disc(p.w / 2, p.h / 2, 2.6, .3)), p.lift(-p.disc(p.w / 2, p.h / 2, 1.5, .3) * .2)), detail=2)


@makes('tv_old')
def tv_old(k):
    looks(k, 'tv_old', {'': [_television(0), _television(1)]})
    k.shape('tv_old', [(1, 0, 4, 15, 14, 15)])


def _television(n: int) -> Solid:
    """A television on its stand. One of the 1970s in a wooden case with two dials, its aerial spread, a wooden doll on it; one of the 1990s,
    grey, its glass knocked in."""
    s = Thing(f'tv_old{n}')
    stand = ('veneer:#5f4735', 'office:#4e5455')[n]
    for x in (1.4, 13.8): s.box((x, 0, 5.2), (x + .8, 4.2, 14.6), stand)
    s.box((1, 4.2, 4.6), (15, 4.9, 15), stand, {'up': dust}), s.box((2.2, .6, 5.6), (13.8, 1.1, 14.4), stand, {'up': dust})
    s.quad([(2.2, 4.2, 14.5), (2.2, .6, 14.5), (13.8, .6, 14.5), (13.8, 4.2, 14.5)], 'void', both=True)
    # the recorder, a cassette half out of it, two more beside
    with s.turned(('y', (0, -5)[n], (8, 0, 9))): s.box((4.6, 1.1, 5.9), (11.8, 2.8, 12.6), 'plastic:#3b4041', {'north': lambda p: (p.lay('#101314', p.box(1.4, 1, p.w * .52, 2.8, .1)), p.lay('#2f4a44', p.box(p.w * .6, 1, p.w - 1.4, 2.2, .1)), [p.lay(tone('silver'), p.box(p.w * .6 + i * 2, 2.8, p.w * .6 + 1.2 + i * 2, 3.4, .1)) for i in range(4)]), 'up': dust}, detail=2)
    s.box((8.6, 1.75, 4.9), (11, 2.35, 6), 'plastic:#26292a')
    tape = lambda p: (p.lay(tone('cream'), p.box(1, 1, p.w - 1, p.h - 1, .1) * .8), p.lay('#8a4a3e', p.box(1, 1, p.w * .4, p.h - 1, .1) * .6))
    with s.turned(('y', 24, (0, 0, 0)), move=(3.8, 0, 2.6)): s.box((-1.6, 0, -.9), (1.6, .5, .9), 'plastic:#2b2f30', {'up': tape}, skip=('down',), detail=2)
    y = 4.9
    if n == 0:
        case = 'veneer:#6f5138'
        with s.turned(('y', 3, (8, 0, 9))):
            for x in (2.6, 12.2): s.box((x, y, 5.6), (x + 1.2, y + .5, 12.4), 'plastic:dark', skip=('up', 'down'))
            y += .5
            z0 = 4.6
            for lo, hi in (((1.6, y, z0), (14.4, y + .9, 6.4)), ((1.6, y + 8, z0), (14.4, y + 8.9, 6.4)), ((13.5, y + .9, z0), (14.4, y + 8, 6.4)), ((1.6, y + .9, z0), (2.3, y + 8, 6.4))): s.box(lo, hi, case, {'up': dust} if hi[1] > y + 8.5 else None)

            def dials(p):                                               # channel, band, slider, the cloth of the speaker
                for q, r in ((3.6, 2.5), (10, 2.1)):
                    p.lay(tone('silver'), p.disc(p.w / 2, q, r, .3) * .8), [p.lay('#2a2c2b', p.disc(p.w / 2 + (r - .5) * math.cos(a), q + (r - .5) * math.sin(a), .25, .2)) for a in np.arange(0, 6.2, .7)]
                vent(p, 1.2, 14.6, p.w - 1.2, p.h - 2.6, 1.6, 'y', .16), p.lay(tone('#a08a55'), p.box(1.2, p.h - 2, p.w - 1.2, p.h - 1.2, .1) * .8)
            s.box((2.3, y + .9, 5), (5.3, y + 8, 6.4), 'plastic:#4a453c', {'north': dials}, skip=('up', 'down', 'south', 'west'))
            for q, r in ((y + 6.2, .75), (y + 3, .6)): s.cyl('z', (3.8, q), r, 4.2, 5, 'plastic:#2c2e2d', sides=8, caps=(True, False), cap=lambda p: p.lay(tone('silver'), p.box(p.w / 2 - .4, 0, p.w / 2 + .4, p.h, .1) * .7))
            q = [(13.5, y + 8, 5.5), (13.5, y + .9, 5.5), (5.3, y + .9, 5.5), (5.3, y + 8, 5.5)]
            s.quad(q, 'void', on=_tube, detail=2)
            s.box((13.1, y + .9, 5.1), (13.5, y + 8, 5.5), 'plastic:#2c2e2d', skip=('up', 'down', 'south')), s.box((5.3, y + .9, 5.1), (5.7, y + 8, 5.5), 'plastic:#2c2e2d', skip=('up', 'down', 'south'))
            s.box((5.7, y + .9, 5.1), (13.1, y + 1.3, 5.5), 'plastic:#2c2e2d', skip=('west', 'east', 'south')), s.box((5.7, y + 7.6, 5.1), (13.1, y + 8, 5.5), 'plastic:#2c2e2d', skip=('west', 'east', 'south', 'up'))
            s.box((1.7, y + .1, 6.4), (14.3, y + 8.8, 11), case, {'up': lambda p: dust(p, (10, 2, 20, 8)), 'side': lambda p: vent(p, p.w - 6, 4, p.w - 1.4, p.h - 4, 1.8)}, skip=('north', 'down'))
            _back(s, (2.4, y + .4, 13.6, y + 8.4), (4.6, y + 1.2, 11.4, y + 7), 11, 14.2)
            # the aerial, and the doll
            s.prism('y', rounded(9, 8, 12.4, 10.6, .7), y + 8.9, y + 9.7, 'plastic:#35393a')
            s.tube([(10.4, y + 9.6, 9.3), (6.4, y + 16.4, 8.4)], .13, 'chrome', sides=3), s.tube([(11, y + 9.6, 9.3), (15.2, y + 14.6, 10.8), (15.9, y + 14.2, 11)], .13, 'chrome', sides=3)
            s.quad([(3, y + 8.96, 6.6), (3, y + 8.96, 10), (7, y + 8.96, 10), (7, y + 8.96, 6.6)], 'soft:#b7af98', on=lambda p: (p.cut(1 - step(np.hypot(p.x - p.w / 2, p.y - p.h / 2) - p.w * .43 + np.cos(np.arctan2(p.y - p.h / 2, p.x - p.w / 2) * 10) * .6, .5, .2)), p.lift(-p.every(1.6, .5, 'x') * p.every(1.6, .5, 'y') * .2)), detail=2)
            s.cyl('y', (5, 8.4), .62, y + 9, y + 11.4, 'veneer_up:#b39a72', sides=8, r2=.5, caps=(False, False), on=lambda p: (p.lay('#8a463c', np.maximum(p.box(-1, 1, p.around + 1, 1.8, .1), p.box(-1, p.h - 1.4, p.around + 1, p.h - .6, .1)) * .7), p.lay('#4f6a55', p.box(p.w * 3, 2, p.w * 5, 3.2, .1) * .6)))
            s.cyl('y', (5, 8.4), .8, y + 11.4, y + 12.6, 'veneer_up:#b39a72', sides=8, r2=.72, caps=(True, True), on=lambda p: (p.lay('#241f1b', p.box(-1, -1, p.around + 1, .8, .1)), [p.lay('#241f1b', p.disc(p.w * 6 + q, 1.4, .3, .2)) for q in (-.5, .5)]), cap=lambda p: p.lay('#241f1b', .92))
    else:
        case = 'plastic:#5b6160'
        with s.turned(('y', -9, (8, 0, 9)), ('x', 0, (0, 0, 0))):
            z0 = 4.8
            for lo, hi in (((1.4, y, z0), (14.6, y + 1.9, 6.8)), ((1.4, y + 8.7, z0), (14.6, y + 9.4, 6.8)), ((13.8, y + 1.9, z0), (14.6, y + 8.7, 6.8)), ((1.4, y + 1.9, z0), (2.2, y + 8.7, 6.8))):
                s.box(lo, hi, case, {'north': (lambda p: (p.lay('#15181a', p.box(p.w * .34, 1, p.w * .66, 2.2, .1)), [p.lay(tone('grey'), p.box(2 + i * 2, 1.4, 3.2 + i * 2, 2, .1)) for i in range(3)], p.lay('#8a463c', p.disc(p.w - 2.4, 1.7, .5)), p.lay(tone('silver'), p.box(p.w / 2 - 2, 2.7, p.w / 2 + 2, 3.3, .1) * .7))) if hi[1] < y + 2 else None, 'up': dust if hi[1] > y + 9 else None})
            q = [(13.8, y + 8.7, 5.6), (13.8, y + 1.9, 5.6), (2.2, y + 1.9, 5.6), (2.2, y + 8.7, 5.6)]
            _burst(s, q, 3.7, 'tv', '#55605d')
            s.box((1.7, y + .2, 6.8), (14.3, y + 9.2, 9.4), case, {'up': lambda p: (vent(p, 4, 1.4, p.w - 4, p.h - 1, 2, 'x', .18), dust(p, much=.5)), 'side': lambda p: vent(p, 1, 3, p.w - 1, p.h - 5, 1.8)}, skip=('north', 'down'), hollow=True)
            _back(s, (2.6, y + .6, 13.4, y + 8.8), (4.8, y + 1.4, 11.2, y + 6.6), 9.4, 14, case)
    s.tube([(8, y + 2, 13.6), (9.6, y - .6, 14.9), (10, 2, 15.3), (11.8, .22, 15.2), (13.6, .22, 13.8), (15.2, .22, 14.2)], .19, 'rubber', sides=3, ends=False), s.box((15, .02, 13.9), (15.9, .5, 14.6), 'rubber', skip=('down',))
    return s


def _tube(p) -> None:
    """A dead picture tube: grey-green, bulging, the window of the room in it, dust from below."""
    screen(p, .2, .2, p.w - .2, p.h - .2, '#2d3634')
    p.lift(-step(np.hypot((p.x / p.w - .5) * 1.9, (p.y / p.h - .5) * 1.9), .75, 1.25) * .12)
    p.lay('#8fa29b', p.box(p.w * .16, p.h * .14, p.w * .36, p.h * .42, .8) * (1 - p.box(p.w * .25, 0, p.w * .27, p.h)) * .3)
    p.lay(DUST, step(p.y / p.h + (p.cloud(9, 'film', octaves=3) - .5) * .5, .5, 1.1) * .42, .5)
    scratch(p, p.w * .5, p.h * .62, p.w * .7, p.h * .52, '#9aa8a1', .5, .3)


def _back(s: Thing, a, b, z0, z1, m: str = 'plastic:#4b4740') -> None:
    """The hump a picture tube needs behind it, with its slots and its plate."""
    box = lambda q, z: [(q[0], q[1], z), (q[2], q[1], z), (q[2], q[3], z), (q[0], q[3], z)]
    s.loft([box(a, z0), box(b, z1)], m, on=lambda p: p.lift(-p.box(2, 1.6, p.w - 2, p.h - 1.4) * p.every(2, .9, 'y') * .13), top=m, cap=lambda p: (p.lift(-p.box(1, 1, p.w - 1, p.h - 5) * p.every(2, .9, 'y') * .14), label(p, 1.4, p.h - 4, 6, p.h - 1, 'white', 'dark', 2)))
    s.shade((b[0], b[1], z0), (b[2], b[3], z1 - .3))


@makes('tansu')
def tansu(k):
    looks(k, 'tansu', {'': [_chest(n) for n in range(3)]})
    k.shape('tansu', [(0, 0, 5, 16, 16, 16)])
    k.show('tansu three', *[('tansu[facing=north]', x, y, 0) for x in range(3) for y in range(1 + x % 2)])


def _iron_plate(p, xs, y, lock=None) -> None:
    """Black iron on a drawer, four texels to a sixteenth: plates the handles hang from, a round lock, shoes on its corners."""
    ink = Tone('#1f1f1e', '#2f2f2d', '#484742', of='iron')
    def plate(m, t=.5):
        p.lift(-np.clip(p.shift(m, 1, 1) - m, 0, 1) * .12), p.lay(ink, m, t), p.lift(np.clip(m - p.shift(m, 1, 1), 0, 1) * .1)
    for x in xs:
        for a in (-5.4, 5.4): plate(np.maximum(p.disc(x + a, y, 2.1, .3), p.box(x + a - .7, y - 2.8, x + a + .7, y + 2.8, .2)))
    if lock: plate(np.maximum(p.disc(lock, y - 1, 5, .3), p.box(lock - 1.4, y - 7, lock + 1.4, y + 5, .3)), .55), p.lay('#0e0f0f', np.maximum(p.disc(lock, y - 1.6, 1, .2), p.box(lock - .5, y - 1.6, lock + .5, y + 1.6, .1)))
    for x, a in ((0, 1), (p.w, -1)):
        for yy, b in ((0, 1), (p.h, -1)):
            q = lambda u, v: p.box(min(x, x + a * u), min(yy, yy + b * v), max(x, x + a * u), max(yy, yy + b * v), .2)
            plate(np.maximum(q(6, 1.8), q(1.8, 6)))


def _chest(n: int) -> Solid:
    """A chest of drawers for a family's best clothes, bound in iron. Gone through: a drawer out with a sleeve over its edge; a small one
    missing; or with sliding doors above, one pushed back."""
    s = Thing(f'tansu{n}', along='y')
    c = ('#6f5139', '#7a5a3e', '#8f795a')[n]
    side, front = f'boards_up:{c}', f'veneer:{c}'
    z = 5.6

    def hollow(p):                                                      # the frame between the drawers, dark where one is out
        if n == 0: p.lay('#141210', p.box(1.4, (16 - 10.2) * 2, p.w - 1.4, (16 - 5.9) * 2, .2))
        if n == 1: p.lay('#141210', p.box(1.4, 2, p.w / 2 - .6, (16 - 10.8) * 2, .2))
        if n == 2: p.lay('#141210', p.box(1.4, 1.4, p.w - 1.4, (16 - 8) * 2, .2))
    s.box((.4, 0, z), (15.6, 16, 15.8), {'south': 'veneer:#8a7a5f', 'all': side}, {'north': hollow, 'west': lambda p: p.lift(-p.box(p.w - 1.4, 0, p.w - .7, p.h, .2) * .1), 'south': lambda p: (frame(p, 1.4, 1, p.w - 1.4, p.h - 1, .7, .08), p.lay(GRIME, step(p.y / p.h + (p.cloud(12, 'damp', octaves=3) - .5) * .7, .72, 1.2) * .3))}, skip=('up', 'down'))
    with s.only(up=False): s.box((0, 15.2, 4.6), (16, 16, 16), front, {'up': lambda p: dust(p, (4, 5, 14, 16), much=.5), 'north': lambda p: [p.lay('#2d2d2b', p.box(x, 0, x + 3, p.h, .1) * .9) for x in (0, p.w - 3)]})
    with s.only(down=False): s.box((.2, 0, 4.9), (15.8, .8, 15.9), front, skip=('down',))

    def bar(x, y, zz):                                                  # a handle: drawn round, hanging a little off
        s.tube([(x - 1.35, y + .3, zz + .05), (x - 1.35, y - .5, zz - .4), (x - .6, y - .95, zz - .45), (x + .6, y - .95, zz - .45), (x + 1.35, y - .5, zz - .4), (x + 1.35, y + .3, zz + .05)], .16, 'iron', sides=3, ends=False)
    def drawer(x0, x1, y0, y1, out=0.0, fill=None, tip=0, two=True):
        w = (x1 - x0) * 4
        xs = (w * .24, w * .76) if two else (w / 2,)
        _pull(s, x0, x1, y0, y1, z, out, front, lambda p: _iron_plate(p, xs, p.h * .42, w / 2 if two else None), lambda q: [bar(x1 - x / 4, y1 - (y1 - y0) * .42, q) for x in xs], fill, 'veneer:#a08c69', tip=tip, detail=2)
    lining = lambda p: (p.lay(tone('cream'), .5), p.lay('#5b6b5e', p.box(2, 1, p.w * .6, p.h - 1, 1) * .7), p.lay('#7a4a45', p.box(p.w * .62, 1, p.w - 1, p.h - 1, 1) * .7), p.lift((p.cloud(4, 'folded', octaves=2) - .5) * .18))
    if n == 0:
        drawer(.9, 15.1, 1.1, 5.4), drawer(.9, 15.1, 5.9, 10.2, 4.6, (2.8, 'soft:#8f8a78', lining), -3), drawer(.9, 7.8, 10.7, 14.9, two=False), drawer(8.2, 15.1, 10.7, 14.9, two=False)
        silk = lambda p: (p.lay(tone('#6a4a55'), .75), p.lay('#a59a86', step(np.hypot((p.wx * 1.3 + p.wy * .7) % 3 - 1.5, (p.wy + 40) % 3 - 1.5), .7, .45) * .5), p.lay(tone('#6a4a55'), p.box(0, p.h - 1.4, p.w, p.h, .1), .75))
        q = [((x, 9.5, 1.9), (x - .1, 10.1, .5), (x + .1, 7.4 - d, .1 + d * .06), (x + .3, 3.4 - d, .4)) for x, d in ((8.2, 0), (9.6, .7), (11, .2), (12.2, 1.2))]
        for a, b in zip(q, q[1:]):
            for i in range(3): s.skin(b[i], b[i + 1], a[i + 1], a[i], 'soft:#6a4a55', silk, both=True)
    if n == 1:
        drawer(.9, 15.1, 1.1, 5.4, 1.9, (2.6, 'soft:#8f8a78', lining)), drawer(.9, 15.1, 5.9, 10.2), drawer(.9, 7.8, 10.7, 14.9, two=False)
        with s.turned(('y', 14, (0, 0, 0)), move=(10.8, 10.9, 9)): s.box((-2, 0, -2), (2, 1, 2), 'board:#9c8d6c', loose=True)
    if n == 2:
        drawer(.9, 15.1, 1.1, 4.3), drawer(.9, 15.1, 4.6, 7.8, .8)
        rail = lambda p: (panel(p, 2.4, 2, p.w - 2.4, p.h - 2, up=-.07), p.lay('#2d2d2b', p.disc(p.w - 3, p.h / 2, 1.3, .3)), p.lift(-p.disc(p.w - 3, p.h / 2, .8, .3) * .1), [p.lift(-p.box(2.4, y, p.w - 2.4, y + .6, .1) * .1) for y in (p.h * .36, p.h * .66)])
        s.box((7.9, 8.2, 5), (15.1, 14.9, 5.5), front, {'north': rail}, skip=('south',)), s.box((3, 8.2, 5.52), (10.2, 14.9, 6), front, {'north': rail}, skip=('south',), keep=True)
        for y in (8, 14.9): s.box((.7, y, 4.8), (15.3, y + .25, 5.6), front, skip=('south',))
    return s


# The shoes by the door


def shoe(s: Thing, x, y, z, turn: float, c: str = '#8a8a7c', kind: str = 'canvas', tip: float = 0) -> None:
    """One shoe, its toe to the north: canvas with a pale sole, a leather one, or a rubber boot."""
    m = {'canvas': f'soft:{c}', 'leather': f'hide:{c}', 'boot': f'plastic:{c}'}[kind]
    with s.turned(('z', tip, (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-.68, 0, -2.3), (.68, .35, 1.7), 'plastic:#b5ae97' if kind == 'canvas' else 'rubber', skip=('down',), loose=True)
        up = {'canvas': [(.35, -2.2), (.95, -2), (1.15, -1), (1.7, .1), (1.7, 1.6), (.35, 1.6)], 'leather': [(.35, -2.25), (.8, -2.1), (1.1, -.8), (1.6, .3), (1.8, 1.6), (.35, 1.6)], 'boot': [(.35, -2.2), (1.1, -2), (1.5, -.6), (1.7, -.2), (1.7, 1.6), (.35, 1.6)]}[kind]
        s.prism('x', up, -.6, .6, m, on=lambda p: (p.lay(tone('cream'), p.box(p.w * .3, 0, p.w * .7, p.h, .2) * p.every(1.5, .7, 'y') * .7) if kind == 'canvas' and p.w > 1.5 else None))
        if kind == 'boot': s.cyl('y', (0, .7), .85, 1.6, 5, m, sides=6, r2=.98, caps=(False, True), cap=lambda p: p.lay('#141718', p.disc(p.w / 2, p.h / 2, p.w * .38)))
        elif kind: s.face([(-.42, 1.8, 1.4), (.42, 1.8, 1.4), (.42, 1.8, .2), (-.42, 1.8, .2)] if kind == 'canvas' else [(-.42, 1.88, 1.5), (.42, 1.88, 1.5), (.42, 1.74, .4), (-.42, 1.74, .4)], 'void')


@makes('shoe_rack')
def shoe_rack(k):
    looks(k, 'shoe_rack', {'': [_getabako(0), _getabako(1)]})
    k.shape('shoe_rack', [(0, 0, 6, 16, 14, 16)])


def _getabako(n: int) -> Solid:
    """The cupboard in the hall: slatted doors, shoes behind them and below, a vase whose flowers dried."""
    s = Thing(f'shoe_rack{n}')
    c = ('#7f6548', '#8a7859')[n]
    wood, up = f'veneer:{c}', f'veneer_up:{c}'
    for x in (.3, 14.9): s.box((x, 0, 6), (x + .8, 13.2, 15.7), up, skip=('up', 'down'))
    s.box((0, 13.2, 5.4), (16, 14, 16), wood, {'up': lambda p: dust(p, (4, 5, 12, 13), much=.5)})
    s.box((1.1, 0, 15), (14.9, 13.2, 15.6), 'veneer:#9a8968', {'north': lambda p: p.lift(-.08)}, skip=('up', 'down', 'west', 'east'))
    for y in (1.2, 5, 9): s.box((1.1, y, 6.6), (14.9, y + .5, 15), wood, {'up': lambda p: dust(p, much=.4)}, skip=('west', 'east'))
    s.box((1.1, 0, 7), (14.9, 1.2, 7.5), wood, skip=('west', 'east', 'up', 'down', 'south'))
    s.box((7.6, 1.7, 6.2), (8.4, 13.2, 15), up, skip=('up', 'down', 'south'))

    def louvre(p):
        p.lift(-p.box(2, 2, p.w - 2, p.h - 2) * p.every(2, .9, 'y') * .24), p.lift(p.box(2, 2, p.w - 2, p.h - 2) * p.every(2, .6, 'y', .9) * .07), seam(p, 2, p.h / 2, p.w - 2, p.h / 2, 2, -.03)
    door = lambda x0, x1: s.box((x0, 1.6, 5.7), (x1, 13, 6.2), up, {'north': louvre, 'south': louvre})
    knob = lambda x: s.cyl('z', (x, 7.4), .35, 5.2, 5.7, 'brass', sides=6, caps=(True, False))
    if n == 0:
        door(8.1, 11.4), knob(8.7)
        with s.turned(('y', -78, (14.9, 0, 5.9))): door(11.6, 14.9)
        door(4.6, 7.9), knob(7.3)
        with s.turned(('y', 20, (1.1, 0, 5.9)), ('z', -3, (1.1, 2, 0))): door(1.1, 4.4)
        shoe(s, 12.4, 5.5, 9.4, 4, '#6b7a80'), shoe(s, 14, 5.5, 9.6, -3, '#6b7a80'), shoe(s, 13, 1.7, 9.4, 0, '#3f3832', 'leather')
        s.loft([ring(3.4, 14, 11, .8, n=8), ring(3.4, 15.2, 11, 1.5, n=8), ring(3.4, 16.4, 11, 1.2, n=8), ring(3.4, 17.4, 11, .55, n=8), ring(3.4, 18, 11, .75, n=8)], 'glazed:#6f8580', on=lambda p: p.lay('#a9ab9c', step(p.wy, 16.4, 17.4) * .4), top='void')
        for a, h, t in ((10, 5, 20), (-14, 4.2, 80), (22, 3.6, 140)):
            with s.turned(('z', a, (3.4, 17.6, 11)), ('y', t, (3.4, 0, 11))): s.quad([(4.6, 17.6 + h, 11), (4.6, 17.6, 11), (2.2, 17.6, 11), (2.2, 17.6 + h, 11)], 'soft:#7a6a48', on=_dried, both=True, detail=2)
        shoe(s, 6, 0, 3.4, 24, '#4c3a30', 'leather'), shoe(s, 8.2, .1, 3.8, -38, '#4c3a30', 'leather', 84)
    else:                                                               # its doors gone: rows of shoes, boots before it, an umbrella
        for x, y, z, c_, kind in ((13.4, 9.5, 9.6, '#7a4a45', 'canvas'), (11.6, 9.5, 9.6, '#7a4a45', 'canvas'), (9.7, 9.5, 9.8, '#3f3832', 'leather'), (6.4, 9.5, 9.6, '#5f6f7a', 'canvas'), (13.6, 5.5, 9.8, '#4a3a30', 'leather'), (11.9, 5.5, 9.6, '#4a3a30', 'leather'), (3, 5.5, 9.6, '#8a8a7c', 'canvas'), (4.8, 5.5, 9.9, '#8a8a7c', 'canvas'), (6.2, 1.7, 9.6, '#5c4a3a', 'leather'), (10.2, 1.7, 9.8, '#6b6a58', 'canvas')): shoe(s, x, y, z, (x * 7) % 9 - 4, c_, kind)
        shoe(s, 11.8, 0, 3, 8, '#3d4f48', 'boot'), shoe(s, 13.9, .8, 3.4, 60, '#3d4f48', 'boot', 82)
        with s.turned(('z', -7, (1.6, 0, 4.8)), ('x', 9, (1.6, 0, 4.8))):
            s.cyl('y', (1.6, 4.8), .2, 0, 1, 'chrome', sides=4), s.cyl('y', (1.6, 4.8), .55, 1, 10.6, 'soft:#46535c', sides=6, r2=.8, on=lambda p: p.lift(-p.box(-1, 0, .8, p.h, .4) * .2)), s.cyl('y', (1.6, 4.8), .2, 10.6, 12.6, 'chrome', sides=4)
            s.tube([(1.6, 12.4, 4.8), (1.6, 14.4, 4.8), (2.2, 15, 4.8), (2.9, 14.6, 4.8), (2.9, 14, 4.8)], .32, 'veneer:#6a4b36', sides=4)
        _file_box_small(s, 11.4, 14, 11, 9), sheet(s, 5, 14, 10, 20, kind=1)
    return s


def _dried(p) -> None:
    """Dead flowers, cut out: stalks and hanging heads."""
    r, keep = p.rng('stalks'), np.zeros_like(p.x)
    for i in range(4):
        x, h, b = p.w * (.3 + .13 * i), p.h * (.55 + .4 * r.random()), (i - 1.5) * p.w * .1
        m = p.draw(lambda d, at: d.line([at(x, p.h), at(x + b * .4, p.h - h * .6), at(x + b * 1.4, p.h - h)], fill=255, width=4))
        q = step(np.hypot(p.x - x - b * 1.7, (p.y - p.h + h - 1) * .8), 1.5, 1.1)
        p.lay(tone(('#8a5f4a', '#9a8a5a')[i % 2]), q, .45 + (p.cloud(2, 'petal', octaves=2) - .5) * .5)
        keep = np.maximum(keep, np.maximum(m, q))
    p.cut(1 - step(keep, .3, .6))


# --- Homes: the kitchen ----------------------------------------------------------------------------------------------

DOORS = 'office:#a7a388'                                               # cream enamel of the seventies


def _cabinet(hole=None, open_=None) -> Thing:
    """What counter, sink and stove have in common, so that they join into one: plinth, body, a steel top with its upstand behind.
    {@code hole}: let into the top; {@code open_}: from where to where one looks into the cupboard."""
    s = Thing('kitchen', along='x', dirt=.9)
    with s.only(west=False): s.box((0, 1.6, 2.9), (.6, 12.8, 15.8), DOORS, {'west': lambda p: dent(p, p.w * .4, p.h * .7, 4, .05)}, only=('west',), hollow=True)
    with s.only(east=False): s.box((15.4, 1.6, 2.9), (16, 12.8, 15.8), DOORS, only=('east',), hollow=True)
    a, b = open_ or (16, 16)
    frame_ = lambda p: (p.lay(tone(DOORS[7:]), 1 - p.box(1, 1, p.w - 1, p.h - 1, .1), .42))
    for x0, x1 in ((0, a), (b, 16)):
        if x1 > x0: s.box((x0, 1.6, 2.9), (x1, 12.8, 15.8), 'void', {'north': frame_}, only=('north',), hollow=hole is not None)
    if open_:
        wood = 'veneer:#7f7058'
        deep = lambda p: p.lift(-.1 - .1 * p.box(-1, -1, p.w + 1, p.h * .5, 6))
        s.quad([(b, 12.8, 12), (b, 1.6, 12), (a, 1.6, 12), (a, 12.8, 12)], wood, on=deep), s.quad([(a, 12.8, 12), (a, 1.6, 12), (a, 1.6, 2.9), (a, 12.8, 2.9)], wood, on=deep), s.quad([(b, 12.8, 2.9), (b, 1.6, 2.9), (b, 1.6, 12), (b, 12.8, 12)], wood, on=deep)
        s.box((a, 1.6, 2.9), (b, 2.1, 12), wood, {'up': lambda p: dust(p, (4, 3, 13, 12), much=.4)}, only=('up', 'north')), s.box((a, 7.2, 5.4), (b, 7.7, 12), wood, {'up': dust}, only=('up', 'north', 'down')), s.shade((a, 1.6, 12.2), (b, 12.8, 15))
    s.box((0, 1.6, 3.2), (16, 12.8, 15.8), 'veneer:#8a7a5f', only=('south', 'down'), hollow=True)
    run(s, (0, 0, 4.4), (16, 1.6, 15.6), 'plastic:dark', skip=('up',))
    edge = lambda p: p.lift(-p.box(-1, p.h - .8, p.w + 1, p.h, .1) * .16)
    if hole is None: run(s, (0, 12.8, 1.8), (16, 14, 15.3), 'stainless', {'north': edge, 'up': lambda p: (dust(p, much=.3), p.lay('#7a6a4c', p.patches(.2, 9, 'grease', edge=.3) * .25))})
    else:
        x0, z0, x1, z1 = hole
        run(s, (0, 12.8, 1.8), (16, 14, z0), 'stainless', {'north': edge, 'up': lambda p: dust(p, much=.25)}, skip=('south',))
        run(s, (0, 12.8, z1), (16, 14, 15.3), 'stainless', {'up': lambda p: dust(p, much=.3)}, skip=('north',))
        with s.only(west=False): s.box((0, 12.8, z0), (.3, 14, z1), 'stainless', only=('west',))
        with s.only(east=False): s.box((15.7, 12.8, z0), (16, 14, z1), 'stainless', only=('east',))
        s.box((0, 12.8, z0), (x0, 14, z1), 'stainless', only=('up',)), s.box((x1, 12.8, z0), (16, 14, z1), 'stainless', only=('up',))
    run(s, (0, 12.8, 15.3), (16, 16, 16), 'stainless', {'north': lambda p: (p.lay('#7a6a4c', step(p.y / p.h + (p.cloud(9, 'splash', octaves=3) - .5) * .7, .6, 1.1) * .3), p.lay('#2f352f', p.box(-1, p.h - 5, p.w + 1, p.h - 3.6, .5) * .3))})
    return s


def _front(s: Thing, x0, x1, y0, y1, swing: float = 0, hinge: str = 'west', on=None) -> None:
    """A cupboard door with its folded edge for a handle; {@code swing}: open so many degrees."""
    def face(p):
        p.lift(-p.box(1.4, 1, p.w - 1.4, 2.6, .2) * .26), p.lift(p.box(1.4, 2.6, p.w - 1.4, 3.3, .1) * .1)
        p.lay(GRIME, step(p.y, 12, 3) * p.disc(p.w * (.75 if hinge == 'west' else .25), 3, 7, 5) * .35), p.lay('#6b5a3c', step(p.y / p.h + (p.cloud(8, 'foot', octaves=3) - .5) * .4, .88, 1.05) * .4)
        if on: on(p)
    def door(): s.box((x0, y0, 2.35), (x1, y1, 2.9), DOORS, {'north': face, 'south': lambda p: (frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .7, .08), p.lift(-.05))}, skip=() if swing else ('south',))
    if not swing: return door()
    with s.turned(('y', -swing if hinge == 'east' else swing, (x1 if hinge == 'east' else x0, 0, 2.9))): door()


@makes('kitchen_counter')
def kitchen_counter(k):
    looks(k, 'kitchen_counter', {'': [_counter(n) for n in range(3)]})
    k.shape('kitchen_counter', [(0, 0, 2, 16, 14, 16)])


def _counter(n: int) -> Solid:
    s = _cabinet(open_=(8.1, 15.6) if n == 0 else None)
    y = 14
    if n == 0:                                                          # a door left open on the pans; the plates still in their rack
        _front(s, .3, 7.8, 2, 12.4, 0), _front(s, 8.1, 15.7, 2, 12.4, 74, 'east')
        bowl(s, 13.4, 7.7, 7.4, 1.4, 1.1), bowl(s, 13.5, 8.3, 7.5, 1.4, 1.1, '#7a5648'), tin(s, (10, 7.7, 7), '#8a6a3c', 1, 2.6), bottle(s, (14.4, 2.1, 5), '#6b4a2c', 4.6, .8)
        s.cyl('y', (11, 6), 2.6, 2.1, 5, 'glazed:#7a4a3c', sides=10, caps=(False, True), cap=lambda p: (p.lift(-(p.disc(p.w / 2, p.h / 2, p.w * .46) - p.disc(p.w / 2, p.h / 2, p.w * .4)) * .15), p.lay('#2b2622', p.disc(p.w / 2, p.h / 2, 1.2))))
        wire = 'zinc'
        for x in (3, 12.2): s.tube([(x, y + .3, 5.6), (x, y + .3, 12.4), (x, y + 2.6, 12.8), (x, y + 2.6, 5.2), (x, y + .3, 5.6)], .16, wire, sides=3, ends=False)
        for z in (5.4, 12.6): s.tube([(3, y + 2.6, z), (12.2, y + 2.6, z)], .16, wire, sides=3, ends=False)
        s.box((2.6, y, 5), (12.6, y + .25, 13), 'plastic:#7d938a', {'up': lambda p: (p.lift(-p.box(1, 1, p.w - 1, p.h - 1) * .08), p.lay('#5a5440', p.patches(.4, 6, 'dregs', edge=.4) * .4))}, skip=('down',))
        for i, x in enumerate((4.6, 5.8, 7, 9.4)):
            with s.turned(('z', 9 + i * 2, (x, y + .3, 9))): s.cyl('x', (y + 2.6, 9), 2.4 - .3 * (i == 3), x - .14, x + .2, 'glazed:#a4a79c', sides=9, cap=lambda p: (p.lay('#5d7486', (p.disc(p.w / 2, p.h / 2, p.w * .46) - p.disc(p.w / 2, p.h / 2, p.w * .39)) * .7), p.lift(-p.disc(p.w / 2, p.h / 2, p.w * .3, .4) * .05)))
        bowl(s, 11, y + .3, 7.4, 1.3, 1.1, tip=180), bowl(s, 11, y + .3, 10.6, 1.3, 1.1, '#7a5648', tip=180)
        bottle(s, (14.4, y, 13.6), '#6b7a4c', 4, .8, label_='#b9b39c')
    if n == 1:                                                          # drawers; a board with its knife, the rice cooker
        fork = lambda p: (p.lift(-.05), [p.lay(tone('silver'), p.box(2 + i * 2.1, 2 + (i * 5) % 4, 3 + i * 2.1, p.h - 2, .1) * .8) for i in range(6)])
        face = lambda p: (p.lift(-p.box(1.4, 1, p.w - 1.4, 2.4, .2) * .26), p.lift(p.box(1.4, 2.4, p.w - 1.4, 3, .1) * .1), p.lay(GRIME, p.disc(p.w / 2, 3, 8, 6) * .3))
        for y0, y1, out in ((9.3, 12.4, 3.6), (5.7, 9, 0), (2, 5.4, .7)):
            _pull(s, .3, 7.8, y0, y1, 2.9, out, DOORS, face, None, (.5, 'plastic:#b0aa95', fork), 'plastic:#8f8a78')
        _front(s, 8.1, 15.7, 2, 12.4, 0, 'east', on=_calendar_card)
        with s.turned(('y', 8, (5, 0, 7))):
            s.box((1.6, y, 4.4), (8.4, y + .7, 9.2), 'veneer:#a4906b', {'up': lambda p: ([scratch(p, *q, '#6f5c40', .5, .6) for q in ((8, 3, 14, 8), (10, 2, 17, 7), (12, 5, 19, 9), (7, 6, 12, 10))], p.lay('#3f4a35', p.patches(.2, 6, 'mould', edge=.3) * .5))}, skip=('down',))
            with s.turned(('y', 21, (5, 0, 7))): s.box((2.6, y + .7, 6.6), (5.8, y + .85, 7.7), 'steel', {'up': lambda p: p.lay(BROWNED, p.patches(.45, 3, 'rust', edge=.3) * .8)}, skip=('down',)), s.box((5.8, y + .7, 6.8), (8, y + 1.15, 7.4), 'veneer:#4a3a2e', skip=('down',))
        s.loft([ring(12, y, 10.4, 2.5, n=10), ring(12, y + .5, 10.4, 2.9, n=10), ring(12, y + 3.6, 10.4, 2.9, n=10)], 'plastic:#a9a28d', on=lambda p: (p.lay('#6d8290', step(np.abs(p.wy - y - 1.8), .7, .6) * .55)))
        s.loft([ring(12, y + 3.6, 10.4, 3, n=10), ring(12, y + 4.3, 10.4, 2.7, n=10), ring(12, y + 4.9, 10.4, 1.4, n=10)], 'plastic:#8f8a78', top='plastic:#8f8a78', on=dust)
        s.box((11, y + .3, 7), (13, y + 1.7, 7.7), 'plastic:#4a4f4c', {'north': lambda p: (p.lay('#8a463c', p.box(1, .8, 2, 1.8, .1)), p.lay(tone('cream'), p.box(2.6, .8, p.w - .6, 1.6, .1)))}, skip=('south', 'down'))
        s.tube([(9.4, y + 3.2, 10.4), (9, y + 5.2, 10.4), (10, y + 5.6, 10.4), (14, y + 5.6, 10.4), (15, y + 5.2, 10.4), (14.6, y + 3.2, 10.4)], .22, 'plastic:#4a4f4c', sides=4, ends=False)
        s.shade((10, y, 8.4), (14, y + 4.4, 12.4))
    if n == 2:                                                          # shut and bare, but for the condiments and a cloth
        _front(s, .3, 7.8, 2, 12.4, 0), _front(s, 8.1, 15.7, 2, 12.4, 7, 'east')
        s.box((1.4, y, 11), (8.6, y + .3, 14.4), 'plastic:#8a5f4a', skip=('down',))
        for x, c, h, r_ in ((2.4, '#3f2f26', 3, .75), (4.2, '#a58a4c', 2.6, .75), (6, '#6b3a30', 3.4, .7)): bottle(s, (x, y + .3, 12.7), c, h, r_, label_='#a9a288')
        s.cyl('y', (7.7, 12.8), .65, y + .3, y + 1.8, 'glazed:#a5a69a', sides=7, caps=(False, True))
        s.skin((9.8, y + .3, 2.6), (9.6, y + .12, 7), (13.6, y + .3, 7.4), (13.2, y + .1, 2.6), 'soft:#8fa09a', _checked)
        for a, b in ((9.7, 11.6), (11.6, 13.3)): s.skin((b, y + .1, 1.7), (b + .1, 10.2 + (a > 10) * .8, 1.45), (a, 9.6 + (a > 10) * .6, 1.5), (a, y + .1, 1.7), 'soft:#8fa09a', _checked), s.skin((b, y + .1, 1.7), (a, y + .1, 1.7), (a + .1, y + .3, 2.6), (b - .1, y + .1, 2.6), 'soft:#8fa09a', _checked)
        s.cyl('y', (12.4, 11.6), 1.5, y, y + 2.2, 'stainless', sides=9, caps=(False, True), cap=lambda p: (p.lay('#1a1c1b', p.disc(p.w / 2, p.h / 2, p.w * .42)), p.lay(BROWNED, p.disc(p.w / 2, p.h / 2, p.w * .3, 2) * .5)))
        for a, c in ((12, 0), (-16, 70), (8, 200)):
            with s.turned(('z', a, (12.4, y + 1, 11.6)), ('y', c, (12.4, 0, 11.6))): s.box((12.2, y + 1.8, 11.35), (12.55, y + 5.2, 11.75), 'veneer_up:#a08a66', skip=('down', 'up')), s.box((11.8, y + 5.2, 11.4), (12.95, y + 6.6, 11.7), 'veneer_up:#a08a66')
    return s


def _checked(p) -> None:
    for v in (p.wx, p.wz + p.wy): p.lay(tone('#a8a690'), step(np.abs((v + 40) % 1.5 - .75), .24, .1) * .55)
    p.lay('#6b5a3c', p.patches(.3, 6, 'spill', edge=.4) * .3)


def _calendar_card(p) -> None:
    """A calendar of somebody's shop, stuck to a cupboard door: the days struck out up to one."""
    x, y, w, h = p.w * .24, 5, p.w * .52, 12.5
    p.lift(-p.box(x + .6, y + .6, x + w + .7, y + h + .8, .5) * .1), p.lay(tone('cream'), p.box(x, y, x + w, y + h, .1), .62)
    p.lay(tone('#7a9396'), p.box(x + .5, y + .5, x + w - .5, y + 5, .1) * .85, .55), p.lay(tone('#6b7f62'), p.box(x + .5, y + 3.4 , x + w - .5, y + 5, .3) * .8), p.lay('#c4c6b8', p.disc(x + w * .7, y + 1.8, .8))
    for j in range(5):
        for i in range(7):
            n = j * 7 + i
            if 2 <= n < 32: p.lay('#8a463c' if i == 0 else '#4a4b46', p.box(x + .8 + i * 1.02, y + 5.8 + j * 1.25, x + 1.4 + i * 1.02, y + 6.5 + j * 1.25, .1) * .8)
            if 2 <= n < 18: p.lay('#8a463c', p.box(x + .6 + i * 1.02, y + 6 + j * 1.25, x + 1.6 + i * 1.02, y + 6.3 + j * 1.25, .1) * .6)


@makes('kitchen_sink')
def kitchen_sink(k):
    """The sink: a deep basin let into the top, with the last washing-up; a tap from the wall, a cloth on the door."""
    x0, z0, x1, z1 = hole = (2.6, 3.6, 13.4, 12.6)
    s = _cabinet(hole=hole)
    foot, y = 8.4, 14
    c = 'stainless'
    wet = lambda p: (p.lay('#5d5240', step(p.y / p.h + (p.cloud(7, 'tide', octaves=3) - .5) * .3, .5, .75) * .5), p.lift(-step(p.y / p.h, .2, 1) * .12))
    s.quad([(x1, y, z1), (x1, foot, z1), (x0, foot, z1), (x0, y, z1)], c, on=wet), s.quad([(x0, y, z0), (x0, foot, z0), (x1, foot, z0), (x1, y, z0)], c, on=wet)
    s.quad([(x0, y, z1), (x0, foot, z1), (x0, foot, z0), (x0, y, z0)], c, on=wet), s.quad([(x1, y, z0), (x1, foot, z0), (x1, foot, z1), (x1, y, z1)], c, on=wet)
    drain = lambda p: (p.lay('#5d5240', step(p.cloud(9, 'scum', octaves=3), .35, .65) * .6), p.lay('#1b1f1e', p.disc(p.w * .72, p.h * .4, 2.2, .3)), p.lift((p.disc(p.w * .72, p.h * .4, 3, .3) - p.disc(p.w * .72, p.h * .4, 2.3, .3)) * .12), p.lift(-.08))
    s.quad([(x0, foot, z0), (x0, foot, z1), (x1, foot, z1), (x1, foot, z0)], c, on=drain)
    for lo, hi in (((x0 - .5, y, z0 - .5), (x1 + .5, y + .2, z0)), ((x0 - .5, y, z1), (x1 + .5, y + .2, z1 + .5)), ((x0 - .5, y, z0), (x0, y + .2, z1)), ((x1, y, z0), (x1 + .5, y + .2, z1))): s.box(lo, hi, c, skip=('down',))
    bowl(s, 5.2, foot, 6.4, 1.6, 1.3, '#8f9c97'), bowl(s, 5.4, foot + .7, 6.6, 1.5, 1.2, '#7a5648', '#8a7a66', tip=9), bowl(s, 8.4, foot, 9.6, 1.9, 1, '#a4a79c', tip=24, turn=40)
    with s.turned(('z', 30, (0, 0, 0)), ('y', 60, (0, 0, 0)), move=(7.6, foot + .5, 6)): s.box((-.2, 0, -.2), (4, .3, .2), 'steel')
    # the tap: a mixer on the wall, its spout hanging over the basin
    s.box((5.4, 14.7, 14.4), (10.6, 15.6, 15.3), 'chrome')
    for x in (4.9, 10.4): s.cyl('x', (15.15, 14.85), .62, x, x + .7, 'chrome', sides=6, cap=lambda p, x=x: p.lay(tone('#8a4a3e' if x > 8 else '#4f6f86'), p.disc(p.w / 2, p.h / 2, p.w * .22)))
    s.tube([(8, 15.4, 14.6), (8, 17, 13.9), (8, 17.4, 12.4), (8, 17, 9.6), (8, 16.2, 9.2)], .36, 'chrome', sides=6), s.cyl('y', (8, 9.2), .5, 15.6, 16.3, 'chrome', sides=6)
    s.box((14, y + .1, 4.4), (15.6, y + .9, 6.8), 'plastic:#a99a54', {'up': lambda p: (p.lay('#5f6b45', p.box(0, 0, p.w, 1.3, .1) * .8), p.lift((p.cloud(1.4, 'pore', octaves=1) - .5) * .2))}, skip=('down',))
    bottle(s, (14.6, y, 9), '#6d8a5c', 3.6, .75, label_='#b9b39c'), bottle(s, (1.4, y, 13.6), '#8d9a94', 3, .7, label_='#8a5a4c')
    _front(s, .3, 7.8, 2, 12.4), _front(s, 8.1, 15.7, 2, 12.4, 16, 'east')
    s.skin((6.4, 11.9, 2), (6.3, 6.2, 1.8), (2.9, 6.8, 1.85), (2.8, 11.9, 2), 'soft:#8a6a5a', lambda p: (p.lay(tone('cream'), p.every(4, 1, 'y', 2) * .5), p.lift(-p.every(5, 1, 'x', 2) * .08)))
    s.box((2.6, 11.8, 1.8), (6.6, 12.2, 2.35), 'zinc')
    k.prop('kitchen_sink', s, shape=[(0, 0, 2, 16, 14, 16)])


@makes('kitchen_stove')
def kitchen_stove(k):
    """A two-ring gas table standing on the worktop, black with frying; a kettle on one ring, a pan on the other, its gas hose behind."""
    s = _cabinet()
    y = 14
    _front(s, .3, 7.8, 2, 12.4, 10), _front(s, 8.1, 15.7, 2, 12.4, 0, 'east')
    for x in (1.4, 13.4): s.box((x, y, 5), (x + 1.2, y + .4, 13.4), 'rubber', skip=('up', 'down'))
    body, top = 'glazed:#8b8f84', 'stainless'

    def front(p):                                                       # the grill's window between two knobs' plates
        panel(p, p.w * .3, .8, p.w * .7, p.h - .7, '#2a2d2b', -.12), p.lay('#5b5648', p.box(p.w * .33, 1.6, p.w * .67, 2.4, .1) * .5)
        for x in (p.w * .16, p.w * .84): p.lay(tone('silver'), p.disc(x, p.h / 2, 2.1, .3) * .6), p.lay('#8a463c', p.box(x + 1.7, 1, x + 2.4, 1.8, .1))
    s.box((.8, y + .4, 3.9), (15.2, y + 2.7, 13.8), body, {'north': front, 'side': lambda p: p.lay('#4a3c28', step(p.y / p.h + (p.cloud(6, 'grease', octaves=3) - .5), .6, 1.1) * .5)}, skip=('up',))
    for x in (3.1, 12.9): s.cyl('z', (x, y + 1.55), .72, 3.3, 3.9, 'plastic:#33383a', sides=8, caps=(True, False), cap=lambda p: p.lay(tone('cream'), p.box(p.w / 2 - .4, .4, p.w / 2 + .4, p.h * .5, .1)))
    s.box((5.6, y + .7, 3.3), (10.4, y + 1.1, 3.9), 'plastic:#33383a', skip=('south',))

    def grease(p):
        for x in (p.w * .26, p.w * .74):
            r = np.hypot(p.x - x, p.y - p.h * .46)
            p.lay('#2a231b', step(r + (p.cloud(5, 'burnt', octaves=3) - .5) * 5, 8.6, 5) * .78), p.lift(-step(np.abs(r - 6.6), .7, .2) * .1)
        p.lay('#5b4526', step(p.cloud(9, 'fat', octaves=4), .46, .66) * .45)
    s.box((.6, y + 2.7, 3.7), (15.4, y + 3.1, 14), top, {'up': grease})
    for i, x in enumerate((4.4, 11.6)):
        z = 8.6
        s.cyl('y', (x, z), 1.3, y + 3.1, y + 3.7, 'iron', sides=8, caps=(False, True), cap=lambda p: (p.lay('#121414', p.disc(p.w / 2, p.h / 2, p.w * .2)), p.lay(BROWNED, p.patches(.5, 3, 'rust', edge=.3) * .7)))
        for a in range(4):
            with s.turned(('y', 45 + 90 * a, (x, 0, z))): s.box((x + 1.4, y + 3.1, z - .2), (x + 2.9, y + 4, z + .2), 'iron', skip=('down',))
    # the kettle: alumite, dented; the frying pan on its ring
    kx, kz, ky = 11.6, 8.6, y + 4
    m = 'office:#8f8260'
    s.loft([ring(kx, ky, kz, 2.3, n=10), ring(kx, ky + .7, kz, 2.8, n=10), ring(kx, ky + 1.9, kz, 2.7, n=10), ring(kx, ky + 2.9, kz, 1.6, n=10)], m, on=lambda p: (p.lay('#2a231b', step(p.wy, ky + 1.5, ky) * .7), p.lift(-step(np.hypot(p.wx - kx + 2, p.wy - ky - 1.4), 1, .3) * .1)), top=m, foot='iron')
    s.cyl('y', (kx, kz), 1.2, ky + 2.9, ky + 3.2, m, sides=8, caps=(False, True)), s.cyl('y', (kx, kz), .35, ky + 3.2, ky + 3.7, 'plastic:#2b2f30', sides=6)
    with s.turned(('y', 32, (kx, 0, kz))):
        s.tube([(kx - 2.3, ky + 1.4, kz), (kx - 3.6, ky + 2.3, kz), (kx - 4, ky + 3, kz)], .36, m, sides=5)
        s.tube([(kx + 1.9, ky + 2.5, kz), (kx + 1.9, ky + 4.6, kz), (kx + .9, ky + 5.2, kz), (kx - .9, ky + 5.2, kz), (kx - 1.9, ky + 4.6, kz), (kx - 1.9, ky + 2.5, kz)], .2, 'plastic:#2b2f30', sides=4, ends=False)
    s.shade((kx - 1.8, ky, kz - 1.8), (kx + 1.8, ky + 2.4, kz + 1.8))
    px = 4.4
    s.loft([ring(px, ky, kz, 2, n=10), ring(px, ky + 1.1, kz, 2.9, n=10)], 'iron', foot='iron'), s.loft([ring(px, ky + .2, kz, 1.9, n=10), ring(px, ky + 1.1, kz, 2.8, n=10)], 'iron', inside=True)
    s.face(ring(px, ky + .2, kz, 1.9, n=10)[::-1], 'iron', lambda p: (p.lay('#3a2c1a', p.disc(p.w * .5, p.h * .5, p.w * .36, 2) * .8), p.lift(p.cloud(3, 'crust', octaves=2) * .1)))
    with s.turned(('y', -48, (px, 0, kz))): s.tube([(px + 2.6, ky + .9, kz), (px + 3.6, ky + 1.3, kz), (px + 7.4, ky + 1.7, kz)], .32, 'plastic:#2b2f30', sides=4)
    s.tube([(8, y + 1.4, 13.8), (8, y + 1.2, 14.6), (6, y + .4, 14.9), (3, y + .5, 14.8), (1.2, y + 1.6, 15.1)], .27, 'plastic:#8a5a44', sides=4)
    k.prop('kitchen_stove', s, shape=[(0, 0, 2, 16, 14, 16), (1, 14, 4, 15, 17, 14)])


@makes('home_fridge')
def home_fridge(k):
    """A two-door refrigerator of the eighties: the lower door has come open on what was left inside; a shop's magnets, a child's drawing."""
    s = Thing('home_fridge')
    c = 'office:#8f9a86'
    x0, x1, z0, z1, top = 1.6, 14.4, 4.4, 15, 28
    back = lambda p: (p.lift(-.1), vent(p, 3, p.h - 14, p.w - 3, p.h - 3, 2), weep(p, (9, 20), p.h - 20, (6, 16), strength=.35))
    s.box((x0, 1, z0), (x0 + .8, top - 1, z1), c, {'west': lambda p: (dent(p, p.w * .6, p.h * .6, 5, .06), p.lay('#6b5a3c', step(p.y / p.h, .9, 1.02) * .3))}, skip=('up', 'down', 'east'))
    s.box((x1 - .8, 1, z0), (x1, top - 1, z1), c, {'east': lambda p: scratch(p, 4, p.h * .5, 13, p.h * .52, '#a9a99a')}, skip=('up', 'down', 'west'))
    s.box((x0 + .8, 1, z1 - .8), (x1 - .8, top - 1, z1), 'office:#5e645e', {'south': back, 'north': None}, skip=('up', 'down', 'west', 'east', 'north'))
    s.box((x0, top - 1, z0), (x1, top, z1), c, {'up': lambda p: dust(p, (4, 6, 18, 18), much=.6)}, skip=('down',))
    for x in (2.2, 12.4): s.box((x, 0, 5), (x + 1.4, 1, 14.4), 'plastic:dark', skip=('up',))
    s.box((x0 + .5, .4, z0 + .4), (x1 - .5, 2.6, z0 + .8), 'plastic:#3a3f3c', {'north': lambda p: vent(p, 1, 1, p.w - 1, p.h - 1, 1.5)}, only=('north',))
    # behind the lower door
    liner, a, b, lo, hi = 'plastic:#b3ae9c', x0 + .8, x1 - .8, 2.8, 17.8
    mould = lambda p: (p.lay('#3c4231', step(p.cloud(9, 'mould', octaves=4) + p.y / p.h * .3, .66, .86) * .75), p.lay('#7a6238', p.patches(.25, 8, 'stain', edge=.4) * .4))
    s.quad([(b, hi, z1 - 1.6), (b, lo, z1 - 1.6), (a, lo, z1 - 1.6), (a, hi, z1 - 1.6)], liner, on=mould)
    s.quad([(a, hi, z1 - 1.6), (a, lo, z1 - 1.6), (a, lo, z0), (a, hi, z0)], liner, on=mould), s.quad([(b, hi, z0), (b, lo, z0), (b, lo, z1 - 1.6), (b, hi, z1 - 1.6)], liner, on=mould)
    s.quad([(a, lo, z0), (a, lo, z1 - 1.6), (b, lo, z1 - 1.6), (b, lo, z0)], liner, on=mould), s.quad([(a, hi, z1 - 1.6), (a, hi, z0), (b, hi, z0), (b, hi, z1 - 1.6)], liner)
    s.box((x0 + .8, 17.8, z0), (x1 - .8, 18.6, z0 + .9), c, only=('north',)), s.box((x0 + .8, 1.2, z0), (x1 - .8, 2.8, z0 + .8), c, only=('north',))
    for y in (8.4, 13): s.box((a + .05, y, z0 + 1.4), (b - .05, y + .3, z1 - 1.7), 'plastic:#8fa09a', {'up': lambda p: (p.lift(-p.every(3, .7, 'x') * .12), p.lay('#7a6238', p.patches(.3, 5, 'spill', edge=.3) * .5))}, skip=('west', 'east', 'south'))
    s.box((a + .1, lo + .02, z0 + 1.6), (b - .1, lo + 3.4, z1 - 1.8), 'plastic:#7d948f', {'north': lambda p: (panel(p, p.w / 2 - 4, 1, p.w / 2 + 4, 2.2, '#5a6b66', -.1), p.lay('#4c4a2c', p.patches(.4, 5, 'rot', edge=.3) * step(p.y / p.h, .4, .7) * .7)), 'up': lambda p: p.lay('#3f3c26', p.patches(.6, 4, 'rot', edge=.3) * .8)}, skip=('west', 'east', 'south', 'down'))
    s.box((4, 13.3, 8), (6, 16.4, 10), 'paper', {'north': lambda p: (p.lay(tone('#5d7f96'), p.box(0, 1.6, p.w, 4.4, .1) * .85), p.lay('#8a463c', p.disc(p.w / 2, 3, .9)))}, skip=('down',), loose=True)
    s.prism('z', [(4, 16.4), (6, 16.4), (5, 17.4)], 8, 10, 'paper'), tin(s, (8, 13.3, 8.6), '#8a6a3c', .95, 1.8), bowl(s, 10.6, 13.3, 8.8, 1.4, 1.1, '#8f9c97', '#5b6b45')
    bottle(s, (4.4, 8.7, 8), '#6b4a2c', 3.8, .8), bottle(s, (11.6, 8.7, 11), '#4f6a4c', 3.6, .85, lying=200), s.box((6.8, 8.7, 7.6), (9.8, 9.9, 10.4), 'plastic:#a9b2a6', {'up': lambda p: p.lift(-(1 - p.box(.8, .8, p.w - .8, p.h - .8, .2)) * .1)}, skip=('down',))
    # its doors: two skins with a seal between them

    def door(y0, y1, out=None, on=None):
        s.box((x0, y0, 2.4), (x1, y1, z0 - .35), c, {'north': on, 'up': dust if y1 > 20 else None})
        if out: s.box((x0 + .7, y0 + .7, z0 - .35), (x1 - .7, y1 - .7, z0), liner, {'south': mould}, skip=('north',))
        else: s.box((x0 + .4, y0 + .4, z0 - .35), (x1 - .4, y1 - .4, z0), 'rubber', skip=('north', 'south'))

    def hung(p):                                                        # what is stuck to it
        p.lift(-p.box(1.6, 0, p.w - 1.6, 1, .3) * .05), p.lay(GRIME, p.disc(3.4, p.h - 9, 5, 4) * .3)
        text_ = [(9, 5, 17, 14, 'cream'), (17.6, 3.4, 22.6, 9, '#b0a35e')]
        for x, y, u, v, m in text_: p.lift(-p.box(x + .5, y + .6, u + .7, v + .7, .4) * .12), p.lay(tone(m), p.box(x, y, u, v, .1), .6)
        for q, h, w in ((10, '#8a463c', 1.7), (13.4, '#4f6f86', 1.5)): p.lay(h, p.disc(q + 1, 9, w, .5) * .7), p.lay('#4a4038', p.box(q + .4, 10, q + 1.6, 12.6, .3) * .5)
        p.lay('#b0924e', p.disc(15.6, 7, 1.2, .3) * .8), [p.lay('#4a4b46', p.box(18.4, y, 21.8 - y % 2, y + .5, .1) * .6) for y in (4.6, 5.8, 7)]
        for x, y, m in ((12.6, 5.2, '#8a463c'), (20, 3.6, '#4d6470')): p.lay(m, p.disc(x, y, 1, .2)), p.lift(p.disc(x - .3, y - .3, .5, .2) * .2)
        panel(p, 2, p.h - 3.4, 8, p.h - 2, '#a5a798', .06)
    door(18.8, top + .1, on=hung)
    s.box((12.2, 19.4, 1.5), (13.4, 24, 2.4), 'chrome', skip=('south',))
    with s.turned(('y', 52, (x0 + .2, 0, 3.4))):
        door(1.8, 18.4, True, lambda p: (p.lay('#6b5a3c', step(p.y / p.h + (p.cloud(8, 'foot', octaves=3) - .5) * .3, .9, 1.02) * .4), dent(p, p.w * .4, p.h * .75, 4, .08)))
        s.box((12.2, 12, 1.5), (13.4, 17.4, 2.4), 'chrome', skip=('south',))
        for y, n_ in ((4.4, 0), (11.4, 1)):
            s.box((3, y, z0), (13, y + .4, z0 + 2.4), liner, {'up': mould}, skip=('north',)), s.box((3, y + .4, z0 + 2), (13, y + 1.8, z0 + 2.4), 'plastic:#8fa09a')
            if n_: [s.cyl('y', (4.6 + i * 1.4, z0 + 1), .55, y + .4, y + 1.7, 'glazed:#b0a184', sides=6, r2=.3) for i in range(3)], bottle(s, (11, y + .4, z0 + 1), '#7a3c30', 3, .7, label_='#b0a35e')
            else: bottle(s, (4.8, y + .4, z0 + 1.05), '#4a3a28', 5, .85), bottle(s, (7.4, y + .4, z0 + 1.05), '#5f7a55', 4.6, .85, label_='#a9a288')
    # on top of it: the toaster, a tin
    with s.turned(('y', -6, (6, 0, 10))): s.box((3, top, 7), (9.4, top + 3.6, 11.4), 'office:#a59d86', {'north': lambda p: (panel(p, 1, 1, p.w * .7, p.h - 1, '#2a2d2b', -.1), p.lay('#8a7a50', p.box(1.6, p.h * .55, p.w * .66, p.h * .55 + .5, .1) * .6), [p.lay('#33383a', p.disc(p.w * .85, y, 1, .2)) for y in (2, 4.8)]), 'up': dust}, skip=('down',))
    tin(s, (12, top, 9.4), '#6b7a5c', 1.3, 3)
    s.tube([(3, 2.4, 14.8), (1.6, 1, 15.4), (.6, .3, 15.6)], .22, 'rubber', sides=3, ends=False)
    k.big('home_fridge', (1, 2, 1), s, shape=[(2, 0, 2, 14, 28, 15)])


@makes('washing_machine')
def washing_machine(k):
    looks(k, 'washing_machine', {'': [_twin_tub(), _top_loader()]})
    k.shape('washing_machine', [(1, 0, 3, 15, 14, 15)])


def _hose(s: Solid, pts, r=.5, c='plastic:#a19c8a') -> None:
    s.tube(pts, r, c, sides=6, ends=True)


def _twin_tub() -> Solid:
    """A washer and its spinner side by side: one lid thrown back on grey water that dried, a towel caught in the other."""
    s = Thing('washing_machine0')
    c, trim, y = 'plastic:#a9ab9f', 'plastic:#6d8290', 12
    face = lambda p: (frame(p, 1.4, 1.4, p.w - 1.4, p.h - 4, .7, .07), p.lay(tone('#6d8290'), p.box(-1, p.h - 3.4, p.w + 1, p.h - 1.4, .1) * .7), weep(p, (5, 21), p.h - 4, (3, 4), strength=.5), p.lay('#6b5a3c', step(p.y / p.h + (p.cloud(8, 'foot', octaves=3) - .5) * .3, .88, 1.02) * .4))
    s.box((.8, .8, 3.4), (15.2, y, 14.8), c, {'north': face, 'side': lambda p: (panel(p, p.w / 2 - 4, 4, p.w / 2 + 4, 6, '#8d9086', -.12), p.lift(-p.box(-1, p.h - 4, p.w + 1, p.h - 3.2, .1) * .1)), 'south': lambda p: (frame(p, 3, 5, p.w - 3, p.h - 2, .8, .1), bolts(p, 1.8))}, skip=('up',), hollow=True)
    for x in (1.6, 13):
        for z in (4, 13): s.box((x, 0, z), (x + 1.4, .8, z + 1.2), 'rubber', skip=('up',))
    holes = lambda p: (p.lay('#1b2224', p.disc(p.w * .7, p.h * .56, p.w * .2, .4)), p.lift((p.disc(p.w * .7, p.h * .56, p.w * .225, .3) - p.disc(p.w * .7, p.h * .56, p.w * .2, .3)) * .1), dust(p, much=.25))
    s.box((.6, y, 3.2), (15.4, y + .7, 12.2), c, skip=('down', 'up'))
    # the washer is to the west: a tub one can look into
    zx, zz, r = 5.3, 7.7, 3.7
    q = ring(zx, y + .7, zz, r, n=12)
    for i in range(12):
        a, b = q[i], q[(i + 1) % 12]
        def out(c_):
            dx, dz = c_[0] - zx, c_[2] - zz
            k_ = min((9.8 - zx) / dx if dx > 1e-6 else 99, (.6 - zx) / dx if dx < -1e-6 else 99, (12.2 - zz) / dz if dz > 1e-6 else 99, (3.2 - zz) / dz if dz < -1e-6 else 99)
            return zx + dx * k_, y + .7, zz + dz * k_
        a2, b2 = out(a), out(b)
        corner = [(x, y + .7, z) for x in (.6, 9.8) for z in (3.2, 12.2) if (min(a2[0], b2[0]) - 1e-6 <= x <= max(a2[0], b2[0]) + 1e-6 and min(a2[2], b2[2]) - 1e-6 <= z <= max(a2[2], b2[2]) + 1e-6)] if abs(a2[0] - b2[0]) > 1e-6 and abs(a2[2] - b2[2]) > 1e-6 else []
        s.face([a, b, b2, *corner, a2], c, dust)
    low = ring(zx, 5, zz, r * .92, n=12)
    s.loft([low, q], 'stainless', lambda p: (p.lift(-step(p.wy, 12, 5) * .2), p.lay('#6d6a58', step(np.abs(p.wy - 9.4), .5, .1) * .7)), inside=True)
    s.face(low[::-1], 'plastic:#5b615c', lambda p: p.lift(-.1))
    s.drape((2.6, 4, 5.8, 7.6), (5.2, 7, 8.8, 10.2), lambda x, z: 6.6 + .7 * math.sin(x * 1.9) * math.cos(z * 1.4), 'soft:#8a8f8a', _stripes('#8a8f8a', '#7a4a45'))
    s.face([(9.8, y + .7, 3.2), (9.8, y + .7, 12.2), (15.4, y + .7, 12.2), (15.4, y + .7, 3.2)], c, dust)
    s.box((10.3, y + .7, 3.8), (15, y + 1.2, 11.8), trim, {'up': lambda p: (panel(p, 1, 1, p.w - 1, p.h - 1, up=.05), dust(p, much=.35))}, skip=('down',))
    s.skin((14.2, y + 1.3, 4.6), (14.4, y + .6, 3), (11.4, y + .6, 3), (11.6, y + 1.3, 4.8), 'soft:#a29a84', _stripes('#a29a84', '#5f7a86')), s.skin((14.4, y + .6, 3), (14.1, 8.4, 2.9), (11.5, 7.4, 2.8), (11.4, y + .6, 3), 'soft:#a29a84', _stripes('#a29a84', '#5f7a86'), both=True)
    with s.turned(('x', -74, (0, y + 1, 12))): s.box((1.2, y + .8, 4), (9.4, y + 1.3, 12), trim, {'up': lambda p: panel(p, 1, 1, p.w - 1, p.h - 1, up=.05), 'down': lambda p: ribs(p, 5, 1, 'x')})
    # its row of dials

    def dials(p):
        p.lay(tone('#4f6270'), p.box(1, .8, p.w - 1, p.h - .8, .1) * .9)
        for x, r_ in ((5, 1.8), (13, 1.6), (22, 1.8)): p.lay(tone('silver'), p.disc(x, p.h / 2, r_, .3)), p.lay('#2b2f30', p.box(x - .3, p.h / 2 - r_, x + .3, p.h / 2, .1))
        p.lay(tone('cream'), p.box(16, 1.6, 19, 2.2, .1) * .7), p.lay(tone('cream'), p.box(25.4, 1.6, 28, 4, .1) * .5)
    s.prism('x', [(y - .4, 12.2), (15, 12.8), (15.6, 13.6), (15.6, 14.9), (y - .4, 14.9)], .5, 15.5, c, on=lambda p: dials(p) if p.w > 20 and 4 < p.h < 7 and abs(p.wz.mean() - 12.5) < .6 else (dust(p, much=.4) if p.wy.mean() > 15.5 else None))
    for x, z in ((13, 12.35), (9, 12.35), (4.6, 12.35)):
        with s.turned(('x', -11, (0, 13.4, 12.4))): s.cyl('z', (x, 13.5), .72, 11.7, 12.5, 'plastic:#b5b2a2', sides=8, caps=(True, False), cap=lambda p: p.lay('#4a4f50', p.box(p.w / 2 - .35, 0, p.w / 2 + .35, p.h * .6, .1)))
    _hose(s, [(15.2, 2.4, 11), (16, 2, 10.4), (15.9, .6, 8), (15.4, .5, 4), (14.2, .5, 1.6), (11, .5, 1)])
    s.shade((1.2, 1, 4), (14.8, 6, 14))
    return s


def _stripes(base: str, line: str):
    def on(p):
        p.lay(tone(base), .5), p.lay(tone(line), step(np.abs((p.wx + p.wy * .15 + 40) % 1.9 - .95), .3, .15) * .5)
    return on


def _top_loader() -> Solid:
    """A white automatic of the nineties, a basket of washing left on its lid."""
    s = Thing('washing_machine1')
    c, y = 'plastic:#b4b2a3', 12.6
    face = lambda p: (p.lift(-p.box(-1, p.h - 5, p.w + 1, p.h - 4.2, .1) * .12), label(p, 3, 3, 9, 7, 'cream', '#4f6270', 2), p.lay('#6b5a3c', step(p.y / p.h + (p.cloud(8, 'foot', octaves=3) - .5) * .3, .86, 1.02) * .45), weep(p, (24,), p.h - 6, (4, 6), strength=.5))
    s.box((1.2, .8, 3), (14.8, y, 14.6), c, {'north': face, 'west': lambda p: dent(p, p.w * .4, p.h * .5, 5, .07), 'south': lambda p: (frame(p, 3, 6, p.w - 3, p.h - 2, .8, .1), bolts(p, 1.8))})
    for x in (1.8, 12.8):
        for z in (3.8, 12.8): s.box((x, 0, z), (x + 1.4, .8, z + 1.2), 'rubber', skip=('up',))
    s.box((1, y, 2.8), (15, y + .9, 14.8), 'plastic:#a29f8f', {'up': dust}, skip=('down',))
    s.box((1.8, y + .9, 3), (14.2, y + 1.3, 10.4), 'plastic:#7f8f94', {'up': lambda p: (p.lift(-p.box(0, p.h * .5, p.w, p.h * .5 + .8, .1) * .2), dust(p, much=.4)), 'north': None}, skip=('down',))

    def keys(p):
        p.lay(tone('#5b6d74'), p.box(1, .8, p.w - 1, p.h - .8, .1) * .8), p.lay('#1c2422', p.box(p.w - 8, 1.6, p.w - 3, p.h - 1.8, .1))
        for i in range(6): p.lay(tone('cream' if i else '#a0584a'), p.box(3 + i * 2.6, p.h * .5, 4.6 + i * 2.6, p.h * .5 + 1.2, .1) * .9), p.lay(tone('cream'), p.box(3 + i * 2.6, p.h * .28, 4.2 + i * 2.6, p.h * .28 + .5, .1) * .5)
    s.prism('x', [(y + .9, 10.6), (y + 3, 12), (y + 3, 14.6), (y + .9, 14.6)], 1.2, 14.8, c, on=lambda p: keys(p) if p.w > 20 and abs(p.wz.mean() - 11.3) < .5 else (dust(p, much=.4) if p.wy.mean() > y + 2.9 else None))
    # the basket: slotted plastic, the washing heaped in it
    b, yy = 'plastic:#8f7f8a', y + 1.3
    with s.turned(('y', 9, (7.6, 0, 6.4))):
        lo, mid, hi = [[(x, h, z) for x, z in rounded(7.6 - w, 6.4 - d, 7.6 + w, 6.4 + d, 1.2)] for h, w, d in ((yy, 4.2, 3), (yy + 3, 4.9, 3.5), (yy + 3.6, 5.2, 3.8))]
        slots = lambda p: (p.lay('#2f2a2e', p.box(1, 1.2, p.w - 1, p.h - 1.2, .2) * p.every(2, 1, 'x', .5, .1) * .85) if p.h > 3 else None)
        s.loft([lo, mid, hi], b, slots), s.loft([[(x, yy + .2, z) for x, _, z in lo], hi], b, inside=True)
        s.drape((3.4, 5, 7, 9.2, 11.6), (3.2, 5, 7.4, 9.4), lambda x, z: yy + 3.2 + 1.7 * math.exp(-((x - 7.6) ** 2 / 9 + (z - 6.4) ** 2 / 6)) + .45 * math.sin(x * 2.1 + z), 'soft:#9a937f', _stripes('#9a937f', '#5d6f7c'))
        s.skin((9.4, yy + 3.9, 3.4), (9.3, yy + 3.7, 2.4), (6.6, yy + 3.7, 2.4), (6.4, yy + 4, 3.4), 'soft:#6b7a80'), s.skin((9.3, yy + 3.7, 2.4), (9.6, yy + .6, 2.3), (7.2, yy - .2, 2.2), (6.6, yy + 3.7, 2.4), 'soft:#6b7a80', both=True)
    _hose(s, [(1.2, 3, 12), (.4, 2.4, 11.6), (.4, .6, 9), (.7, .5, 5), (1.8, .5, 1.6)], .45)
    return s


# --- Homes: boxes, bath ----------------------------------------------------------------------------------------------


def _flap_box(s: Thing, x, y, z, w, h, d, turn, c='#9b845c', flaps=None, on=None, fill=None) -> None:
    """A carton standing at its middle; {@code flaps}: how far each of its four flaps is folded out, else it is taped shut."""
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        w, d = w / 2, d / 2
        m = f'board:{c}'
        tape = lambda p: (p.lay('#a99a70', p.box(p.w / 2 - 1.6, -1, p.w / 2 + 1.6, p.h + 1, .1) * .55), p.lift(-p.box(p.w / 2 - .25, -1, p.w / 2 + .25, p.h + 1, .1) * .12), dust(p, much=.35))
        end = lambda p: p.lay('#a99a70', p.box(p.w / 2 - 1.6, -1, p.w / 2 + 1.6, 4, .1) * .5) if flaps is None else None
        s.box((-w, 0, -d), (w, h, d), m, {'up': tape, 'north': on or end, 'south': on or end, 'side': lambda p: dent(p, p.w * .4, p.h * .7, 4, .07)}, skip=('down',) if flaps is None else ('down', 'up'), loose=True, detail=2, hollow=flaps is not None)
        if flaps is None: return
        t, f = .04, h - 3
        for q in ([(w - t, h, d - t), (w - t, f, d - t), (-w + t, f, d - t), (-w + t, h, d - t)], [(-w + t, h, -d + t), (-w + t, f, -d + t), (w - t, f, -d + t), (w - t, h, -d + t)], [(-w + t, h, d - t), (-w + t, f, d - t), (-w + t, f, -d + t), (-w + t, h, -d + t)], [(w - t, h, -d + t), (w - t, f, -d + t), (w - t, f, d - t), (w - t, h, d - t)]):
            s.quad(q, m, on=lambda p: p.lift(-step(p.y / p.h, .1, 1) * .16))
        s.box((-w + .1, .05, -d + .1), (w - .1, f, d - .1), fill or 'void', only=('up',), hollow=True)
        for side, a in zip(('north', 'south', 'west', 'east'), flaps):
            r, n = math.radians(a), min(w, d) * .95
            o, up = n * math.sin(r), n * math.cos(r)
            q = {'north': [(w, h, -d), (w - .3, h + up, -d - o), (-w + .3, h + up, -d - o), (-w, h, -d)], 'south': [(-w, h, d), (-w + .3, h + up, d + o), (w - .3, h + up, d + o), (w, h, d)],
                 'west': [(-w, h, -d), (-w - o, h + up, -d + .3), (-w - o, h + up, d - .3), (-w, h, d)], 'east': [(w, h, d), (w + o, h + up, d - .3), (w + o, h + up, -d + .3), (w, h, -d)]}[side]
            s.skin(*q[::-1], m, both=True)


@makes('cardboard_boxes')
def cardboard_boxes(k):
    looks(k, 'cardboard_boxes', {'': [_cartons(n) for n in range(3)]})
    k.shape('cardboard_boxes', [(1, 0, 2, 15, 9, 15)])


def _cartons(n: int) -> Solid:
    """Boxes of someone moving out in a hurry: fruit cartons and a mover's, clothes, a rolled poster, a toy."""
    s = Thing(f'cardboard_boxes{n}')

    def fruit(p):                                                       # a grower's carton: an apple, its name in big letters
        p.lay(tone('#8a6a3a'), p.box(-1, p.h * .68, p.w + 1, p.h * .86, .2) * .5)
        x, y, q = p.w * .16, p.h * .38, p.w * .24
        p.lay(tone('#9a4a3a'), p.disc(x, y, q * .44, .4) * .8), p.lay('#5f6b45', p.disc(x + 1, y - q * .44, 1.3, .3) * .8), text(p, 'リンゴ', p.w * .27, y - q * .62, q, '#7a3f32', worn=.1)
    def mover(p): p.lay(tone('#5a6f7c'), p.box(-1, p.h * .22, p.w + 1, p.h * .3, .2) * .7), text(p, '台所', p.w * .5, p.h * .38, p.h * .42, '#33332f', anchor='middle', worn=.15)
    cloth = lambda c, l: dict(mat=f'soft:{c}', on=_stripes(c, l))
    if n == 0:
        _flap_box(s, 5.6, 0, 9.4, 9, 7, 7.6, 6, on=fruit, flaps=(104, 88, 62, 118), fill='void')
        with s.turned(('y', 6, (0, 0, 0)), move=(5.6, 0, 9.4)):
            s.drape((-4.2, -2, .6, 2.6, 4.2), (-3.5, -1, 1.4, 3.5), lambda x, z: 5.9 + .9 * math.sin(x * .9 + 1) * math.cos(z * .8) + .5, **cloth('#6b5a63', '#9a8f86'))
            s.skin((3.6, 7, -3), (3.5, 7.2, -4), (.6, 7.2, -4), (.4, 7, -3), 'soft:#8f8a78'), s.skin((3.5, 7.2, -4), (3.9, 2.6, -4.7), (1.4, 3.4, -4.6), (.6, 7.2, -4), 'soft:#8f8a78', both=True)
        _flap_box(s, 12.6, 0, 11, 5.6, 5, 6.4, -13, c='#a5926c', on=mover), _flap_box(s, 12.8, 5, 11, 4.4, 3.2, 4.8, 12, c='#8f7a56')
        with s.turned(('z', 90, (0, 0, 0)), ('y', 24, (0, 0, 0)), move=(10, .7, 2.6)): s.cyl('y', (0, 0), .65, -4.4, 4.4, 'paper', sides=7, cap=lambda p: p.lay('#4a4438', p.disc(p.w / 2, p.h / 2, p.w * .32)))
    if n == 1:
        _flap_box(s, 7.4, 0, 9.2, 11, 6.6, 8.6, -4, c='#a5926c', on=mover), _flap_box(s, 6.4, 6.6, 9.4, 8, 5.4, 6.6, 9, on=fruit, flaps=(38, 20, 96, -12), fill='pages')
        with s.turned(('y', -20, (0, 0, 0)), move=(13.6, 0, 4.4)):      # a bear
            f = 'soft:#8a6f4c'
            s.loft([ring(0, 0, 0, 1.3, 1.1, n=8), ring(0, .9, 0, 1.6, 1.4, n=8), ring(0, 2.4, 0, 1.1, 1, n=8)], f, foot=None), s.loft([ring(0, 2.2, 0, .8, n=8), ring(0, 3, -.1, 1.35, 1.2, n=8), ring(0, 3.9, -.1, 1.2, 1.1, n=8), ring(0, 4.5, -.1, .6, n=8)], f, top=f, on=lambda p: [p.lay('#1c1a18', step(np.hypot(p.wx - x, p.wy - 3.7) + 9 * (p.wz > -.6), .32, .2)) for x in (-.5, .5)])
            for x in (-1, 1): s.cyl('z', (x, 4.4), .5, -.3, .2, f, sides=6), s.cyl('z', (x * .9, .55), .5, -2, -.4, f, sides=6), s.tube([(x * 1.1, 2.1, 0), (x * 1.7, 1.1, -.7)], .42, f, sides=5)
            s.box((-.45, 2.9, -1.6), (.45, 3.5, -1.2), 'soft:#a8926c', {'north': lambda p: p.lay('#1c1a18', p.box(p.w / 2 - .5, 0, p.w / 2 + .5, .8, .2))}, skip=('south',))
    if n == 2:                                                          # one gone soft and flat, folded ones against another
        _flap_box(s, 5, 0, 9.6, 7.6, 8.4, 7.4, 3, on=fruit), _flap_box(s, 12.2, 0, 9.4, 6, 3.6, 6.6, -9, c='#8f7a56', flaps=(120, 100, 128, 112), fill='void')
        bowl(s, 11.4, 1.4, 8.6, 1.4, 1.1), bowl(s, 11.6, 2, 8.8, 1.3, 1.1, '#7a5648'), bottle(s, (13.4, .6, 10.4), '#6b7a4c', 4.4, .7), s.skin((14, 1.6, 7.4), (13.6, 1.2, 9), (12.4, 2.2, 9.2), (12.6, 1.8, 7.4), 'paper', _news, both=True)
        for i, (x, h) in enumerate(((1.6, 8), (2.2, 9.4), (3, 7))):
            with s.turned(('x', -13 - i * 4, (0, 0, 4.4 - i * .5)), ('y', -3 + i * 4, (6, 0, 4))): s.box((x - 1, .1, 4.4 - i * .5), (x + 7, h, 4.7 - i * .5), 'board:#9b845c', {'north': lambda p: (seam(p, p.w * .5, 0, p.w * .5, p.h, .7, .1), seam(p, 0, p.h * .24, p.w, p.h * .24, .7, .1))}, skip=('down',))
    return s


@makes('bathtub_home')
def bathtub_home(k):
    """A short deep tub with its gas heater beside it, as every flat had; the slatted lid half rolled off, a bowl on it, the water long
    gone to a brown line."""
    s = Thing('bathtub_home', dirt=1.1)
    c, y = 'glazed:#8fa3a3', 11.4
    x0, x1, z0, z1 = .4, 11.9, 1, 15.6
    skirt = lambda p: (p.lift(-p.box(-1, 2, p.w + 1, 2.7, .2) * .08), weep(p, (6, 15), 2, (3, 8), strength=.35), p.lay('#4c5a45', step(p.y / p.h + (p.cloud(9, 'damp', octaves=3) - .5) * .35, .84, 1.04) * .5))
    s.box((x0 + .5, 0, z0 + .5), (x1 - .5, y - .9, z1 - .3), c, {'side': skirt}, skip=('up',), hollow=True)
    rim, inner, low = [[(x, h, z) for x, z in rounded(x0 + i, z0 + i, x1 - i, z1 - i, r, 2)] for i, h, r in ((1.2, y, 1.8), (1.5, y - 1.2, 1.7), (2.4, 1.6, 1.4))]
    n = len(rim)
    outer = [(x, y, z) for x, z in rounded(x0, z0, x1, z1, .5, 2)]
    lip = [(x, y - .9, z) for x, _, z in outer]
    for i in range(n):
        j = (i + 1) % n
        s.skin(rim[i], rim[j], outer[j], outer[i], c, dust), s.skin(outer[i], outer[j], lip[j], lip[i], c)
    tide = lambda p: (p.lay('#7a6a48', step(np.abs(p.wy - 5.6 + (p.cloud(6, 'line', octaves=2) - .5) * .8), .5, .15) * .6), p.lay('#6b6244', step(p.wy, 5.4, 1.6) * .35), p.lift(-step(p.wy, 11, 1.6) * .17), weep(p, (p.w * .5,), 0, (6, 14), strength=.3 if abs(p.wz.mean() - z1) < 3 else 0))
    s.loft([low, inner, rim], c, tide, inside=True)
    s.face(low[::-1], c, lambda p: (p.lift(-.16), p.lay('#5b5238', step(p.cloud(8, 'dregs', octaves=3), .35, .65) * .75), p.lay('#1b1f1e', p.disc(p.w * .3, p.h * .3, 1.4, .3))))
    s.shade((x0 + .6, .1, z0 + .6), (x1 - .6, 1.4, z1 - .6))
    for z in (5.6, 9): s.cyl('x', (4, z), .8, 9.1, 9.7, 'brass', sides=7, caps=(True, False), cap=lambda p: p.lay('#171a19', p.disc(p.w / 2, p.h / 2, p.w * .34)))      # the heater draws here
    # the lid: slats on cords, rolled up at its end
    slats = lambda p: (p.lift(-p.every(3.2, .8, 'y') * .22), p.lift(p.every(3.2, .9, 'y', .9) * .05), p.lay('#3f4a35', p.patches(.3, 7, 'mould', edge=.4) * .45))
    with s.turned(('y', -2, (6, 0, 12))):
        s.box((.2, y, 9.8), (12.1, y + .6, 15.8), 'plastic:#a4a68f', {'up': slats}, skip=())
        s.cyl('x', (y + 1.6, 9.4), 1.55, .35, 11.95, 'plastic:#a4a68f', sides=8, on=lambda p: p.lift(-p.box(-1, -.5, p.around + 1, .6, .2) * .2), cap=lambda p: [p.lift(-(p.disc(p.w / 2, p.h / 2, r) - p.disc(p.w / 2, p.h / 2, r - .5)) * .2) for r in (p.w * .4, p.w * .26, p.w * .13)])
    bowl(s, 5.4, y + .6, 13, 2.1, 1.6, '#a8924a', '#b09c5a', n=10)
    # the heater: a tall narrow box, its window, its handle, two pipes and the flue
    h, u0, u1 = 'office:#a09d8b', 12.5, 15.8

    def heater(p):
        panel(p, 1.2, 3, p.w - 1.2, 8, '#6f7468', -.07), p.lay('#1c2224', p.box(p.w / 2 - 1.6, 4.2, p.w / 2 + 1.6, 6.6, .1)), p.lay('#7d98a0', p.box(p.w / 2 - 1.2, 4.6, p.w / 2 - .2, 5.4, .1) * .5)
        vent(p, 1.2, p.h - 7, p.w - 1.2, p.h - 2, 1.7), p.lay('#4a4b46', p.box(1.4, 9, p.w - 1.4, 9.6, .1) * .6), weep(p, (2, p.w - 2), 8, (4, 9), strength=.45)
    s.box((u0, .4, 3.6), (u1, 13.6, 13), h, {'north': heater, 'up': dust, 'side': lambda p: (vent(p, 2, p.h - 7, p.w - 2, p.h - 3, 1.8), seam(p, 0, 2.4, p.w, 2.4), weep(p, (p.w * .7,), 2.4, (4, 10), strength=.4))}, skip=('down',))
    for z in (4, 11.6): s.box((u0 + .2, 0, z), (u1 - .2, .4, z + 1), 'rubber', skip=('up',))
    with s.turned(('z', 35, (14.15, 7.2, 0))): s.cyl('z', (14.15, 7.2), 1, 2.8, 3.6, 'plastic:#35393a', sides=8, caps=(True, False)), s.box((13.85, 6, 2.4), (14.45, 8.4, 2.9), 'plastic:#8f8b7a')
    s.cyl('y', (14.1, 10.4), .95, 13.6, 16, 'office:#8d9088', sides=8, caps=(False, True)), s.cyl('y', (14.1, 10.4), 1.15, 14.2, 14.7, 'zinc', sides=8)
    s.tube([(13.4, 13.6, 5.2), (13.4, 15, 5.2), (12.6, 15.6, 5.4), (10.6, 15.6, 6), (10.2, 14.4, 6.2)], .32, 'chrome', sides=5), s.tube([(14.8, 13.6, 5), (14.8, 14.6, 5), (15, 15.2, 6), (15, 15.2, 13), (15, 14, 15.6)], .28, 'copper', sides=4)
    # the shower, its hose looped over the rim
    s.tube([(12.5, 10, 4.4), (12, 9, 3.2), (12.2, 6, 2), (12.6, 3, 1.4), (13.4, .5, 1.6), (14.8, .45, 1.8), (15.4, .5, .6)], .24, 'zinc', sides=4)
    k.prop('bathtub_home', s, shape=[(0, 0, 1, 12, 11, 16), (12, 0, 4, 16, 14, 13)])


@makes('toilet_home')
def toilet_home(k):
    looks(k, 'toilet_home', {'': [_toilet(0), _toilet(1)]})
    k.shape('toilet_home', [(4, 0, 2, 12, 8, 13), (3, 8, 12, 13, 15, 16)])


def _toilet(n: int) -> Solid:
    """A lavatory of a Japanese house: its cistern has a spout to wash one's hands under. In a cloth cover and slippers beside it; or
    dry, cracked, its lid off."""
    s = Thing(f'toilet_home{n}', dirt=1.1)
    c = ('glazed:#a9b0a4', 'glazed:#b3ab98')[n]
    N = 10
    oval = lambda y, z, rx, rz: ring(8, y, z, rx, rz, n=N, phase=0)
    foot = [oval(0, 8.6, 2.6, 4.3), oval(1, 8.6, 2.3, 4), oval(3.4, 8.2, 2.3, 3.9), oval(5.6, 7.4, 3.2, 4.7), oval(7, 7, 3.8, 5), oval(7.6, 7, 3.8, 5)]
    s.loft(foot, c, lambda p: (p.lay('#7a6238', step(p.wy + (p.cloud(5, 'foot', octaves=3) - .5) * 1.6, 1.3, .1) * .55), weep(p, (p.w * .5,), 0, (4, 10), strength=.3) if 5 < p.wz.mean() < 8 else None))
    s.shade((6.8, .1, 6), (9.2, 5, 11.4))
    s.box((5.4, 0, 11.4), (10.6, 7.4, 15.4), c, skip=('down',))
    rim, throat = oval(7.6, 6.8, 2.5, 3.5), oval(4, 7.2, 1.3, 1.9)
    for i in range(N): s.skin(rim[i], rim[(i + 1) % N], foot[-1][(i + 1) % N], foot[-1][i], c)
    s.loft([throat, rim], c, lambda p: (p.lay('#6b5a34', step(p.wy, 6.6, 4) * .6), p.lift(-step(p.wy, 7.6, 4) * .22)), inside=True), s.face(throat[::-1], 'void', lambda p: p.lay('#3a3a28', .6))
    seat = ('soft:#7f8a7c', 'plastic:#a29c88')[n]
    a, b = oval(8.1, 6.9, 3.7, 4.9), oval(8.1, 6.8, 2.2, 3.1)
    with s.turned(('y', (0, 9)[n], (8, 0, 12))):
        for i in range(N):
            j = (i + 1) % N
            s.skin(b[i], b[j], a[j], a[i], seat, dust if n else None), s.skin(a[i], a[j], tuple(np.array(a[j]) - (0, .5, 0)), tuple(np.array(a[i]) - (0, .5, 0)), seat), s.skin(b[j], b[i], tuple(np.array(b[i]) - (0, .5, 0)), tuple(np.array(b[j]) - (0, .5, 0)), seat)
    if n == 0:                                                          # the lid up, in its cover
        with s.turned(('x', 3, (0, 8.2, 11.2))):
            s.prism('z', [(8 + 3.7 * math.cos(t), 13 + 4.8 * math.sin(t)) for t in np.arange(12) * math.pi / 6], 10.8, 11.35, 'soft:#7f8a7c', cap=lambda p: (cloth(p, '#7f8a7c', 81, .05, .14), p.lift(-step(np.abs(np.hypot((p.x / p.w - .5) * 2, (p.y / p.h - .5) * 2) - .8), .07, .03) * .09 + step(np.hypot((p.x / p.w - .5) * 2, (p.y / p.h - .5) * 2), .8, .2) * .03)))
        for x, q, t in ((1.9, 5.4, 12), (4.3, 1.4, -24)):
            with s.turned(('y', t, (0, 0, 0)), move=(x, 0, q)):
                s.prism('y', rounded(-.95, -2.2, .95, 2.2, .7), 0, .35, 'soft:#6b4a45', caps=(False, True)), s.skin((.95, .35, -.4), (.8, 1.3, -.6), (-.8, 1.3, -.6), (-.95, .35, -.4), 'soft:#6b4a45', both=True), s.skin((.8, 1.3, -.6), (.6, .5, -2.1), (-.6, .5, -2.1), (-.8, 1.3, -.6), 'soft:#7f5a52'), s.skin((.95, .35, -.4), (.6, .35, -2.1), (.6, .5, -2.1), (.8, 1.3, -.6), 'soft:#7f5a52'), s.skin((-.8, 1.3, -.6), (-.6, .5, -2.1), (-.6, .35, -2.1), (-.95, .35, -.4), 'soft:#7f5a52')
        for y, t in ((0, 0), (1.9, 1)):                                 # paper, for later
            s.cyl('y', (13.7, 9.6 + t * .2), 1.15, y, y + 1.9, 'paper', sides=8, detail=2, cap=lambda p: p.lay('#4a4438', p.disc(p.w / 2, p.h / 2, p.w * .2, .2)))
    else:
        with s.turned(('x', -76, (0, .3, 4)), ('y', 16, (3, 0, 4))): s.prism('z', [(2.8 + 2.9 * math.cos(t), 4.8 + 4.3 * math.sin(t)) for t in np.arange(12) * math.pi / 6], 3.4, 4, 'plastic:#a29c88', cap=lambda p: scratch(p, 4, 9, 9, 6, '#4a463a', .7, .8))
    # the cistern, its basin and spout
    t0, t1, z0, z1, y0, y1 = 3.3, 12.7, 12, 15.8, 7.8, 13.6
    crack = lambda p: (scratch(p, 11, 1, 13, 6, '#4a4438', .7, .8), scratch(p, 13, 6, 12, 11, '#4a4438', .7, .8), scratch(p, 13, 6, 17, 9, '#4a4438', .6, .6)) if n else None
    s.prism('y', rounded(t0, z0, t1, z1, .8), y0, y1, c, on=lambda p: crack(p) if p.w > 14 and p.wz.mean() < 12.5 else None, caps=(True, False))
    rows = [[(x, h, z) for x, z in rounded(t0 - o, z0 - o, t1 + o, z1 + min(o, .15), .9)] for h, o in ((y1, .25), (y1 + .8, .25), (y1 + .8, -.7), (y1 + .2, -1.2))]
    if n == 0:
        s.loft(rows[:2], c), [s.skin(rows[2][i], rows[2][(i + 1) % 8], rows[1][(i + 1) % 8], rows[1][i], c, dust) for i in range(8)]
        s.loft([rows[3], rows[2]], c, inside=True), s.face(rows[3][::-1], c, lambda p: (p.lift(-.12), p.lay('#7a6238', p.disc(p.w * .5, p.h * .5, 4, 2) * .4), p.lay('#1b1f1e', p.disc(p.w * .5, p.h * .55, .9, .3))))
        s.tube([(8, y1 + .3, 14.9), (8, y1 + 3, 14.9), (8, y1 + 3.6, 14.2), (8, y1 + 3.2, 13.4)], .34, 'chrome', sides=5)
        s.cyl('y', (10.6, 14.3), .85, y1 + .8, y1 + 2, 'plastic:#8f7a8a', sides=8, r2=.5, caps=(False, True))
    else:                                                               # open: the float and its arm, a brown line
        s.face([(x, y1 - .001, z) for x, z in rounded(t0 + .7, z0 + .7, t1 - .7, z1 - .7, .5)][::-1], 'void'), [s.skin((*(rounded(t0 + .7, z0 + .7, t1 - .7, z1 - .7, .5)[i][:1]), y1, rounded(t0 + .7, z0 + .7, t1 - .7, z1 - .7, .5)[i][1]), (*(rounded(t0 + .7, z0 + .7, t1 - .7, z1 - .7, .5)[(i + 1) % 8][:1]), y1, rounded(t0 + .7, z0 + .7, t1 - .7, z1 - .7, .5)[(i + 1) % 8][1]), (rounded(t0, z0, t1, z1, .8)[(i + 1) % 8][0], y1, rounded(t0, z0, t1, z1, .8)[(i + 1) % 8][1]), (rounded(t0, z0, t1, z1, .8)[i][0], y1, rounded(t0, z0, t1, z1, .8)[i][1]), c) for i in range(8)]
        s.tube([(11.6, y1 + .2, 14), (8, y1 + .6, 13.9), (6, y1 + .2, 13.8)], .15, 'brass', sides=3), s.cyl('x', (y1 + .1, 13.8), .8, 4.6, 6.2, 'plastic:#8a5a44', sides=7)
    s.tube([(t0, 11.6, 13), (t0 - .5, 11.6, 13), (t0 - .6, 11, 12.4), (t0 - .6, 10.6, 11.4)], .24, 'chrome', sides=4)
    s.tube([(12.7, 8.8, 14.4), (13.8, 8.6, 14.6), (13.9, 5, 15), (13.9, 4.4, 15.8)], .25, 'chrome', sides=4), s.box((13.4, 5, 14.4), (14.4, 5.8, 15.4), 'chrome')
    return s


# --- Shops -----------------------------------------------------------------------------------------------------------


@makes('magazine_rack')
def magazine_rack(k):
    looks(k, 'magazine_rack', {'': [_newsstand(n) for n in range(3)]})
    k.shape('magazine_rack', [(0, 0, 4, 16, 8, 16), (0, 8, 9, 16, 16, 16)])


COVERS = ('#8a5a4c', '#5b7384', '#a08a4c', '#6b7a5c', '#8c8877', '#6a4f63', '#4c5a5f', '#a3765a')


def _cover(seed: int):
    """A magazine's face, sun-bleached: its name across the top, and under it a singer, a car, a hill, a train, a dish, the week's
    scandals in block letters, a ball player, or a young woman in a coat; lines of print at the side."""
    def on(p):
        r = p.rng('cover', seed)
        a, b, kind, W, H = COVERS[seed % 8], COVERS[(seed * 3 + 1) % 8], seed % 8, p.w, p.h
        box = lambda x0, y0, x1, y1, soft=.15: p.box(W * x0, H * y0, W * x1, H * y1, soft)
        disc = lambda x, y, q, soft=.3: p.disc(W * x, H * y, W * q, soft)
        p.lay(tone(a), .92, .55)
        name = TITLES[kind]
        skin, hair = tone('#b59a80'), '#2e2722'
        if kind == 5:                                                   # the week's scandals
            p.lay(tone('#b5ab90'), box(-.1, .34, 1.1, 1.1)), p.lay(tone('#8a443a'), box(-.1, -.1, 1.1, .32), .55), text(p, name, W * .5, H * .03, H * .27, '#cfc6ac', anchor='middle', worn=.08)
            for y, w, c in ((.4, .8, '#33322d'), (.54, .62, '#8a443a'), (.68, .72, '#33322d'), (.8, .5, '#33322d')):
                for x in np.arange(.08, w, .15): p.lay(c, box(x, y, x + .11, y + .09) * .75)
        else:
            if kind == 1: p.lay(tone('#9fa79c'), box(-1, .3, 2, .62, .5) * .8), p.lay('#5a5d58', box(-1, .62, 2, .86) * .7), p.lay(tone(b), np.maximum(box(.1, .56, .94, .72, .4), box(.28, .45, .74, .6, .5))), p.lay('#1f2526', box(.34, .48, .68, .56) * .8), [p.lay('#1c1c1b', disc(q, .72, .1)) for q in (.27, .76)]
            if kind == 2:                                               # a dish from above
                p.lay(tone('#6d5540'), box(-1, .26, 2, .84)), p.lay(tone('#b9b8a8'), disc(.52, .56, .36)), p.lift(-(disc(.52, .56, .28) - disc(.52, .56, .24)) * .1)
                p.lay(tone('#9a6a3c'), disc(.46, .56, .17)), p.lay(tone('#6f7f4c'), disc(.64, .5, .09)), p.lay(tone('#a04a36'), disc(.6, .63, .07))
            if kind == 3:                                               # an express, head on
                p.lay(tone('#8d9b92'), box(-1, .26, 2, .86) * .8), p.lay('#5f5a4e', step(p.y / H - .74, 0, .02) * .7), p.lay(tone('#b9b096'), np.maximum(box(.2, .4, .82, .8, .3), disc(.51, .44, .31) * (p.y < H * .5))), p.lay(tone('#8a443a'), box(.2, .62, .82, .7)), p.lay('#1f2526', box(.27, .43, .75, .55) * .9), [p.lay('#d8d0b0', disc(q, .745, .05)) for q in (.3, .72)]
            if kind == 4: p.lay(tone('#8fa0a0'), box(-1, .24, 2, .84, .4) * .8), p.lay(tone('#6c7a78'), step(p.y / H - .42 - np.abs(p.x / W - .58) * .5, 0, .03) * (p.y < H * .86)), p.lay('#c4c6ba', step(p.y / H - .42 - np.abs(p.x / W - .58) * .5, 0, .03) * (p.y < H * (.5 + .03 * np.sin(p.x * 2)))), p.lay(tone('#5f6e50'), box(-1, .7, 2, .86, .5))
            if kind == 6: p.lay(tone('#7f8c6a'), box(-1, .66, 2, .9)), p.lay(tone('#b9b8a8'), box(.36, .5, .66, .84, .4)), p.lay(skin, disc(.5, .42, .1)), p.lay('#35506a', disc(.5, .37, .12) * (p.y < H * .4)), p.lay('#7a5a3a', p.draw(lambda d, at: d.line([at(W * .6, H * .54), at(W * .86, H * .28)], fill=255, width=8)))
            if kind == 7: p.lay(tone(b), box(.3, .5, .74, 1.1, .5), .45), p.lay(hair, np.maximum(disc(.52, .4, .17), box(.37, .4, .67, .56, .4)) * .9), p.lay(skin, disc(.52, .43, .105))
            if kind == 0: p.lay(tone(b), disc(.36, 1.02, .5)), p.lay(hair, disc(.4, .5, .3) * .9), p.lay(skin, np.maximum(disc(.42, .56, .21), box(.32, .66, .5, .8, .3))), p.lay('#7a3f36', box(.38, .665, .5, .69) * .8)
            p.lay(tone(b), box(-.1, -.1, 1.1, .25) * .9, .6), text(p, name, W * .06, H * .03, H * .2, '#cfc6ac', worn=.08, gap=.6)
            for y in (.31, .38, .45) if kind in (0, 6) else (.9,): p.lay(tone('cream'), box(.6 if kind == 0 else .06, y, (.7 if kind == 0 else .2) + .25 * r.random(), y + .045) * .8)
        if seed % 3 == 0: p.lay(tone('#a8924e'), disc(.8, .84, .15)), p.lay('#5a3226', box(.72, .82, .88, .86) * .7)
        p.lay('#a39a80', .13), p.lift(-p.box(p.w - .8, -1, p.w + 1, p.h + 1, .3) * .12), p.lay('#8c7c56', p.patches(.2, 7, 'damp', edge=.4) * .25)
    return on


def _newsstand(n: int) -> Solid:
    """A shop's magazine stand: three steps of sloping shelf, each with its lip; half of them read to pieces, some on the floor."""
    s = Thing('magazine_rack', along='x', dirt=.9)
    steel, lip = 'office:#8a8f86', 'office:#6d7a7c'
    for x in (0, 15.4):
        with s.only(**{'west' if x < 8 else 'east': False}): s.prism('x', [(0, 3.6), (4, 3.6), (8, 7), (12, 10.4), (16, 13), (16, 15.8), (0, 15.8)], x + .1, x + .5, steel)
    run(s, (0, 0, 15.2), (16, 15.8, 15.7), steel, {'south': lambda p: (frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .7, .08), p.lay('#4c5a45', step(p.y / p.h, .8, 1.05) * .4))}, skip=('north',), end=.7)
    run(s, (0, 0, 4.4), (16, 2, 5), 'plastic:dark', skip=('south',), end=.55), run(s, (0, 15.7, 14.2), (16, 16.4, 15.75), steel, {'up': dust}, end=.05)
    tiers = ((2, 4.4, 6.8, 7.4), (6.8, 8, 11.4, 11), (11.4, 11.4, 16.4, 14.4))
    left = {0: ((1, 0, 2), (3, 4, None), (5, 6, 7)), 1: ((None, 8, 9), (10, None, 11), (12, 13, None)), 2: ((None, None, 14), (None, 15, None), (16, None, 17))}[n]
    for row, (ya, za, yb, zb) in enumerate(tiers):
        s.quad([(16, yb, zb), (16, ya, za), (0, ya, za), (0, yb, zb)], steel, on=lambda p: (dust(p, *[(2 + i * 10.4, 2, 10 + i * 10.4, p.h) for i in range(3)]), p.lift(-p.box(-1, 0, p.w + 1, 1.2, .3) * .1)))
        run(s, (0, ya, za - .7), (16, ya + .25, za + .1), steel), run(s, (0, ya, za - 1), (16, ya + 1.5, za - .7), lip, {'north': lambda p: p.lay(tone('cream'), p.box(-1, .6, p.w + 1, 1.8, .1) * .35)})
        slope = math.degrees(math.atan2(zb - za, yb - ya))
        for i, seed in enumerate(left[row]):
            if seed is None: continue
            x1 = 15.4 - i * 5.1
            with s.turned(('x', slope, (0, ya + .25, za)), ('z', ((seed * 7) % 5 - 2) * 1.2, (x1 - 2.2, ya, 0))):
                t = .25 + .3 * (seed % 3)
                s.box((x1 - 4.4, ya + .25, za - t), (x1, ya + 5.5 - .5 * (seed % 2), za - .03), {'north': 'paper', 'all': 'pages'}, {'north': _cover(seed)}, skip=('down',) if row == 2 else ('south', 'down'), detail=2, loose=True)
    if n == 1:
        with s.turned(('y', 27, (0, 0, 0)), move=(5, 0, 1.4)): s.box((-2.2, 0, -2.7), (2.2, .3, 2.7), {'up': 'paper', 'all': 'pages'}, {'up': _cover(21)}, skip=('down',), detail=2, loose=True)
    if n == 2:
        for x, z, t, seed in ((4, .6, -34, 25), (10.6, 1.8, 14, 26)):
            with s.turned(('y', t, (0, 0, 0)), move=(x, 0, z)): s.quad([(-4, .5, -2.4), (-4, .1, 2.4), (0, .25, 2.4), (0, .4, -2.4)], 'paper', on=_cover(seed), both=True, detail=2), s.quad([(0, .4, -2.4), (0, .25, 2.4), (4, .1, 2.4), (4, .7, -2.4)], 'paper', on=_news, both=True, detail=2)
    return s


@makes('izakaya_counter')
def izakaya_counter(k):
    looks(k, 'izakaya_counter', {'': [_bar(n) for n in range(3)]})
    k.shape('izakaya_counter', [(0, 0, 4, 16, 14, 14), (0, 14, 0, 16, 16, 14), (0, 16, 11, 16, 18, 15)])


def _bar(n: int) -> Solid:
    """A pub's counter: a thick plank worn pale by elbows, a step behind it where dishes were set down, planks below, a rail for the feet."""
    s = Thing('izakaya_counter', along='x', dirt=.9)
    dark, plank = 'veneer:#5c4230', 'boards_up:#5a4231'

    def rub(p):
        p.lay('#b0946a', step(p.y / p.h + (p.cloud(16, 'elbows', octaves=3) - .5) * .5, .5, .95) * .32), p.lift(-p.every(p.h / 2, .6, 'y', p.h / 2 - .3) * .1)
        for i, (x, y) in enumerate(((7, 9), (24, 6), (18, 14))): p.lay('#33241a', np.clip(p.disc(x + n * 2, y, 2.3, .4) - p.disc(x + n * 2, y, 1.7, .4), 0, 1) * .4)
        dust(p, much=.24)
    run(s, (0, 14, .4), (16, 16, 11.4), 'veneer:#8f6f4a', {'up': rub, 'north': lambda p: p.lift(p.box(-1, 0, p.w + 1, .8, .3) * .08)})
    run(s, (0, 14, 11.4), (16, 18, 15.4), dark, {'up': lambda p: dust(p, much=.4)}), run(s, (0, 18, 11.1), (16, 18.5, 15.6), dark, {'up': lambda p: dust(p, (4, 2, 12, 6), much=.4)})
    run(s, (0, 1.4, 4.6), (16, 14, 5.4), plank, {'north': lambda p: p.lay('#7a6248', step(p.y / p.h + (p.cloud(8, 'kicks', octaves=3) - .5) * .5, .62, 1) * .4)}, skip=('south',))
    run(s, (0, 0, 5), (16, 1.4, 14.6), 'plastic:dark'), run(s, (0, 12.6, 4), (16, 14, 4.6), dark, skip=('south', 'up'))
    s.box((0, 1.4, 14), (16, 14, 14.4), 'veneer:#7a6650', {'south': lambda p: ([p.lay('#1b1814', p.box(2, y, p.w - 2, y + 8, .2) * .8) for y in (3, 14)], p.lay(GRIME, p.patches(.3, 9, 'grease', edge=.4) * .5))}, only=('south',))
    with s.only(west=False): s.box((0, 1.4, 5.4), (.7, 14, 14.4), plank, skip=('up', 'down', 'east', 'south'))
    with s.only(east=False): s.box((15.3, 1.4, 5.4), (16, 14, 14.4), plank, skip=('up', 'down', 'west', 'south'))
    with s.only(every=('x', 2)):
        s.prism('x', [(10, 4.6), (14, 4.6), (14, 1.4), (13, 1.4)], 7.4, 8.6, dark, caps=(True, True))
        s.box((7.5, 2.6, 2.4), (8.5, 3.4, 4.6), 'iron', skip=('south',))
    run(s, (0, 2.4, 1.5), (16, 3.6, 2.6), 'veneer:#6b4e38', {'up': lambda p: p.lay('#a48c69', p.box(-1, .6, p.w + 1, p.h - .4, .5) * step(p.cloud(14, 'soles', octaves=2), .35, .7) * .5)})
    y = 16
    if n == 0:                                                          # what every place has set out; a menu in its stand
        bottle(s, (13.4, y, 9.2), '#3a2a22', 3.2, .7, label_='#8a4a3e'), s.cyl('y', (11.6, 9.4), .62, y, y + 1.7, 'glazed:#a5a69a', sides=7, caps=(False, True), cap=lambda p: p.lay('#8a463c', p.disc(p.w / 2, p.h / 2, p.w * .3)))
        s.cyl('y', (9.4, 9.2), .95, y, y + 2.6, 'veneer_up:#7a5a3c', sides=7, caps=(False, True), cap=lambda p: p.lay('#1b1814', p.disc(p.w / 2, p.h / 2, p.w * .42)))
        for a, b in ((7, 0), (-9, 60), (11, 130), (4, 220), (-6, 300)):
            with s.turned(('z', a, (9.4, y, 9.2)), ('y', b, (9.4, 0, 9.2))): s.box((9.55, y + 2, 9.1), (9.75, y + 4.6, 9.3), 'veneer_up:#b39a6c', skip=('down',))
        with s.turned(('y', -13, (4, 0, 7))):
            s.box((2, y, 6.7), (6, y + .5, 7.7), dark, skip=('down',)), s.box((2.3, y + .5, 7), (5.7, y + 5, 7.3), 'paper', {'north': _menu, 'south': _menu}, skip=('down',), detail=4)
        _saucer(s, 7, y, 4), sheet(s, 11.4, y, 4.4, 20, (3, 2), curl=0)
    if n == 1:                                                          # the last round
        _jug(s, 5, y, 5.6, 20), _jug(s, 11.8, y, 8.4, -50, lying=True), _saucer(s, 8.4, y, 4.2, 1.7), _saucer(s, 8.5, y + .4, 4.3, 1.5), _saucer(s, 13.2, y, 4.6, 1.3)
        for i, a in enumerate((12, 21)):
            with s.turned(('y', a, (0, 0, 0)), move=(11.4, y + .02 + i * .08, 3.4 + i * .5)): s.box((-2, 0, -.12), (2, .22, .12), 'veneer:#b39a6c', skip=('down',))
        s.loft([ring(3, 18.5, 13.4, .7, n=7), ring(3, 19.6, 13.4, .8, n=7), ring(3, 20.8, 13.4, .35, n=7), ring(3, 21.4, 13.4, .5, n=7)], 'glazed:#8f958b', top='void'), s.cyl('y', (5, 13.2), .5, 18.5, 19.4, 'glazed:#8f958b', sides=7, cap=lambda p: p.lay('#2b2622', p.disc(p.w / 2, p.h / 2, p.w * .35)))
    if n == 2:                                                          # wiped, and never opened again
        s.cyl('y', (12, 7.6), 1.3, y, y + .8, 'glazed:#6b4a3c', sides=8, caps=(False, True), cap=lambda p: (p.lay('#24201c', p.disc(p.w / 2, p.h / 2, p.w * .38)), p.lay('#a39a86', p.patches(.4, 2, 'ash', edge=.2) * p.disc(p.w / 2, p.h / 2, p.w * .36) * .8)))
        s.skin((6.4, y + .5, 4), (6, y + .15, 7), (9.4, y + .4, 7.6), (9.2, y + .15, 3.8), 'soft:#8f8a78', _checked), s.skin((6.4, y + .5, 4), (9.2, y + .15, 3.8), (9, y + .05, 3.2), (6.6, y + .05, 3.4), 'soft:#8f8a78', _checked)
        s.box((9.4, 18.5, 12.4), (14, 19.3, 14.4), 'glazed:#59686b', {'up': lambda p: (panel(p, 1, 1, p.w - 1, p.h - 1, '#3f4a4c', -.1), dust(p, much=.4))}, skip=('down',))
    return s


def _menu(p) -> None:
    """A pub's list, brushed in columns."""
    p.lay('#8c7c56', p.patches(.4, 8, 'grease', edge=.4) * .4), p.lay('#8a463c', p.box(1.4, 1.4, p.w - 1.4, 2.6, .1) * .8)
    for i, w in enumerate(('焼鳥', '枝豆', '冷奴')): text(p, w, p.w - 9 - i * 8.4, 5, 7.4, '#2c2a26', down=True, worn=.1)


def _saucer(s: Thing, x, y, z, r: float = 1.4, c: str = '#9aa09a') -> None:
    s.loft([ring(x, y, z, r * .5, n=9), ring(x, y + .35, z, r, n=9)], f'glazed:{c}'), s.loft([ring(x, y + .1, z, r * .5, n=9), ring(x, y + .35, z, r - .02, n=9)], f'glazed:{c}', lambda p: p.lay('#5d7486', .25), inside=True)
    s.face(ring(x, y + .1, z, r * .5, n=9)[::-1], f'glazed:{c}', lambda p: p.lay('#5a4326', p.disc(p.w * .5, p.h * .5, p.w * .3, 1) * .5))


def _jug(s: Thing, x, y, z, turn: float, lying: bool = False) -> None:
    """A beer mug: thick clouded glass with a dried foot of beer."""
    g = 'plastic:#8f9f98'
    with s.turned(*([('z', 90, (0, 0, 0))] if lying else []), ('y', turn, (0, 0, 0)), move=(x, y + 1.2 * lying, z)):
        s.cyl('y', (0, 0), 1.25, 0, 3.4, g, sides=8, caps=(lying, True), on=lambda p: (p.lift(p.box(p.w * .3, 0, p.w * .5, p.h, .3) * .13), p.lay('#7a5c2c', step(p.y / p.h, .74, .84) * .6), p.lift(-p.box(-1, p.h - .8, p.around + 1, p.h, .2) * .1)), cap=lambda p: p.lay('#3b423e', p.disc(p.w / 2, p.h / 2, p.w * .38)))
        s.tube([(1.1, 2.9, 0), (2.3, 2.7, 0), (2.3, 1, 0), (1.1, .7, 0)], .28, g, sides=4, ends=False)


@makes('bar_stool')
def bar_stool(k):
    looks(k, 'bar_stool', {'': [_stool(0), _stool(1)]})
    k.shape('bar_stool', [(4, 0, 4, 12, 11, 12)])


def _stool(n: int) -> Solid:
    """A pub's stool, round red seat on four splayed legs; the other's cover split and tied up with tape."""
    s = Thing(f'bar_stool{n}')
    wood, red = 'veneer_up:#5c4230', ('hide:#7a3a34', 'hide:#74403a')[n]
    for i in range(4):
        with s.turned(('x', 8, (0, 9.4, 8)), ('y', 90 * i + 45 + n * 17, (8, 0, 8))): s.box((7.4, .05, 3.6), (8.6, 9.4, 4.8), wood, skip=('up',))
    with s.turned(('y', n * 17, (8, 0, 8))):
        for i, h in enumerate((3.4, 4.4, 3.4, 4.4)):
            with s.turned(('y', 90 * i, (8, 0, 8))): s.box((4.9, h, 4.5), (11.1, h + .8, 5.1), 'veneer:#5c4230', {'up': lambda p: p.lay('#a48c69', p.box(p.w * .25, -1, p.w * .75, p.h + 1, 2) * .5)}, skip=('west', 'east'))
    with s.turned(('z', n * 2, (8, 9, 8))):
        s.cyl('y', (8, 8), 3.8, 8.7, 9.4, 'veneer:#5c4230', sides=12, caps=(True, False))

        def seat(p):
            r = np.hypot(p.x - p.w / 2, p.y - p.h / 2)
            p.lift(step(r, p.w * .4, 0) * .06 - step(np.abs(r - p.w * .4), .8, .2) * .09), p.lift(-p.disc(p.w / 2, p.h / 2, 1.6, 2.2) * .13), p.lay('#4a2521', p.disc(p.w / 2, p.h / 2, 1.1, .3) * .7), dust(p, much=.26)
            if n:
                m = p.draw(lambda d, at: d.polygon([at(p.w * .2, p.h * .4), at(p.w * .45, p.h * .3), at(p.w * .7, p.h * .44), at(p.w * .5, p.h * .54), at(p.w * .34, p.h * .52)], fill=255))
                p.lift(-np.clip(p.shift(m, .7, .7) - m, 0, 1) * .16), p.lay(tone('#a8986a'), m * .95, .5 + (p.cloud(2, 'foam', octaves=2) - .5) * .5), p.lay('#87897b', p.box(p.w * .5, p.h * .6, p.w * .86, p.h * .7, .1) * .85)
        s.loft([ring(8, 9.4, 8, 4.1, n=12), ring(8, 10.5, 8, 4.25, n=12), ring(8, 11.2, 8, 3.6, n=12)], red, lambda p: p.lift(-step(np.abs(p.wy - 9.7), .25, .05) * .16), top=red, cap=seat)
        s.shade((5.4, 9.4, 5.4), (10.6, 11, 10.6))
    return s


@makes('barber_chair')
def barber_chair(k):
    looks(k, 'barber_chair', {'': [_barber(0), _barber(1)]})
    k.shape('barber_chair', [(3, 0, 3, 13, 9, 13), (3, 9, 11, 13, 16, 15), (2, 9, 4, 4, 12, 12), (12, 9, 4, 14, 12, 12)])


def _barber(n: int) -> Solid:
    """A barber's chair: iron and enamel, red leather buttoned in lozenges, a footrest, a lever at its side. The cape still hangs over an
    arm; or it is laid back for a shave, its seat burst, a towel left on it."""
    s = Thing(f'barber_chair{n}')
    iron, red, chrome = 'glazed:#a3a294', 'hide:#6e3831', 'chrome'
    rust = lambda p: p.lay(BROWNED, step(p.wy + (p.cloud(4, 'foot', octaves=3) - .5) * 1.4, .7, 0) * .8, .45)
    s.loft([ring(8, 0, 8.4, 5, n=12), ring(8, .7, 8.4, 5, n=12), ring(8, 1.3, 8.4, 4.2, n=12), ring(8, 1.9, 8.4, 2, n=12)], iron, rust, top=iron, cap=dust)
    s.shade((5, .1, 5.4), (11, 1.6, 11.4))
    s.cyl('y', (8, 8.4), 1.7, 1.9, 4, chrome, sides=10, caps=(False, False)), s.cyl('y', (8, 8.4), 2.3, 4, 5.4, iron, sides=10, caps=(True, False))
    with s.turned(('y', (14, -31)[n], (8, 0, 8.4))):
        s.box((4.2, 5.4, 4.6), (11.8, 6.6, 12.4), iron, {'side': lambda p: (p.lift(-p.box(1, .7, p.w - 1, p.h - .7, .3) * .07), bolts(p, 1.4))})
        s.tube([(12, 6, 8.4), (13.4, 6, 8), (13.8, 7.6, 6.4), (13.9, 9.2, 5.4)], .3, chrome, sides=5), s.cyl('y', (13.9, 5.4), .5, 9, 10.2, 'plastic:#2b2f30', sides=6)

        def seat(p):
            p.lift(p.disc(p.w / 2, p.h * .5, p.w * .36, 5) * .06 - (1 - p.box(1.2, 1.2, p.w - 1.2, p.h - 1.2, .5)) * .09)
            for a in ((.3, .2, .42, .34), (.42, .34, .4, .5), (.7, .3, .6, .42)): scratch(p, *(c * (p.w, p.h)[i % 2] for i, c in enumerate(a)), '#3a1c19', .5, .7)
            if n:                                                       # the leather has split along its seam and the horsehair comes out
                m = p.draw(lambda d, at: d.polygon([at(p.w * x, p.h * y) for x, y in ((.24, .42), (.4, .36), (.62, .4), (.8, .5), (.66, .54), (.6, .62), (.42, .56), (.34, .5))], fill=255))
                p.lift(-np.clip(p.shift(m, 1, 1) - m, 0, 1) * .16), p.lay(tone('#a08c58'), m, .55 + (p.cloud(2, 'hair', octaves=2) - .5) * .7), p.lay('#4a2b22', np.clip(m - p.shift(m, .8, .9), 0, 1) * .6)
            dust(p, much=.3)
        puff = lambda p: p.lift(-p.box(-1, p.h * .5 - .3, p.w + 1, p.h * .5 + .3, .3) * .12)
        s.prism('x', [(6.6, 3.4), (8.5, 3.1), (9.1, 3.8), (9, 12.4), (6.6, 12.4)], 4.1, 11.9, (red, red), on=lambda p: seat(p) if p.wy.mean() > 8.8 else puff(p), cap=puff, detail=1.5)
        # its back leans, buttoned, with a pillow for the head
        with s.turned(('x', (13, 38)[n], (0, 8.6, 12.2))):
            s.box((4.4, 7.4 + n, 12.9), (11.6, 17.4, 13.5), iron, {'south': lambda p: (frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .7, .09), scratch(p, 3, 8, 8, 14, '#6f6e62'))})

            def buttons(p):                                             # lozenges: a crease along every slanting line, a button where they cross
                a, b = p.w / 3, p.h / 3.2
                u, v = (p.x - p.w / 2) / a + (p.y - p.h * .48) / b, (p.x - p.w / 2) / a - (p.y - p.h * .48) / b
                near = lambda c: np.abs(c - np.round(c))
                crease = np.minimum(near(u), near(v))
                inner = p.box(1.6, 1.6, p.w - 1.6, p.h - 1.6, 1)
                p.lift((step(crease, .5, .1) * -.13 + step(crease, .1, .02) * -.09 + .05 + ((v - np.round(v)) - (u - np.round(u))) * .05) * inner)
                p.lay('#371a17', step(np.hypot(near(u), near(v)), .19, .1) * inner * .8)
                p.lift(-(1 - p.box(1, 1, p.w - 1, p.h - 1, .5)) * .07), dust(p, much=.12)
            s.prism('z', rounded(4.2, 8.8, 11.8, 17.2, 1), 11.5, 12.9, red, on=puff, cap=buttons, detail=2)
            up = (0, -1.3)[n]
            for x in (6.2, 9.4): s.box((x, 17.3, 12.4), (x + .4, 20.4 + up, 12.75), chrome, skip=('down',))
            s.prism('x', [(18 + up, 11.7), (18.6 + up, 11.2), (20 + up, 11.2), (20.6 + up, 11.8), (20.4 + up, 12.6), (18.2 + up, 12.6)], 5.2, 10.8, red, on=lambda p: p.lift(-p.every(p.w / 2, .7, 'x', p.w / 2 - .35) * .12))
            if n:                                                       # the towel for a hot shave, over the head rest
                c, w = 'soft:#a8a797', lambda p: (cloth(p, '#a8a797', 91, .09, .25), p.lay('#66798a', step(np.abs(p.wx - 6.6), .16, .06) * .5))
                s.skin((8.9, 19.4, 9.8), (8.9, 15.6, 11.2), (6, 16.3, 11.1), (6, 19.4, 9.8), c, w), s.skin((6, 19.4, 9.8), (6, 19.5, 12.7), (8.9, 19.5, 12.7), (8.9, 19.4, 9.8), c, w), s.skin((8.9, 19.5, 12.72), (8.9, 17.2, 12.95), (6, 16.8, 12.95), (6, 19.5, 12.72), c, w, both=True)
        # arms: enamel posts, a leather pad
        for x in (2.5, 12.1):
            s.prism('x', [(6, 5.6), (11.2, 4.6), (11.2, 12), (6, 11.2)], x + .5, x + .9, iron, cap=lambda p: (p.lift(-p.box(2.2, 2.2, p.w - 2.2, p.h - 2.2, .4) * .1), bolts(p, 1.3)))
            s.box((x, 11.2, 3.8), (x + 1.4, 12.3, 12), red, {'up': lambda p: (p.lay('#a07a5c', p.box(.4, 1, p.w - .4, 7, .8) * .4), dust(p, much=.2)), 'side': puff}), s.box((x + .2, 11.1, 3.5), (x + 1.2, 12.2, 3.8), chrome, skip=('south',))
        # the footrest swings out before it
        for x in (5, 10.6): s.tube([(x + .2, 6, 4.8), (x + .2, 5, 2.6), (x + .2, 2.8, 1)], .3, chrome, sides=4)
        with s.turned(('x', -28, (0, 2.8, 1))): s.box((4.2, 2.3, -.8), (11.8, 2.9, 2.6), iron, {'up': lambda p: ribs(p, 3, 1.4, 'x', high=.12)}), s.box((4, 2.2, -1.1), (12, 3.1, -.8), chrome)
        if n: return s
        # the cape
        w = lambda p: (p.lay('#7d8f94', step(np.abs((p.wz + p.wy * .1 + 40) % 1.7 - .85), .22, .1) * .5), p.lift((p.cloud(5, 'crease', octaves=2) - .5) * .12))
        c = 'soft:#a5a698'
        for (a, b), (d, e) in (((5.6, 8), (4.2, 3.4)), ((8, 10.4), (3.4, 5))):
            s.skin((1.9, 12.45, a), (1.9, 12.45, b), (4.1, 12.5, b), (4.1, 12.5, a), c, w), s.skin((1.9, 12.45, a), (1.5, d, a - .2), (1.3 + .3 * (a < 7), e, b), (1.9, 12.45, b), c, w, both=True), s.skin((4.1, 12.5, b), (4.4, 9.6, b), (4.4, 9.8, a), (4.1, 12.5, a), c, w, both=True)
    return s


TITLES = ('生活', '旅行', '料理', '鉄道', '山河', '週刊', '野球', '月刊')        # by what is on it
