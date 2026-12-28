"""Head-slot gear in half pixels. The eye line is 8 above the neck, the outer skin ends at 9.

The front points north (negative Z). Named groups let GearLayer fit the brow and lenses under
mounted optics without squashing the canister, chin or the straps around the back of the head.
"""
from __future__ import annotations

import math

from . import face_icons, palette as P
from .armour import ALTYN_GLASS, BLACK, BRASS, COYOTE, FORTRESS, KHAKI, KITSUNE_RED, OFFWHITE, fabric
from .palette import ramp
from .partmodel import Model
from .px import h01

RUBBER = ramp('mask_rubber', '#121a1d', '#212b2d', '#313e40', '#435456', '#586967', '#778582', '#a1afaa')
LENS = ramp('mask_glass', '#0c1721', '#132a37', '#1d4454', '#296274', '#518ca1', '#81c1cd', '#c8f7ed')
CLEAR = ramp('clear_glass', '#33424d', '#4c6471', '#658492', '#85a9b2', '#a6c1c9', '#c4dee0', '#e6f6f1')
AMBER = ramp('amber_lens', '#4a220c', '#803810', '#a74d0e', '#cd6810', '#ef9422', '#ffc153', '#ffe39a')
CHROME = ramp('mask_chrome', '#1f272c', '#38444d', '#546673', '#738692', '#99a6ad', '#bdcacc', '#e6ece7')
DRAB = ramp('drum', '#202216', '#343823', '#49512c', '#616937', '#798343', '#9aa568', '#c1ca8b')
SHADE = ramp('welder', '#06110e', '#112b24', '#174137', '#236253', '#378571', '#68b899', '#9bd7b2')

PATTERNS = {
    'face_cloth': ('skull', 'olive', 'camo'),
    'balaclava': ('olive', 'snow', 'ghost', 'scav'),
    'shemagh': ('olive',),
    'hockey_mask': ('rust',),
    'gp5_gas_mask': ('black',),
    'tactical_goggles': ('smoke', 'clear'),
    'ballistic_sunglasses': ('tan',),
}


def colours(item, pattern):
    shell = {'face_cloth': KHAKI, 'shemagh': COYOTE, 'gp5_gas_mask': P.LINEN, 'gas_mask': RUBBER,
             'hockey_mask': P.LINEN, 'aviator_glasses': BRASS, 'round_glasses': CHROME,
             'welding_goggles': P.LEATHER}.get(item, BLACK)
    shell = {'olive': P.OLIVE, 'snow': OFFWHITE, 'scav': P.ASH_WARM, 'black': BLACK, 'camo': FORTRESS,
             'tan': COYOTE, 'skull': BLACK}.get(pattern, shell)
    glass = {'shooting_glasses': AMBER, 'tactical_goggles': AMBER, 'welding_goggles': SHADE,
             'half_respirator': CHROME, 'tactical_respirator': CHROME, 'neoprene_mask': P.IRON,
             'ballistic_sunglasses': ALTYN_GLASS, 'face_cloth': OFFWHITE, 'balaclava': OFFWHITE}.get(item, LENS)
    glass = {'smoke': ALTYN_GLASS, 'clear': CLEAR}.get(pattern, glass)
    trim = P.IRON if item == 'm50_gas_mask' else DRAB
    return shell, glass, trim


def icon(item, pattern):
    return face_icons.icon(item, pattern, *colours(item, pattern))


def surface(colour, tone=3, *, grooves=0, seam=False):
    """Small highlights on the bevel, dark undersides, recessed vertical or horizontal grooves."""
    def paint(t):
        level = tone + {'DOWN': 1, 'UP': -2, 'SOUTH': -1, 'EAST': -1}.get(t.face, 0)
        if t.h >= 3:
            level += (t.j == 0) - (t.j == t.h - 1)
        if grooves:
            level -= ((t.j if grooves < 0 else t.i) % abs(grooves) == 0)
        if seam and min(t.i, t.w - 1 - t.i, t.j, t.h - 1 - t.j) == 1:
            level -= 1 if (t.i + t.j) % 3 else -1
        return colour[min(6, max(0, level))]
    return paint


