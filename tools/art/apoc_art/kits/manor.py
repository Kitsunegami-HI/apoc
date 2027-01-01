"""A western house in the hills, long empty: papered walls over a painted dado, tall windows, boards underfoot, plaster coming off the laths.

The paper is one sheet of the world, a figure to a block with every other column dropped by half; where it has come away one sees in turn its torn
backing, the plaster, and the laths the plaster hung on.
"""
from __future__ import annotations

import math

import numpy as np

from ..marks import *
from ..materials import *
from ..materials import tone
from ..surface import SS, Paint, Tone, noise, step
from . import makes
from .barriers import body, prism
from .medical import Solid
from .retail import clear, looks, shards
from .town import DAMP, LIME, OVER, SIDES, aside, at, cells, cube, drips, from_top, like, model, planks, splits, tex, tiers, wall, wash, within

PAPER = Tone('#56635c', '#6d7b72', '#838f86', '#98a298', '#afb6aa', of='paper')
FIGURE = Tone('#979c84', '#adb098', '#c0c2ab', of='paper')
BACKING = Tone('#8d8a7c', '#a9a595', '#c2beae', '#d5d2c3', of='paper')
PLASTER = Tone('#6d6a5f', '#868377', '#9f9b8e', '#b6b2a5', '#c9c6b9', of='plaster')
LATHS = Tone('#3d342a', '#574a3b', '#74644f', '#907d64', of='wood')
WALNUT = Tone('#3b3028', '#574739', '#705c4a', '#88735f', '#9f8c78', of='wood')
WHITED = Tone('#959689', '#afb0a3', '#c4c5b8', '#d2d2c6', of='plaster')


