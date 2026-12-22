"""Generates apoc-raid's wild nests (野外巢穴), which apoc-ark puts into the landing area and moves with each map
(``data/apoc_raid/apoc_ark/moving_structure/nest_{mound,pit}.json``):

  mound  肉丘  a hump of flesh on the ground, 18 across: in by its mouth, the core at the back
  pit    巢坑  a hole in the ground, 24 across and 11 deep: down a ledge round the shaft, the core in the chamber beside it

Both are grown rather than drawn: blobs put together, hollowed by smaller ones, their skins made uneven by noise, so each
``seed`` is another. Everything is of the nest's own blocks (flesh, ground, bone, membrane, gland, egg sac); nothing of
them changes when the core dies but the glands, which go out. The veins are not here: the nest grows them.

What is asserted: the way from outside to the core can be walked, a step up or down at a time; the core has its room; each
egg sac can be got at once its membrane is torn; nothing is open to the ground round it but the mouth.

Run from the repository root: python tools/structures/build_wild_nest.py
"""
from __future__ import annotations

import hashlib
import math
import sys
from collections import deque
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).resolve().parent))

from nbt_writer import StructureBuilder, nbt_int, nbt_list, nbt_string  # noqa: E402

OUT = ROOT / 'apoc-raid/src/main/resources/data/apoc_raid/structure/nest'
VOID, AIR = 'minecraft:structure_void', 'minecraft:air'
FLESH, GROUND, BONE, MEMBRANE, GLAND = (f'apoc_raid:nest_{n}' for n in ('flesh', 'ground', 'bone', 'membrane', 'gland'))
EGG, CORE, SPAWN = 'apoc_raid:loot_container', 'apoc_raid:nest_marker', 'apoc_raid:spawn_marker'
OPEN = {AIR, CORE, SPAWN}
SIDES = {'west': (-1, 0, 0), 'east': (1, 0, 0), 'down': (0, -1, 0), 'up': (0, 1, 0), 'north': (0, 0, -1), 'south': (0, 0, 1)}
Cell = tuple[int, int, int]


def h01(*key) -> float:
    return int.from_bytes(hashlib.blake2b(repr(key).encode(), digest_size=8).digest(), 'big') / 2 ** 64


def noise(seed: int, x: float, y: float, z: float, scale: float = 3.2) -> float:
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


def blob(p: Cell, centre: tuple[float, float, float], radii: tuple[float, float, float]) -> float:
    """How far in ``p`` is: 1 at its middle, 0 at its skin, less outside."""
    return 1 - math.sqrt(sum(((p[i] - centre[i]) / radii[i]) ** 2 for i in range(3)))


