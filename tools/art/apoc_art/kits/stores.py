"""Stores and weapons: crates, cases, cans and drums, pallets and what stands on them, racks for goods and for guns, the
armourer's bench. Most of them are searched all day, so each has more than one look, and what is in it shows where it is open.

Stencils on them carry no words: numbers, arrows, a glass, a cartridge.
"""
from __future__ import annotations

import math

import numpy as np

from .. import materials
from ..marks import *
from ..marks import runs as weep
from ..materials import DUST, GRIME, IRON, RUST, STEEL, tone
from ..solid import Mat, Patch, Solid
from ..surface import SS, Paint, Tone, noise, seed_of, step
from . import makes
from .barracks import Solid as Soft, bend, skin
from .barracks import solid as filled
from .barriers import Solid as Taut, loft
from .retail import carton, dust, looks, loop, run, slots, tin
from .signs import letters, worn

OLIVE, OLIVE2, SAND, DRAB = '#5d624e', '#696d56', '#968b6d', '#6f6f5c'
INK, PALE = '#262820', '#b9b59c'
BRASS, TIP = '#a48b4c', '#8f5b3f'
GREYWOOD = Tone('#3d362c', '#5b5142', '#7b6f5b', '#978a72', '#b0a48b')
OLDRUST = Tone('#33241d', '#4d3428', '#694935', '#856046', '#9d7a5d')
DULLMOSS = Tone('#2f3527', '#424a34', '#586045', '#707658', '#8b8f6e')
BARED = Tone('#2b2f30', '#3d4446', '#50585a', '#626b6a', '#767e77')      # steel where the paint is off: long dulled again


# --- What they are made of -----------------------------------------------------------------------------------------


def _worn_paint(colour: str) -> Paint:
    """Army paint on sheet steel: matt, rubbed in broad places, next to no blisters."""
    p = Paint(2, 2, 'mil', colour).fill(tone(colour), .5)
    p.lift((p.cloud(30, 'broad', octaves=2) - .5) * .075)
    p.lift((p.cloud(9, 'rub', octaves=3, stretch=1.6) - .5) * .045)
    p.lay('#9b9a86', p.patches(.22, 22, 'chalk', edge=.5) * .2)
    r = p.rng('scratch')
    lines = [(r.random() * p.w, r.random() * p.h, r.normal(0, .5), 2 + r.random() * 8) for _ in range(14)]
    p.lift(p.draw(lambda d, at: [d.line([at(x, y), at(x + np.cos(a) * n, y + np.sin(a) * n)], fill=255, width=1) for x, y, a, n in lines], .1) * .07)
    p.lay(OLDRUST, p.patches(.03, 7, 'blister', edge=.14) * .35, .6)
    return p


def _moulded(colour: str) -> Paint:
    """Moulded plastic that has been dragged about: scuffed pale, never shiny."""
    p = Paint(2, 2, 'poly', colour).fill(tone(colour), .5)
    p.lift((p.cloud(26, 'broad', octaves=2) - .5) * .06)
    p.lay('#a7a596', p.patches(.2, 16, 'scuff', edge=.5, octaves=5) * .2)
    p.lift((p.cloud(3, 'grain', octaves=2) - .5) * .02)
    return p


def _board(colour: Tone, key: str, along: str = 'x') -> Paint:
    return materials._wood(colour, key, along, board=64)


def _film() -> Paint:
    """Stretch wrap over cartons: passes of film one over the other, creased, milky with age."""
    p = materials._card('wrapped')
    p.lift(-.05)
    n = p.cloud(5, 'pull', octaves=3, stretch=.35)
    p.lay('#bcc3bc', .3 + .3 * n)
    slant = p.y + (p.cloud(30, 'lean', octaves=2) - .5) * 7
    k = (slant % 10.7) / 10.7
    p.lift((step(k, .1, 0) * .09 - step(k, .9, 1) * .05))
    r = p.rng('crease')
    lines = [(r.random() * p.w, r.random() * p.h, r.normal(0, .3), 5 + r.random() * 16) for _ in range(34)]
    p.lift(p.draw(lambda d, at: [d.line([at(x, y), at(x + np.cos(a) * n, y + np.sin(a) * n)], fill=255, width=2) for x, y, a, n in lines], .15) * .13)
    return p


def _tarp(colour: str) -> Paint:
    """A plastic sheet left out for years: gone pale and streaky, creased where it was folded once."""
    p = Paint(2, 2, 'tarp', colour).fill(tone(colour), .5)
    p.lift((p.cloud(13, 'fold', octaves=4, stretch=2) - .5) * .15)
    p.lay('#aab2ae', p.patches(.35, 18, 'chalk', edge=.7) * .16)
    p.lift(np.maximum(p.every(32, .8, 'x', 5), p.every(32, .8, 'y', 13)) * -.05)
    p.lift(np.maximum(p.every(32, .7, 'x', 5.9), p.every(32, .7, 'y', 13.9)) * .05)
    p.lay(GRIME, p.runs('rain', count=9, length=(9, 34), width=(1, 4)) * .22, .8)
    return p


def _rope() -> Paint:
    p = Paint(1, 1, 'rope').fill(tone('#94866a'), .5)
    p.lift(np.sin((p.x + p.y * .8) * 1.9) * .06)
    return p


for _name, _along in (('bare', 'x'), ('bare_up', 'y')):
    materials.PLAIN.setdefault(_name, lambda n=_name, a=_along: Mat(lambda: _board(GREYWOOD, n, a), edge=.07, grime=.45))
for _name, _along in (('board', 'x'), ('board_up', 'y')):               # painted wood, the paint gone at its edges
    materials.FAMILIES.setdefault(_name, lambda c, n=_name, a=_along: Mat(lambda: _board(tone(c, .8), n + c, a), edge=.05, chip=Tone('#3d362c', '#51483b', '#675d4c', '#7b705c', '#8d8169'), chips=.3, grime=.45))
materials.PLAIN.setdefault('sheathing', lambda: Mat(lambda: _board(Tone('#584f42', '#756c5c', '#918671', '#a89d87', '#beb59f'), 'sheathing'), edge=.05, grime=.5))
materials.PLAIN.setdefault('wrap', lambda: Mat(_film, edge=.05, grime=.3, ao=.5))
materials.PLAIN.setdefault('hemp', lambda: Mat(_rope, edge=0, grime=.4))
materials.PLAIN.setdefault('alu', lambda: Mat(lambda: materials._steel(Tone('#4b5354', '#6d7575', '#8e9592', '#a9ada7', '#c3c5bc'), 'alu', .5, 0), edge=.07, grime=.5))
materials.FAMILIES.setdefault('thin', lambda c: Mat(lambda: _worn_paint(c), edge=.07, chip=BARED, chips=.05, grime=.5))      # the same on narrow parts, which are all edge
materials.FAMILIES.setdefault('mil', lambda c: Mat(lambda: _worn_paint(c), edge=.07, chip=BARED, chips=.2, grime=.5))
materials.FAMILIES.setdefault('poly', lambda c: Mat(lambda: _moulded(c), edge=.085, grime=.45))
materials.FAMILIES.setdefault('sheeting', lambda c: Mat(lambda: _tarp(c), edge=.05, grime=.4))


# --- Marks ---------------------------------------------------------------------------------------------------------


def left(p) -> float:
    """How far along an unrolled side this strip begins."""
    return getattr(p, 'left', 0)


def mark(p, kind: str, x: float, y: float, h: float, ink=INK, worn: float = .22, strength: float = .82) -> None:
    """A stencilled picture {@code h} texels high, its top at y and its middle at x."""
    k, o = h / 10, left(p)
    poly = lambda *q: p.draw(lambda d, at: d.polygon([at(x - o + a * k, y + b * k) for a, b in q], fill=255))
    box = lambda a, b, c, d: p.box(x + a * k, y + b * k, x + c * k, y + d * k, .15)
    if kind == 'up':                                                    # this way up
        m = np.maximum.reduce([poly((-3.6 + i, 3.6), (-1.9 + i, 0), (-.2 + i, 3.6)) for i in (0, 3.8)] + [box(-2.5 + i, 3.4, -1.3 + i, 7.6) for i in (0, 3.8)] + [box(-4, 8.8, 4, 10)])
    elif kind == 'glass':                                               # breaks
        m = np.maximum.reduce([poly((-2.8, 0), (2.8, 0), (1.7, 5.2), (-1.7, 5.2)), box(-.5, 5, .5, 8.8), box(-2.3, 8.7, 2.3, 10)])
    elif kind == 'rain':                                                # keep dry
        m = np.maximum.reduce([poly((-4, 4.6), (-2.8, 1.8), (0, .4), (2.8, 1.8), (4, 4.6)), box(-.45, 4, .45, 9), box(.4, 8.6, 1.8, 9.6), box(1.2, 7.4, 2, 9.6)])
    elif kind == 'round':                                               # a cartridge
        m = np.maximum.reduce([box(-1.4, 3.9, 1.4, 8.7), box(-1.7, 9.1, 1.7, 10), poly((-1, 3.5), (-1, 2), (0, 0), (1, 2), (1, 3.5))])
    elif kind == 'rounds':
        m = np.maximum.reduce([q for i in (-3.6, 0, 3.6) for q in (box(-1.2 + i, 3.9, 1.2 + i, 8.7), box(-1.4 + i, 9.1, 1.4 + i, 10), poly((-.85 + i, 3.5), (-.85 + i, 2), (i, 0), (.85 + i, 2), (.85 + i, 3.5)))])
    elif kind == 'flame':
        m = poly((0, 0), (1.6, 2.6), (3.2, 4.8), (3.3, 7.2), (1.8, 9.5), (-1.8, 9.5), (-3.3, 7.2), (-3, 5), (-1.6, 5.6), (-1.2, 3))
        if h > 12: m = m * (1 - poly((.2, 5.4), (1.4, 7.4), (.9, 9.2), (-.9, 9.2), (-1.4, 7.6)))
    elif kind == 'drop':
        m = poly((0, 0), (2.6, 5), (3, 7.2), (1.8, 9.4), (0, 10), (-1.8, 9.4), (-3, 7.2), (-2.6, 5))
    elif kind == 'meal':                                                # fork and knife
        m = np.maximum.reduce([box(-2.4, 4, -1.4, 10)] + [box(-3.1 + i, 0, -2.6 + i, 4) for i in (0, .95, 1.9)] + [box(-3.1, 3.4, -.7, 4.6), box(1.4, 5, 2.4, 10), poly((1.4, 5.4), (1.4, 0), (2.9, 1.6), (2.9, 5.4))])
    elif kind == 'lock':
        m = np.maximum.reduce([box(-3, 4.4, 3, 10), (p.disc(x, y + 3.4 * k, 2.6 * k) - p.disc(x, y + 3.4 * k, 1.5 * k)) * (p.y < y + 4.6 * k)]) * (1 - p.disc(x, y + 7 * k, .8 * k))
    elif kind == 'gun':                                                 # a rifle, its muzzle to the left; long
        m = np.maximum.reduce([box(-9.5, 2.2, 2, 3.6), box(-6, 1.6, 6, 4.8), poly((5.6, 2), (10.6, 2.6), (10.6, 7), (6.6, 4.8)), poly((-1, 4.6), (1.8, 4.6), (.4, 10), (-2.2, 9.6)), poly((3.4, 4.6), (5, 4.6), (6, 8.4), (4.4, 8.4)), box(-7.6, .4, -6.8, 2.4)])
    elif kind == 'gear':
        a = np.arctan2(p.y - y - 5 * k, p.x - x)
        m = step(np.hypot(p.x - x, p.y - y - 5 * k), (4.3 + .8 * np.sign(np.sin(a * 8))) * k + .2, (4.3 + .8 * np.sign(np.sin(a * 8))) * k - .2) * (1 - p.disc(x, y + 5 * k, 1.8 * k))
    else:                                                               # print too small to read
        m = np.maximum.reduce([box(-5, a, -5 + n, a + 1.3) for a, n in ((0, 8), (2.7, 10), (5.4, 6.4), (8.1, 9))])
    p.lay(tone(ink), m * strength * (1 - step(p.cloud(5, 'stencil', kind, x, y, octaves=3), 1 - worn, 1 - worn + .12) * .85), .5)


def unit(p) -> float:
    """Texels to half a sixteenth: 1 on most faces, 2 where a face is painted twice as fine."""
    return getattr(p, 'k', 2) / 2


def boards(p, n: float, across: str = 'y', key='', tint: float = .05, gap: float = .8, deep: float = .14) -> None:
    """The face as {@code n} boards, each its own shade, a gap between."""
    size, at = (p.h, p.y) if across == 'y' else (p.w, p.x)
    w = size / n
    g = p.rng('boards', key).random(int(n) + 2)
    p.lift((g[np.clip((at / w).astype(int), 0, int(n) + 1)] - .5) * tint * 2)
    for i in range(1, math.ceil(n)):
        a = i * w
        seam(p, *((0, a, p.w, a) if across == 'y' else (a, 0, a, p.h)), gap * unit(p), deep)


def nails(p, at, r: float = .55, bleed: float = .5) -> None:
    """Nail heads, each with the rust it has wept."""
    u = unit(p)
    for x, y in at:
        bolt(p, x, y, r * u, '#4c4038')
    if bleed:
        weep(p, [x for x, _ in at], [y for _, y in at], (2 * u, 6 * u), (.7 * u, 1.3 * u), OLDRUST, bleed)


def grain(p) -> None:
    """The sawn end of a board."""
    p.lift(-.05)
    p.lift(np.sin(np.hypot(p.x - p.w * .4, (p.y - p.h * 1.9)) * 2.4) * .05)


def wide(p, cell: float, *key, stretch: float = 1.0, octaves: int = 4) -> np.ndarray:
    """Noise that goes on round a round thing from strip to strip."""
    n = max(1, round(getattr(p, 'around', p.w) / p.w))
    return noise(p.H, p.W * n, cell * SS, 'wide', *key, octaves=octaves, stretch=stretch)[:, p.W * round(left(p) / p.w):][:, :p.W]


def moss(p, where, much: float = .5, cell: float = 6) -> None:
    n = p.cloud(cell, 'moss', octaves=5, rough=.6)
    f = np.clip(where, 0, 1) * .75 + n * .5
    p.lay('#6b6b4f', step(f, 1.0 - much * .5, 1.2 - much * .5) * .4)
    p.lay(DULLMOSS, step(f, 1.12 - much * .5, 1.24 - much * .5) * .6, np.clip(.3 + (p.cloud(3, 'moss2', octaves=3) - .5) * .7, 0, 1))


def lines(p, x: float, y: float, w: float, n: int = 3, pitch: float = 2, ink=INK, strength: float = .6, thick: float = .8) -> None:
    """Rows of print."""
    r = p.rng('lines', x, y)
    for i in range(n):
        p.lay(tone(ink), p.box(x, y + i * pitch, x + w * (.55 + .45 * r.random()), y + i * pitch + thick, .15) * strength, .45)


# --- Pieces --------------------------------------------------------------------------------------------------------


def tub(s: Solid, lo, hi, t: float, m, inside: float, on=None, fill=None, floor=None, skip=('down',), rim=None, **kw) -> None:
    """An open box: four walls {@code t} thick and what lies in it, seen from above at the height {@code inside}."""
    (x0, y0, z0), (x1, y1, z1) = lo, hi
    on = on or {}
    s.box((x0, y0, z0), (x1, y1, z0 + t), m, {'north': on.get('north') or on.get('side'), 'south': on.get('inner'), 'up': rim, 'side': None}, skip=skip, **kw)
    s.box((x0, y0, z1 - t), (x1, y1, z1), m, {'south': on.get('south') or on.get('side'), 'north': on.get('inner'), 'up': rim}, skip=skip, **kw)
    s.box((x0, y0, z0 + t), (x0 + t, y1, z1 - t), m, {'west': on.get('west') or on.get('side'), 'east': on.get('inner'), 'up': rim}, skip=(*skip, 'north', 'south'), **kw)
    s.box((x1 - t, y0, z0 + t), (x1, y1, z1 - t), m, {'east': on.get('east') or on.get('side'), 'west': on.get('inner'), 'up': rim}, skip=(*skip, 'north', 'south'), **kw)
    s.box((x0 + t, y0, z0 + t), (x1 - t, inside, z1 - t), floor or m, {'up': fill}, only=('up',), **kw)


def clip(s: Solid, x: float, y0: float, y1: float, z: float, w: float = 1.4, m: str = 'steel', open_: bool = False) -> None:
    """A toggle latch on a north side at z: its plate below, the hasp over the joint."""
    slot = lambda p: p.lift(-p.box(p.w * .3, p.h * .6, p.w * .7, p.h * .85, .2) * .1)
    if open_:
        s.box((x - w / 2, y0, z - .3), (x + w / 2, y0 + (y1 - y0) * .6, z), m, {'north': slot}, skip=('south', 'down'))
        s.quad([(x + w * .34, y0 + (y1 - y0) * .5, z - .45), (x + w * .34, y0 - (y1 - y0) * .3, z - 1.0), (x - w * .34, y0 - (y1 - y0) * .3, z - 1.0), (x - w * .34, y0 + (y1 - y0) * .5, z - .45)], m, both=True)
    else:
        s.box((x - w / 2, y0, z - .3), (x + w / 2, y1 - .5, z), m, {'north': slot}, skip=('south', 'up'))
        s.box((x - w * .34, y0 + (y1 - y0) * .35, z - .55), (x + w * .34, y1, z), m, skip=('south',))


def bail(s: Solid, side: str, x: float, y: float, z: float, wide_: float = 4, drop: float = 1.6, r: float = .28, m: str = 'steel', out: float = .62) -> None:
    """A carrying handle that hangs on a west or east side."""
    o = -1 if side == 'west' else 1
    a, b = z - wide_ / 2, z + wide_ / 2
    s.tube([(x - o * .2, y, a), (x + o * out, y - drop, a + .5), (x + o * out, y - drop, b - .5), (x - o * .2, y, b)], r, m, sides=4, ends=False)


def rope_loop(s: Solid, side: str, x: float, y: float, z: float, wide_: float = 3, drop: float = 1.7, r: float = .36) -> None:
    """A rope handle that hangs from a cleat."""
    o = -1 if side == 'west' else 1
    a, b = z - wide_ / 2, z + wide_ / 2
    s.tube([(x, y, a), (x + o * .6, y - drop * .75, a + .35), (x + o * .66, y - drop, z), (x + o * .6, y - drop * .75, b - .35), (x, y, b)], r, 'hemp', sides=3, ends=False)


def strap(s: Solid, points, w: float, m: str, across: str = 'x') -> None:
    """Webbing or a band laid along the points, {@code w} wide across."""
    e = np.array([w if across == a else 0 for a in 'xyz'], float)
    hem = lambda p: p.lift(-np.maximum(p.box(-9, -1, p.w + 9, .6, .2), p.box(-9, p.h - .6, p.w + 9, p.h + 1, .2)) * .08)
    q = [np.array(p, float) for p in points]
    for a, b in zip(q, q[1:]): s.quad([tuple(a), tuple(a + e), tuple(b + e), tuple(b)][::-1], m, hem, both=True)


def sheet(s: Solid, q, m: str, on=None) -> None:
    """A free face of four corners in one plane, whatever its shape: top left, bottom left, bottom right, top right. (Solid.quad
    wants the first corner to be a wide one: what lies beyond its two sides is not drawn.)"""
    q = [np.array(c, float) for c in q]
    n = np.cross(q[1] - q[0], q[3] - q[0])
    n = n / np.linalg.norm(n)
    u = (q[3] - q[0]) / np.linalg.norm(q[3] - q[0])
    v = np.cross(u, n) * -1
    v = v if (q[1] - q[0]) @ v > 0 else -v
    a, b = np.array([(c - q[0]) @ u for c in q]), np.array([(c - q[0]) @ v for c in q])
    w, h = np.ptp(a), np.ptp(b)
    s.patches.append(Patch(q[0] + u * a.min() + v * b.min(), u * w, v * h, n, m, on, -1, -1, '', [((x - a.min()) / w, (y - b.min()) / h) for x, y in zip(a, b)], name='sheet', cond=s.conds[-1]))


def turned(p, fn) -> None:
    """Paints a lid so that it is read from the front (north)."""
    p.lab = p.lab[::-1, ::-1].copy()
    fn(p)
    p.lab = p.lab[::-1, ::-1].copy()


def rounds(p, pitch: float = 2.6, r: float = 1.0, gone: float = .12) -> None:
    """A layer of cartridges seen from their tips, some taken."""
    p.fill(tone('#1c1f1d'), .4)
    g = p.rng('rounds')
    for y in np.arange(pitch * .6, p.h - .4, pitch):
        for x in np.arange(pitch * .6 + (round(y / pitch) % 2) * pitch * .5, p.w - .4, pitch):
            if g.random() < gone: continue
            p.lay(tone(BRASS), p.disc(x, y, r, .4), .5 + .2 * (g.random() - .5))
            p.lay(tone(TIP), p.disc(x - .1, y - .1, r * .5, .4), .62)


def chest(s: Solid, at, size, m: str, turn: float = 0, front=None, end=None, top=None, lid: str = 'on', ropes: bool = True, latches=(-.24, .24), cleat: float = .33, seed: int = 0,
          inside=None, lid_h: float = 1.2, back: bool = True) -> None:
    """A wooden ammunition box, its middle at the foot: boards, cross pieces nailed on near its ends, rope handles, wire latches.
    {@code front} paints its north side at twice the fineness. {@code lid}: on, slid (askew, what is in it shows) or off."""
    x, y, z = at
    w, h, d = size
    b = h - lid_h
    c = w * cleat
    up = lambda p: (boards(p, 2, 'y', (seed, 'lid')), top(p) if top else None, dust(p, much=.3))

    def face(fn):
        return lambda p: (boards(p, 2, 'y', seed), fn(p) if fn else None)
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        if lid == 'on':
            s.box((-w / 2, 0, -d / 2), (w / 2, b, d / 2), m, {'south': face(None), 'west': face(end), 'east': face(end)}, only=('west', 'east', *(('south',) if back else ())), loose=True)
        else:
            tub(s, (-w / 2, 0, -d / 2), (w / 2, b, d / 2), .7, m, b - 1.3, {'north': face(front), 'side': face(end), 'inner': lambda p: p.lift(-.05)}, inside or rounds, 'card')
        if lid == 'on':
            s.box((-w / 2, 0, -d / 2), (w / 2, b, d / 2), m, {'north': face(front)}, only=('north',), loose=True, detail=2 if front else 1)
        for q in (-c, c):
            for o in ((-1, 1) if back else (-1,)):
                f = 'north' if o < 0 else 'south'
                s.box((q - .75, .25, min(o * d / 2, o * (d / 2 + .35))), (q + .75, b, max(o * d / 2, o * (d / 2 + .35))), m, {f: lambda p: nails(p, [(p.w / 2, 1.6), (p.w / 2, p.h - 1.8)], .5)}, skip=('south' if o < 0 else 'north', 'down'), loose=True)
        if ropes:
            for side, o in (('west', -1), ('east', 1)):
                q = w / 2
                s.box((min(o * q, o * (q + .45)), b * .5, -d * .3), (max(o * q, o * (q + .45)), b * .5 + 1.4, d * .3), m, skip=('west' if o > 0 else 'east',), loose=True)
                rope_loop(s, side, o * (q + .2), b * .5 + .5, 0, d * .38, b * .36)
        with s.turned(*([] if lid == 'on' else [('y', 13, (0, 0, 0)), ('z', 2.5, (0, 0, 0))]), move=(0, b, 0) if lid == 'on' else (1.0, b + .12, d * .3)):
            if lid in ('on', 'slid'):
                s.box((-w / 2 - .2, 0, -d / 2 - .2), (w / 2 + .2, lid_h - .35, d / 2 + .2), m, {'up': up}, skip=('down',) if lid == 'on' else (), loose=True)
                for q in (-c, c):
                    s.box((q - .75, lid_h - .35, -d / 2 - .1), (q + .75, lid_h, d / 2 + .1), m, {'up': lambda p: (nails(p, [(p.w / 2, 2), (p.w / 2, p.h - 2)], .5, 0), dust(p, much=.3))}, skip=('down',), loose=True)
        for q in latches:
            clip(s, q * w, b - 1.5, b + (.75 if lid == 'on' else .1), -d / 2 - (.2 if lid == 'on' else 0), 1.0, 'iron', lid != 'on')


def ammo_can(s: Solid, at, turn: float = 0, m: str = f'mil:{OLIVE}', size=(3.7, 5.7, 7.3), band: str | None = '#a08a44', kind: str = 'rounds', number: str = '', lid: bool = True, handle: bool = True) -> None:
    """A steel ammunition can, its latch to the north; {@code lid} False: open, the lid thrown back on its hinge."""
    x, y, z = at
    w, h, d = size
    h += round(x * 9 + z * 5) % 5 * .075                               # no two lids quite in one plane

    def side(p):
        u = unit(p)
        panel(p, 2.2 * u, 2 * u, p.w - 2.2 * u, p.h - 1.6 * u, up=-.05)
        if kind: mark(p, kind, p.w * .36, p.h * .24, p.h * .44, band or PALE)
        if number: text(p, number, p.w * .84, p.h * .24, 5.4 * u, band or PALE, anchor='right', worn=.2)
        lines(p, p.w * .22, p.h * .78, p.w * .5, 1, ink=band or PALE, thick=.8 * u)
        weep(p, (p.w * .2, p.w * .8), 0, (3 * u, 7 * u), (.8 * u, 2 * u), strength=.35)

    def front(p):
        if band: p.lay(tone(band), p.box(-1, p.h - 4.2, p.w + 1, p.h - 2.4, .2) * .7 * (1 - step(p.cloud(4, 'b', octaves=2), .7, .8) * .8), .5)
    b = h - 1.1
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        if lid:
            s.box((-w / 2, 0, -d / 2), (w / 2, b, d / 2), m, {'west': side, 'east': side}, only=('west', 'east'), loose=True, detail=2)
            s.box((-w / 2, 0, -d / 2), (w / 2, b, d / 2), m, front, only=('north', 'south'), loose=True)
            s.box((-w / 2 - .14, b, -d / 2 - .14), (w / 2 + .14, h, d / 2 + .14), m, {'up': lambda p: (panel(p, 1.4, 1.8, p.w - 1.4, p.h - 1.8, up=.05), dust(p, much=.4))}, skip=('down',), loose=True)
            if handle: s.box((-.55, h, -1.7), (.55, h + .3, 1.7), 'iron', {'up': lambda p: p.lift(-p.box(.6, 2, p.w - .6, p.h - 2, .3) * .1)}, skip=('down',))
            s.box((-.7, b - 2.4, -d / 2 - .5), (.7, h - .3, -d / 2 - .14), 'iron', {'north': lambda p: p.lift(-p.box(.8, 1.6, p.w - .8, p.h * .5, .2) * .12)}, skip=('south',))
        else:
            tub(s, (-w / 2, 0, -d / 2), (w / 2, b, d / 2), .3, m, b - 1.4, {'west': side, 'east': side, 'north': front, 'south': front, 'inner': lambda p: p.lift(-.06)}, lambda p: rounds(p, 2.2, .85, .3), 'card')
            with s.turned(('x', 104, (0, b, d / 2))):
                s.box((-w / 2 - .14, b, -d / 2 - .14), (w / 2 + .14, h, d / 2), m, {'down': lambda p: (p.lay('#33352f', np.clip(p.box(.8, .8, p.w - .8, p.h - .8, .2) - p.box(1.8, 1.8, p.w - 1.8, p.h - 1.8, .2), 0, 1) * .8))}, loose=True)


