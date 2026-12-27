"""Factories, substations, and heavy chemical plant blocks: industrial lathe, heavy stamping press, high-voltage
insulator busbar, floor cable trench grate, vertical chemical synthesis reactor, rail tank car, sawtooth skylight,
and purely graphic factory safety signs.

Matches the overcast Japanese post-apocalyptic palette: desaturated yellow-green-leaning machine greys, galvanized
steel, dark brown rust weeping from bolts and joints, zero purple, and one restrained pale-cyan catalyst line on
``chemical_reactor[variant=1]``.
"""
from __future__ import annotations

import math

import numpy as np

from ..marks import bolt, bolts, panel, seam, stripes, text, vent
from ..materials import DUST, GRIME, mat, tone
from ..materials import MOSS as MOSS_
from ..surface import SS, Paint, Tone, step
from . import makes
from .facade import Front, _pane, _sheet, _sills
from .power import all_colours, disc, gauge, hoop, pilot, ring, wire
from .power import dial as dial_
from .vehicles import rust as eaten
from .works import (
    BLUE,
    CREAM,
    ENGINE,
    GREY,
    HAND,
    MACHINE,
    OIL,
    OLD,
    PALE,
    RUST,
    STEEL,
    YELLOW,
    ZINC,
    Solid as _WorksSolid,
    dial,
    flats,
    local,
    near,
    own,
    plate,
    ringed,
    rusty,
    warn,
    weep,
)


class Solid(_WorksSolid):
    """Works solid that can optionally preserve small accent hues (signs, lamps, cyan conduit) via ``all_colours``."""

    def __init__(self, name: str, keep_colours: bool = False, **kw):
        super().__init__(name, **kw)
        self.keep_colours = keep_colours

    def bake(self, mats=None):
        super().bake(mats or own)
        if self.keep_colours:
            all_colours(self)
        return self

    def _bake(self, pa, mats):
        super()._bake(pa, mats)
        if getattr(pa, 'plain', False): pa.corners = None
        if dim := getattr(pa, 'dim', 0):                                # lit by us, not by the game: _round_from
            pa.corners = 1 - (1 - (0 if pa.corners is None else pa.corners)) * (1 - dim)


def _plinth_bolts(p: Paint, inset: float = 1.6, r: float = 0.55) -> None:
    bolts(p, inset=inset, r=r, colour='#2a2e30')
    weep(p, (inset, p.w - inset), inset, (2, 5), strength=0.45)


def _hazard_band(p: Paint, y0: float, y1: float, pitch: float = 7.0, worn: float = 0.35) -> None:
    stripes(p, 0, y0, p.w, y1, YELLOW, '#2b2e2c', pitch=pitch, lean=1.0, worn=worn)


def _sight_glass(p: Paint, x0: float, y0: float, x1: float, y1: float, level: float = 0.45, tint: str = '#6b7d70') -> None:
    panel(p, x0 - 0.8, y0 - 0.8, x1 + 0.8, y1 + 0.8, '#383d3b', up=0.06)
    p.lay('#202624', p.box(x0, y0, x1, y1, 0.15))
    fy = y1 - (y1 - y0) * level
    p.lay(tint, p.box(x0 + 0.3, fy, x1 - 0.3, y1 - 0.2, 0.15) * 0.85)
    p.lay('#b9c6be', p.box(x0 + 0.2, y0 + 0.3, x0 + 0.9, y1 - 0.3, 0.15) * 0.3)
    for k in range(1, 5):
        ty = y0 + (y1 - y0) * k / 5
        p.lift(-p.box(x0, ty - 0.2, x0 + 1.1, ty + 0.2, 0.1) * 0.15)


# --- 1. Industrial Lathe (2x2x1, variant=0 as it was left | 1 blue grey, half taken apart | 2 cream, rusted) -----------------


def _gear(p: Paint) -> None:
    """A gear from the side, plain: a dark ring in its web, the hub."""
    d = np.hypot(p.x - p.w / 2, p.y - p.h / 2) / (p.w / 2)
    p.fill(STEEL, .5, of='steel'), p.lift(-step(np.abs(d - .66), .13, .06) * .15 + step(d, .36, .28) * .08)


LATHES = (dict(key='green', body=MACHINE, rust=.35), dict(key='blue', body='#65747a', rust=.45), dict(key='cream', body='#96907f', rust=.75))


def _lathe(look: dict) -> Solid:
    """Cast green-grey manual engine lathe (32x32x16): headstock, 3-jaw chuck, bed ways, carriage, tailstock, chip pan. Taken apart, its cover
    is off the gears, chuck, slide and tailstock are gone for spares."""
    s = Solid('industrial_lathe' if look['key'] == 'green' else f'industrial_lathe_{look["key"]}')
    body, much, apart, old = f'coat:{look["body"]}', look['rust'], look['key'] == 'blue', look['key'] == 'cream'
    dark = 'coat:#434b46'
    trim = 'coat:#59635c'

    def cabinet_front(p: Paint):
        panel(p, 1.5, 1.5, p.w - 1.5, p.h - 1.5, None, -0.05)
        seam(p, p.w / 2, 1.5, p.w / 2, p.h - 1.5, 0.7)
        bolts(p, 2.2, r=0.6)
        weep(p, (p.w * 0.25, p.w * 0.75), 2, (4, 10), strength=0.4)
        rusty(p, near(p, 4 + 5 * old, 's'), 0.10 + much, 7)
        if old: eaten(p, step(p.y + (p.cloud(8, 'high', octaves=2) - .5) * 9, p.h * .62, p.h * .9), 'foot', .75, cell=5)

    # Twin cabinet pedestals & recessed steel base skirts
    s.box((1, 0, 2), (11, 9.5, 14), body, skip=('down', 'up'), on={'north': cabinet_front, 'west': lambda p: (panel(p, 2, 2, p.w - 2, p.h - 2, None, -0.04), bolts(p, 2, r=0.6))})
    s.box((23, 0, 2.5), (31, 9.5, 13.5), body, skip=('down', 'up'), on={'north': cabinet_front})
    # Foot bridge / chip swarf pan & oil pool
    s.box((1, 9.5, 1.5), (31.2, 11.2, 14.5), trim, on={'up': lambda p: (p.lay(OIL, p.patches(0.35, 7, 'swarf', edge=0.35) * 0.65), rusty(p, near(p, 3, 'nesw'), 0.35, 6))})
    s.box((11, 2.5, 4), (23, 9.5, 12), dark)
    # Cast steel bed beam & machined ways
    s.box((10.5, 11.2, 4.2), (31.2, 15.2, 11.8), 'steel', keep=True, on={
        'up': lambda p: (panel(p, 0, 1.0, p.w, 3.0, '#9ba39b', up=0.05), panel(p, 0, p.h - 3.0, p.w, p.h - 1.0, '#9ba39b', up=0.05), p.lay(OIL, p.patches(0.25, 6, 'way', edge=0.3) * 0.45)),
        'north': lambda p: (panel(p, 0, 2.5, p.w, 4.2, '#4e5551', up=-0.04), weep(p, (6, 18, 30), 2, (4, 8), strength=0.4)),
    })
    # Leadscrew & feed rod running along front of bed
    s.cyl('x', (13.0, 3.1), 0.55, 10.5, 30.8, 'steel', sides=6)
    s.cyl('x', (11.8, 3.3), 0.36, 10.5, 30.8, 'zinc', sides=6)

    # Headstock housing (left)
    def headstock_front(p: Paint):
        panel(p, 2, 2, p.w - 2, p.h * 0.56, None, 0.05)
        panel(p, p.w * 0.56, p.h * 0.16, p.w - 3, p.h * 0.46, '#2c3230', up=-0.04)
        p.lay(PALE, p.box(p.w * 0.62, p.h * 0.22, p.w * 0.85, p.h * 0.26, 0.1) * 0.75)
        p.lay(PALE, p.box(p.w * 0.62, p.h * 0.34, p.w * 0.78, p.h * 0.38, 0.1) * 0.65)
        _hazard_band(p, p.h - 2.6, p.h - 0.8, pitch=6.0, worn=0.45)
        bolts(p, 1.8, r=0.55)
        weep(p, (2, p.w - 2), 2, (4, 11), strength=0.1 + much)
        if old: eaten(p, np.maximum(step(np.hypot(p.x - 2, (p.y - 5) * .55), 9, 2), step(np.hypot(p.x - p.w * .8, (p.y - p.h * .95) * .7), 11, 3)) * .95, 'lathe', .6, cell=8), weep(p, (3, 6, p.w * .7, p.w * .84), 7, (8, 22), strength=.8)

    s.box((1.0, 11.2, 2.0 if not apart else 7.0), (11.0, 25.0, 14.0), body if not apart else {'north': 'dark', 'all': body}, on={'north': headstock_front if not apart else None, 'up': lambda p: (panel(p, 2, 2, p.w - 2, p.h - 2, None, 0.04), bolts(p, 2, r=0.55), p.lay(DUST, p.patches(0.3, 8, 'dust', edge=0.5) * 0.3))})
    s.box((1.6, 25.0, 3.0), (10.4, 26.2, 13.0), trim)
    # Belt cover on far left side
    s.box((0.2, 11.8, 3.4), (1.0, 23.6, 12.6), dark, skip=('east',), on={'west': lambda p: (bolts(p, 1.8, r=0.5), rusty(p, near(p, 4, 'nesw'), 0.35, 7))})
    if apart:                                                           # the cover is off: a rim of the case, the gears in it
        s.box((1.0, 11.2, 2.0), (2.2, 25.0, 7.0), body), s.box((9.8, 11.2, 2.0), (11.0, 25.0, 7.0), body), s.box((2.2, 23.8, 2.0), (9.8, 25.0, 7.0), body), s.box((2.2, 11.2, 2.0), (9.8, 12.4, 7.0), body, on={'up': lambda p: p.lay(OIL, .7)})
        for x, y, r, z in ((5.3, 20.2, 2.2, 4.2), (7.6, 16.2, 1.9, 4.9), (4.2, 15.0, 1.6, 3.8)):
            for k_ in range(8):
                with s.turned(('z', k_ * 45 + x * 10, (x, y, 0))): s.box((x - .5, y + r - .4, z + .1), (x + .5, y + r + .6, z + 1.3), 'iron', skip=('down', 'south'), name='tooth')
            s.cyl('z', (x, y), r, z, z + 1.4, 'iron', sides=12, on=lambda p: p.lift(-p.every(2, .9, 'x') * .2), cap=_gear), s.cyl('z', (x, y), .6, z - .8, 7.0, 'iron', sides=6)
        with s.turned(('x', -14, (0, 0, 1.2)), ('y', 8, (24, 0, 1))): s.box((19.0, .1, .2), (28.8, 13.4, 1.0), body, on={'north': headstock_front, 'south': lambda p: p.lift(-.08)})      # it leans against the foot
    else: gauge(s, 8.1, 21.6, 2.0, 1.9, lambda p: dial_(p, at=.36 if not old else 0, seed=2), deep=.5)
    # Speed selector levers & knobs
    for x, ang in ((3.2, -20), (5.6, 18)) if not apart else ():
        with s.turned(('z', ang, (x, 18.8, 2.0))):
            s.cyl('z', (x, 18.8), 0.35, 0.5, 2.0, 'iron', sides=5)
            s.cyl('z', (x, 18.8), 0.65, 0.0, 0.6, f'coat:{HAND}', sides=6)

    if not apart:
        # Spindle flange + 3-jaw chuck (right face of headstock)
        s.cyl('x', (18.4, 8.0), 3.3, 11.0, 12.4, 'iron', sides=10)
        s.cyl('x', (18.4, 8.0), 2.8, 12.4, 14.4, 'steel' if not old else 'old', sides=10, cap=lambda p: p.lay('#1b1f20', p.disc(p.w / 2, p.h / 2, p.w * 0.16, 0.3)))
        for a in (0, 120, 240):
            rad = math.radians(a)
            cy, cz = 18.4 + math.sin(rad) * 1.9, 8.0 + math.cos(rad) * 1.9
            s.box((14.3, cy - 0.55, cz - 0.55), (15.3, cy + 0.55, cz + 0.55), 'iron')
        # Steel workpiece bar clamped in chuck
        s.cyl('x', (18.4, 8.0), 0.72, 14.4, 21.6, 'stainless', sides=8)
    else: s.cyl('x', (18.4, 8.0), 1.7, 11.0, 13.2, 'steel', sides=8, cap=lambda p: p.lay('#1b1f20', p.disc(p.w / 2, p.h / 2, p.w * .3, .3)))

    if not apart:
        # Movable carriage apron, cross-slide & toolpost
        s.box((15.6, 10.6, 2.0), (22.6, 15.6, 4.2), body, on={'north': lambda p: (bolts(p, 1.4, r=0.45), weep(p, (p.w * 0.5,), 2, (3, 6), strength=0.4), eaten(p, np.maximum(step(p.y, p.h * .7, p.h), step(np.minimum(np.hypot(p.x - 10, p.y - 5.4), np.hypot(p.x - 3, p.y - 3.6)), 4, 1.5)) * .9, 'apron', .6, cell=5) if old else None)})
        s.box((15.8, 15.2, 4.0), (22.4, 16.6, 12.0), trim)
        s.box((17.0, 16.6, 6.2), (21.2, 18.2, 9.8), 'steel')
        s.box((18.0, 18.2, 6.8), (20.4, 20.6, 9.2), 'iron')
        s.cyl('y', (19.2, 8.0), 0.45, 20.6, 21.8, f'coat:{HAND}', sides=6)
        # Apron handwheels
        for x, y, r in ((17.4, 12.8, 1.5), (20.9, 13.8, 1.1)):
            ring(s, 'z', (x, y, 1.1), r, 0.25, 'steel', 8, sides=4)
            s.cyl('z', (x, y), 0.35, 1.1, 2.0, 'iron', sides=5)

    if not apart:
        # Tailstock on right end
        s.box((25.0, 15.2, 4.2), (30.8, 21.2, 11.8), body, on={'north': lambda p: (panel(p, 1.8, 1.8, p.w - 1.8, p.h - 1.8, None, 0.04), bolts(p, 1.6, r=0.45), weep(p, (3, 7, p.w - 4), 1, (6, 11), (1.6, 3), strength=.9) if old else None, eaten(p, step(p.y, 4, 0) * .95, 'tail', .6, cell=5) if old else None), 'up': lambda p: eaten(p, p.patches(.4, 7, 'top', edge=.3) * .9, 'tail top', .5, cell=6) if old else None})
        s.cyl('x', (18.4, 8.0), 1.35, 22.8, 25.0, 'steel', sides=8)
        s.cyl('x', (18.4, 8.0), 0.55, 21.5, 22.8, 'stainless', sides=6)
        ring(s, 'x', (31.5, 18.4, 8.0), 1.45, 0.24, 'steel', 8, sides=4)
        s.cyl('x', (18.4, 8.0), 0.35, 30.8, 31.6, 'iron', sides=5)
    if apart: s.box((22.0, 11.2, 2.4), (28.6, 13.6, 4.0), 'iron'), s.box((14.0, 15.2, 5.4), (19.4, 17.0, 9.6), 'steel', turn=('y', 22.5, (16, 15, 8)))
    for pa in s.patches: pa.plain = pa.name.startswith('tooth')         # no shade at their foot, or they look loose
    if not (old or apart): return s
    # Behind, on those one looks at from all sides: louvres over the motor, its cable, rust from below
    def behind(p: Paint):
        panel(p, 2, 3, p.w - 2, p.h - 7, None, .06), vent(p, 4, 6, p.w - 4, p.h * .5, 3), [bolt(p, x, y, .8, OLD) for x in (3.6, p.w - 3.6) for y in (4.6, p.h - 8.6)]
        rusty(p, near(p, 6, 's'), .3 + much * .4, 8), weep(p, (3.6, p.w - 3.6), p.h - 8, (3, 7), strength=.6)
    s.box((1.8, 11.8, 14.0), (10.2, 23.8, 14.7), body, on={'south': behind}, skip=('north',))
    s.tube([(6, 12.4, 14.6), (6.4, 9.0, 15.4), (6.2, 3.0, 15.2), (7.4, .4, 15.0), (12.0, .35, 14.8)], .34, 'rubber', sides=4)
    if old:                                                             # curls of steel under the last piece, brown for good, and a rag
        for x, z, w, h, a in ((13.4, 3.0, 5.4, 1.6, 12), (17.6, 5.2, 4.6, 1.2, -20), (24.2, 3.4, 4.2, 1.0, 31)): s.box((x, 11.2, z), (x + w, 11.2 + h, z + 3.4), 'rust', on={'all': None, 'up': lambda p: p.lift((p.cloud(2, 'curl', octaves=2) - .5) * .3), 'side': lambda p: p.lift((p.cloud(2, 'curl', octaves=2) - .5) * .3)}, turn=('y', 22.5 if a > 0 else -22.5, (x + w / 2, 11, z + 1.7)), skip=('down',))
        s.quad([(23.4, 15.32, 3.9), (22.4, 12.0, 3.4), (18.2, 11.4, 3.3), (18.8, 15.32, 3.9)], 'cloth:#77705f', both=True, name='rag')
    return s


