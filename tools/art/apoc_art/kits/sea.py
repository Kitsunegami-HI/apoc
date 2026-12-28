"""The sea: buoy, lifeboat and what a ship has aboard; black ice and thin ice, and what people set down on them or froze into them.

Salt works from the water up: rust, weed and barnacles sit about a waterline and nowhere else. What was indoors is painted, and
knocked bare at its edges. The water of the sea stands at 14 of the cell it ends in, so whatever floats is drawn round that."""
from __future__ import annotations

import json
import math

import numpy as np
from PIL import Image

from .. import materials
from ..few import flat as in_few
from ..few import save
from ..marks import bolt, bolts, frame, label, panel, seam
from ..marks import runs as weep
from ..materials import DUST, GRIME, RUST, tone
from ..solid import Mat, rotation
from ..surface import SS, Paint, Tone, step
from . import FULL, makes
from .barracks import bend
from .barriers import loft, prism
from .medical import Solid
from .power import ring
from .retail import looks
from .signs import brush, letters, worn
from .vehicles import UP, Wreck, coat, rust
from .works import dial, handwheel

WATER = 14.0                                                            # where the sea ends in its topmost cell

BLACK = Tone('#0c1316', '#151f23', '#22302f', '#3a4c4e', '#6c8387', '#a6b8ba', '#d9e2df', of='ice')      # ice with nothing in it: the dark under it
YOUNG = Tone('#4b5a5f', '#66767b', '#7d8c90', '#94a2a4', '#b3bebe', '#dbe3e1', of='ice')                 # ice of a few nights
WEED = Tone('#2a3022', '#3d4530', '#555c40', '#727650', of='moss')
SHELL = Tone('#6f6c5f', '#8f8b7c', '#aca796', '#c4bfad', of='stone')                                     # barnacles
SCAB = Tone('#3b2a22', '#5b4032', '#7a5744', '#977159', of='rust')
CHALK = Tone('#8f8f84', '#aaa99c', '#c2c0b1', '#d3d0c1', of='paint')

GEL, NAVY, RIM, CREAM = '#99634a', '#64716e', '#56625f', '#aca68f'


def _coated(colour: str, key: str) -> Paint:
    """Paint put on thick over older paint, years ago."""
    p = Paint(2, 2, 'shipcoat', key).fill(tone(colour), .5)
    p.lift((p.cloud(26, 'broad', octaves=2) - .5) * .06 + (p.cloud(7, 'lumps', octaves=3) - .5) * .035)
    p.lay(GRIME, p.patches(.12, 16, 'hands', edge=.5) * .22, .6)
    return p


# Painted steel indoors: knocked at its edges down to the brown primer, no more than that.
materials.FAMILIES.setdefault('shipcoat', lambda c: Mat(lambda: _coated(c, c), edge=.055, chip=SCAB, chips=.2, grime=.4, of='enamel'))
materials.FAMILIES.setdefault('ironcoat', lambda c: Mat(lambda: _coated(c, c), edge=.055, chip=SCAB, chips=.12, grime=.45, of='enamel'))      # on narrow castings, which are all edge
materials.FAMILIES.setdefault('castcoat', lambda c: Mat(lambda: _coated(c, c), edge=.055, grime=.45, of='enamel'))


def tide(p, y: np.ndarray, key, much: float = 1.0, line: float = WATER) -> None:
    """What the sea leaves on something that has long floated in it. {@code y}: how high each spot is, in sixteenths. A dull film below
    the line, weed that hangs from it in a fringe, a pale rim of salt above, and barnacles close under it, thick in places."""
    n = p.cloud(9, 'edge', key, octaves=4)
    p.lay('#4e4a3b', step(y + (n - .5) * 1.6, line + .3, line - .5) * .72 * much)
    hang = p.cloud(2.6, 'fringe', key, octaves=3, stretch=5) * 4.5 + p.cloud(18, 'where', key, octaves=2) * 3
    fringe = step(y, line + .1, line - .5) * step(line - y, hang + .3, hang - .5)
    p.lay(WEED, fringe * .8 * much, np.clip(.24 + (p.cloud(1.8, 'blade', key, octaves=2, stretch=4) - .5) * .45, 0, 1))
    p.lay('#b0ab97', step(np.abs(y - line - .9 + (n - .5) * .8), .5, .2) * .45 * much)
    c = p.cloud(1.7, 'shells', key, octaves=2)
    where = step(p.cloud(17, 'cluster', key, octaves=2), .55, .7) * step(np.abs(y - line + 3.4), 2.4, 1.2)
    p.lay(SHELL, where * step(c, .56, .64) * .9 * much, np.clip(.1 + c * .6, 0, 1), up=.6)


def gulls(p, spots, key) -> None:
    """Where gulls sit: white, run down."""
    for x, y, r in spots:
        p.lay(CHALK, step(np.hypot(p.x - x, p.y - y) + (p.cloud(4, 'gull', key, x, octaves=3) - .5) * r * 1.6, r, r * .7) * .85, .8)
    p.lay(CHALK, p.runs('gull', key, xs=[x for x, _, _ in spots], top=[y for _, y, _ in spots], length=(4, 13), width=(1, 2.2)) * .7, .75)


# --- Ice one sees into --------------------------------------------------------------------------------------------------


def _sheet_of_ice(k, path: str, p: Paint, clear: np.ndarray) -> None:
    """A sheet one sees through, {@code clear} (0..1) being how much of the ice there is to see at each spot, in tenths."""
    a = np.round(np.clip(clear, .1, 1).reshape(p.h, SS, p.w, SS).mean((1, 3)) * 10) / 10
    im = in_few([p.image(colours=0)], of='sheet', wrap=(True, True))[0]
    im.putalpha(Image.fromarray((a * 255 + .5).astype('uint8'), 'L'))
    to = k.assets / path
    to.parent.mkdir(parents=True, exist_ok=True)
    save(im, to)
    k.made.append(to)
    k.maps(path, p.maps())


def _wander(r, x: float, y: float, a: float, long: float, bend_: float = .16, pace: float = 6) -> list:
    """A crack as ice has them: long straight runs with a kink here and there."""
    q = [(x, y)]
    while long > 0:
        n = pace * r.uniform(.6, 1.6)
        a += r.normal(0, bend_) + (r.random() < .12) * r.choice((-.6, .6))
        x, y, long = x + math.cos(a) * n, y + math.sin(a) * n, long - n
        q.append((x, y))
    return q


def _black(key: str) -> tuple[Paint, np.ndarray]:
    """Ice that froze slowly over deep water: nothing in it but a few great cracks, each a pale curtain that leans down into it, and
    columns of gas that were on their way up."""
    p = Paint(8, 8, 'clear_ice', key)
    broad = p.cloud(74, 'broad', octaves=2)
    p.fill(BLACK, np.clip(.27 + (broad - .5) * .12, 0, 1))
    clear = .30 + (broad - .5) * .10
    r = p.rng('cracks')
    lines = [_wander(r, r.random() * p.w, r.random() * p.h, r.random() * 6.3, r.uniform(90, 230)) for _ in range(7)]
    lines.append(_wander(r, 3, 27, -.6, 80))                             # and one through the first block, which is what its item shows
    small = [_wander(r, *q[int(r.integers(2, len(q) - 2))], r.random() * 6.3, r.uniform(16, 60), .2, 4) for q in lines for _ in range(3)]
    draw = lambda some, w: p.draw(lambda d, at: [d.line([at(*c) for c in q], fill=255, width=w, joint='curve') for q in some])
    veil = np.zeros_like(p.x)
    for i, q in enumerate(lines):                                       # the plane of the crack, seen aslant
        side = 7 if i % 2 else -7
        one = p.draw(lambda d, at: [d.polygon([at(*a), at(*b), at(b[0] + side * .8, b[1] + side), at(a[0] + side * .8, a[1] + side)], fill=255) for a, b in zip(q, q[1:])])
        veil = np.maximum(veil, one * step(p.cloud(15, 'veil', i, octaves=3), .44, .5))
    p.lay(BLACK, veil * .55, .58)
    clear = np.maximum(clear, veil * .46)
    main, hair = draw(lines, 4), draw(small, 3)
    p.lay(BLACK, main * .95, .86, up=.2), p.lay(BLACK, hair * .8, .7)
    clear = np.maximum.reduce([clear, main * .95, hair * .75])
    at_ = [(r.random() * p.w, r.random() * p.h) for _ in range(15)]     # gas: a stack of flat discs, one over another
    discs = [(x + r.normal(0, 3.4), y + r.normal(0, 3.4), r.uniform(.8, 2.8)) for x, y in at_ for _ in range(int(r.integers(3, 8)))]
    round_ = lambda grow: p.draw(lambda d, to: [d.ellipse([*to(x - a * grow, y - a * grow), *to(x + a * grow, y + a * grow)], fill=255) for x, y, a in discs])
    gas, heart = round_(1), round_(.55)
    p.lay(BLACK, gas * .9, .82), p.lay(BLACK, heart * .8, .66)
    return p, np.maximum(clear, gas * .85)


def _ice_model(tex: str, lo: float = 0, sheet: str = 'up', side: str | None = None) -> dict:
    faces = {f: {'texture': '#up' if f in ('up', 'down') or not side else '#side', **({'cullface': f} if f != 'down' or not lo else {})} for f in FULL}
    return {'loader': 'apoc_fx:kit', 'parent': 'minecraft:block/block', 'render_type': 'minecraft:translucent',
            'textures': {'particle': tex, 'up': tex, **({'side': side} if side else {})}, 'sheets': {'up': [8, 8], **({'side': [8, 8]} if side else {})},
            'elements': [{'from': [0, lo, 0], 'to': [16, 16, 16], 'faces': faces}]}


@makes('clear_ice')
def clear_ice(k):
    """Black ice, as clear as a window: what lies under it is seen through it."""
    B = f'{k.ns}:block/'
    _sheet_of_ice(k, 'textures/block/clear_ice.png', *_black('top'))
    k.json('models/block/clear_ice.json', _ice_model(B + 'clear_ice'))
    k.state('clear_ice', {'': 'clear_ice'}, False)
    k.json('models/item/clear_ice.json', {'parent': B + 'clear_ice'})
    k.show('clear_ice', *[('clear_ice', x, 1, z) for x in range(4) for z in range(4)], *[('shore_ice', x, 1, z) for x in range(-1, 5) for z in (-1, 4)], *[('shore_ice', x, 1, z) for x in (-1, 4) for z in range(4)],
           *[('hull_plating', x, 0, z) for x in range(-1, 5) for z in range(-1, 5)])


