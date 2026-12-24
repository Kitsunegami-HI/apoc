"""What people left: what they set down on the way and did not come back for, what they set down before a stone, and the strips of white
cloth that say "this way up".

Each is one small thing, a little larger than life, so that one knows it from three steps off; it has lain in the open for thirty years: faded,
damp from below, leaves blown against it. They are built and painted as the stone things of {@link sacred} are. Turf bleeds up to a sixteenth on to what
lies beside it: what one is to see of a flat thing lies higher than that.
"""
from __future__ import annotations

import math

import numpy as np

from .. import materials
from ..surface import Paint, Tone, seed_of, step
from . import makes
from .nature import BROWN, STRAW
from .retail import looks
from .sacred import MOSS, ROPE, WET, Carved, _near, _plain, grain, grass, moss, ring, sprig

for _n, _m in {'soled': _plain('leather', '#5b4a3a', grime=.3), 'spun wool': _plain('cloth', '#8b8576', grime=.2, ao=.7), 'tinned': _plain('zinc', '#8f938c', grime=.25),
               'brazen': _plain('brass', '#8d7539', grime=.35), 'glazed ware': _plain('tile', '#b9b8ac', grime=.2), 'waxed': _plain('paper', '#c6c2b2', grime=.15), 'moulded': _plain('plastic', '#8b8576'),
               'grown': _plain('leaf', '#6b6a45', grime=.1), 'turned wood': _plain('wood', '#8a7355')}.items():
    materials.PLAIN.setdefault(_n, _m)

RED = Tone('#46221d', '#652e26', '#873c32', '#a2564a', '#b87a6b', of='leather')
HIDE = Tone('#231d18', '#3a3028', '#54463a', '#6f5e4e', '#8c7a67', of='leather')
CANVAS = Tone('#3b3b2e', '#555542', '#6f6e57', '#8a886f', '#a4a289', of='cloth')
RUBBER = Tone('#2a2b28', '#3e3f3b', '#55564f', '#6e6f66', '#89897e', of='rubber')
WHITE = Tone('#7a7a70', '#98978b', '#b4b3a6', '#cac8bb', '#d8d6ca', of='cloth')
NAVY = Tone('#262d33', '#363f47', '#48535c', '#5f6b72', '#7c878b', of='cloth')
TEAL = Tone('#33423f', '#465956', '#5d726d', '#788b85', '#98a69f', of='cloth')
YELLOW = Tone('#5e4a22', '#80672f', '#a28641', '#b99f5c', '#c9b57e', of='cloth')
PINK = Tone('#5e4540', '#7e5f58', '#9d7b73', '#b6978e', '#c9b0a7', of='cloth')
TIN = Tone('#4b4f4b', '#686c66', '#878a83', '#a4a69d', '#bebfb4', of='zinc')
BRASS = Tone('#33291a', '#544527', '#786437', '#99844f', '#b7a472', of='brass')
WARE = Tone('#85847a', '#a3a297', '#bebcb0', '#d1cfc3', '#dddbd0', of='tile')
PAGE = Tone('#8b8672', '#a7a18a', '#c0baa3', '#d2ccb7', '#dcd7c5', of='paper')
STRAWY = Tone('#5a4e30', '#7a6b45', '#998961', '#b3a47d', '#c8bb99', of='straw')
GOURD = Tone('#2c3a26', '#405234', '#586b44', '#748558', '#92a076', of='leaf')
FRUIT = Tone('#5c3a1e', '#7f5128', '#a16a36', '#b8834c', '#c89d6c', of='leaf')
PLUM = Tone('#231d22', '#352b33', '#473b44', '#5d4f58', '#786a71', of='leaf')
TURNED = Tone('#3b2f22', '#58472f', '#786343', '#978060', '#b19c7c', of='wood')
HUSK = Tone('#4a352c', '#66493d', '#825f50', '#9d7a69', '#b39787', of='straw')
INK = '#2f2b27'


def coat(tn: Tone, key, t: float = .5, mottle: float = .2, damp: float = .5, rim: float = .07, after=None):
    """One colour that has faded in patches: lighter where hands and weather rubbed its edges, dark with damp near the ground."""
    def on(p: Paint):
        p.fill(tn, np.clip(t + (p.f(3.2, key, 'faded', octaves=3) - .5) * mottle * 2 + .08 * p.n_[1], 0, 1))
        p.lift(p.rim * rim, flat=True)
        if damp: p.lay(WET, step(p.f(1.8, key, 'damp', octaves=3) * .6 + .55 * step(p.at[..., 1], 3.2, 0), .5, .95) * .5 * damp)
        if after: after(p)
    return on


def also(*painters):
    """One painter after another."""
    return lambda p: [f(p) for f in painters] and None


def line(p: Paint, *q, w: float = .3, axes=(0, 2)) -> np.ndarray:
    """A mask of a line through places given in two of the thing's own axes."""
    a, b = p.at[..., axes[0]], p.at[..., axes[1]]
    return np.maximum.reduce([step(_near(a, b, *q[i], *q[i + 1]), w, w * .5) for i in range(len(q) - 1)])


def years(green: float = .5):
    """What thirty years in the open leave on anything: a film of dirt, thickest on what looks up, and moss in its corners and from the ground."""
    def on(p):
        up, y = max(0, p.n_[1]), p.at[..., 1]
        film = p.f(3.4, 'film', octaves=3)
        p.lay('#66634f', step(film + .22 * up, .42, .95) * (.34 + .16 * up))
        p.lay('#4a4837', step(p.f((1.2, 5, 1.2), 'streak', octaves=2), .62, .86) * .4 * (up < .6))
        moss(p, p.f(2.6, 'years', octaves=3) * .66 + .26 * up + .26 * np.clip(p.dark, 0, .8) + .3 * step(y, 2.4, .2), 1.06 - .5 * green, 'years')
    return on


def thing(name: str, green: float = .5) -> Carved:
    return Carved(f'left_behind_{name}', dirt=.6, weather=years(green))


def leaves(s: Carved, *at, key='leaf') -> None:
    """Dead leaves blown against it: single ones that lie flat, or lean."""
    for i, (x, z, turn, y) in enumerate(at):
        c, d, r = math.cos(math.radians(turn)), math.sin(math.radians(turn)), 1.15
        def leaf(g, q, i=i):
            g.leaf(g.w * .06, g.h * .5, 0, g.w * .9, (BROWN, STRAW)[i % 2], .45 + .1 * (i % 3), 'oval', shade=0)
        q = [(x + (a * c - b * d) * r, y + .5 * (a > 0), z + (a * d + b * c) * r) for a, b in ((-1, -1), (-1, 1), (1, 1), (1, -1))]
        from .nature import Growth
        def on(p, i=i, leaf=leaf):
            g = Growth(p, s.name, key, i)
            leaf(g, g.r)
            g.done()
        s.quad(q, 'growth', on, both=False, detail=2, shade=False, name=f'{key} {i}')


# --- Shoes: the toes look to the block's front ---------------------------------------------------------------------------------


def shoe(s: Carved, x: float, z: float, turn: float, upper, sole: Tone, size: float = 1.0, shaft: float = 0, tip: float = 0, left: bool = True, name: str = 'shoe') -> None:
    """One shoe with its heel's middle at (x, z), its toes to the north. {@code shaft}: how high a boot's leg is; {@code upper}: the painter of all but the sole."""
    k, way = size, -1 if left else 1
    # Back to front: width, height, how far it bends inwards. Its front third is as wide as the ball of the foot, the toe round.
    rows = ((0, 2.1, 2.6, 0), (-1.4, 2.75, 2.6, 0), (-3.2, 2.7, 2.4, .08), (-4.5, 3.15, 1.8, .2), (-5.8, 3.25, 1.55, .3), (-6.7, 2.75, 1.3, .3), (-7.15, 1.7, .9, .25))
    outline = lambda dz, w, h, b: [(b * -way - w / 2, 0, dz), (b * -way - w * .36, h, dz), (b * -way + w * .36, h, dz), (b * -way + w / 2, 0, dz)]

    def on(p):
        upper(p)
        lx = p.at
        p.lay(sole, step(lx[..., 1], .62 * k + .05, .5 * k), .5 + .2 * (p.n_[1] > .3))
        p.lift(-step(np.abs(lx[..., 1] - .62 * k), .22, .1) * .12)
    with s.turned(('y', turn, (0, 0, 0)), move=(x, tip, z)):
        s.loft([[tuple(k * c for c in q) for q in outline(*r)] for r in rows], 'soled', on, along=(0, 0, 1), sharp=(.5, .1), skip=[(i, 3) for i in range(len(rows) - 1)], name=name)
        if shaft:
            leg = lambda y, r, dz: ring(0, y, dz, r * k, 7, .3, r * 1.05 * k)
            s.loft([leg(1.9 * k, 1.2, -1.35 * k), leg(shaft, 1.35, -1.1 * k)], 'soled', upper, (False, False), sharp=(0, 1), name=f'{name} leg')
            within(s, leg(shaft, 1.33, -1.1 * k), leg(shaft - 1.2, 1.1, -1.1 * k), 'soled', lambda p: p.fill('#1f1b18', of='leather'), f'{name} inside')


def mouth(p, x0: float, z0: float, k: float = 1.0, turn: float = 0) -> None:
    """The dark opening on top of a low shoe, painted."""
    c, d = math.cos(math.radians(turn)), math.sin(math.radians(turn))
    x, z = p.at[..., 0] - x0, p.at[..., 2] - z0
    u, v = x * c - z * d, x * d + z * c
    if p.n_[1] > .5: p.lay('#1f1c19', step(np.hypot(u / (.72 * k), (v + 1.6 * k) / (1.55 * k)), 1.05, .85), of='cloth')