def _not_blue(s: Solid) -> Solid:
    """Its paint keeps to the yellow side of grey: a few texels past it, and the reduced tones give it patches of blue."""
    def warm(p: Paint, was):
        if was: was(p)
        p.lab[..., 2] = np.maximum(p.lab[..., 2], .004)
    for pa in s.patches:
        if pa.mat.startswith('coat'): pa.on = lambda p, was=pa.on: warm(p, was)
    return s


@makes('industrial_lathe')
def industrial_lathe(k):
    k.big('industrial_lathe', (2, 2, 1), None, states={f'variant={i}': _lathe(look) if look['key'] == 'blue' else _not_blue(_lathe(look)) for i, look in enumerate(LATHES)}, shape={'': [[0, 0, 1, 12, 26, 15], [12, 0, 2, 32, 16, 14], [24, 16, 3, 31, 22, 13]], 'variant=1': [[0, 0, 1, 12, 26, 15], [12, 0, 1, 32, 16, 14]]})


# --- 2. Heavy Stamping Press (2x3x2, state=off|on|broken, variant=0 green | 1 blue grey, its motor gone | 2 cream, rusted) ---------

PRESSES = (
    dict(key='green', body='#69776a', rust=.35, motor=True, belt=True, guard=True, cover=True, dies=True),
    dict(key='blue', body='#667276', rust=.55, motor=False, belt=False, guard=False, cover=False, dies=False),
    dict(key='cream', body='#979180', rust=1.0, motor=True, belt=True, guard=True, cover=False, dies=True),
)
WHEEL, PULLEY = (37.5, 14.6, 9.4), (41.4, 28.2, 2.0)                    # the flywheel's and the motor's pulley: y, z, how big round


def _flywheel(p: Paint) -> None:
    """Its rim worn bright, five spokes, the dark between them."""
    u, v = p.x - p.w / 2, p.y - p.h / 2
    d, a = np.hypot(u, v) / (p.w / 2), np.degrees(np.arctan2(v, u)) % 72 - 36
    web = step(d, .30, .34) * step(d, .74, .70) * (1 - step(np.abs(a) * d, 8.5, 6.5))
    p.lay('#1c2020', web * .94), p.lift(-np.clip(p.shift(web, .9, .9) - web, 0, 1) * .10)
    p.lift(step(np.abs(d - .86), .10, .06) * .07 - step(np.abs(d - .74), .03, .01) * .1)
    rusty(p, step(d, .8, 1) * .7, .55, 7)


def _oil_run(p: Paint, xs, y: float, long=(9, 26)) -> None:
    _streaks(p, xs, y, long, (1.6, 4.4), '#23211d', .7)


