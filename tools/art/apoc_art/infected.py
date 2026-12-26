"""The infected's skins (apoc-mobs: shambler, runner) and their shared glow layer.

Design doc, art: ash-white skin, old work clothes, a blue-violet spell core in the forehead with glowing cracks, and
ash where blood would be. Three looks for the owner to choose from; each is one skin per archetype plus one glow layer,
because InfectedRenderer draws the same glow.png over every archetype (so a crack may only cross skin both outfits
leave bare: the face, the neck, the right forearm, the hands).

  A 素净  cool ash, clean shapes, a few hairline cracks round the core
  B 风化  warm ash, worn and dusty clothes, ash grime, cracks reaching the hands
  C 蚀深  corpse blue, heavy wear, cracks down the neck and arm, crystal growing from the shoulder

Outfits: the shambler is a city maintenance worker in a faded coverall with a dull reflective band; the runner a
courier in a hoodie, hood up, sleeves pushed back, torn jeans.
"""
from __future__ import annotations

from dataclasses import dataclass

from . import palette as P
from .palette import Ramp
from .px import Canvas, Colour, h01, mix
from .skin import BODY, CORE, HEAD, LEFT_ARM, LEFT_LEG, RIGHT_ARM, RIGHT_LEG, Cube, Part

DUST: Colour = (196, 194, 184, 255)


@dataclass(frozen=True)
class Look:
    key: str
    title: str
    skin: Ramp
    wear: int      # 0 clean, 1 worn, 2 heavily worn
    cracks: int    # 0 round the core, 1 to the hands, 2 down the neck and arm (plus crystal)


LOOKS = (
    Look('A', '素净', P.ASH, 0, 0),
    Look('B', '风化', P.ASH_WARM, 1, 1),
    Look('C', '蚀深', P.ASH_BLUE, 2, 2),
)


# --- Cracks: one list for skins and glow --------------------------------------------------------------------------

@dataclass(frozen=True)
class Crack:
    cube: Cube
    face: str      # front, back, left, right, top, bottom (see Part)
    x: int
    y: int
    dist: int      # steps from the core: the glow fades with it


def cracks(look: Look) -> list[Crack]:
    """The crack pixels for a look. The core covers the head's front at columns 2-5, rows 1-3."""
    c = [
        # Up and left to the hairline, round onto the right side.
        Crack(HEAD, 'front', 1, 2, 1), Crack(HEAD, 'front', 0, 1, 2), Crack(HEAD, 'right', 7, 0, 3),
        # Out to the left, under the eye's corner, round onto the left side.
        Crack(HEAD, 'front', 6, 3, 1), Crack(HEAD, 'front', 7, 4, 2), Crack(HEAD, 'left', 0, 5, 3),
        # Up into the hair, over the crown.
        Crack(HEAD, 'front', 4, 0, 1), Crack(HEAD, 'top', 4, 7, 2), Crack(HEAD, 'top', 5, 6, 3),
    ]
    if look.cracks >= 1:
        c += [
            Crack(HEAD, 'right', 6, 1, 4), Crack(HEAD, 'top', 0, 6, 5), Crack(HEAD, 'top', 5, 5, 4),
            Crack(HEAD, 'left', 1, 6, 4), Crack(HEAD, 'left', 2, 6, 5),
            Crack(HEAD, 'front', 3, 4, 1), Crack(HEAD, 'front', 3, 5, 2),
            # Veins on the backs of the hands.
            Crack(RIGHT_ARM, 'front', 1, 10, 8), Crack(RIGHT_ARM, 'front', 2, 11, 9),
            Crack(LEFT_ARM, 'front', 2, 10, 8), Crack(LEFT_ARM, 'front', 1, 11, 9),
        ]
    if look.cracks >= 2:
        c += [
            # Down the cheek to the jaw.
            Crack(HEAD, 'front', 6, 5, 3), Crack(HEAD, 'front', 6, 6, 4), Crack(HEAD, 'front', 5, 7, 5),
            Crack(HEAD, 'bottom', 5, 0, 6),
            # The neck, where the collar is open.
            Crack(BODY, 'front', 4, 0, 6), Crack(BODY, 'front', 3, 1, 7),
            # Along the right forearm.
            Crack(RIGHT_ARM, 'front', 1, 5, 7), Crack(RIGHT_ARM, 'front', 2, 6, 7), Crack(RIGHT_ARM, 'front', 2, 7, 8),
            Crack(RIGHT_ARM, 'front', 1, 8, 8), Crack(RIGHT_ARM, 'right', 3, 7, 9), Crack(RIGHT_ARM, 'right', 2, 8, 9),
            Crack(LEFT_ARM, 'left', 0, 10, 9), Crack(RIGHT_ARM, 'right', 2, 10, 9),
        ]
    return c


