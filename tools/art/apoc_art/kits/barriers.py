"""What bars a way: barriers, wire, tank traps, sandbags, gabions, gates; and what is hung up: tarps, tents, nets, curtains.

Cloth is thin faces that hang and sag. Its paint is a big sheet that goes on over the world ({@link Draped}), so a wall of
tarpaulin many blocks wide is one cloth: its rail is only at the top of it, its hem and its mud only at the foot, its poles
only at the ends.
"""
from __future__ import annotations

import json
import math

import numpy as np

from .. import materials
from ..marks import *
from ..marks import runs as weep
from ..materials import CONCRETE, DUST, GRIME, MOSS, RUST, concrete, mat, soil, tone
from ..solid import EPS, Mat, Patch, num
from ..solid import Solid as Plain
from ..surface import SS, Paint, Tone, noise, step
from . import makes

MUD = Tone('#3a3227', '#54493a', '#6f624c')
OCHRE, OLIVE, DESERT = '#a48b52', '#676b54', '#a1937a'


# --- Shapes a box cannot do -----------------------------------------------------------------------------------------


class Solid(Plain):
    """A Solid whose bulging faces ({@link body}) meet at their corners: they are painted flat, each on its own plane, and
    have their true corners put back when the model is written, so that no daylight shows between them."""

    def __init__(self, *args, **kw):
        super().__init__(*args, **kw)
        self.corners: list[tuple[np.ndarray, np.ndarray]] = []

    def models(self, *args, **kw) -> dict:
        out = super().models(*args, **kw)
        flat, true = (np.array(c) for c in zip(*self.corners)) if self.corners else (None, None)
        for holder in (out[0, 0, 0], *out[0, 0, 0].get('parts', [])):
            quads = []
            for quad in holder.get('quads', []):
                for point in quad['points'] if self.corners else ():
                    d = np.abs(flat - np.array(point[:3], float)).max(1)
                    if d.min() < .003:
                        point[:3] = [num(c) for c in true[d.argmin()]]
                a, b, c, d = quad['points']
                q = np.array([p[:3] for p in quad['points']], float)
                if q.min() < -.01 or q.max() > 16.01:                   # the game's corner shading makes no sense beyond the block
                    quad['ambientocclusion'] = False
                n = np.cross(q[2] - q[0], q[3] - q[1])
                bent = abs((q[1] - q[0]) @ n) / max(1e-6, np.linalg.norm(n))
                # One that is bent a good deal is two triangles, so that every way of drawing it bends it alike.
                quads += [quad] if bent < .03 else [{**quad, 'points': [a, b, c, c]}, {**quad, 'points': [a, c, d, d]}]
            if quads:
                holder['quads'] = quads
        return out


def body(s: Solid, loops, material, on=None, skip=(), mats=None, detail: float = 1.0, inner=None, round_: bool = False) -> None:
    """A convex (or nearly so) thing by its flat faces, each a loop of corners. {@code on}, {@code mats}: by a face's number
    (on: or one for all); {@code skip}: faces nobody sees, which still count as part of the shape; {@code inner}: a point
    inside for each face, if the middle of it all will not do."""
    m, t = s.stack[-1]
    loops = [np.array([m @ np.array(c, float) + t for c in loop]) for loop in loops]
    mid = np.concatenate(loops).mean(0)
    faces = []
    for i, q in enumerate(loops):
        n = np.zeros(3)
        for a, b in zip(q, np.roll(q, -1, 0)):
            n += np.cross(a - q[0], b - q[0])
        n /= np.linalg.norm(n)
        if n @ (q.mean(0) - (mid if inner is None else m @ np.array(inner[i], float) + t)) < 0:
            n = -n
        faces.append((q, n))
    hull = s._hull([(n, q[0]) for q, n in faces], np.concatenate(loops))
    for i, (q, n) in enumerate(faces):
        if i in skip:
            continue
        u = np.cross((0, 1, 0), n) if abs(n[1]) < .97 else np.array((1., 0, 0))
        u = u - n * (u @ n)
        u /= np.linalg.norm(u)
        v = np.cross(u, n)
        a, b = q @ u, q @ v
        w, h = np.ptp(a), np.ptp(b)
        p = q[0] + u * (a.min() - a[0]) + v * (b.min() - b[0])
        poly = [((x - a.min()) / w, (y - b.min()) / h) for x, y in zip(a, b)]
        if len(poly) == 4 and all(min(abs(c), abs(c - 1)) < 1e-4 for q_ in poly for c in q_):
            poly = None
        off = [(q_ - q[0]) @ n for q_ in q]
        if max(map(abs, off)) > .003:
            s.corners += [(q_ - n * o, q_) for q_, o in zip(q, off)]
        fn = on if callable(on) else (on or {}).get(i)
        s.patches.append(Patch(p, u * w, v * h, n, (mats or {}).get(i, material), fn, hull, -1, '', poly, detail, round_, name=f'body face {i}', cond=s.conds[-1]))


def prism(s: Solid, axis: str, profile, lo: float, hi: float, material, on=None, skip=(), row: bool = False, detail: float = 1.0, end_on=None, end_mat=None) -> None:
    """A profile (z, y along x; x, y along z; x, z along y) drawn out along an axis; its long faces are numbered as the
    profile's edges. {@code row}: its ends show only where the row does."""
    at = {'x': lambda c, h: (h, c[1], c[0]), 'z': lambda c, h: (c[0], c[1], h), 'y': lambda c, h: (c[0], h, c[1])}[axis]
    n = len(profile)
    loops = [[at(profile[i], lo), at(profile[i], hi), at(profile[(i + 1) % n], hi), at(profile[(i + 1) % n], lo)] for i in range(n)]
    ends = [[at(c, lo) for c in profile], [at(c, hi) for c in profile]]
    painters = on if callable(on) else dict(on or {})
    if not callable(painters) and end_on:
        painters[n] = painters[n + 1] = end_on
    mats = {n: end_mat, n + 1: end_mat} if end_mat else None
    if not row:
        return body(s, loops + ends, material, painters, skip, mats, detail)
    body(s, loops + ends, material, painters, (*skip, n, n + 1), mats, detail)
    first = len(s.hulls) - 1
    for i, side in ((n, 'west'), (n + 1, 'east')):
        with s.only(**{side: False}):
            body(s, loops + ends, material, painters, [j for j in range(n + 2) if j != i], mats, detail)
            s.patches[-1].hull = first
            s.hulls.pop()


def loft(s: Solid, rings, material, on=None, skip=(), caps=(True, True), detail: float = 1.0) -> None:
    """A skin over rings of corners (as many in each), such as a filled bag. {@code skip}: which of a ring's sides to leave
    out; {@code on(p, span, side)} paints."""
    n = len(rings[0])
    loops, inner, fns, drop = [], [], {}, []
    for k in range(len(rings) - 1):
        c = np.concatenate([np.array(rings[k], float), np.array(rings[k + 1], float)]).mean(0)
        for i in range(n):
            j = (i + 1) % n
            if i in skip:
                drop.append(len(loops))
            if on:
                fns[len(loops)] = lambda p, k=k, i=i: on(p, k, i)
            loops.append([rings[k][i], rings[k][j], rings[k + 1][j], rings[k + 1][i]])
            inner.append(c)
    for end, ring in ((0, rings[0]), (1, rings[-1])):
        c = np.array(rings[1 if end == 0 else -2], float).mean(0)
        if not caps[end]:
            drop.append(len(loops))
        loops.append(list(ring))
        inner.append(c)
    body(s, loops, material, fns, drop, None, detail, inner)


# Half a filled bag's section, in parts of its half width and its height.
PILLOW = [(-.72, -.5), (-1, -.14), (-.88, .2), (-.42, .5), (.42, .5), (.88, .2), (1, -.14), (.72, -.5)]