def _press(state: str, look: dict) -> Solid:
    """A gap press: two plates cut like a C, the bed between them, the ram that comes down on it from the crank in its head; a flywheel on
    one flank, belts to the motor on its back. Broken, the cover is off the crank, the ram has jammed askew on the die and it has burnt."""
    on, broken = state == 'on', state == 'broken'
    s = Solid(f'stamping_press_{look["key"]}_{state}', keep_colours=True)
    body, dark, trim, much = f'coat:{look["body"]}', 'coat:#3d4540', 'coat:#59625b', look['rust']
    ram = {'off': 26.6, 'on': 23.2, 'broken': 21.6}[state]

    def plate_(foot: bool = False, holes=()):
        def fn(p: Paint):
            for x, y in holes: bolt(p, x if x >= 0 else p.w + x, y if y >= 0 else p.h + y, .9, OLD)
            weep(p, [x if x >= 0 else p.w + x for x, _ in holes], 2, (4, 13), strength=.35 + much * .3)
            if foot: rusty(p, near(p, 6 + much * 7, 's'), .4 + much * .3, 9)
            rusty(p, near(p, 3 + much * 4, 'nwe') * (.3 + .5 * much), .4 + much * .25, 8, 'edge')
            if much > .8: eaten(p, p.patches(.30, 15, 'eaten', edge=.3) * .85, look['key'], .5, cell=9)
        return fn

    def sooted(before: int) -> None:
        """Soot on all that has been built since: thickest at the crank and at the motor, thinning upwards and away; it goes on round every edge."""
        fires = [(16, 36, 4, 15)] + [(16, 41, 28, 15)] * look['motor']
        for pa in s.patches[before:] if broken else ():
            def on(p: Paint, pa=pa, first=pa.on):
                if first: first(p)
                q = pa.p + (p.x / p.k / np.linalg.norm(pa.u))[..., None] * pa.u + (p.y / p.k / np.linalg.norm(pa.v))[..., None] * pa.v
                f = np.zeros_like(p.x)
                for x, y, z, far in fires:
                    up = q[..., 1] - y
                    f = np.maximum(f, 1.12 - np.sqrt((q[..., 0] - x) ** 2 * .8 + np.where(up > 0, up * .6, up * 1.5) ** 2 + (q[..., 2] - z) ** 2) / far)
                p.lay('#1b1a18', np.clip(np.clip(f, 0, 1) * 1.9 * (.4 + .95 * p.cloud(4.5, 'soot', octaves=4)), 0, .9))
            pa.on = on

    # Rails to stand on, bolted down
    for x0, x1, m in ((2.4, 9.6, 1.0), (22.4, 29.6, 29.6)):
        s.box((x0, 0, 2.0), (x1, 2.6, 30.0), 'iron', skip=('down',), on={'side': lambda p: rusty(p, near(p, 3, 's'), .5, 7)})
        for z in (4.6, 27.4):
            s.box((m, 0, z - 1.7), (m + 1.4, 1.2, z + 1.7), 'iron', skip=('down',)), s.cyl('y', (m + .7, z), .6, 1.2, 2.3, 'old', sides=6, caps=(False, True))
    # The two plates: under the bed, the back of the C, the head; a web in each corner of the gap
    began = len(s.patches)
    four = ((3.4, 3.4), (-3.4, 3.4), (3.4, -4), (-3.4, -4))
    for x0, x1, out in ((3.4, 8.4, 'west'), (23.6, 28.6, 'east')):
        s.box((x0, 2.6, 3.6), (x1, 15.0, 26.0), body, on={'side': plate_(True), out: plate_(True, holes=four)}, skip=('down',))
        s.box((x0, 15.0, 14.0), (x1, 31.0, 26.0), body, on={'side': plate_()}, skip=('up', 'down'))
        s.box((x0, 31.0, 3.6), (x1, 45.4, 26.0), body, on={'side': plate_(), out: plate_(holes=four), 'north': plate_(holes=((2, 2), (-2, 2)))})
        for y, dy in ((15.0, 5.0), (31.0, -5.0)):
            for x, way in ((x0, -1), (x1, 1)): s.flat([(x, y, 14), (x, y + dy, 14), (x, y, 9)], (way, 0, 0), body, name=f'web {x} {y}')
            s.flat([(x0, y + dy, 14), (x1, y + dy, 14), (x1, y, 9), (x0, y, 9)], (0, dy, -5), body, name=f'web {x0} {y} face')

    # Between them: two doors under the bed, the wall behind the gap, louvres and a door in the back
    def doors_(p: Paint):
        for a, b, h in ((1.5, p.w / 2 - .5, p.w / 2 - 4), (p.w / 2 + .5, p.w - 1.5, p.w / 2 + 4)):
            panel(p, a, 2, b, p.h - 2.5, None, .06), p.lay('#23282a', p.box(h - .8, p.h * .34, h + .8, p.h * .56, .2)), p.lift(p.box(h - .8, p.h * .34, h - .1, p.h * .56, .2) * .14)
        _oil_run(p, (5, 11, 17, 22, 27), 0), rusty(p, near(p, 5, 's'), .4 + much * .3, 8)

    def back(p: Paint):
        k = p.k
        panel(p, 2.4, p.h - 31 * k, p.w - 2.4, p.h - 13.4 * k, None, .07)                                        # the door to the clutch
        p.lay('#23282a', p.box(5, p.h - 23.6 * k, 6.6, p.h - 19.8 * k, .2)), p.lift(p.box(5, p.h - 23.6 * k, 5.7, p.h - 19.8 * k, .2) * .14)
        for y in range(5): p.lift(-p.box(9, p.h - 28 * k + y * 3, p.w - 6, p.h - 28 * k + y * 3 + 1.3, .2) * .2), p.lift(p.box(9, p.h - 28 * k + y * 3 + 1.3, p.w - 6, p.h - 28 * k + y * 3 + 2, .2) * .07)
        for y in (p.h - 30 * k, p.h - 14.6 * k):
            for x in (3.4, p.w - 3.4): bolt(p, x, y, .8, OLD)
        plate(p, p.w - 13, p.h - 18.6 * k, p.w - 5, p.h - 15.6 * k)
        _oil_run(p, (7, 13, 20), p.h - 16 * k, (12, 30)), rusty(p, near(p, 4, 'nesw'), .35 + much * .3, 8)
    s.box((8.4, 2.6, 5.4), (23.6, 13.0, 24.0), trim, on={'north': doors_}, skip=('down', 'west', 'east'))
    s.box((8.4, 2.6, 24.0), (23.6, 45.4, 25.2), trim, on={'south': back}, only=('south', 'up'))
    s.box((8.4, 13.0, 20.0), (23.6, 45.4, 24.0), dark, only=('north',), on={'north': lambda p: _oil_run(p, (6, 14, 21), p.h * .3, (20, 40))})
    s.box((8.4, 43.8, 4.6), (23.6, 45.4, 20.0), trim, only=('north', 'down'))
    s.box((2.8, 45.4, 3.0), (29.2, 46.4, 26.6), dark, on={'up': lambda p: (bolts(p, 2.4, 22, .7), p.lay(DUST, p.patches(.45, 12, 'dust', edge=.5) * .5), rusty(p, near(p, 5, 'nesw'), .3 + much * .4, 9))})

    sooted(began)

    # The bed: a slab of steel with slots for the clamps, the die on it
    def slots(p: Paint):
        for x in (p.w * .22, p.w * .5, p.w * .78): p.lift(-p.box(x - 1.1, -9, x + 1.1, p.h + 9, .3) * .22), p.lift(p.box(x + 1.1, -9, x + 1.9, p.h + 9, .3) * .06)
        p.lay(OIL, p.patches(.3, 8, 'oil', edge=.3) * .55)
    s.box((4.6, 15.0, 2.4), (27.4, 17.6, 14.4), 'steel', on={'up': slots, 'north': lambda p: _hazard_band(p, .6, p.h - .6, 7, .35 + much * .2)})
    if look['dies']:
        s.box((9.8, 17.6, 5.0), (22.2, 19.8, 13.4), 'iron', on={'north': lambda p: bolts(p, 1.6, r=.6)}, turn=('y', -6, (16, 18, 9)) if broken else None)
        for x in (10.8, 21.2): s.cyl('y', (x, 11.6), .8, 19.8, 24.4 if not broken else 21.6, 'steel', sides=6)
    for x0 in (8.4, 22.5): s.box((x0, 20.0, 5.6), (x0 + 1.1, 34.0, 13.6), 'steel', on={'north': lambda p: _oil_run(p, (1.2,), 2, (8, 22))})      # the ways it slides in

    # The ram, and the crank over it
    def face(p: Paint):
        _hazard_band(p, p.h - 4.2, p.h - .8, 6.5, .35 + much * .25), bolts(p, 1.9, r=.7)
        panel(p, p.w * .3, 3, p.w * .7, p.h * .5, None, .05), _oil_run(p, (4, 9, 18, 23), 1, (5, 12))
    with s.turned(('z', 6, (16, ram, 9))) if broken else s.turned():
        s.box((9.6, ram, 5.2), (22.4, ram + 9.2, 13.4), 'coat:#7b7668', on={'north': face})
        if look['dies']: s.box((10.8, ram - 2.2, 6.0), (21.2, ram, 12.6), 'iron', on={'north': lambda p: bolts(p, 1.5, r=.5)})
    if on and look['dies']: s.box((10.4, 19.85, .6), (21.6, 20.25, 13.0), 'stainless')
    if broken:
        s.cyl('x', (38.6, 11.0), 1.6, 8.4, 23.6, 'steel', sides=8, caps=(False, False))
        s.cyl('x', (37.2, 10.6), 4.6, 12.6, 16.6, 'iron', sides=12, cap=lambda p: (p.lift(step(np.hypot(p.x - p.w * .5, p.y - p.h * .36), 4, 3) * .1), rusty(p, near(p, 3), .5, 6)))
        with s.turned(('z', 6, (15, 30, 9))): s.box((13.0, ram + 8.6, 8.4), (16.2, 36.4, 12.0), 'steel', on={'north': lambda p: _oil_run(p, (2, 5), 2)})
        s.cyl('x', (38.6, 11.0), 6.0, 18.6, 21.0, 'old', sides=14, on=lambda p: p.lift(-p.every(3.2, 1.4, 'x') * .2), cap=lambda p: (p.lift(-step(np.abs(np.hypot(p.x - p.w / 2, p.y - p.h / 2) - p.w * .36), 2, 1) * .08), p.lift(-1.0 * (np.degrees(np.arctan2(p.y - p.h / 2, p.x - p.w / 2)) % 18 < 8) * step(np.hypot(p.x - p.w / 2, p.y - p.h / 2), p.w * .43, p.w * .46) * .2)))
        wire(s, (21.6, 43.8, 6.2), (21.9, 38.0, 4.4), (20.4, 33.4, 3.4), (20.8, 29.6, 3.8), r=.3), wire(s, (10.4, 43.8, 7), (10.0, 39.6, 4.6), (11.6, 36.6, 4.0), r=.25, mat='copper')
    else:
        s.cyl('y', (16, 9.4), 2.4, ram + 9.2, 34.4, 'steel', sides=8, caps=(False, False))
        s.box((8.4, 32.6, 4.8), (23.6, 43.8, 20.0), trim, on={'north': lambda p: (bolts(p, 1.8, r=.7), rusty(p, near(p, 3, 'nesw'), .3 + much * .3, 7))}, only=('north', 'down'))
        s.cyl('x', (38.6, 6.4), 4.5, 9.8, 22.2, body, sides=12, on=lambda p: (p.lift(-p.box(-9, 1.6, 999, 2.4, .2) * .12 - p.box(-9, p.h - 2.4, 999, p.h - 1.6, .2) * .12), rusty(p, near(p, 3, 'ns'), .3 + much * .4, 7)), cap=lambda p: bolts(p, 3.2, r=.8))

    # Its instruments: a gauge, three lamps; a cabinet on the flank
    gauge(s, 26.1, 40.4, 3.6, 2.0, lambda p: dial_(p, at=.62 if on else 0 if not broken else .97, glass='cracked' if broken else 'whole', seed=3))
    s.box((24.2, 33.4, 3.3), (28.0, 36.4, 3.6), 'iron', on={'north': lambda p: plate(p, .6, .6, p.w - .6, p.h - .6, '#9a9a8c', 3)}, skip=('south',), detail=2)
    s.box((4.0, 38.2, 2.8), (7.8, 43.2, 3.6), 'iron', skip=('south',))
    for i, c in enumerate(('#7fc79a', '#d6b064', '#a8493c')): pilot(s, 5.9, 42.2 - i * 1.5, 2.8, c, on and i < 2, .5)
    s.box((.8, 18.0, 15.4), (3.4, 30.4, 24.6), 'coat:#8d8b7e', on={'west': lambda p: (panel(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, None, .06), warn(p, p.w / 2, 8, 4.6), p.lay('#23282a', p.box(3, p.h * .5, 4.4, p.h * .64, .2)), weep(p, (4, 13), 2, (5, 12), strength=.4 + much * .2), rusty(p, near(p, 4, 's'), .4 + much * .3, 8)), 'north': lambda p: rusty(p, near(p, 3, 's'), .5, 7)}, skip=('east',))
    s.tube([(2.2, 30.4, 20), (2.2, 36.0, 20), (2.6, 37.4, 20), (3.6, 37.6, 20)], .5, 'zinc', sides=4, ends=False), s.tube([(2.2, 18, 18), (2.2, 6, 18), (2.4, 2.6, 18)], .5, 'zinc', sides=4, ends=False)
    s.cyl('x', (WHEEL[0], WHEEL[1]), 3.4, 2.2, 3.4, 'iron', sides=10, caps=(True, False), cap=lambda p: [bolt(p, p.w / 2 + math.cos(a) * p.w * .36, p.h / 2 + math.sin(a) * p.w * .36, .9, OLD) for a in np.arange(6) * math.pi / 3] and None)

    # The flywheel; belts to the motor on its bracket behind; half of both under a guard
    y, z, r = WHEEL
    s.cyl('x', (y, z), r, 29.0, 31.3, 'old', sides=18, caps=(True, True), cap=_flywheel, on=lambda p: p.lift(p.box(-9, 1, 999, p.h - 1, .2) * .05)), s.cyl('x', (y, z), 2.1, 28.6, 32.0, 'iron', sides=8, caps=(False, True))
    y2, z2, r2 = PULLEY
    s.box((8.6, 35.6, 25.2), (23.4, 36.8, 32.0), 'iron', on={'up': lambda p: (bolts(p, 3.4, r=.9), rusty(p, near(p, 5, 'nesw'), .5, 7))}), s.flat([(10, 35.6, 25.2), (10, 30.4, 25.2), (10, 35.6, 31)], (-1, 0, 0), 'iron', both=True), s.flat([(22, 35.6, 25.2), (22, 30.4, 25.2), (22, 35.6, 31)], (1, 0, 0), 'iron', both=True)
    if look['motor']:
        m = 'coat:#2e2c28' if broken else f'coat:{BLUE}'
        s.cyl('x', (y2, z2), 3.7, 10.0, 21.4, m, sides=10, on=lambda p: (p.lift(-p.every(2.6, 1.0, 'x', .5) * p.box(-9, 4, 999, p.h - 4, .3) * .13), rusty(p, near(p, 3, 'ns'), .4 + much * .3, 7)), cap=lambda p: (vent(p, 5, 5, p.w - 5, p.h - 5, 2.6), rusty(p, near(p, 3), .5, 6)))
        s.box((13.0, 36.8, 25.6), (19.0, 38.6, 30.8), 'iron'), s.box((13.6, 44.6, 26.6), (18.0, 46.6, 29.8), m, on={'side': lambda p: bolts(p, 1.4, r=.6)}), s.tube([(15.8, 46.4, 26.8), (15.8, 45.8, 25.4), (15.8, 42.0, 25.0)], .4, 'rubber', sides=4, ends=False)
        s.cyl('x', (y2, z2), .8, 21.4, 31.2, 'steel', sides=6, caps=(False, True)), s.cyl('x', (y2, z2), r2, 29.2, 31.1, 'iron', sides=10)
    else:
        for x in (12.4, 19.6): s.cyl('y', (x, 28.4), .5, 36.8, 38.2, 'old', sides=6, caps=(False, True))
        wire(s, (15.8, 42.0, 25.0), (15.6, 40.6, 27.0), (16.8, 38.0, 28.6), (18.6, 37.2, 29.4), r=.4)
    if look['belt']:
        dz, dy = z2 - z, y2 - y
        way, lean = math.atan2(dy, dz), math.acos((r - r2) / math.hypot(dz, dy))
        runs_ = [[(y + r * math.sin(way + k * lean), z + r * math.cos(way + k * lean)), (y2 + r2 * math.sin(way + k * lean), z2 + r2 * math.cos(way + k * lean))] for k in (1, -1)]
        for x in (29.7, 30.7):
            if not broken: [s.tube([(x, a, b) for a, b in run], .42, 'rubber', sides=4, ends=False) for run in runs_]
            elif x < 30: s.tube([(x, y + 9.7 * math.sin(math.radians(a)), z + 9.7 * math.cos(math.radians(a))) for a in (108, 76, 44, 12)] + [(x + .3, 33.0, 24.6), (x + .6, 26.0, 25.4), (x + .2, 19.0, 25.8), (x + .8, 14.4, 27.0)], .42, 'rubber', sides=4)
    if look['cover'] and not broken:
        edge_ = [(47.4, 12.4), (47.0, 19.0), (44.6, 30.0), (41.4, 31.8), (37.6, 29.6), (29.0, 19.6), (27.6, 12.4)]
        s.flat([(32.2, a, b) for a, b in edge_], (1, 0, 0), f'coat:{YELLOW}', both=True, on=lambda p: (bolts(p, 5, r=.9), stripes(p, -2, p.h - 7, p.w, p.h + 2, YELLOW, '#2b2e2c', 8, worn=.4), rusty(p, near(p, 4, 'nesw'), .5, 8)), name='guard')
        for (a, b), (c, d) in zip(edge_, edge_[1:]): s.quad([(32.2, a, b), (29.0, a, b), (29.0, c, d), (32.2, c, d)], f'coat:{YELLOW}', both=True, name='guard rim')

    # Behind: its oil, the pump on the tank, pipes up to the head; a vessel of air that holds the ram up
    s.box((9.2, 2.6, 25.2), (21.0, 12.6, 31.0), 'coat:#66705f', on={'south': lambda p: (panel(p, 2, 2, p.w - 2, p.h - 2, None, .05), _sight_glass(p, p.w - 7, 4, p.w - 4.4, p.h - 4, .3, '#6d5a35'), _oil_run(p, (6, 12), 5), rusty(p, near(p, 4, 's'), .5, 7)), 'side': lambda p: rusty(p, near(p, 4, 's'), .5, 7)}, skip=('north', 'down'))
    s.cyl('y', (12.2, 28.2), 1.3, 12.6, 13.8, 'iron', sides=8, caps=(False, True)), s.box((15.4, 12.6, 26.6), (19.8, 15.6, 30.2), 'iron')
    for x, t_ in ((16.6, 31.6), (18.4, 34.2)): s.tube([(x, 15.6, 28.0), (x, 19.0, 28.0), (x, 20.2, 27.0), (x, 21.0, 26.2), (x, t_, 26.2), (x, t_ + .9, 25.0)], .45, 'copper' if x < 17 else 'zinc', sides=4, ends=False)
    s.cyl('y', (26.0, 28.8), 2.5, 4.6, 23.0, 'coat:#79806f', sides=10, caps=(True, False), on=lambda p: (p.joint(p.box(-9, p.h * .5, 999, p.h * .5 + 1, .2), .1, .3), rusty(p, near(p, 5, 's'), .5, 8))), s.cyl('y', (26.0, 28.8), 2.5, 23.0, 24.4, 'coat:#79806f', sides=10, r2=1.2, caps=(False, True))
    for y_ in (8.0, 18.6): s.box((23.8, y_, 25.6), (28.2, y_ + 1.0, 28.6), 'old')
    s.tube([(26, 24.2, 28.8), (26, 27.4, 28.8), (25.4, 28.4, 27.4), (25.4, 28.6, 25.6)], .45, 'zinc', sides=4, ends=False)

    # Two buttons, one for each hand, and the guard that has to be down
    s.box((9.0, 11.6, 1.2), (23.0, 14.2, 3.8), 'coat:#8d8b7e', on={'north': lambda p: (seam(p, p.w * .3, 0, p.w * .3, p.h, .6), seam(p, p.w * .7, 0, p.w * .7, p.h, .6), rusty(p, near(p, 2, 's'), .5, 6))}), [s.box((x, 11.8, 3.8), (x + 1.6, 13.8, 5.6), 'iron') for x in (10.4, 20.0)]
    for x, c in ((11.2, HAND), (16.0, '#8c7a48'), (20.8, HAND)): s.cyl('y', (x, 2.5), 1.0 if c == HAND else .7, 14.2, 15.0, f'coat:{c}', sides=8, caps=(False, True))
    if look['guard']:                                                   # broken, it hangs by one of its two rods, its far end on the button box
        with s.turned(('z', -16, (7.9, 28.4, 1.6))) if broken else s.turned():
            yel = f'coat:{YELLOW}'
            for y0 in (18.4, 27.8): s.box((7.4, y0, 1.3), (24.6, y0 + 1.1, 2.0), yel, on={'north': lambda p: stripes(p, 0, 0, p.w, p.h, YELLOW, '#2b2e2c', 7, worn=.35 + much * .25)})
            for x in (7.4, 23.5): s.box((x, 19.5, 1.3), (x + 1.1, 27.8, 2.0), yel, skip=('up', 'down'))
            for i in range(5): s.box((10.5 + i * 2.6, 19.5, 1.45), (11.0 + i * 2.6, 27.8, 1.85), 'zinc', skip=('up', 'down'))
        for x in (7.6, 23.7) if not broken else (7.6,): s.box((x, 27.6 if broken else 28.9, 1.4), (x + .7, 33.0, 1.9), 'zinc'), s.box((x, 32.2, 1.9), (x + .7, 33.0, 3.8), 'zinc')
        if broken: s.tube([(24.0, 32.6, 3.8), (24.0, 32.6, 2.0), (24.0, 31.4, 1.5), (24.6, 29.6, .9)], .36, 'zinc', sides=4)
    if on: s.cyl('y', (6, 6), 1.1, 46.4, 47.9, 'glow:#d6b064', sides=8, caps=(False, True), lit=14, shade=False)
    else: s.cyl('y', (6, 6), 1.1, 46.4, 47.9, 'plastic:#6a5a3c', sides=8, caps=(False, True))
    if broken:                                                          # what it had in it, over the floor before it
        def pool(p: Paint):
            u, v = (p.x / p.w - .5) * 2, (p.y / p.h - .55) * 2
            m = step(np.hypot(u, v) + (p.cloud(11, 'pool', octaves=4) - .5) * .8, .86, .82)
            p.lift(p.patches(.2, 9, 'gleam', edge=.2) * .05), p.cut(1 - m)
        s.quad([(3, .12, -11), (3, .12, 5), (27, .12, 5), (27, .12, -11)], 'oil', on=pool, name='pool')
    return s


@makes('stamping_press')
def stamping_press(k):
    frame = [[2, 0, 2, 30, 17, 31], [3, 17, 14, 29, 31, 29], [8, 17, 5, 10, 31, 14], [22, 17, 5, 24, 31, 14], [10, 26, 5, 22, 31, 14]]
    k.big('stamping_press', (2, 3, 2), None, states={f'state={st},variant={i}': _press(st, look) for i, look in enumerate(PRESSES) for st in ('off', 'on', 'broken')},
          shape={'': [*frame, [3, 31, 2, 32, 47, 32]], 'variant=1': [*frame, [3, 31, 2, 32, 47, 27], [9, 35, 27, 23, 37, 32]]})      # without its motor: the empty bracket


# --- 3. High-Voltage Insulator Busbar Frame (1x1x1, along='x', variant=0 whole | 1 its middle one burst) ----------------------


def _insulators(shot: bool = False) -> Solid:
    """Galvanized steel substation busbar cross-arm with 3 ribbed brown porcelain insulators & slack conductors. {@code shot}: the middle one
    has burst; its foot stands, its head hangs from the bar, the rest lies on the arm."""
    s = Solid('insulator_frame' + '_burst' * shot, ground=False, along='x')
    # Cross-arm U-channel beam running along X
    s.box((0, 6.2, 5.6), (16, 8.4, 10.4), 'zinc', skip=('west', 'east'), on={
        'north': lambda p: (seam(p, 0, p.h * 0.5, p.w, p.h * 0.5, 0.6), bolts(p, 2.0, 6.0, 0.55), weep(p, (2, 8, 14), 1, (3, 6), strength=0.45)),
        'south': lambda p: (bolts(p, 2.0, 6.0, 0.55), weep(p, (4, 12), 1, (3, 6), strength=0.4)),
    })
    # End caps & H-frame support legs when not joined on that side
    for side, x0, x1 in (('west', 0.0, 1.4), ('east', 14.6, 16.0)):
        with s.only(**{side: False}):
            s.box((x0, 0.0, 5.6), (x1, 6.2, 7.0), 'zinc', skip=('down',))
            s.box((x0, 0.0, 9.0), (x1, 6.2, 10.4), 'zinc', skip=('down',))
            s.box((x0, 6.2, 5.6), (x1, 8.4, 10.4), 'zinc', only=(side,))
            s.box((x0, 2.2, 7.0), (x1, 3.2, 9.0), 'zinc')

    # 3 vertical ribbed porcelain insulator stacks
    for x in (3.0, 8.0, 13.0):
        if shot and x == 8:
            s.cyl('y', (x, 8.0), 1.05, 8.4, 9.2, 'iron', sides=8, caps=(False, True), keep=True), s.cyl('y', (x, 8.0), 0.68, 9.2, 10.6, 'porcelain', sides=8, caps=(False, True), r2=.4, keep=True), s.cyl('y', (x, 8.0), 1.38, 9.5, 10.05, 'porcelain', sides=8, r2=1.02, keep=True)
            s.cyl('y', (x, 8.0), .5, 13.2, 15.0, 'porcelain', sides=8, r2=.68, caps=(True, False), keep=True), s.cyl('y', (x, 8.0), 1.38, 13.7, 14.25, 'porcelain', sides=8, r2=1.02, keep=True)
            s.cyl('y', (x, 8.0), 0.85, 15.0, 15.55, 'zinc', sides=8, caps=(True, True), keep=True), s.box((x - 0.48, 15.1, 7.52), (x + 0.48, 15.95, 8.48), 'iron', keep=True)
            for bx, bz, w, a in ((5.6, 6.6, 1.5, 24), (10.2, 9.0, 1.2, -35), (9.6, 6.4, .8, 50), (6.4, 9.4, .7, 10)):
                with s.turned(('y', a, (bx, 0, bz)), ('z', a * .5, (bx, 8.6, bz))): s.box((bx - w / 2, 8.35, bz - w * .3), (bx + w / 2, 8.8, bz + w * .3), 'porcelain', loose=True)
            continue
        s.cyl('y', (x, 8.0), 1.05, 8.4, 9.2, 'iron', sides=8, caps=(False, True), keep=True)
        s.cyl('y', (x, 8.0), 0.68, 9.2, 15.0, 'porcelain', sides=8, caps=(False, False), keep=True)
        for y in (9.5, 10.9, 12.3, 13.7):
            s.cyl('y', (x, 8.0), 1.38, y, y + 0.55, 'porcelain', sides=8, r2=1.02, caps=(True, True), keep=True)
        s.cyl('y', (x, 8.0), 0.85, 15.0, 15.55, 'zinc', sides=8, caps=(True, True), keep=True)
        s.box((x - 0.48, 15.1, 7.52), (x + 0.48, 15.95, 8.48), 'iron', keep=True)

    # Rigid substation aluminum/steel busbar along X (capped at unjoined ends)
    s.box((0.0, 15.3, 7.78), (16.0, 15.82, 8.22), 'steel', skip=('west', 'east'), keep=True)
    for side, x0, x1 in (('west', 0.0, 0.2), ('east', 15.8, 16.0)):
        with s.only(**{side: False}):
            s.box((x0, 15.3, 7.78), (x1, 15.82, 8.22), 'steel', only=(side,), keep=True)
    # Slack jumper loops with capped ends
    if shot: s.tube([(3.0, 15.3, 7.3), (3.6, 14.4, 6.6), (4.3, 11.8, 6.0), (4.7, 7.6, 5.0), (4.5, 4.4, 4.7)], 0.16, 'rubber', sides=4, ends=True)
    else: s.tube([(3.0, 15.2, 8.0), (4.25, 14.37, 7.475), (5.5, 14.1, 7.3), (6.75, 14.37, 7.475), (8.0, 15.2, 8.0)], 0.16, 'rubber', sides=4, ends=True)
    s.tube([(8.0, 15.2, 8.0), (9.25, 14.52, 8.45), (10.5, 14.3, 8.6), (11.75, 14.52, 8.45), (13.0, 15.2, 8.0)], 0.16, 'rubber', sides=4, ends=True)
    return s


