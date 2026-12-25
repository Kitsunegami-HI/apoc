"""What one sees first of an inn in the snow: its porch with the bow of a karahafu over it, the board with its name, and the ice under its eaves.

The porch is one thing of five by four by two blocks, its back to the wall; the way in, three wide and two high, is free. Of its roof one sees the rim of
tiles between the snow and the dark board that follows the bow. The names are on boards of three kinds: in a frame, in a frame with iron at its corners, and on a
plank as it was sawn. Icicles are laid in a row along an eave and face out from it, as all things in rows do: so no two beside each other are alike.

The snow on things is {@code train.py}'s."""
from __future__ import annotations

import math

import numpy as np

from ..marks import bolt
from ..solid import Mat, Patch, together
from ..stuff import named
from ..surface import SS, Paint, Tone, step
from . import makes, medical
from .barriers import body, prism
from .shrine import OLDWOOD, _grain, peg, split
from .signs import brush, letters, worn
from .snow import SNOW
from .town import KAWARA

ICE = Tone('#7d9aaa', '#9db8c4', '#bbd0d8', '#d5e2e6', '#edf3f2', of='ice')
CARVED = Tone('#2b231c', '#41352a', '#5a4a3b', '#75624e', '#917d66', of='wood')
WALL = Tone('#6f6b60', '#8c877a', '#a7a193', '#bdb7a8', of='plaster')
FOOT = Tone('#454947', '#5f6461', '#7b807b', '#979b94', of='stone')
LAID = Tone('#a4aeb8', '#b2bcc3', '#bfc8cd', '#cbd3d6', '#d5dcdd', '#dfe5e4', of='snow')      # snow on a roof: not so light as on the ground, for it stands against the sky
TOP = .54                                                               # so far along it lies what is seen from above: at a lightness of .85, and its colours are those of the roofs beside the porch (inn_roof.py)
GILT, WHITE = Tone('#6f5a30', '#957b43', '#b79c5c', '#cfb87c', of='brass'), Tone('#a39e90', '#c0bbad', '#d6d2c5', of='paint')


# --- Materials -------------------------------------------------------------------------------------------------------------


def _wood(key: str, tone: Tone, up: bool, silver: float, dark: float = 0) -> Paint:
    return _grain(key, tone, up, silver).lift(-dark, flat=True)


def _plaster() -> Paint:
    p = Paint(3, 2, 'porch plaster').fill(WALL, .6)
    p.lift((p.cloud(24, 'soft', octaves=3) - .5) * .09 + (p.cloud(1.6, 'grit', octaves=2) - .5) * .03)
    p.lay('#6d6455', p.runs('wet', count=9, length=(10, 30), width=(1.5, 5)) * .3)
    return p


def _tiles() -> Paint:
    p = Paint(2, 2, 'porch tile').fill(KAWARA, .4)
    p.lift((p.cloud(11, 'fired', octaves=4) - .5) * .12)
    return p


def _stone() -> Paint:
    p = Paint(2, 2, 'porch stone').fill(FOOT, .5)
    p.lift((p.cloud(12, 'b', octaves=4) - .5) * .14 + (p.cloud(1.8, 'grit', octaves=2) - .5) * .05)
    return p


def _ice() -> Paint:
    p = Paint(2, 2, 'icicle').fill(ICE, .62)
    p.lift((p.cloud(3.2, 'rings', octaves=3, stretch=.7) - .5) * .13, flat=True)
    p.lift((p.cloud(2.2, 'clear', octaves=2, stretch=9) - .5) * .12, flat=True)
    return p


OWN = {'porch_up': lambda: Mat(lambda: _wood('porch', OLDWOOD, True, .3, .03), edge=.08, grime=.3, of='wood'), 'porch': lambda: Mat(lambda: _wood('porch', OLDWOOD, False, .3, .03), edge=.08, grime=.3, of='wood'),
       'barge': lambda: Mat(lambda: _wood('barge', CARVED, False, .22), edge=.07, grime=.2, ao=.5, of='wood'), 'carved': lambda: Mat(lambda: _wood('carved', CARVED, False, .2, -.02), edge=.07, grime=.25, ao=.6, of='wood'),
       'boards': lambda: Mat(lambda: _wood('boards', OLDWOOD, False, .12, .07), edge=0, grime=.3, of='wood'), 'plaster_': lambda: Mat(_plaster, edge=0, grime=.4, of='plaster'),
       'tiles': lambda: Mat(_tiles, edge=.07, grime=.1, ao=.4, of='kawara'), 'foot': lambda: Mat(_stone, edge=.06, grime=.25, of='stone'),
       'icicle': lambda: Mat(_ice, edge=0, grime=0, ao=.12, of='ice')}
_had: dict[str, Mat] = {}


@named
def _mats(name: str) -> Mat:
    if name not in OWN: return medical.mats(name)
    if name not in _had: _had[name] = OWN[name]()
    return _had[name]


class Solid(medical.Solid):
    def bake(self, by=None):
        return super().bake(by or _mats)


# --- Hands -----------------------------------------------------------------------------------------------------------------


