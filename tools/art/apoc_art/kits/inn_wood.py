"""The light woodwork of a timber inn in the snow: the rail along its galleries, the paper doors between its rooms, the bamboo fence round its garden.

All three stand in long rows and are many, so they have few faces: what is thinner than a thumb is painted. Old wood, dark and dry; nothing green grows on it, and the snow lies
where it can lie."""
from __future__ import annotations

import numpy as np

from .. import materials
from ..solid import Mat
from ..surface import Paint, Tone, from_lab, seed_of, step
from . import makes
from .facade import TURN, Front
from .sacred import RED
from .shrine import _grain, split
from .snow import SNOW

TIMBER = Tone('#28231e', '#3a332b', '#4e453a', '#645a4d', '#7d7264', of='wood')      # what the inn is built of
LATH = Tone('#372e25', '#504438', '#695b4b', '#837461', '#9b8d79', of='wood')        # its doors: thinner, and never out in the rain
RAW = Tone('#6d5a42', '#8c7758', '#a89270', of='wood')                             # where it broke
IRON_ = Tone('#1f2021', '#303130', '#474744', of='iron')
PAPER = Tone('#8f816a', '#aea084', '#ccbda0', '#ded0b4', '#e9dfc8', of='paper')      # paper that nobody has changed for thirty winters: cream, and still the lightest thing in a passage
BAMBOO = Tone('#433e33', '#676151', '#878070', '#a19a88', '#b7b09d', '#c8c2b0', of='straw')
CORD = '#1d1b19'


def _lain() -> Tone:
    """SNOW a shade darker: what lies on a rail or a fence stands in front of the ground's, and as light as that it is a white line across the house."""
    lab = SNOW.lab - (.034, 0, 0)
    return Tone(*('#%02x%02x%02x' % tuple(int(round(v * 255)) for v in c) for c in from_lab(lab)), of='snow')


LAIN = _lain()


def _snow() -> Paint:
    p = Paint(2, 2, 'snow thing')
    p.fill(LAIN, np.clip(.72 + (p.cloud(9, 'soft', octaves=3) - .5) * .2, 0, 1))
    p.lift((p.cloud(1.6, 'grain', octaves=2) - .5) * .05, flat=True)
    return p


def _painted() -> Paint:
    """Vermilion that has gone dull, and off in places down to the grey wood."""
    p, wood = Paint(3, 3, 'inn red'), _grain('inn red', TIMBER, False, .5)
    p.fill(RED, np.clip(.56 + (p.cloud(26, 'faded', octaves=3) - .5) * .5 + (p.cloud(3, 'grain', octaves=2, stretch=1 / 8) - .5) * .22, 0, 1))
    off = p.patches(.17, 9, 'off', edge=.03, octaves=4)
    p.lab = p.lab * (1 - off[..., None]) + wood.lab * off[..., None]
    return p.lift(-np.clip(off - p.shift(off, .8, .8), 0, 1) * .08)


for _n, _s in (('innwood', lambda: _grain('inn', TIMBER, False, .3)), ('innwood_up', lambda: _grain('inn', TIMBER, True, .3)), ('innlath', lambda: _grain('inn lath', LATH, False, .1)), ('innlath_up', lambda: _grain('inn lath', LATH, True, .1))):
    materials.PLAIN.setdefault(_n, lambda s=_s: Mat(s, edge=.07, grime=.25, of='wood'))
materials.PLAIN.setdefault('innred', lambda: Mat(_painted, edge=.05, grime=.25, of='paint'))
materials.PLAIN.setdefault('innbamboo', lambda: Mat(lambda: Paint(1, 1, 'inn bamboo').fill(BAMBOO, .56), edge=0, grime=.2, of='straw'))
materials.PLAIN.setdefault('innsnow', lambda: Mat(_snow, edge=.02, grime=0, of='snow'))
materials.PLAIN.setdefault('innpaper', lambda: Mat(lambda: Paint(1, 1, 'inn paper').fill(PAPER, .62), edge=0, grime=.1, ao=.25, of='paper'))


# --- Snow on what is narrow ------------------------------------------------------------------------------------------------


