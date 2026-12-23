"""The open country between the towns, after the end of the world: ash and burnt earth, dried mud, grass gone to seed, broken reeds, dead bushes, and
the grey wood of dead trees, whole or burnt, trunk and branch.

They cover whole landscapes, so they are cheap: the ground is plain cubes with sheets that run on over eight blocks, a plant is a few sheets that stand
crossed ({@link apart} sees to it that no two of them ever lie in one plane), a branch a bent tube that meets its neighbour's edge to edge.
"""
from __future__ import annotations

import itertools
import math

import numpy as np

from ..solid import num
from ..surface import SS, Paint, Tone, seed_of, step
from . import FACINGS, makes
from .nature import BROWN, EARTH, FINE, Growth, Thin, earth, fibres, flat, fringe, ground, icon, pebbles, plates, ragged, ring, save_kit, sheet, sward, tuft, turned, upright

# As the towns' greens and greys, a little drier: nothing here is black, and nothing is white.
ASH = Tone('#4d4a46', '#66635e', '#817d77', '#99958e', '#aca8a0', '#beb9b1')
CINDER = Tone('#24211f', '#35312e', '#4a4541', '#625c56')
BURNT = Tone('#25211d', '#352f2a', '#474039', '#5a5148', '#6e645a', '#857a6e')
CLAY = Tone('#4c463b', '#665f52', '#817868', '#988f7e', '#aaa190', '#b9b09f')
HAY = Tone('#424332', '#595a45', '#74735b', '#8f8c72', '#a9a48a', '#bfb9a0')
SEED = Tone('#574f40', '#706653', '#8a7f69', '#a49981', '#bab098')
REED = Tone('#38322a', '#50473b', '#6a5f50', '#857969', '#9d9281')
TWIGGY = Tone('#3c3830', '#575146', '#736c5e', '#8f8776', '#a79f8d')
DEADWOOD = Tone('#3d3a34', '#58544c', '#767067', '#928c80', '#aba598', '#bfb9ac')
CHARRED = Tone('#1d1b1a', '#2a2725', '#393533', '#4b4643', '#605a56', '#78716b')
EMBER = Tone('#3a261b', '#553524', '#6f472f')


# --- Ground ------------------------------------------------------------------------------------------------------------


def drifts(p: Paint, key: str, t: float = .56) -> None:
    """Ash as the wind left it: long low swells, each a little lighter on the side it looks up to, and fine ripples across them where it lies deep."""
    h = p.cloud(52, key, 'swell', octaves=3, stretch=.55) * 9 + p.cloud(17, key, 'low', octaves=3, stretch=.6) * 2.2
    p.fill(ASH, np.clip(t + (p.cloud(70, key, 'broad', octaves=2) - .5) * .2, 0, 1))
    p.lift(np.clip((h - p.shift(h, 1.6, 2.4)) * .075, -.06, .045), flat=True)
    bend = p.cloud(30, key, 'bend', octaves=3) * 11
    rip = np.sin((p.y * round(p.h / 5.8) / p.h) * 2 * math.pi + bend)
    deep = step(p.cloud(40, key, 'deep', octaves=2), .5, .78)
    p.lift(rip * .021 * deep, flat=True).raise_(rip * .25 * deep)
    p.lift((p.cloud(1.7, key, 'fine', octaves=2) - .5) * .045, flat=True)


