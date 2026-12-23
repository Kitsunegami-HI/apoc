"""Wrecked vehicles, whole: nose to the north, cut into a model a cell.

A {@link Wreck} is sheet metal: flat pieces of any outline, each taking its paint from a picture of the whole vehicle seen from
that side ({@code wreck.skin('left')}), so that a door's gap, a run of rust or a strand of ivy goes on over a corner. Windows and
wheel arches are cut out of the pictures; glass, wheel wells and a cabin lie behind them, so a broken pane shows seats.

Coordinates are sixteenths of a block, as everywhere: x across to its right (east), y up, z back from the nose.
"""
from __future__ import annotations

import copy
import math

import numpy as np

from ..marks import *
from ..marks import runs as weep
from ..materials import DUST, GRIME, IRON, MOSS, RUST, mat, tone
from ..solid import Patch, Solid
from ..surface import SS, Paint, Tone, step
from . import makes

M = 4                                   # how far a side's picture goes on beyond the vehicle, in sixteenths
GRASS = Tone('#232d1e', '#334127', '#475731', '#606d3f', '#7f8453')
STRAW = Tone('#575039', '#776f4f', '#979069')
LEAF = Tone('#2f4026', '#475c32', '#63783f', '#83934f', '#a5ab6b')
UP = np.array([0., 1, 0])


# --- Pictures of a side ----------------------------------------------------------------------------------------------


class Skin(Paint):
    """A side's picture. {@code X}, {@code Y} turn sixteenths of the vehicle into its texels: along and up for the sides (z, y)
    and the ends (x, y), across and back for the top (x, z)."""

    def __init__(self, name: str, view: str, size):
        w, h, d = size
        self.view, self.tall = view, h
        a, b = {'left': (d, h), 'right': (d, h), 'front': (w, h), 'back': (w, h), 'top': (w, d)}[view]
        super().__init__((a + 2 * M) / 16, (b + 2 * M) / 16, name, view, wrap=False)
        self.dirt, self.holes = None, []

    def X(self, v):
        return 2 * (v + M)

    def Y(self, v):
        return 2 * (v + M) if self.view == 'top' else 2 * (self.tall + M - v)

    def R(self, a, b, c, d):
        """A rectangle's texels: left, top, right, bottom."""
        x0, x1, y0, y1 = self.X(a), self.X(c), self.Y(b), self.Y(d)
        return min(x0, x1), min(y0, y1), max(x0, x1), max(y0, y1)

    def of(self, q: np.ndarray) -> tuple:
        """Where points of the vehicle lie on it, in texels."""
        x, y, z = q[..., 0], q[..., 1], q[..., 2]
        return self.X(x if self.view in ('front', 'back', 'top') else z), self.Y(z if self.view == 'top' else y)

    def area(self, pts, round: float = 0.0) -> np.ndarray:
        """A mask of a shape by its corners, in sixteenths; its corners rounded."""
        m = self.draw(lambda d, at: d.polygon([at(self.X(a), self.Y(b)) for a, b in pts], fill=255), round)
        return step(m, .42, .58) if round else m

    def far(self, pts, close: bool = False) -> np.ndarray:
        """How far each spot is from a line through the points, in sixteenths."""
        out = np.full((self.H, self.W), 1e9)
        q = [(self.X(a), self.Y(b)) for a, b in pts]
        for (a, b), (c, d) in zip(q, q[1:] + (q[:1] if close else [])):
            k = max(1e-9, (c - a) ** 2 + (d - b) ** 2)
            t = np.clip(((self.x - a) * (c - a) + (self.y - b) * (d - b)) / k, 0, 1)
            out = np.minimum(out, np.hypot(self.x - a - t * (c - a), self.y - b - t * (d - b)))
        return out / 2

    def near(self, pts, reach: float, close: bool = False) -> np.ndarray:
        return step(self.far(pts, close), reach, 0)

    def line(self, pts, width: float = .8, depth: float = .17, close: bool = False) -> None:
        """A gap between panels along a line, with a lit lip below and right of it. Width in texels."""
        m = step(self.far(pts, close) * 2, width / 2 + .25, width / 2 - .25)
        self.lift(-m * depth)
        self.lift(np.clip(self.shift(m, .8, .8) - m, 0, 1) * depth * .35)

    def hole(self, pts, round: float = 1.0, seal: float = 0.0) -> np.ndarray:
        """Cuts a window or an arch out; {@code seal}: a rubber strip that wide (texels) round it."""
        m = self.area(pts, round)
        if seal:
            self.lay('#262a2a', step(self.far(pts, True) * 2, seal + .3, seal - .3) * .92)
            self.lift(np.clip(self.shift(step(self.far(pts, True) * 2, seal + .3, seal - .3), .7, .8) - 1 * step(self.far(pts, True) * 2, seal + .5, seal), 0, 1) * .06)
        self.cut(m)
        return m


class Coat:
    """How the small cars differ, four of each: the paint, the number plate, how far rust and moss have got, whether somebody has had the
    wheels. {@code Coat.on} is the one being drawn."""
    on: 'Coat | None' = None

    def __init__(self, colour: str, plate=None, rusty: float = 0, mossy: float = 0, stripped: bool = False):
        self.colour, self.plate, self.rusty, self.mossy, self.stripped = colour, plate, rusty, mossy, stripped


COATS = {'kei_car': (Coat('#b3b5a8', ('汐見 580', 'た 47-02')), Coat('#7f97a3', ('汐見 581', 'な 30-18')), Coat('#c0b190', ('白波 580', 'さ 65-51'), .1, .75), Coat('#8d5f4f', ('汐見 580', 'ひ 9-40'), .55, .1, True)),
         'kei_van': (Coat('#bab8a7', ('汐見 480', 'あ 23-04')), Coat('#93999a', ('白波 480', 'え 71-16')), Coat('#a9ad9b', ('汐見 480', 'く 5-77'), .15, .8), Coat('#6f8390', ('汐見 480', 'け 38-62'), .5, .1, True)),
         'kei_truck': (Coat('#b7b7aa', ('汐見 480', 'ち 61-20')), Coat('#93aa9c', ('汐見 480', 'て 18-93')), Coat('#9fa6a3', ('白波 480', 'と 44-08'), .15, .75), Coat('#7d8c97', ('汐見 480', 'ぬ 7-31'), .55, .1, True)),
         'sedan_wreck': (Coat('#566760', ('汐見 55', 'ね 82-16')), Coat('#a6a89f', ('汐見 56', 'の 14-70')), Coat('#8c8f80', ('白波 55', 'は 29-35'), .15, .8), Coat('#7a5148', ('汐見 55', 'ふ 60-03'), .5, .1, True))}


def _coats(k, id: str, size, draw, move=(0, 0, 0), shape=None) -> None:
    """One look for each coat. One without wheels lies on its sills."""
    looks = {}
    for i, c in enumerate(COATS[id]):
        Coat.on = c
        s = Wreck(id, size)
        with s.turned(move=(move[0], move[1] - (3.2 if c.stripped else 0), move[2])): draw(s)
        if c.mossy:                                                     # it stands in what has grown round it
            W, L = size[0], size[2]
            for n, (x, z) in enumerate(((move[0] - 1.6, .22), (move[0] - 2.2, .52), (move[0] - 1.4, .8), (move[0] + W + 1.4, .3), (move[0] + W + 2.0, .62), (move[0] + W + 1.2, .9))):
                s.tuft(x, move[2] + L * z, 9 + 3 * (n % 3), 9 + n % 2 * 2, 40 + 37 * n)
        s.bake()                                                        # what it is painted with is asked for only now
        looks[f'paint={i}'] = s
    Coat.on = None
    k.big(id, (2, 2, 4), None, states=looks, shape=shape)


def coat(p: Paint, colour: str, key: str = '', chalk: float = .5) -> None:
    """Old car paint: it has gone flat, in broad clouds, rubbed and scratched."""
    _coat(p, colour, key, chalk)
    c = Coat.on
    if c and c.mossy:
        m = step(p.cloud(12, 'moss on it', key, octaves=5, rough=.6) * .7 + p.cloud(34, 'moss where', key, octaves=2) * .45, .92 - c.mossy * .36, 1.0 - c.mossy * .36)
        p.lay(MOSS, m * .8, np.clip(.4 + (p.cloud(3, 'moss tone', key, octaves=3) - .5) * .7, 0, 1))
        p.lay(GRIME, p.patches(.4, 18, 'dirt', key, edge=.6) * .4)


def _coat(p: Paint, colour: str, key: str, chalk: float) -> None:
    p.fill(tone(colour), .5)
    p.lift((p.cloud(52, 'broad', key, octaves=2) - .5) * .07)
    p.lift((p.cloud(10, 'rub', key, octaves=4, stretch=1.7) - .5) * .045)
    p.lay('#b9b8aa', p.patches(.3, 26, 'chalk', key, edge=.5) * .22 * chalk)
    r = p.rng('scratch', key)
    n = int(p.w * p.h / 420)
    lines = [(r.random() * p.w, r.random() * p.h, r.normal(0, .35), 2 + r.random() * 9) for _ in range(n)]
    p.lift(p.draw(lambda d, at: [d.line([at(x, y), at(x + np.cos(a) * k, y + np.sin(a) * k)], fill=255, width=1) for x, y, a, k in lines], .1) * .06)


def rust(p: Paint, where, key: str = '', much: float = .5, cell: float = 10) -> None:
    """Rust that starts {@code where} (0..1) and eats on from there: a wash in the paint and what it wept, then the bare patch
    with the paint's lip round it. It comes and goes along an edge, as it does on a real one."""
    n = p.cloud(cell, 'rust', key, octaves=5, rough=.58)
    if Coat.on and Coat.on.rusty: where, much = np.clip(where, 0, 1) + .55 * Coat.on.rusty, much + .3 * Coat.on.rusty
    f = np.clip(where, 0, 1.2) * (.42 + much * .5 + .3 * p.cloud(cell * 2.6, 'rust', key, 'b', octaves=2)) * (.66 + .46 * p.cloud(cell * 4.2, 'rust', key, 'c', octaves=2)) + n * .62
    lim = .86
    core = step(f, lim, lim + .06)
    wet = step(f, lim - .08, lim + .05)
    streak = p.cloud(2.6, 'rust', key, 'd', octaves=3, stretch=9)
    down = np.zeros_like(wet)
    for k, q in ((1.5, .8), (3, .62), (5, .46), (7.5, .3), (10.5, .16)):
        down = np.maximum(down, p.shift(wet, 0, k) * q)
    p.lay('#98704b', step(f, lim - .3, lim + .02) * .36)
    p.lay('#80583a', down * step(streak, .3, .75) * .5 * (1 - core))
    p.lift(np.clip(p.shift(core, -.7, -.7) - core, 0, 1) * .06)
    p.lay(RUST, core * .93, np.clip(.2 + (f - lim) * .8 + (p.cloud(4, 'rust2', key, octaves=3) - .5) * .6, 0, 1))
    p.lift(-np.clip(core - p.shift(core, .8, .8), 0, 1) * .08)


def wash(p: 'Skin', spots, key: str = 'wash', strength: float = .55) -> None:
    """Rust that has come through from behind and gone into the paint: broad stains (along, up, reach), drawn out downwards."""
    w = np.zeros((p.H, p.W))
    for a, b, r in spots:
        dx, dy = (p.x - p.X(a)) / 2, (p.y - p.Y(b)) / 2
        w = np.maximum(w, 1 - np.clip(np.hypot(dx, np.where(dy > 0, dy * .5, dy * 1.2)) / r, 0, 1))
    n = p.cloud(9, key, octaves=5, stretch=1.8, rough=.6)
    f = w * .85 + (n - .5) * .7
    p.lay('#a57a50', step(f, .1, .62) * strength * .8)
    p.lay('#83583a', step(f, .42, .86) * strength)
    p.lay(RUST, step(f, .72, .8) * .85, np.clip(.25 + (p.cloud(4, key, 't', octaves=3) - .5) * .6, 0, 1))


def grow(p: Paint, where, tone_=MOSS, key: str = 'moss', strength: float = .85) -> None:
    """Moss, dirt or dust that has gathered {@code where} (0..1)."""
    n = p.cloud(8, key, octaves=5, rough=.6)
    m = step(np.clip(where, 0, 1) * .75 + n * .5, .62, .84)
    p.lay(tone_, m * strength, np.clip(.4 + (p.cloud(3, key, 't', octaves=3) - .5) * .8, 0, 1))


def strand(p: 'Skin', pts, key, wide: float = 1.6, thick: float = 1.0) -> None:
    """A strand of ivy along a line (sixteenths): leaves on both sides of a stem, their shadow under them."""
    r = p.rng('strand', key)
    q = [np.array([p.X(a), p.Y(b)]) for a, b in pts]
    p.lay('#4b4030', p.draw(lambda d, at: d.line([at(*c) for c in q], fill=255, width=SS), .1) * .8)
    leaves_ = []
    for a, b in zip(q, q[1:]):
        k = np.hypot(*(b - a))
        for _ in range(max(1, int(k * 1.15 * thick))):
            c = a + (b - a) * r.random() + r.normal(0, wide * .62, 2)
            leaves_.append((*c, r.random() * 6.3, 1.0 + r.random() * 1.1))

    def leaf(d, at, some):
        for x, y, a, n in some:
            c, s = np.cos(a), np.sin(a)
            d.polygon([at(x - c * n, y - s * n), at(x - s * n * .62, y + c * n * .62), at(x + c * n * 1.1, y + s * n * 1.1), at(x + s * n * .62, y - c * n * .62)], fill=255)
    for k, shade in enumerate((.2, .42, .62)):
        m = p.draw(lambda d, at: leaf(d, at, leaves_[k::3]))
        p.lift(-np.clip(p.shift(m, .8, 1.3) - m, 0, 1) * .13)
        p.lay(LEAF, m, np.clip(shade + (p.cloud(3, 'leaf', key, k, octaves=2) - .5) * .5, 0, 1))


def ivy(p: 'Skin', root, to, key, n: int = 4, spread: float = 4, wide: float = 1.5) -> None:
    """Ivy that climbs from a root towards a spot, in strands that part on the way; thick at the root, thin at the ends."""
    r = p.rng('ivy', key)
    a, b = np.array(root, float), np.array(to, float)
    side = np.array([-(b - a)[1], (b - a)[0]]) / np.linalg.norm(b - a)
    for k in range(n):
        reach, off = (1.0 if k == 0 else .35 + .6 * r.random()), (0 if k == 0 else r.normal(0, spread))
        q = [a + side * r.normal(0, spread * .15) * (k > 0)]
        for t in (.25, .5, .75, 1):
            q.append(a + (b - a) * t * reach + side * (off * t ** 1.3 + r.normal(0, spread * .22)))
        for i in range(4):
            strand(p, q[i:i + 2], (key, k, i), wide * (1.25 - .2 * i), 1.25 - .22 * i)


def words(p: Paint, s: str, x: float, y: float, size: float, colour, flip: bool = False, **kw) -> None:
    """Lettering with its middle at x (texels); {@code flip} on a picture that is seen from its back."""
    if flip:
        p.mirror()
        text(p, s, p.w - x, y, size, colour, anchor='middle', **kw)
        p.mirror()
    else:
        text(p, s, x, y, size, colour, anchor='middle', **kw)


# --- Sheet metal -----------------------------------------------------------------------------------------------------


def _clip(pts, axis: int, at: float, below: bool):
    out = []
    for a, b in zip(pts, pts[1:] + pts[:1]):
        ia, ib = (a[axis] <= at) == below or abs(a[axis] - at) < 1e-9, (b[axis] <= at) == below or abs(b[axis] - at) < 1e-9
        if ia:
            out.append(a)
        if ia != ib:
            out.append(a + (b - a) * (at - a[axis]) / (b[axis] - a[axis]))
    clean = [q for i, q in enumerate(out) if np.abs(q - out[i - 1]).max() > 1e-6]
    return clean if len(clean) > 2 else None


def offset(path, d) -> list:
    """A path (z, y) moved outwards (to the left of its way) by so much an edge."""
    lines = []
    for (a, b), (c, e), k in zip(path, path[1:], d):
        n = math.hypot(c - a, e - b)
        nx, ny = -(e - b) / n, (c - a) / n
        lines.append((nx, ny, nx * a + ny * b + k))

    def meet(l, m):
        det = l[0] * m[1] - l[1] * m[0]
        return ((l[2] * m[1] - l[1] * m[2]) / det, (l[0] * m[2] - l[2] * m[0]) / det)
    end = lambda q, l, k: (q[0] + k / l[0], q[1]) if abs(l[0]) > .7 else (q[0], q[1] + k / l[1])    # a steep end stays level, a flat one above its spot
    return [end(path[0], lines[0], d[0])] + [meet(a, b) for a, b in zip(lines, lines[1:])] + [end(path[-1], lines[-1], d[-1])]


def swell(pts, by: float) -> list:
    """A convex shape with every edge moved out by so much."""
    mid = np.mean(pts, 0)
    lines = []
    for a, b in zip(pts, pts[1:] + pts[:1]):
        n = np.array([b[1] - a[1], a[0] - b[0]]) / math.hypot(b[0] - a[0], b[1] - a[1])
        n = n if n @ (np.array(a) - mid) > 0 else -n
        lines.append((n, n @ np.array(a) + by))
    return [tuple(np.linalg.solve(np.stack([l[0], m[0]]), [l[1], m[1]])) for l, m in zip(lines[-1:] + lines[:-1], lines)]


class Wreck(Solid):
    """{@code size}: wide, high, deep, in sixteenths. {@code cuts}: where long pieces are cut, along (x, z), so that each stays
    by the cell it is kept in. {@code dim}: how fine the paint of linings and wheel wells is, next to the rest."""

    def __init__(self, name: str, size, cuts=((), (32,)), dim: float = 1.0, **kw):
        super().__init__(name, dirt=kw.pop('dirt', .8), **kw)
        self.dim = dim
        self.size, self.cuts, self.skins = size, {0: cuts[0], 2: cuts[1]}, {}

    def skin(self, view: str, *painters) -> Skin:
        """A side's picture, painted by each in turn; {@code left} and {@code right} painters are told which by p.view."""
        if view not in self.skins:
            self.skins[view] = Skin(self.name, view, self.size)
        for fn in painters:
            fn(self.skins[view])
        return self.skins[view]

    def lining(self, view: str, colour: str = '#3a3d3b', paint=None) -> Skin:
        """The inside of a side: trim, light where there is glass, open where one can look through."""
        if view + ' in' not in self.skins:
            look = self.skins[view + ' in'] = Skin(self.name + ' in', view, self.size)
            look.fill(colour)
            look.lift((look.cloud(12, 'trim', octaves=3) - .5) * .06)
            if paint:
                paint(look)
            for m, open_ in self.skin(view).holes:
                if open_:
                    look.cut(m)
                else:
                    look.lay('#6e8182', m * .9)
                    look.lift(m * ((look.cloud(9, 'grime', octaves=4) - .5) * .12 + .04))
        return self.skins[view + ' in']

    def door(self, look: Skin, side: str, low, x: float, cab: 'Cabin' = None, high=None, thick: float = 1.1, trim: str = '#4a4d4a', glass=None, state='whole', seed=0) -> None:
        """A door standing by itself, cut from a side's picture: its lower part {@code low}, corners (z, y) at {@code x}, and its window
        frame {@code high} in the cabin's side. Turn or move it with {@link #turned}."""
        way = -1 if side == 'left' else 1
        back = lambda p: (p.fill(trim), panel(p, p.w * .12, p.h * .2, p.w * .88, p.h * .82, None, -.08), p.lift((p.cloud(9, 'b', octaves=3) - .5) * .06))
        inner = Skin(self.name + ' door', side, self.size)
        inner.fill(trim)
        inner.lift((inner.cloud(9, 'b', octaves=3) - .5) * .06)
        inner.alpha = look.alpha
        outer, inside = [(x, y, z) for z, y in low], [(x - way * thick, y, z) for z, y in low]
        self.face(outer, look, (way, 0, 0))
        self.face(inside, back, (-way, 0, 0), 'plastic:dark', cut=False)
        mid = np.mean(low, 0)
        rims = [(outer, inside, low, mid)]
        if high:
            a, b = [cab.lift(side, *q) for q in high], [cab.lift(side, *q, by=-thick * .8) for q in high]
            self.face(a, look, (way, 0, 0))
            self.face(b, inner, (-way, 0, 0), 'plastic:dark')
            rims.append((a, b, high, np.mean(high, 0)))
            if glass:
                pane3(cab, side, glass, state, seed, both=True)
        for a, b, flat, mid in rims:
            for i in range(len(a)):
                z, y = (flat[i][0] + flat[i - 1][0]) / 2 - mid[0], (flat[i][1] + flat[i - 1][1]) / 2 - mid[1]
                if high and abs(flat[i][1] - flat[i - 1][1]) < .01 and abs(flat[i][1] - low[-1][1]) < .3:
                    continue                                            # where the frame stands on the door
                e = np.array([0, flat[i][0] - flat[i - 1][0], -(flat[i][1] - flat[i - 1][1])])
                self.face([a[i - 1], a[i], b[i], b[i - 1]], look, e if e @ np.array([0, y, z]) > 0 else -e, lift=-.03, cut=False)

    def rim(self, outer, inner, on='#4a4d4a', skip=()) -> None:
        """The edge of an opening between the outer skin and the lining, from corner to corner; {@code skip}: edges (from corner i on)
        that something else closes."""
        outer, inner = [np.array(q, float) for q in outer], [np.array(q, float) for q in inner]
        mid = np.mean(outer, 0)
        for i, a in enumerate(outer):
            j = (i + 1) % len(outer)
            if i not in skip:
                self.face([a, outer[j], inner[j], inner[i]], on if callable(on) else lambda p: p.fill(on), mid - (a + outer[j]) / 2, 'plastic:dark', cut=False)

    def body(self, lo, hi) -> None:
        """Mass that is not drawn: it darkens what is under and beside it."""
        self.box(lo, hi, 'iron', only=())

    def face(self, pts, look, out, mat_: str = 'enamel:white', lift: float = 0.0, both: bool = False, detail: float = 1.0, lean: bool = False,
             shade: bool = True, cut: bool = True, lit: int = 0) -> None:
        """A flat piece by its corners (x, y, z), in order. {@code look}: a side's picture, or a painter of its own; {@code out}: about
        which way it faces. {@code lean}: its texels lie along its longest edge."""
        pts = [np.array(q, float) for q in pts]
        n = sum(np.cross(a, b) for a, b in zip(pts, pts[1:] + pts[:1]))
        n = n / np.linalg.norm(n)
        if n @ np.array(out, float) < 0:
            n = -n
        if max(abs((q - pts[0]) @ n) for q in pts) > .02:
            raise ValueError(f'{self.name}: {[tuple(np.round(q, 2)) for q in pts]} is not flat')
        todo = [pts]
        if cut and not callable(look):
            for axis, at in self.cuts.items():
                for c in at:
                    todo = [part for q in todo for part in (_clip(q, axis, c, True), _clip(q, axis, c, False)) if part]
        look = self.skin(look) if isinstance(look, str) else look
        for q in todo:
            self._piece(q, look, n, mat_, lift, detail, lean, shade, lit)
            if both:
                self._piece(q, look, -n, mat_, lift, detail, lean, shade, lit, flip=True)

    def _piece(self, pts, look, n, mat_, lift, detail, lean, shade, lit, flip=False) -> None:
        def fit(u):
            u = u - n * (u @ n)
            u = u / np.linalg.norm(u)
            v = np.cross(u, n)
            a, b = [q @ u for q in pts], [q @ v for q in pts]
            return u, v, min(a), min(b), max(a) - min(a), max(b) - min(b)
        right = np.cross(UP, n) if abs(n[1]) < .9 else np.array([1., 0, 0])
        frame_ = fit(right)
        if lean or not callable(look):
            edge = max((b - a for a, b in zip(pts, pts[1:] + pts[:1])), key=np.linalg.norm)
            other = fit(edge if edge @ right > 0 or abs(edge @ right) < 1e-6 and edge[1] < 0 else -edge)
            if lean or other[4] * other[5] < frame_[4] * frame_[5] * .7:
                frame_ = other
        u, v, a0, b0, lu, lv = frame_
        p = n * (pts[0] @ n) + u * a0 + v * b0
        u, v = u * lu, v * lv
        poly = [(float((q - p) @ u / lu ** 2), float((q - p) @ v / lv ** 2)) for q in pts]
        m, t = self.stack[-1]
        k = self.res / 16 * detail

        def sample(paint: Paint) -> None:
            q = p + (paint.x / (lu * k))[..., None] * u + (paint.y / (lv * k))[..., None] * v
            tx, ty = look.of(q)
            i, j = np.clip((ty * SS).astype(int), 0, look.H - 1), np.clip((tx * SS).astype(int), 0, look.W - 1)
            paint.lab, paint.alpha = look.lab[i, j].copy(), look.alpha[i, j].copy()
            if lift:
                paint.lift(lift)
            if look.dirt is None:
                look.dirt = look.cloud(9, 'dirt', octaves=4)
            paint.cloud = lambda cell, *key, **kw: look.dirt[i, j] if key == ('dirt',) else Paint.cloud(paint, cell, *key, **kw)
        on = sample if isinstance(look, Skin) else (lambda q: (look(q), q.mirror())) if flip else look
        at = '/'.join(','.join(f'{c:.1f}' for c in q) for q in pts)
        self.patches.append(Patch(m @ p + t, m @ u, m @ v, m @ n, mat_, on, -1, -1, '', poly, detail, False, (0.0, 0.0), lit, shade,
                                  name=f'{getattr(look, "view", "face")} {at} {np.round(n, 1)}', cond=self.conds[-1]))

    def ring(self, path, d, x0: float, x1: float, b: float, looks, skip=(), lift: float = .03, edges=None) -> list:
        """Bodywork over a path (z, y) seen from the side, from {@code x0} to {@code x1}: the middle of it stands {@code d} proud of
        the sides, and slanting strips {@code b} wide lead over. {@code looks}: the picture for each edge. Returns the middle's path."""
        c = offset(path, d)
        for i, look in enumerate(looks):
            if i in skip or not look:
                continue
            (z0, y0), (z1, y1), (c0, e0), (c1, e1) = path[i], path[i + 1], c[i], c[i + 1]
            out = np.array([0, -(c0 - c1), 0]) + np.array([0, 0, -(e1 - e0)])
            self.face([(x0 + b, e0, c0), (x0 + b, e1, c1), (x1 - b, e1, c1), (x1 - b, e0, c0)], look, out)
            if d[i] or math.hypot(c0 - z0, e0 - y0) > .01 or math.hypot(c1 - z1, e1 - y1) > .01:
                for x, xb, way in ((x0, x0 + b, -1), (x1, x1 - b, 1)):
                    q = [(x, y0, z0), (x, y1, z1), (xb, e1, c1), (xb, e0, c0)]
                    self.face([a for k, a in enumerate(q) if max(abs(s - t) for s, t in zip(a, q[k - 1])) > 1e-6], (edges or {}).get(i, look), out + np.array([way * .8, 0, 0]), lift=lift)
        # The edge of a bonnet or a boot lid, against the glass.
        for (z, y), (e, h), look, way in ((path[0], c[0], looks[0], -1), (path[-1], c[-1], looks[-1], 1)):
            if look and h - y > .05:
                self.face([(x0, y, z), (x0 + b, h, z), (x1 - b, h, z), (x1, y, z)], look, (0, 0, way), lift=-.08)
        return c

    def cabin(self, base, top, y0: float, y1: float, nose=(1.8, 1.8), tail=(1.8, 1.8), slim: float = .85, looks=('left', 'right', 'front', 'back'),
              corner=('front', 'back'), inner: bool = True, skip=()) -> 'Cabin':
        """The part with windows: from a rectangle (x0, z0, x1, z1) at y0 to a smaller one at y1, its corners cut by so much along
        x and z at the {@code nose} and the {@code tail}, {@code slim} times that at the top."""
        return Cabin(self, base, top, y0, y1, nose, tail, slim, looks, corner, inner, skip)

    def lined(self, cab: 'Cabin', colour: str = '#5b5d56', deep: float = .25) -> None:
        """The roof's inside."""
        (x0, z0, x1, z1), y, (nx, nz), (tx, tz) = cab.top, cab.y1 - deep, cab.nose1, cab.tail1
        q = [(x0, y, z0 + nz), (x0 + nx, y, z0), (x1 - nx, y, z0), (x1, y, z0 + nz), (x1, y, z1 - tz), (x1 - tx, y, z1), (x0 + tx, y, z1), (x0, y, z1 - tz)]
        self.face([a for i, a in enumerate(q) if np.abs(np.subtract(a, q[i - 1])).max() > .01], lambda p: (p.fill(colour), p.lift((p.cloud(14, 'b', octaves=3) - .5) * .08), ribs(p, 16, 1.6, 'y')), (0, -1, 0), 'cloth:grey', cut=False, detail=self.dim)

    def roof(self, cab: 'Cabin', high: float, inset: float, look='top') -> None:
        """A roof on it: a slight crown."""
        (x0, z0, x1, z1), y, (nx, nz), (tx, tz) = cab.top, cab.y1, cab.nose1, cab.tail1
        a0, b0, a1, b1, h = x0 + inset, z0 + inset * 1.6, x1 - inset, z1 - inset, y + high
        self.face([(a0, h, b0), (a1, h, b0), (a1, h, b1), (a0, h, b1)], look, UP)
        for x, a, w, in ((x0, a0, -1), (x1, a1, 1)):
            self.face([(x, y, z0 + nz), (x, y, z1 - tz), (a, h, b1), (a, h, b0)], look, (w, 1, 0), lift=.02)
            if nx > .01:
                self.face([(x, y, z0 + nz), (x - w * nx, y, z0), (a, h, b0)], look, (w, 1, -1), lift=.02)
            if tx > .01:
                self.face([(x, y, z1 - tz), (x - w * tx, y, z1), (a, h, b1)], look, (w, 1, 1), lift=.02)
        self.face([(x0 + nx, y, z0), (x1 - nx, y, z0), (a1, h, b0), (a0, h, b0)], look, (0, 1, -1), lift=.02)
        self.face([(x0 + tx, y, z1), (x1 - tx, y, z1), (a1, h, b1), (a0, h, b1)], look, (0, 1, 1), lift=.02)

    # -- parts ----------------------------------------------------------------------------------------------------
    def wheel(self, x0: float, x1: float, z: float, r: float, hub, flat: float = 0.0, n: int = 12, tread: str = 'rubber', turn: float = 0.0) -> None:
        """A wheel; its outer face at {@code x1}, painted by {@code hub} (a disc's painter). {@code flat}: how far it has sunk;
        {@code turn}: steered by so many degrees."""
        cy = r - flat
        way = 1 if x1 > x0 else -1
        ring_ = []
        for i in range(n):
            a = 2 * math.pi * (i + .5) / n
            y, w = cy + r * math.sin(a), r * math.cos(a)
            if y < .02 or flat and y < flat * .9:
                y, w = 0.02 if y < flat * .5 else y, w * (1 + .07 * flat)
            ring_.append((y, z + w))
        with self.turned(('y', turn, ((x0 + x1) / 2, 0, z))):
            for i in range(n):
                (ya, za), (yb, zb) = ring_[i], ring_[(i + 1) % n]
                if max(ya, yb) < .05:
                    continue
                self.face([(x0, ya, za), (x1, ya, za), (x1, yb, zb), (x0, yb, zb)], lambda p, up=max(0, (ya + yb) / 2 - cy) / r: (_tread(p), p.lift(-.12 * up)), (0, (ya + yb) / 2 - cy, (za + zb) / 2 - z), tread, cut=False)
            lo = min(y for y, _ in ring_)
            high = max(y for y, _ in ring_) - cy
            self.face([(x1, y, w) for y, w in ring_], lambda p: hub(p, p.w / 2, high * p.k, r * p.k), (way, 0, 0), tread, cut=False)
            self.face([(x0, y, w) for y, w in ring_[1::3]], lambda p: p.lift(-.05), (-way, 0, 0), tread, cut=False)
            if flat:                                                    # the wall of a flat tyre bulges where it stands
                self.box((min(x1, x1 + way * .5), 0, z - r * .62), (max(x1, x1 + way * .5), .9 + flat * .35, z + r * .62), 'rubber', skip=('down', 'east' if way < 0 else 'west'))
        self.body((min(x0, x1), .3, z - r * .7), (max(x0, x1), cy + r * .7, z + r * .7)) if not turn else None

    def well(self, x0: float, x1: float, z0: float, z1: float, y0: float, y1: float) -> None:
        """The dark behind a wheel arch: x0 is its inner wall, x1 where it opens."""
        way = 1 if x1 > x0 else -1
        dark = lambda p: (p.fill('#2b2b28'), p.lift((p.cloud(5, 'mud', octaves=3) - .5) * .08))
        self.face([(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)], dark, (way, 0, 0), 'iron', detail=self.dim)
        self.face([(x0, y1, z0), (x0, y1, z1), (x1, y1, z1), (x1, y1, z0)], dark, (0, -1, 0), 'iron', detail=self.dim)
        for z, s in ((z0, 1), (z1, -1)):
            self.face([(x0, y0, z), (x0, y1, z), (x1, y1, z), (x1, y0, z)], dark, (0, 0, s), 'iron', detail=self.dim)

    def tuft(self, x: float, z: float, high: float = 6, wide: float = 6, turn: float = 20, dry: float = .2, y: float = 0, n: int = 2) -> None:
        """Grass that has come up: blades on crossed cards."""
        wide *= 1.3
        for k in range(n):
            a = math.radians(turn + 180 * k / n)
            c, s = math.cos(a) * wide / 2, math.sin(a) * wide / 2
            self.face([(x - c, y, z - s), (x - c, y + high, z - s), (x + c, y + high, z + s), (x + c, y, z + s)], lambda p, k=k: blades(p, (x, z, k), dry), (-s, 0, c), 'leaf', both=True, shade=False)

    def silt(self, x: float, z: float, wide: float = 12, deep: float = 12, wet: float = .5) -> None:
        """What has gathered on the ground by a wheel and stayed: earth and leaves, moss in it. Grass roots there."""
        self.face([(x - wide / 2, .12, z - deep / 2), (x + wide / 2, .12, z - deep / 2), (x + wide / 2, .12, z + deep / 2), (x - wide / 2, .12, z + deep / 2)], lambda p: _silt(p, (x, z), wet), UP, 'soil', cut=False, shade=False)

    def verge(self, a, b, high: float = 4, dry: float = .3, y: float = 0) -> None:
        """Low grass and litter along a line from a to b (x, z): what gathers under a sill and is never swept."""
        (x0, z0), (x1, z1) = a, b
        self.face([(x0, y, z0), (x0, y + high, z0), (x1, y + high, z1), (x1, y, z1)], lambda p: low_grass(p, (x0, z0, x1, z1), dry), (-(z1 - z0), 0, x1 - x0), 'leaf', both=True, shade=False)

    def seat(self, x: float, z: float, y: float = 6.5, wide: float = 7, colour: str = '#4a4d4c', head: bool = True, high: float = 9.5, lean: float = 12) -> None:
        """A front seat: cushion, leaning back, head rest."""
        m = f'vinyl:{colour}'
        self.box((x - wide / 2, y - 2.5, z - 4), (x + wide / 2, y, z + 3.6), m, skip=('down', 'south'))
        with self.turned(('x', -lean, (0, y, z + 3))):
            self.box((x - wide / 2 + .2, y - 1, z + 2.4), (x + wide / 2 - .2, y + high, z + 4.6), m, on={'north': lambda p: (seam(p, 3, 0, 3, p.h, 1, .08), seam(p, p.w - 3, 0, p.w - 3, p.h, 1, .08))}, skip=('down',))
            if head:
                self.box((x - wide * .3, y + high + .6, z + 2.6), (x + wide * .3, y + high + 3.4, z + 4.2), m, skip=('down',))

    def steering(self, x: float, y: float, z: float, r: float = 2.7, lean: float = 30) -> None:
        with self.turned(('x', lean, (x, y, z))):
            self.face([(x - r, y - r, z), (x - r, y + r, z), (x + r, y + r, z), (x + r, y - r, z)], _steer, (0, 0, 1), 'plastic:black', both=True)
            self.tube([(x, y, z), (x, y, z - 4)], .5, 'plastic:black', ends=False)

    def mirror(self, x: float, y: float, z: float, way: int, w: float = 2.6, h: float = 2.0, d: float = 1.3) -> None:
        """A door mirror on its foot."""
        a, b = sorted((x + way * .5, x + way * (.5 + w)))
        self.box((a, y, z), (b, y + h, z + d), 'plastic:dark', on={'south': lambda p: (p.lay('#7f9092', p.box(.8, .8, p.w - .8, p.h - .8, .3)), p.lift(step(p.x + p.y, 4, 5) * step(p.x + p.y, 7, 6) * .1))})
        self.box((min(x, x + way * .5), y + .3, z + .2), (max(x, x + way * .5), y + 1.2, z + 1), 'plastic:dark')

    def plate(self, pts, out, top: str, main: str, ground='#b79a4b', ink='#2d3128') -> None:
        """A number plate."""
        def on(p):
            p.fill(tone(ground), .55)
            p.lift((p.cloud(9, 'b', octaves=3) - .5) * .1)
            w, h = p.w, p.h
            text(p, top, w / 2, h * .05, h * .34, ink, anchor='middle', worn=.05)
            text(p, main, w / 2, h * .36, h * .6, ink, anchor='middle', worn=.12, squeeze=.92)
            frame(p, .4, .4, w - .4, h - .4, .8, .12)
            for x in (w * .2, w * .8):
                bolt(p, x, h * .16, 1.1)
            weep(p, (w * .2, w * .8), h * .2, (3, 9), strength=.4)
        self.face(pts, on, out, 'flat:white', detail=3)

    def _pack(self) -> None:
        """Packs the pieces under a skyline: long and tall ones of a vehicle waste half a sheet in rows."""
        def lay(sizes, w, h):
            sky, out = [(0, 0, w)], []                                  # (x, y, wide): how far down each stretch is taken
            for a, b in sizes:
                a, b, best = a + 2, b + 2, None
                for i, (x, _, _) in enumerate(sky):
                    if x + a > w:
                        break
                    y, left, j = 0, a, i
                    while left > 0:
                        y, left, j = max(y, sky[j][1]), left - sky[j][2], j + 1
                    if y + b <= h and (best is None or (y + b, x) < best[:2]):
                        best = (y + b, x, y)
                if best is None:
                    return None
                low, x, y = best
                out.append((x + 1, y + 1))
                new = []
                for sx, sy, sw in sky:
                    if sx < x:
                        new.append((sx, sy, min(sw, x - sx)))
                    if sx + sw > x + a:
                        new.append((max(sx, x + a), sy, sx + sw - max(sx, x + a)))
                sky = sorted(new + [(x, low, a)])
            return out
        from .. import solid
        was = solid._shelves
        solid._shelves = lay
        try:
            super()._pack()
        finally:
            solid._shelves = was


    def _cells(self, size, free=False):
        """As ever, but without the game's own corner shading: it is worked out from inside a block's cube, and most of these
        pieces reach out of theirs."""
        cells = super()._cells(size, free)
        for els, quads in cells.values():
            for el in els:
                el['neoforge_data'] = {**el.get('neoforge_data', {}), 'ambient_occlusion': False}
            for q in quads:
                q['ambientocclusion'] = False
        return cells


