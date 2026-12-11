"""apoc-ark's landing pod (降落舱), three versions.

  A 降落口  fits the block as it is now (one full cube, cube_bottom_top): a drop hatch in the pod bay's floor, an iris
           of calcite plates in a copper ring round an amethyst lens; machinery on the sides
  B 舱体·白铜  a standing capsule drawn by a block model: calcite hull, copper ribs, an amethyst porthole. Taller than
           one block (to y 29), so the block would need a two-high shape and noOcclusion() (it no longer fills its
           cube): a geometry change ark would make
  C 舱体·铁绿  the same capsule in dark iron and verdigris with a mana-blue porthole: the colder, more industrial read

The ark is the safe side of the game, so its kit is clean and cared for (calcite, polished copper) where the surface is
ash and rust; C is there in case the owner wants the ark to look harder-worn.
"""
from __future__ import annotations

import math

from . import palette as P
from .blocks import metal, rivet
from .palette import Ramp
from .px import Canvas, h01, mix

VERSIONS = (('A', '降落口（现有方块）'), ('B', '舱体·白铜'), ('C', '舱体·铁绿'))


# --- A: the hatch block ------------------------------------------------------------------------------------------------

def hatch() -> tuple[dict, dict[str, Canvas]]:
    cu, ca, am, fe, tu = P.COPPER, P.CALCITE, P.AMETHYST, P.IRON, P.TUFF
    top = Canvas(16, 16)
    metal(top, tu, 0, 0, 15, 15, 'hatch-top', base=3)
    cx = cy = 7.5
    for y in range(16):
        for x in range(16):
            r = math.hypot(x + 0.5 - 8, y + 0.5 - 8)
            ang = math.atan2(y + 0.5 - 8, x + 0.5 - 8)
            if r <= 7.4:
                # Copper ring, lit from the top left.
                lit = -math.cos(ang + math.pi / 4)
                top.put(x, y, cu[4 + round(lit)] if r > 6.0 else None)
            if r <= 6.0:
                # The iris: six calcite plates; the seams between them spiral out from the lens.
                on_seam = False
                for k in range(6):
                    theta = math.radians(k * 60) - r * 0.28
                    d = (ang - theta + math.pi) % (2 * math.pi) - math.pi
                    if abs(d) * r < 0.62:
                        on_seam = True
                i = 4 + (1 if (x + y) < 13 else 0)
                if r > 5.2:
                    i -= 1
                top.put(x, y, P.IRON[1] if on_seam else ca[i])
            if r <= 2.1:
                top.put(x, y, am[5] if r < 1.0 else am[3])
    top.put(7, 7, am[7])
    for x, y in ((0, 0), (14, 0), (0, 14), (14, 14)):
        rivet(top, fe, x, y)

    side = Canvas(16, 16)
    metal(side, tu, 0, 0, 15, 15, 'hatch-side', base=3)
    for x in range(16):
        side.put(x, 0, cu[5])
        side.put(x, 1, cu[3])
        side.put(x, 2, fe[1])
        # Hazard band: calcite and copper chevrons.
        for y in (3, 4):
            side.put(x, y, ca[4] if (x + y) % 4 < 2 else cu[2])
        side.put(x, 5, fe[1])
        side.put(x, 15, fe[0])
    # A conduit with an amethyst charge window.
    for y in range(7, 14):
        side.put(3, y, fe[4])
        side.put(4, y, fe[2])
        side.put(11, y, fe[4])
        side.put(12, y, fe[2])
    for y in range(8, 13):
        for x in range(6, 10):
            side.put(x, y, am[3] if y < 10 else am[2])
        side.put(5, y, fe[1])
        side.put(10, y, fe[5])
    side.put(6, 8, am[6])
    side.put(7, 8, am[5])
    for x in range(5, 11):
        side.put(x, 7, fe[5])
        side.put(x, 13, fe[1])

    bottom = Canvas(16, 16)
    metal(bottom, fe, 0, 0, 15, 15, 'hatch-bottom', base=2)

    model = {
        'parent': 'minecraft:block/cube_bottom_top',
        'textures': {'top': 'top', 'side': 'side', 'bottom': 'bottom'},
    }
    return model, {'top': top, 'side': side, 'bottom': bottom}