def skin(s, q, mat: str, on=None, detail: float = 1, shade: bool = True, name: str = 'skin') -> None:
    """One of a row of faces that bend with one another: top left, bottom left, bottom right, top right. It may be bent itself; its paint follows its upper edge."""
    m, t = s.stack[-1]
    c = np.array([m @ np.array(a, float) + t for a in q])
    n = np.cross(c[2] - c[0], c[1] - c[3])
    n = -n / np.linalg.norm(n)
    flat = c - ((c - c.mean(0)) @ n)[:, None] * n
    if np.abs(c - flat).max() > 1e-4: s.corners += list(zip(flat, c))
    p, bl, br, tr = flat
    u, v = tr - p, bl - p
    a, b = np.linalg.lstsq(np.stack([u, v], 1), br - p, rcond=None)[0]
    A, B = max(1, a), max(1, b)
    poly = None if max(abs(a - 1), abs(b - 1)) < 1e-6 else [(0, 0), (0, 1 / B), (a / A, b / B), (1 / A, 0)]
    s.patches.append(Patch(p, u * A, v * B, n, mat, on, poly=poly, detail=detail, round=True, shade=shade, name=f'{name} {len(s.patches)}', cond=s.conds[-1]))


def spike(s, x: float, z: float, top: float, long: float, wide: float, two: bool = False, turn: float = .5, root: float = 0, sides: int = 4, capped: bool = False) -> None:
    """An icicle: like a carrot if it is one of the {@code two}-pieced, else a plain point. {@code root}: how far it goes on above its top, into what it hangs from;
    {@code capped}: closed up there, for when that is not over all of it."""
    def tint(p: Paint) -> None:
        y = p.y - root * p.k
        p.lay(SNOW, step(y, 5, 0) * .5, .8)
        p.lift(np.clip(y / p.h, 0, 1) * .07 - .035, flat=True)
    neck, tip = (top - long * .42, wide * .5) if two else (top - long, .07)
    s.cyl('y', (x, z), tip, neck, top + root, 'icicle', sides=sides, r2=tip + (wide - tip) * (1 + root / (top - neck)), caps=(False, capped), phase=turn, on=tint, hollow=True, name='icicle')
    if two: s.cyl('y', (x, z), .07, top - long, neck, 'icicle', sides=sides, r2=tip, caps=(False, False), phase=turn, on=lambda p: p.lift(.03 + p.y / p.h * .05, flat=True), hollow=True, name='icicle')


def groove(p: Paint, m: np.ndarray, dark: float = .16, deep: float = 1) -> None:
    """Cut in with a chisel: the light falls from the upper left, so its lower right lip is lit."""
    p.lift(-m * dark, flat=True).raise_(-m * deep)
    p.lift(np.clip(p.shift(m, .9, .9) - m, 0, 1) * dark * .55, flat=True)


def scroll(p: Paint, x: float, y: float, r: float, way: int = 1, turns: float = 1.5, start: float = 0, wide: float = 1.6, tail=()) -> np.ndarray:
    """A line that rolls up, with a tail: what carvers put on the ends of beams, and what a wave's crest is to them."""
    a = np.linspace(0, turns * 2 * math.pi, 40)
    line = [*tail, *((x + way * r * (1 - .86 * f / a[-1]) * math.cos(f + start), y + r * (1 - .86 * f / a[-1]) * math.sin(f + start)) for f in a)]
    return p.draw(lambda d, at: d.line([at(*q) for q in line], fill=255, width=round(wide * SS), joint='curve'), .12)


# --- Icicles ---------------------------------------------------------------------------------------------------------------

RIMMED = .5                                                             # how far behind the front of their cell they hang: in the lip of tiles, which is a sixteenth thick and stands out before it
LOOKS, KINDS = 5, 2                                                     # so many along a row before they come round again, and so many such sets at random


@makes('icicles')
def icicles(k):
    """Under an eave, from the top of their cell: a fringe of short ones, some as long as an arm, or a few that nearly close the window. They hang from the rim
    itself, where the snow drips, and end inside its tiles: so they want a {@code roof_snow_} eave over them that looks out the way they do."""
    sets = {'small': [(3.2, 6), (2.4, 4.8), (1.8, 3.8), (1.4, 3.2), (1.2, 2.8)], 'medium': [(6, 10.5), (3.8, 7.5), (2.2, 5), (1.8, 3.8), (1.3, 3)], 'large': [(13, 18.5), (8, 13), (3.4, 7), (2, 5), (1.5, 3.6)]}
    wide = {'small': (.75, 1.05), 'medium': (.95, 1.4), 'large': (1.3, 1.8)}
    twos = {'small': 0, 'medium': 2, 'large': 2}
    all_: dict[str, list[Solid]] = {}
    for size, longs in sets.items():
        for n in range(KINDS):
            s = Solid(f'icicles_{size}_{n}', ground=False)
            for i in range(LOOKS):
                r = np.random.default_rng([19, len(size), n, i])
                at_ = np.linspace(1.9, 14.1, len(longs)) + r.uniform(-.9, .9, len(longs))
                with s.only(every=('x', LOOKS, i)):
                    for j, (x, w) in enumerate(zip(r.permutation(at_), longs)):
                        long = r.uniform(*w)
                        a, b = wide[size]
                        z, w, two = RIMMED + r.uniform(-.4, .4), r.uniform(a, b) * (1 if j < 2 else .74) * min(1, .5 + long * .07), j < twos[size]
                        turn = .5 if r.random() < .6 or w > 1.1 else 0
                        root = min(1.5 - .13 * j, long * (.17 if two else .5))    # how far it goes up into it, and there it is thickest: a thick one hangs further back, for nothing of it to stand out before the tiles
                        sides = 4 if j < 2 or size == 'small' else 3
                        spike(s, x, max(z, w * (1 + root / long / (.42 if two else 1)) * (.71 if turn and sides == 4 else 1) - .9), 16, long, w, two, turn, root, sides, True)
            all_.setdefault(size, []).append(s)
    item = Solid('icicles_item', ground=False)
    for x, z, long, w in ((3.2, 8, 7, 1.3), (6.6, 8.4, 13, 1.8), (10.2, 7.6, 5.5, 1.2), (13, 8.2, 9.5, 1.5)): spike(item, x, z, 16, long, w, True)
    item.box((1, 15.4, 6), (15, 17, 10), 'snow')
    every = [s for some in all_.values() for s in some] + [item]
    together(*every, mats=_mats)
    for size, some in all_.items():
        for n, s in enumerate(some): k.solid(f'icicles_{size}_{n}', s, 'icicles')
    k.shape('icicles', [])
    k.state('icicles', {f'size={size}': [f'icicles_{size}_{n}' for n in range(KINDS)] for size in sets})
    k.item('icicles', item, None, 'icicles')
    k.show('icicles', *[(f'icicles[facing=north,size={size}]', x + 5 * i, 0, 0) for i, size in enumerate(sets) for x in range(4)])


