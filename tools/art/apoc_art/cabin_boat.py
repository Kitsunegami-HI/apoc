"""The cabin boat of apoc-ark: the launch of a fishing cooperative, laid up when everybody left and put to work again since.

She lies in the boat's own space (BoatShape): x to port, z ahead, y 0 the water she floats on; here in sixteenths of a block. A
part that moves, lights up or may be missing is a model of its own ({@link PARTS}), drawn where it lies on her, with the point it
turns about beside it. The outside, the wheelhouse and what is within have a model each, so that a renderer can light the cabin by
its lamp and the hull by the sky.

A boat found at a pier is the same models with other pictures ({@link WRECKED}: a model that names its parent and its own sheet),
and three parts more: the hole in her side, the well under the open hatch, what grew on her deck.
"""
from __future__ import annotations

import math
from dataclasses import replace
from pathlib import Path

import numpy as np

from . import few, materials, stuff
from .kits import sea                                                   # its materials, and what the sea leaves on a hull
from .kits.barriers import prism
from .kits.power import ring
from .kits.vehicles import UP, Skin, Wreck, words
from .marks import bolt, bolts, frame, panel, seam, text, vent
from .marks import runs as weep
from .materials import DUST, GRIME, RUST, tone
from .solid import Hull, Mat, num, rotation
from .surface import Paint, Tone, step

BLOCK = 'apoc_ark:block/cabin_boat/'
GEL, BAND, BOTTOM, DECK, INK = '#b9b8aa', '#4a7076', '#744a3f', '#7f8d86', '#33454d'
RESIN, RUBBER, ALU, LINING, VENEER = '#a49c80', '#33373a', '#8d928f', '#aaa793', '#7f6c52'
ALGAE = Tone('#2f3626', '#454e34', '#5d6644', '#7a805a', of='moss')

FLOOR = 8.0                                                             # the deck, and the cabin's floor
W, WI, AFT, AFT_IN, FORE, FORE_IN, TOP, RAKED = 38.0, 36.0, -35.0, -33.5, 41.0, 39.5, 43.0, 46.5      # the wheelhouse: half its width out and in, its walls, its ceiling, how far its brow leans out
SILL, HEAD, RAIL = 22.0, 37.0, 27.2

# Along her, from the stern: (z, half her width, height) of her rail, of the strake at deck height, of the chine; (z, height) of the keel.
SHEER = [(-96, 37.4, 20.6), (-78, 39.4, 20.2), (-40, 40, 20), (16, 40, 20), (44, 39.6, 20.5), (62, 37.2, 21.6), (77, 31.6, 23.0), (89, 22.4, 24.2), (97, 11.4, 25.1), (100.6, 1.6, 25.6)]
STRAKE = [(-96, 38, 8.0), (-78, 39.6, 8.1), (-40, 40, 8.2), (16, 40, 8.2), (44, 39.0, 8.7), (62, 35.8, 9.4), (77, 29.2, 10.2), (89, 19.0, 11.0), (95.8, 8.6, 11.6), (98.8, 1.4, 12.0)]
CHINE = [(-96, 34, -1.0), (-78, 35.6, -1.6), (-40, 36.4, -2.0), (16, 36, -2.0), (44, 33.6, -1.4), (62, 27.6, -.4), (77, 18.6, 1.2), (87.6, 9.6, 3.2), (92.8, 3.4, 5.4), (95.0, 1.2, 6.6)]
KEEL = [(-96, -2.6), (-78, -6.4), (-40, -10.8), (16, -11), (44, -11), (62, -10.8), (76, -9.8), (85, -7.0), (90, -2.6), (92.4, .6)]
SIDES = [(-31, -11.5), (-8, 11.5), (15, 36)]                            # her side windows, along her
AHEAD = [(-34.5, -2.5), (.5, 10.5)]                                     # those the helmsman looks out of, across
ASTERN = (14.5, 31.5)
HATCH = (-9, -60, 9, -42)


# Moulded glass fibre: no iron to show where it is knocked, and dirt washes off it.
materials.PLAIN.setdefault('gelcoat', lambda: Mat(lambda: Paint(2, 2, 'gelcoat').fill(tone(GEL), .52), edge=.045, grime=.16, of='enamel'))


# --- Painting ---------------------------------------------------------------------------------------------------------------


class Look(Skin):
    """A side's picture in her own space; that of her hull is unrolled round the bow."""

    def __init__(self, name: str, view: str, lo, hi, along=None):
        self.lo, self.hi, self.along = lo, hi, along
        size = [b - a for a, b in zip(lo, hi)]
        if along:
            size[2] = along(hi[2]) - along(lo[2])
        super().__init__(name, view, size)

    def X(self, v):
        if self.view in ('left', 'right'):
            return 2 * ((self.along(v) - self.along(self.lo[2]) if self.along else v - self.lo[2]) + 4)
        return 2 * (v - self.lo[0] + 4)

    def Y(self, v):
        return 2 * (v - self.lo[2] + 4) if self.view == 'top' else 2 * (self.hi[1] + 4 - v)

    @property
    def up(self) -> np.ndarray:
        """How high each spot is; on a picture from above, how far ahead."""
        return self.y / 2 - 4 + self.lo[2] if self.view == 'top' else self.hi[1] + 4 - self.y / 2

    @property
    def across(self) -> np.ndarray:
        """How far along (or, from ahead, astern and above, how far to port) each spot is."""
        if self.along:
            z = np.linspace(self.lo[2] - 4, self.hi[2] + 4, 400)
            return np.interp(self.x / 2 - 4 + self.along(self.lo[2]), [self.along(v) for v in z], z)
        return self.x / 2 - 4 + (self.lo[2] if self.view in ('left', 'right') else self.lo[0])


def _girth(z):
    q = [(z_, a) for z_, a, _ in SHEER]
    s = np.concatenate([[0], np.cumsum([math.dist(a, b) for a, b in zip(q, q[1:])])]) - 96
    zs = [c[0] for c in q]
    z = np.asarray(z, float)
    return np.where(z < zs[0], s[0] + z - zs[0], np.where(z > zs[-1], s[-1] + z - zs[-1], np.interp(z, zs, s)))


def along(line, z, i: int = 2):
    return np.interp(z, [q[0] for q in line], [q[i] for q in line])


def skin_at(z: float, y: float) -> float:
    """How far from her middle her side is, at a height."""
    lines = (CHINE, STRAKE, SHEER)
    return float(np.interp(y, [along(q, z) for q in lines], [along(q, z, 1) for q in lines]))


def gel(p: Paint, key: str, old: bool, colour: str = GEL, flat: bool = False) -> None:
    """Glass fibre whose shine has gone: chalk, washed off in places, and what ran down it."""
    p.fill(tone(colour, .8), .52).be('paint')
    if not flat: p.lift((p.cloud(60, 'chalk', key, octaves=2, stretch=1.5) - .5) * .022)
    if not flat: p.lay('#a6a695', p.runs('washed', key, count=max(1, int(p.w / 26)), top=0, length=(14, 40), width=(3, 9), soft=.8) * .5)
    if not flat: p.lay(GRIME, p.runs('dirt', key, count=int(p.w / 22), length=(9, 26), width=(1, 3), soft=.6) * (.16 if not old else .42), .75)
    if old:
        p.lay('#9d9b84', np.full_like(p.x, .55))
        if not flat:                                                    # green where the wet runs, and nowhere else
            p.lay(ALGAE, p.runs('green', key, count=max(2, int(p.w / 9)), top=0, length=(10, 46), width=(1.5, 4), soft=.7) * .5, .5)
            p.lay('#5d4b3a', p.runs('brown', key, count=max(1, int(p.w / 26)), top=0, length=(16, 50), width=(1, 2.6)) * .4)


def mended(p: Look, a, b, c, d, key, bare: bool = True) -> None:
    """Where somebody ground her down, laid a new mat in and rolled the wrong white over most of it."""
    x0, y0, x1, y1 = p.R(a, b, c, d)
    n = (p.cloud(5, 'mend', key, octaves=3) - .5) * 3
    m = step(p.x + n, x0, x0 + 1) * step(p.x + n, x1, x1 - 1) * step(p.y + n, y0, y0 + 1) * step(p.y + n, y1, y1 - 1)
    p.lay('#c0c0b6', m * .95, of='enamel')
    p.lift(-np.clip(p.shift(m, .8, .9) - m, 0, 1) * .09, flat=True)
    if bare:
        i = step(p.x + n, x0 + 3, x0 + 4) * step(p.x + n, x0 + (x1 - x0) * .55, x0 + (x1 - x0) * .55 - 1) * step(p.y + n, y0 + 3, y0 + 4) * step(p.y + n, y1 - 2, y1 - 3)
        p.lay(RESIN, i * .92, of='plastic')
        p.lift(-i * (p.every(3, .8, 'x') + p.every(3, .8, 'y')) * .035)


def rusty(p: Look, spots, long=(6, 18), strength: float = .55, wide=(.8, 2.0)) -> None:
    """Rust that runs from fittings: spots (along, up)."""
    p.lay(RUST, p.runs('weep', tuple(spots), xs=[p.X(a) for a, _ in spots], top=[p.Y(b) for _, b in spots], length=long, width=wide) * strength, .5)
    p.lay('#8d6a4c', p.runs('stain', tuple(spots), xs=[p.X(a) for a, _ in spots], top=[p.Y(b) for _, b in spots], length=(long[0], long[1] * 1.5), width=(wide[0] * 2.4, wide[1] * 2.6)) * strength * .4)


HOLE = [(41.4, 5.6), (44.4, 9.8), (47.4, 10.6), (49.2, 13.6), (52.2, 12.2), (55.6, 14.4), (58.4, 11.0), (62.6, 9.4), (63.6, 6.2), (59.6, 4.8), (56.6, 2.6), (52, 3.4), (47.6, 2.2), (44.6, 3.8)]      # what a pier did to her, to port


def _side(p: Look, old: bool) -> None:
    y, z, port = p.up, p.across, p.view == 'right'
    sheer, strake = along(SHEER, z), along(STRAKE, z)
    gel(p, 'hull', old)
    soft = (p.cloud(11, 'edge', octaves=3) - .5) * .35
    # One band of colour under the strake: rubbed where fenders hang and where she lay against things.
    b0, b1 = strake - 5.9, strake - 1.1
    worn = p.cloud(9, 'rubbed', octaves=4, stretch=.5) * .62 + p.cloud(40, 'where', octaves=2) * .3
    m = step(y, b0 + soft, b0 + .25 + soft) * step(y, b1 + .25, b1)
    p.lay(tone(BAND), m * (1 - step(worn, .70 if not old else .58, .74 if not old else .62) * (.95 if old else .8)), np.clip(.5 + (p.cloud(20, 'faded', octaves=2) - .5) * .5, 0, 1), of='paint')
    # Antifouling, and what grew on it since.
    line = .9 + np.clip(z - 60, 0, 40) * .02
    p.lay(tone(BOTTOM), step(y, line + soft, line - .3 + soft) * .96, .45, of='paint')
    sea.tide(p, y, 'boat', .55 if not old else 1.0, .4)
    p.lay('#8f8f76', step(np.abs(y - 1.6 + soft * 2), .5, .2) * .4)
    # The joint of hull and deck, under the cap.
    p.lift(-step(np.abs(y - sheer + 1.5), .35, .15) * .1)
    X, Y = p.X, p.Y
    for a in (-86, -47, 46, 92):                                       # what comes over her runs out here, and takes the deck's dirt along
        b = float(along(STRAKE, a)) + 1.6
        p.lay('#1b2022', p.box(*p.R(a - 2.6, b, a + 2.6, b + 1.5), .3), of='hole', up=-.3)
        p.lay(GRIME, p.runs('out', a, xs=[X(a - 1.5), X(a + 1.2)], top=Y(b), length=(8, 20), width=(2, 4)) * (.42 if not old else .7), .5)
    rusty(p, [(a, float(along(SHEER, a)) - .6) for a in ((-88, -66, -43, 47, 66, 84) if port else (-91, -58, -44, 52, 74, 90))], (7, 20) if not old else (14, 34), .5 if not old else .8)
    if old: pass
    elif port:
        mended(p, 49, 11.4, 63, 17.6, 'a')
        mended(p, -64, .9, -53, 6.8, 'b', False)
    else:
        mended(p, 17, 1.4, 34, 7.0, 'c')
        mended(p, -76, 12, -66, 17.4, 'd', False)
    for a in ((-70, -20, 30) if not port else (-52, -2, 24)):           # black from the tyres that hang there
        p.lay('#4a4c49', step(np.hypot((z - a) / 6.4, (y - 7.4) / 5.6) + (p.cloud(4, 'scuff', a, octaves=3) - .5) * .7, .95, .7) * .4)
    left = not port
    words(p, '蛍火丸', X(74), Y(float(along(SHEER, 74)) - 2.6), 15.4, INK, port, worn=.1 if not old else .34, strength=.95, gap=2.6)
    words(p, '汐見漁協', X(-66 if left else -64), Y(18.4), 12.4, BAND, port, worn=.2 if not old else .45, strength=.9, gap=1.6)
    for a, b, long in ((40, 17.4, 8), (-30, 6, 7), (-92, 14, 6)) + (((4, 12, 16), (20, 10, 11)) if old else ()):
        c = p.crack(X(a), Y(b), long, 30, 'craze', a, width=.45, wander=.5, fork=.2)
        p.lift(-c * .12)
    if old:
        sag = p.cloud(6, 'foot', octaves=3)
        p.lay(ALGAE, step(strake + 1.2 + sag * 3.4 - y, 0, 1) * step(y, strake + .6, strake + 1.0) * .75, .45)      # it stands on the strake
    if old and port:
        torn = step(p.far(HOLE, True) + (p.cloud(4, 'tear', octaves=3) - .5) * 1.6, 1.5, .9) * (1 - p.area(HOLE))
        p.lay(RESIN, torn * .95, np.clip(.5 + (p.cloud(2.2, 'mat', octaves=2) - .5), 0, 1), of='cloth')
        for a, b, w in ((63, 8, 10), (42, 6, 170), (50, 13, 255), (56, 14, 300), (58, 4, 40)):
            p.lift(-p.crack(X(a), Y(b), 17, w, 'broke', a, width=.7, wander=.3, fork=.2) * .2)
        p.hole(HOLE, 0)


