"""Hospitals, clinics and laboratories: beds and what stands beside them, cabinets, machines, glassware."""
from __future__ import annotations

import math
from dataclasses import replace
from functools import partial

import numpy as np

from ..marks import *
from ..marks import runs as weep
from ..materials import DUST, GRIME, RUST, STEEL, tone
from ..solid import Mat, Patch, num
from ..solid import Solid as Plain
from ..stuff import named
from ..surface import Paint, Tone, step
from ..containers import display
from . import makes
from .barriers import biohazard, body, loft, relief
from .retail import castor, clear, dust, looks, mesh, row, run, shards
from .street import Thing as Moulded, _mat as others, _ring as hoop, _shell as shell

# White that has yellowed, a green that was meant to calm, steel that has dulled.
BEIGE, CASE, SHELL = 'laminate', 'plastic:#a9a899', 'plastic:#8d9089'
SHEET, BLANKET = 'linen', 'wool'
BLOOD, AMBER = tone('#4a2620'), '#7a4d28'


# --- Own materials -------------------------------------------------------------------------------------------------


def _slept(colour: str, key: str, deep: float, stripe: float = 0) -> Paint:
    """Bedding that was slept in and then left: long soft folds, a tide mark or two."""
    p = Paint(2, 2, 'slept', key).fill(tone(colour), .5)
    relief(p, p.cloud(17, 'long', octaves=2, stretch=1.7) * .7 + p.cloud(7, 'short', octaves=2) * .3, deep, 1.4)
    p.lift((p.cloud(30, 'broad', octaves=2) - .5) * .07)
    if stripe: p.lift(-p.every(8, .9, 'x') * stripe)
    p.lay(GRIME, p.patches(.22, 22, 'tide', edge=.3) * .16, .9)
    return p


def _stainless() -> Paint:
    """Brushed steel that was wiped every day, and has not been since."""
    p = Paint(2, 2, 'stainless').fill(Tone('#4b5354', '#6d7675', '#929996', '#b1b6b0', '#cdd0c8'), .55)
    p.lift((p.cloud(3, 'brush', octaves=2, stretch=12) - .5) * .035), p.lift((p.cloud(24, 'broad', octaves=2) - .5) * .09)
    p.lay('#c6c8bd', p.runs('wiped', count=9, length=(10, 30), width=(2, 6), soft=1.5) * .13)
    p.lay(RUST, p.patches(.05, 9, 'r', edge=.2) * .22, .6)
    return p


def _laminate(colour: str, key: str) -> Paint:
    """Wood printed on plastic: a pale even grain."""
    p = Paint(2, 2, 'laminate', key).fill(tone(colour), .5)
    g = p.cloud(2.4, 'grain', octaves=2, stretch=16)
    p.lift((g - .5) * .055), p.lift(-step(p.cloud(5, 'vein', octaves=3, stretch=9), .74, .9) * .05), p.lift((p.cloud(26, 'broad', octaves=2) - .5) * .05)
    return p


OWN = {'linen': lambda: Mat(lambda: _slept('#adaa99', 'linen', .11), edge=.02, grime=.45), 'wool': lambda: Mat(lambda: _slept('#6f7f84', 'wool', .15, .025), edge=.02, grime=.4),
       'stainless': lambda: Mat(_stainless, edge=.07, grime=.35), 'laminate': lambda: Mat(lambda: _laminate('#a6977a', 'beige'), edge=.05, grime=.45), 'laminate_dark': lambda: Mat(lambda: _laminate('#7d6950', 'dark'), edge=.06, grime=.45)}
_made: dict[str, Mat] = {}


KNOCK = Tone('#5b564b', '#746e60', '#8a8474')                       # what shows where baked enamel was knocked: the grey coat under it


@named
def mats(name: str) -> Mat:
    if name in OWN:
        return _made.setdefault(name, None) or _made.update({name: OWN[name]()}) or _made[name]
    if name.startswith('enamel:'):                                      # indoors it chips here and there, and does not rust at every edge
        if name not in _made: _made[name] = replace(others(name), chip=KNOCK, chips=.07, made=None)
        return _made[name]
    return others(name)


# --- Hands for all of them -----------------------------------------------------------------------------------------


class Solid(Moulded):
    """A Solid with moulded and bulging faces, in any number of blocks: corners off their face's plane are put back when the
    models are written ({@link body}, {@link loft})."""

    def __init__(self, *args, **kw):
        super().__init__(*args, **kw)
        self.corners: list[tuple[np.ndarray, np.ndarray]] = []

    def bake(self, by=None):
        return Plain.bake(self, by or mats)

    def quad(self, q, mat, on=None, both: bool = False, **kw) -> None:
        """As ever, its texture's top on its first and last corner, also when the third lies out beyond the other two."""
        c = [np.array(a, float) for a in q]
        k = np.linalg.lstsq(np.stack([c[3] - c[0], c[1] - c[0]], 1), c[2] - c[0], rcond=None)[0]
        if k.max() < 1.001:
            return Plain.quad(self, q, mat, on, both, **kw)
        m, t = self.stack[-1]
        c = [m @ a + t for a in c]
        for flip in (False, True)[:2 if both else 1]:
            p, bl, br, tr = c if not flip else (c[3], c[2], c[1], c[0])
            u, v = tr - p, bl - p
            a, b = np.linalg.lstsq(np.stack([u, v], 1), br - p, rcond=None)[0]
            A, B, n = max(1, a), max(1, b), np.cross(v, u)
            fn = (lambda q_: (on(q_), q_.mirror())) if on and flip else on
            self.patches.append(Patch(p, u * A, v * B, n / np.linalg.norm(n), mat, fn, poly=[(0, 0), (0, 1 / B), (a / A, b / B), (1 / A, 0)], detail=kw.get('detail', 1.0), offset=kw.get('offset', (0, 0)),
                                      lit=kw.get('lit', 0), shade=kw.get('shade', True), name=kw.get('name', 'quad'), cond=self.conds[-1]))

    def models(self, texture: str, size=None, free: bool = False) -> dict:
        out = super().models(texture, size, free)
        if not self.corners:
            return out
        flat, true = (np.array(c) for c in zip(*self.corners))
        for cell, m in out.items():
            by = np.array(cell, float) * 16
            for holder in (m, *m.get('parts', [])):
                quads = []
                for quad in holder.get('quads', []):
                    for point in quad['points']:
                        d = np.abs(flat - by - np.array(point[:3], float)).max(1)
                        if d.min() < .003:
                            point[:3] = [num(c) for c in true[d.argmin()] - by]
                    a, b, c, d = quad['points']
                    q = np.array([p[:3] for p in quad['points']], float)
                    n = np.cross(q[2] - q[0], q[3] - q[1])
                    bent = abs((q[1] - q[0]) @ n) / max(1e-6, np.linalg.norm(n))
                    quads += [quad] if bent < .03 else [{**quad, 'points': [a, b, c, c]}, {**quad, 'points': [a, c, d, d]}]
                if quads:
                    holder['quads'] = quads
        return out


def castors(s, xs, zs, h: float = 1.4) -> None:
    for x in xs:
        for z in zs: castor(s, x, z, h)


def slot(p, x0: float, y0: float, x1: float, y1: float, card: bool = True, seed: int = 0) -> None:
    """A label holder: a pressed frame with a yellowed card in it, or none."""
    panel(p, x0, y0, x1, y1, 'silver', .1, t=.45)
    p.lay(tone('cream' if card else '#4b4f4a'), p.box(x0 + .8, y0 + .8, x1 - .8, y1 - .8, .1) * .95, .62 if card else .4)
    if card:
        r = p.rng('card', x0, y0, seed)
        for y in np.arange(y0 + 1.7, y1 - 1.2, 1.5): p.lay(tone('dark'), p.box(x0 + 1.5, y - .3, x0 + 1.5 + (x1 - x0 - 3) * (.5 + .5 * r.random()), y + .3, .1) * .6, .35)


def lamp(p, x: float, y: float, colour: str = '#7fae72', r: float = .8, on: bool = True) -> None:
    p.lay('#22282a', p.disc(x, y, r + .5, .3) * .8)
    p.lay(colour if on else '#4a504c', p.disc(x, y, r, .3))


def creases(p, seed: int = 0, much: float = 1, cell: float = 11) -> None:
    """Cloth that has lain: soft folds with light on one side."""
    relief(p, p.cloud(cell, 'creases', seed, octaves=3), .13 * much, 1.2)
    p.lift((p.cloud(cell * 1.6, 'shade', seed, octaves=2) - .5) * .06 * much)


def stain(p, x: float, y: float, r: float, colour=None, strength: float = .5, seed: int = 0) -> None:
    """Something spilt that dried: darker at its rim."""
    d = np.hypot(p.x - x, p.y - y) / r + (p.cloud(max(3., r), 'spill', x, y, seed, octaves=3) - .5) * .8
    m = step(d, 1, .8)
    p.lay(colour or tone('#6b5638'), m * strength * (.62 + .38 * step(d, .5, .95)), .45)


def cushion(s: Solid, lo, hi, material, bevel: float = .8, on=None, skip=(), detail: float = 1) -> None:
    """A pad with soft upper edges: a chamfer all round its top. {@code on}: 'up' and 'side'; {@code skip}: sides where it goes
    on, with neither face nor chamfer."""
    (x0, y0, z0), (x1, y1, z1), b = lo, hi, bevel
    m, on = y1 - b * .8, on or {}
    s.box(lo, (x1, m, z1), material, on={'side': on.get('side')} if on.get('side') else None, skip=('up', 'down', *skip), detail=detail)
    in_ = lambda side: 0 if side in skip else b
    a, c, d, e = x0 + in_('west'), x1 - in_('east'), z0 + in_('north'), z1 - in_('south')
    s.quad([(a, y1, d), (a, y1, e), (c, y1, e), (c, y1, d)], material, on=on.get('up'), detail=detail)
    rim = lambda p: p.lift(.03)
    for side, q in (('north', [(c, y1, d), (x1, m, z0), (x0, m, z0), (a, y1, d)]), ('south', [(a, y1, e), (x0, m, z1), (x1, m, z1), (c, y1, e)]),
                    ('west', [(a, y1, d), (x0, m, z0), (x0, m, z1), (a, y1, e)]), ('east', [(c, y1, e), (x1, m, z1), (x1, m, z0), (c, y1, d)])):
        if side not in skip: s.quad(q, material, on=rim, detail=detail)


def field(s: Solid, xs, zs, height, material, on=None, sides: float | None = None, detail: float = 1) -> None:
    """A soft surface over a grid: {@code height(x, z)} at each crossing; {@code sides}: it falls to that height all round.
    {@code on(p, i, j)} paints a patch."""
    h = {(i, j): height(x, z) for i, x in enumerate(xs) for j, z in enumerate(zs)}
    at = lambda i, j: (xs[i], h[i, j], zs[j])
    for i in range(len(xs) - 1):
        for j in range(len(zs) - 1):
            s.skin([at(i, j), at(i, j + 1), at(i + 1, j + 1), at(i + 1, j)], material, on=partial(on, i=i, j=j) if on else None)
    if sides is None: return
    low = lambda i, j: (xs[i], sides, zs[j])
    n, m = len(xs) - 1, len(zs) - 1
    for i in range(n):
        s.quad([at(i + 1, 0), low(i + 1, 0), low(i, 0), at(i, 0)], material), s.quad([at(i, m), low(i, m), low(i + 1, m), at(i + 1, m)], material)
    for j in range(m):
        s.quad([at(0, j), low(0, j), low(0, j + 1), at(0, j + 1)], material), s.quad([at(n, j + 1), low(n, j + 1), low(n, j), at(n, j)], material)


# --- What stands on their shelves ----------------------------------------------------------------------------------


def flask(s: Solid, at, colour: str = AMBER, r: float = .9, h: float = 2.8, full: float = .6, cap: str = 'cream', card: str | None = 'cream', lying: float | None = None, sides: int = 6) -> None:
    """A bottle of glass: what is left in it stands to a level, a label round it, a cap. {@code full}: how high; {@code
    lying}: on its side, turned so many degrees."""
    x, y, z = at

    def side(p):
        k = p.h * (1 - full * .92)
        p.lay(tone('#8fa3a0'), p.box(-9, -1, 999, k, .2) * .85, .62)
        p.lift(p.box(-9, k - .5, 999, k + .3, .1) * .1)
        if card:
            i = int(round(p.left / p.w)) if hasattr(p, 'left') else 0
            p.lay(tone(card), p.box(-9, p.h * .36, 999, p.h * .8, .2) * .95 * (i % 6 != 4), .6)
            p.lay(tone('dark'), p.box(-9, p.h * .5, 999, p.h * .56, .2) * .6 * (i % 6 not in (4, 5)), .35)
        p.lift(p.every(p.w, .7, 'x', .9) * .09)
    with s.turned(*([] if lying is None else [('z', 90, (0, 0, 0)), ('y', lying, (0, 0, 0))]), move=(x + (0 if lying is None else math.cos(math.radians(lying)) * h / 2), y + (0 if lying is None else r * .9), z)):
        s.cyl('y', (0, 0), r, 0, h * .68, f'plastic:{colour}', sides=sides, on=side, caps=(lying is not None, False))
        s.cyl('y', (0, 0), r, h * .68, h * .82, 'plastic:#8fa3a0' if full < .8 else f'plastic:{colour}', sides=sides, r2=r * .5, caps=(False, False))
        s.cyl('y', (0, 0), r * .55, h * .82, h, f'plastic:{cap}', sides=5, caps=(False, True))


def pack(s: Solid, at, size, colour: str = '#5f7f86', turn: float = 0, kind: int = 0) -> None:
    """A small printed carton. {@code kind}: a band, a round mark, or two stripes."""
    x, y, z = at
    w, h, d = size

    def side(p):
        if kind == 0: p.lay(tone(colour), p.box(-1, p.h * .5, p.w + 1, p.h * .85, .1) * .9, .5)
        elif kind == 1: p.lay(tone(colour), p.box(-1, -1, p.w * .34, p.h + 1, .1) * .9, .5)
        else: [p.lay(tone(colour), p.box(-1, p.h * a, p.w + 1, p.h * (a + .16), .1) * .9, .5) for a in (.2, .62)]
        if p.w > 4: p.lay(tone('dark'), p.box(p.w * .45, p.h * .18, p.w * .88, p.h * .18 + .8, .1) * .6, .35)
    with s.turned(*([('y', turn, (0, 0, 0))] if turn else []), move=(x, y, z)):
        s.box((-w / 2, 0, -d / 2), (w / 2, h, d / 2), 'card' if kind == 3 else 'plastic:#b5b2a1', on={'side': side}, skip=('down',), loose=True)


def tubes(n: int, colours, seed: int = 0, gone: float = .2, level: float = .6):
    """A row of vials or tubes, cut out: glass above, what is in it below, stoppers."""
    def fn(p):
        r, w, keep = p.rng('tubes', seed), p.w / n, np.zeros((p.H, p.W))
        for i in range(n):
            c, lost, k = colours[int(r.random() * len(colours))], r.random() < gone, p.h * (1 - level * (.5 + .7 * r.random()))
            if lost: continue
            x, b = (i + .5) * w, w * .36
            m = p.box(x - b, 0, x + b, p.h, .1)
            keep = np.maximum(keep, m)
            p.lay(tone('#91a5a3'), m, .62), p.lay(tone(c), m * (p.y > k), .5)
            p.lay(tone(('#7f8d92', 'red', 'cream')[int(r.random() * 3)]), p.box(x - b, -1, x + b, p.h * .2, .1), .5)
            p.lift(p.box(x - b * .7, p.h * .24, x - b * .2, p.h, .2) * .14)
        p.cut(1 - step(keep, .4, .6))
    return fn


def jars(n: int, colours, seed: int = 0, gone: float = 0, tall: float = 1):
    """A row of stoppered bottles, cut out along their outline, each filled to its own level."""
    def fn(p):
        r, w, keep = p.rng('jars', seed), p.w / n, np.zeros((p.H, p.W))
        for i in range(n):
            c, lost, h = colours[int(r.random() * len(colours))], r.random() < gone, p.h * (.7 + .3 * r.random()) * tall
            level = .3 + .6 * r.random()
            if lost: continue
            x, b, top = (i + .5) * w + r.normal(0, w * .04), w * (.34 + .1 * r.random()), p.h - h
            m = np.maximum(p.box(x - b, top + h * .3, x + b, p.h, .1), p.box(x - b * .5, top, x + b * .5, top + h * .34, .1))
            keep = np.maximum(keep, m)
            t = np.clip(.62 - (p.x - x) / b * .2, 0, 1)
            p.lay(tone('#8fa3a0'), m, t), p.lay(tone(c), m * (p.y > top + h * (1 - level * .7)), t)
            p.lay(tone(('cream', 'white', '#b0a27a')[int(r.random() * 3)]), p.box(x - b, top + h * .52, x + b, top + h * .8, .1) * .92, t)
            p.lay(tone('dark'), p.box(x - b * .6, top + h * .62, x + b * .5, top + h * .62 + .6, .1) * .6, .35)
            p.lay(tone(('cream', 'dark', '#6f5b42')[int(r.random() * 3)]), p.box(x - b * .56, top, x + b * .56, top + h * .16, .1), .5)
        p.cut(1 - step(keep, .4, .6))
    return fn


# --- The ward ------------------------------------------------------------------------------------------------------


def _bed(n: int) -> Solid:
    """A ward bed, head to the north, two blocks long. Whatever its look, the blanket crosses the middle the same way, so that
    any head goes with any foot. The first is made; in the second someone got up in a hurry."""
    s = Solid('hospital_ward_bed', dirt=.9)
    pipe = 'enamel:#aeab9b'
    # what it stands on: castors, two rails, links that lean when it is cranked up
    castors(s, (2.4, 13.6), (4.4, 27.6), 2.3)
    for x in (2.0, 13.2): s.box((x, 2.3, 3.6), (x + .8, 3.2, 28.4), pipe, skip=('down',))
    for z in (7.6, 23.8): s.box((2.8, 2.45, z), (13.2, 3.05, z + .8), pipe, skip=('west', 'east', 'down'))
    for x in (3.4, 12.6):
        for z in (8.2, 21): s.tube([(x, 2.8, z), (x, 6.6, z + 3.4)], .42, 'steel', ends=False)
    s.tube([(8, 4.7, 9.9), (8, 4.7, 30.6), (8, 4.7, 31.3)], .3, 'steel', ends=False)
    s.tube([(8, 4.7, 31.2), (9.8, 4.1, 31.4), (9.8, 4.1, 32.2)], .26, 'chrome', sides=3)
    # the frame the mattress lies in
    side = lambda p: (p.lift(-p.box(-9, p.h - .7, 999, p.h, .2) * .08), [weep(p, (x,), 0, (1.5, 3), strength=.6) for x in (7, 26, 43) if x < p.w])
    for x in (.9, 14.1): s.box((x, 6.3, 1.5), (x + 1, 7.4, 30.5), pipe, {'side': side})
    for z in (1.5, 29.7): s.box((1.9, 6.4, z), (14.1, 7.3, z + .8), pipe, skip=('west', 'east'))
    s.box((1.9, 6.6, 2.3), (14.1, 6.9, 29.7), 'zinc', only=('down', 'up'))

    # the mattress in its sheet
    def lain(p):
        p.lift(-np.clip(1 - np.hypot((p.x - p.w / 2) / (p.w * .42), (p.y - p.h * .8) / (p.h * .7)), 0, 1) * .05)
        stain(p, p.w * .56, 18, 5.5, strength=.3), stain(p, p.w * .36, 22, 3, BLOOD if n else None, .42)
    tuck = lambda p: p.lift(-p.box(-9, p.h - 1, 999, p.h, .5) * .07)
    cushion(s, (1.6, 6.9, 2.4), (14.4, 9.8, 16), SHEET, .7, {'up': lain, 'side': tuck}, skip=('south',)), cushion(s, (1.6, 6.9, 16), (14.4, 9.8, 29.6), SHEET, .7, {'side': tuck}, skip=('north',))
    # the pillow, a head's hollow in it
    with s.turned(('y', (4, -17)[n], (8, 0, 5)), ('x', (0, 3)[n], (8, 9.8, 5)), move=((0, 1.1)[n], 0, (0, .5)[n])):
        def high(x, z):
            u, v = abs(x - 8) / 5.1, abs(z - 5) / 2.6
            return 9.85 + 2.2 * (1 - u ** 3.2) * (1 - v ** 2.6) * (1 - .38 * math.exp(-((x - 8.4) / 2.2) ** 2 - ((z - 5) / 1.6) ** 2)) + .25
        field(s, (2.9, 5.2, 8.4, 11.2, 13.1), (2.4, 3.6, 6.2, 7.6), high, SHEET, lambda p, i, j: stain(p, p.w * .5, p.h * .5, 3, strength=.35) if (i, j) == (2, 1) else None, sides=9.8)
    # the blanket: its hem turned down over it, hanging to the rails on both sides
    z0, y = (11.2, 13.6)[n], 10.42
    end = 29.9 if not n else 24.4
    for a, b in ((z0, 16), (16, end)): s.quad([(1.1, y, a), (1.1, y, b), (14.9, y, b), (14.9, y, a)], BLANKET)
    cuts = [z0, 16, 20.4, 25.2, 29.9] if not n else [z0, 16, 20.2, end]
    hem = {c: h for c, h in zip(cuts, (7.6, 7.2, 6.4, 7.5, 6.8))}
    for a, b in zip(cuts, cuts[1:]):
        for x, w in ((1.1, -1), (14.9, 1)):
            q = [(x, y, a), (x + w * .45, hem[a], a), (x + w * .45, hem[b], b), (x, y, b)]
            s.quad(q if w < 0 else q[::-1], BLANKET, on=lambda p: p.lay(tone('#a7a390'), p.box(-9, p.h - 1.4, 999, p.h - .6, .2) * .4, .5), both=True)
    if n == 0:
        s.quad([(1.1, y, end), (1.1, 7.4, end + .25), (14.9, 7.2, end + .25), (14.9, y, end)], BLANKET)
        s.box((1.0, 8.9, 9.6), (15, 10.85, 12.4), SHEET, {'up': lambda p: p.lift(-p.box(-9, p.h - 1, 999, p.h, .3) * .07)}, skip=('down',))
    else:                                                               # thrown back towards the foot, in a heap
        heap = lambda x, z: 10.5 + (2.3 - .25 * abs(x - 6.4)) * math.exp(-((z - 24.8) / 1.5) ** 2) * (.8 + .2 * math.sin(x * 1.4))
        field(s, (.8, 4.4, 8.2, 12, 15.3), (22.4, 24, 25.6, 27.6), heap, BLANKET, sides=9.7)
        s.quad([(1, 10.8, 13), (1, 10.5, 15.4), (15, 10.48, 14.9), (15, 10.8, 12.4)], SHEET), s.quad([(15, 10.8, 12.4), (15, 10.0, 11.5), (1, 9.9, 12.0), (1, 10.8, 13)], SHEET)

    # head and foot: a bent pipe, a laminate board hung in it
    for z, top, foot in ((1, 15.2, 1.8), (31, 12.6, 1.8)):
        s.tube([(1.2, foot, z), (1.2, top - 1.9, z), (2.8, top, z), (13.2, top, z), (14.8, top - 1.9, z), (14.8, foot, z)], .56, 'chrome', ends=False)
        a, b = (8.3, 13.7) if z == 1 else (7.9, 11.1)

        def board(p, z=z):
            p.lift(-p.box(p.w / 2 - 4, 1.8, p.w / 2 + 4, 4, .6) * .24), p.lift(p.box(p.w / 2 - 3.6, 4, p.w / 2 + 3.6, 4.5, .2) * .08)
            seam(p, 0, p.h - 1.2, p.w, p.h - 1.2, .5, .08), scratch(p, 2, p.h * .7, 7, p.h * .66, '#6e6048', .5, .5)
        s.box((1.76, a, z - .34), (14.24, b, z + .34), BEIGE, {'side': board})
        for x in (1.2, 14.8): s.cyl('y', (x, z), .75, 0, foot, 'rubber', sides=5, r2=.62, caps=(False, False))
    if n == 0:                                                          # a chart on its clip
        s.box((9, 7.9, 31.36), (12.6, 12, 31.6), 'ply', {'south': lambda p: (patch(p, .8, 1.4, p.w - .8, p.h - .6, 'cream', .04, .62), [p.lay(tone('dark'), p.box(1.6, y, p.w - 2 - (y % 2), y + .5, .1) * .5, .3) for y in (2.6, 3.7, 4.8, 5.9)])})
        s.box((10.2, 11.5, 31.6), (11.4, 12.4, 31.9), 'chrome')

    # side rails: one stands, one is let down
    for x, y0, up in ((.45, 7.2, 5.1), (15.55, 3.3, 4.4)):
        z0_, z1_ = 7.2, 19.4
        s.tube([(x, y0, z0_), (x, y0 + up - .9, z0_), (x, y0 + up, z0_ + .9), (x, y0 + up, z1_ - .9), (x, y0 + up - .9, z1_), (x, y0, z1_)], .36, 'chrome', ends=False)
        for z in (10.2, 13.2, 16.4): s.quad([(x, y0 + up, z - .22), (x, y0 + .2, z - .22), (x, y0 + .2, z + .22), (x, y0 + up, z + .22)], 'chrome', both=True)
        s.box((x - .38, y0 - .3, z0_ - .5), (x + .38, y0 + .4, z1_ + .5), pipe)
    if n:                                                               # a bag still hangs from the rail
        s.quad([(16.1, 5.6, 27), (16.1, 2.3, 26.8), (16.1, 2.3, 24.2), (16.1, 5.6, 24.4)], 'plastic:#a4a58f', on=lambda p: (p.lay(tone('#8a7434'), step(p.y, p.h * .55, p.h * .6) * .85, .5), p.lift(p.box(1, 1, 1.8, p.h, .2) * .1)), both=True)
        s.tube([(16, 5.5, 25.7), (15.6, 6.7, 25.7)], .14, 'chrome', sides=3, ends=False), s.tube([(16.05, 2.4, 25.5), (15.8, 1, 24.4), (15.2, .25, 21), (14.6, .2, 18)], .16, 'plastic:#8d8a62', sides=3)
    return s


