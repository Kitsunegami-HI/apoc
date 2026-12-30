"""The special infected (apoc-mobs, M4a): what each kind wears and is made of, and what grows on it.

A kind is a 64x64 body as the common infected have (``infected``), painted in its own skin and clothes, and a growth: a
model of its own over the body (``partmodel``), with the same parts by the same names, so the body's animations carry it.
What it can do shows from afar by colour, in the dark too: amber goes off, green is acid, red is fire, cyan calls others,
magenta strikes with its voice. Violet is the core, which all of them have.

``export`` writes, for every kind in ``SHIPPED``, the body's four sheets (``<id>.png``, ``_glow``, ``_glow_flash``,
``_outer``), the growth's two (``<id>_growth.png``, ``<id>_growth_glow.png``), and the growths' shapes as Java
(``Growths.java``).
"""
from __future__ import annotations

import math
from dataclasses import dataclass
from typing import Callable

from . import infected, iso
from . import palette as P
from .infected import Look, whiten
from .palette import Ramp, ramp
from .partmodel import BOTTOM, TOP, Lit, Model, Texel, euler
from .partmodel import Part as Bone
from .px import Canvas, h01, mix
from .skin import BODY, HEAD, LEFT_ARM, LEFT_LEG, RIGHT_ARM, RIGHT_LEG, Cube, Part

# --- Colours: what each kind has in it ------------------------------------------------------------------------------------

AMBER = ramp('amber', '#4a2606', '#7d430a', '#b86a10', '#e79a1e', '#ffc648', '#ffe58e', '#fff8dc')
ACID = ramp('acid', '#16300c', '#2a5414', '#46821c', '#6bb52a', '#97dd47', '#c6f57e', '#eeffc8')
EMBER = ramp('ember', '#3a0d05', '#6e1b08', '#ac300c', '#e2541a', '#ff8a35', '#ffbf66', '#ffeab8')
VOICE = ramp('voice', '#0c2e3a', '#145060', '#1f7f92', '#35b1c0', '#6fdce0', '#b0f6f2', '#ecfffd')
WRATH = ramp('wrath', '#2e0a2a', '#571049', '#8f1b70', '#cc2f94', '#f15fb4', '#ffa6d6', '#ffe9f5')
CHAR = ramp('char', '#0b0a0a', '#131110', '#1c1918', '#272220', '#332c29', '#403733', '#4e433e', '#5e514a')
YELLOW = ramp('hard_hat', '#3c2a08', '#5f430c', '#8a6413', '#b5861d', '#d3a531', '#e6c057', '#f2d98a')
FIRECOAT = ramp('firecoat', '#13120f', '#1f1d18', '#2e2a22', '#40392d', '#54493a', '#6a5c49', '#83735c')
HELMET = ramp('fire_helmet', '#1e0b08', '#34110c', '#521a12', '#74261a', '#943526', '#ad4b38', '#c46954')
DRAB = ramp('drab', '#14160f', '#1f2218', '#2d3123', '#3e4330', '#50563e', '#636a4d', '#7a8161')
HELM = ramp('helm', '#171a18', '#232825', '#323934', '#444c46', '#586159', '#6f786f', '#8a9389')
WEBBING = ramp('webbing', '#1c1a12', '#2c2a1d', '#403d2b', '#55513a', '#6b664a', '#827c5c', '#9a9473')


# --- Painters of growths --------------------------------------------------------------------------------------------------

def lump(of: Ramp, base: int, tag: str, vein: Ramp | None = None, veined: float = 0.12, rough: float = 0.35):
    """Something knobbly, lit from above; ``vein`` shows through here and there, glowing."""
    def paint(t: Texel):
        n = h01(tag, t.face, t.i, t.j)
        if vein and h01(tag, 'vein', t.face, t.i, t.j) < veined and t.face != BOTTOM:
            c = vein[3 + int(h01(tag, 'lit', t.face, t.i, t.j) * 3)]
            return Lit(c, c)
        i = base + (2 if t.face == TOP else -2 if t.face == BOTTOM else 1 if t.j < t.h * 0.3 else -1 if t.j > t.h * 0.75 else 0)
        return of[i + (1 if n > 1 - rough / 2 else -1 if n < rough / 2 else 0)]
    return paint


def gem(of: Ramp, low: int = 2, lit: bool = False):
    """A crystal: facets by side, brighter at its tip. ``lit``: it glows."""
    def paint(t: Texel):
        end = 1 if t.j == 0 else -1 if t.j == t.h - 1 and t.h > 1 else 0
        i = {TOP: low + 3, BOTTOM: low - 1, 'WEST': low + 1 + end, 'EAST': low + end, 'SOUTH': low + end,
             'NORTH': low + 2 + end + (t.i == 0)}[t.face]
        return Lit(of[i], of[i]) if lit else of[i]
    return paint