def _pair(name: str, tn: Tone, size: float, places, laces: bool) -> Carved:
    """Canvas shoes on a pale sole that goes up round the toe; laced, or a child's, with one strap over them."""
    s, k = thing(name), size
    for i, (x, z, turn) in enumerate(places):
        def lace(p, x=x, z=z, turn=turn):
            coat(tn, ('t', i), .5)(p)
            c, d = math.cos(math.radians(turn)), math.sin(math.radians(turn))
            a, b = p.at[..., 0] - x, p.at[..., 2] - z
            u, v = (a * c - b * d) / k, (a * d + b * c) / k
            if p.n_[1] > .3 and laces:
                p.lay('#2f3a38', step(np.abs(u), .8, .65) * step(np.abs(v + 4.0), 1.5, 1.3) * .5, of='cloth')
                p.lay(WHITE, step(np.abs(u), .95, .8) * step(np.abs((v + 4.0) % 1.0 - .5), .3, .14) * step(np.abs(v + 4.0), 1.5, 1.3), .7)
            if not laces: p.lay(WHITE, step(np.abs(v + 3.3), .55, .4) * (p.at[..., 1] > .9 * k), .55)
            if abs(p.n_[0]) > .4 and laces: p.lay(WHITE, step(np.abs(v + 2.4 + (p.at[..., 1] / k - 1.3) * .5), .3, .15) * step(p.at[..., 1] / k, 2.0, 1.8), .6)
            p.lay(WHITE, step(v, -5.9, -6.2) * step(p.at[..., 1] / k, 1.45, 1.25), .6)      # the cap over the toes
            mouth(p, x, z, k, turn)
        shoe(s, x, z, turn, lace, WHITE, k, left=i == 0, name=f'shoe {i}')
    leaves(s, (11.6, 5.0, 40, .12), (4.0, 12.6, 160, .14))
    return s


def _trainers() -> Carved:
    return _pair('trainers', TEAL, 1, ((5.6, 11.4, 4), (9.6, 11.0, -7)), True)


def _small_trainers() -> Carved:
    """The same of somebody who was six or seven."""
    return _pair('small_trainers', Tone('#5a3530', '#7a4a42', '#976159', '#ae7d74', '#c39b92', of='cloth'), .68, ((6.2, 10.4, 7), (9.0, 10.1, -4)), False)


def _work_boots() -> Carved:
    s = thing('work_boots')
    for i, (x, z, turn) in enumerate(((5.2, 11.6, 6), (9.8, 11.2, -5))):
        def upper(p, x=x, z=z):
            coat(HIDE, ('b', i), .56)(p)
            if p.n_[2] < -.5: p.lay('#8c7a5c', step(np.abs((p.at[..., 1]) % .9 - .45), .22, .1) * step(np.abs(p.at[..., 0] - x + .3), .55, .4) * step(p.at[..., 1], 2.4, 2.6), of='cloth')
            p.lay('#77694f', step(p.f(1.6, 'mud', octaves=2) + .5 * step(p.at[..., 1], 2, 0), .8, 1.0) * .6, of='mud')
        shoe(s, x, z, turn, upper, RUBBER, 1.08, 6.2 - .3 * i, left=i == 0, name=f'boot {i}')
    leaves(s, (12.6, 7.0, 70, .12))
    return s


def _indoor_shoes() -> Carved:
    s = thing('indoor_shoes', 0.2)
    for i, (x, z, turn, tip) in enumerate(((6.0, 10.6, 3, 0), (9.0, 10.4, -9, 0))):
        def upper(p, x=x, z=z, turn=turn):
            coat(WHITE, ('i', i), .58, .16)(p)
            c, d = math.cos(math.radians(turn)), math.sin(math.radians(turn))
            a, b = p.at[..., 0] - x, p.at[..., 2] - z
            v = a * d + b * c
            p.lay(RED, step(v, -4.05, -4.2) * .92, .55)                 # the year one is in shows by the colour of the toes
            p.lay(RED, step(np.abs(v + 2.95), .3, .15) * (p.n_[1] > -.2) * .85, .6)
            mouth(p, x, z, .82, turn)
        shoe(s, x, z, turn, upper, WHITE, .82, left=i == 0, tip=tip, name=f'shoe {i}')
    return s


def _sandals() -> Carved:
    """Wooden ones on two teeth, with a red thong."""
    s = thing('sandals')
    for i, (x, turn) in enumerate(((5.4, 5), (10.0, -4))):
        with s.turned(('y', turn, (0, 0, 0)), move=(x, 0, 8 + .5 * i)):
            wood = lambda p, i=i: (grain(p, 2, ('geta', i), TURNED, .52), p.lift(p.rim * .07, flat=True), p.n_[1] > .5 and p.lay('#4a3c2b', step(np.hypot((p.at[..., 0] - x), (p.at[..., 2] - 10.0) * .8), 1.1, .3) * .5))
            s.loft([[(a, y, b) for a, b in ((-1.45, 3.4), (1.45, 3.4), (1.6, 0), (1.45, -3.4), (-1.45, -3.4), (-1.6, 0))] for y in (1.2, 2.0)], 'turned wood', wood, along=(0, 0, 1), name=f'geta {i}')
            for z in (-1.7, 1.9):
                s.block((-1.4, 0, z - .45), (1.4, 1.25, z + .45), 'turned wood', wood, (1, 0, 0), skip=('top', 'foot'), name=f'tooth {i} {z}')
            for side in (-1, 1):                                        # the thong, from between the toes to both sides
                s.face([(0, 2.0, -2.3), (side * .55, 3.0, -1.0), (side * 1.45, 2.05, 1.1), (side * .75, 2.1, .3)], 'spun wool', coat(RED, 'thong', .5), both=True, name=f'thong {i} {side}')
    leaves(s, (13.4, 11.6, 25, .12))
    return s


# --- Bags and beds -------------------------------------------------------------------------------------------------------------


def _satchel() -> Carved:
    """A child's stiff school bag of red leather, sat down askew with its straps to the front; its flap has come undone behind."""
    s = thing('satchel', .55)
    with s.turned(('x', -7, (8, 0, 8)), ('z', -4, (8, 0, 8)), ('y', 24, (8, 0, 8))):
        prof = ((0, 5.4), (0, 10.4), (6.6, 10.6), (8.0, 10.0), (8.8, 8.8), (8.9, 7.4), (8.2, 6.0), (7.0, 5.4))      # its side, (height, depth) round
        pale = Tone('#6b5544', '#8a705b', '#a68b74', '#bda48d', '#cdb8a3', of='leather')

        def skin(p):
            coat(RED, 'satchel', .46, .26, .8)(p)
            x, y = p.at[..., 0], p.at[..., 1]
            p.lift(-step(p.rim, .1, .5) * .08 + step(p.rim, .6, .95) * .14, flat=True)      # a welt round every piece
            if p.n_[2] < -.8: p.lay(pale, step(np.maximum(np.abs(p.x / p.w - .5) - .36, np.abs(p.y / p.h - .52) - .4), .03, 0) * .95, .5 + .12 * np.sin(p.y / p.h * 19))      # what lies on one's back is soft
        s.loft([[(x, y, z) for y, z in prof] for x in (4.2, 11.8)], 'soled', skin, along=(1, 0, 0), sharp=(.25, 1), name='bag')

        def lid(p):
            skin(p)
            x, y = p.x / p.w, p.y / p.h
            p.lift(-step(np.abs(y - .74), .03, .01) * .13)
            p.lay(TIN, step(np.maximum(np.abs(x - .5) - .1, np.abs(y - .84) - .055), .02, -.01), .62)
        s.face([(11.9, 8.1, 10.35), (4.1, 8.1, 10.35), (4.3, .9, 11.7), (11.7, .9, 11.7)], 'soled', lid, both=True, toward=(0, 0, 1), name='flap')
        strap = coat(RED, 'strap', .56, .2, .8, .1)
        for k_, (x, bow) in enumerate(((6.1, 0), (9.9, .7))):
            line_ = [(8.35, 6.0), (8.0, 3.9 - bow), (5.2, 2.4 - bow), (2.4, 2.7), (.5, 5.2)]
            for i, ((y0, z0), (y1, z1)) in enumerate(zip(line_, line_[1:])):
                w0, w1 = (.95, .95, .85, .55, .45)[i:i + 2]
                a, b = (x + (x - 8) * .13 * t for t in ((0, .8, 1.4, 1.2, .4)[i:i + 2]))
                s.face([(a + w0, y0, z0), (a - w0, y0, z0), (b - w1, y1, z1), (b + w1, y1, z1)], 'soled', strap, both=True, toward=(0, .3, -1), sharp=[0, .6, 0, .6], name=f'strap {k_} {i}')
        s.tube([(4.1, 5.8, 8.0), (3.7, 3.9, 7.7)], .12, 'spun wool', sides=3)
        s.loft([ring(3.65, 3.9, 7.7, .35, 5), ring(3.65, 2.9, 7.7, .75, 5)], 'brazen', coat(BRASS, 'bell', .6), (True, True), sharp=(0, 1), name='bell')      # against bears
    leaves(s, (12.6, 2.6, 30, .12), (2.6, 11.6, 120, .13))
    return s