def hatch_faces_model() -> dict:
    """cube_bottom_top spelled out as elements, for the preview renderer."""
    faces = {f: {'texture': '#side'} for f in ('north', 'south', 'east', 'west')}
    faces['up'] = {'texture': '#top'}
    faces['down'] = {'texture': '#bottom'}
    return {'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces}]}


# --- B, C: the capsule -------------------------------------------------------------------------------------------------

def capsule(version: str) -> tuple[dict, dict[str, Canvas]]:
    if version == 'B':
        shell, rib, glass, base = P.CALCITE, P.COPPER, P.AMETHYST, P.IRON
    else:
        shell, rib, glass, base = P.IRON, P.VERDIGRIS, P.MANA, P.TUFF
    hull = hull_texture(shell, rib, version)
    upper = upper_texture(shell, rib, glass, version)
    window = window_texture(rib, glass)
    foot = Canvas(16, 16)
    metal(foot, base, 0, 0, 15, 15, 'foot' + version, base=2)
    for x in range(16):
        foot.put(x, 0, rib[5])
        foot.put(x, 1, rib[3])
    for x in (2, 7, 12):
        foot.put(x, 3, P.AMETHYST[5] if version == 'B' else P.MANA[4])  # landing lights
    textures = {'hull': hull, 'upper': upper, 'window': window, 'foot': foot}

    def box(f, t, faces):
        return {'from': f, 'to': t, 'faces': faces}

    def sides(tex, uv, up=None, down=None):
        d = {k: {'texture': '#' + tex, 'uv': uv} for k in ('north', 'south', 'east', 'west')}
        if up:
            d['up'] = {'texture': '#' + up[0], 'uv': up[1]}
        if down:
            d['down'] = {'texture': '#' + down[0], 'uv': down[1]}
        return d

    elements = [
        # A floor plate over the whole block (so nothing shows through the face below), the landing ring, four fins.
        box([0, 0, 0], [16, 1, 16], {**sides('foot', [0, 15, 16, 16], up=('foot', [0, 0, 16, 16])),
                                     'down': {'texture': '#foot', 'uv': [0, 0, 16, 16], 'cullface': 'down'}}),
        box([1, 1, 1], [15, 2, 15], sides('foot', [1, 0, 15, 1], up=('foot', [1, 1, 15, 15]))),
        box([7, 0, 0], [9, 6, 1], sides('foot', [7, 2, 9, 8], up=('foot', [7, 2, 9, 3]))),
        box([7, 0, 15], [9, 6, 16], sides('foot', [7, 2, 9, 8], up=('foot', [7, 2, 9, 3]))),
        box([0, 0, 7], [1, 6, 9], sides('foot', [7, 2, 9, 8], up=('foot', [7, 2, 9, 3]))),
        box([15, 0, 7], [16, 6, 9], sides('foot', [7, 2, 9, 8], up=('foot', [7, 2, 9, 3]))),
        # Hull, shoulder, nose, beacon.
        box([2, 2, 2], [14, 18, 14], sides('hull', [2, 0, 14, 16])),
        box([3, 18, 3], [13, 24, 13], sides('upper', [3, 0, 13, 6], up=('upper', [3, 6, 13, 16]))),
        box([5, 24, 5], [11, 27, 11], sides('upper', [5, 10, 11, 13], up=('upper', [5, 10, 11, 16]))),
        box([7, 27, 7], [9, 29, 9], sides('window', [0, 0, 2, 2], up=('window', [0, 0, 2, 2]))),
        # Porthole, standing proud of the front (north).
        box([5, 9, 1.5], [11, 15, 2], {
            'north': {'texture': '#window', 'uv': [5, 5, 11, 11]},
            'east': {'texture': '#window', 'uv': [5, 5, 6, 11]},
            'west': {'texture': '#window', 'uv': [10, 5, 11, 11]},
            'up': {'texture': '#window', 'uv': [5, 5, 11, 6]},
            'down': {'texture': '#window', 'uv': [5, 10, 11, 11]},
        }),
    ]
    model = {'parent': 'minecraft:block/block', 'textures': {'particle': 'hull', **{k: k for k in textures}},
             'elements': elements}
    return model, textures


def hull_texture(shell: Ramp, rib: Ramp, version: str) -> Canvas:
    c = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            # Curved-looking hull: lighter down the middle of each face, darker towards the corners.
            edge = min(x - 2, 13 - x)
            i = 4 if edge >= 3 else 3 if edge >= 1 else 2
            if y < 2:
                i += 1
            if h01('hull', version, x, y) < 0.05:
                i -= 1
            c.put(x, y, shell[i])
    for y in range(16):
        c.put(2, y, rib[5])
        c.put(3, y, rib[3])
        c.put(12, y, rib[4])
        c.put(13, y, rib[2])
    for x in range(2, 14):
        c.put(x, 3, rib[4])
        c.put(x, 4, rib[2])
        c.put(x, 15, rib[1])
    for y in (6, 10, 14):
        rivet(c, rib, 4, y)
        rivet(c, rib, 10, y)
    # The door's seam: a hairline in the shell.
    for y in range(5, 15):
        c.put(5, y, mix(c.get(5, y), shell[1], 0.7))
        c.put(10, y, mix(c.get(10, y), shell[1], 0.7))
    return c


def upper_texture(shell: Ramp, rib: Ramp, glass: Ramp, version: str) -> Canvas:
    c = Canvas(16, 16)
    # Rows 0-5: the shoulder's sides; rows 6-16: tops (the shoulder's top, then the nose: rows 10-13 sides).
    for y in range(16):
        for x in range(16):
            c.put(x, y, shell[4 if y < 2 or y >= 6 else 3])
    for x in range(16):
        c.put(x, 0, rib[5])
        c.put(x, 5, rib[1])
        if x % 3 == 0:
            c.put(x, 2, rib[3])
            c.put(x, 3, rib[2])
    # Shoulder top: a ring of plates round the nose.
    for y in range(6, 16):
        for x in range(3, 13):
            if (x in (3, 12) or y in (6, 15)):
                c.put(x, y, rib[3])
    # Nose sides (rows 10-12) with a lamp band.
    for x in range(5, 11):
        c.put(x, 10, rib[5])
        c.put(x, 11, glass[4] if x % 2 else glass[3])
        c.put(x, 12, rib[2])
    return c


def window_texture(rib: Ramp, glass: Ramp) -> Canvas:
    c = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            c.put(x, y, glass[5] if x + y < 3 else glass[3])
    # Porthole at 5..10: copper frame round glass, a glint at the top left.
    for y in range(5, 11):
        for x in range(5, 11):
            frame = x in (5, 10) or y in (5, 10)
            c.put(x, y, (rib[5] if (x == 5 or y == 5) else rib[2]) if frame else glass[3])
    for x, y, i in ((6, 6, 6), (7, 6, 5), (6, 7, 5), (8, 8, 2), (9, 9, 1), (8, 9, 2), (9, 8, 2)):
        c.put(x, y, glass[i])
    return c


def build(version: str) -> tuple[dict, dict[str, Canvas], dict]:
    """The model to ship, its textures, and a model the preview renderer can read (elements spelled out)."""
    if version == 'A':
        model, tex = hatch()
        return model, tex, hatch_faces_model()
    model, tex = capsule(version)
    return model, tex, model


# --- What apoc-ark ships (decision 34: B 舱体·白铜, A 降落口 as the pod's base; #89) -----------------------------------
#
# The pod is two blocks (half=lower|upper, facing turns it): each half's model stays inside its own block, so each is lit
# and culled where it stands. Shapes as ark built them (#89, #94):
#   lower: ring (1,0,1)-(15,1,15), hull (2,1,2)-(14,16,14), porthole (5,9,1.5)-(11,15,2) on the front (north)
#   upper: hull (2,0,2)-(14,2,14), shoulder (3,2,3)-(13,8,13), nose (5,8,5)-(11,11,11), beacon (7,11,7)-(9,13,9)
# Textures, all 16x16 under apoc_ark:block/landing_pod/:
#   ring    the landing ring: its rim (row 0, sides) and top (1..14), landing lights in the rim
#   hull    the lower hull's sides (columns 2-13, rows 1-15: row r is the band from y 16-r down)
#   upper   the upper half's sides: hull (rows 0-1), shoulder (rows 2-7), nose (rows 8-10)
#   cap     every face that looks up: the hull's rim (2..13), the shoulder's plates (3..12), the nose (5..10)
#   window  the porthole (5..10) and the beacon's glass (0..1)
# The base under it is the A hatch, a full cube: apoc_ark:block/landing_pod_base_{top,side,bottom}.

POD = 'apoc_ark:block/landing_pod/'


def _shell_shade(x: int, lo: int, hi: int) -> int:
    """How lit a column of a round-looking face is: brightest across the middle, darker towards both corners."""
    edge = min(x - lo, hi - x)
    return 4 if edge >= 3 else 3 if edge >= 1 else 2


def pod_textures() -> dict[str, Canvas]:
    shell, rib, glass, base = P.CALCITE, P.COPPER, P.AMETHYST, P.IRON

    ring = Canvas(16, 16)
    metal(ring, base, 0, 0, 15, 15, 'pod-ring', base=2)
    for x in range(16):
        ring.put(x, 0, rib[4] if x % 4 else rib[3])
    for x in (3, 8, 12):
        ring.put(x, 0, glass[6])                                   # landing lights in the rim
    for i in range(1, 15):
        for x, y in ((i, 1), (i, 14), (1, i), (14, i)):
            ring.put(x, y, rib[3])                                 # the ledge round the hull's foot
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):
        ring.put(x, y, glass[5])

    hull = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            i = _shell_shade(x, 2, 13)
            if y >= 14:
                i -= 1                                             # the skirt, nearest the ground
            if h01('pod-hull', x, y) < 0.05:
                i -= 1
            hull.put(x, y, shell[i])
    for y in range(16):
        hull.put(2, y, rib[5])
        hull.put(3, y, rib[3])
        hull.put(12, y, rib[4])
        hull.put(13, y, rib[2])
    for x in range(2, 14):
        hull.put(x, 2, rib[4])                                     # the band under the shoulder
        hull.put(x, 3, rib[2])
        hull.put(x, 15, rib[1])                                    # where the hull meets the ring
    for y in (6, 11):
        rivet(hull, rib, 4, y)
        rivet(hull, rib, 10, y)
    for y in range(4, 14):                                         # the door's seams
        hull.put(5, y, mix(hull.get(5, y), shell[1], 0.7))
        hull.put(10, y, mix(hull.get(10, y), shell[1], 0.7))
    for x in (7, 8):                                               # the door's handle
        hull.put(x, 9, P.IRON[5])
        hull.put(x, 10, P.IRON[2])

    upper = Canvas(16, 16)
    for x in range(16):
        # The hull's top two rows, under a copper rim where the shoulder starts.
        upper.put(x, 0, rib[5] if 3 < x < 12 else rib[4])
        upper.put(x, 1, shell[_shell_shade(x, 2, 13) + 1])
    for x in (2, 3, 12, 13):
        upper.put(x, 1, rib[5] if x in (2, 3) else rib[3])
    for y in range(2, 8):                                          # the shoulder
        for x in range(16):
            upper.put(x, y, shell[_shell_shade(x, 3, 12) + (1 if y < 4 else 0)])
        for x in (3, 6, 9, 12):
            upper.put(x, y, rib[3] if y < 5 else rib[2])
    for x in range(16):
        upper.put(x, 2, rib[4])
        upper.put(x, 7, rib[1])
    for x in range(16):                                            # the nose, with its lamp band
        upper.put(x, 8, rib[5])
        upper.put(x, 9, glass[5] if x % 2 else glass[3])
        upper.put(x, 10, rib[2])

    cap = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            cap.put(x, y, shell[5] if x + y < 15 else shell[4])
    for i in range(2, 14):
        for x, y in ((i, 2), (i, 13), (2, i), (13, i)):
            cap.put(x, y, rib[4] if x + y < 15 else rib[3])        # the hull's rim
    for i in range(3, 13):
        for x, y in ((7, i), (8, i), (i, 7), (i, 8)):
            if not (5 <= x <= 10 and 5 <= y <= 10):
                cap.put(x, y, rib[2])                              # seams between the shoulder's plates
    for i in range(5, 11):
        for x, y in ((i, 5), (i, 10), (5, i), (10, i)):
            cap.put(x, y, rib[5] if x + y < 15 else rib[3])        # the nose's rim
    for x, y in ((6, 6), (9, 6), (6, 9), (9, 9)):
        cap.put(x, y, rib[2])

    return {'ring': ring, 'hull': hull, 'upper': upper, 'cap': cap, 'window': window_texture(rib, glass)}


