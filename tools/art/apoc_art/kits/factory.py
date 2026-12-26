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

from ..marks import bolt, bolts, panel, seam, stripes
from ..materials import DUST, GRIME, mat
from ..surface import SS, Paint, Tone, step
from . import makes
from .facade import Front, _pane, _sheet, _sills
from .power import all_colours, ring, wire
from .works import (
    BLUE,
    CREAM,
    ENGINE,
    GREY,
    HAND,
    MACHINE,
    OIL,
    PALE,
    RUST,
    STEEL,
    YELLOW,
    ZINC,
    Solid as _WorksSolid,
    dial,
    local,
    near,
    own,
    rusty,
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


# --- 1. Industrial Lathe (2x2x1) ------------------------------------------------------------------------------------


@makes('industrial_lathe')
def industrial_lathe(k):
    """Cast green-grey manual engine lathe (32x32x16): headstock, 3-jaw chuck, bed ways, carriage, tailstock, chip pan."""
    s = Solid('industrial_lathe')
    body = f'coat:{MACHINE}'
    dark = 'coat:#434b46'
    trim = 'coat:#59635c'

    def cabinet_front(p: Paint):
        panel(p, 1.5, 1.5, p.w - 1.5, p.h - 1.5, None, -0.05)
        seam(p, p.w / 2, 1.5, p.w / 2, p.h - 1.5, 0.7)
        bolts(p, 2.2, r=0.6)
        weep(p, (p.w * 0.25, p.w * 0.75), 2, (4, 10), strength=0.4)
        rusty(p, near(p, 4, 's'), 0.45, 7)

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
        dial(p, p.w * 0.3, p.h * 0.33, 2.9, -25, red=40, face=CREAM)
        panel(p, p.w * 0.56, p.h * 0.16, p.w - 3, p.h * 0.46, '#2c3230', up=-0.04)
        p.lay(PALE, p.box(p.w * 0.62, p.h * 0.22, p.w * 0.85, p.h * 0.26, 0.1) * 0.75)
        p.lay(PALE, p.box(p.w * 0.62, p.h * 0.34, p.w * 0.78, p.h * 0.38, 0.1) * 0.65)
        _hazard_band(p, p.h - 2.6, p.h - 0.8, pitch=6.0, worn=0.45)
        bolts(p, 1.8, r=0.55)
        weep(p, (2, p.w - 2), 2, (4, 11), strength=0.45)

    s.box((1.0, 11.2, 2.0), (11.0, 25.0, 14.0), body, on={'north': headstock_front, 'up': lambda p: (panel(p, 2, 2, p.w - 2, p.h - 2, None, 0.04), bolts(p, 2, r=0.55), p.lay(DUST, p.patches(0.3, 8, 'dust', edge=0.5) * 0.3))})
    s.box((1.6, 25.0, 3.0), (10.4, 26.2, 13.0), trim)
    # Belt cover on far left side
    s.box((0.2, 11.8, 3.4), (1.0, 23.6, 12.6), dark, skip=('east',), on={'west': lambda p: (bolts(p, 1.8, r=0.5), rusty(p, near(p, 4, 'nesw'), 0.35, 7))})
    # Speed selector levers & knobs
    for x, ang in ((4.0, -20), (6.8, 18)):
        with s.turned(('z', ang, (x, 18.8, 2.0))):
            s.cyl('z', (x, 18.8), 0.35, 0.5, 2.0, 'iron', sides=5)
            s.cyl('z', (x, 18.8), 0.65, 0.0, 0.6, f'coat:{HAND}', sides=6)

    # Spindle flange + 3-jaw chuck (right face of headstock)
    s.cyl('x', (18.4, 8.0), 3.3, 11.0, 12.4, 'iron', sides=10)
    s.cyl('x', (18.4, 8.0), 2.8, 12.4, 14.4, 'steel', sides=10, cap=lambda p: p.lay('#1b1f20', p.disc(p.w / 2, p.h / 2, p.w * 0.16, 0.3)))
    for a in (0, 120, 240):
        rad = math.radians(a)
        cy, cz = 18.4 + math.sin(rad) * 1.9, 8.0 + math.cos(rad) * 1.9
        s.box((14.3, cy - 0.55, cz - 0.55), (15.3, cy + 0.55, cz + 0.55), 'iron')
    # Steel workpiece bar clamped in chuck
    s.cyl('x', (18.4, 8.0), 0.72, 14.4, 21.6, 'stainless', sides=8)

    # Movable carriage apron, cross-slide & toolpost
    s.box((15.6, 10.6, 2.0), (22.6, 15.6, 4.2), body, on={'north': lambda p: (bolts(p, 1.4, r=0.45), weep(p, (p.w * 0.5,), 2, (3, 6), strength=0.4))})
    s.box((15.8, 15.2, 4.0), (22.4, 16.6, 12.0), trim)
    s.box((17.0, 16.6, 6.2), (21.2, 18.2, 9.8), 'steel')
    s.box((18.0, 18.2, 6.8), (20.4, 20.6, 9.2), 'iron')
    s.cyl('y', (19.2, 8.0), 0.45, 20.6, 21.8, f'coat:{HAND}', sides=6)
    # Apron handwheels
    for x, y, r in ((17.4, 12.8, 1.5), (20.9, 13.8, 1.1)):
        ring(s, 'z', (x, y, 1.1), r, 0.25, 'steel', 8, sides=4)
        s.cyl('z', (x, y), 0.35, 1.1, 2.0, 'iron', sides=5)

    # Tailstock on right end
    s.box((25.0, 15.2, 4.2), (30.8, 21.2, 11.8), body, on={'north': lambda p: (panel(p, 1.8, 1.8, p.w - 1.8, p.h - 1.8, None, 0.04), bolts(p, 1.6, r=0.45))})
    s.cyl('x', (18.4, 8.0), 1.35, 22.8, 25.0, 'steel', sides=8)
    s.cyl('x', (18.4, 8.0), 0.55, 21.5, 22.8, 'stainless', sides=6)
    ring(s, 'x', (31.5, 18.4, 8.0), 1.45, 0.24, 'steel', 8, sides=4)
    s.cyl('x', (18.4, 8.0), 0.35, 30.8, 31.6, 'iron', sides=5)

    k.big('industrial_lathe', (2, 2, 1), s, shape=[[0, 0, 1, 12, 26, 15], [12, 0, 2, 32, 16, 14], [24, 16, 3, 31, 22, 13]])


# --- 2. Heavy Stamping Press (2x3x2, state=off|on|broken) -----------------------------------------------------------


def _press(state: str) -> Solid:
    on, broken = state == 'on', state == 'broken'
    s = Solid(f'stamping_press_{state}', keep_colours=on)
    body = f'coat:{ENGINE}'
    dark_hex = '#3f4842'
    dark = f'coat:{dark_hex}'
    trim = 'coat:#59665c'

    def upright_face(p: Paint):
        panel(p, 2, 2, p.w - 2, p.h - 2, None, 0.04)
        bolts(p, 2.2, r=0.6)
        weep(p, (2.2, p.w - 2.2), 2.5, (6, 16), strength=0.45)
        rusty(p, near(p, 5, 's'), 0.45, 9)

    # Base bolster & work bed (y=0..15)
    s.box((1.5, 0, 2.0), (30.5, 15.0, 30.5), body, skip=('down',), on={
        'north': lambda p: (panel(p, 3, 3, p.w - 3, p.h - 4, dark_hex, up=-0.05), _hazard_band(p, 0.8, 2.8, pitch=8.0, worn=0.35), bolts(p, 2.2, r=0.6)),
        'south': upright_face,
        'west': upright_face,
        'east': upright_face,
    })
    # Thick steel bolster plate inside throat
    s.box((4.5, 15.0, 3.0), (27.5, 16.6, 26.0), 'steel', on={'up': lambda p: (p.lay(OIL, p.patches(0.35, 9, 'oil', edge=0.4) * 0.6), bolts(p, 2.2, r=0.6))})

    # Twin side columns & sealed back spine
    s.box((1.5, 15.0, 7.0), (7.0, 34.0, 29.5), body, on={'north': upright_face, 'west': upright_face})
    s.box((25.0, 15.0, 7.0), (30.5, 34.0, 29.5), body, on={'north': upright_face, 'east': upright_face})
    s.box((7.0, 15.0, 21.0), (25.0, 34.0, 30.5), dark, on={'south': upright_face})

    # Lower die shoe, guide pillars & heavy movable ram slide
    s.box((9.0, 16.6, 9.0), (23.0, 19.2, 20.0), 'iron')
    for x in (8.0, 24.0):
        s.cyl('y', (x, 12.0), 1.0, 16.6, 34.0, 'stainless', sides=8)
    ram_y = 21.5 if broken else (23.0 if on else 26.0)
    s.box((8.6, ram_y, 7.5), (23.4, ram_y + 7.2, 20.5), trim, on={
        'north': lambda p: (_hazard_band(p, p.h - 3.2, p.h - 0.6, pitch=6.5, worn=0.4), bolts(p, 1.8, r=0.55)),
    })
    s.box((10.0, ram_y - 2.0, 9.5), (22.0, ram_y, 18.5), 'iron')
    # Vertical steel hydraulic/screw press piston rod
    s.cyl('y', (16.0, 14.0), 2.3, ram_y + 7.2, 34.0, 'stainless', sides=10)

    # Upper crown housing (y=34..46.5)
    def crown_front(p: Paint):
        panel(p, 3, 2, p.w - 3, p.h - 3, None, 0.05)
        dial(p, p.w * 0.25, p.h * 0.5, 4.2, 20 if on else -55, red=45, face=CREAM)
        panel(p, p.w * 0.48, p.h * 0.25, p.w - 5, p.h * 0.72, '#303734', up=-0.05)
        for k in range(3):
            y = p.h * (0.34 + 0.14 * k)
            p.lift(-p.box(p.w * 0.52, y - 0.5, p.w - 7, y + 0.5, 0.1) * 0.2)
        _hazard_band(p, p.h - 3.0, p.h - 0.4, pitch=8.0, worn=0.4)
        bolts(p, 2.0, r=0.6)
        weep(p, (3, p.w - 3), 2, (5, 13), strength=0.4)

    s.box((1.0, 34.0, 6.2), (31.0, 46.2, 30.8), body, on={
        'north': crown_front,
        'south': upright_face,
        'west': upright_face,
        'east': upright_face,
        'up': lambda p: (panel(p, 2, 2, p.w - 2, p.h - 2, dark_hex, up=0.04), bolts(p, 2.5, r=0.65), p.lay(DUST, p.patches(0.35, 10, 'd', edge=0.5) * 0.35)),
    })
    # Shrouded flywheel on right crown flank & top drive motor
    s.cyl('x', (40.2, 18.5), 5.4, 30.8, 32.0, dark, sides=12, cap=lambda p: (bolts(p, 2.4, r=0.5), p.lift(-p.disc(p.w / 2, p.h / 2, p.w * 0.32, 0.2) * 0.12)))
    s.box((5.0, 46.2, 14.0), (16.0, 48.0, 26.0), 'iron')
    # Side operator control pendant (right front)
    s.box((25.5, 18.5, 3.0), (31.0, 28.5, 7.2), dark, on={
        'north': lambda p: (
            panel(p, 1.4, 1.6, p.w - 1.4, p.h * 0.48, '#1b2120', up=-0.05),
            p.lay('#89b29a' if on else '#2d3533', p.box(2.2, 2.6, p.w - 2.2, p.h * 0.42, 0.15) * (0.95 if on else 0.5)),
            p.lay('#6fa889' if on else '#3b4a42', p.disc(p.w * 0.3, p.h * 0.68, 1.15, 0.25)),
            p.lay('#b08d47' if on else '#5b4b31', p.disc(p.w * 0.7, p.h * 0.68, 1.15, 0.25)),
            bolts(p, 1.2, r=0.4),
        ),
    })
    if on:
        s.box((26.8, 25.0, 2.92), (28.0, 26.2, 3.02), 'glow:#9fd2b3', only=('north',), lit=12, shade=False)
        s.box((29.0, 25.0, 2.92), (30.2, 26.2, 3.02), 'glow:#d6b064', only=('north',), lit=12, shade=False)
    # Protective yellow-black bar guard across front throat
    if not broken:
        s.box((7.0, 20.0, 5.2), (25.0, 21.0, 6.0), f'coat:{YELLOW}', on={'north': lambda p: stripes(p, 0, 0, p.w, p.h, YELLOW, '#2b2e2c', pitch=5.0, worn=0.35)})
        for x in (8.5, 23.5):
            s.box((x - 0.35, 16.6, 5.2), (x + 0.35, 20.0, 5.8), 'zinc')
    else:
        # Tilted open lower inspection hatch + loose severed conduit + oil spill
        with s.turned(('y', -28, (3.0, 8.0, 2.0))):
            s.box((3.0, 3.0, 1.4), (16.0, 12.2, 2.1), trim, on={'north': lambda p: (panel(p, 1.5, 1.5, p.w - 1.5, p.h - 1.5, None, 0.04), weep(p, (3, p.w - 3), 2, (4, 8), strength=0.6))})
        wire(s, (26.5, 18.5, 4.0), (24.5, 14.5, 2.2), (22.0, 12.2, 1.4), r=0.28, mat='rubber')
        s.box((8.0, 0.05, 0.2), (24.0, 0.14, 2.0), 'oil', only=('up',))
    return s


@makes('stamping_press')
def stamping_press(k):
    k.big(
        'stamping_press',
        (2, 3, 2),
        None,
        states={f'state={st}': _press(st) for st in ('off', 'on', 'broken')},
        shape=[[1, 0, 1, 31, 16, 31], [1, 16, 6, 31, 47, 31]],
    )


# --- 3. High-Voltage Insulator Busbar Frame (1x1x1, along='x') ------------------------------------------------------


@makes('insulator_frame')
def insulator_frame(k):
    """Galvanized steel substation busbar cross-arm with 3 ribbed brown porcelain insulators & slack conductors."""
    s = Solid('insulator_frame', ground=False, along='x')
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
    s.tube([(3.0, 15.2, 8.0), (4.25, 14.37, 7.475), (5.5, 14.1, 7.3), (6.75, 14.37, 7.475), (8.0, 15.2, 8.0)], 0.16, 'rubber', sides=4, ends=True)
    s.tube([(8.0, 15.2, 8.0), (9.25, 14.52, 8.45), (10.5, 14.3, 8.6), (11.75, 14.52, 8.45), (13.0, 15.2, 8.0)], 0.16, 'rubber', sides=4, ends=True)

    k.prop('insulator_frame', s, shape=[(0, 6, 4, 16, 16, 12)])


# --- 4. Floor Cable Trench Grate (1x1x1, variant=0 closed | 1 pried open) --------------------------------------------


def _trench_grate(opened: bool) -> Solid:
    """Walkable recessed concrete cable trench with bundled conduits inside; closed or half-pried grating."""
    s = Solid(f'cable_trench_grate_{int(opened)}', ground=False, along='x')

    def curb_top(p: Paint):
        panel(p, 0, p.h - 0.9, p.w, p.h, '#4a4e4c', up=-0.04)
        rusty(p, near(p, 2.5, 'ns'), 0.4, 6)

    def grate_face(p: Paint):
        p.fill(ZINC, 0.46)
        bars = np.maximum(p.every(4.0, 1.15, 'x', 2.0), p.every(5.0, 1.0, 'y', 2.5))
        p.lay('#1b1f20', (1 - bars) * 0.95)
        p.lift(bars * 0.06)
        rusty(p, bars * near(p, 3, 'nesw'), 0.5, 7)

    # Full closed outer trench box base + concrete side curbs (sealed underside & ends -> 0 openings)
    s.box((0, 0, 0), (16, 3.0, 16), 'concrete', skip=('up',))
    s.box((0, 3.0, 0), (16, 16.0, 2.2), 'concrete', on={'up': curb_top})
    s.box((0, 3.0, 13.8), (16, 16.0, 16), 'concrete', on={'up': curb_top})
    # Dark pit floor inside trench
    s.box((0, 3.0, 2.2), (16, 3.1, 13.8), 'dark', only=('up',))
    # End concrete walls when trench terminates
    for side, x0, x1 in (('west', 0.0, 0.8), ('east', 15.2, 16.0)):
        with s.only(**{side: False}):
            s.box((x0, 3.0, 2.2), (x1, 14.8, 13.8), 'concrete', skip=('down',))
    # Three bundled power/control cables running along X inside pit
    for z, r, mat_ in ((4.8, 0.95, 'rubber'), (8.0, 1.25, 'copper'), (11.2, 0.85, 'coat:#49595e')):
        s.cyl('x', (4.6 + (r - 0.8), z), r, 0.0, 16.0, mat_, sides=6, caps=(False, False))

    if not opened:
        s.box((0.0, 14.8, 2.2), (16.0, 16.0, 13.8), {'up': 'zinc', 'down': 'dark', 'side': 'iron'}, on={'up': grate_face})
    else:
        # Left grate still seated flush; right half pried open & resting askew over the concrete curb
        s.box((0.0, 14.8, 2.2), (8.2, 16.0, 13.8), {'up': 'zinc', 'down': 'dark', 'side': 'iron'}, on={'up': grate_face})
        with s.turned(('y', 14, (10.5, 16.4, 8.0)), ('z', 8, (10.5, 16.4, 8.0)), move=(-1.2, 0.4, 0.8)):
            s.box((6.6, 15.8, 2.8), (14.4, 16.7, 13.2), {'up': 'zinc', 'down': 'iron', 'side': 'iron'}, on={'up': grate_face, 'down': grate_face})
    return s


@makes('cable_trench_grate')
def cable_trench_grate(k):
    k.states(
        'cable_trench_grate',
        {'variant=0': _trench_grate(False), 'variant=1': _trench_grate(True)},
        shape=[[0, 0, 0, 16, 16, 16]],
    )


# --- 5. Vertical Chemical Synthesis Reactor (2x3x2, variant=0 plain | 1 magitech catalyst line) ----------------------


def _reactor(magitech: bool) -> Solid:
    s = Solid(f'chemical_reactor_{int(magitech)}', keep_colours=magitech)
    shell = 'stainless' if not magitech else 'coat:#98a19c'
    band = f'coat:{GREY}'
    dark = 'coat:#434b48'

    def vessel_side(p: Paint):
        with local(p):
            for y in (p.h * 0.28, p.h * 0.66):
                seam(p, 0, y, p.w, y, 0.9, 0.14)
                p.lift(p.every(4.5, 0.9, 'x', 2.0) * 0.04)
            weep(p, (p.w * 0.25, p.w * 0.72), p.h * 0.28, (5, 14), strength=0.4)
            rusty(p, near(p, 4, 's'), 0.35, 9)

    # 4 concrete plinth pads + heavy steel H-legs seated solidly into vessel skirt
    for lx, lz in ((8.0, 8.0), (24.0, 8.0), (8.0, 24.0), (24.0, 24.0)):
        s.box((lx - 2.6, 0, lz - 2.6), (lx + 2.6, 2.2, lz + 2.6), 'concrete', skip=('down',), on={'up': _plinth_bolts})
        s.box((lx - 1.5, 2.2, lz - 1.5), (lx + 1.5, 13.5, lz + 1.5), 'iron', on={'north': lambda p: weep(p, (p.w * 0.5,), 2, (4, 10), strength=0.45)})

    # Dished bottom head & vertical main vessel cylinder
    s.cyl('y', (16.0, 16.0), 8.2, 7.6, 11.2, shell, sides=12, r2=11.6, caps=(True, False))
    s.cyl('y', (16.0, 16.0), 11.6, 11.2, 36.2, shell, sides=12, caps=(False, False), on=vessel_side)
    # Reinforcement girth rings
    for y in (12.0, 24.0, 35.4):
        s.cyl('y', (16.0, 16.0), 12.15, y, y + 1.15, band, sides=12, caps=(True, True))

    # Bolted circular inspection manway hatch on north front
    s.cyl('z', (16.0, 20.5), 3.6, 3.6, 5.8, 'iron', sides=10, caps=(True, True), cap=lambda p: (panel(p, 1.4, 1.4, p.w - 1.4, p.h - 1.4, None, 0.04), bolts(p, 2.0, r=0.5)))
    # Sight glass level column + pressure gauge mounted beside manway
    s.box((7.5, 16.0, 4.0), (10.5, 31.0, 6.8), dark, on={'north': lambda p: _sight_glass(p, 1.0, 1.8, p.w - 1.0, p.h - 1.8, 0.52, '#6c8d82' if magitech else '#737d6b')})
    s.cyl('z', (23.0, 29.0), 2.1, 4.6, 6.0, 'brass', sides=8, caps=(True, True), cap=lambda p: dial(p, p.w / 2, p.h / 2, 3.6, 12 if magitech else -38, red=42, face=CREAM))
    # Drain valve at bottom center
    s.cyl('y', (16.0, 16.0), 1.6, 3.5, 7.6, 'iron', sides=8)
    ring(s, 'z', (16.0, 4.8, 13.0), 1.35, 0.25, f'coat:{HAND}', 8, sides=4)

    # Top dished dome + agitator gearbox motor + side flanged feed nozzle
    s.cyl('y', (16.0, 16.0), 11.6, 36.2, 41.2, shell, sides=12, r2=7.2, caps=(False, True))
    s.cyl('y', (16.0, 16.0), 2.6, 41.2, 46.8, dark, sides=8, caps=(False, True))
    s.box((13.0, 44.2, 13.0), (19.0, 47.4, 19.0), 'coat:#59635d')
    # Side flanged pipe stub facing east
    s.cyl('x', (31.0, 16.0), 2.0, 26.8, 31.0, 'steel', sides=8)
    s.cyl('x', (31.0, 16.0), 2.8, 30.2, 31.4, 'iron', sides=8, cap=lambda p: p.lay('#121617', p.disc(p.w / 2, p.h / 2, p.w * 0.34, 0.3)))

    if magitech:
        # Ultra-restrained pale-cyan inlaid catalyst conduit (<=5% surface accent)
        s.box((22.6, 12.2, 3.55), (24.0, 35.8, 4.6), 'coat:#55615e')
        s.box((23.02, 12.8, 3.45), (23.58, 35.2, 3.58), 'glow:#78b8b0', only=('north',), lit=10, shade=False)
        for y in (16.0, 24.5, 32.5):
            s.box((22.3, y - 0.45, 3.35), (24.3, y + 0.45, 4.8), 'steel')
    return s


@makes('chemical_reactor')
def chemical_reactor(k):
    k.big(
        'chemical_reactor',
        (2, 3, 2),
        None,
        states={'variant=0': _reactor(False), 'variant=1': _reactor(True)},
        shape=[[2, 0, 2, 30, 47, 30]],
    )


# --- 6. Chemical Rail Tank Car (3x3x7, main=31) ---------------------------------------------------------------------


@makes('rail_tank_car')
def rail_tank_car(k):
    """Heavy industrial tank wagon aligned on rail_track gauge (x=15.6, 32.4), 48x48x112 px, res=24 for crisp fast bake."""
    s = Solid('rail_tank_car', res=24, even=True, keep_colours=True)
    tank = 'coat:#535e5a'
    band = 'coat:#96834e'
    frame = 'coat:#2d3030'

    def barrel_side(p: Paint):
        with local(p):
            for x in (p.w * 0.2, p.w * 0.5, p.w * 0.8):
                seam(p, x, 0, x, p.h, 1.0, 0.14)
            weep(p, (p.w * 0.15, p.w * 0.48, p.w * 0.82), 2, (8, 22), strength=0.55)
            rusty(p, near(p, 5, 's'), 0.45, 11)

    def end_cap(p: Paint):
        p.lift(-p.disc(p.w / 2, p.h / 2, p.w * 0.25, 0.3) * 0.08)
        rusty(p, near(p, 6, 'nesw'), 0.4, 9)

    # Twin 4-wheel bogies aligned to rail_track gauge (15.6, 32.4)
    for bz in (22.0, 90.0):
        # Side frames & coil spring bolster
        for fx in (12.0, 36.0):
            s.box((fx - 1.2, 3.2, bz - 10.0), (fx + 1.2, 8.2, bz + 10.0), 'iron')
        s.box((13.2, 5.2, bz - 3.6), (34.8, 10.2, bz + 3.6), frame)
        for wz in (bz - 6.6, bz + 6.6):
            s.cyl('x', (4.6, wz), 1.0, 14.0, 34.0, 'iron', sides=6)
            for wx in (15.6, 32.4):
                s.cyl('x', (4.6, wz), 4.6, wx - 1.15, wx + 1.15, 'old', sides=10)
                s.cyl('x', (4.6, wz), 5.1, wx - 0.35 if wx < 24 else wx + 0.0, wx + 0.0 if wx < 24 else wx + 0.35, 'steel', sides=10)

    # Heavy steel underframe deck, side sills, buffer beams & couplers
    s.box((6.2, 10.0, 3.0), (41.8, 13.8, 109.0), frame, on={'north': _plinth_bolts, 'south': _plinth_bolts})
    for ez in (1.0, 109.0):
        s.box((19.5, 8.6, ez), (28.5, 13.2, ez + 2.0), 'iron')
        # Twin round buffers
        for bx in (11.5, 36.5):
            s.cyl('z', (bx, 11.4), 1.5, ez - 0.8 if ez < 10 else ez + 2.0, ez + 0.4 if ez < 10 else ez + 3.2, 'old', sides=8)
    # Under-frame air brake cylinder
    s.cyl('z', (11.8, 8.2), 2.1, 46.0, 62.0, 'old', sides=8)

    # Saddle cradles clamping tank barrel to underframe
    for cz in (22.0, 56.0, 90.0):
        s.box((8.5, 13.8, cz - 2.6), (39.5, 22.0, cz + 2.6), frame)
        s.cyl('z', (24.0, 28.2), 16.5, cz - 1.2, cz + 1.2, 'iron', sides=12)

    # Main horizontal cylindrical tank barrel (r=16.0 centered at x=24, y=28.2)
    s.cyl('z', (24.0, 28.2), 16.0, 8.0, 104.0, tank, sides=12, on=barrel_side, caps=(False, False))
    # Dished tank end domes
    s.cyl('z', (24.0, 28.2), 12.2, 5.2, 8.0, tank, sides=12, r2=16.0, caps=(True, False), cap=end_cap)
    s.cyl('z', (24.0, 28.2), 16.0, 104.0, 106.8, tank, sides=12, r2=12.2, caps=(False, True), cap=end_cap)
    # Painted faded ochre stripe band around midsection
    s.cyl('z', (24.0, 28.2), 16.18, 49.0, 63.0, band, sides=12, caps=(False, False), on=lambda p: rusty(p, near(p, 2.5, 'ns'), 0.35, 8))

    # Graphic hazard diamond placards on both flanks (no readable text)
    def placard(p: Paint):
        p.fill('#c7c4b3', 0.5)
        p.draw(lambda d, at: d.polygon([at(p.w / 2, 1), at(p.w - 1, p.h / 2), at(p.w / 2, p.h - 1), at(1, p.h / 2)], fill=255))
        d_mask = p.draw(lambda d, at: d.polygon([at(p.w / 2, 1.5), at(p.w - 1.5, p.h / 2), at(p.w / 2, p.h - 1.5), at(1.5, p.h / 2)], fill=255))
        p.lay(YELLOW, d_mask, 0.55)
        p.lay('#232726', d_mask - p.draw(lambda d, at: d.polygon([at(p.w / 2, 3.0), at(p.w - 3.0, p.h / 2), at(p.w / 2, p.h - 3.0), at(3.0, p.h / 2)], fill=255)))
        # Simple trefoil / gas-puff glyph inside diamond
        p.lay('#232726', p.disc(p.w / 2, p.h * 0.56, 2.0, 0.25))
        p.lay('#232726', p.box(p.w / 2 - 0.6, p.h * 0.28, p.w / 2 + 0.6, p.h * 0.48, 0.15))

    s.box((7.25, 24.5, 52.5), (7.85, 31.5, 59.5), 'coat:#b7b4a2', skip=('east',), on={'west': placard})
    s.box((40.15, 24.5, 52.5), (40.75, 31.5, 59.5), 'coat:#b7b4a2', skip=('west',), on={'east': placard})

    # Side access ladder (west side)
    for lz in (52.0, 59.0):
        s.box((5.8, 13.8, lz - 0.35), (6.5, 44.5, lz + 0.35), 'zinc')
    for ly in range(16, 44, 4):
        s.box((5.92, ly, 52.35), (6.42, ly + 0.5, 58.65), 'zinc')

    # Top non-slip catwalk grating + central manway dome & safety valve stack
    s.box((17.0, 44.0, 32.0), (31.0, 44.9, 80.0), 'zinc')
    s.cyl('y', (24.0, 56.0), 4.6, 44.0, 47.2, 'iron', sides=10, caps=(False, True), cap=_plinth_bolts)
    s.cyl('y', (24.0, 56.0), 1.4, 47.2, 48.0, 'brass', sides=6)

    k.big('rail_tank_car', (3, 3, 7), s, shape=[[4, 0, 2, 44, 14, 110], [6, 14, 6, 42, 46, 106]])


# --- 7. Sawtooth Factory Skylight (1x1x1, along='x', condition=whole|broken) ----------------------------------------


def _skylight(broken: bool) -> Front:
    s = Front(f'sawtooth_skylight_{"broken" if broken else "whole"}', along='x')
    m = 'zinc'
    # Continuous horizontal ribbon frame along X (rails + sloped front drip sill)
    s.box((0, 14.8, 6.2), (16, 16, 9.8), m, skip=('west', 'east'), keep=True)
    s.box((0, 0, 6.2), (16, 1.4, 9.8), m, skip=('west', 'east'), keep=True)
    s.box((0, 0, 5.2), (16, 0.9, 6.2), 'coat:#4c5551', skip=('south', 'west', 'east'), keep=True)
    for side, x0, x1 in (('west', 0.0, 1.0), ('east', 15.0, 16.0)):
        with s.only(**{side: False}):
            s.box((x0, 1.4, 6.2), (x1, 14.8, 9.8), m, skip=('up', 'down'), keep=True)
            s.box((x0, 14.8, 6.2), (x1, 16.0, 9.8), m, only=(side,), keep=True)
            s.box((x0, 0.0, 6.2), (x1, 1.4, 9.8), m, only=(side,), keep=True)
            s.box((x0, 0.0, 5.2), (x1, 0.9, 6.2), 'coat:#4c5551', only=(side,), keep=True)
    # Center vertical mullion and recessed horizontal muntin
    s.box((7.55, 1.4, 7.1), (8.45, 14.8, 8.9), 'coat:#4c5551', skip=('up', 'down'), keep=True)
    s.box((0.0, 7.6, 7.25), (16.0, 8.4, 8.75), 'coat:#4c5551', skip=('west', 'east'), keep=True)
    # Translucent dusty industrial wired glass panes (whole or jagged broken shards)
    _pane(s, 0.2, 7.55, 8.0, _sheet('frost', 2), ('low', 31) if broken else None, y0=1.4, y1=14.8, joined=False, inset=(0.6, 0.6))
    _pane(s, 8.45, 15.8, 8.0, _sheet('frost', 3), ('corner', 47) if broken else None, y0=1.4, y1=14.8, joined=False, inset=(0.6, 0.6))
    return s


@makes('sawtooth_skylight')
def sawtooth_skylight(k):
    k.states(
        'sawtooth_skylight',
        {'condition=whole': _skylight(False), 'condition=broken': _skylight(True)},
        shape=[[0, 0, 6, 16, 16, 10]],
    )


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
