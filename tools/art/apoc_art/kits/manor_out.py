"""The outside of the western house: black lava stone, a slate roof, white shutters, a loggia of three arches over a terrace, and the roses below it.

After the houses an English architect built around Tokyo before 1920: their stone is nearly black, so everything that opens is painted pale.
"""
from __future__ import annotations

import math

import numpy as np

from ..marks import *
from ..materials import *
from ..materials import tone
from ..surface import Paint, Tone, step
from . import makes
from .barriers import prism
from .manor import DADO, TRIM, mitred, shed
from .medical import Solid
from .nature import STEM, Growth, Thin, shoot, sheet, upright
from .retail import clear, shards
from .surfaces import _block
from .town import DAMP, MOSS, RUST, Tin, at, at_foot, from_top, house, like, ridge, roof_stairs, tex

LAVA = Tone('#2d2c2a', '#3f3d3a', '#504e4a', '#64615c', '#7c7871', of='stone')
DRESSED = Tone('#3f3e3b', '#514f4b', '#64625d', '#797670', '#908c85', of='stone')
SLATE = Tone('#34383a', '#454a4b', '#575c5b', '#6b6f6c', '#858880', of='kawara')
HEDGED = Tone('#2f3a26', '#46523a', '#5c6749', '#75805c', of='leaf')
BLOOM = Tone('#4a1f22', '#6d2c2f', '#8f3f40', '#a95d58', of='leaf')
PALE = 'timber:#c3c0af'


def rock(p, own=.5) -> None:
    """The face of a stone left as it broke: facets, grit, the iron in it gone red."""
    p.fill(LAVA, np.clip(.50 + (own - .5) * .30 + (p.cloud(6, 'facet', octaves=3) - .5) * .30 + (p.cloud(2.2, 'grit', octaves=2) - .5) * .22, 0, 1))
    p.lay('#6a4a3c', p.patches(.08, 26, 'iron', edge=.25) * .20)


def ashlar(end: str = '') -> Paint:
    """Coursed blocks half a block and a quarter high, of any length, their joints tight."""
    p = Paint(8, 8, 'manor stone')
    r, own, u, v = p.rng('courses'), np.zeros_like(p.x), np.full_like(p.x, 99.), np.full_like(p.x, 99.)
    y = 0
    for high in [16, 16, 8, 16, 8] * 4:
        x0 = x = int(r.integers(0, 12)) * 2
        here = (p.y >= y) & (p.y < y + high)
        while x < x0 + 256:
            wide = min(int(r.integers(11, 23)) * 2, x0 + 256 - x)
            if x0 + 256 - x - wide < 16: wide = x0 + 256 - x
            at_ = here & ((p.x - x) % 256 < wide)
            own[at_] = r.random()
            u[at_] = np.minimum((p.x - x) % 256, wide - (p.x - x) % 256)[at_]
            v[at_] = (p.y - y)[at_]
            x += wide
        y += high
    rock(p, own)
    p.lift(step(v, 3.0, 1.0) * .05 - step(u, 2.4, .8) * .03)
    joint = np.maximum(step(np.abs(u - .5), .7, .4), step(np.abs(v - .5), .7, .4))
    p.joint(joint, .10, .9)
    p.lay('#8a8b7a', p.patches(.03, 7, 'lichen', edge=.03) * .5)
    if end == 'top': from_top(p, .5, each=2.6, length=(8, 30))
    if end == 'foot': at_foot(p, .5, .4)
    return p


def dressed(way: str = 'side') -> Paint:
    p = Paint(8, 8, 'manor dressed', way).fill(DRESSED, .55)
    p.lift((p.cloud(26, 'broad', octaves=3) - .5) * .06 + (p.cloud(2, 'tool', octaves=2) - .5) * .05)
    long = 48 if way == 'side' else 32
    row = np.floor(p.y / 32)
    p.joint(np.maximum(p.every(32, 1, 'y', .5), step(np.abs((p.x + (row % 2) * long / 2) % (64 if way == 'side' else 32) - .5), .7, .4)), .10, .7)
    p.lay(DAMP, p.patches(.16, 22, 'damp', edge=.2) * .4, .5)
    p.lay(MOSS, p.patches(.05 if way == 'side' else .10, 10, 'moss', edge=.05) * .6, .4)
    return p