def bag(s: Solid, x0, x1, y0, y1, z0, z1, material, section=PILLOW, tilt=0.0, turn=0.0, top=True, ends=(True, True), sag=.0, ear=0, creases=True, under=False) -> None:
    """A filled sack lying along x: full in the middle, drawn in at its sewn ends. {@code top}, {@code under}: whether its top, its underside is seen;
    {@code ear}: the sewn hem stands out at the end x0 (1), x1 (2) or both (3)."""
    c = ((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2)
    w, h, long = (z1 - z0) / 2, y1 - y0, x1 - x0
    n = len(section)
    half = n // 2
    e = min(2.1, long * .26)
    cuts = [(x0 + .15, .66, 0), (x0 + e, .98, 0), (x1 - e, 1.0, 0), (x1 - .15, .68, 0)]
    if sag:
        cuts.insert(2, ((x0 + x1) / 2, 1.0, -sag))
    ring = lambda x, k, d: [(x, c[1] + (b * h * k) - (1 - k) * h * .12 + (d if b > 0 else 0), c[2] + a * w * k) for a, b in section]
    skip = ([] if under else [n - 1]) + ([] if top else [half - 1])

    def crease(p, span, side):
        if not creases or side in (n - 1,):
            return
        r = p.rng('crease', span, side)
        end = span == 0, span == len(cuts) - 2
        for _ in range(3 if any(end) else 1):
            y = r.random() * p.h
            a, b = (0, p.w * (.35 + .5 * r.random())) if r.random() < .5 else (p.w, p.w * (.3 + .4 * r.random()))
            p.lift(-p.draw(lambda d, at: d.line([at(a, y), at(b, y + r.normal(0, 1.2))], fill=255, width=2), .25) * .075)
    with s.turned(('z', tilt, c), ('y', turn, c)):
        loft(s, [ring(*cut) for cut in cuts], material, crease, skip, ends)
        for bit, x, way in ((1, x0, -1), (2, x1, 1)):
            if ear & bit:
                y, w_ = c[1] - h * .06, w * .62
                q = [(x - way * .1, y, c[2] - w_), (x + way * 1.15, y - .25, c[2] - w_ * .92), (x + way * 1.15, y - .25, c[2] + w_ * .92), (x - way * .1, y, c[2] + w_)]
                s.quad(q, material, both=True, on=lambda p: [p.lift(-p.box(k, p.h - 1.6, k + .9, p.h - .8, .2) * .2) for k in np.arange(.6, p.w, 1.9)])


def decal(s: Solid, q, material, on, detail: float = 1.0) -> None:
    """Something flat a hair before a face, cut to its own outline by {@code on}: a chip, a stain, a sticker."""
    s.quad(q, material, on, detail=detail)


def blob(p: Paint, *key, rough: float = 1.1, fill: float = .43) -> np.ndarray:
    """A ragged round mask that fills the face."""
    a, d = np.arctan2(p.y / p.h - .5, p.x / p.w - .5), np.hypot(p.x / p.w - .5, p.y / p.h - .5)
    r = p.rng('blob', *key)
    edge = sum(np.cos(a * n + r.random() * 6.3) * (.5 + .5 * r.random()) / n for n in range(2, 9)) * .085 * rough
    return step(d, fill + edge, fill + edge - .03)


def relief(p: Paint, h: np.ndarray, k: float, by: float = 1.0) -> None:
    """Light from the upper left over a surface whose height is {@code h}."""
    p.lift((p.shift(h, -by, -by * .6) - p.shift(h, by, by * .6)) * k)


# --- Cloth ----------------------------------------------------------------------------------------------------------


class Draped(Solid):
    """A Solid with cloth on it whose paint is a sheet of blocks laid over the world. {@code sheet} names one (a picture of
    its own, written by whoever makes it), {@code lay} puts faces of it: exact corners, seen from both sides."""

    def __init__(self, *args, **kw):
        super().__init__(*args, **kw)
        self.sheets: dict[str, tuple[str, tuple[int, int]]] = {}
        self.laid: list[tuple] = []

    def sheet_(self, key: str, picture: str, blocks: tuple[int, int]) -> str:
        self.sheets[key] = (picture, blocks)
        return key

    def lay(self, key: str, q, both: bool = True, front: bool = True) -> None:
        """Corners: top left, bottom left, bottom right, top right, seen from its front."""
        m, t = self.stack[-1]
        q = [m @ np.array(c, float) + t for c in q]
        if front:
            self.laid.append((self.conds[-1], key, q))
        if both:                                                        # a triangle keeps its doubled corner last
            self.laid.append((self.conds[-1], key, [q[0], q[2], q[1], q[1]] if np.allclose(q[2], q[3]) else [q[3], q[2], q[1], q[0]]))

    def models(self, texture: str, size=None, free: bool = False) -> dict:
        out = super().models(texture, size, free)
        m = out[0, 0, 0]
        ns = texture.split(':')[0]
        m['loader'] = 'apoc_fx:kit'
        m['textures'].update({k: f'{ns}:block/{pic}' for k, (pic, _) in self.sheets.items()})
        m['textures']['particle'] = m['textures'][next(iter(self.sheets))]
        m['sheets'] = {k: list(b) for k, (_, b) in self.sheets.items()}
        for cond, key, q in self.laid:
            quad = {'texture': f'#{key}', 'points': [[num(c) for c in p] + uv for p, uv in zip(q, ([0, 0], [0, 16], [16, 16], [16, 0]))], 'ambientocclusion': False}
            spec = cond.spec()
            if not spec:
                m.setdefault('quads', []).append(quad)
                continue
            parts = m.setdefault('parts', [])
            part = next((a for a in parts if {k: v for k, v in a.items() if k in ('when', 'every')} == spec), None)
            if part is None:
                parts.append(part := dict(spec))
            part.setdefault('quads', []).append(quad)
        # Boxes, quads and parts in the order a reader expects.
        head = {k: v for k, v in m.items() if k not in ('elements', 'quads', 'parts')}
        out[0, 0, 0] = {**head, **{k: m[k] for k in ('elements', 'quads', 'parts') if k in m}}
        if any(b for b in getattr(self, 'holes', ())):
            out[0, 0, 0]['render_type'] = 'minecraft:cutout_mipped'
        return out

    def bounds(self):
        lo, hi = super().bounds()
        c = np.array([p for _, _, q in self.laid for p in q])
        return (np.minimum(lo, c.min(0)), np.maximum(hi, c.max(0))) if len(c) else (lo, hi)


def folds(p: Paint, key: str, soft: float = 13, body_: float = .08, deep: float = .3) -> np.ndarray:
    """Hanging folds: the same from top to bottom, so that cloths of one key go on into one another, with a little play."""
    h = noise(1, p.W, soft * SS, 'fold', key, octaves=3)
    h = np.broadcast_to(h, (p.H, p.W)) * (1 - body_) + p.cloud(soft * 1.2, 'play', octaves=3, stretch=7) * body_
    relief(p, h, deep, 1.4)
    p.lift((h - .5) * .05)
    return h


def cloth(bw: int, bh: int, key: str, colour: str, part: str = 'body', seam_: int = 64, age: float = .6, creases: int = 10, dye: float = .05, marks=None):
    """A hanging cloth. {@code part}: body, or its foot, its head or both (one block high)."""
    t = tone(colour, .9)
    above, below = part in ('foot',), part in ('head',)
    if part == 'both':
        above = below = True
    p = Paint(bw, bh + above + below, 'cloth', key, part).fill(t, .52)
    col = noise(1, p.W, 40 * SS, 'dye', key, octaves=2)
    p.lift((np.broadcast_to(col, (p.H, p.W)) - .5) * dye * 1.4)
    if part == 'body':
        p.lift((p.cloud(60, 'broad', octaves=2) - .5) * dye)
    folds(p, key)
    if seam_:
        line = p.every(seam_, 1.0, 'x', 0)
        p.lift(-line * .09)
        p.lift(np.maximum(p.every(seam_, .7, 'x', 1.5), p.every(seam_, .7, 'x', -1.5)) * .045)
        p.lift(-p.every(seam_, .8, 'x', 3.2) * p.every(2.4, 1.2, 'y') * .05 - p.every(seam_, .8, 'x', -3.2) * p.every(2.4, 1.2, 'y') * .05)
    r = p.rng('creases')
    lines = []
    for _ in range(int(creases * bw * bh / 16)):
        x, y, a, n = r.random() * p.w, r.random() * p.h, r.normal(1.57, .55), 9 + r.random() * 26
        lines.append([(x, y), (x + np.cos(a) * n * .5 + r.normal(0, 1.5), y + np.sin(a) * n * .5), (x + np.cos(a) * n, y + np.sin(a) * n)])
    if lines:
        c = p.draw(lambda d, at: [d.line([at(*q) for q in ln], fill=255, width=3, joint='curve') for ln in lines], .22)
        p.lift(-c * .07)
        p.lift(np.clip(p.shift(c, .8, .4) - c, 0, 1) * .05)
    # Rain draws the dirt down it; the columns are the same in every part.
    wet = step(noise(1, p.W, 9 * SS, 'wet', key, octaves=3), .5, .95)
    p.lay(GRIME, np.broadcast_to(wet, (p.H, p.W)) * (.12 + .16 * p.cloud(26, 'wet2', octaves=3, stretch=2.5)) * age, .8)
    p.lay(GRIME, p.patches(.14 * age, 26, 'stain', edge=.5) * .13, .6)
    whole = p.y, p.h
    if part != 'body':                                                  # from here on measured from the top of its own block
        p.y, p.h = p.y - above * 32, 32
    if part in ('foot', 'both'):
        n = p.cloud(9, 'mud', octaves=4)
        f = np.clip(p.y / p.h, 0, 1)
        p.lay(MUD, step(f + n * .5, .62, 1.35) * .75, .4 + n * .4)
        p.lay(MOSS, step(f + p.cloud(14, 'moss', octaves=4) * .55, 1.18, 1.36) * .6, .35)
    if part in ('head', 'both'):
        y = np.maximum(p.y, 0)
        pull = np.cos((p.x - 8) * np.pi / 8) * np.exp(-y / 9)
        relief(p, pull, .16)
        p.lift(-np.exp(-y / 2.6) * .13)
    if marks:
        marks(p, part)
    if part == 'body':
        return p
    p.y, p.h = whole
    return Strip(p, above * 32, 32)


class Strip:
    """Part of a sheet, cut out of a taller one so that its edges know what lies beyond them."""

    wrap = False, True

    def __init__(self, p: Paint, top: int, high: int):
        self.p, self.top, self.high = p, top, high

    def image(self, **kw):
        im = self.p.image(**kw)
        return im.crop((0, self.top, im.width, self.top + self.high))

    def maps(self, dark=None):
        out = [im.crop((0, self.top, im.width, self.top + self.high)) for im in self.p.maps(dark)]
        out[1].info['map'] = 1
        return tuple(out)


def eyelets(p: Paint, y: float, every: float = 16, at: float = 8) -> None:
    for x in np.arange(at, p.w, every):
        p.lay('#8d8564', p.disc(x, y, 1.35))
        p.lay('#23231f', p.disc(x, y, .7))


def biohazard(p: Paint, cx: float, cy: float, r: float, colour='#2c2b27', worn: float = .2) -> None:
    """The three-horned warning sign, {@code r} texels from its middle to a horn's tip."""
    m = np.zeros_like(p.x)
    ring = np.zeros_like(p.x)
    d0 = np.hypot(p.x - cx, p.y - cy)
    cut = np.zeros_like(p.x)
    for a in (-90, 30, 150):
        c, s_ = math.cos(math.radians(a)), math.sin(math.radians(a))
        outer = p.disc(cx + c * r * .52, cy + s_ * r * .52, r * .5, .3)
        inner = p.disc(cx + c * r * .68, cy + s_ * r * .68, r * .37, .3)
        m = np.maximum(m, outer * (1 - inner))
        ring = np.maximum(ring, inner)
        t = (p.x - cx) * c + (p.y - cy) * s_
        o = np.abs(-(p.x - cx) * s_ + (p.y - cy) * c)
        cut = np.maximum(cut, step(o, r * .05 + .3, r * .05) * step(t, 0, .1) * step(t, r * .34, r * .3))
        m = m * (1 - step(o, r * .09 + .3, r * .09) * step(t, r * .8, r * .84))
    m = m * (1 - np.maximum(cut, p.disc(cx, cy, r * .11, .3)))
    m = np.maximum(m, step(np.abs(d0 - r * .42), r * .075 + .25, r * .075) * ring)
    w = 1 - step(p.cloud(6, 'sign', octaves=3), 1 - worn, 1 - worn + .12) * .8
    p.lay(tone(colour) if isinstance(colour, str) else colour, m * w * .92, .5)


# --- Own materials ---------------------------------------------------------------------------------------------------


def _sack(key: str, colour: str) -> Paint:
    """Sandbag cloth: a coarse weave gone soft with wet and dust, paler where the sun and the rain got at it."""
    p = Paint(2, 2, 'sandbag', key).fill(tone(colour), .54)
    p.lift((p.cloud(26, 'broad', octaves=2) - .5) * .06)
    relief(p, p.cloud(9, 'dent', octaves=2), .1)
    p.lift((p.every(2, .9, 'y', .5) - .5) * .014)
    p.lay(GRIME, p.patches(.2, 19, 'damp', edge=.45) * .26, .8)
    p.lay(DUST, p.patches(.3, 16, 'dust', edge=.45) * .24, .9)
    return p


def _tape() -> Paint:
    """Galvanised tape that has lost its shine and rusts by the yard, not by the speck."""
    p = Paint(2, 2, 'tape').fill(Tone('#3a3b39', '#53534f', '#6e6d67', '#8a887f'), .5)
    p.lay(Tone('#38271f', '#5a3d2d', '#7a553c'), step(p.cloud(30, 'yards', octaves=2), .3, .75) * .8, .5)
    return p


def _shield(colour: str = '#5b6157') -> Paint:
    """Flat army paint over thick plate: quiet, chalked where the sun had it."""
    p = Paint(2, 2, 'shield').fill(tone(colour), .5)
    p.lift((p.cloud(30, 'broad', octaves=3) - .5) * .06)
    p.lay(DUST, p.patches(.3, 24, 'chalk', edge=.5) * .16, .7)
    p.lay(GRIME, p.patches(.2, 18, 'grime', edge=.5) * .3, .7)
    return p


def _mesh_wire() -> Paint:
    """Thick zinc wire, dull, brown where its coat has gone."""
    p = Paint(2, 2, 'mesh').fill(Tone('#373836', '#4f504b', '#6a6a62', '#87867b'), .42)
    p.lay(Tone('#3b2a22', '#573d30', '#7d5a45'), p.patches(.5, 30, 'gone', edge=.5) * .7, .45)
    return p


def _old_rust() -> Paint:
    """Rust that has had decades: dark, brown rather than orange, scaling off in plates, washed pale where water runs."""
    p = Paint(2, 2, 'old rust').fill(Tone('#2d211c', '#43302a', '#5d4234', '#775541', '#8d6d56'), .22 + .5 * Paint(2, 2, 'old rust', 'n').cloud(16, 'n', octaves=4))
    m = p.patches(.24, 13, 'scale', edge=.04)
    p.lay('#3b3532', m * .6)
    p.lift(np.clip(p.shift(m, -.7, -.7) - m, 0, 1) * .07 - np.clip(p.shift(m, .7, .7) - m, 0, 1) * .06)
    p.lay('#8c6248', p.patches(.12, 9, 'fresh', edge=.3) * .4)
    return p


def _sand(key: str) -> Paint:
    p = Paint(2, 2, 'spill', key).fill(Tone('#756a53', '#91846a', '#a89b7f', '#bdb196'), .5)
    p.lift((p.cloud(12, 'b', octaves=4) - .5) * .1)
    p.lift(p.spots('grain', count=60, size=(.3, .6)) * .05 - p.spots('grit', count=40, size=(.3, .7)) * .06)
    return p


STONE = Tone('#3f4240', '#5a5d58', '#777a72', '#94958a', '#b0afa1')


def quarry(p: Paint, size: float, deep: bool = False) -> Paint:
    """Broken stone thrown in a cage: blocks of all sizes with flat faces and blunt corners, each lit on its upper left,
    the gaps between them holes. {@code deep}: the ones behind, in the dark, no gaps."""
    r = p.rng('stones')
    nx, ny = round(p.w / size), round(p.h / size / .8)
    gx, gy = p.w / nx, p.h / ny
    pts = np.array([((i + .5 + (j % 2) * .5 + r.uniform(-.34, .34)) * gx, (j + .5 + r.uniform(-.3, .3)) * gy) for j in range(ny) for i in range(nx)])
    big = r.uniform(-size * .22, size * .2, len(pts))
    best, second, who = np.full(p.x.shape, 1e9), np.full(p.x.shape, 1e9), np.zeros(p.x.shape, int)
    offs = np.zeros((2, *p.x.shape))
    for i, (cx, cy) in enumerate(pts):
        dx, dy = (p.x - cx + p.w / 2) % p.w - p.w / 2, (p.y - cy + p.h / 2) % p.h - p.h / 2
        d = np.hypot(dx, dy * 1.18) * .55 + np.maximum(np.abs(dx), np.abs(dy) * 1.2) * .45 - big[i]
        near = d < best
        second = np.where(near, best, np.minimum(second, d))
        who, best = np.where(near, i, who), np.minimum(best, d)
        offs = np.where(near, np.stack([dx, dy]), offs)
    gap = second - best + (p.cloud(4, 'rough', octaves=3) - .5) * 1.1
    edge = size * .1                                                   # where a stone ends
    kind, lean, flat = r.random(len(pts)), r.uniform(-1, 1, (len(pts), 2)), r.uniform(.3, .7, len(pts))
    p.fill(STONE, np.clip(.44 + kind[who] * .22 + (p.cloud(7, 'grain', octaves=4) - .5) * .16, 0, 1))
    p.lay('#76705c', (kind[(who * 7) % len(pts)] > .72) * .35)          # some of another bed, browner
    # A face or two on each: which way it looks says how light it is; its rim rolls off into the gap.
    split = offs[0] * lean[who, 0] + offs[1] * (.4 + np.abs(lean[who, 1]))
    under = split > flat[who] * size * .3
    p.lift(np.where(under, -.075, .03) + step(np.abs(split - flat[who] * size * .3), .8, .1) * .04)
    p.lift(-(offs[0] * .4 + offs[1]) / size * .14)
    rim = step(gap, edge + size * .3, edge)
    p.lift(-rim * .1)
    if deep:
        p.lift(-step(gap, edge * 1.6, 0) * .1 - .1)
        p.lay('#37342e', .4)
        return p
    damp = step(p.cloud(26, 'damp', octaves=3), .5, .85)
    p.lay(MOSS, rim * damp * .6, .22)
    p.lay(DUST, step(-offs[1] / size, .12, .42) * (1 - rim) * .22, .7)
    p.lay('#6b4a37', p.runs('weep', count=7, length=(16, 50), width=(1.5, 4), soft=1) * .22)
    p.cut(step(gap, edge, edge - .3))
    return p


for _name, _colour in (('a', '#a69b7e'), ('b', '#978c70'), ('c', '#8c8570'), ('d', '#7e7f69')):
    materials.PLAIN.setdefault(f'sandbag_{_name}', lambda n=_name, c=_colour: Mat(lambda: _sack(n, c), edge=.035, grime=.55))
materials.PLAIN.setdefault('spill', lambda: Mat(lambda: _sand('s'), edge=.0, grime=.15))
materials.PLAIN.setdefault('stones', lambda: Mat(lambda: soil(Paint(2, 2, 'stone').fill(STONE, .56), 1.2), edge=.015, grime=.5))
materials.PLAIN.setdefault('wire', lambda: Mat(lambda: materials._steel(Tone('#3b3d3b', '#575955', '#75766f', '#92918a', '#aaa99f'), 'wire', .5, .22), edge=.0, grime=.2))
materials.PLAIN.setdefault('shield', lambda: Mat(_shield, edge=.05, grime=.45))
materials.PLAIN.setdefault('shield_trim', lambda: Mat(lambda: _shield('#474c45'), edge=.07, grime=.35))
materials.PLAIN.setdefault('mesh', lambda: Mat(_mesh_wire, edge=.0, grime=.15, ao=.2))
materials.PLAIN.setdefault('razor', lambda: Mat(_tape, edge=.0, grime=.1, ao=.45))
materials.PLAIN.setdefault('rust_old', lambda: Mat(_old_rust, edge=.05, grime=.3))
for _name, _colour in (('ochre', OCHRE), ('olive', OLIVE), ('desert', DESERT)):
    materials.PLAIN.setdefault(f'hung_{_name}', lambda c=_colour, n=_name: Mat(lambda: soil(folded(n, c), .8), edge=.05, grime=.5))


def folded(key: str, colour: str) -> Paint:
    p = Paint(2, 2, 'gathered', key).fill(tone(colour, .9), .52)
    folds(p, key, 7, .4, .3)
    return p


# --- Barriers ------------------------------------------------------------------------------------------------------


def barrier_row() -> Paint:
    """Two cast units of three blocks each, end to end: rows 0 to 20 are the upright face, 21 to 31 the slope below it."""
    p = concrete(6, 1, 'jersey row', form=None, age=.75)
    p.wrap = True
    y, x = p.y, p.x % 96
    face = p.box(-9, -9, 999, 20.4)
    wear = np.maximum(1 - p.patches(.27, 34, 'gone', edge=.05), 0) * (1 - .55 * step(p.cloud(15, 'thin', octaves=4), .58, .9))
    field = step(y, 2.6, 3) * step(y, 17.4, 17) * step(x, 5.6, 6) * step(x, 90.4, 90) * wear
    p.lay(tone('#a8863d'), field * .94, .5 + (p.cloud(26, 'sun', octaves=3) - .5) * .3)
    arrow = ((x + np.abs(y - 10) * .95) % 18) / 18
    p.lay(tone('#323334'), field * step(arrow, .47, .5) * step(arrow, 1, .97) * .95, .5)
    p.lift(np.clip(p.shift(field, -.7, -.7) - field, 0, 1) * .06)
    r = p.rng('row')
    p.lift(-p.spots('blow', count=70, size=(.35, .8)) * .13)            # bubbles the casting left
    for n, (at, long) in enumerate(((20, 17), (77, 12), (118, 18), (171, 15))):      # the lifting loops weep down it, and carry on over the slope
        for dx, k_ in ((-2.3, 1), (2.4, .7)):
            a = p.x - at - dx + (p.cloud(9, 'sway', n, octaves=2) - .5) * 2
            p.lay(RUST, step(np.abs(a), 1.5, .3) * step(y, long * k_ + 9, 2) * .62, .42)
    p.lay(GRIME, p.runs('rain', count=16, length=(6, 22), width=(2, 6), soft=1.4) * .3, .75)
    tyre = p.box(-9, 21.5, 999, 27, 2) * step(p.cloud(40, 'tyre', octaves=2, stretch=.2), .5, .72)
    p.lay('#33332f', tyre * step(p.cloud(3, 'rub', octaves=3, stretch=.15), .3, .8) * .55)        # where wheels rubbed along it
    p.lay('#8f8468', step(y + p.cloud(8, 'silt', octaves=3) * 9, 30, 38) * .75)
    damp = step(p.cloud(30, 'damp', octaves=3), .5, .8)
    p.lay(MOSS, damp * step(y + p.cloud(5, 'moss', octaves=4) * 10, 30.5, 34.5) * .7, .24 + p.cloud(3, 'm2', octaves=2) * .3)
    for n, at in enumerate((58, 140)):                                  # cracked right through where it was dropped
        p.lift(-p.crack(at, 0, 22, 88 + n * 14, 'drop', n, width=.7, wander=.5) * .24)
    p.lift(-p.box(-9, 20, 999, 21) * .05)
    return p


@makes('jersey_barrier')
def jersey_barrier(k):
    s = Solid('jersey_barrier', along='x')
    row_ = barrier_row()
    PROFILE = [(5, 5.4), (11, 5.4), (9.7, 15), (6.3, 15)]
    for x0, x1 in ((0, 4.6), (11.4, 16)):                               # the gap at the foot, for rain and forks
        s.box((x0, 0, 2.5), (x1, 1.7, 13.5), 'concrete', skip=('west', 'east', 'up'))
        s.box((x0 if x0 else 4.5, 0, 2.6), (x1 if not x0 else 11.5, 1.65, 13.4), 'concrete', only=('east' if not x0 else 'west',))
    prism(s, 'x', [(2.5, 1.7), (13.5, 1.7), (13.5, 2.6), (11, 5.4), (5, 5.4), (2.5, 2.6)], 0, 16, 'concrete', skip=(2, 3, 4), row=True)
    prism(s, 'x', PROFILE, 0, 16, 'concrete', skip=(0, 1, 3), row=True)
    for n in range(6):                                                  # each block its own piece of the row; the far side has it the other way about
        with s.only(every=('x', 6, n)):
            for z0, z1, at in ((5, 6.3, (5 - n) * 32), (11, 9.7, (n * 32 + 96) % 192)):
                far = z0 > 8
                q = [(16, 15, z1), (16, 5.4, z0), (0, 5.4, z0), (0, 15, z1)]
                low = [(16, 5.4, z0), (16, 2.6, 13.5 if far else 2.5), (0, 2.6, 13.5 if far else 2.5), (0, 5.4, z0)]
                for face, y in ((q, 0), (low, 21)):
                    face = [face[3], face[2], face[1], face[0]] if far else face
                    s.quad(face, 'concrete', lambda p, at=at, y=y: setattr(p, 'lab', row_.crop(at, y, p.w, p.h).lab))
    for side, x in (('west', 0), ('east', 16)):
        with s.only(**{side: False}):
            s.box((min(x, 11.4) if x else 0, 0, 2.5), (x if x else 4.6, 1.7, 13.5), 'concrete', only=(side,))
            way = 1 if x else -1
            for y in (6.6, 11.6):                                       # the loops that hook one to the next
                s.tube([(x, y, 7), (x + way * 1.7, y, 7.3), (x + way * 1.7, y, 8.7), (x, y, 9)], .32, 'rust_old', sides=3)
    with s.only(every=('x', 3), west=True):                             # where one ends and the next begins
        prism(s, 'x', [(4.9, 5.3), (11.1, 5.3), (9.8, 15.1), (6.2, 15.1)], -.3, .3, 'flat:#50514c', skip=(0, 4, 5))
        prism(s, 'x', [(2.4, 1.7), (13.6, 1.7), (13.6, 2.6), (11.1, 5.45), (4.9, 5.45), (2.4, 2.6)], -.3, .3, 'flat:#50514c', skip=(0, 3, 6, 7))
    with s.only(every=('x', 6, 1)):                                     # a corner knocked off, its steel bare
        def chip(p):
            m = blob(p, 'chip', rough=1.6)
            p.fill(CONCRETE, .3 + p.cloud(3, 'c', octaves=3) * .45)
            p.lift(p.spots('stone', count=9, size=(.5, 1)) * .1)
            p.lift(-np.clip(m - p.shift(m, 1.2, 1.4), 0, 1) * .22)
            p.lift(np.clip(m - p.shift(m, -.9, -.9), 0, 1) * .12)
            p.cut(1 - m)
        decal(s, [(12.6, 15.05, 6.17), (12.6, 9.6, 5.43), (5.6, 9.6, 5.43), (5.6, 15.05, 6.17)], 'concrete', chip)
        s.tube([(11.4, 14, 6.2), (9.6, 13.4, 5.2), (8.4, 12, 5.5)], .28, 'rust_old', sides=3)
        s.tube([(10.8, 11.6, 5.7), (9, 11.9, 4.7), (7.2, 11.2, 5.4)], .28, 'rust_old', sides=3)
    with s.only(every=('x', 3, 0)):
        for x in (3.4, 12.6):
            s.tube([(x - 1.3, 14.9, 8), (x - 1.3, 16.3, 8), (x + 1.3, 16.3, 8), (x + 1.3, 14.9, 8)], .35, 'rust_old')
    with s.only(every=('x', 6, 2)):                                     # grass where the sweepings gather against it
        tuft(s, 12.6, 0, 2.3, 5.2, 5.4, 11)
        tuft(s, 8.2, 0, 1.9, 3.2, 4, 12)
        tuft(s, 5, 0, 13.6, 4.4, 5, 13)
    with s.only(every=('x', 6, 5)):
        tuft(s, 3.4, 0, 2.2, 4.2, 5, 14)
        tuft(s, 11.4, 0, 13.9, 5.6, 5.6, 15)
    k.prop('jersey_barrier', s)
    k.show('jersey row', *[('jersey_barrier[facing=north]', x, 0, 0) for x in range(7)])


def coil(s: Solid, turns: int, n: int, mid, r, x0: float, x1: float, start: float = 0.0, way: int = 1) -> list:
    """The points of a coil along x about (y, z); {@code r(turn)}: how wide it is there (turn 0 and the last alike, so that
    blocks join)."""
    pts = []
    for i in range(turns * n + 1):
        a, f = start + way * 2 * math.pi * i / n, i / n
        pts.append((x0 + (x1 - x0) * i / (turns * n), mid[0] + r(f) * math.sin(a), mid[1] + r(f) * math.cos(a)))
    return pts


def tape(p):
    """Razor tape lying along the face's height: a flat core with a pair of barbs to each side every hand's breadth."""
    c, n = p.w / 2, max(1, round(p.h / 6))
    gap, rim = p.h / n, c - .5
    barbs = p.draw(lambda d, at: [d.polygon([at(c + q * u, (i + .5) * gap + v) for u, v in ((.4, -1.5), (rim, -2.5), (rim, -1.3), (1.6, -.1), (1.6, .1), (rim, 1.3), (rim, 2.5), (.4, 1.5))], fill=255)
                                  for i in range(n) for q in (-1, 1)])
    core = step(np.abs(p.x - c), 1.15, .95)
    p.lift(barbs * (1 - core) * .11 - core * step(p.x - c, .1, .6) * .07)
    p.cut(1 - np.maximum(barbs, core))


def razor(s: Solid, pts, wide: float = 1.0, core: float = .27, mid=None) -> None:
    """Tape through the points: its barbed flat, and across that the thickness of its core, so that it is seen from every
    side. {@code mid}: what (y, z) it winds about."""
    for a, b in zip(pts, pts[1:]):
        a, b = np.array(a, float), np.array(b, float)
        m, t = (a + b) / 2, (b - a) / np.linalg.norm(b - a)
        out = m - np.array((m[0], *mid)) if mid else np.array((0, 1., 0))
        out = out - t * (out @ t)
        out /= np.linalg.norm(out)
        across = np.cross(t, out)
        u, w = across * .8 + out * .6, out * .8 - across * .6
        s.quad([a - u * wide, b - u * wide, b + u * wide, a + u * wide], 'razor', tape, both=True, detail=2)
        s.quad([a - w * core, b - w * core, b + w * core, a + w * core], 'razor', both=True, detail=2)


@makes('razor_wire')
def razor_wire(k):
    s = Solid('razor_wire', dirt=.2, along='x')
    # The loops lean and are not all of a size; every third goes on into the next block's first. A slacker coil lies inside.
    mid = (6.9, 8)
    razor(s, coil(s, 3, 11, mid, lambda f: 6.5 + .45 * math.sin(f * 4 * math.pi / 3) - .4 * math.sin(f * 2 * math.pi / 3), 0, 16), 1.0, mid=mid)
    low = (4.4, 8.7)
    razor(s, coil(s, 2, 8, low, lambda f: 3.9 + .4 * math.sin(f * math.pi), 0, 16, 1.3, -1), .9, .22, low)
    s.tube([(0, 13.2, 8.2), (5.3, 12.9, 7.8), (10.6, 13.3, 8.3), (16, 13.2, 8.2)], .2, 'razor', sides=3, ends=False)

    def picket(x, lean):                                                # an angle-iron stake, the wire twisted round it
        with s.turned(('z', lean, (x, 0, 8)), ('x', -3, (x, 0, 8))):
            s.box((x - .75, 0, 7.7), (x + .75, 16.6, 8.05), 'rust_old', on={'north': lambda p: [p.lay('#1d1a18', p.disc(p.w / 2, y, .6, .2)) for y in range(5, 28, 7)]})
            s.box((x + .4, 0, 8.05), (x + .75, 16.6, 9.1), 'rust_old')
            for y in (4.2, 12.6):
                s.tube([(x - .95, y, 7.4), (x + .95, y + .3, 7.4), (x + .95, y + .5, 9.2), (x - .95, y + .7, 9.2), (x - .95, y + .9, 7.4)], .2, 'razor', sides=3)
    for side, x, way in (('west', 1.3, 1), ('east', 14.7, -1)):
        with s.only(**{side: False}):
            picket(x, 7 * way)
            e = x - way * 1.2                                           # the cut end springs out past it
            razor(s, [(x, 12.4, 7.4), (e - way * 1.4, 11.2, 5.6), (e - way * 2.4, 8.4, 4.8), (e - way * 1.6, 5.6, 5.6)], .9)
    with s.only(every=('x', 4, 0), west=True, east=True):
        picket(8.3, -3)
    with s.only(every=('x', 4, 1)):                                     # a sleeve it once tore off somebody, in two strips
        rag = 'cloth:#6b6558'
        s.quad([(9.1, 13.4, 8.1), (9.4, 11.2, 6.9), (7.2, 11.5, 6.5), (7.6, 13.4, 7.9)], rag, both=True)
        s.quad([(9.4, 11.2, 6.9), (10.4, 6.1, 6.6), (8.7, 6.4, 6.1), (8.2, 11.35, 6.7)], rag, tatters, both=True)
        s.quad([(8.2, 11.35, 6.7), (7.4, 7.6, 5.7), (5.9, 8, 5.6), (7.2, 11.5, 6.5)], rag, tatters, both=True)
    k.prop('razor_wire', s)


def tatters(p):
    """A cloth's lower end torn to strips."""
    edge = p.h * .45 + p.h * .5 * np.abs(((p.x / p.w * 2.5 + .3) % 1) * 2 - 1) + (p.cloud(3, 'torn', octaves=2) - .5) * 5
    p.lift(np.cos(p.x * 1.4) * .04)
    p.lay(GRIME, step(p.y / p.h, .4, 1) * .4, .6)
    p.cut(step(p.y, edge - .3, edge + .3))


def beam(s: Solid, lo: float, hi: float, at=(0, 0), deep: float = 2.9, wide: float = 2.9, t: float = .6, material='rust_old', on=None, flange=None) -> None:
    """A rolled steel beam along y: a web with a flange at either side, at (x, z)."""
    x, z = at
    s.box((x - deep / 2 + t, lo, z - t / 2), (x + deep / 2 - t, hi, z + t / 2), material, only=('north', 'south', 'up', 'down'), on=on)
    for a, b in ((x - deep / 2, x - deep / 2 + t), (x + deep / 2 - t, x + deep / 2)):
        s.box((a, lo, z - wide / 2), (b, hi, z + wide / 2), material, on=flange)


@makes('czech_hedgehog')
def czech_hedgehog(k):
    s = Solid('czech_hedgehog', dirt=.8)
    # Three beams square to one another, stood on their corner; each passes the others a beam's depth off, as they do.
    stand = lambda s: s.turned(('y', 45, (0, 0, 0)), ('z', math.degrees(math.atan(math.sqrt(2))), (0, 0, 0)), ('y', 17, (0, 0, 0)), move=(8, 8.1, 8))
    d, long = 1.5, 13.6

    def white(p, tip):                                                  # whitewashed ends, so that drivers see them; most of it gone
        y = p.y if tip > 0 else p.h - p.y
        n = p.cloud(7, 'wash', octaves=4)
        p.lay(tone('#a29e8d'), step(y + (n - .5) * 5, 11.6, 11) * (1 - p.patches(.38, 6, 'gone')) * .88, .45 + (n - .5) * .5)
    old = lambda tip: {f: (lambda p, f=f: (white(p, tip), weep(p, (2, 5), 14, (6, 14), strength=.3))) for f in ('north', 'south', 'east', 'west')}
    seen = {'x': (('z', -90, (0, 0, 0)),), 'y': (), 'z': (('x', 90, (0, 0, 0)),)}
    with stand(s):
        for axis, off in (('y', (d, 0, -d)), ('x', (0, -d, d)), ('z', (-d, d, 0))):
            with s.turned(*seen[axis], move=off):
                beam(s, -long, long, material='rust_old', flange=old(1 if axis != 'x' else -1), on={f: (lambda p: (bolts(p, 1.4, 5, r=.7, box=(0, p.h / 2 - 8, p.w, p.h / 2 + 8)))) for f in ('north', 'south')})
        # Gusset plates where they meet, welded along their edges, and the bolts through them.
        weld = lambda p: (p.lift(np.clip(1 - np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)) / 1.3, 0, 1) * (.06 + .1 * p.cloud(2, 'bead', octaves=2))), bolts(p, 3, 6, r=1))
        for lo, hi in (((-3.3, -3.3, -.05), (3.3, 3.3, .55)), ((-.3, -3.5, -3.5), (.3, 3.5, 3.5)), ((-3.4, -.3, -3.4), (3.4, .3, 3.4))):
            s.box(lo, hi, 'steel', on=weld)
        for at in ((2.1, 2.1), (-2.1, 2.1), (2.1, -2.1)):
            s.cyl('z', at, .65, -.9, 1.3, 'rust_old', sides=6)
    m = np.eye(3)
    with stand(s):
        m, t = s.stack[-1]
    for axis, off in (('y', (d, 0, -d)), ('x', (0, -d, d)), ('z', (-d, d, 0))):
        e = np.eye(3)['xyz'.index(axis)]
        a, b = (m @ (np.array(off) + e * way * long) + t for way in (1, -1))
        x, y, z = a if a[1] < b[1] else b
        with s.turned(('y', 23 * 'xyz'.index(axis) + 10, (x, 0, z))):   # a plate under each foot, sunk in the dirt
            s.box((x - 2.3, 0, z - 2.3), (x + 2.3, .55, z + 2.3), 'rust_old', on={'up': lambda p: bolts(p, 1.6, r=.8)}, skip=('down',))

    # A strip of red cloth knotted round one arm, as they were marked for the drivers.
    arms = []
    for axis, off in (('y', (d, 0, -d)), ('x', (0, -d, d)), ('z', (-d, d, 0))):
        e = np.eye(3)['xyz'.index(axis)]
        for way in (1, -1):
            q = m @ (np.array(off) + e * way * long) + t
            if q[1] > 10:
                arms.append((q[2], axis, off, way))
    _, axis, off, way = min(arms)
    with stand(s), s.turned(*seen[axis], move=off):
        up_ = 1 if (s.stack[-1][0] @ np.array((0, 1, 0)))[1] > 0 else -1
        s.box((-1.75, up_ * 6.4 - .8, -1.75), (1.75, up_ * 6.4 + .8, 1.75), 'cloth:#6e443b', only=SIDES_, on=lambda p: p.lift(np.cos(p.y * 2 + p.x * .3) * .05))
        c = s.stack[-1][0] @ np.array((0, up_ * 6.4, 0)) + s.stack[-1][1]
    for dx, l, w in ((-.4, 6.6, 1.5), (.9, 4.6, 1.2)):
        x, y, z = c + np.array((dx, -.2, -2.3 + dx * .2))
        s.quad([(x + w, y, z + .4), (x + w * .7, y - l * .5, z - .3), (x - w * .8, y - l * .5, z - .5), (x - w * .7, y, z + .4)], 'cloth:#6e443b', both=True)
        s.quad([(x + w * .7, y - l * .5, z - .3), (x + w * 1.3, y - l, z), (x - w * .9, y - l, z - .1), (x - w * .8, y - l * .5, z - .5)], 'cloth:#6e443b', tatters, both=True)
    k.prop('czech_hedgehog', s)


