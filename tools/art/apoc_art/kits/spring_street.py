"""What stands along the street of the hot springs, and what closes it: posts with a chain between them along the water, gas lamps, a waterfall as the winter left it.

The street is long and seen from end to end, so all of it has to read from far off: a post by its cap of snow, a lamp by its lantern, black against the sky, the fall by its
flutes. Nothing here is lit until somebody lights it, and nothing green grows on it."""
from __future__ import annotations

import math

import numpy as np

from .. import materials
from ..solid import Mat, together
from ..surface import SS, Paint, Tone, step
from . import FACINGS, makes, medical
from .inn_wood import LAIN
from .snow import SNOW
from .town import SIDES, at, cube, like, model, tex

CAST = Tone('#17191b', '#25282a', '#34373a', '#46494a', '#5c5e5c', of='iron')      # cast iron under a hundred coats of black
BROWN = Tone('#3a2a22', '#523a2e', '#6b4d3c', of='rust')
COLD = Tone('#3b474b', '#53626a', '#6e8088', '#8a9ca1', '#a7b5b7', '#c3cdcc', of='glass')       # glass with the grey sky in it, and nothing behind
MANTLE = Tone('#7f8a8c', '#aab3b1', '#d3d9d4', of='cloth')               # what glowed in the flame: woven, then burnt to ash that keeps its shape
WARM = Tone('#c48a4c', '#e2ae6e', '#f5cd92', '#ffe5b6', '#fff7e2', of='lamp')


# --- Iron ------------------------------------------------------------------------------------------------------------------


def _iron() -> Paint:
    """Quiet, for what is narrow: broad slow patches, a breath of rust where the paint is off."""
    p = Paint(2, 2, 'gas iron').fill(CAST, .47)
    p.lift((p.cloud(26, 'broad', octaves=2) - .5) * .07 + (p.cloud(7, 'mid', octaves=2) - .5) * .035, flat=True)
    p.lay(BROWN, p.patches(.035, 7, 'rust', edge=.05, octaves=3) * .5, .35)
    return p


materials.PLAIN.setdefault('gasiron', lambda: Mat(_iron, edge=.09, grime=.1, ao=.5, of='iron'))
materials.PLAIN.setdefault('gasrod', lambda: Mat(_iron, edge=0, grime=0, ao=.5, of='iron'))         # what goes on from block to block: no worn edge at its ends
materials.PLAIN.setdefault('gaspane', lambda: Mat(lambda: Paint(1, 1, 'gas pane').fill(COLD, .55), edge=0, grime=0, ao=.3, of='glass'))
materials.PLAIN.setdefault('gaslight', lambda: Mat(lambda: Paint(1, 1, 'gas light').fill(WARM, .6), edge=0, grime=0, ao=0, lit=True, of='lamp'))
materials.PLAIN.setdefault('gasmantle', lambda: Mat(lambda: Paint(1, 1, 'gas mantle').fill(MANTLE, .6), edge=0, grime=.1, ao=.3, of='cloth'))


def settled(much: float, key, t: float = .74):
    """The upper side of something, under snow but for a few places."""
    return lambda p: p.lay(LAIN, p.patches(much, 8, 'lies', key, edge=.05, octaves=3), np.clip(t + (p.cloud(4, 'l', key, octaves=2) - .5) * .2, 0, 1), up=.4)


def drift(t: float):
    """Snow as one face of a heap, lighter the more it looks up; it does not go dark by the way it faces."""
    return lambda p: p.lay(LAIN, 1, np.clip(t + (p.cloud(6, 'd', octaves=2) - .5) * .12, 0, 1))


def heap(s, x: float, z: float, tiers, key, top: float = .84) -> None:
    """Snow on something square: {@code tiers} of (how high, half as wide), each frustum from one to the next, closed on top. Off its middle a little, as the wind would have it."""
    for i, ((y0, a), (y1, b)) in enumerate(zip(tiers, tiers[1:])):
        steep = (y1 - y0) / max(.2, abs(a - b))
        s.cyl('y', (x, z), a * math.sqrt(2), y0, y1, 'innsnow', sides=4, r2=b * math.sqrt(2), caps=(False, i == len(tiers) - 2), on=drift(np.clip(.80 - .12 * steep, .50, .78)), cap=drift(top), shade=False, name=f'snow {key} {i}')


# --- Posts and chains along the water --------------------------------------------------------------------------------------

