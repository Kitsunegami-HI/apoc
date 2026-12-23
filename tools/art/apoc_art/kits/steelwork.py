"""Steel: containers, trusses, catwalks and their rails, fences, ducts, pipes, the wharf's ironware."""
from __future__ import annotations

import math

import numpy as np

from .. import materials
from ..marks import *
from ..marks import runs as _runs
from ..materials import DUST, GRIME, IRON, MOSS, STEEL, mat, tone
from ..solid import Mat, num
from ..solid import Solid as _Solid
from ..stuff import named
from ..surface import SS, Paint, Tone, step
from . import FULL, makes

OUT = {'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}

# --- What the steel here is made of -----------------------------------------------------------------------------------
#
# Bars, tubes and plates are a few texels wide: a material that is mottled at that size comes out as speckle. So the metals
# of this family are quieter than the common ones, and their rust is a wet brown rather than orange; where there is rust it
# is put there, under a bolt or a seam.

RUST = Tone('#2c2019', '#493225', '#674834', '#84624a', '#a1846b')
OLD = Tone('#211e1c', '#352f2c', '#4c443f', '#675c54', '#847a6f')
ZINC = Tone('#474e4e', '#666d6b', '#858b87', '#a1a59e', '#bbbdb3')


def weep(p: Paint, xs, y: float = 0, length=(5, 16), width=(0.8, 2), colour=RUST, strength: float = 0.5) -> None:
    _runs(p, xs, y, length, width, colour, strength)


def _quiet(colour: Tone, key: str, base: float = .52, rust: float = 0.0, broad: float = .06) -> Paint:
    p = Paint(2, 2, 'quiet', key).fill(colour, base)
    p.lift((p.cloud(34, 'broad', octaves=2) - .5) * broad)
    p.lift((p.cloud(9, 'mid', octaves=2) - .5) * broad * .4)
    if rust:
        n = p.cloud(24, 'rust', octaves=3)
        q = np.quantile(n, 1 - rust)
        p.lay(RUST, step(n, q - .14, q + .08) * .55, .45 + (p.cloud(8, 'rt', octaves=2) - .5) * .4)
    return p


def _rope() -> Paint:
    """Laid rope: a strand goes over every fourth texel, and that is all of it that can be seen at this size."""
    p = Paint(2, 2, 'rope').fill(Tone('#5b523f', '#786d54', '#93876b', '#aa9f82'), .5)
    t = (p.x + p.y * .5) % 4 / 4
    p.lift(-step(np.abs(t - .5), .3, .5) * .085)
    p.lift((p.cloud(26, 'b', octaves=2) - .5) * .07)
    return p


OWN = {
    'zinc': lambda: Mat(lambda: _quiet(ZINC, 'zinc', .5), edge=.06, grime=.5),
    'steel': lambda: Mat(lambda: _quiet(STEEL, 'steel', .56), edge=.09, grime=.45),
    'iron': lambda: Mat(lambda: _quiet(IRON, 'iron', .55), edge=.1, grime=.35),
    'rust': lambda: Mat(lambda: _quiet(RUST, 'rust', .48, broad=.12), edge=.07, grime=.3),
    'old': lambda: Mat(lambda: _quiet(OLD, 'old', .5, .3, .1), edge=.09, grime=.3),
    'rope': lambda: Mat(_rope, edge=0, grime=.4),
    'lagging': lambda: Mat(lambda: _quiet(tone('#8b897b'), 'lagging', .5, broad=.06), edge=.03, grime=.6),
}
MADE: dict[str, Mat] = {}


@named
def own(name: str) -> Mat:
    """This family's metals and paints by name; all else as everywhere."""
    if name not in MADE:
        kind, _, colour = name.partition(':')
        if name in OWN:
            MADE[name] = OWN[name]()
        elif kind == 'paint':
            MADE[name] = Mat(lambda: materials._paint(tone(colour), 'steelwork' + colour, rust=.006), edge=.075, chip=RUST, chips=.22, grime=.5)
        else:
            MADE[name] = mat(name)
    return MADE[name]


class Solid(_Solid):
    def bake(self, mats=None):
        return super().bake(mats or own)


# --- Containers ----------------------------------------------------------------------------------------------------
#
# A container is the port's brick: ten blocks by five, thousands of them. Its sheet is painted eight blocks square and
# lies over the world, so the ribs and the marks run on; the frame (corner posts, castings, bottom rail) is built, stands
# proud of the sheet, and shows only where the container ends. The roof block knows nothing of the colour under it, so the
# top of every container is of the same bleached livery, its door ends too.

LIVERY = {'red': '#724c42', 'blue': '#53636a', 'green': '#54645a', 'yellow': '#93825e'}
PALE = '#96978b'


def _ribs(p: Paint, dents=(), pitch: float = 8.0, deep: float = 1.0, across: str = 'x') -> np.ndarray:
    """Pressed corrugation, a flat out, a fall, a flat in and a rise to each pitch, bent where the sheet is dented. Returns the
    mask of the flats that stand out (what other things scrape against)."""
    x, y = (p.x, p.y) if across == 'x' else (p.y, p.x)
    w, h = (p.w, p.h) if across == 'x' else (p.h, p.w)
    push = np.zeros_like(x)
    for cx, cy, r, a in dents:
        dx, dy = (x - cx + w / 2) % w - w / 2, (y - cy + h / 2) % h - h / 2
        g = np.exp(-(dx * dx + dy * dy * .7) / (2 * r * r))
        push += a * g
        p.lift(-g * .05 * step(dy + dx * .6, r * .9, -r * .9) + g * .055 * step(dy + dx * .6, -r * .2, r * .9))
    f = ((x + push) % pitch) / pitch
    s = .045
    band = lambda a, b: step(f, a - s, a + s) * step(f, b + s, b - s)
    crest = band(.02, .26) + step(f, 1 - s, 1)
    p.lift(np.clip(crest, 0, 1) * .03 * deep)
    p.lift(-band(.26, .5) * .105 * deep)
    p.lift(-band(.5, .76) * .05 * deep)
    p.lift(band(.76, 1.0) * .045 * deep)
    p.lift(band(.0, .07) * .05 * deep)
    return np.clip(crest, 0, 1)


def _scrapes(p: Paint, crest: np.ndarray, count: int, key: str, colour: Tone = RUST, long=(26, 90)) -> None:
    """Where another box was dragged past: a level scar over the flats that stand out, and what has run down from it."""
    r = p.rng('scrape', key)
    n = p.cloud(5, 'scrape', key, octaves=3)
    m = np.zeros_like(p.x)
    xs, tops = [], []
    for _ in range(count):
        x, y, w, h, lean = r.random() * p.w, r.random() * p.h, r.uniform(*long), r.uniform(1.6, 5), r.normal(0, .03)
        dx, dy = (p.x - x) % p.w, (p.y - y - ((p.x - x) % p.w) * lean + p.h / 2) % p.h - p.h / 2
        m = np.maximum(m, step(dx, 0, 6) * step(dx, w, w - 10) * step(np.abs(dy), h / 2 + 1, h / 2 - .6))
        for k in range(int(w / 9)):
            xs.append((x + r.random() * w) % p.w)
            tops.append((y + h * .3) % p.h)
    m = m * step(n, .3, .52) * (.18 + .82 * crest)
    p.lay(colour, m * .85, .35 + n * .45)
    for y in sorted(set(tops)):
        p.lay(colour, p.runs('scar', key, y, xs=[x for x, t in zip(xs, tops) if t == y], top=y, length=(6, 26), width=(.8, 2)) * .42, .5)


def _stencil(p: Paint, words: str, x: float, y: float, size: float, strength: float = .7) -> None:
    text(p, words, x, y, size, '#c9c6b6', worn=.16, gap=.6, strength=strength, t=.55)


def _livery(p: Paint, colour: str) -> None:
    """The big pale marks of a line nobody remembers; numbers and bars, no words. One mark to sixteen blocks."""
    pale = tone('#c4c1b1')
    worn = 1 - step(p.cloud(13, 'logo', octaves=4), .5, .7) * .8
    k = .62
    if colour == 'red':
        ring = lambda cx, cy, a, b: step(np.hypot(p.x - cx, p.y - cy), a + .5, a - .5) * step(np.hypot(p.x - cx, p.y - cy), b - .5, b + .5)
        p.lay(pale, (ring(110, 84, 36, 24) * (1 - p.box(60, 77, 160, 91, .4)) + p.box(80, 80, 140, 88, .4)) * worn * k, .5)
        _stencil(p, '307418', 300, 150, 15)
        _stencil(p, '2261', 300, 170, 10, .5)
        _stencil(p, '66120', 440, 40, 12, .5)
    elif colour == 'blue':
        for i in range(3):
            d = p.x - 330 - i * 22 + (p.y - 60) * .55
            p.lay(pale, step(d, 0, 1) * step(d, 14, 13) * step(p.y, 96, 97) * step(p.y, 156, 155) * worn * k, .5)
        _stencil(p, '604112', 60, 60, 15)
        _stencil(p, '4561', 60, 80, 10, .5)
        _stencil(p, '30480', 180, 200, 12, .5)
    elif colour == 'green':
        for i in range(2):
            d = np.abs(p.y - 170) + p.x - 200 - i * 24
            p.lay(pale, step(d, 0, 1) * step(d, 13, 12) * step(np.abs(p.y - 170), 30, 29) * worn * k, .5)
        _stencil(p, '851230', 380, 60, 15)
        _stencil(p, '2261', 380, 80, 10, .5)
        _stencil(p, '9 1 7', 40, 90, 12, .5)
    else:
        for y0, y1 in ((60, 66), (71, 93), (98, 104)):
            p.lay(pale, p.box(270, y0, 380, y1, .5) * worn * k, .5)
        _stencil(p, '119075', 70, 180, 15)
        _stencil(p, '4561', 70, 200, 10, .5)
        _stencil(p, '24000', 430, 170, 12, .5)


def _container_side(colour: str) -> Paint:
    p = Paint(16, 8, 'container', colour)
    p.fill(tone(LIVERY[colour]), .5)
    r = p.rng('dents')
    dents = [(r.random() * p.w, r.random() * p.h, r.uniform(8, 17), r.uniform(1.2, 2.8) * r.choice([-1, 1])) for _ in range(5)]
    _livery(p, colour)
    p.lay(tone('#92948c'), step(p.cloud(64, 'chalk', octaves=5, stretch=1.6), .4, 1.0) * .32, .55)
    p.lift((p.cloud(44, 'broad', octaves=3, stretch=2) - .5) * .08)
    crest = _ribs(p, dents)
    p.lay(GRIME, p.runs('drip', count=90, length=(30, 120), width=(1.5, 5), soft=.9) * (.14 + .2 * (1 - crest)), .8)
    p.lay(GRIME, step(p.cloud(30, 'low', octaves=4), .5, .95) * (1 - crest) * .3, .6)
    # The wet stays in the hollows: there the paint lifts, in long blisters, and rust runs from them.
    n = p.cloud(22, 'blister', octaves=5, rough=.55, stretch=2.6) - crest * .16
    q = np.quantile(n, .985)
    p.lay(RUST, step(n, q - .16, q) * .34, .7)
    p.lay(RUST, step(n, q - .015, q + .03) * .8, .3 + p.cloud(4, 'bt', octaves=3) * .5)
    p.lay(RUST, p.runs('rust', count=22, length=(18, 80), width=(.9, 2.6)) * .4, .6)
    _scrapes(p, crest, 9, colour)
    return p


def _roof_side() -> Paint:
    """The top course: bleached, rust hanging from the rail above it, the paint below it showing where the two coats meet."""
    p = Paint(8, 1, 'container', 'roofside')
    p.fill(tone(PALE), .5)
    p.lift((p.cloud(40, 'broad', octaves=3) - .5) * .07)
    crest = _ribs(p, [(70, 20, 8, 2.4), (190, 14, 10, -2)])
    p.lay(GRIME, p.runs('drip', count=26, top=4, length=(14, 40), width=(1.4, 5), soft=.9) * .3, .8)
    p.lay(RUST, p.runs('rust', count=22, top=6, length=(8, 26), width=(.9, 3)) * .5, .6)
    p.lay(GRIME, step(p.y + (p.cloud(6, 'seam', octaves=3) - .5) * 3, 29.6, 31.4) * .5, .6)
    return p


def _roof_top() -> Paint:
    """Bleached paint. Water lies in the low ribs: there it is grey with silt, brown where the paint has gone, and here and
    there green; so all of it is drawn out along the ribs, and none of it is a blot."""
    p = Paint(16, 16, 'container', 'rooftop')
    p.fill(tone(PALE), .46)
    p.lift((p.cloud(90, 'broad', octaves=3) - .5) * .1)
    r = p.rng('dents')
    crest = _ribs(p, [(r.random() * p.w, r.random() * p.h, r.uniform(16, 34), r.uniform(-1.6, 1.6)) for _ in range(7)], pitch=16, deep=.55)
    low = 1 - crest
    along = p.cloud(26, 'along', octaves=4, stretch=5)
    where = p.cloud(120, 'where', octaves=3)
    p.lay(GRIME, step(along * .6 + where * .5, .4, .95) * low * .5, .8)
    n = along * .55 + where * .6
    p.lay(RUST, step(n, .55, .95) * (.1 + .4 * low), .7)
    p.lay(RUST, step(n, .76, .92) * (.12 + .72 * low), .35 + p.cloud(18, 'pt', octaves=3) * .35)
    p.lay(RUST, step(n, .92, .99) * .5, .3)
    m = p.cloud(34, 'moss', octaves=4, stretch=4) * .6 + p.cloud(150, 'mossy', octaves=2) * .5
    p.lay('#4b5139', step(m, .78, .9) * low * .75)
    for x in (128, 384):                                                # two sheets meet: a weld across the ribs
        p.lift(p.box(-9, x - .5, 999, x + .7, .3) * .05 - p.box(-9, x + .7, 999, x + 1.8, .4) * .1)
        p.lay(RUST, p.box(-9, x - .8, 999, x + 2, .5) * step(p.cloud(14, 'weld', octaves=3), .4, .8) * .6, .5)
    return p


def _inside(kind: str) -> Paint:
    """Within: the ply floor and the bare ceiling."""
    p = Paint(4, 4, 'container', 'in', kind)
    if kind == 'floor':
        ply = Tone('#40372c', '#5d513f', '#786a54', '#92836a')
        p.fill(ply, .45)
        n = p.cloud(24, 'grain', octaves=4)
        p.lift((n - .5) * .06 + np.sin((p.y + n * 14) * 1.3) * .012)
        g = p.rng('sheets').random(8)
        k = (p.y // 32).astype(int)
        p.lift((g[k % 8] - .5) * .05)
        p.lift(-np.maximum(p.every(32, 1.0, 'y'), p.every(64, 1.0, 'x', 20)) * .14)
        for y in np.arange(5, 128, 32):
            for x in np.arange(8, 128, 16):
                bolt(p, x, y, .8)
        p.lay(GRIME, p.patches(.25, 26, 'oil', edge=.3) * .45, .5)
        p.lay('#8d8675', p.patches(.3, 30, 'worn', edge=.5) * .22)
    else:
        p.fill(tone('#8b8d84'), .4)
        _ribs(p, pitch=16, deep=.8)
        p.lay(RUST, step(p.cloud(26, 'r', octaves=5), .62, .85) * .6, .4)
        p.lift(-.03)
    return p


def _rail(colour: str) -> Paint:
    """The bottom rail, eight blocks of it (the lowest 3.6 of 16): scraped by forks, rust along its foot, fork pockets."""
    p = Paint(8, 1, 'container', 'rail', colour)
    p.fill(tone(LIVERY.get(colour, colour)), .38)
    p.lift((p.cloud(30, 'b', octaves=2) - .5) * .06)
    y0 = 32 - 7.2
    n = p.cloud(26, 'rust', octaves=3)
    p.lay(RUST, step(n + step(p.y, 25, 32) * .4, .62, 1.05) * .5, .65)
    p.lay(RUST, step(n + step(p.y, 25, 32) * .55, .9, 1.15) * .85, .3 + p.cloud(12, 't', octaves=2) * .35)
    p.lift(p.box(-9, y0, 999, y0 + 1, .2) * .08 - p.box(-9, 30.8, 999, 33, .3) * .07)
    for x in (52, 84):
        p.lay('#1d1f20', p.box(x, 26.3, x + 15, 30.8, .4), .5)
        p.lift(p.box(x - 1, 30.8, x + 16, 31.6, .2) * .12 - p.box(x - 1, 25.4, x + 16, 26.2, .2) * .06)
        p.lay(STEEL, p.box(x - 2, 25.2, x + 17, 26.1, .4) * .5, .7)     # bare where the forks strike it
    return p


def _top_rail() -> Paint:
    p = Paint(8, 1, 'container', 'toprail')
    p.fill(tone(PALE), .44)
    p.lift((p.cloud(30, 'b', octaves=2) - .5) * .06)
    n = p.cloud(26, 'rust', octaves=3)
    p.lay(RUST, step(n + step(p.y, 1, 7) * .3, .6, 1.05) * .5, .65)
    p.lay(RUST, step(n + step(p.y, 1, 7) * .35, .88, 1.1) * .8, .35 + p.cloud(12, 't', octaves=2) * .35)
    p.lift(p.box(-9, -1, 999, 1.1, .2) * .08 - p.box(-9, 6, 999, 9, .3) * .1)
    return p


SIDE4 = ('north', 'east', 'south', 'west')
PROUD = .7


def _edge(side: str, y0: float, y1: float, out: float, inn: float = 0.0) -> tuple:
    """A box along one side of the block, standing {@code out} beyond it."""
    return {'north': ((0, y0, -out), (16, y1, inn)), 'south': ((0, y0, 16 - inn), (16, y1, 16 + out)),
            'west': ((-out, y0, 0), (inn, y1, 16)), 'east': ((16 - inn, y0, 0), (16 + out, y1, 16))}[side]


def _frame(name: str, colour: str, top: bool) -> Solid:
    """Posts and castings of a container's corners, for the block at its foot or its roof."""
    s = Solid(name, ground=False, along='y' if not top else '')
    s.box((0, 0, 0), (16, 16, 16), 'steel', only=())                    # the block itself: hides and shades
    w, q, c = 3.0, PROUD, 4.2
    for ns in ('north', 'south'):
        for we in ('west', 'east'):
            x = lambda a, b: (a, b) if we == 'west' else (16 - b, 16 - a)
            z = lambda a, b: (a, b) if ns == 'north' else (16 - b, 16 - a)

            def at(a, b, y0, y1, mat, **kw):
                (x0, x1), (z0, z1) = x(a, b), z(a, b)
                s.box((x0, y0, z0), (x1, y1, z1), mat, **kw)
            hole = lambda p: (p.lay('#1a1c1d', p.disc(p.w / 2, p.h / 2, 1.9, .6)), p.lift(p.disc(p.w / 2, p.h / 2 + .7, 2.6, .6) * (1 - p.disc(p.w / 2, p.h / 2, 1.9, .6)) * .08))
            with s.only(**{ns: False, we: False}):
                at(-q, w, 0, 12.4 if top else 16, f'paint:{colour}', skip=('up', 'down'), on=lambda p: weep(p, (1.5, 5), 0, (6, 18), strength=.3))
                if top:
                    at(-q - .35, c, 12.4, 16.5, 'steel', skip=(), on={ns: hole, we: hole, 'up': hole})
            if not top:
                with s.only(**{ns: False, we: False, 'down': False}):
                    at(-q - .35, c, 0, 3.8, 'steel', skip=('down',), on={ns: hole, we: hole})
    return s


def _culled(model: dict) -> dict:
    """What stands out from a side needs no drawing where that side is against something."""
    for part in model.get('parts', []):
        for el in part.get('elements', []):
            for f, face in el['faces'].items():
                if (part.get('when') or {}).get(f) is False and f in SIDE4:
                    face['cullface'] = f
    return model


def _container(k, id: str, colour: str, top: bool = False) -> None:
    s = _frame(id + '_frame', PALE if top else LIVERY[colour], top)
    s.bake()
    B = f'{k.ns}:block/'
    m = s.models(B + id + '_frame')[0, 0, 0]
    k._png(f'textures/block/{id}_frame.png', s)
    tex = {'particle': B + id, 'all': B + id + '_frame', 'side': B + id, 'rail': B + id + '_rail', 'top': B + ('shipping_container_roof_top' if top else 'shipping_container_floor'),
           'under': B + 'shipping_container_ceiling'}
    face = lambda f: {'texture': {'up': '#top', 'down': '#under'}.get(f, '#side'), 'cullface': f}
    m['textures'], m['loader'] = tex, 'apoc_fx:kit'
    m['sheets'] = {'side': [8, 1] if top else [16, 8], 'rail': [8, 1], 'top': [16, 16] if top else [4, 4], 'under': [4, 4]}
    m['elements'] = [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {f: face(f) for f in FULL}}] + m.get('elements', [])
    # The ledge of a rail, thin and dusty: a strip of the frame's own picture (the paint of a post) will do.
    post = next(e for p in m['parts'] for e in p['elements'] if e['faces'].get('north'))['faces']['north']
    u0, v0, u1, v1 = post['uv']
    ledge = {'uv': [u0, v0, u0 + (u1 - u0) * .3, v1], 'texture': '#all', 'rotation': 90}
    for f in SIDE4:
        lo, hi = _edge(f, 12.9, 16.4, PROUD - .12) if top else _edge(f, 0, 3.6, PROUD - .12)
        if top:                                                         # two of them meet at a corner: one lies a hair lower
            lo, hi = list(lo), list(hi)
            hi[1] -= .07 if f in ('west', 'east') else 0
        turn = dict(ledge) if f in ('north', 'south') else {k_: v for k_, v in ledge.items() if k_ != 'rotation'}
        faces = {f: {'texture': '#rail', 'cullface': f}, 'up': turn, 'down': turn}
        m['parts'].append({'when': {f: False} if top else {f: False, 'down': False}, 'elements': [{'from': [num(v) for v in lo], 'to': [num(v) for v in hi],
                           'neoforge_data': {'ambient_occlusion': False}, 'faces': faces}]})
        if top:                                                         # the rail's inner lip, a step up from the sheet
            lo, hi = _edge(f, 16, 16.33 if f in ('west', 'east') else 16.4, 0, 1.6)
            back = {'north': 'south', 'south': 'north', 'west': 'east', 'east': 'west'}[f]
            m['parts'].append({'when': {f: False}, 'elements': [{'from': [num(v) for v in lo], 'to': [num(v) for v in hi], 'neoforge_data': {'ambient_occlusion': False},
                               'faces': {'up': turn, back: {'uv': [u0, v0, u1, v0 + (v1 - v0) * .1], 'texture': '#all'}}}]})
    k.json(f'models/block/{id}.json', _culled(m))
    k.state(id, {'': id}, False)
    k.json(f'models/item/{id}.json', {'parent': B + id})


def _coloured(k, c: str) -> None:
    id = f'shipping_container_{c}'
    k.picture(f'textures/block/{id}.png', _container_side(c))
    k.picture(f'textures/block/{id}_rail.png', _rail(c))
    _container(k, id, c)
    k.show(id, *_box(c, (0, 0, 0), (7, 5, 4)))


@makes('shipping_container_red')
def container_red(k): _coloured(k, 'red')


@makes('shipping_container_blue')
def container_blue(k): _coloured(k, 'blue')


@makes('shipping_container_green')
def container_green(k): _coloured(k, 'green')


@makes('shipping_container_yellow')
def container_yellow(k): _coloured(k, 'yellow')


@makes('shipping_container_roof')
def container_roof(k):
    k.picture('textures/block/shipping_container_roof.png', _roof_side())
    k.picture('textures/block/shipping_container_roof_rail.png', _top_rail())
    k.picture('textures/block/shipping_container_roof_top.png', _roof_top())
    k.picture('textures/block/shipping_container_floor.png', _inside('floor'))
    k.picture('textures/block/shipping_container_ceiling.png', _inside('ceiling'))
    _container(k, 'shipping_container_roof', 'pale', True)


def _box(c, at, size):
    """A container of blocks: {@code size} over all, its roof the top course, hollow."""
    (x, y, z), (w, h, d) = at, size
    return [(f'shipping_container_{"roof" if j == h - 1 else c}', x + i, y + j, z + l) for i in range(w) for j in range(h) for l in range(d)
            if i in (0, w - 1) or l in (0, d - 1) or j in (0, h - 1)]


@makes('shipping_container_door')
def container_door(k):
    """One leaf two blocks high, two lock rods on it: a pair makes the end of a container."""
    tex = {}
    for hinge in ('left', 'right'):
        for open_ in (False, True):
            s = _leaf(hinge, open_)
            s.bake()
            name = f'shipping_container_door_{hinge}{"_open" if open_ else ""}'
            k._png(f'textures/block/{name}.png', s)
            cells = s.models(f'{k.ns}:block/{name}', (1, 2, 1))
            for y, half in enumerate(('bottom', 'top')):
                k.json(f'models/block/shipping_container_door_{half}_{hinge}{"_open" if open_ else ""}.json', cells[0, y, 0])
            tex[hinge, open_] = s
    out = {}
    for n, f in enumerate(('east', 'south', 'west', 'north')):
        for half, part in (('lower', 'bottom'), ('upper', 'top')):
            for hinge in ('left', 'right'):
                for open_ in (False, True):
                    y = (n * 90 + (0 if not open_ else 90 if hinge == 'left' else 270)) % 360
                    out[f'facing={f},half={half},hinge={hinge},open={str(open_).lower()}'] = k._variant(f'shipping_container_door_{part}_{hinge}{"_open" if open_ else ""}', y)
    k.json('blockstates/shipping_container_door.json', {'variants': out})
    k.item('shipping_container_door', tex['left', False], None, 'shipping_container_door_left')
    D = lambda half, hinge, open_, x, y, z=0: (f'shipping_container_door[facing=south,half={half},hinge={hinge},open={open_}]', x, y, z)
    k.show('door shut', *[D(h, g, 'false', x, y) for y, h in enumerate(('lower', 'upper')) for x, g in ((0, 'right'), (1, 'left'))])
    k.show('door open', *[D(h, g, 'true', x, y) for y, h in enumerate(('lower', 'upper')) for x, g in ((0, 'right'), (1, 'left'))])


def _leaf(hinge: str, open_: bool) -> Solid:
    """Facing east its plane is x = 0 to 4, its outside to the west; an open one is that turned about, so that the game's
    quarter turn brings the hinge back to where it was."""
    s = Solid(f'container_door_{hinge}{open_}')
    near = (hinge == 'left') != open_                                   # the hinge side lies at z = 0
    front, back = ('east', 'west') if open_ else ('west', 'east')
    paint = f'paint:{PALE}'

    def b(a0, a1, y0, y1, d0, d1, mat, on=None, skip=(), inner=None):
        z0, z1 = (a0, a1) if near else (16 - a1, 16 - a0)
        x0, x1 = (d0, d1) if not open_ else (4 - d1, 4 - d0)
        s.box((x0, y0, z0), (x1, y1, z1), mat, on={front: on, back: inner}, skip=[{'front': front, 'back': back}.get(f, f) for f in skip])
    # On the outside face the hinge is to the right for a leaf hinged at z = 0 of a west face ... or to the left.
    flip = near != (front == 'west')
    ax = lambda a, p, a0=.6, a1=15.5: ((a1 - a) if flip else (a - a0)) * 2   # a place along the leaf in texels of a face from a0 to a1

    def outside(p):
        """The sheet within its frame: three broad pressings across it, and what has run down from the ironwork."""
        y = p.y % 19
        p.lift(-step(y, 13, 14) * step(y, 19, 18) * .055 - step(np.abs(y - 13.5), 1.0, .4) * .06 + step(np.abs(y - 18.4), .9, .4) * .06)
        X = lambda a: ax(a, p, 1.9, 14.2)
        if hinge == 'left':
            c = X(8.1)
            panel(p, c - 5, 34, c + 5, 41, '#8f908a', .07)
            for i in range(4): p.lift(-p.box(c - 4, 35.4 + i * 1.5, c + 3 - i % 2 * 2, 36.0 + i * 1.5, .2) * .2)
        else:
            c = X(8.1)                                                  # what it may weigh, three lines between the rods
            for i, w in enumerate((7, 5, 6)):
                p.lay('#46494a', p.box(c - 3.5, 6 + i * 2.6, c - 3.5 + w, 7.3 + i * 2.6, .3) * .7, .5)
        weep(p, (X(5), X(11.2), X(5) + 1.4), 17, (12, 34), (1, 2.6), strength=.5)
        weep(p, (X(5), X(11.2), X(11.2) - 1.6), 42, (8, 18), (1, 2.6), strength=.5)
        weep(p, [p.w * k for k in (.08, .3, .55, .8, .95)], 0, (5, 18), (1, 3), strength=.4)
        p.lay(GRIME, step(p.y, p.h - 22, p.h) * .3 * (.5 + p.cloud(12, 'splash', octaves=3)), .6)
        p.lay(RUST, step(p.y + p.cloud(16, 'foot', octaves=3) * 9, p.h - 2, p.h + 5) * .7, .45)
    b(1.9, 14.2, 2.0, 30.1, 1.0, 1.9, paint, outside, skip=('back', 'up', 'down', 'north', 'south'))
    stile = lambda p: (weep(p, (p.w * .5,), p.h * .16, (8, 22), strength=.45), weep(p, (p.w * .45,), p.h * .6, (8, 26), strength=.45))
    b(.6, 1.9, .7, 31.4, .5, 1.8, paint, stile, skip=('back',))
    b(14.2, 15.5, .7, 31.4, .5, 1.8, paint, stile, skip=('back',))
    b(1.9, 14.2, 30.1, 31.4, .5, 1.8, paint, lambda p: weep(p, (4, 15, 21), 0, (2, 4), strength=.4), skip=('back', 'north', 'south'))
    b(1.9, 14.2, .7, 2.0, .5, 1.8, paint, lambda p: p.lay(RUST, step(p.cloud(14, 'r', octaves=2), .3, .8) * .6, .5), skip=('back', 'north', 'south'))
    b(0, 16, 0, 32, 1.8, 2.8, 'rubber', skip=())
    b(.6, 15.5, .7, 31.4, 2.8, 3.4, paint, skip=('front',), inner=lambda p: (_ribs(p, pitch=20, deep=.6, across='y'), p.lay(GRIME, step(p.cloud(22, 'in', octaves=3), .5, .9) * .35, .6),
                                                                      weep(p, [p.w * k for k in (.2, .5, .7)], 0, (10, 30), (1, 3), strength=.35)))
    for y in (3.6, 14.8, 26.2):                                         # hinges: a strap over the frame, the pin beside it
        b(.2, 2.5, y, y + 1.7, .15, .5, 'steel', lambda p: bolts(p, 1.0, r=.6), skip=('back',))
        z = .75 if near else 15.25
        x = .2 if not open_ else 3.8
        s.cyl('y', (x, z), .5, y - .5, y + 2.2, 'old', sides=6)
    for i, a in enumerate((5, 11.2)):                                   # lock rods with their keepers, guides and handles
        x, z = -.25 if not open_ else 4.25, a if near else 16 - a
        s.cyl('y', (x, z), .4, .5, 31.5, 'zinc', sides=6, caps=(False, False))
        for y0, y1 in ((.35, 1.7), (30.3, 31.65)):
            b(a - .95, a + .95, y0, y1, -.75, .5, 'old', skip=('back',))
        for y in (8.6, 22.2):
            b(a - 1.15, a + 1.15, y, y + 1.0, -.8, 1.0, 'steel', lambda p: (bolt(p, .9, p.h / 2, .5), bolt(p, p.w - .9, p.h / 2, .5)), skip=('back',))
        y = 12.9 if i else 14.3
        b(a - .35, a + 4.1, y, y + .65, -1.05, -.65, 'zinc')
        b(a + 2.5, a + 3.4, y - .5, y + 1.15, -.7, .5, 'steel', skip=('back',))
    b(13.9, 14.7, 11.3, 12.9, -1.2, -.6, 'brass')                       # a padlock nobody has the key to
    return s


# --- The gantry's lattice -------------------------------------------------------------------------------------------


@makes('gantry_steel_truss')
def gantry_steel_truss(k):
    """A cell of a lattice girder. Neighbours decide what it is: chords only along the outer edges, a strut at each joint, and
    braces that zigzag along whichever way the girder goes."""
    s = Solid('gantry_steel_truss', ground=False, dirt=.7)
    paint, bare = 'paint:#776459', 'old'
    P = {'west': (0, -1), 'east': (0, 1), 'down': (1, -1), 'up': (1, 1), 'north': (2, -1), 'south': (2, 1)}
    ENDS = {0: ('west', 'east'), 1: ('down', 'up'), 2: ('north', 'south')}
    inset, wide = {0: .15, 1: 0, 2: .3}, {0: 2.35, 1: 2.5, 2: 2.2}

    def along(axis, at, mat, skip=()):
        """A bar from end to end along an axis; {@code at}: its span on the other two."""
        lo, hi = [0.0] * 3, [16.0] * 3
        for i, (a, b) in at.items():
            lo[i], hi[i] = a, b
        s.box(lo, hi, mat, skip=(*ENDS[axis], *skip), on={'side': lambda p: weep(p, (1.2, p.w * .5, p.w - 1.4), 5, (7, 20), strength=.5)} if axis == 1 else None)
    span = lambda way, a, b: (a, b) if way < 0 else (16 - b, 16 - a)
    faces = list(P)
    for i, f in enumerate(faces):
        for g in faces[i + 1:]:
            (a, wa), (b, wb) = P[f], P[g]
            if a == b:
                continue
            axis = 3 - a - b
            with s.only(**{f: False, g: False}):
                along(axis, {a: span(wa, inset[axis], wide[axis]), b: span(wb, inset[axis], wide[axis])}, paint)
    half = {2: .62, 0: .54, 1: .46}
    for f in faces:
        a, wa = P[f]
        for n, g in enumerate(d for d in ('down', 'west', 'north') if P[d][0] != a):
            b, _ = P[g]
            with s.only(**{f: False, g: True}):
                along(3 - a - b, {a: span(wa, .5 + n * .1, 1.7 - n * .1), b: (-half[a], half[a])}, paint)
        # Braces: they lean the other way in each next cell along the girder.
        u, v = [i for i in range(3) if i != a]
        eu, ev = ENDS[u], ENDS[v]
        first, then = (u, eu), (v, ev)
        if a != 1:                                                      # on an upright face a level girder comes first
            first, then = ((u, eu), (v, ev)) if u != 1 else ((v, ev), (u, eu))
        looks = [({first[1][0]: True}, first[0]), ({first[1][0]: False, first[1][1]: True}, first[0]), ({first[1][0]: False, first[1][1]: False}, then[0])]
        for cond, way in looks:
            for odd in (0, 1):
                with s.only(**{f: False}, **cond, every=('xyz'[way], 2, odd)):
                    lo, hi = [0.0] * 3, [0.0] * 3
                    lo[a], hi[a] = span(wa, .95, 1.9)
                    lo[u], hi[u] = 7.2, 8.8
                    lo[v], hi[v] = -2.4, 18.4
                    s.box(lo, hi, paint, skip=ENDS[v], turn=('xyz'[a], 45 if odd else -45, (8, 8, 8)))
    # Gusset plates where a level girder's cells meet, top and foot, and up its legs.
    for f in ('north', 'south', 'west', 'east'):
        a, wa = P[f]
        o = 2 - a
        n = -.18 * (o == 0)
        for g, y, d, e in (('up', (11.4 + n, 15.6 - n), .25, .22), ('down', (.4 + n, 4.6 - n), .33, .38)):   # each kind in a plane of its own: girders climb by steps
            with s.only(**{f: False, g: False, ENDS[o][0]: True}):
                lo, hi = [0.0] * 3, [0.0] * 3
                lo[a], hi[a] = span(wa, -d, e)
                lo[1], hi[1] = y
                lo[o], hi[o] = -3.2, 3.2
                s.box(lo, hi, bare, on={f: lambda p: (p.lift(.01), bolts(p, 2, r=.8))})
        for g in ENDS[o]:
            with s.only(**{f: False, g: False, 'down': True}):
                lo, hi = [0.0] * 3, [0.0] * 3
                lo[a], hi[a] = span(wa, *((-.39, .08) if P[g][1] < 0 else (-.7, .74)))
                lo[1], hi[1] = -3, 3
                lo[o], hi[o] = span(P[g][1], .67, 4.4)
                s.box(lo, hi, bare, on={f: lambda p: (p.lift(.01), bolts(p, 2, r=.8))})
    k.prop('gantry_steel_truss', s, facing=False)
    T = 'gantry_steel_truss'
    k.show('truss girder', *[(T, x, 0, 0) for x in range(5)])
    k.show('truss leg', *[(T, x, y, z) for x in range(2) for y in range(5) for z in range(2)], *[(T, x, 4, 0) for x in range(2, 6)])


# --- To walk on, and not to fall off --------------------------------------------------------------------------------


@makes('metal_catwalk')
def metal_catwalk(k):
    """Bar grating: bearing bars on edge, cross rods, worn bright down the middle; an angle for the toes where it ends."""
    s = Solid('metal_catwalk', along='xz', ground=False)
    for i in range(8):
        z = 1 + i * 2
        s.box((0, 14.3, z - .28), (16, 15.9, z + .28), 'steel', skip=('west', 'east'), on={'up': lambda p, i=i: (p.lift(.1), p.lift(p.cloud(9, 'w', i) * .08))})
    for i in range(4):
        s.box((2 + i * 4 - .3, 15.0, 0), (2 + i * 4 + .3, 15.7, 16), 'steel', skip=('north', 'south'))
    for x in (0,):                                                      # a joist under every joint
        with s.only(west=True):
            s.box((-.8, 12.2, 0), (.8, 14.3, 16), 'old', skip=('north', 'south', 'up'))
    for f, lo, hi in (('north', (0, 13, -.0), (16, 16.6, .7)), ('south', (0, 13, 15.3), (16, 16.6, 16))):
        with s.only(**{f: False}):
            s.box(lo, hi, 'steel', skip=('west', 'east'))
    for f, lo, hi in (('west', (0, 13.1, .1), (.7, 16.5, 15.9)), ('east', (15.3, 13.1, .1), (16, 16.5, 15.9))):
        with s.only(**{f: False}):
            s.box(lo, hi, 'steel')
    k.prop('metal_catwalk', s)
    k.show('catwalk', *[('metal_catwalk[facing=north]', x, 0, z) for x in range(5) for z in range(2)], *[('catwalk_railing[facing=north]', x, 1, 1) for x in range(5)])


@makes('catwalk_railing')
def catwalk_railing(k):
    """Along the back edge of its block (that is what one bumps into)."""
    s = Solid('catwalk_railing', along='x')
    z = 15
    s.cyl('x', (14.8, z), .75, 0, 16, 'paint:#a68a4d', sides=8, caps=(False, False), on=lambda p: p.lay('#7d7a70', step(np.sin(p.y * math.pi / 16 + 1) + np.sin(p.y * math.pi / 8) * .6, .35, 1.2) * .55))
    s.cyl('x', (8.4, z), .5, 0, 16, 'zinc', sides=6, caps=(False, False))
    s.box((0, .6, z - .3), (16, 3.2, z + .3), 'zinc', skip=('west', 'east'), on={'north': lambda p: weep(p, (6, 25), 0, (2, 5), strength=.4)})

    def post(x):
        s.box((x - .7, 0, z - .65), (x + .7, 14.3, z + .65), 'zinc', skip=('down',), on={'side': lambda p: weep(p, (1.4,), p.h - 7, (3, 6), strength=.7)})
        s.box((x - 1.7, 0, z - 1.4), (x + 1.7, .55, z + .84), 'steel', skip=('down',), on={'up': lambda p: bolts(p, 1.2, r=.7)})
    with s.only(west=False): post(1.8)
    with s.only(east=False): post(14.2)
    with s.only(west=True, east=True, every=('x', 3)): post(8)
    k.prop('catwalk_railing', s)
    k.show('railing', *[('catwalk_railing[facing=north]', x, 0, 0) for x in range(7)])


# --- The fence -----------------------------------------------------------------------------------------------------


def _mesh(torn: bool = False):
    """Chain-link: diamonds a quarter of a block across, of wire a texel thick; painted twice as fine as the rest (detail=2)
    so that the wire runs straight. All of one quiet colour, or it comes out as speckle."""
    def fn(p):
        a, b = (p.x + p.y + 8) % 16 - 8, (p.x - p.y + 8) % 16 - 8
        w = 1.45
        m = np.maximum(step(np.abs(a), w + .25, w - .25), step(np.abs(b), w + .25, w - .25))
        p.lay('#62645e', np.ones_like(p.x) * .85)
        p.lay(RUST, np.full_like(p.x, .24), .55)
        p.lift((step(a, .8, -1.2) * step(np.abs(a), w + .5, w) + step(b, -.8, 1.2) * step(np.abs(b), w + .5, w)) * .09 - .02)
        p.lift(-step(np.hypot(a, b), 3.2, 1.6) * .05)                   # one wire hooked behind the other
        if torn:                                                        # cut from the block's edge inwards, the ends bent
            edge = 17 + (p.cloud(10, 'tear', octaves=3) - .5) * 10
            m = m * (1 - step(np.hypot(p.x * .9, (p.y - 38) * .62), edge + .4, edge - .4))
        p.cut(1 - m)
    return fn


def _notice(p) -> None:
    """Keep out: a barred ring and three lines too worn to read."""
    p.lay('#b3b0a2', np.ones_like(p.x) * .92)
    p.lift((p.cloud(14, 'n', octaves=2) - .5) * .06)
    d = np.hypot(p.x - 5.6, p.y - p.h / 2)
    red = np.maximum(step(np.abs(d - 3.7), .85, .5), step(np.abs((p.x - 5.6) - (p.y - p.h / 2)), .95, .55) * step(d, 3.9, 3.5))
    p.lay('#7d4039', red * .85)
    for i, w in enumerate((8, 6, 7)):
        p.lay('#4a4d4b', p.box(11, 3.6 + i * 2.7, 11 + w, 4.9 + i * 2.7, .3) * .75)
    weep(p, (1.8, p.w - 1.8), 1.4, (5, 11), strength=.6)
    p.lay(RUST, step(p.y + p.cloud(7, 'foot', octaves=2) * 4, p.h - .5, p.h + 3) * .8, .45)
    bolts(p, 1.6, r=.7)


@makes('wire_mesh_fence')
def wire_mesh_fence(k):
    """An arm of mesh to the north of the post, a rail along its top and a wire along its foot; the post where a run ends or
    turns, and at every third block of a straight one. Every twelfth block of a run has a notice wired to it."""
    def side(name, torn=False, ivy=False):
        s = Solid(name, along='y', ground=False)
        s.quad([(8, 16, 0), (8, 0, 0), (8, 0, 8), (8, 16, 8)], 'zinc', on=_mesh(torn), both=True, detail=2)
        with s.only(up=False):
            s.cyl('z', (8, 15.5), .62, 0, 8, 'zinc', sides=6, caps=(False, False), on=lambda p: weep(p, (p.around * .2, p.around * .7), 3, (5, 11), strength=.35))
        with s.only(down=False):
            s.cyl('z', (8, 1), .28, 0, 8, 'rust', sides=4, caps=(False, False))
            if ivy:
                for i, (z, y, r, a) in enumerate(((1.4, 2.4, 2.4, 12), (4.2, 4.4, 2.9, -20), (6.4, 2.6, 2.6, 25), (3.0, 8.2, 2.3, 40), (5.4, 11.4, 1.9, -32))):
                    for x in (7.45 - i * .13, 8.55 + i * .13):
                        with s.turned(('x', a if x < 8 else -a, (x, y, z))):
                            s.quad([(x, y + r, z - r), (x, y - r, z - r), (x, y - r, z + r), (x, y + r, z + r)], 'leaf', both=True, on=_tuft(i))
        if torn:
            for (y0, z0), (y1, z1), (y2, z2) in (((12, 1), (10.4, 2.2), (9.6, 1.2)), ((7.6, 5.4), (7, 4), (5.8, 3.8)), ((2.4, 2.4), (3.6, 1.6), (4.2, 2.6))):
                s.tube([(8, y0, z0), (8.9, y1, z1), (9.8, y2, z2)], .14, 'old', sides=3)
        return s
    k.solid('wire_mesh_fence_side', side('wire_mesh_fence_side'))
    k.solid('wire_mesh_fence_side_torn', side('wire_mesh_fence_side_torn', torn=True))
    k.solid('wire_mesh_fence_side_ivy', side('wire_mesh_fence_side_ivy', ivy=True))

    def post(name, every=None):
        s = Solid(name, along='y', ground=False)
        with s.only(every=every):
            s.cyl('y', (8, 8), .95, 0, 16, 'zinc', sides=8, caps=(False, False), on=lambda p: weep(p, (p.around * .15, p.around * .6), 3, (10, 24), (1, 2.4), strength=.4))
        with s.only(up=False, every=every):                             # its cap, and the band that holds the rail
            s.cyl('y', (8, 8), 1.2, 15.8, 16.6, 'steel', sides=8, r2=.7, caps=(False, True))
            s.cyl('y', (8, 8), 1.15, 14.5, 15.8, 'old', sides=8, caps=(True, False))
        with s.only(down=False, every=every):                           # rust climbs from the footing
            s.cyl('y', (8, 8), 1.02, .9, 4.6, 'old', sides=8, caps=(False, False), hollow=True, on=lambda p: p.cut(step(p.y + np.sin(p.x * 1.1) * 1.3, 2.2, 1.8)))
            s.box((6, 0, 6), (10, .9, 10), 'concrete', skip=('down',))
        return s
    whole = post('wire_mesh_fence_post')
    k.solid('wire_mesh_fence_post', whole)
    k.solid('wire_mesh_fence_post_run', post('wire_mesh_fence_post_run', ('z', 3)))
    s = Solid('wire_mesh_fence_sign', ground=False)
    with s.only(up=False, every=('z', 12, 4)):
        s.box((7.1, 5.2, 2.6), (7.35, 11.8, 13), 'zinc', on={'west': _notice})
        for z in (3.6, 12):
            s.box((7.35, 10.8, z - .2), (8.3, 11.2, z + .2), 'old', skip=('west',))
    k.solid('wire_mesh_fence_sign', s)
    ways = ('north', 'east', 'south', 'west')
    M = lambda name, y=0: k._variant(name, y)
    ends = [dict(zip(ways, (str(bool(n >> i & 1)).lower() for i in range(4)))) for n in range(16) if n not in (0b0101, 0b1010)]
    run = lambda *on: {w: str(w in on).lower() for w in ways}
    parts = [{'when': {'OR': ends}, 'apply': M('wire_mesh_fence_post')}]
    for on, turn in ((('north', 'south'), 0), (('east', 'west'), 90)):
        parts += [{'when': run(*on), 'apply': M(f'wire_mesh_fence_{what}', turn)} for what in ('post_run', 'sign')]
    for i, w in enumerate(ways):
        parts.append({'when': {w: 'true'}, 'apply': [{**M('wire_mesh_fence_side', i * 90), 'weight': 14}, {**M('wire_mesh_fence_side_ivy', i * 90), 'weight': 3}, {**M('wire_mesh_fence_side_torn', i * 90), 'weight': 1}]})
    for i, w in enumerate(ways):
        parts.append({'when': {w: 'true', 'live': 'true'}, 'apply': M('wire_mesh_fence_live', i * 90)})
    k.raw_state('wire_mesh_fence', {'multipart': parts})
    icon = Solid('wire_mesh_fence_item')
    icon.quad([(0, 16, 8), (0, 0, 8), (16, 0, 8), (16, 16, 8)], 'zinc', on=_mesh(), both=True, detail=2)
    icon.cyl('x', (15.1, 8), .65, 0, 16, 'zinc', sides=6)
    for x in (1, 15): icon.cyl('y', (x, 8), 1, 0, 16, 'zinc', sides=8)
    k.item('wire_mesh_fence', icon, None, 'wire_mesh_fence_item')
    k._png('textures/block/wire_mesh_fence_item.png', icon)
    F = lambda **on: 'wire_mesh_fence[' + ','.join(f'{w}={str(w in on).lower()}' for w in ways) + ',live=false]'
    row = [(F(**{w: 1 for w, ok in (('east', x < 6), ('west', x > 0)) if ok}), x, y, 0) for x in range(7) for y in range(3)]
    k.show('fence', *row, *[('wire_mesh_top[facing=north]', x, 3, 0) for x in range(7)])


def _tuft(i: int):
    """A handful of leaves, the rest cut away."""
    def fn(p):
        c = p.cloud(4, 'tuft', i, octaves=3)
        p.cut(1 - step(np.hypot(p.x - p.w / 2, p.y - p.h / 2) / (p.w / 2) + (c - .5) * .9, .85, .75))
    return fn


@makes('wire_mesh_top')
def wire_mesh_top(k):
    """Three strands of barbed wire on arms that lean out from the fence's posts."""
    s = Solid('wire_mesh_top', along='x', ground=False)
    at = [(2.6, 5.6), (5.4, 3.0), (8.2, .4)]                            # height and place of each strand

    def barb(p):                                                        # two short wires wound round it, their four points out
        a, b = p.x - p.w / 2 - (p.y - p.h / 2) * .55, p.x - p.w / 2 + (p.y - p.h / 2) * .8
        p.lay('#5f625e', np.ones_like(p.x) * .8)
        p.cut(1 - np.maximum(step(np.abs(a), .95, .6), step(np.abs(b), .95, .6)))
    for n, (y, z) in enumerate(at):
        sag = (.0, -.35, -.5, -.35, .0)
        for lift in (-.16, .16):
            s.tube([(i * 4, y + .7 + sag[i] + lift * (1 if i % 2 else -1), z + lift * (-1 if i % 2 else 1)) for i in range(5)], .13, 'old' if n == 1 else 'zinc', sides=3, ends=False)
        for i in range(4):
            x, q, r = 2 + i * 4 + (n % 2) * .9 - .4, y + .7 - .3, 1.05
            lean = .5 if (i + n) % 2 else -.5
            s.quad([(x - .8, q + r, z - lean), (x - .8, q - r, z + lean), (x + .8, q - r, z + lean), (x + .8, q + r, z - lean)], 'zinc', both=True, on=barb, detail=2)

    def arm():
        with s.turned(('x', -43, (8, 0, 8))):
            s.box((7.35, .2, 7.45), (8.65, 11.8, 8.55), 'zinc', on={'north': lambda p: weep(p, (1.4,), 3, (6, 14), strength=.4)})
        s.cyl('y', (8, 8), 1.12, -.2, 1.5, 'old', sides=8)
    with s.only(west=False): arm()
    with s.only(west=True, east=False): arm()
    with s.only(west=True, east=True, every=('x', 3)): arm()
    k.prop('wire_mesh_top', s)
    view = s.view()                                                     # in a slot seen from behind: from before, the strands hide one another
    view['gui'] = {'rotation': [30, 45, 0], 'translation': [3.38, .5, 0], 'scale': [.95] * 3}
    k.json('models/item/wire_mesh_top.json', {'parent': f'{k.ns}:block/wire_mesh_top', 'display': view})


# --- Scaffolding ----------------------------------------------------------------------------------------------------


@makes('steel_scaffolding')
def steel_scaffolding(k):
    """Tube and coupler: standards at the corners (each once, however many bays meet there), ledgers every second lift with a
    brace across the two, a rung ladder, planks only on the topmost. A bay with nothing under it that joins another is a
    bridge: a shallow truss, no legs hanging in the air."""
    s = Solid('steel_scaffolding', along='y', dirt=.8, ground=False)
    A, B = 1.1, 14.9
    ALONE = dict(up=False, down=False, north=False, east=False, south=False, west=False)

    def standard(x, z, cond):
        for more in (dict(up=True), dict(up=False, down=True), ALONE):
            with s.only(**{**cond, **more}):
                s.cyl('y', (x, z), .7, 0, 16, 'zinc', sides=6, caps=(False, False), on=lambda p: weep(p, (p.around * .1, p.around * .4, p.around * .75), 8, (8, 20), (1.2, 3), strength=.55))
        for more in (dict(up=True, down=False), ALONE):
            with s.only(**{**cond, **more}):
                s.box((x - 1.6, 0, z - 1.6), (x + 1.6, .5, z + 1.6), 'steel', skip=('down',), on={'up': lambda p: bolts(p, 1.2, r=.6)})
    standard(A, A, {})
    standard(B, A, dict(east=False))
    standard(A, B, dict(south=False))
    standard(B, B, dict(east=False, south=False))
    rails = {'north': ('x', lambda y: (y, A + 1.2)), 'south': ('x', lambda y: (y, B - 1.2)), 'west': ('z', lambda y: (A + 1.2, y - 1.3)), 'east': ('z', lambda y: (B - 1.2, y - 1.3))}
    for f, (axis, at) in rails.items():
        with s.only(**{f: False, 'up': True}, every=('y', 2, 1)):
            s.cyl(axis, at(12.6), .6, 0, 16, 'zinc', sides=6, caps=(False, False))
        with s.only(**{f: False, 'up': False}):
            s.cyl(axis, at(13.7), .6, 0, 16, 'zinc', sides=6, caps=(False, False))
        # The bridge's lower chord and its brace, along the way it goes.
        fore, aft = ('east', 'west') if axis == 'x' else ('south', 'north')
        for more in ({fore: True}, {fore: False, aft: True}):
            with s.only(**{f: False, 'up': False, 'down': False, **more}):
                c = at(6.5)
                s.cyl(axis, c, .6, 0, 16, 'zinc', sides=6, caps=(False, False))
                for odd in (0, 1):
                    with s.only(every=(axis, 2, odd)):
                        y0, y1 = (7, 13.4) if odd else (13.4, 7)
                        end = lambda t, y: (t, y, c[1]) if axis == 'x' else (c[0], y - 1.3, t)
                        s.tube([end(0, y0), end(16, y1)], .4, 'old', sides=4, ends=False)
    with s.only(up=True, every=('y', 2, 1)):                            # a coupler where they cross
        s.box((A - 1, 11.2, A - 1), (A + 1.9, 13.3, A + 1.9), 'old', on={'side': lambda p: bolt(p, p.w / 2, p.h / 2, 1, RUST)})
    # The brace goes up over two lifts: its lower half at even heights, its upper at odd ones.
    for odd in (0, 1):
        for f, (z, way) in {'north': (.42, 1), 'south': (15.58, -1)}.items():
            for more in (dict(up=True), dict(up=False, down=True)):
                with s.only(**{f: False}, **more, every=('y', 2, odd)):
                    x0, x1 = ((0, 8), (8, 16))[odd] if way > 0 else ((16, 8), (8, 0))[odd]
                    s.tube([(x0, 0, z), (x1, 16, z)], .46, 'old', sides=4, ends=False)
    for more in (dict(up=True), dict(up=False, down=True)):             # the ladder, tied to the west side
        with s.only(west=False, **more):
            for z in (5, 11):
                s.box((2.5, 0, z - .4), (3.3, 16 if 'down' not in more else 14.2, z + .4), 'paint:#9c8650', skip=('up', 'down'))
            for i in range(3):
                s.box((2.65, 2.2 + i * 5.33, 5.4), (3.15, 2.8 + i * 5.33, 10.6), 'steel', skip=('north', 'south'))
    with s.only(up=False):                                              # planks, not quite side by side
        for i, (z0, z1, dy) in enumerate(((.2, 5.2, 0), (5.5, 10.4, .12), (10.8, 15.8, -.08))):
            s.box((0, 14.4 + dy, z0), (16, 15.7 + dy, z1), 'timber:#8a8371', on={'up': lambda p, i=i: (p.lift((i - 1) * .03), bolt(p, 2.5, 3, .8, RUST), bolt(p, 2.5, p.h - 3, .8, RUST), p.lay(GRIME, p.patches(.2, 10, 'd', i, edge=.3) * .4, .6))})
    k.prop('steel_scaffolding', s, facing=False)
    k.show('scaffold tower', *[('steel_scaffolding', 0, y, 0) for y in range(5)], *[('steel_scaffolding', x, 4, 0) for x in range(1, 5)], *[('steel_scaffolding', 4, y, 0) for y in range(4)])


@makes('rusted_iron_grate')
def rusted_iron_grate(k):
    """Bars in a frame, an arm to each side it joins; where all four sides join it lies in a trench as a cover, and is one."""
    def arm(name, bent=False):
        """Two square bars, let into a flat at the head, one at the foot and one between; above another of its kind it runs on."""
        s = Solid(name, along='y', ground=False)
        joint = lambda p: (p.lift(-np.maximum(p.box(2.6, -9, 3.2, 99, .2), p.box(5.0, -9, 5.6, 99, .2)) * .1), p.lift(-np.maximum(p.box(10.6, -9, 11.2, 99, .2), p.box(13, -9, 13.6, 99, .2)) * .1))
        for i, z in enumerate((2.0, 6.0)):
            if bent and i:
                s.tube([(8, 0, z), (8, 4.6, z - .3), (9.2, 7.8, z - 1.5), (8.4, 11.5, z - .6), (8, 14.8, z), (8, 16, z)], .48, 'old')
                continue
            for up, top in ((True, 16), (False, 15.4)):
                with s.only(up=up):
                    s.box((7.55, 0, z - .45), (8.45, top, z + .45), 'old', skip=('up', 'down'), on={'side': lambda p: weep(p, (.9,), 2, (4, 12), strength=.35)})
        with s.only(up=False):
            s.box((7.3, 14.0, 0), (8.7, 15.6, 8), 'old', skip=('north', 'south'), on={'west': joint, 'east': joint})
        with s.only(down=False):
            s.box((7.3, .9, 0), (8.7, 2.3, 8), 'old', skip=('north', 'south'), on={'west': joint, 'east': joint})
        s.box((7.4, 7.5, 0), (8.6, 8.5, 8), 'old', skip=('north', 'south'), on={'west': joint, 'east': joint})
        return s
    k.solid('rusted_iron_grate_side', arm('rusted_iron_grate_side'))
    k.solid('rusted_iron_grate_side_bent', arm('rusted_iron_grate_side_bent', True))
    s = Solid('rusted_iron_grate_post', along='y', ground=False)
    s.box((7, 0, 7), (9, 16, 9), 'old', skip=('down', 'up'), on={'side': lambda p: weep(p, (1, 3), 2, (6, 20), strength=.35)})
    with s.only(up=False):
        s.box((6.7, 15.9, 6.7), (9.3, 16.4, 9.3), 'old', skip=('down',))
    with s.only(down=False):
        s.box((6.1, 0, 6.1), (9.9, .6, 9.9), 'old', skip=('down',), on={'up': lambda p: bolts(p, 1.2, r=.7)})
    k.solid('rusted_iron_grate_post', s)

    s = Solid('rusted_iron_grate_cover', ground=False, along='xz')
    s.box((0, -.1, 0), (16, 0, 16), 'soil', only=())
    lit = lambda p: (p.lift(.05), p.lay(STEEL, p.box(0, 0, p.w, p.h) * step(p.cloud(9, 'trod', octaves=3), .5, .8) * .45, .6))

    def cover(run):
        o = 0 if run == 'z' else 2                                      # across the trench, whichever way it goes
        for i in range(6):
            c = 1.33 + i * 2.667
            lo, hi = [0.0] * 3, [16.0] * 3
            lo[1], hi[1] = 13.4, 15.7
            lo[2 - o], hi[2 - o] = c - .55, c + .55
            if i == 4: hi[1] = 15.2
            s.box(lo, hi, 'iron', skip=('west', 'east', 'down') if run == 'z' else ('north', 'south', 'down'), on={'up': lit})
        for c in (.7, 8, 15.3):
            lo, hi = [0.0] * 3, [16.0] * 3
            lo[1], hi[1] = 13.0, 15.0
            lo[o], hi[o] = c - .6, c + .6
            s.box(lo, hi, 'old', skip=('north', 'south', 'down') if run == 'z' else ('west', 'east', 'down'))
    with s.only(north=True): cover('z')
    with s.only(north=False, south=True): cover('z')
    with s.only(north=False, south=False): cover('x')
    k.solid('rusted_iron_grate_cover', s)
    ways = ('north', 'east', 'south', 'west')
    M = lambda name, y=0: k._variant(name, y)
    every = {w: 'true' for w in ways}
    joins = [{w: str(bool(n >> i & 1)).lower() for i, w in enumerate(ways)} for n in range(15) if n not in (0b0101, 0b1010)]
    parts = [{'when': every, 'apply': M('rusted_iron_grate_cover')}, {'when': {'OR': joins}, 'apply': M('rusted_iron_grate_post')}]   # a straight run needs no post
    for i, w in enumerate(ways):
        parts.append({'when': {'OR': [{w: 'true', o: 'false'} for o in ways if o != w]}, 'apply': [{**M('rusted_iron_grate_side', i * 90), 'weight': 7}, {**M('rusted_iron_grate_side_bent', i * 90), 'weight': 1}]})
    k.raw_state('rusted_iron_grate', {'multipart': parts})
    icon = Solid('rusted_iron_grate_item')
    for x in (1.4, 4.7, 8, 11.3, 14.6): icon.box((x - .6, .4, 7.4), (x + .6, 15.4, 8.6), 'old')
    for y in (1.6, 8, 14.2): icon.box((0, y - .6, 7.2), (16, y + .6, 8.8), 'old')
    k.item('rusted_iron_grate', icon, None, 'rusted_iron_grate_item')
    k._png('textures/block/rusted_iron_grate_item.png', icon)
    G = lambda *on: 'rusted_iron_grate[' + ','.join(f'{w}={str(w in on).lower()}' for w in ways) + ']'
    k.show('grate', (G('east'), 0, 0, 0), *[(G('east', 'west'), x, 0, 0) for x in range(1, 4)], (G('west'), 4, 0, 0))
    k.show('grate trench', *[(G(*ways), x, 0, 0) for x in range(5)])


# --- Ducts, vents, fans ---------------------------------------------------------------------------------------------


@makes('vent_duct')
def vent_duct(k):
    """Galvanised sheet duct along z, creased corner to corner so that it does not drum. A flange with bolts at every second
    joint, a strap between, a hatch now and then. Its underside is what one sees."""
    s = Solid('vent_duct', along='z', ground=False)

    def sheet(half):
        def fn(p, k=None):
            # A cross-break over two blocks: this is its first or its second half.
            wide = p.w if abs(p.w - 32) < 2 else p.h
            t = p.y + (32 if half else 0)
            x = p.x
            d1, d2 = x - t / 2, x - (32 - t / 2)
            p.lift((np.clip(1 - np.abs(d1) / 1.2, 0, 1) + np.clip(1 - np.abs(d2) / 1.2, 0, 1)) * .06)
            p.lift(step(d1, -1, 1) * step(d2, 1, -1) * .02 - step(d1, 1, -1) * step(d2, -1, 1) * .02)
            seam(p, 3, 0, 3, p.h, 1, .1)
            p.lay(DUST, p.cloud(20, 'dust', octaves=4) * .25, .5)
        return fn

    def side(half):
        def fn(p):
            sh = sheet(half)
            q = p.x.copy(), p.y.copy()
            p.x, p.y = q[1], (q[0] if half < 2 else 32 - q[0])
            t = p.y + (32 if half else 0)
            d1, d2 = p.x - t / 2, p.x - (32 - t / 2)
            p.lift((np.clip(1 - np.abs(d1) / 1.2, 0, 1) + np.clip(1 - np.abs(d2) / 1.2, 0, 1)) * .055)
            p.x, p.y = q
            n = p.cloud(11, 'joint', half, octaves=3)
            far = (p.x if half < 2 else p.w - p.x) if half % 2 == 0 else (p.w - p.x if half < 2 else p.x)
            p.lay(RUST, step(n * .55 + step(far, 9, 0) * .6, .5, .95) * .7, .45)
            p.lay(GRIME, step(p.y, p.h * .55, p.h) * .3 * n, .7)
        return fn

    def stain(p):
        sheet(0)(p)
        n = p.cloud(13, 'stain', octaves=3)
        p.lay(RUST, step(n * .55 + step(p.y, 11, 0) * .6, .5, .95) * .75, .42)
        p.lay(GRIME, step(p.y, 16, 0) * (.25 + n * .25), .6)
    for half in (0, 1):
        with s.only(every=('z', 2, half)):
            s.box((0, 0, 0), (16, 16, 16), 'zinc', only=('west', 'east', 'up', 'down'), on={'down': stain if not half else sheet(1), 'up': sheet(half), 'west': side(half), 'east': side(half)})
    end = lambda p: (frame(p, 3.4, 3.4, p.w - 3.4, p.h - 3.4), bolts(p, 5.6, 7, .9, '#6f7574'))
    with s.only(north=False):
        s.box((0, 0, 0), (16, 16, 16), 'zinc', only=('north',), on=end)
    with s.only(south=False):
        s.box((0, 0, 0), (16, 16, 16), 'zinc', only=('south',), on=end)

    def flange(z0, z1):
        b = lambda p: bolts(p, 1.2, 8, .7)
        s.box((-.8, -.8, z0), (16.8, 0, z1), 'steel', skip=('up',), on={'down': lambda p: [bolt(p, x, p.h / 2, .8) for x in np.arange(3, p.w, 6)] and None})
        s.box((-.8, 16, z0), (16.8, 16.8, z1), 'steel', skip=('down',))
        s.box((-.8, 0, z0), (0, 16, z1), 'steel', skip=('east', 'up', 'down'), on={'west': lambda p: [bolt(p, p.w / 2, y, .8) for y in np.arange(3, p.h, 6)] and None})
        s.box((16, 0, z0), (16.8, 16, z1), 'steel', skip=('west', 'up', 'down'), on={'east': lambda p: [bolt(p, p.w / 2, y, .8) for y in np.arange(3, p.h, 6)] and None})
    with s.only(north=True, every=('z', 2, 0)): flange(-.8, .8)
    with s.only(north=False): flange(-.12, 1.4)
    with s.only(south=False): flange(14.6, 16.12)
    with s.only(every=('z', 2, 1)):                                     # a strap round it, screwed on
        s.box((-.3, -.3, 7), (16.3, 0, 9), 'steel', skip=('up',), on={'down': lambda p: (bolt(p, 3, p.h / 2, .8), bolt(p, p.w - 3, p.h / 2, .8))})
        s.box((-.3, 0, 7), (0, 16, 9), 'steel', skip=('east', 'up', 'down'))
        s.box((16, 0, 7), (16.3, 16, 9), 'steel', skip=('west', 'up', 'down'))
    with s.only(every=('z', 6, 2)):                                     # an inspection hatch
        s.box((4, -.45, 4.5), (12, 0, 12.5), 'zinc', skip=('up',), on={'down': lambda p: (p.lift(.03), frame(p, 1, 1, p.w - 1, p.h - 1, .6, .1), bolts(p, 2, r=.8), panel(p, p.w / 2 - 2.5, p.h - 4.6, p.w / 2 + 2.5, p.h - 2.8, 'dark', .08))})
    k.prop('vent_duct', s)
    k.show('duct run', *[('vent_duct[facing=north]', 0, 0, z) for z in range(7)])


def _hoop(s, c, a, b, mat, n=12, inward=False, start=0.0, on=None, square=None) -> None:
    """The skin between two circles about an axis along z, each (radius, z): n faces that look away from the axis, or towards
    it, or (a ring rather than a tube) to the north. {@code square}: the second circle is a square's outline instead, that far from its
    middle; then n has to be a multiple of 8."""
    def at(t, r, z, sq=False):
        x, y = math.cos(t), math.sin(t)
        k = r / max(abs(x), abs(y)) if sq else r
        return np.array([c[0] + x * k, c[1] + y * k, z])
    for i in range(n):
        t0, t1 = 2 * math.pi * (i + start) / n, 2 * math.pi * (i + 1 + start) / n
        q = [at(t0, *a), at(t0, *b, bool(square)), at(t1, *b, bool(square)), at(t1, *a)]
        m = (t0 + t1) / 2
        flat = abs(a[1] - b[1]) < abs(a[0] - b[0])                      # more a ring than a tube: then it looks north
        out = np.array([0, 0, -1.0]) if flat else np.array([math.cos(m), math.sin(m), 0]) * (-1 if inward else 1)
        if np.cross(q[1] - q[0], q[3] - q[0]) @ out < 0:
            q = q[::-1]
        s.quad([tuple(v) for v in q], mat, on=on)


@makes('vent_grate')
def vent_grate(k):
    s = Solid('vent_grate', ground=False)
    s.box((2.2, 2.2, 15.6), (13.8, 13.8, 15.9), 'iron', only=('north', 'south'), on=lambda p: p.lift(-.12))
    edge = lambda p: bolts(p, 1.8, r=.9)
    s.box((.4, .4, 13.2), (15.6, 2.2, 16), 'paint:#84887e', on={'north': lambda p: (bolt(p, 2.4, 1.8), bolt(p, p.w - 2.4, 1.8), p.lay(GRIME, p.runs('dust', xs=[6, 11, 15, 20, 26], top=0, length=(3, 6), width=(2, 4)) * .6, .8))})
    s.box((.4, 13.8, 13.2), (15.6, 15.6, 16), 'paint:#84887e', on={'north': lambda p: (bolt(p, 2.4, 1.8), bolt(p, p.w - 2.4, 1.8), weep(p, (2.4, p.w - 2.4), 2, (2, 5), strength=.6))})
    for x in (.4, 13.8):
        s.box((x, 2.2, 13.3), (x + 1.8, 13.8, 16), 'paint:#84887e', skip=('up', 'down'), on={'north': lambda p: weep(p, (p.w * .5,), 0, (6, 14), strength=.45)})
    for i in range(6):
        y = 3.3 + i * 1.95
        a = -34 if i != 3 else -12
        with s.turned(('x', a, (8, y, 14.6)), *((('z', -5, (3, y, 14.6)),) if i == 3 else ())):
            s.box((2, y - .16, 13.2), (14, y + .16, 15.9), 'paint:#84887e', skip=('west', 'east', 'south'), on={'up': lambda p: p.lay(DUST, p.box(0, 0, p.w, p.h) * (.25 + .4 * p.cloud(6, 'd', octaves=3)), .55)})
    k.prop('vent_grate', s)


@makes('reinforced_vent_seal')
def reinforced_vent_seal(k):
    """A vent welded and bolted shut: thick louvres deep in a heavy frame, two bars across them."""
    s = Solid('reinforced_vent_seal', dirt=.8)
    s.box((0, 0, 2.6), (16, 16, 16), 'steel', on={'north': lambda p: p.lift(-.16), 'side': lambda p: seam(p, 0, 3, p.w, 3, .6, .05)})
    f = lambda p: (p.lift(.01), weep(p, (4, p.w - 4), 4, (6, 16), strength=.45))
    s.box((0, 13, 0), (16, 16, 2.6), 'steel', skip=('south',), on={'north': f})
    s.box((0, 0, 0), (16, 3, 2.6), 'steel', skip=('south',), on={'north': lambda p: p.lay(GRIME, p.runs('g', xs=[9, 13, 18, 23], top=0, length=(3, 7), width=(2, 4)) * .6, .7)})
    for x in (0, 13):
        s.box((x, 3, .1), (x + 3, 13, 2.6), 'steel', skip=('south', 'up', 'down'))
    for x in (1.5, 14.5):
        for y in (1.5, 8, 14.5):
            s.cyl('z', (x, y), .85, -.5, .1, 'iron', sides=6, caps=(True, False))
    for i in range(4):
        y = 4.3 + i * 2.45
        with s.turned(('x', -40, (8, y, 1.6))):
            s.box((3, y - .3, .1), (13, y + .3, 3.2), 'paint:#5f6350', skip=('west', 'east', 'south'))
    for x in (5.2, 10.8):
        s.box((x - .8, 2.2, -.35), (x + .8, 13.8, .1), 'steel', skip=(), on={'north': lambda p: (bolt(p, p.w / 2, 1.6, .8), bolt(p, p.w / 2, p.h - 1.6, .8))})
    k.prop('reinforced_vent_seal', s)


@makes('blast_vent_cluster')
def blast_vent_cluster(k):
    """Four blast pipes through a wall, a plate bolted round them, flaps that fall shut; soot over each mouth."""
    s = Solid('blast_vent_cluster')
    s.box((0, 0, 0), (16, 16, 16), 'concrete')

    def soot(p):
        p.lift(.01)
        for x in (4.2, 11.8):
            for y in (4.4, 11.6):
                X, Y = p.w - (x - 1) * 2, p.h - (y - 1) * 2
                p.lay('#1c1c1b', step(np.hypot((p.x - X) * 1.1, (p.y - Y + 5) * .75), 9.5, 3) * .7)
        bolts(p, 1.8, 13, .9)
    for face, z0, z1, out in (('north', -.6, 0, -1), ('south', 16, 16.6, 1)):
        s.box((1, 1, z0), (15, 15, z1), 'steel', on={face: soot}, skip=('south' if out < 0 else 'north',))
        for i, (x, y) in enumerate(((4.2, 4.4), (11.8, 4.4), (4.2, 11.6), (11.8, 11.6))):
            a, b = sorted((z0 if out < 0 else z1, (z0 if out < 0 else z1) + out * 1.8))
            mouth = lambda p: (p.lay('#121314', p.disc(p.w / 2, p.h / 2, p.w * .39, .5)), p.lift(p.disc(p.w / 2, p.h / 2 + 1.2, p.w * .39, .5) * (1 - p.disc(p.w / 2, p.h / 2, p.w * .36, .5)) * .06))
            s.cyl('z', (x, y), 2.7, a, b, 'old', sides=8, cap=mouth, caps=(out < 0, out > 0))
            lid = (a if out < 0 else b) + out * .05
            open_ = (i + (out > 0)) % 3 != 1
            with s.turned(('x', (52 if open_ else 6) * -out, (x, y + 2.9, lid))):
                l0, l1 = sorted((lid, lid + out * .45))
                s.box((x - 2.8, y - 2.9, l0), (x + 2.8, y + 2.9, l1), 'paint:#62664f', on=lambda p: (bolt(p, 2, 1.6, .8), bolt(p, p.w - 2, 1.6, .8)))
    k.prop('blast_vent_cluster', s)


@makes('exhaust_fan')
def exhaust_fan(k):
    """A wall fan: a square frame, a round throat, five blades behind a wire guard. Off: dust on the blades. Broken: the guard
    torn, a blade gone, the rest bent."""
    def fan(state):
        s = Solid(f'exhaust_fan_{state}', ground=False)
        s.box((.4, .4, 15.7), (15.6, 15.6, 16), 'iron', only=('north', 'south'), on=lambda p: p.lift(-.16))

        face = 'paint:#75827b'
        _hoop(s, (8, 8), (6.5, 13), (7.6, 13), face, 16, square=True)
        _hoop(s, (8, 8), (6.0, 12.6), (6.75, 13), 'steel', 16)          # its rolled lip
        _hoop(s, (8, 8), (6.0, 12.6), (6.5, 15.7), 'zinc', 16, inward=True)
        for x in (1.5, 14.5):
            for y in (1.5, 14.5):
                s.cyl('z', (x, y), .45, 12.7, 13, 'steel', sides=6, caps=(True, False))
        for lo, hi, f in (((.4, .4, 13), (15.6, .8, 16), ('down', 'up')), ((.4, 15.2, 13), (15.6, 15.6, 16), ('up', 'down')), ((.4, .4, 13), (.8, 15.6, 16), ('west', 'east')), ((15.2, .4, 13), (15.6, 15.6, 16), ('east', 'west'))):
            s.box(lo, hi, face, only=f[:1])
        gone = {1} if state == 'broken' else set()
        for i in range(5 if state != 'on' else 0):
            if i in gone: continue
            bend = {'broken': (14, -10, 20, -16, 8)[i]}.get(state, 0)
            with s.turned(('y', 28 + bend, (8, 10, 14.6)), ('z', i * 72 + 8, (8, 8, 14.6))):
                s.box((6.3, 8.8, 14.45), (9.7, 13.9, 14.7), 'steel', skip=('down',), on={'north': lambda p: p.lay(DUST, step(p.cloud(8, 'd', octaves=3), .3, .8) * .5, .5)})
        s.cyl('z', (8, 8), 1.4, 13.7, 15.6, 'paint:#6f4a42' if state != 'broken' else 'rust', sides=8, caps=(True, False), cap=lambda p: bolt(p, p.w / 2, p.h / 2, 1))
        for r, keep in ((4.6, 1), (2.6, 1)):                  # the guard
            pts = [(8 + r * math.cos(2 * math.pi * i / 12 + .26), 8 + r * math.sin(2 * math.pi * i / 12 + .26), 12.12 - i * .012) for i in range(13)]
            if state == 'broken':
                pts = pts[4:12] + [(pts[12][0] + .4, pts[12][1] - 1.4, 11.2)] if r > 3 else pts[5:9]
            s.tube(pts, .13, 'zinc', sides=3, ends=False)
        for i in range(6):
            a = math.pi / 6 + i * math.pi / 3
            if state == 'broken' and i in (0, 5): continue
            s.tube([(8 + .3 * math.cos(a), 8 + .3 * math.sin(a), 12.35), (8 + 5.2 * math.cos(a), 8 + 5.2 * math.sin(a), 12.42), (8 + 6.6 * math.cos(a), 8 + 6.6 * math.sin(a), 12.95)], .17, 'zinc', sides=3, ends=False)
        glow = {'on': ('glow:green', 12), 'off': ('plastic:maroon', 0), 'broken': ('plastic:black', 0)}[state]
        s.box((13.4, 2.7, 12.7), (14.8, 3.5, 13), glow[0], lit=glow[1])
        return s
    k.states('exhaust_fan', {f'state={n}': fan(n) for n in ('on', 'off', 'broken')}, item='state=off')
    # Running, its blades are a picture that turns: four frames to a fifth of a turn, blurred along the way they go.
    s = fan('on')
    s.bake()
    B = f'{k.ns}:block/exhaust_fan_on'
    m = s.models(B)[0, 0, 0]
    m['textures']['blades'] = B + '_blades'
    m.setdefault('elements', []).append({'from': [1.5, 1.5, 14.5], 'to': [14.5, 14.5, 14.5], 'faces': {'north': {'texture': '#blades', 'uv': [0, 0, 16, 16]}}})
    k.json('models/block/exhaust_fan_on.json', m)
    p = Paint(1, 4, 'exhaust_fan_blades').fill(Tone('#101112', '#17191a', '#202325'), .4)
    frame_ = np.floor(p.y / 32)
    dx, dy = p.x - 16, p.y - frame_ * 32 - 16
    rad = np.hypot(dx, dy)
    turn = (np.degrees(np.arctan2(dy, dx)) - frame_ * 18 + rad * 1.2) % 72 / 72
    blade = step(turn, .02, .3) * step(turn, .86, .62) * step(rad, 15.2, 14.4)
    p.lay(Tone('#4a5053', '#757c7f', '#a4aaab', of='steel'), blade * .9, .25 + .5 * turn)
    p.lift(-step(rad, 6, 3) * .1)
    k.picture('textures/block/exhaust_fan_on_blades.png', p)
    for of in ('', '_n', '_s'):
        k.json(f'textures/block/exhaust_fan_on_blades{of}.png.mcmeta', {'animation': {'frametime': 1}})


# --- Pipes and cables ------------------------------------------------------------------------------------------------


@makes('bunker_wall_pipes')
def bunker_wall_pipes(k):
    """A lagged main, a green line with a valve here and there, two conduits: they come out of the wall where the run begins
    and go back into it where it ends."""
    s = Solid('bunker_wall_pipes', along='x', ground=False)

    def lagging(p):
        for x in (6, 22):
            p.emboss(p.box(x, -9, x + 1.6, p.h + 9, .3), .07, .08)
        p.lay(GRIME, step(np.sin((p.x / p.around + .1) * 2 * math.pi), .2, 1) * .22, .6)
    pipes = ((4.2, 13.1, 2.2, 'lagging', lagging, 8), (8.9, 14.2, 1.25, 'paint:#56685a', None, 8))
    for y, z, r, mat_, on, sides in pipes:
        for cond, a, b in (({'west': True, 'east': True}, 0, 16), ({'west': False, 'east': True}, 2.8, 16), ({'west': True, 'east': False}, 0, 13.2), ({'west': False, 'east': False}, 2.8, 13.2)):
            with s.only(**cond):
                s.cyl('x', (y, z), r, a, b, mat_, sides=sides, caps=(a > 0, b < 16), on=on)
        for f, x in (('west', 2.8), ('east', 13.2)):
            with s.only(**{f: False}):
                s.cyl('z', (x, y), r * 1.07, z - r * .4, 16, mat_, sides=sides, caps=(True, False))
                s.cyl('z', (x, y), r + .8, 15.4, 16, 'rust', sides=8, caps=(True, False), cap=lambda p: bolts(p, p.w * .22, r=.7))
    for y, r in ((11.7, .55), (13.4, .75)):
        s.cyl('x', (y, 15), r, 0, 16, 'zinc', sides=6)
    # One clamp a block, on a strut screwed to the wall.
    s.box((7.2, 1.2, 15.5), (8.8, 14.8, 16), 'steel', skip=('south',), on={'north': lambda p: (bolt(p, p.w / 2, 7, .8), bolt(p, p.w / 2, p.h - 1.6, .8))})
    s.cyl('x', (4.2, 13.1), 2.45, 7.3, 8.7, 'steel', sides=8)
    s.cyl('x', (8.9, 14.2), 1.45, 7.4, 8.6, 'steel', sides=8)
    with s.only(west=True, every=('x', 4, 1)):                          # a flanged joint in the main
        for x in (-1, .1):
            s.cyl('x', (4.2, 13.1), 2.9, x, x + .9, 'rust', sides=8, cap=lambda p: bolts(p, p.w * .2, r=.7))
    with s.only(west=True, east=True, every=('x', 7, 3)):               # the lagging torn off and the place wound with tape
        s.cyl('x', (4.2, 13.1), 2.32, 10.2, 14.6, 'old', sides=8, on=lambda p: p.lift(-p.every(3, .8, 'y', 1) * .07))
    with s.only(every=('x', 5, 2)):                                     # a valve in the green line
        s.box((10.4, 7.6, 12.6), (12.9, 10.2, 15.6), 'paint:#56685a', on={'north': lambda p: bolts(p, 1.1, r=.6)})
        s.cyl('z', (11.7, 8.9), .4, 11, 12.6, 'zinc', sides=6, caps=(False, False))
        n = 8
        ring = [(11.7 + 1.9 * math.cos(2 * math.pi * i / n), 8.9 + 1.9 * math.sin(2 * math.pi * i / n), 11.1 - i * .02) for i in range(n + 1)]
        s.tube(ring, .28, 'paint:#80453b', sides=4, ends=False)
        s.box((9.9, 8.7, 10.93), (13.5, 9.1, 11.06), 'paint:#80453b')
        s.box((11.5, 7.1, 11.02), (11.9, 10.7, 11.1), 'paint:#80453b')
    k.prop('bunker_wall_pipes', s)
    k.show('pipes', *[('bunker_wall_pipes[facing=north]', x, 0, 0) for x in range(6)])


@makes('bunker_cable_tray')
def bunker_cable_tray(k):
    """A ladder tray hung from the ceiling. It goes whichever way its neighbours do: in front and behind it is a run along z,
    else it lies along x against the back of its block."""
    s = Solid('bunker_cable_tray', along='xz', ground=False)

    def tray(axis, c, hang):
        swap = lambda a, y, b: (a, y, b) if axis == 'x' else (b, y, a)   # a: along the run, b: across it

        def box(a0, a1, y0, y1, b0, b1, mat, skip=(), **kw):
            lo, hi = swap(a0, y0, b0), swap(a1, y1, b1)
            s.box(lo, hi, mat, skip=skip, **kw)
        ends = ('west', 'east') if axis == 'x' else ('north', 'south')
        for w in (-1, 1):
            b = c + w * 3.1
            box(0, 16, 11.4, 13.4, b - .25, b + .25, 'zinc', skip=ends)
        for a in (2, 6, 10, 14):
            box(a - .5, a + .5, 11.5, 11.9, c - 2.85, c + 2.85, 'zinc', skip=(('north', 'south') if axis == 'x' else ('west', 'east')))
        for b, y, r, m in ((c - 1.9, 12.6, .75, 'rubber'), (c - .35, 12.5, .6, 'plastic:grey'), (c + .9, 12.75, .8, 'rubber'), (c + 2.2, 12.4, .5, 'plastic:maroon')):
            s.cyl(axis, (y, b) if axis == 'x' else (b, y), r, 0, 16, m, sides=5, caps=(False, False))
        # A cable that would not stay put sags between two rungs.
        s.tube([swap(a, y, c - .9 + i * .25) for i, (a, y) in enumerate(((0, 12.9), (4, 12.6), (8, 10.9), (12, 12.4), (16, 12.9)))], .38, 'plastic:dark', sides=4, ends=False)
        with s.only(every=hang):
            for w in (-1, 1):
                b = c + w * 3.6
                box(7.75, 8.25, 11.1, 16, b - .25, b + .25, 'steel', skip=('up',))
            box(7.4, 8.6, 10.8, 11.35, c - 4, c + 4, 'steel')
        with s.only(every=('xz'['xz'.index(axis)], 11, 4)):              # one cut through, hanging
            s.tube([swap(5, 12.4, c + 1.6), swap(7, 10.6, c + 1.9), swap(7.6, 7, c + 2.0), swap(7.0, 4.2, c + 1.6)], .42, 'rubber', sides=4)
            s.tube([swap(7.0, 4.2, c + 1.6), swap(6.8, 3.4, c + 1.3)], .2, 'copper', sides=3)
    with s.only(north=True): tray('z', 8, ('z', 2, 0))
    with s.only(north=False, south=True): tray('z', 8, ('z', 2, 0))
    with s.only(north=False, south=False): tray('x', 12, None)
    k.prop('bunker_cable_tray', s)
    k.show('tray run', *[('bunker_cable_tray[facing=north]', 0, 0, z) for z in range(6)])
    k.show('tray along', *[('bunker_cable_tray[facing=north]', x, 0, 0) for x in range(4)])


@makes('fuel_pipe_manifold')
def fuel_pipe_manifold(k):
    """Two risers out of a drip tray, a valve on each, joined across the top; a gauge, a hose coupling with its cap on a chain."""
    s = Solid('fuel_pipe_manifold')
    body = 'paint:#6d6f62'

    def tray(p):
        p.lay('#171513', step(p.cloud(9, 'fuel', octaves=4), .42, .6) * .8)
        p.lay('#5a4a5e', step(p.cloud(7, 'sheen', octaves=3), .62, .75) * step(p.cloud(9, 'fuel', octaves=4), .5, .6) * .35)
    s.box((1, 0, 3), (15, .8, 13), 'steel', on={'up': tray}, skip=('down',))
    for lo, hi in (((1, .8, 3), (15, 2, 3.6)), ((1, .8, 12.4), (15, 2, 13)), ((1, .8, 3.6), (1.6, 2, 12.4)), ((14.4, .8, 3.6), (15, 2, 12.4))):
        s.box(lo, hi, 'steel')
    disc = lambda p: bolts(p, p.w * .2, r=.8)
    for x, wheel in ((4.6, '#80453b'), (11.4, '#a08650')):
        s.cyl('y', (x, 8), 1.6, .8, 13, body, sides=8, caps=(False, False))
        for y in (2.2, 3.1, 9.6, 10.5):
            s.cyl('y', (x, 8), 2.6, y, y + .8, 'rust' if y in (3.1, 9.6) else body, sides=8, cap=disc)
        s.box((x - 1.9, 4.6, 5.9), (x + 1.9, 8.8, 10.1), body, on={'side': lambda p: bolts(p, 1.4, r=.8)})
        s.cyl('z', (x, 6.7), .5, 3.4, 5.9, 'zinc', sides=6, caps=(False, False))
        ring = [(x + 2.3 * math.cos(2 * math.pi * i / 10), 6.7 + 2.3 * math.sin(2 * math.pi * i / 10), 3.6 - i * .008) for i in range(11)]
        s.tube(ring, .34, f'paint:{wheel}', sides=4, ends=False)
        s.box((x - 2.1, 6.45, 3.08), (x + 2.1, 6.95, 4.04), f'paint:{wheel}')
        s.box((x - .25, 4.6, 3.16), (x + .25, 8.8, 3.96), f'paint:{wheel}')
        s.cyl('y', (x, 8), 1.9, 12.6, 14.2, body, sides=8)
    s.cyl('x', (13.2, 8), 1.45, 4.6, 11.4, body, sides=8, caps=(False, False))
    s.cyl('x', (13.2, 8), 1.45, 11.4, 14.6, body, sides=8, caps=(False, False))
    s.cyl('x', (13.2, 8), 2.2, 14.4, 15.4, 'zinc', sides=8, cap=lambda p: (p.lift(-p.disc(p.w / 2, p.h / 2, p.w * .25, .5) * .1)))
    s.tube([(15, 11.2, 8), (14.6, 9.4, 7.6), (13.6, 8.8, 7.4)], .18, 'zinc', sides=3)
    s.cyl('y', (8, 8), .5, 14.4, 15.2, 'zinc', sides=6, caps=(False, False))
    dial = lambda p: (p.lay('#c8c4b2', p.disc(p.w / 2, p.h / 2, p.w * .38, .4)), scratch(p, p.w / 2, p.h / 2, p.w * .72, p.h * .3, '#7a2f27', .7), p.lift(-p.box(p.w * .3, p.h * .7, p.w * .7, p.h * .76, .3) * .2))
    s.cyl('z', (8, 16.3), 1.35, 7.4, 8.65, 'zinc', sides=8, cap=dial)
    k.prop('fuel_pipe_manifold', s)


# --- Sheet iron -----------------------------------------------------------------------------------------------------


def _iron_sheet() -> Paint:
    """Corrugated sheets a block wide and about two high, nailed up one beside another by whoever had them: zinc gone dull,
    zinc gone white, one that had been painted, and those that have rusted through to brown from the lap down and the foot up."""
    p = Paint(16, 8, 'corrugated_sheet')
    f = (p.x % 8) / 8
    crest = step(f, .47, .53) * step(f, 1.0, .97)
    slow = p.cloud(70, 'slow', octaves=3, stretch=1.5)
    fall = p.cloud(9, 'fall', octaves=4, stretch=9)                     # whatever runs, runs down the ribs
    grit = p.cloud(26, 'grit', octaves=5, rough=.6, stretch=2)
    r = p.rng('sheets')
    looks = [('#717b7a', 0.0), ('#717b7a', .08), ('#858b85', .02), ('#7a7a71', .2), ('#6d7776', .12), ('#74695e', .46), ('#64726b', .06), ('#838982', .1), ('#76807f', .0), ('#7a7a71', .14), ('#747d7b', .16), ('#6f7977', .04)]
    pick = np.zeros((4, 16), int)
    for j in range(4):
        for i in range(16):                                             # no two alike side by side or one over another
            near = {pick[j, i - 1] if i else -1, pick[j - 1, i] if j else -1, pick[j, 0] if i == 15 else -1, pick[0, i] if j == 3 else -1}
            pick[j, i] = r.choice([k for k in range(len(looks)) if k not in near and looks[k][0] not in {looks[n][0] for n in near if n >= 0}])
    slip = np.where((np.arange(16) + np.arange(4)[:, None]) % 3 == 0, r.integers(-5, 6, (4, 16)), 0)
    i, j = np.minimum((p.x // 32).astype(int), 15), np.zeros_like(p.x, int)
    dy = np.full_like(p.x, 1e9)
    for n in range(4):                                                  # whose sheet this is, and how far down it
        d = (p.y - n * 64 - slip[n][i]) % p.h
        j, dy = np.where(d < dy, n, j), np.minimum(d, dy)
    from ..surface import hexes, to_lab
    p.lab = to_lab(hexes(*[c for c, _ in looks]))[pick[j, i]]
    p.lift(r.uniform(-.02, .02, (4, 16))[j, i])
    up = step(dy, 24, 64) * .3 + step(dy, 18, 0) * .2
    rust = grit * .3 + slow * .25 + fall * .3 + up + np.array([a for _, a in looks])[pick[j, i]] - .28
    p.lift((fall - .5) * .05)
    p.lay(RUST, step(rust, .3, .62) * .4, .8)
    p.lay(RUST, step(rust, .5, .74) * .7, .42 + (fall - .5) * .3 + (slow - .5) * .2)
    p.lay(RUST, step(rust, .76, 1.0) * .7, .22 + grit * .15)
    p.lift(crest * .045 - (1 - crest) * .06)
    p.lift(step(f, .5, .53) * step(f, .62, .56) * .055 - step(f, .9, .95) * step(f, 1.0, .98) * .05)
    p.lift(-step(p.x % 32, 1.5, .3) * .12)                              # where one lies over the next
    p.lift(-step(dy, 2.4, .3) * .15 + step(np.abs(dy - 63), .8, .3) * .07)
    heads = [(x * 32 + c, n * 64 + slip[n][x] + d) for n in range(4) for x in range(16) for c in (6, 22) for d in (-5, 27)]
    m = p.draw(lambda d, at: [d.ellipse([*at(x - .9, y - .9), *at(x + .9, y + .9)], fill=255) for x, y in heads], .1)
    p.lay(RUST, m * .7, .6)
    p.lift(np.clip(m - p.shift(m, .6, .6), 0, 1) * .12 - np.clip(p.shift(m, .5, .7) - m, 0, 1) * .16)
    tails = [h for h in heads if r.random() < .6]
    p.lay(RUST, p.runs('nails', xs=[x for x, _ in tails], top=[(y + .6) % p.h for _, y in tails], length=(6, 24), width=(.8, 1.7)) * .5, .5)
    p.lay(GRIME, step(slow, .5, 1) * .2 * (1.3 - crest), .7)
    return p


@makes('corrugated_sheet')
def corrugated_sheet(k):
    """Waved iron nailed to two battens. The picture of it, sixteen blocks by eight, lies over the world, so a wall is of sheets
    and not of blocks."""
    s = Solid('corrugated_sheet_battens', along='x', ground=False)
    for y in (2.5, 13.5):
        s.box((0, y - 1.1, 8.8), (16, y + 1.1, 10), 'timber:#6f6350', skip=('west', 'east'))
    s.bake()
    B = f'{k.ns}:block/corrugated_sheet'
    m = s.models(B + '_battens')[0, 0, 0]
    k._png('textures/block/corrugated_sheet_battens.png', s)
    k.picture('textures/block/corrugated_sheet.png', _iron_sheet())
    m['loader'] = 'apoc_fx:kit'
    m['textures'] = {'particle': B, 'all': B + '_battens', 'sheet': B}
    m['sheets'] = {'sheet': [16, 8]}
    face = {'texture': '#sheet'}
    m.setdefault('elements', [])
    for i in range(8):                                                  # out and in by turns; what is out has the sides
        out = i % 2 == 1
        z = 7.3 if out else 8.5
        # The picture's crests are its odd halves counted from its left, and seen from the front its left is the east.
        lo, hi = [14 - i * 2, 0, z], [16 - i * 2, 16, z + .3]
        a, b_ = (lo[0], hi[0]) if out else (max(0, lo[0] - .1), min(16, hi[0] + .1))   # tucked under its neighbours
        faces = {'north': face, 'south': face, 'up': face, 'down': face}
        m['elements'].append({'from': [num(a), 0, z], 'to': [num(b_), 16, num(z + .3)], 'faces': faces})
        if out:
            for x in (lo[0], hi[0] - .25):
                m['elements'].append({'from': [x, 0, 7.3], 'to': [x + .25, 16, 8.6], 'faces': {'west': face, 'east': face, 'south': face}})
    k.json('models/block/corrugated_sheet.json', m)
    k.state('corrugated_sheet', {'': 'corrugated_sheet'}, True)
    k.json('models/item/corrugated_sheet.json', {'parent': B})
    k.show('sheet wall', *[('corrugated_sheet[facing=north]', x, y, 0) for x in range(8) for y in range(4)])


# --- The wharf ------------------------------------------------------------------------------------------------------


@makes('pier_piling')
def pier_piling(k):
    """A pile of eight sides, tarred, split by the sun, banded with iron. Where the sea's surface stands (block 62, and the
    piers stand in the sea) barnacles and weed go round it, and under a deck it has its cap."""
    def pile(name, tide):
        s = Solid(name, along='y', ground=False)

        def bark(p):
            p.x = p.x + getattr(p, 'left', 0) * 0
            n = p.cloud(5, 'check', octaves=2, stretch=6)
            c = step(n, .3, .2) * step(p.cloud(9, 'where', octaves=2, stretch=2), .5, .7)
            p.lift(-c * .16)
            p.lift(np.clip(p.shift(c, .6, 0) - c, 0, 1) * .05)
            p.lay('#20211f', step(p.cloud(20, 'tar', octaves=4, stretch=3), .3, .85) * .5)
        rings = lambda p: (p.fill(Tone('#4a4034', '#6d5f4c', '#8d7e67'), .5), [p.lift(-step(np.abs(np.hypot(p.x - p.w / 2, p.y - p.h / 2) - r), .7, .3) * .06) for r in (3, 5.5, 8, 11, 13.5)],
                           p.lift(-p.crack(p.w / 2, p.h / 2, 13, 40, 1, width=.9) * .2), p.lift(-p.crack(p.w / 2, p.h / 2, 13, 170, 2, width=.9) * .2), p.lift(-p.crack(p.w / 2, p.h / 2, 12, 280, 3, width=.9) * .2)) and None
        s.cyl('y', (8, 8), 8.6, 0, 16, ('timber_up:#5a5043', 'wood'), sides=8, on=bark, cap=rings, caps=(True, False))
        with s.only(every=('y', 4, 1)):
            s.cyl('y', (8, 8), 8.85, 6, 8.2, 'rust', sides=8, caps=(True, True), on=lambda p: bolt(p, (p.x[0, 0] // 11) * 11 + 6, p.h / 2, 1.1))
        with s.only(up=False):                                          # its cap, square, which bears the deck
            s.box((0, 13.2, 0), (16, 16, 16), 'timber:#6a5f4f', on={'side': lambda p: (bolt(p, 4, p.h / 2, 1.1, RUST), bolt(p, p.w - 4, p.h / 2, 1.1, RUST), weep(p, (4, p.w - 4), p.h / 2, (2, 3)))})
        if tide:
            with s.only(every=('y', 64, 62), up=True):
                def crust(p):
                    n = p.cloud(4, 'b', octaves=2)
                    p.fill(Tone('#4c4e45', '#74766b', '#9a9b8d'), .25 + n * .5)
                    p.lift(-step(np.abs(n - .55), .1, .03) * .12)
                    p.lay(MOSS, step(p.y + p.cloud(9, 'm', octaves=2) * 6, 6, 13) * .7, .2)
                    edge = np.sin(p.x * .41) * 1.3 + np.sin(p.x * .97 + 1) * .9 + (p.cloud(3, 'e', octaves=2) - .5) * 1.6
                    p.cut(1 - step(p.y - edge, 2.4, 2.9) * step(p.y - edge, p.h - 2.6, p.h - 3.2))
                s.cyl('y', (8, 8), 8.95, 7.2, 14.8, 'soil', sides=8, caps=(False, False), hollow=True, on=crust)
                for i in range(8):                                      # weed, hanging in the swell
                    a = i * math.pi / 4 + .2
                    x, z = 8 + 8.7 * math.cos(a), 8 + 8.7 * math.sin(a)
                    dx, dz = -math.sin(a) * 1.9, math.cos(a) * 1.9
                    s.quad([(x - dx, 11, z - dz), (x - dx * .8 + math.cos(a), 1.5 + i % 3 * 2, z - dz * .8 + math.sin(a)), (x + dx * .8 + math.cos(a), 1.5 + i % 3 * 2, z + dz * .8 + math.sin(a)), (x + dx, 11, z + dz)], 'leaf', both=True, on=_weed(i))
        return s
    k.solid('pier_piling', pile('pier_piling', True))
    k.solid('pier_piling_horizontal', pile('pier_piling_horizontal', False))
    B = f'{k.ns}:block/'
    k.raw_state('pier_piling', {'variants': {'axis=x': {'model': B + 'pier_piling_horizontal', 'x': 90, 'y': 90}, 'axis=y': {'model': B + 'pier_piling'}, 'axis=z': {'model': B + 'pier_piling_horizontal', 'x': 90}}})
    k.item('pier_piling', pile('pier_piling_item', False), 'pier_piling_horizontal')
    k.show('piling', *[('pier_piling[axis=y]', 0, y, 0) for y in range(4)])
    k.show('piling at sea', *[('pier_piling[axis=y]', 0, y, 0) for y in range(60, 65)])


def _weed(i: int):
    def fn(p):
        p.lay('#3b4229', np.ones_like(p.x) * .6)
        n = p.cloud(3, 'w', i, octaves=2, stretch=5)
        p.cut(step(n - .15 + p.y / p.h * .55, .42, .48))
    return fn


def _ring(cx, cz, y, r, n=14, start=0.0, turn=1.0, dy=0.08):
    return [(cx + r * math.cos(start + 2 * math.pi * turn * i / n), y + dy * i / n, cz + r * math.sin(start + 2 * math.pi * turn * i / n)) for i in range(n + 1)]


@makes('mooring_bollard')
def mooring_bollard(k):
    """Cast iron, eight-sided near enough to round, its neck polished by a hundred years of rope; the last one still on it."""
    s = Solid('mooring_bollard')
    s.cyl('y', (8, 8), 7, 0, 1.3, 'iron', sides=12, caps=(False, True), cap=lambda p: [bolt(p, p.w / 2 + math.cos(i * math.pi / 3 + .3) * 11.6, p.h / 2 + math.sin(i * math.pi / 3 + .3) * 11.6, 1.2, RUST) for i in range(6)] and None)
    s.cyl('y', (8, 8), 5.6, 1.3, 3.4, 'iron', sides=12, r2=3.9, caps=(False, False))
    s.cyl('y', (8, 8), 3.9, 3.4, 9.4, 'iron', sides=12, caps=(False, False), on=lambda p: p.lay(STEEL, step(np.abs(p.y - 7), 5, 2) * .7, .6 + .25 * p.cloud(6, 'pol', octaves=2)))
    s.cyl('y', (8, 8), 3.9, 9.4, 11, 'iron', sides=12, r2=5.8, caps=(False, False))
    def band(p):
        """A white line round its head, what is left of it, and rust under the lip."""
        k = np.sin(p.x * .13 + 1) * .5 + np.sin(p.x * .37) * .3
        p.lay('#a09a84', step(p.y, .6, 1.1) * step(p.y, 3.6, 3.0) * step(k + (p.cloud(8, 'w', octaves=2) - .5) * .5, -.45, -.1) * .8)
        weep(p, (4, 15, 30, 44, 57), 0, (2, 5), strength=.4)
    s.cyl('y', (8, 8), 5.8, 11, 13, 'iron', sides=12, caps=(False, False), on=band)
    s.cyl('y', (8, 8), 5.8, 13, 14.6, 'iron', sides=12, r2=3.4, caps=(False, True))
    for i in range(3):                                                  # three turns, the last one let go over the foot
        s.tube(_ring(8, 8, 4.6 + i * 1.35, 4.55, 12, i * .3), .7, 'rope', sides=4, ends=False)
    s.tube([(3.6, 6.4, 6.6), (2.6, 5.2, 5.0), (1.4, 2.6, 3.4), (.9, .75, 1.8), (2.6, .68, .9), (5.4, .66, .8)], .66, 'rope', sides=4)
    k.prop('mooring_bollard', s)


@makes('coiled_mooring_rope')
def coiled_mooring_rope(k):
    s = Solid('coiled_mooring_rope')
    for i, (r, y, cx) in enumerate(((5.9, .85, 8), (5.75, 2.3, 8.2), (5.5, 3.7, 7.8))):
        s.tube(_ring(cx, 8 + (i - 1) * .2, y, r, 14, i * .4), .85, 'rope', sides=5, ends=False)
    s.tube(_ring(8, 8, .75, 4.1, 10, .3), .7, 'rope', sides=4, ends=False)
    s.tube([(13.2, 4.4, 7.4), (14.7, 2.7, 5.6), (15.2, .95, 3.2), (13.7, .74, 1.5), (10.6, .7, 1.15), (8.4, .66, 1.0)], .66, 'rope', sides=4)
    k.prop('coiled_mooring_rope', s)


@makes('dock_rubber_fender')
def dock_rubber_fender(k):
    """A lorry tyre on two chains before a plank, white with salt where it dries, green where it does not."""
    s = Solid('dock_rubber_fender', ground=False)
    s.box((.6, 0, 14.6), (15.4, 16, 16), 'timber_up:#6b6152', on={'north': lambda p: (bolts(p, 2.4, 0, 1.2, RUST), weep(p, (2.4, p.w - 2.4), 3, (6, 14)), p.lay(MOSS, step(p.y + p.cloud(9, 'm', octaves=2) * 12, p.h - 4, p.h + 6) * .7, .2))})
    c = (8, 7.2)

    def tread(p):
        w = (p.y if p.h > p.w else p.x) % 8 / 8
        p.lift(-step(np.abs(w - .5), .15, .07) * .12)
        p.lay('#77786f', np.full_like(p.x, .16))
    salt = lambda p: p.lay('#77786f', np.full_like(p.x, .22))
    _hoop(s, c, (6.9, 11.6), (6.9, 14.6), 'rubber', 16, on=tread)
    _hoop(s, c, (6.3, 10.5), (6.9, 11.6), 'rubber', 16)                 # shoulder
    _hoop(s, c, (5.0, 10.2), (6.3, 10.5), 'rubber', 16, on=salt)        # side wall, a rib round it, the bead
    _hoop(s, c, (4.6, 10.5), (5.0, 10.2), 'rubber', 16, inward=True)
    _hoop(s, c, (3.7, 10.7), (4.6, 10.5), 'rubber', 16, on=salt)
    _hoop(s, c, (3.7, 10.7), (4.1, 14.6), 'rubber', 16, inward=True)
    for x in (4.2, 11.8):                                               # chain: links by turns edge on and flat
        for i in range(4):
            y = 15.6 - i * 1.5
            w, d = (.65, .2) if i % 2 else (.2, .65)
            s.box((x - w, y - 1.7, 13.3 - d), (x + w, y, 13.3 + d), 'rust')
    k.prop('dock_rubber_fender', s)


@makes('dock_cargo_winch')
def dock_cargo_winch(k):
    """A drum between two flanges, half wound with wire rope, geared to an electric motor; a brake lever, a bed bolted down."""
    s = Solid('dock_cargo_winch')
    blue = 'paint:#586a6b'
    for z in (3.2, 11):
        s.box((1, 0, z), (15, 1.8, z + 1.8), 'steel', skip=('down',), on={'up': lambda p: (bolt(p, 2.4, p.h / 2, 1.1, RUST), bolt(p, p.w - 2.4, p.h / 2, 1.1, RUST))})
    s.box((9.8, 1.8, 3), (14.6, 9.2, 10.4), blue, on={'up': lambda p: bolts(p, 1.8, 5, .9), 'north': lambda p: (bolts(p, 1.8, 5, .9), panel(p, 3, 4, p.w - 3, 8, 'silver', .06)), 'east': lambda p: (bolts(p, 1.8, 5, .9), weep(p, (4, 12, 22), 6, (5, 12)))})
    s.cyl('x', (4.6, 12.2), 2.4, 5.2, 13.8, blue, sides=8, on=lambda p: p.lift(-p.every(3, 1.1, 'y') * .12), cap=lambda p: (vent(p, 2, 2, p.w - 2, p.h - 2, 2), bolt(p, p.w / 2, p.h / 2, 1.2)))
    s.box((6.6, 6.6, 11.2), (9.4, 8.2, 13.4), 'steel', on={'side': lambda p: bolts(p, 1, r=.6)})
    for x in (1.6, 8.8):
        s.cyl('x', (7, 6.8), 5.2, x, x + .9, blue, sides=12, cap=lambda p: (p.lift(-p.disc(p.w / 2, p.h / 2, p.w * .36, .5) * .06), [p.lift(-p.disc(p.w / 2 + math.cos(i * 1.257) * p.w * .27, p.h / 2 + math.sin(i * 1.257) * p.w * .27, 2.6, .5) * .16) for i in range(5)]) and None)
    lay = lambda p: (p.lay('#6b675d', np.full_like(p.x, .55)), p.lift(-p.every(2, .9, 'y', .5) * .12), p.lay(RUST, np.full_like(p.x, .18), .5))
    s.cyl('x', (7, 6.8), 3.9, 2.5, 6.4, 'zinc', sides=10, caps=(False, True), on=lay)
    s.cyl('x', (7, 6.8), 3.2, 6.4, 8.8, 'zinc', sides=10, caps=(False, False), on=lay)
    s.tube([(4.4, 7.0, 2.9), (4.5, 4.2, 2.2), (4.9, 1.2, 1.4), (6.5, .4, 1.0), (8.6, .4, 1.6)], .35, 'zinc', sides=4)
    s.box((1.0, 1.8, 5.6), (1.6, 7.6, 8.4), 'steel')
    s.cyl('x', (7, 6.8), 1.1, .7, 1.7, 'rust', sides=8, caps=(True, False))
    s.tube([(12.4, 8.8, 4.6), (12.4, 12, 3.8), (12.4, 14.4, 2.6)], .38, 'steel', sides=4)
    s.cyl('y', (12.4, 2.5), .62, 13.6, 15.0, 'paint:#80453b', sides=6)
    k.prop('dock_cargo_winch', s)


# --- The overhead rail ----------------------------------------------------------------------------------------------


@makes('ceiling_rail')
def ceiling_rail(k):
    """An I-section with a conductor along its web (it glows faintly when the motor drives it), its lower flange bright where
    the trolley's wheels run. A straight piece is one length of it, spliced every third block and hung from the ceiling every
    second if it hangs low; where rails meet or end there is a hub with an arm to each side."""
    ways = ('north', 'east', 'south', 'west')
    kinds = ('off', 'on', 'broken')

    def length(s, kind, o, z0, z1, ends=False, hang=False, wire=True):
        """The section from z0 to z1, its top at 16 + o."""
        skip = () if ends else ('north', 'south')
        shine = lambda p: p.lay(STEEL, step(np.abs(p.x - p.w / 2), p.w * .3, p.w * .42) * (.55 + .3 * p.cloud(14, 'run', octaves=2)), .8)
        s.box((5, 15.1 + o, z0), (11, 15.98 + o, z1), 'iron', skip=skip)
        s.box((5, 13 + o, z0), (11, 13.8 + o, z1), 'iron', skip=skip, on={'down': shine, 'up': shine})
        s.box((7.4, 13.8 + o, z0), (8.6, 15.1 + o, z1), 'iron', skip=('up', 'down', *skip))
        if wire:
            live = kind == 'on'
            for x in (6.7, 8.6):
                s.box((x, 14.15 + o, z0), (x + .7, 14.75 + o, z1), 'glow:#b98f55' if live else 'copper', skip=(*skip, 'east' if x < 8 else 'west'), lit=8 if live else 0)

    def splice(s, o, z0, z1):
        s.box((4.7, 12.7 + o, z0), (11.3, 13 + o, z1), 'steel', skip=('up',), on={'down': lambda p: bolts(p, 1.8, r=.9)})

    def hanger(s):
        for x in (5.2, 10.8):
            s.cyl('y', (x, 8), .45, 2.0, 15.4, 'zinc', sides=6, caps=(False, False))
            s.cyl('y', (x, 8), .9, 2.95, 3.5, 'steel', sides=6)
        s.box((4, 15.3, 6.6), (12, 16, 9.4), 'steel', skip=('up',), on={'down': lambda p: bolts(p, 1.4, r=.8)})

    def run(kind, drop):
        s = Solid(f'ceiling_rail_run{drop}{kind}', along='z', ground=False, dirt=.6)
        o = -13 if drop else 0
        if kind == 'broken':                                            # torn in the middle, each half sagging from its own end
            for way in (1, -1):
                with s.turned(('x', 13 * way, (8, 15.9 + o, 8 - 8 * way)), ('z', 5 * way, (8, 15.9 + o, 8))):
                    z0, z1 = (0, 7.3) if way > 0 else (8.9, 16)
                    s.box((5, 15.1 + o, z0), (11, 15.9 + o, z1), 'rust')
                    s.box((5, 13 + o, z0), (11, 13.8 + o, z1), 'rust')
                    s.box((7.4, 13.8 + o, z0), (8.6, 15.1 + o, z1), 'rust', skip=('up', 'down'))
            s.tube([(9, 13.6 + o, 5.5), (9.6, 11 + o, 6.8), (9.3, 8.2 + o, 7.4)], .28, 'rubber', sides=4)
            s.tube([(9.3, 8.2 + o, 7.4), (9.1, 7.5 + o, 7.3)], .15, 'copper', sides=3)
            return s
        length(s, kind, o, 0, 16)
        with s.only(every=('z', 3)):
            splice(s, o, 5, 11)
        if drop:
            with s.only(every=('z', 2)):
                hanger(s)
        return s

    def hub(kind, drop):
        s = Solid(f'ceiling_rail_hub{drop}{kind}', ground=False, dirt=.6)
        o = -13 if drop else 0
        m = 'iron' if kind != 'broken' else 'rust'
        s.box((5, 15.1 + o, 5), (11, 15.98 + o, 11), m)
        s.box((5, 13 + o, 5), (11, 13.8 + o, 11), m)
        s.box((7.4, 13.8 + o, 5), (8.6, 15.1 + o, 11), m, skip=('up', 'down'))
        s.box((5, 13.8 + o, 7.4), (11, 15.1 + o, 8.6), m, skip=('up', 'down'))
        s.box((4.6, 12.6 + o, 4.6), (11.4, 13 + o, 11.4), 'steel', on={'down': lambda p: bolts(p, 2, 4.6, 1)})
        if drop:
            hanger(s)
        return s

    def arm(kind, drop):
        s = Solid(f'ceiling_rail_arm{drop}{kind}', along='z', ground=False, dirt=.6)
        o = -13 if drop else 0
        if kind == 'broken':
            with s.turned(('x', 17, (8, 15.4 + o, 5)), ('z', 7, (8, 15 + o, 0))):
                s.box((5.3, 14.9 + o, .3), (10.7, 15.7 + o, 5.2), 'rust')
                s.box((7.4, 13.5 + o, .1), (8.6, 14.9 + o, 5.2), 'rust')
                s.box((5.3, 12.8 + o, .4), (10.7, 13.5 + o, 5.2), 'steel')
            return s
        length(s, kind, o, 0, 5)
        return s
    for drop, tag in ((False, 'flush'), (True, 'drop')):
        for kind in kinds:
            k.solid(f'ceiling_rail_run_{tag}_{kind}', run(kind, drop))
            k.solid(f'ceiling_rail_hub_{tag}_{kind}', hub(kind, drop))
            k.solid(f'ceiling_rail_arm_{tag}_{kind}', arm(kind, drop))
    s = Solid('ceiling_rail_hanger_up', ground=False)
    for x in (5.6, 10.4):
        s.cyl('y', (x, 8), .5, 16, 31, 'zinc', sides=6, caps=(False, False))
        s.cyl('y', (x, 8), .9, 16, 16.8, 'steel', sides=6)
    s.box((4.4, 31, 5.6), (11.6, 32, 10.4), 'steel', on={'down': lambda p: bolts(p, 1.8, r=.9)})
    k.solid('ceiling_rail_hanger_up', s)
    straight = {('north', 'south'): 0, ('east', 'west'): 90}
    joins = [tuple(w for i, w in enumerate(ways) if n >> i & 1) for n in range(16)]
    full = lambda on: {w: str(w in on).lower() for w in ways}
    out = [{'when': {'mount': 'suspended'}, 'apply': k._variant('ceiling_rail_hanger_up')}]
    for mount, tag in (('flush|suspended', 'flush'), ('drop', 'drop')):
        for kind in kinds:
            cond = {'mount': mount, 'broken': str(kind == 'broken').lower(), **({} if kind == 'broken' else {'powered': str(kind == 'on').lower()})}
            for on, turn in straight.items():
                out.append({'when': {**cond, **full(on)}, 'apply': k._variant(f'ceiling_rail_run_{tag}_{kind}', turn)})
            rest = [on for on in joins if on not in straight]
            out.append({'when': {'OR': [{**cond, **full(on)} for on in rest]}, 'apply': k._variant(f'ceiling_rail_hub_{tag}_{kind}')})
            for i, w in enumerate(ways):
                out.append({'when': {'OR': [{**cond, **full(on)} for on in rest if w in on]}, 'apply': k._variant(f'ceiling_rail_arm_{tag}_{kind}', i * 90)})
    k.raw_state('ceiling_rail', {'multipart': out})
    icon = Solid('ceiling_rail_item', ground=False)
    icon.box((5, 8.1, 0), (11, 9, 16), 'iron')
    icon.box((5, 6, 0), (11, 6.8, 16), 'steel')
    icon.box((7.4, 6.8, 0), (8.6, 8.1, 16), 'iron')
    icon.box((8.6, 7.1, 0), (9.3, 7.8, 16), 'copper')
    k.item('ceiling_rail', icon, None, 'ceiling_rail_item')
    k._png('textures/block/ceiling_rail_item.png', icon)
    R = lambda mount, kind, *on: f'ceiling_rail[mount={mount},broken={str(kind == "broken").lower()},powered={str(kind == "on").lower()},' + ','.join(f'{w}={v}' for w, v in full(on).items()) + ']'
    for mount, kind in (('flush', 'off'), ('flush', 'on'), ('drop', 'off'), ('suspended', 'off')):
        k.show(f'rail {mount} {kind}', (R(mount, kind, 'south'), 0, 0, 0), *[(R(mount, kind, 'north', 'south'), 0, 0, z) for z in range(1, 5)], (R(mount, kind, 'north', 'east'), 0, 0, 5), (R(mount, kind, 'west', 'east'), 1, 0, 5), (R(mount, kind, 'west'), 2, 0, 5))
    k.show('rail broken', *[(R('flush', 'broken' if z == 2 else 'off', 'north', 'south'), 0, 0, z) for z in range(5)])


@makes('rail_motor')
def rail_motor(k):
    """The drive of the overhead rail: a finned motor and its gear case under the rail, a switch box on its front with a lever
    and a lamp. Shot or blown up: black, its cover gone."""
    def motor(kind, wall):
        s = Solid(f'rail_motor_{kind}{wall}', ground=False)
        case = 'paint:#8c7b52' if kind != 'broken' else 'rust'
        # the rail through it
        s.box((5, 15.1, 0), (11, 15.98, 16), 'iron')
        s.box((7.4, 13.8, .1), (8.6, 15.1, 15.9), 'iron', skip=('up', 'down'))
        s.box((5, 13, 0), (11, 13.8, 16), 'iron')
        for x in (3.6, 11.4):                                           # hanger plates with the drive wheels
            s.box((x, 10.8, 5), (x + 1, 15.6, 11), 'steel', on={'side': lambda p: bolts(p, 1.6, r=.9)})
            s.cyl('x', (14.4, 8), .95, x + (.9 if x < 8 else -1.2), x + (2.2 if x < 8 else .1), 'zinc', sides=8)
        s.box((2.2, 6.2, 6.6), (13.8, 12.6, 13.8), case, on={'side': lambda p: (bolts(p, 2, 8, .9), seam(p, 0, p.h * .42, p.w, p.h * .42, .7, .1), weep(p, (5, p.w - 6), 3, (5, 10))), 'up': lambda p: p.lay(DUST, step(p.cloud(8, 'd', octaves=3), .3, .9) * .5, .5)})
        fins = lambda p: (p.lift(-p.every(2.4, 1.0, 'x') * .14), p.lift(p.every(2.4, .6, 'x', .9) * .05))
        s.cyl('x', (8.4, 4.6), 2.5, 2.4, 13.6, case, sides=8, on=lambda p: p.lift(-p.every(2.6, 1.1, 'y') * .14), cap=lambda p: (vent(p, 2, 2, p.w - 2, p.h - 2, 2.2), p.lift(p.disc(p.w / 2, p.h / 2, 1.4) * .08)))
        # the switch box
        lit = {'on': ('glow:green', 12), 'off': ('plastic:maroon', 0)}.get(kind)

        def box(p):
            frame(p, 1, 1, p.w - 1, p.h - 1, .7, .12)
            bolts(p, 2, r=.7)
            stripes(p, 2.6, p.h - 4, p.w - 2.6, p.h - 1.8, 'yellow', 'dark', 5)
        s.box((5.4, 6.6, .8), (10.6, 12.2, 3), 'paint:grey' if lit else 'iron', on={'north': box if lit else lambda p: (p.lay('#151514', p.box(1.5, 1.5, p.w - 1.5, p.h - 1.5, .3) * .9), [scratch(p, 3 + i * 2, 2, 4 + i * 1.6, p.h - 3, c, .7) for i, c in enumerate(('#8a5a3c', '#6b3b32', '#5e6e72'))]) and None})
        if lit:
            s.box((6.2, 10.6, .5), (7.4, 11.4, .8), lit[0], lit=lit[1])
            up = kind == 'on'
            s.box((8.6, 8.6, .2), (9.8, 11.2, .8), 'steel')
            with s.turned(('x', 38 if up else -38, (9.2, 9.9, .5))):
                s.box((8.9, 9.6, -1.7), (9.5, 10.2, .4), 'paint:#80453b')
        else:
            with s.turned(('z', 24, (5.4, 6.6, .6)), ('y', 12, (5.4, 7, .8))):  # its cover, by one screw
                s.box((5.0, 1.8, .3), (9.8, 7.0, .6), 'paint:grey', on={'north': lambda p: bolts(p, 1.6, r=.7)})
            s.tube([(8.6, 7.6, .8), (9.4, 5.6, -.2), (9.2, 3.6, .3)], .26, 'rubber', sides=4)
            s.tube([(7.4, 8, .8), (7.2, 5, -.4), (8, 4.2, -.6)], .22, 'copper', sides=3)
        s.tube([(8, 6.8, 2), (8, 5.4, 2.4), (8, 5.6, 3.4)], .4, 'rubber', sides=4)
        if wall:
            s.box((3, 2, 15.2), (13, 13.0, 16), 'steel', on={'north': lambda p: bolts(p, 2, 9, 1)})
            for x in (4, 11):
                s.box((x, 4.2, 13.8), (x + 1, 12, 15.2), 'steel')
                with s.turned(('x', 40, (x, 3.2, 15.2))):
                    s.box((x + .05, 3.2, 10.6), (x + .95, 4.2, 15.4), 'steel')
        return s
    looks, models = {}, {}
    for wall in ('false', 'true'):
        for kind in ('off', 'on', 'broken'):
            s = motor(kind, wall == 'true')
            for powered, broken in {'off': (('false', 'false'),), 'on': (('true', 'false'),), 'broken': (('false', 'true'), ('true', 'true'))}[kind]:
                key = f'broken={broken},powered={powered},wall={wall}'
                looks[key], models[key] = s, f'rail_motor_{kind}{"_wall" if wall == "true" else ""}'
    k.states('rail_motor', looks, models=models)
