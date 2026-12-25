"""The walls of the timber houses by the hot springs, and the stone of the valley they stand on.

The wall is white plaster gone grey and yellow between dark timbers. It frames itself: a beam where it ends above and below, a
post where it ends at the side, a thin post every fourth block between, so the same block is a facade of small panels outside
and a quiet room inside. The timbers are narrow faces a little before the plaster, only where there are any ({@link framed}): a
block in the middle of a wall costs its one face a side. Their grain runs on over many blocks.

The stone is one block with two looks: broad worn flags from above, snow in their joints; round stones fitted to each other
from the side, as the river's walls are built."""
from __future__ import annotations

import math

import numpy as np

from ..few import STEP
from ..solid import num
from ..surface import SS, Paint, Tone, step
from . import makes
from .shrine import OLDWOOD
from .snow import SNOW
from .stone import ends, gaps, hue, pieces, slabs, worn
from .surfaces import OTHER, UP_RIGHT, _block
from .town import SIDES, at, cells, cube, like, model, tex

SHIKKUI = Tone('#6e6a61', '#918c82', '#b1aba0', '#c9c3b7', '#d9d3c8', of='plaster')      # lime plaster that was white
YELLOWED = Tone('#887758', '#a69472', '#c2b18f', of='plaster')            # what damp leaves in it
SOOTY = Tone('#504e49', '#6b6963', '#87847c', of='plaster')
RAIN = Tone('#665a47', '#857660', '#a19278', of='plaster')               # what water carried down over it
CLAY = Tone('#554836', '#6f604a', '#8a795f', '#a29177', '#b8a98f', of='soil')            # the coat under it: earth and chopped straw
CANE = Tone('#4d4436', '#6c614d', '#8b7f66', '#a69a80', of='wood')        # split bamboo, tied into a lattice
HOLLOW = Tone('#1f1c18', '#2b2721', '#3a342c', of='hole')
SHADE = Tone('#757062', '#8b8576', of='plaster')
COBBLE = Tone('#2f2e2b', '#454440', '#5b5a55', '#72706a', '#8a8881', '#a19f97', of='stone')
FLAG = Tone('#3b3a37', '#53524d', '#6b6963', '#827f78', '#98958d', '#aca9a0', of='stone')

BAND, THIN = 3.0, 2.0                                                   # a timber's width where the wall ends, and that of the posts between (sixteenths)
CAST = .5                                                               # the strip of shadow painted beside it
POST, BEAM, TIE = .4, .3, .2                                            # how far before the plaster they lie: each hides the next where they meet
BACK = .2                                                               # a post's side lies so far behind its front's edge: the frames of doors end where the front does
EVERY = 2                                                               # how many blocks from one thin post to the next

ENDS = ((True, True), (True, False), (False, True), (False, False))     # whether the wall goes on above, and below


# --- Timber ------------------------------------------------------------------------------------------------------------


def timber(bw: int, bh: int, key: str, up: bool, t: float = .47, silver: float = .4) -> Paint:
    """Old squared timber, its grain down the sheet or across it: the soft wood washed out, silver where rain got at it, split here and there."""
    p = Paint(bw, bh, 'inn timber', key)
    x, wide, long = (p.x, p.w, p.h) if up else (p.y, p.h, p.w)
    a = dict(stretch=10) if up else dict(stretch=1 / 10)
    turn = lambda f: 2 * math.pi * round(f * wide / 2 / math.pi) / wide     # rings that meet at the sheet's border
    bend = (p.cloud(30, 'bend', octaves=2, stretch=3 if up else 1 / 3) - .5) * 8
    ring = np.sin((x + bend) * turn(1.0)) * .5 + np.sin((x + bend * 1.5) * turn(2.3) + 1) * .3
    p.fill(OLDWOOD, np.clip(t + ring * .11 + (p.cloud(3.4, 'grain', octaves=3, **a) - .5) * .34 + (p.cloud(40, 'broad', octaves=2) - .5) * .2, 0, 1))
    p.lay(Tone('#6b665b', '#857f73', '#9b9588', of='wood'), step(p.cloud(12, 'silver', octaves=3, **a), .5, .95) * silver, .45)
    r = p.rng('splits')
    lines = []
    for _ in range(round(wide * long / 520)):
        c, s, z = r.random() * wide, r.random() * long, r.uniform(10, 34)
        q = [(c + r.normal(0, .5) * math.sin(math.pi * f), s + z * f) for f in np.linspace(0, 1, 5)]
        lines.append([v if up else v[::-1] for v in q])
    m = p.draw(lambda d, to: [d.line([to(*v) for v in q], fill=255, width=round(.85 * SS)) for q in lines], .1)
    p.lift(-m * .1)
    return p


