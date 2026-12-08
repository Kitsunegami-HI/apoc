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