def _transom(p: Look, old: bool) -> None:
    y, x = p.up, p.across
    gel(p, 'stern', old)
    soft = (p.cloud(11, 'edge', octaves=3) - .5) * .35
    p.lay(tone(BAND), step(y, 3.4 + soft, 3.7 + soft) * step(y, 7.2, 6.9) * (1 - step(p.cloud(9, 'rubbed', octaves=4, stretch=.5), .7, .75) * .8), .5, of='paint')
    p.lay(tone(BOTTOM), step(y, .9 + soft, .6 + soft) * .96, .45, of='paint')
    sea.tide(p, y, 'stern', .55 if not old else 1.0, .4)
    X, Y = p.X, p.Y
    words(p, '蛍火丸', X(23), Y(18.6), 13.6, INK, True, worn=.1 if not old else .3, strength=.95, gap=1.5)
    words(p, '汐見', X(-23), Y(18.6), 13.6, INK, True, worn=.1 if not old else .3, strength=.95, gap=3)
    p.lay('#2a2a28', p.disc(X(-25), Y(4.6), 11, 9) * .62)               # soot
    p.lay('#1b1b1a', p.runs('soot', xs=[X(-25), X(-26)], top=Y(4), length=(8, 14), width=(3, 5)) * .5)
    rusty(p, [(7, 8), (-7, 8), (16, 20), (-30, 20), (33, 19)], (6, 20), .5 if not old else .8)


def _deck(p: Look, old: bool) -> None:
    """Deck paint with sand in it, laid in fields; smooth between them, and worn to the white where people walk."""
    x, z = p.across, p.up
    p.fill(tone('#a3a698', .8), .5).be('paint')
    beam = along(STRAKE, z, 1) - 2.2
    inside = lambda a, b, c, d: step(np.minimum.reduce([x - a, c - x, z - b, d - z]), .1, .4)
    fields = [(-34.4, -91.5, -11, -64), (-34.4, -61, -11.6, -38), (-9, -91.5, 9, -63), (11, -91.5, 34.4, -64), (11.6, -61, 34.4, -38),
              (-35, 43, -1.4, 58), (1.4, 43, 35, 58), (-32, 61, -11, 88), (-8.4, 77.5, 8.4, 92), (11, 61, 32, 88)]
    m = np.maximum.reduce([inside(*f) for f in fields]) * step(beam - np.abs(x), 2.2, 2.6)
    p.lay(tone(DECK), m, .5, of='concrete')
    p.lift(m * (p.cloud(1.5, 'grit', octaves=2) - .5) * .03)
    walked = np.maximum(step(np.abs(x) + (p.cloud(14, 'way', octaves=2) - .5) * 5, 7.4, 6.4) * step(z, -64, -70), step(np.abs(x - 21) + (p.cloud(14, 'way2', octaves=2) - .5) * 5, 8, 7) * step(z, 57, 50) * step(z, 40, 42))
    p.lay('#93998e', m * walked * .8)
    for a, b, w in ((-5.4, 66, 3), (5.6, 66, 3), (0, 88, 4), (25, -68, 5)):      # what iron things weep on her
        d = np.hypot(x - a, (z - b) * .7) + (p.cloud(5, 'rust', a, octaves=3) - .5) * w
        p.lay('#8f6c4e', step(d, w, w * .7) * (.3 if not old else .6))
    frame(p, *_order(p.X(-10.5), p.Y(HATCH[1] - 1.5), p.X(10.5), p.Y(HATCH[3] + 1.5)), 1, .1)
    frame(p, *_order(p.X(-7), p.Y(78.6), p.X(7), p.Y(90.6)), 1, .13)       # the chain locker's lid
    p.lay('#4c504d', p.box(p.X(-1.4), p.Y(80), p.X(1.4), p.Y(81), .2) * .9)
    for c in ((-5.8, 79.8), (5.8, 79.8), (-5.8, 89.4), (5.8, 89.4)): bolt(p, p.X(c[0]), p.Y(c[1]), .9, ALU)
    edge = step(beam - np.abs(x), 3.6, .4)
    p.lay(GRIME, edge * (.42 if not old else .8), .5)
    if old:                                                             # leaves and silt have drifted to her sides, and green sits on that
        n = p.cloud(7, 'leaves', octaves=4)
        near = step(beam - np.abs(x) + (n - .5) * 7, 7, 3) + step(np.minimum(np.abs(z - FORE), np.abs(z - AFT)) + (n - .5) * 6, 5, 2) * step(np.abs(x - 21), 4, 9) + step(z + (n - .5) * 6, -88, -92)
        p.lay('#655e4b', np.clip(near, 0, 1) * .8, np.clip(.4 + n * .3, 0, 1), of='soil')
        p.lay(ALGAE, np.clip(near, 0, 1) * step(p.cloud(5, 'green', octaves=4), .55, .66) * .8, .5)
    p.cut(p.box(*_order(p.X(HATCH[0]), p.Y(HATCH[1]), p.X(HATCH[2]), p.Y(HATCH[3])), .01))


def _order(a, b, c, d):
    return min(a, c), min(b, d), max(a, c), max(b, d)


# --- Building -----------------------------------------------------------------------------------------------------------------


class Part(Wreck):
    """A part of her, in her space. {@code old}: as she is found."""

    def __init__(self, name: str, old: bool = False, lo=(-44, -14, -100), hi=(44, 48, 104), **kw):
        super().__init__(f'cabin_boat_{name}', [b - a for a, b in zip(lo, hi)], cuts=((), ()), ground=False, dirt=kw.pop('dirt', .45), wear=.8, **kw)
        self.part, self.old, self.lo, self.hi, self.bent = name, old, lo, hi, []

    def look(self, key: str, view: str, paint=None, unrolled: bool = False) -> Look:
        """The picture {@code key}, which is one of a {@code view}; painted when it is first asked for."""
        if key not in self.skins:
            out = self.skins[key] = Look(self.name + key, view, self.lo, self.hi, _girth if unrolled else None)
            paint(out, self.old)
        return self.skins[key]

    def face(self, pts, look, out, mat_: str = 'gelcoat', **kw) -> None:
        super().face(pts, look, out, mat_, **kw)

    def four(self, q, look, out, mat: str = 'gelcoat', **kw) -> None:
        """Four corners. A face that is a little bent is painted flat and gets its true corners back in the model."""
        q = [np.array(v, float) for v in q]
        n = np.cross(q[2] - q[0], q[3] - q[1])
        n, c = n / np.linalg.norm(n), sum(q) / 4
        by = [(v - c) @ n for v in q]
        if max(map(abs, by)) > .004:
            m, t = self.stack[-1]
            flat_ = [v - n * b for v, b in zip(q, by)]
            self.bent += [(m @ a + t, m @ b + t) for a, b in zip(flat_, q)]
            q = flat_
        self.face(q, look, out, mat, **kw)

    def models(self, *args, **kw) -> dict:
        out = super().models(*args, **kw)
        if self.bent:
            flat_, true = (np.array(c) for c in zip(*self.bent))
            for model in out.values():
                quads = []
                for quad in model.get('quads', []):
                    hit = False
                    for point in quad['points']:
                        d = np.abs(flat_ - np.array(point[:3], float)).max(1)
                        if d.min() < .002: point[:3], hit = [num(c) for c in true[d.argmin()]], True
                    a, b, c, d = quad['points']
                    q = np.array([p[:3] for p in quad['points']], float)
                    n = np.cross(q[2] - q[0], q[3] - q[1])
                    n = n / max(1e-9, np.linalg.norm(n))
                    # Two triangles, so that every way of drawing it bends it alike.
                    quads += [{**quad, 'points': [a, b, c, c]}, {**quad, 'points': [a, c, d, d]}] if hit and abs((q[1] - q[0]) @ n) > .03 else [quad]
                model['quads'] = quads
        return out

    def cyl(self, *args, keep: bool = False, **kw) -> None:
        """{@code keep}: its ends are drawn though all but their rim is covered."""
        n = len(self.patches)
        super().cyl(*args, **kw)
        for pa in self.patches[n:]: pa.keep = keep and ' end ' in pa.name

    def rim(self, outer, inner, on) -> None:
        """The edge of an opening between two skins, from corner to corner."""
        outer, inner = np.array(outer, float), np.array(inner, float)
        for i, a in enumerate(outer):
            j = (i + 1) % len(outer)
            self.four([a, outer[j], inner[j], inner[i]], on, outer.mean(0) - (a + outer[j]) / 2, 'plastic:dark')

    def rail(self, pts, r: float = .75, mat: str = 'shipcoat:#8f938a', sides: int = 4) -> None:
        self.tube(pts, r, mat, sides=sides)


def inset(line, by: float, end: float = 1.0) -> list:
    """A plan line (z, x) moved in by so much, and cut off where it comes to {@code end} from the middle."""
    q = np.array([(c[0], c[1]) for c in line], float)
    d = q[1:] - q[:-1]
    n = np.stack([d[:, 1], -d[:, 0]], 1) / np.linalg.norm(d, axis=1)[:, None]      # to the middle and aft
    n = np.where((n[:, 1] > 0)[:, None], -n, n)
    out = [q[0] + (0, -by)]
    for i in range(1, len(q) - 1):
        m = n[i - 1] + n[i]
        out.append(q[i] + m * by / (1 + n[i - 1] @ n[i]))
    out.append(q[-1] + n[-1] * by)
    done = [out[0]]
    for a, b in zip(out, out[1:]):
        if b[1] < end:
            done.append(a + (b - a) * (a[1] - end) / (a[1] - b[1]))
            break
        done.append(b)
    return [tuple(c) for c in done]


white = lambda key='', by=.0, old=False: (lambda p: (gel(p, 'bit' + key, old), p.lift(-by, flat=True)))
plain = lambda c, of='paint', much=.06: (lambda p: (p.fill(tone(c), .5).be(of), p.lift((p.cloud(9, 'plain', octaves=3) - .5) * much)))
rubber = lambda p: (p.fill(tone(RUBBER), .52).be('rubber'), p.lift((p.cloud(6, 'r', octaves=3) - .5) * .08), p.lay('#6f716b', p.patches(.2, 9, 'salt', edge=.2) * .3))


def tyre(s: Part, axis: str, at, r: float = 3.6, thick: float = 1.6, rope=None) -> None:
    ring(s, axis, at, r, thick, 'rubber', n=9, sides=4)
    if rope: s.tube(rope, .42, 'cloth:#8d8468', sides=4, ends=False)


def cleat(s: Part, x: float, y: float, z: float, turn: float = 0) -> None:
    with s.turned(('y', turn, (0, 0, 0)), move=(x, y, z)):
        for a in (-1.3, 1.3): s.box((-.5, 0, a - .45), (.5, 1.2, a + .45), 'shipcoat:#6f7571', skip=('down', 'up'))
        s.box((-.55, 1.2, -3.4), (.55, 2.1, 3.4), 'shipcoat:#6f7571')