LOW, HANGS = 4.3, 9.2                                                   # how high the chain is in its middle, and where it is held
SHAFT, HEAD = 2.4, 2.9                                                  # half as wide as the post, and its head
curve = lambda x: LOW + (HANGS - LOW) * ((x - 8) / (16 - SHAFT)) ** 2     # over the block of the chain, and on into those of the posts


def links(long: float, first: float = 0):
    """Links seen flat and edge on by turns, a flat one in the middle of each four sixteenths, for a strip of a chain two high. {@code first}: how far on in that it begins."""
    def on(p: Paint) -> None:
        n = max(1, round(long / 4 * 2) / 2)
        a = (p.x / (long * p.k) * n + first + .5) % 1 - .5              # 0 in the middle of a link edge on, half a turn off in that of a flat one
        flat, y = (np.abs(a) - .5) * 4 * p.k, p.y - p.h / 2
        ring = np.maximum(np.abs(flat) / 3.3, np.abs(y) / 2.05) + .18 * (np.abs(flat) / 3.3) * (np.abs(y) / 2.05)
        hole = (np.abs(flat) < 1.9) & (np.abs(y) < 1.0)
        bar = (np.abs(a * 4 * p.k) < 2.3) & (np.abs(y) < 1.0)
        p.lift(step(y, -.8, -1.4) * .07 - step(y, .6, 1.4) * .05, flat=True)
        p.cut(1 - np.maximum((ring < 1.06) & ~hole, bar))
    return on


def chain(s, points, name: str, first: float = 0) -> None:
    """A chain through these points, each stretch a whole number of links: two strips across each other, both to be seen from both sides."""
    for i, (a, b) in enumerate(zip(points, points[1:])):
        a, b = np.array(a, float), np.array(b, float)
        if a[0] > b[0]: a, b = b, a
        long = float(np.linalg.norm(b - a))
        up, out = np.array((0, 1.0, 0)), np.cross(b - a, (0, 1.0, 0))
        out = out / np.linalg.norm(out)
        for w, turn in ((up, 0), (out, .5)):
            s.quad([b + w, b - w, a - w, a + w], 'gasiron', on=links(long, first + turn), both=True, name=f'{name} {i} {turn}')


def ringed(key):
    """The head of a post: two rings cut round it, and the snow that hangs over from its top."""
    def on(p: Paint) -> None:
        for y in (3.5, 5.5):
            p.joint(p.box(-1, y - .5, p.w + 1, y + .5, .05), .11, .8)
            p.lift(p.box(-1, y + .5, p.w + 1, y + 1.5, .05) * .055, flat=True)
        hangs = step(p.y, *(1.2 + 1.5 * step(p.cloud(6, 'hangs', key, octaves=2, stretch=9), .35, .7) + e for e in (.4, -.4)))
        p.lift(-np.clip(p.shift(hangs, 0, 1) - hangs, 0, 1) * .06, flat=True)
        p.lay(LAIN, hangs, .62, up=.5)
    return on


def crack(p: Paint, x: float, y0: float, y1: float, till: float) -> None:
    """Drying cracks down old wood, each one texel wide: where the first ends another has begun beside it."""
    m = y0 + (y1 - y0) * till
    p.joint(np.maximum(p.box(x, y0, x + 1, m, .05), p.box(x + 2, m - 3, x + 3, y1, .05)), .12, 1)


def post(n: int):
    s = medical.Solid(f'chain_post_post_{n}', along='x', ground=False)
    c, neck = SHAFT, 9.7

    def side(p: Paint) -> None:
        w, h = round(p.w), p.h
        crack(p, (2, 5, 3)[n] % w, h * (.10, .36, .16)[n], h * (.66, .90, .5)[n], (.6, .4, .7)[n])
        p.lift(-step(p.y, 2, 1) * .09, flat=True)                       # under its head
        foot = step(p.y + (p.cloud(5, 'rime', n, octaves=3) - .5) * 7, p.h - 3.6, p.h - 1.6)
        p.lay(LAIN, foot * .94, np.clip(.52 + (p.cloud(3, 'r', octaves=2) - .5) * .2, 0, 1), up=.3)
    s.box((8 - c, 0, 8 - c), (8 + c, neck, 8 + c), 'innwood_up', on={'side': side}, skip=('up', 'down'), name='shaft')
    h = HEAD
    s.box((8 - h, neck, 8 - h), (8 + h, 13.2, 8 + h), 'innwood_up', on={'side': ringed(n), 'up': settled(.6, 'head')}, name='head')
    if n == 2: heap(s, 7.6, 8.3, ((13.2, 2.2), (14.1, 1.4)), n)         # half of it slid off
    else: heap(s, 8 + (.1, -.15)[n], 8 + (-.1, .1)[n], (((13.1, h - .1), (14.3, h + .1), (15.4, 1.7)), ((13.1, h - .15), (13.9, h), (14.7, 1.9)))[n], n)
    for way, which in ((1, 'east'), (-1, 'west')):
        X = lambda x: 8 + way * (x - 8)
        with s.only(**{which: True}):
            chain(s, [(X(16), curve(0), 8), (X(8 + c - .4), curve(c - .4 - 8), 8)], f'chain {which}', 0 if way < 0 else .5)
    return s


