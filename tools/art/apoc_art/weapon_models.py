"""Faceted handheld weapons. Y runs along the grip; X points towards the spine. All distances are model units.

Blade sections describe the actual cutting line and the back, not a stack of little rectangular steps.
Faces on either side of the ridge have separate normals, paint and edge wear.
"""
from __future__ import annotations

import math

import numpy as np

from . import marks
from .solid import Solid
from .surface import Tone

DARK = 'enamel:#333c46'
BLACK = 'plastic:#242831'
GRIP = 'rubber'
DRAB = 'plastic:#566040'
FIRE = 'enamel:#bd4939'
SHARP = 'enamel:#cdd8d8'
NAVY = 'enamel:#344359'
WALNUT = 'timber_up:#81482c'
GILT = 'enamel:#c1974a'
RUBY = 'enamel:#a62032'
VIOLET = 'enamel:#513584'


def _panel(s, a, b, c, d, material, on=None, light=0):
    # The longer parallel edge is the texture width. This keeps trapezoids within their atlas rectangle.
    if math.dist(b, c) > math.dist(a, d):
        a, b, c, d = c, d, a, b
    s.quad((a, b, c, d), material, on=on, lit=light, shade=not light)


def _blade(s, sections, bands, *, thickness=.42, paint=None):
    """(height, edge X, spine X) stations; each band ends at a fraction of the width and a fraction of half-thickness.
    The chord changes width with the profile. Similar cross sections give planar bevels even on a recurve."""
    broad = max(back - edge for _, edge, back in sections)
    # A narrow land keeps the edge from disappearing when seen end-on.
    def ring(section, side):
        y, edge, back = section
        w = back - edge
        return [(edge + f * w, y, 8 + side * h * thickness * w / broad) for f, h in [(0, .12), *((b[0], b[1]) for b in bands)]]

    rows = [(ring(row, 1), ring(row, -1)) for row in sections]
    for (front, back), (next_front, next_back) in zip(rows, rows[1:]):
        for i, (_, _, mat) in enumerate(bands):
            lit = 15 if mat.startswith('glow:') else 0
            on = (paint or {}).get(i)
            _panel(s, next_front[i], front[i], front[i + 1], next_front[i + 1], mat, on, lit)
            _panel(s, next_back[i + 1], back[i + 1], back[i], next_back[i], mat, on, lit)
        mat = bands[0][2]
        _panel(s, next_back[0], back[0], front[0], next_front[0], mat, light=15 if mat.startswith('glow:') else 0)
        _panel(s, next_front[-1], front[-1], back[-1], next_back[-1], bands[-1][2])
    for (a, b) in (rows[0], rows[-1][::-1]):
        for i, (_, _, mat) in enumerate(bands):
            _panel(s, a[i], b[i], b[i + 1], a[i + 1], mat, light=15 if mat.startswith('glow:') else 0)


def _lathe(s, shape, mat, sides=10, paint=None, lit=0):
    """Turn an axial profile around the grip. Only its two ends need caps."""
    for i, ((y, r), (top, r2)) in enumerate(zip(shape, shape[1:])):
        s.cyl('y', (8, 8), r, y, top, mat, sides, r2=r2, caps=(i == 0, i == len(shape) - 2),
              on=paint, lit=lit, shade=not lit)


def _band(s, y, h, r, mat, paint=None, sides=10, lit=0):
    s.cyl('y', (8, 8), r, y, y + h, mat, sides, on=paint, lit=lit, shade=not lit)


def _knurl(p):
    p.lift(.055 - .16 * p.every(2.6, 1.1))


def _wrap(p):
    line = (p.y + p.x * .29) % 5
    p.lift(np.where(line < 1, -.1, np.where(line < 2, .065, 0)))


def _ribbed(p):
    p.lift(.05 - .16 * p.every(3.45, 1.65, 'y'))


def _grain(p):
    p.lift(.044 * np.sin((p.x + .48 * np.sin(p.y / 7)) * 1.9))


def _grind(p):
    p.lift(.065 * np.cos((p.y + p.x * .42) * .62))


def _stud(s, x, y, depth, material='brass', r=.32):
    s.cyl('z', (x, y), r, 8 - depth, 8 + depth, material)