def sac(skin: Ramp, of: Ramp, tag: str):
    """A sac of skin stretched thin: dull at its edges, what is in it shining through the middle, a bright spot off centre."""
    def paint(t: Texel):
        n, edge = h01(tag, t.face, t.i, t.j), min(t.i, t.j, t.w - 1 - t.i, t.h - 1 - t.j)
        sky = t.face == TOP
        if t.face == BOTTOM:
            return of[1]
        if t.w <= 2 or t.h <= 2:
            c = of[3 + sky + (n > 0.5)]
            return Lit(c, c)
        if edge == 0:
            return mix(skin[3 + sky], of[1], 0.45 + n * 0.4)
        c = of[6] if t.i == 1 + (t.w > 4) and t.j == 1 + (t.h > 4) else of[min(5, 2 + edge + (n > 0.6) + sky)]
        return Lit(c, c)
    return paint


def flat(c, lit: bool = False):
    return lambda t: Lit(c, c) if lit else c


# --- Shapes: written as one faces the kind: x to its left (one's right), y up, z out towards one ------------------------------

class Growth:
    """A growth being put together: the body's bones, and boxes on them."""

    def __init__(self):
        self.model = Model()
        g = self.model.group
        body = g('body', (0, 12, 0))
        self.bones: dict[str, Bone] = {
            'body': body, 'head': g('head', (0, 24, 0), body), 'right_arm': g('right_arm', (-5, 22, 0), body),
            'left_arm': g('left_arm', (5, 22, 0), body), 'right_leg': g('right_leg', (-1.9, 12, 0)), 'left_leg': g('left_leg', (1.9, 12, 0))}

    def bone(self, name: str, on: str, at) -> None:
        """A part of its own on another, about ``at``, for the game to move: a sac that swells, a rank of pipes that lights."""
        self.bones[name] = self.model.group(name, (at[0], at[1], -at[2]), self.bones[on])

    def box(self, on: str, size, at, paint, turns=()) -> None:
        """A box of ``size`` with its least corner ``at``; ``turns``: ('x' or 'z', pivot, degrees), one after another."""
        w, h, d = size
        if not turns:
            self.model.box(self.bones[on], (at[0], at[0] + w), (at[1], at[1] + h), (-at[2] - d, -at[2]), paint)
            return

        def turned(p, vector=False):
            for axis, pivot, deg in turns:
                p = (iso.rot_x if axis == 'x' else iso.rot_z)(p, (0, 0, 0) if vector else pivot, deg)
            return p
        c = turned((at[0] + w / 2, at[1] + h / 2, at[2] + d / 2))
        axes = [turned(v, True) for v in ((1, 0, 0), (0, -1, 0), (0, 0, -1))]
        rot = euler(*((x, -y, -z) for x, y, z in axes))
        self.model.turned(self.bones[on], (c[0], c[1], -c[2]), size, rot, paint)

    def sac(self, on: str, edge: int, at, skin: Ramp = P.ASH, of: Ramp = AMBER) -> None:
        """A sac as wide as it is high and deep, which swells."""
        name = f'sac_{sum(b.startswith("sac_") for b in self.bones) + 1}'
        self.bone(name, on, tuple(v + edge / 2 for v in at))
        self.box(name, (edge,) * 3, at, sac(skin, of, f'{on}{at}'))


# --- Bodies ----------------------------------------------------------------------------------------------------------------

A = infected.LOOKS[0]


def look(skin: Ramp) -> Look:
    return Look('', '', skin, 1, 1)


def recolour(c: Canvas, src: Ramp, dst: Ramp) -> Canvas:
    """Every texel of one ramp in another's shade of the same step."""
    to = {src[i]: dst[i] for i in range(len(src))}
    out = Canvas(c.w, c.h)
    for y in range(c.h):
        for x in range(c.w):
            if c.opaque(x, y):
                out.put(x, y, to.get(c.get(x, y), c.get(x, y)))
    return out


def shine(glow: Canvas, cube, colour: Ramp, spots) -> None:
    """Lit texels on the front of ``cube``: (x, y, step of the ramp)."""
    p = Part(glow, cube)
    for x, y, i in spots:
        p.front(x, y, colour[i])


@dataclass(frozen=True)
class Kind:
    id: str
    draw: Callable[[], tuple[Canvas, Canvas, Growth]]      # the body, its glow, what grows on it
    size: int = 64                                         # the growth's sheet


# --- Those that go off: amber -------------------------------------------------------------------------------------------------

def lunger():
    """Thin and fast, in a courier's hoodie; sacs on its chest, its back and one shoulder."""
    glow = infected.glow(A)
    shine(glow, BODY, AMBER, [(1, 3, 3), (2, 5, 3), (6, 4, 3), (5, 8, 3), (2, 9, 3), (6, 9, 3), (1, 7, 3)])
    for arm in (RIGHT_ARM, LEFT_ARM):
        shine(glow, arm, AMBER, [(1 + y % 2, y, 2) for y in (6, 7, 8, 9)])
    g = Growth()
    g.sac('body', 4, (-3.6, 14, 1.4))
    g.sac('body', 4, (0.4, 16.4, 1.4))
    g.sac('body', 3, (-1.6, 19.4, 1.6))
    g.sac('body', 5, (-3, 17, -4.4))
    g.sac('body', 4, (1, 14.4, -4))
    g.sac('body', 3, (1.4, 20.2, -4))
    g.sac('right_arm', 3, (-9, 19.6, -1.5))
    return infected.runner(look(P.ASH)), glow, g