@makes('insulator_frame')
def insulator_frame(k):
    k.states('insulator_frame', {'variant=0': _insulators(), 'variant=1': _insulators(True)}, models={'variant=0': 'insulator_frame', 'variant=1': 'insulator_frame_burst'}, shape={'': [(0, 6, 4, 16, 16, 12)], 'variant=1': [(0, 6, 6, 16, 10, 11), (1, 10, 6, 5, 16, 10), (11, 10, 6, 15, 16, 10)]})


# --- 4. Floor Cable Trench Grate (1x1x1, variant=0 closed | 1 pried open | 2 a corner | 3 a tee) -----------------------------

EDGE, SEAT = 2.2, 14.7                                                  # how wide its kerbs are, and how high the grating lies on them


def _grating(s: Solid, x0: float, x1: float, z0: float, z1: float, y: float = SEAT, frame=('west', 'east', 'north', 'south')) -> None:
    """A piece of bar grating: bars on edge a hand apart, two rods through them, and flat steel round it on the sides named."""
    top = lambda p: (p.lift(.03 + (p.cloud(9, 'worn', octaves=2) - .5) * .08), rusty(p, step(p.cloud(12, 'patch', octaves=2), .55, .8) * .7, .45, 6))
    n = max(1, round((x1 - x0) / 2))
    for i in range(n):
        x = x0 + (x1 - x0) * (i + .5) / n
        s.box((x - .3, y, z0), (x + .3, y + 1.15, z1), 'zinc', skip=('north', 'south', 'down'), on={'up': top}, hollow=True, name=f'bar {i}')
    for f in (.27, .73):
        z = z0 + (z1 - z0) * f
        s.box((x0, y + .35, z - .25), (x1, y + 1.0, z + .25), 'zinc', only=('north', 'south', 'up'), hollow=True, name='rod')
    a, b = z0 + .6 * ('north' in frame), z1 - .6 * ('south' in frame)
    for side, lo, hi in (('west', (x0, y, a), (x0 + .6, y + 1.2, b)), ('east', (x1 - .6, y, a), (x1, y + 1.2, b)), ('north', (x0, y, z0), (x1, y + 1.2, z0 + .6)), ('south', (x0, y, z1 - .6), (x1, y + 1.2, z1))):
        ends = [f for f in ('west', 'east') if f not in frame] if side in ('north', 'south') else ['north', 'south']      # the piece goes on there, or lies against the long ones
        if side in frame: s.box(lo, hi, 'iron', on={'up': top}, hollow=True, skip=('down', *ends), name=f'flat {side}')


def _trench_grate(kind: str) -> Solid:
    """A cable trench in the floor under bar grating one walks over, its cables below. Straight ones run along x and end by themselves where the
    row does; a corner is open to its front and to the right of that, a tee to its front and to both sides."""
    s = Solid(f'cable_trench_grate_{("closed", "pried", "corner", "tee").index(kind)}', ground=False, along='x' if kind in ('closed', 'pried') else '')
    K, E = EDGE, 16 - EDGE
    kerb = lambda p: (p.fill(Tone('#77776c', '#92918a', '#a5a398', of='concrete'), .5), p.lift((p.cloud(2, 'grain', octaves=2) - .5) * .05), rusty(p, step(p.cloud(9, 'stain', octaves=2), .6, .85) * .5, .35, 6))      # the same grey on all four kinds
    wall_ = lambda p: (p.lift(-step(p.y, 0, p.h) * .10, flat=True), weep(p, (5, 17, 26), 0, (5, 14), strength=.35))
    shut = {'closed': ('north', 'south'), 'pried': ('north', 'south'), 'corner': ('south', 'west'), 'tee': ('south',)}[kind]      # where a kerb runs along it
    s.box((0, 0, 0), (16, 3, 16), {'up': 'dark', 'all': 'concrete'}, on={'up': lambda p: (p.lay('#4a4437', p.patches(.35, 8, 'silt', edge=.3) * .6), p.lay(OIL, p.patches(.2, 9, 'wet', edge=.2) * .7))})
    kerbs = {'north': ((0, 3, 0), (16, 16, K)), 'south': ((0, 3, E), (16, 16, 16)), 'west': ((0, 3, 0), (K, 16, 16 if 'south' not in shut else E))}
    for side in shut: s.box(*kerbs[side], 'concrete', on={'up': kerb, 'side': wall_}, name=f'kerb {side}')
    for x0, z0 in {'corner': ((E, 0),), 'tee': ((0, 0), (E, 0))}.get(kind, ()): s.box((x0, 3, z0), (x0 + K, 16, z0 + K), 'concrete', on={'up': kerb, 'side': wall_}, name='pier')
    run = kind in ('closed', 'pried')
    if run:
        for side, x0, x1 in (('west', 0, .7), ('east', 15.3, 16)):      # its end: a wall, and flat steel for the grating to lie against
            with s.only(**{side: False}):
                s.box((x0, 3, K), (x1, SEAT - .1, E), 'concrete', on={'side': wall_}, skip=('down',)), s.box((x0, SEAT - .1, K), (x1, 16, E), 'iron', skip=('down',), on={'up': lambda p: rusty(p, near(p, 9), .4, 5)})
    lines = ((4.8, .95, 'rubber'), (8.0, 1.25, 'coat:#6a5148'), (11.2, .85, 'coat:#49595e'))
    for z, r_, m in lines:
        y = 3.2 + r_
        if kind == 'corner':                                            # in from the front, out on the right: nearer the inner corner, the tighter
            s.tube([(16 - z * math.cos(a), y, z * math.sin(a)) for a in np.linspace(0, math.pi / 2, 6)], r_, m, sides=6)
        else: s.cyl('x', (y, z), r_, 0, 16, m, sides=6, caps=(kind == 'tee',) * 2)
        if kind == 'tee' and z < 9: s.tube([((z + 2.4) * math.cos(a), y + 1.6, (z + 2.4) * math.sin(a)) for a in np.linspace(0, math.pi / 2, 5)], r_ * .9, m, sides=6)
    if kind == 'closed':
        with s.only(every=('x', 3, 0)): _grating(s, .15, 16, K, E, frame=('west', 'north', 'south'))
        with s.only(every=('x', 3, 1)): _grating(s, 0, 16, K, E, frame=('north', 'south'))
        with s.only(every=('x', 3, 2)): _grating(s, 0, 15.85, K, E, frame=('east', 'north', 'south'))
    elif kind == 'pried':                                               # one half lies as it was, the other has been levered out and leans on the kerb
        _grating(s, .15, 7.4, K, E)
        with s.turned(('z', -13, (11.6, SEAT, 8)), ('y', 24, (11.6, 16, 8)), move=(.8, 1.9, 1.2)): _grating(s, 7.8, 15.2, K, E)
    elif kind == 'corner': _grating(s, K, 16, K, E, frame=('west', 'south', 'north')), _grating(s, K, E, 0, K, frame=('west', 'east'))
    else: _grating(s, 0, 16, K, E, frame=('south', 'north')), _grating(s, K, E, 0, K, frame=('west', 'east'))
    return s


@makes('cable_trench_grate')
def cable_trench_grate(k):
    k.states('cable_trench_grate', {f'variant={i}': _trench_grate(kind) for i, kind in enumerate(('closed', 'pried', 'corner', 'tee'))}, shape=[[0, 0, 0, 16, 16, 16]])
    G = lambda x, z, f, v=0: (f'cable_trench_grate[facing={f},variant={v}]', x, 0, z)
    k.show('trench', *[G(x, 3, 'north', 1 if x == 2 else 0) for x in (0, 1, 2, 4, 5)], G(3, 3, 'north', 3), G(6, 3, 'west', 2), *[G(3, z, 'east') for z in (0, 1, 2)], *[G(6, z, 'east') for z in (0, 1, 2)])


# --- 5. Vertical Chemical Synthesis Reactor (2x3x2, variant=0 plain | 1 magitech catalyst line | 2 lagged | 3 stripped, its hatch open) ---

VESSEL, LOW_, HIGH_ = 11.4, 12.0, 33.0                                  # how big round, and from where to where its side is straight
REACTORS = (
    dict(key='plain', coat='#a6a698', rust=.42),
    dict(key='catalyst', coat='#74877f', rust=.26),
    dict(key='lagged', coat='#a9aba2', rust=.40),
    dict(key='stripped', coat='#878373', rust=.85),
)
PEELED = {(0, 7), (0, 8), (0, 9), (1, 8), (1, 9), (2, 9), (0, 14), (2, 4), (2, 5), (1, 4)}      # which sheets of its lagging have come off: course, place round it


def _vessel(look: dict) -> Paint:
    """All round it, unrolled, its front in the middle, from the dome down to its foot."""
    key, much = look['key'], look['rust']
    p = Paint(2 * math.pi * VESSEL / 16, 32 / 16, 'vessel', key)
    w, h, r = p.w, p.h, p.rng('at')
    Y = lambda y: (39.5 - y) * 2
    if key == 'lagged':                                                 # tin over wool: a lap at each third flat, bands and screws
        p.fill(Tone('#6a6f6e', '#8d918e', '#adb0a9', '#c1c3ba', of='zinc'), .56)
        p.lift((p.cloud(30, 'broad', octaves=2) - .5) * .07 + (p.cloud(8, 'dent', octaves=3) - .5) * .05)
        lap = w / 10
        for i in range(10): p.joint(p.box(i * lap + .5, -9, i * lap + 1.5, h + 9, .2), .13, .5), p.lift(p.box(i * lap + 1.5, -9, i * lap + 2.5, h + 9, .2) * .05)
        for y in (HIGH_ - 7, HIGH_ - 14): p.joint(p.box(-9, Y(y) - .5, w + 9, Y(y) + .5, .2), .12, .5)
        p.lift(-p.draw(lambda d, at: [d.ellipse([*at(i * lap + 3.4 - .8, y - .8), *at(i * lap + 3.4 + .8, y + .8)], fill=255) for i in range(10) for y in np.arange(Y(HIGH_) + 4, Y(LOW_), 7)]) * .2)
    else:
        p.fill(Tone('#5a5c53', '#808175', '#a6a698', '#bcbbad', '#cbc9bb', of='steel') if key == 'plain' else tone(look['coat']), .5, of=None if key == 'plain' else 'paint')
        p.lift((p.cloud(34, 'broad', octaves=2) - .5) * .07 + (p.cloud(9, 'rub', octaves=3, stretch=2) - .5) * .035)
        for y in (HIGH_ - 7, HIGH_ - 14): p.joint(p.box(-9, Y(y) - .5, w + 9, Y(y) + .5, .2), .09, .3)
        for y0, y1, x in ((HIGH_, HIGH_ - 7, .16), (HIGH_ - 7, HIGH_ - 14, .83), (HIGH_ - 14, LOW_, .34)): p.joint(p.box(w * x, Y(y0), w * x + 1, Y(y1), .2), .09, .3)
    # From the flange down: rain, rust off its bolts, what boiled over
    _streaks(p, [r.uniform(0, w) for _ in range(16)], Y(HIGH_), (12, 40), (2, 6), '#565750', .30)
    _streaks(p, [r.uniform(0, w) for _ in range(round(8 + much * 18))], Y(HIGH_), (8, 30), (1.2, 3.2), RUST, .5)
    where = np.maximum(step(p.y, Y(LOW_ + 2.5), Y(LOW_ - 1)) * .7, step(np.abs(p.y - Y(HIGH_)), 5, 0) * .6)
    eaten(p, np.clip(where * (.4 + much * .8) + max(0, much - .6) * .55 * step(p.cloud(26, 'some', octaves=2), .35, .7), 0, 1.1), key, .22 + much * .4, cell=10)
    for x in (.125, .375, .625, .875): _streaks(p, [w * x + v for v in (-3, 1, 4)], Y(19), (6, 18), (1.4, 3), RUST, .55)      # below each lug it hangs by
    _streaks(p, [w * (k + .5) / 7 for k in range(7)], Y(HIGH_) + 1, (10, 26), (1.6, 3.4), RUST, .62)
    fx, fy = w * .125, Y(24)                                            # round the root of the pipe that feeds it
    p.lay(RUST, step(np.abs(np.hypot(p.x - fx, p.y - fy) - 9.5), 3.4, .6) * step(p.cloud(5, 'collar', octaves=3), .2, .5) * .8, .45), _streaks(p, [fx - 7, fx + 1, fx + 6], fy + 8, (12, 22), (1.8, 4), RUST, .7)
    if key == 'stripped':                                               # it ran out of the hatch, hot, and took the paint along
        c, y = w / 2, Y(21)
        burn_ = step(np.hypot((p.x - c) / 15, (p.y - y) / 11), 1.25, .75)
        p.lay('#2f2a23', np.clip(burn_ * step(p.cloud(6, 'burn', octaves=4), .12, .45), 0, 1) * .82), _streaks(p, [c + v for v in (-9, -5, -1, 3, 6, 10)], y + 4, (16, 34), (3, 7), '#2a2620', .9)
        _streaks(p, [c + v for v in (-11, 1, 8)], y + 4, (18, 30), (1.4, 3), '#7d7a4e', .7)
    p.lay(GRIME, step(p.y, Y(LOW_ + 4), Y(LOW_ - 3)) * .4, .5)
    return p