def hull(old: bool) -> Part:
    s = Part('hull', old)
    side = lambda way: s.look('side left' if way < 0 else 'side right', 'left' if way < 0 else 'right', _side, True)
    back, deck = s.look('transom', 'back', _transom), s.look('deck', 'top', _deck)
    bottom = lambda p: (p.fill(tone(BOTTOM), .4).be('paint'), p.lift((p.cloud(12, 'b', octaves=3) - .5) * .09), p.lay(sea.WEED, p.patches(.3 if not old else .6, 9, 'w', edge=.1) * .7, .3))
    # Mass that is not drawn: it darkens what stands on her and beside her.
    s.body((-33, -.9, -94), (33, FLOOR - .3, 44)), s.body((-25, -.2, 44), (25, FLOOR - .3, 60)), s.body((-W + .2, FLOOR, AFT + .1), (W - .2, TOP, FORE - .1))
    # Where her sides are at the height of the deck: ahead the strake climbs away from it.
    foot = [tuple(np.array(k) + (np.array(c) - k) * max(0, (k[2] - FLOOR) / (k[2] - c[2]))) for k, c in zip(STRAKE, CHINE)]
    inner, low = inset(SHEER, 2.2), inset(foot, 2.2)
    n = min(len(inner), len(low))
    inner, low = inner[:n], low[:n]
    for way in (-1, 1):
        P = lambda c: (way * c[1], c[2], c[0])
        out = (way, 0, .4)
        for i in range(len(SHEER) - 1):
            r0, r1, k0, k1, c0, c1 = SHEER[i], SHEER[i + 1], STRAKE[i], STRAKE[i + 1], CHINE[i], CHINE[i + 1]
            s.four([P(r0), P(k0), P(k1), P(r1)], side(way), out)
            s.four([P(k0), P(c0), P(c1), P(k1)], side(way), out)
            s.four([P(c0), (0, KEEL[i][1], KEEL[i][0]), (0, KEEL[i + 1][1], KEEL[i + 1][0]), P(c1)], bottom, (way * .4, -1, 0), detail=.35)
            # The strake: a rubber rail to take the quays.
            t, h = 1.7, 1.1
            o0, o1 = (way * (k0[1] + t), k0[2], k0[0]), (way * (k1[1] + t * (1 if i < 7 else .6)), k1[2], k1[0] + (0 if i < 7 else 1.0))
            if i >= 8: o0 = (way * (k0[1] + t * .6), k0[2], k0[0] + 1.0)
            up = lambda q, b: (q[0], q[1] + b, q[2])
            under = lambda k_, c_: tuple(np.array(P(k_)) + (np.array(P(c_)) - P(k_)) * h / (k_[2] - c_[2]))
            strip = rubber
            if old and way > 0 and i == 4:                              # torn off where she was hit
                strip = lambda p: (rubber(p), p.cut(p.box(4, -9, p.w + 9, p.h + 9)))
            if i == 0: s.face([(way * 38.1, 9.3, -96), (way * 37.7, 6.7, -96), up(o0, -h), up(o0, h)], rubber, (0, 0, -1), 'rubber')
            s.four([up(o0, h), up(o0, -h), up(o1, -h), up(o1, h)], strip, out, 'rubber')
            s.four([up(o0, h), up(o1, h), up(P(k1), h * 1.2), up(P(k0), h * 1.2)], strip, UP, 'rubber')
            s.four([up(o0, -h), up(o1, -h), under(k1, c1), under(k0, c0)], strip, (0, -1, 0), 'rubber')
        # The bulwark's inside and its cap. Beside the wheelhouse only a ledge is left of it.
        cut = lambda q, z: (z, float(np.interp(z, [c[0] for c in q], [c[1] for c in q])))
        for lo_, hi_ in ((-200, AFT), (AFT, FORE), (FORE, 200)):
            zs = sorted({max(lo_, -94.0), *(c[0] for c in inner if lo_ < c[0] < hi_ and c[0] > -94), min(hi_, inner[-1][0])})
            for z0, z1 in zip(zs, zs[1:]):
                a0, a1 = cut(inner, z0)[1], cut(inner, z1)[1]
                e0, e1 = float(along(SHEER, z0, 1)) + .5, float(along(SHEER, z1, 1)) + .5
                h0, h1 = float(along(SHEER, z0)) + .9, float(along(SHEER, z1)) + .9
                if lo_ == AFT: a0 = a1 = W - .1
                # At the bow the cap's outer edge goes with the hull's own corners.
                if z1 >= inner[-1][0] - .01: z1o, e1 = SHEER[-2][0] + 2.4, SHEER[-2][1] - 4.6
                else: z1o = z1
                cap = lambda p: (gel(p, 'cap', old), p.lay('#8a8d81', p.patches(.35, 7, 'hands', edge=.1) * .45), p.lay(RUST, p.patches(.04, 5, 'fit', edge=.05) * .5))
                s.four([(way * a0, h0, z0), (way * e0, h0, z0), (way * e1, h1, z1o), (way * a1, h1, z1)], cap, UP)
                s.four([(way * e0, h0, z0), (way * e0, h0 - 1.5, z0), (way * e1, h1 - 1.5, z1o), (way * e1, h1, z1o)], white('c', .02, old), out)
                if lo_ != AFT:
                    f0, f1 = (cut(low, min(max(z, low[0][0]), low[-1][0]))[1] for z in (z0, z1))
                    s.four([(way * a0, h0, z0), (way * f0, FLOOR, z0), (way * f1, FLOOR, min(z1, low[-1][0])), (way * a1, h1, z1)],
                           lambda p: (gel(p, 'in', old), p.lay(GRIME, step(p.y, p.h - 5, p.h - 1) * (.3 if not old else .7), .5)), (-way, .1, 0))
        # Its end at the ladder.
        s.four([(way * 8, 21.5, -96), (way * 8, FLOOR, -96), (way * 8, FLOOR, -94), (way * 8, 21.5, -94)], white('g', .03, old), (-way, 0, 0))
        s.four([(way * 8, 21.5, -94), (way * 8, FLOOR, -94), (way * low[0][1], FLOOR, -94), (way * inner[0][1], 21.5, -94)], white('i', .02, old), (0, 0, 1))
        s.four([(way * 8, 21.5, -96.5), (way * 38, 21.5, -96.5), (way * 38, 21.5, -94), (way * 8, 21.5, -94)], white('t', 0, old), UP)
        s.four([(way * 8, 21.5, -96.5), (way * 8, 20, -96.5), (way * 38, 20, -96.5), (way * 38, 21.5, -96.5)], white('t', .02, old), (0, 0, -1))
        s.four([(way * 38, 21.5, -96.5), (way * 38, 20, -96.5), (way * 38, 20, -94), (way * 38, 21.5, -94)], white('t', .02, old), (way, 0, 0))
        s.face([(way * 8, 20.6, -96), (way * 8, FLOOR, -96), (way * 38, FLOOR, -96), (way * 37.4, 20.6, -96)], back, (0, 0, -1))
    s.face([(-38, FLOOR, -96), (-34, -1, -96), (0, -2.6, -96), (34, -1, -96), (38, FLOOR, -96)], back, (0, 0, -1))
    # The stem, and its last bit of bulwark within.
    a, b, c = SHEER[-1], STRAKE[-1], CHINE[-1]
    s.four([(-a[1], a[2] + .9, a[0]), (-b[1], b[2], b[0]), (b[1], b[2], b[0]), (a[1], a[2] + .9, a[0])], white('stem', 0, old), (0, 0, 1))
    s.four([(-b[1], b[2], b[0]), (-c[1], c[2], c[0]), (c[1], c[2], c[0]), (b[1], b[2], b[0])], white('stem', .03, old), (0, 0, 1))
    s.face([(-c[1], c[2], c[0]), (0, KEEL[-1][1], KEEL[-1][0]), (c[1], c[2], c[0])], bottom, (0, -.3, 1), detail=.5)
    zi, ai = inner[-1]
    zl = low[-1][0]
    s.four([(-ai, along(SHEER, zi) + .9, zi), (-ai, FLOOR, zl), (ai, FLOOR, zl), (ai, along(SHEER, zi) + .9, zi)], white('nose', .05, old), (0, 0, -1))
    h = float(along(SHEER, zi)) + .9
    s.face([(-ai, h, zi), (ai, h, zi), (SHEER[-2][1] - 4.6, h, SHEER[-2][0] + 2.4), (2.2, h, SHEER[-1][0] + .4), (-2.2, h, SHEER[-1][0] + .4), (-SHEER[-2][1] + 4.6, h, SHEER[-2][0] + 2.4)], white('cap', 0, old), UP)
    for way in (-1, 1):
        s.four([(way * (SHEER[-2][1] - 4.6), h, SHEER[-2][0] + 2.4), (way * (SHEER[-2][1] - 4.6), h - 1.5, SHEER[-2][0] + 2.4), (way * 2.2, h - 1.5, SHEER[-1][0] + .4), (way * 2.2, h, SHEER[-1][0] + .4)], white('cap', .02, old), (way, 0, 1))
    s.four([(-2.2, h, SHEER[-1][0] + .4), (-2.2, h - 1.5, SHEER[-1][0] + .4), (2.2, h - 1.5, SHEER[-1][0] + .4), (2.2, h, SHEER[-1][0] + .4)], white('cap', .02, old), (0, 0, 1))

    # The decks, going in a little under the bulwark. Aft she is open at the ladder.
    fore = [(c[1] + (.9 if c[1] > 4 else .3), c[0] + (.5 if c[0] > 60 else 0)) for c in low if c[0] > FORE]
    first = float(np.interp(FORE, [c[0] for c in low], [c[1] for c in low])) + .9
    s.face([(-first, FLOOR, FORE), *[(-x, FLOOR, z) for x, z in fore], *[(x, FLOOR, z) for x, z in fore[::-1]], (first, FLOOR, FORE)], deck, UP)
    aft = [(c[1], c[0]) for c in low if -94 < c[0] < AFT]
    last = float(np.interp(AFT, [c[0] for c in low], [c[1] for c in low]))
    s.face([(-low[0][1], FLOOR, -94), *[(-x, FLOOR, z) for x, z in aft], (-last, FLOOR, AFT), (last, FLOOR, AFT), *[(x, FLOOR, z) for x, z in aft[::-1]], (low[0][1], FLOOR, -94)], deck, UP)
    s.face([(-8, FLOOR, -96), (-8, FLOOR, -94), (8, FLOOR, -94), (8, FLOOR, -96)], deck, UP)

    # Rails on posts, up to where a blow does not throw one over.
    top = inset(SHEER, 1.3, 2.4)
    xs = lambda z: float(np.interp(z, [c[0] for c in top], [c[1] for c in top]))
    pulpit = [(z, xs(z)) for z in (FORE + 1.8, 62, 77, 89, top[-1][0])]
    line = [(-x, RAIL + .025 * max(0, z - 60), z) for z, x in pulpit] + [(x, RAIL + .025 * max(0, z - 60), z) for z, x in pulpit[::-1]]
    s.rail(line)
    for z, x in ((FORE + 1.8, xs(FORE + 1.8)), (52, xs(52)), (64, xs(64)), (77, xs(77)), (89, xs(89))):
        for way in (-1, 1): s.rail([(way * x, float(along(SHEER, z)) + .8, z), (way * x, RAIL + .025 * max(0, z - 60), z)], .55, sides=4)
    s.rail([(0, h, top[-1][0]), (0, RAIL + .025 * (top[-1][0] - 60), top[-1][0])], .55, sides=4)
    for way in (-1, 1):
        s.rail([(way * xs(z), RAIL, z) for z in (AFT - 1.8, -60, -78)] + [(way * 36.4, RAIL, -94.8), (way * 9, RAIL, -94.8), (way * 7, RAIL, -96.0), (way * 7, RAIL - 1.6, -98.0), (way * 7, 22, -98.4), (way * 7, -21, -98.4)])
        for x, z in ((xs(AFT - 1.8), AFT - 1.8), (xs(-56), -56), (xs(-76), -76), (36.4, -94.8), (22, -94.8)): s.rail([(way * x, 21, z), (way * x, RAIL, z)], .55, sides=4)
        for y in (4.6, 17): s.rail([(way * 7, y, -96), (way * 7, y, -98.4)], .5, sides=4)
    for y in np.arange(-18.4, 8.4, 5.3): s.rail([(-7, y, -98.4), (7, y, -98.4)], .6, sides=4)
    # What hangs over her sides.
    for z in (-70, -20, 30): tyre(s, 'x', (-43.2, 6.9, z), rope=[(-42.6, 10.4, z), (-41.0, 21.2, z + .3), (-38.6, 21.3, z + .4)] if z < AFT or z > FORE else [(-42.6, 10.4, z), (-41, 20.9, z), (-37.6, 21.3, z)])
    for z in (-52, -2, 24): tyre(s, 'x', (43.2, 6.9, z), rope=[(42.6, 10.4, z), (41.0, 21.2, z + .3), (37.8, 21.3, z + .4)])
    tyre(s, 'z', (0, 13.4, 103.2), 5.0, 2.0, rope=[(-3, 18.4, 102.4), (-3.4, h + .3, 100), (3.4, h + .3, 100), (3, 18.4, 102.4)])
    # Fore deck: a samson post, the windlass, the anchor in its roller with its chain to it.
    iron = 'shipcoat:#5d6562'
    s.box((-1.7, FLOOR, 93.0 - 6), (1.7, 17, 90.4), iron, skip=('down',)), s.cyl('x', (14.6, 88.7), .7, -4.6, 4.6, iron, sides=6)
    for a in (-6.4, 5.0): s.box((a, FLOOR, 63.4), (a + 1.4, 15.4, 70.6), iron, skip=('down',), on={'side': lambda p: weep(p, (4, 9), 3, (4, 9), strength=.5)})
    s.cyl('x', (12.6, 67), 2.3, -5.0, 5.0, 'rust', sides=8, caps=(False, False), on=lambda p: p.lift(-p.every(2.6, 1, 'y') * .12))
    s.cyl('x', (12.6, 67), 2.7, -10.2, -6.4, iron, sides=8, r2=2.0), s.cyl('x', (12.6, 67), 2.0, 6.4, 10.2, iron, sides=8, r2=2.7)
    s.cyl('x', (12.6, 67), 3.7, 2.4, 4.4, 'rust', sides=10, on=lambda p: p.lift(-p.every(2.4, 1.1, 'x') * .18))
    s.box((-4, FLOOR, 64.4), (4, 9.4, 69.8), iron, skip=('down',))
    s.tube([(-1.4, 14.6, 68.6), (-1.2, 12.4, 76), (-.8, 10.6, 84), (-3.2, 13, 90), (-3.0, 24.9, 97), (-3.0, 25.6, 100.4)], .55, 'rust', sides=4, ends=False)
    for x in (-5.0, -1.8): s.box((x, 24.4, 95.6), (x + .7, 27.0, 103.0), iron)
    s.cyl('x', (25.5, 102), 1.0, -4.3, -1.8, 'steel', sides=6, caps=(False, False))
    s.tube([(-3.05, 26.1, 98.6), (-3.05, 25.6, 103.6), (-3.2, 19.6, 105.4)], .62, iron, sides=4)      # the anchor's shank, and its flukes
    s.box((-6.8, 18.4, 104.6), (.4, 19.9, 106.2), iron)
    for x, w in ((-6.6, -1), (.2, 1)):
        with s.turned(('x', 24, (0, 19, 105.4))): s.box((x - .5, 18.8, 104.8), (x + .5, 24.6, 106.0), iron)
    for x, z, turn in ((29.5, 74, 24), (-29.5, 74, -24)): cleat(s, x, float(along(SHEER, z)) + .9, z, -turn)
    for way in (-1, 1): cleat(s, way * 37.0, 21.4, -86)
    # A mooring line, coiled down.
    for i, (r, y) in enumerate(((5.2, 8.6), (5.0, 9.8), (4.4, 10.9))): ring(s, 'y', (-27 + i * .3, y, -83 + i * .4), r, .8, 'cloth:#99906f', n=9, sides=4)
    s.tube([(-22.6, 11, -80), (-28, 12, -78.4), (-33.4, 20, -83), (-36.6, 22.9, -84.4)], .7, 'cloth:#99906f', sides=4, ends=False)
    s.cyl('z', (-25, 4.6), 2.0, -97.6, -95.8, 'rust', sides=8, cap=lambda p: p.lay('#141617', p.disc(p.w / 2, p.h / 2, p.w * .34), of='hole'))      # exhaust
    # Under water: a skeg, the shaft in its bracket, the rudder.
    s.box((-.9, -10.6, -84), (.9, -5, -40), 'shipcoat:#6d4b41', skip=('up',), detail=.5)
    s.cyl('z', (0, -8), .7, -88, -83, 'steel', sides=6)
    s.box((-.7, -11, -98), (.7, -3, -92.6), 'shipcoat:#6d4b41', detail=.5)
    return s


# --- The wheelhouse, from outside ------------------------------------------------------------------------------------------


def brow(y: float) -> float:
    """How far ahead the front stands at a height, where it leans."""
    return FORE + max(0, y - 21.6) / (TOP - 21.6) * (RAKED - FORE)


rect = lambda a, b, c, d: [(a, b), (a, d), (c, d), (c, b)]


