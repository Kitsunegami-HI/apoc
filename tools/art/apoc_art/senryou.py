"""apoc-trade's 千両屋 (Senryō-ya, 千两屋): the shopkeeper's loud yellow kei truck, its cargo box opened on the left
side as a yatai (屋台) street stall, and the stall's fixtures.

The truck is one block, ``senryou_truck``, three cells wide, five high and seven long; each cell shows its piece of the
whole model (as the facility's wrecked vehicles do, ``vehicle.py``). It is drawn whole, as boxes in its own pixels: x
across from its left (the shop side) to its right, y up from the ground, z back from the nose; facing north its left is
the west. Every box is cut along the cells, and each piece goes to the cell it lies in. A few cells are left to the
fixtures, which are blocks of their own, and to the aisle the shopkeeper stands in (``senryou_layout.FREE``): what of
the truck lies in one of those goes to the nearest cell next door, as a model may reach a block out of its own cube.
Cells nothing lies in are left out of the truck altogether. Cell index, the block state's ``part``: x + 3 * (y + 5 * z).

  body        cab-over kei cab, a cargo box behind it; yellow, a teal band under a red stripe that sweeps up the cab
              door, paw prints, the fish-bone logo (her hairpin), 千両屋 in big teal letters on the right of the box,
              down the left rear door, and on a sign over the cab
  front       black bull bar with a winch and red tow hooks, round headlights, a snorkel, four lamps on the cab's rack
  roof        a rack with crates, jerry cans, a rope and a rolled tarp behind the magic lantern, which stands at
              its front
  shop side   the side panel lifted for an awning (a lit strip under it, a teal valance, struts), a wooden counter
              on brackets with a scale, an abacus, a menu board and an oil lamp on it; shelves of goods behind,
              dried fish hanging at the back
  back        two doors between fixed panels under a header (千両屋 down the left one), a step under them with the
              number plate, a ladder up to the rack. With the block state's ``open`` they stand swung out square to
              the back, and one walks in over the step; a cell that looks other then has a ``part_<n>_open`` model

The fixtures, where ``senryou_layout.FIXTURES`` puts them: the maneki-neko (招财猫) on the counter, three noren (暖帘)
panels 千 両 屋, red chōchin (提灯) at both ends of the awning and one inside, and the magic crystal lantern (魔晶提灯)
on the roof. The lanterns and the crystal are lit faces and give light as blocks; the truck's own lamps are only paint.

The counter top is half a block up a cell (the box's floor is at 12, the counter at 24, so a customer on the ground has
it at chest height and the shopkeeper inside at her waist): the maneki-neko stands in the cell over it, and her ``low``
model sits half a block down onto it.

``preview(root, out)`` renders what was exported, as the template sets it, without the game (development only).
"""
from __future__ import annotations

import json
import math
from dataclasses import dataclass, field
from pathlib import Path

from PIL import Image

from . import palette as P
from .arkkit import bevelled
from .blockmodel import Block, Painter, Tx, no_flicker
from .merchants import BRASS, SCARLET, SNOW
from .px import CLEAR, Colour, h01, mix
from .senryou_layout import CELLS, FIXTURES, FREE, part

NS = 'apoc_trade:block/'
TRUCK = 'senryou_truck'

# --- Colours ---------------------------------------------------------------------------------------------------------

YELLOW = P.ramp('senryou_yellow', '#3d2408', '#6e430d', '#a06714', '#cc8c1d', '#e5aa2b', '#f3c445', '#fadd7c', '#fdf0bd')
TEAL = P.ramp('senryou_teal', '#0a2326', '#11393c', '#185052', '#21696a', '#2c8381', '#44a099', '#70bdb3')
RED = SCARLET
NOREN = P.ramp('noren', '#08171a', '#0e2629', '#153539', '#1c4549', '#25575a', '#336b6c', '#4b8584')
CREAM = P.ramp('cream', '#7b6f57', '#9c8f73', '#bcae8f', '#d6c9a8', '#e8dcbd', '#f4ead0', '#fbf5e6')
INK = P.CHARCOAL
ALU = P.ramp('alu', '#3e4248', '#5b6067', '#7c8189', '#9ea3a9', '#bfc3c7', '#dcdfe1', '#f1f2f3')
GLASS = P.ramp('cab_glass', '#0c131a', '#152029', '#1f2f3b', '#2b4251', '#3f5d6d', '#66899a', '#a7c4cd')
OAK = P.ramp('counter_oak', '#2e180b', '#4b2912', '#6b3d1b', '#8b5427', '#a96d37', '#c48a4d', '#dcab72')
PLY = P.ramp('ply', '#5c4630', '#7a5e40', '#977753', '#b29168', '#c9aa80', '#dcc39c', '#ebd9b9')
ARMY = P.ramp('army', '#1a1f12', '#273019', '#364222', '#47552d', '#5a6a39', '#718348', '#8d9e62')
KHAKI = P.ramp('khaki', '#3b3420', '#564c30', '#726542', '#8d7f55', '#a69869', '#bdb081', '#d3c79c')
AMBER = P.ramp('lamp_amber', '#6a3206', '#a45a0d', '#d98a1c', '#f6b23a', '#ffd36e', '#ffeaa8', '#fff8e0')
PAPER = P.ramp('chochin', '#3d0a0b', '#6a1312', '#9c1f17', '#cc3220', '#ec5630', '#fb8a48', '#ffc27a', '#ffe6b0')
CYAN = P.ramp('mana_cyan', '#06262e', '#0b4552', '#0f6b7c', '#1798a8', '#35c4cf', '#7de6e8', '#c9fbf8', '#f2fffe')

WHITE = SNOW[5]

# --- Pixel art -------------------------------------------------------------------------------------------------------

GLYPHS = {
    # 千 両 屋, 11 by 11, one texel strokes (after a 12 px gothic face, cleaned up by hand).
    'sen': ['.......XX..',
            '.XXXXXX....',
            '.....X.....',
            '.....X.....',
            '.....X.....',
            'XXXXXXXXXXX',
            '.....X.....',
            '.....X.....',
            '.....X.....',
            '.....X.....',
            '.....X.....'],
    'ryo': ['XXXXXXXXXXX',
            '.....X.....',
            '.....X.....',
            'XXXXXXXXXXX',
            'X....X....X',
            'X..X.X.X..X',
            'X..X.X.X..X',
            'X..X.X.X..X',
            'X..XXXXX..X',
            'X.........X',
            'X........XX'],
    'ya': ['.XXXXXXXXX.',
           '.X.......X.',
           '.XXXXXXXXX.',
           '.X.........',
           '.XXXXXXXXXX',
           '.X..X...X..',
           '.X.XXXXX.X.',
           '.X....X....',
           '.X.XXXXXXX.',
           'X.....X....',
           'X.XXXXXXXXX'],
}
NAME = ('sen', 'ryo', 'ya')

PAW = ['..X.X..',
       'X.X.X.X',
       'X.....X',
       '..XXX..',
       '.XXXXX.',
       '.XXXXX.',
       '..XXX..']
PAW_SMALL = ['.X.X.',
             'X...X',
             '.XXX.',
             '.XXX.']
FISH = ['.XX....X.X.X.X...X',
        'XXXX...X.X.X.X..XX',
        'X.XXXXXXXXXXXXXXX.',
        'XXXX...X.X.X.X..XX',
        '.XX....X.X.X.X...X']
FISH_SMALL = ['.XX..X.X.X...X',
              'XXXX.X.X.X..XX',
              'X.XXXXXXXXXXX.',
              'XXXX.X.X.X..XX',
              '.XX..X.X.X...X']
WAKABA = ['YYGG', 'YYGG', 'YYGG', '.YG.']        # the beginner's mark, yellow and green


class Surface:
    """A picture of one side of the truck where it lies: (a, b) are that side's two world axes in pixels (z and y on
    the sides, x and y front and back, x and z on top). Drawing works in those coordinates; {@link #stamp} lays pixel
    art the way its viewer reads it."""

    def __init__(self, a0: int, a1: int, b0: int, b1: int, fill: Colour):
        self.a0, self.b0, self.w, self.h = a0, b0, a1 - a0, b1 - b0
        self.px = [[fill] * self.w for _ in range(self.h)]

    def at(self, a: float, b: float) -> Colour:
        i, j = math.floor(a) - self.a0, math.floor(b) - self.b0
        return self.px[max(0, min(self.h - 1, j))][max(0, min(self.w - 1, i))]

    def put(self, a: int, b: int, c: Colour | None) -> None:
        i, j = a - self.a0, b - self.b0
        if c is not None and 0 <= i < self.w and 0 <= j < self.h:
            self.px[j][i] = c

    def rect(self, a0: int, a1: int, b0: int, b1: int, c) -> None:
        """Fills a0 <= a < a1, b0 <= b < b1; {@code c} a colour or a function of (a, b)."""
        for b in range(b0, b1):
            for a in range(a0, a1):
                self.put(a, b, c(a, b) if callable(c) else c)

    def stamp(self, rows: list[str], legend: dict[str, Colour], a: int, b: int, da: int = 1, db: int = -1,
              scale: int = 1) -> None:
        """Pixel art from its top left at (a, b): columns go along {@code da}, rows along {@code db}."""
        for r, row in enumerate(rows):
            for col, ch in enumerate(row):
                if ch in legend:
                    for k in range(scale):
                        for m in range(scale):
                            self.put(a + (col * scale + k) * da, b + (r * scale + m) * db, legend[ch])


def speckle(c: Colour, ramp, base: int, seed: str, a: int, b: int, rate: float = 0.012) -> Colour:
    """Paint seldom quite even: a texel a shade off now and then."""
    v = h01('senryou', seed, a, b)
    if v < rate / 2:
        return ramp[base - 1]
    if v < rate:
        return ramp[base + 1]
    return c


# --- The truck's sides ------------------------------------------------------------------------------------------------

LENGTH, BOX_FRONT, BOX_BACK = 112, 31, 110
FLOOR, COUNTER, LINTEL, ROOF = 12, 24, 61, 64
CAB_FRONT, GLASS_FRONT, CAB_BACK, CAB_TOP = 4, 6, 30, 46
OPEN = (36, 105)                                   # the shop's opening along z, between its posts
DOOR = (8, 40)                                     # the rear doors along x, between the fixed panels at the back
DOOR_TOP = 60                                      # and their top; the header over them to the roof
SWING = 16                                         # how far a door leaf reaches back from its hinge, swung open
WHEELS = (16, 88)                                  # the axles along z