def _travel_bag() -> Carved:
    s = thing('travel_bag')
    with s.turned(('y', -10, (8, 0, 8))):
        def side(x, k, sag):
            return [(x, y - sag * (y > 3), 8 + z * k) for y, z in ((0, -2.7), (2.2, -3.4), (5.0, -2.6), (6.3, -.9), (6.3, .9), (5.0, 2.6), (2.2, 3.4), (0, 2.7))]

        def cloth_(p):
            coat(CANVAS, 'bag', .52, .26)(p)
            x, y, z = (p.at[..., i] for i in range(3))
            p.lay(HIDE, step(np.minimum(np.abs(x - 5.2), np.abs(x - 10.8)), .55, .4) * .9, .55)
            p.lay(HIDE, step(y, 1.1, .9) * .7, .5)
            if p.n_[1] > .8: p.lay('#4b4a3f', step(np.abs(z - 8), .5, .3)), p.lift(step(np.abs(z - 8), .18, .05) * .14)
            if abs(p.n_[0]) > .9: p.lift(-step(np.hypot(y - 3, z - 8), 1.6, 1.4) * step(np.hypot(y - 3, z - 8), 1.1, 1.3) * .1)
        s.loft([side(2.6, .82, .5), side(5.0, 1, .1), side(8.4, .97, .7), side(11.2, 1, .2), side(13.4, .8, .8)], 'spun wool', cloth_, along=(1, 0, 0), sharp=(.1, .5), skip=(7,), name='bag')
        for z, a in ((6.6, 1.5), (9.4, -2.4)):                          # one handle stands, one has flopped over
            s.tube([(5.2, 5.3, z), (6.0, 7.6 - abs(a) * .3, z + a * .5), (10.0, 7.5 - abs(a) * .3, z + a * .6), (10.8, 5.4, z)], .36, 'soled', sides=4)
    leaves(s, (13.6, 12.6, 40, .12), (4.6, 3.0, 200, .12), (8.2, 7.8, 70, 6.0))
    return s


def _rucksack() -> Carved:
    """A walker's pack, sat down against nothing, a mat rolled on its top."""
    s = thing('rucksack')
    with s.turned(('x', -7, (8, 0, 10)), ('y', -13, (8, 0, 8)), ('z', -3, (8, 0, 8))):
        o = lambda y, w, d, z=8.4: [(8 + a * w, y, z + b * d) for a, b in ((.7, 1), (1, .55), (1, -.55), (.7, -1), (-.7, -1), (-1, -.55), (-1, .55), (-.7, 1))]

        def pack(p):
            coat(NAVY, 'pack', .52, .22)(p)
            x, y = p.at[..., 0], p.at[..., 1]
            p.lay(HIDE, step(np.minimum(np.abs(x - 6.2), np.abs(x - 9.8)), .38, .25) * (p.n_[2] < -.5) * .9, .6)
            p.lift(-step(p.f((1.2, 4, 1.2), 'crease', octaves=2), .62, .8) * .1)
        s.loft([o(0, 3.9, 2.4), o(2.6, 4.3, 2.8), o(6.6, 3.9, 2.6), o(8.6, 3.0, 1.9)], 'spun wool', pack, (False, False), sharp=(.1, .1), name='pack')
        s.loft([o(8.0, 3.7, 2.7, 8.0), o(9.6, 3.2, 2.2, 8.0)], 'spun wool', coat(HIDE, 'lid', .55), (True, True), sharp=(.3, .8), name='lid')
        s.block((5.0, 1.2, 4.3), (11.0, 5.0, 6.1), 'spun wool', coat(NAVY, 'pocket', .44, after=lambda p: p.lay(HIDE, step(p.at[..., 1], 3.7, 3.9) * .9, .55)), skip=(0,), taper=.3, sharp=.6, name='pocket')
        mat_ = lambda p: (coat(STRAWY, 'mat', .5)(p), p.lift(-step(np.sin(p.at[..., 0] * 5), .4, .9) * .06), abs(p.n_[0]) > .8 and p.lift(-step(np.sin(np.hypot(p.at[..., 1] - 11.1, p.at[..., 2] - 8.2) * 6), .2, .7) * .14))
        s.loft([[(x, 11.0 + 1.5 * math.sin(a), 8.2 + 1.5 * math.cos(a)) for a in (2 * math.pi * i / 7 for i in range(7))] for x in (2.9, 13.1)], 'strawed', mat_, along=(1, 0, 0), sharp=(0, .8), name='mat')
        for x in (5.4, 10.6): s.tube([(x, 7.8, 10.6), (x + (x - 8) * .3, 5, 12.6), (x + (x - 8) * .3, 1.0, 11.4)], .4, 'soled', sides=4)
    leaves(s, (12.4, 3.4, 200, .12), (4.4, 12.8, 30, .12))
    return s


def _bedding() -> Carved:
    """Bedding rolled up and tied, as one carries it on one's back."""
    s = thing('bedding')
    with s.turned(('y', 11, (8, 0, 8))):
        o = lambda x, r, sag=0: [(x, 4.0 - sag + r * .92 * math.sin(a), 8 + r * 1.08 * math.cos(a)) for a in (2 * math.pi * (i + .5) / 9 for i in range(9))]

        def quilt(p):
            coat(PINK, 'quilt', .52, .24)(p)
            x, y, z = (p.at[..., i] for i in range(3))
            a = np.arctan2(y - 4, z - 8) * 4
            if abs(p.n_[0]) < .8:                                       # flowers once
                u, v = x / 3.1 + .5 * (np.floor(a / 3.1) % 2), a / 3.1
                d = np.hypot((u % 1 - .5), (v % 1 - .5))
                p.lay(WHITE, step(d, .3, .22) * .6, .5), p.lay(RED, step(d, .13, .07) * .7, .5)
            else:                                                       # its end shows how it was rolled
                r = np.hypot(y - 4, z - 8)
                t = (r / 1.05 - np.arctan2(y - 4, z - 8) / 6.283) % 1
                p.lay(WHITE, .85, np.clip(.62 - .25 * step(t, .3, .7), 0, 1)), p.lift(-step(np.minimum(t, 1 - t), .16, .05) * .2)
        s.loft([o(1.2, 3.6), o(4.2, 4.1, .1), o(5.0, 3.5), o(5.8, 4.1), o(10.2, 4.1, .1), o(11.0, 3.5), o(11.8, 4.1), o(14.8, 3.7)], 'spun wool', quilt, along=(1, 0, 0), sharp=(0, .2), name='roll')
        for x in (5.0, 11.0):
            s.loft([o(x - .4, 3.75), o(x + .4, 3.75)], 'strawed', coat(ROPE, 'cord', .5, after=lambda p: p.lift(-step(np.sin(p.at[..., 1] * 5 + p.at[..., 0] * 4), .3, .8) * .1)), sharp=(0, .4), name='cord')
    leaves(s, (3.0, 13.2, 20, .12), (13.4, 3.0, 80, .12), (8.0, 7.4, 130, 8.2))
    return s


def _blanket() -> Carved:
    """A blanket somebody folded, one corner of it turned back since."""
    s = thing('blanket')
    def plaid(key):
        def on(p):
            coat(TEAL, key, .46, .16)(p)
            x, z = p.at[..., 0], p.at[..., 2]
            p.lay(RED, np.maximum(step(np.abs(x % 5 - 2.5), .7, .5), step(np.abs(z % 5 - 2.5), .7, .5)) * .5, .5)
            p.lay(WHITE, np.maximum(step(np.abs(x % 5 - 1.1), .3, .15), step(np.abs(z % 5 - 1.1), .3, .15)) * .55, .5)
            if p.n_[1] < .5: p.lift(-step(np.sin(p.at[..., 1] * 7), .1, .6) * .13)
        return on
    with s.turned(('y', 8, (8, 0, 8))):
        s.block((2.2, 0, 3.4), (13.8, 1.5, 12.8), 'spun wool', plaid('low'), skip=('foot',), sharp=.5, name='fold')
        s.loft([[(2.4, 1.4, 12.6), (13.4, 1.4, 12.6), (13.4, 1.4, 6.4), (10.2, 1.4, 3.6), (2.4, 1.4, 3.6)], [(2.6, 2.7, 12.4), (13.2, 2.6, 12.4), (13.2, 2.6, 6.4), (10.2, 2.6, 3.8), (2.6, 2.7, 3.8)]], 'spun wool', plaid('up'), (False, True), sharp=(.5, .5), name='fold up')
        s.face([(13.2, 2.65, 6.3), (10.1, 2.65, 3.7), (8.6, 3.5, 6.4), (11.6, 3.5, 8.6)], 'spun wool', plaid('back'), both=True, name='corner')
    leaves(s, (6.0, 9.6, 30, 2.8), (13.6, 2.4, 100, .12))
    return s


# --- On one's head, over one's head ---------------------------------------------------------------------------------------------


def _umbrella() -> Carved:
    """An open umbrella blown over on to its side: red once, one of its eight panels off its ribs."""
    s = thing('umbrella', 0.35)
    n, r = 8, 7.0
    with s.turned(('x', -62, (0, 0, 0)), ('z', 9, (0, 0, 0)), ('y', 24, (0, 0, 0)), move=(8.4, 5.6, 6.6)):
        rim_ = [(r * math.cos(2 * math.pi * i / n), 0, r * math.sin(2 * math.pi * i / n)) for i in range(n)]
        mid = [(r * .55 * math.cos(2 * math.pi * i / n), 2.3, r * .55 * math.sin(2 * math.pi * i / n)) for i in range(n)]
        for i in range(n):
            j = (i + 1) % n
            def panel(p, i=i):
                coat(RED, 'umbrella', .5 + .05 * (i % 3 - 1), .34, .8)(p)
                p.be('plastic')
                p.lay('#6d6a54', step(p.f(3, 'dirt', octaves=3), .55, .8) * .45)
                p.lift(-p.rim * .06, flat=True)
                if i == 5: p.cut(step(p.f(2.4, 'torn', octaves=3) + .3 * (p.y / p.h), .5, .56))
            s.face([mid[i], mid[j], rim_[j], rim_[i]], 'moulded', panel, both=True, name=f'panel {i}')
            s.face([(0, 3.4, 0), mid[j], mid[i]], 'moulded', panel, both=True, name=f'top {i}')
        s.tube([(0, 4.4, 0), (0, -6.6, 0), (.5, -7.8, 0), (1.5, -7.9, 0), (1.9, -7.0, 0)], .24, 'tinned', sides=4)
        for i in range(0, n, 2): s.tube([(0, -.6, 0), (mid[i][0], 1.9, mid[i][2])], .13, 'tinned', sides=3, ends=False)
    leaves(s, (3.0, 12.4, 60, .12), (11.6, 12.0, 10, .12))
    return s