def _thin(level: int) -> tuple[Paint, np.ndarray]:
    """A few nights' ice, grey: old leads frozen over again run through it, and flowers of frost. {@code level}: how far each block has
    given way under somebody; the cracks of one level are those of the next, and more."""
    p = Paint(8, 8, 'thin_ice')
    broad = p.cloud(60, 'broad', octaves=3)
    p.fill(YOUNG, np.clip(.44 + (broad - .5) * .12, 0, 1))
    clear = .70 + (broad - .5) * .10
    r = p.rng('leads')
    leads = [_wander(r, r.random() * p.w, r.random() * p.h, r.random() * 6.3, r.uniform(120, 260), .1, 11) for _ in range(6)]
    wide = p.draw(lambda d, at: [d.line([at(*c) for c in q], fill=255, width=11, joint='curve') for q in leads])
    p.lay(YOUNG, wide * .9, .22)
    clear = np.where(wide > .5, .58, clear)
    p.lay(YOUNG, np.clip(p.shift(wide, -.9, -.9) - wide, 0, 1) * .8, .66)
    frost = p.patches(.045, 11, 'frost', edge=.03)
    p.lay(YOUNG, frost * .9, .88, up=.3)
    clear = np.maximum(clear, frost * .9)
    if not level:
        return p, clear
    lines, dark = [], []
    gate = lambda cx, cy, way: 16 + np.random.default_rng([77, cx % 8, cy % 8, way]).uniform(-7, 7)      # where cracks go over from one block to the next
    for cx in range(8):
        for cy in range(8):
            r = np.random.default_rng([2207, cx, cy])
            x0, y0 = cx * 32, cy * 32
            put = lambda q: [(x0 + x, y0 + y) for x, y in q]
            mx, my, a0 = 16 + r.uniform(-3, 3), 16 + r.uniform(-3, 3), r.random() * 6.3
            rays = [_wander(r, mx, my, a0 + i * 6.283 / 7 + r.normal(0, .14), long, .16, 3) for i, long in enumerate(r.uniform(9.5, 12.5, 7))]
            for i, q in enumerate(rays):                                # they run out inside it: the next may be whole
                if i % 7 in {1: (0, 2, 5), 2: (0, 2, 3, 5, 6), 3: range(7)}[level]:
                    n = len(q) - 1
                    lines += [(put([a, b]), 5 if j < n * .4 and i % 2 == 0 else 4 if j < n * .75 else 3) for j, (a, b) in enumerate(zip(q, q[1:]))]
            if level == 3:                                              # broken through: as far as its sides, and rings of plates that only lie there yet
                sides = ((gate(cx, cy, 0), 0), (32, gate(cx + 1, cy, 1)), (gate(cx, cy + 1, 0), 32), (0, gate(cx, cy, 1)))
                for sx, sy in sides:
                    i = min(range(7), key=lambda i: np.hypot(rays[i][-1][0] - sx, rays[i][-1][1] - sy))
                    ex, ey = rays[i][-1]
                    kx, ky = (ex + sx) / 2 + r.normal(0, 1.1), (ey + sy) / 2 + r.normal(0, 1.1)
                    lines += [(put([(ex, ey), (kx, ky), (sx, sy)]), 4)]
                hub = [q[min(2, len(q) - 1)] for q in rays]
                lines += [(put([a, b]), 3) for a, b in zip(hub, hub[1:] + hub[:1]) if r.random() < .8]
                dark.append(put([rays[0][0], rays[1][2], rays[2][2]])), dark.append(put([rays[4][1], rays[4][3], rays[5][3], rays[5][1]]))
    m = np.zeros_like(p.x)
    for w in (3, 4, 5): m = np.maximum(m, p.draw(lambda d, at: [d.line([at(*c) for c in q], fill=255, width=w, joint='curve') for q, v in lines if v == w]))
    if dark:                                                            # water stands on it where a corner has gone down
        wet = p.draw(lambda d, at: [d.polygon([at(*c) for c in q], fill=255) for q in dark])
        p.lay(YOUNG, wet * .95, .06)
        clear = np.where(wet > .5, .5, clear)
    p.lift(-np.clip(p.shift(m, .7, .9) - m, 0, 1) * .12, flat=True)
    p.lay(YOUNG, m, .97).raise_(-m * .7)
    return p, np.maximum(clear, m)


@makes('thin_ice')
def thin_ice(k):
    """Ice that will not hold: a sheet two sixteenths thick on the water, whole and in three stages of cracking."""
    B = f'{k.ns}:block/'
    for n in range(4):
        _sheet_of_ice(k, f'textures/block/thin_ice_{n}.png', *_thin(n))
        k.json(f'models/block/thin_ice_{n}.json', _ice_model(B + f'thin_ice_{n}', 14.4))
        k.show(f'thin_ice {n}', *[(f'thin_ice[cracks={n}]', x, 1, z) for x in range(4) for z in range(4)], *[('hull_plating', x, 0, z) for x in range(4) for z in range(4)])
    k.state('thin_ice', {f'cracks={n}': f'thin_ice_{n}' for n in range(4)}, False)
    k.json('models/item/thin_ice.json', {'parent': B + 'thin_ice_0'})
    k.shape('thin_ice', [(0, 14, 0, 16, 16, 16)])


# --- What stands in it --------------------------------------------------------------------------------------------------


def _flag(make: str, n: int) -> Solid:
    s = Solid(f'route_flag_{make}_{n}', ground=False)
    lean = {'whole': (3, -2), 'torn': (-4, 5), 'bare': (6, 4)}[make]
    with s.turned(('z', lean[0] * (1 - .7 * n), (8, 0, 8)), ('x', lean[1] * (1 - .8 * n), (8, 0, 8))):
        top = {'whole': 28, 'torn': 27, 'bare': 25.6}[make] - n * .7
        s.tube([(8, .2, 8), (8.15, top * .5, 8), (8, top, 8)], .42, 'timber_up:#7d725c', sides=5)      # a cane
        for y in (6.5, 12.6, 18.0): s.cyl('y', (8.1, 8), .56, y, y + .5, 'timber:#695f4c', sides=5, caps=(False, False))
        for y in (top - 1.1, top - 7.2): s.cyl('y', (8.1, 8), .7, y, y + .7, 'cloth:#8a8370', sides=5)

        def cloth(part):
            def on(p):
                p.fill(tone('#a05840'), .52)
                p.lift((p.cloud(9, 'slack', n, octaves=2, stretch=1.8) - .5) * .09)
                p.lay('#b98a70', step(p.cloud(12, 'sun', n, octaves=3), .5, .8) * .55)
                p.lift(-p.box(0, 0, p.w, 1.1, .2) * .07 - p.box(0, p.h - 1.1, p.w, p.h, .2) * .07)
                if make == 'torn':                                      # its free end has whipped itself to threads
                    far = np.random.default_rng([31, n]).uniform(.45, 2.1, 9)      # how far each strip still reaches, in thirds of the flag
                    p.cut((part + p.x / p.w > np.interp(p.y / p.h, np.linspace(0, 1, 9), far)) * 1.0)
            return on
        # Stiff with frost: it stands out in the wind it froze in, in three folds.
        wave = ((8.3, 8), (4.4, 6.9 - n * .5), (.4, 8.7 + n * .4), (-3.2, 7.4 - n * .8))
        drop = (0, .3 + n * .3, .9, 1.6 + n * .5)
        for i in range(3 if make != 'bare' else 0):
            (x0, z0), (x1, z1), y0, y1 = wave[i], wave[i + 1], top - .5, top - 7.0
            s.quad([(x0, y0 - drop[i], z0), (x0, y1 - drop[i] * .8, z0), (x1, y1 - drop[i + 1] * .8, z1), (x1, y0 - drop[i + 1], z1)], 'cloth:#a05840', on=cloth(i), both=True)
        if make == 'bare':                                              # the lashing is left, and a rag in it
            s.quad([(8.4, top - .4, 7.7), (8.4, top - 2.4, 7.7), (6.4, top - 3.4, 7.1), (6.7, top - .9, 7.2)], 'cloth:#a05840', both=True, on=lambda p: p.lift(-.05))
    s.cyl('y', (8, 8), 2.3, 0, .9, 'snow', sides=7, r2=.9, name='foot', shade=False)      # snow it was trodden into
    return s


@makes('route_flag')
def route_flag(k):
    """A little flag on a cane, by which one finds the way back over the ice: whole, in rags, and the bare cane."""
    looks(k, 'route_flag', {f'make={m}': [_flag(m, 0), _flag(m, 1)] for m in ('whole', 'torn', 'bare')})
    k.shape('route_flag', [])
    k.show('route_flag row', *[('shore_ice', x, 0, z) for x in range(6) for z in range(2)], *[(f'route_flag[facing=north,make={m}]', x, 1, 0) for x, m in enumerate(('whole', 'whole', 'torn', 'whole', 'bare', 'whole'))])


NAMES = {'haru': 'はる', 'shoichi': '正一', 'mitsu': 'ミツ', 'kenji': 'けんじ', 'blank': '', 'lit': ''}