@makes('hospital_ward_bed_head', 'hospital_ward_bed_foot')
def hospital_ward_bed(k):
    names = {'head': [], 'foot': []}
    for n in (0, 1):
        s = _bed(n)
        tex = 'hospital_ward_bed' + ('_b' if n else '')
        k._bake(s)
        k._png(f'textures/block/{tex}.png', s)
        cells = s.models(f'{k.ns}:block/{tex}', (1, 1, 2))
        for z, half in enumerate(('head', 'foot')):
            name = f'hospital_ward_bed_{half}' + ('_b' if n else '')
            k.json(f'models/block/{name}.json', cells[0, 0, z])
            names[half].append(name)
    for half in names:
        k.state(f'hospital_ward_bed_{half}', {'': names[half]})
        k.json(f'models/item/hospital_ward_bed_{half}.json', {'parent': f'{k.ns}:block/hospital_ward_bed_{half}', 'display': display({'elements': [{'from': [0, 0, 0], 'to': [16, 15, 16]}]})})
    k.show('ward bed', ('hospital_ward_bed_head[facing=north]', 0, 0, 0), ('hospital_ward_bed_foot[facing=north]', 0, 0, 1))
    k.show('ward beds', *[(f'hospital_ward_bed_{h}[facing=north]', x, 0, z) for x in (0, 2, 4) for z, h in enumerate(('head', 'foot'))])


@makes('iv_stand')
def iv_stand(k):
    looks(k, 'iv_stand', {'': [_drip(0), _drip(1)]})


