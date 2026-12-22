"""apoc-raid's wild nests (野外巢穴): the blocks one out in the open is built of. Flesh for its walls and its ground, bone that
holds it up, a skin over a way through, and the glands that light it, bright and dead. Egg sacs are a loot container's look
(``containers.py``); the veins over all this and the core are ``nest.py``'s, whose colours these share.
"""
from __future__ import annotations

import math
from pathlib import Path

from .nest import LOOK, LOOKS, S, Look
from .palette import ramp
from .px import Canvas, h01, mix

FLESH, GROUND = 4, 3
"""How many pictures of each: which one a block shows is drawn by where it is."""
BONE = ramp('nest_bone', '#6b5f52', '#8f8372', '#b3a893', '#d0c7b3', '#e6dfcf', '#f4f0e4')


def _far(a: tuple[float, float], b: tuple[float, float]) -> tuple[float, float, float]:
    """From ``a`` to ``b`` the shortest way, over the edge if need be."""
    dx, dy = ((b[i] - a[i] + S / 2) % S - S / 2 for i in (0, 1))
    return math.hypot(dx, dy), dx, dy


def flesh(look: Look, seed: int) -> Canvas:
    """A wall of it: folds lying one on another, each lit along its back and dark where the next lies on it. They leave a
    block at the same heights they come in at, and what they do between is each picture's own; in some a vein shows."""
    c = Canvas(S, S)
    folds = ((0.0, 5.5), (5.5, 5.0), (10.5, 5.5))                             # from, and how high
    for x in range(S):
        free = math.sin((x + 0.5) / S * math.pi)                              # nothing at the edges
        for y in range(S):
            shift = free * (2.6 * (h01('kit', seed, 'a') - 0.5) + 1.7 * math.sin(x * 0.55 + 6 * h01('kit', seed, 'b')) * h01('kit', seed, 'c'))
            at = (y + 0.5 + shift) % S
            k, (top, high) = next((k, f) for k, f in enumerate(folds) if f[0] <= at < f[0] + f[1])
            t = (at - top) / high
            i = 1 if t < 0.14 else 3 if t < 0.34 else 4 if t < 0.5 else 3 if t < 0.7 else 2 if t < 0.88 else 0
            pinch = h01('kit', seed, k, x // 3, 'pinch')                      # drawn in here and there
            if free > 0.35 and pinch < 0.16:
                i = max(0, i - 1)
            c.put(x, y, look.flesh[max(0, i - (h01('kit', seed, x, y, 'g') < 0.06 and free > 0.2))])
    if seed % 2:
        for x in range(2, 14):
            y = int(7.5 + 2.2 * math.sin(x * 0.5 + seed) + x * 0.2)
            c.put(x, y, look.glow[1 if h01('kit', seed, x, 'cord') < 0.3 else 0])
    return c


def ground(look: Look, seed: int) -> Canvas:
    """The ground in it, trodden flat: patches of darker and lighter flesh that run on from block to block, with pores and a
    wet shine in them."""
    c, n = Canvas(S, S), 4

    def node(i: int, j: int) -> float:
        i, j = i % n, j % n
        return h01('kit', 'low', 'edge' if 0 in (i, j) else seed, i, j) if (i or j) else 0.5

    for y in range(S):
        for x in range(S):
            fx, fy = (x + 0.5) * n / S, (y + 0.5) * n / S
            i, j = int(fx), int(fy)
            u, v = ((t - int(t)) ** 2 * (3 - 2 * (t - int(t))) for t in (fx, fy))
            rise = (node(i, j) * (1 - u) + node(i + 1, j) * u) * (1 - v) + (node(i, j + 1) * (1 - u) + node(i + 1, j + 1) * u) * v
            c.put(x, y, look.flesh[1 if rise < 0.4 else 2 if rise < 0.62 else 3])
    for k in range(3 + seed):
        x, y = 1 + int(13 * h01('kit', 'pore', seed, k, 'x')), 1 + int(13 * h01('kit', 'pore', seed, k, 'y'))
        c.put(x, y, look.flesh[0])
        c.put(x, y + 1, look.flesh[4 if k == 0 else 3])
    return c


def membrane(look: Look) -> Canvas:
    """A skin one sees through a little, with blood in it."""
    c = Canvas(S, S)
    for y in range(S):
        for x in range(S):
            thin = 0.5 + 0.5 * math.sin((x + 2 * h01('kit', 'skin', y // 3)) / S * math.tau) * math.cos(y / S * math.tau)
            r, g, b = mix(look.flesh[4], look.glow[3], 0.25 + 0.3 * thin)[:3]
            c.put(x, y, (r, g, b, int(150 - 50 * thin)))
    r, g, b = look.glow[0][:3]
    for k, (x, y, dx, dy) in enumerate(((3, 0, 0.55, 1), (S, 9, -1, 0.35))):   # two veins that run on in the next pane, and what forks off them
        for step in range(S):
            px, py = int(x + dx * step + 1.1 * math.sin(step / S * math.tau)) % S, int(y + dy * step + 0.9 * math.sin(step / S * math.tau)) % S
            c.put(px, py, (r, g, b, 215))
            if step in (4, 10):
                for n in range(1, 4):
                    c.put((px + n) % S, (py - n if k else py + n // 2) % S, (r, g, b, 190 - 25 * n))
    return c


def bone() -> tuple[Canvas, Canvas]:
    """A bone's side, along it from top to bottom, and its end."""
    side, end = Canvas(S, S), Canvas(S, S)
    flesh_ = LOOKS[LOOK].flesh
    for y in range(S):
        for x in range(S):
            round_ = 4 - round(abs(x - 6.5) / 2.2)
            i = round_ + 1 - (h01('kit', 'bone', x, y // 5) < 0.15)
            side.put(x, y, BONE[max(1, min(5, i))])
    for x, y0, n in ((5, 2, 4), (9, 9, 5)):                                   # hairlines along it, a shade under what is beside them
        for y in range(y0, y0 + n):
            side.put(x, y, BONE[2])
    for x in range(S):                                                        # what holds it: gristle, up one end of it
        for y in range(S - 1 - round(2.5 * h01('kit', 'gristle', x // 2)), S):
            side.put(x, y, flesh_[2 if y == S - 1 or h01('kit', 'gristle', x, y) < 0.4 else 3])
    for y in range(S):
        for x in range(S):
            d = math.dist((x + 0.5, y + 0.5), (8, 8))
            end.put(x, y, BONE[4] if 2.6 < d else flesh_[2 if d > 1.4 else 1])
    return side, end


def gland(look: Look, lit: bool) -> Canvas:
    """What the bulb of a gland is covered in: blisters full of light, or slack and dull."""
    c = Canvas(S, S)
    points = [(16 * h01('kit', 'gl', k, 'x'), 16 * h01('kit', 'gl', k, 'y')) for k in range(9)]
    for y in range(S):
        for x in range(S):
            near = sorted(_far((x + 0.5, y + 0.5), q)[0] for q in points)
            crease = near[1] - near[0]
            if lit:
                c.put(x, y, look.glow[1] if crease < 0.8 else look.glow[4 if near[0] < 1.1 else 3 if near[0] < 2.3 else 2])
            else:
                c.put(x, y, look.flesh[1] if crease < 0.8 else mix(look.flesh[3], look.glow[0], 0.3 if near[0] < 1.6 else 0.1))
    return c


def _faces(texture: str, uv: list, sides: str = 'north south east west up down') -> dict:
    return {side: {'uv': uv, 'texture': texture} for side in sides.split()}


def gland_model(lit: bool) -> dict:
    """On what is under it: a rim of flesh, and a bulb out of it."""
    bulb = [{'from': [3.5, 1, 3.5], 'to': [12.5, 6, 12.5], 'faces': _faces('#bulb', [0, 0, 9, 5], 'north south east west') | _faces('#bulb', [0, 0, 9, 9], 'up')},
            {'from': [5, 6, 5], 'to': [11, 8.5, 11], 'faces': _faces('#bulb', [5, 8, 11, 10.5], 'north south east west') | _faces('#bulb', [5, 5, 11, 11], 'up')}]
    if lit:
        for el in bulb:
            el['shade'] = False
            el['neoforge_data'] = {'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False}
    rim = {'from': [2, 0, 2], 'to': [14, 2, 14], 'faces': _faces('#rim', [2, 0, 14, 2], 'north south east west') | _faces('#rim', [2, 2, 14, 14], 'up')
           | {'down': {'uv': [2, 2, 14, 14], 'texture': '#rim', 'cullface': 'down'}}}
    return {'parent': 'minecraft:block/block',
            'textures': {'particle': '#bulb', 'rim': 'apoc_raid:block/nest_flesh/0', 'bulb': 'apoc_raid:block/nest_gland/' + ('lit' if lit else 'dull')},
            'elements': [rim] + bulb}


def bone_model() -> dict:
    return {'parent': 'minecraft:block/block', 'textures': {'particle': '#side', 'side': 'apoc_raid:block/nest_bone/side', 'end': 'apoc_raid:block/nest_bone/end'},
            'elements': [{'from': [4, 0, 4], 'to': [12, 16, 12], 'faces': _faces('#side', [3, 0, 11, 16], 'north south east west')
                          | {side: {'uv': [4, 4, 12, 12], 'texture': '#end', 'cullface': side} for side in ('up', 'down')}}]}


def _pane() -> dict:
    """A pane's states, as vanilla's."""
    post = {'apply': {'model': 'apoc_raid:block/nest_membrane/post'}}
    sides = [({'north': 'true'}, 'side', {}), ({'east': 'true'}, 'side', {'y': 90}), ({'south': 'true'}, 'side_alt', {}), ({'west': 'true'}, 'side_alt', {'y': 90}),
             ({'north': 'false'}, 'noside', {}), ({'east': 'false'}, 'noside_alt', {}), ({'south': 'false'}, 'noside_alt', {'y': 90}), ({'west': 'false'}, 'noside', {'y': 270})]
    return {'multipart': [post] + [{'when': when, 'apply': {'model': f'apoc_raid:block/nest_membrane/{part}'} | turn} for when, part, turn in sides]}


def export(root: Path) -> list[Path]:
    from .export import assets, model_json
    out, a, look = [], assets(root, 'raid', 'apoc_raid'), LOOKS[LOOK]

    def write(path: str, obj) -> None:
        file = a / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(model_json(obj), encoding='utf-8', newline='\n')
        out.append(file)

    for name, count, draw in (('nest_flesh', FLESH, flesh), ('nest_ground', GROUND, ground)):
        for i in range(count):
            out.append(draw(look, i).save(a / f'textures/block/{name}/{i}.png'))
            write(f'models/block/{name}/{i}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': f'apoc_raid:block/{name}/{i}'}})
        write(f'blockstates/{name}.json', {'variants': {'': [{'model': f'apoc_raid:block/{name}/{i}'} | ({'y': r} if r else {}) for i in range(count)
                                                            for r in ((0, 90, 180, 270) if name == 'nest_ground' else (0,))]}})
        write(f'models/item/{name}.json', {'parent': f'apoc_raid:block/{name}/0'})

    out.append(membrane(look).save(a / 'textures/block/nest_membrane.png'))
    for part in ('post', 'side', 'side_alt', 'noside', 'noside_alt'):
        write(f'models/block/nest_membrane/{part}.json', {'parent': f'minecraft:block/template_glass_pane_{part}', 'render_type': 'minecraft:translucent',
                                                          'textures': {'pane': 'apoc_raid:block/nest_membrane', 'edge': 'apoc_raid:block/nest_membrane'}})
    write('blockstates/nest_membrane.json', _pane())
    write('models/item/nest_membrane.json', {'parent': 'minecraft:item/generated', 'render_type': 'minecraft:translucent', 'textures': {'layer0': 'apoc_raid:block/nest_membrane'}})

    side, end = bone()
    out += [side.save(a / 'textures/block/nest_bone/side.png'), end.save(a / 'textures/block/nest_bone/end.png')]
    write('models/block/nest_bone.json', bone_model())
    write('blockstates/nest_bone.json', {'variants': {'axis=y': {'model': 'apoc_raid:block/nest_bone'}, 'axis=z': {'model': 'apoc_raid:block/nest_bone', 'x': 90},
                                                      'axis=x': {'model': 'apoc_raid:block/nest_bone', 'x': 90, 'y': 90}}})
    write('models/item/nest_bone.json', {'parent': 'apoc_raid:block/nest_bone'})

    turns = {'up': {}, 'down': {'x': 180}, 'north': {'x': 90}, 'east': {'x': 90, 'y': 90}, 'south': {'x': 90, 'y': 180}, 'west': {'x': 90, 'y': 270}}
    for lit in (True, False):
        name = 'lit' if lit else 'dull'
        out.append(gland(look, lit).save(a / f'textures/block/nest_gland/{name}.png'))
        write(f'models/block/nest_gland/{name}.json', gland_model(lit))
    write('blockstates/nest_gland.json', {'variants': {f'facing={d},lit={str(lit).lower()}': {'model': f'apoc_raid:block/nest_gland/{"lit" if lit else "dull"}'} | turn
                                                       for d, turn in turns.items() for lit in (False, True)}})
    write('models/item/nest_gland.json', {'parent': 'apoc_raid:block/nest_gland/lit'})
    return out