# --- The porch -------------------------------------------------------------------------------------------------------------

BOW = ((0, 56.2), (5, 55.7), (10, 54.0), (15, 51.1), (20, 47.8), (26, 44.3), (33, 42.0), (42, 41.4), (52, 43.2))      # how far from the middle, and how high its boards lie there
XS = [40 - d for d, _ in BOW[::-1]] + [40 + d for d, _ in BOW[1:]]
TILED, RIM, BACK = 3.6, -6.0, 32.0
under = lambda x: float(np.interp(abs(x - 40), *zip(*BOW)))


def rim(along, at0: float, at1: float, seed: int):
    """The edge of the roof: a board, on it the round ends of the tiles, one every quarter of a block. {@code at0}, {@code at1}: where the picture's left and right are."""
    def on(p: Paint):
        k = p.h / TILED
        p.lay(CARVED, p.box(-9, k * 2.45, p.w + 9, p.h + 9, .3), np.clip(.34 + (p.cloud(9, 'edge', octaves=3, stretch=.2) - .5) * .5, 0, 1))
        p.lift(-p.box(-9, k * 2.3, p.w + 9, k * 2.75, .4) * .14)
        for c in np.arange(math.ceil(min(at0, at1) / 4) - 1, max(at0, at1) / 4 + 1) * 4:
            x = (c - at0) / (at1 - at0) * p.w
            m = p.disc(x, k * 1.3, k * 1.22, .5)
            p.lift(-p.box(x - k * 2, -9, x + k * 2, k * 2.35, .2) * (1 - m) * .1, flat=True)
            p.lift(m * .07, flat=True).raise_(m * .8)
            p.lift(-np.clip(p.disc(x, k * 1.3, k * .8, .4) - p.disc(x, k * 1.3, k * .5, .4), 0, 1) * .11)
    return on


def bare(p: Paint) -> None:
    """Tiles from above: rolls that run down the slope, the end of each tile on the next, snow left between them."""
    k = p.k
    f = (p.y / k) % 4
    roll = step(np.abs(f - 2), 1.15, .75)
    p.lift(roll * .09 - step(np.abs(np.abs(f - 2) - 1.3), .35, .1) * .1, flat=True).raise_(roll * .8)
    p.joint(p.every(5 * k, 1, 'x', .5) * .8, .13, .5)
    p.lay(LAID, (1 - roll) * step(p.cloud(12, 'lies', octaves=3), .42, .56) * .95, .45)


def soffit(p: Paint) -> None:
    """Boards that follow the bow, and the curved rafters under them."""
    k = p.k
    p.joint(p.every(3.2 * k, 1, 'y', .5), .1, .4)
    ribs = p.every(7.6 * k, 2.1 * k, 'y', 5 * k, .4)
    p.lift(np.clip(p.shift(ribs, 0, 1.6) - ribs, 0, 1) * -.12, flat=True)
    p.lay(OLDWOOD, ribs, np.clip(.46 + (p.cloud(7, 'rib', octaves=3, stretch=.2) - .5) * .4, 0, 1), up=1)
    p.lift(np.clip(ribs - p.shift(ribs, 0, -1), 0, 1) * .06, flat=True)


def bent(p: Paint) -> None:
    """The board along the bow, a line cut along its lower edge."""
    k = p.k
    groove(p, p.box(-9, p.h - 1.15 * k, p.w + 9, p.h - .65 * k, .3), .17)
    p.lift(-p.box(-9, -9, p.w + 9, .5 * k, .5) * .12, flat=True)


def lit(t: float, tone: Tone = SNOW):
    """Snow on a side: bluer the less of the sky it sees, but never grey, for light goes through it. On the porch's roof the game darkens it too, as it does the eaves of the roofs beside it."""
    return lambda p: p.lay(tone, 1, np.clip(t + (p.cloud(8, 'side', octaves=3) - .5) * .08, 0, 1))


def lying(p: Paint) -> None:
    """The same from above."""
    p.lay(LAID, 1, np.clip(TOP + (p.cloud(18, 'lies', octaves=3) - .5) * .2 + (p.cloud(3, 'soft', octaves=2) - .5) * .1, 0, 1))


def slid(gone: dict, x: float) -> float:
    return float(np.interp(x, *zip(*sorted(gone.items())))) if gone else 0.0