def _drip(n: int) -> Solid:
    """A drip on five castors, a head taller than a bed: a bag half run out; or a pump on the pole and only an empty bag left."""
    s = Solid('iv_stand' + ('_b' if n else ''), dirt=.8)
    for i in range(5):
        a = math.radians(72 * i + (18, 40)[n])
        c, d = math.cos(a), math.sin(a)
        s.tube([(8 + c * .5, 2.1, 8 + d * .5), (8 + c * 3.2, 1.7, 8 + d * 3.2), (8 + c * 4.6, 1.1, 8 + d * 4.6)], .4, 'zinc', sides=3, ends=False)
        with s.turned(('y', -72 * i - (18, 40)[n] + 70, (0, 0, 0)), move=(8 + c * 4.4, 0, 8 + d * 4.4)):
            s.cyl('z', (0, .5), .55, -.3, .3, 'rubber', sides=5)
    s.cyl('y', (8, 8), .95, 1.4, 2.8, 'plastic:dark', sides=6)
    s.cyl('y', (8, 8), .5, 2.8, 15.6, 'chrome', sides=6, caps=(False, False), on=lambda p: weep(p, (p.w * 1.5, p.w * 4.2), 0, (5, 12), strength=.4))
    s.cyl('y', (8, 8), .85, 15, 16.6, 'plastic:dark', sides=6), s.tube([(8.6, 15.8, 8), (9.9, 15.8, 8)], .34, 'plastic:dark')
    top = 25.6
    s.cyl('y', (8, 8), .3, 16.6, top, 'chrome', sides=5, caps=(False, True))
    for a in ((1, 0), (-1, 0)):                                         # two hooks, bent out and up like horns
        s.tube([(8, top - .3, 8), (8 + a[0] * 1.6, top - .5, 8), (8 + a[0] * 2.8, top - .9, 8), (8 + a[0] * 3.3, top - .2, 8)], .2, 'chrome', sides=3)

    def bag(level):
        def on(p):
            k = p.h * (1 - level)
            p.lift(.02 + p.box(-1, -1, p.w + 1, k, .3) * .05)
            p.lay(tone('#8b9a86'), p.box(-1, k, p.w + 1, p.h, .3) * .75, .5)
            p.lift(p.box(-1, k - .4, p.w + 1, k + .4, .2) * -.12), p.lift(p.box(1, 2, 1.9, p.h - 1, .3) * .14)
            p.lay(tone('dark'), (p.box(p.w * .3, p.h * .28, p.w * .82, p.h * .28 + .8, .1) + p.box(p.w * .3, p.h * .4, p.w * .7, p.h * .4 + .8, .1)) * .6, .4)
            for y in np.arange(p.h * .5, p.h * .9, 1.6): p.lay(tone('dark'), p.box(p.w - 2, y, p.w - .6, y + .5, .1) * .6, .4)
            p.cut(np.maximum(p.box(-1, -1, 1.2, 1.1), p.box(p.w - 1.2, -1, p.w + 1, 1.1)))
        return on

    def hung(x, level, lean, turn=0):
        with s.turned(('z', lean, (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(x, top - .85, 8)):
            s.box((-1.5, -5.6, -.5 * max(.35, level)), (1.5, -.5, .5 * max(.35, level)), 'plastic:#a9b0a2', on={'side': bag(level)}, skip=('up',))
            s.box((-.25, -.7, -.1), (.25, .2, .1), 'plastic:#a9b0a2')
            s.cyl('y', (0, 0), .22, -6.4, -5.6, 'plastic:#6f8790', sides=4)
    line = 'plastic:#a7b1a6'
    if n == 0:
        hung(11.1, .55, 0, 8)
        s.cyl('y', (11.1, 8), .42, 16.4, 18, 'plastic:#9fb0ac', sides=6, on=lambda p: p.lay(tone('#8b9a86'), p.box(-9, p.h * .55, 99, p.h, .2) * .8, .5))      # the drip chamber
        s.tube([(11.1, 18.3, 8), (11.1, 16.4, 8)], .12, line, sides=3, ends=False)
        s.tube([(11.1, 16.4, 8), (11.3, 12.6, 7.8), (10.4, 8.6, 7.2), (8.9, 6.2, 6.8), (7.6, 7.6, 6.9), (7.5, 10.2, 7.3), (6.9, 7.2, 6.7), (7.2, 3.9, 6.4)], .14, line, sides=3)      # wound once over its own clamp
        s.box((10.95, 13.4, 7.5), (11.75, 14.2, 8.2), 'plastic:#55707a')
        s.quad([(4.7, top - .6, 8.05), (4.5, top - 4.6, 7.8), (3.4, top - 4.5, 8.3), (3.2, top - 1.9, 8.2)], 'plastic:#8f978c', on=lambda p: (relief(p, p.cloud(4, 'crush', octaves=2), .16), p.lift(p.box(1, 1, 1.7, p.h, .2) * .1)), both=True)
    else:                                                               # the pump that counted for it
        def face(p):
            screen(p, 1.4, 1.2, p.w - 1.4, p.h * .4, '#262f2c'), p.lay('#5f7567', p.box(2.6, 2.4, p.w * .55, 3.2, .1) * .7)
            for i in range(3): panel(p, 1.6 + i * 2.6, p.h * .5, 3.4 + i * 2.6, p.h * .5 + 1.6, ('#6e7f6c', '#a08a4a', '#7f4a40')[i], .1)
            seam(p, 1, p.h * .74, p.w - 1, p.h * .74, .6, .12), scratch(p, 3, p.h * .86, 7, p.h * .82)
        s.box((5.9, 9.6, 5.4), (10.1, 14.2, 7.3), CASE, {'north': face, 'side': lambda p: vent(p, 1, p.h * .5, p.w - 1, p.h - 1.4, 1.6)})
        s.box((7.1, 11, 7.3), (8.9, 13, 8.9), 'plastic:dark', skip=('north',))
        hung(4.9, .08, -5, -20)
        s.tube([(5.4, 18.2, 8.2), (5.8, 15.6, 7.4), (6.8, 14.4, 6.6)], .14, line, sides=3, ends=False), s.tube([(9, 9.6, 6.4), (9.6, 7.4, 6), (8.9, 3.6, 5), (6.8, .5, 3.2), (3.6, .2, 2.4)], .14, line, sides=3)
        s.tube([(9.6, 10.4, 7.2), (11.2, 8.8, 8.6), (10.6, 6.2, 9), (9.8, 8.4, 9.2), (9.1, 9.8, 8.8)], .18, 'rubber', sides=3, ends=False)      # its flex, looped up
    return s


@makes('medical_screen')
def medical_screen(k):
    """A folding screen in three leaves, a head lower than a man: pipe, castors, green cloth gathered on two rods, one hem torn
    off its rod."""
    s = Solid('medical_screen', dirt=.9)
    knots, top, foot = [(.7, 9.9), (5.6, 6.7), (10.5, 9.6), (15.3, 6.9)], 26.2, 1.3
    cloth = 'cloth:#83917f'

    def gather(leaf, half):
        def on(p):
            f = np.sin((p.x + half * p.w) * 1.55 + (p.cloud(9, 'pleat', leaf, octaves=2, stretch=4) - .5) * 5)
            p.lift(f * .045 - np.clip(-f - .6, 0, 1) * .1)
            for y in (.8, p.h - .8): p.lift(-p.box(-9, y - .9, 99, y + .3, .4) * .08)
            weep(p, (p.w * (.3 + .4 * half),), p.h * .6, (8, 16), (3, 6), GRIME, .35)
            p.lay(GRIME, step(p.y, p.h * .72, p.h) * .3 * (.5 + p.cloud(8, 'foot', leaf, octaves=3)), .7)
            if leaf == 1 and half: stain(p, 1.6, p.h * .5, 2.4, BLOOD, .4), weep(p, (1, 2.6), p.h * .53, (5, 12), (.8, 1.4), BLOOD, .5)
            if leaf == 2: p.cut((p.y > p.h - 1 - 9 * step((p.x / p.w + 1 - half) / 2, .95, .1) * (.7 + .4 * p.cloud(4, 'rag', octaves=2))) * 1.0)
        return on
    for i, ((xa, za), (xb, zb)) in enumerate(zip(knots, knots[1:])):
        n = np.array((xb - xa, zb - za)) / math.hypot(xb - xa, zb - za)
        a, b = (xa + n[0] * .3, za + n[1] * .3), (xb - n[0] * .3, zb - n[1] * .3)
        P = lambda c, y: (c[0], y, c[1])
        s.tube([P(a, foot), P(a, top - .8), P((a[0] + n[0] * .8, a[1] + n[1] * .8), top), P((b[0] - n[0] * .8, b[1] - n[1] * .8), top), P(b, top - .8), P(b, foot)], .36, 'enamel:#a9a797', ends=False)
        s.tube([P(a, 4.6), P(b, 4.6)], .28, 'chrome', sides=3, ends=False), s.tube([P(a, top - 1.4), P(b, top - 1.4)], .28, 'chrome', sides=3, ends=False)
        mid = ((a[0] + b[0]) / 2 - n[1] * .35, (a[1] + b[1]) / 2 + n[0] * .35)
        c, d = (a[0] + n[0] * .45, a[1] + n[1] * .45), (b[0] - n[0] * .45, b[1] - n[1] * .45)
        for u, v, half in ((c, mid, 0), (mid, d, 1)):                   # a little fuller in the middle
            s.quad([P(v, top - 1.1), P(v, 4.3), P(u, 4.3), P(u, top - 1.1)], cloth, on=gather(i, half), both=True)
        for y in (6.4, 14, 21.6): s.box((xb - .65, y, zb - .65), (xb + .65, y + 1, zb + .65), 'zinc') if i < 2 else None
    for x, z in (knots[0], knots[1], knots[2], knots[3]):
        s.cyl('x', (.62, z), .62, x - .35, x + .35, 'rubber', sides=6), s.box((x - .6, 1, z - .6), (x + .6, 1.5, z + .6), 'steel', skip=('down',))
    k.prop('medical_screen', s)


@makes('ward_curtain')
def ward_curtain(k):
    """A curtain on its own rail: pipe posts where it ends, rings and a strip of net at the top, a hem at the foot. Its folds go
    on from block to block; the last ring at the east end has let go."""
    s = Solid('ward_curtain', along='xy', ground=False, dirt=.8)
    cloth, pipe = 'vinyl:#95a49a', 'enamel:#a9a797'
    line = [(0, 8.1), (1.2, 7.0), (2.9, 9.1), (4.3, 7.2), (6.0, 8.9), (7.2, 7.1), (9.1, 9.2), (10.5, 7.3), (12.2, 9.0), (13.6, 6.9), (15.2, 8.9), (16, 8.1)]

    def fold(part, i):
        shut = (line[i + 1][1] - line[i][1]) > 0
        def on(p):
            p.lift((-.05 if shut else .035) + (p.x / max(1, p.w) - .5) * (.07 if shut else -.07))
            p.lift((p.cloud(14, 'hang', octaves=2, stretch=5) - .5) * .06)
            if part == 'head':                                          # net, so that air gets in
                net = np.maximum(p.every(2, .8, 'x', .5), p.every(2, .8, 'y', .5))
                p.cut((net < .5) * p.box(-9, 1.6, 99, 7.4, .01)), p.lift(p.box(-9, 7.4, 99, 8.6, .2) * .06 - p.box(-9, 8.6, 99, 9.2, .2) * .08)
            if part == 'foot':
                p.lay(GRIME, step(p.y / p.h + (p.cloud(9, 'dirt', octaves=3) - .5) * .5, .55, 1.25) * .75, .65)
                p.lift(-p.box(-9, p.h - 3.4, 99, p.h - 2.8, .2) * .1)
                p.lay(tone('#75684a'), step(np.abs(p.y - p.h * .62 - 3 * np.sin(p.x * .3 + i * 1.7)), .9, .2) * .3 * (i % 5 < 3), .5)
        return on
    def sheet(y1, y0, part, but=(), kick=0):
        for i, ((xa, za), (xb, zb)) in enumerate(zip(line, line[1:])):
            if i in but: continue
            k_ = 1 + kick
            s.quad([(xb, y1, zb), (xb, y0, 8 + (zb - 8) * k_), (xa, y0, 8 + (za - 8) * k_), (xa, y1, za)], cloth, on=fold(part, i), both=True)
    with s.only(down=True, up=True): sheet(16, 0, 'body')
    with s.only(down=True, up=False):
        with s.only(east=True): sheet(14.2, 0, 'head')
        with s.only(east=False):
            sheet(14.2, 0, 'head', (9, 10))
            for (xa, za, ya), (xb, zb, yb), i in (((13.6, 6.9, 14.2), (14.8, 8.5, 12.4), 9), ((14.8, 8.5, 12.4), (15.6, 8.2, 9.4), 10)):
                xe, ze = (15.2, 8.9) if i == 9 else (16, 8.1)
                s.quad([(xb, yb, zb), (xe, 0, ze), line[i][:1] + (0,) + line[i][1:], (xa, ya, za)], cloth, on=fold('body', i), both=True)
    with s.only(down=False):
        with s.only(up=True): sheet(16, 1.6, 'foot', kick=.12)
        with s.only(up=False): sheet(14.2, 1.6, 'foot', kick=.12)
        for side, x in (('west', .45), ('east', 15.55)):
            with s.only(**{side: False}):
                s.box((x - .4, .3, 3.4), (x + .4, 1.1, 12.6), pipe), s.cyl('z', (x, .5), .55, 2.7, 3.4, 'rubber', sides=6, caps=(True, False)), s.cyl('z', (x, .5), .55, 12.6, 13.3, 'rubber', sides=6, caps=(False, True))
    for side, x in (('west', .45), ('east', 15.55)):
        with s.only(**{side: False}):
            with s.only(up=True, down=True): s.box((x - .35, 0, 7.65), (x + .35, 16, 8.35), pipe, skip=('up', 'down'))
            with s.only(up=False, down=True): s.box((x - .35, 0, 7.65), (x + .35, 15.4, 8.35), pipe, skip=('up', 'down'), on={'side': lambda p: weep(p, (1,), 2, (6, 14), strength=.5)})
            with s.only(up=True, down=False): s.box((x - .35, 1.1, 7.65), (x + .35, 16, 8.35), pipe, skip=('up', 'down'))
            with s.only(up=False, down=False): s.box((x - .35, 1.1, 7.65), (x + .35, 15.4, 8.35), pipe, skip=('up', 'down'))
    with s.only(up=False):
        s.box((0, 15.2, 7.6), (16, 15.9, 8.4), 'zinc', skip=('west', 'east'), on={'side': lambda p: p.lift(-p.box(-9, p.h - .6, 99, p.h, .1) * .12)})
        for side, x in (('west', 0), ('east', 15.7)):
            with s.only(**{side: False}): s.box((x, 15, 7.4), (x + .3, 16, 8.6), 'plastic:dark')
        for x, z in (line[1], line[3], line[5], line[7]): s.tube([(x, 15.2, 8), (x, 14.7, (z + 8) / 2), (x, 14.05, z)], .16, 'chrome', sides=3, ends=False)
        with s.only(east=True): s.tube([(13.6, 15.2, 8), (13.6, 14.7, 7.4), (13.6, 14.05, 6.9)], .16, 'chrome', sides=3, ends=False)
        with s.only(east=False): s.tube([(13.6, 15.2, 8), (13.6, 14.7, 7.4), (13.6, 14.05, 6.9)], .16, 'chrome', sides=3, ends=False), s.tube([(14.9, 15.2, 8), (15, 14.3, 7.7)], .16, 'chrome', sides=3)
    k.prop('ward_curtain', s)
    k.show('curtain two high', *[('ward_curtain[facing=north]', x, y, 0) for x in range(1) for y in range(2)])
    k.show('curtain 2x2', *[('ward_curtain[facing=north]', x, y, 0) for x in range(2) for y in range(2)])


@makes('vital_monitor')
def vital_monitor(k):
    k.states('vital_monitor', {f'state={x}': _monitor(x) for x in ('on', 'off', 'broken')})


def trace(p, x0, x1, y, high, kind: str, colour, strength: float = 1) -> None:
    """One curve over a monitor: a heart's spikes, a pulse's humps, breath, or nothing any more."""
    xs = np.arange(x0, x1 + .01, .5)
    t = (xs - x0) / 7.2 % 1
    v = {'heart': np.where(np.abs(t - .3) < .05, 1.0, np.where(np.abs(t - .37) < .04, -.35, .18 * np.exp(-((t - .62) / .08) ** 2))), 'pulse': np.exp(-((t - .3) / .13) ** 2) * .9 + .3 * np.exp(-((t - .56) / .1) ** 2),
         'breath': .5 + .5 * np.sin((xs - x0) * .38), 'flat': xs * 0}[kind]
    line = p.draw(lambda d, at: d.line([at(x, y - q * high) for x, q in zip(xs, v)], fill=255, width=3))
    p.lay(colour, line * strength)


def _monitor(state: str) -> Solid:
    """A bedside monitor on its trolley: the recorder below, leads coiled over a hook, a cuff in the tray."""
    s = Solid(f'vital_monitor_{state}', dirt=.9)
    on, broken = state == 'on', state == 'broken'
    castors(s, (3.6, 12.4), (5.4, 12), 1.4)
    s.box((2.6, 1.4, 4.4), (13.4, 2.1, 13), SHELL, {'up': partial(dust, much=.35)})
    for x in (3, 12.2): s.box((x, 2.1, 11.6), (x + .8, 5.4, 12.6), 'zinc', skip=('up', 'down'))
    s.box((2.6, 5.4, 4.4), (13.4, 6, 13), SHELL)

    def rec(p):                                                         # the paper it wrote till the end
        panel(p, p.w * .5, 1.2, p.w - 1.2, p.h - 1.2, '#565c5a', -.1)
        for i in range(3): lamp(p, 2.6 + i * 2.4, 2, '#6f8f66' if on and i == 0 else '#50564f', .6, True)
        for i in range(2): panel(p, 2 + i * 3.2, p.h - 3, 4.2 + i * 3.2, p.h - 1.4, '#6a706c', .08)
    s.box((3.8, 2.1, 5.4), (12.2, 4.6, 11.6), CASE, {'north': rec, 'side': lambda p: vent(p, 2, 1.4, p.w - 2, p.h - 1.2, 1.5)})
    s.quad([(7.6, 3.5, 5.35), (7.5, 1.9, 4.1), (5.1, 1.9, 4.1), (5.1, 3.5, 5.35)], 'paper', on=lambda p: (p.lay('#a56a5c', p.every(2, .4, 'y', 1) * .35), trace(p, 0, p.w, p.h * .5, 1.4, 'flat' if not on else 'heart', '#33312c', .8)), both=True, detail=2)
    s.quad([(7.5, 1.9, 4.1), (7.7, .3, 3.9), (5.2, .15, 3.8), (5.1, 1.9, 4.1)], 'paper', on=lambda p: p.lay('#a56a5c', p.every(2, .4, 'y', 1) * .35), both=True)

    def glass(p):
        w, h = p.w, p.h
        p.lift(p.box(0, 0, w, 1, .2) * .05)
        a, b, c, d = 2.2, 2.2, w * .74, h - 3.4
        screen(p, a, b, c, d, '#101a19' if on else '#1d2526')
        if on:
            for i, (kind, col, f) in enumerate((('flat', '#6fc07a', .22), ('flat', '#c9b45a', .48), ('breath', '#6fa9b8', .74))):
                trace(p, a + 1, c - 9, b + (d - b) * f + 1, 3, kind, col)
            for y, col, word in ((b + 1.6, '#6fc07a', '--'), (b + (d - b) * .38, '#c9b45a', '--'), (b + (d - b) * .66, '#6fa9b8', '12')):
                text(p, word, c - 1.6, y, 6.6, col, anchor='right', worn=0)
            p.lay('#b04a3c', p.box(a + 1, d - 2.4, a + 11, d - .8, .1) * .9)
        elif broken:
            cx, cy = w * .32, h * .4
            for q, n in ((.3, .5), (1.4, .34), (2.4, .3), (3.5, .32), (4.4, .3), (5.4, .42)): scratch(p, cx, cy, cx + math.cos(q) * w * n * .8, cy + math.sin(q) * h * n, '#93a3a1', .5, .7)
            p.lay('#0b1011', p.disc(cx, cy, 1.8, .8))
        for i in range(4):                                              # keys down the side, a knob below them
            panel(p, w * .8, 2.6 + i * 3.4, w - 2, 4.8 + i * 3.4, ('#7d857e', '#7d857e', '#9a854c', '#80493f')[i], .1)
        lamp(p, 3.6, h - 1.6, '#7fb86f' if on else '#4a504c', .7), p.lay(tone('dark'), p.box(6, h - 2, 14, h - 1.3, .1) * .5, .35)
    tilt = (('x', -7, (8, 6, 11)),) if not broken else (('x', -5, (8, 6, 11)), ('y', 13, (8, 0, 9)), ('z', -6, (13, 6, 9)))
    with s.turned(*tilt):
        s.box((3.4, 6.5, 6.4), (12.6, 13, 11), CASE, {'south': lambda p: (vent(p, 3, 2, p.w - 3, p.h * .45, 1.8), label(p, 3, p.h * .58, 9, p.h - 2, 'white', 'dark', 2), panel(p, p.w - 7, p.h * .6, p.w - 2.6, p.h - 2.4, '#3b4141', -.1))}, skip=('north',))
        s.box((2.7, 6.1, 5.5), (13.3, 13.3, 6.4), CASE, {'north': glass}, detail=2, lit=0)
        if on: s.quad([(12.2, 12.75, 5.44), (12.2, 7, 5.44), (5.5, 7, 5.44), (5.5, 12.75, 5.44)], 'plastic:#101a19', on=lambda p: _screen_on(p), lit=13, detail=2)
        s.tube([(5, 13, 8.6), (5.2, 14.2, 8.6), (10.8, 14.2, 8.6), (11, 13, 8.6)], .32, 'plastic:dark')
        s.cyl('z', (4.2, 7.5), .5, 4.8, 5.5, 'plastic:dark', sides=6, caps=(True, False))
    s.box((6.4, 6, 7.4), (9.6, 6.6, 10.6), 'plastic:dark', skip=('down',))
    # leads on their hook: three colours and a cuff
    s.box((13.3, 5.2, 7.4), (14, 5.8, 8), 'chrome')
    for i, c in enumerate(('#7f8a83', '#8b4a3d', '#4f6d62')):
        z = 7 + i * .7
        s.tube([(12.9, 8.4 + i * .3, 7 + i), (13.9, 7.6, z), (14.4 - i * .2, 5.2, z), (14.2, 2.6 + i * .4, z + .5), (13.7, 2.4 + i * .5, z + 1.3), (13.8, 5.7, z + .9)], .17, f'plastic:{c}', sides=3, ends=False)
    s.box((9.4, 6, 11.2), (12.9, 7.2, 12.8), 'cloth:#4c5a63', skip=('down',), loose=True)
    if broken:
        s.tube([(4, 7.4, 11), (2.6, 5.4, 12.2), (2.2, 2.4, 12.6), (3.2, .3, 13.4), (1.2, .2, 14.6)], .2, 'rubber', sides=3)
    return s


def _screen_on(p) -> None:
    """The lit glass itself: three curves, two of them flat, and their numbers."""
    w, h = p.w, p.h
    p.fill('#0d1817'), p.lift(np.clip(1 - np.hypot(p.x / w, p.y / h), 0, 1) * .05)
    for kind, col, f in (('flat', '#76c983', .24), ('flat', '#cdb95f', .5), ('breath', '#79b3c2', .82)): trace(p, 1, w - 9.4, h * f, 3.2, kind, col)
    for y, col, word in ((1.4, '#76c983', '--'), (h * .34, '#cdb95f', '--'), (h * .64, '#79b3c2', '12')): text(p, word, w - 1.2, y, 6.6, col, anchor='right', worn=0)
    p.lay('#b04a3c', p.box(1, h - 1.6, 12, h - .4, .1) * .9)


# --- Cabinets and counters -----------------------------------------------------------------------------------------


def drawer(s: Solid, x0: float, x1: float, y0: float, y1: float, z: float, out: float, material: str, on=None, inner: str = 'zinc', thick: float = .5, detail: float = 1) -> None:
    """A drawer in a cabinet whose front lies at z: a plate that stands proud of it, and behind it, where it is pulled {@code
    out}, the tray it belongs to."""
    f = z - out
    s.box((x0, y0, f - thick), (x1, y1, f), material, on={'north': on} if on else None, skip=() if out else ('south',), detail=detail)
    if out:
        a, b, lo, hi = x0 + .5, x1 - .5, y0 + .35, y1 - .5
        for u in (a, b - .3): s.box((u, lo, f), (u + .3, hi, z), inner, skip=('north', 'south', 'down'))
        s.quad([(a + .3, lo + .2, f), (a + .3, lo + .2, z), (b - .3, lo + .2, z), (b - .3, lo + .2, f)], inner, on=lambda p: p.lift(-.1))
        s.quad([(a, lo, z), (a, lo, f), (b, lo, f), (b, lo, z)], inner)


def grip(s: Solid, x0: float, x1: float, y: float, z: float, high: float = .5, deep: float = .55, material: str = 'chrome') -> None:
    """A bar to pull at, before a front that lies at z."""
    s.box((x0, y, z - deep), (x1, y + high, z), material, skip=('south',), on={'down': lambda p: p.lift(-.12)})


def files(s: Solid, x0: float, x1: float, y: float, z0: float, z1: float, h: float, n: int, seed: int = 0) -> None:
    """Folders hanging in a drawer: card with tabs, leaning, a gap where some were taken."""
    r = np.random.default_rng(seed + 11)
    for i in range(n):
        if r.random() < .16: continue
        z, lean, t = z0 + (z1 - z0) * (i + .5) / n, r.uniform(-.5, .9), int(r.random() * 3)
        def on(p, t=t, i=i):
            p.lift((i % 3 - 1) * .035)
            tab = p.box(p.w * (.08 + .3 * t), -1, p.w * (.32 + .3 * t), 2, .1)
            p.cut((p.y < 1.4) * (1 - tab)), p.lay(tone('cream'), tab * p.box(-1, .4, 999, 1.8) * .9, .65)
        s.quad([(x1, y + h, z + lean), (x1, y, z), (x0, y, z), (x0, y + h, z + lean)], 'card' if i % 4 else 'plastic:#8f9d92', on=on, both=True)


@makes('reception_counter')
def reception_counter(k):
    """A counter that goes on as long as it likes: laminate panels over a kicked-in foot, a mint band; on the clerk's side a
    shelf under it, a drawer to every other block, and what the clerks left. Its top is a full block high: things stand on it."""
    s = Solid('reception_counter', along='x', dirt=.9)
    top, mint = 'plastic:#a5a496', 'enamel:#7f9a8c'

    def worn(p):
        p.lift((p.cloud(18, 'worn', octaves=3) - .5) * .07), p.lift(-step(p.y, 5, 0) * .03)
        scratch(p, 5, 25, 14, 27, '#c4c2b4', .5, .4), scratch(p, 19, 7, 26, 5, '#c4c2b4', .5, .4), dust(p, much=.22)
    run(s, (0, 14.7, 0), (16, 16, 16), top, {'up': worn, 'north': lambda p: p.lay(tone('#5f5140'), p.box(-9, .5, 999, p.h, .2) * .85, .5), 'south': lambda p: p.lay(tone('#5f5140'), p.box(-9, .5, 999, p.h, .2) * .85, .5)})

    def front(p):
        for x in (0, 16): seam(p, x, 5, x, p.h, .8, .14)
        weep(p, (5, 21), p.h - 9, (3, 8), (2, 5), GRIME, .3), scratch(p, 3, 15, 11, 14.2, '#c0b394', .5, .4)
        p.lay(GRIME, step(p.y, p.h - 5, p.h) * .4 * (.4 + p.cloud(9, 'mop', octaves=3)), .6)
    run(s, (0, 1.9, 1.7), (16, 14.7, 2.5), 'laminate', {'north': front}, skip=('up',))
    run(s, (0, 11.6, 1.3), (16, 13.2, 1.7), mint, {'north': lambda p: (p.lift(-p.box(-9, p.h - .6, 999, p.h, .2) * .1), scratch(p, 13, 1, 19, 1.8, '#b4b0a0', .6, .6))}, skip=('south',))
    s.box((0, 0, 3.4), (16, 1.9, 4), 'plastic:#474a47', skip=('west', 'east', 'up', 'south', 'down'))
    with s.only(every=('x', 3, 1)):                                     # the foot of one panel has swollen and let go
        a, b, c, d = (.5, 7.4, 1.58), (8, 1.95, 1.58), (2.6, 4.5, -.5), (.5, 1.95, 1.58)      # torn from a to b, its corner stands out at c
        s.quad([a, b, d, d], 'laminate_dark', on=lambda p: (p.lift((p.cloud(2, 'chips', octaves=2) - .5) * .12), p.lay(GRIME, step(p.y, p.h * .5, p.h) * .45)))
        s.quad([a, c, b, b], 'laminate_dark', on=lambda p: p.lift(.05)), s.quad([a, b, c, c], 'laminate_dark', on=lambda p: p.lift(-.1))
    # the clerk's side
    dark = lambda p: p.lift(-.05)
    s.box((0, 1.9, 2.5), (16, 2.5, 14.4), 'laminate', {'up': partial(dust, much=.5)}, skip=('west', 'east', 'down'))
    s.box((0, 0, 13), (16, 1.9, 13.6), 'plastic:#474a47', skip=('west', 'east', 'up', 'down', 'north'))
    s.box((0, 7.6, 2.5), (16, 8.2, 13.6), 'laminate', {'up': partial(dust, much=.4)}, skip=('west', 'east'))
    gable = lambda x: s.box((x, 2.5, 2.5), (x + .8, 14.7, 14.4), 'laminate', skip=('up', 'down'))
    for side, x in (('west', 0), ('east', 15.2)):
        with s.only(**{side: False}): s.box((x, 0, 1.7 + .8), (x + .8, 14.7, 15.2), 'laminate', skip=('up', 'down'), on={'side': lambda p: (weep(p, (8, 20), p.h - 8, (3, 7), (2, 5), GRIME, .3), scratch(p, 6, 9, 16, 12, '#c0b394', .5, .4))})
    with s.only(west=True, every=('x', 2, 0)): gable(0)
    with s.only(every=('x', 2, 0)):
        s.box((1.4, 11.2, 4), (14.6, 14.5, 13.2), 'laminate', skip=('up', 'north'))
        drawer(s, 1.6, 14.4, 11.4, 14.3, 13.2, 0, 'laminate')
        with s.turned(('y', 180, (8, 0, 13.45))): drawer(s, 1.7, 14.3, 11.5, 14.2, 13.7, 0, 'laminate', on=lambda p: panel(p, p.w - 5, 1.4, p.w - 2.4, 3.4, 'silver', .1)), grip(s, 5.6, 10.4, 12.7, 13.2, .4)
        for i, (x, c) in enumerate(((2.2, '#5f7a70'), (3.9, '#8a5a44'), (5.6, '#5f7a70'), (8.7, '#4f6472'))):
            with s.turned(('z', (0, 0, 0, 14)[i], (x, 2.5, 0))): s.box((x, 2.5, 5), (x + 1.4, 7.1, 12), f'card' if i == 1 else f'plastic:{c}', {'south': lambda p: (patch(p, .6, 1.4, p.w - .6, 4, 'cream', 0, .6), p.lay('#22272a', p.disc(p.w / 2, p.h - 2, .8)))}, skip=('down',), loose=True)
    with s.only(every=('x', 2, 1)):
        pack(s, (5, 8.2, 9), (6, 3.4, 6), '#7f4a3e', 8, 3)
        s.box((9.2, 8.2, 6.4), (13.6, 8.9, 12.6), 'paper', {'side': lambda p: p.lift(-p.every(1, .4, 'y') * .1)}, skip=('down',), loose=True)
        with s.turned(('y', 12, (11, 0, 9))): s.box((9.4, 8.9, 6.6), (13.4, 9.3, 12.2), 'plastic:#4f6472', skip=('down',), loose=True)
    k.prop('reception_counter', s)
    k.show('counter row', *[('reception_counter[facing=north]', x, 0, 0) for x in range(5)])
    k.show('counter back', *[('reception_counter[facing=south]', x, 0, 0) for x in range(5)])


@makes('medical_file_cabinet')
def medical_file_cabinet(k):
    looks(k, 'medical_file_cabinet', {'': [_filing(0), _filing(1), _filing(2)]})


def _filing(n: int) -> Solid:
    """Three deep drawers of patients: one left open with its folders showing; one gone and one stuck askew, dented; or shut,
    with what would not go in piled on top."""
    s = Solid('medical_file_cabinet' + ('', '_b', '_c')[n], dirt=.9)
    coat = ('enamel:#87918a', 'enamel:#878c86', 'enamel:#929382')[n]

    def flank(p):
        frame(p, 3, 3, p.w - 3, p.h - 4, .7, .06), weep(p, (6, p.w - 7), p.h - 16, (6, 14), strength=.4)
        if n == 1: dent(p, p.w * .4, p.h * .55, 6, .1)
    def hollow(p):
        p.lift(-p.box(1.4, 1.4, p.w - 1.4, p.h - 1, .5) * .22)
    s.box((1.4, 0, 3.4), (14.6, .9, 14.6), 'plastic:dark', skip=('up', 'down'))
    s.box((1, .9, 2.4), (15, 15.4, 15), coat, {'west': flank, 'east': flank, 'north': hollow, 'south': lambda p: (seam(p, 4, 0, 4, p.h, .7, .1), seam(p, p.w - 4, 0, p.w - 4, p.h, .7, .1), label(p, 9, 4, 17, 10, 'cream', 'dark', 2)), 'up': lambda p: dust(p, *(((6, 6, 20, 20),) if n == 2 else ()), much=.45)})

    def face(i):
        def on(p):
            slot(p, p.w * .5 - 5, 1.6, p.w * .5 + 5, 5.6, not (n == 1 and i == 2), i)
            panel(p, 1.3, 1.1, p.w - 1.3, p.h - 1.1, None, .05)
            if i == 2: p.lay('#24292b', p.disc(p.w - 3, 3.2, .9)), p.lift(p.disc(p.w - 3, 3.2, 1.4) * .05)
            if n == 1 and i == 0: dent(p, p.w * .3, p.h * .6, 4.5, .13)
            weep(p, (p.w * .5 - 4, p.w * .5 + 5), 5.6, (2, 4), strength=.4)
            if n == 2 and i == 1: patch(p, 2.4, 3, 7, 7.4, '#a08a4a', .1), p.lay(tone('dark'), p.box(3.2, 4.4, 6.2, 5, .1) * .7, .3)
        return on
    for i in range(3):
        y0 = 1.3 + i * 4.7
        out = {0: (0, 6.2, 0), 1: (0, None, .0), 2: (0, 0, 0)}[n][i]
        if out is None:                                                 # its runners, and the dark
            s.quad([(14.4, y0 + 4.4, 2.35), (14.4, y0, 2.35), (1.6, y0, 2.35), (1.6, y0 + 4.4, 2.35)], 'plastic:#1c2122', on=lambda p: p.lift(-p.box(1, 1, p.w - 1, p.h - 1, 2) * .03))
            for x in (1.7, 13.5): s.box((x, y0 + 1, 1.4), (x + .8, y0 + 1.6, 2.4), 'zinc')
            continue
        with s.turned(*([('z', -3.5, (14, y0, 2.4)), ('y', 7, (1.5, 0, 2.4))] if n == 1 and i == 2 else [])):
            drawer(s, 1.5, 14.5, y0, y0 + 4.4, 2.4, out, coat, face(i))
            s.box((5.6, y0 + 1, 1.35 - out), (10.4, y0 + 1.5, 1.9 - out), 'chrome', skip=('south',))      # a lip to pull at
        if out: files(s, 2.4, 13.6, y0 + .7, 2.4 - out + .6, 2.6, 3.3, 9)
    if n == 1:                                                          # it lies before the cabinet's top: its papers
        s.quad([(3, 15.48, 5), (2.4, 15.48, 10.6), (7.4, 15.5, 11), (8.2, 15.48, 5.6)], 'paper', on=_print), s.quad([(7.6, 15.56, 7), (6.4, 15.56, 12.4), (11, 15.58, 13.2), (12.4, 15.56, 8)], 'paper', on=_print)
        s.quad([(5, 1.2, .4), (4.6, .1, -.6), (9, .08, -1), (8.8, 1.8, .6)], 'paper', on=_print, both=True)
    if n == 2:
        for i, (y, h, a, c) in enumerate(((15.4, .9, 6, 'card'), (16.3, .7, -8, 'plastic:#5f7a70'), (17, 1.1, 14, 'card'))):
            with s.turned(('y', a, (0, 0, 0)), move=(7.6 + i * .3, y, 8.4)): s.box((-3.6, 0, -4.4), (3.6, h, 4.4), c, {'side': lambda p: p.lay(tone('cream'), p.box(-1, .5, p.w + 1, p.h - .4, .2) * p.every(1, .6, 'y') * .7, .65)}, skip=('down',), loose=True)
    return s


def _print(p) -> None:
    """A form: a heading, boxes, lines."""
    p.lay(tone('dark'), p.box(1, 1, p.w * .55, 1.7, .1) * .65, .35)
    for i, y in enumerate(np.arange(3, p.h - 1, 1.5)): p.lay(tone('dark'), p.box(1, y, p.w * (.9 - .13 * (i * 7 % 4)), y + .5, .1) * .42, .35)


def leaf(s: Solid, x0: float, x1: float, y0: float, y1: float, z: float, coat: str, glass=None, broken: bool = False, thick: float = .8, bar: float = .9, seed: int = 1, tooth: float = .5, **kw) -> None:
    """A glazed door: four bars and a pane one sees through (or its teeth)."""
    for x in (x0, x1 - bar): s.box((x, y0, z), (x + bar, y1, z + thick), coat)
    for y in (y0, y1 - bar): s.box((x0 + bar, y, z), (x1 - bar, y + bar, z + thick), coat, skip=('west', 'east'))
    q = [(x1 - bar, y1 - bar, z + thick * .5), (x1 - bar, y0 + bar, z + thick * .5), (x0 + bar, y0 + bar, z + thick * .5), (x0 + bar, y1 - bar, z + thick * .5)]
    shards(s, q, seed, 7, tooth) if broken else s.quad(q, 'glass', on=clear(seed, **{'dirt': .3, **kw}), both=True, detail=2)


@makes('medicine_cabinet')
def medicine_cabinet(k):
    looks(k, 'medicine_cabinet', {'': [_medicine(0), _medicine(1)]})


REMEDIES = ('#7a4d28', '#6d5530', '#5f7a72', '#7a4d28', '#8f8b6e', '#4d6270')


def _medicine(n: int) -> Solid:
    """A steel cabinet: glass doors above, two boards of bottles behind them, louvred doors below, a red band that says keep
    out. In the second somebody was in a hurry."""
    s = Solid('medicine_cabinet' + ('_b' if n else ''), dirt=.85)
    coat, liner = 'enamel:#7f8c7f', 'enamel:#99a294'
    flank = lambda p: (weep(p, (6, p.w - 5), p.h - 14, (6, 12), strength=.4), seam(p, 0, p.h - 12.6, p.w, p.h - 12.6, .7, .1))
    for x in (1.4, 12.8):
        for z in (3, 13): s.box((x, 0, z), (x + 1.8, 1, z + 1.6), 'plastic:dark', skip=('up', 'down'))
    s.box((1, 1, 2.4), (1.7, 15.2, 15), {'east': liner, 'all': coat}, {'west': flank}), s.box((14.3, 1, 2.4), (15, 15.2, 15), {'west': liner, 'all': coat}, {'east': flank})
    s.box((1.7, 1, 14.3), (14.3, 15.2, 15), {'north': liner, 'all': coat}, {'south': lambda p: (frame(p, 3, 3, p.w - 3, p.h - 3, .7, .07), label(p, 5, 5, 12, 10, 'cream', 'dark', 2)), 'north': lambda p: p.lift(-.05)})
    s.box((.8, 15.2, 2), (15.2, 16, 15.2), coat, {'up': partial(dust, much=.5), 'north': lambda p: weep(p, (7, 22), .5, (1, 1.6), strength=.4)})
    s.box((1.7, 1, 2.6), (14.3, 7.2, 14.3), {'up': liner, 'all': coat}, {'north': lambda p: p.lift(-.2), 'up': lambda p: dust(p, (3, 5, 9, 11), much=.4)}, skip=('west', 'east', 'south', 'down'))
    s.box((1.7, 11, 4), (14.3, 11.4, 14.3), 'glass', on={'up': clear(3, .6, False), 'down': clear(4, .5, False), 'north': lambda p: p.fill('#9fb3ad')}, hollow=True, skip=('west', 'east', 'south'))
    # steel doors below: louvres, a band, one with its lock forced
    for i, (a, b) in enumerate(((8.05, 14.9), (1.1, 7.95))):
        bent = n == 1 and i == 1
        def door(p, i=i, bent=bent):
            vent(p, 3, p.h - 6, p.w - 3, p.h - 2, 1.6), panel(p, 1, 1, p.w - 1, p.h - 1, None, .05)
            if bent: dent(p, p.w - 3, p.h * .42, 3.6, .14), scratch(p, p.w - 5, p.h * .3, p.w - 1, p.h * .36), scratch(p, p.w - 4, p.h * .5, p.w - 1, p.h * .42)
        with s.turned(*([('y', 27, (1.1, 0, 2.2))] if bent else [])):
            s.box((a, 1.3, 1.8), (b, 6.8, 2.5), coat, {'north': door})
            h = 8.5 if i == 0 else 7
            s.box((h, 4.2, 1.2), (h + .5, 5.8, 1.8), 'chrome', skip=('south',))
    # the glazed ones
    with s.turned(*([('y', -9, (14.9, 0, 2.2))] if n == 0 else [('y', -4, (14.9, 0, 2.2))])): leaf(s, 8.05, 14.9, 7.1, 14.9, 1.8, coat, seed=2), s.box((8.4, 9.8, 1.2), (8.8, 12, 1.8), 'chrome', skip=('south',))
    with s.turned(*([] if n == 0 else [('y', 58, (1.1, 0, 2.2))])): leaf(s, 1.1, 7.95, 7.1, 14.9, 1.8, coat, seed=5, broken=n == 1), s.box((7.2, 9.8, 1.2), (7.6, 12, 1.8), 'chrome', skip=('south',))
    s.box((1.05, 15.25, 1.6), (14.95, 15.95, 2), 'enamel:#83433a', skip=('south',), on={'north': lambda p: scratch(p, 8, .3, 13, .9, '#a7a596', .6, .6)})
    if n == 0:
        for x, y, c, r, h, f in ((3.2, 7.2, AMBER, 1, 3.2, .7), (5.3, 7.2, '#7a4d28', .85, 2.6, .4), (12.6, 7.2, '#5f7a72', 1.1, 2.7, .5), (3.4, 11.4, '#8f8b6e', .8, 2.6, .8), (9.6, 11.4, AMBER, 1, 2.9, .3)): flask(s, (x, y, 6), c, r, h, f)
        row(s, 6.4, 11.4, 7.2, 6.4, 3, jars(4, REMEDIES, 3, .1), detail=2), row(s, 2, 14, 7.2, 9.6, 3.4, jars(9, REMEDIES, 5, .15), detail=2), row(s, 2, 14, 11.4, 9.4, 3, jars(9, REMEDIES, 8, .3), detail=2)
        pack(s, (6.4, 11.4, 6.4), (2.6, 1.4, 2.4), '#5f7f86', 9), pack(s, (6.5, 12.8, 6.6), (2.4, 1.1, 2.2), '#8f5a44', -4, 1), pack(s, (12.4, 11.4, 6.6), (2.2, 2.5, 2), '#6f8f7a', 5, 2)
    else:
        flask(s, (3, 7.2, 5.6), AMBER, .9, 2.8, .5, lying=25), flask(s, (9.8, 7.2, 7), '#5f7a72', 1, 2.8, .3), flask(s, (6.2, 11.4, 7), '#7a4d28', .85, 2.6, .5, lying=-60)
        row(s, 7.6, 14, 7.2, 10.4, 3.2, jars(5, REMEDIES, 9, .45), detail=2), row(s, 2, 14, 11.4, 10.2, 2.8, jars(9, REMEDIES, 12, .65), detail=2)
        pack(s, (12.4, 7.2, 5.8), (2.6, 1.3, 2.2), '#8f5a44', 24, 1), pack(s, (11.6, 11.4, 7), (2.4, 1.2, 2.4), '#5f7f86', -18)
        s.quad([(6.4, .05, .6), (5.6, .05, -.6), (7.8, .05, -.9), (7.8, .05, -.9)], 'plastic:#8fa6a4'), s.quad([(9, .06, .9), (8.6, .06, .1), (10.4, .06, -.2), (10.4, .06, -.2)], 'plastic:#8fa6a4')
        flask(s, (10.8, 0, .7), AMBER, .8, 2.4, .1, lying=15)
    return s


@makes('pharmacy_glass_cabinet')
def pharmacy_glass_cabinet(k):
    looks(k, 'pharmacy_glass_cabinet', {'condition=stocked': [_dispensary('stocked', 0), _dispensary('stocked', 1)], 'condition=empty': [_dispensary('empty', 0), _dispensary('empty', 1)], 'condition=collapsed': _dispensary_down()})


BOXES = ('#5f7f86', '#8f5a44', '#6f8f7a', '#a08a4a', '#7a6a80', '#4f6472')


def _dispensary_foot(s: Solid, coat: str, liner: str, pulled: tuple | None, gone: tuple = ()) -> None:
    """The lower part: a plinth and two rows of small drawers with their labels, as in an old chemist's."""
    s.box((.8, 0, 3.2), (15.2, 1.2, 15), 'plastic:dark', skip=('up', 'down'))
    s.box((.3, 1.2, 2.8), (15.7, 6, 15.6), {'up': liner, 'all': coat}, {'north': lambda p: p.lift(-.2), 'up': partial(dust, much=.35), 'south': lambda p: (frame(p, 3, 2, p.w - 3, p.h - 2, .7, .07)), 'side': lambda p: weep(p, (5, p.w - 6), p.h - 7, (3, 6), strength=.4)}, skip=('down',))
    for j in range(2):
        for i in range(4):
            if (i, j) in gone:
                s.quad([(.7 + i * 3.7 + 3.4, 1.5 + j * 2.25 + 1.95, 2.75), (.7 + i * 3.7 + 3.4, 1.5 + j * 2.25, 2.75), (.7 + i * 3.7, 1.5 + j * 2.25, 2.75), (.7 + i * 3.7, 1.5 + j * 2.25 + 1.95, 2.75)], 'plastic:#1c2122')
                continue
            x, y, out = .7 + i * 3.7, 1.5 + j * 2.25, 3.4 if (i, j) == pulled else 0
            drawer(s, x, x + 3.4, y, y + 1.95, 2.8, out, 'laminate', lambda p, i=i, j=j: slot(p, 1.4, .8, p.w - 1.4, 3, (i * 3 + j) % 5 != 2, i * 4 + j), thick=.45)
            s.box((x + 1.3, y + .3, 2.05 - out), (x + 2.1, y + .65, 2.35 - out), 'brass', skip=('south',))


def _dispensary(state: str, n: int) -> Solid:
    """A chemist's glass case on its drawers: sliding panes, two glass boards, cartons and bottles in their rows; or the dust
    round where they stood."""
    s = Solid(f'pharmacy_glass_cabinet_{state}' + ('_b' if n else ''), dirt=.85)
    full, coat, liner = state == 'stocked', 'enamel:#aeac9c', 'enamel:#b0b1a3'
    _dispensary_foot(s, coat, liner, (2, 1) if n == 0 else None, () if full else ((1, 0), (3, 1)) if n else ((0, 1),))
    for x in (.3, 15): s.box((x, 6, 2.8), (x + .7, 15, 3.6), 'zinc', skip=('up', 'down')), s.box((x, 6, 14.8), (x + .7, 15, 15.6), 'zinc', skip=('up', 'down'))
    s.box((1, 6, 15.1), (15, 15, 15.6), {'north': liner, 'all': coat}, {'north': lambda p: (p.lift(-.04), weep(p, (9, 23), 0, (6, 14), (2, 5), GRIME, .3)), 'south': lambda p: (frame(p, 3, 3, p.w - 3, p.h - 3, .7, .07), label(p, 5, 5, 13, 10.4, 'cream', 'dark', 2))}, skip=('up', 'down'))
    s.box((.1, 15, 2.4), (15.9, 16, 15.8), coat, {'up': partial(dust, much=.5), 'north': lambda p: (p.lay(tone('#6f8f7a'), p.box(-1, .5, p.w + 1, p.h - .4, .1) * .85, .5), scratch(p, 18, .6, 25, 1.4, '#b7b5a6', .6, .6))})
    s.box((1, 14.3, 2.9), (15, 15, 3.9), 'zinc', skip=('up', 'west', 'east')), s.box((1, 6, 2.9), (15, 6.5, 3.9), 'zinc', skip=('down', 'west', 'east'))
    for x, side in ((.55, 'west'), (15.45, 'east')):
        q = [(x, 15, 3.6), (x, 6, 3.6), (x, 6, 14.8), (x, 15, 14.8)]
        s.quad(q if side == 'west' else q[::-1], 'glass', on=clear(7 + n, .3), both=True, detail=2)
    for y in (9, 12): s.box((.9, y, 4.4), (15.1, y + .3, 15.1), 'glass', on={'up': clear(int(y), .5, False), 'down': clear(int(y) + 1, .4, False), 'north': lambda p: p.fill('#9fb3ad')}, hollow=True, skip=('west', 'east', 'south'))
    # two panes that slide past each other; one is pushed back
    smashed = not full and n == 1
    for i, (a, b, z) in enumerate(((7.6, 15, 3.1), (1, 8.4, 3.55) if n or full else (5.4, 12.8, 3.55))):
        q = [(b, 14.3, z), (b, 6.5, z), (a, 6.5, z), (a, 14.3, z)]
        if smashed and i == 1: shards(s, q, 3, 8, .5)
        else: s.quad(q, 'glass', on=clear(1 + i * 3 + n, .28), both=True, detail=2)
        x = b - .5 if i == 0 else a
        s.box((a, 6.5, z - .17), (a + .3, 14.3, z + .24), 'zinc', skip=('up', 'down')), s.box((b - .3, 6.5, z - .17), (b, 14.3, z + .24), 'zinc', skip=('up', 'down'))
        s.box((b - 1.4 if i == 0 else a + .8, 9.6, z - .34), (b - .8 if i == 0 else a + 1.4, 11, z - .06), 'plastic:dark', skip=('south',))
    r = np.random.default_rng(3 + n)
    if full:
        for j, y in enumerate((6.02, 9.3, 12.3)):
            x, k_ = 1.4, 0
            while x < 13.4:                                             # cartons in front, two deep where there are more
                w, h, d = r.uniform(1.5, 3), r.uniform(1.3, 2.4), r.uniform(1.8, 3)
                if x + w > 14.7: break
                kind = (j * 5 + k_ + n * 3) % 7
                if kind == 3: flask(s, (x + 1, y, 6.4), REMEDIES[(j + k_) % 6], .9, 2.5, .65, sides=5); w = 2
                elif kind != 5: pack(s, (x + w / 2, y, 6.4), (w, h, d), BOXES[(j * 2 + k_ + n) % 6], r.normal(0, 3), (k_ + j) % 3)
                x, k_ = x + w + .25 + .3 * r.random(), k_ + 1
            row(s, 1.4, 14.6, y, 10.2, 2.5, jars(10, (*REMEDIES, *BOXES[:2]), 20 + j + n * 5, .1), detail=2)
    else:
        for x, z, a, y in (((4, 7, 30, 6.02), (10.6, 9, -70, 9.3)) if n == 0 else ((6, 8.6, 80, 6.02), (12, 6.6, -20, 9.3))): flask(s, (x, y, z), REMEDIES[int(x) % 6], .85, 2.5, .2, lying=a)
        pack(s, (11.6, 6.02, 9), (2.6, 1.3, 2.2), BOXES[n], 24, n), pack(s, (4.4, 12.3, 8), (2, 2.4, 1.6), BOXES[2 + n], -14, 1)
        row(s, 1.6, 14.4, 12.3, 11, 2.4, jars(10, REMEDIES, 31 + n, .82), detail=2)
        if n: s.quad([(5, .05, 1.6), (3.8, .05, .2), (6.2, .05, -.1), (6.2, .05, -.1)], 'plastic:#8fa6a4'), s.quad([(8.6, .06, 1.8), (8.4, .06, .6), (10, .06, .8), (10, .06, .8)], 'plastic:#8fa6a4')
    if n == 0: s.quad([(12.6, 13.4, 3.02), (12.6, 11.4, 3.02), (10.2, 11.4, 3.02), (10.2, 13.4, 3.02)], 'paper', on=lambda p: (p.lay(tone('#6f8f7a'), p.box(-1, -1, p.w + 1, 1.4, .1), .5), [p.lay(tone('dark'), p.box(.8, y, p.w - .8, y + .5, .1) * .5, .35) for y in (2.1, 3)]))
    return s


def _dispensary_down() -> Solid:
    """Its case has come down: the drawers stand, the lid lies aslant over them on what was in it, teeth of glass along the frame."""
    s = Solid('pharmacy_glass_cabinet_collapsed', dirt=1)
    coat, liner = 'enamel:#aeac9c', 'enamel:#a2a396'
    _dispensary_foot(s, coat, liner, (1, 0), ((3, 1), (2, 0)))
    with s.turned(('z', -12, (15.4, 6, 9)), ('y', -6, (15, 0, 9)), move=(0, .1, .2)):
        s.box((.4, 6.2, 2.4), (15.4, 7, 15.4), coat, {'up': lambda p: (dust(p, much=.6), dent(p, 12, 13, 6, .1)), 'north': lambda p: p.lay(tone('#6f8f7a'), p.box(-1, .4, p.w + 1, p.h - .4, .1) * .8, .5)})
    for x, h, lean in ((.5, 2.4, 0), (15, .9, 0)): s.box((x, 6, 2.9), (x + .6, 6 + h, 3.5), 'zinc', skip=('down',))
    shards(s, [(14.4, 6.8, 3.2), (14.4, 6, 3.2), (1.2, 6, 3.2), (1.2, 9, 3.2)], 5, 9, .5, .2)
    pack(s, (8, 6, 8), (3, 1.6, 2.4), BOXES[2], 20, 1), pack(s, (3.6, 6, 9), (2.4, 2, 3), BOXES[3], -12), pack(s, (2.6, 6, 12.6), (2, 2.6, 2), BOXES[0], 8, 2)
    flask(s, (4.4, 6, 4.4), AMBER, .85, 2.6, .3, lying=20), flask(s, (6.4, 0, 1.2), '#5f7a72', .8, 2.4, .1, lying=-35), pack(s, (11.6, 0, 1.2), (2.6, 1.2, 1.8), BOXES[0], 28), pack(s, (3, 0, .9), (1.6, 2, 1.4), BOXES[1], -15, 1)
    for i, q in enumerate((((8.4, 1.8), (7.8, .2), (10, .5)), ((13.4, 2), (13, 1), (14.8, .8)), ((5.6, 1.9), (4.6, 1.6), (5.4, .2)), ((1.4, 2.4), (.8, 1.2), (2.2, 1.4)))):
        s.quad([(x, .04 + i * .02, z) for x, z in (*q, q[2])], 'plastic:#8fa6a4')
    return s


def cavity(s: Solid, x0, x1, y0, y1, z0, z1, material, on=None, but=(), lit: int = 0) -> None:
    """The inside of a box that is open to the north. {@code on}: 'back', 'floor', 'west', 'east', 'top'."""
    on = {'floor': partial(dust, much=.3), 'top': lambda p: p.lift(-.08), **(on or {})}
    for side, q in (('back', [(x1, y1, z1), (x1, y0, z1), (x0, y0, z1), (x0, y1, z1)]), ('west', [(x0, y1, z1), (x0, y0, z1), (x0, y0, z0), (x0, y1, z0)]), ('east', [(x1, y1, z0), (x1, y0, z0), (x1, y0, z1), (x1, y1, z1)]),
                    ('floor', [(x0, y0, z0), (x0, y0, z1), (x1, y0, z1), (x1, y0, z0)]), ('top', [(x0, y1, z1), (x0, y1, z0), (x1, y1, z0), (x1, y1, z1)])):
        if side not in but: s.quad(q, material, on=on.get(side), lit=lit)


def dial(p, x: float, y: float, r: float, turn: float = -50, dead: bool = False) -> None:
    """A round instrument: a dark rim, a face gone yellow, ticks, a needle."""
    p.lay('#2c3132', p.disc(x, y, r + .5)), p.lay('#b9b39c' if not dead else '#8a8878', p.disc(x, y, r - .4))
    for a in range(-120, 121, 40): p.lay('#33302a', p.disc(x + math.sin(math.radians(a)) * (r - 1.1), y - math.cos(math.radians(a)) * (r - 1.1), .34, .3) * .8)
    a = math.radians(turn)
    p.lay('#7d2f28', p.draw(lambda d, at: d.line([at(x, y), at(x + math.sin(a) * (r - .9), y - math.cos(a) * (r - .9))], fill=255, width=3)))
    p.lift(p.disc(x - r * .35, y - r * .35, r * .3) * .1)


def readout(word: str, colour: str = '#8fc48a', on: bool = True):
    """A little window with figures in it."""
    def fn(p):
        p.fill('#101716' if on else '#1b2221'), p.lift(np.clip(1 - np.hypot(p.x / p.w, p.y / p.h), 0, 1) * .06)
        if on: text(p, word, p.w - .8, .6, p.h - 1.2, colour, anchor='right', worn=0)
    return fn


# --- Machines that wheel, hum and boil -----------------------------------------------------------------------------


@makes('medical_refrigerator')
def medical_refrigerator(k):
    looks(k, 'medical_refrigerator', {'': [_fridge(0), _fridge(1)]})


def _fridge(n: int) -> Solid:
    """A refrigerator for vaccines, warm for years: a glazed door on its vials; or a blind one ajar, its list still held by magnets."""
    s = Solid('medical_refrigerator' + ('_b' if n else ''), dirt=.85)
    coat, liner = 'enamel:#b1b0a3', 'plastic:#a5aba4'
    for x in (1.6, 12.8):
        for z in (3, 13.4): s.box((x, 0, z), (x + 1.6, .8, z + 1.6), 'rubber', skip=('up', 'down'))
    rusty = lambda p: (weep(p, (4, p.w - 5), p.h - 6, (3, 6), strength=.6), p.lay(RUST, step(p.y + (p.cloud(5, 'foot', octaves=3) - .5) * 6, p.h - 2.5, p.h) * .7))
    s.box((1.2, .8, 2.4), (14.8, 3.3, 15), coat, {'north': lambda p: (vent(p, 2.4, 1, p.w - 8, p.h - .8, 1.3), label(p, p.w - 6.5, 1.2, p.w - 2, 3.6, 'cream', 'dark', 1), rusty(p)), 'side': rusty}, skip=('down',))
    s.box((1.2, 13.4, 2.4), (14.8, 15.6, 15), coat, {'up': partial(dust, much=.5), 'side': lambda p: None}, skip=('down', 'north'))
    for x, side in ((1.2, 'west'), (14, 'east')): s.box((x, 3.4, 2.4), (x + .8, 13.4, 15), coat, only=(side, 'north'), on={side: lambda p: weep(p, (8,), 0, (4, 9), strength=.3)})
    s.box((1.2, 3.4, 14.2), (14.8, 13.4, 15), coat, only=('south',), on={'south': lambda p: p.lift(-p.box(3, 1, p.w - 3, p.h, .4) * .2)})
    cavity(s, 2, 14, 3.4, 13.4, 2.4, 14.2, liner, {'back': lambda p: (p.lay('#c3cbc7', step(p.cloud(9, 'rime', octaves=3) + (.5 - p.y / p.h) * .5, .55, .75) * .6), weep(p, (6, 17), 8, (4, 9), (1, 3), GRIME, .4))})

    def head(p):                                                        # its control box
        panel(p, 2, .9, 11, p.h - 1, '#3d4443', -.1), seam(p, 0, p.h - .4, p.w, p.h - .4, .6, .1)
        lamp(p, 14, p.h * .5, '#6f8f66', .6, False), panel(p, 17, 1.2, 20, p.h - 1.2, '#7d857e', .1), label(p, 21.4, .9, p.w - 1.2, p.h - .9, '#a08a4a', 'dark', 1)
    s.box((1, 13.4, 1.2), (15, 15.8, 2.4), coat, {'north': head}, skip=('south',))
    s.quad([(13.8, 15.2, 1.12), (13.8, 14, 1.12), (9.8, 14, 1.12), (9.8, 15.2, 1.12)], 'plastic:dark', on=readout('19', on=False), detail=2)
    for y in (6.6, 9.9): s.quad([(2, y, 3.2), (2, y, 14.1), (14, y, 14.1), (14, y, 3.2)], 'chrome', on=mesh(2, .7, .7), both=True), s.box((2, y - .15, 3), (14, y + .15, 3.3), 'chrome', skip=('west', 'east', 'south'))
    # the coil at its back
    s.box((2.2, 1.2, 15), (13.8, 3.2, 15.9), 'plastic:dark', skip=('north',)), s.cyl('x', (2.2, 15.2), .9, 5, 10, 'iron', sides=6)
    s.quad([(2.4, 13, 15.6), (2.4, 3.6, 15.6), (13.6, 3.6, 15.6), (13.6, 13, 15.6)], 'iron', on=lambda p: p.cut(1 - np.clip(p.every(2.4, .9, 'y', .8) + p.every(5.4, .6, 'x', 1) + p.box(0, 0, 1, p.h, .1) + p.box(p.w - 1, 0, p.w, p.h, .1), 0, 1)))
    vials = ('#8f9d92', '#7a4d28', '#9a9a86', '#5f7a86', '#8f5a44')
    if n == 0:
        for y, z, g, i in ((3.4, 5, .12, 1), (3.4, 8, .1, 2), (6.65, 4.8, .25, 3), (9.95, 7, .45, 4)): row(s, 2.4, 13.6, y, z, 2.2, tubes(12, vials, i, g), detail=2)
        pack(s, (4.2, 6.65, 8.4), (3, 2, 3), '#5f7f86', 4), pack(s, (7.8, 6.65, 8.8), (2.8, 1.5, 3), '#8f5a44', -6, 1), flask(s, (4, 9.95, 5), AMBER, .9, 2.6, .5), flask(s, (11.4, 9.95, 5.6), '#5f7a72', .9, 2.6, .3, lying=30)
        with s.turned(('y', -3, (14.8, 0, 2.2))):
            leaf(s, 1.2, 14.8, 3.6, 13.2, 1.3, coat, seed=11, dirt=.42, bar=1.3)
            for x in (2.5, 13.1): s.box((x, 4.9, 2.1), (x + .4, 11.9, 2.35), 'rubber', skip=('up', 'down'))
            s.box((2, 5.4, .5), (2.7, 11.4, 1), 'chrome'), s.box((2.05, 5.8, 1), (2.65, 6.6, 1.3), 'chrome', skip=('north', 'south')), s.box((2.05, 10.2, 1), (2.65, 11, 1.3), 'chrome', skip=('north', 'south'))
    else:
        row(s, 2.6, 13.4, 3.4, 7, 2.2, tubes(12, vials, 7, .6), detail=2), flask(s, (6.4, 3.4, 4.6), AMBER, .9, 2.6, .2, lying=-50), pack(s, (9.6, 6.65, 7), (3, 1.4, 2.6), '#6f8f7a', 28, 2)
        with s.turned(('y', 24, (1.2, 0, 2.3))):
            def door(p):
                panel(p, 1.2, 1.2, p.w - 1.2, p.h - 1.2, None, .05), label(p, 4, 2.4, 11, 6.4, '#a08a4a', 'dark', 2), scratch(p, 6, 15, 13, 14), dent(p, p.w * .7, p.h * .68, 4, .09)
                weep(p, (p.w - 3,), 6, (5, 9), strength=.4)
            s.box((1.2, 3.6, 1.3), (14.8, 13.2, 2.2), coat, {'north': door, 'south': lambda p: (panel(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, '#a5aba4', -.08), p.lay('#262b2c', np.maximum(p.box(.5, .5, p.w - .5, p.h - .5, .1) - p.box(1.3, 1.3, p.w - 1.3, p.h - 1.3, .1), 0) * .7))})
            s.box((13.3, 5.4, .5), (14, 11.4, 1), 'chrome'), s.box((13.35, 5.8, 1), (13.95, 6.6, 1.3), 'chrome', skip=('north', 'south')), s.box((13.35, 10.2, 1), (13.95, 11, 1.3), 'chrome', skip=('north', 'south'))
            s.quad([(7.6, 11.9, 1.18), (7.4, 7.2, .8), (3.6, 7.4, .9), (3.8, 12.1, 1.18)], 'paper', on=lambda p: (_print(p), p.lay('#7a3d34', p.disc(p.w / 2, 1.2, 1))), both=True)
    return s


@makes('crash_cart')
def crash_cart(k):
    looks(k, 'crash_cart', {'': [_cart(0), _cart(1)]})


def _cart(n: int) -> Solid:
    """The red cart everyone ran for: five drawers from shallow to deep, a rimmed steel top, a defibrillator on it, oxygen and a
    board at its back. In the second they ran, and nobody put anything back."""
    s = Solid('crash_cart' + ('_b' if n else ''), dirt=.9)
    red, steel = 'enamel:#7f4940', 'stainless'
    castors(s, (2.6, 13.4), (3.8, 13.2), 2.4)
    s.box((1.3, 2.2, 2.4), (14.7, 3.1, 14.6), 'plastic:dark', on={'side': lambda p: scratch(p, 4, 1, 12, .8)}, skip=('down',))
    s.box((1.8, 3.1, 3.2), (14.2, 11.6, 14), red, {'north': lambda p: p.lift(-.22), 'side': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .7, .06), scratch(p, 5, 11, 14, 12.4, '#b1a99a', .6), weep(p, (5, p.w - 5), 12, (3, 5), strength=.5))}, skip=('up', 'down'))
    s.box((1.2, 11.6, 2.6), (14.8, 12.2, 14.6), steel, {'up': lambda p: (dust(p, (4, 4, 17, 18), much=.35), stain(p, 20, 17, 3, BLOOD, .35))})
    for lo, hi in (((1.2, 12.2, 2.6), (1.6, 12.9, 14.6)), ((14.4, 12.2, 2.6), (14.8, 12.9, 14.6)), ((1.6, 12.2, 14.2), (14.4, 12.9, 14.6))): s.box(lo, hi, steel, skip=('down',))
    y, tags = 11.3, ('#5f7f86', '#a08a4a', '#8d9a94', '#5f7a55', '#8d9a94')
    for i, h in enumerate((1.15, 1.15, 1.5, 1.75, 2.2)):
        y0, out = y - h, ((0, 0, 0, 0, 0), (2.2, 0, 5.4, .8, 0))[n][i]
        def face(p, i=i):
            panel(p, .8, .6, p.w - .8, p.h - .5, None, .05), p.lay(tone(tags[i]), p.box(p.w - 5.4, .7, p.w - 1.6, min(p.h - .5, 2.2), .1) * .9, .55)
            if i == 3: scratch(p, 3, p.h * .8, 9, p.h * .7, '#b1a99a')
        drawer(s, 2, 14, y0, y - .12, 3.2, out, red, face)
        s.box((3.4, y - .75, 2.15 - out), (10.6, y - .4, 2.7 - out), 'chrome', skip=('south',), on={'down': lambda p: p.lift(-.1)})
        if out > 2: row(s, 2.8, 13.2, y0 + .56, 3.2 - out + 1.4, min(1.8, h + .3), jars(8, REMEDIES, 3 + i, .4), detail=2)
        y -= h + .12
    if n == 0:                                                          # a paper seal, long torn
        s.quad([(9.4, 11.1, 2.62), (9.2, 7.2, 2.5), (8.6, 7.2, 2.5), (8.8, 11.1, 2.62)], 'plastic:#a08a4a', both=True)
        # the defibrillator
        with s.turned(('y', 7, (8, 0, 8)), move=(-1, 0, 0)):
            def front(p):
                screen(p, 1.2, 1.4, p.w * .5, p.h - 2.6, '#1b2423'), p.lift(p.box(p.w * .56, 1, p.w - .8, p.h - 1, .3) * .04)
                for i, c in enumerate(('#5f7a55', '#a08a4a', '#87453c')): panel(p, p.w * .6 + i * 1.7, 1.6, p.w * .6 + 1.2 + i * 1.7, 3, c, .12)
                dial(p, p.w * .74, p.h - 2.8, 1.5, 60)
            s.box((4, 12.2, 5.6), (11.4, 15.6, 11.4), CASE, {'north': front, 'up': partial(dust, much=.3), 'side': lambda p: vent(p, 2, 2, p.w - 2, p.h - 2, 1.4)}, skip=('down',), detail=1.5)
            for x in (4.3, 8.1):
                s.box((x, 15.6, 6.2), (x + 3, 16.2, 9.4), 'plastic:dark', skip=('down',)), s.box((x + 1, 16.2, 6.6), (x + 2, 17, 9), 'plastic:#7f4a3e', skip=('down',))
            for x, z in ((5.8, 9.4), (9.6, 9.4)): s.tube([(x, 15.9, z), (x + .4, 16.2, 11.4), (x + .2, 14, 12.4), (x - .4, 13, 11.4)], .2, 'rubber', sides=3, ends=False)
        pack(s, (12.8, 12.2, 11), (2, 1.6, 3.6), '#5f7f86', 0)
        flask(s, (12.6, 12.2, 5), AMBER, .8, 2.4, .4)
    else:
        pack(s, (4.4, 12.2, 6), (3, 1.3, 2.2), '#5f7f86', 35), flask(s, (8.6, 12.2, 9.4), AMBER, .8, 2.4, .3, lying=20), pack(s, (11.4, 12.2, 11), (2.6, 1.2, 2), '#8f5a44', -20, 1)
        s.quad([(5.6, 12.28, 8.6), (4.4, 12.28, 12.2), (7.8, 12.28, 13), (9, 12.28, 9.6)], 'paper', on=_print)
        s.tube([(12.6, 12.5, 7), (10.6, 12.9, 5.4), (11.6, 12.4, 3.4), (13.8, 12.8, 3), (15.2, 10.4, 3.4), (15.3, 7.6, 4.2)], .22, 'plastic:#8d9a94', sides=3)      # an oxygen mask's hose
    # a box for needles on its side, a push bar on the other
    s.box((-.4, 7.6, 5), (1.8, 11, 8.6), 'plastic:#a58e46', {'west': lambda p: (biohazard(p, p.w / 2, p.h * .58, 2.6), p.lay('#7f3a32', p.box(-1, -1, p.w + 1, 1.4, .2) * .9))}, skip=('east',)), s.box((-.6, 11, 4.8), (1.8, 11.6, 8.8), 'plastic:#7f4a3e', skip=('east',))
    s.tube([(14.2, 10.6, 4.4), (15.9, 10.8, 4.4), (15.9, 10.8, 12.8), (14.2, 10.6, 12.8)], .36, 'chrome', ends=False)
    # at the back: the board one lays under a chest, a cylinder in its rings
    s.box((6.4, 3.4, 14.65), (13.8, 13.8, 15.2), 'plastic:#8b8468', {'south': lambda p: (p.cut(p.box(p.w / 2 - 3, 1.6, p.w / 2 + 3, 3.4, .1)), scratch(p, 4, 9, 11, 14))}, skip=())
    s.cyl('y', (4, 15.3), 1.35, 2.6, 10, 'enamel:#5f7268', sides=8, on=lambda p: (weep(p, (3, 12), 0, (4, 9), strength=.4), p.lay('#a9a797', p.box(-9, 3, 999, 5, .2) * .7, .6)))
    s.cyl('y', (4, 15.3), 1.35, 10, 10.9, 'enamel:#5f7268', sides=8, r2=.6, caps=(False, False)), s.cyl('y', (4, 15.3), .5, 10.9, 12.2, 'brass', sides=6), s.box((3.3, 12.2, 14.9), (4.7, 12.6, 15.7), 'iron')
    for y in (4.2, 8.6): s.box((2.5, y, 13.9), (5.5, y + .5, 16.75), 'steel', skip=('north',))
    return s


