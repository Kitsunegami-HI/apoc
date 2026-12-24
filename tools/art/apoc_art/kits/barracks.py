"""What people lived with in barracks, sickbays and port offices: beds, tables, lockers, stoves, basins, and what hangs on the wall
for an emergency. Bare steel under dull paint, cloth that has been slept in, everything numbered and nothing of it new."""
from __future__ import annotations

import math

import numpy as np
from PIL import Image

from .. import materials
from ..marks import *
from ..marks import runs as weep
from ..materials import DUST, GRIME, RUST, STEEL, mat, soil, tone
from ..solid import Mat, Patch, num
from ..solid import Solid as Plain
from ..surface import Paint, Tone, seed_of, step
from . import makes
from .barriers import bag, loft, prism, relief
from .retail import dust, loop, looks, pot
from .retail import run as straight

ARMY, ARMY_DARK, HAMMER, CREAM, PORT = 'coat:#646a56', 'coat:#4b5145', 'coat:#6e736b', 'stove_enamel:#b3b1a0', 'coat:#5a6c74'
BLOOD, OLD = '#4b2c24', '#6d5a3c'                                       # both long dry


# --- Own materials ---------------------------------------------------------------------------------------------------


def _wool(colour: str, key: str, nap: float = .02, lie: float = .34) -> Paint:
    """A blanket or a coat that lies as it was thrown: soft hollows, a few sharp creases, worn thin in places."""
    p = Paint(2, 2, 'wool', key).fill(tone(colour, .95), .5)
    h = p.cloud(15, 'lie', octaves=3, stretch=1.3)
    relief(p, h, lie, 1.4)
    r = p.rng('creases')
    lines = []
    for _ in range(13):
        x, y, a, n = r.random() * p.w, r.random() * p.h, r.normal(1.2, .7), 6 + r.random() * 15
        lines.append([(x, y), (x + np.cos(a) * n * .5 + r.normal(0, 1.4), y + np.sin(a) * n * .5), (x + np.cos(a) * n, y + np.sin(a) * n)])
    c = p.draw(lambda d, at: [d.line([at(*q) for q in ln], fill=255, width=4, joint='curve') for ln in lines], .35)
    p.lift(-c * .085), p.lift(np.clip(p.shift(c, .9, .7) - c, 0, 1) * .06)
    p.lift((p.cloud(1.5, 'nap', octaves=2) - .5) * nap * 2)
    p.lay(DUST, p.patches(.3, 17, 'thin', edge=.5) * .16, .8), p.lay(GRIME, p.patches(.2, 14, 'stain', edge=.4) * .22, .9)
    return p


def _ticking(across: str = 'x') -> Paint:
    """Mattress ticking: grey-blue stripes on what was once white, yellowed and water marked."""
    p = Paint(2, 2, 'ticking', across).fill(tone('#b1aa93', .8), .55)
    p.lay(tone('#5a6a72'), np.maximum(p.every(8, 1.7, across, 2), p.every(8, .7, across, 4.4) * .8) * .72, .45)
    p.lift((p.cloud(11, 'lumps', octaves=2) - .5) * .06)
    m = p.cloud(19, 'water', octaves=4)
    p.lay('#8c7a52', step(m, .62, .7) * .22), p.lay('#6f5d3a', step(np.abs(m - .66), .045, .01) * .3)
    return p


def _stainless() -> Paint:
    """Kitchen steel: brushed, dull, a bloom of grease and hard water."""
    p = materials._steel(Tone('#4a5456', '#6f7a7a', '#939c99', '#b2b8b1', '#cbcfc6'), 'stainless', .55, .006)
    p.lay('#7d7a68', p.patches(.3, 20, 'grease', edge=.5) * .16)
    return p


def _soot() -> Paint:
    p = Paint(2, 2, 'cast').fill(Tone('#1b1c1c', '#2b2c2b', '#3c3d3a', '#52534e', '#6b6a62'), .46)
    p.lift((p.cloud(7, 'cast', octaves=4) - .5) * .07)
    p.lay(RUST, p.patches(.12, 12, 'r', edge=.3) * .4, .35), p.lay('#8b867a', p.patches(.12, 15, 'ash', edge=.5) * .16)
    return p


def _glaze(colour: str) -> Paint:
    """China, or enamel that has kept: smooth, yellowed where water stood on it, fine crazing."""
    p = Paint(2, 2, 'glaze', colour).fill(tone(colour, .8), .55)
    p.lift((p.cloud(17, 'broad', octaves=2) - .5) * .05), p.lift((p.cloud(2, 'dull', octaves=2) - .5) * .015)
    p.lay('#8a7a55', p.patches(.3, 20, 'yellow', edge=.5) * .16), p.lay(GRIME, p.patches(.2, 12, 'grime', edge=.5) * .2, .7)
    for i in range(3): p.lift(-p.crack(*(p.rng('craze', i).random(2) * 60), 9, 40 + i * 70, i, width=.4, fork=1) * .06)
    return p


OLD_RUST = Tone('#2a201c', '#46332a', '#634738', '#7e5d49', '#967660')


def _coat(colour: str) -> Paint:
    """Army paint brushed on over army paint: thick, dull, chalked by the years; it rusts in few places, and those brown."""
    p = Paint(2, 2, 'coat', colour).fill(tone(colour), .5)
    p.lift((p.cloud(30, 'broad', octaves=2) - .5) * .06), p.lift((p.cloud(6, 'rub', octaves=3, stretch=1.8) - .5) * .035)
    p.lay(DUST, p.patches(.3, 22, 'chalk', edge=.5) * .14, .7), p.lay(GRIME, p.patches(.2, 15, 'grime', edge=.5) * .2, .7)
    p.lay(OLD_RUST, p.patches(.012, 6, 'blister', edge=.12) * .3, .6), p.lay(OLD_RUST, p.patches(.003, 6, 'blister', edge=.03) * .8, .5)
    r = p.rng('scratch')
    ln = [(r.random() * p.w, r.random() * p.h, r.normal(0, .6), 2 + r.random() * 7) for _ in range(9)]
    p.lift(p.draw(lambda d, at: [d.line([at(x, y), at(x + np.cos(a) * n, y + np.sin(a) * n)], fill=255, width=1) for x, y, a, n in ln], .1) * .07)
    return p


materials.FAMILIES.setdefault('coat', lambda c: Mat(lambda: _coat(c), edge=.085, chip=OLD_RUST, chips=.2, grime=.5))
materials.FAMILIES.setdefault('tube', lambda c: Mat(lambda: _coat(c), edge=.06, chip=OLD_RUST, chips=.05, grime=.5))      # the same on a tube, all of whose sides have edges
materials.FAMILIES.setdefault('stove_enamel', lambda c: Mat(lambda: _glaze(c), edge=.08, chip=Tone('#26292a', '#3a3d3c', '#55574f'), chips=.05, grime=.5))
materials.FAMILIES.setdefault('china', lambda c: Mat(lambda: _glaze(c), edge=.07, grime=.55))
for _name, _make, _kw in (
        ('brass_old', lambda: materials._steel(Tone('#2f2a1e', '#50472f', '#726646', '#938663', '#b1a684'), 'brass_old', .52, .0), dict(edge=.08, grime=.45)),
        ('wool', lambda: _wool('#6e725d', 'army', .016, .2), dict(edge=.05, grime=.45)), ('wool_grey', lambda: _wool('#767b76', 'grey'), dict(edge=.05, grime=.45)),
        ('wool_ward', lambda: _wool('#7b8678', 'ward', .012, .2), dict(edge=.05, grime=.45)), ('linen', lambda: _wool('#b9b5a3', 'linen', .008), dict(edge=.04, grime=.5)), ('wool_drape', lambda: _wool('#74867b', 'drape', .006), dict(edge=.04, grime=.45)),
        ('ticking', _ticking, dict(edge=.04, grime=.55)), ('ticking_side', lambda: _ticking('y'), dict(edge=.04, grime=.55)),
        ('quilt', lambda: _wool('#5f6552', 'quilt', .012, .24), dict(edge=.05, grime=.45)), ('quilt_in', lambda: _wool('#8c7350', 'lining', .012), dict(edge=.03, grime=.5)),
        ('duck', lambda: _wool('#73755c', 'duck', .03), dict(edge=.05, grime=.55)), ('stainless', _stainless, dict(edge=.085, grime=.4)), ('cast', _soot, dict(edge=.1, grime=.2))):
    materials.PLAIN.setdefault(_name, lambda f=_make, kw=_kw: Mat(f, **kw))


def _buoy() -> Paint:
    p = Paint(2, 2, 'buoy').fill(tone('#99634a'), .5)
    p.lift((p.cloud(22, 'faded', octaves=2) - .5) * .06), p.lift((p.cloud(2, 'grain', octaves=2) - .5) * .015)
    return p


materials.PLAIN.setdefault('buoy', lambda: Mat(_buoy, edge=.05, grime=.3))


# --- Shapes ----------------------------------------------------------------------------------------------------------


class Solid(Plain):
    """A Solid that takes bent skins ({@link skin}): each of their faces is painted flat, and gets its true corners back when
    the model is written, in whichever block of the thing it lies."""

    def __init__(self, *args, **kw):
        super().__init__(*args, **kw)
        self.corners: list[tuple[np.ndarray, np.ndarray]] = []

    def _pack(self) -> None:
        """The sheet comes down to 255 colours, and a small sticker's own colour is lost among them: those texels keep theirs."""
        super()._pack()
        if self.clear:
            return
        few = np.array(self.sheet)
        for p in self.patches:
            x, y = p.uv[:2]
            im = np.asarray(p.image.convert('RGB'), int)
            h, w = min(im.shape[0], few.shape[0] - y), min(im.shape[1], few.shape[1] - x)
            now, own = few[y:y + h, x:x + w, :3], im[:h, :w]
            off = np.abs(now.astype(int) - own).max(2) > 13
            now[off] = (own[off] + 2) // 4 * 4
        self.sheet = Image.fromarray(few.astype(np.uint8), 'RGBA')

    def models(self, *args, **kw) -> dict:
        out = super().models(*args, **kw)
        if not self.corners:
            return out
        flat, true = (np.array(c) for c in zip(*self.corners))
        for cell, m in out.items():
            o = np.array(cell) * 16.
            for holder in (m, *m.get('parts', [])):
                quads = []
                for quad in holder.get('quads', []):
                    for point in quad['points']:
                        d = np.abs(flat - o - np.array(point[:3], float)).max(1)
                        if d.min() < .003:
                            point[:3] = [num(c) for c in true[d.argmin()] - o]
                    a, b, c, d = quad['points']
                    q = np.array([p[:3] for p in quad['points']], float)
                    n = np.cross(q[2] - q[0], q[3] - q[1])
                    bent = abs((q[1] - q[0]) @ n) / max(1e-6, np.linalg.norm(n))
                    # A bent one is two triangles, so that every way of drawing it bends it alike.
                    quads += [quad] if bent < .03 else [{**quad, 'points': [a, b, c, c]}, {**quad, 'points': [a, c, d, d]}]
                if quads:
                    holder['quads'] = quads
        return out


def skin(s: Solid, grid, mat: str, on=None, inner=None, both: bool = False, mats=None, detail: float = 1.0) -> None:
    """A soft surface through a grid of points, {@code grid[i][j]}. It looks away from {@code inner} (a point, or one for each
    row i), or up. {@code on(p, at)} paints; {@code at}: the place in the world of each of its texels, (3, H, W). {@code
    mats}: the material by j, where it is not {@code mat}. {@code both}: seen from behind as well."""
    m, t = s.stack[-1]
    g = np.array(grid, float) @ m.T + t
    for i in range(len(g) - 1):
        for j in range(len(g[0]) - 1):
            q = np.array([g[i, j], g[i + 1, j], g[i + 1, j + 1], g[i, j + 1]])
            if np.linalg.norm(q[2] - q[3]) < 1e-6: q = np.array([q[0], q[1], q[2]])
            n = np.cross(q[2] - q[0], q[-1] - q[1])
            if np.linalg.norm(n) < 1e-6: continue
            n = n / np.linalg.norm(n)
            c = inner[i] if inner is not None and np.ndim(inner) == 2 else inner
            way = q.mean(0) - (m @ np.array(c, float) + t) if inner is not None else m @ np.array((0, 1., 0))
            if n @ way < 0: n = -n
            name = (mats or {}).get(j, mat)
            for side in ((1, -1) if both else (1,)):
                k = n * side
                u = np.cross((0, 1, 0), k) if abs(k[1]) < .8 else np.array((1., 0, 0))
                u = u - k * (u @ k)
                u = u / np.linalg.norm(u)
                v = np.cross(u, k)
                a, b = q @ u, q @ v
                w, h = np.ptp(a), np.ptp(b)
                mid = q.mean(0)
                p = mid + u * (a.min() - mid @ u) + v * (b.min() - mid @ v)
                poly = [((x - a.min()) / w, (y - b.min()) / h) for x, y in zip(a, b)]
                flat = [p + u * w * x + v * h * y for x, y in poly]
                s.corners += [(f, c_) for f, c_ in zip(flat, q) if np.abs(f - c_).max() > .003]
                if len(poly) == 3: poly = poly + [poly[-1]]

                def paint(pt, p=p, u=u, v=v):
                    on(pt, p[:, None, None] + u[:, None, None] * pt.x / pt.k + v[:, None, None] * pt.y / pt.k)
                # The cloth's own paint runs on from face to face: undo what a turned face is given of its own.
                r_ = s.res / 16 * detail
                off = [-float(seed_of(name, *(round(float(c_), 1) + 0.0 for c_ in k)) % 61), 0.]
                if abs(k[1]) >= .8: off = [off[0] + (mid[0] - mid @ u) * r_, (mid[2] - mid @ v) * r_]
                s.patches.append(Patch(p, u * w, v * h, k, name, paint if on else None, -1, -1, '', poly, detail, offset=tuple(off), name=f'skin {i} {j} {side}', cond=s.conds[-1]))


def solid(s: Solid, lo, hi) -> None:
    """Something is there that shades and hides, though it has no faces of its own (what a skin goes round)."""
    m, t = s.stack[-1]
    lo, hi = np.array(lo, float), np.array(hi, float)
    s._hull([(m @ np.array(n, float), m @ np.where(np.array(n) > 0, hi, lo) + t) for n in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))],
            [m @ np.array((x, y, z)) + t for x in (lo[0], hi[0]) for y in (lo[1], hi[1]) for z in (lo[2], hi[2])])


def bend(points, r: float = 1.5, n: int = 2) -> list[tuple]:
    """A line of points with its corners rounded, as a bender leaves a tube."""
    pts = [np.array(p, float) for p in points]
    out = [pts[0]]
    for a, b, c in zip(pts, pts[1:], pts[2:]):
        u, v = (a - b) / np.linalg.norm(a - b), (c - b) / np.linalg.norm(c - b)
        k = min(r, np.linalg.norm(a - b) * .49, np.linalg.norm(c - b) * .49)
        for i in range(n + 1):
            f = i / n
            out.append(b + u * k * (1 - f) ** 2 + v * k * f ** 2)
    return [tuple(p) for p in (*out, pts[-1])]


def run(s: Solid, lo, hi, mat: str, on=None, skip=(), end: float = 0) -> None:
    """A box that goes on through a row, and at the row's ends really stops {@code end} short of the block's side."""
    if not end:
        return straight(s, lo, hi, mat, on, skip)
    a, b = lo[0] + end, hi[0] - end
    s.box((a, *lo[1:]), (b, *hi[1:]), mat, on, skip=('west', 'east', *skip))
    for side, x0, x1 in (('west', lo[0], a), ('east', b, hi[0])):
        with s.only(**{side: True}): s.box((x0, *lo[1:]), (x1, *hi[1:]), mat, None, skip=('west', 'east', *skip))
        with s.only(**{side: False}): s.box((a, *lo[1:]), (b, *hi[1:]), mat, on if isinstance(on, dict) else None, only=(side,))


def pipe(s: Solid, points, r: float, mat: str, sides: int = 6, ends: bool = False) -> None:
    s.tube(points, r, mat.replace('coat:', 'tube:'), sides=sides, ends=ends)


def foot(s: Solid, x: float, z: float, r: float = .8, h: float = .7) -> None:
    """A rubber cap under a tube."""
    s.cyl('y', (x, z), r, 0, h, 'rubber', sides=6, caps=(False, True))


def blot(at, x: float, z: float, r: float, key=0, up: int = 1) -> np.ndarray:
    """A stain round a place on something that lies flat: ragged, with a hard outline as dried liquid has."""
    a, d = np.arctan2(at[2] - z, at[0] - x), np.hypot(at[0] - x, at[2] - z)
    g = np.random.default_rng(seed_of('blot', key))
    edge = r * (1 + sum(np.cos(a * n + g.random() * 6.3) * (.4 + .6 * g.random()) / n for n in range(2, 8)) * .3)
    return step(d, edge, edge - .35) * (.62 + .38 * step(d, edge - 1.1, edge - .3))


DIGITS = dict(zip('0123456789', ('75557', '26227', '71747', '71717', '55711', '74717', '74757', '71122', '75757', '75717')))


def digits(p: Paint, n: str, x: float, y: float, colour: str = '#b7b29c', worn: float = .16, big: int = 1) -> None:
    """A stencilled number, three texels to five, so that it stays sharp however small. x: its middle, y: its top."""
    x, y = round(x - (len(n) * 4 - 1) * big / 2), round(y)
    m = np.zeros_like(p.x)
    for i, c in enumerate(n):
        for j, row in enumerate(DIGITS[c]):
            for b in range(3):
                if int(row) >> (2 - b) & 1: m = np.maximum(m, p.box(x + (i * 4 + b) * big, y + j * big, x + (i * 4 + b + 1) * big, y + (j + 1) * big, .01))
    if worn: m = m * (1 - step(p.cloud(3, 'worn', n, octaves=2), .62, .72) * min(1, worn * 3))
    p.lay(tone(colour), m * .92, .55)


def hole(p: Paint, x0: float, y0: float, x1: float, y1: float) -> None:
    """Cuts a face open, whole texels only and never beyond what is given: nothing to see past the edge of what is behind."""
    p.cut((p.x > math.ceil(x0 - .01)) & (p.x < math.floor(x1 + .01)) & (p.y > math.ceil(y0 - .01)) & (p.y < math.floor(y1 + .01)))


# --- Beds ----------------------------------------------------------------------------------------------------------


def springs(p) -> None:
    """The bed's web of wire: long links hooked into each other."""
    a = np.maximum(p.every(5, .8, 'x', 1), p.every(6, .8, 'y', 2))
    k = ((p.x / 5 + p.y / 6) % 1)
    p.cut(1 - step(np.maximum(a, step(np.abs(k - .5), .5, .44)), .4, .6))


def mattress(s: Solid, zs, x0: float, x1: float, y0: float, y1: float, sag, shut=(False, False), worn=None) -> None:
    """Along z; {@code sag}: how far it is lain down in its middle at each of {@code zs}; {@code shut}: whether it ends there."""
    c = (x0 + x1) / 2
    sec = lambda d, e=0.: [(x0 + .5 + e, y0 + e), (x0 + e, y0 + .8), (x0 + e, y1 - 1), (x0 + 1.1 + e, y1 - .1 * d - e), (c - 2, y1 - d * .8 - e), (c + 2.2, y1 - d - e), (x1 - 1.1 - e, y1 - .2 * d - e), (x1 - e, y1 - 1), (x1 - e, y0 + .8), (x1 - .5 - e, y0 + e)]
    rows = [(z, sec(d)) for z, d in zip(zs, sag)]
    if shut[0]: rows = [(zs[0] - .35, sec(sag[0], .3))] + rows
    if shut[1]: rows += [(zs[-1] + .35, sec(sag[-1], .3))]

    def cord(p, at):                                                    # the piped seam round its top and its foot
        for y in (y1 - .75, y0 + .65):
            e = step(np.abs(at[1] - y), .24, .12) * ((at[0] < x0 + .9) | (at[0] > x1 - .9))
            p.lay(tone('#6c7272'), e * .7, .4)
        if worn: worn(p, at)
    skin(s, [[(x, y, z) for x, y in r] for z, r in rows], 'ticking', cord, inner=[(c, (y0 + y1) / 2, (a[0] + b[0]) / 2) for a, b in zip(rows, rows[1:])] + [(c, y0, 0)],
         mats={j: 'ticking_side' for j in (0, 1, 7, 8)})
    ends = [rows[0][0], *([16] if rows[0][0] < 15.9 and rows[-1][0] > 16.1 else []), rows[-1][0]]      # (cut at the joint of two blocks)
    skin(s, [[(x, y0, z) for z in ends] for x in (x0 + .5, x1 - .5)], 'ticking', inner=(c, y1, 8))
    for i, on in enumerate(shut):
        if on:
            z, r = rows[-i]
            a = np.array(r)
            low = y0 + .8
            skin(s, [[(*a[0], z), (*a[1], z)], [(*a[9], z), (*a[8], z)]], 'ticking_side', inner=(c, (y0 + y1) / 2, 8))
            for u, v in zip(a[2:7], a[3:8]): skin(s, [[(u[0], low, z), (*u, z)], [(v[0], low, z), (*v, z)]], 'ticking', inner=(c, (y0 + y1) / 2, 8))
    solid(s, (x0, y0, rows[0][0]), (x1, y1 - 1.7, rows[-1][0]))


def thrown(s: Solid, xs, zs, y: float, high, mat: str, key: str, hang=(None, None), on=None, sag: float = 0) -> None:
    """A blanket over a bed whose top is at y: {@code high}: how it humps between {@code zs} (one row for each); {@code hang}:
    down to where it falls over the sides x (or None)."""
    r = np.random.default_rng(seed_of('thrown', key))
    grid = []
    for i, z in enumerate(zs):
        row = [(x + r.normal(0, .12) * (0 < j < len(xs) - 1), y + high[i][j] - sag * math.sin(math.pi * j / (len(xs) - 1)), z + (r.normal(0, .25) if 0 < i < len(zs) - 1 and z % 16 else 0)) for j, x in enumerate(xs)]
        for side, way in ((0, -1), (1, 1)):
            if hang[side] is not None:
                e = row[0 if way < 0 else -1]
                low = hang[side] + r.normal(0, .5) * (z % 16 != 0)
                new = [(e[0] + way * .55, e[1] - .9, e[2]), (e[0] + way * (.75 + .3 * r.random()), low, e[2] + r.normal(0, .3) * (z % 16 != 0))]
                row = new[::-1] + row if way < 0 else row + new
        grid.append(row)
    mid = [(sum(xs) / len(xs), y - 4, (a + b) / 2) for a, b in zip(zs, zs[1:])] + [(8, y, 0)]
    skin(s, grid, mat, on, inner=mid)


