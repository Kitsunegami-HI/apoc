"""A dairy farm on the plains in the north, some winters after the last milk was fetched: a barn of grey boards, half of them gone, a brick silo under a tin dome,
hay that nobody unrolled, the cows' places with their names over them.

The barn and the silo are seen from far across the snow, so they are calm: long boards and low courses, a few steps of grey and of brick, and what happened to them is form, not
speckle. Nothing green grows here. Snow lies on whatever holds some, as in {@code snow.py}, a shade darker on things than on the ground."""
from __future__ import annotations

import math

import numpy as np

from .. import materials
from ..marks import bolt, glyph
from ..solid import Mat, together
from ..surface import SS, Paint, Tone, seed_of, step
from . import makes, medical
from .barriers import prism
from .facade import Front
from .inn_wood import LAIN
from .nature import Thin, flat, grow, sheet, upright
from .power import ring
from .retail import looks
from .snow import SNOW
from .spring_street import unseen
from .town import SIDES, Face, at, bevel, courses, cube, like, model, tex, tiers, wash

BARN = Tone('#38332e', '#564f48', '#786f66', '#958c81', '#afa79b', of='wood')      # boards that were painted once and have stood in the wind since: silver, a little brown
HEART = Tone('#4d3f33', '#6b5a49', '#8a7762', of='wood')                # where they broke
REDWASH = Tone('#4f3631', '#674840', '#7d5a50', of='paint')             # what is left of the paint
DARK = Tone('#211e1c', '#332f2b', '#48423c', of='wood')                 # behind the boards
WETWOOD = Tone('#2d2925', '#413b34', of='damp')
NAIL = Tone('#2b221d', '#4a372c', of='rust')
RED = Tone('#432a26', '#5d3a34', '#784c44', '#8d6258', of='paint')      # the door had a second coat
TIN = Tone('#3e4244', '#5a5f61', '#767b7b', '#909391', '#a9aaa5', of='zinc')
BROWN = Tone('#33241e', '#4d362c', '#694a3b', '#86644f', of='rust')     # rust on a whole roof: brown, not orange
STRAW = Tone('#514a38', '#716751', '#918669', '#ada283', '#c5bb9c', of='straw')
FILM = {'white': Tone('#8c9290', '#b0b5b2', '#cdd1cd', '#dfe2de', of='plastic'), 'black': Tone('#1b1e1f', '#2a2e2f', '#3c4142', '#555a5a', of='plastic')}


# --- What things are made of -----------------------------------------------------------------------------------------------


def fibre(p: Paint, cell: float, long: float, up: bool, *key, octaves: int = 3) -> np.ndarray:
    """Noise drawn out along the grain: {@code cell} across it, {@code long} times that along."""
    return p.cloud(cell, *key, octaves=octaves, stretch=long) if up else p.cloud(cell * long, *key, octaves=octaves, stretch=1 / long)


def _plank(up: bool, painted: bool = False) -> Paint:
    """One broad piece of the barn's wood, its grain along it; {@code painted}: red once, and still so in places."""
    p = Paint(2, 2, 'farm plank', up)
    u = p.x if up else p.y
    bend = (fibre(p, 20, 3, up, 'bend', octaves=2) - .5) * 6
    p.fill(BARN, np.clip(.56 + np.sin((u + bend) * 1.3) * .05 + (fibre(p, 2.8, 12, up, 'fine') - .5) * .26 + (p.cloud(30, 'broad', octaves=2) - .5) * .16, 0, 1))
    if painted: redden(p, .62, up)
    return p


def redden(p: Paint, much: float, up: bool = True, key: str = 'red') -> None:
    """Red paint, off along the grain first."""
    n = fibre(p, 9, 3.5, up, key, 'coat', octaves=4) + (fibre(p, 2.2, 9, up, key, 'grain', octaves=2) - .5) * .4
    q = np.quantile(n, 1 - much)
    p.lay(RED, step(n, q, q + .05) * .92, np.clip(.56 + (n - q) * .35 + (fibre(p, 3, 5, up, key, 'tone', octaves=2) - .5) * .2, 0, 1), up=.15)


def _tin() -> Paint:
    """Galvanised sheet that has gone brown from its edges."""
    p = Paint(3, 3, 'farm tin').fill(TIN, .55)
    p.lift((p.cloud(26, 'broad', octaves=2) - .5) * .06 + (p.cloud(5, 'dull', octaves=2, stretch=4) - .5) * .05, flat=True)
    p.lay(BROWN, p.patches(.12, 18, 'rust', edge=.2, octaves=4) * .7, .6)
    return p


def _galvanised() -> Paint:
    p = Paint(2, 2, 'farm tube').fill(TIN, .62)
    p.lift((p.cloud(18, 'broad', octaves=2) - .5) * .07, flat=True)
    p.lay(BROWN, p.patches(.13, 14, 'rust', edge=.08, octaves=3) * .85, .55)
    return p


def _straw() -> Paint:
    """Straw pressed together: short stalks over one another, all of them lying more or less the same way."""
    p = Paint(2, 2, 'farm straw').fill(STRAW, .36)
    p.lift((p.cloud(22, 'broad', octaves=2) - .5) * .08, flat=True)
    r = p.rng('stalks')
    for i in range(6):
        some = [(r.random() * p.w, r.random() * p.h, r.normal(0, .34), r.uniform(3, 8)) for _ in range(95)]
        m = p.draw(lambda d, to: [d.line([to(x, y), to(x + math.cos(a) * z, y + math.sin(a) * z)], fill=255, width=round(.95 * SS)) for x, y, a, z in some])
        p.lay(STRAW, m, .3 + .13 * i)
    return p


def _film(of: str) -> Paint:
    """Plastic film, dulled by frost and dust."""
    p = Paint(2, 2, 'farm film', of).fill(FILM[of], .56)
    p.lift((p.cloud(26, 'broad', octaves=2) - .5) * .06 + (p.cloud(7, 'soft', octaves=2, stretch=.6) - .5) * .035, flat=True)
    return p


for _n, _m in {'farmplank': lambda: Mat(lambda: _plank(False), edge=.06, grime=.3, of='wood'), 'farmplank_up': lambda: Mat(lambda: _plank(True), edge=.06, grime=.3, of='wood'),
               'farmred': lambda: Mat(lambda: _plank(False, True), edge=.05, grime=.3, of='wood'), 'farmtin': lambda: Mat(_tin, edge=0, grime=.1, ao=.4, of='zinc'),
               'farmtube': lambda: Mat(_galvanised, edge=.04, grime=.2, ao=.5, of='zinc'), 'farmstraw': lambda: Mat(_straw, edge=0, grime=.2, ao=.6, of='straw'),
               'farmstalks': lambda: Mat(lambda: Paint(1, 1, 'farm stalks').fill(STRAW, .5), edge=0, grime=0, ao=0, of='straw'),
               'farmfilm_white': lambda: Mat(lambda: _film('white'), edge=.03, grime=.3, ao=.6, of='plastic'), 'farmfilm_black': lambda: Mat(lambda: _film('black'), edge=.05, grime=.1, ao=.5, of='plastic')}.items():
    materials.PLAIN.setdefault(_n, _m)


class Thing(medical.Solid):
    """A {@link medical.Solid} that takes flat pieces with any number of corners as well."""
    facet = Front.facet

    def bent(self, q, mat: str, inside, on=None, **kw) -> None:
        """A face of something by its four corners, whichever way round, its front away from a point {@code inside}: in two pieces if they do not lie in one plane, in one if two of
        them are the same."""
        c = [np.array(v, float) for v in q]
        c = [v for i, v in enumerate(c) if np.abs(v - c[i - 1]).max() > 1e-3]
        if len(c) < 3: return
        if sum(np.cross(c[i] - c[0], c[i + 1] - c[0]) for i in range(1, len(c) - 1)) @ (np.mean(c, 0) - inside) < 0: c = c[::-1]
        if len(c) == 4:
            n = np.cross(c[1] - c[0], c[2] - c[0])
            if abs((c[3] - c[0]) @ n) > .02 * max(1e-9, np.linalg.norm(n)):
                for part in ((c[0], c[1], c[2]), (c[0], c[2], c[3])): self.facet(part, mat, on=on, both=False, **kw)
                return
        self.facet(c, mat, on=on, both=False, **kw)


def drawn(s, pts, mat: str, inside, on=None, **kw) -> None:
    """A flat piece with as many corners as it needs, its front away from {@code inside}."""
    c = [np.array(q, float) for q in pts]
    if sum(np.cross(c[i] - c[0], c[i + 1] - c[0]) for i in range(1, len(c) - 1)) @ (np.mean(c, 0) - inside) < 0: c = c[::-1]
    s.facet([tuple(q) for q in c], mat, on=on, both=False, **kw)


def lit(t: float, wide: float = .12):
    """Snow as one face of a heap: it is not darker by the way it faces, but a little bluer the steeper it is."""
    return lambda p: p.lay(LAIN, 1, np.clip(t + (p.cloud(7, 'soft', octaves=2) - .5) * wide, 0, 1))


def lies(much: float, key, cell: float = 8, t: float = .74):
    """Snow in patches on the upper side of something."""
    def on(p: Paint) -> None:
        m = p.patches(much, cell, 'lies', key, edge=.04, octaves=3)
        p.lay(LAIN, m, np.clip(t + (p.cloud(4, 'l', key, octaves=2) - .5) * .2, 0, 1), up=.4)
    return on


def rime(p: Paint, high: float, key='rime', t: float = .52) -> None:
    """Snow frozen to the foot of something, {@code high} texels of it."""
    m = step(p.y + (p.cloud(8, key, octaves=3) - .5) * high * 1.5, p.h - high, p.h - high + 1.2)
    p.lay(LAIN, m * .96, np.clip(t + (p.cloud(3, key, 'lit', octaves=2) - .5) * .25, 0, 1), up=.3)


def all_of(*fns):
    return lambda p: [f(p) for f in fns if f]


# --- The barn's boards -----------------------------------------------------------------------------------------------------

BOARD = 8                                                               # texels: four to a block
GIRT = 20                                                               # behind the boards runs a rail every second block, and there they are nailed: so far down the sheet


