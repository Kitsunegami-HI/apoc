"""Doors one looks at from half a metre while the lock turns: bunker and vault doors, airlocks, ward doors, gates and rolling
shutters; the readers and buttons beside them; and the glass of the same buildings (viewports, shop fronts, railings).

A door is built once, shut: a frame that stands still and a leaf that hangs in it. The open one is the same leaf with the same
paint, turned about its hinge or pushed into the wall ({@link hung}, {@link parted}), so nothing on it changes when it moves.
Leaves are drawn in their own measure ({@link Leaf}): {@code a}, sixteenths from the hinge's side of the block, whichever side
that is; y up; z from the front (north) back.
"""
from __future__ import annotations

import copy
import math
from contextlib import contextmanager
from dataclasses import replace

import numpy as np

from .. import materials
from ..marks import *
from ..marks import runs as _runs
from ..materials import DUST, GRIME, MOSS, tone
from ..solid import Mat, Patch, Solid
from ..stuff import named
from ..surface import SS, Paint, Tone, noise, seed_of, step
from . import FACINGS, makes
from .facade import MARKS as SLATS, Front, _rolled
from .barriers import Draped
from .power import _runner, all_colours
from .steelwork import RUST, _quiet, own as _quiet_metal

# --- What they are made of -----------------------------------------------------------------------------------------

BARE = Tone('#3a4043', '#565e60', '#747c7c', '#949b97', '#b4b8b0')              # steel where the paint has gone
DARK = Tone('#1c1f1f', '#2d3130', '#424744', '#5c615c', '#7a7f78')                # forged and black: hinges, bosses
OLDWELD = Tone('#2f2a26', '#4b433c', '#6a6159')
STAINLESS = Tone('#4e5757', '#717a78', '#929a96', '#b0b6b0', '#cdd0c7')


def _leaf(colour: str, key: str, knocks: float = .02) -> Paint:
    """Painted plate, four blocks of it: broad and quiet, faint streaks where wet ran down, a few long scratches, and here and
    there a knock gone to rust."""
    p = Paint(4, 4, 'leaf', key).fill(tone(colour, .9), .5)
    p.lift((p.cloud(60, 'broad', octaves=2) - .5) * .06)
    p.lift((p.cloud(15, 'mid', octaves=3, stretch=1.6) - .5) * .028)
    p.lay(GRIME, p.runs('wet', count=13, length=(24, 90), width=(1.5, 7), soft=1.4) * .16, .7)
    r = p.rng('scratch')
    at = [(r.random() * p.w, r.random() * p.h, r.normal(0, .35) + (np.pi / 2 if r.random() < .3 else 0), r.uniform(4, 20)) for _ in range(22)]
    p.lift(p.draw(lambda d, to: [d.line([to(x, y), to(x + np.cos(a) * n, y + np.sin(a) * n)], fill=255, width=2) for x, y, a, n in at], .1) * .055)
    if knocks:
        n = p.cloud(9, 'knock', octaves=4, rough=.6) * .8 + p.cloud(46, 'where', octaves=1) * .5
        q = np.quantile(n, 1 - knocks)
        p.lay(RUST, step(n, q - .10, q + .01) * .3, .8)
        p.lay(RUST, step(n, q - .012, q + .012) * .9, .3 + p.cloud(4, 'kt', octaves=2) * .45)
    return p


def _brushed(colour: Tone, key: str) -> Paint:
    """Stainless sheet, brushed along: hardly any colour, soft bands of light, water marks."""
    p = Paint(4, 4, 'brushed', key).fill(colour, .52)
    p.lift((noise(p.H, p.W, 3 * SS, 'grain', key, octaves=2, stretch=.12) - .5) * .02)
    p.lift((p.cloud(26, 'sky', octaves=2) - .5) * .09)
    p.lay(GRIME, p.runs('wet', count=8, length=(14, 50), width=(1, 4), soft=.9) * .2, .8)
    return p


OWN = {
    'oldrail': lambda: Mat(lambda: _leaf('#6a5344', 'rail', 0), edge=.05, chip=tone('#8d8168'), chips=.3, grime=.4),
    'rubble': lambda: Mat(lambda: materials.concrete(2, 2, 'bits', form=None, age=.4), edge=.07, grime=.4),
    'red_cap': lambda: Mat(lambda: _leaf('#8f3f35', 'cap', 0), edge=.08, grime=.35),
    'clear': lambda: Mat(lambda: Paint(2, 2, 'clear').fill(tone('#a9bab2'), .5), edge=0, grime=0, ao=0),
    'iron': lambda: Mat(lambda: _quiet(DARK, 'dark iron', .52), edge=.1, chip=RUST, chips=.1, grime=.4),
    'bare': lambda: Mat(lambda: _brushed(BARE, 'bare'), edge=.09, chip=RUST, chips=.12, grime=.5),
    'stainless': lambda: Mat(lambda: _brushed(STAINLESS, 'stainless'), edge=.07, grime=.45),
    'gap': lambda: Mat(lambda: Paint(1, 1, 'gap').fill(Tone('#101315', '#1b2022'), .5), edge=0, grime=.3, ao=.5),
    'seal': lambda: Mat(lambda: Paint(1, 1, 'seal').fill(Tone('#1d2021', '#2c3031', '#424644'), .45), edge=.05, grime=.45, dirt=DUST),
}
MADE: dict[str, Mat] = {}


@named
def stuff(name: str) -> Mat:
    """This family's materials by name, then steelwork's quiet metals, then what everybody has."""
    if name not in MADE:
        kind, _, colour = name.partition(':')
        MADE[name] = (OWN[name]() if name in OWN else
                      Mat(lambda: _leaf(colour, colour), edge=.075, chip=RUST, chips=.2, grime=.5, of='paint') if kind == 'leaf' else
                      Mat(lambda: _leaf(colour, colour + 'n', 0), edge=.06, chip=BARE, chips=.2, grime=.45) if kind == 'neat' else _quiet_metal(name))
    return MADE[name]


def weep(p: Paint, xs, y: float = 0, length=(5, 16), width=(.8, 2), colour=RUST, strength: float = .5) -> None:
    _runs(p, xs, y, length, width, colour, strength)


def field(p: Paint, cell: float, *key, octaves: int = 4) -> np.ndarray:
    return noise(p.H, p.W, cell * SS, *p.key, *key, octaves=octaves, rough=.6)


def rubbed(p: Paint, x: float, y: float, rx: float, ry: float, *key, to: Tone = BARE, strength: float = .9) -> None:
    """Paint worn through where hands or boots land: bare metal with a ragged edge, a paler margin of thinned paint round it."""
    d = np.hypot((p.x - x) / rx, (p.y - y) / ry) + (field(p, 7, 'rub', x, y, *key) - .5) * 1.1
    p.lift(step(d, 1.35, .95) * .04)
    p.lay(to, step(d, .82, .7) * strength, .5 + (field(p, 5, 'rt', x, y, octaves=2) - .5) * .4)


def rusted(p: Paint, where, amount: float = .2, *key, cell: float = 9, strength: float = .85) -> None:
    """Rust that has eaten in where the mask {@code where} lets it, over about {@code amount} of that, with a stain round it."""
    f = field(p, cell, 'rust', *key) * .7 + np.broadcast_to(where, p.x.shape) * .5
    inside = np.broadcast_to(where, p.x.shape) > .02
    if not inside.any(): return
    q = np.quantile(f[inside], 1 - amount)
    p.lay(RUST, inside * step(f, q - .13, q + .02) * .38 * strength, .75)
    p.lay(RUST, inside * step(f, q - .01, q + .02) * strength, .28 + field(p, 4, 'rt', *key, octaves=2) * .5)


def grubby(p: Paint, x: float, y: float, rx: float, ry: float, strength: float = .35) -> None:
    """The dark that many hands leave."""
    p.lay(GRIME, step(np.hypot((p.x - x) / rx, (p.y - y) / ry), 1.2, .2) * strength * (.5 + field(p, 9, 'grub', x, y)), .4)


def see(p: Paint) -> None:
    """This picture keeps what is half clear in it."""
    p.image = lambda **kw: Paint.image(p, **{**kw, 'hard': False})


# --- Leaves --------------------------------------------------------------------------------------------------------


class Leaf(Front):
    """A door shut, hinge on the {@code hinge} ('left' as one looks at its front: east). What is built inside {@code with
    s.leaf():} moves; the rest is its frame."""

    def __init__(self, name: str, hinge: str = 'left', **kw):
        super().__init__(name, **{'even': True, 'ground': True, **kw})
        self.hang(hinge)
        self.moves: dict[int, str] = {}                                # which face moves with what
        self.shut_only: set[int] = set()
        self.open_only: set[int] = set()
        self.soft = False                                               # glass one sees through: the whole is drawn half clear
        self.hung_hulls: dict[int, str] = {}

    def hang(self, hinge: str, width: float = 16) -> 'Leaf':
        """From here on {@code a} counts from the east edge of what is {@code width} wide (left), or from its west edge."""
        self.left, self.width = hinge == 'left', width
        self.free = 'west' if self.left else 'east'                    # the side its other edge is on
        return self

    @contextmanager
    def leaf(self, key: str = 'leaf', shut: bool = True, open: bool = True):
        """What is built inside moves with {@code key}; seen only when it is shut, or only when it is open, if said."""
        n, m = len(self.patches), len(self.hulls)
        yield self
        for pa in self.patches[n:]:
            self.moves[id(pa)] = key
            if not open: self.shut_only.add(id(pa))
            if not shut: self.open_only.add(id(pa)); pa.keep = True
        if shut: self.hung_hulls |= {id(h): key for h in self.hulls[m:]}
        else: del self.hulls[m:]

    def x(self, a: float) -> float:
        return self.width - a if self.left else a

    def measure(self):
        """{@link #x} as it is now, for painters that are called later."""
        left, width = self.left, self.width
        return lambda a: width - a if left else a

    def bx(self, a0, y0, z0, a1, y1, z1, mat, on=None, **kw) -> None:
        """A box from {@code a0} to {@code a1}. Its painters may ask for {@code p.A(a)}, {@code p.Y(y)}: where a place on the door
        lies on this face, and {@code p.AA(a, b)}: two such in order."""
        lo, hi = sorted((self.x(a0), self.x(a1)))
        at = self.measure()
        if on:
            def put(fn, flip):
                def go(p):
                    left = hi if not flip else lo                       # the face's left edge, seen from its front
                    p.A = lambda a: (left - at(a)) * p.k * (1 if not flip else -1)
                    p.AA = lambda a, b: sorted((p.A(a), p.A(b)))
                    p.Y = lambda y: (y1 - y) * p.k
                    fn(p)
                return go
            on = {'north': on} if callable(on) else on
            on = {f: put(fn, f == 'south') if f in ('north', 'south') else fn for f, fn in on.items()}
        self.box((lo, y0, z0), (hi, y1, z1), mat, on=on, **kw)

    def swing(self, mat_turn: float, a: float, y: float, z: float = 0):
        """Turned in the plane of the leaf about a point of it; the same way round, as seen from the hinge, on both hands."""
        return self.turned(('z', mat_turn if self.left else -mat_turn, (self.x(a), y, z)))

    def rod(self, axis_z: tuple, r: float, z0: float, z1: float, mat, sides: int = 8, **kw) -> None:
        """A boss, a bolt's head, a wheel's hub: round, standing out of the leaf at (a, y)."""
        self.cyl('z', (self.x(axis_z[0]), axis_z[1]), r, z0, z1, mat, sides=sides, **kw)

    def _around(self, pa):
        """What the leaf hides when it is shut is seen when it is open: the edges of both are shaded as if the other were away."""
        out = super()._around(pa)
        if abs(pa.n[2]) > .5: return out
        return [h for h in out if self.hung_hulls.get(id(h)) == self.moves.get(id(pa))]

    def bake(self, mats=None):
        super().bake(mats or stuff), all_colours(self)
        return self

    def _seen(self):
        """What shows only when it is open is never there together with the rest."""
        later, self.patches = [pa for pa in self.patches if id(pa) in self.open_only], [pa for pa in self.patches if id(pa) not in self.open_only]
        super()._seen()
        self.patches += later

    def models(self, texture, size=None, free=False):
        gone = self.open_only
        whole, self.patches = self.patches, [pa for pa in self.patches if id(pa) not in gone]
        out = super().models(texture, size, free)
        self.patches = whole
        if self.soft:
            for m in out.values(): m['render_type'] = 'minecraft:translucent'
        return out

    def opened(self, moves: dict, clip: dict | None = None) -> 'Leaf':
        """The same door with its leaf elsewhere: {@code moves[key](point, is it a direction)} says where. Same picture, same
        paint. {@code clip[key]}: only what is left between these two x of it shows (the rest is in the wall)."""
        out = copy.copy(self)
        out.patches, out.open_only = [], set()
        for pa in self.patches:
            if id(pa) in self.shut_only: continue
            key = self.moves.get(id(pa))
            if key is None:
                out.patches.append(pa)
                continue
            move = moves[key]
            pa = replace(pa, p=move(pa.p, False), u=move(pa.u, True), v=move(pa.v, True), n=move(pa.n, True), box=-1, cull=False)
            if clip and not _clip(pa, *clip[key]): continue
            out.patches.append(pa)
        return out

    def film(self, x0, y0, x1, y1, z, on, both: bool = True, mat='clear', detail: float = 1) -> None:
        """Something on a pane, or what is left of one: painted, and clear wherever it is not."""
        def put(p):
            on(p)
            see(p)
        self.quad([(x1, y1, z), (x1, y0, z), (x0, y0, z), (x0, y1, z)], mat, on=put, both=both, shade=False, detail=detail)

    def prism(self, pts, z0: float, z1: float, mat, on=None, back: bool = False, sides: bool = True) -> None:
        """A flat plate of any convex outline, its corners (a, y) one after another; {@code z0} its front. Its painter has
        {@code p.A}, {@code p.Y} as in {@link #bx}."""
        front, edge = (mat, mat) if isinstance(mat, str) else mat
        q = [(self.x(a), y) for a, y in pts]
        if sum(x0 * y1 - x1 * y0 for (x0, y0), (x1, y1) in zip(q, q[1:] + q[:1])) > 0: q = q[::-1]        # clockwise from behind the back
        x0, x1, y0, y1 = min(x for x, _ in q), max(x for x, _ in q), min(y for _, y in q), max(y for _, y in q)
        m, t = self.stack[-1]
        P, N = (lambda *c: m @ np.array(c, float) + t), (lambda *c: m @ np.array(c, float))
        ring = list(zip(q, q[1:] + q[:1]))
        out = [((b[1] - a[1]), (a[0] - b[0])) for a, b in ring]
        mid = (sum(x for x, _ in q) / len(q), sum(y for _, y in q) / len(q))
        out = [(nx, ny) if nx * (a[0] - mid[0]) + ny * (a[1] - mid[1]) > 0 else (-nx, -ny) for (nx, ny), (a, _) in zip(out, ring)]
        planes = [(N(nx, ny, 0), P(*a, z0)) for (nx, ny), (a, _) in zip(out, ring)] + [(N(0, 0, -1), P(*q[0], z0)), (N(0, 0, 1), P(*q[0], z1))]
        hull = self._hull(planes, [P(x, y, z) for x, y in q for z in (z0, z1)])

        at = self.measure()

        def put(p):
            p.A = lambda a: (x1 - at(a)) * p.k
            p.AA = lambda a, b: sorted((p.A(a), p.A(b)))
            p.Y = lambda y: (y1 - y) * p.k
            on(p)
        self.patches.append(Patch(P(x1, y1, z0), N(x0 - x1, 0, 0), N(0, y0 - y1, 0), N(0, 0, -1), front, put if on else None, hull,
                                  poly=[((x1 - x) / (x1 - x0), (y1 - y) / (y1 - y0)) for x, y in q], name=f'prism {pts[0]} z{z0}', cond=self.conds[-1]))
        if back:
            self.patches.append(Patch(P(x0, y1, z1), N(x1 - x0, 0, 0), N(0, y0 - y1, 0), N(0, 0, 1), front, None, hull,
                                      poly=[((x - x0) / (x1 - x0), (y1 - y) / (y1 - y0)) for x, y in q], name=f'prism {pts[0]} z{z1} back', cond=self.conds[-1]))
        if sides:
            for (a, b), (nx, ny) in zip(ring, out):
                n = np.array((nx, ny, 0)) / math.hypot(nx, ny)
                c = [(*a, z0), (*a, z1), (*b, z1), (*b, z0)]
                if np.cross(np.subtract(c[1], c[0]), np.subtract(c[3], c[0])) @ n < 0: c = [c[3], c[2], c[1], c[0]]
                self.patches.append(Patch(P(*c[0]), P(*c[3]) - P(*c[0]), P(*c[1]) - P(*c[0]), N(*n), edge, None, hull, name=f'prism {pts[0]} edge', cond=self.conds[-1]))


def _clip(pa: Patch, lo: float, hi: float) -> bool:
    """Cuts a face to what lies between two x; False if nothing does."""
    pts = pa.poly or [(0, 0), (0, 1), (1, 1), (1, 0)]
    for sign, at in ((1, lo), (-1, -hi)):
        f = lambda c: sign * (pa.p[0] + pa.u[0] * c[0] + pa.v[0] * c[1]) - at
        out = []
        for a, b in zip(pts, pts[1:] + pts[:1]):
            fa, fb = f(a), f(b)
            if fa >= 0: out.append(a)
            if (fa >= 0) != (fb >= 0): out.append(tuple(np.add(a, np.subtract(b, a) * fa / (fa - fb))))
        pts = [c for i, c in enumerate(out) if i == 0 or np.hypot(*np.subtract(c, out[i - 1])) > 1e-4]
        if len(pts) < 3: return False
    area = abs(sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(pts, pts[1:] + pts[:1]))) / 2
    if area * np.linalg.norm(np.cross(pa.u, pa.v)) < .02: return False
    pa.poly = pts if pa.poly or len(pts) != 4 or area < .999 else None
    return True


TURN = {'south': 0, 'west': 90, 'north': 180, 'east': 270}              # a door that faces south has its front to the north


def turn_about(left: bool, deep: float, along: float, width: float = 16):
    """A quarter turn about the hinge: the front looks into the passage, the back, {@code deep} from the front of the block, lies
    on the wall; {@code along}: how far from the front the hinge's edge comes to lie."""
    def move(q, way):
        x, y, z = q
        if way: return np.array((z, y, -x) if left else (-z, y, x))
        return np.array((width - deep + z, y, width - x + along) if left else (deep - z, y, x + along))
    return move


