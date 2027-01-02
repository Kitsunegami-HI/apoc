"""Things built from shapes and materials: give the boxes and say what each is made of, and every face comes out painted.

A {@link Solid} is a list of shapes in sixteenths of a block (y up, the front faces north, z = 0), any number of blocks
big. Each face takes its material's paint where it lies, so a surface runs on from shape to shape; then come the things the
eye reads as real: the dark of corners and undersides (worked out from the shapes themselves), bare or lighter edges where
hands and weather wear them, dirt where it gathers. {@code on} puts things on a face (bolts, seams, vents, lettering:
marks.py) before it is worn, so they age with it.

    s = Solid('jersey_barrier')
    s.box((0, 0, 3), (16, 3, 13), 'concrete', on={'north': lambda p: chevrons(p, ...)})
    s.cyl('x', (8, 8), 3, 0, 16, 'steel')
    s.write(assets, 'jersey_barrier')

Faces nobody can see are left out, and two faces in one plane that overlap (they would flicker) stop the build. A model
bigger than a block is cut into one model a block with {@link Solid#write_cells}. What a block model's boxes cannot do (free
turns, round things) comes out as {@code apoc_fx:kit} quads.

Blocks that stand in rows: {@code Solid(name, along='x')} makes the paint run on from one block to the next, and
{@code with s.only(west=False): ...} builds what shows only where the row ends (a post, a cap, a closed side); up=False is the
top course, down=False the foot, {@code every=('x', 3)} each third block.
"""
from __future__ import annotations

import json
import math
from contextlib import contextmanager
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable

import numpy as np
from PIL import Image

from .few import flat, save
from .stuff import of_mat, paste
from .stuff import write as write_maps
from .surface import SS, STUFF, Paint, Tone, noise, seed_of, step