# --- Sandbags ------------------------------------------------------------------------------------------------------


BAG = 32 / 3                                                            # three bags to two blocks, so that the joints of a course lie on the bags below
KINDS = ('sandbag_a', 'sandbag_b', 'sandbag_a', 'sandbag_c', 'sandbag_b', 'sandbag_a', 'sandbag_d')
# The outer half of a filled bag from the heart of the wall out (1): under it, its belly, its shoulder, its back.
HALF = [(0, -.5), (.84, -.5), (1, -.14), (.9, .24), (.52, .5), (0, .12)]


def stitched(p, inner: bool, side: int) -> None:
    """The end of a sack: gathered folds running in from its sewn mouth, whose seam goes round it."""
    r = p.rng('gather', side)
    for _ in range(3):
        y = r.random() * p.h
        p.lift(-p.draw(lambda d, at: d.line([at(0 if inner else p.w, y), at(p.w * .5, y + r.normal(0, 1.4))], fill=255, width=2), .25) * .07)
    x = p.w * (.42 if inner else .58)
    p.lift(-p.box(x - .5, -9, x + .5, 99, .3) * .1)


def halfbag(s: Solid, x0, x1, y0, y1, zi, zo, material, top=False, slump=0.0, tilt=0.0, ends=(None, None), seed=0, shut=False, under=False) -> None:
    """A bag of a wall lying along x, from the heart of the wall {@code zi} out to {@code zo}; only its outside is drawn.
    {@code ends}: the side of the row on which its end shows, west and east, and with it its underside and, as it narrows
    there, all of its back; {@code shut}, {@code under}: both ends, the underside show anyhow. Two that lie back to back must
    have the same x, y, slump and tilt: their backs meet at the heart."""
    way, w, h, c = (1 if zo > zi else -1), abs(zo - zi), y1 - y0, (y0 + y1) / 2
    e = 1.7
    cuts = [(x0 + .05, .66, 0), (x0 + e, .98, 0), (x1 - e, 1, 0), (x1 - .05, .68, 0)]
    if slump:
        cuts.insert(2, ((x0 + x1) / 2, 1.02, -slump * h))
    n = len(HALF)                                                       # each ring the last one's shape made smaller, so that the faces between lie flat
    rings = [[(x, c + b * h * k - (1 - k) * h * .1 + d, zi + way * a * w * k) for a, b in HALF] for x, k, d in cuts]
    skip = [n - 1] + ([] if under else [0]) + ([] if top else [n - 2])
    last = len(cuts) - 2

    def paint(p, span, side):
        if span in (0, last) and (span == 0) == (seed % 2 == 0):
            stitched(p, (span == 0) == (way < 0), side)
        if side == n - 2:                                               # the crease between it and the one behind
            p.lift(-step(p.h - p.y, 2.2, .3) * .13)
        if side == 2 and not span % 2 and seed % 3 == 0:                # a dent where the next one was thrown on it
            p.lift(-step(np.hypot(p.x - p.w / 2, (p.y - p.h * .3) * 2), 5, 1) * .05)
    with s.turned(('z', tilt, ((x0 + x1) / 2, c, zi))):
        loft(s, rings, material, paint, skip, (shut, shut))
        first = len(s.hulls) - 1
        for ring, by, side in ((rings[0], rings[1], ends[0]), (rings[-1], rings[-2], ends[1])):
            if side:
                loops = [ring, [ring[-2], ring[-1], by[-1], by[-2]], *([a[0], a[1], b[1], b[0]] for a, b in zip(rings, rings[1:]))]
                drop = [i for i, no in enumerate((shut, top, *[under] * (len(rings) - 1))) if no]
                with s.only(**{side: False}):
                    body(s, loops, material, skip=drop, inner=[(sum(p[0] for p in q) / len(q) if i else (ring[0][0] + by[0][0]) / 2, c, zi + way * w * .4) for i, q in enumerate(loops)])
                    for p in s.patches[len(drop) - len(loops):]:
                        p.hull = first
                    s.hulls.pop()


def mouth(s: Solid, x: float, y: float, z: float, material) -> None:
    """The tied neck of a bag laid end on, to the north: drawn in under its cord and splayed again beyond it."""
    def gathered(p):
        a, d = np.arctan2(p.y - p.h / 2, p.x - p.w / 2), np.hypot(p.x - p.w / 2, p.y - p.h / 2) / p.w * 2
        p.lift(np.cos(a * 5 + 1) * .09 * d - step(d, .7, .1) * .2 - .03)
    s.cyl('z', (x, y), .95, z - .5, z + .5, material, sides=5, r2=.5, cap=gathered, caps=(True, False), phase=x % 1)


def course(s: Solid, y0: float, y1: float, z0: float, z1: float, odd: int, seed: int, top: bool = False, gone: bool = False, over: bool = False) -> None:
    """One layer of bags, two deep: the joints of each half a bag on from the last, one laid end on where the wall ends.
    {@code top}: it is seen from above, into the joints between its bags too; {@code gone}: a bag of it has burst or been
    thrown off; {@code over}: its bag that reaches into the next block is seen from above, where one of that block's is gone."""
    r = np.random.default_rng(100 + seed)
    heart = (z0 + z1) / 2

    def lay(x0, x1, n, ends=(None, None)):
        bare = top or over and n == 1
        first = None
        for i, zo in enumerate((z0, z1)):
            j = r.uniform(-1, 1, 6)
            first = j if first is None else first                       # two back to back lie alike, so that nothing gapes between them
            j[[0, 1, 2, 4]] = first[[0, 1, 2, 4]]
            if gone and n == 0:                                         # its neighbour behind is seen from this side as well
                if i:
                    bag(s, x0 + .1, x1 - .1, y0 - .12, y1 + .1, heart + .2, zo, KINDS[(seed * 3 + 5) % 7], section=LOW, sag=.3, creases=False, tilt=j[4] * 1.7, under=True)
                continue
            halfbag(s, x0 + j[0] * .12, x1 + j[1] * .12, y0 - .12, y1 + .1 + j[2] * (.35 if top else .12), heart, zo + (j[3] * .45 - .1) * (-1 if i == 0 else 1),
                    KINDS[(seed * 3 + n * 2 + i * 5) % 7], bare, .16 if top else 0, j[4] * 1.7, ends, seed + n + i, bare, gone or top and n == 1)

    def header(x0, x1):
        with s.turned(('y', 90, ((x0 + x1) / 2, 0, heart))):            # end on: its tied mouth to the front
            c, w, l = (x0 + x1) / 2, (x1 - x0) / 2, (z1 - z0) / 2
            bag(s, c - l + .1, c + l - .1, y0 - .1, y1 + .05, heart - w, heart + w, KINDS[(seed * 3 + 1) % 7], section=LOW, tilt=r.uniform(-1, 1), creases=False, under=True)
        mouth(s, (x0 + x1) / 2, (y0 + y1) / 2 - .1, z0 + .1, KINDS[(seed * 3 + 1) % 7])
    with s.only(every=('x', 2, odd)):
        lay(0, BAG, 0, ('west', None))
        with s.only(east=True):
            lay(BAG, BAG * 2, 1)
        with s.only(east=False):
            header(BAG + .05, 15.95)
    with s.only(every=('x', 2, 1 - odd)):
        lay(16 - BAG, 16, 2, (None, 'east'))
        with s.only(west=False):
            header(.05, 16 - BAG - .05)


LOW = [(-.8, -.5), (-1, -.1), (-.8, .3), (-.35, .5), (.35, .5), (.8, .3), (1, -.1), (.8, -.5)]


def sandbags(layers: int, damaged: bool) -> Solid:
    s = Solid(f'sandbag_{layers}{"_damaged" if damaged else ""}', along='x')
    s.alike = ('layers',)                                               # where the wall steps down both of its parts end
    high = (5, 10, 14.5)[layers - 1]
    n = layers * 2
    for c in range(n):
        course(s, high * c / n, high * (c + 1) / n, 2 + c * .22, 14 - c * .22, c % 2, c, c >= n - 1 - damaged, damaged and c == n - 1, c == n - 2)
    # The dark between the bags: a core that leans in with them, just behind their drawn-in ends.
    up, z, zt = high - (high / n) * (1.6 if damaged else .7), 3.85, 3.85 + .145 * n
    dark = lambda *q: s.quad(q, 'flat:#574f3e', name='core')
    for x0, x1, where in ((1.7, 14.3, {}), (0, 1.7, {'west': True}), (14.3, 16, {'east': True})):
        with s.only(**where):
            dark((x1, up, zt), (x1, 0, z), (x0, 0, z), (x0, up, zt))
            dark((x0, up, 16 - zt), (x0, 0, 16 - z), (x1, 0, 16 - z), (x1, up, 16 - zt))
            dark((x0, up, zt), (x0, up, 16 - zt), (x1, up, 16 - zt), (x1, up, zt))
    with s.only(west=False):
        dark((1.7, up, zt), (1.7, 0, z), (1.7, 0, 16 - z), (1.7, up, 16 - zt))
    with s.only(east=False):
        dark((14.3, up, 16 - zt), (14.3, 0, 16 - z), (14.3, 0, z), (14.3, up, zt))
    if not damaged:                                                     # a damaged one's core is lower: over it one sees the end of this one's
        lo, zl = high - high / n * 1.7, 3.85 + .145 * n * (high - high / n * 1.7) / up
        with s.only(west=True):
            dark((.75, up, zt), (.75, lo, zl), (.75, lo, 16 - zl), (.75, up, 16 - zt))
        with s.only(east=True):
            dark((15.25, up, 16 - zt), (15.25, lo, 16 - zl), (15.25, lo, zl), (15.25, up, zt))
    else:
        top, low = high, high * (n - 1) / n
        with s.only(every=('x', 2, 1)):                                 # the bag that burst hangs empty over the edge; what was in it ran down and lies in a fan
            z0 = 2 + (n - 1) * .22
            def empty(p, end=False):
                relief(p, p.cloud(13, 'slump', octaves=2, stretch=1.4), .12, 1.2)
                if end:                                                 # split along its seam: one lip hangs lower than the other
                    e = p.x / p.w
                    p.cut(step(p.y / p.h + (p.cloud(5, 'rip', octaves=3) - .5) * .22, .62 + .34 * step(e, .55, .3), .66 + .34 * step(e, .55, .3)))
                    p.lift(-p.box(p.w * .44, p.h * .3, p.w * .5, p.h, 1) * .12)
            over = [(low + 1.05, z0 + 4.2, 3.4, 9.2), (low + .95, z0 + .6, 2.6, 10.2), (low - .2, z0 - .75, 2.9, 10), (max(.12, low - 4.4), z0 - (1.05 if low > 4 else 2.6), 3.8, 9.1)]
            for (y1, z1_, a1, b1), (y0_, z0_, a0, b0) in zip(over, over[1:]):
                s.quad([(b1, y1, z1_), (b0, y0_, z0_), (a0, y0_, z0_), (a1, y1, z1_)], 'sandbag_b', lambda p, e=y0_ < low - 1: empty(p, e), both=True)
        with s.only(every=('x', 2, 0)):
            h, z = 1.3 + layers * .6, 3.0
            play = np.random.default_rng(layers).uniform(.8, 1.16, 7)
            ring = lambda k_, y, dx=0: [(6 + dx + math.cos(a) * (8.2 + layers * .3) * k_ * q, y, z - math.sin(a) * (4.4 + layers * .7) * k_ * q) for a, q in zip(np.linspace(0, math.pi, 7), play)]
            loft(s, [ring(1, 0), ring(.74, h * .3, .3), ring(.34, h * .78, .7), ring(.12, h, .8)], 'spill', caps=(False, True))
    return s


@makes('sandbag')
def sandbag(k):
    looks = {f'damaged={str(d).lower()},layers={n}': sandbags(n, d) for d in (False, True) for n in (1, 2, 3)}
    k.states('sandbag', looks, item='damaged=false,layers=2', models={key: f'sandbag_{key[-1]}' + ('_damaged' if 'true' in key else '') for key in looks})
    k.show('sandbag end', *[(f'sandbag[damaged={"true" if x == 3 else "false"},facing=north,layers={n}]', x, 0, 0) for x, n in enumerate((1, 2, 3, 3, 2))])


# --- Gabions -------------------------------------------------------------------------------------------------------


def stone(s: Solid, c, r, seed: int, high: float, n: int = 6, material='stones') -> None:
    """A stone sticking out of a face of the xy plane towards -z (turn it to where it goes): its foot at z = 0."""
    g = np.random.default_rng(seed)
    a = np.sort((np.arange(n) + g.uniform(-.34, .34, n)) / n * 2 * math.pi)
    k = g.uniform(.78, 1.14, n)
    foot = [(c[0] + math.cos(t) * r[0] * q, c[1] + math.sin(t) * r[1] * q, 0) for t, q in zip(a, k)]
    cx, cy = c[0] + g.uniform(-.5, .5), c[1] + g.uniform(-.5, .5)
    head = [(cx + (x - cx) * .66, cy + (y - cy) * .66, -high) for x, y, _ in foot]
    body(s, [head] + [[foot[i], foot[(i + 1) % n], head[(i + 1) % n], head[i]] for i in range(n)] + [foot], material, skip=(n + 1,),
         on=lambda p, light=(g.random() - .35) * .1: p.lift(light))


