"""apoc-facility's Ark-style twin anti-aircraft ball turret (方舟双联防空球形炮台): upright deck mount and underslung
belly mount.

Modeled in 3x3x3 centered local block space [-16, +32] around the core block at (8, 8, 8) using the Ark's visual
language: ivory shells, a champagne laurel and jade lozenge, with a glazed observation dome.
"""
from __future__ import annotations

import json
import math

from .arkkit import CHAMPAGNE, GRAPHITE, IVORY, STONE, bevelled, ivory, stone
from .arkstyle import JADE
from .blockmodel import Block, Painter, Tx
from .px import Canvas, Colour

BLK = 'apoc_facility:block/'


def armored_glass(tx: Tx) -> Colour:
    """Translucent cyan-tinted armored canopy glass with crisp beveled frame and subtle sheen."""
    if tx.edge == 0:
        return (202, 239, 227, 185)
    sheen = (tx.i + tx.j) % 9 == 0 or tx.i - tx.j in (1, 2) and tx.w >= 6 and tx.h >= 6
    return (209, 246, 242, 148) if sheen else (105, 186, 182, 107)


def gilding(t: Tx) -> Colour:
    return CHAMPAGNE[4 + bevelled(t)]


def gunmetal(base: int) -> Painter:
    return lambda t: GRAPHITE[base + bevelled(t)]


def jacket(t: Tx) -> Colour:
    if t.face not in ('north', 'south') and int(t.z + 32) % 3 == 1 and t.edge:
        return GRAPHITE[1]
    return STONE[4 + bevelled(t)]


def shell(centre: float, inverted: bool = False, base: bool = False) -> Painter:
    """Carry the inlay around the corners in world coordinates. The belly mount reflects the leaves."""
    def paint(t: Tx) -> Colour:
        if t.face in ('up', 'down'):
            return STONE[4] if t.edge == 0 else IVORY[5]
        u = abs(int(t.x if t.face in ('north', 'south') else t.z) - 8)
        v = math.floor((centre - t.y) if inverted else (t.y - centre))
        if base:
            if v == 0:
                return CHAMPAGNE[4 + (u % 7 == 1)]
            return STONE[3 if v < 0 else 5]
        # Four-point inset, branches and paired leaves, surrounded by uninterrupted pale stone.
        if u + abs(v) <= 3:
            return CHAMPAGNE[5] if u + abs(v) == 3 else JADE[5 - u - abs(v)]
        if v == 0 or (4 <= u <= 10 and v == u - 4) or (u, v) in (
                (4, 2), (5, 3), (6, 4), (6, 5), (8, 2), (9, 3), (10, 3), (11, 4)):
            return CHAMPAGNE[4 + (u % 5 == 1)]
        if v == -1:
            return STONE[3]
        if u == 13 or t.edge == 0:
            return STONE[4]
        return (STONE if v < 0 else IVORY)[5 + (u == 12)]
    return paint


def upright_base() -> Block:
    b = Block(BLK + 'ark_aa_turret_base')
    b.sheet('deck', frames=1)
    b.sheet('ring', frames=1)

    hull = shell(-13, base=True)
    frame = ivory(5)
    plate = stone(4)

    # Walkable inner deck floor + rear entry apron (2px thick: Y = -16..-14)
    b.box((-10, -16, -10), (26, -14, 26), {'up': plate, 'down': gunmetal(2), 'all': frame}, sheet='deck')
    b.box((0, -16, 26), (16, -14, 32), {'up': plate, 'down': gunmetal(2), 'all': frame}, sheet='deck')

    # Heavy octagonal mounting skirt (Y = -14..-10), open across the rear doorway apron (X = 0..16, Z = 26..30)
    b.box((-13, -14, -14), (29, -10, -10), hull, sheet='ring')
    b.box((-13, -14, 26), (0, -10, 30), hull, sheet='ring')
    b.box((16, -14, 26), (29, -10, 30), hull, sheet='ring')
    b.box((-14, -14, -10), (-10, -10, 26), hull, sheet='ring')
    b.box((26, -14, -10), (30, -10, 26), hull, sheet='ring')

    # Angled corner gussets connecting cardinal walls
    for x0, x1, z0, z1 in (
        (-13.5, -9.5, -13.5, -9.5),
        (25.5, 29.5, -13.5, -9.5),
        (-13.5, -9.5, 25.5, 29.5),
        (25.5, 29.5, 25.5, 29.5),
    ):
        b.box((x0, -14.5, z0), (x1, -9.5, z1), frame, sheet='ring')
        b.box((x0 + 1, -15.5, z0 + 1), (x1 - 1, -14.5, z1 - 1), gilding, sheet='ring')

    # Turret race ring gear teeth around center floor
    for x in (-6, 0, 6, 12, 18):
        b.box((x, -14, -9), (x + 2, -13.2, -7), gilding, sheet='deck')
        b.box((x, -14, 23), (x + 2, -13.2, 25), gilding, sheet='deck')
    return b