def stripe_low(z: float) -> int:
    """Where the red stripe starts on the cab: it sweeps up from the box's (20) to the front (26)."""
    return 20 + round(max(0.0, min(26.0, CAB_BACK - z)) * 6 / 26)


def yellow_at(seed: str):
    return lambda a, b: speckle(YELLOW[4], YELLOW, 4, seed, a, b)


def side(right: bool) -> Surface:
    """Either side as it is painted: (z, y)."""
    s = Surface(0, LENGTH, 0, 80, CLEAR)
    seed = 'r' if right else 'l'
    # The cab: yellow over teal, the red stripe sweeping up to the front; the step under the door.
    for z in range(CAB_FRONT, CAB_BACK + 1):
        lo = stripe_low(z)
        s.rect(z, z + 1, 8, CAB_TOP, lambda a, b: TEAL[3] if b < lo else RED[3] if b < lo + 2 else
               speckle(YELLOW[4], YELLOW, 4, seed + 'c', a, b))
        s.put(z, lo + 1, RED[4])
        s.put(z, lo - 1, TEAL[2])
    s.rect(CAB_FRONT, CAB_BACK + 1, 8, 9, INK[1])
    s.rect(CAB_FRONT, CAB_BACK + 1, CAB_TOP - 1, CAB_TOP, YELLOW[6])
    s.rect(CAB_FRONT, CAB_BACK + 1, CAB_TOP - 2, CAB_TOP - 1, YELLOW[3])
    # The wheel well round the front wheel.
    for z in range(CAB_FRONT, CAB_BACK + 1):
        for y in range(8, 16):
            if math.hypot(z + 0.5 - WHEELS[0], y + 0.5 - 6) < 8.2:
                s.put(z, y, INK[0] if math.hypot(z + 0.5 - WHEELS[0], y + 0.5 - 6) < 7.4 else INK[2])
    # The door: its seams, the handle, the window with its rubber, a headrest behind the glass.
    for y in range(9, CAB_TOP - 2):
        s.put(9, y, YELLOW[2] if y >= stripe_low(9) + 2 else TEAL[1] if y < stripe_low(9) else RED[1])
        s.put(28, y, YELLOW[2] if y >= stripe_low(28) + 2 else TEAL[1] if y < stripe_low(28) else RED[1])
    s.rect(24, 27, 28, 29, INK[1])
    s.rect(24, 27, 29, 30, ALU[4])
    s.rect(10, 27, 31, 43, INK[1])
    s.rect(11, 26, 32, 42, lambda a, b: GLASS[5] if (a - b) % 13 in (0, 1) else GLASS[3] if b > 38 else GLASS[2])
    s.rect(17 if right else 19, 21 if right else 23, 34, 39, GLASS[1])
    # The fish-bone logo on the door's teal, white, its head to the front.
    s.stamp(FISH, {'X': WHITE}, 10, 16)
    # The box: teal band, red stripe, yellow; its floor's edge dark, corners in a deeper yellow.
    s.rect(BOX_FRONT, BOX_BACK, 10, 12, INK[2])
    s.rect(BOX_FRONT, BOX_BACK, 12, 20, lambda a, b: speckle(TEAL[3], TEAL, 3, seed + 't', a, b))
    s.rect(BOX_FRONT, BOX_BACK, 12, 13, TEAL[2])
    s.rect(BOX_FRONT, BOX_BACK, 20, 22, RED[3])
    s.rect(BOX_FRONT, BOX_BACK, 21, 22, RED[4])
    s.rect(BOX_FRONT, BOX_BACK, 22, ROOF, yellow_at(seed + 'b'))
    s.rect(BOX_FRONT, BOX_BACK, ROOF - 2, ROOF, YELLOW[5])
    s.rect(BOX_FRONT, BOX_BACK, ROOF - 1, ROOF, YELLOW[6])
    for z in (BOX_FRONT, BOX_BACK - 1):
        s.rect(z, z + 1, 12, ROOF - 1, lambda a, b: YELLOW[2] if b >= 22 else TEAL[1] if b < 20 else RED[1])
    if right:
        # Panel seams, 千両屋 in big letters, paw prints on the band, the fuel filler.
        for z in range(BOX_FRONT + 13, BOX_BACK - 6, 13):
            s.rect(z, z + 1, 22, ROOF - 2, YELLOW[3])
        a = BOX_BACK - 5                            # read from the back: z runs right to left on this side
        for name in NAME:
            s.stamp(GLYPHS[name], {'X': YELLOW[2]}, a - 1, 55, da=-1, scale=2)       # a shadow, down and to the right
            s.stamp(GLYPHS[name], {'X': TEAL[1]}, a, 56, da=-1, scale=2)
            a -= 25
        for z in range(BOX_BACK - 6, BOX_FRONT + 6, -16):
            s.stamp(PAW, {'X': YELLOW[5]}, z, 19, da=-1)
        s.rect(36, 40, 26, 30, INK[2])
        s.rect(37, 39, 27, 29, ALU[3])
    else:
        # Under the counter: paw prints on the band. The posts and the lintel round the opening.
        for z in range(BOX_FRONT + 7, BOX_BACK - 8, 16):
            s.stamp(PAW, {'X': YELLOW[3]}, z, 19)
        for z0, z1 in ((BOX_FRONT, OPEN[0]), (OPEN[1], BOX_BACK)):
            s.rect(z0, z1, COUNTER, LINTEL, yellow_at('post'))
        s.rect(OPEN[0] - 1, OPEN[0], COUNTER, LINTEL, YELLOW[3])
        s.rect(OPEN[1], OPEN[1] + 1, COUNTER, LINTEL, YELLOW[3])
        s.rect(OPEN[0], OPEN[1], LINTEL, ROOF - 2, YELLOW[4])
        s.rect(OPEN[0], OPEN[1], LINTEL, LINTEL + 1, YELLOW[3])
    # A round sticker on the door, under its window.
    s.rect(13, 16, 27, 30, CREAM[6])
    s.put(14, 28, RED[3])
    return s


def front() -> Surface:
    """The front as it is painted: (x, y). The viewer reads it with x running right to left."""
    s = Surface(0, 48, 0, 80, CLEAR)
    lo = stripe_low(CAB_FRONT)
    s.rect(0, 48, 8, 31, lambda a, b: TEAL[3] if b < lo else RED[3] if b < lo + 2 else speckle(YELLOW[4], YELLOW, 4, 'f', a, b))
    s.rect(0, 48, 8, 9, INK[1])
    s.rect(0, 48, 30, 31, YELLOW[6])
    # Grille: black slats, a paw in the middle; indicators by the headlights; the headlights' recesses.
    s.rect(16, 32, 12, 24, INK[1])
    for y in (13, 15, 17, 19, 21):
        s.rect(17, 31, y, y + 1, INK[3])
    s.stamp(PAW_SMALL, {'X': YELLOW[5]}, 26, 22, da=-1)
    for x0 in (1, 44):
        s.rect(x0, x0 + 3, 16, 20, AMBER[3])
        s.rect(x0, x0 + 3, 19, 20, AMBER[5])
    for cx in (8.5, 39.5):
        for x in range(int(cx) - 5, int(cx) + 6):
            for y in range(13, 25):
                if math.hypot(x + 0.5 - cx, y + 0.5 - 18.5) < 4.6:
                    s.put(x, y, INK[1])
    # The box's front over the cab: a cream sign with 千両屋; the box's edges.
    s.rect(0, 48, 31, ROOF, yellow_at('bf'))
    s.rect(0, 48, ROOF - 1, ROOF, YELLOW[6])
    s.rect(0, 1, 11, ROOF, YELLOW[2])
    s.rect(47, 48, 11, ROOF, YELLOW[2])
    s.rect(4, 44, 50, ROOF - 1, CREAM[5])
    s.rect(4, 44, 50, 51, CREAM[3])
    s.rect(4, 5, 50, ROOF - 1, CREAM[3])
    s.rect(43, 44, 50, ROOF - 1, CREAM[3])
    a = 41
    for name in NAME:
        s.stamp(GLYPHS[name], {'X': TEAL[1]}, a - 1, 61, da=-1)
        a -= 13
    # The windshield, its rubber, the wipers; the steering wheel on the right (the viewer's left).
    s.rect(3, 45, 30, CAB_TOP - 2, YELLOW[4])
    s.rect(4, 44, 31, 43, INK[1])

    def screen(a, b):
        if (a + b) % 17 in (0, 1, 2) and b > 34:
            return GLASS[5]
        return GLASS[3] if b > 39 else GLASS[2]
    s.rect(5, 43, 32, 42, screen)
    s.rect(30, 39, 33, 34, INK[0])
    s.rect(29, 31, 34, 37, INK[0])
    s.rect(38, 40, 34, 37, INK[0])
    for x0 in (10, 28):
        s.rect(x0, x0 + 9, 32, 33, INK[0])
    s.rect(3, 45, CAB_TOP - 2, CAB_TOP, YELLOW[5])
    return s


def back() -> Surface:
    """The back as it is painted: (x, y), read left to right."""
    s = Surface(0, 48, 0, 80, CLEAR)
    s.rect(0, 48, 10, 12, INK[2])
    s.rect(0, 48, 12, 20, lambda a, b: speckle(TEAL[3], TEAL, 3, 'bt', a, b))
    s.rect(0, 48, 20, 22, RED[3])
    s.rect(0, 48, 21, 22, RED[4])
    s.rect(0, 48, 22, ROOF, yellow_at('bk'))
    s.rect(0, 48, ROOF - 1, ROOF, YELLOW[6])
    # The box's corners; the two doors between the fixed panels, under the header: their edges, the seam between them.
    s.rect(0, 1, 12, ROOF - 1, YELLOW[2])
    s.rect(47, 48, 12, ROOF - 1, YELLOW[2])
    for x in (DOOR[0], 23, 24, DOOR[1] - 1):
        s.rect(x, x + 1, 12, DOOR_TOP, INK[2])
    s.rect(DOOR[0], DOOR[1], DOOR_TOP - 1, DOOR_TOP, YELLOW[2])
    s.rect(DOOR[0], DOOR[1], DOOR_TOP, DOOR_TOP + 1, YELLOW[3])
    # 千両屋 down the left door, as one writes it in Japan; a paw and the fish on the right one.
    y = DOOR_TOP - 2
    for name in NAME:
        s.stamp(GLYPHS[name], {'X': TEAL[1]}, DOOR[0] + 2, y)
        y -= 12
    s.stamp(PAW, {'X': TEAL[2]}, 29, 56)
    s.stamp(FISH_SMALL, {'X': TEAL[1]}, 25, 46)
    s.stamp(WAKABA, {'Y': (240, 205, 40, 255), 'G': (40, 150, 70, 255)}, 33, 31)
    # Hinges on the doors' outer edges, a lock rod and a handle each by the seam.
    for x in (DOOR[0], DOOR[1] - 1):
        for y in (18, 36, 54):
            s.rect(x, x + 1, y, y + 3, ALU[3])
    for x in (22, 25):
        s.rect(x, x + 1, 13, DOOR_TOP - 1, ALU[3])
        s.rect(x - 1, x + 2, 34, 36, ALU[4])
    s.rect(18, 21, 35, 36, INK[1])
    s.rect(27, 30, 35, 36, INK[1])
    # Tail lights in the fixed panels' corners.
    for x0 in (1, 42):
        s.rect(x0, x0 + 5, 13, 19, RED[2])
        s.rect(x0, x0 + 5, 16, 19, RED[4])
        s.rect(x0, x0 + 5, 13, 15, AMBER[3])
    return s