def _lantern(says: str) -> Solid:
    """A lantern as they are set afloat for the dead at the end of August: a box of paper on four sticks, a hand and a half high, on a
    raft of two boards."""
    s, n = Solid(f'float_lantern_{says}', ground=False), list(NAMES).index(says)
    lit = says == 'lit'
    paper = ('#b9a98c', '#b59a80', '#aeb09a', '#b8a99a', '#bcb49e', '#d9b683')[n]
    with s.turned(('y', (-9, 7, -5, 11, 4, -4)[n], (8, 0, 8)), ('z', (3, -4, 5, -3, 2, -2)[n], (8, 13, 8))):
        wood = 'timber:#8a7a62'
        s.box((3.4, 11.4, 5.2), (12.6, 12.4, 7.0), wood, loose=True), s.box((3.4, 11.4, 9.0), (12.6, 12.4, 10.8), wood, loose=True)
        s.box((4.3, 12.4, 4.3), (11.7, 13.0, 11.7), 'timber_up:#827259', on={'up': lambda p: (seam(p, p.w * .5, 0, p.w * .5, p.h), p.lay('#4c4334', p.disc(p.w / 2, p.h / 2, 3) * .4))})
        lo, hi, a, b, stick = 13.0, 21.4, 5.0, 11.0, 'timber_up:#7a6a52'
        for x in (a, b):
            for z in (a, b): s.box((x - .3, lo, z - .3), (x + .3, hi + .6, z + .3), stick, skip=('down',))
        for c in (a, b):                                                # what the paper is pasted to, along the top
            s.box((a + .3, hi - .25, c - .2), (b - .3, hi + .25, c + .2), 'timber:#7a6a52', skip=('west', 'east')), s.box((c - .2, hi - .25, a + .3), (c + .2, hi + .25, b - .3), 'timber:#7a6a52', skip=('north', 'south'))

        def sheet(face: int):
            def on(p):
                p.fill(tone(paper), .56 if not lit else .62)
                p.lift((p.cloud(14, 'pulp', face, octaves=3) - .5) * .06), p.lift((p.cloud(2, 'fibre', face, octaves=2, stretch=.4) - .5) * .05)
                if lit:                                                 # the flame is behind the lower half
                    d = np.hypot((p.x - p.w / 2) / p.w, (p.y - p.h * .62) / p.h)
                    p.lay('#f1cf8a', step(d, .52, .1) * .8), p.lay('#fae6b4', step(d, .24, .12) * .8)
                else:
                    p.lay('#8b7a5c', step(p.y, p.h * (.6 + .1 * (p.cloud(12, 'wet', face, octaves=3) - .5)), p.h * .82) * .5)      # it has drawn water
                    p.lay('#7a6849', step(np.abs(p.y - p.h * (.64 + .16 * (p.cloud(15, 'rim', face, octaves=3) - .5))), 1.1, .4) * .45)
                if NAMES[says] and face in (0, 2):
                    big = p.h * (.36 if len(NAMES[says]) == 2 else .27)
                    m = brush(p, letters(p, NAMES[says], p.w / 2, p.h * .1, big, 'm', down=True, gap=1.4), (says, face), .6)
                    far = .8 if face == 0 else .5                       # the sun has had the one side more than the other
                    p.lay('#6b6252', np.maximum.reduce([p.shift(m, 0, k_) * .6 / k_ for k_ in (1, 2, 4, 6)]) * .6 * far)      # the ink has run
                    p.lay('#35322c', m * far)
                if not lit and (n + face) % 4 == 3:                     # one side is torn
                    p.cut(step(p.x * .8 + p.y + (p.cloud(6, 'torn', octaves=3) - .5) * 11, p.h * .5, p.h * .44))
            return on
        for i, ((x0, z0), (x1, z1)) in enumerate((((b, a), (a, a)), ((a, a), (a, b)), ((a, b), (b, b)), ((b, b), (b, a)))):
            s.quad([(x0, hi, z0), (x0, lo, z0), (x1, lo, z1), (x1, hi, z1)], 'glow:#e2b877' if lit else 'washi', on=sheet(i), both=True, detail=3, lit=14 if lit else 0)
        s.cyl('y', (8, 8), 1.0, 13, 14.2, 'plastic:#b5ab90', sides=7, on=lambda p: p.lift(-.02))      # the candle, burnt low in all but one
        if lit: s.cyl('y', (8, 8), .4, 14.2, 16.2, 'glow:#ffe3a0', sides=5, r2=.1, lit=15)
        else: s.box((7.87, 14.2, 7.87), (8.13, 14.7, 8.13), 'flat:#26231e')
    return s


@makes('float_lantern')
def float_lantern(k):
    """Paper lanterns let go on the water with a name on each. {@code frozen}: in black ice up to their middles; otherwise they still
    float."""
    B, variants = f'{k.ns}:block/', {}
    turns = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
    for says in NAMES:
        s, name = _lantern(says), f'float_lantern_{says}'
        k.solid(name, s)
        body = s.models(B + name)[0, 0, 0]
        k.json(f'models/block/{name}_frozen.json', {'parent': 'minecraft:block/block', 'loader': 'neoforge:composite', 'textures': {'particle': B + 'clear_ice'},
                                                    'children': {'lantern': body, 'ice': _ice_model(B + 'clear_ice')}})
        for f, turn in turns.items():
            for frozen in ('true', 'false'):
                variants[f'facing={f},frozen={frozen},says={says}'] = {'model': B + name + ('_frozen' if frozen == 'true' else ''), **({'y': turn} if turn else {})}
        k.show(f'{name}', (f'float_lantern[facing=north,frozen=false,says={says}]', 0, 0, 0))
    k.raw_state('float_lantern', {'variants': variants})
    k.item('float_lantern', _lantern('haru'), 'float_lantern_haru')
    k.shape('float_lantern', {'frozen=true': [(0, 0, 0, 16, 16, 16), (5, 16, 5, 11, 22, 11)], 'frozen=false': []})
    k.show('float_lantern line', *[('clear_ice', x, 0, z) for x in range(5) for z in range(3) if z != 1], *[(f'float_lantern[facing=north,frozen=true,says={n}]', x, 0, 1) for x, n in enumerate(('haru', 'lit', 'mitsu', 'blank', 'shoichi'))],
           *[('hull_plating', x, -2, z) for x in range(5) for z in range(3)])


# --- Aboard ---------------------------------------------------------------------------------------------------------------


def _lid(s: Solid, both: bool = True) -> None:
    """The lid of a hatch, lying, its middle at (8, 1.5, 8): a plate with its corners off, a gasket round it, ribs, dogs, a wheel on
    either side that draws all of them home."""
    c, m = 1.9, f'shipcoat:{NAVY}'
    a, b, cut = c, 16 - c, 2.6
    outline = [(a + cut, a), (b - cut, a), (b, a + cut), (b, b - cut), (b - cut, b), (a + cut, b), (a, b - cut), (a, a + cut)]

    def plate(p):
        q = p.w / 2
        d = np.maximum(np.maximum(np.abs(p.x - q), np.abs(p.y - q)), (np.abs(p.x - q) + np.abs(p.y - q)) * .72)
        p.lift(-step(np.abs(d - q * .84), .8, .3) * .12)
        p.lay(SCAB, step(p.cloud(9, 'worn', octaves=4) * .7 + step(np.hypot(p.x - q, p.y - q), 11, 4) * .32, .72, .78) * .85, np.clip(.35 + (p.cloud(4, 't', octaves=3) - .5) * .8, 0, 1))
        p.lift(step(np.abs(np.hypot(p.x - q, p.y - q) - 8.6), .7, .2) * .05)      # where hands have gone round
    prism(s, 'y', outline, .5, 2.5, m, on={8: plate, 9: plate})
    prism(s, 'y', [(8 + (x - 8) * 1.045, 8 + (z - 8) * 1.045) for x, z in outline], 1.0, 2.0, 'rubber')
    for y0, y1, way in ((2.5, 3.0, 1), (0, .5, -1)):
        if way < 0 and not both: continue
        for z in (3.9, 11.4): s.box((3.2, y0, z), (12.8, y1, z + .7), m, skip=('down',) if way > 0 else ('up',))
        s.cyl('y', (8, 8), 1.4, y0, y1 + (.35 if way > 0 else 0), 'steel', sides=8)
        for i in range(8):                                              # the dogs' arms, from the wheel's gear to the edge
            t = math.pi / 4 * (i + .5)
            x, z = math.cos(t), math.sin(t)
            s.tube([(8 + x * 1.4, (y0 + y1) / 2 + way * .4, 8 + z * 1.4), (8 + x * 5.7, (y0 + y1) / 2 + way * .4, 8 + z * 5.7)], .26, 'steel', sides=4)
        y = 3.9 if way > 0 else -.9
        s.cyl('y', (8, 8), .5, min(y, 3.0 if way > 0 else 0), max(y, 3.0 if way > 0 else 0), 'steel', sides=6, caps=(way < 0, way > 0))
        handwheel(s, 'y', (8, y, 8), 3.5, 'shipcoat:#8a4a3c', .62, 3, 10)


def _coaming(s: Solid, y: float) -> None:
    """The rim the lid sits down on, welded into the deck."""
    def on(p):
        rust(p, step(p.y, 1.8, 0) * .45 + step(p.y, p.h - 1.8, p.h) * .45, 'rim', .4, 7)
    m = f'shipcoat:{RIM}'
    s.box((0, y, 0), (16, y + 3, 1.6), m, on=on), s.box((0, y, 14.4), (16, y + 3, 16), m, on=on)
    s.box((0, y, 1.6), (1.6, y + 3, 14.4), m, on=on, skip=('north', 'south')), s.box((14.4, y, 1.6), (16, y + 3, 14.4), m, on=on, skip=('north', 'south'))
    for i in range(4):                                                  # the lid has no corners: what is left open there is plated over, under it
        with s.turned(('y', 90 * i, (8, 0, 8))): prism(s, 'y', [(1.6, 1.6), (5.1, 1.6), (1.6, 5.1)], y + .05, y + .45, m)


def _hatch(half: str, open_: bool) -> Solid:
    s, y = Solid(f'watertight_hatch_{half}_{"open" if open_ else "shut"}', ground=False), 13 if half == 'top' else 0
    _coaming(s, y)
    if not open_:
        with s.turned(move=(0, y, 0)): _lid(s)
        return s
    # Upright at the back, over the rim. On a deck there is room behind it for the wheel on its outside, in a block of its own there is not.
    # It leans back a little: the game lights a face that lies flat beyond its block by what is next to that, here the deck, and it would be black.
    with s.turned(('x', -94 if half == 'top' else -90, (8, 1.5, 8)), move=(0, y + 9.1 - 1.5, 6.6)): _lid(s, both=half == 'top')
    for x in (4.2, 10.6): s.box((x, y + 2.4, 13.0), (x + 1.2, y + 3.6, 14.8), 'steel')
    return s


@makes('watertight_hatch')
def watertight_hatch(k):
    """A hatch in a deck, screwed down by one wheel. It opens as a trapdoor does."""
    made = {(h, o): f'watertight_hatch_{h}_{"open" if o else "shut"}' for h in ('bottom', 'top') for o in (False, True)}
    solids = {key: _hatch(*key) for key in made}
    for key, name in made.items():
        k._bake(solids[key]), k._png(f'textures/block/{name}.png', solids[key])
        # The game would have the deck round it put the lid in the dark of a corner.
        k.json(f'models/block/{name}.json', {**solids[key].models(f'{k.ns}:block/{name}')[0, 0, 0], 'ambientocclusion': False})
    k.raw_state('watertight_hatch', {'variants': {f'facing={f},half={h},open={str(o).lower()}': k._variant(made[h, o], turn) for f, turn in (('north', 0), ('east', 90), ('south', 180), ('west', 270)) for h, o in made}})
    k.item('watertight_hatch', solids['bottom', False], made['bottom', False])
    for h, o in made: k.show(made[h, o], (f'watertight_hatch[facing=north,half={h},open={str(o).lower()}]', 0, 0, 0))
    k.show('watertight_hatch in a deck', *[('deck_plate', x, 0, z) for x in range(3) for z in range(3) if (x, z) != (1, 1)], ('watertight_hatch[facing=north,half=top,open=false]', 1, 0, 1))