class Cabin:
    """The windowed part of a body; {@link #panes} puts glass in a side's openings, set in a little, and a lining inside."""

    def __init__(self, s: Wreck, base, top, y0, y1, nose, tail, slim, looks, corner, inner, skip):
        self.s, self.base, self.top, self.y0, self.y1 = s, base, top, y0, y1
        self.nose1, self.tail1 = tuple(v * slim for v in nose), tuple(v * slim for v in tail)
        self.nose, self.tail = nose, tail
        (x0, z0, x1, z1), (a0, b0, a1, b1) = base, top
        (nx, nz), (tx, tz), (mx, mz), (ux, uz) = nose, tail, self.nose1, self.tail1
        self.sides = {
            'left': ([(x0, y0, z0 + nz), (a0, y1, b0 + mz), (a0, y1, b1 - uz), (x0, y0, z1 - tz)], (-1, 0, 0)),
            'right': ([(x1, y0, z0 + nz), (a1, y1, b0 + mz), (a1, y1, b1 - uz), (x1, y0, z1 - tz)], (1, 0, 0)),
            'front': ([(x0 + nx, y0, z0), (a0 + mx, y1, b0), (a1 - mx, y1, b0), (x1 - nx, y0, z0)], (0, 0, -1)),
            'back': ([(x0 + tx, y0, z1), (a0 + ux, y1, b1), (a1 - ux, y1, b1), (x1 - tx, y0, z1)], (0, 0, 1))}
        for name, (pts, out) in self.sides.items():
            if name in skip:
                continue
            s.face(pts, looks[('left', 'right', 'front', 'back').index(name)], out)
            if inner:
                self._line(name, pts, out)
        for x, a, w, name in ((x0, a0, -1, 'left'), (x1, a1, 1, 'right')):
            if nx > .01 and 'front' not in skip:                        # the bit of cowl beside the pillar's foot
                s.face([(x, y0, z0), (x, y0, z0 + nz), (x - w * nx, y0, z0)], 'top', UP)
            open_ = inner and any(gone for view in self.sides for _, gone in s.skin(view).holes)
            for q, look, way in (([(x, y0, z0 + nz), (a, y1, b0 + mz), (a - w * mx, y1, b0), (x - w * nx, y0, z0)], corner[0], -1),
                                 ([(x, y0, z1 - tz), (a, y1, b1 - uz), (a - w * ux, y1, b1), (x - w * tx, y0, z1)], corner[1], 1)):
                if (nx if way < 0 else tx) > .01:
                    s.face(q, look, (w, 0, way), lift=.03)
                    if open_:                                           # one sees the pillar's back through the window
                        s.face(q, lambda p: p.fill('#3a3d3b'), (-w, 0, -way), 'plastic:dark', cut=False)

    def lift(self, name: str, a: float, b: float, by: float = 0.0) -> tuple:
        """The spot (x, y, z) of a side that lies at (a, b) on its picture, moved out of it by so much."""
        pts, out = self.sides[name]
        q = [np.array(v, float) for v in pts]
        n = np.cross(q[1] - q[0], q[2] - q[0])
        n = n / np.linalg.norm(n)
        n = n if n @ np.array(out, float) > 0 else -n
        k = 2 if name in ('left', 'right') else 0                       # which way along the picture runs
        other = 2 - k
        at = np.zeros(3)
        at[k], at[1] = a, b
        at[other] = (n @ q[0] - n[k] * a - n[1] * b) / n[other]
        return tuple(at + n * by)

    def _line(self, name, pts, out) -> None:
        """The inside of a side: dark trim, light where there is glass, open where the picture says ({@code skin.gone})."""
        s = self.s
        n = np.array(out, float)
        k = 2 if name in ('left', 'right') else 0
        mid = (min(p[k] for p in pts) + max(p[k] for p in pts)) / 2
        # The four linings run on past each other in the corners, so that no gap is left between them.
        a, b, c = (np.array(v, float) for v in pts[:3])
        m = np.cross(b - a, c - a)
        far = .92 * np.linalg.norm(m) / abs(m[2 - k])                   # how far in it stands, level

        def beyond(v):                                                  # how far on it runs before it meets the pillar
            cut = (self.nose if v < mid else self.tail) if k else self.nose if name == 'front' else self.tail
            return far * (cut[1] / cut[0] if k else cut[0] / cut[1]) if all(cut) else 0
        inside = [self.lift(name, p[k] + math.copysign(beyond(p[k]), p[k] - mid), p[1] - (.1 if p[1] > (self.y0 + self.y1) / 2 else 0), by=-1.0) for p in pts]
        s.face(inside, s.lining(name), -n, 'plastic:dark', detail=s.dim)


def window(p: Skin, pts, gone: bool = False, round: float = 1.0, seal: float = 1.1) -> None:
    """Cuts a window; {@code gone}: one can look through it (broken glass or none)."""
    p.holes.append((p.hole(pts, round, seal), gone))


def doorway(p: Skin, pts, round: float = 1.0) -> Skin:
    """Cuts a door out of a side; returns the side as it was, for the door itself."""
    was = copy.copy(p)
    was.lab, was.alpha, was.holes = p.lab.copy(), p.alpha.copy(), []
    p.holes.append((p.hole(pts, round), True))
    return was


def pane3(c: Cabin, name: str, pts, state: str = 'whole', seed: int = 0, by: float = -.35, grow_: float = .94, behind=(), dusty: float = .5, both: bool = False,
          sash: float = 0) -> None:
    """Glass in a window of a cabin's side, given by the window's corners. {@code state}: whole, crazed, broken, gone. {@code sash}: how far
    down the upper light ends, as a part of its height."""
    if state == 'gone':
        return
    q = [c.lift(name, a, b, by) for a, b in swell(pts, grow_)]
    on, out = lambda p: (_glass(p, state, seed, behind, dusty), sash and _sash(p, sash, seed)), np.array(c.sides[name][1], float)
    c.s.face(q, on, out, 'glass', cut=False)
    if both or state == 'broken':
        c.s.face(q, lambda p: (p.mirror(), on(p), p.mirror()), -out, 'glass', cut=False, detail=c.s.dim)


def _glass(p: Paint, state: str, seed: int, behind, dusty: float) -> None:
    w, h = p.w, p.h
    p.lay('#55605b', .42)                                               # old glass is grey and green, not blue
    for x0, y0, x1, y1 in behind:                                       # what stands behind it, as parts of its size
        m = np.maximum(p.box(x0 * w, y0 * h + 2, x1 * w, y1 * h, 1), p.box(x0 * w + 1.4, y0 * h, x1 * w - 1.4, y0 * h + 3, 1.4))
        p.lay('#22292a', m * .55)
    p.lay('#a3b0aa', np.clip(1 - p.y / h, 0, 1) ** 1.5 * .26)
    grow(p, step(p.y, h * .55, h) * dusty + step(p.y, h * .12, 0) * dusty * .5, DUST, 'dust', .5)
    p.lay('#8a8674', p.runs('rain', seed, count=max(3, int(w / 7)), top=0, length=(h * .3, h * 1.1), width=(1, 3.4)) * .26 * dusty)
    r = p.rng('glass', seed)
    if state == 'crazed':
        _crazed(p, seed)
    if state == 'broken':
        cx, cy = w * (.42 + .16 * r.random()), h * (.36 + .1 * r.random())
        n = 15
        a = (np.arange(n) + r.random(n) * .8) / n * 2 * np.pi
        k = np.where(np.arange(n) % 2 == 0, .62 + .3 * r.random(n), 1.0 + .35 * r.random(n))
        pts = [(cx + np.cos(t) * j * w * .56, cy + np.sin(t) * j * h * (.62 if np.sin(t) < 0 else .5)) for t, j in zip(a, k)]
        m = p.draw(lambda d, at: d.polygon([at(*q) for q in pts], fill=255))
        rays = p.draw(lambda d, at: [d.line([at(*q), at(cx + (q[0] - cx) * 2.2, cy + (q[1] - cy) * 2.2)], fill=255, width=2) for q in pts[::2]])
        p.lay('#c0ccc8', rays * (1 - m) * .5)
        p.lay('#c9d4cf', np.clip(p.draw(lambda d, at: d.polygon([at(*q) for q in pts], fill=255), .35) * 2, 0, 1) * (1 - m) * .5)
        p.cut(m)


def _crazed(p: Paint, seed: int) -> None:
    """Cracked, but still in its frame: a blow off to one side with cracks that wander out of it, or long ones from a corner."""
    w, h, r = p.w, p.h, p.rng('crazed', seed)
    m, reach = np.zeros((p.H, p.W)), math.hypot(w, h)
    if seed % 3 != 2:
        cx, cy = w * (.24 + .12 * r.random()), h * (.3 + .4 * r.random())
        if seed % 2:
            cx = w - cx
        n = 8 + int(r.integers(4))
        turns = (np.arange(n) + r.random(n) * .9) / n * 360
        for i, a in enumerate(turns):
            m = np.maximum(m, p.crack(cx, cy, reach * (.14 + .5 * r.random() ** 1.7), a, 'ray', seed, i, width=.5, wander=.13, fork=.05) * (.6 + .4 * r.random()))
        for i, (a, b) in enumerate(zip(turns, [*turns[1:], turns[0] + 360])):    # a few splinters between them, close in
            for k in (3.2, 5.6):
                if r.random() < .5:
                    u, v = math.radians(a), math.radians(b)
                    j, q = k * (.8 + .4 * r.random()), k * (.8 + .4 * r.random())
                    m = np.maximum(m, p.draw(lambda d, at: d.line([at(cx + math.cos(u) * j, cy + math.sin(u) * j), at(cx + math.cos(v) * q, cy + math.sin(v) * q)], fill=255, width=2)) * .7)
        near = np.hypot(p.x - cx, p.y - cy) + (p.cloud(3, 'crush', seed, octaves=2) - .5) * 2.4
        p.lay('#a9b5af', step(near, 7, 1) * .3)
        p.lay('#c5cdc6', step(near, 1.9, 1.1) * .8)
    else:
        for i in range(2 + int(r.integers(2))):
            a = r.random()
            x, y, t = (w * a, h, 235 + 70 * r.random()) if i else (0 if seed % 2 else w, h * (.55 + .4 * a), -25 - 25 * r.random() if seed % 2 else 205 + 25 * r.random())
            m = np.maximum(m, p.crack(x, y, reach * (.5 + .45 * r.random()), t, 'long', seed, i, width=.55, wander=.2, fork=.16))
    p.lift(-np.clip(p.shift(m, .6, .8) - m, 0, 1) * .1)
    p.lay('#bcc7c1', np.clip(m, 0, 1) * .72)


def _sash(p: Paint, at: float, seed: int) -> None:
    """A bar across a window whose upper lights slide, and the upright between them."""
    y, x = p.h * at, p.w * (.5 + (seed % 3 - 1) * .06)
    m = np.clip(p.box(0, y - .8, p.w, y + .8, .2) + p.box(x - .7, 0, x + .7, y, .2), 0, 1)
    p.lay('#3a3f3e', m)
    p.lift(p.box(0, y - .8, p.w, y - .1, .2) * .1)
    p.alpha = np.maximum(p.alpha, step(m, .4, .6))


def _tread(p: Paint) -> None:
    p.lay('#6a6350', .2 + p.patches(.4, 8, 'dust', edge=.5) * .25)           # the road's dust, dried on
    p.lift(-p.every(3.2, 1.0, 'y', 1) * .06)
    for x in (p.w * .3, p.w * .7):
        seam(p, x, 0, x, p.h, .8, .08)


def _silt(p: Paint, key, wet: float) -> None:
    d = np.hypot(p.x / p.w - .5, p.y / p.h - .5) * 2
    f = d + (p.cloud(9, 'edge', key, octaves=5, rough=.6) - .5) * 1.05
    p.lift((p.cloud(5, 'lumps', key, octaves=3) - .5) * .1 - .03)
    grow(p, step(f, .7, .1) * (.4 + wet), key=('moss', key), strength=.8)
    p.lay('#6d5a3d', step(p.cloud(2.4, 'litter', key, octaves=2), .74, .8) * step(f, .9, .3) * .7)
    p.cut(step(f, .7, .74))


def _steer(p: Paint) -> None:
    c = p.w / 2
    d = np.hypot(p.x - c, p.y - c)
    ring_ = step(np.abs(d - c * .86), .95, .55)
    bar = p.box(c * .2, c - .7, p.w - c * .2, c + .9, .2) + p.box(c - .8, c, c + .8, p.h - c * .2, .2)
    p.cut(1 - np.clip(ring_ + bar * (d < c * .9) + p.disc(c, c, c * .3), 0, 1))


def blades(p: Paint, key, dry: float) -> None:
    """Grass from one root: long blades that arch over to both sides, short ones thick about the foot, straw among them."""
    r, a = p.rng('blades', key), np.zeros((p.H, p.W))
    n = max(7, int(p.w * .54))
    first = r.random()
    for k in range(n):
        short = k % 5 < 2
        u = float(np.clip((first + k * .618) % 1 * 2 - 1 + r.normal(0, .12), -1, 1))     # how far over it goes, and which way
        x = p.w * (.5 + .3 * u + .03 * r.normal())
        tall = p.h * ((.16 + .26 * r.random()) if short else (.42 + .56 * r.random() ** .8) * (1 - .34 * abs(u)))
        run, turn = p.w * (.2 * u + .07 * r.normal()) * (.5 if short else 1), .7 + 1.4 * abs(u)
        t = np.linspace(0, 1, 8)
        px, py = x + run * (1 - np.cos(t * turn)) / (1 - math.cos(turn)), p.h - tall * np.sin(t * turn) / math.sin(min(turn, math.pi / 2))
        half = .56 - .16 * t
        m = p.draw(lambda d, at: d.polygon([at(i - q, j) for i, j, q in zip(px, py, half)] + [at(i + q, j) for i, j, q in zip(px[::-1], py[::-1], half[::-1])], fill=255))
        straw = not short and r.random() < dry
        light = (.2 if straw else .1) + .22 * k / n + .5 * np.clip(1 - p.y / p.h, 0, 1) + r.normal(0, .12)
        p.lay(STRAW if straw else GRASS, m, np.clip(light, 0, 1))
        a = np.maximum(a, m)
    p.alpha = a


def damp(p: Paint) -> None:
    """Card that has stood in an open car: grey, dark from the foot, a tide line where the wet stopped."""
    f = 1 - p.y / p.h + (p.cloud(10, 'wet', octaves=4) - .5) * .5
    p.lay('#857a66', np.ones_like(p.x) * .5)
    p.lay('#4f463a', step(f, .5, .3) * .5)
    p.lay('#3f382f', step(np.abs(f - .48), .05, .01) * .3)


def low_grass(p: Paint, key, dry: float) -> None:
    """A strip of short grass seen from the side: thick here and thin there, running out at both ends."""
    r, a = p.rng('low', key), np.zeros((p.H, p.W))
    thick = p.cloud(14, 'low', key, 'c', octaves=2)[0]
    for k in range(int(p.w * 1.1)):
        x = p.w * r.random()
        full = (.25 + .75 * thick[min(p.W - 1, int(x * SS))]) * min(1, 3.2 * min(x, p.w - x) / p.w + .15)
        if r.random() > .3 + full:
            continue
        tall, lean = p.h * (.3 + .68 * full * r.random() ** .7), r.normal(0, .3)
        t = np.linspace(0, 1, 4)
        px, py = x + lean * p.h * t ** 1.8, p.h - tall * t
        half = .62 - .2 * t
        m = p.draw(lambda d, at: d.polygon([at(i - q, j) for i, j, q in zip(px, py, half)] + [at(i + q, j) for i, j, q in zip(px[::-1], py[::-1], half[::-1])], fill=255))
        straw = r.random() < dry
        p.lay(STRAW if straw else GRASS, m, np.clip((.25 if straw else .06) + .4 * r.random() + .4 * np.clip(1 - p.y / p.h, 0, 1), 0, 1))
        a = np.maximum(a, m)
    p.alpha = a


def steel_hub(colour: str = 'silver', holes: int = 8, cap: str = 'silver', old: float = .5):
    """A pressed steel wheel in its tyre."""
    def fn(p: Paint, cx: float, cy: float, r: float) -> None:
        d = np.hypot(p.x - cx, p.y - cy)
        p.lift(step(np.abs(d - r * .86), r * .1, 0) * .05)
        p.lift(-step(np.abs(d - r * .68), .9, .3) * .12)
        rim = step(d, r * .66, r * .66 - .5)
        p.lay(tone(colour), rim, .5)
        p.lift(-step(np.abs(d - r * .52), .8, .2) * .14)
        p.lift(rim * step(p.x + p.y - cx - cy, r * .5, -r * .5) * .07 - rim * .02)
        for k in range(holes):
            a = 2 * math.pi * (k + .3) / holes
            p.lay('#1d1f1f', p.disc(cx + math.cos(a) * r * .42, cy + math.sin(a) * r * .42, max(.62, r * .075), .4) * .95)
        p.lay(tone(cap), p.disc(cx, cy, r * .24, .5), .6)
        p.lift(-step(np.abs(d - r * .25), .7, .2) * .12)
        n = p.cloud(6, 'hub', octaves=4)                                # rust in from the rim and out from the holes, a brown film over the rest
        f = n * .8 + step(np.abs(d - r * .6), r * .22, 0) * .3 + step(np.abs(d - r * .42), r * .16, 0) * .12
        p.lay('#8a6748', rim * (.12 + .5 * step(f, .75 - old * .5, 1.05 - old * .5)) * .75)
        p.lay(RUST, rim * step(f, 1.08 - old * .5, 1.3 - old * .5) * .8, .2 + n * .35)
        p.lay(DUST, step(p.y, cy + r * .2, cy + r) * .3, .3)
    return fn


# --- What cars have in common ----------------------------------------------------------------------------------------


def arch(z: float, r: float = 5.9, y: float = 4.4) -> list:
    """The opening over a wheel, down to the ground; the first thirteen corners are its edge."""
    return [(z + math.cos(a) * r, y + math.sin(a) * r) for a in np.linspace(math.pi, 0, 13)] + [(z + r, -3), (z - r, -3)]


def arches(p: Skin, zs, r: float = 5.9, y: float = 4.4) -> None:
    """Cuts them, with a rolled edge."""
    for z in zs:
        q = arch(z, r, y)
        p.lift(step(p.far(q[:13]), .55, .2) * .06)
        p.hole(q, 0)


def axles(s: Wreck, W: float, zs, hub, r: float = 4.5, wide: float = 4.5, sunk: dict | None = None, reach: float = 6.2, top: float = 10.6, inset: float = .5, n: int = 12) -> None:
    """Wheels in their wells, a pair at each z; {@code sunk}: how flat one is, by (side, z)."""
    for z in zs:
        for x, way in ((0, -1), (W, 1)):
            s.well(x - way * (wide + inset + 1), x, z - reach, z + reach, 3.0, top)
            if Coat.on and Coat.on.stripped: continue
            s.wheel(x - way * (wide + inset), x - way * inset, z, r, hub, (sunk or {}).get((way, z), 0), n)


def _arch_rust(p: Skin, zs, r: float = 5.9, y: float = 4.4) -> np.ndarray:
    """Where arches rust: at their feet, where the mud lies, most of all behind the wheel; here and there on the way round."""
    w = np.zeros((p.H, p.W))
    g = p.rng('arch', *zs)
    for z in zs:
        q = arch(z, r, y)[:13]
        w = np.maximum(w, p.near(q, 2.2) * .5)
        w = np.maximum(w, np.maximum(p.near(q[9:], 4.4) * (.8 + .2 * g.random()), p.near(q[:3], 3.2) * (.55 + .4 * g.random())))
        i = 3 + int(g.integers(5))
        w = np.maximum(w, p.near(q[i:i + 2], 2.8) * .72)
    return w


def crown(p: Skin, x0: float, z0: float, x1: float, z1: float, ribs_: int = 3, key: str = 'roof', much: float = .5) -> None:
    """What a car's roof is like after years: pressed ribs, rust along the gutters, dirt where water stood."""
    for i in range(ribs_):
        x = x0 + (x1 - x0) * (i + 1) / (ribs_ + 1)
        p.emboss(p.box(*p.R(x - .7, z0 + 3, x + .7, z1 - 3), .4), .05, .06)
    w = np.maximum(p.near([(x0, z0), (x1, z0)], 2.4) * .9, p.near([(x0, z0), (x0, z1), (x1, z1), (x1, z0)], 1.7) * .75)
    r = p.rng('crown', key)
    for i in range(int((z1 - z0) / 14) + 1):
        x, z = x0 + (x1 - x0) * r.random(), z0 + (z1 - z0) * r.random()
        w = np.maximum(w, p.near([(x, z), (x + r.normal(0, 3), z + r.normal(0, 4))], 3.4) * .7)
    rust(p, w, key, much)
    grow(p, p.near([((x0 + x1) / 2, (z0 + z1) / 2)], (z1 - z0) * .5) * .5, DUST, key + 'd', .35)


def splash(p: Skin, high: float = 8, low: float = 3.4, much: float = .6) -> None:
    """Road dirt up from the sill."""
    p.lay(GRIME, step(p.y, p.Y(high), p.Y(low)) * (.3 + .5 * p.cloud(7, 'mud', octaves=3)) * much, .75)


def bench(s: Wreck, x0: float, x1: float, y: float, z: float, colour: str, high: float = 9) -> None:
    s.box((x0, y - 3, z - 6), (x1, y, z), f'vinyl:{colour}', only=('up', 'north'))
    s.box((x0, y - .5, z - .4), (x1, y + high, z + 1.8), f'vinyl:{colour}', only=('up', 'north', 'south'), on={'north': lambda p: seam(p, p.w / 2, 0, p.w / 2, p.h, 1, .1)})


def cab_inside(s: Wreck, W: float, z: float, y: float, dash: float, top: float, deep: float = 5, wheel_y: float | None = None, colour: str = '#5a5f58', wide: float = 7.4) -> None:
    """Dashboard, steering wheel (Japan: on the right) and two seats: the board from z on, its top at {@code dash}, the seats' at y."""
    s.box((1.4, y - 1, z + .8), (W - 1.4, dash, z + deep), 'plastic:dark', only=('up', 'south'), on={'south': lambda p: (
        panel(p, p.w * .56, 1, p.w * .84, 5, 'black', -.1), vent(p, p.w * .42, 1, p.w * .54, 5, 1.6), panel(p, p.w * .08, 5, p.w * .38, 11, None, -.1))})
    s.steering(W * .725, (wheel_y or dash - 1.2), z + deep + .8, 2.7, 24)
    for x in (W * .275, W * .725):
        s.seat(x, z + 11.5, y, wide, colour, high=8.6)


# --- Kei cars --------------------------------------------------------------------------------------------------------


@makes('kei_car')
def kei_car(k):
    """A tall kei wagon: a stub of a bonnet, an upright cabin, the wheels out at the corners; 3.4 blocks long, 1.5 wide, 1.7 high, in the
    middle of its 2 x 2 x 4; nose to the north."""
    _coats(k, 'kei_car', (24, 28, 54), _kei, (4, 0, 5), [(4, 0, 5, 28, 16, 60), (5, 16, 19, 27, 27, 58)])


def _kei(s):
    W, L = 24, 54
    colour = Coat.on.colour
    # The bodywork from the side: nose, the bonnet's lip, the bonnet, and the tail.
    path = [(1.9, 4), (1.4, 11.8), (3.0, 14.2), (10.6, 16.4)]
    tail = [(52.9, 16.4), (52.5, 12.6), (52.5, 4)]
    front_w, rear_w, quarter = [(16.2, 17.3), (21.4, 24.7), (29.2, 24.7), (29.2, 17.3)], [(31.0, 17.3), (31.0, 24.7), (40.8, 24.7), (41.2, 17.3)], [(43.0, 17.3), (42.7, 24.7), (48.6, 24.7), (49.8, 17.3)]
    A, B = 9.6, 45.2

    def side(p):
        left = p.view == 'left'
        X, y = p.X, p.Y
        coat(p, colour)
        # pressed sides: a shoulder under the glass, a hollow, a crease low down along the doors
        p.lift(step(p.y, y(16.8), y(15.4)) * step(p.y, y(13.4), y(14.8)) * .06 - step(p.y, y(12.6), y(11.6)) * step(p.y, y(8.6), y(10.4)) * .05)
        p.lift(p.box(X(15), y(8.7), X(39), y(8.1), .4) * .07 - p.box(X(15), y(8.0), X(39), y(7.0), .8) * .05)
        for q in ([(14.4, 17), (13.9, 13.2), (14.6, 9.4), (15.6, 5.6), (16.6, 4.9), (30.1, 4.9), (30.1, 17)], [(30.1, 17), (30.1, 4.9), (36.6, 4.9), (38.4, 9.4), (41.4, 12.2), (42.1, 17)]):
            p.line(q)
        p.line([(15.0, 17), (20.9, 25.3), (41.9, 25.3), (42.1, 17)], .7, .1)
        p.lay('#2c3030', p.area([(13.6, 17.0), (15.9, 17.0), (17.9, 19.8), (17.2, 19.8)], .2) * .9)     # the corner piece the mirror sits on
        p.line([(1, 8.2), (3.8, 8.2)], .8, .16)
        for z in (28.2, 40.2):
            _handle(p, z, 14.2, colour)
        p.lay('#a4623a', p.box(*p.R(12.0, 12.6, 13.3, 11.7), .3) * .9)
        if left:
            p.line([(46.8, 14.4), (49.8, 14.4), (49.8, 11.4), (46.8, 11.4)], .7, .14, True)
            dent(p, X(34), y(9.4), 8, .1)
        else:
            dent(p, X(23), y(10.4), 9, .1)
        # rust: the feet of the arches, the sills, a door's corner, what comes down from the glass
        w = _arch_rust(p, (A, B))
        w = np.maximum(w, p.near([(16, 4.4), (38, 4.4)], 3.0) * .95)
        w = np.maximum(w, p.near([(30.1, 9), (30.1, 5)], 1.8) * .8)
        w = np.maximum(w, p.near([(14, 16.8), (50, 16.8)], 1.2) * .68)
        w = np.maximum(w, p.near([(20, 25.6), (51, 25.6)], 1.5) * .7)
        rust(p, w, 'left' if left else 'right', .5)
        wash(p, ((31.4, 15.8, 3.2), (43.0, 16.4, 3.0), (17, 7.2, 4.2), (50.4, 9.6, 3.4)) if left else ((29.6, 16, 3.4), (21, 16.6, 2.6), (39, 8, 4), (4.4, 12.6, 3), (48, 15.6, 3)), 'wash' + p.view, .6)
        weep(p, [X(v) for v in (18.5, 24, 28.6, 33.5, 40.4, 45)], y(17.1), (5, 17), (.8, 2.2), strength=.36)
        splash(p)
        if left:
            ivy(p, (50, 3), (44, 26), 'a', 5, 4.5)
            grow(p, p.near([(46, 3.5), (52, 3.5)], 5) * .8)
        else:
            ivy(p, (17.6, 3), (21.5, 14.6), 'c', 3, 2.4, 1.2)
        arches(p, (A, B))
        window(p, front_w, gone=left)
        window(p, rear_w)
        window(p, quarter)

    def front(p):
        coat(p, colour)
        X, Y = p.X, p.Y
        p.lift(p.box(0, Y(14.6), p.w, Y(13.4), .8) * .05)
        rust(p, np.maximum(p.near([(2, 8.2), (22, 8.2)], 2.0) * .8, p.near([(1, 14.2), (23, 14.2)], 1.4) * .8), 'f', .5)
        # the opening between the lamps, its bars and badge
        p.lay('#1b1f20', p.area([(6.9, 12.8), (17.1, 12.8), (16.3, 10.0), (7.7, 10.0)], .6))
        for y in (12.25, 11.4, 10.55):
            p.lay(tone('silver'), p.box(*p.R(7.4, y + .2, 16.6, y - .12), .2) * .75, .4)
        p.lay(tone('silver'), p.disc(X(12), Y(11.4), 2.3) * .95, .7)
        p.lift(-step(np.abs(np.hypot(p.x - X(12), p.y - Y(11.4)) - 1.3), .7, .2) * .2)
        p.line([(6.6, 13.5), (17.4, 13.5)], .9, .15)
        for a, b in ((.5, 6.5), (23.5, 17.5)):                          # big ones, that lean back into the wings
            t = .7 if b < 12 else -.7
            lamp = [(a, 13.9), (b - t * .6, 13.3), (b + t, 9.6), (a, 9.0)]
            _lamp(p, lamp, (a + b) / 2 + t * .5, 11.4, broken=b > 12, r=1.75)
            p.lay('#b77b46', p.area([(a, 13.8), (a + t * 1.6, 13.7), (a + t * 1.6, 9.2), (a, 9.1)], .3) * (.62 if b < 12 else .3))
        wash(p, ((8, 13.8, 2.6), (15.6, 9.4, 2.6)), 'fw', .55)
        weep(p, [X(v) for v in (3, 8.5, 15, 20)], Y(9.4), (3, 9), strength=.4)
        ivy(p, (22, 2), (20.5, 15), 'f', 3, 2)
        window(p, screen_f, seal=1.4)

    def back(p):
        coat(p, colour, 'b')
        X, Y = p.X, p.Y
        p.line([(3.0, 25.8), (2.7, 17), (2.6, 7.6), (21.4, 7.6), (21.3, 17), (21.0, 25.8)], .9, .18)
        p.lift(p.box(*p.R(3, 15.8, 21, 15.0), .4) * .05 - p.box(*p.R(3, 14.2, 21, 13.6), .3) * .05)
        for a, b in ((.2, 2.4), (23.8, 21.6)):
            _tail_lamp(p, a, b, 9.4, 17.4)
        panel(p, *p.R(9.2, 12.6, 14.8, 11.6), 'dark', -.1, t=.4)
        p.lay(tone('silver'), p.box(*p.R(9.8, 14.6, 14.2, 14.0), .2) * .6, .4)
        rust(p, np.maximum(np.maximum(p.near([(2, 7.6), (22, 7.6)], 3.0), p.near([(6, 17), (18, 17)], 1.6) * .85), p.near([(3, 25.6), (21, 25.6)], 1.4) * .7), 'b', .55)
        wash(p, ((7, 15.4, 3.6), (17.5, 9.4, 3.8), (12, 11.2, 2.6)), 'bw', .55)
        weep(p, [X(v) for v in (6, 9, 14, 18.5)], Y(16.9), (6, 16), (1, 2.4), strength=.42)
        grow(p, p.near([(2, 4), (12, 4)], 4) * .6)
        window(p, screen_b, seal=1.2)

    def top(p):
        coat(p, colour, 't', 1)
        X, Y = p.X, p.Y
        p.line([(2.2, 3.4), (3.0, 10.6)], .8, .15)
        p.line([(21.8, 3.4), (21.0, 10.6)], .8, .15)
        for x in (7, 17):
            p.lift(step(np.abs(p.x - X(x)), 1.6, 0) * p.box(*p.R(0, 3, 24, 11), .5) * .035)
        p.lay('#2b2f2f', p.box(*p.R(2, 10.2, 22, 13), .3) * .9)
        crown(p, 2.4, 18.6, 21.6, 51.6)
        rust(p, np.maximum(p.near([(10, 3.6), (12.4, 4.6)], 2.8) * .8, p.near([(1, 10.8), (23, 10.8)], 1.5) * .6), 't', .5)
        wash(p, ((5, 20.4, 5), (18.4, 24, 4.4), (12, 47, 5), (11.4, 3.8, 4.4)), 'tw', .5)
        grow(p, np.maximum(p.near([(4, 49), (3, 34)], 7) * .8, p.near([(4, 11), (20, 11)], 1.5)), key='m')
        ivy(p, (2, 47), (12, 33), 't', 5, 4, 1.9)
        ivy(p, (20.5, 1), (19.4, 9), 't3', 3, 2)

    screen_f = [(3.2, 17.5), (4.3, 24.8), (19.7, 24.8), (20.8, 17.5)]
    screen_b = [(3.6, 17.7), (4.2, 24.2), (19.8, 24.2), (20.4, 17.7)]
    for v, fn in (('left', side), ('right', side), ('front', front), ('back', back), ('top', top)):
        s.skin(v, fn)
    # bodywork
    for x, way in ((0, -1), (W, 1)):
        s.face([(x, y, z) for z, y in path + tail], 'left' if way < 0 else 'right', (way, 0, 0))
    s.ring(path, (1.6, 1.3, .7), 0, W, 2.6, ('front', 'front', 'top'))
    s.ring(tail, (1.2, 1.3), 0, W, 2.0, ('back', 'back'))
    cab = s.cabin((0, 10.6, W, 54), (1.5, 18.3, W - 1.5, 52.2), 16.4, 25.7, (1.9, 1.9), (2.0, 1.4))
    s.roof(cab, 1.3, 2.8)
    # glass
    pane3(cab, 'left', front_w, 'broken', 5)
    pane3(cab, 'left', rear_w, 'whole', 2, behind=((.1, .3, .46, 1),))
    pane3(cab, 'left', quarter, 'whole', 3)
    pane3(cab, 'right', front_w, 'whole', 4, behind=((.42, .34, .82, 1), (.5, .06, .76, .34)))
    pane3(cab, 'right', rear_w, 'crazed', 7)
    pane3(cab, 'right', quarter, 'whole', 9)
    pane3(cab, 'front', screen_f, 'whole', 8, behind=(*SEATS, (.41, .06, .59, .17)))
    pane3(cab, 'back', screen_b, 'whole', 10, behind=((.06, .56, .94, 1), (.16, .3, .36, .6), (.64, .3, .84, .6)))
    _wipers(s, cab, ((6, 11.6), (12.4, 18)), 17.5)
    a, b, c = (np.array(cab.lift('back', x, y, .14)) for x, y in ((12.4, 17.9), (18.4, 19.4), (18.4, 19.9)))
    s.face([a, a + (c - b), c, b], lambda p: None, (0, 0, 1), 'plastic:black')
    _bumper(s, W, -1.0, 3.2, 3.4, 8.4, 2.8, 'front', colour, plate=Coat.on.plate)
    _bumper(s, W, L + .6, L - 3.4, 3.4, 7.8, 2.4, 'back', colour, plate=Coat.on.plate)
    # inside
    s.body((1.5, 3.2, 3), (W - 1.5, 6, L - 2)); s.body((2, 6, 3), (W - 2, 13, 11)); s.body((2, 6, 49), (W - 2, 13, L - 3))
    _floor(s, W, 11, 52, 6.4, 16.6, under=L - 2)
    cab_inside(s, W, 11, 8.8, 16.6, 25, deep=5.8)
    bench(s, 2, W - 2, 9.6, 46, '#5a5f58')
    s.lined(cab)
    axles(s, W, (A, B), steel_hub('silver', 8, 'silver', .5), sunk={(-1, A): 1.3, (1, B): 1.0})
    s.mirror(.4, 17.2, 15.4, -1, 2.6, 2.4); s.mirror(W - .4, 17.2, 15.4, 1, 2.6, 2.4)
    s.tube([(20.6, 26.4, 20.6), (21.4, 28, 22.6), (22.6, 29.0, 31)], .16, 'iron', sides=3, ends=False)
    # what has grown round it: thick by the back wheel, a little at the nose
    s.silt(-1.6, 45, 11, 17); s.silt(W + .4, 9, 10, 14, .2)
    for x, z, h, w, t in ((-1.6, 50.8, 10, 9, 60), (-2.8, 43.2, 7, 8, 110), (-1.0, 37.4, 5.5, 7, 80), (W + 1.2, 15.4, 7, 7, 100), (W + 1.8, 4.6, 5, 7, 50), (19.4, L + 1.5, 6, 8, 5)):
        s.tuft(x, z, h, w, t)
    s.verge((.6, 16), (.4, 38), 3.6); s.verge((W - .6, 17), (W - .4, 39), 3); s.verge((3, -1.3), (20, -1.2), 2.6)


