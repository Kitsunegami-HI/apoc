"""Tactical shields. North is the threat side, south is what the holder sees.

The frame and armour are closed opaque solids. A separate cutout pass draws one pane, with
one visible face from either side. The hand and the terrain both use this arrangement.
"""
from __future__ import annotations

from . import marks
from .ordnance_models import BLACK, INK, RED, SLATE, _crimp, _knurl, _stamp, pose
from .px import Canvas

ARMOUR = 'cloth:#4f5942'
WEB = 'cloth:#30372d'
TRIM = 'plastic:#252932'
COAT = 'enamel:#69715c'
CASE = 'vinyl:#34323a'
YELLOW = 'enamel:#d29944'

# x0, y0, x1, y1, z. Glass meets the inside of the gasket, without running under the plates.
PANES = {
    'riot_shield': (2.52, .3, 13.48, 15.7, 7.39),
    'ballistic_shield': (4.09, 10.82, 11.91, 13.86, 7.35),
    'deployable_shield': (4.43, 10.7, 11.57, 13.21, 7.64),
}


def glazing(name):
    """Some shader packs treat translucent held items as opaque. Keep the optical centre
    entirely clear, with blue edge catches and pairs of reflected streaks in the corners."""
    width, height = (64, 96) if name == 'riot_shield' else (64, 24)
    glass = Canvas(width, height)
    for y in range(height):
        for x in range(width):
            rim = min(x, y, width - x - 1, height - y - 1)
            d = min(x + y * .68, width - x - 1 + (height - y - 1) * .68)
            if rim < 1:
                glass.put(x, y, (98, 133, 146, 255))
            elif rim < 2 and (x + y < width * .5 or x + y > width * .6 + height):
                glass.put(x, y, (172, 202, 203, 255))
            elif 8 < d < 9.4 or 12 < d < 14 and rim < 7:
                glass.put(x, y, (164, 200, 212, 255) if d > 9 else (207, 224, 224, 255))
            elif rim > 3 and abs(x - y * .31 - 48) < .38 and y < 9:
                glass.put(x, y, (183, 205, 209, 255))
    return glass


# The wings turn back towards the wearer around the same two folds as the impact rails.
FOLDS = ((4.12, 22.5), (11.88, -22.5))


def _panels(name):
    x0, y0, x1, y1, z = PANES[name]
    parts = [(x0, x1, None)]
    if name == 'riot_shield':
        left, right = FOLDS
        parts = [(x0, left[0], left), (left[0], right[0], None), (right[0], x1, right)]
    for lo, hi, bend in parts:
        u, v = [round((x - x0) * 16 / (x1 - x0), 5) for x in (lo, hi)]
        panel = {
            'from': [lo, y0, z], 'to': [hi, y1, z],
            'faces': {side: {'texture': '#pane', 'uv': uv} for side, uv in
                      [('north', [v, 0, u, 16]), ('south', [u, 0, v, 16])]},
        }
        if bend:
            panel['rotation'] = {'axis': 'y', 'angle': bend[1], 'origin': [bend[0], 8, z]}
        yield panel


def composite(name, path):
    return {
        'loader': 'neoforge:composite',
        'textures': {'particle': f'{path}_frame'},
        'children': {
            'frame': {'parent': f'{path}_frame', 'render_type': 'minecraft:solid'},
            'visor': {
                'render_type': 'minecraft:cutout',
                'textures': {'pane': f'apoc_gear:block/{name}_glass', 'particle': '#pane'},
                'elements': list(_panels(name)),
            },
        },
        'item_render_order': ['frame', 'visor'],
    }


def _fasteners(p):
    marks.bolts(p, 1.6, every=13, r=.93)


def _binding(p):
    marks.frame(p, 1.6, 1.6, p.w - 1.6, p.h - 1.6)
    seam = ((abs(p.y - 2.8) < .44) | (abs(p.y - p.h + 2.8) < .44)) & (p.x % 3 < 2)
    p.lay('#aba58c', seam * .53, of='cloth')


def _cushion(p):
    _binding(p)
    marks.ribs(p, 5, 2.5, 'y', (3, 4, p.w - 3, p.h - 4))


def _serial(p):
    marks.label(p, 2, 2, p.w - 2, p.h - 2, lines=3, head='yellow')