def lying(s: Front, top: list, y: float, z0: float, z1: float, under: bool = True, ends: tuple = ()) -> None:
    """Snow along a rail: {@code top} gives how high it lies, (x, high) from west to east. It is as high at both borders of a block, or two that meet would not fit. Its sides are not
    darker by the way they face, for the light goes through it: they are painted a little bluer."""
    side = lambda p: p.lay(LAIN, 1, np.clip(.62 - .16 * step(p.y / p.h + (p.cloud(10, 'side', octaves=2, stretch=.3) - .5) * .5, .5, .9), 0, 1))
    flat = lambda pts, name, on=None: s.facet(pts, 'innsnow', both=False, on=on, shade=False, name=f'snow {name}')
    for i, ((a, h), (b, g)) in enumerate(zip(top, top[1:])):
        for z, way in ((z1, 1), (z0, -1)): flat(list(dict.fromkeys([(a, y, z), (b, y, z), (b, y + g, z), (a, y + h, z)]))[::way], f'side {i} {way}', side)
        flat([(a, y + h, z1), (b, y + g, z1), (b, y + g, z0), (a, y + h, z0)], f'top {i}')
    (a, h), (b, g) = top[0], top[-1]
    if under: flat([(a, y, z0), (b, y, z0), (b, y, z1), (a, y, z1)], 'under', lambda p: p.lay(LAIN, 1, .22))
    if 'west' in ends: flat([(a, y + h, z0), (a, y, z0), (a, y, z1), (a, y + h, z1)], 'west end', side)
    if 'east' in ends: flat([(b, y + g, z1), (b, y, z1), (b, y, z0), (b, y + g, z0)], 'east end', side)


def capped(high: float, key):
    """The top of a post with snow on it, a little of it hanging over."""
    def on(p: Paint) -> None:
        e = high + (p.cloud(5, 'cap', key, octaves=2) - .5) * 2.6
        m = step(p.y, e + .3, e - .3)
        p.lift(-np.clip(p.shift(m, 0, 1) - m, 0, 1) * .12, flat=True)
        rim = step(np.minimum(np.minimum(p.x, p.w - p.x), p.y), 1.1, .3)      # the wood's worn edge is lit after this, and would make it whiter than the ground
        p.lay(LAIN, m, np.clip(.80 - p.y / 16 - .32 * rim, 0, 1), up=.5)
    return on


def dusted(much: float, key):
    """The upper side of something narrow: snow on most of it."""
    return lambda p: p.lay(LAIN, p.patches(much, 9, 'lies', key, edge=.04, octaves=3), np.clip(.7 + (p.cloud(4, 'l', key, octaves=2) - .5) * .2, 0, 1), up=.4)


# --- The rail --------------------------------------------------------------------------------------------------------------

LIES = (((0, 1.5), (6, 2.5), (16, 1.5)), ((0, 1.5), (16, 1.5)), ((0, 1.5), (10.5, .7), (16, 1.5)), ((0, 1.5), (9, 2.1), (16, 1.5)))


def _strut(kind: str, key):
    """A short post between two bars, dark under the upper one; every other is split."""
    def on(p: Paint) -> None:
        if key == 1 and kind != 'red': split(p, 'strut', (p.w * .6, p.h * .1), (p.w * .4, p.h * .9), .8)
        if kind != 'red': p.lift(-step(p.y, 2.5, 0) * .07, flat=True)
    return on