# Crystal growing out of the right shoulder (look C): body top and the arm's top and outer side.
CRYSTAL_SPOTS = [
    (BODY, 'top', 0, 1, 2), (BODY, 'top', 1, 2, 3), (BODY, 'top', 0, 2, 4),
    (RIGHT_ARM, 'top', 1, 1, 4), (RIGHT_ARM, 'top', 2, 2, 5), (RIGHT_ARM, 'top', 1, 2, 3),
    (RIGHT_ARM, 'right', 1, 0, 3), (RIGHT_ARM, 'right', 2, 0, 4), (RIGHT_ARM, 'right', 2, 1, 2),
]


def put(canvas: Canvas, cube: Cube, face: str, x: int, y: int, col: Colour | None) -> None:
    getattr(Part(canvas, cube), face)(x, y, col)


# --- Shading -------------------------------------------------------------------------------------------------------

def jitter(look: Look, *key) -> int:
    """A sparse -1/0/+1 a texel shifts its shade by: rare when clean, more often when worn."""
    p = (0.04, 0.09, 0.14)[look.wear]
    r = h01('j', *key)
    return -1 if r < p / 2 else (1 if r > 1 - p / 2 else 0)


class Painter:
    """Paints a skin. {@code seed} keeps two archetypes' noise apart."""

    def __init__(self, look: Look, seed: str):
        self.look, self.seed = look, seed
        self.c = Canvas(64, 64)

    def j(self, *key) -> int:
        return jitter(self.look, self.seed, *key)

    def chance(self, p: float, *key) -> bool:
        return h01(self.seed, *key) < p

    # A worn texel: dust settles on what faces up, grime gathers low down.
    def worn(self, col: Colour, up: bool, low: bool, *key) -> Colour:
        w = self.look.wear
        if w == 0:
            return col
        if up and self.chance((0.0, 0.3, 0.5)[w], 'dust', *key):
            return mix(col, DUST, 0.35 if w == 1 else 0.5)
        if low and self.chance((0.0, 0.18, 0.3)[w], 'grime', *key):
            return mix(col, P.GRIME[1], 0.55)
        return col

    def skin(self, i: int) -> Colour:
        return self.look.skin[i]


# --- Head -----------------------------------------------------------------------------------------------------------

def paint_head(pt: Painter, hair: Ramp, style: str) -> None:
    look, sk = pt.look, pt.skin
    head = Part(pt.c, HEAD)
    # Skin everywhere first, lit from above.
    for s, y in head.each_strip():
        face, x = head.face_of(s)
        base = 5 if y <= 2 else (4 if y <= 5 else 3)
        head.strip(s, y, sk(base + pt.j('head', s, y)))
    for x in range(8):
        for z in range(8):
            head.top(x, z, sk(5 + pt.j('top', x, z)))
            head.bottom(x, z, sk(2 + pt.j('chin', x, z)))
    # The face.
    f = head.front
    for x in (1, 2, 5, 6):
        f(x, 3, sk(3))                      # brow shadow
        f(x, 4, sk(1))                      # sunken sockets
    f(2, 4, (176, 184, 190, 255))           # milky eyes, looking a little inwards
    f(5, 4, (176, 184, 190, 255))
    f(1, 4, sk(0))
    f(6, 4, sk(0))
    f(3, 4, sk(5))                          # bridge of the nose
    f(4, 4, sk(5))
    f(3, 5, sk(3))                          # under the nose
    f(4, 5, sk(2))
    for x in (1, 6):
        f(x, 5, sk(3))                      # hollow cheeks
        f(x, 6, sk(3))
    for x in (2, 3, 4, 5):
        f(x, 6, P.FISSURE[0] if x in (2, 5) else sk(1))   # slack mouth
    f(3, 6, P.LINEN[3])                     # a tooth or two
    f(3, 7, P.FISSURE[0])                   # hanging jaw
    f(4, 7, P.FISSURE[1])
    f(2, 7, sk(2))
    f(5, 7, sk(2))
    # Ears.
    for side in (head.right, head.left):
        ez = (4, 3) if side == head.right else (3, 4)
        side(ez[0], 3, sk(3))
        side(ez[0], 4, sk(4))
        side(ez[1], 4, sk(2))
        side(ez[0], 5, sk(3))
    # Grime round the mouth and down the chin (worn looks): dried ash where blood would be.
    if look.wear >= 1:
        for x, y in ((2, 7), (5, 7), (4, 6)):
            f(x, y, mix(pt.c.get(HEAD.u + 8 + x, HEAD.v + 8 + y), P.GRIME[1], 0.6))
        head.bottom(3, 0, P.GRIME[1])
        head.bottom(4, 0, P.GRIME[2])
    if style == 'short':
        paint_short_hair(pt, head, hair)
    elif style == 'hood':
        paint_hood(pt, head)