@makes('bunk_bed_frame')
def bunk_bed_frame(k):
    """A barrack bed of tube and angle iron. Two of them one behind the other are one long bed, one on another a bunk with its
    ladder; one alone is a short cot."""
    s = Solid('bunk_bed_frame', along='yz')
    t = HAMMER
    rail = lambda p: (weep(p, (3, p.w * .6), 0, (2, 4), strength=.5), bolt(p, 1.6, p.h / 2, .8), bolt(p, p.w - 1.6, p.h / 2, .8))
    for z0, z1, cond in ((.7, 15.3, {}), (0, .7, {'north': True}), (15.3, 16, {'south': True})):
        with s.only(**cond):
            for x in (1.1, 14.3): s.box((x, 5.7, z0), (x + .6, 7.1, z1), t, {'side': rail} if not cond else None, skip=('north', 'south'))
            for x in (1.7, 13.4): s.box((x, 5.7, z0), (x + .9, 6, z1), t, skip=('north', 'south', 'west' if x < 5 else 'east'))
            s.quad([(1.7, 6.35, z0), (1.7, 6.35, z1), (14.3, 6.35, z1), (14.3, 6.35, z0)], 'zinc', springs, both=True)
    for end, z, h, bars in (('north', .8, 12.6, (4.7, 8, 11.3)), ('south', 15.2, 10.4, (5.8, 10.2))):
        with s.only(**{end: False}):
            with s.only(up=False): pipe(s, bend([(1.4, .4, z), (1.4, h, z), (14.6, h, z), (14.6, .4, z)], 2.2), .58, t)
            with s.only(up=True):
                for x in (1.4, 14.6): pipe(s, [(x, 0, z), (x, 16, z)], .58, t)
                pipe(s, [(1.4, h, z), (14.6, h, z)], .5, t)
            pipe(s, [(1.4, 6.6, z), (14.6, 6.6, z)], .45, t, 5)
            for x in bars: pipe(s, [(x, 6.6, z), (x, h, z)], .3, t, 4)
            with s.only(down=False): foot(s, 1.4, z), foot(s, 14.6, z)
            with s.only(down=True): s.cyl('y', (1.4, z), .85, 0, 1.2, 'steel', sides=6, caps=(False, True)), s.cyl('y', (14.6, z), .85, 0, 1.2, 'steel', sides=6, caps=(False, True))

    def wear(p, at): p.lay(OLD, blot(at, 9.2, 10.6, 2.9, 'bed') * .34), p.lay('#5f523a', blot(at, 5, 7.4, 1.4, 'bed2') * .3)
    y0, y1, q = 6.4, 9.7, dict(worn=wear)
    mattress(s, (2.1, 6, 10.5, 13.7), 2, 14, y0, y1, (.3, .85, .7, .3), **q)
    with s.only(north=False): mattress(s, (1.95, 2.1), 2, 14, y0, y1, (.3, .3), (True, False))
    with s.only(north=True): mattress(s, (0, 2.1), 2, 14, y0, y1, (.3, .3))
    with s.only(south=False): mattress(s, (13.7, 13.9), 2, 14, y0, y1, (.3, .3), (False, True))
    with s.only(south=True): mattress(s, (13.7, 16), 2, 14, y0, y1, (.3, .3))
    with s.only(north=False):
        bag(s, 3.2, 11.6, 9.1, 11.3, 2.3, 6.2, 'ticking', turn=7, tilt=-2)
    with s.only(south=False):                                           # the blanket, kicked down to the foot
        thrown(s, (2.1, 4.6, 7.4, 10.2, 12.4, 13.9), (7.9, 8.8, 10.6, 12.4, 14, 14.5), 9.8, ((-.3, -.3, -.5, -.6, -.3, -.2), (.6, 1.1, .6, .9, .5, .3), (.5, .7, 1.7, .8, 1.3, .3), (.4, 1.4, .8, 1.6, .7, .2), (.3, .6, 1, .7, .5, .2), (-1.4, -1.5, -1.2, -1.6, -1.4, -1.5)),
               'wool', 'cot', (5.4, 8))
    with s.only(up=True, south=False):
        for x in (9.8, 13): pipe(s, [(x, 0, 15.9), (x, 16, 15.9)], .3, 'zinc', 5)
        for y in (2.6, 6.6, 10.6, 14.6): pipe(s, [(9.8, y, 15.9), (13, y, 15.9)], .24, 'zinc', 4)
    with s.only(up=False, down=True, south=False):
        for x in (9.8, 13): pipe(s, bend([(x, 0, 15.9), (x, 10.9, 15.9), (x, 10.9, 14.6)], .8), .3, 'zinc', 5)
        for y in (2.6, 6.6): pipe(s, [(9.8, y, 15.9), (13, y, 15.9)], .24, 'zinc', 4)
    k.prop('bunk_bed_frame', s)
    n = 'bunk_bed_frame[facing=north]'
    k.show('two in line', (n, 0, 0, 0), (n, 0, 0, 1))
    k.show('bunk', (n, 0, 0, 0), (n, 0, 0, 1), (n, 0, 1, 0), (n, 0, 1, 1))


@makes('sleeping_bag')
def sleeping_bag(k):
    looks(k, 'sleeping_bag', {'': [_sleeping(0), _sleeping(1)]})


def _sleeping(n: int) -> Solid:
    """An army bag on a foam mat, a corner thrown back as he got up, something soft under his head and a torch by it; or rolled up
    at the head of the mat."""
    s = Solid('sleeping_bag' + ('_b' if n else ''))
    mat_ = 'plastic:#6b7261'
    if n == 0:
        s.box((2, 0, .3), (14, .4, 15.7), 'plastic:#77807a', {'up': lambda p: (p.lift(p.every(3, 1.2, 'y') * -.06), p.lay(GRIME, p.patches(.2, 14, 'damp', edge=.4) * .3, .6))}, skip=('down',))
        lining = lambda p: p.lift(-p.every(4.4, .6, 'y', 2, .3) * .07)
        s.box((2.7, .4, 1.2), (13.3, 1, 15.2), 'quilt', {'up': lining, 'side': None}, skip=('down', 'up')), s.box((2.7, .4, 1.2), (13.3, 1, 15.2), 'quilt_in', {'up': lining}, only=('up',), hollow=True)
        # its upper side: quilted in rows, full between the seams, bunched where he lay; it ends at the fold
        zs = (4.4, 5.5, 6.6, 7.7, 8.8, 9.9, 11, 12.1, 13.2, 14.3, 15.3)
        rnd, end_ = np.random.default_rng(11), lambda z: min(13.4, 8 + (z - 4.4))
        rows = []
        for i, z in enumerate(zs):
            h = (1.55 if i % 2 == 0 else 2.15) * (1 if z < 14.9 else .8)
            e = end_(z)
            rows.append([(2.6, .8, z)] + [(2.6 + (e - 2.6) * f, h * k + rnd.normal(0, .12), z + rnd.normal(0, .15) * (0 < i < 10)) for f, k in ((.08, .86), (.36, 1.08), (.66, .96), (.93, .9))] + [(e, .95, z)])
        seams = zs[::2]
        skin(s, rows, 'quilt', lambda p, at: (p.lift(-step(np.min([np.abs(at[2] - z) for z in seams], 0), .3, .1) * .11), p.lift(-step(np.abs(at[0] - 8), .25, .1) * .05)), inner=(8, -4, 9))
        skin(s, [[q for q in rows[0]], [(q[0], .95, q[2]) for q in rows[0]]], 'quilt_in', inner=(6, 1, 9)), skin(s, [[q for q in rows[-1]], [(q[0], .5, q[2] + .05) for q in rows[-1]]], 'quilt', inner=(8, 1, 9))
        solid(s, (3, .95, 4.6), (7.8, 1.4, 15))
        # the corner, laid back over it
        A, B, C, M = (8.05, 2, 4.35), (13.45, 1.75, 9.75), (7.9, 2.75, 9.9), (10.9, 2.5, 7)
        skin(s, [[A, A], [M, (7.9, 2.75, 7.1)], [B, C]], 'quilt_in', lambda p, at: p.lift(-step(np.abs((at[2] - 1.1) % 2.2 - 1.1), .3, .1) * .06), inner=(9, -4, 8))
        skin(s, [[A, (8, 1.7, 4.4)], [(7.9, 2.75, 7.1), (7.8, 2.0, 7.1)], [C, (7.8, 2.1, 10)], [B, (13.4, 1.2, 9.9)]], 'quilt', inner=(10, 2, 7.6))
        bag(s, 4.2, 10.2, .95, 2.5, 1.5, 4.1, 'linen', turn=5)
        with s.turned(('y', 62, (0, 0, 0)), move=(12, 1.42, 3)): s.cyl('x', (0, 0), .36, -1.4, .7, 'plastic:#3a3e40', sides=6), s.cyl('x', (0, 0), .4, .7, 1.4, 'plastic:#3a3e40', sides=6, r2=.55, cap=lambda p: p.lay('#a9a68e', p.disc(p.w / 2, p.h / 2, p.w * .4)))
    else:
        s.box((2, 0, 1), (14, .5, 13.4), mat_, {'up': lambda p: (p.lift(p.every(3, 1.2, 'y') * -.05), p.lay(GRIME, p.patches(.2, 14, 'damp', edge=.4) * .4, .6))}, skip=('down', 'south'))
        s.cyl('x', (.95, 14.5), 1, 2, 14, mat_, sides=8, cap=lambda p: [p.lift(-(p.disc(p.w / 2, p.h / 2, r, .4) - p.disc(p.w / 2, p.h / 2, r - .5, .4)) * .2) for r in (1.7, .9)])       # the foot of it still wants to roll
        roll = lambda p: ([p.lift(-(p.disc(p.w / 2, p.h / 2, r, .5) - p.disc(p.w / 2, p.h / 2, r - .8, .5)) * .16) for r in (4.6, 3.2, 1.8)], p.lay(tone('#8c7350'), (p.disc(p.w / 2, p.h / 2, 3, .5) - p.disc(p.w / 2, p.h / 2, 2.2, .5)) * .7, .5))
        with s.turned(('y', 6, (8, 0, 4))):
            s.cyl('x', (2.75, 4.2), 2.35, 2.6, 13.4, 'quilt', sides=10, cap=roll, on=lambda p: p.lift(-p.every(9, 1, 'x', 5) * .06))
            for x in (5, 10.4):
                s.cyl('x', (2.75, 4.2), 2.5, x, x + .7, 'cloth:#3f4136', sides=10, caps=(False, False))
                s.box((x - .1, 4.9, 3.5), (x + .8, 5.45, 4.5), 'steel', skip=('down',))
            s.tube([(5.6, 2.8, 1.7), (5.8, 1.2, .9), (6.4, .55, .3)], .2, 'cloth:#3f4136', sides=4)
    return s


@makes('military_hospital_bed_head', 'military_hospital_bed_foot')
def military_hospital_bed(k):
    """One bed over two blocks, cut in two: head to the north, its foot behind it."""
    name = 'military_hospital_bed'
    s = Solid(name)
    fr = CREAM
    for x in (1.2, 14): s.box((x, 6.5, 1.4), (x + .8, 7.7, 30.6), fr, {'side': lambda p: ([bolt(p, x_, p.h / 2, .7) for x_ in (4, p.w / 2 - 4, p.w / 2 + 4, p.w - 4)], weep(p, (4, p.w - 4), 1.4, (2, 3), strength=.6))}, skip=('north', 'south'))
    for z in (7.6, 23.4): s.box((2, 6.6, z), (14, 7.1, z + 1), 'steel', skip=('west', 'east'))
    for z, h, bars in ((1.2, 14.4, (4.2, 6.7, 9.3, 11.8)), (30.8, 12, (4.2, 11.8))):
        pipe(s, bend([(1.6, 2.4, z), (1.6, h, z), (14.4, h, z), (14.4, 2.4, z)], 2.8, 2), .62, fr)
        for y in (7, h - 2.6) if z < 9 else (7,): pipe(s, [(1.6, y, z), (14.4, y, z)], .42, fr, 5)
        for x in bars: pipe(s, [(x, 7, z), (x, h - (2.6 if z < 9 else 0), z)], .28, fr, 4)
        for x in (1.6, 14.4):
            s.box((x - .35, 1.4, z - .5), (x + .35, 2.4, z + .5), 'steel', skip=())
            with s.turned(('y', 35 if (x < 5) == (z < 9) else -20, (x, 0, z))): s.cyl('x', (.95, z + .3), .95, x - .35, x + .35, 'rubber', sides=8, cap=lambda p: (p.lay('#7f847e', p.disc(p.w / 2, p.h / 2, .8)), p.lay('#4a4e4c', p.disc(p.w / 2, p.h / 2, .35))))

    def stains(p, at): p.lay(OLD, blot(at, 9.6, 8.7, 2.2, 'h1') * .3), p.lay('#58392c', blot(at, 5.4, 9.2, 1.5, 'h2') * .5)
    mattress(s, (2.4, 7, 11, 16, 29.3), 2.1, 13.9, 7.1, 10, (.2, .5, .6, .6, .2), (True, True))
    # a sheet over it, tucked in below the blanket
    sheet = [[(1.95, 8.6, z), (2.2, 9.5, z), (3.2, 10.08, z), (6, 10.1 - d * .7, z), (10.2, 10.1 - d * .9, z), (12.9, 10.06, z), (13.8, 9.5, z), (14.05, 8.4, z)] for z, d in ((1.95, .1), (2.3, .1), (7, .4), (11.4, .5))]
    skin(s, sheet, 'linen', stains, inner=(8, 6, 7))
    skin(s, [[(2.2, 7.6, 1.95), (13.8, 7.6, 1.95)], [(2.2, 9.6, 1.95), (13.8, 9.6, 1.95)]], 'linen', inner=(8, 8, 9))
    bag(s, 3.4, 12.4, 9.9, 12.2, 2.5, 6.6, 'linen', turn=-4, tilt=1.5, sag=.5)
    xs = (2, 4.4, 7.4, 10.4, 12.6, 14)
    stripe = lambda p, at: (p.lay(tone('#b0ab97'), np.maximum(step(np.abs(at[2] - 26.3), .5, .4), step(np.abs(at[2] - 27.9), .25, .15)) * .55, .5), p.lay(BLOOD, blot(at, 10.8, 17.6, 1.7, 'b') * .45))
    thrown(s, xs, (10.6, 12.4, 14, 16, 19, 22, 25.4, 28.2, 29.6), 10.1, ((-.1, .2, .1, .3, .2, -.1), (.5, .9, .5, 1, .5, .3), (.3, .2, .9, .3, .6, .2), (.2, .4, .5, .8, .2, .1), (.2, .9, .3, .5, .7, .1), (.2, .3, .6, 1.1, .3, .2), (.2, .5, .1, .4, .5, .1), (.2, .3, .3, .2, .3, .2), (-.2, -.2, -.3, -.2, -.3, -.2)),
           'wool_ward', 'ward', (5.4, 6.8), stripe)
    skin(s, [[(1.7, 7.2, 10.3), (1.9, 9.6, 10), (4.4, 10.5, 10), (7.4, 10.3, 9.9), (10.4, 10.6, 10.1), (12.6, 10.4, 10), (14.1, 9.6, 10), (14.35, 7.8, 10.2)],
             [(1, 7, 12), (1.25, 10, 11.4), (4.4, 11.3, 11.6), (7.4, 11, 11.4), (10.4, 11.4, 11.7), (12.6, 11.1, 11.5), (14.7, 10.1, 11.3), (15.1, 7.6, 11.9)],
             [(.95, 6.9, 13.2), (1.2, 9.9, 13.3), (4.4, 10.8, 13.5), (7.4, 11, 13.2), (10.4, 10.9, 13.4), (12.6, 10.8, 13.3), (14.8, 9.9, 13.2), (15.15, 7.4, 13.3)]], 'linen', inner=(8, 5, 12))
    # at the foot: the crank, and the chart nobody filled in any more
    s.tube([(8, 6, 29), (8, 6, 32), (8, 4.6, 32), (8, 4.6, 32.9)], .25, 'steel', sides=4)
    s.cyl('z', (8, 4.6), .45, 32.4, 33.4, 'plastic:dark', sides=6)
    with s.turned(('z', 5, (8, 12, 31.6))):
        s.box((5.6, 6.9, 31.55), (10.2, 12.3, 31.8), 'steel', skip=('up',))
        s.quad([(5.9, 11.6, 31.88), (5.9, 7.1, 31.88), (9.9, 7.1, 31.88), (9.9, 11.6, 31.88)], 'paper', lambda p: (p.lay(tone('dark'), np.maximum(p.every(2, .4, 'y', 3), p.every(2.6, .4, 'x', 2)) * .3 * (p.y > 2), .5), p.lay('#7a4238', p.draw(lambda d, at: d.line([at(1, p.h * .6), at(2.4, p.h * .45), at(3.8, p.h * .55), at(5.2, p.h * .3), at(6.6, p.h * .5)], fill=255, width=3), .1) * .8)), detail=2)
        s.box((7, 11.3, 31.8), (8.8, 12.5, 32.1), 'chrome')
    k._bake(s)
    k._png(f'textures/block/{name}.png', s)
    tex = f'{k.ns}:block/{name}'
    cells = s.models(tex, (1, 1, 2))
    from ..containers import display
    for z, id in enumerate(('military_hospital_bed_head', 'military_hospital_bed_foot')):
        k.json(f'models/block/{id}.json', cells[0, 0, z])
        k.state(id, {'': id})
        k.json(f'models/item/{id}.json', {'parent': f'{k.ns}:block/{id}', 'display': display({'elements': [{'from': [1, 0, 0], 'to': [15, 15, 16]}]})})
    k.show(name, ('military_hospital_bed_head[facing=north]', 0, 0, 0), ('military_hospital_bed_foot[facing=north]', 0, 0, 1))
    for id in ('military_hospital_bed_head', 'military_hospital_bed_foot'): k.show(id, (f'{id}[facing=north]', 0, 0, 0))


@makes('field_stretcher')
def field_stretcher(k):
    """Canvas on two ash poles. Two in line are one long stretcher."""
    s = Solid('field_stretcher', along='z')
    ash = 'timber:#8a7352'

    def web(p, at):
        p.lay('#3f4236', step(np.abs(np.abs(at[0] - 8) - 4.6), .22, .12) * .45)           # stitched down both sides
        p.lay(BLOOD, blot(at, 9.4, 6.4, 3, 'st') * .62), p.lay(BLOOD, blot(at, 6.2, 9.6, 1.2, 'st2') * .5), p.lay(OLD, blot(at, 6.4, 12.4, 1.8, 'st3') * .3)
    pt = lambda z, d: [(2.1, 3.2, z), (2.4, 4, z), (3.1, 4.28, z), (5.2, 3.7 - d * .7, z), (8, 3.4 - d, z), (10.9, 3.7 - d * .7, z), (12.9, 4.28, z), (13.6, 4, z), (13.9, 3.2, z)]
    skin(s, [pt(2.7, .1), pt(6, .62), pt(10, .85), pt(13.3, .1)], 'duck', web)
    with s.only(north=True): skin(s, [pt(0, .1), pt(2.7, .1)], 'duck', web)
    with s.only(south=True): skin(s, [pt(13.3, .1), pt(16, .1)], 'duck', web)
    for x in (3, 13):
        s.cyl('z', (x, 3.6), .55, 2.4, 13.6, ash, sides=6, caps=(False, False))
        for z0, z1, end, tip in ((0, 2.5, 'north', 0), (13.5, 16, 'south', 1)):
            with s.only(**{end: False}):
                s.cyl('z', (x, 3.6), .72, z0, z1, 'rubber', sides=6, on=lambda p: p.lift(p.every(2, .9, 'x' if p.w > p.h else 'y') * .06))
            with s.only(**{end: True}): s.cyl('z', (x, 3.6), .55, z0, z1, ash, sides=6, caps=(False, False))
        for z in (3.6, 12.4):
            for z0 in (z - 1, z + .55): s.box((x - .25, 0, z0), (x + .25, 2.9, z0 + .45), 'steel', skip=('up', 'down'))
            s.box((x - .3, 0, z - .55), (x + .3, .5, z + .55), 'steel', skip=('north', 'south', 'down'))
            s.box((x - .75, 2.9, z - 1.1), (x + .75, 3.3, z + 1.1), 'steel', skip=('up',))
    for z in (3.4, 12.2): s.box((3.7, 2.2, z), (12.3, 2.6, z + .5), 'steel', skip=('west', 'east'))      # what holds the poles apart
    for z, y in ((4.7, .55), (11.4, .5)):                               # straps: one buckled, one trailing
        a = [(2.2, 2.6), (2.1, 3.9), (3, 4.5), (5.2, 3.75), (8, 3.35), (10.9, 3.75), (13, 4.5), (13.9, 3.9), (13.8, 2.6)]
        if z > 9: a = [(3.4, 4.45), (3, 4.5), (2, 4), (1.75, 1.4), (1, .22), (-.8, .12)]
        skin(s, [[(x, y_ + .06, z) for x, y_ in a], [(x, y_ + .06, z + 1) for x, y_ in a]], 'cloth:#4a4738', inner=(8, 0, 8), both=z > 9)
    s.box((7, 3.45, 4.5), (8.8, 3.8, 5.9), 'steel', {'up': lambda p: panel(p, 1, 1, p.w - 1, p.h - 1, '#4a4738', -.1)}, skip=('down',))
    k.prop('field_stretcher', s)
    k.show('two stretchers in line', ('field_stretcher[facing=north]', 0, 0, 0), ('field_stretcher[facing=north]', 0, 0, 1))


