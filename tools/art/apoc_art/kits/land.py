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
from .nature import BROWN, EARTH, FINE, TWIG, Growth, Thin, bark, earth, fibres, flat, fringe, ground, icon, pebbles, plates, ragged, ring, save_kit, sheet, sward, tuft, turned, upright

# As the towns' greens and greys, a little drier: nothing here is black, and nothing is white.
ASH = Tone('#4d4a46', '#66635e', '#817d77', '#99958e', '#aca8a0', '#beb9b1')
CINDER = Tone('#24211f', '#35312e', '#4a4541', '#625c56')
BURNT = Tone('#25211d', '#352f2a', '#474039', '#5a5148', '#6e645a', '#857a6e')
CLAY = Tone('#4c463b', '#665f52', '#817868', '#988f7e', '#aaa190', '#b9b09f')
HAY = Tone('#454634', '#5e5f48', '#7b7a60', '#979479', '#b1ac92', '#c6c0a7')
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
                    tuft(g, r_, 26, GRASS_, .95, straw=.3, spread=.48, foot=.24, low=.4, high=.76, t=(.06, .74))
                    for j in range(4): ear(g, r_, g.w * (.35 + .1 * j) + r_.normal(0, .8), g.h * r_.uniform(.02, .24), r_.uniform(5, 7.5), (-1, 1)[j > 1], (j - 1.5) * 4.4 + r_.normal(0, 1.5))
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
        s.quad(flat(0, 0, 16, 16, .5), 'growth', layer(0), shade=False, name='low')
        s.quad(flat(0, 0, 16, 16, 1.02), 'growth', layer(.42), shade=False, name='high')

        def bridge(p, n=n):                                             # what fills the gap to the next one
            u, v = p.x, p.y
            p.x, p.y = p.x / p.w * 32, p.y / p.h * 32
            h = heap(p, ('bridge', n), rx=16, ry=16)
            p.x, p.y = u, v
            paint(p, h, 'b')
            p.cut(1 - step(h, .1, .14))
        with s.only(east=True): s.quad(flat(8.1, .3, 23.9, 15.7, .4), 'growth', bridge, shade=False, name='east')
        with s.only(south=True): s.quad(flat(.3, 8.1, 15.7, 23.9, .35), 'growth', bridge, shade=False, name='south')
        with s.only(east=True, south=True): s.quad(flat(8.1, 8.1, 23.9, 23.9, .3), 'growth', bridge, shade=False, name='corner')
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
        sheet(s, flat(0, 0, 16, 16, 1.02), fn, 'lie', n)
        k.solid(f'twigs_{n}', s)
    k.shape('twigs', [])
    k.state('twigs', {'': [f'twigs_{n}' for n in range(3)]})
    icon(k, 'twigs', lambda g, r: [twig(g, r, x, y, a, 15, 1.9, t=.4, depth=1, up=0) for x, y, a in ((5, 25, -38), (27, 27, -140), (6, 9, 12))])
    k.show('twigs', *[('twigs[facing=%s]' % ('north', 'east', 'south', 'west')[(x + 2 * z) % 4], x, 0, z) for x in range(3) for z in range(2)], *[('town_soil', x, -1, z) for x in range(3) for z in range(2)])


# --- Dead trees --------------------------------------------------------------------------------------------------------


def grey_wood(p: Paint) -> None:
    """Wood that has stood bare for years: silver grey, its grain long and a little twisted, split along it by drying, darker where a limb was. The grain runs down
    the sheet, which wraps."""
    u = p.res / 32
    lean = (p.cloud(19 * u, 'twist', octaves=3, stretch=2) - .5) * 7 * u
    along = p.cloud(2.6 * u, 'grain', octaves=3, stretch=11)[np.arange(p.H)[:, None], (((p.x + lean) % p.w) * SS).astype(int) % p.W] - .5
    p.fill(DEADWOOD, np.clip(.6 + along * .34 + (p.cloud(26 * u, 'broad', octaves=3, stretch=2.4) - .5) * .4 + (p.cloud(1.6 * u, 'fine', octaves=2, stretch=3) - .5) * .12, 0, 1))
    p.lay(BROWN, p.patches(.1, 15 * u, 'brown', edge=.2, octaves=4) * .34, .5)
    r = p.rng('splits')
    for i in range(round(p.w * p.h / 230 / u / u)):
        c = p.crack(r.random() * p.w, r.random() * p.h, r.uniform(9, 30) * u, 90 + r.normal(0, 3), i, width=r.uniform(.6, 1.3) * u ** .5, wander=.05, fork=0)
        p.lift(-c * r.uniform(.12, .24)).lift(p.shift(c, 1.1 * u ** .5, 0) * .035, flat=True)
    for i in range(round(p.w * p.h / 2600 / u / u)):                    # where limbs were
        a, b, z = r.random() * p.w, r.random() * p.h, r.uniform(1.6, 2.7) * u
        dx, dy = (p.x - a + p.w / 2) % p.w - p.w / 2, (p.y - b + p.h / 2) % p.h - p.h / 2
        d = np.hypot(dx / z, dy / z / 1.6)
        p.lift(-step(d, 1, .5) * .16 - step(np.abs(d - 1.35), .3, .05) * .05)
    p.lay(CRUST, p.patches(.05, 9 * u, 'lichen', edge=.06, octaves=5) * .4, .5)