def _handle(s, bottom, top, mat, cap='iron', radius=1.18, paint=_ribbed):
    _lathe(s, [(bottom, radius * .85), (bottom + .55, radius * 1.06), (bottom + 2.1, radius),
               (top - 1.1, radius), (top, radius * 1.07)], mat, 10, paint)
    _band(s, bottom - .09, .71, radius * 1.14, cap)
    _band(s, top - .52, .63, radius * 1.12, cap)


def _ring(s, x, y, outer, inner, depth, mat, sides=12):
    """An open ring in the plane of the blade."""
    def corner(i, radius, z):
        angle = (i + .5) * math.tau / sides
        return x + radius * math.cos(angle), y + radius * math.sin(angle), 8 + z * depth
    for i in range(sides):
        j = i + 1
        for z in (-1, 1):
            start, end = (j, i) if z > 0 else (i, j)
            _panel(s, corner(start, outer, z), corner(start, inner, z), corner(end, inner, z), corner(end, outer, z), mat)
        for r, start, end in ((outer, i, j), (inner, j, i)):
            _panel(s, corner(start, r, 1), corner(start, r, -1), corner(end, r, -1), corner(end, r, 1), mat)


def _steel(edge=SHARP, body='steel', back='iron'):
    return [(.092, .32, edge), (.43, 1, body), (.91, 1, back), (1, .57, body)]


def kitchen_knife(s: Solid):
    _lathe(s, [(-3, 1.03), (-2.5, 1.32), (6.8, 1.18)], 'timber_up:#d7b079', 8, _grain)
    _band(s, 6.31, 1.88, 1.44, BLACK, sides=8)
    _band(s, 8.16, .31, 1.32, 'zinc', sides=8)
    s.box((7.31, 8.22, 7.76), (8.89, 9.82, 8.24), 'steel')
    _blade(s, [(9.35, 3.43, 9.21), (12.86, 3.38, 9.24), (16, 3.69, 9.22),
               (19, 4.62, 9.13), (21.68, 6.54, 9.03), (23.55, 8.81, 8.99)],
           _steel('enamel:#f0ece1', 'chrome', 'steel'), thickness=.35, paint={1: _grind})


def baseball_bat(s: Solid):
    mat = 'timber_up:#b8824e'
    _lathe(s, [(-5.2, 1.28), (-4.9, 1.58), (-4.33, 1.58), (-4, 1.01),
               (4.3, 1.01), (8.55, 1.37), (13.75, 2.02), (21.72, 2.08),
               (22.32, 1.81), (22.56, 1.27)], mat, 12, _grain)
    _band(s, -3.99, 8.55, 1.13, 'cloth:#474141', _wrap, 12)
    _band(s, 4.47, .5, 1.22, 'vinyl:cream', sides=12)
    # The scorched oval maker's stamp, on both faces of the barrel.
    def stamp(p):
        x = (p.x + p.w / 2 + p.around / 4) % (p.around / 2) - p.around / 4
        oval = np.hypot(x / 4.5, (p.y - 8) / 6.2)
        p.lay('#532e20', ((abs(oval - .9) < .09) | ((oval < .65) & ((x + p.y) % 4 < 2))) * .82, of='wood')
    _band(s, 13.34, 4.37, 2.17, mat, stamp, 12)


def fire_axe(s: Solid):
    _lathe(s, [(-10, 1.08), (-9.45, 1.36), (-7, 1.17), (.5, 1.04), (15.3, .95),
               (21, 1.17), (26.67, 1.25)], FIRE)
    _band(s, -9.69, 12.28, 1.27, GRIP, _wrap)
    _band(s, 2.45, .68, 1.35, 'enamel:#e6bf63')
    _band(s, 18.2, 4.4, 1.32, 'iron', _ribbed)
    # Blade and pick have different grinding angles and meet in a cast socket.
    with s.turned(('z', 90, (8, 0, 8)), move=(0, 24.44, 0)):
        _blade(s, [(-7.82, 7.56, 7.81), (-6.4, 7.5, 8.45), (-4.4, 7.11, 9.08),
                   (-1, 6.2, 9.58), (.2, 6.11, 9.63)], _steel('chrome', 'zinc', 'steel'), thickness=1.06)
        _blade(s, [(1.26, 6.13, 9.62), (4.91, 4.57, 10.21), (6.63, 3.72, 10.82)],
               [(.19, .6, FIRE), (.62, 1, FIRE), (1, .7, 'enamel:#94352c')], thickness=1.2)
        _blade(s, [(6.63, 3.72, 10.82), (7.57, 3.42, 11.06), (7.95, 4.5, 10.36)],
               [(.21, .64, 'zinc'), (.75, 1, 'chrome'), (1, .61, 'steel')], thickness=.83)
    s.box((6.16, 22.38, 6.65), (9.72, 26.41, 9.35), FIRE)
    _stud(s, 8, 24.55, 1.43, 'zinc', .57)