def edge(p: Paint, c: np.ndarray, at: float, by: float) -> None:
    """A line one texel wide, its middle {@code at}: a timber's lit or shaded edge."""
    p.lift(step(np.abs(c - at), .75, .45) * by, flat=True)


def upright(key: str, wide: float) -> Paint:
    """A timber along each side of the block, light from the left; what lies between them no one sees."""
    p = timber(4, 8, key, True)
    u, w = p.x % 32, wide * 2
    edge(p, u, .5, -.1), edge(p, u, w - .5, -.075), edge(p, u, 32 - w + .5, .055), edge(p, u, 31.5, -.12)
    p.lay(SHADE, step(np.abs(u - w - .5), .55, .45), .35)
    return p


def level() -> Paint:
    """The same lying: a beam at the top of the block, its shadow on the wall below it, and a sill at the foot."""
    p = timber(8, 4, 'beams', False)
    v = p.y % 32
    edge(p, v, .5, -.1), edge(p, v, BAND * 2 - .5, -.085), edge(p, v, 32 - BAND * 2 + .5, .07), edge(p, v, 31.5, -.12)
    p.lay(SHADE, step(np.abs(v - BAND * 2 - .5), .55, .45), .1)
    p.lay(SHADE, step(np.abs(v - BAND * 2 - 1.5), .55, .45), .8)
    return p


