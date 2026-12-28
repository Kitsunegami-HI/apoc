"""How one gets about in the chemical plant, and through how much of its gas (build_chemical_plant.py asks this before it writes anything)."""
from __future__ import annotations

import heapq
import math

from nbt_writer import DIR_VEC, HAND_PASSABLE_DOORS, OPP, boxes_of, collides, walks_through
from room_kit import LOCKED_DOORS, walk


class Gas:
    """Where the sources harm: in a cylinder round each, wherever a part of one standing there is seen from it (ToxicGasSourceBlockEntity.pulse).
    One line to the middle of a man at each of five heights is fewer than the game draws, so this finds a little less than there is."""

    def __init__(self, w, sources) -> None:
        self.w, self.sources, self.known = w, sources, {}

    def __call__(self, x: int, y: int, z: int) -> bool:
        if (x, y, z) not in self.known:
            self.known[x, y, z] = any(self._harms(s, x, y, z) for s in self.sources)
        return self.known[x, y, z]

    def _harms(self, source, x: int, y: int, z: int) -> bool:
        gx, gy, gz, radius, height, _ = source
        if (x - gx) ** 2 + (z - gz) ** 2 > radius ** 2 or y > gy + height or y + 1.62 < gy - .5:
            return False
        eye = (gx + .5, gy + min(1., height * .4), gz + .5)
        return any(self._clear((x + .5, y + up, z + .5), eye) for up in (.05, .4, .8, 1.2, 1.6))

    def _clear(self, a, b) -> bool:
        """Whether nothing solid stands between ``a`` and ``b``."""
        steps = max(1, math.ceil(math.dist(a, b) * 6))
        for k in range(steps + 1):
            p = [a[i] + (b[i] - a[i]) * k / steps for i in range(3)]
            cell = tuple(math.floor(v) for v in p)
            name, props = self.w.get(*cell)[:2]
            if name in HAND_PASSABLE_DOORS or name in LOCKED_DOORS:
                return False
            if not collides(name, props):
                continue
            boxes = boxes_of(name, props)
            if boxes is None:
                return False
            q = [(p[i] - cell[i]) * 16 for i in range(3)]
            if any(all(box[i] <= q[i] <= box[i + 3] for i in range(3)) for box in boxes):
                return False
        return True


def least_gas(w, gas: Gas, start, goals, cut=lambda x, y, z: False) -> tuple[int, int]:
    """The walk from ``start`` to one of ``goals`` that goes through the fewest cells of gas: how many, and how long it is."""
    def through(x, y, z):
        name, props = w.get(x, y, z)[:2]
        return walks_through(w.get, x, y, z) or name in LOCKED_DOORS or props.get("condition") == "broken"
    stands = lambda x, y, z: not cut(x, y, z) and w._has_support(x, y, z) and through(x, y, z) and through(x, y + 1, z)
    goals, best, todo = set(goals), {start: (0, 0)}, [(0, 0, start)]
    while todo:
        harm, far, at = heapq.heappop(todo)
        if (harm, far) > best[at]:
            continue
        if at in goals:
            return harm, far
        x, y, z = at
        for dx, _, dz in DIR_VEC.values():
            for dy in (0, 1, -1):
                n = (x + dx, y + dy, z + dz)
                if not stands(*n) or dy == 1 and not through(x, y + 2, z) or dy == -1 and not through(n[0], y + 1, n[2]):
                    continue
                cost = (harm + gas(*n), far + 1)
                if cost < best.get(n, (1 << 30, 0)):
                    best[n] = cost
                    heapq.heappush(todo, (*cost, n))
    return -1, -1


def beside(w, x: int, y: int, z: int) -> list[tuple[int, int, int]]:
    """Where one may stand to open a box."""
    return [(x + dx, y + dy, z + dz) for dx, _, dz in DIR_VEC.values() for dy in (0, 1, -1)]


def doors_that_open_on_nothing(w, walked) -> list[str]:
    """Every door that hands open has somebody's way on both its sides."""
    wrong = []
    for (x, y, z), (name, props, _) in w.cells.items():
        if name not in HAND_PASSABLE_DOORS or props.get("half") == "upper" or w.get(x, y - 1, z)[0] == name:
            continue
        for way in (props["facing"], OPP[props["facing"]]):
            dx, _, dz = DIR_VEC[way]
            if not any((x + dx, y + dy, z + dz) in walked for dy in (0, 1, -1)):
                wrong.append(f"{name} at {(x, y, z)} opens on nothing to the {way}")
    return wrong


def everywhere(w, start) -> set[tuple[int, int, int]]:
    return walk(w.get, [start], w._has_support)