def _box(f, t, faces):
    return {'from': f, 'to': t, 'faces': faces}


def _sides(tex, uv, up=None):
    d = {k: {'texture': '#' + tex, 'uv': uv} for k in ('north', 'south', 'east', 'west')}
    if up:
        d['up'] = {'texture': '#' + up[0], 'uv': up[1]}
    return d


def pod_models() -> dict[str, dict]:
    """The two halves' block models, front (north) unturned."""
    tex = {n: POD + n for n in ('ring', 'hull', 'upper', 'cap', 'window')}
    lower = {'parent': 'minecraft:block/block', 'textures': {'particle': POD + 'hull', **tex}, 'elements': [
        _box([1, 0, 1], [15, 1, 15], {**_sides('ring', [1, 0, 15, 1], up=('ring', [1, 1, 15, 15])),
                                      'down': {'texture': '#ring', 'uv': [1, 1, 15, 15], 'cullface': 'down'}}),
        _box([2, 1, 2], [14, 16, 14], _sides('hull', [2, 1, 14, 16])),
        _box([5, 9, 1.5], [11, 15, 2], {
            'north': {'texture': '#window', 'uv': [5, 5, 11, 11]},
            'east': {'texture': '#window', 'uv': [5, 5, 6, 11]},
            'west': {'texture': '#window', 'uv': [10, 5, 11, 11]},
            'up': {'texture': '#window', 'uv': [5, 5, 11, 6]},
            'down': {'texture': '#window', 'uv': [5, 10, 11, 11]},
        }),
    ]}
    upper = {'parent': 'minecraft:block/block', 'textures': {'particle': POD + 'hull', **tex}, 'elements': [
        _box([2, 0, 2], [14, 2, 14], _sides('upper', [2, 0, 14, 2], up=('cap', [2, 2, 14, 14]))),
        _box([3, 2, 3], [13, 8, 13], _sides('upper', [3, 2, 13, 8], up=('cap', [3, 3, 13, 13]))),
        _box([5, 8, 5], [11, 11, 11], _sides('upper', [5, 8, 11, 11], up=('cap', [5, 5, 11, 11]))),
        _box([7, 11, 7], [9, 13, 9], _sides('window', [0, 0, 2, 2], up=('window', [0, 0, 2, 2]))),
    ]}
    return {'landing_pod_lower': lower, 'landing_pod_upper': upper}


