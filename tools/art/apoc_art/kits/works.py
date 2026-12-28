"""The port's machines, a ship's inside, the hospital's scanner: belts, transformers, pumps and pipes, a freighter's bridge and
its diesel, tank walls and hull plates.

Machines were painted once, in the flat greens, greys and creams of a works, by hand and thickly; what has happened to them
since came from water and oil. So their paint is quiet ({@link _coat}) and all rust is put where something began it: under a
bolt, along a foot, below a joint ({@link rusty}, {@link weep}).
"""
from __future__ import annotations

import math
from contextlib import contextmanager

import numpy as np

from ..marks import *
from ..marks import runs as _runs
from ..materials import DUST, GRIME, mat, tone
from ..solid import FACES, Mat, Patch
from ..solid import Solid as _Solid
from ..stuff import named
from ..surface import SS, Paint, Tone, noise, step
from . import FULL, makes

SIDE4 = ('north', 'east', 'south', 'west')

# --- What things are made of ------------------------------------------------------------------------------------------

RUST = Tone('#2b1f1a', '#463026', '#624534', '#7e5e47', '#9a7d64')
OLD = Tone('#211e1c', '#352f2c', '#4c443f', '#675c54', '#847a6f')           # iron that has long been brown
STEEL = Tone('#2a2f31', '#40484a', '#5c6564', '#7d8580', '#a3a9a0')
IRON = Tone('#1b1e20', '#2a2e30', '#3a3f40', '#505656', '#6d7371')
ZINC = Tone('#474e4e', '#666d6b', '#858b87', '#a1a59e', '#bbbdb3')
CHIP = Tone('#3b2f28', '#54443a', '#6a584a')                        # what an old knock in paint shows: brown, not orange
OIL = Tone('#0f0e0d', '#1a1714', '#2a2520')
VERDIGRIS = Tone('#3d5349', '#5d7a6c', '#86a091')

MACHINE = '#737f76'                     # the green grey of a works
CREAM = '#a7a391'                       # a switchboard's
GREY = '#868a83'
ENGINE = '#6b7a6b'
BLUE = '#54676d'
YELLOW = '#a18a55'
HAND = '#74463b'                        # wheels and levers: what one takes hold of
PALE = '#b3b2a4'                        # what was white


def _quiet(colour: Tone, key: str, base: float = .52, rust: float = 0.0, broad: float = .06) -> Paint:
    """Bare metal, mottled slowly and faintly."""
    p = Paint(2, 2, 'works', key).fill(colour, base)
    p.lift((p.cloud(34, 'broad', octaves=2) - .5) * broad)
    p.lift((p.cloud(9, 'mid', octaves=3) - .5) * broad * .5)
    if rust:
        n = p.cloud(24, 'rust', octaves=3)
        q = np.quantile(n, 1 - rust)
        p.lay(RUST, step(n, q - .14, q + .08) * .55, .45 + (p.cloud(8, 'rt', octaves=2) - .5) * .4)
    return p


def _coat(colour: str) -> Paint:
    """Thick paint laid on with a brush, gone flat: broad clouds, a chalky bloom, a few rubbed places; nothing that repeats."""
    p = Paint(4, 4, 'coat', colour).fill(tone(colour), .5)
    p.lift((p.cloud(54, 'broad', octaves=2) - .5) * .06)
    p.lift((p.cloud(12, 'rub', octaves=3, stretch=1.7) - .5) * .03)
    p.lift((p.cloud(2.6, 'brush', octaves=2, stretch=8) - .5) * .014)
    p.lay('#b2b1a2', p.patches(.35, 38, 'chalk', edge=.5) * .16)
    p.lay(GRIME, p.patches(.2, 30, 'smoke', edge=.5) * .12, .7)
    p.lab[..., 2] += (p.cloud(60, 'warm', octaves=2) - .4) * .01
    return p


def _rope() -> Paint:
    p = Paint(2, 2, 'net rope').fill(Tone('#4b4637', '#665f4b', '#827962', '#9b927a'), .5)
    t = (p.x + p.y * .6) % 4 / 4
    p.lift(-step(np.abs(t - .5), .3, .5) * .08)
    p.lift((p.cloud(26, 'b', octaves=2) - .5) * .08)
    return p


def _porcelain() -> Paint:
    p = Paint(2, 2, 'porcelain').fill(Tone('#2f2320', '#4a3630', '#674d44', '#87695d', '#ad9286'), .45)
    p.lift((p.cloud(20, 'b', octaves=2) - .5) * .07)
    return p


OWN = {
    'zinc': lambda: Mat(lambda: _quiet(ZINC, 'zinc', .5), edge=.06, grime=.5),
    'steel': lambda: Mat(lambda: _quiet(STEEL, 'steel', .56), edge=.09, grime=.45),
    'iron': lambda: Mat(lambda: _quiet(IRON, 'iron', .55), edge=.1, grime=.35),
    'rust': lambda: Mat(lambda: _quiet(RUST, 'rust', .46, broad=.12), edge=.07, grime=.3),
    'old': lambda: Mat(lambda: _quiet(OLD, 'old', .5, .3, .1), edge=.09, grime=.3),
    'stainless': lambda: Mat(lambda: _quiet(Tone('#51595a', '#747c7b', '#979d98', '#b3b7ae', '#cccdc2'), 'stainless', .5), edge=.06, grime=.5),
    'brass': lambda: Mat(lambda: _quiet(Tone('#352c1c', '#574a2c', '#7b6b42', '#9d8c5f', '#bfb087'), 'brass', .5), edge=.1, grime=.5),
    'copper': lambda: Mat(lambda: _quiet(Tone('#33231c', '#573a2d', '#7d5644', '#9c7560', '#b99a86'), 'copper', .5), edge=.08, grime=.4),
    'lagging': lambda: Mat(lambda: _quiet(tone('#918e7f'), 'lagging', .5, broad=.08), edge=.03, grime=.6),
    'belt': lambda: Mat(lambda: _quiet(Tone('#1d1f20', '#2b2e2e', '#3b3e3d', '#50534f'), 'belt', .45, broad=.08), edge=.05, grime=.45, dirt=DUST),
    'dark': lambda: Mat(lambda: Paint(1, 1, 'dark').fill(Tone('#0e1112', '#1b2021'), .5), edge=0, grime=.3, ao=.5),
    'net': lambda: Mat(_rope, edge=0, grime=.4),
    'porcelain': lambda: Mat(_porcelain, edge=.08, grime=.4),
    'oil': lambda: Mat(lambda: _quiet(OIL, 'oil', .5), edge=0, grime=0, ao=.3),
}
MADE: dict[str, Mat] = {}


@named
def own(name: str) -> Mat:
    if name not in MADE:
        kind, _, colour = name.partition(':')
        if name in OWN:
            MADE[name] = OWN[name]()
        elif kind == 'coat':
            MADE[name] = Mat(lambda: _coat(colour), edge=.075, chip=CHIP, chips=.16, grime=.5)
        elif kind == 'flush':                                           # paint on a plate that goes on into its neighbours: no edge to wear
            MADE[name] = Mat(lambda: _coat(colour), edge=0, grime=.4)
        elif kind == 'shell':                                           # moulded plastic or enamel: knocked, never rusted
            MADE[name] = Mat(lambda: _coat(colour), edge=.05, grime=.45)
        else:
            MADE[name] = mat(name)
    return MADE[name]


class Solid(_Solid):
    """A Solid of these materials. {@code even}: it takes no corner shading from the game anywhere (a thing of many blocks, whose
    faces run over their borders); else only what reaches out of its block takes none, which would come out black."""

    def __init__(self, name: str, even: bool = False, **kw):
        super().__init__(name, **kw)
        self.even = even

    def bake(self, mats=None):
        return super().bake(mats or own)

    def quad(self, q, *args, **kw):
        """As ever, but begun at the corner from which the other three span the face."""
        for n in (0, 2, 1, 3):
            c = [np.array(a, float) for a in (*q[n:], *q[:n])]
            k = np.linalg.lstsq(np.stack([c[3] - c[0], c[1] - c[0]], 1), c[2] - c[0], rcond=None)[0]
            if k.max() < 1.001:
                break
        keep, before = kw.pop('keep', False), len(self.patches)
        super().quad([tuple(a) for a in c], *args, **kw)
        for pa in self.patches[before:]:
            pa.keep = keep

    def flat(self, pts, out, mat_: str, on=None, both: bool = False, detail: float = 1.0, name: str = 'flat') -> None:
        """A flat piece with any number of corners, facing about {@code out}, its material upright on it. The painter's
        {@code p.at(x, y, z)} gives the texel of a spot."""
        m, t = self.stack[-1]
        c = np.array([m @ np.array(p, float) + t for p in pts])
        n = sum(np.cross(c[i] - c[0], c[i + 1] - c[0]) for i in range(1, len(c) - 1))
        n = n / np.linalg.norm(n)
        n = n if n @ (m @ np.array(out, float)) > 0 else -n
        for way in ((1, -1) if both else (1,)):
            nn = n * way
            up = np.array((0, 1.0, 0)) if abs(nn[1]) < .95 else np.array((0, 0, -1.0))
            uh = np.cross(up, nn)
            uh = uh / np.linalg.norm(uh)
            vh = np.cross(uh, nn)
            a, b = c @ uh, c @ vh
            p0, lu, lv = nn * (c[0] @ nn) + uh * a.min() + vh * b.min(), np.ptp(a), np.ptp(b)
            poly = [(float((x - a.min()) / lu), float((y - b.min()) / lv)) for x, y in zip(a, b)]
            k = self.res / 16 * detail

            def paint(p, back=way < 0, uh=uh, vh=vh, a0=a.min(), b0=b.min(), k=k):
                p.at = lambda x, y, z: (float(((m @ np.array((x, y, z), float) + t) @ uh - a0) * k), float(((m @ np.array((x, y, z), float) + t) @ vh - b0) * k))
                on(p)
            self.patches.append(Patch(p0, uh * lu, vh * lv, nn, mat_, paint if on else None, poly=poly, detail=detail, name=f'{name} {way}', cond=self.conds[-1]))

    def cyl(self, *args, keep: bool = False, **kw):
        """{@code keep}: a collar's end, of which a rim shows round what stands on it, would else be left out."""
        before = len(self.patches)
        super().cyl(*args, **kw)
        for pa in self.patches[before:]:
            pa.keep = keep

    def body(self, lo, hi) -> None:
        """Mass that is not drawn: it hides and shades."""
        self.box(lo, hi, 'iron', only=())

    def bend(self, centre, start, end, r: float, mat_: str, n: int = 3, sides: int = 12, on=None, phase: float = .5) -> None:
        """A quarter of a round pipe: from {@code start} to {@code end}, both as far from the {@code centre} it turns about."""
        c, a, b = (np.array(v, float) for v in (centre, start, end))
        ea, eb = a - c, b - c
        R = np.linalg.norm(ea)
        ea, eb = ea / R, eb / R
        side = np.cross(ea, eb)
        rings = []
        for i in range(n + 1):
            t = math.pi / 2 * i / n
            out = ea * math.cos(t) + eb * math.sin(t)
            rings.append([c + out * R + r * (out * math.cos(2 * math.pi * (k + phase) / sides) + side * math.sin(2 * math.pi * (k + phase) / sides)) for k in range(sides)])
        m, t_ = self.stack[-1]
        for i in range(n):
            mid = np.mean(rings[i] + rings[i + 1], 0)
            for k in range(sides):
                q = [rings[i][k], rings[i + 1][k], rings[i + 1][(k + 1) % sides], rings[i][(k + 1) % sides]]
                nn = np.cross(q[1] - q[0], q[3] - q[0])
                nn = nn / np.linalg.norm(nn)
                if nn @ (np.mean(q, 0) - mid) < 0:
                    q, nn = [q[3], q[2], q[1], q[0]], -nn
                long = max(np.linalg.norm(q[0] - q[3]), np.linalg.norm(q[1] - q[2]))
                if np.linalg.norm(q[0] - q[3]) < long - 1e-6:           # begin where it is widest, so that nothing lies outside
                    q = [q[2], q[3], q[0], q[1]]
                fn = (lambda p, i=i, k=k: on(p, i, k)) if on else None
                self._quad([m @ v + t_ for v in q], m @ nn, mat_, fn, 1.0, (0, k * 7.0), 0, True)

    def models(self, texture, size=None, free=False):
        out = super().models(texture, size, free)
        if free:                                                        # an item is the look that stands at 0
            for m in out.values():
                if 'parts' in m:
                    m['parts'] = [p for p in m['parts'] if not p.get('every') or (list(p['every']) + [0])[2] == 0]
        return out

    def bounds(self):
        mine = [pa for pa in self.patches if not pa.cond.joined and (not pa.cond.every or pa.cond.every[2] == 0)]
        c = np.array([pa.corner(a, b) for pa in mine or self.patches for a, b in (pa.poly or [(0, 0), (0, 1), (1, 1), (1, 0)])])
        return c.min(0), c.max(0)

    def _cells(self, size, free=False):
        out = super()._cells(size, free)
        for els, quads in out.values():
            for el in els:
                if self.even:
                    el['neoforge_data'] = {**el.get('neoforge_data', {}), 'ambient_occlusion': False}
            for q in quads:
                if self.even or any(c < -.05 or c > 16.05 for at in q['points'] for c in at[:3]):
                    q['ambientocclusion'] = False
        return out


# --- Marks ------------------------------------------------------------------------------------------------------------


@contextmanager
def local(p: Paint):
    """On one side of a round thing painted unrolled: back to that side's own columns, which runs and text want."""
    x, p.x = p.x, p.x - getattr(p, 'left', 0)
    try:
        yield getattr(p, 'left', 0)
    finally:
        p.x = x


def field(p: Paint, key, cell: float, **kw) -> np.ndarray:
    """Noise that runs on all round a pipe: this side's piece of it."""
    wide = round(getattr(p, 'around', p.w) * SS)
    f = noise(p.H, max(wide, p.W), cell * SS, 'round', key, **kw)
    return f[:, (np.arange(p.W) + round(getattr(p, 'left', 0) * SS)) % f.shape[1]]


def weep(p: Paint, xs, y: float = 0, length=(5, 16), width=(0.8, 2), colour=RUST, strength: float = .5) -> None:
    """Rust (or oil) that has run down from these columns; on a round thing they are counted all round it."""
    with local(p) as left:
        xs = [x - left for x in xs if -2 < x - left < p.w + 2]
        if xs:
            _runs(p, xs, y, length, width, colour, strength)


def near(p: Paint, reach: float, sides: str = 'nesw') -> np.ndarray:
    """1 at a face's borders, falling to 0 {@code reach} texels in; {@code sides}: which of them (n the top)."""
    d = np.full_like(p.x, 1e9)
    for k, v in (('n', p.y), ('s', p.h - p.y), ('w', p.x), ('e', p.w - p.x)):
        if k in sides:
            d = np.minimum(d, v)
    return step(d, reach, 0)


def rusty(p: Paint, where, much: float = .5, cell: float = 9, key='', noise_=None) -> np.ndarray:
    """Rust that begins {@code where} (0..1) and creeps on: a brown stain in the paint, then the bare, scabbed place."""
    n = p.cloud(cell, 'rusty', key, octaves=4, rough=.55) if noise_ is None else noise_
    f = np.clip(where, 0, 1) * (.42 + much * .5) + n * .55
    live = step(np.asarray(where, float), 0, .1)
    core = step(f, .82, .93) * live
    p.lay('#8a7055', step(f, .5, .9) * .32 * live)
    p.lay(RUST, core * .74, np.clip(.36 + (p.cloud(3.5, 'scab', key, octaves=3) - .5) * .5 - step(f, .95, 1.15) * .22, 0, 1))
    return core


def bared(p: Paint, where, colour, key='', cell: float = 9, strength: float = .9) -> np.ndarray:
    """Paint knocked or rubbed off {@code where}: what is under it, with the shadow of the coat's edge."""
    n = p.cloud(cell, 'bared', key, octaves=4)
    m = step(np.clip(where, 0, 1) * .7 + n * .5, .72, .78)
    p.lay(colour, m * strength, .5 + (n - .5) * .3)
    p.lift(-np.clip(m - p.shift(m, .8, .8), 0, 1) * .1)
    return m


def shine(p: Paint, at: float = .3, wide: float = .3, by: float = .05) -> None:
    """A soft light down a round thing's side (its place round it 0..1)."""
    u = p.x / getattr(p, 'around', p.w)
    d = np.abs((u - at + .5) % 1 - .5)
    p.lift(step(d, wide, 0) * by)


def dots(p: Paint, x: float, y: float):
    """Where each spot's texel is from the texel at {@code x}, {@code y}: small round things are set texel by texel, a drawn
    line between texels is a blur."""
    return np.floor(p.x) - math.floor(x), np.floor(p.y) - math.floor(y)


def dial(p: Paint, x: float, y: float, r: float, turn: float = -40, red: float | None = None, face='#bfbba9', rim='#33383a', dead: bool = False) -> None:
    """A round gauge: a dark rim lit from above, a cream face gone yellow, a few ticks, a needle {@code turn} degrees from
    upright. {@code dead}: fogged, its glass brown."""
    u, v = dots(p, x, y)
    d, a = np.hypot(u, v), np.degrees(np.arctan2(u, -v))
    disc = lambda q: (d <= q).astype(float)
    p.lift(-np.clip(p.shift(disc(r + .3), 0, 1) - disc(r + .3), 0, 1) * .14)
    p.lay(rim, disc(r + .3)), p.lift((disc(r + .3) - disc(r - .55)) * np.where(v - u < -r * .4, .1, 0))
    m = disc(r - .55)
    p.lay(face, m)
    ring, big = m * (d > r - 1.75), r > 3.5
    if big: p.lay('#6a685c', ring * (np.abs((a + 22.5) % 45 - 22.5) < 9) * (np.abs(a) < 140) * .6)
    if red is not None: p.lay('#8e4a3f', ring * (a >= red) * (a <= 140) * .85)
    c, s = math.sin(math.radians(turn)), -math.cos(math.radians(turn))
    along, off = u * c + v * s, np.abs(u * s - v * c)
    p.lay('#2d2a27', m * (along > -.6) * (along < r - (1.6 if big else .9)) * (off < .52))
    p.lift(-m * (v <= -(r - 1.8)) * .07)                                # the rim's shadow on it
    if dead: p.lay('#6f6a58', m * (.45 + .25 * step(v, -r, r)), .5)


def lamp(p: Paint, x: float, y: float, r: float = 1.1, colour='red') -> None:
    """A signal lamp that is out: dim glass in a ring."""
    p.lay('#3b4041', p.disc(x, y, r + .7))
    p.lay(tone(colour), p.disc(x, y, r), .3)
    p.lift(p.disc(x - r * .3, y - r * .35, r * .4, .4) * .16)


def plate(p: Paint, x0, y0, x1, y1, colour='#8f938c', lines: int = 2) -> None:
    """A maker's plate: metal, two screws, engraved lines too fine to read."""
    panel(p, x0, y0, x1, y1, colour, .08)
    r = p.rng('plate', x0, y0)
    for k in range(lines):
        y = y0 + (y1 - y0) * (k + 1) / (lines + 1)
        p.lift(-p.box(x0 + 1, y - .35, x0 + 1 + (x1 - x0 - 2) * (.45 + .5 * r.random()), y + .35, .2) * .13)


def warn(p: Paint, x: float, y: float, r: float, kind: str = 'bolt') -> None:
    """A warning plate: a triangle with a bolt of lightning; or the trefoil of radiation, purple on a yellow square as here.
    Set texel by texel: at this size anything else is a blot."""
    w = 1 - step(p.cloud(5, 'worn', x, y, octaves=3), .82, .95) * .6
    if kind == 'trefoil':
        u, v = dots(p, x, y)
        q = max(6, round(r + 1.6))
        m = ((np.abs(u) <= q) & (np.abs(v) <= q)).astype(float)
        p.lift(-np.clip(p.shift(m, .6, 1) - m, 0, 1) * .14)
        p.lay('#ab9250', m * w), p.lift(m * ((v == -q) * .05 - (v == q) * .06))
        d, a = np.hypot(u, v), np.degrees(np.arctan2(v, u)) % 120 - 90                       # one blade down, two up
        a = np.where(a < -60, a + 120, a)
        blade = (d > 1.9) & (d < q - .6) & (np.abs(a) < 31)
        p.lay('#54364a', (blade | (d < 1.1)) * w)
        return
    r = max(r, 6) if r > 3.6 else 4.6
    x, y = math.floor(x) + .5, math.floor(y) + .5
    tri = lambda q, up=0.0: p.draw(lambda d, at: d.polygon([at(x, y - q * 1.0 + up), at(x - q, y + q * .72), at(x + q, y + q * .72)], fill=255), .06)
    p.lay('#3a3b34', tri(r) * w)
    p.lay('#b0954f', tri(r - 1.5, -.1) * w)
    for i, j in ((0, -2), (1, -2), (0, -1), (-1, 0), (0, 0), (1, 0), (0, 1), (0, 2), (-1, 2)) if r > 5 else ((0, -1), (-1, 0), (0, 0), (0, 1)):
        p.lay('#2b2c28', p.box(x + i - .5, y + j - .5, x + i + .5, y + j + .5, .05) * w)


def flats(p: Paint, x: float, y: float, n: int) -> np.ndarray:
    """How far from {@code x}, {@code y}, in sixteenths, by the sides of an {@code n}-sided figure that has a corner to the right: a cut
    made by it follows a throat of so many sides, a round one would leave slits."""
    a = (np.arange(n) + .5) * 2 * np.pi / n
    return np.max((p.x - x)[..., None] * np.cos(a) + (p.y - y)[..., None] * np.sin(a), -1) / p.k / math.cos(math.pi / n)


def dead_screen(p: Paint, x0, y0, x1, y1, cracked: bool = False, key=0) -> None:
    """A display that has been dark for years: dust, a pale sky on it; maybe a piece out of its glass, and cracks away from there."""
    m = p.box(x0, y0, x1, y1, .3)
    p.lay(Tone('#161b1c', '#222a2b', '#33403f'), m, np.clip(.25 + .5 * (1 - np.hypot((p.x - x0) / (x1 - x0), (p.y - y0) / (y1 - y0))), 0, 1))
    d = (p.x - x0) + (p.y - y0) * .7 - (x1 - x0) * .55
    p.lay('#8da09e', m * step(np.abs(d), (x1 - x0) * .1, (x1 - x0) * .06) * .16)
    p.lay(DUST, m * (.12 + .3 * p.cloud(9, 'dust', key, octaves=3) * step(p.y, y0, y1)), .5)
    p.lift(-np.clip(m - p.shift(m, 1, 1), 0, 1) * .1)
    if cracked:
        r = p.rng('crack', key)
        cx, cy, L = x0 + (x1 - x0) * r.uniform(.6, .78), y0 + (y1 - y0) * r.uniform(.25, .4), min(x1 - x0, (y1 - y0) * 1.4)
        far = np.hypot(p.x - cx, p.y - cy)
        for a in (28, 118, 176, 236):
            a += r.uniform(-14, 14)
            c = p.crack(cx, cy, L * r.uniform(.45, .85), a, key, a, width=.5, wander=.1, fork=0) * m
            p.lift(c * .2 * step(far, L * .8, L * .15))
        if L > 9:
            u, v = dots(p, cx, cy)
            out = ((np.abs(u) + np.abs(v) < 2.6) & (u - v < 2)) * m
            p.lay('#0f1314', out), p.lift(np.clip(p.shift(out, 0, -1) - out, 0, 1) * m * .22)


def ringed(r_in: float, dark: float = .3, bolts_: int = 8, at: float = .84, size: float = .9, colour='#14181a'):
    """The end of a pipe's flange: a dark bore {@code r_in} of its radius wide, bolts round it."""
    def cap(p):
        c = p.w / 2
        d = np.hypot(p.x - c, p.y - c) / c
        rusty(p, step(d, r_in + .16, r_in) * .8 + step(d, .9, 1) * .5, .5, 7)
        p.lay(colour, step(d, r_in + .02, r_in - .02))
        p.lift(step(d, r_in - .03, r_in + .01) * step(d, r_in + .07, r_in + .03) * .08)
        for k in range(bolts_):
            a = 2 * math.pi * (k + .5) / bolts_
            bolt(p, c + math.cos(a) * c * at, c + math.sin(a) * c * at, size, OLD)
    return cap


def chain(s: Solid, x: float, z: float, y0: float, y1: float, mat_: str = 'old', wide: float = 1.5, pitch: float = 1.7) -> None:
    """A hanging chain: links seen flat and edge on by turns, on two crossed strips."""
    k, h = 2.0, y1 - y0

    def links(flip):
        def on(p):
            c = p.w / 2
            v = (p.y + flip * pitch * k) % (pitch * 2 * k) - pitch * k
            ring = np.hypot((p.x - c) / (wide * .5 * k), v / (pitch * .62 * k))
            keep = step(ring, 1.05, .95) * step(ring, .3, .42)
            edge = step(np.abs(p.x - c), .62, .5) * step(np.abs(np.abs(v) - pitch * k), pitch * .62 * k, pitch * .56 * k)
            p.cut(1 - np.maximum(keep, edge))
        return on
    a = wide / 2
    for n, q in enumerate(([(x + a, y1, z), (x + a, y0, z), (x - a, y0, z), (x - a, y1, z)], [(x, y1, z - a), (x, y0, z - a), (x, y0, z + a), (x, y1, z + a)])):
        s.quad(q, mat_, on=links(n), both=True, name='chain')


def cabinet(s: Solid, lo, hi, hole, deep: float, mat_, inside='iron', on=None, back=None, only=FACES, skip=()) -> None:
    """A box with an opening in its front (north): {@code hole} = (x0, y0, x1, y1), {@code deep} into it; the rest is solid."""
    (x0, y0, z0), (x1, y1, z1), (a0, b0, a1, b1) = lo, hi, hole
    on = on or {}
    s.box(lo, hi, mat_, on={f: g for f, g in on.items() if f != 'north'}, only=[f for f in only if f != 'north' and f not in skip], hollow=True)

    def front(p):
        if 'north' in on:
            on['north'](p)
        k = p.k
        m = p.box((x1 - a1) * k, (y1 - b1) * k, (x1 - a0) * k, (y1 - b0) * k)
        p.lift(p.box((x1 - a1) * k - .8, (y1 - b1) * k - .8, (x1 - a0) * k + .8, (y1 - b0) * k + .8, .2) * (1 - m) * .05)
        p.cut(m)
    s.quad([(x1, y1, z0), (x1, y0, z0), (x0, y0, z0), (x0, y1, z0)], mat_ if isinstance(mat_, str) else mat_['side'], on=front, name='front')
    for a, b in (((x0, y0, z0 + deep), hi), (lo, (a0, y1, z0 + deep)), ((a1, y0, z0), (x1, y1, z0 + deep)), ((a0, y0, z0), (a1, b0, z0 + deep)), ((a0, b1, z0), (a1, y1, z0 + deep))):
        if all(v > u + .01 for u, v in zip(a, b)):
            s.body(a, b)
    z = z0 + deep - .01
    s.quad([(a1, b1, z), (a1, b0, z), (a0, b0, z), (a0, b1, z)], inside, on=back, name='inside back')
    e, f = z0 + .02, z
    s.quad([(a0 + .01, b1, f), (a0 + .01, b0, f), (a0 + .01, b0, e), (a0 + .01, b1, e)], inside, name='inside west')
    s.quad([(a1 - .01, b1, e), (a1 - .01, b0, e), (a1 - .01, b0, f), (a1 - .01, b1, f)], inside, name='inside east')
    s.quad([(a0, b0 + .01, e), (a0, b0 + .01, f), (a1, b0 + .01, f), (a1, b0 + .01, e)], inside, name='inside floor')
    s.quad([(a0, b1 - .01, f), (a0, b1 - .01, e), (a1, b1 - .01, e), (a1, b1 - .01, f)], inside, name='inside top')