FACES = ('north', 'south', 'west', 'east', 'up', 'down')
SIDES = FACES[:4]
NORMAL = {'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}
EPS = 0.02
REACH = 9.0                              # how far off, in sixteenths, a shape still darkens a corner


@dataclass
class Mat:
    """A material: a sheet that wraps, and how it wears. {@code edge}: how much lighter a worn edge is (below 0: darker);
    {@code chip}: what shows where an edge is knocked off, over {@code chips} of it; {@code grime}, {@code ao}: how much dirt
    gathers and how dark corners get, 0..1; {@code clear}: it has holes (leaves, mesh)."""
    sheet: Callable[[], Paint]
    edge: float = 0.06
    chip: Tone | None = None
    chips: float = 0.0
    grime: float = 0.4
    ao: float = 0.75
    lit: bool = False
    clear: bool = False
    dirt: Tone = field(default_factory=lambda: Tone('#2b2c29', '#4a463c'))
    made: Paint | None = None
    of: str | None = None                                               # its stuff (stuff.py), where its own strokes say none

    def paint(self) -> Paint:
        if self.made is None:
            self.made = self.sheet()
            if self.of:
                self.made.unless_said(self.of)
        return self.made


@dataclass(frozen=True)
class Cond:
    """Where a part of a block shows: the same block on every side of {@code joined}, on none of {@code apart}, and at each
    {@code every}th block (axis, step, offset)."""
    joined: frozenset = frozenset()
    apart: frozenset = frozenset()
    every: tuple | None = None

    def meets(self, o: 'Cond | None') -> bool:
        """Whether both can show at once."""
        return o is None or not (self.joined & o.apart or o.joined & self.apart
                                 or self.every and o.every and self.every[:2] == o.every[:2] and self.every[2] != o.every[2])

    def within(self, o: 'Cond | None') -> bool:
        """Whether {@code o} always shows where this does."""
        return o is None or o.joined <= self.joined and o.apart <= self.apart and o.every in (None, self.every)

    def spec(self) -> dict:
        out: dict = {}
        if self.joined or self.apart:
            out['when'] = {f: f in self.joined for f in FACES if f in self.joined or f in self.apart}
        if self.every:
            out['every'] = list(self.every)
        return out


ALWAYS = Cond()


@dataclass
class Hull:
    """A convex shape as its planes: what is inside has n . x <= d for each."""
    n: np.ndarray
    d: np.ndarray
    lo: np.ndarray
    hi: np.ndarray
    cond: Cond = ALWAYS

    def inside(self, p: np.ndarray, slack: float = 0.0) -> np.ndarray:
        return np.all(p @ self.n.T <= self.d + slack, axis=-1)

    def near(self, p: np.ndarray, v: np.ndarray) -> np.ndarray:
        """How far along each direction (R, 3) from each point (T, 3) the shape begins; infinity if it is missed."""
        gap = self.d - p @ self.n.T                                     # (T, F)
        speed = v @ self.n.T                                            # (R, F)
        with np.errstate(divide='ignore', invalid='ignore'):
            t = gap[:, None, :] / speed[None, :, :]
        going_in, out = speed[None] < -1e-9, speed[None] > 1e-9
        t0 = np.where(going_in, t, -np.inf).max(-1)
        t1 = np.where(out, t, np.inf).min(-1)
        miss = np.any((np.abs(speed)[None] <= 1e-9) & (gap[:, None, :] < 0), -1)
        return np.where((t0 < t1) & (t1 > 1e-4) & ~miss, np.maximum(t0, 0), np.inf)


@dataclass
class Patch:
    """A flat face: its texture's top left lies on p, its width runs along u and its height along v. {@code poly}: its
    corners in parts of u and v, if it is not the whole parallelogram."""
    p: np.ndarray
    u: np.ndarray
    v: np.ndarray
    n: np.ndarray
    mat: str
    on: Callable | None = None
    hull: int = -1
    box: int = -1                                                       # which box it is a face of, and which face
    face: str = ''
    poly: list | None = None
    detail: float = 1.0
    round: bool = False                                                 # its sides run on round a curve: no worn edge there
    offset: tuple = (0.0, 0.0)
    lit: int = 0
    shade: bool = True
    keep: bool = False
    cull: bool = True
    image: Image.Image | None = None
    corners: np.ndarray | None = field(default=None, compare=False)     # how much darker its corners are, texel for texel
    maps: tuple[Image.Image, Image.Image] | None = None                 # what shaders read of it
    uv: tuple = (0, 0, 0, 0)                                            # where its image is on the sheet, in texels, exactly
    cond: Cond = ALWAYS
    name: str = ''
    twin: 'Patch | None' = None                                         # the face of another thing that it has its picture of: together()
    near: np.ndarray | None = field(default=None, compare=False)        # in whose block of a big thing it is drawn, if not in that of its middle: a point there
    against: str = ''                                                   # a free face that a whole block on this side hides: nothing is drawn of it there
    lent: tuple | None = field(default=None, compare=False)             # its picture is another thing's, on that one's sheet: the sheet's name, and the thing
    shows: list | None = field(default=None, compare=False)             # where on its picture (0..1) each of its corners is, if that is not where it is on the face

    def corner(self, a: float, b: float) -> np.ndarray:
        return self.p + self.u * a + self.v * b

    def alike(self) -> tuple:
        """What two faces have in common that the same hands drew, wherever each was turned to: its name (its place in its own
        frame) and all that says how big its picture is."""
        return (self.name, self.mat, self.detail, self.lit, self.round, *(round(float(np.linalg.norm(v)), 2) for v in (self.u, self.v)),
                None if self.poly is None else tuple(round(float(c), 3) for q in self.poly for c in q))


@dataclass
class Boxed:
    lo: tuple
    hi: tuple
    turn: tuple | None
    shade: bool = True
    lit: int = 0
    cond: Cond = ALWAYS


def rotation(axis: str, degrees: float) -> np.ndarray:
    a, b = {'x': (1, 2), 'y': (2, 0), 'z': (0, 1)}[axis]
    m = np.eye(3)
    c, s = math.cos(math.radians(degrees)), math.sin(math.radians(degrees))
    m[a, a], m[a, b], m[b, a], m[b, b] = c, -s, s, c
    return m


def num(v: float):
    v = round(float(v), 4) + 0.0
    return int(v) if v == int(v) else v


def _directions(count: int = 36) -> np.ndarray:
    """Directions over the half sphere round +z, thicker towards the middle (as light falls)."""
    k = np.arange(count)
    r, a = np.sqrt((k + .5) / count), k * 2.399963
    return np.stack([r * np.cos(a), r * np.sin(a), np.sqrt(1 - r * r)], -1)


class Solid:
    """{@code res}: texels to a block. {@code ground}: it stands on the ground, which darkens and dirties its foot.
    {@code along}: the axes ('x', 'xy') along which the same block goes on, every {@code span} sixteenths."""

    def __init__(self, name: str, res: int = 32, ground: bool = True, dirt: float = 1.0, wear: float = 1.0, along: str = '', span: float = 16):
        self.name, self.res, self.ground, self.dirt, self.wear, self.along, self.span = name, res, ground, dirt, wear, along, span
        self.conds: list[Cond] = [ALWAYS]
        self.alike: tuple[str, ...] = ()                                    # what of its state a neighbour must share for {@link #only} to count it as the same
        self.patches: list[Patch] = []
        self.hulls: list[Hull] = []
        self.boxes: list[Boxed] = []
        self.stack: list[tuple[np.ndarray, np.ndarray]] = [(np.eye(3), np.zeros(3))]
        self.sheet: Image.Image | None = None
        self.maps: tuple[Image.Image, Image.Image] | None = None            # what shaders read of it (stuff.py), laid as the sheet is

    # -- placing --------------------------------------------------------------------------------------------------
    def turned(self, *turns, move=(0, 0, 0)) -> 'Solid._Turned':
        """{@code with s.turned(('y', 30, (8, 0, 8))): ...}: what is built inside is turned, one turn after another, then
        moved."""
        return Solid._Turned(self, turns, move)

    class _Turned:
        def __init__(self, solid, turns, move):
            self.solid, self.turns, self.move = solid, turns, move

        def __enter__(self):
            m, t = np.eye(3), np.zeros(3)
            for axis, deg, about in self.turns:
                r, o = rotation(axis, deg), np.array(about, float)
                m, t = r @ m, r @ (t - o) + o
            t = t + np.array(self.move, float)
            m0, t0 = self.solid.stack[-1]
            self.solid.stack.append((m0 @ m, m0 @ t + t0))
            return self.solid

        def __exit__(self, *exc):
            self.solid.stack.pop()

    @contextmanager
    def only(self, every: tuple | None = None, **sides: bool):
        """{@code with s.only(east=False): ...}: what is built inside shows only where the same block (facing the same way) is
        not on the east side; east=True: only where it is. {@code every}: ('x', step[, offset]), each so many blocks along an
        axis. Ones inside another add up."""
        was = self.conds[-1]
        if every:
            every = (every[0], every[1], every[2] if len(every) > 2 else 0)
        self.conds.append(Cond(was.joined | {k for k, v in sides.items() if v}, was.apart | {k for k, v in sides.items() if not v}, every or was.every))
        if any(k not in FACES for k in sides) or self.conds[-1].joined & self.conds[-1].apart:
            raise ValueError(f'{self.name}: only({sides}) cannot be')
        try:
            yield self
        finally:
            self.conds.pop()

    # -- shapes ---------------------------------------------------------------------------------------------------
    def box(self, lo, hi, mat, on: dict | Callable | None = None, only=FACES, skip=(), turn=None, detail: float = 1.0,
            loose: bool = False, lit: int = 0, shade: bool = True, hollow: bool = False, keep: bool = False, name: str = '') -> None:
        """A box. {@code mat}: a material's name, or names by face ('side' for the four sides, 'all' for the rest).
        {@code on}: painters by face (or one for all), called with the face's Paint. {@code turn}: (axis, degrees, about); a
        multiple of 22.5 up to 45 stays a plain model box. {@code loose}: it does not share its paint's run with its
        neighbours (a sandbag, a crate). {@code hollow}: it hides and shades nothing (a mesh, a pane). {@code keep}: leave no
        face out, seen or not."""
        lo, hi = tuple(map(float, lo)), tuple(map(float, hi))
        if any(a > b for a, b in zip(lo, hi)):
            raise ValueError(f'{self.name}: box from {lo} to {hi} is inside out')
        m, t = self.stack[-1]
        plain = len(self.stack) == 1
        r, o = np.eye(3), np.zeros(3)
        if turn:
            r, o = rotation(turn[0], turn[1]), np.array(turn[2], float)
            plain = plain and abs(turn[1]) in (22.5, 45)
        place = lambda q: m @ (r @ (np.array(q, float) - o) + o) + t
        spin = lambda q: m @ (r @ np.array(q, float))
        x0, y0, z0, x1, y1, z1 = *lo, *hi
        hull = -1
        if not hollow:
            hull = self._hull([(spin(NORMAL[f]), place((x1 if NORMAL[f][0] > 0 else x0, y1 if NORMAL[f][1] > 0 else y0, z1 if NORMAL[f][2] > 0 else z0))) for f in FACES],
                              [place((x, y, z)) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)])
        index = -1
        if plain:
            index = len(self.boxes)
            self.boxes.append(Boxed(lo, hi, turn, shade, lit, self.conds[-1]))
        shift = (seed_of(self.name, len(self.patches)) % 97, seed_of(self.name, len(self.patches), 1) % 89) if loose else (0.0, 0.0)
        frames = {'north': ((x1, y1, z0), (x0 - x1, 0, 0), (0, y0 - y1, 0)), 'south': ((x0, y1, z1), (x1 - x0, 0, 0), (0, y0 - y1, 0)),
                  'east': ((x1, y1, z1), (0, 0, z0 - z1), (0, y0 - y1, 0)), 'west': ((x0, y1, z0), (0, 0, z1 - z0), (0, y0 - y1, 0)),
                  'up': ((x0, y1, z0), (x1 - x0, 0, 0), (0, 0, z1 - z0)), 'down': ((x0, y0, z1), (x1 - x0, 0, 0), (0, 0, z0 - z1))}
        for f in FACES:
            if f not in only or f in skip:
                continue
            name_ = mat if isinstance(mat, str) else mat.get(f) or (mat.get('side') if f in SIDES else None) or mat.get('all')
            if name_ is None:
                continue
            p, u, v = frames[f]
            if min(np.abs(u).max(), np.abs(v).max()) < 1e-6:
                continue
            fn = on if callable(on) else (on or {}).get(f) or ((on or {}).get('side') if f in SIDES else None)
            self.patches.append(Patch(place(p), spin(u), spin(v), spin(NORMAL[f]), name_, fn, hull, index, f, detail=detail, offset=shift, lit=lit,
                                      shade=shade, keep=keep, name=f'{name or "box"} {lo}-{hi} {f}', cond=self.conds[-1]))

    def _hull(self, planes, corners) -> int:
        n = np.array([a / np.linalg.norm(a) for a, _ in planes])
        c = np.array(corners)
        self.hulls.append(Hull(n, np.array([a @ q for a, (_, q) in zip(n, planes)]), c.min(0), c.max(0), self.conds[-1]))
        return len(self.hulls) - 1

    def cyl(self, axis: str, centre, r: float, lo: float, hi: float, mat, sides: int = 8, r2: float | None = None, on: Callable | None = None,
            cap: Callable | None = None, caps=(True, True), phase: float = 0.5, detail: float = 1.0, hollow: bool = False, lit: int = 0,
            shade: bool = True, name: str = '') -> None:
        """A round thing along an axis from {@code lo} to {@code hi}; {@code centre}: its other two coordinates, in the order
        x, y, z. {@code r2}: its radius at the far end. {@code mat}: a name, or (side, caps). {@code on} paints the side unrolled
        (u goes once round), {@code cap} each end."""
        side_mat, cap_mat = (mat, mat) if isinstance(mat, str) else mat
        r2 = r if r2 is None else r2
        k = 'xyz'.index(axis)
        a, b = [i for i in range(3) if i != k]
        if axis == 'y':
            a, b = b, a                                                 # so that going round is the same way seen from above
        cc = dict(zip([i for i in range(3) if i != k], centre))

        def at(i, h, rad):
            q = np.zeros(3)
            t = 2 * math.pi * (i + phase) / sides
            q[k], q[a], q[b] = h, cc[a] + rad * math.cos(t), cc[b] + rad * math.sin(t)
            return q
        m, t = self.stack[-1]
        P = lambda q: m @ q + t
        planes, corners, strips = [], [], []
        for i in range(sides):
            p0, p1, q0, q1 = at(i, lo, r), at(i + 1, lo, r), at(i, hi, r2), at(i + 1, hi, r2)
            corners += [P(p0), P(q0)]
            mid = (p0 + p1 + q0 + q1) / 4
            out = np.cross(p1 - p0 if r >= r2 else q1 - q0, (q0 + q1 - p0 - p1) / 2)
            axis_pt = np.zeros(3)
            axis_pt[k], axis_pt[a], axis_pt[b] = mid[k], cc[a], cc[b]
            if out @ (mid - axis_pt) < 0:
                out = -out
            out = out / np.linalg.norm(out)
            planes.append((m @ out, P(mid)))
            strips.append((i, p0, p1, q0, q1, m @ out))
        e = np.eye(3)[k]
        planes += [(m @ -e, P(at(0, lo, 0))), (m @ e, P(at(0, hi, 0)))]
        hull = -1 if hollow else self._hull(planes, corners)
        wide = 2 * r * math.sin(math.pi / sides)
        for i, p0, p1, q0, q1, n in strips:
            # The texture's top is the far end; seen from outside it runs to the right.
            tl, tr, bl, br = q0, q1, p0, p1
            if np.dot(np.cross(P(tr) - P(tl), P(bl) - P(tl)) if np.linalg.norm(tr - tl) > 1e-9 else np.cross(P(br) - P(bl), P(bl) - P(tl)), n) > 0:
                tl, tr, bl, br = tr, tl, br, bl
            i_ = i if tl is q0 else sides - 1 - i
            p, u, v = P(bl) - (P(bl) - P(tl)), P(tr) - P(tl), P(bl) - P(tl)
            poly = None
            if abs(r - r2) > 1e-6:                                      # a cone: a trapezoid within the wider end's rectangle
                wide_end = br - bl if r > r2 else tr - tl
                u = m @ wide_end
                mt, mb = (P(tl) + P(tr)) / 2, (P(bl) + P(br)) / 2
                p, v = mt - u / 2, mb - mt
                w = np.linalg.norm(u)
                ft, fb = np.linalg.norm(tr - tl) / w, np.linalg.norm(br - bl) / w
                poly = [(.5 - ft / 2, 0), (.5 - fb / 2, 1), (.5 + fb / 2, 1), (.5 + ft / 2, 0)]
            fn = None
            if on:
                fn = _strip(on, i_, sides, wide, abs(hi - lo))
            self.patches.append(Patch(p, u, v, n, side_mat, fn, hull, -1, '', poly, detail, True, (i_ * wide * self.res / 16, 0.0), lit, shade,
                                      name=f'{name or "cyl"} {axis} {centre} r{r} side {i}', cond=self.conds[-1]))
        for end, h, rad, s in ((0, lo, r, -1), (1, hi, r2, 1)):
            if not caps[end] or rad < 1e-3:
                continue
            n = m @ (e * s)
            # A square round the end, cut to its corners.
            ua, vb = (np.array(q, float) for q in {('x', 1): ((0, 0, -1), (0, -1, 0)), ('x', -1): ((0, 0, 1), (0, -1, 0)), ('y', 1): ((1, 0, 0), (0, 0, 1)),
                                                   ('y', -1): ((1, 0, 0), (0, 0, -1)), ('z', 1): ((1, 0, 0), (0, -1, 0)), ('z', -1): ((-1, 0, 0), (0, -1, 0))}[axis, s])
            c = np.zeros(3)
            c[k], c[a], c[b] = h, cc[a], cc[b]
            p = c - ua * rad - vb * rad
            pts = [at(i, h, rad) for i in range(sides)]
            poly = [((q - p) @ ua / (2 * rad), (q - p) @ vb / (2 * rad)) for q in pts]
            self.patches.append(Patch(P(p), m @ (ua * 2 * rad), m @ (vb * 2 * rad), n, cap_mat, cap, hull, -1, '', poly, detail, True, lit=lit, shade=shade,
                                      name=f'{name or "cyl"} {axis} {centre} r{r} end {end}', cond=self.conds[-1]))

    def tube(self, points, r: float, mat, sides: int = 4, detail: float = 1.0, ends: bool = True, hollow: bool = True, lit: int = 0) -> None:
        """A bent pipe, cable or bar through the points."""
        m, t = self.stack[-1]
        pts = [m @ np.array(p, float) + t for p in points]
        rings, side = [], None
        for i, p in enumerate(pts):
            d = pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]
            d = d / np.linalg.norm(d)
            if side is None:
                side = np.cross(d, (0, 1, 0) if abs(d[1]) < 0.9 else (1, 0, 0))
            side = side - d * (side @ d)
            side = side / np.linalg.norm(side)
            up = np.cross(side, d)
            rings.append([p + r * (side * math.cos(2 * math.pi * (k + .5) / sides) + up * math.sin(2 * math.pi * (k + .5) / sides)) for k in range(sides)])
        run = 0.0
        for i in range(len(pts) - 1):
            length = np.linalg.norm(pts[i + 1] - pts[i])
            for k in range(sides):
                a, b, c, d = rings[i][k], rings[i][(k + 1) % sides], rings[i + 1][(k + 1) % sides], rings[i + 1][k]
                n = np.cross(b - a, d - a)
                n = n / np.linalg.norm(n)
                if n @ ((a + b + c + d) / 4 - (pts[i] + pts[i + 1]) / 2) < 0:
                    a, b, c, d = b, a, d, c
                    n = -n
                # Along the tube is the texture's width.
                self._quad([d, c, b, a] if np.dot(np.cross(c - d, a - d), n) > 0 else [a, b, c, d], n, mat, None, detail, (run * self.res / 16, k * 7.0), lit, True)
            run += length
        if ends and sides == 4:
            for ring, way in ((rings[0], pts[0] - pts[1]), (rings[-1], pts[-1] - pts[-2])):
                n = way / np.linalg.norm(way)
                q = ring if np.dot(np.cross(ring[1] - ring[0], ring[3] - ring[0]), n) > 0 else ring[::-1]
                self._quad(q, n, mat, None, detail, (0, 0), lit, True)
        elif ends and r >= .3:                                          # thinner than that nobody looks into it
            for ring, way in ((rings[0], pts[0] - pts[1]), (rings[-1], pts[-1] - pts[-2])):
                n = way / np.linalg.norm(way)
                u = ring[0] - ring[1]
                u = u / np.linalg.norm(u)
                v = np.cross(u, n)
                a, b = (np.array([q @ e for q in ring]) for e in (u, v))
                w, h = np.ptp(a), np.ptp(b)
                poly = [((x - a.min()) / w, (y - b.min()) / h) for x, y in zip(a, b)]
                self.patches.append(Patch(ring[0] + u * (a.min() - a[0]) + v * (b.min() - b[0]), u * w, v * h, n, mat, None, -1, -1, '', poly, detail, True, lit=lit,
                                          name=f'tube end r{r}', cond=self.conds[-1]))

    def _quad(self, q, n, mat, on, detail, offset, lit, round_, name='quad', shade=True) -> None:
        """Four corners, counter-clockwise from the front: top left, bottom left, bottom right, top right."""
        p, bl, br, tr = (np.array(c, float) for c in q)
        u, v = tr - p, bl - p
        k = np.linalg.lstsq(np.stack([u, v], 1), br - p, rcond=None)[0]
        poly = None if np.abs(k - 1).max() < 1e-3 else [(0, 0), (0, 1), (float(k[0]), float(k[1])), (1, 0)]
        self.patches.append(Patch(p, u, v, np.array(n, float), mat, on, -1, -1, '', poly, detail, round_, offset, lit, shade, name=name, cond=self.conds[-1]))

    def quad(self, q, mat, on: Callable | None = None, both: bool = False, detail: float = 1.0, lit: int = 0, offset=(0, 0), shade: bool = True, name: str = 'quad') -> None:
        """A free face by its four corners: top left, bottom left, bottom right, top right, seen from its front.
        {@code both}: it shows from behind as well (a leaf, a rag, a sheet of tin)."""
        m, t = self.stack[-1]
        c = [m @ np.array(p, float) + t for p in q]
        n = np.cross(c[1] - c[0], c[3] - c[0])
        n = n / np.linalg.norm(n)
        if not both:
            return self._quad(c, n, mat, on, detail, offset, lit, False, name, shade)
        holes = []                                                      # both sides are cut alike: else one looks through where only one is

        def front(p):
            if on:
                on(p)
            holes[:] = [p.alpha.copy()]

        def back(p):
            if on:
                on(p), p.mirror()
            if holes and holes[0].shape == p.alpha.shape:
                p.alpha = holes[0][:, ::-1].copy()
        self._quad(c, n, mat, front, detail, offset, lit, False, name, shade)
        self._quad([c[3], c[2], c[1], c[0]], -n, mat, back, detail, offset, lit, False, name + ' back', shade)

    # -- painting -------------------------------------------------------------------------------------------------
    def _seen(self) -> None:
        """Drops the faces that others cover, and refuses two in one plane that overlap; of two undersides on the ground, where
        nobody looks, the larger stays."""
        out = []
        for pa in self.patches:
            k = np.array([(a, b) for a in (.02, .27, .5, .73, .98) for b in (.02, .27, .5, .73, .98)])
            if pa.poly:
                k = np.array([c for c in k if _inside(pa.poly, *c)]).reshape(-1, 2)
            q = pa.p + k[:, :1] * pa.u + k[:, 1:] * pa.v + pa.n * EPS
            hid = np.zeros(len(q), bool)
            if not pa.keep and len(q):
                for i, h in enumerate(self.hulls):
                    if i != pa.hull and pa.cond.within(h.cond) and np.all(h.lo - 1 < q.max(0)) and np.all(h.hi + 1 > q.min(0)):
                        hid |= h.inside(q, 1e-4)
            if not len(q) or not hid.all():
                out.append(pa)
        self.patches = out
        bad, under = [], set()
        size = lambda pa: np.linalg.norm(np.cross(pa.u, pa.v))
        for i, a in enumerate(out):
            da = a.n @ a.p
            for b in out[i + 1:]:
                if a.n @ b.n < 0.9995 or abs(b.n @ b.p - da) > 0.03 or not a.cond.meets(b.cond):
                    continue
                share = self._overlap(a, b) * size(a)
                if share <= 0.05:                                       # square sixteenths: a speck
                    continue
                if self.ground and a.n[1] < -.99 and abs(a.p[1]) < .02:
                    under.add(id(a if size(a) < size(b) else b))
                else:
                    bad.append(f'  {a.name}\n  {b.name}\n    lie in one plane and overlap')
        self.patches = [pa for pa in out if id(pa) not in under]
        if bad:
            raise ValueError(f'{self.name}: {len(bad)} pairs of faces would flicker\n' + '\n'.join(bad[:12]))

    def _overlap(self, a: Patch, b: Patch) -> float:
        g = (np.arange(16) + .5) / 16
        s, t = np.meshgrid(g, g)
        s, t = s.ravel(), t.ravel()
        q = a.p + s[:, None] * a.u + t[:, None] * a.v
        inv = np.linalg.pinv(np.stack([b.u, b.v], 1))
        c = (q - b.p) @ inv.T
        ok = (c[:, 0] > .002) & (c[:, 0] < .998) & (c[:, 1] > .002) & (c[:, 1] < .998)
        if a.poly:
            ok &= np.array([_inside(a.poly, *z) for z in zip(s, t)])
        if b.poly and ok.any():
            ok &= np.array([_inside(b.poly, *z) for z in c])
        for i, h in enumerate(self.hulls):
            if ok.any() and i not in (a.hull, b.hull) and (a.cond.within(h.cond) or b.cond.within(h.cond)):
                ok &= ~h.inside(q + a.n * EPS, 1e-4)
        return ok.mean()

    def _bake(self, pa: Patch, mats) -> None:
        mat: Mat = mats(pa.mat)
        if mat.of is None:                                              # a kit's own, by its name as everybody's
            mat.of = of_mat(pa.mat)
        k = self.res / 16 * pa.detail
        lu, lv = np.linalg.norm(pa.u), np.linalg.norm(pa.v)
        fw, fh = lu * k, lv * k
        w, h = max(1, math.ceil(fw - 1e-6)), max(1, math.ceil(fh - 1e-6))
        uh, vh = pa.u / lu, pa.v / lv
        x = (pa.p @ uh) * k + pa.offset[0] + seed_of(pa.mat, *(round(float(c), 1) + 0.0 for c in pa.n)) % 61
        y = (pa.p @ vh) * k + pa.offset[1] + seed_of(self.name, pa.mat) % 53
        paint = self._crop(mat.paint(), x, y, w, h, pa)
        paint.k = k                                                     # texels to a sixteenth, for marks sized in those
        if pa.on:
            pa.on(paint)
        # Corner shade on a coarse grid, then smooth.
        gw, gh = max(3, min(48, math.ceil(lu / 1.0) + 1)), max(3, min(48, math.ceil(lv / 1.0) + 1))
        s, t = np.meshgrid((np.arange(gw) + .5) / gw, (np.arange(gh) + .5) / gh)
        q = pa.p + s.reshape(-1, 1) * pa.u + t.reshape(-1, 1) * pa.v + pa.n * 0.06
        dark = self._dark(q, pa, uh)
        dark = _spread(dark.reshape(gh, gw), paint.H, paint.W)
        a, b = paint.x / max(fw, 1e-6), paint.y / max(fh, 1e-6)
        height = pa.p[1] + a * pa.u[1] + b * pa.v[1]
        if self.wear and mat.edge or mat.chips:
            self._edges(paint, pa, mat, uh, vh, k, fw, fh)
        if self.dirt and mat.grime and not mat.lit:
            n = paint.cloud(9 * pa.detail, 'dirt', octaves=4)
            low = step(height, 7, 0) * (0.55 if self.ground else 0) * (abs(pa.n[1]) < .7)
            flat = 0.22 if pa.n[1] > .7 else 0
            m = np.clip((dark * 0.9 + low + flat) * 1.25 * (0.35 + n * 0.9) - 0.12, 0, 0.8) * mat.grime * self.dirt
            paint.lay(mat.dirt, m, 0.25 + n * 0.6)
        if mat.ao and not pa.lit:                                       # laid over the few colours, for a clean edge
            pa.corners = (dark * mat.ao * 0.72).reshape(paint.h, SS, paint.w, SS).mean((1, 3))
        pa.image = paint.image(colours=0, sharpen=0.3 if pa.detail <= 1 else 0.15)
        if pa.lit > (0 if mat.lit else 10):                             # of a lamp or a screen the bright parts glow, not of what one shines on
            most = max(.35, float(np.quantile(paint.lab[..., 0], .98)))
            glow = paint.lab[..., STUFF][..., 4]
            glow[:] = np.maximum(glow, (.3 + .3 * np.clip((pa.lit - 8) / 7, 0, 1)) * step(paint.lab[..., 0], .5 * most, .85 * most))
        pa.maps = paint.maps(None if pa.lit else dark)
        if pa.poly:                                                     # shader packs look for depth in a rectangle of the sheet
            pa.maps[0].putalpha(255)
        pa.size = (min(fw, w), min(fh, h))

    def _crop(self, sheet: Paint, x: float, y: float, w: int, h: int, pa: Patch) -> Paint:
        """The face's piece of its material; one that goes from end to end along a row blends into its next block's."""
        out = sheet.crop(x, y, w, h, self.name, pa.name)
        for axis in self.along:
            i = 'xyz'.index(axis)
            for way, size, at in ((pa.u, w, (x + w, y)), (pa.v, h, (x, y + h))):
                if abs(abs(way[i]) - self.span) > 0.01:
                    continue
                on = sheet.crop(*at, w, h, self.name, pa.name)
                t = np.clip((out.x if way is pa.u else out.y) / (size * 0.3), 0, 1)
                t = (t * t * (3 - 2 * t))[..., None]
                out.lab = on.lab * (1 - t) + out.lab * t
                out.alpha = np.where(t[..., 0] > .5, out.alpha, on.alpha)
        return out

    def _around(self, pa: Patch) -> list[Hull]:
        """The shapes that are always there when this face shows: its own block's, and those of the blocks it goes on in."""
        own = [h for i, h in enumerate(self.hulls) if i != pa.hull and pa.cond.within(h.cond)]
        out = list(own)
        for axis in self.along:
            i = 'xyz'.index(axis)
            if abs(pa.n[i]) > .3:
                continue                                                # an end: it shows where nothing goes on
            for way in (-1, 1):
                side = {('x', -1): 'west', ('x', 1): 'east', ('y', -1): 'down', ('y', 1): 'up', ('z', -1): 'north', ('z', 1): 'south'}[axis, way]
                if side in pa.cond.apart:
                    continue
                by = np.eye(3)[i] * way * self.span
                for h in self.hulls:
                    if h.cond.every or {'west': 'east', 'east': 'west', 'up': 'down', 'down': 'up', 'north': 'south', 'south': 'north'}[side] in h.cond.apart:
                        continue
                    if side in h.cond.apart or h.cond.joined:
                        continue
                    out.append(Hull(h.n, h.d + h.n @ by, h.lo + by, h.hi + by))
        return out

    def _dark(self, q: np.ndarray, pa: Patch, uh: np.ndarray) -> np.ndarray:
        lo, hi = q.min(0) - REACH, q.max(0) + REACH
        d = _directions()
        v = np.outer(d[:, 0], uh) + np.outer(d[:, 1], np.cross(pa.n, uh)) + np.outer(d[:, 2], pa.n)
        near = np.full((len(q), len(v)), np.inf)
        for h in self._around(pa):
            if np.all(h.lo < hi) and np.all(h.hi > lo):
                near = np.minimum(near, h.near(q, v))
        if self.ground:
            with np.errstate(divide='ignore', invalid='ignore'):
                g = np.where(v[None, :, 1] < -1e-6, np.maximum(q[:, 1:2], 0) / -v[None, :, 1], np.inf)
            near = np.minimum(near, g * 1.6)                            # light comes back from the ground: it shades less
        return np.clip(1 - near / REACH, 0, 1).mean(1) ** 0.9

    def _edges(self, paint: Paint, pa: Patch, mat: Mat, uh, vh, k, fw, fh) -> None:
        """Worn edges: lighter, broken up, chipped here and there; none where the surface runs on in another shape."""
        m, n = np.zeros((paint.H, paint.W)), paint.cloud(6 * pa.detail, 'edge', octaves=3)
        wd = 0.75 * pa.detail
        sides = [('top', paint.y, pa.p, pa.u, -vh, paint.x / fw), ('bottom', fh - paint.y, pa.p + pa.v, pa.u, vh, paint.x / fw),
                 ('left', paint.x, pa.p, pa.v, -uh, paint.y / fh), ('right', fw - paint.x, pa.p + pa.u, pa.v, uh, paint.y / fh)]
        if pa.poly and not pa.round:
            return
        around = self._around(pa)
        for name, dist, start, along, out, where in sides:
            if pa.round and (name in ('left', 'right') or pa.poly):
                continue
            g = (np.arange(12) + .5) / 12
            q = start + g[:, None] * along + out * 0.3 - pa.n * 0.25
            on = np.ones(12)
            for h in around:
                on[h.inside(q, 1e-3)] = 0
            if not on.any():
                continue
            e = np.interp(where, g, on)
            m = np.maximum(m, e * step(dist, wd * (0.7 + n * 0.9), wd * (0.1 + n * 0.5)))
        if mat.chip is not None and mat.chips:
            c = m * step(n, 1 - mat.chips * self.wear, 1 - mat.chips * self.wear + 0.12)
            m = m * (1 - c)
            paint.lay(mat.chip, c * 0.95, 0.35 + n * 0.5)
        paint.lift(m * mat.edge * self.wear * (0.55 + 0.6 * n), flat=True)

    # -- putting together -----------------------------------------------------------------------------------------
    def bake(self, mats=None) -> 'Solid':
        from .materials import mat
        mats = mats or mat
        self._seen()
        for pa in self.patches:
            self._bake(pa, mats)
        self._pack()
        return self

    def _pack(self) -> None:
        by: dict[str, list[Patch]] = {}                                 # by material: glass keeps its hue beside a grey frame
        for pa in self.patches:
            by.setdefault(pa.mat.partition(':')[0], []).append(pa)
        for of, some in by.items():
            for pa, im in zip(some, flat([p.image for p in some], [p.corners for p in some], of)):
                pa.image = im
        todo = sorted(self.patches, key=lambda p: (-p.image.height, -p.image.width))
        for w, h in ((16, 16), (32, 16), (32, 32), (64, 32), (64, 64), (128, 64), (128, 128), (256, 128), (256, 256), (512, 256), (512, 512)):
            at = _shelves([p.image.size for p in todo], w, h)
            if at:
                break
        else:
            raise ValueError(f'{self.name}: too much for a 512 sheet')
        k = sum(p.image.width * p.image.height for p in todo)
        mean = sum(np.asarray(p.image.convert('RGB').resize((1, 1), Image.BOX), float)[0, 0] * p.image.width * p.image.height for p in todo) / k
        clear = any(p.image.getchannel('A').getextrema()[0] < 255 for p in todo)
        self.sheet = Image.new('RGBA', (w, h), (*map(round, mean), 0 if clear else 255))
        for p, (x, y) in zip(todo, at):
            im = p.image
            for dx, dy in ((-1, -1), (1, -1), (-1, 1), (1, 1), (-1, 0), (1, 0), (0, -1), (0, 1), (0, 0)):
                self.sheet.paste(im, (x + dx, y + dy))
            p.uv = (x, y, x + p.size[0], y + p.size[1])
        self.clear = clear
        if not clear:
            self.sheet = self.sheet.convert('RGB').convert('RGBA')
        self.maps = tuple(paste([p.maps[i] for p in todo], at, (w, h)) for i in (0, 1))

    def square(self) -> None:
        """Its sheet as wide as it is high, as the pictures of a film have to be."""
        n = max(self.sheet.size)
        wide = lambda im: (lambda out: (out.paste(im, (0, 0)), out)[1])(Image.new('RGBA', (n, n), im.getpixel((0, 0))))
        self.sheet, self.maps = wide(self.sheet), tuple(map(wide, self.maps))

    def _cells(self, size, free: bool = False) -> dict[tuple, tuple[list, list]]:
        """The model's boxes and free faces, by the block they belong to and when they show; plain boxes are cut at the borders."""
        cells: dict[tuple, tuple[list, list]] = {}
        W, H = self.sheet.size
        one = size is None
        size = size or (1, 1, 1)
        into = lambda v, n: min(n - 1, max(0, math.floor(v / 16 + 1e-9)))
        by_box: dict[int, list[Patch]] = {}
        for pa in self.patches:
            if pa.box >= 0 and not free:
                by_box.setdefault(pa.box, []).append(pa)
                continue
            c = pa.p + (pa.u + pa.v) / 2 if not pa.poly else pa.p + np.mean([pa.u * a + pa.v * b for a, b in pa.poly], 0)
            c = c - pa.n * 0.01 if pa.near is None else pa.near
            cell = (0, 0, 0) if one else tuple(into(c[i], size[i]) for i in range(3))
            o = np.array(cell) * 16
            pts = pa.poly or [(0, 0), (0, 1), (1, 1), (1, 0)]
            x0, y0, x1, y1 = pa.uv
            W, H = (pa.lent[1] if pa.lent else self).sheet.size
            corners = [[*(num(v) for v in pa.corner(a, b) - o), num((x0 + (x1 - x0) * s) * 16 / W), num((y0 + (y1 - y0) * t) * 16 / H)] for (a, b), (s, t) in zip(pts, pa.shows or pts)]
            quads = [corners] if len(corners) == 4 else [[corners[0], corners[i], corners[i + 1], corners[min(i + 2, len(corners) - 1)]] for i in range(1, len(corners) - 1, 2)]
            for q in quads:
                quad = {'texture': f'#{pa.lent[0]}' if pa.lent else '#all', 'points': _wound(q, pa.n)}
                if pa.against:
                    quad['cullface'] = pa.against
                if not pa.shade:
                    quad['shade'] = False
                if pa.lit:
                    quad['light'] = pa.lit
                cells.setdefault((cell, pa.cond), ([], []))[1].append(quad)
        W, H = self.sheet.size
        for index, faces in by_box.items():
            b = self.boxes[index]
            if b.turn or one:
                mid = [(b.lo[i] + b.hi[i]) / 2 for i in range(3)]
                if b.turn:
                    mid = rotation(b.turn[0], b.turn[1]) @ (np.array(mid) - b.turn[2]) + b.turn[2]
                spans = [((0, 0, 0) if one else tuple(into(mid[i], size[i]) for i in range(3)), b.lo, b.hi)]
            else:
                cuts = []
                for i in range(3):
                    a0, a1 = into(b.lo[i], size[i]), into(b.hi[i] - 1e-6, size[i])
                    cuts.append([(c, b.lo[i] if c == a0 else c * 16, b.hi[i] if c == a1 else c * 16 + 16) for c in range(a0, a1 + 1)])
                spans = [((cx, cy, cz), (x0, y0, z0), (x1, y1, z1)) for cx, x0, x1 in cuts[0] for cy, y0, y1 in cuts[1] for cz, z0, z1 in cuts[2]]
            for cell, lo, hi in spans:
                o = [c * 16 for c in cell]
                out = {}
                for pa in faces:
                    axis = {'north': 2, 'south': 2, 'west': 0, 'east': 0, 'up': 1, 'down': 1}[pa.face]
                    top = pa.face in ('south', 'east', 'up')
                    if (hi[axis] if top else lo[axis]) != (b.hi[axis] if top else b.lo[axis]):
                        continue                                        # an inner cut
                    x0, y0, x1, y1 = pa.uv
                    ax = {'north': (0, -1), 'south': (0, 1), 'east': (2, -1), 'west': (2, 1), 'up': (0, 1), 'down': (0, 1)}[pa.face]
                    ay = {'up': (2, 1), 'down': (2, -1)}.get(pa.face, (1, -1))
                    a0, a1 = _part(lo, hi, b, *ax)
                    b0, b1 = _part(lo, hi, b, *ay)
                    spec = {'uv': [num((x0 + (x1 - x0) * a0) * 16 / W), num((y0 + (y1 - y0) * b0) * 16 / H), num((x0 + (x1 - x0) * a1) * 16 / W), num((y0 + (y1 - y0) * b1) * 16 / H)], 'texture': '#all'}
                    side = (hi[axis] - o[axis] == 16) if top else (lo[axis] - o[axis] == 0)
                    if side and not b.turn and pa.cull and min(lo[i] - o[i] for i in range(3)) >= 0 and max(hi[i] - o[i] for i in range(3)) <= 16:
                        spec['cullface'] = pa.face
                    out[pa.face] = spec
                if not out:
                    continue
                el = {'from': [num(lo[i] - o[i]) for i in range(3)], 'to': [num(hi[i] - o[i]) for i in range(3)]}
                if b.turn:
                    el['rotation'] = {'origin': [num(b.turn[2][i] - o[i]) for i in range(3)], 'axis': b.turn[0], 'angle': b.turn[1]}
                if not b.shade or b.lit:
                    el['shade'] = False
                if b.lit:
                    el['neoforge_data'] = {'block_light': b.lit, 'sky_light': b.lit, 'ambient_occlusion': False}
                elif min(el['from']) < 0 or max(el['to']) > 16:
                    # The game works out its corner shading from inside the block's cube: a face outside it comes out black.
                    el['neoforge_data'] = {'ambient_occlusion': False}
                el['faces'] = {f: out[f] for f in FACES if f in out}
                cells.setdefault((cell, b.cond), ([], []))[0].append(el)
        for els, _ in cells.values():
            for el in els:
                if min(el['from']) < -16 or max(el['to']) > 32:
                    raise ValueError(f'{self.name}: {el["from"]} to {el["to"]} reaches further than a block model may')
        return cells

    def models(self, texture: str, size=None, free: bool = False) -> dict[tuple, dict]:
        """The model of each block of it, by (x, y, z); the lone one of a thing no bigger than a block is (0, 0, 0).
        {@code free}: every face as a kit quad, none as a box (an item may be as big as it likes)."""
        out = {}
        cells = self._cells(size, free)
        for cell in sorted({c for c, _ in cells}):
            els, quads = cells.get((cell, ALWAYS), ([], []))
            parts = [{**cond.spec(), **({'elements': e} if e else {}), **({'quads': q} if q else {})} for (c, cond), (e, q) in cells.items() if c == cell and cond != ALWAYS]
            m: dict = {'parent': 'minecraft:block/block'}
            if quads or parts:
                m['loader'] = 'apoc_fx:kit'
            if self.clear:
                m['render_type'] = 'minecraft:cutout_mipped'
            if self.alike and parts:
                m['alike'] = list(self.alike)
            m['textures'] = {'particle': texture, 'all': texture}
            m['textures'] |= {of: f'{texture.rpartition("/")[0]}/{of}' for of in sorted({q['texture'][1:] for quads_ in (quads, *(p.get('quads', ()) for p in parts)) for q in quads_} - {'all'})}
            if els:
                m['elements'] = els
            if quads:
                m['quads'] = quads
            if parts:
                m['parts'] = parts
            out[cell] = m
        return out

    # -- writing --------------------------------------------------------------------------------------------------
    def write(self, assets: Path, model: str, item: str | bool = True, texture: str | None = None) -> list[Path]:
        """Writes {@code models/block/<model>.json} and its texture (of the same path unless said) under a mod's assets
        folder. {@code item}: also an item model of that name (True: the model's own), sized to fit a slot."""
        from .export import model_json
        if self.sheet is None:
            self.bake()
        ns = assets.name
        texture = texture or model
        out = [png := _png(assets / 'textures/block' / f'{texture}.png', self.sheet), *write_maps(png, self.maps), _text(assets / 'models/block' / f'{model}.json', model_json(self.models(f'{ns}:block/{texture}')[0, 0, 0]))]
        if item:
            name = model if item is True else item
            out.append(_text(assets / 'models/item' / f'{name}.json', model_json({'parent': f'{ns}:block/{model}', 'display': self.view()})))
        return out

    def write_cells(self, assets: Path, size, name: Callable[[int, int, int], str], texture: str, empty: bool = True) -> list[Path]:
        """Writes a model for each block of a thing {@code size} blocks big: {@code name(x, y, z)} says its path. A block with
        nothing in it gets an empty model if {@code empty}."""
        from .export import model_json
        if self.sheet is None:
            self.bake()
        tex = f'{assets.name}:block/{texture}'
        made = self.models(tex, size)
        out = [png := _png(assets / 'textures/block' / f'{texture}.png', self.sheet), *write_maps(png, self.maps)]
        for x in range(size[0]):
            for y in range(size[1]):
                for z in range(size[2]):
                    m = made.get((x, y, z)) or ({'textures': {'particle': tex}} if empty else None)
                    if m:
                        out.append(_text(assets / 'models/block' / f'{name(x, y, z)}.json', model_json(m)))
        return out

    def view(self) -> dict:
        """How its item shows: sized to fit a slot, however far it reaches out of its cube."""
        from .containers import display
        lo, hi = self.bounds()
        return display({'elements': [{'from': [num(v) for v in lo], 'to': [num(v) for v in hi]}]})

    def bounds(self) -> tuple[np.ndarray, np.ndarray]:
        c = np.array([pa.corner(a, b) for pa in self.patches for a, b in (pa.poly or [(0, 0), (0, 1), (1, 1), (1, 0)])])
        return c.min(0), c.max(0)