def snow_on(s, much: float, gone: dict, seed: int) -> None:
    """What lies on the bow: a rounded lip out over the tiles that hangs down here more and there less, deeper in the hollows. {@code gone}: how far back from the rim
    it has slid off, by where across."""
    r = np.random.default_rng(seed)
    n = len(XS)
    off = [slid(gone, x) for x in XS]
    deep = np.array([float(np.interp(abs(x - 40), (0, 8, 18, 30, 42, 52), (5.4, 5.2, 5.0, 7.2, 7.6, 5.2))) for x in XS]) * much + r.uniform(-.45, .45, n) * much
    inner = lambda x: min(90.6, max(-10.6, x))
    outer = lambda x: x + (-.9 if x < -11 else .9 if x > 91 else 0)
    top = lambda x: under(x) + TILED
    rows = {'foot': [(x, top(x) - (r.uniform(.3, 2.1) if g < .1 else 0), RIM if g < .1 else RIM + g - 1) for x, g in zip(XS, off)],
            'lip': [(outer(x), top(x) + d * .46, RIM - .9 + g) for x, d, g in zip(XS, deep, off)],
            'brow': [(inner(x), top(inner(x)) + d * .94, RIM + 1.7 + g) for x, d, g in zip(XS, deep, off)],
            'mid': [(inner(x), top(inner(x)) + d + r.uniform(.3, .6), max(13, RIM + g + 7)) for x, d, g in zip(XS, deep, off)],
            'back': [(inner(x), top(inner(x)) + d - r.uniform(.05, .35), BACK) for x, d in zip(XS, deep)]}
    for i in (0, n - 1):                                                # its two ends run level
        for a in ('mid', 'back'): rows[a][i] = (rows[a][i][0], rows['brow'][i][1], rows[a][i][2])
    for i in range(n - 1):
        for a, b, dark in (('lip', 'foot', .28), ('brow', 'lip', .42)):
            skin(s, [rows[a][i + 1], rows[b][i + 1], rows[b][i], rows[a][i]], 'snow', lit(dark, LAID), shade=a == 'lip', name=f'snow {a}')
        for a, b in (('brow', 'mid'), ('mid', 'back')): skin(s, [rows[a][i], rows[b][i], rows[b][i + 1], rows[a][i + 1]], 'snow', lying, shade=False, name=f'snow {b}')
        a, b = rows['back'][i:i + 2]
        skin(s, [a, (a[0], top(a[0]), BACK), (b[0], top(b[0]), BACK), b], 'snow', lit(.25, LAID), name='snow behind')
    for i, west in ((0, True), (n - 1, False)):
        x, tiled = XS[i], (XS[i], top(XS[i]), BACK)
        foot, lip = ([(*rows[a][i][:2], z) for z in (rows[a][i][2], 13, BACK)] for a in ('foot', 'lip'))
        brow = [rows['brow'][i], rows['mid'][i], rows['back'][i]]
        for j in (0, 1):
            for a, b, dark in ((lip, foot, .22), (brow, lip, .36)):
                q = [a[j], b[j], b[j + 1], a[j + 1]]
                skin(s, q if west else [q[3], q[2], q[1], q[0]], 'snow', lit(dark, LAID), name='snow end')
        for q in ([brow[2], lip[2], tiled, (brow[2][0], top(brow[2][0]), BACK)], [lip[2], foot[2], foot[2], tiled]):
            skin(s, q if west else [q[3], q[2], q[1], q[0]], 'snow', lit(.25, LAID), name='snow corner')


def arch(s, gone: dict) -> None:
    """The bow itself: tiles, the boards they lie on, the carved board along its front."""
    for i, (a, b) in enumerate(zip(XS, XS[1:])):
        ua, ub = under(a), under(b)
        body(s, [[(a, ua + .1, z), (b, ub + .1, z), (b, ub + TILED - .1, z), (a, ua + TILED - .1, z)] for z in (RIM + .1, BACK)]
             + [[(p[0], p[1], z) for p, z in ((c, RIM + .1), (d, RIM + .1), (d, BACK), (c, BACK))] for c, d in (((a, ua + .1), (b, ub + .1)), ((a, ua + TILED - .1), (b, ub + TILED - .1)), ((a, ua + .1), (a, ua + TILED - .1)), ((b, ub + .1), (b, ub + TILED - .1)))],
             'tiles', skip=range(6))                                    # only for its shade
        front = lambda hi, lo, z: [(b, ub + hi, z), (b, ub + lo, z), (a, ua + lo, z), (a, ua + hi, z)]
        behind = lambda hi, lo, z: [(a, ua + hi, z), (a, ua + lo, z), (b, ub + lo, z), (b, ub + hi, z)]
        skin(s, front(TILED, 0, RIM), 'tiles', rim('x', b, a, i), 2, name='rim')
        skin(s, behind(TILED, 0, BACK), 'boards', name='behind')
        skin(s, [(a, ua, BACK), (a, ua, RIM), (b, ub, RIM), (b, ub, BACK)], 'boards', soffit, name='soffit')
        deep = lambda x: float(np.interp(abs(x - 40), (0, 14, 30, 52), (3.7, 3.3, 2.7, 3.0)))
        da, db = -deep(a), -deep(b)
        skin(s, [(b, ub, -4.2), (b, ub + db, -4.2), (a, ua + da, -4.2), (a, ua, -4.2)], 'barge', bent, 2, name='barge')
        skin(s, [(a, ua, -2.6), (a, ua + da, -2.6), (b, ub + db, -2.6), (b, ub, -2.6)], 'barge', name='barge behind')
        skin(s, [(a, ua + da, -2.6), (a, ua + da, -4.2), (b, ub + db, -4.2), (b, ub + db, -2.6)], 'barge', name='barge under')
        if max(slid(gone, a), slid(gone, b)) > 0: skin(s, [(a, ua + TILED, RIM), (a, ua + TILED, BACK), (b, ub + TILED, BACK), (b, ub + TILED, RIM)], 'tiles', bare, name='tiles')
    for x, west in ((XS[0], True), (XS[-1], False)):
        u = under(x)
        for hi, lo, z0, z1, mat, on in ((TILED, 0, RIM, BACK, 'tiles', rim('z', *((RIM, BACK) if west else (BACK, RIM)), 40 + west)), (0, -3.0, -4.2, -2.6, 'barge', None)):
            q = [(x, u + hi, z0), (x, u + lo, z0), (x, u + lo, z1), (x, u + hi, z1)]
            skin(s, q if west else q[::-1] and [q[3], q[2], q[1], q[0]], mat, on, 2 if on else 1, name='end')