def _reactor(look: dict) -> Solid:
    """A closed vessel on four legs: a hatch in its front, a glass for the level, a stirrer driven from its top; the pipe that feeds it comes
    in on its left, what is done runs out below."""
    key = look['key']
    s = Solid(f'chemical_reactor_{key}', keep_colours=True)
    shell, dark, trim = f'flush:{look["coat"]}', 'coat:#434b46', 'coat:#5b645d'
    much, bare = look['rust'], key == 'stripped'

    for lx in (4.4, 27.6):
        for lz in (4.4, 27.6):
            s.box((lx - 2.8, 0, lz - 2.8), (lx + 2.8, 1.4, lz + 2.8), 'iron', skip=('down',), on={'up': lambda p: (bolts(p, 2, r=.8, colour='#54433a'), rusty(p, near(p, 3, 'nesw'), .5, 6))})
            s.box((lx - 1.5, 1.4, lz - 1.5), (lx + 1.5, 19.0, lz + 1.5), dark, skip=('down',), on={'side': lambda p: (rusty(p, step(p.y, p.h * .8, p.h), .45 + much * .3, 7), weep(p, (p.w * .5,), 2, (6, 14), strength=.5))})
            with s.turned(('y', math.degrees(math.atan2(-1 if lz < 16 else 1, 1 if lx < 16 else -1)), (lx, 0, lz))):      # the lug it hangs by, a web under it
                s.box((lx - 2.2, 18.8, lz - 2.1), (lx + 5.9, 20.2, lz + 2.1), trim, on={'up': lambda p: (bolt(p, 4.4, p.h * .28, .9, OLD), bolt(p, 4.4, p.h * .72, .9, OLD), rusty(p, near(p, 3, 'nesw'), .4 + much * .3, 6)), 'side': lambda p: rusty(p, near(p, 1.6, 's'), .5, 6)})
                s.box((lx + 1.4, 14.2, lz - .5), (lx + 5.7, 18.8, lz + .5), trim, skip=('up',), on={'side': lambda p: rusty(p, near(p, 3, 'n'), .5, 6)})

    # The vessel
    pic = _vessel(look)

    def where(q):
        return ((np.arctan2(16 - q[..., 0], 16 - q[..., 2]) / (2 * math.pi) + .5) % 1) * pic.w, (39.5 - q[..., 1]) * 2

    def part(y0, y1, a, b, name, caps=(False, False), keep_=None, **kw):
        before = len(s.patches)
        s.cyl('y', (16, 16), a, y0, y1, shell, sides=20, r2=b, caps=caps, name=name, **kw)
        if keep_: s.patches[before:] = [pa for i, pa in enumerate(s.patches[before:]) if keep_(i)]
        _round_from(s, before, pic, where)
    V, lagged = VESSEL, key == 'lagged'
    part(8.6, 10.4, V * .5, V * .86, 'foot', (True, False)), part(10.4, LOW_, V * .86, V, 'foot upper')
    if lagged:
        s.cyl('y', (16, 16), V, LOW_, HIGH_, 'lagging', sides=20, caps=(False, False), name='wool', on=lambda p: (p.lift((p.cloud(3, 'wool', octaves=3) - .5) * .14), p.lift(-p.every(9, .9, 'y') * .16), p.lay('#4c443a', p.patches(.3, 8, 'wet', edge=.3) * .6)))
        for n in range(3): part(HIGH_ - 7 * (n + 1), HIGH_ - 7 * n, V + .75, V + .75, f'tin {n}', keep_=lambda i, n=n: (n, i) not in PEELED, hollow=True)
        rim_ = lambda i, y, r_: (16 + r_ * math.sin(2 * math.pi * (i + .5) / 20), y, 16 + r_ * math.cos(2 * math.pi * (i + .5) / 20))
        for n, i in sorted(PEELED):                                     # the edge of the tin round each hole in it
            top_ = HIGH_ - 7 * n
            for j, at_ in ((i - 1, i), (i + 1, i + 1)):
                if (n, j) not in PEELED: s.quad([rim_(at_, top_, V - .1), rim_(at_, top_ - 7, V - .1), rim_(at_, top_ - 7, V + .75), rim_(at_, top_, V + .75)], 'zinc', both=True, name=f'edge {n} {i} {j}')
            for m, y in ((n - 1, top_), (n + 1, top_ - 7)):
                if 0 <= m < 3 and (m, i) not in PEELED: s.quad([rim_(i, y, V - .1), rim_(i, y, V + .75), rim_(i + 1, y, V + .75), rim_(i + 1, y, V - .1)], 'zinc', both=True, name=f'edge {n} {i} {m} flat')
        for y in (LOW_, HIGH_ - .3): s.cyl('y', (16, 16), V + .8, y - .5, y, 'zinc', sides=20)
        # one sheet hangs by its last screws
        with s.turned(('y', 0, (16, 0, 16))): s.quad([(9.4, 26, 5.0), (7.6, 18.6, 2.2), (11.2, 17.8, 1.4), (13.0, 25.6, 4.2)], 'zinc', both=True, on=lambda p: (p.lift((p.cloud(6, 'bent', octaves=3) - .5) * .12), rusty(p, near(p, 3, 'nesw'), .4, 6)), name='loose tin')
    else:
        for n in range(3): part(HIGH_ - 7 * (n + 1), HIGH_ - 7 * n, V, V, f'side {n}')
    part(34.6, 37.2, V, V * .80, 'dome'), part(37.2, 38.9, V * .80, V * .44, 'dome upper', (False, True))
    rim = lambda p: (p.lift(-p.box(-9, p.h * .5 - .5, 999, p.h * .5 + .5, .1) * .2), rusty(p, near(p, 1.4, 'ns') * .8, .4 + much * .3, 7))
    s.cyl('y', (16, 16), V + 1.5, HIGH_, 34.6, trim, sides=20, on=rim, cap=lambda p: [bolt(p, p.w / 2 + math.cos(a) * p.w * .465, p.h / 2 + math.sin(a) * p.w * .465, .8, OLD) for a in np.arange(20) * math.pi / 10] and None)

    # On top: the stirrer's motor on its gear, two stubs, a hook to lift the lid by
    if bare:
        s.cyl('y', (16, 16), 4.0, 38.9, 39.9, 'iron', sides=10, caps=(False, True), cap=ringed(.55, bolts_=8, at=.8, size=.8))
        s.cyl('y', (15.4, 16.4), 1.0, 39.6, 44.0, 'steel', sides=6, caps=(False, True)), wire(s, (20.4, 38.4, 15), (22.0, 39.8, 13.6), (24.8, 38.0, 12.4), (25.6, 35.0, 11.0), r=.3)
    else:
        s.cyl('y', (16, 16), 3.6, 38.9, 40.0, 'iron', sides=10), s.box((12.6, 40.0, 12.8), (19.4, 42.6, 19.2), trim, on={'side': lambda p: (bolts(p, 1.4, r=.6), rusty(p, near(p, 2, 's'), .4 + much * .3, 6)), 'up': lambda p: bolts(p, 1.4, r=.6)})
        s.cyl('y', (16, 16), 2.8, 42.6, 47.0, f'coat:{BLUE}', sides=10, on=lambda p: (p.lift(-p.every(2.2, .9, 'x', .5) * .14), rusty(p, near(p, 2, 's'), .5, 6))), s.cyl('y', (16, 16), 2.2, 47.0, 47.8, dark, sides=8, cap=lambda p: vent(p, 2, 2, p.w - 2, p.h - 2, 2.2))
        s.box((18.4, 43.6, 14.6), (20.6, 46.2, 17.4), dark), s.tube([(20.4, 44.4, 16), (22.0, 43.0, 16), (23.2, 39.0, 16.4), (25.4, 35.0, 17.0)], .4, 'rubber', sides=4, ends=False)
    for x, z, h_ in ((22.2, 19.6, 41.0), (10.4, 21.4, 39.8)):
        s.cyl('y', (x, z), 1.3, 35.4, h_, 'steel', sides=8, caps=(False, False)), s.cyl('y', (x, z), 2.2, h_, h_ + 1.2, 'iron', sides=8, cap=lambda p: (bolts(p, 2.2, r=.6), rusty(p, near(p, 2), .5, 6)))
    s.tube([(9.4, 36.4, 12.4), (9.0, 39.4, 12.0), (10.6, 39.8, 10.6), (11.6, 36.6, 9.8)], .45, 'old', sides=4, ends=False)

    # The hatch in its front, and beside it the glass that shows the level; over it the gauge
    if bare:                                                            # one looks in: the neck's wall, the crust the last of it left, a blade
        s.cyl('z', (16, 21), 4.6, 1.6, 7.4, trim, sides=12, caps=(False, False), on=lambda p: rusty(p, near(p, 3, 'ns'), .6, 6))
        s.cyl('z', (16, 21), 5.4, 1.5, 2.6, 'iron', sides=12, cap=lambda p: (ringed(.76, bolts_=10, at=.89, size=.7)(p), p.cut(step(flats(p, p.w / 2, p.h / 2, 12), 4.15, 4.05))), phase=0)
        hoop(s, (16, 21), (4.1, 1.5), (4.1, 4.4), 'old', 12, inward=True, turn=0, keep=True, on=lambda p, i: rusty(p, .5 * np.ones_like(p.x), .5, 5))

        def within(p: Paint):
            c, d = p.w / 2, np.hypot(p.x - p.w / 2, p.y - p.h / 2) / (p.w / 2)
            line_ = p.h * .64 + (p.cloud(7, 'crust', octaves=3) - .5) * 5
            p.lay('#4b4132', step(p.y, line_, line_ + 1.4) * .9), p.lay('#7a7258', step(np.abs(p.y - line_), 1.2, .4) * .8)
            p.lay('#6d726c', p.draw(lambda q, at: q.polygon([at(c - 10, c - 1), at(c + 3, c - 5.4), at(c + 4, c - 2.4), at(c - 9, c + 3)], fill=255)) * .9), p.lay('#8f938a', p.draw(lambda q, at: q.line([at(c - 10, c - 1), at(c + 3, c - 5.4)], fill=255, width=SS)) * .9)
            p.lay('#54574f', p.box(c + 2.4, 0, c + 5, line_, .3) * .85), p.lift(-step(d, .6, 1) * .10)
        disc(s, 'z', -1, (16, 21), 4.4, 4.2, 'dark', within, sides=12, phase=0)
        for pa in s.patches[-1:]: pa.keep = True
    else:
        s.cyl('z', (16, 21), 4.3, 2.8, 7.4, trim, sides=12, caps=(False, False)), s.cyl('z', (16, 21), 5.3, 2.7, 3.7, 'iron', sides=12, cap=ringed(-.2, bolts_=10, at=.89, size=.7))

    def lid():
        s.cyl('z', (16, 21), 5.3, 1.7, 2.6, 'coat:#6d746b', sides=12, cap=lambda p: ([bolt(p, p.w / 2 + math.cos(a) * p.w * .43, p.h / 2 + math.sin(a) * p.w * .43, .9, OLD) for a in (np.arange(10) + .5) * math.pi / 5], p.joint(step(np.abs(np.hypot(p.x - p.w / 2, p.y - p.h / 2) - p.w * .34), .8, .3), .12, .4), rusty(p, step(np.hypot(p.x - p.w / 2, p.y - p.h / 2), p.w * .38, p.w * .5), .5, 7)))
        s.box((13.0, 20.4, .9), (19.0, 21.6, 1.7), 'old'), s.box((21.0, 18.8, 1.6), (22.6, 23.2, 2.8), 'old')
    if bare:
        with s.turned(('y', -150, (22.2, 21, 2.0))): lid()
    else: lid()
    s.box((21.4, 18.0, 2.6), (23.0, 24.0, 4.2), 'old'), s.box((20.0, 20.0, 3.8), (22.6, 22.0, 6.4), 'iron')
    gx, gz = 8.2, 4.4
    for y in (15.6, 28.8): s.box((gx - 1.0, y, gz), (gx + 1.0, y + 1.6, 8.6), 'iron'), s.cyl('x', (y + .8, gz + 1), .7, gx - 2.0, gx - 1.0, f'coat:{HAND}', sides=6)
    s.box((gx - 1.3, 14.6, gz - .5), (gx + 1.3, 31.2, gz + .7), 'iron', on={'north': lambda p: _sight_glass(p, 2.2, 3, p.w - 2.2, p.h - 3, .08 if bare else .52, '#6c8d82' if key == 'catalyst' else '#737d6b')}, detail=2)
    s.cyl('z', (16, 30.0), .7, 4.0, 6.0, 'brass', sides=6, caps=(False, False)), s.cyl('z', (16, 30.0), 2.2, 3.78, 4.1, 'brass', sides=10), gauge(s, 16, 30.0, 3.8, 2.3, lambda p: dial_(p, at={'plain': .3, 'catalyst': .55, 'lagged': 0, 'stripped': .98}[key], glass='cracked' if bare else 'whole', seed=5), deep=.8, rim='brass')

    # What feeds it, square to the block beside it on its left (the middle one, the hind one); what drains it, to the lowest on its right
    s.cyl('x', (24, 24), 3.7, 20.0, 30.8, 'steel', sides=10, caps=(False, False), on=lambda p: (rusty(p, near(p, 3, 'ns'), .4 + much * .3, 7))), s.cyl('x', (24, 24), 5.8, 30.6, 32.0, 'iron', sides=12, cap=ringed(.62, bolts_=8, at=.82, size=.9), on=lambda p: rusty(p, near(p, 1.5, 'ns'), .5, 6))
    s.cyl('y', (16, 16), 2.0, 7.0, 8.8, 'iron', sides=8, caps=(True, False)), s.box((13.4, 5.6, 13.6), (18.6, 7.4, 18.4), 'iron', on={'side': lambda p: bolts(p, 1.2, r=.5)})
    s.cyl('z', (16, 6.0), 1.7, 16.0, 24.0, 'steel', sides=8, caps=(False, True)), s.cyl('y', (16, 24), 2.3, 4.0, 10.2, 'iron', sides=8), s.cyl('x', (8, 24), 1.9, 1.2, 16.0, 'steel', sides=8, caps=(False, False)), s.cyl('x', (8, 24), 5.8, 0, 1.4, 'iron', sides=12, cap=ringed(.34, bolts_=8, at=.8, size=.9))      # as wide as the other: it covers the bore of a pipe_large
    s.cyl('z', (16, 6.4), .5, 9.6, 13.6, 'iron', sides=5, caps=(False, False)), ring(s, 'z', (16, 6.4, 9.7), 2.3, .36, f'coat:{HAND}', 10, sides=4)
    for a in (0, 90): c, d = 2.2 * math.cos(math.radians(a + 20)), 2.2 * math.sin(math.radians(a + 20)); s.tube([(16 - c, 6.4 - d, 9.7 + a / 900), (16 + c, 6.4 + d, 9.7 + a / 900)], .26, f'coat:{HAND}', sides=3, ends=False)

    if key == 'catalyst':                                               # one thread of light, well clear of the gauge
        x, z = 24.4, 6.2
        s.box((x - .9, 11.0, z), (x + .9, 32.4, z + 1.7), 'coat:#4e5a56', on={'north': lambda p: p.lift(-p.box(p.w / 2 - 1.2, -9, p.w / 2 + 1.2, p.h + 9, .2) * .1)})
        s.box((x - .36, 11.8, z - .32), (x + .36, 31.6, z), 'glow:#78b8b0', skip=('south',), lit=10, shade=False)
        for y in (13.4, 21.4, 29.4): s.box((x - 1.3, y, z - .6), (x + 1.3, y + 1.2, z + 2.0), 'steel', on={'north': lambda p: bolts(p, .9, r=.45)})
        s.tube([(x, 32.2, z + .9), (x, 35.4, z + .9), (x - .6, 37.0, z + 2.0), (x - 2.6, 38.0, z + 4.0), (x - 4.6, 37.8, z + 5.6)], .8, 'coat:#4e5a56', sides=5), s.tube([(x, 11.2, z + .9), (x, 9.6, z + 1.4), (x - 2.4, 8.8, z + 3.8), (x - 5.4, 9.2, z + 6.6)], .8, 'coat:#4e5a56', sides=5)
    return s


