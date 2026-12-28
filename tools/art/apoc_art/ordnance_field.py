"""Field equipment in tactical batch three. Mountable pieces are drawn in the block's local pose."""
from __future__ import annotations

import math

import numpy as np

from . import marks
from .ordnance_models import (BLACK, DARK, GOLD, INK, IVORY, OLIVE, RED, SLATE, _band, _batch_lines,
                              _can, _crimp, _glass, _knurl, _lamp, _lathe, _lens, _stamp)
from .surface import Tone

TAN = 'plastic:#ac8754'
BAND = 'cloth:#373e2e'


def _plate(p):
    marks.frame(p, 1, 1, p.w - 1, p.h - 1)
    marks.bolts(p, 2.2, r=.81)


def _serial(p):
    marks.label(p, 2, 2, p.w - 2, p.h - 2, lines=3, head='yellow')


def _grille(p):
    marks.vent(p, 1.5, 1.5, p.w - 1.5, p.h - 1.5, 2.6)


def m15(s):
    def wrapper(p):
        _band(p, .1, .22, '#ebbe44')
        _band(p, .81, .9, '#b84534')
        _stamp(p, 'M15', INK, y=.4, size=1.5)
        _stamp(p, 'WP', INK, y=.6)
        _batch_lines(p, .72, INK)
    _can(s, 'enamel:#c4c3b4', 'enamel:#878d8a', wrapper, SLATE)


def pressure(s):
    def tread(p):
        r = np.hypot(p.x - p.w / 2, p.y - p.h / 2) / p.w
        p.lift(.1 * ((r > .31) & (r < .34)) - .1 * ((r > .37) & (r < .4)))
        _stamp(p, 'PMN', '#92927d')

    _lathe(s, OLIVE, [(0, 3.36), (.26, 3.86), (1.16, 3.86), (1.49, 3.31)])
    s.cyl('y', (8, 8), 3.03, 1.39, 1.82, 'iron', 12, on=_knurl)
    s.cyl('y', (8, 8), 2.82, 1.77, 2.06, 'rubber', 12, r2=2.65, cap=tread, detail=1.5)
    s.cyl('x', (1, 8), .61, 3.73, 4.56, 'steel', on=_knurl)
    s.cyl('x', (1, 8), .41, 3.56, 3.79, RED)


def betty(s):
    def sleeve(p):
        _stamp(p, '72', '#e0d397')
        _band(p, .14, .21, '#494f39')

    s.cyl('y', (8, 8), 2.73, .19, 4.36, OLIVE, 12, on=sleeve, caps=(False, False))
    for y in (0, 4.15):
        s.cyl('y', (8, 8), 2.85, y, y + .4, DARK, 12)
    s.cyl('y', (8, 8), 1.07, 4.49, 4.97, 'steel', on=_knurl)
    s.cyl('y', (8, 8), .66, 4.94, 5.54, 'zinc')
    for x, z in ((7.29, 7.29), (8.71, 7.29), (7.29, 8.71), (8.71, 8.71)):
        s.tube([(8, 5.29, 8), (x, 5.71, z), (x, 6.53, z)], .14, 'enamel:#b58248')
    for x in (6.15, 9.85):
        s.cyl('y', (x, 8), .39, 4.47, 4.79, 'iron', 6)


def bracket(s):
    """Keep the centre clear for the actual payload, drawn separately by DoorBoobyTrapRenderer."""
    s.box((4.68, 2.3, 15.33), (11.32, 9.7, 16), SLATE, on={'north': _plate, 'south': _plate})
    for x in (4.48, 10.59):
        s.box((x, 2.14, 13.94), (x + .93, 9.84, 15.54), 'steel', on={'north': _crimp})
        for y in (3.15, 8.83):
            s.cyl('z', (x + .46, y), .36, 13.75, 14.08, 'chrome', 6)
    for y in (2.04, 8.94):
        s.box((4.92, y, 12.38), (11.08, y + .85, 15.42), 'iron', on={'up': _knurl})
    s.box((5.29, 2.76, 11.6), (10.71, 3.58, 12.91), SLATE, on={'north': _knurl})
    s.cyl('x', (8.8, 12.88), .45, 5.23, 10.77, 'zinc', on=_crimp)
    s.tube([(10.66, 8.8, 12.87), (11.62, 8.8, 12.84), (12.27, 8.03, 12.85),
            (12.27, 6.13, 12.85), (11.24, 5.49, 13.97)], .17, GOLD)
    s.box((11.78, 6.1, 12.61), (12.74, 7.14, 13.31), RED)