class Nest:
    def __init__(self, sx: int, sy: int, sz: int, seed: int):
        self.b, self.seed = StructureBuilder(sx, sy, sz), seed

    def cells(self):
        return ((x, y, z) for x in range(self.b.sx) for y in range(self.b.sy) for z in range(self.b.sz))

    def inside(self, p: Cell) -> bool:
        return 0 <= p[0] < self.b.sx and 0 <= p[1] < self.b.sy and 0 <= p[2] < self.b.sz

    def at(self, p: Cell) -> str:
        return self.b.get(*p)[0] if self.inside(p) else VOID

    def put(self, p: Cell, name: str, props: dict | None = None, nbt: dict | None = None) -> None:
        self.b.set(*p, name, props, nbt)

    # ---- What goes in it.

    def core(self, p: Cell, kind: str) -> None:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                assert self.at((p[0] + dx, p[1] - 1, p[2] + dz)) in (FLESH, GROUND), f'the core at {p} has no ground at {dx, dz}'
                for dy in (0, 1, 2):
                    assert self.at((p[0] + dx, p[1] + dy, p[2] + dz)) == AIR, f'no room for the core at {p}: {dx, dy, dz}'
        self.put(p, CORE, nbt={'nest': nbt_string(f'apoc_raid:{kind}')})

    def monsters(self, about: Cell, least: int, most: int, radius: int = 3) -> None:
        """A spawn marker, as near ``about`` as one of them can stand."""
        p = min((q for q in self.cells() if self.at(q) == AIR and self.at((q[0], q[1] + 1, q[2])) == AIR and self.at((q[0], q[1] - 1, q[2])) in (FLESH, GROUND)),
                key=lambda q: (math.dist(q, about), q))
        assert math.dist(p, about) <= 3, f'no monster stands about {about}'
        self.put(p, SPAWN, nbt={'count': nbt_list(3, [least, most]), 'radius': nbt_int(radius)})

    def pocket(self, inside: Cell, side: str) -> Cell:
        """A pocket off a hollow, in the wall to the ``side`` of ``inside``: two high and two deep, a sac at its back and a
        membrane over it. Where the sac is."""
        dx, _, dz = SIDES[side]
        x, y, z = mouth = next(p for p in ((inside[0] + dx * k, inside[1], inside[2] + dz * k) for k in range(24))
                                 if self.at(p) != AIR or self.at((p[0], p[1] + 1, p[2])) != AIR)
        around = [(a, b, c) for a in (-1, 0, 1) for b in (-1, 0, 1, 2) for c in (0, 1, 2, 3)]
        for a, b, c in around:
            p = (x + dx * c + dz * a, y + b, z + dz * c + dx * a)
            assert self.inside(p), f'the pocket at {mouth} leaves the template at {p}'
            if a == 0 and b in (0, 1) and c < 3:
                self.put(p, MEMBRANE if c == 0 else AIR)
            elif c and self.at(p) != AIR or c == 0 and b in (0, 1) or self.at(p) == VOID:   # what the membrane hangs on, too
                self.put(p, GROUND if b == -1 and a == 0 else FLESH)
        sac = (x + 2 * dx, y, z + 2 * dz)
        facing = {'west': 'east', 'east': 'west', 'north': 'south', 'south': 'north'}[side]
        self.put(sac, EGG, {'facing': facing, 'look': 'egg_sac'}, {'type': nbt_string('apoc_raid:egg_sac')})
        return sac

    def glands(self, many: int, where, key: str, apart: float = 4) -> list[Cell]:
        """That many on walls and ceilings where ``where`` says, apart from one another."""
        spots = []
        for p in self.cells():
            if self.at(p) != AIR or not where(p):
                continue
            for side, d in SIDES.items():
                if side != 'down' and self.at(tuple(p[i] + d[i] for i in range(3))) == FLESH:
                    spots.append((h01(self.seed, key, p, side), p, side))
        put: list[Cell] = []
        for _, p, side in sorted(spots):
            if len(put) < many and all(math.dist(p, q) >= apart for q in put):
                away = {'west': 'east', 'east': 'west', 'north': 'south', 'south': 'north', 'up': 'down'}[side]
                self.put(p, GLAND, {'facing': away, 'lit': 'true'})
                put.append(p)
        assert len(put) == many, f'room for {len(put)} of {many} glands ({key})'
        return put

    def rib(self, points: list[tuple[float, float, float]]) -> None:
        """A bone along ``points``, in whatever cells nothing else is in."""
        cells: list[Cell] = []
        for a, b in zip(points, points[1:]):
            n = max(1, int(4 * math.dist(a, b)))
            for t in range(n + 1):
                c = tuple(int(math.floor(a[i] + (b[i] - a[i]) * t / n + 0.5)) for i in range(3))
                if not cells or cells[-1] != c:
                    cells.append(c)
        # One that only touches the last by an edge would hang there: a cell between.
        whole = [cells[0]]
        for c in cells[1:]:
            last = whole[-1]
            for i in (1, 0, 2):
                if c[i] != last[i]:
                    last = tuple(c[k] if k == i else last[k] for k in range(3))
                    whole.append(last)
        for k, c in enumerate(whole):
            if not self.inside(c) or self.at(c) not in (VOID, AIR):
                continue
            a, b = whole[max(0, k - 1)], whole[min(len(whole) - 1, k + 1)]
            run = [abs(b[i] - a[i]) for i in range(3)]
            self.put(c, BONE, {'axis': 'y' if run[1] >= max(run[0], run[2]) else 'x' if run[0] >= run[2] else 'z'})

    # ---- Whether it will do.

    def ways(self, start: Cell, torn: bool) -> set[Cell]:
        """Wherever one gets to on foot from ``start``: a step up or down at a time, any drop of three; through membranes if torn."""
        free = OPEN | ({MEMBRANE} if torn else set())

        def stands(p: Cell) -> bool:
            return self.at(p) in free and self.at((p[0], p[1] + 1, p[2])) in free | {VOID} and self.at((p[0], p[1] - 1, p[2])) not in free | {VOID}

        assert stands(start), f'nobody stands at {start}: {self.at(start)} on {self.at((start[0], start[1] - 1, start[2]))}'
        seen, todo = {start}, deque([start])
        while todo:
            x, y, z = todo.popleft()
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for dy in (0, 1, -1, -2, -3):
                    p = (x + dx, y + dy, z + dz)
                    if p in seen or not stands(p):
                        continue
                    if dy == 1 and self.at((x, y + 2, z)) not in free | {VOID}:
                        continue
                    if dy < 0 and any(self.at((x + dx, y + k, z + dz)) not in free for k in range(dy, 2) if self.inside((x + dx, y + k, z + dz))):
                        continue
                    seen.add(p)
                    todo.append(p)
        return seen

    def check(self, outside: Cell, core: Cell, sacs: list[Cell], closed) -> None:
        def beside(p: Cell, way: set[Cell]) -> bool:
            return any((p[0] + dx, p[1], p[2] + dz) in way for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)))

        if '--show' in sys.argv:
            show(self)
        way = self.ways(outside, False)
        assert core in way, f'the core at {core} is not to be got to from {outside}'
        # And back: what one drops down one must be able to climb.
        assert outside in self.ways(core, False), 'no way back out'
        torn = self.ways(outside, True)
        for sac in sacs:
            assert not beside(sac, way), f'the sac at {sac} lies open'
            assert beside(sac, torn), f'the sac at {sac} is not to be got to'
        for p in self.cells():
            if self.at(p) in (VOID, FLESH, GROUND, BONE) or not closed(p):
                continue
            for d in SIDES.values():
                q = tuple(p[i] + d[i] for i in range(3))
                assert self.at(q) != VOID, f'open to what is round it at {p}, towards {q}'


