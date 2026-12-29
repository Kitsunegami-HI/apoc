"""Rigs and rucksacks in half skin pixels. The front points north, the back south.
A pack's removable harness and rigid cargo have separate pivots. Only the harness
depends on the chest armour. All four fits share the same texture coordinates.
"""
from __future__ import annotations

import math
from dataclasses import dataclass

from . import carrier_icons, palette as P
from .armour import BLACK, BRASS, COYOTE, EMR, FORTRESS, KHAKI, KITSUNE_RED, MC_TAN, OFFWHITE, SHEARLING
from .facewear import part
from .palette import ramp
from .partmodel import Lit, Model
from .px import h01

IDEA_BLUE = ramp('idea_blue', '#0a2259', '#103485', '#1849b3', '#2462db', '#3b7ef2', '#649df7', '#99c2fc')
IDEA_YELLOW = ramp('idea_yellow', '#594300', '#826300', '#ad8505', '#d6a811', '#f2c629', '#ffe052', '#fff099')
HIVIS_LIME = ramp('hivis_lime', '#3d4d08', '#566b0c', '#718c10', '#8eb016', '#abd41c', '#c5ed26', '#dcf748')
REFLECT_SILVER = ramp('reflect_silver', '#565e66', '#6e7780', '#88929c', '#a3adb8', '#bfc8d1', '#dae1e8', '#f0f5fa')
SCAV_MOSS = ramp('scav_moss', '#1d2418', '#2b3523', '#3b4830', '#4d5c3f', '#627351', '#798b66', '#93a47f')
FADED_CANVAS = ramp('faded_canvas', '#3b3526', '#524a36', '#6b6047', '#85785a', '#9e906f', '#b8aa88', '#cfc2a3')
RANDOSERU_RED = ramp('randoseru_red', '#4a090d', '#6e0e14', '#94141c', '#bc1c26', '#d92b36', '#ed4c57', '#fa7a83')
SAKURA_PINK = ramp('sakura_pink', '#663448', '#8a4862', '#b06180', '#d480a0', '#eba3be', '#f7c5d8', '#ffe3ee')
SKY_RANDOSERU = ramp('sky_randoseru', '#15446b', '#1e5f94', '#2a7ec2', '#3ea0eb', '#66bcf7', '#94d3fc', '#c7e9ff')
SAFETY_YELLOW = ramp('safety_yellow', '#6b5300', '#967500', '#c49b00', '#ebbf09', '#fad628', '#ffe75e', '#fff49e')
PILGRIM_BLUE = ramp('pilgrim_blue', '#0a2066', '#113399', '#1949cc', '#2666f0', '#4888fa', '#78adff', '#b0d0ff')
PILGRIM_PLUM = ramp('pilgrim_plum', '#380a36', '#541252', '#751c72', '#992895', '#bd40b8', '#db66d6', '#f299ee')
PLUSH_BEAR = ramp('plush_bear', '#3b200d', '#573115', '#75441f', '#965a2b', '#b5723c', '#cf8d55', '#e6ad7a')
CAMPER_TAN = ramp('camper_tan', '#42311b', '#5e4728', '#7d6038', '#9c7a4b', '#b89462', '#d1b080', '#e6cba1')
ENAMEL_SKY = ramp('enamel_sky', '#1d4f63', '#2a6f8a', '#3b92b3', '#54b4d6', '#7ad0ed', '#a8e3f7', '#d6f3fc')

RIGS = {
    'type56_rig': (KHAKI, P.LEATHER), 'idea_rig': (IDEA_BLUE, IDEA_YELLOW),
    'bank_robber_rig': (BLACK, P.IRON), 'high_vis_vest': (HIVIS_LIME, REFLECT_SILVER),
    'scav_vest': (SCAV_MOSS, P.LEATHER), 'lifchik_rig': (FADED_CANVAS, P.IRON),
    'police_rig': (P.NAVY, P.IRON), 'd3crm_rig': (COYOTE, P.IRON),
    'tarzan_rig': (FORTRESS, KHAKI), 'rrv_rig': (MC_TAN, P.IRON),
    '6sh117_rig': (EMR, P.IRON), 'lbt1961_rig': (COYOTE, P.IRON),
    'smersh_rig': (P.OLIVE, FADED_CANVAS), 'alpha_rig': (FORTRESS, P.OLIVE),
}
PACKS = {
    'veshmeshok_pack': (FADED_CANVAS, P.LEATHER), 'sling_pack': (BLACK, COYOTE),
    'daypack': (COYOTE, P.IRON), 'plush_bear_pack': (PLUSH_BEAR, SHEARLING),
    'mbss_pack': (FORTRESS, P.IRON), 'ita_bag': (BLACK, SKY_RANDOSERU),
    'randoseru_pack': (RANDOSERU_RED, REFLECT_SILVER), 'med_assault_pack': (SCAV_MOSS, P.IRON),
    'trizip_pack': (COYOTE, P.IRON), 'delivery_pack': (SAFETY_YELLOW, REFLECT_SILVER),
    'camper_pack': (CAMPER_TAN, P.LEATHER), 'hiking_pack': (EMR, P.IRON),
    'pilgrim_pack': (PILGRIM_BLUE, PILGRIM_PLUM), 'raid_pack': (FORTRESS, P.OLIVE),
}
PATTERNS = {
    'ita_bag': ('pink',),
    'randoseru_pack': ('black', 'pink', 'sky', 'yellow_cover'),
    'trizip_pack': ('black', 'camo'),
    'delivery_pack': ('blue',),
}