@makes('field_operating_table')
def field_operating_table(k):
    """A theatre table on its column: three pads, the head one let down, their vinyl split; a green sheet still over the legs of it, and
    what soaked into that; rails to clamp things to, an arm board swung out."""
    s = Solid('field_operating_table')
    vinyl, st = 'vinyl:#76817c', 'stainless'

    def top(seed, tape=False, slit=False):
        def fn(p):
            e = np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y))
            p.lift(step(e, 2.4, .6) * -.05), p.lift(-step(np.abs(e - 2), .45, .2) * .09), p.lift(step(np.abs(e - 2.8), .5, .2) * .05)      # piped along its edge
            p.lay('#9aa19a', p.patches(.3, 13, 'chalk', seed, edge=.5) * .25)
            p.lift(-p.crack(p.w * .3, p.h * .2, 11, 70, seed, width=.5, wander=.5) * .12)
            if slit:                                                    # torn: the foam shows
                m = p.draw(lambda d, at: d.polygon([at(3, p.h * .2), at(p.w * .5, p.h * .13), at(p.w * .72, p.h * .19), at(p.w * .4, p.h * .28)], fill=255), .2)
                p.lay('#a8976b', m), p.lift(-np.clip(m - p.shift(m, .8, .8), 0, 1) * .25)
            if tape: patch(p, -1, p.h * .22, p.w * .8, p.h * .22 + 3, '#a3a598', .1, .5)
            if tape: p.lay(BLOOD, step(np.hypot(p.x + 1, (p.y - p.h * .36) * .8) + (p.cloud(8, 'soak', octaves=2) - .5) * 5, 5.4, 4.6) * .5, .7)
        return fn
    edge = lambda p: (seam(p, 0, p.h / 2, p.w, p.h / 2, .5, .08), p.lift(p.box(-1, 0, p.w + 1, .8, .1) * .07))
    # foot, column, bellows, the head of it
    s.box((3.4, .5, 3), (12.6, 1.5, 13), 'coat:#59625e', {'up': lambda p: (panel(p, 2, 2, p.w - 2, p.h - 2, up=.1), dust(p, much=.4)), 'side': None}, skip=('down',))
    for x in (2.6, 11.8):
        for z in (2.6, 11.8): s.cyl('y', (x + .8, z + .8), .9, 0, 1.1, 'rubber', sides=8)
    s.box((6, 1.5, 5.6), (10, 6.4, 10.4), st, {'side': lambda p: (seam(p, 0, 3, p.w, 3), weep(p, (p.w * .3,), 3, (3, 6), colour=GRIME, strength=.4)), 'up': dust}, skip=('down',))
    for i in range(3): s.cyl('y', (8, 8), 1.95 if i % 2 == 0 else 1.6, 6.4 + i * 1.07, 7.47 + i * 1.07, 'rubber', sides=8, caps=(True, True))      # bellows
    s.box((2, 9.6, 3.4), (13.4, 10.5, 12.6), st, {'side': lambda p: [bolt(p, x, p.h / 2, .6) for x in (3, p.w - 3)], 'down': None}, skip=())
    for z in (2.2, 13.4): s.box((1.8, 9.9, z), (13.6, 10.7, z + .4), 'chrome')      # side rails
    for x in (3, 11.6):
        for z in (2.6, 12.6): s.box((x, 10, z), (x + .8, 10.5, z + .8), st, skip=('north', 'south'))
    with s.turned(('z', 10, (4.8, 10.5, 0))):                           # the head pad, a hollow in it
        s.box((1.1, 10.5, 4.2), (4.6, 11.9, 11.8), vinyl, {'up': lambda p: (top(9)(p), p.lift(-p.disc(p.w * .5, p.h / 2, 3.2, 1.5) * .1)), 'side': edge}, loose=True)
    s.box((4.9, 10.5, 2.8), (9.7, 12.3, 13.2), vinyl, {'up': top(2, slit=True), 'side': edge}, skip=('down',), loose=True)
    s.box((9.9, 10.5, 2.8), (15, 12.3, 13.2), vinyl, {'up': top(5, tape=True), 'side': edge}, skip=(), loose=True)
    # the sheet: pushed down off the back pad, hanging at the near side
    def soaked(p, at):                                                  # a stain dried from its edge inward, one line of it run down
        q = np.hypot(at[0] - 11, (at[2] - 6.4) * .75) + .5 * np.sin(at[0] * 1.7 + at[2]) + .35 * np.sin(at[2] * 2.3)
        p.lay(BLOOD, step(q, 2.5, 2.2) * (.42 + .3 * step(np.abs(q - 2.1), .5, .15)), .7), p.lay(BLOOD, step(np.abs(at[0] - 11.2 - .2 * np.sin(at[1])), .5, .3) * (at[2] < 3.2) * step(at[1], 6.5, 8.5) * .5, .7)

    xs = (9.2, 10.1, 11.4, 12.7, 14, 15.2)
    fold = lambda i, a: a * (1 if i % 2 else -1)
    hump = (.85, 1.0, .35, .5, .25, .4)
    lie = [[(x + fold(i, .1), 12.35 + hump[i] * h, z) for i, x in enumerate(xs)] for z, h in ((12.2, .3), (10, .9), (7, .55), (4.4, 1), (2.75, .5))]
    fall = [[(x + fold(i, .12), 11.9 + hump[i] * .1, 1.85 - fold(i, .1)) for i, x in enumerate(xs)], [(x + fold(i, .2) - .2, 9.4, 1.5 - fold(i, .35)) for i, x in enumerate(xs)], [(x + fold(i, .25) - .5, (5.4, 5.9, 5.2, 6, 5.5, 6.3)[i], 1.35 - fold(i, .5)) for i, x in enumerate(xs)]]
    skin(s, lie, 'wool_drape', soaked), skin(s, [lie[-1], *fall], 'wool_drape', soaked, inner=(12, 9, 8), both=True)
    skin(s, [[r[0], (r[0][0] - .1, 12.32, r[0][2])] for r in lie], 'wool_drape', inner=(12, 11, 8)), skin(s, [[(r[-1][0] + .1, 9.6 if 3 < r[-1][2] < 11 else 10.6, r[-1][2]), r[-1]] for r in lie], 'wool_drape', inner=(12, 11, 8), both=True)
    # an arm board swung out, its strap undone; the crank
    with s.turned(('y', -20, (6.6, 0, 2.4))):
        s.box((5.4, 10.9, -1.5), (7.6, 11.8, 2.5), vinyl, {'up': top(12), 'side': None}, loose=True), s.box((6.1, 10.3, -.5), (6.9, 10.9, 2.6), 'chrome')
        skin(s, [[(5.3, 10.6, .1), (5.35, 11.9, .1), (6.6, 12, .05), (7.65, 11.9, .1), (7.8, 10.8, .1), (7.9, 8.6, .4)], [(5.3, 10.6, .9), (5.35, 11.9, .9), (6.6, 12, .85), (7.65, 11.9, .9), (7.8, 10.8, .9), (7.95, 8.4, 1.1)]], 'cloth:#a39a7c', both=True)
    s.tube([(7.2, 5, 5.7), (7.2, 5, 3.6), (5.4, 4.2, 3.6), (5.4, 4.2, 2.4)], .28, 'chrome', sides=4)
    s.cyl('z', (5.4, 4.2), .5, 1.3, 2.6, 'plastic:dark', sides=6)
    k.prop('field_operating_table', s)


# --- Tables and chairs -----------------------------------------------------------------------------------------------


def ring(p, x: float, y: float, r: float, much: float = .4, colour=OLD) -> None:
    """Where a cup stood."""
    p.lay(colour, (p.disc(x, y, r, .6) - p.disc(x, y, r - .8, .6)) * much)


def paper(s: Solid, x: float, y: float, z: float, turn: float, w: float = 3, h: float = 4.2, kind: int = 0, curl: float = .35) -> None:
    """A sheet left lying, one corner up."""
    def ink(p):
        if kind == 0: [p.lay(tone('dark'), p.box(1.2, y_, p.w - 1.4 - (int(y_ * 7) % 3), y_ + .6, .1) * .5, .4) for y_ in np.arange(1.6, p.h - 1.4, 1.5)]
        elif kind == 1: p.lay(tone('dark'), np.maximum(p.every(2, .4, 'x', 1), p.every(1.6, .4, 'y', 2)) * .4 * (p.y > 2.4), .5), p.lay(tone('#7a4a40'), p.box(.8, .8, p.w * .6, 1.8, .1) * .6)
        else: p.lay('#5f7270', step(np.abs(p.cloud(6, 'contour', octaves=2) * 5 % 1 - .5), .16, .06) * .5), p.lay('#7a4238', p.draw(lambda d, at: d.line([at(2, p.h * .7), at(p.w * .5, p.h * .5), at(p.w - 2, p.h * .24)], fill=255, width=3), .1) * .8)
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.quad([(-w / 2, .05, -h / 2), (-w / 2, .05, h / 2), (w / 2, .05 + curl * .4, h / 2), (w / 2, .06 + curl, -h / 2)], 'paper', on=ink, detail=2, both=curl > .5)


def mug(s: Solid, x: float, y: float, z: float, colour: str = '#8f988c', turn: float = 0, lying: bool = False, r: float = .85, h: float = 1.8) -> None:
    """An enamel mug, chipped to black at the rim."""
    rim = lambda p: p.lay('#26292a', p.box(-1, 0, p.around + 1, .8, .2) * .7)
    with s.turned(*([('z', 90, (0, 0, 0))] if lying else []), ('y', turn, (0, 0, 0)), move=(x, y + (r * .92 if lying else 0), z)):
        s.cyl('y', (0, 0), r, 0, h, f'enamel:{colour}', sides=6, on=rim, caps=(lying, True), cap=lambda p: (p.lay('#2a2420', p.disc(p.w / 2, p.h / 2, p.w * .4)), p.lift(-p.disc(p.w / 2, p.h / 2, p.w * .4) * .02)))
        s.tube([(r * .8, h * .82, 0), (r + .75, h * .7, 0), (r + .7, h * .28, 0), (r * .8, h * .2, 0)], .16, f'enamel:{colour}', sides=4)


def mess_tray(s: Solid, x: float, y: float, z: float, turn: float = 0, food: bool = True) -> None:
    """A pressed tray with its compartments, and what dried in them."""
    def top(p):
        w, h = p.w, p.h
        for x0, y0, x1, y1 in ((1.4, 1.4, w * .56, h * .5), (w * .6, 1.4, w - 1.4, h * .5), (1.4, h * .56, w * .34, h - 1.4), (w * .38, h * .56, w - 1.4, h - 1.4)):
            panel(p, x0, y0, x1, y1, up=-.12, lift=-.04)
        if food:
            p.lay('#55452e', p.box(2.6, h * .62, w * .32, h - 2.4, 1.6) * step(p.cloud(4, 'crust', octaves=3), .35, .5) * .85), p.lay('#7b6a44', p.box(3, 3, w * .5, h * .44, 2) * step(p.cloud(3, 'rice', octaves=3), .5, .6) * .7)
            p.lay('#4f5a3c', p.box(w * .44, h * .62, w * .8, h - 2.6, 2) * step(p.cloud(3, 'mould', octaves=3), .45, .6) * .8)
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-3.6, 0, -2.6), (3.6, .55, 2.6), 'stainless', {'up': top}, skip=('down',), loose=True)
        s.tube([(1.2, .75, -2.2), (3, .7, .9)], .16, 'steel', sides=4), s.box((2.7, .56, .7), (3.4, .85, 1.6), 'steel', skip=('down',))


@makes('folding_chair')
def folding_chair(k):
    # The village hall's last: what was drawn before them keeps its colours (few.py).
    by = {'none': {'': _chair(0), '_b': _chair(1), '_c': _chair(2)}, 'hall': {'_hall': _hall_chair(0), '_hall_b': _hall_chair(1), '_hall_c': _hall_chair(2)},
          'grown': {'_grown': _grown_chair(0), '_grown_b': _grown_chair(1)}}
    for mark, solids in by.items():
        for name, s in solids.items():
            k.solid(f'folding_chair{name}', s)
        k.show(f'folding_chair {mark}', (f'folding_chair[facing=north,mark={mark}]', 0, 0, 0))
    k.state('folding_chair', {f'mark={mark}': [f'folding_chair{name}' for name in solids for _ in range(3 if name == '_hall' else 1)] for mark, solids in by.items()})
    k.item('folding_chair', by['none'][''], 'folding_chair')


def _chair(n: int) -> Solid:
    """A tube chair that folds flat: padded seat and back in split vinyl. The second lost its stuffing, over the third hangs a coat."""
    s = Solid('folding_chair' + ('', '_b', '_c')[n])
    return _folding(s, n, ('zinc', 'coat:#6a6e64', 'zinc')[n], 'vinyl:' + ('#535d54', '#6b5d4e', '#58626a')[n])


def _hall_chair(n: int) -> Solid:
    """One of the hundred a village hall has, all of one make and its name on every back."""
    return _folding(Solid(f'folding_chair_hall_{n}'), n, 'zinc', 'vinyl:#535d54', _stencilled(n))


def _stencilled(n: int, words: str = '公民館'):
    """White letters sprayed through a tin on the back of a chair's back, as one reads them from behind; {@code n}: whose are worn how."""
    glyphs = [np.asarray(glyph(c).resize((64, 64), Image.LANCZOS), float) / 255 for c in words]

    def on(p, at):
        wide, high = 2.12, 2.75
        m = np.zeros(np.broadcast_shapes(at[0].shape, at[1].shape))
        for i, g in enumerate(glyphs):
            u, v = (at[0] - 8 - (i - 1) * wide * 1.03) / wide + .5, (12.25 + high / 2 - at[1]) / high
            m = np.maximum(m, np.where((u > 0) & (u < 1) & (v > 0) & (v < 1), g[np.clip((v * 64).astype(int), 0, 63), np.clip((u * 64).astype(int), 0, 63)], 0))
        p.lay('#b7b5a8', step(m, .35, .6) * (1 - step(p.cloud(7, 'worn', n, octaves=3), .62, .7) * .7) * .92, of='paint')
    return on


def _grown_chair(n: int) -> Solid:
    """One of the hall's that a bush has come up through: it has taken it off its feet, and holds it."""
    from .nature import BUSH, mass, sheet, shoot
    s = Solid(f'folding_chair_grown_{n}')
    way = (1, -1)[n]
    with s.turned(('z', 9 * way, (8, 0, 8)), ('x', (-7, 6)[n], (8, 0, 8)), ('y', 11 * way, (8, 0, 8)), move=(.4 * way, 2.9, (-.6, .4)[n])):
        _folding(s, 1 - n, 'zinc', 'vinyl:#535d54', _stencilled(n + 3))
    r = np.random.default_rng(seed_of('grown', n))

    def bunch(high):
        def fn(g, r_):
            w, h = g.w / 2, g.h / 2
            for j in range(5):
                a = -2.9 + 2.6 * (j + r_.random()) / 5
                shoot(g, r_, [(w, h), (w + w * .55 * np.cos(a), h + h * .55 * np.sin(a)), (w + w * .92 * np.cos(a), h + h * .9 * np.sin(a))], size=(3, 2), t=(.2 + .2 * high, .4 + .3 * high), tn=BUSH, kind='oval')
            mass(g, r_, w, h * 1.08, w * .8, h * .74, int(w * h * .6), size=(2.5, 3.9), t=(.04 + .16 * high, .42 + .4 * high), tn=BUSH, kind='oval', hang=80, open_=70, dead=.015)
        return fn
    # From the ground beside its feet up through it: between seat and back, past its sides, and over it on one side
    spots = [(8 + 5.6 * way, 18.6, 9.2, 9.4), (8 + 1.0 * way, 13.2, 10.2, 7.4), (8 - 5.4 * way, 12.2, 6.4, 8.4), (8 + 6.6 * way, 11.4, 4.6, 8.6), (8 - .6 * way, 5.6, 3.4, 8.8), (8 - 4.8 * way, 5.2, 11.6, 9.2), (8 + 4.4 * way, 5.0, 12.2, 9.4),
             (8 + 2.4 * way, 23.0, 7.4, 7.2)]
    foot = [(8 + r.normal(0, .8), 0, 8 + r.normal(0, .8)) for _ in range(3)]
    for i, k_ in enumerate((0, 2, 3, 1, 7)):
        x, y, z, _ = spots[k_]
        a = foot[i % 3]
        s.tube([a, (a[0] + (x - a[0]) * .35, y * .5, a[2] + (z - a[2]) * .3), (x, y, z)], .36, 'wood_up', sides=3, ends=False)
    for i, (x, y, z, w) in enumerate(spots):
        high = min(1, max(0, (y - 4) / 13))
        a = np.degrees(np.arctan2(z - 8, x - 8)) - 90
        for j, (turn, tip) in enumerate(((a, 22), (a + 80, -12))):
            with s.turned(('x', -tip, (x, y, z)), ('y', -turn, (x, y, z))):
                sheet(s, [(x - w / 2, y + w / 2, z), (x - w / 2, y - w / 2, z), (x + w / 2, y - w / 2, z), (x + w / 2, y + w / 2, z)], bunch(high), 'bunch', i, j, both=True)
    return s


def _folding(s: Solid, n: int, t: str, v: str, back=None) -> Solid:
    """Its tubes, its seat and its back; {@code back}: a painter for the back of that."""
    def seat(p):
        e = np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y))
        p.lift(step(np.abs(e - 1.5), .5, .2) * -.07), p.lift(p.disc(p.w / 2, p.h * .55, p.w * .3, 7) * .05)
        if n == 1:
            m = p.draw(lambda d, at: d.polygon([at(3.6, 5), at(8, 3.6), at(11, 6.4), at(9.6, 9.6), at(5.4, 8.8)], fill=255), .2)
            p.lay('#a18f5e', m), p.lift(-np.clip(m - p.shift(m, 1, 1), 0, 1) * .22), p.lift((p.cloud(2, 'foam', octaves=2) - .5) * m * .1), patch(p, 2, 10.6, 13, 13, '#8f9188', .1)
        else: c = p.crack(p.w * .25, p.h * .3, 9, 40, 1, width=.5); p.lift(-c * .14)
    pipe(s, bend([(4, .3, 3.4), (4, 7.8, 8), (4, 14.7, 11.7), (12, 14.7, 11.7), (12, 7.8, 8), (12, .3, 3.4)], 1.7), .4, t)
    pipe(s, bend([(4.9, .3, 13.1), (4.9, 7.2, 4.5), (11.1, 7.2, 4.5), (11.1, .3, 13.1)], 1.2), .38, t)
    pipe(s, [(4, 2.4, 4.7), (12, 2.4, 4.7)], .26, t, 4), pipe(s, [(4.9, 2, 11), (11.1, 2, 11)], .26, t, 4)
    for x, z in ((4, 3.3), (12, 3.3), (4.9, 13.3), (11.1, 13.3)): foot(s, x, z, .62, .8)
    with s.turned(('x', 3, (8, 8, 8))):
        s.box((4.5, 7.7, 3.7), (11.5, 8.8, 10.9), v, {'up': seat, 'side': lambda p: seam(p, 0, p.h * .6, p.w, p.h * .6, .5, .08)})
        s.cyl('x', (8.2, 3.75), .52, 4.7, 11.3, v, sides=6)
    if n == 1: s.box((7, 7.2, 6), (8.6, 7.7, 7.4), 'foam', skip=('up',))
    b = lambda y, o: [(x, y + d, 7.8 + (y - 7.8) * .536 + o + d * .5 + c) for x, c, d in ((4.45, -.25, 0), (6.2, .2, .1), (9.8, .2, .1), (11.55, -.25, 0))]
    skin(s, [b(14.3, -.75), b(10.1, -.75)], v, inner=(8, 12, 20)), skin(s, [b(14.3, .25), b(10.1, .25)], v, back, inner=(8, 12, 0), detail=3 if back else 1)
    for y in (14.3, 10.1): skin(s, [b(y, -.75), b(y, .25)], v, inner=(8, 12, 10.2))
    for i in (0, 3): skin(s, [[b(14.3, -.75)[i], b(14.3, .25)[i]], [b(10.1, -.75)[i], b(10.1, .25)[i]]], v, inner=(8, 12, 10.2))
    if n == 2:                                                          # somebody's jacket
        def sew(p, at): p.lay('#3d4136', np.maximum(step(np.abs(at[0] - 8), .14, .06) * (at[2] > 11), step(np.abs(at[1] - 7.4), .12, .05)) * .6)
        f = [[(3.3, 9.3, 7.9), (4.3, 8.9, 6.6), (6.4, 9.3, 6.3), (8.6, 8.9, 6.7), (10.6, 9.4, 6.4), (12.4, 9.2, 7.4)], [(3.1, 12.6, 9.6), (4.2, 12.6, 8.3), (6.4, 12.4, 8.5), (8.6, 12.6, 8.8), (10.8, 12.4, 8.7), (12.8, 12.8, 9.8)],
             [(3, 14.7, 11.1), (4.4, 15.3, 10.6), (6.4, 15.5, 11.1), (8.8, 15.5, 11.1), (10.8, 15.4, 11), (12.9, 14.8, 11.5)], [(3, 13.6, 12.4), (4.2, 14.6, 12.6), (6.4, 14.9, 12.8), (8.8, 14.8, 12.8), (10.8, 14.6, 12.6), (12.9, 13.6, 12.5)],
             [(3.1, 9, 11.4), (4.3, 9.6, 12.4), (6.4, 9.4, 11.8), (8.8, 9.6, 12.5), (10.8, 9.3, 11.9), (12.7, 9.2, 11.6)], [(3.4, 5, 11.2), (4.4, 4.5, 12.4), (6.4, 4.8, 11.6), (8.9, 4.3, 12.6), (10.8, 4.7, 11.7), (12.4, 5.1, 11.6)]]
        skin(s, f[:3], 'wool', sew, inner=(8, 11, 14), both=bool(back)), skin(s, f[2:], 'wool', sew, inner=[(8, 12, 9), (8, 9, 6), (8, 9, 6), (8, 9, 6)], both=bool(back))
        skin(s, [[(12.3, 14.7, 10.9), (12.4, 14.6, 12.6)], [(13.2, 13.4, 10.6), (13.3, 13.2, 12.5)], [(13.7, 9.6, 10.2), (13.9, 9.4, 12)], [(13.3, 6.2, 10.5), (13.5, 6, 12.2)]], 'wool', inner=(8, 9, 11.4), both=True)
        for z0, z1, way in ((10.9, 10.5, 1), (12.6, 12.2, -1)): skin(s, [[(12.3, 14.7, z0), (12, 13.6, z0)], [(13.2, 13.4, (z0 + z1) / 2 - .1 * way), (12.3, 12.2, (z0 + z1) / 2 + .16 * way)], [(13.7, 9.6, z1 - .3), (12.6, 9.6, z1 - .2)], [(13.3, 6.2, z1), (12.4, 6, z1)]], 'wool', inner=(12.9, 9, 11.4))
    return s


@makes('folding_table')
def folding_table(k):
    looks(k, 'folding_table', {'': [_folding_table(0), _folding_table(1)]})


def _folding_table(n: int) -> Solid:
    """A meeting-room table: a thin board with a black lip, tube legs that fold under it, a wire tray for bags."""
    s = Solid('folding_table' + ('_b' if n else ''), along='x')
    t = 'coat:#7a7f78'

    def top(p):
        ring(p, 9, 21, 2.4), ring(p, 11.4, 22.8, 2.4, .3), ring(p, 24, 8, 2.6, .3)
        p.lay('#6b5a3e', step(p.cloud(17, 'wet', octaves=4), .74, .8) * .22)
        scratch(p, 17, 25, 27, 22, '#c0b28c', .5, .5), scratch(p, 4, 7, 11, 9, '#5f4e35', .6, .4)
        if n: p.lay('#3a2e22', p.disc(20, 26, 1.6, 1) * .6), dust(p, (5, 4, 16, 14), much=.3)
        else: dust(p, (18, 12, 28, 22), much=.34)
    run(s, (0, 12.9, .5), (16, 13.7, 15.5), {'up': 'timber:#998463', 'all': 'plastic:#3c3a35'}, {'up': top}, skip=('west', 'east'))
    for z in (.2, 15.4): run(s, (0, 12.8, z), (16, 13.78, z + .4), 'plastic:#3c3a35')
    for side in ('west', 'east'):
        x = 0 if side == 'west' else 15.6
        with s.only(**{side: False}): s.box((x, 12.8, .6), (x + .4, 13.78, 15.4), 'plastic:#3c3a35', skip=('north', 'south'))
    for z in (2, 13.4): run(s, (0, 12, z), (16, 12.9, z + .6), t, skip=('up',), end=1)
    for z in (4, 7.9, 11.8): s.box((0, 10.7, z), (16, 10.95, z + .25), 'zinc', skip=('west', 'east'))      # the tray: wires on a hanger
    s.box((7.8, 10.45, 3.65), (8.05, 10.7, 12.35), 'zinc', skip=('up', 'north', 'south'))
    for z in (3.4, 12.35): s.box((7.8, 10.45, z), (8.05, 12.9, z + .25), 'zinc', skip=('up', 'down'))
    for side, x, way in (('west', 1.7, 1), ('east', 14.3, -1)):
        with s.only(**{side: False}):
            pipe(s, bend([(x, .4, 1.6), (x, 12.4, 2.4), (x, 12.4, 13.6), (x, .4, 14.4)], 1), .45, t)
            pipe(s, [(x, 3.6, 1.8), (x, 3.6, 14.2)], .3, t, 4)
            for z in (1.6, 14.4): foot(s, x, z, .7)
            for z in (5, 11): s.quad([(x, 7.6, z), (x, 7, z), (x + way * 4.6, 12.2, z), (x + way * 4.6, 12.8, z)], 'zinc', both=True)     # stays that lock it
            pipe(s, [(x, 7.3, 1.9), (x, 7.3, 14.1)], .26, t, 4)
    if n:
        paper(s, 5.6, 13.7, 5, 12, kind=1), paper(s, 7.4, 13.74, 5.6, -21, kind=0, curl=.8), paper(s, 11.4, 13.7, 10.4, 78, 4, 5.4, 2, .1)
        mug(s, 12.6, 13.7, 4.6, turn=40), s.tube([(8.6, 13.9, 9.4), (6.2, 13.9, 11.6)], .15, 'timber:#a8853f', sides=4)
    return s