def hung(k, id: str, build, deep: float = 4.4, along: float = .9, show: bool = True) -> None:
    """A door of two blocks in the states of the game's own. {@code build(s)} draws it shut."""
    turns = {}
    for hinge in ('left', 'right'):
        s = Leaf(f'{id}_{hinge}', hinge)
        build(s)
        k._bake(s)
        k._png(f'textures/block/{id}_{hinge}.png', s)
        for op, one in (('false', s), ('true', s.opened({'leaf': turn_about(s.left, deep, along)}))):
            cells = one.models(f'{k.ns}:block/{id}_{hinge}', (1, 2, 1))
            for y, half in enumerate(('lower', 'upper')):
                model = f'{id}_{"top" if y else "bottom"}_{hinge}' + ('_open' if op == 'true' else '')
                k.json(f'models/block/{model}.json', cells[0, y, 0])
                for f, turn in TURN.items():
                    turns[f'facing={f},half={half},hinge={hinge},open={op}'] = k._variant(model, turn)
        if hinge == 'left': k.item(id, s, None, f'{id}_{hinge}')
    k.raw_state(id, {'variants': dict(sorted(turns.items()))})
    if show:
        st = lambda op, hinge, x, z=0: [(f'{id}[facing=south,half={h},hinge={hinge},open={op},powered=false]', x, y, z) for y, h in enumerate(('lower', 'upper'))]
        for op in ('false', 'true'):
            k.show(f'{id} {"open" if op == "true" else "shut"}', *st(op, 'left', 0))
            k.show(f'{id} pair', *st(op, 'right', 0), *st(op, 'left', 1))


def bulkhead(k, id: str, s: Leaf, open_: Leaf, prop: str, cols: tuple) -> None:
    """A door three blocks high and as many wide as there are {@code cols}, shut and open."""
    k._png(f'textures/block/{id}.png', s)
    turns = {}
    for op, word, one in (('false', 'closed', s), ('true', 'open', open_)):
        cells = one.models(f'{k.ns}:block/{id}', (len(cols), 3, 1))
        for x, col in enumerate(cols):
            for y, row in enumerate(('bottom', 'middle', 'top')):
                model = f'{id}_{col}_{row}_{word}'
                k.json(f'models/block/{model}.json', cells.get((x, y, 0)) or {'textures': {'particle': f'{k.ns}:block/{id}'}, 'elements': []})
                for f, turn in FACINGS.items():
                    turns[','.join(sorted((f'facing={f}', f'{prop}={col}', f'open={op}', f'row={row}')))] = k._variant(model, turn)
        k.show(f'{id} {word}', *[(f'{id}[facing=north,{prop}={col},open={op},row={row}]', x, y, 0) for x, col in enumerate(cols) for y, row in enumerate(('bottom', 'middle', 'top'))])
    k.raw_state(id, {'variants': dict(sorted(turns.items()))})
    k.item(id, s, None, id)


def rim(s: Leaf, mat: str, wide: float = 1, z0: float = 0, z1: float = 4.2, head: float = 31, stop: float | None = 3.4, sill: str | None = 'bare', on=None, both: bool = True) -> None:
    """The frame of a hung door: a post at the hinge, one at the other side where no second leaf follows, the head, a sill; and
    the stop with its rubber that the leaf shuts against, {@code stop} deep."""
    s.bx(0, 0, z0, wide, 32, z1, mat, skip=('down', 'up'), on=on)
    with s.only(**{s.free: False}): s.bx(16 - wide, 0, z0, 16, 32, z1, mat, skip=('down', 'up'), on=on)
    s.bx(0, head, z0 + .1, 16, 32, z1 - .1, mat, skip=('west', 'east'), on=on)
    if sill: s.bx(0, 0, z0 - .1, 16, .35, z1 + .1, sill, skip=('west', 'east', 'down'), on={'up': lambda p: p.lift(p.box(p.w * .2, 0, p.w * .8, p.h, 4) * .06)})
    if stop:
        q = {'north': 'seal', 'all': mat}
        s.bx(wide, .35, stop, wide + .8, head, z1 - .2, q, skip=('up', 'down', 'east' if s.left else 'west'))
        with s.only(**{s.free: False}): s.bx(15.2 - wide, .35, stop, 16 - wide, head, z1 - .2, q, skip=('up', 'down', s.free))
        s.bx(wide + .8, head - .8, stop + .1, 16, head, z1 - .3, q, skip=('west', 'east', 'up'))
        s.bx(wide + .8, .35, stop + .1, 16, 1.1, z1 - .3, q, skip=('west', 'east', 'down'))


# --- Bunkers -------------------------------------------------------------------------------------------------------


@makes('heavy_bunker_door')
def heavy_bunker_door(k):
    """The partition door of a shelter: plate with a rim and channels welded on, two block hinges, a lever that throws a rod up
    and down, wedges on the free edge, a vision slit with its cover slid half away."""
    m, bar, post = 'leaf:#747969', 'neat:#747969', 'leaf:#62665d'

    def build(s: Leaf):
        rim(s, post, on={'north': lambda p: weep(p, (1,), 9, (10, 30), strength=.5)})
        for y in (4, 24):                                               # the barrels stay with the frame
            s.cyl('y', (s.x(.75), -.4), .8, y - .3, y + 4.3, 'iron', sides=8, on=lambda p: [p.lift(-p.box(-9, v, 999, v + .8, .2) * .16) for v in (3, 6)])

        def front(p):
            p.lift(-p.box(*p.AA(2.6, 13.4)[:1], p.Y(29.3), p.AA(2.6, 13.4)[1], p.Y(2.3), 1.5) * .02)
            # which way the lever goes, painted on round it once: an arc with a point
            cx, cy, r = p.A(12.35), p.Y(15.8), 5.6 * p.k
            way = 1 if p.A(1) < p.A(2) else -1
            on_arc = lambda t, k=1.0: (cx - way * r * k * math.cos(math.radians(t)), cy + r * k * math.sin(math.radians(t)))
            arc = p.draw(lambda d, at: (d.line([at(*on_arc(t)) for t in range(-34, 52, 4)], fill=255, width=6), d.polygon([at(*on_arc(-34, 1.3)), at(*on_arc(-34, .7)), at(*on_arc(-60))], fill=255)))
            p.lay(tone('#b5ae93'), arc * (1 - step(field(p, 6, 'worn'), .56, .66) * .9) * .75, .5)
            rubbed(p, p.A(9.4), p.Y(14.2), 6, 5)
            grubby(p, p.A(9.6), p.Y(15), 12, 13)
            weep(p, [p.A(a) for a in (3.4, 5.1, 10.8)], p.Y(22.6), (8, 20), (1, 2.6), strength=.55)
            weep(p, [p.A(a) for a in (3.2, 7.5, 12.6)], p.Y(13), (5, 13), (1, 2), strength=.4)
            rusted(p, step(p.y, p.Y(6), p.Y(1.5)), .34, 'foot')
            dent(p, p.A(6), p.Y(4.6), 5, .08)

        def back(p):
            rusted(p, step(p.y, p.Y(6), p.Y(1.5)), .3, 'foot')
            weep(p, [p.A(a) for a in (3, 8, 12)], p.Y(20), (6, 18), (1, 2.4), strength=.4)
            grubby(p, p.A(10), p.Y(15), 12, 12)
        with s.leaf():
            s.bx(1.15, .5, 1, 14.85, 30.85, 3.3, m, on={'north': front, 'south': back})
            for a0, a1 in ((1.15, 2.7), (13.3, 14.85)): s.bx(a0, .5, .5, a1, 30.85, 1, bar, on=lambda p: (weep(p, (1.5,), p.Y(23.8), (8, 20), (1, 2), strength=.45), rusted(p, step(p.y, p.h - 9, p.h), .4, 'foot')))
            for y0, y1 in ((.5, 2.3), (29.2, 30.85)): s.bx(2.7, y0, .5, 13.3, y1, 1, bar, on=(lambda p: rusted(p, np.ones_like(p.x), .3, 'sill')) if y0 < 1 else None)
            for y in (6.4, 13, 19.6): s.bx(2.7, y, .4, 13.3, y + 1.3, 1, bar, on=lambda p: (p.lift(-p.box(0, p.h - .8, p.w, p.h, .2) * .08), weep(p, (p.w * .2, p.w * .7), 0, (1, 3), strength=.4)))
            with s.only(**{s.free: True}):                              # the strip where two leaves meet
                s.bx(14.85, .5, 1, 16, 30.85, 3.3, m)
                s.bx(14.5, .6, .2, 15.95, 30.75, 1, post, on=lambda p: [bolt(p, p.A(15.1), p.Y(y), .8) for y in (3, 9, 15, 21, 27)])
            for y in (4, 24):
                s.bx(1, y, .05, 4.2, y + 4, .5, 'neat:#474d4b', on=lambda p: ([bolt(p, p.A(3.3), v, 1.1) for v in (2, p.h - 2)], weep(p, (p.A(3.3),), p.h - 2, (1, 2))))
            # the vision slit, in one leaf of a pair only (two of them stare); the other has the number of its room, worn to bars
            if s.left:
                slit = lambda p: (p.lay('#0e1214', p.box(3, 2.6, p.w - 3, p.h - 2.6, .2)), p.lay('#6f8684', p.box(3, 2.6, p.w - 3, p.h - 2.6, .2) * step((p.x + p.y) % 14, 5, 6) * step((p.x + p.y) % 14, 10, 9) * .45), bolts(p, 1.4, 7, .7))
                s.bx(4.6, 23.2, .3, 11.4, 27.6, 1, 'leaf:#565b52', on=slit)
                for y in (23.4, 26.8): s.bx(4.9, y, -.05, 11.1, y + .6, .3, 'iron')
                s.bx(5, 24, -.02, 8, 26.8, .3, 'neat:#5d635b', on=lambda p: (p.lift(p.box(1, 1, p.w - 1, 2, .3) * .05), rubbed(p, p.A(7.3), p.h * .5, 1.2, 1.6)))
                s.bx(7.1, 25, -.5, 7.6, 25.9, -.02, 'iron')
            else:
                old = lambda p: 1 - step(field(p, 6, 'worn'), .5, .64) * .9
                number = lambda p: ([p.lay(tone('#b5ae93'), p.box(x, 2.6, x + 1.9, p.h - 2.6, .3) * old(p) * .8, .5) for x in (3, 6, 10.4)], bolts(p, 1.3, r=.7), weep(p, (2, p.w - 2), 2, (2, 5), strength=.5))
                s.bx(5, 22.9, .6, 11.4, 27.9, 1, m, on=number)
            # rods, guides, lever
            for y0, y1 in ((.6, 14.6), (17, 30.7)): s.bx(12, y0, 0, 12.7, y1, .4, 'bare')
            for y in (3, 10.5, 21.2, 27.6): s.bx(11.6, y, -.2, 13.1, y + 1, .5, 'iron', skip=('south',))
            for y in (9.2, 20.8): s.bx(13.8, y, -.35, 15.7, y + 1.5, .5, 'iron')
            s.rod((12.35, 15.8), 1.7, -.3, 1, 'iron', on=lambda p: p.lift(-p.box(-9, 0, 999, .8, .2) * .1))
            s.rod((12.35, 15.8), .8, -1.1, -.3, 'bare', sides=6)
            with s.swing(-24, 12.35, 15.8): s.bx(6.2, 15.2, -1, 12.9, 16.4, -.35, 'bare', on=lambda p: p.lift(p.box(*p.AA(6.2, 9)[:1], 0, p.AA(6.2, 9)[1], p.h, 1) * .1))
            # behind: two flats, the same lever
            for y in (8.4, 20.6): s.bx(2.4, y, 3.3, 13.6, y + 1.4, 3.75, m)
            s.rod((12.35, 15.8), 1.3, 3.3, 4, 'iron')
            with s.swing(-24, 12.35, 15.8): s.bx(7, 15.2, 4, 12.9, 16.4, 4.4, 'bare')
    hung(k, 'heavy_bunker_door', build)


# --- Locked rooms --------------------------------------------------------------------------------------------------


@makes('vault_steel_door')
def vault_steel_door(k):
    """A strongroom's door: one thick slab with a border of screws, long barrel hinges, a handle of three spokes, a dial, a key
    plate somebody has been at with a drill; behind, the case with its works and the bolts it throws."""
    m, post = 'neat:#7d8885', 'neat:#666e6b'

    def build(s: Leaf):
        rim(s, post, z1=3.9, stop=3.1, on={'north': lambda p: weep(p, (1,), p.h * .3, (8, 20), strength=.3)})
        for y in (3.4, 22.6):
            s.cyl('y', (s.x(.8), -.45), .95, y, y + 6, 'stainless', sides=8, on=lambda p: [p.lift(-p.box(-9, v, 999, v + .8, .2) * .18) for v in (3.4, 7.8)])
            for y1 in (y - .5, y + 6): s.cyl('y', (s.x(.8), -.45), .6, y1, y1 + .5, 'iron', sides=6)

        def slab(p):
            frame(p, 2, 2, p.w - 2, p.h - 2, .7, .07)
            for y in np.linspace(3.6, 28, 7): [bolt(p, p.A(a), p.Y(y), .9) for a in (3.1, 12.9)]
            for a in (6.4, 9.6): [bolt(p, p.A(a), p.Y(y), .9) for y in (3.1, 28.5)]
            grubby(p, p.A(8), p.Y(14.4), 15, 14, .4)
            rubbed(p, p.A(4.6), p.Y(13), 4.4, 3.4), rubbed(p, p.A(11.2), p.Y(11.6), 4, 3)
            weep(p, [p.A(a) for a in (6.6, 9.3)], p.Y(23.6), (5, 14), (.8, 1.8), strength=.4)
            # the drill: four holes round the key plate, bright rims, filings run down
            for a, y in ((10.3, 18.6), (12.3, 18.9), (12.9, 16.9), (10.2, 16.3)):
                p.lay(BARE, p.disc(p.A(a), p.Y(y), 1.7) * .8, .7)
                p.lay('#141718', p.disc(p.A(a), p.Y(y), .9))
            for _, (a, y, b, w) in enumerate(((10, 15.2, 13.2, 14.5), (9.8, 19.8, 12.6, 20.4), (10.6, 14.2, 12.4, 13.2))): scratch(p, p.A(a), p.Y(y), p.A(b), p.Y(w), BARE, .5, .7)
            rusted(p, step(p.y, p.h - 9, p.h), .25, 'foot')

        def plate(p):
            rusted(p, step(p.y, p.h - 8, p.h) + step(p.y, 6, 0) * .4, .25, 'foot')

        def works(p):
            frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .6, .1)
            bolts(p, 2.6, 9, .8)
            panel(p, *(p.w * .18, p.h * .32, p.w * .82, p.h * .56), up=-.06)
            p.lay(tone('#a98f55'), p.box(p.w * .3, p.h * .4, p.w * .7, p.h * .48, .2) * .6, .5)
            weep(p, (3, p.w - 4), p.h * .5, (6, 14), strength=.3)
        with s.leaf():
            s.bx(1.15, .5, .9, 14.85, 30.85, 3, m, on={'north': plate, 'south': plate})
            s.bx(2.1, 1.6, .2, 13.9, 29.7, .9, m, on=slab)
            with s.only(**{s.free: True}):
                s.bx(14.85, .5, .9, 16, 30.85, 3, m)
                s.bx(14.3, .6, .35, 15.95, 30.75, .9, post, on=lambda p: [bolt(p, p.w / 2, p.Y(y), .7) for y in (3, 9, 15, 21, 27)])
            for y in (4.2, 23.4):
                s.bx(1.05, y, -.05, 3.7, y + 4.4, .5, 'stainless', on=lambda p: bolts(p, 1.6, r=.8, colour='dark'))
            # the handle: three arms with knobs, one worn brighter than the others
            s.rod((7.6, 14.6), 1.75, -.35, .2, 'iron', sides=10)
            s.rod((7.6, 14.6), 1.05, -1.5, -.35, 'stainless', sides=8, cap=lambda p: p.lift(p.disc(p.w * .4, p.h * .4, p.w * .2, 1) * .08))
            for t in (8, 128, 248):
                with s.swing(t, 7.6, 14.6):
                    s.bx(7.25, 15.2, -1.25, 7.95, 19.2, -.65, 'stainless')
                    s.bx(7, 19.2, -1.5, 8.2, 20.4, -.4, 'iron')
            # dial and key plate
            s.rod((7.6, 21.4), 1.5, -.25, .2, 'iron', sides=12, cap=_dial, detail=2)
            s.rod((7.6, 21.4), .7, -.75, -.25, 'stainless', sides=8)
            s.bx(10.6, 16.4, 0, 12.2, 18.8, .2, 'brass', detail=2, on=lambda p: (p.lay('#0f1213', p.disc(p.w / 2, p.h * .42, 1.3)), p.lay('#0f1213', p.box(p.w / 2 - .7, p.h * .42, p.w / 2 + .7, p.h * .72, .2)), bolt(p, p.w / 2, 1.3, .8), bolt(p, p.w / 2, p.h - 1.3, .8)))
            # a port of thick glass, no bigger than a hand
            s.bx(5.2, 24.4, -.15, 10, 27.6, .2, 'iron', on=_port)
            # behind: the case, the bars it throws
            s.bx(3.4, 8.6, 3, 12, 22.6, 3.7, post, on={'south': works})
            for y in (10.4, 15.2, 20): s.bx(12, y, 3, 14.7, y + 1.2, 3.55, 'stainless')
            for y0, y1 in ((1, 8.6), (22.6, 30.4)): s.bx(7.2, y0, 3, 8.4, y1, 3.5, 'stainless')
        with s.leaf(shut=False):                                        # thrown, once it stands open
            for y in (6, 11, 16, 21, 26): s.cyl('x', (y, 1.95), .75, *sorted((s.x(14.8), s.x(15.75))), 'stainless', sides=8, caps=(s.left, not s.left))
    hung(k, 'vault_steel_door', build, deep=4.1)


def _dial(p: Paint):
    d, a = np.hypot(p.x - p.w / 2, p.y - p.h / 2) / (p.w / 2), np.arctan2(p.y - p.h / 2, p.x - p.w / 2)
    tick = np.abs((a / (2 * np.pi) * 20) % 1 - .5) > .32
    p.lay('#b9b8a8', tick * step(d, .62, .68) * step(d, .94, .9) * .8)