def hood(s: Solid, lo, hi, inset, mat_, on=None, top=None, skip=()) -> None:
    """A lid with slanting sides: from the rectangle of {@code lo} up to {@code hi}, drawn in by {@code inset} (x, z)."""
    (x0, y0, z0), (x1, y1, z1) = lo, hi
    ix, iz = inset if isinstance(inset, tuple) else (inset, inset)
    a0, a1, c0, c1 = x0 + ix, x1 - ix, z0 + iz, z1 - iz
    s.quad([(a0, y1, c0), (a0, y1, c1), (a1, y1, c1), (a1, y1, c0)], mat_, on=top or on, name='hood')
    for f, q in (('north', [(a1, y1, c0), (x1, y0, z0), (x0, y0, z0), (a0, y1, c0)]), ('south', [(a0, y1, c1), (x0, y0, z1), (x1, y0, z1), (a1, y1, c1)]),
                 ('west', [(a0, y1, c0), (x0, y0, z0), (x0, y0, z1), (a0, y1, c1)]), ('east', [(a1, y1, c1), (x1, y0, z1), (x1, y0, z0), (a1, y1, c0)])):
        if f not in skip:
            s.quad(q, mat_, on=on, name='hood ' + f)
    s.body((x0 + ix + .1, y0, z0 + iz + .1), (x1 - ix - .1, y1 - .1, z1 - iz - .1))


def hoop(s: Solid, axis: str, at, r: float, mat_: str, thick: float, deep: float | None = None, n: int = 10, on=None, phase: float = .5) -> None:
    """A round bar bent into a ring about {@code at}, {@code thick} each way from its middle ({@code deep} along the axis)."""
    x, y, z = at
    d = thick if deep is None else deep
    put = lambda i, rad, c: {'z': lambda a, b: (x + a, y + b, z + c), 'y': lambda a, b: (x + a, y + c, z + b), 'x': lambda a, b: (x + c, y + b, z + a)}[axis](
        rad * math.cos(2 * math.pi * (i + phase) / n), rad * math.sin(2 * math.pi * (i + phase) / n))
    for i in range(n):
        for r0, c0, r1, c1 in ((r + thick, d, r + thick, -d), (r - thick, -d, r - thick, d), (r - thick, d, r + thick, d), (r + thick, -d, r - thick, -d)):
            q = [np.array(v) for v in (put(i, r0, c0), put(i + 1, r0, c0), put(i + 1, r1, c1), put(i, r1, c1))]
            mid = np.array(put(i + .5, r, 0))
            if np.cross(q[1] - q[0], q[3] - q[0]) @ (np.mean(q, 0) - mid) < 0:
                q = q[::-1]
            s.quad([tuple(v) for v in q], mat_, on=on, name='hoop')


def handwheel(s: Solid, axis: str, at, r: float, mat_: str = f'coat:{HAND}', thick: float = .4, spokes: int = 3, n: int = 10) -> None:
    """A wheel to turn by hand, its spokes and hub."""
    x, y, z = at
    put = lambda a, b, c=0.0: {'z': (x + a, y + b, z + c), 'y': (x + a, y + c, z + b), 'x': (x + c, y + b, z + a)}[axis]
    hoop(s, axis, at, r, mat_, thick * .75, n=n)
    for k in range(spokes):
        a = math.pi * k / spokes + .3
        c, d = math.cos(a) * r, math.sin(a) * r
        s.tube([put(-c, -d, k * .05 - .05), put(c, d, k * .05 - .05)], thick * .55, mat_, sides=4, ends=False)


# --- Whole blocks: a tank's shell, a cold store, a ship's plates ------------------------------------------------------

N, Z = 8, 256