def boards(p: Paint, tone_: Tone = BARN, t: float = .56, key: str = 'boards') -> tuple[np.ndarray, np.ndarray]:
    """Upright boards side by side, each its own grey, most of them eight blocks long and some of two pieces; where they shrank one looks into the dark between them.
    Gives how far each texel is into its board, and a number of the board's own."""
    many = p.w // BOARD
    col = np.floor(p.x / BOARD).astype(int) % many
    r = p.rng(key)
    ends = GIRT + 64 * r.integers(0, 4, many)                           # where a board ends and the next goes on
    two = r.random(many) < .3
    piece = np.where(two[col], np.floor((p.y - ends[col]) / 128).astype(int) % 2, 0)
    own, grain, luck = (r.random((2, many))[piece, col] for _ in range(3))
    u = p.x % BOARD
    bend = (p.cloud(34, key, 'bend', octaves=2, stretch=3) - .5) * 7
    ring = np.sin((u + bend + grain * 40) * (1.1 + .7 * luck)) * .5 + np.sin((u + bend * 1.6 + grain * 90) * .7) * .5
    fine = p.cloud(2.6, key, 'fine', octaves=3, stretch=14)
    p.fill(tone_, np.clip(t + (own - .5) * .26 + ring * .05 + (fine - .5) * .22, 0, 1))
    gap = .5 + .9 * (p.cloud(30, key, 'shrunk', octaves=2, stretch=5) > .93)
    v = np.minimum(np.abs(p.x % BOARD - .5), np.abs(p.x % BOARD - BOARD - .5))
    line = step(v, gap + .1, gap - .1)
    p.lift(step(np.abs(u - 1.5), .6, .4) * (1 - line) * .035, flat=True)
    p.joint(line, .17, .9)
    nx = np.arange(many)
    # Split ends where two pieces meet, and the odd long split.
    cuts = [(c * BOARD, ends[c] + 128 * i) for c in nx[two] for i in (0, 1)]
    m = p.draw(lambda d, to: [d.rectangle([*to(x + 1, y), *to(x + BOARD - .01, y + .99)], fill=255) for x, y in cuts])
    lines = [(x + r.uniform(2, 7), y + (1 if r.random() < .5 else 0), r.uniform(4, 17) * (1 if r.random() < .5 else -1)) for x, y in cuts for _ in range(2)]
    lines += [(c * BOARD + r.uniform(2.5, 6.5), r.random() * p.h, r.uniform(14, 44)) for c in r.choice(many, many // 4, replace=False)]
    s = p.draw(lambda d, to: [d.line([to(np.floor(x) + .5, y), to(np.floor(x) + .5, y + n * .6), to(np.floor(x + .4) + .5, y + n)], fill=255, width=round(.9 * SS)) for x, y, n in lines])
    p.joint(np.maximum(m, s * (1 - line)), .11, .6)
    return u, own


def nailed(p: Paint, key: str = 'nails') -> None:
    """Two nails in each board where it crosses a rail; some have wept."""
    r = p.rng(key)
    at_ = [(c * BOARD + x + .5, y + r.integers(-1, 2) + .5) for y in range(GIRT - 6, p.h, 64) for c in range(p.w // BOARD) for x in (2, 6) if r.random() < .5]
    some = [q for q in at_ if r.random() < .22]
    p.lay(NAIL, p.runs(key, xs=[x for x, _ in some], top=[y for _, y in some], length=(5, 16), width=(.9, 1.6)) * .55, .6)
    p.lay(NAIL, p.draw(lambda d, to: [d.rectangle([*to(x - .5, y - .5), *to(x + .49, y + .49)], fill=255) for x, y in at_]) * .6, .2, up=-.3)


def barn_wall() -> Paint:
    p = Paint(8, 8, 'barn')
    u, own = boards(p)
    # The paint held longest in the lee of something: narrow remains down single boards, so faint that one asks oneself whether it was red.
    red = p.cloud(9, 'red', octaves=4, stretch=4.5) - .5 * p.cloud(34, 'red', octaves=2, stretch=2) + (own - .5) * .25 + (p.cloud(2.2, 'red grain', octaves=2, stretch=9) - .5) * .22
    q = np.quantile(red, .93)
    p.lay(REDWASH, step(red, q, q + .05) * step(u, .9, 1.1) * .74, np.clip(.5 + (red - q) * .8, 0, 1))
    wash(p, .8)
    nailed(p)
    return p


def rimmed(p: Paint, top: bool) -> None:
    """The end of a wall. Below, snow was blown and splashed against it and thawed and froze again; above, it is black with rot, and snow hangs over. A good wall ends beside a
    broken one too, and that beside the good one: so both draw one and the same drift from one and the same line, one what lies above it, the other what lies below, and in the middle
    of a wall it is snow that caught there."""
    y = p.y % 32
    j = (np.floor(p.y / 32).astype(int) + (0 if top else 1)) % (p.h // 32)
    far = y if top else 32 - y
    row = lambda c: c[(j[:, 0] * 32 * SS) % p.H]                        # one line of a cloud for each border
    deep = row(p.cloud(19, 'lies', octaves=3))
    wet = row(p.cloud(26, 'wet', octaves=3))
    p.lay(WETWOOD, step(far + (p.cloud(5, 'soaks', octaves=3, stretch=5) - .5) * 10, 5 + 15 * wet, 1) * .42, .7)
    high = np.clip(deep - .5, 0, 1) / .5 * (3.4 if top else 6.4) * (.3 + .7 * step(np.minimum(p.x % 32, 32 - p.x % 32), 0, 6)) + (p.cloud(3, 'ragged', octaves=2) - .5) * 1.8 - .3
    m = step(far, high + .25, high - .25)
    dust = step(far, high * 1.9 + 1.8, high * 1.9 - 1) * (p.cloud(1.6, 'dust', octaves=1) > .62) * (high > .4)
    p.lay(LAIN, dust * .5, .35)
    p.lift(-np.clip(p.shift(m, 0, 1) - m, 0, 1) * (y >= 1) * .05, flat=True)
    p.lay(LAIN, m, np.clip(.66 + (p.cloud(4, 'lit', octaves=2) - .5) * .25 - step(far, 3, 0) * (.0 if top else .12), 0, 1), up=.4)


def snowed_on(p: Paint, much: float, cell: float = 26) -> None:
    """The top of a wall: snow, and between it what it lies on."""
    n = p.cloud(cell, 'lies', octaves=4)
    q = np.quantile(n, 1 - much)
    m = step(n, q - .015, q + .015)
    p.lift(-np.clip(p.shift(m, .6, .9) - m, 0, 1) * .08, flat=True)
    p.lay(SNOW, m, np.clip(.72 + (p.cloud(9, 'soft', octaves=3) - .5) * .22, 0, 1), up=.5)


def plate_top() -> Paint:
    """The board that lies along the top of the wall."""
    p = Paint(8, 8, 'barn', 'up')
    p.fill(BARN, np.clip(.42 + (fibre(p, 3, 9, False, 'grain') - .5) * .4 + (p.cloud(40, 'broad', octaves=2) - .5) * .2, 0, 1))
    snowed_on(p, .82)
    return p


def plate_under() -> Paint:
    """The beam that a hole in the wall ends in, from below."""
    p = Paint(4, 4, 'barn', 'down')
    p.fill(BARN, np.clip(.36 + (fibre(p, 3, 9, False, 'grain') - .5) * .36 + (p.cloud(30, 'broad', octaves=2) - .5) * .2, 0, 1))
    p.joint(np.maximum(step(np.abs(p.y % 16 - .5), .9, .5), step(np.abs(p.x % 64 - .5), .9, .5) * (np.floor(p.y / 16) % 2 > 0)), .13, .7)
    return p


@makes('barn_boards')
def barn_boards(k):
    """The barn's wall: upright boards gone silver, here and there a breath of the red they had."""
    side = barn_wall()
    top, foot, only = like(side), like(side), like(side)
    rimmed(top, True), rimmed(foot, False), rimmed(only, True), rimmed(only, False), unseen(top, side, 31), unseen(foot, side, 0)
    textures = {'side': tex(k, 'barn_boards', side), 'top': tex(k, 'barn_boards_top', top), 'foot': tex(k, 'barn_boards_foot', foot), 'only': tex(k, 'barn_boards_only', only), 'cap': tex(k, 'barn_boards_up', plate_top()), 'under': tex(k, 'barn_boards_down', plate_under())}
    body = [{'when': ends, 'elements': [cube({f: f'#{look}' for f in SIDES})]} for look, ends in ENDS]
    model(k, 'barn_boards', textures, {**{n: (8, 8) for n in ('side', 'top', 'foot', 'only', 'cap')}, 'under': (4, 4)}, [cube({'up': '#cap', 'down': '#under'})], parts=body)
    k.state('barn_boards', {'': 'barn_boards'}, False)
    k.show('barn_boards', *[('barn_boards', x, y, z) for x in range(5) for y in range(4) for z in range(3) if z == 0 or x == 0])


#: Which sheet a block of the wall shows, by whether it goes on above and below.
ENDS = (('side', {'up': True, 'down': True}), ('top', {'up': False, 'down': True}), ('foot', {'up': True, 'down': False}), ('only', {'up': False, 'down': False}))
THICK = 1.1                                                             # a board, in sixteenths
RAIL = (5.6, 7.8)                                                       # and the rail behind it, in every second block
#: Which of the four boards of a block are off, by where it stands: of five blocks in a row no two are alike, and those of the back are not those of the front, but one looks through
#: somewhere. For each: how much of it is left above and below, if the hole ends there.
OFF = (({1: (2.4, 4.6), 2: (4.4, 2.0)}, {2: (3.0, 5.2)}), ({3: (5.6, 1.6)}, {0: (2.0, 3.4), 3: (3.2, 2.2)}), ({0: (1.8, 2.6), 1: (3.6, 6.0)}, {1: (5.0, 1.8)}),
       ({2: (3.0, 2.8)}, {1: (2.2, 4.4), 2: (4.8, 1.8)}), ({0: (4.2, 1.8), 3: (2.0, 5.0)}, {0: (2.6, 2.4), 3: (4.2, 3.6)}))
TORN = ((.0, .9, -.8, .4), (.7, -.9, .5, -.4), (-.5, .6, 1.1, -.7), (.3, -.7, -.2, 1.0))      # how the end of a board broke, across it


def skin(f: str, n: int) -> list[tuple]:
    """One side of the broken wall in the {@code n}th block of five: (face, when it shows), with boards off. Those at the block's edge are off only where the next block is broken as
    well, or one would look at the end of the sound wall."""
    along, sign = (0 if f in ('north', 'south') else 2), (-1 if f in ('north', 'west') else 1)
    first, last = ('west', 'east') if along == 0 else ('north', 'south')
    off = OFF[n][sign > 0]
    out = []

    def P(a, y, d):
        """A point of it: along the wall, up, and so far in from its face."""
        q = [0, y, 0]
        q[along], q[2 - along] = a, d if sign < 0 else 16 - d
        return tuple(q)
    normal = [0, 0, 0]
    normal[2 - along] = sign
    way = lambda s: tuple(s if i == along else 0 for i in range(3))
    put = lambda pts, look, o, **when: out.append((Face([P(*q) for q in pts], look, o, f), {f: False, **when}))

    def board(pts, **when) -> None:
        """A piece of a board: its outside on the sound wall's sheet, whichever of them that shows here, and what one sees of it from within."""
        for look, ends in ENDS:
            if all(ends[k_] == v for k_, v in when.items() if k_ in ends): put([(*q, 0) for q in pts], look, normal, **{**when, **ends})
        put([(*q, THICK) for q in pts], 'in', [-c for c in normal], **when)
    narrow = lambda c, y0, y1, s, **when: put([(c, y0, 0), (c, y1, 0), (c, y1, THICK), (c, y0, THICK)], 'raw', way(s), **when)
    whole = lambda i, j, **when: board([(4 * i, 0), (4 * j, 0), (4 * j, 16), (4 * i, 16)], **when)
    gone, kept = {0: {first: True}, 3: {last: True}}, {0: {first: False}, 3: {last: False}}      # when such a board is off, and when not
    for c, s, i in ((0, -1, 0), (16, 1, 3)):                            # its end, for the next block may have a hole there, or turn the corner
        if i not in off: narrow(c, 0, 16, s, **gone[i])
    start = None                                                        # sound boards beside each other are one face
    for i in range(5):
        if i < 4 and i not in off:
            start = i if start is None else start
        elif start is not None:
            whole(start, i)
            start = None
    for i, long in off.items():
        a, b = 4 * i, 4 * i + 4
        if i in kept: whole(i, i + 1, **kept[i])
        for c, s, j in ((a, 1, i - 1), (b, -1, i + 1)):                 # the narrow sides of the boards beside the hole; of this one where it is there and the next is not
            if not 0 <= j < 4: continue
            if j not in off: narrow(c, 0, 16, s, **gone.get(i, {}))
            elif i in kept and j not in kept: narrow(c, 0, 16, -s, **kept[i])
        for up in (True, False):                                        # what is left of it above and below, where the hole does not go on
            when = {**gone.get(i, {}), 'up' if up else 'down': False}
            y = lambda v: 16 - v if up else v
            h = [long[not up] + d for d in TORN[(i + 2 * n + 3 * up + (sign > 0)) % 4]]
            for c, s, v in ((a, -1, h[0]), (b, 1, h[3])): narrow(c, *sorted((y(0), y(v))), s, **when)      # the stump beside it may be shorter
            xs = (a, a + 1.4, a + 2.7, b)
            for (x0, h0), (x1, h1) in zip(zip(xs, h), zip(xs[1:], h[1:])):
                board([(x0, y(0)), (x1, y(0)), (x1, y(h1)), (x0, y(h0))], **when)
                o = [0, 0, 0]
                o[along], o[1] = h0 - h1, x0 - x1 if up else x1 - x0
                put([(x0, y(h0), 0), (x1, y(h1), 0), (x1, y(h1), THICK), (x0, y(h0), THICK)], 'raw', o, **when)
    return out


def loose_board(f: str, x: float, turn: float, long: float, column: int) -> list[Face]:
    """A board that hangs before the hole by its last nail. Its picture is a texture of its own, for it hangs aslant."""
    c, s = math.cos(math.radians(turn)), math.sin(math.radians(turn))
    along, sign = (0 if f in ('north', 'south') else 2), (-1 if f in ('north', 'west') else 1)
    lo, hi, nail = -long, 1.4, 14.4
    out = []

    def P(a, b, d, u, v):
        q = [0, nail + a * s + b * c, 0]
        q[along] = x + a * c - b * s
        q[2 - along] = (-d) if sign < 0 else 16 + d
        return (*q, u, v)
    normal, side, up = [0, 0, 0], [0, 0, 0], [0, 0, 0]
    normal[2 - along] = sign
    side[along], side[1] = c, s
    up[along], up[1] = -s, c
    neg = lambda v: [-w for w in v]
    U, w = column * 4.0, 1.9
    far, near = .95, .12
    V = lambda b: (hi - b)                                              # sixteenths of the picture
    ragged = (lo + 1.1, lo - .5, lo + .6)
    xs = (-w, -.3, w)
    for (a0, b0), (a1, b1) in zip(zip(xs, ragged), zip(xs[1:], ragged[1:])):
        for d, n_ in ((far, normal), (near, neg(normal))):
            out.append(Face([P(a0, hi, d, U + a0 + 2, 0), P(a1, hi, d, U + a1 + 2, 0), P(a1, b1, d, U + a1 + 2, V(b1)), P(a0, b0, d, U + a0 + 2, V(b0))], 'loose', n_, f))
        out.append(Face([P(a0, b0, near, 12, 2), P(a1, b1, near, 14, 2), P(a1, b1, far, 14, 3), P(a0, b0, far, 12, 3)], 'loose', [-q + (b1 - b0) / (a1 - a0) * r for q, r in zip(up, side)], f))
    for a, o, e in ((-w, neg(side), ragged[0]), (w, side, ragged[2])):
        out.append(Face([P(a, hi, near, 12, 0), P(a, hi, far, 13, 0), P(a, e, far, 13, V(e)), P(a, e, near, 12, V(e))], 'loose', o, f))
    out.append(Face([P(-w, hi, near, 14, 0), P(w, hi, near, 14, 4), P(w, hi, far, 15, 4), P(-w, hi, far, 15, 0)], 'loose', up, f))
    return out


def loose_sheet() -> Paint:
    """Three boards, faces up, and beside them their narrow sides."""
    p = Paint(1, 1, 'barn loose')
    boards(p, t=.44)
    p.lay(HEART, step(p.x, 23.9, 24.1), np.clip(.4 + (p.cloud(2, 'edge', octaves=2, stretch=8) - .5) * .7, 0, 1))
    p.lay(NAIL, np.maximum.reduce([p.box(x, 2, x + 1, 3) for x in (4, 12, 20)]), .2)
    return p


@makes('barn_boards_gaps')
def barn_boards_gaps(k):
    """The same wall with boards gone. It is two skins of board with the dark between them, and a rail behind each. What it shows of its boards is the sound wall's own sheet, so that
    the one goes on into the other; in a stack a hole goes on from block to block and ends in stumps above and below."""
    inside = Paint(8, 8, 'barn', 'in')
    boards(inside, DARK, .62, 'inside')
    raw = Paint(2, 2, 'barn', 'raw').fill(HEART, .5)
    raw.lift((raw.cloud(2, 'grain', octaves=2, stretch=5) - .5) * .14 + (raw.cloud(9, 'broad', octaves=2) - .5) * .08)
    textures = {'side': at(k, 'barn_boards'), 'top': at(k, 'barn_boards_top'), 'foot': at(k, 'barn_boards_foot'), 'only': at(k, 'barn_boards_only'), 'cap': at(k, 'barn_boards_up'), 'under': at(k, 'barn_boards_down'),
                'in': tex(k, 'barn_boards_in', inside), 'raw': tex(k, 'barn_boards_raw', raw), 'loose': tex(k, 'barn_boards_loose', loose_sheet())}
    sheets = {'side': (8, 8), 'top': (8, 8), 'foot': (8, 8), 'only': (8, 8), 'cap': (8, 8), 'under': (4, 4), 'in': (8, 8), 'raw': (2, 2)}
    parts: dict[str, dict] = {}

    def add(faces, when: dict, every: tuple | None = None) -> None:
        key = repr((sorted(when.items()), every))
        part = parts.setdefault(key, {'when': dict(when), **({'every': list(every)} if every else {}), 'quads': []})
        for face in faces if isinstance(faces, list) else [faces]: part['quads'] += face.quads()
    for f in SIDES:
        axis = 'x' if f in ('north', 'south') else 'z'
        for n in range(5):
            for face, when in skin(f, n): add(face, when, (axis, 5, n))
        for n, x, turn, long, column in ((0, 9.4, 17, 11.5, 0), (3, 10.2, -13, 9.0, 1)) if f in ('north', 'west') else ((2, 6.0, -19, 10.5, 2),):
            add(loose_board(f, x, turn, long, column), {f: False, 'up': False}, (axis, 5, n))
        # The rail behind the boards.
        along, sign = (0 if axis == 'x' else 2), (-1 if f in ('north', 'west') else 1)
        y0, y1 = (RAIL[0], RAIL[1]) if axis == 'x' else (RAIL[0] + .3, RAIL[1] - .3)

        def P(a, y, d):
            q = [0, y, 0]
            q[along], q[2 - along] = a, d if sign < 0 else 16 - d
            return tuple(q)
        o = [0, 0, 0]
        o[2 - along] = sign
        a, b = THICK, THICK + 1.7
        rail = [Face([P(0, y0, a), P(16, y0, a), P(16, y1, a), P(0, y1, a)], 'raw', o, f), Face([P(0, y0, b), P(16, y0, b), P(16, y1, b), P(0, y1, b)], 'in', [-c for c in o], f),
                Face([P(0, y1, a), P(16, y1, a), P(16, y1, b), P(0, y1, b)], 'cap', (0, 1, 0), f), Face([P(0, y0, a), P(16, y0, a), P(16, y0, b), P(0, y0, b)], 'in', (0, -1, 0), f)]
        add(rail, {f: False}, ('y', 2, 0))
    flat = lambda y, look, up, cull: Face([(0, y, 0), (16, y, 0), (16, y, 16), (0, y, 16)], look, (0, 1 if up else -1, 0), cull)
    add([flat(16, 'cap', True, 'up'), flat(15.3, 'in', False, 'up')], {'up': False})
    add([flat(0, 'under', False, 'down'), flat(.7, 'cap', True, 'down')], {'down': False})
    model(k, 'barn_boards_gaps', textures, sheets, parts=list(parts.values()))
    k.state('barn_boards_gaps', {'': 'barn_boards_gaps'}, False)
    gone = {(1, 1), (3, 2), (4, 2), (5, 2), (4, 3), (5, 3), (7, 0), (7, 1), (7, 2)}
    k.show('barn_boards_gaps', *[('barn_boards_gaps' if (x, y) in gone else 'barn_boards', x, y, 0) for x in range(9) for y in range(5)])


# --- The silo --------------------------------------------------------------------------------------------------------------

BRICK = Tone('#472f2a', '#5f423b', '#79564d', '#8f6d63', '#a48579', of='stone')
MORTAR = Tone('#55504a', '#77716a', '#969087', of='concrete')
CHALK = Tone('#8f8781', '#aaa39c', '#c2bdb6', of='plaster')             # limewash, once a year as long as there was milk
HOOP = Tone('#2f2420', '#473229', '#63483a', '#7d6250', of='rust')
HOOPED = 4                                                              # in which row of the sheet, from above, the hoop lies: the blocks whose height is 3, 11, 19 ... below the next eight


def silo_wall() -> Paint:
    """Small bricks, thirty-two courses to four blocks, weathered; an iron hoop round all of it every eight blocks."""
    p = Paint(8, 8, 'silo')
    w, h = 8, 4
    row, col, own, _, _ = courses(p, w, h)
    kind = p.rng('kind').random((round(p.h / h), round(p.w / w)))[row % round(p.h / h), col]
    p.fill(BRICK, np.clip(.53 + (own - .5) * .17 - .16 * (kind > .97) + (p.cloud(4, 'burnt', octaves=3) - .5) * .12, 0, 1))
    j = bevel(p, w, h, .5, .9, .022, .02)
    p.lay(MORTAR, j * .62, np.clip(.30 + (p.cloud(12, 'mortar', octaves=3) - .5) * .5, 0, 1)).raise_(-j * .17)
    p.lift((p.cloud(80, 'broad', octaves=2) - .5) * .05 + (p.cloud(26, 'mid', octaves=3) - .5) * .05, flat=True)
    # What is left of the limewash lies on the faces of the bricks, thin, and thinner downwards; frost along the joints.
    n = p.cloud(30, 'lime', octaves=5, rough=.6, stretch=1.7) + (own - .5) * .22
    q = np.quantile(n, .86)
    p.lay(CHALK, step(n, q - .02, q + .10) * (1 - j * .6) * .5, .5)
    f = p.cloud(22, 'frost', octaves=4)
    p.lay(LAIN, step(f, .66, .9) * j * step(p.cloud(2, 'frost', octaves=1), .3, .5) * .5, .2)
    y0 = HOOPED * 32 + 14
    y = p.y - y0
    band = step(np.abs(y - 1.5), 1.55, 1.45)
    p.lay('#4a352c', p.runs('wept', count=34, top=y0 + 3, length=(8, 40), width=(1, 3)) * .5, of='rust')
    p.lift(-step(y, 2.9, 3.1) * step(y, 4.6, 4.0) * .12, flat=True)
    p.lay(HOOP, band, np.clip(.62 - y * .14 + (p.cloud(9, 'iron', octaves=3, stretch=.3) - .5) * .5, 0, 1), up=.6)
    for x in (20, 148):                                                 # where its ends are drawn together
        m = p.box(x, y0 - 2, x + 9, y0 + 5, .1)
        p.lift(-np.clip(p.shift(m, 0, 1) - m, 0, 1) * .12, flat=True)
        p.lay(HOOP, m, np.clip(.6 - y * .06, 0, 1), up=.9)
        p.lay(HOOP, np.maximum(p.box(x + 1, y0, x + 3, y0 + 3, .1), p.box(x + 6, y0, x + 8, y0 + 3, .1)), .05)
    return p


@makes('silo_brick')
def silo_brick(k):
    """The silo's wall: weathered brick, laid by where it stands in the world, so that the hoops run round at one height."""
    side = silo_wall()
    top, foot = like(side), like(side)
    for q, up in ((top, True), (foot, False)): rimmed(q, up), unseen(q, side, 31 if up else 0)
    cap = Paint(8, 8, 'silo', 'up').fill(MORTAR, .45)
    cap.lift((cap.cloud(5, 'grit', octaves=3) - .5) * .12)
    snowed_on(cap, .74)
    textures = {'side': tex(k, 'silo_brick', side), 'top': tex(k, 'silo_brick_top', top), 'foot': tex(k, 'silo_brick_foot', foot), 'cap': tex(k, 'silo_brick_up', cap), 'under': at(k, 'town_wall_under')}
    model(k, 'silo_brick', textures, {'side': (8, 8), 'top': (8, 8), 'foot': (8, 8), 'cap': (8, 8), 'under': (4, 4)}, [cube({'up': '#cap', 'down': '#under'})], parts=tiers())
    k.state('silo_brick', {'': 'silo_brick'}, False)
    k.show('silo_brick', *[('silo_brick', x, y, z) for x, z in ring_cells() for y in range(6)])


def ring_cells() -> list[tuple[int, int]]:
    """The silo's wall seen from above: seven across, its corners cut off."""
    rows = {0: 3, 1: 5, 2: 7, 3: 7, 4: 7, 5: 5, 6: 3}
    has = lambda x, z: z in rows and abs(x - 3) <= rows[z] // 2
    return [(x, z) for z in range(7) for x in range(7) if has(x, z) and not all(has(x + a, z + b) for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)))]


# --- The barn's door -------------------------------------------------------------------------------------------------------

LEAF = 13.0, 14.2                                                       # front and back of its boards: near the back of the block, so that it stands before a wall, and in a hole of one as well


def door_boards(key: str, x0: float, back: bool = False):
    """Boards as those of the wall, that kept more of their paint: they were painted once more, or hung in the lee."""
    def on(p: Paint) -> None:
        sheet = Paint(2, 2, 'barn door', back)
        boards(sheet, t=.5)
        if not back: redden(sheet, .56)
        q = sheet.crop(x0 * 2, 0, p.w, p.h, 'barn door', key)
        p.lab, p.alpha = q.lab, q.alpha
        p.lift((p.cloud(60, 'broad', octaves=2) - .5) * .05, flat=True)
        for y in (4, 60, p.h - 8):
            for x in np.arange(2.5, p.w, 4): p.lift(-p.box(x, y, x + 1, y + 1, .1) * .12 * (int(x + y) % 3 > 0))
        p.lay(WETWOOD, step(p.y + (p.cloud(7, 'wet', octaves=3) - .5) * 18, p.h - 20, p.h) * .45, .7)
    return on


def bank(s, path: list[tuple], profile, name: str = 'bank') -> None:
    """Snow heaped along something: {@code path} says how high it lies, (x, height), {@code profile} its cross-section as (z, part of that height) from the front to the back."""
    for i, ((x0, h0), (x1, h1)) in enumerate(zip(path, path[1:])):
        for j, ((za, a), (zb, b)) in enumerate(zip(profile, profile[1:])):
            at_ = lambda x, h, z, f: (x, h * f, z) if h else (x, 0, 12.0)     # it ends in a point
            q = [at_(x1, h1, zb, b), at_(x1, h1, za, a), at_(x0, h0, za, a), at_(x0, h0, zb, b)]
            steep = abs(b - a) * max(h0, h1) / max(.1, abs(zb - za))
            s.bent(q, 'innsnow', ((x0 + x1) / 2, -9, (profile[0][0] + profile[-1][0]) / 2), on=lit(float(np.clip(.82 - .22 * steep, .46, .8))), shade=False, name=f'{name} {i} {j}')


def barn_leaf(variant: int):
    s = Thing(f'barn_door_{variant}', ground=False)
    a, b = LEAF
    x0, x1, lo, hi = .4, 47.6, 1.0, 58.6
    if not variant:
        s.box((x0, lo, a), (x1, hi, b), 'farmplank_up', on={'north': door_boards('front', x0), 'south': door_boards('back', x0, True)}, name='boards')
    else:                                                               # two boards are out, one of them all the way, of the other the upper half hangs on
        s.box((x0, lo, a), (16, hi, b), 'farmplank_up', on={'north': door_boards('front', 32), 'south': door_boards('back', x0, True)}, name='boards w')
        s.box((24, lo, a), (x1, hi, b), 'farmplank_up', on={'north': door_boards('front', x0), 'south': door_boards('back', 24, True)}, name='boards e')
        torn = [(16, hi), (16, 35.2), (17.3, 33.0), (18.6, 36.4), (20, 34.6), (20, hi)]
        for z, way in ((a, -1), (b, 1)):
            for (xa, ya), (xb, yb) in zip(torn[1:4], torn[2:5]):
                s.facet([(xa, hi, z), (xa, ya, z), (xb, yb, z), (xb, hi, z)][::way], 'farmplank_up', on=(lambda p: redden(p, .6)) if way < 0 else None, both=False, name=f'half a board {way}')
        for (xa, ya), (xb, yb) in zip(torn[1:4], torn[2:5]): s.facet([(xa, ya, b), (xa, ya, a), (xb, yb, a), (xb, yb, b)], 'farmplank_up', on=lambda p: p.lay(HEART, 1, .5), both=False, name='break')
        s.facet([(20, hi, b), (20, 34.6, b), (20, 34.6, a), (20, hi, a)], 'farmplank_up', both=False, name='its side')
        drawn(s, [(16, hi, a), (20, hi, a), (20, hi, b), (16, hi, b)], 'farmplank_up', (18, 0, a), name='its top')
    # What holds the boards: rails across, uprights at the ends, a Z between.
    f = a - 1.1
    grey = lambda much: {'up': lies(much, ('ledge', variant)), 'north': lambda p: redden(p, .16, False, 'rail')}
    for n, (y0, y1) in enumerate(((2.6, 7.2), (27.6, 32.0), (52.6, 57.2))): s.box((x0, y0, f), (x1, y1, a), 'farmplank', on=grey((.75, .7, .4)[n]), keep=variant == 1, name=f'rail {n}')
    for n, (y0, y1) in enumerate(((7.2, 27.6), (32.0, 52.6))):
        for u0, u1 in ((x0, x0 + 4.2), (x1 - 4.2, x1)): s.box((u0, y0, f + .06), (u1, y1, a), 'farmplank_up', skip=('up', 'down'), name='stile')
        # One leg of the Z: a slanting board, cut square to the rails.
        w, z = 3.5, f + .2
        p0, p1 = ((x1 - 4.2, y0), (x0 + 4.2, y1)) if n == 0 else ((x0 + 4.2, y0), (x1 - 4.2, y1))
        q = [(p0[0] - w, p0[1]), (p0[0] + w, p0[1]), (p1[0] + w, p1[1]), (p1[0] - w, p1[1])]
        q = [(min(x1 - 4.2, max(x0 + 4.2, x)), y) for x, y in q]
        s.facet([(x, y, z) for x, y in q][::-1], 'farmplank', on=lambda p: redden(p, .16, False, 'brace'), both=False, name=f'brace {n}')
        if variant:
            s.facet([(x, y, a) for x, y in q], 'farmplank', both=False, name='brace back')
            s.patches[-1].keep = True
        for (xa, ya), (xb, yb), o in ((q[1], q[2], 1), (q[3], q[0], -1)):
            drawn(s, [(xa, ya, a), (xa, ya, z), (xb, yb, z), (xb, yb, a)], 'farmplank', (*np.mean(q, 0), (a + z) / 2), on=lies(.5, 'brace') if (o > 0) == (n == 0) else None, name='brace edge')
    # The iron: a rail along the top, two straps with wheels that ran on it, a handle worn by hands.
    s.box((0, 60.0, 13.2), (48, 62.2, 14.6), 'browned', on={'up': lies(.7, 'iron')}, name='track')
    for x in (3.4, 24, 44.6): s.box((x - 1, 60.6, 14.6), (x + 1, 61.8, 16), 'browned', skip=('north', 'south'), name='held')
    for x in (9.6, 38.4):
        s.box((x - 1.1, 50.4, 11.0), (x + 1.1, 59.4, 11.9), 'browned', on={'north': lambda p: [bolt(p, p.w / 2, y, 1.0) for y in (3, 9, 15)]}, name='strap')
        s.cyl('z', (x, 61.0), 2.5, 11.5, 13.0, 'browned', sides=8, name='wheel')
        s.box((x - .8, 59.4, 11.1), (x + .8, 61.6, 11.6), 'browned', skip=('down',), name='fork')
    s.box((43.9, 22.6, 10.6), (44.7, 37.0, 11.3), 'browned', name='handle')
    for y in (23.4, 35.2): s.box((43.9, y, 11.3), (44.7, y + 1, 12.0), 'browned', skip=('north', 'south'), name='handle foot')
    s.box((0, 62.2, 12.9), (48, 62.9, 14.8), 'innsnow', skip=('down',), on=lit(.7), name='snow') if not variant else None
    heights = ((0, 0), (5, 3.4), (15, 5.0), (23, 3.8), (33, 6.4), (43, 4.4), (48, 0)) if not variant else ((0, 0), (6, 5.2), (17, 7.2), (25, 5.2), (36, 3.4), (48, 0))
    bank(s, heights, ((3.0, 0), (5.6, .42), (9.0, .74), (12.4, 1.0), (14.6, .6), (15.9, 0)))
    return s


@makes('barn_door')
def barn_door(k):
    """The barn's sliding door, three blocks by four: boards on a Z, hung from an iron rail, snow frozen to its foot. 1 has lost two of its boards. It hangs near the back of the block:
    in the hole of a wall it shuts that, before a wall it stands open."""
    k.big('barn_door', (3, 4, 1), None, states={f'variant={v}': barn_leaf(v) for v in (0, 1)},
          shape={'': [(0, 0, 12, 48, 63, 15)], 'variant=1': [(0, 0, 12, 16, 63, 15), (16, 0, 12, 24, 8, 15), (16, 34, 12, 24, 63, 15), (24, 0, 12, 48, 63, 15)]})


# --- The silo's dome -------------------------------------------------------------------------------------------------------

ROUND, MID = 16, 56.0                                                   # sheets round it; its middle, in sixteenths: it is seven blocks across
SLOPE = ((63.4, -1.4), (63.2, 3.2), (57.2, 14.6), (46.6, 26.2), (30.6, 36.0), (9.0, 42.6))     # how far out and how high its seams are bent, from the eave to the top
ribs_at = lambda i: math.radians(360 * (i + .5) / ROUND + 180)          # the first ones are at the front


def on_dome(i: float, r: float, y: float) -> np.ndarray:
    a = ribs_at(i)
    return np.array((MID + r * math.cos(a), y, MID + r * math.sin(a)))


def along_rib(t: float, out: float = 0) -> tuple[float, float]:
    """(How far from the middle, how high) a point of a seam is, {@code t} bends up from the eave, {@code out} before the tin."""
    n = min(int(t), len(SLOPE) - 2)
    (r0, y0), (r1, y1) = SLOPE[n], SLOPE[n + 1]
    long = math.hypot(r1 - r0, y1 - y0)
    return r0 + (r1 - r0) * (t - n) + out * (y1 - y0) / long, y0 + (y1 - y0) * (t - n) + out * (r0 - r1) / long


def sheeted(i: int, n: int, inside: bool = False):
    """A sheet of the dome: a seam folded up along each side, lapped over the one below, brown from there."""
    def on(p: Paint) -> None:
        own = np.random.default_rng([i, n, 5]).random(2)
        if inside:
            p.lift(-.15, flat=True)
            return
        p.lift((own[0] - .5) * .08, flat=True)
        y = p.y / p.h                                                   # rust begins under the lap and at the foot, and rain draws it down; the odd sheet is brown all over
        streaks = p.cloud(4.5, 'streaks', octaves=3, stretch=9)
        way = own[1]
        much = .15 + .75 * (1 - y) * streaks + .55 * step(y, .7, 1.05) + (.55 if way > .74 else 0) - (.25 if way < .3 else 0)
        m = step(much + (p.cloud(9, 'edge', octaves=3, stretch=2) - .5) * .3, .50, .62)
        p.lay(BROWN, m * .9, np.clip(.52 + (streaks - .5) * .5 + (p.cloud(14, 't', octaves=2) - .5) * .3, 0, 1))
        p.lift(-p.box(-9, p.h - 1, p.w + 9, p.h + 1, .1) * .14, flat=True)
        p.lift(p.box(-9, -1, p.w + 9, 1, .1) * .05, flat=True)
    return on


def seamed(i: int):
    return lambda p: (p.lay(BROWN, step(p.cloud(9, 'seam', i, octaves=2), .5, .6) * .8, .5), p.lift(.04, flat=True))


GONE = {(i, n) for n, some in ((1, (2, 3, 4, 5, 11)), (2, (1, 2, 3, 4, 5, 6, 10, 11)), (3, (1, 2, 3, 4, 5, 6)), (4, (2, 3, 4, 5))) for i in some}      # which sheets the wind took, by their place round it and up
HALF = {(6, 1): 0, (7, 2): 0, (0, 2): 1, (1, 4): 1, (7, 3): 0}           # and of which a corner is torn off: the one on their left or right as one looks at them


def dome(look: int):
    """0 whole, 1 with sheets gone, both under snow; 2 and 3 the same without it."""
    s = Thing(f'silo_dome_{look}', ground=False)
    variant, snowed = look % 2, look < 2
    gone, half = (GONE, HALF) if variant else (set(), {})
    for n in range(len(SLOPE) - 1):
        for i in range(ROUND):
            if (i, n) in gone: continue
            (r0, y0), (r1, y1) = SLOPE[n], SLOPE[n + 1]
            q = [on_dome(i, r1, y1), on_dome(i + 1, r1, y1), on_dome(i + 1, r0, y0), on_dome(i, r0, y0)]       # as one looks at it, from the upper right on: i is at the right
            if (i, n) in half:                                          # what is left of it, bitten off across
                at_ = lambda a, b: (q[1] * (1 - a) + q[0] * a) * (1 - b) + (q[2] * (1 - a) + q[3] * a) * b      # a: from left to right, b: down
                left = [(0, .55), (.3, .42), (.52, .1), (.6, 0), (1, 0), (1, 1), (0, 1)] if half[i, n] == 0 else [(0, 0), (.36, 0), (.5, .2), (.72, .38), (1, .62), (1, 1), (0, 1)]
                pts = [at_(a, b) for a, b in left]
                for part in ((pts[0], pts[1], pts[5], pts[6]), (pts[1], pts[2], pts[4], pts[5]), (pts[2], pts[3], pts[4])) if half[i, n] == 0 else ((pts[0], pts[1], pts[2], pts[6]), (pts[2], pts[3], pts[5], pts[6]), (pts[3], pts[4], pts[5])):
                    s.facet(list(part)[::-1], 'farmtin', on=sheeted(i, n), both=False, name=f'torn {i} {n}')
                    s.facet(list(part), 'farmtin', on=sheeted(i, n, True), both=False, detail=.35, name=f'torn {i} {n} in')
                continue
            s.facet([tuple(c) for c in q], 'farmtin', on=sheeted(i, n), both=False, name=f'sheet {i} {n}')
            s.facet([tuple(c) for c in q[::-1]], 'farmtin', on=sheeted(i, n, True), both=False, detail=.35, name=f'sheet {i} {n} in')
    # The seams stand up between two sheets; where both are gone there is the bare rib under them.
    for i in range(ROUND):
        for n in range(1, len(SLOPE) - 1):
            if (i, n) in gone and ((i - 1) % ROUND, n) in gone: continue
            a, b = along_rib(n + (.02 if n == 1 else 0), -.3), along_rib(n + .999, -.3)      # through the tin a little, for that has no thickness and light would come in between two sheets
            c, d = along_rib(n + (.02 if n == 1 else 0), 1.1), along_rib(n + .999, 1.1)
            s.facet([on_dome(i, *v) for v in (a, b, d, c)], 'farmtin', on=seamed(i), detail=.5, shade=False, name=f'seam {i} {n}')
    if variant:
        for i in (1, 2, 3, 4, 5, 6, 7, 10, 11, 12):
            t0, t1 = (1, 5) if i in (2, 3, 4, 5, 6) else (2, 4) if i in (1, 7) else (1, 3)
            s.tube([on_dome(i, *along_rib(t, -.9)) for t in range(t0, t1 + 1)], 1.0, 'browned', sides=4)
        for n, some in ((2, (1, 2, 3, 4, 5, 6, 10, 11)), (3, (1, 2, 3, 4, 5, 6)), (4, (1, 2, 3, 4, 5, 6))):
            for i in some: s.tube([on_dome(i, *along_rib(n, -1.2)), on_dome(i + 1, *along_rib(n, -1.2))], .7, 'browned', sides=3, ends=False)
        # One sheet holds by its lower edge and hangs down before the bricks.
        i = 4
        w = [(1, 3.4, 63.6), (0, 3.4, 63.6), (.03, -4.0, 67.0), (.97, -4.6, 66.6)], [(.97, -4.6, 66.6), (.03, -4.0, 67.0), (.16, -13.6, 65.2), (.8, -11.4, 65.6)]
        for m, part in enumerate(w): s.facet([on_dome(i + f, r, y) for f, y, r in part], 'farmtin', on=sheeted(i, 7 + m), name=f'hangs {m}')
    if snowed: snow_on_dome(s, (3.4, 3.7, 3.1, 2.5, 1.7, 1.4, 1.9, 2.8, 2.4, 2.9, 3.3, 2.7, 2.2, 1.6, 1.9, 2.6) if not variant else (0, 0, 0, 0, 0, 0, 0, 0, 0, 2.4, 0, 0, 0, 2.2, 3.0, 1.9))
    ventilator(s, variant, snowed)
    s.facet([tuple(on_dome(i, *SLOPE[-1])) for i in range(ROUND)], 'farmtin', on=lambda p: p.lift(-.15, flat=True), detail=.5, name='what one sees of it from below')
    return s


def snow_on_dome(s, down: tuple) -> None:
    """How far the snow comes down from the top at each seam, in bends; it is thick above and ends in a lip."""
    last = len(SLOPE) - 1
    thick = lambda t, e: 2.0 - .7 * (last - t) / max(e, .01)
    cap = lambda i, t, e: on_dome(i, *along_rib(min(t, last - .001), thick(t, e)))
    tin = lambda i, t: on_dome(i, *along_rib(min(t, last - .001), -.1))
    for i in range(ROUND):
        e0, e1 = down[i], down[(i + 1) % ROUND]
        if not e0 and not e1: continue
        s.bent([cap(i, last, max(e0, .01)), cap(i + 1, last, max(e1, .01)), on_dome(i + 1, 5.4, 42.9), on_dome(i, 5.4, 42.9)], 'innsnow', (MID, 0, MID), on=lit(.8), shade=False, detail=.5, name=f'snow {i} round the neck')
        for j, e, beyond in ((i, e0, down[i - 1]), (i + 1, e1, down[(i + 2) % ROUND])):
            if not e and not beyond: s.bent([cap(j, last, .01), on_dome(j, 5.4, 42.9), tin(j, last)], 'innsnow', on_dome(i + .5, 8, 43.5), on=lit(.42), shade=False, detail=.5, name=f'snow {i} ends at the neck')
        for n in range(4):                                              # bend by bend, from the top
            t = last - n
            a0, a1, b0, b1 = min(n, e0), min(n, e1), min(n + 1, e0), min(n + 1, e1)
            q = [(i, last - a0, e0), (i + 1, last - a1, e1), (i + 1, last - b1, e1), (i, last - b0, e0)]
            q = [c for j, c in enumerate(q) if c[:2] != q[j - 1][:2]]
            if len(q) > 2: s.bent([cap(*c) for c in q], 'innsnow', (MID, -20, MID), on=lit((.86, .8, .72, .6)[n]), shade=False, detail=.5, name=f'snow {i} {n}')
            if max(e0, e1) <= n + 1: break
        lip = [(i, last - e0, e0), (i + 1, last - e1, e1)]
        q = [cap(*lip[0]), cap(*lip[1]), tin(*lip[1][:2]), tin(*lip[0][:2])]
        if e0 and e1: s.bent(q, 'innsnow', (MID, 60, MID), on=lit(.42), shade=False, name=f'lip {i}')
        else:                                                           # it ends here: seen from the side
            (j, t, e), (j2, _, _) = (lip[0], lip[1]) if e0 else (lip[1], lip[0])
            s.bent([cap(j, t, e), cap(j2, last, .01), tin(j2, last), tin(j, t)], 'innsnow', on_dome(j, *along_rib(last - e / 2)), on=lit(.42), shade=False, name=f'lip {i}')


def louvred(p: Paint) -> None:
    for y in np.arange(2.5, p.h - 1, 3): p.lift(-p.box(-9, y, p.w + 9, y + 1.2, .1) * .2), p.lift(p.box(-9, y + 1.2, p.w + 9, y + 2, .1) * .05, flat=True)


def ventilator(s, variant: int, snowed: bool) -> None:
    """What stands on the top and let the warm breath of the hay out."""
    lean = [('x', 8, (MID, 42, MID)), ('z', -6, (MID, 42, MID))] if variant else []
    with s.turned(*lean, move=(0, -1.7 * variant, 0)):
        c = (MID, MID)
        s.cyl('y', c, 11.4, 40.8, 45.0, 'farmtin', sides=8, r2=8.2, caps=(False, True), name='curb')
        s.patches[-1].keep = True                                       # its rim shows round the neck
        s.cyl('y', c, 6.2, 45.0, 53.0, 'farmtin', sides=8, caps=(False, False), on=louvred, name='neck')
        s.cyl('y', c, 10.2, 52.6, 53.4, 'browned', sides=8, name='brim')
        s.cyl('y', c, 10.2, 53.4, 58.6, 'farmtin', sides=8, r2=1.6, caps=(False, True), name='hat')
        s.cyl('y', c, .8, 58.4, 63.2, 'browned', sides=4, name='tip')
        s.cyl('y', c, 8.9, 54.4, 59.4, 'innsnow', sides=8, r2=1.9, caps=(False, True), on=lit(.66), cap=lit(.8), shade=False, name='snow') if snowed and not variant else None
        s.cyl('y', c, 7.9, 44.8, 46.2, 'innsnow', sides=8, r2=6.7, caps=(False, True), on=lit(.6), cap=lit(.8), shade=False, name='snow below') if snowed and not variant else None


def dome_shape(open_: set) -> list[tuple]:
    """Whole blocks where there is tin, a row of them one box."""
    met: dict[tuple, int] = {}
    for n in range(1, len(SLOPE) - 1):
        for i in range(ROUND):
            if (i, n) in open_: continue
            for f in np.linspace(.05, .95, 9):
                for t in np.linspace(0, .98, 9):
                    r, y = along_rib(n + t, -1.5)
                    x, _, z = on_dome(i + f, min(r, 55.9 / max(abs(math.cos(ribs_at(i + f))), abs(math.sin(ribs_at(i + f))))), y)
                    c = int(x // 16), int(max(0, y) // 16), int(z // 16)
                    met[c] = met.get(c, 0) + 1
    cells, out = {c for c, many in met.items() if many > 15 and not (c[0] in (0, 6) and c[2] in (0, 6))}, []      # not those it only touches
    for y in range(3):
        for z in range(7):
            x = 0
            while x < 7:
                if (x, y, z) not in cells: x += 1; continue
                a = x
                while (x, y, z) in cells: x += 1
                out.append((16 * a, 16 * y, 16 * z, 16 * x, 16 * y + 16, 16 * z + 16))
    return out + [(48, 42, 48, 64, 58, 64)]


@makes('silo_dome')
def silo_dome(k):
    """The tin dome of the silo, a little wider than its wall, its sheets seamed over ribs, a small ventilator on top. 1: a third of the sheets are gone and one sees the sky through the ribs. 2 and 3: the same two without the snow, for other vessels than silos."""
    k.big('silo_dome', (7, 4, 7), None, states={f'variant={n}': dome(n) for n in range(4)}, shape={'': dome_shape(set()), 'variant=1': dome_shape(GONE), 'variant=3': dome_shape(GONE)}, hollow=True)


# --- Hay -------------------------------------------------------------------------------------------------------------------

SIDES_OF_A_ROLL = 12


def round_of(r: float, x: float = 16) -> list[tuple[float, float]]:
    """A roll seen from its end, from the right side on over the top: a round thing that has settled, flat where it lies."""
    out = []
    for i in range(SIDES_OF_A_ROLL):
        a = math.radians(360 * (i + .5) / SIDES_OF_A_ROLL)
        y = r * .965 * (1 + math.sin(a)) if math.sin(a) < 0 else r * .965 + r * math.sin(a)
        out.append((x + r * math.cos(a) * (1.03 if math.sin(a) < 0 else 1), {8: 0, 9: 0, 7: y * .55, 10: y * .55}.get(i, y)))
    return out


def roll(s, r: float, z0: float, z1: float, mat: str, on=None, cap=None, soft: float = 2.0, skip=(), ends=(True, True), name: str = 'roll') -> None:
    """The roll from end to end, its rims rounded. {@code on(p, side, span)} paints; a face's picture runs along the roll with its width."""
    rings = []
    for z, k in ((z0, 1 - soft / r), (z0 + soft, 1), (z1 - soft, 1), (z1, 1 - soft / r)):
        rings.append([(16 + (x - 16) * k, r * .965 + (y - r * .965) * k if y > .05 else 0, z) for x, y in round_of(r)])
    n = SIDES_OF_A_ROLL
    for j in range(3):
        for i in range(n):
            if i in skip: continue
            a, b, c, d = rings[j][i], rings[j][(i + 1) % n], rings[j + 1][(i + 1) % n], rings[j + 1][i]
            if max(a[1], b[1]) < .05: continue                          # what it lies on
            s.bent([a, b, c, d], mat, (16, r * .9, (z0 + z1) / 2), on=(lambda p, i=i, j=j: on(p, i, j)) if on else None, name=f'{name} {j} {i}')
    for ring, way, there in ((rings[0], -1, ends[0]), (rings[3], 1, ends[1])):
        if there: s.facet(ring[::1 if way > 0 else -1], mat, on=cap, both=False, name=f'{name} end {way}')


def filmed(of: str):
    """The film, wound on from one end to the other and back: its edges run round, one every so far; here and there it has torn, and straw looks out."""
    dark = of == 'black'

    def on(p: Paint, i: int, j: int) -> None:
        a = 360 * (i + 1) / SIDES_OF_A_ROLL
        lying_ = abs(math.sin(math.radians(a))) > .97                   # the topmost and the lowest: their picture's height runs along the roll
        z = p.y if lying_ else p.x if math.cos(math.radians(a)) < 0 else p.w - p.x
        z = z + (0, 4, 56)[j]
        k = z + 1.6 * math.sin(math.radians(a * 2)) + (0 if dark else 2)
        edge = np.maximum(step(np.abs(k % 11 - 1), .6, .4), .55 * step(np.abs((k + 3 * math.sin(math.radians(a))) % 17 - 5), .6, .4))
        p.lift(edge * (.085 if dark else .05), flat=True).raise_(edge * .3)
        p.lift(-step(np.abs(k % 11 - 2), .6, .4) * (.03 if dark else .075), flat=True)
        up = math.sin(math.radians(a))
        if up < -.6 and not dark: p.lay('#7a7262', .28)                 # dirt of the field it was rolled over, below
        for n, (side, at_, wide) in enumerate(((3, 26, 13), (11, 44, 9), (6, 12, 10)) if not dark else ((4, 40, 12), (0, 20, 10))):
            if side == i and j == 1:
                y = p.x if lying_ else p.y
                d = np.hypot((z - at_) / wide, (y - (p.h if not lying_ else p.w) * .55) / 5.5) + (p.cloud(4, 'tear', n, octaves=3) - .5) * .8
                m = step(d, 1.0, .92)
                p.lift(step(d, 1.35, 1.0) * (1 - m) * .07, flat=True)
                q = materials.mat('farmstraw').paint().crop(40 * n + 9, 13, p.w, p.h)
                p.lab = p.lab * (1 - m[..., None]) + q.lab * m[..., None]
                p.lift(-np.clip(m - p.shift(m, .8, 1), 0, 1) * .14, flat=True)
    return on


def end_of(of: str):
    """The end of the roll: where the film was drawn together, in folds to the middle."""
    def on(p: Paint) -> None:
        x, y = (p.x - p.w * .5) / (p.w * .5), (p.y - p.h * .5) / (p.h * .5)
        r, a = np.hypot(x, y), np.arctan2(y, x)
        fold = np.sin(a * 7 + .7 * np.sin(a * 3)) * .6 + np.sin(a * 12 + 1) * .5        # each runs straight in to the middle
        deep = (.055 if of == 'white' else .05) * step(r, .12, .4) * step(r, 1.02, .8)
        p.lift(np.where(fold > .5, deep, np.where(fold < -.5, -deep, 0)), flat=True)
        p.lift(-step(r, .16, .10) * .10, flat=True)
        p.lay('#6b6353', step(np.clip(y, 0, 1) + (p.cloud(7, 'dirt', octaves=2) - .5) * .5, .8, .95) * .4)
    return on


def rolled(p: Paint) -> None:
    """The end of a bare roll: straw wound round and round."""
    x, y = p.x - p.w * .5, p.y - p.h * .5
    r, a = np.hypot(x, y), np.arctan2(y, x)
    turn = (r + a / 6.283 * 5.2 + (p.cloud(13, 'wind', octaves=2) - .5) * 4) % 5.2
    p.fill(STRAW, np.clip(.50 + (p.cloud(3.2, 'stalks', octaves=2) - .5) * .5 - step(turn, 1.5, .7) * .2 + step(np.abs(turn - 2.6), 1.1, .4) * .06 - step(r, 5, 1) * .2, 0, 1))
    p.lift(-step(r, p.w * .43, p.w * .5) * .05, flat=True)


def snow_cap(s, r: float, z0: float, z1: float, key: int) -> None:
    """Snow along the top of a roll, lower on one side here and on the other there."""
    g = np.random.default_rng([9, key])
    zs = [z0, z0 + (z1 - z0) * .3, z0 + (z1 - z0) * .66, z1]
    rings = []
    for n, z in enumerate(zs):
        east, west = g.uniform(34, 48), g.uniform(32, 46)
        deg = [east, 55, 74, 93, 112, 129, 180 - west]
        high = [0, 1.5, 2.2, 2.6, 2.3, 1.5, 0]
        k = (.72, 1, 1, .8)[n]
        up = lambda h: r + h * k if h else r * .93
        rings.append([(16 + up(h) * math.cos(math.radians(d)), r * .965 + up(h) * math.sin(math.radians(d)), z) for d, h in zip(deg, high)])
    m = len(rings[0])
    for j in range(3):
        for i in range(m - 1):
            a, b, c, d = rings[j][i], rings[j][i + 1], rings[j + 1][i + 1], rings[j + 1][i]
            s.bent([d, c, b, a], 'innsnow', (16, r, z1 / 2 + z0 / 2), on=lit((.56, .7, .82, .84, .72, .58)[i]), shade=False, name=f'cap {j} {i}')
    low = lambda q: (16 + (q[0] - 16) * .76, r * .965 + (q[1] - r * .965) * .76, q[2])
    for ring, way in ((rings[0], -1), (rings[3], 1)):
        for a, b in zip(ring, ring[1:]): s.bent([a, b, low(b), low(a)], 'innsnow', (16, r, z1 / 2 + z0 / 2), on=lit(.5), shade=False, name=f'cap end {way}')


def wisps(n: int, long=(7, 13), t=(.2, .85)):
    """Stalks that stick out of a heap, over one another."""
    def fn(g, r) -> None:
        for i in range(n):
            x = g.w * (.5 + .4 * (2 * ((i * .618) % 1) - 1))
            a, z = math.radians(-90 + r.normal(0, 30)), min(g.h - 1, r.uniform(*long))
            g.stalk([(x, g.h + .5), (x + math.cos(a) * z * .6, g.h + math.sin(a) * z * .6), (x + math.cos(a) * z + r.normal(0, 1), g.h + math.sin(a) * z)], r.uniform(.6, .9), STRAW, t[0] + (t[1] - t[0]) * (i / n))
    return fn


def strewn(n: int, at_, long=(5, 12), t=(.08, .8), snow: int = 0):
    """Stalks that lie on the ground, the lowest dark; {@code at_(random)} says where."""
    def fn(g, r) -> None:
        for i in range(n):
            x, y = at_(r)
            a, z = r.random() * 3.1416, r.uniform(*long) / 2
            bow = r.normal(0, 1.1)
            g.stalk([(x - math.cos(a) * z, y - math.sin(a) * z), (x - math.sin(a) * bow, y + math.cos(a) * bow), (x + math.cos(a) * z, y + math.sin(a) * z)], r.uniform(.5, .85), STRAW, t[0] + (t[1] - t[0]) * (i / n) + r.normal(0, .06))
        for i in range(snow):
            x, y = at_(r)
            a, b = r.uniform(1.2, 2.8), r.uniform(.8, 1.8)
            g.poly([(x + a * math.cos(v), y + b * math.sin(v)) for v in np.linspace(0, 6.283, 9)[:-1]], g.colour(SNOW, .6))
    return fn


def heaped(s, x: float, z: float, a: float, b: float, high: float, key: int, mat: str = 'farmstraw') -> None:
    """A low heap, longer than wide or the other way: eight sides, a flat crown off its middle."""
    r = np.random.default_rng([4, key])
    ring = lambda f, y: [(x + a * f * k * math.cos(v), y * h, z + b * f * k * math.sin(v)) for v, k, h in zip(np.arange(8) * math.pi / 4 + .3, r.uniform(.86, 1.1, 8), r.uniform(.85, 1.15, 8))]
    low, mid = ring(1, 0), ring(.55, high)
    top = (x + a * .1, high * 1.18, z - b * .06)
    for i in range(8):
        j = (i + 1) % 8
        s.bent([low[i], low[j], mid[j], mid[i]], mat, (x, -1, z), name=f'heap {i}')
        s.bent([mid[i], mid[j], top], mat, (x, -1, z), name=f'crown {i}')


def hay(wrap: str):
    s = Thing(f'hay_roll_{wrap}', dirt=.4)
    r = 14.6
    if wrap != 'open':
        roll(s, r, .8, 31.2, f'farmfilm_{wrap}', on=filmed(wrap), cap=end_of(wrap))
        snow_cap(s, r, 1.3, 30.7, 1 if wrap == 'white' else 4)
        # Snow the wind left along both sides.
        for way, h in ((1, 3.2), (-1, 2.4)):
            at_ = [(16 + way * out, 16 + way * 10.6, y, z) for out, y, z in ((10.6, 0, 1.4), (15.4, h, 8), (14.6, h * .8, 20), (10.6, 0, 30.6))]
            for (xa, na, ha, za), (xb, nb, hb, zb) in zip(at_, at_[1:]): s.bent([(xa, 0, za), (na, ha, za), (nb, hb, zb), (xb, 0, zb)], 'innsnow', (16, -9, 16), on=lit(.6), shade=False, name=f'side {way}')
        return s
    # Cut open and shared out: the bare roll, the film pulled down round its foot, straw on the ground before it.
    r = 13.6
    roll(s, r, 10, 31, 'farmstraw', cap=rolled, soft=1.4, ends=(True, False))
    s.facet([(16 + (x - 16) * .9, r * .965 + (y - r * .965) * .9 if y > .05 else 0, 31) for x, y in round_of(r)], 'farmfilm_white', on=end_of('white'), both=False, name='the far end')
    for way in (1, -1):                                                 # the film, folded down on itself along both sides
        x = lambda v: 16 + way * v
        tops = (8.2, 11.4, 9.2, 12.4, 10.6) if way > 0 else (10.4, 8.4, 11.0, 9.0, 12.0)
        zs = (10.2, 14.5, 20.5, 26, 30.9)
        for (za, ha), (zb, hb) in zip(zip(zs, tops), zip(zs[1:], tops[1:])):
            on = lambda p: (p.lift((np.sin(p.x * .7 + 5 * p.cloud(16, 'fold', octaves=2)) > .5) * .06 - (np.sin(p.x * .7 + 5 * p.cloud(16, 'fold', octaves=2)) < -.5) * .07, flat=True))
            A, B, C = lambda z, h: (x(13.0), h, z), lambda z, h: (x(15.2 + h * .045), h * .55, z), lambda z: (x(15.2), 0, z)
            s.bent([C(za), C(zb), B(zb, hb), B(za, ha)], 'farmfilm_white', (16, 6, 16), on=on, name=f'film low {way} {za}')
            s.bent([B(za, ha), B(zb, hb), A(zb, hb), A(za, ha)], 'farmfilm_white', (16, 0, 16), on=all_of(on, lambda p: p.lift(.05, flat=True)), name=f'film {way} {za}')
        for z, h in ((zs[0], tops[0]), (zs[-1], tops[-1])): drawn(s, [(x(15.2), 0, z), (x(15.2 + h * .045), h * .55, z), (x(13.0), h, z), (x(6.0), h, z), (x(6.0), 0, z)], 'farmfilm_white', (16, 5, 20), on=lambda p: p.lift(-.05, flat=True), name=f'film end {way}')
    heaped(s, 20.5, 5.6, 9.5, 5.0, 4.4, 1), heaped(s, 9.6, 7.2, 6.4, 3.0, 2.8, 2)
    in_front = lambda r: (r.uniform(4, 60), 1 + 24 * r.random() ** .8)
    sheet(s, flat(.6, .2, 31.4, 13.4, .16), strewn(150, in_front, snow=5), 'strewn', mat_='farmstalks')
    for n, (x, z, wide, high, turn) in enumerate(((18, 4.6, 14, 8.4, 12), (24.4, 6.4, 9, 7.2, -48), (9.5, 7.6, 10, 6.2, 24), (13.5, 9.6, 9, 13.5, -9))):
        sheet(s, upright(x, z, wide, 1.4 if n < 3 else 6, high, turn), wisps(26 if n < 3 else 16), 'wisp', n, both=True, mat_='farmstalks')
    snow_cap(s, r, 10.6, 30.4, 6)
    return s


@makes('hay_roll')
def hay_roll(k):
    """A roll of hay as they stand in rows at the edge of the fields, higher than a man's chest: in white film or in black; one cut open, its straw pulled out on one side."""
    k.big('hay_roll', (2, 2, 2), None, states={f'wrap={w}': hay(w) for w in ('white', 'black', 'open')}, shape=[(2, 0, 1, 30, 29, 31)])


@makes('loose_hay')
def loose_hay(k):
    """What fell from the forks and was walked on: dry stalks, flat, grey with dust, thin at the edge. There is no snow in it, for most of it lies under a roof."""
    looks = []
    for n in range(4):
        s = Thin(f'loose_hay_{n}')
        g = np.random.default_rng(seed_of('loose hay', n))
        cx, cy, a, b, lean = 16 + g.normal(0, 2.2), 16 + g.normal(0, 2.2), g.uniform(11, 14), g.uniform(7.5, 11), g.random() * 3.14

        def about(wide, x0=cx, y0=cy, a=a, b=b, lean=lean):
            def at_(r):
                d, v = wide * r.random() ** .6, r.random() * 6.283
                u, w = a * d * math.cos(v), b * d * math.sin(v)
                return min(28, max(4, x0 + u * math.cos(lean) - w * math.sin(lean))), min(28, max(4, y0 + u * math.sin(lean) + w * math.cos(lean)))
            return at_
        sheet(s, flat(0, 0, 16, 16, .12), strewn((110, 90, 120, 74)[n], about(1.0), (5, 11), (.0, .55)), 'low', mat_='farmstalks')
        sheet(s, flat(0, 0, 16, 16, .55), strewn((46, 34, 50, 22)[n], about(.7), (6, 12), (.3, .8)), 'high', mat_='farmstalks')
        with s.only(east=True): sheet(s, flat(9.6, .6, 22.4, 15.4, .28), strewn(44, lambda q: (q.uniform(4, 22), q.uniform(3, 27)), (5, 11), (.1, .7)), 'east', mat_='farmstalks')
        with s.only(south=True): sheet(s, flat(.6, 9.6, 15.4, 22.4, .2), strewn(44, lambda q: (q.uniform(4, 26), q.uniform(3, 22)), (5, 11), (.1, .7)), 'south', mat_='farmstalks')
        for i in range((2, 1, 3, 1)[n]):                                # a few stick up
            sheet(s, upright(g.uniform(5, 11), g.uniform(5, 11), 7, .1, g.uniform(2.4, 4.2), g.uniform(0, 180)), wisps(9, (3, 8)), 'up', i, both=True, mat_='farmstalks')
        looks.append(s)
    for n, s in enumerate(looks): k.solid(f'loose_hay_{n}', s)
    k.shape('loose_hay', [])
    k.state('loose_hay', {'': [f'loose_hay_{n}' for n in range(4)]})
    p = Paint(1, 1, 'icon', 'loose_hay', wrap=False)                    # what one holds of it
    grow('icon', 'loose_hay')(strewn(46, lambda q: (16 + q.normal(0, 4.5), 17 + q.normal(0, 3.6)), (9, 17), (.1, .95)))(p)
    k.picture('textures/item/loose_hay.png', p.be('straw')), k.flat_item('loose_hay', 'item/loose_hay')
    k.show('loose_hay', *[('loose_hay[facing=%s]' % ('north', 'east', 'south', 'west')[(x * 3 + z) % 4], x, 0, z) for x in range(3) for z in range(3) if x + z < 4], *[('town_plaster_grey', x, -1, z) for x in range(4) for z in range(3)])


# --- Where the cows stood --------------------------------------------------------------------------------------------------

FRONT = 1.7                                                             # how far behind the front of the block the frame stands: a board that hangs in the next block hangs on it


def weeps(p: Paint) -> None:
    """Rust at the joints of a tube, and what ran down from them."""
    p.lay(BROWN, step(np.minimum(p.y, p.h - p.y) + (p.cloud(5, 'joint', octaves=2) - .5) * 6, 5, 2) * .85, .5)


def stall(shut: bool):
    s = Thing('cattle_stall_' + ('shut' if shut else 'open'), along='x', span=32, dirt=.7)
    z, t = FRONT, 'farmtube'
    # Two bars go on from place to place, and at each end of a row there is a post.
    for y, r, name in ((27.4, 1.25, 'upper'), (5.4, 1.1, 'lower')):
        s.cyl('x', (y, z), r, 0, 32, t, sides=6, caps=(False, False), name=name)
        for side, end in (('west', (True, False)), ('east', (False, True))):
            with s.only(**{side: False}):
                had = len(s.patches)
                s.cyl('x', (y, z), r, 0, 32, t, sides=6, caps=end, hollow=True, name=f'{name} end')
                s.patches[had:] = s.patches[-1:]

    def post(x: float) -> None:
        s.cyl('y', (x, z), 1.5, 0, 30.6, t, sides=6, caps=(False, True), on=weeps, cap=lies(.5, 'post'), name='post')
        s.box((x - 2.4, 0, z - 1.65), (x + 2.4, .7, z + 2.4), 'browned', skip=('down',), name='foot')
        # Between two places: a bar from the post back and down in a bend, that they did not lie across each other.
        s.tube([(x, 22.6, z + .4), (x, 22.6, 9.6), (x, 20.6, 12.8), (x, 16.6, 14.2), (x, .2, 14.2)], 1.05, t, sides=6, ends=False)
        s.box((x - 1.7, 0, 12.5), (x + 1.7, .6, 15.9), 'browned', skip=('down',), name='foot behind')
    with s.only(west=False): post(1.6)
    post(30.4)
    # The two that held her neck: one stands fast, the other turns about its foot and shuts with a hook.
    for x in (6.6, 25.2): s.cyl('y', (x, z), .85, 5.4, 27.4, t, sides=5, caps=(False, False), on=weeps, name='bar')
    s.cyl('y', (19.4, z), .95, 5.4, 27.4, t, sides=5, caps=(False, False), on=weeps, name='fast bar')
    with s.turned(('z', 0 if shut else 17, (12.2, 5.4, z))): s.cyl('y', (12.2, z), .95, 5.4, 27.4 if shut else 26.4, t, sides=5, caps=(False, not shut), on=weeps, name='loose bar')
    s.box((11.0 if shut else 17.6, 28.0, z - .7), (20.4, 29.2, z + .7), 'browned', on={'up': lies(.4, 'hook')}, name='hook')
    for x in (12.2, 19.4): s.box((x - 1.5, 4.0, z - 1.3), (x + 1.5, 6.8, z + 1.3), 'browned', name='knuckle')
    # A cup they drank from, each two of them one, and a short chain.
    s.cyl('y', (26.6, 4.4), 2.5, 14.2, 16.8, 'cast', sides=8, r2=3.0, caps=(True, True), cap=lambda p: (p.lay('#1c1d1c', p.disc(p.w / 2, p.h / 2, p.w * .38) * .8), p.lay(LAIN, p.disc(p.w * .55, p.h * .55, p.w * .26, 1) * .9, .55)), name='cup')
    s.tube([(28.6, 16, 4.2), (30.0, 17.6, 3.0), (30.4, 26.4, 2.4)], .4, 'browned', sides=4, ends=False)
    hang = [(19.4, 9.4 + d, z - 1.3 - f) for d, f in ((8.2, 0), (6.4, .15), (4.6, .1), (2.8, .2), (1.2, .1))]
    for i, (a, b) in enumerate(zip(hang, hang[1:])):
        w = (.75, 0, 0) if i % 2 else (0, 0, .5)
        s.quad([tuple(np.add(a, w)), tuple(np.add(b, w)), tuple(np.subtract(b, w)), tuple(np.subtract(a, w))], 'browned', both=True, on=lambda p: p.cut(p.box(p.w * .34, p.h * .2, p.w * .66, p.h * .8, .1)), detail=2, name=f'link {i}')
    return s


@makes('cattle_stall')
def cattle_stall(k):
    """A cow's place: a frame of tubes with two bars between which she put her neck, in a row with those of the others. Its front is where they were fed; she stood behind it. {@code open}:
    the bar leans aside, somebody has let them go."""
    k.big('cattle_stall', (2, 2, 1), None, states={'bars=open': stall(False), 'bars=shut': stall(True)}, 
          shape=[(0, 26, .5, 32, 29, 3), (0, 4, .5, 32, 7, 3), (0, 0, 0, 3, 31, 4), (29, 0, 0, 32, 31, 4), (5.5, 7, .5, 7.5, 26, 3), (18.5, 7, .5, 20.5, 26, 3), (24, 7, .5, 26, 26, 3),
                 (24, 14, 2, 29.5, 17, 7), (29, 20, 4, 32, 24, 14), (29, 0, 12.5, 32, 20, 16)])      # its bars alone: one shoots through between them
    row = ('shut', 'open', 'open')
    k.show('cattle_stall row', *[(f'cattle_stall[bars={row[n]},facing=north,part={x + 2 * y}]', 2 * n + x, y, 0) for n in range(3) for x in range(2) for y in range(2)])


# --- Names, painted by a child ---------------------------------------------------------------------------------------------

#: What it says, on what, in which colour, and what else is on it.
COWS = {'hana': ('ハナ', 'white', '#87392f', 'flower'), 'momo': ('モモ', 'white', '#8c4a48', 'heart'), 'yuki': ('ユキ', 'bare', '#d8d6cb', 'flake'), 'sakura': ('サクラ', 'white', '#7d4640', 'flower'),
        'koko': ('ココ', 'bare', '#d3cdb8', None), 'chiyo': ('チヨ', 'white', '#3b5568', None), 'fuku': ('フク', 'white', '#3f4a3c', 'star'), 'maru': ('マル', 'bare', '#c2a254', 'ring'),
        'tsuki': ('ツキ', 'blue', '#d2bd76', 'moon'), 'aki': ('アキ', 'white', '#96532c', 'leaf'), 'mimi': ('ミミ', 'bare', '#d3cdb8', 'ears'), 'granny': ('ばあちゃん', 'bare', '#d8d6cb', 'star')}
GROUND = {'bare': None, 'white': '#b9b6a8', 'blue': '#4c5f6b'}


def by_hand(p: Paint, says: str, ink: str, key: str, x0: float, x1: float, top: float, size: float) -> None:
    """Letters by somebody who has not written many: none as large as the next, none quite upright, the brush too full and then dry."""
    from PIL import Image
    r = p.rng('hand', key)
    wide = (x1 - x0) / len(says)
    m = np.zeros((p.H, p.W))
    for i, ch in enumerate(says):
        g = glyph(ch).point(lambda v: 255 if v > 60 else 0)             # thick strokes
        box = g.getbbox()
        g = g.crop(box)
        k = min(size * r.uniform(.86, 1.06) / g.height, wide * r.uniform(.88, 1.0) / g.width) if ch not in 'ゃっ' else min(size * .72 / g.height, wide * .86 / g.width)
        g = g.resize((max(1, round(g.width * k * SS * r.uniform(.96, 1.08))), max(1, round(g.height * k * SS))), Image.LANCZOS).rotate(r.uniform(-9, 9), expand=True, resample=Image.BICUBIC)
        one = Image.new('L', (p.W, p.H), 0)
        one.paste(g, (round((x0 + wide * (i + .5)) * SS - g.width / 2), round((top + size / 2 + r.uniform(-.09, .09) * size) * SS - g.height / 2 + (size * .1 * SS if ch in 'ゃっ' else 0))))
        m = np.maximum(m, np.asarray(one, float) / 255)
    m = step(m, .3, .6)
    dry = p.cloud(6, 'dry', key, octaves=3)
    p.lay(ink, m * (1 - step(dry, .86, .92) * .8), of='paint', up=.2)
    drops = [(x0 + wide * (i + r.uniform(.2, .8)), top + size * .9) for i in range(len(says)) if r.random() < .45]
    if drops: p.lay(ink, p.runs('ran', key, xs=[d[0] for d in drops], top=[d[1] for d in drops], length=(3, 8), width=(.9, 1.3)) * .8, of='paint')


def little(p: Paint, what: str, x: float, y: float, r: float) -> None:
    """What is painted in the corner of a board."""
    put = lambda c, m: p.lay(c, m, of='paint')
    if what == 'flower':
        for i in range(5): put('#b9857c', p.disc(x + r * .62 * math.cos(i * 1.2566 - 1.57), y + r * .62 * math.sin(i * 1.2566 - 1.57), r * .46, .5))
        put('#b8923f', p.disc(x, y, r * .36, .4))
    if what in ('star', 'flake'):
        n = 5 if what == 'star' else 6
        lines = [(x + r * math.cos(i * 2 * math.pi / n - 1.57), y + r * math.sin(i * 2 * math.pi / n - 1.57)) for i in range(n)]
        if what == 'star': m = p.draw(lambda d, at_: d.polygon([at_(x + q * math.cos(i * math.pi / 5 - 1.57), y + q * math.sin(i * math.pi / 5 - 1.57)) for i in range(10) for q in (r if i % 2 == 0 else r * .46,)], fill=255))
        else: m = p.draw(lambda d, at_: [d.line([at_(x, y), at_(*q)], fill=255, width=round(1.3 * SS)) for q in lines])
        put('#bfa04e' if what == 'star' else '#d8d6cb', m)
    if what == 'heart': put('#9a5a52', np.maximum(np.maximum(p.disc(x - r * .42, y - r * .25, r * .5), p.disc(x + r * .42, y - r * .25, r * .5)), p.draw(lambda d, at_: d.polygon([at_(x - r * .9, y - r * .05), at_(x + r * .9, y - r * .05), at_(x, y + r)], fill=255))))
    if what == 'moon': put('#d2bd76', p.disc(x, y, r, .4) * (1 - p.disc(x + r * .5, y - r * .25, r * .8, .4)))
    if what == 'ring': put('#c2a254', p.disc(x, y, r, .4) * (1 - p.disc(x, y, r * .55, .4)))
    if what == 'leaf':
        put('#a45a34', p.draw(lambda d, at_: d.polygon([at_(x - r, y + r * .6), at_(x - r * .3, y - r * .7), at_(x + r, y - r * .9), at_(x + r * .4, y + r * .5)], fill=255)))
    if what == 'ears':
        for way in (-1, 1): put('#b9857c', p.draw(lambda d, at_: d.ellipse([*at_(x + way * r * .62 - r * .34, y - r), *at_(x + way * r * .62 + r * .34, y + r * .3)], fill=255)))
        put('#b9857c', p.disc(x, y + r * .35, r * .6, .4))


def name_of(cow: str):
    says, ground, ink, mark = COWS[cow]
    g = np.random.default_rng(seed_of('cow', cow))
    s = Thing(f'cow_name_{cow}', ground=False, dirt=.3)
    half = {2: 5.6, 3: 6.6, 5: 7.6}[len(says)] + g.uniform(-.3, .3)
    y0, y1, tilt = 3.2, 9.9 if len(says) < 5 else 9.3, g.uniform(-4.5, 4.5)

    def front(p: Paint) -> None:
        if GROUND[ground]:
            old = p.patches(.06, 7, 'off', cow, edge=.04)
            p.lay(GROUND[ground], (1 - old) * step(np.minimum(np.minimum(p.x, p.w - p.x), np.minimum(p.y, p.h - p.y)) + (p.cloud(4, 'brushed', cow, octaves=2) - .5) * 3, .8, 1.6), of='paint', up=.1)
            p.lift((p.cloud(9, 'coat', cow, octaves=2) - .5) * .04, flat=True)
        k = p.k
        x0, x1 = 1.0 * k, p.w - 1.0 * k
        if mark and mark != 'ring' and len(says) == 2: x1 -= 2.6 * k
        by_hand(p, says, ink, cow, x0, x1, .8 * k, p.h - 1.7 * k)
        if mark and len(says) == 2 and mark != 'ring': little(p, mark, p.w - 1.75 * k, (1.9 if mark in ('moon', 'star', 'flake') else p.h / k - 2.0) * k, 1.15 * k)
        elif mark == 'flower': little(p, mark, p.w - 1.5 * k, p.h - 1.4 * k, .95 * k)
        elif mark == 'star': little(p, mark, p.w - 1.3 * k, 1.3 * k, .95 * k)
        for x in (.09, .91): p.lay(NAIL, p.disc(p.w * x, 1.1 * k, 1.0, .3), .1, up=-.5)
    with s.turned(('z', tilt, (8, 12.0, 0))):
        s.box((8 - half, y0, 14.5), (8 + half, y1, 15.5), 'farmplank', on={'north': front, 'up': lies(.55, cow)}, detail=2, loose=True, name='board')
    # Two loops of wire over a nail, or over the bar she stood behind.
    m = math.radians(tilt)
    for way in (-1, 1):
        a = (half * .82 * way, y1 - .5 - 12.0)
        x, y = 8 + a[0] * math.cos(m) - a[1] * math.sin(m), 12.0 + a[0] * math.sin(m) + a[1] * math.cos(m)
        s.tube([(x, y, 14.45), (x, y + .9, 14.6), (8 + way * .3, 12.5, 15.3)], .16, 'browned', sides=3, ends=False)
    s.box((7.6, 12.1, 14.4), (8.4, 12.9, 16), 'browned', skip=('south',), name='nail')
    return s


@makes('cow_name')
def cow_name(k):
    """The name of a cow on a board, as the farmer's child painted it, one for each of twelve. They hang on a nail in the wall, or over their places."""
    k.states('cow_name', {f'of={cow}': name_of(cow) for cow in COWS}, shape=[(1, 3, 14, 15, 13, 16)])


# --- Small things ----------------------------------------------------------------------------------------------------------


def halters(n: int):
    """Rope on a nail: a loop for the nose, one behind the ears, the end that somebody led her by."""
    s = Thing(f'halter_{n}', ground=False, dirt=.5)
    rope = ('hemp', 'cloth:#5d6b74', 'hemp')[n]
    z = 14.9
    s.box((7.5, 13.2, 13.4), (8.5, 14.1, 16), 'browned', skip=('south',), name='nail')
    t = lambda pts, r=.42, sides=5: s.tube(pts, r, rope, sides=sides)
    if n < 2:
        a = 1 if n == 0 else -1
        X = lambda x: 8 + a * (x - 8)
        t([(X(8.0), 14.3, 14.2), (X(6.2), 13.0, 14.6), (X(5.0), 10.2, z), (X(5.4), 7.0, z)])
        t([(X(8.0), 14.3, 14.2), (X(9.6), 13.0, 14.6), (X(10.8), 10.4, z), (X(10.4), 7.2, z)])
        t([(X(5.4), 7.4, z), (X(6.6), 5.2, z - .5), (X(8.8), 5.0, z - .5), (X(10.4), 7.0, z)], .5)
        t([(X(5.4), 7.0, z + .3), (X(7.8), 7.8, z + .3), (X(10.4), 7.3, z + .3)], .36)
        for x, y in ((5.4, 7.1), (10.4, 7.2)): s.box((X(x) - .7, y - .7, z - .7), (X(x) + .7, y + .7, z + .35), 'cast', name='ring')
        t([(X(8.8), 5.2, z - .5), (X(9.6), 3.0, z), (X(9.0), .6, z), (X(10.2), -2.4, z)], .42)
        s.box((X(10.2) - .7, -3.6, z - .6), (X(10.2) + .7, -2.2, z + .6), rope, name='knot')
    else:                                                               # wound up, as one leaves it that will be wanted tomorrow
        for i, (w, y, d) in enumerate(((2.5, 5.0, 14.3), (3.1, 3.6, 15.0), (2.2, 6.2, 15.4))):
            t([(8, 14.2, 14.0 + i * .5), (8 - w, 12.0, d), (8 - w * 1.1, y + 2.4, d), (8 - w * .5, y, d), (8 + w * .5, y - .1, d), (8 + w * 1.1, y + 2.3, d), (8 + w, 12.0, d), (8.1, 14.25, 14.0 + i * .5)], .42, 5)
        s.box((4.9, 8.9, 13.55), (11.1, 10.2, 15.85), rope, name='turns')
        t([(9.8, 9.2, 13.8), (10.6, 6.4, 14.4), (10.0, 3.2, 14.6)], .42)
    return s


@makes('halter')
def halter(k):
    """A cow's halter on a nail: rope, worn smooth where it lay behind her ears."""
    looks(k, 'halter', {'': [halters(0), halters(1), halters(2)]})
    k.shape('halter', [(4, 2, 14, 12, 15, 16)])


def churn(s, on=None) -> None:
    """A milk churn standing at the middle of the block: a body between two hoops, a shoulder, a neck."""
    c = (8, 8)

    def body(p: Paint) -> None:
        p.lift(-p.box(-9, p.h * .5, p.w + 9, p.h * .5 + 1, .1) * .05, flat=True)
        u = p.x % max(p.around, 1)
        for x, y, r in ((.22, .34, 5), (.61, .7, 6), (.86, .25, 4)):
            d = np.hypot(u - p.around * x, p.y - p.h * y) / r
            p.lift(step(d, 1, .5) * -.09 * (p.y < p.h * y + 1) + step(d, 1, .6) * .07 * (p.y >= p.h * y + 1), flat=True)
        p.lay('#5a5348', step(p.y + (p.cloud(6, 'dirt', octaves=2) - .5) * 8, p.h - 5, p.h) * .4)
    s.cyl('y', c, 4.9, 0, 1.0, 'alu', sides=10, name='foot')
    s.cyl('y', c, 4.55, 1.0, 9.4, 'alu', sides=10, caps=(False, False), on=body, name='body')
    s.cyl('y', c, 4.85, 8.9, 9.7, 'alu', sides=10, name='hoop')
    s.cyl('y', c, 4.55, 9.7, 11.7, 'alu', sides=10, r2=2.9, caps=(False, False), name='shoulder')
    s.cyl('y', c, 2.7, 11.7, 13.2, 'alu', sides=10, caps=(False, True), cap=on, name='neck')
    for way in (-1, 1): s.tube([(8 + way * 4.0, 10.0, 8), (8 + way * 5.3, 10.6, 8), (8 + way * 5.0, 12.1, 8), (8 + way * 2.6, 12.5, 8)], .5, 'alu', sides=4, ends=False)


def lid(s) -> None:
    c = (8, 8)
    s.cyl('y', c, 3.6, 13.2, 14.1, 'alu', sides=10, name='lid')
    s.cyl('y', c, 2.2, 14.1, 14.9, 'alu', sides=8, r2=1.7, name='knob')


@makes('milk_can')
def milk_can(k):
    """An aluminium churn of the kind that stood by the road every morning. {@code lying}: on its side, its lid beside it, what was in it long gone."""
    one, other = Thing('milk_can_standing'), Thing('milk_can_lying')
    churn(one), lid(one)
    one.cyl('y', (7.9, 8.1), 3.4, 14.1, 15.7, 'innsnow', sides=8, r2=2.0, caps=(False, True), on=lit(.62), cap=lit(.8), shade=False, name='snow')
    one.cyl('y', (8.3, 8.2), 7.0, 0, 1.3, 'innsnow', sides=9, r2=4.9, caps=(False, False), on=lit(.72), shade=False, name='drift')
    hole = lambda p: (p.lay('#16181a', p.disc(p.w / 2, p.h / 2, p.w * .4, .5)), p.lay(LAIN, p.disc(p.w * .5, p.h * .82, p.w * .3, .5) * p.disc(p.w / 2, p.h / 2, p.w * .4, .5), .4))
    with other.turned(('y', 90, (8, 0, 8)), ('x', 84, (8, 0, 8)), ('y', -24, (8, 0, 8)), move=(.4, 4.4, -5.6)): churn(other, hole)
    with other.turned(('x', -9, (8, 0, 8)), ('y', 20, (8, 0, 8)), move=(5.4, -12.5, 4.0)): lid(other)
    other.cyl('y', (7.4, 7.4), 8.4, 0, 1.7, 'innsnow', sides=8, r2=5.6, on=lit(.7), cap=lit(.8), shade=False, name='drift')
    k.states('milk_can', {'lies=standing': one, 'lies=lying': other}, shape={'': [(3, 0, 3, 13, 15, 13)], 'lies=lying': [(1, 0, 1, 14, 9, 16)]})


# --- The fence of the pasture ----------------------------------------------------------------------------------------------

STRANDS = ((9.6, 8.7), (5.4, 4.7))                                      # the two wires: how high they are at a post, and between two blocks


def frosty(s, points, key: int) -> None:
    """A wire with frost on it: a dark thread, and white along it where the wind came from."""
    s.tube(points, .24, 'rubber', sides=3, ends=False)
    r = np.random.default_rng([6, key])
    for a, b in zip(points, points[1:]):
        a, b = np.array(a, float), np.array(b, float)
        n = max(1, round(np.linalg.norm(b - a) / 4))
        for i in range(n):
            f, w = (i + r.uniform(.1, .5)) / n, r.uniform(1.0, 2.4) / np.linalg.norm(b - a)
            p, q = a + (b - a) * f, a + (b - a) * min(1, f + w)
            s.quad([(p[0], p[1] + .75, p[2] - .06), (p[0], p[1] - .1, p[2] - .06), (q[0], q[1] - .1, q[2] - .06), (q[0], q[1] + .75, q[2] - .06)][::1 if a[0] > b[0] else -1], 'innsnow', on=lit(.66), both=True, shade=False, name='frost')


def fence_post(n: int):
    s = Thing(f'pasture_fence_post_{n}', ground=False)
    lean = (3, -4)[n]
    top = (12.6, 11.4)[n]
    with s.turned(('z', lean, (8, 0, 8)), ('y', (8, -14)[n], (8, 0, 8))):
        def side(p: Paint) -> None:
            x = p.w * (.3, .6)[n]
            p.lift(.05, flat=True)
            p.joint(np.maximum(p.box(np.floor(x), 2, np.floor(x) + 1, p.h * .55, .1), p.box(np.floor(x) + 1, p.h * .5, np.floor(x) + 2, p.h * .9, .1)), .11, 1)
            rime(p, 5, ('post', n))
        s.box((6.4, 0, 6.4), (9.6, top, 9.6), 'farmplank_up', on={'side': side}, skip=('down',), name='post')
        s.cyl('y', (8, 8), 2.5, top - .3, top + 1.0, 'innsnow', sides=4, r2=2.7, caps=(True, False), on=lit(.56), shade=False, name='cap')
        s.cyl('y', (8, 8), 2.7, top + 1.0, top + 2.3, 'innsnow', sides=4, r2=1.5, caps=(False, True), on=lit(.7), cap=lit(.86), shade=False, name='cap top')
        for y, _ in STRANDS: s.box((7.4, y - .5, 6.0), (8.6, y + .5, 6.5), 'browned', skip=('south',), name='staple')
    s.cyl('y', (8.4, 8.2), 5.4, 0, 1.5, 'innsnow', sides=7, r2=2.4, caps=(False, True), on=lit(.72), cap=lit(.8), shade=False, name='drift')
    shift = lambda y: -math.sin(math.radians(lean)) * y
    for i, (at_post, at_edge) in enumerate(STRANDS):
        for way, side in ((1, 'east'), (-1, 'west')):
            x = 8 + shift(at_post)
            edge_ = 16 if way > 0 else 0
            with s.only(**{side: True}): frosty(s, [(x + way * .4, at_post, 6.0), ((x + edge_) / 2, (at_post + at_edge) / 2 - .2, 7.1), (edge_, at_edge, 8)], 10 * n + 2 * i + (way > 0))
            with s.only(**{side: False}): s.tube([(x + way * .3, at_post, 6.05), (x + way * 1.5, at_post - .6, 5.9), (x + way * 1.9, at_post - 1.9, 6.1)], .22, 'rubber', sides=3, ends=False)
    return s


def fence_wire():
    s = Thing('pasture_fence_wire', ground=False)
    for i, (_, y) in enumerate(STRANDS):
        with s.only(west=True, east=True): frosty(s, [(0, y, 8), (5.2, y - .45, 8), (10.8, y - .45, 8), (16, y, 8)], 30 + i)
        for way, there, gone in ((1, 'east', 'west'), (-1, 'west', 'east')):      # torn off on one side: it goes down into the snow
            X = lambda x: 8 + way * (x - 8)
            with s.only(**{there: True, gone: False}): frosty(s, [(X(16), y, 8), (X(12.4 - i), y - .9, 8.1), (X(8.4 - 2 * i), y * .46, 8.6 + i), (X(5.2 - i * .8), .25, 9.2 + i)], 40 + 2 * i + (way > 0))
        with s.only(west=False, east=False): frosty(s, [(.6 + i, .3, 5.4 + 4 * i), (5.6, 1.1 - .4 * i, 6.4 + 3 * i), (10.8, .5, 7.6 + 2 * i), (15 - i, .9 - .5 * i, 6.0 + 3.6 * i)], 50 + i)
    return s


@makes('pasture_fence')
def pasture_fence(k):
    """What kept them in: grey posts up to their waist in snow, two slack wires. Posts, and between them one to three blocks of wire; only what faces the same way joins."""
    posts, wire_ = [fence_post(n) for n in (0, 1)], fence_wire()
    together(*posts, wire_, mats=medical.mats)
    for n, s in enumerate(posts): k.solid(f'pasture_fence_post_{n}', s, 'pasture_fence')
    k.solid('pasture_fence_wire', wire_, 'pasture_fence')
    k.state('pasture_fence', {'piece=post': [f'pasture_fence_post_{n}' for n in (0, 1)], 'piece=wire': 'pasture_fence_wire'})
    k.item('pasture_fence', posts[0], None, 'pasture_fence')
    k.shape('pasture_fence', {'piece=post': [(6, 0, 6, 10, 13, 10)], 'piece=wire': [(0, 4, 7, 16, 10, 9)]})
    row = lambda pattern, x0=0: [(f'pasture_fence[facing=north,piece={"post" if c == "p" else "wire"}]', x0 + x, 0, 0) for x, c in enumerate(pattern) if c != ' ']
    k.show('pasture_fence', *row('pwpwwpwwwp')), k.show('pasture_fence ends', *row('p pw wp w'))


# --- The tractor -----------------------------------------------------------------------------------------------------------

COAT = 'coat:#84534a'
AXLE = 36.0, 10.6                                                       # where the big wheels turn: how far back, how high


def lugs(way: int):
    """The tyre of a wheel that has to get through mud: bars that run aslant from the middle to both edges."""
    def on(p: Paint) -> None:
        u = p.x / p.around * 26 + np.abs(p.y / p.h - .5) * 1.5
        m = step(np.abs(u % 1 - .5), .24, .18)
        p.lift(m * .075, flat=True).raise_(m * .8)
        p.lift(-np.clip(p.shift(m, 1, 0) - m, 0, 1) * .05, flat=True)
    return on


def rusted(foot: float = 0, top: float = 0, sides: float = 0, key='r', much: float = .5):
    """Rust that has come in from the edges of a sheet, so many texels deep."""
    def on(p: Paint) -> None:
        near = np.zeros_like(p.x)
        for deep, d in ((foot, p.h - p.y), (top, p.y), (sides, np.minimum(p.x, p.w - p.x))):
            if deep: near = np.maximum(near, np.clip(1 - d / deep, 0, 1))
        f = near * .55 + p.cloud(10, 'rust', key, octaves=4) * .62
        m = step(f, 1.02 - much * .4, 1.06 - much * .4)
        p.lay(BROWN, step(f, .90 - much * .4, 1.0 - much * .4) * .35, .7)
        p.lay(BROWN, m * .92, np.clip(.42 + (p.cloud(4, 'tone', key, octaves=2) - .5) * .5, 0, 1))
    return on


def big_wheel(s, out: int) -> None:
    """One of the two behind. {@code out}: 1 the eastern one, -1 the western."""
    z, y = AXLE
    X = lambda v: 16 + out * v
    a, b = sorted((X(8.0), X(14.4)))
    s.cyl('x', (y, z), 10.6, a, b, 'rubber', sides=14, on=lugs(out), caps=(True, True), name='tyre')
    side = 14.4
    rim = lambda p: (p.lift(-step(np.hypot(p.x - p.w / 2, p.y - p.h / 2), p.w * .32, p.w * .22) * .06, flat=True), rusted(4, 4, 4, 'rim', .8)(p),
                     [bolt(p, p.w / 2 + math.cos(i * 1.2566) * p.w * .2, p.h / 2 + math.sin(i * 1.2566) * p.w * .2, 1.1) for i in range(5)])
    c, d = sorted((X(side - .3), X(side + .15)))
    s.cyl('x', (y, z), 6.6, c, d, 'coat:#a89f88', sides=10, cap=rim, caps=(out < 0, out > 0), name='rim')
    c, d = sorted((X(side), X(side + .9)))
    s.cyl('x', (y, z), 1.9, c, d, 'cast', sides=8, name='hub')


def wing(s, out: int) -> None:
    """The mudguard over a big wheel: five bends of sheet iron, and the wall of it beside the seat."""
    z, y = AXLE
    X = lambda v: 16 + out * v
    r = 12.0
    arc = [(z - r * math.cos(math.radians(a)), y + r * math.sin(math.radians(a))) for a in (12, 40, 68, 96, 124)]
    for i, ((za, ya), (zb, yb)) in enumerate(zip(arc, arc[1:])):
        q = [(X(7.2), ya, za), (X(14.8), ya, za), (X(14.8), yb, zb), (X(7.2), yb, zb)]
        drawn(s, q, COAT, (X(11), y, z), on=rusted(4 * (i == 0), 4 * (i == 0), 5, ('w', i, out), .85), name=f'wing {i}')
        drawn(s, q, 'browned', (X(11), 60, z), name=f'wing {i} in')
        if 0 < i < 3:                                                   # snow on what is level
            h = (0, 1.8, 1.8, 0)
            at_ = lambda x, zz, yy, up: (X(x), yy + up, zz)
            ha, hb = h[i] * (i != 1) + (.3 if i == 1 else 0), h[i] * (i != 2) + (.5 if i == 2 else 0)
            t = [at_(7.3, za, ya, ha), at_(14.6, za, ya, ha), at_(14.6, zb, yb, hb), at_(7.3, zb, yb, hb)]
            f = [at_(7.3, za, ya, -.1), at_(14.6, za, ya, -.1), at_(14.6, zb, yb, -.1), at_(7.3, zb, yb, -.1)]
            mid = (X(11), y, z)
            s.bent(t, 'innsnow', mid, on=lit(.82), shade=False, name='on the wing')
            for j in range(4):
                k = (j + 1) % 4
                if (i, j) in ((1, 2), (2, 0)): continue                 # there it goes on
                s.bent([t[j], t[k], f[k], f[j]], 'innsnow', tuple(np.mean(t + f, 0)), on=lit(.56), shade=False, name='on the wing, side')
    wall = [(X(7.2), yy, zz) for zz, yy in arc] + [(X(7.2), y + 1.5, z + 5.5), (X(7.2), y + 1.0, z - 9)]
    drawn(s, wall, COAT, (X(11), y, z), on=rusted(8, 3, 0, 'wall', .75), name='wing wall')
    drawn(s, wall, 'browned', (X(-20), y, z), name='wing wall in')


def grille(p: Paint) -> None:
    k = p.k
    p.lay('#23272a', p.box(1.4 * k, 1.6 * k, p.w - 1.4 * k, p.h - 1.0 * k, .2))
    for x in np.arange(2.2 * k, p.w - 1.6 * k, 1.1 * k): p.lay('#8a8576', p.box(np.floor(x), 1.6 * k, np.floor(x) + 1, p.h - 1.0 * k, .1) * .85)
    p.lay('#b9b19a', p.box(p.w * .5 - .4 * k, 1.2 * k, p.w * .5 + .4 * k, p.h - .8 * k, .1))
    rusted(6, 2, 2, 'grille', .6)(p)


def flanked(p: Paint) -> None:
    """The side of the bonnet: a pale flash along it, slots for the heat, rust from below."""
    k = p.k
    p.lay('#b9b19a', p.box(-9, 1.5 * k, p.w + 9, 2.6 * k, .1) * (1 - p.patches(.3, 9, 'flash', edge=.08) * .9), of='paint')
    for x in np.arange(p.w * .28, p.w * .74, 1.7 * k): p.lift(-p.box(np.floor(x), 4.2 * k, np.floor(x) + 2, p.h - 1.8 * k, .1) * .2), p.lift(p.box(np.floor(x) + 2, 4.2 * k, np.floor(x) + 3, p.h - 1.8 * k, .1) * .05, flat=True)
    rusted(10, 3, 5, 'side', .85)(p)


def tractor():
    s = Thing('farm_tractor', dirt=.6)
    z, y = AXLE
    for out in (1, -1): big_wheel(s, out), wing(s, out)
    s.cyl('x', (y, z), 2.6, 8.2, 23.8, 'cast', sides=8, caps=(False, False), name='axle')
    # All of it stands on its big wheels and has gone down in front, where the ground gave way under the snow.
    with s.turned(('x', -8.5, (16, y, z))):
        s.box((12.4, 6.6, 25), (19.6, 14.6, 41.4), 'cast', on={'side': rusted(4, 0, 3, 'gear', .5)}, name='gear box')
        s.box((12.9, 5.6, 7), (19.1, 13.4, 25), 'cast', on={'side': rusted(6, 0, 2, 'engine', .6)}, name='engine')
        bonnet = [(20.9, 13.0), (20.9, 20.4), (19.2, 22.2), (12.8, 22.2), (11.1, 20.4), (11.1, 13.0)]
        prism(s, 'z', bonnet, 4.6, 25.4, COAT, on={0: flanked, 4: flanked, 1: rusted(0, 0, 6, 'edge', .8), 3: rusted(0, 0, 6, 'edge2', .8), 2: rusted(3, 3, 2, 'top', .5), 6: grille, 7: rusted(4, 2, 2, 'back', .4)})
        snow = [(19.9, 21.0), (20.0, 23.1), (17.6, 24.3), (14.2, 24.1), (12.0, 22.9), (12.1, 21.0)]
        prism(s, 'z', snow, 5.0, 23.6, 'innsnow', on={0: lit(.5), 1: lit(.72), 2: lit(.84), 3: lit(.72), 4: lit(.52), 6: lit(.5), 7: lit(.5)}, skip=(5,))
        for x in (9.4, 22.6):                                           # lamps, one of them blind
            s.cyl('z', (x, 18.6), 2.0, 5.4, 8.6, COAT, sides=8, r2=1.5, caps=(True, True), cap=(lambda p, x=x: p.lay('#b4b8ae' if x < 16 else '#262a2c', p.disc(p.w / 2, p.h / 2, p.w * .37, .4))), name='lamp')
            s.box((min(x, 16), 16.2, 6.6), (max(x, 16), 17.0, 7.6), 'browned', skip=('down',), name='lamp arm')
        s.cyl('y', (14.0, 15.6), 1.05, 21.8, 31.4, 'browned', sides=6, caps=(False, True), cap=lambda p: p.lay('#141516', p.disc(p.w / 2, p.h / 2, p.w * .32, .3)), name='exhaust')
        s.cyl('y', (14.0, 15.6), 1.6, 24.4, 28.6, 'browned', sides=6, name='silencer')
        # Where one sat: the panel, the wheel, two levers, the seat on its spring.
        s.box((11.6, 19.6, 25.4), (20.4, 24.2, 27.0), 'coat:#4a4f4c', on={'south': lambda p: [(p.lay('#141617', p.disc(p.w * u, p.h * .42, p.h * .24, .3)), p.lay('#a9a690', p.disc(p.w * u, p.h * .42, p.h * .17, .3))) for u in (.28, .68)], 'up': lies(.8, 'panel')}, name='panel')
        s.tube([(16, 20.0, 27.0), (16, 26.0, 31.0)], .55, 'cast', sides=5)
        with s.turned(('x', 34, (16, 26.2, 31.2))):
            ring(s, 'y', (16, 26.2, 31.2), 4.2, .5, 'rubber', n=10, sides=4)
            for a in (90, 210, 330): s.tube([(16, 26.2, 31.2), (16 + 4 * math.cos(math.radians(a)), 26.2, 31.2 + 4 * math.sin(math.radians(a)))], .3, 'cast', sides=3, ends=False)
        for x, lean in ((13.2, .8), (18.8, -.4)):
            s.tube([(x, 14.4, 29.6), (x + lean, 20.0, 31.2)], .3, 'cast', sides=4), s.box((x + lean - .6, 19.6, 30.6), (x + lean + .6, 21.0, 31.8), 'rubber', name='knob')
        s.box((14.8, 14.4, 38.4), (17.2, 17.8, 40.6), 'browned', skip=('down',), name='spring')
        s.box((11.8, 17.6, 34.0), (20.2, 18.8, 41.4), COAT, on={'side': rusted(2, 0, 3, 'pan', .6)}, name='seat')
        with s.turned(('x', 9, (16, 18.8, 41.4))): s.box((12.2, 18.4, 40.4), (19.8, 24.4, 41.4), COAT, on={'side': rusted(4, 4, 4, 'rest', .95)}, name='rest')
        s.cyl('y', (16.1, 37.4), 5.1, 18.7, 20.6, 'innsnow', sides=4, r2=4.3, caps=(False, False), on=lit(.56), shade=False, name='on the seat')
        s.cyl('y', (16.1, 37.6), 4.3, 20.6, 22.2, 'innsnow', sides=4, r2=2.1, caps=(False, True), on=lit(.72), cap=lit(.84), shade=False, name='on the seat, above')
        for x0, x1 in ((8.6, 12.4), (19.6, 23.4)): s.box((x0, 10.0, 24.6), (x1, 10.9, 31.4), 'browned', on={'up': lies(.7, ('plate', x0))}, name='step')
        s.box((9.6, 8.6, 5.4), (22.4, 11.4, 8.4), 'cast', name='front axle')
        for a, b in ((6.2, 9.6), (22.4, 25.8)): s.cyl('x', (8.4, 7.0), 5.4, a, b, 'rubber', sides=10, cap=lambda p: (p.lay('#9a917b', p.disc(p.w / 2, p.h / 2, p.w * .3, .4)), rusted(4, 4, 4, 'small', .8)(p)), name='small wheel')
    for x in (11.6, 20.4): s.tube([(x, 9.2, 41.0), (x + (x - 16) * .12, 6.6, 46.6)], .7, 'browned', sides=4)      # what the plough hung on
    # The snow it went down in: higher before it than behind.
    banked(s, 16.2, 10.6, 15.8, 12.6, 11.6, 7), banked(s, 5.6, 35.4, 5.4, 11.4, 4.2, 8), banked(s, 26.6, 36.6, 5.2, 10.8, 5.0, 9), banked(s, 15.6, 40.4, 7.4, 6.6, 3.0, 10)
    return s


def banked(s, x: float, z: float, a: float, b: float, high: float, key: int) -> None:
    """A heap of snow in three steps, each less steep than the last."""
    r = np.random.default_rng([8, key])
    k_ = r.uniform(.84, 1.0, 9)
    ring_ = lambda f, y, h: [(min(31.9, max(.1, x + a * f * k * math.cos(v))), y * q, min(47.9, max(.1, z + b * f * k * math.sin(v)))) for v, k, q in zip(np.arange(9) * 2 * math.pi / 9 + .2, k_, h)]
    rows = [ring_(1, 0, np.ones(9)), ring_(.82, high * .5, r.uniform(.8, 1.2, 9)), ring_(.5, high * .88, r.uniform(.88, 1.1, 9))]
    mid = (x, -4, z)
    for n, (low, up) in enumerate(zip(rows, rows[1:])):
        for i in range(9):
            j = (i + 1) % 9
            s.bent([low[i], low[j], up[j], up[i]], 'innsnow', mid, on=lit((.6, .76)[n]), shade=False, name=f'bank {n} {i}')
    top = (x, high, z)
    for i in range(9): s.bent([rows[2][i], rows[2][(i + 1) % 9], top], 'innsnow', mid, on=lit(.86), shade=False, name=f'bank top {i}')


@makes('farm_tractor')
def farm_tractor(k):
    """The farm's tractor, small and old and red once, where it stuck on its last way out: down to the axle in front, snow on the bonnet, the seat and the wings."""
    k.big('farm_tractor', (2, 2, 3), tractor(), shape=[(1, 0, 25, 9, 23, 47), (23, 0, 25, 31, 23, 47), (9, 0, 25, 23, 20, 42), (11, 0, 4, 21, 21, 25), (1, 0, 1, 31, 10, 22)])