def belt(p) -> None:
    """Linked cartridges lying side by side, their tips to the right."""
    p.fill(tone('#23251f'), .5)
    r = p.every(2.4, 1.7, 'y', 1.3, .4)
    p.lay(tone(BRASS), r * p.box(1, -2, p.w * .66, p.h + 2, .3), .55)
    p.lay(tone(TIP), r * p.box(p.w * .66, -2, p.w - 1, p.h + 2, .3), .55)
    p.lift(p.every(2.4, .6, 'y', .8, .3) * .1)
    p.lay(tone('#3b3d38'), p.box(p.w * .22, -2, p.w * .34, p.h + 2, .3) * .8, .5)


# --- Ammunition ----------------------------------------------------------------------------------------------------


WOODEN = f'board:{OLIVE2}'


def _ammo_boxes() -> Solid:
    """Two long boxes on the floor, a third across them with its lid pushed off."""
    s = Solid('ammo_crate')

    def front(p):
        mark(p, 'rounds', p.w * .5 + 8.8, 4.2, 11.6, PALE)
        text(p, '40', p.w * .5 - 14.6, 4, 12, PALE, worn=.2)
        weep(p, (p.w * .28, p.w * .74), 1, (6, 16), (1.6, 3.4), strength=.3)
    chest(s, (8, 0, 3.95), (14, 6.5, 6.9), WOODEN, .8, front, lambda p: text(p, '7', p.w / 2, p.h * .1, 5, PALE, anchor='middle', worn=.3), lambda p: scratch(p, 4, 9, 13, 6, '#a29a7e'), seed=1)
    chest(s, (8, 0, 12), (14, 6.5, 6.9), WOODEN, -1.2, None, lambda p: text(p, '7', p.w / 2, p.h * .1, 5, PALE, anchor='middle', worn=.3), seed=2)
    chest(s, (6.7, 6.52, 7.6), (11.6, 5.6, 6.6), WOODEN, 9, lambda p: lines(p, p.w * .34, 2.4, 9, 2, 2.6, PALE), None, seed=3, lid='slid')
    ammo_can(s, (13.9, 6.52, 9.6), -7, band=PALE, number='5')
    return s


def _ammo_cans() -> Solid:
    """Steel cans in two layers, one with its lid thrown back and the belt pulled out."""
    s = Solid('ammo_crate_b')
    for i, (x, z, t) in enumerate(((2.15, 4, 0), (6.1, 4.1, .6), (10.1, 3.9, -.5), (14, 4.1, 0), (2.2, 11.9, .5), (6.2, 11.8, 0), (10.1, 12, -.6), (13.95, 11.9, .4))):
        ammo_can(s, (x, 0, z), t, f'mil:{(OLIVE, OLIVE, DRAB, OLIVE)[i % 4]}', band=('#a08a44', PALE, '#a08a44')[i % 3], number=('5', '7', '9')[i % 3], handle=False)
    ammo_can(s, (3.2, 5.75, 4.6), 5, band='#a08a44', number='7', lid=False)
    s.quad([(4.9, 10.6, 1.6), (4.9, 10.75, .72), (1.6, 10.75, .72), (1.6, 10.6, 1.6)], 'brass', belt)
    s.quad([(4.95, 10.75, .72), (4.7, 6.3, .3), (1.4, 6.3, .3), (1.65, 10.75, .72)], 'brass', belt, both=True)
    ammo_can(s, (7.8, 5.75, 4.4), -4, band=PALE, number='5'), ammo_can(s, (12.6, 5.75, 5), 11, f'mil:{DRAB}', band='#a08a44', number='7')
    ammo_can(s, (4, 5.75, 11.8), -3, band='#a08a44', number='9'), ammo_can(s, (8.2, 5.75, 12), 2, band=PALE, number='5')
    # cartons of loose rounds on the last two
    for x, y, z, t in ((12.7, 5.75, 12, 6), (12.6, 7.95, 11.7, -5)):
        with s.turned(('y', t, (0, 0, 0)), move=(x, y, z)):
            s.box((-2.6, 0, -3), (2.6, 2.15, 3), 'card', {'side': lambda p: (patch(p, 0, p.h * .3, p.w, p.h * .85, '#6d6f58', .15, .5), mark(p, 'round', p.w * .3, .6, p.h - 1, INK)), 'up': lambda p: (p.lay('#a99a72', p.box(p.w / 2 - 1.4, 0, p.w / 2 + 1.4, p.h, .3) * .5), dust(p, much=.3))}, skip=('down',), loose=True)
    return s


@makes('ammo_crate')
def ammo_crate(k):
    looks(k, 'ammo_crate', {'': [_ammo_boxes(), _ammo_cans()]})


# --- Cases ---------------------------------------------------------------------------------------------------------


def hardcase(s: Solid, at, size, m: str, turn: float = 0, part: float = .62, ribs=(), latches=(), handle: float | None = 0, front=None, top=None, ends=None, tip: float = 0, trim: str = 'iron', bumper: float = 1.5,
             feet: bool = True, tops: bool = True, thick: float = .45, end_handles: bool = True) -> None:
    """A moulded carrying case, its middle at the foot: two shells that meet in a lip, ribs across them, chunky corners.
    {@code part}: how high the joint is; {@code ribs}, {@code latches}: where along it, in sixteenths from its middle; {@code
    tip}: how far the lid is up, in degrees."""
    x, y, z = at
    w, h, d = size
    a, b, t = w / 2 - thick, d / 2 - thick, .55
    j = h * part
    y0 = .4 if feet else 0
    lid = lambda: s.turned(('x', tip, (0, j, d / 2))) if tip else s.turned()
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-a, y0, -b), (a, j - t, b), m, {'north': front[0] if front else None, 'west': ends, 'east': ends}, skip=('up', 'down') if y0 == 0 else ('up',), detail=1, name='body')
        s.box((-w / 2, j - t, -d / 2), (w / 2, j - .06, d / 2), m, {'side': lambda p: p.lift(-p.box(-1, p.h - .7, p.w + 1, p.h, .3) * .12)}, name='lip', skip=() if tip else ('up',))
        with lid():
            s.box((-w / 2, j + .06, -d / 2), (w / 2, j + t, d / 2), m, {'side': lambda p: p.lift(-p.box(-1, 0, p.w + 1, .6, .3) * .1)}, name='lid lip', skip=() if tip else ('down',))
            s.box((-a, j + t, -b), (a, h - (.35 if tops else 0), b), m, {'north': front[1] if front else None, 'up': lambda p: (top(p) if top else None, dust(p, much=.42))}, skip=('down',), name='lid')
        if not tip: s.box((-w / 2 + .1, j - .2, -d / 2 + .1), (w / 2 - .1, j + .2, d / 2 - .1), 'rubber', skip=('up', 'down'))
        for q in ribs:
            r = .62
            for o in (-1, 1):
                c = lambda e: (min(o * b, o * (b + e)), max(o * b, o * (b + e)))
                z0, z1 = c(thick - .06)
                s.box((q - r, y0 + .3, z0), (q + r, j - t, z1), m, skip=('south' if o < 0 else 'north', 'up'))
                with lid(): s.box((q - r, j + t, z0), (q + r, h - .35, z1), m, skip=('south' if o < 0 else 'north', 'down', *(('up',) if tops else ())))
            if tops:
                with lid(): s.box((q - r, h - .35, -b - thick + .06), (q + r, h, b + thick - .06), m, {'up': lambda p: dust(p, much=.3)}, skip=('down',))
        if bumper:
            for o in (-1, 1):
                for e in (-1, 1):
                    g = lambda q, f, k: (min(q * f, q * (f - k)), max(q * f, q * (f - k)))
                    (x0, x1), (z0, z1) = g(o, w / 2 + .1, bumper), g(e, d / 2 + .1, bumper)
                    s.box((x0, 0, z0), (x1, min(y0 + bumper * 1.1, j - t), z1), m, name='corner', skip=('down',))
                    with lid(): s.box((x0, max(h - bumper * 1.0, j + t), z0), (x1, h + .06, z1), m, name='lid corner', skip=('down',))
        for i, q in enumerate(latches):
            clip(s, q, j - 1.5, j + 1.3 if not tip else j - .2, -d / 2, 1.5, trim, bool(tip))
        if handle is not None:
            q = handle
            for e in (-1.9, 1.9): s.box((q + e - .35, j - 2.2, -d / 2 - .1), (q + e + .35, j - 1, -b), trim, skip=('south',))
            fall = min(1.1, j - 1.9)
            s.tube([(q - 1.9, j - 1.5, -d / 2 - .05), (q - 1.8, j - 1.5 - fall, -d / 2 - .5), (q + 1.8, j - 1.5 - fall, -d / 2 - .5), (q + 1.9, j - 1.5, -d / 2 - .05)], .32, 'rubber', sides=4, ends=False)
        if end_handles:
            for side, o in (('west', -1), ('east', 1)): bail(s, side, o * a, j - 1.3, 0, min(4.6, d * .5), 1.5, .26, trim)


def trunk(name: str, m: str = f'mil:{OLIVE}', straps: bool = False, askew: bool = False, number: str = '07', seed: int = 0) -> Solid:
    """A steel equipment trunk that fills its block: pressed ribs, a lip round the joint, capped corners, on two runners."""
    s = Solid(name)
    rib_ = [2.3, 12.3]

    def front(p):
        if straps: text(p, number, p.w * .5, 12, 15, PALE, anchor='middle', worn=.2)
        else: text(p, number, p.w * .5 - 16, 10, 16, PALE, worn=.2), mark(p, 'rounds', p.w * .5 + 11, 10.4, 15, PALE)
        lines(p, p.w * .5 - 13, 29.6, 26, 2, 3.4, PALE, .55, 1.4)
        weep(p, (17, 41, 52), 0, (10, 26), (1.6, 4), OLDRUST, .42)
        if seed == 1: dent(p, 46, 27, 9, .09)
        scratch(p, 8, 31, 24, 27, '#9ca093', 1, .5)

    def end(p):
        panel(p, p.w * .5 - 7, 3.4, p.w * .5 + 7, 10.4, '#3c4136', up=-.1, t=.45)
        weep(p, (p.w * .5 - 6, p.w * .5 + 5, 4), 10, (4, 9), strength=.4)
        bolts(p, 2, 0, .7, box=(p.w * .5 - 9, 1.8, p.w * .5 + 9, 12))

    def top(p):
        for a, b in ((3.4, p.w * .5 - 1.4), (p.w * .5 + 1.4, p.w - 3.4)): panel(p, a, 3.4, b, p.h - 3.4, up=.055)
        turned(p, lambda p: text(p, number, p.w * .5, p.h - 12, 9, PALE, anchor='middle', worn=.3))
        dust(p, much=.45)
        moss(p, step(np.hypot(p.x - 3, p.y - p.h + 3), 9, 0) if seed != 1 else step(np.hypot(p.x - p.w + 3, p.y - 3), 8, 0), .6)
    for z in (1.4, 12.2): s.box((.9, 0, z), (15.1, .9, z + 2.4), 'iron', skip=('up', 'down'))
    s.box((.7, .9, .7), (15.3, 10.3, 15.3), m, {'west': end, 'east': end, 'south': lambda p: weep(p, (6, 22), 0, (6, 15), strength=.4)}, only=('south', 'west', 'east', 'down'))
    s.box((.7, .9, .7), (15.3, 10.3, 15.3), m, {'north': front}, only=('north',), detail=2)
    s.box((.35, 10.3, .35), (15.65, 11, 15.65), m, {'side': lambda p: p.lift(-p.box(-1, p.h - .7, p.w + 1, p.h, .3) * .14)}, skip=() if askew else ('up',))
    for q in rib_:
        for z0, z1, f in ((.4, .7, 'south'), (15.3, 15.6, 'north')): s.box((q, 1.8, z0), (q + 1.4, 9.8, z1), m, skip=(f,))
    for x0 in (.25, 13.75):
        for z0 in (.25, 13.75):
            s.box((x0, .55, z0), (x0 + 2, 2.6, z0 + 2), 'steel', skip=('down',))
    for side, x in (('west', .7), ('east', 15.3)): bail(s, side, x, 8.8, 8, 5.4, 2.1, .25, out=.42)
    with s.turned(*([('y', 4, (13, 0, 13)), ('x', 1.4, (8, 11, 15))] if askew else []), move=(0, .05 if askew else 0, 0)):
        s.box((.35, 11.12, .35), (15.65, 11.9, 15.65), m, {'side': lambda p: p.lift(-p.box(-1, 0, p.w + 1, .7, .3) * .12)}, skip=() if askew else ('down',))
        s.box((.7, 11.9, .7), (15.3, 15.6, 15.3), m, {'up': top, 'north': lambda p: weep(p, (6, 23), 0, (2, 6), strength=.35)}, skip=('down',))
        for q in rib_:
            for z0, z1, f in ((.4, .7, 'south'), (15.3, 15.6, 'north')): s.box((q, 12.3, z0), (q + 1.4, 15.2, z1), m, skip=(f, 'down'))
        for x0 in (.25, 13.75):
            for z0 in (.25, 13.75):
                s.box((x0, 13.9, z0), (x0 + 2, 15.85, z0 + 2), 'steel')
    if not askew: s.box((.45, 10.8, .45), (15.55, 11.3, 15.55), 'rubber', skip=('up', 'down'))
    for i, q in enumerate((5.5, 10.5)): clip(s, q, 8.6, 12.7 if not askew else 10.6, .35, 1.6, 'steel', askew)
    if straps:
        web, z0 = 'cloth:#4b4b40', .3
        for x0 in (4, 11.2):
            strap(s, [(x0, 1, .6), (x0, 10.2, .22), (x0, 12, .26), (x0, 15.6, .6), (x0, 15.75, 1), (x0, 15.75, 15), (x0, 15.6, 15.4), (x0, 12, 15.76), (x0, 10.2, 15.78), (x0, 1, 15.4)], 1.4, web)
            s.box((x0 - .3, 6.4, 0), (x0 + 1.7, 8.2, z0), 'steel', {'north': lambda p: p.lift(-p.box(1, 1, p.w - 1, p.h - 1, .2) * .12)}, skip=('south',))
        s.quad([(5.4, 6.4, .1), (5.5, 3.2, .02), (4.1, 3.4, .02), (4, 6.4, .1)], web, both=True)
    return s


def _gun_box() -> Solid:
    """The same goods in a big wooden box: battens, rope handles, a wire seal."""
    s = Solid('equipment_crate_c')
    m = f'board:{OLIVE2}'

    def front(p):
        boards(p, 4, 'y', 4)
        mark(p, 'up', p.w * .5 - 17, 11, 17, PALE), text(p, '12', p.w * .5 - 5, 11, 17, PALE, worn=.2), mark(p, 'rain', p.w * .5 + 22, 11, 17, PALE)
        lines(p, p.w * .5 - 22, 34, 40, 2, 3.4, PALE, .55, 1.4)

    def end(p):
        boards(p, 4, 'y', 5), nails(p, [(3, y) for y in (4, 11)] + [(p.w - 3, y) for y in (4, 11)], bleed=.3)
    for z in (1.2, 11.6): s.box((.7, 0, z), (15.3, 1, z + 3.2), 'bare', {'west': grain, 'east': grain}, skip=('up', 'down'))
    s.box((.7, 1, .7), (15.3, 13.9, 15.3), m, {'west': end, 'east': end, 'south': lambda p: boards(p, 4, 'y', 6)}, only=('south', 'west', 'east', 'down'))
    s.box((.7, 1, .7), (15.3, 13.9, 15.3), m, {'north': front}, only=('north',), detail=2)
    for q in (1.6, 12.4):
        for z0, z1, f, g in ((.1, .7, 'south', 'north'), (15.3, 15.9, 'north', 'south')): s.box((q, 1, z0), (q + 2, 13.9, z1), m, {g: lambda p: nails(p, [(p.w / 2, y) for y in (2, 9, 16, 23)], .6, .4)}, skip=(f, 'up'))
        s.box((q, 15.1, .3), (q + 2, 15.8, 15.7), m, {'up': lambda p: (nails(p, [(p.w / 2, y) for y in (3, 11, 20, 28)], .6, 0), dust(p, much=.35))}, skip=('down',))
    for x0, x1, side in ((.05, .7, 'west'), (15.3, 15.95, 'east')):
        s.box((x0, 6.4, 2.6), (x1, 8.6, 13.4), m, skip=('east' if side == 'west' else 'west',))
        s.tube([(x0 + (.2 if side == 'west' else .45), 6.5, 5.6), (x0 + .3, 4.4, 6.2), (x0 + .3, 3.9, 8), (x0 + .3, 4.4, 9.8), (x0 + (.2 if side == 'west' else .45), 6.5, 10.4)], .36, 'hemp', sides=3, ends=False)

    def top(p):
        boards(p, 5, 'y', 7), dust(p, much=.4), moss(p, step(np.hypot(p.x - 5, p.y - p.h + 3), 10, 0), .6)
        turned(p, lambda p: text(p, '12', p.w * .5, p.h * .5 - 5, 11, PALE, anchor='middle', worn=.3))
    s.box((.3, 13.9, .3), (15.7, 15.1, 15.7), m, {'up': top}, skip=('down',))
    for q in (5.4, 10.6): clip(s, q, 12.2, 14.6, .3, 1.5, 'steel')
    # a crowbar left on the lid, where nothing stands on it
    with s.only(up=False): s.tube([(4.6, 15.45, 11.4), (10.6, 15.45, 5.4), (11.5, 15.55, 4.7), (11.9, 16.1, 5)], .36, 'iron', sides=4, ends=True)
    return s


@makes('equipment_crate')
def equipment_crate(k):
    looks(k, 'equipment_crate', {'': [trunk('equipment_crate'), trunk('equipment_crate_b', f'mil:{DRAB}', straps=True, number='31', seed=1), _gun_box(), trunk('equipment_crate_d', askew=True, number='18', seed=2)]})


@makes('transit_case')
def transit_case(k):
    looks(k, 'transit_case', {'': [_transit(), _transit_two(), _transit_open()]})


def _transit() -> Solid:
    s = Solid('transit_case')
    hardcase(s, (8, 0, 8), (13.6, 9.8, 10.9), f'poly:{SAND}', 0, .64, (-4.6, 0, 4.6), (-2.3, 2.3), None,
             (lambda p: (text(p, '3', p.w * .5 - 11.4, 2, 7, INK, worn=.2), weep(p, (9, 19), 0, (3, 7), colour=GRIME, strength=.3)), None),
             lambda p: turned(p, lambda p: (mark(p, 'up', p.w * .5 - 4.6, 6, 8), lines(p, p.w * .5 + 2.6, 7, 6, 3, 2.2))), lambda p: scratch(p, 3, 7, 12, 5, '#c0b795', .7, .6))
    return s


def _transit_two() -> Solid:
    """A flat one with a small one on it."""
    s = Solid('transit_case_b')
    hardcase(s, (8, 0, 8.1), (13.8, 5.2, 11.2), f'poly:{OLIVE}', 0, .56, (-4.4, 4.4), (-2.4, 2.4), 0, None, lambda p: scratch(p, 5, 14, 14, 9, '#9da08c', .7, .6), end_handles=False)
    hardcase(s, (7.2, 5.25, 7.6), (9.4, 4.5, 7.4), f'poly:{SAND}', 13, .58, (), (-2.6, 2.6), 0, None, lambda p: (patch(p, 4, 3, 12, 8.4, 'cream', .15, .6), lines(p, 5, 4.2, 6, 2, 2)), bumper=0, feet=False, tops=False, end_handles=False)
    return s


def _transit_open() -> Solid:
    """Its lid not quite down on the foam in it; a strap caught in the joint."""
    s = Solid('transit_case_c')
    hardcase(s, (8, 0, 8), (13.6, 8.8, 10.9), f'poly:#5c645f', 0, .62, (-4.6, 0, 4.6), (-2.3, 2.3), None, (lambda p: text(p, '9', p.w * .5 + 6.6, 1.6, 7, PALE, worn=.2), None),
             lambda p: turned(p, lambda p: (mark(p, 'glass', p.w * .5 + 5, 6, 8, PALE), patch(p, 4.4, 5, 10.4, 12, '#a08a44', .25, .5))), tip=9)
    s.box((1.9, 5.3, 3.3), (14.1, 6.3, 12.9), 'foam', {'side': lambda p: p.lift(-p.every(2, .7, 'x', .5) * .05)}, skip=('down',))
    s.quad([(5.9, 5.8, 2.5), (6.3, 2.6, 2), (5.1, 2.4, 1.9), (4.6, 5.8, 2.5)], 'cloth:#8a8061', both=True)
    return s


materials.PLAIN.setdefault('case foam', lambda: Mat(lambda: _moulded('#454a48'), edge=0, grime=.1, ao=0))      # it lies within the case, where all is dark


def _halve(cells: dict) -> None:
    """Cuts what runs from the west cell of two into the east one at the line between them, so that either half stands alone. (A
    face belongs to the one cell its middle is in, and hangs over into the other.)"""
    west, east = cells[0, 0, 0], cells[1, 0, 0]

    def clip(pts, keep_):
        out = []
        for a, b in zip(pts, pts[1:] + pts[:1]):
            if keep_ * a[0] >= 0: out.append(a)
            if a[0] * b[0] < 0: out.append([u + (v - u) * a[0] / (a[0] - b[0]) for u, v in zip(a, b)])
        return out
    for cell, other, off in ((east, west, 16), (west, east, -16)):
        own = []
        for q in cell['quads']:
            line = 0 if off > 0 else 16
            pts = [[p[0] - line, *p[1:]] for p in q['points']]
            a, b = clip(pts, off), clip(pts, -off)
            if min(p[0] for p in pts) > -1 or max(p[0] for p in pts) < 1 or len(a) != 4 or len(b) != 4:
                own.append(q)
                continue
            back = lambda ps, x: [[round(p[0] + x, 4), *(round(v, 4) for v in p[1:])] for p in ps]
            own.append({**q, 'points': back(a, line)})
            other['quads'].append({**q, 'points': back(b, line + off)})
        cell['quads'] = own


@makes('weapon_case_left', 'weapon_case_right')
def weapon_case(k):
    """A long case for two rifles, two blocks of it: what is left of its middle, seen from the front, is the east half."""
    s = Solid('weapon_case')
    d = 9.7
    top = lambda p: (turned(p, lambda p: (mark(p, 'gun', p.w * .5 - .5, 5, 6.4, PALE), text(p, '24', p.w * .5 - 12, 4.4, 7.4, PALE, anchor='right', worn=.25))), dust(p, much=.25), scratch(p, 12, 13, 22, 10, '#a4a79a', .7, .5), scratch(p, 44, 5, 52, 8, '#a4a79a', .6, .5))
    hardcase(s, (16, 0, 8.15), (31.7, 7.7, d), 'poly:#4d544d', 0, .6, (-13.2, -7.6, -3.4, 3.4, 7.6, 13.2), (-10.4, -5.5, 5.5, 10.4), 0, (lambda p: weep(p, (11, 21, 43), 0, (3, 8), colour=GRIME, strength=.35), None), top)
    # a padlock through the hasp, a purge valve, a tag on a string
    s.box((25.1, 1.5, 2.6), (26.5, 3, 3.2), 'brass'), s.tube([(25.4, 3, 2.9), (25.4, 3.8, 2.9), (26.2, 3.8, 2.9), (26.2, 3, 2.9)], .14, 'steel', sides=3, ends=False)
    s.cyl('z', (16, 6.4), .6, 3, 3.75, 'iron', sides=6, caps=(True, False))
    s.quad([(7.3, 3.2, 3.05), (7.6, .9, 2.7), (6, .7, 2.65), (5.8, 3, 3.05)], 'card', lambda p: lines(p, .6, 1, 2.6, 2, 1.6), both=True)
    # where the halves meet: the foam in it, for one that has lost the other
    def foam(p):
        p.lay('#5b625a', (np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)) < 1) * 1., .9)
        p.lay('#1d2020', (abs(p.y - p.h * .4) < .5) * 1., .8)
        for x in (.3, .7): p.lay('#1d2020', p.disc(p.w * x, p.h * .68, 1.7), .85), p.lay('#6d7575', p.disc(p.w * x, p.h * .68, .9), .8)
    for x, side in ((15.95, 'east'), (16.05, 'west')): s.box((min(x, 16), .42, 3.82), (max(x, 16), 7.28, 12.58), 'case foam', foam, only=(side,), keep=True)
    k._bake(s)
    k._png('textures/block/weapon_case.png', s)
    cells = s.models(f'{k.ns}:block/weapon_case', (2, 1, 1))
    _halve(cells)
    for side, x in (('right', 0), ('left', 1)):
        k.json(f'models/block/weapon_case_{side}.json', cells[x, 0, 0])
        k.state(f'weapon_case_{side}', {'': f'weapon_case_{side}'})
        k.json(f'models/item/weapon_case_{side}.json', {'parent': f'{k.ns}:block/weapon_case_{side}', 'display': _transit().bake().view()})
    k.show('weapon_case', ('weapon_case_right[facing=north]', 0, 0, 0), ('weapon_case_left[facing=north]', 1, 0, 0))
    k.show('weapon_case_left', ('weapon_case_left[facing=north]', 0, 0, 0))


ALU, PANEL = 'alu', 'poly:#3e4648'