@makes('gabion_barrier')
def gabion_barrier(k):
    """A cage of welded wire filled with quarry stone. The stones are two sheets, one behind the other, open between the
    stones: what is dark in the gaps is really further in."""
    s = Draped('gabion_barrier', along='xy')
    s.holes = (True,)
    front = quarry(Paint(4, 4, 'gabion front'), 15)
    back = quarry(Paint(4, 4, 'gabion back'), 13, deep=True)
    k.picture('textures/block/gabion_barrier_stones.png', front)
    k.picture('textures/block/gabion_barrier_deep.png', back)
    s.sheet_('stones', 'gabion_barrier_stones', (4, 4))
    s.sheet_('deep', 'gabion_barrier_deep', (4, 4))

    def mesh(p):
        """Four wires to the block each way, welded where they cross, the upright ones behind."""
        up, over = (np.max([step(np.abs(q % 32 - at), .55, .45) for at in (3.5, 11.5, 19.5, 27.5)], 0) for q in (p.x, p.y))
        p.lift(-up * (1 - over) * .05 + over * .05)
        p.lift(-np.clip(p.shift(over, 0, 1) - over, 0, 1) * up * .1)
        p.cut(1 - np.maximum(up, over))

    def wall(turns=()):
        with s.turned(*turns):
            s.lay('stones', [(16, 16, 1.1), (16, 0, 1.1), (0, 0, 1.1), (0, 16, 1.1)])                   # from behind too: at a corner one looks along it
            s.lay('deep', [(16, 16, 2.6), (16, 0, 2.6), (0, 0, 2.6), (0, 16, 2.6)], both=False)
            s.quad([(16, 16, .3), (16, 0, .3), (0, 0, .3), (0, 16, .3)], 'mesh', mesh)
    wall()
    wall((('y', 180, (8, 8, 8)),))
    for side, turn in (('east', -90), ('west', 90)):
        with s.only(**{side: False}):
            wall((('y', turn, (8, 8, 8)),))
    with s.only(up=False):
        s.lay('stones', [(0, 14.5, 0), (0, 14.5, 16), (16, 14.5, 16), (16, 14.5, 0)])
        s.lay('deep', [(0, 13.2, 0), (0, 13.2, 16), (16, 13.2, 16), (16, 13.2, 0)], both=False)
        s.quad([(0, 15.7, 0), (0, 15.7, 16), (16, 15.7, 16), (16, 15.7, 0)], 'mesh', mesh)
        for n, spots in enumerate((((4.2, 4.4, 2.9, 2.4), (11.8, 10.6, 2.6, 3)), ((9.4, 5.6, 3.2, 2.5), (3, 12.2, 2.3, 2)), ((6, 9.6, 2.7, 3.1), (13, 4.2, 2.2, 2.3)))):
            with s.only(every=('x', 3, n)):                             # a few that lie proud, up against the lid
                for i, (x, z, a, b) in enumerate(spots):
                    with s.turned(('x', 90, (0, 0, 0)), move=(0, 14.4, 0)):
                        stone(s, (x, z), (a, b), 70 + n * 5 + i, 1.1, 7)
        for z in (.35, 15.65):
            s.tube([(0, 15.6, z), (16, 15.6, z)], .34, 'rust_old', ends=False)
        with s.only(every=('x', 3, 0)):
            tuft(s, 5, 14.6, 10, 6.4, 7, 1)
        with s.only(every=('x', 3, 2)):
            tuft(s, 11, 14.6, 5, 5, 6, 2)
    with s.only(down=False):
        for z in (.35, 15.65):
            s.tube([(0, .4, z), (16, .4, z)], .34, 'rust_old', ends=False)
    for side, x in (('west', .35), ('east', 15.65)):
        with s.only(**{side: False}):
            for z in (.35, 15.65):
                s.tube([(x, 0, z), (x, 16, z)], .62, 'rust_old', ends=False)
            for y, part in ((15.6, {'up': False}), (.4, {'down': False})):
                with s.only(**part):
                    s.tube([(x, y, 0), (x, y, 16)], .48, 'rust_old', ends=False)

    def spiral(p):                                                      # two baskets laced together with a coil of wire
        m = step(np.abs((p.y * .9 + p.x * 1.6) % 4 - 2), 1.0, .7)
        p.lift(m * .05)
        p.cut(1 - m)
    with s.only(every=('x', 2), west=True):
        for z, a in ((-.08, 1), (16.08, -1)):
            s.quad([(a * .8, 16, z), (a * .8, 0, z), (-a * .8, 0, z), (-a * .8, 16, z)], 'rust_old', spiral)
    k.prop('gabion_barrier', s)


def tuft(s: Solid, x, y, z, high, wide, seed: int, colour: str = 'leaf') -> None:
    """Grass that found a place to grow: two sheets of blades crossing."""
    def blades(p, n):
        r = p.rng('blades', seed, n)
        at_ = [(p.w * (.5 + (i / 10 - .5) * .5), p.w * (.5 + (i / 10 - .5) * .98 + r.normal(0, .05)), p.h * (.5 * abs(i / 10 - .5) * 2 + .3 * r.random())) for i in range(11)]
        m = p.draw(lambda d, at: [d.polygon([at(a - .8, p.h), at(a + .8, p.h), at(a * .6 + b * .4 + .8, p.h * .5 + t * .5), at(b, t), at(a * .6 + b * .4 - .7, p.h * .5 + t * .5)], fill=255) for a, b, t in at_])
        p.fill(Tone('#414b30', '#5a6540', '#788054', '#989769'), np.clip(1.15 - p.y / p.h + (p.cloud(3, 'g', octaves=2) - .5) * .5, 0, 1))
        p.cut(1 - m)
    for n, a in enumerate((35, 125)):                                   # finer than the rest: a blade is thin
        c, d = math.cos(math.radians(a)) * wide / 2, math.sin(math.radians(a)) * wide / 2
        s.quad([(x - c, y + high, z - d), (x - c, y, z - d), (x + c, y, z + d), (x + c, y + high, z + d)], colour, lambda p, n=n: blades(p, n), both=True, detail=2)


# --- Gates and posts -----------------------------------------------------------------------------------------------


def boom_bands(p):
    """Reflective red and white, a band each eight sixteenths, scuffed where cars brushed it."""
    p.lay(tone('#8c3a31'), p.every(32, 16, 'y', 8, .2) * .95, .5)
    p.lift(-p.every(16, .7, 'y', 0) * .07)
    w = step(p.cloud(6, 'scuff', octaves=3), .72, .84)
    p.lay(tone('#8b8d86'), w * .75, .4)


@makes('barrier_gate', 'barrier_gate_pole')
def barrier_gate(k):
    def gate(open_: bool) -> Solid:
        s = Solid('barrier_gate_open' if open_ else 'barrier_gate')
        s.box((1.4, 0, 1.6), (14.6, 1.6, 14.4), 'concrete', on={'side': lambda p: weep(p, (5, 19), 0, (2, 4), strength=.3)})
        yellow = 'paint:#9d8546'

        def door(p):
            frame(p, 3, 1.6, p.w - 3, p.h - 1.4, .9, .2)
            vent(p, 7, p.h - 6.5, p.w - 7, p.h - 2.6, 1.6)
            weep(p, (5, p.w - 6), 3, (4, 9), strength=.4)
            scratch(p, 9, 6, 15, 4.6)
        s.box((3, 1.6, 3), (13, 8.4, 13), yellow, on={'north': door, 'south': lambda p: (vent(p, 4, 3, p.w - 4, 9, 2), weep(p, (3, 11, 17), 8, (3, 6))), 'side': lambda p: (dent(p, p.w * .6, p.h * .55, 4), weep(p, (4, 13), 0, (4, 9)))})
        s.box((4.6, 2.7, 2.6), (11.4, 7.5, 3.02), yellow, on={'north': lambda p: (patch(p, 4.2, 2.4, 8.4, 6, '#c2b88f'), p.lay('#2c2c2a', p.draw(lambda d, at: d.polygon([at(6.7, 2.7), at(5.3, 4.4), at(6.2, 4.4), at(5.8, 5.8), at(7.4, 3.9), at(6.5, 3.9)], fill=255))), weep(p, (2, p.w - 2), 2, (3, 6), strength=.45))}, skip=('south',))
        s.box((10.4, 4.6, 2.3), (10.9, 5.9, 2.7), 'iron')
        for y in (3.4, 6.2):
            s.box((4.3, y, 2.45), (4.9, y + .8, 2.8), 'iron', skip=('south',))
        # Two cheeks carry the shaft; the boom swings between them, its weight at the short end.
        for z0, z1 in ((4.2, 5.2), (10.8, 11.8)):
            prism(s, 'z', [(3, 8.4), (13, 8.4), (12.4, 13.4), (10.6, 14.6), (3, 14.6)], z0, z1, yellow, skip=(0,), end_on=lambda p: (weep(p, (6, 12), 1, (4, 9), strength=.4)))
            s.cyl('z', (9.4, 11.5), 1.9, z0 - .35 if z0 < 8 else z1, z0 if z0 < 8 else z1 + .35, 'paint:#858a85', sides=8, cap=lambda p: (bolt(p, p.w / 2, p.h / 2, 1.6), [bolt(p, p.w / 2 + math.cos(a) * p.w * .3, p.h / 2 + math.sin(a) * p.h * .3, .6) for a in np.arange(0, 6.2, 1.05)]))
        s.box((3, 8.35, 5.2), (13, 8.5, 10.8), 'iron', only=('up',))
        prism(s, 'z', [(1.9, 14.3), (7.3, 14.3), (7.3, 16.1), (1.9, 15)], 3.4, 12.6, yellow)
        s.box((3, 8.4, 5.2), (3.4, 14.3, 10.8), yellow, on={'west': lambda p: weep(p, (3, 9), 0, (5, 12))}, only=('west', 'east'))
        s.cyl('y', (4.6, 8), 1.5, 15.3, 16.2, 'iron', sides=8, caps=(False, True))
        s.cyl('y', (4.6, 8), 1.25, 16.2, 17.6, 'enamel:orange', sides=8, r2=1.05, caps=(False, False), on=lambda p: p.lift(p.every(2.6, .8, 'x') * .06))
        s.cyl('y', (4.6, 8), 1.05, 17.6, 18.1, 'enamel:orange', sides=8, r2=.5, caps=(False, True))
        s.tube([(12.2, 1.6, 13.4), (12.2, 7, 13.5), (11, 9, 12.6), (10.4, 10, 12)], .35, 'rubber', sides=4, ends=False)
        with s.turned(('z', 87 if open_ else 0, (9.4, 11.5, 8))):
            s.cyl('z', (9.4, 11.5), 1.1, 5.2, 10.8, 'paint:#858a85', sides=8, caps=(False, False))
            s.box((5.6, 10.6, 7.2), (12.6, 12.4, 8.8), 'paint:#8a8d86')
            if not open_:
                for n, x in enumerate((3.7, 4.5, 5.3)):
                    s.box((x, 9.6 - n * .1, 5.9), (x + .7, 13.3 + n * .1, 10.1), 'rust_old')
            s.box((12.4, 9.7, 6.2), (17.4, 13.3, 9.8), 'paint:#858a85', on={'side': lambda p: bolts(p, 1.8), 'up': lambda p: bolts(p, 1.8)})
            if open_:
                s.cyl('x', (11.5, 8), 1.45, 17.4, 62, ('paint:#b4b2a5', 'rubber'), sides=8, r2=1.1, on=boom_bands)
        return s
    looks = {f'open={o},powered={p}': None for o in ('false', 'true') for p in ('false', 'true')}
    shut, up = gate(False), gate(True)
    k.states('barrier_gate', {key: up if 'open=true' in key else shut for key in looks}, models={key: 'barrier_gate_open' if 'open=true' in key else 'barrier_gate' for key in looks})

    s = Solid('barrier_gate_pole', along='x', ground=False)
    s.cyl('x', (11.5, 8), 1.4, 0, 16, 'paint:#b4b2a5', sides=8, caps=(False, False), on=boom_bands)
    for side, a, b in (('west', -.5, .2), ('east', 15.8, 16.5)):
        with s.only(**{side: False}):
            s.cyl('x', (11.5, 8), 1.62, a, b, 'rubber', sides=8)
    with s.only(every=('x', 2, 0)):                                     # a lamp and a reflector hang from it
        s.box((7.2, 9.1, 7.75), (8.8, 10.2, 8.25), 'enamel:#8c3a31', on={'side': lambda p: p.lay('#c1a27e', p.box(.8, .7, p.w - .8, p.h - .7, .3) * .5)})
        s.tube([(8, 10.3, 8), (8, 10.05, 8)], .2, 'iron')
    # Raised, the boom stands at its gate (the gate's own open model has it): here is nothing but the rest it lies in.
    rest = Solid('barrier_gate_pole_open', ground=False)
    with rest.only(east=False):
        rest.box((14.9, .5, 7.4), (15.7, 9.4, 8.6), 'rust_old')
        for z in (6.4, 9):
            rest.box((14.9, 9.4 if z > 7 else 9.39, z), (15.7, 11.2, z + .6), 'rust_old')
        rest.box((14.9, 9.4, 7), (15.7, 10, 9), 'rust_old')
        rest.box((13.9, 0, 6.4), (16, .5, 9.6), 'rust_old', on={'up': lambda p: bolts(p, 1.2, r=.6)})
    k.states('barrier_gate_pole', {'open=false': s, 'open=true': rest}, models={'open=false': 'barrier_gate_pole', 'open=true': 'barrier_gate_pole_open'})
    k.show('barrier_gate shut', *[(b, x, 0, 0) for x, b in enumerate(['barrier_gate[facing=north,open=false,powered=false]'] + ['barrier_gate_pole[facing=north,open=false]'] * 3)])
    k.show('barrier_gate up', *[(b, x, 0, 0) for x, b in enumerate(['barrier_gate[facing=north,open=true,powered=false]'] + ['barrier_gate_pole[facing=north,open=true]'] * 3)])


@makes('traffic_barrier')
def traffic_barrier(k):
    s = Solid('traffic_barrier')
    pipe = 'paint:#a9873d'
    lean = lambda y: (y - .4) / 13 * 2.9                                # how far in the legs have come at a height
    for x in (1.6, 14.4):                                               # two trestles of pipe, hinged at the top
        s.tube([(x, 0, 4.3), (x, 13.2, 7.2)], .5, pipe, sides=6)
        s.tube([(x, 0, 11.7), (x, 13.2, 8.8)], .5, pipe, sides=6)
        s.box((x - .75, 12.5, 6.4), (x + .75, 14, 9.6), 'iron', on={'west': lambda p: bolt(p, p.w / 2, p.h / 2, 1.1), 'east': lambda p: bolt(p, p.w / 2, p.h / 2, 1.1)})
        for z in (4.3, 11.7):
            s.box((x - .8, 0, z - .8), (x + .8, .8, z + .8), 'rubber', skip=('down',))
        s.tube([(x, 5, 5.4), (x, 5, 10.6)], .25, 'iron', sides=4, ends=False)
    s.tube([(1.6, 13.3, 8), (14.4, 13.3, 8)], .5, pipe, sides=6)

    def board(p, n=0):
        p.key = (*p.key, 'board', n)
        stripes(p, 0, 0, p.w, p.h, '#a88b43', '#323232', 11, 1, worn=.34)
        weep(p, (3.2, p.w - 3.2), 2, (3, 6), strength=.5)
        bolts(p, 1.6, box=(1.2, .6, p.w - 1.2, p.h - .6), r=.8)

    def plank(y, z, tilt=0.0, on=board, drop=0.0):
        with s.turned(('z', tilt, (1.6, y, z)), ('x', -12.6 if z < 8 else 12.6, (8, y, z)), move=(0, -drop, 0)):
            s.box((.4, y - 1.8, z - .3), (15.6, y + 1.8, z + .3), {'north': 'enamel:#a39c86', 'south': 'enamel:#a39c86', 'all': 'steel'}, on={'north' if z < 8 else 'south': on, 'south' if z < 8 else 'north': lambda p: weep(p, (4, p.w - 4), 0, (3, 6))})
    for n in range(3):
        with s.only(every=('x', 3, n)):
            plank(10.6, 5.95, on=lambda p, n=n: board(p, n))
            plank(5.9, 4.9, tilt=-17 if n == 2 else 0, on=lambda p, n=n: board(p, n + 3))        # one has lost a bolt and hangs by the other
    plank(9.6, 10.25)
    with s.only(every=('x', 2, 0)):                                     # a road lamp hooked over the end
        s.box((12.2, 13.5, 7), (14.2, 14.6, 9), 'enamel:#8a7440')
        s.cyl('y', (13.2, 8), 1.2, 14.6, 17.2, 'enamel:orange', sides=8, r2=.95, caps=(False, True), on=lambda p: p.lift(p.every(2.4, .7, 'x') * .07))
        s.tube([(12.4, 14.6, 8), (12, 17, 8), (13.2, 18.1, 8), (14.4, 17, 8), (14, 14.6, 8)], .16, 'iron', sides=3)
    with s.only(every=('x', 2, 1)):                                     # a bag of sand holds it down
        with s.turned(('y', 90, (5, 0, 8))):
            bag(s, .6, 9.4, 4.5, 7.1, 6, 10, 'sandbag_b', ear=2, sag=.7)
    k.prop('traffic_barrier', s)


@makes('warning_block')
def warning_block(k):
    p = concrete(4, 4, 'warning', form=None, age=.8)
    m = ((p.x + p.y) % 32) / 32
    w = 1 - p.patches(.17, 17, 'gone', edge=.03)
    w = w * (1 - .4 * step(p.cloud(12, 'thin', octaves=4), .6, .95))
    p.lay(tone('#a48846'), w * .95, .5 + (p.cloud(20, 'y', octaves=3) - .5) * .3)
    p.lay(tone('#343536'), w * step(m, .5 - .02, .5 + .02) * step(m, 1, .97) * .96, .5)
    p.lift(np.clip(p.shift(w, -.8, -.8) - w, 0, 1) * .07 - np.clip(p.shift(w, .8, .8) - w, 0, 1) * .05)
    p.lay(GRIME, p.runs('any', count=16, length=(14, 50), width=(2, 6), soft=1.2) * .32, .7)
    for n in range(3):
        g = p.rng('cr', n)
        c = p.crack(g.random() * p.w, g.random() * p.h, 34, g.random() * 360, n, width=.6)
        p.lift(-c * .16)
    f = Paint(4, 4, 'warning', 'rim', wrap=False)                       # where the run of blocks ends its edge is broken to the bare concrete
    f.lab = concrete(4, 4, 'rim', form=None, age=.6).lab
    keep = np.zeros_like(f.x)
    for n in range(16):
        x0, y0 = n % 4 * 32, n // 4 * 32
        x, y = f.x - x0, f.y - y0
        here = (x >= 0) & (x < 32) & (y >= 0) & (y < 32)
        d = np.full_like(f.x, 99.)
        for bit, dist in ((1, y), (2, 32 - x), (4, 32 - y), (8, x)):
            if not n & bit:
                d = np.minimum(d, dist)
        ragged = 9 * np.clip(noise(f.H, f.W, 11 * SS, 'rim', octaves=4) - .56, 0, 1) + .25
        keep = np.where(here, step(d, ragged, ragged - .3), keep)
    f.lift(-np.clip(keep - f.shift(keep, -.8, -.8), 0, 1) * .16)
    f.lift(np.clip(keep - f.shift(keep, .8, .8), 0, 1) * .03)
    f.cut(1 - keep)
    k.cube('warning_block', p, (4, 4), frame=f)
    path = 'models/block/warning_block.json'
    m = json.loads((k.assets / path).read_text(encoding='utf-8'))
    m['elements'][1] |= {'from': [-.06] * 3, 'to': [16.06] * 3}         # far enough off the paint not to fight it from across a yard
    k._json(path, m)


@makes('warning_post')
def warning_post(k):
    s = Solid('warning_post')
    s.box((4, 0, 4), (12, .8, 12), 'rust_old', on={'up': lambda p: (bolts(p, 2.6, r=1.1), p.lift(-p.disc(p.w / 2, p.h / 2, 5.8, 1.5) * .08))}, skip=('down',))
    for x, z in ((5.1, 5.1), (10.9, 5.1), (5.1, 10.9), (10.9, 10.9)):
        s.cyl('y', (x, z), .5, .8, 1.35, 'steel', sides=6, caps=(False, True))

    def coat(p):
        p.lay(tone('#2f3031'), (p.box(-9, p.h - 9, 999, p.h + 1, .2) + p.box(-9, 14.5, 999, 18.5, .2)) * .95, .5)
        for y in (6, 21):                                               # reflective tape, one strip peeling
            p.lay(tone('#b9b6a6'), p.box(-9, y, 999, y + 4.4, .2) * (1 - .8 * step(p.cloud(5, 'tape', y, octaves=3), .66, .74)), .55)
            p.lift(p.box(-9, y, 999, y + 4.4, .2) * (np.maximum(p.every(2.4, .5, 'x'), p.every(2.4, .5, 'y'))) * .035)
        p.lay(STEEL_BARE, step(p.cloud(8, 'scrape', octaves=4, stretch=.5), .68, .76) * p.box(-9, 16, 999, p.h - 6, 3) * .85, .45)
        weep(p, (4, 15, 22), 11, (5, 13), strength=.4)
    with s.turned(('z', 3.4, (8, 0, 8)), ('x', -2, (8, 0, 8))):
        s.cyl('y', (8, 8), 2.05, .5, 14.4, 'paint:#a08646', sides=10, on=coat, caps=(False, False))
        s.cyl('y', (8, 8), 2.05, 14.4, 15.2, 'paint:#a08646', sides=10, r2=1.6, caps=(False, False))
        s.cyl('y', (8, 8), 1.6, 15.2, 15.65, 'paint:#a08646', sides=10, r2=.7, caps=(False, True))
    k.prop('warning_post', s)