def top() -> Surface:
    """The roofs from above: (x, z)."""
    s = Surface(0, 48, 0, LENGTH, CLEAR)
    s.rect(2, 46, CAB_FRONT, BOX_FRONT, YELLOW[4])                   # the ledge round the cab's glass
    s.rect(3, 45, 5, CAB_BACK + 1, lambda a, b: speckle(YELLOW[5], YELLOW, 5, 'tc', a, b))
    s.rect(0, 48, BOX_FRONT, BOX_BACK, lambda a, b: speckle(YELLOW[5], YELLOW, 5, 'tb', a, b))
    for z in range(BOX_FRONT + 13, BOX_BACK, 13):
        s.rect(0, 48, z, z + 1, YELLOW[4])
    s.rect(0, 1, BOX_FRONT, BOX_BACK, YELLOW[6])
    s.rect(47, 48, BOX_FRONT, BOX_BACK, YELLOW[3])
    s.rect(4, 44, CAB_FRONT, GLASS_FRONT, INK[2])          # the cowl under the windshield
    s.rect(9, 11, CAB_FRONT, GLASS_FRONT, INK[0])
    s.rect(27, 29, CAB_FRONT, GLASS_FRONT, INK[0])
    return s


SIDES: dict[str, Surface] = {}


def surfaces() -> dict[str, Surface]:
    if not SIDES:
        SIDES.update(west=side(False), east=side(True), north=front(), south=back(), up=top())
    return SIDES


def body(t: Tx) -> Colour:
    """The painted outside of the truck, cut from its five pictures where the texel is."""
    s = surfaces()
    if t.face in ('west', 'east'):
        return s[t.face].at(t.z, t.y)
    if t.face in ('north', 'south'):
        return s[t.face].at(t.x, t.y)
    if t.face == 'up':
        return s['up'].at(t.x, t.z)
    return INK[1]


# --- Painters for the smaller parts ----------------------------------------------------------------------------------

def flat(c: Colour) -> Painter:
    return lambda t: c


def shaded(ramp, base: int, seed: str = '', rate: float = 0.06) -> Painter:
    """A ramp with lit top and left edges and shaded bottom and right ones, now and then a texel off."""
    def paint(t: Tx) -> Colour:
        i = base + bevelled(t)
        if seed and h01('senryou', seed, t.face, t.i, t.j) < rate:
            i -= 1
        return ramp[i]
    return paint


def tube(ramp, base: int = 2) -> Painter:
    """A round bar: its middle catches the light."""
    def paint(t: Tx) -> Colour:
        n = t.h if t.w > t.h else t.w
        k = t.j if t.w > t.h else t.i
        return ramp[base + (1 if n > 1 and k == 0 else -1 if n > 2 and k == n - 1 else 0)]
    return paint