def paint_short_hair(pt: Painter, head: Part, hair: Ramp) -> None:
    """Short, thinning hair: patchy on the crown, receding at the temples."""
    for x in range(8):
        for z in range(8):
            bald = pt.chance(0.18 if pt.look.wear else 0.08, 'bald', x, z) and 2 <= x <= 5 and 2 <= z <= 6
            if not bald:
                col = hair[3 + pt.j('hair', x, z) + (1 if (x + z) % 3 == 0 else 0)]
                head.top(x, z, pt.worn(col, True, False, 'hairtop', x, z))
    for x in (0, 1, 6, 7):
        head.front(x, 0, hair[3])
    head.front(0, 1, hair[2])
    head.front(7, 1, hair[2])
    for side in (head.right, head.left):
        for z in range(8):
            for y in range(3):
                if y < 2 or z % 2 == 0 or (side == head.right and z < 4) or (side == head.left and z > 3):
                    side(z, y, hair[3 - (y == 2) + pt.j('side', z, y)])
        # Sideburn by the ear.
        side(5 if side == head.right else 2, 3, hair[2])
    for x in range(8):
        for y in range(7):
            if y < 5 or (y == 5 and x % 3 != 1) or (y == 6 and x % 3 == 0):
                head.back(x, y, hair[3 - (y >= 4) + pt.j('back', x, y)])


def paint_hood(pt: Painter, head: Part) -> None:
    """A hoodie's hood, up: covers crown, back and sides; its rim frames the face."""
    cloth = P.CHARCOAL
    for x in range(8):
        for z in range(8):
            col = cloth[5 + (1 if z >= 5 else 0) + pt.j('hoodtop', x, z)]
            if x == 4 and z < 7:
                col = cloth[4]                              # the seam over the crown
            head.top(x, z, pt.worn(col, True, False, 'hoodtop', x, z))
    for side in (head.right, head.left):
        for z in range(8):
            for y in range(8):
                front_edge = (z == 7) if side == head.right else (z == 0)
                col = cloth[5 if front_edge else 4 - (y >= 6) + pt.j('hoodside', z, y, side == head.right)]
                side(z, y, pt.worn(col, False, y >= 6, 'hoodside', z, y))
    for x in range(8):
        for y in range(8):
            col = cloth[4 - (y >= 6) + pt.j('hoodback', x, y)]
            if x == 4 and 1 <= y <= 5:
                col = cloth[3]                              # back seam
            head.back(x, y, pt.worn(col, False, y >= 6, 'hoodback', x, y))
    # The rim round the face, and a few strands of hair under it.
    for x in range(8):
        head.front(x, 0, cloth[6] if 1 <= x <= 6 else cloth[5])
    for y in range(1, 8):
        head.front(0, y, cloth[5] if y < 7 else cloth[4])
        head.front(7, y, cloth[5] if y < 7 else cloth[4])
    head.front(1, 1, P.HAIR_DARK[3])
    head.front(6, 1, P.HAIR_DARK[2])
    head.front(1, 2, P.HAIR_DARK[2])


# --- Body, arms, legs --------------------------------------------------------------------------------------------------