STEEL_BARE = Tone('#4a5152', '#6f7674', '#959a94')


@makes('ballistic_shield_wall')
def ballistic_shield_wall(k):
    """A rolling shield as guards push up to a gate: one thick plate, a slit of armoured glass bolted over it, on a braced
    frame. It was shot at from one side, once, low and to the right."""
    s = Solid('ballistic_shield_wall', dirt=.9)
    coat, trim = 'shield', 'shield_trim'

    def hits(p, at_):
        for x, y, r in at_:                                             # paint burst off, a crater with a bright lip
            p.lay(tone('#7c7f79'), step(np.hypot(p.x - x, p.y - y) + (p.cloud(2.5, 'burst', round(x), octaves=2) - .5) * 1.6, r * 1.75, r * 1.45) * .8, .5)
            p.lift(-p.disc(x + .15, y + .15, r, .6) * .3)
            p.lift(np.clip(p.disc(x + .2, y + .3, r * 1.25, .3) - p.disc(x - .3, y - .3, r * 1.2, .3), 0, 1) * .16)
            weep(p, (x,), y + r, (4, 10), (.7, 1.4), strength=.4)

    def plate(p, n):
        hits(p, (((18.4, 8.4, 1.1), (21.8, 11.6, 1.3)), (), ((5.2, 12.4, 1.2), (9.4, 6.2, .9), (12.6, 13.6, 1)))[n])
        p.key = (*p.key, n)
        p.lay(tone('#8b8f86'), p.box(2.4, 3.4, p.w - 2.4, 5.2, .3) * (1 - step(p.cloud(9, 'band', octaves=4), .46, .6)) * .7, .5)      # what is left of a reflecting band
        low = step(p.y + (p.cloud(6, 'scuff', octaves=4, stretch=.4) - .5) * 9, p.h - 3.4, p.h - 2.4)
        p.lay(tone('#6f6d64'), low * .7, .4)
        weep(p, (3.2, 10.6, p.w - 5), 0, (6, 15), (1, 2.6), strength=.28)
    w0, w1, h0, h1 = 4.6, 11.4, 10.6, 13.6
    def pane_(p, hit):
        p.fill(Tone('#1d2726', '#2c3a39', '#425250', '#66756f'), .34 + (p.cloud(12, 'in', octaves=2) - .5) * .2)
        p.lift(step(np.abs(p.x + p.y * .8 - 7), 1.6, 1.2) * .07)
        if not hit:
            return
        for a in (12, 74, 140, 205, 262, 318):                          # one hit, held by the layers of it
            p.lift(p.crack(p.w * .68, p.h * .45, 3.4 + a % 3, a, a, width=.35, wander=.25) * .22)
        p.lift(p.disc(p.w * .68, p.h * .45, .8, .4) * .3)
    s.box((1.6, 1.3, 6.4), (14.4, h0, 7.5), coat, skip=('north',))
    for n in range(3):                                                  # not every one in a row was hit
        with s.only(every=('x', 3, n)):
            s.box((1.6, 1.3, 6.4), (14.4, h0, 7.5), coat, only=('north',), on={'north': lambda p, n=n: plate(p, n)}, hollow=True)
            s.box((w0, h0, 6.85), (w1, h1, 7.15), 'glass', on={side: lambda p, n=n: pane_(p, n == 0) for side in ('north', 'south')}, only=('north', 'south'), detail=2, hollow=True)
    s.box((1.6, h1, 6.4), (14.4, 15.8, 7.5), coat, on={'north': lambda p: weep(p, (6, 21), 0, (2, 4), strength=.3)})
    s.box((1.6, h0, 6.4), (w0, h1, 7.5), coat, skip=('up', 'down'))
    s.box((w1, h0, 6.4), (14.4, h1, 7.5), coat, skip=('up', 'down'))
    for x, a in ((1.6, 26), (14.4, -26)):                               # side leaves bent back
        with s.turned(('y', a, (x, 0, 6.4))):
            lo, hi = (x - 1.7, x) if x < 8 else (x, x + 1.7)
            s.box((lo, 1.38, 6.42), (hi, 15.72, 7.48), coat, skip=('west' if x > 8 else 'east',))

    rivets = lambda p: bolts(p, .9, 5.2, r=.55, colour='#6a6f69')
    s.box((w0 - 1, h1 - .1, 5.95), (w1 + 1, h1 + .9, 6.42), trim, on={'north': rivets}, skip=('south',))
    s.box((w0 - 1, h0 - .9, 5.95), (w1 + 1, h0 + .1, 6.42), trim, on={'north': rivets}, skip=('south',))
    for x0 in (w0 - 1, w1 - .1):
        s.box((x0, h0 + .1, 5.97), (x0 + 1.1, h1 - .1, 6.42), trim, skip=('south', 'up', 'down'))
    s.box((2, 0, 6.7), (14, 1.35, 7.2), 'rubber', on={'side': lambda p: p.lift(-p.every(6.2, .7, 'x') * .12)}, skip=('up', 'down'))      # a skirt down to the ground, for feet
    # Behind: stiffeners, two handles, braces down to a frame on castors.
    for x in (2.6, 12.6):
        s.box((x, 1.3, 7.5), (x + .8, 15.4, 8.2), trim, skip=('north',))
        s.box((x - .1, .9, 7.6), (x + .9, 1.8, 14.6), trim)
        s.tube([(x + .4, 10.6, 8), (x + .4, 1.8, 13.8)], .45, trim, sides=4)
        for z in (8.6, 13.8):
            s.cyl('x', (.95, z), .95, x - .75, x - .1, 'rubber', sides=8, cap=lambda p: bolt(p, p.w / 2, p.h / 2, .8))
    s.box((3.5, 1.05, 13.2), (12.6, 1.65, 13.9), 'rust_old', skip=('west', 'east'))
    for x in (6, 10):
        s.tube([(x, 9.2, 7.5), (x, 9.2, 9.1), (x, 5.8, 9.1), (x, 5.8, 7.5)], .35, 'rubber', sides=4, ends=False)
    s.box((4.4, 2.2, 7.5), (8.6, 4.6, 8.3), 'cloth:#5c5b48', on=lambda p: (p.lift(-p.box(-9, p.h * .4, 99, p.h * .4 + 1, .3) * .1), relief(p, p.cloud(4, 'c', octaves=2), .1)), skip=('north',))      # a pouch hung there
    k.prop('ballistic_shield_wall', s)


# --- What is hung up ------------------------------------------------------------------------------------------------


PLEAT = [(0, 0), (4, -.6), (8, .15), (12, -.45), (16, 0)]
TURN = {'north': (0, 'west', 'east'), 'west': (90, 'south', 'north'), 'south': (180, 'east', 'west'), 'east': (-90, 'north', 'south')}


def cloths(k, id: str, colour: str, key: str, marks=None, **kw) -> dict[str, tuple[str, tuple[int, int]]]:
    """Writes a hanging cloth's four pictures (its body, and its foot, head and both, one block high) and says their names."""
    out = {}
    for part, high in (('body', 8), ('foot', 1), ('head', 1), ('both', 1)):
        p = cloth(8, high, key, colour, part, marks=marks, **kw)
        name = f'{id}_{part}'
        k.picture(f'textures/block/{name}.png', p)
        out[part] = (name, (8, high))
    return out


def hang(s: Draped, z: float, bulge: float = 0.0, kick: float = .8, turnback: float = 8, every: int = 3, pole=None) -> None:
    """The cloth of a wall: pleats that meet from block to block, bellied out between the lines that hold it (every so many
    blocks up), pinned at the top, free at the foot; it turns back round the corner where the row ends."""
    rows = [(None, 0, 0)] if not bulge else [(j, 0 if j == 0 else -bulge, 0 if j == every - 1 else -bulge) for j in range(every)]
    for j, low, high in rows:
        for up in (True, False):
            for down in (True, False):
                key = {(True, True): 'body', (True, False): 'foot', (False, True): 'head', (False, False): 'both'}[up, down]
                a, b = (low if down else min(low, -kick)), high
                with s.only(every=('y', every, j) if j is not None else None, up=up, down=down):
                    for (x0, d0), (x1, d1) in zip(PLEAT, PLEAT[1:]):
                        s.lay(key, [(x1, 16, z + b + d1), (x1, 0, z + a + d1), (x0, 0, z + a + d0), (x0, 16, z + b + d0)])
    if turnback:
        for up in (True, False):
            for down in (True, False):
                key = {(True, True): 'body', (True, False): 'foot', (False, True): 'head', (False, False): 'both'}[up, down]
                for side, x, way in (('west', .06, 1), ('east', 15.94, -1)):
                    with s.only(up=up, down=down, **{side: False}):     # aslant, so that it meets a wall that begins beside this one
                        q = [(x + way * turnback, 16, z + turnback - .06), (x + way * turnback, 0, z + turnback - .06), (x, 0, z), (x, 16, z)]
                        s.lay(key, q if side == 'west' else [q[3], q[2], q[1], q[0]])
    if pole:
        for side, x in (('west', .8), ('east', 15.2)):
            with s.only(**{side: False}):
                s.cyl('y', (x, z + .9), .55, 0, 16, pole, sides=6, caps=(False, True))


def doorway(s: Solid, z: float, material: str, tie: str) -> None:
    """An opening whose cloth is drawn aside: at either side a few deep folds hang from the rail, tied in at the knee and
    falling open again to the ground."""
    n = 5
    # Heights, how far in it reaches there, how deep its folds are: always in the same proportion, so that each fold is flat and
    # meets the next without a crack. Only the fan under the rail is bent; it reaches a little over what hangs from it.
    deep = lambda *cuts: [(y, w, w * .3) for y, w in cuts]
    kinds = {(True, True): [deep((16, 2.7), (0, 2.7))], (True, False): [deep((16, 2.7), (7.4, 1.9), (.12, 3.5))],
             (False, True): [[(15.3, 6.4, .45), (10.5, 3.38, 1.0)], deep((11, 3.4), (0, 2.7))],
             (False, False): [[(15.3, 6.4, .45), (10.5, 3.2, .95)], deep((11, 3.4), (7.4, 1.9), (.12, 3.5))]}
    for left in (True, False):
        flip = lambda x: x if left else 16 - x
        play = np.random.default_rng(3 + left).uniform(-.12, .12, n + 1) * (np.arange(n + 1) % n > 0)
        at = lambda y, w, d, i: (flip(.12 + (i / n + play[i]) * w), y, z + d * (1 if i % 2 else -1) * (.35 if i == 0 else 1))
        for (up, down), hangs in kinds.items():
            with s.only(up=up, down=down):
                for (y1, w1, d1), (y0, w0, d0) in [pair for cuts in hangs for pair in zip(cuts, cuts[1:])]:
                    for i in range(n):
                        def fold(p, i=i, y0=y0):                        # light at the fold that stands out, dark in the one that lies back
                            f = (p.x / p.w) if i % 2 else 1 - p.x / p.w
                            p.lift((f - .5) * (.1 if left else -.1) - step(np.abs(p.x / p.w - .5), .42, .5) * .03)
                            if y0 == .12:                               # only where it touches the ground
                                p.lay(MUD, step(p.y / p.h + (p.cloud(6, 'mud', octaves=3) - .5) * .5, .6, 1.2) * .6, .4)
                        a, b = at(y1, w1, d1, i), at(y1, w1, d1, i + 1)
                        c, d = at(y0, w0, d0, i + 1), at(y0, w0, d0, i)
                        s.quad([b, c, d, a] if left else [a, d, c, b], material, fold, both=True)
        with s.only(down=False):
            x = flip(1.2)
            s.cyl('y', (x, z), 1.14, 7.0, 7.8, tie, sides=6, caps=(True, True), phase=.3)
            w = 1 if left else -1
            s.quad([(x + w * .4, 7.2, z - 1.15), (x + w * .1, 3.6, z - 1.7), (x + w * .9, 3.3, z - 1.6), (x + w * 1.1, 7.2, z - 1.05)], tie, both=True)
    with s.only(up=False):                                              # a slack edge under the rail
        low = [13.4, 12.7, 12.5, 12.8, 13.4]
        for i in range(4):
            x0, x1 = i * 4, i * 4 + 4
            s.quad([(x1, 15.4, z + PLEAT[i + 1][1] + .06), (x1, low[i + 1], z + PLEAT[i + 1][1] + .06), (x0, low[i], z + PLEAT[i][1] + .06), (x0, 15.4, z + PLEAT[i][1] + .06)], material, both=True)


def rail(s: Solid, z: float, material: str, tie: str, y: float = 15.3, r: float = .6, reach: float = 0) -> None:
    """The pipe a cloth hangs from, at the top of it only, lashed on."""
    with s.only(up=False):
        s.cyl('x', (y, z), r, 0, 16, material, sides=6, caps=(False, False))
        for side, a, b in (('west', -.5, .1), ('east', 15.9, 16.5)):
            with s.only(**{side: False}):
                s.cyl('x', (y, z), r + .12, a, b, material, sides=6)
        for x in (4, 12):
            with s.turned(('y', 12 if x == 4 else -16, (x, y, z))):
                s.box((x - .3, y - r - .75, z - r - .22 - reach), (x + .3, y + r + .2, z + r + .22), tie, skip=('down',))


@makes('quarantine_tarp')
def quarantine_tarp(k):
    def marks(p, part):
        if part == 'body':
            for x, y, w, h, a in ((170, 178, 15, 21, 1),):      # mended with a piece of another sheet, taped down
                p.lay(tone('#9a8c60' if a else '#ad9a66'), p.box(x, y, x + w, y + h, .4) * .85, .5 + (p.cloud(9, 'pt', a, octaves=2) - .5) * .3)
                p.lift(-np.clip(p.box(x + .8, y + .9, x + w + .8, y + h + .9, .5) - p.box(x, y, x + w, y + h, .4), 0, 1) * .14)
                for q in ((x - 1.6, y - 1.4, x + w + 2, y + 1.6), (x - 1.8, y + h - 1.6, x + w + 1.4, y + h + 1.6), (x - 1.6, y - 1.4, x + 1.4, y + h + 1.4), (x + w - 1.4, y - 1.8, x + w + 1.6, y + h + 1.2)):
                    p.lay('#a69a78', p.box(*q, .3) * .6)
            for x, y, n, lean in ((106, 118, 21, 3),):            # a tear, its lips curled out
                hole = p.draw(lambda d, at: d.polygon([at(x, y), at(x + lean * .4 + 2.4, y + n * .4), at(x + lean, y + n), at(x + lean * .5 - 2.2, y + n * .55)], fill=255), .1)
                p.lift(np.clip(p.shift(hole, -1.4, 0) - hole, 0, 1) * .13 - np.clip(p.shift(hole, 1.6, .8) - hole, 0, 1) * .12)
                p.lay('#3f3829', hole * .8)
        if part in ('foot', 'both'):
            y0, y1 = p.h - 12, p.h - 7                                  # a strip of hazard tape above the hem
            w = 1 - step(p.cloud(8, 'tape', octaves=3), .66, .76) * .9
            p.lay(tone('#b0964c'), p.box(-9, y0, p.w + 9, y1, .2) * w, .55)
            p.lay(tone('#33332f'), p.box(-9, y0, p.w + 9, y1, .2) * w * step(((p.x + p.y) % 8) / 8, .48, .52) * .9, .5)
            p.lift(-p.box(-9, p.h - 3.6, p.w + 9, p.h - 2.9, .3) * .1)
            eyelets(p, p.h - 1.9, 16, 8)
            p.lay(MUD, step(p.y / p.h + p.cloud(9, 'mud2', octaves=4) * .5, .8, 1.4) * .7, .4)
        if part in ('head', 'both'):
            eyelets(p, 3.4, 16, 8)
    pics = cloths(k, 'quarantine_tarp', OCHRE, 'tarp', marks, age=.75)
    shut = Draped('quarantine_tarp_closed', along='xy', ground=False)
    for key, (pic, size) in pics.items():
        shut.sheet_(key, pic, size)
    hang(shut, 8, 1.5, pole='iron')
    rail(shut, 8, 'iron', 'cloth:#8d8468', reach=1.2)
    with shut.only(every=('y', 3, 0), down=True):                       # the line across it that holds it in
        shut.tube([(0, .1, 6.87), (8, -.35, 6.69), (16, .1, 6.87)], .24, 'cloth:#6f6a58', sides=4, ends=False)
        shut.cyl('x', (0, 8.9), .5, 0, 16, 'iron', sides=6, caps=(False, False))
        for x in (4, 12):
            shut.box((x - .25, -.9, 6.1), (x + .25, .9, 9.4), 'cloth:#8d8468', only=('north', 'west', 'east', 'up'))
    open_ = Solid('quarantine_tarp_open', along='xy', ground=False)
    doorway(open_, 8, 'hung_ochre', 'cloth:#8d8468')
    rail(open_, 8, 'iron', 'cloth:#8d8468')
    k.states('quarantine_tarp', {'open=false': shut, 'open=true': open_}, models={'open=false': 'quarantine_tarp_closed', 'open=true': 'quarantine_tarp_open'})
    row = lambda x, y, o='false': (f'quarantine_tarp[facing=north,open={o}]', x, y, 0)
    k.show('tarp wall', *[row(x, y) for x in range(8) for y in range(6)])
    k.show('tarp door', *[row(x, y, 'true' if x in (2, 3) else 'false') for x in range(6) for y in range(3)])


def tent_wall(k, id: str, colour: str, key: str, hung: str, tie: str) -> None:
    def marks(p, part):
        if part in ('foot', 'both'):
            p.lift(-p.box(-9, p.h - 5.2, p.w + 9, p.h - 4.5, .3) * .09)
            p.lift(p.box(-9, p.h - 4.5, p.w + 9, p.h - 3.8, .3) * .04)
        if part in ('head', 'both'):
            p.lift(-p.box(-9, 5.6, p.w + 9, 6.3, .3) * .08)
    pics = cloths(k, id, colour, key, marks, age=.65, creases=14)
    shut = Draped(f'{id}_closed', along='xy', ground=False)
    for part, (pic, size) in pics.items():
        shut.sheet_(part, pic, size)
    hang(shut, 8, 0, kick=1.1, pole='timber_up:#6f6552')

    def window(p):
        frame(p, 1.6, 1.4, p.w - 1.6, p.h - 1.4, .7, .1)
        m = p.box(3, 2.8, p.w - 3, p.h - 2.6, .3)
        p.lay('#262a26', m)
        p.lift(m * np.maximum(p.every(2, .7, 'x'), p.every(2, .7, 'y')) * .1)
        p.lift(-p.box(3, 2.8, p.w - 3, 4.6, .3) * .06)
    with shut.only(every=('x', 3, 1), up=False):                        # a mesh window, its flap rolled up over it
        shut.quad([(13.4, 12.3, 6.8), (13.4, 3.4, 6.75), (2.6, 3.4, 6.75), (2.6, 12.3, 6.8)], hung, window)
        shut.quad([(2.6, 12.3, 8.7), (2.6, 3.4, 8.7), (13.4, 3.4, 8.7), (13.4, 12.3, 8.7)], hung, window)
        shut.cyl('x', (12.7, 6.7), 1.0, 2.2, 13.8, hung, sides=7, on=lambda p: p.lift(np.cos(p.x * 1.1) * .03))
        for x in (5, 11):
            shut.box((x - .3, 11.4, 5.55), (x + .3, 13.95, 7.9), tie, skip=('south',))
    with shut.only(every=('x', 3, 0), down=False):                      # pegged out: a cord from a sewn patch to the ground
        shut.quad([(9.4, 14.6, 7.2), (9.4, 11.8, 7.1), (6.6, 11.8, 7.1), (6.6, 14.6, 7.2)], hung, lambda p: (frame(p, .8, .8, p.w - .8, p.h - .8, .5, .1), p.lay('#2a2a25', p.disc(p.w / 2, p.h / 2, .8))))
        shut.tube([(8, 13.2, 7.1), (8.3, 1.3, .9)], .14, 'cloth:#a39c83', sides=3)
        with shut.turned(('x', 24, (8.3, 0, .6))):
            shut.box((8, -.8, .3), (8.6, 2, .8), 'rust_old')
    rail(shut, 8, 'timber:#6f6552', tie, y=15.45, r=.5)
    open_ = Solid(f'{id}_open', along='xy', ground=False)
    doorway(open_, 8, hung, tie)
    rail(open_, 8, 'timber:#6f6552', tie, y=15.45, r=.5)
    k.states(id, {'open=false': shut, 'open=true': open_}, models={'open=false': f'{id}_closed', 'open=true': f'{id}_open'})