def _base(s, radius, y, mat):
    """Mount and gasket shared by the two six-way sensor housings."""
    for extent, bottom, top, material in ((radius - .18, 0, .58, 'rubber'), (radius, .52, y, mat)):
        r = extent
        s.box((8 - r, bottom, 8 - r), (8 + r, top, 8 + r), material,
              on={'north': _grille, 'south': _grille, 'up': _plate, 'down': _plate})


def slam(s):
    _base(s, 3.9, 2.78, OLIVE)
    s.box((4.48, 2.69, 4.53), (11.52, 3.24, 11.47), DARK, on={'up': _plate})
    s.cyl('y', (8, 8), 2.04, 3.18, 3.74, 'iron', 12, on=_knurl)
    s.cyl('y', (8, 8), 1.76, 3.72, 3.88, 'rubber', 12)
    s.cyl('y', (8, 8), 1.52, 3.84, 3.93, 'glass', 12, cap=_glass, detail=1.5)
    s.box((5.02, 3.16, 9.99), (7.77, 3.33, 11.16), GOLD, on={'up': _knurl})
    s.cyl('y', (10.32, 5.73), .58, 3.15, 3.53, 'steel')
    s.cyl('y', (10.32, 5.73), .39, 3.47, 3.69, RED)
    for x in (4.01, 11.36):
        s.box((x, .82, 5.12), (x + .63, 2.69, 10.88), BLACK, on={'east': _crimp, 'west': _crimp})


def alarm(s, triggered=False):
    _base(s, 2.71, 1.85, 'iron')
    s.box((5.58, 1.72, 5.52), (10.42, 2.53, 10.48), SLATE, on={'up': _plate})
    s.cyl('y', (8, 8), 1.84, 2.48, 3.02, BLACK, 12, on=_knurl)
    s.cyl('y', (8, 8), 1.48, 2.98, 3.42, 'zinc', 12, r2=1.35)
    s.cyl('y', (8, 8), 1.14, 3.35, 3.56, 'glass', 12, cap=lambda p: _glass(p, True),
          detail=2, lit=15 if triggered else 0)
    s.cyl('y', (8, 8), .44, 3.53, 3.71, _lamp(triggered), lit=15 if triggered else 0)
    for z in (5.16, 10.54):
        s.box((6.41, .82, z), (9.59, 1.44, z + .3), _lamp(triggered), lit=15 if triggered else 0)


def ied(s):
    """A weathered tapered shell resting in a low transport cradle."""
    for z in (5.82, 11.52):
        s.box((4.69, 0, z - .78), (11.31, 1.47, z + .78), 'wood', on={'north': _plate})
        s.cyl('z', (8, 3.46), 2.93, z - .63, z + .63, BAND, 12, on=_crimp, caps=(True, True))
        s.box((7.02, 6.19, z - .74), (8.98, 6.51, z + .74), 'steel', on={'up': _knurl})
    profile = [(1.02, .62, 'steel'), (1.87, .93, 'zinc'), (2.57, 1.24, OLIVE),
               (4.42, 2.35, OLIVE), (5.79, 2.69, OLIVE), (12.76, 2.69, DARK),
               (13.35, 2.61, 'iron'), (14.82, 2.49, DARK)]
    for i, ((a, r, mat), (b, end, _)) in enumerate(zip(profile, profile[1:])):
        s.cyl('z', (8, 3.46), r, a, b, mat, 12, r2=end, caps=(i == 0, i == len(profile) - 2))
    s.cyl('z', (8, 3.46), 2.78, 12.43, 13.22, GOLD, 12, on=_knurl)
    # A tiny phone, readable by the green LCD and rows of worn keys.
    s.box((5.64, 5.61, 6.47), (9.21, 6.82, 10.89), BLACK, on={'up': _plate}, detail=1.5)
    s.box((6.03, 6.78, 6.86), (8.82, 6.93, 8.41), 'glass', on={'up': _screen}, detail=2.5)
    for x in (6.21, 7.13, 8.05):
        for z in (8.76, 9.38, 10):
            s.box((x, 6.79, z), (x + .64, 6.95, z + .39), 'plastic:#989890')
    s.tube([(8.94, 6.46, 8.79), (10.11, 6.49, 8.95), (10.84, 5.5, 9.77),
            (10.94, 4.4, 10.9), (10.42, 4.24, 11.53)], .17, RED)
    s.tube([(6.16, 6.4, 7.63), (5.17, 5.81, 7.62), (4.94, 4.02, 6.71), (5.55, 3.72, 5.91)], .16, 'rubber')