def fill_cloth(pt: Painter, part: Part, ramp: Ramp, base: int, rows: range, tag: str, creases: tuple = ()) -> None:
    """Cloth over the strip rows given: lit from the top row, shadowed at the bottom, with a few long vertical folds and
    horizontal creases (elbows, knees, waist), then worn by the look. Folds, not per-texel noise, carry the texture."""
    for s in range(part.strip_w):
        face, x = part.face_of(s)
        fold = h01(pt.seed, 'fold', tag, s) < 0.14 and 0 < x < (part.cube.w if face in ('front', 'back') else part.cube.d) - 1
        f0 = rows.start + 1 + int(h01(pt.seed, 'f0', tag, s) * 3)
        f1 = f0 + 1 + int(h01(pt.seed, 'f1', tag, s) * 3)
        for y in rows:
            i = base
            if y == rows.start:
                i += 1
            elif y == rows.stop - 1:
                i -= 1
            if fold and f0 <= y <= f1:
                i -= 1
            if y in creases and face in ('front', 'back') and h01(pt.seed, 'crease', tag, s, y) < 0.7:
                i -= 1
            elif y + 1 in creases and face in ('front', 'back') and h01(pt.seed, 'crease', tag, s, y) < 0.35:
                i += 1
            i += pt.j(tag, s, y)
            part.strip(s, y, pt.worn(ramp[i], False, y >= rows.stop - 3, tag, s, y))


def fill_top(pt: Painter, part: Part, ramp: Ramp, base: int, tag: str) -> None:
    for x in range(part.cube.w):
        for z in range(part.cube.d):
            part.top(x, z, pt.worn(ramp[base + 1 + pt.j(tag + 'top', x, z)], True, False, tag + 'top', x, z))


def fill_bottom(pt: Painter, part: Part, ramp: Ramp, base: int, tag: str) -> None:
    for x in range(part.cube.w):
        for z in range(part.cube.d):
            part.bottom(x, z, ramp[base - 1 + pt.j(tag + 'bot', x, z)])


def fill_skin(pt: Painter, part: Part, rows: range, tag: str, base: int = 4) -> None:
    for s in range(part.strip_w):
        for y in rows:
            part.strip(s, y, pt.skin(base + (1 if y == rows.start else 0) + pt.j(tag, s, y)))


def hand(pt: Painter, part: Part, tag: str) -> None:
    """Rows 10-11: an ashen hand, fingertips blackened."""
    fill_skin(pt, part, range(10, 12), tag + 'hand')
    for s in range(part.strip_w):
        face, x = part.face_of(s)
        if face == 'front' and x in (0, 2):
            part.strip(s, 11, pt.skin(2))              # gaps between the fingers
        if face == 'back':
            part.strip(s, 10, pt.skin(5))              # knuckles
    for x in range(4):
        for z in range(4):
            part.bottom(x, z, pt.skin(1) if (x + z) % 2 else P.GRIME[2])


def ragged_edge(pt: Painter, part: Part, y: int, ramp: Ramp, base: int, tag: str) -> None:
    """A torn hem on row y: every so often the cloth hangs a texel lower."""
    for s in range(part.strip_w):
        if pt.chance(0.45, 'rag', tag, s):
            part.strip(s, y, ramp[base - 1])


def tear(pt: Painter, part: Part, face: str, pts, tag: str) -> None:
    """A hole in the cloth showing skin, its edge a shade darker."""
    for x, y in pts:
        getattr(part, face)(x, y, pt.skin(3 + pt.j(tag, x, y)))


# --- The shambler: maintenance worker --------------------------------------------------------------------------------