def _radiator(state: str) -> Solid:
    """Seven columns of cast iron on two brackets, a valve at one end with a tag on it that says how it was left."""
    s = Solid(f'radiator_{state}', ground=False)
    m, broken = f'ironcoat:{CREAM}', state == 'broken'
    lo, hi, z0, z1 = 3.0, 13.2, 11.9, 15.0

    def column(i):
        def on(p):
            p.lift(step(np.abs(p.x - p.w / 2), .9, .3) * .05)
            p.lay(DUST, step(p.y, 3, 0) * .5, .4)
            p.lay(SCAB, step(p.y + (p.cloud(4, 'joint', i, octaves=3) - .5) * 5, p.h - 2.6, p.h - .8) * .8, .5)      # it weeps where it is screwed together
            if broken and i in (2, 3, 4): p.lay(SCAB, step(p.runs('ran', i, count=5, top=p.h * (.3 if i == 3 else .55), length=(18, 34), width=(1.4, 3)), .2, .34) * .85, .42)
        return on
    for i in range(7):
        x, first = 1.9 + i * 1.62, len(s.patches)
        with s.turned(*((('z', (0, 0, 0, 3.4, -2.6, 0, 0)[i], (x + .7, lo, 13.5)),) if broken else ()), move=(0, 0, (0, 0, 0, -.24, .2, 0, 0)[i] if broken else 0)):
            for a, b in ((z0, z0 + 1.2), (z1 - 1.2, z1)):               # two tubes one behind the other, a web between them
                prism(s, 'y', [(x, a + .3), (x + .35, a), (x + 1.05, a), (x + 1.4, a + .3), (x + 1.4, b), (x, b)], lo + .7, hi - .7, f'castcoat:{CREAM}', on=column(i) if a == z0 else None, skip=(6, 7))
            s.box((x + .45, lo + .7, z0 + 1.2), (x + .95, hi - .7, z1 - 1.2), m, only=('west', 'east'))
            for y in (lo, hi - 1.5): s.box((x - .06, y, z0 - .15), (x + 1.46, y + 1.5, z1 + .1), m, loose=True,
                                                    on={'up': lambda p: p.lay(DUST, .5, .5), 'north': (lambda p: p.lay(SCAB, step(p.cloud(3, 'ran', octaves=3), .3, .5) * .8, .4)) if broken and i in (3, 4) and y == lo else None})
        for pa in s.patches[first:]: pa.name += f' of {i}'              # by its name a face wears: else all seven would be knocked in the same places
    for y in (lo + .75, hi - .75): s.cyl('x', (y, 13.4), .62, 1.5, 13.4, m, sides=6)
    if broken:                                                          # it froze with water in it
        s.quad([(8.62, 11.6, z0 - .42), (8.3, 5.2, z0 - .42), (7.4, 5.6, z0 - .42), (7.8, 11.2, z0 - .42)], 'flat:#1c1a17')
    for x in (3.2, 11.0): s.box((x, 4.6, 15), (x + .9, 5.4, 16), 'steel'), s.box((x, 11, 15), (x + .9, 11.8, 16), 'steel')
    # In at the foot from the wall, up through the valve.
    y = lo + .75
    s.tube(bend([(14.9, y - 2.2, 16), (14.9, y - 2.2, 13.4), (14.9, y, 13.4), (13.2, y, 13.4)], .8, 2), .55, 'brass_old', sides=6, ends=False)
    s.cyl('x', (y, 13.4), .95, 13.4, 14.2, 'brass_old', sides=6), s.cyl('y', (14.9, 13.4), .85, y - .3, y + 1.6, 'brass_old', sides=6)
    turned_on = state == 'on'
    top = y + (3.3 if turned_on else 2.4)
    s.cyl('y', (14.9, 13.4), .25, y + 1.6, top, 'steel', sides=5)
    with s.turned(*((('z', 24, (14.9, top, 13.4)),) if broken else ())): handwheel(s, 'y', (14.9, top, 13.4), 1.45, 'shipcoat:#8a4a3c', .42, 2, 8)
    if not broken:
        word, back = ('開', '#4f6a52') if turned_on else ('閉', '#8a4336')

        def tag(p):
            p.fill(tone(back), .5)
            p.lay('#c9c4b0', letters(p, word, p.w / 2, p.h * .19, p.h * .64, 'g') * .95)
            p.lay('#26231f', p.disc(p.w / 2, p.h * .1, p.w * .05))
        s.tube([(14.9, top, 12.0), (14.6, top - 1.3, 11.4)], .1, 'iron', sides=3)
        s.cyl('z', (14.4, top - 3.0), 1.75, 11.25, 11.45, f'plastic:{back}', sides=10, cap=tag, detail=3)
    return s


@makes('radiator')
def radiator(k):
    """A ship's radiator, on its wall: on, off, or burst."""
    k.states('radiator', {f'state={x}': _radiator(x) for x in ('on', 'off', 'broken')}, item='state=off', shape=[(1, 3, 11, 16, 14, 16)])


SHIPS = {'yunagi': ('夕凪', '#33424a', 58, 64), 'yukishiro': ('ゆきしろ', '#c3c0b2', 60, 4), 'shiomi': ('汐見', '#33424a', 42, 20)}


class Edged(Solid):
    """Letters cut out, with no paler and paler copies of them for further off: those take in what lies next to them on the sheet."""

    def models(self, *a, **kw):
        out = super().models(*a, **kw)
        for m in out.values(): m['render_type'] = 'minecraft:cutout'
        return out