def crest(s, y: float) -> None:
    """The tile that ends the ridge: two shoulders and a boss, white on top."""
    def face(p: Paint):
        k, m = p.k, p.w / 2
        groove(p, np.clip(p.disc(m, p.h * .54, 1.45 * k, .4) - p.disc(m, p.h * .54, 1.05 * k, .4), 0, 1), .16)
        p.lift(p.disc(m, p.h * .54, .8 * k, .5) * .1).raise_(p.disc(m, p.h * .54, .8 * k, .5) * .8)
        for way in (-1, 1): groove(p, scroll(p, m + way * 3.0 * k, p.h * .68, .8 * k, way, 1.0, math.pi, .4 * k), .15)
    prism(s, 'z', [(35.0, y), (45.0, y), (44.6, y + 2.0), (42.6, y + 3.3), (37.4, y + 3.3), (35.4, y + 2.0)], -7.9, -4.6, 'tiles', on={6: face}, skip=(0, 3), detail=2)
    prism(s, 'z', [(37.7, y + 3.3), (42.3, y + 3.3), (41.9, y + 4.6), (38.1, y + 4.6)], -7.7, -4.8, 'tiles', skip=(0, 2))
    prism(s, 'z', [(37.3, y + 4.4), (42.7, y + 4.4), (42.1, y + 5.6), (40.6, y + 6.1), (38.6, y + 5.9), (37.6, y + 5.3)], -8.1, -4.4, 'snow', on=lit(TOP, LAID))


def tendrils(p: Paint) -> None:
    """A vine that runs along a plank and rolls up in each of its bends, cut by somebody who had time: the ground sunk and dark, a little of the white still on it."""
    k, w, h = p.k, p.w, p.h
    field = p.box(1.5 * k, 1.4 * k, w - 1.5 * k, h - 1.4 * k, .6)
    p.lift(-np.clip(field - p.shift(field, 1.3, 1.3), 0, 1) * .16, flat=True)
    p.lift(np.clip(p.shift(field, 1, 1) - field, 0, 1) * p.box(0, 0, w, h) * .05, flat=True)
    p.lift(-field * .1, flat=True).raise_(-field)
    a, b, n, high = 2.2 * k, w - 2.2 * k, 5, 2.15 * k
    long, mid = (b - a) / n, h / 2
    m = p.draw(lambda d, at: d.line([at(x, mid + high * math.sin((x - a) / long * math.pi)) for x in np.arange(a, b, 1.5)], fill=255, width=round(.75 * k * SS), joint='curve'), .1)
    for i in range(n):
        x, side, r = a + (i + .5) * long, 1 if i % 2 == 0 else -1, 1.75 * k
        m = np.maximum(m, scroll(p, x + .3 * k, mid + side * (high - r), r, -side, 1.25, side * math.pi / 2, .75 * k))
        for u, v in ((.95, .25), (-1.05, .1)): m = np.maximum(m, p.disc(x + long * .5 * u, mid - side * high * v * 3.2, .55 * k, .5))
    m = m * field
    p.lift(-np.clip(p.shift(m, .9, 1.1) - m, 0, 1) * field * .12, flat=True)
    p.lift(m * .15 + np.clip(m - p.shift(m, .8, .8), 0, 1) * .06, flat=True).raise_(m)
    p.lay(WHITE, worn(p, m, .7, 'chalk', 9) * .55, .35)
    split(p, 'board', (w * .63, -2), (w * .61, h * .62), .9)


def nailed_board(s, variant: int) -> None:
    """The carved board under the bow, leaning out at its top; in the second porch one of its hooks has let go."""
    x0, x1, y0, y1, z = 24.2, 55.8, 40.0, 49.2, .2
    turns = [('x', -8, (40, y0, z + .8))] + ([('z', 16.5, (54.2, 48.2, 0))] if variant else [])
    with s.turned(*turns, move=(0, -.4, 0) if variant else (0, 0, 0)):
        s.box((x0, y0, z), (x1, y1, z + 1.5), 'carved', on={'north': tendrils}, detail=2, loose=True, name='board')
        s.box((x0 + (6 if variant else 1), y1, z - .3), (x1 - (3 if variant else 2.5), y1 + (.9 if variant else 1.3), z + 1.6), 'snow', skip=('down',))
        if not variant: s.box((x0 + 4, y1 + 1.3, z - .1), (x1 - 12, y1 + 2.0, z + 1.4), 'snow', skip=('down',))
        s.tube([(x1 - 1.6, y1 - 1, z + .4), (x1 - 1.6, y1 + 2.4, z + 1.2)], .35, 'browned')
    if not variant: s.tube([(x0 + 1.6, y1 - 1, z - 1.0), (x0 + 1.6, y1 + 2.4, z + .8)], .35, 'browned')


