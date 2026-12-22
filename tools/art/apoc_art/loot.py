"""apoc-raid's loot container (搜刮箱): a block model and its textures, in three materials for the owner to choose from.

All three share one shape: a full-cube body (so the block still hides the faces it touches, as a solid block must: an
inset body let the sky show through the culled floor in game), a lid standing half a texel proud all round, and a hasp
a texel proud of the front, so the box reads as something you open, not a crate you mine. The front faces north (the
blockstate turns it, like vanilla's orientable). Textures keep vanilla's 16 texels per block.

  A 铜箍木箱  scavenged wooden crate: weathered planks, copper straps gone green, a stencilled mark, an amethyst seal
  B 铁皮储物柜  steel case from the city's stores: riveted panels, a vent grille, verdigris corners, an amethyst lamp
  C 方舟补给箱  calcite and copper supply case with an amethyst rune inlay: the cleanest, most "magitech"

The seal, lamp or rune is the box's "searchable" cue and stays amethyst in every version.
"""
from __future__ import annotations

from pathlib import Path

from . import palette as P
from .blocks import bevel, metal, planks, rivet, weather
from .px import Canvas, h01, mix

VERSIONS = (('A', '铜箍木箱'), ('B', '铁皮储物柜'), ('C', '方舟补给箱'))


def proud_lid(front: str, side: str, top: str, bottom: str) -> list[dict]:
    """The lid of a box a block wide: it fills its block from 13 up, with a ledge half a texel proud along each side. The
    ledges lie a little under the top and stop short of the corners, for what stands beside the box has faces in the
    planes of its top and its corners, and two faces in one plane flicker."""
    a, b, h = 0.3, 15.7, 15.7

    def f(tex: str, *uv, **cull) -> dict:
        return {'uv': list(uv), 'texture': '#' + tex, **cull}
    on = lambda d: {'cullface': d}
    ends = lambda *faces: {d: f(side, 0, 0.3, 0.5, 3) for d in faces}
    return [
        {'from': [0, 13, 0], 'to': [16, 16, 16], 'faces': {
            'north': f(front, 0, 0, 16, 3, **on('north')), 'south': f(side, 0, 0, 16, 3, **on('south')),
            'east': f(side, 0, 0, 16, 3, **on('east')), 'west': f(side, 0, 0, 16, 3, **on('west')),
            'up': f(top, 0, 0, 16, 16, **on('up'))}},
        {'from': [a, 13, -0.5], 'to': [b, h, 0], 'faces': {
            'north': f(front, a, 0.3, b, 3), 'up': f(top, a, 0, b, 0.5), 'down': f(bottom, a, 15.5, b, 16), **ends('west', 'east')}},
        {'from': [a, 13, 16], 'to': [b, h, 16.5], 'faces': {
            'south': f(side, a, 0.3, b, 3), 'up': f(top, a, 15.5, b, 16), 'down': f(bottom, a, 0, b, 0.5), **ends('west', 'east')}},
        {'from': [-0.5, 13, a], 'to': [0, h, b], 'faces': {
            'west': f(side, a, 0.3, b, 3), 'up': f(top, 0, a, 0.5, b), 'down': f(bottom, 0, a, 0.5, b), **ends('north', 'south')}},
        {'from': [16, 13, a], 'to': [16.5, h, b], 'faces': {
            'east': f(side, a, 0.3, b, 3), 'up': f(top, 15.5, a, 16, b), 'down': f(bottom, 15.5, a, 16, b), **ends('north', 'south')}},
    ]