@makes('mess_table')
def mess_table(k):
    """Rows of these stand in canteens: one top, legs at the ends and at every other joint, a tray here and there that nobody took back."""
    s = Solid('mess_table', along='x')
    t = 'coat:#6b7164'

    def top(n):
        def fn(p):
            p.lift((p.cloud(26, 'faded', n, octaves=2) - .5) * .05), p.lay('#86795a', step(p.cloud(17, 'stain', n, octaves=2), .74, .8) * .2)
            for x, y in (((22, 23),), ((9, 9), (23, 24)), ())[n]: p.lay('#7d7156', (p.disc(x, y, 3.7, .3) - p.disc(x, y, 2.7, .3)) * step(p.cloud(5, 'ring', x, octaves=2), .4, .5) * .3)      # where hot pans stood
            for a in (((6, 10, 15, 12), (19, 7, 23, 15)), ((17, 20, 27, 19),), ((4, 22, 9, 17), (12, 6, 13, 13), (20, 21, 28, 23)))[n]: scratch(p, *a, '#6f6b5c', .5, .45)
            dust(p, much=.24)
        return fn
    run(s, (0, 12.8, .5), (16, 13.6, 15.5), 'ply', None, skip=('west', 'east', 'up'))
    for i in range(3):
        with s.only(every=('x', 3, i)): s.box((0, 12.8, .5), (16, 13.6, 15.5), 'plastic:#a8a48f', {'up': top((0, 1, 2)[i])}, only=('up',), hollow=True)
    for z in (0, 15.5): run(s, (0, 12.6, z), (16, 13.68, z + .5), 'stainless', {'side': lambda p: p.lift(-p.box(-1, p.h * .45, p.w + 1, p.h * .6, .1) * .1)}, end=0)
    for side, x in (('west', 0), ('east', 15.5)):
        with s.only(**{side: False}): s.box((x, 12.6, .5), (x + .5, 13.68, 15.5), 'stainless', skip=('north', 'south'))
    for z in (2.4, 13): run(s, (0, 11.8, z), (16, 12.8, z + .6), t, skip=('up',), end=1)

    def legs(x):
        pipe(s, bend([(x, .5, 1.8), (x, 12.3, 1.8), (x, 12.3, 14.2), (x, .5, 14.2)], 1.4), .5, t)
        pipe(s, [(x, 3, 1.8), (x, 3, 14.2)], .34, t, 4), foot(s, x, 1.8, .75), foot(s, x, 14.2, .75)
    with s.only(west=False): legs(1.6)
    with s.only(east=False): legs(14.4)
    with s.only(west=True, every=('x', 2)): legs(.6)
    for z in (2.5, 13.4):                                               # stays that lock the legs
        with s.only(west=False): s.quad([(1.6, 7.4, z), (1.6, 6.8, z), (6.4, 12, z), (6.4, 12.7, z)], 'zinc', both=True)
        with s.only(east=False): s.quad([(9.6, 12.7, z), (9.6, 12, z), (14.4, 6.8, z), (14.4, 7.4, z)], 'zinc', both=True)
    with s.only(every=('x', 3, 0)): mess_tray(s, 7.4, 13.6, 5, 8), mug(s, 12.4, 13.6, 4.4, turn=30)
    with s.only(every=('x', 3, 1)):
        mug(s, 5, 13.6, 10.6, '#7d6a52', 70, lying=True)
        s.cyl('y', (10.6, 5.6), 1.1, 13.6, 14.9, 'enamel:#9aa196', sides=8, r2=1.9, caps=(False, True), cap=lambda p: (p.lay('#2f2a22', p.disc(p.w / 2, p.h / 2, p.w * .42)), p.lay('#5b4a30', p.disc(p.w / 2 + .6, p.h / 2 + .4, p.w * .26) * .8)))
    k.prop('mess_table', s)


@makes('mess_bench')
def mess_bench(k):
    """Two boards on bent tube, polished by trousers, the paint left only at the edges."""
    s = Solid('mess_bench', along='x')
    t = 'coat:#6b7164'

    def top(n, i):
        def fn(p):
            q = np.abs(p.y - p.h * .5) / p.h + (p.cloud(15, 'sat', n, i, octaves=2, stretch=3) - .5) * .34      # worn through but for the edges
            p.lay(tone('#6a7059'), step(q, .36, .46) * .8, .5), p.lay('#a8987a', step(q, .16, .02) * .16)
            if n and i == 1: p.lift(-p.crack(4, 5, 16, 8, 2, width=.7, wander=.15, fork=0) * .16)
            if i == 2: p.lay(GRIME, step(p.cloud(9, 'spilt', n, octaves=2), .62, .72) * .3, .7)
            for x in (4.8, 27.2): bolt(p, x, 2, .75, '#6d706a'), bolt(p, x, p.h - 2, .75, '#6d706a')
        return fn
    edge = lambda p: p.lay(tone('#5f654f'), step(p.y, .4, 1) * .8, .45)
    for n, (z0, z1) in enumerate(((4, 7.8), (8.2, 12))):
        run(s, (0, 7.1, z0), (16, 8, z1), 'timber:#8c7a5c', {'side': edge}, skip=('up',))
        for i in range(3):
            with s.only(every=('x', 3, i)): s.box((0, 7.1, z0), (16, 8, z1), 'timber:#8c7a5c', {'up': top(n, i)}, only=('up',), hollow=True)

    def legs(x):
        pipe(s, bend([(x, .4, 4.6), (x, 6.7, 5), (x, 6.7, 11), (x, .4, 11.4)], 1), .45, t), pipe(s, [(x, 2.4, 4.7), (x, 2.4, 11.3)], .28, t, 4)
        s.box((x - .8, 6.7, 4.4), (x + .8, 7.1, 11.6), t, skip=('up',)), foot(s, x, 4.6, .68), foot(s, x, 11.4, .68)
    with s.only(west=False): legs(2.4)
    with s.only(east=False): legs(13.6)
    with s.only(west=True, every=('x', 2)): legs(.8)
    run(s, (0, 5.9, 7.7), (16, 6.6, 8.3), t, end=2.4)
    k.prop('mess_bench', s)


# --- The kitchen -----------------------------------------------------------------------------------------------------


@makes('canteen_counter')
def canteen_counter(k):
    """A serving counter: a run of steel top over laminate, three rails to slide a tray along; every third block has two food
    wells sunk in it, another a pile of trays. Behind, doors that slide, one of them gone."""
    s = Solid('canteen_counter', along='x')
    lam = 'plastic:#8f9a8a'

    def front(p):
        p.lift(-p.box(-9, 0, p.w + 9, 3.4, 2) * .12)                    # shadow of the top
        p.lay(tone('#5e6d63'), p.box(-9, 6.4, p.w + 9, 9, .2) * (1 - step(p.cloud(9, 'worn', octaves=3), .76, .84) * .8) * .8)
        p.lay(GRIME, step(p.y + p.cloud(9, 'kicks', octaves=4) * 8, p.h - 5, p.h + 2) * .5, .6), p.lay('#2f3230', p.draw(lambda d, at: [d.line([at(x, y), at(x + w, y - 1)], fill=255, width=4) for x, y, w in ((4, 20, 5), (19, 22, 7), (22, 18, 3))], .3) * .4)
        weep(p, (9, 24), 9, (5, 11), (1.4, 3), GRIME, .35)

    def rear(n):
        def fn(p):
            seam(p, 0, 1.6, p.w, 1.6, 1.4, .16), seam(p, 0, p.h - 1.6, p.w, p.h - 1.6, 1.4, .16), seam(p, p.w / 2, 1.6, p.w / 2, p.h - 1.6, 1, .16)
            for x in (p.w * .12, p.w * .62) if n else (p.w * .62,): panel(p, x, p.h * .34, x + 1.8, p.h * .62, '#2f3433', -.14)
            weep(p, (5, 21), 2, (6, 14), strength=.35), dent(p, p.w * .7, p.h * .7, 4, .06)
        return fn
    run(s, (0, 0, 4), (16, 1.6, 14.6), 'plastic:#33373a', skip=('up',), end=.6)
    run(s, (0, 1.6, 3), (16, 14.2, 4), {'north': lam, 'all': 'stainless'}, {'north': front}, skip=('up',), end=0)
    for side, x in (('west', 0), ('east', 15.4)):
        with s.only(**{side: False}):
            s.box((x, 1.6, 4), (x + .6, 14.2, 14.2), 'stainless', {'side': lambda p: (dent(p, 9, 14, 5, .08), weep(p, (4, 15), 1, (6, 12), (1, 3), GRIME, .4))}, skip=('up', 'north'))
            s.box((0, 1.6, 14.2), (16, 14.2, 15), 'stainless', only=(side,))
            with s.only(every=('x', 3, 2)): s.box((x, 2.6, 14.2), (x + .6, 13.2, 15), 'stainless', only=('south', 'east' if side == 'west' else 'west'))
    for i in (0, 1):
        with s.only(every=('x', 3, i)): s.box((0, 1.6, 14.2), (16, 14.2, 15), 'stainless', {'south': rear(i)}, skip=('up', 'west', 'east', 'north'))
    with s.only(every=('x', 3, 2)):                                     # doors gone: a shelf, a pot, plates
        s.box((0, 1.6, 14.2), (16, 2.6, 15), 'stainless', skip=('west', 'east')), s.box((0, 13.2, 14.2), (16, 14.2, 15), 'stainless', skip=('west', 'east', 'up')), s.box((7.6, 2.6, 14.2), (8.4, 13.2, 15), 'stainless', skip=('up', 'down'))
        s.box((0, 2.2, 4.2), (16, 2.6, 14.2), 'stainless', {'up': dust}, only=('up',)), s.box((0, 7.6, 5), (16, 8.1, 14), 'stainless', {'up': dust}, skip=('west', 'east'))
        s.quad([(0, 13.2, 4.1), (0, 2.6, 4.1), (16, 2.6, 4.1), (16, 13.2, 4.1)], 'plastic:#4b504d')
        s.cyl('y', (4.4, 11.2), 1.6, 8.1, 9.6, 'enamel:#a9aa9c', sides=8, r2=2, on=lambda p: p.lift(p.every(1, .4, 'y') * -.12)), s.cyl('y', (12, 10.8), 2.2, 2.6, 6.2, 'zinc', sides=8, on=lambda p: (dent(p, p.w * 2.4, 3, 3), seam(p, -1, 1.4, p.around + 1, 1.4)), cap=lambda p: p.lay('#222625', p.disc(p.w / 2, p.h / 2, p.w * .43)))
    # the top: rolled front edge; plain, or let in for two wells
    lip = lambda p: (p.lift(p.box(-9, 0, p.w + 9, 1, .4) * .06), p.lift(-p.box(-9, p.h - .9, p.w + 9, p.h, .4) * .1))
    grease = lambda p: (p.lay('#6f6a55', step(p.cloud(16, 'grease', octaves=4), .66, .76) * .24), scratch(p, 5, 12, 14, 10, '#c9cdc4', .5, .5), scratch(p, 18, 20, 27, 23, '#c9cdc4', .5, .4), dust(p, much=.26))
    run(s, (0, 14.2, 2.4), (16, 16, 3), 'stainless', {'north': lip}, end=0), run(s, (0, 14.2, 15.4), (16, 16, 16), 'stainless', {'south': lip}, end=0)
    for i in (1, 2):
        with s.only(every=('x', 3, i)): s.box((0, 14.2, 3), (16, 16, 15.4), 'stainless', {'up': grease}, only=('up',))
    for side in ('west', 'east'):
        with s.only(**{side: False}): s.box((0, 14.2, 3), (16, 16, 15.4), 'stainless', only=(side,), keep=True)
    with s.only(every=('x', 3, 0)):
        for lo, hi in (((0, 3), (1, 15.4)), ((7.6, 3), (8.4, 15.4)), ((15, 3), (16, 15.4)), ((1, 3), (7.6, 4.4)), ((8.4, 3), (15, 4.4)), ((1, 13.4), (7.6, 15.4)), ((8.4, 13.4), (15, 15.4))):
            s.box((lo[0], 15, lo[1]), (hi[0], 16, hi[1]), 'stainless', only=('up',))
        for j, (a, b) in enumerate(((1, 7.6), (8.4, 15))):              # a pan in each: dried stew, and a lid slid half over the other
            crust = lambda p, j=j: (p.lay('#3f3323' if j == 0 else '#5e5a48', step(p.cloud(9, 'crust', j, octaves=4), .3, .5) * .9), p.lift((p.cloud(3, 'lumps', j, octaves=3) - .5) * .14), p.lay('#59644a', step(p.cloud(6, 'mould', j, octaves=3), .7, .8) * .6))
            s.quad([(a, 13, 4.4), (a, 13, 13.4), (b, 13, 13.4), (b, 13, 4.4)], 'stainless', crust)
            s.quad([(a, 16, 4.4), (a, 13, 4.4), (b, 13, 4.4), (b, 16, 4.4)], 'stainless'), s.quad([(b, 16, 13.4), (b, 13, 13.4), (a, 13, 13.4), (a, 16, 13.4)], 'stainless')
            s.quad([(a, 16, 13.4), (a, 13, 13.4), (a, 13, 4.4), (a, 16, 4.4)], 'stainless'), s.quad([(b, 16, 4.4), (b, 13, 4.4), (b, 13, 13.4), (b, 16, 13.4)], 'stainless')
        with s.turned(('y', 4, (11.7, 0, 9)), ('x', 3, (11.7, 16, 9))): s.box((8.3, 16.1, 6.2), (15.1, 16.6, 14.6), 'stainless', {'up': lambda p: (panel(p, 1.6, 1.6, p.w - 1.6, p.h - 1.6, up=.07), dust(p, much=.3))}), s.box((10.4, 16.6, 10), (13, 17.3, 10.6), 'plastic:dark', skip=('down',))
        s.tube([(3, 13.6, 7.6), (4.2, 15.6, 11), (5.4, 17.3, 14.4)], .2, 'steel', sides=4)                # a ladle left standing in it
    with s.only(every=('x', 3, 1)):
        for i, (dx, a) in enumerate(((0, 2), (.2, -3), (-.1, 4), (.3, 0))):
            with s.turned(('y', a, (0, 0, 0)), move=(5.2 + dx, 16 + i * .5, 8.4)): s.box((-3.6, 0, -4.4), (3.6, .42, 4.4), ('plastic:#6d7a6e', 'plastic:#7d6b52')[i == 2], {'up': (lambda p: (panel(p, 1, 1, p.w - 1, p.h - 1, up=-.08), dust(p, much=.4))) if i == 3 else None}, skip=('down',) if i else ())
    # the tray slide
    for z in (.45, 1.35): run(s, (0, 12.4, z), (16, 12.9, z + .5), 'chrome', end=.4)
    def bracket(x):
        s.quad([(x, 12.4, .5), (x, 11.8, .5), (x, 9.4, 3), (x, 12.4, 3)], 'stainless', both=True)
    with s.only(west=False): bracket(1.6)
    with s.only(east=False): bracket(14.4)
    with s.only(west=True, every=('x', 2)): bracket(.1)
    k.prop('canteen_counter', s)


@makes('field_stove')
def field_stove(k):
    k.states('field_stove', {f'state={x}': _stove(x) for x in ('on', 'off', 'broken')}, item='state=off')


def _stove(state: str) -> Solid:
    """A cast stove with a barred door, an ash drawer, two rings on its plate and a pipe into the wall behind."""
    s = Solid(f'field_stove_{state}', dirt=.7)
    on, broken = state == 'on', state == 'broken'
    c = 'cast'
    for x in (2.2, 11.8):
        for z in (2.8, 12):
            with s.turned(('z', 6 if x < 5 else -6, (x + 1, 2.4, 0))): s.box((x, 0, z), (x + 2, 2.6, z + 2), c, skip=('up', 'down'))

    def flank(p):
        for y in (4.4, p.h - 4): p.emboss(p.box(-1, y - .7, p.w + 1, y + .7, .3), .09, .12)
        p.emboss(p.box(4, 7, p.w - 4, p.h - 7, .3), .06, .09), weep(p, (6, 17), 1, (4, 9), strength=.4)
    s.box((1.9, 2.3, 2.4), (14.1, 12.2, 14.2), c, {'side': flank, 'north': lambda p: (p.lift(-p.box(4, 3, p.w - 4, 15, 4) * .05), p.lay('#8b857a', p.box(5, 0, p.w - 5, 4, 3) * .12))})

    def plate(p):                                                       # rings to lift out, and the rust round them
        for x, y, r in ((8.6, 11, 5.4), (19.6, 11, 5.4)):
            for q in (r, r * .62): p.lift(-(p.disc(x, y, q, .4) - p.disc(x, y, q - .7, .4)) * .17)
            p.lift(p.disc(x, y, r - .8, .6) * .03), bolt(p, x, y, .8), p.lay(RUST, (p.disc(x, y, r + 2, 3) - p.disc(x, y, r, 1)) * .22, .5)
        p.lay('#7d7566', step(p.cloud(9, 'spilt', octaves=4), .72, .8) * .35)
        if broken: p.lift(-p.crack(14, 0, 30, 95, 1, width=1.1, wander=.4) * .3)
    s.box((1.1, 12.2, 1.4), (14.9, 13.3, 15), c, {'up': plate, 'side': lambda p: p.lift(p.box(-1, 0, p.w + 1, .8, .2) * .07)})

    # the fire: a recess with a floor of coals behind bars
    def coals(p):
        n = p.cloud(4, 'coal', octaves=3)
        if on:
            p.fill(Tone('#2c1510', '#702a14', '#b2521f', '#d98834', '#e8b765'), np.clip(.04 + n * .7 - p.y / p.h * .1 + .2 * (p.y > p.h * .45), 0, 1))
            p.lay('#1d1512', step(p.cloud(3, 'dark', octaves=2), .62, .72) * .8 * (p.y > p.h * .4))
        else: p.fill(Tone('#121313', '#1f1f1e', '#34322e', '#5d594f'), np.clip(n * .6 + .5 * step(p.y, p.h * .5, p.h), 0, 1))
    s.quad([(11.2, 9.9, 2.3), (11.2, 5.5, 2.3), (4.8, 5.5, 2.3), (4.8, 9.9, 2.3)], 'glow:#c06a34' if on else 'cast', coals, lit=14 if on else 0)
    s.box((3.8, 10, 1.6), (12.2, 10.9, 2.4), c, skip=('south',)), s.box((3.8, 4.6, 1.6), (12.2, 5.5, 2.4), c, skip=('south',))
    for x in (3.8, 11.3): s.box((x, 5.5, 1.6), (x + .9, 10, 2.4), c, skip=('south', 'up', 'down'))

    def door():
        for y in (5.6, 9.1): s.box((4.2, y, .9), (11.8, y + .8, 1.5), 'iron')
        for x in (4.2, 11): s.box((x, 6.4, .9), (x + .8, 9.1, 1.5), 'iron', skip=('up', 'down'))
        for x in (5.9, 7.7, 9.5): s.box((x, 6.4, 1), (x + .6, 9.1, 1.4), 'iron', skip=('up', 'down'))
        for y in (5.9, 8.8): s.cyl('y', (12, 1.2), .4, y, y + .9, 'steel', sides=6)
        s.tube([(4.6, 7.7, .9), (4, 7.7, .1), (4, 6.2, -.1)], .22, 'chrome', sides=5, ends=False)
    if broken:
        with s.turned(('y', 62, (12, 0, 1.2)), ('z', 7, (12, 5.6, 1.2))): door()
    else: door()
    s.box((4.6, 2.7, 1.4 if not broken else -.6), (11.4, 4.3, 2.4), 'iron', {'north': lambda p: (vent(p, 4, 1, p.w - 4, 2.4, 1.4, 'x'), p.lift(p.box(p.w / 2 - 2, 2.2, p.w / 2 + 2, 2.8, .1) * .16)), 'up': lambda p: p.lay('#7f7a6f', p.box(.8, .8, p.w - .8, p.h, .5) * .9)}, skip=('south',))
    s.cyl('x', (3.5, 1 if not broken else -1), .3, 7, 9, 'steel', sides=6)
    # the pipe
    pipe_ = lambda p: (weep(p, (p.w * .5, p.w * 3.4), 0, (4, 9), strength=.5), p.lift(-p.box(-1, p.h * .5, 99, p.h * .5 + .8, .1) * .1))
    s.cyl('y', (8, 12), 1.95, 13.3, 14.1, c, sides=8, caps=(False, True))
    if not broken:
        s.cyl('y', (8, 12), 1.35, 14.1, 17.4, 'steel', sides=8, on=pipe_, caps=(False, False))
        s.tube(bend([(8, 17.4, 12), (8, 19.4, 12), (8, 19.4, 15.9)], 2, 3), 1.35, 'steel', sides=8, ends=False)
        s.cyl('z', (8, 19.4), 2.1, 15.5, 16, 'steel', sides=8, caps=(True, False))
        pot(s, (4.5, 13.3, 6.9), '#6c7b78', 2.2, 3.4)
        s.tube([(11.6, 13.45, 5), (11.4, 14.1, 8.6)], .2, 'timber:#7a6344', sides=4)
    else:                                                               # it came down
        s.cyl('y', (8, 12), 1.35, 14.1, 15, 'steel', sides=8, cap=lambda p: p.lay('#151616', p.disc(p.w / 2, p.h / 2, p.w * .42)))
        with s.turned(('x', 74, (0, 0, 0)), ('y', 28, (0, 0, 0)), move=(6.2, 14.7, 3.4)): s.cyl('y', (0, 0), 1.35, -4.4, 6.4, 'steel', sides=8, on=pipe_, cap=lambda p: p.lay('#151616', p.disc(p.w / 2, p.h / 2, p.w * .42)))
        s.quad([(4, .06, -2.6), (3.2, .06, 2.4), (13, .06, 2.6), (12.4, .06, -2)], 'cast', lambda p: (p.fill(Tone('#3a3835', '#5f5b53', '#8a8478', '#a59e90'), p.cloud(6, 'ash', octaves=4)), p.cut(1 - step(np.hypot((p.x - p.w / 2) / p.w, (p.y - p.h * .6) / p.h) + (p.cloud(5, 'edge', octaves=3) - .5) * .3, .46, .43))))
        for x, z, a in ((6, -.6, 20), (9.4, .4, 60)):
            with s.turned(('y', a, (x, 0, z))): s.box((x - .7, 0, z - .5), (x + .6, .8, z + .5), 'cast', skip=('down',))
    return s