def _wall(p: Look, old: bool) -> None:
    y, z, port = p.up, p.across, p.view == 'right'
    gel(p, 'house', old)
    X, Y = p.X, p.Y
    p.lay(GRIME, step(y, 21.4, 20.8) * (.25 if not old else .6), .5)
    if port: spots = [(a, SILL - .4) for q in SIDES for a in (q[0] + .6, q[1] - .4)]
    else: spots = [(a, SILL - .4) for q in SIDES[1:] for a in (q[0] + .6, q[1] - .4)]
    rusty(p, spots, (3, 7), .5)
    p.lay(GRIME, p.runs('win', xs=[X(a) for a, _ in spots], top=Y(SILL - .3), length=(3, 7), width=(2, 4)) * .4, .4)
    rusty(p, [(-33.4, 41), (13.2, 41), (30, 42)], (5, 14), .4 if not old else .75)
    for i, (a, b) in enumerate(SIDES):
        if i == 0 and not port:                                         # a sheet of aluminium where a window was
            m = p.box(*p.R(a - 1.4, SILL - 1.2, b + 1.4, HEAD + 1.0), .1)
            if old:                                                     # boarded up, then
                p.lay(tone('#837560'), m, np.clip(.5 + (p.cloud(3, 'grain', octaves=3, stretch=.12) - .5) * .6, 0, 1), of='wood')
                p.lift(-np.clip(p.shift(m, .9, 1.1) - m, 0, 1) * .13, flat=True)
                x0, y0, x1, y1 = p.R(a - 1.4, SILL - 1.2, b + 1.4, HEAD + 1.0)
                for k in (1, 2): p.lift(-m * step(np.abs(p.y - y0 - (y1 - y0) * k / 3), .8, .4) * .22)
                bolts(p, 2.4, 10, .8, '#5d4b3a', (x0, y0, x1, y1))
                continue
            p.lay(tone(ALU), m, np.clip(.55 + (p.cloud(3, 'brush', octaves=2, stretch=9) - .5) * .35 + (p.cloud(20, 'dull', octaves=2) - .5) * .3, 0, 1), of='steel')
            p.lift(-np.clip(p.shift(m, .9, 1.1) - m, 0, 1) * .13, flat=True)
            x0, y0, x1, y1 = p.R(a - 1.4, SILL - 1.2, b + 1.4, HEAD + 1.0)
            bolts(p, 2, 5.4, .75, '#6d716c', (x0, y0, x1, y1))
            p.lay('#d4d3c4', np.maximum(p.box(x0 - .8, y0 - .6, x1 + .8, y0 + .4, .3), p.box(x1 - .3, y0, x1 + 1.0, y1, .3)) * step(p.cloud(3, 'bead', octaves=2), .2, .3) * .8)      # sealant
            continue
        q = rect(a, SILL, b, HEAD)
        p.lay(tone('#6d726e'), step(p.far(q, True) * 2, 2.6, 2.2) * .95, .55, of='steel')
        p.lift(step(p.far(q, True) * 2, 2.8, 2.4) * step(p.far(q, True) * 2, 1.4, 1.8) * .05)
        p.hole(q, .7)


def _front(p: Look, old: bool) -> None:
    y, x = p.up, p.across
    gel(p, 'brow', old)
    p.lay(GRIME, step(y + (p.cloud(3, 'splash', octaves=2) - .5) * 1.4, 9.8, 9.2) * (.28 if not old else .6), .4)
    X, Y = p.X, p.Y
    words(p, '蛍火丸', X(-13), Y(42.8), 9.6, INK, worn=.08 if not old else .3, strength=.95, gap=5)
    rusty(p, [(-34, 21.6), (-2.6, 21.6), (.6, 21.6), (10.4, 21.6), (13.6, 38), (31.4, 34), (31.4, 14)], (6, 16), .45 if not old else .8)
    for a, b in AHEAD:
        q = rect(a, SILL + .5, b, HEAD + .5)
        p.lay('#2b2e2e', step(p.far(q, True) * 2, 2.2, 1.8) * .95, of='rubber')
        p.hole(q, 1)
    mended(p, -30, 10, -18, 17, 'f', False)
    if old: p.lay('#8d6a4c', p.patches(.12, 9, 'burnt', edge=.1) * .4)


def _behind(p: Look, old: bool) -> None:
    y, x = p.up, p.across
    gel(p, 'after', old)
    p.lay(GRIME, step(y + (p.cloud(3, 'splash', octaves=2) - .5) * 1.4, 9.8, 9.2) * (.28 if not old else .6), .4)
    p.lay('#8f9087', step(np.abs(x) + (p.cloud(6, 'hands', octaves=3) - .5) * 5, 13, 9.5) * step(y, 12, 18) * step(y, 34, 26) * .5)      # hands
    a, b = ASTERN
    q = rect(a, SILL, b, 36.5)
    p.lay(tone('#6d726e'), step(p.far(q, True) * 2, 2.6, 2.2) * .95, .55, of='steel')
    rusty(p, [(a + .6, 21.4), (b - .5, 21.4), (-10, 39.6), (-24, 39.6), (10, 14)], (5, 15), .45 if not old else .8)
    p.hole(q, .7)


def _roof(p: Look, old: bool) -> None:
    x, z = p.across, p.up
    gel(p, 'roof', old, '#a9aa9d', True)
    for a in (-24, 0, 24): p.lift(-step(np.abs(x - a), .5, .2) * .07), p.lift(step(np.abs(x - a - .8), .4, .1) * .04)
    p.lay('#8f9288', p.box(p.X(-9), p.Y(-34), p.X(9), p.Y(40), .4) * step(p.cloud(3, 'grit', octaves=2), .25, .35) * .45, of='concrete')      # where one may tread
    sea.gulls(p, ((p.X(-26), p.Y(18), 4), (p.X(-19), p.Y(24), 2.6), (p.X(-28), p.Y(27), 2.2), (p.X(16), p.Y(33), 3)), 'top')
    for a, b, r in ((0, -14, 7), (-9, -24, 4), (-20, 40, 5)):
        p.lay('#8f6c4e', step(np.hypot(x - a, z - b) + (p.cloud(5, 'rust', a, octaves=4) - .5) * r, r, r * .4) * (.4 if not old else .7))
    if old:
        n = p.cloud(6, 'moss', octaves=4)                               # along her edges and in her seams, where water stands
        near = np.minimum.reduce([37 - np.abs(x), z + 36, 46 - z] + [np.abs(x - a) * 2.2 + 1 for a in (-24, 0, 24)] + [np.hypot(x, z + 14) - 5])
        m = step(near + (n - .5) * 9, 2.6, 1.4)
        p.lay('#6b6551', step(near + (n - .5) * 9, 5, 3.4) * .5, of='soil'), p.lay(ALGAE, m * .85, np.clip(.35 + p.cloud(3, 'g', octaves=2) * .3, 0, 1))


def house(old: bool) -> Part:
    s = Part('house', old, lo=(-44, 6, -40), hi=(44, 48, 50))
    left, right = (s.look(v, v, _wall) for v in ('left', 'right'))
    front, back, top = s.look('front', 'front', _front), s.look('back', 'back', _behind), s.look('top', 'top', _roof)
    s.body((-40, -4, -96), (40, FLOOR, 90)), s.body((-W + 1.8, FLOOR, AFT + 1.8), (W - 1.8, TOP, FORE - 1.8))
    s.face([(-W, 19.4, AFT), (-W, TOP, AFT), (-W, TOP, RAKED), (-W, 21.6, FORE), (-W, 19.4, FORE)], left, (-1, 0, 0))
    s.face([(W, 19.4, AFT), (W, TOP, AFT), (W, TOP, FORE), (W, 19.4, FORE)], right, (1, 0, 0))
    # The front leans out over the helm; beside it the door stands upright under the roof's brow.
    c = 12.8
    s.face([(-W, 21.6, FORE), (-W, TOP, RAKED), (c, TOP, RAKED), (c, 21.6, FORE)], front, (0, 0, 1))
    s.face([(-W, FLOOR, FORE), (-W, 21.6, FORE), (c, 21.6, FORE), (c, FLOOR, FORE)], front, (0, 0, 1))
    s.face([(c, 21.6, FORE), (c, TOP, FORE), (c, TOP, RAKED)], white('cheek', .03, old), (1, 0, 0))
    for a, b, d, e in ((c, FLOOR, 14.4, TOP), (30.4, FLOOR, W, TOP), (14.4, 40, 30.4, TOP)): s.face([(a, b, FORE), (a, e, FORE), (d, e, FORE), (d, b, FORE)], front, (0, 0, 1))
    for a, b, d, e in ((-W, FLOOR, -8, TOP), (8, FLOOR, W, TOP), (-8, 40, 8, TOP)): s.face([(a, b, AFT), (a, e, AFT), (d, e, AFT), (d, b, AFT)], back, (0, 0, -1))
    # Edges of the openings.
    trim, dark = plain('#8a8c80', 'plastic'), plain('#4a4f4c', 'rubber')
    for x0, x1, z0, z1 in ((14.4, 30.4, FORE, FORE_IN), (-8, 8, AFT, AFT_IN)):
        for x, w in ((x0, 1), (x1, -1)): s.face([(x, FLOOR, z0), (x, 40, z0), (x, 40, z1), (x, FLOOR, z1)], trim, (w, 0, 0))
        s.face([(x0, 40, z0), (x1, 40, z0), (x1, 40, z1), (x0, 40, z1)], trim, (0, -1, 0))
        s.face([(x0, FLOOR, z0), (x1, FLOOR, z0), (x1, FLOOR, z1), (x0, FLOOR, z1)], plain(ALU, 'steel'), UP)
    for way in (-1, 1):
        for a, b in SIDES[1 if way < 0 else 0:]:
            q = rect(a, SILL, b, HEAD)
            s.rim([(way * W, y, z) for z, y in q], [(way * WI, y, z) for z, y in q], dark)
    for a, b in AHEAD:
        q, wide = rect(a, SILL + .5, b, HEAD + .5), rect(a - .3, SILL + .2, b + .3, HEAD + .8)      # the slanting wall's texels do not end just where its windows do
        s.rim([(x, y, brow(y)) for x, y in wide], [(x, y, FORE_IN) for x, y in q], trim)
    q = rect(ASTERN[0], SILL, ASTERN[1], 36.5)
    s.rim([(x, y, AFT) for x, y in q], [(x, y, AFT_IN) for x, y in q], dark)
    # The roof, its edge in her colour, and what one sees of it from below.
    R, z0, z1 = 41.0, -38.6, 48.6
    fascia = lambda p: (p.fill(tone(BAND), .5).be('paint'), p.lift((p.cloud(14, 'f', octaves=3) - .5) * .08), p.lay(tone(GEL), step(p.cloud(8, 'chip', octaves=4, stretch=.5), .74 if not old else .62, .78 if not old else .66) * .8),
                        p.lay(RUST, p.runs('f', count=int(p.w / 22), top=0, length=(3, 6), width=(.8, 2)) * .4))
    under = plain('#9b9c8e', 'paint')
    for way in (-1, 1):
        s.face([(way * R, TOP, z0), (way * R, 45.4, z0), (way * R, 45.4, z1), (way * R, TOP, z1)], fascia, (way, 0, 0))
        s.face([(way * R, 45.4, z0), (way * 37, 46.8, z0 + 3), (way * 37, 46.8, z1 - 3), (way * R, 45.4, z1)], top, (way, 1, 0))
        s.face([(way * W, TOP, AFT), (way * R, TOP, z0), (way * R, TOP, z1), (way * W, TOP, FORE if way > 0 else RAKED)], under, (0, -1, 0))
    for z, o, e in ((z0, -1, z0 + 3), (z1, 1, z1 - 3)):
        s.face([(-R, TOP, z), (-R, 45.4, z), (R, 45.4, z), (R, TOP, z)], fascia, (0, 0, o))
        s.face([(-R, 45.4, z), (-37, 46.8, e), (37, 46.8, e), (R, 45.4, z)], top, (0, 1, o))
    s.face([(-37, 46.8, z0 + 3), (-37, 46.8, z1 - 3), (37, 46.8, z1 - 3), (37, 46.8, z0 + 3)], top, UP)
    s.face([(-W, TOP, AFT), (-R, TOP, z0), (R, TOP, z0), (W, TOP, AFT)], under, (0, -1, 0))
    s.face([(-W, TOP, RAKED), (-R, TOP, z1), (R, TOP, z1), (c, TOP, RAKED)], under, (0, -1, 0)), s.face([(c, TOP, RAKED), (R, TOP, z1), (W, TOP, FORE), (c, TOP, FORE)], under, (0, -1, 0))
    _mast(s, old)
    # The rail its after door runs on, and a grip beside each door.
    s.box((-26, 40.4, AFT - 1.3), (9.2, 41.4, AFT), 'steel', skip=('south',))
    s.box((-26, FLOOR, AFT - 1.1), (-8.4, 8.5, AFT), 'steel', skip=('south', 'down'))
    s.tube([(32.4, 18, FORE - .8), (32.4, 18, FORE + 1.4), (32.4, 30, FORE + 1.4), (32.4, 30, FORE - .8)], .5, 'steel', sides=4, ends=False)
    s.tube([(10.6, 18, AFT + .8), (10.6, 18, AFT - 1.4), (10.6, 30, AFT - 1.4), (10.6, 30, AFT + .8)], .5, 'steel', sides=4, ends=False)
    # A wiper before the helm.
    s.box((-17.4, 38.4, brow(38.4) - .1), (-14.6, 39.8, brow(38.4) + 1.3), 'shipcoat:#4c5250')
    s.tube([(-16, 38.6, brow(38.6) + 1.0), (-21.4, 28.2, brow(28.2) + .7)], .28, 'shipcoat:#33383a', sides=3), s.tube([(-22.6, 33.6, brow(33.6) + .5), (-20.6, 23.6, brow(23.6) + .5)], .3, 'rubber', sides=3)
    return s