@makes('hepa_air_scrubber')
def hepa_air_scrubber(k):
    k.states('hepa_air_scrubber', {f'state={x}': _scrubber(x) for x in ('on', 'off', 'broken')})


def _scrubber(state: str) -> Solid:
    """A machine that washed the air: a slatted mouth with the pleated filter behind it, latches, a sloped board of dials, a roll
    bar, and at its back the collar a duct sits on."""
    s = Solid(f'hepa_air_scrubber_{state}', dirt=.95)
    on, broken = state == 'on', state == 'broken'
    coat, edge = 'enamel:#7f8f92', 'plastic:dark'
    castors(s, (2.8, 13.2), (4.2, 12), 1.8)
    s.box((1.4, 1.8, 2.6), (14.6, 2.6, 13.2), 'iron', skip=('down',))
    flank = lambda p: (panel(p, 3, 4, p.w - 3, p.h - 2, None, .06), bolts(p, 1.6, r=.6), scratch(p, 5, 13, 12, 12), weep(p, (4, p.w - 5), p.h - 6, (3, 6), strength=.5))
    for x, side in ((1.6, 'west'), (13.7, 'east')): s.box((x, 2.6, 3), (x + .7, 10.2, 13), coat, only=(side,), on={side: flank}, hollow=True), s.box((x, 10.2, 6.2), (x + .7, 11.4, 13), coat, only=(side,), hollow=True)
    s.box((1.6, 2.6, 3), (14.4, 11.4, 13), coat, hollow=True, only=('south',), on={'south': lambda p: (bolts(p, 1.8, r=.7), label(p, 2.4, 2.4, 8, 5, 'cream', 'dark', 1))})
    s.box((1.6, 10.4, 6.2), (14.4, 11.4, 13), coat, hollow=True, only=('up',), on={'up': partial(dust, much=.45)})
    # the sloped board
    def board(p):
        dial(p, 5, p.h / 2, 2.4, 35 if on else -120, broken)
        lamp(p, 10, p.h * .35, '#8fd07a', .8, on), lamp(p, 10, p.h * .7, '#b0483a', .8, broken)
        p.lay('#22282a', p.disc(15, p.h / 2, 1.7)), p.lift(p.disc(14.6, p.h / 2 - .4, .8) * .16), p.lay('#c5c3b4', p.box(14.7, p.h / 2 - 1.6, 15.2, p.h / 2 - .2, .1) * .9)
        label(p, 19.6, 1.6, p.w - 1.6, p.h - 1.6, 'cream', 'dark', 2)
    s.box((2.3, 9.4, 3), (13.7, 10.2, 6.2), coat, hollow=True, only=('north',))
    s.quad([(1.6, 11.4, 6.2), (1.6, 10.2, 3), (1.6, 10.2, 6.2), (1.6, 10.2, 6.2)], coat), s.quad([(14.4, 11.4, 6.2), (14.4, 10.2, 6.2), (14.4, 10.2, 3), (14.4, 10.2, 3)], coat)
    s.quad([(14.4, 11.4, 6.2), (14.4, 10.2, 3), (1.6, 10.2, 3), (1.6, 11.4, 6.2)], coat, on=board, detail=2)
    if on: s.quad([(9.75, 11.13, 5.3), (9.75, 10.93, 4.76), (9.1, 10.93, 4.76), (9.1, 11.13, 5.3)], 'plastic:#9adf86', on=lambda p: p.fill('#a6e592'), lit=15)
    # its mouth
    def pleats(p):
        p.fill(tone('#a9a693'), .5), p.lift((p.every(2, 1, 'x', .5) - .5) * -.16)
        p.lay(GRIME, step(p.cloud(8, 'soot', octaves=3) + (.35 - np.hypot(p.x / p.w - .5, p.y / p.h - .5)) * .6, .35, .8) * .75, .7)
    cavity(s, 2.6, 13.4, 3.2, 9, 3, 4.4, 'zinc', {'back': pleats}) if not broken else cavity(s, 2.6, 13.4, 3.2, 9, 3, 7, 'plastic:#23292a')
    rim = [((1.6, 2.6, 3), (2.6, 9.4, 3)), ((13.4, 2.6, 3), (14.4, 9.4, 3)), ((2.6, 2.6, 3), (13.4, 3.2, 3)), ((2.6, 9, 3), (13.4, 9.4, 3))]
    for lo, hi in rim: s.quad([(hi[0], hi[1], 3), (hi[0], lo[1], 3), (lo[0], lo[1], 3), (lo[0], hi[1], 3)], coat)

    def grid():
        for lo, hi in (((2.2, 2.8, 2.2), (2.9, 9.4, 3)), ((13.1, 2.8, 2.2), (13.8, 9.4, 3)), ((2.9, 2.8, 2.2), (13.1, 3.5, 3)), ((2.9, 8.7, 2.2), (13.1, 9.4, 3))): s.box(lo, hi, 'iron')
        for i in range(5): s.quad([(13.1, 4.6 + i * 1.02, 2.95), (13.1, 3.9 + i * 1.02, 2.25), (2.9, 3.9 + i * 1.02, 2.25), (2.9, 4.6 + i * 1.02, 2.95)], coat, both=True)
        for x in (4, 11): s.box((x, 9, 1.8), (x + 1, 10, 2.2), 'chrome')
    if not broken: grid()
    else:                                                               # hanging on one hinge, its filter slid out
        with s.turned(('z', 9, (2.2, 2.8, 2.6)), ('y', 34, (2.2, 0, 3))): grid()
        with s.turned(('x', -24, (8, 3.2, 3)), ('y', -6, (8, 0, 3))): s.box((3.2, 3.3, 2.4), (13, 8.8, 3.6), {'north': 'paper', 'south': 'paper', 'all': 'ply'}, {'north': pleats, 'south': pleats})
    s.tube([(2, 10.2, 12.4), (2, 13.2, 12.4), (2.8, 13.9, 12.4), (13.2, 13.9, 12.4), (14, 13.2, 12.4), (14, 10.2, 12.4)], .42, 'plastic:#a08a4a', ends=False)
    # the collar a duct sits on
    s.cyl('z', (8, 7), 3.7, 13, 15.2, 'zinc', sides=10, caps=(False, False), on=lambda p: p.lift(-p.box(-9, p.h * .4, 999, p.h * .55, .2) * .12))
    s.box((3.6, 2.6, 15.2), (12.4, 11.4, 16), 'zinc', {'south': lambda p: (p.lay('#20272a', p.disc(p.w / 2, p.h / 2, 6.6)), p.lay(STEEL, p.disc(p.w / 2, p.h / 2, 6.6) * np.maximum(p.every(2.4, .7, 'x'), p.every(2.4, .7, 'y')) * .9), bolts(p, 1.5, r=.7)), 'north': lambda p: p.lift(-.08)})
    s.tube([(13.4, 4, 13), (13.6, 3.4, 14.4), (13.2, .3, 14.8), (10.4, .25, 15.4), (7, .25, 15)], .24, 'rubber', sides=3)
    return s