def _grip(s, x, y, z, width=4.4):
    """Rubber crossbar and two cast mounting ears."""
    for a in (x - width / 2, x + width / 2):
        s.box((a - .41, y - .83, z), (a + .41, y + .83, z + 1.81), 'iron',
              on={'south': lambda p: marks.bolt(p, p.w / 2, p.h / 2)}, detail=1.5)
        s.cyl('x', (y, z + 1.4), .56, a - .51, a + .51, 'zinc')
    s.cyl('x', (y, z + 1.4), .44, x - width / 2, x + width / 2, 'rubber', 10, on=_crimp)


def riot(s):
    """Polycarbonate shield, rubber impact rail, steel fasteners and forearm loop."""
    def police(p):
        _stamp(p, 'POLICE', '#f3f1de', size=2)
        marks.bolts(p, 2.1, r=1)

    for pivot, angle in FOLDS:
        x = 2.16 if angle > 0 else 13.84
        lo, hi = sorted((x, pivot))
        with s.turned(('y', angle, (pivot, 8, 7.39))):
            s.box((x - .36, .3, 6.95), (x + .36, 15.7, 7.84), BLACK,
                  on={'south': _crimp, 'north': _fasteners}, detail=1.5)
            for y in (-.22, 15.7):
                s.box((lo - .15, y, 6.91), (hi + .15, y + .52, 7.88), 'rubber', on={'south': _knurl})
            for y in (-.33, 14.91):
                corner = x - .51 if angle > 0 else x - .88
                s.box((corner, y, 6.82), (corner + 1.39, y + 1.42, 7.99), SLATE,
                      on={f: lambda p: marks.bolt(p, p.w / 2, p.h / 2) for f in ('north', 'south')})
            s.box((lo - .17, 6.46, 6.61), (hi + .17, 8.86, 7.27), 'iron')
            s.cyl('z', ((x + pivot) / 2, 7.66), .33, 6.48, 6.71, 'zinc', 6)
    for y in (-.31, 15.61):
        s.box((3.93, y, 6.91), (12.07, y + .7, 7.88), 'rubber', on={'south': _knurl})
    s.box((3.98, 6.35, 6.75), (12.02, 8.96, 7.24), 'plastic:#202731', on={'north': police}, detail=1.9)
    s.box((3.37, 6.39, 7.75), (12.83, 8.91, 8.22), SLATE, on={'south': _fasteners})
    s.box((3.04, 5.17, 8.1), (7.42, 9.52, 8.79), TRIM, on={'south': _cushion}, detail=1.5)
    for y in (5.58, 8.78):
        s.box((4.33, y, 8.74), (5.79, y + .43, 10.55), WEB)
    s.box((4.26, 5.47, 10.48), (5.86, 9.34, 10.92), WEB, on={'south': _binding}, detail=2)
    s.box((4.09, 8.27, 10.38), (6.03, 8.91, 11.03), 'steel', on={'south': _knurl})
    _grip(s, 10.26, 7.61, 8.14, 3.91)
    s.box((4.61, -.12, 7.69), (7.32, .96, 8.04), BLACK, on={'south': _serial}, detail=3)


def _port(s, name, front, back):
    """Raised window bezel with a recessed blue edge and fasteners visible from the inside."""
    x0, y0, x1, y1, _ = PANES[name]
    x0, y0, x1, y1 = x0 + .09, y0 + .09, x1 - .09, y1 - .09
    sides = {'south': _fasteners, 'north': _fasteners}
    for y in (y0 - .68, y1):
        s.box((x0 - .67, y, front), (x1 + .67, y + .68, back), 'iron', on=sides, detail=1.6)
    for x in (x0 - .67, x1):
        s.box((x, y0, front + .02), (x + .67, y1, back - .02), 'iron', on=sides, detail=1.6)
    for x in (x0 - .35, x1 + .35):
        for y in (y0 - .34, y1 + .34):
            s.cyl('z', (x, y), .22, front - .095, back + .095, 'zinc', 6)