@makes('manor_stone', 'manor_stone_stairs', 'manor_stone_slab', 'manor_trim', 'manor_trim_stairs', 'manor_trim_slab')
def manor_stone(k):
    _block(k, 'manor_stone', ashlar(), dressed('up'), None, top=ashlar('top'), foot=ashlar('foot'), stairs=True, slab=True)
    _block(k, 'manor_trim', dressed(), dressed('up'), None, stairs=True, slab=True)


def slates(along: str) -> Paint:
    """Laid a quarter block to the course, breaking joint; some slipped, some gone to the boards."""
    p = Paint(8, 8, 'manor slates')
    u, v = (p.x, p.y) if along == 'y' else (p.y, p.x)
    row = np.floor(v / 8).astype(int) % 32
    x = (u + (row % 2) * 4) % 256
    col = np.floor(x / 8).astype(int) % 32
    r = p.rng('slates').random((3, 32, 32))
    own, luck = r[0][row, col], r[1][row, col]
    a, b = x % 8, v % 8
    p.fill(SLATE, np.clip(.46 + (own - .5) * .55 + (p.cloud(3, 'cleft', octaves=3) - .5) * .25, 0, 1))
    p.joint(step(np.abs(a - .5), .7, .4), .10, .4)
    p.lift(-step(np.abs(b - .5), .8, .4) * .13)
    p.lift(step(np.abs(b - 7.5), .8, .4) * .05)
    gone = (luck > .965) * 1.0
    p.lay('#2a2622', gone * .92, of='wood')
    p.lay(MOSS, p.patches(.07, 14, 'moss', edge=.06) * .75, .35)
    p.lay('#8b8c80', p.patches(.03, 8, 'lichen', edge=.04) * .4)
    return p


class Slates(Tin):
    """As the tin roof, but the slope is one sheet: the slates are drawn on it."""
    cap = [(1.3, -.4), (1.3, .7), (-1.3, .7), (-1.3, -.4)]

    def slope(self):
        return super().slope()[:2]