def wire(s):
    """Interleaved galvanized hoops. Tilt alternate bands so each facet stays planar."""
    for ring in range(5):
        def joint(i, r, dx=0):
            a = math.tau * i / 12
            y, z = 6.44 - r * math.cos(a), 8 + r * math.sin(a)
            x = 1.93 + 3.035 * ring + (-1) ** ring * (z - 8) * .17 + dx
            return x, y, z

        for i in range(12):
            s.quad([joint(i, 5.9), joint(i, 6.36), joint(i + 1, 6.36), joint(i + 1, 5.9)], 'zinc', both=True)
            s.quad([joint(i, 6.13, -.23), joint(i, 6.13, .23),
                    joint(i + 1, 6.13, .23), joint(i + 1, 6.13, -.23)], 'steel', both=True)
            if i % 3 == 1 + ring % 2:
                s.quad([joint(i, 6.24, -.79), joint(i, 6.84, -.88),
                        joint(i, 6.25, .72), joint(i, 5.58, .91)], 'chrome', both=True)
    for z in (1.95, 14.05):
        s.tube([(.26, 6.44, z), (15.74, 6.44, z)], .16, 'iron')


def bear(s, sprung=False):
    """Build both jaws from the same toothed semicircle, pivoted around the hinge pins."""
    s.box((2.15, 0, 7.46), (13.85, .51, 8.54), 'iron', on={'up': _knurl})
    for x in (2.6, 13.4):
        s.cyl('x', (.78, 8), .74, x - .61, x + .61, 'steel', on=_crimp)
    s.cyl('y', (8, 8), 2.07, .26, 1.08, 'enamel:#82563b', 12, cap=lambda p: _stamp(p, 'S', IVORY))
    for side in (-1, 1):
        with s.turned(('x', -side * 78 if sprung else 0, (8, .78, 8))):
            arc = []
            for i in range(13):
                a = math.pi * i / 12
                x, z = 8 - 5.29 * math.cos(a), 8 + side * 5.29 * math.sin(a)
                arc.append((x, .78, z + side * .19))
                if i % 2 == (0 if side == 1 else 1) and i not in (0, 12):
                    s.cyl('y', (x, z), .51, .98, 2.52, 'zinc', 4, r2=.09, caps=(False, True))
            s.tube(arc, .65, 'steel', ends=False)
    for z in (5.07, 10.93):
        s.cyl('x', (.53, z), .51, 6.03, 9.97, 'iron', on=_crimp)
        s.tube([(7.01, .52, z), (6.11, .56, 8)], .24, 'steel')


def _screen(p, radar=False):
    p.fill(Tone('#0a231e', '#49bb76'), .64 - .4 * p.y / p.h, of='glass')
    p.lift(-.055 * p.every(2, 1, 'y'))
    u, v = (p.x - p.w / 2) / p.h, p.y / p.h - .5
    if radar:
        r = np.hypot(u, v)
        p.lay('#8de4a0', ((abs(r - .19) < .018) | (abs(r - .37) < .018) |
                          (abs(u) < .014) | (abs(v) < .014)) * .8, of='glass')
        p.lay('#ddffc4', ((abs(u + .54 * v) < .033) & (v < 0) & (r < .44)) | (np.hypot(u + .22, v - .16) < .07),
              of='glass')
    else:
        _stamp(p, '122', '#182b19', y=.6, size=1.6)
        p.lay('#182b19', (v < -.25) & (v > -.37) & (u > -.52) & (u < -.2) & (p.x % 2 < 1.2), of='glass')
    marks.frame(p, 1, 1, p.w - 1, p.h - 1)


