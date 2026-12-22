"""静止街区 still_street: some forty blocks of a street, thrown up and bent, and the crash on it that never came to its end.

    python tools/structures/build_anomaly_still_street.py [arched|torn|folded]          (all three take a minute)

The street is laid out once, straight and level (``street``), along x: two lanes (z 0-8, asphalt at y 0) with their lines, a crossing
and its lights, kerbs, pavements with the yellow strip for the blind (z -4 to -1 and 9 to 12), lamps, a bus shelter; to the north shops
of 9 deep (z -13 to -5), windows and a door each, their colours over them, some with flats above; to the south what is left of the
fronts of the houses there. Under it run a sewer one can walk in (3 by 3, two manholes with ladders), a water main and cables, broken and
bare in one place, in the earth that came up with it. ``Bend`` (anomaly_shards) then bends it, and every block of it goes where that part
of the street went: a shop leans, stands on its side or hangs, with what is in it.

All three: a bus, a truck or a car stopped in the middle of the crash, with glass, tyres, luggage and a lamp post in the air (pieces: to look at,
not to stand on), in a bubble that slows (radius 6, from kerb to kerb). In the middle of it lies the relic that is always there. The
pavement, or another way, leads round it. The echo is about the middle of the street: a shot at one end is heard again at the other. In a
shop something has gone off, and is still on its way out of the window; a hydrant has been run over. Relics: 1.0 in the crash, 0.4 to 0.6
by the death zone, 0.3 or 0.4 upstairs and in the sewer. Ten or eleven containers, in the shops, over them and in the sewer; four places monsters come from.
Down again: in any of the columns, slowly if one crouches.

Which number (template), and what is where; y in the template, which hangs 4 to 8 over the ground:

0 arched: like the back of something asleep under it, 20 degrees up and 20 down again. y 3-24. Market (two storeys), pharmacy | alley |
  tools (two storeys), noodles. A bus has pushed a car over the one before it. The death zone is in the sewer, between the two manholes: from
  either side one gets as far as that. Up from the ground: to the west end of the road (y 11), into the east mouth of the sewer (y 5),
  to the alley and to the south pavement by the shelter (y 14).
1 torn: wrung until it came apart. The west half leans 15 degrees to the south, the east half as much to the north; only in the middle of the road
  are they as high as one another. y 1-28. Hotel (three storeys), internet cafe | the gap | pharmacy, market (two storeys). A truck is over the gap,
  its load behind it, a car goes down in it. What is left of the road in there is one piece, in the bubble; the way round is by a column
  from the cafe's side to the pharmacy's. The death zone is in the top room of the hotel, a ball lightning goes round through the gap, under the road
  and over the roofs. Up from the ground: both ends of the road, the south pavement, and between the halves by the shops.
2 folded: twenty blocks along the ground, then up what ought to be the sky, and back over itself: a half circle of radius 13, y 0-39, its end
  upside down over its beginning. Market (two storeys), pharmacy | tools, at the foot, leaning | internet cafe, on its side: its west wall is
  the floor, and the desks stick out of what was one | noodles, upside down: one walks on the ceiling, under tables. A bus has come down where the
  road is a wall. Two cars are still on their way, one on the wall and one overhead. On top of all is the underside: the sewer,
  the main and the cables, and nothing over them but sky. The death zone is with the noodles, a ball lightning goes round in the hollow. Up from
  the ground: the west end of the road, both sides of it (y 10), and by the back up to where the street hangs (y 30).

What it checks itself: from every column that comes up from the ground, by itself, one walks, jumps, climbs or rides to every shop, upper
floor, sewer, relic and container, and down again, never through the death zone; and to all of them but the relic in the crash without setting
foot in the bubble, where companions do not go; nothing of the street is under a column that comes from the ground; nothing falls or drops
off; no more than 30,000 blocks.
"""
from __future__ import annotations

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from anomaly_parts import AIR, h01, noise, pick  # noqa: E402
from anomaly_shards import Air, Bend, Model, Shard, add, container, of, top_of  # noqa: E402

# ---- The street as it was: it runs along x, the shops to the north of it. Its asphalt is at y 0, one's feet at 1.

ROAD, MID = (0, 8), 4.5                                                        # the lanes, and the middle of them (z)
FRONT, REAR, SOUTH, END = -5, -13, 13, 16                                      # the shops' windows and back wall; the fronts across the road and what is left behind them
ASPHALT, LINE, KERB, PAVING, GUIDE = 'gray_concrete', 'white_concrete', 'polished_diorite', 'smooth_stone', 'yellow_terracotta'
SOIL = ['coarse_dirt', 'dirt', 'rooted_dirt', 'packed_mud']
STONE = ['tuff', 'cobbled_deepslate', 'stone', 'andesite']
SEWER = (1, 3)                                                                 # the inside of the sewer (z), under the north lane

# What was sold where: what is over the window, of what, and what the walls and the floor are.
SHOPS = {
    'market': {'name': '便民超市', 'sub': '24小时营业', 'band': 'green_concrete', 'wall': 'white_concrete', 'floor': 'white_terracotta', 'front': 'smooth_quartz'},
    'pharmacy': {'name': '康宁大药房', 'sub': '请走侧门', 'band': 'white_concrete', 'wall': 'smooth_quartz', 'floor': 'light_gray_concrete', 'front': 'lime_concrete'},
    'tools': {'name': '老李五金', 'sub': '配钥匙 修水管', 'band': 'blue_concrete', 'wall': 'light_gray_terracotta', 'floor': 'gray_concrete', 'front': 'bricks'},
    'hotel': {'name': '朋来旅馆', 'sub': '有空房', 'band': 'purple_concrete', 'wall': 'white_terracotta', 'floor': 'brown_terracotta', 'front': 'polished_andesite'},
    'cafe': {'name': '极速网吧', 'sub': '通宵十元', 'band': 'black_concrete', 'wall': 'purple_terracotta', 'floor': 'cyan_terracotta', 'front': 'deepslate_tiles'},
    'noodles': {'name': '兰州拉面', 'sub': '今日牛肉已售完', 'band': 'red_concrete', 'wall': 'birch_planks', 'floor': 'red_terracotta', 'front': 'dark_oak_planks'},
}
GOODS = ['barrel', 'hay_block', 'honeycomb_block', 'red_wool', 'yellow_wool', 'lime_wool', 'light_blue_wool', 'orange_wool', 'white_wool', 'melon', 'pumpkin', 'dried_kelp_block', 'bookshelf', 'pink_wool']