@makes('military_tent_wall')
def military_tent_wall(k):
    tent_wall(k, 'military_tent_wall', OLIVE, 'olive', 'hung_olive', 'cloth:#7d7659')
    tent(k, 'military')


@makes('desert_tent_wall')
def desert_tent_wall(k):
    tent_wall(k, 'desert_tent_wall', DESERT, 'desert', 'hung_desert', 'cloth:#6f6650')


def tent(k, kind: str) -> None:
    """The field tent as the camps have it."""
    out = []
    for x in range(6):
        for z in range(6):
            out.append((f'{kind}_tent_roof[facing=east]', x, 2, z))
    for y in range(2):
        for z in range(6):
            out += [(f'{kind}_tent_wall[facing=west,open=false]', 0, y, z), (f'{kind}_tent_wall[facing=east,open={"true" if z in (2, 3) else "false"}]', 5, y, z)]
        for x in range(1, 5):
            out += [(f'{kind}_tent_wall[facing=north,open=false]', x, y, 0), (f'{kind}_tent_wall[facing=south,open=false]', x, y, 5)]
    k.show(f'{kind} tent', *out)


def canopy_sheet(key: str, colour: str, across: bool, ridge: float = .05, puddle: float = .3, age: float = .7) -> Paint:
    """A roof of cloth over bars two blocks apart: it lies light on the bars and dark in the hollows, where rain stood."""
    p = Paint(8, 8, 'canopy', key, across).fill(tone(colour, .9), .55)
    along, over = (p.y, p.x) if not across else (p.x, p.y)
    wave = np.cos(over * 2 * np.pi / 64)
    p.lift((p.cloud(70, 'broad', octaves=2) - .5) * .06)
    n = p.cloud(16, 'n', octaves=4)
    p.lift(wave * ridge + (n - .5) * .05)
    h = p.cloud(17 if across else 9, 'wr', octaves=3, stretch=.45 if not across else 2.6)
    relief(p, h, .09, 1.2)
    bar = step(np.abs((over + 32) % 64 - 32), 2.2, .8)
    p.lift(bar * .045)
    p.lift(-step(np.abs(np.abs((over + 32) % 64 - 32) - 2.8), .7, .3) * .07)
    hollow = step(-wave + (n - .5) * 1.1, .55, 1.15)
    p.lay(GRIME, hollow * puddle * age, .7)
    ring = step(np.abs(-wave + (n - .5) * 1.1 - .72), .09, .03)
    p.lift(-ring * .045, flat=True)
    p.lay('#6f6a45', step(p.cloud(8, 'litter', octaves=5, rough=.7) + hollow * .28, .98, 1.05) * .55)
    r = p.rng('patch')
    for i in range(2):
        x, y = 20 + r.random() * 90 + i * 118, 24 + r.random() * 190
        m = p.box(x, y, x + 15, y + 12, .4)
        p.lift(-np.clip(p.shift(m, .7, .9) - m, 0, 1) * .12)
        p.lay(tone(colour, .9), m * .9, .36 + (p.cloud(6, 'pp', i, octaves=2) - .5) * .2)
        p.lift(m * np.maximum(step(np.abs(p.x - x - 1.4), .5, .2) + step(np.abs(p.x - x - 13.6), .5, .2), step(np.abs(p.y - y - 1.4), .5, .2) + step(np.abs(p.y - y - 10.6), .5, .2)) * .08)
    return p


def canopy(k, id: str, colour: str, hung: str, bar: str, inset: float, high_eave: float, ridge: float, valley: float, drop: float, trim=None) -> None:
    """A cloth roof any number of blocks wide: bars each second block with the cloth slung between them, pitched down to an
    eave where it ends, a valance hanging from that."""
    for across in (False, True):
        k.picture(f'textures/block/{id}{"_across" if across else ""}_cloth.png', canopy_sheet(id, colour, across))
    solids = {}
    span = 16 - inset
    sides = ('north', 'east', 'south', 'west')
    for f, across, flip in (('north', False, 0), ('south', False, 1), ('east', True, 0), ('west', True, 1)):
        s = Draped(id, along='xz', ground=False)
        s.sheet_('cloth', f'{id}{"_across" if across else ""}_cloth', (8, 8))
        for j in (0, 1):
            base = lambda x: valley + (ridge - valley) * ((16 - x if j == 0 else x) / 16) ** 1.7
            for bits in range(16):
                gone = [side for n, side in enumerate(sides) if bits >> n & 1]
                far = {'north': lambda x, z: z - inset, 'south': lambda x, z: 16 - inset - z, 'west': lambda x, z: x - inset, 'east': lambda x, z: 16 - inset - x}
                high = lambda x, z: high_eave + (base(x) - high_eave) * min([1.0] + [max(0, far[g](x, z)) / span for g in gone])
                x0, x1 = inset if 'west' in gone else 0, 16 - inset if 'east' in gone else 16
                z0, z1 = inset if 'north' in gone else 0, 16 - inset if 'south' in gone else 16
                turned = ('north' in gone or 'south' in gone) and ('west' in gone or 'east' in gone)
                both = {'north', 'south'} <= set(gone)
                xs = [x0, 5.5 if j == 0 else 10.5, x1]                  # the same in every block of a file, so that no daylight shows where two meet
                part = (xs[1] - x0) / (x1 - x0)
                if both or {'west', 'east'} <= set(gone):
                    part = .5
                elif ('north' in gone) != ('west' in gone):             # the hip runs from corner to corner through the middle point
                    part = 1 - part
                zs = [z0, z0 + (z1 - z0) * part, z1] if turned or both else [z0, z1]
                with s.only(every=('x', 2, j ^ flip), **{side: side not in gone for side in sides}):
                    for a, b in zip(xs, xs[1:]):
                        for c, d in zip(zs, zs[1:]):
                            q = [(x, high(x, z), z) for x, z in ((a, c), (a, d), (b, d), (b, c))]
                            slab(s, 'cloth', q, high((a + b) / 2, (c + d) / 2))
                    if j == 0 and 'west' not in gone:                   # the bar under the ridge
                        pts = [(0, high(0, z) - .55, z) for z in ([z0, 8, z1] if both else [z0, z1])]
                        s.tube(pts, .45, bar, sides=4, ends=False)
        for side, (a, left, right) in TURN.items():                     # the eave: its pipe, and what hangs from it
            with s.turned(('y', a, (8, 8, 8))), s.only(**{side: False}):
                z, eave = (inset, high_eave) if side in ('north', 'south') else (inset + .06, high_eave - .09)
                for x0, x1, cond in ((0, inset, {left: True}), (inset, 16 - inset, {}), (16 - inset, 16, {right: True})) if inset else ((0, 16, {}),):
                    with s.only(**cond):
                        s.tube([(x0, eave - .4, z + .15), (x1, eave - .4, z + .15)], .4, bar, sides=4, ends=False)
                        mid = (x0 + x1) / 2
                        for u, v in ((x0, mid), (mid, x1)):
                            du, dv = (.6 if u == mid else 0), (.6 if v == mid else 0)
                            s.quad([(v, eave + .25, z - .35 - dv), (v, eave - drop, z - .35 - dv), (u, eave - drop, z - .35 - du), (u, eave + .25, z - .35 - du)], hung, trim, both=True)
                for beside, u, v in ((left, inset - .35, inset), (right, 16 - inset, 16 - inset + .35)):       # round the corner
                    with s.only(**{beside: False}):
                        s.quad([(v, eave + .25, z - .35), (v, eave - drop, z - .35), (u, eave - drop, z - .35), (u, eave + .25, z - .35)], hung, both=True)
        solids[f] = s
    named = lambda f: id if f == 'north' else f'{id}_{f}'
    for f, s in solids.items():
        k.solid(named(f), s, texture=id)
    k.raw_state(id, {'variants': {f'facing={f}': k._variant(named(f), {'north': 0, 'east': 90, 'south': 180, 'west': 270}[f]) for f in solids}})
    small = pitched(id, hung, bar, 8.5 if inset > 2 else 10.5, 14.6 if inset > 2 else 13.2, 2.6)
    k.solid(f'{id}_item', small)
    k.item(id, small, f'{id}_item')
    k.show(id, *[(f'{id}[facing={f}]', x + dx, 0, z + dz) for f, dx, dz in (('north', 0, 0), ('east', 6, 0)) for x in range(5) for z in range(4)])


def pitched(id: str, hung: str, bar: str, eave: float, ridge: float, drop: float) -> Solid:
    """The roof as its item shows it: one block of it is only a flap of cloth, so in a slot it is the whole small canopy on its poles."""
    s = Solid(f'{id}_item', ground=False)
    for x in (.8, 15.2):
        for z in (.8, 15.2):
            s.box((x - .5, 0, z - .5), (x + .5, eave, z + .5), bar)
    s.box((.8, ridge - 1.9, 7.5), (15.2, ridge - 1.1, 8.5), bar, skip=('up',))
    for z0, way in ((-.4, 1), (16.4, -1)):
        q = [(16.4, ridge, 8), (16.4, eave, z0), (-.4, eave, z0), (-.4, ridge, 8)]
        flap = [(16.4, eave, z0), (16.4, eave - drop, z0 - way * .3), (-.4, eave - drop, z0 - way * .3), (-.4, eave, z0)]
        for face in (q, flap):
            s.quad(face if way > 0 else [face[3], face[2], face[1], face[0]], hung, hem if face is flap else None, both=True)
    for x, way in ((-.4, 1), (16.4, -1)):
        gable = [(x, ridge, -.4), (x, eave - drop, -.4), (x, eave - drop, 16.4), (x, ridge, 16.4)]
        peak = lambda p: p.cut(step(np.abs(p.x / p.w - .5) * 2 * (ridge - eave) - p.y / p.h * (ridge - eave + drop), -.05, .1))
        s.quad(gable if way > 0 else [gable[3], gable[2], gable[1], gable[0]], hung, peak, both=True)
    return s


def slab(s: Draped, key: str, q, middle: float) -> None:
    """Four corners seen from above; if they do not lie flat, two triangles, parted the way that keeps the crease."""
    a, b, c, d = (np.array(p, float) for p in q)
    n = np.cross(b - a, d - a)
    if abs((c - a) @ n / np.linalg.norm(n)) < .02:
        return s.lay(key, q)
    if abs((a[1] + c[1]) / 2 - middle) <= abs((b[1] + d[1]) / 2 - middle):
        s.lay(key, [a, b, c, c]), s.lay(key, [a, c, d, d])
    else:
        s.lay(key, [b, c, d, d]), s.lay(key, [b, d, a, a])


def hem(p):
    p.lift(-p.box(-9, p.h - 3, p.w + 9, p.h - 2.3, .3) * .1 + p.box(-9, 0, p.w + 9, 1.5, .5) * .05)
    p.lift((np.cos(p.x * .55) * .03) * p.y / p.h)
    eyelets(p, p.h - 1.4, 8, 4) if p.w > 6 else None
    p.lay(GRIME, step(p.y / p.h + p.cloud(6, 'low', octaves=3) * .6, .8, 1.3) * .3, .5)


@makes('military_tent_roof')
def military_tent_roof(k):
    canopy(k, 'military_tent_roof', OLIVE, 'hung_olive', 'timber:#6f6552', 5.0, 5.6, 15.3, 13.4, 6.4, hem)


@makes('desert_tent_roof')
def desert_tent_roof(k):
    canopy(k, 'desert_tent_roof', DESERT, 'hung_desert', 'timber:#6f6552', 5.0, 5.6, 15.3, 13.4, 6.4, hem)


@makes('quarantine_tarp_roof')
def quarantine_tarp_roof(k):
    canopy(k, 'quarantine_tarp_roof', OCHRE, 'hung_ochre', 'iron', .8, 12.4, 15.2, 13.3, 12.2, hem)


# --- Nets -----------------------------------------------------------------------------------------------------------


NETS = {'camouflage_net': (Tone('#3a4230', '#4d573b', '#5f6549', '#737857', '#878a69'), ('#61563f', '#777a5e', '#3e4636')),
        'desert_camouflage_net': (Tone('#6d6350', '#857963', '#9c9079', '#b0a48b', '#c2b79e'), ('#7f6b50', '#b3a98f', '#7b7565'))}


def garnish(kind: str, bw: int, bh: int) -> Paint:
    """A net dressed with cloth: broad quiet patches of colour, the cloth slit into tongues that have curled open, a hole
    behind each; where it has torn away only the cords are left."""
    base, (brown, light, dark) = NETS[kind]
    p = Paint(bw, bh, kind)
    p.fill(base, .5 + (p.cloud(70, 'broad', octaves=2) - .5) * .3)
    for colour, cell, a in ((light, 50, .62), (brown, 58, .58), (dark, 44, .62)):
        p.lay(tone(colour), step(p.cloud(cell, 'patch', colour, octaves=4, rough=.55), a, a + .035) * .85, .5)
    relief(p, p.cloud(30, 'drape', octaves=3), .3, 1.6)
    r = p.rng('tongues')
    gone = step(p.cloud(30, 'gone', octaves=4), .8, .84)
    slits, tips, foot = [], [], []
    nx, ny = bw * 4, bh * 5
    for j in range(ny):
        for i in range(nx):
            x, y = (i + .5 * (j % 2) + r.uniform(.2, .8)) * p.w / nx, (j + r.uniform(.25, .75)) * p.h / ny
            a, big = math.pi / 2 + r.normal(0, .55), r.uniform(2.1, 3.5)
            arc = lambda k_, back: [(x + math.cos(a + t) * big * k_ - math.cos(a) * back, y + math.sin(a + t) * big * k_ - math.sin(a) * back) for t in np.linspace(-1.75, 1.75, 9)]
            slits.append(arc(1, 0) + arc(.82, big * .42)[::-1])
            tips.append(arc(.8, big * .44)[2:7])
            foot.append(arc(1.12, 0)[1:8])
    many = lambda polys: p.draw(lambda d, at: [d.polygon([at(*q) for q in pl], fill=255) for pl in polys])
    line = lambda polys, w, blur=.2: p.draw(lambda d, at: [d.line([at(*q) for q in pl], fill=255, width=w, joint='curve') for pl in polys], blur)
    hole = many(slits)
    p.lift(line(tips, 5) * .085 - line(foot, 4, .3) * .06)              # the tongue's lip takes the light, the cloth under it lies in shade
    x, y = p.x, p.y
    cords = np.maximum(step(np.abs((x + y) % 8 - 4), .8, .5), step(np.abs((x - y) % 8 - 4), .8, .5))
    ragged = np.clip(gone - p.shift(gone, 0, 1.6), 0, 1)
    p.lift(-ragged * .08)
    p.lay('#6a6350' if kind[0] == 'c' else '#8a7d63', gone * cords, .5)
    p.cut(np.maximum(hole * (1 - gone), gone * (1 - cords)))
    return p


@makes('camouflage_net', 'desert_camouflage_net')
def camouflage_net(k):
    for kind in NETS:
        p = garnish(kind, 12, 12)
        k.picture(f'textures/block/{kind}_sheet.png', p)
        s = Draped(kind, along='xz', ground=False)
        s.holes = (True,)
        s.sheet_('net', f'{kind}_sheet', (12, 12))
        stuff = f'cloth:{"olive" if kind[0] == "c" else "sand"}'
        cord = 'cloth:#8d8468'
        # Slung over a line every fourth block, a long belly between; each half block a panel, its middle a little lower.
        line = [15.4, 14.1, 13.2, 12.65, 12.4, 12.7, 13.3, 14.2, 15.4]
        high = lambda n, i, z: line[n * 2 + i] - .75 * (1 - abs(z - 8) / 8) * (.5 if (n * 2 + i) % 8 == 0 else 1)

        def strips(p_, n, seed, deep):                                  # the border: the same cloth cut in tails of all lengths
            c = p.crop(n * 32 + seed * 48, seed * 72, p_.w, p_.h)
            p_.lab, p_.alpha = c.lab, c.alpha
            r, x0, keep = p_.rng('tails', seed, n), 0.0, np.zeros_like(p_.x)
            while x0 < p_.w:
                wide, long = r.uniform(3, 6.4), p_.h * r.uniform(.34, 1)
                mid = np.abs(p_.x - x0 - wide / 2 - (p_.y / p_.h) * r.uniform(-1.5, 1.5)) / wide * 2
                keep = np.maximum(keep, step(mid, .93, .8) * step(p_.y + mid * 2.6, long, long - .4))
                x0 += wide
            p_.lift(-step(p_.y, 4, 0) * .05)
            p_.lay('#6f6750', p_.box(-9, 0, 99, 1.1, .2) * .8)
            p_.cut(1 - np.maximum(keep, p_.box(-9, 0, 99, 1.1, .2)))
            p_.alpha = np.maximum(p_.alpha, p_.box(-9, 0, 99, 1.1, .2))
        for n in range(4):
            with s.only(every=('x', 4, n)):
                for i in (0, 1):
                    for z in (0, 8):
                        x0, x1 = i * 8, i * 8 + 8
                        s.lay('net', [(x0, high(n, i, z), z), (x0, high(n, i, z + 8), z + 8), (x1, high(n, i + 1, z + 8), z + 8), (x1, high(n, i + 1, z), z)])
                for side, (a, left, right) in TURN.items():
                    with s.turned(('y', a, (8, 8, 8))), s.only(**{side: False}):
                        if side in ('north', 'south'):
                            hs = [line[n * 2 + i] for i in (0, 1, 2)]
                            hs = hs if side == 'north' else hs[::-1]
                        else:
                            hs = [line[n * 2 + (0 if side == 'west' else 2)]] * 3
                            hs[1] -= .75
                        seed = 'nwse'.index(side[0])
                        for i, out in ((0, -1.7), (1, -1.3)):
                            x0, x1 = i * 8, i * 8 + 8
                            deep = 6.6 - i * .8 + (n % 2) * .7
                            s.quad([(x1, hs[i + 1] + .1, .1), (x1, hs[i + 1] - deep, out), (x0, hs[i] - deep, out), (x0, hs[i] + .1, .1)], stuff, lambda p_, n=n, i=i, seed=seed, deep=deep: strips(p_, n * 2 + i, seed, deep), both=True)
                        with s.only(**{left: False}):                   # a cord at the corner, whatever it was tied to gone or near
                            y = hs[0] if side != 'south' else hs[0]
                            s.tube([(.2, y, .2), (-.4, y - 3.4, -.5), (.2, y - 6.6, -.1), (-.3, y - 9.4, -.4)], .17, cord, sides=3)
                            s.box((-.75, y - 4, -.85), (.05, y - 3, -.05), cord)
        for n, tails in ((1, ((4.6, 5, 30, 2.4, 6.4), (11.8, 10.4, 110, 2.8, 5))), (3, ((9.4, 4.2, -20, 2.6, 5.6), (4.4, 12.2, 75, 2.2, 7.4)))):
            with s.only(every=('x', 4, n)):                             # tails that have worked loose and hang through
                for m_, (x, z, a, w, long) in enumerate(tails):
                    y = np.interp(x / 8, (0, 1, 2), line[n * 2:n * 2 + 3]) - .75 * (1 - abs(z - 8) / 8) + .1
                    dx, dz = math.cos(math.radians(a)) * w / 2, math.sin(math.radians(a)) * w / 2

                    def tail(p_, m_=m_, n=n):
                        c = p.crop(m_ * 40 + n * 90, 200 + m_ * 30, p_.w, p_.h)
                        p_.lab = c.lab
                        p_.lift(np.cos((p_.x / p_.w - .5) * 4) * .05 - .04)
                        p_.cut(1 - step(np.abs(p_.x / p_.w - .5) * 2 + (p_.cloud(5, 'edge', m_, octaves=2) - .5) * .3, 1.0 - .5 * np.clip(p_.y / p_.h, 0, 1) ** 1.5, .8 - .5 * np.clip(p_.y / p_.h, 0, 1) ** 1.5) * step(p_.y / p_.h + np.abs(p_.x / p_.w - .4) * .5, 1, .97))
                    s.quad([(x - dx, y, z - dz), (x - dx * .8, y - long, z - dz * .8 + .9), (x + dx * .8, y - long, z + dz * .8 + .9), (x + dx, y, z + dz)], stuff, tail, both=True)
        k.prop(kind, s)
        k.show(f'{kind} field', *[(f'{kind}[facing=north]', x, 0, z) for x in range(5) for z in range(4)])


