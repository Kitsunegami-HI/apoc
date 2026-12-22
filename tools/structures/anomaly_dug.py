"""What the two scripts that build apoc-anomaly's structures dug into the ground share (build_anomaly_well.py and
build_anomaly_corridor.py): who gets where on foot, on what ground they may come to stand, what of the pack's other mods they
name, and things that hang upside down.

Heights: a block at y is from y to y + 1; one stands at the top of what is under them, in halves of a block (a slab).
"""
from __future__ import annotations

import json
import math
from collections import deque
from functools import lru_cache
from typing import Callable, Iterable

from anomaly_parts import AIR, ROOT, VOID, Cell, noise, piece
from nbt_writer import StructureBuilder, nbt_int, nbt_list, nbt_string

FACING = {'west': (-1, 0), 'east': (1, 0), 'north': (0, -1), 'south': (0, 1)}
OPPOSITE = {'west': 'east', 'east': 'west', 'north': 'south', 'south': 'north'}
MARKERS = {'apoc_anomaly:anomaly_marker', 'apoc_anomaly:relic_marker', 'apoc_raid:spawn_marker'}
THROUGH = {AIR, VOID, 'minecraft:light', 'minecraft:tripwire', 'minecraft:tripwire_hook', 'minecraft:lever', *MARKERS}
THROUGH_ENDS = ('_carpet', '_button', '_sign', '_torch', 'pressure_plate', '_door', '_tulip', 'dandelion', 'poppy', 'fern', 'short_grass')
"""What is no hindrance to anybody; a wooden door is opened."""


def through(name: str) -> bool:
    return name in THROUGH or name.endswith(THROUGH_ENDS) and not name.endswith('trapdoor')


# ---- What of the pack's other mods is named: they are not there in the tests, which let any name of theirs by.

@lru_cache(None)
def _states(namespace: str, name: str) -> list[dict[str, str]] | None:
    file = ROOT / f'apoc-{namespace.removeprefix("apoc_")}/src/main/resources/assets/{namespace}/blockstates/{name}.json'
    assert file.is_file(), f'there is no {namespace}:{name}'
    variants = json.loads(file.read_text('utf-8')).get('variants')
    return None if variants is None else [dict(p.split('=') for p in key.split(',') if p) for key in variants]


def check_names(b: StructureBuilder) -> None:
    """Whatever another of the pack's mods is asked for is one of its blocks, with properties its blockstates know, each given."""
    for at, (name, props, _) in b.cells.items():
        namespace, path = name.split(':')
        if namespace in ('minecraft', 'apoc_anomaly'):
            continue
        states = _states(namespace, path)
        if states is None:
            continue
        known = set().union(*states)
        assert not known - {*props}, f'{name} at {at} does not say {known - {*props}}'
        assert any(s.items() <= props.items() for s in states), f'{name} at {at} has no such state: {props}'


def loot(b: StructureBuilder, x: int, y: int, z: int, look: str, facing: str, kind: str | None = None) -> None:
    """One of apoc-raid's containers; what is in it goes by ``kind``, its look's own without it."""
    kind = kind or {'crate': 'junk'}.get(look, look)
    assert (ROOT / f'apoc-raid/src/main/resources/data/apoc_raid/apoc_raid/container_type/{kind}.json').is_file(), kind
    b.set(x, y, z, 'apoc_raid:loot_container', {'facing': facing, 'look': look}, {'id': nbt_string('apoc_raid:loot_container'), 'type': nbt_string(f'apoc_raid:{kind}')})


def monsters(b: StructureBuilder, x: int, y: int, z: int, least: int, most: int, radius: int = 3) -> None:
    b.set(x, y, z, 'apoc_raid:spawn_marker', None, {'id': nbt_string('apoc_raid:spawn_marker'), 'count': nbt_list(3, [least, most]), 'radius': nbt_int(radius)})


# ---- Upside down.

def hung(b: StructureBuilder, ceiling: int, blocks: dict[Cell, str | tuple[str, dict[str, str]]], *, light: int = 0) -> None:
    """Things that stand on the ceiling, whose underside is at ``ceiling``, as if it were the floor: each block by (x, how far
    down, z), where it is seen in the end and facing as it is seen in the end. For the eye only: a floating piece."""
    turned: dict[Cell, str | tuple[str, dict[str, str]]] = {}
    for (x, down, z), of in blocks.items():
        name, props = of if isinstance(of, tuple) else (of, {})
        props = dict(props)
        # Turned over about the x axis: what is north of it is south.
        if props.get('facing') in ('north', 'south'):
            props['facing'] = OPPOSITE[props['facing']]
        north, south = props.get('north'), props.get('south')
        if north is not None:
            props['north'], props['south'] = south, north
        turned[(x, down, -z)] = (name, props)
    # It is lit as the block its middle is in: air on one side of it moves that out of whatever it is in.
    for pad in [(0, 0, 0)] + [tuple(k * v for v in side) for k in range(1, 7) for side in ((0, 1, 0), (1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1))]:
        low, high = [min(min(c[i] for c in blocks), min(c[i] for c in blocks) + pad[i]) for i in range(3)], [max(max(c[i] for c in blocks), max(c[i] for c in blocks) + pad[i]) for i in range(3)]
        at = ((low[0] + high[0] + 1) / 2, ceiling - (low[1] + high[1] + 1) / 2, (low[2] + high[2] + 1) / 2)
        cell = tuple(math.floor(v) for v in at)
        if not solid(b.get(*cell)[0]):
            break
    else:
        raise AssertionError(f'what hangs at {at} would be as dark as the {b.get(*cell)[0]} it is in')
    for corner in (low, high):
        turned.setdefault((corner[0], corner[1], -corner[2]), AIR)
    piece(b, *at, turned, lean=(180, 0))
    if light and b.get(*cell)[0] == AIR:
        b.set(*cell, 'minecraft:light', {'level': str(light), 'waterlogged': 'false'})