@makes('ash_ground')
def ash_ground(k):
    """Ash, knee deep over everything: soft swells, a cinder here and there."""
    p = Paint(8, 8, 'ash_ground')
    drifts(p, 'top')
    some = step(p.cloud(26, 'where', octaves=3), .45, .85)
    p.lay(BURNT, p.patches(.05, 20, 'thin', edge=.16, octaves=4) * .42, .62)
    pebbles(p, 'cinders', 260, (.5, 1.4), CINDER, (.45, 1), .08, where=some)
    pebbles(p, 'clinker', 30, (1.6, 2.9), CINDER, (.4, .9), .12, where=some)
    side = Paint(8, 4, 'ash_ground', 'side')
    side.fill(ASH, np.clip(.72 + (side.cloud(60, 'broad', octaves=3) - .5) * .16, 0, 1))
    beds = side.cloud(11, 'beds', octaves=4, stretch=.13)
    side.lift((beds - .5) * .1, flat=True)
    side.lift(-step(np.abs(beds - .52), .045, .01) * .05)
    side.lift((side.cloud(1.8, 'fine', octaves=2) - .5) * .05, flat=True)
    side.lift(.03, flat=True)
    side.lay(BURNT, side.patches(.05, 16, 'soot', edge=.12, octaves=4) * .4, .7)
    pebbles(side, 'cinders', 120, (.6, 1.6), CINDER, (.7, 1), .06, where=step(side.cloud(22, 'where', octaves=3), .55, .9))
    k.cube('ash_ground', {'up': p, 'side': side}, {'up': (8, 8), 'side': (8, 4)})


@makes('burnt_soil')
def burnt_soil(k):
    """Earth that has burnt: dark and dry, ash in its hollows, bits of charcoal."""
    def scorched(p: Paint, t: float = .5, wide: float = .4):
        earth(p, tn=BURNT, t=t, wide=wide)
        low = p.patches(.2, 17, 'ash', edge=.2, octaves=5)
        p.lay(ASH, low * .62, np.clip(.4 + (p.cloud(3, 'ashy', octaves=3) - .5) * .5, 0, 1))

    def coal(p: Paint, many: float):
        pebbles(p, 'grit', int(400 * many), (.4, .9), ASH, (0, .4), .06)
        pebbles(p, 'crumbs', int(330 * many), (.7, 1.7), CINDER, (.1, .7), .09)
        r = p.rng('sticks')                                             # charred sticks, checked across
        some = [(r.random() * p.w, r.random() * p.h, r.random() * 3.14, r.uniform(2.5, 6), r.uniform(.8, 1.5)) for _ in range(int(80 * many))]
        for i, f in enumerate((.12, .5)):
            m = p.draw(lambda d, to: [d.line([to(x - math.cos(a) * z, y - math.sin(a) * z), to(x + math.cos(a) * z, y + math.sin(a) * z)], fill=255, width=round(w * SS * 1.5)) for x, y, a, z, w in some[i::2]])
            p.lift(-np.clip(p.shift(m, .5, .9) - m, 0, 1) * .12)
            p.lay(CHARRED, m, f)
            p.lift(np.clip(m - p.shift(m, .4, .6), 0, 1) * .1)
    p = Paint(8, 8, 'burnt_soil')
    scorched(p)
    coal(p, 1)
    side = Paint(8, 4, 'burnt_soil', 'side')
    scorched(side, .74, .24)
    side.lift(.05, flat=True)
    side.lift((side.cloud(20, 'layers', octaves=3, stretch=.2) - .5) * .1, flat=True)
    pebbles(side, 'in it', 200, (.7, 1.9), t=(.1, .7))
    pebbles(side, 'coal', 90, (.7, 1.7), CINDER, (.3, .9), .07)
    fibres(side, 'roots', 60, tn=CHARRED, t=(.2, .5), down=.5)

    def crumbs_(q):
        scorched(q)
        a, b = ragged(q, (.3, 7))
        r = q.rng('bits')
        far = q.h - 24 - np.argmin(np.abs(a[:, ::SS]), 0) / SS
        some = [(x, q.h - 24 - max(0, far[int(x)] + r.uniform(-1, 3.6)), r.uniform(.35, 1.1)) for x in r.random(170) * q.w]
        bits = q.draw(lambda d, to: [d.ellipse([*to(x - z, y - z * .8), *to(x + z, y + z * .8)], fill=255) for x, y, z in some])
        q.lift(np.clip(bits - q.shift(bits, .4, .5), 0, 1) * .08)
        coal(q, .1)
        q.cut(1 - np.maximum(step(np.minimum(a, b), 0, .5), bits))

    def lumps(q):
        """What crumbles over the edge of a bank."""
        from .nature import LINE
        scorched(q)
        r = q.rng('lumps')
        some = [(r.random() * q.w, LINE + abs(r.normal(0, 1.9)) - .6, r.uniform(.6, 2.0)) for _ in range(170)]
        bits = q.draw(lambda d, to: [d.ellipse([*to(x - z, y - z * .7), *to(x + z, y + z * .7)], fill=255) for x, y, z in some])
        q.lift(np.clip(bits - q.shift(bits, .4, .6), 0, 1) * .1)
        q.cut(1 - np.maximum(bits, step(q.y, LINE - .5, LINE) * step(q.y - 5 * q.cloud(7, 'low', octaves=4), LINE + 1, LINE)))
    names = ground(k, 'burnt_soil', p, side, None, fringe(k, 'burnt_soil', crumbs_, lumps), [None], {})
    k.state('burnt_soil', {'': names[0]}, False)
    k.json('models/item/burnt_soil.json', {'parent': f'{k.ns}:block/{names[0]}'})
    k.show('burnt_soil', *[('burnt_soil', x, y, z) for x in range(3) for z in range(3) for y in range(2) if x + z < 4 - y], *[('ash_ground', x, 0, z) for x in range(4) for z in range(4) if x + z >= 4])