def _sun_hat() -> Carved:
    """A straw hat, its brim gone soft."""
    s = thing('sun_hat')
    n = 10
    o = lambda r, y: [(8 + r * math.cos(2 * math.pi * i / n), y, 8 + r * 1.04 * math.sin(2 * math.pi * i / n)) for i in range(n)]
    with s.turned(('z', 4, (8, 0, 8)), ('x', -3, (8, 0, 8)), move=(0, .5, 0)):
        def straw(p):
            coat(STRAWY, 'hat', .54, .22, .3)(p)
            r = np.hypot(p.at[..., 0] - 8, p.at[..., 2] - 8) + (p.at[..., 1] if abs(p.n_[1]) < .5 else 0)
            p.lift(-step(np.sin(r * 6.2), .2, .8) * .09)
            p.lift(-step(p.f(1.4, 'broken', octaves=2), .72, .8) * .1)
        inner = [o(5.6, 1.0), o(2.6, 1.7)]
        for i in range(n):
            j = (i + 1) % n
            s.face([inner[1][i], inner[1][j], inner[0][j], inner[0][i]], 'strawed', straw, sharp=[0, 0, 1, 0], both=True, toward=(0, 1, 0), name=f'brim {i}')
        band = lambda p: (straw(p), p.lay(RED, step(p.at[..., 1], 3.2, 3.05) * .92, .48))
        s.loft([o(2.75, 1.5), o(2.5, 3.8), o(1.5, 4.5)], 'strawed', band, (False, True), sharp=(0, .3), name='crown')
    leaves(s, (2.8, 4.0, 40, .12))
    return s


def _yellow_cap() -> Carved:
    """The yellow cap that small children wear on their way to school."""
    s = thing('yellow_cap')
    with s.turned(('z', -3, (8, 0, 8)), ('y', 18, (8, 0, 8))):
        o = lambda r, y, z=8.8, n=10: [(8 + r * math.cos(2 * math.pi * (i + .5) / n), y, z + r * 1.08 * math.sin(2 * math.pi * (i + .5) / n)) for i in range(n)]
        def felt(p):
            coat(YELLOW, 'cap', .52, .2)(p)
            a = np.arctan2(p.at[..., 2] - 8.8, p.at[..., 0] - 8)
            p.lift(-step(np.abs(np.sin(a * 3)), .14, .04) * .1 * (p.at[..., 2] > 5.8) * (p.at[..., 1] > 1))
            p.lay(NAVY, step(p.at[..., 1], .85, .7) * .85, .5)
        s.loft([o(3.3, 0), o(3.4, 1.0), o(2.9, 2.2), o(1.6, 2.95)], 'spun wool', felt, (False, True), sharp=(0, 0), name='cap')
        s.block((7.65, 2.9, 8.45), (8.35, 3.2, 9.15), 'spun wool', felt, sharp=0, skip=('foot',), name='button')
        # Its peak, wide and flat, bent down a little towards the front: from the side it says what it is.
        bill = [(4.7, .95, 7.6), (4.8, .8, 4.6), (5.9, .55, 2.6), (8.0, .45, 1.8), (10.1, .55, 2.6), (11.2, .8, 4.6), (11.3, .95, 7.6)]
        hem = lambda p: (coat(YELLOW, 'bill', .58, .18)(p), p.lift(-step(np.abs(p.rim - .5), .3, .1) * .07))
        s.loft([[(x, y, z) for x, y, z in bill], [(x, y + .3, z) for x, y, z in bill]], 'spun wool', hem, sharp=(.4, 1), name='bill')
    leaves(s, (12.2, 10.6, 70, .12))
    return s


# --- Food and drink -------------------------------------------------------------------------------------------------------------


def round_(s: Carved, x: float, z: float, rows, mat: str, on, n: int = 8, caps=(False, True), sharp=(0, .6), name: str = 'round', **kw) -> None:
    """A turned thing: (height, radius) from its foot up."""
    s.loft([ring(x, y, z, r, n) for y, r in rows], mat, on, caps, sharp=sharp, name=name, **kw)


def within(s: Carved, rim_, floor, mat: str, on, name: str = 'within') -> None:
    """The inside of the thing made last: walls from its rim down to its floor, and that."""
    hull, mid = len(s.hulls) - 1, np.mean(rim_, 0)
    for i in range(len(rim_)):
        j = (i + 1) % len(rim_)
        s.face([rim_[i], rim_[j], floor[j], floor[i]], mat, on, hull=hull, keep=True, toward=(mid - (np.array(rim_[i]) + np.array(rim_[j])) / 2) * (1, 0, 1), name=f'{name} {i}')
    s.face(floor, mat, on, hull=hull, keep=True, toward=(0, 1, 0), name=f'{name} floor')


def hollow(s: Carved, x: float, z: float, rows, mat: str, on, inside, deep: float, n: int = 8, name: str = 'cup') -> None:
    """A cup: outside, rim and the bottom one sees within."""
    round_(s, x, z, rows, mat, on, n, (False, False), name=name)
    y, r = rows[-1]
    within(s, ring(x, y, z, r - .02, n), ring(x, y - deep, z, max(.3, rows[0][1] * .8), n), mat, inside, f'{name} within')


def _flask() -> Carved:
    """A flask for tea, its cup beside it, turned over."""
    s = thing('flask', 0.75)
    with s.turned(('z', 2, (6.6, 0, 8))):
        def body(p):
            coat(TEAL, 'flask', .42, .22)(p)
            y = p.at[..., 1]
            a = np.arctan2(p.at[..., 2] - 8.4, p.at[..., 0] - 6.6) * 2
            p.lay(WHITE, np.maximum(step(np.abs(y % 1.8 - .9), .22, .1), step(np.abs(a % 1.57 - .8), .2, .1)) * .5, .5)
            p.lay(TIN, np.maximum(step(y, .6, .5), step(y, 6.0, 6.1)), .5)
        round_(s, 6.6, 8.4, ((0, 1.75), (6.3, 1.75), (6.9, 1.35)), 'tinned', body, name='flask')
        round_(s, 6.6, 8.4, ((6.8, .95), (7.7, .9)), 'moulded', coat(WHITE, 'stopper', .45), 6, name='stopper')
    cup = coat(TIN, 'cup', .55)
    round_(s, 11.0, 6.2, ((0, 1.55), (1.9, 1.3)), 'tinned', lambda p: (cup(p), p.lay(TEAL, step(np.abs(p.at[..., 1] - .5), .2, .1) * .7, .3)), name='cup')
    leaves(s, (9.4, 11.6, 60, .12), (4.0, 5.0, 10, .12))
    return s


def _paper_cup() -> Carved:
    """Two paper cups, one gone over."""
    s = thing('paper_cup', 0.3)
    def card(key):
        def on(p):
            coat(PAGE, key, .6, .16)(p)
            p.lay('#8a5a3c', step(np.abs(p.at[..., 1] - 1.1), .5, .35) * .7 if key == 'a' else step(np.abs(p.f(1.5, 'x', octaves=1) - .5), .05, .02) * .4, of='paint')
        return on
    stain = lambda p: (coat(PAGE, 'in', .4)(p), p.lay('#4f3b28', step(p.at[..., 1], 1.0, .5) * .7))
    hollow(s, 6.4, 7.0, ((0, .9), (2.7, 1.25)), 'waxed', card('a'), stain, 2.2)
    with s.turned(('z', 86, (0, 0, 0)), ('y', 35, (0, 0, 0)), move=(11.4, 1.1, 9.6)):
        hollow(s, 0, 0, ((0, .9), (2.7, 1.25)), 'waxed', card('b'), stain, 2.2, name='fallen')
        s.face(ring(0, 0, 0, .9, 8), 'waxed', card('b'), name='fallen foot')
    leaves(s, (8.8, 11.2, 20, .12))
    return s


def blue_and_white(key, x: float, z: float):
    """White ware with a blue line or two under its glaze."""
    def on(p):
        coat(WARE, key, .56, .12, .25)(p)
        y = p.at[..., 1]
        a = np.arctan2(p.at[..., 2] - z, p.at[..., 0] - x)
        if abs(p.n_[1]) < .9:
            p.lay('#4c6478', step(np.abs(y - 1.7), .16, .06) * .85, of='tile')
            p.lay('#4c6478', step(np.abs(y - .95 - .3 * np.sin(a * 5)), .2, .1) * .7, of='tile')
    return on


def _bowl() -> Carved:
    """A rice bowl and its chopsticks, set down when it was empty."""
    s = thing('bowl')
    hollow(s, 7.2, 8.0, ((0, .95), (.45, .95), (1.1, 1.9), (2.4, 2.35)), 'glazed ware', blue_and_white('bowl', 7.2, 8), coat(WARE, 'in', .44, .2), 1.7)
    for i, (a, b) in enumerate((((3.8, 2.62, 6.6), (11.8, 2.62, 8.6)), ((3.9, 2.66, 7.6), (11.6, 2.6, 7.4)))):
        s.tube([a, b], .19, 'turned wood', sides=4)
    leaves(s, (12.2, 11.4, 60, .12))
    return s


