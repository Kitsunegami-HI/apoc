"""Signs that say whose house it is: a blade for each trade, a board over the door for public houses and works.

The blades are of one block and nineteen looks: each made as its trade would have had it made, so that one tells them apart from
the far end of a street by what stands out against the sky and by the colour, before a letter can be read. None names the town.
"""
from __future__ import annotations

import math

import numpy as np

from ..marks import bolt, bolts, seam
from ..marks import runs as weep
from ..materials import DUST, GRIME, tone
from ..surface import Tone, step
from . import makes
from .power import sheet
from .signs import K, _painted, area, arms, bleach, board, brush, case, dregs, flake, gone, grow, lamp, lampbox, letters, line, mossy, part, ring, rounded, split, worn
from .signs import Sign as Plain

CREAM, RED = '#cdc8b6', '#94453a'


class Sign(Plain):
    def _cells(self, size, free=False):
        """A sheet of many corners is written in several pieces: if one of them reaches out of its block and so takes no corner
        shade, none does, or the others would stand out dark."""
        out = super()._cells(size, free)
        for _, quads in () if free else out.values():                   # in a slot it is all one
            planes: dict = {}
            for q in quads:
                a, b, c = (np.array(at[:3], float) for at in q['points'][:3])
                n = np.cross(b - a, c - a)
                if np.linalg.norm(n) > 1e-6:
                    n = n / np.linalg.norm(n)
                    planes.setdefault((*(n.round(2) + 0.0), round(float(n @ a), 2)), []).append(q)
            for same in planes.values():
                if any('ambientocclusion' in q for q in same):
                    for q in same: q['ambientocclusion'] = False
        return out


def say(p, words: str, colour: str, x: float, y: float, size: float, key, face: str = 'k', lost: float = .05, t: float = .6, hand: float = 0, **kw) -> None:
    """Letters in a colour, some of it gone; {@code hand}: how unsteady the brush was that wrote them."""
    m = letters(p, words, x, y, size, face, stand=True, **kw)
    if hand: m = brush(p, m, key, hand)
    p.lay(tone(colour), worn(p, m, lost, key), t)


def put(p, mask, colour: str, key, lost: float = .04, t: float = .55) -> None:
    """A shape in a colour, as worn as the letters."""
    p.lay(tone(colour), worn(p, np.clip(mask, 0, 1), lost, key), t)


def years(p, side: str, sun: float = .36, rain=(), long=(30, 80), colour: str = '#4e4b42', strength: float = .4) -> None:
    """The sun has had the outer edge, the rain has run down at these columns."""
    bleach(p, sun, 'left' if side == 'west' else 'right')
    if rain: weep(p, rain, 0, long, (2, 6), colour, strength)


def outwards(p, side: str):
    """For x measured from the edge that looks at the street: where that is on this side."""
    return (lambda x: x) if side == 'west' else (lambda x: p.w - x)


def edge(s: Sign, colour: str, y0: float, y1: float, z: float, on=None, x0: float = 6.2, x1: float = 9.8) -> None:
    """The narrow front of a blade, for who comes across the street."""
    def fn(p):
        if on: on(p)
        bleach(p, .32); weep(p, (3, p.w - 4), 0, (24, 70), (2, 4), strength=.35); flake(p, 3, .14, 'edge', sides=(.5, 1, .5, 1.4))
    s.box((x0, y0, z - .2), (x1, y1, z + .1), f'tin:{colour}', skip=('south',), on={'north': fn}, detail=2)


# --- Blades -------------------------------------------------------------------------------------------------------


def _ramen() -> Sign:
    """Yellow and red, the key pattern of a bowl's rim round it, and on its top the bowl itself cut out of tin, steam of bent rod."""
    s, red = Sign('blade_ramen'), '#8f4338'

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            put(p, p.box(0, h - 21, w, h), red, 'foot', .02, .48)
            for y in (0, h - 22.4): put(p, p.box(0, y, w, y + 1.6), red, ('line', y), .05, .45)
            u, y = p.x % 10.5, 3.4                                      # the key pattern, a turn to each ten texels
            v = p.y - y
            put(p, np.maximum.reduce([(u < 8.6) * (v > 0) * (v < 1.5), (u > 7.1) * (u < 8.6) * (v > 0) * (v < 8), (u > 1.4) * (u < 8.6) * (v > 6.5) * (v < 8), (u > 1.4) * (u < 2.9) * (v > 2.9) * (v < 8), (u > 1.4) * (u < 5.6) * (v > 2.9) * (v < 4.4)]).astype(float), red, 'key', .05, .45)
            say(p, '中華そば', red, c, 12.6, 23, side, down=True, gap=-.5, squeeze=1.36, fat=.2, t=.46)
            say(p, '浜や', '#cbb98c', c, h - 18.6, 15.4, side + 'b', 'm', fit=w - 10, fat=.2)
            years(p, side, .34, (6, c + 5, w - 5)); dregs(p, 8, .5)
            f = outwards(p, side)
            if side == 'east': split(p, f(9), 58, (20, 80, 160, 235, 300), 40, side)
        return on
    case(s, '#b39a5c', face, y1=36.6, frame_='browned')
    edge(s, red, 5.4, 34.6, 1.2, lambda p: say(p, 'ラーメン', '#cbb98c', p.w / 2, 7, 13, 'edge', down=True, gap=12))
    bowl = lambda p: (put(p, p.box(-1, 5, p.w + 1, 7.4), CREAM, 'rim'), put(p, sum(p.disc(x, 13, 1.6, .3) for x in np.arange(7, p.w, 7.6)), CREAM, 'dots'), flake(p, 4, .3, 'bowl', sides=(1, .5, 1, .8)), bleach(p, .3))
    s.plate([(1.4, 43.4), (2.6, 39.8), (5.2, 37.6), (9.2, 37.6), (11.8, 39.8), (13, 43.4)], 6.4, 9.6, f'tin:{red}', 'browned', front=bowl, back=bowl, behind=f'tin:{red}', axis='x')
    s.box((7, 36.6, 5.6), (9, 37.8, 8.8), 'browned', skip=('up', 'down'))
    s.box((6.9, 43.4, 2.4), (9.1, 44, 12), 'tin:#b39a5c', skip=('down',), on={'side': lambda p: p.lift(-p.every(3.4, .9, 'x') * .14)})
    for z, a in ((4.2, .7), (7.2, -.7), (10.2, .7)): s.tube([(8, 43.9 + i * .52, z + a * math.sin(i * .95)) for i in range(8)], .28, 'plastic:#b5b09c', sides=4)
    arms(s, (12, 33), 12.9, stay=36, reach=11)
    return s


def _cafe() -> Sign:
    """Dark brown with a round head, a cup in it; a gull over the name."""
    s, brown, cream = Sign('blade_cafe'), '#694d3c', '#cbb98e'
    z0, z1, y0, y1, zc = 1.4, 13, 3, 46, 7.2
    r = (z1 - z0) / 2
    outline = [(zc + r * math.cos(math.radians(a)), y1 - r + r * math.sin(math.radians(a))) for a in np.linspace(0, 180, 9)] + [(z0, y0), (z1, y0)]

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            put(p, p.disc(c, c, c - 5, .4) - p.disc(c, c, c - 6.6, .4), cream, 'ring', .06, .45)
            x, y = c - 1.5, c + 1
            cup = area(p, ((x - 10, y - 2), (x + 9, y - 2), (x + 7, y + 6), (x + 3, y + 9), (x - 4, y + 9), (x - 8, y + 6))) + np.clip(p.disc(x + 10, y + 2, 4.4) - p.disc(x + 10, y + 2, 2.4), 0, 1) * (p.x > x + 8) + p.box(x - 12, y + 10.4, x + 11, y + 12.4, .5)
            put(p, cup + sum(line(p, [(x + q + 1.3 * math.sin(t * 1.4), y - 4 - t * 1.6) for t in np.arange(0, 5, .5)], 1.3) for q in (-5, 0, 5)), cream, 'cup', .04, .6)
            say(p, '珈琲', cream, c, 50, 37, side, 'm', down=True, gap=3, fat=.3, lost=.06)
            gull = line(p, [(c + x, h - 30 - 5 * abs(math.sin(x * .24)) ** .8 * (1.1 - abs(x) * .03)) for x in np.arange(-13, 13.1, 1)], 1.8)
            put(p, gull, cream, 'gull', .03, .55)
            say(p, 'かもめ', cream, c, h - 23, 13.4, side + 'b', 'm', fit=w - 8, fat=.15)
            years(p, side, .24, (10, w - 9, c), colour='#33291f'); dregs(p, 9, .5)
            f = outwards(p, side)
            if side == 'west': gone(p, [(f(x), y_) for x, y_ in ((-2, 122), (6, 119), (9, 127), (5, 134), (8, 141), (-2, 145))])
            else: split(p, f(3), 128, (200, 235, 160), 34, side)
        return on
    s.plate(outline, 5.6, 10.4, f'acrylic:{brown}', 'browned', front=face('west'), back=face('east'), behind=f'acrylic:{brown}', axis='x', solid=False)
    s.box((7.4, y0 + .05, z0 + .05), (8.6, y1 - r, z1 - .05), 'inside', only=('west', 'east')); s.box((5.6, y0 + .1, z0), (7.4, y1 - r, z0 + .03), 'inside', only=('south',))
    lamp(s, (6.6, 6, 3.4), (6.6, 24, 3.4), 'y', .5, .7)
    edge(s, brown, 5, y1 - r - .4, z0, lambda p: say(p, '珈琲', cream, p.w / 2, 26, 13, 'edge', 'm', down=True, gap=22), 6.3, 9.7)
    arms(s, (11, 36), z1 - .2)
    return s


def _liquor() -> Sign:
    """Painted tin, indigo, the house's mark over two brushed letters; under it the ball of cedar twigs that says the new sake is in, brown for good."""
    s, blue = Sign('blade_liquor'), '#41506a'
    z0, z1, y0, y1, n = 1.2, 13.4, 11.4, 46.4, 1.6
    outline = [(z0 + n, y0), (z1 - n, y0), (z1, y0 + n), (z1, y1 - n), (z1 - n, y1), (z0 + n, y1), (z0, y1 - n), (z0, y0 + n)]

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            put(p, p.box(2.6, 2.6, w - 2.6, h - 2.6) - p.box(4, 4, w - 4, h - 4), CREAM, 'line', .16, .45)
            y = 22                                                      # a measure in a ring
            ring_ = p.disc(c, y, 14.6, .4) - p.disc(c, y, 12.4, .4)
            put(p, ring_ + letters(p, '升', c, y - 9.6, 19, 'm', fat=.2), CREAM, 'mark', .05, .55)
            say(p, '地酒', CREAM, c, 40, 35, side, 'm', down=True, gap=1.5, fat=.4, hand=.6, lost=.03)
            put(p, p.box(5, h - 24, w - 5, h - 5.6), CREAM, 'foot', .06, .5)
            say(p, '升屋', blue, c, h - 22.6, 15.4, side + 'b', 'm', fit=w - 16, t=.35)
            at = [(c, 5.4), (6, h * .5), (w - 6, h * .5), (c, h - 3.4)]
            years(p, side, .3, (9, c + 8, w - 12), strength=.3)
            flake(p, 10, .3, side, [(x, y_, 6) for x, y_ in at], sides=(1.1, .5, .4, 1) if side == 'west' else (.4, .5, 1.1, 1))
            for x, y_ in at: bolt(p, x, y_, 1.4, '#77736a')
            weep(p, [a[0] for a in at], 6, (16, 50), (2, 5), strength=.5)
        return on
    s.plate(outline, 7.0, 9.0, f'tin:{blue}', 'browned', front=face('west'), back=face('east'), behind=f'tin:{blue}', axis='x')
    # the ball: rings of cut twigs, as high as it is wide
    twigs = lambda p: (p.lay(Tone('#3a3027', '#5a4c3d', '#7a6a55', '#938267', of='straw'), 1, np.clip(p.cloud(1.5, 'twig', p.h, octaves=2, stretch=2.4) * .9 + .04, 0, 1)), p.lift((p.cloud(6, 'tufts', octaves=2) - .5) * .12))
    zc, yc, r = 7.3, 5.6, 4.4
    cut = np.radians((-90, -58, -26, 8, 40, 72, 90))
    for a, b in zip(cut, cut[1:]):
        s.cyl('y', (8, zc), max(.4, r * math.cos(a)), yc + r * math.sin(a), yc + r * math.sin(b), 'cloth:#6b5b48', sides=9, r2=max(.4, r * math.cos(b)), on=twigs, caps=(a < -1.5, b > 1.5), detail=2)
    s.tube([(8, yc + r - .2, zc), (8, y0 + .2, zc)], .22, 'cloth:#8b8068', sides=3, ends=False)
    for z in (2.6, 11.8): s.box((7.2, y1 - 1, z), (8.8, y1 + .4, z + .8), 'browned')        # the ends of its angle irons
    arms(s, (17, 41), 12.4, stay=45.6, reach=5)
    return s