def phone(s):
    def battery(p):
        _plate(p)
        marks.frame(p, 2, 10, p.w - 2, p.h - 3, 1)
        marks.vent(p, 6, 4, p.w - 6, 8, 2)

    s.box((5.15, 1.83, 6.66), (10.85, 13.01, 9.03), 'plastic:#34384a', on={'north': battery})
    s.box((5.41, 1.55, 6.85), (10.59, 13.24, 8.86), BLACK)
    s.box((5.22, 2.05, 8.94), (10.78, 12.81, 9.52), 'plastic:#555c6c', on={'south': _plate})
    s.box((5.66, 7.54, 9.46), (10.34, 11.36, 9.72), BLACK)
    s.box((5.97, 7.82, 9.69), (10.03, 11.09, 9.78), 'glass', on={'south': _screen}, detail=1.5, lit=10)
    s.box((6.92, 11.71, 9.49), (9.08, 12.29, 9.59), 'rubber', on={'south': _knurl})
    s.cyl('y', (9.72, 7.87), .54, 12.98, 13.61, 'iron', on=_knurl)
    s.cyl('y', (9.72, 7.87), .38, 13.52, 15.18, 'rubber', r2=.32)
    for i, mat in enumerate(('plastic:#509868', 'zinc', RED)):
        x = 6.47 + i * 1.53
        s.box((x - .6, 6.29, 9.44), (x + .6, 7.19, 9.77), mat)
        for row in range(4):
            y = 5.27 - row * .88
            s.box((x - .54, y, 9.49), (x + .54, y + .63, 9.74), 'plastic:#b6bbc2', on={'south': _crimp})


def detector(s):
    def ribs(p):
        marks.ribs(p, 3.7, 1.9, 'y')
        marks.bolts(p, 2)

    s.box((3.78, 2.57, 5.48), (12.22, 10.74, 10.52), TAN,
          on={'east': ribs, 'west': ribs, 'south': _plate, 'north': _plate})
    for y in (2.28, 10.37):
        s.box((3.69, y, 5.36), (12.31, y + .74, 10.64), BLACK, on={'south': _knurl})
    s.box((4.93, 4.88, 10.44), (11.07, 10.01, 10.89), 'iron', on={'south': _plate})
    s.box((5.34, 5.27, 10.86), (10.66, 9.62, 10.98), 'glass', detail=2, lit=12,
          on={'south': lambda p: _screen(p, radar=True)})
    s.box((4.71, 4.35, 5.14), (11.29, 9.53, 5.54), 'plastic:#806441', on={'north': _serial})
    for x, angle in ((5.28, 23), (8, 0), (10.72, -23)):
        with s.turned(('z', angle, (x, 10.85, 8))):
            s.cyl('y', (x, 8), .83, 10.45, 11.88, 'steel', on=_knurl)
            s.cyl('y', (x, 8), .47, 11.79, 14.47, 'rubber', r2=.32)
            s.cyl('y', (x, 8), .71, 14.22, 15.19, BLACK, on=_crimp)
    s.cyl('z', (5.38, 3.94), .58, 10.43, 10.82, RED)
    s.box((7.41, 3.45, 10.41), (10.7, 4.38, 10.83), 'rubber', on={'south': _knurl})


def beacon(s):
    s.cyl('y', (8, 8), 1.53, 1.83, 3.37, 'iron', on=_knurl)
    s.cyl('y', (8, 8), 2.18, 3.1, 6.94, OLIVE, 8, on=_crimp)
    s.cyl('y', (8, 8), 2.32, 6.54, 7.1, GOLD)
    s.cyl('y', (8, 8), 2.11, 7.06, 7.68, DARK, r2=1.57)
    s.cyl('y', (8, 8), .66, 7.59, 8.27, 'steel', on=_knurl)
    s.cyl('y', (8, 8), .29, 8.19, 10.69, 'rubber')
    for angle in (0, 120, 240):
        with s.turned(('y', angle, (8, 0, 8))):
            s.box((7.17, 4.04, 5.81), (8.83, 5.95, 6.13), BLACK)
            s.box((7.56, 4.49, 5.72), (8.44, 5.5, 5.88), 'glow:#68de84', lit=12)
            s.tube([(8, 2.66, 7.11), (8, 2.1, 6.23), (8, .38, 5.34)], .37, 'steel')
            s.cyl('y', (8, 5.34), .52, 0, .49, 'rubber')