def _lunch_box() -> Carved:
    """A lunch box of thin tin, its lid beside it."""
    s = thing('lunch_box')
    tin = coat(TIN, 'tin', .52, .16, after=lambda p: p.lift(-step(p.f(2, 'dent', octaves=2), .68, .8) * .08))
    with s.turned(('y', 16, (7, 0, 8))):
        rect = lambda y, w, d, c=.8: [(7 + a * w - math.copysign(c, a) * e, y, 8 + b * d - math.copysign(c, b) * (1 - e)) for a, b, e in ((1, 1, 1), (1, 1, 0), (1, -1, 0), (1, -1, 1), (-1, -1, 1), (-1, -1, 0), (-1, 1, 0), (-1, 1, 1))]
        s.loft([rect(0, 3.1, 2.0), rect(2.3, 3.2, 2.1)], 'tinned', tin, (False, False), sharp=(0, 1), name='box')
        inner = rect(1.1, 3.0, 1.9)
        within(s, rect(2.3, 3.15, 2.05), inner, 'tinned', lambda p: (tin(p), p.lift(-.12, flat=True), p.lay('#5b4b34', step(p.f(1.6, 'rest', octaves=3), .62, .7) * .7 * (p.n_[1] > .9))))
        s.tube([(4.6, 1.5, 9.0), (9.6, 1.4, 7.2)], .17, 'turned wood', sides=4)
    with s.turned(('z', 12, (0, 0, 0)), ('y', -38, (0, 0, 0)), move=(12.0, .9, 10.6)):
        q = [(a * 3.0, 0, b * 1.9) for a, b in ((1, 1), (1, -1), (-1, -1), (-1, 1))]
        s.loft([q, [(x, .55, z) for x, _, z in q]], 'tinned', lambda p: (tin(p), p.lay('#6d7f86', step(np.abs(p.f(3, 'line', octaves=1) - .5), .06, .03) * .5)), sharp=(1, 1), name='lid')
    leaves(s, (3.4, 12.0, 60, .12))
    return s


# --- What one keeps --------------------------------------------------------------------------------------------------------------


def _sewing_box() -> Carved:
    """A sewing box with its lid up: reels of red and white thread, a pincushion."""
    s = thing('sewing_box', 0.45)
    wood = lambda p: (grain(p, 0, 'sewing', TURNED, .5), p.lift(p.rim * .08, flat=True))
    dark = lambda p: (wood(p), p.lift(-.16, flat=True))
    with s.turned(('y', -9, (8, 0, 8))):
        for i, (lo, hi) in enumerate((((3.6, 0, 5.0), (12.4, 3.6, 5.6)), ((3.6, 0, 10.8), (12.4, 3.6, 11.4)), ((3.6, 0, 5.6), (4.2, 3.6, 10.8)), ((11.8, 0, 5.6), (12.4, 3.6, 10.8)))):
            s.block(lo, hi, 'turned wood', wood, (1, 0, 0) if i < 2 else (0, 0, 1), skip=('foot',) if i < 2 else ('foot', 0, 2), name=f'side {i}')
        s.face([(4.2, 1.2, 5.6), (4.2, 1.2, 10.8), (11.8, 1.2, 10.8), (11.8, 1.2, 5.6)], 'turned wood', dark, (1, 0, 0), toward=(0, 1, 0), name='floor')
        with s.turned(('x', -16, (8, 3.6, 11.4))):
            s.block((3.6, 3.6, 11.4), (12.4, 9.6, 12.0), 'turned wood', lambda p: (wood(p), p.lift(-step(np.maximum(np.abs(p.at[..., 0] - 8) - 3.3, np.abs(p.at[..., 1] - 6.6) - 2), .2, 0) * step(np.maximum(np.abs(p.at[..., 0] - 8) - 3.3, np.abs(p.at[..., 1] - 6.6) - 2), -.4, -.2) * .13)), (1, 0, 0), name='lid')
        for i, (x, z, tn) in enumerate(((5.4, 6.9, RED), (7.6, 8.6, WHITE), (5.4, 9.5, NAVY))):
            thread = coat(tn, ('reel', i), .55, .1, 0, after=lambda p: p.lift(-step(np.sin(p.at[..., 1] * 11), .1, .7) * .08))
            round_(s, x, z, ((1.2, .85), (3.0, .85)), 'spun wool', thread, 6, (False, False), name=f'reel {i}')
            round_(s, x, z, ((3.0, 1.0), (3.3, 1.0)), 'turned wood', lambda p, x=x, z=z: (wood(p), p.lift(-step(np.hypot(p.at[..., 0] - x, p.at[..., 2] - z), .35, .2) * .25)), 6, name=f'reel end {i}')
        round_(s, 9.8, 7.6, ((1.2, 1.2), (2.3, 1.6), (3.2, 1.1)), 'spun wool', also(coat(PINK, 'cushion', .5, damp=0), lambda p: p.lay(TIN, step(p.f(.6, 'pins', octaves=1), .84, .9), .8)), name='cushion')
    leaves(s, (13.4, 3.6, 60, .12), (8.6, 10.0, 0, 1.4))
    return s


def _doll() -> Carved:
    """A rag doll somebody sat down with care; it has slid a little to one side."""
    s = thing('doll')
    with s.turned(('z', 7, (8, 0, 8)), ('x', -6, (8, 0, 9)), ('y', -8, (8, 0, 8))):
        dress = coat(RED, 'dress', .56, .2, after=lambda p: (p.lay(WHITE, step(p.f(1.1, 'dots', octaves=1), .8, .86) * .7, .5), p.lay(WHITE, step(np.abs(p.at[..., 1] - 1.0), .25, .1) * .6, .5)))
        s.loft([ring(8, 0, 8.4, 2.7, 8, .5, 2.3), ring(8, 1.6, 8.5, 2.1, 8, .5, 1.8), ring(8, 4.3, 8.7, 1.0, 8, .5, .86)], 'spun wool', dress, (False, True), sharp=(0, 0), name='dress')
        cotton = Tone('#6f5a48', '#917864', '#b0957e', '#c7ad95', '#d6c1ab', of='cloth')
        skin, pale = coat(cotton, 'skin', .62, .12, .3), coat(Tone('#a08a74', '#bda78f', '#d2bfa8', '#dfcfba', '#e8dcca', of='cloth'), 'face', .72, .1, 0)
        for x in (-1, 1):
            s.loft([[(8 + x * 1.0 + a, y, z) for a, y in ((-.5, .1), (.5, .1), (.5, 1.0), (-.5, 1.0))] for z in (7.2, 3.9)], 'spun wool', skin, (False, True), sharp=(.2, .4), name=f'leg {x}')
            s.loft([[(8 + x * (1.05 + b), y + c, 8.5 + a) for a, c in ((-.4, -.4), (.4, -.4), (.4, .4), (-.4, .4))] for b, y in ((0, 3.6), (1.7, 1.7))], 'spun wool', skin, (False, True), sharp=(.2, .4), name=f'arm {x}')

        def face_(p):
            pale(p)
            x, y = p.at[..., 0], p.at[..., 1]
            if p.n_[2] < -.3:
                for side in (-1, 1):
                    p.lay('#2b2521', step(np.hypot(x - 7.6 - side * .62, y - 5.75), .27, .14), of='plastic')
                    p.lay('#a86a58', step(np.hypot(x - 7.6 - side * 1.05, y - 5.2), .36, .15) * .5)
                p.lay('#8c463a', step(_near(x, y, 7.38, 4.95, 7.82, 4.95), .13, .05), of='cloth')
            strands = .4 + .28 * np.sin(np.arctan2(p.at[..., 2] - 8.4, x - 7.6) * 13)
            hair = np.maximum(step(y, 6.35 + .25 * np.sin(x * 5), 6.5 + .25 * np.sin(x * 5)), step(p.at[..., 2], 7.7, 7.95))
            p.lay(BROWN, hair, np.clip(strands * .62, 0, 1), of='cloth')
        s.loft([ring(7.6, 4.2, 8.5, .9, 8), ring(7.6, 5.0, 8.4, 1.75, 8), ring(7.6, 6.4, 8.4, 1.85, 8), ring(7.6, 7.6, 8.5, 1.0, 8)], 'spun wool', face_, (False, True), sharp=(0, 0), detail=2, ends=.5, name='head')
        for x in (-1, 1):
            braid = lambda p: (p.fill(BROWN, np.clip(.26 + .22 * np.sin(p.at[..., 1] * 7), 0, 1), of='cloth'), p.lay(RED, step(np.abs(p.at[..., 1] - 3.3), .3, .15), .5))
            s.loft([ring(7.6 + x * 1.75, 2.4, 7.5, .2, 5), ring(7.6 + x * 1.8, 3.3, 7.6, .42, 5), ring(7.6 + x * 1.65, 5.4, 8.0, .42, 5)], 'spun wool', braid, (True, True), sharp=(0, 0), name=f'plait {x}')
    leaves(s, (12.4, 5.4, 40, .12), (4.2, 10.4, 150, .12))
    return s


def _photograph() -> Carved:
    """A photograph in its frame, stood up on its prop: five people before a house, and the light has taken their faces."""
    s = thing('photograph', 0.2)
    wood = lambda p: (grain(p, 0, 'frame', TURNED, .36), p.lift(p.rim * .1, flat=True))
    with s.turned(('x', 13, (8, 0, 8)), ('y', 9, (8, 0, 8))):
        def picture(p):
            wood(p)
            if p.n_[2] > -.5: return
            x, y = 8 - p.at[..., 0], p.at[..., 1]
            in_ = step(np.maximum(np.abs(x) - 3.1, np.abs(y - 2.75) - 2.0), .06, -.06)
            p.lay(PAGE, in_, np.clip(.5 + (p.f(2.6, 'pale', octaves=2) - .5) * .4, 0, 1))
            p.lay('#8d8a72', in_ * step(y, 3.1, 3.3) * step(np.abs(x) - 2.4 + (y - 3.2) * .9, .1, -.1) * .55)      # a roof behind them
            for i, (a, h) in enumerate(((-2.0, 2.5), (-1.05, 2.8), (0, 2.65), (.9, 1.9), (1.8, 2.75))):
                body = np.maximum(step(np.abs(x - a) - .42 + (y - 1.2) * .08, .08, -.05) * step(y, .85, 1.0) * step(y, h - .1, h - .25), 0)
                p.lay(('#5b5a50', '#4c5358', '#6b5b4c', '#7c5148', '#55564b')[i], body * in_ * .8, of='paper')
                p.lay('#cfc7b0', step(np.hypot(x - a, y - h - .22), .4, .28) * in_, of='paper')
            p.lay(PAGE, in_ * step(p.f(1.7, 'damp', octaves=3) + .3 * step(x, 1, 3), .62, .8) * .75, .8)      # damp got in at one side
            p.lift(in_ * step(np.abs(x - y + .9), .5, .3) * .09, flat=True)
            p.lift(-np.clip(in_ - p.shift(in_, .8, .8), 0, 1) * .2)
        s.block((4.2, 0, 7.6), (11.8, 5.5, 8.2), 'turned wood', picture, (-1, 0, 0), detail=2, name='frame')
    s.face([(7.3, 4.0, 9.35), (8.9, 4.0, 9.6), (9.0, 0, 11.6), (7.0, 0, 11.4)], 'turned wood', wood, both=True, name='prop')
    leaves(s, (12.6, 5.4, 40, .12))
    return s


