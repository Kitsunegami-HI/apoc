"""The infected of the water (apoc-mobs): what each kind wears and is made of, what grows on it, and three looks by water.

They are made as those of the land are (``strains``): a 64x64 body in its own skin and clothes, and a growth over it, whose
parts carry the body's names. They were people of a coast: a harbour, squid boats, clam divers. Amber goes off, cyan calls
others, violet is the core; the squid lamp alone has the colour of our buoys' lights, and cyan only under its socket.

Some parts of a growth have names of their own, for the game to move or to leave out:

- sunken: ``hair`` sways, ``water`` runs from the mouth (nothing to see under water)
- finned: ``flipper`` turns at the ankle, ``hose_1`` to ``hose_3`` trail one behind another
- floater: ``swell`` is the life jacket
- lurer: ``rod``, ``lamp`` at its end, ``bulb`` in it: without the bulb there is the broken lamp
- hauler: ``glass``: without it there is the broken window; ``anchor``: the chain from the hand and the anchor on it, in line
  with the arm

``export`` writes the sheets; ``strains`` writes the shapes into ``Growths.java``, from ``grown()``.
"""
from __future__ import annotations

import math
from dataclasses import dataclass
from typing import Callable

from . import infected
from . import palette as P
from .infected import Look, Painter, whiten
from .palette import Ramp, ramp
from .partmodel import BOTTOM, TOP, Lit, Texel, add, dot, mul, sub
from .px import Canvas, h01, mix
from .skin import BODY, HEAD, LEFT_ARM, LEFT_LEG, RIGHT_ARM, RIGHT_LEG, Part
from .strains import AMBER, FROST, FROSTED, VOICE, Growth, flat, gem, lump

# --- Colours ---------------------------------------------------------------------------------------------------------------

DROWNED = ramp('drowned', '#1b242c', '#2f3e48', '#485c66', '#637a83', '#83999e', '#a3b5b7', '#c2cfcd', '#dce4df')
WADER = ramp('wader', '#0f1512', '#19221c', '#243129', '#324238', '#42564a', '#58705f', '#7b917d')
SHIRT = ramp('shirt', '#3a4244', '#525b5b', '#6e7774', '#8b928c', '#a6aba2', '#bec1b6', '#d3d4c8')
BOOT = ramp('boot', '#0a0c0e', '#121518', '#1c2125', '#293035', '#394248', '#4f5a60')
SUIT = ramp('suit', '#090b0e', '#101418', '#191f25', '#242c34', '#323c46', '#45525e', '#5d6c79')
PANEL = ramp('panel', '#14212c', '#1e3342', '#2b485a', '#3c6075', '#547c90', '#7598a9', '#9bb5c0')
ORANGE = ramp('life_jacket', '#41170a', '#6b270e', '#963b14', '#bd511d', '#da6a2c', '#ea8a4a', '#f4ad7c')
OILSKIN = ramp('oilskin', '#111823', '#1a2433', '#263448', '#35475f', '#495e78', '#647a93', '#8799ad')
BOTTLE = ramp('bottle', '#0e2621', '#183e35', '#275b4c', '#3b7a65', '#5b9a80', '#8fc2a6', '#d6efdd')
ROPE = ramp('rope', '#2a2118', '#463828', '#65533b', '#867053', '#a8906e', '#c7b28f')
NET = ramp('net', '#17211d', '#26352e', '#394d43', '#50685a', '#6c8473')
WATER = ramp('water', '#35586a', '#517c90', '#7ba6b6', '#a9cbd5', '#d2e7ea', '#f0f9f8')
LAMP = ramp('squid_lamp', '#2a2015', '#40301c', '#5c4727', '#7f673c', '#a78d5c', '#cdb888')
LIGHT = ramp('buoy_light', '#7a4f18', '#dd9a38', '#ffbe55', '#ffdf98', '#fff2cc')      # over the dark bulb, at what the game gives a growth: the buoy's #e6a53c
CANVAS = ramp('canvas', '#28261f', '#3f3b30', '#595343', '#736c58', '#8e866f', '#a9a188', '#c4bca4')
BRASS = ramp('brass', '#33260f', '#544018', '#7a5f26', '#a08138', '#c2a254', '#e0c783')
KELP = ramp('kelp', '#12160a', '#202711', '#323b19', '#475222', '#606b2e', '#7d843f', '#9d9d5a')
SHELL = ramp('shell', '#2a2925', '#4a4842', '#6d6a60', '#918d80', '#b4afa0', '#d1ccbd', '#e9e5d9')
MUSSEL = ramp('mussel', '#0b0e15', '#141a26', '#212b3b', '#34425a', '#53647e')
SILT = (58, 66, 56, 255)


# --- Painters of growths ---------------------------------------------------------------------------------------------------