# --- Quarantine ------------------------------------------------------------------------------------------------------


@makes('biohazard_banner_tarp')
def biohazard_banner_tarp(k):
    s = Draped('biohazard_banner_tarp', along='x', ground=False)
    for part in ('body', 'foot', 'head', 'both'):                       # the tarp's own cloth, with no hem of its own
        s.sheet_(part, 'quarantine_tarp_body', (8, 8))
    hang(s, 8, 0, kick=.4, turnback=0)
    for side, x in (('west', 0), ('east', 16)):                         # lapped over the next sheet and taped to it
        with s.only(**{side: False}):
            s.quad([(x + .9, 16.2, 6.3), (x + .9, -.4, 6.3), (x - .9, -.4, 6.3), (x - .9, 16.2, 6.3)], 'hung_ochre', lambda p: [p.lay('#b3b1a4', p.box(-9, y, 99, y + 3, .4) * .75) for y in (5, 17, 27)], both=True)
    rail(s, 8, 'iron', 'cloth:#8d8468')
    with s.only(up=False):                                              # folded over its rail, up behind the hem of what hangs above
        s.quad([(16, 16.3, 6.55), (16, 14.2, 7.25), (0, 14.2, 7.25), (0, 16.3, 6.55)], 'hung_ochre', both=True)

    def base(p):
        relief(p, p.cloud(24, 'w', octaves=3), .16)
        for y in (p.h * .33, p.h * .66):                                # folded in three when it was brought
            p.lift(-p.box(-9, y - 1, 99, y + .6, .5) * .05 + p.box(-9, y + .6, 99, y + 2, .5) * .045)
        for x, y in ((3.6, 3.6), (p.w - 3.6, 3.6), (3.6, p.h - 3.6), (p.w - 3.6, p.h - 3.6)):
            p.lay('#8f8d80', p.disc(x, y, 2.1))
            p.lay('#26251f', p.disc(x, y, 1.1))
            weep(p, (x,), y, (6, 14), (1.4, 2.8), strength=.4)

    def sign(p):
        base(p)
        p.lay(tone('#33322d'), (p.box(3, 7, p.w - 3, 8.6, .3) + p.box(3, p.h - 8.6, p.w - 3, p.h - 7, .3)) * .75, .5)
        biohazard(p, p.w / 2, p.h / 2 + 1.6, p.h * .33)

    def bars(p):
        base(p)
        stripes(p, 0, 7, p.w, 18, '#a88d45', '#33322d', 20, 1, worn=.3)
        for y, a, b in ((24, .12, .88), (31, .12, .7), (38, .2, .8)):
            p.lay(tone('#33322d'), p.box(p.w * a, y, p.w * b, y + 3, .3) * (1 - step(p.cloud(8, 'ink', y, octaves=3), .66, .76) * .8) * .85, .5)
        weep(p, (14, 42), 18, (10, 24), (2, 4), strength=.3)
    q = lambda: [(15.2, 14.1, 6.95), (15.2, 1.3, 6.75), (.8, 1.3, 6.75), (.8, 14.1, 6.95)]
    with s.only(every=('x', 2, 0)):
        s.quad(q(), 'vinyl:#b7ac88', sign, detail=2)
    with s.only(every=('x', 2, 1)):
        with s.only(west=False, east=False):
            s.quad(q(), 'vinyl:#b7ac88', sign, detail=2)
        with s.only(east=True):
            s.quad(q(), 'vinyl:#b7ac88', bars, detail=2)
        with s.only(east=False, west=True):
            s.quad(q(), 'vinyl:#b7ac88', bars, detail=2)
    for x, w in ((1.7, -1), (14.3, 1)):                                 # tied back at its corners
        for y in (13.3, 2.1):
            s.tube([(x, y, 6.8), (x + w * 1.2, y + (.8 if y > 8 else -.7), 7.6)], .14, 'cloth:#a39c83', sides=3, ends=False)
    k.prop('biohazard_banner_tarp', s)
    k.show('banner in a wall', *[((f'biohazard_banner_tarp[facing=north]' if (x, y) == (2, 1) else 'quarantine_tarp[facing=north,open=false]'), x, y, 0) for x in range(5) for y in range(4)])


class Clear:
    """A sheet you can see through: its half-clear parts stay so."""

    def __init__(self, p: Paint):
        self.p = p

    def image(self, **kw):
        return self.p.image(**{**kw, 'hard': False})

    def maps(self, dark=None):
        return self.p.maps(dark)


class Pane(Draped):
    """A Draped whose sheets are drawn see-through."""

    def models(self, *args, **kw) -> dict:
        out = super().models(*args, **kw)
        out[0, 0, 0]['render_type'] = 'minecraft:translucent'
        return out


@makes('quarantine_strip_curtain')
def quarantine_strip_curtain(k):
    pitch, wide = 3.2, 3.9
    for part, high in (('body', 8), ('foot', 1)):
        p = Paint(2, high, 'pvc', part).fill(tone('#a9a27d'), .5, of='plastic')
        n = np.floor(p.x / (pitch * 2)) % 10
        x = (p.x / (pitch * 2)) % 1
        r = np.random.default_rng(4).random(10)
        p.lift((r[n.astype(int)] - .5) * .07)
        p.lift(np.exp(-((x - .3) / .1) ** 2) * .1 - step(np.abs(x - .5), .36, .5) * .12)       # bowed: a streak of light down it, its edges thick
        smear = noise(1, p.W, 4 * SS, 'smear', octaves=3)
        p.lay(GRIME, np.broadcast_to(step(smear, .55, .95), (p.H, p.W)) * .35, .85)
        p.alpha[:] = .56 + step(np.abs(x - .5), .38, .5) * .3 + np.broadcast_to(step(smear, .55, .95), (p.H, p.W)) * .14
        if part == 'body':
            hands = step(p.cloud(30, 'hands', octaves=4), .6, .85) * .25    # where people pushed through
            p.lay(DUST, hands, .5)
            p.alpha += hands * .5
        else:
            mud = step(p.y / p.h + (p.cloud(9, 'mud', octaves=4) - .5) * .7, .45, 1.15)
            p.lay(MUD, mud * .7, .5)
            p.alpha = np.clip(p.alpha + mud * .4, 0, .97)
        k.picture(f'textures/block/quarantine_strip_curtain_{part}.png', Clear(p))
    s = Pane('quarantine_strip_curtain', along='xy', ground=False, dirt=.4)
    s.sheet_('body', 'quarantine_strip_curtain_body', (2, 8))
    s.sheet_('foot', 'quarantine_strip_curtain_foot', (2, 1))
    for n in range(5):
        x, z = 1.6 + n * pitch, (8.5, 7.5, 8.5, 7.5, 8.1)[n]
        a, b = max(0, x - wide / 2), min(16, x + wide / 2)
        with s.only(down=True):
            s.lay('body', [(b, 16, z), (b, 0, z), (a, 0, z), (a, 16, z)])
        with s.only(down=False):
            for odd in (0, 1):
                r = np.random.default_rng(7 + n + odd * 10)
                end = ((.6, 1.1, 6.4, .5, .9), (.8, .5, .9, 1.2, .6))[odd][n]      # one is torn off short
                dz, twist = r.uniform(-1.3, 1.3), r.uniform(-.5, .5)
                with s.only(every=('x', 2, odd)):
                    s.lay('foot', [(b, 16, z), (b, 8, z + dz * .35), (a, 8, z + dz * .35), (a, 16, z)])
                    s.lay('foot', [(b, 8, z + dz * .35), (min(16, b + twist), end + (1.4 if end > 5 else 0), z + dz), (max(0, a + twist), end, z + dz), (a, 8, z + dz * .35)])
    clamp = 'paint:#7f837c'
    with s.only(up=False):
        s.box((0, 14.7, 6.6), (16, 16, 7.25), clamp, on={'north': lambda p: ([bolt(p, x, 1.4, .8) for x in np.arange(3.2, 32, 6.4)], weep(p, (3, 16, 29), 1.6, (1, 2), strength=.4))}, skip=('west', 'east'))
        s.box((0, 14.9, 8.75), (16, 15.9, 9.3), clamp, skip=('west', 'east'))
        for side, a, b in (('west', 0, .3), ('east', 15.7, 16)):
            with s.only(**{side: False}):
                s.box((a, 14.6, 6.5), (b, 16, 9.4), clamp)
    k.prop('quarantine_strip_curtain', s)
    k.show('strip door', *[('quarantine_strip_curtain[facing=north]', x, y, 0) for x in range(2) for y in range(2)])


@makes('retractable_belt_post')
def retractable_belt_post(k):
    s = Solid('retractable_belt_post', along='x')
    s.cyl('y', (8, 8), 3.9, 0, .7, 'rubber', sides=10, caps=(False, False))
    s.cyl('y', (8, 8), 3.9, .7, 1.5, 'iron', sides=10, r2=1.7, caps=(False, True))
    s.cyl('y', (8, 8), .95, 1.4, 12.6, 'paint:#a4893f', sides=8, caps=(False, False), on=lambda p: (weep(p, (3, 12), 0, (6, 16), strength=.35), p.lay(tone('#33332f'), p.box(-9, 4, 99, 7.6, .2) * .9, .5)))
    s.cyl('y', (8, 8), 1.55, 12.5, 15.4, 'plastic:#3b3e3e', sides=8, on=lambda p: p.lift(-p.box(-9, 1, 99, 1.6, .2) * .1))
    s.cyl('y', (8, 8), 1.2, 15.4, 15.8, 'plastic:#3b3e3e', sides=8, r2=.8, caps=(False, True))
    s.box((6.1, 12.8, 7.3), (9.9, 15.1, 8.7), 'plastic:#4a4d4b', only=('west', 'east', 'up', 'down'))

    def tape(p):
        k_ = ((p.x + p.y) % 10) / 10
        p.lay(tone('#2f302e'), step(k_, .48, .52) * step(k_, 1, .97) * .9, .5)
        p.lift(-(p.box(-9, 0, 999, .5, .2) + p.box(-9, p.h - .5, 999, p.h, .2)) * .08)
        p.lay(GRIME, step(p.cloud(7, 'soil', octaves=3), .6, .9) * .4, .8)
    belt = 'vinyl:#ab9143'
    with s.only(east=True):                                             # on to the next post, a little slack
        for (x0, y0), (x1, y1) in (((9.8, 14.9), (16, 14.35)), ((16, 14.35), (22.2, 14.9))):
            s.quad([(x1, y1, 8), (x1, y1 - 1.9, 8), (x0, y0 - 1.9, 8), (x0, y0, 8)], belt, tape, both=True)
    with s.only(east=False):                                            # nobody holds it any more: it hangs out of its slot and lies on the floor
        pts = [(9.8, 14.9, 13, 8), (11.7, 13.8, 11.95, 8.05), (12.3, 9.4, 9.2, 8.3)]
        s.quad([(11.9, 14.4, 8.1), (11.7, 12.5, 8.1), (9.8, 13, 8), (9.8, 14.9, 8)], belt, tape, both=True)
        s.quad([(12.05, 14.35, 7.2), (12.4, 6.6, 7.2), (12.4, 6.6, 9.1), (12.05, 14.35, 9.1)], belt, tape, both=True)
        s.quad([(12.4, 6.6, 7.2), (11.9, .5, 6.9), (11.9, .5, 8.8), (12.4, 6.6, 9.1)], belt, tape, both=True)
        s.quad([(11.9, .5, 6.9), (14.9, .18, 5.6), (15.6, .18, 7.4), (11.9, .5, 8.8)], belt, tape, both=True)
    k.prop('retractable_belt_post', s)


@makes('decon_shower_frame')
def decon_shower_frame(k):
    s = Solid('decon_shower_frame', along='x')
    pipe, y0, y1 = 'paint:#9a8649', .9, 30.6
    chip = {'side': lambda p: weep(p, (1.5,), 2, (8, 20), strength=.4)}
    for side, x in (('west', 0), ('east', 14.4)):
        with s.only(**{side: False}):
            for z in (3.6, 10.8):
                s.box((x, y0, z), (x + 1.6, y1, z + 1.6), pipe, on=chip, skip=('up', 'down'))
                s.box((x - .3 if x else 0, 0, z - .5), (x + 1.9 if not x else 16.3, y0, z + 2.1), 'iron', on={'up': lambda p: bolts(p, 1.1, r=.7)}, skip=('down',))
            for y in (9.4, 20.6):
                s.box((x + .3, y, 5.2), (x + 1.3, y + 1, 10.8), pipe, skip=('north', 'south'))

            def curtain(p):
                relief(p, noise(1, p.W, 6 * SS, 'c', octaves=2) * np.ones((p.H, 1)), .3)
                p.lay(GRIME, step(p.cloud(9, 'g', octaves=4, stretch=2), .5, .9) * .45, .8)
                p.cut(step(p.y + (p.cloud(5, 'rip', octaves=3) - .5) * 14, p.h - 5, p.h - 4.5))
            s.quad([(x + .8, 29.4, 5.2), (x + .8, 11.4, 5.2), (x + .8, 11.4, 10.8), (x + .8, 29.4, 10.8)], 'vinyl:#aeb0a2', curtain, both=True)
            inn = 1 if x == 0 else -1                                   # the riser and its nozzles, on the inner side
            xi = x + (2.1 if x == 0 else -.5)
            s.tube([(xi, 1.6, 8), (xi, 29.8, 8)], .42, 'copper', sides=6)
            for y in (6, 14.5, 23):
                s.cyl('x', (y, 8), .55, *((xi + .2, xi + 1.3) if inn > 0 else (xi - 1.3, xi - .2)), 'brass', sides=6, **({'r2': .95} if inn > 0 else {}))
                s.box((xi - .7, y - .65, 7.3), (xi + .7, y + .65, 8.7), 'brass')
    for z in (3.6, 10.8):                                               # the head: two beams, a pipe between with its roses
        s.box((0, y1 - .1, z - .07), (16, 32, z + 1.67), pipe, on={'north': lambda p: weep(p, (4, 13, 26), 1, (1, 2)), 'down': None}, skip=('west', 'east'))
        for side, x in (('west', 0), ('east', 16)):
            with s.only(**{side: False}):
                s.box((min(x, 15.9), y1 - .1, z - .07), (max(x, .1), 32, z + 1.67), pipe, only=(side,))
    for side, x in (('west', 0), ('east', 14.4)):
        with s.only(**{side: False}):
            s.box((x + .05, y1, 5.2), (x + 1.55, 31.9, 10.8), pipe, skip=('north', 'south'))
    s.tube([(0, 30.3, 8), (16, 30.3, 8)], .42, 'copper', sides=6, ends=False)
    for x in (4, 12):
        s.cyl('y', (x, 8), .4, 29.3, 30, 'brass', sides=6, caps=(False, False))
        s.cyl('y', (x, 8), 1.5, 28.3, 29.4, 'brass', sides=8, r2=.45, cap=lambda p: [p.lift(-p.disc(p.w / 2 + math.cos(a) * r_, p.h / 2 + math.sin(a) * r_, .45) * .3) for r_ in (1, 2.1) for a in np.arange(0, 6.2, 1.05 if r_ > 1.5 else 1.57)])
    with s.only(west=False):                                            # hose, valve wheel, the notice nobody reads now
        s.tube([(2.1, 3, 8), (3, 1.4, 5.6), (2.2, 1.1, 2.6), (.8, 2.4, 2.6), (.7, 8, 3.05), (.8, 16, 3.05), (1.1, 24, 3.05), (1.2, 29.9, 3.05)], .42, 'cloth:#4b6f7c', sides=6, ends=False)
        for y in (9, 17, 25):
            s.box((.1, y, 2.55), (1.5, y + .6, 3.65), 'iron', skip=('south',))
        def wheel(p):
            c, d = p.w / 2, np.hypot(p.x - p.w / 2, p.y - p.h / 2)
            a = np.arctan2(p.y - c, p.x - c)
            p.lift(step(d, c * .74, c * .9) * .06)
            p.cut(1 - np.maximum(step(d, c * .72, c * .74) * step(d, c * .99, c * .97), step(np.abs(np.sin(a * 1.5)) * d, 1.0, .8)) * step(d, c, c * .98))
        s.quad([(3.8, 14.9, 2), (3.8, 11.1, 2), (0, 11.1, 2), (0, 14.9, 2)], 'paint:#7f4038', wheel, both=True, detail=2)
        s.cyl('z', (1.9, 13), .4, 1.6, 3.7, 'paint:#858a85', sides=6, caps=(True, False))
    with s.only(east=False):
        s.quad([(16.1, 22.4, 3.42), (16.1, 17.6, 3.42), (12.3, 17.6, 3.42), (12.3, 22.4, 3.42)], 'enamel:#b39a4c', lambda p: (frame(p, .6, .6, p.w - .6, p.h - .6, .6, .1), biohazard(p, p.w / 2, p.h / 2, 3.2)), both=True, detail=2)
    # Underfoot: a tray with a grating, a rim to step over.
    s.box((0, 0, 3), (16, .35, 13), 'zinc', only=('up',), on=lambda p: p.lay('#30383a', p.box(-9, 2, 99, p.h - 2, 1) * .5))
    for z in (2.6, 12.8):
        s.box((0, 0, z), (16, 1.1, z + .6), 'zinc', skip=('down', 'west', 'east'))
    s.quad([(0, .8, 3.2), (0, .8, 12.8), (16, .8, 12.8), (16, .8, 3.2)], 'zinc', lambda p: p.cut(1 - np.maximum(p.every(4, 1.4, 'x', 2, .1), p.every(p.h / 3, 1.2, 'y', 0, .1))))
    k.prop('decon_shower_frame', s)


# --- Windows, fish and nets ------------------------------------------------------------------------------------------