def colours(name, pattern=''):
    main, trim = RIGS[name] if name in RIGS else PACKS[name]
    main = {'black': BLACK, 'pink': SAKURA_PINK, 'sky': SKY_RANDOSERU,
            'camo': FORTRESS, 'blue': IDEA_BLUE}.get(pattern, main)
    return main, trim


def icon(name, pattern):
    main, trim = colours(name, pattern)
    return carrier_icons.icon(name, pattern, main, trim, P.OLIVE)


@dataclass(frozen=True)
class Fit:
    front: float        # outer face of the chest panel
    back: float         # outer face of the rig's rear belt
    side: float         # centre of the cummerbund
    shoulder: float     # offset from body centre, following the armoured shoulder
    pack: float         # near face of the pack


# Keep the back of the vest clear of both the plate and the pack. The heavy front
# clears overlapping plates at 8 and the bulky one clears the ghillie's fringe at 8.22.
FITS = {
    '': Fit(5.82, 5.91, 8.96, 5.68, 6.21),
    '_over': Fit(7.35, 7.14, 10.58, 6.23, 7.47),
    '_heavy': Fit(9.34, 7.84, 11.47, 6.64, 8.22),
    '_bulky': Fit(9.67, 9.74, 11.82, 6.78, 10.14),
}

def weave(palette, level=3, *, camo=None, seam=False, rows=False, rib=False):
    """Dyed nylon. The edge highlights and occasional broken stitch survive at inventory scale."""
    def paint(t):
        i, j = t.i, t.j
        r, k = palette, level
        if camo and h01('fleck', t.face, i // 3, j // 2) < .39:
            r = camo
            k -= 1
        if h01('weave', t.face, i, j) < .082:
            k += 1
        if t.face in ('DOWN', 'UP'):
            k += 1 if t.face == 'DOWN' else -1
        else:
            k += (j == 0) - (j == t.h - 1)
            if t.w > 2 and i in (0, t.w - 1):
                k -= 1
            if seam and min(i, j, t.w - i - 1, t.h - j - 1) == 1:
                k += 1 if (i + j) % 3 else -1
            if rows and 2 <= j < t.h - 2 and j % 4 in (1, 2):
                k += 1 if j % 4 == 1 and i % 4 else -1
            if rib:
                k -= (j if t.h > t.w else i) % 2
        return r[max(0, min(6, k))]
    return paint


def clasp(t):
    if t.face in ('NORTH', 'SOUTH'):
        if t.j == 0:
            return P.IRON[5]
        if t.j == t.h - 1:
            return BLACK[1]
        if 0 < t.i < t.w - 1 and t.i != t.w // 2:
            return BLACK[0]
    return P.IRON[3]


def reflector(t):
    return Lit(REFLECT_SILVER[6 if (t.i + t.j) % 5 else 4], REFLECT_SILVER[3])


def cross(t):
    x = abs((t.i + .5) / t.w - .5)
    y = abs((t.j + .5) / t.h - .5)
    return KITSUNE_RED[4] if min(x, y) < .135 and max(x, y) < .41 else OFFWHITE[5]


def zip_teeth(t):
    if t.face in ('NORTH', 'SOUTH') and t.i == t.w // 2:
        return P.IRON[5 if t.j % 2 else 2]
    return BLACK[1]


def field_radio(draw, x, y, z, colour):
    draw(x, y, z, 2.76, 5.87, 1.82, weave(colour, 3, seam=True))
    draw(x, y - 2.54, z - .09, 2.88, 1.32, 2.14, weave(BLACK, 4, rib=True))
    draw(x + .66, y - 5.32, z, .36, 4.38, .39, weave(P.IRON, 2), roll=-3)
    draw(x - .58, y - 3.41, z, .68, .75, .76, weave(P.IRON, 4, rib=True))
    draw(x, y - 1.27, z - .93, 1.82, .84, .24, weave(P.TEAL, 5))


def rig(name, fit):
    main, trim = colours(name)
    m = Model()
    body = m.group('body_shell')
    f, b, side = fit.front, fit.back, fit.side
    camo = P.OLIVE if name in ('6sh117_rig', 'rrv_rig', 'tarzan_rig') else None
    web = weave(main, 3, camo=camo, rib=True)
    vest = weave(main, 3, camo=camo, rows=True)
    edge = weave(main, 2, camo=camo)
    cloth = weave(main, 4, camo=camo, seam=True)
    tape = weave(trim, 3)
    light = name == 'high_vis_vest'
    waist = name == 'smersh_rig'
    split = name in ('tarzan_rig', '6sh117_rig', 'police_rig', 'scav_vest') or light
    width = 2.76 if split or waist else 1.85
    shoulder = fit.shoulder
    top = -.79
    base = 17.72 if not split else 20.1

    def draw(x, y, z, w, h, d, paint, **options):
        part(m, body, x, -y, z, w, h, d, paint, **options)

    # Thicker armour moves the front pads out, never up across the chin.
    strap = tape if name == 'idea_rig' else web
    depth = f + b
    draw(shoulder, -top, (b - f) / 2, width, .82, depth - .14, strap, pair=True)
    draw(shoulder, (base - top) / 2, -f + .59, width - .12, base + top, .72, strap, pair=True)
    draw(shoulder, (base - top) / 2, b - .25, width - .21, base + top, .31, strap, pair=True)
    draw(shoulder, 2.34, -f + .14, width + .18, 1.18, .56, clasp, detail=2, pair=True)
    if name not in ('idea_rig', 'bank_robber_rig'):
        draw(shoulder, 4.14, -f + .17, width + .1, 1.73, .57, edge if not light else reflector, pair=True)

    belt = 5.82 if waist else 1.66
    draw(0, base, b - .19, side * 2 + .46, belt, .38, strap)
    draw(side, base, (b - f) / 2, .68, belt - .12, depth - .35, strap, pair=True)
    draw(0, base, -f + .45, side * 2 + .33, belt - .25, .73, strap)

    if split:
        panel = weave(main, 4, seam=True) if light else vest
        draw(4.43, 12.87, -f + .29, 7.83, 15.19, .8, panel, pair=True)
        draw(0, 11.84, b - .32, 16.7, 14.55, .53, panel)
        draw(side, 13.71, (b - f) / 2, .48, 10.31, depth - 1.27, web, pair=True)
        draw(0, 12.4, -f + .07, 1.56, 13.84, .53, zip_teeth, detail=1.6)
        draw(0, 14.11, -f - .28, 2.53, 1.41, .44, clasp, detail=2)
    elif waist:
        draw(0, 8.4, -f + .34, 11.73, 1.22, .83, strap)
        draw(0, 7.17, b - .32, 11.9, 1.66, .57, strap)
        draw(0, base, -f - .21, 3.74, 2.7, .76, clasp, detail=2)
    else:
        lo, hi = (5.86, 18.2) if name in ('alpha_rig', 'lbt1961_rig', 'lifchik_rig') else (6.41, 15.72)
        draw(0, (lo + hi) / 2, -f + .26, 15.55, hi - lo, .71, vest)
        draw(0, hi - .49, -f - .1, 15.76, .86, .53, strap)
        draw(0, 6.53, b - .21, 11.97, 1.38, .35, strap)

    def pouch(x, y, w, h, d, *, pair=True, style='lid', tint=None, stand=0):
        """Pleated pouch body with overhanging flap, or the lip and spine of a magazine."""
        z = -f - d - stand
        face = cloth if tint is None else weave(tint, 4, seam=True)
        draw(x, y, z + d / 2, w, h, d, face, pair=pair)
        if style == 'open':
            draw(x, y - .47 * h, z + d * .47, w * .79, h * .59, d * .73,
                 weave(P.IRON, 3, rib=True), pair=pair, detail=1.4)
            draw(x, y - .17 * h, z - .06, w + .07, 1.28, .39, edge, pair=pair)
        else:
            draw(x, y - .32 * h, z + .06, w + .12, h * .44, .79, web, pitch=6, pair=pair)
            if style == 'button':
                draw(x, y - .14 * h, z - .42, w * .64, .77, .31, tape, pair=pair)
                draw(x, y - .08 * h, z - .59, .55, 1.57, .25, weave(BRASS, 3), pair=pair)
            else:
                draw(x, y + .14 * h, z - .17, w * .34, h * .52, .42, edge, pair=pair)
                draw(x, y + .04 * h, z - .47, w * .53, 1.11, .36, clasp, detail=2, pair=pair)

    if name == 'type56_rig':
        pouch(0, 10.79, 3.21, 8.1, 2.91, pair=False, style='button')
        pouch(3.54, 10.79, 3.21, 8.1, 2.91, style='button')
        pouch(6.59, 11.46, 2.23, 5.83, 2.09, style='button')
    elif name == 'idea_rig':
        for x in (1.82, 5.46):
            draw(x, 11.72, -f - 1.03, 3.39, 7.16, 2.34, weave(main, 4, rib=True), pair=True)
        draw(0, 10.09, -f - 2.33, 14.63, .95, .5, tape)
        draw(5.76, 7.44, -f - 1.06, 1.29, .78, 2.95, tape, pitch=-13, pair=True)
        draw(0, 13.29, -f - 2.31, 4.36, 1.89, .32, weave(IDEA_YELLOW, 5, seam=True))
    elif name == 'bank_robber_rig':
        for x in (1.88, 5.64):
            pouch(x, 11.7, 3.51, 6.36, 1.81, style='open')
        draw(0, 13.46, -f - 2.13, 14.95, .88, .46, weave(BLACK, 2, rib=True))
    elif light:
        for y in (9.23, 16.64):
            draw(4.39, y, -f - .24, 7.44, 1.86, .42, reflector, pair=True)
            draw(0, y, b - .09, 16.34, 1.8, .17, reflector)
            draw(side, y, (b - f) / 2, .79, 1.68, depth - .94, reflector, pair=True)
        draw(5.21, 12.5, -f - .48, 4.53, 3.4, 1.07, edge, pair=True)
        draw(5.21, 11.53, -f - 1.11, 4.7, .59, .29, weave(BLACK, 2), pair=True)
    elif name == 'scav_vest':
        pouch(4.43, 8.78, 5.52, 5.23, 1.76, style='button')
        pouch(4.43, 16.1, 6.28, 6.67, 2.43)
        draw(shoulder, 1.36, -f + .23, width + .32, 2.55, .43, tape, pair=True)
    elif name == 'lifchik_rig':
        pouch(0, 9.58, 3.03, 6.3, 2.8, pair=False, style='button')
        pouch(3.34, 9.58, 3.03, 6.3, 2.8, style='button')
        for x in (1.27, 3.81):
            pouch(x, 15.48, 2.28, 4.12, 2.21, style='button')
        pouch(6.54, 11.76, 2.22, 8.65, 2.43, style='open')
    elif name == 'police_rig':
        field_radio(draw, -5.39, 7, -f - 1.15, P.NAVY)
        pouch(4.67, 8.48, 5.38, 4.11, 1.51, pair=False)
        pouch(-4.32, 15.65, 5.8, 6.64, 2.39, pair=False)
        for x in (2.95, 6.12):
            pouch(x, 16.32, 2.71, 5.39, 2.24, style='open', pair=False)
        draw(4.58, 5.68, -f - .29, 4.21, .94, .55, weave(OFFWHITE, 5, rib=True))
    elif name == 'd3crm_rig':
        for x in (1.49, 4.47):
            pouch(x, 11.42, 2.71, 6.43, 2.53, style='open')
        pouch(7.16, 11.39, 2.14, 5.72, 1.82)
        draw(0, 14.95, -f - 1.68, 8.95, 2.22, 3.65, weave(COYOTE, 3, seam=True))
        draw(0, 14.83, -f - 3.57, 6.62, .69, .34, weave(BLACK, 3, rib=True))
    elif name == 'tarzan_rig':
        for x in (2.58, 6.37):
            pouch(x, 14.63, 3.32, 9.42, 2.67)
        draw(4.63, 7.4, -f - .48, 5.92, 3.45, 1.31, web, pair=True)
        draw(0, 8.49, -f - .47, 2.74, 1.35, .47, clasp, detail=2)
    elif name == 'rrv_rig':
        draw(0, 5.38, -f - .26, 9.97, 5.86, .93, cloth)
        draw(0, 4.17, -f - .83, 6.78, 1.5, .59, edge)
        pouch(0, 11.94, 3.26, 6.35, 2.86, pair=False)
        pouch(3.63, 11.94, 3.26, 6.35, 2.86)
        draw(6.88, 12.28, -f - 1.22, 2.84, 5.46, 2.63, web)
        draw(6.88, 12.41, -f - 2.59, 2.53, 2.54, .26, cross, detail=3)
    elif name == '6sh117_rig':
        for x in (2.62, 6.37):
            pouch(x, 15.59, 3.36, 7.64, 3.59)
            pouch(x, 8.32, 3.24, 4.7, 2.16, style='button')
    elif name == 'lbt1961_rig':
        for x in (1.78, 5.31):
            pouch(x, 10.83, 3.14, 8.86, 2.27)
            pouch(x, 14.12, 2.89, 5.11, 1.67, stand=2.19)
        for x in (-8.47, 8.47):
            field_radio(draw, x, 11.33, -f - 1.26, COYOTE)
    elif waist:
        for x in (4.67, 8.14):
            pouch(x, 17.4, 3.18, 8.51, 3.69)
        field_radio(draw, -5.76, 9.19, -f - 1.12, FORTRESS)
    elif name == 'alpha_rig':
        for x in (1.76, 5.28):
            pouch(x, 11.82, 3.25, 11.13, 3.88)
            draw(x, 13.95, -f - 4.73, 3, 5.68, 1.94, web, pair=True)
        draw(0, 15.23, -f - 5.72, 13.68, 1.07, .46, edge)
        draw(8.43, 13.76, -f - 1.79, 2.91, 8.46, 3.73, cloth, yaw=16, pair=True)

    if waist or name == '6sh117_rig':
        lumbar = m.group('lumbar', parent=body)
        part(m, lumbar, 0, -18.66, b + 1.64, 13.67, 6.72, 3.67, cloth)
        part(m, lumbar, 0, -16.42, b + 3.56, 13.84, 2.54, .93, web, pitch=8)
        part(m, lumbar, 3.77, -19.11, b + 3.65, 1.24, 5.72, .57, edge, pair=True)
        part(m, lumbar, 3.77, -18.61, b + 4.06, 1.88, 1.6, .52, clasp, detail=2, pair=True)
    return m

def suspension(m, shell, name, fit, start, dye):
    """A named shoulder assembly. Span the wearer with a single shoulder pad per side.
    Keep the UV rectangle fixed when a thicker coat changes its length.
    """
    straps = m.group('suspension', parent=shell)
    single = name == 'sling_pack'
    x, top = (5.62 if single else fit.shoulder - .28), -.48
    f, z = fit.front + .54, fit.pack
    web = weave(dye, 3, seam=True)

    def strap(x, y, z, size, actual, paint):
        part(m, straps, x, -y, z, *size, paint, pair=not single)
        c = straps.cubes[-1 if single else -2]
        c.grow = tuple((v - s) / 2 for v, s in zip(actual, size))

    strap(x, -top, (z - f) / 2, (3, 1, 22), (2.15, .67, f + z + .58), web)
    strap(x, (start - top) / 2, z + .22, (3, 13, 1), (2.22, top + start, .85), web)
    if single:
        part(m, straps, -.12, -8.34, -f + 1.19, 2.18, 18.6, .67, web, roll=38)
        part(m, straps, 3.26, -4.04, -f + .92, 2.97, 2.23, .54, clasp, roll=38, detail=2)
        part(m, straps, -5.72, -15.38, (z - f) / 2, 2, 2, 22, web)
        straps.cubes[-1].grow = (-.12, -.08, (z + f - 21.56) / 2)
    else:
        strap(x, (4.62 - top) / 2, -f, (2, 10, 1), (1.89, top + 4.62, .78), web)
        part(m, straps, x, -2.41, -f - .41, 2.13, 1.31, .43, clasp, pair=True, detail=2)


def pack(name, fit, pattern=''):
    """The cargo is modelled from its near face outwards, independent of armour.
    Its mesh, pads and handgrip are present when carried, held and standing on the ground.
    """
    main, trim = colours(name, pattern)
    m = Model()
    body = m.group('body_shell')
    cargo = m.group('cargo', (0, 0, fit.pack), parent=body)
    camo = P.OLIVE if pattern == 'camo' or name in ('hiking_pack', 'raid_pack') else None
    cloth = weave(main, 4, camo=camo, seam=True)
    fabric = weave(main, 3, camo=camo)
    dark = weave(main, 2, camo=camo)
    web = weave(main, 3, camo=camo, rows=True)
    tape = weave(trim, 3, seam=True)
    black = weave(BLACK, 3, rib=True)
    nickel = weave(P.IRON, 5)
    gold = weave(BRASS, 4)

    def draw(x, y, z, w, h, d, paint, **options):
        part(m, cargo, x, -y, z, w, h, d, paint, **options)

    def shell(width, height, depth, y, *, panel=None, pads=True, grip=None):
        """Bound base, deeper central compartment, sloping crown and a raised grab loop."""
        bottom = y + height
        draw(0, y + height * .5, depth * .5 + .91, width, height, depth, panel or fabric)
        draw(0, bottom - .34, depth * .5 + .97, width + .23, 1.06, depth + .29, dark)
        draw(0, y + .23, depth * .5 + 1.03, width - .82, 1.46, depth - .29, cloth)
        if pads:
            draw(width * .24, y + height * .48, .58, width * .34, height * .84, 1.12, black, pair=True)
        handle = grip or dark
        draw(2.08, y - .59, 2.21, .69, 1.84, 1.1, handle, pair=True, roll=12)
        draw(0, y - 1.48, 2.18, 4.09, .69, 1.24, handle)
        return depth + .91

    def case(x, y, z, w, h, d, *, pair=False, flap=False, paint=None):
        draw(x, y, z + d / 2 - .14, w, h, d, paint or cloth, pair=pair)
        if flap:
            draw(x, y - h * .31, z + d - .15, w + .21, h * .44, .73, fabric, pitch=-6, pair=pair)
            draw(x, y + h * .08, z + d + .1, 1.3, h * .49, .64, dark, pair=pair)
            draw(x, y + h * .06, z + d + .41, 1.74, 1.34, .43, clasp, pair=pair, detail=2)
        else:
            draw(x, y - h * .29, z + d - .04, w - .23, .6, .39, black, pair=pair)
            draw(x + w * .24, y - h * .22, z + d + .16, .53, 1.67, .31, nickel, roll=15, pair=pair)

    def compression(x, y, z, width, colour=None):
        draw(x, y, z, width, 1.17, .52, colour or dark, pair=True)
        draw(x - width * .09, y - .03, z + .28, 1.92, 1.58, .41, clasp, pair=True, detail=2)

    def roll(y, z, length, paint, cinch):
        # A bundled mat with a faceted cross-section, two cinch belts and end spirals.
        for angle in (0, 45, 90, 135):
            draw(0, y, z, length - angle / 480, 1.88, 4.38, paint, pitch=angle)
            draw(length * .27, y, z, 1.16 - angle / 720, 2.02, 4.66, cinch, pitch=angle, pair=True)
        draw(length * .27, y + .1, z + 2.31, 1.54, 1.52, .35, clasp, detail=2, pair=True)

    if name == 'veshmeshok_pack':
        z = shell(11.75, 11.89, 5.27, 6.2, grip=tape)
        draw(0, 5.28, 3.61, 9.43, 3.12, 4.82, cloth)
        draw(0, 3.61, 3.79, 8.85, 2.21, 4.09, web, roll=-5)
        draw(0, 4.98, 3.65, 9.62, 1.12, 5.13, tape)
        draw(.23, 5.24, 6.44, 1.73, 1.67, .98, tape, roll=26)
        draw(.87, 7.07, z + .18, .56, 3.6, .6, tape, roll=-17, pair=True)
        draw(5.74, 12, 3.64, 1.38, 9.94, 4.67, cloth, roll=-6, pair=True)
        draw(0, 13.81, z + .08, 7.87, 4.84, .77, web)
        draw(-3.86, 15.36, z + .46, 2.68, 1.94, .49, weave(P.LEATHER, 4, seam=True), roll=9)
    elif name == 'sling_pack':
        z = shell(9.97, 12.66, 4.08, 4.91, panel=web)
        case(0, 13.66, z, 8.88, 6.03, 1.76, paint=web)
        draw(0, 8.03, z + .62, 8.68, 3.62, 1.64, tape, roll=-8)
        draw(.37, 8.21, z + 1.54, 3.24, 1.58, .53, clasp, roll=-8, detail=2)
        draw(-4.87, 10.42, 3.59, .97, 5.87, 2.47, tape)
    elif name == 'daypack':
        z = shell(11.87, 14.69, 5.66, 2.92, panel=web)
        case(0, 12.91, z, 10.56, 7.45, 1.82)
        draw(0, 6.26, z + .12, 9.92, 3.88, .89, cloth, pitch=-8)
        draw(0, 6.52, z + .68, 4.46, 1.46, .37, dark)
        draw(5.78, 11.43, 4.41, 1.52, 7.96, 4.38, web, pair=True)
    elif name == 'plush_bear_pack':
        plush = weave(main, 4)
        cream = weave(SHEARLING, 5)
        bow = weave(KITSUNE_RED, 4)
        draw(0, 11.38, 3.33, 9.79, 10.78, 6.12, plush)
        draw(0, 11.91, 6.11, 6.37, 6.55, 1.58, cream)
        draw(0, 3.49, 3.89, 10.13, 7.28, 6.7, plush)
        draw(0, 5.08, 7.38, 5.17, 2.92, 1.64, cream)
        draw(0, 4.54, 8.3, 1.78, 1.24, .81, black)
        draw(2.34, 2.76, 7.21, 1.14, 1.49, .62, weave(BLACK, 1), pair=True)
        draw(2.19, 2.52, 7.61, .43, .4, .27, weave(OFFWHITE, 6), pair=True)
        draw(3.69, 4.62, 7.24, 1.21, .64, .28, weave(SAKURA_PINK, 5), pair=True)
        draw(4.12, -.36, 4.43, 3.37, 3.67, 2.89, cloth, pair=True, roll=24)
        draw(4.19, -.24, 5.83, 1.91, 1.94, .61, cream, pair=True, roll=24)
        draw(1.63, 7.92, 7.17, 2.55, 1.96, .99, bow, roll=13, pair=True)
        draw(0, 7.96, 7.47, 1.34, 1.46, 1.27, bow)
        draw(5.36, 10.18, 3.47, 3.63, 6.48, 3.87, plush, pair=True, roll=-23)
        draw(3.11, 17.16, 4.61, 4.27, 4.37, 5.96, cloth, pair=True)
        draw(3.14, 17.41, 7.62, 2.64, 2.54, .68, cream, pair=True)
    elif name == 'mbss_pack':
        z = shell(10.87, 17.56, 3.62, 1.73, panel=web)
        draw(0, 8.72, z + .22, 8.96, 11.24, 1.04, web)
        draw(0, 6.71, z + .83, 3.46, 3.43, .81, black)
        draw(0, 6.66, z + 1.29, 2.28, 2.32, .48, weave(P.TEAL, 5), roll=45)
        for y in (10.84, 15.94):
            draw(0, y, z + .81, 10.28, 1.29, .42, dark)
        # A looped drinking hose with an angled bite valve.
        draw(-5.52, 8.7, 3.39, .89, 12.18, 1.27, black)
        draw(-5.39, 2.22, 3.77, .87, 1.72, 3.86, black, pitch=27)
        draw(-4.81, 4.84, z + .64, .9, 5.4, .94, black, roll=-13)
        draw(-4.14, 7.42, z + .78, 1.13, 1.64, 1.35, weave(P.TEAL, 5), roll=-19)
        draw(-4.4, 1.82, 3.22, .87, 3.39, 1.18, black, roll=36)
        draw(-2.36, .84, 3.34, 2.53, .82, 1.02, black)
        draw(-5.35, 14.66, 3.08, 1.3, 2.83, 1.58, weave(P.TEAL, 4), roll=12)
    elif name == 'ita_bag':
        bow = weave(SAKURA_PINK if pattern else KITSUNE_RED, 4)
        z = shell(12.95, 14.87, 4.91, 3.1)
        def window(t):
            if t.face != 'SOUTH':
                return main[3]
            i, j = t.i, t.j
            if min(i, j, t.w - 1 - i, t.h - 1 - j) < 2:
                return OFFWHITE[5] if (i + j) % 3 else main[4]
            if i + j in (7, 10, 11, 34):
                return OFFWHITE[6]
            return OFFWHITE[4] if pattern else P.NAVY[2]

        draw(0, 11.04, z + .54, 11.42, 10.38, 1.33, window, detail=2)
        for i, r in enumerate((SAKURA_PINK, SKY_RANDOSERU, BRASS, PILGRIM_PLUM, KITSUNE_RED, HIVIS_LIME)):
            x, y = (i % 3 - 1) * 3.16, 9.36 + 3.42 * (i // 3)
            draw(x, y, z + 1.18, 2.12, 2.21, .48, weave(r, 4), roll=45)
            draw(x, y, z + 1.31, 2.54, 2.47, .58, weave(r, 4, seam=True), detail=2)
            draw(x - .14, y - .32, z + 1.69, .81, .74, .26, weave(OFFWHITE, 6), roll=32)
        draw(1.65, 5.03, z + .96, 2.64, 1.99, 1.4, bow, roll=18, pair=True)
        draw(0, 5.04, z + 1.31, 1.51, 1.46, 1.23, bow)
        draw(6.88, 11.26, 4.54, .48, 5.22, .54, gold, roll=-13)
        draw(7.47, 13.97, 4.74, 1.93, 1.97, .74, gold, roll=45)
        draw(7.47, 13.97, 4.76, 2.19, 2.07, .58, gold)
    elif name == 'randoseru_pack':
        cover = SAFETY_YELLOW if pattern == 'yellow_cover' else main
        z = shell(12.52, 14.23, 6.1, 3.79, grip=dark)
        draw(0, 4.76, 4.86, 12.81, 2.87, 6.49, weave(cover, 4), pitch=-8)
        draw(0, 10.19, z + .51, 12.91, 11.92, 1.21, weave(cover, 4, seam=True), detail=1.5)
        draw(0, 15.66, z + .84, 5.61, 2.39, .94, dark)
        draw(0, 16.32, z + 1.31, 3.13, 1.45, .52, clasp, detail=2)
        draw(5.61, 14.76, z + 1.16, .77, .69, .38, nickel, pair=True)
        draw(6.36, 11.84, 4.53, .68, 6.51, 4.14, cloth, pair=True)
        draw(-6.94, 10.61, 5.15, .62, 3.43, .52, nickel)
        draw(-7.02, 12.69, 5.34, 1.28, 2.34, 1.26, gold, roll=-14)
        def badge(t):
            if pattern == 'yellow_cover' and t.face == 'SOUTH':
                x, y = abs(t.i - t.w // 2), t.j
                if x == y // 2 or y == t.h - 1:
                    return KITSUNE_RED[3]
                if x == 0 and 2 <= y <= 6:
                    return BLACK[1]
                return SAFETY_YELLOW[5]
            return cover[4 if t.j == 0 else 3]
        draw(0, 9.41, z + 1.14, 4.39, 4.13, .24, badge, detail=2)
    elif name == 'med_assault_pack':
        z = shell(12.94, 16.04, 5.78, 2.45, grip=weave(KITSUNE_RED, 5))
        draw(0, 10.11, z + .44, 12.67, 14.01, 1.32, dark)
        draw(0, 10.18, z + 1.04, 12.11, 13.34, 1.27, cloth)
        draw(0, 9.57, z + 1.83, 7.91, 7.98, .56, cross, detail=1.5)
        for y in (4.53, 15.55):
            draw(0, y, z + 1.81, 10.68, .87, .44, web)
        draw(6.67, 11.71, 4.67, 1.79, 10.88, 4.22, web, pair=True)
        draw(5.54, 5.63, z + 1.82, .74, 2.02, .65, weave(KITSUNE_RED, 4), pair=True)
    elif name == 'trizip_pack':
        z = shell(12.91, 17.58, 6.35, 2.63, panel=cloth)
        draw(0, 10.73, z + .39, 11.32, 15.58, 1.18, fabric)
        draw(6.38, 11.47, 4.66, 2.56, 13.76, 5.64, web, pair=True, roll=-3)
        # Three separate waterproof zippers, two pull tabs at the junction.
        draw(2.98, 6.13, z + 1.03, .91, 7.39, .62, zip_teeth, roll=45, pair=True, detail=2)
        draw(0, 13.42, z + 1.16, 1.16, 9.79, .53, zip_teeth, detail=2)
        draw(.64, 9.49, z + 1.61, .57, 2.19, .42, nickel, roll=-12, pair=True)
        for y in (8.23, 15.83):
            compression(5.71, y, z + .88, 3.99)
            draw(7.42, y, 4.78, .92, 1.24, 6.67, dark, pair=True)
    elif name == 'delivery_pack':
        z = shell(15.23, 15.32, 9.12, 2.37)
        draw(0, 3.68, 5.36, 15.88, 2.99, 9.76, cloth)
        draw(0, 5.26, 5.43, 15.67, .64, 9.94, black)
        for y in (6.48, 15.34):
            draw(0, y, 5.61, 15.72, 1.26, 9.69, weave(trim, 5))
        draw(-2.18, 10.78, z + .19, 7.74, 3.19, .61, dark)
        draw(-2.24, 10.89, z + .52, 5.37, .78, .33, weave(trim, 6))
        draw(4.3, 10.9, z + .17, 4.36, 6.04, .68, weave(P.IRON, 4))
        draw(4.36, 10.91, z + .56, 3.67, 5.37, .44, weave(OFFWHITE, 5, rib=True), detail=2)
        draw(-7.98, 12.83, 5.86, 1.76, 5.84, 4.12, black)
    elif name == 'camper_pack':
        def tartan(t):
            if t.i % 5 == 2 or t.j % 5 == 1:
                return OFFWHITE[5]
            if t.i % 5 == 0 or t.j % 5 == 0:
                return P.RUST[2]
            return KITSUNE_RED[3]
        z = shell(13.89, 16.12, 6.51, 3.03)
        roll(.92, 5.19, 14.92, tartan, tape)
        draw(0, 6.52, z + .47, 13.97, 5.84, 1.63, cloth, pitch=-7)
        draw(3.74, 7.84, z + 1.43, 1.29, 8.49, .54, tape, pair=True)
        draw(3.74, 9.87, z + 1.82, 1.87, 1.69, .52, gold, pair=True)
        case(0, 14.93, z, 8.91, 5.53, 2.28, flap=True)
        draw(7.02, 13.3, 5.33, 1.39, 7.64, 4.95, cloth, pair=True)
        draw(8.13, 10.64, 5.77, 2.91, 3.43, 3.26, weave(ENAMEL_SKY, 4))
        draw(8.13, 8.97, 5.73, 3.18, .48, 3.46, weave(OFFWHITE, 6))
        draw(9.94, 10.56, 5.81, 1.68, 2.39, .71, nickel, roll=-8)
    elif name == 'hiking_pack':
        z = shell(13.57, 20.86, 6.73, 1.58, panel=web)
        roll(-.73, 5.39, 15.23, weave(BRASS, 3, rib=True), dark)
        case(0, 6.19, z, 12.17, 6.77, 2.35, flap=True)
        case(0, 15.63, z, 10.86, 10.38, 2.64, paint=web)
        draw(7.29, 17.01, 5.09, 3.39, 7.62, 4.76, cloth, pair=True)
        draw(7.37, 12.17, 5.13, 2.54, 2.68, 2.83, nickel, pair=True)
        draw(7.38, 10.56, 5.17, 1.67, .87, 1.97, black, pair=True)
        compression(5.22, 15.84, z + 2.56, 3.51)
    elif name == 'pilgrim_pack':
        z = shell(14.78, 23.53, 8.37, -.41)
        draw(0, 2.37, 6.19, 15.18, 5.17, 9.08, tape, pitch=-5)
        draw(0, 11.82, z + .56, 11.26, 13.48, 1.35, weave(PILGRIM_PLUM, 4, seam=True))
        draw(0, 20.31, z + .66, 13.24, 4.13, 1.92, tape)
        draw(6.61, 13, 5.79, 3.82, 13.71, 6.25, cloth, pair=True)
        draw(0, 3.09, z + 1.52, 4.27, 1.69, .68, weave(OFFWHITE, 5))
        for y in (8.14, 15.43):
            compression(5.72, y, z + 1.3, 4.96, black)
        draw(4.53, 12.6, z + 1.59, 1.07, 19.24, .6, dark, pair=True)
    elif name == 'raid_pack':
        z = shell(14.83, 22.49, 8.24, -.74, panel=web)
        draw(0, 1.63, 5.61, 15.33, 5.54, 8.64, cloth, pitch=-6)
        case(0, 11.95, z, 12.84, 14.27, 2.05, flap=True, paint=web)
        case(8.16, 12.42, 3.12, 3.89, 16.79, 5.81, flap=True, pair=True)
        draw(4.77, 10.38, z + 2.31, 1.14, 18.68, .62, dark, pair=True)
        for y in (5.34, 16.8):
            compression(5.32, y, z + 2.72, 4.29)
        roll(21.56, 7.48, 16.78, weave(P.OLIVE, 4, rib=True), black)
    else:
        raise KeyError(name)
    suspension(m, body, name, fit, 8.11, main if name != 'sling_pack' else COYOTE)
    return m


def item_models(a):
    """A pixel sprite in inventory slots. Reuse the matching shell for every other view."""
    from .export import model_json

    def write(name, model):
        path = a / 'models/item' / (name + '.json')
        path.write_text(model_json(model), encoding='utf-8')
        return path

    def pose(rotation, translation, size):
        return {'rotation': rotation, 'translation': translation, 'scale': [size] * 3}

    out = []
    for group, items, size in (('chest_rig', RIGS, .48), ('backpack', PACKS, .49)):
        hand = pose([10, -6, -7], [-.91, 4.66, -2.69], size)
        third = pose([49, 12, 0], [0, .75, 1.72], .55)
        display = {**{f'firstperson_{side}hand': hand for side in ('left', 'right')},
                   **{f'thirdperson_{side}hand': third for side in ('left', 'right')},
                   'ground': pose([75, 0, 0], [0, 2.47, 0], .5),
                   'fixed': pose([0, 0, 0], [0, 0, 0], .81)}
        out.append(write(group, {'parent': 'minecraft:builtin/entity', 'display': display,
                                 'textures': {'particle': 'apoc_gear:item/' + next(iter(items))}}))
        for item in items:
            variants = PATTERNS.get(item, ())
            for pattern in ('', *variants):
                name = item + ('_' + pattern if pattern else '')
                sprite = f'apoc_gear:item/{name}'
                model = {'parent': 'neoforge:item/default', 'loader': 'neoforge:separate_transforms',
                         'textures': {'particle': sprite},
                         'base': {'parent': 'minecraft:item/generated', 'textures': {'layer0': sprite}},
                         'perspectives': {view: {'parent': 'apoc_gear:item/' + group} for view in display}}
                if not pattern and variants:
                    model['overrides'] = [{'predicate': {'apoc_gear:pattern': i + 1}, 'model': sprite + '_' + p}
                                          for i, p in enumerate(variants)]
                out.append(write(name, model))
    return out