def _plates(name: str, of: str, word: str, colour: str, high: int, gap: int, wide: int = 4, rows: int = 1, layers=(14.8, 15.25, 15.7)) -> Edged:
    """Letters cut from plate and welded to a ship's side, 64 texels to the height of the whole, painted over each time she was; under
    each foot what has run down from it. {@code layers}: how far out their face lies, what is seen of the plate behind that, her side."""
    s, k = Edged(f'{name}_{of}', ground=False, dirt=0, wear=0), 64 // rows      # the texels of a block
    across, below = k * wide, 48 if rows == 1 else 32
    whole = Paint(wide, rows + below / k, name, of, res=k, wrap=False)      # some room below the letters, for what runs
    hard = (letters(whole, word, whole.w / 2, (64 - high) / 2 - 1.5, high, 'g', gap=gap) > .5) * 1.0
    foot = {x: int(np.nonzero(hard[:, int(x * SS)])[0].max()) / SS for x in np.arange(1.5, across - 1, 1.0) if hard[:, int(x * SS)].any()}
    r, left_, run_ = np.random.default_rng([len(word), high]), min(foot), (max(foot) - min(foot)) / len(word)
    xs = []
    for n in range(len(word)):                                          # two or three from each letter, where the water leaves it: at its lowest places
        mine = {x: y for x, y in foot.items() if left_ + n * run_ <= x < left_ + (n + 1) * run_}
        low = [x for x, y in mine.items() if y > max(mine.values()) - 13]
        for x in r.permutation(low):
            if all(abs(x - o) > 8 for o in xs) and len(xs) < 3 * n + 3 - (n % 2): xs.append(float(x))
    streaks = whole.runs('run', xs=xs, top=[foot[x] - 1 for x in xs], length=(22, 46), width=(1.8, 3.6))
    # Painted in one piece, or each block's edge would show: the face, the thickness of the plate, and what is on the ship's side.
    face, edge, side = (whole.crop(0, 0, whole.w, whole.h, of, n) for n in range(3))
    over = lambda dx, dy: Paint.shift(hard, dx, dy)
    face.fill(tone(colour), .52, of='paint').lift((face.cloud(18, 'broad', octaves=2) - .5) * .07)
    face.lay(SCAB, step(face.cloud(7, 'chip', octaves=4), .74, .77) * .95, np.clip(.4 + (face.cloud(4, 'c', octaves=2) - .5) * .7, 0, 1))
    face.lift(np.clip(hard - over(.8, .9), 0, 1) * .10 - np.clip(hard - over(-.8, -.9), 0, 1) * .08, flat=True).cut(1 - hard)
    edge.fill(tone(colour), .28, of='paint').cut(1 - hard)
    side.fill(tone(colour), .28, of='paint').lay(SCAB, step(streaks, .04, .12), np.clip(.95 - streaks * .75, 0, 1))      # paler as it thins
    side.cut(1 - np.maximum(hard, (streaks > .16 + .14 * side.cloud(3, 'dry', octaves=2, stretch=3)) * 1.0))

    def piece(of_: Paint, i: int, row: int):
        def on(p):
            p.lab, p.alpha = (a[row * k * SS:row * k * SS + p.H, i * p.W:(i + 1) * p.W].copy() for a in (of_.lab, of_.alpha))
        return on
    for row in range(rows):
        y1, last = 16 * (rows - row), row == rows - 1
        for i in range(wide):                                           # seen from the front the word begins at the greater x
            x1 = 16 * (wide - i)
            for layer, z, y in ((face, layers[0], 0), *((edge, z, 0) for z in layers[1:-1]), (side, layers[-1], -below * 16 // k if last else 0)):
                s.quad([(x1, y1, z), (x1, y1 - 16 + y, z), (x1 - 16, y1 - 16 + y, z), (x1 - 16, y1, z)], 'flat:#50504a', on=piece(layer, i, row), both=rows > 1 and layer is face, detail=k / 32, name=f'{z} {i}' + (f' {row}' if row else ''))
    return s


@makes('ship_name')
def ship_name(k):
    """A ship's name on her side, a block high. {@code shiomi} is a home port, smaller, as it goes under the name at the stern."""
    k.big('ship_name', (4, 1, 1), None, states={f'of={of}': _plates('ship_name', of, *how) for of, how in SHIPS.items()}, shape=[])
    one = _plates('ship_name', 'item', '夕', '#33424a', 62, 0, 1)       # four blocks of it are two specks in a slot
    k._bake(one), k._png('textures/block/ship_name_item.png', one), k.item('ship_name', one, None, 'ship_name_item')
    flat = json.loads((k.assets / 'models/item/ship_name.json').read_text(encoding='utf-8'))      # a letter is to be read, not seen from a corner
    flat['display']['gui'] = {'rotation': [0, 180, 0], 'translation': [0, -4, 0], 'scale': [1.4] * 3}
    k.json('models/item/ship_name.json', flat)
    for of, wall in (('yunagi', 'mall_cladding_ivory'), ('yukishiro', 'mall_cladding_red'), ('shiomi', 'mall_cladding_ivory')):
        k.show(f'ship_name {of}', *[(wall, x, y, 1) for x in range(-1, 5) for y in range(-1, 2)], *[(f'ship_name[facing=north,of={of},part={x}]', x, 0, 0) for x in range(4)])


@makes('ship_name_large')
def ship_name_large(k):
    """The icebreaker's name as it is on her bow and her stern: letters two blocks high, to be read from far out on the ice."""
    thick = 14.1, 14.55, 15.0, 15.4, 15.8
    k.big('ship_name_large', (8, 2, 1), _plates('ship_name_large', 'yukishiro', *SHIPS['yukishiro'], 8, 2, thick), shape=[])
    one = _plates('ship_name_large', 'item', 'ゆ', SHIPS['yukishiro'][1], 60, 0, 2, 2, thick)
    k._bake(one), k._png('textures/block/ship_name_large_item.png', one), k.item('ship_name_large', one, None, 'ship_name_large_item')
    k.show('ship_name_large', *[('reinforced_armor_lining', x, y, 1) for x in range(-1, 9) for y in range(-1, 3)], *[(f'ship_name_large[facing=north,part={x + 8 * y}]', x, y, 0) for x in range(8) for y in (0, 1)])


@makes('hand_air_pump')
def hand_air_pump(k):
    """What a diver breathes by: two brass cylinders in an iron frame, a crank over them with a wheel at either end for a man each, a
    gauge that says how deep he is. Its hose goes over the ice and down in front of it."""
    s = Solid('hand_air_pump')
    green, iron = 'shipcoat:#5c6860', 'coat:#4a5250'
    frost = lambda p: p.lay('#cfd6d6', step(p.cloud(7, 'frost', octaves=4), .55, .62) * .85)
    for z in (2.6, 11.2): s.box((2.6, 0, z), (29.4, 1.8, z + 2.2), 'timber:#6f6453', on={'up': frost}, loose=True)
    s.box((4, 1.8, 3), (28, 4.6, 13), iron, on={'up': frost, 'side': lambda p: (bolts(p, 2.4, 9, .8), weep(p, (6, 20, 37), 2, (2, 4), strength=.4))}, skip=('down',))
    for x in (11, 21):                                                  # the cylinders in their jackets
        s.cyl('y', (x, 8), 3.6, 4.6, 5.8, iron, sides=10), s.cyl('y', (x, 8), 3.0, 5.8, 14.2, 'brass_old', sides=10, caps=(False, False), on=lambda p: ([seam(p, 0, y, p.w, y, .8, .12) for y in (4.5, 12.4)], p.lay('#5d6b58', step(p.cloud(8, 'verdigris', octaves=4), .62, .72) * .6)))
        s.cyl('y', (x, 8), 3.6, 14.2, 15.4, iron, sides=10, cap=lambda p: (frost(p), [bolt(p, p.w / 2 + math.cos(t) * p.w * .39, p.h / 2 + math.sin(t) * p.w * .39, .8) for t in np.arange(6) * math.pi / 3]))
        s.cyl('y', (x, 8), .9, 15.4, 17.4, 'steel', sides=6)
    for x in (4.9, 16, 27.1):                                           # frames, and the shaft they carry
        for z in (3.8, 12.2): s.tube([(x, 4.6, z), (x, 21.4, 8 + (z - 8) * .24)], .6, green, sides=4, ends=False)
        s.box((x - 1.1, 20.6, 6.4), (x + 1.1, 23.2, 9.6), green, on={'up': frost})
        s.box((x - .5, 11.4, 5.3), (x + .5, 12.3, 10.7), green, skip=('north', 'south'))
    s.cyl('x', (21.9, 8), .75, 1.4, 9, 'steel', sides=6), s.cyl('x', (21.9, 8), .75, 13, 19, 'steel', sides=6), s.cyl('x', (21.9, 8), .75, 23, 30.6, 'steel', sides=6)
    for x, way in ((11, 1), (21, -1)):                                  # one down while the other is up
        for a in (x - 2.0, x + 1.2): s.box((a, 21.9 - (.8 if way > 0 else 3.6), 7.2), (a + .8, 21.9 + (3.6 if way > 0 else .8), 8.8), 'steel')
        y = 21.9 + way * 2.8
        s.cyl('x', (y, 8), .6, x - 1.2, x + 1.2, 'steel', sides=6), s.tube([(x, y, 8), (x, 17.2, 8)], .5, 'steel', sides=4)
    for x, turn in ((2.2, 20), (29.0, 200)):                            # the wheels, a handle on each
        ring(s, 'x', (x + .4, 21.9, 8), 7.2, .85, 'coat:#7e4a3b', n=14, sides=5)
        for i in range(5):
            t = math.radians(turn + 72 * i)
            s.tube([(x + .4, 21.9 + math.sin(t), 8 + math.cos(t)), (x + .4, 21.9 + math.sin(t) * 7, 8 + math.cos(t) * 7)], .42, 'coat:#7e4a3b', sides=4, ends=False)
        s.cyl('x', (21.9, 8), 1.3, x - .4, x + 1.2, iron, sides=8)
        t = math.radians(turn)
        y, z = 21.9 + math.sin(t) * 7.2, 8 + math.cos(t) * 7.2
        s.cyl('x', (y, z), .55, *((x - 1.9, x + .4) if x < 16 else (x + .4, x + 2.7)), 'timber:#8a7355', sides=6)
    s.tube([(16, 4.6, 4), (16, 12.6, 4)], .4, 'brass_old', sides=5, ends=False)      # the gauge
    s.cyl('z', (16, 14.4), 2.5, 2.9, 4.6, 'brass_old', sides=12, detail=2, caps=(True, True), cap=lambda p: dial(p, p.w / 2, p.h / 2, p.w * .44, -118, 60))
    hose = bend([(24.4, 3.2, 3), (24.4, 3.2, .4), (22.6, .75, -2.6), (17, .75, -4.4), (12, .75, -5.6), (8.4, .75, -6.6), (8, -2.6, -8), (8, -9, -8.2), (8, -17, -8)], 1.8, 2)
    s.cyl('z', (24.4, 3.2), 1.3, 1.4, 3, 'brass_old', sides=6, caps=(True, False))
    s.tube(hose, .75, 'rubber', sides=6, ends=False)
    k.big('hand_air_pump', (2, 2, 1), s, shape=[(3, 0, 2, 29, 5, 14), (7, 5, 4, 25, 25, 12), (1, 14, 0, 4, 30, 16), (28, 14, 0, 31, 30, 16)])
    ice = [('shore_ice', x, 0, z) for x in range(-1, 3) for z in range(-2, 2) if (x, z) != (0, -1)]
    k.show('hand_air_pump by its hole', *ice, *[(f'hand_air_pump[facing=north,part={x + 2 * y}]', x, 1 + y, 0) for x in (0, 1) for y in (0, 1)])


# --- What floats ------------------------------------------------------------------------------------------------------------


def _buoy(state: str) -> Solid:
    s, broken = Solid(f'nav_buoy_{state}', ground=False), state == 'broken'
    C, yellow = 16, 'paint:#a08a4e'

    def drum(y0, y1, key):
        def on(p):
            y = y1 - p.y / p.h * (y1 - y0)
            rust(p, step(np.abs(y - 16.5), 4, 0) * .55, f'{key}', .45, 8)
            if y0 < 12: p.lay('#54392f', step(y, 12.6, 12.2) * .75)      # what was to keep the weed off
            tide(p, y, key)
        return on

    def deck(p):
        c = p.w / 2
        d = np.hypot(p.x - c, p.y - c)
        p.lift(-step(np.abs(d - c * .8), .8, .3) * .1)
        rust(p, step(d, c * .55, c) * .5, 'deck', .5, 9), gulls(p, ((c * .8, c * 1.3, 2.4), (c * 1.35, c * .8, 1.8)), 'deck')
    lean = (('z', 9, (C, WATER, C)), ('x', -5, (C, WATER, C))) if broken else (('z', -3.4, (C, WATER, C)), ('x', 2.2, (C, WATER, C)))
    with s.turned(*lean):
        for r0, r1, y0, y1 in ((10.0, 13.2, 3.4, 8.6), (13.2, 13.2, 8.6, 18.4), (13.2, 11.6, 18.4, 20.4)):
            s.cyl('y', (C, C), r0, y0, y1, yellow, sides=12, r2=r1, caps=(y0 < 4, y1 > 20), on=drum(y0, y1, y0), cap=deck if y1 > 20 else lambda p: p.lay('#4a3a32', .8))
        s.cyl('y', (C, C), 13.75, 15.6, 17.4, 'rubber', sides=12, on=lambda p: p.lift(-p.box(-9, p.h * .45, 999, p.h * .6, .2) * .1))      # what boats bump into
        s.cyl('y', (C, C), 4.2, .6, 3.4, 'rust_old', sides=8, caps=(True, False))
        # The eye its chain is shackled to: in the middle of the cell on its front's right.
        s.box((7.2, 2.4, 7.2), (8.8, 9, 8.8), 'rust_old', skip=('up',))
        for a in (30, 210):
            x, z = C + 12.2 * math.cos(math.radians(a)), C + 12.2 * math.sin(math.radians(a))
            ring(s, 'x', (x, 21.4, z), 1.5, .4, 'browned' if False else 'rust_old', n=8, sides=4)
        # The tower: four legs that lean together, braced; radar plates inside.
        foot, head, y0, y1 = 8.6, 3.2, 20.4, 39.6
        at = lambda i, t: (C + (foot + (head - foot) * t) * (1, 1, -1, -1)[i], y0 + (y1 - y0) * t, C + (foot + (head - foot) * t) * (1, -1, -1, 1)[i])
        knee = .42

        def upper():
            for i in range(4):
                j = (i + 1) % 4
                s.tube([at(i, knee), at(i, 1)], .62, yellow, sides=4, ends=False)
                s.tube([at(i, .74), at(j, .74)], .4, yellow, sides=4, ends=False)
                s.tube([at(i, knee), at(j, .74)], .3, yellow, sides=4, ends=False)
            for a in (45, 135):                                         # what a ship's radar sees
                c, d = 3.2 * math.cos(math.radians(a)), 3.2 * math.sin(math.radians(a))
                s.quad([(C - c, 36.4, C - d), (C - c, 30, C - d), (C + c, 30, C + d), (C + c, 36.4, C + d)], 'zinc', both=True, on=lambda p: (p.lift(-.09), [p.lift(p.box(x - .5, 0, x + .5, p.h, .2) * .05) for x in (p.w * .25, p.w * .75)], rust(p, step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)), 3, 0) * .7, ('plate', a), .5, 5)))
            s.cyl('y', (C, C), .4, 29.2, y1, yellow, sides=6, caps=(True, False))
            s.cyl('y', (C, C), 4.8, y1, y1 + 1.0, yellow, sides=8, cap=deck, name='platform')
            s.cyl('y', (C, C), 2.5, y1 + 1, y1 + 2.8, 'coat:#4b5553', sides=8, on=lambda p: weep(p, (3,), 0, (2, 4)))
            lens = 'glow:#e6a53c' if state == 'on' else 'glass'

            def glass(p):
                if state != 'on':
                    p.fill(tone('#8c6b38'), .42), p.lift(p.every(3, 1, 'y', 1.5) * .08), p.lay(DUST, p.patches(.4, 7, 'salt', edge=.4) * .4, .6)
                    if broken: p.cut(step(p.y + (p.cloud(5, 'smashed', octaves=2) - .5) * 8, p.h * .62, p.h * .56))
                else: p.lift(-p.every(3, .9, 'y', 1.5) * .1)
            if not broken: s.cyl('y', (C, C), 2.0, y1 + 2.8, y1 + 6.2, lens, sides=8, caps=(False, False), on=glass, hollow=True, lit=15 if state == 'on' else 0)      # hollow: the hat over it has an underside
            for i in range(8 if broken else 0):                         # smashed: seen from within as well
                (a, b), (c, d) = ((C + 2 * math.cos(math.pi / 4 * (j + .5)), C + 2 * math.sin(math.pi / 4 * (j + .5))) for j in (i, i + 1))
                s.quad([(a, y1 + 6.2, b), (a, y1 + 2.8, b), (c, y1 + 2.8, d), (c, y1 + 6.2, d)], 'glass', on=glass, both=True)
            if broken: s.cyl('y', (C, C), 2.3, y1 + 2.8, y1 + 2.9, 'flat:#26231f', sides=8), s.tube([(C, y1 + 2.8, C), (C + .3, y1 + 4.6, C)], .3, 'brass_old', sides=4)
            for a in range(4):                                          # the cage round it
                t = math.radians(45 + 90 * a)
                s.tube([(C + 2.5 * math.cos(t), y1 + 2.7, C + 2.5 * math.sin(t)), (C + 2.5 * math.cos(t), y1 + 6.4, C + 2.5 * math.sin(t))], .24, 'coat:#4b5553', sides=3, ends=False)
            s.cyl('y', (C, C), 2.8, y1 + 6.2, y1 + 7.2, 'coat:#4b5553', sides=8, r2=2.0, cap=lambda p: gulls(p, ((p.w * .4, p.h * .5, 1.6), (p.w * .7, p.h * .6, 1)), 'hat'))
            s.cyl('y', (C, C), .25, y1 + 7.2, y1 + 8.8, 'steel', sides=4)
            with s.turned(*((('z', -34, (C - 4, 37, C)),) if broken else ())):      # and what fed it
                s.quad([(C - 4.2, 38.4, C + 2.8), (C - 7.6, 33.8, C + 2.8), (C - 7.6, 33.8, C - 2.8), (C - 4.2, 38.4, C - 2.8)], 'glass', both=True,
                       on=lambda p: (p.fill(tone('#2f3d47'), .5), [p.lift(-p.every(3.6, .7, a) * .12) for a in 'xy'], frame(p, .5, .5, p.w - .5, p.h - .5, 1, -.12), gulls(p, ((p.w * .3, p.h * .2, 1.5),), 'cell')))
        for i in range(4):
            j = (i + 1) % 4
            s.tube([at(i, 0), at(i, knee)], .62, yellow, sides=4, ends=False)
            s.tube([at(i, knee), at(j, knee)], .4, yellow, sides=4, ends=False)
            if not (broken and i == 1): s.tube([at(i, 0), at(j, knee)], .3, yellow, sides=4, ends=False)
        if broken:                                                      # something ran into it: it is bent over at its first ring
            mid = np.array((C, at(0, knee)[1], C))
            with s.turned(('z', 15, mid), ('x', 7, mid)): upper()
            went = lambda q: rotation('x', 7) @ rotation('z', 15) @ (np.array(q) - mid) + mid      # where a point of the upper half is now
            for i in range(4):
                a, b, c = np.array(at(i, knee - .11)), (np.array(at(i, knee)) + went(at(i, knee))) / 2, went(at(i, knee + .11))
                out = (b - mid) * (1, 0, 1) / np.linalg.norm((b - mid) * (1, 0, 1))
                if i != 1: s.tube([a, b + out * .9, c], .74, 'rust_old', sides=4, ends=False)      # three legs buckled
                else:                                                   # and one tore: both its ends stand off, thin and brown
                    s.tube([a, np.array(at(i, knee)) + out * .5 + (0, .3, 0)], .74, 'rust_old', sides=4)
                    s.tube([np.array(at(i, knee)) + out * .5 + (0, .2, 0), np.array(at(i, knee)) + out * 1.9 + (0, 1.3, 0)], .4, 'rust_old', sides=4)
                    s.tube([c, went(at(i, knee)) - out * .3], .74, 'rust_old', sides=4), s.tube([went(at(i, knee)) - out * .3, went(at(i, knee)) - out * .2 - (0, 1.6, 0)], .4, 'rust_old', sides=4)
        else: upper()
    return s