@makes('chemical_reactor')
def chemical_reactor(k):
    vessel = [*[[x, 0, z, x + 5, 21, z + 5] for x in (2, 25) for z in (2, 25)], [4, 8, 4, 28, 39, 28], [10, 15, 1, 22, 27, 4], [28, 18, 18, 32, 30, 30]]
    k.big('chemical_reactor', (2, 3, 2), None, states={f'variant={i}': _reactor(look) for i, look in enumerate(REACTORS)},
          shape={'': [*vessel, [12, 39, 12, 21, 47, 20]], 'variant=3': [*vessel, [12, 39, 12, 20, 40, 20]]})      # without its stirrer: the flange alone


# --- 6. Chemical Rail Tank Car (3x3x7, main=31, variant=0 grey green | 1 faded cream | 2 rusted through) ------------------

CY, BARREL, Z0, Z1 = 26.4, 16.2, 13.0, 103.0                            # the barrel: its axis over x = 24, how big round, from where to where
HEAD = ((0, 1), (2.7, .90), (4.7, .56))                     # its dished ends: how far out, how much of the radius is left
TANKS = (
    dict(key='green', coat='#666f63', band='#8d7d51', ink='#b9b6a4', number='タキ 5618', rust=.42, moss=.10, off=(0,)),
    dict(key='cream', coat='#a39d89', band='#5c6f68', ink='#4a4d46', number='タキ 1173', rust=.58, moss=.16, off=(1, 2)),
    dict(key='brown', coat='#776f62', band='#7b6c4a', ink='#a8a494', number='タキ 3042', rust=1.0, moss=.24, off=(0, 1, 3)),
)


def _streaks(p: Paint, xs, y: float, long, wide, colour, strength: float) -> None:
    """What has run down a flank, all of these columns at once."""
    p.lay(colour, p.runs('streaks', round(y), len(xs), colour if isinstance(colour, str) else 'tone', xs=list(xs), top=y, length=long, width=wide, soft=.8) * strength, .45)


def _old_paint(p: Paint, look: dict, broad: float = 46) -> None:
    """Thick paint that has stood in the open for as long as nobody came: chalky in patches, darker where the rain goes down."""
    p.fill(tone(look['coat']), .5, of='paint')
    p.lift((p.cloud(broad, 'broad', octaves=2, stretch=3) - .5) * .03)
    p.lift((p.cloud(9, 'rub', octaves=3, stretch=6) - .5) * .05)
    p.lay('#b0ae9e', p.patches(.2, 13, 'chalk', edge=.4, octaves=3) * .16)


def _flank(look: dict, side: str) -> Paint:
    """One side of the barrel laid flat, from its top line down to the one at its belly, as one reads it standing before it: what
    runs down it runs down the picture."""
    L, H = Z1 - Z0, math.pi * BARREL
    p = Paint(L / 16, H / 16, 'tank flank', look['key'], side, wrap=False)
    r, w, h, much = p.rng('at'), p.w, p.h, look['rust']
    X = lambda z: (z - Z0) * 2 if side == 'west' else (Z1 - z) * 2       # as seen from outside
    _old_paint(p, look)
    b0, b1 = sorted((X(53.4), X(62.6)))
    p.lay(tone(look['band']), p.box(b0, -9, b1, h + 9, .3) * (1 - p.patches(.16 + much * .3, 9, 'band worn', edge=.08)) * .92)
    # Three hoops of plate, welded end to end, and the seam along each, not in one line
    hoops = [X(z) for z in (Z0 + 22.5, Z0 + 45, Z0 + 67.5)]
    for i, x in enumerate(hoops): p.joint(p.box(x - .5, -9, x + .5, h + 9, .2), .10, .4), p.lift(p.box(x + .5, -9, x + 1.4, h + 9, .3) * .04)
    for i in range(4): y = h * (.63 if i % 2 else .70); p.joint(p.box(i * w / 4, y - .5, (i + 1) * w / 4, y + .5, .2), .09, .4)
    # What was spilled at the hatch when it was filled, down over the band
    _streaks(p, [X(58) + v for v in (-15, -9, -3, 4, 10, 16)], 0, (34, h * .95), (3, 8), '#34322c', .62)
    p.lay('#3a372f', step(np.hypot((p.x - X(58)) / 26, p.y / 26), 1.05, .5) * step(p.cloud(7, 'spill', octaves=4), .25, .6) * .6)
    # Rust: from under the walkway, the straps, the welds, and along the belly where it stays wet
    x, (kind, number) = X(40) if side == 'west' else X(76), look['number'].split()
    words_ = p.box(x - 27, h * .30 - 4, x + 27, h * .30 + 50, 8)          # it leaves off round the letters: they were painted over sound plate
    where = np.maximum.reduce([step(p.y, 20, 3) * .55, step(p.y, h * .78, h) * .85, *[near_line(p, X(z), 5) * .75 for z in STRAPS], *[near_line(p, x_, 3.5) * .5 for x_ in hoops]])
    begins = [(X(z) + d, h * v) for z in STRAPS for d, v in ((-7, .42), (8, .30))] + [(x_ + 3, h * v) for x_, v in zip(hoops, (.52, .34, .60))] + [(X(z), h * .2) for z in (34, 50, 66, 82)] + [(w * a, h * (.63 if k % 2 else .70)) for k, a in enumerate((.12, .38, .62, .9))]
    begins = [begins[k] for k in r.permutation(len(begins))[:round(3 + much * 8)] if not (abs(begins[k][0] - x) < 34 and h * .1 < begins[k][1] < h * .3 + 62)]
    spots, bx_, by_ = np.zeros_like(p.x), p.x + (p.cloud(7, 'edge x', octaves=4) - .5) * 13, p.y + (p.cloud(6, 'edge y', octaves=4) - .5) * 13
    for bx, by in begins:                                               # at a weld, a strap, a bracket; from there down
        rx, ry = r.uniform(5, 8 + 4 * much), r.uniform(9, 15 + 8 * much)
        spots = np.maximum(spots, step(np.hypot((bx_ - bx) / rx, (by_ - by - ry * .5) / np.where(by_ < by + ry * .5, ry * .6, ry)), 1.15, .45))
    eaten(p, np.clip(np.maximum(where, spots * .85) * (.55 + much * .75) + max(0, much - .7) * 1.1, 0, 1.2) * (1 - words_) * (.62 if much > .8 else .8), look['key'] + side, .34 + much * .5, cell=5)
    for bx, by in begins:                                               # each run begins in the rust it comes from, no two at one height
        xs = np.cumsum(r.uniform(4, 7, 4)); xs += bx - xs.mean()
        starts = [(x_, y_) for x_, y_ in zip(xs, by + r.uniform(0, 11, 4)) if 0 < x_ < w and spots[min(p.H - 1, int(y_ * SS)), int(x_ * SS)] > .6]
        if starts: p.lay('#5a3626', p.runs('from', round(bx), round(by), xs=[a for a, _ in starts], top=[b for _, b in starts], length=(16, 40), width=(1.6, 3.2), soft=.8) * .85 * (1 - words_), .45)
    _streaks(p, [v for v in (r.uniform(4, w - 4) for _ in range(round(12 + 15 * much))) if abs(v - x) > 30], h * .13, (14, 52), (1.4, 4), RUST, .5)
    # Its number and what it may carry, stencilled; whoever counted wagons last went over it with fresh paint
    for word, y, size in ((kind, .30, 15), (number, .30 + 16 / h, 17), ('35t', .30 + 37 / h, 13)): text(p, word, x, h * y, size, look['ink'], anchor='middle', worn=0, gap=.4, strength=.92 - much * .2)
    _streaks(p, [r.uniform(4, w - 4) for _ in range(9)], 0, (26, 74), (2, 6), '#4a4a40', .3)
    p.lay(DUST, step(p.y, 24, 4) * step(p.cloud(16, 'dust', octaves=4), .3, .7) * .42, .6)
    p.lay(MOSS_, step(p.y, h * .3, 2) * p.patches(look['moss'], 10, 'moss', edge=.06) * .8, np.clip(.45 + (p.cloud(3, 'mt', octaves=3) - .5) * .6, 0, 1))
    p.lay(GRIME, step(p.y, h * .8, h) * .45, .5)
    return p


def near_line(p: Paint, x: float, reach: float) -> np.ndarray:
    return step(np.abs(p.x - x), reach, 0)


def _tank_end(look: dict, side: str) -> Paint:
    """A dished end, seen from in front."""
    n = BARREL * 2 / 16
    p = Paint(n, n, 'tank end', look['key'], side, wrap=False)
    c, much = p.w / 2, look['rust']
    d = np.hypot(p.x - c, p.y - c) / c
    _old_paint(p, look, 34)
    p.joint(step(np.abs(d - .955), .035, .012), .10, .4)
    _streaks(p, [c + v for v in (-22, -13, -5, 6, 15, 24)], 3, (20, 50), (2, 5), '#4a4a40', .4)
    _streaks(p, [c + v for v in (-26, -18, -9, 1, 10, 19, 27)], 2, (20, 50), (2.5, 6), '#8f8d7e' if much < .5 else '#5b564a', .30)
    low = step(p.y, c * 1.35, p.h) * step(d, .55, 1)
    eaten(p, np.clip(np.maximum(low, step(d, .9, 1) * .6) * (.6 + much * .7) + max(0, much - .7) * 1.0, 0, 1.2), look['key'] + side, .3 + much * .45, cell=11)
    _streaks(p, [c + v for v in (-19, -8, 11, 20)], c * .55, (12, 34), (1.2, 3), RUST, .5)
    p.lay(MOSS_, step(p.y, p.h * .74, p.h) * p.patches(look['moss'] + .05, 8, 'moss', edge=.06) * .75, .45)
    return p


def _round_from(s: Solid, before: int, picture, where) -> None:
    """Gives the round faces drawn since {@code before} their pieces of a picture painted whole ({@code where}: a face's spots, (H, W, 3), to
    its texels), and lights each by the way it looks: the game does so by the nearest of six ways, which makes a round thing a box."""
    for pa in s.patches[before:]:
        def on(p, pa=pa):
            lu, lv = np.linalg.norm(pa.u), np.linalg.norm(pa.v)
            q = pa.p + (p.x / p.k / lu)[..., None] * pa.u + (p.y / p.k / lv)[..., None] * pa.v
            x, y = where(q)
            at = np.clip((y * SS).astype(int), 0, picture.H - 1), np.clip((x * SS).astype(int), 0, picture.W - 1)
            p.lab = picture.lab[at].copy()
        nx, ny, nz = pa.n
        bright = nx * nx * .70 + nz * nz * .80 + ny * ny * (1 if ny > 0 else .5)
        pa.on, pa.shade, pa.dim = on, False, 1 - bright ** .73


STRAPS = (25.0, 91.0)


def _tank_body(s: Solid, look: dict) -> None:
    sides, coat = 20, f'flush:{look["coat"]}'
    for side in ('west', 'east'):                                       # the two flanks: the faces that look that way
        pic = _flank(look, side)

        def where(q, side=side):
            a = np.arctan2(np.abs(q[..., 0] - 24), q[..., 1] - CY)
            return (q[..., 2] - Z0 if side == 'west' else Z1 - q[..., 2]) * 2, a * BARREL * 2
        for z0, z1 in ((13, 43), (43, 73), (73, 103)):
            before = len(s.patches)
            s.cyl('z', (24, CY), BARREL, z0, z1, coat, sides=sides, caps=(False, False), name=f'barrel {side} {z0}')
            mine = [pa for pa in s.patches[before:] if (pa.n[0] < 0) == (side == 'west')]
            s.patches[before:] = mine
            _round_from(s, before, pic, where)
    for side, z, way in (('north', Z0, -1), ('south', Z1, 1)):
        pic = _tank_end(look, side)
        where = lambda q, way=way: ((BARREL - (q[..., 0] - 24) * -way) * 2, (CY + BARREL - q[..., 1]) * 2)
        for (a, ra), (b, rb) in zip(HEAD, HEAD[1:]):
            before, last = len(s.patches), b == HEAD[-1][0]
            lo, hi = sorted((z + way * a, z + way * b))
            s.cyl('z', (24, CY), BARREL * (ra if way > 0 else rb), lo, hi, coat, sides=sides, r2=BARREL * (rb if way > 0 else ra), caps=(last and way < 0, last and way > 0), name=f'end {side} {a}')
            _round_from(s, before, pic, where)


def _placard(p: Paint) -> None:
    """The diamond for what burns: a flame, and nothing one has to read."""
    c, r = p.w / 2, p.w / 2 - 1.5
    d = np.abs(p.x - c) + np.abs(p.y - p.h / 2)
    p.lay('#2c2d2a', step(d, r + .4, r - .4)), p.lay('#a2513f', step(d, r - 1.8, r - 2.6))
    flame = [(c - .6, 5.6), (c + 2.4, 9.4), (c + 3.4, 12.6), (c + 5.6, 10.8), (c + 6.6, 16.2), (c + 4.6, 20.6), (c, 22.4), (c - 4.6, 20.6), (c - 6.6, 16.4), (c - 4.6, 11.8), (c - 2.6, 13.4), (c - 2.0, 9.0)]
    p.lay('#26272a', p.draw(lambda q, at: q.polygon([at(*v) for v in flame], fill=255)))
    p.lay('#a2513f', p.draw(lambda q, at: q.polygon([at(*v) for v in ((c + .2, 14), (c + 2.6, 17.6), (c + 1.4, 20.6), (c - 1.8, 20.4), (c - 2.4, 17.4))], fill=255)))
    p.cut(step(d, r + .2, r + .7))
    p.lay(DUST, p.patches(.3, 8, 'dust', edge=.4) * .3)


def _danger_plate(p: Paint) -> None:
    """The black plate with the one yellow letter that every load of this kind has to carry."""
    p.lay('#26282a', 1), p.lift(-(1 - p.box(1, 1, p.w - 1, p.h - 1, .3)) * .05)
    text(p, '危', p.w / 2, 2, p.h - 4, '#b39a4e', anchor='middle', worn=.12)
    rusty(p, near(p, 3, 'nesw') * .8, .5, 7)


RAIL = -10.6                                                            # the head of the rails below, as for the railcar (train.py)


def _wheel(p: Paint) -> None:
    """A cast wheel from the side: its tyre worn bright, the dish within it, the hub."""
    d = np.hypot(p.x - p.w / 2, p.y - p.h / 2) / (p.w / 2)
    p.lift(step(d, .80, .84) * .07 - step(np.abs(d - .78), .05, .02) * .16 - step(d, .74, .5) * step(d, .2, .3) * .04 + step(d, .24, .2) * .06)
    p.lay('#3b3532', step(np.abs(d - .27), .04, .02) * .7)