def _flight_case(n: int) -> Solid:
    """An aluminium case: panels let into edge rails, ball corners, butterfly latches let into dishes, sealed by the customs."""
    s = Solid('contraband_case' + ('_b' if n else ''))
    x0, x1, y1, z0, z1, j, e = 1.4, 14.6, 9.4, 3, 13.4, 6.6, .9
    tip = 15 if n else 0
    up = lambda: s.turned(('x', tip, (0, j, z1))) if tip else s.turned()
    plate = lambda p: (scratch(p, 4, 9, 11, 6, '#8d9492', .6, .6), scratch(p, p.w - 9, 4, p.w - 4, 7, '#8d9492', .5, .5))
    s.box((x0 + .25, .35, z0 + .25), (x1 - .25, j, z1 - .25), PANEL, {'north': plate, 'south': plate}, skip=('up', 'down') if not n else ('down', 'up'))
    with up(): s.box((x0 + .25, j, z0 + .25), (x1 - .25, y1 - .3, z1 - .25), PANEL, {'up': lambda p: (plate(p), dust(p, much=.45))}, skip=('down',))
    for z in (z0, z1 - e):                                              # rails: along the joint both halves of it, along the edges, up the corners
        f = 'south' if z == z0 else 'north'
        s.box((x0, 0, z), (x1, e, z + e), ALU, skip=('down', f)), s.box((x0, j - .75, z), (x1, j - .05, z + e), ALU, skip=(f,))
        with up(): s.box((x0, j + .05, z), (x1, j + .75, z + e), ALU, skip=(f,)), s.box((x0, y1 - e, z), (x1, y1, z + e), ALU, skip=('down',))
        for x in (x0, x1 - e):
            g = 'east' if x == x0 else 'west'
            s.box((x - .02, e, z - .02), (x + e, j - .75, z + e), ALU, skip=('up', 'down'))
            with up(): s.box((x - .02, j + .75, z - .02), (x + e, y1 - e, z + e), ALU, skip=('up', 'down'))
    for x in (x0, x1 - e):
        g = 'east' if x == x0 else 'west'
        s.box((x, 0, z0 + e), (x + e, e, z1 - e), ALU, skip=('down', 'north', 'south', g)), s.box((x, j - .75, z0 + e), (x + e, j - .05, z1 - e), ALU, skip=('north', 'south', g))
        with up(): s.box((x, j + .05, z0 + e), (x + e, j + .75, z1 - e), ALU, skip=('north', 'south', g)), s.box((x, y1 - e, z0 + e), (x + e, y1, z1 - e), ALU, skip=('down', 'north', 'south'))
        for z in (z0, z1 - e):
            a, b = (x - .25, x + 1.35) if x == x0 else (x - .45, x + 1.15)
            c, d = (z - .25, z + 1.35) if z == z0 else (z - .45, z + 1.15)
            ball = lambda p: (p.lift(p.disc(p.w * .42, p.h * .4, p.w * .24, 1.2) * .13), p.lift(-(1 - p.disc(p.w / 2, p.h / 2, p.w * .52, .8)) * .1))
            s.box((a, .02, c), (b, 1.6, d), ALU, ball, skip=('down',))
            with up(): s.box((a, y1 - 1.35, c), (b, y1 + .2, d), ALU, ball)
    if not n: s.box((x0 + .1, j - .2, z0 + .1), (x1 - .1, j + .2, z1 - .1), 'rubber', skip=('up', 'down'))
    for x in (4.6, 11.4):
        s.box((x - 1.2, j - 2.6, z0 - .12), (x + 1.2, j - .15 if n else j + 1.5, z0 + .1), 'steel', {'north': lambda p: panel(p, 1, 1, p.w - 1, p.h - 1, '#3b4143', up=-.1)}, skip=('south',))
        s.box((x - .75, j - 1.5, z0 - .5), (x + .75, j - .3 if n else j + .8, z0 - .12), 'chrome', {'north': lambda p: p.lift(-p.box(p.w / 2 - .5, 0, p.w / 2 + .5, p.h, .3) * .14)}, skip=('south',))
    for q in (6.4, 9.6): s.box((q - .35, 2.9, z0 - .35), (q + .35, 4.2, z0 + .25), 'steel', skip=('south',))
    s.tube([(6.4, 3.5, z0 - .3), (6.6, 2.5, z0 - .75), (9.4, 2.5, z0 - .75), (9.6, 3.5, z0 - .3)], .34, 'rubber', sides=4, ends=False)

    def tape(p):                                                        # striped, no words on it
        p.lay(tone('#c2a24c'), np.ones_like(p.x) * .95, .55)
        for q in np.arange(-p.h, p.w + p.h, 5): p.lay('#33352f', p.draw(lambda d, at: d.polygon([at(q, 0), at(q + 2.4, 0), at(q + 2.4 - p.h, p.h), at(q - p.h, p.h)], fill=255)) * .8)
        p.cut(step(p.x + (p.cloud(3, 'torn', octaves=2) - .5) * 4, p.w - 1.4, p.w - .6))
    if n == 0:
        s.quad([(9.1, y1 + .06, 9.6), (9.1, y1 + .06, z0 - .06), (6.9, y1 + .06, z0 - .06), (6.9, y1 + .06, 9.6)], 'paper', lambda p: (p.fill(tone('#b9b4a0'), .6), p.lay('#8a4038', np.maximum(p.box(0, 0, 1, p.h, .1), p.box(p.w - 1, 0, p.w, p.h, .1)) * .8), mark(p, 'lock', p.w / 2, p.h * .3, 3.6, '#8a4038', .05)))
        s.quad([(9.1, y1 + .06, z0 - .06), (9.1, 5.1, z0 - .16), (6.9, 4.7, z0 - .16), (6.9, y1 + .06, z0 - .06)], 'paper', lambda p: (p.fill(tone('#b9b4a0'), .6), p.lay('#8a4038', np.maximum(p.box(0, 0, 1, p.h, .1), p.box(p.w - 1, 0, p.w, p.h, .1)) * .8), mark(p, 'lock', p.w / 2, 2, 4.4, '#8a4038', .05)))
        s.quad([(13.4, y1 + .03, 9.6), (12.9, y1 + .03, 5.4), (10.3, y1 + .03, 5.8), (10.8, y1 + .03, 10)], 'paper', lambda p: (p.lay(tone('#a08a44'), p.box(0, 0, p.w, 2.4, .1) * .8), lines(p, .8, 3.6, 3.6, 2, 1.8)))
    else:                                                               # opened by somebody: the tape hangs, foam and flat packets in it
        s.box((x0 + .6, j - 1, z0 + .6), (x1 - .6, j + .4, z1 - .6), 'foam', {'up': lambda p: [panel(p, a, 3, a + 6, p.h - 4, '#23272a', up=-.14) for a in (2, 9.4, 16.8)]}, skip=('down',))
        for i, x in enumerate((3.4, 6.9)): s.box((x, j + .1, 3.9), (x + 2.7, j + .95, 6.6), 'plastic:#a9a48f', {'up': lambda p: p.lay('#7a6a48', p.box(p.w * .36, 0, p.w * .64, p.h, .2) * .6), 'north': lambda p: p.lay('#7a6a48', p.box(p.w * .36, 0, p.w * .64, p.h, .2) * .6)}, skip=('down',))
        s.quad([(9.6, 5.9, z0 - .15), (10.4, 1.4, 2.3), (8.3, .9, 2.2), (7.6, 5.9, z0 - .15)], 'paper', tape, both=True)
        s.quad([(13.6, .06, 1.9), (12.6, .1, .7), (9, .06, 1.4), (9.4, .1, 2.6)], 'paper', tape)
    return s


@makes('contraband_case')
def contraband_case(k):
    looks(k, 'contraband_case', {'': [_flight_case(0), _flight_case(1)]})


# --- Rations -------------------------------------------------------------------------------------------------------


def pouch(s: Solid, at, turn: float = 0, lean: float = 0, m: str = 'vinyl:#7a7a5e', size=(3, 4)) -> None:
    """A ration in its bag, on its back or standing; crimped at both ends."""
    x, y, z = at
    w, h = size

    def front(p):
        p.lift((p.cloud(4, 'crease', octaves=2) - .5) * .12)
        lines(p, p.w * .2, p.h * .3, p.w * .6, 2, 2, INK, .55), mark(p, 'meal', p.w * .5, p.h * .55, p.h * .3)
    with s.turned(('x', 90 - lean, (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(x, y, z)) if lean else s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-w / 2, 0, -h / 2 + .5), (w / 2, .75, h / 2 - .5), m, {'up': front}, skip=() if lean else ('down',), loose=True)
        for a in (-1, 1): s.quad([(-w / 2, .37, a * h / 2), (-w / 2, .37, a * (h / 2 - .5)), (w / 2, .37, a * (h / 2 - .5)), (w / 2, .37, a * h / 2)][::1 if a < 0 else -1], m, lambda p: p.lift(p.every(1.8, .8, 'x') * .12), both=True)


def _ration_print(p) -> None:
    u = unit(p)
    p.lay('#a99a72', p.box(p.w / 2 - 2 * u, 0, p.w / 2 + 2 * u, 3.4 * u, .3) * .55)
    p.lay(tone('#6a6d53'), p.box(-1, p.h - 4.4 * u, p.w + 1, p.h - 2.4 * u, .2) * .75, .5)
    mark(p, 'meal', p.w * .5, p.h * .26, p.h * .36), lines(p, 1.6 * u, p.h * .3, p.w * .2, 2, 1.8 * u, thick=.8 * u)
    text(p, '24', p.w - 1.6 * u, p.h * .28, 4.6 * u, INK, anchor='right', worn=.15)


def _ration_lid(p) -> None:
    p.lift(-p.box(-1, p.h / 2 - .35, p.w + 1, p.h / 2 + .35, .2) * .16)
    p.lay('#a99a72', p.box(-1, p.h / 2 - 1.8, p.w + 1, p.h / 2 + 1.8, .3) * .6)
    dust(p, much=.35)


def ration_carton(s: Solid, at, size, turn: float = 0, open_: bool = False) -> None:
    x, y, z = at
    w, h, d = size
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        if not open_:
            s.box((-w / 2, 0, -d / 2), (w / 2, h, d / 2), 'card', {'north': _ration_print, 'south': _ration_print}, only=('north', 'south'), loose=True, detail=2)
            s.box((-w / 2, 0, -d / 2), (w / 2, h, d / 2), 'card', {'up': _ration_lid, 'side': lambda p: p.lay(tone('#6a6d53'), p.box(-1, p.h - 4.4, p.w + 1, p.h - 2.4, .2) * .75, .5)}, only=('up', 'west', 'east'), loose=True)
            return
        band_ = lambda p: p.lay(tone('#6a6d53'), p.box(-1, p.h - 4.4 * unit(p), p.w + 1, p.h - 2.4 * unit(p), .2) * .75, .5)
        tub(s, (-w / 2, 0, -d / 2), (w / 2, h, d / 2), .22, 'card', h - 2.2, {'north': lambda p: (band_(p), mark(p, 'meal', p.w * .28, p.h * .18, p.h * .42), text(p, '24', p.w * .9, p.h * .18, p.h * .42, INK, anchor='right', worn=.1)), 'side': band_, 'inner': lambda p: p.lift(-.06)},
            lambda p: p.lift(-.14), loose=True, detail=2)
        for (a, b, c, e) in (((-w / 2, h, d / 2), (w / 2, h, d / 2), 1.8, 2.5), ((w / 2, h, -d / 2), (-w / 2, h, -d / 2), -1.9, -1.2)):
            s.quad([b if c > 0 else a, (b if c > 0 else a)[:1] + (h + abs(e) * .5, (b if c > 0 else a)[2] + c), (a if c > 0 else b)[:1] + (h + abs(e) * .5, (a if c > 0 else b)[2] + c), a if c > 0 else b], 'card', both=True)
        for o in (-1, 1): s.quad([(o * w / 2, h, -o * d / 2), (o * (w / 2 + 1.2), h - 1.9, -o * d / 2), (o * (w / 2 + 1.2), h - 1.9, o * d / 2), (o * w / 2, h, o * d / 2)], 'card', both=True)


def _rations(n: int) -> Solid:
    s = Solid('ration_box' + ('', '_b', '_c')[n])
    if n == 0:                                                          # a taped carton, a tin and a bag taken out beside it
        ration_carton(s, (7.3, 0, 8.6), (8, 5.8, 6.4), 3)
        tin(s, (12, 0, 6.4), '#6a6d53', 1.15, 2.9), tin(s, (11.7, 0, 9.4), '#6a6d53', 1.15, 1.5)
        pouch(s, (6, 5.8, 8.4), 24, m='vinyl:#8a8468')
    elif n == 1:                                                        # torn open, half of it gone
        ration_carton(s, (8, 0, 8), (7.4, 5.4, 6), -5, True)
        pouch(s, (6.6, 5.2, 7.4), 8, 62), pouch(s, (8, 5.3, 8.2), -6, 70, 'vinyl:#8a8468'), pouch(s, (9.7, 5, 7.5), 14, 58)
        pouch(s, (11.6, 0, 5.4), 62, m='vinyl:#8a8468', size=(2.4, 3.4)), tin(s, (4.3, 0, 5), '#6a6d53', 1.1, 2.7, lying=30)
    else:                                                               # two strapped together, one gone soft with damp
        ration_carton(s, (8, 0, 8), (9.4, 3.6, 7.2), 1), ration_carton(s, (7.8, 3.6, 8), (8.6, 3.2, 6.6), -7)
        s.quad([(9.1, 6.86, 4.5), (9.1, .3, 4.2), (8.3, .3, 4.2), (8.3, 6.86, 4.5)], 'plastic:#4b514f'), s.quad([(9.1, 6.86, 11.4), (9.1, 6.86, 4.5), (8.3, 6.86, 4.5), (8.3, 6.86, 11.4)], 'plastic:#4b514f')
        pouch(s, (12, 0, 5.2), -40, m='vinyl:#8a8468', size=(2.4, 3.2))
    return s


@makes('ration_box')
def ration_box(k):
    looks(k, 'ration_box', {'': [_rations(0), _rations(1), _rations(2)]})


# --- Drums and cans ------------------------------------------------------------------------------------------------


def corrode(p, where, much: float = .5, key='', cell: float = 9) -> None:
    """Rust that has crept on from {@code where} (0..1) round a drum: a brown stain, the bare patch, what it wept."""
    f = np.clip(where, 0, 1) * (.45 + much * .55) + wide(p, cell, 'rust', key, stretch=1.3, octaves=5) * .62 + max(0, much - .5) * .42
    p.lay('#8d6647', step(f, .62, .9) * .42)
    core = step(f, .84, .9)
    p.lay(OLDRUST, core * .92, np.clip(.25 + (f - .84) * .9 + (wide(p, 3, 'rust2', key, octaves=3) - .5) * .7, 0, 1))
    p.lift(np.clip(p.shift(core, 0, -.7) - core, 0, 1) * .06)


def drum(s: Solid, at, m: str, r: float = 5.95, h: float = 16, band: str | None = None, sign: str | None = None, rust: float = .35, seed: int = 0, sides: int = 12, dents=(), lid: str = 'shut', turn: float = 0,
         lying: bool = False, diamond: str | None = None) -> None:
    """A steel drum: two rolled hoops, a rolled rim at each end, two bungs let into the lid; {@code lid}: shut, wet (rain stands in
    it) or cut (its head has been cut out, ash in it)."""
    x, y, z = at

    def side(p):
        b = p.h
        if band: p.lay(tone(band), p.box(-9, b * .4, 9e3, b * .6, .3) * (.85 - .7 * step(wide(p, 6, 'band', seed), .62, .74)), .5)
        for d in dents: dent(p, d[0] * p.w, d[1] * b, d[2], .1)
        k = np.abs(((p.y / b) * 3) % 1 - .5) * 2                        # rust: from both rims and below the hoops
        g = p.rng('runs', seed, round(p.left / p.w))                    # what the hoops wept
        for y in (.36, .69):
            if g.random() < rust * .8: weep(p, (g.uniform(.2, .8) * p.w,), b * y, (3, 4 + 10 * rust), (1, 2.4), OLDRUST, .35 + .3 * rust)
        corrode(p, np.maximum(step(p.y, b * .8, b) * 1.0, np.maximum(step(p.y, 3, 0) * .8, k ** 6 * .62)), rust, seed)
        p.lift(-step(p.y, b - 4, b) * .05)

    def head(p):
        c = p.w / 2
        q = np.hypot(p.x - c, p.y - c)
        p.lift(step(np.abs(q - c * .93), c * .06, 0) * .1 - step(np.abs(q - c * .83), c * .06, 0) * .16)
        if lid == 'cut':
            p.lay('#1d1c1a', step(q, c * .86, c * .8)), p.lay('#4d4a42', step(np.hypot(p.x - c * .9, p.y - c * 1.15) + (p.cloud(7, 'ash', octaves=2) - .5) * 5, c * .62, c * .5) * .9)
            for a, b, t, n_ in ((c * .8, c * .9, .5, 5), (c * 1.1, c * 1.3, 2.4, 4)):      # burnt ends of sticks in the ash
                p.lay('#2a2622', p.draw(lambda d, at: d.line([at(a - np.cos(t) * n_, b - np.sin(t) * n_), at(a + np.cos(t) * n_, b + np.sin(t) * n_)], fill=255, width=5), .1) * .95), p.lay('#6b5a44', p.disc(a + np.cos(t) * n_, b + np.sin(t) * n_, .6, .1) * .8)
            return
        n = p.cloud(9, 'pool', octaves=2)
        p.lay(OLDRUST, step(n + .35 * step(q, c * .5, c * .85), .74, .86) * step(q, c * .95, c * .85) * .6, .4)
        for (a, b), t in (((c * 1.45, c * .8), 2.3), ((c * .52, c * 1.22), 1.4)):
            p.lift(-(p.disc(a + .5, b + .6, t + .9) - p.disc(a, b, t + .4)).clip(0) * .15)
            p.lay(tone('#77786f'), p.disc(a, b, t, .4), .5), p.lift((p.disc(a, b, t * .55) * -.12)), p.lift(np.clip(p.disc(a, b, t) - p.disc(a + .6, b + .6, t), 0, 1) * .12)
        if lid == 'wet':
            w = step(q + (n - .5) * 5, c * .8, c * .72)
            p.lay('#39433f', w * .8), p.lay('#8b9a98', w * step(np.abs(p.x + p.y * .5 - c * 1.35), 1.8, 1.2) * .45), p.lay('#a89a78', step(np.abs(q + (n - .5) * 5 - c * .82), .7, .3) * .3)
            for a, b, t in ((c * .8, c * .6, .3), (c * 1.2, c * 1.35, 2), (c * .7, c * 1.3, 1.1)): p.lay('#6b5b39', step(np.hypot((p.x - a) * np.cos(t) + (p.y - b) * np.sin(t), ((p.y - b) * np.cos(t) - (p.x - a) * np.sin(t)) * 2), 2, 1.5) * .9)
        dust(p, much=.3)
    with s.turned(*([('x', 90, (0, 0, 0))] if lying else []), ('y', turn, (0, 0, 0)), move=(x, y + (r if lying else 0), z)):
        s.cyl('y', (0, 0), r - .32, .2, h - .5, m, sides=sides, on=side, caps=(lying, True), cap=head)
        for a, b in ((0, .75), (h - .75, h)):
            s.cyl('y', (0, 0), r - .02, a, b, m, sides=sides, caps=(False, a < 1), on=lambda p: p.lift((p.y / p.h - .5) * -.08), hollow=a > 1)
        for i in range(sides):                                          # the rim from inside, seen over the far edge
            (a, b), (c, d) = ((math.sin(t), math.cos(t)) for t in (2 * math.pi * (i + e + .5) / sides for e in (0, 1)))
            o, q = r - .04, r - .5
            s.quad([(c * o, h, d * o), (c * q, h - .47, d * q), (a * q, h - .47, b * q), (a * o, h, b * o)], m, lambda p: p.lift(.03 - .1 * step(p.y, p.h * .3, p.h)))
        if diamond:                                                     # a warning label, on its point
            o, w_, y = r - .24, r * math.sin(math.pi / sides) - .06, h * .5

            def warn(p):
                d = np.abs(p.x - p.w / 2) + np.abs(p.y - p.h / 2)
                p.lay('#8a4038', step(np.abs(d - p.w * .41), .8, .5) * .9), mark(p, diamond, p.w / 2, p.h * .27, p.h * .46, '#33302b', worn=.1), p.lay(OLDRUST, step(p.cloud(5, 'off', octaves=2), .62, .75) * .4)
                p.cut(d > p.w * .5 - .2)
            s.quad([(-w_, y + w_, -o), (-w_, y - w_, -o), (w_, y - w_, -o), (w_, y + w_, -o)][::-1], 'paint:cream', warn, detail=2)
        if sign:                                                        # a sticker over the three strips to the front
            y0, y1, o = h * .375, h * .625, r - .24
            for j in (-1, 0, 1):
                a, c = (math.pi + 2 * math.pi * (j + e) / sides for e in (-.5, .5))

                def stuck(p, j=j):
                    x = p.x + (j + 1) * p.w
                    n = noise(p.H, p.W * 3, 7 * SS, 'torn', seed, octaves=4)[:, p.W * (j + 1):][:, :p.W]
                    e = np.minimum(np.minimum(x, p.w * 3 - x), np.minimum(p.y, p.h - p.y))
                    if j == 0: mark(p, sign, p.w / 2, p.h * .12, p.h * .76, '#8a4038' if sign == 'flame' else INK, worn=.12)
                    else: lines(p, 1.4, p.h * .2, p.w - 2.6, 4, p.h * .19, INK, .6, 1.4)
                    p.lift((n - .5) * .16), p.cut(step(n + step(e, 6, 0) * .22, .66, .7))
                s.quad([(math.sin(a) * o, y1, math.cos(a) * o), (math.sin(a) * o, y0, math.cos(a) * o), (math.sin(c) * o, y0, math.cos(c) * o), (math.sin(c) * o, y1, math.cos(c) * o)], 'paint:cream', stuck, detail=2)
        for q in (h * .335, h * .665):
            s.cyl('y', (0, 0), r - .32, q - .5, q, m, sides=sides, r2=r + .02, caps=(False, False), on=lambda p: p.lift(-.06)), s.cyl('y', (0, 0), r + .02, q, q + .5, m, sides=sides, r2=r - .32, caps=(False, False), on=lambda p: p.lift(.07))


@makes('oil_drum')
def oil_drum(k):
    def one(n: int) -> Solid:
        s = Solid('oil_drum' + ('', '_b', '_c', '_d')[n])
        if n == 0: drum(s, (8, 0, 8), 'mil:#50636d', band='#a08a44', sign='flame', rust=.3, seed=1, dents=((2.5, .8, 5),))
        if n == 1: drum(s, (8, 0, 8), 'mil:#878a7c', band='#75483b', diamond='flame', rust=.85, seed=2, dents=((3.5, .5, 7), (8, .75, 5)), lid='wet')
        if n == 2: drum(s, (8, 0, 8), f'mil:{OLIVE}', sign='drop', rust=.42, seed=3, dents=((5, .2, 4), (3.6, .84, 5)))
        if n == 3: drum(s, (8, 0, 8), 'mil:#5d5349', rust=1.05, seed=4, dents=((3, .55, 6),), lid='cut')
        return s
    looks(k, 'oil_drum', {'': [one(0), one(1), one(2), one(3)]})


def jerrycan(name: str, colour: str, sign: str = 'flame', stripe: str = '#a08a44', open_: bool = False, seed: int = 0) -> Solid:
    """A pressed steel can: two shells welded along the middle, a cross pressed into each side, three bars to carry it by, a
    spout with a clamp."""
    s = Solid(name)
    m = f'mil:{colour}'

    def flank(p):
        u, v = p.w, p.h
        e = p.box(5, 5, u - 5, v - 5, 1)
        a, b = (p.x - u / 2) / (u / 2 - 5), (p.y - v / 2) / (v / 2 - 5)
        x = np.minimum(np.abs(a - b), np.abs(a + b))
        cross = step(x, .24, .16) * e
        p.lift(-(p.box(3.4, 3.4, u - 3.4, v - 3.4, 1) - cross).clip(0) * .07)
        p.emboss(cross, .13, .17, 1.2)
        c = step(np.maximum(np.abs(a), np.abs(b)), .36, .3)
        p.emboss(c, .1, .13, 1.2), p.lay(tone(stripe), c * .85, .5), mark(p, sign, u / 2, v / 2 - 4.4, 8.6, INK, .08)
        corrode(p, step(p.y, v - 10, v) * .9, .35, seed, 16)
        scratch(p, 5 + seed * 3, v * .3, 14 + seed * 3, v * .38, '#a8a493', 1, .6)
    end = lambda p: (weep(p, (p.w * .3,), 0, (3, 9), strength=.45), corrode(p, step(p.y, p.h - 5, p.h) * .8, .3, seed))
    # body, narrower where it is rounded off at the foot and the shoulders
    s.box((5.5, .5, 4.4), (10.5, 8.2, 11.6), m, {'north': end, 'south': end}, only=('north', 'south'))
    s.box((5.5, .5, 4.4), (10.5, 8.2, 11.6), m, flank, only=('west', 'east'), detail=2)
    s.box((5.9, 0, 4.8), (10.1, .5, 11.2), m, skip=('down', 'up')), s.box((5.9, 8.2, 5), (10.1, 8.7, 11.2), m)
    s.box((5.5, 8.15, 4.4), (10.5, 8.2, 11.6), m, {'up': lambda p: p.lift(-p.box(1, 1, p.w - 1, p.h - 1, .3) * .05)}, only=('up',))
    s.box((7.82, .1, 4.12), (8.18, 8.45, 4.4), m, skip=('south',)), s.box((7.82, .1, 11.6), (8.18, 8.45, 11.88), m, skip=('north',))      # the weld
    for x in (6.3, 8, 9.7): s.tube(bend([(x, 8.5, 6.9), (x, 9.72, 7.1), (x, 9.72, 10.9), (x, 8.5, 11)], .7, 1), .27, m, sides=6, ends=False)
    with s.turned(('x', -24, (8, 8.4, 5.6))):                           # spout and clamp
        s.cyl('y', (8, 5.8), .95, 8.2, 9.5, m, sides=8, caps=(False, True), cap=(lambda p: p.lay('#15181a', p.disc(p.w / 2, p.h / 2, p.w * .36))) if open_ else None)
        if not open_: s.cyl('y', (8, 5.8), 1.15, 9.5, 10, 'steel', sides=8), s.box((7.6, 9.9, 4.5), (8.4, 10.25, 7.1), 'steel', skip=('down',))
    if open_:
        s.box((7.2, 8.72, 6.4), (8.8, 10.5, 6.9), 'steel')
        s.tube([(9.6, 8.9, 7.2), (10.8, 7.2, 6.8), (11.2, 4, 7), (11, 2, 7.6)], .22, 'hemp', sides=3, ends=False)
    return s


@makes('fuel_jerrycan')
def fuel_jerrycan(k):
    looks(k, 'fuel_jerrycan', {'': [jerrycan('fuel_jerrycan', '#6d4a40'), jerrycan('fuel_jerrycan_b', OLIVE, open_=True, seed=2)]})


# --- Pallets -------------------------------------------------------------------------------------------------------


