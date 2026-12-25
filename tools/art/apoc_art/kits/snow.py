"""The snow country: deep snow as the wind left it, dark rock with snow on its ledges, conifers that carry it, dwarf bamboo that looks out of it, and the
white shelf that ice builds out from a bank. The birch's wood is in {@code land.py}, with the other bare trees'.

Snow is the lightest thing there is in the open, and never quite white: about as the game's own layers are once toned ({@code world.json}), for those lie on
roofs, roads and logs right beside it. Its shadows are blue. It lies over whole landscapes: plain cubes, with sheets that run on over eight blocks."""
from __future__ import annotations

import math

import numpy as np

from ..surface import SS, Paint, Tone, seed_of, step
from . import makes
from .land import apart
from .nature import PINE, STEM, Album, Thin, crown, icon, needles, pebbles, sheet, shell, thicket, tuft_, upright
from .stone import ROCK, gaps, hue, pieces, worn

SNOW = Tone('#93a1ae', '#aebac4', '#c5cfd5', '#d6dee1', '#e3e9ea', '#eef2f1', of='snow')
FIRN = Tone('#6f8794', '#8fa5af', '#adc0c6', '#c6d5d8', '#dbe5e5', of='ice')       # ice with snow frozen into it
SASA = Tone('#28301d', '#3a4529', '#505d3a', '#69774d', '#87926a', '#a5ac88', of='leaf')
RIM = Tone('#6f7058', '#8c8c70', '#a8a78a', '#c2c0a5', of='straw')      # the leaf of a dwarf bamboo dries pale from its edge in winter
SLATE = Tone('#24282b', '#363b3e', '#4a5053', '#5f6668', '#777e7f', '#90968f', of='stone')


# --- Ground ------------------------------------------------------------------------------------------------------------


def swept(p: Paint, key: str, t: float = .74) -> None:
    """Snow the wind has gone over: long low tongues that lie one over the end of the next, each with a small lit brow and a thin blue shade behind it, and grain."""
    p.fill(SNOW, np.clip(t + (p.cloud(3.2, key, 'soft', octaves=3) - .5) * .08, 0, 1))
    for i, (cell, deep) in enumerate(((58, .046), (31, .034))):         # large ones, and lesser ones on their backs
        h = p.cloud(cell, key, 'tongue', i, octaves=3, stretch=.42)
        brow = np.zeros_like(h)
        for at_ in (.38, .5, .62):
            e = step(h, at_ - .004, at_ + .004)
            brow = np.maximum(brow, np.clip(e - p.shift(e, 1.1, 1.7), 0, 1) * .55)
            p.lift(-np.clip(p.shift(e, .8, 1.5) - e, 0, 1) * deep * step(p.cloud(26, key, 'fades', i, at_, octaves=2), .48, .66), flat=True)
        p.lift(brow * .03, flat=True).raise_(brow * .35)
    p.lift((p.cloud(1.5, key, 'grain', octaves=2) - .5) * .045, flat=True)
    p.lift(p.spots('glint', key, count=round(p.w * p.h / 330), size=(.3, .55)) * .05, flat=True)


def heap(k, name: str, high: int) -> None:
    """The model of so much snow. Its sides do not go dark by the way they face, as a stone's do: the light goes through it. They are painted a little bluer instead, all alike,
    or a hillside of it is a staircase of grey blocks; and a thin layer has no dark at its foot."""
    faces = {f: {'texture': '#side', 'cullface': f} for f in ('north', 'south', 'east', 'west', 'down')}
    k.json(f'models/block/{name}.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', **({} if high == 16 else {'ambientocclusion': False}),
                                         'textures': {'up': f'{k.ns}:block/snow_ground_up', 'side': f'{k.ns}:block/snow_ground', 'particle': f'{k.ns}:block/snow_ground_up'}, 'sheets': {'up': [8, 8], 'side': [8, 4]},
                                         'elements': [{'from': [0, 0, 0], 'to': [16, high, 16], 'shade': False, 'faces': {**faces, 'up': {'texture': '#up', **({'cullface': 'up'} if high == 16 else {})}}}]})


@makes('snow_ground')
def snow_ground(k):
    """Knee-deep snow over the fields. Its side: the falls of one winter, one over another."""
    p = Paint(8, 8, 'snow_ground')
    swept(p, 'top')
    side = Paint(8, 4, 'snow_ground', 'side')
    side.fill(SNOW, np.clip(.46 + (side.cloud(4, 'soft', octaves=3) - .5) * .1, 0, 1))
    beds = side.cloud(9, 'beds', octaves=3, stretch=.12)
    for at_ in (.36, .5, .64): side.lift(-step(np.abs(beds - at_), .02, .005) * .04, flat=True)
    k.cube('snow_ground', {'up': p, 'side': side}, {'up': (8, 8), 'side': (8, 4)})
    heap(k, 'snow_ground', 16)
    k.show('snow_ground', *[('snow_ground', x, y, z) for x in range(4) for z in range(4) for y in range(2) if x + z < 6 - 3 * y])


