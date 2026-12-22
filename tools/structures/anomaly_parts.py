"""What the scripts that build apoc-anomaly's structures share: the markers, the pieces that hang in the air, and noise.
Directions and places are as the structure is written; the game turns them with it. See docs/anomaly-content.md."""
from __future__ import annotations

import hashlib
import math
from pathlib import Path

from nbt_writer import StructureBuilder, nbt_list

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'apoc-anomaly/src/main/resources/data/apoc_anomaly/structure'
VOID, AIR = 'minecraft:structure_void', 'minecraft:air'
Cell = tuple[int, int, int]
MOST_IN_A_PIECE = 128  # FloatingPiece.MOST


def h01(*key) -> float:
    """The same for the same key, 0 to 1."""
    return int.from_bytes(hashlib.blake2b(repr(key).encode(), digest_size=8).digest(), 'big') / 2 ** 64


def pick(options: list, *key):
    """One of ``options``: each a value, or ``(value, weight)``."""
    pairs = [o if isinstance(o, tuple) else (o, 1) for o in options]
    left = h01('pick', *key) * sum(w for _, w in pairs)
    for value, w in pairs:
        left -= w
        if left < 0:
            return value
    return pairs[-1][0]


def noise(seed, x: float, y: float, z: float, scale: float = 3.2) -> float:
    """Smooth, -1 to 1."""
    p = (x / scale, y / scale, z / scale)
    i = [math.floor(v) for v in p]
    f = [(v - k) ** 2 * (3 - 2 * (v - k)) for v, k in zip(p, i)]
    total = 0.0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[0] if dx else 1 - f[0]) * (f[1] if dy else 1 - f[1]) * (f[2] if dz else 1 - f[2])
                total += w * h01(seed, i[0] + dx, i[1] + dy, i[2] + dz)
    return 2 * total - 1


def anomaly_marker(b: StructureBuilder, x: int, y: int, z: int, anomaly, *, chance: float = 1.0, at=None, radius: float = 0,
                   height: float = 0, area: tuple[Cell, Cell] | None = None, route=(), exit_at=None, exit_turn: float = 0) -> None:
    """An anomaly at (x, y, z) (``AnomalyMarker``). ``anomaly``: a kind's id, or ``[(id, weight), ...]``. ``at``, ``route`` and
    ``exit_at`` are from the middle of the marker's floor; ``area`` from its block, both corners in it."""
    data: dict = {'id': 'apoc_anomaly:anomaly_marker', 'chance': float(chance)}
    data['anomaly'] = anomaly if isinstance(anomaly, str) else [{'id': i, 'weight': w} for i, w in anomaly]
    if at is not None:
        data['at'] = [float(v) for v in at]
    if radius:
        data['radius'] = float(radius)
    if height:
        data['height'] = float(height)
    if area:
        data['area'] = [list(area[0]), list(area[1])]
    if route:
        data['route'] = [[float(v) for v in p] for p in route]
    if exit_at is not None:
        data['exit'] = {'at': [float(v) for v in exit_at], 'turn': float(exit_turn)}
    b.set(x, y, z, 'apoc_anomaly:anomaly_marker', {'facing': 'north', 'waterlogged': 'false'}, data)


def relic_marker(b: StructureBuilder, x: int, y: int, z: int, *, chance: float = 1.0, table: str | None = None) -> None:
    """Where a relic may hang: one of ``table``'s (``apoc_anomaly:relics`` without it)."""
    data: dict = {'id': 'apoc_anomaly:relic_marker', 'chance': float(chance)}
    if table:
        data['loot'] = table
    b.set(x, y, z, 'apoc_anomaly:relic_marker', {'facing': 'north', 'waterlogged': 'false'}, data)


def piece(b: StructureBuilder, x: float, y: float, z: float, blocks: dict[Cell, str | tuple[str, dict[str, str]]], *,
          turn: float = 0, lean: tuple[float, float] = (0, 0), bob: float = 0, period: float = 7) -> None:
    """A piece that hangs with its middle at (x, y, z) (``FloatingPiece``): ``blocks`` by where each is among them."""
    assert 1 <= len(blocks) <= MOST_IN_A_PIECE, len(blocks)
    cells = []
    for at, of in sorted(blocks.items()):
        name, props = of if isinstance(of, tuple) else (of, {})
        state: dict = {'Name': name}
        if props:
            state['Properties'] = dict(props)
        cells.append({'pos': nbt_list(3, list(at)), 'state': state})
    b.entity(x, y, z, {'id': 'apoc_anomaly:floating_piece', 'Rotation': [0.0, 0.0], 'Piece': {
        'blocks': nbt_list(10, cells), 'turn': float(turn), 'lean': [float(v) for v in lean], 'bob': float(bob), 'period': float(period)}})


def lump(seed, radii: tuple[float, float, float], of) -> dict[Cell, str]:
    """An uneven lump: ``of(x, y, z, depth)`` names each block, ``depth`` 0 at its skin to 1 at its middle."""
    r = [math.ceil(v) for v in radii]
    cells = {}
    for x in range(-r[0], r[0] + 1):
        for y in range(-r[1], r[1] + 1):
            for z in range(-r[2], r[2] + 1):
                depth = 1 - math.sqrt(sum((v / k) ** 2 for v, k in zip((x, y, z), radii))) + 0.25 * noise(seed, x, y, z, 1.7)
                if depth > 0:
                    cells[(x, y, z)] = of(x, y, z, depth)
    if not cells:
        cells[(0, 0, 0)] = of(0, 0, 0, 1)
    # Only what hangs together: noise may leave a block beside it.
    todo, whole = [max(cells, key=lambda c: -sum(v * v for v in c))], set()
    while todo:
        c = todo.pop()
        if c in whole or c not in cells:
            continue
        whole.add(c)
        todo += [(c[0] + d[0], c[1] + d[1], c[2] + d[2]) for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))]
    return {c: cells[c] for c in whole}