def pallet(s: Solid, h: float = 2.8, gone=(), m: str = 'bare', seed: int = 0, blocks: bool = False) -> None:
    """A wooden pallet that fills a block, its open ends to the front and back: boards across on three runners. {@code gone}:
    boards that are missing; {@code blocks}: runners of single blocks, for one that is looked at by itself."""
    t, foot = .85, .7
    wear = lambda p: (nails(p, [(x, p.h / 2 + o) for x in (3.2, 16, 28.6) for o in (-1.1, 1.1)], .5, 0), dust(p, much=.3), scratch(p, 10 + seed, 2, 17 + seed, 3, '#b5a88c', .7, .4))
    n = 6
    w = (16 - .5 * (n - 1)) / n
    for i in range(n):
        if i in gone: continue
        z = i * (w + .5)
        s.box((.05 + (i * 7 % 3) * .06, h - t, z), (15.95 - (i * 5 % 3) * .06, h, z + w), m, {'up': wear, 'west': grain, 'east': grain}, skip=(), loose=True)
    for x in (.3, 7, 13.6):
        s.box((x, 0, .15), (x + 2.1, foot, 15.85), m, {'north': grain, 'south': grain}, skip=('down',), loose=True)
        if blocks:
            for z in (.35, 6.7, 13): s.box((x + .15, foot, z), (x + 1.95, h - t - .75, z + 2.6), m, {'north': grain, 'south': grain}, skip=('down',), loose=True)
            s.box((x, h - t - .75, .1), (x + 2.1, h - t, 15.9), m, {'north': grain, 'south': grain}, skip=('up',), loose=True)
        else:
            s.box((x + .2, foot, .25), (x + 1.9, h - t, 15.75), m, {'north': grain, 'south': grain}, skip=('down', 'up'), loose=True)


def _pallet(n: int) -> Solid:
    s = Solid('supply_pallet' + ('', '_b', '_c')[n])
    if n == 0: pallet(s, 4, blocks=True)
    if n == 1:                                                          # one board snapped, half of it gone, nails left standing
        pallet(s, 4, (3,), seed=5, blocks=True)
        w = (16 - 2.5) / 6
        with s.turned(('z', 7, (.1, 3.2, 0)), ('y', -4, (1.4, 0, 9))): s.box((.1, 3.2, 3 * (w + .5)), (6.4, 4.02, 3 * (w + .5) + w), 'bare', {'up': lambda p: (nails(p, [(3, 2), (3, 4)], .5, 0), p.lift(p.box(p.w - 2, 0, p.w, p.h, 1) * .12)), 'east': lambda p: p.lift(.1)}, loose=True)
        for z in (9, 9.9): s.tube([(14.5, 3.1, z - .2), (14.6, 3.9, z - .2)], .09, 'rust', sides=3)
        with s.turned(('y', 38, (0, 0, 0)), move=(10.6, 4.02, 5)): s.box((-3, 0, -.9), (3.2, .8, .9), 'bare', {'west': grain, 'east': lambda p: p.lift(.1)}, skip=('down',), loose=True)
    if n == 2:                                                          # left out in the wet: moss, a strap, a scrap of film
        pallet(s, 4, (), seed=9, blocks=True)
        s.quad([(3.1, 4.05, 1.4), (3.4, 4.05, 9.4), (4.1, 4.05, 9.4), (3.8, 4.05, 1.4)], 'plastic:#3d4443', both=False), s.quad([(3.1, 4.04, 1.4), (3.8, 4.04, 1.4), (3.7, .6, -.0), (3, .6, .0)][::-1], 'plastic:#3d4443', both=True)
        s.quad([(9.2, 4.06, 6.2), (8.4, 4.06, 11), (12.4, 4.06, 12.2), (13.6, 4.06, 7.4)], 'wrap', lambda p: p.cut(1 - step(p.cloud(6, 'rag', octaves=3) + .9 - np.hypot(p.x - p.w / 2, p.y - p.h / 2) / (p.w * .5), .32, .36)))
        s.quad([(.4, 4.07, 10.6), (.2, 4.07, 15.9), (6, 4.07, 15.9), (4.6, 4.07, 11)], 'flat:#5a6049', lambda p: (p.lift((p.cloud(3, 'tufts', octaves=3) - .5) * .22), p.lay('#3f4634', step(p.cloud(5, 'deep', octaves=2), .5, .65) * .5)) and p.cut(1 - step(p.cloud(5, 'moss', octaves=4) * .8 + (1 - p.x / p.w) * .3 + p.y / p.h * .3, .62, .66)))
    return s


@makes('supply_pallet')
def supply_pallet(k):
    looks(k, 'supply_pallet', {'': [_pallet(0), _pallet(1), _pallet(2)]})


def _carton_side(kind: str):
    """What is printed on an export carton, at twice the fineness."""
    def fn(p):
        p.lay('#a99a72', p.box(p.w / 2 - 3.4, 0, p.w / 2 + 3.4, 7, .3) * .55)
        if kind == 'up': mark(p, 'up', p.w * .5 - 7, p.h * .34, 13), mark(p, 'glass', p.w * .5 + 8, p.h * .34, 13)
        if kind == 'rain': mark(p, 'rain', p.w * .5 - 8, p.h * .34, 13), mark(p, 'up', p.w * .5 + 7, p.h * .34, 13)
        if kind == 'label':
            x0, y0 = p.w - 17, p.h - 16
            p.lay(tone('white'), p.box(x0, y0, x0 + 14, y0 + 12, .1), .6), lines(p, x0 + 1.6, y0 + 1.8, 9, 2, 2.2, INK, .7)
            p.lay('#33342f', p.box(x0 + 1.6, y0 + 6.8, x0 + 12.4, y0 + 10.4, .1) * p.every(1.9, .9, 'x', .3, .1) * .9)
            text(p, '08', 5, p.h * .36, 12, INK, worn=.15)
        if kind == 'band': p.lay(tone('#4f6b7a'), p.box(-1, p.h * .62, p.w + 1, p.h * .8, .2) * .75, .5), text(p, '16', p.w * .5, p.h * .22, 12, '#4f6b7a', anchor='middle', worn=.15)
    return fn


def _export_wrapped() -> Solid:
    """Cartons on a pallet in stretch wrap; the film is torn open at one corner and a carton has been taken."""
    s = Solid('export_supply_pallet')
    pallet(s, 2.6)
    a, b, m = .55, 15.45, 8.05

    def film(x_joint=None, rows=(), rip=None, label_=None):
        """The wrapped side: the cartons' edges show through, {@code rip} is where it is torn (a mask)."""
        def fn(p):
            for x in x_joint or (): p.lift(-p.box(x - .5, 0, x + .5, p.h, .5) * .11)
            for y in rows: p.lift(-p.box(0, y - .5, p.w, y + .5, .5) * .11)
            if label_:
                x0, y0 = label_
                p.lay(tone('white'), p.box(x0, y0, x0 + 9, y0 + 7, .1) * .92, .55), lines(p, x0 + 1, y0 + 1.2, 6, 2, 1.7, INK, .6), p.lay('#33342f', p.box(x0 + 1, y0 + 4.4, x0 + 8, y0 + 6.2, .1) * p.every(1.6, .8, 'x', .3, .1) * .8)
            if rip:
                m_ = rip(p)
                q = materials.mat('card').paint().crop(9, 31, p.w, p.h)
                p.lab = p.lab * (1 - m_[..., None]) + q.lab * m_[..., None]
                p.lift(np.clip(p.shift(m_, -.8, -.8) - m_, 0, 1) * .16), p.lift(-np.clip(m_ - p.shift(m_, .9, .9), 0, 1) * .12)
        return fn
    rip = lambda p: step(p.x / p.w * 1.1 + (1 - p.y / p.h) * .5 + (p.cloud(8, 'rip', octaves=3) - .5) * .5, 1.0, 1.04)
    s.box((a, 2.6, a), (b, 8.9, b), 'wrap', {'north': film((15,), (), rip), 'south': film((15,), label_=(4, 3)), 'west': film((15,), (), lambda p: step((1 - p.x / p.w) + (1 - p.y / p.h) * .5 + (p.cloud(8, 'rip2', octaves=3) - .5) * .5, 1.08, 1.12)), 'east': film((15,))}, only=('north', 'south', 'west', 'east'))
    s.box((a, 2.6, a), (b, 8.9, b), 'card', {'up': lambda p: (p.lift(-p.box(-1, p.h / 2 - .4, p.w + 1, p.h / 2 + .4, .2) * .14), p.lay('#a99a72', p.box(-1, p.h / 2 - 1.8, p.w + 1, p.h / 2 + 1.8, .3) * .5))}, only=('up',))
    # the upper layer: the back half whole, the front half only to the east
    top = lambda p: (p.lift(-p.box(p.w / 2 - .5, 0, p.w / 2 + .5, p.h, .5) * .08), dust(p, much=.4), moss(p, step(np.hypot(p.x - p.w + 4, p.y - 3), 9, 0), .4))
    s.box((a, 8.9, m), (b, 15.6, b), 'wrap', {'north': None, 'south': film((15,), label_=(17, 4)), 'up': top}, skip=('down',))
    s.box((m, 8.9, a + .04), (b - .04, 15.55, m), 'wrap', {'north': film(label_=(3, 3)), 'west': film(rip=lambda p: step(p.x / p.w + (p.cloud(7, 'rip3', octaves=3) - .5) * .5, .72, .66)), 'up': top}, skip=('down', 'south'))
    with s.turned(('y', 6, (4, 0, 4.4))):
        s.box((1.4, 8.92, 1.6), (7.2, 12.3, 7), 'card', {'north': _carton_side('band'), 'west': _carton_side('label')}, only=('north', 'south', 'west', 'east'), loose=True, detail=2)
        s.box((1.4, 8.92, 1.6), (7.2, 12.3, 7), 'card', {'up': lambda p: (p.lift(-p.box(p.w / 2 - .4, 0, p.w / 2 + .4, p.h, .2) * .16), p.lay('#a99a72', p.box(p.w / 2 - 1.7, 0, p.w / 2 + 1.7, p.h * .6, .3) * .6))}, only=('up',), loose=True)
    # what is left of the film there, and two bands
    rag = lambda k_: lambda p: (p.lift(.05), p.cut(step(p.y / p.h + (p.cloud(4, 'rag', k_, octaves=3) - .5) * .9, .74, .8)))
    s.quad([(8.1, 15.5, .4), (8.2, 9.5, -.0), (4.8, 10.2, .0), (6.4, 15.0, .5)], 'wrap', rag(1), both=True)
    s.quad([(6.6, 9.1, .42), (6.2, 4.2, .0), (1.2, 3.8, .1), (.7, 9, .45)], 'wrap', rag(2), both=True)
    for x in (11.4,):
        strap(s, [(x, 2.2, .3), (x, 15.7, .42), (x, 15.78, 1), (x, 15.78, 15), (x, 15.7, 15.6), (x, 2.2, 15.7)], .8, 'plastic:#3d4a50')
    return s


def _export_tarp() -> Solid:
    """The same under a blue sheet, roped down. A carton has gone from under it, and rain stands in the hollow; the wind has
    folded up the corner there."""
    s = Soft('export_supply_pallet_b')
    pallet(s, 2.6)
    s.box((.9, 2.6, .9), (15.1, 8.8, 15.1), 'card', {'north': lambda p: (p.lift(-p.box(p.w / 2 - .5, 0, p.w / 2 + .5, p.h, .4) * .14), mark(p, 'up', 5, 4, 6), mark(p, 'glass', 10, 4, 6)), 'east': lambda p: (p.lift(-p.box(p.w / 2 - .5, 0, p.w / 2 + .5, p.h, .4) * .14), mark(p, 'rain', p.w - 6, 4, 6))}, only=('north', 'south', 'west', 'east'))
    filled(s, (.9, 8.8, 10.6), (15.1, 13.4, 15.1)), filled(s, (.9, 8.8, .9), (6.8, 12.2, 10.6))
    m = 'sheeting:#74838a'
    g = (.5, 4.2, 8, 11.8, 15.5)
    top_ = [[(x, y, z) for x, y in zip(g, ys)] for z, ys in zip(g, ((13.2, 13.7, 12.3, 9.9, 9.7), (13.8, 14.1, 12.7, 9.5, 9.8), (14.1, 14.2, 13.8, 12.6, 12.1), (14.4, 14.8, 14.7, 14.8, 14.5), (13.9, 14.3, 14.2, 14.5, 14)))]
    pool = lambda at: np.hypot((at[0] - 11.6) * .9, at[2] - 4.4) + .35 * np.sin(at[0] * 1.9) + .3 * np.sin(at[2] * 2.3 + 1)

    def over(p, at):
        for c in (at[0] - 5.3, at[0] - 10.7, at[2] - 5.6, at[2] - 10.9): p.lift(-step(np.abs(c), .3, .05) * .05), p.lift(step(np.abs(c - .35), .3, .05) * .05)      # it was folded once
        q = pool(at)
        p.lay('#4f5f60', step(q, 2.7, 2.45) * .75), p.lay('#a3b0ae', step(np.abs(q - 2.75), .25, .1) * .3), p.lay('#a9b8b8', step(np.abs(at[0] + at[2] * .4 - 13), .35, .2) * step(q, 2.1, 1.9) * .5)
        for x, z, t in ((10.4, 5.2, .3), (12.4, 3.4, 1.9), (11.9, 5.6, 2.8), (10.2, 3.2, 1.2), (6.1, 9.6, .8)): p.lay('#75603f', step(np.hypot((at[0] - x) * np.cos(t) + (at[2] - z) * np.sin(t), ((at[2] - z) * np.cos(t) - (at[0] - x) * np.sin(t)) * 2.2), .62, .5) * .9)
        dust(p, much=.3)
    skin(s, top_, m, over, inner=(8, 0, 8))
    # the hanging sides, all the way round: out and in by turns, the hem down and up again
    round_ = [(x, .5) for x in np.linspace(.5, 15.5, 7)[:-1]] + [(15.5, z) for z in np.linspace(.5, 15.5, 7)[:-1]] + [(x, 15.5) for x in np.linspace(15.5, .5, 7)[:-1]] + [(.5, z) for z in np.linspace(15.5, .5, 7)[:-1]]
    high = lambda x, z: float(np.interp(x, g, [np.interp(z, g, [r[i][1] for r in top_]) for i in range(5)]))
    cols = []
    for i, (x, z) in enumerate(round_ + round_[:1]):
        i %= 24
        d = np.array([(-1. if x < .6 else 1. if x > 15.4 else 0.), 0, (-1. if z < .6 else 1. if z > 15.4 else 0.)])
        corner = i % 6 == 0
        r = np.random.default_rng(510 + i)
        out = .46 if corner else (.42 if i % 2 else .02)
        hem = 3.6 + r.normal(0, .25) - (.5 if corner else 0)
        up = {4: 1.3, 5: 3.4, 6: 5.4, 7: 3.2, 8: 1.1}.get(i, 0)             # the corner that is blown up
        y0 = high(x, z)
        slip = np.array([d[2] * -1, 0, d[0]]) * r.normal(0, .3) * (not corner)
        a = np.array([x, y0, z]) - d * .12 * (i % 2)                   # (never two neighbours in one plane)
        mid = a * (1, 0, 1) + (0, y0 * .52 + (hem + up) * .48, 0) + d * (out * .75 if not corner else .3) + slip * .5
        end = a * (1, 0, 1) + (0, hem + up, 0) + d * out + slip
        cols.append([a, mid, end + (end - mid) / np.linalg.norm(end - mid) * -.8, end - d * .07])

    def side(p, at, i):
        far = lambda c: np.hypot(at[0] - c[1][0], at[2] - c[1][2])      # dark in the folds, light on their backs
        for j in (i, i + 1): p.lift(step(far(cols[j]), 1.7, 0) * (.07 if j % 2 else -.095) * step(at[1], cols[i][0][1], cols[i][0][1] - 4) * (j % 6 != 0))
        p.lift(-step(np.abs(at[1] - 9.4), .3, .05) * .05), p.lift(step(np.abs(at[1] - 9.05), .3, .05) * .05)
        p.lay('#8f9b95', p.patches(.2, 12, 'chalk', edge=.5) * .2), p.lay(GRIME, step(at[1], 7, 3.5) * .28, .7)
        weep(p, (p.w * .5,), 0, (3, 8), strength=.2, colour=GRIME)
    rows = [[c[j] for c in cols] for j in range(4)]
    for i in range(24): skin(s, [r_[i:i + 2] for r_ in rows[:3]], m, lambda p, at, i=i: side(p, at, i), inner=(8, 8, 8))

    def hemmed(p, at):                                                  # turned over twice and stitched, eyelets in it
        p.lift(.03), p.lift(-p.box(-1, 0, p.w + 1, .6, .1) * .15), p.lay(GRIME, .22 + 0 * p.x, .7), p.lay('#bdbba8', p.disc(p.w / 2, p.h * .55, .8, .1) * .9, .55), p.lay('#1d2324', p.disc(p.w / 2, p.h * .55, .35, .1) * .9)
    skin(s, rows[2:], m, hemmed, inner=(8, 8, 8))
    lift_ = [i for i in range(24) if i in (3, 4, 5, 6, 7, 8)]
    for i in lift_: skin(s, [[cols[i][j] - (cols[i][1] * (1, 0, 1) - (8, 0, 8)) / 90, cols[i + 1][j] - (cols[i + 1][1] * (1, 0, 1) - (8, 0, 8)) / 90] for j in (1, 3)], m, lambda p, at: p.lift(-.16), inner=tuple((cols[i][2] - (8, 0, 8)) * (9, 1, 9) + (8, 0, 8)))      # and its back
    # the ropes, over it and down to the pallet
    for x, up in ((4.2, 0), (11.8, 1)):
        line = [(x, 1.7, .02), (x, 5, .1), (x, high(x, .5) + .05, .1)] + [(x, high(x, z) + .22, z) for z in (4.2, 8, 11.8)] + [(x, high(x, 15.5) + .05, 15.9), (x, 5, 15.9), (x, 1.7, 15.98)]
        s.tube(line, .2, 'hemp', sides=4, ends=False)
    s.tube([(.02, 1.7, 9), (.1, 5, 9), (.1, high(.5, 9) + .06, 9), (4.2, high(4.2, 9) + .5, 9), (8, high(8, 9) + .3, 9), (11.8, high(11.8, 9) + .55, 9), (15.9, high(15.5, 9) + .06, 9), (15.9, 5, 9), (15.98, 1.7, 9)], .2, 'hemp', sides=4, ends=False)
    with s.turned(('y', 20, (4.2, 0, 9))): s.box((3.7, high(4.2, 9) + .1, 8.5), (4.7, high(4.2, 9) + .85, 9.5), 'hemp', skip=('down',))      # the knot, an end of it
    s.tube([(4.5, high(4.2, 9) + .5, 8.7), (6, high(6, 7) + .25, 7), (6.2, high(6.2, 5) + .22, 5)], .17, 'hemp', sides=3)
    return s


@makes('export_supply_pallet')
def export_supply_pallet(k):
    looks(k, 'export_supply_pallet', {'': [_export_wrapped(), _export_tarp()]})


# --- Crates --------------------------------------------------------------------------------------------------------


def _crate(n: int) -> Solid:
    """A sawn timber packing case that fills its block: boards inside a frame nailed on, on three runners."""
    s = Solid('shipping_crate' + ('', '_b', '_c')[n])
    m = 'bare'
    ink = '#3f4644'
    e = .7
    boards = (lambda *a, **k: None) if n == 2 else globals()['boards']  # the third is sheathed in ply
    lit = lambda p: p.lift(.035)

    def front(p):
        boards(p, 4, 'y', (n, 'n'), .07)
        if n == 0: [mark(p, q, p.w * .5 + o, 12, 14.5, INK, worn=.15, strength=.75) for q, o in (('up', -14.5), ('glass', 0), ('rain', 14.5))], lines(p, p.w * .5 - 18, 33, 36, 2, 3.8, INK, .55, 1.6)
        if n == 1:
            text(p, '64', p.w * .5 - 18, 9, 17, ink, worn=.2)
            hole = p.box(-2, p.h * .5 + 1, p.w + 2, p.h * .75 - .6, .3)                  # a board is out: straw in the dark behind
            p.lay('#15140f', hole)
            straw(p, hole, 1)
        if n == 2: text(p, '9', p.w * .5 - 15, 9, 17, '#7d4038', worn=.2), mark(p, 'up', p.w * .5 + 6, 9, 16, INK), lines(p, p.w * .5 - 15, 36, 30, 2, 4, INK, .6, 1.7)
        weep(p, (9, p.w - 9), 2, (8, 18), (1.4, 3), OLDRUST, .3)
    back = lambda p: (boards(p, 4, 'y', (n, 's'), .07), text(p, ('17', '64', '9')[n], p.w * .5, 7, 14, ink, anchor='middle', worn=.2))
    side = lambda p: boards(p, 4, 'y', (n, 'w'), .07)
    lo, hi = (e, .8, e), (16 - e, 15.1, 16 - e)
    core = 'sheathing' if n == 2 else m
    s.box(lo, hi, core, {'south': back, 'west': side, 'east': side}, only=('south', 'west', 'east', 'down'))
    s.box(lo, hi, core, {'north': front}, only=('north',), detail=2)
    s.box((.05, 15.1, .05), (15.95, 15.5, 15.95), m, {'up': lambda p: (boards(p, 5, 'x', (n, 'u'), .07), dust(p, much=.4), moss(p, step(np.hypot(p.x - (3 if n else p.w - 3), p.y - p.h + 3), 11, 0), .5 if n < 2 else 0))}, skip=('down',))
    v = lambda p: (lit(p), nails(p, [(p.w / 2 + o, y) for y in (2.4, p.h - 2.4) for o in (-1, 1)] + [(p.w / 2, p.h / 2)], .55, .4))
    w = 2.1
    for z0, z1, f, g in ((.02, e, 'south', 'north'), (16 - e, 15.98, 'north', 'south')):
        for x in (.02, 16 - w - .02): s.box((x, .8, z0), (x + w, 15.1, z1), m, {g: v}, skip=(f, 'down', 'up'), loose=True)
        a, b = (.1, z1) if z0 < 8 else (z0, 15.9)
        for y in (.85, 15.1 - w): s.box((w + .02, y, a), (16 - w - .02, y + w, b), m, {g: lit}, skip=(f, 'west', 'east'), loose=True)
        if n == 2: s.box((w + .02, 7.1, a), (16 - w - .02, 8.7, b), m, {g: lit}, skip=(f, 'west', 'east'), loose=True)
    for x0, x1, f, g in ((.02, e, 'east', 'west'), (16 - e, 15.98, 'west', 'east')):
        for z in (e, 16 - e - w): s.box((x0, .8, z), (x1, 15.1, z + w), m, {g: v}, skip=(f, 'down', 'up', 'north' if z < 8 else 'south'), loose=True)
        a, b = (.1, x1) if x0 < 8 else (x0, 15.9)
        for y in (.85, 15.1 - w): s.box((a, y, e + w), (b, y + w, 16 - e - w), m, {g: lit}, skip=(f, 'north', 'south'), loose=True)
        if n != 2:                                                      # a brace across, tucked behind the frame
            with s.turned(('x', 45 if (x0 < 8) == (n == 0) else -45, (8, 8.35, 8))): s.box((a + .12 if x0 < 8 else a, 7.4, .2), (b if x0 < 8 else b - .12, 9.3, 15.8), m, {g: lit}, only=(g, 'up', 'down'), loose=True)
    for x in (3.4, 10.8) if n != 1 else (3.4,): s.box((x, 15.5, .3), (x + 1.8, 15.98, 15.7), m, {'up': lambda p: (nails(p, [(p.w / 2, y) for y in (2.6, 10, 19, 27)], .55, 0), dust(p, much=.35))}, skip=('down',), loose=True)
    for z in (1, 6.9, 12.8): s.box((.3, 0, z), (15.7, .8, z + 2.2), m, {'west': grain, 'east': grain}, skip=('down', 'up'), loose=True)
    if n == 1:                                                          # the board, split, hanging by its last nail, and the straw
        with s.turned(('z', -13, (13.2, 6.6, 0)), ('y', 5, (13.2, 0, 0))): s.box((4.6, 5.4, -.62 + .7), (13.6, 7.6, .52), m, {'north': lambda p: (nails(p, [(2.4, p.h / 2)], .55), scratch(p, p.w * .55, 2, p.w, 2.6, '#2b241b', .8, .8)), 'east': grain}, loose=True)
        s.box((10.9, 15.5, 1), (12.6, 15.98, 14), m, {'up': lambda p: nails(p, [(p.w / 2, y) for y in (3, 22)], .55, 0)}, skip=('down',), loose=True)
        tuft = lambda p: (p.fill(tone('#8f8260'), .5), p.cut(1 - straw_mask(p)))
        for q in ([(10.4, 8.6, .9), (10, 4.6, .0), (5.6, 5.2, .1), (6.2, 8.4, .9)], [(7.4, 8.2, .8), (6.4, 3.6, .3), (3.2, 4.8, .15), (4.4, 8.2, .8)]): s.quad(q, 'flat:#8f8260', tuft, both=True)
    return s


def straw_mask(p) -> np.ndarray:
    r = p.rng('straw')
    out = [(r.random() * p.w, -1, r.random() * p.w, p.h * (.45 + .6 * r.random())) for _ in range(int(p.w * 1.3))]
    return p.draw(lambda d, at: [d.line([at(a, b), at((a + c) / 2 + 1, e * .5), at(c, e)], fill=255, width=round(.75 * SS)) for a, b, c, e in out])


def straw(p, where, key) -> None:
    """Wood wool in a hole."""
    r = p.rng('wool', key)
    q = [(r.random() * p.w, r.random() * p.h, r.normal(0, .7), 3 + r.random() * 7) for _ in range(int(p.w * p.h / 6))]
    for i, c in enumerate(('#463f2c', '#6f6448', '#8f8260')):
        p.lay(c, p.draw(lambda d, at: [d.line([at(x, y), at(x + np.cos(a) * n, y + np.sin(a) * n)], fill=255, width=3) for x, y, a, n in q[i::3]]) * where * .9)


@makes('shipping_crate')
def shipping_crate(k):
    looks(k, 'shipping_crate', {'': [_crate(0), _crate(1), _crate(2)]})


# --- Racks for goods -----------------------------------------------------------------------------------------------


GREY = 'mil:#818880'                                                    # the shelves' paint, once a pale grey
HOLE = '#22272a'
materials.PLAIN.setdefault('shelf end', lambda: Mat(lambda: _worn_paint('#6f766f'), edge=0, grime=.12, ao=0))      # it lies within its own shelf, where all is dark