@makes('nav_buoy')
def nav_buoy(k):
    """A buoy that marked a channel: a yellow drum and a tower with an amber lamp. It rides in the water up to 14 of its lowest cell."""
    body = [(3, 3, 3, 29, 21, 29), (8, 21, 8, 24, 32, 24), (11, 32, 11, 21, 47, 21)]
    k.big('nav_buoy', (2, 3, 2), None, states={f'state={x}': _buoy(x) for x in ('on', 'off', 'broken')}, shape=body)


# --- The lifeboat ---------------------------------------------------------------------------------------------------------

# Along the boat: z, half the beam at the rail and the rail's height, half the beam at the chine and its height, the keel's height.
HULL = [(.8, .5, 20.6, .4, 13.5, 8.0), (7, 6.4, 19.4, 3.6, 9.4, 3.2), (17, 11.8, 18.2, 8.0, 6.2, .9), (31, 14.0, 17.3, 10.8, 5.2, .1), (56, 14.0, 17.3, 10.8, 5.2, .1),
        (66, 12.2, 17.7, 9.4, 6.0, .8), (74, 8.4, 18.4, 5.6, 8.0, 2.8), (79.2, 2.6, 19.2, 1.8, 12.0, 8.4)]
# Its cover: z, half its width at the foot (which stands on the rail), at the shoulder and that one's height, at the roof and its height.
COVER = [(4.6, 3.0, 2.2, 21.6, .8, 22.2), (11, 7.4, 6.0, 24.0, 3.2, 25.4), (21, 11.4, 9.8, 25.8, 6.0, 28.4), (38, 12.8, 11.4, 26.2, 7.4, 29.2), (56, 12.8, 11.4, 26.2, 7.4, 29.2), (69, 9.4, 7.8, 25.0, 4.6, 27.2), (76.4, 4.0, 3.0, 22.4, 1.4, 23.2)]
DOOR = [(41, 19.0), (41, 25.6), (54, 25.6), (54, 19.0)]


def _along(st, z: float, i: int) -> float:
    return float(np.interp(z, [q[0] for q in st], [q[i] for q in st]))