def bloater():
    """A belly like a barrel, a great sac in the middle of it."""
    g = Growth()
    g.bone('swell', 'body', (0, 16, 2))
    g.box('swell', (14, 12, 12), (-7, 10.5, -4), lump(P.ASH_WARM, 4, 'belly', AMBER, 0.10))
    g.box('body', (10, 4, 9), (-5, 21.5, -3.5), lump(P.LINEN, 3, 'chest', AMBER, 0.05))
    g.box('swell', (8, 7, 1), (-4, 12.5, 7.4), sac(P.ASH_WARM, AMBER, 'navel'))
    for edge, at in ((3, (-6.6, 18.4, 5.7)), (3, (4.4, 19, 5.7)), (3, (6.2, 13, 1)), (3, (-8.6, 13, -1))):
        g.sac('body', edge, at, P.ASH_WARM)
    return recolour(infected.shambler(look(P.ASH_WARM)), P.WORK, P.LINEN), infected.glow(A), g


def festerer():
    """Bent under a hump of sacs, which hardly show from in front."""
    g = Growth()
    g.box('body', (9, 10, 6), (-4.5, 14.5, -7.6), lump(P.ASH, 3, 'hump', AMBER, 0.10))
    for edge, at in ((6, (-4.6, 22.4, -7)), (4, (1.4, 21, -8.4)), (4, (-2, 15, -9.4)), (3, (2.6, 15.6, -8.6)), (3, (-5.4, 18, -7))):
        g.sac('body', edge, at)
    g.sac('head', 3, (0.6, 30, -5.6))
    return recolour(infected.shambler(look(P.ASH)), P.WORK, P.TEAL), infected.glow(A), g


# --- The ones that spit: acid green, fire red ---------------------------------------------------------------------------------

def spitter():
    """A great green sac at its throat, cheeks full of the same, more of it on its back."""
    glow = infected.glow(A)
    shine(glow, HEAD, ACID, [(x, 6, 4) for x in range(2, 6)] + [(2, 7, 5), (3, 7, 5), (4, 7, 5)])
    shine(glow, BODY, ACID, [(x, y, 3) for x, y in ((3, 2), (3, 3), (4, 4), (4, 5), (5, 6), (2, 4))])
    g = Growth()
    g.bone('throat', 'body', (0, 21.9, 1))
    g.box('throat', (9, 7, 7), (-4.5, 18.4, 0.6), sac(P.ASH_WARM, ACID, 'throat'))
    g.box('head', (3, 4, 4), (-6.6, 24, -1), sac(P.ASH_WARM, ACID, 'cheek r'))
    g.box('head', (3, 4, 4), (3.6, 24, -1), sac(P.ASH_WARM, ACID, 'cheek l'))
    g.box('head', (1, 4, 1), (-1.5, 21, 4.2), flat(ACID[5], True))
    g.box('head', (1, 6, 1), (0.8, 19, 4.2), flat(ACID[4], True))
    g.box('body', (6, 8, 4), (-3, 13, -5.6), sac(P.OLIVE, ACID, 'back'))
    return recolour(infected.shambler(look(P.ASH_WARM)), P.WORK, P.OLIVE), glow, g


def ribs(t: Texel):
    """Charred ribs with the fire between them, hottest in the middle."""
    if t.face not in ('NORTH', 'WEST', 'EAST') or t.j % 2 == 0:
        return CHAR[4 if t.j % 2 == 0 else 1]
    c = EMBER[5 - int(abs(2.5 - t.i)) if t.face == 'NORTH' else 3]
    return Lit(c, c)


def scorcher():
    """A burnt fireman: the fire in his chest shows between the ribs, two flues smoke on his back."""
    body = recolour(recolour(infected.shambler(look(CHAR)), P.WORK, FIRECOAT), P.CALCITE, YELLOW)
    glow = infected.glow(A)
    shine(glow, HEAD, EMBER, [(x, 6, 5) for x in range(2, 6)] + [(3, 7, 4), (4, 7, 4), (2, 4, 4), (5, 4, 4)])
    for arm in (RIGHT_ARM, LEFT_ARM):
        shine(glow, arm, EMBER, [(1, 8, 3), (2, 9, 3), (1, 10, 3), (2, 11, 3)])
    g = Growth()
    g.box('body', (6, 8, 1), (-3, 15, 1.3), ribs)
    g.box('head', (10, 3, 10), (-5, 30.6, -5), lump(HELMET, 4, 'crown', rough=0.2))
    g.box('head', (12, 1, 14), (-6, 30, -8), lump(HELMET, 3, 'brim', rough=0.15))
    g.box('head', (2, 2, 11), (-1, 33.4, -5.4), lump(HELMET, 5, 'ridge', rough=0.1))
    g.box('head', (4, 3, 1), (-2, 31, 5), gem(YELLOW, 3))
    for x in (-4.4, 1.4):
        tilt = [('x', (0, 16, -4), -16)]
        g.box('body', (3, 13, 3), (x, 16, -5.6), lump(CHAR, 3, f'flue {x}', EMBER, 0.12), tilt)
        g.box('body', (3, 1, 3), (x, 29, -5.6), flat(EMBER[5], True), tilt)
    return body, glow, g