def damask(p: Paint, across: int = 32, down: int = 32) -> np.ndarray:
    """The figure: a flame over a pair of curling leaves on a stalk, one a block."""
    def petal(cx, cy, pts, side):
        return [(cx + side * x, cy + y) for x, y in pts]
    flame = [(0, -12), (1.6, -9), (3.2, -6), (3.3, -3), (2.0, -.6), (0, .8), (-2.0, -.6), (-3.3, -3), (-3.2, -6), (-1.6, -9)]
    leaf = [(1.2, 1.4), (3.0, -.8), (5.4, -3.6), (8.0, -4.4), (10.0, -2.8), (10.2, -.4), (8.6, .8), (8.2, -1.2), (6.6, -1.4), (5.6, .8), (6.6, 3.0), (4.2, 4.4), (2.0, 3.8)]
    low = [(.8, 5.2), (3.0, 5.4), (5.6, 7.4), (6.2, 9.8), (4.2, 9.2), (2.2, 8.4), (.9, 10.6)]
    tail = [(0, 5), (1.0, 8), (.7, 12), (0, 14), (-.7, 12), (-1.0, 8)]

    def fn(d, to):
        for i in range(p.w // across):
            for j in range(p.h // down):
                cx, cy = i * across + across / 2, j * down + down / 2 - 1 + (i % 2) * down / 2
                for poly in (flame, tail):
                    d.polygon([to(cx + x, cy + y) for x, y in poly], fill=255)
                for side in (1, -1):
                    for poly in (leaf, low):
                        d.polygon([to(*c) for c in petal(cx, cy, poly, side)], fill=255)
    m = p.draw(fn)

    def holes(d, to):                                                    # what is left open inside it
        for i in range(p.w // across):
            for j in range(p.h // down):
                cx, cy = i * across + across / 2, j * down + down / 2 - 1 + (i % 2) * down / 2
                d.polygon([to(cx + x, cy + y) for x, y in ((0, -8), (1.2, -5), (.9, -2.8), (0, -2), (-.9, -2.8), (-1.2, -5))], fill=255)
    return np.clip(m - p.draw(holes), 0, 1)


def papered() -> Paint:
    p = Paint(8, 8, 'manor paper').fill(PAPER, .5)
    wash(p, .7)
    p.lift((p.cloud(2.0, 'tooth', octaves=2) - .5) * .02)
    fig = damask(p)
    gone = step(p.cloud(46, 'faded', octaves=3), .30, .62)                # the light has taken it in places
    p.lay(FIGURE, fig * (.42 + .45 * gone), .5 + (p.cloud(9, 'gilt', octaves=2) - .5) * .5)
    p.lift(-np.clip(p.shift(fig, .6, .6) - fig, 0, 1) * .035, flat=True)
    p.joint(p.every(64, .8, 'x', .5), .05, .15)                           # the lengths meet every other block
    drips(p, 'long', 16, (60, 170), (4, 13), .20, DAMP, .8, 2.2)
    drips(p, 'thin', 18, (24, 90), (.8, 2.2), .26, DAMP, .6, .6)
    drips(p, 'pale', 8, (30, 90), (3, 8), .14, LIME, .5, 1.8)
    return p


def peel(v: int) -> Paint:
    """Where the paper has come away, as a joined set (16 pictures by which neighbours are bare too): the torn backing round the edge, the plaster under
    it, and in the middle of a wide place the laths. After {@code town.flakes}, whose borders it keeps to."""
    p = Paint(4, 4, 'manor peel', v, wrap=False)
    r = p.res
    u, w = p.x % r, p.y % r
    n = (p.x // r + 4 * (p.y // r)).astype(int)
    tile1 = lambda key, cell, **kw: np.tile(noise(r * SS, r * SS, cell * SS, 'manor', key, **kw), (4, 4))
    edge = np.minimum(np.minimum(u, r - u), np.minimum(w, r - w))
    inner = step(edge, 0, 8)
    own = lambda key, cell, **kw: tile1(key, cell, **kw) * (1 - inner) + p.cloud(cell, key, **kw) * inner
    dx, dy, wide, lean, size = [(2, -4, .7, .15, .30), (-4, 3, .6, -.25, .34), (4, 2, .85, .3, .28), (-3, -3, .65, .1, .36)][v]
    s = step(edge, 0, 13)
    a, b = u - 16 + dx * s, w - 16 + dy * s
    a, b = (a + b * lean * s) / (1 + (wide - 1) * s), b * (1 + (wide - 1) * s)
    uu, ww = a + 16, b + 16
    far = np.zeros_like(u)
    for bit, d in ((1, ww), (2, r - uu), (4, r - ww), (8, uu)):
        far += np.where(n & bit, 0, 1 / np.maximum(d, .5) ** 3)
    far = np.minimum(np.maximum(far, 1e-9) ** (-1 / 3), 12) / 12
    far = np.where(n == 15, .94, far)
    shape = own('shape', 12, octaves=5, rough=.58)
    m = far - (shape - .5) * 1.25
    size = .42 + (size - .42) * inner
    clear_ = step(np.where(n == 15, 9, far * 13), 1.2, 3.0)
    torn = step(m, size - .15, size - .12) * clear_                       # the paper's face off its backing
    bare = step(m, size, size + .02) * clear_                             # and the backing off the plaster
    lath = step(m - .55 * step(own('keep', 20, octaves=3), .40, .62), size + .22, size + .25) * bare
    grain, grit = own('grain', 7, octaves=5, rough=.62), own('grit', 1.6, octaves=2)
    p.fill(BACKING, .52 + (grain - .5) * .5)
    p.lay(PLASTER, bare, .55 + (grain - .5) * .55 + (grit - .5) * .16)
    keys = tile1('keys', 6, octaves=2)
    p.lay(DAMP, bare * (1 - lath) * step(own('damp', 14, octaves=3), .56, .8) * .30, .6)
    slat = (w + (keys - .5) * .8) % 5.3333                                # six laths a block, dark between
    p.lay('#1c1813', lath, of='wood')
    on = step(np.abs(slat - 2.67), 2.05, 1.7)
    row = np.floor(w / 5.3333).astype(int)
    shade = np.array([.42, .66, .5, .78, .36, .58, .5])[row]
    p.lay(LATHS, lath * on, np.clip(shade + (tile1('fibre', 3, octaves=3, stretch=.15) - .5) * .7, 0, 1))
    p.lift(lath * on * step(slat, 2.0, 1.0) * .05)
    nub = lath * (1 - on) * step(own('nub', 4, octaves=2), .50, .62)      # plaster still squeezed between them
    p.lay(PLASTER, nub, .5)
    up = lambda q, x, y: within(q, x, y, r)
    p.lift(-np.clip(torn - up(torn, .5, 1.0), 0, 1) * .10)                # its own thickness and shadow
    p.lift(-np.clip(bare - up(bare, .5, 1.4), 0, 1) * .10)
    p.lift(-np.clip(lath - up(lath, .8, 1.8), 0, 1) * .12)
    p.lay(BACKING, np.clip(torn - up(torn, -.5, -1.2), 0, 1) * (1 - bare) * .9, .95)    # the rag's edge curls out at the foot of the tear
    p.lay(PLASTER, np.clip(bare - up(bare, -.4, -.9), 0, 1) * (1 - lath) * .8, .95)
    p.lift(np.clip(lath - up(lath, -.4, -.8), 0, 1) * .06)
    return p.cut(1 - torn)


@makes('manor_wallpaper', 'manor_wallpaper_worn')
def manor_wallpaper(k):
    side = papered()
    top = like(side)
    from_top(top, .62, each=2.4, length=(8, 30))
    ends = [cube({'up': '#cap', 'down': '#under'})]
    textures = {'side': tex(k, 'manor_wallpaper', side), 'top': tex(k, 'manor_wallpaper_top', top), 'cap': at(k, 'town_wall_top'), 'under': at(k, 'town_wall_under')}
    sheets = {'side': (8, 8), 'top': (8, 8), 'cap': (8, 8), 'under': (4, 4)}
    model(k, 'manor_wallpaper', textures, sheets, ends, parts=tiers(foot='#side'))
    k.state('manor_wallpaper', {'': 'manor_wallpaper'}, False)
    names = []
    for v in range(2):
        name = 'manor_wallpaper_worn' if not v else f'manor_wallpaper_worn_{v + 1}'
        looks = {'peel': tex(k, name, peel(v)), 'peel2': tex(k, f'manor_wallpaper_worn_{"de"[v]}', peel(v + 2))}
        parts = [{'every': [axis, 2, i], 'elements': [cube({f: t for f in faces}, OVER)]} for i, t in enumerate(('#peel', '#peel2')) for axis, faces in (('x', SIDES[:2]), ('z', SIDES[2:]))]
        model(k, name, {**{a: b for a, b in textures.items() if a != 'top'}, **looks}, {**{a: b for a, b in sheets.items() if a != 'top'}, **{t: 'joined' for t in looks}},
              ends + [cube({f: '#side' for f in SIDES})], parts=parts, clear=True, item=None if not v else '')
        names.append(name)
    k.state('manor_wallpaper_worn', {'': names}, False)
    lone = {(1, 1), (5, 3), (5, 2), (6, 2), (6, 3), (5, 1), (4, 3), (4, 4), (5, 4), (2, 4), (6, 4)}
    k.show('manor_wallpaper_worn', *[('manor_wallpaper_worn' if (x, y) in lone else 'manor_wallpaper', x, y, 0) for x in range(8) for y in range(5)])


def boards() -> Paint:
    """Walnut boards a hand wide, laid once with varnish on: it lasts by the walls and in the grain, and is walked grey between."""
    p = Paint(8, 8, 'manor floor')
    v, own, luck = planks(p, p.x, p.y, 8, 64, 'manor', .5)
    light = p.lab[..., 0].copy()
    p.fill(WALNUT, np.clip(.50 + (light - light.mean()) * 2.0 + (own - .5) * .22, 0, 1))
    seam = np.maximum(p.every(8, 1.0, 'y', .5), 0)
    p.joint(seam, .06, .4)
    went = step(np.abs(p.cloud(90, 'went', octaves=2) - .5), .12, .03)
    p.lay('#6b6256', went * .38)
    p.lay(DUST, step(p.cloud(22, 'dust', octaves=4), .50, .86) * (1 - went) * .34, np.clip(.4 + (p.cloud(2.4, 'dl', octaves=2) - .5) * .7, 0, 1))
    p.lay(DAMP, p.patches(.10, 34, 'wet', edge=.12) * .4, .25)
    splits(p, 'manor', ((30, 52, 34), (150, 116, 40), (214, 20, 30), (96, 204, 36)))
    return p


@makes('manor_floor')
def manor_floor(k):
    p = boards()
    # plaster beneath: it is the ceiling of the room below
    model(k, 'manor_floor', {'up': tex(k, 'manor_floor', p), 'side': at(k, 'town_wood_slab'), 'down': at(k, 'manor_ceiling')}, {'up': (8, 8), 'side': (8, 8), 'down': (8, 8)}, [cube({'up': '#up', 'down': '#down', **{f: '#side' for f in SIDES}})])
    k.state('manor_floor', {'': 'manor_floor'}, False)
    k.show('manor_floor', *[('manor_floor', x, 0, z) for x in range(8) for z in range(8)])


def walnut(p: Paint) -> Paint:
    """The little town's stair boards in this house's wood."""
    light = p.lab[..., 0].copy()
    return p.fill(WALNUT, np.clip(.52 + (light - light.mean()) * 1.9, 0, 1))


@makes('manor_stairs')
def manor_stairs(k):
    from .town import in_the_shade, riser, tread, wooden_stairs
    ways = ('south', 'west', 'north', 'east')
    textures = {'floor': at(k, 'manor_floor'), 'riser': tex(k, 'manor_stairs_riser', walnut(riser(True))), 'side': tex(k, 'manor_stairs_side', walnut(riser(False))), 'under': at(k, 'town_roof_boards'),
                'shade': tex(k, 'manor_stairs_shade', walnut(in_the_shade())), **{f'tread_{w}': tex(k, f'manor_stairs_{w}', walnut(tread(w))) for w in ways}}
    sheets = {'floor': (8, 8), 'riser': (4, 2), 'side': (4, 2), 'under': (4, 4), 'shade': (2, 2), **{f'tread_{w}': (4, 4) for w in ways}}
    wooden_stairs(k, 'manor_stairs', textures, sheets)
    k.show('manor_stairs', *[(f'manor_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]', x, n, n) for x in range(3) for n in range(3)])


def ceiled() -> Paint:
    p = Paint(8, 8, 'manor ceiling').fill(WHITED, .56)
    wash(p, .35)
    p.lift((p.cloud(1.6, 'skim', octaves=2) - .5) * .02)
    ring = p.patches(.09, 46, 'leak', edge=.06, octaves=3)
    p.lay('#7c725a', ring * .26)
    p.lay('#6a5f48', np.clip(p.patches(.10, 46, 'leak', edge=.015, octaves=3) - p.patches(.085, 46, 'leak', edge=.015, octaves=3), 0, 1) * .5)
    for i, (x, y, n, a) in enumerate([(40, 30, 70, 20), (170, 96, 80, 200), (96, 190, 60, 300), (222, 214, 50, 80)]):
        p.lift(-p.crack(x, y, n, a, 'ceil', i, width=.5, wander=.45, fork=.10) * .15)
    return p


def fallen(v: int) -> Paint:
    """A hole in the ceiling, as a joined set for blocks that are all hole: sound plaster along what is whole, its broken edge, laths snapped off
    beyond it, then nothing."""
    p = Paint(4, 4, 'manor fallen', v, wrap=False)
    r = p.res
    u, w = p.x % r, p.y % r
    n = (p.x // r + 4 * (p.y // r)).astype(int)
    edge = np.minimum(np.minimum(u, r - u), np.minimum(w, r - w))
    inner = step(edge, 0, 7)
    shape = np.tile(noise(r * SS, r * SS, 11 * SS, 'fallen', octaves=4, rough=.6), (4, 4)) * (1 - inner) + p.cloud(11, 'shape', octaves=4, rough=.6) * inner
    far = np.full_like(u, 40.0)
    for bit, d in ((1, w), (2, r - u), (4, r - w), (8, u)): far = np.where(n & bit, far, np.minimum(far, d))
    m = far + (shape - .5) * 13
    plaster = step(m, 9.6, 9.2)
    row = np.floor(w / 5.3333).astype(int)                                # the laths run across, each broken where it liked
    reach = 13 + np.array([5, -1.5, 8, 2, 10, 0])[row % 6] + (shape - .5) * 6
    lath = step(np.abs(w % 5.3333 - 2.67), 2.0, 1.7) * step(far, reach + .3, reach - .3) * (1 - plaster)
    grain = p.cloud(6, 'grain', octaves=4)
    p.fill(WHITED, .52 + (grain - .5) * .18)
    p.lay('#7c725a', step(m, 5.0, 8.6) * plaster * .5)
    p.lay(PLASTER, step(m, 8.2, 8.8) * plaster, .9)
    p.lay(LATHS, lath, np.clip(np.array([.42, .62, .5, .74, .36, .56])[row % 6] + (p.cloud(3, 'fibre', octaves=3, stretch=.15) - .5) * .7, 0, 1))
    p.lift(-np.clip(lath * step(m, 13, 9.6), 0, 1) * .10)
    return p.cut(1 - np.maximum(plaster, lath))


@makes('manor_ceiling', 'manor_ceiling_broken')
def manor_ceiling(k):
    model(k, 'manor_ceiling', {'down': tex(k, 'manor_ceiling', ceiled()), 'side': at(k, 'town_wood_slab')}, {'down': (8, 8), 'side': (8, 8)}, [cube({'down': '#down', **{f: '#side' for f in (*SIDES, 'up')}})])
    k.state('manor_ceiling', {'': 'manor_ceiling'}, False)
    names = []
    for v in range(2):
        name = 'manor_ceiling_broken' + (f'_{v + 1}' if v else '')
        model(k, name, {'down': tex(k, name, fallen(v))}, {'down': 'joined'}, [{'from': [0, 0, 0], 'to': [16, .3, 16], 'faces': {'down': {'texture': '#down'}, 'up': {'texture': '#down'}}}], clear=True, item='' if v else None)
        names.append(name)
    k.state('manor_ceiling_broken', {'': names})
    k.shape('manor_ceiling_broken', [])
    hole = {(x, z) for x in range(2, 6) for z in range(2, 5)} - {(5, 2)} | {(3, 5)}
    k.show('manor_ceiling', *[('manor_ceiling_broken[facing=north]' if (x, z) in hole else 'manor_ceiling', x, 0, z) for x in range(8) for z in range(8)])


# --- Joinery ---------------------------------------------------------------------------------------------------------

WHITE_ = 'timber:#c3c0af'
DADO, TRIM, GILT = 'timber:#979f91', 'timber:#abb0a1', 'brass'
RAW = Tone('#4c4235', '#6a5e4c', '#877a65', '#a1957f', of='wood')


def shed(key: str, much: float = .10, cell: float = 7):
    """Painted wood that has let its paint go in flakes; the grain grey underneath."""
    def on(p):
        m = p.patches(much, cell, 'shed', key, edge=.02, octaves=4)
        p.lay(RAW, m, np.clip(.5 + (p.cloud(3, 'raw', key, octaves=3, stretch=.2 if p.w > p.h else 5) - .5) * .8, 0, 1))
        p.lift(-np.clip(m - p.shift(m, .5, .7), 0, 1) * .10)
        p.lift(np.clip(p.shift(m, .5, .7) - m, 0, 1) * .05)
        p.lay(DAMP, step(p.y / max(1, p.h) + (p.cloud(9, 'low', key, octaves=3) - .5) * .7, .72, 1.3) * .35, .6)
    return on


def mitred(s: Solid, line, x0: float, x1: float, mat, on=None, skip=()) -> None:
    """A moulding on a wall's face, drawn out along x, its ends cut slanting back to the wall: an end that faced along the wall would take its light
    from inside the next block, and be black."""
    at_ = lambda c, far: ((x1 - max(0, -c[0]) * 1.08) if far else (x0 + max(0, -c[0]) * 1.08), c[1], c[0])
    n = len(line)
    loops = [[at_(line[i], False), at_(line[i], True), at_(line[(i + 1) % n], True), at_(line[(i + 1) % n], False)] for i in range(n)]
    body(s, loops + [[at_(c, False) for c in line], [at_(c, True) for c in line]], mat, on, skip)


def cased(s: Solid, x0: float, x1: float, y0: float, y1: float, out: float, mat, on=None) -> None:
    """A board up a wall's face, its long edges slanting for the same reason."""
    w = out * 1.15
    prism(s, 'y', [(x0, .15), (x0 + w, -out), (x1 - w, -out), (x1, .15)], y0, y1, mat, on=on, skip=(3,))


@makes('manor_wainscot')
def manor_wainscot(k):
    """The wall below the paper: a skirting, a raised panel to a block, a rail one's hand runs along."""
    s = Solid('manor_wainscot', along='x', dirt=.6)
    s.box((0, 0, 0), (16, 16, 16), {'all': DADO, 'up': 'plaster', 'down': 'plaster'}, on={'north': shed('field', .07, 9)})
    prism(s, 'x', [(.3, 0), (.3, 3.8), (-.5, 3.6), (-.9, 3.0), (-1.3, 2.8), (-1.3, 0)], 0, 16, TRIM, on=shed('skirt', .16, 6), skip=(0,), row=True)
    prism(s, 'x', [(.3, 13.6), (.3, 16), (-2.0, 16), (-2.0, 15.2), (-1.4, 14.7), (-.8, 14.4), (-.5, 13.7)], 0, 16, TRIM, on=shed('rail', .14, 6), skip=(0,), row=True)
    for lo, hi in (((2.2, 5.0), (13.8, 5.8)), ((2.2, 11.6), (13.8, 12.4)), ((2.2, 5.8), (3.0, 11.6)), ((13.0, 5.8), (13.8, 11.6))):
        s.box((lo[0], lo[1], -.6), (hi[0], hi[1], .3), TRIM, on={'north': shed('bead', .12, 4)}, skip=('south',))
    s.box((4.4, 7.2, -.35), (11.6, 10.2, .3), DADO, on={'north': shed('raised', .10, 6)}, skip=('south',))
    k.prop('manor_wainscot', s, shape=[(0, 0, 0, 16, 16, 16)])
    k.show('manor_wainscot row', *[('manor_wainscot[facing=north]', x, 0, 0) for x in range(4)], *[('manor_wallpaper', x, y, 0) for x in range(4) for y in (1, 2)])


@makes('manor_cornice')
def manor_cornice(k):
    """The plaster moulding where wall meets ceiling; its back to the wall."""
    line = [(7.6, 16), (7.6, 14.9), (8.8, 14.3), (10.6, 13.4), (11.8, 11.8), (12.3, 10.4), (13.6, 9.8), (14.4, 8.6), (14.8, 7.4)]

    def on(p):
        p.fill(WHITED, np.clip(.62 + (p.cloud(12, 'w', octaves=3) - .5) * .3, 0, 1))
        p.lay('#7c725a', p.patches(.10, 14, 'stain', edge=.06) * .3)
        p.lift(-p.crack(p.w * .4, 0, p.h * 1.6, 80, 'gap', width=.5) * .14)
    def moulded(s, axis, x1, turn=lambda c: c, **row):
        # A strip for each edge: as one body the hollow ones would be taken for its inside
        for i, ((x, y), (u, v)) in enumerate(zip(line, line[1:])):
            prism(s, axis, [turn(c) for c in ((16, y), (x, y), (u, v), (16, v))], 0, x1, 'plaster', on=on, skip=(0, 2, 3), **row)
    def straight():
        s = Solid('manor_cornice', along='x', ground=False, dirt=.4)
        moulded(s, 'x', 16, row=True)
        return s
    s = straight()
    c = Solid('manor_cornice_corner', ground=False, dirt=.4)              # the wall goes on forward on its left hand, x = 16
    moulded(c, 'x', 16), moulded(c, 'z', 8)
    k.states('manor_cornice', {'variant=0': s, 'variant=1': c}, shape=[])
    k.show('manor_cornice row', *[('manor_cornice[facing=north,variant=0]', x, 0, 0) for x in range(3)], *[('manor_wallpaper', x, 0, 1) for x in range(3)])


@makes('manor_window')
def manor_window(k):
    """Three wide and four high: a pair of casements with six lights each and two over them. {@code broken}: what the years left of them."""
    W, H = 48, 64
    def one(broken: bool):
        s = Solid('manor_window' + ('_broken' if broken else ''), ground=False, dirt=.5, wear=.7)
        g = lambda key, much=.07: shed(key + str(broken), much, 11)
        # the lining of the hole, the casing on the wall in the room, its little cornice, the sill
        s.box((0, 0, 0), (1.4, H, 16), TRIM, on=g('jamb')), s.box((W - 1.4, 0, 0), (W, H, 16), TRIM, on=g('jamb2')), s.box((1.4, H - 1.4, 0), (W - 1.4, H, 16), TRIM, on=g('head'))
        cased(s, -4.2, 1.8, 1.4, H - 3.4, 1.3, TRIM, g('case')), cased(s, W - 1.8, W + 4.2, 1.4, H - 3.4, 1.3, TRIM, g('case2'))
        cased(s, -3.4, 1.0, 1.4, H - 3.4, 2.1, DADO, g('case3')), cased(s, W - 1.0, W + 3.4, 1.4, H - 3.4, 2.1, DADO, g('case4'))
        mitred(s, [(.2, H - 3.6), (.2, H + 1.1), (-2.3, H + 1.1), (-2.3, H - 3.6)], -6.0, W + 6.0, TRIM, g('lintel'), (0,))
        mitred(s, [(.35, H + .8), (.35, H + 4.2), (-4.8, H + 4.2), (-4.8, H + 3.4), (-3.7, H + 2.6), (-2.9, H + 1.6), (-2.6, H + .8)], -7.6, W + 7.6, TRIM, g('crown'), (0,))
        mitred(s, [(.7, -.4), (.7, 1.6), (-4.4, 1.6), (-4.4, -.4)], -7.4, W + 7.4, TRIM, g('sill', .16), (0,)), s.box((1.4, 0, .7), (W - 1.4, 1.5, 16.05), TRIM, on=g('sill2', .2))
        # outside, near the wall's face, a white surround: the wall is two blocks thick and the glass stands deep in it
        for lo, hi in (((0, 0), (3.6, H)), ((W - 3.6, 0), (W, H)), ((3.6, H - 3.6), (W - 3.6, H)), ((3.6, 0), (W - 3.6, 2.4))): s.box((*lo, 25), (*hi, 29), WHITE_, on=g(f'out{lo}'))
        s.box((22, 2.4, 25.6), (26, H - 3.6, 28.4), WHITE_, on=g('outpost')), s.box((3.6, 45.4, 25.6), (22, 48.6, 28.4), WHITE_, on=g('outbar')), s.box((26, 45.4, 25.6), (W - 3.6, 48.6, 28.4), WHITE_, on=g('outbar2'))
        z0, z1 = 9, 11.4
        s.box((1.4, 45.4, z0 - .4), (W - 1.4, 48.4, z1 + .4), TRIM, on=g('transom'))
        s.box((22.4, 1.6, z0 - .3), (25.6, 45.4, z1 + .3), TRIM, on=g('post')), s.box((22.8, 48.4, z0), (25.2, H - 1.4, z1), TRIM, on=g('post2'))
        lights, r = [], np.random.default_rng(11)
        for a, b in ((1.4, 22.4), (25.6, W - 1.4)):
            for lo, hi, rows in ((1.6, 45.4, 3), (48.4, H - 1.4, 1)):
                s.box((a, lo, z0), (a + 1.8, hi, z1), TRIM, on=g('stile')), s.box((b - 1.8, lo, z0), (b, hi, z1), TRIM, on=g('stile2'))
                s.box((a + 1.8, lo, z0), (b - 1.8, lo + 2.2, z1), TRIM, on=g('bottom', .12)), s.box((a + 1.8, hi - 1.8, z0), (b - 1.8, hi, z1), TRIM, on=g('top'))
                x0, x1, y0, y1 = a + 1.8, b - 1.8, lo + 2.2, hi - 1.8
                mid = (x0 + x1) / 2
                s.box((mid - .5, y0, z0 + .4), (mid + .5, y1, z1 - .4), TRIM, on=g('bar', .04))
                step_ = (y1 - y0) / rows
                for i in range(1, rows):
                    for xa, xb in ((x0, mid - .5), (mid + .5, x1)):
                        s.box((xa, y0 + step_ * i - .5, z0 + .4), (xb, y0 + step_ * i + .5, z1 - .4), TRIM, on=g('bar2', .04))
                for i in range(rows):
                    for xa, xb in ((x0, mid - .5), (mid + .5, x1)):
                        lights.append((xa, xb, y0 + step_ * i + (.5 if i else 0), y0 + step_ * (i + 1) - (.5 if i < rows - 1 else 0)))
        for i, (xa, xb, ya, yb) in enumerate(lights):
            q = [(xb, yb, 10.2), (xb, ya, 10.2), (xa, ya, 10.2), (xa, yb, 10.2)]
            how = r.random() if broken else 0
            if how < .30: s.quad(q, 'glass', on=clear(i, .55), both=True, detail=2)
            elif how < .86: shards(s, q, i, int(r.integers(9, 14)), .22 + .38 * r.random(), .42)
        return s
    whole, broken = one(False), one(True)
    body = [(0, 0, 0, 48, 2, 16), (0, 0, 0, 2, 64, 16), (46, 0, 0, 48, 64, 16), (0, 62, 0, 48, 64, 16), (2, 45, 8, 46, 49, 12), (22, 2, 8, 26, 45, 12)]
    k.big('manor_window', (3, 4, 1), None, states={'condition=broken': broken, 'condition=whole': whole}, shape={'condition=broken': body, 'condition=whole': [*body, (2, 2, 9, 46, 62, 11)]})


def sheer(p: Paint) -> None:
    """Keeps what is half clear so; pictures are cut out hard otherwise."""
    p.image = lambda **kw: Paint.image(p, **{**kw, 'hard': False})


class Net(Solid):
    """A Solid of cloth one sees through: its half-clear parts stay so."""

    def models(self, texture, size=None, free=False):
        out = super().models(texture, size, free)
        for m in out.values():
            m['ambientocclusion'], m['render_type'] = False, 'minecraft:translucent'
        return out


@makes('manor_curtain')
def manor_curtain(k):
    """Net that hung at a tall window, gone to rags: gathered on its rod, and blown a little way into the room."""
    W, H = 32, 64

    def hung(name: str, blown: float, other: bool = False):
        s = Net(name, ground=False, dirt=0, wear=0)
        A, B = 14, 12
        def point(i, j):
            u, v = i / A, j / B                                           # across the cloth, down it
            open_ = v ** 1.5
            x = 1.0 + u * (13 + 15 * open_) + blown * 8 * open_ * u
            fold = math.sin(u * 3.6 * 2 * math.pi + 1.3 * v) * (1.6 - .7 * open_)
            z = 13.2 + fold - blown * (17 * v ** 1.9 * (.4 + .6 * u) + 2.4 * math.sin(v * 4.4 + u * 2) * v)
            y = 61 - v * (58 - blown * 13 * u * v ** 1.4)
            return (W - x if other else x, y, z)
        def weave(i, j):
            def on(p):
                X, Y = i + (p.x / max(1, p.w) if other else 1 - p.x / max(1, p.w)), j + p.y / max(1, p.h)   # the whole cloth's own measure, in panels
                n = sum(a * np.sin(X * fx + Y * fy + ph) for a, fx, fy, ph in ((.30, 1.9, 1.1, .3), (.24, 3.7, -2.3, 2.1), (.2, .9, 3.9, 4.0), (.14, 6.1, 4.7, 1.2)))
                wave = np.sin((X / A) * 3.6 * 2 * np.pi)
                p.fill('#c9c8bb', of='cloth')
                p.lift(wave * .05, flat=True)
                p.lift(-(p.every(4, .8, 'x', .5) + p.every(4, .8, 'y', .5)) * .035, flat=True)
                p.lay('#8d8671', step(Y + n * 1.4, 8.6, 13.5) * .55)      # dirt drawn up from the hem
                hem = B - .5 - .8 * np.abs(np.sin(X * .8 + .6)) - n * .7 - 2.2 * step(X, 8.5, 11) * step(X, 13, 11.6)
                gone = step(Y, hem - .04, hem + .04)
                for cx, cy, ax, ay, tilt in ((5.6, 7.0, 1.0, 1.5, .3), (9.8, 4.6, .45, 1.0, -.2), (2.4, 9.2, .5, .8, -.35)):
                    dx_, dy_ = X - cx, Y - cy
                    gone = np.maximum(gone, step(np.hypot((dx_ + dy_ * tilt) / ax, dy_ / ay) + n * .35, 1.02, .98))
                gone = np.maximum(gone, step(np.abs(X - 7.9 - .25 * np.sin(Y * 1.7)), .10, .05) * step(Y, 8.2, 8.6))
                p.cut(np.maximum(gone, .30 - .12 * wave))
                sheer(p)
            return on
        for i in range(A):
            for j in range(B):
                q = [point(i + 1, j), point(i + 1, j + 1), point(i, j + 1), point(i, j)]
                s.quad(q[::-1] if other else q, 'cloth:#c9c8bb', on=weave(i, j), both=True)
        s.cyl('x', (62.2, 13.2), .7, 0, W, GILT, sides=8)                 # its rod, a ball at the near end
        s.cyl('x', (62.2, 13.2), 1.3, *((W - .1, W + 1.6) if other else (-1.6, .1)), GILT, sides=8)
        s.box(((W - 2.6) if other else 1.6, 61.5, 13.9), ((W - 1.6) if other else 2.6, 62.9, 16), GILT)
        return s
    k.big('manor_curtain', (2, 4, 1), None, states={'variant=0': hung('manor_curtain_0', .15), 'variant=1': hung('manor_curtain_1', 1.0), 'variant=2': hung('manor_curtain_2', .15, True), 'variant=3': hung('manor_curtain_3', 1.0, True)}, shape=[], hollow=True)


@makes('manor_curtain_rod')
def manor_curtain_rod(k):
    """Brass, with a ball where it ends; along the top of a window, its brackets into the wall behind."""
    s = Solid('manor_curtain_rod', along='x', ground=False, dirt=.4)
    s.cyl('x', (13.2, 13.2), .7, 0, 16, GILT, sides=8, caps=(False, False))
    for side, x in (('west', -1.6), ('east', 15.9)):
        with s.only(**{side: False}): s.cyl('x', (13.2, 13.2), 1.3, x, x + 1.7, GILT, sides=8)
    with s.only(every=('x', 2)): s.box((7.4, 12.5, 13.9), (8.4, 13.9, 16), GILT)
    k.prop('manor_curtain_rod', s, shape=[])


@makes('manor_doorway')
def manor_doorway(k):
    """The casing of a door that is gone: two wide and four high, a cornice over it, the lining going on into the dark."""
    W, H = 32, 60
    s = Solid('manor_doorway', ground=False, dirt=.6, wear=.7)
    g = lambda key, much=.08: shed(key, much, 11)
    s.box((0, 0, 0), (1.6, H, 16), TRIM, on=g('jamb')), s.box((W - 1.6, 0, 0), (W, H, 16), TRIM, on=g('jamb2')), s.box((1.6, H - 1.6, 0), (W - 1.6, H, 16), TRIM, on=g('head'))
    s.box((0, H, .5), (W, 64, 16), DADO, on=g('over'))
    for x0, x1, a, b, c, d in ((-4.4, 1.6, -3.4, 1.0, -5.4, 1.6), (W - 1.6, W + 4.4, W - 1.0, W + 3.4, W - 1.6, W + 5.4)):     # none reaches into the opening: from behind they are hollow
        cased(s, x0, x1, 4.4, H - 1.4, 1.3, TRIM, g(f'case{x0}')), cased(s, a, b, 4.4, H - 1.4, 2.1, DADO, g(f'flat{x0}'))
        cased(s, c, d, 0, 4.6, 2.6, TRIM, g(f'plinth{x0}', .2))
    mitred(s, [(.2, H - 1.6), (.2, H + 1.6), (-2.6, H + 1.6), (-2.6, H - 1.6)], -7.0, W + 7.0, TRIM, g('lintel'), (0,))
    mitred(s, [(.35, H + 1.4), (.35, 64.4), (-5.0, 64.4), (-5.0, 63.6), (-4.0, 62.9), (-3.1, 62.2), (-2.9, H + 1.4)], -10.0, W + 10.0, TRIM, g('crown'), (0,))
    k.big('manor_doorway', (2, 4, 1), s, shape=[(0, 0, 0, 2, 64, 16), (30, 0, 0, 32, 64, 16), (2, 58, 0, 30, 64, 16)], hollow=True)


@makes('manor_portrait')
def manor_portrait(k):
    """A gilt frame two blocks square, a picture in it that has gone dark; one hangs crooked, one has only its frame left."""
    def one(name: str, tilt: float, empty: bool):
        s = Solid(name, ground=False, dirt=.5, wear=.8)
        gild = lambda p: (p.fill('#6f6243', of='brass'), p.lift((p.cloud(5, 'gilt', octaves=3) - .5) * .16), p.lay('#4a4030', p.patches(.16, 6, 'worn', edge=.04) * .8, of='wood'))
        def canvas(p):
            p.fill('#3a372e', of='paint'), p.lift((p.cloud(16, 'sky', octaves=3) - .5) * .10)
            cx, w, h = p.w / 2, p.w, p.h
            p.lay('#232019', p.draw(lambda d, to: d.polygon([to(cx - w * .30, h), to(cx - w * .24, h * .66), to(cx - w * .10, h * .54), to(cx + w * .10, h * .54), to(cx + w * .24, h * .66), to(cx + w * .30, h)], fill=255), .4))
            p.lay('#8f8066', p.draw(lambda d, to: d.ellipse([*to(cx - w * .10, h * .26), *to(cx + w * .10, h * .53)], fill=255), .6) * .8)
            p.lay('#2a241b', p.draw(lambda d, to: d.pieslice([*to(cx - w * .125, h * .22), *to(cx + w * .125, h * .50)], 170, 370, fill=255), .4))
            p.lay('#6d6a5f', p.patches(.12, 9, 'bloom', edge=.12) * .4)
            for i, (x, y, a) in enumerate(((.2, .3, 40), (.8, .7, 200), (.6, .15, 100))): p.lift(-p.crack(w * x, h * y, w * .5, a, 'craze', i, width=.4) * .10)
        with s.turned(('z', tilt, (16, 26, 15))):
            for lo, hi in (((3.0, 2.0), (29.0, 5.6)), ((3.0, 26.4), (29.0, 30.0)), ((3.0, 5.6), (6.6, 26.4)), ((25.4, 5.6), (29.0, 26.4))):
                s.box((*lo, 13.2), (*hi, 15.4), GILT, on=gild)
            for lo, hi in (((5.6, 4.6), (26.4, 5.9)), ((5.6, 26.1), (26.4, 27.4)), ((5.6, 5.9), (6.9, 26.1)), ((25.1, 5.9), (26.4, 26.1))):
                s.box((*lo, 12.6), (*hi, 14.0), GILT, on=gild)
            if not empty: s.box((6.8, 5.8, 14.3), (25.2, 26.2, 14.9), {'all': 'timber:#4a4133', 'north': 'canvas'}, on={'north': canvas}, detail=1.5)
        return s
    k.big('manor_portrait', (2, 2, 1), None, states={'variant=0': one('manor_portrait_0', 3.0, False), 'variant=1': one('manor_portrait_1', -7.0, True)}, shape=[], hollow=True)


@makes('manor_scraps')
def manor_scraps(k):
    """What has come off the walls and the ceiling: curls of paper, face or back up, cakes of plaster, a lath or two."""
    def one(i: int):
        s, r = Solid(f'manor_scraps_{i}', ground=False, dirt=.2, wear=.4), np.random.default_rng(40 + i)
        for n in range(5):
            x, z, a, w = 2 + r.random() * 12, 2 + r.random() * 12, r.random() * 360, 1.6 + r.random() * 2.6
            pts = [(math.cos(t) * w * (.7 + .5 * r.random()), math.sin(t) * w * (.6 + .5 * r.random())) for t in np.linspace(0, 2 * math.pi, 6)[:-1]]
            with s.turned(('y', a, (0, 0, 0)), move=(x, .06 + n * .13, z)):
                prism(s, 'y', pts, 0, .35 + r.random() * .5, 'plaster', on=lambda p: p.fill(PLASTER, np.clip(.62 + (p.cloud(4, 'c', octaves=3) - .5) * .5, 0, 1)), skip=(5,))
        for n in range(3):                                               # paper: a strip that rolls up at one end
            x, z, a, w, l = 3 + r.random() * 10, 3 + r.random() * 10, r.random() * 360, 2.4 + r.random() * 2.2, 5 + r.random() * 4
            face = r.random() < .5
            def on(p, face=face):
                p.fill(PAPER if face else BACKING, np.clip(.58 + (p.cloud(4, 'f', octaves=3) - .5) * .4, 0, 1))
                if face: p.lay(FIGURE, p.patches(.25, 5, 'fig', edge=.03) * .7)
            line = [(0, .1), (l * .5, .14 + r.random() * .3), (l * .78, .5 + r.random() * .4), (l * .95, 1.4 + r.random()), (l * .84, 2.4 + r.random() * .5)]
            with s.turned(('y', a, (l / 2, 0, 0)), move=(x - l / 2, .8 + n * .12, z)):
                for (xa, ya), (xb, yb) in zip(line, line[1:]): s.quad([(xa, ya, w / 2), (xa, ya, -w / 2), (xb, yb, -w / 2), (xb, yb, w / 2)], 'card', on=on, both=True)
        if i % 2:
            with s.turned(('y', 30 + i * 47, (8, 0, 8)), ('z', 2, (8, 0, 8))): s.box((1, .9, 7.5), (15, 1.4, 8.4), 'timber:#74644f')
        return s
    k.shape('manor_scraps', [])
    looks(k, 'manor_scraps', {'': [one(i) for i in range(4)]})


@makes('manor_puddle')
def manor_puddle(k):
    """Rain that came in, on the floor: a film to lay over any, its shore by which neighbours are wet too."""
    p = Paint(4, 4, 'manor puddle', wrap=False)
    r = p.res
    u, w, n = p.x % r, p.y % r, (p.x // r + 4 * (p.y // r)).astype(int)
    edge = np.minimum(np.minimum(u, r - u), np.minimum(w, r - w))
    inner = step(edge, 0, 9)
    tile1 = np.tile(noise(r * SS, r * SS, 13 * SS, 'puddle', octaves=3), (4, 4))
    shape = tile1 * (1 - inner) + p.cloud(13, 'shape', octaves=3) * inner
    far = np.zeros_like(u)
    for bit, d in ((1, w), (2, r - u), (4, r - w), (8, u)): far += np.where(n & bit, 0, 1 / np.maximum(d, .5) ** 3)
    far = np.where(n == 15, 1.6, np.minimum(np.maximum(far, 1e-9) ** (-1 / 3), 16) / 12)
    m = far - shape * .95
    deep, shore = step(m, .10, .34), step(m, .02, .07)
    sheer(p)
    p.fill('#454d49', of='glass')
    p.cut(1 - shore * (.26 + .26 * deep))
    k.picture('textures/block/manor_puddle.png', p)
    k.json('models/block/manor_puddle.json', {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'render_type': 'minecraft:translucent', 'ambientocclusion': False,
                                             'textures': {'particle': at(k, 'manor_puddle'), 'up': at(k, 'manor_puddle')}, 'sheets': {'up': 'joined'},
                                             'elements': [{'from': [0, 0, 0], 'to': [16, .12, 16], 'faces': {'up': {'texture': '#up'}}}]})
    k.state('manor_puddle', {'': 'manor_puddle'})
    k.shape('manor_puddle', [])
    k.json('models/item/manor_puddle.json', {'parent': at(k, 'manor_puddle')})
    k.show('manor_puddle', *[('manor_floor', x, 0, z) for x in range(5) for z in range(5)], *[('manor_puddle[facing=north]', x, 1, z) for x, z in ((1, 1), (2, 1), (2, 2), (3, 2), (1, 2), (2, 3), (3, 1))])
