"""Interior finishes for cabin_wall. The exposed face replaces one side of the original plate."""
from __future__ import annotations

import json
from pathlib import Path

from .palette import ramp
from .px import Canvas, h01, mix

OAK = ramp('honey_oak', '#735036', '#896042', '#a2734e', '#b98758', '#c99966', '#d6ac77', '#e6c491', '#f5dbab')
FLAX = ramp('flax', '#d5be98', '#e7d4b5', '#f2e2c7', '#f9ecd6', '#fff4df', '#fffaed')
SAGE = ramp('sage', '#a3a77d', '#b7b990', '#c9caa6', '#d8d6b6')


def oak() -> Canvas:
    """Recessed joinery. Light from the skylight catches the lower bevel and the top of the plinth."""
    c = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            u = min(x, 15 - x)
            if y < 2:
                i = (1, 3)[y]
            elif y >= 13:
                i = (6, 3, 1)[y - 13]
            elif u < 2 or y in (2, 12):
                i = 5 if y == 2 else 4
            elif u == 2 or y in (3, 11):
                i = 2 if y == 3 or x == 2 else 6
            else:
                i = 3 if y == 4 or x == 3 else 4
            horizontal = y < 3 or y >= 12
            a, b = (x, y) if horizontal else (y, x)
            grain = 0.28 * (h01('oak', b) - 0.5) + 0.48 * (h01('oak', b, a // 4) - 0.5)
            c.put(x, y, mix(OAK[i], OAK[i + (1 if grain > 0 else -1)], abs(grain)))
    return c


def floor(variant: int) -> Canvas:
    """Four oak boards run from the lift into the room. One or two staggered joints per metre."""
    c = Canvas(16, 16)
    joints = ((4, -1, 11, -1), (-1, 9, -1, 3), (12, -1, -1, -1),
              (-1, 3, -1, 10), (-1, -1, 6, -1), (-1, -1, -1, -1))[variant]
    for x in range(16):
        lane, across = divmod(x, 4)
        end = joints[lane]
        for z in range(16):
            # Fine shadow along the seam, a fine sunlit edge, and longer grain through the heartwood.
            v = (0.44, 0.61, 0.47, 0.55)[lane]
            v += (-0.38, 0.13, 0.0, -0.03)[across]
            v += 0.14 * (h01('oak fibre', variant, x, z // 4) - 0.5)
            v += 0.07 * (h01('oak pore', variant, x, z) - 0.5)
            if end >= 0:
                v += 0.10 if z < end else -0.09
                if z == end:
                    v -= 0.39
                elif z == end - 1:
                    v += 0.09
            wood = mix(OAK[4], OAK[7], max(0.0, min(1.0, v)))
            c.put(x, z, mix(wood, FLAX[2], 0.19))
    return c


def paper(finish: str, variant: int = 0) -> Canvas:
    """Fine slubs on uninterrupted linen, without an outline at the block joins."""
    c = Canvas(16, 16)
    for y in range(16):
        for x in range(16):
            thread = h01('linen', x, y, variant)
            grain = (0.13 if x % 3 else 0.0) + (0.1 if y % 4 else 0.0)
            grain += 0.32 * thread + (0.22 if thread > 0.94 else 0)
            c.put(x, y, mix(FLAX[4], FLAX[2], grain))

    if finish == 'rail':
        for x in range(16):
            c.put(x, 13, FLAX[2])
            c.put(x, 14, OAK[7])
            c.put(x, 15, OAK[5 if x % 7 else 4])
    elif finish == 'cornice':
        for y, colour in enumerate((FLAX[0], FLAX[5], FLAX[2], FLAX[4], FLAX[1])):
            c.hline(0, 15, y, colour)
    elif finish == 'sprout':
        # Two small leaves at different heights. Alternate their tilt and position.
        cx, cy = ((7, 7), (9, 9), (6, 10), (10, 6))[variant]
        for dy, line in enumerate(('....12', '23.12.', '.12.2.', '...1..')):
            for dx, tone in enumerate(line):
                if tone != '.':
                    x = cx + (dx - 3) * (-1 if variant % 2 else 1)
                    c.put(x, cy + dy - 2, SAGE[int(tone)])
    return c


def export(assets: Path) -> list[Path]:
    from .export import model_json
    from . import cabin_decor as decor
    prefix = 'apoc_ark:block/cabin_wall'
    paths = []

    def write(rel, data):
        path = assets / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(model_json(data), encoding='utf-8')
        paths.append(path)

    for model, face in [('interior', 'north'), ('deck', 'up'), ('overhead', 'down')]:
        base = json.loads((assets / 'models/block/cabin_wall.json').read_text(encoding='utf-8'))
        base['elements'][0]['faces'][face] = {'uv': [0, 0, 16, 16], 'texture': '#finish', 'cullface': face}
        write(f'models/block/cabin_wall_{model}.json', base)
    states = {'finish=plate': {'model': prefix}}
    for finish, count in [('floor', 6), ('oak', 1), ('rail', 1), ('linen', 2), ('sprout', 4), ('cornice', 1),
                          ('sage', 1), ('sage_rail', 1), ('sage_leaf', 1), ('sage_cornice', 1),
                          ('twilight', 1), ('twilight_rail', 1), ('twilight_star', 1), ('twilight_cornice', 1),
                          ('ivory', 1), ('maple', 4), ('stars', 4)]:
        overhead = finish in ('ivory', 'maple', 'stars')
        names = []
        parent = prefix + ('_deck' if finish == 'floor' else '_overhead' if overhead else '_interior')
        for i in range(count):
            suffix = '_' + finish + (str(i) if i else '')
            if finish == 'floor':
                tile = floor(i)
            elif overhead:
                tile = decor.ceiling(finish, i)
            elif finish.startswith(('sage', 'twilight')):
                tile = decor.fabric(finish)
            elif finish == 'oak':
                tile = oak()
            else:
                tile = paper(finish, i)
            paths.append(tile.save(assets / f'textures/block/cabin_wall{suffix}.png'))
            write(f'models/block/cabin_wall{suffix}.json', {'parent': parent, 'textures': {'finish': prefix + suffix}})
            names.append(prefix + suffix)
        if finish == 'floor' or overhead:
            states['finish=' + finish] = [{'model': name} for name in names]
            continue
        for index, side in enumerate(('north', 'east', 'south', 'west')):
            variants = [{'model': name, 'y': 90 * index} for name in names]
            states[f'facing={side},finish={finish}'] = variants if count > 1 else variants[0]
    paths.extend(decor.details(assets))
    states['finish=pendant'] = {'model': prefix + '_pendant'}
    write('blockstates/cabin_wall.json', {'variants': states})
    return paths