def slack():
    """What hangs between two posts; if one of them is gone its end lies on the ground, and all of it if both are."""
    s = medical.Solid('chain_post_chain', along='x', ground=False)
    y, up = 1.02, 1.4                                                   # link on link it is not quite level
    with s.only(west=True, east=True): chain(s, [(x, curve(x), 8) for x in (0, 4, 8, 12, 16)], 'chain')
    for way, there, gone in ((1, 'east', 'west'), (-1, 'west', 'east')):
        X = lambda x: 8 + way * (x - 8)
        with s.only(**{there: True, gone: False}): chain(s, [(X(16), curve(0), 8), (X(14.4), 2.7, 8.2), (X(11.2), y, 8.8), (X(7.2), up, 8.1), (X(3.4), y, 9.3)], f'chain {there}')
    with s.only(west=False, east=False): chain(s, [(.8, y, 7.0), (4.6, up, 8.2), (8.5, y, 7.4), (12.2, up, 8.9), (15.4, y, 7.2)], 'chain on the ground')
    return s


@makes('chain_post')
def chain_post(k):
    """A squared post with rings cut round its head, and the chain from it to the next: laid by turns they make one line along the water."""
    posts, between = [post(n) for n in range(3)], slack()
    together(*posts, between, mats=medical.mats)
    for n, s in enumerate(posts): k.solid(f'chain_post_post_{n}', s, 'chain_post')
    k.solid('chain_post_chain', between, 'chain_post')
    k.state('chain_post', {'piece=post': [f'chain_post_post_{n}' for n in (0, 1, 0, 1, 2)], 'piece=chain': 'chain_post_chain'})
    k.item('chain_post', posts[0], None, 'chain_post')
    k.shape('chain_post', {'piece=post': [(5, 0, 5, 11, 14, 11)], 'piece=chain': [(0, 4, 7, 16, 8, 9)]})
    row = lambda n, first=0: [(f'chain_post[facing=north,piece={"chain" if (x + first) % 2 else "post"}]', x, 0, 0) for x in range(n)]
    k.show('chain_post', *row(5)); k.show('chain_post ends', *row(4), *[(a, x + 5, y, z) for a, x, y, z in row(1, 1)])


# --- The gas lamps ---------------------------------------------------------------------------------------------------------

ROD = 1.45                                                              # how thick the post of a lamp is: an octagon, the same in all of its blocks
SILL, EAVE = (16.0, 2.9), (25.4, 4.75)                                  # the lantern: how high, and half as wide there
wide = lambda y: float(np.interp(y, (SILL[0], EAVE[0]), (SILL[1], EAVE[1])))


def rod(s, y0: float, y1: float) -> None:
    s.cyl('y', (8, 8), ROD, y0, y1, 'gasrod', sides=8, caps=(False, False), name='rod')


def cone(s, y0: float, a: float, y1: float, b: float, mat: str = 'gasiron', on=None, caps=(False, False), cap=None, name: str = 'cone', **kw) -> None:
    """A square thing that widens or narrows: half {@code a} wide at its foot, {@code b} at its top."""
    s.cyl('y', (8, 8), a * math.sqrt(2), y0, y1, mat, sides=4, r2=b * math.sqrt(2), on=on, cap=cap, caps=caps, name=name, **kw)


def bolted(p: Paint) -> None:
    """The plate it is held by."""
    for x in (.14, .86):
        for y in (.16, .84): p.lay(BROWN, p.disc(p.w * x, p.h * y, 1.0, .3), .55)
    settled(.62, 'plate')(p)