def ballistic(s):
    def camo(p):
        noise = p.cloud(6, 'camo', octaves=2)
        p.lay('#2e3830', (noise < .39) * .77, of='cloth')
        p.lay('#808367', (noise > .61) * .64, of='cloth')
        _binding(p)

    x0, y0, x1, y1, _ = PANES['ballistic_shield']
    plate = {'north': camo, 'south': _binding}
    for lo, hi in ((-.86, y0), (y1, 16.86)):
        s.box((1.44, lo, 6.57), (14.56, hi, 8.19), ARMOUR, on=plate,
              only=('north', 'south'), keep=True)  # the lamp hides the visibility probes but not the whole plate
    for x, r in ((1.44, x0), (x1, 14.56)):
        s.box((x, y0, 6.57), (r, y1, 8.19), ARMOUR, on=plate)
    _port(s, 'ballistic_shield', 6.12, 8.51)
    for x in (1.25, 14.04):
        s.box((x, -.92, 6.47), (x + .71, 16.92, 8.31), WEB, on={'south': _crimp})
    for y in (-1.14, 16.39):
        s.box((1.18, y, 6.34), (14.82, y + .75, 8.45), WEB)
    # Lamp bar, protective hood, and a pair of front load straps.
    s.box((4.63, 14.54, 5.76), (11.37, 16.15, 6.68), BLACK, on={'north': _fasteners})
    s.box((4.48, 16.09, 5.45), (11.52, 16.33, 6.73), 'iron')
    s.box((5.17, 14.84, 5.67), (10.83, 15.87, 5.83), 'plastic:#d9d5b6', on={'north': _knurl})
    for x in (2.6, 12.46):
        s.box((x, .17, 6.36), (x + .94, 10.05, 6.68), WEB, on={'north': _crimp})
        for y in (1.48, 8.74):
            s.box((x - .16, y, 6.18), (x + 1.1, y + .56, 6.45), 'steel')
    s.box((5.09, 6.56, 6.37), (10.91, 8.77, 6.64), WEB,
          on={'north': lambda p: _stamp(p, 'VM', size=2)}, detail=1.5)
    # The inner vest faces the player. Leave daylight through the port above both pads.
    s.box((2.28, 2.07, 8.13), (7.19, 9.51, 8.98), WEB, on={'south': _cushion}, detail=1.5)
    s.box((7.64, 4.36, 8.13), (13.52, 9.51, 8.59), SLATE, on={'south': _fasteners})
    _grip(s, 10.55, 7.26, 8.54)
    for x in (2.79, 5.54):
        s.box((x, 3.21, 8.92), (x + .87, 8.41, 9.3), 'cloth:#6c7157', on={'south': _binding})
        s.box((x - .14, 6.99, 9.28), (x + 1.01, 7.83, 9.52), 'zinc', on={'south': _crimp})
    s.box((8.22, 1.14, 8.11), (12.8, 3.76, 8.33), WEB, on={'south': _serial}, detail=2)
    s.box((11.97, 9.53, 8.11), (13.58, 10.21, 8.54), RED, on={'south': _knurl})
    s.tube([(12.86, 9.96, 8.27), (13.43, 10.66, 8.61), (13.48, 13.8, 8.61),
            (12.01, 15.39, 8.42), (10.73, 15.39, 8.09)], .135, 'rubber')


def _handle(s, y):
    s.tube([(5.3, y, 8), (5.3, y + 1.17, 8), (5.86, y + 1.73, 8),
            (10.14, y + 1.73, 8), (10.7, y + 1.17, 8), (10.7, y, 8)], .26, 'zinc', sides=6)
    s.cyl('x', (y + 1.73, 8), .43, 5.85, 10.15, 'rubber', on=_crimp)


def briefcase(s, open_case=False):
    """Three hinged plates with the same handle and brass latch hardware in both poses."""
    top = 15.83 if open_case else 10.53
    _handle(s, top - .07)
    for i in range(3):
        y = top - 5.38 - (5.57 * i if open_case else 0)
        z = 7.45 if open_case else 6.12 + 1.29 * i
        s.box((2.15, y, z), (13.85, y + 5.38, z + 1.13), CASE, on={'north': _binding, 'south': _binding})
        for x in (2.04, 12.98):
            s.box((x, y - .08, z - .062), (x + .98, y + 5.46, z + 1.193), TRIM, on={'south': _fasteners})
        if open_case:
            for x in (3.63, 11.68):
                s.box((x, y + .12, z + 1.1), (x + .69, y + 5.27, z + 1.31), 'cloth:#494550',
                      on={'south': _crimp})
            if i > 0:
                for x in (3.27, 9.76):
                    s.cyl('x', (y + 5.475, 8), .34, x, x + 2.97, 'steel', on=_crimp)
                    s.cyl('x', (y + 5.475, 8), .44, x + .91, x + 2.06, YELLOW)
            if i == 1:
                _grip(s, 8, y + 2.64, 8.44)
    for x in (3.42, 11.47):
        s.box((x, top - 1.3, 7.21 if open_case else 5.87),
              (x + 1.11, top + .24, 8.96 if open_case else 10.06), 'steel', on={'up': _knurl})
        s.box((x + .16, top - .9, 8.81 if open_case else 9.92),
              (x + .95, top - .21, 9.14 if open_case else 10.23), YELLOW)
    z = 7.27 if open_case else 5.93
    s.box((6.54, top - 2.5, z), (9.46, top - 1.51, z + .24), YELLOW, on={'north': _crimp})