@makes('autoclave_sterilizer')
def autoclave_sterilizer(k):
    looks(k, 'autoclave_sterilizer', {'': [_autoclave(0), _autoclave(1)]})


def _autoclave(n: int) -> Solid:
    """A steam steriliser: a lying boiler on a stand, a round door drawn tight by a wheel, dials, a valve, a pipe to the drain.
    In the second the door is not shut."""
    s = Solid('autoclave_sterilizer' + ('_b' if n else ''), dirt=.9)
    c, steel = (8, 7.9), 'stainless'
    for x in (3, 12):
        for z in (4, 12.2): s.box((x, 0, z), (x + 1, 6, z + 1), 'iron', skip=('up', 'down'), on={'side': lambda p: p.lay(RUST, step(p.y, p.h - 4, p.h) * .5)})
    s.box((3.4, 1.2, 4.4), (12.6, 3.4, 13), 'enamel:#8a958f', {'north': lambda p: (panel(p, 2, 1, 6, p.h - 1, '#4b5250', -.1), lamp(p, 9, p.h / 2, '#b0483a', .7, False), lamp(p, 12, p.h / 2, '#7f9f6f', .7, False), label(p, 14, 1, p.w - 1, p.h - 1, 'cream', 'dark', 1)), 'side': lambda p: weep(p, (4, 12), 0, (2, 4), strength=.4), 'up': partial(dust, much=.5)})
    def shell_(p):
        for x in (3, p.w - 3) if p.w > 12 else (): p.lift(p.box(x - .6, -9, x + .6, 999, .1) * .1), p.lift(-p.box(x + .6, -9, x + 1.2, 999, .1) * .12)
        weep(p, (2.4, 12), 3, (3, 7), strength=.35)
    s.cyl('z', c, 4.7, 3.6, 12.6, steel, sides=12, caps=(n == 1, False), on=shell_, cap=lambda p: (p.fill('#1c2223'), p.lift(np.clip(1 - np.hypot(p.x - p.w / 2, p.y - p.h * .8) / 12, 0, 1) * .08)))
    s.cyl('z', c, 4.7, 12.6, 13.7, steel, sides=12, r2=2.8, caps=(False, True), on=lambda p: p.lift(-.05))
    for z in (4.6, 10.8): s.cyl('z', c, 4.95, z, z + .6, 'steel', sides=12)

    def door():
        def face(p):
            m = p.w / 2
            d = np.hypot(p.x - m, p.y - m)
            p.lift(-step(np.abs(d - m * .64), .9, .3) * .12), p.lift(step(d, m * .6, m * .3) * .05), p.lift((p.x + p.y < p.w) * step(d, m * .7, m * .78) * .03)
            weep(p, (m - 4, m + 5), p.h * .74, (2, 5), strength=.45)
        s.cyl('z', c, 5.2, 2.2, 3.5, steel, sides=12, cap=face, caps=(True, n == 1))
        for i in range(6):
            with s.turned(('z', 60 * i + 30, (*c, 0))): s.box((c[0] - .5, c[1] + 3.9, 1.75), (c[0] + .5, c[1] + 5.5, 2.2), 'zinc', skip=('south',), hollow=True)
        s.cyl('z', c, 1, 1.2, 2.2, 'iron', sides=8, r2=1.2, caps=(True, False))
        hoop(s, 'z', (*c, 1.0), 2.7, .3, 'plastic:#7f4a3e', 10, 4)
        for a in (90, 210, 330): s.tube([(c[0], c[1], 1.4), (c[0] + 2.6 * math.cos(math.radians(a)), c[1] + 2.6 * math.sin(math.radians(a)), 1.05)], .24, 'chrome', ends=False)
        s.box((12.6, 6.6, 2.4), (13.7, 9.4, 3.4), 'iron'), s.box((2.2, 7.2, 2), (3.2, 8.8, 3.3), 'chrome')
    if n:
        with s.turned(('y', -26, (13.4, 0, 3.4))): door()
        s.quad([(11.6, 6.4, 3.4), (11.6, 5.4, 3.1), (4.4, 5.4, 3.1), (4.4, 6.4, 3.4)], 'chrome', on=mesh(1.6, .6, .6), both=True)
    else: door()
    s.box((13.1, 7, 3.2), (13.8, 9, 5), 'iron')
    # what stands on it: two dials, a safety valve, the pipe that let it off
    for x, a, h in ((6, -120, 13.9), (9.9, -70, 13.4)):
        s.cyl('y', (x, 5.9), .35, 12, h - 1.2, 'brass', sides=5, caps=(False, False))
        s.cyl('z', (x, h), 1.45, 5.3, 6.3, 'brass', sides=8, caps=(True, True), cap=lambda p, a=a: dial(p, p.w / 2, p.h / 2, p.w / 2 - .6, a), detail=2)
    s.cyl('y', (8, 9.6), .7, 12, 13.6, 'brass', sides=6), s.tube([(8, 13.2, 9.6), (10.6, 13.2, 9.6)], .22, 'iron'), s.cyl('y', (8, 9.6), .4, 13.6, 14.4, 'plastic:#7f4a3e', sides=6)
    s.tube([(4, 11.6, 9.8), (2.4, 12.4, 9.8), (1.6, 11.6, 9.8), (1.6, 1.6, 9.8), (1.6, 1.0, 11), (1.6, 1.0, 15)], .5, 'copper')
    s.cyl('x', (6.4, 9.8), .95, .3, 1, 'plastic:#7f4a3e', sides=8, caps=(True, True)), s.box((.9, 5.9, 9.3), (2.1, 6.9, 10.3), 'brass')
    return s


@makes('morgue_locker')
def morgue_locker(k):
    """A wall of cold drawers, two to a block, steel gone dull: hinges, levers, cards; frost that never quite left. Every fourth
    block has one that is not shut."""
    s = Solid('morgue_locker', along='x', dirt=.8)
    steel = 'stainless'
    def gap(p):
        p.lift(-(p.box(1, 1, p.w - 1, p.h * .5 - .5, .2) + p.box(1, p.h * .5 + .5, p.w - 1, p.h - 2, .2)) * .25), p.lay(GRIME, step(p.y, p.h - 3, p.h) * .5)
    run(s, (0, 0, 0), (16, 16, 16), steel, {'north': gap, 'up': partial(dust, much=.45), 'west': lambda p: (seam(p, 0, 16, p.w, 16), bolts(p, 2, r=.7), weep(p, (6, 22), 16, (5, 11), strength=.4)), 'east': lambda p: (seam(p, 0, 16, p.w, 16), bolts(p, 2, r=.7), weep(p, (8, 25), 16, (5, 11), strength=.4)),
                                              'south': lambda p: (seam(p, 0, 16, p.w, 16), vent(p, 8, 21, 24, 28))})

    def leaf_(y, i, there=True):
        def rim(p): p.lift(step(p.y / p.h, .6, 0) * .03), weep(p, (7, 22), p.h - 3, (1, 3), (1, 2.4), GRIME, .3)
        def face(p):                                                    # the pressed middle: a pale reflection across it, a card, breath that ran down
            d = (p.x + p.y * 1.5) / (p.w + p.h * 1.5)
            p.lift(step(np.abs(d - .5), .2, .05) * .04 - step(d, .7, 1) * .03), p.lift((p.cloud(3, 'brush', i, octaves=2, stretch=14) - .5) * .025)
            slot(p, p.w * .5 - 4.5, 1.4, p.w * .5 + 4.5, 5.2, there, i)
            weep(p, (p.w * .5 - 4, p.w * .5 + 3), 5.4, (2, 5), (.8, 1.6), GRIME, .45), p.lay(GRIME, step(p.y, p.h - 2, p.h) * .3)
        s.box((.7, y, -.7), (15.3, y + 6.9, -.05), steel, {'north': rim})
        s.box((1.9, y + .8, -1.05), (14.1, y + 6.1, -.7), steel, {'north': face}, skip=('south',))
        for h in (1.0, 5.0):                                            # strap hinges about a pin
            s.box((.3, y + h, -1.2), (3.2, y + h + .9, -.7), 'zinc', skip=('south',), hollow=True, on={'north': lambda p: (bolt(p, 2, p.h / 2, .5), p.lift(-p.box(p.w - 1.6, -1, p.w - .9, 9, .1) * .16))})
        # the latch: a plate, a boss, a lever a gloved hand can throw
        s.box((12.3, y + 2.2, -1.25), (14.9, y + 4.7, -1.05), 'zinc', skip=('south',), hollow=True, on={'north': lambda p: bolts(p, 1, r=.5)})
        s.box((13.1, y + 2.9, -1.9), (14.2, y + 4, -1.25), 'iron', skip=('south',), hollow=True), s.box((9.9, y + 3.1, -2.4), (14.0, y + 3.8, -1.9), 'chrome', hollow=True)
    leaf_(.9, 0, False)
    with s.only(every=('x', 4, 2), west=True, east=True): _ajar(s, 8.4, leaf_)
    for cond in (dict(every=('x', 4, 0)), dict(every=('x', 4, 1)), dict(every=('x', 4, 3)), dict(every=('x', 4, 2), west=False), dict(every=('x', 4, 2), west=True, east=False)):
        with s.only(**cond): leaf_(8.4, 1)
    k.prop('morgue_locker', s)
    k.show('morgue row', *[('morgue_locker[facing=north]', x, 0, 0) for x in range(5)])
    k.show('morgue wall', *[('morgue_locker[facing=north]', x, y, 0) for x in range(4) for y in range(2)])


def _ajar(s: Solid, y: float, leaf_) -> None:
    """One of the cold drawers left open: the dark, the end of its tray, a sheet's corner over the sill."""
    s.quad([(15, y + 6.6, -.06), (15, y + .3, -.06), (1, y + .3, -.06), (1, y + 6.6, -.06)], 'plastic:#161c1e', on=lambda p: (p.lift(-p.box(1.4, 1.4, p.w - 1.4, p.h - 1.4, 2) * .03), p.lay(STEEL, p.box(3, p.h - 5, p.w - 3, p.h - 3.6, .1) * .5), p.lay('#7f8078', p.box(7, p.h - 8, p.w - 7, p.h - 5, 1.4) * .4)))
    with s.turned(('y', 21, (.7, 0, -.1))): leaf_(y, 1)
    for a, b in (((13.4, 1.9), (9.8, -2.6)),): s.quad([(a[0], y + 1.6, -.3), (a[0] + .3, y - 1.9, -.95), (b[0], y + b[1], -1.05), (b[0] - .2, y + 1.7, -.3)], SHEET, on=lambda p: stain(p, p.w * .5, p.h * .8, 2.4, BLOOD, .4), both=True)


@makes('biohazard_bin')
def biohazard_bin(k):
    looks(k, 'biohazard_bin', {'': [_bin(0), _bin(1)]})


def _bin(n: int) -> Solid:
    """A yellow pedal bin, drawn in towards its foot, the red bag's edge over its rim. In the second its lid was left up, and what
    they pulled off is still in it."""
    s = Solid('biohazard_bin' + ('_b' if n else ''), dirt=1.1)
    y_, half, lidded = 'plastic:#988449', lambda q: q / math.cos(math.pi / 4), n == 0
    s.cyl('y', (8, 8), half(4.7), 0, 1, 'plastic:dark', sides=4, caps=(False, False))
    def side(p):
        i = int(p.left // p.w) if hasattr(p, 'left') else 0
        for x in (p.w * .12, p.w * .88): p.lift(p.box(x - .7, 3, x + .7, p.h - 2, .1) * .08 - p.box(x + .7, 3, x + 1.5, p.h - 2, .1) * .08)
        p.lift(-p.box(-9, 2.2, 99, 2.9, .1) * .1), scratch(p, 4, p.h * .7, 9, p.h * .66), p.lay(GRIME, step(p.y, p.h - 9, p.h) * .6 * (.3 + p.cloud(6, 'low', i, octaves=3)), .6), p.lay('#b3aa8c', step(p.cloud(12, 'pale', octaves=2), .5, .8) * .3)
        weep(p, (p.w * .3, p.w * .6), 0, (6, 15), (1.5, 3), '#5a3a22', .55)
    s.cyl('y', (8, 8), half(4.6), 1, 12.4, y_, sides=4, r2=half(5.5), on=side, caps=(False, False))
    s.quad([(11.6, 10.4, 2.62 - .09), (11.3, 4.2, 3.11 - .09), (4.7, 4.2, 3.11 - .09), (4.4, 10.4, 2.62 - .09)], 'plastic:#a89a6a', detail=2, on=lambda p: (biohazard(p, p.w / 2, p.h * .5, p.w * .43), p.lift(-(1 - p.box(.6, .6, p.w - .6, p.h - .6, .2)) * .12)))
    bag_ = lambda p: (relief(p, p.cloud(5, 'crumple', octaves=3), .2, 1.2), p.lift(p.box(-9, -1, 999, .8, .3) * .06))
    s.cyl('y', (8, 8), half(5.75), 11.2, 12.9, 'vinyl:#6d3d37', sides=4, r2=half(5.7), on=bag_, caps=(False, False))
    s.box((6, .5, .9), (10, 1.1, 3.6), 'iron', on={'up': lambda p: p.lift(-p.every(2, .7, 'y') * .14)}), s.box((7.4, .3, 3.2), (8.6, .9, 5), 'iron', skip=('north', 'south'))
    s.box((5.4, 10.8, 13.6), (10.6, 13.2, 14.5), 'plastic:#7f6e41')

    def lid():
        def top(p): p.lift(p.box(p.w * .2, p.h * .2, p.w * .8, p.h * .8, .6) * .05), dust(p, much=.5), scratch(p, 6, 9, 13, 12)
        s.box((2, 12.9, 2), (14, 13.7, 14), y_, skip=('up',) if lidded else ())
        s.cyl('y', (8, 8), half(6), 13.7, 14.9, y_, sides=4, r2=half(4.6), cap=top, caps=(False, True)), s.box((6.4, 13.2, 1.3), (9.6, 13.7, 2), y_, skip=('south',))
    if lidded:
        lid()
        s.quad([(5.4, 13, 2.12), (5.2, 11.2, 1.7), (3.2, 11.4, 1.8), (3.4, 13, 2.12)], 'vinyl:#6d3d37', on=bag_, both=True)
    else:
        with s.turned(('x', 82, (8, 13, 14))): lid()
        field(s, (2.4, 5.2, 8.4, 11, 13.6), (2.4, 5.4, 8.4, 11, 13.6), lambda x, z: 12.75 if min(x, z) < 3 or max(x, z) > 13 else 12.4 + 1.7 * math.exp(-((x - 7) / 3) ** 2 - ((z - 8.6) / 3) ** 2) + .5 * math.sin(x * 1.3 + z), 'vinyl:#6d3d37', lambda p, i, j: bag_(p))
        for at, a, c in (((9.8, 13.3, 6.6), 30, '#8fa3a6'), ((6, 13.5, 6.2), -40, '#8fa3a6')):      # gloves, inside out
            with s.turned(('y', a, (0, 0, 0)), move=at):
                s.quad([(1.4, .3, -1.6), (-1.4, .1, -1.4), (-1.6, .5, 1.4), (1.2, .7, 1.6)], f'vinyl:{c}', on=lambda p: relief(p, p.cloud(3, 'crush', octaves=2), .15), both=True)
                for i in range(3): s.quad([(1.2 - i, .35, -1.4), (1.1 - i, .2 - i * .2, -3), (.5 - i, .2 - i * .2, -3), (.5 - i, .3, -1.4)], f'vinyl:{c}', both=True)
        s.quad([(3.4, 13.2, 9), (3, 11, 2.0), (6, 11.4, 1.7), (6.4, 13.6, 8)], 'cloth:#8fa19c', on=lambda p: stain(p, p.w * .4, p.h * .6, 3, BLOOD, .5), both=True)
    return s


@makes('cryo_dewar')
def cryo_dewar(k):
    looks(k, 'cryo_dewar', {'': [_dewar(0), _dewar(1)]})


def _dewar(n: int) -> Solid:
    """A flask for things kept in liquid nitrogen: spun metal, a narrow neck under a cork-lined cap, on a ring of castors. In the
    second the cap hangs on its chain; the racks' handles show over the rim."""
    s = Solid('cryo_dewar' + ('_b' if n else ''), dirt=.85)
    skin, c = 'stainless', (8, 8)
    for i in range(5):
        a = math.radians(72 * i + 54)
        castor(s, 8 + math.cos(a) * 4.8, 8 + math.sin(a) * 4.8, 1.65)
    s.cyl('y', c, 5.6, 1.6, 2.3, 'iron', sides=12, caps=(True, True))
    def side(p):
        p.lift((p.cloud(2.2, 'spun', octaves=2, stretch=.12) - .5) * .05)
        for y in (p.h * .2, p.h * .47): p.lay('#5b7484', p.box(-9, y, 999, y + 1.1, .15) * .85, .5)
        dent(p, p.w * 8.4, p.h * .72, 5, .09), weep(p, (p.w * 1.4, p.w * 5.2), p.h * .8, (3, 6), strength=.4), p.lay(GRIME, step(p.y, p.h - 3, p.h) * .35)
        scratch(p, p.w * 3.2, p.h * .6, p.w * 4.4, p.h * .7)
    rime = lambda p: p.lay('#c6cfcc', step(p.cloud(6, 'rime', octaves=3) + (.6 - p.y / p.h) * .5, .52, .72) * .62)
    s.cyl('y', c, 5, 2.3, 9.8, skin, sides=12, on=side, caps=(False, False))
    s.cyl('y', c, 5, 9.8, 11, skin, sides=12, r2=4.1, on=lambda p: rime(p), caps=(False, False)), s.cyl('y', c, 4.1, 11, 12.1, skin, sides=12, r2=2.3, on=lambda p: rime(p), caps=(False, False))
    s.cyl('y', c, 2.1, 12.1, 13.5, skin, sides=10, on=lambda p: rime(p), caps=(False, n == 1), cap=lambda p: (p.lay('#1a2023', p.disc(p.w / 2, p.h / 2, p.w / 2 - 1)), p.lay('#8d9a98', p.disc(p.w / 2, p.h / 2, p.w / 2 - 1.8, 1.6) * .25)))
    def lid(cx, cy, cz):
        s.cyl('y', (cx, cz), 2.7, cy, cy + 1.2, 'plastic:#4a565c', sides=10, on=lambda p: p.lift(-p.box(-9, p.h * .5, 999, p.h * .7, .1) * .12)), s.cyl('y', (cx, cz), 2.7, cy + 1.2, cy + 1.7, 'plastic:#4a565c', sides=10, r2=1.8, cap=partial(dust, much=.3), caps=(False, True))
        s.cyl('y', (cx, cz), .5, cy + 1.7, cy + 2.2, 'chrome', sides=6)
    if n == 0: lid(8, 13.4, 8)
    else:
        with s.turned(('x', -78, (0, 0, 0)), move=(9.4, 8.6, 1.6)): lid(0, 0, 0), s.cyl('y', (0, 0), 1.8, -1.6, 0, 'foam', sides=8, caps=(True, False))
        s.tube([(8.8, 13, 5.9), (9.6, 11.8, 3.2), (9.4, 9.8, 1.2)], .16, 'chrome', sides=3, ends=False)
        for a in (20, 95, 150, 250, 310):                               # the racks hang by hooks over the rim
            q = math.radians(a)
            s.tube([(8 + math.cos(q) * 1.2, 13.2, 8 + math.sin(q) * 1.2), (8 + math.cos(q) * 1.4, 14.6, 8 + math.sin(q) * 1.4), (8 + math.cos(q) * 2.5, 14.8, 8 + math.sin(q) * 2.5), (8 + math.cos(q) * 2.7, 13.6, 8 + math.sin(q) * 2.7)], .18, 'brass' if a % 2 else 'chrome', sides=3)
    for w in (-1, 1): s.tube([(8 + w * 4.4, 10.6, 8), (8 + w * 5.6, 11.6, 8), (8 + w * 5.4, 12.8, 8), (8 + w * 3.6, 13.0, 8), (8 + w * 2, 12.7, 8)], .42, 'chrome', ends=False)
    # its label: a pictogram, and a bar of its colour
    z = 8 - 5 * math.cos(math.pi / 12) - .06
    def card(p):
        panel(p, 0, 0, p.w, p.h, '#b0ad9c', .08), p.lay('#4f6a7c', p.box(1, 1, p.w - 1, p.h * .62, .1))
        m, y = p.w / 2, p.h * .33
        p.lay('#d3d8d2', p.draw(lambda d, at: [d.line([at(m - math.cos(a) * 2.4, y - math.sin(a) * 2.4), at(m + math.cos(a) * 2.4, y + math.sin(a) * 2.4)], fill=255, width=4) for a in (math.pi / 2, math.pi / 6, -math.pi / 6)]))
        for q in (.72, .84): p.lay(tone('dark'), p.box(1.4, p.h * q, p.w - 1.6, p.h * q + .5, .1) * .6)
    s.quad([(9.25, 7.8, z), (9.25, 3.6, z), (6.75, 3.6, z), (6.75, 7.8, z)], 'plastic:#b0ad9c', on=card, detail=2)
    return s


# --- The laboratory ------------------------------------------------------------------------------------------------


@makes('bio_incubator')
def bio_incubator(k):
    k.states('bio_incubator', {f'state={x}': _incubator(x) for x in ('on', 'off', 'broken')})


def dishes(s: Solid, x: float, y: float, z: float, n: int, seed: int = 0, grown: str | None = '#8b8f5c', lit: int = 0) -> None:
    """A stack of Petri dishes, something grown in the topmost."""
    r = np.random.default_rng(seed)
    for i in range(n):
        top = lambda p: (p.lift(-(1 - p.disc(p.w / 2, p.h / 2, p.w / 2 - .7)) * .1), p.lay(grown, p.disc(p.w * .42, p.h * .55, p.w * .24, 1) * .9) if grown else None, p.lay('#5f6b4a', p.disc(p.w * .66, p.h * .36, p.w * .12, .6) * .8) if grown else None)
        s.cyl('y', (x + r.normal(0, .06), z + r.normal(0, .06)), 1, y + i * .44, y + i * .44 + .34, 'plastic:#b0a878', sides=6, cap=top, caps=(False, i == n - 1), detail=2, lit=lit)


def _incubator(state: str) -> Solid:
    """An incubator: a brushed door with a window let into it, a board of dials over it, racks of dishes in the warm dark."""
    s = Solid(f'bio_incubator_{state}', dirt=.85)
    on, broken = state == 'on', state == 'broken'
    coat, steel, warm = 'enamel:#a3a79d', 'stainless', 9 if on else 0
    for x in (2, 12.4):
        for z in (3.4, 13): s.cyl('y', (x + .8, z + .6), .8, 0, .9, 'rubber', sides=6, caps=(False, False))
    flank = lambda p: (vent(p, 6, p.h - 8, p.w - 6, p.h - 3, 1.6), frame(p, 1.6, 1.6, p.w - 1.6, p.h - 1.6, .6, .05), weep(p, (7, 20), p.h - 3, (1, 3), strength=.5))
    s.box((1.2, .9, 2.6), (2, 15, 14.6), coat, on={'west': flank}, skip=('east', 'south', 'up', 'down')), s.box((14, .9, 2.6), (14.8, 15, 14.6), coat, on={'east': flank}, skip=('west', 'south', 'up', 'down'))
    s.box((1.2, .9, 13.8), (14.8, 15, 14.6), coat, only=('south',), on={'south': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .7, .06), label(p, 16, 4, 23, 8.4, 'cream', 'dark', 2))})
    s.box((1.2, 15.0, 2.6), (14.8, 15.6, 14.6), coat, {'up': partial(dust, much=.5)})
    s.box((3, 1.4, 14.6), (13, 6.4, 15.8), 'iron', {'south': lambda p: vent(p, 2, 1.4, p.w - 2, p.h - 1.4, 1.5)}, skip=('north',)), s.tube([(4.4, 6.4, 15.2), (4.4, 12.6, 15.2), (4.4, 13, 14.6)], .34, 'copper', ends=False), s.tube([(11.6, 3, 15.6), (13.4, 2, 15.7), (13.8, .3, 15.6)], .24, 'rubber', sides=3)
    glow_ = (lambda p: p.lay('#c9a05a', step(p.y, p.h, 0) * .3)) if on else None
    s.box((1.2, .9, 2.6), (14.8, 1.4, 14.6), coat, only=('down',), hollow=True)
    for a, b, c, d in ((2, 2.6, .9, 15), (13.4, 14, .9, 15), (2.6, 13.4, .9, 2), (2.6, 13.4, 11.4, 15)): s.quad([(b, d, 2.6), (b, c, 2.6), (a, c, 2.6), (a, d, 2.6)], coat)      # round its mouth
    cavity(s, 2.6, 13.4, 2, 11.4, 2.6, 11, steel, {'back': glow_, 'floor': (lambda p: stain(p, 8, 7, 4, '#4d5a3a', .7)) if broken else None}, lit=warm)
    for y in (5.0, 8.1):
        s.quad([(2.6, y, 2.9), (2.6, y, 10.9), (13.4, y, 10.9), (13.4, y, 2.9)], 'chrome', on=mesh(1.6, .6, .6), both=True, lit=warm)
        s.box((2.6, y - .15, 2.7), (13.4, y + .15, 3), 'chrome', skip=('west', 'east', 'south'), lit=warm)
    mould = '#59683f' if broken else '#8b8f5c'
    for i, (x, y, z, n) in enumerate(((4.8, 5.1, 4.6, 3), (7.4, 5.1, 5, 2), (10.4, 5.1, 4.4, 4), (5.2, 8.2, 4.8, 2), (8.4, 8.2, 4.4, 3), (11, 8.2, 5.2, 1), (6, 2, 5, 3), (9.6, 2, 5.4, 2))):
        if not (broken and i in (1, 4, 6)): dishes(s, x, y, z, n, i, mould, warm)
    if broken:
        for x, y, z, a in ((7.6, 2.5, 3.8, 50), (6.6, 5.6, 5.4, -40)):
            with s.turned(('z', a, (0, 0, 0)), move=(x, y, z)): dishes(s, 0, 0, 0, 1, 3, mould)

    def door():
        x0, x1, y0, y1 = 1.4, 14.6, 1.2, 12.2
        a, b, c, d = 3.8, 12.2, 3.4, 10.2
        plate = lambda p: weep(p, (4,), p.h - 6, (2, 5), strength=.4)
        s.box((x0, y0, 1.4), (a, y1, 2.4), coat, on={'north': plate}), s.box((b, y0, 1.4), (x1, y1, 2.4), coat, on={'north': plate}), s.box((a, y0, 1.4), (b, c, 2.4), coat, skip=('west', 'east')), s.box((a, d, 1.4), (b, y1, 2.4), coat, skip=('west', 'east'))
        for u, v, p, q in ((a, c, 1, 1), (b, c, -1, 1), (b, d, -1, -1), (a, d, 1, -1)):      # its corners are round
            k1, k2, k3 = (u, v), (u + 1.5 * p, v), (u, v + 1.5 * q)
            tri = [k1, k3, k2] if p * q > 0 else [k1, k2, k3]
            s.quad([(x_, y_, 1.42) for x_, y_ in (*tri, tri[2])], coat), s.quad([(k2[0], k2[1], 1.42), (k2[0], k2[1], 2.3), (k3[0], k3[1], 2.3), (k3[0], k3[1], 1.42)], 'rubber', both=True)
        q = [(b, d, 1.95), (b, c, 1.95), (a, c, 1.95), (a, d, 1.95)]
        s.quad(q, 'glass', on=clear(5, .3, crack=(.36, .44) if broken else None, gleam_=not on), both=True, detail=2)
        s.box((12.9, 3, .5), (13.6, 10.6, 1), 'chrome')
        for y in (3.4, 9.4): s.box((13, y, 1), (13.5, y + .8, 1.4), 'chrome', skip=('north', 'south'))
        for y in (2.6, 9.8): s.cyl('y', (1.4, 1.4), .45, y, y + 1.4, 'steel', sides=6)
    with s.turned(*([('y', 16, (1.4, 0, 2.4))] if broken else [])): door()

    def head(p):
        panel(p, .8, .8, p.w - .8, p.h - .8, None, .05)
        p.lay('#2b3234', p.box(16, 1, 20, 5, .1)), p.lay('#4b5452', p.box(17, 1, 19, 4, .1)), p.lay('#b9b7a6', p.box(18, 1, 19, 3, .1))      # one knob, set to the texel
        for x, c, lit_ in ((22, '#8fd07a', on), (24, '#b0483a', broken)): p.lay(c if lit_ else '#59605a', p.box(x, 2, x + 1, 4, .1))
    s.box((1.2, 12.4, 1.8), (14.8, 15.6, 2.6), 'enamel:#8d9690', {'north': head}, skip=('south',))
    s.quad([(13.6, 15, 1.7), (13.6, 13, 1.7), (8.8, 13, 1.7), (8.8, 15, 1.7)], 'plastic:#101716', on=readout('37.0', '#e0a35a', on), detail=3, lit=13 if on else 0)
    return s