def pod_icon() -> Canvas:
    """The pod as an item: the capsule from the front, standing on its ring."""
    shell, rib, glass = P.CALCITE, P.COPPER, P.AMETHYST
    c = Canvas(16, 16)
    rows = [(0, 7, 8), (1, 7, 8), (2, 6, 9), (3, 6, 9), (4, 5, 10), (5, 5, 10), (6, 5, 10)]
    rows += [(y, 4, 11) for y in range(7, 14)] + [(14, 3, 12)]
    for y, x0, x1 in rows:
        for x in range(x0, x1 + 1):
            i = _shell_shade(x, x0, x1)
            c.put(x, y, shell[min(6, i + 1)])
        c.put(x0, y, rib[5] if y >= 7 else shell[3])
        c.put(x1, y, rib[2] if y >= 7 else shell[2])
    for x in range(7, 9):
        c.put(x, 0, glass[6])
        c.put(x, 1, glass[4])
    for x in range(6, 10):
        c.put(x, 3, glass[5] if x % 2 else glass[3])               # the nose's lamp band
    for x in range(5, 11):
        c.put(x, 4, rib[4])
    for x in range(4, 12):
        c.put(x, 7, rib[4])                                        # the band under the shoulder
    for x in range(3, 13):
        c.put(x, 14, rib[3] if x % 4 else glass[6])                # the ring and its lights
    for y in range(9, 12):                                         # the porthole
        for x in range(6, 10):
            frame = x in (6, 9) or y in (9, 11)
            c.put(x, y, rib[5] if frame and (x == 6 or y == 9) else rib[2] if frame else glass[3])
    c.put(7, 10, glass[6])
    from .icons import ink_outline
    ink_outline(c)
    return c