def coated(glass, clear=False):
    """Dark inner rim and two diagonal sky reflections shared across the lens."""
    def paint(t):
        if t.face not in ('NORTH', 'SOUTH'):
            return glass[1]
        u, v = (t.i + .5) / t.w, (t.j + .5) / t.h
        d = u + .58 * v
        if .32 < d < .51 and v < .7:
            return P.CALCITE[6] if v < .27 else glass[6]
        if .6 < d < .73 and not clear:
            return glass[5]
        if clear and .1 < u < .9 and .12 < v < .94:
            return None
        return glass[min(5, int(1 + u + 2.8 * v))]
    return paint


def part(m, parent, x, y, z, w, h, d, paint, *, pitch=0, yaw=0, roll=0, pair=False, detail=1):
    """Arbitrary thickness on a whole-texel UV net, including mirrored and sloping parts."""
    size = (math.ceil(w * detail), math.ceil(h * detail), math.ceil(d))
    angles = tuple(math.radians(v) for v in (pitch, yaw, roll))
    ox, oy, oz = m.origin(parent)
    m.turned(parent, (x + ox, y - oy, z + oz), size, angles, paint, both=pair)
    # Vanilla's CubeDeformation adjusts the shape, never its UVs.
    node = parent.children[-2 if pair else -1] if any(angles) else parent
    cube = node.cubes[-2 if pair and node is parent else -1]
    if (w, h, d) != size:
        cube.grow = tuple((v - n) / 2 for v, n in zip((w, h, d), size))


def bezel(m, group, x, y, z, radius, depth, rim, centre, *, pair=False, corner=.8):
    """Octagonal lip with a recessed centre, modelled on both eyepieces and cartridge caps."""
    # Alternate facets sit very slightly proud to keep their overlapping ends off the same plane.
    for k in range(8):
        angle = k * math.pi / 4
        part(m, group, x + radius * math.sin(angle), y + radius * math.cos(angle), z + .056 * (k % 2),
             .83 * radius, .61, depth, rim, roll=45 * k, pair=pair)
    span = (radius - .17) * 2
    def disc(t):
        if t.face in ('NORTH', 'SOUTH') and abs((t.i + .5) / t.w - .5) + abs((t.j + .5) / t.h - .5) > corner:
            return None
        return centre(t)
    part(m, group, x, y, z + .055, span, span, depth - .17, disc, pair=pair, detail=2)


def harness(m, head, colour, y=8.33, width=1.6, *, lower=False):
    """Elastic strap behind the wearer's temples with a small slider and a fabric keeper."""
    g = m.group('jaw_band' if lower else 'harness', parent=head)
    belt = surface(colour, 3, grooves=3)
    part(m, g, 9.66, y, -.45, .49, width, 19.73, belt, pair=True)
    part(m, g, 0, y + .04, 9.53, 19.56, width + .18, .57, belt)
    # The small hinge turns around the temple into the front plate.
    part(m, g, 8.56, y, -9.64, 2.74, width + .38, .72, surface(colour, 3), yaw=-12, pair=True)
    part(m, g, 9.78, y + .02, -6.61, .61, width + .52, 2.84, surface(P.IRON, 4, seam=True), pair=True)
    part(m, g, 10.02, y - .02, -6.49, .37, width + .24, 1.22, surface(colour), pair=True)