SEATS = ((.14, .42, .38, 1), (.18, .18, .34, .42), (.62, .42, .86, 1), (.66, .18, .82, .42))


@makes('kei_van')
def kei_van(k):
    """A kei delivery van with a stub nose, its sliding door left open; 3.4 long, 1.5 wide, 1.9 high in 2 x 2 x 4."""
    _coats(k, 'kei_van', (24, 31, 54), _van, (4, 0, 5), [(4, 0, 5, 28, 17, 60), (5, 17, 13, 27, 31, 59)])


def _van(s):
    W, L = 24, 54
    colour = Coat.on.colour
    path = [(1.6, 4), (1.2, 12), (3.0, 14.6), (7.4, 17)]
    tail = [(52.8, 17), (52.6, 13), (52.6, 4)]
    A, B = 10.4, 43
    front_w = [(12.0, 18), (17.0, 27.4), (22.6, 27.4), (22.6, 18)]
    slide_w, slide_r = [(25.2, 18), (25.2, 27.2), (35.2, 27.2), (35.2, 18)], [(38.2, 18), (38.2, 27.2), (49.4, 27.2), (50, 18)]
    door_low = [(23.8, 17), (23.8, 4.9), (36.4, 4.9), (36.4, 17)]
    door_high = [(23.8, 17), (23.8, 28.2), (36.4, 28.2), (36.4, 17)]
    screen_f = [(3.2, 18.2), (4.4, 27.6), (19.6, 27.6), (20.8, 18.2)]
    screen_b = [(3.6, 18.4), (4.2, 26.8), (19.8, 26.8), (20.4, 18.4)]
    doors = {}

    def side(p):
        left = p.view == 'left'
        coat(p, colour, 'v')
        y = p.Y
        p.lift(step(p.y, y(17), y(15.6)) * step(p.y, y(14), y(15.2)) * .05 - step(p.y, y(11), y(10.2)) * step(p.y, y(7), y(9.4)) * .05)
        p.lift(p.box(p.X(3), y(11.2), p.X(51), y(10.6), .3) * .06)
        p.line([(11.0, 17), (10.4, 13.5), (15.6, 9), (16.2, 4.9), (23.4, 4.9), (23.4, 28), (16.6, 28), (11.2, 17.6)])
        if left:
            p.line(door_low + door_high[1:3][::-1], .9, .18, True)
        p.line([(24, 11.9), (51, 11.9)], 1.4, .13)                      # the sliding door's rail
        for z in (21.2,) + (() if left else (26.4,)):
            _handle(p, z, 13.4, colour)
        if not left:
            p.line(door_low + door_high[1:3][::-1], .9, .18, True)
            p.line([(39, 9.6), (42, 9.6), (42, 6.6), (39, 6.6)], .7, .14, True)
        p.lay('#a4623a', p.box(*p.R(8.6, 13.2, 10, 12.4), .3) * .9)
        # a shop's name on its side, gone pale
        words(p, '山川', p.X(30.1), y(10.9), 11, '#3f5a70', not left, worn=.26, strength=.85, gap=.6)
        w = _arch_rust(p, (A, B))
        w = np.maximum(w, p.near([(16, 4.4), (38, 4.4)], 3.2))
        w = np.maximum(w, p.near([(12, 17.2), (52, 17.2)], 1.3) * .7)
        w = np.maximum(w, p.near([(18, 28.6), (51, 28.6)], 2) * .85)
        w = np.maximum(w, p.near([(24, 11.9), (51, 11.9)], 1) * .6)
        rust(p, w, 'left' if left else 'right', .5)
        weep(p, [p.X(v) for v in (14, 25, 29.5, 37, 41, 48)], y(17.6), (6, 20), (.8, 2.4), strength=.45)
        weep(p, [p.X(v) for v in (27, 34, 45)], y(11.7), (4, 11), (.8, 1.8), strength=.5)
        splash(p, 8.5)
        if not left:
            ivy(p, (37.4, 3), (37.0, 20), 'r', 5, 2.4)
            ivy(p, (51, 3), (50, 15), 'r2', 3, 2)
        arches(p, (A, B))
        window(p, front_w, gone=False)
        if left:
            window(p, slide_w)
            window(p, slide_r)
            doors['left'] = doorway(p, [(24, 5.1), (24, 28), (36.2, 28), (36.2, 5.1)], .8)
        else:
            window(p, slide_w, gone=True)
            window(p, slide_r)

    def front(p):
        coat(p, colour, 'vf')
        X, Y = p.X, p.Y
        p.lift(p.box(0, Y(15), p.w, Y(13.8), .8) * .05)
        rust(p, np.maximum(p.near([(2, 8), (22, 8)], 2.4) * .9, p.near([(1, 14.8), (23, 14.8)], 1.6) * .75), 'f', .5)
        p.lay('#26292a', p.area([(6.8, 11.6), (17.2, 11.6), (17.2, 9.4), (6.8, 9.4)], .6))
        p.lift(p.box(*p.R(7.2, 11.4, 16.8, 9.6), .2) * p.every(1.8, .7, 'y', Y(11.2)) * .13)
        p.lay(tone('silver'), p.box(*p.R(10.6, 13.6, 13.4, 12.8), .4) * .85, .5)
        for a, b in ((.4, 6.2), (23.6, 17.8)):
            lamp = [(a, 12.4), (b, 12.2), (b, 9.2), (a, 8.8)]
            _lamp(p, lamp, (a + b) / 2, 10.7, r=1.5)
            p.lay('#b77b46', p.area([(a, 12.4), (a + (1.5 if a < 12 else -1.5), 12.4), (a + (1.5 if a < 12 else -1.5), 8.9), (a, 8.8)], .3) * .75)
        weep(p, [X(v) for v in (4, 7.5, 12, 19)], Y(9), (3, 9), strength=.5)
        dent(p, X(17), Y(13.5), 7, .1)
        window(p, screen_f, gone=True, seal=1.4)

    def back(p):
        coat(p, colour, 'vb')
        X, Y = p.X, p.Y
        p.line([(3, 28), (2.6, 17.4), (2.6, 7.2), (21.4, 7.2), (21.4, 17.4), (21, 28)], .9, .18)
        p.lift(-p.box(*p.R(3, 12.4, 21, 11.8), .3) * .06)
        for a, b in ((.2, 2.4), (23.8, 21.6)):
            _tail_lamp(p, a, b, 8.6, 15.2)
        panel(p, *p.R(9, 11.4, 15, 10.4), 'dark', -.1, t=.4)
        rust(p, np.maximum(np.maximum(p.near([(2, 7), (22, 7)], 3.4), p.near([(4, 17.6), (20, 17.6)], 1.8) * .9), p.near([(3, 28), (21, 28)], 1.6) * .8), 'b', .55)
        weep(p, [X(v) for v in (5, 8, 12, 17, 19)], Y(17.6), (8, 20), (1, 2.6), strength=.5)
        ivy(p, (21, 2), (17, 13), 'b', 3, 3)
        window(p, screen_b, seal=1.2)

    def top(p):
        coat(p, colour, 'vt', 1)
        X, Y = p.X, p.Y
        p.line([(2.4, 3.6), (3, 7)], .8, .15)
        p.line([(21.6, 3.6), (21, 7)], .8, .15)
        crown(p, 2.4, 16.4, 21.6, 52, 4, much=.55)
        grow(p, p.near([(20, 50), (18, 34)], 8) * .85, key='m')
        ivy(p, (22, 34), (10, 44), 't', 4, 4, 1.9)

    for v, fn in (('left', side), ('right', side), ('front', front), ('back', back), ('top', top)):
        s.skin(v, fn)
    for x, way in ((0, -1), (W, 1)):
        s.face([(x, y, z) for z, y in path + tail], 'left' if way < 0 else 'right', (way, 0, 0))
    s.ring(path, (1.4, 1.2, .6), 0, W, 2.4, ('front', 'front', 'top'))
    s.ring(tail, (1.2, 1.2), 0, W, 1.8, ('back', 'back'))
    cab = s.cabin((0, 7.4, W, 54), (1.7, 14.8, W - 1.7, 52.6), 17, 28.8, (1.8, 1.8), (1.8, 1.2))
    s.roof(cab, 1.2, 2.4)
    pane3(cab, 'left', front_w, 'whole', 2, behind=((.35, .25, .8, 1),))
    pane3(cab, 'left', slide_r, 'crazed', 11)
    pane3(cab, 'right', front_w, 'whole', 4, behind=((.35, .25, .8, 1),))
    pane3(cab, 'right', slide_w, 'broken', 7)
    pane3(cab, 'right', slide_r, 'whole', 5)
    pane3(cab, 'front', screen_f, 'broken', 12)
    pane3(cab, 'back', screen_b, 'whole', 9)
    _wipers(s, cab, ((6, 11.6), (12.4, 18)), 18.2)
    _bumper(s, W, -.8, 3.2, 3.6, 8.4, 2.6, 'front', '#77796f', plate=Coat.on.plate)
    _bumper(s, W, L + .4, L - 2.6, 3.6, 7.0, 2.2, 'back', '#77796f', plate=Coat.on.plate)
    # the sliding door, back on its rail
    with s.turned(move=(-1.6, 0, 11.4)):
        s.door(doors['left'], 'left', [(23.9, 17), (23.9, 5), (36.3, 5), (36.3, 17)], 0, cab, [(23.9, 17), (23.9, 28.1), (36.3, 28.1), (36.3, 17)], glass=slide_w, state='whole', seed=3)
    low, high = [(24, 17), (24, 5.1), (36.2, 5.1), (36.2, 17)], [(24, 17), (24, 28), (36.2, 28), (36.2, 17)]
    s.rim([(0, y, z) for z, y in low], [(.9, y, z) for z, y in low], '#8a887b', skip=(1, 3))
    s.rim([cab.lift('left', *q) for q in high], [cab.lift('left', *q, by=-1) for q in high], '#5b5d56', skip=(3,))
    # inside: seats, and what is left of the load
    s.body((1.5, 3.2, 3), (W - 1.5, 6, L - 2)); s.body((2, 6, 3), (W - 2, 13, 9))
    _floor(s, W, 8, 53, 7.2, 17.2, step_=True, under=L - 2)
    cab_inside(s, W, 8, 10.5, 17.4, 25, deep=5)
    s.quad([(1.6, 17.1, 52.4), (1.6, 7.2, 52.4), (W - 1.6, 7.2, 52.4), (W - 1.6, 17.1, 52.4)][::-1], 'plastic:dark', name='tail within')
    s.box((1.2, 6, 23.6), (W - 1.2, 17, 24.2), 'plastic:dark', only=('north', 'south', 'up'))
    s.box((3, 7.2, 27), (12.4, 14.4, 35), 'card', loose=True, skip=('down',), on={'side': damp, 'up': lambda p: (damp(p), seam(p, 0, p.h / 2, p.w, p.h / 2), patch(p, 0, p.h / 2 - 1.6, p.w, p.h / 2 + 1.6, 'sand', .1, .5))})
    s.box((13.4, 7.2, 30), (21.6, 13, 38), 'plastic:blue', loose=True, skip=('down',), on=lambda p: (vent(p, 2, 3, p.w - 2, p.h - 3, 3.2), frame(p, .8, .8, p.w - .8, p.h - .8)))
    with s.turned(('y', 14, (8, 0, 44))):
        s.box((3.6, 7.2, 39.6), (12.6, 12.4, 48), 'card', loose=True, skip=('down',), on={'side': damp, 'up': lambda p: panel(p, 1.5, 1.5, p.w - 1.5, p.h - 1.5, 'dark', -.15)})
    s.lined(cab)
    axles(s, W, (A, B), steel_hub('#8d918c', 6, '#6c706d', .6), 4.4, 4.4, {(1, A): 1.3, (-1, B): .9}, top=11)
    s.mirror(.6, 17.6, 12.2, -1); s.mirror(W - .6, 17.6, 12.2, 1)
    s.silt(W + .8, 39, 11, 20); s.silt(-.8, 14, 10, 14, .3)
    for x, z, h, w, t in ((-1.6, 16.6, 7, 8, 100), (-1.2, 4.6, 5, 7, 60), (-1.0, 49.0, 6, 8, 60), (W + 1.6, 36.6, 9, 9, 80), (W + 1.2, 48.6, 11, 9, 50), (W + 2.4, 33, 6, 7, 110), (W + 1.4, 4.6, 5, 7, 60), (5, L + 1.6, 6, 8, 5)):
        s.tuft(x, z, h, w, t)
    s.verge((W - .3, 16.6), (W - .3, 33), 3.6); s.verge((2, -1.2), (18, -1.1), 2.8); s.verge((-.2, 39), (-.2, 19), 2.6)


@makes('kei_truck')
def kei_truck(k):
    """A farm's kei truck: flat nose, open bed with its tail board down; 3.4 long, 1.5 wide, 1.75 high in 2 x 2 x 4."""
    _coats(k, 'kei_truck', (24, 28, 54), _keitora, (4, 0, 5), [(4, 0, 5, 28, 28, 27), (4, 0, 27, 28, 11, 59), (4, 11, 27, 5, 16, 59), (27, 11, 27, 28, 16, 59)])


def _keitora(s):
    W, L = 24, 54
    colour, bed = Coat.on.colour, Coat.on.colour
    path = [(1.4, 4.4), (1.0, 12), (2.0, 14.6), (4.0, 15.8)]
    tail = [(22, 15.8), (22, 4.4)]
    A, B = 9.6, 43.6
    door_w = [(8.0, 16.8), (11.2, 25), (19.4, 25), (19.4, 16.8)]
    screen_f = [(2.8, 17), (4.0, 25.2), (20, 25.2), (21.2, 17)]
    screen_b = [(4.4, 17.4), (4.8, 24.4), (19.2, 24.4), (19.6, 17.4)]

    def side(p):
        left = p.view == 'left'
        coat(p, colour, 't')
        y = p.Y
        p.lift(step(p.y, y(16), y(14.8)) * step(p.y, y(13), y(14.2)) * .05 - step(p.y, y(10.6), y(9.8)) * step(p.y, y(6), y(8.8)) * .05)
        p.lift(p.box(0, y(10.8), p.X(22), y(10.2), .3) * .06)
        p.line([(7.0, 16), (6.2, 13.4), (6.6, 12.4), (14.6, 9), (15.6, 5.2), (20.4, 5.2), (20.4, 26), (10.6, 26), (7.2, 16.6)])
        _handle(p, 18.8, 13.6, colour)
        p.lay('#a4623a', p.box(*p.R(4, 13.2, 5.4, 12.2), .3) * .9)
        words(p, '日ノ出', p.X(11.8), y(14.6), 8.4, '#3d5148', not left, worn=.12, strength=.85, gap=.3)
        w = np.maximum(_arch_rust(p, (A,), 5.7), p.near([(15, 4.6), (22, 4.6)], 3.6))
        w = np.maximum(w, p.near([(4, 16), (21, 16)], 1.3) * .7)
        w = np.maximum(w, p.near([(12, 26.4), (21, 26.4)], 1.8) * .85)
        w = np.maximum(w, p.near([(22, 5), (22, 24)], 1.6) * .75)
        rust(p, w, 'left' if left else 'right', .55)
        weep(p, [p.X(v) for v in (8.5, 12, 16, 19, 21)], y(16.3), (6, 18), (.8, 2.4), strength=.5)
        splash(p, 8.5)
        if left:
            dent(p, p.X(13), y(8), 8, .1)
        else:
            ivy(p, (17, 3), (19, 17), 'r', 4, 2.4)
        arches(p, (A,), 5.7)
        window(p, door_w, gone=not left)

    def front(p):
        coat(p, colour, 'tf')
        X, Y = p.X, p.Y
        p.lift(p.box(0, Y(15.4), p.w, Y(14.4), .8) * .04)
        rust(p, np.maximum(p.near([(2, 8.6), (22, 8.6)], 2.4) * .95, p.near([(2, 15.4), (22, 15.4)], 1.8) * .8), 'f', .55)
        p.lay('#24282a', p.area([(6.6, 12.8), (17.4, 12.8), (17.4, 10.2), (6.6, 10.2)], .5))
        p.lift(p.box(*p.R(7, 12.6, 17, 10.4), .2) * p.every(1.6, .6, 'y', Y(12.3)) * .12)
        p.lay(tone('silver'), p.box(*p.R(10.6, 11.9, 13.4, 11.0), .2), .6)            # the maker's oval, kept from looking like a cross
        for a, b in ((.4, 6.0), (23.6, 18.0)):
            lamp = [(a, 13.2), (b, 13.2), (b, 9.8), (a, 9.8)]
            _lamp(p, lamp, (a + b) / 2, 11.5, broken=b < 12, r=1.55)
            p.lay('#b77b46', p.area([(a, 13.2), (a + (1.3 if a < 12 else -1.3), 13.2), (a + (1.3 if a < 12 else -1.3), 9.8), (a, 9.8)], .3) * .7)
        weep(p, [X(v) for v in (5, 9, 14, 19.5)], Y(9.6), (3, 9), strength=.5)
        weep(p, [X(v) for v in (7, 15.5)], Y(15.8), (4, 9), strength=.45)
        window(p, screen_f, seal=1.4)

    def back(p):
        coat(p, colour, 'tb')
        X, Y = p.X, p.Y
        ribs(p, 9, 2.4, 'x', p.R(1, 15.6, 23, 5), .06)
        rust(p, np.maximum(p.near([(1, 11), (23, 11)], 4), p.near([(1, 26), (23, 26)], 1.8) * .8), 'b', .55)
        weep(p, [X(v) for v in (5, 11, 16)], Y(17), (6, 16), (1, 2.4), strength=.5)
        window(p, screen_b, gone=True, seal=1.2)

    def top(p):
        coat(p, colour, 'tt', 1)
        crown(p, 2.4, 10.4, 21.6, 21.4, 2, much=.55)
        grow(p, p.near([(3, 20), (12, 21)], 6) * .8, key='m')

    for v, fn in (('left', side), ('right', side), ('front', front), ('back', back), ('top', top)):
        s.skin(v, fn)
    for x, way in ((0, -1), (W, 1)):
        s.face([(x, y, z) for z, y in path + tail], 'left' if way < 0 else 'right', (way, 0, 0))
    s.ring(path, (1.2, 1.0, .5), 0, W, 2.2, ('front', 'front', 'top'))
    s.face([(0, 4.4, 22), (0, 15.8, 22), (W, 15.8, 22), (W, 4.4, 22)], 'back', (0, 0, 1))
    cab = s.cabin((0, 4, W, 22), (1.6, 10.0, W - 1.6, 21.6), 15.8, 26.4, (1.6, 1.6), (0, 0))
    s.roof(cab, 1.2, 2.2)
    pane3(cab, 'left', door_w, 'whole', 2, behind=((.45, .2, .9, 1),))
    pane3(cab, 'right', door_w, 'broken', 4)
    pane3(cab, 'front', screen_f, 'crazed', 6, behind=SEATS)
    pane3(cab, 'back', screen_b, 'gone')
    _wipers(s, cab, ((6, 11.6), (12.4, 18)), 17)
    _bumper(s, W, -.8, 3.4, 4.0, 8.8, 2.2, 'front', '#4c514f', plate=Coat.on.plate)
    s.body((1.5, 4, 3), (W - 1.5, 7, 21)); s.body((2, 7, 3), (W - 2, 12, 5))
    _floor(s, W, 4.4, 21.8, 7.4, 16.2, under=21.6)
    cab_inside(s, W, 3.4, 10.6, 16.0, 23, deep=4.4)
    s.face([(1.2, 6, 21.2), (1.2, 26, 21.2), (W - 1.2, 26, 21.2), (W - 1.2, 6, 21.2)], s.lining('back'), (0, 0, -1), 'plastic:dark')
    s.lined(cab)
    s.mirror(.4, 16.6, 7.6, -1, 2.8, 2.6); s.mirror(W - .4, 16.6, 7.6, 1, 2.8, 2.6)

    # -- the bed ------------------------------------------------------------------------------------------------------
    m = f'paint:{bed}'
    y0, y1 = 9.8, 15.8
    s.body((1, 7.4, 23), (W - 1, y0, L - .4))

    def boards(p):                                                      # pressed ribs, latches, rust at the foot
        p.lift(p.box(0, p.h * .3, p.w, p.h * .42, .4) * .06 - p.box(0, p.h * .42, p.w, p.h * .5, .4) * .1)
        for x in np.arange(p.w / 6, p.w, p.w / 6):
            p.emboss(p.box(x - .9, p.h * .12, x + .9, p.h * .88, .2), .06, .07)
        rust(p, np.maximum(step(p.y, p.h * .45, p.h) * .97, step(np.minimum(p.x, p.w - p.x), 5, 0) * .7), 'foot', .5, 8)
        weep(p, [p.w * v for v in (.12, .31, .52, .69, .9)], 0, (4, 11), strength=.55)
    for x0, x1, way in ((0, 1, 'west'), (W - 1, W, 'east')):
        s.box((x0, y0, 23), (x1, y1, L), m, on={'west': boards, 'east': boards, 'up': lambda p: grow(p, np.full_like(p.x, .5), DUST, 'd', .5)}, skip=('down',))
        for z in (30, 46):
            a, b = (x0 - .5, x0) if way == 'west' else (x1, x1 + .5)
            s.box((a, y0 - .6, z), (b, y0 + 2, z + 1.2), 'steel', skip=('east' if way == 'west' else 'west',))
    s.box((1, y0, 23), (W - 1, y1 + .4, 24), m, on={'south': boards, 'north': boards}, skip=('down', 'west', 'east'))

    def bed_floor(p):
        ribs(p, 7, 2.6, 'x', None, .07)
        n = p.cloud(16, 'soil', octaves=5)
        g = step(n * .7 + step(p.y, p.h * .75, 0) * .4, .5, .66)
        q = mat('soil').paint().crop(9, 5, p.w, p.h)
        p.lab = p.lab * (1 - g[..., None]) + q.lab * g[..., None]
        rust(p, 1 - np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)) / 7, 'bed', .6)
        grow(p, step(p.y, p.h * .5, 0) * step(p.x, p.w * .6, 0), key='m')
    s.box((1, y0 - 1, 23.4), (W - 1, y0 + .5, L), m, only=('up', 'south'), on={'up': bed_floor})
    # tail board, down on its hinges
    with s.turned(('x', 158, (12, y0, L + .2))):
        s.box((.4, y0, L + .2), (W - .4, y1, L + 1.1), m, on={'north': boards, 'south': boards})
    # guard frame behind the cab, with a rail across
    for x in (1.6, W - 1.6):
        s.tube([(x, y1, 23.5), (x, 26.86, 23.5)], .5, 'paint:grey', ends=False)
    s.tube([(1.2, 27.2, 23.5), (W - 1.2, 27.2, 23.5)], .5, 'paint:grey')
    for x in (8, 16):
        s.tube([(x, y1, 23.5), (x, 27, 23.5)], .35, 'paint:grey', ends=False)
    # frame, axle, lamps, plate, mud flaps
    for x in (5, W - 7):
        s.box((x, 6.2, 22), (x + 2, 8.8, L - .6), 'iron', skip=('up', 'north'))
    s.box((2, 3.4, 26), (7.4, 8.6, 35), 'iron', skip=('up',), on={'west': lambda p: (frame(p, 1, 1, p.w - 1, p.h - 1), bolts(p, 3), weep(p, (4, 11), 2, (4, 8)))})   # battery and tool box
    s.box((1, 5.4, L - 2.4), (W - 1, 8.4, L - 1.6), 'iron', skip=('up',))
    for x in (1.6, W - 6.4):
        s.box((x, 5.6, L - 1.6), (x + 4.8, 7.8, L - .8), 'plastic:#7d3a30', skip=('north',), on={'south': lambda p, x=x: (p.lay('#b77b46', p.box(*((0, 0, 3, 9) if x < 9 else (p.w - 3, 0, p.w, 9)), .2) * .8), p.lay('#b9b6a6', p.box(*((3, 0, 5, 9) if x < 9 else (p.w - 5, 0, p.w - 3, 9)), .2) * .7), frame(p, .3, .3, p.w - .3, p.h - .3))})
    s.plate([(12 - 2.9, 5.0, L - 1.3), (12 - 2.9, 7.9, L - 1.3), (12 + 2.9, 7.9, L - 1.3), (12 + 2.9, 5.0, L - 1.3)], (0, 0, 1), *Coat.on.plate)
    hub = steel_hub('#a3a69c', 6, '#77796f', .6)
    axles(s, W, (A,), hub, 4.4, 4.2, {(-1, A): 1.2}, 6.0, 10.4)
    for x, way in ((0, -1), (W, 1)):
        s.wheel(x - way * 5, x - way * .8, B, 4.4, hub, 1.2 if way > 0 else 0, 12)
        s.face([(x - way * 5, 1.6, B + 5.6), (x - way * 5, y0 - 1, B + 5.6), (x - way * .6, y0 - 1, B + 5.6), (x - way * .6, 1.6, B + 5.6)], lambda p: p.lift(-.02), (0, 0, 1), 'rubber', both=True)
    s.box((5, 3.4, B - .8), (W - 5, 5, B + .8), 'iron', skip=('west', 'east'))
    # what the farm left in it, and what has come up there
    with s.turned(('y', 8, (15, 0, 30))):
        s.box((11.6, y0 + .5, 26), (20.4, y0 + 5.6, 34), 'plastic:#7d6a3a', loose=True, skip=('down',), on=lambda p: (vent(p, 2, 3, p.w - 2, p.h - 3, 3.2), frame(p, .8, .8, p.w - .8, p.h - .8)))
    for x, z, h, w, t in ((5, 29, 7, 8, 30), (6.5, 38, 5.5, 7, 80)):
        s.tuft(x, z, h, w, t, y=y0 + .5)
    s.silt(-.4, 47, 11, 17); s.silt(W + .4, 15, 10, 15, .3)
    for x, z, h, w, t in ((-1.4, 49.8, 11, 9, 50), (-1.8, 37.4, 7, 8, 100), (-1.2, 16.8, 5, 7, 80), (-1.4, 3.6, 5, 7, 60), (W + 1.4, 17.4, 9, 9, 100), (W + 1.2, 4.2, 6, 7, 40), (W + .8, 50.4, 7, 8, 40), (16, -1.2, 5, 7, 10)):
        s.tuft(x, z, h, w, t)
    s.verge((1.4, 24), (1.4, 36), 4); s.verge((W - .2, 22), (W - 1, 38), 3)


def _handle(p: Skin, z: float, y: float, colour: str) -> None:
    panel(p, *p.R(z - 1.8, y + .6, z + .6, y - .6), 'dark', -.1, t=.4)
    p.lay(tone(colour), p.box(*p.R(z - 1.7, y + .3, z + .5, y - .3), .2) * .9, .72)


def _tail_lamp(p: Skin, a: float, b: float, y0: float, y1: float) -> None:
    """A tail lamp from y0 to y1: red, amber, white."""
    h = y1 - y0
    m = p.area([(a, y1), (b, y1), (b, y0), (a, y0)], .4)
    p.lay('#262a2a', p.area([(a - .3 if a < b else a + .3, y1 + .3), (b + .3 if a < b else b - .3, y1 + .3), (b + .3 if a < b else b - .3, y0 - .3), (a - .3 if a < b else a + .3, y0 - .3)], .4) * .8)
    p.lay(tone('#7d3a30'), m, .45)
    p.lay('#b77b46', m * p.box(*p.R(a, y0 + h * .41, b, y0 + h * .23), .2) * .8)
    p.lay('#b9b6a6', m * p.box(*p.R(a, y0 + h * .22, b, y0), .2) * .75)
    p.lift(m * (p.every(2, .6, 'x') * -.05 + step(p.y, p.Y(y0 + h * .5), p.Y(y1)) * .04))


def _wipers(s: Wreck, cab: Cabin, spans, y: float, rise: float = .45) -> None:
    """Wipers lying at the foot of the windscreen."""
    for x0, x1 in spans:
        a, b = np.array(cab.lift('front', x0, y + .5, .12)), np.array(cab.lift('front', x1, y, .12))
        c, d = np.array(cab.lift('front', x0, y + .5 + rise, .12)), np.array(cab.lift('front', x1, y + rise, .12))
        s.face([a, c, d, b], lambda p: None, (0, 0, -1), 'plastic:black')


def _floor(s: Wreck, W: float, z0: float, z1: float, y: float, belt: float, low: float = 3.2, inset: float = .8, trim: str = '#454845', step_: bool = False, under: float = 61.5) -> None:
    """The cabin's floor and the inside of its lower walls (open where the side's picture has a doorway); {@code step_}: the floor's edge can be seen in one;
    {@code under}: how far back the underside goes."""
    s.box((1, low, 3), (W - 1, low + .4, under), 'iron', only=('down',), detail=.4, hollow=True)
    s.box((1, low if step_ else y - .6, z0), (W - 1, y, z1), 'cloth:#3c3e3b', only=('up', 'west', 'east') if step_ else ('up',), on={'up': lambda p: grow(p, np.full_like(p.x, .55), DUST, 'd', .5)})
    for x, view, way in ((inset, 'left', 1), (W - inset, 'right', -1)):
        s.face([(x, y - 1, z0), (x, belt, z0), (x, belt, z1), (x, y - 1, z1)], s.lining(view, trim), (way, 0, 0), 'plastic:dark')