def stand_icon() -> Canvas:
    """The landing pod's block as an item: the capsule on its base."""
    from .icons import art
    w, c, v, t = P.CALCITE, P.COPPER, P.AMETHYST, P.TUFF
    return art("""
.......v........
......wWw.......
.....cCCCc......
.....wWWwx......
....cCCCCCc.....
....cWWwwxc.....
....cWvVvxc.....
....cWvvvxc.....
....cWwwwxc.....
...CCCCCCCCC....
..cccccccccccc..
..WcWcWcWcWcWc..
..tttttttttttu..
..ttuvVvttuttu..
..ttuvvvttuttu..
..uuuuuuuuuuuu..
""", {'w': w[4], 'W': w[6], 'x': w[3], 'c': c[3], 'C': c[5], 'v': v[4], 'V': v[6], 't': t[3], 'u': t[1]})


def beacon_icon() -> Canvas:
    """The ark's beacon: a white-copper box, an arrow up on its navy face, an amethyst between two horns."""
    from .ferry import AMBER, WHITE_COPPER as m
    from .icons import art
    from .merchants import BRASS, MARINE
    c, v = P.COPPER, P.AMETHYST
    return art("""
................
.......VV.......
......VVvu......
...b..Vvvu..b...
...b..Vvvu..b...
...bb.vvuu.bb...
....MMMMMMMm....
...MMmmmmmmmn...
...MNNNNNNNNn...
...MNNNaaNNNn...
...MNNaAAaNNn...
...MNaaNNaaNn...
...MNNNNNNNNn...
...CCCCCCCccd...
....ccccccdd....
................
""", {'V': v[7], 'v': v[5], 'u': v[4], 'b': BRASS[4], 'm': m[4], 'M': m[6], 'n': m[2], 'N': MARINE[3], 'a': AMBER[3], 'A': AMBER[5],
      'C': c[5], 'c': c[4], 'd': c[3]})