def model(textures: dict[str, str]) -> dict:
    """The block model; {@code textures} maps front, side, top, bottom to texture ids."""
    body_uv = [0, 3, 16, 16]
    hasp_side = [6, 3, 7, 8]
    return {
        'parent': 'minecraft:block/block',
        'textures': {'particle': textures['side'], **textures},
        'elements': [
            {'from': [0, 0, 0], 'to': [16, 13, 16], 'faces': {
                'north': {'uv': body_uv, 'texture': '#front', 'cullface': 'north'},
                'south': {'uv': body_uv, 'texture': '#side', 'cullface': 'south'},
                'east': {'uv': body_uv, 'texture': '#side', 'cullface': 'east'},
                'west': {'uv': body_uv, 'texture': '#side', 'cullface': 'west'},
                'down': {'uv': [0, 0, 16, 16], 'texture': '#bottom', 'cullface': 'down'},
            }},
            *proud_lid('front', 'side', 'top', 'bottom'),
            # The hasp: the same texels as the front behind it, a texel proud of the body.
            {'from': [6, 8, -1], 'to': [10, 13, 0], 'faces': {
                'north': {'uv': [6, 3, 10, 8], 'texture': '#front'},
                'east': {'uv': hasp_side, 'texture': '#front'},
                'west': {'uv': hasp_side, 'texture': '#front'},
                'up': {'uv': [6, 3, 10, 4], 'texture': '#front'},
                'down': {'uv': [6, 7, 10, 8], 'texture': '#front'},
            }},
        ],
    }


def textures(version: str) -> dict[str, Canvas]:
    return {'A': wooden, 'B': steel, 'C': calcite}[version]()


# --- A: wooden crate ---------------------------------------------------------------------------------------------------