def _port(p: Paint):
    """A small thick pane behind its bolted ring: dark, the sky in one corner of it."""
    bolts(p, 1.4, 5, .7)
    m = p.box(2.6, 1.7, p.w - 2.6, p.h - 1.7, .2)
    p.lay('#141b1e', m)
    p.lay('#7d9390', m * step((p.x + p.y), p.w * .55, p.w * .58) * step(p.x + p.y, p.w * .8, p.w * .76) * .55)
    p.lift(-np.clip(m - p.shift(m, .9, .9), 0, 1) * .06)


@makes('blast_airlock_door')
def blast_airlock_door(k):
    """A pressure door off a laboratory: a white slab with round corners in a black gasket, a porthole with corners to match, one
    long bar to work it, a lamp that says which way it stands."""
    m, post = 'neat:#a9aea6', 'neat:#7f8782'

    def build(s: Leaf):
        rim(s, post, z1=4.1, stop=3.5, on={'north': lambda p: weep(p, (1,), p.h * .2, (8, 26), colour=GRIME, strength=.4)})

        def round_(p, r=4, colour='#2a2e2f'):
            """Its corners taken off: the gasket shows there."""
            dx, dy = np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)
            out = (dx < r) * (dy < r) * step(np.hypot(r - dx, r - dy), r - .1, r + .3)
            p.lab[...] = p.lab * (1 - out[..., None]) + Paint(1, 1, 'flat').fill(Tone(colour, colour), .5).lab[:1, :1] * out[..., None]
            return out

        def front(p):
            p.lift(step(p.x, 3, 0) * .03)
            # a faint warning down the free edge and along the foot
            f = p.box(*p.AA(12.2, 14.2)[:1], p.Y(29), p.AA(12.2, 14.2)[1], p.Y(2.6), .2) + p.box(p.AA(1.8, 12.2)[0], p.Y(4.6), p.AA(1.8, 12.2)[1], p.Y(2.6), .2)
            worn = 1 - step(field(p, 9, 'worn'), .42, .6) * .9
            p.lay(tone('#a1905c'), f * worn * .5, .55), p.lay(tone('#5b5e58'), f * worn * (((p.x + p.y) % 9) < 4.5) * .55, .5)
            seam(p, 0, p.Y(17.8), p.w, p.Y(17.8), .7, .08), seam(p, 0, p.Y(10), p.w, p.Y(10), .7, .08)
            grubby(p, p.A(8), p.Y(13.6), 22, 7, .42)
            for a in (4, 12): weep(p, (p.A(a),), p.Y(13), (6, 16), (.8, 2.2), strength=.34)
            weep(p, [p.A(a) for a in (4.6, 8.4, 11)], p.Y(18.7), (6, 20), (1, 3), colour=GRIME, strength=.45)
            p.lay(GRIME, step(p.y + field(p, 14, 'mud') * 8, p.h - 6, p.h + 5) * .5, .5)
            for a, y, b, w in ((4, 8, 8.6, 7.1), (9, 9.4, 12, 8.8), (5, 6.4, 6.6, 6.2)): scratch(p, p.A(a), p.Y(y), p.A(b), p.Y(w), '#6e7571', .5, .6)
            round_(p)

        def back(p):
            seam(p, 0, p.Y(17.8), p.w, p.Y(17.8), .7, .08), seam(p, 0, p.Y(10), p.w, p.Y(10), .7, .08)
            weep(p, [p.A(a) for a in (4.6, 11)], p.Y(18.7), (6, 20), (1, 3), colour=GRIME, strength=.4)
            p.lay(GRIME, step(p.y + field(p, 14, 'mud') * 8, p.h - 6, p.h + 5) * .45, .5)
            round_(p)

        def ring(p):
            round_(p, 3, '#8d948d')
            for x, y in ((p.w / 2, 1.3), (p.w / 2, p.h - 1.3), (1.3, p.h * .3), (1.3, p.h * .7), (p.w - 1.3, p.h * .3), (p.w - 1.3, p.h * .7)): bolt(p, x, y, .8)

        def glass(p):
            p.fill(Tone('#1a2428', '#2b3a3e', '#47595b', '#6d8281'), .3 + (field(p, 20, 'in', octaves=2) - .5) * .3)
            d = p.x + p.y
            p.lay('#93a9a5', (step(d, p.w * .5, p.w * .54) * step(d, p.w * .84, p.w * .8) + step(d, p.w * .92, p.w * .95) * step(d, p.w * 1.05, p.w * 1.02)) * .4)
            p.lay(DUST, step(p.y + field(p, 9, 'dust') * 8, p.h - 5, p.h + 5) * .45, .6)
            round_(p, 2.6, '#262a2b')
        with s.leaf():
            s.bx(1.15, .5, 1.1, 14.85, 30.85, 3.2, 'seal')
            with s.only(**{s.free: True}):
                s.bx(14.85, .5, 1.1, 15.96, 30.85, 3.2, 'seal')
                s.bx(14.85, 1, .7, 15.7, 30.3, 1.1, m)
            s.bx(1.7, 1, .4, 14.3, 30.3, 1.1, m, on=front, skip=('south',))
            s.bx(1.7, 1, 3.2, 14.3, 30.3, 3.7, m, on={'south': back}, skip=('north',))
            for z0, z1, zg, f in ((-.1, .4, .12, 'north'), (3.7, 4.1, 3.88, 'south')):
                for a0, a1, y0, y1 in ((4.2, 5.4, 18.8, 27.6), (10.4, 11.6, 18.8, 27.6), (5.4, 10.4, 18.8, 20), (5.4, 10.4, 26.4, 27.6)):
                    s.bx(a0, y0, z0, a1, y1, z1, 'stainless', on={f: lambda p: bolt(p, p.w / 2, p.h / 2, .8)} if a1 - a0 > 3 else {f: lambda p: [bolt(p, p.w / 2, p.h * t, .8) for t in (.08, .5, .92)]})
                s.bx(5.4, 20, min(zg, z0 + .3), 10.4, 26.4, max(zg, z0 + .3), 'seal', on={f: glass}, only=(f,), hollow=True)
            for key, colour, lit in ((dict(open=False), '#a8703f', 9), (dict(shut=False), '#7f9f7c', 9)):
                with s.leaf(**key): s.bx(5.6, 28.1, .1, 10.2, 28.8, .4, f'glow:{colour}', lit=lit, only=('north',), hollow=True)
            s.bx(5.2, 27.85, .22, 10.6, 29.05, .4, 'iron')
            # the bar and what carries it
            for a in (3.4, 11.7): s.bx(a, 13.2, -1.2, a + .9, 15.2, .4, post, on=lambda p: bolt(p, p.w / 2, p.h / 2, .6))
            s.cyl('x', (14.2, -1.35), .62, *sorted((s.x(2.8), s.x(13.2))), 'stainless', sides=8, on=lambda p: p.lay(tone('#8c8a7c'), p.box(-99, p.h * .3, 999, p.h * .62, 2) * .3))
            s.bx(3.2, 13.6, 3.7, 12.8, 14.6, 4.1, 'stainless')
            # a relief valve with its cap on a chain
            s.rod((4, 7.4), 1, -.35, .4, 'iron', sides=8, cap=lambda p: p.lay('#8b4b3d', p.disc(p.w / 2, p.h / 2, p.w * .3) * .8))
            for y in (5.4, 24.6): s.bx(.4, y, -.15, 2.9, y + 2.4, .4, 'stainless', on=lambda p: bolts(p, 1.4, r=.7))
        for y in (5.2, 24.4): s.cyl('y', (s.x(.6), -.3), .55, y, y + 2.8, 'iron', sides=6)
    hung(k, 'blast_airlock_door', build, deep=4.3)


@makes('armory_grate_door')
def armory_grate_door(k):
    """A gate of round bar welded into a frame of flat iron: a lock box behind a plate that keeps arms out, pins one could lift it
    off if it were not for the collar, and a hasp whose padlock hangs open."""
    m = 'leaf:#59605a'

    def build(s: Leaf):
        rim(s, m, z1=3, stop=None, sill='iron')
        flat = lambda p: rusted(p, step(p.y, p.h - 14, p.h) * .9 + .12, .2, 'bar', p.w)
        with s.leaf():
            for a0, a1 in ((1.15, 2.7), (13.3, 14.85)): s.bx(a0, .7, .8, a1, 30.8, 2.4, m, on={'north': flat, 'south': flat})
            for y0, y1 in ((.7, 2.5), (29.2, 30.8)): s.bx(2.7, y0, .9, 13.3, y1, 2.3, m, on={'north': flat, 'south': flat})
            with s.only(**{s.free: True}): s.bx(14.85, .7, 1.1, 15.96, 30.8, 2.1, m)

            def cross(p):
                for i in range(5):
                    x = p.A(4.1 + i * 1.95)
                    p.lift(-p.box(x - 1.5, 0, x + 1.5, p.h, .8) * .05)
                    p.lay(OLDWELD, (p.disc(x - 1, 1, .9) + p.disc(x + 1, 1, .9) + p.disc(x, p.h - .9, 1)) * .8, .5)
                    weep(p, (x,), p.h * .5, (2, 5), (.8, 1.6), strength=.5)
            for y in (8.2, 21.4): s.bx(2.7, y, .95, 13.3, y + 1.3, 2.25, m, on={'north': cross, 'south': cross})
            for i in range(5):
                a = 4.1 + i * 1.95
                if i == 1:                                              # somebody tried a jack on this one
                    s.tube([(s.x(a), 2.4, 1.6), (s.x(a), 9, 1.6), (s.x(a - .5), 12, 1.45), (s.x(a - .75), 15, 1.35), (s.x(a - .4), 18, 1.5), (s.x(a), 21.5, 1.6), (s.x(a), 29.3, 1.6)], .46, 'iron', sides=5, ends=False)
                else: s.cyl('y', (s.x(a), 1.6), .46, 2.4, 29.3, 'iron', sides=6, caps=(False, False), on=lambda p: weep(p, (p.around * .3, p.around * .7), p.h * .3, (6, 20), strength=.4))

            def shield(p):
                bolts(p, 1.8, r=.8)
                grubby(p, p.w * .5, p.h * .5, p.w * .5, p.h * .3)
                rubbed(p, p.A(10.6), p.Y(12.4), 3.4, 2.6)
                weep(p, (2, p.w - 2), 2, (6, 14), strength=.4)
            s.bx(8.7, 11, .5, 14.7, 19.4, .8, m, on={'north': shield})
            s.bx(8.7, 11, 2.4, 14.7, 19.4, 2.7, m, on={'south': shield})
            s.bx(10.2, 12.6, -.35, 14.5, 17.6, .5, 'iron', on=lambda p: (bolts(p, 1.3, r=.7), p.lay('#0c0f10', p.disc(p.A(13), p.Y(16.2), 1) + p.box(p.A(13) - .5, p.Y(16.2), p.A(13) + .5, p.Y(15), .2)), p.lay('#a08a52', np.clip(p.disc(p.A(13), p.Y(16), 1.9) - p.disc(p.A(13), p.Y(16), 1.3), 0, 1) * .5)))
            s.tube([(s.x(11), 13.3, -.3), (s.x(11), 13.3, -1.3), (s.x(11), 16.9, -1.3), (s.x(11), 16.9, -.3)], .32, 'bare', sides=5, ends=False)
            s.bx(10.6, 12.8, 2.7, 14.2, 17.4, 3.2, 'iron')
            # hasp and padlock on the free edge
            s.bx(11.6, 23.6, .45, 15.4, 24.9, .8, 'iron', on=lambda p: bolts(p, 1.2, r=.6))
            s.tube([(s.x(13.9), 23.3, .3), (s.x(13.9), 24.2, -.3), (s.x(13), 24.3, -.3), (s.x(12.95), 23.2, -.2)], .18, 'bare', sides=4)
            with s.swing(14, 13.4, 23): s.bx(12.6, 21.3, -.65, 14.4, 23.1, .1, 'brass', on=lambda p: p.lay('#14181a', p.disc(p.w / 2, p.h * .55, .8)))
            for y in (3.4, 14, 26): s.bx(1, y, .35, 3.4, y + 1.7, .8, 'iron', on=lambda p: bolts(p, 1.3, r=.6))
        for y in (3.1, 13.7, 25.7):
            s.cyl('y', (s.x(.75), .1), .6, y, y + 2.3, 'iron', sides=6, on=lambda p: p.lift(-p.box(-9, 1.9, 999, 2.6, .2) * .16))
    hung(k, 'armory_grate_door', build, deep=3.6)


# --- Hospitals -----------------------------------------------------------------------------------------------------


@makes('hospital_swing_door')
def hospital_swing_door(k):
    """A ward's door, pushed open with beds for years: scarred at the height of their rails, kicked bright along its foot; a bar
    to lean on, a plate for the hand, a tall narrow window, papered over from inside on every other one."""
    m, post = 'neat:#8f9f94', 'neat:#a3a79b'

    def build(s: Leaf):
        rim(s, post, z1=3.8, stop=2.95, sill='stainless', on={'north': lambda p: (weep(p, (1,), p.h * .4, (8, 24), colour=GRIME, strength=.35), rusted(p, step(p.y, p.h - 8, p.h), .3, 'foot'))})
        for y in (3, 14.6, 26.4):
            s.cyl('y', (s.x(.85), .2), .5, y, y + 2.6, 'stainless', sides=6, on=lambda p: [p.lift(-p.box(-9, v, 999, v + .6, .2) * .15) for v in (1.5, 3.2)])

        def scars(p, seed):
            r = p.rng('bed', seed)
            for y, n in ((10.8, 7), (9.4, 5)):                          # where the rails of beds hit it
                for i in range(n):
                    x, w = r.uniform(.0, .75) * p.w, r.uniform(3, 11)
                    scratch(p, x, p.Y(y) + r.normal(0, .9), x + w, p.Y(y) + r.normal(0, .9), (BARE, '#6d776f')[i % 2], r.uniform(.4, 1), .75)
            p.lift(-p.box(-9, p.Y(11.6), 999, p.Y(8.8), 2) * .03)
            for i in range(3): rubbed(p, p.A(14.7), p.Y((18.6, 11, 24.8)[i]), 1.8, (6, 4, 3)[i], i, strength=.8)
            p.lay(GRIME, p.runs('wet', seed, count=4, top=0, length=(20, 50), width=(1, 4), soft=.9) * .3, .8)

        def front(p):
            scars(p, 0)
            grubby(p, p.A(11), p.Y(17), 14, 11, .36)

        def back(p):
            scars(p, 1)
            grubby(p, p.A(11), p.Y(16), 13, 12, .36)

        def kick(p):
            p.lift(step(p.y, 1.2, 0) * .05), p.lift((step(p.y, p.h * .75, p.h * .2) - .5) * .03)
            for x in (2, p.w - 2):
                for y in (2, p.h - 2): bolt(p, x, y, .8)
            # one long low mark where the bumpers of beds have pushed it, a heel's or two under it
            p.lay('#4d5352', step(np.abs(p.y - p.h * .46 - (field(p, 20, 'rub') - .5) * 2), 1.3, .3) * p.box(3, 0, p.w - 3, p.h, 5) * .38)
            r = p.rng('scuff')
            for i in range(3):
                x, y, w = (.12 + .3 * i + .08 * r.random()) * p.w, (.64 + .14 * r.random()) * p.h, r.uniform(3, 6)
                p.lay('#3a3f3f', p.draw(lambda d, at: d.line([at(x, y), at(x + w * .5, y - .6), at(x + w, y - .4)], fill=255, width=4, joint='curve'), .4) * .42)
            p.lay(GRIME, step(p.y, p.h - 2.5, p.h + .5) * .5, .5)
            rusted(p, step(p.y, p.h - 1.6, p.h), .22, 'edge')
        hand = lambda p: (bolts(p, 1.2, r=.6), p.lift(p.box(p.w * .2, p.h * .2, p.w * .8, p.h * .8, 3) * .07), grubby(p, p.w * .5, p.h * .85, p.w * .5, p.h * .25, .3))

        def glass(p, covered=False):
            p.fill(Tone('#1c282b', '#2e3f42', '#4b6060', '#75908b'), .34 + (field(p, 16, 'in', octaves=2) - .5) * .3)
            if covered:                                                 # newspaper taped up inside
                p.lay(tone('#a89c78'), p.box(-9, 1.5, 99, p.h * .8 + 2), .45 + (field(p, 14, 'paper') - .5) * .5)
                for y in np.arange(5, p.h * .78, 2.4): p.lay('#5d5a4c', p.box(1, y, p.w * (.45 + .5 * ((y * 7) % 3) / 3), y + .9, .2) * .4)
                p.lay('#5a4a32', step(field(p, 12, 'damp'), .6, .8) * .35)
            d = p.x + p.y * .6
            p.lay('#a3b8b1', (step(d, 7, 8) * step(d, 13, 12) + step(d, 15, 15.6) * step(d, 17.4, 17)) * (.22 if covered else .42))
            p.lay(DUST, step(p.y + field(p, 8, 'dust') * 6, p.h - 4, p.h + 4) * .45, .6)
        with s.leaf():
            s.bx(1.15, .5, 1, 14.85, 30.85, 2.9, m, on={'north': front, 'south': back})
            with s.only(**{s.free: True}):                              # where two meet: more of the leaf, then a rubber lip
                s.bx(14.85, .5, 1, 15.5, 30.85, 2.9, m)
                s.bx(15.5, .5, 1.3, 15.96, 30.85, 2.6, 'seal')
            for f, z0, z1 in (('north', .8, 1), ('south', 2.9, 3.1)): s.bx(1.4, .8, z0, 14.6, 6.8, z1, 'stainless', on={f: kick}, skip=('south' if f == 'north' else 'north',))
            # the window in its rubber
            for f, z0, z1, zg in (('north', .55, 1, .85), ('south', 2.9, 3.35, 3.05)):
                a0, a1, y0, y1 = 8.6, 12.8, 19.4, 28.8
                for b0, b1, c0, c1 in ((a0, a0 + .7, y0, y1), (a1 - .7, a1, y0, y1), (a0 + .7, a1 - .7, y0, y0 + .7), (a0 + .7, a1 - .7, y1 - .7, y1)): s.bx(b0, c0, z0, b1, c1, z1, 'seal')
                for n in (0, 1):
                    with s.only(every=('x', 2, n)): s.bx(a0 + .7, y0 + .7, min(zg, 1.9), a1 - .7, y1 - .7, max(zg, 1.9), 'seal', only=(f,), on={f: lambda p, n=n: glass(p, n == 1)}, hollow=True)
            # to lean on, going in
            for a in (3, 12.2): s.bx(a, 12, -.75, a + 1, 13.9, 1, 'stainless', on=lambda p: bolt(p, p.w / 2, p.h / 2, .6))
            s.cyl('x', (12.95, -.8), .6, *sorted((s.x(2.2), s.x(14))), 'stainless', sides=8, on=lambda p: (p.lay(tone('#8b8d80'), p.box(p.w * .1, p.h * .3, 999, p.h * .75, 3) * .3)))
            s.bx(10.6, 15, .8, 13.8, 18.6, 1, 'stainless', on=hand)
            # and a plate and a pull, coming out
            s.bx(10.8, 11.2, 2.9, 13.6, 18.6, 3.1, 'stainless', on={'south': hand})
            s.tube([(s.x(12.2), 12.3, 3), (s.x(12.2), 12.3, 4.2), (s.x(12.2), 17.5, 4.2), (s.x(12.2), 17.5, 3)], .4, 'stainless', sides=6, ends=False)
            s.bx(2.6, 28.4, 2.9, 7.2, 30.2, 4, post, on={'south': lambda p: seam(p, p.w * .3, 0, p.w * .3, p.h)})
            # what room it is: a bed, on a plate
            s.bx(3.2, 21.6, .85, 6.8, 25.2, 1, 'plastic:#a9ac9e', on=_bed, detail=2)
    hung(k, 'hospital_swing_door', build, deep=4.1)