@makes('water_dispenser_military')
def water_dispenser_military(k):
    """A cooler on a steel stand: the bottle upside down on its collar, a third full and green; two taps over a tray; paper cups."""
    s = Solid('water_dispenser_military')
    g = ARMY
    for x in (3.8, 11):
        for z in (4, 11.4): s.box((x, 0, z), (x + 1.2, .8, z + 1.2), 'rubber', skip=('up', 'down'))
    low = lambda p: (frame(p, 1.6, 1.4, p.w - 1.6, p.h - 1.2), panel(p, p.w - 5, 3, p.w - 3.6, 5, 'silver', .12), dent(p, 7, 7, 4, .08), weep(p, (4, 13), 1.6, (3, 8), strength=.4))
    s.box((3.2, .8, 3.4), (12.8, 4.6, 12.8), g, {'north': low, 'south': lambda p: (vent(p, 3, 1.6, p.w - 3, p.h - 1.6, 1.8),), 'side': lambda p: weep(p, (5, 14), 0, (3, 7), strength=.4)}, skip=('up',))
    s.box((3.2, 4.6, 6.6), (12.8, 8.6, 12.8), g, {'north': lambda p: (p.lift(-.06), weep(p, (6, 12), 3, (3, 5), (1, 2), '#8a8a78', .5)), 'south': lambda p: (vent(p, 3, 1.4, p.w - 3, p.h - 1.4, 1.8), label(p, 4, 2, 9, 5, 'white', 'dark', 2)), 'side': lambda p: seam(p, 0, p.h - .3, p.w, p.h - .3)})
    for x in (3.2, 12): s.box((x, 4.6, 3.4), (x + .8, 7.8, 6.6), g, skip=('south', 'up'))
    s.box((3.2, 7.8, 3.2), (12.8, 8.6, 6.6), g, {'north': lambda p: p.lift(-p.box(1, 1, p.w - 1, 1.5, .1) * .08)}, skip=('south',))
    s.box((3.9, 4.4, 3), (12.1, 5, 6.6), 'plastic:#3a3f3e', {'up': lambda p: (grille(p, 1, 1, p.w - 1, p.h - 1, 2, .8), p.lay('#7f8168', p.patches(.2, 7, 'lime', edge=.3) * .4))}, skip=('south', 'down'))
    for x, col in ((6.2, '#55707c'), (9.8, '#84463c')):
        s.cyl('z', (x, 6.9), .5, 4.8, 6.6, 'chrome', sides=6, caps=(True, False)), s.cyl('y', (x, 5.2), .38, 5.9, 6.9, 'chrome', sides=6)
        s.box((x - .35, 7.2, 4.4), (x + .35, 7.6, 5.8), f'plastic:{col}')
    # the bottle
    s.cyl('y', (8, 8.6), 3.4, 8.6, 9.3, 'plastic:#4a4f4c', sides=10, caps=(False, True))

    def water(p):
        p.lay('#5f7c74', p.box(-1, p.h * .62 if p.h > 6 else -1, p.around + 1, p.h + 1, .3) * .5), p.lay('#48604f', step(p.cloud(6, 'algae', octaves=3) + p.y / p.h * .4, .74, .9) * .55 * (p.y > p.h * .6))
        i = int(p.left / p.w)
        p.lift(p.box(p.left + p.w * .3, 0, p.left + p.w * .55, p.h, .3) * (.16 if i % 5 == 1 else .05 if i % 2 else 0)), p.lift(-p.box(-1, -1, p.around + 1, .7, .2) * .08)
        for y in np.arange(3, p.h - 1, 4): p.lift(-p.box(-1, y, p.around + 1, y + .8, .2) * .09), p.lift(p.box(-1, y + .8, p.around + 1, y + 1.4, .2) * .08)
    b = 'plastic:#91aaab'
    s.cyl('y', (8, 8.6), 1.7, 9.3, 10.6, b, sides=10, r2=3.3, on=water, caps=(False, False)), s.cyl('y', (8, 8.6), 3.3, 10.6, 15.4, b, sides=10, on=water, caps=(False, False))
    s.cyl('y', (8, 8.6), 3.3, 15.4, 16, b, sides=10, r2=2.7, caps=(False, True), cap=lambda p: (p.lift(-(p.disc(p.w / 2, p.h / 2, 4) - p.disc(p.w / 2, p.h / 2, 3)) * .1), dust(p, much=.4)))
    # cups in their tube at the side, one on the floor
    s.cyl('y', (2.35, 6), .8, 4.6, 8.8, 'zinc', sides=6, caps=(True, False)), s.cyl('y', (2.35, 6), .62, 8.8, 9.9, 'paper', sides=6, r2=.8, caps=(False, True), cap=lambda p: p.lay('#4a4a42', p.disc(p.w / 2, p.h / 2, p.w * .36)))
    s.cyl('y', (2.35, 6), .55, 3.7, 4.6, 'paper', sides=6, r2=.5)
    with s.turned(('z', 86, (0, 0, 0)), ('y', 35, (0, 0, 0)), move=(6.6, .7, 1.4)): s.cyl('y', (0, 0), .5, -.7, .8, 'paper', sides=6, r2=.72, cap=lambda p: p.lay('#4a4a42', p.disc(p.w / 2, p.h / 2, p.w * .36)))
    k.prop('water_dispenser_military', s)


@makes('water_jerrycan')
def water_jerrycan(k):
    looks(k, 'water_jerrycan', {'': [_steel_can(), _poly_can()]})


def _steel_can() -> Solid:
    """The army's can: two pressed shells with an X in each, three handles, a spout under a cam lever; a white band says water."""
    s = Solid('water_jerrycan')
    c = 'coat:#5f6d64'

    def shell(p):
        w, h = p.w, p.h
        m = p.draw(lambda d, at: [d.line([at(*a), at(*b)], fill=255, width=13) for a, b in (((2.6, 2.6), (w - 2.6, h - 2.6)), ((w - 2.6, 2.6), (2.6, h - 2.6)))], .2)
        p.emboss(p.box(1.6, 1.6, w - 1.6, h - 1.6, .4), .05, .08), p.lift(-m * .05)
        p.lift(-np.clip(m - p.shift(m, .9, .9), 0, 1) * .2), p.lift(np.clip(m - p.shift(m, -.8, -.8), 0, 1) * .15)
        weep(p, (3, w - 5), 2, (4, 9), strength=.5)
    weld = lambda p: (p.lift(-p.box(p.w / 2 - .5, -1, p.w / 2 + .5, p.h + 1, .1) * .13), p.lift(p.box(p.w / 2 + .5, -1, p.w / 2 + 1.1, p.h + 1, .1) * .08), p.lay(tone('#b5b3a3'), p.box(-1, 4.4, p.w + 1, 6.6, .2) * (1 - step(p.cloud(4, 'band', octaves=3), .6, .75) * .8) * .85, .6))
    s.box((5.2, .4, 4.2), (10.8, 8.2, 11.8), c, {'north': weld, 'south': weld}, skip=('up', 'west', 'east'))
    for q in ([(5.2, 8.2, 4.2), (5.2, .4, 4.2), (5.2, .4, 11.8), (5.2, 8.2, 11.8)], [(10.8, 8.2, 11.8), (10.8, .4, 11.8), (10.8, .4, 4.2), (10.8, 8.2, 4.2)]): s.quad(q, c, shell, detail=2)
    s.box((5.7, 0, 4.8), (10.3, .4, 11.2), c, skip=('up', 'down'))
    s.quad([(5.9, 9, 5.4), (5.2, 8.2, 4.2), (5.2, 8.2, 11.8), (5.9, 9, 11.2)], c)
    s.quad([(10.1, 9, 11.2), (10.8, 8.2, 11.8), (10.8, 8.2, 4.2), (10.1, 9, 5.4)], c)
    s.quad([(10.1, 9, 5.4), (10.8, 8.2, 4.2), (5.2, 8.2, 4.2), (5.9, 9, 5.4)], c), s.quad([(5.9, 9, 11.2), (5.2, 8.2, 11.8), (10.8, 8.2, 11.8), (10.1, 9, 11.2)], c)
    s.quad([(5.9, 9, 5.4), (5.9, 9, 11.2), (10.1, 9, 11.2), (10.1, 9, 5.4)], c, lambda p: (p.lift(-p.box(p.w / 2 - .4, -1, p.w / 2 + .4, p.h + 1, .1) * .12), dust(p, much=.4)))
    for x in (6.3, 8, 9.7): pipe(s, bend([(x, 8.9, 7), (x, 10, 7), (x, 10, 11), (x, 8.9, 11)], .6, 1), .32, c, 5)
    s.cyl('z', (8, 9), 1.1, 4.4, 6, 'steel', sides=8), s.box((7.5, 9.8, 4.3), (8.5, 10.3, 6.4), 'steel'), s.box((7.2, 7.9, 4), (8.8, 9.4, 4.4), 'steel', {'north': lambda p: bolt(p, p.w / 2, 1.4, .7)})
    return s


def _poly_can() -> Solid:
    """The plastic kind from a home centre: milky, a dark cap, scale marks, its handle moulded in."""
    s = Solid('water_jerrycan_b')
    c = 'plastic:#8ea2a4'

    def side(p):
        p.emboss(p.box(2, 2.4, p.w - 2, p.h - 2, .8), .06, .1)
        for y in np.arange(4.4, p.h - 3, 2.4): p.lift(-p.box(3, y, p.w - 3, y + .6, .1) * .1)
        p.lay('#5d7a72', p.box(-1, p.h * .6, p.w + 1, p.h, .3) * .32), p.lay('#4d6048', step(p.cloud(5, 'green', octaves=3), .6, .8) * .4 * (p.y > p.h * .7))
    end = lambda p: (p.emboss(p.box(2, 2.4, p.w - 2, p.h - 2, .8), .06, .1), p.lay('#5d7a72', p.box(-1, p.h * .6, p.w + 1, p.h, .3) * .32), [p.lay(tone('dark'), p.box(p.w - 4, y, p.w - 2.4, y + .5, .1) * .6) for y in np.arange(5, p.h - 2, 2)])
    s.box((5.2, 0, 4.2), (10.8, 7.8, 11.8), c, {'west': side, 'east': side, 'north': end, 'south': end}, skip=('up', 'down'))
    a, b = [(5.2, 7.8, 4.2), (5.2, 7.8, 11.8), (10.8, 7.8, 11.8), (10.8, 7.8, 4.2)], [(6, 8.7, 5), (6, 8.7, 11), (10, 8.7, 11), (10, 8.7, 5)]
    for i in range(4): s.quad([b[i], a[i], a[(i + 1) % 4], b[(i + 1) % 4]], c)
    s.quad(b, c, dust)
    s.cyl('y', (8, 6.2), 1.25, 8.7, 10, 'plastic:#7c433b', sides=8, on=lambda p: p.lift(p.every(1.2, .5, 'x') * .1), caps=(False, True)), s.cyl('y', (8, 9.8), .7, 8.7, 9.2, 'plastic:#7c433b', sides=6, caps=(False, True))
    s.box((7.4, 8.7, 7.7), (8.6, 10.2, 8.6), c, skip=('down',)), s.box((7.4, 9.5, 8.6), (8.6, 10.2, 11.4), c), s.box((7.4, 8.4, 10.6), (8.6, 9.5, 11.4), c, skip=('up', 'down'))
    return s


# --- Water, and where it went ----------------------------------------------------------------------------------------


@makes('barracks_toilet')
def barracks_toilet(k):
    looks(k, 'barracks_toilet', {'': [_toilet(0), _toilet(1)]})


def oval(y: float, z: float, rx: float, rz: float, x: float = 8, n: int = 10) -> list:
    """A ring round a bowl, blunt behind."""
    return [(x + rx * math.cos(a), y, z + rz * math.sin(a) * (1 if math.sin(a) < 0 else .82)) for a in (2 * math.pi * i / n for i in range(n + 1))]


def _toilet(n: int) -> Solid:
    """A flush toilet. The first with its lid up and something brown in it; the second lost its seat, and its cistern's lid lies across."""
    s = Solid('barracks_toilet' + ('_b' if n else ''), dirt=1.1)
    c = 'china:#b8b6a6'

    def glaze(p, at): p.lay('#7b6a4a', step(p.cloud(9, 'lime', octaves=3), .66, .8) * .25), p.lay(GRIME, step(at[1], 1.6, 0) * .35, .6)
    out = [oval(.0, 9, 2.7, 4.4), oval(1.2, 9, 2.4, 4), oval(3.2, 8.7, 2.3, 3.8), oval(5, 8, 3.1, 4.7), oval(6.7, 7.4, 3.7, 5.2), oval(7.2, 7.4, 3.6, 5.1)]
    skin(s, out, c, glaze, inner=[(8, 1, 9), (8, 2, 9), (8, 5, 8.4), (8, 7.4, 8), (8, 7, 8), (8, 7, 8)])
    rim = [oval(7.2, 7.4, 3.6, 5.1), oval(7.25, 7.3, 2.6, 3.9)]
    skin(s, rim, c)

    def bowl(p, at):
        a = np.arctan2(at[2] - 7, at[0] - 8)
        p.lay('#6a4a2c', np.clip(np.sin(a * 5 + 1) * .5 + .5, 0, 1) ** 3 * step(at[1], 7, 4.4) * .7), p.lay('#4b3a26', step(at[1], 4.4, 3.6) * .6)
    _inside(s, [oval(7.25, 7.3, 2.6, 3.9), oval(5.4, 7.4, 2.2, 3.2), oval(3.7, 7.8, 1.3, 1.7)], c, bowl)
    s.quad([(6.2, 3.9, 5.6), (6.2, 3.9, 9.8), (9.8, 3.9, 9.8), (9.8, 3.9, 5.6)], 'plastic:#3e3a2a', lambda p: p.lift(p.box(2, 2, 4, 3, .4) * .2))
    solid(s, (6.6, 0, 6.4), (9.4, 3, 11.4))
    s.box((5.4, 0, 11.4), (10.6, 6.6, 16), c, {'side': lambda p: weep(p, (p.w - 2,), 3, (3, 8), strength=.4)}, skip=('down',))
    for x in (4.9, 10.6): s.cyl('y', (x + .3, 9.6), .45, 0, .7, 'brass_old', sides=6, caps=(False, True))
    seat = 'plastic:#454844'
    if n == 0:
        skin(s, [oval(7.4, 7.4, 3.75, 5.25), oval(7.95, 7.4, 3.7, 5.2)], seat, inner=(8, 7.6, 7.4)), skin(s, [oval(7.95, 7.4, 3.7, 5.2), oval(8, 7.3, 2.4, 3.7)], seat, lambda p, at: p.lift(step(np.abs(np.hypot((at[0] - 8) / 3, (at[2] - 7.4) / 4.4) - 1), .12, .04) * .06))
        _inside(s, [oval(8, 7.3, 2.4, 3.7), oval(7.3, 7.3, 2.5, 3.8)], seat)
        with s.turned(('x', 9, (8, 7.8, 12))):                          # the lid, up
            o = [[(x, 8 + (12 - z) * 1.06, zz) for x, _, z in oval(0, 7.2, 3.6, 5)] for zz in (11.5, 11.9)]
            skin(s, o, seat, inner=(8, 12, 11.7))
            for f, zz in ((o[0], -1), (o[1], 1)):
                across = ((2, 3), (1, 4), (0, 5), (9, 6), (8, 7))
                for (a, b), (c_, d) in zip(across, across[1:]): skin(s, [[f[a], f[b]], [f[c_], f[d]]], seat, inner=(8, 12, 11.7))
        for x in (6, 9.4): s.box((x, 7.2, 11.2), (x + .7, 8.2, 12), seat)
    else:
        for x in (6, 9.4): s.box((x, 7.2, 11), (x + .7, 7.7, 11.8), 'chrome', skip=('down',))

    def tank(p):
        weep(p, (p.w * .3, p.w * .72), 5, (6, 12), (1, 2.2), '#7a5b38', .45), p.emboss(p.box(2, 2, p.w - 2, p.h - 2, .8), .03, .05)
        if n: p.lift(-p.crack(p.w * .7, 0, 20, 110, 3, width=.8, wander=.3) * .3)
    s.box((3.4, 8, 12.4), (12.6, 14, 15.8), c, {'north': tank, 'up': lambda p: p.fill('#26282a')})
    if n == 0: s.box((3, 14, 12), (13, 15, 16), c, {'up': dust})
    else:
        with s.turned(('y', 14, (8, 0, 14)), ('z', -3, (8, 14, 14))): s.box((3.6, 14.1, 12.2), (13.6, 15, 16), c, {'up': dust})
    s.box((4, 12.4, 12), (4.6, 13, 12.4), 'chrome'), s.box((4.1, 12.5, 11.7), (6.2, 12.9, 12), 'chrome')
    s.tube(bend([(12.6, 9.4, 14.6), (13.4, 9.4, 14.6), (13.4, 3, 14.6), (13.4, 3, 16)], .8, 1), .25, 'chrome', sides=5, ends=False), s.cyl('z', (13.4, 3), .7, 15.5, 16, 'chrome', sides=6, caps=(True, False)), s.box((13, 5.4, 13.6), (13.8, 6.2, 14.4), 'brass_old')
    if n == 0:
        s.cyl('y', (12.4, 4), .95, 0, 1.7, 'paper', sides=8, on=lambda p: p.lay(GRIME, step(p.y, p.h * .5, p.h) * .4), cap=lambda p: p.lay('#5a4f3c', p.disc(p.w / 2, p.h / 2, .8)))
        skin(s, [[(12.9, .05, 3.2), (13.9, .05, 4)], [(11.4, .5, .6), (12.8, .2, .4)], [(11.8, .05, -1.4), (13.2, .05, -1.2)]], 'paper')
    return s


def _inside(s: Solid, rings, mat: str, on=None) -> None:
    """The inner side of a bowl: it looks at its own middle."""
    for a, b in zip(rings, rings[1:]):
        m = np.mean([*a[:-1], *b[:-1]], 0)
        for i in range(len(a) - 1):
            q = np.array([a[i], b[i], b[i + 1], a[i + 1]])
            skin(s, [[q[0], q[3]], [q[1], q[2]]], mat, on, inner=tuple(q.mean(0) * 2 - m))


@makes('barracks_washbasin')
def barracks_washbasin(k):
    """An enamelled trough on brackets, two taps to a man's width. It goes on along the wall as far as there are men."""
    s = Solid('barracks_washbasin', along='x', ground=False)
    c = 'stove_enamel:#b0b1a5'

    def chips(p, *at):                                                  # knocked off: black iron, a brown rim round it
        d = np.min([np.hypot((p.x - x) * .7, p.y - y) / r for x, y, r in at], 0) + (p.cloud(3, 'chip', octaves=2) - .5) * .9
        p.lay(OLD_RUST, step(d, 1.5, .9) * .5, .6), p.lay('#2e302f', step(d, .85, .7) * .9)
    run(s, (0, 8.2, 2.3), (16, 12.6, 3.1), c, {'north': lambda p: (chips(p, (21, 7.4, 1.2)), weep(p, (22,), 7, (3, 6), strength=.4), p.lift(-p.box(-9, p.h - 1.6, p.w + 9, p.h, 1) * .08))}, end=0)
    run(s, (0, 8.2, 14), (16, 12.6, 14.6), c, skip=('up',), end=0), run(s, (0, 8.2, 3.1), (16, 9, 14), c, {'up': lambda p: (p.lay('#6d4a2c', p.disc(16, 13, 6, 5) * .4), p.lay(RUST, p.disc(16, 13, 3, 2) * .5, .5), p.lay('#15181a', p.disc(16, 13, 1.7, .4)), p.lay(OLD, step(p.cloud(10, 'silt', octaves=3), .5, .8) * .35), None)}, end=0)
    for side, x in (('west', 0), ('east', 14.9)):
        with s.only(**{side: False}): s.box((x, 9, 3.1), (x + 1.1, 12.6, 14), c, {'side': lambda p: chips(p, (6, 7, 1.1))}, skip=('down', 'north', 'south'))
    run(s, (0, 12.6, 2), (16, 13.1, 3.4), c, {'up': lambda p: p.lift(-p.box(-9, 0, p.w + 9, .7, .3) * .03)}, end=0)          # rolled rim
    for side, x in (('west', 0), ('east', 14.6)):
        with s.only(**{side: False}): s.box((x, 12.6, 3.4), (x + 1.4, 13.1, 14), c, skip=('north', 'south'))
    run(s, (0, 12.6, 14), (16, 16, 15.9), c, {'north': lambda p: ([weep(p, (x,), 3.4, (4, 7), (1, 2.4), '#7d5a36', .6) for x in (8, 24)], seam(p, 0, 5.8, p.w, 5.8, .8, .1)), 'up': dust, 'south': None}, end=0)
    s.quad([(15, 12.5, 13.94), (15, 9, 13.94), (1, 9, 13.94), (1, 12.5, 13.94)], c, lambda p: [weep(p, (x,), 0, (4, 7), (1.4, 3), '#7a5230', .7) for x in (8, 22)])
    for x, gone in ((4, False), (12, True)):
        s.cyl('z', (x, 14.6), .75, 13.4, 14, 'brass_old', sides=6, caps=(True, False))
        s.tube(bend([(x, 14.6, 13.6), (x, 14.6, 10.4), (x, 12.9, 10.2)], .9, 2), .4, 'chrome', sides=6, ends=False), s.cyl('y', (x, 10.2), .52, 12.5, 13.1, 'brass_old', sides=6)
        s.cyl('y', (x, 12.2), .3, 14.8, 15.5, 'brass_old', sides=6, caps=(False, True))
        if not gone: s.box((x - 1, 15.4, 11.85), (x + 1, 15.8, 12.55), 'brass_old'), s.box((x - .25, 15.3, 11.2), (x + .25, 15.7, 13.2), 'brass_old')
    with s.only(every=('x', 2, 0)):                                     # a cake of soap in its net, tied to the tap
        s.tube([(4, 12.9, 10.2), (4.1, 11.9, 9.9)], .12, 'plastic:#9a5a38', sides=3)
        with s.turned(('y', 25, (4.1, 0, 9.9))): s.box((3.3, 10.4, 9.3), (4.9, 11.9, 10.5), 'plastic:#a99755', {'side': lambda p: p.lay('#8f4f33', np.maximum(step((p.x + p.y) % 2, .7, .5), step((p.x - p.y) % 2, .7, .5)) * .7)})
    with s.only(every=('x', 2, 1)): mug(s, 13.2, 13.1, 2.7, '#7d8d92', 50, r=.65, h=1.5), s.tube([(13.1, 13.4, 2.6), (13.6, 15.8, 2.2)], .13, 'plastic:#84463c', sides=4)
    # waste: a trap, and into the wall
    s.cyl('y', (8, 9.5), .9, 7.2, 8.2, 'brass_old', sides=6, caps=(True, False))
    s.tube(bend([(8, 7.4, 9.5), (8, 3.6, 9.5), (8, 3.6, 12.2), (8, 5.8, 12.2), (8, 5.8, 15.9)], 1.2, 2), .6, 'chrome', sides=6, ends=False), s.cyl('z', (8, 5.8), 1.2, 15.4, 15.9, 'chrome', sides=8, caps=(True, False))

    def bracket(x):
        s.box((x, 7.5, 3), (x + .7, 8.2, 15.9), 'coat:#6b7164', skip=('up',)), s.box((x, 2.2, 15.2), (x + .7, 7.5, 15.9), 'coat:#6b7164', skip=('up', 'south'))
        s.quad([(x + .35, 7.5, 4), (x + .35, 6.7, 4), (x + .35, 2.6, 15.2), (x + .35, 3.4, 15.2)], 'coat:#6b7164', both=True)
    with s.only(west=False): bracket(1.6)
    with s.only(east=False): bracket(13.7)
    with s.only(west=True, every=('x', 2)): bracket(.1)
    k.prop('barracks_washbasin', s)


