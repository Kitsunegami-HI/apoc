"""What the two structures that hang in the air are made with (build_anomaly_floating_tower.py, build_anomaly_still_street.py).

A thing is written whole and straight first, as it stood before (``Model``); then taken apart: a ``Shard`` is a part of it and
how that hangs, turned any way at all (``Turn``) or bent along its length (``Bend``). Each cell in the air looks up where in the thing it was, so what is left
of a wall, a floor or a number painted across four storeys is still that, however it leans. Near a ``Pull`` the cells look
further out: what is there is drawn in towards it.

Then what is walked on is gone over as a player would (``Air.walk``): a step or a jump up of one block at most, a jump over a gap
of three at most, nothing further down than three; an inverted column takes whoever is at it to its top, or lets them down to
its foot; a black cloud to its exit. Nothing here counts on a floating piece, which cannot be stood on."""
from __future__ import annotations

import heapq
import json
import math
from collections import deque
from functools import lru_cache

from anomaly_parts import AIR, OUT, ROOT, VOID, anomaly_marker, h01, noise, pick, piece, relic_marker
from nbt_writer import StructureBuilder, auto_connect_cells, nbt_int, nbt_list, nbt_string

Cell = tuple[int, int, int]
Point = tuple[float, float, float]
Block = tuple[str, dict]
SIDES = ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))
WAYS = {'north': (0, 0, -1), 'south': (0, 0, 1), 'east': (1, 0, 0), 'west': (-1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}
NAMES = {v: k for k, v in WAYS.items()}
BACK = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east', 'up': 'down', 'down': 'up'}
MARKERS = ('apoc_anomaly:anomaly_marker', 'apoc_anomaly:relic_marker', 'apoc_raid:spawn_marker')
MOST_BLOCKS = 30000
AROUND = [(dx, dy, dz) for dx in range(-4, 5) for dy in range(-4, 5) for dz in range(-4, 5)]
JUMPS = [(dx, dz) for dx in range(-4, 5) for dz in range(-4, 5) if (dx, dz) != (0, 0) and math.hypot(max(0, abs(dx) - 1), max(0, abs(dz) - 1)) <= 3]
FALLS = ('_powder', 'minecraft:sand', 'minecraft:red_sand', 'minecraft:gravel', 'minecraft:anvil', 'minecraft:scaffolding', 'minecraft:pointed_dripstone')


def of(name: str, **props) -> Block:
    """A block by name, of the game's own if it does not say whose."""
    return (name if ':' in name else f'minecraft:{name}', {k: str(v).lower() if isinstance(v, bool) else str(v) for k, v in props.items()})


def add(a, b) -> tuple:
    return tuple(p + q for p, q in zip(a, b))


# ---- What it was.

class Model:
    """A thing as it stood: blocks by cell, with air where it is hollow; and what stands about in it."""

    def __init__(self) -> None:
        self.cells: dict[Cell, Block] = {}

    def set(self, x: int, y: int, z: int, block: Block | str | None) -> None:
        if block is None:
            self.cells.pop((x, y, z), None)
        else:
            self.cells[(x, y, z)] = of(block) if isinstance(block, str) else block

    def fill(self, a: Cell, b: Cell, block) -> None:
        """``block``: one, or what gives one for each cell."""
        for x in range(min(a[0], b[0]), max(a[0], b[0]) + 1):
            for y in range(min(a[1], b[1]), max(a[1], b[1]) + 1):
                for z in range(min(a[2], b[2]), max(a[2], b[2]) + 1):
                    self.set(x, y, z, block(x, y, z) if callable(block) else block)

    def solid(self, c: Cell) -> bool:
        return self.cells.get(c, (AIR, {}))[0] != AIR


# ---- How a part of it hangs.

def _times(a, b):
    return tuple(tuple(sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)) for i in range(3))


class Turn:
    """Turned about ``about`` (in the thing) and hung with that at ``to`` (in the air): ``yaw`` round, then leaning about x and
    about z, in degrees; ``over`` is upside down (half a turn about x)."""

    def __init__(self, about: Point, to: Point, yaw: float = 0, lean: tuple[float, float] = (0, 0), over: bool = False) -> None:
        self.about, self.to, self.over = about, to, over
        y, x, z = math.radians(yaw), math.radians(lean[0] + (180 if over else 0)), math.radians(lean[1])
        ry = ((math.cos(y), 0, math.sin(y)), (0, 1, 0), (-math.sin(y), 0, math.cos(y)))
        rx = ((1, 0, 0), (0, math.cos(x), -math.sin(x)), (0, math.sin(x), math.cos(x)))
        rz = ((math.cos(z), -math.sin(z), 0), (math.sin(z), math.cos(z), 0), (0, 0, 1))
        self.m = _times(ry, _times(rx, rz))

    def there(self, p: Point) -> Point:
        d = [p[i] - self.about[i] for i in range(3)]
        return tuple(self.to[i] + sum(self.m[i][k] * d[k] for k in range(3)) for i in range(3))

    def back(self, w: Point) -> Point:
        d = [w[i] - self.to[i] for i in range(3)]
        return tuple(self.about[i] + sum(self.m[k][i] * d[k] for k in range(3)) for i in range(3))

    def way(self, d: Cell) -> tuple[float, float, float]:
        return tuple(sum(self.m[i][k] * d[k] for k in range(3)) for i in range(3))

    def upside(self, at: Point) -> bool:
        """Whether what is at ``at`` (of the thing) hangs upside down."""
        return self.over

    def bounds(self, box: tuple[Cell, Cell]) -> list[Point]:
        """Points all of the box lies between, as it hangs."""
        a, b = box
        return [self.there(tuple((b[i] + 1 if k >> i & 1 else a[i]) for i in range(3))) for k in range(8)]

    def flat(self, facing: str, at: Point | None = None) -> str:
        """Which of the four sides ``facing`` is nearest to, as it hangs."""
        x, _, z = self.way(WAYS[facing])
        return ('east' if x > 0 else 'west') if abs(x) >= abs(z) else ('south' if z > 0 else 'north')

    @lru_cache(maxsize=None)
    def _state(self, name: str, props: tuple) -> Block:
        p = dict(props)
        if p.get('facing') in ('up', 'down') and self.over:
            p['facing'] = BACK[p['facing']]
        elif p.get('facing') in ('north', 'south', 'east', 'west'):
            p['facing'] = self.flat(p['facing'])
        if p.get('axis') in ('x', 'z'):
            p['axis'] = 'x' if self.flat('east' if p['axis'] == 'x' else 'south') in ('east', 'west') else 'z'
        if self.over and name == 'minecraft:hanging_roots':
            return ('minecraft:dead_bush', {})
        if self.over:
            for key, turned in (('half', {'top': 'bottom', 'bottom': 'top'}), ('type', {'top': 'bottom', 'bottom': 'top'})):
                if key in p:
                    p[key] = turned.get(p[key], p[key])
        return (name, p)

    def state(self, block: Block, at: Point | None = None) -> Block:
        name, props = self._state(block[0], tuple(sorted(block[1].items())))
        return (name, dict(props))