@makes('gas_lamp_post')
def gas_lamp_post(k):
    """A length of the iron post; the lowest one stands on a foot of its own."""
    s = medical.Solid('gas_lamp_post', along='y', ground=False)
    with s.only(down=True): rod(s, 0, 16)
    with s.only(down=False):
        s.box((4.4, 0, 4.4), (11.6, 1.7, 11.6), 'gasiron', on={'up': bolted, 'side': lambda p: p.lay(LAIN, step(p.y + (p.cloud(5, 'blown', octaves=3) - .5) * 5, p.h - .9, p.h) * .9, .5)}, skip=('down',), name='plate')

        def panelled(p: Paint) -> None:
            m = p.box(-99, 2, 99, p.h - 2, .1)
            p.lift(-m * .05, flat=True).raise_(-m * .5)
            p.lift(-np.clip(p.shift(1 - m, 0, 1) - (1 - m), 0, 1) * .08, flat=True)
            p.lay(BROWN, p.runs('from the ring', count=3, top=0, length=(3, 8), width=(1, 2)) * .5, .3)
        cone(s, 1.7, 2.9, 7.6, 2.4, on=panelled, name='pedestal')
        s.box((5.25, 7.6, 5.25), (10.75, 8.5, 10.75), 'gasiron', on={'up': settled(.7, 'ring')}, keep=True, name='ring')
        cone(s, 8.5, 2.2, 10.6, 1.1, name='shoulder')
        rod(s, 9.2, 16)
    with s.only(up=False):                                              # the lamp's own end covers it; before one is put on, it is shut
        had = len(s.patches)
        s.cyl('y', (8, 8), ROD, 15, 16, 'gasrod', sides=8, caps=(False, True), cap=settled(.8, 'end'), hollow=True, name='end')
        s.patches[had:] = s.patches[-1:]
    k.prop('gas_lamp_post', s, shape=[(6, 0, 6, 10, 16, 10)])
    k.show('gas_lamp_post', *[('gas_lamp_post[facing=north]', 0, y, 0) for y in range(2)])


def scrolled(p: Paint) -> None:
    """The bracket under the bar, one side of the post: an iron strap that rolls up at both ends."""
    k = p.k
    m = np.zeros_like(p.x)
    for (x, y, r, way, first) in ((p.w - 1.75 * k, 1.65 * k, 1.35 * k, 1, 2.6), (1.15 * k, p.h - 1.35 * k, .95 * k, -1, 5.6)):
        a = np.linspace(0, 8.2, 40)
        q = [(x + way * r * (1 - .72 * f / a[-1]) * math.cos(f + first), y + r * (1 - .72 * f / a[-1]) * math.sin(f + first)) for f in a]
        m = np.maximum(m, p.draw(lambda d, at: d.line([at(*c) for c in q], fill=255, width=round(.55 * k * SS), joint='curve')))
    m = np.maximum(m, p.draw(lambda d, at: d.line([at(p.w - .4 * k, .9 * k), at(p.w - 2.6 * k, 3.0 * k), at(1.6 * k, p.h - .5 * k)], fill=255, width=round(.6 * k * SS), joint='curve')))
    p.cut(1 - m)


def flame(p: Paint, state: str) -> None:
    """The two mantles behind the glass, hung from the cross of a thin pipe: so few texels that each is put where it goes."""
    c = math.floor(p.w / 2)
    at_ = lambda x0, y0, x1, y1: p.box(x0, y0, x1, y1, .05)
    for i, x in enumerate((c - 4, c + 2)):
        if state == 'broken' and i: continue
        lit, dim = np.maximum(at_(x, 5, x + 2, 10), at_(x, 4, x + 1, 11)), np.maximum(at_(x + 2, 5, x + 3, 10), at_(x + 1, 10, x + 2, 11))
        if state == 'on': p.lay(WARM, np.maximum(lit, dim), 1)
        else: p.lay(MANTLE, lit, .50), p.lay(MANTLE, dim, .16)
    p.lay(CAST, np.maximum(at_(c, -1, c + 1, 3), at_(c - 4, 3, c + 5, 4)), .5)


