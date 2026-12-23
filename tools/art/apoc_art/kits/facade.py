"""What the fronts of a Japanese town are made of: sliding windows, office bands, shop glass, roller shutters, paper screens;
balcony rails, awnings, pipes, meters, letter boxes, air conditioners; the four street doors; and what stands on the roofs.

Windows and shutters stand in the middle of their block and are seen from both sides. A pane is a sheet of one block painted
once ({@link _sheet}) and cut to where it is glazed; broken ones are real holes, and a hole runs on into the same pane above
and below (its upper and lower half each come closed and open, picked by the neighbour).
"""
from __future__ import annotations

import math
from functools import lru_cache

import numpy as np

from .. import materials
from ..marks import *
from ..marks import runs as weep
from ..materials import DUST, GRIME, MOSS, RUST, _steel, tone
from ..solid import Hull, Mat, Patch, Solid
from ..surface import Paint, Tone, noise, seed_of, step
from . import makes

# --- Materials of these blocks -------------------------------------------------------------------------------------

GLASS = Tone('#20282a', '#384346', '#566365', '#7d8986', '#a9b2a9')
ALUMI = Tone('#565c5b', '#767c79', '#949a95', '#afb4ac', '#c9ccc2')
BRONZE = Tone('#1f1d1b', '#322e2b', '#48423d', '#625b54', '#837b71')


def _alumi(colour: Tone, key: str) -> Paint:
    """Anodised aluminium: drawn lengthwise, gone white and blotched where the wet stands."""
    p = _steel(colour, key, 0.55, 0)
    p.lay(DUST, p.patches(.22, 9, 'bloom', edge=.3) * .22, .8)
    p.lay(GRIME, p.runs('wet', count=9, length=(8, 30), width=(.8, 2.4)) * .3, .7)
    return p


OLDRUST = Tone('#2a1c17', '#432b21', '#5d3c2c', '#77503a', '#8c6751')


def _coat(colour: Tone, key: str) -> Paint:
    """Paint on steel that somebody still cared for once: rust only where it was knocked, dark, with a stain round it."""
    p = materials._paint(colour, key, rust=0)
    where = step(p.cloud(40, 'where', octaves=1), .5, .8)
    p.lay(OLDRUST, p.patches(.09, 8, 'knock', edge=.2) * where * .3, .8)
    p.lay(OLDRUST, p.patches(.035, 8, 'knock', edge=.03) * step(where, .3, .6) * .9, .3 + p.cloud(3, 'kt', octaves=2) * .5)
    return p