def bin_(s: Solid, at, size=(4, 3, 5.4), colour: str = '#4f6472', turn: float = 0, fill=None, lying: bool = False) -> None:
    """A plastic parts bin, its low lip to the north."""
    x, y, z = at
    w, h, d = size
    m, t = f'poly:{colour}', .3
    with s.turned(*([('x', -90, (0, 0, 0))] if lying else []), ('y', turn, (0, 0, 0)), move=(x, y + (d / 2 if lying else 0), z)):
        s.box((-w / 2, 0, -d / 2), (w / 2, h * .5, -d / 2 + t), m, {'north': lambda p: (patch(p, p.w * .25, p.h * .3, p.w * .75, p.h * .8, 'cream', .15, .55))}, skip=('down',) if not lying else (), loose=True)
        s.box((-w / 2, 0, d / 2 - t), (w / 2, h, d / 2), m, skip=('down',) if not lying else (), loose=True)
        for a, b, f in ((-w / 2, -w / 2 + t, 'west'), (w / 2 - t, w / 2, 'east')):      # the sides slope down to the lip
            n = 1 if f == 'east' else -1
            q = [(a if n < 0 else b, h, d / 2 - t), (a if n < 0 else b, 0, d / 2 - t), (a if n < 0 else b, 0, -d / 2 + t), (a if n < 0 else b, h * .5, -d / 2 + t)]
            s.quad(q if n > 0 else q[::-1], m, both=True)
        s.box((-w / 2 + .05, 0, -d / 2 + t), (w / 2 - .05, h * .28 if fill else .3, d / 2 - t), m, {'up': fill or (lambda p: (p.lift(-.12), dust(p, much=.3)))}, only=('up', 'down') if lying else ('up',))


def bits(colour: str = '#8c8f8a', r: float = 1.1, seed: int = 0):
    """Bolts, nuts or fittings by the handful."""
    def fn(p):
        p.fill(tone('#2a2c2b'), .5)
        g = p.rng('bits', seed)
        for i in range(int(p.w * p.h / 3.4)):
            x, y, a = g.random() * p.w, g.random() * p.h, g.random() * 3.1
            if i % 3: p.lay(tone(colour), p.draw(lambda d, at: d.line([at(x - np.cos(a) * r * 1.6, y - np.sin(a) * r * 1.6), at(x + np.cos(a) * r * 1.6, y + np.sin(a) * r * 1.6)], fill=255, width=round(r * SS * .8))), .3 + .4 * g.random())
            else: p.lay(tone(colour if i % 2 else '#7d5a41'), p.disc(x, y, r) - p.disc(x, y, r * .4), .35 + .4 * g.random())
    return fn


def _post(s: Solid, x: float, back: bool = True, top: float = 16) -> None:
    """A slotted angle, front and back, its corner outwards."""
    hole = lambda p: slots(p, p.w * .5, 1, 4)
    for z, g, o in ((.8, 'north', 1), (15.1, 'south', -1)):
        z0, z1 = sorted((z, z + .24 * o))
        s.box((x, 0, z0), (x + 1.5, top, z1), GREY, {'north': hole, 'south': hole}, skip=('up', 'down'))
        z0, z1 = sorted((z + .24 * o, z + 1.5 * o))
        s.box((x, 0, z0), (x + .24, top, z1), GREY, hole, only=('west', 'east'))


def _pan(s: Solid, y: float, on=None, lip=None) -> None:
    """A pressed steel shelf, its edge folded down."""
    for side in ('west', 'east'):                                       # its end, inside the frame: only where the row ends
        with s.only(**{side: False}): s.box((.3, y - .95, 1.06), (15.7, y - .02, 14.84), 'shelf end', only=(side,), keep=True)
    s.box( (0, y - .95, 1.06), (16, y, 14.84), GREY, {'up': on or (lambda p: dust(p, much=.42)), 'north': lip or (lambda p: p.lift(-p.box(-9, p.h - .8, p.w + 9, p.h, .2) * .12)), 'down': lambda p: (p.lift(-.05), p.lift(p.every(16, 2, 'x', 8) * .06))}, skip=('west', 'east'))


def _industrial(name: str, low=None, high=None, top=None, shadows=((), ()), lip=None, pan2: bool = True) -> Solid:
    """Steel shelving, a row and a stack of it one frame: slotted angles at the ends and every second block, two pans to a block,
    a third on what is uppermost, straps crossed behind."""
    s = Solid(name, along='xy')

    def lid(n, more):
        def fn(p):
            weep(p, (1.4, p.w - 2), 1, (2, 7), (1.5, 3), OLDRUST, .35)
            dust(p, *shadows[n], much=.45)
            if more: more(p)
        return fn
    _pan(s, 2.1, lid(0, low), lip)
    if pan2: _pan(s, 10.1, lid(1, high))
    with s.only(up=False): _pan(s, 15.9, lambda p: (dust(p, much=.5), top(p) if top else None))
    with s.only(west=False): _post(s, .02)
    with s.only(west=True, every=('x', 2)): _post(s, .02)
    with s.only(east=False):
        with s.turned(('y', 180, (8, 0, 8))): _post(s, .1)
    with s.only(down=False):
        with s.only(west=False):
            for z in (.55, 13.3): s.box((-.0, 0, z), (1.9, .3, z + 2.1), 'iron', skip=('down',))
        with s.only(east=False):
            for z in (.55, 13.3): s.box((14.1, 0, z), (16, .3, z + 2.1), 'iron', skip=('down',))
    for odd in (0, 1):                                                  # a strap over two blocks and one level each way
        with s.only(every=('x', 2, odd)):
            for n in (0, 1):
                a, b = ((1.2, 8) if odd == 0 else (8, 14.8)) if n == 0 else ((14.8, 8) if odd == 0 else (8, 1.2))
                z = 15.3 + n * .14
                s.quad([(0, a + .4, z), (0, a - .4, z), (16, b - .4, z), (16, b + .4, z)], GREY, lambda p: bolt(p, 1.6 if odd == 0 else p.w - 1.6, p.h / 2, .6), both=True)
    for f, x in (('west', .4), ('east', 15.6)):                         # and one across each end
        with s.only(**{f: False}): s.quad([(x, 14.8, 1.4), (x, 13.9, 1.4), (x, 2.2, 14.6), (x, 3.1, 14.6)], GREY, both=True)
    return s


def _ind_empty(n: int) -> Solid:
    name = 'industrial_shelf_empty' + ('', '_b', '_c', '_d', '_e', '_f', '_g', '_h')[n]
    if n == 0: return _industrial(name, shadows=(((5, 4, 15, 14), (18, 3, 28, 12)), ((3, 3, 12, 13), (14, 5, 27, 16))))
    if n == 1: return _industrial(name, lambda p: scratch(p, 6, 22, 23, 20, '#a9aca3', .8, .5), lambda p: p.lay(OLDRUST, step(np.hypot(p.x - 21, p.y - 8), 5.6, 5) * (1 - step(np.hypot(p.x - 21, p.y - 8), 4.6, 4)) * .6), shadows=(((9, 12, 25, 24),), ((17, 3, 27, 14),)), lip=lambda p: (dent(p, 20, .8, 5, .12), patch(p, 6, .3, 11, 1.6, 'white', .3, .55)))
    if n == 2:                                                          # rain has come through: rust in the middle of each pan
        wet = lambda p: (p.lay(OLDRUST, step(np.hypot(p.x - 14, (p.y - 13) * 1.2) / 15 + (p.cloud(6, 'wet', octaves=4) - .5) * .9, .7, .45) * .75, .35 + .4 * p.cloud(4, 'wet2', octaves=3)))
        return _industrial(name, wet, wet, lambda p: moss(p, step(np.hypot(p.x - 14, p.y - 14), 13, 2), .5), lip=lambda p: weep(p, (9, 15, 20), 0, (1, 2), (1, 3), OLDRUST, .6))
    if n == 3:                                                          # some angle iron and a flat carton
        s = _industrial(name, shadows=(((4, 3, 12, 10),), ((19, 4, 28, 18),)))
        carton(s, (10.4, 2.1, 8.6), (7.2, .9, 9), 7, open_=False)
        with s.turned(('y', 9, (0, 0, 0)), move=(8, 10.1, 11.6)): s.box((-7.4, 0, -.6), (7.2, .22, .9), GREY, lambda p: p.lift(-.03), skip=('down',), loose=True), s.box((-7.4, .22, .68), (7.2, 1.4, .9), GREY, {'north': lambda p: p.lift(-p.every(4, 2, 'x', 1, .1) * p.box(-1, p.h * .35, p.w + 1, p.h * .65, .1) * .16)}, skip=('down',), loose=True)
        return s
    if n == 4:                                                          # two bins, one of them on its face
        s = _industrial(name, shadows=(((16, 3, 25, 14),), ((3, 3, 12, 14), (13, 3, 21, 14))))
        bin_(s, (3.6, 2.1, 5.2), (4.2, 3.2, 6), '#4c6271', 3, bits(seed=1)), bin_(s, (12, 10.1, 8.6), (4.2, 3.2, 6), '#8a4a3c', -21)
        return s
    if n == 5:                                                          # a coil of cable over the edge
        s = _industrial(name, shadows=(((5, 6, 19, 20),), ((3, 3, 13, 10),)))
        def turns(p):
            q = np.hypot(p.x - p.w / 2, p.y - p.h / 2) + (p.cloud(9, 'loose', octaves=2) - .5) * 2
            p.lift(np.sin(q * 2.6) * .09), p.lay(DUST, np.clip(np.sin(q * 2.6), 0, 1) * .3), p.cut(p.disc(p.w / 2, p.h / 2, p.w * .24, .1))
        s.cyl('y', (10, 8), 3.7, 10.1, 11.3, 'rubber', sides=10, caps=(False, True), cap=turns, on=lambda p: p.lift(np.sin(p.y * 2.6) * .08))
        s.tube([(8.6, 11.2, 4.6), (6.4, 10.5, 2.8), (6, 10.35, .7), (5.7, 7.6, .4), (6.2, 5.4, .5)], .3, 'rubber', sides=3, ends=False)
        carton(s, (12.2, 2.1, 9.8), (5.2, 4, 5), -16, open_=True, crushed=1)
        return s
    if n == 6:                                                          # the upper pan has let go at one end
        s = _industrial(name, pan2=False, shadows=(((4, 4, 13, 14),), ()))
        with s.turned(('z', -15, (.4, 10, 0)), ('y', 1.5, (8, 0, 8))): s.box((.4, 9.2, 1.3), (15.6, 10.1, 14.5), GREY, {'up': lambda p: (dust(p, much=.45), dent(p, 18, 14, 7, .1), scratch(p, 22, 6, 29, 9, '#a9aca3', .8, .5))}, loose=True)
        tin(s, (12.6, 2.1, 3.4), '#7d5a41', 1.3, 2.6, lying=24)
        return s
    s = _industrial(name, lambda p: p.lay('#26231e', step(np.hypot(p.x - 21, p.y - 15) / 8 + (p.cloud(5, 'oil', octaves=3) - .5) * .7, 1, .8) * .7), shadows=((), ((5, 4, 15, 14), (17, 3, 27, 16))))   # an oil can and what ran out of it
    s.cyl('y', (10.4, 7.4), 2.1, 2.1, 6.4, 'mil:#7a5a3c', sides=8, caps=(False, True), on=lambda p: (patch(p, -1, p.h * .25, p.around + 1, p.h * .7, '#8f8a72', .3, .5), corrode(p, step(p.y, p.h * .7, p.h), .5)), cap=lambda p: p.lift(-(p.disc(p.w / 2, p.h / 2, p.w * .42) - p.disc(p.w / 2, p.h / 2, p.w * .32)) * .15))
    s.quad([(3, 10.16, 5), (2.6, 10.16, 11.4), (9.2, 10.16, 12), (9.8, 10.16, 5.6)], 'cloth:#6f665a', lambda p: (p.lift((p.cloud(5, 'fold', octaves=3, stretch=2) - .5) * .22), p.cut(1 - step(np.maximum(np.abs(p.x / p.w - .5), np.abs(p.y / p.h - .5)) + (p.cloud(5, 'edge', octaves=2) - .5) * .12, .47, .43))))
    return s


def _ind_full(n: int) -> Solid:
    name = 'industrial_shelf_stocked' + ('', '_b', '_c', '_d', '_e')[n]
    s = _industrial(name)
    if n == 0:                                                          # bins in front, an army box, cartons
        for i, (x, c) in enumerate(((2.5, '#4c6271'), (6.4, '#4c6271'), (10.3, '#8a4a3c'))): bin_(s, (x, 10.1, 4.6 + i % 2 * .3), (3.7, 2.9, 5.6), c, 0, bits(('#8c8f8a', '#7d6a4c', '#8c8f8a')[i], seed=i))
        carton(s, (13.6, 10.1, 6), (3.4, 4.6, 6), -5, '#4f6b7a')
        carton(s, (5, 10.1, 11.4), (7, 4, 4.4), 3)
        chest(s, (5.4, 2.1, 8), (9, 5.6, 6.6), WOODEN, 4, lambda p: text(p, '16', p.w * .5, 2, 10, PALE, anchor='middle', worn=.2), latches=(), seed=4)
        ammo_can(s, (12.9, 2.1, 6.6), 8, band='#a08a44', number='7')
    if n == 1:                                                          # paint and oil below, a case and a sack above
        for x, z, c in ((3, 4.4, '#7a5a3c'), (7.4, 4.8, '#50636d')):
            s.cyl('y', (x, z), 1.95, 2.1, 7.2, f'mil:{c}', sides=8, caps=(False, True), on=lambda p: (patch(p, -1, p.h * .25, p.around + 1, p.h * .7, '#a39e86', .3, .5), corrode(p, step(p.y, p.h * .75, p.h), .5)), cap=lambda p: p.lift(-(p.disc(p.w / 2, p.h / 2, p.w * .42) - p.disc(p.w / 2, p.h / 2, p.w * .32)) * .15))
        carton(s, (12.4, 2.1, 6.4), (5.4, 5.2, 6.4), 7, '#7d4038', crushed=1), carton(s, (5, 2.1, 11.2), (8, 4.6, 5), -2)
        hardcase(s, (5.4, 10.1, 7.4), (9, 4, 7), f'poly:{SAND}', 5, .6, (), (-3.2, 3.2), 0, bumper=1.1, feet=False, tops=False, end_handles=False)
        with s.turned(('y', -8, (0, 0, 0)), move=(12.8, 10.1, 7.4)):
            s.box((-2.6, 0, -4), (2.6, 2.3, 4), 'sack', {'up': lambda p: patch(p, 2, 4, p.w - 2, p.h - 5, '#5f6d57', .25, .4)}, skip=('down',), loose=True), s.box((-2.4, 2.3, -3.6), (2.5, 4.3, 3.8), 'sack', {'up': lambda p: patch(p, 2, 4, p.w - 2, p.h - 5, '#5f6d57', .25, .4)}, skip=('down',), loose=True)
    if n == 2:                                                          # rope, tins, machine parts
        for y, r_ in ((2.1, 3.1), (3.2, 2.95), (4.3, 3.05)): s.cyl('y', (4.4, 6.6), r_, y, y + 1.1, 'plastic:#7d7259', sides=10, caps=(False, y > 3), on=lambda p: p.lift(step(np.abs(p.y - p.h / 2), p.h * .3, p.h * .5) * .12 - .07), cap=lambda p: (p.lift(-step(np.abs(np.hypot(p.x - p.w / 2, p.y - p.h / 2) - p.w * .37), .8, .3) * .14), p.lay('#23201a', p.disc(p.w / 2, p.h / 2, p.w * .25)), p.lift((p.cloud(2, 'lay', octaves=2) - .5) * .08)))
        s.tube([(6.6, 5.6, 5), (7.3, 4, 3.7), (7.2, 2.4, 3.2), (5, 2.35, 2.4), (3.2, 2.35, 2.8)], .3, 'plastic:#7d7259', sides=4)
        with s.turned(('y', 14, (0, 0, 0)), move=(12, 2.1, 6.6)): _gearbox(s)
        for i, (x, z) in enumerate(((2.4, 3.4), (4.9, 3.2), (2.6, 6), (7.4, 3.5))): tin(s, (x, 10.1, z), ('#50636d', '#8a4a3c', '#7a6a44', '#50636d')[i], 1.1, 2.7)
        carton(s, (12, 10.1, 6.4), (6, 4.8, 7), -6, '#4f6b7a', open_=True), carton(s, (4.4, 10.1, 11), (6.4, 5, 5), 4)
        bin_(s, (5.6, 2.1, 12), (7, 3, 4), '#4c6271', 0)
    if n == 3:                                                          # tyres stood on edge, blankets folded, a crate that folds flat
        for i, (x, w, lean) in enumerate(((3, 2.3, 0), (5.5, 2.2, 3), (8.1, 2.4, 6))):
            with s.turned(('z', -lean, (x - 1, 2.1, 0))): _tyre(s, x, 5.55, 7.8 + i % 2 * .5, 3.42, w)
        carton(s, (12.6, 2.1, 6), (4.4, 5, 6.2), 5, '#4f6b7a'), carton(s, (12.4, 7.1, 6.2), (4, 1.3, 5), -8)
        tub(s, (1.9, 10.1, 2.6), (8.3, 13.7, 11), .35, 'poly:#5b6d74', 13.1, {'side': lambda p: ([p.lift(-p.box(x, 1.6, x + 2, p.h - 1.4, .1) * .1) for x in np.arange(1.4, p.w - 2, 3)], p.lift(p.box(-1, 0, p.w + 1, .9, .1) * .08))}, lambda p: (p.fill(tone('#6f6a55'), .5), p.lift((p.cloud(6, 'cloths', octaves=3) - .5) * .4)))
        for i, (c, o) in enumerate((('wool_grey', 0), ('wool', .15), ('wool_grey', -.1), ('wool_grey', .2))):
            s.box((9.5 + o, 10.1 + i * 1.02, 3 + o), (14.7 + o * .6, 11.05 + i * 1.02, 10.4), c, {'north': lambda p: p.lift(-p.box(-1, p.h / 2 - .3, p.w + 1, p.h / 2 + .3, .1) * .12), 'side': None}, skip=('down',), loose=True)
    if n == 4:                                                          # gone through already: one carton tipped out, a helmet left
        with s.turned(('z', 0, (0, 0, 0)), ('y', 12, (0, 0, 0)), move=(5, 2.1, 7)):
            tub(s, (-2.7, 0, -3), (2.7, 4.6, 3), .18, 'card', .3, None, lambda p: p.lift(-.25))
            for o, a in ((-1, 118), (1, -104)):
                with s.turned(('x', o * -35, (0, 4.6, o * 3))): s.box((-2.6, 4.6, min(o * 3, o * 5.2)), (2.6, 4.75, max(o * 3, o * 5.2)), 'card', loose=True)
        for x, z, t, c in ((9.6, 3.6, 24, '#8a4a3c'), (12.2, 5.4, -48, '#50636d'), (10.4, 7.4, 80, '#8a4a3c')): tin(s, (x, 2.1, z), c, 1.05, 2.6, lying=t)
        tin(s, (13.4, 2.1, 9.4), '#7a6a44', 1.05, 2.6)
        hat = 'poly:#a08b4a'
        s.cyl('y', (4.6, 6), 2.55, 10.1, 10.45, hat, sides=12), s.box((3, 10.1, 2.7), (6.2, 10.38, 4.2), hat, skip=('down', 'south'))
        for y0, y1, r0, r1 in ((10.45, 11.5, 2.15, 1.95), (11.5, 12.3, 1.95, 1.05)): s.cyl('y', (4.6, 6), r0, y0, y1, hat, sides=12, r2=r1, caps=(False, y1 > 12))
        s.box((4.1, 11.3, 4.1), (5.1, 12.6, 7.9), hat, skip=('down',))
        for i, (y, z) in enumerate(((10.95, 9.6), (10.95, 11.4), (12.45, 10.5))): s.cyl('x', (y, z), .82, 8.6 - i * .6, 15.2 - i * .5, 'card' if i != 1 else 'paper', sides=8, cap=lambda p: p.lay('#2a261e', p.disc(p.w / 2, p.h / 2, p.w * .32)))      # plans in their tubes
        carton(s, (12.4, 10.1, 5), (5, .8, 6), -9)
    return s


def _tyre(s: Solid, x: float, y: float, z: float, r: float, w: float) -> None:
    """A tyre stood on its tread, its axle along x; the middle of it at x, y, z."""
    def wall(p):
        q = np.hypot(p.x - p.w / 2, p.y - p.h / 2) / (p.w / 2)
        p.lift(step(np.abs(q - .72), .05, .02) * .1), p.lay('#0f1212', step(q, .56, .5)), p.lay('#5b5d58', step(np.abs(q - .57), .05, .02) * .5), dust(p, much=.2)
    s.cyl('x', (y, z), r, x - w / 2 + .35, x + w / 2 - .35, 'rubber', sides=12, on=lambda p: (p.lift(-p.every(2, .8, 'y', 1, .1) * .14), dust(p, much=.25)), caps=(False, False))
    for a, b, r0, r1 in ((x - w / 2, x - w / 2 + .35, r - .5, r), (x + w / 2 - .35, x + w / 2, r, r - .5)): s.cyl('x', (y, z), r0, a, b, 'rubber', sides=12, r2=r1, caps=(a < x - w / 2 + .1, b > x + w / 2 - .1), cap=wall)


def gear(s: Solid, axis: str, centre, r: float, lo: float, hi: float, m: str = 'steel', teeth: int = 10, hole: float = .3) -> None:
    """A gear wheel; its teeth stand out."""
    k = 'xyz'.index(axis)
    s.cyl(axis, centre, r, lo, hi, m, sides=teeth, cap=lambda p: (p.lay('#17191a', p.disc(p.w / 2, p.h / 2, p.w * hole / 2)), p.lift((p.disc(p.w / 2, p.h / 2, p.w * (hole / 2 + .1)) - p.disc(p.w / 2, p.h / 2, p.w * hole / 2)) * .12), p.lift(-(p.disc(p.w / 2, p.h / 2, p.w * .4) - p.disc(p.w / 2, p.h / 2, p.w * (hole / 2 + .1))) * .08), p.lay('#2a241c', p.patches(.3, 5, 'grease') * .5)))
    o = [i for i in range(3) if i != k]
    if axis == 'y': o = o[::-1]
    for i in range(teeth):
        a = 2 * math.pi * i / teeth
        c = np.zeros(3)
        c[o[0]], c[o[1]] = r * .98 * math.cos(a), r * .98 * math.sin(a)
        c0 = np.zeros(3)
        c0[o[0]], c0[o[1]] = centre if axis != 'y' else centre[::-1]
        u = c / np.linalg.norm(c)
        v = np.zeros(3)
        v[o[0]], v[o[1]] = -math.sin(a), math.cos(a)
        w = r * .17
        e = np.zeros(3)
        e[k] = 1
        A, B = c0 + c * .94, c0 + c + u * r * .2
        for f in (lo + .09, hi - .09):
            q = [A - v * w + e * f, B - v * w * .7 + e * f, B + v * w * .7 + e * f, A + v * w + e * f]
            n = np.cross(q[1] - q[0], q[3] - q[0]) @ e
            s.quad([tuple(z) for z in (q if (n > 0) == (f == hi - .09) else q[::-1])], m)
        for o_ in (-1, 1): s.quad(_facing([A + v * w * o_ + e * (hi - .09), B + v * w * .7 * o_ + e * (hi - .09), B + v * w * .7 * o_ + e * (lo + .09), A + v * w * o_ + e * (lo + .09)], v * o_), m)
        s.quad(_facing([B - v * w * .7 + e * (hi - .09), B - v * w * .7 + e * (lo + .09), B + v * w * .7 + e * (lo + .09), B + v * w * .7 + e * (hi - .09)], u), m)


def _facing(q, out):
    n = np.cross(q[1] - q[0], q[3] - q[0])
    return [tuple(z) for z in (q if n @ out > 0 else q[::-1])]


def _gearbox(s: Solid) -> None:
    """A cast gearbox with its shaft, taken off something: stands at 0, 0, 0."""
    m = 'mil:#5f6d6b'
    s.box((-3, 0, -2.2), (3, .7, 2.4), m, {'up': lambda p: bolts(p, 1.4)}, skip=('down',), loose=True)
    s.box((-2.4, .7, -1.8), (2.4, 4.4, 2), m, {'north': lambda p: (panel(p, 1.4, 1, p.w - 1.4, p.h - 1, up=.06), bolts(p, 2.1, 0, .7), weep(p, (4, 7), 3, (3, 6), colour='#2a241c', strength=.6))}, skip=('down',), loose=True)
    s.cyl('z', (0, 2.6), 1.5, -2.6, -1.8, m, sides=8, caps=(True, False), cap=lambda p: bolts(p, 1.7, 0, .5)), s.cyl('z', (0, 2.6), .5, -4, -2.6, 'steel', sides=6, caps=(True, False))
    s.box((-1.5, 4.4, -1), (1.5, 4.9, 1.2), m, skip=('down',), loose=True)


def _ind_down() -> Solid:
    """Gone over: the frame folded, both pans on one another, what was on them beneath."""
    s = Solid('industrial_shelf_collapsed', along='x')
    with s.turned(('z', 9, (0, 0, 0)), ('x', -4, (0, 0, 8)), move=(.3, .4, 0)): s.box((0, 0, 1.4), (15.4, .9, 14.6), GREY, {'up': lambda p: (dust(p, much=.45), dent(p, 9, 14, 8, .12), scratch(p, 12, 6, 27, 11, '#a9aca3', .8, .5))}, loose=True)
    with s.turned(('z', -13, (0, 0, 0)), ('y', 7, (8, 0, 8)), move=(.6, 6.2, .2)): s.box((0, 0, 1.2), (15.2, .9, 14), GREY, {'up': lambda p: (dust(p, much=.45), p.lay(OLDRUST, step(np.hypot(p.x - 20, p.y - 10) / 9 + (p.cloud(6, 'w', octaves=3) - .5) * .8, 1, .7) * .6))}, loose=True)
    hole = lambda p: slots(p, p.w * .5, 1, 4)
    for (x, z, a, b), h in (((.5, .4, -7, 3), 7.4), ((14.6, .6, 12, -4), 5.4), ((.6, 14.2, -5, -6), 6.4)):
        with s.turned(('z', a, (0, 0, 0)), ('x', b, (0, 0, 0)), move=(x + .4, 0, z)):
            s.box((0, 0, 0), (1.4, h, .24), GREY, {'north': hole, 'south': hole}, skip=('down',), loose=True), s.box((0, 0, .24), (.24, h, 1.4), GREY, hole, skip=('down', 'north'), loose=True)
    s.tube([(1.2, .5, 1), (7, .5, .3), (15.4, .9, 2.2)], .3, 'steel', sides=4)
    bin_(s, (10.4, .1, 2.6), (4.2, 3, 5), '#4c6271', 34, bits(seed=5))
    carton(s, (4.4, 5.6, 9), (5, 2.6, 4.6), 21, crushed=1)
    return s


