"""apoc-mobs' ash clot: the step of ash an infected grows to climb on (``block/AshClot``).

Packed ash with what was in it still showing: knuckles and ribs pressed flat, and in a crack or two the violet light the
infected have inside them. The same ashen flesh as the nests' veins, only dry. Three pictures, each turned every way.
"""
from __future__ import annotations

import math
from pathlib import Path

from .nest import LOOKS, _strand
from .px import Canvas, h01

S = 16
PICTURES = 3


def clot(seed: int) -> Canvas:
    look, c = LOOKS['ashen'], Canvas(S, S)
    lumps = [(h01('clot', seed, i, 'x') * S, h01('clot', seed, i, 'y') * S, 2.2 + 1.8 * h01('clot', seed, i, 'r')) for i in range(11)]

    def far(x, y, q):                                                         # over the edges, so that it runs on from block to block
        dx, dy = abs(x - q[0]), abs(y - q[1])
        return math.hypot(min(dx, S - dx), min(dy, S - dy)) / q[2]
    for y in range(S):
        for x in range(S):
            near = sorted((far(x + 0.5, y + 0.5, q), i) for i, q in enumerate(lumps))
            d, gap, grain = near[0][0], near[1][0] - near[0][0], h01('clot', seed, x, y)
            tone = 0 if gap < 0.1 else 1 if gap < 0.28 or d > 1.15 else 3 if (y + 0.5 - lumps[near[0][1]][1] + S / 2) % S - S / 2 < -0.6 else 2
            c.put(x, y, look.flesh[max(0, tone - (grain < 0.12))])
    for k in range(2):                                                        # a finger or a rib, lit from above
        a = (2 + 5 * h01('clot', seed, k, 'ax') + 6 * k, 2 + 11 * h01('clot', seed, k, 'ay'))
        b = (a[0] + 5 * (h01('clot', seed, k, 'bx') - 0.3), a[1] + 7 * (h01('clot', seed, k, 'by') - 0.5))
        for px, py in _strand(('clot', seed, k), a, b, 2):
            x, y = int(px) % S, int(py) % S
            c.put(x, y, look.flesh[4])
            c.put(x, (y + 1) % S, look.flesh[1])
    x, y = int(h01('clot', seed, 'gx') * 10) + 3, int(h01('clot', seed, 'gy') * 10) + 3   # what still glows in it
    for i, (dx, dy) in enumerate(((0, 0), (1, 0), (1, 1), (2, 1))):
        c.put(x + dx, y + dy, look.glow[(2, 1, 1, 0)[i]])
    return c


def export(root: Path) -> list[Path]:
    from .export import assets, model_json
    a, out, models = assets(root, 'mobs', 'apoc_mobs'), [], []

    def write(path: Path, obj) -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(model_json(obj), encoding='utf-8', newline='\n')
        out.append(path)
    for i in range(PICTURES):
        out.append(clot(i).save(a / f'textures/block/ash_clot/{i}.png'))
        write(a / f'models/block/ash_clot/{i}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': f'apoc_mobs:block/ash_clot/{i}'}})
        models += [{'model': f'apoc_mobs:block/ash_clot/{i}', **({'y': t} if t else {})} for t in (0, 90, 180, 270)]
    write(a / 'blockstates/ash_clot.json', {'variants': {'': models}})
    return out