def shambler(look: Look) -> Canvas:
    pt = Painter(look, 'shambler')
    cloth, band = P.WORK, P.CALCITE
    paint_head(pt, P.HAIR_DUST, 'short')

    body = Part(pt.c, BODY)
    fill_cloth(pt, body, cloth, 3, range(0, 12), 'body', creases=(8,))
    fill_top(pt, body, cloth, 3, 'body')
    fill_bottom(pt, body, cloth, 3, 'body')
    # Open collar: the neck shows; the collar flaps lie either side.
    for x in (2, 5):
        body.front(x, 0, cloth[5])
        body.front(x, 1, cloth[4])
    for x in (3, 4):
        body.front(x, 0, pt.skin(4))
    body.front(3, 1, pt.skin(3))
    body.front(4, 1, pt.skin(3))
    for x in range(8):
        body.top(x, 3, cloth[5] if x in (2, 5) else body_top_neck(pt, x))
    # Zip down the middle, a chest pocket with its flap.
    for y in range(2, 9):
        body.front(4, y, cloth[2] if y > 2 else P.IRON[4])
    for x in (5, 6):
        body.front(x, 2, cloth[5])
        body.front(x, 3, cloth[3])
        body.front(x, 4, cloth[2] if x == 6 else cloth[3])
    # The dull reflective band round the chest.
    for s in range(body.strip_w):
        body.strip(s, 5, pt.worn(band[3 + pt.j('band', s)], False, True, 'band', s))
        body.strip(s, 6, cloth[2])
    # Belt and buckle.
    for s in range(body.strip_w):
        body.strip(s, 9, P.LEATHER[2 + pt.j('belt', s)])
    body.front(3, 9, P.COPPER[3])
    body.front(4, 9, P.COPPER[4])
    # A stencil on the back: the city works emblem, half worn off.
    for x, y in ((2, 2), (3, 1), (4, 1), (5, 2), (2, 3), (5, 3), (3, 3), (4, 3)):
        if look.wear < 2 or (x + y) % 3:
            body.back(x, y, cloth[5])
    if look.wear >= 1:
        tear(pt, body, 'front', [(1, 7), (2, 7), (1, 8), (2, 8), (2, 6)], 'bodytear')
        for x, y in ((0, 10), (1, 11), (6, 10), (7, 11), (5, 7)):
            body.front(x, y, P.GRIME[2])

    # Right sleeve torn off above the elbow; left one whole to the cuff.
    ra = Part(pt.c, RIGHT_ARM)
    fill_cloth(pt, ra, cloth, 3, range(0, 5), 'ra')
    ragged_edge(pt, ra, 4, cloth, 3, 'ra')
    fill_skin(pt, ra, range(5, 10), 'raskin')
    hand(pt, ra, 'ra')
    fill_top(pt, ra, cloth, 3, 'ra')
    la = Part(pt.c, LEFT_ARM)
    fill_cloth(pt, la, cloth, 3, range(0, 10), 'la', creases=(5,))
    for s in range(la.strip_w):
        la.strip(s, 9, cloth[2])                         # cuff
        la.strip(s, 5, band[3] if look.wear < 2 else band[2])   # band on the sleeve too
    hand(pt, la, 'la')
    fill_top(pt, la, cloth, 3, 'la')

    for cube, tag in ((RIGHT_LEG, 'rl'), (LEFT_LEG, 'll')):
        leg = Part(pt.c, cube)
        fill_cloth(pt, leg, cloth, 3, range(0, 9), tag, creases=(6,))
        fill_top(pt, leg, cloth, 2, tag)
        # Worn knee patch.
        for x in (1, 2):
            leg.front(x, 5, cloth[4])
            leg.front(x, 6, cloth[2])
        # Work boots.
        for s in range(leg.strip_w):
            face, x = leg.face_of(s)
            leg.strip(s, 9, P.LEATHER[4] if face == 'front' else P.LEATHER[3])
            leg.strip(s, 10, P.LEATHER[2 + pt.j(tag + 'boot', s)])
            leg.strip(s, 11, P.LEATHER[0])
        leg.front(1, 9, P.LEATHER[2])                    # laces
        leg.front(2, 10, P.LEATHER[4])
        for x in range(4):
            for z in range(4):
                leg.bottom(x, z, P.LEATHER[0] if (x + z) % 3 else P.LEATHER[1])
        if look.wear >= 2:
            tear(pt, leg, 'front', [(0, 3), (1, 3), (0, 4)] if tag == 'rl' else [(2, 1), (3, 2)], tag + 'tear')

    finish(pt)
    return pt.c


def body_top_neck(pt: Painter, x: int):
    """The neck's top row on the body (the shoulders' front edge): skin in the middle."""
    return pt.skin(3) if x in (3, 4) else None


# --- The runner: courier ---------------------------------------------------------------------------------------------