def _bogie(s: Solid, z: float) -> None:
    """Two pairs of wheels on the rails of the {@code rail_track} below, in a cast frame with its springs."""
    for wz in (z - 9.8, z + 9.8):
        s.cyl('x', (RAIL + 6.9, wz), 1.1, 16, 32, 'iron', sides=6, caps=(False, False))
        for x in (13.9, 31.6): s.cyl('x', (RAIL + 6.9, wz), 6.9, x, x + 2.5, 'rust_old', sides=12, cap=_wheel, detail=.6)
    for x0, x1, out in ((9.4, 11.8, 'west'), (36.2, 38.6, 'east')):
        s.box((x0, -1.4, z - 13.4), (x1, 1.0, z + 13.4), 'old', on={out: lambda p: (seam(p, 0, p.h * .5, p.w, p.h * .5, .7, .1), bolts(p, 1.6, 9, .6), rusty(p, near(p, 3, 's'), .5, 8))})
        s.box((x0, -5.6, z - 5.2), (x1, -3.6, z + 5.2), 'old')
        for a, b in ((z - 7.4, z - 5.2), (z + 5.2, z + 7.4)): s.box((x0, -5.6, a), (x1, -1.4, b), 'old')
        for wz in (z - 9.8, z + 9.8):
            m = x0 - .9 if out == 'west' else x1
            s.box((m, -5.8, wz - 2.3), (m + .9, -1.6, wz + 2.3), 'iron', on={out: lambda p: (panel(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, None, .07), bolts(p, 1.3, r=.5))})
        for dz in (-2.6, 2.6): s.cyl('y', ((x0 + x1) / 2, z + dz), 1.5, -3.6, -1.4, 'rust', sides=6, caps=(False, False), on=lambda p: p.lift(-p.every(1.9, .8, 'y', .4) * .22))
    s.box((9.8, 1.0, z - 3.4), (38.2, 3.6, z + 3.4), 'iron', detail=.5)


def _underframe(s: Solid) -> None:
    dark = 'coat:#3c403c'
    s.box((19, 2.8, 3), (29, 9.4, 109), dark, detail=.5)
    for x0, x1, out in ((5.4, 7.6, 'west'), (40.4, 42.6, 'east')):      # a channel with its lips out
        web = lambda p: (bolts(p, 2.4, 26, .7), weep(p, [12, 47, 88, 131, 170, 199], 1, (3, 8), strength=.6), rusty(p, near(p, 4, 's'), .55, 9))
        s.box((x0, 4.6, 3), (x1, 9.6, 109), dark, on={out: web}, only=(out,)), s.box((x0, 4.6, 3), (x1, 9.6, 109), dark, skip=(out, 'north', 'south'), detail=.4)
        m = x0 - .8 if out == 'west' else x1
        for y in (4.6, 8.9): s.box((m, y, 3), (m + .8, y + .7, 109), 'old' if y < 5 else dark, detail=.5, skip=('north', 'south'))
    for z0, z1 in ((1.0, 3.0), (109.0, 111.0)): s.box((4.8, 2.6, z0), (43.2, 9.8, z1), dark, on={'side': lambda p: (bolts(p, 2.4, 14, .7), rusty(p, near(p, 4, 'ns'), .5, 9))})
    for z in (16, 40, 76, 100): s.box((7.6, 5.4, z - 1), (40.4, 8.4, z + 1), 'iron', detail=.5, skip=('west', 'east'))
    for z0, z1 in ((3, 11.4), (104.6, 109)): s.box((7.6, 9.0, z0), (40.4, 9.8, z1), 'zinc', on={'up': _treads})
    for z, way in ((1.0, -1), (111.0, 1)):                              # a knuckle coupler, and the hose beside it
        off = .06 * (way + 1); a, b = sorted((z, z + way * 2.4)); s.box((21.6 + off, 3.4 + off, a), (26.4 - off, 7.4 - off, b), 'old')
        a, b = sorted((z + way * 2.4, z + way * 4.6)); s.box((20.6 - off, 2.4 - off, a), (23.9 + off, 8.2 + off, b), 'rust_old'), s.box((24.4 + off, 3.4 + off * 2, a), (27.0 - off, 7.4 - off * 2, b), 'old')      # not quite alike: two wagons stand with these in each other
        s.tube([(31, 4.6, z), (31.2, 3.6, z + way * 1.6), (31.0, .8, z + way * 2.2), (29.2, -1.2, z + way * 2.0)], .55, 'rubber', sides=5)
        s.box((28.2, -2.4, z + way * 2.0 - .7), (29.8, -.8, z + way * 2.0 + .7), 'old')
    s.cyl('z', (33.6, .2), 2.5, 42, 53, 'coat:#4c514c', sides=10, on=lambda p: rusty(p, near(p, 3, 'ns'), .5, 7))         # the brake's cylinder, its tank, the rods
    s.cyl('z', (13.4, .4), 2.9, 60, 76, 'coat:#4c514c', sides=10, on=lambda p: rusty(p, near(p, 3, 'ns'), .5, 7))
    s.tube([(33.6, .2, 42), (30, .6, 36), (24, 1.2, 34)], .5, 'old', sides=4); s.tube([(24, 1.4, 53), (24, 1.4, 76)], .5, 'old', sides=4)
    # Where it was emptied: a valve under the belly and a pipe with a blind flange to each side
    s.cyl('y', (24, 58), 2.0, -.2, 2.8, 'iron', sides=8, caps=(True, False))
    s.cyl('x', (.8, 58), 1.35, 8.2, 39.8, 'old', sides=8, caps=(False, False))
    for x in (7.0, 39.8): s.cyl('x', (.8, 58), 2.4, x, x + 1.2, 'iron', sides=10, cap=ringed(-.2, bolts_=8, at=.74, size=.6))
    for x in (12.6, 34.2): s.cyl('y', (x, 58), .4, .8, 3.4, 'iron', sides=5), ring(s, 'y', (x, 3.3, 58), 1.6, .3, f'coat:{HAND}', 8)


def _treads(p: Paint) -> None:
    """Grating one walks on: dark between its bars, worn bright on them."""
    gaps = 1 - np.maximum(p.every(4, 1.5, 'x', 1), p.every(8, 1.2, 'y', 1))
    p.lay('#1f2321', gaps * .9)                                         # not the zinc made darker: that comes out blue
    rusty(p, near(p, 4, 'nesw'), .45, 8)


def _saddle(s: Solid, z: float) -> None:
    """The cradle one rests in, cut to its round, and the strap over it with its nuts."""
    at = lambda a: (24 + (BARREL + .1) * math.sin(math.radians(a)), CY - (BARREL + .1) * math.cos(math.radians(a)))
    steps = (-54, -36, -18, 0, 18, 36, 54)
    for a, b in zip(steps, steps[1:]):
        (x0, y0), (x1, y1) = at(a), at(b)
        for zz, way in ((z - 2.6, -1), (z + 2.6, 1)): s.flat([(x0, 9.2, zz), (x1, 9.2, zz), (x1, y1, zz), (x0, y0, zz)], (0, 0, way), 'coat:#3c403c', name=f'saddle {z} {a}')
    for x, way in ((at(-54)[0], -1), (at(54)[0], 1)): s.flat([(x, 9.2, z - 2.6), (x, 9.2, z + 2.6), (x, at(54)[1], z + 2.6), (x, at(54)[1], z - 2.6)], (way, 0, 0), 'coat:#3c403c', name=f'saddle {z} side')
    s.cyl('z', (24, CY), BARREL + .2, z - 1.2, z + 1.2, 'old', sides=20, on=lambda p: p.lift(-p.box(-9, .8, 999, 1.5, .2) * .1), caps=(False, False))
    for x in (at(-54)[0] - 1.6, at(54)[0]): s.box((x, 9.6, z - 1.1), (x + 1.6, 14.4, z + 1.1), 'iron')


def _ladder(s: Solid, side: str, z0: float, z1: float) -> None:
    """Up a flank: straight from the sill to where the barrel is widest, then lying over its round, a hand's breadth off, to the walkway."""
    way, r = (-1 if side == 'west' else 1), BARREL + 1.5
    at = lambda a: (24 + way * r * math.sin(math.radians(a)), CY + r * math.cos(math.radians(a)))
    path = [(24 + way * r, 9.6), (24 + way * r, CY), *[at(a) for a in (72, 54, 37, 21)]]
    for z in (z0, z1): s.tube([(x, y, z) for x, y in path], .45, 'zinc', sides=4, ends=False)
    lens = [0]
    for (a, b), (c, d) in zip(path, path[1:]): lens.append(lens[-1] + math.hypot(c - a, d - b))
    for at_ in np.arange(3.0, lens[-1] - .6, 4.1):
        x, y = (np.interp(at_, lens, [q[i] for q in path]) for i in (0, 1))
        s.tube([(x, y, z0 + .3), (x, y, z1 - .3)], .33, 'zinc', sides=3, ends=False)
    for a in (90, 49):                                                  # what holds it to the barrel
        x, y = at(a); u, v = 24 + (x - 24) * (BARREL - .3) / r, CY + (y - CY) * (BARREL - .3) / r
        for z in (z0, z1): s.tube([(u, v, z), (x, y, z)], .5, 'old', sides=3, ends=False)


def _deck(s: Solid, look: dict) -> None:
    """On top: planks of grating round the hatch, on brackets, a rail on each side of where the ladder comes up."""
    y, off = 43.6, look['off']
    planks = [((16.6, 31), (20.6, 57)), ((27.4, 31), (31.4, 57)), ((16.6, 57), (20.6, 85)), ((27.4, 57), (31.4, 85)), ((20.6, 31), (27.4, 47)), ((20.6, 69), (27.4, 85))]
    first = len(s.patches)
    for i, ((x0, a), (x1, b)) in enumerate(planks):
        if look['key'] == 'brown' and i == 5:                           # one plank has let go at an end
            with s.turned(('x', -7, (24, y, 85)), ('y', 5, (24, y, 85))): s.box((x0, y, a), (x1, y + .8, b), 'zinc', on={'up': _treads})
        else: s.box((x0, y + .03 * (i % 3), a), (x1, y + .8 + .03 * (i % 3), b), 'zinc', on={'up': _treads})
    if look['key'] == 'brown':                                          # they end at the hatch's neck: one looks into it
        def clear(p: Paint, pa, was):
            if was: was(p)
            x, z = (pa.p[i] + pa.u[i] * p.x / p.w + pa.v[i] * p.y / p.h for i in (0, 2))
            p.cut(np.hypot(x - 24, z - 58) < 5)
        for pa in s.patches[first:]: pa.on = lambda p, pa=pa, was=pa.on: clear(p, pa, was)
    for z in (34, 50, 66, 82):
        for x0, x1 in ((16.8, 19.4), (28.6, 31.2)): s.box((x0, 39.4, z - .8), (x1, y, z + .8), 'old')
    rails = [(x, a, b) for x in (16.4, 31.6) for a, b in ((31.6, 50), (66, 84.4))]
    for i, (x, a, b) in enumerate(rails):
        way = -1 if x < 24 else 1
        bent = i in off
        with s.turned(('z', -way * (38 if i % 2 else 64), (x, y + .6, 0))) if bent else s.turned():
            s.tube([(x, y - .6, a), (x, y + 5.8, a), (x, y + 6.6, a + .8), (x, y + 6.6 - (1.4 if bent else 0), (a + b) / 2), (x, y + 6.6, b - .8), (x, y + 5.8, b), (x, y - .6, b)], .42, 'zinc', sides=4, ends=False)
            s.tube([(x, y + 3.3, a), (x, y + 3.3, b)], .3, 'zinc', sides=3, ends=False)
    # The hatch, its lid held down by a bar; beside it the valve that blows before the barrel does
    s.cyl('y', (24, 58), 5.6, 41.2, 45.4, 'iron', sides=14, caps=(False, look['key'] == 'brown'), on=lambda p: rusty(p, near(p, 3, 's'), .5, 8), cap=lambda p: (p.cut(step(flats(p, p.w / 2, p.h / 2, 14), 4.65, 4.55)), rusty(p, step(np.hypot(p.x - p.w / 2, p.y - p.h / 2), p.w * .4, p.w * .5), .7, 7)))
    if look['key'] == 'brown':                                          # one looks in: the neck's wall, the dark in the barrel
        n, rim = len(s.patches), [(24 + 4.6 * math.cos(math.pi * i / 7), 58 + 4.6 * math.sin(math.pi * i / 7)) for i in range(15)]
        for i, ((x0, z0), (x1, z1)) in enumerate(zip(rim, rim[1:])): s.quad([(x0, 45.4, z0), (x0, 42.8, z0), (x1, 42.8, z1), (x1, 45.4, z1)], 'old', on=lambda p: (rusty(p, near(p, 1.4, 'n'), .6, 5), p.lift(-step(p.y, 0, p.h) * .16)), both=True, name=f'neck {i}')
        disc(s, 'y', 1, (24, 58), 42.8, 4.7, 'dark', sides=14)
        for pa in s.patches[n:]: pa.keep = pa.plain = True                # inside the mass of the neck: else left out, or black
    lid = lambda: (s.cyl('y', (24, 58), 6.1, 45.4, 46.4, 'coat:#4c514c', sides=14, cap=lambda p: ([bolt(p, p.w / 2 + math.cos(a) * p.w * .42, p.h / 2 + math.sin(a) * p.w * .42, .9, OLD) for a in np.arange(10) * math.pi / 5], rusty(p, near(p, 5, 'nesw'), .5, 8))),
                   s.cyl('y', (24, 58), 4.4, 46.4, 47.3, 'coat:#4c514c', sides=12, r2=2.8), s.box((17.6, 46.5, 57.2), (30.4, 47.5, 58.8), 'old'))
    if look['key'] == 'brown':
        with s.turned(('z', 104, (30.6, 45.4, 58))): lid()
    else: lid()
    s.box((30.2, 43.8, 56.4), (31.6, 47.0, 59.6), 'iron')
    s.cyl('y', (24, 49.6), 1.5, 41.4, 46.0, 'iron', sides=8), s.cyl('y', (24, 49.6), 2.1, 46.0, 48.4, f'coat:{HAND}', sides=8, r2=1.4)
    s.tube([(24, 41.6, 66.4), (24, 46.6, 66.4), (24, 47.6, 67.4), (24, 46.4, 68.4)], .8, 'old', sides=6)