def _mast(s: Part, old: bool) -> None:
    pole = 'shipcoat:#9a9c90'
    s.box((-4, 46.8, -18), (4, 47.7, -10), 'shipcoat:#7d827b', on={'up': lambda p: bolts(p, 2, 0, .9)}, skip=('down',))
    s.cyl('y', (0, -14), 1.3, 47.7, 77.4, pole, sides=6, r2=.8, caps=(False, True))
    for x in (-9.4, 9.4): s.tube([(x, 46.8, -26), (x * .06, 63.6, -14.6)], .62, pole, sides=4, ends=False), s.box((x - 1.3, 46.8, -27.4), (x + 1.3, 47.3, -24.6), 'shipcoat:#7d827b', skip=('down',))
    s.box((-11.4, 70.2, -14.6), (11.4, 71.2, -13.4), pole)
    # A shelf ahead of it, for the radar; the horn hangs below, and a lamp each side on the yard.
    s.box((-4.4, 59.4, -14), (4.4, 60.2, -3.4), 'shipcoat:#7d827b')
    for x in (-3, 3): s.tube([(x, 59.4, -5), (x * .4, 53.6, -13.2)], .4, pole, sides=4, ends=False)
    s.cyl('y', (0, -8), 3.3, 60.2, 64.6, 'plastic:#aaa99c', sides=8, r2=2.5, on=lambda p: (seam(p, 0, 3, p.w, 3), p.lay('#7d7a68', p.runs('d', count=2, top=0, length=(3, 8), width=(1, 2)) * .4)))
    s.cyl('z', (0, 56.2), 1.0, -13.2, -9.6, 'plastic:#8f9186', sides=8, r2=1.0), s.cyl('z', (0, 56.2), 1.0, -9.6, -5.0, 'plastic:#8f9186', sides=8, r2=3.2, cap=lambda p: p.lay('#26292a', p.disc(p.w / 2, p.h / 2, p.w * .42), of='hole'))
    # Whips: one still up, one snapped.
    s.cyl('y', (31, -33), .8, 46.8, 50, 'plastic:#3c4142', sides=5), s.tube([(31, 50, -33), (31.6, 70, -34.4), (32.8, 90, -37.4)], .27, 'plastic:#b0b0a4', sides=3)
    s.cyl('y', (-31, -33), .8, 46.8, 50, 'plastic:#3c4142', sides=5), s.tube([(-31, 50, -33), (-31.4, 60, -33.4)], .27, 'plastic:#b0b0a4', sides=3), s.tube([(-31.4, 60, -33.4), (-35.6, 53.6, -36), (-37.6, 48.6, -37.8)], .27, 'plastic:#b0b0a4', sides=3)
    # The searchlight over the helm.
    s.cyl('y', (-20, 38), 1.5, 46.8, 49.2, 'shipcoat:#5d6562', sides=6)
    s.tube([(-23.4, 53, 38), (-23.4, 49.6, 38), (-16.6, 49.6, 38), (-16.6, 53, 38)], .5, 'shipcoat:#5d6562', sides=4)
    s.cyl('z', (-20, 53.4), 3.1, 35.6, 41, 'shipcoat:#7d827b', sides=10, r2=3.4, cap=lambda p: (p.lay('#2b3134', p.disc(p.w / 2, p.h / 2, p.w * .43), of='glass'), p.lay('#7f8f90', p.disc(p.w * .42, p.h * .4, p.w * .2) * .5)))


# --- The cabin ---------------------------------------------------------------------------------------------------------------


def _lining(p: Look, old: bool, holes, stained=()) -> None:
    y, x = p.up, p.across
    p.fill(tone(LINING, .8), .52).be('plastic')
    p.lift((p.cloud(34, 'broad', octaves=2) - .5) * .04)
    m = step(y, 20.4, 20.2)
    grain = p.cloud(3, 'grain', octaves=3, stretch=.1)
    p.lay(tone(VENEER), m, np.clip(.5 + (grain - .5) * .5, 0, 1), of='wood')
    p.lift(-step(np.abs(y - 20.6), .5, .25) * .12), p.lift(step(np.abs(y - 21.1), .4, .15) * .05)
    for a in range(-36, 48, 12): p.lift(-step(np.abs(x - a), .4, .15) * m * .1)
    p.lay('#5b5140', step(y, 10.4, 8) * p.cloud(6, 'kick', octaves=4) * .7)
    for h in holes:
        p.lay('#6f6f63', step(p.far(h, True) * 2, 2.2, 1.8) * .95, of='rubber')
        p.lay('#7d7560', step(p.y, p.Y(min(b for _, b in h)) - 1, p.Y(min(b for _, b in h)) + 1) * p.runs('leak', xs=[p.X(h[0][0] + 1), p.X(h[2][0] - 1)], top=p.Y(h[0][1]), length=(3, 10), width=(1, 3)) * (.45 if not old else .8))
        p.cut(p.area(h, .7))
    if old:
        n = p.cloud(5, 'mould', octaves=4)
        p.lay('#8c7f64', step(y + (n - .5) * 5, 20.8, 22.4) * np.full_like(p.x, .35))
        p.lay('#4c5042', step(TOP - y + (n - .5) * 5, 2.6, 1.0) * .6 + step(y - FLOOR + (n - .5) * 5, 3.4, 1.4) * .7)


def _floor(p: Look, old: bool) -> None:
    x, z = p.across, p.up
    p.fill(tone('#5c635d'), .5).be('rubber')
    p.lift((p.cloud(26, 'broad', octaves=2) - .5) * .05)
    p.lift(np.maximum(p.every(6, 2.2, 'x', 1) * p.every(6, 2.2, 'y', 1), p.every(6, 2.2, 'x', 4) * p.every(6, 2.2, 'y', 4)) * .06)
    way = np.minimum(np.hypot(np.clip(np.abs(x) - 5, 0, 99), np.clip(z - 8, 0, 99) * .8), np.hypot(np.clip(np.abs(x - 21) - 4, 0, 99), np.clip(8 - z, 0, 99) * .8))
    p.lay('#7a7a6b', step(way + (p.cloud(9, 'worn', octaves=4) - .5) * 9, 7, 2) * .45, of='rubber')
    edge = step(np.minimum(WI - np.abs(x), np.minimum(z - AFT_IN, FORE_IN - z)), 4, .4)
    p.lay('#3d3f38', edge * p.cloud(7, 'dirt', octaves=4) * .7)
    if old:
        n = p.cloud(7, 'silt', octaves=4)                               # blown in at the doors, and along the walls
        door = np.minimum(np.hypot(x * .8, z - AFT_IN), np.hypot((x - 22) * .8, z - FORE_IN))
        m = np.maximum(step(door + (n - .5) * 12, 18, 14), step(np.minimum(WI - np.abs(x), np.minimum(z - AFT_IN, FORE_IN - z)) + (n - .5) * 5, 3.4, 2))
        p.lay('#655e4b', m * .85, np.clip(.4 + n * .3, 0, 1), of='mud')


def _ceiling(p: Look, old: bool) -> None:
    x, z = p.across, p.up
    p.fill(tone('#b1af9f', .8), .54).be('plastic')
    for a in (-18, 0, 18): p.lift(-step(np.abs(x - a), .4, .1) * .09)
    for a in (-10, 16): p.lift(-step(np.abs(z - a), .4, .1) * .09)
    p.lay('#8c7a5c', p.patches(.05 if not old else .12, 13, 'leak', edge=.1) * .4)
    p.lay('#7d6a4e', step(np.hypot(x - 1, z - 6) + (p.cloud(5, 'smoke', octaves=3) - .5) * 6, 10, 4) * .25)      # over the lamp
    if old: p.lay('#4c5042', step(np.minimum(WI - np.abs(x), np.minimum(z - AFT_IN, FORE_IN - z)) + (p.cloud(5, 'mould', octaves=4) - .5) * 9, 4, 1.6) * .65)


def cabin(old: bool) -> Part:
    s = Part('cabin', old, lo=(-40, 6, -38), hi=(40, 46, 44), dirt=.4)
    for lo, hi in (((-39, 6, -37), (-WI, 21, 41)), ((WI, 6, -37), (39, 21, 41)), ((-39, 6, 39.5), (12, 21, 41)), ((-39, 6, -37), (-8, TOP, AFT_IN)), ((-39, TOP, -37), (39, 47, 45)), ((-39, 4, -37), (39, FLOOR - .02, 45))): s.body(lo, hi)
    r = lambda a, b: rect(a, SILL, b, HEAD)
    left = s.look('left', 'left', lambda p, o: _lining(p, o, [r(*q) for q in SIDES[1:]])), s.look('right', 'right', lambda p, o: _lining(p, o, [r(*q) for q in SIDES]))
    fore = s.look('fore', 'front', lambda p, o: _lining(p, o, [rect(a, SILL + .5, b, HEAD + .5) for a, b in AHEAD]))
    aft = s.look('aft', 'back', lambda p, o: _lining(p, o, [rect(ASTERN[0], SILL, ASTERN[1], 36.5)]))
    for way, look in ((-1, left[0]), (1, left[1])): s.face([(way * WI, FLOOR, AFT_IN), (way * WI, TOP, AFT_IN), (way * WI, TOP, FORE_IN), (way * WI, FLOOR, FORE_IN)], look, (-way, 0, 0))
    for z, look, o, x0, x1 in ((FORE_IN, fore, -1, 14.4, 30.4), (AFT_IN, aft, 1, -8, 8)):
        for a, b, d, e in ((-WI, FLOOR, x0, TOP), (x1, FLOOR, WI, TOP), (x0, 40, x1, TOP)): s.face([(a, b, z), (a, e, z), (d, e, z), (d, b, z)], look, (0, 0, o))
    s.face([(-WI, FLOOR, AFT_IN), (-WI, FLOOR, FORE_IN), (WI, FLOOR, FORE_IN), (WI, FLOOR, AFT_IN)], s.look('floor', 'top', _floor), UP)
    s.face([(-WI, TOP, AFT_IN), (-WI, TOP, FORE_IN), (WI, TOP, FORE_IN), (WI, TOP, AFT_IN)], s.look('ceiling', 'top', _ceiling), (0, -1, 0), detail=.5)
    _helm(s, old), _bench(s, old), _lockers(s, old), _heater(s, old)
    return s


HELM = (-14.4, 20.4, 28.9)                                              # the wheel's hub


def _helm(s: Part, old: bool) -> None:
    x0, x1, m = -26.4, -2.8, 'shipcoat:#7c857c'
    k = 1.5                                                             # finer than the rest: one looks at it all the while

    def dial(p, x, y, r, turn):
        d, a = np.hypot(p.x - x, p.y - y), math.radians(turn)
        p.lay('#1d2122', (d < r + .5) * 1.0), p.lay('#c9c5b0', (d < r - .5) * 1.0, of='paper')
        u, v = p.x - x, p.y - y
        on, off = u * math.sin(a) - v * math.cos(a), np.abs(u * math.cos(a) + v * math.sin(a))
        p.lay('#2d2a27', (on > -.6) * (on < r - .8) * (off < .8) * 1.0)

    def board(p):                                                       # its sloping face: dials, switches, lamps
        w, h = p.w, p.h
        p.lay('#3b4240', p.box(3, 1.6, w - 3, h - 1.6, .3), of='plastic')
        for i, (x, turn) in enumerate(((.12, -50), (.25, 35), (.80, 10))): dial(p, round(w * x), round(h * .5), 5.5, turn if not old else -120)
        for x in (.36, .41, .46): p.lay('#a8a694', p.box(w * x - 1, h * .32, w * x + 1, h * .56, .1)), p.lay('#1d2122', p.box(w * x - 1, h * .56, w * x + 1, h * .7, .1))
        for x, c in ((.55, '#a7453a'), (.60, '#b08a45'), (.65, '#5f7d58')): p.lay(c, p.disc(w * x, h * .5, 1.2))
    prism(s, 'x', [(FORE_IN, FLOOR), (FORE_IN, 21.6), (35.4, 22.2), (30.6, 19.0), (31.4, FLOOR)], x0, x1, m, skip=(0, 4),
          on={2: board, 1: lambda p: p.lay('#3f4644', p.box(-1, -1, p.w + 1, p.h * .8, .2) * .8), 3: lambda p: (frame(p, 5, 5, p.w * .46, p.h - 3, .9, .12), frame(p, p.w * .54, 5, p.w - 5, p.h - 3, .9, .12), p.lay('#33383a', p.box(p.w * .41, 12, p.w * .44, 15, .2)), p.lay('#33383a', p.box(p.w * .57, 12, p.w * .60, 15, .2)))}, detail=k)
    # The column behind the wheel.
    with s.turned(('x', 24, HELM)): s.cyl('z', (HELM[0], HELM[1]), 1.1, HELM[2] + .4, HELM[2] + 4, 'steel', sides=6)
    # Compass: a bowl in a ring, its card under glass.
    s.cyl('y', (HELM[0], 36.2), 2.6, 21.9, 23.4, 'shipcoat:#4c5250', sides=8, keep=True), s.cyl('y', (HELM[0], 36.2), 2.1, 23.4, 25.0, 'glass', sides=8, r2=1.5, detail=2, on=lambda p: p.lay('#c9c5b0', p.box(-99, p.h * .5, 999, p.h, .2) * .8),
          cap=lambda p: (p.lay('#1f2628', p.disc(p.w / 2, p.h / 2, p.w * .46)), p.lay('#cfcab4', (p.disc(p.w / 2, p.h / 2, p.w * .38) - p.disc(p.w / 2, p.h / 2, p.w * .26)) * .9), p.lay('#a7453a', p.box(p.w / 2 - .5, p.h * .12, p.w / 2 + .5, p.h * .5, .1))))
    # The plotter: dead, a crack across it.
    with s.turned(('y', -18, (-23, 0, 36)), ('x', 8, (-23, 22, 36))):
        s.box((-24, 21.6, 35.0), (-22, 23, 36.4), 'plastic:#33383a', skip=('down', 'up'))

        def dead(p):
            p.lay('#161c1e', p.box(2, 2, p.w - 2, p.h - 3.4, .3), of='glass')
            p.lay('#39494c', p.box(2, 2, p.w - 2, p.h - 3.4, .3) * step(np.abs(p.x + p.y * .8 - p.w * .62), 2.6, 2.2) * .6)
            p.lay('#8b9896', p.crack(p.w * .3, 2, 13, 60, 'dead', width=.5, wander=.3, fork=.2) * .8)
            for x in range(3, int(p.w) - 3, 4): p.lay('#6d726e', p.box(x, p.h - 2.4, x + 2, p.h - 1.2, .1))
        s.box((-27, 22.8, 34.6), (-19, 28.4, 36.8), 'plastic:#3c4142', on={'north': dead}, detail=1.5)
    # Throttle and gear: a red knob and a black.
    s.box((-7.6, 21.2, 33.2), (-3.8, 22.8, 38.2), 'plastic:#4c5250', skip=('down',))
    for x, a, c in ((-6.6, 26, '#8f3f35'), (-4.8, -10, '#26292b')):
        with s.turned(('x', a, (x, 22.4, 35.8))): s.box((x - .3, 22.4, 35.5), (x + .3, 26.6, 36.1), 'steel', skip=('down',)), s.cyl('y', (x, 35.8), .75, 26.6, 28.2, f'plastic:{c}', sides=6)
    # A radio under the ceiling, its microphone on a curly cord.
    s.box((-29, 39.6, 31), (-20.6, 42.6, 36.4), 'plastic:#3c4142', on={'north': lambda p: (p.lay('#161c1e', p.box(2, 1.4, 8, 4, .1)), p.lay('#8d928f', p.disc(11, 3, 1.1)), p.lay('#8d928f', p.disc(14.4, 3, .9)))}, skip=())
    s.box((-28.2, TOP - .6, 32), (-21.4, TOP, 35), 'steel', skip=('up',))
    s.tube([(-28, 40, 31), (-29.4, 36.4, 30.4), (-32.0, 35.6, 34), (-34.6, 38.2, 37.2)], .3, 'rubber', sides=3, ends=False), s.box((-WI, 38, 36.4), (-34.2, 41.4, 38.2), 'plastic:#33383a', skip=('west',))
    # The chair: vinyl, split and taped.
    c, z = HELM[0], 18.7
    s.cyl('y', (c, z), 3.6, FLOOR, 8.9, 'shipcoat:#5d6562', sides=8, r2=2.4), s.cyl('y', (c, z), 1.2, 8.9, 13, 'steel', sides=6, caps=(False, False))
    vinyl = 'vinyl:#5a4b41'
    tape = lambda p: (seam(p, 2, 0, 2, p.h, 1, .08), seam(p, p.w - 2, 0, p.w - 2, p.h, 1, .08), p.lay('#8d928f', p.box(p.w * .3, p.h * .3, p.w * .72, p.h * .3 + 3.2, .2) * .9, of='plastic'))
    s.box((c - 4.4, 13, z - 3.8), (c + 4.4, 15.2, z + 4.2), vinyl, on={'up': tape})
    with s.turned(('x', 8, (c, 15, z - 4))): s.box((c - 4.2, 15.6, z - 5.4), (c + 4.2, 25.4, z - 3.6), vinyl, on={'north': tape, 'south': tape})
    for x in (c - 3.4, c + 3.4): s.box((x - .4, 13.6, z - 5.1), (x + .4, 17, z - 4.1), 'steel')