def underslung_base() -> Block:
    b = Block(BLK + 'ark_aa_turret_underslung_base')
    b.sheet('collar', frames=1)
    b.sheet('trim', frames=1)

    hull = shell(29, True, base=True)
    frame = ivory(5)

    # Top hull-mounting flange (Y = 27..32) around the open central 16x16 hatch (X=0..16, Z=0..16)
    b.box((-13, 27, -13), (29, 32, 0), hull, sheet='collar')
    b.box((-13, 27, 16), (29, 32, 29), hull, sheet='collar')
    b.box((-13, 27, 0), (0, 32, 16), hull, sheet='collar')
    b.box((16, 27, 0), (29, 32, 16), hull, sheet='collar')

    # Reinforced ivory hatch coaming & gold ladder rungs down the north inner face
    b.box((0, 26, 0), (16, 27.5, 2), frame, sheet='trim')
    b.box((0, 26, 14), (16, 27.5, 16), frame, sheet='trim')
    b.box((0, 26, 2), (2, 27.5, 14), frame, sheet='trim')
    b.box((14, 26, 2), (16, 27.5, 14), frame, sheet='trim')

    for y in (19, 22.7, 27, 30.5):      # the second clear of the ball's neck ring, whose underside is at 23
        b.box((4, y, 0.4), (12, y + 1.0, 1.8), gilding, sheet='trim')
    return b


def _interior_chair(b: Block, floor_y: float, sheet: str) -> None:
    """Mounts the gunner's swivel seat and reflex mana sight inside the sphere."""
    seat = lambda t: JADE[1 + bevelled(t)]
    rib = ivory(5)
    gold = gilding
    # Pedestal & seat pan
    b.box((5.5, floor_y, 6.5), (10.5, floor_y + 3.0, 11.5), gunmetal(3), sheet=sheet)
    b.box((3.0, floor_y + 3.0, 4.5), (13.0, floor_y + 5.0, 13.5), seat, sheet=sheet)
    # Cushioned backrest & headrest
    b.box((3.5, floor_y + 5.0, 11.5), (12.5, floor_y + 16.0, 13.8), seat, sheet=sheet)
    b.box((5.0, floor_y + 16.0, 11.8), (11.0, floor_y + 19.5, 13.8), rib, sheet=sheet)
    # Twin armrests & handwheels
    b.box((2.2, floor_y + 6.5, 5.5), (3.4, floor_y + 8.0, 12.0), gold, sheet=sheet)
    b.box((12.6, floor_y + 6.5, 5.5), (13.8, floor_y + 8.0, 12.0), gold, sheet=sheet)
    # Glowing mana reflector sight ring post forward of the gunner
    b.box((7.3, floor_y + 12.0, 0.5), (8.7, floor_y + 15.5, 1.8), gold, sheet=sheet)
    b.box((6.5, floor_y + 15.5, 0.6), (9.5, floor_y + 18.0, 1.4), lambda t: JADE[5], lit=True, sheet=sheet)