def _bed(p: Paint):
    ink, w, h = tone('#3f5c60'), p.w, p.h
    p.lift(-np.clip(1 - p.box(.8, .8, w - .8, h - .8, .3), 0, 1) * .06)
    q = p.box(w * .16, h * .28, w * .24, h * .8, .2) + p.box(w * .16, h * .56, w * .86, h * .66, .2) + p.box(w * .78, h * .6, w * .86, h * .8, .2) + p.disc(w * .36, h * .45, h * .085) + p.box(w * .48, h * .42, w * .86, h * .53, .4)
    p.lay(ink, np.clip(q, 0, 1) * .85, .5)


# --- Gates of three blocks -----------------------------------------------------------------------------------------


def ring(s: Solid, a: float, y: float, z: float, r: float, thick: float, mat, n: int = 16, sides: int = 5, x=None) -> None:
    """A round bar bent to a ring, facing the front."""
    cx = (x or (lambda v: v))(a)

    def at(i, k):
        t, u = 2 * math.pi * i / n, 2 * math.pi * (k + .5) / sides
        far = r + thick * math.cos(u)
        return np.array((cx + far * math.cos(t), y + far * math.sin(t), z + thick * math.sin(u)))
    for i in range(n):
        t = 2 * math.pi * (i + .5) / n
        core = np.array((cx + r * math.cos(t), y + r * math.sin(t), z))
        for k in range(sides):
            q = [at(i, k), at(i, k + 1), at(i + 1, k + 1), at(i + 1, k)]
            if np.cross(q[1] - q[0], q[3] - q[0]) @ (sum(q) / 4 - core) < 0: q = [q[3], q[2], q[1], q[0]]
            s.quad(q, mat)


@makes('hermetic_blast_door')
def hermetic_blast_door(k):
    """Two leaves of thick plate that shut against rubber: a wheel of eight spokes on one of them drives bolts into the other, the
    sill and the head. Opened, they fold back into the passage."""
    m, post = 'leaf:#647377', 'leaf:#565f60'
    s = Leaf('hermetic_blast_door')

    def side(hinge):
        s.hang(hinge, 32)
        main = hinge == 'left'                                          # this one has the wheel, and overlaps the other
        s.bx(0, 0, 4.8, 1, 48, 11.2, post, skip=('down', 'up'), on={'north': lambda p: (weep(p, (1,), p.h * .1, (20, 60), strength=.4), [bolt(p, p.w / 2, p.h * t, .8) for t in np.linspace(.05, .95, 9)])})
        s.bx(1, .35, 9.9, 2, 47, 11, {'north': 'seal', 'all': post}, skip=('up', 'down', 'east' if s.left else 'west'))

        def front(p):
            p.lift(-p.box(p.AA(2.6, 14)[0], p.Y(45), p.AA(2.6, 14)[1], p.Y(3), 2) * .02)
            weep(p, [p.A(a) for a in (3.4, 6, 9.6, 12.4)], p.Y(29.4), (10, 34), (1, 3), strength=.42)
            weep(p, [p.A(a) for a in (4.2, 11)], p.Y(43), (10, 30), (1, 3), strength=.36)
            weep(p, [p.A(a) for a in (3, 8, 13)], p.Y(14.6), (5, 18), (1, 2.4), strength=.45)
            rusted(p, step(p.y, p.Y(8), p.Y(1.5)), .3, 'foot')
            grubby(p, p.A(10 if main else 13), p.Y(22), 15, 14, .36)
            if main:
                for t in np.linspace(0, 330, 12):                       # knuckles and gloves round the wheel
                    q = math.radians(t)
                    if int(t) % 90: rubbed(p, p.A(9.6) + math.cos(q) * 11.4, p.Y(22) + math.sin(q) * 11.4, 1.8, 1.8, int(t), strength=.55)
            else:                                                       # its number in the row: three bars, sprayed through a stencil
                worn = 1 - step(field(p, 8, 'worn'), .5, .64) * .85
                for i in range(3): p.lay(tone('#b4b2a2'), p.box(p.AA(5 + i * 2.6, 6.5 + i * 2.6)[0], p.Y(41.4), p.AA(5 + i * 2.6, 6.5 + i * 2.6)[1], p.Y(34.4), .4) * worn * .7, .5)
                p.lay(tone('#b4b2a2'), p.box(p.AA(5, 11.7)[0], p.Y(33.4), p.AA(5, 11.7)[1], p.Y(32.7), .3) * worn * .7, .5)

        def hazard(p):
            worn = 1 - step(field(p, 12, 'worn'), .5, .66) * .92
            rub = 1 - step(np.abs(p.y - p.Y(21)), 26, 8) * .55
            p.lay(tone('#a48d4e'), worn * rub * .8, .5)
            p.lay(tone('#3d403e'), worn * rub * (((p.x * (1 if main else -1) + p.y) % 11) < 5.5) * .85, .5)
            rusted(p, step(p.y, p.Y(8), p.Y(1.5)) + .1, .14, 'edge')

        def back(p):
            weep(p, [p.A(a) for a in (4, 9, 13)], p.Y(30.4), (10, 34), (1, 3), strength=.36)
            rusted(p, step(p.y, p.Y(8), p.Y(1.5)), .3, 'foot')
        with s.leaf(hinge):
            s.bx(1.2, .5, 6.6, 15.95, 46.8, 9.7, m, on={'north': front, 'south': back})
            for a0, a1, on in ((1.2, 2.8, None), (13.8, 15.95, hazard)): s.bx(a0, .5, 6, a1, 46.8, 6.6, m, on={'north': on} if on else lambda p: weep(p, (1.5,), p.Y(40), (10, 40), (1, 2), strength=.4))
            for y0, y1 in ((.5, 2.6), (44.8, 46.8)): s.bx(2.8, y0, 6, 13.8, y1, 6.6, m)
            for y in (13.6, 29.2): s.bx(2.8, y, 5.7, 13.8, y + 1.7, 6.6, m, on=lambda p: (bolts(p, 1.7, 9, .8), p.lift(-p.box(0, p.h - .8, p.w, p.h, .2) * .08)))
            for y in (12, 30.6): s.bx(2.6, y, 9.7, 14.4, y + 1.8, 10.3, m)
            for y in (4, 21, 38):
                s.bx(1.05, y, 5.5, 4.4, y + 4.6, 6, 'iron', on=lambda p: (bolts(p, 1.8, r=.9), weep(p, (2, p.w - 2), p.h - 2, (1, 2))))
            # rods up and down
            for y0, y1 in ((.7, 10.8), (33, 46.6)):
                s.cyl('y', (s.x(9.6), 5.6), .6, y0, y1, 'bare', sides=6, caps=(False, False))
                for y in (y0 + 1.4, y1 - 3): s.bx(8.5, y, 5, 10.7, y + 1.5, 6.6, 'iron', skip=('south',))
            if main:
                s.cyl('x', (22, 6.05), .75, *sorted((s.x(10), s.x(18.6))), 'bare', sides=8, caps=(True, True))
                for a in (12.6, 14.6): s.bx(a, 20.8, 5.2, a + 1.1, 23.2, 6.6, 'iron', skip=('south',))
                s.rod((9.6, 22), 2.6, 5.3, 6.6, 'iron', sides=10, cap=lambda p: bolts(p, 3.2, r=.8))
                s.cyl('y', (s.x(9.6), 5.9), .6, 24, 33, 'bare', sides=6, caps=(False, False))
                s.cyl('y', (s.x(9.6), 5.9), .6, 10.8, 20, 'bare', sides=6, caps=(False, False))
                s.rod((9.6, 22), 1.05, 3.4, 5.3, 'stainless', sides=8)
                ring(s, 9.6, 22, 3.9, 4.9, .5, 'leaf:#8c4b3f', x=s.measure())
                for t in range(8):
                    with s.swing(t * 45 + 8, 9.6, 22): s.bx(9.3, 22.9, 3.65, 9.9, 26.8, 4.15, 'leaf:#8c4b3f', skip=('up', 'down'))
                s.rod((9.6, 22), 1.3, 9.7, 10.5, 'iron')
                with s.swing(-30, 9.6, 22): s.bx(4.6, 21.4, 10.5, 10.4, 22.6, 11, 'bare')
            else:
                for a in (12.8, 14.6): s.bx(a, 20.6, 4.9, a + 1.2, 23.4, 6.6, 'iron', skip=('south',), on=lambda p: weep(p, (1,), p.h * .5, (1, 3)))
                s.rod((8, 24.6), 1.7, 5.7, 6.6, 'iron', sides=10, cap=_gauge, detail=2)
                s.tube([(s.x(8), 22.9, 6.2), (s.x(8), 19.4, 6.2), (s.x(5.8), 17.6, 6.2), (s.x(5.8), 15.6, 6.2)], .28, 'bare', sides=4)
                s.cyl('y', (s.x(11.6), 4.9), .5, 15.6, 28.4, 'bare', sides=6)
                for y in (16, 27.2): s.bx(11.2, y, 5.1, 12, y + .8, 6.6, 'iron', skip=('south',))
        for y in (3.7, 20.7, 37.7):
            s.cyl('y', (s.x(.85), 5.4), .8, y, y + 5.2, 'iron', sides=8, on=lambda p: [p.lift(-p.box(-9, v, 999, v + .8, .2) * .16) for v in (3.2, 6.6)])
    side('left'), side('right')
    s.box((0, 47, 4.9), (32, 48, 11.1), post, skip=('west', 'east'), on={'north': lambda p: weep(p, (8, 50), 1, (1, 2))})
    s.box((2, 46, 9.9), (30, 47, 11), {'north': 'seal', 'all': post}, skip=('west', 'east', 'up'))
    s.box((0, 0, 4.9), (32, .35, 11.1), 'bare', skip=('west', 'east', 'down'), on={'up': lambda p: p.lift(p.box(p.w * .2, 0, p.w * .8, p.h, 6) * .06)})
    k._bake(s)
    away = {'left': turn_about(True, 10.8, -.1, 32), 'right': turn_about(False, 10.8, -.1)}
    bulkhead(k, 'hermetic_blast_door', s, s.opened(away), 'hinge', ('left', 'right'))


def _gauge(p: Paint):
    """A pressure gauge: pale face, ticks, its needle at rest, half the glass misted."""
    c, r = p.w / 2, p.w / 2
    d, a = np.hypot(p.x - c, p.y - c) / r, np.degrees(np.arctan2(p.y - c, p.x - c))
    p.lay(tone('#b9b9a8'), step(d, .76, .7), .55)
    p.lay('#33383a', step(d, .7, .66) * step(d, .5, .54) * (((a + 360) % 30) < 9) * (np.abs(a - 90) > 40) * .8)
    p.lay('#93463a', step(d, .7, .66) * step(d, .5, .54) * (a > -40) * (a < 45) * .7)
    p.lay('#22272a', p.draw(lambda q, at: q.line([at(c, c), at(c - r * .46, c + r * .3)], fill=255, width=6)))
    p.lay('#22272a', p.disc(c, c, r * .13))
    p.lay(DUST, step(p.y, p.h * .5, p.h * .8) * step(d, .74, .7) * .4)


@makes('heavy_bulkhead_door')
def heavy_bulkhead_door(k):
    """The big one: two halves on rollers that meet in the middle under a round lock, ribbed like a ship's side, in steel guides
    a hand thick. Open, their edges stand in the guides."""
    m, post = 'leaf:#7f847e', 'leaf:#5e6360'
    s = Leaf('heavy_bulkhead_door')
    white = tone('#c0bda9')

    def half(hinge):
        s.hang(hinge, 48)
        main = hinge == 'left'
        post_on = lambda p: (weep(p, (3, p.w - 3), p.h * .06, (20, 70), (1, 3), strength=.42), [bolt(p, p.w / 2, p.h * t, 1) for t in np.linspace(.05, .95, 9)], rusted(p, step(p.y, p.h - 18, p.h), .36, 'foot'))
        s.bx(0, 0, 4, 3.2, 48, 5.6, post, skip=('down', 'up'), on={'north': post_on})
        s.bx(0, 0, 10.4, 3.2, 48, 12, post, skip=('down', 'up'), on={'south': post_on})
        s.bx(0, 0, 5.6, .5, 48, 10.4, 'gap', only=('east' if not s.left else 'west',), hollow=True)

        def front(p):
            for y in (14, 27, 40): p.lift(-step(np.abs(p.y - p.Y(y - 2.6)), 6, 0) * .025)
            worn = 1 - step(field(p, 10, 'worn'), .52, .68) * .88
            if not main:                                                # its number, taller than a man's chest: four bars, one across
                for i in range(4): p.lay(white, p.box(p.AA(5.4 + i * 2.6, 6.9 + i * 2.6)[0], p.Y(37.4), p.AA(5.4 + i * 2.6, 6.9 + i * 2.6)[1], p.Y(28.4), .4) * worn * .66, .5)
            weep(p, [p.A(a) for a in (5, 8.6, 11, 15.4)], p.Y(38.6), (10, 40), (1.4, 4), strength=.42)
            weep(p, [p.A(a) for a in (4.4, 7, 13, 16.6)], p.Y(25.6), (10, 34), (1.4, 3.4), strength=.45)
            weep(p, [p.A(a) for a in (6, 10, 14.6, 20)], p.Y(12.4), (6, 20), (1.4, 3), strength=.5)
            weep(p, [p.A(a) for a in (9, 18)], 4, (30, 80), (3, 8), colour=GRIME, strength=.42)
            rusted(p, step(p.y, p.Y(9), p.Y(1)), .42, 'sill')
            for a, y, b, w in ((6, 20, 14, 18.6), (4.6, 17, 9, 16.6), (12, 33, 17, 34.4)): scratch(p, p.A(a), p.Y(y), p.A(b), p.Y(w), BARE, .8, .6)
            dent(p, p.A(9.4), p.Y(19), 9, .06)

        def back(p):
            weep(p, [p.A(a) for a in (6, 13, 20)], p.Y(31.8), (10, 36), (1.4, 3.4), strength=.42)
            weep(p, [p.A(a) for a in (8, 17)], p.Y(11.8), (5, 16), (1.4, 3), strength=.4)
            rusted(p, step(p.y, p.Y(9), p.Y(1)), .36, 'sill')

        def edge(p):
            worn = 1 - step(field(p, 12, 'worn'), .54, .68) * .92
            lean = p.x * (1 if main else -1) + p.y
            p.lay(tone('#a48d4e'), worn * .78, .5), p.lay(tone('#3d403e'), worn * ((lean % 13) < 6.5) * .85, .5)
            rusted(p, step(p.y, p.Y(9), p.Y(1)) + .1, .16, 'edge')
        rib = lambda p: (bolts(p, 2.4, 16, 1), p.lift(-p.box(0, p.h - 1, p.w, p.h, .3) * .08), weep(p, [p.w * t for t in (.2, .7)], p.h * .6, (2, 5), strength=.5))
        with s.leaf(hinge):
            s.bx(.7, .6, 6.6, 23.95, 45.2, 9.6, m, on={'north': front, 'south': back})
            s.bx(21.4, .6, 6, 23.95, 45.2, 6.6, m, on={'north': edge})
            s.bx(3.4, .6, 6, 5, 45.2, 6.6, m, on=lambda p: weep(p, (1.6,), p.Y(38), (10, 40), (1, 2), strength=.4))
            for y0, y1 in ((.6, 3), (43, 45.2)): s.bx(5, y0, 6, 21.4, y1, 6.6, m)
            for y in (13, 26, 39): s.bx(5, y - .9, 5.3, 21.4, y + .9, 6.6, m, on={'north': rib})
            for y in (12, 32): s.bx(4, y, 9.6, 22, y + 2.2, 10.2, m, on={'south': rib})
        with s.leaf(hinge, open=False):                                 # in the wall with the rest once it is open
            # the lock, half of it on each
            c = lambda r, t0=90, t1=270, n=8: [(23.95 + r * math.cos(math.radians(t0 + (t1 - t0) * i / n)), 22 + r * math.sin(math.radians(t0 + (t1 - t0) * i / n))) for i in range(n + 1)]

            def drum(p):
                d = np.hypot(p.x - p.A(23.95), p.y - p.Y(22)) / p.k
                p.lift(-np.exp(-((d - 5.7) / .35) ** 2) * .16 + np.exp(-((d - 6.1) / .3) ** 2) * .05)
                for t in range(100, 270, 20): bolt(p, p.A(23.95 + 6.6 * math.cos(math.radians(t))), p.Y(22 + 6.6 * math.sin(math.radians(t))), 1)
                weep(p, [p.A(a) for a in (18.4, 20.6)], p.Y(17), (2, 6), strength=.5)
            s.prism(c(7.4), 4.7, 6, 'leaf:#6c716c', on=drum)
            s.prism(c(4.4, n=6), 4, 4.7, 'iron', on=lambda p: p.lift(-np.exp(-((np.hypot(p.x - p.A(23.95), p.y - p.Y(22)) / p.k - 3.4) / .3) ** 2) * .15))
            s.prism(c(2, n=4), 3.4, 4, 'stainless')
            for t in (112, 146, 214, 248):                              # arms that reach from the drum over the plate
                q = math.radians(t)
                with s.swing(t - 90, 23.95, 22): s.bx(23.35, 26.2, 3.9, 24.55, 31.4, 4.7, 'iron', on=lambda p: bolt(p, p.w / 2, 2.4, .9))
            for y in (8, 35.6):                                         # dogs across the joint
                if main: s.bx(20.8, y, 5, 27, y + 1.7, 5.9, 'bare', on=lambda p: p.lift(p.box(p.w * .4, 0, p.w * .6, p.h, 2) * .06))
                for a in ((21.4, 23) if main else (21.6,)): s.bx(a, y - .6, 4.6, a + 1, y + 2.3, 6, 'iron', skip=('south',))
            if main: s.bx(16.4, 20.9, 9.6, 23.5, 23.1, 10.3, 'iron')
        for y in (6, 17, 30, 41): s.bx(2.4, y, 3.4, 4.6, y + 2.6, 4, 'iron', on={'north': lambda p: (bolt(p, p.w / 2, p.h / 2, 1.3), weep(p, (p.w / 2,), p.h * .7, (1, 3)))})
    half('left'), half('right')

    def beam(p):
        worn = 1 - step(field(p, 14, 'worn'), .5, .66) * .9
        x0, x1 = p.w * .30, p.w * .70
        p.lay(tone('#a48d4e'), p.box(x0, 1.6, x1, p.h - 1.4, .3) * worn * .7, .5), p.lay(tone('#3d403e'), p.box(x0, 1.6, x1, p.h - 1.4, .3) * worn * (((p.x + p.y) % 13) < 6.5) * .8, .5)
        bolts(p, 2, 16, 1)
        weep(p, [p.w * t for t in (.06, .2, .5, .83, .95)], p.h * .5, (2, 5), strength=.5)
    s.box((0, 45.3, 3.8), (48, 48, 12.2), post, skip=('west', 'east'), on={'north': beam, 'south': lambda p: bolts(p, 2, 16, 1)})
    s.box((0, 0, 3.8), (48, .45, 12.2), 'bare', skip=('west', 'east', 'down'), on={'up': lambda p: (seam(p, 0, p.h * .36, p.w, p.h * .36, 1, .16), seam(p, 0, p.h * .64, p.w, p.h * .64, 1, .16), rusted(p, 1 - p.box(p.w * .3, 0, p.w * .7, p.h, 9), .3, 'worn'))})
    for x in (7, 40):                                                   # a lamp to each side of the beam
        s.cyl('z', (x, 46.6), .85, 2.9, 3.8, 'glow:#874f3c', sides=8, lit=3)
        s.cyl('z', (x, 46.6), 1.15, 3.4, 3.8, 'iron', sides=8)
    k._bake(s)
    slide = lambda by: (lambda q, way: q if way else q + np.array((by, 0, 0)))
    away = s.opened({'left': slide(20.2), 'right': slide(-20.2)}, {'left': (44.2, 47.4), 'right': (.6, 3.8)})
    bulkhead(k, 'heavy_bulkhead_door', s, away, 'col', ('left', 'center', 'right'))