@makes('cracked_mud')
def cracked_mud(k):
    """Mud that dried out: plates a hand to a stride wide that shrank apart, their edges curled up; the bigger ones about to break again."""
    def grain(p: Paint, t: float):
        p.fill(CLAY, np.clip(t + (p.cloud(60, 'broad', octaves=3) - .5) * .3 + (p.cloud(5, 'mott', octaves=4) - .5) * .22, 0, 1))
        p.lift((p.cloud(1.6, 'fine', octaves=2) - .5) * .04, flat=True)
    p = Paint(8, 8, 'cracked_mud')
    grain(p, .64)
    bend = lambda key, by, cell=16: (p.cloud(cell, 'bend', key, octaves=4) - .5) * by
    # It broke twice: into plates a block wide, and half of those again.
    edge, own = plates(p, 34, 34, bend('x', 7), bend('y', 7), 'plates')
    half, mine = plates(p, 19, 19, bend('u', 5, 10), bend('v', 5, 10), 'again')
    again = own > .42
    p.lift((own - .5) * .07 + np.where(again, (mine - .5) * .07, 0), flat=True)
    gap = .045 + .075 * p.cloud(24, 'gape', octaves=3)
    near = np.minimum(edge * 34, np.where(again, half * 19 + 1.1, 99)) / 34 # how far it is to the next crack
    # A dish each: the rim that looks to the light is the lighter one, what lies behind the other in its shade.
    rim = step(near, .24, .05)
    p.lift(np.clip((p.shift(rim, 1.2, 1.4) - rim) * .085, -.05, .05), flat=True).raise_(rim * .6)
    small, _ = plates(p, 9, 9, bend('s', 6, 9), bend('t', 6, 9), 'small')
    p.joint(step(small, .09, .02) * step(p.cloud(34, 'breaking', octaves=2), .55, .66) * step(near, .06, .14), .07, .3)
    open_ = step(near, gap, gap - .035)
    p.lay(EARTH, open_ * .9, .62)
    p.raise_(-open_ * 1.6)
    p.lift(-np.clip(p.shift(1 - open_, .6, .9) - (1 - open_), 0, 1) * open_ * .07, flat=True)
    side = Paint(8, 4, 'cracked_mud', 'side')
    grain(side, .74)
    side.lift(.035, flat=True)
    beds = side.cloud(9, 'beds', octaves=4, stretch=.16)
    side.lift((beds - .5) * .09, flat=True)
    r = side.rng('down')
    for i in range(26):                                                 # the cracks go down into it
        side.joint(side.crack(r.random() * side.w, r.integers(0, 4) * 32 + r.uniform(-1, 3), r.uniform(7, 24), 90 + r.normal(0, 9), i, width=r.uniform(.8, 1.5), wander=.24, fork=.06), .16, .7)
    k.cube('cracked_mud', {'up': p, 'side': side}, {'up': (8, 8), 'side': (8, 4)})