def _glove() -> Carved:
    """One mitten of a child's; it lies flat, as it was laid down."""
    s = thing('glove')
    for i, (x, z, turn, flip) in enumerate(((8.0, 8.4, 18, 1),)):
        def wool(p, i=i):
            coat(RED, ('mitten', i), .34, .16)(p)
            a, b = p.at[..., 0] - x, p.at[..., 2] - z
            p.lift(-step(np.sin(p.at[..., 0] * 7.5) * np.sin(p.at[..., 2] * 7.5), .1, .6) * .05)
        with s.turned(('y', turn, (0, 0, 0)), move=(x, 0, z)):
            hand = [(-1.6, 2.2), (1.6, 2.2), (2.0, 0), (1.8, -2.0), (.8, -3.1), (-.8, -3.1), (-1.8, -2.0), (-2.0, 0)]
            s.loft([[(a * .94, y, b * .96) for a, b in hand] if y else [(a, y, b) for a, b in hand] for y in (0, .95)], 'spun wool', wool, (False, True), sharp=(0, .4), name=f'hand {i}')
            s.loft([[(-1.15, y, 3.6), (1.15, y, 3.6), (1.25, y, 2.1), (-1.25, y, 2.1)] for y in (0, .85)], 'spun wool', lambda p, i=i: (coat(CANVAS, ('cuff', i), .42)(p), p.lift(-step(np.sin(p.at[..., 0] * 6), .1, .7) * .12)), (False, True), sharp=(.3, .4), name=f'cuff {i}')
            t = [(1.6 * flip, 1.3), (3.5 * flip, -.6), (3.1 * flip, -1.5), (1.7 * flip, -.8)]
            s.loft([[(a, y, b) for a, b in t] for y in (0, .8)], 'spun wool', wool, (False, True), sharp=(0, .4), name=f'thumb {i}')
    leaves(s, (3.6, 4.4, 60, .12))
    return s


def _notebook() -> Carved:
    """A notebook for whoever comes by, open where somebody wrote last; its pencil on a string."""
    s = thing('notebook', 0.15)
    with s.turned(('y', 12, (8, 0, 8))):
        def page(side):
            def on(p):
                coat(PAGE, ('page', side), .62, .14, .3)(p)
                if p.n_[1] < .5: return p.lift(-step(np.sin(p.at[..., 1] * 14), 0, .7) * .12)
                x, z = p.at[..., 0], p.at[..., 2]
                p.lift(-step(np.abs(x - 8), .8, .1) * .13)
                r = np.random.default_rng(seed_of('lines', side))
                for k in range(8 if side < 0 else 4):                   # one line of writing after another, many hands
                    a, b = (4.4, 7.3) if side < 0 else (8.8, 11.7)
                    e = a + (b - a) * r.uniform(.5, 1)
                    m = step(np.abs(z - 5.7 - .62 * k), .2, .08) * step(x, a, a + .1) * step(x, e, e - .1) * step(p.f((.35, 1, .5), 'pen', side, octaves=1), .3, .5)
                    p.lay(('#4a4a52', '#5b4a42', '#3f4a55')[int(r.integers(0, 3))], m * .75, of='paper')
            return on
        for side in (-1, 1):
            s.loft([[(8, .4, z), (8 + side * 1.6, .1, z), (8 + side * 4.1, .1, z), (8 + side * 4.1, 1.3, z), (8 + side * 1.6, 1.75, z), (8, 1.15, z)][::side] for z in (11.2, 5.0)], 'waxed', page(side), along=(1, 0, 0), sharp=(.3, .6), detail=2, ends=.5, name=f'page {side}')
        cover = coat(NAVY, 'cover', .5)
        s.face([(3.6, .5, 4.8), (3.6, .5, 11.4), (12.4, .5, 11.4), (12.4, .5, 4.8)], 'soled', cover, both=True, name='cover')
        s.tube([(8.2, 1.3, 5.0), (8.6, 1.15, 3.4), (10.6, 1.1, 2.6), (12.6, 1.1, 3.6), (13.2, 1.1, 5.2)], .13, 'spun wool', sides=3)
        s.tube([(13.2, 1.0, 5.0), (12.7, 1.0, 9.4)], .28, 'moulded', sides=5)
    leaves(s, (4.0, 13.4, 60, .12))
    return s


def _lantern() -> Carved:
    """A hand lamp of brass: a tank, a chimney of glass in wires, a hood, a bow to carry it by."""
    s = thing('lantern')
    brass = coat(BRASS, 'lamp', .5, .22, after=lambda p: p.lay('#56685a', step(p.f(1.4, 'green', octaves=3), .66, .8) * .55, of='rust'))
    glass = lambda p: (p.fill(Tone('#1f2826', '#36433f', '#52615b', '#77857c', '#a0aaa0', of='glass'), np.clip(.34 + (p.f(2, 'soot', octaves=2) - .5) * .5, 0, 1)), p.lift(step(np.abs(p.x / p.w - .35), .16, .08) * .16))
    with s.turned(('z', -3, (8, 0, 8))):
        round_(s, 8, 8, ((0, 2.5), (.5, 2.6), (2.0, 2.3), (2.5, 1.5)), 'brazen', brass, name='tank')
        round_(s, 8, 8, ((2.4, 1.2), (3.4, 1.65), (5.0, 1.4), (5.8, 1.05)), 'glass', glass, name='glass')
        round_(s, 8, 8, ((5.7, 1.6), (6.2, 1.7), (6.9, 1.0), (7.6, .9)), 'brazen', brass, (True, True) and 8, (True, True), name='hood')
        for a in (45, 135, 225, 315):
            c, d = math.cos(math.radians(a)), math.sin(math.radians(a))
            s.tube([(8 + 2.1 * c, 2.1, 8 + 2.1 * d), (8 + 2.0 * c, 4.2, 8 + 2.0 * d), (8 + 1.6 * c, 6.0, 8 + 1.6 * d)], .15, 'brazen', sides=3, ends=False)
        s.tube([(5.6, 2.2, 8), (4.9, 5.0, 8.6), (5.4, 8.0, 9.4), (8, 9.4, 9.8), (10.6, 8.0, 9.4), (11.1, 5.0, 8.6), (10.4, 2.2, 8)], .2, 'brazen', sides=4)
    leaves(s, (12.0, 12.0, 30, .12))
    return s


@makes('left_behind')
def left_behind(k):
    """What people set down: one thing to a block. Of shoes the toes look to its front."""
    order = ('sandals trainers work_boots indoor_shoes satchel travel_bag rucksack bedding umbrella sun_hat yellow_cap flask paper_cup bowl lunch_box sewing_box doll photograph glove blanket '
             'notebook lantern small_trainers').split()
    k.states('left_behind', {f'thing={n}': globals()[f'_{n}']() for n in order}, item='thing=satchel', shape=[])


# --- A drum they burned things in --------------------------------------------------------------------------------------------------

SCORCHED = Tone('#241c18', '#3d2c25', '#5b4035', '#785748', '#937161', of='rust')
BARE = Tone('#3a3734', '#54504b', '#716b64', '#8d867d', of='steel')
SOOT = Tone('#141311', '#201e1b', '#302d29', '#444039', of='soil')
ASHES = Tone('#4a4843', '#66635c', '#837f76', '#a09c92', of='soil')


