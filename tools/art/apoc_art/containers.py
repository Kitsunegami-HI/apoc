"""apoc-raid's loot container looks (decision 35; #86, sizes in raid's table on #83): every look a block model facing
north (front to -z) that the blockstate turns by facing, with its own textures under
``apoc_raid:block/container/<look>/``.

  crate         A 铜箍木箱 (loot.py; its textures stay at block/loot_container/)
  locker        B 铁皮储物柜 (loot.py's steel textures on the crate's shape)
  supply        C 方舟补给箱 (loot.py's calcite textures on the crate's shape)
  file_cabinet  an office filing cabinet, enamel gone grey, the middle drawer pulled out on its papers
  weapon_crate  an olive-drab military crate with stencils and two latches
  safe          a squat iron safe: a door proud of the body, a copper dial and a handle
  wreckage      a heap of scrap: rubble, a crushed sheet-metal box, a copper pipe, a plank
  suitcase      a leather suitcase lying flat, handle to the front
  sack          a burlap sack tied at the neck
  ammo_box      an olive ammunition can with a hinged lid
  first_aid     a white first-aid cabinet on the wall (its back to the wall, south), a red band, no cross
  egg_sac       a leathery sac in a wild nest, its mouth shut, in the nest's own colours (nest.py)
  large_crate   a 2x2 cargo crate, one block high: four parts, each drawing only its own block (#86 §3), so each is
                lit where it stands

Every looted thing keeps one amethyst "searchable" mark where it fits (the seal, the dial, the tag), as the samples did.
Small looks stay inside raid's collision boxes; the full-block ones fill their block (the crate-shaped ones let the lid
stand half a texel proud, as the crate does).
"""
from __future__ import annotations

import math
from pathlib import Path

from . import loot, nest
from . import palette as P
from .blocks import bevel, metal, planks, rivet, weather
from .palette import ramp
from .px import Canvas, h01, mix

ENAMEL = ramp('enamel', '#2e2f2b', '#45463f', '#5f6056', '#7a7b6f', '#94958a', '#adaea2', '#c5c6ba')
PAPER = ramp('paper', '#7d7a6c', '#9a9684', '#b5b19c', '#cdc9b2', '#e0dcc6')
PINE = ramp('pine', '#2c1f14', '#45301f', '#614530', '#7e5c3f', '#9a7550', '#b38f66', '#c9a87e')
BRASS = ramp('brass', '#2f2410', '#4d3b18', '#6e5622', '#93752f', '#b5953f', '#d2b45a', '#e8d07e')
STENCIL = P.CALCITE[4]
RED = ramp('cab_red', '#4e1714', '#7a241e', '#a3352b', '#c75544', '#e28370')

TEX = 'apoc_raid:block/container/'

# --- Model helpers ------------------------------------------------------------------------------------------------------


def face(tex: str, uv, cull: str | None = None) -> dict:
    f = {'uv': list(uv), 'texture': '#' + tex}
    if cull:
        f['cullface'] = cull
    return f


def el(f, t, faces: dict, rotation: dict | None = None) -> dict:
    e = {'from': list(f), 'to': list(t), 'faces': faces}
    if rotation:
        e['rotation'] = rotation
    return e


def model(look: str, names, elements: list, particle: str | None = None) -> dict:
    tex = {n: TEX + f'{look}/{n}' for n in names}
    return {'parent': 'minecraft:block/block', 'textures': {'particle': tex[particle or names[0]], **tex},
            'elements': elements}


def cube_faces(front: str, side: str, top: str, bottom: str, uv=(0, 0, 16, 16), cull=True) -> dict:
    """The six faces of a full-block element, each culled against its neighbour."""
    c = (lambda d: d) if cull else (lambda d: None)
    return {'north': face(front, uv, c('north')), 'south': face(side, uv, c('south')), 'east': face(side, uv, c('east')),
            'west': face(side, uv, c('west')), 'up': face(top, uv, c('up')), 'down': face(bottom, uv, c('down'))}


# --- B, C: the crate's shape with the samples' other materials --------------------------------------------------------


def crate_shaped(look: str, version: str):
    tex = loot.textures(version)
    return loot.model({n: TEX + f'{look}/{n}' for n in tex}), tex


# --- file_cabinet ----------------------------------------------------------------------------------------------------