def rubbery(of: Ramp, base: int, tag: str, rough: float = 0.12, edge: bool = True):
    """Rubber, wet: dark at its edges (``edge``), one long gleam down a side."""
    def paint(t: Texel):
        n = h01(tag, t.face, t.i, t.j)
        d = (n > 1 - rough / 2) - (n < rough / 2)
        if t.face in (TOP, BOTTOM):
            return of[base + (1 if t.face == TOP else -2) + d]
        gleam = t.i == max(1, t.w // 4) and t.j < t.h * 0.7
        return of[base + (2 if gleam else -1 if edge and t.i in (0, t.w - 1) or t.j == t.h - 1 else 0) + d]
    return paint


def strand(of: Ramp, base: int, tag: str):
    """Hair or a line: darker at its root, along its length streaks."""
    def paint(t: Texel):
        return of[base + (1 if t.j == 0 else -1 if t.j >= t.h - 1 else 0) + (h01(tag, t.face, t.i) > 0.6)]
    return paint


def pour(tag: str, holes: float = 0.0):
    """Falling water: streaks, white where it breaks, ragged towards its end (``holes``)."""
    def paint(t: Texel):
        n = h01(tag, t.face, t.i, t.j // 2)
        if h01(tag, 'gap', t.i, t.j) < holes * (0.4 + t.j / t.h):
            return None
        return WATER[1 + int(h01(tag, t.i) * 2) + (n > 0.5) + (n > 0.85) * 2]
    return paint


def ribbed(of: Ramp, base: int):
    """A hose with a wire wound in it."""
    return lambda t: of[base + (1 if t.j % 2 else -1) + (t.i == 0)]


def blade(of: Ramp, tag: str):
    """A blade of weed: a dark rib, edges that go in and out."""
    def paint(t: Texel):
        if t.w > 1 and t.i in (0, t.w - 1) and (t.j + (3 if t.i else 0)) % 6 == 0:
            return None
        return of[2 + (t.i == t.w // 2) * -1 + int(h01(tag, t.face, t.i, t.j // 2) * 3) + (t.j < 2)]
    return paint


def link(of: Ramp, flat_on: bool):
    """A link of chain seen flat, with its hole, or on edge."""
    def paint(t: Texel):
        if flat_on and t.w == 3 and t.i == 1 and 1 <= t.j < t.h - 1:
            return None
        return of[3 + (t.i == 0) + (t.j == 0) - (t.j == t.h - 1) - (t.face == BOTTOM)]
    return paint


BODY_BOXES = (((-4, 24, -4), (8, 8, 8)), ((-2, 28, 3.6), (4, 3, 1)), ((-4, 12, -2), (8, 12, 4)), ((-8, 12, -2), (4, 12, 4)), ((4, 12, -2), (4, 12, 4)),
              ((-3.9, 0, -2), (4, 12, 4)), ((-0.1, 0, -2), (4, 12, 4)))
"""``InfectedModel``'s body as ``Growth.box`` takes boxes: least corner and size."""


class Grown(Growth):
    """A growth, with bars from one point to another, and no two faces in one plane: they would flicker. Each new box moves by
    less than a third of a texel until it is clear of what is there."""

    CLEAR = 0.055

    def __init__(self):
        super().__init__()
        self.seen: set[int] = set()
        self.planes: list = []              # (out, centre, the face's two axes and half its size along each)
        for lo, size in BODY_BOXES:
            at = tuple((v + w / 2) * k for v, w, k in zip(lo, size, (1, -1, -1)))
            self.planes += self.faces(at, ((1, 0, 0), (0, 1, 0), (0, 0, 1)), size)

    @staticmethod
    def faces(centre, axes, size, only: int | None = None) -> list:
        out = []
        for i in range(3) if only is None else (only,):
            j, k = (n for n in range(3) if n != i)
            for way in (1, -1):
                n = mul(axes[i], way)
                out.append((n, add(centre, mul(n, size[i] / 2)), axes[j], size[j] / 2, axes[k], size[k] / 2))
        return out

    def crowded(self, face) -> bool:
        n, at, u, hu, v, hv = face
        for m, b, p, hp, q, hq in self.planes:
            if dot(n, m) < 0.999 or abs(dot(sub(b, at), n)) > self.CLEAR:
                continue
            gap = sub(b, at)
            if all(abs(dot(gap, a)) < h + abs(dot(p, a)) * hp + abs(dot(q, a)) * hq - 0.02 for a, h in ((u, hu), (v, hv))):
                return True
        return False

    def settle(self) -> None:
        """Moves what was just added clear of the rest."""
        for part, c in self.model.cubes():
            if id(c) in self.seen:
                continue
            self.seen.add(id(c))
            axes = tuple(part.direction(a) for a in ((1, 0, 0), (0, 1, 0), (0, 0, 1)))
            for i in range(3):
                rest = c.lo
                for step in (0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5):
                    c.lo = tuple(v + step * 0.06 * (k == i) for k, v in enumerate(rest))
                    centre = part.to_model(add(c.lo, mul(c.size, 0.5)))
                    if not any(self.crowded(f) for f in self.faces(centre, axes, c.size, i)):
                        break
                else:
                    raise ValueError(f'no room for a box on {part.name}: {c.size} at {rest}')
            self.planes += self.faces(part.to_model(add(c.lo, mul(c.size, 0.5))), axes, c.size)

    def box(self, on: str, size, at, paint, turns=()) -> None:
        super().box(on, size, at, paint, turns)
        self.settle()

    def bar(self, on: str, a, b, paint, w: int = 1, d: int = 1, towards=(0, 0, 1), over: float = 0.0) -> None:
        up = lambda p: (p[0], p[1], -p[2])
        self.model.beam(self.bones[on], up(a), up(b), w, d, paint, up(towards), ends=True, over=over)
        self.settle()

    def chain(self, on: str, points, of: Ramp, towards=(0, 0, 1), pitch: float = 3.0) -> None:
        """Links from point to point, flat and on edge by turns, each hooked into the next."""
        flat_on = True
        for a, b in zip(points, points[1:]):
            n = max(1, round(math.dist(a, b) / pitch))
            at = lambda k: tuple(a[i] + (b[i] - a[i]) * k / n for i in range(3))
            for k in range(n):
                self.bar(on, at(k), at(k + 1), link(of, flat_on), 3 if flat_on else 1, 1, towards, over=0.5)
                flat_on = not flat_on


# --- Painting bodies ----------------------------------------------------------------------------------------------------------

A = infected.LOOKS[0]
LIMBS = (HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG)


class Wet(Painter):
    """No dust on these: silt low down, and here and there a paler, washed-out place."""

    def __init__(self, seed: str, skin: Ramp = DROWNED):
        super().__init__(Look('', '', skin, 1, 1), seed)

    def worn(self, col, up, low, *key):
        if up and self.chance(0.12, 'salt', *key):
            return mix(col, SHIRT[6], 0.22)
        if low and self.chance(0.2, 'silt', *key):
            return mix(col, SILT, 0.5)
        return col


def rubber(pt: Wet, part: Part, of: Ramp, base: int, rows: range, tag: str) -> None:
    """Rubber over the rows given: dark towards the edges of each face, a gleam down it."""
    for s in range(part.strip_w):
        face, x = part.face_of(s)
        w = part.cube.w if face in ('front', 'back') else part.cube.d
        gleam = x == (1 if w <= 4 else 2)
        for y in rows:
            i = base + pt.j(tag, s, y) - (y == rows.stop - 1) + (y == rows.start)
            i += 2 if gleam and (y - rows.start) % 5 < 3 else -1 if x == w - 1 else 0
            part.strip(s, y, pt.worn(of[i], False, y >= rows.stop - 3, tag, s, y))


def ends(pt: Wet, part: Part, top, bottom) -> None:
    """The top and the bottom of a cube, each a colour or a ramp's step to vary."""
    for x in range(part.cube.w):
        for z in range(part.cube.d):
            part.top(x, z, top[0][top[1] + pt.j('top', part.cube.name, x, z)])
            part.bottom(x, z, bottom[0][bottom[1] + pt.j('bottom', part.cube.name, x, z)])


def soaked_hand(pt: Wet, part: Part, tag: str, top: int = 8) -> None:
    """A bare hand and wrist from row ``top`` on, white and wrinkled as from days in water."""
    infected.fill_skin(pt, part, range(top, 12), tag + 'hand', 5)
    for s in range(part.strip_w):
        face, x = part.face_of(s)
        if (s + top) % 2:
            part.strip(s, 10, pt.skin(4))                    # wrinkles across the knuckles
        part.strip(s, 11, pt.skin(6 if x % 2 else 3))          # fingers, and the dark between them
    for x in range(4):
        for z in range(4):
            part.bottom(x, z, pt.skin(3 if (x + z) % 2 else 2))


def drowned_face(pt: Wet, style: str = '', hair: Ramp = P.HAIR_DARK, full: bool = True) -> None:
    """A face that has been under water: lids swollen, lips blue; its mouth is full (``full``)."""
    infected.paint_head(pt, hair, style)
    f = Part(pt.c, HEAD).front
    for x in (1, 6):
        f(x, 3, pt.skin(1)), f(x, 4, pt.skin(1)), f(x, 5, pt.skin(3)), f(x, 6, pt.skin(4))
    for x in (2, 5):
        f(x, 4, (226, 234, 228, 255)), f(x, 5, pt.skin(1))     # white eyes in dark rings
    for x in (0, 7):
        f(x, 5, pt.skin(5)), f(x, 6, pt.skin(3))               # cheeks that hang
    for x in (2, 3, 4, 5):
        f(x, 6, pt.skin(1) if x in (2, 5) else WATER[2 + x % 2] if full else P.FISSURE[0])
    for x in (3, 4):
        f(x, 7, WATER[3 + x % 2] if full else P.FISSURE[1])
    f(2, 7, pt.skin(3)), f(5, 7, pt.skin(3))


def silt(c: Canvas, cubes, tag: str, colours, p: float, keep_face: bool = True) -> None:
    """Patches two texels across over whole cubes, the face left alone."""
    for cube in cubes:
        part = Part(c, cube)
        for s, y in part.each_strip():
            if h01(tag, cube.name, s // 2, y // 2) < p and not (keep_face and cube is HEAD and part.face_of(s)[0] == 'front'):
                part.strip(s, y, colours[int(h01(tag, 'which', s, y) * len(colours))])


# --- The sunken: a harbour hand in chest waders -------------------------------------------------------------------------------------

@dataclass(frozen=True)
class Dress:
    """What a look by water makes of skin and clothes."""
    skin: Ramp = DROWNED
    rubber: Ramp = WADER
    shirt: Ramp = SHIRT
    boot: Ramp = BOOT
    panel: Ramp = PANEL
    suit: Ramp = SUIT
    rope: Ramp = ROPE
    hair: Ramp = P.HAIR_DARK


PLAIN = Dress()
RIGID = Dress(FROST, FROSTED, ramp('stiff', '#46525f', '#5f6f7e', '#7b8d9c', '#99abb8', '#b7c7d1', '#d2dfe6', '#ecf4f8'), FROSTED,
              ramp('stiff_panel', '#22384a', '#34526a', '#4d7089', '#6b90a7', '#8db0c3', '#b3cedb', '#dcebf2'), FROSTED, FROST, FROST)


def sunken_body(d: Dress = PLAIN) -> Canvas:
    pt = Wet('sunken', d.skin)
    drowned_face(pt, 'short', d.hair)
    body = Part(pt.c, BODY)
    infected.fill_cloth(pt, body, d.shirt, 3, range(0, 5), 'shirt')
    rubber(pt, body, d.rubber, 3, range(5, 12), 'bib')
    ends(pt, body, (d.shirt, 4), (d.rubber, 1))
    for x in (3, 4):                                         # the neck, and the shirt open on it
        body.front(x, 0, pt.skin(4)), body.top(x, 3, pt.skin(3))
    body.front(3, 1, pt.skin(3))
    for x in range(1, 7):                                    # the bib comes up higher in front
        for y in range(2, 5):
            body.front(x, y, d.rubber[4 if y == 2 else 3 + (x == 2)])
    for y in range(3):                                       # braces: straight in front, crossed behind
        for x in (1, 6):
            body.front(x, y, d.boot[1 + (y == 0)])
    for x in (1, 6):
        body.front(x, 2, P.IRON[6])
        for z in range(4):
            body.top(x, z, d.boot[2])
    for y in range(6):
        for x in (1 + y * 5 // 6, 6 - y * 5 // 6):
            body.back(x, y, d.boot[1 + (y == 0)])
    for cube, tag in ((RIGHT_ARM, 'ra'), (LEFT_ARM, 'la')):
        arm, cuff = Part(pt.c, cube), 6 if cube is RIGHT_ARM else 8      # one sleeve torn short
        infected.fill_cloth(pt, arm, d.shirt, 3, range(0, cuff), tag, creases=(3, 5))
        soaked_hand(pt, arm, tag, cuff)
        if cube is RIGHT_ARM:
            infected.ragged_edge(pt, arm, cuff, d.shirt, 3, tag)
        ends(pt, arm, (d.shirt, 4), (d.skin, 2))
    for cube, tag in ((RIGHT_LEG, 'rl'), (LEFT_LEG, 'll')):
        leg = Part(pt.c, cube)
        rubber(pt, leg, d.rubber, 3, range(0, 8), tag)
        rubber(pt, leg, d.boot, 2, range(8, 12), tag + 'boot')
        ends(pt, leg, (d.rubber, 2), (d.boot, 0))
    pt.look = A
    infected.finish(pt)
    return pt.c


def fingers(g: Grown, paint, long: float = 2.0, sides=('right_arm', 'left_arm')) -> None:
    """Fingers to hold on with, below the hand."""
    for on in sides:
        x = -7.7 if on == 'right_arm' else 4.7
        for k, (dx, more) in enumerate(((0, 0), (1.3, 0.6), (2.6, 0.2))):
            g.box(on, (1, long + more, 1), (x + dx - 0.2, 12.4 - long - more, 0.7), paint, [('x', (x, 12, 1), -12)])
        g.box(on, (1, long - 0.4, 1), (-5.2 if on == 'right_arm' else 4.2, 12.6 - long, -1.4), paint)


def legs_full(g: Grown, d: Dress) -> None:
    """Waders full of water: legs like bolsters, and heavy boots."""
    for on, x in (('right_leg', -5), ('left_leg', 0)):
        g.box(on, (5, 4.6, 5), (x, 6.2, -2.5), rubbery(d.rubber, 3, on + 'thigh'))
        g.box(on, (5, 2.8, 6), (x, 3.6, -3), rubbery(d.rubber, 3, on + 'calf'))
        g.box(on, (5, 4, 7), (x, -0.3, -3.2), rubbery(d.boot, 2, on + 'boot'))
        g.box(on, (5, 2, 2), (x, -0.3, 3.8), rubbery(d.boot, 3, on + 'toe'))


def belly(g: Grown, d: Dress) -> None:
    """The waders swollen in front with the water in them, a rope round them for a belt."""
    g.bone('belly', 'body', (0, 15, 1))
    g.box('belly', (9, 4, 7), (-4.5, 18, -2.9), rubbery(d.rubber, 3, 'bib'))
    g.box('belly', (11, 7, 9), (-5.5, 11, -3.4), rubbery(d.rubber, 3, 'belly', edge=False))
    g.box('belly', (13, 5, 7), (-6.5, 11.8, -2.6), rubbery(d.rubber, 3, 'sides'))
    g.box('belly', (9, 5, 2), (-4.5, 11.8, 5.6), rubbery(d.rubber, 3, 'front', edge=False))
    g.box('belly', (6, 3, 1), (-3, 12.6, 7.6), rubbery(d.rubber, 4, 'navel', edge=False))
    g.box('belly', (2, 2, 1), (1.8, 14.2, 7.1), flat(d.boot[1]))                      # a patch, as on a tyre
    for x in (-3.7, 2.7):                                                            # what the braces are buttoned to
        g.box('belly', (1, 2, 1), (x, 20.2, 3.5), flat(P.IRON[6]))
    g.box('belly', (12, 1, 10), (-6, 17.4, -3.9), lump(d.rope, 2, 'belt', rough=0.8))
    g.box('belly', (2, 2, 1), (-4.4, 16.9, 6.2), lump(d.rope, 3, 'knot'))
    g.box('belly', (1, 4, 1), (-4.6, 13.1, 7.4), strand(d.rope, 2, 'rope end'))


HAIR_AT = ((-3.6, -3.2, 3), (-1.6, -3.8, 5), (0.8, -3.4, 4), (2.4, -2.6, 3), (-3.8, -0.4, 3), (-1.8, -1, 5), (0.6, -0.6, 5), (2.3, 0, 3), (-2.6, 1.8, 3), (0.2, 1.6, 4))
"""Where a lock stands on the crown and how high: no more than a third of a block, or it would go through a low ceiling."""


def hair_up(g: Grown, paint, drift: float = 1.4) -> None:
    """Hair as it stands in water: up from the crown, thinner as it goes, all drawn off one way by what current there is."""
    g.bone('hair', 'head', (0, 31.5, 0))
    for i, (x, z, h) in enumerate(HAIR_AT):
        y, half = 31.4, h / 2
        g.box('hair', (2, half, 2 - i % 2), (x - 0.5, y, z), paint)
        g.box('hair', (1 + i % 2, half + 0.4, 1), (x + drift * 0.7, y + half - 0.2, z + 0.2), paint, [('z', (x, y + half, 0), -14)])


def mouth_water(g: Grown) -> None:
    """Out of the mouth, down the chin and over the belly, for as long as it is out of the water."""
    g.bone('water', 'head', (0, 26, 4))
    g.box('water', (2, 2, 1), (-1, 24, 3.3), pour('lip'))
    g.box('water', (1, 3, 1), (-1.3, 21.8, 3.7), pour('fall', 0.15))
    g.box('water', (1, 3, 1), (0.2, 21.4, 3.9), pour('fall 2', 0.1))
    g.box('water', (3, 4, 1), (-1.4, 17.9, 4), pour('bib', 0.35))
    g.box('water', (1, 6, 1), (-1.2, 11.6, 7.9), pour('run', 0.25)), g.box('water', (1, 5, 1), (0.6, 12.4, 7.8), pour('run 2', 0.3))


def sunken_growth(d: Dress = PLAIN, hair=None, water: bool = True) -> Grown:
    g = Grown()
    belly(g, d)
    legs_full(g, d)
    fingers(g, strand(d.skin, 4, 'finger'))
    if hair is not False:
        hair_up(g, hair or strand(P.HAIR_DARK, 2, 'hair'))
    if water:
        mouth_water(g)
    return g


def sunken():
    """A harbour hand in chest waders, which are full of water, as he is: it runs out of his mouth without end."""
    return sunken_body(), infected.glow(A), sunken_growth()


# --- The finned: a clam diver, whose air came down a hose --------------------------------------------------------------------------------

def finned_body(d: Dress = PLAIN) -> Canvas:
    pt = Wet('finned', d.skin)
    drowned_face(pt, full=False)
    head = Part(pt.c, HEAD)
    for s, y in head.each_strip():                             # the hood
        face, x = head.face_of(s)
        rim = (x == 7) if face == 'right' else (x == 0)
        if face != 'front':
            head.strip(s, y, d.suit[4 if rim and face != 'back' else 3 + pt.j('hood', s, y) + (face == 'back' and x == 4)])
        elif x in (0, 7) or y == 0:
            head.front(x, y, d.suit[5 if y == 0 else 4])
    for x in range(8):
        for z in range(8):
            head.top(x, z, d.suit[4 + (z > 5) + pt.j('crown', x, z)])
    body = Part(pt.c, BODY)
    rubber(pt, body, d.suit, 3, range(0, 12), 'suit')
    ends(pt, body, (d.panel, 3), (d.suit, 1))
    for s in range(body.strip_w):                              # a yoke of another colour, piped below, and down the sides
        face, x = body.face_of(s)
        for y in range(12):
            if y < 3 or face in ('left', 'right') and 1 <= x <= 2:
                body.strip(s, y, d.panel[3 + (y == 0) - (y == 2) + pt.j('yoke', s, y)])
        body.strip(s, 3, d.shirt[4])
        body.strip(s, 10, d.boot[2])                           # the belt its lead hangs on
    for x in (3, 4):
        body.front(x, 0, d.suit[4])
    for y in range(12):                                        # the zip is behind, with its long tail
        body.back(4, y, d.boot[1])
    for y in range(4, 8):
        body.back(5, y, d.shirt[3])
    for cube, tag in ((RIGHT_ARM, 'ra'), (LEFT_ARM, 'la')):
        arm = Part(pt.c, cube)
        rubber(pt, arm, d.suit, 3, range(0, 9), tag)
        outer = arm.right if cube is RIGHT_ARM else arm.left
        for y in range(9):
            for z in (1, 2):
                outer(z, y, d.panel[3 + (y == 0) + pt.j(tag + 'stripe', z, y)])
        soaked_hand(pt, arm, tag, 9)
        ends(pt, arm, (d.panel, 4), (d.skin, 2))
        if cube is LEFT_ARM:                                   # ripped from the elbow down
            infected.tear(pt, arm, 'front', [(1, 4), (1, 5), (2, 5), (1, 6), (2, 6), (2, 7), (1, 7), (2, 8), (1, 8)], tag + 'tear')
    for cube, tag in ((RIGHT_LEG, 'rl'), (LEFT_LEG, 'll')):
        leg, bare = Part(pt.c, cube), cube is RIGHT_LEG
        rubber(pt, leg, d.suit, 3, range(0, 12), tag)
        outer = leg.right if bare else leg.left
        for y in range(12):
            for z in (1, 2):
                outer(z, y, d.panel[3 + pt.j(tag + 'stripe', z, y)])
        ends(pt, leg, (d.suit, 2), (d.suit, 0))
        infected.tear(pt, leg, 'front', [(1, 5), (2, 5), (2, 6)] if bare else [(1, 2), (1, 3)], tag + 'tear')
        if bare:                                                # the suit torn off above the ankle, the foot bare
            infected.fill_skin(pt, leg, range(8, 12), tag + 'foot', 5)
            infected.ragged_edge(pt, leg, 8, d.suit, 3, tag)
            for x in range(4):
                leg.front(x, 11, pt.skin(6 if x % 2 else 3))
                for z in range(4):
                    leg.bottom(x, z, pt.skin(3))
    pt.look = A
    infected.finish(pt)
    return pt.c


def mask(g: Grown, d: Dress) -> None:
    """Half a mask: one eye's glass, cracked, and the stump of the frame over the nose; its strap has come loose behind."""
    dark = flat(d.boot[1])

    def pane(t: Texel):
        if t.face != 'NORTH':
            return d.boot[1]
        return WATER[5 if t.i + t.j == 1 else 3 if t.i == 2 else 1]
    g.box('head', (5, 1, 2), (-0.4, 27.3, 3.5), flat(P.IRON[6]))
    g.box('head', (1, 3, 2), (3.6, 24.9, 3.4), flat(P.IRON[5]))
    g.box('head', (5, 1, 2), (-0.4, 24.4, 3.45), flat(P.IRON[4]))
    g.box('head', (1, 3, 2), (-0.6, 25, 3.55), flat(P.IRON[5]))
    g.box('head', (3, 2, 1), (0.5, 25.3, 4), pane)
    g.box('head', (1, 1, 1), (-1.5, 27, 3.9), dark), g.box('head', (1, 1, 1), (-1.4, 24.5, 3.8), dark)
    g.box('head', (1, 1, 5), (4.1, 26, -1.2), dark)
    g.box('head', (1, 5, 1), (3.4, 21.8, -4.9), strand(d.boot, 2, 'strap'))


def flipper(g: Grown, d: Dress) -> None:
    g.bone('flipper', 'left_leg', (2.4, 1.5, 0))
    g.box('flipper', (5, 3, 6), (0, -0.2, -3), rubbery(d.boot, 2, 'pocket'))

    def fin(t: Texel):
        if t.face in (TOP, BOTTOM):
            end = t.j if t.face == BOTTOM else t.h - 1 - t.j       # texels from the tip
            if t.h - 1 - end < 0 or (end < 2 and t.i == t.w // 2):
                return None
            return d.panel[3 + (t.i in (0, t.w - 1)) * -2 + (t.j % 3 == 0) + (t.face == TOP)]
        return d.panel[2]
    g.box('flipper', (6, 1, 5), (-0.5, 0.2, 3), fin)
    g.box('flipper', (7, 1, 6), (-1, 0, 8), fin)
    for x in (-0.6, 4.6):
        g.box('flipper', (1, 1, 7), (x, 0.8, 2.6), rubbery(d.boot, 3, f'rib {x}'))


def hose(g: Grown, of: Ramp = SHIRT) -> None:
    """A valve on the back, and what is left of the hose that led up to a boat, torn off."""
    g.box('body', (4, 4, 2), (-2, 17.4, -4), lump(P.IRON, 4, 'valve', rough=0.3))
    g.box('body', (2, 2, 1), (-1, 18.4, -4.8), gem(P.IRON, 3))
    g.box('body', (9, 1, 5), (-4.5, 18.8, -2.5), flat(BOOT[2]))                    # the harness it is on
    at = ((0, 19, -4.6), (0.6, 13, -7), (1.6, 7, -8), (3.4, 1.6, -11.4), (3.8, 0.4, -15))
    line = ribbed(of, 3)
    on = 'body'
    for k in range(3):
        g.bone(f'hose_{k + 1}', on, at[k])
        on = f'hose_{k + 1}'
        g.bar(on, at[k], at[k + 1], line, 2, 2, (0, 0, -1), over=0.4)
    g.bar(on, at[3], at[4], line, 2, 2, (0, 1, 0), over=0.4)
    g.bar(on, at[4], (3.4, 0.7, -16.6), flat(BOOT[0]), 1, 1)                         # torn: the lining hangs out
    g.bar('body', (2.6, 19.6, -3), (4.2, 24.2, -1), line, 1, 1), g.bar('body', (4.2, 24.2, -1), (3.4, 22, 2.8), line, 1, 1)
    g.bar('body', (3.4, 22, 2.8), (1.6, 18, 3), line, 1, 1)
    g.box('body', (3, 2, 2), (0, 16.4, 2.1), rubbery(BOOT, 3, 'mouthpiece'))


def finned_growth(d: Dress = PLAIN) -> Grown:
    g = Grown()
    mask(g, d)
    flipper(g, d)
    hose(g)
    for x in (-3.8, -1.6, 0.6, 2.8):
        g.box('body', (1, 2, 1), (x, 13, 1.7), gem(P.IRON, 2))                        # the lead that took it down
    for x in (-3, 1):
        g.box('body', (2, 2, 1), (x, 13, -2.7), gem(P.IRON, 2))
    fingers(g, strand(d.skin, 4, 'finger'), 1.8)
    return g


def finned():
    """A clam diver: a wetsuit, one flipper, half a mask, and the torn hose that trails behind."""
    return finned_body(), infected.glow(A), finned_growth()


# --- The floater: somebody in a life jacket ------------------------------------------------------------------------------------------

def floater_body() -> Canvas:
    pt, cloth, legs = Wet('floater'), P.CHARCOAL, OILSKIN
    drowned_face(pt, 'short')
    for x in range(8):                                         # long at the back, which is what one sees of the head
        for y in range(4, 8):
            Part(pt.c, HEAD).back(x, y, P.HAIR_DARK[2 + pt.j('nape', x, y)])
    body = Part(pt.c, BODY)
    infected.fill_cloth(pt, body, cloth, 3, range(0, 12), 'jersey')
    ends(pt, body, (cloth, 3), (cloth, 2))
    for cube, tag in ((RIGHT_ARM, 'ra'), (LEFT_ARM, 'la')):
        arm = Part(pt.c, cube)
        infected.fill_cloth(pt, arm, cloth, 3, range(0, 9), tag, creases=(4, 6))
        soaked_hand(pt, arm, tag, 9)
        ends(pt, arm, (cloth, 4), (DROWNED, 2))
    for cube, tag in ((RIGHT_LEG, 'rl'), (LEFT_LEG, 'll')):
        leg = Part(pt.c, cube)
        infected.fill_cloth(pt, leg, legs, 2, range(0, 10), tag, creases=(5,))
        infected.fill_cloth(pt, leg, P.CHARCOAL, 4, range(10, 12), tag + 'sock')
        ends(pt, leg, (legs, 2), (P.CHARCOAL, 2))
    pt.look = A
    infected.finish(pt)
    return pt.c


def pillow(tag: str, tape: bool = False):
    """One block of a life jacket: orange cloth pulled tight over foam, seams at its edges, some with reflecting tape."""
    def paint(t: Texel):
        n = h01(tag, t.face, t.i, t.j)
        edge = min(t.i, t.w - 1 - t.i, t.j, t.h - 1 - t.j)
        if tape and t.face in ('NORTH', 'SOUTH') and t.h // 2 - 1 <= t.j <= t.h // 2:
            return P.CALCITE[5 - (n < 0.25) * 2 - (t.j == t.h // 2)]
        i = 4 + (t.face == TOP) - (t.face == BOTTOM) * 2 - (edge == 0) + (edge > 0 and t.i <= t.w // 2 and t.j <= t.h // 2) - (n < 0.1)
        return mix(ORANGE[i], SILT, 0.35) if n > 0.93 else ORANGE[i]
    return paint


def under_cloth(t: Texel):
    """What shows between the blocks: dark cloth, and amber through it, hot in places. At rest it is near the jacket's own
    colour, so that from afar there is only a jacket."""
    n = h01('under', t.face, t.i // 2, t.j)
    return ORANGE[0] if n < 0.22 else Lit(AMBER[2 - (n < 0.5)], AMBER[5 if n > 0.88 else 4 if n > 0.6 else 3])


def floater_growth() -> Grown:
    """The jacket is a ball of its blocks, three by three behind and two by three in front, cords cutting in between them."""
    g = Grown()
    g.bone('swell', 'body', (0, 17.5, 0))
    g.box('swell', (12, 11, 11), (-6, 11.4, -5.9), under_cloth)
    g.box('swell', (6, 4, 2), (-3, 15.1, -7.2), under_cloth)
    rows = ((10.8, 3.2, 0), (15.2, 3.8, 1), (20.2, 3.2, 0))
    for r, (y, h, out) in enumerate(rows):
        for c, x in enumerate((-6.9, -2, 2.9)):                                      # behind
            deep = 2 + out + (c == 1)
            g.box('swell', (4, h, deep), (x, y, -4.6 - deep), pillow(f'back {r}{c}', r == 2 or r == 0 and c != 1))
        for c, x in enumerate((-6.5, 0.5)):                                          # in front, open down the middle
            g.box('swell', (6, h, 2 + out), (x, y, 4.6), pillow(f'front {r}{c}', r == 2))
        for c, x in enumerate((-5.6 - 2 - out, 5.6)):                                # under the arms
            for k, z in enumerate((-4.5, 0.5)):
                g.box('swell', (2 + out, h, 4), (x, y, z), pillow(f'side {r}{c}{k}'))
    for x in (-6.2, 1.2):                                                            # over the shoulders, and the rim below
        g.box('swell', (5, 2, 10), (x, 22.5, -5.2), pillow(f'shoulder {x}'))
    g.box('swell', (11, 1, 9), (-5.5, 10.5, -4.5), pillow('rim'))
    for y in (14.3, 19.3):                                                           # the cords, pulled tight
        g.box('swell', (15, 0.6, 13), (-7.5, y, -6.5), flat(ROPE[4]))
        g.box('swell', (2, 2, 1), (-1, y - 0.7, 6.6), lump(ROPE, 4, f'bow {y}'))
        g.box('swell', (1, 3, 1), (-1.6, y - 3.2, 7.7), strand(ROPE, 3, 'bow'), [('z', (-1, y, 0), -14)])
    g.box('body', (10, 5, 3), (-5, 23.6, -7.4), pillow('collar'))                      # what holds the head up
    for x in (-6.6, 4.6):
        g.box('body', (2, 3, 9), (x, 24.2, -6), pillow(f'collar {x}'))
    for x in (-2.6, 1.6):
        g.box('body', (1, 5, 1), (x, 7, -4.6), strand(ROPE, 3, 'loose'))
    return g


def floater():
    """Somebody in a life jacket blown up to a ball. It lies face down: from afar an empty jacket."""
    glow = infected.glow(A)
    return floater_body(), glow, floater_growth()


# --- The lurer: a deckhand of a squid boat --------------------------------------------------------------------------------------------

def lurer_body() -> Canvas:
    pt, coat = Wet('lurer'), OILSKIN
    drowned_face(pt, 'short')
    head = Part(pt.c, HEAD)
    for s, y in head.each_strip():                             # a towel tied round the head
        if y == 0 or y == 1 and head.face_of(s)[0] != 'front':
            head.strip(s, y, SHIRT[5 - (y == 1) - (s % 3 == 0)])
    for x in range(8):
        for z in range(8):
            head.top(x, z, SHIRT[5 - ((x + z) % 4 == 0)])
    body = Part(pt.c, BODY)
    rubber(pt, body, coat, 3, range(0, 12), 'coat')
    ends(pt, body, (coat, 4), (coat, 1))
    for y in range(12):
        body.front(4, y, coat[1])
        if y % 3 == 1:
            body.front(3, y, P.IRON[6])
    for x in (2, 5):
        body.front(x, 0, coat[5])
    for x in (3, 4):
        body.front(x, 0, pt.skin(4))
    for cube, tag in ((RIGHT_ARM, 'ra'), (LEFT_ARM, 'la')):
        arm = Part(pt.c, cube)
        rubber(pt, arm, coat, 3, range(0, 9), tag)
        soaked_hand(pt, arm, tag, 9)
        ends(pt, arm, (coat, 4), (DROWNED, 2))
    for cube, tag in ((RIGHT_LEG, 'rl'), (LEFT_LEG, 'll')):
        leg = Part(pt.c, cube)
        rubber(pt, leg, coat, 2, range(0, 7), tag)
        rubber(pt, leg, SHIRT, 4, range(7, 12), tag + 'boot')     # the white rubber boots of any fish market
        for s in range(leg.strip_w):
            leg.strip(s, 11, SHIRT[1])
        ends(pt, leg, (coat, 2), (SHIRT, 0))
    pt.look = A
    infected.finish(pt)
    return pt.c


def mesh(tag: str):
    """A net's meshes: knots and cords, open between."""
    def paint(t: Texel):
        a, b = (t.i + t.j) % 4, (t.i - t.j) % 4
        if a and b:
            return None
        return NET[4 if a == b == 0 else 3 if h01(tag, t.face, t.i, t.j) > 0.4 else 2]
    return paint


def glass_float(g: Grown, on: str, at, edge: int) -> None:
    """A glass ball as big as ``edge`` in its net of rope, rounded as far as blocks go."""
    def paint(t: Texel):
        side = t.face not in (TOP, BOTTOM)
        if t.i == t.w // 2 and t.w > 2 or t.j == t.h // 2 and side and t.h > 2:
            return ROPE[4]
        if t.i <= 1 and t.j <= 1 and side:
            return BOTTLE[6 if t.i == t.j == 0 else 5]
        return BOTTLE[4 if t.face == TOP else 1 if t.face == BOTTOM else 3 - (t.j > t.h * 0.6)]
    x, y, z = at
    e = edge - 2
    g.box(on, (e, edge, e), (x + 1, y, z + 1), paint)
    g.box(on, (edge, e, e), (x, y + 1, z + 1), paint)
    g.box(on, (e, e, edge), (x + 1, y + 1, z), paint)


def pipe(of: Ramp, tag: str):
    def paint(t: Texel):
        n = h01(tag, t.face, t.i, t.j)
        return P.RUST[3 + (n > 0.8)] if n > 0.72 else of[4 + (t.i == 0) - (n < 0.15)]
    return paint


def lurer_growth() -> Grown:
    """Net and floats on the shoulders; out of the back a lamp's pipe, bent over the head, and the lamp."""
    g = Grown()
    g.box('body', (17, 3, 7), (-8.5, 22, -3.7), lump(NET, 2, 'roll', rough=0.9))
    g.box('body', (12, 2, 8), (-6, 20.6, -4.2), lump(NET, 3, 'roll 2', rough=0.9))
    g.box('body', (10, 9, 6), (-5, 12, -3), mesh('net'))
    g.box('left_arm', (5, 7, 5), (3.8, 15.4, -2.5), mesh('sleeve'))
    glass_float(g, 'body', (4.4, 24.4, -4), 5)
    glass_float(g, 'body', (-8.6, 24.4, -2.4), 4)
    glass_float(g, 'body', (-6.4, 17.4, -7.6), 4)
    g.box('head', (9, 2, 9), (-4.5, 31.1, -4.5), lump(SHIRT, 4, 'towel', rough=0.3))
    g.box('head', (1, 2, 2), (4.2, 30.8, 0.4), lump(SHIRT, 5, 'towel knot'))
    g.box('head', (1, 5, 2), (4.3, 26.4, -0.4), strand(SHIRT, 4, 'towel end'), [('x', (4, 31, 0), -10)])
    # The pipe has grown in: a lump of crystal where it leaves the back.
    g.bone('rod', 'body', (0, 19, -3))
    g.box('body', (6, 6, 3), (-3, 15, -5), lump(OILSKIN, 2, 'root', P.CRYSTAL, 0.2))
    g.box('body', (2, 3, 2), (-2.6, 19.6, -5.6), gem(P.CRYSTAL), [('x', (0, 19, -4), -24)])
    g.box('body', (1, 3, 1), (1.6, 18.8, -5.4), gem(P.CRYSTAL), [('z', (2, 19, 0), -24)])
    at = ((0, 17, -4.6), (0, 29, -8.4), (0, 38, -7.4), (0, 43.4, -2.8), (0, 44.2, 6.2))
    for a, b in zip(at, at[1:]):
        g.bar('rod', a, b, pipe(P.IRON, 'pipe'), 2, 2, (0, 1, -1), over=0.5)
    wire = ((1.4, 18, -5.6), (1.5, 29, -9.2), (1.5, 37, -8.6), (1.4, 42, -5))
    for a, b in zip(wire, wire[1:]):
        g.bar('rod', a, b, flat(BOOT[1]), 1, 1, (0, 1, -1), over=0.3)
    # The lamp hangs from its end: cap, socket, a little cyan below it, and the bulb.
    x, z = 0, 6.4
    g.bone('lamp', 'rod', (0, 43.4, z))
    g.box('lamp', (4, 2, 4), (x - 2, 41.6, z - 2), gem(P.IRON, 2))
    g.box('lamp', (6, 1, 6), (x - 3, 40.9, z - 3), lump(P.IRON, 3, 'cap', rough=0.3))
    g.box('lamp', (3, 1, 3), (x - 1.5, 40, z - 1.5), lambda t: Lit(VOICE[1], VOICE[4]))

    def stem(t: Texel):
        return LAMP[1] if t.j % 2 else P.IRON[4]
    g.box('lamp', (1, 4, 1), (x - 0.5, 36.2, z - 0.5), stem)
    for dx, dz, h in ((-1.8, -1.8, 2), (0.8, -1.8, 1), (0.8, 0.8, 2.6), (-1.8, 0.8, 1.4)):    # what stays of the glass
        g.box('lamp', (1, h, 1), (x + dx, 39.9 - h, z + dz), gem(LAMP, 2))
    g.bone('bulb', 'lamp', (x, 37, z))

    def bulb(t: Texel):
        """Unlit it is brown glass; the light in it is the buoy's, hottest in the middle."""
        dx, dy = abs(t.i - (t.w - 1) / 2), abs(t.j - (t.h - 1) / 2)
        c = LAMP[4 if t.i == 1 and t.j == 1 and t.w > 4 else 3 if t.face == TOP else 2]
        return Lit(c, LIGHT[3 if dx < 1 and dy < 1.5 and t.h > 4 else 1 if t.face == TOP or dx > t.w / 2 - 1 and t.w > 4 else 2])
    g.box('bulb', (4, 7, 4), (x - 2, 33.2, z - 2), bulb)
    g.box('bulb', (6, 5, 4), (x - 3, 34.1, z - 2), bulb)
    g.box('bulb', (4, 5, 6), (x - 2, 34.1, z - 3), bulb)
    return g


def lurer():
    """A deckhand of a squid boat, up to his eyes in the water: what one sees is the lamp, like a buoy's."""
    return lurer_body(), infected.glow(A), lurer_growth()


# --- The hauler: a helmet diver -------------------------------------------------------------------------------------------------------

def hauler_body() -> Canvas:
    pt = Wet('hauler')
    drowned_face(pt, full=False)
    head = Part(pt.c, HEAD)
    for x in range(8):
        for z in range(8):
            head.top(x, z, P.COPPER[4 + pt.j('dome', x, z)])       # it is the helmet's own dome
    for s, y in head.each_strip():
        dark = head.face_of(s)[0] != 'front'                       # and it is dark inside
        head.strip(s, y, P.FISSURE[0] if dark else mix(head.strip_get(s, y), P.FISSURE[0], 0.5))
    body = Part(pt.c, BODY)
    infected.fill_cloth(pt, body, CANVAS, 3, range(0, 12), 'suit', creases=(7,))
    ends(pt, body, (CANVAS, 4), (CANVAS, 1))
    for cube, tag in ((RIGHT_ARM, 'ra'), (LEFT_ARM, 'la')):
        arm = Part(pt.c, cube)
        infected.fill_cloth(pt, arm, CANVAS, 3, range(0, 9), tag, creases=(4,))
        soaked_hand(pt, arm, tag, 9)
        ends(pt, arm, (CANVAS, 4), (DROWNED, 2))
    for cube, tag in ((RIGHT_LEG, 'rl'), (LEFT_LEG, 'll')):
        leg = Part(pt.c, cube)
        infected.fill_cloth(pt, leg, CANVAS, 3, range(0, 12), tag, creases=(5,))
        ends(pt, leg, (CANVAS, 2), (P.IRON, 1))
    pt.look = A
    infected.finish(pt)
    return pt.c


WINDOW = (-3, 24.7, 3, 30.7)
"""The front window: least and greatest x and height."""


def copper(tag: str, base: int = 3, hole: bool = False):
    """Beaten copper, dull from the sea: green in a few broad patches low down; ``hole``: cut out for the window in front."""
    def paint(t: Texel):
        if hole and t.face == 'NORTH':
            x0, y0, x1, y1 = WINDOW
            if x0 < t.x < x1 and y0 < t.up < y1:
                return None
        side = t.face not in (TOP, BOTTOM)
        if side and h01(tag, t.face, t.i // 3) * t.h > t.h - t.j - 0.2 + 1.2 * (t.i % 3 == 0):
            return mix(P.VERDIGRIS[3 + (t.j < t.h - 2)], P.COPPER[2], 0.25)
        i = base + (2 if t.face == TOP else -2 if t.face == BOTTOM else (t.j == 0) - (t.j == t.h - 1) + (t.i == t.w // 4))
        return mix(P.COPPER[i], P.TUFF[3], 0.18)
    return paint


def sack(tag: str, base: int = 3):
    """Heavy canvas: folds along it, wet dark at its lower edge."""
    def paint(t: Texel):
        n = h01(tag, t.face, t.i)
        i = base + (2 if t.face == TOP else -2 if t.face == BOTTOM else (t.j == 0) - (t.j >= t.h - 2)) - (n < 0.3) + (n > 0.85)
        return CANVAS[i + (h01(tag, t.face, t.i, t.j) > 0.93)]
    return paint


def hauler_growth() -> Grown:
    """Helmet, breastplate, chain, lead shoes; the anchor."""
    g = Grown()
    # The helmet: a ball as far as blocks go, no higher than a head.
    g.box('head', (12, 6, 8), (-6, 24.7, -4), copper('helmet', hole=True))
    g.box('head', (8, 6, 12), (-4, 24.6, -6), copper('helmet 2', hole=True))
    g.box('head', (10, 8, 10), (-5, 23.7, -4.9), copper('helmet 3', 4, hole=True))
    g.box('head', (6, 1, 6), (-3, 31.6, -3), copper('dome', 4))
    bolt = lambda t: BRASS[5 if (t.i + t.j) % 3 == 0 else 3 - (t.face == BOTTOM) + (t.face == TOP)]
    for w, h, x, y in ((8, 1, -4, 30.7), (8, 1, -4, 23.7), (1, 6, -4, 24.7), (1, 6, 3, 24.7)):     # the window's frame
        g.box('head', (w, h, 2), (x, y, 5.6), bolt)

    def shard(t: Texel):
        return WATER[1 - t.j]
    for x, y, w, h in ((-3, 24.7, 1, 2), (-2, 24.7, 1, 1), (2, 28.9, 1, 1.8), (2, 24.7, 1, 1)):   # and what stays in it
        g.box('head', (w, h, 1), (x, y, 5.7), shard)
    g.bone('glass', 'head', (0, 27.7, 6))

    def glass(t: Texel):
        """Clear, as the game's glass is: a rim, two gleams, scratches."""
        if t.face not in ('NORTH', 'SOUTH'):
            return None
        corner = (t.i in (0, t.w - 1)) and (t.j in (0, t.h - 1))
        if corner:
            return BRASS[2]
        return WATER[5] if (t.i, t.j) in ((0, 2), (1, 1), (0, 3)) else WATER[3] if (t.i, t.j) in ((5, 3), (4, 4), (1, 2)) else None
    g.box('glass', (6, 6, 1), (-3, 24.7, 6), glass)

    def port(t: Texel):
        if t.face not in ('WEST', 'EAST') or t.i in (0, t.w - 1) or t.j in (0, t.h - 1):
            return BRASS[3 + (t.face == TOP) - (t.face == BOTTOM)]
        return BRASS[2] if t.i == t.w // 2 else BOOT[1]
    for x in (-6.8, 5.8):
        g.box('head', (1, 5, 5), (x, 25.4, -2.5), port)
    g.box('head', (3, 3, 2), (1, 27, -7.6), gem(BRASS, 2))                             # valves behind
    g.box('head', (2, 2, 2), (-3.6, 25.6, -7.4), gem(BRASS, 2))
    # Breastplate and suit.
    g.box('body', (15, 3, 10), (-7.5, 20.6, -5), copper('plate', 3))
    g.box('body', (11, 2, 11), (-5.5, 22.6, -5.5), copper('plate 2', 4))
    for x in (-6.4, -2.6, 1.6, 5.4):
        for z in (4.5, -5.5):
            g.box('body', (1, 1, 1), (x, 21.5, z), flat(BRASS[4]))
    g.box('body', (11, 10, 8), (-5.5, 11.2, -4), sack('trunk'))
    g.box('body', (12, 2, 9), (-6, 12, -4.5), rubbery(P.LEATHER, 2, 'belt'))
    for x in (-4.4, 1.4):
        g.box('body', (3, 3, 1), (x, 11.4, 4.3), gem(P.IRON, 2))
    for on, x in (('right_arm', -9), ('left_arm', 4)):
        g.box(on, (5, 7, 5), (x, 14.6, -2.5), sack(on))
        g.box(on, (6, 2, 6), (x - 0.5, 14, -3), rubbery(BOOT, 3, on + 'cuff'))
    for on, x in (('right_leg', -5.6), ('left_leg', 0.6)):
        g.box(on, (5, 8, 6), (x, 3, -3), sack(on, 2))
        g.box(on, (5, 3, 9), (x, -0.3, -3.6), lump(P.IRON, 3, on + 'lead', rough=0.4))
        g.box(on, (5, 2, 2), (x, -0.2, 4.9), gem(BRASS, 2))
        g.box(on, (6, 1, 2), (x - 0.5, 2.2, -0.6), flat(P.LEATHER[2]))
    # Chain: from the left shoulder across the chest and round behind, and down the right arm.
    iron = P.IRON
    g.chain('body', ((6.2, 20.4, 5.2), (-5.6, 13.6, 5.2)), iron)
    g.chain('body', ((-6.2, 13.8, 3.4), (-6.2, 14.4, -4)), iron, (-1, 0, 0))
    g.chain('body', ((-5.6, 14.6, -5), (6, 20.2, -5.2)), iron, (0, 0, -1))
    g.chain('right_arm', ((-7.6, 21.6, 3), (-9.4, 18.6, 3), (-5, 16.4, 3)), iron)
    g.chain('right_arm', ((-9.5, 18.4, 2.4), (-9.5, 16.2, -2.4)), iron, (-1, 0, 0))
    # The anchor hangs on in line with the arm; the game tilts it back so that it drags, or swings it.
    X = -6.2
    g.bone('anchor', 'right_arm', (X, 12.4, 0))
    g.chain('anchor', ((X, 13, 0), (X, 5, 0)), iron, pitch=2.8)

    def stock(t: Texel):
        n = h01('anchor', t.face, t.i // 2, t.j // 2)
        return mix(P.IRON[3 + (t.face == TOP) + (t.i == 0) - (t.j == t.h - 1)], P.RUST[4], 0.75 if n > 0.7 else 0.25)
    g.box('anchor', (4, 1, 1), (X - 2, 3.6, -0.5), stock), g.box('anchor', (1, 2, 1), (X - 2, 2, -0.5), stock)
    g.box('anchor', (1, 2, 1), (X + 1, 2, -0.5), stock)
    g.box('anchor', (2, 12, 2), (X - 1, -9.6, -1), stock)                              # the shank
    g.box('anchor', (1, 1, 12), (X - 0.5, 0, -6), stock)                                # the stock, across the arms
    for z in (-6.8, 4.8):
        g.box('anchor', (2, 2, 2), (X - 1, -0.5, z), stock)
    for side in (-1, 1):
        g.bar('anchor', (X, -9.4, 0), (X + side * 5, -7.4, 0), stock, 2, 2, (0, 1, 0), over=0.6)
        g.bar('anchor', (X + side * 5, -7.6, 0), (X + side * 7.4, -2.8, 0), stock, 2, 2, (0, 0, 1), over=0.3)
        g.bar('anchor', (X + side * 5, -6, 0), (X + side * 6.8, -2.2, 0), stock, 1, 5, (side, 0, 0))      # the fluke
    return g


def hauler():
    """A helmet diver, broad and slow; the core is behind the glass, the anchor on his right arm."""
    return hauler_body(), infected.glow(A), hauler_growth()


# --- Looks by water: the sunken and the finned as the ice, the open sea and still water have them ------------------------------------------
# Each has a growth of its own, not one for both as on land: what they wear is part of it.

def rimed(c: Canvas) -> Canvas:
    """Snow on whatever faces up and rime below it, as on the frozen of the land; the face stays readable."""
    for cube in LIMBS[:4]:
        p = Part(c, cube)
        for x in range(cube.w):
            for z in range(cube.d):
                p.top(x, z, FROST[7 if h01('snow', cube.name, x, z) < 0.7 else 6])
        for s in range(p.strip_w):
            for y in range(3):
                if h01('rime', cube.name, s, y) < (0.8, 0.35, 0.12)[y] and not (cube is HEAD and p.face_of(s)[0] == 'front' and y > 0):
                    p.strip(s, y, FROST[6])
    return c


def icicles(g: Grown, on: str, at) -> None:
    for x, y, z, h in at:
        g.box(on, (1, h, 1), (x, y - h, z), gem(FROST, 3))


def ice_claws(g: Grown) -> None:
    """Fingers gone to icicles."""
    for on, x in (('right_arm', -7.9), ('left_arm', 4.9)):
        for k, h in enumerate((4.4, 6, 5)):
            g.box(on, (1, h, 1), (x + 1.2 * k, 13 - h, 0.8), gem(FROST, 3), [('x', (x, 13, 1), -12)])
        g.box(on, (5, 2, 5), (x - 0.6 if on == 'right_arm' else x - 1.4, 12.2, -2.5), gem(FROST, 3))


def frozen_sunken():
    """What ran from the mouth is a beard of ice, the hair is spikes, the waders one lump."""
    g = sunken_growth(RIGID, gem(FROST, 3), water=False)
    ice_claws(g)
    icicles(g, 'head', ((-2.1, 25.2, 3.4, 2.4), (-0.9, 25.6, 3.7, 5), (0.3, 25.5, 3.6, 3.4), (1.4, 25.2, 3.4, 1.6)))
    icicles(g, 'belly', ((-5.6, 11.6, 4, 3), (-3, 11.4, 5.4, 4), (-0.6, 11.4, 6.1, 2), (1.6, 11.4, 5.3, 5), (4.4, 11.6, 3.6, 3), (-3.6, 11.2, -3.2, 4), (2, 11.2, -3.2, 3)))
    g.box('left_arm', (4, 4, 4), (4.4, 21.4, -2), gem(FROST, 4), [('z', (6, 22, 0), -22)])
    g.box('left_arm', (2, 4, 2), (6, 23.6, -1.4), gem(FROST, 4), [('z', (6, 22, 0), -30)])
    return rimed(sunken_body(RIGID)), infected.glow(A), g


def frozen_finned():
    """Sheathed in ice down the back, in ridges, the hose stiff with it."""
    g = Grown()
    mask(g, RIGID)
    flipper(g, RIGID)
    hose(g, FROSTED)
    ice_claws(g)
    icicles(g, 'hose_1', ((-0.6, 15.4, -7, 3), (0.8, 14, -7.8, 4)))
    icicles(g, 'hose_2', ((0.4, 9.8, -9.4, 4), (1.6, 7.6, -9.6, 3)))
    icicles(g, 'head', ((-2.6, 24.4, 3.4, 2), (-1.4, 24.4, 3.6, 4), (-0.2, 24.4, 3.5, 3)))
    icicles(g, 'body', ((-3.6, 12.6, 1.8, 3), (0.8, 12.6, 2, 2), (2.8, 12.6, 1.8, 4)))
    for x, y, h, lean in ((-4.4, 20.6, 6, 26), (2.4, 20.4, 7, -24)):
        g.box('body', (2, h, 2), (x, y, -3.4), gem(FROST, 4), [('z', (x + 1, y, 0), lean), ('x', (0, y, -3), -28)])
    g.box('head', (3, 3, 2), (-1.4, 31.4, -3.4), gem(FROST, 4), [('x', (0, 31, -3), -30)])
    g.box('head', (1, 3, 1), (2, 31.6, -1), gem(FROST, 4))
    g.box('left_leg', (3, 3, 1), (0.6, 5.4, 1.7), gem(FROST, 3))
    return rimed(finned_body(RIGID)), infected.glow(A), g


OUT = {'WEST': (-1, 0, 0), 'EAST': (1, 0, 0), 'NORTH': (0, 0, 1), 'SOUTH': (0, 0, -1), TOP: (0, 1, 0)}


def barnacle(g: Grown, on: str, out: str, at, big: bool = True) -> None:
    """A barnacle on the surface that faces ``out``, its middle ``at``: a pale cone, dark where it opens."""
    w, deep = (3, 2) if big else (2, 1)
    n = OUT[out]

    def paint(t: Texel):
        n = h01('barnacle', at, t.face, t.i, t.j)
        if t.face == out:
            corner = big and t.i in (0, 2) and t.j in (0, 2)
            return SHELL[1] if (t.i, t.j) == ((1, 1) if big else (1, 0)) else SHELL[(3 if corner else 5) + (n > 0.6)]
        return SHELL[4 - (t.i % 2) * 2 + (n > 0.8)]
    size = tuple(deep if a else w for a in n)
    low = tuple(c - s / 2 + a * (deep / 2 - 0.4) for c, s, a in zip(at, size, n))
    g.box(on, size, low, paint)


def mussels(g: Grown, on: str, at, lean: float = 0) -> None:
    """Three of them, on end, in a bunch."""
    for k, (dx, dy, dz) in enumerate(((0, 0, 0), (-0.7, -1.4, 1.2), (0.3, 0.9, 1.9))):
        x, y, z = at[0] + dx, at[1] + dy, at[2] + dz
        g.box(on, (1, 3, 2), (x, y, z), lambda t: MUSSEL[4 if t.j == 0 else 2 + (t.i == 0) - (t.j == t.h - 1)], [('z', (x, y, 0), lean + 14 * (k - 1)), ('x', (x, y, z), 16 * (k - 1))])


def oyster(g: Grown, on: str, size, at, turns=()) -> None:
    """A flat shell in layers, its lip pale, no corner square."""
    def paint(t: Texel):
        if t.w > 2 and t.h > 2 and (t.i, t.j) in ((0, 0), (t.w - 1, t.h - 1)):
            return None
        return SHELL[5 if t.j == 0 or t.i == t.w - 1 else 2 + (t.j % 2) + (h01('oyster', at, t.face, t.i, t.j) > 0.7)]
    g.box(on, size, at, paint, turns)


def crusted(c: Canvas) -> Canvas:
    """The right half of a body grown over: grey-white, thick at the side, thinning out towards the middle."""
    for cube in LIMBS:
        p = Part(c, cube)
        for s, y in p.each_strip():
            face, x = p.face_of(s)
            half = 0.8 if face == 'right' else 0 if face == 'left' else (x if face == 'front' else cube.w - 1 - x) / cube.w
            much = {RIGHT_ARM: 0.55, LEFT_ARM: 0, RIGHT_LEG: 0.45, LEFT_LEG: 0}.get(cube, 0.75 * max(0, 1 - 2.1 * half) if face != 'right' else 0.7)
            if cube is HEAD and face == 'front' and (y < 4 or x > 3):
                much = 0
            if h01('crust', cube.name, s // 2, y // 2) < much:
                n = h01('crust', 'shade', s, y)
                p.strip(s, y, SHELL[1] if n < 0.2 else SHELL[2 + int(n * 3)])
        if cube in (HEAD, BODY, RIGHT_ARM):
            for x in range(cube.w if cube is RIGHT_ARM else cube.w // 2):
                for z in range(cube.d):
                    if h01('crust', 'top', cube.name, x // 2, z // 2) < 0.7:
                        p.top(x, z, SHELL[3 + int(h01('crust', 'top 2', x, z) * 3)])
    return c


def grown_over(g: Grown, side: float, front: float, leg: float) -> None:
    """Shells on the right side: ``side``, ``leg``: how far out the trunk and the leg reach; ``front``: how far the trunk does."""
    for at, big in (((-3.6, 32, 1.6), True), ((-1.6, 32, -1.8), True), ((-3.4, 32, -2.4), False), ((-0.6, 32, 1.4), False)):
        barnacle(g, 'head', TOP, at, big)
    for at, big in (((-4, 29.6, 0.6), True), ((-4, 26.2, -1.6), False)):
        barnacle(g, 'head', 'WEST', at, big)
    barnacle(g, 'head', 'NORTH', (-2.9, 25.9, 4)), barnacle(g, 'head', 'NORTH', (-3.2, 28.2, 4), False)      # over the eye and the cheek
    mussels(g, 'head', (-5, 23.6, -1.4), 12)
    # A heap of them on the shoulder.
    oyster(g, 'right_arm', (5, 2, 6), (-8.8, 23.4, -3))
    oyster(g, 'right_arm', (5, 5, 1), (-9, 20.4, 1.9), [('z', (-6, 22, 0), 12), ('x', (0, 21, 2), -10)])
    for at, big in (((-7.4, 25.4, 0.8), True), ((-5.4, 25.4, -1.4), True), ((-8, 25.4, -1.8), False)):
        barnacle(g, 'right_arm', TOP, at, big)
    for at, big in (((-8.2, 20.6, -0.4), True), ((-8, 17, 0.9), False), ((-8, 14.8, -0.6), True)):
        barnacle(g, 'right_arm', 'WEST', at, big)
    barnacle(g, 'right_arm', 'NORTH', (-6.6, 17.6, 2)), barnacle(g, 'right_arm', 'SOUTH', (-6.4, 20, -2)), barnacle(g, 'right_arm', 'SOUTH', (-6.6, 16.4, -2), False)
    mussels(g, 'right_arm', (-8.8, 21.4, -2.4), 24)
    # The trunk, and down the leg.
    for y, big in ((21, False), (15.2, True)):
        barnacle(g, 'body', 'NORTH', (-2.6 if big else -3.2, y, front if y < 18 else 2.4 if front < 3 else 4), big)
    oyster(g, 'body', (4, 4, 1), (-side + 0.4, 12.8, front - 0.6), [('z', (-side + 2, 14, 0), -18)])
    barnacle(g, 'body', 'SOUTH', (-2.4, 20.6, -2)), barnacle(g, 'body', 'SOUTH', (-3, 14.2, -2 if front < 3 else -3.4)), barnacle(g, 'body', 'SOUTH', (-0.4, 17.4, -2.2 if front < 3 else -2.9), False)
    for y, z, big in ((9.4, -0.4, True), (5.6, 0.8, False)):
        barnacle(g, 'right_leg', 'WEST', (-leg, y, z), big)
    barnacle(g, 'right_leg', 'NORTH', (-leg + 1.6, 7.8, 2.4)), mussels(g, 'right_leg', (-leg - 0.4, 2.6, -0.6), 10)


def barnacled_sunken():
    """One side of him has been a pier for years: barnacles, oysters, mussels, up into the face."""
    g = sunken_growth()
    grown_over(g, 6.5, 6.4, 5)
    return crusted(sunken_body()), infected.glow(A), g


def barnacled_finned():
    g = finned_growth()
    grown_over(g, 4, 2, 3.9)
    return crusted(finned_body()), infected.glow(A), g


WEED_AT = ((-3.8, -3.4, 9), (-1.8, -3.8, 13), (0.8, -3.6, 11), (2.4, -2.8, 8), (-3.6, -0.8, 12), (-1.2, -1.2, 16), (1.2, -0.8, 14), (2.8, 0.4, 9), (-2.6, 1.4, 8), (0.2, 1.6, 10))


def weed(g: Grown, back: float, long: float = 1) -> None:
    """Kelp for hair, ``long`` of its length, up as in the water, leaning ``back`` degrees; and hung with it over shoulders, arms
    and hips."""
    g.bone('hair', 'head', (0, 31.5, 0))
    lean = [('x', (0, 31.5, 0), -back)] if back else []
    for i, (x, z, h) in enumerate(WEED_AT):
        y, half = 31, h * 0.5 * long
        drift = 0.9 + 0.3 * (i % 3)
        g.box('hair', (2, half, 1), (x - 0.4, y, z), blade(KELP, f'weed {i}'), lean)
        g.box('hair', (2 if i % 3 else 1, half + 0.3, 1), (x + drift, y + half - 0.3, z + 0.3), blade(KELP, f'tip {i}'), [('z', (x + drift, y + half, 0), -9 - 4 * (i % 3)), *lean])
    for on, x, y, z, w, h, d in (('body', -5.2, 25, 2.4, 3, 9, 1), ('body', 1.6, 25, 2.2, 3, 12, 1), ('body', -1.2, 22, 2.6, 2, 6, 1), ('body', -4.4, 25, -4, 3, 13, 1), ('body', 1.4, 25, -3.8, 3, 10, 1),
                                 ('body', -1.4, 24, -4.2, 2, 15, 1), ('right_arm', -8.8, 24.6, -1.6, 1, 11, 3), ('left_arm', 7.8, 24.6, -1, 1, 8, 3), ('right_arm', -7, 18, 1.8, 2, 7, 1),
                                 ('left_arm', 5, 16.6, 1.9, 2, 6, 1)):
        g.box(on, (w, h, d), (x, y - h, z), blade(KELP, f'hung {x} {z}'))
    for on, size, at in (('body', (3, 1, 6), (-5.3, 24.5, -3.4)), ('body', (3, 1, 6), (1.7, 24.5, -3.3)), ('right_arm', (6, 1, 3), (-8.9, 24.2, -1.7)),
                         ('left_arm', (5, 1, 3), (3.9, 24.2, -1.1)), ('right_arm', (3, 1, 4), (-7.6, 24.9, -2.6)), ('left_arm', (2, 1, 5), (5, 24.8, -2.2))):
        g.box(on, size, at, lump(KELP, 3, f'over {at}', rough=0.9))                    # where it lies over the shoulders


def weedy(c: Canvas) -> Canvas:
    silt(c, LIMBS, 'weed', (KELP[2], KELP[3], KELP[4]), 0.3)
    head = Part(c, HEAD)
    for s, y in head.each_strip():
        if head.face_of(s)[0] != 'front' or y == 0:
            head.strip(s, y, KELP[2 + int(h01('scalp', s, y) * 2)])
    for x in range(8):
        for z in range(8):
            head.top(x, z, KELP[2 + int(h01('scalp', 'top', x, z) * 3)])
    return c


def weeded_sunken():
    """Standing among the weed there is nothing to tell him from it."""
    g = sunken_growth(hair=False)
    weed(g, 0, 0.5)
    for x, h in ((-5.4, 6), (-2.6, 4), (3.2, 7)):                                    # out of the belt
        g.box('belly', (2, h, 1), (x, 18.2 - h, 6.7 if abs(x) < 4 else 5.8), blade(KELP, f'belt {x}'))
    return weedy(sunken_body()), infected.glow(A), g


def weeded_finned():
    """The weed streams back from the head, so that it trails when he swims."""
    g = finned_growth()
    weed(g, 38, 0.75)
    return weedy(finned_body()), infected.glow(A), g


def tangled() -> Canvas:
    """The effect's icon (``apoc_mobs:tangled``): a hand's breadth of weed wound round an ankle."""
    c = Canvas(18, 18)
    for y in range(18):                                                              # the leg
        for x in range(6, 12):
            c.put(x, y, DROWNED[2 if x == 6 else 4 if x < 9 else 3 if x < 11 else 1])
    for k, (y0, lean) in enumerate(((3, 0.35), (8, -0.3), (13, 0.3))):               # three turns of it, in front of the leg
        for x in range(2, 16):
            y = round(y0 + lean * (x - 8.5) * 0.7)
            for dy, tone in ((-1, 5), (0, 4), (1, 2)):
                if dy == 1 and (x + k) % 5 == 0 or not 0 <= y + dy < 18:
                    continue
                c.put(x, y + dy, KELP[tone - (x in (2, 15))])
    for x, y in ((3, 6), (2, 7), (14, 11), (15, 12), (14, 6), (15, 5), (3, 15), (2, 16)):   # its loose ends
        c.put(x, y, KELP[3])
    return c


# --- Into the mod -------------------------------------------------------------------------------------------------------------------------

@dataclass(frozen=True)
class Kind:
    id: str
    draw: Callable[[], tuple[Canvas, Canvas, Grown]]       # the body, its glow, what grows on it
    size: int = 128                                        # the growth's sheet


KINDS = (Kind('sunken', sunken), Kind('finned', finned, 64), Kind('floater', floater), Kind('lurer', lurer), Kind('hauler', hauler))
LOOKS = (Kind('sunken_frozen', frozen_sunken), Kind('sunken_barnacled', barnacled_sunken), Kind('sunken_weeded', weeded_sunken),
         Kind('finned_frozen', frozen_finned, 64), Kind('finned_barnacled', barnacled_finned), Kind('finned_weeded', weeded_finned))


def grown() -> dict[str, tuple[Grown, int]]:
    """Their growths by name, painted (which places them on their sheets), as ``strains.java`` takes them."""
    out = {}
    for kind in KINDS + LOOKS:
        growth = kind.draw()[2]
        growth.model.paint(kind.size)
        out[kind.id] = growth, kind.size
    return out


def export(root) -> list:
    """For every kind and look the body's sheets and the growth's; a look by water wears its kind's outer layer, as the land's do."""
    from .export import assets
    out = assets(root, 'mobs', 'apoc_mobs') / 'textures/entity/infected'
    files = []
    for kind in KINDS + LOOKS:
        body, glow, growth = kind.draw()
        sheet, lit = growth.model.paint(kind.size)
        layers = (('', body), ('_glow', glow), ('_glow_flash', whiten(glow)), ('_growth', sheet), ('_growth_glow', lit))
        files += [c.save(out / f'{kind.id}{suffix}.png') for suffix, c in layers]
        if kind in KINDS:
            files.append(Canvas(64, 64).save(out / f'{kind.id}_outer.png'))
    files.append(tangled().save(out.parents[1] / 'mob_effect/tangled.png'))
    return files