def upright_ball() -> Block:
    b = Block(BLK + 'ark_aa_turret_ball')
    b.sheet('armor', frames=1)
    b.sheet('ribs', frames=1)
    b.sheet('cabin', frames=1)
    b.sheet('glass', layer='minecraft:translucent')

    hull = shell(-3)
    rib = ivory(5)
    gold = gilding

    # Lower armored hemisphere (left, right, front glacis, rear doorway pilasters)
    b.box((-12, -10, -8), (-8, 5, 22), hull, sheet='armor')
    b.box((24, -10, -8), (28, 5, 22), hull, sheet='armor')
    b.box((-8, -10, -12), (24, 3, -8), hull, sheet='armor')
    # Angled corner belly armor plates (offset half-texel so no coplanar z-fighting with cardinal slabs)
    for x0, x1, z0, z1 in (
        (-11.5, -7.5, -11.5, -7.5),
        (23.5, 27.5, -11.5, -7.5),
        (-11.5, -7.5, 21.5, 25.5),
        (23.5, 27.5, 21.5, 25.5),
    ):
        b.box((x0, -10.5, z0), (x1, 12.5, z1), hull, sheet='armor')

    # Rear left/right pilasters & upper arch lintel around the walk-in 16px doorway (X = 0..16 open)
    b.box((-8, -10, 22), (0, 18, 25.0), hull, sheet='armor')
    b.box((16, -10, 22), (24, 18, 25.0), hull, sheet='armor')
    b.box((-8.5, 18, 15.5), (24.5, 24.2, 24.5), rib, sheet='ribs')

    # Side trunnion cheeks supporting the elevating barrels (Y = 5..14)
    b.box((-11, 5.2, 2), (-8, 14, 14), rib, sheet='ribs')
    b.box((24, 5.2, 2), (27, 14, 14), rib, sheet='ribs')
    b.box((-12.2, 6, 5), (-11, 10, 11), gold, sheet='ribs')
    b.box((27, 6, 5), (28.2, 10, 11), gold, sheet='ribs')

    # Ivory structural canopy ribs (upper sphere arch from Y = 14..27)
    b.box((-9, 14, -9), (-7.2, 23, 18), rib, sheet='ribs')
    b.box((23.2, 14, -9), (25, 23, 18), rib, sheet='ribs')
    b.box((-8, 23, -8), (24, 26, -5.5), rib, sheet='ribs')
    b.box((-7, 25, -5.5), (-4.5, 27, 18), rib, sheet='ribs')
    b.box((20.5, 25, -5.5), (23, 27, 18), rib, sheet='ribs')
    b.box((-4.5, 24.8, 15.8), (20.5, 26.8, 18.2), rib, sheet='ribs')
    # Central brow framing bar above the wide front gun viewport, standing out of the glass on both sides
    b.box((-7.2, 16.5, -10.8), (23.2, 18.2, -8.9), gold, sheet='ribs')

    # Translucent cyan armored glass dome panes
    b.box((-7, 12.5, -10.2), (23, 23.0, -9.2), armored_glass, sheet='glass')
    b.box((-10.5, 6, -7.2), (-9.5, 22, 16), armored_glass, sheet='glass')
    b.box((25.5, 6, -7.2), (26.5, 22, 16), armored_glass, sheet='glass')
    b.box((-4.5, 25.4, -5.5), (20.5, 26.6, 15.5), armored_glass, sheet='glass')

    _interior_chair(b, -13.8, sheet='cabin')
    return b