def _rail(kind: str) -> Front:
    s = Front(f'timber_rail_{kind}', along='x')
    m, up = ('innred', 'innred') if kind == 'red' else ('innwood', 'innwood_up')
    bare = kind == 'bare'
    snowed = lambda much, key: {} if bare else {'up': dusted(much, key)}

    def post(x: float) -> None:
        def side(p: Paint) -> None:
            if kind == 'red':                                           # shod with bronze, as those of a bridge are
                for a, b in ((7.5, 12.5), (p.h - 7, p.h - 1)): p.lay(IRON_, p.box(-1, a, p.w + 1, b, .2), np.clip(.55 + (p.cloud(4, 'b', octaves=2) - .5) * .5, 0, 1), up=.3)
            capped(3.4, (kind, x))(p)
        s.box((x, 0, 13), (x + 2.7, 16, 16), {'up': up if bare else 'innsnow', 'all': up}, on={'side': side}, skip=('down',), name='post')
    with s.only(west=False): post(0)
    with s.only(east=False): post(13.3)
    if kind == 'broken':
        s.box((0, 0, 13.6), (13.3, 2, 15.4), m, skip=('down', 'west', 'east'), on={'up': dusted(.7, 'b')})
        return _torn(s, m, up, post)
    s.box((0, 0, 13.6), (16, 2, 15.4), m, skip=('down', 'west', 'east'), on=snowed(.6, 'b'))
    s.box((0, 6.7, 14), (16, 8.1, 15), m, skip=('west', 'east'), on=snowed(.5, 'm'))
    s.box((0, 11.9, 13.3), (16, 13.6, 15.7), m, skip=('west', 'east') if bare else ('west', 'east', 'up'))
    for i, x in enumerate((3.3, 11.3)):
        with s.only(**{('west', 'east')[i]: True}): s.box((x, 2, 13.8), (x + 1.4, 11.9, 15.2), up, skip=('up', 'down'), on={'side': _strut(kind, i)})
    if bare:
        return s
    for n, top in enumerate(LIES):
        with s.only(west=True, east=True, every=('x', 4, n)): lying(s, top, 13.6, 13.1, 15.9)
    for sides in (dict(west=False), dict(west=True, east=False)):       # even beside a post
        with s.only(**sides): lying(s, LIES[1], 13.6, 13.1, 15.9)
    return s


def _torn(s: Front, m: str, up: str, post) -> Front:
    """Its eastern half is gone but for the post; of the west there is the end of the top rail, with a short post under it and another that hangs on by its nail."""
    with s.only(east=True): post(13.3)
    with s.only(west=True): s.box((0, 2, 13.7), (1, 11.9, 15.3), up, skip=('up', 'down'))
    raw = lambda p: p.lay(RAW, 1, np.clip(.45 + (p.cloud(1.6, 'raw', octaves=2, stretch=.2) - .5) * 1.2, 0, 1))
    for z, way in ((13.3, -1), (15.7, 1)): s.facet([(0, 11.9, z), (7.9, 11.9, z), (5.4, 13.6, z), (0, 13.6, z)][::way], m, both=False, name=f'stump {way}')
    s.facet([(0, 11.9, 13.3), (7.9, 11.9, 13.3), (7.9, 11.9, 15.7), (0, 11.9, 15.7)], m, both=False, name='stump under')
    s.facet([(7.9, 11.9, 15.7), (7.9, 11.9, 13.3), (5.4, 13.6, 13.3), (5.4, 13.6, 15.7)], m, on=raw, both=False, name='break')      # a long splinter of it stayed
    with s.only(west=True): lying(s, [(0, 1.5), (5.4, 0)], 13.6, 13.1, 15.9)      # as wide as the next one's, or one looks into the end of that
    with s.only(west=False): lying(s, [(0, 1.5), (5.4, 0)], 13.6, 13.3, 15.7, under=False)
    with s.turned(('z', 24, (4.4, 12, 14.5))): s.box((3.7, 3.4, 13.95), (5.0, 12.2, 15.05), up, skip=('up',), on={'down': raw})
    return s


@makes('timber_rail')
def timber_rail(k):
    """The rail of a gallery: three bars and short posts between them, snow along the top; it goes on from block to block, and where it ends there is a post. {@code broken}: the half of it
    gone. {@code red}: that of a bridge. {@code bare}: one indoors, without snow."""
    half = [(0, 0, 13, 6, 15, 16), (6, 0, 13, 13, 2, 16), (13, 0, 13, 16, 16, 16)]
    k.states('timber_rail', {f'make={m}': _rail(m) for m in ('wood', 'broken', 'red', 'bare')}, shape={'': [(0, 0, 13, 16, 16, 16)], 'make=broken': half})
    k.show('timber_rail gallery', *[(f'timber_rail[facing=north,make={"broken" if x in (3, 6, 7) else "wood"}]', x, 0, 0) for x in range(9)])