def pendant(p: Paint) -> None:
    """What hangs from the middle of the bow: a flower of six leaves on a fish's tail."""
    k, m, y = p.k, p.w / 2, p.h * .4
    for r, w in ((1.55, .42),): groove(p, np.clip(p.disc(m, y, r * k, .4) - p.disc(m, y, (r - w) * k, .4), 0, 1), .16)
    p.lift(p.disc(m, y, .7 * k, .5) * .12, flat=True).raise_(p.disc(m, y, .7 * k, .5))
    groove(p, p.box(m - .2 * k, y + 2.0 * k, m + .2 * k, p.h - .9 * k, .3), .15)


def whiskers(p: Paint) -> None:
    """The front of the great beam: a line cut along its lower edge, that rolls up at both ends."""
    k = p.k
    groove(p, p.box(9.5 * k, p.h - 1.45 * k, p.w - 9.5 * k, p.h - .95 * k, .3), .17)
    for way, x in ((1, 6.4 * k), (-1, p.w - 6.4 * k)):
        groove(p, scroll(p, x, p.h * .5, 1.75 * k, -way, 1.35, math.pi * .5, .5 * k, [(x + way * 3.4 * k, p.h - 1.2 * k), (x + way * 1.4 * k, p.h * .5 + 1.9 * k)]), .17)
        groove(p, scroll(p, x + way * 3.7 * k, p.h * .36, 1.0 * k, way, .9, math.pi * .5, .45 * k), .14)
    split(p, 'beam', (p.w * .3, p.h * .4), (p.w * .52, p.h * .46), 1.1)


def nose(p: Paint) -> None:
    k = p.k
    groove(p, scroll(p, p.w * .5, p.h * .5, 1.5 * k, 1, 1.4, 0, .5 * k), .17)


def porch(variant: int) -> Solid:
    s = Solid(f'karahafu_porch_{variant}')
    gone = {-12: 0, 12: 0, 19: 2.6, 24: 0, 42: 0, 46: 5, 52: 17, 60: 22, 68: 19, 76: 8, 83: 0, 92: 0} if variant else {}
    arch(s, gone)
    snow_on(s, *((.4, gone, 13) if variant else (1, gone, 5)))
    crest(s, 58.7)
    if variant: s.box((38, 59.4, -4.6), (42, 62.4, BACK - .15), 'tiles', on={'up': lambda p: p.lay(LAID, p.patches(.6, 14, 'ridge', edge=.04), TOP)}, skip=('north', 'down'), name='ridge')
    # Two posts on their stones, and what they carry.
    for n, x in enumerate((8.5, 71.5)):
        def post(p, n=n):
            split(p, ('post', n), (p.w * (.3 + .36 * n), p.h * (.16 + .3 * n)), (p.w * (.4 + .2 * n), p.h * (.56 + .24 * n)), .9)
            peg(p, p.w * .5, p.h * .07)
            foot = step(p.y + (p.cloud(7, 'rime', n, octaves=3) - .5) * 14, p.h - 9, p.h - 4)
            p.lay(SNOW, foot * .92, np.clip(.62 + (p.cloud(3, 'r', octaves=3) - .5) * .4, 0, 1))
        s.box((x - 3.3, 2.2, 1.2), (x + 3.3, 38, 7.8), 'porch_up', on=post, skip=('up', 'down'), name='post')
        s.cyl('y', (x, 4.5), 6.7, 0, 2.2, 'foot', sides=4, r2=5.7, caps=(False, True), name='stone')
        s.patches[-1].keep = True                                       # its rim shows round the post
        out = -1 if n == 0 else 1
        for a, z, r, r2, high in ((4.0, 6.4, 6.6, 1.9, 3.4 - n), (5.4, 1.6, 5.0, 1.2, 1.9)):      # what the wind laid round it, on the side away from the door
            s.cyl('y', (x + a * out, z), r, 0, high, 'snow', sides=7, r2=r2, caps=(False, True), phase=.2 + z * .07, on=lit(.68), shade=False, hollow=True, name='drift')
        s.box((x - 4.7, 38, -.2), (x + 4.7, 39.9, 9.2), 'porch', name='block')
        s.box((x - 2.9, 39.9, -2.6), (x + 2.9, 42.6, BACK - .12), 'porch', skip=('north',), keep=True, name='purlin')
        s.box((x - 2.2, 33.2, 7.8), (x + 2.2, 37.6, BACK), 'porch', skip=('north',), name='tie')
        e = x + 3.3 * out                                               # the beam's nose, beyond the post
        prism(s, 'z', [(e, 38.0), (e, 32.9), (e + 5.0 * out, 33.5), (e + 7.2 * out, 35.4), (e + 6.4 * out, 37.4)], 2.4, 6.6, 'carved', on={5: nose, 6: nose}, skip=(0,), detail=2)
    s.box((11.8, 32.6, 1.7), (68.2, 38.5, 7.3), 'porch', on={'north': whiskers}, skip=('west', 'east'), detail=2, name='beam')
    # The wall in the bow: white once, a strut in its middle.
    inside = [x for x in XS if 6 < x < 74]
    ghost = lambda a, b: lambda p: p.lift(p.box((b - 54.5) / (b - a) * p.w, p.h - 10.4 * p.k, (b - 25.5) / (b - a) * p.w, p.h - 1.6 * p.k, .5) * .07, flat=True) if variant else None
    for a, b in zip(inside, inside[1:]):
        ha, hb = under(a) + .1, under(b) + .1
        q = [(b, 38.5), (b, hb), (a, ha), (a, 38.5)]
        for z, n in ((3.6, -1), (5.2, 1)): flat_(s, [(x, y, z) for x, y in q], n, 'plaster_', ghost(a, b) if n < 0 else None)
    s.box((38, 38.5, 2.6), (42, 56.3, 6.2), 'porch_up', skip=('up', 'down'), name='strut')
    nailed_board(s, variant)
    # The pendant.
    prism(s, 'z', [(37.6, 53.8), (37.4, 50.6), (38.7, 49.6), (39.4, 48.2), (40.6, 48.2), (41.3, 49.6), (42.6, 50.6), (42.4, 53.8)], -5.4, -4.2, 'carved', on={8: pendant}, skip=(7, 9), detail=2)
    for way in (-1, 1): prism(s, 'z', [(40 + way * x, y) for x, y in ((2.3, 53.6), (2.3, 51.0), (5.2, 51.6), (7.4, 50.6), (6.6, 52.6), (4.6, 53.9))], -5.1, -4.2, 'carved', skip=(0, 7), detail=2)
    ice = {0: ((-9.4, 4.9, .95), (-4.6, 2.8, .7), (1.8, 7.6, 1.15), (6.0, 3.6, .8), (18.6, 4.8, .9), (23.4, 2.4, .65), (56.4, 4.6, .85), (62.3, 2.8, .7), (72.2, 4.2, .85), (78.3, 9.2, 1.25), (82.4, 3.6, .8), (88.8, 4.9, .95)),
           1: ((-8.2, 3.6, .85), (-2.6, 8.2, 1.2), (3.6, 3, .7), (11.5, 4.9, .9), (27.6, 2.4, .6), (86.4, 4.9, .95), (90, 2.6, .7))}[variant]
    for i, (x, long, w) in enumerate(ice): spike(s, x, -5.15 + .12 * (i % 3), under(x) + .4, long + .4, w, long > 5, .5 if i % 3 else 0)
    return s