def underslung_ball() -> Block:
    b = Block(BLK + 'ark_aa_turret_underslung_ball')
    b.sheet('armor', frames=1)
    b.sheet('ribs', frames=1)
    b.sheet('cabin', frames=1)
    b.sheet('glass', layer='minecraft:translucent')

    hull = shell(15, True)
    rib = ivory(5)
    gold = gilding

    # Upper ivory collar/hemisphere (Y = 7..25) around open top hatch (X=1..15, Z=1..15)
    b.box((-11, 6.75, -11), (27, 23, 0), hull, sheet='armor')    # between the undersides of the barrels and their jackets
    b.box((-11, 7, 16), (27, 23, 27), hull, sheet='armor')
    b.box((-11, 7, 0), (-1, 23, 16), hull, sheet='armor')
    b.box((17, 7, 0), (27, 23, 16), hull, sheet='armor')
    # Rear lower belly armor shell (closed behind the gunner)
    b.box((-9, -11, 18), (25, 7, 25), hull, sheet='armor')

    # Upper neck ring + trunnion cheek armor + ventral protective skids
    b.box((-2, 23, -2), (18, 25.5, 0), rib, sheet='ribs')
    b.box((-2, 23, 16), (18, 25.5, 18), rib, sheet='ribs')
    b.box((-2, 23, 0), (0, 25.5, 16), rib, sheet='ribs')
    b.box((16, 23, 0), (18, 25.5, 16), rib, sheet='ribs')

    b.box((-12, 2, 2), (-9, 10, 14), rib, sheet='ribs')
    b.box((25, 2, 2), (28, 10, 14), rib, sheet='ribs')
    b.box((-13.2, 6, 5), (-12, 10, 11), gold, sheet='ribs')
    b.box((28, 6, 5), (29.2, 10, 11), gold, sheet='ribs')

    # Ventral structural glass ribs & armored keel runners (Y = -14..-11)
    b.box((-9, -13.5, -9), (-7.2, -11.5, 20), rib, sheet='ribs')
    b.box((23.2, -13.5, -9), (25, -11.5, 20), rib, sheet='ribs')
    b.box((-9, -13.5, -11), (25, -11.5, -9), rib, sheet='ribs')
    b.box((-9.2, -11.8, -11.5), (-7.2, 7, -9.5), gold, sheet='ribs')
    b.box((23.2, -11.8, -11.5), (25.2, 7, -9.5), gold, sheet='ribs')

    # Panoramic lower armored-glass dome & bottom observation floor (so gunner sees below the Ark)
    b.box((-7.2, -13.2, -9), (23.2, -12.0, 18), armored_glass, sheet='glass')
    b.box((-8.5, -11.5, -11), (24.5, 3.0, -10), armored_glass, sheet='glass')
    b.box((-11.2, -11.5, -8.5), (-10.2, 6.5, 17.5), armored_glass, sheet='glass')
    b.box((26.2, -11.5, -8.5), (27.2, 6.5, 17.5), armored_glass, sheet='glass')

    _interior_chair(b, -11.8, sheet='cabin')
    return b


def trunnion() -> Block:
    b = Block(BLK + 'ark_aa_turret_trunnion')
    b.sheet('cradle', frames=1)
    rib = ivory(5)
    gold = gilding
    steel_dark = gunmetal(2)

    # Transverse elevation axle passing through the sphere pivot (Y=8, Z=8)
    b.box((-8, 6.8, 6.8), (24, 9.2, 9.2), steel_dark, sheet='cradle')
    b.box((-6, 6.2, 6.2), (-0.8, 9.8, 9.8), gold, sheet='cradle')
    b.box((16.8, 6.2, 6.2), (22, 9.8, 9.8), gold, sheet='cradle')

    # Left and right armored gun cradles (centered on X = -3 and X = +19)
    for cx in (-3.0, 19.0):
        b.box((cx - 2.6, 5.2, 1.5), (cx + 2.6, 10.8, 14.5), rib, sheet='cradle')
        b.box((cx - 1.7, 10.8, 4.0), (cx + 1.7, 12.2, 12.5), steel_dark, sheet='cradle')     # clear of the ball's armour, 2 off
        b.box((cx - 1.2, 12.2, 6.0), (cx + 1.2, 13.0, 11.5), lambda t: JADE[4 + min(t.edge, 2)], lit=True, sheet='cradle')
    return b


def barrel(left: bool) -> Block:
    tag = 'l' if left else 'r'
    cx = -3.0 if left else 19.0
    b = Block(BLK + 'ark_aa_turret_barrel_' + tag)
    b.sheet('barrel', frames=1)

    # Recoil slide & heavy breech block (Z = 3..12)
    b.box((cx - 1.6, 6.4, 3.0), (cx + 1.6, 9.6, 12.0), stone(4), sheet='barrel')
    b.box((cx - 1.9, 6.1, 2.2), (cx + 1.9, 9.9, 3.4), gilding, sheet='barrel')
    # Perforated stone-grey cooling jacket (Z = -6..2.2)
    b.box((cx - 1.5, 6.5, -6.0), (cx + 1.5, 9.5, 2.2), jacket, sheet='barrel')
    b.box((cx - 1.8, 6.2, -6.8), (cx + 1.8, 9.8, -5.8), gilding, sheet='barrel')
    # Heavy blued gunmetal barrel tube (Z = -13.8..-6.8)
    b.box((cx - 1.0, 7.0, -13.8), (cx + 1.0, 9.0, -6.8), gunmetal(2), sheet='barrel')
    # Flared conical AA flash hider / muzzle brake (Z = -16..-13.8)
    b.box((cx - 1.5, 6.5, -16.0), (cx + 1.5, 9.5, -13.8), gunmetal(4), sheet='barrel')
    return b