# --- Paper doors ------------------------------------------------------------------------------------------------------------

#: Of each leaf of five: where its paper is torn, as (column, row, how wide, how high) in panes from the upper left, and which panes were mended with a patch once.
TORN = (((2.6, 3.4, .9, 1.2),), ((.7, 1.6, .7, .8), (1.5, 4.7, 1.3, .8)), ((3.4, .5, .5, .6),), ((1.9, 2.5, 1.0, 1.7), (3.5, 5.2, .7, .7)), ((.5, 4.4, .7, 1.1), (2.5, .6, .8, .5)))
MENDED = ((0, 1), None, (1, 2), None, (3, 3))
HANGS = {1: (3.6, 23.4, 2.8, 3.6, 1.0), 3: (6.9, 19.9, 2.6, 3.0, .9)}                          # scraps that hang: from which x, from how high, how wide, how long, how far out
LEAF = 1.05                                                              # how thick


def _sheet_(n: int, above: bool):
    """The paper of a leaf, its upper or its lower part, four panes wide, on laths; both sides are the same."""
    def on(p: Paint) -> None:
        g = Paint(1, 2, 'shoji', n, wrap=False)                         # both parts are cut from one sheet, 27 by 41
        top = 0 if above else 28
        cut = lambda a: a[top * 4:top * 4 + p.H, :p.W]
        x, y = g.x, g.y
        old = (g.cloud(17, 'old', octaves=3) - .5) * .34 + (g.cloud(4, 'fibre', octaves=2) - .5) * .12
        col, row = np.floor(x / 7), np.floor(y / 7)
        each = np.random.default_rng(seed_of('panes', n)).random((12, 8))[np.minimum(row, 11).astype(int), np.minimum(col, 7).astype(int)]
        p.lay(PAPER, 1, cut(np.clip(.74 + old + (each - .5) * .10 - step(y, 22, 44) * .16, 0, 1)))
        wet = step(g.cloud(12, 'wet', octaves=4) * .55 + y / 41 * .7, .80, .90)
        p.lay('#877552', cut(wet) * .21)
        p.lift(-cut(np.clip(wet - g.shift(wet, 0, 1.2), 0, 1)) * .06, flat=True)
        if MENDED[n]:
            a, b = MENDED[n][0] * 7, MENDED[n][1] * 7
            p.lay(PAPER, cut(g.box(a + 1, b + 1, a + 5, b + 5, .2)), .9)
        laths = np.maximum(step(np.abs(x % 7 - 6.5), .52, .48), step(np.abs(y % 7 - 6.5), .52, .48)) * (x < 27) * (y < 41)
        hole = np.zeros_like(x)
        r = g.cloud(3.2, 'rag', octaves=3) - .5
        for a, b, w, h in TORN[n]:
            d = np.hypot((x - a * 7 + .5) / (w * 7), (y - b * 7 + .5) / (h * 7))
            hole = np.maximum(hole, step(d + r * .9, .80, .76))
        hole = hole * (1 - laths)
        rim = np.clip(g.shift(hole, 0, -1) + g.shift(hole, -1, 0) + g.shift(hole, 1, 0), 0, 1) * (1 - hole) * (1 - laths)
        p.lift(-cut(rim) * .10, flat=True)
        p.lift(-cut(np.clip(g.shift(laths, 0, 1) - laths, 0, 1)) * .07, flat=True)      # each lath throws a little shade on the paper
        p.lay(LATH, cut(laths), .34, up=.5)
        p.cut(cut(hole))
    return on


def _scrap(p: Paint) -> None:
    """A piece of paper that hangs from a lath, torn off below."""
    p.lay(PAPER, 1, np.clip(.70 - p.y / p.h * .34, 0, 1))
    p.cut(step(p.y + (p.cloud(2.6, 'torn', octaves=2) - .5) * 5, p.h - 1.4, p.h - 1.2))