# --- What grows, or grew -----------------------------------------------------------------------------------------------


def apart(looks: list[Thin], reach: int = 2) -> None:
    """Refuses plants of which two that stand near each other could have sheets in one plane, whichever of the {@code looks} they are and however they are
    turned: a field of them would flicker."""
    turn = lambda v, k: np.array([(v[0], v[1], v[2]), (-v[2], v[1], v[0]), (-v[0], v[1], -v[2]), (v[2], v[1], -v[0])][k])
    about = np.array((8, 0, 8.))

    def turned_(pa, k, by=(0, 0, 0)):
        from dataclasses import replace
        return replace(pa, p=turn(pa.p - about, k) + about + by, u=turn(pa.u, k), v=turn(pa.v, k), n=turn(pa.n, k))
    for i, a in enumerate(looks):
        for (j, b), k, x, z in itertools.product(enumerate(looks), range(4), range(-reach, reach + 1), range(-reach, reach + 1)):
            if not (x or z): continue
            for pb in b.patches:
                pb = turned_(pb, k, (16 * x, 0, 16 * z))
                for pa in a.patches:
                    if pa.n @ pb.n > .999 and abs(pa.n @ (pb.p - pa.p)) < .12 and a._overlap(pa, pb) > .01:
                        raise ValueError(f'{a.name}: {pa.name} lies in one plane with {pb.name} of {b.name} turned {90 * k}, {x} and {z} blocks away')


def field(g: Growth, r, n: int, tn: Tone, high=(.6, .97), foot: float = .44, straw: float = .3, width: float = .95, t=(.02, .72), lean: float = .1) -> None:
    """Grass as it stands in a field: blades from all along the foot, nearly upright, thin, their tips bent over."""
    for i in range(n):
        f = i / n
        x = g.w * (.5 + foot * (2 * ((i * .618) % 1) - 1)) + r.normal(0, .5)
        h = g.h * r.uniform(*high) * (1 - .12 * f)
        tx = min(g.w - .6, max(.6, x + r.normal(0, lean) * h))
        g.blade(x, g.h + .4, tx, g.h - h, width * r.uniform(.8, 1.2), SEED if r.random() < straw * .4 else HAY if r.random() < .8 else tn, t[0] + .1 * f, t[0] + (t[1] - t[0]) * (.55 + .45 * f) + r.normal(0, .05), r.uniform(.05, .8))


def ear(g: Growth, r, x: float, top: float, long: float, way: float, bend: float = 0) -> None:
    """A stalk with its seed head: a loose spike of grains that nods to one side."""
    tx = min(g.w - 2.5, max(2.5, x + bend))
    g.stalk([(x, g.h), (x + (tx - x) * .3, g.h * .55 + top * .45), (tx, top + long * .6)], .42, HAY, .5)
    n = max(5, round(long * 1.3))
    for i in range(n):
        f = i / (n - 1)
        a, b = tx + way * 1.9 * f ** 2, top + long * (1 - f) + 1.0 * f ** 3
        w = .3 + .8 * math.sin(math.pi * min(1, .15 + .85 * f)) ** .8
        side = (-1, 1)[i % 2]
        g.stalk([(a, b), (a + side * w + way * .4 * f, b - 1.4)], .3, SEED, .42 + .32 * f + .1 * side * way + r.normal(0, .07))
        g.dot(a, b, .34, SEED, .34 + .3 * f)


def two_high(k, id: str, looks: list[Thin]) -> None:
    """A plant two blocks high: all of it is the lower half's model, one of the looks and turned at random by the place; the upper half has none."""
    for n, s in enumerate(looks): k.solid(f'{id}_{n}', s)
    k.json(f'models/block/{id}_top.json', {'textures': {'particle': f'{k.ns}:block/{id}_0'}, 'elements': []})
    k.raw_state(id, {'variants': {'half=lower': [k._variant(f'{id}_{n}', y) for n in range(len(looks)) for y in FACINGS.values()], 'half=upper': k._variant(f'{id}_top')}})