def _burnt_drum(n: int) -> Carved:
    """An oil drum with its head cut out and holes knocked into it near the foot for the draught, that had a fire in it night after night. The paint went where it
    was hottest, from the inside out: what is left is rust, soot over the rim and over each hole, and a little blue low down. Then it rained for thirty years."""
    s = Carved(f'burnt_drum{("", "_b")[n]}', dirt=.7)
    holes = [2 * math.pi * (i + (.3, .05)[n]) / 7 for i in range(7)]

    def skin(p):
        x, y, z = (p.at[..., i] for i in range(3))
        a, k = np.arctan2(z - 8, x - 8), ('drum', n)
        broad, mid = p.f(5.5, k, 'broad', octaves=3), p.f(1.8, k, 'mid', octaves=3)
        hot = np.clip(1 - np.abs(y - 9.5) / 8, 0, 1)                    # where the fire stood
        p.fill(SCORCHED, np.clip(.46 + (broad - .5) * .5 + (mid - .5) * .34, 0, 1))
        p.lay(BARE, step(broad * .7 + hot * .45 + (mid - .5) * .4, .72, .92) * .6, np.clip(.5 + (mid - .5) * .9, 0, 1))
        left = p.f(3.4, k, 'paint', octaves=4) + .30 * step(y, 7.5, 1.5) - .55 * step(y, 7.5, 10.5) - .06
        paint = step(left, .76, .80)
        p.lay('#8a5f43', step(left, .66, .74) * (1 - paint) * .5, of='rust')         # it blistered back from its edges
        p.lay(Tone('#36434a', '#4a5a63', '#61727a', of='paint'), paint * .9, np.clip(.45 + (mid - .5) * .8, 0, 1))
        p.lay(WET, step(p.f((1.1, 9, 1.1), k, 'run', octaves=2), .6, .8) * .35)
        tongue = np.zeros_like(y)
        for h, b in enumerate(holes):
            off = ((a - b + math.pi) % (2 * math.pi) - math.pi) * 5.7
            lick = 1.0 + (h * 37 % 5) * .55
            tongue = np.maximum(tongue, step(np.abs(off) + np.abs(p.f(2, k, 'lick', octaves=2) - .5) * 1.6, 1.5, .5) * step(y, 3.4 + 3.2 * lick, 3.2) * step(y, 2.2, 2.8))
        p.lay(SOOT, np.maximum(tongue * .8, step(y + (broad - .5) * 9, 11.5, 15.5) * .82), np.clip(.35 + (mid - .5) * .6, 0, 1))
        for h, b in enumerate(holes):                                   # knocked in with a pick: square, ragged, bright once along their lower lip
            off, up = ((a - b + math.pi) % (2 * math.pi) - math.pi) * 5.7, y - 2.7 - .35 * math.sin(h * 2.4)
            hole = step(np.maximum(np.abs(off + up * .2), np.abs(up)), .85, .6)
            p.lay('#7c5138', step(np.maximum(np.abs(off), np.abs(up + .25)), 1.35, 1.0) * .8, of='rust')
            p.lay('#0d0c0b', hole, of='soil')

    def inside(p):
        y, mid = p.at[..., 1], p.f(1.6, 'in', n, octaves=3)
        if p.n_[1] > .7:                                                # ash that the rain has beaten flat, and coals
            p.fill(ASHES, np.clip(.42 + (p.f(3, 'ash', n, octaves=3) - .5) * .7, 0, 1))
            p.lay(SOOT, step(p.f(1.5, 'coal', n, octaves=2), .60, .68) * .92, .4)
            moss(p, p.f(2.4, 'drum moss', n, octaves=3) + .1, .72 if n else .9, 'drum')
            return
        p.fill(SOOT, np.clip(.5 + (mid - .5) * .8, 0, 1))
        p.lay(SCORCHED, step(p.f(2.8, 'in rust', n, octaves=3) + .16 * step(y, 12, 16), .5, .7) * .8, np.clip(.4 + (mid - .5) * .6, 0, 1))

    rows = ((0, 5.95), (.7, 5.62), (5.1, 5.6), (5.5, 5.95), (5.9, 5.6), (10.3, 5.55), (10.7, 5.92), (11.1, 5.55), (15.1, 5.6), (15.7, 5.95))
    with s.turned(*((('z', 2.5, (8, 0, 8)), ('x', -1.5, (8, 0, 8))) if n else ())):
        s.loft([ring(8, y - .1, 8, r, 10, .5, None, .05 + .05 * n, ('drum', n)) for y, r in rows], 'tinned', skin, (False, False), sharp=(0, .35), name='drum')
        top, low = (ring(8, y, 8, r, 10, .5, None, .05 + .05 * n, ('drum', n)) for y, r in ((15.6, 5.9), (9.8, 5.3)))
        lip = ring(8, 15.25, 8, 5.35, 10, .5, None, .05 + .05 * n, ('drum', n))
        for i in range(10):                                             # the edge the head was cut from
            j = (i + 1) % 10
            s.face([top[i], top[j], lip[j], lip[i]], 'tinned', lambda p: (skin(p), p.lift(.05)), toward=(0, 1, 0), name=f'edge {i}')
        within(s, lip, low, 'tinned', inside)
        coal = lambda p: (p.fill(SOOT, np.clip(.45 + (p.f(1.2, 'coal wood', octaves=2) - .5) * .9, 0, 1)), p.lay(ASHES, step(p.rim * .5 + p.f(1.5, 'white ash', octaves=2) * .7, .78, .9) * .7, .5))
        square = lambda q, w: [(q[0] + a * w, q[1], q[2] + b * w) for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1))]
        for i, (a, b) in enumerate((((10.8, 9, 5.8), (4.3, 17.2, 8.8)), ((5.6, 9, 10.4), (11.0, 18.0, 10.2)), ((9.4, 9, 9.6), (6.2, 13.4, 5.4)))[2 * n:]):          # what did not burn up
            s.loft([square(a, .85), square(b, .6)], 'turned wood', coal, (False, True), sharp=(1, .8), name=f'stick {i}')
    if n:                                                               # and what has grown in it since
        for i, (a, b) in enumerate((((4.6, 9.7, 6.6), (11.2, 9.7, 9.6)), ((10.2, 9.7, 4.8), (6.2, 9.7, 11.2)))):
            sprig(s, a, b, 0, 11, grass(26, straw=.35), ('grown', i))
    return s


@makes('burnt_drum')
def burnt_drum(k):
    """A drum that was a stove: beside {@code oil_drum}, which is a full one."""
    a, b = _burnt_drum(0), _burnt_drum(1)
    k.shape('burnt_drum', [(2, 0, 2, 14, 16, 14)])
    looks(k, 'burnt_drum', {'': [a, b]})


# --- Set down before a stone ------------------------------------------------------------------------------------------------------


def coins(s: Carved, *at) -> None:
    """Small coins, brown or grey; they lie flat, and in turf they are lost."""
    for i, (x, z) in enumerate(at):
        s.loft([[(x + .8 * math.cos(a), y, z + .8 * math.sin(a)) for a in (2 * math.pi * j / 6 for j in range(6))] for y in (0, .28)], 'brazen', coat((BRASS, TIN)[i % 2], ('coin', i), .6, damp=.2,
               after=lambda p, x=x, z=z: p.lift(-step(np.hypot(p.at[..., 0] - x, p.at[..., 2] - z), .3, .1) * .16)), (False, True), sharp=(0, 1), name=f'coin {i}')


def _cup_offering() -> Carved:
    """A cup and a small bottle for the god's drink, coins before them."""
    s = Carved('offering_set_cup', dirt=.5, weather=years(-.1))
    hollow(s, 5.6, 7.0, ((0, .8), (.6, .75), (2.6, 1.35)), 'glazed ware', blue_and_white('cup', 5.6, 7), coat(WARE, 'in', .36, .2), 1.5)
    round_(s, 9.8, 8.4, ((0, 1.35), (2.4, 1.75), (3.9, 1.35), (4.9, .6), (6.0, .6), (6.5, .95)), 'glazed ware', lambda p: (coat(WARE, 'bottle', .54, .14)(p), p.lift(-step(np.hypot(p.at[..., 0] - 9.8, p.at[..., 2] - 8.4), .65, .4) * (p.n_[1] > .9) * .4)), name='bottle')
    coins(s, (7.6, 4.6), (9.3, 3.6), (4.2, 3.9), (6.3, 3.2))
    leaves(s, (12.6, 5.2, 40, 1.0))
    return s