def _electric() -> Sign:
    """Orange, a yellow bolt out of a blue sky over it; the foot of its plastic is gone on one side, the tube to be seen."""
    s, orange, blue, gold = Sign('blade_electric'), '#a2653f', '#46627a', '#c9ab58'

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            put(p, p.box(0, 0, w, 50), blue, 'sky', .02, .5)
            bolt_ = area(p, ((c + 7, 2), (c - 13, 27), (c - 2, 27), (c - 9, 49), (c + 14, 20), (c + 3, 20), (c + 13, 2)))
            p.lay('#2c3b48', np.clip(p.shift(bolt_, 1.6, 1.6) - bolt_, 0, 1) * .7); put(p, bolt_, gold, 'bolt', .03, .6)
            m = letters(p, '電器', c, 54, 37, 'k', down=True, gap=1, fat=.25)
            p.lay('#5a3626', p.shift(m, 1.4, 1.4) * .75)
            put(p, m, '#d3ccb4', side, .04, .62)
            put(p, p.box(0, h - 32, w, h), '#c4bca2', 'foot', .02, .55)
            say(p, 'ヒカリ', orange, c, h - 26, 17, side + 'b', fit=w - 7, t=.42, lost=.03)
            years(p, side, .36, (5, c - 4, w - 7)); dregs(p, 9, .6)
            f = outwards(p, side)
            if side == 'west': split(p, f(13), h - 40, (285, 340, 30, 60), 34, side); gone(p, [(f(x), y) for x, y in ((-2, h - 42), (9, h - 37), (7, h - 28), (16, h - 21), (12, h - 12), (19, h + 2), (-2, h + 2))])
        return on
    case(s, orange, face)
    edge(s, blue, 5, 44.2, 1.2, lambda p: (say(p, 'ヒカリ', '#d3ccb4', p.w / 2, 60, 13, 'edge', down=True, gap=5), put(p, area(p, ((9, 8), (3, 26), (7, 26), (5, 44), (12, 22), (8, 22), (12, 8))), gold, 'edge bolt', .03, .6)))
    arms(s, (12, 38), 12.9, stay=43.6, reach=6)
    return s


def _barber() -> Sign:
    """A barber's: white, his red and blue stripes at the head and foot, caps of bright metal."""
    s, navy = Sign('blade_barber'), '#38466a'

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            out = (p.x if side == 'west' else w - p.x)
            v = (p.y + out * .9) % 26
            ends = np.maximum(step(p.y, 34, 33.4), step(h - p.y, 34, 33.4))
            put(p, ends * step(np.abs(v - 5), 4.8, 4.4), RED, 'red', .04, .5); put(p, ends * step(np.abs(v - 18), 4.8, 4.4), '#465a70', 'blue', .04, .5)
            for y in (34.6, h - 34.6): put(p, p.box(0, y - .9, w, y + .9), navy, ('line', y), .05, .4)
            say(p, '理容', navy, c, 38.6, 37, side, 'm', down=True, gap=-1, fat=.35, t=.42)
            say(p, 'ハマナス', RED, c, h - 50, 12.6, side + 'b', 'g', fit=w - 6, t=.45, lost=.03)
            years(p, side, .28, (7, c - 6, w - 5), colour='#5e5e50', strength=.45); dregs(p, 12, .55)
            f = outwards(p, side)
            if side == 'east': split(p, f(20), 24, (15, 75, 140, 215, 290), 30, side); gone(p, [(f(x), y) for x, y in ((16, 20), (22, 17), (26, 23), (21, 29), (15, 26))])
        return on
    case(s, '#c9c3ad', face, frame_='trim')
    for y in (2.2, 46): s.box((5.1, y, .8), (10.9, y + 1, 13.6), 'trim', on={'up': lambda p: p.lay(DUST, .45, .5)})
    edge(s, '#c9c3ad', 4.6, 44.8, 1.2, lambda p: [put(p, step(np.abs((p.y + p.x * .9) % 26 - at), 4.8, 4.4), colour, colour, .04, .5) for at, colour in ((5, RED), (18, '#465a70'))])
    arms(s, (12, 38), 12.9)
    return s


def _gable(s: Sign, y: float, z0: float, z1: float, half: float, mat: str = 'tin:#5d6a66', rise: float = 24, moss: float = .2) -> None:
    """A small roof across a plank, its ridge along the plank's own line, two sheets of tin over a board."""
    for sx in (-1, 1):
        with s.turned(('z', sx * -rise, (8, y, 8))):
            a, b = (8, 8 + half) if sx > 0 else (8 - half, 8)
            s.box((a, y - .5, z0 - .06 * sx), (b, y, z1 + .06 * sx), mat, on={'up': lambda p: (flake(p, 4, .4, 'roof'), mossy(p, moss, 'foot'))})
    s.box((7.3, y - .3, z0 - .3), (8.7, y + .6, z1 + .2), mat)


def _greengrocer() -> Sign:
    """Planks under a little roof, limewashed, with what he sold painted on them by himself."""
    s, wood, green = Sign('blade_greengrocer'), 'plank:#bdb393', '#43694b'
    z0, z1, y0, y1 = 1.8, 13, 3, 43

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            p.lay(tone('#c6bd9b'), .5, .56)
            say(p, '青果', green, c, 7.6, 37, side, 'g', down=True, gap=1, fat=-.1, hand=.12, lost=.06, t=.48)
            x, y = c - 1, 90                                            # a white radish across it, a tomato, a carrot
            leaf_ = lambda x, y, r, *ways: sum(area(p, ((x, y), (x + math.cos(a - .3) * r, y + math.sin(a - .3) * r), (x + math.cos(a) * r * 1.35, y + math.sin(a) * r * 1.35), (x + math.cos(a + .3) * r, y + math.sin(a + .3) * r))) for a in ways)
            _painted(p, leaf_(x + 11, y + 4, 7, -1.5, -.9, -.2), '#4d7348', 'l1')
            _painted(p, area(p, ((x + 13, y + 9), (x + 9, y + 2), (x + 2, y + 5), (x - 9, y + 15), (x - 17, y + 26), (x - 7, y + 22), (x + 6, y + 15))), '#d3d0bd', 'radish', .66)
            _painted(p, leaf_(x + 10, y + 19, 4.4, -2, -1.3, -.6), '#4d7348', 'l2')
            _painted(p, area(p, ((x + 6, y + 19), (x + 13, y + 20), (x + 12, y + 28), (x + 5, y + 38), (x + 5, y + 28))), '#b5693a', 'carrot', .55)
            _painted(p, p.disc(x - 7, y + 33, 7.6, .4), '#a34236', 'tomato', .5)
            _painted(p, leaf_(x - 7, y + 27, 3.4, -2.6, -1.6, -.6), '#4d7348', 'l3', worn_=.03)
            say(p, '八百清', green, c, h - 21, 14, side + 'b', 'g', fit=w - 6, hand=.1, t=.45)
            for x in (w / 3, w * 2 / 3): seam(p, x, 0, x, h, 1, .18)
            grey = p.patches(.16, 9, 'bare', side, edge=.05) * step(p.cloud(3, 'grain', octaves=2, stretch=5), .25, .5)
            p.lay(Tone('#5c5344', '#7d735f', '#9a8f79'), grey * .5, .55)
            years(p, side, .28, (6, c + 9, w - 6), (30, 90), '#5d5545', .45)
            f = outwards(p, side)                                       # the outer plank has lost its end
            p.cut(area(p, [(f(x), y) for x, y in ((-2, h - 13), (4, h - 16), (7, h - 10), (11, h - 13), (w / 3, h - 9), (w / 3, h + 2), (-2, h + 2))]))
        return on
    s.box((7.1, y0, z0), (8.9, y1, z1), wood, only=('west', 'east'), on={q: face(q) for q in ('west', 'east')}, detail=2, hollow=True, name='planks')
    s.box((7.1, y0 + 4, z0), (8.9, y1, z1), 'plank:#7d735f', only=('north',)); s.box((7.1, y0, z0 + 3.8), (8.9, y1, z1), 'plank:#7d735f', only=('south', 'down'))
    s.box((7.15, y0 + .1, z0 + 3.7), (8.85, y0 + 5, z0 + 3.75), 'plank:#5c5344', only=('north',)); s.box((7.3, y0 + 2.7, z0 + .1), (8.7, y0 + 5, z0 + 3.7), 'plank:#5c5344', skip=('up', 'south'))
    for y in (9, 41.3): s.box((6.6, y, z0 - .4), (9.4, y + 1.4, z1 + .6), 'plank:#6b6152', on={'side': lambda p: bolts(p, 2, r=.6) if p.w > 20 else None})
    _gable(s, 46.2, .4, 14.6, 5)
    s.box((7.4, y1, z0 + 1), (8.6, 46, z1 - 1), 'plank:#6b6152', skip=('up', 'down'))
    arms(s, (13, 34), 12.8)
    return s