# --- The wrecks that were there before ---------------------------------------------------------------------------------


WHITE_PLATE = {'ground': '#c4c3b5', 'ink': '#3d5744'}


@makes('sedan_wreck')
def sedan_wreck(k):
    """A family saloon of the nineties, 4 blocks long and nearly 2 wide, its driver's door ajar."""
    _coats(k, 'sedan_wreck', (30, 25, 63), _sedan, (1, 0, .6))


def _sedan(s):
    W, L = 30, 63
    colour = Coat.on.colour
    path = [(2.4, 4.2), (1.6, 9.8), (2.6, 12.4), (19.0, 15.6)]
    tail = [(49.4, 15.6), (59.4, 15.2), (60.8, 13.4), (60.4, 4.2)]
    A, B = 12.2, 49.6
    front_w = [(24.4, 16.5), (30.2, 23.2), (36.2, 23.2), (36.2, 16.5)]
    rear_w = [(38.2, 16.5), (38.2, 23.2), (41.8, 23.2), (46.2, 16.5)]
    door_low = [(22.4, 15.6), (21.8, 12), (22.2, 5.4), (37.2, 5.4), (37.2, 15.6)]
    door_high = [(22.9, 15.6), (29.3, 23.8), (37.2, 23.8), (37.2, 15.6)]
    screen_f = [(4.4, 16.8), (7.0, 23.3), (23.0, 23.3), (25.6, 16.8)]
    screen_b = [(4.8, 16.8), (7.2, 23.2), (22.8, 23.2), (25.2, 16.8)]
    doors = {}

    def side(p):
        left = p.view == 'left'
        coat(p, colour, 's')
        y = p.Y
        p.lift(step(p.y, y(15.6), y(14.6)) * step(p.y, y(12.6), y(13.8)) * .07 - step(p.y, y(12), y(11.4)) * step(p.y, y(7.6), y(10)) * .05)
        p.lift(p.box(0, y(12.4), p.w, y(11.9), .3) * .07)
        for q in ([door_low[0], *door_low[1:], (37.2, 24.2), (29.4, 24.2)], [(37.2, 5.4), (43.2, 5.4), (44.6, 9), (48, 12.2), (48, 15.6)]):
            p.line(q, .9, .19)
        p.lay('#2a2c2c', p.box(*p.R(3, 9.0, 60, 7.9), .3) * .9)          # the rubbing strip
        p.lift(p.box(*p.R(3, 9.0, 60, 8.7), .2) * .1)
        for z in (34.8, 45.4):
            _handle(p, z, 13.4, '#43524d')
        p.lay('#a4623a', p.box(*p.R(3.0, 12.0, 5.4, 10.4), .3) * .9)
        p.lay(tone('#7d3a30'), p.box(*p.R(58.4, 13.6, 61, 10.4), .3) * .9)
        w = _arch_rust(p, (A, B), 6.2, 4.6)
        w = np.maximum(w, p.near([(18, 4.6), (44, 4.6)], 3.2))
        w = np.maximum(w, p.near([(20, 15.8), (48, 15.8)], 1.2) * .65)
        w = np.maximum(w, p.near([(30, 24.4), (43, 24.4)], 1.4) * .8)
        w = np.maximum(w, p.near([(37.2, 5), (37.2, 12)], 1.4) * .7)
        rust(p, w, 'left' if left else 'right', .5)
        p.lay('#849187', step(p.y, y(16), y(13)) * p.patches(.45, 18, 'fade', edge=.6) * .34)
        wash(p, ((24, 15.4, 3), (40.6, 14.6, 3.4), (20, 8, 3.4)) if left else ((9, 13.6, 3.4), (57, 13.8, 3), (44.6, 8.4, 3.2)), 'w' + p.view, .5)
        weep(p, [p.X(v) for v in (25, 31, 39, 45, 53)], y(15.9), (4, 13), (.8, 2), strength=.35)
        splash(p, 8)
        if left:
            ivy(p, (55, 3), (47, 21), 'l', 6, 4.5)
            ivy(p, (19, 3), (23, 13), 'l2', 3, 2.4)
            dent(p, p.X(30), y(10), 8, .1)
        else:
            dent(p, p.X(54), y(11), 9, .12)
        arches(p, (A, B), 6.2, 4.6)
        window(p, front_w, gone=not left)
        window(p, rear_w)
        if not left:
            doors['right'] = doorway(p, door_low + [(37.2, 23.7), (29.2, 23.7)], .5)

    def front(p):
        coat(p, colour, 'sf')
        X, Y = p.X, p.Y
        p.lift(p.box(0, Y(13.2), p.w, Y(12.2), .8) * .06)
        rust(p, np.maximum(p.near([(3, 8.8), (27, 8.8)], 1.8) * .8, p.near([(3, 13), (27, 13)], 1.4) * .8), 'f', .5)
        p.lay('#1d2122', p.area([(9.2, 12.2), (20.8, 12.2), (20.6, 9.4), (9.4, 9.4)], .4))
        for y in (11.7, 11.0, 10.3, 9.7):
            p.lay(tone('silver'), p.box(*p.R(9.6, y + .14, 20.4, y - .14), .2) * .8, .45)
        p.lay(tone('silver'), p.area([(9.0, 12.5), (21.0, 12.5), (21, 12.1), (9, 12.1)]) * .95, .7)
        p.lay(tone('silver'), p.box(*p.R(14.5, 12.4, 15.5, 9.4), .2) * .9, .6)
        for a, b in ((2.2, 8.8), (27.8, 21.2)):
            _lamp(p, [(a, 12.3), (b, 12.3), (b, 9.4), (a, 9.4)], (a + b) / 2, 10.9, broken=b > 15, r=1.4)
        for a in (0, 27.9):
            p.lay('#b0703f', p.area([(a, 12.2), (a + 2.1, 12.2), (a + 2.1, 9.5), (a, 9.5)], .3) * .85)
        weep(p, [X(v) for v in (5, 12, 19, 25)], Y(9.2), (3, 8), strength=.45)
        window(p, screen_f, seal=1.4)

    def back(p):
        coat(p, colour, 'sb')
        X, Y = p.X, p.Y
        p.line([(3.4, 16), (3.2, 8.6), (26.8, 8.6), (26.6, 16)], .9, .18)
        p.lift(p.box(0, Y(15), p.w, Y(14), .6) * .05)
        for a, b in ((.6, 8.4), (29.4, 21.6)):
            _tail_lamp(p, a, b, 9.6, 13.4)
        p.lay('#2a2c2c', p.box(*p.R(9.2, 13.2, 20.8, 9.8), .3) * .75)
        rust(p, np.maximum(p.near([(3, 8.4), (27, 8.4)], 2.4), p.near([(3, 14.6), (27, 14.6)], 1.2) * .7), 'b', .55)
        weep(p, [X(v) for v in (5, 11, 19, 24)], Y(13.6), (4, 10), (1, 2.2), strength=.5)
        ivy(p, (3, 2), (5, 15), 'b', 3, 2)
        window(p, screen_b, seal=1.3)

    def top(p):
        coat(p, colour, 'st', 1.3)
        X, Y = p.X, p.Y
        for a, b in (((3.6, 3.4), (4.4, 19)), ((26.4, 3.4), (25.6, 19)), ((3.4, 51), (3.4, 61)), ((26.6, 51), (26.6, 61))):
            p.line([a, b], .8, .15)
        for x in (9, 21):
            p.lift(step(np.abs(p.x - X(x)), 1.8, 0) * p.box(*p.R(0, 3, 30, 18), .5) * .04)
        p.lay('#26292a', p.box(*p.R(3, 18.2, 27, 21), .3) * .9)
        p.lift(p.every(1.5, .5, 'x') * p.box(*p.R(7, 18.4, 23, 19.4), .2) * -.08)
        crown(p, 5, 29, 25, 43.4, 0, much=.5)
        w = np.maximum(p.near([(8, 5), (14, 8), (12, 14)], 4) * .85, p.near([(4, 4), (26, 4)], 1.8) * .7)
        w = np.maximum(w, p.near([(18, 56), (24, 58)], 3.5) * .85)
        rust(p, w, 't', .55)
        p.lay('#97a198', p.patches(.34, 16, 'bare', edge=.5) * .4)     # the lacquer has gone from what faces the sky
        grow(p, np.maximum(p.near([(4, 52), (26, 52)], 2.4), p.near([(4, 19), (26, 19)], 1.8)) * .9, key='m')
        grow(p, p.near([(5, 40), (8, 30)], 6) * .75, key='m2')
        ivy(p, (1, 47), (13, 36), 't', 5, 4, 1.9)

    for v, fn in (('left', side), ('right', side), ('front', front), ('back', back), ('top', top)):
        s.skin(v, fn)
    for x, way in ((0, -1), (W, 1)):
        s.face([(x, y, z) for z, y in path + tail], 'left' if way < 0 else 'right', (way, 0, 0))
    s.ring(path, (1.5, 1.3, .7), 0, W, 2.8, ('front', 'front', 'top'))
    s.ring(tail, (.6, 1.0, 1.4), 0, W, 2.6, ('top', 'back', 'back'))
    cab = s.cabin((0, 19, W, 49.4), (4.0, 28.0, W - 4.0, 43.0), 15.6, 24.2, (2.4, 2.4), (2.4, 2.4), slim=.8)
    s.roof(cab, .8, 2.6)
    s.face([(0, 15.6, 49.4), (0, 15.6, 47.0), (2.4, 15.6, 49.4)], 'top', UP)
    s.face([(W, 15.6, 49.4), (W, 15.6, 47.0), (W - 2.4, 15.6, 49.4)], 'top', UP)
    pane3(cab, 'left', front_w, 'crazed', 2, behind=((.35, .3, .75, 1),))
    pane3(cab, 'left', rear_w, 'whole', 3)
    pane3(cab, 'right', rear_w, 'whole', 5)
    pane3(cab, 'front', screen_f, 'crazed', 21, behind=SEATS)
    pane3(cab, 'back', screen_b, 'whole', 9, behind=((.06, .55, .94, 1),))
    _wipers(s, cab, ((8, 14.4), (15.6, 22)), 16.8, .5)
    with s.turned(('y', 15, (W, 0, 22.3))):
        s.door(doors['right'], 'right', door_low, W, cab, door_high, trim='#54504a')
        s.mirror(W - .6, 16.2, 24.2, 1)
    s.rim([(W, y, z) for z, y in door_low], [(W - .9, y, z) for z, y in door_low], '#43524d', skip=(4,))
    high = [(min(z, 37.1), y) for z, y in door_high]
    s.rim([cab.lift('right', *q) for q in high], [cab.lift('right', *q, by=-1) for q in high], '#4a4642', skip=(3,))
    s.mirror(.6, 16.2, 24.2, -1)
    _bumper(s, W, -.4, 5.2, 3.6, 8.6, 2.3, 'front', '#565a57', plate=Coat.on.plate, plates=WHITE_PLATE, back=2)
    _bumper(s, W, L, L - 4.4, 3.6, 8.4, 2.2, 'back', '#565a57', back=2)
    s.plate([(12.1, 10.1, L - .6), (12.1, 13.0, L - .6), (17.9, 13.0, L - .6), (17.9, 10.1, L - .6)], (0, 0, 1), *Coat.on.plate, **WHITE_PLATE)
    s.body((1.5, 3.2, 3), (W - 1.5, 6, L - 3)); s.body((2, 6, 4), (W - 2, 12, 18)); s.body((2, 6, 50), (W - 2, 13, 60))
    _floor(s, W, 19, 48, 6.4, 15.9, step_=True)
    cab_inside(s, W, 19, 8.0, 15.8, 24, deep=5.4, wide=8.4)
    bench(s, 2, W - 2, 8.6, 45, '#5a5f58', 8.4)
    s.box((2.4, 15, 46), (W - 2.4, 15.9, 49), 'cloth:#4a4c48', only=('up',))
    s.lined(cab)
    axles(s, W, (A, B), steel_hub('#8f918b', 10, '#a3a69f', .55), 4.8, 4.8, {(-1, A): 1.4, (1, A): .8}, 6.6, 11.2, .7)
    s.silt(.2, 55, 11, 18); s.silt(W - .4, 14, 11, 18, .3)
    for x, z, h, w, t in ((-1.0, 41.4, 6, 8, 82), (-1.8, 56.2, 11, 9, 50), (-.4, 60.6, 7, 8, 100), (-1.0, 18.8, 5, 7, 100), (W + 1.4, 6.0, 8, 9, 60), (W + 1.2, 19.4, 6, 8, 100), (W + .8, 57, 5, 7, 50), (21, L + .8, 7, 9, 5), (5.4, -1.0, 5, 7, 10)):
        s.tuft(x, z, h, w, t)
    s.verge((.4, 20), (.4, 41), 3.8); s.verge((9, L + .6), (28, L + .4), 3); s.verge((8, -.8), (27, -.7), 2.8)


@makes('ambulance')
def ambulance(k):
    """An ambulance: a short-nosed cab and the patient's box, one of its rear doors standing open: 2 x 3 x 5."""
    s = Wreck('ambulance', (32, 44, 80), cuts=((), (34, 58)))
    _ambulance(s)
    k.big('ambulance', (2, 3, 5), s)


def _star(p: Skin, x: float, y: float, r: float, colour: str) -> None:
    """Six broad arms."""
    k = 2 * r
    X, Y = p.X(x), p.Y(y)
    m = np.zeros((p.H, p.W))
    for a in (90, 30, 150):
        c, s_ = math.cos(math.radians(a)), math.sin(math.radians(a))
        u, v = (p.x - X) * c + (p.y - Y) * s_, -(p.x - X) * s_ + (p.y - Y) * c
        m = np.maximum(m, step(np.abs(u), k, k - .6) * step(np.abs(v), k * .2 + .3, k * .2 - .3))
    p.lay(colour, m * (1 - p.patches(.08, 8, 'worn', edge=.2) * .8) * .92)


def _ambulance(s):
    W, L, X0, X1 = 32, 80, 1, 31
    white, blue, red = '#b4b5aa', '#4d667e', '#864e43'
    path = [(3.0, 5.4), (2.4, 12.8), (4.6, 17.4), (15.0, 20)]
    A, B, R = 14.2, 63.4, 5.8
    door_w = [(20.6, 21.4), (24.6, 32.8), (31.4, 32.8), (31.4, 21.4)]
    screen_f = [(4.6, 21.4), (6.2, 33.0), (25.8, 33.0), (27.4, 21.4)]
    side_w, box_w = [(40.6, 27), (40.6, 37), (47.4, 37), (47.4, 27)], [(53, 29), (53, 37), (68, 37), (68, 29)]
    rear = [[(3.4, 25), (3.4, 37), (14.4, 37), (14.4, 25)], [(17.6, 25), (17.6, 37), (28.6, 37), (28.6, 25)]]
    BZ0, BZ1, y0, y1 = 34, 79, 6.4, 41.6
    doors = {}

    def bands(p, a, b):
        worn = 1 - p.patches(.28, 13, 'band', edge=.2) * .85
        p.lay(blue, p.box(*p.R(a, 23.6, b, 19.6), .2) * worn * .88)
        p.lay(red, p.box(*p.R(a, 18.9, b, 17.7), .2) * worn * .88)

    def side(p):
        left = p.view == 'left'
        X, y = p.X, p.Y
        coat(p, white, 'a', .3)
        p.lift(-step(p.y, y(13.6), y(12.6)) * step(p.y, y(7), y(11)) * .05)
        p.lift(p.box(0, y(13.8), p.w, y(13.2), .3) * .05)
        bands(p, 0, 80)
        p.line([(18.0, 20), (17.6, 16.4), (20.6, 13), (21.4, 7.2), (32.4, 7.2), (32.4, 34), (24.2, 34), (18.4, 20.8)])
        p.line([(33.8, 6), (33.8, 42)], 1.6, .2)
        _handle(p, 30, 16.6, white)
        p.lay('#a4623a', p.box(*p.R(8.6, 17.0, 10.6, 15.6), .3) * .9)
        if left:                                                        # the sliding door
            p.line([(38.4, 8), (38.4, 39.6), (49.6, 39.6), (49.6, 8)], 1, .19, True)
            p.line([(49.6, 25.4), (62, 25.4)], 1.4, .14)
            _handle(p, 41, 24.8, white)
            _star(p, 73.4, 33, 5.2, blue)
        else:
            p.line([(38, 9.4), (38, 26), (50, 26), (50, 9.4)], .8, .14, True)       # a locker
            _handle(p, 48, 14.6, white)
            _star(p, 73.4, 33, 5.2, blue)
        for z in (43.5, 56, 68, 77.5):
            p.line([(z, 41.6), (z, 39)], .6, .08)
        p.lay('#a5603a', p.box(*p.R(35.4, 40.8, 38, 39.4), .3) * .85)
        p.lay('#8a4335', p.box(*p.R(76, 40.8, 78.4, 39.4), .3) * .85)
        w = np.maximum(_arch_rust(p, (A, B), 7.2, 5.4), p.near([(21, 6), (56, 6)], 3.6))
        w = np.maximum(w, p.near([(70, 6.4), (79, 6.4)], 4))
        w = np.maximum(w, p.near([(34, 41.6), (79, 41.6)], 1.6) * .75)
        w = np.maximum(w, p.near([(33.8, 7), (33.8, 41)], 1.4) * .68)
        rust(p, w, 'l' if left else 'r', .5)
        wash(p, ((37, 40, 5), (52, 26.4, 5), (66, 41, 5), (24, 20, 4), (34, 12, 4)) if left else ((36, 40.6, 5), (60, 40.8, 5), (69, 28.4, 4), (28, 20.6, 4), (76, 12, 5)), 'w' + p.view, .5)
        grow(p, step(p.y, y(41.6), y(34)) * .5 + .12, GRIME, 'film', .22)
        p.lay('#6a5a48', p.runs('gutter', count=20, top=y(41.4), length=(10, 46), width=(1, 5)) * .32)
        weep(p, [X(v) for v in (36, 40, 48, 57, 66, 74)], y(41.2), (8, 26), (.8, 2.2), strength=.45)
        weep(p, [X(v) for v in (22, 27, 31)], y(20.8), (6, 16), (.8, 2), strength=.4)
        splash(p, 11, 5)
        if left:
            dent(p, X(28), y(12), 9, .12)
            ivy(p, (73, 5), (69, 27), 'l', 6, 5, 1.7)
            grow(p, p.near([(68, 6), (79, 6)], 6) * .8, key='m')
        else:                                                           # it went along something: one long dent, scratched to the steel
            for z in np.arange(40, 60, 3.2):
                dent(p, X(z), y(12.4 + (z - 40) * .06), 6.5, .07)
            for k in range(5):
                scratch(p, X(37 + k * 2.2), y(11.4 + k * .7), X(58 + k * 1.7), y(12.6 + k * .7), '#6d6f6a', .7, .75)
            rust(p, p.near([(39, 12), (58, 13)], 1.8) * .8, 'scrape', .5)
        arches(p, (A, B), 7.2, 5.4)
        window(p, door_w, gone=not left)
        if left:
            window(p, side_w)
        window(p, box_w)

    def front(p):
        X, Y = p.X, p.Y
        coat(p, white, 'af', .3)
        p.lift(p.box(0, Y(18.6), p.w, Y(17), .8) * .05)
        p.lay(red, p.box(*p.R(0, 17.4, 32, 16.2), .2) * (1 - p.patches(.2, 9, 'band', edge=.12)) * .85)
        rust(p, np.maximum(p.near([(3, 9.6), (29, 9.6)], 2.2) * .9, p.near([(3, 18.2), (29, 18.2)], 1.6) * .7), 'f', .5)
        p.lay('#212628', p.area([(9.6, 15.4), (22.4, 15.4), (21.8, 11), (10.2, 11)], .5))
        for v in (14.6, 13.5, 12.4, 11.4):
            p.lay(tone('silver'), p.box(*p.R(10.2, v + .22, 21.8, v - .22), .2) * .9, .36)
        for a, b in ((1.6, 9.0), (30.4, 23)):
            q = [(a, 15.6), (b, 15.2), (b, 11.2), (a, 10.6)]
            _lamp(p, q, (a + b) / 2, 13.2, broken=b > 15, r=1.8)
            p.lay('#b0703f', p.area([(a, 15.6), (a + (1.7 if a < 12 else -1.7), 15.6), (a + (1.7 if a < 12 else -1.7), 10.7), (a, 10.6)], .3) * .8)
        weep(p, [X(v) for v in (5, 12, 20, 27)], Y(10.6), (4, 10), strength=.5)
        window(p, screen_f, gone=True, seal=1.6)

    def back(p):
        X, Y = p.X, p.Y
        coat(p, white, 'ab', .3)
        bands(p, 0, 32)
        p.line([(2, 40), (2, 8), (30, 8), (30, 40)], .9, .19, True)
        p.line([(16, 40), (16, 8)], 1.2, .2)
        for a, b in ((.2, 1.9), (31.8, 30.1)):
            _tail_lamp(p, a, b, 11, 17)
            _tail_lamp(p, a, b, 34, 38)
        for a in (13.8, 18.2):
            panel(p, *p.R(a - .7, 24.0, a + .7, 20.2), 'dark', .08, t=.5)
        for x in (3, 29):
            for v in (12, 22, 36):
                panel(p, *p.R(x - .8, v + .9, x + .8, v - .9), 'silver', .08)
        rust(p, np.maximum(p.near([(1, 7.6), (31, 7.6)], 3.6), p.near([(2, 41), (30, 41)], 1.6) * .75), 'b', .55)
        weep(p, [X(v) for v in (3, 8, 13, 16, 22, 29)], Y(40), (10, 30), (1, 2.6), strength=.5)
        window(p, rear[0], gone=False)
        window(p, rear[1], gone=False)
        doors['back'] = doorway(p, [(16.2, 8.2), (16.2, 39.8), (29.8, 39.8), (29.8, 8.2)], .3)

    def top(p):
        X, Y = p.X, p.Y
        coat(p, white, 'at', .8)
        p.line([(4, 5), (5, 15)], .8, .15)
        p.line([(28, 5), (27, 15)], .8, .15)
        p.lay('#2b2f2f', p.box(*p.R(3, 14.2, 29, 17), .3) * .9)
        for z in (45, 56.5, 68):
            p.line([(0, z), (32, z)], .8, .1)
        rust(p, np.maximum(p.near([(1, 34.6), (31, 34.6)], 2) * .8, p.near([(1, 35), (1, 79), (31, 79), (31, 35)], 1.6) * .7), 't', .5)
        rust(p, np.maximum(p.near([(20, 7), (24, 11)], 3.4) * .8, p.near([(2, 24), (30, 24)], 1.5) * .7), 't2', .5)
        grow(p, np.full_like(p.x, .42), DUST, 'd', .4)
        grow(p, np.maximum(p.near([(5, 72), (7, 60)], 9), p.near([(4, 15), (28, 15)], 1.6)) * .85, key='m')
        ivy(p, (1, 69), (17, 60), 't', 5, 5, 1.9)

    for v, fn in (('left', side), ('right', side), ('front', front), ('back', back), ('top', top)):
        s.skin(v, fn)
    # cab
    tail = [(BZ0 + .9, 20), (BZ0 + .9, 5.4)]                           # on behind the box's cut corner
    for x, way in ((X0, -1), (X1, 1)):
        s.face([(x, y, z) for z, y in path + tail], 'left' if way < 0 else 'right', (way, 0, 0))
    s.ring(path, (1.6, 1.4, .7), X0, X1, 2.8, ('front', 'front', 'top'))
    cab = s.cabin((X0, 15, X1, BZ0 + .9), (X0 + 1.8, 21.4, X1 - 1.8, BZ0 + .9), 20, 34.4, (2.0, 2.0), (0, 0), skip=('back',))
    s.roof(cab, 1.0, 2.6)
    s.lined(cab)
    pane3(cab, 'left', door_w, 'whole', 5, behind=((.45, .25, .9, 1),))
    pane3(cab, 'right', door_w, 'broken', 3)
    pane3(cab, 'front', screen_f, 'broken', 31)
    _wipers(s, cab, ((8, 15), (16.4, 23.4)), 21.2, .5)
    s.body((X0 + 1.5, 6, 4), (X1 - 1.5, 10, BZ0)); s.body((X0 + 2, 10, 5), (X1 - 2, 17, 15))
    s.box((X0 + 1, 12.4, 14), (X1 - 1, 13, BZ0), 'cloth:#3c3e3b', only=('up',))
    for x, view, way in ((X0 + .8, 'left', 1), (X1 - .8, 'right', -1)):
        s.face([(x, 10, 14.6), (x, 20.4, 14.6), (x, 20.4, BZ0), (x, 10, BZ0)], s.lining(view), (way, 0, 0), 'plastic:dark')
    s.face([(X0 + .8, 10, BZ0 - .4), (X0 + .8, 34, BZ0 - .4), (X1 - .8, 34, BZ0 - .4), (X1 - .8, 10, BZ0 - .4)], lambda p: (p.fill('#4a4d4a'), panel(p, p.w * .3, 6, p.w * .7, 16, '#6e8182', -.1, t=.5)), (0, 0, -1), 'plastic:dark', cut=False)
    with s.turned(move=(1, 0, 0)):
        cab_inside(s, 30, 15, 14.6, 20.4, 28, deep=5.4, wide=8.6)
    for x, way in ((X0, -1), (X1, 1)):
        s.mirror(x - way * .4, 21.8, 18.6, way, 2.8, 4.0)
    with s.turned(('z', -2.4, (4, 7, 0)), move=(X0, 0, 0)):               # the bumper hangs on one side
        _bumper(s, 30, .0, 6.4, 4.8, 10.4, 2.4, 'front', '#a3a49a', plate=('汐見 800', 'す 11-19'), plates=WHITE_PLATE, back=1.5)

    # -- the patient's box --------------------------------------------------------------------------------------------
    c = s.cabin((0, BZ0, W, BZ1), (0, BZ0, W, BZ1), y0, y1, (1.6, 1.6), (1.6, 1.6), slim=1, looks=('left', 'right', 'top', 'back'), corner=('left', 'back'), skip=('front',), inner=False)
    s.face([(1.6, 20, BZ0), (1.6, y1, BZ0), (W - 1.6, y1, BZ0), (W - 1.6, 20, BZ0)], lambda p: (coat(p, white, 'bf', .3), weep(p, [p.w * v for v in (.15, .5, .8)], 1, (6, 16), strength=.45)), (0, 0, -1), cut=False)
    s.roof(c, 1.6, 2.0)
    pane3(c, 'left', side_w, 'whole', 3, dusty=.8)
    pane3(c, 'left', box_w, 'whole', 6, dusty=.8)
    pane3(c, 'right', box_w, 'crazed', 8, dusty=.7)
    pane3(c, 'back', rear[0], 'whole', 2, dusty=.8)
    # inside, as far as one sees through the open door
    f = 13.0
    lin = lambda p: (p.fill('#8f938b'), soil_(p), p.line([(36, 27), (78, 27)], 1, .12), p.line([(36, 33), (78, 33)], .8, .1), [p.line([(z, 27), (z, 40)], .8, .12) for z in (46, 57, 68)], p.lay('#5d625d', p.box(0, p.Y(17), p.w, p.h, 1) * .5))
    for x, view, way in ((1.2, 'left', 1), (W - 1.2, 'right', -1)):
        look = Skin(s.name + view, view, s.size)
        lin(look)
        for m, _ in s.skin(view).holes:
            look.lay('#93a4a2', m * .85)
        s.face([(x, f, BZ0 + 1), (x, y1, BZ0 + 1), (x, y1, BZ1 - 1), (x, f, BZ1 - 1)], look, (way, 0, 0), 'plastic:grey')
    s.face([(1.2, f, BZ0 + 1), (1.2, y1, BZ0 + 1), (W - 1.2, y1, BZ0 + 1), (W - 1.2, f, BZ0 + 1)], lambda p: (p.fill('#858a82'), frame(p, 6, 6, p.w * .45, p.h - 10, 1), frame(p, p.w * .5, 6, p.w - 6, p.h * .5, 1), p.lift((p.cloud(14, 'b', octaves=3) - .5) * .1)), (0, 0, 1), 'plastic:grey', cut=False)
    s.face([(1.2, f, BZ0 + 1), (W - 1.2, f, BZ0 + 1), (W - 1.2, f, BZ1 - .2), (1.2, f, BZ1 - .2)], lambda p: (p.fill('#565b57'), grow(p, np.full_like(p.x, .55), DUST, 'd', .6), p.lift((p.cloud(18, 'b', octaves=3) - .5) * .1)), UP, 'plastic:grey', cut=False)
    s.face([(1.2, y1 - .4, BZ0 + 1), (W - 1.2, y1 - .4, BZ0 + 1), (W - 1.2, y1 - .4, BZ1 - 1), (1.2, y1 - .4, BZ1 - 1)], lambda p: (p.fill('#85897f'), p.lay('#a9ada0', p.box(p.w * .3, 6, p.w * .4, p.h - 6, .3)), p.lay('#a9ada0', p.box(p.w * .6, 6, p.w * .7, p.h - 6, .3))), (0, -1, 0), 'plastic:grey', cut=False)
    back_in = s.lining('back', '#7f847b')
    s.face([(1.2, f, BZ1 - 1), (1.2, y1, BZ1 - 1), (16.2, y1, BZ1 - 1), (16.2, f, BZ1 - 1)], back_in, (0, 0, -1), 'plastic:grey')
    s.face([(1.2, 6.6, BZ1 - .2), (1.2, f, BZ1 - .2), (W - 1.2, f, BZ1 - .2), (W - 1.2, 6.6, BZ1 - .2)], lambda p: (p.fill('#6b706a'), rust(p, step(p.y, p.h * .3, p.h) * .8, 'sill', .5)), (0, 0, 1), 'plastic:grey', cut=False)
    hole = [(16.2, f), (16.2, 39.8), (29.8, 39.8), (29.8, f)]
    s.rim([(x, y, BZ1) for x, y in hole], [(x, y, BZ1 - 1.1) for x, y in hole], '#8f938b', skip=(3,))
    # a stretcher, its sheet half off; a bench along the side
    s.box((17.4, f, 47), (28.6, f + 6.6, 76), 'steel', only=('south', 'west', 'north'), on=lambda p: p.cut(1 - np.clip(p.box(0, 0, p.w, 3, .1) + p.box(0, p.h - 2.4, p.w, p.h - .6, .1) + p.every(max(18, p.w * .5), 2, 'x', 1 if p.w > 30 else 1.2), 0, 1)), hollow=True)
    s.box((17, f + 6.6, 46.6), (29, f + 8.6, 76.6), 'vinyl:#5c6a66', skip=('down',), on={'up': lambda p: (seam(p, 0, p.h * .3, p.w, p.h * .3, 1, .12), patch(p, 1, p.h * .3, p.w - 1, p.h * .8, 'white', .08, .5))})
    s.box((18.6, f + 8.6, 48), (27.4, f + 10.2, 53), 'cloth:white', skip=('down',))
    s.quad([(17 - .2, f + 8.7, 58), (17 - .2, f + 1.4, 59.5), (17 - 1.4, f + .6, 69), (17 - .2, f + 8.7, 68)], 'cloth:white', both=True)
    s.box((1.2, f, 40), (8.4, f + 6.4, 76), 'vinyl:#59635f', only=('up', 'east', 'south'), on={'east': lambda p: [frame(p, p.w * i / 3 + 1.5, 2, p.w * (i + 1) / 3 - 1.5, p.h - 1.5) for i in range(3)]})
    # the open door, hung on the right corner
    with s.turned(('y', 96, (29.8, 0, BZ1 + .2)), move=(0, 0, .1)):
        look = doors['back']
        q = [(16.3, 8.3), (16.3, 39.7), (29.7, 39.7), (29.7, 8.3)]
        s.face([(x, y, BZ1) for x, y in q], look, (0, 0, 1))
        inn = Skin(s.name + ' door', 'back', s.size)
        inn.fill('#7f847b')
        soil_(inn)
        inn.line([(17.6, 10), (17.6, 22), (28.4, 22), (28.4, 10)], .9, .12, True)
        inn.alpha = look.alpha
        s.face([(x, y, BZ1 - 1.4) for x, y in q], inn, (0, 0, -1), 'plastic:grey')
        for i in range(4):
            (a, b), (d, e) = q[i - 1], q[i]
            s.face([(a, b, BZ1), (d, e, BZ1), (d, e, BZ1 - 1.4), (a, b, BZ1 - 1.4)], look, ((-1, 0, 0), (0, 1, 0), (1, 0, 0), (0, -1, 0))[i - 1], lift=-.04)
        pane3(c, 'back', rear[1], 'crazed', 3, by=-.7, both=True)
    # the lamp bar over the cab, one end smashed; the cooler and the vent on the box
    s.box((7, 35.4, 25), (25, 36.4, 30.4), 'plastic:dark', skip=('down',))
    s.box((13, 36.4, 24.9), (19, 39.7, 30.5), 'plastic:grey', on={'north': lambda p: grille(p, 1, 1, p.w - 1, p.h - 1, 2.4, .9)}, skip=('down',))
    s.box((19, 36.4, 25.1), (25.4, 39.5, 30.3), 'plastic:#8a3f34', skip=('down', 'west'), on=lambda p: (p.lift(p.every(2, .7, 'x') * -.07), p.lift(p.box(0, 0, p.w, p.h * .3, 1) * .08)))
    s.box((6.6, 36.4, 25.1), (13, 37.6, 30.3), 'plastic:#8a3f34', skip=('down', 'east'), on={'up': lambda p: (p.fill('#26292a'), p.lay(tone('silver'), p.disc(p.w * .5, p.h * .5, 2.4) * .8, .5))})
    s.box((9, y1 + 1.4, 48), (23, y1 + 4.2, 60), 'plastic:white', skip=('down',), on={'up': lambda p: (vent(p, 4, 4, p.w - 4, p.h - 4, 2.6), grow(p, np.full_like(p.x, .5), key='m')), 'side': lambda p: (vent(p, 2, 1.6, p.w - 2, p.h - 1, 1.8), weep(p, (5, 14, 20), 0, (3, 6), strength=.4))})
    for x in (3, 29):
        s.box((x - 1.2, y1 + .6, BZ1 - 4), (x + 1.2, y1 + 2.4, BZ1 - 1.4), 'plastic:#8a3f34', skip=('down',))
    # wheels, step, plate
    hub = steel_hub('#9a9c95', 8, '#80827c', .5)
    for z, out in ((A, 0), (B, .6)):
        for x, way in ((X0, -1), (X1, 1)):
            x += way * (.9 if z == B else 0)
            s.well(x - way * 7, x, z - 7.6, z + 7.6, 4, 12.8)
            s.wheel(x - way * 6.4, x - way * .7, z, R, hub, 1.6 if (way, z) in ((1, A), (-1, B)) else 0, 12)
    s.body((3, 5, 34), (W - 3, 12, 56)); s.body((9, 5, 56), (W - 9, 12, 78))
    s.box((1.4, 5.6, 22), (W - 1.4, 6.2, BZ1 - 1), 'iron', only=('down',))
    with s.turned(('z', 5, (3, 5, L)), ('x', -5, (3, 6, 78))):
        s.box((2, 4.4, BZ1 - .6), (W - 2, 6.4, BZ1 + 3.4), 'zinc', on={'up': lambda p: (bolts(p, 1.6), [seam(p, 2, y, p.w - 2, y, .8, .1) for y in (2.4, 4.2, 6)]), 'south': lambda p: stripes(p, 1, .6, p.w - 1, p.h - .6, 'white', 'red', 10, worn=.5)})
    s.plate([(5.0, 8.8, BZ1 + .2), (5.0, 12.0, BZ1 + .2), (11.8, 12.0, BZ1 + .2), (11.8, 8.8, BZ1 + .2)], (0, 0, 1), '汐見 800', 'す 11-19', **WHITE_PLATE)
    s.silt(-.6, 69, 12, 20); s.silt(W + .4, 20, 11, 18, .3)
    for x, z, h, w, t in ((-1.2, 72.6, 12, 10, 60), (-2.0, 66.6, 7, 8, 100), (-1.2, 24, 6, 8, 95), (-1.2, 5.6, 5, 7, 60), (W + .8, 24.6, 10, 9, 100), (W + 1.4, 18, 6, 7, 40), (W + 1.0, 72, 6, 8, 80), (8, L + 1.6, 7, 9, 5)):
        s.tuft(x, z, h, w, t)
    s.verge((.6, 28), (.6, 55), 4); s.verge((W - .4, 30), (W - .4, 54), 3); s.verge((4, -1.2), (24, -1.1), 3)