def combat_knife(s: Solid):
    _handle(s, -3.43, 6.39, BLACK)
    s.box((5.42, 6.31, 7.16), (10.61, 7.15, 8.84), 'iron', turn=('z', -6, (8, 6.69, 8)))
    _blade(s, [(6.86, 6.87, 9.32), (8.97, 6.9, 9.36), (9.36, 6.31, 9.36), (17.98, 6.31, 9.36),
               (20.9, 6.92, 8.61), (22.8, 7.7, 7.94)], _steel('chrome', 'iron', DARK), paint={1: _grind})
    for i in range(5):
        s.box((9.18, 9.36 + i * .94, 7.86), (9.74, 9.93 + i * .94, 8.14), 'steel',
              turn=('z', 22.5, (9.29, 9.64 + i * .94, 8)))


def crowbar(s: Solid):
    # Open goose neck, worn bare down to the steel; split claw at its end.
    _band(s, -5.42, 12.54, .91, BLACK, sides=8)
    _band(s, 7.12, 12.52, .91, FIRE, sides=8)
    s.tube([(8, 19.64, 8), (8, 20.18, 8), (7.79, 21.32, 8), (6.81, 22.36, 8), (5.42, 22.71, 8),
            (4.14, 22.09, 8), (3.46, 20.69, 8), (3.39, 19.08, 8)], .91, FIRE, sides=8)
    for side in (-1, 1):
        s.tube([(3.43, 19.44, 8 + side * .39), (3.21, 18.02, 8 + side * .51),
                (2.62, 16.91, 8 + side * .62)], .49, 'zinc')
    _blade(s, [(-7.78, 5.25, 5.61), (-6.9, 6.27, 7.71), (-6.01, 6.99, 8.74),
               (-5.03, 7.31, 8.64)], _steel('chrome'), thickness=.81)


def machete(s: Solid):
    _handle(s, -4.31, 5.18, WALNUT, 'brass', 1.28, _grain)
    for y in (-2.28, 1.16, 3.84):
        _stud(s, 8, y, 1.31)
    s.box((6.11, 5.02, 7.03), (9.78, 5.95, 8.97), 'iron')
    _blade(s, [(5.69, 6.52, 9.6), (8.34, 6.44, 9.7), (18.7, 5.52, 10.27),
               (23.1, 5.45, 10.56), (25.63, 6.66, 10.59), (26.86, 9.33, 10.49)],
           _steel('chrome', 'zinc', 'steel'), thickness=.34, paint={1: _grind})


def tactical_baton(s: Solid):
    _handle(s, -4.18, 7.84, GRIP, 'iron', 1.08, _wrap)
    _band(s, 7.8, .79, 1.37, 'steel', _knurl)
    _band(s, 8.53, 7.34, .79, 'steel')
    _band(s, 15.66, .56, .94, 'zinc')
    _band(s, 16.18, 6.71, .49, 'chrome')
    _lathe(s, [(22.71, .55), (23.03, .8), (23.75, .74), (23.96, .5)], 'iron')