def flat_(s, points, way: int, mat: str, on=None) -> None:
    """A flat upright face with any corners, its front to the north ({@code way} -1) or the south."""
    q = np.array(points, float)
    lo, hi = q.min(0), q.max(0)
    w, h = hi[0] - lo[0], hi[1] - lo[1]
    left = hi[0] if way < 0 else lo[0]
    poly = [(abs(x - left) / w, (hi[1] - y) / h) for x, y, _ in q]
    m, t = s.stack[-1]
    s.patches.append(Patch(m @ np.array([left, hi[1], lo[2]]) + t, m @ np.array([w * way, 0, 0.]), m @ np.array([0, -h, 0.]), m @ np.array([0, 0, float(way)]), mat, on, poly=poly, round=True, name=f'flat {len(s.patches)}', cond=s.conds[-1]))


@makes('karahafu_porch')
def karahafu_porch(k):
    """Where one went in: two posts, a beam with rolled ends, over it a bow of tiles deep under snow. 0 as it was; 1 half the snow has slid off and the board hangs by one hook."""
    one, other = porch(0), porch(1)
    k.big('karahafu_porch', (5, 4, 2), None, states={'variant=0': one, 'variant=1': other}, hollow=True,
          shape=[(5, 0, 1, 12, 40, 8), (68, 0, 1, 75, 40, 8), (0, 33, 1, 80, 39, 8), (5, 33, 8, 12, 43, 32), (68, 33, 8, 75, 43, 32), (0, 42, 0, 80, 48, 32), (13, 48, 0, 67, 56, 32), (24, 56, 0, 56, 63, 32)])


# --- The names -------------------------------------------------------------------------------------------------------------

NAMES = {'kitsunezawa': ('狐沢温泉', 'iron', WHITE, 0), 'kitsunebi': ('狐火楼', 'frame', GILT, 0), 'otonashi': ('音無館', 'plank', WHITE, 0), 'yukimachi': ('雪待館', 'frame', WHITE, 0),
         'sekirei': ('鶺鴒館', 'plank', GILT, 0), 'shimotsuki': ('霜月楼', 'iron', GILT, 0), 'tsurara': ('垂氷亭', 'plank', WHITE, 3.2), 'okibi': ('燠火屋', 'frame', GILT, -2.2)}


def cut(p: Paint, says: str, ink: Tone, key: str, size: float, top: float) -> None:
    """The letters, cut into the board and once laid with gold or white."""
    k = p.k
    m = brush(p, letters(p, says, p.w / 2, top * k, size * k, 'm', gap=(.8 if len(says) == 4 else 2.6) * k, fat=.3), key, .3)
    p.lift(-m * .06, flat=True).raise_(-m * 1.1)
    p.lay(ink, worn(p, m, .03, key, 6), np.clip(.66 + (p.cloud(6, 'ink', key, octaves=3) - .5) * .5, 0, 1))
    p.lift(-np.clip(m - p.shift(m, .8, .9), 0, 1) * .2, flat=True)       # the upper left wall of the cut is in shade, the lower right one lit
    p.lift(np.clip(p.shift(m, .9, .9) - m, 0, 1) * .09, flat=True)