def soil_(p: Paint) -> None:
    """The dirt of a place nobody has cleaned."""
    p.lift((p.cloud(16, 'soil', octaves=4) - .5) * .12)
    p.lay(GRIME, p.patches(.25, 14, 'stain', edge=.4) * .3, .8)


GREEN_PLATE = {'ground': '#52705a', 'ink': '#d0cfc0'}


@makes('box_truck_wreck')
def box_truck_wreck(k):
    """A carrier's two-tonner with an aluminium box, its roller door stuck half way: 2 x 3 x 5."""
    s = Wreck('box_truck_wreck', (32, 46, 80), cuts=((), (32, 56)))
    _box_truck(s)
    k.big('box_truck_wreck', (2, 3, 5), s)


def _box_truck(s):
    W, L, X0, X1 = 32, 80, 1, 31
    colour, white = '#7b8b8d', '#b1afa1'
    path = [(3.2, 5.4), (2.6, 13), (4.0, 17.6), (8.8, 20)]
    tail = [(28.6, 20), (28.6, 5.4)]
    A, B, R = 14.4, 62, 6.0
    door_w = [(14.0, 21.2), (17.8, 32.6), (25.8, 32.6), (25.8, 21.2)]
    screen_f = [(4.6, 21.4), (6.0, 33.0), (26.0, 33.0), (27.4, 21.4)]
    tear = [(70, 30), (72.4, 36.5), (77.6, 38), (78.4, 32), (75.6, 26.4), (72.6, 27.6)]

    def side(p):
        left = p.view == 'left'
        X, y = p.X, p.Y
        coat(p, colour, 'b')
        p.lift(step(p.y, y(20), y(18.6)) * step(p.y, y(16.4), y(17.8)) * .05 - step(p.y, y(13.4), y(12.4)) * step(p.y, y(7), y(11)) * .05)
        p.lift(p.box(0, y(13.6), X(28), y(13), .3) * .06)
        p.line([(12.6, 20), (11.6, 17), (13, 14.6), (22, 12), (22.6, 7.4), (27, 7.4), (27, 34), (17.2, 34), (12.8, 20.6)])
        _handle(p, 25, 17.6, colour)
        p.lay('#a4623a', p.box(*p.R(8, 17.4, 9.8, 16), .3) * .9)
        w = np.maximum(_arch_rust(p, (A,), 7.4, 5.6), p.near([(21, 5.6), (28, 5.6)], 3.4))
        w = np.maximum(w, p.near([(9, 20.2), (28, 20.2)], 1.4) * .7)
        w = np.maximum(w, p.near([(17, 34.6), (28, 34.6)], 1.6) * .8)
        rust(p, w, 'l' if left else 'r', .5)
        weep(p, [X(v) for v in (15, 19, 24, 27)], y(20.6), (6, 18), (.8, 2.4), strength=.45)
        # the box: aluminium sheets riveted to its ribs, the carrier's name gone pale
        box = p.box(*p.R(29, 46.5, 81, 11), 0)
        was = p.lab.copy()
        coat(p, white, 'box', .2)
        p.lay(GRIME, p.patches(.4, 40, 'soot', edge=.6) * .18, .8)
        for z in np.arange(30, 81, 8.333):
            p.line([(z, 46), (z, 12)], .8, .12)
            for yy in np.arange(14, 45, 2.6):
                for dz in (-.7, .7):
                    p.lift(-p.disc(X(z + dz), y(yy), .55, .4) * .1)
        p.lay('#486a86', p.box(*p.R(30, 21.4, 80, 18.4), .2) * (1 - p.patches(.22, 9, 'worn', edge=.1) * .9) * .85)
        p.lay('#486a86', p.box(*p.R(30, 17.6, 80, 16.9), .2) * (1 - p.patches(.22, 9, 'worn', edge=.1) * .9) * .85)
        words(p, 'ミナト運輸', X(53), y(36.6), 17, '#3d5f7d', not left, worn=.26, strength=.9, gap=.8)
        words(p, '汐見港 23-0471', X(56 if left else 53), y(27), 8.6, '#3d5f7d', not left, worn=.14, strength=.82, bold=False)
        p.lay('#5b5648', p.runs('soot', count=26, top=y(45), length=(12, 52), width=(1.4, 6)) * .34)
        p.lay('#5b5648', p.runs('soot2', count=9, top=y(23), length=(6, 20), width=(1.2, 3)) * .22)
        rust(p, np.maximum(p.near([(30, 12.4), (80, 12.4)], 3) * .85, p.near([(30, 45.6), (80, 45.6)], 1.4) * .6), 'box', .5)
        weep(p, [X(v) for v in (38.3, 46.7, 55, 63.3, 71.7)], y(44.6), (8, 26), (.8, 2), strength=.4)
        p.lab = p.lab * box[..., None] + was * (1 - box[..., None])
        if left:
            grow(p, p.near([(34, 12), (52, 12)], 8) * .8, key='m')
            ivy(p, (36, 11), (45, 44), 'l', 7, 6, 1.9)
            p.lay('#c4c5bb', step(p.far(tear, True), .8, .3) * .8)
            p.hole(tear, .3)
        else:
            dent(p, X(70), y(22), 13, .12)
            for k in range(3):
                scratch(p, X(60 + k), y(17 + k * 1.1), X(76 - k * 2), y(18 + k * 1.3), '#7d7f78', .7, .7)
            ivy(p, (17.5, 4), (24, 22), 'r', 4, 3)
        arches(p, (A,), 7.4, 5.6)
        window(p, door_w, gone=left)

    def front(p):
        X, Y = p.X, p.Y
        coat(p, colour, 'cf')
        p.lift(p.box(0, Y(18.6), p.w, Y(17), .8) * .05)
        rust(p, np.maximum(p.near([(3, 9.6), (29, 9.6)], 2.2) * .9, p.near([(3, 18.6), (29, 18.6)], 1.8) * .75), 'f', .5)
        # a grille of slats, the maker's bar over it
        p.lay('#212628', p.area([(8.6, 16.4), (23.4, 16.4), (22.8, 11), (9.2, 11)], .5))
        for v in (15.5, 14.3, 13.1, 11.9):
            p.lay(tone('silver'), p.box(*p.R(9.2, v + .3, 22.8, v - .3), .2) * .9, .32)
        p.lay(tone('silver'), p.box(*p.R(13.6, 17.6, 18.4, 16.8), .3) * .85, .55)
        for a, b in ((2.0, 8.0), (30, 24)):
            q = [(a, 15.4), (b, 15.4), (b, 11.0), (a, 11.0)]
            _lamp(p, q, (a + b) / 2, 13.2, broken=b < 15, r=1.9)
            p.lay('#b0703f', p.area([(a, 17.2), (b, 17.0), (b, 15.9), (a, 15.9)], .3) * .85)
        weep(p, [X(v) for v in (4, 10, 17, 25)], Y(10.6), (4, 10), strength=.5)
        ivy(p, (27, 5), (24, 19), 'f', 3, 2.6)
        dent(p, X(8), Y(18), 8, .11)
        window(p, screen_f, seal=1.6)

    def back(p):
        X, Y = p.X, p.Y
        coat(p, white, 'bb', .2)
        coat_ = p.lab.copy()
        p.fill('#4a4b46')
        m = p.box(0, 0, p.w, Y(11), 0)[..., None]
        p.lab = p.lab * (1 - m) + coat_ * m
        rust(p, np.maximum(p.near([(1, 12), (31, 12)], 3) * .9, p.near([(1, 45.4), (31, 45.4)], 1.4) * .7), 'b', .5)
        weep(p, [X(v) for v in (1, 2, 30, 31)], Y(45), (14, 40), (1, 2.4), strength=.5)
        p.hole([(2.4, 43), (29.6, 43), (29.6, 13.2), (2.4, 13.2)], 0)

    def top(p):
        X, Y = p.X, p.Y
        coat(p, colour, 'bt', 1)
        crown(p, 3.4, 16.6, 28.6, 28.4, 2)
        m = p.box(0, Y(29.4), p.w, p.h, 0)[..., None]
        cab_ = p.lab.copy()
        coat(p, white, 'bt2', .6)
        for z in np.arange(30, 81, 8.333):
            p.line([(0, z), (32, z)], .8, .12)
        rust(p, np.maximum(p.near([(1, 31), (31, 31)], 2.5) * .8, p.near([(0, 31), (0, 80), (32, 80), (32, 31)], 1.6) * .7), 'box', .5)
        grow(p, np.maximum(p.near([(5, 36), (8, 52)], 9), p.near([(26, 74)], 9)) * .85, key='m')
        grow(p, np.full_like(p.x, .45), DUST, 'd', .4)
        ivy(p, (1, 44), (16, 52), 't', 6, 6, 2)
        p.lab = p.lab * m + cab_ * (1 - m)

    for v, fn in (('left', side), ('right', side), ('front', front), ('back', back), ('top', top)):
        s.skin(v, fn)
    # cab
    for x, way in ((X0, -1), (X1, 1)):
        s.face([(x, y, z) for z, y in path + tail], 'left' if way < 0 else 'right', (way, 0, 0))
    s.ring(path, (1.6, 1.4, .7), X0, X1, 2.8, ('front', 'front', 'top'))
    s.face([(X0, 5.4, 28.6), (X0, 20, 28.6), (X1, 20, 28.6), (X1, 5.4, 28.6)], lambda p: coat(p, colour, 'cb'), (0, 0, 1), cut=False)
    cab = s.cabin((X0, 8.8, X1, 28.6), (X0 + 1.8, 14.6, X1 - 1.8, 28.4), 20, 34.4, (2.0, 2.0), (0, 0), looks=('left', 'right', 'front', 'left'))
    s.roof(cab, 1.4, 2.6)
    s.lined(cab)
    pane3(cab, 'left', door_w, 'broken', 5)
    pane3(cab, 'right', door_w, 'whole', 3, behind=((.45, .25, .9, 1),))
    pane3(cab, 'front', screen_f, 'crazed', 4, behind=SEATS)
    _wipers(s, cab, ((8, 15), (16.4, 23.4)), 21.2, .5)
    s.body((X0 + 1.5, 6, 4), (X1 - 1.5, 10, 28)); s.body((X0 + 2, 10, 5), (X1 - 2, 17, 9))
    s.box((X0 + 1, 12.8, 8.6), (X1 - 1, 13.4, 28), 'cloth:#3c3e3b', only=('up',))
    for x, view, way in ((X0 + .8, 'left', 1), (X1 - .8, 'right', -1)):
        s.face([(x, 10, 8), (x, 20.4, 8), (x, 20.4, 28.4), (x, 10, 28.4)], s.lining(view), (way, 0, 0), 'plastic:dark')
    with s.turned(move=(1, 0, 0)):
        cab_inside(s, 30, 8.4, 14.6, 20.4, 28, deep=5.4, wide=8.6)
    # mirrors on their arms
    for x, way in ((X0, -1), (X1, 1)):
        side_ = 'left' if way < 0 else 'right'
        s.tube([cab.lift(side_, 15.2, 31), (x + way * 2.2, 30.6, 10.4), (x + way * 2.4, 23, 9.6), cab.lift(side_, 12.2, 21.4)], .28, 'plastic:black', ends=False, sides=3)
        a, b = sorted((x + way * 1.0, x + way * 3.6))
        s.box((a, 24, 9.4), (b, 29.6, 10.6), 'plastic:dark', on={'south': lambda p: p.lay('#7f9092', p.box(.8, .8, p.w - .8, p.h - .8, .3))})
    with s.turned(move=(X0, 0, 0)):
        _bumper(s, 30, .2, 6.4, 4.4, 10.2, 2.4, 'front', '#6c706c', plate=('汐見 100', 'か 30-51'), plates=GREEN_PLATE, back=1.5)

    # -- the box ------------------------------------------------------------------------------------------------------
    y0, y1, z0 = 11.6, 45.4, 30
    for x, view, way in ((.4, 'left', -1), (W - .4, 'right', 1)):
        s.face([(x, y0, z0), (x, y1, z0), (x, y1, L - .4), (x, y0, L - .4)], view, (way, 0, 0))
    s.face([(.4, y0, z0 + .4), (.4, y1, z0 + .4), (W - .4, y1, z0 + .4), (W - .4, y0, z0 + .4)], lambda p: (coat(p, white, 'bf', .2), p.lay(GRIME, p.patches(.5, 20, 'soot', edge=.6) * .3, .8), weep(
        p, [p.w * v for v in (.1, .38, .7, .9)], 1, (12, 34), (1, 2.4), strength=.5)), (0, 0, -1), cut=False)
    s.face([(.4, y0, L - .4), (.4, y1, L - .4), (W - .4, y1, L - .4), (W - .4, y0, L - .4)], 'back', (0, 0, 1))
    s.face([(.4, y1 + .2, z0 + .4), (W - .4, y1 + .2, z0 + .4), (W - .4, y1 + .2, L - .4), (.4, y1 + .2, L - .4)], 'top', UP)
    rail = lambda p: (p.lift((p.cloud(10, 'r', octaves=3) - .5) * .06), weep(p, [p.w * v for v in (.1, .33, .7)], 0, (2, 8), strength=.4))
    for x in (0, W - 1.4):
        west = x == 0
        for z in (z0, L - 1.4):
            s.box((x, y0 - .6, z), (x + 1.4, y1 + .6, z + 1.4), 'zinc', on=rail, skip=('down', 'up'))
        s.box((x, y1 - .8, z0 + 1.4), (x + 1.4, y1 + .6, L - 1.4), 'zinc', on=rail, only=('west' if west else 'east', 'up'))
        s.box((x, y0 - .6, z0 + 1.4), (x + 1.4, y0 + .9, L - 1.4), 'zinc', on=rail, only=('west' if west else 'east', 'down'))
    s.box((.1, y1 - .6, L - 1.4), (W - .1, y1 + .7, L + .1), 'zinc', on=rail, skip=('down', 'north'))
    s.box((.1, y0 - .8, L - 1.4), (W - .1, y0 + 1.4, L + .1), 'zinc', on={'south': lambda p: (bolts(p, 1.4, 14), weep(p, [8, 22, 40, 55], 1, (3, 6), strength=.5))}, skip=('north',))
    # inside it: ply, a boarded floor, what nobody came back for
    ply = lambda p: (p.lift(-.12), p.lift(-p.every(17, .8, 'x', 4) * .1), p.lift(-p.box(0, p.h * .55, p.w, p.h * .6, .4) * .08))
    ins = s.lining('left', '#6a6350')
    ins.cut(ins.area(tear, .3))
    s.face([(1.6, y0, z0 + 1), (1.6, y1, z0 + 1), (1.6, y1, L - 1.4), (1.6, y0, L - 1.4)], ins, (1, 0, 0), 'plastic:dark')
    s.face([(W - 1.6, y0, z0 + 1), (W - 1.6, y1, z0 + 1), (W - 1.6, y1, L - 1.4), (W - 1.6, y0, L - 1.4)], ply, (-1, 0, 0), 'ply', cut=False, detail=.5)
    s.face([(1.6, y0, z0 + 1.6), (1.6, y1, z0 + 1.6), (W - 1.6, y1, z0 + 1.6), (W - 1.6, y0, z0 + 1.6)], ply, (0, 0, 1), 'ply', cut=False, detail=.5)
    s.face([(1.6, y0 + 1.6, z0 + 1), (W - 1.6, y0 + 1.6, z0 + 1), (W - 1.6, y0 + 1.6, L - 1.4), (1.6, y0 + 1.6, L - 1.4)], lambda p: grow(p, np.full_like(p.x, .5), DUST, 'd', .5), UP, 'wood', cut=False, detail=.6)
    s.face([(1.6, y1 - .4, z0 + 1), (W - 1.6, y1 - .4, z0 + 1), (W - 1.6, y1 - .4, L - 1.4), (1.6, y1 - .4, L - 1.4)], lambda p: p.fill('#4c4c46'), (0, -1, 0), 'plastic:dark', cut=False, detail=.25)
    f = y0 + 1.6
    tape = {'up': lambda p: patch(p, 0, p.h / 2 - 1.6, p.w, p.h / 2 + 1.6, 'sand', .1, .5), 'south': lambda p: (patch(p, p.w / 2 - 1.6, 0, p.w / 2 + 1.6, p.h * .3, 'sand', .1, .5), label(p, p.w * .58, p.h * .5, p.w * .9, p.h * .85, 'white', lines=3))}
    s.box((3, f, 60), (13, f + 9, 71), 'card', loose=True, on=tape, only=('up', 'south', 'east'))
    s.box((4, f + 9, 61), (12.4, f + 16, 69), 'card', loose=True, on=tape, only=('up', 'south', 'east'))
    with s.turned(('y', 24, (22, 0, 70))):
        s.box((17, f, 65.4), (26.6, f + 7, 74), 'card', loose=True, on=tape, skip=('down',))
    s.box((17, f, 50), (29, f + 14, 59), 'plastic:#5d7484', loose=True, on={'south': lambda p: (vent(p, 2, 3, p.w - 2, p.h - 3, 4), seam(p, 0, p.h / 2, p.w, p.h / 2, 1.4))}, only=('up', 'south', 'west'))
    # the roller door, stuck and out of true
    with s.turned(('z', -2.2, (4, 43, L))):
        s.face([(2.0, 27.2, L - .9), (2.0, 43.6, L - .9), (W - 1.6, 43.6, L - .9), (W - 1.6, 27.2, L - .9)], _shutter, (0, 0, 1), 'zinc', both=True, cut=False)
        s.box((2.0, 26, L - 1.3), (W - 1.6, 27.4, L - .5), 'steel', on={'south': lambda p: (panel(p, p.w * .42, .6, p.w * .58, 2.4, 'dark', .1),)})
    s.rim([(.4, y, z) for z, y in tear], [(1.6, y, z) for z, y in tear], '#7d7a6c')
    # the sheet that has torn loose
    s.quad([(.3, 37.6, 77.4), (.3, 32, 78.4), (-3.4, 30.4, 78.8), (-2.6, 34.6, 78.2)], 'zinc', both=True)
    # chassis
    s.body((4, 7, 29), (W - 4, y0, L - 1))
    for x in (7, W - 9.4):
        s.box((x, 7, 28.6), (x + 2.4, y0 - .6, L - 1), 'iron', only=('west', 'east', 'down', 'south'))
    s.box((1.4, 4.6, 33), (8, 10.6, 46), 'iron', skip=('up',), on={'west': lambda p: (seam(p, 6, 0, 6, p.h), seam(p, 20, 0, 20, p.h), weep(p, (6, 20), 0, (6, 11)))})
    s.cyl('z', (W - 5, 7.6), 3.0, 33, 46, 'zinc', sides=6, on=lambda p: (seam(p, 0, 6, p.around, 6), weep(p, (12, 30), 4, (6, 14))))
    for x in (.8, W - .8):
        s.face([(x, 4.4, 47.4), (x, y0 - .6, 47.4), (x, y0 - .6, 54.8), (x, 4.4, 54.8)], _guard, (-1, 0, 0), 'zinc', both=True, cut=False)
    hub = steel_hub('#8b8e88', 8, '#6e716c', .65)
    for x, way in ((X0, -1), (X1, 1)):
        s.well(x - way * 7, x, A - 7.6, A + 7.6, 4, 13.2)
        s.wheel(x - way * 6, x - way * .6, A, R, hub, 1.7 if way < 0 else 0, 12)
        s.wheel(x - way * 9, x + way * .4, B, R, steel_hub('#7d807a', 8, '#5d605b', .8), 1.5 if way > 0 else 0, 12)
        s.face([(x - way * 9, 2, B + 7.6), (x - way * 9, y0, B + 7.6), (x + way * .2, y0, B + 7.6), (x + way * .2, 2, B + 7.6)], lambda p: weep(p, (4, 12), 0, (4, 9), strength=.4), (0, 0, 1), 'rubber', both=True)
    s.box((9, 4.8, B - 1), (W - 9, 7, B + 1), 'iron', skip=('west', 'east'))
    # the tail: guard, lamps, plate
    with s.turned(('z', 4, (4, 6, L))):
        s.box((1.6, 4.4, L - 2), (W - 1.6, 6.8, L - .6), 'steel', on={'south': lambda p: stripes(p, 0, 0, p.w, p.h, 'white', 'red', 12, worn=.5)})
    for x in (7.2, W - 9.6):
        s.box((x, 6, L - 2.4), (x + 2.4, y0 - .8, L - 1.6), 'iron', skip=('up', 'north'))
    for x in (1.2, W - 6.4):
        s.box((x, 8, L - 1.8), (x + 5.2, 10.4, L - .8), 'plastic:#7d3a30', skip=('north',), on={'south': lambda p, x=x: (p.lay('#b77b46', p.box(*((0, 0, 3.4, 9) if x < 9 else (p.w - 3.4, 0, p.w, 9)), .2) * .8), p.lay('#b9b6a6', p.box(*((3.4, 0, 5.6, 9) if x < 9 else (p.w - 5.6, 0, p.w - 3.4, 9)), .2) * .7), frame(p, .3, .3, p.w - .3, p.h - .3))})
    s.plate([(12.6, 7.2, L - 1), (12.6, 10.4, L - 1), (19.4, 10.4, L - 1), (19.4, 7.2, L - 1)], (0, 0, 1), '汐見 100', 'か 30-51', **GREEN_PLATE)
    s.silt(-.6, 66, 12, 20); s.silt(W + .4, 20, 11, 18, .3)
    for x, z, h, w, t in ((-1.0, 70.5, 11, 10, 60), (-1.8, 64.4, 6, 8, 95), (-1.2, 40, 8, 10, 80), (-1.2, 24, 5, 7, 95), (W + .8, 24, 9, 9, 100), (W + 1.2, 6, 5, 7, 60), (W + .8, 72, 7, 9, 50), (23, L + 1.4, 7, 9, 5)):
        s.tuft(x, z, h, w, t)
    s.verge((3, -1.2), (22, -1.1), 3); s.verge((W - 1, 28), (W - 1, 50), 3.4)


def creeper(s: Wreck, view: str, *strands, key: str = 'v') -> Skin:
    """Ivy by itself, to hang before posts and rails: a side's picture with nothing on it but the strands (root, to, n, spread, wide)."""
    look = Skin(s.name + ' creeper' + key, view, s.size)
    look.fill('#4b4030')
    was = look.lab.copy()
    for i, (root, to, n, spread, wide) in enumerate(strands):
        ivy(look, root, to, (key, i), n, spread, wide)
    look.alpha = (np.abs(look.lab - was).max(-1) > 1e-4).astype(look.alpha.dtype)
    return look


@makes('forklift_wreck')
def forklift_wreck(k):
    """A counterbalance truck from the port, its mast sagging and its engine open: 2 x 2 x 3."""
    s = Wreck('forklift_wreck', (32, 31, 47), cuts=((), (32,)))
    _forklift(s)
    k.big('forklift_wreck', (2, 2, 3), s)


def _forklift(s):
    colour, X0, X1 = '#93825a', 5, 27
    A, B, R, Q = 22.6, 40.2, 5.7, 4.5
    hood = [(28.4, 8.0), (27.6, 14.8), (29.4, 17.0), (38.2, 17.2)]
    mass = [(38.2, 18.8), (43.6, 18.2), (46.4, 14.4), (46.0, 5.6), (44.0, 4.2)]
    bay = [(30.0, 15.4), (37.2, 15.4), (37.2, 9.8), (30.6, 9.8)]
    engine = 'right'

    def side(p):
        X, y = p.X, p.Y
        coat(p, colour, 'b', 1.2)
        p.lift(-step(p.y, y(9.6), y(8.8)) * .1)
        p.line([(38.2, 19), (38.2, 4)], 1.5, .24)
        p.line([(28, 9.2), (38.2, 9.2)], 1, .18)
        if p.view == engine:                                            # the panel is gone
            p.lay('#3a3a35', step(p.far(bay, True), .9, .5) * .8)
            p.hole(bay, .4)
        else:
            p.line(bay, 1, .2, True)
            vent(p, *p.R(31.6, 14.4, 36, 11.2), 2.2)
        # a black flash with the maker's plate over it, half worn away
        p.lay('#3a3c39', p.area([(39, 14.8), (45.4, 14.8), (45.8, 13.4), (39, 13.4)], .1) * (1 - p.patches(.3, 8, 'worn', edge=.1) * .9) * .85)
        w = np.maximum(p.near([(38.2, 18), (38.2, 12)], 1.4) * .74, p.near([(28.6, 8.6), (45.6, 5)], 3.2) * .95)
        w = np.maximum(w, np.maximum(p.near([(29, 17), (38, 17)], 1.6) * .8, p.near([(43.8, 18), (46.4, 14)], 1.8) * .85))
        w = np.maximum(w, p.near([(18, 6), (28, 6)], 3) * .9)
        wash(p, ((33.6, 16.2, 3), (41.4, 17, 4), (44.6, 9, 3.4)) if p.view == 'left' else ((29.6, 14, 2.6), (42.6, 15, 4), (40, 7, 3)), 'w' + p.view, .5)
        rust(p, w, 'l' if p.view == 'left' else 'r', .55, 8)
        weep(p, [X(v) for v in (29.4, 33, 36.6, 40, 43)], y(16.6), (6, 17), (.8, 2.2), strength=.5)
        splash(p, 9, 3)
        for k in range(3):
            scratch(p, X(39 + k * 1.3), y(8.6 + k * .5), X(45), y(10 + k * .6), '#77786f', .7, .6)
        p.lay('#1f2020', p.near([(33, 9), (34, 4)], 4) * p.patches(.55, 7, 'oil', edge=.3) * .6)

    def back(p):
        X, Y = p.X, p.Y
        coat(p, colour, 'bb', 1.2)
        p.lift(-p.box(*p.R(8.6, 14.6, 23.4, 9.4), .8) * .07)
        vent(p, *p.R(9.6, 13.8, 22.4, 10.2), 3)
        stripes(p, *p.R(4, 8.2, 28, 5.8), '#948351', '#30322f', 13, 1, .45)
        rust(p, np.maximum(p.near([(4, 5.4), (28, 5.4)], 3.4) * .95, p.near([(4, 17.6), (28, 17.6)], 2) * .85), 'b', .6, 8)
        wash(p, ((8, 16, 4), (24, 15.4, 3.6), (15, 9, 3.4)), 'w', .5)
        weep(p, [X(v) for v in (6, 9.5, 14, 19, 22.6, 26)], Y(16.6), (6, 18), (1, 2.6), strength=.4)
        dent(p, X(22), Y(7), 7, .13)

    def top(p):
        coat(p, colour, 'bt', 1.6)
        rust(p, np.maximum(p.near([(5, 29), (5, 46), (27, 46), (27, 29)], 2) * .8, p.near([(16, 43)], 5) * .8), 't', .55, 8)
        grow(p, p.near([(7, 40), (9, 45)], 6) * .9, key='m')
        grow(p, np.full_like(p.x, .5), DUST, 'd', .45)

    for v, fn in (('left', side), ('right', side), ('back', back), ('top', top)):
        s.skin(v, fn)
    for path, a, b, d, looks in ((hood, X0, X1, (.6, .5, .5), ('left', 'top', 'top')), (mass, X0 - .8, X1 + .8, (.3, .5, .5, .3), ('top', 'back', 'back', 'back'))):
        for x, way in ((a, -1), (b, 1)):
            foot = [(path[-1][0], 8.0)] if path is hood else [(38.2, 4.2)]
            s.face([(x, y, z) for z, y in path + foot], 'left' if way < 0 else 'right', (way, 0, 0))
        s.ring(path, d, a, b, 1.6, looks)
    x0, x1 = X0 - .8, X1 + .8
    s.face([(x0, 4.2, 38.2), (x0, 18.8, 38.2), (x1, 18.8, 38.2), (x1, 4.2, 38.2)], 'back', (0, 0, -1), lift=-.05)
    # the engine in its bay: a floor, the wall towards the driver, the hood's own underside
    dark = lambda p: (p.fill('#2f2e27'), p.lift((p.cloud(5, 'bay', octaves=3) - .5) * .1))
    for q, o in (([(X1 - 5, 9.0, 29.4), (X1 - 5, 9.0, 38.1), (X1 - .4, 9.0, 38.1), (X1 - .4, 9.0, 29.4)], UP), ([(X1 - 5, 9, 29.4), (X1 - 5, 16, 29.4), (X1 - .4, 16, 29.4), (X1 - .4, 9, 29.4)], (0, 0, 1)), ([(X1 - 5, 15.9, 29.4), (X1 - 5, 15.9, 38.1), (X1 - .4, 15.9, 38.1), (X1 - .4, 15.9, 29.4)], (0, -1, 0))):
        s.face(q, dark, o, 'iron', cut=False, detail=.5)
    s.face([(X1 - 5, 9, 29), (X1 - 5, 16, 29), (X1 - 5, 16, 38), (X1 - 5, 9, 38)], lambda p: p.fill('#24251f'), (1, 0, 0), 'iron', cut=False)
    s.box((X1 - 4.6, 9.4, 31), (X1 - 1.4, 13.0, 36.4), 'iron', only=('east', 'up', 'north', 'south'), on={'east': lambda p: (ribs(p, 3, 1.2, 'x'), rust(p, step(p.y, p.h * .5, p.h) * .9, 'e', .5, 6), bolts(p, 1.2))})
    s.cyl('x', (13.6, 32.6), 1.2, X1 - 3.4, X1 - .9, 'paint:#7a4336', sides=6)
    s.tube([(X1 - 1.6, 11.4, 35.8), (X1 - .7, 12.6, 36.4), (X1 - .5, 9, 36.6), (X1 + .5, 5.4, 36), (X1 + .8, 3.6, 35.2)], .28, 'rubber', sides=3, ends=False)
    # chassis, step, floor, cowl
    s.box((X0, 4.2, 17), (X1, 8.0, 38.2), f'paint:{colour}', skip=('up', 'south'), on={'west': lambda p: _sill(p), 'east': lambda p: _sill(p), 'north': lambda p: rust(p, step(p.y, 0, p.h) * .95, 'n', .5)})
    s.box((X0 - .6, 7.6, 24.4), (X1 + .6, 8.4, 28.6), 'steel', on={'up': lambda p: (treads(p), grow(p, np.full_like(p.x, .6), DUST, 'd', .5))}, skip=('south',))
    s.box((X0, 7.8, 20), (X1, 8.4, 24.4), 'steel', on={'up': treads}, only=('up',))
    s.box((X0 + .6, 8.0, 16.8), (X1 - .6, 17.4, 19.6), f'paint:{colour}', skip=('down',), on={'south': lambda p: (p.lay('#3c3e3b', p.box(3, 3, p.w - 3, p.h, .5)), rust(p, step(p.y, p.h * .5, p.h) * .8, 's', .5)), 'side': lambda p: rust(p, step(p.y, p.h * .62, p.h) * .9, 'c', .5)})
    with s.turned(('x', -28, (16, 17.4, 19.6))):
        s.box((X0 + 3, 16.2, 17.6), (X1 - 3, 18.4, 21.0), 'plastic:dark', skip=('down',), on={'up': _dials, 'south': lambda p: None})
    s.steering(16, 20.0, 22.4, 2.8, 38)
    for i, x in enumerate((20.4, 22, 23.6)):
        s.tube([(x, 17.6, 19), (x + .2, 21.2 - i * .5, 20.6 + (i == 1) * .8)], .22, 'steel', sides=3, ends=False)
        s.box((x - .3, 21 - i * .5, 20.2 + (i == 1) * .8), (x + .7, 22 - i * .5, 21.2 + (i == 1) * .8), 'plastic:black', skip=('down',))
    # the seat, torn; its back has given way
    torn = lambda p: (p.lay('#a99b78', p.patches(.26, 9, 'torn', edge=.08) * .95), p.lift(-p.patches(.26, 9, 'torn', edge=.02) * .03), seam(p, p.w / 2, 0, p.w / 2, p.h, 1, .1), grow(p, np.full_like(p.x, .42), DUST, 'd', .5))
    s.box((10.6, 17.6, 29.2), (21.4, 19.8, 37.2), 'vinyl:#3f4442', skip=('down',), on={'up': torn, 'north': torn})
    with s.turned(('x', -17, (16, 19, 36.8)), ('z', 3, (16, 19, 36))):
        s.box((11.0, 19.4, 35.8), (21.0, 26.6, 37.8), 'vinyl:#3f4442', skip=('down',), on={'north': torn, 'south': torn})
    # the guard over the driver's head
    g = 'paint:#3b3f3d'
    worn = ends('g', 8)
    for x in (X0 + 1.4, X1 - 1.4):
        s.tube([(x, 17.2, 18.4), (x, 29.4, 22.4)], .85, g)
        s.tube([(x, 17.8, 41.4), (x, 29.4, 38.6)], .85, g)
        s.box((x - .9, 29.0, 21.6), (x + .9, 30.8, 39.4), g, on=worn)
    for i, z in enumerate((21.8, 25.6, 29.4, 33.2, 37.9)):
        with s.turned(*([('z', 5, (X0 + 2, 30, z)), ('y', -7, (X0 + 2, 30, z))] if i == 2 else [])):
            s.box((X0 + 2.1, 29.3 - (i == 2) * .4, z), (X1 - 2.1, 30.5 - (i == 2) * .4, z + 1.3), g, skip=('west', 'east'), on=worn)
    s.cyl('y', (X1 - 3, 37.0), 1.2, 30.8, 32.0 - .4, 'plastic:#a3652f', sides=6, r2=.9)
    for x in (X0 - .6, X1 - 1.6):                                       # lamps on the front posts; one has lost its glass
        s.box((x, 22.2, 18.6), (x + 2.2, 24.4, 19.8), 'plastic:black', on={'north': lambda p, x=x: p.lay('#c6c5b4' if x > 9 else '#25292a', p.disc(p.w / 2, p.h / 2, p.w * .36) * .9)})

    # -- the mast, sagging forwards ----------------------------------------------------------------------------------
    m = 'paint:#4a4b44'
    rail = lambda p: (p.lift(-p.box(p.w * .3, 0, p.w * .7, p.h, .3) * .1), ends('m', 15, .98, .66)(p), p.lay('#24251f', p.box(p.w * .3, 0, p.w * .7, p.h * .72, .3) * p.patches(.6, 14, 'grease', edge=.5) * .55))
    with s.turned(('x', 3.5, (16, 5, 16.4))):
        for a, b in ((7.6, 9.8), (22.2, 24.4)):
            s.box((a, 2.0, 13.6), (b, 29.6, 16.4), m, on=rail)
        for a, b in ((9.9, 11.4), (20.6, 22.1)):
            s.box((a, 3.4, 13.0), (b, 28.6, 15.4), 'steel', on=rail, skip=('down',))
        for y in (3.0, 27.6):
            s.box((9.8, y, 15.0), (22.2, y + 1.8, 16.3), m, on=worn, skip=('west', 'east'))
        s.box((11.4, 16.4, 13.4), (20.6, 18.0, 14.6), 'steel', on=worn, skip=('west', 'east'))
        for x in (12.8, 19.2):                                          # lift rams, and the chains beside them
            s.cyl('y', (x, 14.4), .8, 3.4, 16.4, 'steel', sides=6, caps=(False, False))
        for x in (14.6, 16.6):
            s.face([(x, 6, 13.2), (x, 26.6, 13.2), (x + .9, 26.6, 13.2), (x + .9, 6, 13.2)], _chain, (0, 0, -1), 'iron', both=True, cut=False)
        # carriage, load guard and the forks; the left one has slipped down and out
        c = 'paint:#57574e'
        for y in (4.4, 9.0):
            s.box((6.4, y, 11.4), (25.6, y + 1.8, 12.9), c, on=worn)
        for x in (10.1, 20.9):
            s.box((x, 4.4, 12.7), (x + 1.0, 11, 13.2), c, only=('north', 'west', 'east', 'up'))
        for x in (6.6, 24.6):
            s.box((x, 10.8, 11.8), (x + .9, 20.6, 12.7), c, on=worn, skip=('down', 'up'))
        s.box((6.5, 20.5, 11.7), (25.6, 21.5, 12.8), c, on=worn)
        for x in (11.2, 15.6, 20.0):
            s.box((x, 10.8, 12.0), (x + .8, 20.6, 12.6), c, skip=('down', 'up'), on=worn)
    def tip(p):                                                         # forged: brown all over, bright where pallets have slid
        p.fill('#5b5048')
        p.lift((p.cloud(6, 'forged', octaves=4) - .5) * .12)
        p.lay('#7a5236', step(p.cloud(9, 'fork', octaves=4), .46, .7) * .6)
        p.lay('#8b8b84', p.box(p.w * .16, 0, p.w * .84, p.h * .6, 2) * step(p.cloud(8, 'bright', octaves=3, stretch=3), .42, .62) * .5)
    for x, dy, turn in ((7.4, -.4, 0), (21.6, .9, 0)):
        with s.turned(('y', 4 if x < 9 else 0, (x + 1.5, 0, 11)), move=(0, dy, 0)):
            s.box((x, 2.0, 10.2), (x + 3, 10.4, 11.3), 'steel', on=tip, skip=('down',))
            s.box((x, .8, 3), (x + 3, 2.0, 11.3), 'steel', on=tip, skip=('north',))
            for q, o in (([(x, 2.0, 3), (x + 3, 2.0, 3), (x + 2.6, 1.2, .2), (x + .4, 1.2, .2)], UP), ([(x, .8, 3), (x + 3, .8, 3), (x + 2.6, .8, .2), (x + .4, .8, .2)], (0, -1, 0)), ([(x + .4, .8, .2), (x + .4, 1.2, .2), (x + 2.6, 1.2, .2), (x + 2.6, .8, .2)], (0, 0, -1)),
                         ([(x, .8, 3), (x, 2.0, 3), (x + .4, 1.2, .2), (x + .4, .8, .2)], (-1, 0, 0)), ([(x + 3, .8, 3), (x + 3, 2.0, 3), (x + 2.6, 1.2, .2), (x + 2.6, .8, .2)], (1, 0, 0))):
                s.face(q, tip, o, 'steel', cut=False)
    s.tube([(20.2, 27, 16.6), (20.6, 21, 17.4), (22.4, 13, 17.4), (23.2, 10.4, 16.6)], .32, 'rubber', sides=3, ends=False)
    # wheels, mud guards
    hub = steel_hub('#8e7a45', 6, '#6c6552', .7)
    s.body((X0, 4, 17), (X1, 8, 44))
    for x, way in ((2, -1), (30, 1)):
        s.wheel(x - way * 5.2, x, A, R, hub, 1.5 if way < 0 else 0, 10)
        s.wheel(x - way * 5.4, x - way * 1.4, B, Q, hub, 0, 10, turn=14)
        a, b = sorted((x, X0 if way < 0 else X1))
        for (z0, y0), (z1, y1) in (((16.4, 9.0), (18.6, 12.4)), ((18.6, 12.4), (26.2, 12.4)), ((26.2, 12.4), (28.0, 9.4))):
            s.face([(a, y0, z0), (a, y1, z1), (b, y1, z1), (b, y0, z0)], lambda p: (coat(p, colour, 'g'), rust(p, np.maximum(step(p.y, 4, 0), step(p.h - p.y, 4, 0)) * .8, 'gd', .5, 8)), (0, abs(z1 - z0), (y0 - y1) * (1 if z1 > z0 else -1) if y0 != y1 else 0), both=True, cut=False)
            s.face([(x, y0 - 1.1, z0), (x, y0, z0), (x, y1, z1), (x, y1 - 1.1, z1)], lambda p: (coat(p, colour, 'g2'), rust(p, step(p.y, 0, p.h) * .8, 'lip', .5, 8)), (way, 0, 0), both=True, cut=False)
    # oil, and what has come up round it
    s.face([(17, .06, 27), (31, .06, 27), (31, .06, 41), (17, .06, 41)], _oil, UP, 'plastic:black', cut=False, shade=False)
    s.face([(X0 - .1, 17, 16), (X0 - .1, 31, 16), (X0 - .1, 31, 44), (X0 - .1, 17, 44)], creeper(s, 'left', ((41, 17), (39, 31), 3, 1.0, 1.0), ((39, 30.4), (25, 30.4), 3, .8, 1.0)), (-1, 0, 0), 'leaf', both=True, cut=False)
    s.silt(1.4, 34, 11, 20); s.silt(29.6, 43, 11, 12, .2)
    for x, z, h, w, t in ((.6, 30.4, 7, 8, 85), (1.0, 35.4, 10, 9, 60), (3.2, 45.6, 7, 8, 40), (29.8, 45, 9, 9, 120), (30.8, 34.6, 5, 7, 90), (14.4, 9.4, 5, 7, 20)):
        s.tuft(x, z, h, w, t)
    s.verge((8, 46.6), (24, 46.4), 3.4)