# ---- Who gets where.

class Place:
    """A structure, and the ground round it if there is any: what one may stand on, and where one gets from there."""

    def __init__(self, b: StructureBuilder, ground: Callable[[int, int], int] | None = None, round_: int = 0):
        """``ground``: the y of the topmost block of the ground at x, z; ``round_``: how far out of the structure it is looked at."""
        self.b, self.ground, self.round = b, ground, round_
        self._stands: dict[tuple[int, int], list[float]] = {}

    def at(self, x: int, y: int, z: int) -> tuple[str, dict[str, str]]:
        if (x, y, z) in self.b.cells:
            name, props, _ = self.b.get(x, y, z)
            if name != VOID:
                return name, props
        if self.ground is None:
            return VOID, {}
        return ('minecraft:dirt' if y <= self.ground(x, z) else AIR), {}

    def top(self, x: int, y: int, z: int) -> float | None:
        """How high up what is there is to be stood on; None if it is no hindrance."""
        name, props = self.at(x, y, z)
        if through(name):
            return None
        if name.endswith('_slab') and props.get('type') == 'bottom':
            return y + 0.5
        return y + 1

    def bottom(self, x: int, y: int, z: int) -> float:
        name, props = self.at(x, y, z)
        return y + 0.5 if name.endswith('_slab') and props.get('type') == 'top' else y

    def free(self, x: int, z: int, low: float, high: float) -> bool:
        """Whether nothing is in the way there between those heights."""
        for y in range(math.floor(low), math.ceil(high)):
            top = self.top(x, y, z)
            if top is not None and top > low and self.bottom(x, y, z) < high:
                return False
        return True

    def stands(self, x: int, z: int) -> list[float]:
        """The heights one can stand at there."""
        found = self._stands.get((x, z))
        if found is None:
            found = []
            for y in range(-1, self.b.sy + 6):
                top = self.top(x, y, z)
                if top is not None and self.free(x, z, top, top + 1.8):
                    found.append(top)
            self._stands[x, z] = found
        return found

    def reach(self, start: Iterable[tuple[int, float, int]], *, leaps: dict[Cell, list[tuple[int, float, int]]] | None = None, shut: Callable[[int, float, int], bool] = lambda x, y, z: False,
              lift: tuple[int, int, float, int, int] | None = None) -> set[tuple[int, float, int]]:
        """Wherever one gets from ``start`` on foot, a step of a block at most up or down each time.

        ``leaps``: from standing in a cell (as (x, y, z)) one is elsewhere: black clouds. ``shut``: where one must not be
        (and be alive). ``lift``: (x, z, radius, foot, top) of an inverted column, which takes whoever steps in to wherever
        is beside it.
        """
        todo, seen = deque(), set()

        def add(p: tuple[int, float, int]) -> None:
            if p not in seen and not shut(*p):
                seen.add(p)
                todo.append(p)

        lifted = False
        for p in start:
            assert p[1] in self.stands(p[0], p[2]), f'nobody stands at {p}: only at {self.stands(p[0], p[2])}'
            add(p)
        while todo:
            x, y, z = todo.popleft()
            for to in (leaps or {}).get((x, math.floor(y), z), ()):
                add(to)
            if lift and not lifted and math.hypot(x - lift[0], z - lift[1]) <= lift[2] + 1 and lift[3] - 1 <= y <= lift[4]:
                lifted = True
                far = math.ceil(lift[2] + 1)
                for a in range(-far, far + 1):
                    for c in range(-far, far + 1):
                        if math.hypot(a, c) <= lift[2] + 1:
                            for top in self.stands(lift[0] + a, lift[1] + c):
                                if lift[3] - 1 <= top <= lift[4]:
                                    add((lift[0] + a, top, lift[1] + c))
            for dx, dz in FACING.values():
                a, c = x + dx, z + dz
                if self.outside(a, c):
                    continue
                for top in self.stands(a, c):
                    if abs(top - y) <= 1 and self.free(a, c, top, max(top, y) + 1.8) and self.free(x, z, y, max(top, y) + 1.8):
                        add((a, top, c))
        return seen

    def outside(self, x: int, z: int) -> bool:
        return not (-self.round <= x < self.b.sx + self.round and -self.round <= z < self.b.sz + self.round)

    def edge(self) -> list[tuple[int, float, int]]:
        """Where one comes from: the outermost ring of the ground."""
        r = self.round
        return [(x, float(self.ground(x, z) + 1), z) for x in range(-r, self.b.sx + r) for z in range(-r, self.b.sz + r)
                if x in (-r, self.b.sx + r - 1) or z in (-r, self.b.sz + r - 1)]