def _eyecup(s, x, y, z, radius):
    s.cyl('z', (x, y), radius, z, z + .92, 'steel', 12, on=_knurl)
    s.cyl('z', (x, y), radius * .78, z + .82, z + 2.01, 'rubber', 12, r2=radius)
    s.cyl('z', (x, y), radius * .72, z + 1.96, z + 2.08, 'glass', 12, cap=_glass, detail=1.5)


def thermal(s):
    """Offset control pack, fluted focus ring, ruby objective and a flared eye cup."""
    s.cyl('z', (8, 8), 2.56, 4.16, 10.96, OLIVE, 12, on=_crimp)
    s.cyl('z', (8, 8), 2.68, 10.47, 11.42, DARK, 12, r2=1.88)
    _eyecup(s, 8, 8, 11.31, 1.96)
    _lens(s, 8, 8, 2.03, 4.35, 2.88, ruby=True)
    s.cyl('z', (8, 8), 2.94, 4.23, 4.98, 'iron', 12, on=_knurl)
    s.box((6.44, 10.02, 5.17), (9.56, 11.36, 10.41), BLACK, on={'up': _plate})
    for z, mat in ((6.33, GOLD), (7.92, 'zinc'), (9.34, 'zinc')):
        s.box((7.17, 11.29, z - .48), (8.83, 11.63, z + .48), mat, on={'up': _knurl})
    s.box((9.51, 6.28, 5.32), (11.17, 9.66, 10.19), DARK, on={'east': _serial}, detail=1.5)
    s.cyl('x', (8, 7.91), 1.32, 5.07, 5.99, 'rubber', on=_knurl)


def binoculars(s):
    """Twin Porro housings, broad objective bells, narrower eye spacing and a central wheel."""
    s.cyl('z', (8, 7.72), 1.04, 5.12, 10.41, 'steel', on=_crimp)
    s.cyl('z', (8, 7.72), 1.28, 8.09, 9.8, 'rubber', on=_knurl)
    for side in (-1, 1):
        x, eye = 8 + side * 3.71, 8 + side * 2.64
        _lens(s, x, 7.42, 2.13, 3.76, 2.78)
        s.cyl('z', (x, 7.42), 2.67, 3.69, 6.16, DARK, 12, r2=2.29, on=_crimp)
        s.cyl('z', (x, 7.42), 2.44, 5.83, 9.68, OLIVE, 10, on=_knurl)
        s.box((eye - 2.24, 5.96, 6.22), (eye + 2.24, 10.33, 10.71), 'plastic:#616c4e',
              on={'up': _plate, 'south': _plate})
        s.cyl('z', (eye, 8.38), 2.2, 10.46, 11.54, BLACK, 10, r2=1.75)
        _eyecup(s, eye, 8.38, 11.47, 1.73)
        s.tube([(x + side * 1.97, 7.28, 8.02), (x + side * 2.97, 7.28, 8.02),
                (x + side * 2.97, 7.28, 9.61), (x + side * 1.94, 7.28, 9.61)], .22, 'zinc')


def centred(draw, offset):
    def item(s):
        with s.turned(move=offset):
            draw(s)
    return item


# Model origin when mounted, to retain the existing shape, facing and block entity renderer.
MOUNTED = {
    'pressure_mine': (pressure, (0, 7, 0)),
    'bouncing_betty': (betty, (0, 5.2, 0)),
    'door_booby_trap': (bracket, (0, 2, -5.8)),
    'slam_mine': (slam, (0, 6, 0)),
    'ied_charge': (ied, (0, 4.5, 0)),
    'concertina_wire': (wire, (0, 1.5, 0)),
    'bear_trap': (bear, (0, 6.91, 0)),
    'laser_trip_alarm': (alarm, (0, 6.18, 0)),
    'motion_sensor_beacon': (beacon, (0, 2.8, 0)),
}
PLACED = {('bear_trap_armed' if name == 'bear_trap' else name): draw for name, (draw, _) in MOUNTED.items()}
PLACED['bear_trap_sprung'] = lambda s: bear(s, sprung=True)
PLACED['laser_trip_alarm_triggered'] = lambda s: alarm(s, triggered=True)