def _leaf(s: Front, left: bool, open_: bool) -> None:
    """One leaf. Those hung on the left run in the front groove, the others in the back one, so that where they stand by turns one goes past the next; open, a hair further out and lower,
    or it would lie in one plane with a neighbour of its own groove."""
    z, y = (.45, 1.5)[not left], 0
    if open_: z, y = z + (.12, -.12)[left], -.1
    dx = 0 if not open_ else 12.4 if left else -12.4
    X = lambda a, b: (a + dx, b + dx) if left else (16 - b + dx, 16 - a + dx)

    def pull(back: bool):
        """The hollow one takes hold of."""
        def on(p: Paint) -> None:
            c = p.w - 2.5 if left != back else 2.5                      # clear of its outer edge, which may be behind a post
            p.lay('#14110f', p.box(c - .5, 3, c + .5, 9, .1), up=-.9), p.lift(p.box(c - .5, 9, c + .5, 10, .1) * .16, flat=True)
        return on

    def stile(a: float, b: float, lo: float, hi: float, on=None) -> None:
        """An upright of its frame; its outer side is hidden where it shuts against a post."""
        x0, x1 = X(a, b)
        out = 'west' if x0 % 16 == 0 else 'east' if x1 % 16 == 0 else None
        s.box((x0, lo, z), (x1, hi, z + LEAF), 'innlath_up', on=on, skip=('up', 'down', out), name='stile')
        if out:
            with s.only(**{out: True}): s.box((x0, lo, z), (x1, hi, z + LEAF), 'innlath_up', only=(out,), hollow=True, name='stile')
    for lo, hi, on in ((.5 + y, 16, {'north': pull(False), 'south': pull(True)}), (16, 31.3 + y, None)): stile(0, 2, lo, hi, on), stile(15, 16, lo, hi)
    x0, x1 = X(2, 15)
    a, b, mid = z + .06, z + LEAF - .06, z + LEAF / 2

    def boards(p: Paint) -> None:
        p.lift(.03, flat=True)
        for i in (1, 2): p.joint(p.box(9 * i - .5, -1, 9 * i + .5, p.h + 1, .1), .13, .4)
    s.box((x0, .5 + y, a), (x1, 2 + y, b), 'innlath', skip=('west', 'east', 'down'))
    s.box((x0, 2 + y, mid - .2), (x1, 8 + y, mid + .2), 'innlath_up', only=('north', 'south'), on=boards)
    s.box((x0, 8 + y, a), (x1, 9.5 + y, b), 'innlath', skip=('west', 'east'))
    s.box((x0, 30 + y, a), (x1, 31.3 + y, b), 'innlath', skip=('west', 'east', 'up'))
    x0, x1 = X(1.5, 15)                                                 # the sheet goes in behind the wider upright, or its panes would not come out even
    for n in range(5):
        with s.only(every=('x', 5, n)):
            for lo, hi in ((9.5, 16), (16, 30)): s.quad([(x1, hi + y, mid), (x1, lo + y, mid), (x0, lo + y, mid), (x0, hi + y, mid)], 'innpaper', on=_sheet_(n, lo == 16), both=True, name=f'paper {n} {lo}')
            if n in HANGS:                                              # what the draught has not taken yet
                c, top, wide, long, out = HANGS[n]
                u, v = X(1.5 + c, 1.5 + c + wide)
                s.quad([(v, top + y, mid - .02), (v - .5, top - long + y, mid - out), (u + .3, top - long * .7 + y, mid - out * .7), (u, top + y, mid - .02)], 'innpaper', on=_scrap, both=True, name=f'scrap {n}')