@makes('tall_dry_grass')
def tall_dry_grass(k):
    """Grass gone to seed, as high as a man: what whole fields are of. Two or three sheets, so that a field stays cheap."""
    looks = []
    for n in range(4):
        s = Thin(f'tall_dry_grass_{n}')
        r = np.random.default_rng(seed_of('tall_dry_grass', n))
        tall = (30.2, 27, 31, 24.4)[n]
        for i, a in enumerate((21, 82, 143)):
            def fn(g, r_, i=i, n=n):
                field(g, r_, 40, GRASS_, high=(.42, .88))
                for j in range((5, 4, 6, 3)[n]):
                    x = g.w * (.12 + .76 * ((j + .5) / (5, 4, 6, 3)[n])) + r_.normal(0, 1.6)
                    ear(g, r_, x, g.h * r_.uniform(.01, .26), r_.uniform(6, 10), r_.choice((-1, 1)), r_.normal(0, 3))
                field(g, r_, 16, GRASS_, high=(.2, .5), t=(.1, .62), lean=.2)
            sheet(s, upright(8 + r.uniform(-2.4, 2.4), 8 + r.uniform(-2.4, 2.4), 20.5, 0, tall - 2.2 * (i == 1), a + (0, 3, -4, 6)[n]), fn, 'stand', i, both=True)
        looks.append(s)
    apart(looks)
    two_high(k, 'tall_dry_grass', looks)
    icon(k, 'tall_dry_grass', lambda g, r: (field(g, r, 26, GRASS_, high=(.4, .8), foot=.24, width=1.3, lean=.22), [ear(g, r, 9 + 3.6 * j, 1.5 + 3 * (j % 2), 9, (-1, 1)[j > 1], (j - 1.5) * 4) for j in range(4)]))
    k.show('tall_dry_grass', *[(f'tall_dry_grass[half=lower]', x, 0, z) for x in range(4) for z in range(3)], *[('town_turf', x, -1, z) for x in range(4) for z in range(3)])
    k.show('tall_dry_grass one', ('tall_dry_grass[half=lower]', 0, 0, 0), ('town_turf', 0, -1, 0))


GRASS_ = Tone('#363c28', '#4a5138', '#646a4b', '#7f8361', '#9b9c79', '#b5b392', of='straw')      # the little green that is left in it


@makes('dry_grass')
def dry_grass(k):
    """The same knee high: 0 and 1 tufts, 2 with a few ears, 3 low and trodden."""
    looks = []
    for n in range(4):
        s = Thin(f'dry_grass_{n}')
        r = np.random.default_rng(seed_of('dry_grass', n))
        tall, wide = ((13.4, 18), (11, 17), (14.6, 17), (7.2, 18))[n]
        for i, a in enumerate((24, 84, 146) if n != 3 else (31, 112)):
            def fn(g, r_, n=n):
                if n < 2: tuft(g, r_, 30, HAY, .95, straw=.22, spread=.5, foot=.3, low=.4, t=(.04, .72)), field(g, r_, 7, GRASS_, high=(.4, .75), foot=.24, lean=.3)
                elif n == 2:
                    field(g, r_, 26, GRASS_, high=(.3, .7), foot=.34, lean=.22)
                    for j in range(4): ear(g, r_, g.w * (.2 + .2 * j) + r_.normal(0, 1.4), g.h * r_.uniform(.02, .24), r_.uniform(5.5, 8), r_.choice((-1, 1)), r_.normal(0, 3))
                else: tuft(g, r_, 26, HAY, 1.0, straw=.3, spread=.5, foot=.36, low=.45, droop=1.8, t=(.1, .7))
            sheet(s, upright(8 + r.uniform(-1.8, 1.8), 8 + r.uniform(-1.8, 1.8), wide, 0, tall - (i == 1), a + (0, 7, 3, 0)[n]), fn, 'stand', i, both=True)
        looks.append(s)
    apart(looks)
    for n, s in enumerate(looks): k.solid(f'dry_grass_{n}', s)
    k.shape('dry_grass', [])
    k.state('dry_grass', {'': [f'dry_grass_{n}' for n in (0, 1, 0, 2, 1, 3, 2)]})
    icon(k, 'dry_grass', lambda g, r: tuft(g, r, 21, HAY, 1.6, straw=.2, spread=.48, foot=.18, t=(.1, .78)))
    k.show('dry_grass', *[('dry_grass[facing=%s]' % ('north', 'east', 'south', 'west')[(x * 3 + z) % 4], x, 0, z) for x in range(4) for z in range(3)], *[('town_turf', x, -1, z) for x in range(4) for z in range(3)])