def file_cabinet():
    e = ENAMEL
    side = Canvas(16, 16)
    metal(side, e, 0, 0, 15, 15, 'cab-side', base=3)
    bevel(side, e, 0, 0, 15, 15, 5, 1)
    for y in (4, 11):
        rivet(side, e, 13, y)
    weather(side, 1, 1, 14, 14, P.RUST[3], 0.14, 'cab-rust', from_top=False)

    top = Canvas(16, 16)
    metal(top, e, 0, 0, 15, 15, 'cab-top', base=4)
    bevel(top, e, 0, 0, 15, 15, 6, 2)
    for x, y in ((5, 6), (6, 5), (7, 5), (8, 5), (9, 6), (10, 7), (10, 8), (9, 9), (8, 10), (7, 10), (6, 10), (5, 9),
                 (4, 8), (4, 7)):
        top.put(x, y, mix(top.get(x, y), P.WOOD[2], 0.45))          # a ring where a mug stood

    front = Canvas(16, 16)
    metal(front, e, 0, 0, 15, 15, 'cab-front', base=2)
    for y0 in (1, 6, 11):                                            # three drawers, 4 rows each
        for y in range(y0, y0 + 4):
            for x in range(1, 15):
                front.put(x, y, e[4] if y == y0 else e[3])
        bevel(front, e, 1, y0, 14, y0 + 3, 5, 1)
        for x in range(6, 10):                                       # label holder, then the pull
            front.put(x, y0 + 1, PAPER[3] if x in (7, 8) else P.IRON[4])
            front.put(x, y0 + 2, P.IRON[1])
        front.put(6, y0 + 2, P.IRON[5])
    front.put(8, 2, P.AMETHYST[5])                                   # the searchable mark: a tab on the top label
    weather(front, 1, 1, 14, 14, P.GRIME[2], 0.12, 'cab-front-grime', from_top=False)

    inner = Canvas(16, 16)                                           # the open drawer's top: files standing in it
    for y in range(16):
        for x in range(16):
            inner.put(x, y, P.IRON[1])
    for x in range(2, 14):
        tone = PAPER[3] if x % 3 else PAPER[1]
        if x in (5, 10):
            tone = P.AMETHYST[3] if x == 5 else P.COPPER[4]          # folders' tabs
        for y in range(0, 2):
            inner.put(x, y, tone)

    els = [
        el((0, 0, 0), (16, 16, 16), cube_faces('front', 'side', 'top', 'side')),
        # The middle drawer pulled out two texels, files showing in it.
        el((1, 6, -2), (15, 10, 0), {
            'north': face('front', (1, 6, 15, 10)),
            'east': face('front', (1, 6, 3, 10)), 'west': face('front', (13, 6, 15, 10)),
            'up': face('inner', (1, 0, 15, 2)), 'down': face('side', (1, 0, 15, 2)),
        }),
    ]
    tex = {'front': front, 'side': side, 'top': top, 'inner': inner}
    return model('file_cabinet', list(tex), els, 'side'), tex


# --- weapon_crate --------------------------------------------------------------------------------------------------------


def weapon_crate():
    o, fe = P.OLIVE, P.IRON

    def battens(c, seed):
        planks(c, o, 0, 3, 15, 15, 4, seed, base=3)
        for y in range(3, 16):
            c.put(0, y, o[5])
            c.put(1, y, o[3])
            c.put(14, y, o[4])
            c.put(15, y, o[2])
        for x in range(16):
            c.put(x, 0, o[5])
            c.put(x, 1, o[4])
            c.put(x, 2, o[1])
        weather(c, 2, 3, 13, 15, P.GRIME[1], 0.15, seed + '-soot', from_top=False)

    side = Canvas(16, 16)
    battens(side, 'wc-side')
    for x in range(5, 11):                                           # rope handle
        side.put(x, 8, P.LINEN[4] if x % 2 else P.LINEN[3])
    side.put(4, 9, P.LINEN[2])
    side.put(11, 9, P.LINEN[2])
    for x in range(3, 13):                                           # stencilled lot number: a dashed bar
        if x % 3:
            side.put(x, 12, mix(side.get(x, 12), STENCIL, 0.7))

    front = Canvas(16, 16)
    battens(front, 'wc-front')
    for x, y in ((5, 6), (6, 7), (7, 8), (8, 8), (9, 7), (10, 6), (5, 7), (6, 8), (7, 9), (8, 9), (9, 8), (10, 7)):
        front.put(x, y, mix(front.get(x, y), STENCIL, 0.75))         # a chevron pointing down: this side opens
    for x in range(4, 12):
        if x % 2:
            front.put(x, 12, mix(front.get(x, 12), STENCIL, 0.7))
    for x0 in (3, 11):                                               # the latches' plates (elements stand on them)
        for y in range(3, 6):
            front.put(x0, y, fe[4])
            front.put(x0 + 1, y, fe[2])
    front.put(8, 11, P.AMETHYST[5])                                  # a seal on the lot tag

    top = Canvas(16, 16)
    planks(top, o, 0, 0, 15, 15, 4, 'wc-top', vertical=True, base=4)
    for i in range(16):
        top.put(i, 0, o[5])
        top.put(i, 15, o[2])
        top.put(0, i, o[5])
        top.put(15, i, o[2])
    for x in range(3, 13):
        top.put(x, 7, mix(top.get(x, 7), STENCIL, 0.6))
        top.put(x, 8, mix(top.get(x, 8), STENCIL, 0.6))

    latch = Canvas(16, 16)
    metal(latch, fe, 0, 0, 15, 15, 'wc-latch', base=4)
    for y in range(16):
        latch.put(0, y, fe[6])

    els = [
        el((0, 0, 0), (16, 13, 16), {
            'north': face('front', (0, 3, 16, 16), 'north'), 'south': face('side', (0, 3, 16, 16), 'south'),
            'east': face('side', (0, 3, 16, 16), 'east'), 'west': face('side', (0, 3, 16, 16), 'west'),
            'down': face('top', (0, 0, 16, 16), 'down')}),
        el((-0.5, 13, -0.5), (16.5, 16, 16.5), {
            'north': face('front', (0, 0, 16, 3)), 'south': face('side', (0, 0, 16, 3)),
            'east': face('side', (0, 0, 16, 3)), 'west': face('side', (0, 0, 16, 3)),
            'up': face('top', (0, 0, 16, 16), 'up'), 'down': face('top', (0, 0, 16, 16))}),
    ]
    for x0 in (3, 11):                                               # two latches over the lid's edge
        els.append(el((x0, 10, -1), (x0 + 2, 14, 0), {
            'north': face('latch', (0, 0, 2, 4)), 'east': face('latch', (2, 0, 3, 4)), 'west': face('latch', (2, 0, 3, 4)),
            'up': face('latch', (0, 0, 2, 1)), 'down': face('latch', (0, 3, 2, 4))}))
    tex = {'front': front, 'side': side, 'top': top, 'latch': latch}
    return model('weapon_crate', list(tex), els, 'side'), tex


