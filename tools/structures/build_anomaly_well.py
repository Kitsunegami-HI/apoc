"""Generates apoc-anomaly's black well (黑井, ``black_well_{0,1,2}``), which apoc-ark puts into the landing area and moves with
each map (``data/apoc_anomaly/apoc_ark/moving_structure/black_well.json``): a tower stuck upside down in the ground, 23
across and 42 deep.

What there is to it, from the top:

  the mouth    a hole too round for the ground it is in, in a ring too smooth, the stones about it all leaning in, and what
               was in it falling out of it upwards. A slab has fallen across it as far as its middle.
  the storeys  one gets down along the wall of the shaft from storey to storey, on the ceilings: what stands on the floors
               hangs overhead. Each is more wrong than the last. First stone and brick, a hall with its front door and its
               counter, earth pressed against the windows; then rooms somebody lives in, with daylight in the windows and
               the lawn over the sky; and at the bottom black without a seam, with things hanging in it.
  the middle   an inverted column (倒悬柱) from the shaft's floor to its mouth: up in no time, or down as slowly as one can bear
               to. From each storey a tongue of its floor goes out to it. A ball lightning (球状闪电) patrols it, up and down, near
               the side away from the tongues: whoever keeps to the other side of the column is not touched. Off the ledges
               one falls to one's death. On the ball's side a bit of floor hangs that only the column goes past: a relic.
  the crusher  a death zone (死亡区) in the very middle of a storey, which has pressed the floor in: where all the weight has
               gone that the column lacks. The best relic lies at its edge, out of its reach by a step.
  the rooms    two, walled up on every side: a black cloud (黑云) on a storey is the only way into each, another in it the only
               way on, further down. One is a room like any other, the right way up, with a relic on its table. In the
               other sat somebody who would not walk into the second cloud, as the light in it was so dim; it was only that it
               is dark where it goes.

Ways: {0} narrows as it goes down, {1} widens, {2} has each storey off to another side, one more of them, a garden, and the
crusher on the shaft's own floor, the column by its side.

On foot one gets everywhere but the two rooms and the hanging bit of floor, there and back; nothing on the way kills whoever
looks where they go. On ground up to four blocks higher or lower than the ring there is a way in still: beyond the ring the
ground is cut down or filled up to a step a block.

Run from the repository root: python tools/structures/build_anomaly_well.py [--show]
"""
from __future__ import annotations

import json
import math
import sys
from dataclasses import dataclass, field
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from anomaly_dug import (FACING, OPPOSITE, Place, check_anomalies_free, check_closed, check_names, grounds, hung, loot, monsters,  # noqa: E402
                         show, through)
from anomaly_parts import AIR, OUT, VOID, Cell, anomaly_marker, h01, lump, pick, piece, relic_marker  # noqa: E402
from nbt_writer import StructureBuilder, nbt_compound, nbt_list, nbt_string  # noqa: E402

SIZE, HIGH, MID = 23, 48, 11
SURFACE = 41
"""The layer the ground's own topmost blocks are in; 42 are below what one stands in."""
COLUMN = 2.0
M = 'minecraft:'
Look = str | tuple[str, dict[str, str]]


@dataclass
class Storey:
    """One storey, the wrong way up. ``low`` to ``high`` is what is hollow; ``wall`` how far from its middle that goes; ``gap`` how
    wide the hole in what one walks on is, about ``at`` as well."""
    theme: str
    low: int
    high: int
    wall: float
    gap: float = 0
    at: tuple[float, float] = (0, 0)

    def out(self, x: float, z: float) -> float:
        return math.hypot(x - MID - self.at[0], z - MID - self.at[1])


@dataclass
class Way:
    """How one well differs from another. Angles are in degrees, from east by south."""
    seed: int
    mouth: float
    turn: int
    storeys: list[Storey]
    flights: list[tuple[float, float]]                      # of each: where it begins, how wide it is
    pier: float                                             # where the slab over the mouth lies
    tongues: dict[int, float]                               # by storey
    clouds: list[tuple[int, float, float, tuple[int, int]]]  # the storey, angle and distance of each cloud, and the corner of its room
    rooms_low: list[int]
    out_of: list[tuple[int, float, float]]                  # the storey, angle and distance one comes out at from each room
    crusher: tuple[int, float, float]                       # the storey, and where on it from the middle of everything
    relic_angle: float
    ledge: tuple[int, float]                                # how high the bit of floor hangs, and at which angle
    sets: list[tuple[int, int, str]]                        # what hangs overhead: storey, quarter, which
    windows: list[tuple[int, int]]
    guards: list[tuple[int, float, float, int, int]]
    boxes: list[tuple[int, float, float, str]]
    lamps: list[tuple[int, float]]
    doors: list[tuple[int, float]] = field(default_factory=list)


def rad(degrees: float) -> float:
    return math.radians(degrees)


def spot(angle: float, out: float, at: tuple[float, float] = (0, 0)) -> tuple[int, int]:
    return round(MID + at[0] + math.cos(rad(angle)) * out), round(MID + at[1] + math.sin(rad(angle)) * out)


# ---- What each storey is made of.

def of_the_wall(theme: str, seed: int, x: int, y: int, z: int, s: Storey) -> str:
    down = s.high - y                                                          # from what would be its floor
    way = math.atan2(z - MID - s.at[1], x - MID - s.at[0])
    if theme == 'stone':
        if down == 0:
            return pick([M + 'stone_bricks', (M + 'cracked_stone_bricks', 0.3)], seed, x, y, z)
        if down == 1 or y == s.low:
            return M + 'polished_andesite'
        return pick([(M + 'bricks', 7), M + 'granite'], seed, x, y, z)
    if theme == 'home':
        if down == 0:
            return M + 'dark_oak_planks'
        if down == 1:
            return M + 'stripped_dark_oak_wood'
        if y == s.low:
            return M + 'smooth_quartz'
        return M + ('light_gray_terracotta' if math.floor(way / math.tau * 48) % 3 == 0 else 'white_terracotta')
    if theme == 'garden':
        return M + ('light_blue_concrete' if down > 1 else 'moss_block')
    return M + 'black_concrete'