@makes('dead_reeds')
def dead_reeds(k):
    """Reeds that died standing: brown canes, half of them snapped with their heads hanging, a few dry leaves, what is left of a plume or two."""
    def canes(g, r, n: int):
        for i in range(n):
            x = g.w * (.12 + .76 * ((i * .618 + .2) % 1)) + r.normal(0, .8)
            high, lean, w, t = g.h * r.uniform(.5, .97), r.normal(0, .07), r.uniform(.8, 1.25), .3 + .4 * i / n + r.normal(0, .05)
            snapped = i % 5 in (1, 3)
            up = high * (r.uniform(.4, .72) if snapped else 1)
            tx = x + lean * up
            pts = [(x, g.h), (x + lean * up * .4 + r.normal(0, .3), g.h - up * .5), (tx, g.h - up)]
            g.stalk(pts, w, REED, t)
            for f in (.22, .45, .68, .88):                                  # its joints
                if f * high < up: g.stalk([(x + lean * f * high - w * .5, g.h - f * high), (x + lean * f * high + w * .5, g.h - f * high)], .45, REED, t - .25)
            if snapped:                                                 # the rest hangs from the break, or is gone
                way, left = r.choice((-1, 1)), min(high - up, g.h * .4) * r.uniform(.6, 1)
                a = r.uniform(.35, 1.1)
                if i % 5 == 1: g.stalk([(tx, g.h - up), (min(g.w - 1, max(1, tx + way * left * math.cos(a))), g.h - up + left * math.sin(a))], w * .8, REED, t + .06)
                else: g.stalk([(tx, g.h - up), (tx + way * .7, g.h - up - 1.8)], .5, REED, t + .2)
            elif i % 4 == 0:                                            # a worn plume
                for j in range(9):
                    f = j / 8
                    g.blade(tx, g.h - up + 5 * (1 - f), tx + r.uniform(.8, 3.6) * (1, -.6)[j % 4 == 0], g.h - up + 5 * (1 - f) - r.uniform(1.4, 3.4), .6, SEED, .1, .3 + .25 * f)
            for _ in range(2 if i % 2 else 1):                          # a leaf that hangs
                f, way = r.uniform(.25, .8), r.choice((-1, 1))
                y, z = g.h - up * f, r.uniform(4, 9)
                g.blade(x + lean * up * f, y, min(g.w - .5, max(.5, x + lean * up * f + way * z * .7)), y + z * r.uniform(-.2, .6), .95, REED if r.random() < .6 else HAY, .25, .62 + r.normal(0, .06), .9)
    looks = []
    for n in range(3):
        s = Thin(f'dead_reeds_{n}')
        r = np.random.default_rng(seed_of('dead_reeds', n))
        for i, a in enumerate((18, 80, 141)):
            sheet(s, upright(8 + r.uniform(-1.8, 1.8), 8 + r.uniform(-1.8, 1.8), 20.5, 0, (30, 26, 28)[n] - 2 * i, a + 4 * n), lambda g, r_, n=n: canes(g, r_, (10, 8, 9)[n]), 'canes', i, both=True)
        looks.append(s)
    apart(looks)
    two_high(k, 'dead_reeds', looks)
    icon(k, 'dead_reeds', lambda g, r: canes(g, r, 6))
    k.show('dead_reeds', *[('dead_reeds[half=lower]', x, 0, z) for x in range(3) for z in range(2)], *[('cracked_mud', x, -1, z) for x in range(3) for z in range(2)])