def glazed(state: str, side: int):
    """A pane, narrower below. Off: grey, a little of the sky across it, snow blown into its lower corners. On: all of it light, most round the flames. Broken: the front one has a hole."""
    def on(p: Paint) -> None:
        k = p.k
        if state == 'on':
            d = np.hypot((p.x - p.w / 2) / (3.6 * k), (p.y - 4.1 * k) / (3.4 * k))
            p.fill(WARM, np.clip(.78 - .24 * np.floor(np.clip(d, 0, 2.2) * 1.7) / 1.7, .2, 1))
        else:
            p.lift((p.cloud(12, 'sky', side, octaves=2) - .5) * .06, flat=True)
            slant = p.x + p.y * .62 + (0, 9, 4, 14)[side]
            band = step(np.abs(slant % (p.w * 1.5) - p.w * .62), 1.9, 1.5) + .8 * step(np.abs(slant % (p.w * 1.5) - p.w * .84), .8, .5)
            p.lift(band * .065, flat=True)
            p.lift(-step(p.y, 1.8 * k, 0) * .10, flat=True)               # the hood's shade
        flame(p, state)
        low = p.h - p.y
        rim = step(low + (p.cloud(5, 'rime', side, octaves=3) - .5) * 5 + np.abs(np.abs(p.x - p.w / 2 - (side - 1.5) * 1.2) - 9) * .42 - 1.2, 3.6, 2.4)
        if state == 'on': p.lay(WARM, rim * .8, .12)
        else: p.lay(LAIN, rim * .92, .46)
        if state == 'broken' and side == 0:
            r = p.rng('stars')
            cx, cy, n = p.w * .60, p.h * .50, 9
            a = np.sort(r.random(n) * .5 + np.arange(n)) / n * 6.283
            pts = [(cx + math.cos(t) * q, cy + math.sin(t) * q) for t, q in zip(a, r.uniform(1.5, 2.9, n) * k)]
            hole = p.draw(lambda d, at: d.polygon([at(*q) for q in pts], fill=255))
            rays = p.draw(lambda d, at: [d.line([at(*q), at(cx + (q[0] - cx) * e, cy + (q[1] - cy) * e)], fill=255, width=round(.8 * SS)) for q, e in zip(pts, r.uniform(1.6, 3.4, n))])
            p.lift(rays * .16), p.lift(np.clip(p.shift(hole, .9, .9) + p.shift(hole, -.9, -.9) - hole, 0, 1) * .12, flat=True)
            p.cut(hole)
    return on


def lantern(state: str):
    """Two blocks: the end of the post with its bar, on which the lamplighter leant his ladder; the lantern, its hood deep in snow."""
    s = medical.Solid(f'gas_lamp_{state}', ground=False)
    rod(s, 0, 12.4)
    cone(s, 3.3, 1.95, 4.5, 1.95, caps=(True, True), cap=settled(.6, 'collar'), name='collar')
    s.box((1.6, 8.6, 7.45), (14.4, 9.6, 8.55), 'gasiron', on={'up': settled(.72, 'bar')}, name='bar')
    for way in (1, -1):
        X = lambda x: 8 + way * (x - 8)
        q = [(X(9.2), 8.7, 8), (X(9.2), 4.6, 8), (X(13.6), 4.6, 8), (X(13.6), 8.7, 8)]
        s.quad(q, 'gasiron', on=lambda p: (p.mirror(), scrolled(p), p.mirror()), both=True, detail=2, name='scroll')
    cone(s, 12.0, 1.0, 14.9, 2.9, name='cup')
    s.box((4.5, 14.9, 4.5), (11.5, 16, 11.5), 'gasiron', on={'up': settled(.8, 'sill')}, name='sill')
    # The lantern: four panes, iron along their corners.
    y0, y1 = SILL[0], EAVE[0]
    a, b = wide(y0), wide(y1)
    glass = 'gaslight' if state == 'on' else 'gaspane'
    for n, turn in enumerate((0, 90, 180, 270)):
        with s.turned(('y', turn, (8, 0, 8))):
            q = [(8 + b, y1, 8 - b), (8 + a, y0, 8 - a), (8 - a, y0, 8 - a), (8 - b, y1, 8 - b)]
            s.quad(q, glass, on=glazed(state, n), both=state == 'broken', lit=15 if state == 'on' else 0, name=f'pane {n} {state}')
            for way in (1, -1):                                         # half of the bar at each corner: from its edge back on to the glass
                e, i = .42, 1.0
                pts = [(8 + way * (b + e), y1, 8 - b - e), (8 + way * (a + e), y0, 8 - a - e), (8 + way * (a - i), y0, 8 - a + .1), (8 + way * (b - i), y1, 8 - b + .1)]
                s.quad(pts if way > 0 else [pts[3], pts[2], pts[1], pts[0]], 'gasiron', name=f'bar {way}')
    if state == 'broken':                                               # what one sees in there
        s.box((7.75, 23.2, 7.75), (8.25, 25.4, 8.25), 'gasiron', skip=('up', 'down'), name='pipe'); s.box((6.3, 22.6, 7.7), (9.7, 23.2, 8.3), 'gasiron', name='cross')
        s.cyl('y', (6.6, 8), .8, 19.6, 22.8, 'gasmantle', sides=4, name='mantle')
        s.box((8.6, 16, 6.4), (10.2, 16.4, 8.6), 'gaspane', skip=('down',), turn=('y', 20, (9, 16, 7.4)), loose=True, name='shard')
    h = 5.6
    s.box((8 - h, y1, 8 - h), (8 + h, 26.5, 8 + h), 'gasiron', on={'side': lambda p: p.lift(-step(p.y, p.h - .9, p.h) * .05, flat=True)}, name='hood')
    heap(s, 7.95, 8.05, ((26.4, h - .25), (27.9, h - .55), (29.4, 1.9)), 'hood', .86)
    cone(s, 28.6, 1.35, 30.3, 1.35, name='vent')
    cone(s, 30.3, 1.9, 30.8, 1.9, caps=(True, False), name='lid')
    heap(s, 8, 8, ((30.8, 1.8), (31.9, .8)), 'lid', .8)
    return s