@lru_cache(None)
def _slats() -> Paint:
    """A roller shutter's slats, eight to a block: each a shallow curve with a dark joint. One block that wraps, and quiet: what
    happened to it is painted on afterwards ({@link _rolled})."""
    p = Paint(1, 2, 'slats').fill(tone('#a5a294'), .5)
    k = (p.y % 4) / 4
    row = p.rng('row').random(int(p.h / 4) + 1)[(p.y // 4).astype(int)]
    p.lift((row - .5) * .028)
    p.lift(np.cos((k - .32) * 2 * np.pi) * .035)
    p.lift(-step(k, .80, .92) * .19 + step(k, .16, .02) * .05)
    p.lay(GRIME, p.runs('rain', count=6, length=(30, 60), width=(1, 3), soft=1.6) * .07, .85)
    return p


materials.PLAIN.setdefault('alumi', lambda: Mat(lambda: _alumi(ALUMI, 'alumi'), edge=.07, grime=.5))
materials.PLAIN.setdefault('bronze', lambda: Mat(lambda: _alumi(BRONZE, 'bronze'), edge=.09, grime=.4))
materials.PLAIN.setdefault('pane', lambda: Mat(lambda: _sheet('clear', 0), edge=0, grime=.35, ao=.3))
materials.PLAIN.setdefault('slats', lambda: Mat(_slats, edge=.03, grime=.35, ao=.6))
materials.PLAIN.setdefault('washi', lambda: Mat(lambda: materials._paper('washi'), edge=0, grime=.15, ao=.22))
materials.PLAIN.setdefault('oldwood', lambda: Mat(lambda: materials._wood(Tone('#3c362d', '#595245', '#787061', '#958c7a', '#b0a792'), 'oldwood'), edge=.07, grime=.4))
materials.PLAIN.setdefault('oldwood_up', lambda: Mat(lambda: materials._wood(Tone('#3c362d', '#595245', '#787061', '#958c7a', '#b0a792'), 'oldwood', 'y'), edge=.07, grime=.4))
materials.PLAIN.setdefault('oldply', lambda: Mat(lambda: materials._wood(Tone('#584f42', '#756c5c', '#918671', '#a89d87', '#beb59f'), 'oldply', board=64), edge=.05, grime=.5))
materials.PLAIN.setdefault('stringer', lambda: Mat(lambda: _coat(tone('#666b65'), 'stringer'), edge=0, grime=.35, ao=.5))
materials.PLAIN.setdefault('case', lambda: Mat(lambda: materials._paint(tone('#8d8a7c'), 'case', rust=0), edge=.07, chip=OLDRUST, chips=.16, grime=.5))
materials.PLAIN.setdefault('dark', lambda: Mat(lambda: Paint(1, 1, 'dark').fill(Tone('#0d1113', '#1a2022'), .5), edge=0, grime=.3, ao=.5))


materials.FAMILIES.setdefault('coat', lambda c: Mat(lambda: _coat(tone(c), c + 'k'), edge=.07, chip=OLDRUST, chips=.24, grime=.5))
materials.FAMILIES.setdefault('rag', lambda c: Mat(lambda: materials._cloth(tone(c), c + 'r', 0.0, .045), edge=.03, grime=.5))      # cloth whose weave is too fine to see


class Front(Solid):
    """A {@link Solid} whose free faces outside the block's own cube take no corner shading from the game (it is worked out
    from inside the cube and comes out black there). {@code even}: none of its faces do, as with the game's own doors: what stands
    in an opening and has faces of every size and slant would otherwise be light and dark by turns; its corners are painted anyway."""

    def __init__(self, name: str, even: bool = False, **kw):
        super().__init__(name, **{'ground': False, **kw})
        self.even, self.east = even, False

    def models(self, texture, size=None, free=False):
        out = super().models(texture, size, free)
        for m in out.values():
            if self.even: m['ambientocclusion'] = False
            for part in [m] + m.get('parts', []):
                for q in part.get('quads', []):
                    if self.even or any(not -.01 <= c <= 16.01 for pt in q['points'] for c in pt[:3]):
                        q['ambientocclusion'] = False
        return out

    def bounds(self):
        """What an item is measured by: what one block by itself shows, without the stain it leaves on its wall."""
        mine = [pa for pa in self.patches if not pa.cond.joined and pa.name != 'stain']
        c = np.array([pa.corner(a, b) for pa in mine or self.patches for a, b in (pa.poly or [(0, 0), (0, 1), (1, 1), (1, 0)])])
        return c.min(0), c.max(0)

    def view(self) -> dict:
        """{@code east}: it is drawn going up to the east, so its item is seen from the other corner, as the game's own stairs are."""
        out = super().view()
        if self.east:
            from ..containers import display
            lo, hi = self.bounds()
            out['gui'] = display({'elements': [{'from': [float(16 - hi[2]), float(lo[1]), float(lo[0])], 'to': [float(16 - lo[2]), float(hi[1]), float(hi[0])]}]})['gui'] | {'rotation': [30, 135, 0]}
        return out

    def _around(self, pa: Patch) -> list:
        """As in {@link Solid}, but of a block beside this one only what stands there in the same row or column: not the case over
        the top row for all the rows below it."""
        out = [h for i, h in enumerate(self.hulls) if i != pa.hull and pa.cond.within(h.cond)]
        for axis in self.along:
            i = 'xyz'.index(axis)
            if abs(pa.n[i]) > .3: continue
            for way, side, back in ((-1, *{'x': ('west', 'east'), 'y': ('down', 'up'), 'z': ('north', 'south')}[axis]), (1, *{'x': ('east', 'west'), 'y': ('up', 'down'), 'z': ('south', 'north')}[axis])):
                if side in pa.cond.apart: continue
                by = np.eye(3)[i] * way * self.span
                out += [Hull(h.n, h.d + h.n @ by, h.lo + by, h.hi + by, h.cond) for h in self.hulls
                        if not h.cond.every and not h.cond.joined and side not in h.cond.apart and back not in h.cond.apart and h.cond.apart <= pa.cond.apart]
        return out

    def facet(self, pts, mat: str, on=None, both: bool = True, detail: float = 1.0, offset=(0.0, 0.0), shade: bool = True, name: str = 'facet') -> None:
        """A flat piece with any number of corners (counter-clockwise seen from its front), its material laid level across it
        however it leans: buckled tin, torn cloth. {@code on} may ask the paint for {@code p.right}, {@code p.top}: where in the block, in sixteenths,
        its left and upper edges lie as one looks at its front; {@code p.tilt} is the way it faces."""
        m, t = self.stack[-1]
        c = np.array([m @ np.array(p, float) + t for p in pts])
        n = sum(np.cross(c[i] - c[0], c[i + 1] - c[0]) for i in range(1, len(c) - 1))
        n = n / np.linalg.norm(n)
        for way in ((1, -1) if both else (1,)):
            nn, q = n * way, c if way > 0 else c[::-1]
            uh = np.cross((0, 1, 0), nn)
            uh = uh / np.linalg.norm(uh) if np.linalg.norm(uh) > 1e-3 else np.array((1.0, 0, 0))
            vh = np.cross(uh, nn)
            a, b = (q - q[0]) @ uh, (q - q[0]) @ vh
            size = max(1e-3, np.ptp(a)), max(1e-3, np.ptp(b))
            poly = [(float((x - a.min()) / size[0]), float((y - b.min()) / size[1])) for x, y in zip(a, b)]

            def paint(p, back=way < 0, right=float(c[:, 0].max()), top=float(c[:, 1].max()), nn=nn):
                p.right, p.top, p.tilt = right, top, nn
                on(p)
                if back: p.mirror()
            self.patches.append(Patch(q[0] + uh * a.min() + vh * b.min(), uh * size[0], vh * size[1], nn, mat, paint if on else None, poly=poly, detail=detail,
                                      offset=offset, shade=shade, name=f'{name} {way}', cond=self.conds[-1]))


# --- Panes ---------------------------------------------------------------------------------------------------------


@lru_cache(None)
def _sheet(kind: str, seed: int) -> Paint:
    """A block of glass as the street sees it, wrapping round: dark within, an overcast sky on it, years of rain and dust."""
    p = Paint(1, 1, 'pane', kind, seed)
    r = p.rng('at')
    if kind == 'frost':
        p.fill(Tone('#5d6c69', '#80908b', '#9daaa3', '#b7c0b6', '#cdd2c7'), .5 + (p.cloud(18, 'b', octaves=2) - .5) * .35)
        p.lift((p.cloud(1.5, 'grain', octaves=1) - .5) * .05)
        p.lay(GRIME, p.runs('drip', count=5, length=(12, 30), width=(1, 3.5), soft=.8) * .3, .9)
        p.lay(MOSS, p.patches(.12, 12, 'algae', edge=.25) * .13, .4)
        return p.unless_said('frosted')
    p.fill(GLASS, .56 + (p.cloud(20, 'sky', octaves=2) - .5) * .36)
    if kind == 'curtain':
        fold = np.sin((p.x + (p.cloud(14, 'sway', octaves=2, stretch=3) - .5) * 5) * 2 * np.pi / 5.33)
        edge = step(p.x, 11 + r.random() * 4, 15.5 + r.random() * 4)
        p.lay(tone('cream'), edge * .42, np.clip(.4 + fold * .3, 0, 1))
    if kind == 'blind':
        low = 14 + r.random() * 10
        down = step(p.y + (p.x - 16) * (.12 if seed % 2 else -.2), low + 1, low - 1)
        p.lay(tone('#b3b1a2'), down * (.30 + .22 * p.every(3, 1.6, 'y')), .5)
        p.lift(-down * p.every(3, .8, 'y', 1.5) * .06, flat=True)
    d = (p.x * (1 if seed % 2 else -1) + p.y + seed * 9) % 32
    p.lay('#a9b8b5', (step(d, 2, 9) * step(d, 18, 12) * .26 + step(d, 19, 22) * step(d, 27, 23) * .15))
    p.lay(DUST, p.patches(.45, 13, 'dust', edge=.6) * .26, .7)
    p.lay(DUST, p.runs('streak', count=5, length=(10, 30), width=(.8, 3), soft=.9) * .3, .9)
    p.lay(GRIME, p.runs('dirt', count=3, length=(10, 26), width=(.8, 2.4), soft=.7) * .3, .4)
    return p.unless_said('glass')


def _slide(m: np.ndarray, dx: float, dy: float) -> np.ndarray:
    """A mask moved over; what comes in from outside is what lies at the border (nothing comes round from the far side)."""
    a, b = round(dy * SS), round(dx * SS)
    out = np.pad(m, ((abs(a), abs(a)), (abs(b), abs(b))), mode='edge')
    return out[abs(a) - a:abs(a) - a + m.shape[0], abs(b) - b:abs(b) - b + m.shape[1]]


@lru_cache(None)
def _shards(seed: int, box: tuple, up: bool, foot: bool, kind: str = 'bare') -> tuple:
    """What is left of a broken pane, each piece still held by the frame: small teeth along it, and by {@code kind} one large
    piece: 'low' (a jagged sill of it), 'side', 'corner', or none ('bare'); all else is gone. {@code up}, {@code foot}: the
    pane goes on in the block above or below, so nothing holds it there. In texels from the block's top left, seen from its front."""
    x0, y0, x1, y1 = box
    w, h = x1 - x0, y1 - y0
    r = np.random.default_rng(seed_of('shards', seed, box, kind))
    out, left_free, right_free, low = [], [], [], y1
    flip = np.random.default_rng(seed_of('flip', seed % 200)).random() < .5     # the same all the way up
    big = lambda *pts: out.append(tuple((x1 - x * w if flip else x0 + x * w, y0 + y * h) for x, y in pts))
    if kind == 'low':
        j = r.uniform(-.07, .07, 8)
        ys = (.42 + j[0], .60 + j[1], .50 + j[2], .78 + j[3], .66 + j[4], .72 + j[5])
        big((-.1, 1.2), (-.1, ys[0]), (.13, ys[0] - .05), (.24, ys[1]), (.40, ys[2]), (.55, ys[3]), (.72, ys[4]), (.86, ys[5]), (1.1, ys[4] - .12), (1.1, 1.2))
        low = y0 + h * .4
    if kind == 'side':                                                  # stands the whole height, so it goes on in the block above
        j = r.uniform(-.06, .06, 6)
        big((-.1, -.2), (.30, -.2), (.30, 0), (.40 + j[0], .16), (.27 + j[1], .34), (.52 + j[2], .47), (.34 + j[3], .66), (.38 + j[4], .84), (.30, 1), (.30, 1.2), (-.1, 1.2))
        (right_free if flip else left_free).append(True)
    if kind == 'corner':
        j = r.uniform(-.07, .07, 6)
        if up: big((-.1, .1), (.34 + j[0], .30), (.22 + j[1], .52), (.46 + j[2], .74), (-.1, .92))
        else: big((-.1, -.1), (.86 + j[0], -.1), (.62 + j[1], .15), (.55 + j[2], .42), (.30 + j[3], .38), (.24 + j[4], .78), (-.1, .92))
        (right_free if flip else left_free).append(True)

    def teeth(length, many, deep):
        at = r.uniform(0, 3)
        while at < length - 3:
            b = min(length - at, r.uniform(4.5, 11))
            if r.random() < many: yield at, b, r.uniform(.3, 1) * deep * (1.8 if r.random() < .25 else 1), at + b * r.uniform(-.1, 1.1)
            at += b + r.uniform(0, 5)
    for free, x, d in ((left_free, x0, 1), (right_free, x1, -1)):
        if not free: out += [((x - 3 * d, y0 + a), (x, y0 + a), (x + d * deep, y0 + tip), (x, y0 + a + b), (x - 3 * d, y0 + a + b)) for a, b, deep, tip in teeth(low - y0, .8, w * .24)]
    if not up and kind != 'corner': out += [((x0 + a, y0 - 3), (x0 + a, y0), (x0 + tip, y0 + deep), (x0 + a + b, y0), (x0 + a + b, y0 - 3)) for a, b, deep, tip in teeth(w, .75, h * .2)]
    if not foot and kind != 'low': out += [((x0 + a, y1 + 3), (x0 + a, y1), (x0 + tip, y1 - deep), (x0 + a + b, y1), (x0 + a + b, y1 + 3)) for a, b, deep, tip in teeth(w, .8, h * .26)]
    return tuple(out)


@lru_cache(None)
def _struck(seed: int, box: tuple) -> tuple:
    """A pane a stone has gone through: a small hole and the cracks that run from its corners to the frame."""
    x0, y0, x1, y1 = box
    r = np.random.default_rng(seed_of('struck', seed, box))
    cx, cy, size = x0 + (x1 - x0) * r.uniform(.3, .7), y0 + (y1 - y0) * r.uniform(.3, .65), min(x1 - x0, y1 - y0) * .2
    n = 8
    a = (np.arange(n) + r.uniform(-.3, .3, n)) * 2 * np.pi / n
    hole = tuple((cx + math.cos(t) * size * k, cy + math.sin(t) * size * k * .9) for t, k in zip(a, r.uniform(.55, 1.35, n)))
    cracks = tuple(((hx, hy), (hx + math.cos(t + b) * m * .5, hy + math.sin(t + b) * m * .5), (hx + math.cos(t) * m, hy + math.sin(t) * m))
                   for (hx, hy), t, b, m in zip(hole, a, r.uniform(-.25, .25, n), r.uniform(7, 40, n)))
    return hole, cracks


def _glaze(sheet: Paint, ox: float, oy: float, left=None, struck=None):
    """The painter of a pane whose top left lies at (ox, oy) in its block: whole, with only the pieces {@code left}, or with a hole."""
    def fn(p: Paint):
        p.lab = sheet.crop(ox, oy, p.w, p.h).lab
        if left is None and struck is None: return
        to = lambda at, pts: [at(x - ox, y - oy) for x, y in pts]
        if struck:
            hole, cracks = struck
            gone = p.draw(lambda d, at: d.polygon(to(at, hole), fill=255))
            line = p.draw(lambda d, at: [d.line(to(at, c), fill=255, width=2) for c in cracks])
            ring = np.hypot(p.x - np.mean([x for x, _ in hole]) + ox, p.y - np.mean([y for _, y in hole]) + oy)
            p.lay('#b9c4bd', line * step(ring, 34, 6) * .5)
        else:
            r = np.random.default_rng(seed_of('tilt', left))
            stand = np.zeros_like(p.x)
            for piece in left:                                          # each has moved a little and shows another bit of sky
                m = p.draw(lambda d, at: d.polygon(to(at, piece), fill=255))
                p.lift(m * (1 - stand) * r.uniform(-.045, .055))
                stand = np.maximum(stand, m)
            gone = 1 - stand
        near = np.maximum(_slide(gone, .9, 0), _slide(gone, 0, .9)), np.maximum(_slide(gone, -.9, 0), _slide(gone, 0, -.9))
        p.lay('#c3cdc5', np.clip(near[0] - gone, 0, 1) * .5)            # light on the cut edge
        p.lay('#7f908c', np.clip(near[1] - gone, 0, 1) * .5)
        p.cut(gone)
    return fn


def _face(s: Solid, x0, y0, x1, y1, z, mat, on=None, both=True, **kw):
    """An upright sheet facing the front."""
    s.quad([(x1, y1, z), (x1, y0, z), (x0, y0, z), (x0, y1, z)], mat, on=on, both=both, **kw)


def _pane(s: Solid, x0, x1, z, sheet: Paint, broken: tuple | None = None, y0: float = 0, y1: float = 16, joined: bool = True, inset=(1.5, 1.5), mat: str = 'pane'):
    """A pane from x0 to x1 that goes on up and down. {@code broken}: (kind, seed) of what is left ({@link _shards}; 'struck': {@link
    _struck}). {@code inset}: how much of its two sides, east and west, the frame covers, in sixteenths."""
    ox = (16 - x1) * 2
    whole = lambda fn, a=y0, b=y1: _face(s, x0, a, x1, b, z, mat, fn)
    if broken is None:
        whole(_glaze(sheet, ox, (16 - y1) * 2))
        return
    kind, seed = broken
    edge = (1.4 if y1 == 16 else 1) * 2, (1.6 if y0 == 0 else 1) * 2
    box = (ox + inset[0] * 2, (16 - y1) * 2 + edge[0], (16 - x0) * 2 - inset[1] * 2, (16 - y0) * 2 - edge[1])
    if kind == 'struck':
        with s.only(down=False) if joined else s.turned(): whole(_glaze(sheet, ox, (16 - y1) * 2, struck=_struck(seed, box)))
        if joined:
            with s.only(down=True): whole(_glaze(sheet, ox, (16 - y1) * 2))
        return
    if not joined:
        whole(_glaze(sheet, ox, (16 - y1) * 2, _shards(seed, box, False, False, kind)))
        return
    for low in (False, True):                                           # the lowest pane of a column is broken in one way, those above it in another
        for on in (False, True):
            here = (box[0], (16 - y1) * 2 if on else box[1], box[2], (16 - y0) * 2 if low else box[3])
            with s.only(up=on, down=low): whole(_glaze(sheet, ox, (16 - y1) * 2, _shards(seed + 200 * low, here, on, low, 'corner' if kind == 'low' and low else kind)))


def _sills(s: Solid, out='concrete', inside: str | None = 'timber:#a39a83', z0=5.5, z1=10.4):
    """The sill outside, which the rain runs off, and the board inside."""
    with s.only(down=False):
        s.box((0, 0, -.7), (16, .8, z0), out, skip=('south',), on={'north': lambda p: p.lift(-p.box(0, p.h - .7, p.w, p.h, .3) * .1)})
        if inside:
            s.box((0, 0, z1), (16, .7, 16.5), inside, skip=('north',))


def _ends(s: Front, *boxes):
    """Closes the ends of what runs along a row, where the row ends: boxes of (y0, z0, y1, z1, material)."""
    for side in ('west', 'east'):
        with s.only(**{side: False}):
            for y0, z0, y1, z1, mat in boxes: s.box((0, y0, z0), (16, y1, z1), mat, only=(side,), hollow=True)


def _plank(s: Solid, x0, y, x1, tall, z, lean=0.0, mat='oldwood', nails=(1.2,), thick=.8):
    """A board nailed across, at a slant; its nails have wept."""
    mid = ((x0 + x1) / 2, y + tall / 2, z)

    def on(p):
        for n in nails:
            for x in (n * 2, p.w - n * 2):
                bolt(p, x, p.h / 2, .8, 'dark')
                weep(p, (x,), p.h / 2, (3, 7), (.6, 1.2), strength=.6)
    with s.turned(('z', lean, mid)):
        s.box((x0, y, z), (x1, y + tall, z + thick), mat, on={'north': on}, loose=True)


# --- Windows -------------------------------------------------------------------------------------------------------


@makes('window_sliding')
def window_sliding(k):
    k.states('window_sliding', {f'condition={c}': _sliding(c) for c in ('whole', 'broken', 'boarded')}, shape=[(0, 0, 6, 16, 16, 10)])
    for name, row in (('window_sliding mixed', ('whole', 'broken', 'whole', 'boarded')),):
        k.show(name, *[(f'window_sliding[condition={c},facing=north]', x, y, 0) for x, c in enumerate(row) for y in range(2)])


def _sliding(cond: str) -> Front:
    """An aluminium window of two sashes that slide past each other: a sash a block, in front and behind by turns; a lone one
    has both, half as wide."""
    s = Front('window_sliding', along='xy')
    m = 'alumi'
    bad = cond != 'whole'
    with s.only(up=False):
        s.box((0, 15.1, 5.6), (16, 16, 10.4), m, skip=('west', 'east'), on={'down': lambda p: seam(p, 0, p.h / 2, p.w, p.h / 2)})
    with s.only(down=False):
        s.box((0, 0, 5.6), (16, 1, 10.4), m, skip=('west', 'east'), on={'up': lambda p: (seam(p, 0, 3, p.w, 3), seam(p, 0, 6.6, p.w, 6.6))})
    _sills(s)
    with s.only(west=False):
        s.box((0, 0, 5.5), (.8, 16, 10.5), m, skip=('up', 'down'))
    with s.only(east=False):
        s.box((15.2, 0, 5.5), (16, 16, 10.5), m, skip=('up', 'down'))
    # A row: this block's sash lies in the front or the back groove by turns.
    for n, z in ((0, 6.9), (1, 8.9)):
        t = .55
        rail = lambda x0, x1, y0, y1: s.box((x0, y0, z - t + .1), (x1, y1, z + t - .1), m, skip=('west', 'east'))
        post = lambda x0, x1: s.box((x0, 0, z - t), (x1, 16, z + t), m, skip=('up', 'down'))
        for j, sides in enumerate(({'west': False, 'east': True}, {'west': True})):
            with s.only(every=('x', 2, n), **sides):
                i = n * 2 + j
                left = {'broken': ('side', 'bare', 'low', 'corner'), 'boarded': ('bare', 'corner', 'side', 'low')}
                _pane(s, .5, 15.5, z, _sheet(('clear', 'curtain', 'curtain', 'clear')[i], i), (left[cond][i], 11 + i + (40 if cond == 'boarded' else 0)) if bad else None,
                      inset=(.7, 1.5 if j == 0 else .7))
                post(*((.8, 1.9) if j == 0 else (-.5, 1.1)))                      # the sashes overlap where they meet
                if j == 0: post(14.9, 16.5)
                with s.only(up=False): rail(0, 16, 14.2, 15.1)
                with s.only(down=False): rail(0, 16, 1, 2.3)
        with s.only(every=('x', 2, n), west=True, east=True): post(14.9, 16.5)
        with s.only(every=('x', 2, n), west=True, east=False): post(14.1, 15.2)
        if n == 0:                                                      # the crescent catch where they meet, inside
            with s.only(every=('x', 2, 0), east=True, up=False):
                s.box((15, 7.2, z + t), (16, 8.6, z + t + .5), 'zinc', skip=('north',))
    with s.only(west=False, east=False):
        for i, (x0, x1, z) in enumerate(((7.5, 15.2, 6.9), (.8, 8.5, 8.9))):
            _pane(s, x0 + .4, x1 - .4, z, _sheet('clear', 4 + i), (('bare', 'side')[i], 33 + i) if bad and (i or cond == 'boarded') else None, inset=(.6, .6))
            for x in (x0, x1 - 1): s.box((x, 0, z - .55), (x + 1, 16, z + .55), m, skip=('up', 'down'))
            with s.only(up=False): s.box((x0 + 1, 14.2, z - .55), (x1 - 1, 15.1, z + .55), m, skip=('west', 'east'))
            with s.only(down=False): s.box((x0 + 1, 1, z - .55), (x1 - 1, 2.3, z + .55), m, skip=('west', 'east'))
    if cond == 'broken':
        with s.only(every=('x', 3, 1), up=False):                       # what is left of a curtain, blown about behind it
            c = 'rag:#a89f8a'
            rag = lambda p: (p.lift(np.sin(p.x * 1.1) * .035), p.cut((p.y > p.h * (.62 + .3 * noise(p.H, p.W, 24, 'rag', octaves=3))) * 1.0))
            s.tube([(16, 14.7, 11.3), (0, 14.7, 11.3)], .22, 'zinc')
            for x in (.6, 15): s.box((x, 14.4, 10.4), (x + .4, 15, 11.6), 'zinc')
            s.quad([(13.5, 14.6, 11.2), (12.4, 0, 12.6), (9, 0, 11.8), (9.6, 14.6, 11.4)], c, on=rag, both=True)
            s.quad([(9.6, 14.6, 11.4), (9, 0, 11.8), (5.6, 0, 13), (6.6, 14.6, 11.2)], c, on=rag, both=True)
    if cond == 'boarded':
        with s.only(every=('x', 2, 0)):
            _plank(s, .3, 11.2, 15.7, 3, 4.5, 2.5)
            with s.only(down=False): _plank(s, .3, 6.7, 15.7, 2.6, 4.5, -4)
            with s.only(down=True): _plank(s, -.6, 7.2, 16.3, 3.4, 4.5, 6, 'oldply')
            _plank(s, .3, 1.6, 15.7, 3, 4.5, 1.5)
        with s.only(every=('x', 2, 1)):
            _plank(s, .3, 10.4, 15.7, 3.2, 4.5, -2, 'oldply')
            _plank(s, .3, 2.6, 15.7, 2.8, 4.5, 3)
            with s.only(down=False): _plank(s, -.4, 6.6, 16.4, 2.4, 3.7, 24, nails=(2.4,))
    return s


@makes('window_ribbon')
def window_ribbon(k):
    k.states('window_ribbon', {f'condition={c}': _ribbon(c) for c in ('whole', 'broken', 'boarded')}, shape=[(0, 0, 6, 16, 16, 10)])
    row = ('broken', 'whole', 'broken', 'broken', 'whole', 'boarded', 'broken', 'whole', 'whole', 'broken')
    k.show('window_ribbon band', *[(f'window_ribbon[condition={c},facing=north]', x, 0, 0) for x, c in enumerate(row)])


def _ribbon(cond: str) -> Front:
    """An office's band of glass: a fin between panes and nothing else, four different panes in turn, one with a flap let out
    at the bottom."""
    s = Front('window_ribbon', along='xy')
    m, z = 'bronze', 8
    with s.only(up=False):
        s.box((0, 15, 6.2), (16, 16, 9.8), m, skip=('west', 'east'))
    with s.only(down=False):
        s.box((0, 0, 6.2), (16, 1.2, 9.8), m, skip=('west', 'east'))
    _sills(s, inside='concrete', z0=5.6, z1=9.9)
    with s.only(west=False): s.box((0, 0, 5.6), (.9, 16, 9.9), m, skip=('up', 'down'))
    with s.only(west=True): s.box((-.45, 0, 5.6), (.45, 16, 9.9), m, skip=('up', 'down'))   # over the joint of two panes
    with s.only(east=False):
        s.box((15.1, 0, 5.6), (16, 16, 9.9), m, skip=('up', 'down'))
    left = {'broken': (('bare', 51), ('low', 52), ('side', 53), ('struck', 54)), 'boarded': (('bare', 71), ('corner', 72), ('low', 73), ('side', 74))}

    def flap(sheet):
        _pane(s, .1, 15.9, z, sheet, None, y0=7)
        s.box((.1, 6.4, z - .6), (16, 7.4, z + .6), m, skip=('west', 'east'))
        with s.turned(('x', 13, (8, 6.6, z))):
            _face(s, 1.4, .8, 15.2, 6.2, z - .1, 'pane', _glaze(sheet, 1.6, 19.6))
            for x0, x1, y0, y1 in ((1, 15.6, 5.6, 6.5), (1, 15.6, .4, 1.4)): s.box((x0, y0, z - .5), (x1, y1, z + .3), m)
            for x in (1, 14.8): s.box((x, 1.4, z - .45), (x + .8, 5.6, z + .25), m, skip=('up', 'down'))
    for n in range(4):
        with s.only(every=('x', 4, n)):
            sheet = _sheet(('clear', 'blind', 'clear', 'blind')[n], 10 + n)
            if cond == 'whole' and n == 2:                              # only the lowest of a high window opens
                with s.only(down=False): flap(sheet)
                with s.only(down=True): _pane(s, .1, 15.9, z, sheet)
            else: _pane(s, .1, 15.9, z, sheet, left[cond][n] if cond in left else None, inset=(.3, .3))
    if cond == 'broken':
        with s.only(every=('x', 4, 0), up=False):                       # a blind that has come down on one side
            s.quad([(15.6, 15, 10.6), (14.8, 5.4, 10.9), (.8, 1.2, 11.4), (1.6, 15, 10.6)], 'plastic:#a5a292', on=_blind, both=True, detail=2)
    if cond == 'boarded':
        ply = lambda p: (bolts(p, 2, 9, .7, 'dark'), weep(p, (3, p.w / 2, p.w - 3), 2, (4, 12), strength=.4), p.lay(GRIME, p.patches(.2, 14, 'wet', edge=.4) * .4, .6))
        for n in (0, 1):
            with s.only(every=('x', 4, n)):
                for on in (False, True):                                # sheet stands on sheet
                    with s.only(down=on): s.box((.15, -.2 - n * .3 if on else .3 + n * .5, 5), (15.85, 15.8 - n * .3, 5.5), 'oldply', on={'north': ply}, loose=True)
        with s.only(every=('x', 4, 2)):
            for y, a in ((11, -2), (6.2, 3), (1.4, -1)): _plank(s, .3, y, 15.7, 3.4, 4.6, a)
        with s.only(every=('x', 4, 3)):                                 # one that hangs by a nail
            with s.turned(('z', -9, (15, 15, 5))):
                s.box((.4, .8, 4.9), (15.4, 15.4, 5.5), 'oldply', on={'north': ply}, loose=True)
    return s


def _blind(p: Paint):
    """The slats of a venetian blind, some bent, some gone."""
    y = p.y + noise(p.H, p.W, 60, 'blind', octaves=2) * 7 + step(p.y / p.h, .3, 1) * (p.x / p.w) * 5
    p.lift(((y % 4) / 4 - .5) * -.12)
    p.cut((y % 4 > 2.6 - 1.1 * step(p.y / p.h, .5, 1)) * 1.0)
    for x in (.2, .8): p.lift(-p.box(p.w * x - .6, 0, p.w * x + .6, p.h) * .08)
    gone = noise(p.H, p.W, 80, 'gone', octaves=2)
    p.cut((gone > .8 - .25 * p.y / p.h) * (np.floor(y / 4) % 3 > 0) * 1.0)


@makes('window_frosted')
def window_frosted(k):
    k.states('window_frosted', {f'condition={c}': _frosted(c == 'broken') for c in ('whole', 'broken')}, shape=[(0, 0, 5, 16, 16, 10)])


def _frosted(broken: bool) -> Front:
    """A bathroom window: rolled glass in two narrow sashes behind a grille of aluminium bars that stands off the wall."""
    s = Front('window_frosted', along='x')
    m = 'alumi'
    with s.only(up=False): s.box((0, 15.1, 5.8), (16, 16, 10.4), m, skip=('west', 'east'))
    with s.only(down=False): s.box((0, 0, 5.8), (16, 1, 10.4), m, skip=('west', 'east'))
    _sills(s, z0=5.7, z1=10.5)
    for side, x in (('west', 0), ('east', 15.2)):
        with s.only(**{side: False}): s.box((x, 0, 5.7), (x + .8, 16, 10.5), m, skip=('up', 'down'))
    for i, (x0, x1, z) in enumerate(((7.4, 15.9, 7.3), (.1, 8.6, 8.9))):
        _pane(s, x0 + .3, x1 - .3, z, _sheet('frost', i), ('low', 81) if broken and i == 0 else None, y0=1, y1=15.1, joined=False, inset=(.8, .8))
        for x in (x0, x1 - 1.1): s.box((x, 1, z - .5), (x + 1.1, 15.1, z + .5), m, skip=('up', 'down'))
        for y in (1, 14.1): s.box((x0 + 1.1, y, z - .4), (x1 - 1.1, y + 1, z + .4), m, skip=('west', 'east'))
    for y in (3, 12.4):
        if broken and y == 3:
            s.tube([(0, 3.62, 4.4), (6, 3.5, 4.4), (10.5, 2.2, 3.8)], .35, m)
        else:
            s.box((0, y, 4.1), (16, y + .7, 4.6), m, skip=('west', 'east'), hollow=True)
        for side, x in (('west', .3), ('east', 15.1)):
            with s.only(**{side: False}): s.box((x, y, 4.6), (x + .6, y + .7, 5.8), m, skip=('north', 'south'))
    for i in range(8):
        x = .8 + i * 2
        if broken and i in (5, 6):
            if i == 5: s.tube([(x, 14.4, 3.8), (x - .2, 9, 3.7), (x - 1.4, 5.5, 2.4), (x - 3, 3.4, 1.8)], .3, m)
            continue
        s.box((x, 1.6, 3.6), (x + .55, 14.6, 4.1), m, hollow=True)
    return s


@makes('shopfront_glass')
def shopfront_glass(k):
    k.states('shopfront_glass', {f'condition={c}': _shopfront(c) for c in ('whole', 'broken', 'boarded')}, shape=[(0, 0, 6, 16, 16, 10)])
    row = ('whole', 'broken', 'broken', 'whole', 'boarded', 'boarded', 'boarded')
    k.show('shopfront_glass mixed', *[(f'shopfront_glass[condition={c},facing=north]', x, y, 0) for x, c in enumerate(row) for y in range(3)])


def _shopfront(cond: str) -> Front:
    """A shop's front of plate glass in aluminium, on a stone foot."""
    s = Front('shopfront_glass', along='xy')
    m, z = 'alumi', 8
    with s.only(up=False): s.box((0, 14.4, 5.9), (16, 16, 10.1), m, skip=('west', 'east'), on={'side': lambda p: seam(p, 0, 1.2, p.w, 1.2, .6, .1)})
    with s.only(down=False):
        s.box((0, 0, 4.8), (16, 1.6, 11.2), 'concrete', skip=('west', 'east', 'down'))
        s.box((0, 1.6, 6), (16, 3.8, 10), m, skip=('west', 'east', 'down'), on={'side': lambda p: seam(p, 0, 3, p.w, 3, .6, .1)})
    with s.only(west=False): s.box((.05, 0, 6.3), (1.1, 16, 9.7), m, skip=('up', 'down'))
    with s.only(west=True): s.box((-.6, 0, 6.3), (.6, 16, 9.7), m, skip=('up', 'down'))      # between two panes, over the joint
    with s.only(east=False): s.box((14.9, 0, 6.3), (15.95, 16, 9.7), m, skip=('up', 'down'))
    with s.only(up=False): _ends(s, (14.4, 5.9, 16, 10.1, m))
    with s.only(down=False): _ends(s, (0, 4.8, 1.6, 11.2, 'concrete'), (1.6, 6, 3.8, 10, m))
    for n in range(3):
        with s.only(every=('x', 3, n)):
            sheet = _sheet('clear', 20 + n)
            left = {'broken': (('bare', 91), ('side', 95), ('low', 93)), 'boarded': (('bare', 121), ('bare', 122), ('side', 123))}
            _pane(s, .1, 15.9, z, sheet, left[cond][n] if cond in left else None, inset=(.4, .4))
    if cond == 'whole':
        with s.only(every=('x', 3, 1), down=False):
            s.quad([(13.4, 14.6, 7.8), (13.7, 5.6, 7.8), (6.2, 5.3, 7.8), (5.9, 14.3, 7.8)], 'paper', on=_poster, detail=2)
        with s.only(every=('x', 3, 2), down=False):
            s.quad([(6.4, 14, 7.8), (6.4, 10.4, 7.8), (2.2, 10.4, 7.8), (2.2, 14, 7.8)], 'paper', on=lambda p: label(p, .4, .4, p.w - .4, p.h - .4, 'cream', 'dark', 3, 'blue'))
    if cond == 'broken':
        for n, fell in enumerate((((4, 14, 6.2), (9.6, -16, 3.4)), ((11.4, 9, 4.6),), ((3, -24, 3), (12.4, 18, 5.2)))):
            with s.only(every=('x', 3, n), down=False):                 # what fell, leaning on the frame
                for x, a, h in fell:
                    with s.turned(('z', a, (x, 1.6, 5.6)), ('x', -9, (x, 1.6, 5.6))):
                        s.quad([(x + 1.4, 1.6 + h, 5.5), (x + 1.8, 1.7, 5.5), (x - 1.9, 1.7, 5.5), (x - .6, 1.6 + h * .62, 5.5)], 'pane', on=lambda p: p.lift(-.03), both=True)
    if cond == 'boarded':
        with s.only(every=('x', 3, 0)):
            s.box((.3, .4, 5), (15.8, 15.7, 5.6), 'oldply', on={'north': lambda p: (bolts(p, 2, 9, .7, 'dark'), weep(p, (4, 16, 27), 2, (5, 14), strength=.4), p.lay(GRIME, p.patches(.22, 14, 'wet', edge=.4) * .45, .6))}, loose=True)
        with s.only(every=('x', 3, 0), down=False):
            s.quad([(13.2, 14.2, 4.9), (13.5, 2.6, 4.9), (2.9, 2.3, 4.9), (2.6, 13.9, 4.9)], 'paper', on=_keep_out, detail=2)
        with s.only(every=('x', 3, 1)):
            for y, a, mat in ((12.4, 2, 'oldwood'), (8.2, -3, 'oldwood'), (4, 1, 'oldply'), (.4, -2, 'oldwood')): _plank(s, .2, y, 15.9, 3, 4.7, a, mat)
        with s.only(every=('x', 3, 2)):
            tin = lambda p: (bolts(p, 2, 14, .8, 'dark'), weep(p, (2, 16, 30), 2, (8, 20), strength=.5))
            for low in (False, True):
                with s.only(down=low): s.box((.2, .2, 5.1), (15.9, 15.9, 5.5), 'corrugated:grey', on={'north': tin}, loose=True)
    return s


def _poster(p: Paint):
    """A sale that is over: two words over pictures nobody can make out any more, bleached by the sun."""
    p.lay(tone('cream'), np.full_like(p.x, .8))
    patch(p, 0, 0, p.w, p.h * .46, 'red', .1)
    size = min(p.w / 2 - .6, p.h * .42)
    text(p, '特売', p.w / 2, p.h * .23 - size / 2, size, 'cream', anchor='middle', worn=.06)
    patch(p, 2, p.h * .52, p.w * .5, p.h * .74, '#7f9186', .2); patch(p, p.w * .56, p.h * .52, p.w - 2, p.h * .74, '#a3966f', .2)
    for y in (.80, .86, .92): p.lay(tone('dark'), p.box(2, p.h * y - .5, p.w * (.9 if y < .9 else .6), p.h * y + .5, .2) * .5)
    p.lay('#c9c6b4', np.full_like(p.x, .25))
    p.cut(p.draw(lambda d, at: d.polygon([at(p.w + 1, p.h + 1), at(p.w - 8, p.h + 1), at(p.w + 1, p.h - 9)], fill=255)))


def _keep_out(p: Paint):
    p.lay(tone('cream'), p.box(0, 0, p.w, p.h), .65)
    for i, two in enumerate(('立入', '禁止')): text(p, two, p.w / 2, 1.6 + i * 22, 20.4, 'red', anchor='middle', worn=.12)


# --- Shutters and screens ------------------------------------------------------------------------------------------


# What has happened to a piece of shutter, by variant: patches of rust (x, y, wide, high), knocks (x, y, r), streaks of wet
# (x, y, long, wide), in texels from its top left. All of it dies out towards its two sides, so any piece fits beside any other.
MARKS = {
    'top': (((20, 27, 8, 1.8),), ((11, 14, 6),), ((9, 0, 34, 5),)),
    'top1': ((), (), ((21, 0, 26, 7), (13, 0, 14, 3))),
    'top2': ((), ((14, 22, 5),), ((15, 0, 40, 4),)),
    'top3': ((), ((21, 8, 4), (17, 13, 5)), ((8, 0, 20, 4),)),
    'top4': ((), (), ((18, 0, 38, 9),)),
    'foot': (((9, 28, 7, 5), (13, 20, 5, 1.8)), ((20, 12, 7),), ((23, 0, 30, 4),)),
    'foot1': (((22, 31, 12, 3),), (), ((12, 0, 22, 6),)),
    'foot2': (((20, 27, 7, 3.2), (14, 31, 9, 3)), ((13, 19, 6),), ()),
    'foot3': (((8, 32, 8, 3),), ((17, 24, 5),), ((16, 0, 34, 8),)),
    'foot4': (((20, 30, 9, 4),), (), ((10, 0, 28, 3),)),
}


def _rolled(kind: str, more=None):
    """The painter of a piece of shutter: the slats, and what has happened there ({@link MARKS})."""
    def fn(p: Paint, right: float = 16, top: float = 16):
        ox, oy = (16 - getattr(p, 'right', right)) * 2, (16 - getattr(p, 'top', top)) * 2
        foot = kind.startswith('foot')
        whole = _slats().crop(ox, oy + 32 * foot, p.w, p.h)
        p.lab = whole.lab
        x, y = p.x + ox, p.y + oy
        inside = step(x, 0, 7) * step(x, 32, 25)
        at = np.clip((y * SS).astype(int), 0, 127), np.clip((x * SS).astype(int), 0, 127)
        ragged = noise(128, 128, 30, 'ragged', kind, octaves=5, rough=.65)[at]
        slat = (y % 4) / 4
        rust, knocks, wet = MARKS[kind]
        for cx, cy, long, wide in wet:
            p.lay(GRIME, inside * step(np.abs(x - cx + (ragged - .5) * 3), wide, wide * .2) * step(y, cy + long, cy + long * .2) * (.24 + ragged * .14), .75)
        for cx, cy, r in knocks:
            dent(p, cx - ox, cy - oy, r, .1)
        if foot:                                                        # where the street has splashed it: along the whole row
            low = noise(128, 128, 22, 'splash', octaves=4)[at]
            p.lay(GRIME, step(y, 18, 32) * .38, .5)
            p.lay(OLDRUST, step(low * .7 + step(y, 24, 32) * .5, .74, .98) * .6, .5)
        for cx, cy, w, h in rust:                                       # it eats along the joints and weeps from them
            joint = step(slat, .5, .85) * .28
            d = np.hypot((x - cx) / w, (y - cy) / h) + (ragged - .5) * 2.0 - joint
            below = step(np.abs(x - cx), w * .8, w * .2) * step(y, cy - 1, cy + 1) * step(y, cy + h + 12, cy + h * .4)
            p.lay(OLDRUST, inside * below * step(ragged, .35, .7) * .4, .7)
            p.lay(OLDRUST, inside * step(d, 1.35, .7) * .4, .85)
            p.lay(OLDRUST, inside * step(d, .85, .7) * .85, np.clip(.3 + (1 - ragged) * .6, 0, 1))
        if hasattr(p, 'tilt'): p.lift(p.tilt[1] * (.16 if p.tilt[1] < 0 else .05) - abs(p.tilt[0]) * .05 * (1 if p.tilt[0] > 0 else -.6))    # a fold catches the light or loses it
        if more: more(p)
    return fn


@makes('roller_shutter')
def roller_shutter(k):
    looks = {f'state={c}': _shutter(c) for c in ('open', 'half', 'closed', 'bent')}
    body = [(0, 0, 6, 16, 16, 10)]
    k.states('roller_shutter', looks, item='state=closed', shape={'state=open': [], 'state=half': [(0, 6, 6, 16, 16, 10)], '': body})
    at = lambda st, x, y, z=0: (f'roller_shutter[facing=north,state={st}]', x, y, z)
    k.show('roller_shutter front', *[at(st, x, y) for x, col in enumerate(('closed closed closed', 'closed closed closed', 'half closed closed', 'open open open', 'bent closed closed', 'bent bent closed'))
                                     for y, st in enumerate(col.split())])


def _shutter(state: str) -> Front:
    """Steel slats that roll up into a case: guides where the row ends, the case over the top one, the bottom bar at the foot."""
    s = Front('roller_shutter', along='xy', even=True)
    z = 8
    for side, x in (('west', .1), ('east', 14.8)):
        with s.only(**{side: False}): s.box((x, 0, 6.3), (x + 1.1, 16, 9.7), 'zinc', skip=('up', 'down'), on={'side': lambda p: weep(p, (1,), 3, (8, 22), strength=.4)})
    with s.only(up=False):
        case = lambda p: (seam(p, 0, p.h - 3, p.w, p.h - 3, .7, .13), weep(p, (2.5,), 3, (4, 9), colour=OLDRUST, strength=.6), bolt(p, 2.5, 3))
        s.box((0, 9.4, 3.6), (16, 16, 12.4), 'case', skip=('west', 'east'), on={'north': case, 'south': case, 'up': lambda p: p.lay(DUST, p.patches(.5, 12, 'd', edge=.5) * .4)})
        for side, x in (('west', 0), ('east', 16)):
            with s.only(**{side: False}):
                s.box((max(0, x - .5), 9.3, 3.4), (min(16, x + .5), 16, 12.6), 'case', skip=('up',))

    def bar(y):
        lock = lambda p: (seam(p, 0, 1.1, p.w, 1.1, .6, .12), panel(p, 12, 1.4, 20, p.h - .6, 'dark', -.1), weep(p, (6, 28), 1, (1, 3)))
        s.box((0, y, 7.1), (16, y + 1.7, 8.9), 'zinc', skip=('west', 'east'), on={'north': lock, 'south': lock})
        s.box((5.6, y + .5, 6.7), (10.4, y + .9, 7.1), 'iron')          # what one lifts it by
    fall = lambda y0, y1, kind, zz=z, **kw: s.facet([(16, y1, zz), (16, y0, zz), (0, y0, zz), (0, y1, zz)], 'slats', _rolled(kind), **kw)
    back = lambda y0, y1, kind: s.facet([(0, y1, z), (0, y0, z), (16, y0, z), (16, y1, z)], 'slats', _rolled(kind), both=False)
    kinds = lambda row: [(n, row + (str(n) if n else '')) for n in range(5)]
    if state == 'closed':
        for low, row in ((True, 'top'), (False, 'foot')):
            for n, kind in kinds(row):
                with s.only(every=('x', 5, n), down=low): fall(0, 16, kind, both=False)
            with s.only(down=low): back(0, 16, row + '4')
        with s.only(down=False):
            bar(0)
            with s.only(every=('x', 7, 1)):                             # why it is shut, in somebody's hand
                s.quad([(12.2, 15.3, 7.9), (12.5, 8.3, 7.9), (7.1, 8.1, 7.9), (6.8, 15.1, 7.9)], 'paper', on=_notice, detail=2)
    if state == 'half':
        for n, kind in kinds('top'):
            with s.only(every=('x', 5, n)): fall(7, 16, kind, both=False)
        back(7, 16, 'top4')
        bar(5.6)
    if state == 'open':
        with s.only(up=False):
            fall(7.6, 9.6, 'top4')
            bar(6.2)
    if state == 'bent':
        for n in (0, 1):
            with s.only(every=('x', 2, n), down=True): _buckled(s, n)
        for n in range(3):
            with s.only(every=('x', 3, n), down=False): (_ripped, _stove_in, _pushed_up)[n](s)
    return s


def _notice(p: Paint):
    """A sheet of paper taped up at its corners: a heading that can be read, then somebody's lines, bleached and run."""
    p.lay(tone('#c2bdaa'), np.full_like(p.x, .9), .5 + (noise(p.H, p.W, 40, 'sheet', octaves=3) - .5) * .4)
    text(p, '閉店', p.w / 2, 1.6, 9, '#33383a', anchor='middle', worn=.1)
    r = p.rng('lines')
    for y in np.arange(13.2, p.h - 3, 2.4): p.lay('#4c5152', p.box(3, y, 3 + (p.w - 6) * r.uniform(.55, 1), y + .9, .2) * .55)
    p.lay('#8c7650', step(noise(p.H, p.W, 60, 'run', octaves=3) + p.y / p.h * .4, .85, 1.1) * .4)
    for x, y in ((1, 1), (p.w - 1, 1), (p.w - 1, p.h - 1)): p.lay('#8e8258', p.box(x - 2.4, y - 1.6, x + 2.4, y + 1.6, .2) * .8)
    p.cut(p.draw(lambda d, at: d.polygon([at(-1, p.h + 1), at(6, p.h + 1), at(-1, p.h - 5)], fill=255)))


def _mesh(s: Front, rows, kind: str, more=None):
    """A sheet of slats pushed out of shape: rows of points from the top down, each row from the west; two triangles to a mesh."""
    for a, b in zip(rows, rows[1:]):
        for (p, q), (u, v) in zip(zip(a, a[1:]), zip(b, b[1:])):
            for tri in ((q, v, p), (p, v, u)):
                if len({tuple(c) for c in tri}) == 3: s.facet(tri, 'slats', _rolled(kind, more))


def _buckled(s: Front, n: int):
    """The slats above a hole: still in their guides, folded where the pull from below went through them."""
    top, foot = [(x, 16, 8) for x in (0, 5, 11, 16)], [(x, 0, 8) for x in (0, 5, 11, 16)]
    mid = ((0, 9, 8), (5.6, 8.2, 6.1), (11, 9.8, 8.8), (16, 9, 8)) if n else ((0, 8, 8), (4.6, 9.4, 8.7), (10.6, 7, 5.8), (16, 8, 8))
    _mesh(s, (top, mid, foot), f'top{2 + n}')


def _lip(p: Paint):
    """A torn lower edge: slats part at their joints, each at its own place, and rust sets in there."""
    j = noise(p.H, p.W, 34, 'lip', octaves=2)
    y = p.y - p.h + 1 + np.floor(j * 3.4) * 1.6
    p.lay(RUST, step(y, -5, 0) * .45, .5)
    p.cut((y > 0) * 1.0)


def _on(a, b, c, x: float, y: float) -> tuple:
    """The point at x, y in the plane of three others: what a {@link Front#facet} of four corners needs to meet its neighbours."""
    a, b, c = (np.array(p, float) for p in (a, b, c))
    n = np.cross(b - a, c - a)
    return x, y, float(a[2] - (n[0] * (x - a[0]) + n[1] * (y - a[1])) / n[2])


def _ripped(s: Front):
    """Torn open across the middle: what is above hangs out over the street like a lip, what is below lies folded forward, and one
    slat still holds on at one end."""
    a = [(x, 16, 8) for x in (0, 3.6, 8, 12.6, 16)]
    b = [(0, 12, 8), (3, 12.7, 7), (8.4, 11.8, 4.4), (13.2, 12.8, 7), (16, 12, 8)]
    _mesh(s, (a, [a[0]] + b[1:]), 'top')                               # its west corner is one flat piece with the strip below
    lip = lambda *pts: s.facet(pts, 'slats', _rolled('top4', _lip))
    tip = (7.8, 8.6, 3.0)
    lip(b[2], tip, _on(b[2], tip, b[1], 3.2, 10.4), b[1])
    lip(b[3], _on(b[3], tip, b[2], 12.9, 9.8), tip, b[2])
    side = lambda *pts: s.facet(pts, 'slats', _rolled('foot3'))         # what stayed in the guides
    w, e = (lambda x, y: _on(b[1], b[0], (0, 0, 8), x, y)), (lambda x, y: _on(b[3], b[4], (16, 0, 8), x, y))
    side(b[1], w(1.7, 6), (0, 6, 8), a[0]); side(w(1.7, 6), w(2.3, 3), w(2.6, 0), (0, 0, 8), (0, 6, 8))       # a facet has to be convex
    side(b[4], (16, 6, 8), e(14.6, 6), b[3]); side((16, 6, 8), (16, 0, 8), e(13, 0), e(13.6, 2.6), e(14.6, 6))
    low = lambda *pts: s.facet(pts, 'slats', _rolled('foot1', lambda p: p.cut((p.y < np.floor(noise(p.H, p.W, 30, 'rip', octaves=2) * 3) * 1.4) * 1.0)))
    fold, foot = (8.2, 2.8, 4.0), (8.2, .8, 7.0)                        # folded forward over the bar, each half two triangles
    low(fold, foot, (2.7, 2.6, 7.2)); low(foot, (2.6, .4, 7.7), (2.7, 2.6, 7.2))
    low((13.6, 2.4, 7.2), foot, fold); low((13.6, 2.4, 7.2), (13.2, .4, 7.7), foot)
    s.facet([(13.9, 8.2, 7.2), (14, 6.2, 7.2), (5.0, 1.6, 2.6), (4.8, 3.5, 2.4)], 'slats', _rolled('foot3'))
    s.tube([(0, .85, 8), (5, .85, 7.7), (8.4, 1.4, 6.7), (12, .85, 7.7), (16, .85, 8)], 1.15, 'zinc', ends=False)
    s.facet([(10.4, .25, .4), (3.2, .15, 1.6), (3.5, .15, 3.5), (10.7, .3, 2.3)], 'case', lambda p: (seam(p, 0, 2.6, p.w, 2.6, .7, .14), p.lay(OLDRUST, p.patches(.2, 8, 'off', edge=.1) * .7, .5)))       # one that came right off, on the ground


def _stove_in(s: Front):
    """Something has driven into it: a great hollow above the foot, the bar bowed inwards with it, creases running to the guides."""
    xs = (0, 3.4, 8.6, 13, 16)
    row = lambda y, *zs: [(x, y + d, z) for x, (z, d) in zip(xs, zs)]
    _mesh(s, (row(16, (8, 0), (8, 0), (8, 0), (8, 0), (8, 0)), row(12, (8, 0), (7.4, .5), (7.0, .9), (7.5, .3), (8, 0)),
              row(7.4, (8, 0), (9.6, .4), (11.6, -.3), (9.4, .3), (8, 0))), 'top2')
    _mesh(s, (row(7.4, (8, 0), (9.6, .4), (11.6, -.3), (9.4, .3), (8, 0)), row(3.6, (8, 0), (10.4, 0), (12.4, .4), (10.8, -.2), (8, 0)), row(.9, (8, 0), (9.4, 0), (10.8, .3), (9.8, 0), (8, 0))), 'foot1')
    s.tube([(0, .85, 8), (3.4, .9, 9.4), (8.6, 1.2, 10.8), (13, .9, 9.8), (16, .85, 8)], 1.15, 'zinc', ends=False)


def _pushed_up(s: Front):
    """Levered up from below, high enough to crawl under: the bar bent like a bow, the slats above it crumpled in folds."""
    xs = (0, 2.6, 5.4, 10.8, 13.8, 16)
    a = [(x, 16, 8) for x in xs]
    b = [(0, 12.4, 8), (2.8, 13, 7.4), (5.4, 13.7, 5.6), (10.8, 14, 5.2), (13.8, 13, 7), (16, 12.4, 8)]
    c = [(0, 7, 8), (2.4, 8.6, 8.3), (5.0, 11.6, 9), (11.2, 12, 8.8), (14, 8.6, 8.4), (16, 7, 8)]
    d = [(0, .9, 8), (1.8, 1.1, 7.6), (4.4, 9.2, 6), (11.6, 10, 5.4), (14.4, 1.4, 7.4), (16, .9, 8)]
    _mesh(s, (a, b, c), 'top1')
    _mesh(s, (c, d), 'foot4')
    s.tube([(0, .85, 8), (1.6, .95, 7.7), (4.2, 8.7, 6.2), (6.6, 10.3, 5.6), (11.6, 9.8, 5.4), (14.4, 1.3, 7.4), (16, .85, 8)], 1.15, 'zinc', ends=False)


@makes('shoji_screen')
def shoji_screen(k):
    """Paper on a lattice of laths, in frames that slide one behind the other; four of them in turn, each with its own losses."""
    s = Front('shoji_screen', along='xy', wear=.7)
    wood, lath = 'timber:#7d6b52', 'timber:#8d7a5d'
    for n in range(4):
        z = 7.3 if n % 2 else 8.8
        with s.only(every=('x', 4, n)):
            for x in (0, 15): s.box((x, 0, z - .5), (x + 1, 16, z + .5), 'timber_up:#7d6b52', skip=('up', 'down'))
            with s.only(up=False): s.box((1, 14.8, z - .4), (15, 16, z + .4), wood, skip=('west', 'east'))
            with s.only(down=False):
                s.box((1, 0, z - .4), (15, 1.4, z + .4), wood, skip=('west', 'east'))
                s.box((1, 1.4, z - .15), (15, 5.2, z + .2), 'timber_up:#6f5d45', skip=('west', 'east', 'up', 'down'))
                s.box((1, 5.2, z - .4), (15, 6, z + .4), wood, skip=('west', 'east'))
            for low, y0 in ((True, 0), (False, 6)):
                with s.only(down=low):
                    _face(s, .8, y0, 15.2, 16, z + .2, 'washi', _paper(n, low))
                    for x in (5.5, 10.2): s.box((x, y0, z - .2), (x + .3, 16, z + .15), 'timber_up:#8d7a5d', skip=('up', 'down', 'south'), hollow=True)
                    for (cx, cy, wide, tall, lean) in FLAPS.get((n, low), ()):     # a piece of paper that hangs from what holds it still
                        s.quad([(cx + wide, cy, z + .25), (cx + wide - .5, cy - tall, z + 1.4 + lean), (cx + .4, cy - tall * .8, z + .9 + lean), (cx, cy, z + .25)], 'washi', on=_aged(n), both=True)
            with s.only(down=True): s.box((1, 3.5, z - .15), (15, 3.8, z + .1), lath, skip=('west', 'east', 'south'), hollow=True)
            for y in (7.5, 11.5): s.box((1, y, z - .15), (15, y + .3, z + .1), lath, skip=('west', 'east', 'south'), hollow=True)
            with s.only(up=True): s.box((1, 15.7, z - .15), (15, 16, z + .1), lath, skip=('west', 'east', 'up', 'south'), hollow=True)
    k.prop('shoji_screen', s, shape=[(0, 0, 7, 16, 16, 10)])


FLAPS = {(1, False): ((5.8, 11.4, 4.2, 3.2, .3),), (2, True): ((10.5, 11.4, 4.4, 3.6, .2),), (3, False): ((1.2, 15.6, 4, 3, 0),)}


def _aged(n: int):
    def fn(p: Paint):
        p.lay(tone('#c4bca4'), np.full_like(p.x, .85), .5 + (noise(p.H, p.W, 70, 'pap', n, octaves=3) - .5) * .35)
    return fn


def _paper(n: int, above: bool):
    """The paper of one screen, its upper or its lower part: yellowed, wet from the floor up, torn in few places, one pane mended with a patch."""
    # by screen: which panes (column, row from the top) are gone, which torn from a corner, which poked by a finger, which patched
    lost = {(0, False): ((), ((2, 2),), (), ((1, 1),)), (1, False): (((1, 1),), (), ((0, 2),), ()), (2, False): ((), ((0, 2),), ((1, 0),), ()), (3, False): (((2, 0),), ((1, 1), (2, 1)), (), ()),
            (0, True): ((), (), ((1, 2),), ()), (1, True): ((), ((2, 0),), (), ()), (2, True): (((0, 1),), (), (), ((1, 3),)), (3, True): ((), ((0, 3),), (), ())}

    def fn(p: Paint):
        _aged(n)(p)
        if not above: p.lay('#7d6a48', step(noise(p.H, p.W, 60, 'wet', n, octaves=4) * .5 + p.y / p.h * .8, .72, .95) * .5)
        p.lay('#7d6a48', step(noise(p.H, p.W, 80, 'stain', n, above, octaves=3), .74, .8) * .22)
        for x in (.8, 5.65, 10.35, 15.2): p.lift(-p.box((x - .8) * 2 - .9, 0, (x - .8) * 2 + .9, p.h, 1) * .05)
        for y in (3.65, 7.65, 11.65, 15.85): p.lift(-p.box(0, (16 - y) * 2 - .9, p.w, (16 - y) * 2 + .9, 1) * .05)
        cx, cy = (.4, 9.7, 19.1, 28.4), (0, 8.6, 16.6, 24.6, 32)
        r = np.random.default_rng(seed_of('torn', n, above))
        hole = lambda *pts: p.cut(p.draw(lambda d, at: d.polygon([at(*c) for c in pts], fill=255)))
        gone, corner, finger, mended = lost[n, above]
        cell = lambda c: (cx[2 - c[0]] + .3, cy[c[1]] + .3, cx[3 - c[0]] - .3, cy[c[1] + 1] - .3)
        for c in gone:
            a, b, u, v = cell(c)
            hole((a, b), (u, b), (u, v - 1.5), (u - 2.5, v - .4), (u - 4, v - 2.4), (a + 2.6, v - 1), (a + 1, v - 3), (a, v - 2.6))
        for c in corner:
            a, b, u, v = cell(c)
            hole((a, b), (u - 1, b), (u - 2.6, b + 2.2), (u - 4.6, b + 2.6), (a + 3.4, b + 5.4), (a + .8, b + 6), (a, v - .6))
        for c in finger:
            a, b, u, v = cell(c)
            x, y = a + (u - a) * r.uniform(.35, .6), b + (v - b) * r.uniform(.4, .6)
            hole((x - 1.6, y - .4), (x - .2, y - 1.7), (x + 1.7, y - .6), (x + 1.2, y + 1.3), (x - .8, y + 1.5))
        for c in mended:
            a, b, u, v = cell(c)
            m = p.draw(lambda d, at: d.polygon([at(a + 2, b + 1.4), at(u - 1.6, b + 2), at(u - 2.2, v - 1.6), at(a + 1.6, v - 2.2)], fill=255))
            p.lay('#d0cbb9', m * .8); p.lift(-np.clip(_slide(m, .7, .7) - m, 0, 1) * .07)
    return fn


# --- Balconies and awnings -----------------------------------------------------------------------------------------


@makes('balcony_railing')
def balcony_railing(k):
    """Flat bar and square bars, painted brown once: a post where it ends and every third block, a bar bent here and there."""
    s = Front('balcony_railing', along='x')
    m = 'coat:#51463e'
    s.box((0, 14.2, 13.3), (16, 15.2, 15.7), m, skip=('west', 'east'), on={'up': lambda p: p.lay(OLDRUST, p.patches(.2, 9, 'top', edge=.1) * .7, .6)})
    s.box((0, 2, 14), (16, 2.9, 15), m, skip=('west', 'east'))
    for i in range(8):
        x = 1.7 + i * 2
        bar = lambda: s.box((x, 2.9, 14.2), (x + .6, 14.2, 14.8), m, skip=('up', 'down'), hollow=True)
        if i != 4:
            bar()
            continue
        for n in range(4):
            with s.only(every=('x', 4, n)):
                if n == 2: s.tube([(x + .3, 2.8, 14.5), (x + .5, 6, 14.3), (x + 1.5, 8.6, 13.4), (x + .9, 11.5, 14), (x + .3, 14.3, 14.5)], .32, m)
                else: bar()

    def post(x):
        s.box((x + .15, 0, 13.8), (x + 1.05, 14.2, 15.2), m, skip=('up', 'down'))
        s.box((max(0, x - .6), 0, 13.2), (min(16, x + 1.8), .5, 15.8), 'rust', skip=('down',), on={'up': lambda p: bolts(p, 1, r=.6)})
    with s.only(west=False): post(0)
    with s.only(east=False): post(14.8)
    with s.only(west=True, every=('x', 3)): post(0)
    k.prop('balcony_railing', s, shape=[(0, 0, 13, 16, 16, 16)])


@makes('balcony_panel')
def balcony_panel(k):
    """Panels of frosted resin in aluminium, green with algae at the foot; one in four has lost a corner."""
    s = Front('balcony_panel', along='x')
    m = 'alumi'
    s.box((0, 14.4, 13.2), (16, 15.4, 15.8), m, skip=('west', 'east'))
    for y in (1.2, 12): s.box((0, y, 14), (16, y + 1, 15), m, skip=('west', 'east'))
    for x in (4, 11.4): s.box((x, 13, 14.2), (x + .6, 14.4, 14.8), m, skip=('up', 'down'))
    s.box((0, 0, 13.9), (1, 14.4, 15.1), m, skip=('up', 'down'))
    with s.only(east=False): s.box((15, 0, 13.9), (16, 14.4, 15.1), m, skip=('up', 'down'))
    for n in range(4):
        with s.only(every=('x', 4, n)):
            _face(s, .8, 2, 16, 12.2, 14.5, 'pane', _resin(n))
    k.prop('balcony_panel', s, shape=[(0, 0, 13, 16, 16, 16)])


def _resin(n: int):
    def fn(p: Paint):
        p.lab = _sheet('frost', n % 3 + 4).crop(0, 6, p.w, p.h).lab
        p.lay('#6f8a80', np.full_like(p.x, .35))
        p.lift(np.cos(p.x * 2 * np.pi / 4) * .012)
        p.lay(MOSS, step(noise(p.H, p.W, 40, 'algae', n, octaves=4) * .7 + (p.y / p.h) ** 2 * .7, .72, 1.05) * .6, .35)
        p.lay(GRIME, step(p.y, 5, 0) * .3, .8)
        if n == 2:
            gone = p.draw(lambda d, at: d.polygon([at(p.w + 2, 3), at(p.w - 5, 4.5), at(p.w - 7, 9), at(p.w - 13, 13), at(p.w - 11.5, p.h + 1), at(p.w + 2, p.h + 1)], fill=255))
            for a in ((-7, 9, -17, 5), (-13, 13, -22, 15)): p.lift(p.draw(lambda d, at: d.line([at(p.w + a[0], a[1]), at(p.w + a[2], a[3])], fill=255, width=2)) * .12)
            p.lift(np.clip(p.shift(gone, -.9, 0) - gone, 0, 1) * .1)
            p.cut(gone)
    return fn


@makes('awning_red', 'awning_green', 'awning_blue')
def awning(k):
    for colour, hue in (('red', '#8a4f44'), ('green', '#566e5c'), ('blue', '#536a76')):
        k.prop(f'awning_{colour}', _awning(hue, colour), shape=[(0, 11, 7, 16, 16, 16), (0, 5, 0, 16, 11, 7)])


def _awning(hue: str, name: str) -> Front:
    """Striped canvas over a shop: from a rail on the wall out over the pavement, sagging between its arms, with a scalloped
    edge; every fourth block it is torn and hangs in strips."""
    s = Front('awning', along='x', dirt=.8)
    tone_ = tone(hue)
    s.box((0, 14.4, 15), (16, 15.7, 16), 'iron', skip=('west', 'east', 'south'))
    s.tube([(0, 6.9, -2.2), (16, 6.9, -2.2)], .45, 'iron', ends=False)
    _ends(s, (14.4, 15, 15.7, 16, 'iron'))
    for side, x in (('west', -.2), ('east', 15.8)):
        with s.only(**{side: False}): s.box((x, 6.4, -2.7), (x + .4, 7.4, -1.7), 'iron')

    def arm(x):
        s.tube([(x, 7.2, 15.8), (x, 6.75, -2.0)], .35, 'rust')
        s.tube([(x, 13.2, 15.4), (x, 7, -2.0)], .2, 'iron')
        s.box((x - .7, 6, 15.4), (x + .7, 9, 16), 'rust', skip=('south',))
    with s.only(west=False): arm(.7)
    with s.only(east=False): arm(15.3)
    with s.only(west=True, every=('x', 3)): arm(.7)
    line = [(15.2, 15.3), (10.1, 12), (4, 9.6), (-2.7, 7.9)]             # how it falls: z, y
    dip = lambda x: .5 * (x == 8)                                       # and hangs between the arms, all of it alike: the cloth stays whole
    canvas = 'rag:#bdb49c'

    def cloth(x0, x1, row, torn=False):
        (za, ya), (zb, yb) = line[row], line[row + 1]

        def on(p):
            _stripes(p, x1, tone_)
            n = noise(p.H, p.W, 60, 'rain', x0, row, octaves=4)
            down = (row + p.y / p.h) / 3                                # mould under the rail, where it never dries; dirt where the rain stands before the edge
            p.lay(GRIME, step(n + step(down, .3, 0) * .5, .7, 1.2) * .5, .5)
            p.lay('#6b6a4e', step(n * .6 + step(np.abs(down - .74), .2, 0) * .5, .55, .95) * .38)
            p.lift(.03 if row == 1 else 0)
            if torn: _rip(p, row)
        s.quad([(x1, ya - dip(x1), za), (x1, yb - dip(x1), zb), (x0, yb - dip(x0), zb), (x0, ya - dip(x0), za)], canvas, on=on, both=True)

    def edge(x0, x1, torn=False):
        def on(p):
            _stripes(p, x1, tone_)
            k = np.abs((p.x % 8) - 4) / 4
            p.lift(-p.box(-9, 0, p.w + 9, 1, .5) * .06)
            p.lay(GRIME, step(p.y / p.h + noise(p.H, p.W, 40, 'hem', x0, octaves=3) * .6, .8, 1.5) * .5, .7)
            p.cut((p.y > p.h - .2 - 2.6 * k ** 2.2) * 1.0)
            if torn: p.cut(p.draw(lambda d, at: d.polygon([at(3.4, -1), at(5, 3), at(7.4, 4), at(8.6, 9), at(14, 9), at(12.6, 3), at(13.4, -1)], fill=255)))
        s.quad([(x1, 7.95 - dip(x1), -2.75), (x1, 4.3 - dip(x1), -2.5), (x0, 4.3 - dip(x0), -2.5), (x0, 7.95 - dip(x0), -2.75)], canvas, on=on, both=True)
    for row in range(3): cloth(8, 16, row)
    cloth(0, 8, 0)
    edge(8, 16)
    for n in range(4):
        with s.only(every=('x', 4, n)):
            for row in (1, 2): cloth(0, 8, row, n == 2)
            edge(0, 8, n == 2)
            if n == 2:                                                  # what came loose from the front rail hangs down through the hole
                def rag(p, x):
                    _stripes(p, x, tone_)
                    p.lay(GRIME, step(p.y / p.h, .2, 1) * .3, .6)
                    p.cut((p.y > p.h - 1 - 7 * noise(p.H, p.W, 12, 'rag', x, octaves=3)) * 1.0)
                for q in (((5.9, 10.75, 8), (5.6, 4.6, 9), (3.2, 4.0, 8.4), (3.5, 10.9, 8)), ((3.4, 10.85, 7.8), (3.1, 7.2, 7.2), (1.9, 6.6, 7.6), (1.9, 10.8, 7.8))):
                    s.facet(q, canvas, lambda p: rag(p, p.right))
    return s


def _stripes(p: Paint, x1: float, hue: Tone):
    """Stripes a quarter of a block wide, faded, the same over the whole row."""
    k = ((x1 - p.x / 2) % 8) / 8
    m = step(k, .0, .03) * step(k, .5, .47)
    fade = noise(p.H, p.W, 50, 'fade', x1, octaves=3)
    p.lay(hue, m * (.88 - fade * .24), .55 + (fade - .5) * .25)
    p.lift((np.abs(k - .5) < .03) * -.03)


def _rip(p: Paint, row: int):
    """The hole of a torn stripe: open to the front rail, its edges frayed."""
    q = lambda *pts: p.draw(lambda d, at: d.polygon([at(p.w * x, p.h * y) for x, y in pts], fill=255))
    hole = q((.24, .62), (.34, .40), (.52, .48), (.66, .34), (.80, .56), (.84, 1.1), (.18, 1.1)) if row == 1 else \
        q((.18, -.1), (.84, -.1), (.80, .24), (.88, .5), (.81, .74), (.86, 1.1), (.24, 1.1), (.30, .8), (.22, .55), (.26, .3))
    p.lift(-np.clip(np.maximum(_slide(hole, .9, 0), _slide(hole, -.9, 0)) - hole, 0, 1) * .09)
    p.cut(hole)


# --- Pipes, meters, boxes on the wall ------------------------------------------------------------------------------


def _vine(s: Front, at, seed: int):
    """A shoot of ivy that climbs something: a stem through the points, leaves by twos and threes along it, smaller towards its tip."""
    r = np.random.default_rng(seed_of('vine', seed))
    s.tube(at, .16, 'wood', sides=3, ends=False)

    def leaf(p):
        x, y = np.abs(p.x / p.w - .5) * 2, p.y / p.h
        p.lift((.5 - x) * .05 - .03)
        p.cut((x > np.where(y < .4, .45 + y * 1.5, 1.05 - (y - .4) * 1.55)) * 1.0)
    n = 13
    for i in range(n):
        f = i / (n - 1) * (len(at) - 1)
        j = min(int(f), len(at) - 2)
        c = np.array(at[j]) * (1 - f + j) + np.array(at[j + 1]) * (f - j)
        size, way = (1.5 - .7 * i / n) * r.uniform(.8, 1.15), 1 if i % 2 else -1
        dx, dz, drop = way * r.uniform(.5, 1.1), -r.uniform(.25, .8), r.uniform(.8, 1.3)
        a = c + (dx * .3 + size * .8, .4, dz)
        s.quad([tuple(a), tuple(a + (-.1 + dx * .4, -size * 1.5 * drop, -.5)), tuple(a + (-size * 1.6 + dx * .4, -size * 1.4 * drop, -.3 + way * .3)), tuple(a + (-size * 1.6, .1, way * .4))], 'leaf', on=leaf, both=True)


@makes('downpipe')
def downpipe(k):
    """A rainwater pipe of grey plastic held off the wall by straps, green where it has leaked at a joint."""
    s = Front('downpipe', along='y')
    m = 'plastic:#85827a'
    turn = lambda p: (p.x / p.around) % 1
    for low, y in ((True, 0), (False, 2.6)):                            # at the foot it turns out from the wall
        with s.only(down=low): s.cyl('y', (8, 13.6), 1.5, y, 16, m, sides=8, caps=(False, False), on=lambda p: p.lay(GRIME, step(np.abs(turn(p) - .3), .14, .04) * .26, .5))
    with s.only(every=('y', 2)):
        s.cyl('y', (8, 13.6), 1.9, 9.6, 12.6, m, sides=8, on=lambda p: seam(p, 0, .8, p.around, .8, .6, .1))
        with s.only(down=True): s.cyl('y', (8, 13.6), 1.66, .2, 9.6, m, sides=8, caps=(False, False), on=lambda p: (      # what the joint let through
            p.lay(MOSS, step(noise(p.H, p.W, 24, 'algae', octaves=3) * .6 + step(p.y, p.h * .9, 0) * .5, .62, .85) * .55, .25), p.lay(GRIME, step(p.y, p.h, 0) * .3, .4),
            p.cut((p.y / p.h > .55 + .4 * np.sin(p.left)) * 1.0)))
    with s.only(every=('y', 2, 1)):
        clip = lambda p: (bolt(p, 2, p.h / 2, .8), bolt(p, p.w - 2, p.h / 2, .8), weep(p, (2, p.w - 2), p.h / 2, (2, 5), colour=OLDRUST))
        s.box((5.4, 5, 15.3), (10.6, 6.1, 16), 'steel', skip=('south',), on={'north': clip})
        s.cyl('y', (8, 13.6), 1.72, 5.1, 6, 'steel', sides=8, on=lambda p: p.lay(OLDRUST, p.patches(.3, 5, 'strap', edge=.2) * .7, .6))
    with s.only(up=False):                                              # the rainwater head it starts from
        s.box((4.4, 12.2, 10.6), (11.6, 16, 16), m, skip=('south',), on={'side': lambda p: (seam(p, 0, 1.6, p.w, 1.6), weep(p, (4, 9), 1.6, (3, 6), colour=GRIME)), 'up': lambda p: panel(p, 1.6, 1.6, p.w - 1.6, p.h - 1, 'black', -.2)})
        s.box((5.6, 10.8, 11.5), (10.4, 12.2, 15.6), m)
    with s.only(down=False):
        s.tube([(8, 3, 13.4), (8, 1.9, 12.8), (8, 1.3, 10.2)], 1.62, m, sides=8)
        s.cyl('z', (8, 1.3), 1.95, 9.3, 11, m, sides=8, cap=lambda p: p.lay('#14181a', p.disc(p.w / 2, p.h / 2, p.w * .38)))
        _vine(s, [(5.4, 0, 14.6), (5.9, 3, 13), (8, 6, 11.7), (10, 8.6, 12.6), (9.4, 12, 11.9), (7.4, 15, 11.8), (6.8, 18, 12)], 3)
    with s.only(down=True, every=('y', 5, 4)):
        _vine(s, [(10.2, 1, 14.4), (9.8, 4, 12.4), (7.2, 7, 11.8), (6.2, 9.4, 12.6), (7.4, 12.4, 11.4)], 2)
    k.prop('downpipe', s, shape=[(6, 0, 12, 10, 16, 16)])


def _stain(s: Front, x0, x1, y1, y0, hue: str, lines):
    """What has run down the wall below a thing, thinner and paler as it goes: lines of (where, how wide in texels, how far)."""
    def on(p):
        edge = noise(p.H, p.W, 16, 'edge', hue, octaves=2)
        m = np.zeros_like(p.x)
        for at, wide, far in lines:
            f = p.y / p.h / far
            m = np.maximum(m, (np.abs(p.x - np.floor(at * p.w) - (wide % 2) / 2) < np.where(f < .5, wide / 2, .5)) * (f + (edge - .5) * .3 < 1) * 1.0)
        p.lay(hue, np.full_like(p.x, 1.0))
        p.lift(p.y / p.h * .05 + (edge - .5) * .05)
        p.cut(1 - m)
    s.quad([(x1, y1, 15.93), (x1, y0, 15.93), (x0, y0, 15.93), (x0, y1, 15.93)], 'dark', on=on, shade=False, name='stain')


@makes('wall_vent')
def wall_vent(k):
    """The stainless hood over a kitchen's exhaust: round above, open below, deepest at its mouth; grease has run from it for years."""
    s = Front('wall_vent')
    m, cx, cy, r, foot = 'zinc', 8, 8.6, 4.2, 3.4
    arc = [(cx + r * math.cos(math.pi * i / 8), cy + r * math.sin(math.pi * i / 8)) for i in range(9)]
    outline = [(cx + r, foot)] + arc + [(cx - r, foot)]                 # from below on the east round to the west
    deep = lambda y: 9.4 + (y - foot) * .24
    small = [(cx + (x - cx) * .86, foot + (y - foot) * .94) for x, y in outline]
    # its flange on the wall, with four screws
    s.cyl('z', (cx, cy - .4), 5.2, 15.3, 16, m, sides=16, caps=(True, True), cap=lambda p: [bolt(p, p.w / 2 + math.cos(a) * p.w * .45, p.h / 2 + math.sin(a) * p.h * .45, .8, 'dark') for a in (.5, 2.64, 3.9, 5.5)])
    s.box((cx - 3.4, foot + .8, 12.4), (cx + 3.4, cy + 2.4, 15.3), m, only=())             # its body, as the light sees it
    face = lambda p: (p.lift((.5 - p.y / p.h) * .07), dent(p, p.w * .62, p.h * .45, 4, .1), p.lay(GRIME, p.runs('grey', count=6, length=(8, 20), width=(1, 3)) * .3, .7),
                      p.lay(OLDRUST, step(noise(p.H, p.W, 24, 'foot', octaves=3) + step(p.y, p.h - 4, p.h) * .5, .85, 1.1) * .6, .5))
    s.facet([(x, y, deep(y)) for x, y in small][::-1], m, face, both=False)
    back = 15.4
    for i in range(len(outline) - 1):
        (ax, ay), (bx, by), (cx_, cy_), (dx, dy) = outline[i], outline[i + 1], small[i], small[i + 1]
        lit = lambda p, i=i: p.lift((.05 if 3 <= i <= 6 else -.03) + .03 * (p.y < 1))
        s.facet([(ax, ay, deep(ay) + .7), (bx, by, deep(by) + .7), (dx, dy, deep(dy)), (cx_, cy_, deep(cy_))][::-1], m, lit, both=False)
        s.facet([(ax, ay, back), (bx, by, back), (bx, by, deep(by) + .7), (ax, ay, deep(ay) + .7)][::-1], m, lit, both=i in (0, len(outline) - 2))
    s.facet([(cx - r, foot, deep(foot) + .7), (cx - r * .86, foot, deep(foot)), (cx + r * .86, foot, deep(foot)), (cx + r, foot, deep(foot) + .7)], 'iron', both=False)
    # up inside it: slats, black with fat
    s.facet([(cx + r, foot + .7, back), (cx - r, foot + .7, back), (cx - r, foot + .7, 9.9), (cx + r, foot + .7, 9.9)], 'dark', lambda p: p.lift(p.every(3, 1.1, 'y') * .16), both=False)

    _stain(s, 4.2, 11.8, 4.4, -5, '#4b463d', ((.08, 1, .42), (.24, 2, .55), (.38, 1, .34), (.5, 2, .96), (.64, 1, .5), (.74, 2, .7), (.9, 1, .4)))
    k.prop('wall_vent', s, shape=[(3, 3, 10, 13, 13, 16)])


@makes('gas_meter')
def gas_meter(k):
    s = Front('gas_meter')
    grey, pipe = 'coat:#9b9d92', 'coat:#a09a86'

    def face(p):
        seam(p, 0, 10.6, p.w, 10.6, .7, .12)
        panel(p, 3.4, 2.2, 14.6, 5.6, 'black', -.12)
        for i, d in enumerate('0482'): text(p, d, 4.2 + i * 2.6, 2.5, 3, 'white' if i < 3 else 'red', worn=0)
        label(p, 3.4, 6.6, 9.6, 9.8, 'cream', 'dark', 2)
        bolts(p, 1.4, r=.7)
        weep(p, (2, 17), 10.6, (3, 6), strength=.5)
    s.box((3.4, 3.8, 10.4), (12.8, 10.6, 15.4), grey, on={'north': face, 'west': lambda p: seam(p, 0, 10.6, p.w, 10.6)})
    s.box((4, 10.6, 11), (12.2, 11.8, 14.8), grey)
    s.box((5, 5, 15.4), (11, 9, 16), 'iron', skip=('south',))
    for x in (5.6, 10.6):
        s.cyl('y', (x, 13), 1.35, 11.8, 13, 'zinc', sides=6)
    s.cyl('y', (10.6, 13), .8, 13, 16, pipe, sides=6, caps=(False, False))
    s.tube([(5.6, 12.9, 13), (5.6, 14.3, 13), (4.9, 15, 13), (2.6, 15, 13), (1.9, 14.3, 13), (1.9, 0, 13)], .8, pipe, sides=6, hollow=False, ends=False)
    s.box((.9, 6.6, 12.1), (2.9, 8.6, 13.9), 'zinc')
    s.box((1.5, 7.3, 11), (2.3, 7.9, 12.1), 'iron')
    s.box((1.4, 6.2, 10.6), (2.4, 9, 11), 'paint:#a18f55')
    s.box((.6, 2.4, 13.4), (3.2, 3.4, 16), 'rust', skip=('south',))
    k.prop('gas_meter', s, shape=[(1, 3, 10, 13, 13, 16)])


@makes('electric_meter')
def electric_meter(k):
    """The old kind with a disc that turned: on a board, its cables clipped down beside it and into the cover below."""
    s = Front('electric_meter')
    body, dark = 'plastic:#8b8f86', 'plastic:#6e6d65'
    s.box((2.4, 1, 15.1), (13.6, 15.4, 16), 'oldply', on={'north': lambda p: (bolts(p, 1.8, r=.8, colour='dark'), p.lay(GRIME, p.runs('w', count=5, length=(8, 24), width=(1, 3)) * .4, .4), p.lay(MOSS, step(noise(p.H, p.W, 24, 'm', octaves=4) + step(p.y, p.h - 6, p.h) * .4, .85, 1) * .5, .3))})
    s.box((4.4, 6, 12.8), (12, 14.6, 15.1), body, skip=('south',), on={'north': lambda p: bolts(p, 1.2, r=.7)})
    s.cyl('z', (8.2, 10.5), 3.3, 11.2, 12.8, ('glass', 'plastic:cream'), sides=12, caps=(True, False), cap=_dial, detail=2)
    s.cyl('z', (8.2, 10.5), 3.65, 12, 12.8, body, sides=12, caps=(True, False))
    s.box((4.9, 2.4, 13), (11.5, 5.8, 15.1), dark, skip=('south',), on={'north': lambda p: (bolt(p, 1.6, 3.4, .8, '#9aa09d'), bolt(p, p.w - 1.6, 3.4, .8, '#9aa09d'), label(p, 4, 1.8, 9.4, 5, 'cream', 'dark', 2))})
    s.box((8, 5.8, 13.4), (8.4, 6, 13.6), 'dark')
    for path in ([(6.4, 2.5, 14.1), (6.2, .9, 14.2), (5.2, .1, 14.4), (3.9, .5, 14.5), (3.3, 2, 14.5), (3.3, 16, 14.5)], [(10, 2.5, 14.1), (10, 0, 14.3)]):
        s.tube(path, .5, 'plastic:#97968c', sides=5, ends=False)
    for y in (5, 9.5, 14): s.box((2.7, y, 13.9), (3.9, y + .6, 15.1), 'zinc', skip=('south',))
    k.prop('electric_meter', s, shape=[(3, 1, 11, 13, 15, 16)])


def _dial(p: Paint):
    """The face of a meter at twice the texels: the counter, the slit with the disc's edge in it, small print."""
    c = p.w / 2
    p.lay(tone('#c3c1b2'), np.full_like(p.x, 1.0), .55)
    p.lift(-step(np.hypot(p.x - c, p.y - c), c * .82, c) * .2)
    panel(p, c - 8, c - 7.4, c + 8, c - 1.6, '#23282a', -.06)
    for i, d in enumerate('04827'):
        if i == 4: p.lay('#7a3a31', p.box(c + 4.7, c - 6.8, c + 7.6, c - 2.2, .1))
        text(p, d, c - 7 + i * 3, c - 6.9, 4.8, '#d9d6c6', worn=0)
    p.lay('#4c514f', p.box(c - 6, c + 1.6, c + 6, c + 3.6, .1)); p.lay('#a9aca4', p.box(c - 6, c + 2.2, c + 6, c + 3, .1)); p.lay('#8b3f34', p.box(c + 1.4, c + 1.8, c + 3.4, c + 3.4, .1))
    for y, w in ((5.6, 5), (7.4, 3.4)): p.lay('#5d605a', p.box(c - w, c + y - .4, c + w, c + y + .4, .2) * .6)
    p.lay('#dfe5df', step(p.x - p.y, 3, 5) * step(p.x - p.y, 11, 9) * .22)


@makes('mailbox_bank')
def mailbox_bank(k):
    """A block of flats' letter boxes: three wide and four high, enamelled doors on a tin carcass, one hanging down, one left
    ajar, the last leaflets still in the slots."""
    s = Front('mailbox_bank')
    m, door, z = 'zinc', 'coat:#8a948a', 11.2
    cols, rows, w, h = (.8, 5.7, 10.6), (1.2, 4.7, 8.2, 11.7), 4.6, 3.2
    ajar, down = (0, 2), (2, 1)

    def face(i, j):
        def on(p):                                                      # twice the texels: slot, lock, name
            f = p.w / (w * 4)
            p.lift(p.box(0, 0, p.w, 1) * .06 - p.box(0, p.h - 1, p.w, p.h) * .07)
            p.lay('#16191a', p.box(3, 1.8, p.w - 3, 3.8, .1)); p.lift(p.box(2.6, 3.8, p.w - 2.6, 4.8, .1) * .11 - p.box(2.4, 1, p.w - 2.4, 1.8, .1) * .07)
            if (i + j * 2) % 5 == 3: p.lay('#6f776d', p.box(3, 6.6, 11, 10.4, .1) * .5)      # its name card fell out
            else:
                p.lay('#b9b49f', p.box(3, 6.6, 11, 10.4, .1) * .9); p.lay('#5b594f', p.box(4, 8, 6 + (i * 5 + j * 3) % 4, 9, .1) * .7)
            p.lay('#5d615e', p.disc(p.w - 2.4, 8.6, 1.5)); p.lay('#1d2122', p.disc(p.w - 2.4, 8.6, .6))
            if (i * 3 + j) % 4 == 1: weep(p, (4, p.w - 5), 4.2, (3, 8), colour=OLDRUST, strength=.5)
        return on

    def holes(p):
        for i, j in (ajar, down):
            a, b = (15.6 - cols[i] - w) * 2, (15.3 - rows[j] - h) * 2
            p.cut(p.box(a + .8, b + .8, a + w * 2 - .8, b + h * 2 - .8, 0) > .5)
    s.box((.4, .8, z), (15.6, 15.3, 16), m, skip=('north',), hollow=True)
    s.quad([(15.6, 15.3, z), (15.6, .8, z), (.4, .8, z), (.4, 15.3, z)], m, on=holes)
    s.box((0, 15.3, z - 1.2), (16, 15.9, 16), m)
    for i, j in (ajar, down):                                           # what one looks into there
        x0, x1, y0, y1, b = cols[i] + .4, cols[i] + w - .4, rows[j] + .4, rows[j] + h - .4, 15
        dim = lambda hue: lambda p: p.lay(hue, np.full_like(p.x, .94))
        s.quad([(x1, y1, b), (x1, y0, b), (x0, y0, b), (x0, y1, b)], m, on=dim('#34332f'), shade=False)
        s.quad([(x1, y0, b), (x1, y0, z), (x0, y0, z), (x0, y0, b)], m, on=dim('#65645b'), shade=False)
        s.quad([(x1, y1, z), (x1, y0, z), (x1, y0, b), (x1, y1, b)], m, on=dim('#4a4943'), shade=False)
        s.quad([(x0, y1, b), (x0, y0, b), (x0, y0, z), (x0, y1, z)], m, on=dim('#504f49'), shade=False)
        s.quad([(x1, y1, b), (x0, y1, b), (x0, y1, z), (x1, y1, z)], m, on=dim('#3a3934'), shade=False)
    for i, x in enumerate(cols):
        for j, y in enumerate(rows):
            on = {'north': face(i, j)}
            if (i, j) == ajar:
                with s.turned(('y', 58, (x, 0, z))): s.box((x, y, z - .5), (x + w, y + h, z), door, on=on, detail=2)
            elif (i, j) == down:
                with s.turned(('x', -104, (0, y, z)), ('z', 3, (x, y, z))): s.box((x, y, z - .5), (x + w, y + h, z), door, on=on, detail=2)
            else: s.box((x, y, z - .5), (x + w, y + h, z), door, on=on, detail=2, skip=('south',))
    # leaflets, limp with damp, and post in the one that is open
    for i, j, a, b, long, drop, mat in ((0, 0, .7, 3.4, 2.4, 1.6, 'paper'), (1, 3, 1, 4, 2, .9, 'card'), (1, 1, .5, 3, 2.8, 2.6, 'paper'), (2, 3, 1.2, 3.8, 2.2, 1.7, 'paper')):
        x, y = cols[i], rows[j] + h - .7
        lines = lambda p: [p.lay('#6d6a5e', p.box(1, v, p.w - 1.4, v + .7, .1) * .45) for v in np.arange(1.2, p.h - 1, 1.8)]
        s.quad([(x + b, y, z - .52), (x + b + .1, y - drop * .4, z - .5 - long * .6), (x + a + .1, y - drop * .3, z - .5 - long * .6), (x + a, y, z - .52)], mat, both=True)
        s.facet([(x + b + .1, y - drop * .4, z - .5 - long * .6), (x + b, y - drop, z - .5 - long), (x + a + .2, y - drop * .9, z - .5 - long)], mat, both=True)
        s.facet([(x + b + .1, y - drop * .4, z - .5 - long * .6), (x + a + .2, y - drop * .9, z - .5 - long), (x + a + .1, y - drop * .3, z - .5 - long * .6)], mat, both=True)
    x, y = cols[ajar[0]], rows[ajar[1]]
    s.box((x + .8, y + .45, z + .1), (x + 3.6, y + 1, z + 3), 'paper', loose=True)
    k.prop('mailbox_bank', s, shape=[(0, 1, 10, 16, 16, 16)])


@makes('window_box_ac')
def window_box_ac(k):
    """An old air conditioner through the wall: its back hangs out over the street on two irons, under a sheet of tin, and has
    dripped rust for years."""
    s = Front('window_box_ac')
    m = 'coat:#8f8c7e'
    x0, x1, y0, y1, z = 2.2, 13.8, 3.6, 12.2, 5

    def coil(p):                                                        # the fins of the condenser, brushed flat in places, furred with dust
        p.lay('#3b403f', np.full_like(p.x, 1.0))
        p.lift(p.every(2, 1, 'x') * .13 - p.every(6, 1, 'y', 2) * .06)
        fur = step(noise(p.H, p.W, 26, 'fur', octaves=4) + p.y / p.h * .35, .62, .9)
        p.lay('#77746a', fur * .55, .5)
        dent(p, 8, 7, 4); dent(p, 17, 10, 3)
    side = lambda p: (vent(p, 5, 3, p.w - 5, p.h - 6, 2.6), bolts(p, 1.6, r=.6), weep(p, (6, 14), p.h - 6, (4, 8), colour=OLDRUST, strength=.6))
    s.box((x0 + .3, y0 + .3, z + 1.4), (x1 - .3, y1 - .3, 16), 'dark', only=('north',), on={'north': coil})
    s.box((x0, y0, z + 1.4), (x1, y1, 16), m, skip=('north',), on={'south': lambda p: (vent(p, 2, 2, p.w - 8, p.h - 4, 2.4), panel(p, p.w - 6.6, 2, p.w - 1.6, p.h - 4, 'dark', -.06), bolt(p, p.w - 4, 5, 1.2, 'silver'), bolt(p, p.w - 4, 9, 1.2, 'silver')), 'side': side, 'up': lambda p: p.lay(OLDRUST, p.patches(.3, 10, 'pool', edge=.12) * .8, .5)}, hollow=True)
    s.box((x0, y1 - 1, z), (x1, y1, z + 1.4), m, skip=('south',))       # the rim round it, and the bars of its guard
    s.box((x0, y0, z), (x1, y0 + 1.2, z + 1.4), m, skip=('south',), on={'north': lambda p: (weep(p, (5, 12, 19), 0, (1, 3), colour=OLDRUST), panel(p, p.w - 8, .6, p.w - 2, 2, 'silver', .04))})
    for a in (x0, x1 - .9): s.box((a, y0 + 1.2, z), (a + .9, y1 - 1, z + 1.4), m, skip=('south', 'up', 'down'))
    for i in range(6):
        y = y0 + 1.9 + i * .92
        s.box((x0 + .9, y, z + .3), (x1 - .9, y + .36, z + .6), m, only=('north', 'up', 'down'), hollow=True)
    s.box((x0 + .3, y0 - .7, z + .5), (x1 - .3, y0, 15.6), 'iron', on={'side': lambda p: p.lay(OLDRUST, p.patches(.4, 7, 'pan', edge=.2) * .7, .6)})
    with s.turned(('x', -5, (8, y1 + 1.05, 16))):                 # a sheet of tin to keep the rain off, held down by a brick
        s.box((1.2, y1 + 1.05, 3.4), (14.8, y1 + 1.35, 16), 'corrugated:grey', on={'up': lambda p: p.lay(OLDRUST, p.patches(.12, 9, 'tin', edge=.15) * .7, .5)})
        s.box((8.6, y1 + 1.35, 8.2), (12.2, y1 + 2.9, 9.9), 'concrete', loose=True)
    for x in (3.6, 11.7):
        s.box((x, y0 - 1.5, 5.6), (x + .7, y0 - .7, 16), 'iron', skip=('south',))
        s.tube([(x + .35, y0 - 1.2, 7), (x + .35, -2.6, 15.5)], .36, 'iron')
        s.box((x - .2, -3.6, 15.4), (x + .9, y0 - 1.5, 16), 'iron', skip=('south',), on={'north': lambda p: bolts(p, 1, r=.6)})
    s.tube([(12.6, y0 - .6, 8), (12.8, 1.4, 7.7), (12.4, -1, 8.4), (12.7, -3.4, 8.2)], .4, 'plastic:grey', sides=4)
    _stain(s, 2.6, 13.4, 2.8, -7, '#56473b', ((.06, 1, .4), (.13, 2, .8), (.21, 1, .5), (.42, 1, .34), (.55, 1, .56), (.78, 2, .66), (.86, 1, 1), (.93, 1, .46)))
    k.prop('window_box_ac', s, shape=[(2, 2, 4, 14, 14, 16)])


# --- Doors ---------------------------------------------------------------------------------------------------------

TURN = {'south': 0, 'west': 90, 'north': 180, 'east': 270}                # a door that faces south has its street side to the north


def _door(k, id: str, frame, leaf, slides: bool = False):
    """A door of two blocks in the vanilla door's states. {@code frame(s)} draws what stands still, {@code leaf(s, X)} the leaf
    shut, its hinge to the east ({@code X(a, b)} gives its two x the right way round when it hangs on the west), a model to
    each half, hinge and position."""
    turns, look = {}, []
    for hinge in ('left', 'right'):
        X = (lambda a, b: (a, b)) if hinge == 'left' else (lambda a, b: (16 - b, 16 - a))
        for open_ in (False, True):
            s = Front(id, even=True, ground=True)
            frame(s)
            way = -1 if hinge == 'left' else 1
            px = 15.2 if hinge == 'left' else .8
            if not open_: how = s.turned()
            elif slides: how = s.turned(move=(-way * 12.4, 0, 0))
            else: how = s.turned(('y', -way * 90, (px, 0, .5)), move=(way * 2.1, 0, .3))
            with how:
                leaf(s, X)
            name = f'{id}_{hinge}' + ('_open' if open_ else '')
            k._bake(s)
            k._png(f'textures/block/{name}.png', s)
            cells = s.models(f'{k.ns}:block/{name}', (1, 2, 1))
            for y, half in enumerate(('lower', 'upper')):
                model = f'{id}_{"bottom" if y == 0 else "top"}_{hinge}' + ('_open' if open_ else '')
                k.json(f'models/block/{model}.json', cells[0, y, 0])
                for f, turn in TURN.items():
                    turns[f'facing={f},half={half},hinge={hinge},open={str(open_).lower()}'] = {'model': f'{k.ns}:block/{model}', **({'y': turn} if turn else {})}
            st = lambda half: f'{id}[facing=south,half={half},hinge={hinge},open={str(open_).lower()},powered=false]'
            k.show(name, (st('lower'), 0, 0, 0), (st('upper'), 0, 1, 0))
            if hinge == 'left' and not open_: k.item(id, s, None, name)
    k.raw_state(id, {'variants': dict(sorted(turns.items()))})


def _jambs(s: Solid, mat: str, z0=.1, z1=2.9, head=31.2, sill='zinc'):
    """The frame of a door: a post where no second leaf follows, the head, the threshold."""
    with s.only(west=False): s.box((0, 0, z0), (.8, 31.9, z1), mat, skip=('down',))
    with s.only(east=False): s.box((15.2, 0, z0), (16, 31.9, z1), mat, skip=('down',))
    s.box((0, head, z0 + .1), (16, 32, z1 - .1), mat, skip=('west', 'east'))
    if sill: s.box((0, 0, z0 - .1), (16, .3, z1 + .1), sill, skip=('west', 'east', 'down'))


@makes('apartment_door')
def apartment_door(k):
    """The steel door of a block of flats: number, spy hole, letter slot with the last papers in it, a closer inside."""
    m = 'coat:#6c7b76'

    def leaf(s, X):
        def front(p, n=0):
            for y in (6, 50): panel(p, 4, y, p.w - 4, y + (9 if y == 50 else 26), up=-.05)
            bolt(p, p.w / 2, 19, 1.2, 'dark')
            weep(p, (p.w / 2 - 7, p.w / 2 + 8), 42, (6, 14), colour=OLDRUST, strength=.5)
            p.lay(OLDRUST, step(noise(p.H, p.W, 30, 'foot', n, octaves=4) + step(p.y, p.h - 9, p.h) * .5, .98, 1.2) * .85, .4)
            dent(p, *((9, 45, 4), (19, 37, 5), (12, 56, 5))[n])
        back = lambda p: (panel(p, 4, 6, p.w - 4, 32, up=-.04), panel(p, 8, 37, p.w - 8, 47, 'silver', .06), bolt(p, p.w / 2, 23, 1.2, 'dark'), p.lay(GRIME, step(p.y, p.h - 10, p.h) * .3, .5))
        x0, x1 = X(.8, 15.2)
        s.box((x0, .3, .5), (x1, 31.2, 2.4), m, on={'south': back}, skip=('north',))
        for n in range(3):                                              # no two in a corridor have rusted alike
            with s.only(every=('x', 3, n)): s.box((x0, .3, .5), (x1, 31.2, 2.4), m, only=('north',), on={'north': lambda p, n=n: front(p, n)}, loose=True, hollow=True)
        for i, number in enumerate(('201', '202', '203', '205', '206', '207', '208')):      # nobody lives at 204
            with s.only(every=('x', 7, -2 * i % 7)):                    # in order where there is a wall's breadth between the doors
                a, b = X(5.9, 10.1); s.box((a, 24.6, .2), (b, 27, .5), 'plastic:#c1bca8', detail=2, skip=('south',), on={'north': lambda p, number=number: text(p, number, p.w / 2, 1.4, 7, '#2b3030', anchor='middle', worn=.06)})
        a, b = X(4, 12)
        s.box((a, 9.6, .1), (b, 11.4, .5), 'zinc', on={'north': lambda p: (panel(p, 1.2, .8, p.w - 1.2, 2.6, 'black', -.1))})
        c, d = X(6.2, 10.6)                                             # the last paper, never taken in
        for n in (0, 1):
          with s.only(every=('x', 3, n)), s.turned(('x', 12, (8, 10.5, .2))):
            s.box((c, 10, -1.9), (d, 11, .3), 'paper', on={'north': lambda p: p.lift(-p.every(1.6, .6, 'y') * .08)})
        for z0, z1, zz in ((.1, .5, -1), (2.4, 2.8, 2.8)):
            a, b = X(1.4, 3.2); s.box((a, 13, z0), (b, 18, z1), 'zinc')
            a, b = X(1.9, 2.7); s.box((a, 14.8, zz), (b, 15.6, zz + 1.1), 'zinc')
            a, b = X(1.8, 5.6); s.box((a, 14.7, zz - .1 if zz < 0 else zz + 1), (b, 15.7, zz + .4 if zz < 0 else zz + 1.5), 'chrome')
        a, b = X(2.6, 5.2)
        for n in (0, 2, 3):                                             # and somebody has been round with leaflets
            with s.only(every=('x', 5, n)): s.quad([(b, 14, -.72), (b - .3, 9.4, -.4), (a + .1, 9.6, -.4), (a, 14.2, -.72)], 'card', on=lambda p: label(p, .3, 1.8, p.w - .3, p.h - .3, 'white', 'dark', 3, 'yellow'), both=True)
        a, b = X(8, 13.4); s.box((a, 28, 2.4), (b, 30, 4), 'zinc')
        a, b = X(3, 13); s.box((a, 30.2, 2.8), (b, 30.7, 3.4), 'iron')
        for y in (4, 25): a, b = X(15, 15.5); s.box((a, y, -.1), (b, y + 2.6, .6), 'iron')
    _door(k, 'apartment_door', lambda s: _jambs(s, 'coat:#716f65'), leaf)


@makes('shop_door_glass')
def shop_door_glass(k):
    """A shop's glass door in aluminium: a long pull on each side, taped where it cracked, the board still says closed."""
    m = 'alumi'

    def leaf(s, X):
        z0, z1 = .6, 2.2
        for a, b in ((.8, 2.6), (13.4, 15.2)):
            x0, x1 = X(a, b); s.box((x0, .3, z0), (x1, 31.2, z1), m)
        x0, x1 = X(2.6, 13.4)
        s.box((x0, 28.8, z0 + .1), (x1, 31.2, z1 - .1), m, skip=('west', 'east'))
        s.box((x0, .3, z0 + .1), (x1, 4.8, z1 - .1), m, skip=('west', 'east'), on={'north': lambda p: (scratch(p, 4, 5, 13, 3), scratch(p, 9, 6, 17, 5.4), dent(p, 15, 5, 3))})

        def glass(p):
            q = _sheet('clear', 31)
            low = q.crop(3, 6, p.w, p.h)
            p.lab = low.lab
            c = (9.5, p.h - 11)
            for i, (dx, dy) in enumerate(((-9, -7), (-3, -13), (5, -11), (11, -3), (8, 8), (1, 12), (-7, 7))):
                p.lay('#c4d0ca', p.draw(lambda d, at: d.line([at(*c), at(c[0] + dx * .5 + 1, c[1] + dy * .55), at(c[0] + dx, c[1] + dy)], fill=255, width=2)) * .5)
            p.lay('#8a7850', p.draw(lambda d, at: [d.line([at(c[0] - 7, c[1] - 8), at(c[0] + 8, c[1] + 7)], fill=255, width=5), d.line([at(c[0] + 7, c[1] - 7), at(c[0] - 7, c[1] + 8)], fill=255, width=4)]) * .8)
            p.lay(DUST, step(p.y, p.h - 12, p.h) * .4, .5)
        s.quad([(x1, 28.8, 1.4), (x1, 4.8, 1.4), (x0, 4.8, 1.4), (x0, 28.8, 1.4)], 'pane', on=glass, both=True)
        for z, sign in ((-.9, 1), (3.7, -1)):
            a, b = X(3.3, 4.1)
            s.box((a, 10, z - .4), (b, 21, z + .4), 'chrome')
            for y in (11, 19.4): s.box((a + .1, y, min(z, 1.4)), (b - .1, y + .7, max(z, 1.4)), 'zinc', skip=('north', 'south'))
        a, b = X(6, 12)                                                 # 'closed', on its cord
        with s.turned(('z', -5, ((a + b) / 2, 27, .5))):
            s.box((a, 13, .3), (b, 24.6, .7), 'timber_up:#a08d6c', detail=2, on={'north': lambda p: [text(p, ch, p.w / 2, 2.4 + i * 21, 20, 'black', anchor='middle', worn=.06) for i, ch in enumerate('閉店')]})
            s.tube([(a + 1, 24.4, .2), ((a + b) / 2, 27.4, .9), (b - 1, 24.4, .2)], .14, 'iron', sides=3)
    _door(k, 'shop_door_glass', lambda s: _jambs(s, 'alumi'), leaf)


@makes('sliding_door_wood')
def sliding_door_wood(k):
    """The lattice door of an old house or a pub: thin upright bars before frosted glass, boards below; it slides into the wall
    on its hinge's side."""
    wood = 'timber_up:#75614a'

    def leaf(s, X):
        for a, b in ((.8, 2.3), (13.7, 15.2)):
            x0, x1 = X(a, b); s.box((x0, .6, .6), (x1, 30.6, 2.3), wood)
        x0, x1 = X(2.3, 13.7)
        for y, t in ((.6, 1.8), (8.6, 1.4), (29, 1.6)): s.box((x0, y, .7), (x1, y + t, 2.2), 'timber:#75614a', skip=('west', 'east'))
        s.box((x0, 2.4, 1), (x1, 8.6, 1.9), 'timber_up:#6b5842', skip=('west', 'east', 'up', 'down'), on={'north': lambda p: p.lay(MOSS, step(noise(p.H, p.W, 30, 'moss', octaves=4) + p.y / p.h * .4, .9, 1.1) * .5, .4)})

        def glass(p):
            p.lab = np.concatenate([_sheet('frost', 8).lab] * 2)[:p.H, :p.W] if p.H > 128 else _sheet('frost', 8).crop(0, 0, p.w, p.h).lab
            p.lay('#8d8a6d', np.full_like(p.x, .2))
            gone = p.draw(lambda d, at: d.polygon([at(6, p.h - 13), at(9.5, p.h - 15), at(11, p.h - 9), at(14.4, p.h - 5), at(9, p.h - 1), at(5.6, p.h - 4)], fill=255))
            p.lay('#c0cac4', np.clip(p.shift(gone, 0, .9) - gone, 0, 1) * .5)
            p.cut(gone)
        s.quad([(x1, 29, 1.7), (x1, 10, 1.7), (x0, 10, 1.7), (x0, 29, 1.7)], 'pane', on=glass, both=True)
        for i in range(6):
            a, b = X(3.7 + i * 1.65, 4.2 + i * 1.65)
            if i == 3: s.box((a, 19.6, .8), (b, 29, 1.3), 'timber_up:#6b5842', skip=('up',))      # snapped off
            else: s.box((a, 10, .8), (b, 29, 1.3), 'timber_up:#6b5842', skip=('up', 'down'))
        for y in (16, 23): s.box((x0, y, .9), (x1, y + .5, 1.4), 'timber:#6b5842', skip=('west', 'east'))
        a, b = X(1.1, 1.9)
        for z in (.5, 2.3): s.box((a, 13, z - (.1 if z < 1 else 0)), (b, 17, z + (.0 if z < 1 else .1) + .02), 'iron')

    def frame_(s):
        with s.only(west=False): s.box((0, 0, 0), (.8, 31.9, 3), wood, skip=('down',))
        with s.only(east=False): s.box((15.2, 0, 0), (16, 31.9, 3), wood, skip=('down',))
        s.box((0, 30.4, .1), (16, 32, 2.9), 'timber:#6b5842', skip=('west', 'east'))
        s.box((0, 0, .1), (16, .6, 2.9), 'timber:#75614a', skip=('west', 'east', 'down'), on={'up': lambda p: (seam(p, 0, 2, p.w, 2), seam(p, 0, 3.8, p.w, 3.8))})
    _door(k, 'sliding_door_wood', frame_, leaf, slides=True)


@makes('ship_door')
def ship_door(k):
    """A watertight door: a plate with its corners off in a raised coaming, six dogs to screw it down, a thick little window."""
    m, hull = 'coat:#8f9791', 'coat:#7a837f'

    def frame_(s):
        for x0, x1 in ((0, 1.6), (14.4, 16)): s.box((x0, 0, .1), (x1, 32, 2.9), hull, skip=('down',))
        s.box((1.6, 30.2, .2), (14.4, 32, 2.8), hull, skip=('west', 'east'), on={'north': lambda p: weep(p, (5, 19), 2, (1, 3))})
        s.box((1.6, 0, .2), (14.4, 1.8, 2.8), hull, skip=('west', 'east', 'down'), on={'side': lambda p: p.lay(RUST, step(noise(p.H, p.W, 20, 'sill', octaves=3), .5, .8) * .7, .45)})

    def leaf(s, X):
        def front(p):
            p.lift(-p.box(0, 0, p.w, p.h) * 0)
            frame(p, 2.4, 2.4, p.w - 2.4, p.h - 2.4, .8, .12)
            for x, y in ((.5, 9), (.5, 30), (.5, 49), (p.w - 1, 9), (p.w - 1, 30), (p.w - 1, 49)): weep(p, (x + 1.5 if x < 5 else x - 1.5,), y, (6, 14), (1, 2.4), colour=OLDRUST, strength=.65)
            weep(p, (p.w / 2 - 4, p.w / 2 + 3), 23, (6, 13), colour=OLDRUST, strength=.5)
            p.lay(OLDRUST, step(noise(p.H, p.W, 34, 'low', octaves=4) + step(p.y, p.h - 10, p.h) * .45, .95, 1.15) * .8, .4)
        x0, x1 = X(1.6, 14.4)
        s.box((x0, 1.8, -.3), (x1, 30.2, 1.6), m, on={'north': front, 'south': front})
        for y in (8, 16.5): s.box((x0 + 1.5, y, -.8), (x1 - 1.5, y + 1, -.3), m)
        s.cyl('z', (8, 23), 3, -1, 2.2, 'zinc', sides=12, cap=lambda p: (p.lay(GLASS, p.disc(p.w / 2, p.h / 2, p.w * .33), .35), p.lay('#a9b8b5', p.disc(p.w / 2, p.h / 2, p.w * .33) * step(p.x - p.y, 0, 2) * step(p.x - p.y, 5, 3) * .4), [bolt(p, p.w / 2 + math.cos(a) * p.w * .42, p.h / 2 + math.sin(a) * p.h * .42, .7) for a in np.arange(6) * np.pi / 3]))
        for i, y in enumerate((6.4, 13.6, 25.6)):
            for a, b, lean in ((1, 5.4, 14 - i * 11), (10.6, 15, -8 + i * 9)):
                c, d = X(a, b)
                pivot = c + .9 if a < 5 else d - .9
                s.cyl('z', (pivot, y), .8, -1.5, 0, 'steel', sides=6)
                with s.turned(('z', lean, (pivot, y, 0))): s.box((c, y - .4, -2), (d, y + .4, -1.5), 'steel')
        for y in (5, 24): a, b = X(14, 15.6); s.box((a, y, -.7), (b, y + 3, .1), 'steel', on={'north': lambda p: bolts(p, 1, r=.6)})
    _door(k, 'ship_door', frame_, leaf)


# --- On roofs, balconies and yards ---------------------------------------------------------------------------------


def _wires(p: Paint, cx: float, cy: float, r: float, rings: int = 3, spokes: int = 6, hub: float = 2.2, wide: float = .8):
    """A fan's guard: rings of wire on spokes round a badge, the rest cut away."""
    d, a = np.hypot(p.x - cx, p.y - cy), np.arctan2(p.y - cy, p.x - cx)
    m = np.zeros_like(d)
    for i in range(1, rings + 1): m = np.maximum(m, (np.abs(d - r * i / rings) < wide / 2) * 1.0)
    turn = (a / (2 * np.pi) * spokes) % 1
    m = np.maximum(m, (np.minimum(turn, 1 - turn) * 2 * np.pi / spokes * d < wide / 2) * (d < r) * 1.0)
    m = np.maximum(m, (d < hub) * 1.0)
    p.cut(1 - m)


def _fan(p: Paint, cx: float, cy: float, r: float, blades: int = 3, turn: float = .4):
    """What is behind the guard: a dark drum with the blades standing in it."""
    d, a = np.hypot(p.x - cx, p.y - cy), np.arctan2(p.y - cy, p.x - cx)
    p.lay('#14191b', step(d, r + .4, r))
    k = ((a - turn - d / r * .7) / (2 * np.pi) * blades) % 1
    blade = step(k, .08, .14) * step(k, .66, .58) * step(d, r * .9, r * .86)
    p.lay(tone('#4b5352'), blade * .8, np.clip(.1 + k * .8, 0, 1))
    p.lay(tone('#3d4443'), p.disc(cx, cy, r * .24), .5)
    p.lift(-step(d, r * .55, r) * step(d, r + .4, r) * .05)


@makes('ac_outdoor_unit')
def ac_outdoor_unit(k):
    """The outdoor half of an air conditioner on two plastic feet: a drum with a fan in it, lagged pipes that go to the wall."""
    s = Front('ac_outdoor_unit', ground=True)
    m = 'enamel:#b3b0a2'
    for x in (2, 11.6): s.box((x, 0, 3.6), (x + 2.4, 1.5, 12.4), 'plastic:dark')
    inner = lambda p: _fan(p, 17.6, 11.2, 9.6)
    s.box((1, 1.5, 6), (15, 12.8, 11.5), m, on={'north': inner, 'south': lambda p: (p.lift(-p.box(1.5, 1.5, p.w - 1.5, p.h - 1.5) * .1), grille(p, 2, 2, p.w - 2, p.h - 2, 2, .7, .22)),
                                               'up': lambda p: (p.lay(RUST, p.patches(.2, 12, 'pool', edge=.1) * .8, .45), p.lay(MOSS, p.patches(.12, 9, 'top', edge=.12) * .5, .4))}, skip=('down',))

    def shell(p):
        seam(p, 7.6, 0, 7.6, p.h, .7, .13)
        for i in range(5): p.lift(-p.box(1.6, 3 + i * 1.8, 6.2, 3.8 + i * 1.8, .2) * .16)
        label(p, 1.8, 15, 6, 19, 'white', 'dark', 3)
        weep(p, (4, 12, 24), p.h - 5, (2, 5), strength=.6)
    # the front skin, with the round opening
    s.quad([(15, 12.8, 4.4), (15, 1.5, 4.4), (1, 1.5, 4.4), (1, 12.8, 4.4)], m, on=lambda p: (shell(p), _round(p, 17.6, 11.2, 9.3)))
    s.box((1, 12.3, 4.4), (15, 12.8, 6), m, only=('up', 'down'))
    s.box((1, 1.5, 4.4), (15, 2, 6), m, only=('up',))
    for x, face in ((1, 'west'), (14.5, 'east')): s.box((x, 1.5, 4.4), (x + .5, 12.8, 6), m, only=('west', 'east'), hollow=True)
    s.quad([(11, 12.2, 4), (11, 2.2, 4), (1.4, 2.2, 4), (1.4, 12.2, 4)], 'zinc', on=lambda p: _wires(p, p.w / 2, p.h / 2, 19, 6, 8, 4, 1.1), detail=2)
    # the service cover and the pipes
    s.box((15, 3, 7), (15.9, 8, 10.6), 'plastic:grey', on=lambda p: seam(p, 0, 2, p.w, 2, .6, .1))
    s.tube([(15.4, 4.2, 8), (17, 4.4, 8.4), (17.2, 6, 11), (16.4, 8.6, 14.4), (15.6, 9.4, 16.2)], .7, 'cloth:#aca791', sides=5, ends=False)
    s.tube([(15.4, 5.8, 9.4), (16.4, 6.2, 9.8), (16.2, 8, 12), (15.2, 9.6, 14.4), (14.6, 10.4, 16.2)], .45, 'plastic:cream', sides=4, ends=False)
    k.prop('ac_outdoor_unit', s, shape=[(1, 0, 4, 15, 13, 12)])


def _round(p: Paint, cx: float, cy: float, r: float):
    p.emboss(p.disc(cx, cy, r + 1, .3), .08, .1)
    p.cut(p.disc(cx, cy, r, .1))


@makes('tv_antenna')
def tv_antenna(k):
    """Two of them on one mast, for the two bands, on a roof stand with guys; the wind has had some of the rods."""
    s = Front('tv_antenna', ground=True, along='')
    z = 'zinc'
    with s.turned(('z', 3, (8, 0, 8)), ('x', -2, (8, 0, 8))):
        s.cyl('y', (8, 8), .5, 1.5, 31, z, sides=6, caps=(False, True))
        s.box((-3.5, 26.2, 7.3), (18.5, 26.9, 8.1), z)
        for i, x in enumerate((-2.8, -.2, 2.4, 5, 10.6, 13, 15.4)):
            n = 3.6 + i * .42
            if i == 2: s.tube([(x, 27.1, 8 - n), (x, 27.1, 8.4), (x + .4, 26.2, 10.4), (x + .6, 24, 11)], .22, z, sides=3)
            elif i == 4: s.box((x, 26.9, 8 - n), (x + .4, 27.3, 8.6), z)
            else: s.box((x, 26.9, 8 - n), (x + .4, 27.3, 8 + n), z)
        for y in (24, 25.4, 28.4, 29.8): s.box((17.9, y, 3.6), (18.3, y + .4, 12.4), z)
        s.box((17.8, 23.8, 7.7), (18.4, 30.4, 8.2), z)
        s.box((6, 25.6, 7.2), (8.8, 27.4, 7.7), 'iron')
        # the long-wave one below, turned to another hill
        with s.turned(('y', 64, (8, 0, 8))):
            s.box((-1, 19.6, 7.7), (15, 20.2, 8.3), z)
            for x, n in ((-.6, 6), (4, 7), (13, 8)): s.box((x, 20.2, 8 - n), (x + .4, 20.6, 8 + n), z)
        s.tube([(8.7, 26, 7.6), (8.9, 20, 7.4), (8.6, 12, 7.3), (9, 5, 7.6), (11, 1, 6), (15, .4, 4)], .22, 'rubber', sides=3)
        s.box((7.2, 15.6, 7.2), (8.8, 16.4, 8.8), 'rust')
    for x, y in ((1, 1), (15, 1), (8, 15.6)):
        s.tube([(8, 1.9, 8), (x, .5, y)], .4, 'rust', sides=4)
        s.box((x - 1.2, 0, y - 1.2), (x + 1.2, .8, y + 1.2), 'concrete')
        s.tube([(8 - (x - 8) * .02, 16, 8), (x, .7, y)], .09, 'iron', sides=3)
    k.prop('tv_antenna', s, shape=[(6, 0, 6, 10, 16, 10)])


@makes('satellite_dish')
def satellite_dish(k):
    """A dish on a post in a block of concrete, tipped to the south sky it no longer hears."""
    s = Front('satellite_dish', ground=True)
    s.box((3.4, 0, 6), (12.6, 2.4, 14), 'concrete', on={'up': lambda p: p.lay(MOSS, p.patches(.25, 9, 'top', edge=.1) * .7, .4)})
    s.cyl('y', (8, 10), .9, 2.4, 12, 'zinc', sides=8, on=lambda p: weep(p, (3, 8, 13), 0, (4, 10)))
    s.box((6.4, 9.6, 7.4), (9.6, 12.6, 11.2), 'rust', on=lambda p: bolts(p, 1.4, r=.7))
    with s.turned(('x', 32, (8, 11, 8)), ('y', -14, (8, 0, 9))):
        n, c = 12, (8, 11)
        ring = lambda r, i: (c[0] + r * math.cos(2 * math.pi * (i + .5) / n), c[1] + r * math.sin(2 * math.pi * (i + .5) / n))
        for i in range(n):
            (ax, ay), (bx, by) = ring(7.4, i), ring(7.4, i + 1)
            (cx, cy), (dx, dy) = ring(4, i), ring(4, i + 1)
            s.quad([(ax, ay, 4.4), (cx, cy, 6.3), (dx, dy, 6.3), (bx, by, 4.4)], 'plastic:#b4b3a6', both=True)
        s.cyl('z', c, 4, 6.3, 6.9, 'plastic:#b4b3a6', sides=n, cap=lambda p: (p.lay(GRIME, step(p.y, p.h * .5, p.h) * noise(p.H, p.W, 12, 'dish', octaves=3) * .5, .6), dent(p, 11, 10, 3)))
        s.tube([(8, 3.6, 5), (8, 2.8, 1.6), (8, 6.2, -2.4)], .4, 'zinc')
        s.cyl('z', (8, 7.4), 1, -3.4, -.8, 'plastic:grey', sides=8)
        s.box((7.4, 5.6, -2.8), (8.6, 7, -1.6), 'plastic:dark')
    s.tube([(8, 9, 11), (8.6, 5, 11.4), (9.4, 2.6, 13), (10, .4, 15.4)], .22, 'rubber', sides=3)
    k.prop('satellite_dish', s, shape=[(3, 0, 5, 13, 16, 14)])


@makes('roof_vent')
def roof_vent(k):
    """A mushroom vent: a pipe through a kerb with a hat on stays, knocked a little askew."""
    s = Front('roof_vent', ground=True)
    s.box((2.6, 0, 2.6), (13.4, 1.8, 13.4), 'concrete')
    s.box((3.6, 1.8, 3.6), (12.4, 2.4, 12.4), 'zinc', on={'up': lambda p: bolts(p, 1.6, r=.7)})
    s.cyl('y', (8, 8), 3.6, 2.4, 9.4, 'zinc', sides=10, caps=(False, True), on=lambda p: (seam(p, 0, 7, p.around, 7, .7, .12), weep(p, (4, 15, 29, 38), 7, (3, 8), strength=.6)), cap=lambda p: p.lay('#101416', p.disc(p.w / 2, p.h / 2, p.w * .45)))
    with s.turned(('z', 5, (8, 9.4, 8)), ('x', 3, (8, 9.4, 8))):
        for a in (.4, 2.5, 4.6):
            x, y = 8 + 3.7 * math.cos(a), 8 + 3.7 * math.sin(a)
            s.box((x - .4, 7.6, y - .4), (x + .4, 11.4, y + .4), 'iron', skip=('up', 'down'))
        s.cyl('y', (8, 8), 6.4, 10.4, 11.6, 'zinc', sides=12, caps=(True, False), cap=lambda p: p.lift(np.full_like(p.x, -.12)))
        s.cyl('y', (8, 8), 6.4, 11.6, 14, 'zinc', sides=12, r2=1.4, caps=(False, True), on=lambda p: (weep(p, tuple(range(6, 76, 13)), 0, (4, 9), strength=.4), p.lay(MOSS, p.patches(.1, 8, 'hat', edge=.1) * .4, .4)))
        s.cyl('y', (8, 8), .8, 14, 14.8, 'rust', sides=6)
    k.prop('roof_vent', s, shape=[(3, 0, 3, 13, 14, 13)])


@makes('laundry_rack')
def laundry_rack(k):
    """Two posts in concrete feet with poles across, and the last washing: a towel, a shirt, a ring of pegs."""
    s = Front('laundry_rack', ground=True)
    for x in (2, 14):
        s.cyl('y', (x, 8), 2.6, 0, 1.5, 'concrete', sides=8, caps=(False, True))
        s.cyl('y', (x, 8), .5, 1.5, 22, 'paint:#8f948f', sides=6)
        for y, n in ((21, 4.4), (15, 3)):
            s.box((x - .35, y, 8 - n), (x + .35, y + .6, 8 + n), 'paint:#8f948f')
            for z in (8 - n, 8 + n - .4): s.box((x - .35, y + .6, z), (x + .35, y + 1.5, z + .4), 'paint:#8f948f')
    for z in (4.6, 11.4): s.tube([(-1.6, 22, z), (17.6, 22, z)], .4, 'chrome', sides=5)
    s.tube([(-1, 16, 10), (9, 15.6, 9.6), (17, 9.4, 9)], .35, 'chrome', sides=5)
    wave = lambda p: p.lift(np.sin(p.x * .75 + p.y * .06) * .035)

    def towel(p):
        wave(p)
        for y in (.70, .78, .82, .90): p.lay('#8f6457', p.box(-9, p.h * y - (.5 if y in (.78, .82) else 1), p.w + 9, p.h * y + (.5 if y in (.78, .82) else 1), .2) * .7)
        p.lay(GRIME, step(p.y / p.h + noise(p.H, p.W, 30, 'towel', octaves=3) * .5, .9, 1.5) * .5, .6)
        p.cut((p.y > p.h - 1 - 5 * noise(p.H, p.W, 12, 'hem', octaves=3) * (p.x > p.w * .5)) * 1.0)
    c = 'rag:#aaa28e'                                                    # over the pole behind, pegged
    s.quad([(6.8, 22.45, 11.1), (6.9, 13.6, 10.4), (1.8, 13.2, 10.5), (2, 22.45, 11.1)], c, on=wave, both=True)
    s.quad([(2, 22.45, 11.75), (1.7, 11.6, 12.3), (6.9, 11.9, 12.2), (6.8, 22.45, 11.75)], c, on=towel, both=True)
    s.quad([(6.8, 22.45, 11.1), (2, 22.45, 11.1), (2, 22.45, 11.75), (6.8, 22.45, 11.75)][::-1], c)
    for x in (2.8, 5.6): s.box((x, 21.4, 10.8), (x + .5, 23, 12), 'plastic:#6f8792')

    def shirt(p):                                                       # on its hanger, buttoned up, one sleeve blown back
        wave(p)
        w, h = p.w, p.h
        q = lambda *pts: p.draw(lambda d, at: d.polygon([at(w * x, h * y) for x, y in pts], fill=255))
        body = q((.38, .0), (.44, .05), (.56, .05), (.62, .0), (.80, .06), (.99, .42), (.86, .49), (.76, .28), (.77, .97), (.5, .94), (.25, .99), (.24, .28), (.14, .49), (.01, .42), (.20, .06))
        for a in (.255, .745): p.lift(-q((a - .02, .1), (a + .02, .1), (a + .02, .34), (a - .02, .34)) * .09)
        p.lift(-p.box(w * .5 - .5, h * .1, w * .5 + .5, h, .2) * .08)
        for y in (.2, .36, .52, .68, .84): p.lay('#cfcbbd', p.disc(w * .5 + 1, h * y, .7))
        p.lift(-(q((.38, .0), (.5, .14), (.62, .0), (.66, .04), (.5, .2), (.34, .04))) * .07)
        p.lift(-p.box(w * .58, h * .3, w * .7, h * .31, .1) * .1 - p.box(w * .58, h * .42, w * .7, h * .43, .1) * .06)
        p.lay(GRIME, step(p.y / h + noise(p.H, p.W, 30, 'shirt', octaves=3) * .5, .95, 1.5) * .5, .6)
        p.cut(1 - body)
    s.quad([(15.6, 21.6, 4.6), (15.8, 10.2, 3.8), (5.4, 10, 3.9), (5.2, 21.6, 4.6)], 'rag:#8b9598', on=shirt, both=True)
    s.tube([(7.4, 20.9, 4.75), (10.4, 21.9, 4.75), (13.4, 20.9, 4.75)], .18, 'plastic:#77736a', sides=3)
    s.tube([(10.4, 21.9, 4.75), (10.4, 22.7, 4.75), (10.4, 22.9, 4.2)], .14, 'chrome', sides=3)
    k.prop('laundry_rack', s, shape=[(1, 0, 5, 15, 16, 11)])


@makes('rooftop_water_tank')
def rooftop_water_tank(k):
    """A roof tank of pressed resin panels bolted at their flanges, on a rusted steel stand, with a ladder and its pipes."""
    s = Front('rooftop_water_tank', ground=True)
    for x in (3, 26): s.box((x, 0, 2), (x + 3, 1, 30), 'concrete', skip=('down',))
    for x in (3.4, 26):
        for z in (3, 14.6, 26.4): s.box((x, 1, z), (x + 2.6, 4, z + 2.6), 'rust', skip=('up', 'down'))
    for z in (2.6, 14.4, 26.2): s.box((2, 4, z), (30, 5.6, z + 3), 'paint:#6d6a60', on=lambda p: weep(p, (6, 22, 40, 52), 0, (2, 4)))
    lo, hi, mid = 5.6, 28, 16.8

    def panels(p):
        w = p.w / 2
        for i in (0, 1):
            for j in (0, 1):
                x0, y0 = i * w, j * p.h / 2
                m = p.box(x0 + 3.4, y0 + 3.4, x0 + w - 3.4, y0 + p.h / 2 - 3.4, 2)
                d = np.minimum(np.abs((p.x - x0 - w / 2) + (p.y - y0 - p.h / 4)), np.abs((p.x - x0 - w / 2) - (p.y - y0 - p.h / 4)))
                p.emboss(m, .05, .07)
                p.lift(m * step(d, 2.4, .8) * .035 - m * step(d, 4.4, 2.6) * step(d, 1.6, 2.6) * .025)
        p.lay(MOSS, step(noise(p.H, p.W, 60, 'algae', p.key[-1], octaves=4) * .7 + p.y / p.h * .45, .78, 1.05) * .5, .35)
        p.lay(GRIME, p.runs('rain', count=9, top=0, length=(18, 44), width=(1.4, 4), soft=.8) * .45, .6)
    shell = 'plastic:#a3aba0'
    s.box((3, lo, 3), (29, hi, 29), shell, on={'side': panels, 'up': lambda p: (seam(p, 0, p.h / 2, p.w, p.h / 2), seam(p, p.w / 2, 0, p.w / 2, p.h), p.lay(MOSS, p.patches(.3, 16, 'top', edge=.12) * .75, .4), p.lay(DUST, p.patches(.4, 20, 'd', edge=.5) * .4))})
    rim = lambda p: [bolt(p, x, p.h / 2, .6, 'dark') for x in np.arange(3, p.w, 7)]
    for y in (lo - .1, mid - .45, hi - .7): s.box((2.4, y, 2.4), (29.6, y + .9, 29.6), shell, on={'side': rim})
    for x, z in ((2.5, 2.5), (28.6, 2.5), (2.5, 28.6), (28.6, 28.6)): s.box((x, lo + .8, z), (x + .9, hi - .7, z + .9), shell, skip=('up', 'down'))
    for z in (2.5, 28.6): s.box((15.5, lo + .8, z), (16.5, hi - .7, z + .9), shell, skip=('up', 'down'))
    for x in (2.5, 28.6): s.box((x, lo + .8, 15.5), (x + .9, hi - .7, 16.5), shell, skip=('up', 'down'))
    s.cyl('y', (21.6, 21), 4, hi + .2, hi + 1.8, shell, sides=10, caps=(False, True), cap=lambda p: (p.emboss(p.disc(p.w / 2, p.h / 2, p.w * .36, .4), .08, .1), bolt(p, p.w / 2, 3, 1.2, 'dark')))
    s.tube([(8, hi, 9), (8, 30.8, 9), (8, 31.4, 8), (8, 30.6, 6.8)], .8, 'plastic:grey', sides=6)
    # the ladder
    for x in (7, 11): s.box((x, .2, .9), (x + .6, 30.6, 1.6), 'rust', skip=('down',))
    for y in np.arange(2.6, 30, 3.1): s.box((7.6, y, 1), (11, y + .5, 1.5), 'rust', skip=('west', 'east'))
    for y in (8, 24): s.box((7.1, y, 1.6), (11.5, y + .5, 2.5), 'rust', skip=('north', 'south'))
    # in and out
    s.tube([(20, 8.6, 2.6), (20, 8.6, 1), (20, 7.6, .8), (20, 0, .8)], 1, 'paint:#7f8a8c', sides=6, ends=False)
    s.cyl('z', (20, 8.6), 1.8, 1.7, 2.4, 'rust', sides=8, caps=(True, False))
    s.cyl('y', (20, .8), 1.5, 3.4, 4.6, 'rust', sides=8)
    k.big('rooftop_water_tank', (2, 2, 2), s, shape=[(2, 0, 2, 30, 6, 30), (2, 6, 2, 30, 29, 30)])


@makes('rooftop_ac_unit')
def rooftop_ac_unit(k):
    """The cooling set of a whole building: two fans that blow up, coils round the sides, a panel gone from its front."""
    s = Front('rooftop_ac_unit', ground=True)
    m = 'paint:#a6a596'
    for z in (4, 25): s.box((1.5, 0, z), (30.5, 2.2, z + 3), 'rust', skip=('down',))
    s.box((1.6, 2.2, 5), (30.4, 25, 28), m, skip=('down', 'north'), hollow=True, on={
        'south': lambda p: (_coil(p, 3, 3, p.w - 3, p.h - 12), bolts(p, 2, 14, .7)), 'east': lambda p: (_coil(p, 4, 3, p.w - 4, p.h - 16), bolts(p, 2, 14, .7)),
        'west': lambda p: (_coil(p, 4, 3, p.w - 4, p.h - 16), dent(p, 20, 20, 7), bolts(p, 2, 14, .7)), 'up': lambda p: p.lay(RUST, p.patches(.22, 14, 'pool', edge=.1) * .8, .45)})

    def front(p):                                                       # from the east: open bay, two doors
        seam(p, 21, 0, 21, p.h); seam(p, 40, 0, 40, p.h)
        _coil(p, 23, 3, 38, 20); _coil(p, 42, 3, p.w - 2, 20)
        for x in (24, 43): panel(p, x, 26, x + 2, 33, 'dark', .1)
        label(p, 44, 24, 53, 30, 'white', 'dark', 3, 'yellow')
        panel(p, 2.4, 2.4, 18.6, 17, up=.06)
        p.lay('#12171a', p.box(2.4, 20, 18.6, p.h - 2, .2)); p.lift(p.box(2.4, p.h - 3, 18.6, p.h - 2, .1) * .12)
        bolts(p, 1.6, 9, .7)
        weep(p, (4, 12, 24, 37, 50), 20, (5, 16), strength=.55)
        dent(p, 32, 38, 6)
        p.cut(p.box(3, 20.6, 18, p.h - 2.6))
    s.quad([(30.4, 25, 5), (30.4, 2.2, 5), (1.6, 2.2, 5), (1.6, 25, 5)], m, on=front)
    # its body as the light sees it, with room behind the missing panel
    for lo, hi in (((1.6, 2.2, 5), (20.8, 25, 28)), ((20.8, 15, 5), (30.4, 25, 28)), ((20.8, 2.2, 9.5), (30.4, 15, 28))): s.box(lo, hi, m, only=())
    s.quad([(29.6, 15, 9.5), (29.6, 2.6, 9.5), (20.8, 2.6, 9.5), (20.8, 15, 9.5)], 'dark')
    s.quad([(20.9, 15, 5), (20.9, 2.6, 5), (20.9, 2.6, 9.5), (20.9, 15, 9.5)][::-1], 'iron')
    s.quad([(29.5, 15, 9.5), (29.5, 2.6, 9.5), (29.5, 2.6, 5), (29.5, 15, 5)][::-1], 'iron')
    s.quad([(20.9, 3.2, 5), (29.5, 3.2, 5), (29.5, 3.2, 9.5), (20.9, 3.2, 9.5)][::-1], 'rust')
    s.cyl('y', (24.4, 7.8), 1.5, 3.2, 9.6, 'paint:navy', sides=8, caps=(False, True))
    s.tube([(25.9, 8.4, 7.4), (27.4, 9, 7), (27.6, 12, 7.2), (27, 15, 7.6)], .35, 'copper')
    s.tube([(23, 5, 7), (21.8, 6, 6.6), (22, 11, 6.8), (22.6, 15, 7)], .35, 'copper')
    with s.turned(('x', 17, (0, 0, 1.6)), ('y', 6, (24, 0, 2))):        # and the panel itself, leaning on the doors
        s.box((9.4, 0, 1.6), (18.4, 12.2, 2.2), m, on={'north': lambda p: (_coil(p, 3, 3, p.w - 3, 13), bolts(p, 1.6, r=.7), leaves(p, .16, 'foot'))})
    for x, y in ((9, 16.5), (23, 16.5)):
        s.cyl('y', (x, y), 6.6, 25, 28.6, m, sides=12, caps=(False, False), hollow=True, on=lambda p: (weep(p, tuple(range(5, 80, 16)), 0, (3, 6), strength=.4), seam(p, 0, 1.2, p.around, 1.2, .6, .1)))
        s.cyl('y', (x, y), 6.4, 26, 27, 'dark', sides=12, caps=(False, True), cap=lambda p, x=x: _fan(p, p.w / 2, p.h / 2, p.w / 2, 4, x))
        for a, b in ((math.pi * (i + .5) / 6, math.pi * (i + 1.5) / 6) for i in range(12)):      # its ring from within, through the grille
            (xa, za), (xb, zb) = ((x + 6.45 * math.cos(q), y + 6.45 * math.sin(q)) for q in (a, b))
            s.quad([(xa, 28.6, za), (xa, 26.9, za), (xb, 26.9, zb), (xb, 28.6, zb)], 'dark', name='ring within')
        s.quad([(x - 6.6, 28.8, y - 6.6), (x - 6.6, 28.8, y + 6.6), (x + 6.6, 28.8, y + 6.6), (x + 6.6, 28.8, y - 6.6)], 'zinc', on=lambda p: _wires(p, p.w / 2, p.h / 2, 26, 7, 8, 5, 1.2), detail=2)
    for y, r in ((8, 1.3), (12, 1)):
        s.tube([(30.2, y, 20), (31.2, y, 20), (31.3, y - 1.6, 20.4), (31.3, 1.4, 20.4), (31, .8, 22), (31, .8, 32)], r * .55, 'cloth:#aca791' if y == 8 else 'zinc', sides=5, ends=False)
    k.big('rooftop_ac_unit', (2, 2, 2), s, shape=[(1, 0, 4, 31, 25, 29), (2, 25, 10, 30, 29, 23)])


def _coil(p: Paint, x0, y0, x1, y1):
    """A cooler's fins behind a wire guard, pushed in here and there."""
    m = p.box(x0, y0, x1, y1, .2)
    p.lift(-m * .17)
    p.lift(m * p.every(2, .9, 'x', x0) * .09)
    p.lift(-m * p.every(5.5, .9, 'y', y0) * .07)
    p.lift(m * (noise(p.H, p.W, 30, 'fins', x0, octaves=3) - .5) * .12)
    p.lift(-np.clip(m - p.shift(m, 1, 1), 0, 1) * .12)


# --- Ways up -------------------------------------------------------------------------------------------------------


@makes('steel_stairs')
def steel_stairs(k):
    """Steps of chequer plate between two channels, open behind; the channels only where the flight ends sideways. Drawn going
    up to the east, as the stairs' states turn them."""
    paint = 'coat:#666b65'

    def chequer(p):
        u, v = (p.x + p.y) % 4, (p.x - p.y) % 4
        a = ((np.floor(p.x / 4) + np.floor(p.y / 4)) % 2) > .5
        p.lift(np.where(a, step(np.abs(u - 2), 1.1, .5), step(np.abs(v - 2), 1.1, .5)) * .075 - .02)
        p.lay(OLDRUST, step(noise(p.H, p.W, 34, 'tread', p.key[-1], octaves=4), .67, .84) * .65, .6)

    def tread(s, lo, hi, y, lips=('west',)):
        s.box((lo[0], y - .7, lo[1]), (hi[0], y, hi[1]), 'steel', on={'up': chequer})
        for side in lips:
            if side == 'west': s.box((lo[0] + .05, y - 2, lo[1] + .1), (lo[0] + .6, y - .7, hi[1] - .1), paint, skip=('up',))
            else: s.box((lo[0] + .7, y - 2, lo[1] + .05), (hi[0] - .1, y - .7, lo[1] + .6), paint, skip=('up',))

    def channel(s, z0, z1):
        """A sloped channel, sawn off level at the floor and at the landing; the next one above goes on from there."""
        ax, bx, cx, dx = -3.2, 12.8, 20.4, 4.4

        def web(x_of):
            def on(p):                                                  # its flanges, and the bolts the two steps hang on
                x, y = x_of(p), 16 - p.y / 2
                d = y - x
                p.lift(-step(np.abs(d + .6), 2.8, 2.6) * .05 + step(np.abs(d - 2.9), .3, .1) * .04)
                for bx_ in (3.2, 5.6, 11.2, 13.6):
                    by = 7.4 if bx_ < 8 else 15.4
                    q = np.hypot(x - bx_, y - by) * 2
                    p.lay(OLDRUST, step(np.abs(x - bx_), .5, .2) * step(y, by, by - .3) * step(y, by - 3.4, by - 1) * .5, .5)
                    p.lift(step(q, 1.1, .7) * .1 - step(q, 1.7, 1.2) * step(q, .9, 1.2) * .08)
            return on
        s.facet([(cx, 16, z0), (dx, 0, z0), (ax, 0, z0), (bx, 16, z0)], 'stringer', web(lambda p: cx - p.x / 2), both=False)
        s.facet([(bx, 16, z1), (ax, 0, z1), (dx, 0, z1), (cx, 16, z1)], 'stringer', web(lambda p: ax + p.x / 2), both=False)
        s.quad([(ax, 0, z0), (ax, 0, z1), (bx, 16, z1), (bx, 16, z0)], 'stringer')
        s.quad([(dx, 0, z1), (dx, 0, z0), (cx, 16, z0), (cx, 16, z1)], 'stringer')
        s.quad([(bx, 15.86, z0), (bx, 15.86, z1), (cx, 15.86, z1), (cx, 15.86, z0)], 'stringer')
    straight = Front('steel_stairs', ground=False, along='z')
    straight.east = True
    tread(straight, (0, 0), (8.8, 16), 8)
    tread(straight, (8, 0), (16, 16), 16)
    for side, z in (('north', -.1), ('south', 15.3)):
        with straight.only(**{side: False}): channel(straight, z, z + .8)
    inner = Front('steel_stairs', ground=False)
    tread(inner, (0, 0), (8.8, 8.8), 8, ('west', 'north'))
    tread(inner, (8, 0), (16, 16), 16)
    tread(inner, (0, 8), (8, 16), 15.95, ('north',))
    inner.box((.2, 0, 15), (1.2, 15.2, 16), paint, skip=('up', 'down'))
    outer = Front('steel_stairs', ground=False)
    tread(outer, (0, 0), (16, 16), 8, ('west', 'north'))
    tread(outer, (8, 8), (16, 16), 16, ('west', 'north'))
    outer.box((8.15, 8, 8.15), (8.6, 14, 16), paint, skip=('up', 'down', 'south'))      # closed at the turn, where two flights are welded to it
    outer.box((8.6, 8, 8.15), (16, 14, 8.6), paint, skip=('up', 'down', 'east', 'west'))
    outer.box((.7, 0, .7), (1.8, 7.3, 1.8), paint, skip=('up', 'down'))                 # and a leg under it
    for kind, s in (('', straight), ('_inner', inner), ('_outer', outer)): k.solid(f'steel_stairs{kind}', s)
    k.raw_state('steel_stairs', {'variants': k._stairs('steel_stairs')})
    k.item('steel_stairs', straight, 'steel_stairs')
    st = lambda f, sh='straight', half='bottom': f'steel_stairs[facing={f},half={half},shape={sh}]'
    k.show('steel_stairs flight', *[(st('east'), x, x, z) for x in range(4) for z in range(2)])
    k.show('steel_stairs corners', (st('east'), 0, 0, 1), (st('south', 'outer_left'), 0, 0, 0), (st('south'), 1, 0, 0), (st('south'), 2, 0, 0))
    k.show('steel_stairs inner', (st('east', 'inner_right'), 0, 0, 0), (st('south'), -1, 0, 0), (st('east'), 0, 0, -1), (st('north', half='top'), 2, 0, 0))


@makes('caged_ladder')
def caged_ladder(k):
    """A steel ladder against a wall; from the second block up there is a cage of hoops round whoever climbs."""
    s = Front('caged_ladder', along='y')
    m = 'coat:#6e6a63'
    for x in (3, 12.2): s.box((x, 0, 13.4), (x + .8, 16, 14.4), m, skip=('up', 'down'))
    for i in range(4): s.box((3.8, 1.6 + i * 4, 13.6), (12.2, 2.2 + i * 4, 14.2), 'steel', skip=('west', 'east'), on={'up': lambda p: p.lift(p.box(3, 0, p.w - 3, p.h, 2) * .06)})
    for x in (3.1, 12.3): s.box((x, 7.6, 14.4), (x + .6, 8.6, 16), 'rust', skip=('north',))
    n = 7
    ring = [(8 + 7.6 * math.cos(math.pi * i / n), 13.8 - 14.6 * math.sin(math.pi * i / n) ** .85) for i in range(n + 1)]
    ring[0], ring[-1] = (13, 13.9), (3, 13.9)
    def hoop(y):
        for (ax, az), (bx, bz) in zip(ring, ring[1:]):
            s.quad([(ax, y + 1.2, az), (ax, y, az), (bx, y, bz), (bx, y + 1.2, bz)], m, both=True)
    with s.only(down=True, up=False): hoop(14.6)
    with s.only(down=True):
        hoop(.3)
        for i in range(1, n):
            x, z = ring[i]
            dx, dz = ring[i + 1][0] - ring[i - 1][0], ring[i + 1][1] - ring[i - 1][1]
            w = .45 / math.hypot(dx, dz)
            o = .12
            nx, nz = -dz * o / math.hypot(dx, dz), dx * o / math.hypot(dx, dz)
            s.quad([(x - dx * w + nx, 16, z - dz * w + nz), (x - dx * w + nx, 0, z - dz * w + nz), (x + dx * w + nx, 0, z + dz * w + nz), (x + dx * w + nx, 16, z + dz * w + nz)], 'rust' if i == 3 else m, both=True)
    with s.only(up=False):                                              # it goes on past the roof's edge, to hold on by
        for x in (3.4, 12.6): s.tube([(x, 15.9, 13.9), (x, 25, 13.9), (x, 27, 15), (x, 27, 18)], .45, m)
    k.prop('caged_ladder', s, shape=[(2, 0, 13, 14, 16, 16)])