def mound(seed: int) -> Nest:
    """The hump: layer 0 is the ground itself; its mouth is to the south (+z)."""
    n = Nest(20, 11, 21, seed)
    hump, hollow = (9.5, 0.5, 9.0), (9.5, 0.8, 8.1)
    for p in n.cells():
        x, y, z = p
        rough = 0.10 * noise(seed, *p)
        out = max(blob(p, hump, (8.8, 8.8, 8.6)), blob(p, (9.5, 0.5, 16.0), (4.2, 5.2, 4.2))) + rough
        hole = max(blob(p, hollow, (5.6, 6.2, 5.8)), blob(p, (9.5, 1.4, 15.0), (2.1, 3.3, 6.2))) + 0.6 * rough
        if y == 0:
            if out > -0.05:
                n.put(p, GROUND)
        elif hole > 0:
            n.put(p, AIR)
        elif out > 0:
            n.put(p, FLESH)
    # What lies round its foot runs out unevenly.
    for x in range(n.b.sx):
        for z in range(n.b.sz):
            if n.at((x, 0, z)) == VOID and blob((x, 0, z), (9.5, 0, 10), (11, 1, 11)) + 0.35 * noise(seed + 9, x, 0, z, 2.2) > 0.05:
                n.put((x, 0, z), GROUND)
    for z in range(15, 21):                                                    # the mouth stays a way in, whatever the noise
        for x in (9, 10):
            n.put((x, 0, z), GROUND)
            for y in (1, 2, 3):
                n.put((x, y, z), AIR)
    core = (9, 1, 6)
    sacs = [n.pocket(m, s) for m, s in (((9, 1, 7 + seed % 2), 'west'), ((10, 1, 9 - seed % 2), 'east'))]
    # Ribs over it from side to side, and a pair of tusks at the mouth.
    for k, z in enumerate((4, 9, 13)):
        lean = 1.5 * (h01(seed, 'rib', k) - 0.5)
        wide = 9.1 * math.sqrt(max(0.2, 1 - ((z - 9.0) / 8.9) ** 2))
        n.rib([(9.5 - math.cos(t) * wide, 0.6 + 8.9 * math.sqrt(max(0.2, 1 - ((z - 9.0) / 8.9) ** 2)) * math.sin(t), z + lean * math.sin(t)) for t in [math.pi * i / 16 for i in range(17)]])
    for x, lean in ((6, -1), (13, 1)):
        n.rib([(x, 1, 19), (x, 4, 19), (x - lean, 6, 20)])
    n.core(core, 'mound')
    n.monsters((9, 1, 12), 1, 3)
    n.glands(6, lambda p: 2 <= p[1] and p[2] < 14 and blob(p, hollow, (6.0, 6.5, 6.1)) > 0, 'in')
    n.glands(2, lambda p: p[1] >= 2 and p[2] >= 15, 'mouth', 3)
    n.check((9, 1, 20), core, sacs, lambda p: p[2] < 15 and blob(p, hollow, (6.0, 6.5, 6.1)) > 0)
    return n