CRUST = Tone('#646a5a', '#82887a', '#a0a593', of='moss')                # lichen


def burnt_wood(p: Paint) -> None:
    """Wood that burnt and went out: black, broken across into scales like a crocodile's back, ash in the furrows and on what is worn, a few cracks still brown."""
    u = p.res / 32
    edge, own = plates(p, 2.6 * u, 5.8 * u, (p.cloud(9 * u, 'bend', octaves=3) - .5) * 2.6 * u, (p.cloud(9 * u, 'slip', octaves=3) - .5) * 3 * u, 'scales')
    p.fill(CHARRED, np.clip(.34 + (own - .5) * .3 + (p.cloud(20 * u, 'broad', octaves=3, stretch=2) - .5) * .34 + (p.cloud(1.8 * u, 'fine', octaves=2, stretch=3) - .5) * .14, 0, 1))
    top = step(edge, .1, .34)
    p.lift(np.clip(top - p.shift(top, .7 * u, .8 * u), 0, 1) * .05 - np.clip(p.shift(top, .7 * u, .8 * u) - top, 0, 1) * .04)
    p.lay(CHARRED, (1 - top) * .6, .04)
    where = p.cloud(17 * u, 'ashy', octaves=4, stretch=1.6)
    p.lay(ASH, (1 - top) * step(where, .58, .74) * .75, .3)
    p.lay(ASH, step(where, .74, .95) * .42, np.clip(.4 + (p.cloud(3 * u, 'a', octaves=3) - .5) * .5, 0, 1))
    p.lay(EMBER, (1 - step(edge, .06, .24)) * step(p.cloud(13 * u, 'ember', octaves=3), .8, .92) * .7, .4)


PAPERBARK = Tone('#5d574f', '#8b857b', '#b3aea4', '#cbc7bd', '#dbd8cf', '#e8e5dc')
SNOWED = Tone('#aebac4', '#d6dee1', '#eef2f1', of='snow')
BIRCHTWIG = Tone('#2b2320', '#413530', '#5c4c44', '#7a675b', '#96836f')


def birch_wood(p: Paint) -> None:
    """A birch's bark: white as paper, short dark lines across it, bands where it has peeled and is warm underneath, black where a limb was, with a brow on both sides."""
    u = p.res / 32
    p.fill(PAPERBARK, np.clip(.72 + (p.cloud(13 * u, 'broad', octaves=3, stretch=.7) - .5) * .3 + (p.cloud(2.2 * u, 'fine', octaves=3, stretch=.35) - .5) * .16, 0, 1))
    peel = p.patches(.1, 12 * u, 'peel', edge=.02, octaves=4)
    p.lay(BROWN, peel * .3, .72)
    p.lift(np.clip(peel - p.shift(peel, 0, 1.2 * u ** .5), 0, 1) * -.12)
    r = p.rng('lines')
    for wide, many, dark in ((.5, 26, .2), (.8, 15, .32), (1.2, 5, .42)):
        at_ = [(r.random() * p.w, r.random() * p.h, r.uniform(1.5, 5.5) * u) for _ in range(round(p.w * p.h / 1024 / u / u * many))]
        m = p.draw(lambda d, to: [d.line([to(x - z / 2, y), to(x + z / 2, y + r.normal(0, .15))], fill=255, width=max(2, round(wide * u ** .5 * SS))) for x, y, z in at_])
        p.lift(-m * dark)
    for _ in range(max(1, round(p.w * p.h / 2300 / u / u))):            # where limbs were
        a, b, z = r.random() * p.w, r.random() * p.h, r.uniform(1.7, 2.8) * u
        dx, dy = (p.x - a + p.w / 2) % p.w - p.w / 2, (p.y - b + p.h / 2) % p.h - p.h / 2
        p.lay(CHARRED, step(np.hypot(dx / z, dy / z / .7), 1, .7) * .9, .3)
        p.lay(CHARRED, step(np.abs(dy + 1.5 * z - .32 * np.abs(dx)), .5 * u ** .5, .2) * step(np.abs(dx), 2.6 * z, 1.9 * z) * .7, .36)