def underfoot(theme: str, seed: int, x: int, z: int, s: Storey) -> str:
    """The ceiling one walks on: plaster, and the beams that hold up what is under it."""
    out = s.out(x, z)
    if theme == 'stone':
        way = math.degrees(math.atan2(z - MID - s.at[1], x - MID - s.at[0])) % 45
        return M + 'stripped_dark_oak_wood' if min(way, 45 - way) * out < 30 else M + 'calcite'
    if theme == 'home':
        return M + ('smooth_quartz' if out > s.wall - 1 or out < s.gap + 1.6 else 'white_concrete')
    if theme == 'garden':
        return M + ('white_concrete' if h01(seed, 'cloud', x // 3, z // 3) < 0.35 else 'light_blue_concrete')
    return M + 'black_concrete'


def overhead(theme: str, seed: int, x: int, z: int, s: Storey) -> str:
    """The floor, seen from above it, over one's head."""
    if theme == 'stone':
        return M + ('polished_diorite' if (x + z) % 2 else 'polished_blackstone')
    if theme == 'home':
        return M + 'oak_planks'
    if theme == 'garden':
        return M + 'moss_block'
    return M + 'black_concrete'


EDGE = {'stone': M + 'stone_bricks', 'home': M + 'dark_oak_planks', 'garden': M + 'white_concrete', 'black': M + 'black_concrete'}
TREAD = {'stone': ('stone_bricks', 'stone_brick_slab'), 'home': ('dark_oak_planks', 'dark_oak_slab'), 'garden': ('spruce_planks', 'spruce_slab'),
         'black': ('polished_blackstone', 'polished_blackstone_slab')}
RAIL = {'stone': ('stone_brick_wall', 'smooth_stone_slab'), 'home': ('dark_oak_fence', 'dark_oak_slab'), 'garden': ('birch_fence', 'birch_slab')}


# ---- What stands on the floors: u is out towards the wall, 0 the last block before it, v along it, and how high.

def slab(name: str) -> Look:
    return M + name + '_slab', {'type': 'top', 'waterlogged': 'false'}


def seat(name: str, back: str) -> Look:
    return M + name + '_stairs', {'facing': back, 'half': 'bottom', 'shape': 'straight', 'waterlogged': 'false'}


def door(name: str, facing: str, half: str, hinge: str = 'left') -> Look:
    return M + name + '_door', {'facing': facing, 'half': half, 'hinge': hinge, 'open': 'false', 'powered': 'false'}


def lit(name: str) -> Look:
    return M + name, {'hanging': 'false', 'waterlogged': 'false'}


def candles(many: int, colour: str = 'white_') -> Look:
    return M + colour + 'candle', {'candles': str(many), 'lit': 'true', 'waterlogged': 'false'}


def post(name: str) -> Look:
    return M + name, {k: 'false' for k in ('north', 'south', 'east', 'west', 'waterlogged')}


def dining() -> tuple[dict[Cell, Look], str]:
    of: dict[Cell, Look] = {}
    for v in (-1, 0, 1):
        of[(-2, 0, v)] = of[(-1, 0, v)] = slab('dark_oak')
        of[(-3, 0, v)], of[(0, 0, v)] = seat('dark_oak', 'west'), seat('dark_oak', 'east')
        of[(-2, 1, v)] = of[(-1, 1, v)] = M + 'heavy_weighted_pressure_plate'
    of[(-1, 1, 0)], of[(-2, 1, 0)] = candles(3), M + 'cake'
    of[(-1, 1, 1)] = M + 'potted_red_tulip'
    return of, 'red_wool'


def bedroom() -> tuple[dict[Cell, Look], str]:
    of: dict[Cell, Look] = {}
    for v in (-1, 0):
        of[(0, 0, v)], of[(-1, 0, v)], of[(-2, 0, v)] = M + 'white_wool', M + 'light_blue_wool', M + 'light_blue_wool'
        of[(-3, 0, v)] = (M + 'spruce_trapdoor', {'facing': 'west', 'half': 'bottom', 'open': 'true', 'powered': 'false', 'waterlogged': 'false'})
    of[(0, 0, 1)], of[(0, 1, 1)] = (M + 'barrel', {'facing': 'up', 'open': 'false'}), lit('lantern')
    of[(0, 0, -2)], of[(0, 1, -2)] = door('spruce', 'west', 'lower'), door('spruce', 'west', 'upper')
    return of, 'light_gray_wool'


def kitchen() -> tuple[dict[Cell, Look], str]:
    of: dict[Cell, Look] = {(0, 0, -2): (M + 'smoker', {'facing': 'west', 'lit': 'true'}), (0, 0, -1): M + 'smooth_quartz', (0, 0, 0): M + 'cauldron', (0, 0, 1): M + 'smooth_quartz',
                            (0, 0, 2): M + 'crafting_table', (0, 1, -1): M + 'potted_fern', (0, 1, 1): candles(2), (0, 1, 2): M + 'heavy_weighted_pressure_plate'}
    of[(-3, 0, 0)], of[(-3, 0, 1)], of[(-3, 0, -1)] = slab('birch'), slab('birch'), seat('birch', 'north')
    of[(-3, 1, 0)] = M + 'cake'
    return of, 'white_terracotta'


def living() -> tuple[dict[Cell, Look], str]:
    of: dict[Cell, Look] = {}
    for v in (-1, 0, 1):
        of[(-3, 0, v)] = seat('crimson', 'west')
        of[(0, 0, v)] = of[(0, 1, v)] = M + 'bookshelf'
    of[(-3, 0, -2)], of[(-3, 0, 2)] = slab('crimson'), slab('crimson')
    of[(0, 0, 2)], of[(0, 0, -2)], of[(0, 1, -2)] = (M + 'jukebox', {'has_record': 'true'}), post('dark_oak_fence'), lit('lantern')
    of[(-1, 0, 0)], of[(-1, 1, 0)] = slab('crimson'), candles(1)
    return of, 'green_wool'


def lobby() -> tuple[dict[Cell, Look], str]:
    """The way in, whose front door is up there."""
    of: dict[Cell, Look] = {}
    for v, hinge in ((-1, 'right'), (0, 'left')):
        of[(0, 0, v)], of[(0, 1, v)] = door('dark_oak', 'west', 'lower', hinge), door('dark_oak', 'west', 'upper', hinge)
    of[(0, 0, -2)] = of[(0, 1, -2)] = of[(0, 2, -2)] = of[(0, 0, 1)] = of[(0, 1, 1)] = of[(0, 2, 1)] = M + 'polished_blackstone'
    of[(0, 2, -1)] = of[(0, 2, 0)] = (M + 'polished_blackstone_slab', {'type': 'bottom', 'waterlogged': 'false'})
    of[(-1, 0, -1)] = of[(-1, 0, 0)] = M + 'red_carpet'
    of[(-2, 0, -1)] = of[(-2, 0, 0)] = M + 'red_carpet'
    of[(-1, 0, 2)], of[(-1, 0, -3)] = M + 'potted_azalea_bush', M + 'potted_azalea_bush'
    return of, ''


def counter() -> tuple[dict[Cell, Look], str]:
    of: dict[Cell, Look] = {}
    for v in range(-2, 3):
        of[(-2, 0, v)] = M + ('polished_blackstone' if v % 2 else 'chiseled_polished_blackstone')
        of[(0, 0, v)] = of[(0, 1, v)] = of[(0, 2, v)] = M + 'chiseled_bookshelf' if v % 2 else M + 'dark_oak_planks'
    of[(-1, 0, 0)], of[(-2, 1, -1)], of[(-2, 1, 1)] = seat('dark_oak', 'east'), lit('lantern'), M + 'potted_fern'
    for v in (-1, 1):
        for y in range(3):
            of[(0, y, v)] = (M + 'chiseled_bookshelf', {'facing': 'west', **{f'slot_{i}_occupied': 'true' if h01('key', v, y, i) < 0.6 else 'false' for i in range(6)}})
    return of, ''


def waiting() -> tuple[dict[Cell, Look], str]:
    of: dict[Cell, Look] = {(0, 0, v): seat('spruce', 'east') for v in (-1, 0, 1)}
    of[(0, 0, 2)], of[(0, 0, -2)] = M + 'potted_bamboo', M + 'potted_bamboo'
    of[(-3, 0, 0)], of[(-3, 1, 0)], of[(-3, 2, 0)] = post('stone_brick_wall'), post('dark_oak_fence'), lit('lantern')
    of[(-3, 0, 0)] = M + 'polished_blackstone'
    return of, ''


def school() -> tuple[dict[Cell, Look], str]:
    of: dict[Cell, Look] = {}
    for u in (0, -2):
        for v in (-2, 0, 2):
            of[(u, 0, v)], of[(u - 1, 0, v)] = slab('birch'), seat('birch', 'west')
    of[(0, 1, 0)], of[(-2, 1, 2)] = M + 'heavy_weighted_pressure_plate', candles(1)
    return of, ''


def tree() -> tuple[dict[Cell, Look], str]:
    of: dict[Cell, Look] = {}
    for (x, y, z), leaf in lump('crown', (2.3, 1.9, 2.3), lambda x, y, z, depth: M + pick([('oak_leaves', 3), 'flowering_azalea_leaves'], 'leaf', x, y, z)).items():
        of[(x - 2, y + 4, z)] = (leaf, {'distance': '1', 'persistent': 'true', 'waterlogged': 'false'})
    for y in range(4):
        of[(-2, y, 0)] = (M + 'oak_log', {'axis': 'y'})
    for v, u in ((-2, 0), (2, -1), (1, -3), (-1, -1), (0, 0)):
        of.setdefault((u, 0, v), M + pick(['poppy', 'dandelion', 'short_grass', 'azure_bluet', 'short_grass'], 'flower', u, v))
    return of, ''


def park() -> tuple[dict[Cell, Look], str]:
    of: dict[Cell, Look] = {(0, 0, v): seat('spruce', 'east') for v in (-1, 0, 1)}
    of[(0, 0, 2)], of[(0, 1, 2)], of[(0, 2, 2)], of[(0, 3, 2)] = M + 'polished_blackstone', post('dark_oak_fence'), post('dark_oak_fence'), lit('lantern')
    for v in range(-2, 3):
        of[(-3, 0, v)] = (M + 'birch_fence', {'north': 'true', 'south': 'true', 'east': 'false', 'west': 'false', 'waterlogged': 'false'})
    for v, u in ((-2, -1), (1, -2), (-1, -2), (-2, 0)):
        of[(u, 0, v)] = M + pick(['poppy', 'dandelion', 'short_grass', 'oxeye_daisy'], 'park', u, v)
    return of, ''


SETS = {f.__name__: f for f in (dining, bedroom, kitchen, living, lobby, counter, waiting, school, tree, park)}


def turned(of: dict[Cell, Look], quarter: int) -> dict[Cell, Look]:
    """As it is about (0, 0), so many quarters round, from east by south."""
    ways = ['east', 'south', 'west', 'north']
    found: dict[Cell, Look] = {}
    for (u, y, v), look in of.items():
        name, props = look if isinstance(look, tuple) else (look, {})
        props = dict(props)
        sides = {w: props[w] for w in ways if w in props}
        for _ in range(quarter):
            u, v = -v, u
        if props.get('facing') in ways:
            props['facing'] = ways[(ways.index(props['facing']) + quarter) % 4]
        props.update({ways[(ways.index(w) + quarter) % 4]: s for w, s in sides.items()})
        if quarter % 2 and props.get('axis') in ('x', 'z'):
            props['axis'] = {'x': 'z', 'z': 'x'}[props['axis']]
        found[(u, y, v)] = (name, props)
    return found


# ---- The well.

class Well:
    def __init__(self, way: Way):
        self.way, self.seed = way, way.seed
        self.b = StructureBuilder(SIZE, HIGH, SIZE)
        self.exits: dict[Cell, list[tuple[int, float, int]]] = {}
        self.relics: list[Cell] = []
        self.outs: list[tuple[int, float, int]] = []

    def columns(self):
        return ((x, z) for x in range(SIZE) for z in range(SIZE))

    def at(self, x: int, y: int, z: int) -> str:
        return self.b.get(x, y, z)[0] if 0 <= x < SIZE and 0 <= y < HIGH and 0 <= z < SIZE else VOID

    def put(self, x: int, y: int, z: int, look: Look) -> None:
        name, props = look if isinstance(look, tuple) else (look, {})
        self.b.set(x, y, z, name, props)

    # ---- The shaft.

    def shaft(self) -> None:
        way, storeys = self.way, self.way.storeys
        for s in storeys:
            for x, z in self.columns():
                out = s.out(x, z)
                if out > s.wall + 1.5:
                    continue
                for y in range(s.low, s.high + 1):
                    self.put(x, y, z, AIR if out <= s.wall else of_the_wall(s.theme, self.seed, x, y, z, s))
        # Between them: what one walks on, and under that the floor over the heads of those below.
        for i, s in enumerate(storeys):
            under = storeys[i + 1] if i + 1 < len(storeys) else None
            for x, z in self.columns():
                out = s.out(x, z)
                if out > s.wall + 1.5 and (under is None or under.out(x, z) > under.wall + 1.5):
                    continue
                hole = 0 < s.gap and out <= s.gap
                trim = s.gap and out <= s.gap + 1
                self.put(x, s.low - 1, z, AIR if hole else EDGE[s.theme] if trim else underfoot(s.theme, self.seed, x, z, s))
                self.put(x, s.low - 2, z, AIR if hole else EDGE[s.theme] if trim else overhead(under.theme, self.seed, x, z, under) if under else M + 'black_concrete')
        self.mouth()

    def mouth(self) -> None:
        way, first = self.way, self.way.storeys[0]
        for x, z in self.columns():
            out = math.hypot(x - MID, z - MID)
            hole = out <= way.mouth
            for y in (first.high + 1, first.high + 2):
                if first.out(x, z) <= first.wall + 1.5 or out <= way.mouth + 1.5:
                    self.put(x, y, z, AIR if hole else overhead(first.theme, self.seed, x, z, first) if y == first.high + 1 else M + 'stone_bricks')
            ring = out <= way.mouth + 1.5
            # Beyond the ring the ground is filled up to a step down a block, and cut to a step up a block; between the two it stays.
            step = 0 if ring else math.ceil(out - way.mouth - 1.5)
            for y in range(first.high + 3, SURFACE + 1 - step):
                deep = SURFACE - y
                self.put(x, y, z, AIR if hole else (M + 'smooth_quartz' if deep == 0 else M + 'polished_andesite' if deep == 1 else M + 'stone_bricks') if ring
                         else M + pick([('coarse_dirt', 3), 'gravel', 'cobblestone', 'cobbled_deepslate'] if y == SURFACE - step else ['dirt'], self.seed, 'fill', x, z).replace('gravel', 'packed_mud'))
            for y in range(SURFACE + 1 + step, HIGH):
                self.put(x, y, z, AIR)

    def flight(self, i: int) -> None:
        """The way down onto storey ``i``, round the wall."""
        way, s = self.way, self.way.storeys[i]
        begin, wide = way.flights[i]
        above = way.storeys[i - 1] if i else None
        outer = min(above.wall if above else way.mouth, s.wall)
        centre = s if i else Storey('', 0, 0, 0)
        inner, top, bottom = outer - wide, above.low - 1 if above else SURFACE, s.low - 1
        whole, half = TREAD[(above or s).theme]
        per = 1.0 / ((inner + outer) / 2)                                      # half a block down for each block one goes
        steps = (top - bottom) * 2 - 1
        self.ends = begin + way.turn * math.degrees(steps * per)
        cells: list[tuple[int, int, float]] = []
        for x, z in self.columns():
            out = centre.out(x, z)
            if not inner < out <= outer:
                continue
            a = (math.atan2(z - MID - centre.at[1], x - MID - centre.at[0]) - rad(begin)) * way.turn % math.tau
            if int(a / per) < steps:
                cells.append((x, z, top + 1 - (int(a / per) + 1) / 2))
        for x, z, t in cells:
            for y in range(math.ceil(t), math.ceil(t) + 3):
                self.put(x, y, z, AIR)
        for x, z, t in cells:
            full = math.floor(t) - 1
            self.put(x, full, z, M + whole)
            if t % 1:
                self.put(x, full + 1, z, (M + half, {'type': 'bottom', 'waterlogged': 'false'}))
            elif full - 1 > bottom and self.at(x, full - 1, z) == AIR:
                self.put(x, full - 1, z, (M + half, {'type': 'top', 'waterlogged': 'false'}))
        print(f'  flight {i}: {begin:.0f} to {self.ends:.0f}, {inner:.1f} to {outer:.1f} out')

    def spoke(self, angle: float, y: int, low: float, high: float, wide: float, of) -> None:
        """A strip of floor from ``high`` out to ``low``, straight at the middle."""
        a = rad(angle)
        for x, z in self.columns():
            along = (x - MID) * math.cos(a) + (z - MID) * math.sin(a)
            aside = abs(-(x - MID) * math.sin(a) + (z - MID) * math.cos(a))
            if low < math.hypot(x - MID, z - MID) and 0 < along <= high and aside <= wide:
                of(x, y, z, along)

    # ---- What makes each storey what it is.

    def rails(self) -> None:
        """What keeps people from falling off a floor stands on it: it hangs under it, round the hole."""
        for i, s in enumerate(self.way.storeys):
            above = self.way.storeys[i - 1] if i else Storey('stone', 0, 0, 0, self.way.mouth)
            if s.theme not in RAIL or not above.gap:
                continue
            bar, along = RAIL[s.theme]
            for x, z in self.columns():
                if above.gap < above.out(x, z) <= above.gap + 1 and self.at(x, s.high, z) == AIR:
                    self.put(x, s.high, z, M + bar if (x + z) % 2 == 0 or min(abs(x - MID), abs(z - MID)) < 1 else AIR)
                    self.put(x, s.high - 1, z, (M + along, {'type': 'top', 'waterlogged': 'false'}))

    def arcade(self, i: int, many: int, of: str, foot: str, first: float = 0) -> None:
        """Pillars at the edge, and between them arches, whose curve is at one's feet."""
        s = self.way.storeys[i]
        for k in range(many):
            x, z = spot(first + k * 360 / many, s.gap + 0.7, s.at)
            if any(math.dist((x, z), spot(angle, out, s.at)) < 2.5 for at, angle, out, _ in self.way.clouds if at == i):
                continue
            if not all(self.at(x, y, z) in (AIR, *self.hangs(s)) for y in range(s.low, s.high + 1)) or through(self.at(x, s.low - 1, z)):
                continue
            for y in range(s.low, s.high + 1):
                self.put(x, y, z, M + of)
            for side, (dx, dz) in FACING.items():
                p = (x + dx, z + dz)
                if s.gap < s.out(*p) <= s.gap + 1.2 and self.at(p[0], s.low, p[1]) == AIR and not through(self.at(p[0], s.low - 1, p[1])):
                    self.b.set(p[0], s.low, p[1], M + foot, {'facing': OPPOSITE[side], 'half': 'bottom', 'shape': 'straight', 'waterlogged': 'false'})

    @staticmethod
    def hangs(s: Storey) -> tuple[str, ...]:
        return tuple(M + n for n in RAIL.get(s.theme, ()))

    def window(self, i: int, quarter: int) -> None:
        """A window as it would be the right way up, turned over: its sill over it, its arch below."""
        s = self.way.storeys[i]
        ways = ['east', 'south', 'west', 'north']
        dx, dz = FACING[ways[quarter]]
        cx, cz = MID + round(s.at[0]), MID + round(s.at[1])
        first = next(k for k in range(3, 12) if s.out(cx + dx * k, cz + dz * k) > s.wall)
        last = MID - (abs(round(s.at[0] if dx else s.at[1])) if (s.at[0] * dx + s.at[1] * dz) > 0 else 0)
        cell = lambda k, v: (cx + dx * k - dz * v, cz + dz * k + dx * v)      # noqa: E731
        top, bottom = s.high - 2, s.low + 2
        bright = s.theme != 'stone'
        for v in range(-2, 3):
            for y in range(bottom - 1, top + 2):
                x, z = cell(first, v)
                pane = abs(v) <= 1 and bottom <= y <= top
                if not pane:
                    if abs(v) <= 2 and y in (top + 1, bottom - 1) or abs(v) == 2:
                        self.put(x, y, z, M + ('smooth_stone' if s.theme == 'stone' else 'smooth_quartz' if s.theme == 'home' else 'spruce_planks'))
                    continue
                if y == bottom and v:
                    side = ways[(quarter + (1 if v > 0 else 3)) % 4]
                    self.b.set(x, y, z, M + ('smooth_stone' if s.theme == 'stone' else 'smooth_quartz' if s.theme == 'home' else 'spruce').replace('smooth_stone', 'andesite') + '_stairs',
                               {'facing': side, 'half': 'bottom', 'shape': 'straight', 'waterlogged': 'false'})
                else:
                    along = ('north', 'south') if dx else ('east', 'west')
                    self.b.set(x, y, z, M + 'glass_pane', {w: 'true' if w in along else 'false' for w in ways} | {'waterlogged': 'false'})
        # What is outside.
        for v in range(-2, 3):
            for y in range(bottom - 1, top + 2):
                for k in range(first + 1, last + 1):
                    x, z = cell(k, v)
                    if not (0 <= x < SIZE and 0 <= z < SIZE):
                        continue
                    if not bright:
                        self.put(x, y, z, M + pick(['rooted_dirt', 'coarse_dirt', 'dirt', ('stone', 0.4)], self.seed, 'earth', x, y, z))
                    elif k == last or abs(v) == 2 or y in (top + 1, bottom - 1):
                        # The sky, which is under the lawn.
                        self.put(x, y, z, M + ('moss_block' if y == top + 1 else 'white_concrete' if y == bottom and h01(self.seed, 'cloud', v, quarter) < 0.4 else 'light_blue_concrete'))
                    else:
                        self.b.set(x, y, z, 'minecraft:light', {'level': '15', 'waterlogged': 'false'})
        assert not bright or last > first + 1, f'no room for daylight outside the {ways[quarter]} window of storey {i}'
        # The sill, and what grows on it.
        for v in (-1, 0, 1):
            x, z = cell(first - 1, v)
            self.b.set(x, top + 1, z, M + ('smooth_stone_slab' if s.theme == 'stone' else 'dark_oak_slab'), {'type': 'top', 'waterlogged': 'false'})
        if bright:
            flowers: dict[Cell, Look] = {}
            for v, name in zip((-1, 0, 1), ('potted_red_tulip', 'potted_oxeye_daisy', 'potted_blue_orchid')):
                x, z = cell(first - 1, v)
                flowers[(x, 0, z)] = M + name
            hung(self.b, top + 1, {(x, 0, z): of for (x, _, z), of in flowers.items()})
            if last > first + 1:
                x, z = cell(first + 1, 0)
                grass = {(cell(first + 1, v)[0], 0, cell(first + 1, v)[1]): M + pick(['poppy', 'dandelion', 'short_grass', 'cornflower'], self.seed, 'out', quarter, v) for v in (-1, 0, 1)}
                hung(self.b, top + 1, grass)

    def furnish(self, i: int, quarter: int, which: str) -> None:
        s = self.way.storeys[i]
        of, rug = SETS[which]()
        ways = ['east', 'south', 'west', 'north']
        dx, dz = FACING[ways[quarter]]
        cx, cz = MID + round(s.at[0]), MID + round(s.at[1])
        last = next(k for k in range(3, 12) if s.out(cx + dx * k, cz + dz * k) > s.wall) - 1
        cells = {}
        for (u, y, v), look in turned(of, quarter).items():
            x, z = cx + dx * last + u, cz + dz * last + v
            if self.at(x, s.high - y, z) in (AIR, M + 'light', *self.hangs(s)):
                cells[(x, y, z)] = look
        assert cells, f'no room for the {which}'
        hung(self.b, s.high + 1, cells, light=10)
        if rug:
            for u in range(-4, 1):
                for v in range(-2, 3):
                    a, c = u, v
                    for _ in range(quarter):
                        a, c = -c, a
                    x, z = cx + dx * last + a, cz + dz * last + c
                    if self.at(x, s.high + 1, z) == overhead(s.theme, self.seed, x, z, s):
                        self.put(x, s.high + 1, z, M + (rug if abs(v) < 2 and -4 < u < 0 else rug.replace('_wool', '_terracotta')))

    def lamp(self, i: int, angle: float) -> None:
        """What hangs from a ceiling on a chain, seen from it."""
        s = self.way.storeys[i]
        x, z = spot(angle, s.wall - 1.8 if i == self.way.crusher[0] else (s.gap + s.wall) / 2 + 0.6, s.at)
        if any(self.at(x, s.low + k, z) != AIR for k in range(3)) or through(self.at(x, s.low - 1, z)):
            return
        if s.theme != 'black':
            self.put(x, s.low - 1, z, M + 'chiseled_quartz_block')
        for k in range(2):
            self.b.set(x, s.low + k, z, M + 'chain', {'axis': 'y', 'waterlogged': 'false'})
        self.put(x, s.low + 2, z, lit('soul_lantern' if s.theme == 'black' else 'lantern'))

    # ---- Behind the walls.

    def room(self, corner: tuple[int, int], low: int, make) -> None:
        """Four high in a corner of the ground the well takes up, walled on every side."""
        inside = {(i, j) for i in range(5) for j in range(5)}
        place = lambda i, j: (MID + corner[0] * (6 + i), MID + corner[1] * (6 + j))  # noqa: E731
        near = [s for s in self.way.storeys if s.low - 2 <= low + 4 and s.high + 1 >= low - 1]
        inside = {(i, j) for i, j in inside if all(s.out(*place(i, j)) > s.wall + 1.6 for s in near)}
        assert len(inside) >= 22, f'the room at {corner} has only {len(inside)} of its blocks'
        make(self, corner, low, inside, place)
        for i, j in inside:
            for y in range(low, low + 4):
                x, z = place(i, j)
                assert self.at(x, y, z) != VOID
                for a in (-1, 0, 1):
                    for c in (-1, 0, 1):
                        for e in (-1, 0, 1):
                            if self.at(x + a, y + e, z + c) == VOID and 0 <= x + a < SIZE and 0 <= z + c < SIZE:
                                self.put(x + a, y + e, z + c, M + 'deepslate_bricks')

    def cloud(self, x: int, y: int, z: int, to: tuple[int, int, int], turn: float) -> None:
        """Whoever walks into it at (x, y, z) stands at ``to`` next, turned."""
        anomaly_marker(self.b, x, y, z, 'apoc_anomaly:black_cloud', at=(0, 1.4, 0), exit_at=(to[0] - x, to[1] - y + (1 / 16 if self.at(*to).endswith('_carpet') else 0), to[2] - z), exit_turn=turn)
        self.exits[(x, y, z)] = [(to[0], float(to[1]), to[2])]
        assert math.dist((x, y + 1.4, z), (to[0], to[1] + 0.9, to[2])) > 2.3

    def relic(self, x: int, y: int, z: int, chance: float) -> None:
        relic_marker(self.b, x, y, z, chance=chance)
        self.relics.append((x, y, z))


def heading(corner: tuple[int, int], i: int, j: int) -> float:
    """The yaw of one who looks from the middle of a room towards (i, j) of it: south is 0, west 90."""
    dx, dz = corner[0] * (i - 2), corner[1] * (j - 2)
    return math.degrees(math.atan2(-dx, dz))


def bare_wall(well: Well, corner, low, inside, place, wall: str, foot: str, over: str) -> None:
    for i, j in {(i + a, j + c) for i, j in inside for a in (-1, 0, 1) for c in (-1, 0, 1)}:
        x, z = place(i, j)
        if not (0 <= x < SIZE and 0 <= z < SIZE):
            continue
        for y in range(low - 1, low + 5):
            if (i, j) in inside:
                well.put(x, y, z, M + (foot if y == low - 1 else over) if y in (low - 1, low + 4) else AIR)
            elif well.at(x, y, z) == VOID:
                well.put(x, y, z, M + wall)


def study(well: Well, corner, low, inside, place) -> None:
    """The one place in it that is the right way up."""
    b = well.b
    bare_wall(well, corner, low, inside, place, 'white_terracotta', 'oak_planks', 'white_concrete')
    toward = {(1, 0): 'east', (-1, 0): 'west', (0, 1): 'south', (0, -1): 'north'}
    out_i, out_j = toward[(corner[0], 0)], toward[(0, corner[1])]
    for i, j in inside:                                                        # panelling to one's waist, on its walls
        for a, c in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if (i + a, j + c) not in inside:
                x, z = place(i + a, j + c)
                if well.at(x, low, z) == M + 'white_terracotta':
                    well.put(x, low, z, M + 'dark_oak_planks')
    for i, j in ((1, 1), (2, 1), (1, 2), (2, 2), (1, 3), (2, 3)):
        if (i, j) in inside:
            well.put(*[place(i, j)[0], low, place(i, j)[1]], M + 'red_carpet')
    # A window with the daylight in it, in the wall furthest from the shaft.
    for j in range(5):
        x, z = place(4, j)
        for y in range(low, low + 4):
            well.put(x, y, z, M + ('dark_oak_planks' if y == low else 'white_terracotta'))
    for j in (1, 2, 3):
        for y in (low + 1, low + 2):
            x, z = place(4, j)
            along = ('north', 'south') if out_i in ('east', 'west') else ('east', 'west')
            b.set(x, y, z, M + 'glass_pane', {w: 'true' if w in along else 'false' for w in FACING} | {'waterlogged': 'false'})
            x, z = place(5, j)
            well.put(x, y, z, M + ('light_blue_concrete' if y > low + 1 else 'moss_block'))
    x, z = place(3, 2)
    b.set(x, low + 2, z, M + 'light', {'level': '14', 'waterlogged': 'false'})
    # A table under it with what somebody has left on it, a chair, books, a bed.
    x, z = place(3, 2)
    well.put(x, low, z, slab('dark_oak'))
    well.relic(x, low + 1, z, 0.6)
    x, z = place(3, 1)
    well.put(x, low, z, slab('dark_oak'))
    well.put(x, low + 1, z, candles(2))
    x, z = place(2, 2)
    well.put(x, low, z, seat('dark_oak', OPPOSITE[out_i]))
    for k in range(3):
        x, z = place(3, 0)
        well.put(x, low + k, z, M + 'bookshelf')
    x, z = place(2, 0)
    loot(b, x, low, z, 'safe', out_j)
    x, z = place(1, 0)
    well.put(x, low, z, M + 'potted_red_tulip')
    x, z = place(2, 1)
    b.set(x, low + 3, z, M + 'lantern', {'hanging': 'true', 'waterlogged': 'false'})
    well.comes_in = (*[place(1, 1)[0]], low, place(1, 1)[1])
    well.goes_out = (place(1, 4)[0], low, place(1, 4)[1])


def camp(well: Well, corner, low, inside, place) -> None:
    """Whoever got in here before did not get out."""
    b = well.b
    bare_wall(well, corner, low, inside, place, 'deepslate_bricks', 'cobbled_deepslate', 'deepslate_tiles')
    toward = {(1, 0): 'east', (-1, 0): 'west', (0, 1): 'south', (0, -1): 'north'}
    out_i, out_j = toward[(corner[0], 0)], toward[(0, corner[1])]
    at = lambda i, j: place(i, j)                                              # noqa: E731
    x, z = at(4, 2)
    b.set(x, low, z, M + 'skeleton_skull', {'rotation': str({'east': 4, 'west': 12}[out_i] % 16), 'powered': 'false'}, {'id': nbt_string('minecraft:skull')})
    x, z = at(4, 1)
    b.set(x, low, z, 'apoc_facility:sleeping_bag', {'facing': out_j})
    x, z = at(2, 0)
    b.set(x, low, z, M + 'campfire', {'facing': 'north', 'lit': 'false', 'signal_fire': 'false', 'waterlogged': 'false'}, {'id': nbt_string('minecraft:campfire')})
    x, z = at(3, 0)
    b.set(x, low, z, 'apoc_facility:water_jerrycan', {'facing': out_j})
    x, z = at(4, 0)
    loot(b, x, low, z, 'suitcase', OPPOSITE[out_i])
    x, z = at(4, 3)
    pages = [json.dumps({'translate': f'apoc_anomaly.black_well.log.{n}'}) for n in range(1, 6)]
    b.set(x, low, z, M + 'lectern', {'facing': OPPOSITE[out_i], 'has_book': 'true', 'powered': 'false'}, {'id': nbt_string('minecraft:lectern'), 'Book': nbt_compound({
        'id': nbt_string('minecraft:written_book'), 'count': 1, 'components': nbt_compound({
            'minecraft:item_name': nbt_string(json.dumps({'translate': 'apoc_anomaly.black_well.log'})),
            'minecraft:written_book_content': nbt_compound({'title': nbt_string(''), 'author': nbt_string(''), 'pages': nbt_list(8, pages)})})})})
    x, z = at(3, 4)
    b.set(x, low, z, M + 'soul_lantern', {'hanging': 'false', 'waterlogged': 'false'})
    # The days, on the wall over where they slept, five strokes to a sign.
    tally(b, place, corner, low + 1.7, out_i, 2.2, '正正一')
    well.comes_in = (at(1, 1)[0], low, at(1, 1)[1])
    well.goes_out = (at(1, 4)[0], low, at(1, 4)[1])


def tally(b: StructureBuilder, place, corner, y: float, side: str, j: float, text: str) -> None:
    """Something scratched into the wall to the ``side``."""
    x, z = place(4, 0)
    half = {'east': -1, 'west': 1}[side] * math.pi / 4                         # to look into the room
    b.entity(x + 0.5 + corner[0] * 0.49, y, z + 0.5 + corner[1] * j, {
        'id': 'minecraft:text_display', 'text': json.dumps({'text': text, 'color': '#b9b4a6'}), 'background': 0, 'billboard': 'fixed', 'alignment': 'center', 'line_width': 400,
        'transformation': {'translation': [0.0, 0.0, 0.0], 'scale': [1.5, 1.5, 1.5], 'left_rotation': [0.0, math.sin(half), 0.0, math.cos(half)], 'right_rotation': [0.0, 0.0, 0.0, 1.0]}})


# ---- All of it.

def build(way: Way) -> Well:
    w = Well(way)
    b, storeys = w.b, way.storeys
    w.shaft()
    last = len(storeys) - 1
    foot = next(s.low for s in storeys if not s.gap)                           # where the shaft ends, and the column begins
    shafts = [i for i, s in enumerate(storeys) if s.gap]
    w.rails()
    for i, quarter in way.windows:
        w.window(i, quarter)
    for i in shafts:
        if storeys[i].theme == 'stone':
            w.arcade(i, 8 if storeys[i].wall - storeys[i].gap > 3.1 else 4, 'polished_andesite', 'stone_brick_stairs')
        elif storeys[i].theme == 'home':
            w.arcade(i, 4, 'stripped_dark_oak_wood', 'dark_oak_stairs', 45)
    ends = []
    for i in range(len(storeys)):
        w.flight(i)
        ends.append(w.ends)
    # The tongues of the floors, as far as the column; and the slab over the mouth.
    for i, angle in way.tongues.items():
        s = storeys[i]
        w.spoke(angle, s.low - 1, COLUMN + 0.1, s.gap + max(map(abs, s.at)) + 1, 1.2, lambda x, y, z, along, s=s: w.put(x, y, z, EDGE[s.theme]) if through(w.at(x, y, z)) and w.at(x, y, z) != VOID else None)

    def pier(x: int, y: int, z: int, along: float) -> None:
        w.put(x, y, z, M + pick(['polished_andesite', ('andesite', 2), 'stone_bricks', 'cracked_stone_bricks'], way.seed, 'pier', x, z))
        if along > COLUMN + 1 and h01(way.seed, 'under', x, z) < 0.8:
            w.put(x, y - 1, z, M + pick(['andesite', 'stone_bricks'], way.seed, 'under', x, z))
        for up in (1, 2, 3):
            w.put(x, y + up, z, AIR)

    w.spoke(way.pier, SURFACE, COLUMN + 0.1, way.mouth + 0.8, 1.3, pier)
    stones(w)
    for i, quarter, which in way.sets:
        w.furnish(i, quarter, which)
    for i, angle in way.lamps:
        w.lamp(i, angle)
    for i, angle in way.doors:
        alone(w, i, angle)
    for s in storeys:
        if s.theme == 'garden':
            daylight(w, s)

    # The column, and what goes up and down it.
    away = rad(way.tongues[0] + 180)
    anomaly_marker(b, MID, foot, MID, 'apoc_anomaly:inverted_column', at=(0, 0, 0), radius=COLUMN, height=SURFACE + 1 - foot + 1)
    x, z = MID + round(math.cos(away)), MID + round(math.sin(away))
    y = foot + 4
    side = (1.45 * math.cos(away) - (x - MID), 1.45 * math.sin(away) - (z - MID))
    anomaly_marker(b, x, y, z, 'apoc_anomaly:ball_lightning', at=(side[0], 0, side[1]), route=((side[0], 0, side[1]), (side[0], SURFACE - 5 - y, side[1])))
    crusher(w)
    ledge(w)

    for n, (make, (i, angle, out, corner)) in enumerate(zip((study, camp), way.clouds)):
        w.room(corner, way.rooms_low[n], make)
        s = storeys[i]
        x, z = spot(angle, out, s.at)
        to_i, to_angle, to_out = way.out_of[n]
        t = storeys[to_i]
        to = (*spot(to_angle, to_out, t.at), t.low)
        # Into the room looking down its length, out of it looking to the middle of the storey.
        inward = math.degrees(math.atan2(-(x - w.comes_in[0]), z - w.comes_in[2]))
        w.cloud(x, s.low, z, w.comes_in, round(heading(corner, 2, 4) - (angle * way.turn + 90)))
        out_yaw = math.degrees(math.atan2(-(MID - to[0]), MID - to[1]))
        w.cloud(*w.goes_out, (to[0], to[2], to[1]), round((out_yaw - heading(corner, 2, 4)) % 360))
        w.outs.append((to[0], float(to[2]), to[1]))
    for i, angle, out, look in way.boxes:
        x, z = spot(angle, out, storeys[i].at)
        dx, dz = MID - x, MID - z
        loot(b, x, storeys[i].low, z, look, ('east' if dx > 0 else 'west') if abs(dx) > abs(dz) else ('south' if dz > 0 else 'north'))
    for i, angle, out, least, most in way.guards:
        x, z = spot(angle, out, storeys[i].at)
        monsters(b, x, storeys[i].low, z, least, most)
    float_up(w, foot)
    check(w, foot)
    return w


def stones(w: Well) -> None:
    """Slabs of stone round the mouth, every one of them leaning in over it, a block for a block, as if it drew them."""
    way, many = w.way, 9
    for k in range(many):
        angle = (360 * (k + 0.4 * h01(w.seed, 'stone', k)) / many) % 360
        off = lambda a: abs((angle - a + 180) % 360 - 180)                     # noqa: E731
        if off(way.pier) < 26 or off(way.flights[0][0]) < 30:
            continue
        tall = 3 + round(2 * h01(w.seed, 'tall', k))
        whole, steps = pick([(('andesite', 'andesite_stairs'), 2), (('stone_bricks', 'stone_brick_stairs'), 1), (('cobblestone', 'cobblestone_stairs'), 1)], w.seed, 'of', k)
        # Straight along one side of the ground, whichever it is most: so its slant is even.
        inward = min(FACING, key=lambda f: FACING[f][0] * math.cos(rad(angle)) + FACING[f][1] * math.sin(rad(angle)))
        dx, dz = FACING[inward]
        x0, z0 = spot(angle, way.mouth + 2.7)
        for aside in (0, 1):
            high = tall - aside * round(h01(w.seed, 'less', k))
            for up in range(-1, high):
                x, z = x0 + dx * max(up, 0) + (dz != 0) * aside, z0 + dz * max(up, 0) + (dx != 0) * aside
                if not (0 <= x < SIZE and 0 <= z < SIZE and 0 <= x - dx < SIZE and 0 <= z - dz < SIZE):
                    continue
                y = SURFACE + 1 + up
                w.put(x, y, z, M + whole)
                if up > 0:
                    w.b.set(x - dx, y, z - dz, M + steps, {'facing': inward, 'half': 'bottom', 'shape': 'straight', 'waterlogged': 'false'})
                    if up > 1:
                        w.b.set(x, y - 1, z, M + steps, {'facing': OPPOSITE[inward], 'half': 'top', 'shape': 'straight', 'waterlogged': 'false'})


def alone(w: Well, i: int, angle: float) -> None:
    """A door that stands by itself in the black, a light over it: there is nothing behind it that is not before it."""
    x, z = spot(angle, w.way.storeys[i].wall - 2.6, w.way.storeys[i].at)
    low = w.way.storeys[i].low
    along = (0, 1) if abs(math.cos(rad(angle))) > 0.7 else (1, 0)
    facing = ('west' if math.cos(rad(angle)) > 0 else 'east') if along[1] else 'north' if math.sin(rad(angle)) > 0 else 'south'
    for a in (-1, 0, 1):
        for y in range(3):
            assert w.at(x + along[0] * a, low + y, z + along[1] * a) == AIR, 'no room for the door'
            w.put(x + along[0] * a, low + y, z + along[1] * a, M + 'smooth_quartz')
    w.put(x, low, z, door('dark_oak', facing, 'lower'))
    w.put(x, low + 1, z, door('dark_oak', facing, 'upper'))
    w.put(x, low + 3, z, lit('lantern'))


def daylight(w: Well, s: Storey) -> None:
    """In the garden the sun is out."""
    for x, z in w.columns():
        if x % 4 == 1 and z % 4 == 1 and s.gap < s.out(x, z) <= s.wall and w.at(x, s.low + 3, z) == AIR:
            w.b.set(x, s.low + 3, z, M + 'light', {'level': '15', 'waterlogged': 'false'})


def crusher(w: Well) -> None:
    """The death zone, and how far it has pressed the floor in."""
    i, x0, z0 = w.way.crusher
    s, b = w.way.storeys[i], w.b
    floor = s.low - 1
    for x, z in w.columns():
        out = math.hypot(x - MID - x0, z - MID - z0) + 0.5 * (h01(w.seed, 'press', x, z) - 0.5)
        if out > 5.2:
            continue
        down = 2 if out < 2.2 else 1 if out < 3.9 else 0
        for y in range(floor - down + 1, floor + 1):
            w.put(x, y, z, AIR)
        w.put(x, floor - down, z, M + (pick(['obsidian', ('crying_obsidian', 0.35)], w.seed, 'floor', x, z) if down == 2 else
                                       pick(['cracked_deepslate_tiles', 'deepslate_tiles', 'cobbled_deepslate', 'gilded_blackstone'], w.seed, 'floor', x, z) if down else
                                       pick(['black_concrete', 'cracked_deepslate_tiles', 'polished_deepslate'], w.seed, 'floor', x, z)))
    x, z = MID + round(x0), MID + round(z0)
    anomaly_marker(b, x, floor - 1, z, 'apoc_anomaly:crusher', at=(0, 1.5, 0))
    w.crushes = (x + 0.5, floor + 0.5, z + 0.5)
    rx, rz = x + round(3.2 * math.cos(rad(w.way.relic_angle))), z + round(3.2 * math.sin(rad(w.way.relic_angle)))
    y = floor + 1 if not through(w.at(rx, floor, rz)) else floor
    w.relic(rx, y, rz, 1.0)
    assert math.dist((rx + 0.5, y + 0.9, rz + 0.5), w.crushes) > 2.4
    # Lit from nowhere: black stone shows nothing of itself otherwise.
    for k in range(4):
        lx, lz = x + round(3.5 * math.cos(math.tau * (k + 0.5) / 4)), z + round(3.5 * math.sin(math.tau * (k + 0.5) / 4))
        if w.at(lx, floor + 3, lz) == AIR:
            b.set(lx, floor + 3, lz, M + 'light', {'level': '13', 'waterlogged': 'false'})
    # What fell in here is as flat as it gets: doors, table tops, cloth.
    flat = [(M + 'oak_trapdoor', {'facing': 'north', 'half': 'bottom', 'open': 'false', 'powered': 'false', 'waterlogged': 'false'}), M + 'red_carpet', M + 'white_carpet', M + 'heavy_weighted_pressure_plate',
            (M + 'spruce_trapdoor', {'facing': 'east', 'half': 'bottom', 'open': 'false', 'powered': 'false', 'waterlogged': 'false'}), M + 'cyan_carpet', M + 'birch_pressure_plate', M + 'yellow_carpet']
    for k, what in enumerate(flat):
        px, pz = x + round((1.6 + 2.6 * h01(w.seed, 'flat', k)) * math.cos(2.4 * k)), z + round((1.6 + 2.6 * h01(w.seed, 'flat', k)) * math.sin(2.4 * k))
        py = next(y for y in range(floor - 2, floor + 1) if w.at(px, y, pz) != AIR and w.at(px, y + 1, pz) == AIR) + 1 if w.at(px, floor + 1, pz) == AIR else 0
        if py and (px, pz) not in ((x, z), (rx, rz)):
            w.put(px, py, pz, what)


def ledge(w: Well) -> None:
    """A bit of floor that hangs on nothing, the right way up, beside the column on the ball's side."""
    y, angle = w.way.ledge
    a = rad(angle)
    for x, z in w.columns():
        along = (x - MID) * math.cos(a) + (z - MID) * math.sin(a)
        aside = abs(-(x - MID) * math.sin(a) + (z - MID) * math.cos(a))
        if COLUMN + 0.1 < along < COLUMN + 2.6 and aside < 1.6:
            assert w.at(x, y, z) == AIR, f'the ledge is in {w.at(x, y, z)} at {x, y, z}'
            w.put(x, y, z, M + 'oak_planks')
            w.put(x, y - 1, z, slab('dark_oak') if h01(w.seed, 'ledge', x, z) < 0.7 else AIR)
    x, z = spot(angle, COLUMN + 1.7)
    w.relic(x, y + 1, z, 0.35)


def float_up(w: Well, foot: int) -> None:
    """What falls out of it: slowly, and up."""
    b, seed = w.b, w.seed

    def of(which: str, k: int) -> dict[Cell, Look]:
        if which == 'chair':
            return {(0, 0, 0): seat('dark_oak', 'east')}
        if which == 'door':
            return {(0, 0, 0): door('oak', 'north', 'lower'), (0, 1, 0): door('oak', 'north', 'upper')}
        if which == 'table':
            return {(0, 0, 0): post('dark_oak_fence'), (0, 1, 0): M + 'heavy_weighted_pressure_plate'}
        if which == 'frame':
            return {(x, y, 0): M + 'smooth_quartz' if x in (0, 3) or y in (0, 3) else (M + 'glass_pane', {'east': 'true', 'west': 'true', 'north': 'false', 'south': 'false', 'waterlogged': 'false'})
                    for x in range(4) for y in range(4)}
        if which == 'books':
            return {(0, 0, 0): M + 'bookshelf', (0, 1, 0): M + 'bookshelf', (1, 0, 0): M + 'bookshelf'}
        if which == 'lamp':
            return {(0, 0, 0): M + 'polished_blackstone', (0, 1, 0): post('dark_oak_fence'), (0, 2, 0): post('dark_oak_fence'), (0, 3, 0): lit('lantern')}
        if which == 'stairs':
            return {(k, k, v): seat('stone_brick', 'east') for k in range(4) for v in (0, 1)}
        if which == 'flower':
            return {(0, 0, 0): M + 'potted_red_tulip'}
        if which == 'cube':
            return {(x, y, z): M + 'black_concrete' for x in range(2) for y in range(2) for z in range(2)}
        r = 0.8 + 0.9 * h01(seed, 'r', k)
        return {c: M + n for c, n in lump((seed, 'lump', k), (r, r * 0.8, r), lambda x, y, z, depth: pick(['bricks', 'stone_bricks', 'andesite', 'cobblestone'], seed, k, x, y, z)).items()}

    # In the shaft what was in the rooms, a thing here and there; at its mouth what it is built of.
    things = ['cube', 'chair', 'flower', 'door', 'books', 'chair', 'lamp', 'table', 'lump', 'chair', 'lump', 'stairs', 'lump']
    for k, which in enumerate(things):
        up = foot + 3.5 + (SURFACE + 3 - foot - 3.5) * (k + 0.5 * h01(seed, 'up', k)) / len(things)
        angle = 137.5 * k + 40 * h01(seed, 'way', k)
        narrow = min((s.gap - max(map(abs, s.at)) for s in w.way.storeys if s.gap and s.low - 3 <= up), default=w.way.mouth)
        out = min(COLUMN + 1.1 + 1.6 * h01(seed, 'out', k), narrow - 0.6)
        x, z = MID + 0.5 + math.cos(rad(angle)) * out, MID + 0.5 + math.sin(rad(angle)) * out
        if not through(w.at(int(x), int(up), int(z))) or w.at(int(x), int(up), int(z)) == VOID:
            continue
        piece(b, x, up, z, of(which, k), turn=(5 + 10 * h01(seed, 'turn', k)) * (1 if k % 3 else -1), lean=(150 * h01(seed, 'x', k) - 75, 150 * h01(seed, 'z', k) - 75),
              bob=0.2 + 0.35 * h01(seed, 'bob', k), period=6 + 6 * h01(seed, 'period', k))
    # And over it, as far up as can be seen from anywhere: each piece many things, one over another, which go round together.
    # Its middle is what has to be in the structure, not its top.
    for k, tall in enumerate((11, 15, 19)):
        plume: dict[Cell, Look] = {}
        for n in range(tall):
            r = 1.2 + 2.6 * h01(seed, 'plume', k, n) * (1 - 0.6 * n / tall)
            way_ = math.tau * h01(seed, 'round', k, n)
            x, z = round(math.cos(way_) * r), round(math.sin(way_) * r)
            which = pick([('chair', 2), 'books', 'door', ('lump', 7), 'flower', 'stair'], seed, 'which', k, n) if 0 < n < tall - 1 else 'lump'
            stone = M + pick(['bricks', 'bricks', 'stone_bricks', 'andesite'], seed, 'stone', k, n)
            some = {'chair': {(0, 0, 0): seat('dark_oak', pick([*FACING], seed, n))}, 'books': {(0, 0, 0): M + 'bookshelf'}, 'flower': {(0, 0, 0): M + 'potted_red_tulip'},
                    'door': {(0, 0, 0): door('oak', 'north', 'lower'), (0, 1, 0): door('oak', 'north', 'upper')}, 'stair': {(0, 0, 0): seat('brick', 'east'), (1, 0, 0): seat('brick', 'east')},
                    'lump': {(0, 0, 0): stone, **({(1, 0, 0): stone} if n % 3 == 0 and n < tall * 0.6 else {}), **({(0, 1, 0): stone} if n % 4 == 1 and n < tall * 0.6 else {})}}[which]
            for (a, y, c), look in some.items():
                plume.setdefault((x + a, n + y, z + c), look)
        piece(b, MID + 0.5, HIGH - 1.5, MID + 0.5, plume, turn=(3, -4, 5)[k], lean=(6 * h01(seed, 'px', k) - 3, 6 * h01(seed, 'pz', k) - 3), bob=0.5, period=9 + 3 * k)


def check(w: Well, foot: int) -> None:
    b = w.b
    if '--show' in sys.argv:
        show(b)
    used = [name for name, _, _ in b.cells.values() if name != VOID]
    print(f'  {len(used)} blocks, {len(b.entities)} entities, {sum(n == "apoc_anomaly:anomaly_marker" for n in used)} anomalies, {len(w.relics)} relics, '
          f'{sum(n == "apoc_raid:spawn_marker" for n in used)} spawn markers, {sum(n == "apoc_raid:loot_container" for n in used)} boxes')
    assert len(used) <= 30000
    check_names(b)
    check_closed(b, SURFACE - 3)
    check_anomalies_free(b)
    crushes = lambda x, y, z: math.dist((x + 0.5, min(max(w.crushes[1], y), y + 1.8), z + 0.5), w.crushes) < 1.6 + 0.3 + 0.75  # noqa: E731

    way, storeys = w.way, w.way.storeys
    foot_way = Place(b)
    ring = spot(way.pier, way.mouth + 1)
    start = (ring[0], SURFACE + 1.0, ring[1])
    walked = foot_way.reach([start], shut=crushes)
    for i, s in enumerate(storeys):
        assert sum(1 for x, y, z in walked if y == s.low) > 12, f'storey {i} is not to be got to on foot'
    assert start in foot_way.reach([next(p for p in walked if p[1] == storeys[-1].low)], shut=crushes), 'no way back up on foot'
    lift = (MID, MID, COLUMN, foot, SURFACE + 1)
    lifted = foot_way.reach([start], shut=crushes, lift=lift)
    everywhere = foot_way.reach([start], shut=crushes, lift=lift, leaps=w.exits)
    beside = lambda p, where: any((p[0] + dx, h, p[2] + dz) in where for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)) for h in (p[1], p[1] - 0.5, p[1] + 0.5, p[1] - 1, p[1] + 1))  # noqa: E731
    best, hangs, study_ = w.relics
    assert beside(best, walked), 'the relic by the crusher is not to be got to on foot'
    assert not beside(hangs, walked) and beside(hangs, lifted), f'the bit of floor at {hangs} is not for the column alone'
    assert beside(study_, everywhere) and not beside(study_, lifted), 'the study is not for the cloud alone'
    for out in w.outs:
        assert out in walked, f'one comes out at {out}, where nobody gets otherwise'
    for (x, y, z), (name, _, _) in b.cells.items():
        if name == 'apoc_raid:loot_container':
            assert beside((x, y, z), everywhere), f'the box at {(x, y, z)} is not to be got to'
    # No cloud is in the only way: with a block round each shut off one still gets everywhere on foot.
    entries = [p for p in w.exits if p[1] in {s.low for s in storeys}]
    apart = foot_way.reach([start], shut=lambda x, y, z: crushes(x, y, z) or any(math.dist((x, z), (p[0], p[2])) < 1.3 + 0.35 and abs(y - p[1]) < 2 for p in entries))
    assert beside(best, apart) and all(sum(1 for x, y, z in apart if y == s.low) > 8 for s in storeys), 'a cloud is in the only way'
    # On any ground it may be put into.
    for name, ground in grounds(SIZE, SURFACE).items():
        world = Place(b, ground, 3)
        edge = [p for p in world.edge()]
        came = world.reach(edge, shut=lambda x, y, z: y < SURFACE - 6)
        assert start in came, f'nobody gets to the mouth on ground that is {name}'
        back = world.reach([start], shut=lambda x, y, z: y < SURFACE - 6)
        assert any(p in back for p in edge), f'nobody gets away from the mouth on ground that is {name}'