@makes('snow_drift')
def snow_drift(k):
    """The same snow in layers, an eighth of a block each: what the wind heaps up. Painted with the ground's own sheets, so that it runs on into that."""
    for n in range(1, 9): heap(k, f'snow_drift_{n}', 2 * n)
    k.raw_state('snow_drift', {'variants': {f'layers={n}': k._variant(f'snow_drift_{n}') for n in range(1, 9)}})
    k.json('models/item/snow_drift.json', {'parent': f'{k.ns}:block/snow_drift_3'})
    k.show('snow_drift', *[('snow_ground', x, 0, z) for x in range(4) for z in range(3)], *[('snow_ground', 3, 1, z) for z in range(3)], *[(f'snow_drift[layers={n}]', x, 1, z) for z in range(3) for x, n in ((2, 5), (1, 2))])


@makes('snow_rock')
def snow_rock(k):
    """The bones of a mountain in winter: slate that splits aslant, black in its joints, snow on every ledge that holds any, and deep on top."""
    side = Paint(8, 8, 'snow_rock')
    edge, light, ridge, own = pieces(side, 'cliff', 66, 58, .24, 3.4, .75, 4.5, lean=.3, faces=5, steep=.95)
    small, light2, ridge2, own2 = pieces(side, 'again', 30, 28, .3, 3.0, .8, 3, lean=.34, faces=3, steep=.75)
    split = own(3) > .35
    side.fill(SLATE, np.clip(.46 + (own(1) - .5) * .16 + (np.maximum(light, .3) - .55) * .5 + np.where(split, (light2 - .55) * .36 + (own2(1) - .5) * .12, 0), 0, 1))
    side.lift((side.cloud(9, 'grain', octaves=4, stretch=1.8) - .5) * .07, flat=True)
    side.lift(ridge * .045 * step(edge, 1, 3), flat=True)
    worn(side, np.minimum(edge, np.where(split, small, 99) + .5), .1, .13, 3)
    side.joint(step(np.where(split, small, 99), .75, .25) * step(side.cloud(20, 'shut', octaves=2), .2, .5), .16, .7)
    gaps(side, edge, 'cliff', .5, 2.2, .4, 20)

    def ledges(at_, thick, some, key):
        """Snow on the upper edge of a piece, where that is level enough to hold it: seen from there the joint lies above, not beside."""
        smooth = np.clip(at_, 0, 12)
        for _ in range(3): smooth = (smooth + np.roll(smooth, 2, 0) + np.roll(smooth, -2, 0) + np.roll(smooth, 2, 1) + np.roll(smooth, -2, 1)) / 5
        down, across = np.roll(smooth, -3, 0) - np.roll(smooth, 3, 0), np.roll(smooth, -3, 1) - np.roll(smooth, 3, 1)
        deep = thick * (.3 + 1.1 * side.cloud(12, key, octaves=2))
        return step(at_, deep + .3, deep - .3) * step(at_, .1, .5) * step(down - 1.5 * np.abs(across), .02, .16) * step(side.cloud(30, key, 'where', octaves=3), 1 - some - .06, 1 - some + .06)
    snow = np.maximum(ledges(edge, 6.5, .72, 'great'), ledges(np.where(split, small, 99), 3.2, .5, 'less'))
    side.lift(-np.clip(side.shift(snow, .4, 1.3) - snow, 0, 1) * .09, flat=True)
    side.lay(SNOW, snow, np.clip(.72 + (side.cloud(3, 'lit', octaves=3) - .5) * .3, 0, 1), up=.6)
    up = Paint(8, 8, 'snow_rock', 'up')
    swept(up, 'over')
    k.cube('snow_rock', {'up': up, 'side': side}, {'up': (8, 8), 'side': (8, 8)})
    k.show('snow_rock', *[('snow_rock', x, y, z) for x in range(4) for z in range(3) for y in range(4) if z + y < 5], *[('snow_ground', x, 0, -1) for x in range(4)])