def together(*solids: Solid, mats=None) -> None:
    """Bakes these on one sheet, for {@code k.big(..., texture='name')} of each. What the same function draws in several of them
    with the same numbers, turned and moved by {@code turned} as it likes (a mast that stands, the same one fallen), is painted
    once, as in the first: the others show that picture, and only what the first has not is added."""
    from .materials import mat
    known: dict[tuple, Patch] = {}
    for s in solids:
        s._seen()
        times: dict[tuple, int] = {}
        for pa in s.patches:
            key = pa.alike()
            times[key] = times.get(key, 0) + 1
            pa.twin = known.get((*key, times[key]))
            if pa.twin is None:
                known[(*key, times[key])] = pa
                s._bake(pa, mats or mat)
    first = solids[0]
    own, first.patches = first.patches, list(known.values())
    first._pack()
    first.patches = own
    for s in solids:
        s.sheet, s.maps, s.clear = first.sheet, first.maps, first.clear
        for pa in s.patches:
            if pa.twin is not None:
                pa.uv = pa.twin.uv


def _strip(on, i: int, sides: int, wide: float, tall: float):
    """The painter of one side of a round thing, given one for all its sides unrolled."""
    def fn(p: Paint):
        p.around, p.left = p.w * sides, p.w * i
        x = p.x
        p.x = x + p.left
        on(p)
        p.x = x
    return fn