# --- Glass one sees through ----------------------------------------------------------------------------------------


def glass(bw: int, bh: int, key: str, colour, clear: float, sky: float, dust: float) -> Paint:
    """A sheet of glass that goes on over the wall: {@code clear}, how little of it there is; slanting bands of sky that cross many
    panes; the grey of rain and dust in streaks."""
    p = Paint(bw, bh, 'glass', key).fill(Tone('#2c3a3a', '#51655f', '#7f958d', '#b0c2b9', '#d3dcd2') if colour is None else colour, .5)
    a = clear + (p.cloud(60, 'a', octaves=2) - .5) * .1
    u = (p.x * 2 + p.y) % p.w                                          # comes round on both sides
    band = np.zeros_like(p.x)
    for at, wide, strong in ((.08, 34, 1), (.26, 9, .8), (.55, 20, .75), (.63, 5, .5), (.86, 12, .6)):
        d = np.abs((u - at * p.w + p.w / 2) % p.w - p.w / 2)
        band = np.maximum(band, step(d, wide / 2 + 1, wide / 2 - 1) * strong)
    band = band * (.35 + .8 * p.cloud(70, 'gone', octaves=2))
    p.lay('#c3d1c9', band * .7)
    wet = p.runs('wet', count=int(bw * bh * .8), length=(14, 60), width=(1.2, 5), soft=1.2)
    film = np.clip(p.cloud(34, 'film', octaves=3) - .46, 0, 1) * 1.5
    p.lay(DUST, np.clip(wet * .7 + film, 0, 1) * .8, .55)
    p.alpha = np.clip(a + band * sky + (wet * .8 + film) * dust, 0, .97)
    see(p)
    return p


class Glazed(Draped, Leaf):
    """Things with glass in them: the panes are a sheet laid over the world, the rest is drawn as ever."""

    def __init__(self, name: str, picture: str, blocks=(8, 8), **kw):
        super().__init__(name, **{'ground': False, **kw})
        self.sheet_('pane', picture, blocks)

    def models(self, texture, size=None, free=False):
        out = super().models(texture, size, free)
        for m in out.values():
            m['render_type'] = 'minecraft:translucent'
            m['textures']['particle'] = texture
        return out

    def upright(self, x0, y0, x1, y1, z, both: bool = True) -> None:
        self.lay('pane', [(x1, y1, z), (x1, y0, z), (x0, y0, z), (x0, y1, z)], both=both)


def star(cx: float, cy: float, reach: float, seed, hole: float = 1.4):
    """Struck: long cracks that kink as they run, a few webs between them near the middle, a small hole; the rest clear."""
    def fn(p):
        r, rays, webs = p.rng('star', seed), [], []
        n = 9
        for t in (np.arange(n) + r.uniform(-.4, .4, n)) * 2 * np.pi / n:
            q, far, a = [(cx, cy)], reach * r.choice((.5, .8, 1.3, 1.7)), t
            for j in range(4):
                a += r.normal(0, .16)
                q.append((q[-1][0] + math.cos(a) * far / 4, q[-1][1] + math.sin(a) * far / 4))
            rays.append(q)
            if r.random() < .35: webs.append([q[3], (q[3][0] + math.cos(a + .6) * far * .3, q[3][1] + math.sin(a + .6) * far * .3)])
        for q, w in zip(rays, rays[1:] + rays[:1]):
            if r.random() < .8: webs.append([q[1], w[1]])
            if r.random() < .35: webs.append([q[2], w[2]])
        m = np.maximum(p.draw(lambda d, to: [d.line([to(*c) for c in q], fill=255, width=2) for q in rays]), p.draw(lambda d, to: [d.line([to(*c) for c in q], fill=200, width=2) for q in webs]))
        d = np.hypot(p.x - cx, p.y - cy)
        near = step(d, reach * .28, reach * .06)
        p.lay('#cfdad1', np.maximum(m, near * .7))
        p.lay('#2b3434', p.disc(cx, cy, hole * .7))
        p.alpha = np.clip(m * (.75 - .3 * step(d, reach * .4, reach * 1.4)) + near * .4 + p.disc(cx, cy, hole) * .8, 0, .9)
    return fn


def left(pieces, dust: float = .3):
    """What still stands of a pane: {@code pieces} are outlines in texels of the face; light on their cut edges."""
    def fn(p):
        m = p.draw(lambda d, to: [d.polygon([to(*c) for c in q], fill=255) for q in pieces])
        inner = m
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)): inner = np.minimum(inner, _over(m, dx, dy))
        cut = np.clip(m - inner, 0, 1)
        d = p.x * 2 + p.y
        gleam = np.sin(d / 9) > .55
        p.lay('#c3d1c9', gleam * .6), p.lay('#dde5dc', cut * .8), p.lay('#5f7a6c', cut * (_over(m, 0, 1.2) < .5) * .7)
        p.alpha = np.clip(m * (.26 + gleam * .16 + dust * step(p.y, p.h * .4, p.h) * .5) + cut * .5, 0, .92)
    return fn


def _over(m: np.ndarray, dx: float, dy: float) -> np.ndarray:
    """A mask moved over, its border drawn out."""
    a, b = round(dy * SS), round(dx * SS)
    q = np.pad(m, ((abs(a), abs(a)), (abs(b), abs(b))), mode='edge')
    return q[abs(a) - a:abs(a) - a + m.shape[0], abs(b) - b:abs(b) - b + m.shape[1]]


def jagged(seed, w: float, h: float, side: str, deep: float, many: int = 5):
    """What is left along one side of a pane {@code w} by {@code h}: one outline of a few large shards, leaning, small teeth between."""
    r = np.random.default_rng(seed_of('teeth', seed, side))
    long = w if side in ('top', 'foot') else h
    q, t = [], -2.0
    while t < long + 2:
        big = r.random() < .45
        wide = r.uniform(.22, .42) * 32 if big else r.uniform(2.5, 7)
        high = deep * (r.uniform(.7, 1.15) if big else r.uniform(.12, .4))
        q += [(t, deep * r.uniform(.03, .14)), (t + wide * r.uniform(.15, .85), high)]
        if big and r.random() < .6: q.append((t + wide * r.uniform(.86, .97), high * r.uniform(.3, .6)))
        t += wide
    q = [(-2, -3)] + q + [(long + 2, deep * .1), (long + 2, -3)]
    q = sorted(q[1:-2], key=lambda c: c[0])
    q = [(-2, -3)] + q + [(long + 3, deep * .1), (long + 3, -3)]
    return [{'top': (a, b), 'foot': (a, h - b), 'left': (b, a), 'right': (w - b, a)}[side] for a, b in q]


@makes('mall_storefront_glass')
def mall_storefront_glass(k):
    """A shop's front, as wide and as high as it is built: large panes butted together, a stone foot, a rail where it ends. One in
    four has been broken in, one starred, one taped or papered over from inside."""
    k.picture('textures/block/mall_glass_sheet.png', glass(8, 8, 'mall', None, .17, .34, .34))
    rail, foot = 'neat:#6d736e', 'neat:#8b8c82'

    def ends(s, sides=('west', 'east'), z=(6.9, 9.1)):
        """The rail round the whole of it; {@code sides}: those where it may end."""
        for side, x in (('west', 0), ('east', 14.9)):
            if side in sides:
                with s.only(**{side: False}): s.box((x, 0, z[0]), (x + 1.1, 16, z[1]), rail, skip=('up', 'down'), on={'north': lambda p: weep(p, (1,), 2, (8, 24), colour=GRIME, strength=.4)})

    def straight():
        s = Glazed('mall_storefront_glass', 'mall_glass_sheet', along='xy')
        ends(s)
        lip = lambda p: (seam(p, 0, p.h - 1.2, p.w, p.h - 1.2, .6, .1), weep(p, (9, 23), p.h * .4, (1, 2), colour=GRIME))
        with s.only(up=False): s.box((0, 14.7, 6.8), (16, 16, 9.2), rail, skip=('west', 'east'), on={'north': lip, 'south': lip})
        base = lambda p: (p.lay(GRIME, step(p.y, p.h * .3, p.h + 2) * .5, .4), p.lay(MOSS, step(field(p, 9, 'moss'), .56, .66) * step(p.y, p.h * .4, p.h) * .5, .35), scratch(p, 4, 2, 13, 3.4, '#5b5f5a', .6, .6))
        with s.only(down=False):
            s.box((0, 0, 6.2), (16, 2.6, 9.8), foot, skip=('west', 'east', 'down'), on={'north': base, 'south': base})
            s.box((0, 2.6, 6.9), (16, 3.3, 9.1), rail, skip=('west', 'east', 'down'))
        # panes of three blocks, twelve and then over again
        whole = (0, 1, 2, 3, 4, 5, 9, 10, 11)
        for n in range(12):
            with s.only(every=('x', 12, n)):
                if n in whole: s.upright(0, 0, 16, 16, 8)
        for n in range(12):
            if n % 3 == 0:
                with s.only(west=True, every=('x', 12, n)): s.box((0, 0, 7.75), (.35, 16, 8.25), 'seal', skip=('up', 'down', 'west'))
        dusty = lambda p: setattr(p, 'alpha', step(p.y + (field(p, 13, 'dust', p.w) - .5) * 16, p.h * .3, p.h) * .62)

        def silt(p):
            p.lay(DUST, np.ones_like(p.x), .5), p.lay(GRIME, step(p.y, p.h * .6, p.h) * .5)
            dusty(p)
        for n in whole:
            with s.only(down=False, every=('x', 12, n)): s.film(0, 3.3, 16, 9.3, 7.93, silt)
        # a stone has hit it
        with s.only(down=False, every=('x', 12, 4)): s.film(0, 3.3, 16, 16, 7.86, star(15, 11, 17, 4))
        with s.only(up=False, every=('x', 12, 1)): s.film(0, 0, 16, 14.7, 7.86, star(20, 17, 15, 8, .8))
        # broken in: sill of teeth, hanging ones above, the sides stand
        for n in (6, 7, 8):
            for low in (True, False):
                with s.only(every=('x', 12, n), down=not low):
                    y0 = 3.3 if low else 0
                    w, h = 32, (16 - y0) * 2
                    pieces = []
                    if n == 6: pieces.append(jagged((n, low), w, h, 'right', 13 if low else 9))
                    if n == 8: pieces.append(jagged((n, low), w, h, 'left', 10 if low else 15))
                    if low: pieces.append(jagged(n, w, h, 'foot', 14 if n != 7 else 7))
                    if pieces: s.film(0, y0, 16, 16, 8, left(pieces))
            with s.only(every=('x', 12, n), up=False): s.film(0, 6.7, 16, 14.7, 8.07, left([jagged(n + 40, 32, 16, 'top', 11 if n != 7 else 6)], 0))
        # taped across from inside; a sheet of notices; what someone stuck over a crack
        with s.only(down=False, every=('x', 12, 10)): s.film(0, 3.3, 16, 16, 8.12, _taped)
        with s.only(down=False, every=('x', 12, 2)):
            s.quad([(12.6, 14.6, 8.1), (12.3, 5.6, 8.1), (5.5, 5.8, 8.1), (5.8, 14.8, 8.1)], 'paper', on=_sale, both=False, detail=2)
            s.quad([(5.8, 14.8, 8.13), (5.5, 5.8, 8.13), (12.3, 5.6, 8.13), (12.6, 14.6, 8.13)], 'paper', both=False)
        with s.only(down=False, every=('x', 12, 7)):
            for x, z, a, w in ((3, 5, 20, 2.2), (8.5, 11.4, 70, 1.8), (12, 4.6, 130, 2.6), (6, 12.6, 10, 1.5)):
                t = math.radians(a)
                q = [(x + w * math.cos(t + b), .08, z + w * .7 * math.sin(t + b)) for b in (0, 1.7, 3.4, 4.9)]
                s.quad(q[::-1], 'clear', on=lambda p: (p.lay('#dfe7df', step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)), 1.2, .4)), setattr(p, 'alpha', .3 + .5 * step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)), 1.2, .4)), see(p)), both=True, shade=False)
        return s

    def arm():
        """From the middle to the north edge: where it turns a corner, or ends short of a wall."""
        s = Glazed('mall_storefront_glass_side', 'mall_glass_sheet', along='y')
        with s.only(north=False): s.box((6.9, 0, 0), (9.1, 16, 1.1), rail, skip=('up', 'down'))
        with s.only(up=False): s.box((6.8, 14.7, 0), (9.2, 16, 6.9), rail, skip=('north', 'south'))
        with s.only(down=False):
            s.box((6.2, 0, 0), (9.8, 2.6, 6.9), foot, skip=('north', 'south', 'down'))
            s.box((6.9, 2.6, 0), (9.1, 3.3, 6.9), rail, skip=('north', 'south', 'down'))
        s.lay('pane', [(8, 16, 0), (8, 0, 0), (8, 0, 8), (8, 16, 8)])
        return s

    def post():
        s = Glazed('mall_storefront_glass_post', 'mall_glass_sheet', along='y')
        s.box((6.8, 0, 6.8), (9.2, 16, 9.2), rail, skip=('up', 'down'), on={'side': lambda p: weep(p, (p.w * .5,), 2, (6, 20), colour=GRIME, strength=.35)})
        with s.only(down=False): s.box((6.1, 0, 6.1), (9.9, 2.7, 9.9), foot, skip=('down',))
        with s.only(up=False): s.box((6.7, 14.6, 6.7), (9.3, 16, 9.3), rail)
        return s
    s = straight()
    for name, one in (('', s), ('_side', arm()), ('_post', post())): k.solid(f'mall_storefront_glass{name}', one)
    dirs, m = ('north', 'east', 'south', 'west'), lambda n, y=0: k._variant(f'mall_storefront_glass{n}', y)
    on = lambda *there: {d: 'true' if d in there else 'false' for d in dirs}
    parts = [{'when': on('east', 'west'), 'apply': m('')}, {'when': on('north', 'south'), 'apply': m('', 90)}]
    parts.append({'when': {'OR': [{'north': 'true', 'south': 'false'}, {'north': 'false', 'south': 'true'}, {'east': 'true', 'west': 'false'}, {'east': 'false', 'west': 'true'}, on(*dirs), on()]}, 'apply': m('_post')})
    for i, d in enumerate(dirs):                                        # each arm by itself, unless it is a straight run
        back, a, b = dirs[(i + 2) % 4], dirs[(i + 1) % 4], dirs[(i + 3) % 4]
        parts.append({'when': {'OR': [{d: 'true', back: 'false'}, {d: 'true', a: 'true'}, {d: 'true', b: 'true'}]}, 'apply': m('_side', i * 90)})
    k.raw_state('mall_storefront_glass', {'multipart': parts})
    k.item('mall_storefront_glass', s, 'mall_storefront_glass')
    st = lambda *there: 'mall_storefront_glass[' + ','.join(f'{d}={"true" if d in there else "false"}' for d in dirs) + ',live=false,waterlogged=false]'
    k.show('storefront', *[(st(*(('east',) if x == 0 else ('west', 'south') if x == 12 else ('east', 'west'))), x, y, 0) for x in range(13) for y in range(3)], *[(st(*(('north', 'south') if z < 4 else ('north',))), 12, y, z) for z in range(1, 5) for y in range(3)])


def _taped(p: Paint):
    """A cross of wide tape, its ends lifting, on glass."""
    w, h = p.w, p.h
    strips = (((3, 2), (w - 4, h - 4)), ((w - 3, 3), (4, h - 3)))
    m = np.zeros_like(p.x)
    for i, ((x0, y0), (x1, y1)) in enumerate(strips):
        b = p.draw(lambda d, at: d.line([at(x0, y0), at(x1, y1)], fill=255, width=12))
        p.lay(tone('#a59a78'), b, .5 + (field(p, 9, 'tape', i) - .5) * .4)
        p.lift(-np.clip(_over(b, -.9, -.9) - m, 0, 1) * (1 - b) * .1)
        m = np.maximum(m, b)
    p.lift((p.draw(lambda d, at: [d.line([at(x0, y0), at(x1, y1)], fill=255, width=2) for (x0, y0), (x1, y1) in strips]) * .06))
    p.alpha = m * .94