def entrenching_shovel(s: Solid):
    s.tube([(7.72, -1.09, 8), (5.41, -2.85, 8), (4.98, -5.34, 8), (5.42, -5.82, 8),
            (10.58, -5.82, 8), (11.02, -5.34, 8), (10.59, -2.85, 8), (8.28, -1.09, 8)], .64, DARK)
    s.cyl('x', (-5.82, 8), .94, 5.42, 10.58, GRIP)
    _band(s, -1.53, 14.47, .98, DRAB)
    _band(s, 7.74, 3, 1.31, BLACK, _ribbed)
    _blade(s, [(12.18, 4.49, 11.51), (12.91, 3.78, 12.22), (20.46, 3.78, 12.22),
               (24.81, 7.78, 8.22)], [(.069, .65, 'chrome'), (.49, 1, DARK), (.91, .67, DARK), (1, .3, 'steel')], thickness=.63)
    _lathe(s, [(11.03, 1.24), (14.23, 1.19), (20.38, .34)], 'iron', 8)
    _stud(s, 8, 11.92, 1.54, 'zinc', .7)


def m9_bayonet(s: Solid):
    _handle(s, -3.66, 5.89, DRAB, 'iron', 1.19)
    _band(s, -3.29, .89, 1.49, 'steel', _knurl)
    s.box((5.09, 5.7, 7.17), (10.48, 6.54, 8.83), 'iron')
    _ring(s, 11.11, 6.17, 1.58, .99, .57, 'steel')
    _blade(s, [(6.42, 6.66, 9.72), (8.25, 6.58, 9.72), (8.81, 6.16, 9.72),
               (17.16, 6.16, 9.72), (19.4, 6.57, 8.94), (23.26, 7.57, 7.74)],
           [(.13, .47, 'chrome'), (.53, 1, 'steel'), (.64, .78, 'iron'), (.91, 1, DARK), (1, .67, 'zinc')],
           paint={1: _grind})
    s.box((7.95, 14.73, 7.53), (8.76, 16.81, 8.47), GRIP)
    for i in range(6):
        s.box((9.46, 9.1 + i * .93, 7.79), (10.09, 9.75 + i * .93, 8.21), 'iron',
              turn=('z', -17, (9.7, 9.4 + i * .93, 8)))


def kukri(s: Solid):
    _lathe(s, [(-4.36, 1.74), (-3.46, 1.39), (-.81, 1.18), (2.92, 1.3), (4.97, 1.53)], WALNUT, 10, _grain)
    for y, h, r in ((-4.57, .69, 1.79), (-.27, .68, 1.44), (4.82, 1.03, 1.67)):
        _band(s, y, h, r, 'brass')
    _blade(s, [(5.57, 6.8, 9.2), (7.38, 6.31, 9.48), (8.07, 6.86, 9.51), (11.94, 6.13, 9.71),
               (15.22, 4.22, 9.32), (18.42, 2.56, 8.69), (21.13, 2.31, 7.56),
               (23.63, 3.16, 5.9), (25.27, 4.12, 4.38)],
           [(.12, .42, SHARP), (.44, 1, 'chrome'), (.86, 1, 'steel'), (1, .62, 'iron')],
           thickness=.59, paint={1: _grind})


def tactical_tomahawk(s: Solid):
    _handle(s, -6.93, 6.61, 'cloth:#4d5941', 'iron', 1.09, _wrap)
    s.box((7.13, 6.34, 7.22), (8.87, 22.73, 8.78), BLACK, on={'south': _knurl, 'north': _knurl})
    _band(s, 15.29, 2.69, 1.34, 'cloth:#66704d', _wrap)
    s.box((6.91, 17.56, 7.06), (9.51, 22.65, 8.94), DARK)
    for y in (18.56, 21.67):
        _stud(s, 8, y, 1.06, 'zinc', .4)
    # Open triangle in the web of the axe, with two sloping bridges.
    for y, a in ((19.12, 18), (21.72, -12)):
        s.box((2.64, y - .62, 7.41), (7.56, y + .62, 8.59), 'iron', turn=('z', a, (7.3, y, 8)))
    with s.turned(('z', 90, (8, 0, 8)), move=(0, 20.31, 0)):
        _blade(s, [(4.41, 4.39, 11.62), (6.18, 3.35, 12.49), (7.19, 2.98, 12.95)],
               [(.35, 1, DARK), (.76, 1, BLACK), (1, .5, 'zinc')], thickness=.81)
        _blade(s, [(6.98, 3.65, 12.48), (7.75, 4.37, 11.63)], _steel('chrome', SHARP, 'zinc'), thickness=.48)
        _blade(s, [(-6.48, 8.65, 8.91), (-3.62, 7.12, 9.67), (-1, 5.92, 10.18)],
               _steel('chrome', 'steel', DARK), thickness=.82)