@makes('industrial_shelf')
def industrial_shelf(k):
    e = [_ind_empty(n) for n in range(8)]
    looks(k, 'industrial_shelf', {'condition=empty': [e[0], (e[1], 9), (e[2], 2), *e[3:]], 'condition=stocked': [_ind_full(n) for n in range(5)], 'condition=collapsed': _ind_down()}, item='condition=stocked')


FADED, BEAM = 'mil:#96603c', 'mil:#566873'


def _lace(s: Solid, x: float) -> None:
    """What joins a pallet rack's front post to its back one: a zigzag of channel."""
    for a, b, za, zb in ((.8, 7.6, 2.4, 13.6), (8.2, 15.2, 13.6, 2.4)):
        o = x + (.09 if za > zb else 0)
        q = [(o, a + 1, za), (o, a, za), (o, b, zb), (o, b + 1, zb)]
        s.quad(q if za < zb else q[::-1], FADED, lambda p: p.lift(-p.box(-1, p.h * .3, p.w + 1, p.h * .7, .2) * .08), both=True)


def _pallet_rack(name: str, load=None) -> Solid:
    """Racking for a fork-lift: a bay two blocks long, a pair of box beams with a wire deck to each block's height."""
    s = Solid(name, along='xy')

    def hole(p):
        c = p.w * .5
        m = p.box(c - .7, 1, c + .7, p.h - 1, .3) * p.every(4, 1.3, 'y', 1.4, .3)
        p.lay(HOLE, m * .62)
        weep(p, (c,), 6, (6, 14), (1.4, 3), OLDRUST, .35)

    def post(x):
        for z in (.1, 13.7):
            s.box((x, 0, z), (x + 2, 16, z + 2.2), FADED, {'north': hole, 'south': hole, 'west': hole, 'east': hole}, skip=('up', 'down'))
        with s.only(up=False):
            for z in (.1, 13.7): s.box((x, 15.6, z), (x + 2, 16, z + 2.2), 'iron', {'up': lambda p: p.lay(HOLE, p.box(1, 1, p.w - 1, p.h - 1, .2) * .7)}, only=('up',))
        with s.only(down=False):
            for z in (.02, 13.5): s.box((x - (.09 if x < 8 else .3), 0, z), (x + (2.3 if x < 8 else 2.09), .35, z + 2.46), 'iron', {'up': lambda p: bolts(p, .8, 0, .5)}, skip=('down',))

    def beam(p):
        p.lift(-p.box(-9, p.h * .36, p.w + 9, p.h * .64, .4) * .08)
        scratch(p, 9, 1, 20, 1.6, '#a3a69d', 1, .55), scratch(p, 21, p.h - 1.4, 27, p.h - 1, '#a3a69d', .8, .5)

    def deck(p):
        wire = np.maximum(p.every(3.2, .75, 'x', 1.6, .15), p.every(5.4, 1, 'y', 1.2, .15))
        p.lift(-(1 - p.every(5.4, 1, 'y', 1.2, .15)) * .06), p.cut(1 - wire)
    for only_ in (None, 'top'):
        with s.only(**({'up': False} if only_ else {})):
            y = 13.4 if only_ else .7
            run(s, (0, y, .5), (16, y + 2.2, 1.9), BEAM, {'north': beam, 'south': beam}, end=1.9), run(s, (0, y, 14.1), (16, y + 2.2, 15.5), BEAM, {'north': beam, 'south': beam}, end=1.9)
            s.quad([(0, y + 2.29, 1), (0, y + 2.29, 15), (16, y + 2.29, 15), (16, y + 2.29, 1)], 'zinc', deck, both=True)
    with s.only(west=False): post(0), _lace(s, 1)
    with s.only(west=True, every=('x', 2)): post(0), _lace(s, 1)
    with s.only(east=False): post(14), _lace(s, 15)
    with s.only(west=False, down=False):                                # the guard a fork-lift has been into
        s.box((-.0, .35, -.0), (2.3, 4.4, .1), 'mil:#a08a44', {'north': lambda p: (stripes(p, 0, 0, p.w, p.h, '#a08a44', 'black', 6), dent(p, 2, 4, 3, .12))}, skip=('down',))
    if load: load(s)
    return s


def _load_crate(s):
    y = 2.96
    with s.turned(('y', 3, (0, 0, 0)), move=(6.2, y, 7.8)):
        s.box((-4, 0, -4.6), (4, 7.2, 4.6), 'bare', {'north': lambda p: (boards(p, 3), mark(p, 'up', p.w * .5, 7, 14, INK), lines(p, p.w * .5 - 7, 23, 14, 1, thick=1.4))}, only=('north',), loose=True, detail=2)
        s.box((-4, 0, -4.6), (4, 7.2, 4.6), 'bare', {'side': lambda p: boards(p, 4), 'up': lambda p: (boards(p, 4, 'x'), dust(p, much=.4))}, skip=('down', 'north'), loose=True)
        for z0, z1, f in ((-5, -4.6, 'south'), (4.6, 5, 'north')):
            for x in (-4, 2.6): s.box((x, 0, z0), (x + 1.4, 7.2, z1), 'bare_up', {'north': lambda p: nails(p, [(p.w / 2, 2), (p.w / 2, p.h - 2)], .5)}, skip=(f, 'down'), loose=True)
        for z in (-3.6, 2.2): s.box((-4.2, 7.2, z), (4.2, 7.7, z + 1.4), 'bare', {'up': lambda p: dust(p, much=.35)}, skip=('down',), loose=True)
    drum(s, (12.4, y, 5), 'mil:#5f6d70', 2.3, 6.8, rust=.35, seed=6, sides=8)
    carton(s, (12.6, y, 11), (5, 5, 5), -6, '#7d4038')


def _load_goods(s):
    y = 2.96
    carton(s, (4.6, y, 5.2), (6.6, 5.2, 7), 2, '#4f6b7a'), carton(s, (11.7, y, 5.4), (6.6, 5.2, 7), -3, '#4f6b7a')
    carton(s, (8.4, y + 5.2, 5.6), (6.8, 4.4, 7), 7, '#4f6b7a', open_=True)
    carton(s, (8, y, 11.8), (13, 6.6, 5), 0, None)
    s.quad([(13.4, y + 5.3, 1.5), (13.6, y + .4, 1.3), (10.4, y + .8, 1.3), (10, y + 5.3, 1.6)], 'wrap', lambda p: p.cut(step(p.y / p.h + (p.cloud(4, 'rag', octaves=3) - .5) * .9, .7, .76)), both=True)


def _load_sacks(s):
    y = 2.96
    side = lambda p: p.lift(-p.box(-1, p.h * .42, p.w + 1, p.h * .58, .5) * .05)
    up = lambda p: (patch(p, p.w * .25, p.h * .2, p.w * .75, p.h * .7, '#5f6d57', .25, .4), dust(p, much=.3))
    for i, (x, z, t, l) in enumerate(((4.4, 5, 4, 0), (4.6, 10.8, -3, 0), (11.6, 5.2, -5, 0), (11.4, 10.8, 3, 0), (4.6, 7.4, 91, 1), (10.9, 5.4, 7, 1), (7.6, 6.4, 12, 2))):
        with s.turned(('y', t, (0, 0, 0)), move=(x, y + l * 2.1, z)):
            s.box((-3.4, 0, -2.6), (3.4, 2.1 - (i % 3) * .06, 2.6), 'sack', {'up': up, 'side': side}, skip=('down',), loose=True)
    drum(s, (12.4, y + 2.1, 11.4), f'mil:{OLIVE}', 2.2, 6.4, rust=.4, seed=8, sides=8)


def _rack_down() -> Solid:
    """A beam has jumped its hooks: the deck hangs, the load has gone to the floor."""
    s = Solid('cargo_rack_collapsed', along='x')
    hole = lambda p: p.lay(HOLE, p.box(p.w * .5 - 1, 1, p.w * .5 + 1, p.h - 1, .1) * p.every(4, 1.7, 'y', 1.4, .15) * .8)
    for x, z, h, side in ((0, .1, 8, 'west'), (0, 13.7, 7.2, 'west'), (14, 13.7, 8, 'east')):
        with s.only(**{side: False}): s.box((x, 0, z), (x + 2, h, z + 2.2), FADED, hole, skip=('down',)), s.box((x + (.02 if x < 1 else -.3), 0, z - .08), (x + (2.3 if x < 1 else 1.98), .35, z + 2.28), 'iron', skip=('down', 'west' if x < 1 else 'east'))
    with s.only(east=False):
        with s.turned(('z', -24, (15, 0, 1)), ('x', 9, (15, 0, 1))): s.box((14, 0, .1), (16, 7.6, 2.3), FADED, hole, skip=('down',), loose=True)
    for z, a in ((.6, 17), (13.9, 11)):
        with s.turned(('z', -a, (0, 0, 0)), move=(1.2, 5.4, z)): s.box((0, 0, 0), (14.6, 2.1, 1.4), BEAM, {'north': lambda p: (p.lift(-p.box(-9, p.h * .36, p.w + 9, p.h * .64, .4) * .08), dent(p, 13, 2, 6, .14))}, loose=True)
    s.quad([(1.6, 7.6, 1.4), (1.6, 7.6, 14.4), (14.8, 4.8, 14.4), (14.6, 3.2, 1.4)], 'zinc', lambda p: p.cut(1 - np.maximum(p.every(3.2, .75, 'x', 1.6, .15), p.every(5.4, 1, 'y', 1.2, .15))), both=True)
    drum(s, (11, 0, 5.6), 'mil:#5f6d70', 2.3, 6.8, rust=.6, seed=7, sides=8, lying=True, turn=24)
    carton(s, (5, 0, 7), (6, 3.4, 6), -17, crushed=1)
    return s


@makes('cargo_rack')
def cargo_rack(k):
    looks(k, 'cargo_rack', {'condition=empty': _pallet_rack('cargo_rack_empty'), 'condition=stocked': [_pallet_rack('cargo_rack_stocked', _load_crate), _pallet_rack('cargo_rack_stocked_b', _load_goods), _pallet_rack('cargo_rack_stocked_c', _load_sacks)],
                            'condition=collapsed': _rack_down()}, item='condition=stocked')


def _ammo_shelf(n: int) -> Solid:
    """An armoury's shelf: olive angle iron, slatted decks, boxes below, cans above them, cartons on top."""
    s = Solid('ammo_shelf' + ('', '_b')[n], along='x')
    m = f'mil:{OLIVE}'

    def ends(x):
        for z in (.7, 14): s.box((x, 0, z), (x + 1.2, 16, z + 1.3), m, {'side': lambda p: weep(p, (p.w * .5,), 3, (5, 12), strength=.35)}, skip=('down',), name='post')
        for y in (.9, 7.2, 13.4): s.box((x + .1, y, 2), (x + 1.1, y + .9, 14), m, skip=('north', 'south'), name='rung')
    for y in (.9, 7.2, 13.4):
        run(s, (0, y, .8), (16, y + 1, 1.1), m, {'north': lambda p: (p.lift(-p.box(-9, p.h - .7, p.w + 9, p.h, .2) * .1), bolt(p, 1.6, p.h / 2), bolt(p, p.w - 1.6, p.h / 2))}, end=.5), run(s, (0, y, 14.9), (16, y + 1, 15.2), m, end=.5)
        slats = lambda p: (boards(p, 4, 'y', y, .07), nails(p, [(2, q) for q in (2, 9, 16, 23)] + [(p.w - 2, q) for q in (2, 9, 16, 23)], .5, 0), dust(p, much=.4))
        run(s, (0, y + .25, 1.1), (16, y + .85, 14.9), 'bare', {'up': slats, 'down': lambda p: boards(p, 4, 'y', y)}, end=.4)
    with s.only(west=False): ends(0)
    with s.only(west=True): ends(0)
    with s.only(east=False): ends(14.8)
    end = lambda t: lambda p: (text(p, t, p.w * .5, 1.6, 9, PALE, anchor='middle', worn=.2))
    a, b, c = 1.76, 8.06, 14.26
    if n == 0:
        for x, t in ((4.6, '40'), (11.5, '40')):                        # two long boxes, their ends out
            with s.turned(('y', 90, (0, 0, 0)), move=(x, a, 7.7)):
                chest(s, (0, 0, 0), (12.4, 4.8, 6), WOODEN, 0, None, lambda p, t=t: (mark(p, 'rounds', p.w * .5, 1.2, 5, PALE)), latches=(), seed=int(x))
        for i, x in enumerate((3.1, 7, 10.9)): ammo_can(s, (x, b, 5.6 + i % 2 * .5), (1, -1, 0)[i], band=('#a08a44', PALE, '#a08a44')[i], size=(3.5, 4.8, 7.4), handle=False)
        carton(s, (13.4, b, 6), (2.6, 3.9, 6.6), 4)
        carton(s, (8, b, 12), (11, 4.4, 4), 0)
    else:
        for i, x in enumerate((3.3, 7.2, 11.1)): ammo_can(s, (x, a, 5.4 + i % 2 * .4), (0, 2, -2)[i], band=(PALE, '#a08a44', PALE)[i], size=(3.5, 4.8, 7.4), handle=False)
        carton(s, (8, a, 12), (12, 4.2, 4), 0)
        chest(s, (6.6, b, 6), (10.6, 4.8, 6.6), WOODEN, -4, lambda p: (mark(p, 'rounds', p.w * .5 + 8, 2, 9, PALE), text(p, '7', p.w * .5 - 8, 2, 9, PALE, worn=.2)), lid='slid', lid_h=1, latches=(), seed=9)
        ammo_can(s, (13.6, b, 7), 7, f'mil:{DRAB}', band='#a08a44', size=(3, 4.6, 7), handle=False)
    return s


@makes('ammo_shelf')
def ammo_shelf(k):
    looks(k, 'ammo_shelf', {'': [_ammo_shelf(0), _ammo_shelf(1)]})


# --- Weapons -------------------------------------------------------------------------------------------------------




def _blued(colour: str) -> Paint:
    """Gun metal and gun plastic: even and dark, a little broad light on it, so that the shape is what is read."""
    p = Paint(1, 1, 'gun', colour).fill(tone(colour), .5)
    p.lift((p.cloud(11, 'broad', octaves=2) - .5) * .045)
    return p


def _stockwood() -> Paint:
    """A walnut or beech stock: grain along it, dark with hands and oil."""
    p = Paint(1, 1, 'stock').fill(Tone('#2a201a', '#443125', '#604735', '#7a5e46', '#927658'), .5)
    p.lift(np.sin((p.x + (p.cloud(9, 'bend', octaves=2) - .5) * 5) * 1.5) * .035 + (p.cloud(8, 'dark', octaves=2, stretch=3) - .5) * .07)
    return p


materials.FAMILIES.setdefault('grip', lambda c: Mat(lambda: _blued(c), edge=.09, grime=.1, ao=.5))
materials.PLAIN.setdefault('stock', lambda: Mat(_stockwood, edge=.08, grime=.15, ao=.5))
GUN, GUN2, POLY = 'grip:#3b403f', 'grip:#51585a', 'grip:#303432'       # blued steel, steel handled bare, plastic


def prism(s: Solid, pts, z0: float, z1: float, m: str, on=None, back: bool = True, rim: str | None = None, bare=()) -> None:
    """A piece cut to a convex outline {@code pts} (x, y) and lying between two depths. {@code on} paints its flat sides;
    {@code rim}: another material round its edge; {@code bare}: the edges (from point n to the next) that are left out."""
    mt, t = s.stack[-1]
    P, V = (lambda q: mt @ np.array(q, float) + t), (lambda q: mt @ np.array(q, float))
    n = len(pts)
    x0, x1, y0, y1 = min(q[0] for q in pts), max(q[0] for q in pts), min(q[1] for q in pts), max(q[1] for q in pts)
    if sum(pts[i][0] * pts[(i + 1) % n][1] - pts[(i + 1) % n][0] * pts[i][1] for i in range(n)) < 0: pts = pts[::-1]
    outs = [(pts[(i + 1) % n][1] - pts[i][1], pts[i][0] - pts[(i + 1) % n][0], 0) for i in range(n)]
    hull = s._hull([(V((0, 0, -1)), P((0, 0, z0))), (V((0, 0, 1)), P((0, 0, z1)))] + [(V(o), P((*q, 0))) for o, q in zip(outs, pts)], [P((*q, z)) for q in pts for z in (z0, z1)])
    w, h = x1 - x0, y1 - y0
    kw = dict(hull=hull, cond=s.conds[-1])
    s.patches.append(Patch(P((x1, y1, z0)), V((-w, 0, 0)), V((0, -h, 0)), V((0, 0, -1)), m, on, poly=[((x1 - x) / w, (y1 - y) / h) for x, y in pts], name=f'prism {pts[0]} front', **kw))
    if back: s.patches.append(Patch(P((x0, y1, z1)), V((w, 0, 0)), V((0, -h, 0)), V((0, 0, 1)), m, on, poly=[((x - x0) / w, (y1 - y) / h) for x, y in pts], name=f'prism {pts[0]} back', **kw))
    for i, o in enumerate(outs):
        if i in bare: continue
        a, b, o = np.array((*pts[i], 0.)), np.array((*pts[(i + 1) % n], 0.)), np.array(o, float) / np.linalg.norm(o)
        # seen from outside with z0 to the right of a line that runs up: the longer way of it is the texture's height
        up = b - a
        s.patches.append(Patch(P(b + (0, 0, z1)), V((0, 0, z0 - z1)), V(-up), V(o), rim or m, None, name=f'prism {pts[0]} rim {i}', **kw))


def _gun_parts(kind: str) -> list:
    """A gun's pieces: (which part, outline, half its thickness, material, painter). It stands on its butt; x runs from its back to
    its belly, y from the butt to the muzzle."""
    lineup = lambda *ys: lambda p: [p.lift(-p.box(-1, p.h * y - .35, p.w + 1, p.h * y + .35, .1) * .1) for y in ys]
    grooves = lambda p: p.lift(-p.every(2, .8, 'y', 1, .2) * .1)
    if kind == 'rifle':                                                 # wooden furniture, a curved magazine
        return [('body', [(-.15, 0), (1.95, 0), (1.35, 3.2), (1.1, 4.3), (.05, 4.3)], .39, 'stock', lambda p: p.lift(-p.box(-1, p.h - 1, p.w + 1, p.h, .1) * .22)),
                ('body', [(-.35, 4.3), (1.2, 4.3), (1.2, 7.6), (-.1, 7.6), (-.35, 7.2)], .47, GUN2, lambda p: (p.lift(-p.box(p.w * .62, 1, p.w * .7, p.h - 1, .1) * .12), bolt(p, p.w * .35, p.h * .3, .5), bolt(p, p.w * .3, p.h * .8, .5))),
                ('body', [(1.1, 4.5), (1.15, 5.5), (2.75, 4.5), (2.45, 3.5)], .36, 'stock', None), ('body', [(1.2, 5.6), (1.85, 5.65), (1.85, 5.95), (1.2, 5.95)], .12, GUN, None),
                ('mag', [(1.2, 6.15), (1.2, 7.45), (2.5, 7.95), (2.8, 6.6)], .37, GUN, None), ('mag', [(2.8, 6.6), (2.5, 7.95), (3.55, 8.75), (4.2, 7.55)], .3, GUN, None),
                ('body', [(-.05, 7.6), (1.25, 7.6), (1.05, 10.2), (.1, 10.2)], .55, 'stock', grooves), ('body', [(-.55, 7.75), (-.1, 7.75), (-.1, 10), (-.55, 10)], .32, 'stock', None),
                ('barrel', [(.22, 10.2), (.7, 10.2), (.7, 14.2), (.22, 14.2)], .24, GUN, None), ('barrel', [(-.45, 10.2), (.22, 10.2), (.22, 11), (-.1, 11)], .16, GUN, None), ('barrel', [(-.75, 13.1), (.25, 12.9), (.25, 13.5), (-.75, 13.4)], .16, GUN, None),
                ('body', [(-.75, 7.3), (-.35, 7.1), (-.35, 7.7), (-.7, 7.7)], .2, GUN, None)]
    if kind == 'service':                                               # black plastic, a carrying handle, a straight magazine
        return [('body', [(-.3, 0), (1.95, 0), (1.75, 1.7), (.95, 3.7), (-.2, 3.7)], .38, POLY, lambda p: (p.lift(-p.box(-1, p.h - 1.1, p.w + 1, p.h, .1) * .1), p.lift(p.box(p.w * .3, p.h * .55, p.w * .7, p.h * .6, .1) * .08))),
                ('body', [(-.3, 3.7), (1.15, 3.7), (1.35, 5.4), (1.35, 7.1), (-.3, 7.1)], .46, GUN2, lineup(.38, .72)),
                ('body', [(-1.25, 4.6), (-.85, 4.4), (-.85, 6.7), (-1.25, 6.9)], .2, GUN, None), ('body', [(-.9, 4.4), (-.3, 4.0), (-.3, 4.7), (-.9, 4.8)], .13, GUN, None), ('body', [(-.9, 6.3), (-.3, 6.2), (-.3, 7.0), (-.9, 6.8)], .13, GUN, None),
                ('body', [(1.05, 3.9), (1.2, 4.85), (2.75, 4.0), (2.45, 3.05)], .34, POLY, None), ('body', [(1.25, 4.9), (1.9, 4.95), (1.9, 5.2), (1.25, 5.2)], .12, GUN, None),
                ('mag', [(1.35, 5.4), (1.35, 6.8), (3.55, 7.2), (3.75, 5.8)], .28, GUN2, lambda p: p.lift(-p.every(3, .6, 'x', 1.5, .1) * .06)),
                ('body', [(-.35, 7.1), (1.4, 7.1), (1.15, 10.8), (-.1, 10.8)], .56, POLY, grooves),
                ('barrel', [(.3, 10.8), (.76, 10.8), (.76, 14.3), (.3, 14.3)], .24, GUN, None), ('barrel', [(-1.05, 11.5), (.3, 11.0), (.3, 12.1), (-1.05, 11.9)], .16, GUN, None), ('barrel', [(.18, 13.5), (.88, 13.5), (.88, 14.35), (.18, 14.35)], .33, GUN, None)]
    if kind == 'shotgun':
        return [('body', [(-.2, 0), (2.0, 0), (1.45, 2.6), (.95, 4.9), (.0, 4.9)], .4, 'stock', lambda p: p.lift(-p.box(-1, p.h - 1.4, p.w + 1, p.h, .1) * .24)),
                ('body', [(-.35, 4.9), (1.2, 4.9), (1.3, 5.6), (1.3, 8.3), (-.35, 8.3)], .48, GUN2, lambda p: (p.lift(-p.box(p.w * .35, p.h * .2, p.w * .72, p.h * .56, .1) * .16), bolt(p, p.w * .5, p.h * .8, .5))),
                ('body', [(1.2, 5.1), (1.95, 5.3), (1.95, 5.55), (1.3, 5.6)], .12, GUN, None), ('body', [(1.72, 5.5), (2.05, 5.5), (2.05, 6.7), (1.72, 6.7)], .2, GUN, None),
                ('barrel', [(-.29, 8.3), (.3, 8.3), (.3, 14.6), (-.29, 14.6)], .3, GUN, None), ('barrel', [(.5, 8.3), (1.2, 8.3), (1.2, 13.2), (.5, 13.2)], .38, GUN, None),
                ('body', [(.3, 9.4), (1.4, 9.4), (1.4, 12.0), (.3, 12.0)], .56, 'stock', grooves), ('barrel', [(-.4, 12.6), (1.3, 12.6), (1.3, 13.0), (-.4, 13.0)], .47, GUN, None)]
    return [('body', [(-.4, .0), (1.55, .0), (1.55, .5), (-.4, .5)], .42, POLY, None), ('body', [(-.2, .5), (.12, .5), (.12, 2.9), (-.2, 2.9)], .16, GUN, None), ('body', [(1.0, .5), (1.32, .5), (1.0, 2.9), (.68, 2.9)], .16, GUN, None),
            ('body', [(-.45, 2.9), (1.05, 2.9), (1.2, 4), (1.2, 6.6), (-.45, 6.6)], .46, GUN2, lineup(.35, .7)), ('body', [(.95, 3.0), (1.1, 3.95), (2.65, 3.2), (2.35, 2.3)], .34, POLY, None), ('body', [(1.15, 4.05), (1.8, 4.1), (1.8, 4.35), (1.15, 4.35)], .12, GUN, None),
            ('mag', [(1.2, 5.1), (1.2, 6.2), (2.8, 6.55), (2.95, 5.5)], .33, GUN, None), ('mag', [(2.95, 5.5), (2.8, 6.55), (4.05, 7.2), (4.4, 6.2)], .26, GUN, None),
            ('body', [(-.35, 6.6), (1.2, 6.6), (1.05, 8.8), (-.2, 8.8)], .56, POLY, grooves), ('barrel', [(.12, 8.8), (.6, 8.8), (.6, 10.6), (.12, 10.6)], .24, GUN, None), ('barrel', [(-.8, 8.5), (-.3, 8.4), (-.3, 8.9), (-.8, 9)], .16, GUN, None),
            ('body', [(-.8, 3.2), (-.45, 3.1), (-.45, 3.9), (-.75, 3.9)], .2, GUN, None)]


def gun(s: Solid, at, *turns, kind: str = 'rifle', parts=('body', 'mag', 'barrel'), back: bool = True) -> None:
    """A long gun standing on its butt, its barrel up and its belly to the east. {@code kind}: rifle, service, shotgun, smg;
    {@code parts}: which pieces of it are there; {@code back}: it is seen from its other side as well."""
    with s.turned(*turns, move=at):
        for i, (part, pts, t, m, on) in enumerate(_gun_parts(kind)):
            if part in parts: prism(s, pts, -t, t, m, on, back)