@makes('shore_ice')
def shore_ice(k):
    """What a river builds out from its bank in the cold: a white shelf, snow blown over it, here and there swept bare and grey as glass; from the side one sees into it."""
    p = Paint(8, 8, 'shore_ice')
    p.fill(FIRN, np.clip(.86 + (p.cloud(5, 'soft', octaves=3) - .5) * .12, 0, 1))
    bare = p.patches(.14, 44, 'bare', edge=.05, octaves=3)
    p.lay(FIRN, bare, np.clip(.56 + (p.cloud(12, 'dark', octaves=3) - .5) * .2, 0, 1))
    r = p.rng('cracks')
    for i in range(22): p.lift(p.crack(r.random() * p.w, r.random() * p.h, r.uniform(24, 90), r.random() * 360, i, width=.8, wander=.14, fork=.05) * bare * .13)
    drift = p.patches(.66, 40, 'drift', edge=.02, octaves=4) * (1 - bare)
    p.lift(-np.clip(p.shift(drift, .8, 1.3) - drift, 0, 1) * .06, flat=True)
    p.lay(SNOW, drift, np.clip(.78 + (p.cloud(3, 'lit', octaves=3) - .5) * .2, 0, 1), up=.4)
    side = Paint(8, 1, 'shore_ice', 'side')
    side.fill(FIRN, np.clip(.62 - side.y / side.h * .5 + (side.cloud(5, 'in it', octaves=3, stretch=.5) - .5) * .3, 0, 1))
    crust = step(side.y, 7 + 5 * side.cloud(10, 'crust', octaves=2)[:1], 4)
    side.lay(SNOW, crust, .72)
    side.lift(-step(np.abs(side.cloud(7, 'beds', octaves=3, stretch=.2) - .5), .03, .008) * .07 * (1 - crust), flat=True)
    k.cube('shore_ice', {'up': p, 'side': side}, {'up': (8, 8), 'side': (8, 1)})
    k.show('shore_ice', *[('shore_ice', x, 0, z) for x in range(4) for z in range(4) if x + z < 5])


# --- What stands in it --------------------------------------------------------------------------------------------------


def laden(lo: float, hi: float, much: float, sky: bool = True, **more):
    """A conifer's bunch with snow on its pads: on each a cushion, thick in the middle, blue underneath, the needles looking out below it. {@code much}: how many carry one."""
    under = needles(PINE, lo, hi, sky=sky, **more)

    def fn(g, r):
        under(g, r)
        w, h = g.w / 2, g.h / 2
        n = 8
        spots = [(w + w * .7 * q * math.cos(a), h + h * .64 * q * math.sin(a)) for a, q in zip(np.arange(n) * 2.4 + r.random() * 6, np.sqrt((np.arange(n) + .5) / n))]
        spots.sort(key=lambda c: c[1])
        for i, (x, y) in enumerate(spots):
            if r.random() > much * (1.15 - .5 * y / g.h if sky else 1): continue
            a, b = w * r.uniform(.32, .52), h * (r.uniform(.15, .23) if sky else r.uniform(.28, .42))
            lump = lambda k, dy, grow: [(x + a * grow * math.cos(v) * (1 + .12 * math.sin(3 * v + i)), y + dy + b * grow * math.sin(v) * (1 if math.sin(v) < 0 else .55 + .3 * math.sin(5 * v + i))) for v in np.linspace(0, 6.283, 22)[:-1]]
            g.poly(lump(0, .9, 1.0), g.colour(PINE, .04), solid=False)
            g.poly(lump(1, 0, 1.0), g.colour(SNOW, .34))
            g.poly(lump(2, -b * .16, .9), g.colour(SNOW, .62))
            g.poly(lump(3, -b * .34, .7), g.colour(SNOW, .86))
            for _ in range(6):                                          # needles that look out from under it
                v = r.uniform(.1, 3.0)
                tuft_(g, r, x + a * .9 * math.cos(v), y + b * .7 * abs(math.sin(v)), r.uniform(2.2, 3.4), lo + (hi - lo) * .5, PINE, 50, 60 * math.cos(v))
    return fn


@makes('snowy_leaves')
def snowy_leaves(k):
    """The branches of a spruce or a fir under a winter's snow: white from above, dark green and black from below."""
    a = Album('snowy_leaves', 64, 6, 3, (512, 256))
    of = lambda n, *t, **kw: [a.add(laden(*t, **kw)) for _ in range(n)]
    pics = {'top': of(4, .16, .5, 1.0, sky=False), 'light': of(4, .1, .54, .95), 'mid': of(4, .06, .44, .7), 'dark': of(3, .03, .36, .32), 'below': of(3, .0, .28, .05, sky=False, limbs=3)}
    a.save(k)
    needle = lambda g, r, x, y, z, v: tuft_(g, r, x, y, z, v, PINE)
    shell(k, 'snowy_leaves', lambda p, edge: thicket(p, PINE, 'long', .08, (.0, .2), size=(3.2, 4.8), count=90, clumps=3, light=(.04, .3), one=needle, edge=edge))
    crown(k, 'snowy_leaves', a, pics, w=22, h=.86, tip=15, spin=40)