@makes('biosafety_cabinet')
def biosafety_cabinet(k):
    k.states('biosafety_cabinet', {f'state={x}': _bench(x) for x in ('on', 'off', 'broken')})


def _bench(state: str) -> Solid:
    """A bench under glass: a steel hood with a sash that leans, hands' room below it, a lamp and a filter above, all on a frame
    with a shelf."""
    s = Solid(f'biosafety_cabinet_{state}', dirt=.85)
    on, broken = state == 'on', state == 'broken'
    coat, steel, lit = 'enamel:#a5a99f', 'stainless', 10 if on else 0
    for x in (1.4, 13.6):
        for z in (2.4, 13.6): s.box((x, .7, z), (x + 1, 5.2, z + 1), coat, skip=('up',)), s.cyl('y', (x + .5, z + .5), .6, 0, .7, 'rubber', sides=6, caps=(False, False))
    for x in (1.5, 13.7): s.box((x, 1.4, 3.4), (x + .8, 2, 13.6), coat, skip=('north', 'south'))
    s.box((2.3, 1.5, 3.2), (13.7, 1.9, 13.8), steel, {'up': partial(dust, much=.4)}, skip=('west', 'east'))
    pack(s, (5, 1.9, 7.6), (4, 2.4, 5), '#8a5a44', 7, 3), flask(s, (9.6, 1.9, 6), AMBER, 1, 2.9, .5), flask(s, (11.6, 1.9, 8), '#5f7a72', 1, 2.7, .2)
    s.box((1.2, 5.2, 1.6), (14.8, 6.2, 14.6), steel, {'up': lambda p: (p.lay('#22292a', p.box(2, 1.4, p.w - 2, 3.4, .1) * p.every(1.6, .8, 'x') * .8), stain(p, 14, 12, 4, '#4d5a3a' if broken else None, .5)), 'north': lambda p: p.lift(-p.box(-9, p.h - .7, 99, p.h, .1) * .1)})
    # two cheeks, cut to the sash's slope
    for x, w in ((1.2, -1), (14.8, 1)):
        for u, side in ((x, w), (x - w * .8, -w)):
            q = [(u, 13.4, 3.6), (u, 6.2, 1.7), (u, 6.2, 14.6), (u, 13.4, 14.6)]
            s.quad(q if side < 0 else q[::-1], coat if side == w else steel, on=(lambda p: weep(p, (9, 18), p.h - 6, (3, 5), strength=.4)) if side == w else None, lit=0 if side == w else lit // 2)
        a, b = min(x, x - w * .8), max(x, x - w * .8)
        s.quad([(b, 13.4, 3.6), (b, 6.2, 1.7), (a, 6.2, 1.7), (a, 13.4, 3.6)], coat)
    s.box((1.2, 6.2, 13.8), (14.8, 13.4, 14.6), coat, only=('south',), on={'south': lambda p: (frame(p, 2, 2, p.w - 2, p.h - 2, .7, .07), label(p, 4, 4, 11, 8, 'cream', 'dark', 2))})
    s.quad([(14, 13.4, 11), (14, 6.2, 11), (2, 6.2, 11), (2, 13.4, 11)], steel, lit=lit, on=lambda p: ([p.lift(-p.box(3 + i * 2, 2, 3.9 + i * 2, 8, .1) * .16) for i in range(9)], p.lay('#22201d', step(np.hypot(p.x - p.w * .62, (p.y - p.h * .8) * .8) / 9 + (p.cloud(6, 'soot', octaves=3) - .5) * .7, 1, .4) * .75) if broken else None))
    s.box((2, 12.7, 4.4), (14, 13.4, 11), steel, only=('down',), lit=lit)
    s.cyl('x', (12.4, 6), .4, 3, 13, 'glow:#dfe6ea' if on else 'plastic:#8f9a9a', sides=6, lit=15 if on else 0, shade=not on)
    # what stands in it
    s.box((3, 6.2, 6.6), (8, 6.5, 8.6), 'plastic:#4f6d74', skip=('down',), lit=lit // 2), s.box((3, 7.7, 6.6), (8, 8, 8.6), 'plastic:#4f6d74', lit=lit // 2)
    for x in (3, 7.6): s.box((x, 6.5, 6.8), (x + .4, 7.7, 8.4), 'plastic:#4f6d74', skip=('up', 'down'), lit=lit // 2)
    row(s, 3.4, 7.6, 6.5, 7.6, 3, tubes(6, ('#8b8f5c', '#7a4d28', '#6f8f7a'), 4, .2), lit=lit // 2, detail=2)
    if not broken: flask(s, (10.4, 6.2, 7.6), '#6f8f7a', 1.2, 3, .45, card=None), dishes(s, 12.2, 6.2, 5.4, 2, 1, lit=lit // 2)
    else: flask(s, (10.6, 6.2, 5.4), '#6f8f7a', 1.1, 3, .1, card=None, lying=-30), dishes(s, 12.2, 6.2, 5.4, 1, 1, '#59683f')
    with s.turned(('z', 24, (0, 0, 0)), move=(9.2, 6.6, 9.6)): s.box((-.3, 0, -.3), (.3, 4.4, .3), 'plastic:#4f6d74'), s.cyl('y', (0, 0), .5, 4.4, 5.4, 'plastic:cream', sides=6)
    # the hood's head, a grille over it
    def brow(p):
        panel(p, 2, 1, 12, p.h - 1, '#4b5552', -.08)
        for i, c in enumerate(('#8fd07a', '#d6c06a', '#b0483a')): lamp(p, 15 + i * 2.6, p.h * .5, c, .7, on and i < 2 or broken and i == 2)
        biohazard(p, p.w - 3.6, p.h * .55, 2.4)
    s.box((1.2, 13.4, 2.6), (14.8, 15.4, 14.6), coat, {'north': brow, 'side': lambda p: None})
    s.quad([(13.8, 14.9, 2.5), (13.8, 13.9, 2.5), (9.2, 13.9, 2.5), (9.2, 14.9, 2.5)], 'plastic:#101716', on=readout('0.45' if on else '--', '#8fc48a', on), detail=3, lit=12 if on else 0)
    s.box((3, 15.4, 5), (13, 16, 13), 'zinc', {'up': lambda p: (p.lay('#20272a', mesh_mask(p)), dust(p, much=.4))}, skip=('down',))
    # the sash
    low = 8.4 if not broken else 7.2
    z = lambda y: 1.7 + (y - 6.2) / 7.2 * 1.9 - .12
    q = [(14, 13.3, z(13.3)), (14, low, z(low)), (2, low, z(low)), (2, 13.3, z(13.3))]
    if broken:
        s.quad(q, 'glass', on=clear(3, .45, crack=(.62, .5)), both=True, detail=2)
    else: s.quad(q, 'glass', on=clear(3, .28, gleam_=not on), both=True, detail=2)
    with s.turned(('x', 14.8, (8, low, z(low)))): s.box((2, low - .3, z(low) - .35), (14, low + .4, z(low) + .3), 'zinc'), s.box((6, low - .1, z(low) - .8), (10, low + .3, z(low) - .35), 'plastic:dark', skip=('south',))
    return s


def mesh_mask(p, pitch: float = 2, wire_: float = .9):
    """Where a grille has its holes."""
    return (1 - np.maximum(p.every(pitch, wire_, 'x', .5), p.every(pitch, wire_, 'y', .5))) * p.box(1.2, 1.2, p.w - 1.2, p.h - 1.2, .1)


@makes('lab_centrifuge')
def lab_centrifuge(k):
    looks(k, 'lab_centrifuge', {'': [_centrifuge(0), _centrifuge(1)]})


def _centrifuge(n: int) -> Solid:
    """A bench centrifuge: a round tub in a moulded case, a domed lid with a window, a sloped board. In the second the lid is up
    and the rotor still holds its tubes."""
    s = Solid('lab_centrifuge' + ('_b' if n else ''), dirt=.85)
    case, dark = 'plastic:#a3a69c', 'plastic:#4a5557'
    for x in (3, 13):
        for z in (4, 12.6): s.cyl('y', (x, z), .8, 0, .8, 'rubber', sides=6, caps=(False, False))
    s.box((1.8, .8, 4.4), (14.2, 3, 13.8), dark, {'side': lambda p: vent(p, 3, .8, p.w - 3, p.h - .8, 1.4)}, skip=('down',))
    s.box((1.8, 3, 5.6), (14.2, 6.6, 13.8), case, {'up': partial(dust, much=.3), 'south': lambda p: (panel(p, 3, 1.4, 9, p.h - 1.4, '#3f4748', -.1), label(p, 13, 1.4, 21, p.h - 1, 'cream', 'dark', 2)), 'side': lambda p: seam(p, 0, 1.6, p.w, 1.6, .6, .1)}, skip=('down',))
    s.box((1.8, .8, 2.6), (14.2, 3, 4.4), dark, skip=('down', 'south'))

    def board(p):
        p.lay('#4b5654', p.box(1.4, 1, p.w - 1.4, p.h - 1.2, .4) * .9, .6)
        screen(p, 3, 2, 12, p.h - 2.4, '#1b2624'), text(p, '0000', 11.4, 2.8, p.h - 6, '#5f7a62', anchor='right', worn=0)
        p.lay('#1d2324', p.disc(16.4, p.h / 2, 2)), p.lift(p.disc(15.9, p.h / 2 - .6, .9) * .18), p.lay('#c5c3b4', p.box(16.1, p.h / 2 - 1.8, 16.7, p.h / 2 - .4, .1) * .9)
        for i, c in enumerate(('#6f8f66', '#a08a4a', '#87453c')): panel(p, 20, 1.6 + i * 2, 22.4, 3.1 + i * 2, c, .12)
    s.quad([(14.2, 6.6, 5.6), (14.2, 3, 2.6), (1.8, 3, 2.6), (1.8, 6.6, 5.6)], case, on=board, detail=1.5)
    for x, w in ((1.8, -1), (14.2, 1)): s.quad([(x, 6.6, 5.6), (x, 3, 2.6), (x, 3, 5.6), (x, 3, 5.6)] if w < 0 else [(x, 6.6, 5.6), (x, 3, 5.6), (x, 3, 2.6), (x, 3, 2.6)], case)
    c = (8, 9.6)
    rim = lambda p: p.lift(-p.box(-9, p.h - .6, 999, p.h, .1) * .14)
    if n: s.cyl('y', c, 4.3, 6.6, 7.4, dark, sides=12, on=rim, cap=lambda p: (p.lay('#1b2122', p.disc(p.w / 2, p.h / 2, p.w / 2 - 1)), p.lift(np.clip(1 - np.hypot(p.x - p.w * .6, p.y - p.h * .64) / 7, 0, 1) * .06)), caps=(False, True))

    def lid():
        s.cyl('y', c, 4.5, 7.0, 8.0, case, sides=12, caps=(n == 1, False), cap=lambda p: (p.lay('#3a4344', p.disc(p.w / 2, p.h / 2, p.w / 2 - 1.2)), p.lift(-p.disc(p.w / 2, p.h / 2, 3, 1) * .08)) )
        s.cyl('y', c, 4.5, 8.0, 9.6, case, sides=12, r2=2.6, caps=(False, False))
        s.cyl('y', c, 2.6, 9.6, 9.9, dark, sides=12, r2=2.3, cap=lambda p: (p.lay('#232b2d', p.disc(p.w / 2, p.h / 2, p.w / 2 - .8)), p.lift(p.disc(p.w * .4, p.h * .36, 1.6, .6) * .2), p.lay(DUST, step(p.y, p.h * .5, p.h) * .25)), caps=(False, True))
        s.box((6.8, 7.2, 4.4), (9.2, 8, 5.4), dark)
    if n == 0:
        s.cyl('y', c, 4.3, 6.6, 7.0, dark, sides=12, caps=(False, False)), lid()
    else:
        with s.turned(('x', 74, (8, 7.2, 14))): lid()
        s.cyl('y', c, 1.3, 7.4, 8.4, 'zinc', sides=8, r2=.8), s.cyl('y', c, 2.6, 7.4, 7.9, 'steel', sides=10, r2=2.2)
        for i in range(6):                                              # six holes, some with their tubes
            a = math.radians(60 * i + 15)
            if i in (2, 5): continue
            x, z = c[0] + math.cos(a) * 2.5, c[1] + math.sin(a) * 2.5
            with s.turned(('y', -60 * i - 15, (0, 0, 0)), move=(x, 7.5, z)), s.turned(('z', -28, (0, 0, 0))): s.cyl('y', (0, 0), .42, 0, 1.1, 'plastic:#8f9d92', sides=5, caps=(False, False)), s.cyl('y', (0, 0), .52, 1.1, 1.7, f'plastic:{("#8f4a3e", "#5f7f86", "#a08a4a")[i % 3]}', sides=5)
    s.box((5.6, 6.6, 13.4), (10.4, 7.6, 14.2), dark)
    s.tube([(12.6, 1.8, 13.8), (13, 1.2, 15), (11, .25, 15.4), (8.4, .25, 15.2)], .22, 'rubber', sides=3)
    return s


@makes('lab_microscope_set')
def lab_microscope_set(k):
    looks(k, 'lab_microscope_set', {'': [_microscope(0), _microscope(1)]})


def _microscope(n: int) -> Solid:
    """A microscope with its arm, three lenses and a slide still on the stage; tubes in a wooden rack, a beaker, a notebook. In the
    second it lies as it was knocked over."""
    s = Solid('lab_microscope_set' + ('_b' if n else ''), dirt=.8)
    cream, black = 'enamel:#aaa793', 'plastic:#2d3335'

    def scope():
        s.box((-1.9, 0, -2.6), (1.9, .9, 3), black, {'up': lambda p: p.lift(p.box(1, 1, p.w - 1, p.h - 1, .3) * .04)}), s.cyl('y', (0, -.8), .9, .9, 1.5, black, sides=8, cap=lambda p: p.lay('#9fb0ac', p.disc(p.w / 2, p.h / 2, p.w * .3)))
        # the arm, bent like a neck
        arm = [(.9, 2.9), (3.2, 3.1), (5.6, 2.6), (7.6, 1.2), (8.6, -.2)]
        way = [np.array(v, float) / np.linalg.norm(v) for v in np.diff(np.array(arm), axis=0)]
        bend = [way[0], *[(u + v) / (1 + u @ v) for u, v in zip(way, way[1:])], way[-1]]      # its two edges, mitred
        P = lambda x, i, w: (x, arm[i][0] - bend[i][1] * .75 * w, arm[i][1] + bend[i][0] * .75 * w)
        for i in range(len(arm) - 1):
            j = i + 1
            s.quad([P(-.7, j, 1), P(-.7, i, 1), P(.7, i, 1), P(.7, j, 1)], cream), s.quad([P(.7, j, -1), P(.7, i, -1), P(-.7, i, -1), P(-.7, j, -1)], cream)
            s.quad([P(-.7, j, -1), P(-.7, i, -1), P(-.7, i, 1), P(-.7, j, 1)], cream), s.quad([P(.7, j, 1), P(.7, i, 1), P(.7, i, -1), P(.7, j, -1)], cream)
        s.box((-1.9, 3.3, -2.2), (1.9, 3.8, 2.4), black, {'up': lambda p: (p.lay('#b6c2bc', p.box(p.w * .1, p.h * .3, p.w * .9, p.h * .48, .1) * .85), p.lay('#8a5a58', p.disc(p.w * .5, p.h * .39, .8)))})
        s.box((1.9, 3.2, -.6), (2.5, 3.6, .6), 'chrome')
        s.cyl('x', (2.4, 2.9), .85, -1.5, 1.5, black, sides=8), s.cyl('x', (4.6, 2.9), .6, -1.3, 1.3, 'chrome', sides=8)
        s.cyl('y', (0, -.8), 1.15, 6.4, 7, 'chrome', sides=8), s.cyl('y', (0, -.8), .95, 7, 8.4, cream, sides=8)
        for a, h in ((90, 2.1), (210, 1.5), (330, 1.1)):
            q = math.radians(a)
            s.tube([(math.cos(q) * .6, 6.5, -.8 - math.sin(q) * .6), (math.cos(q) * .95, 6.5 - h, -.8 - math.sin(q) * .95)], .34, 'chrome' if a != 210 else 'brass')
        s.tube([(0, 8.1, -.4), (0, 9.4, .4), (0, 11.4, 2.3)], .72, cream, sides=6), s.tube([(0, 11.2, 2.11), (0, 12.1, 3.04)], .98, black, sides=6)
    if n == 0:
        with s.turned(('y', 14, (0, 0, 0)), move=(5.1, 0, 8.4)): scope()
    else:
        with s.turned(('z', 90, (0, 0, 0)), ('y', -163, (0, 0, 0)), move=(2.6, 1.96, 9.2)): scope()
    # tubes in their rack
    with s.turned(('y', -9, (0, 0, 0)), move=((9.2, 0, 6.8) if n == 0 else (3, 0, 4.7))):
        for y in (0, 2.2): s.box((-.4, y, -.8), (5, y + .4, .8), 'timber:#8a6a45', skip=('down',) if y == 0 else ())
        for x in (-.4, 4.6): s.box((x, .4, -.8), (x + .4, 2.2, .8), 'timber:#8a6a45', skip=('up', 'down'))
        for i, (c, f) in enumerate(((AMBER, .7), ('#6f8f7a', .45), ('#87453c', .6), ('#8b8f5c', .3), ('#5f7f86', .5))):
            if n and i in (1, 3): continue
            def glass(p, c=c, f=f): p.lay(tone('#93a7a4'), 1, .6), p.lay(tone(c), p.box(-9, p.h * (1 - f), 99, p.h, .15) * .95, .55), p.lift(p.every(p.w, .6, 'x', .5) * .12)
            s.cyl('y', (.4 + i * .98, 0), .36, .4, 3.7, 'plastic:#93a7a4', sides=5, on=glass, caps=(False, False)), s.cyl('y', (.4 + i * .98, 0), .42, 3.7, 4.2, ('plastic:cream', 'plastic:#4a5557')[i % 2], sides=5)
    if n == 0:                                                          # a beaker, dried out, and what was noted
        def ring_(p): p.lay(tone('#93a7a4'), 1, .6), p.lay(tone('#7a6a3a'), p.box(-9, p.h * .7, 99, p.h, .3) * .8, .5), p.lay('#c9d2cc', p.box(-9, 0, 99, .7, .1) * .7), [p.lay('#d3d8d2', p.box(p.w * 2.2, y, p.w * 2.7, y + .4, .1) * .8) for y in (1.6, 2.6, 3.6)]
        s.cyl('y', (11.6, 10.6), 1.35, 0, 2.7, 'plastic:#93a7a4', sides=8, on=ring_, cap=lambda p: (p.lay('#3b4543', p.disc(p.w / 2, p.h / 2, p.w / 2 - .7)), p.lay('#6a5c34', p.disc(p.w / 2, p.h / 2 + .4, p.w * .3) * .7)))
    with s.turned(('y', 18, (0, 0, 0)), move=((9.4, 0, 4.3) if n == 0 else (11, 0, 5.2))):
        s.box((-2.2, 0, -1.5), (2.2, .35, 1.5), 'paper', {'up': lambda p: (_print(p), p.lift(-p.box(p.w / 2 - .4, -1, p.w / 2 + .4, 99, .4) * .2))}, skip=('down',), loose=True), s.box((-2.4, 0, -1.65), (2.4, .12, 1.65), 'plastic:#4f5f6a', skip=('down',), loose=True)
        with s.turned(('y', 40, (0, 0, 0)), move=(.6, .52, .2)): s.box((-1.6, -.14, -.14), (1.6, .14, .14), 'plastic:#7f4a3e')
    return s


@makes('bio_specimen_tank')
def bio_specimen_tank(k):
    """Two blocks high: what is solid in one model, the glass and what stands in it in another that light goes through."""
    for state in ('on', 'off', 'broken'):
        inner, glass = _tank(state)
        tex, gtex = f'bio_specimen_tank_{state}', f'bio_specimen_tank_glass_{state}'
        k._bake(inner), k._bake(glass)
        k._png(f'textures/block/{tex}.png', inner), k._png(f'textures/block/{gtex}.png', glass)
        solid_, clear_ = inner.models(f'{k.ns}:block/{tex}', (1, 2, 1)), glass.models(f'{k.ns}:block/{gtex}', (1, 2, 1))
        for y, half in enumerate(('lower', 'upper')):
            glazed = {**clear_[0, y, 0], 'render_type': 'minecraft:translucent'}
            k.json(f'models/block/{tex.replace("tank_", f"tank_{half}_")}.json', {'parent': 'minecraft:block/block', 'loader': 'neoforge:composite', 'textures': {'particle': f'{k.ns}:block/{tex}'}, 'children': {'body': solid_[0, y, 0], 'glass': glazed}})
    k.state('bio_specimen_tank', {f'half={h},state={x}': f'bio_specimen_tank_{h}_{x}' for h in ('lower', 'upper') for x in ('on', 'off', 'broken')})
    whole, _ = _tank('on')
    ring = [(8 + 5.9 * math.cos(math.pi * (i + .5) / 4), 8 + 5.9 * math.sin(math.pi * (i + .5) / 4)) for i in range(9)]      # in the hand its glass is only a gleam
    for i, ((xa, za), (xb, zb)) in enumerate(zip(ring, ring[1:])): whole.quad([(xb, 26.5, zb), (xb, 5.6, zb), (xa, 5.6, za), (xa, 26.5, za)], 'glass', on=clear(i, .3), both=True)
    k.item('bio_specimen_tank', whole, None, 'bio_specimen_tank_item')
    k._png('textures/block/bio_specimen_tank_item.png', whole)
    for x in ('on', 'off', 'broken'): k.show(f'tank {x}', (f'bio_specimen_tank[facing=north,half=lower,state={x}]', 0, 0, 0), (f'bio_specimen_tank[facing=north,half=upper,state={x}]', 0, 1, 0))


def _soft(p, alpha) -> None:
    """Keeps a face as see-through as {@code alpha} says."""
    p.alpha[:] = alpha
    p.image = partial(Paint.image, p, hard=False)


def _tank(state: str) -> tuple[Solid, Solid]:
    """A glass cylinder as tall as a man on a ring of lamps; what floats in it is curled up like something asleep."""
    s = Solid(f'bio_specimen_tank_{state}', dirt=.9)
    on, broken = state == 'on', state == 'broken'
    coat, steel, c = 'enamel:#7f8a87', 'stainless', (8, 8)
    high, r = 27, 5.9

    # the foot: an eight-sided plinth, a board on it, what feeds it
    s.cyl('y', c, 7.7, 0, 1, 'plastic:dark', sides=8, caps=(False, True))
    s.cyl('y', c, 7.2, 1, 4.2, coat, sides=8, caps=(False, False), on=lambda p: (panel(p, 1.2, 1, p.w - 1.2, p.h - 1, None, .06), weep(p, (2, p.w - 2), p.h - 4, (2, 4), strength=.5)))
    s.cyl('y', c, 7.2, 4.2, 5.2, steel, sides=8, r2=6.5, caps=(False, True), cap=lambda p: p.lay('#5f5a34' if not broken else '#4a4a33', p.disc(p.w / 2, p.h / 2, p.w * .4, 2) * .6))
    s.cyl('y', c, 6.3, 5.2, 5.6, 'steel', sides=8, caps=(False, True))

    def board(p):
        dial(p, 3.4, p.h * .5, 2.2, 20 if on else -120, broken)
        for i, col in enumerate(('#8fd07a', '#d6c06a', '#b0483a')): lamp(p, 14.6, 1.8 + i * 2.1, col, .6, on and i < 2 or broken and i == 2)
        p.lay('#22282a', p.disc(11.4, p.h - 2, 1.2)), p.lift(p.disc(11, p.h - 2.4, .5) * .16)
    with s.turned(('x', 9, (8, 1.2, .9))):
        s.box((4, 1.1, .5), (12, 4.4, 1.8), 'enamel:#8d9690', {'north': board}, skip=('south',), detail=1.5)
        s.quad([(9.6, 4, .42), (9.6, 2.6, .42), (7, 2.6, .42), (7, 4, .42)], 'plastic:#101716', on=readout('07' if on else '--', '#8fc48a', on), detail=3, lit=12 if on else 0)
    s.cyl('x', (2.4, 13.4), 1.3, 2.4, 7, 'iron', sides=8), s.box((3, 1, 12.4), (6.4, 1.6, 14.6), 'iron', skip=('down',))      # the pump at its back
    for x, m, q in ((11.4, 'rubber', .5), (13, 'copper', .36), (4.4, 'rubber', .5)):
        s.tube([(x, 2.6, 13.6), (x, 3.4, 15.2), (x, 28.2, 15.2), (x, 29.4, 13.4)], q, m, ends=False)
    for y in (9.6, 22.4): s.box((3.4, y, 14.4), (13.8, y + .7, 15.8), 'zinc')
    s.tube([(2.4, 1.6, 6), (.8, .4, 4.6), (1, .25, 1.6), (3.4, .25, -.2)], .3, 'rubber', sides=3), s.tube([(13.8, 1.6, 5), (15.2, .4, 4), (15.4, .25, .6)], .22, 'plastic:#7f4a3e', sides=3)
    # its lamps
    hue = '#cfe6cf'
    s.cyl('y', c, 5.2, 5.6, 5.8, f'glow:{hue}' if on else 'plastic:#6d7a70', sides=8, caps=(False, True), cap=lambda p: p.lift(-p.disc(p.w / 2, p.h / 2, p.w * .3, 2) * .2), lit=15 if on else 0, shade=not on)
    # the head: a collar, a drum, pipes out of it
    s.cyl('y', c, 6.4, high - .6, high + .5, steel, sides=8, caps=(True, False), cap=lambda p: p.lay('#dfeedd' if on else '#4b5653', (p.disc(p.w / 2, p.h / 2, p.w * .36) - p.disc(p.w / 2, p.h / 2, p.w * .28)) * .9))
    s.cyl('y', c, 7.1, high + .5, 30.6, coat, sides=8, caps=(True, False), on=lambda p: (panel(p, 1.2, 1.2, p.w - 1.2, p.h - 1.4, None, .06), weep(p, (2, p.w - 2.4), 0, (2, 5), strength=.5)))
    s.cyl('y', c, 7.1, 30.6, 31.4, coat, sides=8, r2=6.2, on=partial(dust, much=.3), cap=lambda p: (dust(p, much=.5), bolts(p, p.w * .22, r=.7)))
    s.cyl('y', c, 2, 31.4, 32, 'steel', sides=8)
    # what floats in it
    skin = 'plastic:#747b6b'
    veins = lambda p, *_: (p.lay('#5b6459', step(np.abs(p.cloud(7, 'vein', octaves=3) - .5), .06, .01) * .5), p.lay('#6d5f58', p.patches(.2, 6, 'blotch', edge=.3) * .35))
    ring = lambda y, z, w, d, tilt=0, n=6: [(8 + w * math.cos(2 * math.pi * i / n + .52), y + math.sin(tilt) * d * math.sin(2 * math.pi * i / n + .52), z + math.cos(tilt) * d * math.sin(2 * math.pi * i / n + .52)) for i in range(n)]
    if not broken:
        glow_ = 5 if on else 0
        with s.turned(('y', -24, (8, 0, 8))):
            loft(s, [ring(9.8, 8.8, 1.3, 1.1), ring(11.4, 9.8, 2.1, 1.6, -.2), ring(13.8, 10.8, 1.6, 1.2), ring(16.4, 10.6, 2.5, 1.6, .3), ring(18.2, 9.4, 2.2, 1.2, .6), ring(18.9, 8.5, .9, .8, .8)], skin, on=veins)
            loft(s, [ring(17.4, 6.4, .9, .8, .5), ring(18.4, 6.8, 1.5, 1.6, .45), ring(20.4, 7.6, 1.75, 2.1, .35), ring(21.8, 8.3, 1.0, 1.2, .3)], skin, on=lambda p, k_, i: (veins(p), p.lay('#2b2f2b', p.disc(p.w * .5, p.h * .4, 1.1, .8) * .6) if k_ == 1 and i in (3, 4) else None))
            for w in (-1, 1):
                X = lambda x: 8 + w * x
                s.tube([(X(1.2), 11.0, 9.4), (X(1.6), 14.0, 5.4)], 1.1, skin, sides=6), s.tube([(X(1.6), 14.1, 5.3), (X(1.1), 9.4, 6.4)], .78, skin, sides=5), s.tube([(X(1.1), 9.4, 6.6), (X(.9), 7.8, 5)], .56, skin, sides=5)
                s.tube([(X(2.3), 17.0, 10), (X(3.1), 13.6, 8)], .72, skin, sides=5), s.tube([(X(3.1), 13.6, 8), (X(1.2), 13, 4.3)], .56, skin, sides=5), s.tube([(X(1.2), 13, 4.4), (X(-.2), 13.3, 3.7)], .5, skin)
            s.tube([(8, 17.8, 5), (8, 18.6, 4), (8.4, 22.4, 4.8), (8, 26.6, 7)], .3, 'rubber', ends=False), s.box((7.2, 17.4, 4.8), (8.8, 18.5, 5.8), 'rubber')
            s.tube([(8, 14.6, 11.8), (8.6, 17.4, 12.6), (8.2, 23, 11.4), (8, 26.6, 9.4)], .22, 'plastic:#7f4a3e', sides=3, ends=False), s.tube([(9.6, 16.4, 11.4), (11, 20, 11), (10.4, 26.6, 9)], .18, 'plastic:#8d9a94', sides=3, ends=False)
        s.tube([(8, 26.6, 10.6), (8, 20, 12.1)], .16, 'chrome', sides=3, ends=False)
    else:                                                               # a harness, and nothing in it
        s.tube([(8, 26.6, 8), (7.4, 21, 7.4), (8.6, 15.4, 8.6), (7.2, 11.8, 7.2)], .3, 'rubber', sides=3), s.tube([(9.6, 26.6, 9), (10.8, 19, 9.8), (10, 12.8, 8.4)], .2, 'plastic:#7f4a3e', sides=3), s.tube([(6.4, 26.6, 9), (5.6, 22, 9.4), (6.2, 18.4, 8.4)], .18, 'plastic:#8d9a94', sides=3)
        s.box((6.4, 10.4, 6.4), (8.2, 11.9, 8), 'rubber')
        for y in (16, 18.6): hoop(s, 'y', (8.2, y, 8.4), 2.2, .22, 'cloth:#4b5552', 8, 3)
        s.quad([(11, .06, -2.6), (3, .06, -3.2), (1.6, .06, 2.4), (12.6, .06, 2)][::-1], 'plastic:#5f6440', on=lambda p: p.cut(1 - step(np.hypot((p.x / p.w - .5) * 2, (p.y / p.h - .5) * 2) + (p.cloud(6, 'pool', octaves=3) - .5) * .7, .82, .8)))
        for i, q in enumerate((((6, 0), (4.4, -1.6), (7, -2)), ((10.6, -.6), (9.6, -2.4), (12, -1.8)), ((3, 1), (1.2, .4), (2.4, -.8)))): s.quad([(x, .17 + i * .05, z) for x, z in (*q, q[2])], 'plastic:#8fa6a4')

    # the glass
    g = Solid(f'bio_specimen_tank_glass_{state}', dirt=0, wear=0)
    level = 24.2 if not broken else 7.4
    at = [(8 + r * math.cos(2 * math.pi * (i + .5) / 8 - math.pi / 2), 8 + r * math.sin(2 * math.pi * (i + .5) / 8 - math.pi / 2)) for i in range(8)]

    def pane_(y1, i):
        def on_(p):
            y = y1 - p.y / 2
            wet = step(y, level + .1, level - .1)
            deep = np.clip((level - y) / (level - 5.6), 0, 1)           # brighter towards the lamps under it
            p.fill('#6f907a' if on else '#56695c', of='glass'), p.lay('#a3cfae', deep ** 3 * (.8 if on else 0)), p.lift((p.cloud(16, 'murk', i, octaves=3) - .5) * .1), p.lay('#a9c0b4', (1 - wet) * .9)
            a = np.where(wet > .5, (.42 if on else .58) + (p.cloud(16, 'murk', i, octaves=3) - .5) * .3, .15)
            slime = step(np.abs(y - level) + (p.cloud(5, 'slime', i, octaves=3) - .5) * .9, .5, .1)
            edge = np.maximum(p.box(-1, -9, .8, 999, .1), p.box(p.w - .8, -9, p.w + 1, 999, .1))
            gleam = p.box(p.w * .22, 3, p.w * .3, p.h - 3, .3) * (i % 8 in (0, 7)) * step(p.cloud(20, 'gleam', i, octaves=2), .4, .6)
            p.lay('#4f5b46', slime * .9), p.lay('#c9d8cf', np.maximum(gleam, edge * .5) * .8)
            r_ = p.rng('bubbles', i, y1)
            bub = np.zeros_like(p.x)
            if on:
                for _ in range(5): bub = np.maximum(bub, p.disc(r_.random() * p.w, r_.random() * p.h, .5 + .5 * r_.random(), .3))
                p.lay('#e3f0e4', bub * wet * .9)
            low_ = step(p.y / p.h, .6, 1) * (p.cloud(7, 'film', i, octaves=3)) * (y1 < 17)
            p.lay('#6d7358', low_ * .6)
            _soft(p, np.clip(np.maximum.reduce([a, slime * .75, edge * .42, gleam * .4, bub * wet * .8, a + low_ * .4]), 0, 1))
        return on_
    if not broken:
        for i in range(8):
            (xa, za), (xb, zb) = at[i], at[(i + 1) % 8]
            for y0, y1 in ((5.6, 16), (16, high - .5)): g.quad([(xb, y1, zb), (xb, y0, zb), (xa, y0, za), (xa, y1, za)], 'plastic:#8fb09a', on=pane_(y1, i), both=True, lit=6 if on else 0)
        top = [(8 + (x - 8) * .97, level, 8 + (z - 8) * .97) for x, z in at]
        for i in (1, 3, 5): g.quad([top[0], top[i + 2], top[i + 1], top[i]], 'plastic:#8fb09a', on=lambda p: (p.lay('#5f6f52', p.patches(.35, 6, 'scum', edge=.2) * .8), _soft(p, .5)), both=True)
    else:
        for i in range(8):                                              # what is left standing: whole panes behind, teeth in front
            (xa, za), (xb, zb) = at[i], at[(i + 1) % 8]
            if i in (3, 4, 5):
                for y0, y1 in ((5.6, 16), (16, high - .5)): g.quad([(xb, y1, zb), (xb, y0, zb), (xa, y0, za), (xa, y1, za)], 'plastic:#8fb09a', on=pane_(y1, i), both=True)
                continue
            rnd = np.random.default_rng(i + 5)
            for y, w in ((5.6, 1), (high - .5, -1)):
                cuts = [0, .22 + .2 * rnd.random(), .6 + .2 * rnd.random(), 1]
                for a, b in zip(cuts, cuts[1:]):
                    m, h = a + (b - a) * rnd.random(), (1.2 + 4.4 * rnd.random()) * (1 if w > 0 else .7)
                    P = lambda t, y_: (xa + (xb - xa) * t, y_, za + (zb - za) * t)
                    q = [P(m, y + w * h), P(a, y), P(b, y)]
                    [g.quad([q[0], u, v, v], 'plastic:#9fb8ae', on=lambda p: (p.lay('#d3dfd8', np.maximum(p.x < 1, p.y < 1) * .9), _soft(p, .62))) for u, v in ((q[1], q[2]), (q[2], q[1]))]
    return s, g


# --- Where one washes, waits and is wheeled away -------------------------------------------------------------------


@makes('scrub_sink')
def scrub_sink(k):
    """A steel trough where surgeons scrubbed: high back, a swan's neck, pedals for the knees, soap in its bracket; dry, a rust ring
    where it dripped. Two of them stand as one."""
    s = Solid('scrub_sink', along='x', dirt=.8)
    steel = 'stainless'
    ring = lambda p: (p.lay('#c7c6b6', step(p.cloud(9, 'lime', octaves=3) + (p.y / p.h - .5) * .7, .55, .8) * .55), p.lay(RUST, (p.disc(p.w / 2, p.h * .6, 3.4, 1) - p.disc(p.w / 2, p.h * .6, 2, .8)) * .6), p.lay('#1d2324', p.disc(p.w / 2, p.h * .6, 1.5)), weep(p, (p.w / 2,), 0, (p.h * .5, p.h * .6), (1.4, 2.4), strength=.6))
    x0, x1 = 1, 15
    # the trough: a rolled rim, four walls falling to the drain
    run(s, (0, 9.4, 2), (16, 10.4, 3.2), steel), run(s, (0, 9.4, 12.6), (16, 10.4, 14), steel, skip=('south',))
    for a, b in ((0, 1), (15, 16)): s.box((a, 9.4, 3.2), (b, 10.4, 12.6), steel, skip=('north', 'south', 'west', 'east'))
    for side, x in (('west', 0), ('east', 15)):
        with s.only(**{side: False}): s.box((x, 9.4, 3.2), (x + 1, 10.4, 12.6), steel, only=(side,))
    a, b, c, d, y = 1, 15, 3.2, 12.6, 6.2
    A, B, C, D = 2.4, 13.6, 4.8, 11.4
    s.quad([(A, y, C), (A, y, D), (B, y, D), (B, y, C)], steel, on=ring)
    wash = lambda p: weep(p, (p.w * .4, p.w * .6), 0, (3, 7), (2, 5), '#b9b6a4', .4)
    s.quad([(b, 10.4, d), (B, y, D), (A, y, D), (a, 10.4, d)], steel, on=lambda p: (wash(p), weep(p, (p.w / 2,), 2, (5, 8), (1.4, 2.6), strength=.6))), s.quad([(a, 10.4, c), (A, y, C), (B, y, C), (b, 10.4, c)], steel, on=wash)
    s.quad([(a, 10.4, d), (A, y, D), (A, y, C), (a, 10.4, c)], steel, on=wash), s.quad([(b, 10.4, c), (B, y, C), (B, y, D), (b, 10.4, d)], steel, on=wash)
    # its apron, falling back towards the wall
    run(s, (0, 5.4, 2.6), (16, 9.4, 13.4), steel, {'north': lambda p: (scratch(p, 6, 4, 16, 3.2), weep(p, (9, 24), 0, (3, 7), (1.6, 3), '#b9b6a4', .4), p.lift(-step(p.y, p.h - 2, p.h) * .1)), 'down': lambda p: p.lift(-.12), 'south': lambda p: (seam(p, p.w / 2, 0, p.w / 2, p.h, .6, .1), weep(p, (7, 23), 0, (3, 6), strength=.4))}, skip=('up',), hollow=True)
    # the high back
    run(s, (0, 9.4, 14), (16, 15.6, 15.4), steel, {'north': lambda p: (seam(p, 0, 2, p.w, 2, .6, .1), weep(p, (15,), 6, (4, 7), (1.5, 3), '#c3c2b2', .5)), 'up': partial(dust, much=.5)}), run(s, (0, 15.6, 13.7), (16, 16, 15.7), steel)
    # tap: a swan's neck from the back, a sensor's dark eye, a bracket for soap
    s.box((6.4, 11.4, 13.4), (9.6, 13.6, 14), 'chrome', {'north': lambda p: (p.lay('#1d2324', p.disc(p.w / 2, p.h * .6, 1.2)), p.lift(p.disc(p.w / 2 - .4, p.h * .6 - .5, .4) * .2))}, skip=('south',))
    s.tube([(8, 13.2, 13.5), (8, 15, 12.6), (8, 15.4, 10.8), (8, 14.6, 9.2), (8, 12.9, 8.6)], .55, 'chrome', sides=6)
    s.box((11.4, 11.6, 13.2), (13.8, 12, 14), 'chrome', skip=('south',)), flask(s, (12.6, 12, 12.9), '#7a6a3a', .95, 2.6, .35, cap='dark'), s.tube([(12.6, 14.4, 12.9), (12.6, 15, 12.9), (12.6, 14.9, 11.7)], .2, 'chrome', sides=3)
    s.box((2.2, 12.2, 13), (5, 14.8, 14), 'plastic:#a9a899', {'north': lambda p: (p.lay('#1d2324', p.box(1.2, p.h - 1.6, p.w - 1.2, p.h - .8, .1)), label(p, 1.2, .8, p.w - 1.2, 2.6, '#8d9a94', 'dark', 1))}, skip=('south',))
    s.quad([(4.4, 12.4, 12.94), (4.2, 11.4, 12.7), (3, 11.2, 12.7), (2.9, 12.4, 12.94)], 'paper', both=True)
    # below: trap, supply, the plates one pushed with a knee
    s.tube([(8, 5.4, 8), (8, 3, 8), (8, 2, 9.4), (8, 3, 11), (8, 4, 13), (8, 4, 16)], .7, 'chrome', ends=False), s.cyl('y', (8, 8), 1.1, 4.2, 5.4, 'chrome', sides=8)
    for x, m in ((4.6, 'copper'), (11.4, 'copper')): s.tube([(x, 5.4, 12.4), (x, 1.4, 12.4), (x, 1.4, 16)], .34, m, ends=False), s.cyl('x', (3.4, 12.4), .6, x - .7, x + .7, 'brass', sides=6)
    for x in (3.4, 9.6): s.tube([(x + 1.5, 5.4, 6), (x + 1.5, 4.4, 4.4)], .3, 'steel'), s.box((x, 2.8, 3.4), (x + 3, 5, 4.1), 'chrome', {'north': lambda p: (ribs_(p), scratch(p, 1, 1.4, 4, 2.4))})
    for side, x in (('west', .8), ('east', 14.2)):
        with s.only(**{side: False}): s.box((x, 0, 12), (x + 1, 5.4, 13), steel, skip=('up', 'down')), s.box((x, 0, 3.6), (x + 1, 5.4, 4.6), steel, skip=('up', 'down'))
    k.prop('scrub_sink', s)
    k.show('two sinks', *[('scrub_sink[facing=north]', x, 0, 0) for x in range(2)])


def ribs_(p) -> None:
    p.lift(-p.every(1.6, .7, 'y', .4) * .12)


@makes('xray_lightbox')
def xray_lightbox(k):
    k.states('xray_lightbox', {f'state={x}': _lightbox(x) for x in ('on', 'off', 'broken')})


def film(kind: str, lit: bool = True, seed: int = 0):
    """An exposed plate: ribs round a heart, or a hand."""
    def fn(p):
        w, h = p.w, p.h
        p.fill('#1c2a30' if lit else '#161c1f'), p.lift(step(np.hypot(p.x / w - .5, p.y / h - .5), .7, .2) * (.1 if lit else .03))
        bone = '#c9dbd8' if lit else '#6f7b7a'
        def soft(lines, wide, k): p.lay(bone, p.draw(lambda d, at: [d.line([at(*q) for q in ln], fill=255, width=max(2, round(wide * 4))) for ln in lines]) * k)
        if kind == 'chest':
            p.lay(bone, step(np.abs(p.x - w / 2), w * .36, w * .1) * step(np.abs(p.y - h * .52), h * .5, h * .2) * .18)
            soft([[(w / 2, h * .06), (w / 2, h * .95)]], .9, .8)
            for i in range(6):
                y = h * (.2 + i * .115)
                soft([[(w / 2 - math.sin(t) * w * (.3 + .02 * i), y + (1 - math.cos(t)) * h * .07) for t in np.linspace(.15, 2.2, 7)], [(w / 2 + math.sin(t) * w * (.3 + .02 * i), y + (1 - math.cos(t)) * h * .07) for t in np.linspace(.15, 2.2, 7)]], .5, .62)
            soft([[(w * .46, h * .15), (w * .14, h * .1)], [(w * .54, h * .15), (w * .86, h * .1)]], .6, .8)
            p.lay(bone, p.disc(w * .57, h * .62, w * .13, 1.4) * .45)
        else:
            m = (w * .52, h * .72)
            for x, y, n in ((.16, .5, 2), (.32, .16, 3), (.5, .1, 3), (.68, .16, 3), (.84, .34, 3)):
                q = [(m[0] + (w * x - m[0]) * t, m[1] + (h * y - m[1]) * t) for t in np.linspace(.22, 1, n + 2)]
                soft([[(a[0] + (b[0] - a[0]) * .12, a[1] + (b[1] - a[1]) * .12), (a[0] + (b[0] - a[0]) * .88, a[1] + (b[1] - a[1]) * .88)] for a, b in zip(q, q[1:])], .7, .85)
            p.lay(bone, p.disc(m[0], m[1] + .6, w * .13, .8) * .7), soft([[(w * .44, h * .84), (w * .42, h)], [(w * .6, h * .84), (w * .62, h)]], .9, .8)
        text(p, 'R' if kind == 'chest' else 'L', w - 2.6, 1, 2.6, bone, worn=0)
        p.lift(-(1 - p.box(.4, .4, w - .4, h - .4, .1)) * .12)
    return fn


def _lightbox(state: str) -> Solid:
    """A lamp behind milk glass on the wall, two films under its clip."""
    s = Solid(f'xray_lightbox_{state}', ground=False, dirt=.8)
    on, broken = state == 'on', state == 'broken'
    coat = 'enamel:#a5a798'
    x0, x1, y0, y1, f = .6, 15.4, 2.2, 14.6, 13.8
    s.box((x0, y0, 14.4), (x1, y1, 16), coat, on={'up': partial(dust, much=.5), 'side': lambda p: weep(p, (1.5,), 4, (4, 9), strength=.4) if p.w < 8 else None})
    for lo, hi in (((x0, y0, f), (x1, y0 + 1.6, 14.4)), ((x0, y1 - 1.4, f), (x1, y1, 14.4)), ((x0, y0 + 1.6, f), (x0 + .8, y1 - 1.4, 14.4)), ((x1 - .8, y0 + 1.6, f), (x1, y1 - 1.4, 14.4))):
        s.box(lo, hi, coat, skip=('south',), on={'north': (lambda p: (weep(p, (6, 21), 0, (1, 2.6), strength=.4), [panel(p, p.w - 7 + i * 2.6, .9, p.w - 5.4 + i * 2.6, 2.3, c, .12) for i, c in enumerate(('#5f7a55', '#87453c'))])) if lo[1] == y0 and hi[0] == x1 and lo[0] == x0 else None})
    s.box((x0 + .4, y1 - 2.1, 13.3), (x1 - .4, y1 - 1.3, 13.8), 'chrome', skip=('south',)), s.box((x0 + .4, y0 + 1.2, 13.4), (x1 - .4, y0 + 1.6, 13.8), 'chrome', skip=('south',))
    a, b, m = x0 + .8, x1 - .8, 8
    for i, (u, v) in enumerate(((m, b), (a, m))):
        live = on or broken and i == 0

        def milk(p, live=live, i=i):
            if live: p.fill('#e9eadb'), p.lift(-step(np.abs(p.y / p.h - .5), .25, .5) * .08), p.lay('#c9b98a', step(p.cloud(9, 'old', i, octaves=3), .6, .8) * .25)
            else: p.fill('#8f9791'), p.lift(np.clip(1 - np.abs(p.x + p.y - p.w) / 5, 0, 1) * .05), dust(p, much=.35)
            if broken and i == 1:
                cx, cy = p.w * .4, p.h * .5
                p.lay('#1d2425', step(np.hypot(p.x - cx, p.y - cy) + (p.cloud(4, 'hole', octaves=2) - .5) * 4, 3.4, 3))
                for q, n in ((.2, .6), (1.2, .7), (2.3, .5), (3.4, .5), (4.3, .7), (5.4, .6)): scratch(p, cx, cy, cx + math.cos(q) * p.w * n, cy + math.sin(q) * p.h * n, '#4a5552', .5, .8)
        s.quad([(v, y1 - 1.4, 14.1), (v, y0 + 1.6, 14.1), (u, y0 + 1.6, 14.1), (u, y1 - 1.4, 14.1)], 'glow:#e9eadb' if live else 'plastic:#8f9791', on=milk, lit=15 if live else 0, shade=not live)
    s.box((m - .2, y0 + 1.6, 13.9), (m + .2, y1 - 1.4, 14.1), coat, skip=('up', 'down', 'south'))
    glow_ = lambda live: dict(lit=13 if live else 0, shade=not live)
    s.quad([(14.2, 13, 13.6), (14, 5, 13.72), (8.7, 5, 13.72), (8.7, 13, 13.6)], 'plastic:#1c2a30', on=film('chest', on or broken), detail=3, **glow_(on or broken))
    if not broken: s.quad([(7.2, 12.9, 13.6), (7.2, 6.2, 13.72), (2.6, 6.2, 13.72), (2.6, 12.9, 13.6)], 'plastic:#1c2a30', on=film('hand', on), detail=3, **glow_(on))
    else:
        with s.turned(('z', -31, (6.8, 12.8, 0))): s.quad([(7.2, 12.9, 13.5), (7.2, 6.2, 13.3), (2.6, 6.2, 12.9), (2.6, 12.9, 13.4)], 'plastic:#1c2a30', on=film('hand', False), detail=3, both=True)
    s.tube([(13.6, 2.3, 15.2), (13.5, 1.2, 15.3), (12.6, .2, 15.6)], .2, 'rubber', sides=3)
    return s


@makes('waiting_bench')
def waiting_bench(k):
    """Two moulded seats to a block on one beam, feet and arms where the row ends: a teal gone pale, one replaced in beige, one
    cracked, one gone from its bracket, and on another somebody's paper."""
    s = Solid('waiting_bench', along='x', dirt=1)
    s.box((0, 4.4, 7.6), (16, 5.7, 9.2), 'zinc', skip=('west', 'east'), on={'side': lambda p: weep(p, (8, 24), 0, (2, 3), strength=.6)})

    def leg(x):
        s.box((x - .7, .8, 7.8), (x + .7, 4.4, 9), 'zinc', skip=('up', 'down')), s.tube([(x, .3, 3.6), (x, .8, 5), (x, .8, 11.6), (x, .3, 13)], .5, 'zinc'), [s.cyl('y', (x, z), .8, 0, .4, 'rubber', sides=6, caps=(False, True)) for z in (3.6, 13)]
    for side, x in (('west', 2.2), ('east', 13.8)):
        with s.only(**{side: False}): leg(x), s.box((0 if x < 8 else 15.7, 4.2, 7.4), (.3 if x < 8 else 16, 5.9, 9.4), 'plastic:dark')
        with s.only(**{side: False}):                                   # an arm at each end
            u = .55 if x < 8 else 15.45
            s.tube([(u, 5.2, 9.2), (u, 10.2, 9.8), (u, 10.4, 4.6)], .38, 'chrome'), s.box((u - .5, 10.4, 4.2), (u + .5, 11.1, 9.8), 'plastic:dark')
    with s.only(west=True, east=True, every=('x', 2)): leg(8)
    line = ((3.6, 6, 3.1, 0), (3.7, 7.2, 3.4, .4), (9.2, 6.4, 3.4, .9), (11.0, 7.6, 3.4, 1.1), (12.2, 11.6, 3.4, .8), (12.8, 14, 2.9, .3), (12.9, 14.7, 1.9, 0))
    def seat(x, colour, story=None):
        def pan(p): p.lift(np.clip(1 - np.hypot(p.x / p.w - .5, p.y / p.h - .5) * 1.6, 0, 1) * .05), stain(p, p.w * .5, p.h * .5, 4, GRIME, .3), scratch(p, 2, 4, 6, 7)
        def back(p):
            p.lay(DUST, step(p.y, p.h * .5, 0) * .15)
        def top(p):                                                     # a hair's breadth, from the edge down
            back(p)
            if story == 'crack':
                c = p.draw(lambda d, at: d.line([at(*q) for q in ((p.w * .7, -1), (p.w * .6, p.h * .4), (p.w * .66, p.h * .7), (p.w * .56, p.h + 1))], fill=255, width=2), .05)
                p.lift(-c * .2), p.lift(p.shift(c, .8, .2) * (1 - c) * .06)
        if story == 'gone':                                             # its bracket, two bolts, the shape of it in the dust
            s.box((x - 2, 5.7, 6.4), (x + 2, 6.1, 10.4), 'steel', on={'up': lambda p: (dust(p, much=.5), [bolt(p, u, v, .8, RUST) for u in (2, p.w - 2) for v in (2, p.h - 2)])}, skip=('down',))
            return
        s.box((x - 2, 5.5, 6.6), (x + 2, 6, 10), 'steel', skip=('up',))
        shell(s, x, line, colour, .5, (None, pan, None, back, top))
        if story == 'paper':
            s.quad([(x + 1.9, 7.05, 8.3), (x + 1.6, 7.25, 4.4), (x - 1.5, 7.35, 4.2), (x - 1.3, 7.1, 8.1)], 'paper', on=_print)
    teal, beige = 'plastic:#70827d', 'plastic:#848070'
    for w, (a, b) in enumerate((((teal, None), (teal, 'paper')), ((teal, None), (beige, None)), ((teal, 'crack'), (teal, None)), ((beige, None), (teal, 'gone')))):
        with s.only(every=('x', 4, w)): seat(4, *a), seat(12, *b)
    k.prop('waiting_bench', s)
    k.show('bench row', *[('waiting_bench[facing=north]', x, 0, 0) for x in range(5)])


@makes('wheelchair')
def wheelchair(k):
    looks(k, 'wheelchair', {'': [_chair(0), _chair(1)]})


def spokes(n: int = 10):
    """A wheel's wires, cut out: crossed as they are laced."""
    def fn(p):
        c, r = p.w / 2, p.w / 2
        m = p.draw(lambda d, at: [d.line([at(c + math.cos(a) * r * .14, c + math.sin(a) * r * .14), at(c + math.cos(a + w * .34) * r, c + math.sin(a + w * .34) * r)], fill=255, width=4) for i in range(n) for w in (-1, 1) for a in (2 * math.pi * i / n,)])
        p.cut(1 - step(np.maximum(m, p.disc(c, c, r * .18)), .35, .5))
    return fn


def _chair(n: int) -> Solid:
    """A folding wheelchair: two tall wheels with their push rims, small ones before them, dark vinyl hung in a pipe frame and
    sagging, a rest torn. In the second one foot plate is up and its back hangs loose."""
    s = Solid('wheelchair' + ('_b' if n else ''), dirt=.9)
    pipe, sling = 'chrome', 'vinyl:#3f4d55'
    cy, cz, r = 4.7, 9.2, 4.35
    for x, w in ((3.1, -1), (12.9, 1)):
        hoop(s, 'x', (x, cy, cz), r, .42, 'rubber', 12, 4), hoop(s, 'x', (x + w * .8, cy, cz), r * .86, .17, pipe, 10, 3)
        s.quad([(x, cy + r, cz - r), (x, cy - r, cz - r), (x, cy - r, cz + r), (x, cy + r, cz + r)], 'chrome', on=spokes(), both=True, detail=2)
        s.cyl('x', (cy, cz), .6, x - .5, x + .5, 'steel', sides=6)
        a = 4.3 if w < 0 else 11.7
        s.tube([(a, 1.7, 3.4), (a, 7.2, 3.9), (a, 7.4, 11.2), (a, 13.6, 11.8), (a, 14, 13.6)], .36, pipe), s.tube([(a, 3.2, 3.6), (a, 3.4, 10.6), (a, 7.4, 11.2)], .3, pipe, sides=3, ends=False)
        s.tube([(a, 14, 12.6), (a, 14.05, 14.4)], .55, 'rubber', sides=6)                  # what one pushes it by
        s.tube([(a, 7.3, 4.4), (a, 10.1, 4.6), (a, 10.2, 11.4)], .28, pipe, ends=False)
        torn = lambda p, w=w: (p.lay('#a08f5c', p.box(p.w * .1, p.h * .3, p.w * .9, p.h * .5, .4) * (p.cloud(3, 'tear', octaves=2) > .42)) if w > 0 else None)
        cushion(s, (a - .7, 10.4, 4.6), (a + .7, 11.3, 9.8), 'vinyl:#343d42', .3, {'up': torn})
        # a caster before each
        s.box((a - .5, 1.7, 2.9), (a + .5, 2.1, 4.1), 'steel'), s.box((a - .5, .7, 3.6), (a - .3, 1.7, 4.6), 'steel', skip=('up',)), s.box((a + .3, .7, 3.6), (a + .5, 1.7, 4.6), 'steel', skip=('up',)), s.cyl('x', (1, 4.4), 1, a - .26, a + .26, 'rubber', sides=8)
        # its foot: a hanger and a plate
        b = 5.4 if w < 0 else 10.6
        s.tube([(a, 6.4, 3.8), (a, 5.4, 2.4), (b - w * .4, 1.5, 1.4)], .32, pipe, sides=3, ends=False)
        if n and w > 0: s.box((b - w * .4 - .2, 1.3, .2), (b - w * .4 + .2, 3.9, 2.6), 'plastic:dark')
        else: s.box((min(b - w * 1.7, b + w * .6), 1.2, -.2), (max(b - w * 1.7, b + w * .6), 1.55, 2.4), 'plastic:dark', {'up': lambda p: p.lift(-p.every(1.6, .7, 'y') * .1)})
    for u, v in ((4.4, 11.6), (11.6, 4.4)): s.tube([(u, 3, 7.4 + (u > 8) * .7), (v, 7, 7.4 + (u > 8) * .7)], .34, 'steel', sides=3, ends=False)      # the cross it folds on
    # the seat and the back, hung between the pipes
    sag = lambda x: 7.5 - .95 * (1 - ((x - 8) / 3.7) ** 2)
    xs = (4.3, 6.2, 8, 9.8, 11.7)
    for a, b in zip(xs, xs[1:]):
        s.quad([(a, sag(a), 4.2), (a, sag(a), 11), (b, sag(b), 11), (b, sag(b), 4.2)], sling, on=lambda p, a=a: (p.lift(-p.box(-9, p.h - 2, 99, p.h - 1.4, .2) * .08), scratch(p, 1, 4, 3, 6, '#7f8a8c') if a == 6.2 else None), both=True)
        bow = lambda x: 11.7 + .7 * (1 - ((x - 8) / 3.7) ** 2)
        lo_a, lo_b = (8.2, 8.2) if not n else (8.2 + (a - 4.3) * .2, 8.2 + (b - 4.3) * .2)
        s.quad([(b, 13.5, bow(b)), (b, lo_b, bow(b) - .45), (a, lo_a, bow(a) - .45), (a, 13.5, bow(a))], sling, on=lambda p, a=a: (p.lift(-p.box(-9, 1.4, 99, 2, .2) * .1), p.lay('#7d8485', p.box(p.w * .2, p.h * .5, p.w * .5, p.h * .9, .5) * (p.cloud(3, 'split', octaves=2) > .55) * .7) if a == 9.8 else None), both=True)
    return s


@makes('wheeled_gurney')
def wheeled_gurney(k):
    looks(k, 'wheeled_gurney', {'': [_gurney(0), _gurney(1)]})


def _gurney(n: int) -> Solid:
    """A stretcher on wheels, longer than its block: a split black pad on a pipe frame, legs that cross and fold, oxygen on the tray
    beneath, straps let down. Its head part is propped up; or it lies flat, a sheet left on it."""
    s = Solid('wheeled_gurney' + ('_b' if n else ''), dirt=.9)
    pad, pipe, z0, z1 = 'vinyl:#33393c', 'chrome', -4.4, 20.4
    castors(s, (3, 13), (1.4, 14.6), 2.2)
    for x in (2.4, 13):
        s.box((x, 2.2, .6), (x + .7, 2.9, 15.4), 'zinc', skip=('down',))
        s.tube([(x + .35, 2.8, 1.2), (x + .35, 9.4, 13.6)], .4, 'zinc', ends=False), s.tube([(x + .35 + (.6 if x < 8 else -.6), 2.8, 14.8), (x + .35 + (.6 if x < 8 else -.6), 9.4, 2.4)], .4, 'zinc', ends=False)
        s.cyl('x', (6.1, 8), .55, x - .1, x + 1.05, 'steel', sides=6)
        s.tube([(x + .35, 9.5, z0 + 1), (x + .35, 9.5, z1 - 1)], .54, pipe, ends=False)
    for z in (1, 14.4): s.box((3.1, 2.3, z), (13, 2.8, z + .6), 'zinc', skip=('west', 'east', 'down'))
    s.box((3.1, 2.9, 2.6), (12.9, 3.2, 13.4), 'stainless', {'up': partial(dust, much=.4)}), [s.box((x, 3.2, 2.6), (x + .3, 3.9, 13.4), 'stainless', skip=('down',)) for x in (3.2, 12.3)]
    for z, w in ((z0 + 1, -1), (z1 - 1, 1)): s.tube([(2.75, 9.5, z), (3.6, 9.5, z + w), (12.4, 9.5, z + w), (13.25, 9.5, z)], .46, pipe, ends=False)
    s.cyl('z', (6, 4.6), 1.35, 3.4, 11.4, 'enamel:#5f7268', sides=8, on=lambda p: p.lay('#a9a797', p.box(-9, p.h * .16, 999, p.h * .3, .2) * .7, .6)), s.cyl('z', (6, 4.6), .5, 2.3, 3.4, 'brass', sides=6)
    with s.turned(('y', 9, (10, 0, 8))): s.box((8.6, 3.2, 5), (12, 4.6, 10), 'cloth:#5d6b66', {'up': lambda p: creases(p, 2, .8, 5)}, skip=('down',), loose=True)
    # the pad, in two parts
    def worn(p):
        relief(p, p.cloud(8, 'sat', octaves=2), .08, 1)
        for x, y, q in ((p.w * .7, p.h * .3, 1), (p.w * .28, p.h * .72, 2)):
            m = p.draw(lambda d, at: d.polygon([at(x - 1.4, y - 2.4), at(x + .8, y - 1), at(x + 1.4, y + 2.2), at(x - .4, y + .6)], fill=255))
            p.lay('#9c8c60', m), p.lift(-(p.shift(m, 0, -.7) * (1 - m)) * .1 + (p.shift(m, .4, .8) * (1 - m)) * .08)
        p.lift(-p.box(1.6, -9, 2.1, 999, .1) * .08 - p.box(p.w - 2.1, -9, p.w - 1.6, 999, .1) * .08), dust(p, much=.2)
    cut = 12
    cushion(s, (2, 10, z0 + .4), (14, 12, cut), pad, .6, {'up': worn}), s.box((3.4, 9.7, z0 + .8), (12.6, 10, cut), 'zinc', skip=('up',))
    with s.turned(*([('x', -33, (8, 10, cut + .2))] if n == 0 else [])):
        s.box((2.4, 9.6, cut + .2), (13.6, 10, z1 - .4), 'zinc', skip=('up',)), cushion(s, (2.2, 10, cut + .2), (13.8, 12, z1 - .4), pad, .6, {'up': lambda p: (relief(p, p.cloud(8, 'sat', octaves=2), .08, 1), p.lift(-p.box(1.6, -9, 2.1, 999, .1) * .08), dust(p, much=.2))})
    if n == 0:
        for x in (3.4, 12.6): s.tube([(x, 9.7, 15.4), (x, 13.4, 17.4)], .3, 'steel', ends=False)
    # straps
    def strap(p): p.lift(-p.every(1.4, .5, 'y') * .07), p.lay('#a5aba4', p.box(-1, p.h - 3, 99, p.h - 1.4, .1) * .8)
    for z, l, w in ((-.6, 5.6, 1), (8.6, 4.2, 1), (3.2, 5, -1)):
        x = 14.15 if w > 0 else 1.85
        q = [(x, 11.2, z + 1.4), (x + w * .5, 11.2 - l, z + 1.7), (x + w * .5, 11.2 - l, z + .1), (x, 11.2, z)]
        s.quad(q if w > 0 else q[::-1], 'cloth:#7a7358', on=strap, both=True)
    s.box((1.85, 12.02, 8.5), (14.15, 12.2, 10.1), 'cloth:#7a7358', on={'up': lambda p: (p.lift(-p.every(1.4, .5, 'x') * .07), p.lay('#a5aba4', p.box(p.w * .4, -1, p.w * .4 + 3, 99, .1) * .8))}, skip=('down',)) if n == 0 else None
    # a drip pole folded down along it, a rail for hands
    s.tube([(14.4, 9.6, z0 + 1.6), (14.4, 9.6, 6)], .24, pipe), s.tube([(1.6, 9.2, 2), (1.0, 8, 2.4), (1.0, 8, 9.6), (1.6, 9.2, 10)], .26, pipe, ends=False)
    if n:                                                               # a sheet dragged half off
        soft = lambda x, z: 12.3 + .5 * math.exp(-((z - 7) / 4) ** 2) + .12 * math.sin(z * .8 + x * .4)
        xs, zs = (1.6, 5, 8.6, 12, 14.4), (.4, 4, 8, 12.6, 17)
        field(s, xs, zs, soft, SHEET, lambda p, i, j: stain(p, p.w * .5, p.h * .5, 2.4, BLOOD, .45) if (i, j) == (1, 1) else None)
        hem = (3.4, 4.8, 3.9, 5.6, 7.4)
        for (a, b), (ha, hb) in zip(zip(zs, zs[1:]), zip(hem, hem[1:])):
            s.quad([(1.6, soft(1.6, a), a), (.9, ha, a), (.9, hb, b), (1.6, soft(1.6, b), b)], SHEET, both=True), s.quad([(14.4, soft(14.4, b), b), (14.9, 9.4 - ha * .2, b), (14.9, 9.6 - hb * .2, a), (14.4, soft(14.4, a), a)], SHEET, both=True)
        for z, w in ((zs[0], -1), (zs[-1], 1)):
            for a, b in zip(xs, xs[1:]):
                q = [(b, soft(b, z), z), (b, 10.6, z + w * .5), (a, 10.9, z + w * .5), (a, soft(a, z), z)]
                s.quad(q if w < 0 else q[::-1], SHEET, both=True) if w < 0 else s.quad([(a, soft(a, z), z), (a, 12.1, z + .4), (b, 12.1, z + .4), (b, soft(b, z), z)], SHEET, both=True)
    return s


@makes('body_bag')
def body_bag(k):
    looks(k, 'body_bag', {'': [_shroud(0), _shroud(1)]})


def _shroud(n: int) -> Solid:
    """A body in its bag: the head, the shoulders, the hands on the chest, the feet; a zip down its length, straps to carry it by, a
    label at the feet. The second lies a little bent and is not quite closed."""
    s = Solid('body_bag' + ('_b' if n else ''), dirt=.9)
    bag_ = 'vinyl:#474f4d' if n == 0 else 'vinyl:#3b4550'
    # along it: z, half its width, its height, how far it lies to a side
    line = ((-3.4, 2.4, .7, 0), (-2, 3.4, 2.5, 0), (.4, 3.5, 3.6, 0), (2.4, 3.6, 2.5, 0), (4.6, 5.3, 3.8, 0), (8.6, 5.4, 4.7, 0), (12, 4.8, 3.5, 0), (15.6, 4.5, 3.0, 0), (19, 3.9, 2.5, 0), (21, 3.7, 3.7, 0), (22.8, 3.2, 2.2, 0), (23.6, 2.6, .6, 0))
    bend = (lambda z: 0) if n == 0 else (lambda z: .9 * math.cos((z - 4) / 7) - .4)
    X = lambda z: 8 + bend(z)
    ring = lambda z, w, h: [(X(z) + w, .1, z), (X(z) + w * 1.03, h * .36, z), (X(z) + w * .66, h * .84, z), (X(z), h, z), (X(z) - w * .66, h * .84, z), (X(z) - w * 1.03, h * .36, z), (X(z) - w, .1, z)]
    def folds_(p, k_, i):
        relief(p, p.cloud(9, 'folds', octaves=2, stretch=2.2), .1, 1.2), p.lift((p.cloud(16, 'sheen', octaves=2) - .5) * .06), p.lay(DUST, p.cloud(14, 'dust', octaves=3) * (.26 if i in (1, 2, 3, 4) else .08))
        if i in (0, 5): p.lay(GRIME, step(p.y, p.h * .6, p.h) * .4)
    loft(s, [ring(*q[:3]) for q in line], bag_, on=folds_, skip=(6,), caps=(True, True))
    # the zip, a hand's breadth beside the ridge
    top = lambda i, t=.0: (X(line[i][0]) - line[i][1] * .3, line[i][2] * .945 + .1, line[i][0])
    teeth = lambda p: (p.lift(-p.every(1, .5, 'y') * .16), p.lay('#262d2e', p.box(-1, -1, .5, 999, .1) * .8), p.lay('#262d2e', p.box(p.w - .5, -1, p.w + 1, 999, .1) * .8))
    for i in range(1, len(line) - 2):
        a, b = np.array(top(i)), np.array(top(i + 1))
        if n and i in (2, 3):                                           # open here, and dark
            w = (.2, 1.0, .2)[i - 2], (.2, 1.0, .2)[i - 1]
            s.quad([(a[0] - w[0], a[1] + .06, a[2]), (b[0] - w[1], b[1] + .06, b[2]), (b[0] + w[1], b[1] + .06, b[2]), (a[0] + w[0], a[1] + .06, a[2])], 'plastic:#14191a')
            for v in (-1, 1): s.quad([(a[0] + v * w[0] - .22, a[1] + .14, a[2]), (b[0] + v * w[1] - .22, b[1] + .14, b[2]), (b[0] + v * w[1] + .22, b[1] + .14, b[2]), (a[0] + v * w[0] + .22, a[1] + .14, a[2])], 'zinc', on=teeth)
        else: s.quad([(a[0] - .45, a[1] + .02, a[2]), (b[0] - .45, b[1] + .02, b[2]), (b[0] + .45, b[1] + .16, b[2]), (a[0] + .45, a[1] + .16, a[2])], 'zinc', on=teeth, detail=1.5)
    q = top(1 if not n else 4)
    s.box((q[0] - .5, q[1] - .1, q[2] - .4), (q[0] + .5, q[1] + .5, q[2] + .5), 'chrome', skip=('down',)), s.quad([(q[0] - .3, q[1] + .5, q[2]), (q[0] - .9, q[1] + .1, q[2] + 1.8), (q[0] - .2, q[1] + .1, q[2] + 1.9), (q[0] + .3, q[1] + .5, q[2])], 'chrome', both=True)
    # straps: they come from under it and lie as they fell
    for i, z in enumerate((3.2, 11, 18.6)):
        w = np.interp(z, [q[0] for q in line], [q[1] for q in line])
        for v in (-1, 1):
            x, far = X(z) + v * w * 1.02, (1.7, 1.2, 2)[(i + (v > 0)) % 3]
            for a, b in (((x, 1.3, z - .4), (x + v * far, .3 + .1 * i, z + .3)), ((x + v * far, .3 + .1 * i, z + 2.3), (x, 1.3, z + 3))): s.quad([(a[0], a[1], a[2] - .5), (b[0], b[1], b[2] - .5), (b[0], b[1], b[2] + .5), (a[0], a[1], a[2] + .5)], 'cloth:#7a7358', on=lambda p: p.lift(-p.every(1.4, .5, 'y') * .08), both=True)
            s.quad([(x + v * far - .5, .34 + .1 * i, z - .2), (x + v * far - .5, .34 + .1 * i, z + 2.8), (x + v * far + .5, .34 + .1 * i, z + 2.8), (x + v * far + .5, .34 + .1 * i, z - .2)], 'cloth:#7a7358', on=lambda p: p.lift(-p.every(1.4, .5, 'y') * .08), both=True)
    # a tag on a wire at the feet, a printed label on the chest
    z = 21.4
    s.quad([(X(z) - 1, 3.72, z - .4), (X(z) - 3.6, 2.9, z + .2), (X(z) - 3.4, 2.7, z + 2.4), (X(z) - .8, 3.2, z + 1.8)], 'card', on=lambda p: (_print(p), p.lay('#26292b', p.disc(1.2, 1.2, .6))), both=True) if n else None
    s.quad([(X(6) + 1.2, 4.3, 5.2), (X(6) + 1.1, 4.9, 7.9), (X(6) + 3.4, 4.4, 7.9), (X(6) + 3.4, 3.88, 5.2)], 'paper', on=lambda p: (_print(p), p.lay('#7a3d34', p.box(-1, -1, 99, 1.2, .1) * .7))) if n == 0 else None
    return s
