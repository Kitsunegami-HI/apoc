"""apoc-mobs' infected that are no longer the shape of a person: the ray that carries others over walls, and the great one that
walks before a horde behind plates of its own bone. Written as {@code strains} writes growths (x to one's right as one faces it, y
up, z out towards one), on bones of their own.
"""
from __future__ import annotations

import math

from . import palette as P
from .palette import Ramp, ramp
from .partmodel import BOTTOM, TOP, Lit, Model, Texel
from .px import h01
from .strains import Growth, flat, gem, lump

HIDE = ramp('hide', '#1a1c22', '#292d35', '#3b414a', '#50575f', '#686f74', '#81888a', '#9ca2a1')
"""The ray's back: of a grey sky's darker side."""
BONE = ramp('bone', '#4b4538', '#6a6250', '#8b826c', '#aaa18a', '#c5bda6', '#dbd5c2', '#ece8da')


class Beast(Growth):
    """A growth that is the whole of it: its bones are what it says they are."""

    def __init__(self):
        self.model = Model()
        self.bones = {}

    def bone(self, name: str, on: str | None, at) -> None:
        self.bones[name] = self.model.group(name, (at[0], at[1], -at[2]), self.bones[on] if on else None)

    def other_side(self, name: str) -> None:
        """The bone ``name`` (a left one) and all on it again on the right."""
        self.model.mirrored(self.bones[name], lambda n: n.replace('left', 'right'))