def _lifeboat(open_: bool) -> Wreck:
    s, C = Wreck('lifeboat', (32, 34, 80), cuts=((16,), (16, 32, 48, 64)), ground=False, dirt=.5), 16

    def shell(p, key):
        coat(p, GEL, key, .9)
        p.lay('#8f7f6c', p.runs('dirt', key, count=9, length=(10, 34), width=(2, 6), soft=1) * .3)

    def side(p):
        X, Y, near_ = p.X, p.Y, p.view == 'right'
        shell(p, 'hull')
        y = p.tall + 4 - p.y / 2
        z = p.x / 2 - 4
        rail = np.interp(z, [q[0] for q in HULL], [q[2] for q in HULL])
        p.lay('#bd9078', step(y, 21, 27) * step(p.cloud(16, 'sun', octaves=3), .3, .7) * .6)      # the sun has been at the cover
        p.lift(-step(np.abs(y - rail + 8), .5, .2) * .1)                # the moulding's seam
        for a in np.arange(9, 74, 9.3):                                 # strips that throw a searchlight back
            m = p.box(X(a), 0, X(a + 4.2), p.h, .2) * step(np.abs(y - rail + 3.4), 1.0, .8)
            p.lay(CHALK, m * step(p.cloud(5, 'peel', octaves=3), .16, .22), .82)
        line = [(a, _along(HULL, a, 2) - 6.4 - (1.5 if i % 2 else 0)) for i, a in enumerate(np.arange(6, 77, 4.6))]
        p.lift(-step(p.far([(a, b - .8) for a, b in line]) * 2, 1.4, .5) * .08)
        p.lay('#b5ab8c', step(p.far(line) * 2, 1.25, .7))               # the line round her that one holds on to
        for a, b in line[::2]: p.lay('#4c4a44', p.disc(X(a), Y(b), 1.7, .3)), bolt(p, X(a), Y(b), .9)
        for a, r in ((24, 2.1), (31.5, 2.1), (62.5, 2.1)):              # ports
            b = 22.6
            d = np.hypot(p.x - X(a), p.y - Y(b)) / 2
            p.lay('#4a4f4c', step(d, r + .75, r + .6)), p.lay('#1f2a2e', step(d, r, r - .15)), p.lay('#5f7577', step(d, r, r - .15) * step(np.abs((p.x - X(a)) + (p.y - Y(b)) * .8 + 1.6), 1.3, .9) * .7)
        door = p.near(DOOR, 1.1, True)
        p.lay('#5a4a40', step(door, .3, .6) * .85)
        for b in (20.8, 23.8): p.lay('#6d716c', p.box(*p.R(39.6, b - .5, 43.6, b + .5), .2)), bolt(p, X(40.4), Y(b), .8)
        p.lay('#3b3f3d', p.box(*p.R(51, 21.6, 52.8, 22.6), .2))
        tide(p, y, 'hull', .75, 12.6)
        p.lay('#8d8474', p.patches(.05, 6, 'scrape', edge=.06) * step(y, 16, 12) * .8)
        if near_ and open_: p.hole(DOOR, .6)

    def top(p):
        X, Y = p.X, p.Y
        shell(p, 'top')
        z = p.y / 2 - 4
        p.lay('#bd9078', step(p.cloud(16, 'sun', octaves=3), .25, .6) * .65)
        p.lift(-step(np.abs(p.x - X(16)), .9, .4) * .1)
        for a in (24, 46): p.lay('#6f6a60', p.box(X(11.4), Y(a), X(20.6), Y(a + 8), .3) * step(p.cloud(3, 'grit', octaves=2), .2, .3) * .8)      # where one may tread
        for a in (14, 40, 66): p.lay(CHALK, (p.box(X(10.2), Y(a), X(11.2), Y(a + 5), .2) + p.box(X(20.8), Y(a), X(21.8), Y(a + 5), .2)) * step(p.cloud(5, 'peel', octaves=3), .16, .22), .82)
        gulls(p, ((X(14), Y(33), 3), (X(19), Y(36), 2.2), (X(12.5), Y(68), 2.4), (X(18), Y(52), 2.2)), 'roof')
    s.skin('left', side), s.skin('right', side), s.skin('top', top)

    def tri(q, look, out, **kw):
        """Four corners as one piece if they lie in a plane, as two if not."""
        q = [np.array(v, float) for v in q]
        n = np.cross(q[1] - q[0], q[3] - q[0])
        if abs((q[2] - q[0]) @ n) / np.linalg.norm(n) < .015: return s.face(q, look, out, 'enamel:#99634a', **kw)
        s.face(q[:3], look, out, 'enamel:#99634a', **kw), s.face([q[0], q[2], q[3]], look, out, 'enamel:#99634a', **kw)
    rubber = lambda p: (p.fill(tone('#34373a'), .5), p.lift((p.cloud(6, 'r', octaves=3) - .5) * .08))
    for way, view in ((-1, 'left'), (1, 'right')):
        P = lambda b, y, z: (C + way * b, y, z)
        for (z0, a0, h0, b0, c0, k0), (z1, a1, h1, b1, c1, k1) in zip(HULL, HULL[1:]):
            tri([P(a0, h0, z0), P(b0, c0, z0), P(b1, c1, z1), P(a1, h1, z1)], view, (way, 0, 0))
            tri([P(b0, c0, z0), (C, k0, z0), (C, k1, z1), P(b1, c1, z1)], view, (way * .6, -1, 0), lift=-.06)
            # A fender runs round at the rail.
            r, t = 1.0, .9
            out0, out1 = [P(a0 + r, h0 + d, z0) for d in (t, -t)], [P(a1 + r, h1 + d, z1) for d in (t, -t)]
            tri([out0[0], out0[1], out1[1], out1[0]], rubber, (way, 0, 0), cut=False)
            tri([P(a0 + r, h0 + t, z0), P(a1 + r, h1 + t, z1), P(max(a1 - 3, 0), h1 + t, z1), P(max(a0 - 3, 0), h0 + t, z0)], rubber, UP, cut=False)
            tri([P(a0 + r, h0 - t, z0), P(a1 + r, h1 - t, z1), P(max(a1 - .3, 0), h1 - t, z1), P(max(a0 - .3, 0), h0 - t, z0)], rubber, (0, -1, 0), cut=False)
        for (z0, f0, u0, y0, r0, t0), (z1, f1, u1, y1, r1, t1) in zip(COVER, COVER[1:]):
            g0, g1 = _along(HULL, z0, 2) + .5, _along(HULL, z1, 2) + .5
            tri([P(f0, g0, z0), P(u0, y0, z0), P(u1, y1, z1), P(f1, g1, z1)], view, (way, .1, 0))
            tri([P(u0, y0, z0), P(r0, t0, z0), P(r1, t1, z1), P(u1, y1, z1)], 'top', (way * .6, 1, 0), lift=-.02)
    for (z0, _, _, _, r0, t0), (z1, _, _, _, r1, t1) in zip(COVER, COVER[1:]):
        tri([(C - r0, t0, z0), (C - r1, t1, z1), (C + r1, t1, z1), (C + r0, t0, z0)], 'top', UP)
    ends = lambda p: (p.fill(tone(GEL), .46), p.lift((p.cloud(8, 'e', octaves=3) - .5) * .06))
    for (z, f, u, y, r, t), out in ((COVER[0], -1), (COVER[-1], 1)):
        g = _along(HULL, z, 2)
        s.face([(C - f, g - .3, z), (C - f, g + .5, z), (C - u, y, z), (C - r, t, z), (C + r, t, z), (C + u, y, z), (C + f, g + .5, z), (C + f, g - .3, z)], ends, (0, 0, out), 'enamel:#99634a', cut=False)
    for (z0, a0, h0, *_), (z1, a1, h1, *_) in (HULL[:2], HULL[-2:]):    # bits of deck before and behind the cover
        s.face([(C - a0, h0 + .78, z0), (C - a1, h1 + .78, z1), (C + a1, h1 + .78, z1), (C + a0, h0 + .78, z0)], ends, UP, 'enamel:#99634a', cut=False)
    for q, out in ((HULL[0], -1), (HULL[-1], 1)):
        z, a, h, b, c, k_ = q
        s.face([(C - a - 1, h + .9, z), (C - a - 1, h - .9, z), (C + a + 1, h - .9, z), (C + a + 1, h + .9, z)], rubber, (0, 0, out), 'rubber', cut=False)
        s.face([(C - a, h - .9, z), (C - b, c, z), (C, k_, z), (C + b, c, z), (C + a, h - .9, z)], ends, (0, 0, out), 'enamel:#99634a', cut=False)

    # The steersman's box: windows all round.
    x0, x1, z0, z1, y0, y1 = 10.4, 21.6, 57.5, 67.5, 26.6, 33.4

    def pane(p):
        coat(p, GEL, 'box', .9), p.lay('#bd9078', step(p.y, 5, 0) * .5)
        p.lay('#4a4f4c', p.box(2, 3, p.w - 2, p.h - 5, .3)), p.lay('#1f2a2e', p.box(3, 4, p.w - 3, p.h - 6, .2))
        d = p.x + p.y * .8
        p.lay('#5f7577', p.box(3, 4, p.w - 3, p.h - 6, .2) * (step(np.abs(d - p.w * .5), 2.2, 1.8) + step(np.abs(d - p.w * .5 - 4.5), .9, .5)) * .6)
        p.lay(CHALK, step(p.cloud(4, 'salt', octaves=3), .66, .8) * p.box(3, 4, p.w - 3, p.h - 6, .2) * .4, .6)
    s.box((x0, y0, z0), (x1, y1, z1), 'enamel:#99634a', on={'side': pane, 'up': lambda p: (coat(p, GEL, 'lid', .9), gulls(p, ((p.w * .4, p.h * .4, 3),), 'lid'))}, skip=('down',), loose=True)
    s.box((x0 - .5, y1, z0 - .5), (x1 + .5, y1 + .8, z1 + .5), 'enamel:#99634a', on={'up': lambda p: (coat(p, '#a57a64', 'lid', .9), gulls(p, ((p.w * .35, p.h * .5, 3.4), (p.w * .7, p.h * .3, 2)), 'lid'))})
    s.cyl('y', (16, 62), .3, y1 + .8, y1 + 3.6, 'steel', sides=4)
    # Hooks she was lowered by, fore and aft.
    for z in (13.5, 71.6):
        t = _along(COVER, z, 5)
        s.box((14.6, t - 1.2, z - 1.8), (17.4, t + .7, z + 1.8), 'coat:#5d6562', skip=('down',))
        s.tube([(16, t + .6, z - .8), (16, t + 2.6, z - 1), (16, t + 3.4, z + .2), (16, t + 2.6, z + 1.3)], .5, 'steel', sides=5)
    # Screw and rudder, the one in a ring.
    s.box((15.6, 2.4, 71), (16.4, 7.4, 77.4), 'coat:#5d6562', on=lambda p: p.lay(SHELL, step(p.cloud(2.2, 'sh', octaves=2), .66, .74) * .8, .5))
    ring(s, 'z', (16, 5.0, 76.4), 3.2, .7, 'coat:#5d6562', n=10, sides=4)
    s.box((15.6, 2.0, 77.6), (16.4, 8.6, 79.6), 'coat:#5d6562')

    if open_:
        way, zf, zb = 1, DOOR[0][0], DOOR[2][0]
        x_at = lambda y, z: C + np.interp(y, [_along(HULL, z, 2) + .5, _along(COVER, z, 3)], [_along(COVER, z, 1), _along(COVER, z, 2)])
        # Inside: a floor, higher than the sea stands in the cells she lies in; a bench, straps, jackets, and what was packed for thirty days.
        dim = lambda c, by=0.0: (lambda p: (p.fill(tone(c), .42), p.lift((p.cloud(9, 'in', c, octaves=3) - .5) * .06 - by)))
        a, b, fl, ce = 5.6, 27.0, 14.8, 26.0
        s.face([(a, fl, zf - 8), (b, fl, zf - 8), (b, fl, zb + 6), (a, fl, zb + 6)], dim('#5b5a50'), UP, 'plastic:grey', cut=False)
        s.face([(a, fl, zf - 8), (a, ce, zf - 8), (a, ce, zb + 6), (a, fl, zb + 6)], lambda p: (dim('#7f7768', .06)(p), [p.lift(-p.box(x, 0, x + 1.2, p.h, .2) * .08) for x in np.arange(5, p.w, 11)]), (1, 0, 0), 'plastic:grey', cut=False)
        for z, o in ((zf - 8, 1), (zb + 6, -1)): s.face([(a, fl, z), (a, ce, z), (b, ce, z), (b, fl, z)], dim('#6f695c', .08), (0, 0, o), 'plastic:grey', cut=False)
        s.face([(a, ce, zf - 8), (b, ce, zf - 8), (b, ce, zb + 6), (a, ce, zb + 6)], dim('#7f7768', .12), (0, -1, 0), 'plastic:grey', cut=False)
        s.face([(b, fl, zf - 8), (b, 19.0, zf - 8), (b, 19.0, zb + 6), (b, fl, zb + 6)], dim('#7d7566', .05), (-1, 0, 0), 'plastic:grey', cut=False)
        for z, o in ((zf, -1), (zb, 1)):                                # the lining beside the opening
            z2 = zf - 8 if o < 0 else zb + 6
            s.face([(b, 19.0, z), (b, ce, z), (b, ce, z2), (b, 19.0, z2)], dim('#7d7566', .05), (-1, 0, 0), 'plastic:grey', cut=False)
        s.box((a, fl, zf - 7.6), (a + 5.4, fl + 5, zb + 5.6), 'plastic:#8f8a78', on={'up': lambda p: ([p.lay('#7a4a38', p.box(1, y, p.w - 1, y + 7, .3) * .85) for y in np.arange(1.5, p.h - 6, 9)], p.lift((p.cloud(9, 'u', octaves=2) - .5) * .05))}, skip=('down', 'west'), hollow=True)
        for z in (zf - 3, zf + 4.6, zf + 12.6): s.box((a + .1, fl + 5, z), (a + .5, ce - 1.5, z + .9), 'cloth:#4b4f48', skip=('west',))
        for z in (zf + .6, zf + 6.8):                                   # jackets, hung where they were to be found
            s.box((a + .2, fl + 5.3, z), (a + 1.5, ce - 1.2, z + 3.6), 'cloth:#a07a42', skip=('west',), hollow=True,
                  on={'east': lambda p: (seam(p, p.w / 2, 0, p.w / 2, p.h, 1, .16), p.lay('#4b4f48', p.box(0, p.h * .55, p.w, p.h * .66, .2) * .9), p.lay(CHALK, p.box(1, p.h * .16, 2.8, p.h * .4, .2) * .8), p.lay(CHALK, p.box(p.w - 2.8, p.h * .16, p.w - 1, p.h * .4, .2) * .8))})
        s.box((14, fl, zf + 1), (18.6, fl + 7.4, zf + 5.4), 'plastic:#5f7681', on={'up': lambda p: p.lay('#2f3335', p.disc(p.w * .7, p.h * .5, 1.6)), 'side': lambda p: frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .8, .1)}, hollow=True)      # water
        s.box((15, fl, zf + 7), (21.4, fl + 6.2, zf + 11.8), 'plastic:#a89a6c', on={'side': lambda p: (seam(p, 0, 2.4, p.w, 2.4), label(p, 3, 3.6, 9, 6.8, 'cream', 'dark', 2)), 'up': lambda p: frame(p, 1.2, 1.2, p.w - 1.2, p.h - 1.2)}, hollow=True)
        # The rim of the opening, and the door swung forward against her side.
        outer = [(x_at(y, z), y, z) for z, y in DOOR]
        s.rim(outer, [(b, y, z) for z, y in DOOR], on='#7a5443')
        leaf = [(x_at(19.0, zf) + 1.5, 19.2, zf - 12.6), (x_at(25.6, zf) + 1.7, 25.4, zf - 12.6), (x_at(25.6, zf) + 1.2, 25.4, zf - .3), (x_at(19.0, zf) + 1.0, 19.2, zf - .3)]
        face_ = lambda inner: (lambda p: (p.fill(tone(GEL if inner else '#a98f7c'), .5), p.lift((p.cloud(9, 'd', octaves=3) - .5) * .06), frame(p, 1.6, 1.6, p.w - 1.6, p.h - 1.6, 1, .13), p.lay('#3b3f3d', p.box(p.w * .1, p.h * .44, p.w * .24, p.h * .56, .2))))
        q = [np.array(v, float) for v in leaf]
        n = np.cross(q[1] - q[0], q[3] - q[0]); n = n / np.linalg.norm(n); n = n if n[0] > 0 else -n
        q[2] = q[2] - n * ((q[2] - q[0]) @ n)
        back = [v - n * .8 for v in q]
        s.face(q, face_(False), n, 'enamel:#99634a', cut=False), s.face(back, face_(True), -n, 'enamel:#99634a', cut=False)
        for i in range(4):
            j = (i + 1) % 4
            e = (q[i] + q[j]) / 2 - sum(q) / 4
            s.face([q[i], q[j], back[j], back[i]], '#6b4a3c' and (lambda p: p.fill(tone('#7a5443'), .5)), e, 'enamel:#99634a', cut=False)
    return s