def twig(g: Growth, r, x: float, y: float, a: float, long: float, width: float, tn: Tone = TWIGGY, t: float = .5, depth: int = 3, up: float = .12, fork: float = 32) -> None:
    """A dry branch and all that goes off it, each time shorter and thinner; {@code a} degrees (-90 is up), {@code up}: how much it seeks the light."""
    pts, n = [(x, y)], max(2, round(long / 2.6))
    for i in range(n):
        a += r.normal(0, 9) + (-90 - a) * up
        x, y = x + math.cos(math.radians(a)) * long / n, y + math.sin(math.radians(a)) * long / n
        pts.append((x, y))
        if depth and i and r.random() < .55: twig(g, r, x, y, a + r.choice((-1, 1)) * r.uniform(24, 58), long * r.uniform(.4, .62), width * .62, tn, t + .06, depth - 1, up, fork)
    if depth:
        for side in (-1, 1): twig(g, r, x, y, a + side * r.uniform(.35, 1) * fork, long * r.uniform(.5, .72), width * .68, tn, t + .05, depth - 1, up, fork)
    g.stalk(pts, max(.34, width), tn, t + r.normal(0, .05))


@makes('dry_bush')
def dry_bush(k):
    """A shrub that died years ago: bare grey twigs that fork from one foot."""
    looks = []
    for n in range(2):
        s = Thin(f'dry_bush_{n}')
        r = np.random.default_rng(seed_of('dry_bush', n))

        def fn(g, r_, low=False):
            for i in range(3 if low else 4):
                a = -90 + ((i + .5) / (3 if low else 4) - .5) * (150 if low else 118) + r_.normal(0, 7)
                twig(g, r_, g.w * .5 + (i - 1.5) * .7, g.h, a, g.h * (.5 if low else .46), 1.15, t=.3 + .1 * (i % 3), up=.05, fork=36)
        for i, a in enumerate((15, 75, 135)):
            sheet(s, upright(8 + r.uniform(-.7, .7), 8 + r.uniform(-.7, .7), 18, 0, (13.6, 11.2)[n] - i * .7, a + 9 * n), fn, 'twigs', i, both=True)
        for i in range(2 + n):                                          # lower ones that lean out
            sheet(s, upright(8, 8, 14, 0, 7, 40 + 360 / (2 + n) * i, lean=6, out=.8), lambda g, r_: fn(g, r_, True), 'low', i, both=True)
        looks.append(s)
    apart(looks)
    for n, s in enumerate(looks): k.solid(f'dry_bush_{n}', s)
    k.shape('dry_bush', [])
    k.state('dry_bush', {'': ['dry_bush_0', 'dry_bush_1']})
    icon(k, 'dry_bush', lambda g, r: [twig(g, r, 16 + (i - 1.5) * .8, 31.5, -90 + (i - 1.5) * 32, 14, 1.7, t=.4 + .08 * (i % 2), up=.04) for i in range(4)])
    k.show('dry_bush', *[('dry_bush[facing=%s]' % f, 2 * x, 0, 0) for x, f in enumerate(('north', 'east'))], *[('town_soil', x, -1, 0) for x in range(3)])


# --- What lies ---------------------------------------------------------------------------------------------------------