def bamboo(g, r, n: int, long=(9, 13), snow: float = .3) -> None:
    """Dwarf bamboo: low, all leaves: broad blades that stand out from the ends of thin canes to both sides and bend down, dried pale along their edges, one fan before another."""
    tips = []
    for i in range(n):
        x, up = g.w * (.14 + .72 * ((i * .618 + .3) % 1)), g.h * (.78 - .56 * i / n) * r.uniform(.88, 1.06)
        tx, ty = min(g.w - 6, max(6, x + r.normal(0, 2.5))), g.h - up
        g.stalk([(x, g.h + .5), (x + (tx - x) * .3, g.h - up * .5), (tx, ty)], .7, STEM, .3)
        tips.append((tx, ty, i / n))
    for tx, ty, f in tips:                                              # the furthest first
        for j in (0, 4, 1, 3, 2):
            a, z = -165 + 37.5 * j + r.normal(0, 8), r.uniform(*long) * (1 if j in (0, 4) else .86)
            c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
            t = .16 + .34 * f + .1 * (j in (1, 2, 3)) + r.normal(0, .04)
            bend = lambda u: z * (.1 + .3 * abs(c)) * u * u
            at_ = lambda u, v: (tx + (u * c - v * s) * z, ty + (u * s + v * c) * z + bend(u))
            half = ((0, .03), (.14, .13), (.38, .19), (.66, .15), (.86, .07), (1, 0))
            g.poly([(q[0] + .4, q[1] + .8) for q in [at_(u, w) for u, w in half] + [at_(u, -w) for u, w in half][::-1]], g.colour(SASA, max(0, t - .22)), solid=False)
            for grow, tn, v in ((1.0, RIM, .12 + .8 * t), (.72, SASA, t)):
                one, two = [at_(u, w * grow) for u, w in half], [at_(u, -w * grow) for u, w in half]
                g.poly(one + [at_(0, 0)], g.colour(tn, v - (.07 if c > 0 else -.07)))
                g.poly(two + [at_(0, 0)], g.colour(tn, v + (.07 if c > 0 else -.07)))
        if r.random() < snow:                                           # what lies on the fan
            z = r.uniform(3, 5)
            blob = lambda k, dy, h_: [(tx + z * k * math.cos(v), ty + dy + z * h_ * math.sin(v) * (1 if math.sin(v) < 0 else .5)) for v in np.linspace(0, 6.283, 16)[:-1]]
            g.poly(blob(1.25, .2, .5), g.colour(SNOW, .42))
            g.poly(blob(1.05, -.3, .42), g.colour(SNOW, .84))


@makes('dwarf_bamboo')
def dwarf_bamboo(k):
    """What is still green in the north under the snow: it looks out of it knee high, in patches."""
    looks = []
    for n in range(4):
        s = Thin(f'dwarf_bamboo_{n}')
        r = np.random.default_rng(seed_of('dwarf_bamboo', n))
        tall, wide = ((13, 19), (10.6, 18), (14.6, 19), (8, 18))[n]
        for i, a in enumerate((20, 81, 142)):
            sheet(s, upright(8 + r.uniform(-1.6, 1.6), 8 + r.uniform(-1.6, 1.6), wide, 0, tall - .8 * i, a + (0, 8, 4, -5)[n]), lambda g, r_, n=n: bamboo(g, r_, (7, 6, 8, 5)[n], ((9, 13), (9, 13), (10, 14), (8, 11))[n]), 'canes', i, both=True)
        looks.append(s)
    apart(looks)
    for n, s in enumerate(looks): k.solid(f'dwarf_bamboo_{n}', s)
    k.shape('dwarf_bamboo', [])
    k.state('dwarf_bamboo', {'': [f'dwarf_bamboo_{n}' for n in (0, 1, 2, 3, 1)]})
    icon(k, 'dwarf_bamboo', lambda g, r: bamboo(g, r, 4, (11, 15)))
    k.show('dwarf_bamboo', *[('dwarf_bamboo[facing=%s]' % ('north', 'east', 'south', 'west')[(x * 3 + z) % 4], x, 0, z) for x in range(4) for z in range(3)], *[('snow_ground', x, -1, z) for x in range(4) for z in range(3)])