@makes('lifeboat')
def lifeboat(k):
    """An enclosed lifeboat, twenty seats, faded: {@code variant} 0 shut, 1 with its door on the right open. On the water it draws 14."""
    shape = [(3, 3, 6, 29, 19, 76), (12, 8, 0, 20, 20, 80), (5, 19, 11, 27, 29, 72), (10, 29, 57, 22, 34, 68)]
    k.big('lifeboat', (2, 2, 5), None, states={f'variant={v}': _lifeboat(bool(v)) for v in (0, 1)}, shape=shape)


# --- What her reactor burns -----------------------------------------------------------------------------------------------

SOOT = Tone('#15191b', '#20262a', '#2f373b', '#465157', of='iron')      # steel that has stood in hot water for years
CHERENKOV = Tone('#102b4d', '#1c4f8c', '#2f82c8', '#62b4f0', '#a3daf8', '#e0f6ff', of='lamp')      # the only blue there is at sea, and stronger than ours are: seven blocks of water take half of it
materials.PLAIN.setdefault('basket', lambda: Mat(_basket, edge=.05, grime=0, ao=.3, of='iron'))
materials.PLAIN.setdefault('cherenkov', lambda: Mat(lambda: Paint(1, 1, 'cherenkov').fill(CHERENKOV, .5), edge=0, grime=0, ao=0, lit=True, of='lamp'))


def _basket() -> Paint:
    p = Paint(2, 2, 'basket').fill(SOOT, .42)
    p.lift((p.cloud(12, 'broad', octaves=2) - .5) * .05)
    return p


CELL = 3.5                                                              # an assembly is so wide: four of them to a block between its frame's bars


def _lattice(n: int) -> Solid:
    """A block of fuel: sixteen assemblies in a black basket, the light of the water between their rods. {@code n}: in which of them
    rods have bent, or there are none left."""
    s = Solid(f'fuel_lattice_{n}', ground=False, dirt=0, wear=.6)
    r = np.random.default_rng([4, 90, n])
    dull = {0: (), 1: ((1, 2),), 2: ((3, 0), (0, 3))}[n]                # burnt out

    def rods(face: int):
        def on(p):
            y = np.abs(p.y - p.h / 2) / (p.h / 2)                       # brightest halfway between a grid and the frame
            p.fill(CHERENKOV, .6 - .2 * step(y, .72, .95) - .16 * step(y, .34, .16))
            for i in range(4):
                x0, gone = i * 7, (face, i) in dull
                if gone: p.lay(CHERENKOV, p.box(x0, 0, x0 + 7, p.h), .2)
                bend_ = r.normal(0, 1.1) if n and r.random() < .3 else 0
                x = x0 + 3.5 + bend_ * np.sin(p.y / p.h * np.pi)
                p.lay(CHERENKOV, step(np.abs(p.x - x), 1.7, 1.2) * (0 if gone else .9), .8)      # it is the rods that shine; they stand dark in it
                p.lay(SOOT, step(np.abs(p.x - x), .62, .4) * .95, .3)
        return on

    def heads(face: int):
        def on(p):
            p.fill(CHERENKOV, .7)
            for i in range(4):
                for j in range(4):
                    cx, cy = i * 7 + 3.5, j * 7 + 3.5
                    if (i, j) in dull:
                        p.lay(CHERENKOV, p.box(i * 7, j * 7, i * 7 + 7, j * 7 + 7), .18)
                        continue
                    p.lay(CHERENKOV, step(np.maximum(np.abs(p.x - cx), np.abs(p.y - cy)), 2.6, 1.9), .86)
                    way = 1 if (i + j) % 2 else -1                      # the bail it is lifted by, corner to corner: blue with the light round it, or from far off it would take half of that
                    p.lay(CHERENKOV, step(np.abs((p.x - cx) + way * (p.y - cy)), .95, .65) * p.box(i * 7, j * 7, i * 7 + 7, j * 7 + 7) * .97, .26)
        return on
    lit = lambda p: p.lay(CHERENKOV, .8, .3)                            # what stands beside the light has some of it
    sides = ('north', 'east', 'south', 'west')
    s.box((1, 1, 1), (15, 15, 15), 'cherenkov', on={**{f: rods(i) for i, f in enumerate(sides)}, 'up': heads(4), 'down': heads(5)}, lit=15)
    into = lambda axis, v: ({'x': 'east', 'y': 'up', 'z': 'south'} if v == 0 else {'x': 'west', 'y': 'down', 'z': 'north'})[axis]
    for a in (0, 15):
        for b in (0, 15):
            s.box((a, 0, b), (a + 1, 16, b + 1), 'basket', on={into('x', a): lit, into('z', b): lit}, hollow=True)
            s.box((1, a, b), (15, a + 1, b + 1), 'basket', on={into('y', a): lit, into('z', b): lit}, skip=('west', 'east'), hollow=True)
            s.box((a, b, 1), (a + 1, b + 1, 15), 'basket', on={into('x', a): lit, into('y', b): lit}, skip=('north', 'south'), hollow=True)
    # Between them the walls of the basket, and halfway up a grid that holds the rods.
    for f in range(4):
        with s.turned(('y', 90 * f, (8, 8, 8))):
            for i in (1, 2, 3): s.box((1 + i * CELL - .5, 1, .4), (1 + i * CELL + .5, 15, 1), 'basket', on={'west': lit, 'east': lit}, skip=('south', 'up', 'down'), hollow=True)
            s.box((1, 7.25, .2), (15, 8.75, 1), 'basket', on={'up': lit, 'down': lit}, skip=('south', 'west', 'east'), hollow=True)
    for top in (False, True):
        for i in (1, 2, 3):
            c = 1 + i * CELL
            for y0, y1, lo, hi, end in ((.4, 1, (c - .5, 1), (c, 15), ('north', 'south')), (.2, 1, (1, c - .5), (15, c), ('west', 'east'))):      # thin: from over it one looks along the rods, into the light
                a, b = (y0, y1) if not top else (16 - y1, 16 - y0)
                s.box((lo[0], a, lo[1]), (hi[0], b, hi[1]), 'basket', skip=('down' if top else 'up', *end), hollow=True)
    return s


def _pockets(model: dict) -> dict:
    """No face of it is drawn that lies in a side something stands against: not only those at the very side, but all that is behind it."""
    def side(c, n):
        """The side a face about {@code c} that looks along {@code n} belongs to: the one it looks out of, if that is near, or whose pocket it is a wall of."""
        axis = int(np.argmax(np.abs(n)))
        near_ = {(i, top): abs(c[i] - 16 * top) for i in range(3) for top in (0, 1)}
        own = axis, int(n[axis] > 0)
        if near_[own] > 1: own = min((d, key) for key, d in near_.items() if key[0] != axis)[1]
        return {(0, 0): 'west', (0, 1): 'east', (1, 0): 'down', (1, 1): 'up', (2, 0): 'north', (2, 1): 'south'}[own]
    for el in model['elements']:
        for f, face in el['faces'].items():
            axis, top = {'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1), 'north': (2, 0), 'south': (2, 1)}[f]
            c = [(a + b) / 2 for a, b in zip(el['from'], el['to'])]
            c[axis] = el['to' if top else 'from'][axis]
            face['cullface'] = side(c, [(2 * top - 1) * (i == axis) for i in range(3)])
    for quad in model['quads']:
        q = np.array([p[:3] for p in quad['points']], float)
        quad['cullface'] = side(q.mean(0), np.cross(q[2] - q[0], q[3] - q[1]))
    return model


@makes('fuel_lattice')
def fuel_lattice(k):
    """Fuel out of an icebreaker's reactor, and the blue light water has about it."""
    names = [f'fuel_lattice_{n}' if n else 'fuel_lattice' for n in range(3)]
    for n, name in enumerate(names):
        s = _lattice(n)
        k._bake(s), k._png(f'textures/block/{name}.png', s)
        k.json(f'models/block/{name}.json', _pockets(s.models(f'{k.ns}:block/{name}')[0, 0, 0]))
    k.raw_state('fuel_lattice', {'variants': {'': [k._variant(name, turn) for name in names for turn in (0, 90, 180, 270)]}})
    k.json('models/item/fuel_lattice.json', {'parent': f'{k.ns}:block/fuel_lattice'})
    k.show('fuel_lattice', *[('fuel_lattice', *c) for c in ((0, 0, 0), (1, 0, 0), (2, 0, 0), (1, 1, 0), (1, 0, 1), (0, 0, 2))])