@makes('manor_slate', 'manor_slate_stairs', 'manor_slate_slab')
def manor_slate(k):
    id = 'manor_slate'
    ns, ew = tex(k, f'{id}_ns', slates('y')), tex(k, f'{id}_ew', slates('x'))
    climb = {'south': ns, 'north': ns, 'east': ew, 'west': ew}
    cap = Paint(1, 1, 'leadcap').fill('#5f6664', of='zinc')
    cap.lift((cap.cloud(12, 'c', octaves=3) - .5) * .09), cap.lay('#7c9184', cap.patches(.3, 8, 'v', edge=.2) * .4)
    board = Paint(1, 1, 'manorbarge').fill('#4b4339', of='wood')
    board.lift((board.cloud(9, 'c', octaves=3, stretch=.3) - .5) * .12 - step(board.y, 1.6, 0) * .1)
    small = {n: tex(k, f'{id}_{n}', p) for n, p in (('cap', cap), ('board', board))}
    small.update(back=small['board'], wood=at(k, 'town_roof_boards'))
    from .town import SIDES, cube, model
    model(k, id, {'side': ns, 'up': ns, 'down': small['wood']}, {'side': (8, 8), 'up': (8, 8), 'down': (4, 4)}, [cube({**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#down'})])
    k.state(id, {'': id}, False)
    roof_stairs(k, f'{id}_stairs', Slates(), small, {}, climb, {'wood': small['wood'], 'top': ns})
    ridge(k, f'{id}_slab', id, Slates(), small, climb)
    house(k, id, 7, 'manor_stone')


@makes('manor_tile')
def manor_tile(k):
    """The loggia's floor: eight-sided tiles and small black squares between them, the odd one lifted."""
    p = Paint(8, 8, 'manor tile')
    a, b = p.x % 16, p.y % 16
    cut = np.minimum(a, 16 - a) + np.minimum(b, 16 - b)
    n = np.floor(p.x / 16).astype(int) % 16, np.floor(p.y / 16).astype(int) % 16
    r = p.rng('t').random((3, 16, 16))
    own = r[0][n[1], n[0]]
    red = ((n[0] + n[1]) % 2 == 0)
    p.fill(Tone('#7a7768', '#969283', '#b0ac9c', of='tile'), np.clip(.5 + (own - .5) * .5, 0, 1))
    p.lay(Tone('#5a3d33', '#775246', '#8f6a5b', of='tile'), red * 1.0, np.clip(.5 + (own - .5) * .6, 0, 1))
    p.lay('#3a3a37', step(cut, 5.2, 4.8), of='tile')
    p.joint(np.maximum(np.maximum(step(np.abs(a - .5), .7, .4), step(np.abs(b - .5), .7, .4)) * (cut > 5), step(np.abs(cut - 5), .7, .4)), .08, .3)
    p.lay('#6b675c', (r[1][n[1], n[0]] > .94) * .85, of='concrete')
    p.lift((p.cloud(3, 'wear', octaves=3) - .5) * .06)
    p.lay(DUST, step(p.cloud(26, 'dust', octaves=4), .45, .85) * .45, .5)
    _block(k, 'manor_tile', dressed(), p, None)


# --- Stone that is shaped --------------------------------------------------------------------------------------------


def stoned(key: str, seam: str = ''):
    def on(p):
        rock(p, p.rng('own', key).random())
        if 'l' in seam: p.lift(-step(p.x, 1.2, .4) * .16)
        if 'r' in seam: p.lift(-step(p.w - p.x, 1.2, .4) * .16)
        if 'b' in seam: p.lift(-step(p.h - p.y, 1.2, .4) * .14)
    return on


def smooth(key: str):
    def on(p):
        p.fill(DRESSED, np.clip(.60 + (p.cloud(12, 'b', key, octaves=3) - .5) * .30 + (p.cloud(2, 't', key, octaves=2) - .5) * .16, 0, 1))
        p.lay(DAMP, p.patches(.14, 10, 'damp', key, edge=.2) * .4, .5), p.lay(MOSS, p.patches(.06, 6, 'moss', key, edge=.04) * .6, .4)
    return on


@makes('manor_arch')
def manor_arch(k):
    """The head of an arch four wide, two high: a ring of wedge stones, the wall over it."""
    s, R, H, T = Solid('manor_arch', ground=False, dirt=.3, wear=.3), 28, 32, 8
    n = 10
    ring = [(32 - R * math.cos(math.pi * i / n), (R - 1.5) * math.sin(math.pi * i / n)) for i in range(n + 1)]
    out = [(min(64, max(0, 32 - (R + T) * math.cos(math.pi * i / n))), min(H, (R - 1.5 + T) * math.sin(math.pi * i / n))) for i in range(n + 1)]
    for i in range(n):
        (x0, y0), (x1, y1), (a0, b0), (a1, b1) = ring[i], ring[i + 1], out[i], out[i + 1]
        prism(s, 'z', [(x0, y0), (a0, b0), (a1, b1), (x1, y1)], -.6, 16.6, 'concrete', on=stoned(f'v{i}', 'lr'), skip=(0, 2) if 0 < i < n - 1 else (0, 1, 2))
        if (b0 < H or b1 < H) and a1 - a0 > .05:
            wall = [(a0, H), (a1, H)] + ([(a1, b1)] if b1 < H - .05 else []) + ([(a0, b0)] if b0 < H - .05 else [])
            had = len(s.patches)
            prism(s, 'z', wall, 0, 16, 'concrete', on=stoned(f'w{i}'), skip=tuple(range(1, len(wall))))
            for face in s.patches[had:]: face.keep = True
    k.big('manor_arch', (4, 2, 1), s, shape=[(0, 0, 0, 7, 32, 16), (57, 0, 0, 64, 32, 16), (7, 16, 0, 18, 32, 16), (46, 16, 0, 57, 32, 16), (18, 26, 0, 46, 32, 16)], hollow=True)


@makes('manor_balustrade')
def manor_balustrade(k):
    """Turned stone between two rails; a post where the row ends, and one here and there has fallen out."""
    def one(broken: bool):
        s = Solid('manor_balustrade' + ('_broken' if broken else ''), along='x', dirt=.6)
        s.box((0, 0, 4.4), (16, 2.6, 11.6), 'concrete', on=smooth('base'), skip=('west', 'east'))
        if not broken: s.box((0, 12.6, 4.0), (16, 15.6, 12.0), 'concrete', on=smooth('rail'), skip=('west', 'east'))
        else: s.box((0, 12.6, 4.0), (4.6, 15.6, 12.0), 'concrete', on=smooth('rail'), skip=('west',)), s.box((13.4, 12.6, 4.0), (16, 15.6, 12.0), 'concrete', on=smooth('rail end'), skip=('east',))
        for i, x in enumerate((2.7, 8.0, 13.3)):
            if broken and i: continue
            for y0, y1, r0, r1 in ((2.5, 3.6, 1.9, 1.9), (3.6, 6.4, 1.5, 2.1), (6.4, 9.6, 2.1, 1.0), (9.6, 11.4, 1.0, 1.5), (11.4, 12.7, 1.9, 1.9)):
                s.cyl('y', (x, 8), r0, y0, y1, 'concrete', sides=8, r2=r1, on=smooth(f'b{i}{y0}'))
        if broken: s.cyl('y', (8.0, 8), 1.6, 2.5, 4.6, 'concrete', sides=8, r2=1.2, on=smooth('stump'))
        for side, x in (('west', 0), ('east', 13)):
            with s.only(**{side: False}): s.box((x, 0, 3.4), (x + 3, 16.4, 12.6), 'concrete', on=smooth('post' + side), keep=True)
        return s
    k.states('manor_balustrade', {'variant=0': one(False), 'variant=1': one(True)}, shape=[(0, 0, 4, 16, 16, 12)])
    k.show('manor_balustrade row', *[(f'manor_balustrade[facing=north,variant={int(x == 2)}]', x, 0, 0) for x in range(5)])


@makes('manor_chimney_pots')
def manor_chimney_pots(k):
    s = Solid('manor_chimney_pots', dirt=.3)
    green = lambda p: (p.fill('#6f8a7a', of='paint'), p.lift((p.cloud(5, 'v', octaves=3) - .5) * .14), p.lay('#4c5a50', p.patches(.2, 5, 'd', edge=.1) * .7))
    s.box((1, 0, 1), (15, 1.6, 15), 'concrete', on=smooth('bed'))
    for x, z, h in ((4.6, 4.8, 15), (11.4, 11.0, 13.6), (11.2, 4.6, 14.4), (4.8, 11.4, 15.4)):
        s.cyl('y', (x, z), 2.5, 1.5, h - 2.4, 'flat:#5f7a6b', sides=8, r2=1.9, on=green), s.cyl('y', (x, z), 2.7, h - 2.4, h, 'flat:#5f7a6b', sides=8, r2=2.1, on=green)
    k.prop('manor_chimney_pots', s, shape=[(1, 0, 1, 15, 15, 15)])


@makes('manor_finial')
def manor_finial(k):
    s = Solid('manor_finial', ground=False, dirt=.3)
    s.cyl('y', (8, 8), 1.5, 0, 2.4, 'iron', sides=6, r2=.9), s.cyl('y', (8, 8), .45, 2.2, 29, 'iron', sides=6, r2=.2), s.cyl('y', (8, 8), 1.4, 9, 11.4, 'iron', sides=8)
    k.big('manor_finial', (1, 2, 1), s, shape=[], hollow=True)


# --- What opens --------------------------------------------------------------------------------------------------------


@makes('manor_shutter')
def manor_shutter(k):
    """A louvred shutter four high, folded back on the wall: sound, slats out, hanging by its lower hinge, its paint nearly gone."""
    def one(v: int):
        s = Solid(f'manor_shutter_{v}', ground=False, dirt=.5, wear=.7)
        much = (.07, .14, .10, .34)[v]
        def slats(p):
            shed(f's{v}', much, 6)(p)
            row = p.y % 4
            p.lift(step(np.abs(row - 1), 1.0, .3) * .07 - step(np.abs(row - 3), 1.0, .4) * .20)
            if v == 1: p.lay('#25221e', np.maximum(p.box(-1, 20, 99, 31.6, .1), p.box(4, 60, 99, 67.6, .1)) * .95, of='wood')
        with s.turned(('z', 7 if v == 2 else 0, (2, 4, 15)), move=(0, -1.5 if v == 2 else 0, 0)):
            z0, z1 = 13.6, 15.6
            s.box((1, 1, z0), (3.2, 63, z1), PALE, on=shed(f'a{v}', much, 8)), s.box((12.8, 1, z0), (15, 63, z1), PALE, on=shed(f'b{v}', much, 8))
            for y0, y1 in ((1, 4.2), (30.4, 33.4), (60, 63)): s.box((3.2, y0, z0), (12.8, y1, z1), PALE, on=shed(f'r{y0}{v}', much, 6))
            for y0, y1 in ((4.2, 30.4), (33.4, 60)): s.box((3.2, y0, z0 + .7), (12.8, y1, z1 - .3), PALE, on={'north': slats}, skip=('west', 'east', 'up', 'down'))
        return s
    k.big('manor_shutter', (1, 4, 1), None, states={f'variant={v}': one(v) for v in range(4)}, shape=[], hollow=True)


def _lights(s, r, x0, x1, y0, y1, cols, rows, z, broken, g, key=''):
    """A frame of small panes."""
    w, h = (x1 - x0) / cols, (y1 - y0) / rows
    for i in range(1, cols): s.box((x0 + w * i - .5, y0, z - .8), (x0 + w * i + .5, y1, z + .8), TRIM, on=g('m' + key))
    for j in range(1, rows):
        for i in range(cols): s.box((x0 + w * i + (.5 if i else 0), y0 + h * j - .5, z - .8), (x0 + w * (i + 1) - (.5 if i < cols - 1 else 0), y0 + h * j + .5, z + .8), TRIM, on=g('n' + key))
    for i in range(cols):
        for j in range(rows):
            xa, xb, ya, yb = x0 + w * i + (.5 if i else 0), x0 + w * (i + 1) - (.5 if i < cols - 1 else 0), y0 + h * j + (.5 if j else 0), y0 + h * (j + 1) - (.5 if j < rows - 1 else 0)
            q = [(xb, yb, z), (xb, ya, z), (xa, ya, z), (xa, yb, z)]
            how = r.random() if broken else 0
            if how < .40: s.quad(q, 'glass', on=clear(i * 7 + j, .55), both=True, detail=2)
            elif how < .85: shards(s, q, i * 7 + j, int(r.integers(9, 14)), .22 + .38 * r.random(), .42)


@makes('manor_sash')
def manor_sash(k):
    """A small window for gables and dormers, two by two."""
    def one(broken: bool):
        s, r = Solid('manor_sash' + ('_broken' if broken else ''), ground=False, dirt=.5, wear=.7), np.random.default_rng(5)
        g = lambda key: shed(key, .08, 8)
        for lo, hi in (((0, 0), (32, 2.6)), ((0, 29.4), (32, 32)), ((0, 2.6), (2.6, 29.4)), ((29.4, 2.6), (32, 29.4)), ((14.6, 2.6), (17.4, 29.4))): s.box((*lo, 5), (*hi, 11), PALE, on=g(f'{lo}'))
        for i, (a, b) in enumerate(((2.6, 14.6), (17.4, 29.4))): _lights(s, r, a, b, 2.6, 29.4, 2, 3, 8, broken, g, str(i))
        return s
    k.big('manor_sash', (2, 2, 1), None, states={'condition=broken': one(True), 'condition=whole': one(False)}, shape=[(0, 0, 5, 32, 32, 11)])


@makes('manor_glass_door')
def manor_glass_door(k):
    """Double doors of small panes under a light, two wide and four high; {@code broken}: a leaf stands open into the room, its glass gone."""
    def one(broken: bool):
        s, r = Solid('manor_glass_door' + ('_broken' if broken else ''), ground=False, dirt=.6, wear=.7), np.random.default_rng(9)
        g = lambda key, much=.09: shed(key, much, 8)
        for lo, hi in (((0, 0), (2, 64)), ((30, 0), (32, 64)), ((2, 62), (30, 64)), ((2, 46), (30, 48.4))): s.box((*lo, 4), (*hi, 12), PALE, on=g(f'{lo}'))
        _lights(s, r, 2, 30, 48.4, 62, 4, 1, 8, broken, g, 't')
        def leaf(a, b, key):
            for lo, hi in (((a, .4), (a + 2, 46)), ((b - 2, .4), (b, 46)), ((a + 2, 44), (b - 2, 46)), ((a + 2, 14), (b - 2, 16)), ((a + 2, .4), (b - 2, 3))): s.box((*lo, 7), (*hi, 9), PALE, on=g(key + str(lo)))
            s.box((a + 2, 3, 7.5), (b - 2, 14, 8.5), PALE, on=g(key + 'panel', .14))
            _lights(s, r, a + 2, b - 2, 16, 44, 2, 3, 8, broken, g, key)
        leaf(2, 16, 'l')
        if broken:
            with s.turned(('y', 62, (30, 0, 8))): leaf(16, 30, 'r')
        else: leaf(16, 30, 'r')
        return s
    body = [(0, 0, 4, 2, 64, 12), (30, 0, 4, 32, 64, 12), (2, 46, 4, 30, 64, 12)]
    k.big('manor_glass_door', (2, 4, 1), None, states={'condition=broken': one(True), 'condition=whole': one(False)}, shape={'condition=broken': [*body, (2, 0, 6, 16, 46, 10)], 'condition=whole': [*body, (2, 0, 6, 30, 46, 10)]})


# --- The garden --------------------------------------------------------------------------------------------------------


@makes('manor_rose')
def manor_rose(k):
    """A rose nobody has cut back: long canes, few leaves. 0 still in flower, 1 with one last bud, 2 only hips and thorns, 3 dead canes."""
    def one(v: int):
        s = Thin(f'manor_rose_{v}')
        def canes(g: Growth, r):
            for i in range(5):
                x = g.w * (.40 + .05 * i)
                tx, ty = g.w * (.5 + (i - 2) * .20) + r.normal(0, 1.5), g.h * r.uniform(.06, .46)
                pts = [(x, g.h), (x + (tx - x) * .2, g.h * .62), (x + (tx - x) * .65, (g.h * .6 + ty) / 2), (tx, ty)]
                if v < 3: shoot(g, r, pts, size=(4.0, 2.4), t=(.15, .62), tn=HEDGED, kind='oval', every=(2.4, 3.0, 4.6)[v])
                else: g.stalk(pts, .8, STEM, .5)
                if v == 0 or v == 1 and i == 3:
                    for a, b in [(tx, ty), (tx + 3.4, ty + 3.6)][:1 + (v == 0 and i % 2)]:
                        for q, (dx, dy, z) in enumerate(((0, 0, 2.6), (-.7, -.4, 1.9), (.5, .3, 1.5), (0, -.1, .8))): g.dot(a + dx, b + dy, z * (1 if v == 0 else .7), BLOOM, (.22, .5, .72, .12)[q])
                elif v == 2: g.dot(tx, ty, 1.1, BLOOM, .4)
        for i, a in enumerate((20, 80, 140)): sheet(s, upright(8, 8, 20, 0, 20 - i * 1.6, a), canes, 'canes', v, i, both=True)
        return s
    k.states('manor_rose', {f'variant={v}': one(v) for v in range(4)}, shape=[])
    k.show('manor_rose row', *[(f'manor_rose[facing=north,variant={x}]', x, 0, 0) for x in range(4)])
