"""Faceted ordnance for the hand and the world. Shapes are in model units (16 to a block).

The same fixtures, stakes and lights are drawn in their mounting poses for the blocks. Solid drops hidden
faces, bakes the wear, shadows and shader maps and writes the sloped sides as apoc_fx:kit quads.
"""
from __future__ import annotations

import math

import numpy as np

from . import marks
from .solid import EPS, Solid
from .surface import Paint, Tone

OLIVE = 'enamel:#637448'
DARK = 'enamel:#414f35'
SAGE = 'enamel:#829984'
SLATE = 'enamel:#454d5a'
BLACK = 'plastic:#30343b'
RED = 'enamel:#b54b3b'
GOLD = 'enamel:#d6a340'
INK = '#24272a'
IVORY = '#e0dbc2'
SMOKE = {'m18_smoke': '#d6d6c9', 'm18_smoke_green': '#40ae5b', 'm18_smoke_red': '#ce4b39'}
TUBES = {'chemlight_green': '#40f76c', 'chemlight_red': '#ff453a', 'chemlight_blue': '#449dff', 'chemlight_ir': '#423755'}

# Tiny stamped type. A mark runs continuously across facets, on both sides of a can.
TYPE = {
    '1': '26227', '2': '71747', '3': '71717', '4': '55711', '5': '74717', '6': '74757',
    '7': '71122', '8': '75757', '9': '75717', 'C': '74447', 'F': '74644', 'M': '57755',
    'R': '65655', 'S': '74717', 'D': '65556', 'N': '57775', 'T': '72222', 'O': '75557',
    'P': '75744', 'L': '44447', 'I': '72227', 'E': '74647', 'V': '55552', 'W': '55775',
}


def pose(rotation, translation, size):
    return {'rotation': rotation, 'translation': translation, 'scale': [size] * 3}


def build(name, draw, *, placed=False) -> Solid:
    """Keep a thin rim when the coarser visibility samples on a cylinder cap all hit its narrower neighbour."""
    s = Solid(name, res=64, ground=placed and not name.startswith('c2_'), dirt=.25 if placed else .18, wear=.8)
    draw(s)
    for face in s.patches:
        if face.hull < 0 or not face.poly or len(face.poly) <= 4:
            continue
        rim = np.array([face.corner(a, b) for a, b in face.poly]) + EPS * face.n
        face.keep = not any(i != face.hull and other.inside(rim).all() for i, other in enumerate(s.hulls))
    return s.bake()