# --- Those with a voice: cyan calls, magenta strikes ----------------------------------------------------------------------------

def torn_throat(c: Canvas, glow: Canvas, voice: Ramp, down: int) -> None:
    """The mouth torn open, and the throat below it ``down`` rows into the chest, the voice's light at the bottom of it."""
    h, b = Part(c, HEAD), Part(c, BODY)
    for x in range(1, 7):
        h.front(x, 5, P.LINEN[4] if x % 2 else P.FISSURE[1])
        for y in (6, 7):
            h.front(x, y, P.FISSURE[0])
    for x in range(2, 6):
        for y in range(down):
            b.front(x, y, P.LINEN[3] if x in (2, 5) and y % 2 else P.FISSURE[0 if x in (3, 4) else 1])
    shine(glow, BODY, voice, [(x, y, 5 - y // 2) for x in (3, 4) for y in range(down - 1)])
    shine(glow, HEAD, voice, [(x, 6 + r, 4 + r) for x in range(2, 6) for r in (0, 1)])


def pipes(g: Growth, voice: Ramp, heights, step: float, width: int, back: float, foot: float = 20) -> None:
    """Organ pipes of crystal in a fan behind the head, in three ranks from foot to tip, for the light to climb."""
    for rank in (1, 2, 3):
        g.bone(f'rank_{rank}', 'body', (0, 18, -4))
    middle = (len(heights) - 1) / 2
    for i, h in enumerate(heights):
        fan = [('z', (0, 18, -4), (i - middle) * -step), ('x', (0, 18, -4), back)]
        third = h // 3
        for rank, (at, high) in enumerate(((0, third), (third, third), (2 * third, h - 2 * third)), 1):
            g.box(f'rank_{rank}', (width, high, width), (-width / 2, foot + at, -4 - width / 2), gem(voice, rank, True), fan)


def screamer():
    """Its throat torn open to the chest, and a fan of crystal pipes behind its head, taller than it is."""
    c, glow = recolour(infected.shambler(look(P.ASH_BLUE)), P.WORK, P.LINEN), infected.glow(A)
    torn_throat(c, glow, VOICE, 8)
    g = Growth()
    pipes(g, VOICE, (12, 17, 21, 23, 21, 17, 12), 17, 2, -10)
    jaw(g, P.ASH_BLUE, VOICE)
    return c, glow, g


def jaw(g: Growth, skin: Ramp, voice: Ramp) -> None:
    """The lower jaw, hanging on the breast with its teeth up, and the light in the throat."""
    g.box('body', (8, 2, 7), (-4, 19.6, -1.2), lump(skin, 4, 'jaw'))
    g.box('body', (8, 1, 1), (-4, 21.6, 4.8), flat(P.LINEN[5]))
    g.box('body', (1, 1, 5), (-4, 21.6, 0), flat(P.LINEN[4]))
    g.box('body', (1, 1, 5), (3, 21.6, 0), flat(P.LINEN[4]))
    g.box('body', (4, 6, 1), (-2, 13.6, 1.5), gem(voice, 2, True))


def resonator():
    """The screamer gone further: the pipes few, thick and far taller, magenta;
    crystal over its eyes and through its shoulders, the throat open to the belt."""
    c, glow = recolour(infected.shambler(look(P.ASH_BLUE)), P.WORK, P.CHARCOAL), infected.glow(A)
    torn_throat(c, glow, WRATH, 11)
    g = Growth()
    pipes(g, WRATH, (15, 21, 27, 21, 15), 27, 3, -4)
    jaw(g, P.ASH_BLUE, WRATH)
    g.box('head', (8, 2, 1), (-4, 26.6, 3.7), gem(WRATH, 1))                           # blind: crystal over the eyes
    for x, h, a in ((-3.2, 4, 24), (0.4, 5, 4), (3.4, 4, -26)):                          # a jagged crown on the brow
        g.box('head', (2, h, 2), (x - 1, 31.5, 0.5), gem(WRATH, 2), [('z', (x, 31.5, 0), a)])
    for on, x, a in (('right_arm', -7.6, 34), ('left_arm', 5.6, -34)):                   # and points through the shoulders
        g.box(on, (2, 6, 2), (x, 23, -1), gem(WRATH, 1), [('z', (x + 1, 23, 0), a)])
        g.box(on, (1, 4, 1), (x + 0.5, 20, 1), gem(WRATH, 2), [('z', (x + 1, 20, 0), a * 1.8)])
    return c, glow, g


# --- The one that breaks walls ----------------------------------------------------------------------------------------------------

def breaker():
    """A demolition man in a yellow hard hat, his right arm grown into a lump of concrete and crystal."""
    hard = P.TUFF
    g = Growth()
    g.box('head', (9, 3, 9), (-4.5, 30.6, -4.5), lump(YELLOW, 4, 'hat', rough=0.2))
    g.box('head', (9, 1, 3), (-4.5, 30.2, 4.2), lump(YELLOW, 3, 'peak', rough=0.1))
    g.box('head', (2, 1, 9), (-1, 33.4, -4.5), lump(YELLOW, 5, 'rib', rough=0.1))
    g.box('body', (14, 8, 8), (-7.6, 19, -5), lump(P.WORK, 3, 'shoulders', P.CRYSTAL, 0.06))
    g.box('right_arm', (7, 7, 7), (-12, 17, -3.5), lump(hard, 3, 'upper', P.CRYSTAL, 0.10))
    g.box('right_arm', (9, 12, 9), (-13.4, 6, -4.5), lump(hard, 4, 'fist', P.CRYSTAL, 0.14))
    g.box('right_arm', (10, 4, 10), (-13.9, 5, -5), lump(P.IRON, 4, 'knuckles', P.CRYSTAL, 0.10))
    g.box('right_arm', (2, 4, 2), (-13.5, 17, -4), gem(P.CRYSTAL))
    g.box('right_arm', (2, 3, 2), (-14, 13, 2), gem(P.CRYSTAL))
    g.box('left_arm', (5, 6, 5), (4.6, 17, -2.5), lump(P.WORK, 3, 'sleeve'))
    return recolour(infected.shambler(look(P.ASH)), P.CALCITE, YELLOW), infected.glow(A), g


# --- The one with a gun --------------------------------------------------------------------------------------------------------------

def pouch(t: Texel):
    """A magazine pouch: its flap over the upper third, a seam under it."""
    if t.face != 'NORTH':
        return WEBBING[2 if t.face == 'DOWN' else 3]
    return WEBBING[1] if t.j == 2 else WEBBING[5 if t.j < 2 else 3 + (t.i % 2 == 0 and t.j == 3)]


def gunner():
    """What is left of a soldier: helmet and plate carrier still on, and his right hand grown fast to the grip of his gun."""
    body = recolour(recolour(infected.shambler(look(P.ASH)), P.WORK, DRAB), P.CALCITE, WEBBING)
    glow = infected.glow(A)
    shine(glow, RIGHT_ARM, P.CRYSTAL, [(1 + y % 2, y, 3) for y in (5, 6, 7, 8, 9)])
    shine(glow, BODY, P.CRYSTAL, [(0, 1, 3), (1, 2, 3)])
    g = Growth()
    shell = lambda tag, base=4: lump(HELM, base, tag, rough=0.22)
    g.box('head', (9, 2, 9), (-4.5, 30.6, -4.6), shell('shell'))
    g.box('head', (7, 1, 7), (-3.5, 32.6, -3.7), shell('crown', 5))
    g.box('head', (9, 1, 1), (-4.5, 30.8, 4.2), shell('rim', 3))
    g.box('head', (9, 1, 6), (-4.5, 29.6, -4.6), shell('side'))
    g.box('head', (9, 2, 5), (-4.5, 27.6, -4.6), shell('nape', 3))                                   # over the ears and the nape
    g.box('head', (3, 2, 1), (-1.5, 31.8, 4), flat(HELM[1]))                                        # where the night sight went
    for size, at, deg in (((2, 4, 2), (1.6, 31.4, -3.4), -20), ((1, 3, 1), (3.2, 31.4, -1.2), -34), ((1, 3, 1), (0.6, 32, -4.6), 8)):
        g.box('head', size, at, gem(P.CRYSTAL), [('z', (at[0] + size[0] / 2, at[1], at[2]), deg)])     # what came out through it
    g.box('body', (9, 9, 1), (-4.5, 13.6, 1.8), lump(WEBBING, 2, 'plate', rough=0.3))
    g.box('body', (6, 1, 1), (-3, 22.6, 1.8), lump(WEBBING, 3, 'collar', rough=0.1))
    g.box('body', (9, 10, 1), (-4.5, 13.2, -2.9), lump(WEBBING, 2, 'back plate', rough=0.3))
    for x in (-4.5, 2.5):                                                                          # straps
        g.box('body', (2, 1, 6), (x, 23.4, -3), lump(WEBBING, 3, f'strap {x}', rough=0.1))
    for x in (-4.4, -1.3):                                                                         # the third pouch is torn off
        g.box('body', (3, 4, 2), (x, 13.8, 2.4), pouch)
    for size, at, deg in (((2, 4, 1), (1, 18.6, 2.3), -14), ((1, 3, 1), (3, 17.6, 2.3), -30), ((1, 2, 1), (0.4, 17.4, 2.4), 24)):
        g.box('body', size, at, gem(P.CRYSTAL), [('z', (at[0] + size[0] / 2, at[1], at[2]), deg)])     # shot through here
    g.box('right_arm', (5, 5, 5), (-8.5, 12.2, -2.5), lump(P.ASH_BLUE, 3, 'grip', P.CRYSTAL, 0.16))      # hand and grip are one
    g.box('right_arm', (3, 4, 3), (-9.6, 13.4, -1.6), lump(P.ASH_BLUE, 4, 'wrist', P.CRYSTAL, 0.12))
    g.box('right_arm', (1, 4, 1), (-9.4, 16.2, 0.2), gem(P.CRYSTAL), [('z', (-9, 16.4, 1), 26)])
    g.box('right_arm', (1, 3, 1), (-5.4, 16, 1.8), gem(P.CRYSTAL), [('z', (-5, 16, 2), -18)])
    g.box('left_arm', (5, 3, 5), (3.5, 20, -2.5), lump(DRAB, 3, 'pad', rough=0.3))
    return body, glow, g


KINDS = (Kind('lunger', lunger), Kind('bloater', bloater, 128), Kind('festerer', festerer), Kind('spitter', spitter), Kind('scorcher', scorcher, 128),
         Kind('screamer', screamer, 128), Kind('resonator', resonator, 128), Kind('breaker', breaker, 128),
         Kind('gunner', gunner))
SHIPPED = tuple(k.id for k in KINDS)


# --- Strains: what a land makes of the common ones ------------------------------------------------------------------------------------
# A strain repaints the shambler and the runner alike; what grows on it is one growth for both.

FROST = ramp('frost', '#26313f', '#3b4d62', '#587189', '#7d9ab0', '#a3bfd0', '#c6dbe6', '#e3f0f6', '#f8fdff')
FROSTED = ramp('frosted', '#1d222b', '#2d3642', '#414e5c', '#5a6a79', '#768896', '#97a8b3', '#bccad2')
DRY = ramp('dry', '#2a1f16', '#41301f', '#5a432b', '#74583a', '#8d6e4b', '#a5855f', '#bb9c76', '#cfb492')
RAGS = ramp('rags', '#2c2118', '#43341f', '#5f4b2d', '#7c653f', '#988055', '#b39a6e', '#cbb58c')
ROT = ramp('rot', '#171a14', '#262b20', '#383f2e', '#4d553e', '#646c50', '#7c8465', '#969d7e', '#b1b69a')
CAP = ramp('cap', '#2b1a14', '#452a1f', '#63402f', '#845a42', '#a67a5b', '#c79f7c', '#e2c6a5')
LIMBS = (HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG)
WORN = {'shambler': (infected.shambler, P.WORK), 'runner': (infected.runner, P.CHARCOAL)}
"""The common ones, by id: who paints it, and its main cloth."""


def face(cube, p: Part, s: int) -> bool:
    """Whether a strip column is on the face, which stays readable: the eyes, the mouth, the core."""
    return cube is HEAD and p.face_of(s)[0] == 'front'


def frozen(of: str) -> tuple[Canvas, Canvas]:
    """Frost-blue, its clothes stiff and pale, snow on whatever faces up and rime below it."""
    paint, cloth = WORN[of]
    c = recolour(recolour(paint(look(FROST)), cloth, FROSTED), P.DENIM, FROSTED)
    for cube in LIMBS[:4]:
        p = Part(c, cube)
        for x in range(cube.w):
            for z in range(cube.d):
                p.top(x, z, FROST[7 if h01('snow', cube.name, x, z) < 0.7 else 6])
        for s, y in ((s, y) for s in range(p.strip_w) for y in range(3)):
            if h01('rime', cube.name, s, y) < (0.85, 0.4, 0.15)[y] and not (face(cube, p, s) and y > 0):
                p.strip(s, y, FROST[6])
    return c, infected.glow(A)


def frozen_growth() -> Growth:
    """Icicles under the arms, the chin and the hem, ice through one shoulder."""
    g = Growth()

    def icicle(on, x, y, z, h):
        g.box(on, (1, h, 1), (x, y - h, z), gem(FROST, 4))
    for x, y, z, h in ((-7.6, 16, 2, 4), (-6, 16, 2, 3), (-8, 17, 0, 5)):
        icicle('right_arm', x, y, z, h)
    for x, y, z, h in ((4.6, 16, 2, 5), (6.4, 15, 2, 3), (7.2, 17, -1, 4)):
        icicle('left_arm', x, y, z, h)
    for x, h in ((-2, 2), (1, 3)):
        icicle('head', x, 24.4, 3.6, h)
    for x, z, h in ((-3.6, 1.7, 3), (-1, 1.9, 2), (2.4, 1.7, 4), (-2.6, -2.8, 3), (1.6, -2.9, 2)):
        icicle('body', x, 13, z, h)
    g.box('left_arm', (3, 5, 3), (4.4, 21.5, -1.5), gem(FROST, 4), [('z', (5, 22, 0), -24)])
    g.box('head', (2, 3, 2), (-2, 31.6, -2), gem(FROST, 4))
    return g


def charred(of: str) -> tuple[Canvas, Canvas]:
    """Burnt black through clothes and all, embers still going in the cracks."""
    paint, cloth = WORN[of]
    c, glow = recolour(recolour(paint(look(CHAR)), cloth, CHAR), P.DENIM, CHAR), infected.glow(A)
    for cube in LIMBS:
        p, lit = Part(c, cube), Part(glow, cube)
        for s in range(p.strip_w):
            y = int(h01('ember', cube.name, of, s) * cube.h)
            for k in range(3):
                at = (y + k) % cube.h
                if h01('ember', cube.name, of, s, k) < 0.55 and not (face(cube, p, s) and at < 4):
                    p.strip(s, at, EMBER[2])
                    lit.strip(s, at, EMBER[3 if h01('hot', cube.name, s, k) < 0.4 else 2])
    shine(glow, HEAD, EMBER, [(2, 4, 4), (5, 4, 4)])
    return c, glow


def rotten(of: str) -> tuple[Canvas, Canvas]:
    """Green with it, moss on the shoulders and in patches down the clothes, which have gone the brown of wet bark."""
    paint, cloth = WORN[of]
    c = recolour(paint(look(ROT)), cloth, P.WOOD)
    for cube in (HEAD, BODY, RIGHT_ARM, LEFT_ARM, LEFT_LEG):
        p = Part(c, cube)
        for x in range(cube.w):
            for z in range(cube.d):
                if h01('moss', cube.name, x, z) < 0.6:
                    p.top(x, z, P.OLIVE[3 + int(h01('moss 2', x, z) * 3)])
        for s in range(p.strip_w):
            for y in range(cube.h):
                if h01('patch', cube.name, of, s // 2, y // 2) < 0.22 and not face(cube, p, s):
                    p.strip(s, y, P.OLIVE[2 + int(h01('patch 2', s, y) * 3)])
    return c, infected.glow(A)


def rotten_growth() -> Growth:
    """Bracket mushrooms on its head and shoulders, dead twigs grown out of its back."""
    g = Growth()
    for on, x, y, z in (('right_arm', -7.6, 24, -1), ('head', 1, 31.8, -2), ('head', -3.4, 31.8, 0), ('left_arm', 5, 24, -2)):
        g.box(on, (1, 2, 1), (x + 1, y, z + 1), flat(P.LINEN[4]))
        g.box(on, (3, 1, 3), (x, y + 2, z), lump(CAP, 4, f'cap {x}', rough=0.3))
    for x, y, z, h, lean in ((-4, 22, -3, 9, 28), (-7, 27, -3, 5, 62), (4, 21, -3, 8, -34), (0, 21, -3.4, 8, 8)):
        g.box('body', (1, h, 1), (x, y, z), lump(P.WOOD, 3, f'twig {x}', rough=0.4), [('z', (x, y, z), lean)])
    return g


def dried(of: str) -> tuple[Canvas, Canvas]:
    """Baked: skin like leather drawn over the ribs, cracked all over, the clothes bleached to rags."""
    paint, cloth = WORN[of]
    c = recolour(paint(look(DRY)), cloth, RAGS)
    chest = Part(c, BODY)
    for y in range(2, 9):
        for x in range(1, 7):
            chest.front(x, y, DRY[2] if y % 2 else DRY[5])
    for cube in LIMBS:
        p = Part(c, cube)
        for s in range(p.strip_w):
            for y in range(cube.h):
                if h01('crack', cube.name, s, y) < 0.09 and not face(cube, p, s):
                    p.strip(s, y, DRY[1])
    return c, infected.glow(A)


@dataclass(frozen=True)
class Strain:
    id: str
    draw: Callable[[str], tuple[Canvas, Canvas]]      # the body and its glow, of the common one named
    growth: Callable[[], Growth] | None = None


STRAINS = (Strain('frozen', frozen, frozen_growth), Strain('charred', charred), Strain('rotten', rotten, rotten_growth), Strain('dried', dried))


# --- What they spit, and what is left of it on the ground -------------------------------------------------------------------------

def gob() -> Canvas:
    """A lump of acid, six texels to a side: lit through, with darker drops running in it."""
    c = Canvas(32, 16)
    p = Part(c, Cube('gob', 0, 0, 6, 6, 6))

    def tex(face, x, y):
        n = h01('gob', face, x, y)
        return ACID[min(6, 3 + min(x, y, 5 - x, 5 - y) + (n > 0.7) - (n < 0.15))]
    for y in range(6):
        for x in range(6):
            for face in ('front', 'back', 'left', 'right', 'top', 'bottom'):
                getattr(p, face)(x, y, tex(face, x, y))
    return c


def puddle(size: int, tag: str, edge: float, texel) -> Canvas:
    """A blot ``size`` texels across with a ragged rim, painted by ``texel(depth from the rim 0-1, noise, x, y)``."""
    c, middle = Canvas(size, size), size / 2
    for y in range(size):
        for x in range(size):
            dx, dy = x + 0.5 - middle, y + 0.5 - middle
            around = math.atan2(dy, dx)
            rim = middle - 1 - edge * (0.5 + 0.28 * math.sin(3 * around + 1) + 0.22 * math.sin(7 * around + 2.3)) - h01(tag, 'rim', int(around * 8)) * 1.6
            deep = 1 - math.hypot(dx, dy) / rim
            if deep > 0:
                c.put(x, y, texel(deep, h01(tag, x, y), x, y))
    return c


def acid_puddle() -> Canvas:
    """Sixteen texels to a block, a block and a half to every side: a dark rim, bright inside, with bubbles."""
    bubbles = [(int(8 + h01('bx', i) * 32), int(8 + h01('by', i) * 32)) for i in range(11)]

    def texel(deep, n, x, y):
        for bx, by in bubbles:
            if (x, y) == (bx, by):
                return ACID[6]
            if abs(x - bx) + abs(y - by) == 1:
                return ACID[5]
        i = 1 if deep < 0.07 else 2 if deep < 0.16 else 3 if deep < 0.42 else 4
        return (*ACID[i + (n > 0.88) - (n < 0.1)][:3], 235 if deep > 0.07 else 210)
    return puddle(48, 'acid', 5, texel)


def scorched() -> Canvas:
    """A block to every side: burnt ground, embers in it."""
    def texel(deep, n, x, y):
        if n > 0.86 and deep > 0.12:
            return EMBER[3 + (n > 0.95)]
        return (*CHAR[1 + int(n * 3)][:3], 120 if deep < 0.12 else 225)
    return puddle(32, 'fire', 4, texel)


# --- Into the mod ----------------------------------------------------------------------------------------------------------------

JAVA = '''package dev.apoc.mobs.client;

import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * What grows on the special infected and on some strains, over the body ({@link InfectedModel}), whose parts it names so that they carry it
 * ({@link GrowthLayer}). Written by tools/art (strains.py): change that, not this.
 */
public final class Growths {
    /** The growths by entity type or strain (this mod's). */
    public static final Map<String, Supplier<LayerDefinition>> ALL = Map.ofEntries(
@ENTRIES@);

    private Growths() {}
@METHODS@}
'''


def java(built: dict[str, tuple[Growth, int]]) -> str:
    entries = ',\n'.join(f'            Map.entry("{n}", Growths::{n})' for n in built)
    methods = ''
    for name, (growth, size) in built.items():
        body = '\n'.join('        ' + line for line in growth.model.java())
        methods += (f'\n    private static LayerDefinition {name}() {{\n        MeshDefinition mesh = new MeshDefinition();\n'
                    f'        PartDefinition root = mesh.getRoot();\n{body}\n        return LayerDefinition.create(mesh, {size}, {size});\n    }}\n')
    return JAVA.replace('@ENTRIES@', entries).replace('@METHODS@', methods)


def export(root) -> list:
    from . import drowned_kinds
    from .export import assets
    out = assets(root, 'mobs', 'apoc_mobs') / 'textures/entity/infected'
    files, built = [], {}
    for kind in KINDS:
        if kind.id not in SHIPPED:
            continue
        body, glow, growth = kind.draw()
        sheet, lit = growth.model.paint(kind.size)
        built[kind.id] = growth, kind.size
        files += [c.save(out / f'{kind.id}{suffix}.png') for suffix, c in
                  (('', body), ('_glow', glow), ('_glow_flash', whiten(glow)), ('_outer', Canvas(64, 64)), ('_growth', sheet), ('_growth_glow', lit))]
    for strain in STRAINS:
        for of in WORN:
            body, glow = strain.draw(of)
            files += [c.save(out / f'{of}_{strain.id}{suffix}.png') for suffix, c in (('', body), ('_glow', glow), ('_glow_flash', whiten(glow)))]
        if strain.growth:
            growth = strain.growth()
            sheet, lit = growth.model.paint(64)
            built[strain.id] = growth, 64
            files += [sheet.save(out / f'{strain.id}_growth.png'), lit.save(out / f'{strain.id}_growth_glow.png')]
    files += [gob().save(out.parent / 'gob.png'), acid_puddle().save(out.parent / 'puddle/acid.png'), scorched().save(out.parent / 'puddle/fire.png')]
    built |= drowned_kinds.grown()
    path = root / 'apoc-mobs/src/main/java/dev/apoc/mobs/client/Growths.java'
    path.write_text(java(built), encoding='utf-8', newline='\n')
    return [*files, path]