def red_rebel_icepick(s: Solid):
    _handle(s, -6.24, 4.18, GRIP, FIRE, 1.1, _ribbed)
    s.tube([(8, 3.83, 8), (8.57, 8.21, 8), (9.6, 13.91, 8), (9.56, 18.46, 8),
            (8.49, 21.94, 8)], 1.08, FIRE, sides=8)
    s.box((7.21, 19.54, 6.91), (10.38, 22.86, 9.09), 'iron')
    _stud(s, 8.84, 21.26, 1.21, 'chrome', .56)
    with s.turned(('z', 90, (8, 0, 8)), move=(0, 21.21, 0)):
        _blade(s, [(.21, 6.98, 9.6), (3.33, 6.92, 9.27), (5.72, 6.38, 8.49),
                   (7.18, 5.01, 7.21), (8.23, 3.17, 3.52)], _steel('chrome', 'steel', DARK), thickness=.46)
        _blade(s, [(-5.82, 6.15, 8.97), (-2, 7.18, 9.38)], _steel(), thickness=.73)
    for i in range(5):
        x, y = 2.34 + i * .97, 19.03 + min(i, 2) * .29
        s.box((x, y, 7.81), (x + .47, y + .94, 8.19), 'zinc', turn=('z', -28, (x, y, 8)))
    s.tube([(8, -5.66, 8), (7.43, -6.86, 8), (5.53, -6.98, 8)], .57, 'steel')


def karambit(s: Solid):
    def tiger(p):
        stripes = np.sin(p.y * 1.08 + .34 * p.x + 1.4 * np.sin(.5 * p.x))
        p.lay('#3d2419', stripes > (.29 + .44 * p.x / p.w), of='paint')

    _ring(s, 8.1, -2.96, 2.26, 1.44, .73, 'iron')
    _handle(s, -1.29, 7.88, BLACK, 'brass', 1.24)
    for i in range(3):
        _stud(s, 8, 1 + 2.6 * i, 1.25, 'brass', .24)
    s.box((5.71, 7.35, 7.18), (9.91, 8.33, 8.82), 'iron', turn=('z', 12, (8, 7.81, 8)))
    _blade(s, [(7.89, 6.98, 9.26), (10.63, 6.17, 9.57), (12.68, 5.33, 9.19),
               (14.44, 3.89, 8.34), (15.83, 1.52, 6.77), (16.4, .56, 5.3), (17.01, .47, .76)],
           [(.14, .35, 'chrome'), (.63, 1, GILT), (1, .34, 'enamel:#e39622')], paint={2: tiger, 1: tiger})


def butterfly_knife(s: Solid):
    for side in (-1, 1):
        x = 8 + .97 * side
        with s.turned(('z', side * 2.4, (x, 6.46, 8))):
            s.box((x - .67, -4.17, 7.21), (x + .67, 7.21, 8.79), 'zinc', on={'side': _knurl})
            for i in range(4):
                _stud(s, x, -2.71 + 2.28 * i, .903, BLACK, .46)
            _stud(s, x, 6.29, 1.04, 'brass', .59)
    start = len(s.patches)
    _blade(s, [(6.81, 6.56, 9.39), (9.53, 6.39, 9.53), (13.3, 6.97, 9.71), (17.41, 6.62, 9.06),
               (21.4, 7.33, 7.57)], [(.14, .34, SHARP), (.53, 1, 'enamel:#e99537'), (1, .2, 'enamel:#bc3864')],
           thickness=.39)
    fade = Tone('#efa235', '#ffca62', '#ea5361', '#963cae', '#663dbc')
    for face in s.patches[start:]:
        if face.mat == SHARP:
            continue
        def anodize(p, plane=face):
            y = plane.p[1] + plane.v[1] * p.y / p.h
            p.fill(fade, np.clip((y - 6.81) / 14.59, 0, 1), of='steel')
            p.lift(.08 * np.sin(y * 1.3) + .09 * plane.n[0])
        face.on = anodize