DEEP = 11
"""How many of the pit's layers are under the ground."""


def pit(seed: int) -> Nest:
    """The hole: layer ``DEEP - 1`` is the ground's own top; the shaft to the south-west, the chamber to the north-east of it."""
    n = Nest(24, DEEP + 5, 24, seed)
    shaft, wide = (7.5, 16.0), 5.6
    room = (12.5, 1.6, 10.0)
    low = 1                                                                    # the first layer one stands in, down there

    def flat(p: Cell) -> float:
        return math.dist((p[0], p[2]), shaft)

    for p in n.cells():
        x, y, z = p
        rough = 0.9 * noise(seed, *p)
        round_ = flat(p) + rough * 0.6 - max(0, y - DEEP) * 0.35
        chamber = blob(p, room, (7.0, 5.8, 6.0)) + 0.09 * noise(seed + 5, *p)
        skin = blob(p, room, (8.3, 7.4, 7.3)) + 0.07 * noise(seed + 5, *p)
        if y >= DEEP + 2 and flat(p) > wide + 2.2:
            continue
        if y == 0:
            if round_ < wide + 1.2 or skin > 0:
                n.put(p, GROUND)
        elif y < DEEP + 1 and round_ < wide or y >= DEEP and flat(p) < wide - 0.4 or chamber > 0 and y < DEEP - 2:
            n.put(p, AIR)
        elif y < DEEP and round_ < wide + 1.6 or skin > 0 and y < DEEP - 1:
            n.put(p, FLESH)
        elif y < DEEP + 2 + round(1.2 * noise(seed + 2, x, 0, z, 2.5)) and round_ < wide + 1.8:
            n.put(p, FLESH)                                                    # its lip
    # The ledge: from the ground down round the shaft, a step each time, two wide.
    steps = DEEP - low
    begin, turn = math.radians(100), math.radians(330)
    treads: dict[tuple[int, int], int] = {}
    for x in range(n.b.sx):
        for z in range(n.b.sz):
            d = math.dist((x, z), shaft)
            if not wide - 3.0 <= d <= wide + 0.9:
                continue
            a = (math.atan2(z - shaft[1], x - shaft[0]) - begin) % math.tau
            if a <= turn:
                treads[x, z] = DEEP - 1 - min(steps, int(a / turn * (steps + 1)))
    for (x, z), top in treads.items():
        for y in range(0, top + 1):
            n.put((x, y, z), GROUND if y == top else FLESH)
        for y in range(top + 1, min(top + 4, n.b.sy)):
            if n.at((x, y, z)) != AIR:
                n.put((x, y, z), AIR)
    for x in (8, 9):                                                           # under the ledge, from the shaft's foot into the chamber
        for z in range(9, 16):
            assert treads.get((x, z), 9) >= low + 3, f'the ledge is too low to go under at {(x, z)}'
            n.put((x, 0, z), GROUND)
            for y in range(low, low + 3):
                n.put((x, y, z), AIR)
    for y in range(DEEP, n.b.sy):                                              # where one steps over the lip onto it
        for x, z in ((6, 21), (7, 21), (6, 22), (7, 22), (6, 23), (7, 23)):
            n.put((x, y, z), AIR)
    for x, z in ((6, 21), (7, 21), (6, 22), (7, 22), (6, 23), (7, 23)):
        n.put((x, DEEP - 1, z), GROUND)
    for x, y, z in list(n.cells()):                                            # what is left open to the earth is closed
        if n.at((x, y, z)) == AIR and y < DEEP - 1:
            for d in SIDES.values():
                q = (x + d[0], y + d[1], z + d[2])
                if n.inside(q) and n.at(q) == VOID:
                    n.put(q, FLESH)
    core = (15, low, 9)
    sacs = [n.pocket(m, s) for m, s in (((13 + seed % 2, low, 8), 'north'), ((15 - seed % 2, low, 11), 'south'), ((14, low, 10 + seed % 2), 'east'))]
    for t in (0.15, 0.4, 0.65, 0.9):                                           # fangs round its mouth, bent in over it
        a = begin + turn * t + h01(seed, 'fang', t) * 0.3
        ring = [(shaft[0] + math.cos(a) * r, y, shaft[1] + math.sin(a) * r) for r, y in ((wide + 1.7, DEEP), (wide + 1.6, DEEP + 2), (wide + 0.4, DEEP + 4))]
        n.rib(ring)
    for x, z in ((11, 7), (12, 13)):                                           # what holds the chamber up
        top = next((y for y in range(low, DEEP) if n.at((x, y, z)) != AIR), None)
        if top and top > low + 1:
            n.rib([(x, low, z), (x, top - 1, z)])
    n.core(core, 'pit')
    n.monsters((7, low, 18), 1, 3)
    n.monsters((11, low, 10), 1, 3)
    n.glands(7, lambda p: 2 <= p[1] < DEEP - 2 and blob(p, room, (7.8, 6.2, 6.5)) > 0 and flat(p) > wide + 0.5, 'room')
    n.glands(3, lambda p: 3 <= p[1] < DEEP and flat(p) <= wide + 0.5 and (p[0], p[2]) not in treads, 'shaft', 3)
    n.check((6, DEEP, 23), core, sacs, lambda p: p[1] < DEEP - 2)
    return n


def show(n: Nest) -> None:
    """Its layers and a cut through it, for the eye."""
    signs = {VOID: ' ', AIR: '.', FLESH: '#', GROUND: '=', BONE: 'I', MEMBRANE: '%', GLAND: 'o', EGG: 'E', CORE: 'C', SPAWN: 'm'}
    for y in range(n.b.sy):
        print(f'-- y={y}')
        for z in range(n.b.sz):
            print(''.join(signs[n.at((x, y, z))] for x in range(n.b.sx)))


def main() -> None:
    for name, build in (('mound', mound), ('pit', pit)):
        if '--show' in sys.argv and name not in sys.argv:
            continue
        for seed in range(2):
            n = build(seed + 1)
            n.b.write_nbt(OUT / f'{name}_{seed}.nbt')


if __name__ == '__main__':
    main()
