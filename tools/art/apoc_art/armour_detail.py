"""Small armour subassemblies. Up space, one unit per half skin pixel.
The structural plates and the wearer's silhouette are laid out first by armour.py.
Fittings use fractional dimensions on a whole-texel net. Mirrored pieces reuse a UV island.
"""
from . import armour as A, palette as P
from .facewear import part
from .px import h01


def surface(r, level=3, *, binding=False, camo=None, ribs=False):
    def shade(t):
        light = {'DOWN': 1, 'UP': -1, 'WEST': 0, 'EAST': -1, 'SOUTH': -1}.get(t.face, 0)
        if t.face not in ('DOWN', 'UP'):
            if t.j == 0:
                light += 1
            elif t.j == t.h - 1:
                light -= 1
            if binding and (t.i == 0 or t.i == t.w - 1):
                light -= 1
            if ribs and t.i % 4 == 1:
                light -= 1
        dye = camo if camo and h01('cover', int(t.x // 2), int(t.up // 2), int(t.z // 2)) > .64 else r
        return dye[max(0, min(6, level + light))]
    return shade


def stud(t):
    if t.face in ('WEST', 'EAST', 'NORTH', 'SOUTH'):
        if t.i == t.j:
            return A.BLACK[2]
        if t.j == 0:
            return P.IRON[6]
    return P.IRON[3]


def buckle(t):
    rim = min(t.i, t.w - 1 - t.i, t.j, t.h - 1 - t.j)
    if rim == 0:
        return A.BLACK[5 if t.j == 0 else 2]
    return P.IRON[4] if t.i in (1, t.w - 2) else A.BLACK[0]


def tape(t):
    if t.j == 0 or t.i == 0:
        return A.OFFWHITE[6]
    return A.OFFWHITE[4]


def node(m, name):
    return next(p for p in m.root.children if p.name == name + '_shell')


def finish(m, name, pattern=None):
    if name in A.HELMETS:
        helmet(m, name)
    elif name in A.VESTS:
        vest(m, name)
    else:
        camouflage(m, name, pattern)


def helmet(m, name):
    head = node(m, 'head')
    r = {
        'bump_helmet': A.BLACK, 'riot_helmet': A.OFFWHITE, 'steel_helmet': P.OLIVE,
        'kevlar_helmet': P.NAVY, 'press_helmet': A.PRESS_BLUE, '6b47_helmet': A.EMR,
        'combat_helmet': A.CARBON_BLACK, 'exfil_helmet': A.COYOTE, 'mich_helmet': A.MC_TAN,
        'zsh_helmet': A.FORTRESS, 'bastion_helmet': A.DESERT,
        'altyn_helmet': P.OLIVE, 'maska_helmet': A.FORTRESS,
    }[name]
    cover = P.OLIVE if name == '6b47_helmet' else A.COYOTE if name in ('bastion_helmet', 'mich_helmet') else None
    dome = surface(r, 4, camo=cover)
    band = surface(r, 3, camo=cover)
    seam = surface(r, 2, binding=True)
    black = surface(A.BLACK, 3)
    iron = surface(P.IRON, 3)
    high_cut = name in ('bump_helmet', 'combat_helmet', 'exfil_helmet', 'bastion_helmet')
    assault = name in ('maska_helmet', 'altyn_helmet')

    def add(*args, **kw):
        part(m, head, *args, **kw)

    # Roll the edges of the pressed shell over the nape and the two temples.
    # Keep the mounting face free between x = -3 and +3.
    lift = .44 if name == 'steel_helmet' else 0
    add(9.14, 17.91 + lift * .6, .06, 2.26, .89, 17.64, band, roll=34, pair=True)
    add(0, 17.97 + lift * .6, 9.13, 16.37, .82, 2.36, band, pitch=-31)
    add(0, 17.94 + lift * .6, -9.13, 16.49, .87, 2.33, dome, pitch=32)
    if name not in ('bastion_helmet', 'exfil_helmet', 'bump_helmet'):
        add(0, 18.69 + lift, -.23, 13.62, 1.09, 13.78, dome)
        add(7.45, 18.67 + lift, -.17, 2.13, .67, 13.38, band, roll=24, pair=True)
    if not assault:
        # Anchor the split webbing to the shell on both sides of the ear opening.
        strap = surface(P.LEATHER if name == 'steel_helmet' else A.BLACK, 3)
        add(9.58, 7.61, -5.14, .83, 10.39, 1.37, strap, pair=True)
        add(9.73, 6.27, -1.31, .86, 9.91, 1.38, strap, pitch=-44, pair=True)
        add(9.86, 3.76, -5.13, 1.22, 1.44, 2.31, buckle, detail=2, pair=True)
        # Below the hair line the padding is only visible on the detached model.
        liner = m.group('liner', parent=head)
        part(m, liner, 0, 7.28, 8.07, 17.76, 6.44, 2.46, surface(A.BLACK, 3, ribs=True))
        part(m, liner, 8.31, 8.91, 1.43, 1.92, 6.76, 11.43, black, pair=True)
        part(m, liner, 0, 11.86, -7.37, 17.43, 1.94, 3.69, seam)
        if name != 'steel_helmet':
            part(m, liner, 9.26, 2.63, -4.93, .92, 5.97, 1.69, strap, pair=True)
            part(m, liner, 6.74, .28, -5.11, 1.02, 6.62, 1.61, strap, roll=55, pair=True)
            part(m, liner, 0, -1.49, -5.27, 8.92, 1.43, 2.39, black)
            part(m, liner, 2.51, -1.48, -6.52, 2.49, 1.67, .49, buckle, detail=2)

    if high_cut or name in ('mich_helmet', '6b47_helmet'):
        # Empty dovetail, two captive fasteners and a central recess. Occupied by optics when fitted.
        mount = m.group('dovetail', parent=head)
        z = -12.24 if name == 'bastion_helmet' else -11.32
        part(m, mount, 0, 13.8, z, 3.24, 2.73, .69, black)
        part(m, mount, 0, 13.74, z - .34, 1.58, 1.43, .35, buckle, detail=3)
        part(m, mount, 1.53, 14.75, z - .22, .63, .69, .42, stud, pair=True, detail=3)
        add(3.58, 13.94, -10.31, 3.72, .56, .64, seam, roll=23, pair=True)
        add(5.74, 14.61, -10.51, .81, .83, .35, stud, pair=True, detail=3)

    if high_cut or name == '6b47_helmet':
        add(11.13, 13.29, -2.91, .46, 1.38, 8.66, seam, pair=True)
        for i in range(4):
            add(11.36, 13.29, -6.1 + 1.85 * i, .39, 1.07, .68, iron, pair=True)
        add(10.33, 12.91, 5.47, .64, 1.52, 6.35, band, pitch=18, pair=True)
        add(10.52, 13.59, 7.67, .45, .92, .93, stud, detail=3, pair=True)
        add(0, 12.21, 10.24, 12.78, 2.22, .57, seam)
        add(3.75, 12.22, 10.57, 1.82, .78, .37, tape, pair=True)
    if high_cut and name != 'bump_helmet':
        # Suspension yokes end on the rotating ear cups, behind the goggles' temples.
        add(10.71, 9.74, -.72, .79, 5.52, 1.18, iron, pitch=-19, pair=True)
        add(11.23, 5.75, -.91, 1.34, 4.26, 4.16, seam, pair=True)
        add(11.98, 5.82, -.84, .47, 2.59, 2.68, band, pair=True)
        add(12.24, 5.55, -.82, .41, .93, .96, stud, pair=True, detail=3)
    if name == 'bump_helmet':
        for z in (-5.35, -.81, 3.73):
            add(5.38, 18.61, z, 1.79, .42, 2.74, black, pair=True, yaw=14)
        add(0, 18.72, -.44, 3.18, .71, 13.38, band)
    elif name == 'combat_helmet':
        add(4.22, 19.38, .91, 3.13, .47, 9.14, seam, pair=True)
        add(0, 19.66, 4.67, 4.57, 1.47, 4.46, black)
        add(0, 20.49, 4.48, 3.16, .46, 2.38, surface(A.ALTYN_GLASS, 5))
    elif name == 'exfil_helmet':
        add(6.32, 18.48, -.41, 2.54, .86, 9.15, band, yaw=16, pair=True)
        add(0, 19.31, 1.73, 3.74, .62, 6.59, black)
        add(0, 19.72, 1.51, 2.81, .51, 4.72, surface(A.DESERT, 3, ribs=True))
    elif name == 'bastion_helmet':
        # A separate, dark ceramic brow cap laps over the two cheekward mounting tabs.
        ceramic = surface(A.COYOTE, 3, binding=True)
        add(0, 18.17, -9.88, 16.18, 1.47, 3.18, ceramic, pitch=37)
        add(8.62, 14.86, -9.87, 4.31, 5.61, 1.23, ceramic, yaw=-43, pair=True)
        add(6.07, 14.33, -11.19, 2.06, 3.21, .59, seam, pair=True)
        add(6.04, 14.73, -11.56, 1.01, .98, .37, stud, detail=3, pair=True)
    elif name == 'steel_helmet':
        add(0, 11.23, -10.47, 19.48, .68, 2.31, band, pitch=12)
        add(11.14, 3.53, 3.81, 1.16, .85, 13.26, seam, roll=-22, pair=True)
        add(10.36, 13.91, 2.85, .64, 1.31, 1.35, stud, pair=True, detail=2)
        add(7.63, .49, -5.53, 1.26, 6.71, 1.73, surface(P.LEATHER), pitch=8, roll=56, pair=True)
    elif name in ('riot_helmet', 'zsh_helmet', 'kevlar_helmet'):
        # Raised visors and the PASGT's stowed goggles fold away for helmet-mounted devices.
        stowed = next(p for p in head.children if p.name == 'stowed')
        if name == 'kevlar_helmet':
            part(m, stowed, 3.68, 13.83, -11.39, 6.33, 3.55, .76, black, pair=True)
            part(m, stowed, 3.69, 13.87, -11.81, 5.36, 2.49, .47, glass, pair=True, detail=2)
            part(m, stowed, 0, 13.23, -11.42, 1.67, 1.08, .78, black)
        else:
            part(m, stowed, 0, 14.82, -12.31, 19.42, .76, 1.35, black)
            part(m, stowed, 10.16, 12.57, -9.54, 1.37, 3.26, 5.57, black, pitch=-16, pair=True)
        add(10.24, 11.19, -5.29, 1.31, 2.28, 3.11, seam, pair=True)
        add(11.06, 11.12, -5.27, .69, 1.57, 1.56, stud, pair=True, detail=2)
    elif name == 'press_helmet':
        add(10.33, 13.68, .28, .71, 2.57, 13.82, tape, pair=True)
        add(9.32, 11.44, -10.12, 1.24, 1.26, .57, stud, pair=True, detail=3)
    elif name == '6b47_helmet':
        add(7.06, 18.81, 1.21, 1.45, .65, 14.36, seam, pair=True)
        add(0, 14.42, 10.36, 7.56, 1.53, .75, band)
        add(-10.77, 15.38, -2.16, 2.19, 2.12, 7.14, black)
        add(-10.78, 15.4, -5.71, 1.58, 1.63, .48, glass)
    elif name == 'mich_helmet':
        add(10.46, 8.31, -1.34, 1.57, 6.77, 6.42, band, pair=True)
        add(10.85, 7.04, -1.63, 1.12, 2.14, 1.69, buckle, pair=True, detail=2)
        add(0, 15.41, 10.28, 11.26, 1.48, .57, seam)
        add(3.68, 15.51, 10.71, 1.49, .79, .41, tape, pair=True)
    elif assault:
        shield(m, head, name, r)


def glass(t):
    if t.face != 'NORTH':
        return A.BLACK[2]
    return A.ALTYN_GLASS[6 if t.i + t.j in (3, 4) else (5 if t.j == 0 else 3 if t.i % 6 else 2)]

def shield(m, head, name, r):
    frame = next((p for p in head.children if p.name == 'glass_frame'), head)
    dark = surface(A.BLACK, 3)
    edge = surface(r, 3, binding=True)
    shell = surface(r, 4)
    # Cheek returns, swinging arms, locking pin, rolled lower rim.
    part(m, head, 9.57, 5.91, -10.59, 2.79, 10.33, 1.46, edge, yaw=-39, pair=True)
    part(m, head, 11.24, 11.47, -5.38, 1.33, 2.19, 8.72, dark, pitch=11, pair=True)
    part(m, head, 11.89, 11.13, -2.14, .92, 3.44, 3.37, edge, roll=4, pair=True)
    part(m, head, 12.39, 11.16, -2.11, .63, 1.94, 1.93, stud, pair=True, detail=2)
    part(m, frame, 0, .67, -11.28, 17.64, .83, .72, edge)
    part(m, frame, 0, 13.12, -11.34, 18.38, 1.16, 1.31, shell, pitch=29)
    part(m, frame, 7.62, 11.97, -11.57, .86, .89, .68, stud, detail=3, pair=True)
    if name == 'altyn_helmet':
        part(m, frame, 0, 9.81, -13.19, 15.89, .82, 1.48, dark, pitch=19)
        part(m, frame, 6.65, 5.21, -13.47, .72, .69, .39, stud, pair=True, detail=3)
        part(m, frame, 0, 2.59, -11.43, 11.8, 2.54, .63, edge, pitch=-9)
        part(m, head, 12.16, 6.63, 2.43, .87, 3.23, 3.51, surface(A.BLACK, 4, ribs=True))
        part(m, head, 11.54, 8.71, 4.21, 1.11, 3.82, .96, dark, pitch=-12)
    else:
        # Raised cheek facets and a real slit. Do not cover the opening with a painted eye band.
        part(m, head, 0, 8.44, -11.61, 12.74, .74, 1.22, dark, pitch=15)
        part(m, head, 0, 6.41, -11.52, 11.56, .63, .86, dark)
        part(m, head, 6.41, 3.54, -11.51, 4.17, 5.29, .85, edge, yaw=-14, pair=True)
        part(m, head, 0, 3.56, -11.49, 8.85, 5.1, 1.21, shell, pitch=-8)
        part(m, head, 7.15, 4.61, -12.03, .91, .88, .55, stud, pair=True, detail=3)
        part(m, head, 0, 10.57, -11.33, 14.83, 2.94, .85, shell, pitch=8)


def vest(m, name):
    body = node(m, 'body')
    r = {
        'soft_vest': A.BLACK, 'module_3m': A.OFFWHITE, '6b2_vest': A.KHAKI,
        'police_vest': P.NAVY, 'press_vest': A.PRESS_BLUE, '6b23_armor': P.OLIVE,
        'jpc_carrier': A.MC_TAN, 'plate_carrier': A.COYOTE, '6b45_armor': A.EMR,
        'slick_carrier': A.BLACK, 'iotv_armor': A.DESERT, 'heavy_armor': A.FORTRESS,
    }[name]
    heavy = name in ('6b45_armor', 'iotv_armor', 'heavy_armor')
    short = name in ('jpc_carrier', 'slick_carrier', 'module_3m')
    labelled = name in ('police_vest', 'press_vest')
    d = 7 if heavy else 6
    camo = {'6b45_armor': P.OLIVE, 'heavy_armor': A.EMR, 'iotv_armor': A.COYOTE,
            '6b23_armor': A.FORTRESS, 'jpc_carrier': A.COYOTE}.get(name)
    canvas = surface(r, 4, camo=camo)
    web = surface(r, 4, binding=True, camo=camo)
    edge = surface(r, 2, binding=True)
    rubber = surface(A.BLACK, 3)
    elastic = rubber if name in ('jpc_carrier', 'press_vest', 'module_3m') else edge

    def add(x, y, z, *args, **kw):
        part(m, body, x, -y, z, *args, **kw)

    # All fasteners stay inside the corresponding chest rig's panel. Keep both ID panels exposed.
    add(5.81, 3.57, -d + .35, 2.39, 6.86, 1.11, elastic, pair=True, roll=18)
    add(6.39, 2.16, -d - .12, 2.67, 1.73, .86, buckle, pair=True, detail=2)
    add(6.62, 3.43, d - .49, 2.84, 7.23, 1.43, web, pair=True, roll=-12)
    if name not in ('plate_carrier', 'module_3m'):
        add(0, 3.16, d + .21, 6.31, 1.23, .94, elastic)
        add(3.38, 4.41, d + .14, .98, 3.53, .71, elastic, roll=14, pair=True)
    if not short:
        add(7.57, 14.31, -5.22, 1.84, 10.79, .92, web, pair=True)
        add(6.91, 16.06, d - .38, 1.47, 9.65, 1.16, edge, pair=True)
    if name == 'soft_vest':
        add(0, 7.61, -6.22, 8.92, 3.97, .61, surface(A.BLACK, 4, ribs=True))
        add(0, 7.47, -6.61, 4.64, 1.32, .38, surface(P.IRON, 3))
        for y in (13.59, 17.8):
            add(5.18, y, -6.17, 6.81, 3.19, .59, edge, pair=True, roll=-6)
            add(2.74, y + .21, -6.48, 1.62, 3.38, .32, web, pair=True, roll=-6)
        add(0, 20.94, -6.09, 10.97, 1.03, .75, web)
    elif name == 'module_3m':
        add(0, 8.61, -6.21, 8.32, 5.87, .68, web)
        add(4.38, 10.21, -6.26, .61, 6.33, .73, canvas, roll=-17, pair=True)
        add(5.95, 3.72, -6.53, 2.12, 1.15, .42, surface(A.BERET_RED, 4), pair=True)
        add(0, 16.24, -5.69, 4.13, 2.06, .86, buckle, detail=2)
    elif name == '6b2_vest':
        for x in (1.87, 5.56):
            for y in (7.18, 16.93):
                add(x, y, -6.24, 3.33, 6.27, .59, web, pair=True)
                add(x, y - 2.36, -6.59, 3.58, 1.73, .45, canvas, pair=True)
        add(0, 11.98, -5.34, 16.79, 1.23, .76, edge)
        add(1.74, 22.28, -5.63, 4.48, 1.69, .87, buckle, detail=2)
    elif labelled:
        # The high resolution text is on a nested quarter-pixel layer at z = ±6.3.
        add(0, 7.12, -6.07, 13.61, .82, .44, edge)
        add(0, 12.04, -6.18, 13.47, .77, .59, edge)
        add(0, 11.37, 6.16, 13.38, .83, .55, edge)
        if name == 'police_vest':
            add(4.37, 16.27, -6.17, 5.19, 5.62, .71, web, pair=True)
            add(4.36, 14.31, -6.47, 5.37, 2.43, .57, canvas, pair=True)
            add(4.42, 15.53, -6.72, 1.13, 1.24, .49, stud, pair=True, detail=2)
        else:
            add(0, 15.45, -6.19, 13.11, 1.02, .68, tape)
            add(0, 14.64, 6.17, 13.26, 1.08, .59, tape)
            add(4.63, 18.31, -6.33, 5.69, 2.49, .75, web, roll=8, pair=True)
    elif name == 'slick_carrier':
        add(0, 5.11, -6.24, 7.72, 2.81, .63, surface(A.BLACK, 4, ribs=True))
        add(0, 13.91, -6.23, 13.77, 2.51, .72, edge)
        add(6.38, 10.5, -6.21, .67, 6.82, .49, web, pair=True)
        add(0, 13.41, 6.18, 12.54, 2.71, .52, surface(A.BLACK, 4, ribs=True))
    else:
        add(0, 5.46, -d - .16, 8.29, 3.04, .61, surface(r, 3, ribs=True))
        add(-1.33, 5.27, -d - .51, 4.27, 1.46, .53, edge)
        # Raised PALS rows. Granit has a second, lower plate over the abdomen.
        rows = (8.3, 10.63, 13.14) if short else (8.42, 11.37, 14.33, 17.39, 20.31)
        if name == '6b23_armor':
            rows = (8.78, 12.36, 19.27)
        for y in rows:
            depth = 8 if name == 'heavy_armor' and y >= 14 else d
            add(0, y, -depth - .17, 12.65, 1.43, .52, surface(r, 4, ribs=True, camo=camo))
            add(0, y - .14, d + .12, 12.96, 1.27, .44, web)
        if name == 'jpc_carrier':
            add(0, 11.64, -6.43, 9.84, 6.38, .49, edge)
            for x in (-3.23, 0, 3.23):
                add(x, 11.82, -6.71, 2.92, 5.81, .46, web)
                add(x, 9.87, -6.94, 3.11, .86, .34, canvas)
        elif name == 'plate_carrier':
            add(5.82, 16.28, -6.42, 1.52, 9.87, .57, edge, pair=True)
            add(5.82, 14.37, -6.81, 1.83, 2.33, .46, buckle, detail=2, pair=True)
            add(0, 20.12, -6.59, 8.97, 1.51, .54, web)
        elif name == '6b23_armor':
            add(0, 15.24, -6.19, 13.82, 2.69, .65, edge)
            add(-2.43, 15.16, -6.64, 3.22, 2.62, .56, buckle, detail=2)
        elif heavy:
            add(5.41, 10.71, -7.48, 1.74, 10.49, .78, edge, pair=True)
            add(5.43, 9.42, -7.97, 2.31, 2.62, .63, buckle, pair=True, detail=2)
            add(0, 24.33, -7.28, 8.11, 1.82, .78, web)
            if name == '6b45_armor':
                add(0, 17.19, -7.57, 6.54, 4.72, .88, canvas)
                add(0, 15.97, -8.16, 6.89, 1.81, .54, edge)
            else:
                for side in (-1, 1):
                    arm = node(m, 'left_arm' if side > 0 else 'right_arm')
                    part(m, arm, side * 6.81, .45, -.47, 2.46, 8.32, 8.23, web, roll=11 * side)
                    part(m, arm, side * 8.34, -.84, -.36, .87, 2.52, 6.41, edge)
                    part(m, arm, side * 2.88, .89, -5.46, 7.26, 1.49, .84, canvas, roll=6 * side)
                if name == 'iotv_armor':
                    add(0, 13.85, -7.58, 2.45, 14.86, .51, web)
                    add(0, 17.68, -8.06, 3.16, 2.38, .72, buckle, detail=2)
                else:
                    add(0, 17.36, -8.34, 3.37, 5.69, .78, edge)
                    add(0, 17.48, -8.81, 2.38, 2.61, .62, buckle, detail=2)

def camouflage(m, name, pattern):
    a, b, c, vest, moss, fur, leather, _, seed = A.SNIPER_BIOMES[pattern]
    sniper = name.startswith('sniper_')
    leaves = A.ghillie_paint(a, b, c, seed + '_outer', fringe_bottom=2)
    straw = A.ghillie_paint(b, a, c, seed + '_reed', fringe_bottom=3)
    web = surface(vest if sniper else c, 3, binding=True)
    if name.endswith('_hood'):
        head = node(m, 'head')
        # Staggered bundles are raked in different directions. Leave the centre brow for a mount.
        for i, (x, y, z, w, angle) in enumerate(((-7.61, 19.27, -4.82, 5.73, -28),
                (-3.21, 20.8, -6.52, 4.59, 23), (2.84, 20.26, -4.67, 6.61, -13),
                (7.36, 18.72, -2.14, 4.37, 26), (-7.86, 18.78, 5.27, 6.57, 19),
                (4.81, 19.61, 6.37, 7.44, -25))):
            part(m, head, x, y, z, w, 3.19 + i * .07, 3.71, straw if i % 3 == 0 else leaves,
                 roll=angle, pitch=i * 7 - 18)
        part(m, head, 10.32, 13.34, -5.12, 4.13, 8.82, 3.53, leaves, pair=True, roll=18, yaw=12)
        part(m, head, 12.04, 9.84, 3.72, 2.71, 9.58, 5.12, straw, pair=True, roll=11)
        part(m, head, 7.42, 14.97, -10.41, 4.68, 6.52, 2.49, leaves, pitch=13, roll=14, pair=True)
        part(m, head, 4.81, 9.33, 11.91, 6.73, 9.61, 2.38, leaves, roll=11, pitch=14, pair=True)
        if sniper:
            # A folded ranging optic hangs from the temple, above the mask and eyecups.
            optic = m.group('stowed', parent=head)
            part(m, optic, -8.31, 12.91, -10.74, 3.49, 2.58, 5.13, web, yaw=-21)
            part(m, optic, -6.69, 12.54, -12.63, 4.26, 3.72, 3.58, surface(A.BLACK, 3))
            part(m, optic, -6.72, 12.54, -14.38, 3.68, 3.68, .99, surface(A.BLACK, 4), roll=45)
            def amber(t):
                if t.face != 'NORTH' or abs(t.i - 3) + abs(t.j - 3) >= 5:
                    return A.BLACK[1]
                return A.AI2_ORANGE[6 if (t.i, t.j) in ((2, 1), (1, 2)) else 4 if t.j < 4 else 2]
            part(m, optic, -6.72, 12.53, -14.96, 3.41, 3.41, .37, amber, detail=2)
    elif name in ('sniper_cloak', 'ghillie_jacket'):
        body = node(m, 'body')
        # The back is limited to 9.2 units. Strands trail outboard of the backpack instead.
        part(m, body, 8.29, -8.49, 6.93, 4.57, 10.54, 2.96, leaves, roll=-14, pair=True)
        part(m, body, 6.23, -18.47, 7.26, 3.77, 9.38, 2.68, straw, roll=14, pair=True)
        for sign in (-1, 1):
            arm = node(m, 'left_arm' if sign > 0 else 'right_arm')
            if sniper and sign > 0:
                pelt = surface(fur, 4, ribs=True)
                part(m, arm, 3.64, 3.69, -.71, 9.41, 4.42, 10.37, pelt, roll=16)
                part(m, arm, 8.21, -.76, .63, 3.79, 7.87, 8.64, pelt, roll=14, pitch=-8)
                part(m, arm, 3.04, .26, -5.59, 7.34, 6.41, 2.57, pelt, roll=-12)
                part(m, arm, 5.11, .45, -6.91, 1.22, 6.71, .72, surface(leather), roll=-12)
                continue
            part(m, arm, sign * 7.41, 2.89, 1.23, 4.58, 7.49, 7.83, straw, roll=sign * 28)
            part(m, arm, sign * 8.86, -4.16, -.62, 3.43, 8.73, 5.73, leaves, roll=sign * 13)
            part(m, arm, sign * 4.16, .24, -5.89, 6.14, 9.41, 2.53, leaves, pitch=9, roll=sign * 17)
            part(m, arm, sign * 4.67, -7.31, -5.43, 4.79, 8.74, 2.33, straw, roll=-sign * 14)
            part(m, arm, sign * 4.32, -2.49, 6.31, 7.88, 8.43, 3.74, leaves, roll=sign * 8)
        if sniper:
            part(m, body, 0, -13.72, -6.47, 10.49, 2.73, 1.14, web)
            for i in range(5):
                part(m, body, i * 1.74 - 3.43, -13.27, -7.39, 1.48, 3.76, 1.14, surface(A.BRASS, 3))
                part(m, body, i * 1.74 - 3.43, -14.12, -7.93, 1.59, 1.83, .56, surface(leather))
            part(m, body, -5.98, -9.65, -6.47, 3.06, 12.62, 1.47, straw, roll=11)
        else:
            part(m, body, 5.48, -8.64, -7.74, 4.57, 10.66, 1.47, leaves, roll=17, pair=True)
            part(m, body, 3.79, -17.18, -7.46, 4.87, 7.56, 1.64, straw, roll=-16, pair=True)
    else:
        for sign in (-1, 1):
            leg = node(m, 'left_leg' if sign > 0 else 'right_leg')
            def add(x, y, z, w, h, d, paint, angle=0, **kw):
                part(m, leg, sign * x, -y, z, w, h, d, paint, roll=sign * angle, **kw)
            if name == 'ghillie_boots':
                add(.68, 23.71, -1.24, 8.41, 1.93, 13.91, surface(A.BLACK, 2, ribs=True))
                add(.78, 21.89, -6.23, 7.84, 2.74, 4.46, web, pitch=-9)
                add(4.98, 17.76, -3.41, 3.72, 6.16, 5.83, leaves, 13)
                add(.85, 17.83, -7.54, 6.53, 1.58, .91, web, -7)
                add(2.32, 17.64, -8.06, 1.76, 1.41, .63, buckle, -7, detail=2)
            elif sniper:
                add(5.42, 6.71, .67, 2.96, 7.19, 6.17, leaves, 9)
                add(4.68, 5.18, -3.14, 3.18, 4.52, 2.38, straw, -9)
                add(.54, 10.86, -5.63, 5.24, 4.36, 1.35, surface(leather, 3), pitch=6)
                add(.54, 10.62, -6.32, 3.99, 1.67, .51, surface(leather, 4, ribs=True))
                add(.68, 14.23, -4.69, 7.42, 1.43, .82, web)
            else:
                add(5.79, 6.39, 1.64, 3.83, 9.63, 5.91, leaves, -13)
                add(4.98, 10.17, -3.85, 3.43, 7.45, 5.42, straw, 14)
                add(.97, 6.23, -6.48, 6.47, 8.41, 2.19, leaves, -11)
                add(1.83, 11.36, -7.12, 4.84, 6.84, 1.86, straw, 11)
                add(1.67, 8.76, 6.52, 4.81, 8.87, 2.02, leaves, 24)