def _ironmonger() -> Sign:
    """A saw as long as a man, cut out of plate, with teeth on both its edges; the name goes down its handle."""
    s, steel, red = Sign('blade_ironmonger'), 'tin:#8d918a', '#8f3c30'
    top, foot = 46.4, 16
    lo, hi = lambda y: 2.2 + (top - y) / (top - foot) * 1.6, lambda y: 13.2 - (top - y) / (top - foot) * 1.6      # its two edges, closer together at the foot

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            p.lift((p.cloud(3, 'ground', octaves=2, stretch=.12) - .5) * .05)
            m = letters(p, '金物', c, 10, 38, 'k', down=True, gap=3, fat=.25)
            put(p, grow(m, 1.5), '#c4beaa', side + 'a', .12, .55); put(p, m, red, side, .05, .48)
            years(p, side, .2)
            flake(p, 7, .42, side, [(c, h - 22, 9), (6, 96, 9), (w - 8, 30, 7)], sides=(.8, .8, .8, 1.2))
            for y in (h - 30, h - 16): bolt(p, c, y, 1.8, '#4b4943')
            weep(p, (c - 8, c + 9, 8, w - 9), 86, (14, 34), (2, 5), strength=.45)
        return on
    s.plate([(lo(top), top), (hi(top), top), (hi(foot), foot), (9.4, 12.4), (6, 12.4), (lo(foot), foot)], 7.4, 8.6, steel, 'browned', front=face('west'), back=face('east'), behind=steel, axis='x')

    def teeth(p):                                                       # raked towards the handle, as on a saw that cuts when it is pulled
        d = p.x                                                         # 0 at the points
        v = p.y % 8
        p.cut((d < p.w * np.abs(v - 5.6) / np.where(v < 5.6, 5.6, 2.4)) * 1.0)
        p.lift(step(d, p.w * .5, 0) * .05); flake(p, 2, .3, 'teeth')
    for at, way in ((lo, -1), (hi, 1)):                                 # each a sheet let into the plate's edge
        a, b = ((8, y, at(y) + way * 1.5) for y in (top - .8, foot + .8))
        c, d = ((8, y, at(y) - way * .2) for y in (foot + .8, top - .8))
        s.quad([a, b, c, d], steel, on=teeth, both=True, detail=2, name='teeth')
    wound = lambda p: (p.lift(-p.every(3.2, .9, 'y') * .14), p.lift((p.cloud(5, 'cane', octaves=2) - .5) * .1))
    def grip(p):
        wound(p); put(p, p.box(1, 4, p.w - 1, p.h - 4), '#c4beaa', 'slip', .08, .5)
        say(p, 'かじや', '#33302b', p.w / 2, 5, 10.8, 'grip', down=True, gap=-.6, lost=.02, t=.4); bleach(p, .2)
    s.box((7, 2, 6), (9, 12.6, 9.4), 'plank:#7a6448', on={'west': grip, 'east': grip, 'north': wound, 'south': wound}, detail=2)
    s.box((6.8, 12, 5.8), (9.2, 13, 9.6), 'browned'); s.box((6.8, 1.8, 5.8), (9.2, 2.8, 9.6), 'browned')
    arms(s, (21, 40), 12, 1)
    return s


def _clothes() -> Sign:
    """A dressmaker's: an oval of dusky pink plastic, a dress on it."""
    s, pink, wine = Sign('blade_clothes'), '#b08f88', '#6d3a3c'
    zc, yc, a, b = 7.2, 24.8, 6, 21.6
    outline = [(zc + a * math.cos(t), yc + b * math.sin(t)) for t in np.linspace(0, 2 * math.pi, 24, endpoint=False)]

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            e = np.hypot((p.x - c) / c, (p.y - h / 2) / (h / 2))
            put(p, step(np.abs(e - .9), .018, .008) * 1.0, wine, 'line', .08, .45)
            x, y = c, 25                                                # a dress with a collar, a belt and a flared skirt
            dress = area(p, ((x - 3, y - 8), (x + 3, y - 8), (x + 7.4, y - 5), (x + 6, y), (x + 3.6, y - 1), (x + 3.4, y + 4), (x + 10, y + 19), (x - 10, y + 19), (x - 3.4, y + 4), (x - 3.6, y - 1), (x - 6, y), (x - 7.4, y - 5)))
            put(p, dress, wine, 'dress', .03, .48); p.lay(tone(pink), (p.box(x - 4, y + 3, x + 4, y + 4.6) + area(p, ((x - 2.4, y - 8.4), (x + 2.4, y - 8.4), (x, y - 4)))) * .9, .6)
            say(p, '洋品', wine, c, 49, 36, side, 'm', down=True, gap=1, fat=.4, t=.46)
            say(p, 'スミレ', wine, c, 126, 10.6, side + 'b', 'g', down=True, gap=0, t=.46, lost=.02)
            years(p, side, .4, (c - 9, c + 6), strength=.32); dregs(p, 14, .4)
            f = outwards(p, side)
            if side == 'east': split(p, f(9), 96, (30, 75, 330, 205), 34, side)
        return on
    s.plate(outline, 5.8, 10.2, f'acrylic:{pink}', 'zinc', front=face('west'), back=face('east'), behind=f'acrylic:{pink}', axis='x')
    arms(s, (15, 35), 11.6)
    return s


def _butcher() -> Sign:
    """White and red, a cow of sheet iron standing on it, the name in a ring."""
    s, red = Sign('blade_butcher'), '#904038'

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            say(p, '精肉', red, c, 4, 38, side, down=True, gap=-.5, fat=.35, t=.48)
            y = 98
            put(p, p.disc(c, y, 15.4, .4), red, 'ring', .03, .48); say(p, '福', CREAM, c, y - 11, 22, side + 'b', 'm', fat=.3, lost=.03)
            hem = np.maximum(p.box(0, h - 13, w, h - 6), np.maximum.reduce([p.disc(x, h - 6.4, w / 8 + .1, .3) for x in w * (np.arange(4) + .5) / 4]))      # an awning's edge
            put(p, hem, red, 'hem', .05, .48)
            years(p, side, .24, (5, c + 3, w - 6), colour='#5e5e50', strength=.45); dregs(p, 8, .5)
            weep(p, (3, w - 3), 0, (16, 50), (2, 4), strength=.5)
            f = outwards(p, side)
            if side == 'west': split(p, f(33), 72, (100, 150, 215, 330, 20), 30, side)
        return on
    case(s, '#c9c5b4', face, y1=37)
    edge(s, red, 5, 35.2, 1.2, lambda p: say(p, '精肉', CREAM, p.w / 2, 14, 13, 'edge', down=True, gap=14))

    def cow(p):                                                         # it looks at the street on either side
        k = p.w / 48
        body = area(p, [(x * k, y * k) for x, y in ((11, 7), (24, 8.4), (40, 7), (44, 10), (44.6, 19), (42, 19), (41.4, 24), (41.6, 31), (37.6, 31), (37, 23), (30, 23.6), (20, 23), (18.4, 24), (18, 31), (14, 31), (13.6, 22), (11, 18), (10, 14))],
                    [(x * k, y * k) for x, y in ((12, 7), (9.4, 5.4), (5.6, 5.4), (1.4, 12), (1, 15), (3.4, 16.4), (8, 14.4), (12, 16))], [(x * k, y * k) for x, y in ((9, 6), (7.4, 1.4), (6, 1), (6.6, 6))], [(x * k, y * k) for x, y in ((43, 8), (46.4, 13), (46.8, 21), (45.4, 21), (45, 14), (42, 11))])
        p.lay(tone('#c9c5b4'), np.clip(p.disc(23 * k, 12 * k, 4.6 * k, .3) + p.disc(27 * k, 15 * k, 4 * k, .3) + p.disc(38 * k, 11 * k, 3.6 * k, .3), 0, 1) * .95, .55)
        flake(p, 4, .2, 'cow', [(16 * k, 28 * k, 5), (39.6 * k, 28 * k, 5)]); bleach(p, .2)
        p.cut(1 - body)
    s.quad([(8, 45.6, 1.2), (8, 37, 1.2), (8, 37, 13.2), (8, 45.6, 13.2)], 'tin:#4b3a35', on=cow, both=True, detail=3, name='cow')
    for z in (4.6, 10.7): s.box((7.4, 37, z), (8.6, 37.7, z + 1), 'browned', skip=('down',))
    arms(s, (12, 32), 12.9)
    return s