# --- Lockers and cabinets ---------------------------------------------------------------------------------------------


def cavity(s: Solid, x0, x1, y0, y1, z0, z1, mat: str, back=None, deep: float = .13, floor=None) -> None:
    """The inside of a box one looks into from the north: five faces, darker as they go back."""
    side = lambda way: lambda p: p.lift(-(deep * .5 + deep * step(p.x / p.w if way else 1 - p.x / p.w, .1, 1)))

    def rear(p):
        p.lift(-deep * 1.4 + step(p.y, p.h * .7, p.h) * .03)
        if back: back(p)

    def low(p):
        p.lift(-deep * .4 - deep * step(p.y, 0, p.h * .9) * -.2)
        dust(p, much=.35)
        if floor: floor(p)
    s.quad([(x1, y1, z1), (x1, y0, z1), (x0, y0, z1), (x0, y1, z1)], mat, rear)
    s.quad([(x0, y1, z1), (x0, y0, z1), (x0, y0, z0), (x0, y1, z0)], mat, side(0)), s.quad([(x1, y1, z0), (x1, y0, z0), (x1, y0, z1), (x1, y1, z1)], mat, side(1))
    s.quad([(x0, y0, z0), (x0, y0, z1), (x1, y0, z1), (x1, y0, z0)], mat, low), s.quad([(x0, y1, z1), (x0, y1, z0), (x1, y1, z0), (x1, y1, z1)], mat, lambda p: p.lift(-deep * 1.3))


def boot(s: Solid, x: float, y: float, z: float, turn: float = 0, tip: float = 0) -> None:
    """A laced boot, its shaft fallen in."""
    with s.turned(*([('z', tip, (0, 0, 0))] if tip else []), ('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-.9, 0, -2.4), (.9, .5, 1.7), 'rubber', skip=('down',)), s.box((-.85, .5, -2.3), (.85, 1.6, 1.6), 'vinyl:#3a352e', {'up': lambda p: [p.lay('#6d675a', p.box(1, y_, p.w - 1, y_ + .5, .1) * .7) for y_ in (1.6, 2.8)]})
        s.box((-.8, 1.6, -.5), (.8, 4.2, 1.5), 'vinyl:#3a352e', {'north': lambda p: [p.lay('#6d675a', p.box(.8, y_, p.w - .8, y_ + .5, .1) * .7) for y_ in (.8, 2, 3.2)], 'up': lambda p: p.lay('#17181a', p.box(.6, .6, p.w - .6, p.h - .6, .2) * .9)}, skip=('down',))


def padlock(s: Solid, x: float, y: float, z: float, turn: float = 8) -> None:
    with s.turned(('z', turn, (x, y, z))):
        s.box((x - .6, y - 1.5, z - .35), (x + .6, y - .4, z + .15), 'brass_old', {'north': lambda p: p.lay('#1d1d1a', p.disc(p.w / 2, p.h * .55, .5))})
        s.tube([(x - .35, y - .5, z - .1), (x - .35, y + .2, z - .1), (x + .35, y + .2, z - .1), (x + .35, y - .5, z - .1)], .13, 'chrome', sides=4)


@makes('tall_locker_bottom', 'tall_locker_top')
def tall_locker(k):
    """One locker over two blocks, cut in two. Which of its three doors it has goes by where it stands, so that both halves
    agree: shut and padlocked; ajar, his things still in it; or a door from another row, kicked in."""
    name, c, d = 'tall_locker', ARMY, .7
    s = Solid(name, along='x')

    def flank(p):
        seam(p, 3, 2, 3, p.h - 2, .6, .08), dent(p, 18, 40, 6, .06), weep(p, (6, 22), p.h - 14, (5, 11), strength=.35)
        p.lay(DUST, step(p.y, p.h * .7, p.h) * .16, .6)
    rear = lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .7, .1), seam(p, 2, p.h / 2, p.w - 2, p.h / 2), weep(p, (7, 19), 3, (10, 26), strength=.3), p.lift(-.03))
    s.box((1.6, 0, 2.6), (14.4, 1.4, 15.6), 'plastic:#2f3230', skip=('up', 'down'))
    s.box((1, 1.4, 1.7), (15, 32, 16), c, {'side': flank, 'south': rear, 'up': lambda p: (dust(p, (5, 8, 17, 20), much=.5), p.lift(-p.box(1, 1, p.w - 1, 1.6, .1) * .08))}, skip=('north', 'down'), hollow=True)
    with s.only(west=True): s.box((0, 1.4, 1.9), (1, 31.9, 16), c, skip=('west', 'east', 'down'), hollow=True)       # in a row no gap between
    with s.only(east=True): s.box((15, 1.4, 1.9), (16, 31.9, 16), c, skip=('west', 'east', 'down'), hollow=True)
    edge = lambda p: (p.lift(-p.box(.9, .9, p.w - .9, p.h - 1.4, .3) * .2), weep(p, (2, p.w - 2), p.h - 4, (2, 4)))

    def door(number: str, kind: int):
        def fn(p):
            for y0 in (4, 45.5): vent(p, 6.4, y0, p.w - 6.4, y0 + 7.2, 2.4, depth=.26)
            p.emboss(p.box(2.2, 2.2, p.w - 2.2, p.h - 2.2, .4), .035, .05)
            p.lay(tone('#a29d88'), p.box(8, 13, 17, 20, .02) * .95, .55), p.lift(-p.box(8, 20, 17, 20.6, .1) * .14), p.lift(p.box(8, 13, 17, 13.6, .1) * .06)
            digits(p, number, 12.5, 14, '#33352f', 0)
            if kind == 0:                                               # a sticker: two-tone, a peak and a sun
                patch(p, 14.4, 24.4, 21.4, 30, '#76837f', .05, .55), p.lay('#a5583f', p.disc(19, 26.6, 1.1, .3) * .9), p.lay('#39483f', p.draw(lambda d_, at: d_.polygon([at(14.6, 29.8), at(17, 25.8), at(18.6, 28.2), at(19.6, 27.2), at(21.2, 29.8)], fill=255)) * .9)
                dent(p, 6, 41, 5, .07), scratch(p, 8, 33, 12, 38), weep(p, (4, 21), 53, (3, 6), strength=.5)
            if kind == 1: dent(p, 15, 36, 4, .06), weep(p, (12,), 9, (3, 8), strength=.4)
            if kind == 2:
                dent(p, 12, 47, 9, .13), dent(p, 9, 43.4, 5, .1), dent(p, 17, 34, 4, .08)
                p.lay('#a8a596', p.box(6, 23, 11, 29, .01) * step(p.cloud(3, 'torn', octaves=2) + step(p.y, 27, 23) * .3, .5, .56) * .8, .6)      # what is left of a notice
                p.lay('#1b1c1b', p.box(2.4, 28.4, 4.6, 34, .2)), p.lift(p.box(4.6, 28, 5.1, 34.4, .1) * .1)
        return fn
    inner = lambda p: (p.emboss(p.box(3, 3, p.w - 3, p.h - 3, .4), .05, .07), vent(p, 7, 4, p.w - 6, 11, 2.4, depth=.2), patch(p, 8, 20, 14.6, 28.6, '#a8a18a', .05, .6), p.lay('#5a6a60', p.box(8.8, 20.8, 13.8, 25, .2) * .8), p.lay('#a07a62', p.disc(11.4, 23.4, 1.2, .3) * .8), patch(p, 12, 30, 17, 34, '#8f9ba0', .05, .6))

    def leaf(number, kind, gone=False):
        s.box((1.7, 2.4, 1), (14.3, 31, 1.6), ('coat:#6d7672' if kind == 2 else c), {'north': door(number, kind), 'south': inner if kind == 1 else None}, skip=() if kind else ('south',))
        if gone: return
        s.box((2.5, 14.6, .7), (4.1, 18.4, 1), 'steel', skip=('south',)), s.box((2.8, 15.6, .1), (3.5, 17.8, .7), 'chrome', skip=('south',))
    for i in range(3):
        with s.only(every=('x', 3, i)):
            if i != 1: s.box((1, 1.4, 1.7), (15, 32, 16), c, {'north': edge}, only=('north',), hollow=True), solid(s, (1.2, 1.4, 2), (14.8, 31.8, 15.8))
            hinge = [] if i == 2 else (5, 16.2, 27.6)
            for y in hinge: s.cyl('y', (14.45, 1.15), .42, y, y + 1.9, 'steel', sides=6)
            if i == 0: leaf('17', 0), padlock(s, 3.2, 15.3, .3, 6)
            elif i == 2:                                                # hangs from one hinge
                s.cyl('y', (14.45, 1.15), .42, 27.6, 29.5, 'steel', sides=6)
                with s.turned(('z', 1.6, (14.3, 30, 0)), ('y', -5, (14.3, 0, 1.4)), move=(0, .35, 0)): leaf('04', 2, True)
            else:
                s.box((1, 1.4, 1.7), (15, 32, 16), c, {'north': lambda p: (edge(p), hole(p, 2, 2, p.w - 2, p.h - 2.4))}, only=('north',), hollow=True)
                with s.turned(('y', -34, (14.4, 0, 1.3))): leaf('22', 1)
                _his_things(s, c)
    k._bake(s)
    k._png(f'textures/block/{name}.png', s)
    cells = s.models(f'{k.ns}:block/{name}', (1, 2, 1))
    from ..containers import display
    for y, id in enumerate(('tall_locker_bottom', 'tall_locker_top')):
        k.json(f'models/block/{id}.json', cells[0, y, 0])
        k.state(id, {'': id})
        k.json(f'models/item/{id}.json', {'parent': f'{k.ns}:block/{id}', 'display': display({'elements': [{'from': [1, 0, 0], 'to': [15, 16, 16]}]})})
    k.show(name, *[(f'tall_locker_{("bottom", "top")[y]}[facing=north]', x, y, 0) for x in range(5) for y in (0, 1)])
    k.show(f'{name} apart', *[(f'tall_locker_{("bottom", "top")[y]}[facing=north]', x, y, 0) for x in (0, 2, 4) for y in (0, 1)])


def _his_things(s: Solid, c: str) -> None:
    """What hangs and lies in the open locker: seen in two parts, above and below the shelf."""
    for y0, y1, z1 in ((2.6, 15.99, 15), (16.01, 24.4, 15), (25, 31, 15)):
        q = lambda *a: s.quad(*a)
        shade = lambda p: p.lift(-.17)
        q([(14, y1, z1), (14, y0, z1), (2, y0, z1), (2, y1, z1)], c, shade)
        q([(2, y1, z1), (2, y0, z1), (2, y0, 1.7), (2, y1, 1.7)], c, lambda p: p.lift(-.06 - .13 * step(p.x, p.w, 0))), q([(14, y1, 1.7), (14, y0, 1.7), (14, y0, z1), (14, y1, z1)], c, lambda p: p.lift(-.06 - .13 * step(p.x, 0, p.w)))
    s.quad([(2, 2.6, 1.7), (2, 2.6, 15), (14, 2.6, 15), (14, 2.6, 1.7)], c, lambda p: (p.lift(-.1), dust(p, much=.4)))
    s.quad([(2, 31, 15), (2, 31, 1.7), (14, 31, 1.7), (14, 31, 15)], c, lambda p: p.lift(-.18))
    s.quad([(2, 25, 2.2), (2, 25, 15), (14, 25, 15), (14, 25, 2.2)], c, lambda p: (p.lift(-.06), dust(p, much=.4))), s.quad([(2, 24.4, 15), (2, 24.4, 2.2), (14, 24.4, 2.2), (14, 24.4, 15)], c, lambda p: p.lift(-.2))
    s.quad([(14, 25, 2.2), (14, 24.4, 2.2), (2, 24.4, 2.2), (2, 25, 2.2)], c)
    s.cyl('x', (23.4, 8), .3, 2, 14, 'zinc', sides=5, caps=(False, False))
    # a greatcoat on the rail, cut at the joint of the blocks; a towel; boots; a tin box and a cap above
    rows = [(22.6, 1.4, 1.2), (21.4, 3.6, 1.5), (16, 4.2, 2.05), (11, 4.2, 2.1), (6.4, 4.4, 2.3)]
    ring_ = lambda y, w, t: [(6.4 - t, y, 8 - w), (6.4 - t * .5, y + .1 * (y != 16), 8 - w - .5), (6.4 + t * .4, y, 8 - w - .1), (6.4 + t, y - .1 * (y != 16), 8 - w * .3), (6.4 + t * .8, y, 8 + w * .5)]
    skin(s, [ring_(*r) for r in rows], 'wool', inner=(6.4, 14, 9))
    s.tube([(6.4, 24, 8), (6.4, 22.4, 8)], .15, 'chrome', sides=3)
    skin(s, [[(9.4, 23.8, 3.6), (12.6, 23.8, 3.4)], [(9.2, 23.6, 3), (12.8, 23.5, 2.8)], [(9.3, 17.4, 2.9), (12.5, 16.8, 2.8)]], 'linen', both=True, inner=(11, 20, 9))
    boot(s, 4.4, 2.6, 5.4, 12), boot(s, 9.2, 2.6, 5.6, -8, 0)
    s.box((3.4, 25, 4), (8.6, 27.4, 9), 'enamel:#7b7f6c', {'up': dust, 'north': lambda p: (seam(p, 0, 1.6, p.w, 1.6), panel(p, p.w / 2 - 1, 1, p.w / 2 + 1, 2.6, 'silver', .1))}, skip=('down', 'south'))
    s.cyl('y', (11.2, 6.4), 1.9, 25, 26.8, 'duck', sides=8, r2=1.7, caps=(False, True)), s.box((9.6, 25, 3.6), (12.8, 25.3, 5), 'duck', skip=('down',))


@makes('steel_wardrobe')
def steel_wardrobe(k):
    looks(k, 'steel_wardrobe', {'': [_wardrobe(0), _wardrobe(1), _wardrobe(2)]})


def _wardrobe(n: int) -> Solid:
    """A low double cupboard on legs: shut and labelled; one door open on folded blankets; one door gone, a drawer pulled."""
    s = Solid('steel_wardrobe' + ('', '_b', '_c')[n], along='x')
    c = 'coat:#7c8276'
    for x in (.5, 14.1):
        for z in (2.4, 14): s.box((x, 0, z), (x + 1.4, 1.6, z + 1.4), 'steel', skip=('up', 'down'))
    side = lambda p: (p.emboss(p.box(3, 3, p.w - 3, p.h - 3, .5), .04, .06), dent(p, 20, 13, 5, .07), weep(p, (4, 24), p.h - 9, (4, 8), strength=.4))
    gap = {0: None, 1: (2, 2.2, 15, 27), 2: (17, 2.2, 30, 16.6)}[n]

    def face(p):
        p.lift(-p.box(1.4, 1.6, p.w - 1.4, p.h - 1.2, .3) * .2)
        if gap: hole(p, *gap)
    s.box((0, 1.4, 1.8), (16, 15.2, 16), c, {'west': side, 'east': side, 'north': face, 'south': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .7, .1), weep(p, (9, 21), 2, (6, 14), strength=.3))}, skip=('up', 'down'), hollow=True)
    s.box((0, 15.2, 1.2), (16, 16, 16), c, {'up': lambda p: dust(p, *(((4, 6, 15, 17),) if n == 0 else ((17, 9, 27, 20), (5, 18, 12, 25))), much=.55)})
    solid(s, (.4, 1.4, 2.4), (15.6, 15.2, 15.8)) if not gap else None

    def leaf(x0, x1, y0=2, hinge=1, mark=0):
        def fn(p):
            vent(p, p.w * .28, 2.6, p.w * .72, 6.6, 2, depth=.24), p.emboss(p.box(1.8, 1.8, p.w - 1.8, p.h - 1.8, .4), .04, .05)
            if mark == 1: patch(p, 4, 9.4, 11.4, 12, '#aaa48c', .08, .6), p.lay(tone('dark'), p.box(5, 10.4, 9.6, 11, .1) * .7)
            if mark == 2: dent(p, 7, 17, 5, .1), scratch(p, 4, 12, 9, 15), label(p, 3.6, 9, 9, 14.4, '#a89a6e', 'dark', 3)
            weep(p, (3, p.w - 3), p.h - 6, (3, 5), strength=.45)
        s.box((x0, y0, 1.1), (x1, 14.9, 1.8), c, {'north': fn, 'south': lambda p: p.emboss(p.box(2.4, 2.4, p.w - 2.4, p.h - 2.4, .4), .05, .07)})
        x = x1 if hinge > 0 else x0
        for y in (y0 + 1, 12.4): s.cyl('y', (x, 1.2), .32, y, y + 1.3, 'steel', sides=5)
    handle = lambda x: (s.box((x, 7.4, .5), (x + .7, 10.6, .9), 'chrome'), s.box((x + .1, 7.6, .9), (x + .6, 8.1, 1.1), 'chrome', skip=('north', 'south')), s.box((x + .1, 9.9, .9), (x + .6, 10.4, 1.1), 'chrome', skip=('north', 'south')))
    if n == 0:
        leaf(.6, 7.85, hinge=-1, mark=2), leaf(8.15, 15.4, mark=1), handle(6.6), handle(8.7), s.box((6.5, 5.6, .8), (9.5, 6.2, 1.1), 'steel'), padlock(s, 8, 5.8, .8, -9)
    elif n == 1:                                                        # seen from its front the open one is on the right
        leaf(.6, 7.85, hinge=-1, mark=1), handle(6.6)
        with s.turned(('y', -52, (15.5, 0, 1.2))): leaf(8.15, 15.4, mark=2), handle(8.7)
        cavity(s, 8.5, 15, 1.7, 8.2, 1.8, 15, c), cavity(s, 8.5, 15, 8.8, 14.1, 1.8, 15, c)
        s.quad([(15, 8.8, 1.9), (15, 8.2, 1.9), (8.5, 8.2, 1.9), (8.5, 8.8, 1.9)], c)
        for y, m, h, a in ((1.7, 'wool', 1.5, 2), (3.2, 'wool_grey', 1.4, -3), (4.6, 'wool', 1.3, 1), (8.8, 'linen', 1, -2), (9.8, 'linen', 1, 3)):
            with s.turned(('y', a, (11.8, 0, 7))): s.box((9.2, y, 2.6), (14.4, y + h, 11), m, {'north': lambda p: (p.lift(-p.box(-1, p.h / 2 - .4, p.w + 1, p.h / 2 + .4, .2) * .15), p.lift(-p.box(-1, p.h - .7, p.w + 1, p.h, .2) * .13))}, skip=('down', 'south'), loose=True)
        with s.turned(('z', -13, (14, 6, 3))): s.box((12.6, 5.9, 2.2), (14.6, 7.7, 5), 'card', {'north': lambda p: label(p, 1, .6, p.w - 1, p.h - .6, 'white', 'dark', 1)}, loose=True)
    else:
        leaf(8.15, 15.4, y0=6.4, mark=2), handle(8.7)
        cavity(s, 1, 7.5, 6.9, 14.1, 1.8, 15, c, back=lambda p: (weep(p, (5,), 0, (6, 11), strength=.5), p.lay(tone('#8c8d80'), p.box(3, 5, 8, 11, .1) * .25)))
        s.cyl('x', (13.2, 7), .28, 1, 7.5, 'zinc', sides=5, caps=(False, False))
        for x, a in ((3, 14), (4.6, -9)):                               # wire hangers
            with s.turned(('y', a, (0, 0, 0)), move=(x, 13.2, 7)): loop(s, [(0, -.6, 0), (0, -1.9, 2.8), (0, -1.9, -2.8)], .13, 'zinc', 3), s.tube([(0, -.6, 0), (0, .5, 0)], .13, 'zinc', sides=3)
        s.tube([(1.6, 7.1, 2), (3.4, 7.6, -.4), (3.3, 5.4, -.6)], .3, 'cloth:#8b7a52', sides=4)             # a strap left hanging out
        for x0, x1, out in ((.6, 7.85, 0), (8.15, 15.4, 3.4)):          # two drawers below
            s.box((x0, 2.2, 1.1 - out), (x1, 6.1, 1.8 - out), c, {'north': lambda p: (p.emboss(p.box(1.6, 1.4, p.w - 1.6, p.h - 1.4, .4), .04, .05), patch(p, 5, 1.8, 10, 3.6, '#aaa48c', .05, .6))})
            s.box(((x0 + x1) / 2 - 1.2, 3, .6 - out), ((x0 + x1) / 2 + 1.2, 3.5, 1.1 - out), 'chrome')
        for x in (8.5, 14.7): s.box((x, 2.5, -1.6), (x + .35, 5, 1.8), c, skip=('north', 'south'))
        s.quad([(8.8, 2.8, -1.6), (8.8, 2.8, 1.8), (14.7, 2.8, 1.8), (14.7, 2.8, -1.6)], c, lambda p: (p.lift(-.1), dust(p)))
        bag(s, 9.2, 13.4, 2.8, 4.8, -1.4, 1.2, 'linen', turn=6)
    return s


@makes('crew_locker')
def crew_locker(k):
    looks(k, 'crew_locker', {'': [_crew(0), _crew(1)]})