def _part(lo, hi, b, axis: int, way: int) -> tuple[float, float]:
    """Which part of a face, 0..1 along its texture, a cut piece has."""
    n = max(1e-9, b.hi[axis] - b.lo[axis])
    if way > 0:
        return (lo[axis] - b.lo[axis]) / n, (hi[axis] - b.lo[axis]) / n
    return (b.hi[axis] - hi[axis]) / n, (b.hi[axis] - lo[axis]) / n


def _inside(poly, s: float, t: float) -> bool:
    ok, j = False, len(poly) - 1
    for i in range(len(poly)):
        (a, b), (c, d) = poly[i], poly[j]
        if (b > t) != (d > t) and s < (c - a) * (t - b) / (d - b) + a:
            ok = not ok
        j = i
    return ok


def _wound(q: list, n: np.ndarray) -> list:
    """The corners counter-clockwise seen from the front."""
    a = np.array([c[:3] for c in q], float)
    return q if np.cross(a[2] - a[0], a[3] - a[1]) @ n > 0 else [q[0], q[3], q[2], q[1]]


def _spread(a: np.ndarray, h: int, w: int) -> np.ndarray:
    gh, gw = a.shape
    y, x = np.clip((np.arange(h) + .5) / h * gh - .5, 0, gh - 1), np.clip((np.arange(w) + .5) / w * gw - .5, 0, gw - 1)
    y0, x0 = np.minimum(y.astype(int), gh - 2), np.minimum(x.astype(int), gw - 2)
    fy, fx = (y - y0)[:, None], (x - x0)[None]
    return (a[y0][:, x0] * (1 - fx) + a[y0][:, x0 + 1] * fx) * (1 - fy) + (a[y0 + 1][:, x0] * (1 - fx) + a[y0 + 1][:, x0 + 1] * fx) * fy


def _shelves(sizes: list, width: int, height: int) -> list | None:
    gap = 0 if len(sizes) == 1 and sizes[0] == (width, height) else 1
    x = y = gap
    row, out = 0, []
    for w, h in sizes:
        if x + w + gap > width:
            x, y, row = gap, y + row + 2 * gap, 0
        if x + w + gap > width or y + h + gap > height:
            return None
        out.append((x, y))
        x += w + 2 * gap
        row = max(row, h)
    return out


def _png(path: Path, im: Image.Image) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    save(im, path)
    return path


def _text(path: Path, text: str) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding='utf-8')
    return path