def reaver_dagger(s: Solid):
    _handle(s, -4.47, 6.21, 'vinyl:#312445', 'iron', paint=_wrap)
    _lathe(s, [(-5.68, .18), (-4.97, 1.56), (-4.43, 1.18)], VIOLET, 8)
    for side in (-1, 1):
        s.tube([(8 + side * .47, 6.14, 8), (8 + side * 2.1, 6.87, 8), (8 + side * 3.13, 8.64, 8),
                (8 + side * 3.7, 10.93, 8)], .69, DARK)
        s.tube([(8 + side * .33, 6.45, 8.59), (8 + side * 1.99, 7.09, 8.59), (8 + side * 2.86, 8.71, 8.59)],
               .17, 'glow:#9748ff', lit=15)
    s.box((6.98, 6.13, 6.98), (9.02, 8.17, 9.02), VIOLET, turn=('z', 45, (8, 7.15, 8)))
    s.box((7.4, 6.55, 6.9), (8.6, 7.75, 9.1), 'glow:#d09aff', lit=15, turn=('z', 45, (8, 7.15, 8)))
    _blade(s, [(6.78, 6.54, 9.46), (9.27, 5.72, 10.28), (12.24, 6.45, 9.55),
               (16.53, 5.29, 10.71), (19.6, 6.39, 9.61), (23, 7.88, 8.12)],
           [(.09, .34, 'chrome'), (.43, 1, NAVY), (.47, .78, VIOLET), (.53, .73, 'glow:#b47aff'),
            (.57, 1, VIOLET), (.92, .47, DARK), (1, .12, 'zinc')], thickness=.58)


# The light colours also drive BladeLight and the item-space additive fringe in BladeGlow.
TUBES = {
    'fluorescent_tube': ('#ade6ff', 'chrome', 'brass'),
    'fluorescent_tube_blue': ('#368fff', 'zinc', NAVY),
    'fluorescent_tube_green': ('#42ff83', 'steel', 'copper'),
    'fluorescent_tube_red': ('#ff353b', 'iron', RUBY),
    'fluorescent_tube_gold': ('#ffbf32', 'brass', 'iron'),
    'fluorescent_tube_purple': ('#ae57ff', 'chrome', VIOLET),
}


def fluorescent_tube(s: Solid):
    colour, shell, trim = TUBES[s.name]
    lamp = 'glow:' + colour
    # Fluted end cap, interrupted grip rails, thumb latch, pressure ring, ceramic nozzle.
    _lathe(s, [(-7.59, 1.09), (-7.29, 1.46), (-6.32, 1.46), (-6.02, 1.24),
               (1.86, 1.24), (2.25, 1.39)], shell, 12)
    _band(s, -7.08, .48, 1.56, 'iron', _knurl, 12)
    _band(s, -6.21, .33, 1.43, trim, sides=12)
    _band(s, -5.36, 4.98, 1.33, GRIP, _ribbed, 12)
    for i in range(6):
        with s.turned(('y', i * 60, (8, 0, 8))):
            s.box((7.68, -5.71, 9.13), (8.32, -.48, 9.41), BLACK, on={'south': _knurl})
    _band(s, -.41, .37, 1.48, shell, sides=12)
    _band(s, .12, .3, 1.34, trim, sides=12)
    s.box((7.38, .46, 9.02), (8.62, 1.98, 9.6), 'iron')
    s.box((7.61, .82, 9.54), (8.39, 1.63, 9.77), lamp, lit=15)
    _band(s, 2.16, .45, 1.52, trim, _knurl, 12)
    _band(s, 2.58, 1.13, 1.08, 'iron', _ribbed, 12)
    _band(s, 3.19, .25, 1.2, lamp, sides=12, lit=15)
    _lathe(s, [(3.6, 1.14), (4.12, 1.65), (4.47, 1.65), (4.71, 1.32)], shell, 12)
    _band(s, 4.62, .27, 1.15, lamp, sides=12, lit=15)
    for i in (0, 180):
        with s.turned(('y', i, (8, 0, 8))):
            s.box((9.23, 3.76, 7.47), (9.76, 5.37, 8.53), trim, turn=('z', -9, (9.43, 4, 8)))
    # A coloured phosphor jacket remains readable without the additive pass (frame previews and distant items).
    phosphor = Tone(colour, '#ffffff')
    _lathe(s, [(4.77, .77), (5.49, .89), (28.72, .86), (29.21, .67), (29.57, .22)],
           lamp, 12, paint=lambda p: p.fill(phosphor, .46), lit=15)