def runner(look: Look) -> Canvas:
    pt = Painter(look, 'runner')
    hoodie, jeans = P.CHARCOAL, P.DENIM
    paint_head(pt, P.HAIR_DARK, 'hood')

    body = Part(pt.c, BODY)
    fill_cloth(pt, body, hoodie, 4, range(0, 12), 'body', creases=(6,))
    fill_top(pt, body, hoodie, 4, 'body')
    fill_bottom(pt, body, hoodie, 4, 'body')
    # Zip pulled open at the throat.
    for y in (0, 1):
        body.front(3, y, pt.skin(4 - y))
        body.front(4, y, pt.skin(3 - y))
    body.front(3, 2, hoodie[1])
    body.front(4, 2, hoodie[1])
    for y in range(3, 11):
        body.front(4, y, hoodie[2])
    body.front(4, 3, P.IRON[5])                          # the zip's pull
    # Drawstrings.
    body.front(2, 1, P.LINEN[3])
    body.front(2, 2, P.LINEN[2])
    body.front(5, 1, P.LINEN[3])
    body.front(5, 2, P.LINEN[2])
    body.front(5, 3, P.LINEN[1])
    # Kangaroo pocket.
    for x in range(1, 7):
        if x != 4:
            body.front(x, 7, hoodie[4])
    for y in (8, 9):
        body.front(1, y, hoodie[2])
        body.front(6, y, hoodie[2])
    # Ribbed hem.
    for s in range(body.strip_w):
        body.strip(s, 11, hoodie[2] if s % 2 else hoodie[3])
    # The hood's fold lying on the shoulders at the back.
    for x in range(1, 7):
        body.back(x, 0, hoodie[4])
        body.back(x, 1, hoodie[2] if x in (1, 6) else hoodie[3])
    # A courier's bag strap, from the left shoulder across to the right hip and round the back.
    strap = P.OLIVE
    for x, y in ((6, 0), (6, 1), (5, 2), (5, 3), (4, 4), (3, 5), (3, 6), (2, 7), (1, 8), (1, 9), (0, 10)):
        body.front(x, y, strap[4] if y % 3 else strap[3])
        if x + 1 < 8 and y % 2 == 0:
            body.front(x + 1, y, strap[2])
    body.front(3, 5, P.IRON[5])                          # the strap's buckle
    for y in range(0, 12):
        body.back(1 + y * 6 // 12, y, strap[3])
    for x in range(1, 4):
        body.top(x + 4, x - 1, strap[4])
    if look.wear >= 1:
        tear(pt, body, 'left', [(1, 6), (2, 6), (1, 7)], 'bodytear')
        for x, y in ((6, 4), (5, 5), (2, 10)):
            body.front(x, y, P.GRIME[1])

    # Sleeves pushed up to the elbow: thin bare forearms.
    for cube, tag in ((RIGHT_ARM, 'ra'), (LEFT_ARM, 'la')):
        arm = Part(pt.c, cube)
        fill_cloth(pt, arm, hoodie, 4, range(0, 5), tag)
        for s in range(arm.strip_w):
            arm.strip(s, 4, hoodie[5] if s % 3 else hoodie[3])   # the bunched cuff
        fill_skin(pt, arm, range(5, 10), tag + 'skin')
        for y in (6, 8):
            arm.front(1, y, pt.skin(3))                  # tendons
        hand(pt, arm, tag)
        fill_top(pt, arm, hoodie, 4, tag)

    for cube, tag in ((RIGHT_LEG, 'rl'), (LEFT_LEG, 'll')):
        leg = Part(pt.c, cube)
        fill_cloth(pt, leg, jeans, 3, range(0, 10), tag, creases=(4, 7))
        fill_top(pt, leg, jeans, 3, tag)
        # Outer seam, stitched lighter.
        seam = leg.right if cube is RIGHT_LEG else leg.left
        for y in range(0, 10):
            seam(2 if cube is RIGHT_LEG else 1, y, jeans[5] if y % 2 else jeans[4])
        # Knee torn open.
        hole = [(1, 5), (2, 5), (1, 6)] if cube is RIGHT_LEG else [(2, 6), (1, 6), (2, 7)]
        if look.wear == 0:
            hole = hole[:1]
        tear(pt, leg, 'front', hole, tag + 'knee')
        for x, y in hole:
            leg.front(x, y - 1, jeans[5])                # frayed threads above
        # Trainers, once white.
        shoe = P.LINEN
        for s in range(leg.strip_w):
            face, x = leg.face_of(s)
            leg.strip(s, 10, pt.worn(shoe[3 if face != 'back' else 2], True, True, tag + 'shoe', s))
            leg.strip(s, 11, P.IRON[2])
        leg.front(1, 10, shoe[4])
        leg.front(2, 10, shoe[2])
        for x in range(4):
            for z in range(4):
                leg.bottom(x, z, P.IRON[1])

    finish(pt)
    return pt.c


# --- Shared finish: cracks, core, crystal --------------------------------------------------------------------------------

def finish(pt: Painter) -> None:
    look = pt.look
    for k in cracks(look):
        dark = P.FISSURE[1] if k.dist <= 3 else P.FISSURE[2]
        put(pt.c, k.cube, k.face, k.x, k.y, dark)
    paint_core(pt.c)
    if look.cracks >= 2:
        for cube, face, x, y, shade in CRYSTAL_SPOTS:
            put(pt.c, cube, face, x, y, P.CRYSTAL[shade])


def paint_core(c: Canvas) -> None:
    """The core crystal itself, unlit: violet-blue facets with a hard highlight."""
    core = Part(c, CORE)
    rows = [(3, 4, 4, 3), (2, 5, 4, 2), (1, 2, 2, 1)]
    for y, row in enumerate(rows):
        for x, i in enumerate(row):
            core.front(x, y, P.CRYSTAL[i])
    for x in range(4):
        core.top(x, 0, P.CRYSTAL[4])
        core.bottom(x, 0, P.CRYSTAL[1])
        for y in range(3):
            core.back(x, y, P.CRYSTAL[1])
    for y in range(3):
        core.right(0, y, P.CRYSTAL[2])
        core.left(0, y, P.CRYSTAL[2])


def glow(look: Look) -> Canvas:
    """Full-bright, added over the skin (RenderType.eyes): black where nothing glows, so transparent everywhere else."""
    c = Canvas(64, 64)
    for k in cracks(look):
        i = 4 if k.dist <= 1 else 3 if k.dist <= 3 else 2 if k.dist <= 6 else 1
        put(c, k.cube, k.face, k.x, k.y, P.MANA[i])
    core = Part(c, CORE)
    rows = [(2, 3, 3, 2), (2, 4, 3, 2), (1, 2, 2, 1)]
    for y, row in enumerate(rows):
        for x, i in enumerate(row):
            core.front(x, y, P.MANA[i])
    for x in range(4):
        core.top(x, 0, P.MANA[3])
        core.bottom(x, 0, P.MANA[2])
        for y in range(3):
            core.back(x, y, P.MANA[2])
    for y in range(3):
        core.right(0, y, P.MANA[3])
        core.left(0, y, P.MANA[3])
    if look.cracks >= 2:
        for cube, face, x, y, shade in CRYSTAL_SPOTS:
            if shade >= 4:
                put(c, cube, face, x, y, P.MANA[1])
    return c


def flash(look: Look) -> Canvas:
    """The white flash of a shattering core: every texel the glow lights, white (CoreGlowLayer fades it out)."""
    g = glow(look)
    c = Canvas(g.w, g.h)
    for y in range(g.h):
        for x in range(g.w):
            if g.opaque(x, y):
                c.put(x, y, (255, 255, 255, 255))
    return c


# --- The elite, 蚀深 (decision 40): sample C, and crystals bursting from the right shoulder --------------------------

# InfectedModel's crystal parts under the right arm (#107), on the sheet's top right, 48,0 to 64,6.
CRYSTAL_BIG = Cube('crystal_big', 48, 0, 2, 4, 2)
CRYSTAL_FRONT = Cube('crystal_front', 56, 0, 1, 3, 1)
CRYSTAL_BACK = Cube('crystal_back', 60, 0, 1, 2, 1)
CRYSTALS = (CRYSTAL_BIG, CRYSTAL_FRONT, CRYSTAL_BACK)


def paint_crystals(c: Canvas, lit: bool = False, cubes=CRYSTALS) -> None:
    """The shoulder crystals' faces (or those of ``cubes``): facets lit from the front and the tip, darker at the root; for the glow layer
    (``lit``), mana light, brightest at the tips."""
    ramp = P.MANA if lit else P.CRYSTAL
    for cube in cubes:
        part = Part(c, cube)
        for y in range(cube.h):
            tip = 1 if y == 0 else 0
            root = 1 if y == cube.h - 1 else 0
            for z in range(cube.d):
                part.right(z, y, ramp[2 + tip - root])
                part.left(z, y, ramp[1 + tip - root + (0 if lit else 0)])
            for x in range(cube.w):
                part.front(x, y, ramp[(4 if lit else 4) + tip - root])
                part.back(x, y, ramp[1 + tip])
        for x in range(cube.w):
            for z in range(cube.d):
                part.top(x, z, ramp[5] if lit else ramp[5])
                part.bottom(x, z, ramp[1] if not lit else None)
        if cube.w > 1 and not lit:
            part.front(0, 0, P.AMETHYST[7])                          # a hard glint on the big one's tip


def elite_skin(base) -> Canvas:
    c = base(next(l for l in LOOKS if l.key == 'C'))
    paint_crystals(c)
    return c


def elite_glow() -> Canvas:
    g = glow(next(l for l in LOOKS if l.key == 'C'))
    paint_crystals(g, lit=True)
    return g


# --- What they are inside: the cut where a head or a limb came off ----------------------------------------------------

# Cuts' model parts (Cuts.create): a crust the size of a limb's end, and the points standing out of it.
CUT_CRUST = Cube('crust', 0, 0, 4, 1, 4)
CUT_POINTS = (Cube('big', 16, 0, 2, 3, 2), Cube('front', 24, 0, 1, 2, 1), Cube('back', 28, 0, 1, 2, 1))


def cut() -> Canvas:
    """Crystal in a rim of ash, no flesh: drawn over the stump and over what fell off, for every kind of infected."""
    c = Canvas(32, 16)
    crust = Part(c, CUT_CRUST)
    for x in range(4):
        for z in range(4):
            rim = x in (0, 3) or z in (0, 3)
            n = h01('cut', x, z)
            crust.top(x, z, (P.ASH[2] if n < 0.45 else P.CRYSTAL[1]) if rim else P.CRYSTAL[2 + int(n * 3)])
            crust.bottom(x, z, P.CRYSTAL[0])
    for i in range(4):
        for face in ('front', 'back', 'left', 'right'):
            n = h01('rim', face, i)
            getattr(crust, face)(i, 0, P.ASH[2] if n < 0.4 else P.CRYSTAL[1] if n < 0.75 else P.CRYSTAL[3])
    paint_crystals(c, cubes=CUT_POINTS)
    return c


def whiten(g: Canvas) -> Canvas:
    c = Canvas(g.w, g.h)
    for y in range(g.h):
        for x in range(g.w):
            if g.opaque(x, y):
                c.put(x, y, (255, 255, 255, 255))
    return c


def export(root) -> list:
    """apoc-mobs' infected per entity type, as the renderer reads them (#88): ``textures/entity/infected/<id>.png``,
    ``<id>_glow.png`` and ``<id>_glow_flash.png``.

    - shambler, runner: the plain look A 素净 (decision 34). Both get the same glow: A's cracks sit on skin both outfits
      leave bare.
    - shambler_elite, runner_elite: 蚀深, sample C (decision 40): corpse-blue skin, more cracks, and the shoulder
      crystals (#107's model part) painted and lit.

    - cut: the crystal where a head or a limb came off, one for all of them.

    The outer layers (``<id>_outer.png``) stay mobs' transparent placeholders for now."""
    from .export import assets
    out = assets(root, 'mobs', 'apoc_mobs') / 'textures/entity/infected'
    a = next(l for l in LOOKS if l.key == 'A')
    files = [cut().save(out / 'cut.png')]
    for name, skin in (('shambler', shambler), ('runner', runner)):
        files += [skin(a).save(out / f'{name}.png'), glow(a).save(out / f'{name}_glow.png'),
                  flash(a).save(out / f'{name}_glow_flash.png')]
        g = elite_glow()
        files += [elite_skin(skin).save(out / f'{name}_elite.png'), g.save(out / f'{name}_elite_glow.png'),
                  whiten(g).save(out / f'{name}_elite_glow_flash.png')]
    return files