def mobile(s):
    """Steel barricade on two sled feet, with the rear braces inside the collision footprint."""
    def warning(p):
        marks.stripes(p, 1, 1, p.w - 1, p.h - 1, pitch=9)
        marks.bolts(p, inset=1.4)

    def skin(p):
        _fasteners(p)
        marks.frame(p, 3, 3, p.w - 3, p.h - 3, 1)
        _stamp(p, '14', INK, y=.46, size=3)

    x0, y0, x1, y1, _ = PANES['deployable_shield']
    s.box((.33, .77, 6.68), (15.67, y0, 8.56), COAT, on={'north': skin, 'south': _fasteners})
    s.box((.33, y1, 6.68), (15.67, 15.89, 8.56), COAT, on={'north': _fasteners})
    for x, r in ((.33, x0), (x1, 15.67)):
        s.box((x, y0, 6.68), (r, y1, 8.56), COAT)
    _port(s, 'deployable_shield', 6.22, 9.02)
    s.box((.15, .71, 6.42), (15.85, 2.63, 8.69), 'iron', on={'north': warning, 'south': warning})
    for x in (.09, 14.56):
        s.box((x, .81, 6.32), (x + 1.35, 15.96, 8.84), 'enamel:#404941', on={'north': _fasteners})
        s.box((x + .14, 12.64, 6.23), (x + 1.21, 14.6, 6.5), YELLOW, on={'north': _crimp})
    _grip(s, 8, 8.05, 8.43, 5.24)
    for x in (2.42, 13.58):
        s.box((x - 1.19, 0, 5.05), (x + 1.19, .91, 10.95), 'iron', on={'up': _crimp})
        s.box((x - .61, .68, 8.2), (x + .61, 8.08, 9.05), COAT,
              turn=('x', -13, (x, 7.94, 8.52)))
        s.cyl('x', (7.83, 8.78), .66, x - .87, x + .87, 'steel')
    s.box((5.83, 4.02, 8.47), (10.17, 5.65, 8.72), BLACK, on={'south': _serial}, detail=2)


def display(name, blocking=False):
    """Use mirrored item transforms. With the shield up the eye is five units above its centre."""
    if name == 'briefcase_shield':
        first = pose([-4, -14, -4], [-5.63, .53, -1.9], .71) if blocking else pose([6, -38, -9], [-1.2, 1.96, -1], .76)
        third = pose([46, -45, 0], [0, 2.2, .6], 1) if blocking else pose([3, 90, 0], [0, -3.28, 0], .83)
    elif name == 'deployable_shield':
        first = pose([5, -25, -5], [-.4, .85, -1.1], .49)
        third = pose([54, 12, 0], [0, 1.3, 1.2], .58)
    elif blocking:
        first = pose([0, -4, 0], [-8.96, 4.82, -2], .82)
        third = pose([46, -45, 0], [0, 2.6, 2.54], 1.12)
    else:
        first = pose([7, -26, -8], [.25, -.42, -1.55], .75)
        third = pose([2, 86, 0], [1.8, -1, 1.2], 1.06)
    return {**{f'firstperson_{side}hand': first for side in ('left', 'right')},
            **{f'thirdperson_{side}hand': third for side in ('left', 'right')},
            'ground': pose([90, 0, 0], [0, 1.5, 0], .56),
            'fixed': pose([0, 180, 0], [0, 0, 0], .78)}


SHIELDS = {'riot_shield': riot, 'ballistic_shield': ballistic, 'briefcase_shield': briefcase}