CLASSIC = {
    # cord, rayskin, guard, spine, cutting edge
    'uchigatana': ('#942838', '#e5d4b4', 'iron', NAVY, 'chrome'),
    'uchigatana_moonveil': ('#304c95', '#bbd2e2', 'brass', 'enamel:#284764', 'glow:#97eaff'),
    'uchigatana_rivers': ('#191721', '#ce4346', 'iron', 'enamel:#4b1724', 'enamel:#e04b50'),
    'uchigatana_yamato': ('#e5decd', '#98712f', 'brass', 'zinc', SHARP),
}
THERMAL = {
    # casing, grip, hardware, plasma
    'thermal_katana': (DARK, BLACK, 'copper', '#ff7427'),
    'thermal_katana_murasama': ('enamel:#882433', 'vinyl:#4e1824', 'brass', '#ff2038'),
    'thermal_katana_cyber_cyan': (BLACK, 'plastic:#253347', 'enamel:#e5b535', '#22e5ff'),
    'thermal_katana_overdrive': (VIOLET, 'vinyl:#2c2542', 'plastic:#88cd43', '#94ff31'),
}


def _katana(s, edge, bevel, spine, back, *, thermal=False):
    # Match BladeGlow: the cutting line curves away from the hands towards the last few inches.
    profile = []
    for i in (0, 4, 8, 11, 13, 14, 15, 16):
        f = i / 16
        x = 7.1 + 2.4 * f * f
        width = (2.24 if thermal else 1.92) * (1 - .14 * f) * (1 if i < 15 else .78 if i == 15 else .08)
        profile.append((6.1 + 25.2 * f, x, x + width))

    def temper(p):
        r = p.x / p.w - .5
        p.lift(.069 * np.cos(p.y * .95 + r * 4))
        p.lay('#ff7471' if 'rivers' in s.name else '#eef7ff',
              (np.abs(r - .2 * np.sin(p.y * .83)) < .15) * .33, of='paint')

    start = len(s.patches)
    if thermal:
        bands = [(.13, .38, 'glow:#fff3ce'), (.32, .86, edge), (.39, 1, bevel),
                 (.65, 1, spine), (.71, .82, edge), (.92, .86, spine), (1, .48, back)]
        _blade(s, profile, bands, thickness=.42)
    else:
        _blade(s, profile, [(.13, .35, edge), (.36, .89, bevel), (.76, 1, spine),
                            (.82, .83, 'steel'), (.94, .9, spine), (1, .41, back)],
               thickness=.33, paint={1: temper})

    # Cool, continuous longitudinal polish instead of weathering across the sharpened steel.
    s.dirt, s.wear = 0, .38
    steel = {'chrome': '#d5dde1', 'zinc': '#acb7bd', 'steel': '#70818e', 'brass': '#c79d55',
             'iron': '#47505b', 'copper': '#c37c54', BLACK: '#252c36'}
    for face in s.patches[start:]:
        if face.lit:
            continue
        base = steel.get(face.mat, face.mat.partition(':')[2])
        def polish(p, plane=face, colour=base, original=face.on):
            y = plane.p[1] + plane.v[1] * p.y / p.h
            p.fill(colour)
            p.lift(.025 * np.cos(y * 1.15) + .094 * np.maximum(0, np.cos(.6 * y + .8 * p.x / p.w)) ** 6)
            if original:
                original(p)
        face.on = polish