SEATS = (-20.6, -7.8, 5.0, 17.8)                                        # along the bench


def _bench(s: Part, old: bool) -> None:
    """Four sit on it, or one lies on it on a stretcher: 3.4 blocks."""
    x0, z0, z1 = 28.0, -32.6, 22.4

    def front(p):                                                       # lids of ply, and one bay open: jackets in it
        p.fill(tone(VENEER), .5).be('wood'), p.lift((p.cloud(3, 'grain', octaves=3, stretch=.1) - .5) * .12)
        for i in range(4):
            a, b = p.w * i / 4 + 2.2, p.w * (i + 1) / 4 - 2.2
            if i == 1:
                p.lay('#1d1f1c', p.box(a, 2, b, p.h - 1.4, .2), of='hole')
                for k in range(3): p.lay(tone('#a8603c'), p.box(a + 1 + k * 7.4, 5.2, a + 7.4 + k * 7.4, p.h - 1.6, .6), .5, of='cloth'), p.lay('#c2bfae', p.box(a + 1 + k * 7.4, 8, a + 7.4 + k * 7.4, 9.1, .2) * .8)
            else: frame(p, a, 2.4, b, p.h - 1.8, .9, .12), p.lay('#2c2a24', p.disc((a + b) / 2, 4.6, 1.2))
    s.box((x0, FLOOR, z0), (WI, 13.4, z1), 'plastic:#7f6c52', on={'west': front}, skip=('east', 'down', 'up', 'north'))
    split = lambda p: ([seam(p, 0, p.h * k / 4, p.w, p.h * k / 4, 1.1, .13) for k in (1, 2, 3)], p.lay('#8d928f', p.box(3, p.h * .64, 11, p.h * .64 + 3.4, .2) * .9, of='plastic'), p.lift(-step(p.cloud(14, 'sat', octaves=2), .5, .8) * .05))
    s.box((x0 - .5, 13.4, z0 - .4), (WI, 15.2, z1 + .4), 'vinyl:#5f6f66', on={'up': split, 'west': lambda p: [seam(p, p.w * k / 4, 0, p.w * k / 4, p.h, 1, .1) for k in (1, 2, 3)]}, skip=('east', 'down', 'north'))
    s.box((WI - 1.4, 16.6, z0), (WI, 21.0, z1), 'vinyl:#5f6f66', on={'west': lambda p: [seam(p, p.w * k / 4, 0, p.w * k / 4, p.h, 1, .1) for k in (1, 2, 3)]}, skip=('east',))


def _lockers(s: Part, old: bool) -> None:
    for i, (a, word) in enumerate(((-35.6, '救命具'), (-22.8, '工具'))):
        def door(p, word=word, i=i):
            frame(p, 1.6, 1.6, p.w - 1.6, p.h - 1.6, 1, .16)
            vent(p, 6, 6, p.w - 6, 13, 2.4), vent(p, 6, p.h - 12, p.w - 6, p.h - 6, 2.4)
            p.lay('#c2bfae', p.box(5, 16, 17, 47, .2) * .95, of='paper'), text(p, word, 6, 17 if len(word) == 3 else 21, 9.6, '#33373a', down=True, worn=.03)
            panel(p, p.w - 6.4, 30, p.w - 3.8, 37, '#9a9c90', .1)
            if old: p.lay(RUST, step(p.cloud(9, 'eaten', i, octaves=5) + step(p.y, p.h - 14, p.h) * .3, .68, .74) * .9, .4)
        s.box((a, FLOOR + 1, AFT_IN), (a + 12.6, 36, -24.6), 'shipcoat:#73827a', on={'south': door, 'east': lambda p: p.lift(-p.every(9, 1, 'y', 4) * .03)}, skip=('north', 'down') + (('west',) if i == 0 else ()), loose=True)
        s.box((a + .6, FLOOR, AFT_IN), (a + 12, FLOOR + 1, -25.4), 'shipcoat:#4c5250', skip=('north', 'down', 'up'))


def _heater(s: Part, old: bool) -> None:
    """It takes its warmth from the engine: two hoses come up through the floor."""
    z0, z1 = -8.6, 6.0

    def grille(p):
        w, h = p.w, p.h
        p.lay('#2a2c2a', p.box(3, 3, w - 3, h * .5, .3), of='hole', up=-.2)
        for x in np.arange(5, w - 3, 3): p.lay('#9a9c90', p.box(x - .55, 3, x + .55, h * .5, .1), of='steel')
        p.lay('#c2bfae', p.box(3, h * .56, w * .62, h - 2, .1) * .95, of='paper'), text(p, '暖房', w * .33, h * .555, h * .37, '#8f3f35', anchor='middle', worn=0)
        p.lay('#26292b', p.disc(w * .84, h * .76, 3)), p.lay('#c2bfae', p.box(w * .84 - .5, h * .76 - 2.6, w * .84 + .5, h * .76, .1))
        if old: p.lay(RUST, step(p.cloud(7, 'eaten', octaves=5), .6, .66) * .9, .4)
    s.box((-WI, 9.6, z0), (-29.8, 19.4, z1), 'shipcoat:#a08f6c', on={'east': grille}, skip=('west',), detail=1.5)
    for z in (z0 + 1.4, z1 - 1.4): s.box((-34.6, FLOOR, z - .5), (-31, 9.6, z + .5), 'shipcoat:#4c5250', skip=('up', 'down'))
    for z in (z1 + 1.2, z1 + 3.0): s.tube([(-34.2, FLOOR, z), (-34.2, 11.6, z), (-34.0, 12.6, z1 - .2)], .55, 'rubber', sides=4, ends=False)
    s.tube([(-WI, 21.0, z0 + .6), (-32.6, 21.0, z0 + .6), (-32.6, 21.0, z1 - .6), (-WI, 21.0, z1 - .6)], .35, 'steel', sides=4, ends=False)      # to dry things on


# --- Glass -------------------------------------------------------------------------------------------------------------------


SET = .6                                                                # how far a pane goes into the wall round it: no daylight beside it


def _pane(key, slide: bool, old: bool, how: str = ''):
    """Clear but for what the years left at its edges and a streak of sky: one looks through it, in and out."""
    def on(p):
        u, v = np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)
        n = p.cloud(5, 'salt', key, octaves=4)
        corner = np.clip(1 - u / 15, 0, 1) * np.clip(1 - (p.h - p.y) / 13, 0, 1) + np.clip(1 - (p.h - p.y) / 5, 0, 1) * .55
        dirt = step(corner * (1.6 if old else 1.25) + n * .5 - (.3 if old else .42), .5, .54)
        d = np.floor(p.x) + np.floor(p.y) - np.floor(p.w * .42)          # a streak of sky, texel by texel
        shine = ((d >= 0) & (d < 2) & (p.y > 5) & (p.y < p.h * .5)) | ((d == 4) & (p.y > 5) & (p.y < p.h * .34))
        keep = np.maximum(dirt, shine)
        p.fill('#b7c6c4', of='glass'), p.lay('#a3a08e', dirt, of='glass')
        if how == 'cracked':
            cx, cy = p.w * .68, p.h * .4
            c = np.maximum.reduce([p.crack(cx, cy, 26, a, 'c', key, a, width=.6, wander=.16, fork=.08) for a in (15, 80, 150, 205, 262, 320)])
            p.lay('#cfd8d4', c, of='glass'), keep.__setitem__(c > .4, 1)
        if how == 'out':                                                # shards are left in the frame
            keep = step(np.minimum(u, v) - 2 * SET + (p.cloud(6, 'shard', key, octaves=2) - .5) * 9, 2.4, 2.0)
        if how == 'board':
            p.fill(tone('#8a7a5e'), .5).be('wood'), p.lift((p.cloud(3, 'grain', octaves=3, stretch=.12) - .5) * .16)
            for y in (p.h / 3, p.h * 2 / 3): p.lift(-step(np.abs(p.y - y), .8, .4) * .25)
            for x in (3, p.w - 3):
                for y in (4, p.h * .5, p.h - 4): bolt(p, x, y, .8, '#6d5040')
            keep = np.ones_like(p.x)
        edge = np.minimum(u, v) < 2 * SET + (.9 if slide else .4)
        rim = edge | (slide & (np.abs(p.x - p.w / 2) < 1.3))
        p.lay(RUBBER, edge, of='rubber')
        if slide: p.lay(tone(ALU), rim if how != 'out' else edge, .55, of='steel'), p.lift((slide & (how != 'out') & (np.abs(p.x - p.w / 2 - 1.3) < .4)) * -.12)
        keep = np.maximum(keep, rim if how != 'out' else edge)
        p.cut(keep < .5)
    return on


def glass(old: bool) -> Part:
    s = Part('glass', old, dirt=0)
    for way in (-1, 1):
        x = way * (W - .3)
        for i, (a, b) in enumerate(SIDES):
            if i == 0 and way < 0: continue
            y0, y1, a, b = SILL - SET, HEAD + SET, a - SET, b + SET
            how = {(1, 1): 'out', (-1, 2): 'board'}.get((way, i), '') if old else ''
            s.quad([(x, y1, b), (x, y0, b), (x, y0, a), (x, y1, a)] if way > 0 else [(x, y1, a), (x, y0, a), (x, y0, b), (x, y1, b)], 'glass', on=_pane((way, i), True, old, how), both=True, shade=False, name=f'pane {way} {i}')
    for i, (a, b) in enumerate(AHEAD):
        y0, y1, a, b = SILL + .5 - SET, HEAD + .5 + SET, a - SET, b + SET
        s.quad([(a, y1, brow(y1) - .3), (a, y0, brow(y0) - .3), (b, y0, brow(y0) - .3), (b, y1, brow(y1) - .3)], 'glass', on=_pane(('f', i), False, old), both=True, shade=False, name=f'ahead {i}')
    a, b, y0, y1 = ASTERN[0] - SET, ASTERN[1] + SET, SILL - SET, 36.5 + SET
    s.quad([(b, y1, AFT + .3), (b, y0, AFT + .3), (a, y0, AFT + .3), (a, y1, AFT + .3)], 'glass', on=_pane('aft', True, old, 'cracked' if old else ''), both=True, shade=False, name='astern')
    return s


# --- What moves, lights up or may be missing -------------------------------------------------------------------------------


def wheel(old: bool = False) -> Part:
    s = Part('wheel')
    with s.turned(('x', 24, HELM)):
        x, y, z = HELM
        ring(s, 'z', HELM, 4.6, .62, 'vinyl:#33302b', n=14, sides=5)
        for a in (90, 210, 330):
            t = math.radians(a)
            s.tube([(x + math.cos(t) * .8, y + math.sin(t) * .8, z), (x + math.cos(t) * 4.4, y + math.sin(t) * 4.4, z)], .42, 'steel', sides=4, ends=False)
        s.cyl('z', (x, y), 1.3, z - .8, z + .5, 'steel', sides=8)
        s.cyl('z', (x + 2.6, y + 3.6), .55, z - 2.2, z - .3, 'timber:#6b4d38', sides=6)      # a knob to spin it by
    return s


def radar(old: bool = False) -> Part:
    s = Part('radar')
    prism(s, 'x', [(-9.6, 65.2), (-9.6, 67.0), (-8.6, 68.0), (-7.2, 68.0), (-6.6, 67.2), (-6.6, 65.2)], -11, 11, 'plastic:#b1b0a3',
          on={3: lambda p: p.lay('#6d726e', p.box(3, p.h * .2, p.w - 3, p.h * .8, .2) * .4), 4: lambda p: p.lay('#7d7a68', p.runs('w', count=5, top=0, length=(2, 5), width=(1, 2)) * .5)})
    s.cyl('y', (0, -8), 1.4, 64.6, 65.2, 'steel', sides=6, caps=(False, False))
    return s


def screw(old: bool = False) -> Part:
    s = Part('screw')
    s.cyl('z', (0, -8), 1.0, -91, -88, 'brass_old', sides=6, r2=1.2)
    for k in range(3):
        with s.turned(('z', 120 * k, (0, -8, 0))): s.quad([(-1.3, -4.8, -90.6), (-.6, -7.4, -90.0), (.6, -7.4, -88.8), (1.5, -4.8, -88.0)], 'brass_old', both=True, name=f'blade {k}')
    return s