def _tank_car(look: dict) -> Solid:
    s = Solid(f'rail_tank_car_{look["key"]}', even=True, keep_colours=True, ground=False)
    for z in (23.0, 89.0): _bogie(s, z)
    _underframe(s)
    _tank_body(s, look)
    for z in STRAPS: _saddle(s, z)
    _deck(s, look)
    for side in ('west', 'east'): _ladder(s, side, 55.4, 60.6)
    # The diamond stands on two stays a little off each flank; the black plate hangs at both ends
    for x, out in ((24 - BARREL - 1.0, 'west'), (24 + BARREL + .5, 'east')):
        z = 75 if out == 'west' else 33
        s.box((x, CY - 4, z), (x + .5, CY + 4, z + 8), 'plastic:#2c2d2a', only=('west', 'east'), on={out: _placard, ('east' if out == 'west' else 'west'): lambda p: p.cut(step(np.abs(p.x - p.w / 2) + np.abs(p.y - p.h / 2), p.w / 2 - 1.3, p.w / 2 - .8))}, detail=2, hollow=True)
        for dz in (2.8, 5.2): s.box((x - .3 if out == 'east' else x + .5, CY - .5, z + dz - .4), (x + .1 if out == 'east' else x + 1.3, CY + .5, z + dz + .4), 'old')
    for z, out in ((8.0, 'north'), (107.6, 'south')):
        s.box((10.4, 10.6, z), (16.8, 17.0, z + .4), 'iron', on={out: _danger_plate}, detail=2)
        s.box((13, 9.6, z), (14.2, 10.6, z + .4), 'old')
    # Rails to hold at the front end, and the wheel of the brake
    for x in (7.2, 40.8): s.tube([(x, 9.4, 2.4), (x, 23.4, 2.4), (x, 24.6, 3.6), (x, 24.6, 8.2), (x, 23.4, 9.4), (x, 9.4, 9.4)], .45, 'zinc', sides=4, ends=False)
    s.tube([(7.4, 22.3, 2.25), (40.6, 22.3, 2.25)], .36, 'zinc', sides=4, ends=False)
    s.cyl('y', (33.4, 2.6), .6, 9.4, 21.6, 'old', sides=6), ring(s, 'y', (33.4, 21.4, 2.6), 3.1, .42, f'coat:{HAND}', 8)
    for i, a in enumerate((20, 110)): c, d = 3.0 * math.cos(math.radians(a)), 3.0 * math.sin(math.radians(a)); s.tube([(33.4 - c, 21.3 + .1 * i, 2.6 - d), (33.4 + c, 21.3 + .1 * i, 2.6 + d)], .28, f'coat:{HAND}', sides=3, ends=False)
    return s


@makes('rail_tank_car')
def rail_tank_car(k):
    """A tank wagon for chemicals, a round barrel strapped into its cradles. It stands a block above {@code rail_track}, its wheels reach down
    to those rails. 0 grey green; 1 cream, gone chalky; 2 nearly all rust, its hatch open."""
    k.big('rail_tank_car', (3, 3, 7), None, states={f'variant={i}': _tank_car(look) for i, look in enumerate(TANKS)},
          shape=[[4, 0, 1, 44, 10, 48], [8, 0, 48, 40, 10, 68], [4, 0, 68, 44, 10, 111],      # the frame gives way before the ladders, or nobody would get on to them
                 [8, 10, 9, 40, 36, 107], [12, 36, 9, 36, 40, 107], [16, 40, 9, 32, 43, 107],      # the round of the barrel, in steps one walks up
                 [16, 43, 31, 32, 44.5, 85], [18, 44.5, 52, 30, 47, 64]])      # the walkway as high as its planks, the hatch in it
    k.show('rail_tank_car on its track', *[(f'rail_tank_car[facing=north,part={x + 3 * (y + 3 * z)},variant=0]', x, y + 1, z) for x in range(3) for y in range(3) for z in range(7)], *[(f'rail_track[facing=north,part={x}]', x, 0, z) for x in range(3) for z in range(-1, 8)])


# --- 7. Sawtooth Factory Skylight (1x1x1, along='x', condition=whole|broken) ----------------------------------------


def _dull(seed: int, foot: bool = False) -> Paint:
    """Wired glass with nothing on it one would know again; {@code foot}: what the rain left lies along its lower edge."""
    p = Paint(1, 1, 'dull pane', seed)
    p.fill(Tone('#5d6c69', '#80908b', '#9daaa3', '#b7c0b6', '#cdd2c7'), .5 + (p.cloud(20, 'b', octaves=2) - .5) * .2)
    p.lift((p.cloud(1.5, 'grain', octaves=1) - .5) * .05)
    if foot: p.lay(GRIME, step(p.y + (p.cloud(7, 'foot', octaves=3) - .5) * 7, 24, 31) * .5, .8), p.lay(MOSS_, step(p.y + (p.cloud(5, 'algae', octaves=3) - .5) * 5, 27, 31) * .3, .4)
    return p.unless_said('frosted')


def _skylight(broken: bool, key: int = 0) -> Front:
    s = Front(f'sawtooth_skylight_{"broken" if broken else "whole"}' + (f'_{key}' if key else ''), along='x')
    m = 'zinc'
    # Continuous horizontal ribbon frame along X (rails + sloped front drip sill)
    bare = lambda much: lambda p: (p.lay(ZINC, 1, .5 + (p.cloud(20, 'zinc', octaves=2) - .5) * .25), p.lay(RUST, step(np.abs(p.x - 21), 4, .5) * step(p.cloud(3, 'one', octaves=2), .3, .6) * much, .45))
    for n, on in enumerate((None, bare(0), bare(.55))):                  # the rust of its rails is not the same in every block
        with s.only(every=('x', 3, n)):
            s.box((0, 14.8, 6.2), (16, 16, 9.8), m, skip=('west', 'east'), keep=True, on=on)
            s.box((0, 0, 6.2), (16, 1.4, 9.8), m, skip=('west', 'east'), keep=True, on=on)
    s.box((0, 0, 5.2), (16, 0.9, 6.2), 'coat:#4c5551', skip=('south', 'west', 'east'), keep=True)
    for side, x0, x1 in (('west', 0.0, 1.0), ('east', 15.0, 16.0)):
        with s.only(**{side: False}):
            s.box((x0, 1.4, 6.2), (x1, 14.8, 9.8), m, skip=('up', 'down'), keep=True)
            s.box((x0, 14.8, 6.2), (x1, 16.0, 9.8), m, only=(side,), keep=True)
            s.box((x0, 0.0, 6.2), (x1, 1.4, 9.8), m, only=(side,), keep=True)
            s.box((x0, 0.0, 5.2), (x1, 0.9, 6.2), 'coat:#4c5551', only=(side,), keep=True)
    # A glazing bar where it goes on into the next, half of it in each
    for side, x0, x1 in (('west', 0.0, .45), ('east', 15.55, 16.0)):
        with s.only(**{side: True}): s.box((x0, 1.4, 7.1), (x1, 14.8, 8.9), 'coat:#4c5551', skip=('up', 'down', side), keep=True)
    # Center vertical mullion and recessed horizontal muntin
    s.box((7.55, 1.4, 7.1), (8.45, 14.8, 8.9), 'coat:#4c5551', skip=('up', 'down'), keep=True)
    s.box((0.0, 7.6, 7.25), (16.0, 8.4, 8.75), 'coat:#4c5551', skip=('west', 'east'), keep=True)
    # Translucent dusty industrial wired glass panes (whole or jagged broken shards)
    # The glass runs in under every bar, out to the block's border: nothing to see the day through but where it is broken
    def pane(right: bool, sheet: Paint, how=None): _pane(s, 8.3 if right else 0.0, 16.0 if right else 7.7, 8.0, sheet, how, y0=1.4, y1=14.8, joined=False, inset=(.45, .45))
    sheets = (_sheet('frost', 2 + 4 * key), _dull(2 + 10 * key, foot=True), _dull(3 + 10 * key)), (_dull(1 + 10 * key), _sheet('frost', 3 + 4 * key), _dull(4 + 10 * key, foot=True))
    if not broken:
        for right, axis in ((False, 'x'), (True, 'y')):                 # one of the two goes by how far along it is, the other by how high: nine pairs
            for n in range(3):
                with s.only(every=(axis, 3, n)): pane(right, sheets[right][n])
    else:
        ways = (('low', 31), ('side', 12), ('corner', 64), ('bare', 73), ('corner', 5), ('low', 58)), (('corner', 47), ('low', 83), ('bare', 29))
        turn_ = lambda w, by: tuple((w[(n + by) % len(w)][0], w[n][1] + 101 * by) for n in range(len(w)))
        ways = turn_(ways[0], key), turn_(ways[1], key)
        for n in range(3):
            for k, over in enumerate((False, True)):
                with s.only(every=('x', 3, n), up=over): pane(False, sheets[0][n], ways[0][n + 3 * k])
            with s.only(every=('y', 3, n)): pane(True, sheets[1][n], ways[1][n])
    return s


@makes('sawtooth_skylight')
def sawtooth_skylight(k):
    """Of each condition there are several, and the game picks by the place: a roof full of them has no two alike side by side."""
    looks = {f'condition={c}': [(f'sawtooth_skylight_{c}' + (f'_{n}' if n else ''), _skylight(c == 'broken', n)) for n in range(many)] for c, many in (('whole', 2), ('broken', 3))}
    for some in looks.values():
        for name, s in some: k.solid(name, s)
    k.state('sawtooth_skylight', {key: [name for name, _ in some] for key, some in looks.items()})
    k.shape('sawtooth_skylight', [[0, 0, 6, 16, 16, 10]])
    name, s = looks['condition=whole'][0]
    k.item('sawtooth_skylight', s, name)
    for key in looks: k.show(f'sawtooth_skylight[{key}]', *[(f'sawtooth_skylight[facing=north,{key}]', x, y, 0) for x in range(4) for y in range(2)])


# --- 8. Factory Safety Sign (1x1x1 wall-mounted, detail=2, 6 graphic symbols) ---------------------------------------


def _triangle(p: Paint, cx: float, cy: float, r: float, fill: str, border: str = '#232726') -> None:
    pts = [(cx, cy - r * 0.92), (cx + r, cy + r * 0.78), (cx - r, cy + r * 0.78)]
    outer = p.draw(lambda d, at: d.polygon([at(*q) for q in pts], fill=255))
    inner_pts = [(cx, cy - r * 0.64), (cx + r * 0.73, cy + r * 0.6), (cx - r * 0.73, cy + r * 0.6)]
    inner = p.draw(lambda d, at: d.polygon([at(*q) for q in inner_pts], fill=255))
    p.lay(border, outer)
    p.lay(fill, inner)


def _draw_symbol(p: Paint, sym: str) -> None:
    cx, cy = p.w * 0.5, p.h * 0.52
    ink = '#202423'
    p.fill('#a7a697', 0.5)
    # Dark outer placard rim & 4 corner mounting rivets with light rust drips
    edge = np.maximum(np.maximum(p.box(0, 0, p.w, 2.0), p.box(0, p.h - 2.0, p.w, p.h)),
                      np.maximum(p.box(0, 0, 2.0, p.h), p.box(p.w - 2.0, 0, p.w, p.h)))
    p.lay('#343937', edge)
    bolts(p, 3.6, r=0.9, colour='#2a2e30')

    if sym == 'hard_hat':
        # Mandatory blue-grey safety circle + crisp industrial hard-hat silhouette
        c_mask = p.disc(cx, cy, p.w * 0.35, 0.3)
        p.lay('#3b5360', c_mask)
        dome = p.draw(lambda d, at: d.pieslice([*at(cx - 10.5, cy - 8.5), *at(cx + 10.5, cy + 11.0)], 180, 360, fill=255))
        band = p.box(cx - 10.8, cy + 0.6, cx + 10.8, cy + 2.1, 0.2)
        brim = p.box(cx - 12.6, cy + 2.6, cx + 14.0, cy + 4.4, 0.2)
        crest = p.box(cx - 2.0, cy - 10.4, cx + 2.0, cy + 0.6, 0.2)
        p.lay('#d9d7c9', np.maximum(np.maximum(dome, brim), crest))
        p.lay('#3b5360', band * 0.9)
    else:
        _triangle(p, cx, cy, p.w * 0.36, '#baa054', ink)
        if sym == 'toxic_gas':
            # Gas-mask silhouette + drifting vapour puffs
            p.lay(ink, p.disc(cx, cy + 1.5, 5.8, 0.25))
            p.lay('#baa054', p.disc(cx - 2.3, cy + 0.6, 1.5, 0.2))
            p.lay('#baa054', p.disc(cx + 2.3, cy + 0.6, 1.5, 0.2))
            p.lay(ink, p.disc(cx, cy + 5.8, 2.8, 0.25))
            p.lay(ink, p.draw(lambda d, at: [
                d.line([at(cx - 5.5, cy - 5.2), at(cx - 4.0, cy - 8.2)], fill=255, width=2 * SS),
                d.line([at(cx + 0.0, cy - 6.0), at(cx + 0.0, cy - 9.8)], fill=255, width=2 * SS),
                d.line([at(cx + 5.5, cy - 5.2), at(cx + 4.0, cy - 8.2)], fill=255, width=2 * SS),
            ]))
        elif sym == 'high_voltage':
            bolt_pts = [(cx + 1.6, cy - 8.5), (cx - 4.2, cy + 1.0), (cx + 0.2, cy + 1.0), (cx - 2.0, cy + 9.2), (cx + 4.6, cy - 1.4), (cx + 0.1, cy - 1.4)]
            p.lay(ink, p.draw(lambda d, at: d.polygon([at(*q) for q in bolt_pts], fill=255)))
        elif sym == 'overhead_crane':
            p.lay(ink, p.box(cx - 1.0, cy - 9.5, cx + 1.0, cy - 1.0, 0.15))
            p.lay(ink, p.draw(lambda d, at: d.arc([*at(cx - 3.0, cy - 2.5), *at(cx + 3.0, cy + 3.5)], 330, 210, fill=255, width=3 * SS)))
            p.lay(ink, p.box(cx - 5.6, cy + 4.2, cx + 5.6, cy + 9.2, 0.2))
        elif sym == 'flammable':
            flame = [(cx, cy - 9.0), (cx + 4.5, cy - 1.5), (cx + 6.0, cy + 4.0), (cx + 2.5, cy + 8.8), (cx - 2.5, cy + 8.8), (cx - 6.0, cy + 4.0), (cx - 4.0, cy - 1.0)]
            p.lay(ink, p.draw(lambda d, at: d.polygon([at(*q) for q in flame], fill=255)))
            inner = [(cx, cy + 1.2), (cx + 2.4, cy + 5.6), (cx, cy + 8.2), (cx - 2.4, cy + 5.6)]
            p.lay('#baa054', p.draw(lambda d, at: d.polygon([at(*q) for q in inner], fill=255)))
        elif sym == 'corrosive':
            # Tilted vial dripping onto bar
            p.lay(ink, p.draw(lambda d, at: d.line([at(cx - 6.8, cy - 6.0), at(cx + 1.0, cy - 1.0)], fill=255, width=5 * SS)))
            p.lay(ink, p.disc(cx + 2.2, cy + 1.4, 1.3, 0.2))
            p.lay(ink, p.disc(cx + 2.2, cy + 4.8, 1.1, 0.2))
            p.lay(ink, p.box(cx - 6.5, cy + 6.6, cx + 6.5, cy + 9.2, 0.2))

    # Subtle overcast weathering: dust & tiny rust streaks from upper rivets
    weep(p, (3.6, p.w - 3.6), 3.6, (5, 11), strength=0.35)
    p.lay(GRIME, p.patches(0.18, 9, 'grime', edge=0.5) * 0.18, 0.65)
    p.lay(DUST, p.patches(0.22, 11, 'dust', edge=0.5) * 0.14, 0.6)


def _safety_sign(sym: str) -> Solid:
    s = Solid(f'factory_safety_sign_{sym}', ground=False, keep_colours=True)
    s.box(
        (2.0, 1.5, 15.1), (14.0, 14.5, 16.0), 'coat:#a7a697',
        on={'north': lambda p, sym=sym: _draw_symbol(p, sym)},
        detail=2,
    )
    return s


@makes('factory_safety_sign')
def factory_safety_sign(k):
    syms = ('toxic_gas', 'high_voltage', 'overhead_crane', 'hard_hat', 'flammable', 'corrosive')
    k.states(
        'factory_safety_sign',
        {f'symbol={sym}': _safety_sign(sym) for sym in syms},
        shape=[[2, 1.5, 15, 14, 14.5, 16]],
    )