# --- safe ----------------------------------------------------------------------------------------------------------------


def safe():
    fe, cu = P.IRON, P.COPPER
    body = Canvas(16, 16)
    metal(body, fe, 0, 0, 15, 15, 'safe-body', base=3)
    bevel(body, fe, 0, 0, 15, 15, 5, 0)
    bevel(body, fe, 1, 1, 14, 14, 4, 1)
    for x, y in ((2, 2), (12, 2), (2, 12), (12, 12)):
        rivet(body, fe, x, y)
    weather(body, 1, 1, 14, 14, P.RUST[2], 0.1, 'safe-rust', from_top=False)

    door = Canvas(16, 16)
    metal(door, fe, 0, 0, 15, 15, 'safe-door', base=4)
    bevel(door, fe, 2, 2, 13, 14, 6, 1)
    bevel(door, fe, 3, 3, 12, 13, 3, 5)
    for y in (4, 12):                                                # hinges on the left
        door.put(2, y, fe[6])
        door.put(2, y + 1, fe[2])
    # Under the dial: a copper ring with its numbers (the dial element stands on it).
    for y in range(16):
        for x in range(16):
            r = math.hypot(x + 0.5 - 8, y + 0.5 - 6)
            if 2.3 < r <= 3.4:
                door.put(x, y, cu[4] if x + y < 14 else cu[2])
            if (x * 7 + y) % 3 == 0 and 2.6 < r <= 3.2:
                door.put(x, y, cu[6])
    knob = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            knob.put(x, y, fe[2])
    for y in range(4):
        for x in range(4):
            knob.put(x, y, fe[5] if x + y < 3 else fe[3])
    knob.put(1, 0, P.AMETHYST[6])                                    # the dial's mark
    knob.put(2, 0, P.AMETHYST[4])
    for y in range(4, 8):                                            # the handle's spokes
        for x in range(16):
            knob.put(x, y, cu[5] if y == 4 else cu[3] if y < 7 else cu[1])

    els = [
        el((0, 0, 0), (16, 16, 16), cube_faces('body', 'body', 'body', 'body')),
        el((2, 2, -0.5), (14, 15, 0), {
            'north': face('door', (2, 1, 14, 14)), 'east': face('door', (2, 1, 2.5, 14)),
            'west': face('door', (13.5, 1, 14, 14)), 'up': face('door', (2, 1, 14, 1.5)), 'down': face('door', (2, 13.5, 14, 14))}),
        el((6, 8, -1.5), (10, 12, -0.5), {
            'north': face('knob', (0, 0, 4, 4)), 'east': face('knob', (3, 0, 4, 4)), 'west': face('knob', (0, 0, 1, 4)),
            'up': face('knob', (0, 0, 4, 1)), 'down': face('knob', (0, 3, 4, 4))}),
        el((10, 4, -1.5), (12, 7, -0.5), {
            'north': face('knob', (0, 4, 2, 7)), 'east': face('knob', (2, 4, 3, 7)), 'west': face('knob', (2, 4, 3, 7)),
            'up': face('knob', (0, 4, 2, 5)), 'down': face('knob', (0, 6, 2, 7))}),
    ]
    tex = {'body': body, 'door': door, 'knob': knob}
    return model('safe', list(tex), els, 'body'), tex


# --- wreckage ------------------------------------------------------------------------------------------------------------


