"""Generates apoc-anomaly's anomaly spots (异象点), which apoc-ark puts into the landing area, two at a time, and moves with
each map (``data/apoc_anomaly/apoc_ark/moving_structure/anomaly_spot.json``). Each is about ten blocks across: an anomaly, what it
has done to the ground, and now and then a relic beside it.

  spot/crusher_{0,1,2}  a death zone over the bowl it has pressed into the ground, a ring of stones that lean in on it, and
                        lumps of the ground hanging over it

The three lowest layers are in the ground, the third its top: "footing": "dug", "depth": 3. What is not written stays as it is.

Run from the repository root: python tools/structures/build_anomaly_spots.py
"""
from __future__ import annotations

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from anomaly_parts import AIR, OUT, anomaly_marker, h01, lump, noise, pick, piece, relic_marker  # noqa: E402
from nbt_writer import StructureBuilder  # noqa: E402

GROUND = 2


def crusher(seed: int) -> StructureBuilder:
    size, high = 13, 14
    b = StructureBuilder(size, high, size)
    mid = size // 2
    for x in range(size):
        for z in range(size):
            out = math.hypot(x - mid, z - mid) + 0.7 * noise((seed, 'edge'), x, 0, z, 2.5)
            if out > 5.6:
                continue
            down = 2 if out < 2.3 else 1 if out < 4.2 else 0
            floor = GROUND - down
            # Pressed the harder the nearer the middle.
            of = pick([('minecraft:polished_deepslate', 3), 'minecraft:deepslate_tiles', 'minecraft:cracked_deepslate_tiles'] if out < 1.6
                      else ['minecraft:cobbled_deepslate', 'minecraft:tuff', 'minecraft:deepslate_tiles'] if out < 3.2
                      else ['minecraft:gravel', 'minecraft:cobblestone', 'minecraft:tuff'] if out < 4.6
                      else [('minecraft:coarse_dirt', 2), 'minecraft:gravel'], seed, x, z)
            b.set(x, floor, z, of)
            for y in range(floor + 1, GROUND + 5):
                b.set(x, y, z, AIR)
    # Stones about it, their tops nearer to it than their feet.
    stones = 5
    for i in range(stones):
        way = (i + 0.35 * h01(seed, 'stone', i)) / stones * math.tau
        for up in range(1 + round(2.4 * h01(seed, 'tall', i)) + 1):
            out = 5.2 - 0.55 * up
            x, z = round(mid + math.cos(way) * out), round(mid + math.sin(way) * out)
            b.set(x, GROUND + up, z, pick(['minecraft:cobbled_deepslate', 'minecraft:deepslate_bricks', 'minecraft:cracked_deepslate_bricks'], seed, i, up))
    anomaly_marker(b, mid, GROUND - 1, mid, 'apoc_anomaly:crusher', at=(0, 1.4, 0))
    # A relic within its reach: a step from where it takes hold.
    way = h01(seed, 'relic') * math.tau
    relic_marker(b, round(mid + math.cos(way) * 3), GROUND, round(mid + math.sin(way) * 3), chance=0.5)
    for i in range(6):
        way, out = (i + h01(seed, 'way', i)) / 6 * math.tau, 1.5 + 3.3 * h01(seed, 'out', i)
        r = 0.6 + 1.1 * h01(seed, 'size', i)
        of = pick([('dirt', 2), 'stone'], seed, 'of', i)
        blocks = lump((seed, 'lump', i), (r, r * 0.8, r), lambda x, y, z, depth, of=of, i=i: 'minecraft:coarse_dirt' if of == 'dirt' and depth < 0.5
                      else pick(['minecraft:cobblestone', 'minecraft:stone', 'minecraft:tuff'], seed, i, x, y, z))
        piece(b, mid + 0.5 + math.cos(way) * out, GROUND + 4.5 + 6 * h01(seed, 'high', i), mid + 0.5 + math.sin(way) * out, blocks,
              turn=(4 + 8 * h01(seed, 'turn', i)) * (1 if h01(seed, 'which', i) > 0.3 else -1), lean=(40 * h01(seed, 'x', i) - 20, 40 * h01(seed, 'z', i) - 20),
              bob=0.15 + 0.2 * h01(seed, 'bob', i), period=5 + 5 * h01(seed, 'period', i))
    return b


if __name__ == '__main__':
    for n in range(3):
        crusher(n + 11).write_nbt(OUT / f'spot/crusher_{n}.nbt')