WAYS = [
    # Down it narrows: from its mouth one looks at ring within ring.
    Way(seed=21, mouth=7.4, turn=1,
        storeys=[Storey('stone', 29, 35, 9.6, 6.4), Storey('home', 19, 26, 8.6, 4.8), Storey('black', 11, 16, 7.4), Storey('black', 4, 8, 8.4)],
        flights=[(20, 2.4), (295, 2.4), (150, 2.4), (330, 2.4)], pier=250, tongues={0: 235, 1: 60},
        clouds=[(0, 60, 8.2, (-1, -1)), (1, 325, 6.9, (1, 1))], rooms_low=[12, 12], out_of=[(2, 45, 5.5), (3, 170, 6.6)],
        crusher=(3, 0, 0), relic_angle=200, ledge=(23, 55),
        sets=[(0, 2, 'lobby'), (0, 0, 'waiting'), (1, 0, 'dining'), (1, 1, 'living'), (1, 2, 'bedroom')], windows=[(0, 1), (0, 0), (1, 1), (1, 2)],
        guards=[(0, 100, 8, 1, 2), (1, 200, 7, 1, 3), (3, 270, 6, 1, 2)], boxes=[(0, 22, 9, 'crate'), (1, 250, 8, 'suitcase'), (3, 150, 7.6, 'weapon_crate')],
        lamps=[(0, 210), (0, 112), (1, 120), (1, 45), (2, 100), (3, 115), (3, 185), (3, 300)], doors=[(2, 0)]),
    # Down it widens: a hole no wider than a room, and under it more of it than there is ground for.
    Way(seed=34, mouth=5.5, turn=-1,
        storeys=[Storey('stone', 29, 35, 7.4, 4.4), Storey('home', 19, 26, 8.6, 4.8), Storey('black', 11, 16, 9.6), Storey('black', 4, 8, 8.4)],
        flights=[(340, 2.2), (305, 2.2), (72, 2.2), (247, 2.4)], pier=90, tongues={0: 200, 1: 160},
        clouds=[(0, 135, 6.1, (1, 1)), (1, 232, 6.9, (-1, -1))], rooms_low=[30, 30], out_of=[(2, 210, 6), (3, 20, 6.6)],
        crusher=(3, 0, 0), relic_angle=320, ledge=(23, 20),
        sets=[(0, 1, 'counter'), (0, 2, 'waiting'), (1, 0, 'bedroom'), (1, 1, 'kitchen'), (1, 2, 'school')], windows=[(0, 2), (1, 0), (1, 1), (1, 3)],
        guards=[(0, 40, 6, 1, 2), (1, 190, 7, 1, 3), (3, 270, 6, 1, 2)], boxes=[(0, 25, 7, 'crate'), (1, 160, 8, 'suitcase'), (3, 200, 7.6, 'weapon_crate')],
        lamps=[(0, 330), (0, 60), (1, 130), (1, 300), (2, 100), (2, 220), (3, 60), (3, 235), (3, 340)], doors=[(2, 178)]),
    # No storey is over the last one, and at the bottom of it is the sky.
    Way(seed=55, mouth=7.4, turn=1,
        storeys=[Storey('stone', 29, 35, 8.8, 5.6, (1, 0)), Storey('home', 19, 26, 8.4, 4.8, (0, 1)), Storey('garden', 11, 16, 7.4, 0, (1, -1)), Storey('black', 4, 8, 8.4)],
        flights=[(200, 2.4), (300, 2.4), (130, 2.4), (290, 2.4)], pier=20, tongues={0: 150, 1: 110},
        clouds=[(0, 32, 7.2, (-1, 1)), (1, 222, 6.6, (1, 1))], rooms_low=[12, 12], out_of=[(2, 180, 5.5), (3, 200, 6.6)],
        crusher=(3, 0, 0), relic_angle=120, ledge=(23, 330),
        sets=[(0, 1, 'lobby'), (0, 2, 'counter'), (1, 1, 'living'), (1, 2, 'dining'), (2, 1, 'tree'), (2, 0, 'park')], windows=[(0, 3), (1, 3), (1, 2)],
        guards=[(0, 200, 7, 1, 2), (1, 180, 7, 1, 3), (3, 270, 6, 1, 2)], boxes=[(0, 100, 8.5, 'crate'), (1, 97, 8, 'suitcase'), (3, 160, 7.6, 'weapon_crate')],
        lamps=[(0, 100), (0, 230), (1, 116), (1, 190), (3, 85), (3, 170), (3, 250)]),
]

if __name__ == '__main__':
    for n, way in enumerate(WAYS):
        print(f'black_well_{n}')
        build(way).b.write_nbt(OUT / f'black_well_{n}.nbt')