def flesh(of: Ramp, base: int, tag: str, veins: float = 1.0, lit: bool = True):
    """Dead skin in soft blotches, a vein running down it here and there, alight where it is thick."""
    seed = h01(tag, 'seed') * 9

    def paint(t: Texel):
        n, soft = h01(tag, t.face, t.i, t.j), h01(tag, 'soft', t.face, t.i // 3, t.j // 2)
        run = abs(math.sin(t.i * 0.52 + 0.9 * math.sin(t.j * 0.42 + seed) + seed))
        if veins and t.face not in (TOP, BOTTOM) and run < 0.075 * veins and h01(tag, 'gap', t.face, t.i // 2, t.j // 4) > 0.45:
            c = P.CRYSTAL[3 if n < 0.75 else 4]
            return Lit(c, c) if lit else c
        i = base + (2 if t.face == TOP else -2 if t.face == BOTTOM else 1 if t.j < t.h * 0.25 else -1 if t.j > t.h * 0.8 else 0)
        return of[max(0, min(len(of) - 1, i + (1 if soft > 0.72 else -1 if soft < 0.24 else 0) - (n < 0.06)))]
    return paint


# --- The ray -----------------------------------------------------------------------------------------------------------------------

def leading(x: float) -> float:
    """How far forward a wing goes ``x`` from the middle."""
    return 10 - 0.0078 * (x - 6) ** 2 - 0.14 * (x - 6)


def trailing(x: float) -> float:
    """How far back, in scallops between its fingers."""
    return -13 + 0.1 * (x - 6) + 2.2 * abs(math.sin((x - 6) / 36 * math.pi * 3.5))


def web(tag: str):
    """A wing's skin: dark above, pale below with the veins in it alight, ragged behind, a hole here and there."""
    def paint(t: Texel):
        if t.face not in (TOP, BOTTOM):
            return None
        x, z = abs(t.x), -t.z
        n = h01(tag, int(x), int(t.z + 64))
        if z > leading(x) or z < trailing(x) + (1.6 if n > 0.6 else 0) or h01(tag, 'hole', int(x) // 2, int(t.z + 64) // 2) > 0.985 and z < 2:
            return None
        edge = z > leading(x) - 1.6
        of, base = (HIDE, 3) if t.face == TOP else (P.ASH, 5)
        vein = abs(math.sin((z + 0.45 * x) * 0.42 + 0.3 * math.sin(x * 0.5)))
        if vein > 0.985 and n > 0.35 and not edge:
            c = P.CRYSTAL[4 if t.face == BOTTOM else 3]
            return Lit(c, c)
        finger = abs((x - 6) / 36 * 3.5 % 1 - 0.5) > 0.44
        return of[base + (1 if edge or finger else 0) + (1 if n > 0.86 else -1 if n < 0.16 else 0)]
    return paint


def ray() -> Beast:
    """A flat grey thing five blocks across, a core under its belly between two long arms, which hold whom it carries."""
    b = Beast()
    b.bone('body', None, (0, 24, 0))
    back = lambda tag, base=3: flesh(HIDE, base, tag, 0)
    b.box('body', (12, 5, 22), (-6, 21.5, -11), back('trunk'))
    b.box('body', (8, 2, 18), (-4, 26, -10), back('ridge', 4))
    b.box('body', (10, 1, 18), (-5, 20.6, -9), flesh(P.ASH, 5, 'belly'))
    b.box('body', (10, 4, 5), (-5, 22, 11), back('head'))
    b.box('body', (8, 1, 1), (-4, 23, 15.6), flat(P.FISSURE[0]))                                  # the mouth
    b.box('body', (8, 1, 1), (-4, 22, 15.4), flat(BONE[4]))
    for z, h, a in ((6, 3, -12), (1, 4, -20), (-4, 3, -28)):                                        # crystal along the spine
        b.box('body', (1, h, 2), (-0.5, 27, z), gem(P.CRYSTAL), [('x', (0, 27, z + 1), a)])
    b.box('body', (5, 3, 6), (-2.5, 18.2, -4), gem(P.CRYSTAL, 1, True))                             # the core
    for x, a in ((-3.6, 14), (2.6, -14)):                                                          # ribs about it
        for z in (-4.4, -1.4, 1.6):
            b.box('body', (1, 4, 1), (x, 17.4, z), lump(BONE, 4, f'rib {x}{z}', rough=0.2), [('z', (x + 0.5, 21, z), a)])
    b.bone('fin_left', 'body', (5, 24, 14))
    b.box('fin_left', (2, 3, 7), (4, 22.4, 13), back('horn'))
    b.box('fin_left', (1, 1, 1), (5.2, 24, 13.4), flat(P.CRYSTAL[5], True))                         # an eye
    b.other_side('fin_left')

    for i, (name, on, x0, x1) in enumerate((('wing_left', 'body', 6, 20), ('wing_left_2', 'wing_left', 20, 32), ('wing_left_3', 'wing_left_2', 32, 43))):
        b.bone(name, on, (x0, 24, 0))
        b.box(name, (x1 - x0, 1, 26), (x0, 23.5, -14), web('web'))
        if i < 2:
            th = 3 - i
            for x in range(x0, x1, 4 if i == 0 else 6):                                             # the arm along its front, stepped back with it
                w = 4 if i == 0 else 6
                b.box(name, (min(w, x1 - x), th, 4 - i), (x, 24 - th / 2, leading(x + 2) - 4 + i), back(f'arm {x}'))
    b.other_side('wing_left')

    for i, (z, w) in enumerate(((-11, 4), (-20, 3), (-29, 2), (-38, 1)), 1):
        b.bone(f'tail_{i}', 'body' if i == 1 else f'tail_{i - 1}', (0, 24, z))
        b.box(f'tail_{i}', (w, w, 10), (-w / 2, 24 - w / 2, z - 9.5), back(f'tail {i}'))
        if i in (2, 3):
            b.box(f'tail_{i}', (1, 3, 3), (-0.5, 24, z - 5), gem(P.CRYSTAL), [('x', (0, 24, z - 4), -34)])
    b.box('tail_4', (1, 5, 5), (-0.5, 21.5, -51), lump(BONE, 3, 'sting', rough=0.2))

    b.bone('arm_left', 'body', (4, 21, 6))
    b.box('arm_left', (2, 9, 2), (3, 12.5, 5), flesh(P.ASH, 4, 'upper arm'))
    b.bone('hand_left', 'arm_left', (4, 13, 6))
    b.box('hand_left', (2, 9, 2), (3, 4.5, 5), flesh(P.ASH, 4, 'forearm'))
    for z in (4.2, 6.8):
        b.box('hand_left', (1, 3, 1), (2.4, 2, z), flat(P.ASH[2]), [('z', (3, 5, z), 22)])
    b.other_side('arm_left')
    return b


# --- What the ray brings ------------------------------------------------------------------------------------------------------------

def cloth(of: Ramp, base: int, tag: str):
    """What they had on: worn, in folds."""
    def paint(t: Texel):
        n = h01(tag, t.face, t.i, t.j)
        fold = (t.i + t.j // 2 + int(h01(tag, 'f') * 4)) % 5 == 0
        i = base + (1 if t.face == TOP else -2 if t.face == BOTTOM else 0) - fold + (1 if n > 0.86 else -1 if n < 0.12 else 0)
        return of[max(0, min(len(of) - 1, i))]
    return paint


def clump() -> Beast:
    """Several of them wound into one another, a block and a half through: backs outward, heads and arms where they will. How many
    there are it does not show."""
    b = Beast()
    b.bone('ball', None, (0, 12, 0))
    skin = lambda tag, base=4: flesh(P.ASH, base, tag, 0.7)
    wears = ((P.WORK, 3), (P.CHARCOAL, 3), (P.TEAL, 3), (P.OLIVE, 3), (P.LINEN, 3), (P.WORK, 2), (P.DENIM, 3))
    b.box('ball', (14, 14, 14), (-7, 5, -7), flesh(P.ASH_BLUE, 1, 'inside', 1.4))
    # The backs: each a trunk lying over the ball at its own slant.
    backs = (((9, 13, 5), (-9, 6, 5), (('z', (-4, 12, 7), 24),)), ((9, 13, 5), (0, 5, 5.4), (('z', (4, 12, 7), -32),)),
             ((5, 13, 9), (-11.4, 5, -5), (('x', (-9, 12, 0), 18),)), ((5, 13, 9), (6.4, 6, -4), (('x', (9, 12, 0), -26),)),
             ((9, 13, 5), (-4, 5, -11), (('z', (0, 12, -9), 40),)), ((13, 5, 9), (-7, 17.6, -5), (('z', (0, 19, 0), 9),)), ((13, 5, 9), (-6, 1, -4), (('z', (0, 4, 0), -8),)))
    for i, ((size, at, turns), (of, base)) in enumerate(zip(backs, wears)):
        b.box('ball', size, at, cloth(of, base, f'back {i}'), turns)
    # Arms round one another, legs that stick out.
    limbs = (((4, 12, 4), (-3, 9, 8.6), 62, 10), ((4, 12, 4), (3, 3, 8.4), -38, 0), ((4, 12, 4), (-11.6, 10, 1), 20, 50), ((4, 11, 4), (8.4, 10, -1), -14, -52),
             ((4, 12, 4), (-8, -3, 0), -24, 14), ((4, 12, 4), (5, -4, 2), 18, -20), ((4, 12, 4), (1, 16, -8), 58, -34), ((4, 11, 4), (-9, 15, 3), -66, 20), ((4, 11, 4), (2, 8, -12.4), 72, 0))
    for i, (size, at, az, ax) in enumerate(limbs):
        mid = (at[0] + 2, at[1] + 6, at[2] + 2)
        turns = [('z', mid, az), ('x', mid, ax)]
        of, base = wears[(i * 3 + 1) % len(wears)]
        w, h, d = size
        b.box('ball', (w, h - 5, d), at, cloth(of, base, f'sleeve {i}'), turns)                           # the sleeve, and the hand out of it
        b.box('ball', (w - 1, 5, d - 1), (at[0] + 0.5, at[1] + h - 5, at[2] + 0.5), skin(f'hand {i}'), turns)
    # Heads, not all the right way up; the cores of those that face out are what there is to aim at.
    heads = (((-6.4, 11, 7.6), 24, -6), ((2.6, 4.6, 8), -148, 0), ((8, 12, -1), -20, 0), ((-13, 4, -4), 70, 0), ((-2, 19.6, 0), 12, 30), ((-3, 8, -14), 100, 0))
    for i, (at, az, ax) in enumerate(heads):
        mid = tuple(v + 3.5 for v in at)
        turns = [('z', mid, az), ('x', mid, ax)]
        b.box('ball', (7, 7, 7), at, skin(f'head {i}', 5), turns)
        out = 1 if at[2] > -5 else -1
        front = at[2] + 6.6 if out > 0 else at[2] - 0.6
        b.box('ball', (4, 2, 1), (at[0] + 1.5, at[1] + 4, front), gem(P.CRYSTAL, 2, True), turns)
        for x in (1, 4):
            b.box('ball', (2, 1, 1), (at[0] + x, at[1] + 2.6, front - 0.2 * out), flat(P.FISSURE[0]), turns)
        b.box('ball', (4, 1, 1), (at[0] + 1.5, at[1] + 0.8, front - 0.2 * out), flat(P.FISSURE[0]), turns)
    return b


# --- The great one ------------------------------------------------------------------------------------------------------------------

def plated(tag: str, base: int = 4):
    """A plate of bone: pale, worn in long streaks, its rim chipped and darker, one crack down it with the violet at the bottom."""
    at, slant = 0.25 + h01(tag, 'at') * 0.5, (h01(tag, 'slant') - 0.5) * 0.9

    def paint(t: Texel):
        n, streak = h01(tag, t.face, t.i, t.j), h01(tag, 'streak', t.face, t.i, t.j // 5)
        edge = min(t.i, t.j, t.w - 1 - t.i, t.h - 1 - t.j)
        if t.face == 'NORTH' and t.w > 7 and t.h > 6:
            off = t.i - (t.w * at + (t.j - t.h / 2) * slant + 1.2 * math.sin(t.j * 1.1 + at * 9))
            if abs(off) < 0.55 and t.j > t.h * 0.15:
                return Lit(P.CRYSTAL[3], P.CRYSTAL[3]) if 0.3 < t.j / t.h < 0.8 else BONE[1]
            if 0.55 <= off < 1.5 and t.j > t.h * 0.15:
                return BONE[base + 1]
        i = base + (1 if t.face == TOP else -2 if t.face == BOTTOM else 0) - (edge == 0 and t.face != TOP) + (edge == 1 and t.j == 1)
        return BONE[max(0, min(6, i + (1 if streak > 0.8 else -1 if streak < 0.16 else 0) - (n < 0.05)))]
    return paint


def eyes(tag: str, many: float = 0.5, of: Ramp = P.ASH_BLUE, base: int = 2):
    """The dark behind the plates, where the others are that it is made of: pairs of eyes, some alight."""
    skin = flesh(of, base, tag, 0)

    def paint(t: Texel):
        if t.face in (TOP, BOTTOM):
            return skin(t)
        ci, cj = t.i // 7, t.j // 5
        here = h01(tag, 'eyes', t.face, ci, cj)
        i, j = t.i - ci * 7 - int(h01(tag, 'ox', t.face, ci, cj) * 3), t.j - cj * 5 - 1 - int(h01(tag, 'oy', t.face, ci, cj) * 2)
        if here < many and j == 0 and i in (0, 3):
            c = P.CRYSTAL[5 if here < many * 0.6 else 3]
            return Lit(c, c)
        if here < many and j in (-1, 0, 1) and -1 <= i <= 4:
            return of[base - 1]
        return skin(t)
    return paint


def bulwark() -> Beast:
    """Four and a half blocks of it, made of many: bone from its shoulders, its breast and its forearms, which shut before it like a
    wall when it lifts them. Its knees are what holds it up, and its weakness."""
    b = Beast()
    skin = lambda tag, base=4: flesh(P.ASH, base, tag)
    b.bone('hips', None, (0, 34, 0))
    b.box('hips', (16, 8, 11), (-8, 30, -5.5), skin('hips', 3))
    b.box('hips', (8, 7, 2), (-4, 27, 5), plated('loin', 3))
    b.bone('body', 'hips', (0, 37, 0))
    b.box('body', (20, 12, 13), (-10, 37, -6), eyes('gut', 0.45))
    b.box('body', (26, 13, 15), (-13, 47, -8), eyes('breast', 0.5))
    b.box('body', (22, 6, 11), (-11, 59, -10), skin('hump', 3))
    for i, (w, h, x, y, z, a) in enumerate(((13, 9, -13, 49, 7.2, 8), (13, 9, 0.6, 50, 7.8, -9), (11, 8, -11.4, 41.4, 6.4, -10), (11, 8, 1, 41, 7, 7), (12, 6, -6, 36, 6.6, 2))):
        b.box('body', (w, h, 2), (x, y, z), plated(f'breast {i}'), [('z', (x + w / 2, y + h / 2, z), a), ('x', (0, y, z), 6)])
    for i, (w, d, x, y, z, a) in enumerate(((10, 12, -15, 61, -9, 24), (10, 12, 5, 61.4, -9, -22), (12, 10, -6, 63.6, -11.5, 3))):       # over the shoulders
        b.box('body', (w, 2, d), (x, y, z), plated(f'top {i}', 5), [('z', (x + w / 2, y, z), a)])
    for i, (x, y, h, a) in enumerate(((-8, 62, 9, 20), (-3, 64, 12, 6), (3, 64, 10, -10), (8, 61, 8, -24))):                              # and spines behind
        b.box('body', (3, h, 2), (x - 1.5, y, -11), plated(f'spine {i}', 3), [('z', (x, y, 0), a), ('x', (0, y, -10), -26)])

    for i, (x, y, a) in enumerate(((-7.5, 50, 14), (4, 52.6, -20), (-1.4, 42, 4))):                    # those it took last, not all the way in yet
        turn = [('z', (x, y, 0), a)]
        b.box('body', (7, 7, 4), (x - 3.5, y - 3.5, -11), skin(f'other {i}', 4), turn)
        for ex in (-2, 1):
            b.box('body', (1, 1, 1), (x + ex, y, -11.3), flat(P.CRYSTAL[5], i != 2), turn)
        b.box('body', (3, 1, 1), (x - 1.5, y - 2.4, -11.2), flat(P.FISSURE[0]), turn)
    for i, (x, y, a, l) in enumerate(((-11, 48, 26, 11), (9, 47, -18, 12), (1, 39, 8, 9))):
        b.box('body', (3, l, 3), (x, y - l, -10.4), skin(f'arm {i}'), [('z', (x + 1.5, y, 0), a), ('x', (0, y, -9), 14)])

    b.bone('head', 'body', (0, 59, 6))
    b.box('head', (8, 8, 8), (-4, 57, 4), skin('skull', 5))
    b.box('head', (8, 2, 1), (-4, 60.4, 11.6), flat(P.FISSURE[0]))
    for x in (-3, 1):
        b.box('head', (2, 1, 1), (x, 60.8, 12), flat(P.CRYSTAL[5], True))
    b.box('head', (6, 2, 1), (-3, 57.4, 11.7), flat(P.FISSURE[0]))
    for x in (-3, -1, 1):
        b.box('head', (1, 1, 1), (x + 0.5, 58.6, 12), flat(BONE[5]))
    b.box('head', (10, 3, 9), (-5, 63, 3.4), plated('brow'))
    b.box('head', (4, 3, 2), (-2, 62.6, 11.4), gem(P.CRYSTAL, 2, True))                             # its core, under the brow

    b.bone('arm_left', 'body', (14, 58, -1))
    b.box('arm_left', (9, 18, 9), (12, 41, -5.5), skin('upper'))
    b.box('arm_left', (12, 9, 13), (11.4, 53, -7.5), plated('shoulder'), [('z', (15, 57, 0), -12)])
    b.box('arm_left', (9, 7, 11), (14, 46.4, -6.5), plated('under shoulder', 3), [('z', (17, 52, 0), -8)])
    b.bone('forearm_left', 'arm_left', (16.5, 42, -1))
    b.box('forearm_left', (9, 16, 9), (12, 25, -5.5), skin('fore'))
    b.box('forearm_left', (10, 8, 10), (11.5, 17.5, -6), skin('fist', 3))
    for z in (-5.4, -2, 1.4):
        b.box('forearm_left', (2, 4, 2), (10.6, 14.4, z), skin(f'finger {z}', 3))
    b.box('forearm_left', (15, 15, 2), (9, 29.6, 3.6), plated('wall high'), [('z', (17, 37, 0), -3)])         # half of the wall
    b.box('forearm_left', (14, 15, 2), (9.4, 15.6, 4.4), plated('wall low'), [('z', (17, 25, 0), 4)])
    b.box('forearm_left', (2, 20, 9), (20.8, 20, -5), plated('wall side', 3), [('z', (21, 30, 0), -3)])
    b.other_side('arm_left')

    b.bone('leg_left', None, (5, 33, 0))
    b.box('leg_left', (8, 13, 9), (1.2, 20, -4.5), skin('thigh'))
    b.box('leg_left', (6, 9, 2), (2.6, 23.4, 4.2), plated('thigh plate', 3), [('z', (5, 28, 0), -6)])
    b.bone('shin_left', 'leg_left', (5, 20, 0))
    b.box('shin_left', (6, 5, 6), (2.2, 17, -2.4), gem(P.CRYSTAL, 1, True))                          # the knee
    b.box('shin_left', (8, 14, 8), (1.2, 3, -4.5), skin('shin'))
    b.box('shin_left', (9, 4, 12), (0.7, 0, -4.5), skin('foot', 3))
    b.box('shin_left', (6, 8, 2), (2.2, 6, 3.4), plated('shin plate', 3), [('z', (5, 10, 0), 5)])
    b.other_side('leg_left')
    return b


# --- Into the mod -------------------------------------------------------------------------------------------------------------------

JAVA = '''package dev.apoc.mobs.client;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * The infected that are no longer the shape of a person: whole models, the parts with a name for the game to move. The ray's
 * middle is a block and a half over where it is, whoever it carries hangs from its hands. Written by tools/art (great_kinds.py):
 * change that, not this.
 */
public final class GreatModels {
    private GreatModels() {}
@METHODS@}
'''
KINDS = {'ray': (ray, 256), 'clump': (clump, 256), 'bulwark': (bulwark, 256)}


def export(root) -> list:
    from .export import assets
    out = assets(root, 'mobs', 'apoc_mobs') / 'textures/entity/infected'
    files, methods = [], ''
    for name, (draw, size) in KINDS.items():
        model = draw().model
        sheet, lit = model.paint(size)
        files += [sheet.save(out / f'{name}.png'), lit.save(out / f'{name}_glow.png')]
        body = '\n'.join('        ' + line for line in model.java())
        methods += (f'\n    public static LayerDefinition {name}() {{\n        MeshDefinition mesh = new MeshDefinition();\n'
                    f'        PartDefinition root = mesh.getRoot();\n{body}\n        return LayerDefinition.create(mesh, {size}, {size});\n    }}\n')
    path = root / 'apoc-mobs/src/main/java/dev/apoc/mobs/client/GreatModels.java'
    path.write_text(JAVA.replace('@METHODS@', methods), encoding='utf-8', newline='\n')
    return [*files, path]