@makes('boarded_window')
def boarded_window(k):
    grey, grey_up = 'timber:#77746a', 'timber_up:#77746a'
    CASES = [(n, up) for n in (0, 1) for up in (False, True)]           # four looks, so that no pane is like the one beside or above it

    def frame_(s):
        for side, lo, hi in (('up', (0, 14.4, 6.6), (16, 16, 9.4)), ('down', (0, 0, 6.6), (16, 1.6, 9.4))):
            with s.only(**{side: False}):
                s.box(lo, hi, grey, skip=('west', 'east'))
        for side, x in (('west', 0), ('east', 14.4)):
            with s.only(**{side: False}):
                s.box((x, 0, 6.67), (x + 1.6, 16, 9.33), grey_up, skip=('up', 'down'))
        with s.only(down=False):                                        # the sill, thick with dirt
            s.box((0, 0, 5.3), (16, 1.5, 6.6), grey, on={'up': lambda p: p.lay(DUST, step(p.cloud(6, 'dust', octaves=3), .3, .7) * .7, .4), 'north': lambda p: weep(p, (5, 19, 27), 0, (2, 3), colour=GRIME, strength=.4)}, skip=('south', 'west', 'east', 'down'))
        with s.only(east=True):                                         # a glazing bar where one pane meets the next
            s.box((15.4, 0, 7.2), (16.6, 16, 8.8), grey_up, skip=('up', 'down'))
        with s.only(up=True):
            s.box((0, 15.4, 7.26), (16, 16.6, 8.74), grey, skip=('west', 'east'))

    def nailed(p):
        for x in (1.8, p.w - 1.8):
            for y in (p.h * .3, p.h * .72):
                bolt(p, x + (y > p.h / 2) * .8, y, .6, '#3b332c')
                weep(p, (x + (y > p.h / 2) * .8,), y, (2, 4), (.6, 1), strength=.5)

    WOODS = ('timber:#83725a', 'timber:#74644f', 'timber:#8b7c66', 'timber:#7b7364')

    def board(s, y, tilt, high=2.6, z=6.0, x0=.05, x1=15.95, colour=0):
        with s.turned(('z', tilt, (8, y, z))):
            s.box((x0, y - high / 2, z - .4), (x1, y + high / 2, z + .4), WOODS[colour], on={'north': nailed}, loose=True)

    def cracked(p, seed):
        """Still in its frame, a stone's hole in it, the cracks running out from that to the edges."""
        r = p.rng('hole', seed)
        c = (p.w * r.uniform(.35, .65), p.h * r.uniform(.35, .6))
        n = 9
        a = (np.arange(n) + r.uniform(-.35, .35, n)) / n * 2 * np.pi
        rad = p.h * r.uniform(.1, .26, n)
        tips = [(c[0] + math.cos(t) * q, c[1] + math.sin(t) * q) for t, q in zip(a, rad)]
        hole = p.draw(lambda d, at: d.polygon([at(*q) for q in tips], fill=255))
        rays = p.draw(lambda d, at: [d.line([at(*q), at(c[0] + math.cos(t + b) * p.h, c[1] + math.sin(t + b) * p.h)], fill=255, width=2) for q, t, b in list(zip(tips, a, r.uniform(-.2, .2, n)))[::2]])
        p.lift(rays * .15)
        p.lift(np.clip(p.shift(hole, -.9, -.9) - hole, 0, 1) * .2)
        p.cut(hole)

    def shards(p, teeth):
        """What still sits in the putty: a few big pieces, each with an edge in the frame."""
        m = p.draw(lambda d, at: [d.polygon([at(x * p.w, y * p.h) for x, y in t], fill=255) for t in teeth])
        rim = np.clip(m - p.shift(m, .9, .9), 0, 1) + np.clip(m - p.shift(m, -.9, 0), 0, 1) * .5
        p.lift(.03 + rim * .16)
        p.cut(1 - m)
    TEETH = [[[(0, 1), (0, .38), (.1, .5), (.17, .82), (.3, .9), (.36, 1)], [(1, 0), (1, .3), (.88, .22), (.8, .08), (.7, 0)], [(.62, 1), (.7, .86), (.86, .9), (1, .74), (1, 1)]],
             [[(0, 0), (.34, 0), (.26, .12), (.12, .16), (0, .42)], [(.44, 1), (.52, .66), (.58, .62), (.66, .9), (.8, .94), (.84, 1)], [(1, .52), (.93, .6), (.95, .78), (1, .84)]],
             [[(0, 1), (0, .8), (.2, .88), (.42, .7), (.5, .92), (.74, .84), (1, .52), (1, 1)]],
             [[(.2, 0), (.3, .24), (.38, .28), (.42, .1), (.6, 0)], [(0, .5), (.1, .62), (.06, .8), (0, .92)], [(.7, 1), (.84, .72), (1, .3), (1, 1)]]]
    whole, gone = Solid('boarded_window', along='xy', ground=False), Solid('boarded_window_broken', along='xy', ground=False)
    frame_(whole)
    frame_(gone)
    for i, (n, up) in enumerate(CASES):
        with whole.only(every=('x', 2, n), up=up):
            whole.quad([(16, 16, 8), (16, 0, 8), (0, 0, 8), (0, 16, 8)], 'glass', lambda p, i=i: cracked(p, i), both=True, detail=2)
            if i == 0:
                board(whole, 11.9, -5)
                board(whole, 7.8, 3.5, 2.9, colour=1)
                board(whole, 3.6, -2, 2.4, colour=2)
            elif i == 1:
                board(whole, 13.4, 2, 2.6, colour=2)
                board(whole, 9.6, -1.5, 3.1, colour=3)
                board(whole, 4.6, 4.5, 2.7, colour=0)
            elif i == 2:
                with whole.turned(('z', 2.2, (8, 8, 6))):               # a sheet of plywood, one corner come away
                    whole.box((1.2, 4.6, 5.5), (15, 13.4, 6.2), 'ply', on={'north': lambda p: (p.lay('#8b8475', .5 + (p.cloud(14, 'grey', octaves=3) - .5) * .5), bolts(p, 1.8, 9, r=.6, colour='#3b332c'), p.lay(GRIME, step(p.cloud(9, 'wet', octaves=4) + p.y / p.h * .4, .75, 1.05) * .5, .8), weep(p, (2, 11, 20, p.w - 2), 2, (5, 12), strength=.35))})
                board(whole, 3, -4, 2.3, colour=3)
            else:
                board(whole, 12.6, -3, 2.8, colour=1)
                board(whole, 5.2, 3, 2.5, colour=2)
                board(whole, 8.8, 27, 2.3, z=5.15, colour=0, x0=.9, x1=15.1)
        with gone.only(every=('x', 2, n), up=up):
            gone.quad([(15.4, 15.6, 8), (15.4, .8, 8), (.6, .8, 8), (.6, 15.6, 8)], 'glass', lambda p, i=i: shards(p, TEETH[i]), both=True, detail=2)

    def stub(s, y, long, left, tilt, colour, high=2.5):                 # what a crowbar left of a board
        x0, x1 = (0, long) if left else (16 - long, 16)
        snap = lambda p, flip: p.cut(step((p.x if flip else p.w - p.x) + (p.cloud(3, 'snap', octaves=2) - .5) * 5, 2.4, 2.1))
        with s.turned(('z', tilt, (0 if left else 16, y, 6))):
            s.quad([(x1, y + high / 2, 5.6), (x1, y - high / 2, 5.6), (x0, y - high / 2, 5.6), (x0, y + high / 2, 5.6)], WOODS[colour], lambda p: (nailed(p), snap(p, left)), both=True)
            s.box((x0 if left else x0 + 1.4, y - high / 2, 5.65), (x1 - 1.4 if left else x1, y + high / 2, 6.4), WOODS[colour], skip=('north',))
    for (n, up), pieces in zip(CASES, (((12, 4.6, True, -7, 0), (5, 5.2, False, 9, 1)), ((9.6, 3.6, False, -6, 2),), ((4.4, 6.2, True, 5, 3),), ((12.8, 4, True, 8, 1), (6.6, 3.4, False, 4, 0)))):
        with gone.only(every=('x', 2, n), up=up):
            for q in pieces:
                stub(gone, *q)
            if (n, up) == (1, False):                                   # one hangs from its last nail
                with gone.turned(('z', 64, (14.4, 13.4, 5.4))):
                    gone.box((3.6, 12.2, 4.8), (15.2, 14.5, 5.5), WOODS[2], on={'north': nailed})
    k.states('boarded_window', {'broken=false': whole, 'broken=true': gone}, models={'broken=false': 'boarded_window', 'broken=true': 'boarded_window_broken'})
    for o in ('false', 'true'):
        k.show(f'windows broken={o}', *[(f'boarded_window[facing=north,broken={o}]', x, y, 0) for x in range(3) for y in range(2)])


@makes('fishing_net_pile')
def fishing_net_pile(k):
    """A trawl net flaked down on the quay: gathered in long soft rolls laid to and fro, its corks all to one side."""
    s = Solid('fishing_net_pile', dirt=.7)
    colours = ('cloth:#5e6a5e', 'cloth:#546157', 'cloth:#6a7365')

    def gathered(p, seed):                                              # the strands run along the roll, the knots show only here and there
        long = p.w >= p.h
        p.lift((noise(p.H, p.W, (5 if long else 26) * SS, 'g', seed, *p.key, octaves=3, stretch=.18 if long else 5) - .5) * .22)
        g = (np.abs((p.x + p.y) % 3.4 - 1.7), np.abs((p.x - p.y) % 3.4 - 1.7))
        p.lift(np.maximum(step(g[0], .7, .3), step(g[1], .7, .3)) * .045 - .02)

    def roll(pts, r, seed, colour, n=6, flat=.8):
        """A soft roll through some points: its rings upright and square to the way it goes."""
        pts = np.array(pts, float)
        play = np.random.default_rng(seed)
        rings = []
        for i, c in enumerate(pts):
            d = pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]
            d[1] *= .4
            d /= np.linalg.norm(d)
            u = np.cross((0, 1, 0), d)
            u /= np.linalg.norm(u)
            v = np.cross(d, u)
            k_ = r * play.uniform(.86, 1.16) * (.62 if i in (0, len(pts) - 1) else 1)
            rings.append([tuple(c + u * math.cos(2 * math.pi * j / n + .2) * k_ * 1.16 + v * math.sin(2 * math.pi * j / n + .2) * k_ * flat) for j in range(n)])
        loft(s, rings, colour, lambda p, span, side: gathered(p, (seed, side)), skip=(n * 2 // 3,), caps=(True, True), detail=2)      # its underside nobody sees
    s.box((3, 0, 3), (13, 3.4, 13.4), 'flat:#2c3833', skip=('down',), hollow=True)
    # Three layers, each narrower than the one it lies on and laid across it.
    roll([(1.2, 1.4, 5.6), (3.4, 1.7, 2.7), (8, 1.9, 1.9), (13, 1.7, 2.6), (14.7, 1.5, 5.4)], 1.95, 1, colours[0])
    roll([(14.8, 1.3, 6.2), (14.4, 1.7, 9.8), (13.2, 1.8, 13), (8.4, 1.9, 14.2), (3.6, 1.7, 13.4)], 1.95, 2, colours[1])
    roll([(4.4, 1.4, 13.6), (1.8, 1.7, 11.6), (1.4, 1.8, 8.4), (2, 1.5, 5)], 1.85, 3, colours[2])
    roll([(3, 4, 11.6), (5.4, 4.5, 6), (9.4, 4.6, 4), (12.4, 4.2, 6.2)], 1.9, 4, colours[1])
    roll([(12.6, 4, 5), (12.3, 4.4, 9.4), (9, 4.7, 12), (5, 4.3, 11.8)], 1.85, 5, colours[0])
    roll([(5.6, 5.2, 10.6), (6.8, 6.7, 7.6), (10.2, 6.6, 8.2), (11.4, 5, 10.8)], 1.8, 6, colours[2])

    roll([(4.4, .5, .5), (8, .55, -.5), (12.6, .55, .2), (15.6, .45, 1.8)], 1.7, 7, colours[2], n=6, flat=.32)     # its loose end, trodden flat
    # The cork line, looped down one side; the floats were orange once.
    path = [(2.2, 3.1, 3.8), (4.2, 5.4, 4.2), (6.4, 7.6, 5.6), (9.6, 7.5, 6), (12.4, 5.6, 4), (14.6, 3.2, 3.4), (16, .7, 1.6)]
    s.tube(path, .2, 'cloth:#9d947a', sides=3, ends=False)
    far = np.concatenate([[0], np.cumsum([math.dist(a, b) for a, b in zip(path, path[1:])])])
    for i, (a, b) in enumerate(zip(path, path[1:])):
        for at in [1.4 + 2.7 * j for j in range(12) if far[i] <= 1.4 + 2.7 * j < far[i + 1]]:
            c = [u + (v - u) * (at - far[i]) / (far[i + 1] - far[i]) for u, v in zip(a, b)]
            yaw = math.degrees(math.atan2(-(b[2] - a[2]), b[0] - a[0]))
            rise = math.degrees(math.atan2(b[1] - a[1], math.hypot(b[0] - a[0], b[2] - a[2])))
            with s.turned(('y', yaw, c), ('z', rise, c)):
                s.cyl('x', (c[1] + .2, c[2]), .66, c[0] - .8, c[0] + .8, ('plastic:#8a6b52', 'plastic:#93815f', 'plastic:#7f5d49')[round(at / 2.7) % 3], sides=6)
    s.tube([(2.6, 1, 15.4), (5, .3, 16.4), (9, .3, 16.6), (12.6, .3, 15.9), (15.6, .3, 13)], .24, 'cloth:#8f866c', sides=3)
    k.prop('fishing_net_pile', s)


@makes('fish_drying_rack')
def fish_drying_rack(k):
    s = Solid('fish_drying_rack', along='x')
    pole = 'timber_up:#77705f'
    for side, x, lean in (('west', 1.2, 1.5), ('east', 14.8, -2)):
        with s.only(**{side: False}):
            with s.turned(('z', lean, (x, 0, 8))):
                s.cyl('y', (x, 8), .85, 0, 15.9, pole, sides=6, r2=.65, caps=(False, True))
                for y in (13.6, 7.1):
                    s.box((x - 1, y - .7, 7), (x + 1, y + .9, 9.05), 'cloth:#93896c', only=SIDES_)
            s.tube([(x + (.4 if x < 8 else -.4), 9, 8.4), (x, .2, 12.6)], .45, 'timber_up:#77705f', sides=6)
    with s.only(every=('x', 3), west=True):
        s.cyl('y', (0, 8.8), .8, 0, 15.6, pole, sides=6, caps=(False, True))
        s.box((-1, 13, 7.32), (1, 14.6, 9.8), 'cloth:#93896c', only=SIDES_)
    for y, r_ in ((13.8, .55), (7.2, .4)):
        s.tube([(0, y, 8), (5, y - .25, 8.05), (11, y - .2, 7.95), (16, y, 8)], r_, 'timber:#77705f', sides=6, ends=False)
        for side, x0, x1 in (('west', -1.4, 0), ('east', 16, 17.2)):
            with s.only(**{side: False}):
                s.tube([(x0, y + .1, 8), (x1, y, 8)], r_, 'timber:#77705f', sides=6)

    def fish(p, seed):
        """Split down the back and spread: two pale flanks with the bones between, the head halved, the tail below."""
        w, h, c = p.w, p.h, p.w / 2
        side = [(0, .05), (.07, .0), (.2, .03), (.29, .1), (.3, .17), (.4, .24), (.46, .36), (.43, .5), (.32, .64), (.17, .76), (.08, .83), (.1, .87), (.36, 1), (.12, .965), (0, .945)]
        m = p.draw(lambda d, at: d.polygon([at(c + q[0] * w, q[1] * h) for q in side] + [at(c - q[0] * w, q[1] * h) for q in side[::-1]], fill=255))
        x, y = np.abs(p.x - c) / w, p.y / h
        wide = np.interp(y, [q[1] for q in side[4:11]], [q[0] for q in side[4:11]])
        p.fill(Tone('#5b4a37', '#8a7455', '#ab9470', '#c4b08d', '#d6c6a6'), np.clip(.72 - x * .5 + (p.cloud(8, 'f', seed, octaves=3) - .5) * .35, 0, 1))
        p.lay('#5f625e', step(x, wide - .07, wide - .03) * step(y, .17, .2) * .85)       # the skin turns over at the rim, grey and shining
        p.lay('#5a4030', step(x, .032, .015) * step(y, .18, .22) * .85)
        bones = step(np.abs(((y * h - x * w * .9) % 4.4) - 2.2), .6, .3) * step(x, wide - .08, wide - .16) * step(y, .22, .27) * step(y, .74, .68)
        p.lift(-bones * .09)
        p.lay(tone('#5d5b55'), np.maximum(step(y, .185, .16), step(y, .81, .84)) * .85, .5)
        for q in (-1, 1):
            p.lay('#b9b3a0', p.disc(c + q * w * .15, h * .095, 1.7))
            p.lay('#1f1d1a', p.disc(c + q * w * .15, h * .095, 1.1))
        p.cut(1 - m)

    def squid(p, seed):
        w, h, c = p.w, p.h, p.w / 2
        half = [(0, 0), (.2, .06), (.44, .14), (.3, .24), (.26, .42), (.22, .58), (.1, .62), (.16, .72), (.1, .8), (.2, 1), (.08, .84), (.05, .98), (0, .8)]
        m = p.draw(lambda d, at: d.polygon([at(c + q[0] * w, q[1] * h) for q in half] + [at(c - q[0] * w, q[1] * h) for q in half[::-1]], fill=255))
        p.fill(Tone('#5a3f33', '#86644d', '#ab8a69', '#c3a786'), np.clip(.62 - np.abs(p.x - c) / w * .6 + (p.cloud(4, 's', seed, octaves=3) - .5) * .4, 0, 1))
        p.cut(1 - m)
    # Nose down from the poles, a bit askew; one string is bare, one has its last tail left.
    hung = [(0, 2.6, 13.4, 3.6, 7.6, 3, fish, 1), (0, 6.4, 13.2, 3.9, 8.2, -4, fish, 2), (0, 10.2, 13.2, 3.4, 8.2, 5, squid, 3), (0, 13.8, 13.4, 3.4, 6.6, -6, fish, 4),
            (0, 4, 6.9, 3.2, 6.4, 4, squid, 5), (0, 8.4, 6.9, 3.4, 6.6, -3, fish, 6),
            (1, 3.4, 13.3, 3.3, 6.4, -5, fish, 7), (1, 11.4, 13.2, 4.1, 8.8, 4, fish, 8), (1, 2.4, 6.9, 3.5, 6.8, 2, fish, 9), (1, 6.2, 6.9, 3.2, 5.8, -5, fish, 10), (1, 13, 6.9, 3.1, 6.2, 5, squid, 11),
            (2, 2.2, 13.4, 3.4, 7.8, -3, squid, 12), (2, 5.6, 13.3, 3.4, 8.4, 4, squid, 13), (2, 9.2, 13.2, 3.7, 7.4, -2, fish, 14), (2, 13.2, 13.3, 3.8, 8, 5, fish, 15), (2, 11, 6.9, 3.5, 6.6, -4, fish, 16)]
    for n, x, y, w, h, tilt, what, seed in hung:
        z = 7.25 if seed % 2 else 8.75
        with s.only(every=('x', 3, n)), s.turned(('z', tilt, (x, y, 8)), ('y', tilt * 4, (x, y, z))):
            s.quad([(x + w / 2, y, z), (x + w / 2, y - h, z), (x - w / 2, y - h, z), (x - w / 2, y, z)], 'paper', lambda p, f=what, n=seed: f(p, n), both=True, detail=2)
            s.box((x - .35, y - .3, min(z, 8) - .1), (x + .35, y + .9, max(z, 8) + .1), 'cloth:#93896c', only=('north', 'south', 'west', 'east'))
    for n, x, y in ((0, 12.2, 7.1), (1, 7.4, 13.4), (2, 5, 7.1)):       # a string whose fish somebody took
        with s.only(every=('x', 3, n)):
            s.tube([(x, y, 8), (x + .3, y - 2.5, 8.1), (x + .1, y - 3.2, 8)], .12, 'cloth:#93896c', sides=3)
    k.prop('fish_drying_rack', s)


SIDES_ = ('north', 'south', 'west', 'east')


@makes('caution_a_frame')
def caution_a_frame(k):
    s = Solid('caution_a_frame')
    yellow = 'plastic:#ab9142'

    def face(p):
        ink, u = tone('#2f2f2c'), p.w / 22
        frame(p, 1.4 * u, 1.4 * u, p.w - 1.4 * u, p.h - 1.4 * u, .8 * u, .08)        # a moulded ridge
        c, top, low = p.w / 2, 2.6 * u, 13.2 * u
        tri = lambda q: [(c, top + q * 1.9 * u), (c - (7 - q * 1.6) * u, low - q * u), (c + (7 - q * 1.6) * u, low - q * u)]
        out, inn = (p.draw(lambda d, at, q=q: d.polygon([at(*x) for x in tri(q)], fill=255)) for q in (0, 1.35))
        w = 1 - step(p.cloud(5 * u, 'ink', octaves=3), .66, .78) * .75
        p.lay(ink, (out - inn) * w * .95, .5)
        p.lay(ink, np.maximum(p.draw(lambda d, at: d.polygon([at(c - .9 * u, 6.4 * u), at(c + .9 * u, 6.4 * u), at(c + .5 * u, 9.9 * u), at(c - .5 * u, 9.9 * u)], fill=255)), p.disc(c, 11.1 * u, .75 * u, .2)) * w, .5)
        for y, a in ((15, .74), (17, .5)):
            p.lay(ink, p.box(c - p.w * a / 2, (y - .5) * u, c + p.w * a / 2, (y + .5) * u, .2) * w * .8, .5)
        p.lay(MUD, step(p.y / p.h + p.cloud(6 * u, 'mud', octaves=3) * .45, .95, 1.3) * .6, .4)
        scratch(p, 4 * u, 13 * u, 8 * u, 17 * u, '#c9b987', .5, .5)
    slope = 15.5
    for turns in ((), (('y', 180, (8, 0, 8)),)):
        with s.turned(('x', slope, (8, 13.2, 7.4)), *turns):
            for x0, x1, y0, y1 in ((2.4, 13.6, 1.4, 11.2), (2.4, 5.4, 11.2, 12.4), (10.6, 13.6, 11.2, 12.4), (2.4, 13.6, 12.4, 13.6), (2.4, 5.2, -.05, 1.4), (10.8, 13.6, -.05, 1.4)):
                e = .05 if turns else 0                                 # one leaf a hair narrower, so the two never share a side
                s.box((x0 + e, y0, 6.9), (x1 - e * 2, y1, 7.7), yellow, on={'north': face} if y1 == 11.2 else None, detail=2 if y1 == 11.2 else 1)
    for x in (2.1, 13.5):
        s.cyl('x', (13.3, 8), .6, x, x + .4, 'plastic:#3b3e3e', sides=6)
    s.tube([(2.9, 5.6, 6), (2.9, 4.7, 8), (2.9, 5.6, 10)], .16, 'steel', sides=3, ends=False)
    k.prop('caution_a_frame', s)