def cells(p: Paint, w: float, h: float, *key, shift: float = 0.0):
    """A random number a plate, for sheets of plates {@code w} by {@code h} texels, every other row pushed along."""
    nx, ny = round(p.w / w), round(p.h / h)
    iy = (p.y // h).astype(int) % ny
    ix = np.floor(p.x / w + (iy % 2) * shift).astype(int) % nx
    return lambda *k: p.rng('cells', *key, *k).random((ny, nx))[iy, ix]


def seams(p: Paint, w: float, h: float, shift: float = 0.0, bead: float = 1.2) -> tuple[np.ndarray, np.ndarray]:
    """Plates butted and welded: a rippled bead stands out along each joint. Returns how far each spot is from a joint, and how far
    down its plate it lies."""
    row = (p.y // h).astype(int)
    u, v = (p.x + (row % 2) * shift * w) % w, p.y % h
    du, dv = np.minimum(u, w - u), np.minimum(v, h - v)
    d = np.minimum(du, dv)
    along = np.where(du < dv, p.y, p.x)
    m = step(d, bead, bead * .45)
    p.lift(m * (.03 + np.sin(along * 3.1) * .022))
    p.lift(-step(np.abs(d - bead - .35), .7, .1) * .085)
    return d, v


def _under(p: Paint, tops, key, count: int, long, wide, colour, strength: float, clump: float = 40, soft: float = .5, t: float = .55) -> None:
    """What runs down from level joints: in groups, with bare places between."""
    g = p.rng('under', key)
    where = p.cloud(clump, 'under', key, octaves=2)
    xs, ys = [], []
    for y in tops:
        for x in g.random(count * 4) * p.w:
            if g.random() < where[int((y % p.h) * SS) % p.H, int(x * SS) % p.W] ** 2.5 and len(xs) < count * (len(ys) and 1 or 1) * 99:
                xs.append(x), ys.append(y)
    k = max(1, len(xs) // max(1, count * len(tops)))
    if xs:
        p.lay(colour, p.runs('under', key, xs=xs[::k], top=ys[::k], length=long, width=wide, soft=soft) * strength, t)


def tank_wall() -> Paint:
    """The side of an oil tank: courses of plate two blocks high and four long, welded, once white; every course has its own shade, and
    the rain has hung brown and grey threads from the joints."""
    p = Paint(2 * N, N, 'tank')
    p.fill(tone('#a3a496'), .52)
    p.lift((p.cloud(100, 'broad', octaves=2) - .5) * .05)
    p.lift((p.cloud(26, 'mid', octaves=4, stretch=1.8) - .5) * .035)
    c = cells(p, 128, 64, 'plate', shift=.5)
    p.lift((c(1) - .5) * .035)
    p.lab[..., 2] += (c(2) - .5) * .008
    # each plate was rolled: a slow swell of light across it
    u = ((p.x + ((p.y // 64) % 2) * 64) % 128) / 128
    p.lift(np.sin((u + c(3) * .3) * 2 * np.pi) * .012)
    d, v = seams(p, 128, 64, .5)
    p.lay('#c0bfaf', step(p.cloud(80, 'chalk', octaves=3), .5, 1) * .3)
    # chalk washed down leaves the lower part of a course cleaner than under its joint
    p.lay(GRIME, step(v, 34 * (.3 + .7 * p.cloud(20, 'veil', octaves=3)), 0) * .3 * p.cloud(60, 'veilwhere', octaves=2), .7)
    _under(p, (1, 65, 129, 193), 'grey', 60, (18, 120), (1.0, 4.5), GRIME, .34, soft=.9)
    _under(p, (1, 65, 129, 193), 'thin', 60, (8, 70), (.6, 1.6), GRIME, .42)
    _under(p, (1, 65, 129, 193), 'rust', 9, (24, 120), (1.2, 7), RUST, .24, 60, soft=1.4, t=.75)
    _under(p, (1, 65, 129, 193), 'rust', 13, (14, 80), (.7, 2), RUST, .42, 60)
    n = p.cloud(15, 'weld', octaves=5, rough=.6)
    rusty(p, step(d, 5, 0) * step(p.cloud(70, 'weldwhere', octaves=3), .55, 1) * .85, .5, noise_=n)
    # a few places the coat has let go of the plate: what is left of it has a lip
    off = p.patches(.005, 22, 'scab', edge=.006, octaves=5)
    p.lay('#8a7055', p.patches(.02, 22, 'scab', edge=.03) * .3)
    p.lay(RUST, off * .7, .35 + p.cloud(4, 'scabt', octaves=3) * .35)
    p.lift(-np.clip(off - p.shift(off, .9, .9), 0, 1) * .06 + np.clip(p.shift(off, -.7, -.7) - off, 0, 1) * .05)
    return p


def tank_roof() -> Paint:
    """The roof's plates, lapped, silt lying in shallow pools of its own shape."""
    p = Paint(N, N, 'tank', 'roof')
    p.fill(tone('#97988a'), .5)
    p.lift((p.cloud(90, 'broad', octaves=3) - .5) * .07)
    c = cells(p, 128, 64, 'roof', shift=.5)
    p.lift((c(1) - .5) * .03)
    d, _ = seams(p, 128, 64, .5, 1.0)
    n = p.cloud(56, 'pool', octaves=4, rough=.45)
    for q, a in ((.62, .2), (.8, .22)):
        m = step(n, q, q + .02)
        p.lay(GRIME, m * a * .6 + m * step(n, q + .05, q + .01) * a, .8)
    p.lay('#585d43', step(n, .84, .95) * p.cloud(5, 'algae', octaves=3) * .5)
    rusty(p, step(d, 6, 0) * step(p.cloud(44, 'where', octaves=2), .4, .9), .6, 14)
    return p


@makes('tank_shell')
def tank_shell(k):
    k.cube('tank_shell', {'side': tank_wall(), 'up': tank_roof(), 'down': tank_roof()}, {'side': (2 * N, N), 'up': (N, N), 'down': (N, N)})


def reefer_side() -> Paint:
    """A cold store's sandwich panels: smooth sheet one and a half paces wide, shallow grooves pressed down it, a gasket in each joint.
    White once; now yellow where sun or smoke got at it, black where the damp sat in a joint, scuffed where boxes went by."""
    p = Paint(N, N, 'reefer')
    p.fill(tone('#b2b2a6'), .54)
    p.lift((p.cloud(90, 'broad', octaves=2) - .5) * .04)
    p.lift((p.cloud(18, 'mid', octaves=3, stretch=3) - .5) * .02)
    c = cells(p, 64, 256, 'panel')
    p.lift((c(1) - .5) * .035)
    p.lab[..., 2] += (c(2) - .3) * .006
    u = p.x % 64
    # shallow grooves, three to a panel
    for g in (16, 32, 48):
        p.lift(-step(np.abs(u - g), 1.3, .4) * .05 + step(np.abs(u - g - 1.6), .8, .1) * .035)
    j = np.minimum(u, 64 - u)
    p.lay('#4b4f4b', step(j, 1.1, .7) * .75)
    p.lift(step(np.abs(j - 1.6), .6, .1) * .05)
    # rivets either side of the joint, eight to a block's two
    at = [(x + dx, y) for x in range(0, Z, 64) for dx in (4.5, 59.5) for y in np.arange(8, Z, 32)]
    m = p.draw(lambda d, to: [d.ellipse([*to(x - .8, y - .8), *to(x + .8, y + .8)], fill=255) for x, y in at], .1)
    p.lift(np.clip(m - p.shift(m, .5, .5), 0, 1) * .08 - np.clip(p.shift(m, .5, .6) - m, 0, 1) * .12)
    g = p.rng('rivets')
    some = [q for q in at if g.random() < .3]
    p.lay(RUST, p.runs('rivet', xs=[q[0] for q in some], top=[q[1] + .6 for q in some], length=(4, 26), width=(.6, 1.5)) * .45, .5)
    # the damp: out of the joints, in soft black clouds
    mould = step(j, 9, 0) * .55 + p.cloud(16, 'mould', octaves=5, rough=.62, stretch=2.6) * .6 + p.cloud(80, 'mouldwhere', octaves=2) * .4
    p.lay('#565b4e', step(mould, .85, 1.4) * .62)
    p.lay(GRIME, p.runs('drip', count=34, xs=list((np.arange(34) % 4) * 64 + g.normal(0, 2.4, 34)), top=list(g.random(34) * Z), length=(20, 100), width=(.8, 4), soft=.8) * .34, .6)
    p.lay('#a59b7c', step(p.cloud(70, 'yellow', octaves=3), .5, 1) * .26)
    lines = [(g.random() * Z, g.random() * Z, g.uniform(8, 60), g.normal(0, .7)) for _ in range(16)]
    sc = p.draw(lambda d, to: [d.line([to(x, y), to(x + ln, y + dy)], fill=255, width=2) for x, y, ln, dy in lines], .2)
    p.lay('#575a56', sc * step(p.cloud(9, 'scuff', octaves=3, stretch=.3), .35, .8) * .5)
    for x, y, r in ((44, 60, 12), (170, 200, 15), (232, 110, 10)):
        dent(p, x, y, r, .05)
    return p


def reefer_top() -> Paint:
    p = Paint(4, 4, 'reefer', 'top')
    p.fill(tone('#a5a598'), .5)
    p.lift((p.cloud(50, 'broad', octaves=3) - .5) * .07)
    j = np.minimum(p.x % 64, 64 - p.x % 64)
    p.lay('#4b4f4b', step(j, 1.0, .6) * .7)
    p.lay(GRIME, step(j, 16, 0) * p.cloud(14, 'dirt', octaves=4) * .5, .7)
    p.lay(DUST, p.patches(.4, 30, 'dust', edge=.5) * .3, .4)
    return p


@makes('reefer_wall')
def reefer_wall(k):
    k.cube('reefer_wall', {'side': reefer_side(), 'up': reefer_top(), 'down': reefer_top()}, {'side': (N, N), 'up': (4, 4), 'down': (4, 4)})


HULL = '#878b7e'                        # deckhead grey, over red lead
LEAD = Tone('#3b2822', '#55392f', '#704c3f', '#8a6555', '#a5877a')


def hull_side() -> Paint:
    """A ship's side from within: strakes two blocks high, a frame at every second block and a stringer at every fourth course. The
    frames themselves are built on ({@link hull_plating}); here is what they have done to the plate: the weld along each foot,
    the lead showing where the paint has cracked over it, and the rust that sweat has carried down from the stringers."""
    p = Paint(N, N, 'hull')
    p.fill(tone(HULL), .5)
    p.lift((p.cloud(100, 'broad', octaves=2) - .5) * .06)
    p.lift((p.cloud(22, 'mid', octaves=4, stretch=1.6) - .5) * .035)
    c = cells(p, 128, 64, 'strake', shift=.5)
    p.lift((c(1) - .5) * .04)
    # the sea has pushed the plate in between the frames
    f = (p.x - 16 + 32) % 64 - 32                        # texels from the nearest frame
    p.lift(np.cos(f / 32 * np.pi) * .02 - np.sin(f / 32 * np.pi) * .012)
    row = (p.y // 64).astype(int)
    v = (p.y + 24) % 64
    u = (p.x + (row % 2) * 64 + 36) % 128
    dv, du = np.minimum(v, 64 - v), np.minimum(u, 128 - u)
    d = np.minimum(dv, du)
    m = step(d, 1.2, .5)
    p.lift(m * (.03 + np.sin(np.where(du < dv, p.y, p.x) * 3.1) * .022) - step(np.abs(d - 1.6), .7, .1) * .085)
    rows = [y for y in (72, 200)]                       # under the stringers
    dy = np.min([(p.y - y) % Z for y in rows], 0)
    af = np.abs(f)
    # condensation: a grey veil low between frames
    p.lay(GRIME, step(af, 4, 14) * p.cloud(40, 'veil', octaves=3) * .22, .7)
    n = p.cloud(15, 'rust', octaves=5, rough=.56)
    big = p.cloud(64, 'where', octaves=2)
    lead = step(af, 11, 1.5) * .55 + step(dv, 6, 0) * .4 + step(dy, 22, 0) * .5 + p.cloud(9, 'leadedge', octaves=4, rough=.65) * .45 + n * .3 + big * .4
    q = np.quantile(lead, .95)
    off = step(lead, q, q + .03)
    p.lay(LEAD, off * .7, .5 + (p.cloud(6, 'leadt', octaves=3) - .5) * .4)
    p.lift(-np.clip(off - p.shift(off, .9, .9), 0, 1) * .09 + np.clip(p.shift(off, -.7, -.7) - off, 0, 1) * .05)
    rusty(p, np.maximum(step(d, 6, 0) * .9, step(af, 6, 1)) * step(big, .3, .75), .5, noise_=p.cloud(13, 'scab', octaves=5))
    g = p.rng('weep')
    xs, tops = [], []
    for y in rows:
        for x in g.random(120) * Z:
            if g.random() < big[int(y * SS), int(x * SS)] ** 2 * .7:
                xs.append(x), tops.append(y)
    p.lay(RUST, p.runs('stringer', xs=xs, top=tops, length=(8, 70), width=(.8, 3.6), soft=.6) * .46, .5)
    _under(p, (40, 104, 168, 232), 'seam', 10, (10, 60), (.8, 2.6), RUST, .4, 36)
    p.lay(GRIME, p.runs('foot', xs=[16 + 64 * k + s * 3.5 for k in range(4) for s in (-1, 1)], length=(90, 180), width=(2, 5), soft=1) * .3, .5)
    return p


def deckhead() -> Paint:
    """Plate seen flat, from above or below: the same paint, sweat rings, nothing built on it."""
    p = Paint(4, 4, 'hull', 'flat')
    p.fill(tone(HULL), .46)
    p.lift((p.cloud(60, 'broad', octaves=3) - .5) * .07)
    d, _ = seams(p, 128, 64, .5)
    rusty(p, step(d, 9, 0), .55, 12)
    n = p.cloud(40, 'ring', octaves=3)
    p.lay(RUST, step(n, .72, .74) * (step(n, .82, .74) * .3 + .1), .6)
    return p


def clad(k, id: str, sheets: dict, laid: dict, s: Solid, frm: str = 'frame') -> None:
    """A full block painted with sheets, and what is built onto its sides: they show where nothing solid stands against them."""
    s.bake()
    B = f'{k.ns}:block/'
    m = s.models(B + f'{id}_{frm}')[0, 0, 0]
    k._png(f'textures/block/{id}_{frm}.png', s)
    tex = {'particle': B + id, 'all': B + f'{id}_{frm}'}
    for key, p in sheets.items():
        tex[key] = B + (id if key == 'side' else f'{id}_{key}')
        k.picture(f'textures/block/{id if key == "side" else f"{id}_{key}"}.png', p)
    pick = lambda f: '#' + (f if f in sheets else 'side')
    m['textures'], m['loader'], m['sheets'] = tex, 'apoc_fx:kit', {key: list(v) for key, v in laid.items()}
    m['elements'] = [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {f: {'texture': pick(f), 'cullface': f} for f in FULL}}] + m.get('elements', [])
    for part in m.get('parts', []):
        for f, joined in (part.get('when') or {}).items():
            if not joined and f in SIDE4:                               # against something solid it is not seen
                for el in part.get('elements', []):
                    for face in el['faces'].values():
                        face['cullface'] = f
    k.json(f'models/block/{id}.json', m)
    k.state(id, {'': id}, False)
    k.json(f'models/item/{id}.json', {'parent': B + id})


@makes('hull_plating')
def hull_plating(k):
    """Plates on frames: T-bars stand up every second block, a stringer runs along every fourth course, both in the round."""
    s = Solid('hull_plating', ground=False, along='y', dirt=.8)
    s.body((0, 0, 0), (16, 16, 16))
    c = f'coat:{HULL}'

    def edge(p):
        rusty(p, near(p, 5, 'we') * .6 + near(p, 4, 'ns') * .3, .5, 8)
    turn = {'north': lambda a, b: ((a[0], a[1], -b[2]), (b[0], b[1], -a[2])), 'south': lambda a, b: ((a[0], a[1], 16 + a[2]), (b[0], b[1], 16 + b[2])),
            'west': lambda a, b: ((-b[2], a[1], a[0]), (-a[2], b[1], b[0])), 'east': lambda a, b: ((16 + a[2], a[1], a[0]), (16 + b[2], b[1], b[0]))}
    for f in SIDE4:
        axis, odd = 'x' if f in ('north', 'south') else 'z', 1 if f in ('north', 'east') else 0
        ends = ('west', 'east') if axis == 'x' else ('north', 'south')
        back = {'north': 'south', 'south': 'north', 'west': 'east', 'east': 'west'}[f]
        with s.only(**{f: False}, every=(axis, 2, odd)):                # (across, up, out of the wall)
            s.box(*turn[f]((7.6, 0, 0), (8.4, 16, 1.7)), c, only=ends, on=edge)
            s.box(*turn[f]((6.7, 0, 1.7), (9.3, 16, 2.15)), c, skip=('up', 'down'), on=edge)
        with s.only(**{f: False}, every=('y', 4, 1)):
            s.box(*turn[f]((0, 12.6, 0), (16, 13.2, 1.25)), c, only=('up', 'down', f), on=edge)
            s.box(*turn[f]((0, 12.0, 1.25), (16, 13.21, 1.55)), c, only=('up', 'down', f, back), on=edge)
        for y, cap in ((0, 'down'), (16, 'up')):
            with s.only(**{f: False, cap: False}, every=(axis, 2, odd)):
                a, b = turn[f]((7.6, y, 0), (8.4, y, 1.7)), turn[f]((6.7, y, 1.7), (9.3, y, 2.15))
                s.box(*a, c, only=(cap,)), s.box(*b, c, only=(cap,))
    clad(k, 'hull_plating', {'side': hull_side(), 'up': deckhead(), 'down': deckhead()}, {'side': (N, N), 'up': (4, 4), 'down': (4, 4)}, s)
    k.show('hull_plating', *[('hull_plating', x, y, z) for x in range(6) for y in range(5) for z in range(4) if z == 3 or x == 5 or y == 0 and False])


DECK = Tone('#2a312d', '#3f4a43', '#59665c', '#768377', '#99a294')


def deck_top() -> Paint:
    """A deck of chequer plate, painted green and painted again; bare and bright along the way people went, rust where water lay."""
    p = Paint(N, N, 'deckplate')
    p.fill(DECK, .5)
    p.lift((p.cloud(90, 'broad', octaves=2) - .5) * .06)
    p.lift((p.cloud(20, 'mid', octaves=4) - .5) * .03)
    c = cells(p, 128, 64, 'sheet', shift=.5)
    p.lift((c(1) - .5) * .035)
    walk = step(p.cloud(80, 'walk', octaves=2), .45, .95)
    q = 8                                                               # a lug to every eight texels, set on them: four long, leaning by turns
    ix, iy, i, j = p.x // q, p.y // q, np.floor(p.x % q), np.floor(p.y % q)
    i = np.where((ix + iy) % 2 == 0, i, 7 - i)
    lug = ((i + j == 7) & (i >= 2) & (i <= 5)).astype(float)
    under = ((i + j == 8) & (i >= 3) & (i <= 5)) * 1.0
    plain = .45 + .55 * step(p.cloud(44, 'trodden', octaves=3), .2, .75)       # here worn down or full of dirt, there still sharp
    u, v = (p.x + ((p.y // 64) % 2) * 64) % 128, p.y % 64
    d = np.minimum(np.minimum(u, 128 - u), np.minimum(v, 64 - v))
    p.lay(STEEL, lug * walk * .3, .55)                                  # the paint is off the lugs there
    p.lift((lug * .055 - under * .06) * plain)
    p.lay(GRIME, (1 - lug) * .16 * (1 - walk), .3)
    p.lift(-step(d, .9, .35) * .15 + step(np.abs(d - 1.5), .7, .1) * .035)
    n = p.cloud(46, 'wet', octaves=5, rough=.52)
    m = step(n, .87, .97) * .55                                         # a broad stain, hardly a scab: one bold spot would tell where the sheet begins again
    p.lay('#7a6552', step(n, .66, .95) * .24 * (1 - lug * .5))
    p.lay(RUST, m * (.5 - .3 * lug), np.clip(.3 + (p.cloud(6, 'rt', octaves=3) - .5) * .5, 0, 1))
    p.lay('#6f5c4b', step(np.abs(n - .69), .012, .003) * .12)
    o = p.cloud(38, 'oil', octaves=3)
    p.lay(OIL, step(o, .8, 1) * (.2 - .1 * lug), .6)
    rusty(p, step(d, 7, 0) * step(p.cloud(50, 'seamwhere', octaves=2), .4, .9), .55, 11)
    return p


def deck_side() -> Paint:
    """A deck's edge: the plate itself, the girder under it that carries it, stiffened every two blocks."""
    p = Paint(N, 1, 'deckplate', 'side')
    p.fill(tone(HULL), .42)
    p.lift((p.cloud(60, 'broad', octaves=2) - .5) * .06)
    y = p.y
    p.lay(DECK, step(y, 3.2, 3.0), .6)
    p.lift(-step(np.abs(y - 3.6), .8, .2) * .16 + step(y, 1.0, .3) * .06)
    p.lift(step(np.abs(y - 27.4), .6, .2) * .09 - step(np.abs(y - 28.3), .7, .2) * .12 + step(y, 28, 28.6) * .03)
    st = np.abs((p.x - 16 + 32) % 64 - 32)
    k = step(y, 4, 5) * step(y, 27.6, 27)
    p.lift(k * (step(np.abs(st - 1.2), .5, .1) * -.06 + step(st, 1.2, .6) * .06))
    n = p.cloud(12, 'n', octaves=5)
    rusty(p, np.maximum(step(np.abs(y - 4), 6, 0) * .8, step(y, 24, 32) * .9), .5, noise_=n)
    p.lay(RUST, p.runs('r', count=30, top=4, length=(6, 24), width=(.8, 3)) * .45, .5)
    return p


@makes('deck_plate')
def deck_plate(k):
    k.cube('deck_plate', {'side': deck_side(), 'up': deck_top(), 'down': deckhead()}, {'side': (N, 1), 'up': (N, N), 'down': (4, 4)})


# --- Pipes --------------------------------------------------------------------------------------------------------------

PIPE = 'coat:#7a847d'
R, RF = 5.6, 7.3                        # a large pipe, its flange


def _pipe_coat(p: Paint) -> None:
    """Paint on a pipe: a light along one side, dust or damp along another, scuffs."""
    shine(p, .3, .22, .05)
    n = field(p, 'coat', 26, octaves=3)
    p.lift((n - .5) * .05)
    p.lay(GRIME, step(field(p, 'dirt', 14, octaves=4, stretch=3), .55, 1) * .3, .6)
    rusty(p, step(field(p, 'where', 30, octaves=2), .7, 1) * .5, .3, noise_=field(p, 'rust', 9, octaves=5))


def _flange_rim(p: Paint) -> None:
    """A flange's edge: bare, brown, a bolt's nut over each eighth of it."""
    n = field(p, 'rim', 22, octaves=4)
    p.lay(CHIP, step(n, .35, .8) * .6, .5 + (n - .5) * .4)
    p.lay(RUST, step(n, .72, .95) * .5, .5)


def _bolted(y0: float, y1: float, n: int = 8):
    """Between two flanges: the bolts' shanks, dark gasket behind."""
    def on(p):
        k = p.around / n
        p.lay('#1b1c1b', np.full_like(p.x, .8))
        p.lay(OLD, step(np.abs((p.x + k / 2) % k - k / 2), 1.5, 1.1), .6)
    return on


def _joint(s, axis, c, at, first=-1.35, sides=12, r=R, rf=RF, coat=PIPE) -> None:
    """Two flanges drawn together about {@code at}, a gap with bolts between."""
    s.cyl(axis, c, rf, at + first, at - .2, (coat, coat), sides=sides, caps=(True, False), on=_flange_rim, cap=ringed(.7, bolts_=8, at=.88, colour=GRIME))
    s.cyl(axis, c, rf, at + .2, at + 1.35, (coat, coat), sides=sides, caps=(False, True), on=_flange_rim, cap=ringed(.7, bolts_=8, at=.88, colour=GRIME))
    s.cyl(axis, c, rf - .9, at - .2, at + .2, 'old', sides=8, caps=(False, False), on=_bolted(0, 1), hollow=True)


@makes('pipe_large')
def pipe_large(k):
    """A pipe a man could not get his arms round. Flanged at every third block and at each end; now and then a coloured band says
    what was in it, and a strap where it was once patched."""
    s = Solid('pipe_large', along='y', ground=False)
    s.cyl('y', (8, 8), R, 0, 16, PIPE, sides=12, caps=(False, False), on=lambda p: (_pipe_coat(p), weep(p, (9, 40, 75, 96), 2.6, (6, 22), strength=.35)))
    with s.only(down=True, every=('y', 3, 0)):
        _joint(s, 'y', (8, 8), 0)
    for side, a, b in (('down', 0, 1.4), ('up', 14.6, 16)):
        with s.only(**{side: False}):
            for cap, lo, hi in (((True, False), a, (a + b) / 2), ((False, True), (a + b) / 2, b)):
                outer = (side == 'down') == cap[0]
                s.cyl('y', (8, 8), RF, lo, hi, PIPE, sides=12, caps=cap, on=_flange_rim, cap=ringed(.7, at=.86, colour='#121617' if outer else GRIME))
    with s.only(every=('y', 6, 1)):                                     # what was in it, and which way it went
        def band(p):
            p.lift((field(p, 'b', 20, octaves=2) - .5) * .06)
            x = (p.x - p.around / 24 + p.around / 8) % (p.around / 4) - p.around / 8       # in the middle of a flat, on every third
            arrow = step(np.abs(x), (p.y - 2.4) * .55 + .3, (p.y - 2.4) * .55 - .3) * step(p.y, 12.4, 12)      # only its head: with a stem it reads as a cross
            p.lay('#b9b6a4', arrow * .8 * step(field(p, 'worn', 7, octaves=3), .85, .7))
            rusty(p, near(p, 3, 'ns') * .6, .4, 7)
        s.cyl('y', (8, 8), R + .13, 4.5, 12.5, 'coat:#5f7a80', sides=12, caps=(False, False), on=band, hollow=True)
    with s.only(up=True, down=True, every=('y', 9, 5)):                 # a leak somebody stopped
        s.cyl('y', (8, 8), R + .35, 5, 10.4, 'old', sides=12, caps=(True, True), on=lambda p: (p.lift(-p.box(-9, 1.2, 999, 1.9, .2) * .12 - p.box(-9, p.h - 1.9, 999, p.h - 1.2, .2) * .12), [bolt(p, x, p.h / 2, 1.1, RUST) for x in (p.w * .5 - .5,)]) and None)
        s.box((13.2, 5.6, 7.1), (14.6, 9.8, 8.9), 'old', on={'north': lambda p: bolts(p, 1.2, r=.6), 'south': lambda p: bolts(p, 1.2, r=.6)})
    B = f'{k.ns}:block/pipe_large'
    k.solid('pipe_large', s)
    k.raw_state('pipe_large', {'variants': {'axis=x': {'model': B, 'x': 90, 'y': 90}, 'axis=y': {'model': B}, 'axis=z': {'model': B, 'x': 90}}})
    k.shape('pipe_large', [(2, 0, 2, 14, 16, 14)])
    k.item('pipe_large', s, 'pipe_large')
    k.show('pipe up', *[('pipe_large[axis=y]', 0, y, 0) for y in range(7)])
    k.show('pipe run', *[('pipe_large[axis=x]', x, 0, 0) for x in range(8)])


def _elbow_coat(p, i, j):
    p.lift((p.cloud(9, 'b', octaves=3) - .5) * .06)
    p.lift(math.sin(j * math.pi / 6 + .6) * .025)


@makes('pipe_large_elbow')
def pipe_large_elbow(k):
    """Comes up from below and leaves by the front; made of cut lengths, as large bends are, with a weld at each cut."""
    s = Solid('pipe_large_elbow', ground=False)

    def coat(p, i, j):
        _elbow_coat(p, i, j)
        near_, n = np.minimum(p.y, p.h - p.y), p.cloud(9, 'cut', i, j, octaves=3)          # how far from a weld
        p.lift(-step(near_, 1.1, .7) * .035)
        p.lay(RUST, step(near_, 3, .6) * step(n, .5, .95) * .4, .5)
    s.bend((8, 0, 0), (8, 0, 8), (8, 8, 0), R, PIPE, 4, 12, coat)
    s.body((4.4, 0, 5), (11.6, 6, 10.6)), s.body((4.4, 5, 0), (11.6, 10.6, 6))
    s.cyl('y', (8, 8), RF, 0, 1.4, PIPE, sides=12, on=_flange_rim, cap=ringed(.7, at=.86))
    s.cyl('z', (8, 8), RF, 0, 1.4, PIPE, sides=12, on=_flange_rim, cap=ringed(.7, at=.86))
    k.prop('pipe_large_elbow', s, shape=[(1, 0, 1, 15, 15, 15)])
    k.show('pipe bends', *[('pipe_large[axis=y]', 0, 0, 0), ('pipe_large[axis=y]', 0, 1, 0), ('pipe_large_elbow[facing=north]', 0, 2, 0), ('pipe_large[axis=z]', 0, 2, -1), ('pipe_large[axis=z]', 0, 2, -2)])


@makes('pipe_valve')
def pipe_valve(k):
    """A gate valve in a level run of the large pipe: its bonnet and wheel come out at the front, where a hand can reach."""
    s = Solid('pipe_valve', ground=False)
    b = 'coat:#5c6b69'
    for a, c, caps in ((0, 1.5, (True, True)), (14.5, 16, (True, True))):
        s.cyl('x', (8, 8), RF, a, c, b, sides=12, caps=caps, on=_flange_rim, cap=ringed(.7, at=.86))

    def belly(p):
        shine(p, .3, .22, .05)
        p.lift(p.box(p.w * -9, p.h / 2 - 1.2, p.w * 99, p.h / 2 + 1.2, .4) * .05)
        rusty(p, near(p, 3, 'ns') * .6, .3, noise_=field(p, 'belly', 12, octaves=4))
    s.cyl('x', (8, 8), R - .2, 1.5, 5.0, b, sides=10, r2=6.7, caps=(False, False), on=_pipe_coat)
    s.cyl('x', (8, 8), 6.7, 5.0, 11.0, b, sides=10, caps=(False, False), on=belly)
    s.cyl('x', (8, 8), 6.7, 11.0, 14.5, b, sides=10, r2=R - .2, caps=(False, False), on=_pipe_coat)
    # the bonnet
    s.cyl('z', (8, 8), 4.6, -.9, 3.4, b, sides=8, caps=(True, False), on=lambda p: (_flange_rim(p), p.lift(-step(np.abs(p.y - p.h * .5), .8, .3) * .2)), cap=ringed(.55, bolts_=8, at=.8, colour=GRIME))
    s.cyl('z', (8, 8), 2.1, -3.0, -.9, b, sides=6, r2=2.9, caps=(True, False), cap=lambda p: rusty(p, near(p, 6), .5))
    s.cyl('z', (8, 8), .55, -5.4, -3.0, 'zinc', sides=4, caps=(True, False))
    handwheel(s, 'z', (8, 8, -4.6), 5.2, thick=.5, n=10)
    s.box((9.4, 10.4, -3.0), (12.6, 12.2, -2.86), 'zinc', on={'north': lambda p: plate(p, .4, .4, p.w - .4, p.h - .4)}, turn=('z', 22.5, (9.4, 12, -3)))
    s.tube([(8.6, 9, -3.6), (9.6, 10.6, -3.4), (9.9, 11.7, -3.05)], .12, 'zinc', sides=3)
    k.prop('pipe_valve', s, shape=[(0, 1, 1, 16, 15, 15), (4, 4, -4, 12, 12, 1)])
    k.show('valve in its run', *[('pipe_large[axis=x]', x, 0, 0) for x in (0, 1, 3, 4)], ('pipe_valve[facing=north]', 2, 0, 0))


# --- What moves things --------------------------------------------------------------------------------------------------


@makes('conveyor_belt')
def conveyor_belt(k):
    """A belt on rollers between two channels, on legs at every second block, a drum at each end. Where it stopped the belt sags
    between the rollers; at every seventh block the drive hangs under it, and in one place the belt has torn."""
    s = Solid('conveyor_belt', along='x', wear=.45)
    f = 'coat:#7e8a86'

    def rubber(p):
        c = np.abs(p.y - p.h / 2) / (p.h / 2)
        p.lift(step(c, .7, .1) * .035 * (.4 + p.cloud(9, 'worn', octaves=3, stretch=.3)))
        p.lift(-np.cos(p.x / p.w * 4 * np.pi) * .012)
        g = p.rng('scuff')
        for _ in range(3):
            y = 2 + g.random() * (p.h - 4)
            p.lift(p.box(-9, y - .35, 99, y + .35, .4) * step(p.cloud(12, 'sc', y, octaves=2, stretch=.4), .4, .8) * .05)
        p.lay(DUST, near(p, 4, 'ns') * .3, .4)

    def web(p):                                                         # in the channel's shade, the rollers' spindles in it
        p.lift(-p.box(-9, -9, 99, 1.4, .3) * .1), p.lift(-.03)
        for x in (8, 24): bolt(p, x, p.h * .5, 1.2, ZINC)
        weep(p, (8.6, 24.4), p.h * .5 + 1.2, (2, 3), strength=.5)
        rusty(p, near(p, 2, 's') * .7, .35, 14)
    s.box((0, 10.2, 2.6), (16, 11, 13.4), 'belt', only=('up', 'down'), on={'up': rubber})
    for z0, z1 in ((1.2, 2.4), (13.6, 14.8)):
        w0, w1 = (z1 - .4, z1) if z0 < 8 else (z0, z0 + .4)              # a channel, its flanges outward
        s.box((0, 8.8, w0), (16, 11.1, w1), f, skip=('west', 'east', 'up', 'down'), on={'north' if z0 < 8 else 'south': web})
        s.box((0, 11.1, z0), (16, 11.7, z1), f, skip=('west', 'east'), on={'up': lambda p: bared(p, np.full_like(p.x, .42), STEEL, cell=16, strength=.6)})
        s.box((0, 8.2, z0), (16, 8.8, z1), f, skip=('west', 'east'), on={'up': lambda p: p.lay(DUST, np.full_like(p.x, .3), .5)})
        for side, x in (('west', (-.9, 0)), ('east', (16, 16.9))):      # the end of the frame carries the drum
            with s.only(**{side: False}):
                s.box((x[0], 8.0, z0), (x[1], 11.4, z1), f, skip=('east' if side == 'west' else 'west',), on={'north': lambda p: bolts(p, 1.2, r=.6)})
    for x in (4, 12):
        s.cyl('z', (x, 9.2), .95, 2.4, 13.6, 'zinc', sides=6, caps=(False, False), hollow=True)
    s.box((0, 8.05, 3), (16, 8.3, 13), 'belt', only=('up', 'down'), hollow=True)        # it goes back underneath
    for side, x in (('west', .1), ('east', 15.9)):
        with s.only(**{side: False}):
            s.cyl('z', (x, 9.5), 1.5, 2.6, 13.4, 'belt', sides=10, caps=(False, False))
            s.cyl('z', (x, 9.5), .8, .7, 15.3, 'old', sides=6)
    with s.only(every=('x', 2, 0)):
        for z in (1.5, 12.9):
            s.box((7.2, 1, z), (8.8, 8.2, z + 1.6), f, skip=('up', 'down'), on={'side': lambda p: rusty(p, step(p.y, p.h * .7, p.h) + near(p, 2, 'n') * .4, .5)})
            s.box((6.2, 0, z - .5), (9.8, .9, z + 2.1), 'old', skip=('down',), on={'up': lambda p: (bolt(p, 1.4, p.h / 2, .8), bolt(p, p.w - 1.4, p.h / 2, .8))})
        s.box((7.5, 3.4, 3.1), (8.5, 4.6, 12.9), f, skip=('north', 'south'))
    with s.only(every=('x', 7, 3)):
        s.cyl('z', (8, 5.2), 2.1, 3.4, 9.8, f'coat:{BLUE}', sides=8, on=lambda p: p.lift(-p.every(2.2, .9, 'y') * .1), cap=lambda p: (vent(p, 2, 2, p.w - 2, p.h - 2, 2), rusty(p, near(p, 4), .5)))
        s.box((6.2, 3.6, 9.8), (9.8, 7.6, 12.6), f'coat:{BLUE}', on={'side': lambda p: bolts(p, 1.4, r=.7)})
        s.tube([(10, 5.6, 6), (12.6, 4.8, 5.6), (14.2, 6.6, 3.4), (14.4, 8.4, 2.6)], .28, 'rubber', sides=4)
        s.box((9.6, 4.6, 5), (10.9, 6.4, 7), 'iron')
    with s.only(west=True, east=True, every=('x', 9, 5)):
        s.quad([(5, 13.6, 4), (6.4, 11.06, 4), (6.4, 11.06, 8.6), (4.6, 12.8, 9)], 'belt', both=True, on=lambda p: p.lift(-.03))
        s.quad([(6.4, 11.05, 3.4), (6.4, 11.05, 9.4), (9.6, 11.05, 8.8), (9.2, 11.05, 4.2)], 'dark')
    k.states('conveyor_belt', {'variant=0': s, 'variant=1': _belt_corner(rubber, web, f)}, models={'variant=0': 'conveyor_belt', 'variant=1': 'conveyor_belt_corner'}, shape={
        '': [(0, 7, 1, 16, 12, 15), (5, 0, 1, 11, 7, 15)], 'variant=1': [(1, 7, 0, 16, 12, 15), (1, 0, 4, 4, 7, 7), (9, 0, 12, 13, 7, 15), (13, 0, 0, 16, 7, 3)]})
    k.show('conveyor', *[('conveyor_belt[facing=north,variant=0]', x, 0, 0) for x in range(8)])
    k.show('conveyor turns', *[('conveyor_belt[facing=north,variant=0]', x, 0, 3) for x in range(4)], ('conveyor_belt[facing=west,variant=1]', 4, 0, 3), *[('conveyor_belt[facing=east,variant=0]', 4, 0, z) for z in range(3)])


def _belt_corner(rubber, web, f: str) -> Solid:
    """Where the belt turns: a quarter of a ring of it between two bent channels. It is open to its front and to the right of that (north
    and east), so its middle is that corner of the block; a roller at either end takes over from the straight one."""
    s = Solid('conveyor_belt_corner', wear=.45)
    n, turn = 6, [math.radians(90 * i / 6) for i in range(7)]
    at = lambda r, a, y: (16 - r * math.cos(a), y, r * math.sin(a))      # a: 0 at the front, 90 at the right
    pic = Paint(16 / 16, 10.8 / 16, 'belt corner', wrap=False)            # the belt as one piece: along it, and from its inner edge to its outer
    pic.lab[:] = own('belt').paint().crop(7, 5, pic.w, pic.h).lab
    c = np.abs(pic.y - pic.h / 2) / (pic.h / 2)
    pic.lift(step(c, .7, .1) * .035 * (.4 + pic.cloud(9, 'worn', octaves=3, stretch=.3)))
    pic.lift(pic.box(3, 14.6, pic.w - 3, 15.3, .4) * step(pic.cloud(12, 'sc', octaves=2, stretch=.4), .4, .8) * .05)
    pic.lay(DUST, near(pic, 4, 'ns') * .3, .4)

    calm = pic.lab[..., :3].mean((0, 1))                                # near its inner edge, where all is drawn together, and at both ends it is plain
    still = np.maximum(step(pic.y, 9, 3), step(np.minimum(pic.x, pic.w - pic.x), 4, 1))[..., None]
    pic.lab[..., :3] = pic.lab[..., :3] * (1 - still * .85) + calm * still * .85

    def along(p):                                                       # each of its wedges takes its own piece of that, bent
        o, ex, ez = (np.array(p.at(*v)) for v in ((0, 11, 0), (1, 11, 0), (0, 11, 1)))
        inv = np.linalg.inv(np.stack([ex - o, ez - o], 1))
        x, z = (inv[k, 0] * (p.x - o[0]) + inv[k, 1] * (p.y - o[1]) for k in (0, 1))
        u, v = np.arctan2(z, 16 - x) / (math.pi / 2) * pic.w, (np.hypot(16 - x, z) - 2.6) * 2
        p.lab = pic.lab[np.clip((v * SS).astype(int), 0, pic.H - 1), np.clip((u * SS).astype(int), 0, pic.W - 1)].copy()
    under = [math.radians(10 + 70 * i / 6) for i in range(7)]            # it goes back underneath from roller to roller
    for (p0, p1), (q0, q1) in zip(zip(turn, turn[1:]), zip(under, under[1:])):
        for y, up, p0, p1 in ((11.0, 1, p0, p1), (8.05, -1, q0, q1)): s.flat([at(2.35, p0, y), at(2.35, p1, y), at(13.65, p1, y), at(13.65, p0, y)], (0, up, 0), 'belt', on=along if up > 0 else None, name=f'belt {p0:.2f}')
    for i, (p0, p1) in enumerate(zip(turn, turn[1:])):
        for r0, r1, out in ((1.2, 2.4, 0), (13.6, 14.8, 1)):            # the channels: a web, a lip above and below
            for y0, y1, lo, hi in ((8.8, 11.1, r0 + (.8 if not out else 0), r1 - (.8 if out else 0)), (11.1, 11.7, r0, r1), (8.2, 8.8, r0, r1)):
                for r_, way in ((lo, -1), (hi, 1)):
                    m = (p0 + p1) / 2
                    q = [at(r_, p0, y1), at(r_, p0, y0), at(r_, p1, y0), at(r_, p1, y1)]
                    s.flat(q, (-way * math.cos(m), 0, way * math.sin(m)), f, on=(lambda p, i=i: (p.lay('#39403a', .86, of='paint'), p.lift((p.cloud(9, 'web', octaves=2) - .5) * .05), p.lift(-p.box(-9, -9, 99, 1.4, .3) * .06), (bolt(p, p.w / 2, p.h * .5, .9, '#70756f'), weep(p, (p.w / 2 + .6,), p.h * .5 + 1.2, (2, 3), strength=.5)) if i % 2 else None, rusty(p, near(p, 2, 's') * .7, .35, 14))) if y0 == 8.8 else None, name=f'lip {r_} {i}')
                if y1 - y0 < 1:
                    for y, up in ((y0, -1), (y1, 1)): s.flat([at(lo, p0, y), at(lo, p1, y), at(hi, p1, y), at(hi, p0, y)], (0, up, 0), f, on=(lambda p: bared(p, np.full_like(p.x, .42), STEEL, cell=16, strength=.6)) if y > 11.5 else None, name=f'flange {lo} {i} {y}')
    for r0, r1 in ((1.2, 2.4), (13.6, 14.8)):                           # and what closes them at both ends, where the straight ones do not go on
        for y0, y1, lo, hi in ((8.2, 8.8, r0, r1), (8.8, 11.1, r0 + (.8 if r0 < 8 else 0), r1 - (.8 if r0 > 8 else 0)), (11.1, 11.7, r0, r1)):
            s.flat([(16 - lo, y0, .02), (16 - hi, y0, .02), (16 - hi, y1, .02), (16 - lo, y1, .02)], (0, 0, -1), f, name=f'end n {lo} {y0}'), s.flat([(15.98, y0, lo), (15.98, y0, hi), (15.98, y1, hi), (15.98, y1, lo)], (1, 0, 0), f, name=f'end e {lo} {y0}')
    s.cyl('x', (9.5, 1.35), 1.45, 2.4, 13.6, 'belt', sides=10, caps=(False, False)), s.cyl('z', (14.65, 9.5), 1.45, 2.4, 13.6, 'belt', sides=10, caps=(False, False))      # a roller at each end
    for a in (22, 45, 68):
        with s.turned(('y', a, (16, 0, 0))): s.cyl('x', (9.2, 0), .95, 2.4, 13.6, 'zinc', sides=6, caps=(False, False), hollow=True)
    for x, z in ((2.7, 5.1), (10.9, 13.3)):                             # legs under the outer channel, one within
        s.box((x - .8, 1, z - .8), (x + .8, 8.3, z + .8), f, skip=('down',), on={'side': lambda p: rusty(p, step(p.y, p.h * .7, p.h) + near(p, 2, 'n') * .4, .5)}), s.box((x - 1.6, 0, z - 1.6), (x + 1.6, .9, z + 1.6), 'old', skip=('down',), on={'up': lambda p: bolts(p, 1.2, r=.7)})
    s.box((13.4, 1, 1.0), (14.8, 8.3, 2.4), f, skip=('down',)), s.box((12.8, 0, .4), (15.4, .9, 3.0), 'old', skip=('down',))
    return s


@makes('chain_hoist')
def chain_hoist(k):
    """An electric hoist hung from a beam: motor, drum case, the chain's box, the hook a good way down, a pendant to work it by."""
    s = Solid('chain_hoist', ground=False)
    y = f'coat:{YELLOW}'
    # the trolley's two plates and their wheels
    for z in (5.0, 10.2):
        s.box((5.4, 11.8, z), (10.6, 16, z + .8), 'steel', skip=('up',), on={'side': lambda p: (bolts(p, 1.5, r=.8), rusty(p, near(p, 4, 'n'), .5))})
        for x in (6.6, 9.4):
            s.cyl('z', (x, 14.8), 1.05, z + (.8 if z < 8 else -.9), z + (1.7 if z < 8 else 0), 'zinc', sides=8)
    s.cyl('z', (8, 12.7), .5, 5.8, 10.2, 'old', sides=6, caps=(False, False))
    s.box((7.2, 10.6, 7.2), (8.8, 12.6, 8.8), 'old')

    def case(p):
        bolts(p, 1.8, r=.8)
        seam(p, 0, p.h * .3, p.w, p.h * .3, .7, .1)
        rusty(p, near(p, 5, 's') * .8, .5)
        weep(p, (4, p.w - 4), 3, (4, 10), strength=.4)

    def front(p):
        case(p)
        plate(p, 2.4, 4.6, p.w - 2.4, p.h - 2.4)
    s.box((5, 5.4, 5.2), (11, 10.6, 10.8), y, on={'north': front, 'side': case, 'up': lambda p: p.lay(DUST, np.full_like(p.x, .25), .4)})
    s.cyl('x', (8, 8), 2.5, 11, 15.2, 'coat:#555c5b', sides=8, on=lambda p: p.lift(-p.every(2.4, 1, 'y', 1) * .11), caps=(False, True), cap=lambda p: (vent(p, 2.4, 2.4, p.w - 2.4, p.h - 2.4, 2), rusty(p, near(p, 3), .5)))
    s.cyl('x', (8, 8), 2.3, 2.2, 5, y, sides=8, caps=(True, False), cap=lambda p: (bolts(p, 2, r=.7), p.lift(p.disc(p.w / 2, p.h / 2, 2.4) * .05)))
    # chain: one leg into its box, one down to the hook
    s.box((5.6, 1.4, 8.8), (8.4, 5.4, 11.6), 'cloth:#4c4f4a', skip=('up',), on={'side': lambda p: (seam(p, 0, 2, p.w, 2, .8, .1), p.lift(-step(p.y, p.h - 3, p.h) * .06))})
    chain(s, 7.4, 7.6, -9.4, 5.4)
    chain(s, 9.0, 7.6, -9.4, 5.4)
    s.box((6.6, -11.6, 6.6), (9.8, -9.2, 8.6), y, on={'side': lambda p: (stripes(p, .8, 1, p.w - .8, p.h - 1, 'yellow', 'dark', 5), rusty(p, near(p, 3), .5))})
    hook = [(8.2, -11.6, 7.6), (8.2, -12.6, 7.6), (9.6, -13.4, 7.6), (9.8, -14.6, 7.6), (8.6, -15.6, 7.6), (7.2, -15.2, 7.6), (6.7, -14.2, 7.6)]
    s.tube(hook, .5, 'old', sides=5)
    s.box((8.05, -13.9, 7.35), (8.35, -12.6, 7.85), 'zinc', turn=('z', 22.5, (8.2, -12.6, 7.6)))
    # the pendant
    s.tube([(12, 5.8, 6.6), (12.6, 2, 5.8), (12.3, -4, 5.6), (12.4, -6.4, 5.6)], .25, 'rubber', sides=4, ends=False)
    s.box((11.5, -10.4, 4.9), (13.3, -6.4, 6.3), y, on={'north': lambda p: ([p.lay(c, p.box(1, v - 1, p.w - 1, v + .8, .3), .4) for v, c in ((2.4, '#7d463b'), (4.8, '#3c4141'), (7, '#3c4141'))], p.lift(p.box(1, 1.4, p.w - 1, 1.9, .2) * .1)) and None})
    k.prop('chain_hoist', s, shape=[(3, 5, 5, 15, 16, 11), (6, -16, 6, 10, 5, 9)])


@makes('buffer_stop')
def buffer_stop(k):
    """Where the rails end: two old rails bent up and braced from behind, a baulk across them that was striped once. Side by side it
    is one long baulk; the bent rails stand where a track's own two lie."""
    s = Solid('buffer_stop', along='x')
    rail = 'old'

    def bent(x):
        """A rail coming in from the front along the ground, bent up; its brace goes back down."""
        s.box((x - 1.2, 1.7, -.4), (x + 1.2, 2.7, 6.4), rail, skip=('down',), on={'up': lambda p: p.lay(STEEL, step(np.abs(p.x - p.w / 2), 2, 1) * .5, .7)})
        s.box((x - .5, 0, -.4), (x + .5, 1.7, 14.6), rail, skip=('down',))
        s.box((x - 1.12, 1.6, 5.5), (x + 1.12, 14.4, 6.3), rail)
        s.box((x - .45, 1.7, 6.3), (x + .45, 14.1, 8.0), rail, skip=('north', 'down'))
        with s.turned(('x', -33, (x, 0, 15.2))):
            s.box((x - .8, .4, 14.2), (x + .8, 11.2, 15.8), rail, skip=('down',))
        s.box((x - 2.2, 0, 12.8), (x + 2.2, .8, 16), rail, skip=('down',), on={'up': lambda p: bolts(p, 1.6, r=.9)})
    bent(0)
    with s.only(east=False):
        bent(16)

    def baulk(p):
        stripes(p, 0, 0, p.w, p.h, '#9c8a5e', '#454844', 16, 1.0, .4)
        p.lift(-np.maximum.reduce([p.crack(x, y, 14, 4, x, width=.6, wander=.1, fork=.05) for x, y in ((3, 3.4), (16, 8), (26, 12))]) * .14)
        p.lay('#7b6d58', near(p, 3, 'ns') * p.cloud(5, 'edge', octaves=3) * .8, .5)
        p.lay(GRIME, step(p.y, p.h * .6, p.h) * .3, .6)
    b = {'side': 'timber:#8a7a62', 'all': 'timber:#8a7a62'}
    s.box((0, 8.4, 1.4), (16, 13.6, 5.4), b, skip=('west', 'east'), on={'north': baulk, 'up': lambda p: (p.lay('#5b6547', p.patches(.3, 12, 'moss', edge=.3) * .5, .5))})
    grain = lambda p: (p.fill(Tone('#4a3d30', '#6c5b47', '#8a765c'), .5), [p.lift(-step(np.abs(np.hypot(p.x - p.w * .4, p.y - p.h * 1.3) - r), .7, .2) * .07) for r in np.arange(2, 20, 2.2)], p.lift((p.cloud(5, 'g', octaves=3) - .5) * .1)) and None
    for side, a, e in (('west', -4, 0), ('east', 16, 20)):
        with s.only(**{side: False}):
            s.box((a, 8.4, 1.4), (e, 13.6, 5.4), b, skip=('east' if side == 'west' else 'west',), on={'north': baulk, side: grain})
    for y in (10, 12):
        s.cyl('z', (0, y), .75, .95, 1.4, 'old', sides=6, caps=(True, False))
    with s.only(east=False):
        for y in (10, 12):
            s.cyl('z', (16, y), .75, .95, 1.4, 'old', sides=6, caps=(True, False))
    k.prop('buffer_stop', s, shape=[(-4, 7, 1, 20, 14, 8), (-1, 0, 1, 17, 7, 16)])
    k.show('buffer stops', *[('buffer_stop[facing=north]', x, 0, 0) for x in range(3)])


@makes('sump_pump')
def sump_pump(k):
    """Stands in the lowest place of a cellar: a motor on end over its pump, the pipe that goes up from it, a float to start it."""
    s = Solid('sump_pump')
    b = f'coat:{BLUE}'

    def bed(p):
        p.lay(OIL, step(p.cloud(12, 'wet', octaves=3), .4, .9) * .5, .6)
        for x, y in ((3, 3), (p.w - 3, 3), (3, p.h - 3), (p.w - 3, p.h - 3)):
            bolt(p, x, y, 1.1, OLD)
    s.box((1.6, 0, 2), (14.4, 1, 14), 'old', skip=('down',), on={'up': bed})
    c = (6.6, 8.4)
    foot = lambda p: rusty(p, step(p.y, p.h * .3, p.h) * .9, .55, noise_=field(p, 'foot', 11, octaves=4))
    s.cyl('y', c, 4.9, 1, 2.0, b, sides=8, on=foot, caps=(False, True), keep=True, cap=lambda p: bolts(p, p.w * .16, r=.9))
    s.cyl('y', c, 4.3, 2.0, 5.2, b, sides=8, on=foot, caps=(False, False))
    s.cyl('y', c, 4.3, 5.2, 6.0, b, sides=8, r2=3.4, caps=(False, False))
    s.cyl('y', c, 4.0, 6.0, 6.9, b, sides=8, keep=True, on=_flange_rim, cap=lambda p: bolts(p, p.w * .16, r=.8))
    fins = lambda p: (p.lift(-p.every(p.w / 2, 1.0, 'x', p.w / 4) * .15), p.lift(p.every(p.w / 2, .6, 'x', p.w / 4 + .9) * .05), weep(p, (12, 40, 70), 1, (4, 14), strength=.35))
    s.cyl('y', c, 3.3, 6.9, 12.8, b, sides=8, on=fins, caps=(False, False))
    s.cyl('y', c, 3.7, 12.8, 14.8, b, sides=8, r2=3.1, cap=lambda p: (p.lift(-p.disc(p.w / 2, p.h / 2, p.w * .32, .4) * .05), rusty(p, p.disc(p.w / 2, p.h / 2, p.w * .5, 4) * .8, .45), bolt(p, p.w / 2, p.h / 2, 1.3)))
    s.tube([(5.0, 14.4, 8.4), (5.0, 16.1, 8.4), (8.2, 16.1, 8.4), (8.2, 14.4, 8.4)], .35, 'old', sides=4, ends=False)
    s.box((5.0, 8.4, 3.4), (8.2, 11.6, 5.3), b, on={'north': lambda p: (bolts(p, 1.1, r=.6), panel(p, 2, 2, p.w - 2, p.h - 2, None, .05))})      # its terminal box
    # out of the pump, round and up
    s.cyl('x', (3.5, 8.4), 2.3, 10.6, 11.7, b, sides=6, caps=(False, True), cap=lambda p: bolts(p, p.w * .2, r=.7))
    s.cyl('x', (3.5, 8.4), 1.7, 11.7, 14.9, 'old', sides=6, caps=(False, True), cap=lambda p: bolt(p, p.w / 2, p.h / 2, 1.2, ZINC))      # a tee, its foot stopped with a plug
    s.cyl('y', (13.3, 8.4), 1.35, 3.6, 16, 'zinc', sides=6, caps=(False, True), cap=ringed(.7, bolts_=0), on=lambda p: weep(p, (6,), 9, (5, 12), strength=.4))
    s.cyl('y', (13.3, 8.4), 2.2, 7.2, 8.6, 'old', sides=8, on=lambda p: p.lift(-step(np.abs(p.y - p.h / 2), .7, .2) * .16), cap=lambda p: bolts(p, p.w * .2, r=.7))
    s.box((11.9, 10, 7), (14.7, 12, 9.8), 'brass', on={'side': lambda p: p.lay(VERDIGRIS, p.patches(.4, 7, 'v', edge=.3) * .4, .5)})
    s.cyl('z', (13.3, 11), .4, 5.2, 7, 'zinc', sides=5)
    s.box((12.8, 9.4, 4.9), (13.8, 12.6, 5.3), f'coat:{HAND}')
    # the float on its cable
    s.tube([(6.6, 9.4, 3.5), (5.4, 6.8, 2.3), (3.2, 4.2, 2.0), (2.2, 2.6, 2.6)], .22, 'rubber', sides=4, ends=False)
    with s.turned(('z', 24, (2.4, 2, 2.6)), ('y', 20, (2.4, 0, 2.6))):
        s.box((1.4, 1.2, 1.9), (3.6, 3.2, 3.4), 'coat:#a07a48')
    k.prop('sump_pump', s, shape=[(1, 0, 2, 15, 7, 14), (3, 7, 4, 15, 16, 12)])


# --- Electricity --------------------------------------------------------------------------------------------------------


@makes('transformer_unit')
def transformer_unit(k):
    """An oil transformer: the tank between two banks of fins, three porcelain bushings on its lid and one of them snapped, the oil
    drum along the back. The oil has long since found its way down the front."""
    s = Solid('transformer_unit', even=True)
    c = 'coat:#747f76'
    for z in (3.2, 10.2):
        s.box((3, 0, z), (29, 2.4, z + 2.4), 'old', skip=('down',), on={'up': lambda p: rusty(p, np.ones_like(p.x) * .5, .5)})

    def tank(p):
        rusty(p, near(p, 7, 's') * .9, .55, 12)
        p.lift(-p.box(-9, 0, 99, 2, .3) * .06)
        for x in (4, p.w - 4):
            p.lift(p.box(x - 1.2, 2, x + 1.2, p.h, .3) * .04 - p.box(x + 1.2, 2, x + 2.1, p.h, .3) * .08)

    def front(p):
        tank(p)
        m = p.runs('oil', xs=(20, 23, 25.5), top=0, length=(26, 36), width=(2.4, 6), soft=.8)
        p.lay(OIL, m * .8, .55)
        plate(p, 7, 5, 16, 12, lines=3)
        warn(p, p.w - 8, 10, 4.4)
        bolts(p, 1.6, 8, .7, OLD, (0, 0, p.w, 3.4))
    s.box((8.6, 2.4, 3.6), (23.4, 18, 12.4), c, skip=('up', 'down'), on={'north': front, 'side': tank})
    s.box((7.8, 18, 2.8), (24.2, 19.4, 13.2), c, on={'up': lambda p: (bolts(p, 1.6, 7, .9, OLD), p.lay(OIL, step(p.cloud(12, 'o', octaves=3), .55, .85) * .5, .5), p.lay(DUST, np.full_like(p.x, .15), .3)), 'side': lambda p: p.lift(-step(np.abs(p.y - 1.4), .5, .1) * .14)})
    # the fins
    for x0, x1, inn in ((1.2, 7.4, 'east'), (24.6, 30.8, 'west')):
        for i, z in enumerate((2.0, 4.6, 7.2, 9.8, 12.4)):
            bent = i == 0 and x0 < 9
            with s.turned(('y', -7 if bent else 0, (x1, 0, z))):
                s.box((x0, 4, z), (x1, 16.6, z + .9), c, skip=('down',), on={'side': lambda p: (rusty(p, near(p, 5, 's') * .9 + near(p, 2, 'n') * .4, .55, 9), p.lift(-p.box(2, 2, p.w - 2, p.h - 2, .4) * .02)), 'north': lambda p: (rusty(p, near(p, 6, 's') * .9, .6, 9), [p.lift(p.every(4, 1.1, 'x', 2) * .035)])})
        s.box(((x0 + x1) / 2 - .9, 14.2, 2.9), ((x0 + x1) / 2 + .9, 16, 12.6), 'coat:#6a746c', only=('up',), hollow=True)
        for y in (5.2, 15.4):
            a, b = (7.4, 8.6) if inn == 'east' else (23.4, 24.6)
            s.box((a - .2, y - .9, 7), (b + .2, y + .9, 8.8), c, skip=('west', 'east', 'south'))
    # the bushings
    shed = lambda p: (p.lift(step(p.y, p.h * .5, p.h) * -.08), p.lift(step(np.abs((p.x / p.around * 8) % 8 - 2.4), 1, .2) * .14))
    for i, x in enumerate((11.4, 16, 20.6)):
        s.cyl('y', (x, 6.4), 1.7, 19.4, 20.2, 'old', sides=6, caps=(False, True))
        if i == 2:                                                      # snapped: a stump, its lead hanging out
            s.cyl('y', (x, 6.4), 1.9, 20.2, 21.8, 'porcelain', sides=6, r2=1.2, caps=(False, True), keep=True, on=shed)
            s.cyl('y', (x, 6.4), 1.0, 21.8, 22.6, 'porcelain', sides=6, cap=lambda p: (p.fill('#8b8478'), p.lift((p.cloud(3, 'b', octaves=2) - .5) * .2), p.lay('#151514', p.disc(p.w / 2, p.h / 2, 1.2))))
            s.tube([(x, 22.2, 6.4), (x + .6, 23.8, 5.6), (x + 1.8, 23.4, 4.0), (x + 2.2, 21.4, 3.2)], .3, 'copper', sides=4)
            continue
        for n, y in enumerate((20.2, 22.0, 23.8)):
            s.cyl('y', (x, 6.4), 2.0 - n * .12, y, y + 1.8, 'porcelain', sides=6, r2=1.05, caps=(True, n == 2), on=shed)
        s.cyl('y', (x, 6.4), .75, 25.6, 27.2, 'brass', sides=4)
        s.box((x - .9, 26.6, 5.8), (x + .9, 27.0, 7.0), 'zinc')
    s.tube([(16, 27.0, 6.4), (15.4, 29.4, 5.4), (13.2, 30.6, 4.4), (10.6, 29.2, 3.6), (9.4, 26.4, 3.0)], .38, 'rubber', sides=4)
    # the drum that lets the oil breathe
    for x in (9.4, 21.6):
        s.box((x, 19.4, 10.8), (x + 1.2, 23.4, 12.6), c, skip=('up', 'down'))
    drum = lambda p: (shine(p, .3, .2, .05), rusty(p, near(p, 5, 'ns') * .7, .5, noise_=field(p, 'drum', 12, octaves=4)))
    s.cyl('x', (25, 11.6), 2.8, 6.6, 25.4, c, sides=10, on=drum, caps=(True, True), cap=lambda p: (bolts(p, p.w * .2, r=.8), rusty(p, near(p, 5, 's'), .5), p.lay('#c0b98f', p.box(p.w / 2 - .9, p.h * .3, p.w / 2 + .9, p.h * .7, .3) * .7), p.lay('#4a3a24', p.box(p.w / 2 - .9, p.h * .56, p.w / 2 + .9, p.h * .7, .3) * .8)))
    s.tube([(18.8, 22.4, 11.4), (18.8, 19.2, 11.4)], .55, 'old', sides=6, ends=False)
    # a drain cock, and the box where the cables leave
    s.cyl('z', (12, 4.2), .8, 2.4, 3.6, 'brass', sides=6)
    s.box((11.4, 4.9, 2.6), (12.6, 5.3, 3.2), f'coat:{HAND}')
    cabinet(s, (17, 5, .9), (23, 11.5, 3.6), (18, 6, 22, 10.5), 1.6, c, 'iron', on={'north': lambda p: p.lift(-.01)}, skip=('south',),
            back=lambda p: [p.lay('#8a5a45' if i % 2 else '#7b7f79', p.box(1.4 + i * 2, 1.5, 2.6 + i * 2, p.h - 1.5, .3) * .8) for i in range(3)] and None)
    with s.turned(('y', -68, (23, 0, .9))):
        s.box((17.1, 5.1, .5), (22.9, 11.4, .9), c, on={'north': lambda p: (warn(p, p.w / 2, p.h * .42, 2.8), bolts(p, 1.3, r=.6))})
    s.tube([(19, 6.2, 1.8), (18.8, 3.4, 1.4), (18.4, .6, .9), (16.4, .35, .2)], .5, 'rubber', sides=5)
    s.tube([(20.8, 6.2, 1.8), (21.2, 3.2, 1.6), (21.6, .5, 1.6), (24, .35, .8)], .5, 'rubber', sides=5)
    k.big('transformer_unit', (2, 2, 1), s, shape=[(1, 0, 1, 31, 19, 15), (6, 19, 4, 26, 28, 15)])


@makes('switchgear_cabinet')
def switchgear_cabinet(k):
    """A switchboard's column. Side by side they make one board: every third has its meters and a door that somebody left open, the
    next a big breaker behind a window, the third is drawers, one of them gone."""
    s = Solid('switchgear_cabinet', along='x', even=True)
    c = f'coat:{CREAM}'
    s.box((0, 0, 2.4), (16, 2, 15.2), 'iron', skip=('down', 'up', 'west', 'east'))
    for side in ('west', 'east'):
        with s.only(**{side: False}):
            s.box((0, 0, 2.4), (16, 2, 15.2), 'iron', only=(side,))
            s.box((0, 2, 2), (16, 31, 15.6), c, only=(side,), hollow=True, on={side: lambda p: (seam(p, 0, 26, p.w, 26, .8, .08), rusty(p, near(p, 6, 's') * .9, .5, 11), vent(p, p.w * .25, 5, p.w * .75, 13, 2.4), dent(p, p.w * .5, 40, 6, .05))})
    s.box((0, 2, 2), (16, 31, 15.6), c, only=('south',), hollow=True, on={'south': lambda p: (seam(p, 1, 0, 1, p.h), bolts(p, 3, 12, .8), vent(p, 7, 4, p.w - 7, 14, 2.4), vent(p, 7, p.h - 14, p.w - 7, p.h - 5, 2.4), rusty(p, near(p, 6, 's'), .5, 11))})
    s.box((-.0, 31, 1.4), (16, 32, 15.8), 'coat:#8e8b7c', skip=('west', 'east', 'down'), on={'up': lambda p: (p.lay(DUST, .2 + .4 * p.cloud(10, 'd', octaves=3), .5), panel(p, 8, 8, 24, 22, None, .06), bolts(p, 1.5, r=.8, box=(8, 8, 24, 22)))})
    for side, x in (('west', (-.2, 0)), ('east', (16, 16.2))):
        with s.only(**{side: False}):
            s.box((x[0], 31, 1.4), (x[1], 32, 15.8), 'coat:#8e8b7c', skip=('down', 'east' if side == 'west' else 'west'))
    ajar = lambda p: (rusty(p, near(p, 4, 's') * .8, .5, 9), vent(p, 6, p.h - 11, p.w - 6, p.h - 4, 2.2))
    edge = lambda p: (p.lift(-p.box(-1, -1, .7, 999, .2) * .2), p.lift(-p.box(p.w - .7, -1, p.w + 1, 999, .2) * .2))

    def handle(x, y, up=True):
        s.box((x, y, 1.0), (x + .9, y + 2.6, 1.6), 'zinc', skip=('south',))

    with s.only(every=('x', 3, 0)):                                     # meters over a door that stands open
        def head(p):
            edge(p)
            dial(p, 8.2, 9, 4.6, -52, 40), dial(p, p.w - 8.2, 9, 4.6, -120, 40, dead=True)
            for i, q in enumerate(('red', 'green', 'yellow')):
                lamp(p, 10 + i * 6, 18, 1.2, q)
            rusty(p, near(p, 3, 's') * .6, .4)
        s.box((.35, 20.4, 1.6), (15.65, 30.8, 2), c, skip=('south',), on={'north': head})

        def gear(p):
            p.fill(tone('#8a8c84'), .42)
            p.lift((p.cloud(12, 'b', octaves=3) - .5) * .08)
            for y in (5, 15):
                for i in range(4):
                    x = 3 + i * 6
                    panel(p, x, y, x + 4.6, y + 7, '#2f3232', .1)
                    p.lay('#8d8f86', p.box(x + 1.5, y + (1.6 if (i + y) % 3 else 3.6), x + 3.1, y + (3.4 if (i + y) % 3 else 5.4), .2))
            for i, q in enumerate(('#7f5a49', '#7f5a49', '#7f5a49')):
                p.lay(q, p.box(6 + i * 7, 24, 8 + i * 7, p.h - 1, .3), .5)
            p.lay('#24282a', p.draw(lambda d, at: [d.line([at(4 + i * 6, 12), at(5 + i * 5.4, 15), at(4 + i * 6, 17)], fill=255, width=3) for i in range(4)], .1) * .8)
        cabinet(s, (0, 2, 2), (16, 31, 15.6), (1.5, 3, 14.5, 19.5), 5, c, 'iron', back=gear, only=('north',))
        with s.turned(('y', -68, (15.2, 0, 2))):
            s.box((1.2, 2.8, 1.6), (15.2, 19.6, 2.1), c, on={'north': lambda p: (ajar(p), warn(p, p.w / 2, 9, 4)), 'south': lambda p: (p.lift(-.05), panel(p, 4, 6, p.w - 4, 20, 'cream', -.04), [p.lift(-p.box(6, 8 + i * 3, 6 + (13 + i * 5) % 14, 8.7 + i * 3, .2) * .16) for i in range(4)]) and None})
            s.box((2, 10.6, 1.1), (3, 13.4, 1.6), 'zinc', skip=('south',))
        s.tube([(4.4, 7, 5.6), (3.6, 4.4, 2.2), (3.0, 2.0, .9), (4.4, .3, .4)], .32, 'rubber', sides=4)
        s.tube([(9, 6, 5.6), (8.6, 4.6, 3.2), (9.4, 3.4, 2.0)], .25, 'cloth:#7a4a40', sides=4)
    with s.only(every=('x', 3, 1)):                                     # the main breaker
        s.box((0, 2, 2), (16, 31, 15.6), c, only=(), hollow=False)
        s.quad([(16, 31, 2), (16, 2, 2), (0, 2, 2), (0, 31, 2)], c, on=edge)

        def door(p):
            pane(p, 6, 8, p.w - 6, 22)
            p.lay('#30383a', p.box(11, 11, p.w - 11, 19, .4) * .6)
            frame(p, 5, 7, p.w - 5, 23, 1.0, .12)
            p.lift(-step(np.abs(np.hypot(p.x - p.w / 2, p.y - 31.6) - 5.6), .6, .2) * .07)
            for q in (-38, 0, 38):
                p.lay('#3a3f3f', p.disc(p.w / 2 + 7.4 * math.sin(math.radians(q)), 31.6 - 7.4 * math.cos(math.radians(q)), .8) * .8)
            rusty(p, near(p, 3, 'sn') * .6, .45)
        s.box((.8, 11.6, 1.4), (15.2, 30.2, 2), c, skip=('south',), on={'north': door})
        s.box((.8, 2.8, 1.4), (15.2, 10.9, 2), c, skip=('south',), on={'north': ajar})
        s.cyl('z', (8, 14.4), 1.7, .7, 1.4, 'iron', sides=8, caps=(True, False))
        s.box((7.5, 13.2, .1), (8.5, 17.0, .7), f'coat:{HAND}', turn=('z', -45, (8, 14.4, .4)))
        for y in (13.4, 27.4, 4.6):
            s.box((.3, y, 1.0), (1.2, y + 1.6, 1.6), 'zinc', skip=('south',))
        handle(13.8, 19.8), handle(13.8, 5.8)
    with s.only(every=('x', 3, 2)):                                     # drawers of motor starters
        gone = 2
        y0, h = 3, 5.4
        cabinet(s, (0, 2, 2), (16, 31, 15.6), (1.0, y0 + gone * h + .2, 15.0, 19), 8, c, 'iron', on={'north': edge}, only=('north',),
                back=lambda p: [p.lay('#7f5a49', p.box(8 + i * 5, 2, 9.4 + i * 5, 6, .2)) for i in range(3)] and None)
        for i in range(5):
            y = y0 + i * h
            if i == gone:
                continue
            out = 2.2 if i == 0 else 0

            def face(p, i=i):
                lamp(p, 5, 3.4, 1.0, 'red'), lamp(p, 9, 3.4, 1.0, 'green')
                plate(p, 4, 6, 11, 8.6, '#b9b5a2', 1)
                p.lay('#33383a', p.disc(p.w - 6, p.h / 2, 2.6)), p.lift(p.box(p.w - 6.6, p.h / 2 - 2.2, p.w - 5.4, p.h / 2 + 2.2, .2) * .16)
                rusty(p, near(p, 2, 's') * .6, .4)
            s.box((.8, y + .15, 1.3 - out), (15.2, y + h - .35, 2 - (out and .1)), c, skip=() if out else ('south',), on={'north': face})
            if out:
                s.box((1.4, y + .5, 1.8 - out), (14.6, y + h - 1.6, 2), 'zinc', skip=('north', 'south'))
    k.big('switchgear_cabinet', (1, 2, 1), s, shape=[(0, 0, 1, 16, 32, 16)])
    k.show('switchboard', *[(f'switchgear_cabinet[facing=north,part={p}]', x, p, 0) for x in range(6) for p in (0, 1)])


# --- A ship's bridge and what else is aboard ---------------------------------------------------------------------------------

BRIDGE = '#6e7a78'


@makes('porthole')
def porthole(k):
    """A round window through the ship's side, as thick as the side is: within, a brass ring on its doubler plate, dogs that hold
    it, the deadlight hooked up above; outside a plain rim under a drip rail, and what the salt has run down from it. Its glass
    is a model of its own that light goes through. {@code lid=shut}: the deadlight down behind the glass and screwed tight."""
    s, g = _porthole()
    k._bake(s), k._bake(g)
    k._png('textures/block/porthole.png', s), k._png('textures/block/porthole_glass.png', g)
    clear_ = g.models(f'{k.ns}:block/porthole_glass')[0, 0, 0]

    def model(name: str, one: Solid) -> None:
        body = one.models(f'{k.ns}:block/{name}')[0, 0, 0]
        for q in body['quads'] if name != 'porthole' else ():           # they stand inside their block, with whole ones all round: the game's corner shading would have them black
            q['ambientocclusion'] = False
        k.json(f'models/block/{name}.json', {'parent': 'minecraft:block/block', 'loader': 'neoforge:composite', 'textures': {'particle': f'{k.ns}:block/{name}'},
                                             'children': {'body': body, 'glass': {**clear_, 'render_type': 'minecraft:translucent'}}})
    model('porthole', s)
    k.shape('porthole', [(0, 0, 0, 16, 16, 16)])
    k.state('porthole', {'lid=open': 'porthole', 'lid=shut': 'porthole_shut'})
    whole, _ = _porthole(True)
    k.item('porthole', whole, None, 'porthole_item')
    k._png('textures/block/porthole_item.png', whole)
    shut, _ = _porthole(shut=True)                                      # after the others: what is drawn first has the say in the colours
    k._bake(shut), k._png('textures/block/porthole_shut.png', shut), model('porthole_shut', shut)
    for n, f in enumerate(('north', 'south')):
        k.show(f'porthole from the {("inside", "outside")[n]}', *[('hull_plating', x, y, 0) for x in range(5) for y in range(3) if (x, y) not in ((1, 1), (3, 1))], (f'porthole[facing={f},lid=open]', 1, 1, 0), (f'porthole[facing={f},lid=shut]', 3, 1, 0))


LID = 7.5                                                               # how far in the back of a shut deadlight is, a hand behind the glass


def _porthole(opaque: bool = False, shut: bool = False) -> tuple[Solid, Solid]:
    s, g = Solid('porthole' + ('_item' if opaque else ''), ground=False), Solid('porthole_glass', ground=False)
    c, cx, cy, r, n = f'coat:{HULL}', 8, 8.2, 4.7, 12
    hole = lambda p, x, y: p.cut(flats_up(p, x, y, n) < r + .3)

    def inboard(p):                                                     # a doubler plate round it, its rivets, damp below
        x, y = (16 - cx) * 2, (16 - cy) * 2
        d = flats_up(p, x, y, n)
        plate_ = (d < 7.3).astype(float)
        p.lift(plate_ * .035 - np.clip(p.shift(plate_, 0, 1) - plate_, 0, 1) * .12 + np.clip(plate_ - p.shift(plate_, 0, 1), 0, 1) * .05)
        rusty(p, step(np.abs(d - 7.3), .8, 0) * step(p.y, y, y + 14), .45, 9)
        weep(p, (x - 7, x + 4), y + 13.4, (3, 5), (1, 2), strength=.45)
        hole(p, x, y)

    def outboard(p):
        x, y = cx * 2, (16 - cy) * 2
        d = np.hypot(p.x - x, p.y - y) / 2
        rusty(p, step(d, 8, 5.6) * step(p.y, y, y + 10), .55, 9, 'out')
        weep(p, (x - 8, x - 3, x + 5, x + 9), y + 10.5, (4, 6), (1, 3), strength=.5)
        hole(p, x, y)
    s.box((0, 0, 0), (16, 16, 16), f'flush:{HULL}', on={'north': inboard, 'south': outboard}, hollow=True)
    # The game lights a face that lies level or upright in a block as whole as this one by what is beyond that side: here the wall, which is dark. A hair askew it goes by the block itself.
    if shut: s.turned(('z', .4, (cx, cy, 0))).__enter__()
    at = lambda i, rad: (cx + rad * math.cos(2 * math.pi * (i + .5) / n), cy + rad * math.sin(2 * math.pi * (i + .5) / n))
    green = lambda p: (p.lay(VERDIGRIS, p.patches(.3, 7, 'v', edge=.4) * .35, .5), p.lift(p.box(-9, -9, 99, 1.1, .1) * .07 - p.box(-9, p.h - 1, 99, 99, .1) * .06))
    for i in range(n):
        (a0, b0), (a1, b1), (c0, d0), (c1, d1) = at(i, 6.4), at(i + 1, 6.4), at(i, r), at(i + 1, r)
        s.quad([(a1, b1, -.9), (a0, b0, -.9), (c0, d0, -.9), (c1, d1, -.9)], 'brass', on=green, name='ring')
        s.quad([(a0, b0, -.9), (a1, b1, -.9), (a1, b1, 0), (a0, b0, 0)], 'brass', name='ring edge')
        s.quad([(c1, d1, -.9), (c0, d0, -.9), (c0, d0, 1.6), (c1, d1, 1.6)], 'brass', on=lambda p: p.lift(-.04), name='throat')
        s.quad([(c1, d1, 1.6), (c0, d0, 1.6), (c0, d0, 16.6), (c1, d1, 16.6)], f'coat:{PALE}', name='liner',
               on=lambda p, i=i: (p.lift(-.05 - .05 * step(p.y, 0, p.h * .5)), p.lay(GRIME, .15 + (.35 if 6 <= i <= 10 else 0) * p.cloud(7, 'sill', i, octaves=3), .5), rusty(p, near(p, 5, 's') * (.9 if 6 <= i <= 10 else .4), .5)))
        (e0, f0), (e1, f1) = at(i, 5.9), at(i + 1, 5.9)
        s.quad([(c1, d1, 16.6), (c0, d0, 16.6), (e0, f0, 16.6), (e1, f1, 16.6)], c, on=lambda p, i=i: rusty(p, np.full_like(p.x, .75 if 6 <= i <= 10 else .35), .4, 6, i), name='rim')
        s.quad([(e1, f1, 16.6), (e0, f0, 16.6), (e0, f0, 16), (e1, f1, 16)], c, name='rim edge')
        (h0, j0), (h1, j1) = at(i, r - .6), at(i + 1, r - .6)            # the putty the glass sits in
        for z, q in ((9.4, ((c1, d1), (c0, d0), (h0, j0), (h1, j1))), (10.6, ((c0, d0), (c1, d1), (h1, j1), (h0, j0)))): s.quad([(*v, z) for v in q], 'rubber', name='bead')
    s.tube([(*at(i, 7.0), 16.7) for i in range(12) if i <= 5], .4, c, sides=4)      # the drip rail

    def glass(p):
        rad = np.hypot(p.x - p.w / 2, p.y - p.h / 2) / (p.w / 2)
        p.fill('#93a8a4')
        salt = np.maximum(step(rad, .55, 1.0) * (.35 + .65 * p.cloud(7, 'salt', octaves=3)), p.runs('salt', count=5, top=0, length=(6, 14), width=(1, 3)) * .4)
        p.lay('#b7b9ab', salt)
        d = p.x + p.y * .7 - p.w * .62
        gleam = step(np.abs(d), 2.6, 2) + step(np.abs(d - 5.4), 1, .5)
        cr = np.maximum.reduce([p.crack(p.w * .66, p.h * .34, 11, a, a, width=.5, wander=.1, fork=0) for a in (25, 100, 190, 262)])
        p.lay('#d6dcd4', np.maximum(cr, gleam * .6))
        p.cut(rad > 1.03)
        p.alpha[:] = np.where(p.alpha > .5, np.clip(np.maximum.reduce([np.full_like(p.x, .2), salt * .75, gleam * .34, cr * .75]), 0, 1), 0)
        p.image = lambda **kw: Paint.image(p, **{**kw, 'hard': False})
    q = r - .3
    square = [(cx + q, cy + q, 10), (cx + q, cy - q, 10), (cx - q, cy - q, 10), (cx - q, cy + q, 10)]
    if opaque: s.quad(square, 'glass', on=lambda p: p.cut(np.hypot(p.x - p.w / 2, p.y - p.h / 2) > p.w / 2 + .4), both=True, name='glass')
    else: g.quad(square, 'glass', on=glass, both=True, name='glass')
    for x in (cx - 5.6, cx + 5.6):                                      # the dogs: an eye, a bolt, a wing nut
        s.box((x - .9, cy - .7, -1.7), (x + .9, cy + .7, -.9), 'brass', skip=('south',), hollow=True)
        s.cyl('z', (x, cy), .4, -2.1, -1.7, 'brass', sides=4, caps=(False, False)), s.box((x - .3, cy - 1.5, -2.7), (x + .3, cy + 1.5, -2.1), 'brass', hollow=True)
    if opaque: return s, g                                              # in the hand without its deadlight, which would hide it
    # the deadlight, hinged above and hooked up
    s.box((cx - 1.6, 14.4, -1.3), (cx + 1.6, 15.4, 0), 'old', skip=('south',))
    if shut:                                                            # or down on the ring, an ear of it under each dog; from outside one sees its back, painted white once
        s.box((cx - .9, cy + 4.6, -1.65), (cx + .9, 14.7, -1.05), c, hollow=True)
        s.cyl('z', (cx, cy), 5.4, -1.8, -.95, c, sides=12, on=_flange_rim, caps=(True, False), phase=.5, cap=_lid)
        s.cyl('z', (cx, cy), 1.3, -2.3, -1.8, c, sides=8, caps=(True, False))
        for way in (-1, 1): s.box((cx + way * 5.6 - .75, cy - 1.0, -1.95), (cx + way * 5.6 + .75, cy + 1.0, -1.7), c, hollow=True)

        def back(p):
            rad = np.hypot(p.x - p.w / 2, p.y - p.h / 2) / (p.w / 2)
            p.fill(tone(PALE), .6).lift((p.cloud(9, 'chalk', octaves=2) - .5) * .06)
            p.lift(-step(np.abs(rad - .62), .07, .02) * .11)            # the bead pressed into it
            rusty(p, step(rad, .72, 1.0) * step(p.y, p.h * .3, p.h) * 1.1, .55, 7, 'back')
            p.lay(RUST, p.runs('wept', xs=(p.w * .36, p.w * .6), top=(p.h * .32, p.h * .55), length=(4, 7), width=(1, 2)) * .7, .45)
        q = r + .1
        s.quad([(cx - q, cy + q, LID), (cx - q, cy - q, LID), (cx + q, cy - q, LID), (cx + q, cy + q, LID)], f'paint:{PALE}', on=lambda p: (back(p), p.cut(np.hypot(p.x - p.w / 2, p.y - p.h / 2) > p.w / 2 + .3)), name='back')
        return s, g
    with s.turned(('x', 12, (cx, 14.9, -.8))):
        s.cyl('y', (cx, -5.6), 4.5, 14.6, 15.3, c, sides=10, on=_flange_rim, cap=lambda p: (rusty(p, near(p, 7), .5, 10), p.lift(-step(np.abs(np.hypot(p.x - p.w / 2, p.y - p.h / 2) - p.w * .34), 1, .3) * .09)))
        s.box((cx - .5, 14.2, -10.9), (cx + .5, 14.6, -9.3), 'brass')
    return s, g


def _lid(p) -> None:
    """A deadlight from the room: a dished plate, its rim, ribs from the boss, paint gone where hands and the dogs were at it."""
    x, y = p.x - p.w / 2, p.y - p.h / 2
    rad = np.hypot(x, y) / (p.w / 2)
    p.lift(step(np.abs(rad - .84), .07, .03) * .05 - step(np.abs(rad - .74), .05, .02) * .12)
    for a in (0, 60, 120):
        t = math.radians(a + 30)
        p.lift((step(np.abs(-x * math.sin(t) + y * math.cos(t)), .9, .6) * .06 - step(np.abs(-x * math.sin(t) + y * math.cos(t) - 1.1), .7, .3) * .09) * step(rad, .72, .66))
    rusty(p, np.maximum(step(rad, .8, 1) * .7, step(rad, .4, .1) * .6), .5, 8, 'lid')
    weep(p, (p.w * .5,), p.h * .62, (3, 6), (1, 2), strength=.5)


def flats_up(p: Paint, x: float, y: float, n: int) -> np.ndarray:
    """As {@link flats}, for a figure with a flat to the right."""
    a = np.arange(n) * 2 * np.pi / n
    return np.max((p.x - x)[..., None] * np.cos(a) + (p.y - y)[..., None] * np.sin(a), -1) / p.k / math.cos(math.pi / n)


@makes('ship_console')
def ship_console(k):
    """The bridge's desk, one length of it after another: a radar under its hood, the engine telegraph with its levers, a panel of
    switches with one bay stripped; a rail along the front to hold on to."""
    s = Solid('ship_console', along='x')
    c, w = f'coat:{BRIDGE}', 'coat:#4a5150'
    s.box((0, 0, 5), (16, 1.5, 15.6), 'iron', skip=('down', 'up', 'west', 'east'))

    def doors(p):
        frame(p, 1.2, 2, p.w - 1.2, p.h - 1.4, .9, .12)
        for y in (5, p.h - 5):
            panel(p, .2, y - 1.4, 1.6, y + 1.4, '#7c827e', .08)
        p.lay('#24292a', p.box(p.w - 5.4, p.h * .4, p.w - 2.6, p.h * .4 + 3.4, .3))
        p.lift(p.box(p.w - 5, p.h * .4 + .6, p.w - 3, p.h * .4 + 1.3, .2) * .2)
        rusty(p, near(p, 4, 's') * .9 + near(p, 2, 'we') * .3, .5, 9)
        n = p.cloud(9, 'kick', octaves=3)
        p.lay(GRIME, step(p.y, p.h * .7, p.h) * step(n, .3, .9) * .3, .4)
    s.box((0, 1.5, 3.8), (16, 9.4, 16), c, skip=('west', 'east', 'up', 'down'), on={'north': doors, 'south': lambda p: (vent(p, 6, 4, p.w - 6, 10, 2.2), bolts(p, 2, 12, .7), rusty(p, near(p, 4, 's'), .5))})
    s.box((0, 9.4, 1.4), (16, 10.6, 11), w, only=('north', 'down'), on={'north': lambda p: rusty(p, near(p, 2, 's') * .5, .4)})
    s.box((0, 9.4, 11), (16, 16, 16), c, only=('south', 'up'), on={'south': lambda p: (seam(p, 0, 8, p.w, 8, .8, .1), bolts(p, 2, 12, .7)), 'up': lambda p: p.lay(DUST, np.full_like(p.x, .2), .5)})
    slope = [(16, 14, 11), (16, 10.6, 1.4), (0, 10.6, 1.4), (0, 14, 11)]
    s.body((0, 10.6, 5), (16, 12, 11))
    for side, x, out in (('west', 0, -1), ('east', 16, 1)):
        with s.only(**{side: False}):
            s.box((x, 0, 5), (x, 1.5, 15.6), 'iron', only=(side,), hollow=True)
            s.flat([(x, 1.5, 3.8), (x, 1.5, 16), (x, 9.4, 16), (x, 9.4, 3.8)], (out, 0, 0), c, on=lambda p: rusty(p, near(p, 4, 's'), .5), name='cheek')
            s.flat([(x, 9.4, 1.4), (x, 9.4, 11), (x, 14, 11), (x, 10.6, 1.4)], (out, 0, 0), c, name='cheek')
            s.flat([(x, 9.4, 11), (x, 9.4, 16), (x, 16, 16), (x, 16, 11)], (out, 0, 0), c, name='cheek')
    s.tube([(0, 9.6, .5), (16, 9.6, .5)], .42, 'zinc', sides=6, ends=False, hollow=True)
    s.box((7.6, 9.2, .5), (8.4, 10, 1.4), 'zinc', only=('up', 'down', 'west', 'east'))

    def keys(p, x0, y0, nx, ny, size=2.2, gap=.9, colours=('#aaa793',)):
        for i in range(nx):
            for j in range(ny):
                q = colours[(i * 3 + j) % len(colours)]
                x, y = x0 + i * (size + gap), y0 + j * (size + gap)
                p.lay(q, p.box(x, y, x + size, y + size, .2) * .85)
                p.lift(-p.box(x, y + size, x + size + .5, y + size + .6, .2) * .12 - p.box(x + size, y, x + size + .6, y + size, .2) * .1)
    top = lambda p: (p.lift(-near(p, 1.2, 'n') * .1), p.lay(DUST, .1 + .22 * p.cloud(12, 'dust', octaves=3), .5))

    with s.only(every=('x', 3, 0)):                                     # radar
        def front(p):
            panel(p, 2, 3, p.w - 2, p.h - 2.6, '#454c4b', .06, t=.5)
            keys(p, 4.5, 5.6, 4, 3), keys(p, 21, 5.6, 2, 2, 2.6, 1, ('#8b5145', '#aaa793'))
            p.lay('#1f2425', p.disc(p.w - 13, p.h - 6.6, 2.7)), p.lift(p.disc(p.w - 13.8, p.h - 7.4, .9) * .22)
            top(p)
        s.quad(slope, w, on=front, name='desk')
        s.quad([(16, 16, 11), (16, 14, 11), (0, 14, 11), (0, 16, 11)], c)
        with s.turned(('x', 10, (8, 16, 11))):
            def tube_(p):
                u, v = dots(p, p.w / 2, p.h / 2)
                d, R_ = np.hypot(u, v), round(p.w * .38)
                m = (d <= R_ + .3).astype(float)
                p.lay('#262b2c', (d <= R_ + 1.4).astype(float)), p.lift(((d <= R_ + 1.4) - m) * np.where(v < -R_ * .4, .09, 0))
                p.lay(Tone('#141c1b', '#1e2a27', '#2c3b36'), m, np.clip(.62 - d / R_ * .5, 0, 1))
                for r in (.36, .7): p.lay('#5f7a6c', m * (np.abs(d - R_ * r) < .5) * .34)                       # its rings and its cross
                p.lay('#5f7a6c', m * ((u == 0) | (v == 0)) * .2)
                p.lay('#93a8a0', m * step(np.abs(u + v + R_ * .7), 2.6, 1.6) * .13), p.lay(DUST, m * step(v, 0, R_) * .22, .5)      # the window's light, dust
                for x in (3, p.w - 3):
                    p.lay('#aaa793', p.disc(x, p.h - 3, 1.3))
            s.box((2.6, 14.6, 7.6), (13.4, 25, 14.6), c, skip=('north',), on={'side': lambda p: (vent(p, 3, 4, p.w - 3, 11, 2.2), rusty(p, near(p, 4, 's') * .7, .5)), 'up': lambda p: p.lay(DUST, .15 + .4 * p.cloud(10, 'd', octaves=3), .5)}, hollow=True)
            s.body((2.6, 14.6, 9.2), (13.4, 25, 14.6))
            s.quad([(12.8, 24.4, 9.2), (12.8, 15.2, 9.2), (3.2, 15.2, 9.2), (3.2, 24.4, 9.2)], 'iron', on=tube_, name='tube')
            for lo, hi in (((2.6, 24.4, 7.6), (13.4, 25, 9.2)), ((2.6, 14.6, 7.6), (13.4, 15.2, 9.2)), ((2.6, 15.2, 7.6), (3.2, 24.4, 9.2)), ((12.8, 15.2, 7.6), (13.4, 24.4, 9.2))):
                s.box(lo, hi, c, only=('north', 'down' if lo[1] > 24 else 'up' if hi[1] < 16 else 'east' if lo[0] < 3 else 'west'))
    with s.only(every=('x', 3, 1)):                                     # the telegraph and the throttles
        def front(p):
            for x in (p.w - 9, p.w - 15):
                p.lay('#1b1f20', p.box(x - .8, 3.4, x + .8, p.h - 3, .3))
                p.lift(p.box(x + .8, 3.4, x + 1.6, p.h - 3, .2) * .08)
                for y in np.arange(4, p.h - 3, 2.6):
                    p.lift(p.box(x + 2, y, x + 3.4, y + .6, .2) * .16)
            plate(p, 4, p.h - 6.4, 14, p.h - 3)
            top(p)
        s.quad(slope, w, on=front, name='desk')
        s.quad([(16, 16, 11), (16, 14, 11), (0, 14, 11), (0, 16, 11)], c)
        for x, a in ((4.5, 28), (7.5, -14)):                            # seen from the front they stand on its left hand
            with s.turned(('x', a, (x, 12, 6))):
                s.box((x - .3, 12, 5.7), (x + .3, 16.2, 6.3), 'zinc')
                s.cyl('x', (16.4, 6), .8, x - 1.1, x + 1.1, 'plastic:black', sides=6)
        s.cyl('y', (12, 6.4), 1.5, 11.6, 15, 'brass', sides=8, r2=1.2, caps=(False, False))

        def dial_(p):
            u, v = dots(p, p.w / 2, p.h / 2)                             # eight orders round a boss: ahead on one side, astern on the other
            d, a, R_ = np.hypot(u, v), np.degrees(np.arctan2(u, -v)) % 360, round(p.w * .41)
            face = ((d <= R_ + .2) & (d > 1.5)).astype(float)
            p.lay('#bdb8a4', face)
            p.lay('#9c7263', face * (a // 45 == 5) * .7), p.lay('#7f9a86', face * (a // 45 == 2) * .6)
            p.lay('#4f4c42', face * ((u == 0) | (v == 0) | (np.abs(u) == np.abs(v))) * .55)
            p.lift(-face * (v < -R_ + 1.5) * .06), p.lift((d <= 1.5) * np.where(v < 0, .06, -.04))
        s.cyl('z', (12, 18.2), 3.8, 5.2, 7.6, 'brass', sides=10, cap=dial_, on=lambda p: p.lay(VERDIGRIS, p.patches(.3, 6, 'v', edge=.4) * .4, .5))
        with s.turned(('z', -38, (12, 18.2, 5))):
            s.box((11.6, 18.2, 4.6), (12.4, 23, 5.2), 'brass', skip=('south',))
            s.cyl('z', (12, 23), .8, 3.9, 5.5, 'timber:#6b4d38', sides=6)
    with s.only(every=('x', 3, 2)):                                     # switches; a bay with its instrument gone
        def front(p):
            for i in range(6):
                x = 4 + i * 4.4
                panel(p, x - 1.4, 3.4, x + 1.4, 7.6, '#2c3132', .08)
                up = i not in (1, 4)
                p.lay('#b4b1a0', p.box(x - .6, 3.9 if up else 5.6, x + .6, 5.4 if up else 7.1, .2))
            for i, q in enumerate(('red', 'green', 'green', 'yellow', 'red')):
                lamp(p, 5 + i * 3.8, 11, 1.1, q)
            keys(p, 4, 14.4, 5, 1, 2.6, 1.2)
            p.lay('#101415', p.box(p.w - 8.4, 9.6, p.w - 2.4, p.h - 3, .2)), p.lift(-p.box(p.w - 8.9, 9.1, p.w - 1.9, p.h - 2.5, .2) * .05)
            top(p)
        s.quad(slope, w, on=front, name='desk')

        s.box((0, 14, 10.4), (16, 19.6, 11), c, skip=('south',), on={'north': lambda p: (dial(p, 6.4, 5.8, 4, -60, 60), dial(p, 16, 5.8, 4, 25, 60), dial(p, 25.6, 5.8, 4, -110, 60, dead=True), rusty(p, near(p, 2, 's') * .6, .4))})
        s.box((0, 16, 11), (16, 19.6, 12.4), c, skip=('north', 'down'))
        s.tube([(2.6, 12.0, 5.2), (2.9, 14.2, 3.6), (4.3, 13.6, 2.2), (4.6, 11.6, 1.2)], .22, 'cloth:#7a4a40', sides=4)
        s.tube([(3.6, 12.2, 5.6), (4.0, 13.4, 5.0), (5.4, 13.0, 4.4)], .2, 'rubber', sides=4)
        # the handset, off its hook
        s.box((12.6, 12.5, 5.6), (14.8, 13.6, 9.6), 'plastic:black', turn=('x', -22.5, (13, 12.5, 6)))
        with s.turned(('y', 24, (8, 0, 6)), ('x', -19.5, (8, 12.2, 6))):
            s.box((6.6, 12.3, 5.4), (7.8, 13.0, 9.8), 'plastic:black')
            for z in (4.6, 9.4):
                s.box((6.3, 12.0, z), (8.1, 13.2, z + 1.4), 'plastic:black')
    k.prop('ship_console', s, shape=[(0, 0, 4, 16, 10, 16), (0, 9, 1, 16, 12, 11), (0, 10, 11, 16, 16, 16)])
    k.show('bridge desk', *[('ship_console[facing=north]', x, 0, 0) for x in range(6)])


@makes('helm_wheel')
def helm_wheel(k):
    """The wheel of an older ship: ash and brass, worn pale where hands were, one spoke broken off short; it stands on its pedestal
    behind a compass under a dome."""
    s = Solid('helm_wheel')
    wood, up_, dark_, brass = 'timber:#7a5c40', 'timber_up:#7a5c40', 'timber_up:#644a35', 'brass'
    verd = lambda p: p.lay(VERDIGRIS, p.patches(.4, 8, 'v', edge=.4) * .5, .5)
    s.box((3, 0, 5.6), (13, 1.4, 15.4), 'timber:#644a35', skip=('down',), on={'up': lambda p: bolts(p, 2, r=1, colour=VERDIGRIS)})
    # an eight sided pedestal that draws in, with a panel in each side
    c = (8, 10.6)

    def side(p):
        frame(p, 1.4, 4, p.w - 1.4, p.h - 3, .8, .09)
        p.lift(-p.box(2.2, 4.8, p.w - 2.2, p.h - 3.8, .3) * .05)
        for j in range(2):
            p.lift(-p.crack(p.w * (.35 + .3 * j), p.h, 26, -92 + 6 * j, j, width=.5, wander=.08, fork=0) * .1)
    s.cyl('y', c, 4.2, 1.4, 2.6, dark_, sides=8, caps=(False, True))
    s.cyl('y', c, 3.7, 2.6, 4.0, up_, sides=8, r2=3.0, caps=(False, False))
    s.cyl('y', c, 3.0, 4.0, 17.4, up_, sides=8, on=side, caps=(False, False), r2=2.6)
    s.cyl('y', c, 3.7, 17.4, 18.4, brass, sides=8, keep=True, on=verd)
    s.cyl('y', c, 3.1, 18.4, 20.2, brass, sides=8, r2=2.9, caps=(False, False), on=verd)

    def card(p):
        """The compass card under what is left of its dome."""
        x = p.w / 2
        p.lay('#b9b4a0', p.disc(x, x, p.w * .42))
        d, a_ = np.hypot(p.x - x, p.y - x), np.degrees(np.arctan2(p.x - x, x - p.y))
        p.lay('#3b3f3e', step(np.abs((a_ + 22.5 + 20) % 45 - 22.5) * d * .0175, .6, .3) * step(d, p.w * .4, p.w * .36) * .7)
        p.lay('#7d4a3f', step(np.abs(a_ - 20) * d * .0175, 1.2, .8) * step(d, p.w * .38, p.w * .34) * .8)
    s.cyl('y', c, 2.9, 19.6, 20.21, 'dark', sides=8, caps=(False, True), cap=card, hollow=True)
    s.cyl('y', c, 2.7, 20.24, 22.6, 'glass', sides=8, r2=1.5, caps=(False, True), hollow=True, on=lambda p: p.lift(p.box(1, 1, 2, p.h, .3) * .12))
    for x in (4.0, 12):                                                 # a lamp each side of it, one gone
        s.box((x - .9, 17.6, 9.8), (x + .9, 18.2, 11.4), brass, skip=('east',) if x < 8 else ('west',))
    s.cyl('y', (12.2, 10.6), 1.0, 18.2, 20.8, brass, sides=6, on=verd)
    # the axle and the wheel
    cy, cz = 12.4, 4.4
    s.cyl('z', (8, cy), 1.0, 2.6, 8.0, brass, sides=6, caps=(True, False), cap=lambda p: bolt(p, p.w / 2, p.h / 2, 1.2))
    s.cyl('z', (8, cy), 2.4, 3.3, 5.5, wood, sides=8, cap=lambda p: (p.lay(tone('#8d7a4c'), step(np.abs(np.hypot(p.x - p.w / 2, p.y - p.h / 2) - p.w * .36), 1.2, .6) * .9, .5), [bolt(p, p.w / 2 + math.cos(a_) * p.w * .36, p.h / 2 + math.sin(a_) * p.w * .36, .6) for a_ in np.arange(8) * math.pi / 4]) and None)
    hoop(s, 'z', (8, cy, cz), 6.0, wood, .72, .8, n=8, phase=0, on=lambda p: (p.lift((p.cloud(9, 'g', octaves=2, stretch=.3) - .5) * .06), p.lift(p.box(p.w * .3, -9, p.w * .7, 99, 3) * .05), p.lift(-p.box(-9, -9, .7, 99, .2) * .1)))
    for i in range(8):
        broken = i == 2
        with s.turned(('z', i * 45 + 22.5, (8, cy, cz))):
            s.box((7.55, cy + 2.2, cz - .45), (8.45, cy + 5.2, cz + .45), dark_, skip=('up', 'down'))
            s.cyl('y', (8, cz), .45, cy + 5.9, cy + (7.6 if broken else 9.6), dark_, sides=5, r2=.45 if broken else .72, caps=(False, True))
    k.prop('helm_wheel', s, shape=[(3, 0, 6, 13, 22, 15), (1, 5, 3, 15, 20, 6)])


@makes('engine_control_panel')
def engine_control_panel(k):
    """The board one runs a ship's engine from: a desk, a leaning wall of gauges over it, a wheel for the fuel, and a lower door that has
    come off its catch."""
    s = Solid('engine_control_panel', along='x')
    c, d_ = f'coat:{ENGINE}', 'coat:#58655b'
    s.box((0, 0, 5.4), (16, 1.4, 15.4), 'iron', skip=('down', 'up'))
    foot = lambda p: rusty(p, near(p, 5, 's') * .9, .55, 10)

    def inside(p):
        p.lay('#1d2122', np.full_like(p.x, .5))
        for i, q in enumerate(('#7a4a3f', '#4e6a55', '#8b7c4e', '#4c5f6b', '#7a4a3f')):
            p.lay(q, p.draw(lambda d, at: d.line([at(2 + i * 2.2, 0), at(3 + i * 1.6, p.h * .5), at(2 + i * 2.4, p.h)], fill=255, width=4), .15) * .7, .4)
        for i in range(3):
            panel(p, 2 + i * 4, 3, 5 + i * 4, 7, '#3a4040', .1)
    s.box((0, 1.4, 4), (16, 8.4, 15.6), c, only=('west', 'east', 'south'), on=foot, hollow=True)
    first, second = ('x', 2, 0), ('x', 2, 1)

    def shut(p, x0, x1):
        frame(p, x0, 1.4, x1, p.h - 1.2, .9, .12)
        vent(p, x0 + 2, 4, x1 - 2, p.h - 4, 2.2)
    with s.only(every=first):
        cabinet(s, (0, 1.4, 4), (16, 8.4, 15.6), (1, 2.4, 7.5, 7.9), 5, c, 'iron', on={'north': lambda p: (foot(p), shut(p, 2, p.w / 2 - .6))}, back=inside, only=('north',))
        with s.turned(('y', 38, (1, 0, 4))):
            s.box((1, 2.3, 3.5), (7.5, 7.9, 4), c, on={'north': lambda p: (vent(p, 3, 3, p.w - 3, p.h - 3, 2.2), rusty(p, near(p, 3, 's'), .5))})
    with s.only(every=second):
        def both_(p):
            foot(p)
            shut(p, 2, p.w / 2 - .6), shut(p, p.w / 2 + .6, p.w - 2)
            for x in (p.w / 2 - 3, p.w / 2 + 3):
                p.lay('#2a2f30', p.box(x - .8, p.h * .4, x + .8, p.h * .4 + 2.4, .2))
            dent(p, p.w * .74, p.h * .62, 4.4, .06)
        s.quad([(16, 8.4, 4), (16, 1.4, 4), (0, 1.4, 4), (0, 8.4, 4)], c, on=both_, name='front')
        s.body((0, 1.4, 4), (16, 8.4, 15.6))
    # the desk
    s.box((0, 8.4, 1.6), (16, 9.4, 9), d_, skip=('up', 'south'))

    def desk(p):
        for i in range(5):
            x = 4.4 + i * 4.6
            p.lay('#2a2f30', p.disc(x, 5, 1.7)), p.lift(p.box(x - .4, 3.4, x + .4, 5.2, .2) * .2)
        for i in range(8):
            lamp(p, 4 + i * 2.9, 9.6, .8, ('red', 'green', 'yellow')[i % 3])
        plate(p, 4, 11.6, 12, 14.2)
        p.lay('#1b1f20', p.box(p.w - 6.6, 2.4, p.w - 5.2, p.h - 2, .3))
        p.lay(DUST, .1 + .22 * p.cloud(12, 'dust', octaves=3), .5)
    s.quad([(16, 11.2, 9), (16, 9.4, 1.6), (0, 9.4, 1.6), (0, 11.2, 9)], d_, on=desk, name='desk')
    s.body((0, 9.4, 4.6), (16, 10.4, 9))
    # the board, leaning back
    top, z0, z1 = 24, 9, 11.4

    def board(p, look=0):
        frame(p, 1, 1, p.w - 1, p.h - 1.2, .8, .1)
        for i, (t, r_) in enumerate((((-60, 70), (-100, None), (20, 70)), ((-130, None), (-35, 80)))[look]):
            dial(p, 6.6 + (i + look) * 9.4, 7.2, 4.2, t, r_, dead=i == 1 - look)
        if look:                                                        # one instrument was taken out: its hole, its wires
            p.lay('#8b9086', p.disc(6.6, 7.2, 5, .3) * .4, .5)
            p.lay('#101414', p.disc(6.6, 7.2, 3.9, .3))
            p.lay('#7a4a3f', p.draw(lambda d, at: d.line([at(6, 6), at(7.4, 9), at(6.6, 12.4)], fill=255, width=3), .1) * .9, .5)
            p.lay('#8b7c4e', p.draw(lambda d, at: d.line([at(7.4, 6), at(8.6, 8.6), at(9, 11)], fill=255, width=3), .1) * .9, .5)
        for i, t in enumerate(((-130, -40, -120, 60), (-20, -130, 40))[look]):
            dial(p, 5 + i * (7.3 if not look else 11), 16, 2.9, t)
        # a pipe diagram painted on
        g = p.draw(lambda d, at: [d.line([at(*a), at(*b)], fill=255, width=2) for a, b in (((4, 23), (20, 23)), ((8, 23), (8, 20.8)), ((14, 23), (14, 20.8)), ((20, 23), (20, 21)))], .1)
        p.lay('#a9a893', g * .6)
        for x in (24, 27):
            lamp(p, x, 22.4, .9, 'red' if x < 25 else 'green')
        weep(p, (2.5, p.w - 2.5, 16), p.h * .52, (4, 12), strength=.35)
        rusty(p, near(p, 3, 's') * .6, .4)
    for look, rule in enumerate((first, second)):
        with s.only(every=rule):
            s.quad([(16, top, z1), (16, 11.2, z0), (0, 11.2, z0), (0, top, z1)], c, on=lambda p, look=look: board(p, look), name='board')
    s.body((0, 11.2, 11.4), (16, top, 15.6))
    s.box((0, 8.4, 9), (16, top, 15.6), c, only=('south',), on={'south': lambda p: (seam(p, p.w / 2, 0, p.w / 2, p.h), bolts(p, 2, 10, .8), vent(p, 4, 4, p.w / 2 - 3, 12, 2.2), vent(p, p.w / 2 + 3, 4, p.w - 4, 12, 2.2))}, hollow=True)
    s.box((0, top, z1 - .8), (16, top + .8, 16), d_, skip=('west', 'east'), on={'up': lambda p: p.lay(DUST, .2 + .4 * p.cloud(9, 'd', octaves=3), .5)})
    for side, x, out in (('west', 0, -1), ('east', 16, 1)):
        with s.only(**{side: False}):
            s.flat([(x, 9.4, 1.6), (x, 9.4, 8.97), (x, 11.18, 8.97)], (out, 0, 0), d_, name='cheek')
            s.flat([(x, 8.4, 9), (x, 8.4, 15.6), (x, top, 15.6), (x, top, z1), (x, 11.2, 9)], (out, 0, 0), c, name='cheek', on=lambda p: rusty(p, near(p, 3, 'se') * .5, .4))
            s.box((x - .01 if out < 0 else x, top, z1 - .8), (x if out < 0 else x + .01, top + .8, 16), d_, only=(side,), hollow=True)
    # the fuel wheel and the lever
    with s.only(every=first):
        s.cyl('z', (4.6, 8.9), .5, 0, 1.6, 'zinc', sides=6, caps=(True, False))
        handwheel(s, 'z', (4.6, 8.9, .4), 2.3, thick=.34, n=8, spokes=2)
    for rule, tilt, z in ((first, 24, 5), (second, -20, 6.6)):
        with s.only(every=rule):
            with s.turned(('x', tilt, (13, 10, z))):
                s.box((12.75, 9.6, z - .3), (13.35, 14, z + .3), 'zinc')
                s.cyl('y', (13.05, z), .75, 13.6, 15.2, f'coat:{HAND}' if tilt > 0 else 'plastic:black', sides=6)
    k.prop('engine_control_panel', s, shape=[(0, 0, 4, 16, 9, 16), (0, 8, 1, 16, 11, 9), (0, 9, 9, 16, 24, 16)])
    k.show('boards', *[('engine_control_panel[facing=north]', x, 0, 0) for x in range(5)])


@makes('cargo_net')
def cargo_net(k):
    """A rope net against a wall, bellied out by what it once held; a stout rope round it wherever it ends, hooks along the top, loose
    ends along the foot, and here and there a hole."""
    s = Solid('cargo_net', along='xy', ground=False)

    def mesh(p, left=True, torn=False):
        q = 8.0
        x, y = p.x + (0 if left else 16), p.y
        sag = 1.3 * (1 - ((x % q) / (q / 2) - 1) ** 2)                   # level ropes hang a little between the upright ones
        dx, dy = np.abs((x + q / 2) % q - q / 2), np.abs((y - sag + q / 2) % q - q / 2)
        u, v = np.floor(np.abs((x + q / 2) % q - q / 2)), np.floor(np.abs((y + q / 2) % q - q / 2))
        rope = np.maximum(dx < .98, dy < .98)
        knot = (u < 2) & (v < 2) & (u + v < 3)
        way = np.where(dx < .98, x + y, y - x)
        p.lift(np.where(way % 4 < 1, -.035, .01) * rope * (1 - knot)), p.lift(-.03 * rope * (1 - knot))      # the lay of the strands
        p.lift(knot * np.where((x + q / 2) % q + (y + q / 2) % q < q - 1, .09, .01))
        gone = 1.0 - np.maximum(rope, knot)
        if torn:
            a = np.arctan2(y - 17, x - 15)
            hole = step(np.hypot(x - 15, (y - 17) * .8), 9.6 + np.sin(a * 5) * 2.2, 9 + np.sin(a * 5) * 2.2)
            gone = np.maximum(gone, hole)
        p.cut(gone)
    e, m = 14.9, 13.3                                                   # its edges lie near the wall, its middle hangs out
    n, rare = 7, 3
    rules = [(False, dict(every=('x', n, i))) for i in range(n) if i != rare]
    rules += [(True, dict(up=True, down=True, every=('x', n, rare))), (False, dict(up=False, every=('x', n, rare))), (False, dict(up=True, down=False, every=('x', n, rare)))]
    for torn, rule in rules:                                            # a hole only where there is net above and below it
            with s.only(**rule):
                s.quad([(16, 16, e), (16, 0, e), (8, 0, m), (8, 16, m)], 'net', on=lambda p, t=torn: mesh(p, True, t), both=True, name='net')
                s.quad([(8, 16, m), (8, 0, m), (0, 0, e), (0, 16, e)], 'net', on=lambda p, t=torn: mesh(p, False, t), both=True, name='net')
    with s.only(up=False):
        s.tube([(16, 15.4, e - .2), (8, 14.9, m - .2), (0, 15.4, e - .2)], .62, 'net', sides=5, ends=False)
        s.tube([(8, 14.4, m - .7), (8, 15.6, m - .9), (8, 16.4, 14.4), (8, 15.6, 15.9)], .35, 'old', sides=4)
        s.box((7, 14.4, 15.5), (9, 17, 16), 'old', skip=('south',), on={'north': lambda p: (bolt(p, p.w / 2, 1.2, .7), bolt(p, p.w / 2, p.h - 1.2, .7))})
    with s.only(down=False):
        s.tube([(16, 1.2, e - .2), (8, .8, m - .2), (0, 1.2, e - .2)], .5, 'net', sides=4, ends=False)
        s.tube([(11.6, 1, 13.8), (11.9, -.6, 13.3), (11.4, -2.2, 13.6)], .32, 'net', sides=4)
        s.tube([(4.2, 1, 13.9), (4.0, -1.2, 13.6)], .32, 'net', sides=4)
    for side, x in (('west', .3), ('east', 15.7)):
        with s.only(**{side: False}):
            s.tube([(x, 0, e - .3), (x, 16, e - .3)], .5, 'net', sides=4, ends=False)
    k.prop('cargo_net', s, shape=[(0, 0, 13, 16, 16, 16)])
    k.show('net on a wall', *[('hull_plating', x, y, 1) for x in range(5) for y in range(3)], *[('cargo_net[facing=north]', x, y, 0) for x in range(1, 5) for y in range(3)])


@makes('crane_seat')
def crane_seat(k):
    """A crane driver's chair: high back, a box with a stick under each hand, the vinyl split over the foam."""
    s = Solid('crane_seat')
    v, b = 'vinyl:#3f4645', 'coat:#6f756c'
    s.box((3.4, 0, 3.6), (12.6, .8, 13.4), 'old', skip=('down',), on={'up': lambda p: bolts(p, 1.8, r=1)})
    s.cyl('y', (8, 8.6), 2.0, .8, 4.6, 'rubber', sides=8, caps=(False, False), on=lambda p: p.lift(-p.every(2.2, 1.0, 'y') * .1))
    s.box((3.6, 4.4, 4), (12.4, 5.2, 13), 'iron', on={'side': lambda p: rusty(p, near(p, 2, 's'), .5)})

    def split(p):
        for x in (p.w * .3, p.w * .7):
            seam(p, x, 1.5, x, p.h - 1.5, 1.0, .09)
        m = step(np.abs(p.y - p.h * .46 - np.sin(p.x * .5) * .9), 1.9, 1.3) * step(p.x, p.w * .32, p.w * .4) * step(p.x, p.w * .84, p.w * .72)
        p.lift(-p.shift(m, 0, -.9) * .1)
        p.lay(tone('#a0916a'), m, .5 + (p.cloud(3, 'foam', octaves=2) - .5) * .4)
        p.lift(-near(p, 2.4) * .04)
    pad = lambda p: ([seam(p, x, 1.5, x, p.h - 1.5, 1.0, .09) for x in (p.w * .3, p.w * .7)], p.lift(-near(p, 2.4) * .04), p.lift(step(p.cloud(8, 'worn', octaves=3), .6, 1) * .05)) and None
    s.box((3.4, 5.2, 3.2), (12.6, 7.4, 12.6), v, on={'up': split, 'north': lambda p: p.lift(-near(p, 1.5, 's') * .06)})
    for x in (3.0, 11.6):                                               # the bolsters
        s.box((x, 6.6, 3.8), (x + 1.4, 8.2, 12), v)
    with s.turned(('x', -11, (8, 7, 12.4))):                            # the back leans
        s.box((3.8, 7, 11.6), (12.2, 18, 13.6), v, on={'north': pad, 'south': lambda p: (p.lay(tone('#3a3f3f'), p.box(2, 2, p.w - 2, p.h - 2, .3), .5), bolts(p, 3, r=.8), rusty(p, near(p, 5, 's') * .6, .4))})
        for x in (3.3, 11.3):
            s.box((x, 7.6, 10.9), (x + 1.4, 15.6, 12.4), v)
        for x in (6.4, 9):
            s.box((x, 18, 12.3), (x + .6, 19.2, 12.9), 'zinc', skip=('up', 'down'))
        s.box((5.2, 19, 11.4), (10.8, 22, 13.4), v, on={'north': lambda p: (p.lift(-near(p, 2) * .05), p.lift(p.disc(p.w / 2, p.h / 2, 4, 3) * .03))})
    # the two boxes under the hands
    for x, way in ((.2, 1), (12.8, -1)):
        s.box((x, 5.6, 2.4), (x + 3, 10.2, 9.6), b, skip=('down',), on={'side': lambda p: (rusty(p, near(p, 3, 's') * .8, .5), seam(p, 0, 2.4, p.w, 2.4, .7, .1)), 'up': lambda p: (lamp(p, 1.8, p.h - 3, .8, 'red'), lamp(p, 4.4, p.h - 3, .8, 'green'), [panel(p, 1 + i * 2, p.h - 7, 2.4 + i * 2, p.h - 5, '#2c3132', .06) for i in range(2)]) and None})
        s.box((x + .5, 1.4, 5), (x + 2.5, 5.6, 7.4), 'iron', skip=('up',))
        with s.turned(('x', 14 * way, (x + 1.5, 10.2, 4.6)), ('z', 8 * way, (x + 1.5, 10.2, 4.6))):
            s.cyl('y', (x + 1.5, 4.6), 1.2, 10.1, 11.2, 'rubber', sides=6, r2=.5, caps=(False, False))
            s.cyl('y', (x + 1.5, 4.6), .3, 11, 13, 'zinc', sides=4, caps=(False, False))
            s.cyl('y', (x + 1.5, 4.6), .7, 12.8, 14.8, 'plastic:black', sides=6, r2=.9)
        s.box((x + .1, 10.2, 7), (x + 2.9, 11, 12.4), v)
    s.tube([(12.2, 6.8, 12), (13.4, 6.0, 9), (12.4, 6.0, 4.6), (9.6, 8.0, 3.4), (8, 7.5, 5)], .26, 'cloth:#55574f', sides=4)     # half a belt
    k.prop('crane_seat', s, shape=[(3, 0, 3, 13, 8, 14), (0, 5, 2, 3, 11, 12), (13, 5, 2, 16, 11, 12), (3, 8, 11, 13, 22, 16)])


# --- The big ones -------------------------------------------------------------------------------------------------------


@makes('reefer_unit')
def reefer_unit(k):
    """The cooling end of a reefer container: evaporator above behind two panels, the condenser's fan under a round guard, the
    compressor in its open bay, the controller's box with its lid ajar and a coil of cable that nobody will plug in again."""
    s = Solid('reefer_unit', even=True, ground=False)
    c, w, dk = 'coat:#a9aba2', 'coat:#9a9d95', 'coat:#6f746f'
    drip = lambda p: (rusty(p, near(p, 6, 's') * .9, .5, 14), weep(p, (5, p.w * .4, p.w - 6), 1, (8, 24), (1.2, 3), GRIME, .3))
    # the frame it is bolted into
    for lo, hi in (((0, 0, 3), (3, 48, 16)), ((45, 0, 3), (48, 48, 16)), ((3, 45, 3), (45, 48, 16)), ((3, 0, 3), (45, 3, 16))):
        s.box(lo, hi, w, skip=('down',) if lo[1] == 0 else (), on={'north': lambda p: (rusty(p, step(p.cloud(26, 'where', octaves=2), .5, .8) * near(p, 5) * .8, .5, 9), p.lift(p.box(p.w * .5 - .6, -9, p.w * .5 + .6, 999, .3) * .03 if p.w < p.h else p.box(-9, p.h * .5 - .6, 999, p.h * .5 + .6, .3) * .03)), 'side': lambda p: rusty(p, near(p, 3, 'swe') * .8, .5, 12)})
    s.box((3, 3, 14), (45, 45, 15.6), w, only=('south',), on={'south': lambda p: ([seam(p, 0, y, p.w, y, .9, .09) for y in (28, 56)], bolts(p, 3, 9, .8), vent(p, 8, 6, p.w - 8, 20, 2.6), rusty(p, near(p, 5, 's'), .5, 12), [p.lay(GRIME, p.box(x, 5, x + 1, 21, .4) * .3, .4) for x in (30, 54)]) and None})
    # above: two lift-off panels over the evaporator
    for x0, x1 in ((3.4, 23.8), (24.2, 44.6)):
        def lid(p, x0=x0):
            frame(p, 2.5, 2.5, p.w - 2.5, p.h - 2.5, .9, .06)
            for x in (5, p.w - 5):
                p.lay('#3a4041', p.box(x - 1.8, p.h - 5, x + 1.8, p.h - 2.6, .3)), p.lift(p.box(x - 1.4, p.h - 4.6, x + 1.4, p.h - 4, .2) * .16)
            bolts(p, 1.3, 10, .7)
            drip(p)
            if x0 < 20:
                plate(p, 6, 6, 17, 12, lines=3)
                p.lay('#58707a', p.box(p.w - 17, 6, p.w - 6, 9.4, .3) * .7 * step(p.cloud(6, 'peel', octaves=3), .8, .6))
            else:
                p.lay('#58707a', p.box(6, 6, p.w - 6, 8.6, .4) * .55 * step(p.cloud(9, 'peel2', octaves=3), .75, .55))
        s.box((x0, 31.6, 1.4), (x1, 44.6, 4), c, skip=('south',), on={'north': lid})
    # the ledge of the condenser and its slats
    s.box((3, 29.6, 2.2), (45, 31.4, 5), dk, skip=('south', 'west', 'east'))
    s.box((3, 3, 12), (45, 30, 12.6), 'dark', only=('north',), hollow=True)
    s.box((3, 29.6, 5), (45, 31.4, 12.6), dk, only=('down',), hollow=True, on={'down': lambda p: p.lift(-.12)})      # the bay's ceiling: without it one saw the sky
    # the fan behind its ring
    fx, fy, fr = 32.4, 18.8, 9.8
    sq = lambda p: (p.cut(step(flats(p, (44.4 - fx) * 2, (29.6 - fy) * 2, 14), fr - .15, fr - .3)), rusty(p, step(np.hypot(p.x - (44.4 - fx) * 2, p.y - (29.6 - fy) * 2), fr * 2 + 5, fr * 2) * .8 + near(p, 3, 's'), .5, 10), bolts(p, 1.6, 14, .8))
    s.quad([(44.4, 29.6, 4), (44.4, 6.6, 4), (20.6, 6.6, 4), (20.6, 29.6, 4)], c, on=sq, name='shroud')
    n = 14
    pt = lambda i, r_: (fx + r_ * math.cos(2 * math.pi * i / n), fy + r_ * math.sin(2 * math.pi * i / n))
    for i in range(n):
        (a0, b0), (a1, b1) = pt(i, fr), pt(i + 1, fr)
        s.quad([(a1, b1, 4), (a0, b0, 4), (a0, b0, 8.4), (a1, b1, 8.4)], dk, name='throat')

    def coil(p):
        p.fill(Tone('#1d2222', '#333a39', '#4d5552'), .4)
        p.lift(p.every(1.6, .8, 'x') * .08)
        p.lay(OLD, step(field(p, 'c', 20, octaves=3), .5, .9) * .4, .5)
    s.quad([(fx + fr, fy + fr, 8.4), (fx + fr, fy - fr, 8.4), (fx - fr, fy - fr, 8.4), (fx - fr, fy + fr, 8.4)], 'dark', on=coil, name='coil')
    for i in range(4):                                                  # its blades
        with s.turned(('z', 90 * i + 22, (fx, fy, 6.6))):
            s.quad([(fx + 2.6, fy + 8.8, 7.6), (fx + 1.6, fy + 1, 7.0), (fx - 1.6, fy + 1, 6.2), (fx - 3.0, fy + 8.8, 5.8)], 'zinc', on=lambda p: (p.lift(-.08), p.lay(GRIME, near(p, 5, 'n') * .5, .5)), both=True, name='blade')
    s.cyl('z', (fx, fy), 2.2, 5.6, 7.8, dk, sides=8, caps=(True, False))

    def guard(p):
        r_ = np.hypot(p.x - p.w / 2, p.y - p.h / 2)
        a = np.degrees(np.arctan2(p.y - p.h / 2, p.x - p.w / 2))
        wires = np.maximum(step(np.abs((r_ - 1.6) % 3.6 - 1.8), .55, .45), step(np.abs((a + 22) % 45 - 22.5) * r_ * .01745, .6, .5))
        torn = p.disc(p.w * .3, p.h * .66, 5.4, .3)                     # something was pulled out through it
        wires = np.maximum(wires * (1 - torn), 0)
        p.cut(1 - wires * step(r_, p.w / 2, p.w / 2 - .4))
    s.quad([(fx + fr, fy + fr, 3.6), (fx + fr, fy - fr, 3.6), (fx - fr, fy - fr, 3.6), (fx - fr, fy + fr, 3.6)], 'zinc', on=guard, both=True, name='guard')
    # the compressor's bay
    s.box((19.6, 3, 4), (20.6, 29.6, 12), c, skip=('south', 'up', 'down'))
    s.box((3, 3, 3), (45, 4.4, 12), dk, only=('up', 'north'), on={'up': lambda p: p.lay(OIL, p.patches(.4, 14, 'oil', edge=.3) * .6, .6)})
    s.cyl('x', (9.0, 8.4), 3.1, 5.6, 15.4, 'coat:#4a5557', sides=8, on=lambda p: (p.lift(-p.box(-9, 5, 999, 6.2, .3) * .1), rusty(p, near(p, 5, 'ns'), .5)), cap=lambda p: bolts(p, p.w * .22, r=.8))
    s.box((7.4, 11.6, 6.6), (13, 14.2, 10.2), 'coat:#4a5557', skip=('down',), on={'side': lambda p: bolts(p, 1.3, r=.7)})
    for x in (6.4, 12.6):
        s.box((x, 4.4, 5.8), (x + 1.8, 6.4, 11), 'old', skip=('up', 'down'))
    s.cyl('y', (17.2, 8), 1.7, 4.4, 15, 'copper', sides=6, on=lambda p: p.lay(VERDIGRIS, p.patches(.3, 8, 'v', edge=.4) * .45, .5))
    s.tube([(10.4, 14.2, 8.4), (10.4, 17, 8.4), (14.6, 18.6, 8.8), (14.6, 29.6, 9.6)], .55, 'copper', sides=5)
    s.tube([(17.2, 15, 8), (17.2, 22, 9), (12, 24, 9.6), (12, 29.6, 9.6)], .42, 'copper', sides=4)
    s.tube([(13, 8.4, 5.6), (15.6, 6.4, 5), (17.2, 5.4, 6)], .4, 'copper', sides=4)
    # the controller
    cabinet(s, (3.5, 17.5, 2.4), (12, 29.5, 6), (4.5, 18.5, 11, 28.5), 2.0, c, 'iron', skip=('south',), back=lambda p: (dead_screen(p, 2, 2.4, p.w - 2, 8.4, True, 'reefer'), [panel(p, 2 + i * 3.6, 11 + j * 2.8, 4.6 + i * 3.6, 13 + j * 2.8, '#8f9188', .06) for i in range(3) for j in range(2)], lamp(p, 3, 18.4, .8, 'red'), lamp(p, 6, 18.4, .8, 'green')) and None)
    with s.turned(('y', 72, (3.5, 0, 2.4))):
        s.box((3.5, 17.6, 1.9), (11.9, 29.4, 2.4), c, on={'north': lambda p: (pane(p, 4, 4, p.w - 4, 10), frame(p, 3.4, 3.4, p.w - 3.4, 10.6, .7, .12), rusty(p, near(p, 3, 's') * .8, .5)), 'south': lambda p: (panel(p, 3, 12, p.w - 3, p.h - 3, 'cream', -.05), [p.lift(-p.box(4, 13.4 + i * 1.8, 11, 14 + i * 1.8, .2) * .14) for i in range(3)]) and None})
    # its cable, coiled on a hook
    s.box((40.1, 12.6, 2.4), (41.5, 13.8, 4), 'old')
    for j, (r_, z) in enumerate(((3.6, 3.3), (4.0, 2.45))):
        hoop(s, 'z', (40.7 - j * .3, 9.4 - j * .4, z), r_ - .4, 'cloth:#4b4a3c', .36, n=8)
    s.tube([(38.4, 6.9, 3.0), (36.7, 4.6, 2.2), (34.6, 3.6, 1.6), (33.4, 1.6, 1.4)], .42, 'cloth:#4b4a3c', sides=4)
    s.cyl('y', (33.4, 1.4), 1.1, -1.6, 2.0, f'coat:{BLUE}', sides=6)
    k.big('reefer_unit', (3, 3, 1), s, shape=[(0, 0, 3, 48, 48, 16), (3, 17, 1, 45, 45, 3)])
    k.show('reefer end', *[(f'reefer_unit[facing=north,part={x + 3 * y}]', x, y, 0) for x in range(3) for y in range(3)], *[('reefer_wall', x, y, z) for x in range(3) for y in range(3) for z in (1, 2, 3)])


@makes('xray_tunnel')
def xray_tunnel(k):
    """The machine every bag goes through: a grey casing on four feet over a belt, strips of leaded rubber at both mouths (somebody
    has torn some away), the watcher's desk with its dead picture at one side, a door in the flank left open."""
    s = Solid('xray_tunnel', even=True)
    c, d_ = 'coat:#a5a498', 'coat:#5f686a'
    X0, X1, Y0, Y1, Z0, Z1 = 2, 41, 4, 43, 7, 41
    mx0, mx1, my0, my1 = 15.5, 32.5, 10.5, 30.5                        # the mouth
    low = lambda p: (rusty(p, near(p, 6, 's') * .9, .5, 13), p.lay(GRIME, step(p.y, p.h * .55, p.h) * p.cloud(16, 'kick', octaves=3) * .45, .4))

    def face(front):
        def on(p):
            x = (lambda v: (X1 - v) * 2) if front else (lambda v: (v - X0) * 2)
            y = lambda v: (Y1 - v) * 2
            a, b = sorted((x(mx0), x(mx1)))
            p.lay(tone('#5f686a'), p.box(-9, y(9.6), 999, 999, .3), .5 + (p.cloud(14, 'p', octaves=3) - .5) * .12)
            p.lift(p.box(-9, y(9.6) - .7, 999, y(9.6), .2) * .06 - p.box(-9, y(9.6), 999, y(9.6) + .8, .2) * .12)
            for v in (a - 5, b + 5):
                seam(p, v, 0, v, p.h, .9, .1)
            seam(p, a - 5, y(36.6), b + 5, y(36.6), .9, .1)
            frame(p, a - 2, y(my1) - 2, b + 2, y(my0) + 1, 1.6, .06)
            p.lay('#33393a', np.maximum(0, p.box(a - 1.6, y(my1) - 1.6, b + 1.6, y(my0) + 1.6, .3)) * .8, .5)
            low(p)
            weep(p, (a - 1, b + 1), y(my0) + 2, (6, 14), (1.4, 3), strength=.4)
            if front:
                warn(p, (a + b) / 2, y(37.8) + 1.0, 5.2, 'trefoil')
                for i, q in enumerate(('green', 'red')):
                    lamp(p, a + 5 + i * 5, y(33.6), 1.5, q)
                plate(p, b - 11, y(34.6), b - 3, y(32.4))
            p.cut(p.box(a, y(my1), b, y(my0), .05))
        return on
    s.quad([(X1, Y1, Z0), (X1, Y0, Z0), (X0, Y0, Z0), (X0, Y1, Z0)], c, on=face(True), name='front')
    s.quad([(X0, Y1, Z1), (X0, Y0, Z1), (X1, Y0, Z1), (X1, Y1, Z1)], c, on=face(False), name='back')
    for lo, hi in (((9, Y0, Z0), (mx0, Y1, Z1)), ((X0, Y0, Z0), (9, Y1, 11)), ((X0, Y0, 25), (9, Y1, Z1)), ((X0, Y0, 11), (9, 11, 25)), ((X0, 40, 11), (9, Y1, 25))):
        s.body(lo, hi)
    s.body((mx1, Y0, Z0), (X1, Y1, Z1)), s.body((mx0, my1, Z0), (mx1, Y1, Z1)), s.body((mx0, Y0, Z0), (mx1, my0, Z1))

    def flank(p):
        p.lay(tone('#5f686a'), p.box(-9, (Y1 - 9.6) * 2, 999, 999, .3), .5 + (p.cloud(14, 'p', octaves=3) - .5) * .12)
        p.lift(-p.box(-9, (Y1 - 9.6) * 2, 999, (Y1 - 9.6) * 2 + .8, .2) * .12)
        for v in (p.w / 3, p.w * 2 / 3):
            seam(p, v, 0, v, p.h, .9, .1)
        for i in range(3):
            for v in (12, p.h - 24):
                p.lay('#3a4041', p.box(p.w / 3 * i + 2.4, v, p.w / 3 * i + 4.4, v + 4, .3)), p.lift(p.box(p.w / 3 * i + 2.8, v + .4, p.w / 3 * i + 4, v + 1.2, .2) * .16)
        vent(p, p.w * 2 / 3 + 5, p.h - 40, p.w - 5, p.h - 28, 2.4)
        low(p)
    s.quad([(X1, Y1, Z1), (X1, Y0, Z1), (X1, Y0, Z0), (X1, Y1, Z0)], c, on=flank, name='flank')
    # the open flank: a frame round the bay where the tube sits
    bz0, bz1, by0, by1 = 11, 25, 11, 40

    def open_flank(p):
        z, y = (lambda v: (v - Z0) * 2), (lambda v: (Y1 - v) * 2)
        p.lay(tone('#5f686a'), p.box(-9, y(9.6), 999, 999, .3), .5 + (p.cloud(14, 'p', octaves=3) - .5) * .12)
        p.lift(-p.box(-9, y(9.6), 999, y(9.6) + .8, .2) * .12)
        seam(p, z(26.4), 0, z(26.4), p.h, .9, .1)
        vent(p, z(30), y(20), z(38), y(13), 2.4)
        p.lay('#3a4041', p.box(z(38.4), y(32), z(39.4), y(29.8), .3))
        warn(p, z(33.4), y(36), 5)
        low(p)
        p.cut(p.box(z(bz0), y(by1), z(bz1), y(by0), .05))
    s.quad([(X0, Y1, Z0), (X0, Y0, Z0), (X0, Y0, Z1), (X0, Y1, Z1)], c, on=open_flank, name='open flank')
    dp = X0 + 7
    for q in ([(X0, by1, bz0), (dp, by1, bz0), (dp, by1, bz1), (X0, by1, bz1)], [(X0, by0, bz1), (dp, by0, bz1), (dp, by0, bz0), (X0, by0, bz0)],
              [(X0, by1, bz1), (dp, by1, bz1), (dp, by0, bz1), (X0, by0, bz1)], [(dp, by1, bz0), (X0, by1, bz0), (X0, by0, bz0), (dp, by0, bz0)]):
        _inside_quad(s, q, (X0 + 3, 25, 18), 'iron')

    def works_(p):
        p.lift((p.cloud(12, 'w', octaves=3) - .5) * .08)
        for i in range(5):
            panel(p, 3, 4 + i * 6, 13, 8.4 + i * 6, '#4c5a52', .06)
            for j in range(3):
                p.lay(('#8b8a7c', '#2a2f30', '#7f5a49')[(i + j) % 3], p.box(4 + j * 3, 5 + i * 6, 5.8 + j * 3, 7.2 + i * 6, .2) * .8)
        p.lay('#7a4a40', p.draw(lambda d, at: [d.line([at(13, 6 + i * 6), at(18 + i * 1.4, 10 + i * 5), at(17 + i * 1.6, 44)], fill=255, width=4) for i in range(4)], .15) * .8, .4)
        panel(p, 4, 38, p.w - 4, p.h - 5, '#70766f', .08)
        vent(p, 7, 42, p.w - 7, p.h - 9, 2)
    s.quad([(dp, by1, bz0), (dp, by0, bz0), (dp, by0, bz1), (dp, by1, bz1)], 'iron', on=works_, name='works', keep=True)
    s.tube([(5.6, 12, 22), (4.2, 11.2, 20), (.8, 6, 19.4), (.4, .5, 18), (1.6, .4, 14)], .4, 'rubber', sides=4)
    with s.turned(('y', 64, (X0, 0, bz1))):                             # its door, swung back
        s.box((X0 - .7, by0 - .4, bz0 - .4), (X0, by1 + .4, bz1), c, on={'west': lambda p: (vent(p, 5, p.h - 16, p.w - 5, p.h - 5, 2.4), warn(p, p.w / 2, 13, 5), rusty(p, near(p, 3, 's'), .5), p.lay('#3a4041', p.box(3, p.h * .45, 5, p.h * .45 + 5, .3))), 'east': lambda p: (p.lift(-.04), frame(p, 3, 3, p.w - 3, p.h - 3, .8, .1))})
    # the roof with its beacon
    s.box((X0 - .4, Y1, Z0 - .4), (X1 + .4, Y1 + 1.4, Z1 + .4), d_, keep=True, on={'up': lambda p: (p.lay(DUST, .1 + .5 * p.cloud(18, 'dust', octaves=4), .5), [seam(p, p.w * v, 0, p.w * v, p.h, .9, .1) for v in (.33, .66)], bolts(p, 2, 16, .8)) and None})
    s.cyl('y', (8, 12), 1.5, Y1 + 1.4, Y1 + 2.0, 'iron', sides=8)
    s.cyl('y', (8, 12), 1.15, Y1 + 2.0, Y1 + 4.2, 'coat:#8a5a2e', sides=8, r2=.9, on=lambda p: p.lift(p.every(1.4, .6, 'x') * .06))
    # inside the mouth
    for q in ([(mx0, my0, Z0), (mx0, my1, Z0), (mx0, my1, Z1), (mx0, my0, Z1)], [(mx1, my0, Z0), (mx1, my1, Z0), (mx1, my1, Z1), (mx1, my0, Z1)], [(mx0, my1, Z0), (mx1, my1, Z0), (mx1, my1, Z1), (mx0, my1, Z1)]):
        _inside_quad(s, q, (24, 20, 24), 'coat:#4b5254', on=lambda p: p.lift(-.10))
    # the belt right through, its frame out at both ends
    belt = lambda p: (p.lift(step(np.abs(p.x - p.w / 2), p.w * .4, 0) * .03), [p.lift(p.box(x, -9, x + .7, 999, .3) * .05 * step(p.cloud(14, 'sc', x, octaves=2, stretch=3), .4, .8)) for x in (6, 13, 17)], p.lift(-p.box(-9, 60, 99, 61, .2) * .12 + p.box(-9, 61, 99, 61.8, .2) * .05)) and None
    s.box((18.6, 10.0, .4), (29.4, 11, 47.6), 'belt', only=('up', 'down'), on={'up': belt}, keep=True)
    for x0, x1 in ((17.2, 18.6), (29.4, 30.8)):
        for z0, z1 in ((0, Z0), (Z1, 48)):
            s.box((x0, 8.2, z0), (x1, 11.7, z1), 'coat:#7e8a86', on={'side': lambda p: (p.lift(p.box(-9, 0, 99, 1.1, .2) * .05 - p.box(-9, 1.1, 99, 2.2, .3) * .1), bolts(p, 1.6, r=.7))})
        s.box((x0, my0, Z0), (x1, 11.7, Z1), 'coat:#7e8a86', only=('up', 'west', 'east'), hollow=True)
    for z in (1.4, 46.6):
        s.cyl('x', (9.5, z), 1.4, 18.6, 29.4, 'belt', sides=8, caps=(False, False))
        for x in (17.4, 29.4):
            s.box((x, 1, z - .7 if z < 9 else z - .9), (x + 1.2, 8.2, z + .7), 'coat:#7e8a86', skip=('up', 'down'))
            s.box((x - .6, 0, z - 1.2), (x + 1.8, 1, z + 1.2), 'old', skip=('down',))
    s.box((mx0, my0, Z0), (mx1, my0 + .05, Z1), 'dark', only=('up',), hollow=True)
    # leaded strips
    for z, keep in ((Z0 + 1.2, (0, 1, 2, 4, 5, 6)), (Z0 + 2.6, (0, 2, 3, 5, 6)), (Z1 - 1.4, (0, 1, 2, 3, 5, 6))):
        for i in keep:
            x = mx0 + .2 + i * 2.4
            lean = {(1, 0): (0, 3.4), (4, 0): (1.2, -2.2)}.get((i, 0 if z < 9 else 1), (0, (i % 3 - 1) * .35))
            y1_ = 12.0 if (i, z) != (2, Z0 + 1.2) else 21
            s.quad([(x + 2.3, my1, z), (x + 2.3 + lean[0], y1_, z - lean[1]), (x + lean[0], y1_, z - lean[1]), (x, my1, z)], 'rubber', both=True, name='strip',
                   on=lambda p, i=i: (p.lift(-p.box(p.w - .9, -9, 99, 999, .3) * .08 + p.box(0, -9, .8, 999, .3) * .06), p.lift((i % 2) * .03), p.lay(DUST, step(p.y, p.h * .5, p.h) * .25, .5)))
    s.box((mx0, my1 - 1.0, Z0 + .4), (mx1, my1, Z0 + 1.1), 'zinc', only=('north', 'down'), on={'north': lambda p: bolts(p, .9, 5, .6)})
    # feet
    for x in (5, 36):
        for z in (10, 36):
            s.cyl('y', (x + 1, z + 1), .8, 1, 4, 'zinc', sides=6, caps=(False, False))
            s.cyl('y', (x + 1, z + 1), 1.8, 0, 1, 'iron', sides=8, caps=(False, True))
    # the watcher's desk on the right hand
    s.box((41.6, 0, 11), (47, 1.2, 30), 'iron', skip=('down', 'west'))
    s.box((41, 1.2, 10), (47.4, 14.2, 31), c, skip=('west', 'down'), on={'east': lambda p: (seam(p, p.w / 2, 0, p.w / 2, p.h, .9, .1), vent(p, 6, p.h - 10, p.w / 2 - 5, p.h - 4, 2.2), low(p)), 'north': low, 'south': low})
    s.quad([(47.4, 14.2, 31), (47.4, 14.2, 10), (41, 17, 10), (41, 17, 31)], d_, on=None, name='desk')
    for z, out in ((10, -1), (31, 1)):
        s.flat([(41, 14.2, z), (47.4, 14.2, z), (41, 17, z)], (0, 0, out), c, name='cheek')
    with s.turned(('z', -23.6, (41, 17.02, 20))):
        s.box((42.2, 16.9, 12), (47, 17.5, 21), 'plastic:black', skip=('down',), on={'up': lambda p: [p.lift(p.box(1 + i * 1.9, 1 + j * 2, 2.4 + i * 1.9, 2.4 + j * 2, .2) * .1) for i in range(4) for j in range(8)] and None})
        s.box((42.4, 16.9, 23), (46.8, 17.4, 29.6), 'iron', skip=('down',), on={'up': lambda p: (lamp(p, 2.6, 3, 1.4, 'red'), lamp(p, 2.6, 7, 1.0, 'green'), lamp(p, 6, 3, 1.0, 'yellow'), [panel(p, 5, 5.6 + i * 2.2, 8, 7.2 + i * 2.2, '#8f9188', .06) for i in range(3)]) and None})
    with s.turned(('y', 12, (43, 0, 20))):                              # the picture tube, knocked askew
        s.box((41.6, 17.2, 13.6), (43.0, 19.4, 26), 'iron')
        s.box((41.2, 19.0, 12.6), (44.4, 30.2, 27.2), 'plastic:grey', on={'east': lambda p: (panel(p, 2, 2, p.w - 2, p.h - 3.4, '#1c2021', .1), dead_screen(p, 3, 3, p.w - 3, p.h - 4.4, True, 'xray')), 'up': lambda p: p.lay(DUST, .2 + .4 * p.cloud(9, 'd', octaves=3), .5)})
    k.big('xray_tunnel', (3, 3, 3), s, shape=[(2, 4, 7, 15, 44, 41), (33, 4, 7, 41, 44, 41), (15, 31, 7, 33, 44, 41), (15, 4, 7, 33, 11, 41), (17, 0, 0, 31, 12, 7), (17, 0, 41, 31, 12, 48), (41, 0, 10, 48, 17, 31), (41, 17, 12, 45, 30, 28)])
    k.show('checkpoint', *[(f'xray_tunnel[facing=north,part={x + 3 * (y + 3 * z)}]', x, y, z) for x in range(3) for y in range(3) for z in range(3)], *[('conveyor_belt[facing=west]', 1, 0, -1 - i) for i in range(3)], *[('conveyor_belt[facing=west]', 1, 0, 3 + i) for i in range(2)])


def _inside_quad(s: Solid, q, eye, mat_: str, on=None, name: str = 'inner') -> None:
    """A quad turned to face the point {@code eye}, which others may not hide (it lies on masses that are not drawn)."""
    a = [np.array(v, float) for v in q]
    n = np.cross(a[1] - a[0], a[3] - a[0])
    if n @ (np.array(eye, float) - np.mean(a, 0)) < 0:
        a = a[::-1]
    s.quad([tuple(v) for v in a], mat_, on=on, name=name, keep=True)


@makes('ct_scanner')
def ct_scanner(k):
    """A hospital's scanner. Half of the cover is on its hinges yet and hangs open, so that the ring shows inside with its tube, its
    detectors and their cables; the bed still reaches into the bore, its mattress split; the display above is dead."""
    s = Solid('ct_scanner', even=True)
    c, d_ = 'shell:#aeb0a8', 'shell:#6d797c'
    cx, cy, r0, r1 = 24, 22.4, 14.6, 11.2
    z0, z1 = 21, 41
    out = [(3, 1.5), (3, 35), (10, 43.4), (38, 43.4), (45, 35), (45, 1.5)]
    n = 16
    at = lambda i, r: (cx + r * math.cos(2 * math.pi * i / n - math.pi / 2), cy + r * math.sin(2 * math.pi * i / n - math.pi / 2))

    out_of = lambda p, x, y: flats(p, x, y, n)

    def face(p, half: int = 0, back: bool = False):
        """Half a cover (or a whole one, at the back): a seam, a darker band along its foot, the funnel's edge."""
        x, y = p.at(cx, cy, z0)
        d = np.hypot(p.x - x, p.y - y) / 2
        _, foot = p.at(cx, 6.5, z0)
        p.lay(tone('#6d797c'), p.box(-9, foot, 999, 999, .3), .5 + (p.cloud(16, 'p', octaves=3) - .5) * .12)
        p.lift(-p.box(-9, foot, 999, foot + .9, .2) * .12)
        p.lay(GRIME, step(d, r0 + 4.4, r0 + 2) * .25, .5)
        p.lay(GRIME, step(p.y, p.h * .6, p.h) * p.cloud(18, 'kick', octaves=3) * .5, .4)
        p.lay('#8d8468', p.runs('damp', count=2, top=0, length=(20, 46), width=(4, 9), soft=.9) * .18)
        p.lift(-p.box(-9, -9, 1, 999, .2) * .07 - p.box(p.w - 1, -9, 999, 999, .2) * .07)
        if back:
            seam(p, x, 0, x, p.h, 1, .1)
            vent(p, x - 39.6, foot - 30, x - 34.6, foot - 6, 2.6), vent(p, x + 34.6, foot - 30, x + 39.6, foot - 6, 2.6)
            bolts(p, 3, 18, .9)
        p.cut(step(out_of(p, x, y), r0 + 1.2, r0 + 1))
    # the fixed half (on the right hand of one who looks at it from behind the bed), the back, the shell round it
    s.flat([(cx, 1.5, z0), (45, 1.5, z0), (45, 35, z0), (38, 43.4, z0), (cx, 43.4, z0)], (0, 0, -1), c, name='front', on=lambda p: (face(p), warn(p, *p.at(40.9, 32.4, z0), 4.6, 'trefoil'),
           [(panel(p, p.at(44.4, 27, z0)[0], p.at(42, 27, z0)[1], p.at(41.4, 27, z0)[0], p.at(42, 17.5, z0)[1], '#6d797c', .08)), [lamp(p, p.at(43.5 - (i % 2) * 1.2, 0, 0)[0], p.at(0, 25.8 - (i // 2) * 1.7, 0)[1], 1.0, ('green', 'off', 'yellow', 'off', 'off', 'red', 'off', 'off')[i] if i in (0, 2, 5) else 'red') for i in (0, 2, 5)]]) and None)
    s.flat([(x, y, z1) for x, y in out], (0, 0, 1), c, name='back', on=lambda p: face(p, back=True))

    def shell(p):
        seam(p, p.w * .5, 0, p.w * .5, p.h, 1.2, .12)
        p.lay('#8d8468', p.runs('damp', count=3, top=0, length=(20, 50), width=(4, 10), soft=.9) * .16)

    def side(p):
        shell(p)
        foot = p.h - 10
        p.lay(tone('#6d797c'), p.box(-9, foot, 999, 999, .3), .5)
        p.lift(-p.box(-9, foot, 999, foot + .9, .2) * .12)
        vent(p, p.w * .5 + 5, foot - 24, p.w - 5, foot - 8, 2.6)
    for a, b in zip(out, out[1:]):
        steep = a[0] == b[0]
        away = np.array((-(b[1] - a[1]), b[0] - a[0], 0.0))
        s.flat([(*a, z0), (*b, z0), (*b, z1), (*a, z1)], away, c, on=side if steep else (lambda p: (shell(p), p.lay(DUST, .15 + .4 * p.cloud(14, 'dust', octaves=3), .5))), both=a[0] < cx and b[0] <= 38, name='shell')
    # hidden mass for shade: all but the open half
    s.body((cx, 1.5, z0 + .2), (45, 7, z1 - .2)), s.body((40, 7, z0 + .2), (45, 35, z1 - .2)), s.body((3, 1.5, 30), (cx, 7, z1 - .2)), s.body((3, 7, 30), (8, 35, z1 - .2)), s.body((10, 38, 30), (38, 43, z1 - .2))
    s.box((4, 0, 23), (44, 1.5, 40), 'iron', skip=('down', 'up'))
    # the bore: a funnel, a barrel, a funnel
    for i in range(n):
        half = i >= n / 2                                               # these lie on the open half: no funnel, a bare edge
        for za, ra, zb, rb, m in ((z0 - .25, r0, z0 + 4.4, r1, c), (z0 + 4.4, r1, z1 - 4.4, r1, 'shell:#9ea19a'), (z1 - 4.4, r1, z1 + .25, r0, c)):
            if half and za < z0:
                continue
            (a0, b0), (a1, b1), (c0, e0), (c1, e1) = at(i, ra), at(i + 1, ra), at(i, rb), at(i + 1, rb)
            line = za == z0 + 4.4
            _inside_quad(s, [(a0, b0, za), (a1, b1, za), (c1, e1, zb), (c0, e0, zb)], (cx, cy, (za + zb) / 2), m, name='bore',
                         on=(lambda p: p.lift(-p.box(-9, p.h * .46, 999, p.h * .54, .4) * .22)) if line else None)

    def rim(which, z, way):
        """A flat band that covers a cover's cut edge."""
        for i in which:
            (a0, b0), (a1, b1), (c0, e0), (c1, e1) = at(i, r0), at(i + 1, r0), at(i, r0 + 2.3), at(i + 1, r0 + 2.3)
            _inside_quad(s, [(a0, b0, z), (a1, b1, z), (c1, e1, z), (c0, e0, z)], (cx, cy, z + way * 60), 'shell:#8e9490', name='rim')
    rim(range(n // 2), z0 - .25, -1), rim(range(n), z1 + .25, 1)
    # what the open half shows
    dz = 27.6

    def gut(p):
        x, y = p.at(cx, cy, dz)
        d = np.hypot(p.x - x, p.y - y) / 2
        p.lift((p.cloud(16, 'gut', octaves=3) - .5) * .08)
        p.lift(step(np.abs(d - 17.6), .5, .2) * .12 - step(np.abs(d - 18.6), .5, .2) * .14)
        p.lay('#56605c', step(d, 17.4, 17.2) * step(d, 11.4, 11.6) * .7, .5)
        for q in range(0, 360, 15):
            p.lay('#8b8f88', p.disc(x + math.cos(math.radians(q)) * 33.4, y + math.sin(math.radians(q)) * 33.4, .9) * .8)
        p.cut(step(out_of(p, x, y), r1 + .5, r1 + .35))
    s.flat([(3.2, 1.6, dz), (cx, 1.6, dz), (cx, 43.3, dz), (10, 43.3, dz), (3.2, 35, dz)], (0, 0, -1), 'iron', on=gut, name='gut')
    for way, end in ((1, 43.3), (-1, 1.6)):                              # where the fixed half is cut through
        s.flat([(cx + .01, end, z0 + .1), (cx + .01, end, dz), (cx + .01, cy + way * r1, dz), (cx + .01, cy + way * r1, z0 + 4.4), (cx + .01, cy + way * r0, z0 + .1)], (-1, 0, 0), d_, name='edge')
    hoop_ = [i for i in range(n) if i >= n / 2]
    for i in hoop_:                                                     # the ring that turned
        for ra, za, rb, zb, m in ((r1, 24.4, 13.4, 24.4, 'zinc'), (13.4, 24.4, 13.4, dz, 'steel'), (r1, 24.4, r1, z0 + 4.4, 'steel')):
            (a0, b0), (a1, b1), (c0, e0), (c1, e1) = at(i, ra), at(i + 1, ra), at(i, rb), at(i + 1, rb)
            far = (cx, cy, -40) if ra != rb else ((cx, cy, 26) if ra < 13 else tuple(3 * np.array((*at(i + .5, 13.4), 26)) - 2 * np.array((cx, cy, 26))))
            _inside_quad(s, [(a0, b0, za), (a1, b1, za), (c1, e1, zb), (c0, e0, zb)], far, m, name='ring')
    # its tube, at one o'clock; the detectors opposite; boxes between
    turn = lambda deg: s.turned(('z', deg, (cx, cy, 0)))
    with turn(38):
        s.cyl('z', (cx, cy + 16.6), 3.0, 22.4, dz, 'coat:#8f7f58', sides=8, caps=(True, False), cap=lambda p: (bolts(p, p.w * .2, r=.8), p.lift(-p.disc(p.w / 2, p.h / 2, 2.4) * .2)))
        s.box((cx - 1.8, cy + 13.2, 23.4), (cx + 1.8, cy + 14.4, dz), 'copper', skip=('down', 'south'))
    for deg in (118, 134, 150):
        with turn(deg):
            s.box((cx - 2.6, cy + 13.6, 23.2 + (deg - 118) / 80), (cx + 2.6, cy + 17.2, dz), 'coat:#53645a', skip=('south',), on={'north': lambda p: ([p.lay('#a8a48e', p.box(1 + i * 2.2, 2, 2.2 + i * 2.2, p.h - 2, .2) * .7) for i in range(4)] and None)})
    with turn(76):
        s.box((cx - 3, cy + 14.2, 23.8), (cx + 3, cy + 18.4, dz), 'coat:#7b8079', skip=('south',), on={'north': lambda p: (vent(p, 2, 1.6, p.w - 2, p.h - 1.6, 2), bolts(p, 1, r=.5))})
    s.tube([(cx - 11, cy + 16, 24.6), (cx - 15.6, cy + 13, 23.4), (cx - 18.4, cy + 6, 24.2), (cx - 17.6, cy - 2, 23.6), (cx - 14, cy - 11, 23.8), (cx - 15.4, 4, 24.6)], .5, 'cloth:#7a4a40', sides=4)
    s.tube([(cx - 9, cy + 18.6, 25), (cx - 16.8, cy + 15, 24.6), (cx - 19.4, cy + 4, 25), (cx - 18.6, 8, 25.2), (cx - 12, 3.4, 23.2), (cx - 9, 1.8, 21.4), (cx - 11, .5, 19)], .45, 'rubber', sides=4)
    # the open half of the cover
    with s.turned(('y', 62, (3, 0, z0))):
        pts = [(3, 1.7), (cx - .2, 1.7), (cx - .2, 43.2), (10, 43.2), (3, 35)]
        s.flat([(x, y, z0) for x, y in pts], (0, 0, -1), c, name='lid', on=lambda p: face(p))
        s.flat([(x, y, z0 + 1.2) for x, y in pts], (0, 0, 1), d_, name='lid inside', on=lambda p: (p.lift(-.06), [p.lift(p.box(-9, v, 999, v + 1.4, .3) * .05) for v in (14, 40, 66)], p.cut(step(out_of(p, *p.at(cx, cy, z0 + 1.2)), r0 + 1.2, r0 + 1))) and None)
        for a, b in (((cx - .2, cy + r0), (cx - .2, 43.2)), ((cx - .2, 1.7), (cx - .2, cy - r0)), ((10, 43.2), (cx - .2, 43.2)), ((3, 35), (10, 43.2)), ((3, 1.7), (cx - .2, 1.7))):
            m_ = np.mean((a, b), 0)
            _inside_quad(s, [(*a, z0), (*b, z0), (*b, z0 + 1.2), (*a, z0 + 1.2)], (m_[0] + (20 if a[0] == b[0] else 0), m_[1] + (0 if a[0] == b[0] else 30 if m_[1] > 20 else -30), z0 + .6), c, name='lid edge')
        rim(hoop_, z0 - .25, -1), rim(hoop_, z0 + 1.45, 1)
        for i in hoop_:
            (a0, b0), (a1, b1) = at(i, r0), at(i + 1, r0)
            a0, a1 = min(a0, cx - .2), min(a1, cx - .2)
            _inside_quad(s, [(a0, b0, z0 - .25), (a1, b1, z0 - .25), (a1, b1, z0 + 1.45), (a0, b0, z0 + 1.45)], (cx, cy, z0 + .6), c, name='lid bore')
    # the display over the bore
    s.box((cx + 1, 37.8, 19.8), (cx + 13, 42.2, z0), 'plastic:black', skip=('south',), on={'north': lambda p: (dead_screen(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, True, 'ct'))})
    # the bed
    s.box((17, 0, 1.5), (31, 1.6, 18.5), d_, skip=('down',))
    s.box((18.6, 1.6, 3), (29.4, 10.4, 17), c, skip=('up', 'down'), on={'side': lambda p: ([p.lift(-p.box(-9, y, 999, y + .8, .2) * .1 + p.box(-9, y + .8, 999, y + 1.5, .2) * .04) for y in np.arange(3, p.h - 2, 3.2)], p.lay(GRIME, near(p, 6, 's') * .4, .4)) and None})
    s.box((17.4, 10.4, 1), (30.6, 12.4, 20), d_, on={'side': lambda p: (p.lift(-p.box(-9, p.h - 1, 999, 999, .2) * .08), p.lay('#2a2f30', p.box(6, 1, 14, 3, .2) * .7))})

    def pad(p):
        for v in (.3, .62):
            seam(p, 0, p.h * v, p.w, p.h * v, 1, .08)
        m = step(np.abs(p.x - p.w * .42 - np.sin(p.y * .4) * 1.4), 2.4, 1.6) * step(p.y, p.h * .66, p.h * .7) * step(p.y, p.h * .9, p.h * .84)
        p.lift(-p.shift(m, -.9, 0) * .12)
        p.lay(tone('#a89a72'), m, .5 + (p.cloud(3, 'foam', octaves=2) - .5) * .4)
        p.lay('#4a3a30', p.patches(.2, 16, 'stain', edge=.3) * .45, .5)
        p.lay(DUST, .1 + .2 * p.cloud(14, 'dust', octaves=3), .5)
    s.box((17.8, 12.4, .6), (30.2, 13.4, 37), 'shell:#9ea19a')
    for x0, x1 in ((16.6, 17.8), (30.2, 31.4)):
        s.box((x0, 12.6, .6), (x1, 14.6, 37), 'shell:#9ea19a')
    s.box((18.2, 13.4, 1.4), (29.8, 14.8, 31), 'vinyl:#434f56', skip=('down',), on={'up': pad})
    s.box((20.4, 14.8, 25.4), (27.6, 16.6, 30.4), 'vinyl:#434f56', skip=('down',))
    s.tube([(18.4, 14.9, 10), (16.2, 14.7, 9.4), (15.9, 10, 9), (15.5, 6.4, 9.4)], .4, 'cloth:#6b6a58', sides=4)
    s.box((30.8, 9.2, 4), (32.2, 12.2, 9), 'plastic:grey', on={'east': lambda p: ([lamp(p, 2.4 + i * 2.6, 3, .9, q) for i, q in enumerate(('green', 'yellow', 'red'))]) and None})
    k.big('ct_scanner', (3, 3, 3), s, shape=[(3, 0, 21, 12.5, 40, 41), (35.5, 0, 21, 45, 40, 41), (3, 33.6, 21, 45, 43.5, 41), (3, 0, 21, 45, 11, 41), (16.5, 0, 0.5, 31.5, 15, 38)])


@makes('marine_engine')
def marine_engine(k):
    """A ship's diesel, six in line, higher than a man: heads in a row with their covers (one lies on the grating, its rockers bare), the
    injectors' pipes looping up to them, the lagged exhaust along one side to the turbocharger at the after end, the charge air along the
    other, doors all along the crankcase with one off, pumps and gauges at the fore end. Oil under all of it."""
    s = Solid('marine_engine', even=True)
    e, hd, bed_ = f'coat:{ENGINE}', 'coat:#77847a', 'coat:#4f5a51'
    grn, blu = 'coat:#64756a', 'coat:#5d6b6c'
    zc = [18 + 12 * i for i in range(6)]

    def oil(p):
        n_ = p.cloud(26, 'pool', octaves=4)
        a, b = (1 - np.clip(np.minimum(v, w - v) / 16, 0, 1) for v, w in ((p.x, p.w), (p.y, p.h)))
        m = step(n_ * .75 + np.clip(1 - np.hypot(a, b), 0, 1) * .42, .66, .7)
        p.lift(step(p.cloud(12, 'sheen', octaves=2), .5, .9) * .06)
        p.cut(1 - m)
    s.quad([(1.2, .12, 3), (1.2, .12, 93), (46.8, .12, 93), (46.8, .12, 3)], 'oil', on=oil, name='oil')

    def bed(p):
        rusty(p, near(p, 6, 's') * .9, .5, 14)
        for v in np.arange(8, p.w - 4, 24 if p.w > 80 else 14):
            p.lay('#2d3532', p.box(v, 2.6, v + 3, 6, .3) * .7)
            bolt(p, v + 1.5, 9, 1.4, OLD)
        p.lay(OIL, step(p.cloud(18, 'oil', octaves=4), .5, .85) * .6, .5)
    s.box((7.5, 0, 6), (40.5, 5, 90), bed_, skip=('down',), on={'side': bed, 'up': lambda p: p.lay(OIL, step(p.cloud(16, 'o', octaves=3), .3, .8) * .7, .5)})
    # the crankcase; on the west one door is off
    o0, o1 = 49.0, 59.0

    def case(p):
        weep(p, [x + 3 for x in np.arange(6, p.w, 24)], 0, (8, 22), (2, 5), OIL, .55)
        rusty(p, near(p, 3, 's') * .7, .45, 14)
        p.lift(-p.box(-9, 1.6, 999, 2.4, .2) * .08)
    for z0, z1 in ((8, o0), (o1, 88)):
        s.box((11, 5, z0), (37, 17.4, z1), e, skip=('down', 'up'), on={'side': case})
    s.box((18, 5, o0), (37, 17.4, o1), e, only=('west', 'east'), on={'west': lambda p: (p.lay('#121514', np.full_like(p.x, .75), .5), p.lift(p.disc(p.w * .5, p.h * .5, 9, .5) * .07), p.lift(-p.disc(p.w * .5, p.h * .5, 6, .5) * .06)), 'east': case})
    s.box((11, 5, o0), (18, 6.6, o1), bed_, only=('up', 'west')), s.box((11, 15.8, o0), (18, 17.4, o1), e, only=('down', 'west'))
    s.cyl('z', (15.4, 11.2), 3.3, o0 + 1, o0 + 3.2, 'steel', sides=8, cap=lambda p: p.lift(-p.disc(p.w * .5, p.h * .3, 2.2) * .2))       # a web of the crankshaft and a rod
    s.cyl('z', (15.4, 11.2), 3.3, o1 - 3.2, o1 - 1, 'steel', sides=8)
    s.cyl('z', (15.4, 12.6), 1.4, o0 + 3.2, o1 - 3.2, 'zinc', sides=6, caps=(False, False))
    with s.turned(('z', -10, (15.4, 12.6, 0))):
        s.box((14.2, 11, o0 + 4), (16.6, 17, o1 - 4), 'steel', skip=('up', 'down'))

    def door(p):
        frame(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, .7, .05)
        bolts(p, 1.4, 7, .8, ZINC)
        p.lift(p.box(p.w * .5 - 3, p.h * .5 - .7, p.w * .5 + 3, p.h * .5 + .7, .2) * .14 - p.box(p.w * .5 - 3, p.h * .5 + .7, p.w * .5 + 3, p.h * .5 + 1.6, .2) * .12)
        p.lay(OIL, near(p, 3, 's') * .5, .5)
    for i, z in enumerate(zc):
        for x0, x1, f in ((10.2, 11, 'east'), (37, 37.8, 'west')):
            if i == 3 and x0 < 20:
                continue
            s.box((x0, 7, z - 4.6), (x1, 15.6, z + 4.6), hd, skip=(f,), on={'west' if x0 < 20 else 'east': door})
    with s.turned(('z', -17, (7, 0, 0)), ('x', 4, (5, 0, 54))):          # that door, leaned against the bed
        s.box((5.8, .3, 45.4), (6.6, 9.0, 54.6), hd, on={'west': door})
    s.box((10, 17.4, 7), (38, 18.8, 89), e, skip=('down',), on={'side': lambda p: (bolts(p, 1.4, 6, .8, OLD), p.lay(OIL, step(p.cloud(14, 'o', octaves=3), .5, .85) * .5, .5)), 'up': lambda p: p.lay(OIL, step(p.cloud(14, 'o', octaves=3), .3, .8) * .6, .5)})

    def block(p):
        for v in range(0, 160, 24):
            p.lift(p.box(v - 1.4 + 0, 2, v + 1.4, p.h, .3) * .035 - p.box(v + 1.4, 2, v + 2.4, p.h, .3) * .07)
        weep(p, [12 + 24 * i + (i * 7) % 9 - 4 for i in range(6)], 0, (10, 24), (2.4, 6), OIL, .6)
        rusty(p, step(p.cloud(22, 'r', octaves=3), .6, .9) * .7, .35, 10)
    s.box((13.5, 18.8, 11), (34.5, 28, 85), e, skip=('down',), on={'side': block, 'up': lambda p: p.lay(OIL, np.full_like(p.x, .4), .5)})
    # six heads
    for i, z in enumerate(zc):
        s.box((16, 28, z - 5.3), (32, 32, z + 5.3), hd, skip=('down',), on={'side': lambda p: (bolts(p, 1.4, 6, .7, OLD), rusty(p, near(p, 3, 's') * .8, .5, 8)), 'up': lambda p: (bolts(p, 2, 9, 1.1, OLD), p.lay(OIL, step(p.cloud(9, 'o', octaves=3), .4, .8) * .6, .5))})
        if i != 3:
            hood(s, (17.6, 32, z - 4.2), (30.4, 36.8 if i != 1 else 36.4, z + 4.2), (1.4, 1.0), e, on=lambda p: (p.lay(OIL, near(p, 4, 's') * p.cloud(7, 'o', octaves=3) * .7, .5), rusty(p, near(p, 2, 'n') * .6, .4)),
                 top=lambda p: (bolt(p, p.w * .28, p.h * .5, 1.2, ZINC), bolt(p, p.w * .72, p.h * .5, 1.2, ZINC), p.lay(DUST, .1 + .3 * p.cloud(8, 'd', octaves=3), .5)))
        else:                                                           # its cover is off: shaft, rockers, springs
            s.cyl('x', (34.4, z), .7, 18.4, 29.8, 'steel', sides=6)
            for x in (19.6, 23.4, 27.2):
                s.box((x - .5, 32, z - .7), (x + .5, 34.4, z + .7), 'steel', skip=('down', 'up'))
            for x in (21.4, 25.4, 28.8):
                with s.turned(('x', 9 if x < 25 else -6, (x, 34.4, z))):
                    s.box((x - .6, 33.8, z - 3.6), (x + .6, 35.2, z + 3.6), 'zinc')
                s.cyl('y', (x, z + 3), 1.0, 32, 33.8, 'old', sides=6, caps=(False, False), on=lambda p: p.lift(-p.every(1.3, .6, 'y') * .2))
        # the pump on the side and the pipe it drives to the injector
        s.box((9.6, 18.8, z - 1.5), (12.8, 23.6, z + 1.5), 'coat:#8b8b7d', skip=('down', 'east'), on={'side': lambda p: (bolts(p, 1.2, r=.6), p.lay(OIL, near(p, 4, 's') * .7, .5))})
        s.tube([(12.7, 23.4, z + .4), (13.3, 27, z + 2.6), (14.6, 32.8, z + 2.6), (18.8 if i != 3 else 17.4, 33.8 if i != 3 else 32, z + 1.2)], .4, 'zinc', sides=3)
        # its exhaust branch
        s.box((32, 28.4, z - 2), (36.6, 31.4, z + 2), 'old', skip=('west', 'east'), on={'side': lambda p: p.lift(-p.every(3, .8, 'x', 1) * .08)})
    # charge air along the west
    s.box((7.2, 24.2, 13), (12.6, 29.2, 86), 'coat:#8a9086', on={'side': lambda p: ([seam(p, v, 0, v, p.h, 1.2, .1) for v in range(26, 146, 48)], [bolts(p, 1.4, 12, .7)], weep(p, [17 + i * 24 + (i * 5) % 7 for i in range(6)], 3, (3, 7), (1.4, 4), OIL, .4), rusty(p, near(p, 2, 's') * .7, .4, 12)) and None, 'up': lambda p: (p.lay(DUST, .1 + .35 * p.cloud(14, 'd', octaves=3), .5), bolts(p, 1.4, 12, .7))})
    for z in zc:
        s.box((12.6, 25.6, z - 1.8), (16, 30.6, z + 1.8), 'coat:#8a9086', skip=('east', 'down'))
    # the lagged exhaust along the east
    wrap = lambda p: ([p.lift(-p.box(-9, v, 999, v + .9, .3) * .13 + p.box(-9, v + .9, 999, v + 1.7, .3) * .04) for v in range(6, 160, 13)], p.lay('#6a4e38', step(field(p, 'burn', 26, octaves=3), .58, .85) * .6, .5)) and None
    s.cyl('z', (39.4, 31.4), 3.7, 12, 50, 'lagging', sides=8, on=wrap, keep=True, cap=lambda p: (p.lay(OLD, np.ones_like(p.x), .5), bolts(p, p.w * .18, r=1)))
    s.cyl('z', (39.4, 31.4), 2.7, 50, 58, 'old', sides=8, caps=(False, False), on=lambda p: rusty(p, np.ones_like(p.x) * .6, .5))        # where it has come away
    s.cyl('z', (39.4, 31.4), 3.7, 58, 84, 'lagging', sides=8, on=wrap, caps=(True, False), keep=True, cap=lambda p: (p.lift((p.cloud(3, 'frayed', octaves=2) - .5) * .2)))
    s.quad([(42.9, 30.6, 50.4), (43.6, 24.2, 51.6), (43.2, 25.4, 54.4), (42.6, 31.4, 54.4)], 'lagging', both=True, name='rag')
    # the turbocharger and the pipe up from it
    snail = lambda p: (rusty(p, np.ones_like(p.x) * .5, .5, 10), p.lift(-step(np.abs(p.y - p.h / 2), .8, .2) * .08))
    s.cyl('z', (37.6, 31.2), 6.6, 84, 88.6, 'old', sides=10, on=snail, cap=lambda p: bolts(p, p.w * .17, r=1))
    s.cyl('z', (37.6, 31.2), 4.0, 88.6, 90.4, hd, sides=8, caps=(False, False))
    s.cyl('z', (37.6, 31.2), 5.4, 90.4, 95.4, blu, sides=10, on=lambda p: (p.lift(-p.every(3.2, 1.2, 'x') * .13), rusty(p, near(p, 2, 'ns'), .4)), cap=ringed(.62, at=.84, colour='#1c2224'))
    s.cyl('y', (41, 86.3), 3.0, 35, 45.2, 'lagging', sides=8, caps=(False, False), on=wrap)
    s.cyl('y', (41, 86.3), 4.2, 45.2, 46.6, 'old', sides=8, keep=True, on=_flange_rim, cap=ringed(.64, at=.86, colour='#121514'))
    # the cooler between it and the charge air
    s.box((9, 22.4, 86), (30, 34.8, 93), blu, on={'side': lambda p: (vent(p, 4, 4, p.w - 4, p.h - 4, 2.2), bolts(p, 1.6, 9, .8), rusty(p, near(p, 4, 's') * .9, .5, 9)), 'up': lambda p: (p.lay(DUST, .1 + .4 * p.cloud(12, 'd', octaves=3), .5), bolts(p, 1.6, 9, .8))})
    s.tube([(30, 30.4, 89.6), (33.4, 30.6, 89.6)], 1.9, hd, sides=6, ends=False)
    # flywheel and coupling
    s.cyl('z', (24, 14.2), 12.6, 88, 91.6, 'steel', sides=14, on=lambda p: (p.lift(-p.every(1.9, .9, 'x') * .2 * p.box(-9, 0, 9999, p.h * .55, .2)), p.lay(OIL, step(field(p, 'o', 20, octaves=3), .5, .9) * .5, .5)), caps=(False, True),
          cap=lambda p: (p.lift((p.cloud(14, 'c', octaves=3) - .5) * .06), [p.lift(-p.disc(p.w / 2 + math.cos(a) * p.w * .32, p.h / 2 + math.sin(a) * p.w * .32, 3.4, .4) * .2) for a in np.arange(6) * math.pi / 3], p.lift(-step(np.abs(np.hypot(p.x - p.w / 2, p.y - p.h / 2) - p.w * .44), .6, .2) * .12), rusty(p, near(p, 6), .5, 10)) and None)
    s.cyl('z', (24, 14.2), 4.4, 91.6, 95.6, 'steel', sides=8, on=_flange_rim, cap=ringed(.4, at=.74, colour='#2b2f2e'))
    # the fore end: gear case, pumps, a gauge board
    s.box((9.6, 5, 4.6), (38.4, 29.6, 8), hd, skip=('down',), on={'north': lambda p: (bolts(p, 1.8, 10, .9, OLD), frame(p, 4, 4, p.w - 4, p.h + 9, 1, .07), seam(p, 4, 17, p.w - 4, 17, 1, .1), plate(p, 23, 6.4, 33, 12, '#9a9684', 3), p.lay(OIL, p.runs('oil', xs=(20, 34, 44), top=20, length=(18, 32), width=(3, 7), soft=.8) * .6, .5), rusty(p, near(p, 4, 's') * .8, .5)), 'side': lambda p: rusty(p, near(p, 4, 's') * .8, .5)})
    s.cyl('z', (24, 12.4), 6.2, 2.4, 4.6, e, sides=10, on=_flange_rim, caps=(True, False), cap=lambda p: (bolts(p, p.w * .16, r=1.1), p.lift(-step(np.abs(np.hypot(p.x - p.w / 2, p.y - p.h / 2) - p.w * .3), .8, .2) * .1), p.lay(OIL, p.runs('oil', xs=(p.w * .5,), top=p.h * .5, length=(12, 14), width=(3, 4), soft=.7) * .6, .5)))
    s.cyl('z', (24, 12.4), 1.8, .8, 2.4, 'steel', sides=6, caps=(True, False))
    # sea water pump, low on the east; its pipe up and along
    s.cyl('z', (34.4, 12), 4.2, .9, 4.6, blu, sides=8, caps=(True, False), on=_flange_rim, cap=ringed(.45, at=.78, colour='#1b2224'))
    s.cyl('y', (38, 2.8), 1.5, 12, 19.6, blu, sides=6, caps=(False, False), on=_pipe_coat)
    s.bend((38, 19.6, 5.4), (38, 19.6, 2.8), (38, 22.2, 5.4), 1.5, blu, 2, 6)
    s.cyl('z', (38, 22.2), 1.5, 5.4, 84, blu, sides=6, caps=(False, True), on=_pipe_coat)
    for z in (5.2, 30, 60):
        s.cyl('z', (38, 22.2), 2.3, z, z + 1.6, blu, sides=6, keep=True, on=_flange_rim, cap=lambda p: bolts(p, p.w * .24, r=.6))
    for z in (24, 48, 72):
        s.box((34.5, 21.4, z - .8), (36.8, 23, z + .8), blu, skip=('west', 'east'))
    # lubricating pump and filters, west
    s.cyl('z', (14, 23), 3.0, 1.4, 4.6, grn, sides=8, caps=(True, False), cap=lambda p: (bolts(p, p.w * .2, r=.8), p.lift(-p.disc(p.w / 2, p.h / 2, 2) * .16)))
    for x in (12, 16.6):
        s.cyl('y', (x, 2.4), 1.9, 7.6, 15.2, grn if x < 14 else 'coat:#8c8a78', sides=6, on=lambda p: (p.lift(-p.box(-9, 2, 999, 3, .2) * .12), p.lay(OIL, near(p, 5, 's') * .6, .5)))
    s.tube([(14, 20, 3), (14, 17.6, 2.8), (12, 16.8, 2.4), (12, 15.2, 2.4)], .6, 'copper', sides=4)
    s.tube([(16.6, 15.2, 2.4), (16.6, 17.4, 2.4), (19.6, 18.4, 3), (19.6, 18.4, 4.6)], .6, 'copper', sides=4)
    # what lets the starting air to each cylinder, and three of its pipes
    s.cyl('z', (30.4, 24.6), 2.3, 2.4, 4.6, e, sides=8, caps=(True, False), cap=lambda p: (bolts(p, p.w * .2, r=.7), p.lift(-p.disc(p.w / 2, p.h / 2, 1.6) * .16)))
    for i, (dx, ex) in enumerate(((-1.4, 27), (0, 30), (1.4, 33))):
        s.tube([(30.4 + dx, 25.8, 3.4), (30.4 + dx * 1.6, 28.4 + i * .3, 3.2), (ex, 30.2, 5), (ex, 30.0, 12.8)], .34, 'copper', sides=3, ends=False)
    # gauges on their bracket
    for x in (18.6, 29.2):
        s.box((x, 29.6, 6), (x + .8, 32.6, 7), 'old', skip=('up', 'down'))
    with s.turned(('x', 8, (24, 31.6, 6.4))):
        s.box((16.4, 31, 5.6), (31.6, 38.6, 6.8), e, on={'north': lambda p: (dial(p, 6, 6, 4.4, -60, 60), dial(p, 15.2, 6, 4.4, 30, 60), dial(p, 24.4, 6, 4.4, -110, dead=True), [lamp(p, 5 + i * 5.2, 12.8, 1, q) for i, q in enumerate(('red', 'green', 'green', 'yellow', 'red'))], rusty(p, near(p, 2, 's') * .7, .4)) and None})
    # brackets for a gallery along the west; of its grating one length is left, and one hangs
    for z in (14, 34, 62, 84):
        s.box((2.4, 16.4, z - .6), (10, 17.4, z + .6), 'old', skip=('east',), on={'up': lambda p: bolts(p, 1.2, r=.7)})
        with s.turned(('z', 45, (9.6, 9.4, z))):
            s.box((9.2, 9.4, z - .5), (10.0, 19.2, z + .5), 'old', skip=('up', 'down'))

    def grid(p):
        m = np.maximum(p.every(3, 1.2, 'x'), p.every(4, 1.0, 'y'))
        m = np.maximum(m, 1 - p.box(1, 1, p.w - 1, p.h - 1, .1))
        p.cut(1 - m)
        rusty(p, step(p.cloud(16, 'r', octaves=3), .4, .8), .5)

    def slab(z0, z1):
        s.quad([(2.6, 18.2, z0), (2.6, 18.2, z1), (9.6, 18.2, z1), (9.6, 18.2, z0)], 'zinc', on=grid, both=True, name='grating')
        for a, b in (((2.25, 17.42, z0), (2.7, 18.3, z1)), ((9.4, 17.42, z0), (9.85, 18.3, z1))):
            s.box(a, b, 'zinc', skip=('down',))
    slab(12.6, 35)
    with s.turned(('x', -24, (6, 17.8, 84.6))):
        slab(63, 85)
    hood(s, (3.6, 18.3, 20), (9.0, 22.4, 30), (.8, 1.2), e, on=lambda p: p.lay(OIL, near(p, 4, 's') * .6, .5), top=lambda p: bolts(p, 2.4, r=1.1, colour=ZINC))      # the fourth head's cover, set down
    k.big('marine_engine', (3, 3, 6), s, shape=[(7, 0, 0, 41, 19, 96), (7, 19, 4, 43, 34, 95), (15, 34, 5, 33, 39, 86), (34, 30, 84, 46, 46, 96), (2, 16, 12, 10, 18, 36)])