@makes('ash_cover')
def ash_cover(k):
    """A thin fall of ash on whatever there is: a flat sheet with a ragged edge and a little more of it on top; two beside each other run together."""
    def heap(p: Paint, key, x0: float = 0, y0: float = 0, rx: float = 14.5, ry: float = 14.5) -> np.ndarray:
        """How deep it lies: 1 in the middle, 0 at its edge."""
        d = np.hypot((p.x + x0 - 16) / rx, (p.y + y0 - 16) / ry)
        return np.clip(1.16 - d - (p.cloud(9, 'edge', key, octaves=4, rough=.6) - .5) * .7, 0, 1)

    def paint(p: Paint, h: np.ndarray, key, t: float = .62):
        p.fill(ASH, np.clip(t + (p.cloud(12, 'light', key, octaves=3) - .5) * .3, 0, 1))
        p.lift(np.clip((h - p.shift(h, 1.2, 1.6)) * .5, -.06, .05), flat=True)
        p.lift(-step(h, .3, .12) * .04, flat=True)
        pebbles(p, f'cinders {key}', 10, (.5, 1.2), CINDER, (.5, 1), .06)
    for n in range(3):
        s = Thin(f'ash_cover_{n}')

        def layer(level: float, n=n):
            def on(p):
                h = heap(p, n)
                paint(p, h, n, .6 + .12 * (level > .2))
                p.cut(1 - step(h, level + .1, level + .14))
            return on
        s.quad(flat(0, 0, 16, 16, .51), 'growth', layer(0), shade=False, name='low')
        s.quad(flat(0, 0, 16, 16, 1.02), 'growth', layer(.42), shade=False, name='high')

        def bridge(p, n=n):                                             # what fills the gap to the next one
            u, v = p.x, p.y
            p.x, p.y = p.x / p.w * 32, p.y / p.h * 32
            h = heap(p, ('bridge', n), rx=16, ry=16)
            p.x, p.y = u, v
            paint(p, h, 'b')
            p.cut(1 - step(h, .1, .14))
        with s.only(east=True): s.quad(flat(7, -1.2, 25, 17.2, .29), 'growth', bridge, shade=False, name='east')
        with s.only(south=True): s.quad(flat(-1.2, 7, 17.2, 25, .25), 'growth', bridge, shade=False, name='south')
        with s.only(east=True, south=True): s.quad(flat(8, 8, 24, 24, .21), 'growth', bridge, shade=False, name='corner')
        k.solid(f'ash_cover_{n}', s)
    k.shape('ash_cover', [])
    k.state('ash_cover', {'': [f'ash_cover_{n}' for n in range(3)]})
    p = Paint(1, 1, 'icon', 'ash', wrap=False)
    h = heap(p, 'icon'); paint(p, h, 'icon'); p.cut(1 - step(h, .1, .14))
    k.picture('textures/item/ash_cover.png', p); k.flat_item('ash_cover', 'item/ash_cover')
    k.show('ash_cover', *[('ash_cover[facing=north]', x, 0, z) for x in range(3) for z in range(3) if x + z < 4], *[('burnt_soil', x, -1, z) for x in range(3) for z in range(3)])


@makes('twigs')
def twigs(k):
    """Fallen branches, flat on the ground: one sheet."""
    def fn(g, r):
        for i in range(r.integers(3, 5)):
            a, z = r.random() * 360, r.uniform(9, 17)
            x, y = g.w * .5 + r.normal(0, 5) - math.cos(math.radians(a)) * z * .5, g.h * .5 + r.normal(0, 5) - math.sin(math.radians(a)) * z * .5
            twig(g, r, min(28, max(4, x)), min(28, max(4, y)), a, z * .62, r.uniform(1.0, 1.7), (TWIGGY, BROWN)[i % 3 == 2], .3 + .12 * (i % 3), 1, up=0)
        for _ in range(5):                                              # broken bits
            x, y, a, z = r.uniform(4, 28), r.uniform(4, 28), r.random() * 6.28, r.uniform(1, 2.6)
            g.stalk([(x - math.cos(a) * z, y - math.sin(a) * z), (x + math.cos(a) * z, y + math.sin(a) * z)], .7, TWIGGY, r.uniform(.2, .6))
    for n in range(3):
        s = Thin(f'twigs_{n}')
        sheet(s, flat(0, 0, 16, 16, .98), fn, 'lie', n)
        k.solid(f'twigs_{n}', s)
    k.shape('twigs', [])
    k.state('twigs', {'': [f'twigs_{n}' for n in range(3)]})
    icon(k, 'twigs', lambda g, r: [twig(g, r, x, y, a, 15, 1.9, t=.4, depth=1, up=0) for x, y, a in ((5, 25, -38), (27, 27, -140), (6, 9, 12))])
    k.show('twigs', *[('twigs[facing=%s]' % ('north', 'east', 'south', 'west')[(x + 2 * z) % 4], x, 0, z) for x in range(3) for z in range(2)], *[('town_soil', x, -1, z) for x in range(3) for z in range(2)])