def _sale(p: Paint):
    """A shop's last poster, bleached by years of sun."""
    p.lay(tone('#a8a591'), np.ones_like(p.x) * .7, .5)
    p.lay(tone('#8f5a4c'), p.box(2, 2.4, p.w - 2, p.h * .42, .3) * .75, .55)
    text(p, '閉店', p.w / 2, p.h * .23, p.h * .24, colour='#d3cdb8', anchor='middle', worn=.25)
    text(p, 'セール', p.w / 2, p.h * .55, p.h * .13, colour='#54514a', anchor='middle', worn=.25)
    for y in (.7, .77, .84): p.lay('#5d5a50', p.box(4, p.h * y, p.w * (.9 if y < .8 else .6), p.h * y + 1, .3) * .5)
    p.lay(GRIME, step(p.y + field(p, 12, 'damp') * 14, p.h * .8, p.h * 1.3) * .5)


@makes('mall_glass_railing')
def mall_glass_railing(k):
    """The balustrade of a mall's gallery: sheets of glass a thumb thick in steel clamps, a post every second block, a wooden rail
    worn by hands. Some are starred, some hang in teeth from their clamps, here and there one is gone."""
    post, wood = 'stainless', 'oldrail'
    s = Glazed('mall_glass_railing', 'mall_glass_sheet', along='x')

    def stand(x):
        s.box((x, 0, 14.5), (x + 1, 14.6, 15.5), post, skip=('down', 'up'), on={'side': lambda p: weep(p, (p.w * .5,), p.h * .3, (6, 18), colour=GRIME, strength=.4)})
        s.box((x - .6, 0, 14.1), (x + 1.6, .6, 15.9), 'iron', skip=('down',), on={'up': lambda p: bolts(p, 1, r=.5)})
    with s.only(west=False): stand(.8)
    with s.only(east=False): stand(14.2)
    with s.only(west=True, every=('x', 2, 0)): stand(.05)

    def grain(p):
        p.lift(np.exp(-((p.y - p.h * .3) / 1.6) ** 2) * .03)
        n = field(p, 10, 'bare')
        p.lay(tone('#8d8168'), step(n, .55, .7) * .6, .55)
        p.lay(GRIME, step(field(p, 8, 'grime'), .6, .8) * .4)
    s.cyl('x', (14.95, 15), .95, 0, 16, wood, sides=8, on=grain, caps=(False, False))
    for side, x in (('west', .05), ('east', 15.95)):
        with s.only(**{side: False}): s.cyl('x', (14.95, 15), 1.05, *sorted((x, 8 + (x - 8) * .9)), 'iron', sides=8)
    # every pane is two blocks wide: eight, and over again
    states = {0: 'whole', 1: 'whole', 2: 'whole', 3: 'star', 4: 'whole', 5: 'whole', 6: 'low', 7: 'hang'}
    green = lambda p: (p.lay('#8fae9d', np.ones_like(p.x), .5), setattr(p, 'alpha', np.full_like(p.x, .85)), see(p))
    y0, y1 = 1.7, 13.1
    for n, look in states.items():
        first = n % 2 == 0
        with s.only(every=('x', 8, n)):
            a, b = (1.3, 16) if first else (0, 15.8)
            if look in ('whole', 'star'):
                s.upright(a, y0, b, y1, 14.72), s.upright(a, y0, b, y1, 15.28)
                s.quad([(b, y1, 14.72), (b, y1, 15.28), (a, y1, 15.28), (a, y1, 14.72)][::-1], 'clear', on=green, shade=False)
                s.film(a, y1 - .5, b, y1, 14.66, lambda p: (p.lay('#b9d0c2', np.ones_like(p.x)), setattr(p, 'alpha', np.full_like(p.x, .7))), both=False)
                s.film(a, y0, b, y0 + 3.4, 15.37, lambda p: (p.lay(DUST, np.ones_like(p.x), .5), setattr(p, 'alpha', step(p.y + (field(p, 10, 'd') - .5) * 6, p.h * .2, p.h) * .5)))
            if look == 'star': s.film(a, y0, b, y1, 14.59, star(12, 10, 14, 5))
            if look in ('low', 'hang'):
                w, h = (b - a) * 2, (y1 - y0) * 2
                pieces = [jagged(n, w, h, 'foot', 11 if first else 5), jagged(n, w, h, 'right' if first else 'left', 6)]
                for z in (14.86, 15.14): s.film(a, y0, b, y1, z, left(pieces, .4), both=z > 15)
            for x in ((3.2,) if first else (12.8,)):                    # clamps with their discs
                for y in (3.6, 11.2):
                    s.box((min(x, 1 if first else 15), y - .35, 14.8), (max(x, 1 if first else 15), y + .35, 15.2), post, skip=('west', 'east'))
                    s.cyl('z', (x, y), .85, 14.4, 15.6, post, sides=8, on=lambda p: None)
    k.prop('mall_glass_railing', s)
    k.show('mall_glass_railing row', *[('mall_glass_railing[facing=north]', x, 0, 0) for x in range(11)])


@makes('reinforced_security_glass')
def reinforced_security_glass(k):
    """Armoured glass in steel, built like a wall: plates of three layers, dull and greenish towards their edges, held by a thin
    frame only where the glass ends."""
    p = glass(8, 8, 'armour', Tone('#26332f', '#3f524c', '#63786f', '#93a89d', '#c0cdc2'), .36, .3, .36)
    # the plates are butted every four blocks: a dark line of sealant, the green of the cut edges beside it
    line = np.minimum(np.abs((p.x + 64) % 128 - 64), np.abs((p.y + 64) % 128 - 64))
    p.lay('#3c5a4b', step(line, 3.4, .6) * .6), p.lay('#23292a', step(line, .9, .5))
    p.alpha = np.clip(p.alpha + step(line, 5, .6) * .28 + step(line, .9, .5) * .5, 0, .95)
    for n, (x, y, r) in enumerate(((70, 44, 15), (201, 170, 20))):      # shot at, and it held
        m = p.draw(lambda d, to, n=n: [d.line([to(x, y), to(x + math.cos(a) * r * w, y + math.sin(a) * r * w)], fill=255, width=2) for a, w in zip(np.linspace(0, 5.9, 11), np.random.default_rng(n).uniform(.4, 1, 11))])
        near = step(np.hypot(p.x - x, p.y - y), r * .42, r * .12)
        p.lay('#cad6cc', np.maximum(m * .8, near * .8))
        p.alpha = np.clip(p.alpha + m * .3 + near * .45, 0, .95)
    f = Paint(4, 4, 'armour', 'rim', wrap=False).fill(tone('#666d68'), .5, of='paint')
    see(f)
    steel, d_all = Paint(4, 4, 'armour', 'steel'), np.full_like(f.x, 99.)
    f.lift((steel.cloud(20, 's', octaves=3) - .5) * .06)
    for n in range(16):                                                 # which sides go on: up 1, right 2, down 4, left 8
        x, y = f.x - n % 4 * 32, f.y - n // 4 * 32
        here = (x >= 0) & (x < 32) & (y >= 0) & (y < 32)
        d = np.full_like(f.x, 99.)
        for bit, dist in ((1, y), (2, 32 - x), (4, 32 - y), (8, x)):
            if not n & bit: d = np.minimum(d, dist)
        d_all = np.where(here, d, d_all)
        for bit, dist, up in ((1, y, .05), (8, x, .03), (4, 32 - y, -.03), (2, 32 - x, -.02)):
            if not n & bit: f.lift(here * step(dist, 1, .4) * up)
    m = step(d_all, 2.9, 2.6)
    f.lay('#1f2425', step(d_all, 3.8, 3.4) * (1 - m), of='rubber'), f.lay('#456353', step(d_all, 7, 3.8) * (1 - step(d_all, 3.8, 3.4)) * .8)
    f.lay(RUST, m * step(steel.cloud(12, 'rust', octaves=4), .62, .72) * .55, .5)
    f.alpha = np.clip(np.maximum(step(d_all, 3.8, 3.4), step(d_all, 8, 3.8) * .4), 0, 1)
    k.cube('reinforced_security_glass', p, (8, 8), frame=f)
    path = 'models/block/reinforced_security_glass.json'
    import json
    j = json.loads((k.assets / path).read_text(encoding='utf-8'))
    j['render_type'] = 'minecraft:translucent'
    j['elements'][1] |= {'from': [-.06] * 3, 'to': [16.06] * 3}
    k.json(path, j)


@makes('reinforced_viewport')
def reinforced_viewport(k):
    """An embrasure: a bolted plate, sides that narrow inwards, and behind them glass three fingers thick. Side by side they make
    one long slit, one behind another one deeper."""
    m, inner = 'leaf:#6a716c', 'neat:#5a625e'
    s = Glazed('reinforced_viewport', 'reinforced_security_glass', along='xy', even=True)

    def tunnel(i0, z0, i1, z1, mat, on=None, name='reveal'):
        """Four sides about the middle, {@code i0} in from the block's edge at {@code z0}, {@code i1} at {@code z1} (the same z: a
        flat plate): a side only where the slit ends, mitred to the next or carried on into the next block."""
        full = max(i0, i1)
        e = 0 if z0 != z1 else .05 if z0 < 8 else -.05                  # two flat pieces that meet in a mitre are not quite in one plane
        at = {'up': lambda t, i, z: (t, 16 - i, z), 'down': lambda t, i, z: (t, i, z), 'west': lambda t, i, z: (i, t, z + e), 'east': lambda t, i, z: (16 - i, t, z + e)}
        for side, put in at.items():
            def face(pts, side=side, put=put):
                q = [np.array(put(*c), float) for c in pts]
                n = sum(np.cross(q[i] - q[0], q[i + 1] - q[0]) for i in range(1, len(q) - 1))
                want = np.array((8, 8, 8 if z0 != z1 else (-99 if z0 < 8 else 99))) - q[0]
                s.facet(q if n @ want > 0 else q[::-1], mat, on, both=False, name=name)
            with s.only(**{side: False}):
                face([(full, i0, z0), (full, i1, z1), (16 - full, i1, z1), (16 - full, i0, z0)])
                for end, lo in ((('west', 'east') if side in ('up', 'down') else ('down', 'up'))[0], True), ((('west', 'east') if side in ('up', 'down') else ('down', 'up'))[1], False):
                    f = (lambda t: t) if lo else (lambda t: 16 - t)
                    with s.only(**{end: True}): face([(f(0), i0, z0), (f(0), i1, z1), (f(full), i1, z1), (f(full), i0, z0)])
                    with s.only(**{end: False}):
                        q = [(f(i0), i0, z0), (f(i1), i1, z1), (f(full), i1, z1), (f(full), i0, z0)]
                        q = [c for n, c in enumerate(q) if c not in q[:n]]
                        if len(q) > 2: face(q)

    def plate(p):
        long = max(p.w, p.h)
        if long > 12:                                                   # two to a block, as far from each other as from the next one's
            for t in (long / 2 - 8, long / 2 + 8): bolt(p, *((t, p.h / 2) if p.w > p.h else (p.w / 2, t)), 1.1)
    worn = lambda p: p.lift((field(p, 8, 'w') - .5) * .04)
    for a, b, mirror in (('north', 'south', False), ('south', 'north', True)):
        z = (lambda v: 16 - v) if mirror else (lambda v: v)
        with s.only(**{a: False}):
            tunnel(0, z(2), 2.4, z(2), m, plate, 'plate')
            tunnel(2.4, z(2), 2.4, z(2.8), 'bare')
            tunnel(2.4, z(2.8), 4, z(6.6), inner, worn)
        with s.only(**{a: True}): tunnel(4, z(0), 4, z(6.6), inner, worn)
    for side in ('up', 'down', 'west', 'east'):
        flat = {'up': [(0, 16, 14), (0, 16, 2), (16, 16, 2), (16, 16, 14)][::-1], 'down': [(0, 0, 2), (0, 0, 14), (16, 0, 14), (16, 0, 2)][::-1], 'west': [(0, 16, 2), (0, 0, 2), (0, 0, 14), (0, 16, 14)], 'east': [(16, 16, 14), (16, 0, 14), (16, 0, 2), (16, 16, 2)]}[side]
        with s.only(**{side: False}): s.quad(flat, m)
        for back, z0, z1 in ((True, 14, 16), (False, 0, 2)):            # and on to the one behind, or before
            with s.only(**{side: False, 'south' if back else 'north': True}): s.quad([(x, y, z1 if z == 14 else z0) for x, y, z in flat], m)

    for n, (step_, x) in enumerate(((5, 5.2), (7, 11.4))):              # here and there a bolt weeps, not in every block
        for side in (False, True):
            with s.only(every=('x', step_, n * 2 + side), down=False, **{'south' if side else 'north': False}):
                z = 14.06 if side else 1.94
                drop = lambda p: (weep(p, (p.w * .45, p.w * .6), 0, (4, 5), (1, 2.4), strength=.9), _only(p, step(np.abs(p.x - p.w * .5), 2.2, .8) * step(p.y, p.h, p.h * .5) * .8))
                q = [(x + 1.5, 1.4, z), (x + 1.5, 0, z), (x - 1.5, 0, z), (x - 1.5, 1.4, z)]
                s.quad(q[::-1] if side else q, m, drop, shade=True)
    for z in (6.7, 9.3): s.upright(0, 0, 16, 16, z)
    with s.only(up=False): s.film(0, 9, 16, 12, 6.8, lambda p: _edge(p, 'top'))
    with s.only(down=False): s.film(0, 4, 16, 7, 6.8, lambda p: _edge(p, 'foot'))
    with s.only(west=False): s.film(4, 0, 7, 16, 6.9, lambda p: _edge(p, 'right'))
    with s.only(east=False): s.film(9, 0, 12, 16, 6.9, lambda p: _edge(p, 'left'))
    k.prop('reinforced_viewport', s)
    k.show('viewport slit', *[('reinforced_viewport[facing=north]', x, 0, z) for x in range(4) for z in range(2)])
    k.show('viewport stacked', *[('reinforced_viewport[facing=north]', x, y, 0) for x in range(3) for y in range(2)])


def _only(p: Paint, much) -> None:
    """A stain laid over something: it is there as much as {@code much}, half clear at its rim."""
    p.alpha = np.clip(much, 0, 1)
    see(p)


def _edge(p: Paint, side: str):
    """The cut edge of thick glass seen through itself: green, layer behind layer, in from the steel."""
    d = {'top': p.y, 'foot': p.h - p.y, 'left': p.w - p.x, 'right': p.x}[side]
    p.lay('#47705a', np.ones_like(p.x))
    lines = step(np.abs(d - 1.6), .7, .3) + step(np.abs(d - 3.6), .7, .3) * .6
    p.lay('#a8c4b2', np.clip(lines, 0, 1) * .8)
    p.alpha = np.clip(step(d, 5.6, 0) * .6 + lines * .25, 0, .9)


# --- Shutters and a gate -------------------------------------------------------------------------------------------


def _shutter_guides(s: Front, y0=0, y1=16):
    for side, x in (('west', 0), ('east', 14.2)):
        with s.only(**{side: False}):
            on = lambda p: (bolts(p, 1.8, 14, .8), weep(p, (1.8,), 4, (6, 20), strength=.5))
            s.box((x, y0, 5.7), (x + 1.8, y1, 7), 'neat:#626a66', skip=('up', 'down'), on={'north': on})
            s.box((x, y0, 9), (x + 1.8, y1, 10.3), 'neat:#626a66', skip=('up', 'down'), on={'south': on})
            s.box((x if side == 'west' else x + 1.3, y0, 7), (x + .5 if side == 'west' else x + 1.8, y1, 9), 'gap', skip=('up', 'down', 'north', 'south'))


def _sprayed(p: Paint, col: int):
    """Written across three columns by whoever had been through the place: nothing here. Thin where the can was moved on, run down where
    it was not."""
    ox = (2 - col) * 32                                                 # seen from the front, the first column is on the right
    q = Paint(3, 1, 'sprayed', wrap=False).fill(Tone('#101010', '#101010'), .5)
    text(q, '何もない', 48, 3.4, 21.5, colour='white', anchor='middle', worn=0)
    m = np.clip((q.lab[..., 0] - q.lab[..., 0].min()) / max(1e-6, np.ptp(q.lab[..., 0])), 0, 1)
    m = np.maximum(m, np.maximum(_over(m, .7, .3), _over(m, -.5, .6)))
    for x, n in ((14, 6), (35, 4), (58, 6), (82, 5)):
        low = 22.0
        m = np.maximum(m, step(np.abs(q.x - x), .8, .4) * (q.y > low - 3) * step(q.y, low + n, low + n - 1))
    worn = 1 - step(noise(q.H, q.W, 14 * SS, 'spray', octaves=4), .6, .74) * .6
    m = (m * worn)[:p.H, round(ox * SS):round(ox * SS) + p.W]
    y = p.y % 4
    p.fill(tone('#663f38'), .5).lift((y < 1.2) * .03 - (y > 3) * .06)
    p.cut(1 - step(m, .45, .55))


@makes('security_shutter')
def security_shutter(k):
    """The heavy kind, for jewellers and arms: slats of folded steel between guides one could not get a crowbar into, bars bolted
    across them, a foot rail with its lock. Open, only its last slats and the rail hang from above."""
    k.states('security_shutter', {'open=false': _guarded(False), 'open=true': _guarded(True)}, models={'open=false': 'security_shutter', 'open=true': 'security_shutter_open'})
    at = lambda st, x, y, z=0: (f'security_shutter[facing=north,open={st}]', x, y, z)
    top = lambda st, x, y, z=0: (f'security_shutter_top[facing=north,open={st}]', x, y, z)
    k.show('security_shutter row', *[at('false', x, y) for x in range(6) for y in range(2)], *[top('false', x, 2) for x in range(6)])
    k.show('security_shutter open', *[at('true', x, y) for x in range(3) for y in range(2)], *[top('true', x, 2) for x in range(3)])