class Bend:
    """Something long, bent: what was straight along x runs along a line that rises and falls, and may be twisted about it.
    ``start`` is where (0, 0, ``mid``) of the thing has come to; ``runs`` are how long each stretch of it is and by how many
    degrees that one turns upwards; ``rise`` is how steep it sets out; ``twist`` and ``sway`` give, by how far along, how many
    degrees it is rolled to the south and how far it has moved there."""
    over = False

    def __init__(self, start: Point, mid: float, runs: list[tuple[float, float]], rise: float = 0, twist=lambda s: 0.0, sway=lambda s: 0.0) -> None:
        self.start, self.mid, self.twist, self.sway = start, mid, twist, sway
        self.runs = []
        s, x, y, a = 0.0, start[0], start[1], math.radians(rise)
        for long, turn in runs:
            k = math.radians(turn) / long
            self.runs.append((s, long, x, y, a, k))
            if k:
                x, y = x + (math.sin(a + k * long) - math.sin(a)) / k, y + (math.cos(a) - math.cos(a + k * long)) / k
            else:
                x, y = x + math.cos(a) * long, y + math.sin(a) * long
            s, a = s + long, a + k * long

    def _run(self, s: float):
        return next((r for r in self.runs if s < r[0] + r[1]), self.runs[-1]) if s >= 0 else self.runs[0]

    def steep(self, s: float) -> float:
        """How it runs at ``s``, in radians: a quarter turn is straight up."""
        s0, _, _, _, a, k = self._run(s)
        return a + k * (s - s0)

    def there(self, p: Point) -> Point:
        s0, _, x, y, a, k = self._run(p[0])
        d, roll = p[0] - s0, math.radians(self.twist(p[0]))
        b = a + k * d
        x, y = (x + (math.sin(b) - math.sin(a)) / k, y + (math.cos(a) - math.cos(b)) / k) if k else (x + math.cos(a) * d, y + math.sin(a) * d)
        t = p[2] - self.mid
        h, t = p[1] * math.cos(roll) - t * math.sin(roll), p[1] * math.sin(roll) + t * math.cos(roll)
        return (x - math.sin(b) * h, y + math.cos(b) * h, self.start[2] + t + self.sway(p[0]))

    def back(self, w: Point) -> Point:
        best = (math.inf, (-99.0, 0.0))
        for s0, long, x, y, a, k in self.runs:
            if k:
                side = 1 if k > 0 else -1
                vx, vy = w[0] - (x - math.sin(a) / k), w[1] - (y + math.cos(a) / k)
                h = 1 / k - side * math.hypot(vx, vy)
                b = math.atan2(vx * side, -vy * side)
                b += math.tau * round((a + k * long / 2 - b) / math.tau)
                d = (b - a) / k
            else:
                d, h = (w[0] - x) * math.cos(a) + (w[1] - y) * math.sin(a), (w[1] - y) * math.cos(a) - (w[0] - x) * math.sin(a)
            out = max(0.0, -d, d - long)
            if (out, abs(h)) < (best[0], abs(best[1][1])) or out == 0 and best[0] == 0 and abs(h) < abs(best[1][1]):
                best = (out, (s0 + d, h))
        s, h = best[1]
        roll, t = math.radians(self.twist(s)), w[2] - self.start[2] - self.sway(s)
        return (s, h * math.cos(roll) + t * math.sin(roll), t * math.cos(roll) - h * math.sin(roll) + self.mid)

    def way(self, d: Cell, at: Point) -> tuple[float, float, float]:
        b, roll = self.steep(at[0]), math.radians(self.twist(at[0]))
        h, t = d[1] * math.cos(roll) - d[2] * math.sin(roll), d[1] * math.sin(roll) + d[2] * math.cos(roll)
        return (d[0] * math.cos(b) - h * math.sin(b), d[0] * math.sin(b) + h * math.cos(b), t)

    def upside(self, at: Point) -> bool:
        return self.way((0, 1, 0), at)[1] < -0.6

    def bounds(self, box: tuple[Cell, Cell]) -> list[Point]:
        a, b = box
        return [self.there((a[0] + (b[0] + 1 - a[0]) * i / 24, y, z)) for i in range(25) for y in (a[1], b[1] + 1) for z in (a[2], b[2] + 1)]

    def flat(self, facing: str, at: Point | None = None) -> str:
        x, _, z = self.way(WAYS[facing], at)
        return ('east' if x > 0 else 'west') if abs(x) >= abs(z) else ('south' if z > 0 else 'north')

    def _turned(self, facing: str, at: Point) -> str:
        v = self.way(WAYS[facing], at)
        i = max(range(3), key=lambda k: abs(v[k]))
        return NAMES[tuple((1 if v[i] > 0 else -1) if k == i else 0 for k in range(3))]

    def state(self, block: Block, at: Point | None = None) -> Block:
        name, props = block[0], dict(block[1])
        up = self._turned('up', at)
        if up == 'up':
            return (name, props)                                               # it runs along x as it was: no side of it has changed
        if name.endswith(WHOLE_ONLY):
            # On its side it is none that there is: what it is made of, whole.
            return of(WHOLE.get(name, 'minecraft:air')) if up != 'down' or name.endswith(('_carpet', '_sign', '_door', '_bed')) else (name, _over(props, lambda f: self._turned(f, at)))
        if name in UPRIGHT or 'potted_' in name:
            return (AIR, {})
        if 'facing' in props:
            to = self._turned(props['facing'], at)
            props['facing'] = to if to not in ('up', 'down') or name in ('minecraft:barrel', 'minecraft:lightning_rod') else 'north'
        if 'axis' in props:
            props['axis'] = {'east': 'x', 'west': 'x', 'up': 'y', 'down': 'y', 'south': 'z', 'north': 'z'}[self._turned({'x': 'east', 'y': 'up', 'z': 'south'}[props['axis']], at)]
        if name.endswith('lantern') and 'hanging' in props:
            return (AIR, {})
        return (name, props)


UPRIGHT = {'minecraft:brewing_stand', 'minecraft:grindstone', 'minecraft:hanging_roots', 'minecraft:cauldron', 'minecraft:lantern', 'minecraft:soul_lantern'}
WHOLE_ONLY = ('_slab', '_stairs', '_wall', '_carpet', '_sign', '_door', '_trapdoor', '_bed', '_button', '_pressure_plate')
WHOLE = {f'minecraft:{a}_{k}': f'minecraft:{b}' for a, b in {
    'smooth_stone': 'smooth_stone', 'andesite': 'andesite', 'polished_andesite': 'polished_andesite', 'smooth_quartz': 'smooth_quartz', 'brick': 'bricks', 'stone_brick': 'stone_bricks',
    'spruce': 'spruce_planks', 'oak': 'oak_planks', 'dark_oak': 'dark_oak_planks', 'birch': 'birch_planks', 'cobblestone': 'cobblestone', 'polished_blackstone': 'polished_blackstone',
    'stone': 'stone', 'mangrove': 'mangrove_planks', 'warped': 'warped_planks'}.items() for k in ('slab', 'stairs', 'wall')}


def _over(props: dict, turned) -> dict:
    out = dict(props)
    if 'facing' in out:
        out['facing'] = turned(out['facing'])
    for key in ('half', 'type'):
        if out.get(key) in ('top', 'bottom'):
            out[key] = 'bottom' if out[key] == 'top' else 'top'
    return out


class Pull:
    """Something at ``at`` that all round it is drawn to: at ``reach`` not at all, next to it by ``by`` blocks; nothing is left
    within ``clear`` of it."""

    def __init__(self, at: Point, reach: float, by: float, clear: float) -> None:
        self.at, self.reach, self.by, self.clear = at, reach, by, clear

    def far(self, w: Point) -> float:
        return math.dist(w, self.at)

    def came_from(self, w: Point) -> Point:
        d = self.far(w)
        if d >= self.reach or d < 1.0e-6:
            return w
        out = self.by * (1 - d / self.reach) ** 1.6 / d
        return tuple(w[i] + (w[i] - self.at[i]) * out for i in range(3))


class Shard:
    """A part of ``model``: the cells ``within`` says yes to (how far inside it a point is, more than 0 in it), hung by ``turn``."""

    def __init__(self, name: str, model: Model, box: tuple[Cell, Cell], turn: Turn, *, rough: float = 1.0, without=(), seed=0) -> None:
        self.name, self.model, self.box, self.turn, self.rough, self.without, self.seed = name, model, box, turn, rough, without, seed

    def within(self, p: Point) -> float:
        a, b = self.box
        inside = min(min(p[i] - a[i], b[i] + 1 - p[i]) for i in range(3))
        if inside < 1.8 and self.rough:
            inside += self.rough * noise((self.seed, self.name), *p, 2.3)
        for (a, b) in self.without:
            out = max(max(a[i] - p[i], p[i] - b[i] - 1) for i in range(3))
            inside = min(inside, out + (0.7 * self.rough * noise((self.seed, self.name, 'w'), *p, 2.3) if self.rough else 0))
        return inside


# ---- What it is now.