def _flowers_offering() -> Carved:
    """Flowers in two bamboo cups, brown for years."""
    s = Carved('offering_set_flowers', dirt=.5)
    cane = Tone('#3f3d28', '#5a573b', '#757150', '#908b68', '#a9a483', of='wood')
    for i, (x, z, lean) in enumerate(((4.8, 8.4, 4), (11.2, 8.0, -6))):
        with s.turned(('z', lean, (x, 0, z))):
            tube_ = lambda p, i=i: (coat(cane, ('cane', i), .5)(p), p.lift(-step(np.abs(p.at[..., 1] - 2.6), .22, .1) * .13), (p.n_[1] > .9) and p.lift(-step(np.hypot(p.at[..., 0] - x, p.at[..., 2] - z), .95, .75) * .22))
            round_(s, x, z, ((0, 1.2), (4.6, 1.15)), 'turned wood', tube_, name=f'vase {i}')

            def dry(g, r, i=i):
                for k in range(9):
                    a = (k + .5) / 9 * 2 - 1
                    tip = (g.w * (.5 + .4 * a + r.normal(0, .03)), g.h * (.08 + .3 * abs(a) + .12 * r.random()))
                    g.stalk([(g.w * .5 + a, g.h), (g.w * (.5 + .16 * a), g.h * .55), tip], .7, BROWN, .3 + .2 * r.random())
                    for _ in range(2): g.leaf(g.w * (.5 + .22 * a) + r.normal(0, 1), g.h * r.uniform(.4, .8), 90 - 50 * a + r.normal(0, 20), r.uniform(2.4, 3.6), (BROWN, STRAW)[k % 2], .4, 'long', shade=0)
                    if k % 2 == i % 2:
                        for m in range(5): g.leaf(tip[0], tip[1], 72 * m + 20 * r.random(), 1.7, (HUSK, STRAWY)[k % 4 // 2], .3 + .3 * r.random(), 'oval', shade=0)
            for a in (15, 105):
                c, d = 3.4 * math.cos(math.radians(a + 30 * i)), 3.4 * math.sin(math.radians(a + 30 * i))
                sprig(s, (x - c, 4.4, z - d), (x + c, 4.4, z + d), 0, 7.4, dry, ('dry', i, a))
    leaves(s, (7.6, 5.2, 40, 1.0), (13.0, 4.4, 100, 1.02), (4.4, 4.6, 200, 1.04))
    return s


def _tangerines_offering() -> Carved:
    """Three tangerines on a dish; the hindmost has begun to go."""
    s = Carved('offering_set_tangerines', dirt=.5)
    hollow(s, 8, 7.6, ((0, 1.7), (.7, 1.8), (1.6, 3.6)), 'glazed ware', blue_and_white('dish', 8, 7.6), coat(WARE, 'dish in', .5, .16), .6, 10, 'dish')
    for i, (x, z, y, r) in enumerate(((6.6, 6.7, 1.1, 1.5), (9.5, 7.0, 1.1, 1.45), (7.9, 9.0, 1.1, 1.4))):
        def peel(p, i=i, x=x, z=z):
            coat(FRUIT, ('fruit', i), .56 - .1 * (i == 2), .24, 0)(p)
            p.lay('#5b6138', step(np.hypot(p.at[..., 0] - x, p.at[..., 2] - z), .42, .2) * (p.n_[1] > .4), of='leaf')
            if i == 2: p.lay('#8d927a', step(p.f(1.2, 'mould', octaves=3), .56, .66) * .8, of='moss')
        round_(s, x, z, ((y, r * .55), (y + r * .55, r), (y + r * 1.15, r * .95), (y + r * 1.65, r * .4)), 'grown', peel, name=f'fruit {i}', sharp=(0, 0))
    s.face([(7.0, 3.6, 6.9), (6.0, 3.9, 5.6), (7.3, 3.7, 5.3)], 'grown', coat(GOURD, 'leaf', .5, damp=0), both=True, name='leaf of it')
    coins(s, (4.0, 3.8), (11.8, 3.6), (5.9, 2.8))
    leaves(s, (12.8, 10.0, 40, 1.0))
    return s


def _cucumber_offering() -> Carved:
    """The horse of cucumber on which the dead come home at the festival, and the cow of aubergine that takes them back, slowly."""
    s = Carved('offering_set_cucumber', dirt=.5)
    along = lambda z0, y0, tn, key, rows, turn, x: None
    for k, (x, z, turn, tn, rows) in enumerate(((5.2, 7.6, 14, GOURD, ((-4.0, .35, .5), (-3.2, 1.0, .25), (-1, 1.25, 0), (1.4, 1.2, .05), (3.2, 1.0, .35), (3.9, .4, .6))),
                                                (11.2, 7.8, -10, PLUM, ((-2.9, .5, .2), (-2.1, 1.35, .05), (-.3, 1.8, 0), (1.5, 1.35, .2), (2.5, .75, .45), (2.8, .5, .5))))):
        with s.turned(('y', turn, (0, 0, 0)), move=(x, 3.0 + .3 * k, z)):
            def skin(p, k=k, tn=tn):
                coat(tn, ('beast', k), .48, .2, 0)(p)
                if k == 0: p.lift(-step(np.sin(np.arctan2(p.at[..., 1] - 3, p.at[..., 0] - x) * 9), .5, .95) * .06), p.lift(step(p.f(.7, 'warts', octaves=1), .82, .9) * .12)
                else: p.lift(step(np.abs(p.n_[1] - .7), .25, .1) * .05, flat=True)
                p.lay(BROWN, step(p.f(1.8, ('dry', k), octaves=3), .6, .75) * .5, .4)
            o = lambda dz, r, up: [(r * math.cos(a), up + r * math.sin(a), dz) for a in (2 * math.pi * (j + .5) / 7 for j in range(7))]
            s.loft([o(*q) for q in rows], 'grown', skin, along=(0, 0, 1), sharp=(0, 0), name=f'body {k}')
            for i, (a, b) in enumerate(((-1, -1), (1, -1), (-1, 1), (1, 1))):      # on four bits of chopstick
                s.tube([(a * .5, -.6, b * 1.8), (a * 1.0, -3.0 - .3 * k, b * 2.2)], .24, 'turned wood', sides=4)
            if k: s.tube([(0, .4, 2.6), (0, .9, 3.2)], .3, 'grown', sides=4)
    leaves(s, (8.4, 3.2, 40, 1.0), (13.2, 12.4, 90, 1.0))
    return s


def _lunch_offering() -> Carved:
    """A lunch tied up in a cloth, as it was handed to somebody."""
    s = Carved('offering_set_lunch', dirt=.5, weather=years(.4))
    def dyed(p):
        coat(NAVY, 'wrap', .52, .22)(p)
        p.lift(-step(p.f((1.3, 5, 1.3), 'gathers', octaves=2) + .25 * step(p.at[..., 1], 2, 4), .72, .9) * .12)      # it is drawn together at the knot
        p.lay(WHITE, step(np.abs(p.at[..., 1] - .8), .22, .1) * (np.abs(p.n_[1]) < .6) * .6, .5)
    with s.turned(('y', 13, (8, 0, 8))):
        rect = lambda y, w, d: [(8 + a * w, y, 8 + b * d) for a, b in ((.75, 1), (1, .7), (1, -.7), (.75, -1), (-.75, -1), (-1, -.7), (-1, .7), (-.75, 1))]
        s.loft([rect(0, 3.7, 2.7), rect(1.2, 3.9, 2.9), rect(2.8, 3.7, 2.7), rect(3.7, 1.7, 1.3)], 'spun wool', dyed, (False, True), sharp=(.1, .3), name='parcel')
        round_(s, 8, 8, ((3.5, .75), (4.2, .95), (4.8, .6)), 'spun wool', dyed, 6, name='knot')
        for i, (a, dy) in enumerate(((25, 1.5), (205, .3))):
            c, d = math.cos(math.radians(a)), math.sin(math.radians(a))
            tip = (8 + 4.6 * c, 4.0 + dy, 8 + 4.6 * d)
            s.face([(8 + .4 * c, 4.4, 8 + .4 * d), (8 + 2.8 * c - 1.2 * d, 5.0 + dy, 8 + 2.8 * d + 1.2 * c), tip, (8 + 2.8 * c + 1.2 * d, 4.7 + dy, 8 + 2.8 * d - 1.2 * c)], 'spun wool', dyed, both=True, name=f'ear {i}')
        for i, z in enumerate((4.3, 3.9)):                              # and what to eat it with
            s.tube([(4.8, 1.0, z), (11.4, 1.0, z - .3)], .22, 'turned wood', sides=4)
    leaves(s, (13.0, 11.6, 40, 1.0), (3.4, 11.0, 130, 1.0))
    return s


@makes('offering_set')
def offering_set(k):
    """What is set down before a stone: drink, flowers, tangerines, the horse and the cow of the festival of the dead, somebody's lunch."""
    k.states('offering_set', {'kind=cup': _cup_offering(), 'kind=flowers': _flowers_offering(), 'kind=tangerines': _tangerines_offering(), 'kind=cucumber': _cucumber_offering(),
                              'kind=lunch': _lunch_offering()}, item='kind=tangerines', shape=[])


# --- This way up --------------------------------------------------------------------------------------------------------------------


@makes('white_strip')
def white_strip(k):
    """A strip of white cloth, grey now, knotted round what stands behind it: a trunk (ten sixteenths thick) or a post in the next block, of a wall only the
    knot shows, as if nailed to it. It says: this way up."""
    s = Carved('white_strip', ground=False, dirt=.2)
    grey = Tone('#6f6e65', '#8b8a80', '#a5a397', '#b9b7ab', '#c9c7bc', of='cloth')

    def cloth_(p):
        coat(grey, 'strip', .47, .22, 0)(p)
        p.lift(-step(p.f((1.0, 5, 1.0), 'crease', octaves=2), .6, .82) * .1)
        p.lay('#6d6a50', step(p.f(2.6, 'algae', octaves=3), .55, .85) * .4)
    r, c = 5.45, (8, 24)
    at_ = lambda a, y: (c[0] + r * math.cos(math.radians(a)), y, c[1] + r * math.sin(math.radians(a)))
    turns = (180, 217, 254, 286, 323, 360)
    for i, (a, b) in enumerate(zip(turns, turns[1:])):                  # round the front half of it
        s.face([at_(a, 9.3), at_(b, 9.3), at_(b, 7.4), at_(a, 7.4)], 'ragged', cloth_, both=True, toward=(0, 0, -1), name=f'round {i}')
    s.loft([[(6.9, 7.3, 18.9), (9.1, 7.5, 18.9), (9.0, 9.5, 18.9), (7.0, 9.4, 18.9)], [(6.7, 7.2, 16.4), (9.2, 7.3, 16.4), (9.2, 9.6, 16.4), (6.8, 9.6, 16.4)], [(7.2, 7.7, 15.2), (8.7, 7.7, 15.2), (8.7, 9.1, 15.2), (7.3, 9.1, 15.2)]],
           'ragged', cloth_, (False, True), sharp=(.4, .4), name='knot')

    def tail(torn, key):
        def on(p):
            cloth_(p)
            v = p.y / p.h
            p.lift(-step(np.abs(p.x / p.w - .5 - .1 * np.sin(v * 7)), .12, .03) * .1)
            edge = 1 - torn - .1 * np.abs((p.x / p.w * 2.5) % 1 - .5) - (p.f(1.1, key, 'frayed', octaves=2) - .5) * .12
            p.cut(step(v, edge, edge + .03))
        return on
    for i, (q, torn) in enumerate((([(6.4, 8.6, 15.6), (8.4, 8.4, 15.3), (7.4, 4.3, 14.3), (4.6, 4.5, 14.7)], 0), ([(4.6, 4.5, 14.7), (7.4, 4.3, 14.3), (7.0, -.8, 15.2), (4.3, -.9, 15.5)], .04),
                                   ([(7.7, 8.4, 15.5), (9.7, 8.6, 15.2), (11.4, 4.9, 14.6), (8.8, 4.6, 14.9)], 0), ([(8.8, 4.6, 14.9), (11.4, 4.9, 14.6), (11.9, 1.4, 15.0), (9.4, 1.1, 15.4)], .1))):
        s.face([q[0], q[3], q[2], q[1]], 'ragged', tail(torn, i) if i % 2 else cloth_, both=True, name=f'tail {i}')
    k.prop('white_strip', s, shape=[])