def door_aft(old: bool = False) -> Part:
    """Slides to starboard on its rail; drawn shut. Open, it lies 16.6 further that way."""
    s = Part('door_aft', old)

    def leaf(p):
        gel(p, 'leaf', old), frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .9, .1)
        p.lay('#8f9087', step(np.hypot((p.x - p.w * .82) / 6, (p.y - p.h * .5) / 9), 1, .5) * .45)
        x0, y0, x1, y1 = 7, 7, p.w - 7, 30
        p.lay('#2b2e2e', p.box(x0 - 1.4, y0 - 1.4, x1 + 1.4, y1 + 1.4, .6), of='rubber')
        m = p.box(x0, y0, x1, y1, .5)
        d = p.x + p.y * .8 - p.w * .8
        shine = (np.abs(d) < 1.2) | (np.abs(d - 4) < .5) | (p.y > y1 - 2.4 - 2 * p.cloud(5, 'dirt', octaves=3))
        p.lay('#a7bab8', m, of='glass'), p.cut(m * (1 - shine))
        p.lay(tone(ALU), p.box(p.w * .84, p.h * .46, p.w * .9, p.h * .6, .2), .6, of='steel')
    s.box((-8.5, 8.5, AFT - 1.1), (8.5, 41, AFT - .3), 'plastic:white', on={'south': leaf, 'north': lambda p: (leaf(p), p.mirror())}, hollow=True)
    q = rect(-5, 26, 5, 37.5)
    s.rim([(x, y, AFT - 1.1) for x, y in q], [(x, y, AFT - .3) for x, y in q], plain('#2b2e2e', 'rubber'))
    for x in (-6, 6): s.cyl('z', (x, 41.6), .8, AFT - 1.0, AFT - .4, 'steel', sides=6)
    return s


def door_fore(old: bool = False) -> Part:
    """Swings inwards about its port edge; drawn shut."""
    s = Part('door_fore', old)

    def leaf(p, fore=True):
        gel(p, 'leaf f', old), frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .9, .1)
        x0, y0, x1, y1 = 8, 6, p.w - 8, 30
        p.lay('#2b2e2e', p.box(x0 - 1.4, y0 - 1.4, x1 + 1.4, y1 + 1.4, .6), of='rubber')
        d = np.floor(p.x) + np.floor(p.y) - 26
        shine = ((d >= 0) & (d < 2) & (p.y < 19)) | (d == 4) & (p.y < 15)
        p.lay('#b7c6c4', p.box(x0, y0, x1, y1, .01), of='glass'), p.cut(p.box(x0, y0, x1, y1, .01) * (1 - shine * fore))
        p.lay(tone(ALU), p.box(p.w * .1, p.h * .48, p.w * .24, p.h * .53, .2), .6, of='steel')
        for y in (9, p.h * .5, p.h - 9): p.lay('#6d726e', p.box(p.w - 2.6, y - 2, p.w, y + 2, .2), of='steel')
    q = rect(18.5, 25, 26.5, 37)
    s.rim([(x, y, FORE_IN + 1.0) for x, y in q], [(x, y, FORE_IN + .1) for x, y in q], plain('#2b2e2e', 'rubber'))
    s.box((14.5, 8.5, FORE_IN + .1), (30.5, 40, FORE_IN + 1.0), 'plastic:white', on={'south': leaf, 'north': lambda p: (leaf(p, False), p.mirror())}, hollow=True)
    return s


def hatch(old: bool = False) -> Part:
    """The lid over the engine: hinged at its fore edge, drawn shut."""
    s = Part('hatch', old)
    x0, z0, x1, z1 = HATCH

    def lid(p):
        p.fill(tone(DECK), .5).be('concrete'), p.lift((p.cloud(1.5, 'grit', octaves=2) - .5) * .045)
        m = 1 - p.box(2.6, 2.6, p.w - 2.6, p.h - 2.6, .3)
        p.lay('#a3a698', m), p.lay('#9c9f92', step(p.cloud(6, 'worn', octaves=4), .52, .58) * .7)
        for x in (p.w * .28, p.w * .72): p.lay('#2a2e2d', p.box(x - 2.4, p.h - 6.4, x + 2.4, p.h - 4.2, .4)), p.lay('#9a9c90', p.box(x - 2, p.h - 5.4, x + 2, p.h - 4.8, .2))
        for x in (6, p.w - 6): p.lay('#6d726e', p.box(x - 2.4, .4, x + 2.4, 3, .2), of='steel')
        if old: p.lay(ALGAE, step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)) + (p.cloud(5, 'g', octaves=4) - .5) * 9, 4, 2) * .8, .45)
    s.box((x0 - .5, 7.4, z0 - .5), (x1 + .5, 8.3, z1 + .5), 'plastic:#a3a698', on={'up': lambda p: (lid(p), p.__setattr__('lab', p.lab[::-1].copy()))})
    return s


def lamp(lit: bool) -> Part:
    """The cabin's only one, a bulkhead lamp in a cage."""
    s = Part('lamp_on' if lit else 'lamp_off')
    x, z = 1.0, 6.0
    s.cyl('y', (x, z), 3.4, 42.3, TOP, 'shipcoat:#7d827b', sides=10, caps=(True, False))
    s.cyl('y', (x, z), 1.7, 40.0, 42.3, 'glow:#e2b877' if lit else 'plastic:#b5ad90', sides=8, r2=2.5, caps=(True, False), lit=15 if lit else 0, detail=2)
    for a in (0, 90):
        with s.turned(('y', a, (x, 0, z))): s.tube([(x - 3.1, 42.3, z), (x - 2.7, 40.4, z), (x - 1.4, 39.5, z), (x + 1.4, 39.5, z), (x + 2.7, 40.4, z), (x + 3.1, 42.3, z)], .24, 'steel', sides=3, ends=False)
    return s


def lights(lit: bool) -> Part:
    """What others see her by: white at the masthead, green to starboard, red to port."""
    s = Part('lights_on' if lit else 'lights_off')
    glow = lambda c, off: (f'glow:{c}' if lit else f'plastic:{off}')
    s.cyl('y', (0, -14), 1.5, 77.4, 78.2, 'shipcoat:#4c5250', sides=8, keep=True), s.cyl('y', (0, -14), 1.25, 78.2, 80.8, glow('#efdcae', '#a9a998'), sides=8, caps=(False, False), lit=15 if lit else 0, detail=2), s.cyl('y', (0, -14), 1.5, 80.8, 81.5, 'shipcoat:#4c5250', sides=8, keep=True)
    for way, c, off in ((-1, '#5fae86', '#3c5c4c'), (1, '#c0584a', '#6a3a34')):
        a, b = sorted((way * 38.2, way * 41.4))
        s.box((a, 46.0, 34), (b, 46.9, 40), 'shipcoat:#4c5250'), s.box((a if way > 0 else b - .7, 46.9, 34), (a + .7 if way > 0 else b, 49.6, 40), 'shipcoat:#33383a')
        s.box((a + .9 if way > 0 else a + .4, 46.9, 35.2), (b - .4 if way > 0 else b - .9, 49.2, 38.8), glow(c, off), lit=15 if lit else 0, skip=('down',), detail=2)
    return s


def heater_light(lit: bool) -> Part:
    """Beside the heater's knob: it is warm, for the engine runs."""
    s = Part('heater_on' if lit else 'heater_off')
    s.box((-29.9, 14.0, -7.8), (-29.5, 15.0, -6.8), 'glow:#e08a4a' if lit else 'plastic:#5a3a2c', lit=13 if lit else 0, skip=('west',), detail=2)
    return s


class _Taken:
    """Stands in for a Kit: keeps the thing a kit's function builds instead of writing it."""
    def big(self, id, size, s, **kw): self.solid = s
    def __getattr__(self, name): return lambda *a, **kw: None


def _thawed(on):
    """A painter without the frost it lays."""
    def fn(p):
        lay = p.lay
        p.lay = lambda colour, *a, **kw: p if colour == '#cfd6d6' else lay(colour, *a, **kw)
        on(p)
        del p.lay
    return fn if on else None


def pump(old: bool = False) -> Part:
    """The divers' air pump, as it stands on the ice (kits/sea.py): the same hands draw it. Its hose lies coiled beside it here."""
    k = _Taken()
    sea.hand_air_pump(k)
    s, m = Part('pump'), rotation('y', 90)
    move = lambda q: m @ (q - np.array((0, 0, 8.0))) + np.array((28.0, FLOOR, -53.0))
    for h in k.solid.hulls:
        n = h.n @ m.T
        c = np.array([move(np.array((x, y, z))) for x in (h.lo[0], h.hi[0]) for y in (h.lo[1], h.hi[1]) for z in (h.lo[2], h.hi[2])])
        s.hulls.append(Hull(n, h.d + n @ move(np.zeros(3)), c.min(0), c.max(0), h.cond))
    s.name = 'hand_air_pump'                                            # its paint is seeded by it
    for pa in k.solid.patches:
        if pa.mat == 'rubber' and pa.name == 'quad': continue           # the hose
        s.patches.append(replace(pa, p=move(pa.p), u=m @ pa.u, v=m @ pa.v, n=m @ pa.n, box=-1, on=_thawed(pa.on)))
    for i, r in enumerate((4.6, 4.4, 4.0)): ring(s, 'y', (15.4 - i * .3, 8.8 + i * 1.4, -68 + i * .5), r, .75, 'rubber', n=10, sides=4)
    s.tube([(19.6, 10.4, -70), (21.4, 11.2, -73), (23.4, 11.2, -76.6), (25, 11.2, -77.4)], .75, 'rubber', sides=5, ends=False)
    return s


def leeks(old: bool = False) -> Part:
    """Somebody eats aboard: leeks, in earth, in a box that fish were sold in."""
    s = Part('leeks')
    foam = 'plastic:#b9b9ae'
    x0, x1, z0, z1, y = -36.4, -26.6, -56, -39, FLOOR
    t = 1.1
    s.box((x0, y, z0), (x1, y + 5.2, z0 + t), foam, skip=('down',)), s.box((x0, y, z1 - t), (x1, y + 5.2, z1), foam, skip=('down',))
    s.box((x0, y, z0 + t), (x0 + t, y + 5.2, z1 - t), foam, skip=('down', 'north', 'south')), s.box((x1 - t, y, z0 + t), (x1, y + 5.2, z1 - t), foam, skip=('down', 'north', 'south'), on={'east': lambda p: text(p, '汐見', p.w / 2, 1.4, 7.6, BAND, anchor='middle', worn=.25, strength=.8)})
    s.box((x0 + t, y + .1, z0 + t), (x1 - t, y + 4.0, z1 - t), 'soil', only=('up',), hollow=True)

    def leek(seed):
        def on(p):
            r = np.random.default_rng([7, seed])
            p.fill(tone('#5f7d58'), .5).be('leaf')
            keep = np.zeros_like(p.x)
            for x in np.linspace(2, p.w - 2, 6):
                a, high = r.normal(0, .13), r.uniform(.6, 1.0) * p.h
                mid = x + (p.h - p.y) * a
                m = (np.abs(p.x - mid) < .95 - .4 * (p.h - p.y) / p.h) & (p.h - p.y < high)
                keep = np.maximum(keep, m)
                p.lay('#c3c6ae', m * step(p.y, p.h - 5, p.h - 1)), p.lay('#86a070', m * (p.x < mid) * .5)
            p.cut(1 - keep)
        return on
    for i, (a, b, c, d) in enumerate(((x0 + 2.6, z0 + 1.6, x0 + 2.9, z1 - 1.6), (x1 - 3, z0 + 1.6, x1 - 3.3, z1 - 1.6), (x0 + 1.6, z0 + 5, x1 - 1.6, z0 + 4.4), (x0 + 1.6, z1 - 4.6, x1 - 1.6, z1 - 5.2))):
        s.quad([(a, y + 12.6, b), (a, y + 3.8, b), (c, y + 3.8, d), (c, y + 12.6, d)], 'leaf', on=leek(i), both=True, shade=False, name=f'leeks {i}')
    return s


def belongings(old: bool = False) -> Part:
    """And sleeps in her cabin: a doll against the rain, a blanket, a towel put to dry, a cup."""
    s = Part('belongings')
    # てるてる坊主, hung up at the window so that it does not rain.
    x, z, h = 5.6, 37.6, 33.8
    s.tube([(x, HEAD + 4.4, z + 1.2), (x, h + 1.8, z)], .14, 'cloth:#8a4a3c', sides=3, ends=False)
    cloth = 'cloth:#bdbbad'

    def face(p):                                                        # it looks at the helmsman
        for a in (.575, .675): p.lay('#33373a', step(np.hypot((p.x - p.around * a) / .8, p.y - p.h * .5), 1.05, .8))
        p.lay('#8a4a3c', p.box(p.around * .605, p.h * .78, p.around * .645, p.h * .95, .1))
    s.cyl('y', (x, z), 1.6, h - 1.1, h + .7, cloth, sides=8, detail=3, caps=(False, False), on=face)
    s.cyl('y', (x, z), 1.6, h + .7, h + 1.7, cloth, sides=8, r2=.7, detail=2, caps=(False, True))
    s.cyl('y', (x, z), .9, h - 1.7, h - 1.1, 'cloth:#8a4a3c', sides=8, caps=(False, False))
    s.cyl('y', (x, z), 1.9, h - 6.2, h - 1.7, cloth, sides=8, r2=.8, detail=2, caps=(True, False), on=lambda p: p.lift(-p.every(2.6, 1, 'x') * .08))
    # A blanket folded at the end of the bench.
    band = lambda p: p.lay('#a39a80', p.box(-9, p.h * .3, 999, p.h * .3 + 2, .2) * .8)
    for i, (h0, c) in enumerate(((15.2, '#7a4f45'), (17.0, '#66706a'))): s.box((28.6 + i * .5, h0, -32.8 + i * .4), (34.6 - i * .3, h0 + 1.8, -27.6 - i * .3), f'cloth:{c}', on={'west': band, 'south': band, 'up': lambda p: seam(p, 0, p.h * .5, p.w, p.h * .5, 1, .05)}, skip=('north', 'down'), loose=True)
    # A towel over the heater's rail.
    towel = lambda p: ([p.lay(BAND, p.box(-9, p.h * y, 999, p.h * y + 1, .2) * .8) for y in (.72, .82)], p.lift(-p.every(5, 1.4, 'x', 2) * .035))
    with s.turned(('x', 3, (-32, 21, -3))):
        s.box((-32.9, 21.3, -6.2), (-31.9, 21.7, .6), 'cloth:#b7b5a6', skip=('down',), hollow=True), s.box((-32.1, 15.8, -6.2), (-31.7, 21.4, .6), 'cloth:#b7b5a6', on={'side': towel}, skip=('up',), hollow=True)
    s.cyl('y', (-9.6, 37.4), 1.1, 21.75, 24.4, 'stove_enamel:#c3bfab', sides=8, r2=1.2, detail=2, cap=lambda p: p.lay('#4a3626', p.disc(p.w / 2, p.h / 2, p.w * .38)), on=lambda p: p.lay(BAND, p.box(-9, p.h * .18, 999, p.h * .32, .2)))
    s.tube([(-8.5, 23.9, 37.4), (-7.7, 23.3, 37.4), (-8.5, 22.5, 37.4)], .22, 'stove_enamel:#c3bfab', sides=3, ends=False)
    return s