def _gun_rack(display: str, n: int = 0) -> Solid:
    """A steel arms rack against a wall: a tray for the butts, a notched rest for the barrels, a bar across them with a lock."""
    s = Solid('weapon_rack_' + display + ('_b' if n else ''), ground=False, dirt=.5)
    m, pale = 'thin:#6f7869', 'thin:#a3a695'
    y = 9.7 if display == 'smg' else 11.6
    tray = 3.9 if display == 'smg' else .9

    def sheet(p):
        for x in (9.3, 18.7): p.lift(-p.box(x - 1.2, 6, x + 1.2, p.h - 2, .5) * .06), p.lift(p.box(x + 1, 6, x + 1.6, p.h - 2, .3) * .05)
        for i, x in enumerate((4.6, 14, 23.4)): text(p, str(i + 1), x, 2, 5, INK, anchor='middle', worn=.2)
        weep(p, (3, 12, 21), 7, (6, 18), (2, 4), OLDRUST, .3)
        p.lift(.05)
    s.box((1.9, .2, 15.3), (14.1, 15.4, 15.6), {'north': pale, 'all': m}, {'north': sheet}, only=('north', 'south'))
    for x in (1, 14.1): s.box((x, 0, 11.6), (x + .9, 15.6, 15.9), m, {'west': lambda p: bolts(p, 1.6, 9, .6), 'east': lambda p: bolts(p, 1.6, 9, .6)}, skip=('down',))
    s.box((1.9, 14.8, 14.6), (14.1, 15.6, 15.9), m, skip=('west', 'east'))
    # the tray: its floor, a lip with a number to each place, stalls
    s.box((1.9, tray - .9, 10.4), (14.1, tray, 15.3), m, {'up': lambda p: (dust(p, much=.4), p.lay('#2a241c', p.patches(.3, 7, 'oil') * .4))}, skip=('west', 'east', 'south'))
    s.box((1, tray - .9, 10), (15, tray + .9, 10.4), m, {'north': lambda p: (weep(p, (6, 19), 0, (2, 4), strength=.5), [p.lay(tone('#a8a18a'), p.box(x, 1, x + 3, 2.4, .1) * .8, .5) for x in (3.9, 12, 20.1)])})
    for x in (5.9, 9.9): s.box((x, tray, 10.4), (x + .3, tray + 1.3, 15.3), m, skip=('down', 'south'))
    # the rest: teeth between the barrels
    s.box((1.9, y, 13.9), (14.1, y + .9, 15.3), m, {'up': lambda p: dust(p, much=.4)}, skip=('west', 'east', 'south'))
    for x0, x1 in ((1.9, 2.9), (4.3, 6.9), (8.3, 10.9), (12.3, 14.1)): s.box((x0, y, 11.9), (x1, y + .9, 13.9), m, {'up': lambda p: dust(p, much=.3)}, skip=('south',))
    if display == 'smg':                                                # under them their magazines, one gone
        s.box((1.9, 0, 11.7), (14.1, .3, 15.3), m, skip=('west', 'east', 'south', 'down'))
        s.box((1.9, .3, 11.7), (14.1, 1.2, 12), m, skip=('south', 'down', 'west', 'east'))
        for i, x in enumerate((2.6, 4.4, 6.2, 9.8, 11.6)):
            with s.turned(('x', 6 + i % 2 * 5, (0, 0, 0)), move=(x, .3, 13.3 + i % 2 * .3)): s.box((0, 0, -1), (.9, 2.5, .6), GUN2, {'north': lambda p: p.lift(-p.every(1.6, .5, 'y', .8, .2) * .1)}, skip=('down', 'south'), loose=True)
    if display == 'empty':                                              # the bar hangs open; someone was in a hurry
        with s.turned(('z', -79, (1.6, y + 1.2, 11.3))): s.box((1.3, y + .9, 11.2), (13.0, y + 1.5, 11.5), GUN2)
        s.tube([(13.3, y + .5, 11.8), (13.5, y - 2.4, 11.3), (12.4, y - 5, 11.4), (11, y - 4.2, 11.6), (10.6, y + .4, 11.8)], .22, 'cloth:#6f6b52', sides=3, ends=False)
        s.quad([(9.4, 2.4, 9.96), (9.4, .7, 9.95), (7, .8, 9.95), (7, 2.5, 9.96)], 'card', lambda p: lines(p, .8, .8, 3, 2, 1.4, thick=.6))
        s.tube([(6.4, 1.1, 12.6), (4.6, 1.1, 14.4)], .2, 'brass', sides=4)
        return s
    s.box((1.2, y + .2, 11), (14.8, y + .8, 11.25), GUN2, {'north': lambda p: scratch(p, 5, .6, 12, .6, '#a0a39c', .6, .6)})
    s.box((13.7, y - 1.4, 10.6), (14.9, y + .1, 11.1), 'brass', {'north': lambda p: p.lay('#1b1a16', p.disc(p.w / 2, p.h * .6, .6))}), s.tube([(13.95, y + .1, 10.85), (14, y + 1.1, 10.85), (14.6, y + 1.1, 10.85), (14.65, y + .1, 10.85)], .13, 'steel', sides=3, ends=False)
    kinds = {'rifle': (('rifle', 'rifle', 'service'), ('service', None, 'service')), 'shotgun': (('shotgun', None, 'shotgun'),), 'smg': (('smg', 'smg', 'smg'),)}[display][n]
    for i, x in enumerate((3.3, 7.3, 11.3)):
        if kinds[i]: gun(s, (x, tray + .02, 12.95), ('y', (17, 13, 19)[i], (0, 0, 0)), kind=kinds[i], back=False)
    if display == 'shotgun':                                            # a box of shells where the third should be
        with s.turned(('y', 12, (0, 0, 0)), move=(7.9, tray, 12.6)):
            s.box((-1.5, 0, -1.6), (1.5, 2, 1.6), 'card', {'side': lambda p: (patch(p, -1, p.h * .2, p.w + 1, p.h * .8, '#8a4038', .2, .5), mark(p, 'round', p.w / 2, .8, p.h - 1.4, 'cream'))}, skip=('down',), loose=True)
    if n:                                                               # one is out: its tag hangs in its place
        s.tube([(7.9, y + .3, 11.8), (7.9, y - 1.8, 11.75)], .1, 'hemp', sides=3, ends=False)
        s.quad([(8.9, y - 1.8, 11.7), (8.8, y - 4.8, 11.6), (6.9, y - 4.7, 11.6), (7, y - 1.8, 11.7)], 'card', lambda p: (lines(p, .9, 2.2, p.w - 1.6, 2, 1.6, thick=.6), p.lay('#1c1b18', p.disc(p.w / 2, 1, .5))), both=True)
    return s


@makes('weapon_rack')
def weapon_rack(k):
    looks(k, 'weapon_rack', {'display=empty': _gun_rack('empty'), 'display=rifle': [_gun_rack('rifle'), _gun_rack('rifle', 1)], 'display=shotgun': _gun_rack('shotgun'), 'display=smg': _gun_rack('smg')}, item='display=rifle')


def shell_(s: Solid, at, long: float = 12.6, r: float = 1.65, m: str = f'mil:{OLIVE}', ring: str = '#a08a44', turn: float = 0, spin: float = 0) -> None:
    """An artillery shell lying along x, its nose to the east: driving band, painted rings, the fuze."""
    x, y, z = at

    def side(p):
        p.lay(tone(ring), p.box(-9, p.h * .16, 9e3, p.h * .24, .15) * .85, .5)
        p.lay(tone('#8a5c3c'), p.box(-9, p.h * .84, 9e3, p.h * .9, .1), .55), p.lift(p.box(-9, p.h * .84, 9e3, p.h * .855, .1) * .1)
        o = p.w * 3
        if o - 5 < left(p) + p.w and left(p) < o + 5: lines(p, 1, p.h * .4, p.w - 2, 2, 3, PALE, .7, 1)
        weep(p, (p.w * .5,), p.h * .5, (2, 5), strength=.2)
    with s.turned(('x', spin, (0, 0, 0)), ('y', turn, (0, 0, 0)), move=(x, y, z)):
        n = long * .62
        s.cyl('x', (0, 0), r * .86, 0, .7, m, sides=8, r2=r, caps=(True, False))
        s.cyl('x', (0, 0), r, .7, n, m, sides=8, caps=(False, False), on=side)
        s.cyl('x', (0, 0), r, n, long * .88, m, sides=8, r2=r * .5, caps=(False, False), on=lambda p: p.lift(-.03))
        s.cyl('x', (0, 0), r * .5, long * .88, long, 'brass', sides=6, r2=r * .22, caps=(False, True))


def _ordnance(n: int) -> Solid:
    """A rack of shells: two frames of channel, timbers with hollows cut in them, three tiers."""
    s = Solid('ordnance_rack' + ('', '_b')[n])
    m = 'mil:#5f6a60'
    for x, side in ((.2, 'west'), (14.6, 'east')):
        for z in (9.1, 14.6): s.box((x, 0, z), (x + 1.2, 15.6 if z > 10 else 12.6, z + 1.3), m, {'side': lambda p: (bolts(p, 1.2, 0, .5), weep(p, (1,), 3, (6, 14), strength=.35))}, skip=('down',))
        s.box((x - .1, 0, 9), (x + 1.3, .5, 16), 'iron', skip=('down',))
        s.quad([(x + .6, 11.6, 10.2), (x + .6, 10.8, 10.2), (x + .6, .9, 14.8), (x + .6, 1.7, 14.8)], m, both=True)
    s.box((.3, 14.4, 15), (15.9, 15.3, 15.6), m, skip=('west', 'east'))
    hollow = lambda p: [p.lay('#1c1b18', p.disc(p.w * a, -.4, 3.3, .3) * .85) for a in (.27, .75)]
    tiers = (1.3, 6.2, 11.1)
    for i, y in enumerate(tiers):
        for x in (1.4, 12.6) if i < 2 or n == 0 else ():
            s.box((x + .4, y, 9.2 if i < 2 else 12.4), (x + 1.7, y + 1.5, 15.8), 'bare', {'west': hollow, 'east': hollow} if i < 2 else None, loose=True)
        for z in (9.3,) if i < 2 else (12.5,): s.box((.3, y - .1, z), (15.7, y + .7, z + .3), m, skip=('west', 'east'))
    r = 1.62
    kinds = (('#a08a44', 0), ('#a08a44', 0), (PALE, 1), ('#8a4a3c', 1))
    for i, (z, y) in enumerate(((11, tiers[0]), (14.2, tiers[0]), (11, tiers[1]), (14.2, tiers[1]))):
        if n == 1 and i == 2: continue
        c, k_ = kinds[i]
        shell_(s, (1.5 + (i * 3 % 4) * .12, y + 1.5 + r * .72, z), 12.8, r, (f'mil:{OLIVE}', 'mil:#6d6f62')[k_], c)
    if n == 0: shell_(s, (1.6, tiers[2] + 1.5 + r * .9, 14), 12.4, r, f'mil:{OLIVE}', '#a08a44')
    else:                                                               # mortar bombs on the top tier
        for i, x in enumerate((3.4, 6.6, 9.4)):
            with s.turned(('y', (84, 95, 88)[i], (0, 0, 0)), move=(x + .6, tiers[2] + 1.5 + .92, 15.8)): _bomb(s)
        s.box((1.4, tiers[2] + .7, 12.2), (14.6, tiers[2] + 1.5, 15.9), 'bare', {'up': lambda p: dust(p, much=.35)}, loose=True)
        with s.turned(('y', 6, (0, 0, 0)), move=(7.6, tiers[1] + 1.5, 10.8)): s.box((-3.6, 0, -1.2), (3.2, 1.6, 1.2), 'card', {'side': lambda p: (patch(p, -1, 1, p.w + 1, p.h - .8, '#6d6f58', .2, .5))}, skip=('down',), loose=True)
    return s


def _bomb(s: Solid) -> None:
    """A mortar bomb lying along x, its tail to the west."""
    m = f'mil:{OLIVE}'
    s.cyl('x', (0, 0), .35, 0, 1.5, 'iron', sides=4, caps=(True, False))
    for a in (0, 90): s.box((.1 + a / 900, -.9, -.05), (1.1 - a / 900, .9, .05), 'iron', turn=('x', 45 if a else -45, (0, 0, 0)))
    s.cyl('x', (0, 0), .4, 1.4, 2.6, m, sides=6, r2=.95, caps=(False, False)), s.cyl('x', (0, 0), .95, 2.6, 3.9, m, sides=6, r2=.42, caps=(False, False), on=lambda p: p.lay(tone('#a08a44'), p.box(-9, p.h * .6, 99, p.h * .78, .1) * .8, .5)), s.cyl('x', (0, 0), .42, 3.9, 4.6, 'brass', sides=6, r2=.2)


@makes('ordnance_rack')
def ordnance_rack(k):
    looks(k, 'ordnance_rack', {'': [_ordnance(0), _ordnance(1)]})


def vice(s: Solid, x: float, gap: float = .44) -> None:
    """A bench vice at the front edge of a top that lies at 11, 3.2 wide from x; {@code gap}: how far its jaws are apart."""
    v, f = 'mil:#4d5a60', 2.72 - gap                                    # f: the face of the jaw that moves
    s.box((x, 11, 1.2), (x + 3.2, 11.6, 4.8), v, {'up': lambda p: bolts(p, 1.2, 0, .7)}, skip=('down',)), s.box((x + .8, 11.6, 1.7), (x + 2.4, 12.6, 4.4), v, skip=('down',))
    s.box((x, 12.4, 3), (x + 3.2, 14.3, 4), v, {'up': lambda p: scratch(p, 1, .8, 5, 1.4, '#92968d')}), s.box((x + .7, 12.4, 4), (x + 2.5, 13.7, 5), v, skip=('north',))
    s.box((x, 12.3, f - 1.3), (x + 3.2, 14.2, f - .28), v), s.box((x + .9, 11.7, f - 1.1), (x + 2.3, 12.3, 3), v, skip=('up', 'down'))
    for z in (f - .28, 2.72): s.box((x + .1, 13.1, z), (x + 3.1, 14.36, z + .28), 'alu', skip=('down',))
    s.cyl('z', (x + 1.6, 12.9), .5, f - 1.9, f - 1.3, 'iron', sides=6, caps=(True, False))
    with s.turned(('z', 24, (x + 1.6, 12.9, 0))): s.box((x - .3, 12.76, f - 1.74), (x + 3.5, 13.04, f - 1.46), 'alu'), [s.box((q, 12.6, f - 1.9), (q + .4, 13.2, f - 1.3), 'iron') for q in (x - .5, x + 3.3)]


def _armourer(n: int) -> Solid:
    """The armourer's bench: a thick top on steel legs, tools on the board behind. A rifle in pieces on a cloth; or one in the
    vice, its magazines and what came off it beside it."""
    s = Solid('gun_workbench' + ('_b' if n else ''))
    m = 'mil:#5f6a60'
    for x in (.6, 14):
        for z in (1.4, 13): s.box((x, 0, z), (x + 1.4, 9.5, z + 1.4), m, {'side': lambda p: weep(p, (1.4,), 0, (5, 12), strength=.3)}, skip=('down', 'up'))
        s.box((x + .3, 2, 2.8), (x + 1.1, 3, 13), m, skip=('north', 'south')), s.box((x + .1, 8.3, 2.8), (x + 1.3, 9.5, 13), m, skip=('north', 'south', 'up'))
    s.box((.8, 3, 2.2), (15.2, 3.6, 14.2), 'bare', {'up': lambda p: (boards(p, 4), dust(p, much=.45))}, loose=True)

    def top(p):
        boards(p, 4, 'y', 'top', .06, .6), nails(p, [(2, y) for y in (3, 10, 18, 25)] + [(p.w - 2, y) for y in (3, 10, 18, 25)], .55, 0)
        p.lay('#2a231b', p.patches(.2, 9, 'oil', edge=.3) * .5), p.lay('#2a231b', step(np.hypot(p.x - 12, (p.y - 20) * 1.3), 8, 5) * .4)
        for a in ((13, 4, 19, 6), (18, 24, 25, 22), (5, 13, 8, 18)): scratch(p, *a, '#b5a384', .6, .6)

    def nosing(p):                                                      # hands and barrels have dented it for years
        p.lay('#8a7354', step(p.y, 1.8, .4) * (.35 + .4 * p.cloud(6, 'worn', octaves=2)) * .8), p.lay('#2a231b', p.patches(.2, 8, 'oil', edge=.3) * .4)
        for x in (5, 13, 22): p.lift(-p.box(x, .2, x + 1, 1.4, .3) * .12)
    s.box((0, 9.5, .6), (16, 11, 15.4), 'board:#65533f', {'up': top, 'north': nosing, 'side': None})
    # the drawers
    pull = lambda p: (p.lift(-p.box(p.w * .3, p.h * .32, p.w * .7, p.h * .62, .3) * .16), p.lift(p.box(p.w * .28, p.h * .25, p.w * .72, p.h * .34, .1) * .1), patch(p, p.w * .08, p.h * .3, p.w * .24, p.h * .62, '#a39c82', .1, .5))
    s.box((8.8, 4.6, 2.2), (13.9, 9.5, 12.6), m, {'north': lambda p: p.fill(tone('#202422'), .4)}, skip=('up',))
    s.box((9, 7.2, 1.9), (13.7, 9.2, 2.3), m, {'north': pull}, skip=('south',))
    if n == 0: tub(s, (9, 4.9, .0), (13.7, 6.9, 6), .3, m, 5.8, {'north': pull}, bits('#a48b4c', .9, 3))
    else: s.box((9, 4.9, 1.7), (13.7, 6.9, 2.3), m, {'north': pull, 'up': lambda p: p.fill('#1c1e1c')}, skip=('south',))
    ammo_can(s, (3.8, 3.6, 7.2), 4, band='#a08a44', size=(3.3, 4.6, 7), number='7', handle=False)
    if n:                                                               # a carton of brass and a rag beside the can
        carton(s, (6.9, 3.6, 10), (2.6, 3, 5), -5)
        s.quad([(8.4, 3.7, 3.4), (8.2, 3.68, 6.6), (5.9, 3.68, 6.9), (6.2, 3.7, 3)][::-1], 'cloth:#75614f', lambda p: (p.lift((p.cloud(5, 'fold', octaves=3) - .5) * .2), p.lay('#2a231b', p.patches(.3, 5, 'oil', edge=.3) * .6)))
    cloth = lambda p: (p.lift((p.cloud(6, 'fold', octaves=3) - .5) * .14), p.lay('#2a231b', p.patches(.2, 6, 'oil', edge=.3) * .5), p.lift(-np.clip(1 - np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)) / 1.2, 0, 1) * .1))
    if n == 0:
        vice(s, .9)
        s.quad([(4.9, 11.07, 2.2), (4.7, 11.07, 11.9), (15.3, 11.07, 12.3), (15.5, 11.07, 1.9)], 'cloth:#8b8a74', cloth)
        gun(s, (4.7, 11.54, 9.8), ('x', 90, (0, 0, 0)), ('y', 88, (0, 0, 0)), parts=('body',))
        gun(s, (-3.9, 11.42, 5.6), ('x', 90, (0, 0, 0)), ('y', 95, (0, 0, 0)), parts=('barrel',))
        gun(s, (3.6, 11.42, 4.4), ('x', 90, (0, 0, 0)), ('y', 78, (0, 0, 0)), parts=('mag',))
        s.cyl('x', (11.42, 3), .24, 6, 9.4, 'alu', sides=5), s.box((9.4, 11.12, 2.6), (10.6, 11.86, 3.4), GUN2, skip=('down',))      # bolt and its carrier, the spring
        s.tube([(11.6, 11.3, 2.8), (12.4, 11.3, 2.5), (13.2, 11.3, 2.9), (14.2, 11.3, 2.6)], .16, 'alu', sides=3)
        tin(s, (14.2, 11, 13), '#6b5a3c', .85, 1.9)
    else:
        vice(s, 8.4, 1.14)
        gun(s, (.7, 13.85, 2.15), ('z', -90, (0, 0, 0)), kind='service', parts=('body', 'barrel'))
        s.quad([(1, 11.07, 4.4), (.8, 11.07, 11.4), (7.7, 11.07, 11.8), (7.9, 11.07, 4.9)], 'cloth:#8b8a74', cloth)
        for x, y, z, t in ((-1.2, 11.4, 5.4, 96), (-1.6, 11.52, 7.6, 80)): gun(s, (x, y, z), ('x', 90, (0, 0, 0)), ('y', t, (0, 0, 0)), kind='service', parts=('mag',))
        tub(s, (2.2, 11.1, 8), (6.8, 12, 11.4), .22, 'alu', 11.6, None, bits(seed=8))
        with s.turned(('y', -14, (0, 0, 0)), move=(12.3, 11, 9.4)):
            s.box((-1.9, 0, -1.3), (1.9, 1.7, 1.3), 'card', {'side': lambda p: (patch(p, -1, p.h * .3, p.w + 1, p.h * .8, '#6d6f58', .2, .5), mark(p, 'rounds', p.w / 2, .4, p.h - .8, 'cream'))}, only=('north', 'south', 'west', 'east'), loose=True)
            s.box((-1.7, 0, -1.1), (1.7, 1.5, 1.1), 'card', {'up': lambda p: rounds(p, 1.8, .7, .25)}, only=('up',))
        s.cyl('y', (9.6, 12.4), .7, 11, 13, 'poly:#8d8a74', sides=6, caps=(False, False), on=lambda p: patch(p, -1, p.h * .3, p.around + 1, p.h * .75, '#7d4a3a', .1, .5)), s.cyl('y', (9.6, 12.4), .7, 13, 13.8, 'poly:#8d8a74', sides=6, r2=.14, caps=(False, True))      # oil
    # the board behind, tools on it: their places are painted there
    ghost = lambda p, x, y0, y1, w=1.4: p.lay('#3a372e', p.box(x - w / 2, y0, x + w / 2, y1, .3) * .34)

    def pegs(p):
        p.lift(-p.every(3, .8, 'x', 1.4, .2) * p.every(3, .8, 'y', 1.4, .2) * .12), weep(p, (2, p.w - 2), 1, (3, 8), strength=.3)
        if n: ghost(p, 9.4, 3, 8.6, 2.2), ghost(p, 21.6, 2, 8, 1.6)
        else: ghost(p, 23.6, 2, 7, 1.6), ghost(p, 26.6, 2, 8, 2)
    s.box((.2, 11, 14.7), (15.8, 15.9, 15.2), 'timber:#857a62', {'north': pegs}, loose=True)
    for x in (.2, 14.6): s.box((x, 9.6, 15.2), (x + 1.2, 15.6, 15.7), m, skip=('north', 'down'))
    for x, c, l in (((6.4, '#7c4a3e', 2), (7.9, '#7c4a3e', 1.6), (9.4, '#94824a', 2.2)) if n == 0 else ((2, '#94824a', 2), (3.4, '#7c4a3e', 1.7))):
        s.box((x - .3, 13.6, 14.1), (x + .3, 15.2, 14.7), f'poly:{c}', skip=('south',)), s.box((x - .12, 13.6 - l, 14.3), (x + .12, 13.6, 14.54), 'steel', skip=('up', 'south'))
    if n == 0: s.quad([(13.9, 15.4, 14.6), (13.9, 11.6, 14.6), (11, 11.6, 14.6), (11, 15.4, 14.6)], 'steel', _spanners)
    else:                                                               # a drawing, a hammer
        s.quad([(9.9, 15.6, 14.58), (9.8, 12.1, 14.5), (6, 12.2, 14.5), (6.2, 15.7, 14.6)], 'paper', lambda p: (mark(p, 'gun', p.w / 2, p.h * .2, 5, '#4a5557', .1, .7), lines(p, 1.2, p.h * .68, p.w - 3, 2, 1.5, INK, .5, .5)), detail=2)
        s.box((12.2, 11.4, 14.2), (12.7, 14.6, 14.7), 'stock', skip=('south',)), s.box((11.5, 14.3, 13.9), (13.5, 15.2, 14.7), GUN2, skip=('south',))
    # a lamp on an arm
    s.box((14.4, 11, 12.6), (15.6, 11.5, 14), 'iron', skip=('down',)), s.tube([(15, 11.5, 13.3), (15.2, 14.9, 12.2), (13.4, 15.3, 9.6)], .22, 'iron', sides=4, ends=False)
    with s.turned(('x', 18, (0, 0, 0)), move=(13.3, 15.2, 9.3)): s.cyl('y', (0, 0), .5, -.1, .5, m, sides=8, caps=(False, True)), s.cyl('y', (0, 0), 1.7, -1.5, -.1, m, sides=8, r2=.55, caps=(True, False), cap=lambda p: (p.fill(tone('#b9b59c'), .4), p.lay('#e0dcc6', p.disc(p.w / 2, p.h / 2, p.w * .22) * .7)))
    return s


@makes('gun_workbench')
def gun_workbench(k):
    looks(k, 'gun_workbench', {'': [_armourer(0), _armourer(1)]})


def _spanners(p) -> None:
    """Three spanners hung side by side, cut out."""
    m = np.zeros_like(p.x)
    for i, (x, h) in enumerate(((.9, 7.2), (2.9, 6.2), (4.8, 5.2))):
        m = np.maximum.reduce([m, p.box(x - .3, 1.2, x + .3, h - 1, .1), p.disc(x, 1.2, .85, .1) - p.disc(x, .9, .4, .1), (p.disc(x, h - .6, .95, .1) - p.box(x - .35, h - .5, x + .35, h + 1, .1)).clip(0)])
    p.cut(1 - m)


# --- The workshop --------------------------------------------------------------------------------------------------


def wrench(s: Solid, at, long: float = 6, turn: float = 0, m: str = 'steel') -> None:
    """A spanner lying flat."""
    x, y, z = at
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        s.box((-long / 2, 0, -.32), (long / 2, .3, .32), m, skip=('down',), loose=True)
        s.box((long / 2 - .3, 0, -.75), (long / 2 + 1, .42, .75), m, {'up': lambda p: p.lay('#1d1f1f', p.box(p.w * .55, p.h * .3, p.w + 1, p.h * .7, .1) * .85)}, skip=('down',), loose=True)
        s.box((-long / 2 - .8, 0, -.62), (-long / 2 + .3, .4, .62), m, {'up': lambda p: p.lay('#1d1f1f', p.disc(p.w * .5, p.h * .5, .7) * .85)}, skip=('down',), loose=True)