@makes('gas_lamp')
def gas_lamp(k):
    """A gas lamp of the tens of the last century on its post: black iron, one lantern with two mantles in it. Off, it is grey glass with the sky across it; {@code on} it is all warm;
    {@code broken}: the front pane has a hole, and one mantle is gone."""
    states = {n: lantern(n) for n in ('off', 'on', 'broken')}
    together(*states.values(), mats=medical.mats)
    k._png('textures/block/gas_lamp.png', states['off'])
    out = {}
    for n, s in states.items():
        cells = s.models(f'{k.ns}:block/gas_lamp', (1, 2, 1))
        if n == 'off': k.json('models/block/gas_lamp_lower.json', cells[0, 0, 0])
        k.json(f'models/block/gas_lamp_{n}.json', cells[0, 1, 0])
        for f, turn in FACINGS.items():
            for half in ('lower', 'upper'): out[f'facing={f},half={half},state={n}'] = k._variant('gas_lamp_lower' if half == 'lower' else f'gas_lamp_{n}', turn)
    k.raw_state('gas_lamp', {'variants': dict(sorted(out.items()))})
    k.shape('gas_lamp', {'half=lower': [(6, 0, 6, 10, 16, 10)], 'half=upper': [(3, 0, 3, 13, 14, 13)]})
    k.item('gas_lamp', states['off'], None, 'gas_lamp')
    for n in states:
        k.show(f'gas_lamp {n}', *[('gas_lamp_post[facing=north]', 0, y, 0) for y in (0, 1)], *[(f'gas_lamp[facing=north,half={half},state={n}]', 0, 2 + y, 0) for y, half in enumerate(('lower', 'upper'))])


# --- The fall --------------------------------------------------------------------------------------------------------------

FALL = Tone('#3f525a', '#566c75', '#718a94', '#8fa7b0', '#acc0c6', '#c8d5d8', '#dee5e5', of='ice')      # water that froze as it fell: grey-blue where it is deep, white where air is in it
WIDE, HIGH = 16, 16                                                     # blocks to the sheet of the fall: it is as wide as that, and one sees all of it at once