def net_crate(s: Part, x: float = 0, y: float = 0, z: float = 0) -> None:
    """The fish crate with a net and its floats in it, lashed down; so far from where it stands on her roof."""
    x0, x1, z0, z1 = x - 34, x - 15, z - 22, z - 6
    ribs_ = lambda p: (p.lift(-p.every(5, 1.2, 'x', 2.5) * p.box(2, 3, p.w - 2, p.h - 2, .2) * .13), p.lay('#1d2422', p.box(p.w / 2 - 4, 2.4, p.w / 2 + 4, 4.6, .4)), p.lift(p.box(0, 0, p.w, 1.6, .1) * .06))
    s.box((x0, y + 46.8, z0), (x1, y + 54.4, z1), 'plastic:#5f7681', on={'side': ribs_}, skip=('down', 'up'))
    s.box((x0 + .1, y + 46.9, z0 + .1), (x1 - .1, y + 54.3, z1 - .1), 'cloth:#5b6b52', only=('up',), hollow=True, keep=True, on={'up': lambda p: (p.lift((p.cloud(5, 'net', octaves=3) - .5) * .2), p.lift(-np.maximum(p.every(2.6, .6, 'x'), p.every(2.6, .6, 'y')) * .06))})
    for a, b, r in ((-29, -17, 2.4), (-21, -11, 2.2), (-24.4, -17.6, 1.9)): s.cyl('y', (x + a, z + b), r, y + 53.6, y + 55.4, 'plastic:#a06a42', sides=7, r2=r * .6)
    for a in (x - 29.6, x - 20): s.tube([(a, y + 46.9, z0 - 2.4), (a, y + 54.7, z0 - .3), (a, y + 54.9, z1 + .3), (a, y + 46.9, z1 + 2.4)], .35, 'cloth:#99906f', sides=3, ends=False)


def salvage(old: bool = False) -> Part:
    """What was put on her roof since: a sheet of solar cells that keeps her lamp alight, a crate with a net in it."""
    s = Part('salvage')
    with s.turned(('x', -9, (24, 49, -12)), move=(0, 0, 0)):
        def cells(p):
            p.fill('#26333c', of='glass'), p.lift((p.cloud(20, 'sky', octaves=2) - .5) * .05)
            p.lay('#5f717a', np.maximum(p.every(p.w / 4, .8, 'x'), p.every(p.h / 6, .8, 'y')) * .8), p.lay('#3f525c', p.every(p.w / 4, .5, 'x', p.w / 8) * .5)
            p.lay(tone(ALU), 1 - p.box(1.6, 1.6, p.w - 1.6, p.h - 1.6, .1), .55, of='steel'), p.lay(DUST, step(p.cloud(8, 'dust', octaves=4) * .6 + step(p.y, p.h * .7, p.h) * .3, .55, .7) * .5, .6)
        s.box((13, 49.6, -30), (35, 50.6, 4), 'steel', on={'up': cells})
    for x in (15.4, 31.6):
        for z, h in ((-27, 47.2), (1, 51.4)): s.box((x, 46.6, z), (x + 1.4, h, z + 1.4), 'timber:#7a7060', skip=('down',))
    s.tube([(13, 49.4, -18), (8, 47.3, -17), (1.6, 47.9, -15.4), (.6, 50.6, -14.8)], .35, 'rubber', sides=3, ends=False)
    net_crate(s)
    return s


def crate(old: bool = False) -> Part:
    """The same crate afloat: what comes up when she goes down. Its middle at nothing, its bottom too."""
    s = Part('crate')
    net_crate(s, 24.5, -46.8, 14)
    return s


def buoy(old: bool = False) -> Part:
    """The life ring, on the after rail to starboard."""
    s = Part('lifebuoy')

    x, y, z = -34.4, 21.4, -68
    r = 5.0
    ring(s, 'x', (x, y, z), r, 1.5, 'plastic:#b0643c', n=12, sides=5)
    for i, pa in enumerate(s.patches):
        if i // 5 % 3 == 1: pa.mat = 'plastic:#b9b8aa'
    s.tube([(x + 1, y + r + 1.4, z), (-37.6, RAIL + .9, z), (-39.6, RAIL + .4, z), (x - 1, y + r - 1.2, z)], .35, 'cloth:#99906f', sides=3, ends=False)
    return s


def hole(old: bool = True) -> Part:
    """What one sees through the hole in her port side: her frames, black water, the mat hanging out in strands."""
    s = Part('hole', True)
    dark = lambda p: (p.fill(tone('#3a3a32'), .3).be('damp'), p.lift((p.cloud(7, 'd', octaves=3) - .5) * .07), p.lay('#6b6450', step(p.y, p.h * .7, p.h * .78) * .5))
    a, b, y0, y1, x0 = 39, 66, .6, 7.8, 22.0
    out = lambda z, by: float(along(STRAKE, z, 1)) - by
    s.face([(x0, y0, a), (x0, y1, a), (x0, y1, b), (x0, y0, b)], dark, (1, 0, 0))
    s.face([(x0, y1, a), (out(a, 1.4), y1, a), (out(b, 1.4), y1, b), (x0, y1, b)], dark, (0, -1, 0)), s.face([(x0, y0, a), (out(a, 5), y0, a), (out(b, 7), y0, b), (x0, y0, b)], dark, UP)
    for z, o in ((a, 1), (b, -1)): s.face([(x0, y0, z), (x0, y1, z), (out(z, 1.4), y1, z), (out(z, 5 if o > 0 else 7), y0, z)], dark, (0, 0, o))
    core = lambda p: (p.fill(tone('#6f6250'), .42).be('wood'), p.lift((p.cloud(3, 'grain', octaves=3, stretch=.15) - .5) * .16), p.lift(-step(np.abs(p.y - p.h * .5), .8, .4) * .2))
    for z0, z1 in ((a, 44), (44, 62), (62, b)):
        s.four([(skin_at(z0, 16) - 1.2, 16, z0), (skin_at(z0, y1) - 1.2, y1, z0), (skin_at(z1, y1) - 1.2, y1, z1), (skin_at(z1, 16) - 1.2, 16, z1)], core, (1, 0, .3))
    for q in (STRAKE[4], tuple(np.array(STRAKE[5]) + (np.array(STRAKE[4]) - STRAKE[5]) * .109)):      # where the strake is torn off
        o = 1 if q[0] < 50 else -1
        s.four([(q[1] - .6, q[2] + 1.3, q[0]), (q[1] - 1.4, q[2] - 1.3, q[0]), (q[1] + 1.7, q[2] - 1.1, q[0]), (q[1] + 1.7, q[2] + 1.1, q[0])], rubber, (0, 0, o), 'rubber')
    for z in (46.5, 53.5, 60): s.tube([(skin_at(z, y) - 2.4, y, z) for y in (y0, y1)], 1.0, 'timber:#6f6250', sides=4, ends=False)
    s.tube([(33.6, 5.2, 41), (30.4, 2.6, 57)], .8, 'timber:#6f6250', sides=4)      # a stringer that broke
    strands = lambda p: (p.fill(tone(RESIN), .5).be('cloth'), p.cut(step(p.y / p.h + (p.cloud(1.6, 's', octaves=2, stretch=8) - .5) * 1.5, .5, .56)))
    for k in (3, 5, 7):
        (za, ya), (zb, yb) = HOLE[k], HOLE[k + 1]
        xa, xb = skin_at(za, ya) + .1, skin_at(zb, yb) + .1
        s.four([(xb, yb + .2, zb), (xb + .5, yb - 3.4, zb), (xa + .5, ya - 3.4, za), (xa, ya + .2, za)], strands, (1, 0, .3), 'cloth:#a49c80', shade=False)
    return s


def well(old: bool = True) -> Part:
    """Under the hatch: the engine. To be seen while the lid is up."""
    s = Part('engine')
    x0, z0, x1, z1 = HATCH
    dark = lambda p: (p.fill(tone('#4a4c45'), .4).be('damp'), p.lift((p.cloud(7, 'd', octaves=3) - .5) * .08), p.lay('#2a2620', step(p.y, p.h * .55, p.h) * .6))
    y = -3.0
    for x, w in ((x0, 1), (x1, -1)): s.face([(x, y, z0), (x, FLOOR, z0), (x, FLOOR, z1), (x, y, z1)], dark, (w, 0, 0))
    for z, w in ((z0, 1), (z1, -1)): s.face([(x0, y, z), (x0, FLOOR, z), (x1, FLOOR, z), (x1, y, z)], dark, (0, 0, w))
    s.face([(x0, y, z0), (x0, y, z1), (x1, y, z1), (x1, y, z0)], lambda p: (p.fill('#1c211f', of='oil'), p.lay('#39423e', step(p.cloud(9, 'sheen', octaves=3), .6, .7) * .5)), UP)
    green = 'shipcoat:#56665e'
    s.box((-4.2, y, -58), (4.2, 3.6, -44), green, skip=('down',), on={'side': lambda p: (seam(p, 0, 4, p.w, 4), bolts(p, 2.4, 6, .7))})
    s.box((-2.6, 3.6, -57.4), (2.6, 5.8, -45.4), green, skip=('down',), on={'up': lambda p: ([seam(p, 0, p.h * k / 3, p.w, p.h * k / 3) for k in (1, 2)], [bolt(p, p.w / 2, p.h * (k + .5) / 3, 1.3, ALU) for k in range(3)])})
    s.cyl('z', (0, 1.0), 3.0, -44, -43, 'rust', sides=8)
    s.tube([(3.6, 4.6, -56), (5.8, 4.6, -54), (5.8, 4.6, -47), (6.4, 1, -45)], .9, 'rust', sides=5), s.tube([(-3, 5, -46), (-5.8, 4.2, -47.5), (-6.4, .4, -50)], .5, 'rubber', sides=4)
    s.cyl('y', (-6.4, -55.6), 1.5, -1, 5.6, 'shipcoat:#a08f6c', sides=7)
    return s


def growth(old: bool = True) -> Part:
    """What settled on her in the years at the pier."""
    s = Part('growth', True)
    for x, z, h, w, t in ((-35, 48, 7, 8, 20), (33, 60, 6, 7, 70), (-24, 84, 5, 6, 40), (20, 84, 6, 7, 10), (-35, -88, 8, 8, 30), (34, -44, 7, 8, 80), (-36, -46, 6, 7, 0), (12, -92, 5, 6, 60)): s.tuft(x, z, h, w, t, dry=.45, y=FLOOR)
    return s


# --- Writing -------------------------------------------------------------------------------------------------------------------

# Every part; what it turns about or slides by; as she is sold, and as she is found.
PARTS = {
    'hull': (hull, None), 'house': (house, None), 'cabin': (cabin, None), 'glass': (glass, None),
    'wheel': (wheel, (HELM, 'x 24, then z')), 'radar': (radar, ((0, 65, -8), 'y')), 'screw': (screw, ((0, -8, -89.5), 'z')),
    'door_aft': (door_aft, ((-16.6, 0, 0), 'slides')), 'door_fore': (door_fore, ((30.4, 0, FORE_IN), 'y -90')), 'hatch': (hatch, ((0, 8, -42), 'x')),
    'lamp_off': (lambda o: lamp(False), None), 'lamp_on': (lambda o: lamp(True), None), 'lights_off': (lambda o: lights(False), None), 'lights_on': (lambda o: lights(True), None),
    'heater_off': (lambda o: heater_light(False), None), 'heater_on': (lambda o: heater_light(True), None),
    'pump': (pump, None), 'belongings': (belongings, None), 'leeks': (leeks, None), 'salvage': (salvage, None), 'crate': (crate, None), 'lifebuoy': (buoy, None),
    'engine': (well, None), 'hole': (hole, None), 'growth': (growth, None),
}
WRECKED = ('hull', 'house', 'cabin', 'glass', 'door_aft', 'door_fore', 'hatch')


def write(assets: Path, name: str, s: Part, parent: str | None = None) -> list[Path]:
    from .export import model_json
    s.bake()
    texture, path = assets / 'textures/block/cabin_boat' / f'{name}.png', assets / 'models/block/cabin_boat' / f'{name}.json'
    if parent:
        model = {'parent': BLOCK + parent, 'render_type': 'minecraft:cutout_mipped', 'textures': {'particle': BLOCK + name, 'all': BLOCK + name}}
    else:
        model = s.models(BLOCK + name, free=True)[0, 0, 0]
        model['render_type'] = 'minecraft:cutout_mipped' if s.clear or name in WRECKED else 'minecraft:solid'
    few.save(s.sheet, texture)
    path.write_text(model_json(model), encoding='utf-8')
    return [path, texture, *stuff.write(texture, s.maps)]


def export(root: Path, only=(), say=lambda line: None) -> list[Path]:
    from .export import assets
    a = assets(root, 'ark', 'apoc_ark')
    for d in ('models', 'textures'): (a / d / 'block/cabin_boat').mkdir(parents=True, exist_ok=True)
    out = []
    for name, (make, _) in PARTS.items():
        if only and name not in only: continue
        few.fresh()
        s = make(False)
        out += write(a, name, s)
        say(f'{name}: {len(s.models("x", free=True)[0, 0, 0]["quads"])} quads, {s.sheet.size[0]} x {s.sheet.size[1]}')
        if name in WRECKED:
            few.fresh()
            w = make(True)
            out += write(a, name + '_wreck', w, name)
            if [p.uv for p in w.patches] != [p.uv for p in s.patches]: raise ValueError(f'{name}: found and mended do not lie alike on their sheets')
    few.fresh()
    return out


if __name__ == '__main__':
    import sys
    export(Path(__file__).resolve().parents[3], sys.argv[1:], print)