def _stamp(p: Paint, word: str, colour=IVORY, y=.5, size=1) -> None:
    if hasattr(p, 'around'):
        period = p.around / 2
        dx = (p.x + p.w / 2 + period / 2) % period - period / 2
    else:
        dx = p.x - p.w / 2
    u = np.floor((dx + round((len(word) * 4 - 1) * size / 2)) / size).astype(int)
    v = np.floor((p.y - round(p.h * y - 2.5 * size)) / size).astype(int)
    stencil = np.array([[int(row) for row in TYPE[c]] for c in word])
    bits = stencil[np.clip(u // 4, 0, len(word) - 1), v.clip(0, 4)]
    mask = (u >= 0) & (u < 4 * len(word)) & (v >= 0) & (v < 5) & ((bits << (u % 4)) & 4 != 0)
    p.lay(colour, mask * .94, of='paint')


def _knurl(p: Paint) -> None:
    p.lift(.065 - .16 * p.every(2.5, 1.05, 'x'))


def _crimp(p: Paint) -> None:
    p.lift(.06 - .15 * p.every(2.5, 1, 'y'))


def _lathe(s: Solid, material: str, profile, *, sides=12, on=None, lit=0, centre=(8, 8)) -> None:
    """A continuous shell. Each pair is (height, radius). Only the very ends need closing."""
    for i, ((a, r), (b, end)) in enumerate(zip(profile, profile[1:])):
        s.cyl('y', centre, r, a, b, material, sides, r2=end, caps=(i == 0, i == len(profile) - 2),
              on=on, lit=lit, shade=not lit)


def _lever(s: Solid, y: float, reach: float, material=DARK, *, tall=False) -> None:
    """Bent pressed-metal lever, hinge and split ring. The ring hangs clear of the body."""
    h = y + (3.45 if tall else 2.4)
    s.cyl('y', (8, 8), 1.29, y - .08, y + .57, 'iron', on=_knurl)
    s.cyl('y', (8, 8), .95, y + .54, h - .43, 'zinc', on=_crimp if tall else None)
    s.box((6.98, h - 1.18, 7.21), (9.06, h, 8.79), 'steel')
    s.cyl('z', (7.52, h - .54), .34, 6.95, 9.05, 'chrome')
    s.box((6.83, h - .12, 7.09), (9.7, h + .28, 8.91), material)
    # Two bends put the long flat run just outside the widest facet.
    x = 8 + reach
    a, b = (9.53, h + .1), (x, y - 1.45)
    for (x0, y0), (x1, y1), width in ((a, b, .84), (b, (x + .22, y - 5.8), .77)):
        length = math.hypot(x1 - x0, y1 - y0)
        angle = math.degrees(math.atan2(x1 - x0, y0 - y1))
        s.box((x0 - .19, y0 - length - .12, 8 - width), (x0 + .19, y0 + .12, 8 + width), material,
              turn=('z', angle, (x0, y0, 8)))
    # Both ends return into the pivot. An open centre is legible even on a moving projectile.
    ring = [(7.52, h - .54, 8.95)]
    for i in range(11):
        a = math.radians(26 + 31 * i)
        ring.append((5.67 + 1.48 * math.cos(a), h - .88 + 1.33 * math.sin(a), 9.25 - .72 * math.cos(a)))
    ring.append((7.52, h - .54, 8.78))
    s.tube(ring, .24, 'chrome', ends=False)


def m67(s: Solid) -> None:
    def shell(p):
        _stamp(p, 'M67', '#f4d877', size=2)
    _lathe(s, OLIVE, [(1.56, 1.2), (2.08, 2.38), (3.16, 3.34), (4.62, 3.86)])
    s.cyl('y', (8, 8), 3.86, 4.62, 6.45, OLIVE, 12, on=shell, detail=2, caps=(False, False))
    _lathe(s, OLIVE, [(6.45, 3.86), (7.85, 3.34), (8.94, 2.36), (9.45, 1.38)])
    s.cyl('y', (8, 8), 1.64, 9.25, 9.68, 'enamel:#bc9841')
    _lever(s, 9.68, 4.13)


def f1(s: Solid) -> None:
    # Raised cast courses. Each course's vertical grooves run between the same twelve facets.
    def casting(p):
        edge = np.minimum(p.x - p.left, p.left + p.w - p.x)
        p.lift(np.where(edge < .7, -.19, np.where(edge < 1.6, .07, 0)))
        p.lift(np.where(p.y < 1, .06, np.where(p.y > p.h - 1, -.09, 0)))

    _lathe(s, 'iron', [(1.1, 1.38), (2.5, 2.48), (4, 2.87), (7, 2.87), (9.55, 1.45)])
    for y, bottom, top in [(1.24, 1.81, 2.81), (2.85, 2.86, 3.27), (4.46, 3.37, 3.38),
                           (6.07, 3.38, 3.1), (7.68, 3.02, 2.1)]:
        s.cyl('y', (8, 8), bottom, y, y + 1.46, DARK, 12, r2=top, on=casting)
    s.cyl('y', (8, 8), 1.85, 9.14, 9.73, DARK)
    _lever(s, 9.73, 3.64, tall=True)


def rgd5(s: Solid) -> None:
    _lathe(s, OLIVE, [(1.14, 1.48), (1.69, 2.43), (3.16, 3.1), (5.37, 3.32),
                      (5.95, 3.32), (8.05, 2.98), (9.18, 2.03), (9.52, 1.23)])
    s.cyl('y', (8, 8), 3.56, 5.34, 5.98, 'enamel:#87955c', 12, on=_crimp)
    _lever(s, 9.52, 3.75, 'steel', tall=True)


def rgn(s: Solid) -> None:
    _lathe(s, SAGE, [(1.52, 1.43), (2.18, 2.71), (3.53, 3.58), (5.07, 3.83),
                     (6.61, 3.58), (7.94, 2.72), (8.23, 2.13)])
    s.cyl('y', (8, 8), 3.89, 4.91, 5.28, 'enamel:#647d67', 12)
    _lathe(s, BLACK, [(8.06, 2.63), (9.18, 2.63), (10.17, 1.6)])
    _lever(s, 10.17, 4.03, BLACK)


def vog25(s: Solid) -> None:
    _lathe(s, SLATE, [(1.22, 1.6), (1.89, 2.31), (3.82, 2.57), (8.5, 2.57),
                      (9.63, 2.02), (10.38, 1.19)])
    s.cyl('y', (8, 8), 2.75, 4.32, 5.36, 'copper', 12, on=_knurl)
    s.cyl('y', (8, 8), 2.64, 7.94, 8.42, 'iron', 12)
    _lever(s, 10.38, 2.99, BLACK, tall=True)


def stinger(s: Solid) -> None:
    _lathe(s, 'rubber', [(1.05, 1.32), (1.84, 2.88), (3.24, 3.8), (5.05, 4.19),
                         (6.88, 3.8), (8.28, 2.88), (9.07, 1.32)])
    s.cyl('y', (8, 8), 4.32, 4.63, 5.47, 'plastic:#666b70', 12, on=_knurl)
    s.cyl('y', (8, 8), 1.95, 8.87, 9.43, 'iron')
    _lever(s, 9.43, 4.56, BLACK)


def molotov(s: Solid) -> None:
    def bottle(p):
        # Amber glass, meniscus and two narrow window reflections on the shoulders.
        t = (p.x / p.around) % .5
        p.lay('#e29b32', (p.y > p.h * .34) * .45, of='glass')
        p.lay('#f6b746', (abs(p.y - p.h * .34) < .65) * .85, of='glass')
        p.lay('#ffeba2', (abs(t - .36) < .016) * (p.y < .77 * p.h) * .83, of='glass')
        p.lift(.11 * (abs(t - .11) < .012) - .18 * (p.y > p.h - 2))
    s.cyl('y', (8, 8), 2.39, .84, 1.53, 'enamel:#5c3216', 12, r2=2.64)
    s.cyl('y', (8, 8), 2.64, 1.53, 7.5, 'enamel:#8d5018', 12, on=bottle, caps=(False, False))
    _lathe(s, 'enamel:#784217', [(7.5, 2.64), (8.6, 2.27), (9.43, 1.13), (11.97, .94)])
    s.cyl('y', (8, 8), 1.27, 11.58, 12.24, 'enamel:#a26c2e', 12)
    s.tube([(8, 12, 8), (8.33, 13.17, 8), (7.3, 13.33, 8.2), (6.15, 12.69, 8.3),
            (5.59, 11.23, 8.3)], .64, 'cloth:cream')
    def flame(p):
        p.fill(Tone('#ef631a', '#ffab2f', '#fff2a1'), .2 + p.y / p.h * .73)
    s.cyl('y', (8.12, 8), .79, 13.1, 13.81, 'glow:#ffcf47', r2=.97, lit=15, shade=False)
    s.cyl('y', (8.12, 8), .97, 13.81, 15.33, 'glow:#ff8d1e', r2=.16, on=flame, lit=15, shade=False)
    s.cyl('y', (7.33, 8.05), .47, 13.53, 15.91, 'glow:#ff911d', r2=.06, on=flame, lit=15, shade=False)
    s.cyl('y', (8.96, 8.1), .44, 13.36, 14.86, 'glow:#ffcd4b', r2=.07, on=flame, lit=15, shade=False)


def _can(s: Solid, body: str, top: str, paint, lever=DARK) -> None:
    """Rolled hems and a shallow dished lid shared by the three US can silhouettes."""
    s.cyl('y', (8, 8), 3.02, 1.05, 10.71, body, 12, on=paint, caps=(False, False))
    for y, material in ((.89, body), (10.45, top)):
        s.cyl('y', (8, 8), 3.19, y, y + .52, material, 12, on=_crimp)
    s.cyl('y', (8, 8), 2.47, 10.96, 11.37, top, 12, r2=1.89)
    _lever(s, 11.37, 3.46, lever)


def _band(p, lo, hi, colour):
    p.lay(colour, p.box(0, lo * p.h, p.around, hi * p.h), of='paint')
    p.lift(.06 * (abs(p.y - lo * p.h) < .6) - .065 * (abs(p.y - hi * p.h) < .6))


def smoke(s: Solid) -> None:
    colour = SMOKE[s.name]

    def wrapper(p):
        _band(p, .1, .27, colour)
        _band(p, .79, .84, colour)
        _stamp(p, 'M18', y=.48, size=1.5)
        _batch_lines(p, .66, IVORY)
    _can(s, OLIVE, 'enamel:' + colour, wrapper)


def _batch_lines(p, y, colour):
    x = (p.x + p.w / 2 + p.around / 4) % (p.around / 2) - p.around / 4
    for dy, width in ((0, 7), (2, 5)):
        p.lay(colour, (abs(p.y - p.h * y - dy) < .54) * (abs(x) < width) * (abs(x + 3) > .55) * .73, of='paint')


def cs(s: Solid) -> None:
    def gas(p):
        _band(p, .12, .34, '#c04839')
        _stamp(p, 'CS', INK, .54, 2)
        _batch_lines(p, .78, INK)
    _can(s, 'enamel:#b1baca', 'steel', gas, BLACK)


def thermite(s: Solid) -> None:
    def case(p):
        _band(p, .18, .33, '#ad5bc1')
        _band(p, .36, .46, '#d25240')
        _stamp(p, 'M14', y=.62, size=1.4)
        _batch_lines(p, .8, IVORY)
    _can(s, SLATE, 'zinc', case, BLACK)


def m84(s: Solid) -> None:
    # A dark inner sleeve can be seen through the two rows of windows in the aluminium cage.
    s.cyl('y', (8, 8), 1.48, 1.46, 10.61, 'iron', on=_crimp, caps=(False, False))
    for i in range(8):
        with s.turned(('y', 45 * i + 22.5, (8, 8, 8))):
            s.box((7.44, 1.51, 5.49), (8.56, 10.35, 6.01), 'chrome', skip=('up', 'down'))
    for y in (1.02, 9.88):
        s.cyl('y', (8, 8), 3.03, y, y + .91, 'zinc', on=_knurl)
    s.cyl('y', (8, 8), 2.78, 5.15, 6.55, 'chrome')
    s.cyl('y', (8, 8), 2.9, 5.45, 6.25, 'enamel:#427eb4')
    s.cyl('y', (8, 8), 2.31, 10.78, 11.24, 'steel', r2=1.69)
    _lever(s, 11.24, 3.25, OLIVE)


def _ports(p: Paint, rows: int, columns: int) -> None:
    """Recessed circular sockets with a dark upper lip and exposed metal at the foot."""
    w, h = p.around / columns, p.h / rows
    dx = (p.x + p.w / 2 + w / 2) % w - w / 2
    dy = p.y % h - h / 2
    r = np.hypot(dx, dy) / min(w, h)
    p.lift(np.where(dy > 0, .13, -.08) * (r < .4))
    p.lay('#14171b', r < .29, of='iron', up=-.12)


def zarya(s: Solid) -> None:
    for lo in (1.88, 6.14):
        s.cyl('y', (8, 8), 2.92, lo, lo + 3.44, OLIVE, 12, on=lambda p: _ports(p, 1, 8))
    for y in (.94, 5.15, 9.45):
        s.cyl('y', (8, 8), 3.19, y, y + 1.15, 'rubber', 12, on=_knurl)
    s.cyl('y', (8, 8), 2.28, 10.58, 11.03, 'iron', r2=1.64)
    _lever(s, 11.03, 3.43, BLACK)


def nine_bang(s: Solid) -> None:
    s.cyl('y', (8, 8), 3.02, 1.55, 8.25, SLATE, 12, on=lambda p: _ports(p, 3, 12))
    s.cyl('y', (8, 8), 3.23, .85, 1.72, 'iron', 12, on=_knurl)
    s.cyl('y', (8, 8), 3.12, 8.24, 9.18, GOLD, 12)
    s.cyl('y', (8, 8), 3.23, 9.17, 10.23, 'iron', 12, on=_knurl)
    s.cyl('y', (8, 8), 2.89, 10.22, 11.18, 'steel', 12, r2=1.85)
    _lever(s, 11.18, 3.51, BLACK)


def decoy(s: Solid) -> None:
    def speaker(p):
        marks.grille(p, 0, 0, p.around, p.h, 2.4, .85)
    # End each sleeve inside the next rib so none of the open strips is culled behind the bars.
    for start, stop in ((1.83, 3.96), (3.96, 6.07), (6.07, 8.32), (8.32, 9.2)):
        s.cyl('y', (8, 8), 2.61, start, stop, 'rubber', 12, on=speaker, caps=(False, False))
    for i in range(4):
        s.cyl('y', (8, 8), 2.95, 1.48 + i * 2.14, 2.28 + i * 2.14, DARK, 12)
    for i in range(4):
        with s.turned(('y', 45 + 90 * i, (8, 8, 8))):
            s.box((7.53, 1.12, 5.03), (8.47, 10.27, 5.53), DARK)
    s.cyl('y', (8, 8), 3.08, .76, 1.51, 'iron', 12)
    s.cyl('y', (8, 8), 3.04, 8.85, 9.94, 'enamel:#e69532', 12)
    s.cyl('y', (8, 8), 3.08, 9.93, 10.85, DARK, 12, r2=2.72)
    _lever(s, 10.85, 3.36, 'iron')


def rdg2b(s: Solid) -> None:
    def paper(p):
        _stamp(p, 'D2', INK, .35, 1.6)
        _batch_lines(p, .53, INK)
        p.lift(-.09 * (abs(p.x - p.around * .23 - p.y * .15) < .7))
        _band(p, .8, .84, INK)
    s.cyl('y', (8, 8), 2.09, 1.44, 13.83, 'vinyl:#bc985f', 12, on=paper)
    for y in (.72, 13.09):
        s.cyl('y', (8, 8), 2.24, y, y + 1.26, 'rubber', 12, on=_crimp)
    s.cyl('y', (8, 8), .85, 14.34, 14.7, 'zinc')
    s.tube([(7.49, 14.62, 8), (7.49, 15.41, 8), (8.51, 15.41, 8), (8.51, 14.62, 8)], .21, 'steel')


def stick(s: Solid) -> None:
    """Local Y is the tube axis. Keep the lying tubes centred under GlowStickIrRenderer's night-vision overlay."""
    ir = s.name == 'chemlight_ir'
    colour = TUBES[s.name]

    def tube(p):
        u = (p.x + p.w * .5) / p.around
        p.lift(.09 * np.cos(4 * math.pi * (u + .1)) - .13 * (p.y > p.h - 2))
        # A clear extrusion with a white glint along one edge.
        p.lay('#edeff1', (abs(u % .5 - .385) < .033) * (.19 if ir else .57), of='plastic')

    s.cyl('y', (8, 8), .91, 3.38, 12.32, ('plastic:' if ir else 'glow:') + colour, on=tube,
          lit=0 if ir else 15, shade=ir, caps=(False, False))
    for y in (2.56, 12.2):
        s.cyl('y', (8, 8), 1.04, y, y + .92, BLACK if ir else 'plastic:' + colour, on=_crimp)
        s.cyl('y', (8, 8), 1.14, y + .28, y + .65, 'plastic:white' if ir else 'plastic:dark')
    s.cyl('y', (8, 8), .81, 13.11, 13.5, 'iron', r2=.58)
    s.tube([(7.65, 13.21, 8), (7.18, 13.86, 8), (7.25, 14.48, 8),
            (8, 14.81, 8), (8.75, 14.48, 8), (8.82, 13.86, 8), (8.35, 13.21, 8)], .23, 'zinc')


def flare(s: Solid, lit=True) -> None:
    def wrapper(p):
        _band(p, .22, .32, IVORY)
        _batch_lines(p, .5, IVORY)
    s.cyl('y', (8, 8), 1.09, 2.74, 12.72, RED, on=wrapper)
    s.cyl('y', (8, 8), 1.27, 1.79, 3.21, 'rubber', on=_knurl)
    s.cyl('y', (8, 8), 1.21, 11.68, 12.98, 'zinc', on=_crimp)
    s.cyl('y', (8, 8), .97, 12.94, 13.55, 'iron', r2=.87)
    if lit:
        _lathe(s, 'glow:#ff8225', [(13.39, .79), (14.16, .94), (15.82, .12)], sides=8, lit=15)
        s.cyl('y', (8, 8), .97, 13.55, 14.01, 'glow:#fff19c', lit=15, shade=False)


def lying_stick(s: Solid) -> None:
    with s.turned(('x', 90, (8, 8, 8)), ('y', 22.5, (8, 8, 8)), move=(0, -6.946, 0)):
        stick(s)


def lying_flare(s: Solid) -> None:
    with s.turned(('x', -90, (8, 8, 8)), ('y', -22.5, (8, 8, 8)), move=(0, -6.82, 0)):
        flare(s, s.name == 'road_flare')


# Charges and field kit. The block models keep the axes and bearing surfaces of the Java shapes.

def _lamp(armed):
    return 'glow:#ff3227' if armed else 'plastic:#8b241d'


def c2(s: Solid, armed=False) -> None:
    def strip(p):
        marks.frame(p, 1, 1, p.w - 1, p.h - 1, .65)
        _stamp(p, 'C2', y=.42)
        marks.stripes(p, 1, p.h - 7, p.w - 1, p.h - 2, pitch=5)

    def backing(p):
        marks.frame(p, 1, 1, p.w - 1, p.h - 1)
        for x in (3, p.w - 7):
            marks.panel(p, x, 2, x + 4, p.h - 2, 'dark', up=-.09)
        marks.stripes(p, 3, p.h - 9, p.w - 3, p.h - 3, pitch=6)

    s.box((5.26, 2.18, 15.19), (10.74, 14.02, 16), 'rubber', on={'south': backing})
    s.box((5, 2.02, 14.95), (11, 14.18, 15.32), DARK)
    for x in (5.2, 8.08):
        s.box((x, 2.47, 14.08), (x + 2.72, 13.71, 15.03), 'vinyl:#67754b', on={'north': strip})
    for y in (3.02, 10.64):
        s.box((5.09, y, 13.98), (10.91, y + .86, 15.16), 'cloth:#39422e')
    # Loop over the two sleeves; the end sits in the red indicator housing.
    s.tube([(6.38, 12.08, 14.38), (6.38, 13.57, 13.83), (7.24, 14.16, 13.78),
            (9.87, 14.16, 13.78), (10.41, 13.61, 13.78), (10.41, 12.49, 13.78)], .22, GOLD)
    s.box((9.22, 11.51, 13.65), (10.87, 12.96, 14.56), 'iron')
    s.cyl('z', (10.04, 12.26), .5, 13.49, 13.71, _lamp(armed), lit=15 if armed else 0)


def c4(s: Solid, armed=False) -> None:
    def receiver(p):
        marks.bolts(p, inset=1.3, r=.77)
        marks.vent(p, 3, 3, p.w - 3, p.h - 3, pitch=2.2)

    for z in (5.02, 8.08):
        s.box((3.85, .24, z), (12.15, 3.23, z + 2.9), 'vinyl:#aaa996',
              on={face: lambda p: _stamp(p, 'C4', INK, size=1.5) for face in ('north', 'south')})
    for x in (4.46, 10.45):
        s.box((x, 0, 4.85), (x + 1.09, 3.44, 11.15), 'cloth:#445335', on={'up': _crimp})
        s.box((x - .12, 3.39, 8.6), (x + 1.21, 3.68, 9.74), 'steel', on={'up': _knurl})
    s.box((5.93, 3.13, 6.1), (10.07, 4.51, 9.9), BLACK, on={'up': receiver})
    s.box((6.16, 3.46, 5.89), (9.84, 4.27, 6.11), 'iron', on={'north': _knurl})
    s.cyl('y', (9.23, 6.9), .49, 4.49, 4.73, 'zinc')
    s.cyl('y', (9.23, 6.9), .36, 4.72, 4.98, _lamp(armed), lit=15 if armed else 0)
    s.cyl('y', (6.66, 9.19), .49, 4.46, 5.11, 'iron', on=_knurl)
    s.cyl('y', (6.66, 9.19), .16, 5.09, 8.13, 'zinc')
    s.cyl('y', (6.66, 9.19), .25, 8.09, 8.53, 'rubber')
    s.tube([(9.01, 4.03, 9.78), (9.37, 4.01, 10.59), (10.69, 3.84, 10.64), (11, 3.28, 10.5)], .18, RED)


def m57(s: Solid) -> None:
    def case(p):
        marks.bolts(p, 1.9, r=.91)
        marks.panel(p, 2, 4, p.w - 2, 13, 'olive', up=-.11)
        _stamp(p, 'M57', y=.27)
        marks.ribs(p, 4, 2, 'y', box=(1, 15, p.w - 1, p.h - 4))

    s.box((5.84, 1.97, 6.36), (10.16, 9.81, 9.86), OLIVE, on={'south': case, 'north': case})
    s.box((5.74, 1.75, 6.27), (10.26, 2.52, 9.96), DARK)
    s.box((5.66, 9.68, 6.12), (10.34, 10.67, 10.08), 'iron')
    s.cyl('y', (8, 8), 1.61, 10.56, 11.38, 'steel', on=_knurl)
    s.cyl('y', (8, 8), 1.1, 11.36, 12.22, 'rubber')
    s.cyl('x', (9.64, 6.17), .59, 5.38, 10.62, 'zinc')
    s.box((6, 3.12, 5.42), (10, 9.93, 6.27), DARK, on={'north': _crimp}, turn=('x', 17, (8, 9.61, 6.03)))
    s.tube([(6.22, 10.25, 8.15), (6.22, 12.51, 8.15), (7.07, 13.42, 8.15),
            (8.93, 13.42, 8.15), (9.78, 12.51, 8.15), (9.78, 10.25, 8.15)], .24, 'chrome')


def claymore(s: Solid) -> None:
    def front(p):
        _stamp(p, 'FRONT', y=.39)
        for y in (p.h * .61, p.h * .74):
            p.lay(IVORY, p.box(3, y, p.w - 3, y + 1) * (p.x % 5 > 1) * .71, of='paint')

    def end(p):
        marks.bolts(p, 1.5, r=.75)
        marks.seam(p, 0, p.h - 3, p.w, p.h - 3)

    # Curved shell: contiguous panels share the very same edge, including the convex top and bottom lips.
    xs = (2.11, 3.55, 5.3, 10.7, 12.45, 13.89)
    for lo, hi, offset, depth, material in ((3.55, 9.36, 0, 1.83, OLIVE), (3.28, 3.55, -.13, 2.09, DARK),
                                            (9.36, 9.69, -.13, 2.09, DARK)):
        zs = [6.07 + ((x - 8) / 5.67) ** 2 * 1.32 + offset for x in xs]
        for i, (x, r) in enumerate(zip(xs, xs[1:])):
            a, b = zs[i:i + 2]
            mark = front if i == 2 else end if i in (0, 4) else None
            s.quad([(r, hi, b), (r, lo, b), (x, lo, a), (x, hi, a)], material, on=mark if offset == 0 else None)
            s.quad([(x, hi, a + depth), (x, lo, a + depth), (r, lo, b + depth), (r, hi, b + depth)], material)
            if offset:
                s.quad([(x, hi, a), (x, hi, a + depth), (r, hi, b + depth), (r, hi, b)], material)
                s.quad([(x, lo, a + depth), (x, lo, a), (r, lo, b), (r, lo, b + depth)], material)
        for x, z, d in ((xs[0], zs[0], depth), (xs[-1], zs[-1] + depth, -depth)):
            s.quad([(x, hi, z), (x, lo, z), (x, lo, z + d), (x, hi, z + d)], material)

    s.box((5.49, 5.09, 8.12), (10.51, 8.09, 8.54), DARK, on={'south': end})
    for x in (4.11, 11.89):
        s.box((x - .51, 3.47, 8.31), (x + .51, 8.84, 8.97), DARK, on={'south': _crimp})
        s.cyl('y', (x, 7.75), .76, 9.51, 10.45, 'iron', on=_knurl)
        s.cyl('y', (x, 7.75), .59, 10.43, 10.63, 'zinc')
        s.box((x - .58, 2.89, 7.19), (x + .58, 3.69, 8.51), 'iron')
        s.cyl('x', (3.06, 7.81), .39, x - .7, x + .7, 'steel')
        for sign in (-1, 1):
            s.tube([(x, 3.26, 7.81), (x, 2.61, 7.81 + sign * .5),
                    (x + (x - 8) * .25, .189, 7.81 + sign * 2.04)], .33, 'steel')
    s.box((7.29, 9.51, 6.57), (8.71, 10.3, 7.56), DARK, on={'north': _knurl})


def _post(s: Solid, x, z, height) -> None:
    s.cyl('y', (x, z), .61, 0, height, DARK, r2=.53)
    s.cyl('y', (x, z), .68, height - .48, height + .12, 'steel', on=_knurl)
    s.cyl('y', (x, z), .72, 2.12, 3.08, 'zinc', on=_crimp)


def stake(s: Solid) -> None:
    _post(s, 8, 1.06 if s.name.endswith('neg') else 14.94, 4.82)


def wire(s: Solid) -> None:
    s.cyl('z', (8, 2.62), .21, 0, 16, 'zinc', shade=False)


def mount(s: Solid) -> None:
    _post(s, 9.81, 8, 4.21)
    s.tube([(9.81, 2.64, 8), (8.54, 2.64, 8), (8.26, 2.13, 8), (7.69, 2.13, 8),
            (7.42, 2.68, 8)], .21, 'chrome')


def tripwire(s: Solid) -> None:
    for side in (-1, 1):
        x = 8 + 3.02 * side
        with s.turned(('z', side * 17, (x, 7.8, 8))):
            s.cyl('y', (x, 8), .12, 1.74, 3.88, 'steel', r2=.62)
            s.cyl('y', (x, 8), .62, 3.88, 12.52, DARK)
            s.cyl('y', (x, 8), .81, 11.11, 12.77, 'zinc', on=_crimp)
    s.cyl('x', (7.65, 8), 1.67, 5.1, 10.9, 'zinc', 12, on=_crimp)
    for x in (5.02, 10.46):
        s.cyl('x', (7.65, 8), 2.26, x, x + .52, 'iron', 12, on=_knurl)
    s.tube([(6.2, 7.74, 9.56), (5.58, 8.91, 9.8), (5.27, 10.19, 9.12), (6.06, 11.63, 8)], .19, 'chrome')


def _glass(p: Paint, ruby=False) -> None:
    """Coated optics. Keep the rim dark, except for the reflected sky on the top left."""
    x, y = p.x / p.w * 2 - 1, p.y / p.h * 2 - 1
    r = np.hypot(x, y)
    glass = Tone('#240d1c', '#8f2039', '#eb4a57') if ruby else Tone('#07131b', '#1c474f', '#6fc9ce')
    p.fill(glass, .19 + .35 * (y + 1) + .1 * x, of='glass')
    p.lift(-.12 * (r > .67))
    p.lay('#f1f7ec', (np.hypot(x + .32, y + .34) < .22) | ((abs(x + y + .54) < .11) & (r < .73)), of='glass')


def _lens(s: Solid, x, y, front, back, radius, *, ruby=False) -> None:
    s.cyl('z', (x, y), radius, front, back, 'rubber', 12, on=_knurl)
    s.cyl('z', (x, y), radius * .82, front - .13, front + .11, 'steel', 12)
    s.cyl('z', (x, y), radius * .69, front - .18, front, 'glass', 12, cap=lambda p: _glass(p, ruby), detail=1.5)


def rangefinder(s: Solid) -> None:
    def grip(p):
        marks.bolts(p, 2)
        marks.ribs(p, pitch=3, width=1.6, box=(4, 2, p.w - 4, p.h - 2))

    s.box((3.46, 4.65, 4.41), (12.54, 9.58, 11.36), OLIVE, on={'east': grip, 'west': grip})
    s.box((4.14, 4.19, 4.84), (11.86, 9.94, 10.87), DARK)
    for z in (4.3, 10.27):
        s.box((3.31, 4.46, z), (12.69, 9.67, z + .9), BLACK)
    _lens(s, 5.92, 7.08, 2.51, 4.62, 2.35)
    _lens(s, 10.26, 7.08, 2.93, 4.62, 1.64, ruby=True)
    s.cyl('z', (5.92, 7.08), 2.16, 11.3, 12.61, 'iron', 12, on=_crimp)
    s.cyl('z', (5.92, 7.08), 1.73, 12.56, 13.7, 'rubber', 12, r2=2.11)
    s.cyl('z', (5.92, 7.08), 1.37, 13.69, 13.81, 'glass', 12, cap=_glass)
    s.box((8.86, 5.23, 11.27), (11.94, 8.68, 11.72), DARK,
          on={'south': lambda p: marks.vent(p, 2, 2, p.w - 2, p.h - 2, 2.5)})
    s.box((5.26, 9.92, 6.49), (10.44, 10.21, 8.88), BLACK)
    for x, material in ((6.54, 'zinc'), (9.15, RED)):
        s.cyl('y', (x, 7.68), .88, 10.19, 10.6, material, cap=_knurl)


def optiwand(s: Solid) -> None:
    def monitor(p):
        u, v = p.x / p.w, p.y / p.h
        p.fill(Tone('#0c281e', '#32aa66'), .65 - .33 * v, of='glass')
        p.lift(-.06 * p.every(2, 1, 'y'))
        marks.frame(p, 1, 1, p.w - 1, p.h - 1, .8)
        dx, dy = abs(u - .5), abs(v - .5)
        cross = ((dx < .02) & (dy < .21)) | ((dy < .03) & (dx < .17))
        corners = ((dx > .31) & (dy > .26)) & ((dx > .4) | (dy > .36))
        p.lay('#abffc1', cross | corners, of='glass')

    s.cyl('y', (8, 8.41), 1.36, 1.21, 7.34, 'rubber', on=_crimp)
    s.cyl('y', (8, 8.41), 1.51, .97, 1.71, 'iron')
    s.box((7.38, 5.41, 6.44), (8.62, 6.52, 7.63), RED)
    s.box((5.03, 6.85, 6.29), (10.97, 11.8, 9.43), BLACK, on={'north': marks.bolts, 'east': _knurl, 'west': _knurl})
    s.box((4.86, 6.69, 9.18), (11.14, 11.92, 9.78), 'iron', on={'south': lambda p: marks.bolts(p, 1.2)})
    s.box((5.48, 7.78, 9.75), (10.52, 11.35, 9.88), 'glass', on={'south': monitor}, lit=12, shade=False, detail=1.5)
    s.box((4.81, 11.69, 8.82), (11.19, 12.05, 10.74), 'rubber')
    for i in range(3):
        s.box((6.74 + i, 7.04, 9.76), (7.27 + i, 7.46, 9.93), 'zinc' if i < 2 else RED)
    # Tapered ferrule, steel shaft and an articulated black end. The little lens points away from the screen.
    s.cyl('z', (8, 9.14), .81, 4.64, 6.48, 'iron', r2=1.36, on=_crimp)
    s.cyl('z', (8, 9.14), .46, .09, 4.81, 'zinc')
    s.tube([(8, 9.14, .44), (8, 9.14, -.62), (8, 8.83, -1.41), (8, 8, -1.76),
            (8, 6.03, -1.76), (8, 5.26, -2.61)], .58, BLACK, sides=8)
    _lens(s, 8, 5.37, -3.75, -2.14, .79, ruby=True)


def held_c2(s: Solid) -> None:
    with s.turned(move=(0, 0, -6.8)):
        c2(s)


def held_c4(s: Solid) -> None:
    with s.turned(move=(0, 5, 0)):
        c4(s)


PLACED = {
    'c2_charge': c2, 'c2_charge_armed': lambda s: c2(s, armed=True),
    'c4_charge': c4, 'c4_charge_armed': lambda s: c4(s, armed=True),
    'claymore': claymore, 'tripwire_wire': wire, 'tripwire_stake_neg': stake, 'tripwire_stake_pos': stake,
    'tripwire_mount': mount, **{name: lying_stick for name in TUBES},
    'road_flare': lying_flare, 'road_flare_spent': lying_flare,
}