def _rail(s: Front, y: float, lock: bool = True):
    on = lambda p: (seam(p, 0, 1.2, p.w, 1.2, .6, .12), weep(p, (5, 27), 1.4, (1, 4), strength=.5), scratch(p, 3, 3.4, 11, 2.6, BARE, .6, .7))
    s.box((0, y, 7), (16, y + 2.2, 9), 'neat:#747b76', skip=('west', 'east'), on={'north': on, 'south': on})
    if lock:
        with s.only(every=('x', 3, 1)):
            s.box((6, y + .3, 6.3), (10, y + 2.6, 7), 'iron', on=lambda p: (p.lay('#0f1213', p.disc(p.w / 2, p.h / 2, 1.2)), p.lay('#9a8450', np.clip(p.disc(p.w / 2, p.h / 2, 2) - p.disc(p.w / 2, p.h / 2, 1.3), 0, 1) * .7), bolts(p, 1.1, r=.6)))


SLATS |= {'dry': ((), (), ()), 'dry1': ((), ((12, 18, 5),), ()), 'dry2': ((), ((22, 9, 4), (17, 13, 5)), ())}


def _steel(paint):
    """A shop's slats, in plainer steel: heavier, greyer."""
    def on(p):
        paint(p)
        p.lab[..., 0] -= .035
        p.lab[..., 1] -= .007
    return on


def _guarded(is_open: bool) -> Front:
    s = Leaf('security_shutter' + ('_open' if is_open else ''), along='xy', ground=False)
    _shutter_guides(s)
    z = 7.6

    def dents(p):
        for x, y, r in ((13, 12, 7), (20, 19, 5)): dent(p, x, y, r, .13)
        rubbed(p, 13, 12, 2.6, 2.2), rubbed(p, 21, 20, 1.6, 1.4)

    def fall(y0, y1, kind, more=None): s.facet([(16, y1, z), (16, y0, z), (0, y0, z), (0, y1, z)], 'slats', _steel(_rolled(kind, more)), both=False)
    if is_open:
        with s.only(up=False):
            s.facet([(16, 16, z), (16, 13.4, z), (0, 13.4, z), (0, 16, z)], 'slats', _steel(_rolled('top4')), both=False)
            s.facet([(0, 16, 8.4), (0, 13.4, 8.4), (16, 13.4, 8.4), (16, 16, 8.4)], 'slats', _steel(_rolled('top4')), both=False)
            _rail(s, 12.6)
        return s
    # wet runs down from the case and rust eats up from the street: what is between them is only slats, and a knock
    for where, kinds in ((dict(up=False, down=True), ('top1', 'dry', 'top2', 'dry', 'top4', 'dry')), (dict(up=True, down=True), ('dry', 'dry1', 'dry', 'dry', 'dry2', 'dry')),
                         (dict(down=False), ('foot', 'foot1', 'foot2', 'foot3', 'foot4', 'foot1'))):
        for n, kind in enumerate(kinds):
            with s.only(every=('x', 6, n), **where): fall(0, 16, kind, dents if n == 5 and kind == 'foot1' else None)
        with s.only(**where): s.facet([(0, 16, 8.4), (0, 0, 8.4), (16, 0, 8.4), (16, 16, 8.4)], 'slats', _steel(_rolled(kinds[4] if kinds[4] != 'dry2' else 'dry')), both=False)
    band_ = lambda p: (p.lift(-p.box(0, p.h - .9, p.w, p.h, .2) * .1), [bolt(p, x, p.h / 2, 1) for x in (5, 27)], weep(p, (5, 27), p.h * .6, (1, 2)))
    with s.only(every=('y', 2, 0)): s.box((0, 7.1, 6.8), (16, 8.9, 7.6), 'neat:#6c746f', skip=('west', 'east', 'south'), on={'north': band_})
    with s.only(down=False): _rail(s, 0)
    for c in range(3):                                                  # sprayed over by somebody with a message
        with s.only(every=('x', 11, 4 + c), down=False):
            s.facet([(16, 16, 6.72), (16, 2.3, 6.72), (0, 2.3, 6.72), (0, 16, 6.72)], 'clear', on=lambda p, c=c: _sprayed(p, c), both=False, shade=False, name='spray')
    return s


@makes('security_shutter_top')
def security_shutter_top(k):
    """What the shutter rolls up into: a slim case on brackets, a motor's end cap where the row ends, a lamp; under it the curtain
    comes down, or its last slats and the rail when it is up."""
    looks = {}
    for op in ('false', 'true'):
        s = Leaf('security_shutter_top' + ('_open' if op == 'true' else ''), along='x', ground=False)
        y0 = 5.6
        _shutter_guides(s, 0, y0 - .4)
        seams = lambda p: (seam(p, 0, p.h - 4, p.w, p.h - 4, .7, .12), seam(p, 0, 3, p.w, 3, .6, .08), bolt(p, 4, p.h - 2), bolt(p, p.w - 4, p.h - 2), weep(p, (4, p.w - 4), p.h - 2, (1, 2)), weep(p, (9, 20), 3, (4, 14), (1, 3), colour=GRIME, strength=.5))
        s.box((0, y0, 3), (16, 14.6, 13), 'neat:#7b827c', skip=('west', 'east', 'up'), on={'north': seams, 'south': seams, 'down': lambda p: p.lay('#14181a', p.box(0, p.h * .36, p.w, p.h * .64, .4))})
        s.facet([(16, 16, 5.4), (16, 14.6, 3), (0, 14.6, 3), (0, 16, 5.4)], 'neat:#7b827c', lambda p: p.lay(DUST, step(field(p, 12, 'd'), .4, .7) * .4), both=False)
        s.facet([(0, 16, 10.6), (0, 14.6, 13), (16, 14.6, 13), (16, 16, 10.6)], 'neat:#7b827c', None, both=False)
        s.facet([(0, 16, 5.4), (0, 16, 10.6), (16, 16, 10.6), (16, 16, 5.4)], 'neat:#7b827c', lambda p: p.lay(DUST, step(field(p, 12, 'd'), .35, .7) * .5), both=False)
        for side, x in (('west', 0), ('east', 15.3)):
            with s.only(**{side: False}):
                s.box((x, y0 - .4, 2.6), (x + .7, 14.8, 13.4), 'neat:#646b67', on={'side': lambda p: (bolts(p, 2, 9, .9), weep(p, (2, p.w - 2), 4, (4, 12), strength=.4))})
                out = (-.6, 0) if side == 'west' else (16, 16.6)
                s.cyl('x', (10.2, 8), 2.6, *out, 'iron', sides=10, cap=lambda p: bolts(p, 3, r=.9))
        if op == 'false':
            s.facet([(16, y0, 7.6), (16, 0, 7.6), (0, 0, 7.6), (0, y0, 7.6)], 'slats', _steel(_rolled('dry')), both=False)
            s.facet([(0, y0, 8.4), (0, 0, 8.4), (16, 0, 8.4), (16, y0, 8.4)], 'slats', _steel(_rolled('dry')), both=False)
        else: _rail(s, y0 - 2.6)
        looks[f'open={op}'] = s
    k.states('security_shutter_top', looks, models={'open=false': 'security_shutter_top', 'open=true': 'security_shutter_top_open'})


@makes('safehouse_gate')
def safehouse_gate(k):
    """The gate of a place one is let into: round bars through flat ones, a foot beam somebody still repaints, a head beam on
    rollers. Up, the foot of it hangs from the lintel."""
    olive, dark = 'leaf:#68705c', 'iron'
    bars = (2, 6, 10, 14)

    def hazard(p):
        # wheels and shins take it off along both edges first; between them it is still paint
        edge = np.minimum(p.y, p.h - p.y) / p.h
        worn = 1 - step(field(p, 9, 'worn') + step(edge, .3, 0) * .14, .66, .74) * .92
        p.lay(tone('#a8925a'), worn * .9, .55), p.lay(tone('#34373a'), worn * step((p.x + p.y) % 10.66, 5.5, 5.1) * .92, .5)
        p.lift(p.box(0, 0, p.w, .9, .2) * .05)
        rusted(p, step(p.y, p.h - 2, p.h), .3, 'foot')

    def foot(s, y):
        s.box((0, y, 6.5), (16, y + 2.5, 9.5), olive, skip=('west', 'east'), on={'north': hazard, 'south': hazard})

    def gate():
        s = Leaf('safehouse_gate', along='xy', ground=False)
        weld = lambda p: [(p.lay(OLDWELD, p.disc(x * 2, p.h - .3, 1.4) * .55, .6), weep(p, (x * 2,), p.h * .5, (1, 2))) for x in bars]
        with s.only(down=False): foot(s, 0)
        with s.only(up=False):
            s.box((0, 13.4, 6.4), (16, 16, 9.6), olive, skip=('west', 'east'), on={f: lambda p: (seam(p, 0, 1.4, p.w, 1.4, .6, .08), bolts(p, 2.6, 16, 1), weep(p, (6, 25), p.h * .5, (1, 3))) for f in ('north', 'south')})
            for x in (4, 12): s.cyl('x', (14.7, 6), .9, x - .5, x + .5, dark, sides=8)
        s.box((0, 7.2, 6.9), (16, 8.8, 9.1), olive, skip=('west', 'east'), on={'north': lambda p: [(p.lay(OLDWELD, (p.disc(x * 2, .2, 1.4) + p.disc(x * 2, p.h - .1, 1.4)) * .55, .6), weep(p, (x * 2,), p.h * .6, (1, 2))) for x in bars], 'south': weld})
        for i, x in enumerate(bars):
            s.cyl('y', (x, 8), .72, 0, 16, dark, sides=8, caps=(False, False), on=lambda p, i=i: (weep(p, (p.around * .25, p.around * .75), p.h * (.55 if i % 2 else .02), (4, 12), strength=.4), p.lift(step(np.abs(p.y - p.h * .22), p.h * .16, p.h * .05) * .035)))
        return s

    def up():
        s = Leaf('safehouse_gate_open', along='x', ground=False)
        foot(s, 13.5)
        for x in bars: s.cyl('y', (x, 8), .6, 12.9, 13.5, dark, sides=8, caps=(True, False))
        return s
    k.solid('safehouse_gate', gate()), k.solid('safehouse_gate_open', up())
    k.json('models/block/safehouse_gate_up.json', {'textures': {'particle': f'{k.ns}:block/safehouse_gate'}, 'elements': []})
    k.state('safehouse_gate', {'open=false,top=true': 'safehouse_gate', 'open=true,top=true': 'safehouse_gate_open', 'open=false,top=false': 'safehouse_gate', 'open=true,top=false': 'safehouse_gate_up'})
    k.item('safehouse_gate', gate(), 'safehouse_gate')
    k.show('safehouse_gate shut', *[(f'safehouse_gate[facing=north,open=false,top={str(y == 2).lower()}]', x, y, 0) for x in range(5) for y in range(3)])
    k.show('safehouse_gate up', *[(f'safehouse_gate[facing=north,open=true,top={str(y == 2).lower()}]', x, y, 0) for x in range(3) for y in range(3)])


# --- Lying about, and beside the doors -----------------------------------------------------------------------------


@makes('fallen_door')
def fallen_door(k):
    """A steel door blown out of its frame, flat on its back on what came down with it: whole, longer than its block, buckled up
    where it was hit; its hinges torn out with their screws, its window gone, the lever still on it."""
    m, edge = 'leaf:#747a70', 'leaf:#666b62'
    s = Leaf('fallen_door', ground=True, even=True)
    for x, y, z, w, h, d, t in ((9.4, 0, 18.2, 3.6, 1.7, 3.2, 24), (2.4, 0, 18.6, 3.0, 1.6, 2.8, -34), (6.4, 0, 20.2, 2.2, 1.2, 1.9, 50), (14.8, 0, 9.4, 1.8, 1.0, 1.5, 12), (-.6, 0, 13.6, 2.2, 1.1, 1.8, 40), (12.9, 0, 20.4, 1.5, .8, 1.3, 70)):
        s.box((x, y, z), (x + w, y + h, z + d), 'rubble', turn=('y', t, (x + w / 2, 0, z + d / 2)), skip=('down',))

    def under(p):
        rusted(p, np.ones_like(p.x) * .1, .12, 'u'), p.lift(-.03)

    def fallen(p, key, *more):                                          # what has come down on it since: dust, thicker in the lee of its rim
        p.lay(DUST, step(field(p, 15, 'dust', key) + step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)), 6, 0) * .12, .46, .7) * .5, .55)

    def low(p):
        for a, b in (((6, 12), (20, 17)), ((9, 26), (22, 23.5))): scratch(p, *a, *b, BARE, .7, .6)
        dent(p, p.w * .62, p.h * .62, 6, .1), rusted(p, step(p.y, p.h - 5, p.h), .34, 'crease'), fallen(p, 'low')

    def high(p):
        dent(p, p.w * .3, p.h * .5, 6, .13), rubbed(p, p.w * .3, p.h * .5, 2.4, 2), rusted(p, step(p.y, 5, 0), .34, 'crease'), fallen(p, 'high')
    rimmed = lambda p: (p.lift(-step(np.minimum(p.x, p.w - p.x) if p.w < p.h else np.minimum(p.y, p.h - p.y), .7, .2) * .05), fallen(p, 'rim'))
    top = 1.7

    def frame_(z0, z1, ends):                                           # the channels welded round its face
        for x in (1, 13.6): s.box((x, top, z0), (x + 1.4, top + .4, z1), 'neat:#747a70', skip=('down',), on={'up': rimmed})
        for z in ends: s.box((2.4, top, z), (13.6, top + .4, z + 1.4), 'neat:#747a70', skip=('down', 'west', 'east'), on={'up': rimmed})

    def hinge(z, bent):
        s.box((12.7, top + .4, z), (15.05, top + .65, z + 2.4), 'iron', skip=('down',), on={'up': lambda p: bolts(p, 1.3, r=.7)})
        s.cyl('z', (15.3, top + .5), .42, z - .1, z + 2.5, 'iron', sides=6)
        with s.turned(('z', bent, (15.3, top + .5, z))): s.box((15.4, top + .35, z + .1), (17.3, top + .6, z + 2.3), 'iron', on={'up': lambda p: [p.lay('#0f1212', p.disc(p.w * .6, y, .8, .2)) for y in (1.4, p.h - 1.4)]})
    crease = 11.4
    with s.turned(('y', 5, (8, 0, 8)), ('x', -1.5, (8, .3, -5)), move=(0, -.24, 0)):
        s.box((1, .3, -5), (15, top, crease), {'side': edge, 'all': m}, on={'up': low, 'down': under})
        frame_(-5, crease, (-5, 3.4))
        s.box((2.6, top, -3.4), (13.4, top + .15, .4), 'stainless', skip=('down',), on={'up': lambda p: (bolts(p, 1.4, r=.7), fallen(p, 'kick'), p.lay('#4d5352', p.box(3, p.h * .4, p.w - 3, p.h * .6, 2) * .35))})
        hinge(-3.4, 24), hinge(6.8, -28)
        # the lock's plate, and the lever that was wrenched round when it gave way
        s.box((2.7, top, 5.4), (4.9, top + .35, 10.2), 'iron', skip=('down',), on={'up': lambda p: (bolts(p, 1.2, r=.6), p.lay('#0f1212', p.disc(p.w / 2, p.h * .24, .9, .2)))})
        s.cyl('y', (3.8, 8.6), .75, top + .35, top + 1.1, 'iron', sides=8, caps=(False, True))
        with s.turned(('y', 33, (3.8, 0, 8.6)), ('z', 7, (3.8, top + 1, 8.6))): s.box((3.4, top + .9, 8.2), (8.6, top + 1.5, 9.0), 'bare')
        with s.turned(('x', -5.5, (8, .3, crease))):
            s.box((1, .3, crease), (15, top, 21), {'side': edge, 'all': m}, on={'up': high, 'down': under}, skip=('north',))
            frame_(crease, 21, (19.6,)), hinge(17.2, 52)
            x0, x1, z0, z1 = 7.4, 12.2, 13.2, 18.6                      # the window: a rubber frame, a dark hole, teeth of glass
            for lo, hi in (((x0, z0), (x1, z0 + .6)), ((x0, z1 - .6), (x1, z1)), ((x0, z0 + .6), (x0 + .6, z1 - .6)), ((x1 - .6, z0 + .6), (x1, z1 - .6))): s.box((lo[0], top, lo[1]), (hi[0], top + .4, hi[1]), 'seal', skip=('down',))

            def hole(p):
                p.fill('#15191a'), p.lift(step(p.y, p.h, p.h * .3) * .03)
                teeth = [((0, 0), (4.2, 0), (0, 5)), ((4.2, 0), (6.4, 0), (5, 2.4)), ((p.w, p.h), (p.w, p.h - 6), (p.w - 2.6, p.h - 3), (p.w - 3.6, p.h)), ((0, p.h), (0, p.h - 2.4), (2.2, p.h))]
                m_ = p.draw(lambda d, at: [d.polygon([at(*c) for c in q], fill=255) for q in teeth])
                p.lay('#7f938d', m_ * .85), p.lift(p.shift(m_, -.5, -.5) * m_ * .04)
            s.box((x0 + .6, top, z0 + .6), (x1 - .6, top + .1, z1 - .6), 'seal', only=('up',), on={'up': hole})
        for x, z, w, t in ((9.4, 6.2, 1.1, 20), (10.8, 7.2, .7, 50), (6.8, 1.6, .8, 10)): s.box((x, top, z), (x + w, top + w * .6, z + w * .8), 'rubble', turn=None if 0 else ('y', t, (x, top, z)), skip=('down',))
    k.prop('fallen_door', s)