def _sill(p: Paint) -> None:
    rust(p, step(p.y, 0, p.h) * .9, 'sill', .6, 8)


def ends(key: str = 'e', deep: float = 9, foot: float = .98, head: float = .8, film: float = .22, much: float = .5):
    """How a member of a frame rusts: from the welds at its ends, its foot most, with a brown film along the rest."""
    def on(p: Paint) -> None:
        along = p.w >= p.h
        t, end = (p.x, p.w) if along else (p.y, p.h)
        p.lay('#6d4d38', step(p.cloud(14, 'film', key, octaves=4, stretch=.4 if along else 2.5), .35, .8) * film * 2)
        rust(p, np.maximum(step(t, deep, 0) * (foot if along else head), step(end - t, deep, 0) * foot), key, much, 7)
        if along and p.h < 6:
            p.lift(step(p.y, 1.4, .4) * .05)                            # worn bright, dusty, on its upper edge
    return on


def treads(p: Paint) -> None:
    """Chequer plate."""
    u, v = (p.x + p.y) % 4, (p.x - p.y) % 4
    p.emboss(np.clip(step(np.abs(u - 2), .7, .3) * step(p.x // 4 % 2, .4, .6) + step(np.abs(v - 2), .7, .3) * step(p.x // 4 % 2, .6, .4), 0, 1), .05, .06)
    rust(p, np.full_like(p.x, .42), 'tread', .5, 9)


def _dials(p: Paint) -> None:
    for x, r in ((p.w * .3, 2.6), (p.w * .52, 1.7), (p.w * .68, 1.7)):
        p.lay('#1c1f20', p.disc(x, p.h * .5, r + .5))
        p.lay('#a9aa9c', p.disc(x, p.h * .5, r) * .8)
        p.lay('#1c1f20', p.draw(lambda d, at: d.line([at(x, p.h * .5), at(x + r * .7, p.h * .5 - r * .5)], fill=255, width=2)))
    grow(p, np.full_like(p.x, .5), DUST, 'd', .5)


def _chain(p: Paint) -> None:
    p.lift(p.every(2.4, 1.2, 'y') * .14)
    p.cut(step(p.every(2.4, .5, 'y'), .5, .6) * (1 - p.box(p.w * .3, 0, p.w * .7, p.h, .1)))


def _oil(p: Paint) -> None:
    """A pool that has soaked in: black in the middle, brown at the edge."""
    d = np.hypot(p.x / p.w - .5, p.y / p.h - .5) * 2
    f = d + (p.cloud(9, 'oil', octaves=4) - .5) * .9
    p.fill('#35322b')
    p.lay('#191a1b', step(f, .62, .4))
    p.lay('#4b5658', step(np.abs(f - .35), .05, .02) * .3)
    p.cut(step(f, .72, .74))


@makes('fishing_skiff_wreck')
def fishing_skiff_wreck(k):
    """A plank-built fishing boat that has lain on the shore for years, leaning on its bilge: 2 x 2 x 4."""
    s = Wreck('fishing_skiff_wreck', (32, 32, 64), cuts=((), (32,)))
    _skiff(s)
    k.big('fishing_skiff_wreck', (2, 2, 4), s)


WOOD = Tone('#4c463b', '#6f675a', '#8f8776', '#aba493', '#c0baa9')


def _boat_planks(p: Skin, y0: float, y1: float, n: int, key: str) -> None:
    """Strakes that run up with the sheer: each laps over the one below it."""
    lift_ = step(p.x, p.X(22), p.X(0)) ** 2 * 5.5
    y = (p.tall + M - p.y / 2) - lift_                                  # the height on a level boat
    f = (y - y0) / (y1 - y0) * n
    k = np.floor(f)
    f = (f - k) * (y1 - y0) / n * 2
    tone_ = np.zeros_like(p.x)
    r = p.rng('planks', key)
    for i in range(-3, n + 4):
        tone_ += (k == i) * r.normal(0, .025)
    p.lift(tone_)
    p.lift(-step(f, .9, .3) * .17 + step(np.abs(f - 1.3), .7, .2) * .06)
    for i in range(-2, n + 2):                                          # butts, and the nails by them
        for x in np.arange(6 + (i % 3) * 7.5, 64, 21):
            m = (k == i) * step(np.abs(p.x - p.X(x)), .6, .2)
            p.lift(-m * .14)
            for d in (-1.6, 1.6):
                q = (k == i) * step(np.hypot(p.x - p.X(x) - d, f - 3.2), .9, .4)
                p.lay('#6d4a33', q * .8)


def _skiff(s):
    # stations along it: z, half the beam at the rail, rail's height, half the beam at the chine, its height, the keel's height
    st = [(1.0, .5, 27.6, .4, 13.0, 7.0), (7.5, 6.0, 25.4, 3.4, 9.6, 2.6), (17, 10.6, 22.8, 7.4, 7.2, .8), (31, 13.2, 20.6, 10.4, 6.0, 0),
          (46, 13.4, 20.2, 11.0, 6.0, .2), (60, 12.2, 21.0, 10.0, 6.8, 1.4)]
    C = 16
    white, band, red = '#b3b3a7', '#53777c', '#7a4a40'
    hole = [(38.0, 15.2), (40.0, 17.4), (43.8, 16.8), (46.6, 17.6), (49.6, 15.4), (48.4, 13.6), (44.6, 12.6), (41, 13.4)]

    def side(p):
        left = p.view == 'left'
        X, Y = p.X, p.Y
        p.fill(WOOD, .5)
        grain = p.cloud(5, 'grain', octaves=5, stretch=.12)
        p.lift((grain - .5) * .22)
        wood = p.lab.copy()
        coat(p, white, 'hull', .3)
        lift_ = step(p.x, X(22), X(0)) ** 2 * 5.5
        y = (p.tall + M - p.y / 2) - lift_
        soft = (p.cloud(12, 'edge', octaves=3) - .5) * .3
        p.lay(tone(band), step(y, 10.8 + soft, 11.1 + soft) * step(y, 13.7 + soft, 13.4 + soft) * .95)
        p.lay(tone(red), step(y, 9.4 + soft, 9.1 + soft) * .95)
        # paint that has come off: most where the sun and the shingle are, along the planks
        n = p.cloud(11, 'peel', octaves=5, stretch=.36, rough=.62)
        where = .16 + .2 * step(y, 17, 20) + .22 * step(y, 9, 4) + .16 * p.near([(1, 24), (12, 14)], 9)
        if not left:
            where = where + .3 * p.near(hole, 9, True)
        bare = step(n * .8 + where, .74, .78)
        p.lift(np.clip(p.shift(bare, -.7, -.7) - bare, 0, 1) * .09 - np.clip(p.shift(bare, .7, .7) - bare, 0, 1) * .07)
        p.lab = p.lab * (1 - bare[..., None]) + wood * bare[..., None]
        _boat_planks(p, 5.0, 21.4, 5, 'l' if left else 'r')
        # the tide's mark: weed below, a green line where it stopped
        weed = p.cloud(6, 'weed', octaves=5)
        p.lay('#4d5638', step(weed * .7 + step(y, 10.4, 6) * .5, .5, .74) * .72)
        p.lay('#6f7a4a', step(np.abs(y - 10.2 + (weed - .5) * 1.6), .9, .3) * .5)
        p.lay('#c0bba6', step(p.cloud(2.4, 'shells', octaves=2), .74, .8) * step(y, 8, 5) * .7)
        weep(p, [X(v) for v in (9, 16, 25, 33, 52, 57)], Y(19.4), (6, 18), (.8, 2.2), strength=.5)
        words(p, '汐丸', X(26), Y(19.7), 12, '#2f4247', not left, worn=.08, strength=.95, gap=3)
        words(p, 'KN3-20471', X(48.4), Y(18.6), 7.6, '#2f4247', not left, worn=.08, strength=.92, bold=False)
        if left:
            ivy(p, (57, 3), (59, 15), 'l', 5, 3, 1.7)
            crack = [(27, 12.6), (30.6, 12.9), (32, 12.3), (36.4, 12.6)]
            p.line(crack, 1.6, .34)
        else:
            p.lay('#8d8676', step(p.far(hole, True), 1.0, .5) * .8)
            p.hole(hole, 0)

    def back(p):
        X, Y = p.X, p.Y
        p.fill(WOOD, .5)
        p.lift((p.cloud(5, 'grain', octaves=5, stretch=.12) - .5) * .22)
        wood = p.lab.copy()
        coat(p, white, 'tr', .3)
        p.lay(tone(band), p.box(0, Y(13.7), p.w, Y(10.8), .4) * .95)
        p.lay(tone(red), p.box(0, Y(9.4), p.w, p.h, .4) * .95)
        bare = step(p.cloud(11, 'peel', octaves=5, stretch=.36, rough=.62) * .8 + .22, .74, .78)
        p.lift(np.clip(p.shift(bare, -.7, -.7) - bare, 0, 1) * .09)
        p.lab = p.lab * (1 - bare[..., None]) + wood * bare[..., None]
        for v in (8, 12.4, 16.6):
            p.line([(0, v), (32, v)], .9, .18)
        weed = p.cloud(6, 'weed', octaves=5)
        p.lay('#4d5638', step(weed * .7 + step(p.y, Y(10.4), Y(6)) * .5, .5, .74) * .72)
        weep(p, [X(v) for v in (8, 12.6, 19.4, 24)], Y(18), (6, 20), (1, 2.4), strength=.55)

    def inside(p):
        p.fill(WOOD, .38)
        p.lift((p.cloud(5, 'grain in', octaves=5, stretch=.12) - .5) * .2)
        _boat_planks(p, 5.0, 21.4, 5, 'in' + p.view)
        p.lay('#3b392f', step(p.y, p.Y(13), p.Y(5)) * .55)
        grow(p, step(p.y, p.Y(15), p.Y(7)) * .8, key='m', strength=.7)
        p.lay('#8a9a98', step(p.cloud(12, 'old paint', octaves=5, stretch=.4), .62, .68) * .25)

    s.skin('left', side); s.skin('right', side); s.skin('back', back)
    ins = {}
    for v in ('left', 'right'):
        ins[v] = Skin(s.name + ' inside', v, s.size)
        inside(ins[v])
        ins[v].alpha = s.skin(v).alpha
    with s.turned(('z', -6.5, (C + 8, 1.0, 32)), ('x', .8, (C, 0, 60)), move=(0, .3, 0)):
        _hull(s, st, C, ins)
        _fit_out(s, st, C)
    # it lies in its own drift: sand and weed along the low side, grass in that
    s.silt(6, 50, 12, 24, .7); s.silt(27, 24, 10, 26, .3)
    for x, z, h, w, t in ((4.6, 41, 8, 8, 80), (5.4, 47.6, 11, 9, 60), (3.6, 53.6, 9, 9, 100), (6.6, 60.4, 6, 8, 40), (27, 15.6, 6, 8, 100), (28.4, 28.4, 9, 9, 85), (29.6, 34, 6, 8, 60), (13, 4.4, 5, 7, 10)):
        s.tuft(x, z, h, w, t, dry=.4)
    s.verge((7.4, 14), (4.6, 36), 3.6, .5); s.verge((28.6, 38), (28, 58), 3.4, .5)


def _hull(s, st, C, ins):
    def tri(q, *a, **kw):
        """A piece with four corners, as one if it is flat and as two if not."""
        q = [np.array(v, float) for v in q]
        n = np.cross(q[1] - q[0], q[3] - q[0])
        if abs((q[2] - q[0]) @ n) / np.linalg.norm(n) < .015:
            s.face(q, *a, **kw)
        else:
            s.face([q[0], q[1], q[2]], *a, **kw)
            s.face([q[0], q[2], q[3]], *a, **kw)
    t = .9                                                              # the planking's thickness
    for way, view in ((-1, 'left'), (1, 'right')):
        for (z0, a0, h0, b0, c0, k0), (z1, a1, h1, b1, c1, k1) in zip(st, st[1:]):
            P = lambda b, y, z, inn=0: (C + way * max(b - inn, .12), y, z)
            tri([P(a0, h0, z0), P(b0, c0, z0), P(b1, c1, z1), P(a1, h1, z1)], view, (way, 0, -.1), 'wood')
            tri([P(b0, c0, z0), (C, k0, z0), (C, k1, z1), P(b1, c1, z1)], view, (way, -1, 0), 'wood', lift=-.05)
            if z0 > 5:
                tri([P(a0, h0, z0, t), P(b0, c0 + .4, z0, t), P(b1, c1 + .4, z1, t), P(a1, h1, z1, t)], ins[view], (-way, 0, 0), 'wood')
            # the rail along the top
            r = .7
            top = [(C + way * (a0 + r), h0 + .1, z0), (C + way * (a1 + r), h1 + .1, z1), (C + way * max(a1 - 1.7, .1), h1 + .1, z1), (C + way * max(a0 - 1.7, .1), h0 + .1, z0)]
            low = lambda q: (q[0], q[1] - 1.5, q[2])
            for q, o in ((top, UP), ([top[0], top[1], low(top[1]), low(top[0])], (way, 0, 0)), ([top[3], top[2], low(top[2]), low(top[3])], (-way, 0, 0))):
                tri(q, _rail, o, 'wood', cut=False)
    # stem and keel
    z, a, h, b, c, k = st[0]
    stem = [(-.9, h + 2.0), (1.6, h + 2.0), (2.4, c), (4.6, k), (4.4, k - 1.8), (2.0, k + .4), (.2, c - 1), (-.6, h - 6)]
    for x, way in ((C - .8, -1), (C + .8, 1)):
        s.face([(x, y, w) for w, y in stem], _rail, (way, 0, 0), 'wood', cut=False)
    for (w0, y0), (w1, y1) in zip(stem, stem[1:] + stem[:1]):
        s.face([(C - .8, y0, w0), (C - .8, y1, w1), (C + .8, y1, w1), (C + .8, y0, w0)], _rail, (0, w1 - w0, -(y1 - y0)), 'wood', cut=False)
    keel = [(4.4, k - 1.8)] + [(v[0], v[5] - .9) for v in st[1:]]
    s.face([(C - .8, keel[0][1], keel[0][0]), (C - .8, keel[1][1], keel[1][0]), (C + .8, keel[1][1], keel[1][0]), (C + .8, keel[0][1], keel[0][0])], _rail, (0, -1, -1), 'wood', cut=False)
    for (w0, y0), (w1, y1) in zip(keel, keel[1:]):
        for x, way in ((C - .7, -1), (C + .7, 1)):
            s.face([(x, y0, w0), (x, y1, w1), (x, y1 + 1.6, w1), (x, y0 + 1.6, w0)], _rail, (way, 0, 0), 'wood', cut=False)
    # transom
    z, a, h, b, c, k = st[-1]
    out = [(C - a, h, z), (C - b, c, z), (C, k, z), (C + b, c, z), (C + a, h, z), (C + 4.6, h, z), (C + 3.8, h - 3, z), (C - 3.8, h - 3, z), (C - 4.6, h, z)]
    s.face(out, 'back', (0, 0, 1), 'wood')
    s.face([(x, max(y, c + .4), z - 1.4) for x, y, z in out if y > k + .1], lambda p: (p.fill(WOOD, .36), p.lift((p.cloud(5, 'g', octaves=5, stretch=.12) - .5) * .2), grow(p, step(p.y, p.h * .5, p.h) * .8, key='m')), (0, 0, -1), 'wood', cut=False)
    for x0, y0, x1, y1 in ((-a, h, -4.6, h), (-4.6, h, -3.8, h - 3), (-3.8, h - 3, 3.8, h - 3), (3.8, h - 3, 4.6, h), (4.6, h, a, h)):
        s.face([(C + x0, y0, z), (C + x1, y1, z), (C + x1, y1, z - 1.4), (C + x0, y0, z - 1.4)], _rail, (-(y1 - y0), x1 - x0, 0), 'wood', cut=False)
    s.body((C - 5, 4, 14), (C + 5, 7, 57))


def _rail(p: Paint) -> None:
    """Bleached wood, split along its grain, flecks of the old varnish left."""
    along = p.w >= p.h
    p.lay(WOOD, np.ones_like(p.x), np.clip(.6 + (p.cloud(4, 'rail', octaves=5, stretch=.12 if along else 8) - .5) * .7, 0, 1))
    v, end = (p.y, p.h) if along else (p.x, p.w)
    for at_ in (.36, .7):                                               # two splits that come and go
        if end > 2:
            p.lift(-step(np.abs(v - end * at_ - (p.cloud(16, 'way', at_, octaves=2) - .5) * 1.6), .7, .2) * step(p.cloud(12, 'split', at_, octaves=2, stretch=.3 if along else 3), .5, .62) * .2)
    p.lay('#6f5337', p.patches(.18, 9, 'varnish', edge=.2) * .35)
    n = p.cloud(9, 'm', octaves=5)
    p.lay('#5d6640', step(n, .62, .76) * .5)


def _fit_out(s, st, C):
    at = lambda z: [np.interp(z, [v[0] for v in st], [v[i] for v in st]) for i in range(6)]
    # a floor of loose boards over the bilge, one gone, with what water left there
    floor = 7.4

    def boards(p):
        p.fill(WOOD, .4)
        for i in range(1, 6):
            x = p.w * i / 6
            p.lift(-step(np.abs(p.x - x), .8, .3) * .3)
        p.lift((p.cloud(5, 'gr', octaves=5, stretch=8) - .5) * .18)
        grow(p, step(p.cloud(14, 'silt', octaves=4), .42, .62), DUST, 'silt', .7)
        grow(p, step(p.x, p.w * .4, 0) * .9, key='m')
        gone = p.box(p.w * 3 / 6 + .5, p.h * .42, p.w * 4 / 6 - .5, p.h * .8, .1)
        p.lay('#1d1f1c', gone * .95)
    b = lambda z: max(at(z)[3] + .5 - .9, .2)
    zs = (10, 20, 32, 46, 58.6)
    q = [(C - b(z), floor, z) for z in zs] + [(C + b(z), floor, z) for z in zs[::-1]]
    s.face(q, boards, UP, 'wood', cut=False)
    # frames against the planking
    for z in (15.4, 24, 33.4, 42.6, 51.4):
        _, a, h, _, _, _ = at(z)
        bb, cc = at(z)[3], at(z)[4]
        for way in (-1, 1):
            o, i = [(C + way * (a - .8), h - 1), (C + way * (bb - .8), cc + 1)], [(C + way * (a - 2.2), h - 1), (C + way * (bb - 2.4), cc + 1)]
            for w, o_ in ((z - .6, (0, 0, -1)), (z + .6, (0, 0, 1))):
                s.face([(x, y, w) for x, y in o + i[::-1]], _rail, o_, 'wood', cut=False)
            s.face([(*i[0], z - .6), (*i[1], z - .6), (*i[1], z + .6), (*i[0], z + .6)], _rail, (-way, 0, 0), 'wood', cut=False)
    # the little deck at the bow with its bitt, a rope round it
    dz = [(z, max(at(z)[1] - .6, .15), at(z)[2] - 1.0) for z in (2.0, 7.5, 14.4)]
    s.face([(C - w, dz[2][2] + (z - dz[2][0]) * (dz[0][2] - dz[2][2]) / (dz[0][0] - dz[2][0]), z) for z, w, y in dz] + [(C + w, dz[2][2] + (z - dz[2][0]) * (dz[0][2] - dz[2][2]) / (dz[0][0] - dz[2][0]), z) for z, w, y in dz[::-1]], _deck, UP, 'wood', cut=False)
    w, y = dz[2][1], dz[2][2]
    s.face([(C - w, y, 14.4), (C + w, y, 14.4), (C + at(14.4)[3] - .6, floor, 14.4), (C - at(14.4)[3] + .6, floor, 14.4)], lambda p: (_deck(p), p.lay('#1c1f1d', p.box(p.w * .3, p.h * .3, p.w * .7, p.h * .86, .5) * .95), frame(p, p.w * .3 - 1.5, p.h * .3 - 1.5, p.w * .7 + 1.5, p.h * .86 + 1.5, 1.2)), (0, 0, 1), 'wood', cut=False)
    s.box((C - 1, 23, 8.4), (C + 1, 28.4, 10.4), 'wood', on=_rail, skip=('down',))
    s.box((C - 2.4, 26.4, 8.9), (C + 2.4, 27.4, 9.9), 'wood', on=_rail)
    s.cyl('y', (C, 9.4), 1.7, 24.0, 25.6, 'cloth:#8f8467', sides=6, on=lambda p: p.lift(p.every(1.6, .7, 'y') * -.12))
    s.tube([(C - 1.6, 24.6, 9.6), (C - 5, 24.9, 10.6), (C - 9.0, 23.8, 12), (C - 10.6, 17, 13), (C - 11.6, 9.4, 13.6)], .32, 'cloth:#8f8467', sides=3, ends=False)
    # thwarts: one whole, one broken through
    for z, broken in ((26.6, False), (45, True)):
        w, y = at(z)[1] - 1.4, 15.6
        if not broken:
            s.box((C - w, y, z), (C + w, y + 1.2, z + 5), 'wood', on=_deck)
        else:
            with s.turned(('z', -13, (C - w, y, z))):
                s.box((C - w, y, z), (C - .5, y + 1.1, z + 4.6), 'wood', on=_deck)
            with s.turned(('z', 24, (C + w, y, z)), ('y', 5, (C + w, y, z))):
                s.box((C + 3.2, y, z + .2), (C + w, y + 1.1, z + 4.6), 'wood', on=_deck)
    # a fish box, a heap of net with its floats, an oar
    with s.turned(('y', 14, (C - 4, 0, 38))):
        s.box((C - 9, floor, 34.4), (C - 1, floor + 4.6, 41.6), 'plastic:#5b7a80', loose=True, skip=('down', 'up'), on={'side': lambda p: (vent(p, 2, 2.6, p.w - 2, p.h - 2.4, 3), frame(p, .6, .6, p.w - .6, p.h - .6))})
        s.box((C - 8.4, floor, 35), (C - 1.6, floor + 1.4, 41), 'plastic:#46616a', only=('up',), on={'up': lambda p: grow(p, np.full_like(p.x, .75), DUST, 'd', .8)})
        for a_, b_, o in (((C - 8.4, 35), (C - 8.4, 41), (1, 0, 0)), ((C - 1.6, 35), (C - 1.6, 41), (-1, 0, 0)), ((C - 8.4, 35), (C - 1.6, 35), (0, 0, 1)), ((C - 8.4, 41), (C - 1.6, 41), (0, 0, -1))):
            s.face([(a_[0], floor + 1, a_[1]), (a_[0], floor + 4.6, a_[1]), (b_[0], floor + 4.6, b_[1]), (b_[0], floor + 1, b_[1])], lambda p: p.lift(-.06), o, 'plastic:#4f6b72', cut=False)
    net = lambda p: _net(p)
    top = (C + 4.4, floor + 4.2, 21.5)
    ring_ = [(C + 4.4 + math.cos(a) * r, floor + .1, 21.5 + math.sin(a) * r * .9) for a, r in zip(np.linspace(0, 2 * math.pi, 7)[:-1], (4.4, 5.2, 4.0, 5.0, 5.4, 4.6))]
    for a_, b_ in zip(ring_, ring_[1:] + ring_[:1]):
        m = np.array([(a_[0] + b_[0]) / 2 - top[0], 2, (a_[2] + b_[2]) / 2 - top[2]])
        s.face([top, a_, b_], net, m, 'cloth:#5e6a55', cut=False)
    for x, y, z in ((C + 1.6, floor + 2.4, 24.2), (C + 4.8, floor + 2.6, 23.0), (C + 3.4, floor + 3.6, 19.8)):
        s.cyl('x', (y, z), .95, x, x + 2.2, 'plastic:#a87445', sides=6)
    with s.turned(('y', 9, (C + 6, 0, 40)), ('x', -4, (C, 16, 40))):
        s.box((C + 5.0, 17.4, 24), (C + 5.8, 18.2, 52), 'wood', on=_rail)
        s.box((C + 4.2, 17.5, 52), (C + 6.6, 18.1, 60), 'wood', on=lambda p: (_rail(p), p.lay('#8a4c3f', p.patches(.6, 8, 'tip', edge=.1) * .6)))
    # the outboard, tilted, its cowl off to one side
    z = st[-1][0]
    with s.turned(('x', 14, (C, 19, z)), ('y', -12, (C, 0, z))):
        s.box((C - 2.2, 14.6, z + .1), (C + 2.2, 19.4, z + 2.4), 'paint:#4d5454', on=lambda p: rust(p, np.full_like(p.x, .5), 'm', .5, 6))
        s.box((C - 2.4, 18.2, z - 2.6), (C + 2.4, 19.6, z + .2), 'paint:#4d5454', skip=('down',))
        s.box((C - 1.1, 7.6, z + 1.6), (C + 1.1, 15, z + 4.2), 'paint:#6b7c80', on=lambda p: (rust(p, step(p.y, p.h * .3, p.h) * .9, 'leg', .5, 7), weep(p, (2, 4), 0, (4, 10))))
        s.box((C - 2.2, 7.0, z + 1.0), (C + 2.2, 7.6, z + 5.4), 'paint:#6b7c80')
        s.cyl('z', (C, 4.8), 1.1, z + 1.6, z + 4.6, 'paint:#5f6d70', sides=6)
        s.box((C - .5, 5.6, z + 1.8), (C + .5, 7.2, z + 4.4), 'paint:#5f6d70', skip=('up', 'down'))
        for i in range(3):
            with s.turned(('z', 120 * i + 20, (C, 4.8, z + 5))):
                s.face([(C - .9, 5.4, z + 4.8), (C - 1.3, 7.4, z + 4.8), (C + .9, 7.6, z + 4.8), (C + .9, 5.4, z + 4.8)], lambda p: rust(p, np.full_like(p.x, .5), 'pr', .5, 5), (0, 0, 1), 'steel', both=True, cut=False)
        # the engine's head: the cowl, faded, one side stove in
        cowl = lambda p: (p.lay('#a9aba0', p.box(0, p.h * .56, p.w, p.h * .72, .2) * (1 - p.patches(.3, 6, 'worn', edge=.1)) * .85), rust(p, step(p.y, p.h * .6, p.h) * .7, 'c', .5, 7), weep(p, (4, 9), p.h * .3, (3, 7)))
        s.box((C - 3.4, 19.6, z - 1.6), (C + 3.4, 24.4, z + 5.4), 'paint:#5a6b70', on=cowl, skip=('down', 'up'))
        a, b, c, d, e = 3.4, 2.4, 24.4, 26.2, .9
        s.face([(C - b, d, z - 1.6 + e), (C + b, d, z - 1.6 + e), (C + b, d, z + 5.4 - e), (C - b, d, z + 5.4 - e)], lambda p: (coat(p, '#5a6b70'), grow(p, np.full_like(p.x, .55), key='m')), UP, cut=False)
        for q, o in (([(C - a, c, z - 1.6), (C + a, c, z - 1.6), (C + b, d, z - 1.6 + e), (C - b, d, z - 1.6 + e)], (0, 1, -1)), ([(C - a, c, z + 5.4), (C + a, c, z + 5.4), (C + b, d, z + 5.4 - e), (C - b, d, z + 5.4 - e)], (0, 1, 1)),
                     ([(C - a, c, z - 1.6), (C - a, c, z + 5.4), (C - b, d, z + 5.4 - e), (C - b, d, z - 1.6 + e)], (-1, 1, 0)), ([(C + a, c, z - 1.6), (C + a, c, z + 5.4), (C + b, d, z + 5.4 - e), (C + b, d, z - 1.6 + e)], (1, 1, 0))):
            s.face(q, lambda p: coat(p, '#5a6b70'), o, cut=False)
        s.tube([(C - .5, 20.4, z - 1.4), (C - .9, 21.4, z - 6), (C - 1.1, 21.7, z - 9.6)], .5, 'plastic:black')


def _deck(p: Paint) -> None:
    _rail(p)
    along = p.w >= p.h
    n = max(2, round((p.h if along else p.w) / 6))
    for i in range(1, n):
        v = (p.h if along else p.w) * i / n
        p.lift(-step(np.abs((p.y if along else p.x) - v), .8, .3) * .2)
    grow(p, np.full_like(p.x, .4), DUST, 'd', .5)


def _net(p: Paint) -> None:
    """Folds of net."""
    u, v = (p.x + p.y) % 3.2, (p.x - p.y) % 3.2
    m = np.maximum(step(np.abs(u - 1.6), .75, .35), step(np.abs(v - 1.6), .75, .35))
    p.lift(m * .12 - .1)
    p.lift((p.cloud(7, 'fold', octaves=3) - .5) * .35)


# --- Big ones ---------------------------------------------------------------------------------------------------------


OLIVE = '#646850'


@makes('army_truck')
def army_truck(k):
    """A six-wheeled army truck, its canvas torn off the last bows: 3 x 3 x 7."""
    s = Wreck('army_truck', (48, 48, 112), cuts=((), (32, 64, 80, 96)), dim=.5)
    _army(s)
    k.big('army_truck', (3, 3, 7), s, shape=[(4, 0, 3, 44, 27, 34), (5, 27, 9, 43, 40, 34), (4, 11, 36, 44, 30, 110), (4, 30, 36, 44, 47, 82), (4, 0, 66, 44, 11, 104), (6, 4, 36, 42, 11, 66)])


def _army(s):
    X0, X1 = 5, 43
    A, B, D, R = 20.0, 76.0, 94.0, 8.3
    nose = [(4.4, 9.0), (3.6, 16.8), (9.8, 26.6)]
    screens = [[(8.2, 28.6), (9.0, 37.2), (23.0, 37.2), (23.0, 28.6)], [(25.0, 28.6), (25.0, 37.2), (39.0, 37.2), (39.8, 28.6)]]
    door_w = [(16.0, 28.4), (17.6, 36.8), (28.6, 36.8), (28.6, 28.4)]
    BZ0, BZ1, y0, y1 = 36.6, 109.6, 19.4, 26.4
    bows = (38.0, 53.0, 68.0, 82.6, 95.6, 108.4)

    def side(p):
        left = p.view == 'left'
        X, y = p.X, p.Y
        coat(p, OLIVE, 'c', .8)
        p.lay('#575b49', p.patches(.4, 40, 'faded', edge=.6) * .3)
        p.lift(p.box(0, y(26.8), p.w, y(26.0), .4) * .05)
        p.line([(14.0, 26.4), (13.0, 21), (15.6, 17.8)], 1.2, .2)
        p.line([(29.8, 38), (29.8, 11.6)], 1.2, .22)
        p.line([(14.6, 26.6), (16.6, 38)], 1, .16)
        p.lift(-p.box(*p.R(18, 24.4, 27.6, 20.4), .6) * .05)
        _handle(p, 28.4, 22.8, OLIVE)
        for yy in (24.4, 14.4):
            panel(p, *p.R(13.6, yy + .9, 15.0, yy - .9), OLIVE, .1)
        for v in (11, 14, 17):                                          # steps cut in below the door
            p.lift(-p.box(*p.R(29.9, v + 1.2, 33.4, v), .3) * .1)
        w = np.maximum(_arch_rust(p, (A,), 9.8, 8.0), p.near([(28, 11), (34, 11)], 4) * .95)
        w = np.maximum(w, np.maximum(p.near([(14, 27.4), (30, 27.4)], 1.6) * .75, p.near([(4, 9.4), (10, 9.4)], 2.6) * .9))
        w = np.maximum(w, p.near([(29.8, 36), (29.8, 12)], 1.5) * .66)
        rust(p, w, 'l' if left else 'r', .5)
        weep(p, [X(v) for v in (15, 19, 23, 27, 31)], y(27), (6, 20), (.8, 2.4), strength=.45)
        splash(p, 15, 6)
        if left:
            ivy(p, (31, 9), (22, 27), 'l', 5, 4, 1.7)
        else:
            dent(p, X(23), y(18), 9, .1)
        arches(p, (A,), 9.8, 8.0)
        window(p, door_w, gone=True)

    def front(p):
        X, Y = p.X, p.Y
        coat(p, OLIVE, 'f', .8)
        p.lift(-step(p.y, Y(17.4), Y(16.6)) * .06)
        q = [(14.4, 21.4), (33.6, 21.4), (33.6, 11.4), (14.4, 11.4)]
        p.lift(step(p.far(q, True), .9, .4) * .06)
        p.lay('#262a26', p.area([(15.2, 20.8), (32.8, 20.8), (32.8, 12), (15.2, 12)], .4))
        for v in (20, 18.6, 17.2, 15.8, 14.4, 13.0):
            p.lay(tone(OLIVE), p.box(*p.R(15.2, v + .42, 32.8, v - .36), .2) * .95, .55)
            p.lift(p.box(*p.R(15.2, v + .42, 32.8, v + .1), .2) * .06)
        rust(p, p.near([(15, 20.8), (33, 20.8)], 2.2) * .74, 'gr', .5, 8)
        p.line([(12.6, 26.4), (12.0, 10)], 1, .17)
        p.line([(35.4, 26.4), (36, 10)], 1, .17)
        for a, way in ((9.2, 1), (38.8, -1)):                           # twin lamps, side by side
            panel(p, *p.R(a - 3.0, 14.8, a + 3.0, 11.0), 'dark', .06, t=.4)
            for i, x in enumerate((a - 1.45, a + 1.45)):
                if (way, i) == (1, 0):
                    p.lay('#17191a', p.disc(X(x), Y(12.9), 2.6)); p.lay(tone('silver'), step(np.abs(np.hypot(p.x - X(x), p.y - Y(12.9)) - 2), .8, .3) * .7, .3)
                    continue
                p.lay(Tone('#6e7a78', '#a3ada7', '#d3d5c8'), p.disc(X(x), Y(12.9), 2.6), .5)
                p.lift(p.disc(X(x) - .6, Y(12.9) - .8, 1.0, .8) * .12 - step(np.abs(np.hypot(p.x - X(x), p.y - Y(12.9)) - 2.6), .7, .2) * .15)
        w = np.maximum(p.near([(5, 9.6), (43, 9.6)], 3) * .8, p.near([(5, 26.6), (43, 26.6)], 1.8) * .6)
        wash(p, ((9, 24.6, 5), (39, 22, 6), (20, 26, 4)), 'w', .5)
        w = np.maximum(w, p.near([(37, 23), (41, 20)], 4) * .85)
        rust(p, w, 'f', .55)
        weep(p, [X(v) for v in (8, 12, 18, 25, 31, 36, 41)], Y(21), (6, 18), (1, 2.6), strength=.5)
        for x in (24,):
            p.lift(-p.box(X(x) - .6, 0, X(x) + .6, Y(26.6), .2) * .12)
        for q in screens:
            window(p, q, gone=q is screens[1], seal=1.5)
        ivy(p, (13.4, 9), (12.2, 27.2), 'f1', 4, 1.4, 1.5)
        ivy(p, (33.8, 7), (35.6, 27.6), 'f2', 4, 1.6, 1.5)

    def back(p):
        coat(p, OLIVE, 'cb', .6)
        X, Y = p.X, p.Y
        for x in (14, 24, 34):
            p.line([(x, 38), (x, 12)], .9, .12)
        window(p, [(16, 29), (16, 36), (32, 36), (32, 29)], gone=False)
        rust(p, p.near([(5, 12), (43, 12)], 3) * .9, 'cb', .5)

    def top(p):
        coat(p, OLIVE, 'ct', 1.4)

    for v, fn in (('left', side), ('right', side), ('front', front), ('back', back), ('top', top)):
        s.skin(v, fn)

    # -- the cab ------------------------------------------------------------------------------------------------------
    rear = 34.0
    for x, way in ((X0, -1), (X1, 1)):
        s.face([(x, y, z) for z, y in nose + [(rear, 26.6), (rear, 11), (30.6, 9.0)]], 'left' if way < 0 else 'right', (way, 0, 0))
    s.ring(nose, (1.0, .7), X0, X1, 2.6, ('front', 'front'))
    s.face([(X0, 11, rear), (X0, 26.6, rear), (X1, 26.6, rear), (X1, 11, rear)], 'back', (0, 0, 1))
    cab = s.cabin((X0, 9.8, X1, rear), (X0 + 1.6, 12.6, X1 - 1.6, rear - .6), 26.6, 38.4, (1.6, 1.6), (0, 0))
    pane3(cab, 'left', door_w, 'broken', 5)
    pane3(cab, 'right', door_w, 'broken', 12)
    pane3(cab, 'front', screens[0], 'crazed', 4, behind=((.2, .4, .7, 1),))
    pane3(cab, 'front', screens[1], 'broken', 9)
    pane3(cab, 'back', [(16, 29), (16, 36), (32, 36), (32, 29)], 'whole', 2, dusty=.8)
    _wipers(s, cab, ((10, 20), (27, 37)), 28.2, .5)
    s.lined(cab, '#55564a')
    # its canvas roof: sagging in the middle, laced down over the edge
    tilt = 'cloth:#77785d'
    (a0, b0, a1, b1), h = cab.top, 38.4
    def cloth(p):
        p.lift((p.cloud(11, 'fold', octaves=4, stretch=.6) - .5) * .22)
        p.lay('#8b8a6c', p.patches(.35, 14, 'sun', edge=.5) * .35)
        weep(p, [p.w * v for v in (.12, .4, .63, .88)], 0, (6, 16), (2, 5), '#4d4f3e', .35)
    def flap(p):
        cloth(p)
        p.lift(-step(p.y, 2.4, 1) * .06)
        n = p.cloud(5, 'hem', octaves=3)
        p.cut(step(p.y, p.h - 1.8 - n * 4, p.h - 1 - n * 4))
        for x in np.arange(4, p.w, 7):
            p.lay('#2b2c26', p.disc(x, p.h * .62, .8) * .8)
    o, r = 1.0, 2.8
    e = [(a0 - o, b0 - o), (a1 + o, b0 - o), (a1 + o, b1 + 2.4), (a0 - o, b1 + 2.4)]
    i_ = [(a0 + r, b0 + r), (a1 - r, b0 + r), (a1 - r, b1 - 1), (a0 + r, b1 - 1)]
    for j, out in enumerate(((0, 1, -1), (1, 1, 0), (0, 1, 1), (-1, 1, 0))):
        (xa, za), (xb, zb), (xc, zc), (xd, zd) = e[j], e[(j + 1) % 4], i_[(j + 1) % 4], i_[j]
        s.face([(xa, h + .2, za), (xb, h + .2, zb), (xc, h + 2.2, zc), (xd, h + 2.2, zd)], cloth, out, tilt, cut=False)
        s.face([(xa, h + .2, za), (xb, h + .2, zb), (xb, h - (3.4 if j == 2 else 2.0), zb), (xa, h - (3.4 if j == 2 else 2.0), za)], flap, (out[0], 0, out[2]), tilt, both=True, cut=False)
    m = [(24, h + 1.5, (i_[0][1] + i_[2][1]) / 2)]
    for j, out in enumerate((UP,) * 4):
        (xc, zc), (xd, zd) = i_[(j + 1) % 4], i_[j]
        s.face([m[0], (xc, h + 2.2, zc), (xd, h + 2.2, zd)], lambda p: (cloth(p), grow(p, np.full_like(p.x, .42), key='m')), out, tilt, cut=False)
    # inside it
    s.body((X0 + 1.5, 10, 5), (X1 - 1.5, 15, rear - 1)); s.body((X0 + 2, 15, 7), (X1 - 2, 24, 11))
    s.box((X0 + 1, 17.8, 9), (X1 - 1, 18.6, rear - .6), 'steel', only=('up',), detail=.5, on={'up': lambda p: grow(p, np.full_like(p.x, .6), DUST, 'd', .6)})
    for x, view, way in ((X0 + .8, 'left', 1), (X1 - .8, 'right', -1)):
        s.face([(x, 14, 10), (x, 27, 10), (x, 27, rear - .6), (x, 14, rear - .6)], s.lining(view, '#4b4e40'), (way, 0, 0), 'plastic:dark', detail=.5)
    s.face([(X0 + .8, 14, rear - .7), (X0 + .8, 27, rear - .7), (X1 - .8, 27, rear - .7), (X1 - .8, 14, rear - .7)], lambda p: p.fill('#4b4e40'), (0, 0, -1), 'plastic:dark', cut=False, detail=.5)
    s.box((X0 + 1.4, 20, 11), (X1 - 1.4, 27.2, 15.4), 'paint:#4e5143', only=('up', 'south'), on={'south': lambda p: (panel(p, p.w * .58, 3, p.w * .84, 10, 'black', -.1), panel(p, p.w * .1, 3, p.w * .4, 11, None, -.1))})
    s.steering(33.4, 27.0, 17.6, 3.6, 50)
    for x in (14.6, 33.4):
        s.seat(x, 26.4, 21.4, 9, '#575a48', high=9.4, head=False)
    # mirrors, round ones on long arms
    for x, way in ((X0, -1), (X1, 1)):
        s.tube([(x, 34.0, 13.8), (x + way * 3.4, 34.6, 10.6), (x + way * 3.4, 27.4, 10.2), (x, 26.0, 11.6)], .3, 'iron', ends=False, sides=3)
        a, b = sorted((x + way * 1.9, x + way * 4.9))
        s.box((a, 28.6, 9.6), (b, 33.4, 10.8), f'paint:{OLIVE}', on={'south': lambda p: p.lay('#7f9092', p.box(.8, .8, p.w - .8, p.h - .8, .3))})
    # bumper: a channel, hung on hooks; lamps let into it
    with s.turned(('z', 1.6, (30, 6, 3))):
        s.box((X0 - 1.2, 4.6, .9), (X1 + 1.2, 9.4, 3.4), f'paint:{OLIVE}', on={'north': _army_bumper, 'side': lambda p: rust(p, np.full_like(p.x, .5), 'be', .5), 'up': lambda p: (grow(p, np.full_like(p.x, .6), key='m'), rust(p, np.full_like(p.x, .45), 'bu', .5))})
        for x in (14, 32):
            s.box((x, 5.6, -.6), (x + 2, 7.6, .9), 'iron', skip=('south',))
    s.box((X0 + 1, 7.9, 3.4), (X1 - 1, 9.4, rear - 1), 'iron', only=('down',), detail=.25)

    # -- frame and what hangs from it ---------------------------------------------------------------------------------
    s.body((8, 11, 35), (40, 19, 109))
    for x in (13, 32.6):
        for za, zb in ((35, 72), (72, 109)):
            s.box((x, 10.6, za), (x + 2.4, 15.4, zb), 'iron', only=('west', 'east', 'down', 'south'), detail=.5)
    s.cyl('z', (10.2, 9.8), 5.0, 41, 60, f'paint:{OLIVE}', sides=6, on=lambda p: ([seam(p, 0, p.h * v, p.around, p.h * v, 2, .16) for v in (.25, .75)], rust(p, step(p.cloud(12, 'low', octaves=2), .5, .7) * .8, 'tank', .5)))
    s.box((X1 - 9.6, 5.6, 40), (X1 - .8, 15, 50), f'paint:{OLIVE}', on={'east': lambda p: (frame(p, 1.2, 1.2, p.w - 1.2, p.h - 1.2), seam(p, p.w * .5, 1, p.w * .5, p.h - 1), bolts(p, 3), rust(p, step(p.y, p.h * .4, p.h) * .9, 'bx', .5)), 'side': lambda p: rust(p, step(p.y, p.h * .4, p.h) * .9, 'bx', .5)})
    s.cyl('x', (9.4, 57.4), 4.4, X1 - 9, X1 - 1.2, 'steel', sides=6, on=lambda p: rust(p, np.full_like(p.x, .5), 'air', .5), cap=lambda p: rust(p, np.full_like(p.x, .5), 'air', .5))
    for x, way in ((X0 - .2, -1), (X1 + .2, 1)):                        # guard rails
        s.face([(x, 4.0, 37.4), (x, 17.8, 37.4), (x, 17.8, 64.6), (x, 4.0, 64.6)], _rails, (way, 0, 0), f'paint:{OLIVE}', both=True, cut=False)
    # -- the bed ------------------------------------------------------------------------------------------------------
    s.box((X0 - .6, y0 - 1.8, BZ0), (X1 + .6, y0 - 1, BZ1), 'iron', only=('down',), detail=.25)
    for i in range(2, -1, -1):                                          # its floor, in three
        s.face([(X0 - .6, y0, BZ0 + 24.34 * i), (X1 + .6, y0, BZ0 + 24.34 * i), (X1 + .6, y0, min(BZ1, BZ0 + 24.34 * (i + 1))), (X0 - .6, y0, min(BZ1, BZ0 + 24.34 * (i + 1)))], _bed, UP, 'wood', cut=False)
    s.box((X0 - .6, y0 - 1.8, BZ0), (X1 + .6, y0, BZ1), f'paint:{OLIVE}', skip=('down', 'up'), on={'side': lambda p: (bolts(p, 2, 16), rust(p, np.full_like(p.x, .52), 'bed', .5))})

    def boards(p):                                                      # a pressed side: ribs, a rail at the head, hinges at the foot
        coat(p, OLIVE, 'bd', .8)
        for x in np.arange(p.w / 5, p.w - 2, p.w / 5):
            p.emboss(p.box(x - 1.4, 1.5, x + 1.4, p.h - .5, .3), .07, .08)
        p.emboss(p.box(0, 0, p.w, 2.2, .4), .06, .07)
        rust(p, np.maximum(step(p.y, p.h * .55, p.h) * .85, step(p.y, 2.4, 0) * .55), 'bd', .5)
        weep(p, [p.w * v for v in (.07, .22, .41, .6, .83)], 2, (5, 13), (.8, 2.2), strength=.5)
    third = (BZ1 - BZ0) / 3
    for x0, x1, way in ((X0 - .6, X0 + .7, -1), (X1 - .7, X1 + .6, 1)):
        for i in range(3):
            z0, z1 = BZ0 + third * i + .3, BZ0 + third * (i + 1) - .3
            down = way < 0 and i == 2                                   # one side board is down on its hinges
            with s.turned(*([('z', 171 * way, (x0 if way < 0 else x1, y0 - .4, 0))] if down else [])):
                s.box((x0, y0, z0), (x1, y1, z1), f'paint:{OLIVE}', on={'west': boards, 'east': boards, 'side': None, 'up': lambda p: rust(p, np.full_like(p.x, .5), 'u', .5)}, skip=() if down else ('down',))
        for i in range(4):
            z = BZ0 + third * i
            s.box((x0 - .1, y0 - 1, max(BZ0 - .1, z - .8)), (x1 + .1, y1 + .5, min(BZ1 + .1, z + .8)), 'iron', skip=('down',))
        # slats above them: the bench backs folded up
        for i in range(3):
            if way < 0 and i == 2:
                continue
            z0, z1 = BZ0 + third * i + 1, BZ0 + third * (i + 1) - 1
            s.face([((x0 + x1) / 2, 27.0, z0), ((x0 + x1) / 2, 35, z0), ((x0 + x1) / 2, 35, z1), ((x0 + x1) / 2, 27.0, z1)], lambda p, i=i, way=way: _slats(p, i if way > 0 else 5), (way, 0, 0), 'timber:#6d6a55', both=True, cut=False)
    s.box((X0 + .8, y0, BZ0 + .1), (X1 - .8, 33, BZ0 + 1.2), f'paint:{OLIVE}', on={'north': boards, 'south': boards, 'side': boards}, skip=('down',))
    with s.turned(('x', 166, (24, y0 - .2, BZ1 - .1))):                    # the tail board, down
        s.box((X0 + .2, y0, BZ1 - .2), (X1 - .2, y1, BZ1 + 1.0), f'paint:{OLIVE}', on={'north': boards, 'south': boards})
    # crates left behind
    with s.turned(('y', 12, (16, 0, 60))):
        s.box((10, y0, 54), (24, y0 + 7.4, 64), 'timber:#64674f', loose=True, skip=('down',), on=lambda p: (seam(p, 0, p.h / 2, p.w, p.h / 2, 1, .14), frame(p, 1, 1, p.w - 1, p.h - 1, 1, .1)))
    s.box((26, y0, 46), (39, y0 + 9, 56), 'timber:#64674f', loose=True, skip=('down',), on=lambda p: (seam(p, 0, p.h / 2, p.w, p.h / 2, 1, .14), frame(p, 1, 1, p.w - 1, p.h - 1, 1, .1)))
    with s.turned(('y', -24, (31, 0, 92))):
        s.box((25, y0, 86), (37, y0 + 6.4, 95), 'timber:#64674f', loose=True, skip=('down',), on=lambda p: (seam(p, 0, p.h / 2, p.w, p.h / 2, 1, .14), frame(p, 1, 1, p.w - 1, p.h - 1, 1, .1)))

    # -- bows and canvas ----------------------------------------------------------------------------------------------
    arc = [(6.5, y0), (6.5, 38.4), (12.8, 45.4), (35.2, 45.4), (41.5, 38.4), (41.5, y0)]
    for i, z in enumerate(bows):
        if i < 3:
            continue                                                    # under the canvas nobody sees them
        lean = 0 if i != 4 else 5
        with s.turned(('x', lean, (24, y1, z))):
            s.tube([(x, y, z) for x, y in arc], .55, 'iron', ends=False, sides=3)
    s.tube([(24, 45.4, 82), (24, 44.8, 95), (24, 45.4, 108.6)], .45, 'iron', ends=False, sides=3)

    def folds(p):
        p.fill(tone('#75765b'), .5)
        view = p.view
        p.lift((p.cloud(9, 'weave', octaves=5) - .5) * .1)
        for i, z in enumerate(bows[:4]):                                # stretched over each bow, hanging between
            p.lift(step(np.abs(p.x - p.X(z)) if view != 'top' else np.abs(p.y - p.Y(z)), 2.6, .4) * .07)
        long_ = p.cloud(14, 'folds', octaves=4, stretch=3.2) if view != 'top' else p.cloud(14, 'folds', octaves=3, stretch=.5)
        p.lift((long_ - .5) * (.17 if view == 'top' else .34))
        p.lay('#8e8c6d', p.patches(.34, 22, 'sun', edge=.5) * .4)
        p.lay('#4c4e3c', p.patches(.3, 26, 'wet', edge=.5) * .35)
        if view == 'top':
            grow(p, np.maximum(p.near([(12, 50), (15, 70)], 9), p.near([(36, 42)], 9)) * .95, key='m')
            grow(p, np.full_like(p.x, .4), DUST, 'd', .4)
            ivy(p, (6, 60), (20, 74), 't', 5, 6, 2)
            p.cut(step(p.y, p.Y(82.4) + (p.cloud(5, 'hem', octaves=3) - .5) * 14 - 3.8, p.Y(82.4) + (p.cloud(5, 'hem', octaves=3) - .5) * 14 - 3))
            return
        n = p.cloud(6, 'hem', octaves=4)
        weep(p, [p.X(v) for v in (42, 47, 56, 61, 66, 73, 77)], p.Y(43), (14, 40), (2, 6), '#4d4f3e', .3)
        # the hem: laced down in front, torn to rags behind
        end = p.Y(24.2) - n * 5 - step(p.x, p.X(56), p.X(80)) * (10 + 16 * p.cloud(7, 'rag', octaves=2, stretch=.4))
        m = step(p.y, end + .3, end - .3)
        m = m * step(p.x, p.X(83) - (p.cloud(5, 'hem2', octaves=3) - .3) * 12, p.X(83) - (p.cloud(5, 'hem2', octaves=3) - .3) * 12 - .6)
        tears = ([(58, 38.6), (62, 40), (66.4, 37.6), (65, 31), (61.4, 28.6), (58.6, 32)], [(70.6, 38), (75.4, 40.2), (78.6, 35.4), (74.6, 30.2), (71, 33)]) if view == 'left' else ([(43, 37), (47.6, 38.4), (49, 32.4), (45, 30.4)], [(60, 40), (64, 38), (62.6, 30), (60.4, 33)], [(72, 41), (77, 38), (74, 31)])
        for t in tears:
            hole = step(p.area(t, .3) + (p.cloud(3, 'frayed', octaves=3) - .5) * .5 * step(p.far(t, True), 1.6, .4), .45, .55)
            p.lay('#9a977a', step(p.far(t, True), 1.1, .5) * .6)
            p.lift(-p.near([t[0], (t[0][0] - 2, t[0][1] - 9)], 1.4) * .12)
            m = m * (1 - hole)
        for x in np.arange(40, 58, 4.4):
            p.lay('#2b2c26', p.disc(p.X(x), p.Y(26.6), .9) * .8)
        if view == 'left':
            ivy(p, (38, 19), (50, 40), 'cl', 5, 5, 1.8)
        p.cut(1 - m)
    hang = {v: Skin(s.name + ' tilt', v, s.size) for v in ('left', 'right', 'top')}
    for v in hang:
        folds(hang[v])
    over = [(4.4, 21.6), (4.6, 39.0), (12.0, 46.6), (36.0, 46.6), (43.4, 39.0), (43.6, 21.6)]
    views = ('left', 'top', 'top', 'top', 'right')
    zs = [(BZ0 + .4, 0), (45.4, 1.1), (53, 0), (68, .5), (83.4, .2)]

    def at(j, z, sag):                                                  # hung a little lower between two bows
        x, y = over[j]
        mid = 24
        return (x + (mid - x) * .05 * sag * (0 < j < 5), y - sag * (1.1 if 1 < j < 4 else .4 if 0 < j < 5 else 0), z)
    for (za, sa), (zb, sb) in zip(zs, zs[1:]):
        for j, v in enumerate(views):
            q = [np.array(c) for c in (at(j, za, sa), at(j + 1, za, sa), at(j + 1, zb, sb), at(j, zb, sb))]
            o = np.array([-(over[j + 1][1] - over[j][1]), over[j + 1][0] - over[j][0], 0.])
            n = np.cross(q[1] - q[0], q[3] - q[0])
            if abs((q[2] - q[0]) @ n) / np.linalg.norm(n) < .015:
                parts = [q]
            else:
                parts = [[q[0], q[1], q[2]], [q[0], q[2], q[3]]]
            for part in parts:
                s.face(part, hang[v], o, 'canvas', cut=False)
                s.face(part, hang[v], -o, 'canvas', cut=False, detail=.5, lift=-.05)
    ends = lambda p: (p.lift((p.cloud(10, 'folds', octaves=4, stretch=2.6) - .5) * .28), weep(p, [p.w * v for v in (.2, .46, .7)], 0, (12, 30), (2, 6), '#4d4f3e', .3))
    s.face([(x, max(y, 27), BZ0 + .4) for x, y in over], ends, (0, 0, -1), 'cloth:#75765b', cut=False)
    s.face([(x, max(y, 33), BZ0 + .4) for x, y in over], ends, (0, 0, 1), 'cloth:#5d5e49', cut=False, detail=.5)
    # -- wheels, flaps, the tail ---------------------------------------------------------------------------------------
    hub = _army_hub
    for x, way in ((X0, -1), (X1, 1)):
        s.well(x - way * 9, x, A - 10, A + 10, 6, 18.4)
        s.wheel(x - way * 8, x - way * .4, A, R, hub, 2.2 if way < 0 else 0, 10)
        s.wheel(x - way * 11, x + way * .2, B, R, hub, 0, 10)
        s.wheel(x - way * 11, x + way * .2, D, R, hub, 2.4 if way > 0 else 0, 10)
        for z in (B - 9.6, D + 9.8):
            s.face([(x - way * 10.6, 3.6, z), (x - way * 10.6, y0 - 1.8, z), (x + way * .2, y0 - 1.8, z), (x + way * .2, 3.6, z)], lambda p: weep(p, (4, 12), 0, (4, 9), strength=.4), (0, 0, 1), 'rubber', both=True, detail=.5)
    for z in (A, B, D):
        s.box((12, 7.4, z - 1.2), (36, 9.8, z + 1.2), 'iron', skip=('west', 'east'))
    s.cyl('z', (24, 8.6), 3.0, B - 3, B + 3, 'iron', sides=6)
    s.box((X0, 10.5, BZ1 - 3), (X1, 14.4, BZ1 - 1.6), f'paint:{OLIVE}', skip=('north',), on={'south': lambda p: (stripes(p, 0, 0, p.w * .16, p.h, 'white', '#4a4d3e', 9, worn=.4), stripes(p, p.w * .84, 0, p.w, p.h, 'white', '#4a4d3e', 9, worn=.4), rust(p, np.full_like(p.x, .55), 'tb', .5), bolts(p, 2, 14))})
    s.box((22.6, 9.6, BZ1 - 1.6), (25.4, 12.6, BZ1 + 1.6), 'iron', skip=('north',))
    for x in (X0 + .6, X1 - 6.4):
        s.box((x, 14.6, BZ1 - 2.6), (x + 5.8, 17.0, BZ1 - 1.4), 'plastic:#7d3a30', skip=('north',), on={'south': lambda p, x=x: (p.lay('#b77b46', p.box(*((0, 0, 3.4, 9) if x < 9 else (p.w - 3.4, 0, p.w, 9)), .2) * .8), frame(p, .3, .3, p.w - .3, p.h - .3))})
    s.silt(4, 86, 14, 34); s.silt(44, 30, 13, 22, .3); s.silt(44.4, 104, 12, 14, .5)
    for x, z, h, w, t in ((2.4, 85, 13, 11, 80), (2.6, 104.4, 10, 10, 50), (1.6, 78.6, 7, 9, 110), (2.2, 31, 7, 9, 95), (2.6, 7, 6, 8, 60), (45, 31, 12, 10, 100), (46, 24.6, 7, 8, 60), (45, 105, 12, 11, 130), (45.6, 85.4, 7, 9, 90), (17, -.6, 6, 9, 10)):
        s.tuft(x, z, h, w, t)
    s.verge((5.6, 38), (5.4, 64), 5); s.verge((43, 40), (43, 65), 4)


def _army_bumper(p: Paint) -> None:
    coat(p, OLIVE, 'bm', .8)
    p.emboss(p.box(0, 0, p.w, 1.6, .3) + p.box(0, p.h - 1.6, p.w, p.h, .3), .06, .07)
    for x in (p.w * .07, p.w * .93):
        p.lay('#22251f', p.disc(x, p.h / 2, 3.2))
        p.lay('#b0753f' if x < p.w / 2 else '#c3c4b4', p.disc(x, p.h / 2, 2.3) * .9)
    panel(p, p.w * .44, p.h * .22, p.w * .56, p.h * .78, '#b5b4a4', .06)
    p.lift((p.cloud(3, 'plate', octaves=2) - .5) * .2 * p.box(p.w * .45, p.h * .3, p.w * .55, p.h * .7, .4))
    rust(p, np.maximum(step(p.y, p.h * .6, p.h) * .85, step(np.abs(p.x - p.w * .7), 12, 0) * .8), 'bm', .5)
    weep(p, [p.w * v for v in (.1, .3, .52, .66, .85)], 1, (3, 8), strength=.5)


def _army_hub(p: Paint, cx: float, cy: float, r: float) -> None:
    """A heavy steel wheel: a deep dish, a ring of nuts, a hub that stands out."""
    d = np.hypot(p.x - cx, p.y - cy)
    a = np.arctan2(p.y - cy, p.x - cx)
    p.lift(step(d, r * .84, r * .9) * np.where(np.sin(a * 20) > 0, .05, -.05) * step(d, r * 1.1, r * .8))    # blocks of tread on the shoulder
    p.lift(step(np.abs(d - r * .78), r * .06, 0) * .06)
    rim = step(d, r * .62, r * .62 - .6)
    p.lay(tone(OLIVE), rim, .5)
    p.lift(-step(np.abs(d - r * .63), 1.1, .4) * .16)
    p.lift(rim * step(np.abs(d - r * .56), r * .06, 0) * .09)
    dish = step(d, r * .5, r * .5 - .8)
    p.lift(dish * (-.09 - .1 * step(p.x + p.y - cx - cy, r * .3, -r * .3)))
    for k in range(6):
        t = 2 * math.pi * k / 6 + .3
        p.lay('#1b1d18', p.disc(cx + math.cos(t) * r * .4, cy + math.sin(t) * r * .4, r * .085, .5) * .95)
        bolt(p, cx + math.cos(t + .52) * r * .29, cy + math.sin(t + .52) * r * .29, .9)
    p.lay(tone(OLIVE), p.disc(cx, cy, r * .19, .5), .66)
    p.lift(p.disc(cx - .8, cy - .8, r * .1, 1) * .1 - step(np.abs(d - r * .2), .8, .2) * .16)
    n = p.cloud(7, 'hub', octaves=4)
    p.lay('#7d5a3f', rim * (.14 + .5 * step(n + .3 * step(np.abs(d - r * .55), r * .16, 0), .45, .85)) * .8)
    p.lay(RUST, rim * step(n + .3 * step(np.abs(d - r * .55), r * .16, 0), .84, 1.0) * .8, .2 + n * .35)
    p.lay(DUST, step(p.y, cy + r * .2, cy + r) * .35, .3)


def _rails(p: Paint) -> None:
    """Three rails on three posts."""
    k, m = p.h / 13.8, np.zeros((p.H, p.W))
    for y in (4.2, 8.2, 12.2):
        r = p.box(0, y * k, p.w, (y + 1.5) * k, .1)
        p.lift(r * step(p.y, (y + .7) * k, (y + .3) * k) * .09)
        m = np.maximum(m, r)
    for x in (.05, .48, .92):
        r = p.box(p.w * x, 0, p.w * x + 1.6 * k, p.h, .1)
        p.lift(-r * (1 - m) * .07)
        m = np.maximum(m, r)
    rust(p, np.full_like(p.x, .52), 'rail', .5)
    p.cut(1 - m)


def _slats(p: Paint, i: int) -> None:
    """Bench backs: three boards, by now not all of them straight."""
    k, m = p.h / 8, np.zeros((p.H, p.W))
    for j, y in enumerate((.6, 3.2, 5.8)):
        if i == 5 and j == 1:
            continue
        lean = ((p.x / p.w) * 2.4 if i == 2 and j == 0 else 0)
        r = step(np.abs(p.y - (y + .9 + lean) * k), .95 * k, .95 * k - .3)
        p.lift(r * step(p.y, (y + .5 + lean) * k, (y + .1 + lean) * k) * .08)
        m = np.maximum(m, r)
    for x in (.2, .8):
        m = np.maximum(m, p.box(p.w * x - .8 * k, 0, p.w * x + .8 * k, p.h, .1))
    p.lift((p.cloud(5, 'gr', octaves=4, stretch=.15) - .5) * .2)
    p.cut(1 - m)


def _bed(p: Paint) -> None:
    q = mat('wood').paint().crop(9, 5, p.w, p.h)
    p.lab = q.lab.copy()
    p.lift(-p.every(p.w / 7, .9, 'x') * .18)
    p.lay('#8d8a77', np.ones_like(p.x) * .35)
    grow(p, step(p.cloud(20, 'silt', octaves=4), .45, .62) * .9, DUST, 'silt', .75)
    grow(p, step(p.y, p.h * .55, p.h) * .8, key='m')


@makes('bus_wreck')
def bus_wreck(k):
    """A route bus that stopped for the last time with its doors open: 3 x 3 x 9."""
    s = Wreck('bus_wreck', (48, 47, 144), cuts=((), (32, 64, 96, 128)), dim=.5)
    _bus(s)
    k.big('bus_wreck', (3, 3, 9), s, shape=[(4, 0, 2, 44, 46, 142)])


def _bus(s):
    X0, X1, W = 4, 44, 40
    cream, teal, red = '#b3ad97', '#52706b', '#8a5247'
    A, B, R = 31.0, 105.0, 7.6
    lo, hi, F = 22.6, 35.6, 13.0                                        # the windows' feet and heads, the floor
    front = [(5.0, 5.4), (4.2, 12.6), (4.0, 20.0)]
    rear = [(139.6, 20.0), (139.8, 5.8)]
    box = lambda a, b, y0=lo, y1=hi: [(a, y0), (a, y1), (b, y1), (b, y0)]
    panes = {'right': [(22.4, 40.4, 'whole'), (42.6, 60.4, 'broken'), (62.6, 79.4, 'crazed'), (81.6, 98.4, 'broken'), (100.6, 117.4, 'whole'), (119.6, 134.4, 'broken')],
             'left': [(42.6, 60.0, 'broken'), (81.6, 98.4, 'whole'), (100.6, 117.4, 'broken'), (119.6, 134.4, 'crazed'), (22.4, 40.4, 'crazed')]}
    drv = [(8.6, 21.6), (9.8, 34.6), (20.2, 34.6), (20.2, 21.6)]
    door1, door2 = [(8.4, 6.6), (9.6, 36.6), (20.0, 36.6), (20.0, 6.6)], box(62.6, 78.0, 6.6, 36.6)
    screens = [[(7.2, 21.8), (8.0, 34.0), (23.2, 34.0), (23.2, 21.8)], [(24.8, 21.8), (24.8, 34.0), (40.0, 34.0), (40.8, 21.8)]]
    back_w = [(11, 24), (12, 35), (36, 35), (37, 24)]
    doors = {}

    def livery(p, a, b, key):
        Y = p.Y
        worn = 1 - p.patches(.17, 12, 'worn', key, edge=.12) * .9
        p.lay(teal, step(p.y, Y(13.6), Y(13.3)) * worn * .92)
        p.lay(teal, p.box(-9, Y(18.6), p.w + 9, Y(17.0), .2) * worn * .92)
        p.lay(red, p.box(-9, Y(16.2), p.w + 9, Y(15.2), .2) * worn * .9)

    def side(p):
        left = p.view == 'left'
        X, y = p.X, p.Y
        coat(p, cream, 'b', .4)
        livery(p, 0, 144, 's')
        p.lift(p.box(0, y(21.4), p.w, y(20.6), .4) * .06)
        p.lift(-p.box(0, y(20.4), p.w, y(20.0), .3) * .05)
        for z in (21.3, 41.5, 61.5, 80.2, 99.5, 118.5, 136):
            p.line([(z, 20), (z, 5)], .8, .12)
        for z in (48, 68, 88, 122):                                     # lockers and flaps along the skirt
            if not (left and 60 < z < 80):
                p.line([(z, 12.4), (z, 6.6), (z + 10, 6.6), (z + 10, 12.4)], .8, .15, True)
        vent(p, *p.R(124, 18.6, 137, 9), 2.2)
        p.lay(GRIME, p.near([(128, 9), (140, 8)], 7) * .5, .8)
        # rubber gutters over the windows, the light over each door
        p.lift(-p.box(0, y(38.2), p.w, y(37.6), .2) * .12)
        p.lay('#a4623a', p.box(*p.R(6.2, 19.4, 8.0, 17.6), .3) * .9)
        w = np.maximum(_arch_rust(p, (A, B), 9.2, 7.0) * .95, p.near([(4, 5.4), (140, 5.4)], 3.0) * .85)
        w = np.maximum(w, np.maximum(p.near([(4, 38.4), (140, 38.4)], 1.4) * .74, p.near([(22, 21.6), (136, 21.6)], 1.2) * .66))
        for z in (41.5, 80.4, 99.6):
            w = np.maximum(w, p.near([(z - .8, 21.8), (z + .8, 21.8)], 2.4) * .82)
        rust(p, w, 'l' if left else 'r', .5)
        wash(p, ((41.5, 21, 5), (80.4, 21.4, 4), (99.6, 20.6, 5.4), (15, 12, 5), (118.6, 11, 5), (56, 38, 4), (92, 38.4, 5)) if left else ((41.5, 20.6, 5), (80.4, 21, 5), (99.6, 21, 4), (18, 20.6, 5), (120, 20, 5), (70, 38, 5)), 'w' + p.view, .5)
        p.lay('#6a5a48', p.runs('gutter', count=34, top=y(38), length=(10, 48), width=(1, 5)) * .3)
        weep(p, [X(v) for v in (23, 40, 44, 59, 65, 77, 83, 97, 102, 116, 121, 133)], y(21.4), (6, 22), (.8, 2.4), strength=.45)
        splash(p, 14, 5, .7)
        if left:
            words(p, '汐見バス', X(51), y(13.4), 11.6, '#c1bca7', False, worn=.26, strength=.85, gap=1)
            dent(p, X(90), y(12), 11, .1)
            ivy(p, (137, 4), (126, 36), 'l', 6, 7, 2.0)
            grow(p, p.near([(120, 5), (140, 5)], 7) * .85, key='m')
        else:
            words(p, '汐見バス', X(71), y(13.4), 11.6, '#c1bca7', True, worn=.26, strength=.85, gap=1)
            for z in np.arange(46, 62, 3.4):                            # it scraped along something
                dent(p, X(z), y(11.4), 7, .06)
            for k in range(6):
                scratch(p, X(43 + k * 2.4), y(10 + k * .6), X(63 + k * 2), y(11.2 + k * .6), '#77796f', .7, .75)
            ivy(p, (90, 4), (97, 39), 'r', 7, 7, 2.1)
            ivy(p, (90, 4), (80, 22), 'r2', 4, 4, 1.8)
        arches(p, (A, B), 9.2, 7.0)
        if left:
            p.lift(step(p.far(door1, True), 1.0, .4) * .05 + step(p.far(door2, True), 1.0, .4) * .05)
            doors[1] = doorway(p, door1, .4)
            doors[2] = doorway(p, door2, .4)
        else:
            window(p, drv, gone=True)
        for a, b, state in panes[p.view]:
            window(p, box(a, b), gone=state == 'broken')

    def nose(p):
        X, Y = p.X, p.Y
        coat(p, cream, 'f', .4)
        livery(p, 0, 48, 'f')
        p.lift(p.box(0, Y(21.0), p.w, Y(20.4), .4) * .06)
        p.lay('#24282a', p.area([(9, 41), (39, 41), (39.6, 34.9), (8.4, 34.9)], .6))
        for a, way in ((9.6, 1), (38.4, -1)):                           # two round lamps in a steel surround, the turn light outside them
            q = [(a - 4.2, 15.0), (a + 4.2, 15.0), (a + 4.2, 10.6), (a - 4.2, 10.6)]
            p.lay(tone('silver'), p.area([(u + math.copysign(.5, u - a), v + math.copysign(.5, v - 12.8)) for u, v in q], .8) * .9, .42)
            p.lay('#2b2f2f', p.area(q, .6))
            for i, x in enumerate((a - 2.1, a + 2.1)):
                hit = (way, i) in ((-1, 0), (-1, 1))
                p.lay('#17191a' if hit else Tone('#6e7a78', '#a3ada7', '#d3d5c8'), p.disc(X(x), Y(12.8), 3.4), *(() if hit else (np.clip(.75 - (p.y - Y(12.8)) / 12, 0, 1),)))
                p.lift(step(np.abs(np.hypot(p.x - X(x), p.y - Y(12.8)) - 3.4), .8, .3) * (.12 if hit else -.14))
            p.lay('#b0703f', p.area([(a - 4.2 * way - 2.6 * (way > 0), 15), (a - 4.2 * way + 2.6 * (way < 0), 15), (a - 4.2 * way + 2.6 * (way < 0), 10.6), (a - 4.2 * way - 2.6 * (way > 0), 10.6)], .3) * .85)
        vent(p, *p.R(17, 14.6, 31, 11), 2.4)
        p.lay(tone('silver'), p.disc(X(24), Y(17.8), 3.2) * .85, .5)
        p.lift(-step(np.abs(np.hypot(p.x - X(24), p.y - Y(17.8)) - 2), .8, .2) * .16)
        w = np.maximum(p.near([(5, 10.2), (43, 10.2)], 2.6) * .92, p.near([(6, 20.6), (42, 20.6)], 1.4) * .74)
        w = np.maximum(w, p.near([(38, 17), (42, 11)], 4) * .85)
        rust(p, w, 'f', .55)
        weep(p, [X(v) for v in (7, 11, 16, 24, 29, 35, 41)], Y(20.8), (6, 18), (1, 2.6), strength=.5)
        dent(p, X(37), Y(16), 11, .13)
        splash(p, 12, 5, .6)
        window(p, screens[0], gone=False, seal=1.7)
        window(p, screens[1], gone=True, seal=1.7)
        ivy(p, (8, 6), (13, 22), 'f', 4, 3, 1.6)

    def tail(p):
        X, Y = p.X, p.Y
        coat(p, cream, 'r', .4)
        livery(p, 0, 48, 'r')
        p.line([(9, 19.6), (9, 7), (39, 7), (39, 19.6)], 1, .18, True)
        vent(p, *p.R(12, 18.4, 36, 9.4), 2.4)
        for a, b in ((5.2, 8.0), (42.8, 40.0)):
            _tail_lamp(p, a, b, 10, 18)
            _tail_lamp(p, a, b, 34, 38)
        rust(p, np.maximum(p.near([(5, 6.4), (43, 6.4)], 4) * .95, np.maximum(p.near([(9, 20.4), (39, 20.4)], 1.8) * .85, p.near([(6, 39.6), (42, 39.6)], 1.6) * .75)), 'b', .55)
        weep(p, [X(v) for v in (7, 12, 18, 25, 31, 37, 41)], Y(23.4), (8, 24), (1, 2.6), strength=.5)
        p.lay(GRIME, p.near([(14, 7), (34, 7)], 8) * .55, .8)
        window(p, back_w, gone=False, seal=1.6)
        ivy(p, (40, 5), (33, 40), 'b', 6, 5, 2)

    def top(p):
        X, Y = p.X, p.Y
        coat(p, cream, 't', 1)
        for z in np.arange(14, 140, 15.6):
            p.line([(4, z), (44, z)], .8, .1)
            for x in np.arange(8, 42, 3.4):
                p.lift(-p.disc(X(x), Y(z) - 1.4, .5, .4) * .09)
        crown(p, 6, 6, 42, 138, 0, much=.55)
        rust(p, np.maximum(p.near([(5, 6), (5, 139)], 2.4), p.near([(43, 6), (43, 139)], 2.4)) * .8, 'edge', .5)
        grow(p, np.maximum(np.maximum(p.near([(10, 60), (14, 84)], 12), p.near([(36, 98)], 15)), p.near([(18, 128), (32, 134)], 10)) * .95, key='m')
        ivy(p, (43, 97), (18, 112), 't', 7, 8, 2.2)
        ivy(p, (5, 126), (20, 118), 't2', 5, 6, 2.2)

    for v, fn in (('left', side), ('right', side), ('front', nose), ('back', tail), ('top', top)):
        s.skin(v, fn)

    # -- shell --------------------------------------------------------------------------------------------------------
    for x, way in ((X0, -1), (X1, 1)):
        s.face([(x, y, z) for z, y in front + rear], 'left' if way < 0 else 'right', (way, 0, 0))
    s.ring(front, (2.0, 2.0), X0, X1, 2.4, ('front', 'front'))
    s.ring(rear, (1.6,), X0, X1, 2.4, ('back',))
    cab = s.cabin((X0, 2.0, X1, 141.2), (X0 + 1.2, 5.4, X1 - 1.2, 140.2), 20, 41.4, (2.4, 2.0), (2.4, 1.6), slim=1)
    s.roof(cab, 3.0, 5.0)
    for z0, z1 in ((5.6, 52), (52, 96), (96, 140)):
        s.face([(5.4, 41, z0), (42.6, 41, z0), (42.6, 41, z1), (5.4, 41, z1)], lambda p: (p.fill('#6c6d62'), soil_(p), ribs(p, 12, 1.2, 'y'), p.lay('#8b8c7e', p.box(p.w * .22, 2, p.w * .3, p.h - 2, .3) + p.box(p.w * .7, 2, p.w * .78, p.h - 2, .3)), rust(p, p.patches(.2, 14, 'leak', edge=.4) * .8, 'cl', .5)), (0, -1, 0), 'cloth:grey', cut=False, detail=.35)
    for v in ('right', 'left'):
        for i, (a, b, state) in enumerate(panes[v]):
            pane3(cab, v, box(a, b), state, i * 7 + (3 if v == 'left' else 1), dusty=.7, sash=.3)
    pane3(cab, 'right', drv, 'broken', 8)
    pane3(cab, 'front', screens[0], 'crazed', 14, dusty=.6)
    pane3(cab, 'front', screens[1], 'broken', 21)
    pane3(cab, 'back', back_w, 'whole', 5, dusty=.9)
    _wipers(s, cab, ((10, 21), (27, 38)), 21.6, .5)
    # where it was going
    s.face([cab.lift('front', x, y, .1) for x, y in ((9.6, 35.4), (9.6, 40.6), (38.4, 40.6), (38.4, 35.4))], _board, (0, 0, -1), 'plastic:black', cut=False, detail=2)
    s.face([cab.lift('left', z, y, .1) for z, y in ((65.6, 37.9), (65.6, 40.9), (75.0, 40.9), (75.0, 37.9))], lambda p: (p.fill('#c0b99e'), text(p, '入口', p.w / 2, 1.2, 9.6, '#3d5a56', anchor='middle', worn=.12, gap=6), frame(p, .5, .5, p.w - .5, p.h - .5), weep(p, (4, 30), 0, (4, 9), strength=.4)), (-1, 0, 0), 'plastic:white', cut=False, detail=2)
    with s.turned(('z', -1.6, (38, 6, 3)), move=(X0, 0, 0)):
        _bumper(s, W, .2, 7.0, 4.2, 9.4, 2.8, 'front', '#8b8c80', plate=('汐見 200', 'か 5-08'), plates=WHITE_PLATE, back=1.5)
    with s.turned(move=(X0, 0, 0)):
        _bumper(s, W, 143.2, 137.4, 4.4, 8.4, 2.8, 'back', '#8b8c80', plate=('汐見 200', 'か 5-08'), plates=WHITE_PLATE, back=1.5)

    # -- inside -------------------------------------------------------------------------------------------------------
    s.body((X0 + 2, 6, 40), (X1 - 2, F - .6, 61)); s.body((17, 6, 61), (X1 - 2, F - .6, 80)); s.body((X0 + 2, 6, 80), (X1 - 2, F - .6, 95)); s.body((17, 6, 5), (X1 - 2, F - .6, 22)); s.body((X0 + 10, 6, 22), (X1 - 10, F - .6, 40)); s.body((X0 + 10, 6, 95), (X1 - 10, F - .6, 139))
    s.box((X0 + .6, 5.6, 5), (X1 - .6, 6.2, 139), 'iron', only=('down',), detail=.12, hollow=True)
    dirty = lambda p: (p.fill('#54574f'), grow(p, np.full_like(p.x, .6), DUST, 'd', .7), p.lift((p.cloud(18, 'b', octaves=3) - .5) * .12), p.lay('#6b6a50', p.patches(.2, 9, 'leaves', edge=.1) * .6))
    for z0, z1, x0, x1 in ((6, 20.4, 16, X1 - .8), (20.4, 40.6, X0 + 9.2, X1 - 9.2), (40.6, 62.2, X0 + .8, X1 - .8), (62.2, 78.4, 16, X1 - .8), (78.4, 95.4, X0 + .8, X1 - .8), (95.4, 114.6, X0 + 9.2, X1 - 9.2), (114.6, 139, X0 + .8, X1 - .8)):
        s.face([(x0, F, z0), (x1, F, z0), (x1, F, z1), (x0, F, z1)], dirty, UP, 'plastic:grey', cut=False, detail=.4)
    for z0, z1 in ((20.4, 40.6), (95.4, 114.6)):                        # boxes over the wheels
        for x0, x1, way in ((X0 + .9, X0 + 9.2, 'east'), (X1 - 9.2, X1 - .9, 'west')):
            s.box((x0, F, z0), (x1, 16.8, z1), 'plastic:#6b6d62', only=('up', 'north', 'south', way), detail=.5, on={'up': lambda p: grow(p, np.full_like(p.x, .6), DUST, 'd', .7)})
    for x, view, way in ((X0 + .9, 'left', 1), (X1 - .9, 'right', -1)):
        s.face([(x, 6.4 if view == 'left' else F - 1, 6), (x, 20.6, 6), (x, 20.6, 139), (x, 6.4 if view == 'left' else F - 1, 139)], s.lining(view, '#6b6d62'), (way, 0, 0), 'plastic:grey', detail=.4)
    edge = lambda p: (p.lay('#a5914f', p.box(0, 0, p.w, 1.6, .2) * .8), treads(p))
    for z0, z1 in ((8.0, 20.4), (62.2, 78.4)):                          # steps up from each door
        s.box((X0 + .9, 6.2, z0), (10, 7.0, z1), 'steel', only=('up',), on={'up': edge})
        s.box((10, 7.0, z0), (16, 10.0, z1), 'steel', only=('up', 'west'), on={'up': edge, 'west': lambda p: p.lift(-.05)})
        s.face([(16, 10, z0), (16, F, z0), (16, F, z1), (16, 10, z1)], lambda p: (p.lift(-.05), p.lay('#a5914f', p.box(0, 0, p.w, 1.6, .2) * .8)), (-1, 0, 0), 'steel', cut=False)
        for z, n in ((z0, 1), (z1, -1)):
            s.face([(X0 + .9, 6.2, z), (X0 + .9, F, z), (16, F, z), (16, 6.2, z)], lambda p: p.fill('#4d504a'), (0, 0, n), 'plastic:grey', cut=False, detail=.5)
    # the driver's place
    s.box((X0 + 3, F + 5.8, 6.2), (X1 - 1.6, 21.6, 10.4), 'plastic:dark', only=('up', 'south'), on={'south': lambda p: (panel(p, p.w * .6, 0, p.w * .84, p.h, 'black', -.1))})
    s.steering(35.4, 21.4, 13.6, 4.0, 62)
    s.seat(35.4, 22.0, F + 5.4, 8.4, '#4e5c5c', high=11)
    s.box((29.4, F, 27.4), (X1 - 1, 27, 28.2), 'plastic:#6b6d62', only=('north', 'south', 'west', 'up'), detail=.5)
    s.box((19.6, F, 12), (23.6, 23.4, 16), 'plastic:#7a7d74', skip=('down',), on={'west': lambda p: (panel(p, 1.5, 2, p.w - 1.5, 7, 'black', -.1), panel(p, 2, 10, p.w - 2, 14, 'silver', .06))})
    # seats: pairs on the right, single ones on the left
    cover = '#58696a'
    torn = lambda p: (p.lay('#a99b78', p.patches(.14, 8, 'torn', edge=.08) * .9), grow(p, step(p.y, p.h * .4, 0) * .6, DUST, 'd', .5), seam(p, p.w / 2, 0, p.w / 2, p.h, 1, .1) if p.w > 22 else None)
    for x0, x1, zs in ((X1 - 14.4, X1 - 1.6, (38, 50, 64, 90, 118)), (X0 + 1.6, X0 + 8.6, (43, 90, 118))):
        for i, z in enumerate(zs):
            with s.turned(*([('x', 14, (0, F + 6, z))] if (i == 2 and x0 > 20) else [])):
                s.box((x0, F + 3.4, z - 6), (x1, F + 5.6, z), f'vinyl:{cover}', only=('up', 'north', 'west' if x0 > 20 else 'east'), on={'up': torn})
                s.box((x0, F + 4.4, z), (x1, F + 15.4, z + 1.8), f'vinyl:{cover}', only=('up', 'north', 'south', 'west' if x0 > 20 else 'east'), on={'north': torn, 'south': lambda p: p.lift(-.05)})
    s.box((X0 + 1.6, F, 128), (X1 - 1.6, F + 6, 138.6), f'vinyl:{cover}', only=('up', 'north'), on={'up': torn})
    s.box((X0 + 1.6, F + 6, 136), (X1 - 1.6, F + 15, 139), f'vinyl:{cover}', only=('up', 'north'), on={'north': lambda p: (torn(p), [seam(p, p.w * i / 5, 0, p.w * i / 5, p.h, 1, .12) for i in range(1, 5)])})
    for x, z in ((17.4, 21), (16.6, 61), (16.6, 79.4), (28.6, 44), (28.6, 86)):
        s.tube([(x, F, z), (x, 41, z)], .45, 'paint:#9a8a56', ends=False, sides=3)
    for x in (24,):                                                     # the straps
        for z0, z1 in ((34, 78), (78, 122)):
            s.face([(x, 34.0, z0), (x, 40.8, z0), (x, 40.8, z1), (x, 34.0, z1)], _straps, (1, 0, 0), 'plastic:grey', both=True, cut=False)

    # -- doors --------------------------------------------------------------------------------------------------------
    def leaf(p):                                                        # one leaf of a folding door: rubber edges, a long pane
        coat(p, cream, 'df', .4)
        p.lay('#262a2a', p.box(0, 0, 1.2, p.h, .2) + p.box(p.w - 1.2, 0, p.w, p.h, .2))
        p.lay('#5f7577', p.box(2.6, 4, p.w - 2.6, p.h * .84, .8))
        p.lay('#93a7a8', p.box(2.6, 4, p.w - 2.6, p.h * .84, .8) * np.clip(1 - p.y / p.h * 1.6, 0, 1) * .4)
        grow(p, p.box(2.6, p.h * .5, p.w - 2.6, p.h * .84, .8) * .6, DUST, 'd', .5)
        frame(p, 2.2, 3.6, p.w - 2.2, p.h * .84 + .4, .9, .16)
        p.lay(teal, p.box(0, p.h * .86, p.w, p.h * .93, .2) * .7)
        rust(p, step(p.y, p.h * .85, p.h) * .95, 'df', .55)
    for z, way in ((9.8, 1), (19.8, -1)):
        with s.turned(('y', way * 12, (X0 + 1.4, 0, z))):
            s.box((X0 + 1.4, 6.9, z - .4), (X0 + 6.4, 36.2, z + .4), 'enamel:white', on={'north': leaf, 'south': leaf, 'side': lambda p: p.fill('#262a2a')}, skip=('down', 'up'))
                                                                        # the middle one has slid half back behind the wall
    s.face([(X0 + .5, 6.9, 70.4), (X0 + .5, 36.4, 70.4), (X0 + .5, 36.4, 79), (X0 + .5, 6.9, 79)], leaf, (-1, 0, 0), both=True, cut=False)
    s.face([(X0 + .5, 6.9, 70.4), (X0 + .5, 36.4, 70.4), (X0 + 1.3, 36.4, 70.4), (X0 + 1.3, 6.9, 70.4)], lambda p: p.fill('#262a2a'), (0, 0, -1), 'plastic:black', cut=False)

    for q in (door1, door2):                                            # the openings' edges
        (a, b), (c, d), (e, _), (g, _) = q
        z = a + (c - a) * (20 - b) / (d - b)
        low, high = [(z, 20), (a, b), (g, b), (e + (g - e) * (d - 20) / (d - b), 20)], [(z, 20), (c, d), (e, d), (e + (g - e) * (d - 20) / (d - b), 20)]
        s.rim([(X0, y, w) for w, y in low], [(X0 + .9, y, w) for w, y in low], '#6b6d62', skip=(3,))
        s.rim([cab.lift('left', *v) for v in high], [cab.lift('left', *v, by=-1) for v in high], '#6b6d62', skip=(3,))

    # -- round it -----------------------------------------------------------------------------------------------------
    s.box((13, 44.0, 84), (35, 47.0, 108), 'plastic:white', skip=('down',), on={'up': lambda p: (vent(p, 6, 6, p.w - 6, p.h * .45, 3), vent(p, 6, p.h * .55, p.w - 6, p.h - 6, 3), rust(p, np.full_like(p.x, .46), 'ac', .5), grow(p, np.full_like(p.x, .5), key='m')), 'side': lambda p: (vent(p, 4, 1.4, p.w - 4, p.h - 1.4, 1.8), weep(p, [p.w * v for v in (.1, .4, .7)], 0, (3, 6), strength=.4))})
    for z in (36, 62):
        s.box((19, 44.2, z), (29, 45.4 + (z > 50) * .3, z + 9), 'plastic:grey', skip=('down',), on={'up': lambda p: (frame(p, 1.6, 1.6, p.w - 1.6, p.h - 1.6), grow(p, np.full_like(p.x, .5), DUST, 'd', .5))})
    for x, way in ((X0, -1), (X1, 1)):
        s.tube([cab.lift('left' if way < 0 else 'right', 7.6, 38.4), (x + way * 2.6, 38.6, 2.0), (x + way * 3.0, 35.2, 1.0)], .4, 'plastic:black', ends=False, sides=3)
        a, b = sorted((x + way * 1.2, x + way * 4.8))
        s.box((a, 27.6, .2), (b, 35.4, 1.6), 'plastic:dark', on={'south': lambda p: p.lay('#7f9092', p.box(.8, .8, p.w - .8, p.h - .8, .3))})
    hub = steel_hub('#8f9087', 8, '#6d6f68', .7)
    for z in (A, B):
        for x, way in ((X0, -1), (X1, 1)):
            s.well(x - way * 9, x, z - 9.4, z + 9.4, 5, 16.4)
            s.wheel(x - way * 8, x - way * .7, z, R, hub, {(-1, A): 2.0, (1, B): 2.2}.get((way, z), 0), 10)
    s.silt(3.2, 116, 14, 26); s.silt(45, 40, 13, 24, .3); s.silt(45.4, 92, 12, 16, .6)
    for x, z, h, w, t in ((2.0, 118.6, 13, 11, 70), (1.8, 112, 7, 9, 100), (2.2, 138, 11, 11, 60), (2.0, 43, 7, 9, 90), (2.6, 6, 6, 8, 60), (45.6, 41, 10, 10, 100), (46.2, 89.6, 13, 11, 100), (45.4, 97, 8, 9, 60), (46, 117.6, 8, 9, 80), (36, 143.4, 9, 11, 5)):
        s.tuft(x, z, h, w, t)
    s.verge((3.8, 83), (3.8, 98), 4.6); s.verge((44.2, 46), (44.2, 84), 4.6); s.verge((9, .6), (30, .6), 3.4); s.verge((3.8, 122), (3.8, 136), 4)


def _board(p: Paint) -> None:
    """The roll behind its glass at the front: the line's number, and where the bus was going."""
    p.fill('#23272a')
    p.lay('#b9b49c', p.box(3, 2.4, p.w - 3, p.h - 2.2, .4))
    p.lay('#4f6d68', p.box(3, 2.4, 31, p.h - 2.2, .4))
    text(p, '港3', 17, 3.4, 13.5, '#c9c4ae', anchor='middle', worn=.08)
    text(p, '汐見駅前', 73, 2.8, 15.4, '#2c3230', anchor='middle', worn=.08, gap=2.6)
    p.lift((p.cloud(14, 'roll', octaves=3) - .5) * .12)
    grow(p, step(p.y, p.h * .4, p.h) * .7, DUST, 'd', .5)
    p.lay('#d3d8d0', p.draw(lambda d, at: [d.line([at(88, 0), at(97, p.h)], fill=255, width=2), d.line([at(92, 9), at(112, 4)], fill=255, width=2), d.line([at(94, 13), at(80, p.h)], fill=255, width=2)]) * .5)
    weep(p, (12, 44, 90), 0, (6, 14), (1, 2.4), strength=.4)


def _straps(p: Paint) -> None:
    """A rail with hand straps hanging from it."""
    m = p.box(0, p.h * .08, p.w, p.h * .08 + 1.3, .1)
    r = p.rng('straps')
    for i, x in enumerate(np.arange(6, p.w - 3, 11)):
        lean = r.normal(0, .5)
        if r.random() < .22:
            continue
        m = np.maximum(m, p.draw(lambda d, at: d.line([at(x, 1), at(x + lean, p.h * .6)], fill=255, width=SS)))
        ring_ = step(np.abs(np.hypot(p.x - x - lean, p.y - p.h * .76) - 2.0), .75, .4)
        p.lay('#a9a695', ring_ * .9)
        m = np.maximum(m, ring_)
    p.cut(1 - m)


def _guard(p: Paint) -> None:
    """Two rails on a post, between the wheels."""
    k = p.h / 6.6
    p.lift(-p.every(3.2 * k, .8, 'y', 5.8 * k) * .1)
    p.cut(1 - np.clip(p.box(0, 3.4 * k, p.w, 1.9 * k + 3.0 * k, .1) + p.box(0, 5.2 * k, p.w, p.h, .1) + p.box(p.w * .42, 0, p.w * .58, p.h, .1), 0, 1))


def _shutter(p: Paint) -> None:
    """A roller door's slats."""
    p.lift(np.cos(p.y / 5 * 2 * np.pi) * .035)
    p.lift(-p.every(5, .8, 'y') * .15 + p.every(5, .7, 'y', 1) * .05)
    n = p.cloud(14, 'soot', octaves=4)
    p.lay(GRIME, step(n, .4, .9) * .35, .8)
    weep(p, [p.w * v for v in (.06, .3, .46, .77, .95)], 0, (12, 30), (1, 2.6), strength=.5)


def _lamp(p: Skin, pts, cx: float, cy: float, broken: bool = False, r: float = 1.7) -> None:
    """A head lamp: a bowl behind glass, or an empty socket."""
    m = p.area(pts, .7)
    p.lay('#2b2f2f', np.clip(p.area([(a + math.copysign(.35, a - cx), b + math.copysign(.35, b - cy)) for a, b in pts], .7), 0, 1))
    if broken:
        p.lay('#23282a', m)
        p.lay(tone('silver'), m * step(np.hypot(p.x - p.X(cx), p.y - p.Y(cy)), r * 2.1, r * 1.6) * .8, .3)
        p.lay('#15181a', p.disc(p.X(cx), p.Y(cy), r * 1.1, .6))
        return
    p.lay(Tone('#6e7a78', '#a3ada7', '#d3d5c8'), m, np.clip(.75 - (p.y - p.Y(cy)) / (r * 9), 0, 1))
    d = np.hypot(p.x - p.X(cx), p.y - p.Y(cy))
    p.lift(m * (step(np.abs(d - r * 2), .9, .2) * -.16 + step(d, r * .9, .3) * .1))
    p.lift(m * p.every(2.2, .5, 'x') * -.05)
    p.lay(DUST, m * step(p.y, p.Y(cy), p.Y(cy) + r * 3) * .45, .6)


def _bumper(s: Wreck, W: float, z0: float, z1: float, y0: float, y1: float, c: float, view: str, colour: str, plate=None, plates=None, back: float = .5) -> None:
    """A bumper round an end: its face at z0, its ends at z1, its corners cut by c. It has its own place on the end's picture."""
    way = 1 if z0 < z1 else -1

    def look(p: Paint) -> None:
        coat(p, colour, 'bumper', .3)
        p.lift(-step(p.y, p.h * .5, p.h) * .06)
        p.lift(p.box(0, 0, p.w, 1.4, .6) * .05)
        n = p.cloud(9, 'scuff', octaves=4)
        p.lay('#3b3e3d', step(n + step(p.y, p.h * .4, p.h) * .25, .86, .96) * .8)
        weep(p, [p.w * v for v in (.2, .55, .8)], 0, (3, 8), strength=.4)

    def mid(p: Paint) -> None:
        look(p)
        w = p.w
        if view == 'front':
            m = p.box(w * .14, p.h * .42, w * .86, p.h * .84, .8)
            p.lay('#1e2223', m)
            p.lift(m * p.every(2.1, .7, 'y', p.h * .42 + 1.2) * .1)
        else:
            p.lift(-p.box(w * .3, p.h * .15, w * .7, p.h, .5) * .05)
    x0, x1 = -.5, W + .5
    u, v = (z0 + way * c), z1
    q = [((x0, u), (x0 + c, z0)), ((x0 + c, z0), (x1 - c, z0)), ((x1 - c, z0), (x1, u))]
    out = [(-1, 0, -way), (0, 0, -way), (1, 0, -way)]
    for i, ((a, b), (d, e)) in enumerate(q):
        s.face([(a, y0, b), (a, y1, b), (d, y1, e), (d, y0, e)], mid if i == 1 else look, out[i], 'plastic:grey', cut=False)
    for x, w in ((x0, -1), (x1, 1)):
        s.face([(x, y0, u), (x, y1, u), (x, y1, v), (x, y0, v)], look, (w, 0, 0), 'plastic:grey', cut=False)
        s.face([(x, y0, v), (x, y1, v), (x - w * back, y1, v), (x - w * back, y0, v)], look, (0, 0, way), 'plastic:grey', cut=False)
    ledge = [(x0, y1, v), (x0, y1, u), (x0 + c, y1, z0), (x1 - c, y1, z0), (x1, y1, u), (x1, y1, v)]
    s.face(ledge, lambda p: (coat(p, colour, 'ledge', .3), grow(p, np.full_like(p.x, .5), DUST, 'd', .6), grow(p, p.box(p.w * .1, 0, p.w * .5, p.h, 3) * .6)), UP, 'plastic:grey', cut=False)
    if plate:
        m, h = W / 2, (y0 + y1) / 2 - .1
        s.plate([(m - 2.9, h - 1.45, z0 - way * .15), (m - 2.9, h + 1.45, z0 - way * .15), (m + 2.9, h + 1.45, z0 - way * .15), (m + 2.9, h - 1.45, z0 - way * .15)], (0, 0, -way), *plate, **(plates or {}))