def uchigatana(s: Solid):
    cord, skin, guard, spine, edge = CLASSIC[s.name]

    def diamonds(p):
        width = p.around / 4
        x = abs((p.x + p.w / 2 + width / 2) % width - width / 2) / width
        y = abs(p.y % 6 - 3) / 6
        p.lift(.07 * np.sin((p.y / 6 + x) * math.tau))
        p.lay(skin, x * 1.34 + y < .33, of='leather', up=-.06)

    _band(s, -8.09, 12.34, 1.08, 'cloth:' + cord, diamonds, 12)
    _band(s, -8.37, .83, 1.22, guard, _knurl, 12)
    _band(s, 3.53, .84, 1.26, guard, sides=12)
    _stud(s, 8, .54, 1.11, 'brass', .25)
    _band(s, 4.33, .59, 2.46, guard, sides=12)
    _band(s, 4.89, .26, 1.58, 'copper', sides=12)
    s.box((6.91, 5.1, 7.4), (9.19, 6.41, 8.6), 'brass', on={'side': _knurl})
    if s.name.endswith('moonveil'):
        for x in (6.34, 9.66):
            s.box((x - .34, 4.48, 7.49), (x + .34, 5.29, 8.51), 'glow:#63c5ff', lit=15, turn=('z', 45, (x, 4.78, 8)))
    elif s.name.endswith('rivers'):
        for i in range(4):
            with s.turned(('y', i * 90, (8, 0, 8))):
                s.box((9.8, 4.56, 7.66), (10.78, 5.14, 8.34), RUBY)
    elif s.name.endswith('yamato'):
        _band(s, 4.48, .31, 2.56, GILT, sides=12)
        _band(s, -7.43, .29, 1.21, GILT)
    _katana(s, edge, 'enamel:#a33b4b' if s.name.endswith('rivers') else 'zinc', spine, guard)


def thermal_katana(s: Solid):
    chassis, grip, trim, colour = THERMAL[s.name]
    plasma = 'glow:' + colour
    _handle(s, -8.17, 3.42, grip, chassis, 1.09, _wrap)
    _band(s, -7.48, .39, 1.31, plasma, lit=15)
    for z in (7, 9):
        s.box((7.42, -5.83, z - .25), (8.58, 2.34, z + .25), chassis,
              on={'north': _ribbed, 'south': _ribbed})
        for y in (-4.94, -.28, .71):
            s.box((7.67, y, z - .31), (8.33, y + .52, z + .31), plasma, lit=15)
    s.box((6.69, 2.74, 7.02), (9.17, 6.18, 8.98), chassis)
    s.box((5.44, 3.5, 6.55), (10.76, 4.53, 9.45), trim, turn=('z', -11, (8, 4, 8)))
    _stud(s, 8, 4.07, 1.58, 'steel', .63)
    _stud(s, 8, 4.07, 1.67, plasma, .32)
    s.box((6.9, 5.81, 7.23), (9.64, 6.68, 8.77), 'iron', on={'side': _knurl})
    _katana(s, plasma, trim, chassis, 'zinc', thermal=True)
    # Heat sink at the heel; the colour remains visible through the slits.
    for i in range(3):
        y = 5.03 + i * .69
        s.box((8.56, y, 7.16), (10.25 - i * .16, y + .36, 8.84), chassis)
        s.box((9.26, y - .23, 7.59), (9.75, y + .13, 8.41), plasma, lit=15)
    if s.name.endswith('murasama'):
        s.tube([(5.97, 4.21, 8), (5.12, 3.02, 8), (5.25, .79, 8), (6.27, -.44, 8),
                (7.32, -.77, 8)], .39, 'iron', sides=8)
        s.tube([(6.82, 3.35, 8), (6.39, 2.23, 8), (6.69, 1.68, 8)], .25, trim)
    elif s.name.endswith('cyber_cyan'):
        s.box((8.19, 6.52, 7.41), (9.69, 11.56, 8.59), trim,
              on={'south': lambda p: marks.stripes(p, 0, 3, p.w, p.h - 2, pitch=5),
                  'north': lambda p: marks.stripes(p, 0, 3, p.w, p.h - 2, pitch=5)})
    elif s.name.endswith('overdrive'):
        for i in range(4):
            s.box((8.71 + .09 * i, 6.83 + 2 * i, 7.43), (10.02 + .09 * i, 8.55 + 2 * i, 8.57),
                  trim if i == 0 else VIOLET, turn=('z', -14, (9.4, 7.6 + 2 * i, 8)))
    else:
        s.box((8.19, 6.51, 7.48), (9.81, 9.58, 8.52), 'copper', on={'side': _ribbed})