def wreckage():
    rubble = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            v = h01('rubble', x, y)
            col = P.TUFF[2 + int(v * 4)] if v < 0.55 else P.RUST[2 + int(v * 3)] if v < 0.8 else P.GRIME[2 + int(v * 2)]
            rubble.put(x, y, col)
    for x, y in ((3, 4), (10, 9), (13, 2)):                          # copper scraps
        rubble.put(x, y, P.VERDIGRIS[4])
        rubble.put(x + 1, y, P.COPPER[3])
    rubble.put(7, 12, P.AMETHYST[5])                                 # a glint of something worth digging out
    rubble.put(8, 12, P.AMETHYST[3])

    sheet = Canvas(16, 16)
    metal(sheet, P.RUST, 0, 0, 15, 15, 'wreck-sheet', base=3, scratches=0.15)
    for x in range(16):                                              # a crease where it folded
        sheet.put(x, 6 + (x // 5) % 2, P.RUST[1])
        sheet.put(x, 7 + (x // 5) % 2, P.RUST[5])
    weather(sheet, 0, 0, 15, 15, P.GRIME[1], 0.2, 'wreck-soot', from_top=False)
    for x, y in ((2, 2), (11, 11)):
        rivet(sheet, P.IRON, x, y)

    pipe = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            i = [2, 4, 5, 4, 3, 2, 1][min(6, y % 8)] if y < 8 else 3
            pipe.put(x, y, P.COPPER[i] if h01('pipe', x, y) > 0.3 else P.VERDIGRIS[i])
    plank = Canvas(16, 16)
    planks(plank, PINE, 0, 0, 15, 15, 4, 'wreck-plank', vertical=True, base=3)

    els = [
        el((0, 0, 0), (16, 4, 16), {
            'north': face('rubble', (0, 12, 16, 16), 'north'), 'south': face('rubble', (0, 12, 16, 16), 'south'),
            'east': face('rubble', (0, 12, 16, 16), 'east'), 'west': face('rubble', (0, 12, 16, 16), 'west'),
            'up': face('rubble', (0, 0, 16, 16)), 'down': face('rubble', (0, 0, 16, 16), 'down')}),
        # A crushed sheet-metal box.
        el((1, 4, 1), (10, 10, 9), {k: face('sheet', uv) for k, uv in (
            ('north', (0, 0, 9, 6)), ('south', (3, 4, 12, 10)), ('east', (0, 8, 8, 14)), ('west', (6, 2, 14, 8)),
            ('up', (2, 2, 11, 10)))}),
        # A length of copper pipe along the back.
        el((6, 4, 11), (16, 7, 14), {k: face('pipe', uv) for k, uv in (
            ('north', (0, 0, 10, 3)), ('south', (2, 0, 12, 3)), ('up', (0, 1, 10, 4)), ('west', (0, 9, 3, 12)))}),
        # A loose chunk of stone.
        el((11, 4, 2), (15, 7, 7), {k: face('rubble', uv) for k, uv in (
            ('north', (2, 2, 6, 5)), ('south', (8, 6, 12, 9)), ('east', (1, 9, 6, 12)), ('west', (9, 1, 14, 4)),
            ('up', (3, 10, 7, 15)))}),
        # A plank leaning across the heap.
        el((2, 4, 10), (4, 15, 12), {k: face('plank', uv) for k, uv in (
            ('north', (4, 0, 6, 11)), ('south', (8, 2, 10, 13)), ('east', (0, 0, 2, 11)), ('west', (12, 3, 14, 14)),
            ('up', (4, 0, 6, 2)))}, rotation={'origin': [3, 4, 11], 'axis': 'z', 'angle': -22.5}),
    ]
    tex = {'rubble': rubble, 'sheet': sheet, 'pipe': pipe, 'plank': plank}
    return model('wreckage', list(tex), els, 'rubble'), tex


# --- suitcase (14x6x8 at 1,0,4) --------------------------------------------------------------------------------------


def suitcase():
    lt, br = P.LEATHER, BRASS
    front = Canvas(16, 16)                                           # 14x6 used, at 0,0
    for y in range(6):
        for x in range(14):
            front.put(x, y, lt[5 if y == 0 else 4 if y < 3 else 3])
    for x in range(14):
        front.put(x, 3, lt[1])                                       # where the lid meets the case
        if x % 2 == 0:
            front.put(x, 1, lt[2])                                   # stitching
            front.put(x, 5, lt[2])
    for x0 in (2, 10):                                               # brass latches across the seam
        for y in (2, 3, 4):
            front.put(x0, y, br[5] if y == 2 else br[3])
            front.put(x0 + 1, y, br[4] if y == 2 else br[2])
    for x, y in ((0, 0), (13, 0), (0, 5), (13, 5)):
        front.put(x, y, br[3])
    end = Canvas(16, 16)                                             # 8x6 at 0,0
    for y in range(6):
        for x in range(8):
            end.put(x, y, lt[4 if y < 3 else 3])
    for x in range(8):
        end.put(x, 3, lt[1])
    for x, y in ((0, 0), (7, 0), (0, 5), (7, 5)):
        end.put(x, y, br[3])
    top = Canvas(16, 16)                                             # 14x8 at 0,0
    for y in range(8):
        for x in range(14):
            top.put(x, y, lt[5] if x + y < 7 else lt[4])
    for x in range(14):
        top.put(x, 0, lt[6])
        top.put(x, 7, lt[2])
    for y in range(2, 6):                                            # a luggage label, the searchable mark on it
        for x in range(9, 13):
            top.put(x, y, P.LINEN[5] if y < 5 else P.LINEN[3])
    top.put(11, 3, P.AMETHYST[5])
    for x, y in ((0, 0), (13, 0), (0, 7), (13, 7)):
        top.put(x, y, br[4])
    handle = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            handle.put(x, y, lt[2] if y else lt[4])

    els = [
        el((1, 0, 4), (15, 6, 12), {
            'north': face('front', (0, 0, 14, 6)), 'south': face('front', (0, 0, 14, 6)),
            'east': face('end', (0, 0, 8, 6)), 'west': face('end', (0, 0, 8, 6)),
            'up': face('top', (0, 0, 14, 8)), 'down': face('end', (0, 0, 8, 6), 'down')}),
        el((6, 3, 3), (10, 5, 4), {
            'north': face('handle', (0, 0, 4, 2)), 'east': face('handle', (0, 0, 1, 2)), 'west': face('handle', (0, 0, 1, 2)),
            'up': face('handle', (0, 0, 4, 1)), 'down': face('handle', (0, 1, 4, 2))}),
    ]
    tex = {'front': front, 'end': end, 'top': top, 'handle': handle}
    return model('suitcase', list(tex), els, 'front'), tex


# --- sack (10x9x10 at 3,0,3) ---------------------------------------------------------------------------------------------


def sack():
    bu = ramp('burlap', '#3e3326', '#55473a', '#6e5e4a', '#8a7759', '#a28f6c', '#b8a682')
    tw = ramp('twine2', '#3a2c1c', '#5a4630', '#7c6546', '#9c8562', '#b9a37f')
    side = Canvas(16, 16)                                            # 10x5 lower and 9x2 upper sides, at 0,0 and 0,6
    for y in range(8):
        for x in range(10):
            i = 3 if 2 <= x <= 7 else 2
            if y in (0, 6):
                i += 1
            if h01('burlap', x, y) < 0.18:
                i -= 1
            side.put(x, y, bu[i])
    for y in range(1, 4):                                            # a patch, stitched on
        for x in range(6, 9):
            side.put(x, y, P.OLIVE[4] if (x + y) % 2 else P.OLIVE[3])
    side.put(7, 2, P.AMETHYST[5])                                    # a tag pinned to the patch
    top = Canvas(16, 16)                                             # 9x9: the shoulders gathering to the neck
    for y in range(9):
        for x in range(9):
            d = max(abs(x - 4), abs(y - 4))
            top.put(x, y, bu[4 if d > 3 else 3 if d > 1 else 2])
    for k in range(9):
        top.put(k, k, bu[1])                                         # folds towards the neck
        top.put(8 - k, k, bu[1])
    neck = Canvas(16, 16)                                            # 6x2 sides: the rope tie; 6x6 top at 0,2
    for x in range(6):
        neck.put(x, 0, tw[4] if x % 2 else tw[3])
        neck.put(x, 1, tw[2])
    for y in range(2, 8):
        for x in range(6):
            neck.put(x, y, bu[4] if (x + y) % 3 else bu[2])
    sides = ('north', 'south', 'east', 'west')
    els = [
        el((3, 0, 3), (13, 5, 13), {k: face('side', (0, 0, 10, 5)) for k in sides}
           | {'down': face('top', (0, 0, 9, 9), 'down')}),
        el((3.5, 5, 3.5), (12.5, 7, 12.5), {k: face('side', (0, 6, 9, 8)) for k in sides}
           | {'up': face('top', (0, 0, 9, 9))}),
        el((5, 7, 5), (11, 9, 11), {k: face('neck', (0, 0, 6, 2)) for k in sides}
           | {'up': face('neck', (0, 2, 6, 8))}),
    ]
    tex = {'side': side, 'top': top, 'neck': neck}
    return model('sack', list(tex), els, 'side'), tex


# --- egg_sac (10x13x10 at 3,0,3) -----------------------------------------------------------------------------------------


def egg_sac():
    look = nest.LOOKS[nest.LOOK]
    fl, gl = look.flesh, look.glow
    side = Canvas(16, 16)                                            # its skin, 10 wide, from the mouth down: folds, a vein or two
    for y in range(16):
        for x in range(16):
            i = 3 - (h01('egg', x // 2, 'fold') < 0.4) - (y > 10) + (y < 2)
            if h01('egg', x, y) < 0.15:
                i -= 1
            side.put(x, y, fl[max(0, min(4, i))])
    for x0, k in ((2, 0), (6, 1), (12, 2)):
        for y in range(3, 14):
            side.put((x0 + round(1.3 * math.sin(y * 0.7 + k))) % 16, y, gl[1 if y % 3 else 0])
    side.put(5, 5, P.AMETHYST[5])                                    # what is in it shows through
    side.put(5, 6, P.AMETHYST[4])
    top = Canvas(16, 16)                                             # 10x10: four lips shut over the mouth
    for y in range(10):
        for x in range(10):
            d = max(abs(x - 4.5), abs(y - 4.5))
            top.put(x, y, fl[4 if d > 3 else 3 if d > 1 else 2])
    for k in range(10):
        for x, y in ((k, k), (9 - k, k)):
            top.put(x, y, fl[0] if 2 < k < 7 else fl[1])
    top.put(4, 4, gl[2])
    top.put(5, 5, gl[2])
    foot = Canvas(16, 16)                                            # what it stands in
    for y in range(16):
        for x in range(16):
            foot.put(x, y, fl[1 + (h01('egg', 'foot', x, y) < 0.4) + (y == 0)])
    sides = ('north', 'south', 'east', 'west')
    els = [
        el((3, 0, 3), (13, 2, 13), {k: face('foot', (0, 0, 10, 2)) for k in sides} | {'up': face('foot', (0, 2, 10, 12)), 'down': face('foot', (0, 2, 10, 12), 'down')}),
        el((3.5, 2, 3.5), (12.5, 8, 12.5), {k: face('side', (0, 6, 9, 12)) for k in sides} | {'up': face('side', (0, 0, 9, 9))}),
        el((4.5, 8, 4.5), (11.5, 11, 11.5), {k: face('side', (2, 3, 9, 6)) for k in sides} | {'up': face('top', (1, 1, 9, 9))}),
        el((5.5, 11, 5.5), (10.5, 13, 10.5), {k: face('side', (3, 0, 8, 2)) for k in sides} | {'up': face('top', (0, 0, 10, 10))}),
    ]
    tex = {'side': side, 'top': top, 'foot': foot}
    return model('egg_sac', list(tex), els, 'side'), tex


# --- ammo_box (12x8x6 at 2,0,5) ------------------------------------------------------------------------------------------


def ammo_box():
    o = P.OLIVE
    front = Canvas(16, 16)                                           # 12x7 body side at 0,0; 13x1 lid edge at 0,8
    metal(front, o, 0, 0, 11, 6, 'ammo-front', base=3)
    for x in range(12):
        front.put(x, 0, o[5])
        front.put(x, 6, o[1])
    for x in range(2, 10):                                           # the stencilled band
        if x % 3:
            front.put(x, 3, mix(front.get(x, 3), P.CALCITE[5], 0.8))
    front.put(10, 3, P.AMETHYST[5])
    for x in range(13):
        front.put(x, 8, o[6] if x % 4 else o[4])
    end = Canvas(16, 16)                                             # 6x7 ends at 0,0, with the lid's latch
    metal(end, o, 0, 0, 5, 6, 'ammo-end', base=3)
    for y in range(1, 5):
        end.put(2, y, P.IRON[5])
        end.put(3, y, P.IRON[2])
    top = Canvas(16, 16)                                             # 13x7 lid top at 0,0 with its fold-down handle
    metal(top, o, 0, 0, 12, 6, 'ammo-top', base=4)
    for x in range(4, 9):
        top.put(x, 2, P.IRON[5])
        top.put(x, 4, P.IRON[2])
    top.put(4, 3, P.IRON[4])
    top.put(8, 3, P.IRON[3])
    for i in range(13):
        top.put(i, 0, o[6])
        top.put(i, 6, o[2])
    els = [
        el((2, 0, 5), (14, 7, 11), {
            'north': face('front', (0, 0, 12, 7)), 'south': face('front', (0, 0, 12, 7)),
            'east': face('end', (0, 0, 6, 7)), 'west': face('end', (0, 0, 6, 7)),
            'down': face('top', (0, 0, 12, 6), 'down')}),
        el((1.5, 7, 4.5), (14.5, 8, 11.5), {
            'north': face('front', (0, 8, 13, 9)), 'south': face('front', (0, 8, 13, 9)),
            'east': face('front', (0, 8, 7, 9)), 'west': face('front', (0, 8, 7, 9)),
            'up': face('top', (0, 0, 13, 7)), 'down': face('top', (0, 0, 13, 7))}),
    ]
    tex = {'front': front, 'end': end, 'top': top}
    return model('ammo_box', list(tex), els, 'front'), tex


# --- first_aid (10x10x4 at 3,3,12, back to the wall) -------------------------------------------------------------------


def first_aid():
    w, r = P.CALCITE, RED
    front = Canvas(16, 16)                                           # 10x10 door at 0,0
    for y in range(10):
        for x in range(10):
            front.put(x, y, w[5] if x + y < 9 else w[4])
    for x in range(10):
        front.put(x, 0, w[6])
        front.put(x, 9, w[2])
    for y in range(10):
        front.put(0, y, w[6])
        front.put(9, y, w[2])
    for x in range(1, 9):                                            # the red band across the door
        front.put(x, 4, r[3])
        front.put(x, 5, r[2])
    for y in (2, 7):                                                 # hinges on the left
        front.put(1, y, P.IRON[4])
    front.put(8, 6, P.IRON[5])                                       # the catch
    front.put(8, 7, P.IRON[2])
    front.put(5, 2, P.AMETHYST[5])                                   # the inspection tag
    side = Canvas(16, 16)                                            # 4x10 sides and 10x4 top/bottom
    for y in range(16):
        for x in range(16):
            side.put(x, y, w[4] if x + y < 12 else w[3])
    for x in range(16):
        side.put(x, 0, w[5])
    els = [el((3, 3, 12), (13, 13, 16), {
        'north': face('front', (0, 0, 10, 10)), 'south': face('side', (0, 0, 10, 10), 'south'),
        'east': face('side', (0, 0, 4, 10)), 'west': face('side', (0, 0, 4, 10)),
        'up': face('side', (0, 0, 10, 4)), 'down': face('side', (0, 6, 10, 10))})]
    tex = {'front': front, 'side': side}
    return model('first_aid', list(tex), els, 'side'), tex


# --- large_crate: four parts ---------------------------------------------------------------------------------------------
#
# Textures are 32x32, one texel to a sixteenth of a block across two blocks: ``faces`` holds the front (rows 0-15, two
# blocks wide) and the back (rows 16-31); ``sides`` the east side (rows 0-15, two blocks deep) and the west (16-31);
# ``top`` the whole lid. In model UV (0-16 over the whole texture) each part takes its half or quarter.


def _frame(c: Canvas, x0: int, y0: int, w: int, h: int, wood, seed: str, hasp: bool = False, rope: bool = False) -> None:
    planks(c, wood, x0, y0, x0 + w - 1, y0 + h - 1, 4, seed, base=3)
    beam = P.WOOD
    for x in range(x0, x0 + w):
        for y in (y0, y0 + 1):
            c.put(x, y, beam[5] if y == y0 else beam[3])
        for y in (y0 + h - 2, y0 + h - 1):
            c.put(x, y, beam[3] if y == y0 + h - 2 else beam[1])
    for y in range(y0, y0 + h):
        for x in (x0, x0 + 1, x0 + w - 2, x0 + w - 1, x0 + w // 2 - 1, x0 + w // 2):
            c.put(x, y, beam[4] if x in (x0, x0 + w // 2 - 1) else beam[2])
    # A diagonal brace in each half.
    for half in (0, 1):
        hx0 = x0 + 2 + half * (w // 2)
        span = w // 2 - 4
        for k in range(span):
            y = y0 + 2 + round(k * (h - 5) / max(1, span - 1))
            c.put(hx0 + k, y, beam[4])
            c.put(hx0 + k, y + 1, beam[2])
    for cx, cy in ((x0, y0), (x0 + w - 2, y0), (x0, y0 + h - 2), (x0 + w - 2, y0 + h - 2)):
        for dx in (0, 1):
            for dy in (0, 1):
                c.put(cx + dx, cy + dy, P.COPPER[4] if dx + dy == 0 else P.COPPER[2])
    weather(c, x0 + 2, y0 + 2, x0 + w - 3, y0 + h - 3, P.GRIME[1], 0.12, seed + '-soot', from_top=False)
    if hasp:
        mid = x0 + w // 2
        for y in range(y0 + 4, y0 + 10):
            for x in range(mid - 2, mid + 2):
                c.put(x, y, P.COPPER[4] if y == y0 + 4 else P.COPPER[3] if y < y0 + 9 else P.COPPER[1])
        for x, y, i in ((mid - 1, y0 + 6, 6), (mid, y0 + 6, 5), (mid - 1, y0 + 7, 4), (mid, y0 + 7, 3)):
            c.put(x, y, P.AMETHYST[i])
    if rope:
        for half in (0, 1):
            cx = x0 + half * (w // 2) + w // 4
            for x in range(cx - 3, cx + 3):
                c.put(x, y0 + 7, P.LINEN[4] if x % 2 else P.LINEN[3])
    for x in range(x0 + 4, x0 + 10):                                 # a stencilled lot mark
        if x % 2:
            c.put(x, y0 + h - 4, mix(c.get(x, y0 + h - 4), STENCIL, 0.7))


def large_crate_textures() -> dict[str, Canvas]:
    faces = Canvas(32, 32)
    _frame(faces, 0, 0, 32, 16, PINE, 'lc-front', hasp=True)
    _frame(faces, 0, 16, 32, 16, PINE, 'lc-back')
    sides = Canvas(32, 32)
    _frame(sides, 0, 0, 32, 16, PINE, 'lc-east', rope=True)
    _frame(sides, 0, 16, 32, 16, PINE, 'lc-west', rope=True)
    top = Canvas(32, 32)
    planks(top, PINE, 0, 0, 31, 31, 4, 'lc-top', vertical=True, base=4)
    for i in range(32):
        for x, y in ((i, 0), (i, 1), (i, 30), (i, 31), (0, i), (1, i), (30, i), (31, i), (15, i), (16, i), (i, 15), (i, 16)):
            top.put(x, y, P.WOOD[4] if (x + y) % 31 < 16 else P.WOOD[2])
    for x, y in ((0, 0), (30, 0), (0, 30), (30, 30)):
        for dx in (0, 1):
            for dy in (0, 1):
                top.put(x + dx, y + dy, P.COPPER[4])
    for x in range(4, 12):                                           # chevrons pointing to the front (north, row 0)
        y = 5 + int(abs(x - 7.5))
        for dx in (0, 16):
            top.put(x + dx, y, mix(top.get(x + dx, y), STENCIL, 0.7))
    weather(top, 2, 2, 29, 29, P.GRIME[1], 0.08, 'lc-top-soot')
    bottom = Canvas(16, 16)
    planks(bottom, PINE, 0, 0, 15, 15, 4, 'lc-bottom', base=2)
    return {'faces': faces, 'sides': sides, 'top': top, 'bottom': bottom}


# Each part's outer faces and their UV (0-16 over the 32x32 textures). Part 0 is the main block, front left as you face
# it; the crate runs to its right (-x) and back (+z) when it faces north (#86 §3).
LARGE_PARTS = {
    0: {'north': ('faces', (0, 0, 8, 8)), 'east': ('sides', (8, 0, 16, 8)), 'up': ('top', (8, 0, 16, 8))},
    1: {'north': ('faces', (8, 0, 16, 8)), 'west': ('sides', (0, 8, 8, 16)), 'up': ('top', (0, 0, 8, 8))},
    2: {'south': ('faces', (8, 8, 16, 16)), 'east': ('sides', (0, 0, 8, 8)), 'up': ('top', (8, 8, 16, 16))},
    3: {'south': ('faces', (0, 8, 8, 16)), 'west': ('sides', (8, 8, 16, 16)), 'up': ('top', (0, 8, 8, 16))},
}


def large_crate_models() -> dict[str, dict]:
    names = ('faces', 'sides', 'top', 'bottom')
    out = {}
    for part, faces in LARGE_PARTS.items():
        f = {k: face(t, uv, k) for k, (t, uv) in faces.items()}
        f['down'] = face('bottom', (0, 0, 16, 16), 'down')
        out[f'large_crate_{part}'] = {'parent': 'minecraft:block/block',
                                      'textures': {'particle': TEX + 'large_crate/sides', **{n: TEX + f'large_crate/{n}' for n in names}},
                                      'elements': [el((0, 0, 0), (16, 16, 16), f)]}
    return out


LOOKS = {
    'locker': lambda: crate_shaped('locker', 'B'),
    'supply': lambda: crate_shaped('supply', 'C'),
    'file_cabinet': file_cabinet,
    'weapon_crate': weapon_crate,
    'safe': safe,
    'wreckage': wreckage,
    'suitcase': suitcase,
    'sack': sack,
    'ammo_box': ammo_box,
    'first_aid': first_aid,
    'egg_sac': egg_sac,
}
"""Every look but the crate (loot.py) and the large crate: name -> (model, textures)."""


def export(root: Path) -> list[Path]:
    """apoc-raid's container looks: ``models/block/container/<look>.json`` and ``textures/block/container/<look>/``;
    the large crate's four parts ``container/large_crate_<part>.json`` and ``textures/block/container/large_crate/``."""
    from .export import assets, model_json
    a = assets(root, 'raid', 'apoc_raid')
    out = []
    for look, build in LOOKS.items():
        m, tex = build()
        if look in SMALL:
            m['display'] = display(m, SMALL[look])
        out += [c.save(a / 'textures/block/container' / look / f'{n}.png') for n, c in tex.items()]
        path = a / 'models/block/container' / f'{look}.json'
        path.write_text(model_json(m), encoding='utf-8')
        out.append(path)
    out += [c.save(a / 'textures/block/container/large_crate' / f'{n}.png') for n, c in large_crate_textures().items()]
    for name, m in large_crate_models().items():
        path = a / 'models/block/container' / f'{name}.json'
        path.write_text(model_json(m), encoding='utf-8')
        out.append(path)
    return out


# --- How the small looks sit in a slot, on the ground and in a frame ------------------------------------------------
#
# A small look drawn at vanilla's block transforms comes out a fraction of a full block's size in the inventory (the
# first-aid box all but vanishes). Each gets its own display transforms, scaled and centred from its own bounds so it
# fills about as much of a slot as a full block does. Item transforms run translate, then rotate (X after Y), then
# scale, on the model centred on its block; translations are in sixteenths.

GUI_TURN = (30, 225, 0)        # vanilla's block/block gui rotation
FILL = 0.92                    # of a full block's footprint in the slot


def _bounds(m: dict):
    lo = [min(e['from'][i] for e in m['elements']) for i in range(3)]
    hi = [max(e['to'][i] for e in m['elements']) for i in range(3)]
    return lo, hi


def _turn(v, rx: float, ry: float):
    x, y, z = v
    a, b = math.radians(ry), math.radians(rx)
    x, z = math.cos(a) * x + math.sin(a) * z, -math.sin(a) * x + math.cos(a) * z
    y, z = math.cos(b) * y - math.sin(b) * z, math.sin(b) * y + math.cos(b) * z
    return x, y, z


def _view(lo, hi, rx: float, ry: float):
    """The box's corners, centred on the block and turned: their extent and centre on screen."""
    pts = [_turn((x - 8, y - 8, z - 8), rx, ry) for x in (lo[0], hi[0]) for y in (lo[1], hi[1]) for z in (lo[2], hi[2])]
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    return max(xs) - min(xs), max(ys) - min(ys), ((max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2)


def _r(v: float) -> float:
    return round(v, 2) + 0.0          # + 0.0: no -0.0 in the JSON


def display(m: dict, gui_turn=GUI_TURN) -> dict:
    lo, hi = _bounds(m)
    rx, ry, rz = gui_turn
    bw, bh, _ = _view((0, 0, 0), (16, 16, 16), 30, 225)
    w, h, (cx, cy) = _view(lo, hi, rx, ry)
    k = min(bw / w, bh / h) * FILL
    gs = 0.625 * min(k, 1.6)
    # Translation comes before the turn and the scale, so it is in screen space: move the box's centre to the middle.
    gui = {'rotation': [rx, ry, rz], 'translation': [_r(-cx * gs), _r(-cy * gs), 0], 'scale': [_r(gs)] * 3}
    centre = [(lo[i] + hi[i]) / 2 - 8 for i in range(3)]
    size = max(hi[i] - lo[i] for i in range(3))
    grow = min(16 / size, 1.6)
    s = 0.25 * grow
    ground = {'rotation': [0, 0, 0], 'translation': [_r(-centre[0] * s), _r(3 - centre[1] * s), _r(-centre[2] * s)],
              'scale': [_r(s)] * 3}
    s = 0.5 * grow
    fixed = {'rotation': [0, 0, 0], 'translation': [_r(-centre[0] * s), _r(-centre[1] * s), _r(-centre[2] * s)],
             'scale': [_r(s)] * 3}
    return {'gui': gui, 'ground': ground, 'fixed': fixed}


SMALL = {'suitcase': GUI_TURN, 'sack': GUI_TURN, 'ammo_box': GUI_TURN, 'egg_sac': GUI_TURN, 'first_aid': (25, 200, 0)}
"""The looks that get their own transforms, with the turn they show in a slot: the wall box turns more of its front
(with the red band) to you."""