def textile(item, pattern=''):
    m = Model()
    head = m.group('head_shell')
    cloth = m.group('fabric', parent=head)
    trim = m.group('folds', parent=head)
    colour = colours(item, pattern)[0]
    hood, scarf = item == 'balaclava', item == 'shemagh'
    knit = fabric(colour, item, 3)
    ink = surface(colour, 3, grooves=-2)

    def print_fabric(t):
        x, h = abs(t.x), t.up
        # Open the neck and both ends of a scarf. In the hand the lining is visible.
        if t.face == 'UP' or (t.face == 'DOWN' and not hood):
            return None
        if t.face == 'NORTH':
            if hood:
                opening = x < 6.11 and 6.58 < h < 10.68
                if pattern == 'scav':
                    if opening and x > 1.32 or x < 2.37 and 1.65 < h < 3.7:
                        return None
                    if 11.6 < h < 13.4 or .6 < h < 1.6:
                        return KITSUNE_RED[3]
                elif opening:
                    return None
                if x < 6.93 and 6.01 < h < 11.4:
                    return colour[1]
            if pattern in ('ghost', 'skull') and h < 6.6 and x < 7:
                if h > 4.16 and x > 2 or (1.1 < h <= 4.16 and x < 5.9 and int(x) % 2 == 0):
                    return OFFWHITE[5 if h > 2 else 3]
                return BLACK[1]
            if item == 'face_cloth' and not pattern:
                fold = h + .27 * x
                if 2.8 < fold < 3.88 or 5 < fold < 6:
                    return colour[2 if fold < 4 else 4]
            if item == 'neoprene_mask':
                if x < 3.7 and 1.74 < h < 4.79:
                    return P.IRON[1 if (t.i + t.j) % 2 else 4]
                if abs(x - 3.2 - h * .54) < .64:
                    return P.IRON[4]
        if scarf:
            return colour[1 + (t.i + t.j) % 3] if (t.i + t.j) % 4 == 0 or t.i % 4 == 1 else colour[4]
        if pattern == 'camo':
            return P.OLIVE[2 + int(4 * h01('face', t.i // 3, t.j // 2))]
        if t.face in ('WEST', 'EAST') and t.i in (3, 4):
            return colour[1 + (t.j % 2)]
        return knit(t)

    if hood:
        part(m, cloth, 0, 8.34, 0, 18.47, 18.21, 18.54, print_fabric)
        part(m, trim, 0, 11.72, -9.37, 13.52, .65, .34, ink)
        part(m, cloth, 0, .34, -9.43, 15.32, .68, .43, ink)
        part(m, trim, 0, 15.3, -.3, 1.25, 4.53, 18.86, ink)
    else:
        top = 6.42 if item == 'neoprene_mask' else 6.56
        part(m, cloth, 0, 2.86, 0, 18.48, 2 * (top - 2.86), 18.42, print_fabric)
        part(m, trim, 0, 5.99, -9.39, 16.75, .76, .51, ink)
        if scarf:
            part(m, cloth, 0, .51, -9.56, 16.34, 2.13, .81, print_fabric, roll=6)
            part(m, cloth, -2.45, -.69, -9.85, 8.73, 1.53, .67, ink, roll=11)
            part(m, cloth, 8.16, .74, -8.56, 2.54, 4.62, 2.5, print_fabric, roll=-19)
        elif item == 'neoprene_mask':
            part(m, trim, 0, 3.1, -9.54, 7.54, 3.45, .75, print_fabric)
        else:
            part(m, cloth, 0, -.09, -9.38, 17.25, .95, .6, ink)
            part(m, trim, 6.65, 3.42, -9.32, 3.66, .63, .32, ink, roll=-17, pair=True)
    return m


def vent(r, vertical=False):
    def paint(t):
        if t.face != 'NORTH':
            return r[2]
        if t.i in (0, t.w - 1) or t.j in (0, t.h - 1):
            return r[4 if t.j < t.h - 1 else 2]
        return r[3] if (t.i if vertical else t.j) % 2 == 0 else BLACK[0]
    return paint


def respirator(item, pattern=''):
    """Common nose and chin seal with five different exteriors."""
    m = Model()
    head = m.group('head_shell')
    upper = m.group('ocular', parent=head)
    lower = m.group('chin', parent=head)
    case, glass, _ = colours(item, pattern)
    mould = surface(case, 3)
    ring = surface(CHROME, 2)
    black = surface(BLACK, 2)
    gp = item == 'gp5_gas_mask'
    modern = item == 'm50_gas_mask'
    full = item not in ('half_respirator', 'tactical_respirator')
    if gp:
        # A moulded hood with a centre seam, reinforcement at the temples and a rolled neck.
        def hood(t):
            if t.face == 'UP':
                return None
            if t.face == 'NORTH':
                y, x = t.j, min(t.i, t.w - 1 - t.i)
                k = 2 if x == 0 or y >= t.h - 2 else 3 if x < 2 or y < 2 else 4
                if abs(t.i - t.w // 2) == 1 and y < 6:
                    k += 1
                if y > 11 and x + y < 17:
                    k -= 1
                return case[k]
            if t.face in ('EAST', 'WEST'):
                i = min(t.i, t.w - 1 - t.i)
                if i < 2 or t.j >= t.h - 2:
                    return case[2]
                if (t.i + t.j) % 12 == 0:
                    return case[3]
            return surface(case, 4)(t)

        # Hood wraps around the hair layer. The metal spectacles sit out on the faceplate.
        part(m, head, 0, 8.39, .03, 18.55, 18.35, 18.36, hood)
        part(m, lower, 4.49, 2.62, -10.38, 1.77, 4.48, 1.28, surface(case, 2), roll=22, pair=True)
        part(m, upper, 0, 9.78, -10.85, 1.42, 3.13, .84, surface(case, 4), pitch=8)
        part(m, upper, 6.42, 7.44, -10.36, 1.32, 4.52, 1.29, surface(case, 3), roll=22, pair=True)
    else:
        harness(m, head, BLACK if modern else RUBBER, 8.79 if full else 4.16, 1.42, lower=not full)
    if full:
        if not gp:
            part(m, head, 0, 4.78, -9.185, 13.32, 6.06, .1, surface(case, 2, seam=True))
        part(m, upper, 0, 8.69, -9.77, 13.79, 6.71, 1.38, mould)
        part(m, upper, 7.61, 8.41, -9.29, 2.66, 6.04, 1.14, mould, yaw=-27, pair=True)
        part(m, upper, 0, 11.79, -10.36, 12.38, .92, 1.16, surface(case, 2))
        if modern:
            # One panoramic window, flanked by two swept facets and a ribbed brow rail.
            part(m, upper, 0, 8.66, -10.94, 12.37, 5.21, 1.23, black)
            part(m, upper, 0, 8.84, -11.6, 11.87, 4.13, .47, coated(glass), detail=2)
            part(m, upper, 6.86, 8.75, -10.99, 2.45, 3.83, .57, coated(ALTYN_GLASS), yaw=-32, pair=True)
            part(m, upper, 0, 11.33, -11.29, 12.82, .63, 1.35, surface(P.IRON, 3, grooves=3))
            part(m, upper, 7.85, 8.43, -10.12, 1.2, 4.21, .92, black, yaw=-32, pair=True)
        else:
            bezel(m, upper, 3.79, 8.77, -11.26, 2.61 if gp else 2.48, 1.79,
                  ring if gp else surface(BLACK, 3), coated(glass), pair=True)
            part(m, upper, 0, 7.31, -10.65, 2.43, 3.27, 1.64, mould, pitch=-17)
            if not gp:
                part(m, upper, 6.63, 7.58, -10.08, .79, 3.62, 1.14, ring, roll=13, pair=True)
    # Keep the half-mask nose below the glasses. The strap and cheek panels curl back at the temples.
    part(m, lower, 0, 3.20, -10.01, 10.37, 6.16, 2.17, mould)
    part(m, lower, 5.73, 3.82, -9.52, 3.26, 4.73, 1.77, mould, yaw=-24, pair=True)
    part(m, lower, 0, 4.77, -11.63, 4.35, 2.86, 1.94, surface(case, 4), pitch=-22)
    part(m, lower, 0, .45, -10.39, 7.68, 1.83, 2.49, surface(case, 2), pitch=14)
    if gp:
        part(m, lower, 0, 2.51, -12.68, 4.1, 3.81, 2.4, ring)
        bezel(m, lower, 0, 2.69, -13.97, 1.51, .86, surface(CHROME, 3), vent(P.IRON))
        # Vertical screw-on tin with two rolled ribs and a perforated intake underneath.
        part(m, lower, 0, .55, -12.57, 3.26, 1.38, 3.29, surface(P.IRON, 4, grooves=-2))
        for h, size, height, material in ((-1.85, 4.68, 3.98, surface(DRAB, 4)),
                                           (-.17, 4.97, .53, surface(DRAB, 2)),
                                           (-3.49, 4.93, .56, surface(DRAB, 2))):
            part(m, lower, 0, h, -12.62, size, height, size, material)
            part(m, lower, 0, h - .011, -12.62, size * .89, height - .12, size * .89, material, yaw=45)
        part(m, lower, 0, -3.98, -12.62, 2.96, .47, 2.96, surface(P.IRON, 3, grooves=2))
    elif item == 'gas_mask':
        bezel(m, lower, 0, 2.49, -13.04, 2.81, 3.74, surface(DRAB, 4, grooves=-2), vent(DRAB))
        bezel(m, lower, 0, 2.49, -14.93, 2.13, .54, surface(DRAB, 3), vent(P.IRON, True))
        part(m, lower, 4.41, 3.33, -11.36, 1.66, 2.42, .91, surface(CHROME, 2, grooves=-2), pair=True)
    elif modern:
        bezel(m, lower, 0, 2.99, -12.83, 1.76, 1.15, surface(P.IRON, 4), vent(BLACK, True))
        for x in (-1, 1):
            # Side-mounted conformal cartridges with a dark outer rubber lip.
            cheek = m.child(lower, (5.74 * x, -3.13, -11.48), (0, math.radians(-x * 26), x * .14))
            part(m, cheek, 0, 0, 0, 5.25, 5.28, 2.29, black)
            part(m, cheek, 0, 0, -1.38, 4.78, 4.63, .67, vent(P.IRON), detail=2)
            part(m, cheek, 0, -1.9, -1.82, 2.91, .49, .37, surface(DRAB, 4))
    elif item == 'half_respirator':
        bezel(m, lower, 0, 2.78, -12.47, 1.68, 1.42, ring, vent(CHROME))
        bezel(m, lower, 5.58, 2.74, -11.78, 2.39, 3.34, surface(DRAB, 4), vent(DRAB, True), pair=True)
    else:
        part(m, lower, 0, 2.82, -12.28, 8.62, 3.76, 1.49, ring)
        part(m, lower, 0, 2.82, -13.18, 7.73, 3.21, .5, vent(BLACK, True), detail=2)
        part(m, lower, 5.71, 3.92, -10.63, 3.64, 3.21, 1.07, surface(P.IRON, 3, grooves=-2), yaw=-32, pair=True)
    return m


def hockey(pattern=''):
    m = Model()
    head = m.group('head_shell')
    cage = m.group('ocular', parent=head)
    jaw = m.group('chin', parent=head)
    shell = surface(P.LINEN, 4, seam=True)
    harness(m, head, P.LEATHER, 9.12, 1.58)

    def plate(t):
        x, y = abs(t.x), t.up
        if t.face in ('NORTH', 'SOUTH'):
            if 6.76 < y < 9.85 and 1.29 < x < 6.44:
                return None
            if y < 5.4 and (t.i % 3 == 2 and t.j % 2 == 1):
                return BLACK[0]
            if 10.33 < y < 12.81 and abs(x - (y - 10)) < .82 or 4.24 < y < 6.48 and x > 4.13:
                return KITSUNE_RED[3]
        if pattern == 'rust' and h01('rust', t.i // 2, t.j // 2) < .49:
            return P.RUST[2 + (t.i + t.j) % 3]
        return shell(t)

    part(m, cage, 0, 9.06, -10.65, 13.59, 7.21, 1.34, plate)
    part(m, cage, 7.59, 8.64, -9.65, 3.29, 6.19, 1.05, plate, yaw=-36, pair=True)
    part(m, cage, 0, 6.84, -11.47, 2.25, 3.12, 1.28, plate, pitch=-16)
    part(m, cage, 6.44, 10.5, -11.31, .75, .77, .62, surface(CHROME), pair=True)
    part(m, jaw, 0, 3.24, -10.77, 11.71, 5.07, 1.71, plate, pitch=7)
    part(m, jaw, 6.31, 3.58, -9.67, 2.84, 4.53, 1.24, plate, yaw=-31, roll=15, pair=True)
    part(m, jaw, 0, .56, -10.34, 8.41, 1.47, 1.17, plate)
    return m


def eyewear(item, pattern=''):
    m = Model()
    head = m.group('head_shell')
    g = m.group('ocular', parent=head)
    colour, glass, _ = colours(item, pattern)
    rim = surface(colour, 4)
    metal = surface(CHROME, 3)
    lens = coated(glass, pattern == 'clear')
    if item in ('tactical_goggles', 'welding_goggles'):
        harness(m, head, colour, 8.48, 1.88)
        if item == 'welding_goggles':
            # Deep green cups, plated rings and a sprung wire bridge.
            bezel(m, g, 4.13, 8.94, -11.14, 2.74, 2.48, surface(P.LEATHER, 3), lens, pair=True)
            bezel(m, g, 4.13, 8.94, -12.65, 2.43, .78, metal, lens, pair=True)
            part(m, g, 0, 9.24, -11.28, 3.64, .73, 1.28, surface(BRASS, 3, grooves=2))
            part(m, g, 7.98, 8.82, -10.21, 2.98, 1.75, .99, rim, yaw=-27, pair=True)
        else:
            # Two swept wings and the centre pane, rubber lip, brow vents, bridge and nose pads.
            part(m, g, 0, 11.08, -11.53, 13.11, 1.09, 2.1, surface(P.IRON, 3, grooves=3))
            part(m, g, 0, 8.92, -11.54, 12.72, 3.65, .68, lens, detail=2)
            part(m, g, 4.39, 6.91, -11.48, 4.75, .81, 1.55, rim, roll=4, pair=True)
            part(m, g, 1.47, 7.38, -11.89, 2.78, .94, 1.34, rim, roll=27, pair=True)
            part(m, g, 7.31, 8.92, -10.94, 2.96, 3.77, .55, lens, yaw=-31, pair=True, detail=2)
            for h in (7.01, 11.05):
                part(m, g, 7.45, h, -10.69, 3.5, .87, 1.42, rim, yaw=-31, pair=True)
            part(m, g, 8.99, 8.96, -9.92, 1.36, 4.37, 1.67, surface(BLACK, 3), yaw=-23, pair=True)
            part(m, g, 9.61, 8.77, -9.21, .98, 3.04, 1.28, metal, pair=True)
    else:
        arms = m.group('temples', parent=head)
        aviator = item == 'aviator_glasses'
        round_frame = item == 'round_glasses'
        fine = aviator or round_frame
        band = .45 if fine else .84
        part(m, arms, 9.76, 8.72, -4.36, .47, band, 11.82, rim, pair=True)
        part(m, arms, 9.85, 8.26, 2.33, .56, band + .14, 2.54, surface(BLACK, 2), pitch=-23, pair=True)
        part(m, arms, 8.43, 8.81, -10.05, 3.22, band + .23, .82, rim, yaw=-16, pair=True)
        part(m, g, 0, 9.13, -10.41, 3.48, band + .16, .78, rim)
        if round_frame or aviator:
            if aviator:
                part(m, g, 0, 10.756, -10.89, 6.12, .51, .44, rim)
            bezel(m, g, 4.08, 9.07 if round_frame else 9.353, -10.52,
                  2.22 if round_frame else 2.57, .79, rim, lens, pair=True)
            part(m, g, 7.14, 8.93, -10.14, 1.75, .71, .55, rim, pair=True)
        else:
            shooting = item == 'shooting_glasses'
            part(m, g, 4.17, 8.61, -10.86, 6.25, 3.33 if shooting else 3.68, .71, lens,
                 yaw=-6, roll=4, pair=True, detail=2)
            part(m, g, 4.27, 10.34, -10.74, 7.63, .71 if shooting else 1.08, 1.12, rim, yaw=-6,
                 roll=-3, pair=True)
            part(m, g, 7.55, 8.98, -10.43, .79, 2.93, .91, rim, roll=-14, pair=True)
            if not shooting:
                part(m, g, 4.4, 6.92, -10.74, 5.67, .57, .91, rim, yaw=-6, roll=4, pair=True, detail=2)
            part(m, g, 7.83, 9.91, -10.97, .6, .5, .55, metal, pair=True)
    return m


TEXTILES = ('face_cloth', 'balaclava', 'shemagh', 'neoprene_mask')
RESPIRATORS = ('half_respirator', 'tactical_respirator', 'gas_mask', 'gp5_gas_mask', 'm50_gas_mask')
EYES = ('tactical_goggles', 'welding_goggles', 'shooting_glasses', 'ballistic_sunglasses',
        'aviator_glasses', 'round_glasses')


def builder(draw, item):
    return lambda pattern='': draw(item, pattern)


HEADS = {**{item: builder(textile, item) for item in TEXTILES},
         **{item: builder(respirator, item) for item in RESPIRATORS},
         'hockey_mask': hockey,
         **{item: builder(eyewear, item) for item in EYES}}


def item_models(a):
    """Keep the icon in slots. The other perspectives share one renderer and the actual wearable layer."""
    from .export import model_json

    def pose(rotation, translation, scale):
        return {'rotation': rotation, 'translation': translation, 'scale': [scale] * 3}

    def write(name, model):
        path = a / 'models/item' / (name + '.json')
        path.write_text(model_json(model), encoding='utf-8')
        return path

    first = pose([10, -6, -6], [-.97, 4.56, -2.8], .51)
    third = pose([55, 9, 0], [0, 2.16, 1.17], .52)
    display = {**{f'firstperson_{side}hand': first for side in ('left', 'right')},
               **{f'thirdperson_{side}hand': third for side in ('left', 'right')},
               'ground': pose([35, 0, 0], [0, 2.14, 0], .53),
               'fixed': pose([0, 0, 0], [0, 0, 0], .9)}
    out = [write('facewear', {'parent': 'minecraft:builtin/entity', 'display': display,
                              'textures': {'particle': 'apoc_gear:item/gas_mask'}})]
    for item in HEADS:
        variants = PATTERNS.get(item, ())
        for pattern in ('', *variants):
            name = item + ('_' + pattern if pattern else '')
            sprite = f'apoc_gear:item/{name}'
            model = {'parent': 'neoforge:item/default', 'loader': 'neoforge:separate_transforms',
                     'textures': {'particle': sprite},
                     'base': {'parent': 'minecraft:item/generated', 'textures': {'layer0': sprite}},
                     'perspectives': {view: {'parent': 'apoc_gear:item/facewear'} for view in display}}
            if not pattern and variants:
                model['overrides'] = [{'predicate': {'apoc_gear:pattern': i + 1}, 'model': sprite + '_' + p}
                                      for i, p in enumerate(variants)]
            out.append(write(name, model))
    return out