def _crew(n: int) -> Solid:
    """Four small doors for a dock shift, blue once, eaten by salt from the foot up; each with its number and its key on a band."""
    s = Solid('crew_locker' + ('_b' if n else ''))
    c, lamp = PORT, 'coat:#66777d'
    xs, ys = ((1.5, 7.7), (8.3, 14.5)), ((1.9, 8.3), (8.9, 15.3))
    open_ = {0: (0, 0), 1: (1, 1)}[n]                                   # which door is off: column from the west, row from the floor
    (hx0, hx1), (hy0, hy1) = xs[open_[0]], ys[open_[1]]
    salt = lambda p: p.lay(OLD_RUST, step(p.y + p.cloud(7, 'salt', octaves=4) * 9, p.h - 3, p.h + 3) * .85, .3 + .5 * p.cloud(4, 'st', octaves=2))

    def face(p):
        p.lift(-p.box(.8, .8, p.w - .8, p.h - .8, .3) * .12), salt(p)
        hole(p, (15 - hx1) * 2 + .5, (16 - hy1) * 2 + .5, (15 - hx0) * 2 - .5, (16 - hy0) * 2 - .5)
    side = lambda p: (dent(p, 9, 12, 5, .08), p.emboss(p.box(3, 3, p.w - 3, p.h - 3, .5), .035, .05), salt(p))
    for x in (1.4, 12.8):
        for z in (3.2, 13.8): s.box((x, 0, z), (x + 1.8, 1.2, z + 1.6), 'rust', skip=('up', 'down'))
    s.box((1, 1.2, 2.6), (15, 16, 16), c, {'north': face, 'west': side, 'east': side, 'south': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .7, .1), salt(p)), 'up': lambda p: (dust(p, (14, 6, 24, 16), much=.55), p.lay(OLD_RUST, p.patches(.1, 12, 'top', edge=.2) * .6))}, skip=('down',), hollow=True)
    cavity(s, hx0 + .25, hx1 - .25, hy0 + .25, hy1 - .25, 2.6, 14.6, c)

    def leaf(i, j, bent=0.):
        (x0, x1), (y0, y1), no = xs[i], ys[j], ('31', '32', '29', '30')[i + 2 * j]

        def fn(p):
            vent(p, 3, 1.8, p.w - 3, 5.2, 1.7, depth=.24), digits(p, no, 7.6, 6, '#b8b5a2', .1), p.emboss(p.box(1.2, 1.2, p.w - 1.2, p.h - 1.2, .3), .035, .05)
            if j == 0: p.lay(OLD_RUST, step(p.y + p.cloud(5, 'salt', octaves=3) * 6, p.h - .5, p.h + 3) * .8, .5)
            if (i, j) == (1, 0): dent(p, 6, 9, 4, .1)
            if (i, j) == (0, 1): patch(p, 1.6, 9, 5.4, 11.6, '#a08b4c', .1, .55)
        with s.turned(*([('y', bent, (x0 + .1, 0, 2.4))] if bent else [('y', 0, (0, 0, 0))])):
            s.box((x0, y0, 1.9), (x1, y1, 2.6), c if (i + j + n) % 3 else lamp, {'north': fn, 'south': lambda p: p.lift(-.05)})
            s.cyl('z', (x1 - 1, y0 + 1.9), .55, 1.5, 1.9, 'chrome', sides=6, caps=(True, False), cap=lambda p: p.lift(-p.box(p.w / 2 - .3, .5, p.w / 2 + .3, p.h - .5, .1) * .3))
            if (i + j) % 2 == 0: s.quad([(x1 - .6, y0 + 1.8, 1.4), (x1 - .4, y0 - .4, 1.5), (x1 - 1.5, y0 - .5, 1.6), (x1 - 1.3, y0 + 1.7, 1.4)], 'plastic:#96553c', both=True)
            for y in (y0 + .6, y1 - 1.5): s.box((x0 - .2, y, 1.7), (x0 + .3, y + .9, 2.2), 'steel')
    for i in (0, 1):
        for j in (0, 1):
            if (i, j) != open_: leaf(i, j)
    if n == 0:
        leaf(0, 0, 63)
        bag(s, 2.4, 6.8, 2.2, 5, 5, 9.6, 'cloth:#a8623c', turn=80)      # a life vest pushed in
        s.box((3, 2.4, 4), (4, 4.6, 4.8), 'cloth:#a5a18c', skip=('down',)), boot(s, 6.2, 2.15, 6, 6)
    else:
        with s.turned(('z', 83, (0, 0, 0)), ('y', 24, (0, 0, 0)), move=(9.4, 16.45, 8)): s.box((-.3, -3, -3), (.3, 3.4, 3.2), lamp, {'west': lambda p: (vent(p, 3, 1.8, p.w - 3, 5.2, 1.7, depth=.2), dust(p))}, loose=True)        # its door lies on top
        mug(s, 12.6, 9.15, 5.4, '#8a5c46', 40)
        s.cyl('y', (10.6, 8.4), 1.6, 9.15, 10.6, 'cloth:#8a7a55', sides=8, on=lambda p: p.lift(p.every(1.4, .6, 'y') * -.12), cap=lambda p: [p.lift(-(p.disc(p.w / 2, p.h / 2, r) - p.disc(p.w / 2, p.h / 2, r - .5)) * .18) for r in (2.6, 1.5)])       # a coil of line
        s.tube([(12, 9.4, 8), (12.4, 9.4, 4), (11.4, 8.9, 1.9), (11.3, 6.2, 1.5)], .25, 'cloth:#8a7a55', sides=4)
    return s


@makes('customs_file_cabinet')
def customs_file_cabinet(k):
    looks(k, 'customs_file_cabinet', {'': [_files(0), _files(1), _files(2)]})


def _files(n: int) -> Solid:
    """Three deep drawers of declarations: one left out with its folders; all shut, a heap of papers on it; the bottom one gone."""
    s = Solid('customs_file_cabinet' + ('', '_b', '_c')[n])
    c = ('coat:#8b8e85', 'coat:#8b8e85', 'coat:#7f8a86')[n]
    ys, out = ((1.3, 5.7), (6, 10.4), (10.7, 15.1)), {0: 1, 1: None, 2: 0}[n]

    def face(p):
        p.lift(-p.box(1, 1, p.w - 1, p.h - 1, .3) * .22)
        if out is not None: hole(p, 1.6, (16 - ys[out][1]) * 2 + .6, p.w - 1.6, (16 - ys[out][0]) * 2 - .6)
    side = lambda p: (dent(p, 17, 19, 6, .07), scratch(p, 5, 9, 12, 7), weep(p, (5, 22), p.h - 10, (5, 9), strength=.4), p.lay(DUST, step(p.y, p.h * .65, p.h) * .18, .6))
    s.box((1.5, 0, 2.6), (14.5, .9, 15.6), 'plastic:#33363a', skip=('up', 'down'))
    s.box((1, .9, 1.9), (15, 16, 16), c, {'north': face, 'west': side, 'east': side, 'south': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .7, .1), weep(p, (12,), 2, (8, 14), strength=.3)), 'up': lambda p: dust(p, *(((4, 5, 18, 22),) if n == 1 else ((9, 9, 21, 20),)), much=.55)}, skip=('down',), hollow=True)

    def drawer(i, z=0., tilt=0.):
        y0, y1 = ys[i]

        def fn(p):
            p.emboss(p.box(1.2, 1.2, p.w - 1.2, p.h - 1.2, .4), .045, .06)
            panel(p, 9, 1.8, 16, 4.4, '#8c8f8c', .1), patch(p, 9.8, 2.3, 15.2, 3.9, '#b7b098', .05, .6), p.lay(tone('dark'), p.box(10.6, 2.9, 13.6 + i % 2, 3.4, .1) * .7)
            if (n, i) == (1, 2): dent(p, 19, 6, 4, .1), scratch(p, 17, 1.6, 21, 3, '#9ba09a')
            if (n, i) == (2, 1): label(p, 3, 2, 7.4, 6.6, '#a99b6b', 'dark', 2)
            if i == 0: weep(p, (3, 21), p.h - 3, (2, 3))
        with s.turned(('z', tilt, (14, y0, 0)), move=(0, 0, -z)):
            s.box((1.6, y0, 1.1), (14.4, y1, 1.9), c, {'north': fn}, skip=() if z else ('south',))
            s.box((5.9, y0 + .8, .4), (10.1, y0 + 1.5, .8), 'chrome', skip=('south',))
            for x in (5.9, 9.5): s.box((x, y0 + .8, .8), (x + .6, y0 + 1.5, 1.1), 'chrome', skip=('north', 'south'))
            s.cyl('z', (13.2, y1 - 1), .4, .8, 1.1, 'brass_old', sides=6, caps=(True, False))
            if z:                                                       # the box behind its front, hanging files in it
                for x in (2.2, 13.4): s.box((x, y0 + .3, 1.9), (x + .4, y1 - 1, 1.9 + z), c, skip=('north', 'south'))
                s.quad([(2.6, y0 + .5, 1.9), (2.6, y0 + .5, 1.9 + z), (13.4, y0 + .5, 1.9 + z), (13.4, y0 + .5, 1.9)], c, lambda p: (p.lift(-.12), dust(p)))
                s.box((2.2, y0, 1.9), (13.8, y0 + .3, 1.9 + z), c, only=('down',))
                zz = 2.4
                for m, (step_, lean, col) in enumerate(((.7, 4, '#8f7d54'), (.55, 9, '#a09273'), (.6, 13, '#7d8c84'), (1.1, 24, '#8f7d54'), (.8, 31, '#a09273'), (.9, 8, '#84584a'), (.7, 5, '#8f7d54'))):
                    if zz + .4 > 1.9 + z: break
                    tab = 3 + (m * 7) % 9
                    fold = lambda p, tab=tab: (p.cut((p.y < 1.4) * (1 - p.box(tab, -1, tab + 6, 2, .1))), p.lay(tone('dark'), p.box(tab + 1, .5, tab + 4.6, .9, .1) * .6), p.lift(-step(p.y, 2, p.h) * .16))
                    with s.turned(('x', lean, (0, y0 + .5, zz))):
                        s.quad([(13.2, y1 + .3, zz), (13.2, y0 + .6, zz), (2.8, y0 + .6, zz), (2.8, y1 + .3, zz)], f'plastic:{col}', fold, both=True)
                    zz += step_
    for i in range(3):
        if i != out: drawer(i, tilt=-1.4 if (n, i) == (1, 2) else 0)
    if out is not None: cavity(s, 1.8, 14.2, ys[out][0] + .3, ys[out][1] - .3, 1.9, 15, c)
    if n == 0:
        drawer(1, 6.4)
        with s.turned(('y', 24, (0, 0, 0)), ('x', 8, (0, 0, 0)), move=(4.4, 0, -6)): paper(s, 0, .05, 0, 0, kind=1)
        paper(s, 10.4, 10.9, -2, 34, kind=0, curl=.9)
        mug(s, 5, 16, 8, turn=-30)
    elif n == 1:
        for i, (a, h) in enumerate(((4, .9), (-7, .7), (11, 1.1), (-3, .5))):
            with s.turned(('y', a, (0, 0, 0)), move=(7, 16 + (0, .9, 1.6, 2.7)[i], 8.6)): s.box((-3.2, 0, -4.3), (3.2, h, 4.3), ('card', 'paper', 'plastic:#7d8c84', 'paper')[i], {'side': lambda p: p.lift(p.every(1, .4, 'y') * -.1), 'up': lambda p: (dust(p, much=.3), [p.lay(tone('dark'), p.box(2, y, p.w - 3, y + .5, .1) * .45, .4) for y in (3, 4.6, 6.2, 9)])}, skip=('down',), loose=True)
        paper(s, 12.4, 16, 5, 41, kind=1, curl=.7)
        s.quad([(11.6, 10.9, .9), (12.2, 8.8, .3), (9.6, 8.4, .2), (9.2, 10.8, .9)], 'paper', lambda p: [p.lay(tone('dark'), p.box(1, y, p.w - 1, y + .5, .1) * .5) for y in (1, 2.2)], both=True)
    else:
        for x in (2, 13.4): s.box((x, 3, 2.2), (x + .6, 3.6, 14), 'zinc', skip=('south',))     # its runners
        s.quad([(3.4, 1.7, 5), (4.2, 1.7, 9), (8.2, 1.75, 8.4), (7.2, 1.7, 4.2)], 'paper', lambda p: [p.lay(tone('dark'), p.box(1, y, p.w - 1.4, y + .5, .1) * .5) for y in (1.4, 2.8, 4.2)])
        s.cyl('y', (11, 8), 1.1, 16, 18.2, 'zinc', sides=8, caps=(False, True), cap=lambda p: p.lay('#1e2122', p.disc(p.w / 2, p.h / 2, p.w * .42)))
        for a, b, m in (((10.6, 16.3, 8), (9.6, 19.6, 7.2), 'timber:#a8853f'), ((11.4, 16.3, 8.2), (12.4, 19.3, 8.8), 'plastic:#4a5a66')): s.tube([a, b], .17, m, sides=4)
    return s


@makes('marine_junction_cabinet')
def marine_junction_cabinet(k):
    looks(k, 'marine_junction_cabinet', {'': [_junction(False), _junction(True)]})


def bolt_sign(p, x: float, y: float, r: float) -> None:
    """High voltage: a yellow triangle with a black bolt."""
    tri = lambda q: p.draw(lambda d, at: d.polygon([at(x, y - q), at(x + q * 1.05, y + q * .82), at(x - q * 1.05, y + q * .82)], fill=255), .1)
    w = 1 - step(p.cloud(4, 'sign', octaves=3), .82, .9) * .6
    p.lay('#292a27', tri(r) * w), p.lay('#b5943f', tri(r * .8) * w)
    p.lay('#292a27', p.draw(lambda d, at: d.polygon([at(x + r * .12, y - r * .5), at(x - r * .3, y + r * .16), at(x - r * .02, y + r * .16), at(x - r * .12, y + r * .62), at(x + r * .32, y - r * .06), at(x + r * .04, y - r * .06)], fill=255), .1) * w)


def _junction(open_: bool) -> Solid:
    """A weatherproof cabinet for shore power, on two channels, its cables up through glands in the floor of it."""
    s = Solid('marine_junction_cabinet' + ('_b' if open_ else ''))
    c = 'coat:#77837c'
    for x in (2.4, 11.4): s.box((x, 0, 3.6), (x + 2.2, 1.6, 15.4), 'rust', {'side': lambda p: p.lift(-p.box(.8, .8, p.w - .8, p.h - .4, .2) * .12)}, skip=('up', 'down'))
    foot_ = lambda p: p.lay(OLD_RUST, step(p.y + p.cloud(6, 'foot', octaves=4) * 7, p.h - 2, p.h + 3) * .85, .45)

    def face(p):
        p.lift(-p.box(1.4, 1.4, p.w - 1.4, p.h - 1.4, .3) * .2), foot_(p)
        if open_: hole(p, 2, 2, p.w - 2, p.h - 2)
    side = lambda p: (vent(p, p.w * .3, 4, p.w * .8, 10, 2.2), foot_(p), weep(p, (6, 18), 10, (4, 10), strength=.4))
    s.box((1.6, 1.6, 2.8), (14.4, 14.4, 15.4), c, {'north': face, 'west': side, 'east': side, 'south': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .7, .1), bolts(p, 3.4), foot_(p))}, skip=('up',), hollow=open_)
    # a hood that falls to the front, its lip turned down
    s.quad([(15, 16, 16), (15, 14.9, 1.5), (1, 14.9, 1.5), (1, 16, 16)], c, lambda p: (dust(p, much=.5), weep(p, (7, 20), p.h * .2, (8, 18), strength=.35)))
    s.quad([(15, 14.9, 1.5), (15, 13.9, 1.5), (1, 13.9, 1.5), (1, 14.9, 1.5)], c, lambda p: weep(p, (5, 21), 0, (1, 2)), both=True)
    for x, q in ((1, [(1, 16, 16), (1, 14.2, 16), (1, 13.9, 1.5), (1, 14.9, 1.5)]), (15, [(15, 14.9, 1.5), (15, 13.9, 1.5), (15, 14.2, 16), (15, 16, 16)])): s.quad(q, c, both=True)
    s.quad([(15, 16, 16), (15, 14.2, 16), (1, 14.2, 16), (1, 16, 16)][::-1], c), s.quad([(1, 14.2, 16), (1, 13.95, 1.5), (15, 13.95, 1.5), (15, 14.2, 16)], c)

    def leaf():
        def fn(p):
            p.emboss(p.box(1.8, 1.8, p.w - 1.8, p.h - 1.8, .5), .05, .07), bolt_sign(p, p.w * .5, 7.6, 4.4), p.lay(tone('#a29d88'), p.box(7, 13, 16, 20, .02) * .95, .55), p.lift(-p.box(7, 20, 16, 20.6, .1) * .14), digits(p, '08', 11.5, 14, '#33352f', 0), foot_(p)
            weep(p, (3, p.w - 4), 4, (6, 12), strength=.45), scratch(p, 14, 15, 19, 12)
        s.box((2.3, 2.3, 2), (13.7, 13.5, 2.7), c, {'north': fn, 'south': lambda p: (p.lay('#25282a', np.clip(p.box(1, 1, p.w - 1, p.h - 1, .2) - p.box(2.4, 2.4, p.w - 2.4, p.h - 2.4, .2), 0, 1) * .9), label(p, 6, 6, 16, 14, '#b0aa94', 'dark', 5))})
        for y in (3.8, 10.4): s.cyl('y', (13.9, 2.3), .5, y, y + 1.8, 'steel', sides=6)
        s.cyl('z', (3.8, 7.6), .75, 1.4, 2, 'steel', sides=8, caps=(True, False)), s.box((3.5, 5.6, 1), (4.2, 8, 1.5), 'chrome')
    if not open_: leaf(), s.box((2.1, 2.1, 2.6), (13.9, 13.7, 2.8), 'rubber', skip=('north', 'south'))
    else:
        with s.turned(('y', -68, (13.9, 0, 2.6))): leaf()
        cavity(s, 2.6, 13.4, 2.6, 13.4, 2.8, 13, 'coat:#8f8d7c', deep=.17)
        s.box((3.4, 8.6, 11.6), (12.6, 11.8, 13), 'plastic:#3b3f40', {'north': lambda p: [(panel(p, 1 + i * 2.9, .9, 3.4 + i * 2.9, p.h - .8, '#24282a' if i != 3 else '#6b4b3a', .1), p.lay('#a9a796', p.box(1.7 + i * 2.9, (2 if i % 3 else 3.6), 2.7 + i * 2.9, (3.2 if i % 3 else 4.8), .1))) for i in range(6)]}, skip=('south',))
        s.box((3.4, 5.6, 11.8), (9, 7.6, 13), 'plastic:#77715c', {'north': lambda p: [bolt(p, 1.2 + i * 1.7, y, .5, '#9a8c5c') for i in range(6) for y in (1.2, 2.8)]}, skip=('south',))
        for i, (x, col, xx) in enumerate(((4.2, '#7a3f36', 4), (5.6, '#3f4a55', 6.4), (6.8, '#8b7a45', 7.6), (8.2, '#33373a', 11))):
            s.tube(bend([(x, 5.7, 11.9), (x, 3.9 + i * .3, 10.6), (xx, 3.4 + i * .35, 9.6), (xx, 2.6, 8.6)], .8, 1), .3, f'plastic:{col}', sides=4, ends=False)
            if i < 3: s.tube([(x + .4, 7.5, 11.8), (x + .8, 8.2, 11.2), (x + 1.4, 8.8, 11.6)], .24, f'plastic:{col}', sides=4, ends=False)
        s.tube([(11.4, 8.8, 11.6), (11.8, 6, 9), (11, 4.4, 5), (11.6, 3.9, 3.4)], .26, 'plastic:#7a3f36', sides=4), s.tube([(11.6, 3.9, 3.4), (11.7, 3.85, 2.8)], .12, 'copper', sides=3)
    # what comes out below, and the riser at its side
    for x, r in ((5.4, .8), (8, 1), (10.4, .6)): s.cyl('y', (x, 9), r + .35, 1, 1.6, 'brass_old', sides=6, caps=(True, False)), s.cyl('y', (x, 9), r, 0, 1, 'rubber', sides=6, caps=(False, False))
    s.tube(bend([(.8, 0, 11), (.8, 8, 11), (1.8, 8, 11)], .9, 2), .6, 'zinc', sides=6, ends=False), s.cyl('x', (8, 11), .95, 1.2, 1.7, 'brass_old', sides=6), s.box((.05, 3.4, 10.1), (1.7, 4.1, 11.9), 'steel')
    return s


@makes('steel_footlocker')
def steel_footlocker(k):
    looks(k, 'steel_footlocker', {'': [_trunk(0), _trunk(1)]})


def _trunk(n: int) -> Solid:
    """The chest at the foot of a bed: pressed ribs, corner irons, his number in stencil. The second was packed in a hurry."""
    s = Solid('steel_footlocker' + ('_b' if n else ''))
    c = ('coat:#5c634f', 'coat:#6b6a55')[n]

    def front(p):
        for x in ((p.w * .37, p.w * .63) if n == 0 else (p.w * .3, p.w * .7)): p.emboss(p.box(x - .8, -1, x + .8, p.h + 1, .3), .06, .08)
        if n == 0: digits(p, '04', 5.5, 3, '#aca98f', 0), digits(p, '17', p.w - 5.5, 3, '#aca98f', 0)
        else: p.lay(tone('#aca98f'), p.box(p.w * .38, 3, p.w * .62, 4.4, .2) * .8, .5), p.lay(tone('#aca98f'), p.box(p.w * .38, 5.4, p.w * .55, 6.8, .2) * .8, .5), label(p, 2, 2, 7, 7, '#a99b6b', 'dark', 2)
        if n: dent(p, p.w * .82, 5, 3.4, .08)
        weep(p, (2, p.w - 2), p.h - 4, (2, 4))
    end = lambda p: (p.emboss(p.box(3, 2, p.w - 3, p.h - 2, .4), .05, .07), weep(p, (4, p.w - 5), p.h - 5, (2, 4)))
    s.box((1.2, .5, 3.3), (14.8, 5.5, 12.7), c, {'north': front, 'south': front, 'west': end, 'east': end, 'up': lambda p: p.fill('#1f211e')}, skip=('down',) + (() if n else ('up',)))
    for x in (2.4, 12.2): s.box((x, 0, 3.4), (x + 1.4, .5, 12.6), 'rubber', skip=('up', 'down'))
    for x in (.95, 14.05):
        for z in (3.05, 12.15): s.box((x, .3, z), (x + 1, 2, z + .8), 'steel', skip=('down',))
    for x in (1.2, 14.8):                                               # a drop handle at each end
        o = -1 if x < 5 else 1
        s.box((min(x, x + o * .3), 3.8, 6.2), (max(x, x + o * .3), 4.6, 9.8), 'steel'), s.tube([(x + o * .4, 4.2, 6.6), (x + o * .6, 2.9, 6.8), (x + o * .6, 2.9, 9.2), (x + o * .4, 4.2, 9.4)], .22, 'steel', sides=4)

    def lid():
        rib = lambda p: ([p.emboss(p.box(x - .8, -1, x + .8, p.h + 1, .3), .06, .08) for x in ((p.w * .37, p.w * .63) if n == 0 else (p.w * .3, p.w * .7))], dust(p, much=.5), None if n else (ring(p, 6, 9, 2.2, .3), dent(p, 21, 12, 5, .07)))
        s.box((1, 5.5, 3), (15, 7.8, 13), c, {'up': rib, 'side': lambda p: p.lift(-p.box(-1, p.h - 1.1, p.w + 1, p.h - .4, .1) * .1), 'down': lambda p: p.fill('#23251f')}, skip=() if n else ('down',))
        for x in (.85, 14.15):
            for z in (2.85, 12.3): s.box((x, 6.6, z), (x + 1, 8, z + .85), 'steel')
        for x in (3.6, 11.2): s.box((x, 5.9, 2.7), (x + 1.2, 6.9, 3), 'steel', skip=('south',))
        if not n: s.box((7.2, 4, 2.7), (8.8, 7, 3), 'steel', {'north': lambda p: p.lift(-p.box(1.2, 3.6, p.w - 1.2, 4.8, .1) * .25)}, skip=('south',))
    if n == 0:
        for x in (3.6, 11.2): s.box((x + .2, 4.2, 2.9), (x + 1, 5.9, 3.3), 'chrome', skip=('south',))
        lid(), padlock(s, 8, 4.7, 2.7, 5)
    else:
        with s.turned(('x', 13, (8, 5.5, 12.9))): lid(), s.box((7.3, 3.8, 2.8), (8.7, 7, 3.05), 'steel', skip=('south',))
        s.box((7.2, 3.6, 3), (8.8, 5, 3.3), 'steel', skip=('south',))
        thrown_ = [[(2.6, 5.7, 4.6), (4.8, 6.4, 4.5), (7, 6.8, 4.8), (9.2, 6.3, 4.4), (11.4, 6.6, 4.8)], [(2.4, 5.8, 3.2), (4.6, 6.3, 3), (6.9, 6.7, 3.1), (9.4, 6.2, 2.75), (11.6, 6.3, 3.2)], [(2.6, 4.2, 2.6), (4.4, 3.6, 2.5), (7, 3.1, 2.4), (9.2, 3.8, 2.6), (11.2, 4.4, 2.7)]]
        skin(s, thrown_, 'wool_grey', inner=(7, 4, 6), both=False)
        s.quad([(11.8, 6, 3), (12.6, 3.4, 2.7), (13.8, 3.8, 2.8), (13.4, 6.1, 3)], 'linen', both=True)
    return s