def grounds(size: int, surface: int, most: int = 4) -> dict[str, Callable[[int, int], int]]:
    """The kinds of ground a structure that is dug may be put into: level, sloping any way, a hollow, a hump, and rough, none higher
    in one place than in another by more than ``most``; ``surface`` is the height most of it is at the middle of (the median)."""
    mid = (size - 1) / 2

    def of(shape: Callable[[float, float], float]) -> Callable[[int, int], int]:
        cells = [round(shape(x - mid, z - mid)) for x in range(size) for z in range(size)]
        median = sorted(cells)[len(cells) // 2]
        assert max(cells) - min(cells) <= most
        low, high = min(cells), max(cells)

        # Beyond it the ground goes on as at its edge.
        return lambda x, z: surface + min(high, max(low, round(shape(min(max(x, 0), size - 1) - mid, min(max(z, 0), size - 1) - mid)))) - median

    found = {'level': of(lambda x, z: 0)}
    for way in range(8):
        a = way / 8 * math.tau
        wide = mid * (abs(math.cos(a)) + abs(math.sin(a)))
        found[f'slope {way * 45}'] = of(lambda x, z, a=a, wide=wide: (x * math.cos(a) + z * math.sin(a)) / wide * most / 2)
    found['hollow'] = of(lambda x, z: min(most, math.hypot(x, z) / mid * most * 0.9))
    found['hump'] = of(lambda x, z: -min(most, math.hypot(x, z) / mid * most * 0.9))
    for seed in range(4):
        found[f'rough {seed}'] = of(lambda x, z, seed=seed: noise(('ground', seed), x, 0, z, 9) * most * 0.5)
    return found


def check_closed(b: StructureBuilder, below: int) -> None:
    """Nothing it has hollowed out lower than ``below`` is open to the ground round it: there may be water, or a cave."""
    for (x, y, z), (name, _, _) in b.cells.items():
        if y >= below or not (name in THROUGH or not solid(name)) or name == VOID:
            continue
        for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            q = (x + dx, y + dy, z + dz)
            assert q in b.cells and b.get(*q)[0] != VOID, f'{name} at {(x, y, z)} is open to what is round it, at {q}'


NOT_WHOLE = ('_stairs', '_slab', '_wall', '_fence', '_pane', '_bars', 'trapdoor', 'lantern', 'chain', 'candle', '_head', '_skull', 'campfire', 'lectern', 'end_rod', 'cauldron', 'loot_container', 'bell',
             'glass', '_bed', 'azalea', 'anvil', 'pot', 'grindstone', 'stonecutter', 'brewing_stand', 'repeater', 'comparator')


def solid(name: str) -> bool:
    """Whether it fills all of its block, as far as anything built here goes."""
    return not through(name) and (name == 'minecraft:sea_lantern' or 'potted' not in name and not name.endswith(NOT_WHOLE)) and not name.startswith('apoc_facility:')


def check_anomalies_free(b: StructureBuilder) -> None:
    """Where each anomaly's middle is there is room for it."""
    for (x, y, z), (name, _, nbt) in b.cells.items():
        if name != 'apoc_anomaly:anomaly_marker' or 'area' in nbt:
            continue
        at = nbt.get('at', [0, 0.5, 0])
        for p in ([at, *nbt.get('route', [])]):
            cell = (math.floor(x + 0.5 + p[0]), math.floor(y + p[1]), math.floor(z + 0.5 + p[2]))
            assert cell in b.cells and through(b.get(*cell)[0]), f'the {nbt["anomaly"]} of {(x, y, z)} is in {b.get(*cell)[0]} at {cell}'


def show(b: StructureBuilder, layers: Iterable[int] | None = None) -> None:
    """Its layers, for the eye."""
    for y in layers if layers is not None else range(b.sy):
        print(f'-- y={y}')
        for z in range(b.sz):
            print(f'{z:2} ' + ''.join(sign(b.get(x, y, z)[0]) for x in range(b.sx)))


def sign(name: str) -> str:
    if name in (VOID, AIR):
        return ' ' if name == VOID else '.'
    if name in MARKERS:
        return {'anomaly_marker': 'A', 'relic_marker': 'R', 'spawn_marker': 'm'}[name.split(':')[1]]
    if name.startswith('apoc_'):
        return 'E'
    if name == 'minecraft:light':
        return ','
    return '=' if name.endswith('_slab') else '/' if name.endswith('_stairs') else 'D' if name.endswith('_door') else 'i' if not solid(name) else '#'