def aged(p: Paint, key: str) -> None:
    p.lift((p.cloud(26, 'sun', key, octaves=2) - .5) * .07, flat=True)
    p.lay('#2a251f', p.runs('wet', key, count=6, top=0, length=(10, 40), width=(2, 6)) * .35)
    split(p, key, (p.w * .955, p.h * .2), (p.w * .9, p.h * .42), .8)


def capped(s, x0: float, x1: float, y: float, z0: float, z1: float, seed: int) -> None:
    """Snow along the top of it, thick here and thin there, a little out over its front."""
    r = np.random.default_rng([3, seed])
    n = 7
    xs = np.linspace(x0, x1, n) + np.array([0, *r.uniform(-1.6, 1.6, n - 2), 0])
    up = np.array([.7, *r.uniform(1.3, 2.3, n - 2), .6]) + y
    lip = y - r.uniform(.1, .7, n)
    for a, b, ha, hb, la, lb in zip(xs, xs[1:], up, up[1:], lip, lip[1:]):
        skin(s, [(b, hb, z0), (b, lb, z0 - .35), (a, la, z0 - .35), (a, ha, z0)], 'snow', lit(.5), shade=False)
        skin(s, [(a, la, z0 + .3), (a, la, z0 - .35), (b, lb, z0 - .35), (b, lb, z0 + .3)], 'snow', lit(.3), shade=False)
        skin(s, [(a, ha, z0), (a, ha, z1), (b, hb, z1), (b, hb, z0)], 'snow', shade=False)
        skin(s, [(a, ha, z1), (a, y - .2, z1), (b, y - .2, z1), (b, hb, z1)], 'snow', lit(.5), shade=False)
    for x, h, low, way in ((xs[0], up[0], lip[0], 1), (xs[-1], up[-1], lip[-1], -1)):
        q = [(x, h, z0), (x, low, z0 - .35), (x, y - .2, z1), (x, h, z1)]
        skin(s, q if way > 0 else [q[3], q[2], q[1], q[0]], 'snow', lit(.44), shade=False)


def name_board(of: str) -> Solid:
    says, kind, ink, askew = NAMES[of]
    s = Solid(f'inn_sign_{of}', ground=False)
    seed = list(NAMES).index(of)
    for x in (9, 39): s.box((x - .7, 9.6, 12.4), (x + .7, 11.2, 16), 'browned', skip=('south',), name='hook')
    with s.turned(('x', -7, (24, 2, 14)), ('z', askew, (39, 11, 13))):
        if kind == 'plank':
            r = np.random.default_rng([8, seed])
            j = r.uniform(-.35, .35, 8)
            shape = [(1.6 + j[0], 2.7), (3.4, 1.1 + j[1]), (18, .8 + j[2]), (45.4, 1.3 + j[3]), (46.8 + j[4], 4.2), (46.2, 12.2 + j[5]), (44.6, 13.4), (24, 13.9 + j[6]), (2.4, 13.2), (1.2, 11.0 + j[7])]
            face = lambda p: (aged(p, of), cut(p, says, ink, of, 10.4, 1.4))
            prism(s, 'z', shape, 12.0, 14.0, 'carved', on={len(shape): face}, detail=2)
            capped(s, 2.6, 44.6, 13.2, 11.8, 13.9, seed)
            return s
        face = lambda p: (p.lift(-.05, flat=True), aged(p, of), cut(p, says, ink, of, *((9.4, .4) if len(says) == 4 else (10.2, 0))))
        s.box((2.2, 2.1, 12.4), (45.8, 12.5, 13.4), 'carved', on={'north': face}, only=('north', 'south'), detail=2, loose=True, name='field')
        def rail(p):
            k = p.k
            groove(p, p.box(-9, p.h * .52, p.w + 9, p.h * .52 + .4 * k, .3), .13)
        def stile(p):
            k = p.k
            groove(p, p.box(p.w * .48, -9, p.w * .48 + .4 * k, p.h + 9, .3), .13)
        for y in (.8, 12.4): s.box((.7, y, 11.4), (47.3, y + 1.6, 14.1), 'porch', on={'north': rail}, detail=2, loose=True, name='rail')
        for x in (.9, 45.2): s.box((x, 2.4, 11.6), (x + 1.9, 12.4, 13.9), 'porch_up', on={'north': stile}, skip=('up', 'down'), detail=2, loose=True, name='stile')
        if kind == 'iron':
            for x in (.5, 44.1):
                for y in (.6, 11.9): s.box((x, y, 11.2), (x + 3.4, y + 2.3, 14.22), 'browned', on={'north': lambda p: [bolt(p, u, v, 1.1) for u in (p.w * .25, p.w * .75) for v in (p.h * .3, p.h * .72)]}, detail=2, loose=True, name='iron')
        capped(s, .8, 47.2, 14.0, 11.2, 14.0, seed)
    return s


@makes('inn_sign')
def inn_sign(k):
    """The name of a house, cut into a board: gold or white was laid in the letters, and some of it is there yet."""
    k.big('inn_sign', (3, 1, 1), None, states={f'of={of}': name_board(of) for of in NAMES}, shape=[(0, 1, 11, 48, 15, 16)])