@makes('armor_stand_military')
def armor_stand_military(k):
    """One man's kit on a stand knocked up from timber: a plate carrier with its pouches and radio, his helmet over it with the
    goggles pushed up."""
    s = Solid('armor_stand_military')
    w, vest, pch, web = 'timber:#7b6a50', 'cloth:#686e57', 'cloth:#787c64', 'cloth:#4b5040'
    # two sleepers halved into each other, a post, two braces
    s.box((2.4, 0, 7.1), (13.6, 1.3, 8.9), w, {'west': None, 'up': dust}, skip=('down',)), s.box((7.1, 0, 3.2), (8.9, 1.15, 12.8), w, {'up': dust}, skip=('down',))
    s.box((7.3, 1.3, 7.3), (8.7, 13.6, 8.7), 'timber_up:#7b6a50', skip=('up', 'down'))
    for a in (0, 180):
        with s.turned(('y', a, (8, 0, 8))), s.turned(('z', -45, (4.6, 1.3, 8))): s.box((4.2, .8, 7.6), (5, 4.7, 8.4), 'timber_up:#7b6a50', skip=('up', 'down'))
    s.box((4.6, 9.8, 7.5), (11.4, 10.8, 8.5), w, {'up': dust})

    def rows(ys, y1: float = 0):                                        # webbing sewn on in rows, bar tacked every inch and a half
        def fn(p):
            for y in ys:
                p.lift(p.box(-1, y, p.w + 1, y + 1.2, .1) * .07), p.lift(-p.box(-1, y + 1.2, p.w + 1, y + 1.8, .1) * .13)
                p.lift(-p.box(-1, y, p.w + 1, y + 1.2, .1) * p.every(3, .5, 'x', 1.5, .1) * .1)
            p.lay(DUST, step(p.y, 3, 0) * .22, .7)
        return fn
    with s.turned(move=(0, -.9, 0)):
        # front and back: a plate in a bag, cut away at the shoulders
        cut = [(4.7, 4.7), (4.7, 8.9), (6, 11), (10, 11), (11.3, 8.9), (11.3, 4.7)]

        def chest(p):
            rows((8.6, 11.2))(p)
            patch(p, p.w * .5 - 3.4, 1.4, p.w * .5 + 3.4, 5.6, '#4b5042', .06, .5)
            patch(p, p.w * .5 - 2.5, 2.1, p.w * .5 + 2.5, 4.9, '#8d8f78', .06, .55), p.lay('#39402f', p.box(p.w * .5 - 1.7, 2.9, p.w * .5 + 1.7, 3.5, .1) * .8), p.lay('#39402f', p.box(p.w * .5 - 1.7, 4, p.w * .5 + .4, 4.5, .1) * .6)
        prism(s, 'z', cut, 5.1, 6.6, vest, None, end_on=chest), prism(s, 'z', cut, 9.4, 10.9, vest, None, end_on=rows((3, 5.6, 8.2, 10.8)))
        solid(s, (4.8, 4.8, 6.6), (11.2, 8, 9.4))
        s.quad([(11.2, 9, 6.65), (11.2, 4.75, 6.65), (4.8, 4.75, 6.65), (4.8, 9, 6.65)][::-1], 'cloth:#34382f', lambda p: p.lift(-.08)), s.quad([(4.8, 9, 9.35), (4.8, 4.75, 9.35), (11.2, 4.75, 9.35), (11.2, 9, 9.35)][::-1], 'cloth:#34382f', lambda p: p.lift(-.08))
        # the belt round the sides, a pouch on it at the one side
        for x in (4.1, 11.3): s.box((x, 5, 5.7), (x + .6, 8.3, 10.3), vest, {'side': rows((.8, 3.2, 5.2)), 'up': lambda p: p.lift(-.06)})
        s.box((11.9, 4.9, 6.5), (13.1, 7.9, 9.5), pch, {'east': lambda p: (p.lift(-p.box(-1, 2, p.w + 1, 2.6, .1) * .15), p.lift(p.box(p.w / 2 - .8, 2, p.w / 2 + .8, 3.6, .1) * .09)), 'up': dust}, skip=('west',))
        # over the shoulders: padded straps, a buckle on each
        for x in (5.5, 8.9):
            arc = [(5.3, 10.6), (5.7, 11.9), (6.9, 12.7), (9.1, 12.7), (10.3, 11.9), (10.7, 10.6)]
            low = [(6, 10.4), (6.3, 11.4), (7.2, 12), (8.8, 12), (9.7, 11.4), (10, 10.4)]
            for i in range(5):
                q = [arc[i], arc[i + 1], low[i + 1], low[i]]
                prism(s, 'x', q, x + i % 2 * .06, x + 1.6 - i % 2 * .06, vest if i != 1 else pch, None, skip=(1, 3))
        # three pouches: two shut, the third open with its magazine standing in it
        for i, x in enumerate((4.7, 7, 9.3)):
            face = lambda p: (p.lift(-p.box(p.w / 2 - .5, 0, p.w / 2 + .5, p.h, .1) * .07), p.lift(-p.box(-1, p.h - 1.2, p.w + 1, p.h - .7, .1) * .1))
            s.box((x, 4.4, 3.9), (x + 2, 7.5 if i < 2 else 7.1, 5.1), pch, {'north': face, 'up': lambda p: p.fill('#22251f')}, skip=('south', 'up') if i < 2 else ('south',))
            if i < 2:
                s.box((x - .1, 7.1, 3.7), (x + 2.1, 8.2, 5.1), pch, {'up': dust}, skip=('south',)), s.box((x + .7, 6.5, 3.6), (x + 1.3, 7.7, 3.9), web, skip=('south',))
            else:
                with s.turned(('z', 3, (x + 1, 7, 4.5))): s.box((x + .35, 6.6, 4.1), (x + 1.65, 8.7, 4.9), 'plastic:#3a3f42', {'north': lambda p: p.lift(-p.every(1.7, .5, 'y', .9, .1) * .1)}, skip=('down',))
        # a radio high on the other side; the lead of it, clipped at the strap
        s.box((10.1, 8.7, 4), (11.3, 11, 5.05), 'plastic:#33373a', {'north': lambda p: (vent(p, .5, 2.4, p.w - .5, 4.6, 1), p.lay('#7f8a78', p.box(.6, .8, p.w - .6, 1.7, .1) * .8))}, skip=('south',)), s.cyl('y', (10.4, 4.5), .22, 11, 11.6, 'plastic:#33373a', sides=6)
        s.tube([(11, 10.9, 4.5), (11.2, 13.4, 4.3), (11.2, 15.4, 4.2)], .13, 'rubber', sides=3)
        s.tube([(10.5, 8.8, 4.2), (9.8, 8.6, 4.4), (8.6, 9.4, 4.8), (7, 10, 4.7), (6.5, 11.3, 5)], .14, 'rubber', sides=3, ends=False), s.box((5.9, 11, 4.7), (7, 12, 5.3), 'plastic:#33373a')
    # the helmet: a cloth cover over a shell that comes down over ears and neck; a band round it, and goggles on that
    with s.turned(('x', -5, (8, 13, 8)), ('y', 8, (8, 0, 8))):
        n, c = 12, (8, 8.2)
        ring_ = lambda y, rx, rz, dip=0.: [(c[0] + rx * math.cos(a), y - dip * max(0., math.sin(a) + .45), c[1] + rz * math.sin(a)) for a in (2 * math.pi * (i + .5) / n for i in range(n))]
        shell = [ring_(12.75, 2.95, 3.55, .75), ring_(13.2, 2.75, 3.3), ring_(14.4, 2.55, 3.05), ring_(15.35, 1.85, 2.2), ring_(15.85, .8, 1)]

        def cover(p, span, side):
            if span in (1, 2): p.lift(-p.box(-1, p.h - 1, p.w + 1, p.h, .2) * .06)
            if span == 3 and side in (3, 8): p.lay('#3f4437', p.disc(p.w * .5, p.h * .5, 1.1) * .5)       # slits for foliage
            if side in (8, 9) and span == 2: p.lift((p.cloud(3, 'torn', octaves=2) - .5) * .2)
        loft(s, shell, 'cloth:#6b7059', cover, caps=(False, True))
        prism(s, 'y', [(x, z) for x, _, z in ring_(0, 2.6, 3.15)], 12.95, 13.1, 'cloth:#2c2f29', skip=(*range(n), n + 1))
        band = [ring_(13.35, 2.96, 3.52), ring_(14.05, 2.84, 3.37)]
        for i in range(n): skin(s, [[band[1][i], band[1][(i + 1) % n]], [band[0][i], band[0][(i + 1) % n]]], web, inner=(8, 13.6, 8.2))
        lens = lambda p: (p.lay('#6f6749', p.box(-1, .8, p.w + 1, p.h - .8, .1) * .95), p.lay('#a39a78', p.box(p.w * .2, .8, p.w * .5, p.h - .8, .2) * .5))
        prism(s, 'y', [(5.8, 5.9), (6.2, 4.9), (7.1, 4.3), (8.9, 4.3), (9.8, 4.9), (10.2, 5.9)], 13.35, 14.75, 'rubber', {1: lens, 2: lens, 3: lens}, skip=(5,))
    for x, xx in ((5.6, 7.3), (10.4, 8.7)): s.quad([(x, 12.9, 8), (xx, 11.2, 5.6), (xx + .1, 11.2, 6.3), (x, 12.9, 8.8)], web, both=True)      # its straps, undone
    k.prop('armor_stand_military', s)


# --- In case of ------------------------------------------------------------------------------------------------------


@makes('first_aid_kit')
def first_aid_kit(k):
    looks(k, 'first_aid_kit', {'': [_aid(False), _aid(True)]})


def _aid(open_: bool) -> Solid:
    """A steel case, white with a red band: shut; or gone through, what was not wanted left in it."""
    s = Solid('first_aid_kit' + ('_b' if open_ else ''))
    c, red = 'enamel:#b4b3a6', '#8a453c'
    y = 3

    def round_(p, a, b): p.lay(tone(red), p.box(-1, a, p.w + 1, b, .2) * (1 - step(p.cloud(5, 'worn', octaves=3), .72, .82) * .8) * .92, .5)
    s.box((3.2, 0, 5.2), (12.8, y, 10.8), c, {'side': lambda p: (round_(p, 1.6, 3.6), weep(p, (3, p.w - 4), p.h - 3, (1, 3)))}, skip=('down', 'up') if not open_ else ('down',), hollow=open_) if not open_ else None
    if open_:                                                           # walls of it, and into it
        for lo, hi, f in (((3.2, 0, 5.2), (12.8, y, 5.6), 'south'), ((3.2, 0, 10.4), (12.8, y, 10.8), 'north'), ((3.2, 0, 5.6), (3.6, y, 10.4), 'east'), ((12.4, 0, 5.6), (12.8, y, 10.4), 'west')):
            s.box(lo, hi, c, {q: (lambda p: (round_(p, 1.6, 3.6), weep(p, (3, p.w - 4), p.h - 3, (1, 3)))) for q in ('north', 'south', 'west', 'east') if q != f}, skip=('down',) + (('north', 'south') if f in ('east', 'west') else ()))
        s.quad([(3.6, .5, 5.6), (3.6, .5, 10.4), (12.4, .5, 10.4), (12.4, .5, 5.6)], 'plastic:#8d9088', dust)

    def lid():
        top = lambda p: (p.lay(tone(red), p.box(p.w * .12, -1, p.w * .2, p.h + 1, .2) * .85), p.emboss(p.box(1.4, 1.4, p.w - 1.4, p.h - 1.4, .6), .05, .06), dust(p, much=.4), scratch(p, 11, 3, 15, 7, '#6c6f6a'), dent(p, 14, 7, 3, .06))
        s.box((3, y, 5), (13, 4.7, 11), c, {'up': top, 'side': lambda p: p.lift(-p.box(-1, p.h - .8, p.w + 1, p.h, .1) * .1), 'down': lambda p: (p.lift(-.12), label(p, 4, 2.4, 12, 9.4, '#b2ac96', 'dark', 4))}, skip=() if open_ else ('down',))
        s.tube(bend([(6, 4.7, 7.2), (6, 5.5, 7.2), (6, 5.5, 9.6), (6, 4.7, 9.6)], .4, 1) if False else bend([(6.2, 4.7, 8), (6.2, 5.6, 8), (9.8, 5.6, 8), (9.8, 4.7, 8)], .6, 1), .28, 'plastic:#3b3e3c', sides=5, ends=False)
        for x in (4.6, 10.2): s.box((x, 2.6 if not open_ else 3.4, 4.7), (x + 1.2, 4, 5), 'chrome', skip=('south',))
    if not open_: lid()
    else:
        with s.turned(('x', 106, (8, 3, 10.9))): lid()
        s.cyl('x', (1.5, 8.8), .95, 4, 6.4, 'linen', sides=8, cap=lambda p: [p.lift(-(p.disc(p.w / 2, p.h / 2, r) - p.disc(p.w / 2, p.h / 2, r - .5)) * .2) for r in (1.4, .7)])
        with s.turned(('y', 62, (7.6, 0, 7))): s.cyl('x', (1.35, 7), .8, 6.6, 8.6, 'linen', sides=8, cap=lambda p: p.lift(-(p.disc(p.w / 2, p.h / 2, 1.1) - p.disc(p.w / 2, p.h / 2, .6)) * .2))
        skin(s, [[(7.4, 1.5, 7.4), (9, 1.5, 7.2)], [(7.6, 3.12, 5.7), (9.2, 3.12, 5.5)], [(7.7, 3.1, 5.05), (9.3, 3.1, 5)], [(7.9, .5, 4.5), (9.5, .35, 4.4)], [(8.2, .1, 3.6), (9.8, .08, 3.4)], [(10, .3, 1.4), (11.2, .08, 2)]], 'linen', both=True)       # a bandage run out over the edge
        s.cyl('y', (11.2, 9), .75, .5, 2.6, 'plastic:#6b4a30', sides=6, caps=(False, False)), s.cyl('y', (11.2, 9), .55, 2.6, 3.3, 'plastic:#a9a797', sides=6, caps=(False, True))
        s.box((8.4, .5, 8), (10, 1.3, 10), 'card', {'up': lambda p: p.lay('#5f7a74', p.box(.6, .6, p.w - .6, p.h * .5, .1) * .8)}, skip=('down',), loose=True)
        s.box((4.2, .5, 6), (6.4, 1.1, 7.4), 'plastic:#7d8f88', skip=('down',), loose=True)
    return s


@makes('fire_extinguisher')
def fire_extinguisher(k):
    """A powder extinguisher on the floor under its peg: hose clipped to its side, the pin still in."""
    s = Solid('fire_extinguisher')
    red = 'coat:#874138'

    def body(p):
        a = p.x - p.w * 1.5                                             # round from the middle of its front
        patch(p, p.w * .8, 6, p.w * 3.2, 14, '#b0ab96', .06, .6)
        for i in range(3):                                              # three small pictures of how it is done, and lines
            x = p.w * 1.02 + i * p.w * .74
            p.lay('#4d5652', p.box(x, 7, x + p.w * .55, 10, .2) * .85), p.lay('#b0ab96', p.disc(x + p.w * .27, 8.2 + (i % 2) * .6, .7, .2) * .9)
        for y in (11, 12.4): p.lay(tone('dark'), p.box(p.w * 1.02, y, p.w * (2.9 - (y > 12) * .7), y + .6, .1) * .6)
        p.lay(tone('#b7a15a'), p.box(-1, 15.2, p.around + 1, 16, .1) * .7), weep(p, (p.w * 4.4, p.w * 6.2), 1, (5, 11), strength=.4)
        if int(p.left / p.w) == 5: dent(p, p.left + p.w / 2, 9, 3, .09)
    s.cyl('y', (8, 8), 2.5, 0, .9, 'rubber', sides=10, caps=(False, True)), s.cyl('y', (8, 8), 2.35, .9, 9.2, red, sides=10, on=body, caps=(False, False))
    s.cyl('y', (8, 8), 2.35, 9.2, 10.3, red, sides=10, r2=1.1, caps=(False, True), on=lambda p: p.lift(.02)), s.cyl('y', (8, 8), .8, 10.3, 11, 'brass_old', sides=8, caps=(False, False))
    s.box((7.2, 10.9, 7), (8.8, 11.9, 9.2), 'brass_old')
    # two levers with the pin between, a gauge, the hose
    with s.turned(('x', -9, (8, 11.6, 8.8))): s.box((7.5, 11.9, 4.6), (8.5, 12.3, 9), 'plastic:#33373a')
    with s.turned(('x', 14, (8, 11.4, 8.6))): s.box((7.5, 12.5, 5), (8.5, 12.9, 9.4), 'plastic:#33373a')
    s.tube([(6.8, 12.1, 7.8), (9.4, 12.1, 7.8)], .13, 'chrome', sides=3), loop(s, [(9.4, 12.1, 7.8), (9.9, 12.5, 7.4), (10.4, 12.1, 7.1), (9.9, 11.7, 7.4)], .12, 'plastic:#b09a45', 3)
    s.cyl('z', (8, 11.4), .6, 6.5, 7, 'chrome', sides=8, caps=(True, False), cap=lambda p: (p.lay('#b9b6a6', p.disc(p.w / 2, p.h / 2, p.w * .36)), p.lay('#5b7a58', p.box(p.w / 2, .5, p.w - .6, p.h / 2, .1) * p.disc(p.w / 2, p.h / 2, p.w * .36) * .9), p.lay('#7f3c34', p.disc(p.w / 2 - .3, p.h / 2, .4))))
    s.tube(bend([(8.8, 11.4, 8.4), (10.6, 11.6, 8.6), (11, 9.6, 8.5), (10.75, 4.6, 8.3)], 1, 2), .32, 'rubber', sides=5, ends=False)
    s.cyl('y', (10.75, 8.3), .75, 2.2, 4.8, 'plastic:#2f3335', sides=6, r2=.4, caps=(True, False)), s.box((9.8, 6.6, 7.8), (11.2, 7.3, 8.9), 'steel')
    with s.turned(('y', 20, (6.4, 0, 6))):                              # the tag of its last inspection
        s.quad([(6.6, 11.2, 6.2), (6.9, 8.6, 5.3), (5.5, 8.5, 5.4), (5.5, 11.1, 6.2)], 'paper', lambda p: [p.lay(tone('dark'), p.box(.8, y, p.w - .8, y + .5, .1) * .5) for y in (1.6, 2.8, 4)], both=True)
    k.prop('fire_extinguisher', s)


@makes('life_ring_cabinet')
def life_ring_cabinet(k):
    """A life ring on its board under a little hood, with a throwing line. Orange once; gulls and sun have been at it."""
    s = Solid('life_ring_cabinet', ground=False)
    board = lambda p: (p.lay('#8b9390', step(p.cloud(11, 'peel', octaves=4), .44, .5) * .85), weep(p, (6, 21), 2, (4, 12), strength=.4), bolts(p, 2, r=.8, colour='#6b6d66'))
    s.box((1.4, 1, 15), (14.6, 14.2, 16), 'timber_up:#8a7f6b', {'north': board, 'south': None})
    for x in (1, 14.2): s.box((x, .8, 14.6), (x + .8, 14.4, 16), 'timber_up:#7d725e', skip=('south',))
    s.quad([(.6, 15.6, 16), (.6, 14.4, 12.6), (15.4, 14.4, 12.6), (15.4, 15.6, 16)], 'steel', lambda p: (dust(p), weep(p, (8, 20), 2, (3, 6))), both=True)
    s.quad([(15.4, 14.4, 12.6), (15.4, 13.9, 12.6), (.6, 13.9, 12.6), (.6, 14.4, 12.6)], 'steel', both=True)
    # the ring: a fat hoop flattened behind, four bands, grab line looped between them
    n, cx, cy = 16, 8, 7.8
    sec = [(3.05, 14.8), (2.95, 14), (3.5, 13.25), (4.5, 13), (5.4, 13.4), (5.85, 14.2), (5.7, 14.8)]
    at = lambda i, r, z: (cx + r * math.cos(2 * math.pi * (i + .5) / n), cy + r * math.sin(2 * math.pi * (i + .5) / n), z)

    def coat(p, w):
        a = (np.arctan2(w[1] - cy, w[0] - cx) / (2 * np.pi) * 4 + .5) % 1
        band_ = step(np.abs(a - .5), .16, .15)
        p.lay(tone('#b9b3a0'), band_ * .95, .55), p.lift(-step(np.abs(np.abs(a - .5) - .16), .016, .006) * .14)
        g = p.cloud(11, 'crack', octaves=2)
        p.lay('#b08a6a', step(cy - w[1], 2, 6) * 0 + step(w[1] - cy, 1, 6) * .35), p.lay('#a9a28c', step(g, .74, .8) * .2), p.lay(GRIME, step(cy - w[1], 1, 6) * .24, .6)
    grid = [[at(i, r, z) for r, z in sec] for i in range(n + 1)]
    skin(s, grid, 'buoy', coat, inner=[(*at(i + .5, 4.4, 0)[:2], 14.6) for i in range(n)] + [(8, 8, 14)])
    for q in range(4):
        i0 = q * 4 + 1.5
        a, b = at(i0, 5.75, 13.59), at(i0 + 4, 5.75, 13.91)
        m = [at(i0 + f, 6 + .12 * math.sin(math.pi * f / 4 + q), (13.67, 13.75, 13.83)[f - 1]) for f in (1, 2, 3)]
        s.tube([a, *m, b], .2, 'cloth:#a39c84', sides=4, ends=False)
    s.box((7.2, 10.2, 12.6), (8.8, 10.8, 15), 'steel', skip=('south',)), s.box((7.2, 10.8, 12.6), (8.8, 11.6, 13), 'steel')     # the peg it hangs from
    # the line, coiled on a cleat in the middle of it
    s.box((7.6, 7.2, 13.6), (8.4, 8, 15), 'steel', skip=('south',))
    for dx, dz, w, l in ((-.55, 14.6, 1, 3.6), (.1, 14.05, 1.15, 4.3), (.6, 14.4, .95, 3.2)):
        s.tube([(8 + dx * .5 - .3, 8.2, dz), (8 + dx - w * .9, 6.9, dz + .05), (8 + dx - w, 8.4 - l, dz + .1), (8 + dx, 7.8 - l, dz + .12), (8 + dx + w, 8.5 - l, dz + .16), (8 + dx + w * .9, 6.9, dz + .2), (8 + dx * .5 + .4, 8.3, dz + .24)], .22, 'cloth:#a08a55', sides=4, ends=False)
    s.tube([(8.9, 7, 14.3), (10, 3, 14.3), (10.5, 1.4, 14.2), (10.2, .3, 14.4)], .22, 'cloth:#a08a55', sides=4)
    k.prop('life_ring_cabinet', s)