def particle_stub() -> Block:
    b = Block(BLK + 'ark_aa_turret_particle')
    b.box((0, 0, 0), (16, 16, 16), shell(8))
    return b


def _composite_item(parts: list[str], view: dict) -> str:
    from .export import model_json
    return model_json({
        'parent': 'minecraft:block/block',
        'loader': 'neoforge:composite',
        'textures': {'particle': BLK + 'ark_aa_turret_particle'},
        'children': {p: {'parent': BLK + p} for p in parts},
        'display': view,
    })


def vapour_trail() -> Canvas:
    """The white trail a round leaves (particle/vapour_trail): the game draws it as a ribbon along the round's way with
    its width across x, so all there is to it is how it thins out from the middle to nothing at the edges."""
    c = Canvas(32, 8)
    for x in range(32):
        d = (x + 0.5 - 16) / 16
        alpha = round(255 * max(0.0, 1 - d * d) ** 2.4)
        for y in range(8):
            c.put(x, y, (255, 255, 255, alpha))
    return c


def export(root) -> list:
    from .export import assets
    a = assets(root, 'facility', 'apoc_facility')
    out = [vapour_trail().save(a / 'textures' / 'particle' / 'vapour_trail.png')]

    u_base = upright_base()
    h_base = underslung_base()
    u_ball = upright_ball()
    h_ball = underslung_ball()
    trun = trunnion()
    br_l = barrel(True)
    br_r = barrel(False)
    part = particle_stub()

    models = {
        'ark_aa_turret_base': u_base,
        'ark_aa_turret_underslung_base': h_base,
        'ark_aa_turret_ball': u_ball,
        'ark_aa_turret_underslung_ball': h_ball,
        'ark_aa_turret_trunnion': trun,
        'ark_aa_turret_barrel_l': br_l,
        'ark_aa_turret_barrel_r': br_r,
        'ark_aa_turret_particle': part,
    }
    for name, blk in models.items():
        out.extend(blk.write(a, name))

    # Blockstates point to the particle stub; rendering is handled dynamically by BallTurretRenderer
    bs_obj = {'variants': {'': {'model': BLK + 'ark_aa_turret_particle'}}}
    bs_text = json.dumps(bs_obj, indent=2) + '\n'
    for bs in ('ark_aa_turret', 'ark_aa_turret_underslung', 'ark_aa_turret_part'):
        p = a / 'blockstates' / f'{bs}.json'
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(bs_text, encoding='utf-8')
        out.append(p)

    # Composite item models scaled nicely to fit GUI slots / hands
    whole_u = Block(BLK + 'ark_aa_turret_item')
    whole_u.elements = u_base.elements + u_ball.elements + trun.elements + br_l.elements + br_r.elements
    whole_u.parts = {**u_base.parts, **u_ball.parts, **trun.parts, **br_l.parts, **br_r.parts}

    whole_h = Block(BLK + 'ark_aa_turret_underslung_item')
    whole_h.elements = h_base.elements + h_ball.elements + trun.elements + br_l.elements + br_r.elements
    whole_h.parts = {**h_base.parts, **h_ball.parts, **trun.parts, **br_l.parts, **br_r.parts}

    for item_name, parts, whole in (
        ('ark_aa_turret',
         ['ark_aa_turret_base', 'ark_aa_turret_ball', 'ark_aa_turret_trunnion', 'ark_aa_turret_barrel_l', 'ark_aa_turret_barrel_r'],
         whole_u),
        ('ark_aa_turret_underslung',
         ['ark_aa_turret_underslung_base', 'ark_aa_turret_underslung_ball', 'ark_aa_turret_trunnion', 'ark_aa_turret_barrel_l', 'ark_aa_turret_barrel_r'],
         whole_h),
    ):
        p = a / 'models/item' / f'{item_name}.json'
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(_composite_item(parts, whole.view()), encoding='utf-8')
        out.append(p)

    return out