class Air:
    """What hangs in the air, and what is about it."""

    def __init__(self, seed, size: tuple[int, int, int] = (48, 48, 48)) -> None:
        self.seed, self.size = seed, size
        self.b = StructureBuilder(*size)
        self.shards: dict[str, Shard] = {}
        self.of: dict[Cell, tuple[str, Cell]] = {}     # whose a cell is, and where in the thing it was
        self.pulls: list[Pull] = []
        self.keep: set[Cell] = set()                   # stays open: shafts, ways through
        self.links: list[tuple[str, list[Cell], list[Cell]]] = []
        self.pieces: list[tuple[Point, float]] = []
        self.columns: list[dict] = []
        self.clouds: list[tuple[Point, Cell]] = []
        self._stands: dict[Cell, float | None] = {}    # what is known of where one can stand, and get to from there, until something is put there
        self._steps: dict[Cell, list[Cell]] = {}
        self.deadly: list[tuple[Point, float]] = []    # where nobody walks: no way that is counted on may lead through
        self.count = {'pieces': 0, 'loot': 0, 'spawn': 0, 'relics': 0, 'anomalies': []}

    # -- Cells.

    def holds(self, c) -> bool:
        return all(0 <= c[i] < self.size[i] for i in range(3))

    def name(self, c: Cell) -> str:
        return self.b.cells[c][0] if c in self.b.cells else VOID

    def block(self, c: Cell) -> Block:
        return self.b.cells[c][:2] if c in self.b.cells else (VOID, {})

    def empty(self, c: Cell) -> bool:
        return self.name(c) in (VOID, AIR)

    def put(self, c: Cell, block: Block | str, tag: dict | None = None) -> None:
        name, props = of(block) if isinstance(block, str) else block
        self.b.set(*c, name, props, tag)
        for dy in (1, 0, -1, -2):
            self._stands.pop((c[0], c[1] + dy, c[2]), None)
        if self._steps:
            for near in AROUND:
                self._steps.pop((c[0] + near[0], c[1] + near[1], c[2] + near[2]), None)

    def hollow(self, a: Cell, b: Cell) -> None:
        """Nothing is to be put there from now on."""
        for x in range(min(a[0], b[0]), max(a[0], b[0]) + 1):
            for y in range(min(a[1], b[1]), max(a[1], b[1]) + 1):
                for z in range(min(a[2], b[2]), max(a[2], b[2]) + 1):
                    if self.holds((x, y, z)):
                        self.keep.add((x, y, z))

    def shaft(self, x: int, z: int, y0: int, y1: int, r: float) -> None:
        """The room a column takes up is to stay open."""
        k = math.ceil(r)
        for dx in range(-k, k + 1):
            for dz in range(-k, k + 1):
                if math.hypot(max(0, abs(dx) - 0.5), max(0, abs(dz) - 0.5)) < r - 0.05:
                    self.hollow((x + dx, y0, z + dz), (x + dx, y1, z + dz))

    # -- Shards.

    def hang(self, s: Shard) -> Shard:
        """Puts a shard there: what is in the way of an earlier one, or of what is to stay open, is not."""
        self.shards[s.name] = s
        corners = s.turn.bounds(s.box)
        lo = [max(-3, math.floor(min(c[i] for c in corners)) - 4) for i in range(3)]
        hi = [min(self.size[i] + 2, math.ceil(max(c[i] for c in corners)) + 4) for i in range(3)]
        lost = cut = 0
        for x in range(lo[0], hi[0] + 1):
            for y in range(lo[1], hi[1] + 1):
                for z in range(lo[2], hi[2] + 1):
                    c, w = (x, y, z), (x + 0.5, y + 0.5, z + 0.5)
                    if any(p.far(w) < p.clear for p in self.pulls):
                        continue
                    for p in self.pulls:
                        w = p.came_from(w)
                    was = s.turn.back(w)
                    at = tuple(math.floor(v) for v in was)
                    block = s.model.cells.get(at)
                    if block is None or s.within(was) <= 0:
                        continue
                    if block[0] == AIR:
                        if self.name(c) == VOID and self.holds(c):
                            self.put(c, AIR)
                            self.of[c] = (s.name, at)
                        continue
                    if not self.holds(c):
                        cut += 1
                        continue
                    if c in self.keep:
                        continue
                    if not self.empty(c) or self.name(c) == AIR and self.of.get(c, (s.name,))[0] != s.name:
                        lost += 1
                        continue
                    self._put_as(c, s.turn.state(block, was))
                    self.of[c] = (s.name, at)
        # The template ends at its edges as if cut with a knife: nothing much of it may get that far.
        assert cut <= 12, f'{cut} blocks of {s.name} are outside'
        s.lost = lost
        return s

    def _put_as(self, c: Cell, block: Block) -> None:
        """A sign has what it says among its properties, in a thing."""
        name, props = block
        if 'text' in props:
            props = dict(props)
            text = props.pop('text')
            self.put(c, (name, props), {'id': 'minecraft:sign', 'is_waxed': 1, 'front_text': {'has_glowing_text': 1, 'color': 'white', 'messages': ['""', f'"{text}"', '""', '""']}})
        else:
            self.put(c, block)

    def at(self, shard: str, p: Point) -> Cell:
        """The cell that ``p``'s (a cell's of the thing) has come to."""
        w = self.shards[shard].turn.there(tuple(v + 0.5 for v in p))
        return tuple(math.floor(v) for v in w)

    def foot(self, shard: str, p: Point, near: float = 2.6) -> Cell:
        """Where one stands nearest to ``p`` of a shard: the cell their feet are in."""
        return self.stand(self.at(shard, p), near)

    def _bare(self, c: Cell) -> bool:
        """Whether there is nothing in it but what one stands on."""
        return self.empty(c) or bool(self.stands(c))

    def stand(self, w: Cell, near: float = 2.6) -> Cell:
        k = math.ceil(near)
        spots = [(math.dist(c, w), c) for dx in range(-k, k + 1) for dy in range(-k, k + 1) for dz in range(-k, k + 1)
                 for c in [(w[0] + dx, w[1] + dy, w[2] + dz)] if math.dist(c, w) <= near and self.stands(c) is not None and self._bare(c)]
        assert spots, f'nobody stands about {w}'
        return min(spots)[1]

    # -- What it is torn by.

    def torn(self, s: Shard, floor: set[str], bars: float = 0.3, stubs: dict[str, tuple[str, ...]] | None = None, small_: float = 0.28) -> None:
        """Where the thing went on and the shard does not: rods stick out of its ``floor`` (names), and edges crumble into
        smaller blocks of the same (``stubs``)."""
        mine = [c for c, (n, _) in self.of.items() if n == s.name and not self.empty(c)]
        for c in sorted(mine):
            name = self.name(c)
            for side in SIDES:
                out = add(c, side)
                if not self.holds(out) or not self.empty(out) or out in self.keep or self.of.get(out, ('',))[0] == s.name:
                    continue
                was = tuple(math.floor(v) for v in s.turn.back(tuple(v + 0.5 for v in out)))
                if not s.model.solid(was):
                    continue
                if side[1] == 0 and name in floor and h01(self.seed, 'rod', c, side) < bars:
                    rod = of('chain', axis='x' if side[0] else 'z')
                    for k in range(1, 2 + (h01(self.seed, 'long', c, side) < 0.4)):
                        far = add(c, tuple(v * k for v in side))
                        if self.holds(far) and self.empty(far) and far not in self.keep:
                            self.put(far, rod)
                    break
                small = (stubs or {}).get(name)
                if small and h01(self.seed, 'stub', c) < small_:
                    self.put(c, self._stub(pick(list(small), self.seed, 'which', c), side))
                    break

    def through(self, shard: str, p: Point, q: Point) -> None:
        """A way through from ``p`` to ``q`` of a shard (cells of the thing, one's feet in them) stays one as it leans: what has
        got into it is taken out, and nothing is put there."""
        n = math.ceil(math.dist(p, q) * 3)
        over, along = self.shards[shard].turn.upside(p), p[2] == q[2]
        for i in range(3 * n + 3):
            # As wide as a body: a slanting row of single cells is no way through.
            side = (i % 3 - 1) * 0.4
            on = [a + (b - a) * (i // 3) / n for a, b in zip(p, q)]
            w = self.shards[shard].turn.there((on[0] + 0.5 + (0 if along else side), on[1] + (0.65 if over else 0.35), on[2] + 0.5 + (side if along else 0)))
            c = tuple(math.floor(v) for v in w)
            under = add(c, (0, -1, 0))
            if self.of.get(under, ('',))[0] == shard and not self.empty(under) and top_of(*self.block(under)) != 1:
                self.put(under, self.shards[shard].turn.state(self.shards[shard].model.cells[self.of[under][1]], self.of[under][1]))
            for dy in range(3):
                at = add(c, (0, dy, 0))
                if self.of.get(at, ('',))[0] == shard and not self.empty(at) and (dy or (self.of[at][1][1] < max(p[1], q[1]) + 1 if over else self.of[at][1][1] > min(p[1], q[1]) - 1)):
                    self.put(at, AIR)
                if dy < 2 and self.empty(at):
                    self.keep.add(at)

    def _stub(self, name: str, open_: Cell) -> Block:
        if name.endswith('_slab'):
            return of(name, type='top' if open_[1] < 0 else 'bottom')
        if name.endswith('_stairs'):
            # Its high side away from where it is torn.
            return of(name, facing=NAMES[tuple(-v for v in open_)] if open_[1] == 0 else pick(['north', 'south', 'east', 'west'], self.seed, open_, name), half='top' if open_[1] < 0 else 'bottom')
        return of(name)

    # -- Things that stand about.

    def thing(self, shard: str, p: Point, blocks: list[tuple[Cell, Block]], facing: str = 'south', *, least: float = 1.0) -> bool:
        """Something standing at ``p`` of a shard, turned as it is but upright, or hanging from what was its floor if that is
        over it now. ``blocks``: by where each is from ``p``, to its right (x), up (y) and behind it (z), as it faces south
        (its front to +z, so behind is less). Nothing if there is no room or nothing under it."""
        turn = self.shards[shard].turn
        down = 1 if turn.upside(p) else -1
        f = turn.flat(facing, p)
        quarter = ['south', 'west', 'north', 'east'].index(f)
        base = self.at(shard, p)
        for _ in range(3):
            if self.empty(base) and not self.empty(add(base, (0, down, 0))):
                break
            base = add(base, (0, -down if not self.empty(base) else down, 0))
        cells = []
        for (x, y, z), block in blocks:
            for _ in range(quarter):
                x, z = -z, x
            cells.append((add(base, (x, y * -down, z)), y, self._turned(block, quarter, down > 0)))
        held = sum(1 for c, y, _ in cells if y == 0 and self.holds(add(c, (0, down, 0))) and not self.empty(add(c, (0, down, 0))))
        if any(not self.holds(c) or not self.empty(c) or c in self.keep or self.of.get(c, (shard,))[0] != shard for c, _, _ in cells) or held < least * sum(1 for _, y, _ in cells if y == 0):
            return False
        for c, _, (block, tag) in cells:
            self.put(c, block, tag)
        return True

    @staticmethod
    def _turned(block, quarter: int, over: bool):
        name, props = block[0], dict(block[1])
        tag = block[2] if len(block) > 2 else None
        ring = ['south', 'west', 'north', 'east']
        if props.get('facing') in ring:
            props['facing'] = ring[(ring.index(props['facing']) + quarter) % 4]
        if quarter % 2 and props.get('axis') in ('x', 'z'):
            props['axis'] = 'z' if props['axis'] == 'x' else 'x'
        if over:
            if name.endswith('_slab') or name.endswith('_stairs') or name.endswith('_trapdoor'):
                key = 'type' if name.endswith('_slab') else 'half'
                props[key] = {'top': 'bottom', 'bottom': 'top'}.get(props.get(key, 'bottom'), 'top')
            elif name.endswith('lantern'):
                props['hanging'] = 'false' if props.get('hanging') == 'true' else 'true'
        return (name, props), tag

    def loot(self, c: Cell, kind: str, look: str, facing: str, base: int | None = None) -> None:
        """A container of apoc-raid's: ``kind`` of its container types, seen as ``look``."""
        tag = {'id': 'apoc_raid:loot_container', 'type': nbt_string(f'apoc_raid:{kind}')}
        if base:
            tag['components'] = {'apoc_raid:loot': {'base': nbt_int(base)}}
        assert self.empty(c), f'a container in {self.name(c)} at {c}'
        self.put(c, of('apoc_raid:loot_container', facing=facing, look=look), tag)
        self.count['loot'] += 1
        self.links.append(('loot', [c], []))

    def level(self, w: Cell, near: float = 3) -> Cell:
        """The nearest cell on a whole block with nothing in it nor over it: where something can be put down."""
        k = math.ceil(near)
        spots = [(math.dist(c, w), c) for dx in range(-k, k + 1) for dy in range(-k, k + 1) for dz in range(-k, k + 1)
                 for c in [(w[0] + dx, w[1] + dy, w[2] + dz)] if math.dist(c, w) <= near and c not in self.keep and self.empty(c) and self.stands(c) == 0]
        assert spots, f'nothing can be put down about {w}'
        return min(spots)[1]

    def chest(self, shard: str, p: Point, kind: str, look: str, facing: str, base: int | None = None) -> Cell:
        """A container where ``p`` of a shard is now, its front the way ``facing`` has turned."""
        c = self.level(self.at(shard, p))
        self.loot(c, kind, look, self.shards[shard].turn.flat(facing, p), base)
        return c

    def monsters(self, c: Cell, least: int, most: int, radius: int = 3, chance: float = 1) -> None:
        assert self.stands(c) == 0 and self.empty(c), f'no monster stands at {c}'
        self.put(c, 'apoc_raid:spawn_marker', {'id': 'apoc_raid:spawn_marker', 'count': nbt_list(3, [least, most]), 'radius': nbt_int(radius), 'chance': float(chance)})
        self.count['spawn'] += 1

    def relic(self, c: Cell, chance: float) -> None:
        assert self.empty(c), f'a relic in {self.name(c)} at {c}'
        relic_marker(self.b, *c, chance=chance)
        self.count['relics'] += 1
        self.links.append(('relic', [c], []))

    def anomaly(self, c: Cell, kind: str, **more) -> None:
        assert self.empty(c), f'a marker in {self.name(c)} at {c}'
        anomaly_marker(self.b, *c, f'apoc_anomaly:{kind}', **more)
        self.count['anomalies'].append(kind)
        if kind == 'crusher':
            x, y, z = more.get('at') or (0, 0, 0)
            self.deadly.append(((c[0] + 0.5 + x, c[1] + y, c[2] + 0.5 + z), more.get('radius') or 1.6))
            self._stands.clear()
            self._steps.clear()

    # -- Ways from one to another.

    def column(self, x: int, z: int, out: int, r: float = 1.5, foot: int | None = None, carve: bool = False) -> None:
        """An inverted column that lets out at the height ``out`` (the cell one's feet are in there); its foot at the height
        ``foot``, or on the ground under it all."""
        low = 0 if foot is None else foot
        k = math.ceil(r)
        for dx in range(-k, k + 1):
            for dz in range(-k, k + 1):
                if math.hypot(max(0, abs(dx) - 0.5), max(0, abs(dz) - 0.5)) >= r - 0.05:
                    continue
                for y in range(low, out + 3):
                    c = (x + dx, y, z + dz)
                    if self.holds(c):
                        assert carve or self.empty(c), f'the column at {x, z} is blocked at {c} by {self.name(c)} ({self.of.get(c)})'
                        self.put(c, AIR)
                        self.keep.add(c)
        if foot is None:
            anomaly_marker(self.b, x, out, z, 'apoc_anomaly:inverted_column', at=(0, 0, 0), radius=r, height=1)
            # Its marker is where it lets out, its foot wherever the ground is.
            self.b.cells[(x, out, z)][2]['grounded'] = True
        else:
            assert not self.empty((x, foot - 1, z)), f'the column at {x, z} stands on nothing at {foot}'
            anomaly_marker(self.b, x, foot, z, 'apoc_anomaly:inverted_column', at=(0, 0, 0), radius=r, height=out - foot + 1)
        self.count['anomalies'].append('inverted_column' + ('_grounded' if foot is None else ''))
        self.columns.append({'x': x, 'z': z, 'r': r, 'out': out, 'foot': foot})

    def tread(self, x: int, y: float, z: int, wide: tuple[int, int], top: Block, slab: Block, under, key) -> None:
        """A piece of floor to step on, its middle at x, z, its top at ``y`` (a half will do); its corners are missing here and
        there, never all of a side."""
        w, d = wide
        for dx in range(w):
            for dz in range(d):
                corner = dx in (0, w - 1) and dz in (0, d - 1) and w > 2 and d > 2
                if corner and h01(self.seed, key, dx, dz) < 0.4:
                    continue
                c = (x - (w - 1) // 2 + dx, math.ceil(y) - 1, z - (d - 1) // 2 + dz)
                if not self.holds(c) or not self.empty(c) or c in self.keep:
                    continue
                self.put(c, slab if y % 1 else top)
                self.of[c] = ('tread', c)
                low = add(c, (0, -1, 0))
                if h01(self.seed, key, 'u', dx, dz) < 0.55 and self.holds(low) and self.empty(low) and low not in self.keep and not y % 1:
                    self.put(low, under(low))
                    self.of[low] = ('tread', low)

    def treads(self, a: Cell, b: Cell, top: Block, slab: Block, under, *, gap: float = 1.6, wide: int = 2) -> None:
        """Pieces of floor from where one stands at ``a`` to where one stands at ``b``."""
        ha, hb = a[1] + self.stands(a), b[1] + self.stands(b)
        flat = math.hypot(b[0] - a[0], b[2] - a[2])
        n = max(1, round((flat - gap) / (wide + gap)))
        while abs(hb - ha) / (n + 1) > 1:
            n += 1
        # A little off the straight line, each to its own side: nobody laid these.
        off = (-(b[2] - a[2]) / flat, (b[0] - a[0]) / flat)
        for i in range(1, n + 1):
            t = i / (n + 1)
            aside = 0.9 * (h01(self.seed, a, b, 'aside', i) - 0.5) * (1 if n > 1 else 0)
            y = round(2 * (ha + (hb - ha) * t)) / 2
            self.tread(round(a[0] + (b[0] - a[0]) * t + off[0] * aside), y, round(a[2] + (b[2] - a[2]) * t + off[1] * aside), (wide, wide + (h01(self.seed, a, b, 'w', i) < 0.4)),
                       top, slab, under, (a, b, i))

    # -- The same, but where is looked for.

    def about(self, c: Cell) -> set[Cell]:
        """All one can walk to and back from ``c``, by nothing but one's feet."""
        out = self.walk([c], columns=False, clouds=False)
        return {q for q in out if c in out} if len(out) < 2 else out

    def reaches(self, a: Cell, b: Cell) -> bool:
        """Whether one walks from ``a`` to ``b`` without going far out of the way."""
        lo, hi = [min(p, q) - 3 for p, q in zip(a, b)], [max(p, q) + 3 for p, q in zip(a, b)]
        seen, todo = {a}, [(math.dist(a, b), a)]
        while todo:
            _, c = heapq.heappop(todo)
            if c == b:
                return True
            for to in self.steps(c):
                if to not in seen and all(lo[i] <= to[i] <= hi[i] for i in range(3)):
                    seen.add(to)
                    heapq.heappush(todo, (math.dist(to, b), to))
        return False

    def _kept(self):
        return dict(self.b.cells), dict(self.of), set(self.keep), list(self.columns), dict(self.count, anomalies=list(self.count['anomalies'])), dict(self._stands), dict(self._steps)

    def _again(self, was) -> None:
        self.b.cells, self.of, self.keep, self.columns, self.count = dict(was[0]), dict(was[1]), set(was[2]), list(was[3]), dict(was[4], anomalies=list(was[4]['anomalies']))
        self._stands, self._steps = dict(was[5]), dict(was[6])

    def join(self, a: Cell, b: Cell, top: Block, slab: Block, under=None, *, gap: float = 1.6, wide: int = 2, steep: float = 2.4, tries: int = 60, near: Point | None = None) -> None:
        """Pieces of floor between where ``a`` stands and where ``b`` does, there and back: where the two come nearest, or as
        near as there is room to ``near``."""
        one, other = self.about(a), self.about(b)
        if b in one and a in other:
            return
        if near:
            one, other = ({c for c in places if math.dist(c, near) < 11} for places in (one, other))
        # What one gets to from both, by a drop, brings neither to the other.
        one, other = one - other or one, other - one or other
        off = (lambda p, q: 0) if near is None else (lambda p, q: 0.8 * math.dist([(v + w) / 2 for v, w in zip(p, q)], near))
        pairs = sorted((math.hypot(p[0] - q[0], p[2] - q[2]) + 1.5 * abs(p[1] - q[1]) + 2 * h01(self.seed, 'join', p, q) + off(p, q), p, q) for p in one for q in other
                       if 2 <= math.hypot(p[0] - q[0], p[2] - q[2]) and math.hypot(p[0] - q[0], p[2] - q[2]) >= steep * abs(p[1] - q[1]))
        was, tried = self._kept(), []
        for far, p, q in pairs:
            if any(math.dist(p, r) < 1.5 and math.dist(q, s) < 1.5 for r, s in tried):
                continue
            tried.append((p, q))
            self.treads(p, q, top, slab, under or (lambda c: top), gap=gap, wide=wide)
            if self.reaches(p, q) and self.reaches(q, p) and b in self.about(a) and a in self.about(b):
                print(f'  treads from {p} to {q}')
                return
            self._again(was)
            if len(tried) > tries:
                break
        raise AssertionError(f'no treads from {a} to {b}: {len(one)} and {len(other)} places, {len(pairs)} pairs, nearest {pairs[:1]}')

    def _blocked(self, x: int, z: int, y0: int, y1: int, r: float) -> int:
        """How many blocks are in the way of a column there; as good as all of them where it would leave the template, or run
        into another."""
        k, n = math.ceil(r), 0
        for o in self.columns:
            if math.hypot(o['x'] - x, o['z'] - z) < o['r'] + r + 1 and (o['foot'] or 0) - 1 <= y1 and y0 - 1 <= o['out'] + 2:
                return 999
        for dx in range(-k, k + 1):
            for dz in range(-k, k + 1):
                if math.hypot(max(0, abs(dx) - 0.5), max(0, abs(dz) - 0.5)) < r - 0.05:
                    if not self.holds((x + dx, 0, z + dz)):
                        return 999
                    n += sum(1 for y in range(y0, min(y1, self.size[1] - 1) + 1) if not self.empty((x + dx, y, z + dz)))
        return n

    def raise_to(self, b: Cell, near: tuple[float, float], a: Cell | None = None, r: float = 1.5, most: int = 20) -> None:
        """A column that lets out where ``b`` stands, as near ``near`` (x, z) as there is room: from where ``a`` stands, or without
        it from the ground. Up to ``most`` blocks that stick out into it are broken off."""
        other, one = self.about(b), self.about(a) if a else set()
        d = math.ceil(r - 0.5) + 1
        spots = []
        for q in other:
            for side in ('north', 'south', 'east', 'west'):
                x, z = q[0] + WAYS[side][0] * d, q[2] + WAYS[side][2] * d
                spots.append((math.dist((x, z), near), x, z, q))
        was = self._kept()
        for _, x, z, q in sorted(spots):
            foot = 0
            if a:
                foot = next((y + 1 for y in range(q[1] - 2, -1, -1) if self.holds((x, y, z)) and not self.empty((x, y, z))), 0)
                if foot == 0 or q[1] - foot < 3 or not any(math.dist(p, (x, foot, z)) <= r + 1.2 for p in one):
                    continue
            n = self._blocked(x, z, foot, q[1] + 2, r)
            if n <= most:
                self.column(x, z, q[1], r, foot if a else None, carve=True)
                if self.stands(q) is not None and b in self.about(q) and (not a or self.stands(a) is not None and any(self.by_column(self.columns[-1], p) for p in self.about(a))):
                    print(f'  a column at {x, z} from {foot if a else "the ground"} to {q}, {n} blocks broken off')
                    return
                self._again(was)
        raise AssertionError(f'no room for a column to {b} about {near}')

    def raise_at(self, b: Cell, x: int, z: int, r: float = 1.5) -> None:
        """A column from the ground at just ``x``, ``z``, as high as lets out where ``b`` stands."""
        there, was = self.about(b), self._kept()
        for y in sorted({c[1] for c in there if math.hypot(c[0] - x, c[2] - z) < r + 2}, reverse=True):
            self.column(x, z, y, r, None, carve=True)
            if there & set(self.out_of(self.columns[-1])):
                print(f'  a column at {x, z} from the ground to {y}')
                return
            self._again(was)
        raise AssertionError(f'a column at {x, z} does not let out by {b}')

    def link(self, a: Cell, b: Cell, near: Point, top: Block, slab: Block, under) -> None:
        """A way from where ``a`` stands to where ``b`` does: the one there is, or treads, or a column about ``near``."""
        if b in self.walk([a]) and a in self.walk([b]):
            return
        try:
            self.join(a, b, top, slab, under, tries=20)
        except AssertionError:
            self.lift(a, b, near, top, slab, under)

    def lift(self, a: Cell, b: Cell, near: Point, top: Block, slab: Block, under, r: float = 1.5, most: int = 16) -> None:
        """A column from a piece of floor of its own, about ``near``, up to where ``b`` stands, and what leads to that piece
        from where ``a`` does."""
        d = math.ceil(r - 0.5) + 1
        spots = sorted({(math.dist((q[0] + WAYS[s][0] * d, y, q[2] + WAYS[s][2] * d), near), q[0] + WAYS[s][0] * d, y, q[2] + WAYS[s][2] * d, q)
                        for q in self.about(b) for s in ('north', 'south', 'east', 'west') for y in range(round(near[1]) - 2, round(near[1]) + 3) if q[1] - y >= 3})
        was, why = self._kept(), 'no room'
        for far, x, y, z, q in spots[:400]:
            if self._blocked(x, z, y, q[1] + 2, r) > most or self._blocked(x, z, y - 1, y - 1, r) > 3:
                continue
            for dx in range(-1, 2):
                for dz in range(-1, 2):
                    self.put((x + dx, y - 1, z + dz), top)
                    self.of[(x + dx, y - 1, z + dz)] = ('tread', (x, y, z))
            self.column(x, z, q[1], r, y, carve=True)
            try:
                assert self.stands(q) is not None and b in self.about(q) and self.stands(a) is not None
                self.join(a, (x, y, z), top, slab, under, tries=20)
                print(f'  a column at {x, z} from {y} to {q}')
                return
            except AssertionError as e:
                why = e
                self._again(was)
        raise AssertionError(f'no lift from {a} to {b} about {near}: {why}')

    def clouds_between(self, a: Cell, b: Cell, step_a: Cell, step_b: Cell) -> None:
        """Two black clouds, over the floors at ``a`` and ``b``, each leading to where one stands beside the other: ``step_a``
        and ``step_b``."""
        compass = lambda c, d: math.degrees(math.atan2(d[0] - c[0], c[2] - d[2]))      # north 0, east 90
        for here, step, there, out in ((a, step_a, b, step_b), (b, step_b, a, step_a)):
            up = self.stands(here) or 0
            assert self.stands(out) is not None and math.dist(out, there) >= 2, f'nobody steps out of a cloud at {out}, by {there}'
            ball = (here[0] + 0.5, here[1] + up + 1.2, here[2] + 0.5)
            self.anomaly(here, 'black_cloud', at=(0, up + 1.2, 0), exit_at=(out[0] - here[0], out[1] - here[1] + self.stands(out), out[2] - here[2]),
                         exit_turn=round(compass(there, out) - compass(step, here)) % 360)
            self.clouds.append((ball, out))

    def fly(self, points: list[Point], r: float = 0.9) -> list[Point]:
        """A way round through ``points`` and back to the first, for something of radius ``r`` that touches nothing: straight from
        one to the next where there is room, round what is in the way where there is not."""
        near = [d for d in ((x, y, z) for x in range(-2, 3) for y in range(-2, 3) for z in range(-2, 3)) if math.sqrt(sum(max(0, abs(v) - 0.5) ** 2 for v in d)) < r]
        known: dict[Cell, bool] = {}

        def fits(c: Cell) -> bool:
            if c not in known:
                known[c] = self.holds(c) and all(self.empty(add(c, d)) or not self.holds(add(c, d)) for d in near)
            return known[c]

        def straight(p: Cell, q: Cell) -> bool:
            n = max(1, math.ceil(math.dist(p, q) * 3))
            return all(fits(tuple(round(p[i] + (q[i] - p[i]) * k / n) for i in range(3))) for k in range(n + 1))

        stops = []
        for p in points:
            c = tuple(math.floor(v) for v in p)
            free_ = [q for q in ((c[0] + dx, c[1] + dy, c[2] + dz) for dx in range(-3, 4) for dy in range(-3, 4) for dz in range(-3, 4)) if fits(q)]
            assert free_, f'nothing flies about {p}'
            stops.append(min(free_, key=lambda q: (math.dist(q, c), q)))
        way: list[Cell] = []
        for p, q in zip(stops, stops[1:] + stops[:1]):
            came, todo = {p: None}, [(math.dist(p, q), 0.0, p)]
            while todo:
                _, so_far, c = heapq.heappop(todo)
                if c == q:
                    break
                for d in SIDES:
                    to = add(c, d)
                    if to not in came and fits(to):
                        came[to] = c
                        heapq.heappush(todo, (so_far + 1 + math.dist(to, q), so_far + 1, to))
            assert q in came, f'nothing flies from {p} to {q}'
            leg = [q]
            while came[leg[-1]] is not None:
                leg.append(came[leg[-1]])
            leg.reverse()
            at = 0
            while at < len(leg) - 1:
                way.append(leg[at])
                at = next(k for k in range(len(leg) - 1, at, -1) if k == at + 1 or straight(leg[at], leg[k]))
        return [tuple(v + 0.5 for v in c) for c in way]

    def lightning(self, marker: Cell, points: list[Point]) -> list[Point]:
        """A ball lightning that goes round through ``points`` for ever."""
        way = self.fly(points)
        from_ = (marker[0] + 0.5, marker[1], marker[2] + 0.5)
        self.anomaly(marker, 'ball_lightning', at=[way[0][i] - from_[i] for i in range(3)], route=[[p[i] - from_[i] for i in range(3)] for p in way])
        print(f'  ball lightning: {len(way)} corners, {sum(math.dist(p, q) for p, q in zip(way, way[1:] + way[:1])):.0f} round')
        return way

    def ladder(self, x: int, z: int, y0: int, y1: int, facing: str, post: Block) -> None:
        """A ladder from the cell ``y0`` to ``y1``, on whatever is behind it, and on a post where nothing is."""
        d = WAYS[BACK[facing]]
        for y in range(y0, y1 + 1):
            c, back = (x, y, z), (x + d[0], y, z + d[2])
            if top_of(*self.block(back)) is None or self.name(back).endswith(('_slab', '_stairs')):
                self.put(back, post)
            self.put(c, of('ladder', facing=facing))
            self.keep.add(c)

    # -- Whether it can be walked.

    def stands(self, c: Cell) -> float | None:
        """How far over the floor of the cell ``c`` one stands whose feet are in it: 0 on a whole block under it, 0.5 on a half
        one in it; None if nobody can."""
        if c not in self._stands:
            self._stands[c] = self._stand_in(c)
        return self._stands[c]

    def _stand_in(self, c: Cell) -> float | None:
        for at, r in self.deadly:
            if math.dist((c[0] + 0.5, min(max(c[1], at[1]), c[1] + 1.8), c[2] + 0.5), at) < r + 0.4:
                return None
        height = floor_of(*self.block(c))
        if height is None or height > 0.6:
            return None
        if height == 0:
            under = top_of(*self.block(add(c, (0, -1, 0))))
            if under is None or under < 0.9:
                return None
        if not free(*self.block(add(c, (0, 1, 0)))) or height > 0.2 and not free(*self.block(add(c, (0, 2, 0)))):
            return None
        return height

    def walk(self, start: list[Cell], *, columns: bool = True, clouds: bool = True) -> set[Cell]:
        """Everywhere one gets to from ``start``."""
        seen, todo = set(start), deque(start)

        def go(c: Cell) -> None:
            if c not in seen:
                seen.add(c)
                todo.append(c)

        while todo:
            c = todo.popleft()
            for to in self.steps(c):
                go(to)
            if columns:
                for k in self.columns:
                    if self.by_column(k, c):
                        for to in self.out_of(k):
                            go(to)
            if clouds:
                for at, out in self.clouds:
                    if math.dist((c[0] + 0.5, c[1] + 0.9, c[2] + 0.5), at) < 1.3 + 0.9:
                        go(out)
        return seen

    def by_column(self, k: dict, c: Cell) -> bool:
        """Whether one standing at ``c`` can step into a column."""
        flat = math.hypot(c[0] - k['x'], c[2] - k['z'])
        return flat <= k['r'] + 1.6 and (0 if k['foot'] is None else k['foot']) - 1 <= c[1] <= k['out'] + 1

    def out_of(self, k: dict) -> list[Cell]:
        """Where one gets from in a column: out at its top; or down in it, crouched, and out at whatever floor it passes."""
        out = []
        for x in range(math.floor(k['x'] - k['r'] - 2), math.ceil(k['x'] + k['r'] + 2) + 1):
            for z in range(math.floor(k['z'] - k['r'] - 2), math.ceil(k['z'] + k['r'] + 2) + 1):
                if not k['r'] < math.hypot(x - k['x'], z - k['z']) + 0.5 <= k['r'] + 1.6:
                    continue
                for y in range(k['out'], (0 if k['foot'] is None else k['foot']) - 2, -1):
                    c = (x, y, z)
                    if self.holds(c) and self.stands(c) is not None and (y != k['out'] or self.stands(c) < 0.6):
                        out.append(c)
        return out

    def steps(self, c: Cell) -> list[Cell]:
        """Where one gets to from ``c`` with one step, one jump, or down one drop; and up or down a ladder."""
        if c not in self._steps:
            self._steps[c] = self._steps_from(c)
        return self._steps[c]

    def _steps_from(self, c: Cell) -> list[Cell]:
        h = self.stands(c)
        out = []
        if h is None:
            if self.name(c) != 'minecraft:ladder':
                return out
            h = 0
        here = c[1] + h
        if self.name(c) == 'minecraft:ladder' or self.name(add(c, (0, 1, 0))) == 'minecraft:ladder':
            for dy in (1, -1):
                up = add(c, (0, dy, 0))
                if self.name(up) == 'minecraft:ladder' and free(*self.block(add(up, (0, 1, 0)))) or self.stands(up) is not None:
                    out.append(up)
        # Beside it on the same floor one walks on: only over its edges is there anything to jump to from here.
        level = {(dx, dz): self.stands((c[0] + dx, c[1], c[2] + dz)) == h and self.clear(c, h, (c[0] + dx, c[1], c[2] + dz), 0, 0) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))}
        for dx, dz in JUMPS:
            flat = math.hypot(max(0, abs(dx) - 1), max(0, abs(dz) - 1))        # the gap between the two cells
            if flat and (abs(dx) >= abs(dz) and level[(1 if dx > 0 else -1, 0)] or abs(dz) >= abs(dx) and level[(0, 1 if dz > 0 else -1)]):
                continue
            for dy in (1, 0, -1, -2, -3):
                to = (c[0] + dx, c[1] + dy, c[2] + dz)
                s = self.stands(to)
                ladder = s is None and self.name(to) == 'minecraft:ladder'
                if s is None and not ladder:
                    continue
                rise = to[1] + (s or 0) - here
                if rise > 1.05 or rise < -3.05 or rise > 0.55 and flat > 2:
                    continue
                if self.clear(c, h, to, rise, flat):
                    out.append(to)
        return out

    def clear(self, c: Cell, h: float, to: Cell, rise: float, flat: float) -> bool:
        """Whether nothing is in the way of the body of one who goes from ``c`` to ``to``, over both, and over what is between."""
        dx, dz = to[0] - c[0], to[2] - c[2]
        jumps = rise > 0.55 or flat > 0
        low, high = c[1] + (1 if rise > 0.55 else 0), max(c[1], to[1]) + (2 if flat > 1 else 1)
        if jumps and any(not free(*self.block((c[0], y, c[2]))) for y in range(c[1] + 1, high + 1)):
            return False
        n = max(abs(dx), abs(dz)) * 3
        for i in range(1, n + 1):
            t = i / n
            for aside in (-0.3, 0.3):
                x, z = c[0] + 0.5 + dx * t, c[2] + 0.5 + dz * t
                x, z = (x, z + aside) if abs(dx) >= abs(dz) else (x + aside, z)
                p = (math.floor(x), math.floor(z))
                if p == (c[0], c[2]):
                    continue
                bottom = to[1] + (1 if self.stands(to) else 0) if p == (to[0], to[2]) else (low if rise > -0.6 else max(to[1], c[1]))
                for y in range(bottom, high + 1):
                    if y == high and p == (to[0], to[2]) and y > to[1] + 1:
                        continue
                    here = (p[0], y, p[1])
                    if not free(*self.block(here)) and not (flat == 0 and y == bottom and self.stands(here) is not None):
                        return False
        return True

    # -- What only hangs there.

    def room(self, p: Point, r: float) -> float:
        """How far the nearest block, piece or open way is from a ball of radius ``r`` at ``p``: less than 0 if in it."""
        k = math.ceil(r) + 2
        c = tuple(math.floor(v) for v in p)
        near = min((math.dist(p, tuple(v + d for v, d in zip(self.pieces[i][0], (0, 0, 0)))) - self.pieces[i][1] for i in range(len(self.pieces))), default=99.0) - r
        for dx in range(-k, k + 1):
            for dy in range(-k, k + 1):
                for dz in range(-k, k + 1):
                    q = add(c, (dx, dy, dz))
                    if not self.holds(q):
                        continue
                    if not self.empty(q) or q in self.keep:
                        gap = math.sqrt(sum(max(0, q[i] - p[i], p[i] - q[i] - 1) ** 2 for i in range(3))) - r
                        near = min(near, gap)
        return near

    def drift(self, p: Point, blocks: dict[Cell, Block], key, *, spin: float = 1, yaw: float = 0, lean: tuple[float, float] | None = None, bob: float | None = None, force: bool = False) -> bool:
        """A piece at ``p``, if there is room for it to turn in and it is within the template."""
        lo = [min(c[i] for c in blocks) for i in range(3)]
        hi = [max(c[i] for c in blocks) for i in range(3)]
        r = math.dist(lo, [v + 1 for v in hi]) / 2
        if not all(1 <= p[i] <= self.size[i] - 1 for i in range(3)) or not force and self.room(p, r * 0.85) < 0.1:
            return False
        cells = {c: (b[0], dict(b[1]), None) for c, b in blocks.items()}
        auto_connect_cells(cells, lambda *_: True)
        turn = 0 if spin == 0 else (1.5 + 5 * h01(self.seed, key, 'turn')) * spin * (1 if h01(self.seed, key, 'side') < 0.5 else -1) / (1 + r / 4)
        if lean is None:
            lean = (70 * h01(self.seed, key, 'x') - 35, 70 * h01(self.seed, key, 'z') - 35)
        piece(self.b, *p, {c: (n, pr) for c, (n, pr, _) in cells.items()}, turn=turn, lean=lean, bob=0.1 + 0.25 * h01(self.seed, key, 'bob') if bob is None else bob,
              period=6 + 6 * h01(self.seed, key, 'period'))
        if yaw:
            self.b.entities[-1][1]['Rotation'] = [float(yaw), 0.0]
        self.pieces.append((p, r))
        self.count['pieces'] += 1
        return True

    # -- The end of it.

    def clear_round(self, far: int) -> None:
        """Air about all that is walked on, and in what is hollow: trees may stand where it comes to hang."""
        open_ = set()
        for c in list(self.b.cells):
            if self.empty(c) or self.name(c) in MARKERS:
                continue
            up = add(c, (0, 1, 0))
            if self.holds(up) and self.empty(up):
                for dx in range(-far, far + 1):
                    for dz in range(-far, far + 1):
                        for dy in range(0, 4):
                            open_.add((up[0] + dx, up[1] + dy, up[2] + dz))
        for c in open_:
            if self.holds(c) and self.name(c) == VOID:
                self.put(c, AIR)

    def settle(self) -> None:
        """What would not stay where it has come to is not there: roots with nothing to hang from, grass under a stone."""
        for c, (name, props, _) in list(self.b.cells.items()):
            over, under = self.name(add(c, (0, 1, 0))), self.name(add(c, (0, -1, 0)))
            if name.endswith(('_carpet', '_pressure_plate')) and under in (AIR, VOID) or 'potted_' in name and under in (AIR, VOID):
                self.put(c, AIR)
            elif name.endswith('_wall_sign') and top_of(*self.block(add(c, WAYS[BACK[props['facing']]]))) is None:
                self.put(c, AIR)
            elif name == 'minecraft:hanging_roots' and top_of(over, {}) is None or name == 'minecraft:dead_bush' and not under.endswith('dirt'):
                self.put(c, AIR)
            elif name == 'minecraft:grass_block' and top_of(over, {}) is not None and not over.endswith('_slab'):
                self.put(c, of('dirt'))

    def check_blocks(self) -> None:
        """Nothing in it falls, drops off or is misspelt."""
        for c, (name, props, tag) in self.b.cells.items():
            assert not any(name.endswith(f) for f in FALLS), f'{name} at {c} would not stay'
            if name.startswith('apoc_') and not name.startswith('apoc_anomaly:'):
                known(name, props)
            under = self.block(add(c, (0, -1, 0)))
            if name.endswith('_carpet') or name.endswith('_pressure_plate') or 'potted_' in name:
                assert under[0] not in (AIR, VOID), f'{name} at {c} lies on nothing'
            if name in ('minecraft:lantern', 'minecraft:soul_lantern'):
                held = self.block(add(c, (0, 1 if props.get('hanging') == 'true' else -1, 0)))
                assert held[0] not in (AIR, VOID), f'{name} at {c} hangs on nothing'
            if name == 'minecraft:ladder' or name.endswith('_wall_sign'):
                back = self.block(add(c, WAYS[BACK[props['facing']]]))
                assert top_of(*back) is not None, f'{name} at {c} is on nothing'

    def check_ways(self, places: dict[str, Cell], things: bool = True) -> None:
        """From each column that comes up from the ground, by itself, one gets to every one of ``places``; and from each of
        them to one of those columns again, and so down."""
        grounded = [k for k in self.columns if k['foot'] is None]
        assert len(grounded) >= 3, 'too few ways up'
        for c, what in [(c, w) for w, cs, _ in self.links for c in cs if things]:
            places = {**places, f'{what} at {c}': c}
        for k in grounded:
            out = [c for c in self.out_of(k)]
            assert out, f'nobody gets out of the column at {k["x"], k["z"]}, {k["out"]}'
            way = self.walk(out)
            lost = [f'{name} {c}' for name, c in places.items() if not self.touches(c, way)]
            assert not lost, f'from the column at {k["x"], k["z"]} nobody gets to {lost}'
        for at, r in self.deadly:
            assert any(self.empty(tuple(math.floor(v) + d for v, d in zip(at, side))) for side in SIDES), f'the death zone at {at} is walled in'
        for name, c in places.items():
            near = [q for q in ((c[0] + dx, c[1] + dy, c[2] + dz) for dx in (-1, 0, 1) for dy in (-2, -1, 0, 1) for dz in (-1, 0, 1)) if self.stands(q) is not None]
            assert any(self.by_column(k, q) for q in self.walk(near) for k in grounded), f'no way down from {name} {c}'

    def check_round(self, places: dict[str, Cell], at: Point, r: float) -> None:
        """The same without setting foot in the ball at ``at``: companions do not go through what holds one up."""
        self.deadly.append((at, r))
        self._stands.clear()
        self._steps.clear()
        try:
            self.check_ways(places, things=False)
        finally:
            self.deadly.pop()
            self._stands.clear()
            self._steps.clear()

    def check_grounded(self) -> None:
        """What a grounded column is to stand on is the ground, not something of its own building's (AnomalyMarkerBlockEntity)."""
        for k in self.columns:
            if k['foot'] is None:
                for y in range(0, k['out']):
                    assert self.empty((k['x'], y, k['z'])), f'the grounded column at {k["x"], k["z"]} is over {self.name((k["x"], y, k["z"]))}'

    def touches(self, c: Cell, way: set[Cell]) -> bool:
        """Whether what is in ``c`` can be picked up or opened from anywhere on ``way``."""
        return any((c[0] + dx, c[1] + dy, c[2] + dz) in way for dx in (-1, 0, 1) for dz in (-1, 0, 1) for dy in (-2, -1, 0, 1))

    def write(self, name: str) -> None:
        n = sum(1 for c, v in self.b.cells.items() if v[0] != VOID)
        solid = sum(1 for c, v in self.b.cells.items() if v[0] not in (VOID, AIR))
        assert n <= MOST_BLOCKS, f'{name} has {n} blocks'
        path = OUT / f'{name}.nbt'
        self.b.write_nbt(path)
        ys = [c[1] for c, v in self.b.cells.items() if v[0] not in (VOID, AIR)]
        print(f'{name}: {self.size}, {n} blocks ({solid} and air), y {min(ys)}-{max(ys)}, {self.count}, {path.stat().st_size} bytes')


# ---- What blocks are to a body.

THIN = ('_carpet', '_pressure_plate', '_button', '_sign', '_torch', 'minecraft:light', 'minecraft:ladder', '_banner', 'minecraft:cobweb', 'minecraft:hanging_roots', 'minecraft:vine',
        'minecraft:glow_lichen', 'minecraft:short_grass', 'minecraft:fern', 'minecraft:dead_bush', 'minecraft:poppy', 'minecraft:dandelion', 'minecraft:redstone_wire', 'minecraft:tripwire', '_sapling')


@lru_cache(maxsize=None)
def _free(name: str) -> bool:
    # What another mod's block is, where there is that mod, is not known here: it is taken to be in the way, and never to be stood on.
    return name in (VOID, AIR) or name in MARKERS or name.startswith('minecraft:') and any(name.endswith(t) for t in THIN)


def free(name: str, props: dict) -> bool:
    return _free(name)


def floor_of(name: str, props: dict) -> float | None:
    """How high one stands in this very block: 0 if it is free."""
    if _free(name):
        return 0
    if name.endswith('_slab') and props.get('type') == 'bottom':
        return 0.5
    if name.endswith('_stairs') and props.get('half', 'bottom') == 'bottom':
        return 0.5
    return None


def top_of(name: str, props: dict) -> float | None:
    """How high its top is; None for what cannot be stood on, or is not to be."""
    if _free(name) or name.startswith('apoc_') and not name.startswith('apoc_raid:loot'):
        return None
    if name.endswith('_slab') and props.get('type') == 'bottom':
        return 0.5
    if name.endswith('_stairs'):
        return 1.0
    if any(name.endswith(t) for t in ('minecraft:chain', 'lantern', '_fence', '_wall', '_bars', '_pane', '_bed', '_trapdoor', '_door', 'potted', 'cauldron', 'candle', 'campfire', 'end_rod')) or 'potted_' in name:
        return None
    return 1.0


@lru_cache(maxsize=None)
def _states(name: str) -> dict[str, set[str]] | None:
    space, path = name.split(':')
    file = ROOT / space.replace('_', '-') / f'src/main/resources/assets/{space}/blockstates/{path}.json'
    if not file.exists():
        return None
    data, found = json.loads(file.read_text(encoding='utf-8')), {}
    for key in data.get('variants', {}):
        for pair in filter(None, key.split(',')):
            k, v = pair.split('=')
            found.setdefault(k, set()).add(v)
    for part in data.get('multipart', []):
        for when in [part.get('when', {})] + part.get('when', {}).get('OR', []) + part.get('when', {}).get('AND', []):
            for k, v in when.items():
                if isinstance(v, str):
                    found.setdefault(k, set()).update(v.split('|'))
    return found


def known(name: str, props: dict) -> None:
    """Another mod's block is one it has, with properties it has: nothing else would tell (docs/anomaly-content.md)."""
    states = _states(name)
    assert states is not None, f'there is no block {name}'
    for k, v in props.items():
        assert k in states and v in states[k] or k == 'waterlogged', f'{name} has no {k}={v}: {states}'


def container(kind: str) -> str:
    """One of apoc-raid's container types, that there is."""
    assert (ROOT / f'apoc-raid/src/main/resources/data/apoc_raid/apoc_raid/container_type/{kind}.json').exists(), kind
    return kind