def tongue(light: np.ndarray, high: np.ndarray, p: Paint, x0: float, y0: float, long: float, half: float, tone: float, out: float, r, brow: float = 0) -> None:
    """One flute of it, before all that was drawn so far: it grows out of the ice above from (x0, y0) on, without an edge, and ends in a point {@code long} texels below, over what lies
    behind in its shade. {@code brow}: how much lighter it is where it comes over the ledge it hangs from."""
    m = half * 1.3 + 6
    ys, xs = np.arange(int(y0 * SS), int((y0 + long + 7) * SS)), np.arange(int((x0 - m) * SS), int((x0 + m) * SS) + 1)
    d, u = ((ys + .5) / SS - y0)[:, None], ((xs + .5) / SS - x0)[None, :]
    bend, slow, tip = r.random() * 6.3, 2 * math.pi / p.h, r.uniform(.3, .6)

    def across(d, u):
        """Where each texel lies across the flute, -1 to 1; more is beside it."""
        t = np.clip(d / long, 0, 1)
        swell = 1 + .11 * np.sin(d / (half * 2.1 + 3) + bend) + .06 * np.sin(d / 5.3 + bend * 3)
        w = half * swell * np.clip((1 - t) / tip, 0, 1) ** .7
        c = 1.7 * np.sin((d + y0) * slow * 2 + bend) * min(1, half / 5)
        return np.where((d >= 0) & (d <= long), (u - c) / np.maximum(w, .05), 9.0)
    q, behind = across(d, u), across(d - 3.0, u - 1.7)
    t, there = d / long, step(d, 2, min(34, long * .34))
    j = np.ix_(ys % p.H, xs % p.W)
    here = light[j] - step(np.abs(behind), 1.12, .7) * .13 * step(d, 0, long * .5)
    round_ = np.sqrt(np.clip(1 - q * q, 0, 1)) * .30 - q * .15
    v = .34 + tone + round_ + brow * np.exp(-((d - 13) / 9) ** 2) - .09 * t
    v = v + .08 * step(np.abs(q + .36), .17, .09) * step(np.sin(d / 15 + bend * 5) + .5 * np.sin(d / 6 + bend), -.3, .3) - .10 * step(q, .74, .90)
    inside = np.abs(q) < 1
    light[j] = np.where(inside, v * there + light[j] * (1 - there), here)
    high[j] = np.where(inside, (out + np.sqrt(np.clip(1 - q * q, 0, 1)) * min(1.3, half * .16) - 1.3) * there + high[j] * (1 - there), high[j])


def curtain(light: np.ndarray, high: np.ndarray, p: Paint, x: float, y: float, w: float, most: float, tone: float, out: float, r, brow: float) -> None:
    """Flutes thick and thin beside each other over a ledge; one side of it begins higher than the other."""
    some, at_ = [], -w / 2
    while at_ < w / 2:
        h = r.uniform(1.8, 4) if r.random() < .5 else r.uniform(5, 12)
        some.append((at_ + h * .8, h)); at_ += h * 1.5
    lean = r.choice((-1, 1)) * r.uniform(.2, .9)
    for c, h in sorted(some, key=lambda c: r.random() + .05 * c[1]):
        z = most * r.uniform(.45, 1.05) * (1 - .35 * abs(c / w))
        tongue(light, high, p, x + c, y + lean * c + r.normal(0, 9), max(h * 13, z), h, tone + r.normal(0, .04), out, r, brow)


def hollow(light: np.ndarray, p: Paint, x: float, y: float, w: float, long: float) -> None:
    """Where the ice hangs free, and one looks in under it: dark at once, and less so down to where the next ledge comes out."""
    dx, dy = (p.x - x + p.w / 2) % p.w - p.w / 2, (p.y - y) % p.h
    light -= .30 * step(np.abs(dx) + (p.cloud(8, 'ragged', x, octaves=2, stretch=3) - .5) * 12, w / 2, w / 2 - 9) * step(dy, 0, 14) * step(dy, long, long * .3)


def fall() -> Paint:
    """Curtains of flutes, one hung before another over ledges one does not see: dark and deep at the back, white in front. Each begins at a height of its own, so that nowhere there is a row."""
    p = Paint(WIDE, HIGH, 'ice_fall')
    r = p.rng('tongues')
    light = .24 + (p.cloud(9, 'back', octaves=3, stretch=9) - .5) * .30 + (p.cloud(3, 'back fine', octaves=2, stretch=12) - .5) * .12
    high = np.full_like(light, -1.6)
    for i in range(150):                                                # what ran down the rock itself
        tongue(light, high, p, (i + r.random() * .8) / 150 * p.w, r.random() * p.h, r.uniform(120, 330), r.uniform(3, 8), -.08 + r.normal(0, .04), -1.0, r)
    own = r.random(2)
    at_ = lambda i: ((i * .7548777 + own[0]) % 1 * p.w, (i * .5698403 + own[1]) % 1 * p.h)
    for i in range(34): curtain(light, high, p, *at_(i), r.uniform(34, 80), r.uniform(150, 360), -.01, -.5, r, .03)
    for i in range(34, 64):
        x, y = at_(i)
        w, long = r.uniform(18, 60), r.uniform(110, 300)
        if i % 2:
            w, long = r.uniform(40, 70), r.uniform(110, 190)
            hollow(light, p, x, y + long * .55, w * .9, long * .9)
        curtain(light, high, p, x, y, w, long, .08, 0, r, .10)
    light = light + (p.cloud(70, 'broad', octaves=2, stretch=3) - .5) * .12 + (p.cloud(2.2, 'grain', octaves=2, stretch=7) - .5) * .07
    p.fill(FALL, np.clip(light, 0, 1)).raise_(np.round(high * 4) / 4)
    return p