@makes('shoji_door')
def shoji_door(k):
    """A paper door that slides, two blocks high: laths four panes wide, boards below. In a row they make one wall of screens, no two next to each other torn alike."""
    turns = {}
    for hinge in ('left', 'right'):
        for open_ in (False, True):
            s = Front('shoji_door', even=True, ground=True, wear=.8)
            s.box((0, 0, 0), (16, .5, 3.1), 'innwood', skip=('west', 'east', 'down'), on={'up': lambda p: [p.lift(-p.box(-1, y, p.w + 1, y + 1, .1) * .13) for y in (1, 4)]})
            s.box((0, 31, 0), (16, 32, 3.1), 'innwood', skip=('west', 'east'))
            for side, x in (('west', 0), ('east', 15.2)):               # the post it shuts against, wider than those that the inn's walls have there (.4 and .48)
                with s.only(**{side: False}): s.box((x, .5, 0), (x + .8, 31, 3.1), 'innwood_up', skip=('up', 'down'), name='jamb')
            _leaf(s, hinge == 'left', open_)
            name = f'shoji_door_{hinge}' + ('_open' if open_ else '')
            k._bake(s)
            k._png(f'textures/block/{name}.png', s)
            cells = s.models(f'{k.ns}:block/{name}', (1, 2, 1))
            for y, half in enumerate(('lower', 'upper')):
                model = f'shoji_door_{"bottom" if y == 0 else "top"}_{hinge}' + ('_open' if open_ else '')
                k.json(f'models/block/{model}.json', cells[0, y, 0])
                for f, turn in TURN.items():
                    turns[f'facing={f},half={half},hinge={hinge},open={str(open_).lower()}'] = {'model': f'{k.ns}:block/{model}', **({'y': turn} if turn else {})}
            if hinge == 'left' and not open_: k.item('shoji_door', s, None, name)
    k.raw_state('shoji_door', {'variants': dict(sorted(turns.items()))})
    # As the game has it of a sliding door: seen from its front, to the north, the leaf is at the back.
    k.shape('shoji_door', {'open=false': [(0, 0, 13, 16, 16, 16)], 'hinge=left,open=true': [(0, 0, 13, 3, 16, 16)], 'hinge=right,open=true': [(13, 0, 13, 16, 16, 16)]})
    st = lambda x, half, open_=False: (f'shoji_door[facing=south,half={half},hinge={"left" if x % 2 else "right"},open={str(open_).lower()},powered=false]', x, half == 'upper', 0)
    k.show('shoji_door', *[st(x, half, x == 3) for x in range(6) for half in ('lower', 'upper')])


# --- The fence --------------------------------------------------------------------------------------------------------------

STALKS = (4, 3, 5, 4, 4, 5, 3, 4)                                       # how wide each is, in texels: 32 together, and the same from behind
AT = tuple(sum(STALKS[:i]) for i in range(9))


def _stalks(key, first: int = 0, many: int = 8, foot: bool = False):
    """Split bamboo side by side: each round, each its own grey, with its nodes and a split or two. {@code first}: which stalk is at the left."""
    def on(p: Paint) -> None:
        r = np.random.default_rng(seed_of('stalks', key[0], key[-1]))
        own, node, gap = r.random(8), r.uniform(2, 14, (8, 1)) + (0, 1) * r.uniform(13, 16, (8, 1)), r.random(8)
        grain = p.cloud(2.2, 'grain', *key, octaves=2, stretch=10) - .5
        t, dark = np.zeros_like(p.x), np.zeros_like(p.x)
        for i in range(first, first + many):
            a, w = AT[i] - AT[first], STALKS[i]
            at_ = (p.x - a) / w
            in_ = (at_ >= 0) & (at_ < 1)
            t = np.where(in_, .70 + (own[i] - .5) * .30 - np.abs(at_ - .40) * .40, t)
            dark = np.where(in_, step(p.x - a, 1.05, .95) * (.5 + .3 * (gap[i] < .35)), dark)
            for y in node[i]:
                t = t + in_ * (step(np.abs(p.y - y), .6, .4) * -.26 + step(np.abs(p.y - y + 1), .6, .4) * .15)
            if gap[i] > .72: dark = np.maximum(dark, in_ * step(np.abs(p.x - a - w * .55), .5, .35) * step(p.y, 6, 9) * step(p.y, 30, 26) * .6)
        p.lay(BAMBOO, 1, np.clip(t + grain * .30 + (p.cloud(16, 'weather', *key, octaves=3) - .5) * .22 * np.sin(np.pi * p.y / p.h), 0, 1))
        p.lay('#332e26', dark, up=-.8)
        p.lay('#6d5a3c', step(p.cloud(12, 'brown', *key, octaves=3, stretch=3), .62, .9) * .3)
        if foot:
            p.lay('#4a4336', step(p.y + (p.cloud(5, 'damp', *key, octaves=3) - .5) * 9, p.h - 8, p.h) * .38)
    return on