def planks(ramp, base: int, along: str, seed: str, width: int = 3) -> Painter:
    """Boards: seams every {@code width} texels across them, the grain along."""
    def paint(t: Tx) -> Colour:
        a, b = (t.i, t.j) if along == 'i' else (t.j, t.i)
        if b % width == width - 1:
            return ramp[base - 2]
        return ramp[base + (1 if h01('senryou', seed, b // width, a // 4) < 0.25 else 0) -
                    (1 if h01('senryou', seed + 'g', t.face, t.i, t.j) < 0.08 else 0)]
    return paint


def art(rows: list[str], legend: dict[str, Colour], under: Painter | None = None) -> Painter:
    def paint(t: Tx) -> Colour | None:
        ch = rows[t.j][t.i] if t.j < len(rows) and t.i < len(rows[t.j]) else '.'
        return legend[ch] if ch in legend else under(t) if under else None
    return paint


def wheel_side(cz: float, cy: float, outer: bool) -> Painter:
    """A wheel from the side: a chunky tyre with its tread showing round the edge, a steel rim with holes."""
    def paint(t: Tx) -> Colour | None:
        dz, dy = t.z - cz, t.y - cy
        r = math.hypot(dz, dy)
        if not outer:
            return INK[0] if r > 3 else INK[2]
        ang = math.atan2(dy, dz)
        if r > 5.1:
            return INK[2] if int((ang + math.pi) / (2 * math.pi) * 16) % 2 else INK[0]
        if r > 3.4:
            return INK[1] if r > 4.4 else INK[2]
        if r > 2.9:
            return ALU[1]
        if r < 1.1:
            return ALU[5]
        if 1.6 < r < 2.4 and int((ang + math.pi) / (2 * math.pi) * 8) % 2 == 0:
            return ALU[1]
        return ALU[4] if dy > 0 else ALU[3]
    return paint


def tread(t: Tx) -> Colour:
    """The tyre's running face: lugs across it."""
    k = t.j if t.face in ('north', 'south') else t.i
    lug = (int(t.z) + int(t.y)) % 2 == 0
    return INK[2] if lug and k not in (0, t.w - 1 if t.face in ('up', 'down') else t.h - 1) else INK[0]


def lens(rim: Colour, glass: Colour, shine: Colour, housing: Colour) -> Painter:
    """A round lamp face: a chrome ring, its glass, a glint; the housing's colour in the corners."""
    def paint(t: Tx) -> Colour:
        dx, dy = t.i + 0.5 - t.w / 2, t.j + 0.5 - t.h / 2
        r = math.hypot(dx, dy) / (min(t.w, t.h) / 2)
        if r > 1.05:
            return housing
        if r > 0.72:
            return rim
        return shine if dx < 0 and dy < 0 and r > 0.25 else glass
    return paint


def lit_strip(t: Tx) -> Colour:
    return AMBER[6] if t.i % 6 else AMBER[5]


# --- The truck as boxes -------------------------------------------------------------------------------------------------

@dataclass
class Piece:
    lo: tuple
    hi: tuple
    paint: Painter | dict
    faces: str = 'nsweud'
    lit: bool = False
    turn: tuple | None = None          # (axis, degrees, the point it turns about), in the truck's pixels; kept whole
    owner: tuple | None = None         # the cell a turned box goes to


LETTER = {'n': 'north', 's': 'south', 'w': 'west', 'e': 'east', 'u': 'up', 'd': 'down'}


def box(pieces: list, lo, hi, paint, faces: str = 'nsweud', **kw) -> None:
    pieces.append(Piece(tuple(lo), tuple(hi), paint, faces, **kw))


def wheel(pieces: list, x0: int, cz: int, left: bool) -> None:
    """A wheel round (cz, 6), five wide from x0: an octagon of three boxes."""
    out, inn = ('w', 'e') if left else ('e', 'w')
    sides = {LETTER[out]: wheel_side(cz, 6, True), LETTER[inn]: wheel_side(cz, 6, False), 'all': tread}
    # A front wheel's top shows beside the cab; a rear one's lies in the cargo floor.
    box(pieces, (x0, 0, cz - 3), (x0 + 5, 12, cz + 3), sides, faces='nsweud' if cz < BOX_FRONT else 'nswed')
    for s in (-1, 1):
        z0, z1 = (cz - 5, cz - 3) if s < 0 else (cz + 3, cz + 5)
        box(pieces, (x0, 1, z0), (x0 + 5, 11, z1), sides, faces='nsweud'.replace('n' if s > 0 else 's', ''))
        z0, z1 = (cz - 6, cz - 5) if s < 0 else (cz + 5, cz + 6)
        box(pieces, (x0, 3, z0), (x0 + 5, 9, z1), sides, faces='nsweud'.replace('n' if s > 0 else 's', ''))


def truck_pieces(open_door: bool = False) -> list[Piece]:
    """The truck's boxes, its rear doors shut or swung open."""
    p: list[Piece] = []
    paint_body = body
    under = flat(INK[1])
    inside = shaded(PLY, 5, 'ply', 0.04)

    # --- Running gear: wheels, frame, axles, the floor's underside.
    for cz in WHEELS:
        wheel(p, 1, cz, True)
        wheel(p, 42, cz, False)
        box(p, (6, 4, cz - 1), (42, 6, cz + 1), tube(INK, 1), faces='nsud')
    for x0 in (8, 36):
        box(p, (x0, 5, 6), (x0 + 4, 10, 108), shaded(INK, 2), faces='nswed')
    box(p, (40, 5, 44), (46, 10, 64), {'side': shaded(ALU, 2, 'tank'), 'down': under, 'up': under})     # fuel tank
    box(p, (2, 5, 40), (7, 10, 72), {'west': art(['bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb',
                                                    'bhhbbbbbbbbbbbbbbbbbbbbbbbbbbhhb',
                                                    'bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb',
                                                    'bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb',
                                                    'bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb'],
                                                   {'b': INK[2], 'h': ALU[4]}), 'all': shaded(INK, 2)})   # toolbox
    # --- The cab.
    box(p, (2, 8, CAB_FRONT), (46, 30, BOX_FRONT), {'north': paint_body, 'west': paint_body, 'east': paint_body,
                                                     'up': paint_body, 'down': under, 'south': under})
    box(p, (3, 30, GLASS_FRONT), (45, CAB_TOP - 2, BOX_FRONT), paint_body, faces='nwe')
    box(p, (3, CAB_TOP - 2, 5), (45, CAB_TOP, BOX_FRONT), paint_body, faces='nweud')
    # Bumper, bull bar, winch, tow hooks.
    bar = tube(INK, 2)
    box(p, (1, 6, 2), (47, 11, CAB_FRONT), shaded(INK, 1), faces='nsweud')
    for x0 in (12, 34):
        box(p, (x0, 6, 0), (x0 + 2, 25, 2), bar, faces='nswed')
    box(p, (7, 25, 0), (41, 27, 2), bar, faces='nsweud')
    box(p, (5, 11, 0), (12, 13, 2), bar, faces='nsweud')
    box(p, (14, 11, 0), (34, 13, 2), bar, faces='nsweud')
    box(p, (36, 11, 0), (43, 13, 2), bar, faces='nsweud')
    for x0 in (7, 39):
        box(p, (x0, 13, 0), (x0 + 2, 25, 2), bar, faces='nsweud')
    box(p, (19, 6, 0.5), (29, 10, 2), {'north': art(['dddddddddd', 'dggggggggd', 'dgGgGgGggd', 'dddddddddd'],
                                                     {'d': INK[1], 'g': ALU[2], 'G': ALU[4]}), 'all': shaded(INK, 1)})
    box(p, (23, 7, -0.5), (25, 9, 0.5), flat(ALU[3]))
    for x0 in (8, 38):
        box(p, (x0, 7, 0.5), (x0 + 2, 10, 2), shaded(RED, 3), faces='nsweu')
    # Headlights, as round as boxes go: a cross of two.
    head = lens(ALU[5], CREAM[6], (255, 255, 255, 255), ALU[3])
    for cx in (8.5, 39.5):
        box(p, (cx - 3.5, 15, 3), (cx + 3.5, 22, CAB_FRONT), {'north': head, 'all': flat(ALU[3])}, faces='nweud')
    # Snorkel up the left pillar, a mirror on each door.
    box(p, (0, 14, 7), (2, 47, 9), tube(INK, 2), faces='nsweu')
    box(p, (0, 45, 4), (2, 49, 7), {'north': flat(INK[0]), 'all': tube(INK, 2)}, faces='nsweu')
    for x0, x1 in ((-2, 2), (46, 48)):
        box(p, (x0, 32, 11), (x1, 37, 12), {'north': flat(INK[2]), 'south': flat(GLASS[4]), 'all': flat(INK[1])})
    # The cab's rack: legs, rails, four round lamps on its front, a duffel bag strapped on.
    for x0 in (5, 41):
        for z0 in (8, 27):
            box(p, (x0, CAB_TOP, z0), (x0 + 2, CAB_TOP + 2, z0 + 2), flat(INK[2]), faces='nswe')
        box(p, (x0, CAB_TOP + 2, 9), (x0 + 2, CAB_TOP + 3, 28), bar, faces='weud')
    box(p, (5, CAB_TOP + 2, 7), (43, CAB_TOP + 3, 9), bar, faces='nsweud')
    box(p, (5, CAB_TOP + 2, 28), (43, CAB_TOP + 3, 30), bar, faces='nsweud')
    lamp = lens(ALU[5], CREAM[5], (255, 255, 255, 255), INK[1])
    for cx in (10, 19, 29, 38):
        box(p, (cx - 3, CAB_TOP + 3, 6), (cx + 3, CAB_TOP + 8, 8), {'north': lamp, 'all': flat(INK[1])}, faces='nsweu')
    bag = shaded(ARMY, 4, 'bag', 0.1)
    box(p, (11, CAB_TOP + 3, 13), (37, CAB_TOP + 8, 27), bag)
    box(p, (12, CAB_TOP + 8, 14), (36, CAB_TOP + 9, 26), bag, faces='nsweu')
    for x0 in (17, 30):
        box(p, (x0, CAB_TOP + 3, 12.5), (x0 + 1, CAB_TOP + 9.5, 27.5), flat(INK[1]), faces='nsuwe')

    # --- The cargo box: floor, front and back walls, the right wall, the roof.
    box(p, (0, 10, BOX_FRONT), (48, FLOOR, BOX_BACK), {'west': paint_body, 'east': paint_body, 'down': under,
                                                        'up': planks(OAK, 3, 'j', 'floor', 4), 'south': paint_body,
                                                        'north': paint_body})
    box(p, (0, FLOOR, BOX_FRONT), (48, ROOF - 2, BOX_FRONT + 2), {'north': paint_body, 'west': paint_body,
                                                                    'east': paint_body, 'south': inside}, faces='nwes')
    rear_doors(p, open_door, inside)
    box(p, (46, FLOOR, BOX_FRONT + 2), (48, ROOF - 2, BOX_BACK - 2), {'east': paint_body, 'west': inside}, faces='ew')
    box(p, (0, ROOF - 2, BOX_FRONT), (48, ROOF, BOX_BACK), {'up': paint_body, 'down': shaded(CREAM, 4), 'north': paint_body,
                                                            'south': paint_body, 'west': paint_body, 'east': paint_body})
    box(p, (19, ROOF - 2.5, 40), (29, ROOF - 2, 100), lit_strip, faces='d', lit=True)          # a strip light inside
    # The shop side: under the counter, the posts, the lintel.
    box(p, (0, FLOOR, BOX_FRONT + 2), (2, COUNTER - 2, BOX_BACK - 2), {'west': paint_body}, faces='w')
    for z0, z1 in ((BOX_FRONT + 2, OPEN[0]), (OPEN[1], BOX_BACK - 2)):
        box(p, (0, COUNTER - 2, z0), (3, ROOF - 2, z1), {'west': paint_body, 'all': shaded(YELLOW, 4)},
            faces='wesn'.replace('s' if z0 > 50 else 'n', ''))
    box(p, (0, LINTEL, OPEN[0]), (3, ROOF - 2, OPEN[1]), {'west': paint_body, 'all': shaded(YELLOW, 3)}, faces='wed')

    # --- The counter on its brackets, the cupboard under it.
    oak = planks(OAK, 4, 'i', 'counter', 4)
    box(p, (-6, COUNTER - 2, 34), (16, COUNTER, 107), {'up': oak, 'west': shaded(OAK, 3), 'all': shaded(OAK, 2)})
    for zc in (40, 71, 101):
        box(p, (-5, COUNTER - 3, zc), (0, COUNTER - 2, zc + 1.5), flat(OAK[2]), faces='nswed')
        box(p, (-2, COUNTER - 6, zc), (0, COUNTER - 3, zc + 1.5), flat(OAK[2]), faces='nswed')
    def doors(t: Tx) -> Colour:
        """Sliding doors under the counter, twelve wide, a brass pull on each."""
        col = t.i % 12
        if t.j in (0, t.h - 1) or col in (0, 6):
            return OAK[2]
        if t.j == 3 and col in (3, 9):
            return BRASS[4]
        return OAK[5] if t.j == 1 else OAK[4]
    box(p, (2, FLOOR, 35), (15, COUNTER - 2, 106), {'east': doors, 'south': shaded(OAK, 3)}, faces='es')

    # --- Things on the counter: a scale, an abacus, a menu board, an oil lamp.
    brass = shaded(BRASS, 4)
    box(p, (4, COUNTER, 40), (9, COUNTER + 1, 45), brass)
    box(p, (6, COUNTER + 1, 42), (7, COUNTER + 6, 43), brass, faces='nswe')
    box(p, (3, COUNTER + 6, 42), (10, COUNTER + 6.5, 43), brass)
    for x0 in (3, 8):
        box(p, (x0 - 0.5, COUNTER + 3, 41), (x0 + 1.5, COUNTER + 3.5, 44), brass)
    abacus = ['ffffffffff', 'fbybbybbyf', 'ffffffffff', 'fybbybbybf', 'fbybbbybbf', 'ffffffffff']
    box(p, (4, COUNTER, 70), (10, COUNTER + 1, 80), {'up': art([''.join(row) for row in zip(*abacus)], {'f': OAK[2], 'b': OAK[5], 'y': RED[3]}),
                                                      'all': flat(OAK[2])}, faces='nsweu')
    menu = ['oooooooooo',
            'occccccccc',
            'ocrrrrrrcc',
            'occccccccc',
            'ockkkc.kkc',
            'occccccccc',
            'ockkc.kkkc',
            'occccccccc',
            'ockkkkc.kc',
            'occccccccc',
            'oooooooooo']

    def menu_face(t: Tx) -> Colour:
        """A price list on a little easel: a red heading, lines of prices."""
        ch = menu[min(t.j, len(menu) - 1)][min(t.i, 9) if t.face == 'west' else 9 - min(t.i, 9)]
        return {'o': OAK[3], 'c': CREAM[6], '.': CREAM[6], 'k': INK[4], 'r': RED[3]}[ch]
    box(p, (8, COUNTER, 86), (9, COUNTER + 11, 96), {'west': menu_face, 'all': flat(OAK[2])})
    box(p, (9, COUNTER, 87), (11, COUNTER + 1, 95), flat(OAK[2]))
    box(p, (6, COUNTER, 100), (10, COUNTER + 1, 104), brass)
    box(p, (6.5, COUNTER + 1, 100.5), (9.5, COUNTER + 5, 103.5), {'side': flat(AMBER[5]), 'up': flat(BRASS[3])}, lit=True)
    box(p, (7.5, COUNTER + 2, 101.5), (8.5, COUNTER + 3.5, 102.5), flat(AMBER[6]), lit=True)
    box(p, (6, COUNTER + 5, 100), (10, COUNTER + 6, 104), brass)

    # --- Dried fish hanging at the back of the opening.
    for k, zc in enumerate((98, 103)):
        box(p, (5, LINTEL - 4, zc), (5.5, LINTEL, zc + 0.5), flat(CREAM[2]), faces='nswe')
        # A box to each width of it, from the mouth down to the tail.
        legend, top = {'s': ALU[3] if k else KHAKI[3], 'b': INK[0], 't': ALU[2] if k else KHAKI[2]}, LINTEL - 4
        for z0, z1, rows in ((-0.5, 1.5, ['ss']), (-1.5, 2, ['ssss', 'sbss', 'ssss', 'ssss']), (-0.5, 1.5, ['ss', 'ss', 'tt']),
                             (-1.5, 2, ['tttt'])):
            fish = art(rows, legend)
            box(p, (4.5, top - len(rows), zc + z0), (6, top, zc + z1), {'west': fish, 'east': fish, 'all': flat(KHAKI[2])})
            top -= len(rows)

    # --- Shelves of goods along the right wall.
    shelves(p)
    # --- On the front wall inside, facing the rear doors: a price list.
    box(p, (18, 36, BOX_FRONT + 2), (30, 48, BOX_FRONT + 2.5), {'south': art(
        ['oooooooooooo', 'occcccccccco', 'ockkkckkkkco', 'occcccccccco', 'ockkckkkkkco', 'ockkkkkckkco',
         'occcccccccco', 'ockkkkckkkco', 'ockkckkkkkco', 'occcccccccco', 'occcccrrrcco', 'oooooooooooo'],
        {'o': OAK[2], 'c': CREAM[5], 'k': INK[2], 'r': RED[3]})}, faces='s')

    # --- The awning: the side panel lifted, a lit strip under it, a teal valance, two struts.
    awning = {'up': lambda t: YELLOW[3] if t.j % 13 == 0 else speckle(YELLOW[5], YELLOW, 5, 'aw', t.i, t.j),
              'down': shaded(CREAM, 4), 'west': flat(YELLOW[2]), 'north': flat(YELLOW[3]), 'south': flat(YELLOW[3])}
    box(p, (-15, ROOF - 2, BOX_FRONT), (0, ROOF, BOX_BACK), awning)
    box(p, (-3, ROOF - 2.5, BOX_FRONT + 3), (-2, ROOF - 2, BOX_BACK - 3), lit_strip, faces='d', lit=True)

    def valance(t: Tx) -> Colour:
        if t.j == 0:
            return YELLOW[4]
        if t.j == t.h - 1:
            return TEAL[1]
        return TEAL[3] if (t.i // 8) % 2 else TEAL[4]
    box(p, (-15, ROOF - 6, BOX_FRONT), (-14, ROOF - 2, BOX_BACK), {'west': valance, 'east': valance, 'all': flat(TEAL[2])})
    for z0 in (BOX_FRONT, BOX_BACK - 1):
        box(p, (-14.5, 55.5, z0), (2.5, 56.5, z0 + 1), tube(ALU, 3), turn=('z', -45, (-6, 56, z0 + 0.5)))

    # --- The roof rack: feet, rails, slats; the load behind and beside the lantern (which stands at x 16-32, z 32-48).
    for z0 in (34, 70, 106):
        for x0 in (1, 45):
            box(p, (x0, ROOF, z0), (x0 + 2, ROOF + 2, z0 + 2), flat(INK[2]), faces='nswe')
    for x0 in (1, 45):
        box(p, (x0, ROOF + 2, 34), (x0 + 2, ROOF + 4, 108), bar)
    for z0 in (34, 106):
        box(p, (3, ROOF + 2, z0), (45, ROOF + 4, z0 + 2), bar, faces='nsud')
    for z0 in range(49, 109, 10):
        box(p, (3, ROOF + 1, z0), (45, ROOF + 2, z0 + 2), flat(INK[1]))
    roof_load(p)
    return p


def rear_doors(p: list, open_door: bool, inside: Painter) -> None:
    """The back of the box: fixed panels at its sides and a header over two doors, which swing out about their outer
    edges to stand square to the back; a step under them to climb in by, the number plate, a ladder up to the rack."""
    edge = shaded(YELLOW, 3)
    z0, z1 = BOX_BACK - 2, BOX_BACK
    box(p, (0, FLOOR, z0), (DOOR[0], ROOF - 2, z1), {'south': body, 'west': body, 'north': inside, 'east': edge}, faces='swne')
    box(p, (DOOR[1], FLOOR, z0), (48, ROOF - 2, z1), {'south': body, 'east': body, 'north': inside, 'west': edge}, faces='senw')
    box(p, (DOOR[0], DOOR_TOP, z0), (DOOR[1], ROOF - 2, z1), {'south': body, 'north': inside, 'down': edge}, faces='snd')
    mid = (DOOR[0] + DOOR[1]) // 2
    if not open_door:
        box(p, (DOOR[0], FLOOR, z0), (mid, DOOR_TOP, z1), {'south': body, 'north': inside}, faces='sn')
        box(p, (mid, FLOOR, z0), (DOOR[1], DOOR_TOP, z1), {'south': body, 'north': inside}, faces='sn')
    else:
        # Each leaf shows on its outer side what it showed shut, turned to face the side.
        outer = surfaces()['south']
        box(p, (DOOR[0], FLOOR, z1), (DOOR[0] + 2, DOOR_TOP, z1 + SWING),
            {'west': lambda t: outer.at(DOOR[0] + (t.z - z1), t.y), 'east': inside, 'all': edge})
        box(p, (DOOR[1] - 2, FLOOR, z1), (DOOR[1], DOOR_TOP, z1 + SWING),
            {'east': lambda t: outer.at(DOOR[1] - (t.z - z1), t.y), 'west': inside, 'all': edge})
    checker = lambda t: ALU[4] if (t.i + t.j) % 3 == 0 else ALU[2]
    box(p, (4, 5, z0), (44, 9, LENGTH), {'up': checker, 'side': shaded(INK, 1), 'down': flat(INK[1])})
    plate = art(['yGGyyGyGGy', 'yyGGyGGyGy', 'yyyyyyyyyy'], {'y': (238, 204, 52, 255), 'G': (30, 90, 50, 255)})
    box(p, (19, 5.5, LENGTH), (29, 8.5, LENGTH + 0.3), {'south': plate, 'all': flat(ALU[3])}, faces='sweud')
    rail = tube(INK, 2)
    for x0 in (41, 46):
        box(p, (x0, 22, z1), (x0 + 1, ROOF, z1 + 1), rail, faces='sweud')
    for y in range(26, ROOF - 2, 5):
        box(p, (42, y, z1 + 0.25), (46, y + 1, z1 + 0.75), rail, faces='nsud')


def shelves(p: list) -> None:
    """A wooden shelf along the right wall, three bays, four boards, every one of them stocked."""
    frame = shaded(OAK, 3)
    x0, x1 = 34, 46
    boards = (FLOOR, 24, 36, 48)
    box(p, (x0, FLOOR, 33), (x1, ROOF - 2, 34), frame, faces='swn')
    box(p, (x0, FLOOR, 107), (x1, ROOF - 2, 108), frame, faces='nws')
    for z0 in (57, 82):
        box(p, (x0, FLOOR, z0), (x1, ROOF - 2, z0 + 1), frame, faces='nsw')
    box(p, (x1 - 1, FLOOR, 34), (x1, ROOF - 2, 107), flat(OAK[2]), faces='w')
    bays = ((34, 57), (58, 82), (83, 107))
    for y in boards[1:]:
        for z0, z1 in bays:
            box(p, (x0, y - 1, z0), (x1 - 1, y, z1), {'up': flat(OAK[4]), 'west': flat(OAK[5]), 'down': flat(OAK[2])},
                faces='uwd')
    for level, y in enumerate(boards):
        for bay, (z0, z1) in enumerate(bays):
            stock(p, level, bay, y, z0 + 1, z1 - 1, x0, x1 - 1)


POTIONS = (CYAN[4], P.AMETHYST[5], RED[4], (90, 200, 90, 255), AMBER[4], P.MANA[4])
LABELS = (RED[3], TEAL[4], YELLOW[5], P.MANA[3], CREAM[5], ARMY[5])


def stock(p: list, level: int, bay: int, y: int, z0: int, z1: int, x0: int, x1: int) -> None:
    """Fills one shelf with goods: bottles, jars, tins, boxes, a first aid kit, sacks; the same each time."""
    z = z0
    k = 0
    while True:
        roll = h01('senryou', 'stock', level, bay, k)
        kind = ('bottle', 'bottle', 'bottle', 'jar', 'tin', 'tin', 'box', 'box', 'sack', 'kit')[int(roll * 10)]
        if level == 0 and kind in ('bottle', 'jar'):
            kind = 'sack' if roll < 0.3 else 'box'
        if level == 3 and kind == 'sack':
            kind = 'bottle'
        w = {'bottle': 2, 'jar': 4, 'tin': 3, 'box': 6, 'kit': 6, 'sack': 6}[kind]
        if z + w > z1:
            break
        colour = h01('senryou', 'colour', level, bay, k)
        front = x0 + 1 + int(h01('senryou', 'depth', level, bay, k) * 2)
        if kind == 'bottle':
            glow = POTIONS[int(colour * len(POTIONS))]
            tall = 5 + (k % 2)
            box(p, (front, y, z), (front + 2, y + tall, z + 2), {'side': lambda t, g=glow: g if t.j > 1 else mix(g, WHITE, 0.4),
                                                                 'up': flat(mix(glow, WHITE, 0.3))}, lit=colour < 0.35)
            box(p, (front + 0.5, y + tall, z + 0.5), (front + 1.5, y + tall + 1.5, z + 1.5), flat(KHAKI[4]), faces='nsweu')
        elif kind == 'jar':
            fill = (ARMY[5], AMBER[2], RED[2], KHAKI[3])[int(colour * 4)]
            box(p, (front, y, z), (front + 4, y + 4, z + 4), {'side': lambda t, f=fill: GLASS[6] if t.i == 0 and t.j < 3 else f,
                                                              'up': flat(ALU[4])})
        elif kind == 'tin':
            band = LABELS[int(colour * len(LABELS))]
            for dz in (0, 3) if z + 6 <= z1 and colour > 0.5 else (0,):
                box(p, (front, y, z + dz), (front + 3, y + 4, z + dz + 3),
                    {'side': lambda t, b=band: b if 1 <= t.j <= 2 else ALU[4], 'up': flat(ALU[5])})
            w = 6 if z + 6 <= z1 and colour > 0.5 else 3
        elif kind == 'box':
            tall = 4 + int(colour * 3)
            label = LABELS[int(colour * 37) % len(LABELS)]
            box(p, (front, y, z), (front + 6, y + tall, z + 6), {'west': lambda t, l=label: l if 1 <= t.j <= 2 and 1 <= t.i <= 4 else KHAKI[4],
                                                                 'all': shaded(KHAKI, 4)})
        elif kind == 'kit':
            cross = art(['wwwwww', 'wwrrww', 'wrrrrw', 'wwrrww', 'wwwwww'], {'w': SNOW[4], 'r': RED[3]})
            box(p, (front, y, z), (front + 5, y + 5, z + 6), {'west': cross, 'all': shaded(SNOW, 4)})
        else:
            sack = shaded(CREAM, 4, 'sack' + str(k), 0.15)
            box(p, (front, y, z), (front + 6, y + 6, z + 6), sack)
            box(p, (front + 1, y + 6, z + 1), (front + 5, y + 7, z + 5), sack, faces='nsweu')
        z += w + 1
        k += 1


def roof_load(p: list) -> None:
    """Crates, jerry cans, a coil of rope and a rolled tarp on the box's rack; the lantern's place is kept clear."""
    base = ROOF + 2
    def ammo(t: Tx) -> Colour:
        """An olive crate: dark edges, latches, a stencilled mark on its long sides."""
        if t.edge == 0:
            return ARMY[2]
        if t.face in ('west', 'east') and t.j == 2 and 2 <= t.i <= t.w - 3 and t.i % 3 != 1:
            return CREAM[4]
        if t.j == 1 and t.i in (2, t.w - 3):
            return ALU[3]
        return ARMY[4] if t.j > 1 else ARMY[5]
    crate = {'side': ammo, 'up': shaded(ARMY, 5), 'down': flat(ARMY[2])}
    # Beside the lantern, at the front: a rolled tarp, a coil of rope.
    tarp = shaded(KHAKI, 4, 'tarp', 0.12)
    box(p, (5, base, 37), (13, base + 6, 47), tarp)
    box(p, (6, base + 6, 37), (12, base + 7, 47), tarp, faces='nsweu')
    for zc in (39, 44):
        box(p, (4.5, base - 0.5, zc), (13.5, base + 7.5, zc + 1), flat(INK[1]), faces='nsweu')
    rope = lambda t: OAK[5] if (t.i + t.j) % 2 else OAK[4]
    box(p, (35, base, 37), (44, base + 2, 39), rope)
    box(p, (35, base, 45), (44, base + 2, 47), rope)
    box(p, (35, base, 39), (37, base + 2, 45), rope, faces='weu')
    box(p, (42, base, 39), (44, base + 2, 45), rope, faces='weu')
    # Behind it: two ammo crates, a mat rolled on one.
    box(p, (4, base, 51), (21, base + 7, 63), crate)
    box(p, (27, base, 51), (44, base + 7, 63), crate)
    box(p, (8, base + 7, 52), (17, base + 8, 62), {'up': lambda t: KHAKI[4] if (t.i + t.j) % 3 else KHAKI[2], 'all': flat(KHAKI[3])})
    # A wooden crate and three jerry cans.
    wood = planks(OAK, 4, 'i', 'crate', 3)
    box(p, (4, base, 67), (22, base + 9, 83), {'side': wood, 'up': planks(OAK, 5, 'i', 'crate-top', 3), 'down': flat(OAK[2])})
    can = {'side': art(['.ggg.', 'gGgGg', 'ggGgg', 'gGgGg', 'ggGgg', 'gGgGg', 'ggggg'],
                       {'g': ARMY[4], 'G': ARMY[3]}, shaded(ARMY, 4)), 'up': shaded(ARMY, 5), 'down': flat(ARMY[2])}
    for k, x0 in enumerate((26, 32, 38)):
        box(p, (x0, base, 69), (x0 + 5, base + 9, 77), can)
        box(p, (x0 + 1, base + 9, 70), (x0 + 3, base + 10, 72), flat(INK[2]), faces='nsweu')
    # A long tarp-wrapped bundle with ropes round it, and a red can.
    bundle = shaded(ARMY, 5, 'bundle', 0.14)
    box(p, (4, base, 87), (36, base + 6, 104), bundle)
    for x0 in (9, 20, 31):
        box(p, (x0, base - 0.5, 86.5), (x0 + 1, base + 6.5, 104.5), flat(OAK[3]), faces='nsuwe')
    red = {'side': lambda t: YELLOW[5] if t.j == 1 and 0 < t.i < t.w - 1 else RED[3], 'up': flat(RED[4]), 'down': flat(RED[2])}
    box(p, (38, base, 90), (44, base + 8, 98), red)
    box(p, (39, base + 8, 91), (41, base + 9.5, 93), flat(INK[1]), faces='nsweu')


# --- Cutting the truck into its cells ------------------------------------------------------------------------------------

def _inside(cell) -> bool:
    return all(0 <= cell[i] < CELLS[i] for i in range(3))


def _fits(lo, hi, cell) -> bool:
    return all(lo[i] - 16 * cell[i] >= -16 and hi[i] - 16 * cell[i] <= 32 for i in range(3))


def _owner(cell, lo, hi):
    """The truck's cell a piece lying in {@code cell} goes to: that one, the nearest of the truck's if it lies outside,
    or one next door if it is a fixture's or the aisle's."""
    c = tuple(max(0, min(CELLS[i] - 1, cell[i])) for i in range(3))
    if c not in FREE:
        return c
    mid = [(lo[i] + hi[i]) / 2 for i in range(3)]
    near = []
    for d in ((0, -1, 0), (0, 1, 0), (1, 0, 0), (-1, 0, 0), (0, 0, -1), (0, 0, 1)):
        o = (c[0] + d[0], c[1] + d[1], c[2] + d[2])
        if _inside(o) and o not in FREE and _fits(lo, hi, o):
            near.append((sum((mid[i] - 16 * o[i] - 8) ** 2 for i in range(3)), o))
    if not near:
        raise ValueError(f'nowhere for {lo}..{hi} in {cell}')
    return min(near)[1]


def _painter(paint, face: str):
    if not isinstance(paint, dict):
        return paint
    return paint.get(face) or (paint.get('side') if face in ('north', 'south', 'west', 'east') else None) or paint.get('all')


AXIS = {'north': (2, False), 'south': (2, True), 'west': (0, False), 'east': (0, True), 'down': (1, False), 'up': (1, True)}


def _rect(face, lo, hi, a, b):
    """Where the face of {@code a..b}, a piece of the box {@code lo..hi}, lies on the picture of the box's whole face."""
    j = (hi[1] - b[1], hi[1] - a[1])
    return {'north': (hi[0] - b[0], hi[0] - a[0]) + j, 'south': (a[0] - lo[0], b[0] - lo[0]) + j,
            'west': (a[2] - lo[2], b[2] - lo[2]) + j, 'east': (hi[2] - b[2], hi[2] - a[2]) + j,
            'up': (a[0] - lo[0], b[0] - lo[0], a[2] - lo[2], b[2] - lo[2]),
            'down': (a[0] - lo[0], b[0] - lo[0], hi[2] - b[2], hi[2] - a[2])}[face]


def _num(v: float):
    v = round(v, 6)
    return int(v) if v == int(v) else v


@dataclass
class Cut:
    """One state of the truck cut up: each cell's elements, and the faces they show, to be packed on one texture."""
    cells: dict = field(default_factory=dict)          # cell -> [element]
    uses: list = field(default_factory=list)           # (face spec, tile image, (u0, v0, u1, v1) on the tile)

    def add(self, piece: Piece, a, b, owner, pictures: dict) -> None:
        origin = [16 * owner[i] for i in range(3)]
        faces = {}
        for letter in piece.faces:
            face = LETTER[letter]
            paint = _painter(piece.paint, face)
            if paint is None:
                continue
            axis, upper = AXIS[face]
            # A face the cells cut through is inside the box: none.
            if (b[axis] if upper else a[axis]) != (piece.hi[axis] if upper else piece.lo[axis]):
                continue
            key = (id(piece), face)
            if key not in pictures:
                dw, dh = Block._dims(face, piece.lo, piece.hi)
                pictures[key] = Block._tile(face, piece.lo, piece.hi, max(1, math.ceil(dw - 1e-6)),
                                            max(1, math.ceil(dh - 1e-6)), paint, 0)
            pic = pictures[key]
            i0, i1, j0, j1 = _rect(face, piece.lo, piece.hi, a, b)
            fi, fj = math.floor(i0 + 1e-6), math.floor(j0 + 1e-6)
            ci, cj = max(fi + 1, math.ceil(i1 - 1e-6)), max(fj + 1, math.ceil(j1 - 1e-6))
            tile = pic.crop((fi, fj, min(ci, pic.width), min(cj, pic.height)))
            spec = {'texture': '#a', 'uv': None}
            self.uses.append((spec, tile, (i0 - fi, j0 - fj, i1 - fi, j1 - fj)))
            faces[face] = spec
        if not faces:
            return
        el = {'from': [_num(a[i] - origin[i]) for i in range(3)], 'to': [_num(b[i] - origin[i]) for i in range(3)]}
        if piece.turn:
            axis, angle, about = piece.turn
            el['rotation'] = {'origin': [_num(about[i] - origin[i]) for i in range(3)], 'axis': axis, 'angle': angle}
        if piece.lit:
            el['shade'] = False
            el['neoforge_data'] = {'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False}
        elif piece.turn or min(el['from']) < 0 or max(el['to']) > 16:
            # The game works out its corner shading from inside the block's cube: a face outside it comes out black.
            el['neoforge_data'] = {'ambient_occlusion': False}
        el['faces'] = faces
        self.cells.setdefault(owner, []).append(el)


def pack(uses: list) -> Image.Image:
    """Puts every face of one or more cuts on one square texture (faces that come out the same share a place), each
    with a texel of its own edge round it for the mipmaps; fills in the UVs."""
    unique: dict[bytes, list] = {}
    for spec, tile, off in uses:
        unique.setdefault(tile.tobytes() + repr(tile.size).encode(), [tile, []])[1].append((spec, off))
    todo = sorted(unique.values(), key=lambda t: (-t[0].height, -t[0].width))
    for size in (64, 128, 256, 512, 1024):
        places, x, y, row = [], 1, 1, 0
        for tile, _ in todo:
            w, h = tile.size
            if x + w + 1 > size:
                x, y, row = 1, y + row + 2, 0
            if x + w + 1 > size or y + h + 1 > size:
                break
            places.append((x, y))
            x += w + 2
            row = max(row, h)
        if len(places) == len(todo):
            break
    else:
        raise ValueError('the truck does not fit a 1024 texture')
    sheet = Image.new('RGBA', (size, size))
    k = 16 / size
    for (tile, alike), (x, y) in zip(todo, places):
        for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1), (0, 0)):
            sheet.paste(tile, (x + dx, y + dy))
        for spec, (u0, v0, u1, v1) in alike:
            spec['uv'] = [_num((x + u0) * k), _num((y + v0) * k), _num((x + u1) * k), _num((y + v1) * k)]
    return sheet


def cut(pieces: list[Piece], uses: list | None = None) -> Cut:
    """The pieces cut into cells; their faces go on {@code uses}, to be packed with those of other cuts."""
    out, pictures = Cut(uses=uses if uses is not None else []), {}
    for piece in pieces:
        if piece.turn:
            about = piece.turn[2]
            owner = piece.owner or _owner(tuple(math.floor(about[i] / 16) for i in range(3)), piece.lo, piece.hi)
            if not _fits(piece.lo, piece.hi, owner):
                raise ValueError(f'{piece.lo}..{piece.hi} does not fit cell {owner}')
            out.add(piece, piece.lo, piece.hi, owner, pictures)
            continue
        lo, hi = piece.lo, piece.hi
        rng = [range(math.floor(lo[i] / 16), math.ceil(hi[i] / 16)) for i in range(3)]
        for cz in rng[2]:
            for cy in rng[1]:
                for cx in rng[0]:
                    a = [max(lo[i], 16 * c) for i, c in enumerate((cx, cy, cz))]
                    b = [min(hi[i], 16 * c + 16) for i, c in enumerate((cx, cy, cz))]
                    if any(a[i] >= b[i] for i in range(3)):
                        continue
                    out.add(piece, a, b, _owner((cx, cy, cz), a, b), pictures)
    return out


# --- The fixtures --------------------------------------------------------------------------------------------------------

def maneki_neko() -> Block:
    """A white calico maneki-neko on a red cushion, beckoning with her left paw, a gold koban (千万両) in the other."""
    b = Block(NS + 'maneki_neko')
    white = shaded(SNOW, 6)
    cushion = shaded(RED, 3, 'cushion', 0.08)
    b.box((3.5, 0, 3.5), (12.5, 1, 12.5), {'up': lambda t: BRASS[4] if t.edge == 0 else RED[3], 'all': cushion})
    for x, z in ((3, 3), (12, 3), (3, 12), (12, 12)):
        b.box((x, 0, z), (x + 1, 0.5, z + 1), flat(BRASS[5]), skip=('down',))
    # Body: a red collar with the bell, white below; an orange patch on the back.
    chest = art(['rrrrrr', 'wrggrw', 'wwggww', 'wwwwww', 'wwwwww'],
                {'r': RED[3], 'g': BRASS[5], 'w': SNOW[5]})
    back = art(['rrrrrr', 'wwoooo', 'wwwooo', 'wwwwww', 'wwwwww'], {'r': RED[3], 'o': AMBER[3], 'w': SNOW[5]})
    b.box((5, 1, 6), (11, 6, 11), {'north': chest, 'south': back, 'side': art(['rrrrr'], {'r': RED[3]}, white), 'up': white})
    # The koban in her right paw.
    koban = art(['.yy.', 'ykky', 'yyyy', 'ykky', '.yy.'], {'y': BRASS[5], 'k': BRASS[3]})
    b.box((6.5, 1.5, 5.4), (10.5, 5.5, 6), {'north': koban, 'all': flat(BRASS[4])}, skip=('south',))
    b.box((9.5, 3.5, 5), (11.5, 5, 5.4), white)
    # Head: happy closed eyes, a pink nose and cheeks, the mouth; calico patches.
    face = art(['oowwwww', 'owwwwww', 'wkkwkkw', 'pwwnwwp', 'wwkwkww', 'wwwwwww'],
               {'o': AMBER[3], 'w': SNOW[5], 'k': INK[1], 'p': (240, 160, 170, 255), 'n': (225, 110, 130, 255)})
    b.box((4.5, 6, 5.5), (11.5, 12, 11), {'north': face, 'east': art(['oooww', 'ooowww', 'oowwww'], {'o': AMBER[3]}, white),
                                           'up': art(['..bbbbb', '...bbbb', '....bbb', '.......', '.......'], {'b': INK[1]}, white),
                                           'all': white})
    # Ears, orange and black, pink inside.
    b.box((5, 12, 7), (7, 14, 8.5), {'north': art(['oo', 'op'], {'o': AMBER[3], 'p': (240, 160, 170, 255)}), 'all': flat(AMBER[3])})
    b.box((9, 12, 7), (11, 14, 8.5), {'north': art(['kk', 'pk'], {'k': INK[1], 'p': (240, 160, 170, 255)}), 'all': flat(INK[1])})
    # The beckoning paw, up by her head, its pad to the front.
    b.box((3, 6, 7), (4.5, 10, 8.5), white)
    b.box((2.5, 10, 6.5), (4.5, 14, 8.5), {'north': art(['ww', 'pp', 'pp', 'ww'], {'w': SNOW[6], 'p': (240, 160, 170, 255)}),
                                            'up': flat(SNOW[6]), 'all': white})
    # The tail, curled up behind, its tip orange.
    b.box((9, 1, 11), (11, 2.5, 13), white)
    b.box((9.5, 2.5, 12), (11, 4.5, 13.5), {'up': flat(AMBER[3]), 'all': art(['oo', 'ww', 'ww'], {'o': AMBER[3], 'w': SNOW[5]})})
    return b


def noren(glyph: str) -> Block:
    """One panel of the noren: dark teal cloth on a bamboo rod, its letter dyed white, the back showing it through."""
    b = Block(NS + 'noren_' + glyph)
    rows = GLYPHS[glyph]

    def cloth(back: bool) -> Painter:
        def paint(t: Tx) -> Colour:
            i = t.w - 1 - t.i if back else t.i
            if t.j == 0:
                return NOREN[1] if t.i % 3 else NOREN[0]
            if t.j == t.h - 1:
                return NOREN[4]
            r, c = t.j - 2, i - 2
            if 0 <= r < 11 and 0 <= c < 11 and rows[r][c] == 'X':
                return NOREN[5] if back else CREAM[6]
            return NOREN[2] if t.i % 5 == 0 else NOREN[3]
        return paint
    b.box((0.5, -2, 3.25), (15.5, 12, 3.75), {'north': cloth(False), 'south': cloth(True), 'all': flat(NOREN[2])})
    b.box((0, 12, 3), (16, 13, 4), lambda t: OAK[2] if t.i % 8 == 7 else OAK[4] if t.j == 0 else OAK[3])
    return b


def chochin() -> Block:
    """A red paper lantern, lit from inside: black lacquer rings top and bottom, its ribs, 千 on two sides, a cord up."""
    b = Block(NS + 'chochin')
    small = ['.XX..', 'XX...', '..X..', 'XXXXX', '..X..', '..X..']

    def paper(mark: bool) -> Painter:
        def paint(t: Tx) -> Colour:
            r, c = t.j - 1, t.i - (t.w - 5) // 2
            if mark and 0 <= r < 6 and 0 <= c < 5 and small[r][c] == 'X':
                return INK[1]
            mid = 1 - abs(t.j + 0.5 - t.h / 2) / (t.h / 2)
            base = 4 + round(mid * 2)
            return PAPER[base - 1] if t.j % 2 == 1 else PAPER[base]
        return paint
    b.box((4, 2, 5), (12, 10, 11), {'north': paper(True), 'south': paper(True), 'side': paper(False),
                                     'up': flat(PAPER[3]), 'down': flat(PAPER[3])}, lit=True)
    for z0, z1, inner in ((4, 5, 'south'), (11, 12, 'north')):
        b.box((5, 2, z0), (11, 10, z1), {'side': paper(False), 'up': flat(PAPER[3]), 'down': flat(PAPER[3])}, lit=True, skip=(inner,))
    lacquer = shaded(INK, 2)
    b.box((5, 10, 5), (11, 11.5, 11), lacquer)
    b.box((5, 0.5, 5), (11, 2, 11), lacquer)
    b.box((7.5, 11.5, 7.5), (8.5, 16, 8.5), flat(OAK[2]), skip=('up', 'down'))
    b.box((7.5, 0, 7.5), (8.5, 0.5, 8.5), flat(AMBER[3]), skip=('up',))
    return b


def crystal_lantern() -> Block:
    """A brass lantern with a cyan mana crystal floating in it, its light ringed round it like a spell."""
    b = Block(NS + 'crystal_lantern')
    brass = shaded(BRASS, 4)
    green = lambda t: P.VERDIGRIS[4] if h01('senryou', 'lantern', t.face, t.i, t.j) < 0.25 else BRASS[4 + bevelled(t)]
    b.box((4, 0, 4), (12, 1.5, 12), {'side': brass, 'up': lambda t: BRASS[3] if t.edge else BRASS[5], 'down': brass})
    for x in (4.5, 10.5):
        for z in (4.5, 10.5):
            b.box((x, 1.5, z), (x + 1, 11, z + 1), brass, skip=('up', 'down'))
    for y in (1.5, 10):
        for z0, z1 in ((4.5, 5.5), (10.5, 11.5)):
            b.box((5.5, y, z0), (10.5, y + 1, z1), brass)
        for x0, x1 in ((4.5, 5.5), (10.5, 11.5)):
            b.box((x0, y, 5.5), (x1, y + 1, 10.5), brass, skip=('north', 'south'))
    # The crystal, a corner to the front, lit; its point and its foot.
    lean = ('y', 45, (8, 8, 8))
    b.box((6.25, 3.5, 6.25), (9.75, 8.5, 9.75), lambda t: CYAN[(6 if t.face in ('north', 'up') else 5) - (t.j > 2) + (t.i == 1)],
          lit=True, turn=lean)
    b.box((7.25, 8.5, 7.25), (8.75, 10, 8.75), lambda t: CYAN[7 if t.face in ('north', 'up') else 6], lit=True, turn=lean)
    b.box((7.25, 2.5, 7.25), (8.75, 3.5, 8.75), lambda t: CYAN[5], lit=True, turn=lean)
    # Its glass, tinted by the light in it.
    glass = b.sheet('glass', layer='minecraft:translucent')

    def pane(t: Tx) -> Colour:
        c = CYAN[6] if t.i == 0 or t.j == 0 else CYAN[5]
        return (*c[:3], 150 if t.i == 0 or t.j == 0 else 85)
    for lo, hi, faces in (((5.5, 2.5, 4.9), (10.5, 10, 5.1), ('north', 'south')), ((5.5, 2.5, 10.9), (10.5, 10, 11.1), ('north', 'south')),
                          ((4.9, 2.5, 5.5), (5.1, 10, 10.5), ('west', 'east')), ((10.9, 2.5, 5.5), (11.1, 10, 10.5), ('west', 'east'))):
        b.box(lo, hi, pane, only=faces, lit=True, sheet=glass)
    # The roof: plates stepping in, going green, a ring to carry it by.
    b.box((3.5, 11, 3.5), (12.5, 12, 12.5), {'side': green, 'up': green, 'down': brass})
    b.box((4.5, 12, 4.5), (11.5, 13, 11.5), green, skip=('down',))
    b.box((5.5, 13, 5.5), (10.5, 14, 10.5), green, skip=('down',))
    b.box((6.5, 14, 6.5), (9.5, 15, 9.5), green, skip=('down',))
    b.box((7.5, 15, 7.75), (8.5, 16, 8.25), brass, skip=('down',))

    def ring(t: Tx) -> Colour | None:
        d = math.hypot(t.i + 0.5 - t.w / 2, t.j + 0.5 - t.h / 2)
        if 6.2 < d <= 7.2:
            return CYAN[5]
        if 5.6 < d <= 6.2 and int(math.degrees(math.atan2(t.j - t.h / 2, t.i - t.w / 2)) // 30) % 2:
            return CYAN[4]
        return None
    b.plane((0.5, 5, 0.5), (15.5, 5, 15.5), 'up', ring, lit=True)
    b.plane((0.5, 5, 0.5), (15.5, 5, 15.5), 'down', ring, lit=True)
    return b


def _particle() -> Image.Image:
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), TEAL[3] if y >= 12 else RED[3] if y >= 10 else speckle(YELLOW[4], YELLOW, 4, 'part', x, y, 0.08))
    return im


# --- Writing it out ------------------------------------------------------------------------------------------------------

FACING_Y = {'north': 0, 'east': 90, 'south': 180, 'west': 270}


def _write_json(path: Path, obj) -> Path:
    from .export import model_json
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(model_json(obj), encoding='utf-8')
    return path


def _no_holes(pieces: list[Piece]) -> None:
    """Refuses a truck whose paint leaves a texel clear: the game would show the sky through it."""
    for piece in pieces:
        for letter in piece.faces:
            face = LETTER[letter]
            paint = _painter(piece.paint, face)
            if paint is None:
                continue
            dw, dh = Block._dims(face, piece.lo, piece.hi)
            w, h = max(1, math.ceil(dw - 1e-6)), max(1, math.ceil(dh - 1e-6))
            if Block._tile(face, piece.lo, piece.hi, w, h, paint, 0).getchannel('A').getextrema()[0] < 255:
                raise ValueError(f'the {face} face of {piece.lo}..{piece.hi} has holes in its paint')


def export_truck(a: Path) -> list[Path]:
    """The truck's models, one to a cell (``models/block/senryou_truck/part_<n>.json``; a cell that looks other with
    the rear doors open has ``part_<n>_open.json`` too), its texture, its block state (``facing``, ``open``, ``part``)."""
    uses: list = []
    cuts = {}
    for open_door in (False, True):
        pieces = truck_pieces(open_door)
        _no_holes(pieces)
        cuts[open_door] = cut(pieces, uses)
    sheet = pack(uses)
    out = []
    models: dict[tuple[bool, int], str] = {}
    for cell in sorted(set(cuts[False].cells) | set(cuts[True].cells), key=part):
        shut, swung = cuts[False].cells.get(cell), cuts[True].cells.get(cell)
        for open_door, elements in ((False, shut), (True, swung)):
            if elements is None:
                continue
            name = f'part_{part(cell)}' + ('_open' if open_door and json.dumps(swung) != json.dumps(shut) else '')
            models[open_door, part(cell)] = name
            if open_door and name == f'part_{part(cell)}':
                continue
            no_flicker(elements)
            out.append(_write_json(a / f'models/block/{TRUCK}/{name}.json', {
                'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout',
                'textures': {'particle': NS + TRUCK + '_particle', 'a': NS + TRUCK}, 'elements': elements}))
    out.append(_write_json(a / f'models/block/{TRUCK}/empty.json', {
        'parent': 'minecraft:block/block', 'textures': {'particle': NS + TRUCK + '_particle'}, 'elements': []}))
    tex = a / f'textures/block/{TRUCK}.png'
    tex.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(tex)
    _particle().save(a / f'textures/block/{TRUCK}_particle.png')
    out += [tex, a / f'textures/block/{TRUCK}_particle.png']
    n = CELLS[0] * CELLS[1] * CELLS[2]
    variants = {}
    for facing, y in FACING_Y.items():
        for open_door in (False, True):
            for i in range(n):
                v = {'model': f'apoc_trade:block/{TRUCK}/' + models.get((open_door, i), 'empty')}
                if y:
                    v['y'] = y
                variants[f'facing={facing},open={str(open_door).lower()},part={i}'] = v
    out.append(_write_json(a / f'blockstates/{TRUCK}.json', {'variants': variants}))
    return out


def _lowered(model: dict, dy: float) -> dict:
    """The model {@code dy} lower: for the maneki-neko on a counter half a block up from its cell's floor."""
    m = json.loads(json.dumps(model))
    for el in m['elements']:
        el['from'][1] = _num(el['from'][1] + dy)
        el['to'][1] = _num(el['to'][1] + dy)
        if 'rotation' in el:
            el['rotation']['origin'][1] = _num(el['rotation']['origin'][1] + dy)
        data = el.setdefault('neoforge_data', {})
        data['ambient_occlusion'] = False
        for face in el['faces'].values():
            face.pop('cullface', None)
    return m


def export_fixtures(a: Path) -> list[Path]:
    out = []
    cat = maneki_neko()
    out += cat.write(a, 'maneki_neko')
    model = json.loads((a / 'models/block/maneki_neko.json').read_text(encoding='utf-8'))
    out.append(_write_json(a / 'models/block/maneki_neko_low.json', _lowered(model, -8)))
    out.append(_write_json(a / 'blockstates/maneki_neko.json', {'variants': {
        f'facing={f},low={low}': {'model': NS + ('maneki_neko_low' if low == 'true' else 'maneki_neko'), **({'y': y} if y else {})}
        for f, y in FACING_Y.items() for low in ('false', 'true')}}))
    for glyph in NAME:
        out += noren(glyph).write(a, 'noren_' + glyph)
    out.append(_write_json(a / 'blockstates/noren.json', {'variants': {
        f'facing={f},glyph={g}': {'model': NS + 'noren_' + g, **({'y': y} if y else {})}
        for f, y in FACING_Y.items() for g in NAME}}))
    for name, draw in (('chochin', chochin), ('crystal_lantern', crystal_lantern)):
        out += draw().write(a, name)
        out.append(_write_json(a / f'blockstates/{name}.json', {'variants': {'': {'model': NS + name}}}))
    return out


def export(root) -> list:
    from .export import assets
    a = assets(root, 'trade', 'apoc_trade')
    return export_truck(a) + export_fixtures(a)


# --- A look without the game -----------------------------------------------------------------------------------------------

def preview(root: Path, out: Path, scale: float = 6, views=((-35, 22), (55, 18), (145, 20), (-90, 8)),
            open_door: bool = False) -> list[Path]:
    """Renders the exported truck and its fixtures as the template sets them, from a few sides (development only)."""
    from . import iso
    from .export import assets
    a = assets(root, 'trade', 'apoc_trade')

    def load(model_path: str) -> tuple[dict, dict]:
        m = json.loads((a / 'models' / (model_path.split(':', 1)[1] + '.json')).read_text(encoding='utf-8'))
        tex = {}
        for k, v in m.get('textures', {}).items():
            p = a / 'textures' / (v.split(':', 1)[1] + '.png')
            if p.exists():
                im = Image.open(p).convert('RGBA')
                tex[k] = im.crop((0, 0, im.width, im.width))
        for child in m.get('children', {}).values():
            for k, v in child.get('textures', {}).items():
                p = a / 'textures' / (v.split(':', 1)[1] + '.png')
                if p.exists():
                    im = Image.open(p).convert('RGBA')
                    tex[k] = im.crop((0, 0, im.width, im.width))
        return m, tex

    def turned(f, deg: int):
        """Turns a face of a block model about the block's middle, as a block state's y does (clockwise from above)."""
        if not deg:
            return f
        r = math.radians(deg)
        c, s = round(math.cos(r)), round(math.sin(r))

        def at(p):
            x, z = p[0] - 8, p[2] - 8
            return (8 + x * c - z * s, p[1], 8 + x * s + z * c)
        return iso.carried(f, at)

    faces = []
    states = json.loads((a / f'blockstates/{TRUCK}.json').read_text(encoding='utf-8'))['variants']
    for i in range(CELLS[0] * CELLS[1] * CELLS[2]):
        v = states[f'facing=north,open={str(open_door).lower()},part={i}']
        if v['model'].endswith('empty'):
            continue
        m, tex = load(v['model'])
        cx, cy, cz = i % 3, i // 3 % 5, i // 15
        faces += [iso.carried(f, lambda p, cx=cx, cy=cy, cz=cz: (p[0] + 16 * cx, p[1] + 16 * cy, p[2] + 16 * cz))
                  for f in iso.model_faces(m, tex)]
    for cell, (name, state) in FIXTURES.items():
        model = {'maneki_neko': 'apoc_trade:block/maneki_neko_low', 'noren': 'apoc_trade:block/noren_' + state.get('glyph', ''),
                 }.get(name, 'apoc_trade:block/' + name)
        m, tex = load(model)
        deg = FACING_Y.get(state.get('facing', 'north'), 0)
        faces += [iso.carried(turned(f, deg), lambda p, c=cell: (p[0] + 16 * c[0], p[1] + 16 * c[1], p[2] + 16 * c[2]))
                  for f in iso.model_faces(m, tex)]
    # The model's x runs east, the renderer's yaw turns it: recentre on the truck.
    faces = [iso.carried(f, lambda p: (p[0] - 24, p[1], p[2] - 56)) for f in faces if f.tile.width and f.tile.height]
    out.mkdir(parents=True, exist_ok=True)
    written = []
    for yaw, pitch in views:
        im = iso.solid(faces, yaw=yaw, pitch=pitch, scale=scale / 16 * 16, smooth=1)
        p = out / f'senryou_{yaw}_{pitch}{"_open" if open_door else ""}.png'
        im.save(p)
        written.append(p)
    return written