@makes('keycard_reader')
def keycard_reader(k):
    """A reader on a steel box: a card is drawn down through a slot as deep as the box, or a number typed on keys of which four are
    worn; its conduit goes up the wall, and three lamps say what it thinks."""
    looks = {}
    for status, lit in (('locked', 0), ('unlocked', 1), ('denied', 2)):
        s = Leaf(f'keycard_reader_{status}', ground=False, even=True)
        shell, face = 'neat:#7d847e', 'neat:#929789'
        s.box((4.6, 3, 15.2), (11.4, 13, 16), shell, on={'north': lambda p: (bolts(p, 1.2, r=.7), weep(p, (1.4, p.w - 1.4), p.h - 2, (1, 2)))})
        s.box((5, 3.5, 13.6), (9.5, 12.6, 15.2), face, skip=('south',), on={'north': lambda p: (grubby(p, p.w * .5, p.h * .66, 5, 7, .4), p.lay(GRIME, step(p.y, p.h - 2, p.h + 1) * .5)),
                                                                              'side': lambda p: weep(p, (1.6,), 3, (4, 12), colour=GRIME, strength=.4)})
        # the slot: two cheeks and the dark between them
        s.box((9.5, 3.5, 14.7), (11, 12.6, 15.2), 'gap', only=('north',), hollow=True)
        s.box((10.4, 3.5, 13.2), (11.1, 12.6, 15.2), shell, skip=('south',), on={'north': lambda p: p.lift(p.box(0, 0, p.w, 2, .4) * .08), 'west': lambda p: scratch(p, p.w * .5, 2, p.w * .5, p.h - 2, BARE, .7, .8)})
        s.box((9.1, 3.5, 13.2), (9.7, 12.6, 13.6), shell, skip=('south',), on={'north': lambda p: p.lay('#b7b19a', p.draw(lambda d, at: d.polygon([at(.2, p.h * .3), at(p.w - .2, p.h * .3), at(p.w * .5, p.h * .42)], fill=255)) * .7)})
        # a window with its number, the lamps over the keys
        s.box((5.5, 10.6, 13.35), (8.7, 12, 13.6), 'iron', skip=('south',), on={'north': lambda p: (p.lay('#1a2624', p.box(.8, .7, p.w - .8, p.h - .7, .2)), p.lay('#6d8578', p.box(1.6, 1.2, p.w * .55, 1.7, .1) * .7 + step(p.x - p.y, 3, 4) * step(p.x - p.y, 5.4, 5) * p.box(.8, .7, p.w - .8, p.h - .7) * .35))})
        for i, colour in enumerate(('#b9853f', '#6fa06a', '#b0503f')):
            on = i == lit
            s.box((5.6 + i * 1.1, 9.65, 13.3), (6.3 + i * 1.1, 10.2, 13.6), f'glow:{colour}' if on else 'neat:#4b504c', skip=('south',), lit=12 if on else 0)
        worn = {(0, 0), (1, 1), (2, 2), (1, 3)}
        for r in range(4):
            for c in range(3):
                x, y = 5.45 + c * 1.15, 8.3 - r * 1.3
                deep = .12 if (c, r) in worn else 0
                s.box((x, y, 13.25 + deep), (x + .9, y + .95, 13.6), 'plastic:#a9aa9b' if (c, r) not in worn else 'plastic:#8b8a7b', skip=('south',), detail=2,
                      on={'north': lambda p, n=r * 3 + c, w=(c, r) in worn: p.lay('#2f3533', _key(p, n) * (.4 if w else .85))})
        # where it gets its current
        s.cyl('y', (8, 15.2), .55, 13.4, 16, 'zinc', sides=6, caps=(False, False))
        s.box((7.1, 12.8, 14.4), (8.9, 13.6, 16), 'iron', skip=('south',))
        looks[f'status={status}'] = s
    k.states('keycard_reader', looks, item='status=locked')


def _key(p: Paint, n: int):
    """A key's sign: as many dots as its number, a star and a hash as a cross and a ring."""
    if n == 9: return p.draw(lambda d, at: (d.line([at(p.w * .3, p.h * .3), at(p.w * .7, p.h * .7)], fill=255, width=5), d.line([at(p.w * .7, p.h * .3), at(p.w * .3, p.h * .7)], fill=255, width=5)))
    if n == 11: return np.clip(p.disc(p.w / 2, p.h / 2, p.w * .28) - p.disc(p.w / 2, p.h / 2, p.w * .14), 0, 1)
    text_ = '1234567890'[n] if n < 9 else '0'
    m = np.zeros_like(p.x)
    seg = {'1': 'cf', '2': 'acdeg', '3': 'acdfg', '4': 'bcdf', '5': 'abdfg', '6': 'abdefg', '7': 'acf', '8': 'abcdefg', '9': 'abcdfg', '0': 'abcefg'}[text_]
    x0, x1, y0, y1, w = p.w * .3, p.w * .7, p.h * .2, p.h * .8, p.w * .06
    ym = (y0 + y1) / 2
    for c, (a, b, c2, d) in {'a': (x0, y0, x1, y0), 'd': (x0, ym, x1, ym), 'g': (x0, y1, x1, y1), 'b': (x0, y0, x0, ym), 'c': (x1, y0, x1, ym), 'e': (x0, ym, x0, y1), 'f': (x1, ym, x1, y1)}.items():
        if c in seg: m = np.maximum(m, p.box(a - w, b - w, c2 + w, d + w, .15))
    return m


@makes('emergency_exit_button')
def emergency_exit_button(k):
    """A mushroom to hit with the flat of the hand, a guard round it against shoulders, its plate and the sign of the running man."""
    looks = {}
    for powered in (False, True):
        s = Leaf('emergency_exit_button' + ('_pressed' if powered else ''), ground=False, even=True)
        s.box((4.9, 4.6, 15.4), (11.1, 13, 16), 'neat:#8b9087', on={'north': lambda p: (bolts(p, 1.2, r=.7), weep(p, (1.4, p.w - 1.4), 2, (4, 12), strength=.4))})
        s.box((5.4, 5, 14.6), (10.6, 10.4, 15.4), 'neat:#a8904d', skip=('south',), on={'north': lambda p: (grubby(p, p.w / 2, p.h / 2, 6, 6, .5), rubbed(p, p.w * .84, p.h * .2, 2, 1.6), weep(p, (2, 8), p.h * .7, (1, 3)), p.lay('#3e413c', np.clip(p.disc(p.w / 2, p.h / 2, 5.1) - p.disc(p.w / 2, p.h / 2, 4.5), 0, 1) * .6))})
        ring(s, 8, 7.7, 13.7, 2.3, .22, 'bare', n=12, sides=4)
        for a in (45, 135, 225, 315):
            q = math.radians(a)
            x, y = 8 + 2.3 * math.cos(q), 7.7 + 2.3 * math.sin(q)
            s.box((x - .2, y - .2, 13.7), (x + .2, y + .2, 14.6), 'bare', skip=('south', 'north'))
        z = .55 if powered else 0
        s.cyl('z', (8, 7.7), .9, 13.8 + z, 14.6, 'iron', sides=8, caps=(False, False))
        s.cyl('z', (8, 7.7), 1.6, 13.55 + z, 14 + z, 'red_cap', sides=8, cap=lambda p: (p.lift(p.disc(p.w * .42, p.h * .4, p.w * .26, 1.4) * .07), rubbed(p, p.w * .55, p.h * .5, 1.6, 1.2, to=tone('#b98476'), strength=.6)))
        s.cyl('z', (8, 7.7), 1.15, 13.3 + z, 13.55 + z, 'red_cap', sides=8, cap=lambda p: p.lift(p.disc(p.w * .42, p.h * .4, p.w * .24, 1) * .08))
        s.box((5.3, 10.8, 15.1), (10.7, 12.8, 15.4), 'glow:#7fae8b' if powered else 'neat:#5c7f6a', skip=('south',), on={'north': _running}, detail=3, lit=10 if powered else 0)
        s.cyl('y', (8, 15.3), .5, 13, 16, 'zinc', sides=6, caps=(False, False))
        looks[f'powered={str(powered).lower()}'] = s
    k.states('emergency_exit_button', looks, models={'powered=false': 'emergency_exit_button', 'powered=true': 'emergency_exit_button_pressed'})


def _running(p: Paint):
    """The running man and the door he makes for, as on the sign over every way out."""
    w, h, pale = p.w, p.h, tone('#d6d8c8')
    p.lay(pale, p.box(w * .6, h * .1, w * .92, h * .94, .3) * .92, .6)
    _runner(p, w * .72, h * .16, h * .036, '#4c6a58')
    p.lay(pale, p.draw(lambda d, at: d.polygon([at(w * .5, h * .4), at(w * .28, h * .4), at(w * .28, h * .24), at(w * .08, h * .52), at(w * .28, h * .8), at(w * .28, h * .64), at(w * .5, h * .64)], fill=255)) * .92, .6)


@makes('cleanroom_airlock_door')
def cleanroom_airlock_door(k):
    """Two glazed leaves that slid apart by themselves once: white steel gone yellow, rubber lips, a lamp over them, a keypad on the post;
    on one pane somebody has held on for a while. Open, their edges stand in the pockets of the frame."""
    m, post, dark = 'neat:#b4b6aa', 'neat:#9da199', 'neat:#777d78'
    s = Leaf('cleanroom_airlock_door')
    s.soft = True

    def side(hinge):
        s.hang(hinge, 32)
        main = hinge == 'left'
        drip = lambda p: (weep(p, (2, p.w - 1), p.h * .05, (20, 80), (1, 2.4), colour=GRIME, strength=.36), rusted(p, step(p.y, p.h - 10, p.h), .34, 'foot'))
        s.bx(0, 0, 4.6, 2.6, 48, 5.9, post, skip=('down', 'up'), on={'north': drip})
        s.bx(0, 0, 10.1, 2.6, 48, 11.4, post, skip=('down', 'up'), on={'south': drip})
        s.bx(0, 0, 5.9, .4, 48, 10.1, 'gap', only=('east' if not s.left else 'west',), hollow=True)
        for z0, z1 in ((5.9, 6.35), (9.65, 10.1)): s.bx(1.9, .4, z0, 2.5, 44.4, z1, 'seal', skip=('up', 'down'))

        def panel_(p):
            seam(p, 0, p.Y(8.6), p.w, p.Y(8.6), .6, .08)
            weep(p, [p.A(a) for a in (4, 11)], p.Y(14), (6, 14), (1, 3), colour=GRIME, strength=.4)
            grubby(p, p.A(13), p.Y(11), 9, 7, .3)

        def kick(p):
            bolts(p, 1.5, 10, .7)
            dent(p, p.w * .4, p.h * .5, 4, .09)
            r = p.rng('scuff')
            for i in range(4):
                x, y, w = r.uniform(-.1, .8) * p.w, r.uniform(.35, .85) * p.h, r.uniform(4, 11)
                p.lay('#2a2e2e', p.draw(lambda d, at: d.line([at(x, y), at(x + w, y - w * r.uniform(-.2, .3))], fill=255, width=6), .5) * r.uniform(.25, .5))
            p.lay(GRIME, step(p.y, p.h * .5, p.h + 1) * .5)

        def glass_(p):
            p.fill(Tone('#4d5e56', '#74887d', '#9db0a4', '#c2cfc4', '#dde3d8'), .52 + (p.cloud(40, 'g', octaves=2) - .5) * .3)
            d = p.x * 2 + p.y
            gleam = np.maximum(step(np.abs(d - 46), 9, 8), np.maximum(step(np.abs(d - 64), 3, 2), step(np.abs(d - 82), 1.6, 1)))
            p.lay('#d6e0d6', gleam * .55)
            wipe = np.zeros_like(p.x)                                   # where a sleeve went over it
            for cx, cy, r0, n in ((6, 30, 17, 3), (16, 44, 14, 2)):
                for i in range(n): wipe = np.maximum(wipe, step(np.abs(np.hypot(p.x - cx, p.y - cy) - r0 - i * 3.2), 1.5, .5) * (p.y < cy) * (p.x > cx - 4))
            film = np.clip(p.cloud(22, 'film', octaves=3) - .42, 0, 1) * 1.4
            low = step(p.y + (field(p, 12, 'low') - .5) * 14, p.h - 16, p.h + 2)
            p.lay(DUST, np.clip(film + low * .8, 0, 1) * (1 - wipe * .7) * .8, .6)
            p.alpha = np.clip(.34 + gleam * .22 + film * .35 + low * .4 - wipe * .1, 0, .94)
            edge = np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y))
            p.lay('#5b7f6c', step(edge, 2, .4) * .6)
            p.alpha = np.maximum(p.alpha, step(edge, 2, .4) * .7)

        def hand(p):
            """A palm and fingers, dried brown, dragged down as whoever it was went."""
            c = lambda x, y, r: p.disc(x, y, r)
            palm = np.maximum(p.draw(lambda d, at: d.ellipse([*at(6.4, 11), *at(13.6, 19)], fill=255)), c(8, 12, 2))
            m_ = palm
            for (x0, y0), (x1, y1) in (((7.2, 12.5), (5.6, 5)), ((9, 11.6), (8.6, 2.8)), ((10.8, 11.6), (11.6, 3.2)), ((12.4, 12.8), (14.4, 5.6)), ((7.4, 17), (2.6, 13.4))):
                m_ = np.maximum(m_, p.draw(lambda d, at: (d.line([at(x0, y0), at(x1, y1)], fill=255, width=11), d.ellipse([*at(x1 - .8, y1 - .8), *at(x1 + .8, y1 + .8)], fill=255))))
            drag = np.zeros_like(p.x)
            for x, n in ((5.8, 20), (8.7, 26), (11.4, 22), (14, 15)): drag = np.maximum(drag, step(np.abs(p.x - x - (p.y - 14) * .05), 1.3, .4) * (p.y > 8) * step(p.y, 8 + n, 8 + n * .4) * .75)
            tex = .45 + .55 * step(field(p, 4, 'skin'), .34, .5)
            p.lay('#4d2b24', np.ones_like(p.x)), p.lay('#38201b', m_ * step(field(p, 6, 'dry'), .45, .6) * .6)
            p.alpha = np.clip(np.maximum(m_ * tex * .9, drag * (.35 + .65 * step(field(p, 5, 'drag'), .4, .55)) * .7), 0, .92)
        with s.leaf(hinge):
            s.bx(.8, .6, 6.7, 15.55, 13.6, 9.3, m, on={'north': panel_, 'south': panel_})
            s.bx(2.9, .8, 6.5, 15.3, 7.4, 6.7, 'stainless', on={'north': kick}, skip=('south',))
            s.bx(2.9, .8, 9.3, 15.3, 7.4, 9.5, 'stainless', on={'south': kick}, skip=('north',))
            s.bx(.8, 41, 6.7, 15.55, 44.2, 9.3, m)
            s.bx(.8, 13.6, 6.7, 4, 41, 9.3, m, skip=('up', 'down'))
            s.bx(13.9, 13.6, 6.7, 15.55, 41, 9.3, m, skip=('up', 'down'), on={'north': lambda p: grubby(p, p.w * .5, p.Y(23), 4, 14, .5), 'south': lambda p: grubby(p, p.w * .5, p.Y(23), 4, 14, .5)})
            s.bx(15.55, .6, 7.2, 15.97, 44.2, 8.8, 'seal')
            for z0, z1 in ((6.45, 6.75), (9.25, 9.55)):                  # the gasket round the glass
                for a0, a1, y0, y1 in ((4, 4.6, 13.6, 41), (13.3, 13.9, 13.6, 41), (4.6, 13.3, 13.6, 14.2), (4.6, 13.3, 40.4, 41)): s.bx(a0, y0, z0, a1, y1, z1, 'seal')
            x0, x1 = sorted((s.x(4.6), s.x(13.3)))
            s.film(x0, 14.2, x1, 40.4, 7.4, glass_, both=False)
            s.quad([(x0, 40.4, 8.6), (x0, 14.2, 8.6), (x1, 14.2, 8.6), (x1, 40.4, 8.6)], 'clear', on=lambda p: (glass_(p), see(p)), shade=False)

            def stripe(p):                                              # so that nobody walked into it: a band and a line, half scraped off
                worn = 1 - step(field(p, 9, 'worn'), .5, .62) * .92
                p.lay('#7f9a8b', np.ones_like(p.x)), setattr(p, 'alpha', worn * np.maximum(p.box(-9, 0, 99, p.h * .62, .2), p.box(-9, p.h * .8, 99, p.h, .1)) * .72)
            s.film(x0, 28.6, x1, 31.4, 7.3, stripe, both=False)
            if main: s.film(s.x(13.1), 13.9 + 4, s.x(6.1), 32.4, 7.24, hand, detail=1.25)
            # to pull it by when the power is gone
            for z, way in ((6.7, -1), (9.3, 1)):
                s.cyl('y', (s.x(14.7), z + way * 1.1), .42, 17.6, 28, 'stainless', sides=6)
                for y in (18.4, 26.4): s.bx(14.35, y, min(z, z + way * 1.1), 15.05, y + .8, max(z, z + way * 1.1), 'stainless', skip=('south' if way < 0 else 'north',))
        if main:                                                        # the keypad, on the post
            def pad(p):
                p.lay('#1b2523', p.box(1.6, 1.6, p.w - 1.6, p.h * .26, .2)), p.lay('#6f8f7c', p.box(2.4, 2.4, p.w * .6, 3.2, .2) * .7)
                for r in range(4):
                    for c in range(3):
                        x, y = p.w * (.22 + c * .28), p.h * (.38 + r * .155)
                        p.lay('#c3c4b5' if (r, c) not in ((0, 1), (2, 2), (3, 1)) else '#8f8f81', p.box(x - 1.5, y - 1.6, x + 1.5, y + 1.6, .3) * .9)
                        p.lift(-p.box(x - 1.6, y + 1.5, x + 1.6, y + 2.1, .2) * .14)
            s.bx(.35, 20.4, 3.9, 2.3, 26, 4.6, dark, on={'north': pad}, detail=2, skip=('south',))
            s.cyl('y', (s.x(1.3), 4.35), .3, 26, 44.2, 'zinc', sides=5, caps=(False, False))
    side('left'), side('right')

    def head(p):
        weep(p, [p.w * t for t in (.05, .3, .7, .93)], 2, (3, 8), (1, 3), colour=GRIME, strength=.5)
        seam(p, 0, p.h - 2.4, p.w, p.h - 2.4, .6, .08), bolts(p, 2, 16, .9)
    s.box((0, 44.4, 4.3), (32, 48, 11.7), post, skip=('west', 'east'), on={'north': head, 'south': head})
    s.box((0, 0, 4.4), (32, .4, 11.6), 'stainless', skip=('west', 'east', 'down'), on={'up': lambda p: (seam(p, 0, p.h * .4, p.w, p.h * .4, .9, .14), seam(p, 0, p.h * .6, p.w, p.h * .6, .9, .14))})
    s.box((13.4, 45.1, 3.7), (18.6, 47.2, 4.3), dark, skip=('south',), on={'north': lambda p: bolts(p, 1.2, r=.6)})
    s.box((14.2, 45.5, 2.9), (17.8, 46.8, 3.7), 'glow:#94703c', skip=('south',), lit=4, on={'north': lambda p: [p.lift(-p.box(x, -9, x + .8, 99, .2) * .16) for x in (1.8, 4.4)]})
    k._bake(s)
    slide = lambda by: (lambda q, way: q if way else q + np.array((by, 0, 0)))
    bulkhead(k, 'cleanroom_airlock_door', s, s.opened({'left': slide(11.6), 'right': slide(-11.6)}, {'left': (27.4, 31.6), 'right': (.4, 4.6)}), 'hinge', ('left', 'right'))