def _tied(at_: tuple, y0: float, y1: float):
    """The cord that ties a bar to the stalks, at these texels: over the bar and a finger beyond, its ends hanging."""
    def on(p: Paint) -> None:
        for i, x in enumerate(at_):
            p.lay(CORD, np.maximum(p.box(x, y0, x + 1, y1, .1), p.box(x + (1 if i % 2 else -1), y1, x + (2 if i % 2 else 0), y1 + 2 + i % 3, .1)), of='cloth')
    return on


def also(*fns):
    return lambda p: [f(p) for f in fns]


RAIL = 4.6, 6.2                                                         # the bars: from where to where up a block
KNOTS = (3, 11, 19, 27)                                                 # and at which texels they are tied


def _crossed(p: Paint) -> None:
    """The bar itself, half of a thick stalk, the cord over it."""
    t = .74 - np.abs(p.y / p.h - .40) * .5 + (p.cloud(3, 'g', octaves=2, stretch=.1) - .5) * .3
    p.lay(BAMBOO, 1, np.clip(t, 0, 1))
    for x in (8.5, 24.5): p.lift(-step(np.abs(p.x - x), .6, .4) * .12)
    for x in KNOTS: p.lay(CORD, p.box(x - .1, -1, x + 1.1, p.h + 1, .1), of='cloth')


def _fence() -> Front:
    s = Front('bamboo_fence_whole', along='xy')
    for foot in (True, False):
        with s.only(down=not foot):
            for n in range(3):
                with s.only(every=('x', 3, n)):
                    tie = _tied(KNOTS, 32 - RAIL[1] * 2 - 2, 32 - RAIL[0] * 2 + 1)
                    s.box((0, 0, 7.3), (16, 16, 8.7), 'innbamboo', only=('north', 'south'), hollow=True, on={f: also(_stalks((n, foot, f), foot=foot), tie) for f in ('north', 'south')}, name=f'panel {foot} {n}')
    _bars(s), _posts(s)
    with s.only(up=False):
        s.box((0, 14.7, 6.1), (16, 15.9, 9.9), 'innwood', skip=('west', 'east', 'up'))
        for n, top in enumerate(LIES):
            with s.only(every=('x', 4, n)): lying(s, top, 15.9, 5.9, 10.1)
        _ends(s, 5.9, 10.1)
    return s


def _ends(s: Front, z0: float, z1: float) -> None:
    """Where the fence ends the snow on it does too."""
    for side, x, way in (('west', 0, 1), ('east', 16, -1)):
        with s.only(**{side: False}): s.facet([(x, 16, z0), (x, 16, z1), (x, 17.4, z1), (x, 17.4, z0)][::way], 'innsnow', both=False, shade=False, on=lambda p: p.lay(LAIN, 1, .5), name=f'snow end {side}')


def _bars(s: Front) -> None:
    for f, z0, z1 in (('north', 6.6, 7.3), ('south', 8.7, 9.4)): s.box((0, RAIL[0], z0), (16, RAIL[1], z1), 'innbamboo', only=(f, 'up', 'down'), on={f: _crossed, 'up': dusted(.6, f)}, name='bar')


def _posts(s: Front) -> None:
    def post(x: float) -> None:
        s.box((x, 0, 6.2), (x + 2.4, 16, 9.8), 'innwood_up', skip=('up', 'down'), name='post')
        for f in ('up', 'down'):                                        # what goes on there need not have a post at this place
            with s.only(**{f: True}): s.box((x, 0, 6.2), (x + 2.4, 16, 9.8), 'innsnow' if f == 'up' else 'innwood', only=(f,), hollow=True, name=f'post {f}')
    with s.only(west=False): post(0)
    with s.only(east=False): post(13.6)
    with s.only(west=True, every=('x', 3)): post(0)