def export(root) -> list:
    """apoc-ark's landing pod (B) and its base (A): the pod's two half models, its textures; the base's three textures (its
    cube_bottom_top model names them); the icons of the pod, of its block, and of the ark's beacon."""
    import json
    from .export import assets, model_json
    from .icons import write_items
    a = assets(root, 'ark', 'apoc_ark')
    out = [c.save(a / 'textures/block/landing_pod' / f'{n}.png') for n, c in pod_textures().items()]
    for name, m in pod_models().items():
        path = a / 'models/block' / f'{name}.json'
        path.write_text(model_json(m), encoding='utf-8')
        out.append(path)
    _, base = hatch()
    out += [c.save(a / 'textures/block' / f'landing_pod_base_{n}.png') for n, c in base.items()]
    base_model = {'parent': 'minecraft:block/cube_bottom_top',
                  'textures': {n: f'apoc_ark:block/landing_pod_base_{n}' for n in ('top', 'side', 'bottom')}}
    for path, m in ((a / 'models/block/landing_pod_base.json', base_model),
                    (a / 'models/item/landing_pod.json',
                     {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'apoc_ark:item/landing_pod'}})):
        path.write_text(json.dumps(m, indent=2) + chr(10), encoding='utf-8')
        out.append(path)
    return out + write_items(a, (('drop_pod', pod_icon), ('landing_pod', stand_icon), ('ark_beacon', beacon_icon)))