def torn(p: Paint, wood: Tone) -> None:
    """Broken across: splinters round a rotten heart."""
    d = np.hypot(p.x - 16, p.y - 16) + (p.cloud(5, 'out', octaves=3) - .5) * 5
    a = np.arctan2(p.y - 16, p.x - 16)
    p.fill(wood, np.clip(.42 + .12 * np.sin(a * 17 + d * .4) + (p.cloud(3, 'g', octaves=3) - .5) * .6 - step(d, 7, 1) * .3, 0, 1))


def faces(tex: str, q: list, middle, inside: bool = False, **more) -> list[dict]:
    """A face by its four corners (x, y, z, u, v), seen from the side away from {@code middle}, or from that side if {@code inside}. One that is bent comes out as two
    triangles: the game splits it where it likes, and half of it might show its back, which is a hole."""
    m = np.array(middle, float)
    c = np.array([p[:3] for p in q], float)
    if (np.cross(c[2] - c[0], c[3] - c[1]) @ (c.mean(0) - m) > 0) == inside: q, c = q[::-1], c[::-1]
    one = lambda q: {'texture': tex, 'points': [[num(v) for v in p] for p in q], **more}
    n = np.cross(c[1] - c[0], c[2] - c[0])
    if np.linalg.norm(n) < 1e-6 or abs(n @ (c[3] - c[0])) < .04 * np.linalg.norm(n): return [one(q)]
    # Along the diagonal that bends it outwards.
    if np.linalg.norm((c[0] + c[2]) / 2 - m) < np.linalg.norm((c[1] + c[3]) / 2 - m): q = q[1:] + q[:1]
    return [one([q[0], q[1], q[2], q[2]]), one([q[0], q[2], q[3], q[3]])]


STOUT = 1.75                                                            # how thick a branch is where it goes from one block into the next: half its width


def pipe(points, thick, first: str | None = None, last: str | None = None, turn: float = 0, sides: int = 8, close: bool = False, foot: bool = False) -> list[dict]:
    """A bent, tapering branch through the points, {@code thick} (half its width) at each. {@code first}, {@code last}: the axis its end is cut square to, so that
    it meets the next block's edge to edge; {@code close}: with a face over its far end, {@code foot}: over the near one too, the last three. Each round of it is the last one carried along the branch, so its faces are
    flat; and eight corners look the same from every side, so that it comes round a bend as it should. The grain of its texture runs along it."""
    pts = [np.array(q, float) for q in points]
    rim = [(math.cos((i + .5) * 2 * math.pi / sides), math.sin((i + .5) * 2 * math.pi / sides)) for i in range(sides)]
    put = {'x': lambda u, v: (0, v, u), 'y': lambda u, v: (u, 0, v), 'z': lambda u, v: (u, v, 0)}
    cut = lambda axis, at, r: np.array([at + np.array(put[axis](u * r, v * r), float) for u, v in rim])
    carry = lambda round_, way, at, across, k: np.array([at + (p + way * ((at - p) @ across) / (way @ across) - at) * k for p in round_])
    ways = [(b - a) / np.linalg.norm(b - a) for a, b in zip(pts, pts[1:])]
    rings = [cut(first or max('xyz', key=lambda c: abs(ways[0]['xyz'.index(c)])), pts[0], thick[0])]
    if not first: rings = [carry(rings[0], ways[0], pts[0], ways[0], 1)]
    for i in range(1, len(pts)):
        rings.append(carry(rings[-1], ways[i - 1], pts[i], ways[i - 1] if i == len(pts) - 1 else ways[i - 1] + ways[i], thick[i] / thick[i - 1]))
    if last:                                                            # of the ways to join it to the last but one, the one that twists least
        end = cut(last, pts[-1], thick[-1])
        rings[-1] = min((np.roll(end[::s], k, 0) for s in (1, -1) for k in range(sides)), key=lambda w: float(((w - rings[-1]) ** 2).sum()))
    out, run = [], turn % 4
    for i, (a, b) in enumerate(zip(rings, rings[1:])):
        long = float(np.linalg.norm(pts[i + 1] - pts[i]))
        for k in range(sides):
            j, u0 = (k + 1) % sides, (turn + k * 1.4) % 14.5
            q = [[*a[k], u0, run], [*b[k], u0, run + long], [*b[j], u0 + 1.4, run + long], [*a[j], u0 + 1.4, run]]
            out += faces('#wood', q, (pts[i] + pts[i + 1]) / 2)
        run = run + long if run + long < 6 else 0
    for c, from_ in [(rings[-1], pts[-2])] * close + [(rings[0], pts[1])] * foot:
        for i in range(1, sides - 1, 2):
            out += faces('#wood', [[*c[0], 8, 8], [*c[i], 9, 8], [*c[i + 1], 9, 9], [*c[min(i + 2, sides - 1)], 8, 9]], from_)
    return out