def _gap() -> Front:
    """At both borders the fence goes on as it did, so that what stands beside it is shut; between them it has come down."""
    s = Front('bamboo_fence_broken', along='y')
    _posts(s)
    snowy = lambda p: p.lay(LAIN, 1, .72)

    def some(first: int, many: int, y0: float, y1: float, key: str, foot: bool = False, **kw) -> None:
        """A few stalks beside each other, as in the whole fence."""
        s.box((AT[first] / 2, y0, 7.3), (AT[first + many] / 2, y1, 8.7), 'innbamboo', name=f'stalks {key}', **kw,
              on={'north': _stalks((key, foot, 'n'), 8 - first - many, many, foot), 'south': _stalks((key, foot, 's'), first, many, foot), 'side': _stalks((key, foot, 'e'), 0, 1), 'up': snowy, 'down': lambda p: p.lift(-.2)})
    for foot in (True, False):
        with s.only(down=not foot):
            some(0, 2, 0, 16, 'a', foot, skip=('west', 'down', 'up')), some(6, 2, 0, 16, 'b', foot, skip=('east', 'down', 'up'))
            some(2, 2, 0, 3.6, 'c', foot, skip=('west', 'down')), some(4, 1, 0, 1.7, 'd', foot, skip=('west', 'down')), some(5, 1, 0, 2.9, 'e', foot, skip=('east', 'down'))
    with s.only(up=True): some(2, 4, 14.3, 16, 'f', skip=('west', 'east', 'up'))
    # The bars: the back one held, of the front one there is what is tied at both ends.
    s.box((0, RAIL[0], 8.7), (16, RAIL[1], 9.4), 'innbamboo', skip=('west', 'east'), on={'side': _crossed, 'up': dusted(.6, 'back')}, name='bar')
    s.box((0, RAIL[0], 6.6), (4.6, RAIL[1], 7.3), 'innbamboo', skip=('west',), on={'side': _crossed, 'up': snowy}, name='bar w')
    s.box((12.2, RAIL[0], 6.6), (16, RAIL[1], 7.3), 'innbamboo', skip=('east',), on={'side': _crossed, 'up': snowy}, name='bar e')
    # What still leans there, in one block other than in the next.
    for n, two in enumerate((((-8, (6.2, 1, 7.7), 5.4, .4, 14.2, 7.5), (57, (12.4, 2, 6), 11.4, .6, 13, 5.5)), ((11, (9.8, 1, 7.7), 8.8, .4, 12.4, 7.5), (-48, (3.8, 1.8, 6), 2.8, .4, 13.4, 5.5)))):
        for i, (turn, about, x, y0, y1, z) in enumerate(two):
            with s.only(every=('x', 2, n)), s.turned(('z', turn, about)):
                s.box((x, y0, z), (x + 2, y1, z + .9), 'innbamboo', loose=True, name=f'leans {n} {i}', on={'north': _stalks((n, i, 'n'), 0, 1), 'south': _stalks((n, i, 's'), 0, 1), 'side': _stalks((n, i, 'e'), 0, 1), 'up': snowy, 'down': lambda p: p.lift(-.2)})
    with s.only(up=False):
        for x0, x1, end, top in ((0, 4.8, 'east', [(0, 1.5), (4.5, .9)]), (11.8, 16, 'west', [(12.1, .7), (16, 1.5)])):
            s.box((x0, 14.7, 6.1), (x1, 15.9, 9.9), 'innwood', skip=('west' if end == 'east' else 'east',), on={'up': snowy, end: lambda p: p.lay(RAW, 1, .3)}, name='board')
            lying(s, top, 15.9, 6.1, 9.9, under=False, ends=(end,))
        _ends(s, 6.1, 9.9)
    return s


@makes('bamboo_fence')
def bamboo_fence(k):
    """A garden fence of split bamboo, tied with black cord to bars on both sides, under a narrow board with snow on it; one on another it goes on. {@code broken}: stalks are missing and others lean."""
    k.states('bamboo_fence', {'condition=whole': _fence(), 'condition=broken': _gap()}, shape={'': [(0, 0, 6, 16, 16, 10)], 'condition=broken': [(0, 0, 6, 4, 16, 10), (4, 0, 6, 12, 3, 10), (12, 0, 6, 16, 16, 10)]})