def unseen(q: Paint, side: Paint, row: int) -> None:
    """Each block of {@code q} is drawn as if more of its like lay above and below, but there the plain sheet goes on: sharpening would make a line of its last row ({@code row}: 31, or
    its first: 0) for what it lies beside here and not there. So that is taken off beforehand."""
    by = 1 if row else -1
    n = np.roll(q.lab[..., 0] - side.lab[..., 0], -by * SS, 0)
    q.lift(np.where((q.y % 32).astype(int) == row, n, 0) * .065, flat=True)


def crest(p: Paint) -> None:
    """Where nothing is over it, it turns over the edge: white, and hung with snow that began to slide."""
    y = p.y % 32
    deep = 2.5 + 11 * p.cloud(13, 'crest', octaves=3, stretch=6) ** 1.6
    m = step(y, deep + .4, deep - .4)
    p.lift(.13 * step(y, 20, 3), flat=True)
    p.lift(-np.clip(p.shift(m, .4, 1.8) - m, 0, 1) * .06, flat=True)
    p.lay(SNOW, m, np.clip(.62 - y / 50 + (p.cloud(3, 'c', octaves=2) - .5) * .14, 0, 1)).raise_(m * .4 * (y >= 1))      # its first row lies level: in the sheet it is beside the last of the block above


def splash(p: Paint) -> None:
    """At its foot it spreads, and what splashed there froze over it: white mounds, one before another, high here and not there at all beside it."""
    up = 32 - p.y % 32
    p.lift(.06 * step(up, 16, 4), flat=True)
    for i, (cell, top, t) in enumerate(((34, 19, .58), (19, 11, .72))):
        n = p.cloud(cell, 'mound', i, octaves=1, stretch=3) * .8 + p.cloud(cell / 4, 'mound', i, 'rough', octaves=2, stretch=5) * .2
        h = top * np.clip(n * 1.5 - .5, 0, 1) ** .8 - .6
        m = step(up, h + .5, h - .5)
        p.lift(-np.clip(p.shift(m, .6, -2.0) - m, 0, 1) * .045, flat=True)
        p.lay(FALL, m, np.clip(t + .20 * step(h - up, 5, 0) - .10 * step(up, 5, 0) + (p.cloud(7, 'lump', i, octaves=2, stretch=.8) - .5) * .16, 0, 1)).raise_(m * .3 * (up >= 1))
    p.lift(-step(up, 1.6, .8) * .08, flat=True)


@makes('ice_fall')
def ice_fall(k):
    """A block of a frozen fall, one flat face a side: nothing may slant before a whole block, for the game takes that one's light from inside the block, where there is none. Its sides
    do not go dark by the way they face, for light goes through them, or a fall that comes down in steps is a stair of grey blocks; what shade there is lies in its corners."""
    side = fall()
    textures, sheets, body = {}, {}, []
    for name, up, down in (('side', True, True), ('top', False, True), ('foot', True, False), ('only', False, False)):
        q = like(side) if name != 'only' else side.crop(0, 0, side.w, 64, *side.key)
        if not up: crest(q)
        if not down: splash(q)
        if name == 'top': unseen(q, side, 31)
        if name == 'foot': unseen(q, side, 0)
        textures[name], sheets[name] = tex(k, 'ice_fall' if name == 'side' else f'ice_fall_{name}', q), (WIDE, q.h // 32)
        body.append({'when': {'up': up, 'down': down}, 'elements': [{**cube({f: f'#{name}' for f in SIDES}), 'shade': False}]})
    textures['up'], sheets['up'] = at(k, 'shore_ice_up'), (8, 8)
    model(k, 'ice_fall', textures, sheets, [cube({'up': '#up', 'down': '#side'})], parts=body)
    k.state('ice_fall', {'': 'ice_fall'}, False)
    k.show('ice_fall', *[('ice_fall', x, y, z) for x in range(5) for y in range(5) for z in range(2) if y + 2 * z + x % 2 < 6])