def street(seed: int, long: int, lots: list[tuple], fronts: list[tuple[int, int, int]], lamps: list[int], manholes: list[int], crossing: int, bare: tuple[int, int], shelter: int, thin: int = 999) -> Model:
    """``lots``: a shop, from where to where along the street, how many storeys there are, and where its door is if that matters;
    ``fronts``: the same for what stands across the road, of which there is little more than the front; ``bare``: from where to
    where the ground under it has fallen off, and the pipes hang in the open; ``shelter``: where the bus stops; ``thin``: from
    where on little of the ground is left at all."""
    m = Model()
    for x in range(long):
        for z in range(REAR, END + 1):
            end = min(x, long - 1 - x)
            deep = 2.6 + 2.4 * noise((seed, 'deep'), x, 0, z, 5) + min(2.2, 0.35 * end) + (1.2 if REAR < z < FRONT else 0) - (1.6 if z > SOUTH or z < REAR + 2 else 0)
            if x >= thin:
                deep = 1.4 + 1.6 * noise((seed, 'thin'), x, 0, z, 5)
            if bare[0] <= x <= bare[1] and z > SEWER[1] + 1:
                deep = 0
            m.set(x, 0, z, _top(seed, x, z, crossing))
            m.set(x, -1, z, pick(['tuff', 'andesite', 'cobbled_deepslate'], seed, x, z, 'bed') if ROAD[0] - 1 <= z <= ROAD[1] + 1 else pick(SOIL, seed, x, z, 'bed'))
            for k in range(2, 2 + max(0, round(deep))):
                m.set(x, -k, z, pick(SOIL if k < 4 else STONE + SOIL, seed, x, k, z))
            low = -1 - max(0, round(deep))
            if h01(seed, 'root', x, z) < 0.08 and low < -1:
                m.set(x, low, z, 'rooted_dirt')
                m.set(x, low - 1, z, of('hanging_roots'))
    _pipes(m, seed, long, sum(bare) // 2)
    for lot in lots:
        _shop(m, seed, *lot[:4], _door(seed, *lot))
    _shelter(m, shelter)
    _lights(m, crossing + 6)
    for x0, x1, storeys in fronts:
        _front(m, seed, x0, x1, storeys)
    for x in lamps:
        for y in range(1, 7):
            m.set(x, y, 11, of('andesite_wall'))
        for z in (10, 9):
            m.set(x, 7, z, of('andesite_slab', type='bottom'))
        m.set(x, 7, 11, of('andesite_slab', type='bottom'))
        m.set(x, 6, 9, 'sea_lantern')
    for x in manholes:                                                        # without their covers, down into the sewer
        for y in range(-2, 1):
            m.set(x, y, SEWER[0], AIR)
        m.set(x + 1, 1, SEWER[0] + 1, of('iron_trapdoor', half='bottom', open=False, facing='north'))
    return m


def _top(seed: int, x: int, z: int, crossing: int) -> str:
    if ROAD[0] <= z <= ROAD[1]:
        if crossing <= x < crossing + 4 and z % 2 == 0:
            return LINE
        if x == crossing + 5 and z > MID:
            return LINE
        if not crossing - 2 <= x < crossing + 6 and z == 4 and x % 6 < 3:
            return LINE
        crack = abs(noise((seed, 'crack'), x, 0, z, 6)) < 0.05
        return 'black_concrete' if crack else 'cyan_terracotta' if noise((seed, 'patch'), x, 1, z, 5) > 0.45 else ASPHALT
    if z in (ROAD[0] - 1, ROAD[1] + 1):
        return KERB
    if FRONT < z < 0 or ROAD[1] < z < SOUTH:
        return GUIDE if z in (-3, 11) else 'stone_bricks' if h01(seed, 'paving', x, z) < 0.12 else PAVING
    return pick(['light_gray_concrete', 'andesite', 'cobblestone', 'coarse_dirt'], seed, x, z, 'yard')


def _pipes(m: Model, seed: int, long: int, broken: int) -> None:
    """What ran along under it: the sewer, one can walk in; the water main and the cables, one could not."""
    a, b = SEWER
    for x in range(long):
        for z in range(a - 1, b + 2):
            for y in range(-6, -1):
                inside = a <= z <= b and -5 <= y <= -3
                m.set(x, y, z, AIR if inside else pick([('bricks', 6), ('mossy_stone_bricks', 1), ('mud_bricks', 2)], seed, x, y, z, 'sewer') if y > -6 else pick(['mud_bricks', 'bricks', 'packed_mud', 'moss_block'], seed, x, z, 'bottom'))
        if not broken <= x < broken + 4:
            for z in (7, 8):
                for y in (-3, -4):
                    m.set(x, y, z, 'waxed_exposed_copper' if x % 7 else 'waxed_exposed_cut_copper')
        if x % 7 == 0:
            m.set(x, -2, 7, of('andesite_wall'))
            m.set(x, -2, 8, of('andesite_wall'))
        if not broken - 3 <= x < broken + 1:
            m.set(x, -2, 11, 'black_concrete')
            m.set(x, -3, 11, of('chain', axis='x'))


def _shelter(m: Model, x0: int) -> None:
    for x in range(x0, x0 + 6):
        for y in (1, 2, 3):
            m.set(x, y, 12, 'light_gray_concrete' if x in (x0, x0 + 5) else 'glass')
        for z in (10, 11, 12):
            m.set(x, 4, z, of('smooth_stone_slab', type='bottom'))
        if x0 < x < x0 + 5:
            m.set(x, 1, 11, of('spruce_slab', type='bottom'))
    for y in (1, 2, 3):
        m.set(x0 + 5, y, 11, 'pearlescent_froglight' if y == 2 else 'light_gray_concrete')


def _lights(m: Model, x: int) -> None:
    """The lights at the crossing: they are at red."""
    for y in range(1, 7):
        m.set(x, y, -2, of('andesite_wall'))
    for z in range(-2, 3):
        m.set(x, 7, z, of('andesite_slab', type='bottom'))
    for y, colour in ((6, 'red_concrete'), (5, 'black_concrete'), (4, 'black_concrete')):
        m.set(x, y, 2, colour)


def _shop(m: Model, seed: int, name: str, x0: int, x1: int, storeys: int, door: int) -> None:
    how = SHOPS[name]
    top = 5 * storeys
    wall, front = how['wall'], how['front']
    for x in range(x0, x1 + 1):
        for z in range(REAR, FRONT + 1):
            side, edge = x in (x0, x1), z in (REAR, FRONT)
            m.set(x, 0, z, how['floor'] if not (side or edge) else 'stone_bricks')
            for s in range(storeys):
                for y in range(5 * s + 1, 5 * s + 5):
                    m.set(x, y, z, wall if side or z == REAR else (front if s == 0 else 'bricks') if edge else AIR)
                m.set(x, 5 * s + 5, z, 'light_gray_concrete')
    # The window, from the floor up, and the door in it.
    for x in range(x0 + 1, x1):
        for y in (1, 2, 3):
            pane = AIR if h01(seed, 'pane', x, y, name) < 0.35 else 'glass'
            m.set(x, y, FRONT, AIR if x in (door, door + 1) and y < 4 else pane)
    # What it says over it, on a band that stands out a little.
    for x in range(x0, x1 + 1):
        for y in (4, 5):
            m.set(x, y, FRONT + 1, how['band'])
    lit = 'ochre_froglight' if name != 'pharmacy' else 'verdant_froglight'
    for x in (x0 + 2, x1 - 2):
        m.set(x, 5, (REAR + FRONT) // 2, lit)
        m.set(x, 4, FRONT, lit)
    mid = (x0 + x1) // 2
    for x, text in ((mid - 1, how['name']), (mid + 1, how['sub'])):
        m.set(x, 4, FRONT + 2, of('dark_oak_wall_sign', facing='south'))
        m.set(x, 4, FRONT + 2, ('minecraft:dark_oak_wall_sign', {'facing': 'south', 'text': text}))
    if name == 'pharmacy':                                                    # a cross that sticks out over the pavement
        for x, y in ((x1, 7), (x1, 8), (x1, 9)):
            m.set(x, y, FRONT + 1, 'lime_concrete')
        for x in (x1 - 1, x1 + 1):
            m.set(x, 8, FRONT + 1, 'lime_concrete')
        m.set(x1, 8, FRONT + 1, 'verdant_froglight')
    for s in range(1, storeys):                                               # flats over it, their windows
        b = 5 * s
        for x in range(x0 + 2, x1 - 1):
            if (x - x0) % 4 != 1:
                for y in (b + 2, b + 3):
                    m.set(x, y, FRONT, 'glass' if h01(seed, 'up', x, y, name) > 0.5 else AIR)
                    m.set(x, y, REAR, 'glass' if h01(seed, 'back', x, y, name) > 0.5 else AIR)
        for x in range(x0 + 1, x1):
            for z in range(REAR + 1, FRONT):
                m.set(x, b, z, pick(['oak_planks', 'spruce_planks'], seed, name, s))
        for x in (x0 + 3, x1 - 3):
            m.set(x, b + 1, FRONT + 1, 'light_gray_concrete')
            m.set(x, b + 1, FRONT + 2, of('iron_trapdoor', half='bottom', open=True, facing='south'))
    for x in range(x0, x1 + 1):                                                # its flat roof, and the low wall round that
        for z in range(REAR, FRONT + 1):
            if x in (x0, x1) or z in (REAR, FRONT):
                m.set(x, top + 1, z, front if storeys == 1 else 'bricks')
            else:
                m.set(x, top, z, 'gray_concrete')
    _stock(m, seed, name, x0, x1)


def _door(seed: int, name: str, x0: int, x1: int, storeys: int = 1, door: int | None = None) -> int:
    """The first of the two blocks its door is wide."""
    if door is not None:
        return door
    return x0 + 2 if h01(seed, name, 'door') < 0.5 else x1 - 3


def _stock(m: Model, seed: int, name: str, x0: int, x1: int) -> None:
    lo, hi = REAR + 1, FRONT - 1

    def goods(x: int, y: int, z: int) -> str:
        return 'minecraft:' + pick(GOODS, seed, name, x // 2, y, z)

    if name == 'market':
        for x in range(x0 + 3, x1 - 1, 3):
            for z in range(lo + 1, hi - 1):
                m.set(x, 1, z, goods(x, 1, z))
                m.set(x, 2, z, goods(x, 2, z) if h01(seed, 'full', x, z) > 0.2 else of('spruce_slab', type='bottom'))
        for z in range(lo, hi - 1):
            m.set(x0 + 1, 1, z, 'smooth_quartz')                               # the freezers along the wall
            m.set(x0 + 1, 2, z, 'light_blue_stained_glass')
    elif name == 'pharmacy':
        for x in range(x0 + 1, x1):
            for y in (1, 2, 3):
                m.set(x, y, lo, 'smooth_quartz' if y == 1 else pick(['white_wool', 'lime_wool', 'light_blue_wool', 'smooth_quartz', 'white_wool'], seed, x, y))
        for x in range(x0 + 1, x1 - 2):
            m.set(x, 1, lo + 3, 'smooth_quartz')
        m.set(x0 + 3, 2, lo + 3, of('brewing_stand'))
        m.set(x0 + 5, 2, lo + 3, of('potted_fern'))
    elif name == 'tools':
        for x in range(x0 + 1, x1):
            m.set(x, 1, lo, pick(['iron_block', 'smithing_table', 'crafting_table', 'fletching_table', 'barrel', 'stonecutter'], seed, x))
            m.set(x, 3, lo, of('spruce_slab', type='top'))
            if h01(seed, 'hook', x) < 0.6:
                m.set(x, 2, lo, of('chain', axis='y'))
        for z in range(lo + 2, hi - 1):
            m.set(x1 - 1, 1, z, pick(['barrel', 'iron_block', 'lightning_rod', 'crafting_table', 'cauldron'], seed, z, 'side'))
            m.set(x0 + 3, 1, z, 'spruce_planks')
        m.set(x0 + 3, 2, lo + 3, of('grindstone', face='floor', facing='south'))
    elif name == 'hotel':
        for x in range(x0 + 2, x1 - 2):
            m.set(x, 1, lo + 2, 'dark_oak_planks')
            for y in (1, 2, 3):
                m.set(x, y, lo, 'bookshelf' if y > 1 else 'dark_oak_planks')
        m.set(x0 + 3, 2, lo + 2, of('potted_fern'))
        for z in range(lo + 3, hi - 1):
            m.set(x1 - 1, 1, z, of('mangrove_stairs', facing='east', half='bottom'))
            m.set(x1 - 3, 0, z, 'red_wool')
    elif name == 'cafe':
        for z in (lo + 1, hi - 2):
            for x in range(x0 + 2, x1 - 1):
                m.set(x, 1, z, 'dark_oak_planks')
                m.set(x, 2, z, pick(['black_concrete', 'black_concrete', 'cyan_stained_glass', 'black_stained_glass'], seed, 'screen', x, z))
                if x % 2:
                    m.set(x, 1, z + 1, of('polished_blackstone_stairs', facing='south', half='bottom'))
    else:
        for x in (x0 + 2, x0 + 5):
            for z in (lo + 3, hi):
                m.set(x, 1, z, of('dark_oak_fence'))
                m.set(x, 2, z, of('dark_oak_pressure_plate'))
                m.set(x - 1, 1, z, of('oak_stairs', facing='west', half='bottom'))
                m.set(x + 1, 1, z, of('oak_stairs', facing='east', half='bottom'))
        for x in range(x0 + 1, x1):
            m.set(x, 1, lo, pick(['smoker', 'smooth_quartz', 'cauldron', 'smooth_quartz'], seed, x) if x != x0 + 1 else 'smoker')


def _front(m: Model, seed: int, x0: int, x1: int, storeys: int) -> None:
    """The front of a house, broken off along the top, with stubs of its floors behind, and what was on the walls."""
    wall, band = (('bricks', 'white_concrete'), ('white_terracotta', 'brown_terracotta'), ('light_gray_terracotta', 'bricks'))[(x0 + storeys) % 3]
    for x in range(x0, x1 + 1):
        high = 5 * storeys - 2 + 3.4 * noise((seed, 'top', x0), x, 0, 0, 3.5) - (2.5 if x in (x0, x1) else 0)
        for y in range(1, max(2, round(high))):
            floor, bay = y % 5 == 0, (x - x0) // 4
            window = (x - x0) % 4 in (1, 2) and y % 5 in (2, 3)
            m.set(x, y, SOUTH, AIR if window else band if floor or y == 1 else wall)
            if floor:
                for z in range(SOUTH + 1, END + 1):
                    if 1.7 + 1.6 * noise((seed, 'floor', y), x, y, 0, 3) > z - SOUTH:
                        m.set(x, y, z, 'light_gray_concrete')
            elif (x - x0) % 4 == 0 and noise((seed, 'inner', bay), x, y, 0, 3) > -0.25:          # the walls between its rooms
                paper = pick(['light_blue_terracotta', 'pink_terracotta', 'yellow_terracotta', 'light_blue_terracotta'], seed, x0, y // 5)
                m.set(x, y, SOUTH + 1, paper)
                m.set(x, y, SOUTH + 2, paper)
            if (x - x0) % 4 == 3 and y % 5 == 1 and y > 5:
                m.set(x, y, SOUTH - 1, 'light_gray_concrete')
    for x in range(x0 + 1, x1):
        for z in range(SOUTH + 1, END + 1):
            if h01(seed, 'heap', x, z) < 0.5 - 0.1 * (z - SOUTH):
                m.set(x, 1, z, pick(['bricks', 'cobblestone', 'light_gray_concrete'], seed, 'heap', x, z))


STUBS = {'minecraft:bricks': ('brick_slab', 'brick_stairs'), 'minecraft:light_gray_concrete': ('andesite_slab', 'cobblestone'), 'minecraft:smooth_stone': ('smooth_stone_slab',)}
FLOORS = {'minecraft:light_gray_concrete', 'minecraft:stone_bricks'}
FLOOR = (of(ASPHALT), of('polished_blackstone_slab'), lambda c: of(pick(['tuff', 'andesite', 'coarse_dirt'], 'under', c)))


def whose(a: Air, x: float) -> str:
    """The part of the street that is there, that far along."""
    return min(a.shards, key=lambda n: max(a.shards[n].box[0][0] - x, x - a.shards[n].box[1][0], 0))


def foot(a: Air, *p) -> Cell:
    return a.foot(whose(a, p[0]), p)


def through(a: Air, lots) -> None:
    """The doors of the shops stay doors, however they lean; not where the street stands on its end, and they are in the floor."""
    for lot in lots:
        door = _door(a.seed, *lot)
        turn = a.shards[whose(a, door)].turn
        up = turn.way((0, 1, 0), (door, 1, FRONT))[1]
        if abs(up) > 0.6:
            y = 1 if up > 0 else 3                                             # upside down one goes in over the lintel
            a.through(whose(a, door), (door, y, FRONT + 2), (door, y, FRONT - 2))


def loose(a: Air, ends: list[tuple[int, int]]) -> None:
    """What hangs out of it: the water main where the street ends (``ends``: how far along, and which way), and cables from its
    underside."""
    for x0, d in ends:
        turn = a.shards[whose(a, x0)].turn
        for k in range(-2, 4):
            for z in (7, 8):
                for y in (-3, -4):
                    if k < 2 or h01(a.seed, 'end', x0, k, z, y) < 0.6:
                        c = tuple(math.floor(v) for v in turn.there((x0 + d * k + 0.5, y + 0.5, z + 0.5)))
                        if a.holds(c) and a.empty(c) and c not in a.keep:
                            a.put(c, of('waxed_exposed_copper'))
    low: dict[tuple[int, int], int] = {}
    for c in a.of:
        if not a.empty(c) and c[1] < low.get((c[0], c[2]), 999):
            low[c[0], c[2]] = c[1]
    for (x, z), y in sorted(low.items()):
        if h01(a.seed, 'cable', x, z) < 0.022 and top_of(*a.block((x, y, z))) == 1:
            for k in range(1, 3 + int(6 * h01(a.seed, 'long', x, z))):
                c = (x, y - k, z)
                if not a.holds(c) or c in a.keep or not a.empty(c):
                    break
                a.put(c, of('chain', axis='y'))


# ---- What was on the move, and has stopped: pieces, which cannot be stood on. Their front is to the east (+x).

def sedan(paint: str, taxi: bool = False) -> dict:
    """Three wide and seven long: black tyres, a body in one colour, dark windows, a roof that is a sheet of the same colour."""
    body, cells = of(f'{paint}_concrete'), {}
    for x in range(7):
        for z in range(3):
            cells[(x, 0, z)] = of('light_gray_concrete') if x in (0, 6) else of('black_concrete') if x in (1, 5) and z != 1 else body if z != 1 else of('gray_concrete')
            cells[(x, 1, z)] = body
            if 1 <= x <= 4:
                cells[(x, 2, z)] = of('black_stained_glass')
                cells[(x, 3, z)] = of(f'{paint}_carpet')
    for z in (0, 2):
        cells[(6, 1, z)] = of('pearlescent_froglight')
        cells[(0, 1, z)] = of('redstone_block')
    cells[(6, 1, 1)] = of('polished_blackstone')
    if taxi:
        cells[(3, 3, 1)] = of('ochre_froglight')
        for x in (2, 3):
            for z in (0, 2):
                cells[(x, 1, z)] = of('white_concrete' if x == 2 else 'black_concrete')
    return cells


def bus(paint: str) -> dict:
    """A small bus, hollow: a piece holds only so many blocks."""
    cells = {}
    for x in range(10):
        for z in range(3):
            for y in range(4):
                if z == 1 and y in (1, 2) and 1 <= x <= 8:
                    continue
                cells[(x, y, z)] = of('white_concrete' if y == 3 else f'{paint}_concrete' if y == 1 or y == 2 and x in (0, 5) and z != 1 else 'black_stained_glass' if y == 2
                                      else 'black_concrete' if x in (2, 7) and z != 1 else 'gray_concrete')
    for z in (0, 2):
        cells[(9, 1, z)] = of('pearlescent_froglight')
        cells[(0, 1, z)] = of('redstone_block')
    for z in range(3):
        cells[(9, 2, z)] = of('light_blue_stained_glass')
    return cells


def truck() -> dict:
    """A box truck, its doors open at the back."""
    cells = {}
    for x in range(10):
        for z in range(3):
            cells[(x, 0, z)] = of('black_concrete') if x in (1, 2, 8) and z != 1 else of('gray_concrete')
            for y in (1, 2, 3):
                if x < 7 and not (z == 1 and y < 3 and x < 6):
                    cells[(x, y, z)] = of('white_concrete' if y != 2 or x == 6 else 'orange_concrete')
                elif x == 8 or x == 9 and y < 3:
                    cells[(x, y, z)] = of('black_stained_glass' if y == 2 else 'orange_concrete')
    for z in (0, 2):
        cells[(9, 1, z)] = of('pearlescent_froglight')
        cells[(0, 0, z)] = of('redstone_block')
    return cells


LAMP = {**{(0, y, 0): of('andesite_wall') for y in range(6)}, (0, 6, 0): of('andesite_slab', type='bottom'), (0, 6, -1): of('andesite_slab', type='bottom'), (0, 6, -2): of('andesite_slab', type='bottom'),
        (0, 5, -2): of('sea_lantern')}
PANE = {(0, 0, 0): of('light_blue_stained_glass_pane'), (1, 0, 0): of('light_blue_stained_glass_pane')}


def stopped(a: Air, p, blocks: dict, key, yaw: float = 0, lean=(0, 0)) -> None:
    """Something that hangs still where it was when it stopped, ``p`` being where that is on the street."""
    assert a.drift(a.shards[whose(a, p[0])].turn.there(p), blocks, key, spin=0, yaw=yaw, lean=lean, bob=0, force=True), f'{key} is outside'


def crash(a: Air, x: float, z: float) -> None:
    """A bus has just run into a car, and the car is on its way over the one behind it."""
    stopped(a, (x - 5.2, 3.3, z + 1.2), bus('light_blue'), 'bus', -8, (4, -14))
    stopped(a, (x + 1.6, 5.4, z - 0.6), sedan('white'), 'sedan', 34, (152, 24))
    stopped(a, (x + 5.0, 2.4, z + 2.2), sedan('yellow', True), 'taxi', 150, (-16, 20))
    stopped(a, (x + 0.6, 4.0, z + 5.6), LAMP, 'lamp', 20, (48, 30))
    parts(a, x, z, ((-1.4, 2.0, -1.9), (3.6, 6.9, 1.6), (-0.6, 6.6, 2.4), (5.4, 5.0, -2.9)), ((2.4, 2.6, -3.8, 'barrel'), (3.9, 3.8, -3.2, 'brown_wool'), (0.4, 3.0, -3.6, 'red_wool')))
    shards(a, x - 0.4, 3.7, z)


def leap(a: Air, x: float, z: float) -> None:
    """The road has just come apart: a truck is over the gap, its load behind it, one car goes down into it and one all but
    does."""
    stopped(a, (x + 0.8, 6.2, z + 0.4), truck(), 'truck', -6, (6, 22))
    stopped(a, (x - 0.6, -2.6, z + 3.6), sedan('red'), 'sedan', 20, (24, -68))
    stopped(a, (x - 6.0, 2.6, z - 2.6), sedan('yellow', True), 'taxi', 8, (0, -16))
    parts(a, x, z, ((-2.4, -1.0, 1.2), (3.2, 2.4, 3.4), (-4.6, 4.2, 3.0)), [(-5.4 - 0.9 * i, 4.6 + 1.1 * h01(a.seed, 'load', i) - 0.35 * i, 0.4 + 3 * (h01(a.seed, 'side', i) - 0.5), pick(['barrel', 'brown_wool', 'hay_block', 'honeycomb_block', 'white_wool'], a.seed, 'load', i))
                                                                                for i in range(6)])
    shards(a, x, 1.5, z, 14)


def fall(a: Air, x: float, z: float) -> None:
    """A bus has come down the road where that is a wall, nose first, onto the car that waited at the foot of it."""
    stopped(a, (x + 3.8, 5.6, z + 0.2), bus('lime'), 'bus', 176, (3, -52))
    stopped(a, (x - 2.2, 3.4, z - 0.4), sedan('white'), 'sedan', 14, (18, 38))
    stopped(a, (x - 6.0, 3.0, z + 2.8), sedan('blue'), 'second', 60, (-70, 8))
    stopped(a, (x - 1.2, 4.2, z + 5.8), LAMP, 'lamp', 100, (40, -24))
    parts(a, x, z, ((-4.4, 5.6, -2.0), (0.6, 2.0, 3.2), (-1.0, 7.2, 1.8), (-3.4, 2.2, 4.0)), ((-1.8, 6.8, -2.8, 'barrel'), (-4.4, 4.2, -3.6, 'red_wool'), (0.6, 7.6, -2.4, 'brown_wool')))
    shards(a, x - 0.8, 3.7, z)


def shards(a: Air, x: float, y: float, z: float, n: int = 22) -> None:
    """Glass, out from where they met; and what somebody had in their hands."""
    for i in range(n):
        way, up, far = h01(a.seed, 'way', i) * math.tau, h01(a.seed, 'up', i), 1.6 + 4.2 * h01(a.seed, 'far', i)
        stopped(a, (x + math.cos(way) * far, y + 4.2 * (up - 0.5), z + math.sin(way) * far * 0.8), PANE if i % 3 else {(0, 0, 0): of('white_carpet')}, ('shard', i), 360 * h01(a.seed, 'yaw', i),
                (70 - 140 * h01(a.seed, 'lean', i), 70 - 140 * h01(a.seed, 'roll', i)))


def parts(a: Air, x: float, z: float, wheels, bags) -> None:
    for i, (dx, y, dz) in enumerate(wheels):
        stopped(a, (x + dx, y, z + dz), {(0, 0, 0): of(['black_concrete', 'black_concrete', 'polished_blackstone', 'light_gray_concrete'][i % 4])}, ('part', i), 40 * i, (25 + 30 * i, 15))
    for i, (dx, y, dz, what) in enumerate(bags):
        stopped(a, (x + dx, y, z + dz), {(0, 0, 0): of(what), **({(1, 0, 0): of(what)} if i % 2 else {})}, ('bag', i), 30 + 50 * i, (30 * i - 20, 35))


def burst(a: Air, x: float, y: float, z: float) -> None:
    """Something has gone off behind a window, and the window is on its way over the road."""
    for i in range(16):
        far = 0.6 + 6.0 * (i / 16) ** 1.2
        wide = 0.7 + far * 0.45
        fire = i < 9
        blocks = {c: of(pick(['orange_stained_glass', 'yellow_stained_glass', 'shroomlight', 'orange_stained_glass', 'magma_block'], a.seed, 'fire', i, c)) for c in ((0, 0, 0), (1, 0, 0), (0, 1, 0), (0, 0, 1))[:1 + i % 4]} if fire \
            else PANE if i % 2 else {(0, 0, 0): of('oak_stairs', facing='west')}
        stopped(a, (x + wide * (2 * h01(a.seed, 'bx', i) - 1), y + 0.4 * far + wide * 0.5 * (2 * h01(a.seed, 'by', i) - 1), z + far), blocks, ('burst', i), 360 * h01(a.seed, 'byaw', i),
                (60 - 120 * h01(a.seed, 'bl', i), 60 - 120 * h01(a.seed, 'br', i)))


def fountain(a: Air, x: float, z: float) -> None:
    """A hydrant that was run over, and all the water that has come out of it."""
    for i in range(16):
        t = i / 15
        # Up in one jet, over, and down again in more and more drops.
        out, up = 5.0 * max(0.0, t - 0.25) ** 1.2, 1.6 + 13.5 * t * (1.05 - t)
        tall = 3 if i < 4 else 2 if i < 8 else 1
        for k in range(1 if i < 8 else 2):
            aside = 0 if i < 8 else (k - 0.5) * 2.6 * (t - 0.4) + 0.5 * (h01(a.seed, 'drop', i, k) - 0.5)
            stopped(a, (x + aside, up + 0.4 * k, z - out), {(0, y, 0): of('packed_ice' if h01(a.seed, 'ice', i, k, y) < 0.3 else 'light_blue_stained_glass') for y in range(tall)}, ('water', i, k), 40 * i,
                    (min(150, 190 * max(0.0, t - 0.2)), 12 * h01(a.seed, 'roll', i, k)))


def manhole(a: Air, x: int) -> None:
    """Down from the road into the sewer, on rungs."""
    round_ = {(x + dx, 0, SEWER[0] + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))}
    top, low = min(c[1] for c, (_, at) in a.of.items() if at in round_ and not a.empty(c)), foot(a, x, -5, SEWER[0])
    c = a.at(whose(a, x), (x, -1, SEWER[0]))
    for y in range(low[1], top + 3):
        if not a.empty((c[0], y, c[2])):
            a.put((c[0], y, c[2]), AIR)
    a.ladder(c[0], c[2], low[1], top, 'south', of('bricks'))


def still(a: Air, here: Cell, relic: Cell, r: float = 6) -> None:
    """The bubble that holds the crash, with what is worth walking in there for; and the echo of the whole street."""
    a.anomaly(here, 'slow_bubble', at=(0, 2.4, 0), radius=r)
    a.relic(relic, 1)
    a.anomaly(add(here, (0, 0, 2)) if a.empty(add(here, (0, 0, 2))) else add(here, (0, 1, 0)), 'echo', at=(0, 2, 0), radius=22)


def filled(a: Air, monsters, chests, flats) -> None:
    for (x, y, z), radius in monsters:
        a.monsters(a.level(a.at(whose(a, x), (x, y, z))), 1, 3 if radius > 3 else 2, radius)
    for p, kind, look, facing in chests:
        a.chest(whose(a, p[0]), p, container(kind), look, facing)
    for name, x0, x1, storey in flats:                                         # who lived over the shop
        b, colour = 5 * storey + 1, pick(['red', 'blue', 'green', 'orange'], a.seed, name, storey)
        for p, blocks, facing in (((x0 + 2, b, REAR + 2), [((0, 0, 0), of(f'{colour}_bed', part='foot', facing='north')), ((0, 0, -1), of(f'{colour}_bed', part='head', facing='north'))], 'south'),
                                  ((x0 + 5, b, REAR + 1), [((0, 0, 0), of('dark_oak_planks')), ((0, 1, 0), of('black_concrete'))], 'south'),
                                  ((x1 - 2, b, REAR + 1), [((0, 0, 0), of('bookshelf')), ((0, 1, 0), of('bookshelf'))], 'south'),
                                  ((x0 + 5, b, FRONT - 2), [((0, 0, 0), of('dark_oak_fence')), ((0, 1, 0), of('dark_oak_pressure_plate')), ((-1, 0, 0), of('oak_stairs', facing='west')), ((1, 0, 0), of('oak_stairs', facing='east'))], 'south')):
            a.thing(whose(a, p[0]), p, blocks, facing)
        c = a.at(whose(a, x0), ((x0 + x1) // 2, b + 3, (REAR + FRONT) // 2))
        if a.empty(c) and not a.empty(add(c, (0, 1, 0))):
            a.put(c, of('lantern', hanging=True))


# ---- The first: arched, like the back of something that sleeps under it.

def arched(seed: int) -> Air:
    lots = [('market', 1, 11, 2), ('pharmacy', 12, 21, 1), ('tools', 25, 34, 2), ('noodles', 35, 41, 1)]
    m = street(seed, 43, lots, [(2, 13, 3), (29, 40, 2)], [6, 38], [13, 33], 3, (14, 27), 15)
    a = Air(seed, (48, 34, 34))
    s = Shard('street', m, ((0, -9, REAR), (42, 14, END)), Bend((3.2, 9.5, 19.5), MID, [(43, -40)], 20), rough=1.5, seed=seed)
    a.hang(s)
    a.torn(s, FLOORS, 0.2, STUBS)
    through(a, lots)
    at = lambda *p: foot(a, *p)
    west, east, south, alley = at(3, 1, 6), at(39, 1, 6), at(23, 1, 11), at(23, 1, -9)
    market, pharmacy, tools, noodles = at(5, 1, -8), at(17, 1, -7), at(30, 1, -8), at(38, 1, -8)
    over_market, over_tools, sewer = at(6, 6, -9), at(30, 6, -9), at(16, -5, 2)
    a.raise_to(west, (1, 21), most=30)
    a.raise_to(sewer, (46, 17), most=30)
    a.raise_to(alley, (24, 1), most=30)
    a.raise_to(south, (22, 32), most=30)
    manhole(a, 13)
    manhole(a, 33)
    a.link(tools, over_tools, (24, 14, 8), *FLOOR)
    a.link(market, over_market, (14, 14, 3), *FLOOR)
    here = at(21, 1, 4)
    still(a, here, add(here, (1, 0, -1)))
    crash(a, 21.5, MID)
    # In the sewer, between the two ways down; from either one gets as far as that.
    a.anomaly(at(23, -5, 2), 'crusher', at=(0, 1.4, 0))
    a.relic(at(26, -5, 2), 0.5)
    a.relic(at(8, 6, -11), 0.4)
    a.relic(at(32, 6, -11), 0.3)
    filled(a, [((5, 1, -7), 3), ((29, 1, -7), 3), ((33, 1, 6), 4), ((18, -5, 2), 3)],
           [((9, 1, -12), 'large_crate', 'crate', 'south'), ((4, 1, -12), 'sack', 'sack', 'south'), ((14, 1, -11), 'medical_cabinet', 'locker', 'south'), ((19, 1, -11), 'medical_cabinet', 'file_cabinet', 'south'),
            ((27, 1, -11), 'weapon_crate', 'weapon_crate', 'south'), ((31, 1, -11), 'junk', 'crate', 'south'), ((40, 1, -7), 'junk', 'sack', 'west'), ((8, 6, -7), 'locker', 'locker', 'south'),
            ((30, 6, -7), 'suitcase', 'suitcase', 'south'), ((22, 1, 11), 'suitcase', 'suitcase', 'north'), ((28, -5, 2), 'junk', 'crate', 'west')],
           [('market', 1, 11, 1), ('tools', 25, 34, 1)])
    burst(a, 38.5, 2, -4.5)
    fountain(a, 27, 11.5)
    loose(a, [(0, -1), (42, 1)])
    places = dict(west=west, east=east, south=south, alley=alley, market=market, pharmacy=pharmacy, tools=tools, noodles=noodles, over_market=over_market, over_tools=over_tools, sewer=sewer)
    a.check_ways(places)
    a.check_round(places, (here[0] + 0.5, here[1] + 2.4, here[2] + 0.5), 6)
    return a


# ---- The second: wrung until it tore across, one half leaning to the south and one to the north.

def torn(seed: int) -> Air:
    lots = [('hotel', 1, 9, 3), ('cafe', 10, 18, 1), ('pharmacy', 26, 34, 1), ('market', 35, 43, 2)]
    m = street(seed, 45, lots, [(1, 8, 1), (28, 39, 3)], [16, 41], [8, 37], 1, (10, 16), 9)
    a = Air(seed, (48, 40, 38))
    west = Shard('west', m, ((0, -9, REAR), (18, 18, END)), Bend((2.8, 11.5, 21), MID, [(45, 0)], 9, lambda s: -15), rough=1.6, seed=seed)
    rise = math.radians(-8)
    east = Shard('east', m, ((25, -9, REAR), (44, 18, END)), Bend((27.4 - 25 * math.cos(rise), 15 - 25 * math.sin(rise), 21), MID, [(45, 0)], -8, lambda s: 15), rough=1.6, seed=seed)
    for s in (west, east):
        a.hang(s)
    for s in (west, east):
        a.torn(s, FLOORS, 0.3, STUBS)
    through(a, lots)
    at = lambda *p: foot(a, *p)
    lip, edge = at(17, 1, 4), at(27, 1, 5)
    # What is left of the road between them, in the middle of the bubble.
    here = (24, 15, 21)
    a.tread(24, 15, 21, (3, 5), of(ASPHALT), FLOOR[1], FLOOR[2], 'left')
    lobby, cafe, pharmacy, market = at(5, 1, -8), at(14, 1, -8), at(30, 1, -8), at(38, 1, -8)
    second, third, over_market, sewer = at(5, 6, -8), at(5, 11, -8), at(39, 6, -9), at(6, -5, 2)
    a.raise_to(at(2, 1, 6), (1, 23), most=30)
    a.raise_to(at(10, 1, 12), (13, 36), most=30)
    a.raise_to(at(42, 1, 6), (46, 23), most=30)
    a.raise_to(at(31, 1, -3), (24, 2), most=40)
    manhole(a, 8)
    a.join(lip, here, *FLOOR)
    a.join(here, edge, *FLOOR)
    a.link(lobby, second, (13, 13, 4), *FLOOR)
    a.link(second, third, (13, 18, 4), *FLOOR)
    a.link(market, over_market, (36, 17, 4), *FLOOR)
    # Round the bubble, for who does not want to be slow: over the gap by the shops.
    a.lift(cafe, pharmacy, (24, 12, 8), *FLOOR)
    still(a, here, add(here, (0, 0, -1)))
    leap(a, 24.5 - 2.8, MID)
    # The top room of the hotel has one bed too few, and something else in the middle of it.
    a.anomaly(at(5, 11, -9), 'crusher', at=(0, 1.4, 0))
    a.lightning(add(here, (0, 3, 3)), [(24, 25, 21), (24, 21, 32), (24, 12, 34), (23, 4, 24), (24, 5, 12), (25, 14, 3), (25, 22, 8)])
    a.relic(at(7, 11, -12), 0.6)
    a.relic(at(42, 6, -11), 0.4)
    a.relic(at(12, -5, 2), 0.4)
    filled(a, [((13, 1, -10), 3), ((38, 1, -7), 3), ((36, 1, 6), 4), ((5, 6, -8), 3)],
           [((7, 1, -9), 'suitcase', 'suitcase', 'south'), ((2, 6, -7), 'locker', 'locker', 'east'), ((3, 11, -7), 'safe', 'safe', 'east'), ((16, 1, -9), 'junk', 'crate', 'south'), ((11, 1, -7), 'junk', 'sack', 'south'),
            ((29, 1, -11), 'medical_cabinet', 'locker', 'south'), ((32, 1, -11), 'medical_cabinet', 'file_cabinet', 'south'), ((41, 1, -12), 'large_crate', 'crate', 'south'), ((40, 6, -7), 'locker', 'locker', 'south'),
            ((15, 1, 11), 'suitcase', 'suitcase', 'north'), ((13, -5, 2), 'junk', 'crate', 'west')],
           [('hotel', 1, 9, 1), ('hotel', 1, 9, 2), ('market', 35, 43, 1)])
    burst(a, 30.5, 2, -4.5)
    fountain(a, 34, 11.5)
    loose(a, [(0, -1), (18, 1), (25, -1), (44, 1)])
    places = dict(lobby=lobby, cafe=cafe, pharmacy=pharmacy, market=market, second=second, third=third, over_market=over_market, sewer=sewer)
    a.check_ways(places)
    a.check_round(places, (here[0] + 0.5, here[1] + 2.4, here[2] + 0.5), 6)
    return a


# ---- The third: it goes on along the ground, up what ought to be the sky, and back over itself.

def folded(seed: int) -> Air:
    lots = [('market', 1, 11, 2), ('pharmacy', 12, 20, 1), ('tools', 25, 33, 1), ('cafe', 37, 45, 1, 38), ('noodles', 52, 60, 1, 56)]
    m = street(seed, 62, lots, [(2, 9, 2), (26, 34, 2), (47, 58, 2)], [19, 37, 45], [7, 55], 2, (26, 50), 11, 24)
    a = Air(seed, (48, 46, 40))
    s = Shard('street', m, ((0, -9, REAR), (61, 14, END)), Bend((3.0, 9.0, 22.5), MID, [(22, 0), (40, 180)]), rough=1.4, seed=seed)
    a.hang(s)
    a.torn(s, FLOORS, 0.2, STUBS)
    through(a, lots)
    at = lambda *p: foot(a, *p)
    west, yard, side = at(2, 1, 6), at(21, 1, -9), at(14, 1, 11)
    market, over_market, pharmacy, tools, sewer = at(6, 1, -8), at(6, 6, -8), at(16, 1, -8), at(28, 1, -8), at(10, -5, 2)
    # Where the street stands on its end the shop's side wall is its floor; where it hangs, the ceiling is.
    cafe, noodles = at(38, 3, -8), at(56, 4, -8)
    top = at(58, -7, 0)
    a.raise_to(west, (2, 23), most=30)
    a.raise_to(side, (17, 37), most=30)
    a.raise_to(yard, (24, 2), most=40)
    a.raise_to(top, (38, 2), most=40)
    manhole(a, 7)
    a.link(market, over_market, (15, 13, 4), *FLOOR)
    a.lift(yard, cafe, (35, 14, 15), *FLOOR)
    # Off that column to its other side, and on up from there.
    last = a.columns[-1]
    ledge = (last['x'], last['out'], last['z'] + 3)
    a.tread(*ledge, (3, 3), *FLOOR, 'ledge')
    a.lift(ledge, noodles, (30, 21, 18), *FLOOR)
    a.lift(noodles, top, (28, 31, 2), *FLOOR)
    here = at(20, 1, 4)
    still(a, here, add(here, (1, 0, -1)))
    fall(a, 22.5, MID)
    # Those that were on their way when the road went up with them are on it still.
    for x, z, paint, taxi in ((44.5, 2.0, 'yellow', True), (52.5, 6.6, 'gray', False)):
        stopped(a, (x, 1.7, z), sedan(paint, taxi), ('parked', x), 0, (0, (x - 22) * 4.5))
    a.anomaly(at(57, 4, -7), 'crusher', at=(0, 1.4, 0))
    a.lightning(add(at(26, 1, 10), (0, 2, 0)), [(20, 20, 24), (30, 15, 27), (35, 20, 26), (35, 27, 25), (28, 31, 24), (19, 28, 24)])
    a.relic(at(54, 4, -10), 0.6)
    a.relic(at(13, -5, 2), 0.4)
    a.relic(at(52, -7, 2), 0.4)
    filled(a, [((5, 1, -7), 3), ((29, 1, -8), 3), ((9, 1, 6), 4), ((60, -7, -3), 3)],
           [((9, 1, -12), 'large_crate', 'crate', 'south'), ((4, 1, -12), 'sack', 'sack', 'south'), ((14, 1, -11), 'medical_cabinet', 'locker', 'south'), ((18, 1, -11), 'medical_cabinet', 'file_cabinet', 'south'),
            ((27, 1, -11), 'weapon_crate', 'weapon_crate', 'south'), ((8, 6, -7), 'locker', 'locker', 'south'), ((38, 3, -11), 'safe', 'safe', 'south'), ((58, 4, -10), 'junk', 'sack', 'south'),
            ((12, 1, 11), 'suitcase', 'suitcase', 'north'), ((3, -5, 2), 'junk', 'crate', 'west')],
           [('market', 1, 11, 1)])
    fountain(a, 9.5, 11.5)
    loose(a, [(0, -1), (61, 1)])
    places = dict(west=west, yard=yard, side=side, market=market, over_market=over_market, pharmacy=pharmacy, tools=tools, sewer=sewer, cafe=cafe, noodles=noodles, top=top)
    a.check_ways(places)
    a.check_round(places, (here[0] + 0.5, here[1] + 2.4, here[2] + 0.5), 6)
    return a


VARIANTS = {'arched': (arched, 1), 'torn': (torn, 2), 'folded': (folded, 3)}


def main() -> None:
    only = sys.argv[1:]
    for i, (name, (build, seed)) in enumerate(VARIANTS.items()):
        if only and name not in only:
            continue
        a = build(seed)
        a.settle()
        a.clear_round(1)
        a.check_blocks()
        a.check_grounded()
        a.write(f'still_street_{i}')


if __name__ == '__main__':
    main()