def _tobacco() -> Sign:
    """Three round red plates on a pipe, a letter each, and under them the white one for stamps and salt, which hangs by one screw."""
    s, red = Sign('blade_tobacco'), '#98463a'
    zc, r = 6.8, 5.7

    def disc(ch, side, n):
        def on(p):
            c = p.w / 2
            put(p, p.disc(c, c, c - 1.6, .4) - p.disc(c, c, c - 3.4, .4), CREAM, 'ring', .08, .5)
            say(p, ch, CREAM, c, c - 15.5, 31, (side, n), fat=.5, soft=.6, lost=.05, t=.62)
            bleach(p, (.24, .34, .42)[n], 'left' if side == 'west' else 'right'); flake(p, 6, .26 + .04 * n, (side, n), [(c, 4, 6), (c, p.h - 4, 8)], sides='round')
            for y in (4.4, p.h - 4.4): bolt(p, c, y, 1.3, '#77736a')
            weep(p, (c,), 5, (12, 30), (2, 4), strength=.55)
        return on
    s.box((7.5, 3.4, zc - .5), (8.5, 46.6, zc + .5), 'browned')
    for n, ch in enumerate('たばこ'):
        y = 40.7 - n * 11.8

        s.plate(ring(zc, y, r, 16), 7.0, 9.0, f'tin:{red}', 'browned', front=disc(ch, 'west', n), back=disc(ch, 'east', n), behind=f'tin:{red}', axis='x')

    def small(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            put(p, p.box(1.6, 1.6, w - 1.6, h - 1.6) - p.box(2.8, 2.8, w - 2.8, h - 2.8), RED, 'line', .1, .45)
            say(p, '切手', '#38466a', c, 4.4, 13, side, 'k', fit=w - 10, t=.42, lost=.03); say(p, '塩', RED, c, 17, 13, side + 'b', 'k', t=.45, lost=.03)
            bleach(p, .2); flake(p, 6, .34, side, [(c, 2, 6)], sides=(.6, 1, .6, 1.4)); weep(p, (c - 6, c + 7), 1, (10, 24), (2, 4), strength=.45)
        return on
    with s.turned(('x', 7, (8, 10.6, zc + 3.4))):
        s.box((7.1, 3.0, 1.8), (8.9, 10.8, 11.8), {'west': 'tin:#c9c5b4', 'east': 'tin:#c9c5b4', 'all': 'browned'}, on={q: small(q) for q in ('west', 'east')}, detail=2)
    arms(s, (20, 40.7), zc + .4)
    return s


BALLS = (('駄', '#98463a'), ('菓', '#b3924c'), ('子', '#5a7d72'))


def _sweets() -> Sign:
    """Grey planks with a peg of a roof, three letters on three balls as big as the ones in the jar."""
    s = Sign('blade_sweets')
    z0, z1, y0, y1 = 2, 12.8, 3.4, 43

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            for i, (ch, colour) in enumerate(BALLS):
                y = 24 + i * 38.6
                ball = p.disc(c, y, 18.8, .4)
                put(p, ball, colour, side + ch, .04, .5)
                p.lift(np.clip(ball - p.shift(ball, 3, 3), 0, 1) * .05 - np.clip(ball - p.shift(ball, -3, -3), 0, 1) * .06)
                say(p, ch, '#d3ccb4', c, y - 13.6, 27, side + ch, 'k', soft=.6, fat=.1, lost=.03, t=.63)
            say(p, 'たまや', '#3f362d', c, h - 26, 15, side + 'b', 'm', fit=w - 8, hand=.3, fat=.25, t=.35, lost=.03)
            for x in (w / 2,): seam(p, x, 0, x, h, 1, .16)
            years(p, side, .2, (4, c - 2, w - 6), (30, 90), '#5d5545', .5)
            p.lay(DUST, step(p.y, h - 8, h) * .3, .4)
        return on
    s.box((7, y0, z0), (9, y1, z1), 'plank:#857c6a', on={q: face(q) for q in ('west', 'east')}, detail=2)
    s.box((6.4, y1 - .2, z0 - 1.4), (9.6, y1 + .9, z1 + 1.4), 'plank:#5f5548')
    with s.turned(('z', 7, (8, y1 + 1, 8))): s.box((4.6, y1 + .9, z0 - 2), (11.4, y1 + 1.5, z1 + 2), 'plank:#6e6454', on={'up': lambda p: (mossy(p, .5, 'left'), [seam(p, 0, y, p.w, y, .8, .14) for y in (8, 17, 25)])})

    arms(s, (12, 36), 12.6)
    return s


def _school() -> Sign:
    """A cram school's: a blackboard on end in its frame, the abacus it taught with along the foot."""
    s, green, wood = Sign('blade_school'), '#40594d', 'plank:#83775f'
    z0, z1, y0, y1 = 1.4, 13.2, 3.2, 46

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            p.lift((p.cloud(20, 'wiped', octaves=3) - .5) * .06)
            say(p, '学習塾', '#d3ccb4', c, 4, 35.5, side, 'k', down=True, gap=.6, soft=.7, lost=.05, t=.62)
            put(p, p.box(4, 115, w - 4, 116.4), '#c9ab58', 'line', .1, .5)
            say(p, 'そろばん', '#c9ab58', c, 118.6, 11.4, side + 'b', 'k', fit=w - 5, lost=.02, t=.55)
            years(p, side, .26, (6, c, w - 8), colour='#33403a', strength=.35)
            p.lay('#9aa096', p.runs('chalk', count=7, top=[36, 72, 108], length=(10, 26), width=(2, 5)) * .2)
        return on
    rim = 1.3
    for lo, hi, skip in (((6.6, y1 - rim, z0), (9.4, y1, z1), ()), ((6.6, y0, z0), (9.4, y0 + rim, z1), ()), ((6.6, y0 + rim, z0), (9.4, y1 - rim, z0 + rim), ('up', 'down')), ((6.6, y0 + rim, z1 - rim), (9.4, y1 - rim, z1), ('up', 'down'))): s.box(lo, hi, wood, skip=skip)
    s.box((7.4, y0 + 8.4, z0 + rim), (8.6, y1 - rim, z1 - rim), f'tin:{green}', only=('west', 'east', 'down'), on={q: face(q) for q in ('west', 'east')}, detail=2, name='slate')
    s.box((7, y0 + 7.4, z0 + rim), (9, y0 + 8.4, z1 - rim), wood, skip=('north', 'south')); s.box((7.3, y0 + 5.2, z0 + rim), (8.7, y0 + 5.7, z1 - rim), wood, skip=('north', 'south'))
    for i in range(4):                                                  # its rods: a bead over the bar, some under it, a gap where the last sum was left
        z = z0 + rim + 1.2 + i * 2.26
        s.tube([(8, y0 + rim, z), (8, y0 + 7.4, z)], .17, 'browned', sides=3, ends=False)
        for y in (y0 + 5.9, *(y0 + rim + j * 1.12 + (.5 if j >= (2, 1, 0, 2)[i] else 0) for j in range(3))):
            s.plate([(z - 1, y + .5), (z - .4, y), (z + .4, y), (z + 1, y + .5), (z + .4, y + 1), (z - .4, y + 1)], 7.2, 8.8, 'plastic:#9a6a45', 'plastic:#7a4f35', behind='plastic:#9a6a45', axis='x', detail=1)
    arms(s, (16, 38), z1 - .2)
    return s


def _office() -> Sign:
    """An office upstairs: grey plastic, plain letters, a thin line. Nothing has happened to it but thirty summers."""
    s, ink = Sign('blade_office'), '#3f454a'

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            put(p, p.box(7, 13, 9, 106), '#46627a', 'line', .04, .5)
            say(p, '会計', ink, c + 5, 14, 31, side, 'g', down=True, gap=20, lost=.03, t=.45)
            say(p, '事務所', ink, c, h - 40, 13, side + 'b', 'g', fit=w - 6, lost=.02, t=.42)
            years(p, side, .2, (4, c + 11, w - 4), colour='#5e5e50', strength=.4); dregs(p, 14, .65)
            p.lay('#a98f58', step(p.cloud(30, 'yellow', octaves=2), .45, .8) * .16)
        return on
    case(s, '#a9aaa0', face, y0=5.2, y1=45, frame_='plastic:#9a9b92')
    edge(s, '#a9aaa0', 7, 43.2, 1.2, lambda p: say(p, '会計事務所', ink, p.w / 2, 10, 12, 'edge', 'g', down=True, gap=14, t=.42))
    arms(s, (12, 38), 12.9)
    return s


def _to_let() -> Sign:
    """The box of whoever moved out last, its plastic taken along, and a tin sheet bolted to either side of the bare frame: a room to let."""
    s = Sign('blade_to_let')
    x0, x1, y0, y1, z0, z1, rim = 5.7, 10.3, 3.2, 46, 1.2, 13.2, .8
    for lo, hi, skip in (((x0, y1 - rim, z0), (x1, y1, z1), ()), ((x0, y0, z0), (x1, y0 + rim, z1), ()), ((x0, y0 + rim, z0), (x1, y1 - rim, z0 + rim), ('up', 'down')), ((x0, y0 + rim, z1 - rim), (x1, y1 - rim, z1), ('up', 'down'))):
        s.box(lo, hi, 'zinc', skip=skip, on={'up': lambda p: mossy(p, .2, 'left')})
    s.box((7.3, y0 + rim, 7.4), (8.7, y1 - rim, 9.6), 'zinc', skip=('up', 'down'), on=lambda p: weep(p, (2, 5), 0, (20, 60), (1.4, 3), strength=.5))
    for y in (y0 + 4, 40): s.box((7.5, y, z0 + rim), (8.5, y + .9, z1 - rim), 'zinc', skip=('north', 'south'))
    lamp(s, (8, 8, 4.4), (8, 41, 4.4), 'y', .5, .7)

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            say(p, '貸室', '#33343a', c, 4, 40, side, 'k', down=True, gap=-1, fat=.4, lost=.04, t=.45)
            put(p, p.box(0, h - 21, w, h), RED, 'foot', .06, .5)
            say(p, '空あり', '#d3ccb4', c, h - 18, 14, side + 'b', 'k', fit=w - 7, lost=.03)
            years(p, side, .3, (8, c + 4, w - 9)); flake(p, 6, .3, side, [(4, 4, 6), (w - 4, 4, 6), (4, h - 4, 6), (w - 4, h - 4, 7)], sides=(.7, .7, .7, 1))
            for x in (4, w - 4):
                for y in (4, h - 4): p.lift(-p.disc(x, y, 1.2, .3) * .3)
        return on
    with s.turned(('x', -5, (8, 24, 7.2))):
        for q, x in (('west', 5.1), ('east', 10.6)):
            s.box((x, 11.4, .8), (x + .3, 37, 13), {q: 'tin:#c2ae68', 'all': 'browned'}, on={q: face(q)}, detail=2)
        for y in (12.2, 35.8):                                          # rods through both sheets
            for z in (1.7, 11.8): s.box((4.7, y, z), (11.3, y + .4, z + .4), 'browned')
    arms(s, (9, 41), z1 - .1)
    return s


def _bar() -> Sign:
    """A bar's: night blue, the moon in a round box, a boat under it and one word."""
    s, night, moon = Sign('blade_bar'), '#343c4c', '#d0b86c'
    zc, yc, r = 6.9, 40, 6.2

    def disc(side):
        def on(p):
            c = p.w / 2
            f = 1 if side == 'west' else -1
            put(p, p.disc(c, c, c - 6, .4) - p.disc(c + 7 * f, c - 5, c - 9.4, .4), moon, 'moon', .04, .6)
            put(p, sum(p.disc(c + x * f, c + y, q, .3) for x, y, q in ((8, -8, 1.3), (13, 2, 1), (4, 2, .9))), '#cdc8b6', 'stars', 0, .6)
            bleach(p, .2, 'left' if side == 'west' else 'right'); dregs(p, 10, .4)
            if side == 'east': split(p, c + 11, c + 9, (20, 100, 160, 250), 26, side)
        return on
    s.plate(ring(zc, yc, r, 18), 5.8, 10.2, f'acrylic:{night}', 'oldbrass', front=disc('west'), back=disc('east'), behind=f'acrylic:{night}', axis='x')

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            say(p, 'バー', moon, c, 4, 33, side, 'k', down=True, gap=1, soft=1, lost=.04)
            y = 88                                                      # a sail over two waves
            f = 1 if side == 'west' else -1
            put(p, area(p, ((c - 11, y), (c + 11, y), (c + 7, y + 5), (c - 7, y + 5)), ((c - f, y - 17), (c - f, y - 2), (c - 10 * f, y - 2)), ((c + f, y - 14), (c + f, y - 2), (c + 7 * f, y - 2))), CREAM, 'boat', .03, .55)
            put(p, line(p, [(c - 14 + i * 2, y + 9 + 1.2 * math.sin(i * 1.2)) for i in range(15)], 1.2), CREAM, 'wave', .03, .45)
            say(p, '夜船', CREAM, c, h - 19, 14, side + 'b', 'm', fit=w - 6, fat=.15, lost=.02)
            bleach(p, .2, 'left' if side == 'west' else 'right'); dregs(p, 9, .45); weep(p, (4, w - 6), 0, (30, 80), (2, 5), '#23262c', .4)
        return on
    outline = [(2.4, 3.4), (11.4, 3.4), (11.4, 34.6), (2.4, 34.6)]
    s.plate(outline, 6.1, 9.9, f'acrylic:{night}', 'oldbrass', front=face('west'), back=face('east'), behind=f'acrylic:{night}', axis='x')
    arms(s, (12, 31), 11.2); s.box((7.4, 39.4, zc + r - .4), (8.6, 40.6, 15.4), 'browned'); s.box((6, 38, 15.4), (10, 42, 16), 'browned', on={'north': lambda p: bolts(p, 1.6, r=.7)})
    return s


def _business_hotel() -> Sign:
    """A cheap hotel for travellers in soap and seed: an olive fin cut off on the slant, waves at its head."""
    s, olive = Sign('blade_business_hotel'), '#6f7050'
    z0, z1, y0 = 1.2, 13.4, 3.2
    outline = [(z0, y0), (z1, y0), (z1, 41.8), (z0, 46.6)]

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            f = outwards(p, side)
            for i in range(3): put(p, line(p, [(f(x), 23 + x * .39 + i * 5.4 + 2 * math.sin(x * .42)) for x in np.arange(3, w - 2, 1.5)], 2), CREAM, ('wave', i), .04, .55)
            say(p, 'ホテル', CREAM, c, 52, 30, side, 'k', down=True, gap=-1, squeeze=1.16, fat=.3, lost=.04)
            put(p, p.box(0, h - 29, w, h), '#c4b58c', 'foot', .03, .55)
            say(p, '汐風', '#4b4c36', c, h - 24, 18, side + 'b', 'm', fit=w - 12, fat=.2, t=.4, lost=.02)
            years(p, side, .34, (6, c - 5, w - 6)); dregs(p, 9, .5)
            if side == 'east': split(p, f(38), 80, (110, 165, 230, 300, 20), 36, side)
        return on
    s.plate(outline, 5.6, 10.4, f'acrylic:{olive}', 'zinc', front=face('west'), back=face('east'), behind=f'acrylic:{olive}', axis='x')
    edge(s, olive, 5, 44.6, z0, lambda p: say(p, 'ホテル', CREAM, p.w / 2, 20, 13, 'edge', down=True, gap=20), 6.3, 9.7)
    arms(s, (12, 37), 13.2, stay=43.4, reach=5)
    return s


def _parking() -> Sign:
    """A car park's: the blue plate with its P, and a white one that spells it out, on one pipe."""
    s, blue = Sign('blade_parking'), '#41597a'

    def big(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            put(p, p.box(2.4, 2.4, w - 2.4, h - 2.4, 1) - p.box(4.2, 4.2, w - 4.2, h - 4.2, 1), CREAM, 'line', .08, .5)
            say(p, 'P', CREAM, c + 1, 0, 50, side, 'k', fat=.5, lost=.04, t=.64)
            bleach(p, .3, 'left' if side == 'west' else 'right'); flake(p, 6, .3, side, [(c, 4, 6), (c, h - 4, 8)], sides=(.8, .6, .8, 1)); bolt(p, c, 5.4, 1.4, '#77736a'); bolt(p, c, h - 5.4, 1.4, '#77736a')
            weep(p, (c, c - 13, c + 12), 5, (12, 34), (2, 4), strength=.45)
        return on

    def low(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            put(p, p.box(2, 2, w - 2, h - 2) - p.box(3.4, 3.4, w - 3.4, h - 3.4), blue, 'line', .08, .5)
            say(p, '駐車場', blue, c, 5, 27.4, side, 'k', down=True, gap=-.4, squeeze=1.2, fat=.1, lost=.04, t=.46)
            f = outwards(p, side)                                       # the way in, towards the house
            y = h - 16
            put(p, area(p, [(f(x), y + q) for x, q in ((8, -2.6), (24, -2.6), (24, -7.6), (w - 7, 0), (24, 7.6), (24, 2.6), (8, 2.6))]), RED, 'arrow', .05, .5)
            bleach(p, .2); flake(p, 6, .34, side, [(c, 3, 5), (c, h - 3, 8)], sides=(.8, .5, .6, 1.4)); weep(p, (6, c + 2, w - 7), 2, (16, 50), (2, 4), strength=.45)
        return on
    s.cyl('y', (8, 8.2), .7, 2.6, 46.8, 'zinc', sides=6, caps=(True, True))
    s.plate(rounded(1.2, 33.4, 13.8, 46, 1.4, 2), 7.0, 9.0, f'tin:{blue}', 'zinc', front=big('west'), back=big('east'), behind=f'tin:{blue}', axis='x')
    s.box((7.1, 3.6, 2.2), (8.9, 32.4, 12.8), {'west': 'tin:#c9c5b4', 'east': 'tin:#c9c5b4', 'all': 'zinc'}, on={q: low(q) for q in ('west', 'east')}, detail=2)
    arms(s, (12, 39), 8.6)
    return s


def _doctor() -> Sign:
    """A doctor's: a green box, a white heart, the beat of it running down to the foot. No word on it."""
    s, green = Sign('blade_doctor'), '#4f7a68'
    z0, z1, y0, y1 = 1.4, 13, 4, 46

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            r, y = 9.4, 27
            heart = np.maximum(p.disc(c - r * .93, y - 5, r, .3), p.disc(c + r * .93, y - 5, r, .3))
            heart = np.maximum(heart, area(p, ((c - r * 1.76, y + .6), (c, y - 6), (c + r * 1.76, y + .6), (c, y + 21))))
            put(p, heart, '#d2cfc0', 'heart', .03, .62)
            f = outwards(p, side)
            beat = line(p, [(f(c + x) if side == 'west' else f(w - (c - x)), y_) for x, y_ in ((0, 46), (0, 74), (3.4, 78), (-13, 86), (14, 97), (-9, 106), (3, 111), (0, 116), (0, h - 8))], 3)
            put(p, beat, '#d2cfc0', 'beat', .03, .62)
            years(p, side, .28, (6, c + 8, w - 7), colour='#3d5148', strength=.4); dregs(p, 10, .5)
            if side == 'west': split(p, 36, 128, (120, 200, 262, 330), 30, side)
        return on
    s.plate(rounded(z0, y0, z1, y1, 2.6, 3), 5.6, 10.4, f'acrylic:{green}', 'zinc', front=face('west'), back=face('east'), behind=f'acrylic:{green}', axis='x')
    def front(p):
        c = p.w / 2
        heart = np.maximum(np.maximum(p.disc(c - 2.8, 14, 3, .3), p.disc(c + 2.8, 14, 3, .3)), area(p, ((c - 5.4, 15.4), (c, 13), (c + 5.4, 15.4), (c, 22))))
        put(p, heart, '#d2cfc0', 'small heart', .02, .62)
    edge(s, green, y0 + 3, y1 - 3, z0, front, 6.3, 9.7)
    arms(s, (12, 38), z1 - .2)
    return s


def _street() -> Sign:
    """What the shopkeepers' association hung along its street, the same before every house: cream enamel, a plum flower, on a curl of iron."""
    s, green = Sign('blade_street'), '#4a6a50'
    z0, z1, y0, y1 = 2.2, 11.8, 4.4, 42.4

    def face(side):
        def on(p):
            w, h, c = p.w, p.h, p.w / 2
            put(p, p.box(0, 0, w, 30), green, 'head', .03, .5); put(p, p.box(0, h - 8, w, h), green, 'foot', .04, .5)
            y = 16
            put(p, sum(p.disc(c + 6.4 * math.sin(a), y - 6.4 * math.cos(a), 4.9, .3) for a in np.arange(5) * 2 * math.pi / 5), '#c79a8c', 'plum', .03, .58); p.lay(tone(CREAM), p.disc(c, y, 2.8, .3) * .95, .6)
            say(p, '中央商店会', green, c, 33, 21, side, 'k', down=True, gap=-.4, squeeze=1.24, soft=.5, lost=.04, t=.44)
            bleach(p, .22, 'left' if side == 'west' else 'right'); flake(p, 6, .26, side, [(c, 2, 6), (c, h - 2, 8)], sides=(.7, .5, .7, 1.2)); weep(p, (6, c, w - 7), 0, (20, 60), (2, 4), strength=.4)
        return on
    s.plate(rounded(z0, y0, z1, y1, 1.6, 2), 7.2, 8.8, 'tin:#c7c0a2', f'tin:{green}', front=face('west'), back=face('east'), behind='tin:#c7c0a2', axis='x')
    s.tube([(8, 44.8, 15.6), (8, 44.8, 3.2), (8, 45.4, 1.8), (8, 46.6, 1.5), (8, 47.2, 2.4), (8, 46.7, 3.2)], .42, 'browned', sides=5)      # the iron it hangs from, curled up at its end
    s.tube([(8, 34, 15.6), (8, 38.6, 14.8), (8, 42, 13), (8, 44.6, 9.6)], .34, 'browned', sides=4)
    for z in (4, 9.6): s.box((7.6, 42.2, z - .4), (8.4, 45, z + .4), 'browned', skip=('up',))
    for y in (34, 44.8): s.box((6, y - 1.8, 15.4), (10, y + 1.8, 16), 'browned', on={'north': lambda p: bolts(p, 1.6, r=.7)})
    s.tube([(8, 10, 11.6), (8, 10, 15.6)], .36, 'browned', sides=4); s.box((6.6, 8.6, 15.4), (9.4, 11.4, 16), 'browned')
    return s


BLADES = {'ramen': _ramen, 'cafe': _cafe, 'liquor': _liquor, 'electric': _electric, 'barber': _barber, 'greengrocer': _greengrocer, 'ironmonger': _ironmonger, 'clothes': _clothes,
          'butcher': _butcher, 'tobacco': _tobacco, 'sweets': _sweets, 'school': _school, 'office': _office, 'to_let': _to_let, 'bar': _bar, 'business_hotel': _business_hotel,
          'parking': _parking, 'doctor': _doctor, 'street': _street}


@makes('blade_sign_trade')
def blade_sign_trade(k):
    k.big('blade_sign_trade', (1, 3, 1), None, states={f'of={x}': make() for x, make in BLADES.items()}, shape=[(5, 3, 1, 11, 46, 14)])


# --- Boards over a door -------------------------------------------------------------------------------------------


def _hung(s: Sign, z: float, y0: float, y1: float, xs=(4, 23, 42), rails=None) -> None:
    """What a board of tin or wood hangs on: two rails behind it, and irons from them to the wall."""
    for y in rails or (y0 + 1.4, y1 - 2.4): s.box((1.2, y, z), (46.8, y + 1, z + .9), 'browned')
    for x in xs: s.box((x, y0 + .8, z + .9), (x + 1.4, y1 - .8, z + 1.7), 'browned'); s.box((x - .3, (y0 + y1) / 2 - 2, z + 1.7), (x + 1.7, (y0 + y1) / 2 + 2, 16), 'browned')


def _raised(s: Sign, ch: str, x: float, y: float, size: float, z: float, deep: float, mat: str, side: str, face: str = 'k', on=None, turn: float = 0, fat: float = .3) -> None:
    """A letter of cast metal, its middle at x, its foot at y, {@code deep} from its face at z to the board it is pinned to."""
    cut = lambda p: letters(p, ch, p.w / 2, 0, p.h, face, fat=fat)

    def front(p):
        m = cut(p)
        if on: on(p)
        p.lift(np.clip(m - p.shift(m, 1, 1), 0, 1) * .1 - np.clip(m - p.shift(m, -1, -1), 0, 1) * .1); p.cut(1 - m)
    def rest(p): p.cut(1 - cut(p))
    n = max(2, round(deep / .4))
    with s.turned(('z', turn, (x + size * .3, y + size * .8, z))):
        for i in range(n):
            q = z + i * deep / n
            s.quad([(x + size / 2, y + size, q), (x + size / 2, y, q), (x - size / 2, y, q), (x - size / 2, y + size, q)], mat if i == 0 else side, on=rest if i else front, both=True, detail=2, name=f'{ch} {i}')


def _post() -> Sign:
    """A post office's: red enamel, the postal mark and three letters, a corner of it down to the iron."""
    s, red = Sign('name_post'), '#904038'

    def face(p):
        w, h = p.w, p.h
        put(p, p.box(3, 3, w - 3, h - 3, .4) - p.box(4.8, 4.8, w - 4.8, h - 4.8, .4), CREAM, 'line', .08, .5)
        x = 32
        put(p, p.box(x - 16, 10.6, x + 16, 15) + p.box(x - 16, 20, x + 16, 24.4) + p.box(x - 2.4, 22, x + 2.4, 43), CREAM, 'mark', .03, .62)
        say(p, '郵便局', CREAM, 119, 9, 36, 'name', 'k', fit=122, lost=.05, t=.62)
        at = [(7.4, 7.4), (w - 7.4, 7.4), (7.4, h - 7.4), (w - 7.4, h - 7.4), (w * .3, h - 6), (w * .3, 6)]
        bleach(p, .3, 'left'); flake(p, 11, .32, 'coat', [(a, b, 7) for a, b in at] + [(w - 8, h - 6, 17)], sides=(.6, .5, .9, 1))
        for a, b in at: bolt(p, a, b, 1.5, '#77736a')
        weep(p, [a for a, _ in at] + [90, 140], 7, (12, 34), (2, 5), strength=.5)
    s.box((.5, 1.4, 12.6), (47.5, 14.8, 13.2), {'north': f'tin:{red}', 'all': 'browned'}, on={'north': face}, detail=2)
    _hung(s, 13.2, 1.4, 14.8)
    return s


GRANITE = Tone('#5c5b54', '#77766d', '#929085', '#aba99c', '#bfbdb0', of='stone')


def _slab(p, seed, t: float = .55) -> None:
    """A cut stone's face: speckled, soot along its head, damp at its foot."""
    p.lay(GRANITE, 1, t); p.lift((p.cloud(30, 'broad', seed, octaves=2) - .5) * .05 + (p.cloud(2.2, 'speck', seed, octaves=1) - .5) * .045)
    p.lay(GRIME, step(p.y + (p.cloud(16, 'soot', seed, octaves=3) - .5) * 12, 9, 0) * .35)
    weep(p, (12, p.w * .37, p.w * .72, p.w - 14), 0, (12, 40), (3, 7), '#4e4d44', .3)


def _town_hall() -> Sign:
    """A town hall's: two iron letters pinned to a slab of granite, rust run down from both."""
    s = Sign('name_town_hall')
    x0, x1, y0, y1, size, at = .4, 47.6, 1, 15, 11.2, (34.6, 13.4)

    def face(p):
        _slab(p, 'hall')
        for x, ch in zip(at, '役場'):
            c = (x1 - x) * K
            m = letters(p, ch, c, (y1 - 2.4 - size) * K, size * K, 'm', fat=.45)
            p.lift(-np.clip(p.shift(m, 2.4, 2.6) - m, 0, 1) * .14)
            weep(p, (c - 15, c - 5, c + 4, c + 14), (y1 - 5) * K, (14, 28), (2, 5), strength=.55)
        p.lift(-(1 - p.box(2.6, 2.6, p.w - 2.6, p.h - 2.6, .3)) * .05)
    s.box((x0, y0, 13.6), (x1, y1, 16), 'concrete', on={'north': face, 'side': lambda p: p.lay(GRANITE, 1, .5), 'up': lambda p: (p.lay(GRANITE, 1, .5), mossy(p, .3, 'left')), 'down': lambda p: p.lay(GRANITE, 1, .4)}, detail=2, skip=('south',))
    for x, ch in zip(at, '役場'): _raised(s, ch, x, 2.4, size, 12.6, .95, 'tin:#322f2d', 'tin:#4d3a31', 'm', lambda p: flake(p, 4, .2, 'iron'), fat=.45)
    return s


def _school_board() -> Sign:
    """A school's: brass letters gone green on a dark board; the last hangs by one pin, and where it sat the board is still clean."""
    s, dark, name = Sign('name_school'), '#4a443b', '第二中学校'
    x0, x1, y0, y1, size, pitch = .5, 47.5, 1.6, 14.4, 8.2, 9.1
    at = [24 + pitch * (2 - i) for i in range(len(name))]

    def face(p):
        w, h = p.w, p.h
        put(p, p.box(3, 3, w - 3, h - 3, .4) - p.box(4.4, 4.4, w - 4.4, h - 4.4, .4), '#8f9d86', 'line', .12, .45)
        for x, ch in zip(at, name):
            m = letters(p, ch, (x1 - x) * K, (y1 - 3.9 - size) * K, size * K, 'm', fat=.35)
            if ch == name[-1]: p.lay(tone('#69604f'), m * .9, .5)
            else: p.lift(-np.clip(p.shift(m, 2, 2.2) - m, 0, 1) * .1)
            weep(p, ((x1 - x) * K - 8, (x1 - x) * K + 7), h - 16, (8, 16), (2, 4), '#6f8f7d', .5)
        bleach(p, .2, 'left'); weep(p, (30, 90, 150), 0, (12, 34), (3, 6), '#2f2c27', .35)
    s.box((x0, y0, 13.4), (x1, y1, 14.6), f'plank:{dark}', on={'north': face}, detail=2)
    for x in (4, 23.2, 42.4): s.box((x, 5, 14.6), (x + 1.6, 11, 16), 'browned')
    for x, ch in zip(at, name): _raised(s, ch, x - (.5 if ch == name[-1] else 0), 3.9 - (.7 if ch == name[-1] else 0), size, 12.6, .75, 'tin:#8f9d86', 'tin:#5f7364', 'm', lambda p: p.lay('#a08c5a', p.patches(.35, 7, 'brass', edge=.2) * .6), -13 if ch == name[-1] else 0, fat=.35)
    return s


def _bank() -> Sign:
    """A savings bank's: polished black stone gone dull, gilt letters cut into it, a corner of the facing off."""
    s, gilt = Sign('name_bank'), '#b8a06a'

    def face(p):
        w, h = p.w, p.h
        p.lay(Tone('#2e2f2f', '#3f403e', '#525350', '#6a6b66', of='tile'), 1, .5); p.lift((p.cloud(2.2, 'speck', octaves=1) - .5) * .035 + (p.cloud(34, 'broad', octaves=2) - .5) * .05)
        x, y = 23, h / 2                                                # its mark: a gull over a wave, in a ring
        put(p, p.disc(x, y, 15, .4) - p.disc(x, y, 12.8, .4) + line(p, [(x + q, y - 1 - 4.6 * abs(math.sin(q * .33)) ** .8) for q in np.arange(-9.5, 9.6, 1)], 2) + line(p, [(x - 8 + i, y + 6 + 1.4 * math.sin(i * .8)) for i in range(17)], 1.6), gilt, 'mark', .04, .58)
        m = letters(p, '汐見信用金庫', 114, 13, 28, 'm', fit=138, fat=.5)
        p.lift(-np.clip(p.shift(m, -1, -1) - m, 0, 1) * .12); put(p, m, gilt, 'name', .05, .6)
        weep(p, (16, 58, 101, 146, 170), 0, (18, 50), (3, 8), '#77766a', .3); p.lay(DUST, step(p.y, h - 9, h) * .25, .5)
        off = area(p, ((-1, h - 17), (6, h - 15), (9, h - 9), (17, h - 7), (20, h + 1), (-1, h + 1)))
        p.lay(Tone('#8a877a', '#a29f90', '#b7b4a5', of='concrete'), off, np.clip(.5 + (p.cloud(5, 'mortar', octaves=3) - .5) * .7, 0, 1)); p.lift(np.clip(p.shift(off, -1, -1) - off, 0, 1) * .1 - np.clip(off - p.shift(off, 1, 1), 0, 1) * .16)
    s.box((.2, .8, 14), (47.8, 15.2, 16), 'concrete', on={'north': face, 'side': lambda p: p.lay('#525350', 1), 'up': lambda p: (p.lay('#525350', 1), p.lay(DUST, .5, .5)), 'down': lambda p: p.lay('#3f403e', 1)}, detail=2, skip=('south',))
    s.box((.2, .2, 13.6), (47.8, .8, 16), 'trim'); s.box((.2, 15.2, 13.6), (47.8, 15.8, 16), 'trim', on={'up': lambda p: p.lay(DUST, .5, .5)})
    return s


def _market() -> Sign:
    """A supermarket's: a long green lamp box, a fish in a ring; the end with the small words is out."""
    s, green = Sign('name_market'), '#4a7259'

    def face(p):
        w, h = p.w, p.h
        x, y = 24, h / 2
        put(p, p.disc(x, y, 18.4, .4), CREAM, 'ring', .02, .6)
        fish = area(p, [(x - 13 + 20 * t, y - 7.4 * math.sin(math.pi * t ** .8)) for t in np.linspace(0, 1, 10)] + [(x - 13 + 20 * t, y + 6.4 * math.sin(math.pi * t ** .8)) for t in np.linspace(1, 0, 10)], ((x + 5, y), (x + 14, y - 7), (x + 11.4, y), (x + 14, y + 6.6)))
        put(p, fish, RED, 'fish', .02, .5); p.lay(tone(CREAM), p.disc(x - 7.4, y - 1.4, 1.3, .3), .6); put(p, line(p, ((x - 3.4, y - 5), (x - 2, y), (x - 3.4, y + 4.4)), 1.1), CREAM, 'gill', 0, .6)
        say(p, 'スーパー', '#d6cfae', 80, 5, 12.4, 'small', 'k', fit=62, lost=.02)
        say(p, 'まるしお', '#d6cfae', 96, 18, 31, 'name', 'k', soft=1.2, fat=.5, fit=94, lost=.03, t=.64)
        put(p, p.box(146, 0, w, h), RED, 'end', .02, .5)
        say(p, '生鮮', '#d6cfae', 165, 5.4, 18, 'fresh', 'k', fit=32, lost=.03); say(p, '食品', '#d6cfae', 165, 26, 18, 'food', 'k', fit=32, lost=.03)
        bleach(p, .34, 'right'); dregs(p, 7, .55)
        for q in (49.6, 146): seam(p, q, 0, q, h, 1, .2)
        weep(p, (12, 49, 66, 104, 131, 160), 0, (14, 40), (2, 6), '#4e4b42', .4)
        split(p, 141, 44, (200, 235, 262), 30, 1); split(p, w - 6, 40, (150, 190, 215), 22, 2)
        gone(p, ((w + 2, 30), (w - 5, 33), (w - 8, 40), (w - 17, 43), (w - 15, h + 2), (w + 2, h + 2)))
    lampbox(s, .2, .8, 47.8, 15.2, 10.4, 15.8, face, f'acrylic:{green}', rim=.8)
    for y in (4.6, 10.4): lamp(s, (1.6, y, 13.4), (16, y, 13.4))
    s.box((0, 15.2, 9.8), (48, 15.7, 16), 'zinc', on={'up': lambda p: mossy(p, .14, 'right')})
    return s


def _tobacco_board() -> Sign:
    """The tobacconist's on the corner: red tin, three round letters, and a white plate for stamps and salt screwed over its end."""
    s, red = Sign('name_tobacco'), '#98463a'

    def face(p):
        w, h = p.w, p.h
        put(p, p.box(3, 3, w - 3, h - 3, 3) - p.box(5, 5, w - 5, h - 5, 3), CREAM, 'line', .1, .5)
        say(p, 'たばこ', CREAM, 70, 7, 40, 'name', 'k', fit=112, soft=1.4, fat=.7, lost=.04, t=.63)
        at = [(8, 8), (w * .5, 6), (8, h - 8), (w * .5, h - 6)]
        bleach(p, .34, 'left'); flake(p, 9, .34, 'coat', [(a, b, 7) for a, b in at], sides=(1, .5, .8, 1))
        for a, b in at: bolt(p, a, b, 1.5, '#77736a')
        weep(p, [a for a, _ in at] + [38, 118], 6, (12, 36), (2, 5), strength=.5)

    def small(p):
        w, h, c = p.w, p.h, p.w / 2
        put(p, p.box(1.6, 1.6, w - 1.6, h - 1.6) - p.box(3, 3, w - 3, h - 3), RED, 'line', .08, .45)
        say(p, '切手', '#38466a', c, 5, 16, 'stamps', 'k', fit=w - 14, t=.42, lost=.02); say(p, '塩', RED, c, 21.6, 16, 'salt', 'k', t=.46, lost=.02)
        bleach(p, .16); flake(p, 5, .28, 'small', [(c, 2, 5)], sides=(.6, 1, .6, 1.2)); weep(p, (c,), 2, (10, 24), (2, 4), strength=.5)
    s.box((.5, 1.4, 12.8), (47.5, 14.6, 13.2), {'north': f'tin:{red}', 'all': 'browned'}, on={'north': face}, detail=2)
    with s.turned(('z', 5, (8.4, 13, 12.4))): s.box((2.2, 2.6, 12.2), (13.4, 13.2, 12.5), {'north': 'tin:#c9c5b4', 'all': 'browned'}, on={'north': small}, detail=2)
    s.box((7.8, 11.9, 12.4), (8.8, 12.7, 12.9), 'browned', skip=('north', 'south'))
    _hung(s, 13.2, 1.4, 14.6)
    return s


def _sweets_board() -> Sign:
    """The sweet shop's: a grey board with the same three balls as its blade."""
    s = Sign('name_sweets')

    def face(p):
        w, h, y = p.w, p.h, p.h / 2
        for i, (ch, colour) in enumerate(BALLS):
            x = 25 + i * 39
            ball = p.disc(x, y, 18.6, .4)
            put(p, ball, colour, ch, .04, .5)
            p.lift(np.clip(ball - p.shift(ball, 3, 3), 0, 1) * .05 - np.clip(ball - p.shift(ball, -3, -3), 0, 1) * .06)
            say(p, ch, '#d3ccb4', x, y - 13.6, 27, ch, 'k', soft=.6, fat=.1, lost=.03, t=.63)
        say(p, 'たまや', '#3f362d', 154, 14, 24, 'name', 'm', fit=58, hand=.4, fat=.3, t=.35, lost=.03)
        for q in (h / 3, h * 2 / 3): seam(p, 0, q, w, q, 1, .18)
        weep(p, (4, 46, 84, 130, 176), 0, (14, 44), (2, 6), '#5d5545', .5); bleach(p, .2, 'right')
        p.cut(area(p, ((w + 1, h * 2 / 3 + 1), (w - 9, h * 2 / 3 + 1), (w - 6, h * 2 / 3 + 6), (w - 12, h - 6), (w - 7, h + 1), (w + 1, h + 1))))      # the lowest plank has lost its end
    s.box((.6, 1.6, 13), (47.4, 14.4, 14), 'plank:#857c6a', only=('north',), on={'north': face}, detail=2, hollow=True, name='board')
    s.box((.6, 5.9, 13), (47.4, 14.4, 14), 'plank:#6e6454', skip=('north',)); s.box((3.8, 1.6, 13.05), (47.4, 5.9, 14), 'plank:#6e6454', skip=('up',))
    s.box((0, 14.4, 11.8), (48, 15.1, 14.8), 'plank:#5f5548', on={'up': lambda p: mossy(p, .3, 'left')})
    for x in (5, 23.4, 41.8): s.box((x, 2.4, 14), (x + 1.4, 13.6, 14.9), 'plank:#5f5548', skip=('north',)); s.box((x + .1, 6.4, 14.9), (x + 1.3, 9.4, 16), 'browned')
    return s


def _garage() -> Sign:
    """A repair shop's: blue tin, white letters, a spanner; a red strip along the foot for what else he did."""
    s, blue = Sign('name_garage'), '#4d6880'

    def face(p):
        w, h = p.w, p.h
        put(p, p.box(0, h - 17, w, h), RED, 'foot', .03, .5)
        a = p.box(10, 17, 32, 21.6)                                     # a spanner, open at both ends
        for x, d in ((9, -1), (33, 1)): a = np.maximum(a, p.disc(x, 19.3, 6.6, .3) * (1 - area(p, ((x + d * 1.4, 16.6), (x + d * 9, 15.4), (x + d * 9, 23.2), (x + d * 1.4, 22)))))
        put(p, a, '#d2cdbb', 'spanner', .04, .6)
        say(p, '自動車整備', '#d2cdbb', 114, 5, 28, 'name', 'k', fit=138, fat=.2, lost=.05, t=.62)
        say(p, '板金', '#d2cdbb', 78, h - 14.8, 13, 'metal', 'k', fit=34, lost=.03); say(p, '塗装', '#d2cdbb', 144, h - 14.8, 13, 'paint', 'k', fit=34, lost=.03)
        at = [(5, 5), (w * .34, 4), (w * .67, 4), (w - 5, 5), (5, h - 4), (w * .34, h - 4), (w * .67, h - 4), (w - 5, h - 4)]
        bleach(p, .4, 'right'); flake(p, 11, .4, 'coat', [(x, y, 7) for x, y in at] + [(4, 30, 13)], sides=(1, .6, .8, 1.1))
        for x, y in at: bolt(p, x, y, 1.4, '#77736a')
        for q in (.34, .67): seam(p, w * q, 0, w * q, h, .9, .16)
        weep(p, [x for x, _ in at[:4]] + [40, 96, 150], 5, (14, 40), (2, 5), strength=.6)
    s.box((.4, 1.6, 12.6), (47.6, 14.4, 13), {'north': f'tin:{blue}', 'all': 'browned'}, on={'north': face}, detail=2)
    _hung(s, 13, 1.6, 14.4)
    return s


def _timber() -> Sign:
    """A timber yard's: a slab off a big trunk, its bark edge left on, four letters with the brush."""
    s = Sign('name_timber')
    xs = np.linspace(47.4, .6, 11)
    r = np.random.default_rng(7)
    head, foot = [14.5 + .5 * math.sin(i * 1.2) + .3 * r.random() for i in range(11)], [1.4 + .45 * math.sin(i * 1.7 + 1) + .3 * r.random() for i in range(11)]
    def paint_(p):
        w, h = p.w, p.h
        rings_ = np.hypot((p.x - w * .42) * .12, p.y - h * 1.5 + (p.cloud(40, 'sway', octaves=2) - .5) * 26)
        p.lift(-step(np.abs(rings_ % 7 - 3.5), 1.1, .3) * .06)
        p.lift(-p.disc(w * .87, 40, 4, .5) * .08); p.lay('#6b5a43', p.disc(w * .87, 40, 2.4, .5) * .7)
        say(p, '山川木材', '#2f2b27', w / 2, 11, 37, 'name', 'm', fit=152, fat=.5, hand=1, lost=.04, t=.3)
        for x, y, a in ((w - 2, 23, 178), (2, 34, 4)): m = p.crack(x, y, 34, a, 'split', width=1.1, wander=.12, fork=0); p.lift(-m * .22)
        weep(p, (22, 77, 120, 160), 2, (14, 44), (2, 6), '#5d5545', .4); bleach(p, .26)
    top, low = 15.6, .8

    def outline(p, way: int):                                           # cut between two crooked edges, bark along both
        at = xs[0] - p.x / K if way > 0 else xs[-1] + p.x / K
        over, under = ((top - np.interp(-at, -xs, ys)) * K for ys in (head, foot))
        p.lay(Tone('#40342a', '#5b4b3c', '#75624f', of='wood'), np.maximum(step(p.y, over + 3.4, over + 2.6), step(p.y, under - 3.4, under - 2.6)), np.clip(.4 + (p.cloud(3, 'bark', octaves=3) - .5) * .9, 0, 1))
        in_ = 0 if way > 0 else 1.4                                     # the back a little smaller, or it shows past the front
        p.cut(np.maximum(step(p.y, over + in_ + .1, over + in_ - .1), step(p.y, under - in_ - .1, under - in_ + .1)))
    s.quad([(xs[0], top, 12.8), (xs[0], low, 12.8), (xs[-1], low, 12.8), (xs[-1], top, 12.8)], 'plank:#a5977b', on=lambda p: (paint_(p), outline(p, 1)), detail=2, name='slab')
    s.quad([(xs[-1], top, 14.6), (xs[-1], low, 14.6), (xs[0], low, 14.6), (xs[0], top, 14.6)], 'plank:#6e6454', on=lambda p: outline(p, -1), detail=2, name='back')
    for ys, y0, y1 in ((head, -.8, 0), (foot, 0, .8)):             # its thickness, a strip to each stretch between front and back
        for i, (a, b, ya, yb) in enumerate(zip(xs, xs[1:], ys, ys[1:])):
            long, deep = math.hypot(a - b, ya - yb), .05 * (i % 2) * (1 if y0 == 0 else -1)
            with s.turned(('z', math.degrees(math.atan2(ya - yb, a - b)), (b, yb, 0))):
                s.box((b, yb + y0 + deep, 12.9 + .08 * (i % 2)), (b + long, yb + y1 + deep, 14.6), 'plank:#5b4b3c', only=('up', 'down', 'north'), on={'up': lambda p, i=i: mossy(p, .4, 'top') if i in (2, 3, 7) else None})
    for x, i, n in ((xs[0], 0, 1), (xs[-1], 10, -1)):
        q = [(x, head[i], 14.6), (x, foot[i], 14.6), (x, foot[i], 12.8), (x, head[i], 12.8)]
        s.quad(q if n > 0 else q[::-1], 'plank:#8a7c62', name='end')
    for x in (1.7, 44.7):                                               # two iron straps hold it to the wall
        s.box((x, .4, 12), (x + 1.6, 15.8, 12.4), 'browned', on={'north': lambda p: [bolt(p, p.w / 2, y, .8) for y in (3, 15, 27)]})
        for y in (.4, 15.2): s.box((x, y, 12.4), (x + 1.6, y + .6, 16), 'browned')
    return s


def _bus_board() -> Sign:
    """The bus company's: cream with the green and red of its buses along the foot."""
    s, teal = Sign('name_bus'), '#4b6b66'

    def face(p):
        w, h = p.w, p.h
        put(p, p.box(0, h - 13.4, w, h - 7), teal, 'stripe', .06, .48); put(p, p.box(0, h - 5.4, w, h - 2), '#8a5247', 'thin', .06, .48)
        say(p, '汐見バス', teal, 62, 5, 33, 'name', 'k', fit=108, lean=.06, fat=.3, lost=.04, t=.45)
        say(p, '営業所', teal, 153, 12, 22, 'office', 'k', fit=60, lost=.03, t=.45)
        at = [(4.4, 4.4), (w / 2, 4), (w - 4.4, 4.4), (4.4, h - 4), (w / 2, h - 4), (w - 4.4, h - 4)]
        bleach(p, .22, 'right'); flake(p, 9, .32, 'coat', [(x, y, 7) for x, y in at], sides=(.7, .6, 1, .9))
        for x, y in at: bolt(p, x, y, 1.4, '#77736a')
        seam(p, w / 2, 0, w / 2, h, .9, .16); weep(p, [x for x, _ in at[:3]] + [36, 128], 5, (12, 36), (2, 5), strength=.55)
    s.box((.4, 1.4, 12.8), (47.6, 14.6, 13.2), {'north': 'tin:#bdb7a1', 'all': 'browned'}, on={'north': face}, detail=2)
    _hung(s, 13.2, 1.4, 14.6)
    return s


def _freight() -> Sign:
    """The carrier's depot: two white sheets with the blue bands of its trucks; one has dropped a hand's breadth."""
    s, blue = Sign('name_freight'), '#3d5f7d'
    full = board('tin:#bcbaac', 47.2, 12.8, 'freight')

    def paint_(p):
        w, h = p.w, p.h
        put(p, p.box(0, h - 12.6, w, h - 5.4), '#486a86', 'band', .1, .5); put(p, p.box(0, h - 3.6, w, h - 1.8), '#486a86', 'thin', .1, .5)
        say(p, 'ミナト運輸', blue, 62, 5, 31, 'name', 'k', fit=112, lost=.05, t=.46)
        put(p, p.box(128, 5.4, 183, 35), blue, 'store', .04, .48); say(p, '倉庫', CREAM, 155.5, 7.4, 25, 'store name', 'k', fit=48, lost=.03, t=.62)
        at = [(4, 4), (118, 4), (126, 4), (w - 4, 4), (4, h - 3), (118, h - 3), (126, h - 3), (w - 4, h - 3)]
        bleach(p, .24, 'left'); flake(p, 9, .34, 'coat', [(x, y, 7) for x, y in at], sides=(1, .6, .7, 1))
        for x, y in at: bolt(p, x, y, 1.4, '#77736a')
        weep(p, [x for x, _ in at[:4]] + [44, 84, 160], 4, (14, 40), (2, 5), strength=.55)
    paint_(full)
    cut = 47.6 - 122 / K
    s.box((cut, 1.6, 12.6), (47.6, 14.4, 13), {'north': 'tin:#bcbaac', 'all': 'browned'}, on={'north': part(full)}, detail=2)
    with s.turned(('z', 3.4, (cut - 1, 13.6, 12.6))): s.box((.4, 1.6, 12.4), (cut - .2, 14.4, 12.8), {'north': 'tin:#bcbaac', 'all': 'browned'}, on={'north': part(full, 47.6 - cut + .2)}, detail=2)
    _hung(s, 13, 1.6, 14.4, (3, 13, 23, 43))
    return s


def spare(p, words, wear, by: float = 2.0) -> None:
    """Wears a sheet, but for the letters {@code words} (their mask) and a rim round them: a name lost by a stroke is another name."""
    keep = np.clip(words, 0, 1)
    for d in (.7, 1.4, by): keep = np.maximum.reduce([keep, *[p.shift(np.clip(words, 0, 1), dx * d, dy * d) for dx in (-1, 0, 1) for dy in (-1, 0, 1)]])
    before = p.lab.copy()
    wear()
    k = step(keep, .25, .6)[..., None]
    p.lab = p.lab * (1 - k) + before * k


def _ironworks() -> Sign:
    """An ironworks', made in its own yard: a sheet of ship's plate, five letters burnt out of the same and welded on, cream once; what he
    took on is painted under them. The third letter's weld has gone at the foot and it leans."""
    s, name, size, pitch = Sign('name_ironworks'), '槌音鉄工所', 8.0, 8.9
    x0, x1, y0, y1, low = .4, 47.6, 1.2, 14.8, 5.4
    at = [24 + pitch * (2 - i) for i in range(len(name))]

    def face(p):
        w, h = p.w, p.h
        for i, (x, ch) in enumerate(zip(at, name)):
            c = (x1 - x) * K
            m = letters(p, ch, c, (y1 - low - size) * K, size * K, 'k', fat=.2)
            p.lift(-np.clip(p.shift(m, 2, 2.2) - m, 0, 1) * .13)
            weep(p, (c - 11, c - 2, c + 9), h - 26, (10, 24), (2, 5), strength=.6)
        small = [(34, '製缶'), (92, '溶接'), (150, '旋盤')]
        for x, word in small: say(p, word, '#c3bda6', x, h - 16.4, 13, word, 'k', lost=0, t=.6)
        at_ = [(4.6, 4.6), (w * .5, 4), (w - 4.6, 4.6), (4.6, h - 4.6), (w * .5, h - 3.6), (w - 4.6, h - 4.6)]
        bleach(p, .2, 'left')
        spare(p, sum(letters(p, word, x, h - 16.4, 13, 'k', stand=True) for x, word in small), lambda: (flake(p, 13, .42, 'coat', [(a, b, 7) for a, b in at_] + [(w * .74, 2, 15), (63, h - 7, 7), (121, h - 5, 6)], sides=(1, 1, .7, .4)),
                    weep(p, [a for a, _ in at_[:3]] + [30, 66, 128, 164], 4, (14, 44), (2, 6), strength=.55)))
        for a, b in at_: bolt(p, a, b, 1.5, '#77736a')
    s.box((x0, y0, 13.2), (x1, y1, 13.6), {'north': 'tin:#56605c', 'all': 'browned'}, on={'north': face}, detail=2)
    _hung(s, 13.6, y0, y1)
    for i, (x, ch) in enumerate(zip(at, name)): _raised(s, ch, x, low, size, 12.3, .9, 'tin:#b3ab94', 'browned', 'k', lambda p, i=i: (flake(p, 6, .3 + .06 * (i % 3), ('letter', i), sides=(.6, .6, .8, 1.2)), weep(p, (9, 21), 6, (6, 16), (2, 4), strength=.5)), -7 if i == 2 else 0, fat=.2)
    return s


def _machinery() -> Sign:
    """An assembly plant's, from the years it did well: two white panels in a frame of aluminium, its mark a wheel with a wave in it, blue
    that the sun has thinned. The end of the second has torn loose from its frame."""
    s, blue = Sign('name_machinery'), '#40607a'
    full = board('tin:#c0beb0', 46.4, 12.4, 'machinery')

    def paint_(p):
        w, h = p.w, p.h
        x, y = 24, h / 2 - 1
        teeth = sum(p.draw(lambda d, at, a=a: d.polygon([at(x + math.cos(a + q) * rr, y + math.sin(a + q) * rr) for q, rr in ((-.17, 13), (-.12, 18.4), (.12, 18.4), (.17, 13))], fill=255)) for a in np.arange(10) * math.pi / 5)
        put(p, np.clip(p.disc(x, y, 15.4, .4) + teeth, 0, 1) - p.disc(x, y, 10.6, .4), blue, 'wheel', .05, .5)
        put(p, line(p, [(x - 9 + i, y + 2.4 * math.sin(i * .72)) for i in range(19)], 3.2) * p.disc(x, y, 10.8, .4), blue, 'wave', .03, .5)
        say(p, '汐見精機', blue, 113, 6.4, 33, 'name', 'k', fit=134, lost=0, t=.48, fat=.2)
        put(p, p.box(47, h - 6.6, w - 6, h - 5), '#94453a', 'rule', .16, .48)
        bleach(p, .3, 'right')
        mark = np.clip(letters(p, '汐見精機', 113, 6.4, 33, 'k', stand=True, fit=134, fat=.2) + p.disc(x, y, 18.8, .4), 0, 1)
        spare(p, mark, lambda: (weep(p, (2, 47, 92, 94, 139, 176), 0, (14, 44), (2, 6), '#6b6a5e', .42), flake(p, 6, .3, 'coat', [(4, h - 4, 9), (w - 5, 4, 8), (w * .52, h - 2, 6)], sides=(.5, .4, .5, .7)),
                    p.lay(GRIME, step(p.y + (p.cloud(12, 'foot', octaves=3) - .5) * 9, h - 9, h) * .4, .6), mossy(p, .05, 'left')))
        seam(p, w / 2, 0, w / 2, h, 1, .2)
    paint_(full)
    s.box((.8, 1.8, 12.9), (47.2, 14.2, 13.2), {'north': 'tin:#c0beb0', 'all': 'browned'}, on={'north': lambda p: (part(full)(p), p.cut(area(p, ((-1, -1), (9, -1), (6, 9), (11, 15), (4, 24), (7, 31), (-1, 36)))))}, detail=2, hollow=True)
    s.box((.8, 1.8, 13.7), (47.2, 14.2, 13.8), 'browned', only=('north',), detail=.5)
    s.quad([(45.6, 14.0, 12.9), (45.0, 6.4, 12.9), (47.0, 5.0, 10.2), (48.0, 12.8, 9.8)], 'tin:#c0beb0', both=True, on=lambda p: (flake(p, 6, .3, 'torn'), p.lift(-.03)), name='torn')
    for lo, hi in (((0, 1.0, 12.4), (48, 1.8, 14.0)), ((0, 14.2, 12.4), (48, 15.0, 14.0)), ((0, 1.8, 12.4), (.8, 14.2, 14.0)), ((47.2, 1.8, 12.4), (48, 14.2, 14.0))): s.box(lo, hi, 'zinc', on={'up': lambda p: p.lay(DUST, .4, .5), 'north': lambda p: weep(p, (14, 60, 130), 0, (3, 8), (1, 2), strength=.35)})
    _hung(s, 14.0, 1.0, 15.0)
    return s


def _chemical() -> Sign:
    """A chemical works': deep green enamel on heavy iron, a ring of six in white; the fumes have eaten it dull from below, and where it is
    chipped it is the black of the iron with a brown halo."""
    s, green = Sign('name_chemical'), '#3f5f50'

    def face(p):
        w, h = p.w, p.h
        put(p, p.box(2.6, 2.6, w - 2.6, h - 2.6, .4) - p.box(4.2, 4.2, w - 4.2, h - 4.2, .4), CREAM, 'line', .1, .5)
        x, y = 26, h / 2
        x = 24
        six = lambda q: area(p, [(x + math.sin(a) * q, y - math.cos(a) * q) for a in np.arange(6) * math.pi / 3])
        put(p, six(15.6) - six(12.6), CREAM, 'ring', .02, .6)
        gull = lambda dy: line(p, [(x + q, y + dy - 3.3 * abs(math.sin(q * .39)) ** .8) for q in np.arange(-8, 8.1, 1)], 2)
        put(p, gull(0) + gull(6), CREAM, 'waves', .03, .6)
        say(p, '白波化学工業', CREAM, 113, 12, 29, 'name', 'k', fit=132, lost=0, t=.62)
        low = step(p.y + (p.cloud(15, 'fume', octaves=4) - .5) * 30, h * .62, h * 1.05)
        p.lay('#8f9a80', low * .5); p.lay('#a49d72', p.runs('sour', count=9, top=h * .34, length=(16, 34), width=(3, 8)) * .32)
        at = [(7.6, 7.6), (w - 7.6, 7.6), (7.6, h - 7.6), (w - 7.6, h - 7.6)]
        bleach(p, .18, 'right')
        mark = np.clip(letters(p, '白波化学工業', 113, 12, 29, 'k', stand=True, fit=132) + six(17), 0, 1)
        spare(p, mark, lambda: (flake(p, 9, .34, 'coat', [(a, b, 7) for a, b in at] + [(w * .56, h - 3, 11), (w * .8, 3, 8), (44, h - 6, 7)], sides=(.8, .5, .8, 1.2)),
                    weep(p, [a for a, _ in at[:2]] + [64, 108, 150], 8, (14, 36), (2, 5), strength=.5)))
        for a, b in at: bolt(p, a, b, 1.6, '#77736a')
    s.box((.4, 1.2, 12.8), (47.6, 14.8, 13.5), {'north': f'tin:{green}', 'all': 'browned'}, on={'north': face}, detail=2)
    _hung(s, 13.5, 1.2, 14.8)
    return s


BOARDS = {'post': _post, 'town_hall': _town_hall, 'school': _school_board, 'bank': _bank, 'market': _market, 'tobacco': _tobacco_board, 'sweets': _sweets_board, 'garage': _garage,
          'timber': _timber, 'bus': _bus_board, 'freight': _freight, 'ironworks': _ironworks, 'machinery': _machinery, 'chemical': _chemical}


@makes('name_board')
def name_board(k):
    k.big('name_board', (3, 1, 1), None, states={f'of={x}': make() for x, make in BOARDS.items()}, shape=[(0, 1, 12, 48, 15, 16)])
