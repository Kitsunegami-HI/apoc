"""A continuous glazed roof. The stepped reveal covers the old hull all the way to the outside."""
from __future__ import annotations

from pathlib import Path

from .ark_palette import CHAMPAGNE, IVORY, MILK
from .blockmodel import Block, Tx
from .cabin_wall import FLAX, OAK
from .export import model_json
from .px import Canvas, Colour, h01, mix

BASE = 'apoc_ark:block/cabin_skylight'


def reveal(corner: bool) -> Block:
    """North edge or northwest return, rotated by the blockstate. The pane sits on the oak lip."""
    b = Block(BASE + ('_corner' if corner else ''))

    def trim(t: Tx) -> Colour:
        u = int(min(t.x, t.z) if corner else t.z)
        if t.face in ('south', 'east'):
            u -= 1
        v = min(15, int(t.y))
        fibre = h01('skylight', t.i // 4, t.j)
        if u >= 5:
            if u == 6:
                if v in (5, 6, 14, 15):
                    return CHAMPAGNE[5 if v in (5, 15) else 4]
                if v in (7, 8):
                    return mix(OAK[5], OAK[7], fibre * 0.45)
                return mix(FLAX[3 if v < 13 else 1], IVORY[6], 0.5 + 0.24 * fibre)
            return mix(OAK[4 if v in (4, 8) else 5], OAK[7], fibre * 0.4)
        if t.face == 'down':
            shade = (2, 4, 5, 3, 5)[u]
        else:
            shade = (3, 5, 4, 2, 4, 5, 4, 3, 4, 5, 5, 5, 5, 4, 3, 5)[v]
        return mix(IVORY[shade + 1], FLAX[shade], 0.42 + 0.24 * fibre)

    # Corners have a square central boss, so their two runs stop at its sides.
    start = 12 if corner else 0
    for lo, hi, y in ((0, 3, 0), (3, 5, 1), (5, 6, 3), (6, 7, 5)):
        b.box((start, y, lo), (16, 16, hi), trim, only=('down', 'south', 'up'), shade=False)
        if corner:
            b.box((lo, y, start), (hi, 16, 16), trim, only=('down', 'east', 'up'), shade=False)
    # A pale polished bevel follows the opening, even across the corners.
    def bevel(t: Tx) -> Colour:
        d = int(min(t.x, t.z) if corner else t.z)
        if corner:
            d = min(d, int(t.x + t.z) - 18)
        if d <= 7:
            return (138, 205, 218, 112)
        if d == 8:
            return (240, 255, 255, 148)
        return (178, 230, 243, 52 if d == 9 else 1)

    edge = b.sheet('bevel', layer='minecraft:translucent')
    b.plane((7 if corner else 0, 12.75, 7), (16, 13, 16 if corner else 10), 'down', bevel, sheet=edge, shade=False)
    if not corner:
        return b

    def cheek(t: Tx) -> Colour:
        if t.j in (0, 11, 14):
            return CHAMPAGNE[4 if t.j == 11 else 5]
        return FLAX[4 if t.j in (3, 4, 10, 15) else 2]

    b.box((0, 0.5, 0), (12, 16, 12), cheek, only=('down', 'east', 'south', 'up'), shade=False)
    def bezel(t: Tx) -> Colour:
        if t.face != 'down':
            return (CHAMPAGNE[5], FLAX[3], FLAX[4], CHAMPAGNE[4])[t.j]
        if t.edge == 0:
            return CHAMPAGNE[4]
        return CHAMPAGNE[3] if t.edge == 1 else OAK[2]

    b.box((2, 0.25, 2), (13, 4, 13), bezel, skip=('up',), shade=False)
    star = ('....g....',
            '....o....',
            '...gwg...',
            '..gwwwg..',
            'oowwwwwoo',
            '..gwwwg..',
            '...gwg...',
            '....o....',
            '....g....')

    def light(t: Tx) -> Colour | None:
        return {'g': MILK[2], 'o': MILK[3], 'w': MILK[6]}.get(star[t.j][t.i])

    b.plane((3, 0, 3), (12, 0.25, 12), 'down', light, lit=True)
    return b


def pane(index: int) -> Canvas:
    """Short paired reflections, aligned in world space regardless of the direction of the trim."""
    c = Canvas(16, 16)
    for i in range(16):
        c.hline(0, 15, i, (166, 216, 235, 36))
    # Each accent tapers to a single pixel. Most blocks have no accent.
    for x, y, length in ((), ((3, 4, 8), (4, 8, 4)), ((9, 2, 5),), ((2, 10, 3), (3, 8, 6)),
                          ((3, 2, 4),), ((6, 6, 7), (5, 8, 3)))[index]:
        for k in range(length):
            alpha = 75 if k == 0 or k == length - 1 else 124
            c.put(x + k, y + k, (236, 251, 255, alpha))
            if length > 5 and 1 < k < length - 1:
                c.put(x + k, y + k - 1, (207, 242, 255, 83))
    return c


def export(assets: Path) -> list[Path]:
    paths = []

    def write(rel, data):
        path = assets / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(model_json(data), encoding='utf-8')
        paths.append(path)

    paths.extend(reveal(False).write(assets, 'cabin_skylight'))
    paths.extend(reveal(True).write(assets, 'cabin_skylight_corner'))
    panes = []
    for i, weight in enumerate((22, 1, 1, 1, 1, 1)):
        name = 'cabin_skylight_glass' + (str(i) if i else '')
        paths.append(pane(i).save(assets / f'textures/block/{name}.png'))
        texture = 'apoc_ark:block/' + name
        panes.append({'model': texture, 'weight': weight})
        if i == 0:
            faces = {face: {'uv': [0, 0, 16, 16], 'texture': '#glass'} for face in ('up', 'down')}
            faces['up']['uv'] = [0, 16, 16, 0]
            model = {'parent': 'minecraft:block/block', 'render_type': 'minecraft:translucent',
                     'textures': {'particle': '#glass', 'glass': texture},
                     'elements': [{'from': [0, 13, 0], 'to': [16, 13.5, 16], 'shade': False, 'faces': faces}]}
        else:
            model = {'parent': BASE + '_glass', 'textures': {'glass': texture}}
        write(f'models/block/{name}.json', model)

    parts = [{'when': {'frame': 'glass|north|east|south|west|north_west|north_east|south_east|south_west'}, 'apply': panes}]
    for angle, edge, corner in ((0, 'north', 'north_west'), (90, 'east', 'north_east'),
                                (180, 'south', 'south_east'), (270, 'west', 'south_west')):
        for frame, model in ((edge, BASE), (corner, BASE + '_corner'), ('port_' + edge, 'apoc_ark:block/cabin_port')):
            parts.append({'when': {'frame': frame}, 'apply': {'model': model, 'y': angle}})
    write('blockstates/cabin_skylight.json', {'multipart': parts})
    return paths