def spray(at, way, long: float, spin: float, tex: str) -> list[dict]:
    """A sheet with a spray of twigs that begins at {@code at} and points {@code way}, turned round that by {@code spin} degrees; it shows from both sides."""
    d = np.array(way, float) / np.linalg.norm(way)
    side = np.cross(d, (0, 1, 0) if abs(d[1]) < .9 else (1, 0, 0))
    side = side / np.linalg.norm(side)
    w = (side * math.cos(math.radians(spin)) + np.cross(side, d) * math.sin(math.radians(spin))) * long / 2
    a, b = np.array(at, float), np.array(at, float) + d * long
    q = [[num(v) for v in p] for p in ([*(b - w), 0, 0], [*(a - w), 0, 16], [*(a + w), 16, 16], [*(b + w), 16, 0])]
    return [{'texture': tex, 'points': q, 'shade': False}, {'texture': tex, 'points': q[::-1], 'shade': False}]


@makes('bare_branch', 'charred_branch', 'town_branch', 'birch_branch')
def branches(k):
    """The branches of dead trees, and of living ones in the bark of the towns' trunk. Where a branch goes from one block into the next it is as thick and cut square, whatever it does between: so they all
    meet. Between two sides it bends, at a slant, so that a stair of them is one bough that rises; where it ends it forks into twigs, or is broken off; where
    more than two come together there is a knot."""
    mid = np.array((8, 8, 8.))
    side = {'west': np.array((0, 8, 8.)), 'east': np.array((16, 8, 8.)), 'north': np.array((8, 8, 0.)), 'south': np.array((8, 8, 16.)), 'down': np.array((8, 0, 8.)), 'up': np.array((8, 16, 8.))}
    axis = {'west': 'x', 'east': 'x', 'north': 'z', 'south': 'z', 'down': 'y', 'up': 'y'}
    every = ('north', 'east', 'south', 'west', 'up', 'down')
    for id, trunk, wood, tn in (('bare_branch', 'bare_trunk', grey_wood, DEADWOOD), ('charred_branch', 'charred_trunk', burnt_wood, CHARRED), ('town_branch', 'town_trunk', bark, TWIG), ('birch_branch', 'birch_trunk', birch_wood, BIRCHTWIG)):
        burnt = tn is CHARRED
        p = Paint(1, 1, id, res=64)
        wood(p)
        k.picture(f'textures/block/{id}.png', p)
        for n in range(2):
            t = Paint(1, 1, id, 'twigs', n, res=64, wrap=False)
            t.k = 2 * FINE
            g = Growth(t, 'twigs', n)
            for i in range(3):
                twig(g, g.r, 16 + (i - 1) * .5, 32.4, -90 + (i - 1) * 38 + g.r.normal(0, 7), (17, 20, 16)[i], 1.5, tn, .3 + .07 * i, 1 if burnt else 2, up=.03, fork=30)
            g.done()
            k.picture(f'textures/block/{id}_twigs_{n}.png', t)
        tex = {'particle': id, 'wood': id, 'twigs_0': f'{id}_twigs_0', 'twigs_1': f'{id}_twigs_1'}
        r = np.random.default_rng(seed_of('branches'))                  # the same shapes for all
        off = lambda by: r.uniform(-by, by, 3)

        def write(name: str, quads: list[dict]) -> str:
            used = {q['texture'][1:] for q in quads} | {'particle'}
            save_kit(k, f'{id}/{name}', {a: b for a, b in tex.items() if a in used}, {}, quads, soft=False)
            return f'{id}/{name}'

        def tip(from_: str, n: int) -> list[dict]:
            """Where it ends: it thins, and forks in two; twigs beyond. The last is one that was broken off short."""
            a, ax, on = side[from_], axis[from_], (mid - side[from_]) / 8
            lean = np.array(((.26, 0, .1), (-.2, 0, -.24), (.05, 0, .32), (.2, 0, -.15))[n]) if ax == 'y' else np.array((0, (.5, .34, .62, .3)[n], 0))
            way = on + lean + off(.1)
            if n == 3: return pipe([a, a + on * 3, a + way * 5.4, a + way * 8.6 + off(.8)], (STOUT, 1.6, 1.1, .06), first=ax, turn=3)
            b = a + on * 4 + off(.4) + lean * 2
            c = b + way * 4.6
            fork = way + np.cross(way, (0, 1, 0) if ax != 'y' else (1, 0, 0)) * (1, -1, 1)[n] * .8 + off(.2)
            out = pipe([a, b, c], (STOUT, 1.2, .06), first=ax, turn=5 * n) + pipe([b, b + fork * 4.4], (.8, .05), turn=2 + n, sides=3)
            long, spin = (17, 15, 18)[n] * (.88 if burnt else 1), 40 + 25 * n
            # They lean apart, or from right before it one would see two lines that cross.
            return out + spray(b, way * 1.5 - fork * .5, long, spin, f'#twigs_{n % 2}') + spray(b + off(.3), (way + fork) / 2, long * .9, spin + 82, f'#twigs_{(n + 1) % 2}')

        def bend(a: str, b: str, n: int) -> list[dict]:
            """From one side to another."""
            straight = axis[a] == axis[b]
            m = mid + off(1.1 if n else .7) if straight else mid + (side[a] - mid) * .33 + (side[b] - mid) * .33 + off(.55)
            out = pipe([side[a], m, side[b]], (STOUT, STOUT * (1.06 if n else .98), STOUT), axis[a], axis[b], turn=3 * n)
            if n == 1:                                                  # one in so many has a twig of its own
                far = np.cross(side[b] - side[a], (0, 1, 0) if abs((side[b] - side[a])[1]) < 12 else (1, 0, .4))
                out += spray(m, far / np.linalg.norm(far) + np.array((0, .5, 0)), 10 if burnt else 11.5, 35, '#twigs_1')
            return out

        def arm(a: str, low: bool) -> list[dict]:
            """One of three or more: to the knot in the middle; {@code low}: it leaves an upright one below that, at a slant."""
            to = np.array((8, 4.4, 8.)) if low else mid
            return pipe([side[a], (side[a] + to) / 2 + (0, -.4 * low, 0) + off(.35), to], (STOUT, STOUT * 1.03, 1.1 if low else 1.5), first=axis[a], turn=every.index(a) * 2)
        exact = lambda *on, **more: {**{f: 'true' if f in on else 'false' for f in every}, **more}
        turn = lambda name, y: {'model': f'{k.ns}:block/{name}', **({'y': y} if y else {})}
        # Alone: a stick in the air. One side: its end. Two: a bend. Drawn by the west side, turned for the others.
        lone = write('alone', pipe([(3, 7, 8), (8, 8.4, 7.6), (13, 7.4, 8.6)], (1.1, STOUT, .9), turn=1, close=True, foot=True) + spray((9, 8, 8), (1, .5, .2), 11, 40, '#twigs_0'))
        parts = [{'when': exact(), 'apply': turn(lone, 0)}]
        ways = {'west': 0, 'north': 90, 'east': 180, 'south': 270}
        ends = {f: [write(f'end_{f}_{n}', tip(f, n)) for n in range(4)] for f in ('west', 'down', 'up')}
        many, plain = (0, 1, 2, 0, 1, 2, 3), (0, 0, 2, 0, 2, 1)         # one end in seven is broken off
        for f, y in ways.items(): parts.append({'when': exact(f), 'apply': [turn(ends['west'][n], y) for n in many]})
        for f in ('down', 'up'): parts.append({'when': exact(f), 'apply': [turn(ends[f][n], y) for n in many for y in (0, 90)]})
        drawn = {name: [write(f'{name}_{n}', bend(a, b, n)) for n in range(3)] for name, a, b in (('level', 'west', 'east'), ('upright', 'down', 'up'), ('rising', 'west', 'up'), ('falling', 'west', 'down'), ('corner', 'west', 'south'))}
        for on, name, turns in ((('west', 'east'), 'level', (0, 180)), (('north', 'south'), 'level', (90, 270)), (('down', 'up'), 'upright', (0, 90, 180, 270))):
            parts.append({'when': exact(*on), 'apply': [turn(drawn[name][n], y) for n in plain for y in turns]})
        for f, y in ways.items():
            for other, name in (('up', 'rising'), ('down', 'falling'), ({'west': 'south', 'north': 'west', 'east': 'north', 'south': 'east'}[f], 'corner')):
                parts.append({'when': exact(f, other), 'apply': [turn(drawn[name][n], y) for n in plain]})
        # Three or more: an arm for each, and the knot.
        some = lambda sure, of, n: [{f: 'true' for f in (*sure, *c)} for c in itertools.combinations([f for f in of if f not in sure], n)]
        slant, level = write('arm_low', arm('west', True)), write('arm', arm('west', False))
        for f, y in ways.items():
            parts.append({'when': {'OR': some((f, 'down'), every, 1)}, 'apply': turn(slant, y)})
            parts.append({'when': {'OR': [{**w, 'down': 'false'} for w in some((f,), every[:-1], 2)]}, 'apply': turn(level, y)})
        for f in ('down', 'up'): parts.append({'when': {'OR': some((f,), every, 2)}, 'apply': turn(write(f'arm_{f}', arm(f, False)), 0)})
        knot = pipe([(8, 6.1, 8), (8.2, 8, 7.9), (8, 9.9, 8)], (1.5, 2.15, 1.4), turn=7, close=True, foot=True)
        parts.append({'when': {'OR': some((), every, 3)}, 'apply': turn(write('knot', knot[:-3]), 0)})
        parts.append({'when': {'OR': [{**w, 'down': 'false'} for w in some((), every[:-1], 3)]}, 'apply': turn(write('knot_below', knot[-3:]), 0)})
        # Out of a trunk, which is thinner than its block: down into it, and stouter.
        root = write('root', pipe([side['west'], (-2.4, 6.6, 8.1), (-5.6, 4.6, 8)], (STOUT, 2.05, 2.7), first='x', turn=9, close=True))
        for f, y in ways.items(): parts.append({'when': {'root': f}, 'apply': turn(root, y)})
        k.raw_state(id, {'multipart': parts})
        k.json(f'models/item/{id}.json', {'parent': f'{k.ns}:block/{ends["down"][0]}', 'display': {'gui': {'rotation': [30, 45, 0], 'translation': [0, -1.5, 0], 'scale': [.72] * 3}}})
        see = lambda *on, **more: f'{id}[' + ','.join(f'{a}={b}' for a, b in {**exact(*on), 'root': 'none', **more}.items()) + ']'
        upper = (lambda t: '') if tn is TWIG else (lambda t: f',top={t}')
        k.show(f'{id} tree', *[(f'{trunk}[axis=y{upper("trunk")}]', 0, y, 0) for y in range(4)], (f'{trunk}[axis=y{upper("branch")}]', 0, 4, 0), (see('down', 'up'), 0, 5, 0), (see('down', 'east', 'up'), 0, 6, 0), (see('west', 'up'), 1, 6, 0), (see('down'), 1, 7, 0), (see('down'), 0, 7, 0),
               (see('west', 'up', root='west'), 1, 2, 0), (see('down', 'east'), 1, 3, 0), (see('west', 'up'), 2, 3, 0), (see('down', 'east', 'up'), 2, 4, 0), (see('down'), 2, 5, 0), (see('west'), 3, 4, 0),
               (see('east', 'west', root='east'), -1, 3, 0), (see('east', 'up'), -2, 3, 0), (see('down'), -2, 4, 0), (see('north', root='north'), 0, 1, 1), ('town_soil', 0, -1, 0))
        k.show(f'{id} pieces', *[(see(*w), 2 * (i % 4), 2 * (i // 4), 0) for i, w in enumerate((('west',), ('down',), ('up',), ('west', 'east'), ('west', 'up'), ('west', 'down'), ('west', 'south'), ('west', 'east', 'down', 'up')))])


@makes('bare_trunk', 'charred_trunk', 'birch_trunk')
def trunks(k):
    """A dead tree's trunk, nine sixteenths thick, a birch's six and a half: upright with roots at its foot; over it more trunk, a branch into which it thins, or nothing, and then it is
    broken off. Laid along x or z it is one that fell and lies on the ground, broken at both ends."""
    for id, wood, inner_, burnt in (('bare_trunk', grey_wood, DEADWOOD, False), ('charred_trunk', burnt_wood, CHARRED, True), ('birch_trunk', birch_wood, DEADWOOD, False)):
        birch = wood is birch_wood
        thick = 3.25 if birch else 4.5
        eight = ring(8, 8, thick, thick)
        p = Paint(2, 4, id, res=64)
        wood(p)
        k.picture(f'textures/block/{id}.png', p)
        k.picture(f'textures/block/{id}_side.png', turned(p, id, 'side'))
        e = Paint(1, 1, f'{id}_end', wrap=False)
        torn(e, inner_)
        k.picture(f'textures/block/{id}_end.png', e)
        w = Paint(2, 1, f'{id}_root', res=64)                           # the roots look up to the sky, which makes them lighter: so they are painted darker, and earth lies on them
        wood(w)
        w.lift(0 if burnt else -.08, flat=True)
        w.lay(SNOWED if birch else BURNT if burnt else EARTH, np.clip(step(w.cloud(16, 'earth', octaves=4), .3, .75) * .6 + step(w.y / 2, 15, 29) * .7, 0, .85), .75 if birch else .56)
        k.picture(f'textures/block/{id}_root.png', w)
        r = np.random.default_rng(seed_of('trunks'))

        face = lambda pts, tex, middle, uv=None, inside=False, **more: faces(tex, [[*c, *(uv[i] if uv else (0, 0))] for i, c in enumerate(pts)], middle, inside, **more)

        def body(put, a0: float, a1: float, tex: str, scale=(1, 1)) -> list[dict]:
            """Its eight sides from a0 to a1 along it, by so much of its thickness at each; {@code put(along, across, up)}: where that is."""
            c0, c1 = ([(8 + (u - 8) * z, 8 + (v - 8) * z) for u, v in eight] for z in scale)
            return [q for i in range(8) for q in face([put(a0, *c0[i]), put(a1, *c1[i]), put(a1, *c1[i - 7]), put(a0, *c0[i - 7])], tex, put((a0 + a1) / 2, 8, 8))]

        def lid(put, a: float, scale: float, below: float, **more) -> list[dict]:
            """What closes it at {@code a}, by so much of its thickness, seen from the side away from {@code below}."""
            c = [(8 + (u - 8) * scale, 8 + (v - 8) * scale) for u, v in eight]
            return [q for i in ((0, 1, 2, 7), (7, 2, 3, 6), (6, 3, 4, 5)) for q in face([put(a, *c[j]) for j in i], '#end', put(below, 8, 8), [c[j] for j in i], **more)]

        def snag(put, base: float, way: int, tex: str, most: float) -> list[dict]:
            """Broken off beyond {@code base}: the outer wood stands in teeth, higher on one side; within it is hollow down to a splintered floor."""
            lean = r.uniform(0, 6.28)
            tall = [1.2 + most * max(0, math.cos(i * .785 - lean)) ** 1.4 + r.uniform(0, .27 * most) for i in range(8)]
            inner = lambda c: (8 + (c[0] - 8) * .5, 8 + (c[1] - 8) * .5)
            out = []
            for i in range(8):
                a, b = eight[i], eight[i - 7]
                m, peak = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2), max(.9, max(tall[i], tall[i - 7]) + r.uniform(-.2, .2) * most)      # a tooth or a notch in the middle of each side
                for (c, hc), (d, hd) in (((a, tall[i]), (m, peak)), ((m, peak), (b, tall[i - 7]))):
                    out += face([put(base, *c), put(base + way * hc, *c), put(base + way * hd, *d), put(base, *d)], tex, put(base, 8, 8))
                    out += face([put(base + way * .5, *inner(c)), put(base + way * hc, *c), put(base + way * hd, *d), put(base + way * .5, *inner(d))], '#end', put(base + way * 40, 8, 8), [inner(c), c, d, inner(d)], inside=True)
            return out + lid(put, base + way * .5, .5, base - way * 4)
        roots = []
        for i in range(5):
            t = 6.283 * (i + r.uniform(-.24, .24)) / 5
            high, far, wide, bent = r.uniform(3.5, 7.5), r.uniform(7, 9.6), r.uniform(.46, .6), t + r.uniform(-.3, .3)
            at_ = lambda rr, a, y: np.array((8 + rr * math.cos(a), y, 8 + rr * math.sin(a)))
            top, tip, left, right, m = at_(thick - .5, t, high), at_(far - 4.5 + thick, bent, -.2), at_(thick - .4, t - wide, -.2), at_(thick - .4, t + wide, -.2), at_(thick + 1.4, (t + bent) / 2, high * .36)
            for tri in ((top, m, left), (left, m, tip), (top, right, m), (m, right, tip)): roots += face([*tri, tri[2]], '#root', (8, -4, 8), ambientocclusion=False)
            for sole in ((left, tip, right), (right, at_(3, t, .1), left)): roots += face([*sole, sole[2]], '#root', (8, 9, 8), ambientocclusion=False, cullface='down')
        foot = [{'when': {'down': False}, 'quads': roots + lid(lambda a, u, v: (u, a, v), 0, 1, 16, cullface='down')}]     # its lower end: where it hangs in the air; a whole block below hides it
        tex, laid = {'particle': id, 'wood': id, 'along': f'{id}_side', 'end': f'{id}_end', 'root': f'{id}_root'}, {'wood': [2, 4], 'along': [4, 2], 'root': [2, 1]}

        def write(name: str, quads, parts=()) -> str:
            used = {q['texture'][1:] for q in [*quads, *(q for part in parts for q in part['quads'])]}
            save_kit(k, f'{id}_{name}', {a: b for a, b in tex.items() if a in used | {'particle'}}, {a: b for a, b in laid.items() if a in used}, quads, parts, alike=('axis',))
            return f'{id}_{name}'
        stand = lambda a, u, v: (u, a, v)
        looks = {'axis=y,top=trunk': write('whole', body(stand, 0, 16, '#wood'), foot + [{'when': {'up': False}, 'quads': lid(stand, 16, 1, 0, cullface='up')}]),
                 'axis=y,top=branch': write('thin', body(stand, 0, 9, '#wood', (1, .74)) + body(stand, 9, 16, '#wood', (.74, STOUT / thick * .98)) + lid(stand, 16, STOUT / thick * .98, 0), foot),
                 'axis=y,top=broken': [write(f'broken_{n}', body(stand, 0, b, '#wood') + snag(stand, b, 1, '#wood', r.uniform(6.5, 9)), foot) for n, b in enumerate((6, 3, 7.5))]}
        for axis, lo, hi in (('x', 'west', 'east'), ('z', 'north', 'south')):
            put = (lambda a, u, v: (a, v - 8.2 + thick, u)) if axis == 'x' else (lambda a, u, v: (u, v - 8.2 + thick, a))
            use = '#along' if axis == 'x' else '#wood'
            looks[f'axis={axis}'] = write(axis, body(put, 4, 12, use), [{'when': {lo: True}, 'quads': body(put, 0, 4, use)}, {'when': {lo: False}, 'quads': snag(put, 4, -1, use, 3.6)},
                                                                        {'when': {hi: True}, 'quads': body(put, 12, 16, use)}, {'when': {hi: False}, 'quads': snag(put, 12, 1, use, 3.6)}])
        k.state(id, looks, False)
        k.json(f'models/item/{id}.json', {'parent': f'{k.ns}:block/{id}_broken_0'})
        a, b = (5, 11) if birch else (3.5, 12.5)                        # what one bumps into
        k.shape(id, {'axis=y': [[a, 0, a, b, 16, b]], 'axis=y,top=broken': [[a, 0, a, b, 11, b]], 'axis=x': [[0, 0, a, 16, b - a, b]], 'axis=z': [[a, 0, 0, b, b - a, 16]]})
        k.show(id, *[(f'{id}[axis=y,top=trunk]', 0, y, 0) for y in range(2)], (f'{id}[axis=y,top=broken]', 0, 2, 0), *[(f'{id}[axis=x,top=broken]', x, 0, 1) for x in (1, 2, 3)], (f'{id}[axis=y,top=broken]', 3, 0, -1), *[('ash_ground' if burnt else 'town_soil', x, -1, z) for x in range(4) for z in (-1, 0, 1)])