def _tool_chest() -> Solid:
    """A mechanic's chest: three drawers, one pulled out, its lid thrown back over the tray."""
    s = Solid('industrial_toolbox')
    m = 'mil:#734b42'
    x0, x1, z0, z1, h = 1.6, 14.4, 4, 13, 8.6
    s.box((x0 - .3, 0, z0 - .3), (x1 + .3, .7, z1 + .3), 'iron', skip=('down',))
    side = lambda p: (panel(p, 2, 2, p.w - 2, p.h - 2, up=.05), weep(p, (4, 12), 1, (4, 9), strength=.35))
    s.box((x0, .7, z0), (x1, h - 1.7, z1), m, {'north': lambda p: p.fill(tone('#23201f'), .4), 'west': side, 'east': side}, skip=('down', 'up'))
    tub(s, (x0, h - 1.7, z0), (x1, h, z1), .35, m, h - 1.2, {'inner': lambda p: p.lift(-.06)}, lambda p: (p.fill(tone('#3a3835'), .5), p.lay('#2a2622', p.patches(.3, 6, 'oil') * .6)))

    def front(p):
        c = p.box(.6, .8, p.w - .6, 1.9, .1)                            # the pull: a bright strip the whole width
        p.lay(STEEL, c * .9, .62), p.lift(-p.box(.6, 1.9, p.w - .6, 2.6, .2) * .16)
        scratch(p, 8, 3.2, 13, 3, '#b0a79c', .7, .5)
    for i, (a, b) in enumerate(((.95, 2.85), (3.05, 4.75), (4.95, 6.7))):
        if i != 1: s.box((x0 + .35, a, z0 - .4), (x1 - .35, b, z0), m, {'north': front}, skip=('south',))
    tub(s, (x0 + .35, 3.05, z0 - 3), (x1 - .35, 4.75, z0 + .2), .25, m, 3.6, {'north': front}, lambda p: (p.fill(tone('#3a3835'), .5), p.lift(-p.every(6, .7, 'x', 3) * .12)))
    for i, (x, l) in enumerate(((3.2, 0), (5.6, 1), (8, 0), (10.6, 1))): s.box((x, 3.6, 1.5 + l * .3), (x + (.5 if l else .9), 4, 4), 'steel' if i % 2 == 0 else 'poly:#8a7a44', skip=('down', 'south'))
    # in the tray: spanners, sockets in a row, a rag over the edge
    wrench(s, (5.6, h - 1.2, 6.4), 5.4, 8), wrench(s, (5.4, h - 1.2, 8.4), 4.2, -5)
    for i in range(4): s.cyl('y', (10 + i * 1.1, 6.2), .36 + i * .05, h - 1.2, h - .2 - i % 2 * .2, 'steel', sides=6, caps=(False, True), cap=lambda p: p.lay('#17191a', p.disc(p.w / 2, p.h / 2, p.w * .3)))
    s.quad([(13.6, h + .12, 6), (10.6, h + .06, 6.4), (10.2, h + .1, 11), (13.8, h + .12, 11.4)][::-1], 'cloth:#8c8468', lambda p: (p.lift((p.cloud(5, 'fold', octaves=3) - .5) * .22), p.lay('#2a2622', p.patches(.3, 5, 'oil', edge=.3) * .6)), both=True)
    with s.turned(('x', 14, (8, h, z1))):                               # the lid stands open
        s.box((x0 - .1, h, z1 - .1), (x1 + .1, h + 6.4, z1 + 1.1), m, {'north': lambda p: (p.lay('#2b2725', np.clip(p.box(1, 1, p.w - 1, p.h - 1, .3), 0, 1) * .55), [label(p, x, 3, x + 5, 8, c, 'dark', 2) for x, c in ((5, '#a59d84'), (12, '#9d957c'))]), 'south': lambda p: (panel(p, 2, 2, p.w - 2, p.h - 2, up=.06), dent(p, 9, 6, 4))})
        s.tube([(6, h + 6.4, z1 + .5), (6.2, h + 7.1, z1 + .5), (9.8, h + 7.1, z1 + .5), (10, h + 6.4, z1 + .5)], .24, 'steel', sides=4, ends=False)
    for sx, x in (('west', x0), ('east', x1)): bail(s, sx, x, 5.6, 8.5, 4, 1.4, .24)
    return s


def _cantilever() -> Solid:
    """A folding tool box standing open: its trays have climbed out to both sides on their arms."""
    s = Solid('industrial_toolbox_b')
    m = 'mil:#566672'
    felt = lambda p: (p.fill(tone('#3c3a34'), .45), p.lay('#29251f', p.patches(.35, 5, 'oil') * .6), p.lift(-p.every(9, .8, 'x', 4) * .1))
    edge = lambda p: p.lift(p.box(-1, 0, p.w + 1, .8, .2) * .12)
    lip = {'side': edge, 'inner': lambda p: p.lift(-.05)}
    tub(s, (1.6, 0, 5.2), (14.4, 3.9, 10.8), .3, m, 1.4, {'north': lambda p: (edge(p), panel(p, 9, 2.4, 17, 5.6, 'cream', .04), lines(p, 10.4, 3.2, 5, 2, 1.4), weep(p, (3, 22), 2, (3, 5), strength=.4)), **lip}, felt)
    for z in (3.3, 9.3): tub(s, (1.75, 4.2, z), (14.25, 5.9, z + 3.4), .25, m, 4.7, lip, felt, skip=())
    for z in (1.1, 11.5): tub(s, (1.9, 6.3, z), (14.1, 8, z + 3.4), .25, m, 6.8, lip, felt, skip=())
    for x in (1.42, 14.5):                                              # the arms
        for i, ((a, b), (c, d)) in enumerate((((8, 2.6), (4.6, 5.2)), ((8, 2.6), (11.4, 5.2)), ((6.2, 4.6), (2.6, 7.4)), ((9.8, 4.6), (13.4, 7.4)))):
            q = x + (.07 if i in (1, 2) else 0)
            s.quad([(q, b + .35, a), (q, b - .35, a), (q, d - .35, c), (q, d + .35, c)], 'steel', lambda p: (bolt(p, 1.2, p.h / 2, .6), bolt(p, p.w - 1.2, p.h / 2, .6)), both=True)
    # in it: a hammer across, pliers, spanners, a tin of screws
    with s.turned(('y', 9, (0, 0, 0)), ('z', 5, (0, 0, 0)), move=(8, 2, 8)):
        s.box((-5.4, 0, -.4), (3, .8, .4), 'timber:#8a6a48', loose=True), s.box((3, -.2, -1.6), (4.4, 1.2, 1.4), 'iron', loose=True)
    wrench(s, (7, 4.72, 5), 6.4, 3), wrench(s, (7.4, 6.82, 2.8), 5, -4), wrench(s, (9, 4.72, 11), 5, 5)
    for x, c in ((3.4, '#8a4a3c'), (5, '#8a7a44'), (6.6, '#8a4a3c')): s.box((x, 6.8, 11.9), (x + .8, 7.5, 13.4), f'poly:{c}', skip=('down',)), s.box((x + .27, 6.95, 13.4), (x + .53, 7.2, 14.4), 'steel', skip=('down', 'north'))
    tin(s, (11.8, 6.8, 13.2), '#8a4a3c', .95, 1.8)
    return s


@makes('industrial_toolbox')
def industrial_toolbox(k):
    looks(k, 'industrial_toolbox', {'': [_tool_chest(), _cantilever()]})


def _slatted() -> Solid:
    """An open crate of slats with the inside of a gearbox in it, packed in wood wool."""
    s = Solid('mechanical_parts_crate')
    m = 'bare'
    x0, x1, z0, z1, h = .8, 15.2, 1.8, 14.2, 9.4
    s.box((x0 + .5, 0, z0 + .5), (x1 - .5, .9, z1 - .5), m, {'up': lambda p: (p.lift(-.12), straw(p, np.ones_like(p.x), 3))}, skip=('down',), loose=True)
    for x in (x0 + .5, x1 - 1.7):
        for z in (z0 + .5, z1 - 1.7): s.box((x, .9, z), (x + 1.2, h - .1, z + 1.2), 'bare_up', skip=('down',), loose=True)
    n4 = lambda p: nails(p, [(2, p.h / 2 - 1), (2, p.h / 2 + 1), (p.w - 2, p.h / 2 - 1), (p.w - 2, p.h / 2 + 1)], .5, .4)
    for i, (a, b) in enumerate(((.5, 3), (3.7, 6.2), (6.9, 9.4))):
        def mk(p, i=i):
            n4(p)
            if i == 1: mark(p, 'gear', p.w * .5 - 8, .4, p.h - .8, INK), mark(p, 'up', p.w * .5 + 9, .4, p.h - .8, INK)
            if i == 2: lines(p, p.w * .5 - 14, 2.4, 28, 2, 3.4, INK, .55, 1.4)
        if i == 1: s.box((x0, a, z0), (x1, b, z0 + .5), m, {'north': mk}, only=('north',), detail=2, loose=True), s.box((x0, a, z0), (x1, b, z0 + .5), m, skip=('north',), loose=True)
        else: s.box((x0, a, z0), (x1, b, z0 + .5), m, {'north': n4}, loose=True)
        if i == 2:                                                      # one at the back has come off at its end
            with s.turned(('z', 6, (x0, a, 0)), ('y', -3, (x0, 0, z1))): s.box((x0, a, z1 - .5), (x1, b, z1), m, {'south': n4}, loose=True)
        else: s.box((x0, a, z1 - .5), (x1, b, z1), m, {'south': n4}, loose=True)
        for x in (x0, x1 - .5): s.box((x, a, z0 + .5), (x + .5, b, z1 - .5), m, {'west': n4, 'east': n4}, skip=('north', 'south'), loose=True)
    s.box((x0 + 1.7, .9, z0 + .6), (x1 - 1.7, 4.4, z1 - .6), 'sack', {'up': lambda p: straw(p, np.ones_like(p.x), 5)}, only=('up',))
    with s.turned(('x', -58, (0, 0, 0)), ('y', 16, (0, 0, 0)), move=(5.4, 7.2, 8.4)): gear(s, 'y', (0, 0), 3.5, -.6, .7, 'steel', 10, .26)
    with s.turned(('y', -14, (0, 0, 0)), move=(11, 4.4, 9.6)): _gearbox(s)
    with s.turned(('z', 17, (0, 0, 0)), ('y', 20, (0, 0, 0)), move=(3, 5.6, 5)):
        s.cyl('x', (0, 0), .6, 0, 11.6, 'steel', sides=6), s.cyl('x', (0, 0), 1.15, 3.4, 5.6, 'steel', sides=8), s.cyl('x', (0, 0), .95, 8, 9.6, 'steel', sides=8)
    with s.turned(('x', 20, (0, 0, 0)), move=(12.2, 4.9, 4.4)): s.cyl('y', (0, 0), 1.6, 0, .9, 'chrome', sides=10, cap=lambda p: (p.lay('#1a1c1d', p.disc(p.w / 2, p.h / 2, p.w * .24)), p.lay('#2f3334', (p.disc(p.w / 2, p.h / 2, p.w * .4) - p.disc(p.w / 2, p.h / 2, p.w * .32)) * .8)))
    return s


def _folding_boxes() -> Solid:
    """Two folding plastic containers, one on the other, engine parts in the upper one."""
    s = Solid('mechanical_parts_crate_b')

    def lattice(p):
        u = unit(p)
        p.lift(p.box(-1, 0, p.w + 1, 2 * u, .2) * .07), p.lift(-p.box(-1, 2 * u, p.w + 1, 2.8 * u, .2) * .12)
        a = p.box(2.4 * u, 3.6 * u, p.w - 2.4 * u, p.h - 1.4 * u, .3)
        web = np.maximum(p.every(4.4 * u, .8 * u, 'x', 2 * u, .2), p.every(3.4 * u, .8 * u, 'y', 1.4 * u, .2))
        p.lift(-a * (1 - web) * .13), p.lift(-p.shift((1 - web) * a, 0, 0) * p.shift(web, 0, 1) * .06)
        c = p.box(p.w / 2 - 3.4 * u, 3.4 * u, p.w / 2 + 3.4 * u, 5.6 * u, .2)
        p.lift(a * c * .1), p.lay('#1d2022', p.box(p.w / 2 - 2.8 * u, 4 * u, p.w / 2 + 2.8 * u, 5 * u, .2) * .85)
    parts = lambda p: (p.fill(tone('#2b2a27'), .5), bits('#7d7f7a', 1.4, 7)(p), p.lay('#1d1b18', p.patches(.3, 7, 'oil') * .5))
    on = {'side': lattice, 'inner': lambda p: p.lift(-.08)}
    a, b = 'poly:#68736a', 'poly:#5f6b76'
    # below: only its walls; the upper one stands in its rim
    s.box((1, 0, 2.2), (15, 5.6, 14), a, {'side': lattice}, only=('north', 'south', 'west', 'east'), detail=1), s.box((1, 5.6, 2.2), (15, 5.7, 14), a, only=('up',))
    label_ = lambda p: (lattice(p), p.lay(tone('cream'), p.box(p.w - 12, p.h * .5, p.w - 4, p.h * .5 + 5, .1) * .9, .6), lines(p, p.w - 11, p.h * .5 + 1, 5, 2, 1.6))
    with s.turned(('y', 3, (8, 0, 8))): tub(s, (1.4, 5.72, 2.5), (14.6, 11, 13.6), .5, b, 7.6, {**on, 'north': label_}, parts)
    # pistons, a wheel of a pump, a belt
    for x, z, t, h in ((4, 5.4, 12, 0), (7, 5, -20, 1)):
        with s.turned(*([('x', 74, (0, 0, 0))] if h else [('x', -8, (0, 0, 0))]), ('y', t, (0, 0, 0)), move=(x, 7.7 + h * 1.0, z)):
            s.cyl('y', (0, 0), 1.35, 0, 2.6, 'zinc', sides=8, on=lambda p: p.lift(-p.box(-9, 1, 99, 3.4, .1) * p.every(1.1, .5, 'y', .4, .1) * .2)), s.box((-.45, 2.6, -.3), (.45, 5.4, .3), 'iron', skip=('down',))
    with s.turned(('x', -24, (0, 0, 0)), ('z', 12, (0, 0, 0)), move=(10.8, 9.2, 8.8)): gear(s, 'y', (0, 0), 2.6, -.5, .6, 'steel', 8, .3)
    s.tube([(3, 11.1, 12.6), (3.4, 11.6, 10), (6, 10.4, 9.4), (8, 9.8, 11), (7, 10.6, 12.8), (5, 11.4, 13.6), (4.4, 9, 14.3), (3.4, 7.4, 14.2)], .3, 'rubber', sides=3, ends=False)
    return s


@makes('mechanical_parts_crate')
def mechanical_parts_crate(k):
    looks(k, 'mechanical_parts_crate', {'': [_slatted(), _folding_boxes()]})


@makes('pallet_jack')
def pallet_jack(k):
    """A hand pallet truck, its forks to the front: rollers under their tips, a pump between two rubber wheels, the tow bar up."""
    s = Solid('pallet_jack')
    m = 'mil:#a3894a'

    def fork(p):
        weep(p, (3,), 2, (6, 18), (2, 5), OLDRUST, .35)
        for x, a, b in ((p.w * .28, .5, 13), (p.w * .7, 2, 17)):         # two bright tracks where the pallets' boards slid, brown again since
            f = step(np.abs(p.x - x) + (p.cloud(9, 'track', x, octaves=2) - .5) * 1.6, 1.3, .9) * step(p.y, b, b - 6)
            p.lay(OLDRUST, f * .75, .5)
        scratch(p, 1.5, 6, 3, 20, '#b8b3a0', .8, .5), dust(p, much=.3)
    for x in (2.2, 10.4):
        s.box((x, 1.5, 1.6), (x + 3.4, 2.5, 11.4), m, {'up': fork, 'west': lambda p: scratch(p, 4, 1, 16, 1.2, '#b8b3a0', .7, .6)}, skip=('south', 'north'))
        for a, b in ((x, x + .35), (x + 3.05, x + 3.4)): s.box((a, .8, 2.6), (b, 1.5, 11.4), m, skip=('up', 'south'))
        # the tip, narrower and lower
        A, B = [(x, 2.5, 1.6), (x + 3.4, 2.5, 1.6), (x + 3.4, 1.5, 1.6), (x, 1.5, 1.6)], [(x + .8, 2, .3), (x + 2.6, 2, .3), (x + 2.6, 1.5, .3), (x + .8, 1.5, .3)]
        s.quad(_facing([np.array(q) for q in (A[0], B[0], B[1], A[1])], np.array([0, 1, 0])), m)
        s.quad(_facing([np.array(q) for q in (A[0], A[3], B[3], B[0])], np.array([-1, 0, 0])), m), s.quad(_facing([np.array(q) for q in (A[1], A[2], B[2], B[1])], np.array([1, 0, 0])), m), s.quad(_facing([np.array(q) for q in (B[0], B[3], B[2], B[1])], np.array([0, 0, -1])), m)
        s.cyl('x', (.95, 3.6), .9, x + .6, x + 2.8, 'poly:#7d7a6c', sides=8), s.box((x + .35, .8, 3.2), (x + 3.05, 1.1, 4), 'iron', only=('north', 'south'))
    # the frame: a cross plate, a sloping face to the head
    s.box((2.2, 1.3, 11.4), (13.8, 5, 12.3), m, {'north': lambda p: (label(p, p.w * .5 - 5, 2, p.w * .5 + 5, 6, 'black', 'yellow', 1), weep(p, (3, 20), 0, (3, 6), strength=.5)), 'south': lambda p: bolts(p, 2, 0, .7)})
    for x in (4.2, 11.2): s.box((x, 5, 11.5), (x + .6, 7.4, 13), m, turn=('z', -22.5 if x < 8 else 22.5, (x + .3, 5, 12)), skip=('down',))
    s.box((5.2, 6.8, 11.3), (10.8, 7.7, 14.2), m, {'up': lambda p: (bolts(p, 1.4, 0, .7), dust(p, much=.3))})
    # pump, wheels
    s.cyl('y', (8, 13.6), 1.5, 2.8, 6.8, m, sides=8, on=lambda p: weep(p, (1.5,), 1, (4, 8), colour='#2a241c', strength=.5)), s.cyl('y', (8, 13.6), .6, 7.7, 9, 'chrome', sides=6), s.box((6.2, 2, 12.4), (9.8, 2.9, 14.6), 'iron')
    for x in (4.9, 8.9): s.cyl('x', (1.7, 13.8), 1.7, x, x + 2.2, ('rubber', 'iron'), sides=10, cap=lambda p: (p.lay('#23282a', p.disc(p.w / 2, p.h / 2, p.w) - p.disc(p.w / 2, p.h / 2, p.w * .32)), bolt(p, p.w / 2, p.h / 2, 1)))
    s.tube([(4.6, 1.7, 13.8), (11.4, 1.7, 13.8)], .4, 'steel', sides=4)
    # tow bar: a fork at the pump, a bar, a loop to hold with the lever in it
    with s.turned(('x', 13, (8, 8.6, 13.6))):
        s.box((7.1, 8.2, 13), (8.9, 9.6, 14.2), 'iron'), s.tube([(8, 9.4, 13.6), (8, 12.2, 13.6)], .42, m, sides=4, ends=False)
        loop(s, [(8, 12.1, 13.6), (5.9, 12.9, 13.6), (5.7, 15.1, 13.6), (10.3, 15.1, 13.6), (10.1, 12.9, 13.6)], .36, m)
        s.box((6.5, 14.72, 13.2), (9.5, 15.5, 14), 'rubber', skip=()), s.tube([(8.5, 12.4, 13.3), (8.9, 14.2, 12.8)], .2, 'steel', sides=4)
    s.tube([(8.4, 9.2, 13), (9.3, 7.4, 12.1), (9, 5.4, 12.5)], .18, 'rubber', sides=3, ends=False)
    k.prop('pallet_jack', s)


# --- Rice ------------------------------------------------------------------------------------------------------------

KRAFT = Tone('#59452f', '#7b6244', '#98805b', '#ae956e', '#c3ad87', of='paper')
RICERED, RICEGREEN = '#86423a', '#5d6b49'


def _kraft(key: str) -> Paint:
    """Three plies of brown paper round thirty kilos: smooth, creased wherever it was ever lifted, darker where it drew damp."""
    p = Paint(2, 2, 'kraft', key).fill(KRAFT, {'a': .60, 'b': .54, 'c': .66}[key])
    p.lift((p.cloud(24, 'broad', octaves=2) - .5) * .06)
    r = p.rng('crease')
    lines = [(r.random() * p.w, r.random() * p.h, r.normal(0, .5) + (r.random() < .4) * 1.57, 3 + r.random() * 9) for _ in range(26)]
    c = p.draw(lambda d, at: [d.line([at(x, y), at(x + np.cos(a) * n, y + np.sin(a) * n)], fill=255, width=3) for x, y, a, n in lines], .2)
    p.lift(np.clip(p.shift(c, .9, .9) - c, 0, 1) * .07 - c * .075)
    p.lay(GRIME, p.patches(.10, 15, 'damp', edge=.3) * .22, .8)
    return p


for _k in 'abc': materials.PLAIN.setdefault(f'kraft_{_k}', lambda k=_k: Mat(lambda: _kraft(k), edge=.045, grime=.5, of='paper'))

HIGH, WIDE = 16 / 6, 3.86                                               # six courses to a block, two bags to a course; half a bag's breadth
PACKED = [(-.92, -.5), (-1, -.24), (-1, .2), (-.86, .5), (.86, .5), (1, .2), (1, -.24), (.92, -.5)]      # a bag's section, in parts of that and of its height
FOOT, SHOULDER = 1.2, 12.9                                              # between these it is full


def _ricebag(s, at: tuple, turn: float, kind: str, paper: str, seed: int) -> None:
    """A bag of rice lying on its back, its middle on the ground at {@code at}, its tied neck to the east before it is turned.
    {@code kind}: what it has on top: the print of its front, or its back, where only the bands run round."""
    r = np.random.default_rng([30, seed])
    x, y, z = at
    ring = lambda a, wide, high: [(x - 8 + a, y + HIGH * (.5 + v * high - (1 - high) * .14), z + u * WIDE * wide) for u, v in PACKED]
    rings = [ring(.15, .95, .74), ring(FOOT, 1, 1), ring(SHOULDER, 1, 1), ring(14.0, .84, .56), ring(14.45, .7, .32), ring(15.7, .78, .28)]
    mat_ = f'kraft_{paper}'

    def bands(p, along) -> None:
        """Printed right round it, near its neck and at its foot; {@code along}: how far from the foot each spot is."""
        ink = lambda a, b, c, s_: p.lay(tone(c), step(np.abs(along - (a + b) / 2), (b - a) / 2 + .08, (b - a) / 2 - .08) * s_ * step(p.cloud(3, 'rubbed', a, octaves=3), .1, .24), .5, of='paper')
        ink(11.4, 12.25, RICERED, .92), ink(10.7, 11.0, RICEGREEN, .9), ink(2.0, 2.3, RICEGREEN, .85)

    def sides(p, span, side):
        way = -1 if side < 3 else 1
        bands(p, FOOT + p.x / p.w * (SHOULDER - FOOT) if way > 0 else SHOULDER - p.x / p.w * (SHOULDER - FOOT))

    def gathers(p, span, side):
        for q in p.rng('gather', span, side).random(3): p.lift(-p.box(-9, q * p.h - .4, 99, q * p.h + .4, .3) * .09)

    def front(p) -> None:
        up = SHOULDER - p.y / p.h * (SHOULDER - FOOT)
        bands(p, up)
        if kind == 'front':
            m = letters(p, '米', p.w / 2, p.h * .19, p.w * .84, 'k')
            p.lay(tone(RICERED), worn(p, m, .07, ('rice', seed), 5) * .92, .5, of='paper')
            p.lay(tone('#4a4236'), worn(p, letters(p, '30kg', p.w / 2, p.h * .62, 11.5, 'k', fit=p.w * .8), .05, ('kilos', seed), 4) * .85, .5, of='paper')
        else:                                                           # its back: a seam down it
            p.lift(-step(np.abs(p.x - p.w * .62), .8, .4) * .11 + step(np.abs(p.x - p.w * .62 - 1.2), .8, .4) * .05)
        p.lay(DUST, p.patches(.28, 13, 'dust', edge=.45) * .3, .75)
    with s.turned(('x', r.normal(0, .5), at), ('y', turn + r.normal(0, 1.1), at), move=(r.normal(0, .1), 0, r.normal(0, .1))):
        under = () if y else (7,)                                       # from beside the pile one sees under those that stand out over the necks below
        loft(s, rings[:2], mat_, gathers, under, (True, False))
        loft(s, rings[1:3], mat_, sides, (3, *under), (False, False))
        top, w = y + HIGH, WIDE * PACKED[4][0]
        s.quad([(x - 8 + SHOULDER, top, z - w), (x - 8 + FOOT, top, z - w), (x - 8 + FOOT, top, z + w), (x - 8 + SHOULDER, top, z + w)], mat_, on=front, detail=2, name='front')
        loft(s, rings[2:4], mat_, gathers, under, (False, False)), loft(s, rings[3:], mat_, gathers, (), (False, True))
        # Folded over and tied with a cord, whose ends stand off.
        c, a = HIGH * .4 + y, x + 6.7
        s.box((a - .28, c - .62, z - WIDE * .7), (a + .28, c + .62, z + WIDE * .7), 'cloth:#a9a28c')
        s.tube([(a, c + .6, z + .3), (a + .5, c + 1.05, z + 1.1), (a + 1.3, c + .75, z + 1.7)], .2, 'cloth:#a9a28c', sides=3), s.tube([(a, c + .6, z - .2), (a + .7, c + .95, z - .8), (a + 1.6, c + .5, z - .7)], .2, 'cloth:#a9a28c', sides=3)


class Piled(Taut):
    """It takes no corner shading from the game: three layers are as good as a whole block, and beside another such pile that would have half of the bags black."""

    def models(self, *args, **kw) -> dict:
        out = super().models(*args, **kw)
        for q in out[0, 0, 0]['quads']: q['ambientocclusion'] = False
        return out


def _ricesacks(layers: int, n: int) -> Piled:
    """So many double courses, each across the one below it. The uppermost runs away from who stands before it, to be read."""
    s = Piled(f'rice_sack_{layers}_{n}')
    for c in range(2 * layers):
        for i in (0, 1):
            seed = 100 * n + 10 * c + i
            shown = 'front' if (n, i) != (1, 1) else 'back'
            turn = -90 if c % 2 else 0                                  # its neck to the back, or to one side; the next pair the other way round
            turn += 180 * ((c // 2 + i * (n == 2)) % 2) if c != 2 * layers - 1 else 180 * (n == 2 and i)
            u = 4 + 8 * i
            _ricebag(s, (8, c * HIGH, u) if c % 2 == 0 else (u, c * HIGH, 8), turn, shown, 'abcab'[(c * 2 + i * 3 + n) % 5], seed)
    return s


@makes('rice_sack')
def rice_sack(k):
    """Rice as it is sold to shops and shipped to crews: paper bags of thirty kilos, stacked crosswise."""
    looks(k, 'rice_sack', {f'layers={m}': [_ricesacks(m, n) for n in range(3)] for m in (3, 1, 2)})
    k.shape('rice_sack', {f'layers={m}': [(0, 0, 0, 16, h, 16)] for m, h in ((1, 5), (2, 11), (3, 16))})
    k.show('rice_sack row', *[(f'rice_sack[facing=north,layers={n}]', x, y, 0) for x, y, n in ((0, 0, 3), (1, 0, 3), (2, 0, 3), (3, 0, 2), (0, 1, 2), (1, 1, 1))])