def plate() -> Paint:
    """The wall from above and from below, as a joined set: the timber it ends in, a post's width between two boards, along the way the wall goes."""
    p = Paint(4, 4, 'inn plate', wrap=False)
    one = lambda q: np.tile(q.lab[:32 * SS, :32 * SS], (4, 4, 1))
    along, across = timber(1, 1, 'plate', False), timber(1, 1, 'plate', True)
    n = (p.x // 32 + 4 * (p.y // 32)).astype(int)
    u, v = p.x % 32, p.y % 32
    north, east, south, west = ((n & b) > 0 for b in (1, 2, 4, 8))
    up = (north | south) & ~(east | west)
    p.lab = np.where(up[..., None], one(across), one(along))
    c = np.where(up, u, v)
    p.joint(np.maximum(step(np.abs(c - 7.5), .75, .4), step(np.abs(c - 23.5), .75, .4)), .15, .5)
    for d, there in ((v, north), (32 - u, east), (32 - v, south), (u, west)): p.lift(-step(d, 1.2, .8) * ~there * .08, flat=True)
    return p


# --- The wall ------------------------------------------------------------------------------------------------------------


def piece(f: str, a0: float, a1: float, b0: float, b1: float, out: float, texture: str, free: bool = False) -> dict:
    """A part of a side of the block, {@code a} to the right and {@code b} down as one looks at it, {@code out} before it. {@code free}: it
    reaches out of the block, where the soft shade of corners cannot be reckoned."""
    along, back = {'north': (0, True), 'south': (0, False), 'west': (2, False), 'east': (2, True)}[f]
    lo, hi, deep = [0, 16 - b1, 0], [0, 16 - b0, 0], -out if f in ('north', 'west') else 16 + out
    lo[along], hi[along] = (16 - a1, 16 - a0) if back else (a0, a1)
    lo[2 - along] = hi[2 - along] = deep
    return {'from': [num(c) for c in lo], 'to': [num(c) for c in hi], 'faces': {f: {'texture': texture, 'cullface': f}}, **({'neoforge_data': {'ambient_occlusion': False}} if free else {})}


def lid(f: str, end: str, a0: float, a1: float, y: float, out: float, texture: str) -> dict:
    """What closes the gap between a timber before side {@code f} and the wall, from above or below, or one looks in behind it."""
    along, back = {'north': (0, True), 'south': (0, False), 'west': (2, False), 'east': (2, True)}[f]
    lo, hi = [0, y, 0], [0, y, 0]
    lo[along], hi[along] = (16 - a1, 16 - a0) if back else (a0, a1)
    lo[2 - along], hi[2 - along] = (-out, 0) if f in ('north', 'west') else (16, 16 + out)
    return {'from': [num(c) for c in lo], 'to': [num(c) for c in hi], 'faces': {end: {'texture': texture, 'cullface': end}}}


def flank(f: str, a: float, out: float, texture: str) -> dict:
    """The same at a post's side, {@code a} to the right, towards the wall's middle: seen when one looks along the wall."""
    along, back = {'north': (0, True), 'south': (0, False), 'west': (2, False), 'east': (2, True)}[f]
    c = 16 - a if back else a
    lo, hi = [c, 0, c], [c, 16, c]
    lo[2 - along], hi[2 - along] = (-out, 0) if f in ('north', 'west') else (16, 16 + out)
    way = (('west', 'east'), ('north', 'south'))[along // 2][c < 8]
    return {'from': [num(v) for v in lo], 'to': [num(v) for v in hi], 'faces': {way: {'texture': texture, 'cullface': f}}}


def framed(more: float = 0) -> list[dict]:
    """The timbers of a wall that knows only which of its six neighbours is itself. {@code more}: a hair further out or in, for a wall that
    stands beside another of these. A post beside an opening goes on past its corner, for the block that lies aslant there does not know of it.
    The posts between stand at a block's western or northern edge, where an opening has its own: above and below that they go on in one line."""
    post, beam, tie, parts = POST + more, BEAM + more, TIE + more, []
    for f in SIDES:
        right = UP_RIGHT[f][1]
        for end, y, b in (('up', 15.8, (.2, BAND + 2 * CAST)), ('down', .2, (16 - BAND, 15.8))):      # its lid under a post's in the same corner, and both under the top of a block beside it
            parts.append({'when': {f: False, end: False}, 'elements': [piece(f, 0, 16, *b, beam, '#beam'), lid(f, end, 0, 16, y, beam, '#beam')]})
        for s in (right, OTHER[right]):                                 # the neighbour that is something else
            a, edge_ = ((16 - BAND, 16 + post), 16 - BAND + BACK) if s == right else ((-post, BAND + CAST), BAND - BACK)
            within = max(a[0], 0), min(a[1], 16)
            for up, down in ENDS:
                els = [piece(f, *a, 0 if up else .1, 16 if down else 15.9, post, '#post'), flank(f, edge_, post, '#post')]
                els.append(piece(f, *a, -BAND, 0, beam, '#post', True) if up else lid(f, 'up', *within, 15.9, post, '#post'))
                els.append(piece(f, *a, 16, 16 + BAND, beam, '#post', True) if down else lid(f, 'down', *within, .1, post, '#post'))
                parts.append({'when': {f: False, s: False, 'up': up, 'down': down}, 'elements': els})
        s, axis = ('west', 'x') if f in ('north', 'south') else ('north', 'z')
        a = (16 - THIN, 16) if s == right else (0, THIN + CAST)
        for up, down in ENDS:                                           # no longer than the beams that hide its ends
            parts.append({'when': {f: False, s: True, 'up': up, 'down': down}, 'every': [axis, EVERY, 0], 'elements': [piece(f, *a, 0 if up else .2, 16 if down else 15.8, tie, '#tie')]})
    return parts


def spread(p: Paint, key: str, n: int) -> dict:
    """Where {@code n} runs start: each in a column and at a height of its own, far from those of the columns beside it, or two would make one
    broad stain."""
    r, k = p.rng('spread', key), np.arange(n)
    return {'xs': (k + r.random(n)) * p.w / n, 'top': (np.argsort(np.argsort(k * .618034 % 1)) + r.random(n)) * p.h / n}


def plastered(key: str) -> Paint:
    """Lime plaster nobody has whitened for thirty years, yellowed and grey. One tone carries the wall, in the middle of one of the few steps
    there are: what is broad stays within it, or it would come out as blots. Only narrow runs and pits leave it, all of them quiet: whatever
    one could know again would be there every eight blocks."""
    p = Paint(8, 8, 'inn plaster', key).fill(SHIKKUI, .7).lay(YELLOWED, .22, .85)
    p.lift((p.cloud(70, 'broad', octaves=2, stretch=4) - .5) * .006 + (p.cloud(22, 'mid', octaves=3, stretch=4) - .5) * .008 + (p.cloud(8, 'rain', octaves=3, stretch=8) - .5) * .014)
    p.lift((p.cloud(6, 'float', octaves=3, stretch=.7) - .5) * .01 + (p.cloud(1.5, 'sand', octaves=2) - .5) * .03)
    p.lift(23 * STEP - .002 - np.median(p.lab[..., 0]), flat=True)           # a little less, for beside dark timber it is made lighter
    p.lift(-p.spots('pit', count=260, size=(.3, .6)) * .06)
    p.lift(p.runs('washed', **spread(p, 'washed', 22), length=(24, 90), width=(2, 5), soft=1.2) * .032, flat=True)
    p.lay(RAIN, p.runs('long', **spread(p, 'long', 60), length=(20, 80), width=(1.5, 4), soft=1.2) * .2, .5)
    p.lay(RAIN, p.runs('thin', **spread(p, 'thin', 34), length=(20, 80), width=(.8, 2), soft=.5) * .22, .4)
    return p


def behind(p: Paint, rows: np.ndarray, beside: np.ndarray) -> None:
    """Dark behind a beam, for from above or below one sees a hair of that. {@code beside}: the row next to it, on the block's other
    border: made as much darker as sharpening will make it lighter, or it would be a line."""
    p.lay(OLDWOOD, rows, .25)
    p.lift(beside * -.036, flat=True)


def below_beam(p: Paint) -> None:
    """What ran down from the beam, block by block and kept within each."""
    xs, tops = [], []
    for x, y, g in cells(p, 'beam'):
        for _ in range(int(g.choice([0, 1, 2, 2, 4]))):
            xs.append(x + g.uniform(9, 23)), tops.append(y + 5)
    p.lay(SOOTY, p.runs('beam', xs=xs, top=tops, length=(6, 25), width=(1, 4), soft=.9) * .3, .35)
    p.lay(YELLOWED, p.runs('beam wide', xs=xs[::3], top=tops[::3], length=(5, 15), width=(5, 11), soft=2.2) * .4, .3)
    behind(p, p.y % 32 < 4, p.y % 32 > 31)


def above_sill(p: Paint) -> None:
    """Dust and damp above the sill."""
    up, u = 32 - p.y % 32, p.x % 32
    n = p.cloud(14, 'sill', octaves=4)
    p.lay(SOOTY, step(up, 7 + 13 * n, 5) * step(np.minimum(u, 32 - u), -2, 9) * .24, .4)
    behind(p, up < 4, up > 31)


def fallen(p: Paint) -> None:
    """The plaster off in places: first the white coat, then the clay behind it, down to the lattice of split bamboo it was pressed on."""
    n, fine = p.cloud(44, 'off', octaves=5, rough=.58), p.cloud(6, 'bite', octaves=3)
    r, near = p.rng('where'), np.zeros_like(n)                          # one place in every eight blocks or so, that a panel of a few has its share
    for i in range(9):
        x, y = (i % 3 + r.uniform(.25, .75)) * p.w / 3, (i // 3 + r.uniform(.25, .75)) * p.h / 3
        if not i: x, y = 19, 14                                         # the first block of the sheet is what one holds in the hand
        dx, dy = (p.x - x + p.w / 2) % p.w - p.w / 2, (p.y - y + p.h / 2) % p.h - p.h / 2
        near = np.maximum(near, np.exp(-((dx / r.uniform(24, 46)) ** 2 + (dy / r.uniform(20, 40)) ** 2)) * (1 if i else 1.5))
    n = n * .62 + near * .42 + (fine - .5) * .04
    q = np.quantile(n, .69)
    off = step(n, q, q + .006)
    m = p.cloud(34, 'through', octaves=4, rough=.5) + (fine - .5) * .07 + (n - q) * 1.1
    inside = m[off > .5]
    through = off * step(m, np.quantile(inside, .52), np.quantile(inside, .52) + .008)
    # cracks out of the holes, and the coat that has come loose round them
    r = p.rng('cracks')
    lines = np.zeros_like(n)
    rim = np.argwhere(np.abs(n - q) < .004)
    for i in range(30):
        y, x = rim[int(r.integers(len(rim)))] / SS
        lines = np.maximum(lines, p.crack(x, y, r.uniform(16, 60), r.random() * 360, i, width=.75, wander=.34, fork=.13))
    loose = step(np.abs(n - (q - .035)), .006, .002) * step(p.cloud(24, 'loose', octaves=2), .45, .6)
    lines = np.maximum(lines, loose * .8) * (1 - off)
    p.lift(-lines * .2).raise_(-lines * .5)
    p.lift(np.clip(p.shift(lines, .9, .9) - lines, 0, 1) * (1 - off) * .035, flat=True)
    p.lay(YELLOWED, step(n, q - .09, q) * (1 - off) * .3, .35)
    # the clay
    grain, grit = p.cloud(7, 'grain', octaves=4, rough=.6), p.cloud(1.7, 'grit', octaves=2)
    p.lay(CLAY, off, np.clip(.5 + (grain - .5) * .42 + (grit - .5) * .2, 0, 1)).raise_(-off * .5)
    r = p.rng('straw')
    bits = [(r.random() * p.w, r.random() * p.h, r.random() * 3.14, r.uniform(1, 2.2)) for _ in range(900)]
    m = p.draw(lambda d, to: [d.line([to(x, y), to(x + math.cos(a) * z, y + math.sin(a) * z)], fill=255, width=round(.6 * SS)) for x, y, a, z in bits])
    p.lift(m * off * .07, flat=True)
    # the lattice: canes across, every fourth texel, each its own shade; uprights behind them; black where nothing is left
    wob = (p.cloud(26, 'sag', octaves=2, stretch=.4) - .5) * 1.5
    y = p.y + wob
    row = np.floor(y / 4).astype(int) % (p.h // 4)
    own = p.rng('canes').random((p.h // 4, p.w // 32))[row, (np.floor((p.x + row * 13) / 32).astype(int)) % (p.w // 32)]
    cane = step(np.abs(y % 4 - 2), 1.5, 1.1) * (own > .12)
    stake = step(np.abs((p.x + wob * .6) % 16 - 8), 1.5, 1.1)
    p.lay(HOLLOW, through, .4).raise_(-through * .9)
    p.lay(CANE, stake * through, .3).raise_(stake * through * .3)
    p.lay(CANE, cane * through, np.clip(.36 + own * .46 + (1.6 - y % 4) * .1 + (p.cloud(4, 'fibre', octaves=2, stretch=.2) - .5) * .3, 0, 1)).raise_(cane * through * .6)
    lumps = through * p.patches(.2, 9, 'lumps', edge=.05)               # clay that still sits between them
    p.lay(CLAY, lumps, np.clip(.34 + (grain - .5) * .5, 0, 1)).raise_(lumps * .5)
    # depth: each edge throws its shadow in, and is bright where it looks up
    for mask, deep, by in ((off, .13, 1.0), (through, .14, 1.2)):
        p.lift(-np.clip(mask - p.shift(mask, .6 * by, 1.2 * by), 0, 1) * deep, flat=True)
        p.lift(-np.clip(mask - p.shift(mask, 1.3 * by, 2.6 * by), 0, 1) * deep * .4, flat=True)
    lip = np.clip(off - p.shift(off, -.5, -.9), 0, 1)
    p.lay(SHIKKUI, lip * .85, .8)
    p.lift(np.clip(through - p.shift(through, -.4, -.8), 0, 1) * .07, flat=True)
    # clay that rain has carried down over the white below
    foot = np.argwhere((off[:-2 * SS] > .5) & (off[2 * SS:] < .5))
    at_ = foot[p.rng('washed').integers(len(foot), size=46)] / SS
    p.lay(CLAY, p.runs('washed', xs=[a[1] for a in at_], top=[a[0] + 1 for a in at_], length=(6, 30), width=(1.4, 5), soft=1) * (1 - off) * .4, .3)


@makes('inn_wall', 'inn_wall_worn')
def inn_wall(k):
    """Plaster between timbers, and the same where it has come down."""
    shared = {'post': tex(k, 'inn_wall_post', upright('posts', BAND)), 'tie': tex(k, 'inn_wall_tie', upright('ties', THIN)), 'beam': tex(k, 'inn_wall_beam', level()), 'plate': tex(k, 'inn_wall_plate', plate())}
    laid = {'post': (4, 8), 'tie': (4, 8), 'beam': (8, 4), 'plate': 'joined'}
    for id, more in (('inn_wall', 0), ('inn_wall_worn', -.05)):
        side = plastered(id)
        if more: fallen(side)
        looks, coat = {'side': tex(k, id, side)}, []
        for name, ends_ in (('top', (below_beam,)), ('foot', (above_sill,)), ('only', (below_beam, above_sill))):      # only: a course of one, over a door
            q = like(side)
            for fn in ends_: fn(q)
            looks[name] = tex(k, f'{id}_{name}', q)
        for name, (up, down) in zip(('side', 'foot', 'top', 'only'), ENDS):
            coat.append({'when': {'up': up, 'down': down}, 'elements': [cube({f: f'#{name}' for f in SIDES})]})
        model(k, id, {**looks, **shared}, {**{n: (8, 8) for n in looks}, **laid}, [cube({'up': '#plate', 'down': '#plate'})], parts=coat + framed(more))
        k.state(id, {'': id}, False)
        k.show(id, *[(id, x, y, z) for x in range(6) for y in range(3) for z in range(4) if (z == 0 or x == 0) and not (z == 0 and x in (2, 3) and y == 1)])


# --- The stone of the valley ---------------------------------------------------------------------------------------------


def cobbles(p: Paint) -> None:
    """A river's wall: round stones as they came out of its bed, each set into the hollow between two others, no mortar one sees."""
    far, light, ridge, own = pieces(p, 'cobbles', 17, 15, .13, 2.1, .5, 1.0, faces=5, steep=.6)
    for d in (2, 3, 4, 5):                                              # corners round, and a hole where three meet
        far = (np.minimum(far, 6) * 2 + sum(np.roll(far, q * d, ax) for q in (-1, 1) for ax in (0, 1))) / 6
    far = np.maximum(far - .3, 0) * 1.2
    p.fill(COBBLE, np.clip(.66 + (own(1) - .5) * .26 + (light - .56) * .4, 0, 1))
    hue(p, own(2), .0025)
    p.lift((p.cloud(4, 'grain', octaves=3) - .5) * .05 + (p.cloud(60, 'broad', octaves=2) - .5) * .04, flat=True)
    worn(p, far, .12, .14, 3.6)
    gaps(p, far, 'cobbles', .4, 1.0, .55, 12)
    p.lay(Tone('#2c2c2a', '#3f3f3c', of='damp'), p.runs('wet', count=8, length=(40, 130), width=(5, 15), soft=2.4) * .26, .6)


def flags(p: Paint) -> None:
    """The street: grey flags no two alike, trodden flat; snow in their joints, and in patches where nobody has gone."""
    far, light, ridge, own = pieces(p, 'flags', 32, 25.6, .22, 3.3, .6, 2.0, faces=3, steep=.12)
    p.fill(FLAG, np.clip(.52 + (own(1) - .5) * .26 + (light - .57) * .4, 0, 1))
    hue(p, own(2), .0015)
    p.lift((p.cloud(11, 'worn', octaves=4) - .5) * .05 + (p.cloud(2.6, 'grain', octaves=3) - .5) * .045, flat=True)
    worn(p, far, .06, .09, 2)
    gaps(p, far, 'flags', .6, 1.3, .8, 14, deep=1)
    for i in range(7):
        r = p.rng('crack', i)
        p.lift(-p.crack(r.random() * p.w, r.random() * p.h, r.uniform(14, 34), r.random() * 360, i, width=.8, wander=.25, fork=.08) * .14)
    # the wind fills the joints, here to the brim and there not at all, and lays a few thin drifts that begin in them
    much = step(p.cloud(40, 'where', octaves=3), .16, .8)
    n = p.cloud(9, 'lies', octaves=3)
    deep = .2 + 4.2 * much * n ** 1.6
    joint = step(far, deep + .3, deep - .3) * step(much, .1, .24)
    lies = p.cloud(28, 'drift', octaves=4, rough=.55) + step(far, 5, 0) * .1
    q = np.quantile(lies, .925)
    dust, drift = step(lies, q - .05, q - .03), step(lies, q, q + .02)
    p.lay(SNOW, dust * (1 - drift) * .55, .1)                           # its thin edge, through which one sees the stone
    snow = np.maximum(joint, drift)
    p.lift(-np.clip(p.shift(snow, .5, .9) - snow, 0, 1) * .07, flat=True)
    p.lay(SNOW, snow, np.clip(.5 + drift * .2 + (p.cloud(3, 'lit', octaves=3) - .5) * .26, 0, 1), up=.5)


def nosing() -> Paint:
    """The front edge of a step, where feet have rounded it."""
    p = Paint(4, 4, 'valley nosing').fill(FLAG, .68)
    p.lift((p.cloud(9, 'mid', octaves=3) - .5) * .1 + (p.cloud(2, 'fine', octaves=2) - .5) * .05, flat=True)
    return p


def risers() -> Paint:
    """The sides of steps and low kerbs: a course of squared stones half a block high, their corners long gone."""
    p = Paint(8, 2, 'valley risers')
    r = p.rng('ends')
    far, u, v, who, n = slabs(p, [(y, y + 16, ends(r, p.w, 20, 40)) for y in range(0, p.h, 16)], 4.2, 1.3)
    own, tint = r.random(n)[who], r.random(n)[who]
    p.fill(FLAG, np.clip(.56 + (own - .5) * .3, 0, 1))
    hue(p, tint, .002)
    p.lift((p.cloud(8, 'grain', octaves=4, rough=.6) - .5) * .09 + (p.cloud(2.2, 'grit', octaves=2) - .5) * .04, flat=True)
    worn(p, far, .1, .13, 3.2)
    gaps(p, far, 'risers', .3, 1.1, .5, 9, deep=1)
    return p


@makes('valley_stone', 'valley_stone_slab', 'valley_stone_stairs')
def valley_stone(k):
    side, up = Paint(8, 8, 'valley_stone'), Paint(8, 8, 'valley_stone', 'up')
    cobbles(side), flags(up)
    _block(k, 'valley_stone', side, up, edge=nosing(), stairs=True, slab=True, risers=risers())
    # A slab is as high as a step, and has its stones; {@code _block} would cut the round ones in half.
    look = {'side': at(k, 'valley_stone_stairs'), 'up': at(k, 'valley_stone_up')}
    for name, y in (('valley_stone_slab', 0), ('valley_stone_slab_top', 8)):
        faces = {**{f: '#side' for f in SIDES}, 'up': '#up', 'down': '#down'}
        model(k, name, {**look, 'down': at(k, 'valley_stone')}, {'side': (8, 2), 'up': (8, 8), 'down': (8, 8)}, [cube(faces, lo=(0, y, 0), hi=(16, y + 8, 16))], item='' if y else None)
    k.show('valley_stone_slab', *[('valley_stone_slab[type=bottom]', x, 0, z) for x in range(3) for z in range(2)])