def wooden() -> dict[str, Canvas]:
    wood, cu, vg = P.WOOD, P.COPPER, P.VERDIGRIS

    def straps(c: Canvas, seed: str) -> None:
        # Copper straps down the corners, gone green where rain runs.
        for x in (0, 1, 14, 15):
            for y in range(3, 16):
                light = x in (0, 14)
                col = cu[4 if light else 2]
                # Patina in runs down from the rivets, not texel by texel.
                run = h01(seed, 'run', x, y // 3) < 0.55
                if run and h01(seed, 'patina', x, y) < 0.8:
                    col = vg[4 if light else 3]
                c.put(x, y, col)
        for y in (5, 12):
            rivet(c, cu, 0, y)
            rivet(c, cu, 14, y)

    def lid(c: Canvas, seed: str) -> None:
        for x in range(16):
            c.put(x, 0, cu[5] if h01(seed, 'rim', x) > 0.3 else vg[4])
            c.put(x, 1, wood[4] if x % 5 else wood[2])
            c.put(x, 2, wood[1])

    side = Canvas(16, 16)
    planks(side, wood, 0, 3, 15, 15, 4, 'crate-side')
    straps(side, 'side')
    lid(side, 'side')
    # A stencilled diamond, half worn away.
    for x, y in ((7, 6), (6, 7), (8, 7), (5, 8), (9, 8), (6, 9), (8, 9), (7, 10), (7, 8)):
        if h01('stencil', x, y) > 0.25:
            side.put(x, y, mix(side.get(x, y), P.CALCITE[4], 0.7))
    weather(side, 3, 3, 12, 15, P.GRIME[1], 0.18, 'side-soot', from_top=False)

    front = Canvas(16, 16)
    planks(front, wood, 0, 3, 15, 15, 4, 'crate-front')
    straps(front, 'front')
    lid(front, 'front')
    # The hasp (x 6-9, y 3-7, mirrored by the hasp element) and the seal under it.
    for y in range(3, 8):
        for x in range(6, 10):
            front.put(x, y, cu[4] if (x == 6 or y == 3) else cu[3] if y < 7 else cu[1])
    front.put(7, 5, P.IRON[0])
    front.put(8, 5, P.IRON[0])
    front.put(7, 4, cu[5])
    front.put(9, 6, vg[4])
    seal = P.AMETHYST
    for x, y, i in ((7, 9, 6), (8, 9, 5), (6, 9, 4), (9, 9, 3), (7, 10, 4), (8, 10, 3), (7, 8, 5), (8, 8, 4),
                    (6, 10, 2), (9, 10, 2), (8, 11, 2)):
        front.put(x, y, seal[i])
    front.put(7, 11, P.WOOD[1])

    top = Canvas(16, 16)
    planks(top, wood, 0, 0, 15, 15, 4, 'crate-top', vertical=True, base=4)
    for i in range(16):
        top.put(i, 0, cu[5])
        top.put(i, 15, cu[2])
        top.put(0, i, cu[4])
        top.put(15, i, cu[2])
    for x, y in ((1, 1), (13, 1), (1, 13), (13, 13)):
        rivet(top, cu, x, y)
    weather(top, 1, 1, 14, 14, P.VERDIGRIS[3], 0.12, 'top-patina')
    # A worn stencil: a chevron pointing to the front (the side that opens). The top face's first row is its north
    # edge, the front, so the chevron's point is at the top of the texture.
    for x, y in ((4, 6), (5, 7), (6, 8), (7, 9), (8, 9), (9, 8), (10, 7), (11, 6),
                 (4, 7), (5, 8), (6, 9), (7, 10), (8, 10), (9, 9), (10, 8), (11, 7)):
        if h01('arrow', x, y) > 0.2:
            top.put(x, 15 - y, mix(top.get(x, 15 - y), P.CALCITE[4], 0.65))

    bottom = Canvas(16, 16)
    planks(bottom, wood, 0, 0, 15, 15, 4, 'crate-bottom', base=2)
    return {'front': front, 'side': side, 'top': top, 'bottom': bottom}


# --- B: steel case -----------------------------------------------------------------------------------------------------

def steel() -> dict[str, Canvas]:
    fe, vg, cu = P.IRON, P.VERDIGRIS, P.COPPER

    def shell(c: Canvas, seed: str) -> None:
        metal(c, fe, 0, 3, 15, 15, seed, base=3)
        bevel(c, fe, 2, 4, 13, 14, 5, 1)
        # Verdigris corner caps.
        for x0 in (0, 1, 14, 15):
            for y in range(3, 16):
                if x0 in (1, 14) or y in (3, 4, 14, 15):
                    c.put(x0, y, vg[4] if x0 in (0, 1) else vg[2])
        for x0 in (1, 14):
            c.put(x0, 3, vg[5])
            c.put(x0, 15, vg[1])
        weather(c, 2, 4, 13, 14, P.GRIME[2], 0.16, seed + 'soot', from_top=False)

    def lid(c: Canvas) -> None:
        for x in range(16):
            c.put(x, 0, vg[5] if x % 4 else vg[3])
            c.put(x, 1, fe[4])
            c.put(x, 2, fe[2])

    side = Canvas(16, 16)
    shell(side, 'steel-side')
    lid(side)
    # A stamped label plate.
    for x in range(5, 11):
        for y in range(7, 10):
            side.put(x, y, P.CALCITE[3] if y < 9 else P.CALCITE[2])
    for x in (6, 8, 9):
        side.put(x, 8, fe[1])
    for x, y in ((3, 5), (12, 5), (3, 13), (12, 13)):
        side.put(x, y, fe[6])

    front = Canvas(16, 16)
    shell(front, 'steel-front')
    lid(front)
    # Hasp (x 6-9, y 3-7): a steel latch on a copper plate.
    for y in range(3, 8):
        for x in range(6, 10):
            front.put(x, y, fe[5] if (x == 6 or y == 3) else fe[4] if y < 7 else fe[1])
    front.put(7, 5, cu[3])
    front.put(8, 5, cu[2])
    # Vent grille.
    for y in (9, 11, 13):
        for x in range(4, 12):
            front.put(x, y, fe[0])
            front.put(x, y - 1, fe[5] if x % 2 else fe[4])
    # The amethyst status lamp: lit while the box is unsearched (in this sample, always).
    front.put(11, 6, P.AMETHYST[6])
    front.put(12, 6, P.AMETHYST[4])
    front.put(11, 7, P.AMETHYST[4])
    front.put(12, 7, P.AMETHYST[2])

    top = Canvas(16, 16)
    metal(top, fe, 0, 0, 15, 15, 'steel-top', base=4)
    for x in range(1, 15):
        for y in range(1, 15):
            if x % 3 == 0:
                top.put(x, y, fe[2])
            elif x % 3 == 1:
                top.put(x, y, fe[5])
    for i in range(16):
        top.put(i, 0, vg[5])
        top.put(i, 15, vg[2])
        top.put(0, i, vg[4])
        top.put(15, i, vg[2])
    # A carry handle across the middle.
    for x in range(5, 11):
        top.put(x, 7, fe[6])
        top.put(x, 8, fe[1])
    top.put(5, 6, fe[5])
    top.put(10, 6, fe[5])

    bottom = Canvas(16, 16)
    metal(bottom, fe, 0, 0, 15, 15, 'steel-bottom', base=2)
    return {'front': front, 'side': side, 'top': top, 'bottom': bottom}


# --- C: calcite supply case ----------------------------------------------------------------------------------------------

def calcite() -> dict[str, Canvas]:
    ca, cu, am = P.CALCITE, P.COPPER, P.AMETHYST

    def shell(c: Canvas, seed: str) -> None:
        for y in range(3, 16):
            for x in range(16):
                i = 4 if y < 6 else 3
                if h01(seed, 'speck', x, y) < 0.08:
                    i -= 1
                c.put(x, y, ca[i])
        # Copper frame.
        for y in range(3, 16):
            c.put(0, y, cu[5])
            c.put(1, y, cu[3])
            c.put(14, y, cu[4])
            c.put(15, y, cu[2])
        for x in range(16):
            c.put(x, 15, cu[2])
        # Panel line.
        for x in range(3, 13):
            c.put(x, 10, ca[2])
            c.put(x, 11, ca[5])
        weather(c, 3, 3, 12, 15, P.GRIME[3], 0.1, seed + 'dust', from_top=False)

    def lid(c: Canvas) -> None:
        for x in range(16):
            c.put(x, 0, cu[5])
            c.put(x, 1, ca[5])
            c.put(x, 2, cu[2])

    side = Canvas(16, 16)
    shell(side, 'cal-side')
    lid(side)
    # The ark's mark: a small ring, copper inlay.
    for x, y in ((7, 5), (8, 5), (6, 6), (9, 6), (6, 7), (9, 7), (7, 8), (8, 8)):
        side.put(x, y, cu[4])

    front = Canvas(16, 16)
    shell(front, 'cal-front')
    lid(front)
    for y in range(3, 8):
        for x in range(6, 10):
            front.put(x, y, cu[5] if (x == 6 or y == 3) else cu[4] if y < 7 else cu[1])
    front.put(7, 5, am[6])
    front.put(8, 5, am[4])
    # The rune: a lozenge round a dot, amethyst inlay.
    rune = [(7, 12), (8, 12), (6, 13), (9, 13), (6, 14), (9, 14), (7, 15), (8, 15)]
    for x, y in rune:
        front.put(x, y - 1, am[5])
    front.put(7, 12, am[7])
    front.put(8, 13, am[3])
    front.put(7, 13, am[6])

    top = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            top.put(x, y, ca[5] if (x + y) % 7 else ca[4])
    for i in range(16):
        top.put(i, 0, cu[5])
        top.put(i, 15, cu[2])
        top.put(0, i, cu[4])
        top.put(15, i, cu[2])
        top.put(7, i, cu[4])
        top.put(8, i, cu[2])
        top.put(i, 7, cu[4])
        top.put(i, 8, cu[2])
    for x, y, i in ((7, 7, 6), (8, 7, 5), (7, 8, 5), (8, 8, 3)):
        top.put(x, y, am[i])

    bottom = Canvas(16, 16)
    metal(bottom, ca, 0, 0, 15, 15, 'cal-bottom', base=2)
    return {'front': front, 'side': side, 'top': top, 'bottom': bottom}


def export(root: Path) -> list[Path]:
    """apoc-raid's crate look, A 铜箍木箱 (decision 34): ``models/block/container/crate.json`` (#100 moved it there)
    and ``textures/block/loot_container/<face>.png``. The other looks are in containers.py."""
    from .export import assets, model_json
    a = assets(root, 'raid', 'apoc_raid')
    tex = textures('A')
    out = [c.save(a / 'textures/block/loot_container' / f'{n}.png') for n, c in tex.items()]
    m = a / 'models/block/container/crate.json'
    m.write_text(model_json(model({n: f'apoc_raid:block/loot_container/{n}' for n in tex})), encoding='utf-8')
    return out + [m]
