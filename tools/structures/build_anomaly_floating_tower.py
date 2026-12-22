"""浮楼 floating_tower: one house, cut across, and each slice of it hung in the air somewhere else.

    python tools/structures/build_anomaly_floating_tower.py [apart|opened|swung]        (all three take a minute)

The house is built once, whole and upright, as it stood (``house``): 23 by 17, a ground floor and three more of 5 blocks each and
a flat roof with its huts and tanks; a hall along the middle of every storey (z 7-9), four flats off it (sw, se, nw, ne), the
lift's shaft and the stairs at the north side of the hall, the front door to the south. Its number is on the gable, as high as
two storeys: what is left of the number on each piece tells which way that one has turned. Under it are its cellar walls, pipes
and the ground it stood in. The slices (``Shard``) are cut out of that and hung by a ``Turn``; so walls, windows, papers, pipes
and furniture all go on from one to the next. A death zone pulls the slices next to it out of shape towards itself (``Pull``).

All three: anomalies are the columns, a death zone, a ball lightning that goes round the upper storeys, and two black clouds, on
the highest floor and in a flat that was bricked up and hangs by itself: nothing else leads in or out of there. Relics: 1.0 in
that flat, 0.6 on the piece of floor nearest to the death zone (one step further kills), 0.4 in the flat that hangs the wrong way
up, 0.3 at the top. Nine or ten containers, three places monsters come from. Down again: in any of the columns, slowly if one
crouches; or jump, if one has what it takes.

Which number (template), and what is where; y in the template, which hangs 8 to 14 over the ground:

0 apart: drawn apart round the shaft of the lift, which stayed where it was and is the way from the bottom (y 8) to the top (37).
  y  0-13  the ground floor with its cellar, and pieces of floor up to what is left of its ceiling
  y 12-25  the first floor, torn in two across the hall: the west half turned one way, the east half the other
  y 23-35  the second floor in three: sw is upside down, se leans so far one walks up it, ne is on the far side of the death zone
  y 33-46  the third floor and the roof, turned across the lot; the bricked-up flat off its north-west corner
  The death zone is between se and ne: the way from one to the other goes past it. Up from the ground: before the front door (y 8),
  to the west half, to the east half, and by the north corner straight to the top.
1 opened: opened like a book, along the shaft and the stairs: each storey is cut in two, the west ones lean west and the east ones
  east, 15 degrees each, and every storey is a little further up than the one below. y 0-46, the gap hardly there at the bottom and some fifteen
  blocks wide at the top. One storey of the east leaf is upside down. The death zone hangs in the gap at y 29, and pieces of floor lead across under it;
  the ball lightning goes up the gap, over it and down again. Up from the ground: to the hall at the bottom, to the second floor of the west leaf and
  to the third of the east one.
2 swung: hung by its foundations: the roof is at the bottom (y 4), the garden with its fence and the cellar on top of it all (y 45), and
  each storey is swung further round the lift. One walks on ceilings, under beds and tables. The first floor alone is the right way up,
  which is what makes one look twice. The shaft of the lift is one column from the ground to the garden, y 44; the others let out at the
  storeys. The death zone is out in the open beside the second floor, the bricked-up flat beside the garden.

What it checks itself: from every column that comes up from the ground, by itself, one walks, jumps (gaps of 3 at most, one up) or rides to every
storey, relic and container, and down again; no such way is through the death zone; nothing of the house is under a column that comes from the ground; what hangs
loose (pieces) holds nothing up and is in nobody's way; nothing falls or drops off; no more than 30,000 blocks.
"""
from __future__ import annotations

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from anomaly_parts import AIR, h01, noise, pick  # noqa: E402
from anomaly_shards import BACK, WAYS, Air, Model, Pull, Shard, Turn, add, container, of  # noqa: E402

# ---- The house as it stood: five storeys and a flat roof, 23 by 17, its front to the south (+z).

W, D, RISE, STOREYS = 23, 17, 5, 4
TOP = RISE * STOREYS
BRICK, BAND, SLAB, DADO = 'minecraft:bricks', 'minecraft:white_concrete', 'minecraft:light_gray_concrete', 'minecraft:waxed_oxidized_copper'
PLASTER, HALL = 'minecraft:smooth_quartz', 'minecraft:polished_andesite'
PAPERS = ['yellow_terracotta', 'light_blue_terracotta', 'pink_terracotta', 'lime_terracotta', 'birch_planks', 'orange_terracotta', 'bamboo_planks', 'magenta_terracotta', 'cyan_terracotta']
BOARDS = ['oak_planks', 'spruce_planks', 'birch_planks', 'dark_oak_planks']
# The four flats of a storey: where their rooms are, and their door in the wall of the hall.
FLATS = {'sw': ((2, 11), (8, 14), (5, 10)), 'se': ((14, 11), (20, 14), (17, 10)), 'nw': ((2, 2), (6, 5), (4, 6)), 'ne': ((16, 2), (20, 5), (18, 6))}
DIGITS = {
    '3': ('11110', '00001', '00001', '01110', '00001', '00001', '11110'), '4': ('00010', '00110', '01010', '10010', '11111', '00010', '00010'),
    '6': ('01110', '10000', '10000', '11110', '10001', '10001', '01110'), '7': ('11111', '00001', '00010', '00010', '00100', '00100', '00100'),
    '9': ('01110', '10001', '10001', '01111', '00001', '00001', '01110')}


def house(seed: int, number: str) -> Model:
    m = Model()

    def flat_of(x: int, z: int) -> str | None:
        return next((k for k, (a, b, _) in FLATS.items() if a[0] - 2 <= x <= b[0] + 2 and a[1] - 2 <= z <= b[1] + 2 and (x < 9 or x > 13)), None)

    def paper(s: int, x: int, z: int) -> str:
        k = flat_of(x, z)
        return 'minecraft:' + PAPERS[(s * 4 + ['sw', 'se', 'nw', 'ne'].index(k) * 3 + seed) % len(PAPERS)] if k and not 7 <= z <= 9 else PLASTER

    for s in range(STOREYS + 1):
        b = s * RISE
        # The slab, its edge a pale band all round but on the gables; then the floor on it.
        for x in range(W):
            for z in range(D):
                edge = z in (0, D - 1)
                m.set(x, b, z, BAND if edge else BRICK if x in (0, W - 1) else SLAB)
                m.set(x, b + 1, z, BRICK if min(x, z, W - 1 - x, D - 1 - z) == 0 else 'minecraft:gray_concrete' if s == STOREYS else SLAB)
        if s == STOREYS:
            break
        for x in range(W):
            for z in range(D):
                ring = min(x, z, W - 1 - x, D - 1 - z)
                for y in range(b + 2, b + RISE):
                    m.set(x, y, z, BRICK if ring == 0 else paper(s, x, z) if ring == 1 else AIR)
                if ring >= 2:
                    k = flat_of(x, z)
                    m.set(x, b + 1, z, HALL if 6 <= z <= 10 or k is None else 'minecraft:' + ('smooth_quartz' if k == 'nw' else pick(BOARDS, seed, s, k)))
        for y in range(b + 2, b + RISE):
            hall = DADO if y == b + 2 else PLASTER
            for x in range(2, W - 2):
                m.set(x, y, 6, hall)
                m.set(x, y, 10, hall)
            for z in range(11, 15):
                m.set(9, y, z, PLASTER)
                m.set(13, y, z, PLASTER)
            # The lift's shaft, bare concrete, and beside it what runs up through all of them.
            for z in range(1, 7):
                for x in (9, 13):
                    m.set(x, y, z, SLAB)
                for x in (7, 15):
                    m.set(x, y, z, PLASTER)
            for x in (10, 11, 12):
                m.set(x, y, 1, SLAB)
                m.set(x, y, 6, AIR)
            for z, pipe in ((2, 'andesite_wall'), (4, 'brick_wall')):
                m.set(8, y, z, of(pipe))
                m.set(14, y, z, of(pipe))
        for x in (10, 11, 12):                                                # the shaft has no floors
            for z in (3, 4, 5):
                for y in (b, b + 1):
                    if s:
                        m.set(x, y, z, AIR)
            for z in (2,):
                for y in range(b, b + RISE):
                    m.set(x, y, z, SLAB)
        for (x0, z0), (x1, z1), (dx, dz) in FLATS.values():
            for y in (b + 2, b + 3):
                m.set(dx, y, dz, AIR)
        # What is in the walls outside: windows, the doors of the balconies, the glass up the stairs.
        for x0, door in ((3, 7), (17, 15)):
            for z in (D - 2, D - 1):
                for x in range(x0, x0 + 3):
                    for y in (b + 2, b + 3):
                        m.set(x, y, z, _pane(seed, x, y, z, s, x0))
                if s:
                    for y in (b + 2, b + 3):
                        m.set(door, y, z, AIR)
        for x0 in (3, 17):
            for x in range(x0, x0 + 3):
                for y in (b + 3, b + 4) if x0 == 3 else (b + 2, b + 3):
                    for z in (0, 1):
                        m.set(x, y, z, _pane(seed, x, y, z, s, x0))
        for x in (10, 11, 12):
            for y in range(b + (0 if s else 5), b + RISE + 1):
                m.set(x, y, D - 1, 'minecraft:light_blue_stained_glass' if h01(seed, 'strip', x, y) > 0.12 else AIR)
                if y % RISE > 1:
                    m.set(x, y, D - 2, AIR)
        for x in (9, 13):
            for y in range(b, b + RISE + 1):
                m.set(x, y, D - 1, BAND)
        if s:
            for x0 in (2, 15):                                                # the balconies
                for x in range(x0, x0 + 6):
                    for z in (D, D + 1):
                        m.set(x, b + 1, z, SLAB)
                        m.set(x, b + 2, z, of('iron_bars') if z == D + 1 or x in (x0, x0 + 5) else AIR)
                        m.set(x, b + 3, z, AIR)
            for x in (0, 1, W - 2, W - 1):                                    # the way out at either end of the hall, once onto a fire escape
                for y in (b + 2, b + 3):
                    m.set(x, y, 8, AIR)
        for x in (5, 17):
            m.set(x, b + RISE, 8, 'minecraft:sea_lantern')
    # The ground floor: a way in from the street to the east of the stairs, and no wall between it and the hall.
    for x in range(14, 21):
        for z in range(10, 15):
            m.set(x, 1, z, 'minecraft:polished_diorite')
            for y in range(2, RISE):
                m.set(x, y, z, AIR)
    for z in (D - 2, D - 1):
        for x in range(14, 21):
            for y in range(2, RISE):
                m.set(x, y, z, AIR if 16 <= x <= 18 else 'minecraft:polished_diorite' if x in (15, 19) else BRICK)
    for x in range(15, 20):
        for z in range(D, D + 3):
            m.set(x, RISE, z, BAND)
    _roof(m, seed)
    for s in range(STOREYS):
        _stairs(m, s * RISE)
    _under(m, seed)
    for c, (name, _) in list(m.cells.items()):                                # where the plaster has come off
        if name == PLASTER and h01(seed, 'bare', *c) < 0.09:
            m.set(*c, 'minecraft:calcite')
    rows = DIGITS[number]
    for i, row in enumerate(rows):
        for j, on in enumerate(row):
            if on == '1':
                for y in (17 - 2 * i, 16 - 2 * i):
                    for k in (0, 1):
                        m.set(0, y, 3 + 2 * j + k, BAND)
                        m.set(W - 1, y, D - 4 - 2 * j - k, BAND)
    return m


def _pane(seed: int, x: int, y: int, z: int, s: int, x0: int) -> str:
    # Behind some the curtains are drawn, and somebody has left the light on.
    if h01(seed, 'lit', s, x0, z > 8) < 0.6:
        return 'minecraft:glass' if z in (0, D - 1) else 'minecraft:ochre_froglight' if h01(seed, 'curtain', x, y, z) > 0.2 else AIR
    return 'minecraft:glass' if z in (0, D - 1) and h01(seed, 'glass', x // 3, y // RISE, z) > 0.45 and h01(seed, 'pane', x, y, z) > 0.25 else AIR


def _stairs(m: Model, b: int) -> None:
    """A flight up towards the street, a landing, and one back, through the floor over it."""
    for x in range(10, 13):
        for y in range(b + 2, b + RISE):
            m.set(x, y, 10, AIR)
        for z in (12, 13, 14):
            for y in (b + RISE, b + RISE + 1):
                m.set(x, y, z, AIR)
    step = 'minecraft:stone_brick_stairs'
    for k in range(3):
        m.set(10, b + 2 + k, 11 + k, of(step, facing='south', half='bottom'))
        if k:
            m.set(10, b + 1 + k, 11 + k, of(step, facing='north', half='top'))
    for x in range(10, 13):
        m.set(x, b + 4, 14, of('stone_brick_slab', type='top'))
    m.set(12, b + 5, 13, of(step, facing='north', half='bottom'))
    m.set(12, b + 4, 13, of(step, facing='south', half='top'))
    m.set(12, b + 6, 12, of(step, facing='north', half='bottom'))
    m.set(12, b + 5, 12, of(step, facing='south', half='top'))


def _roof(m: Model, seed: int) -> None:
    b = TOP + 2
    for x in range(W):
        for z in range(D):
            if min(x, z, W - 1 - x, D - 1 - z) == 0:
                m.set(x, b, z, BRICK)
                m.set(x, b + 1, z, of('smooth_stone_slab', type='bottom'))
            else:
                for y in range(b, b + 3):
                    m.set(x, y, z, AIR)
    for x in range(9, 14):                                                    # over the stairs
        for z in range(10, 16):
            for y in range(b, b + 4):
                wall = x in (9, 13) or z in (10, 15)
                m.set(x, y, z, BAND if y == b + 3 else BRICK if wall and not (z == 10 and x in (11, 12) and y < b + 2) else AIR)
    for x in range(16, 21):                                                   # the tank, on its legs
        for z in range(3, 8):
            if (x, z) in ((16, 3), (20, 3), (16, 7), (20, 7)):
                m.set(x, b, z, of('polished_deepslate_wall'))
                continue
            for y in range(b + 1, b + 5):
                m.set(x, y, z, 'minecraft:waxed_exposed_copper' if y not in (b + 1, b + 4) else 'minecraft:polished_deepslate')
    for x, z in ((16, 3), (20, 3), (16, 7), (20, 7)):
        m.set(x, b + 1, z, 'minecraft:polished_deepslate')
    for y in range(b, b + 5):                                                 # a mast
        m.set(4, y, 4, of('iron_bars'))
    for x in (3, 5):
        m.set(x, b + 4, 4, of('iron_bars'))
        m.set(x, b + 2, 4, of('iron_bars'))


def _under(m: Model, seed: int) -> None:
    """What it was torn out of: its piles, broken at whatever length, the ground between them, the garden in front."""
    for x in range(-2, W + 2):
        for z in range(-1, D + 6):
            inside = 0 <= x < W and 0 <= z < D
            path = 15 <= x <= 19
            rough = noise((seed, 'ground'), x, 0, z, 3.4)
            edge = min(x + 2, W + 1 - x, z + 1, D + 5 - z)
            if not inside:
                if edge < 1.2 + 1.2 * rough:
                    continue
                m.set(x, 1, z, 'minecraft:smooth_stone' if path and z >= D else 'minecraft:grass_block')
                m.set(x, 0, z, 'minecraft:dirt')
            deep = round(1.4 + 2.2 * rough + (0.8 if inside else 0) + min(1.5, edge * 0.3))
            for k in range(1, deep + 1):
                m.set(x, -k, z, pick(['minecraft:coarse_dirt', 'minecraft:dirt', 'minecraft:rooted_dirt'], seed, x, k, z) if k < 3 else pick(['minecraft:cobbled_deepslate', 'minecraft:tuff', 'minecraft:stone', 'minecraft:coarse_dirt'], seed, x, k, z))
            if deep >= 1 and h01(seed, 'root', x, z) < 0.12 and (x, -deep, z) in m.cells:
                m.set(x, -deep, z, 'minecraft:rooted_dirt')
                m.set(x, -deep - 1, z, of('hanging_roots'))
    for x in (1, 7, 15, 20):
        for z in (1, 8, 14):
            long = 2 + int(3.4 * h01(seed, 'pile', x, z))
            for dx in (0, 1):
                for dz in (0, 1):
                    for k in range(1, long + (h01(seed, 'pile', x, z, dx, dz) < 0.5)):
                        m.set(x + dx, -k, z + dz, 'minecraft:gray_concrete' if k < long - 1 else 'minecraft:cobblestone')
                    if h01(seed, 'bar', x, z, dx, dz) < 0.6:
                        m.set(x + dx, -long - 1, z + dz, of('iron_bars'))
    for x, z, long in ((8, 3, 5), (14, 4, 4), (13, 12, 5), (4, 12, 4)):       # drains
        for k in range(1, long):
            m.set(x, -k, z, of('brick_wall' if x == 8 else 'andesite_wall'))


# ---- What stands about in it.

def _wool(over: bool, colour: str) -> list:
    """A bed, its head behind. One that hangs from the ceiling is made up of what it looks like: a bed cannot be turned over."""
    if over:
        return [((0, 0, 0), of(f'{colour}_wool')), ((0, 0, -1), of('white_wool'))]
    return [((0, 0, 0), of(f'{colour}_bed', part='foot', facing='north')), ((0, 0, -1), of(f'{colour}_bed', part='head', facing='north'))]


def _table(over: bool, wood: str = 'dark_oak') -> list:
    return [((0, 0, 0), of(f'{wood}_fence')), ((0, 1, 0), of(f'{wood}_slab', type='bottom') if over else of(f'{wood}_pressure_plate')),
            ((-1, 0, 0), of('oak_stairs', facing='west')), ((1, 0, 0), of('oak_stairs', facing='east'))]


def _sofa(colour: str) -> list:
    return [((x, 0, 0), of(f'{colour}_stairs', facing='north')) for x in (-1, 0, 1)]


BOOKS = [((0, 0, 0), of('bookshelf')), ((0, 1, 0), of('bookshelf'))]
FRIDGE = [((0, 0, 0), of('quartz_block')), ((0, 1, 0), of('quartz_block'))]
STOVE = [((0, 0, 0), of('smoker', facing='south')), ((1, 0, 0), of('smooth_quartz')), ((-1, 0, 0), of('smooth_quartz'))]
SET = [((0, 0, 0), of('dark_oak_planks')), ((0, 1, 0), of('black_concrete'))]
BATH = [((0, 0, 0), of('quartz_stairs', facing='west')), ((1, 0, 0), of('quartz_stairs', facing='east'))]


def furnish(a: Air, shard: str, storey: int, flats: str = 'sw se nw ne') -> int:
    """Puts back what people had in the flats of a storey that a shard has of it; how much of it there was room for."""
    s, b, n = a.shards[shard], storey * RISE + 2, 0
    over = s.turn.over
    for k in flats.split():
        (x0, z0), (x1, z1), _ = FLATS[k]
        colour = pick(['red', 'blue', 'green', 'orange', 'cyan', 'purple'], a.seed, storey, k)
        kind = pick(['bed', 'sit', 'eat'], a.seed, storey, k, 'kind') if k != 'nw' else 'cook'
        if kind == 'bed':
            things = [((x0 + 1, b, z0 + 1), _wool(over, colour), 'south'), ((x1, b, z0), BOOKS, 'south'), ((x1 - 1, b, z1), _table(over, 'spruce'), 'south'), ((x0 + 4, b, z0), SET, 'south')]
        elif kind == 'sit':
            things = [((x0 + 2, b, z0), _sofa('mangrove' if colour in ('red', 'orange') else 'warped'), 'south'), ((x0 + 2, b, z1), SET, 'north'), ((x1, b, z0), BOOKS, 'south'), ((x1, b, z0 + 2), _wool(over, colour), 'south')]
        elif kind == 'eat':
            things = [((x0 + 2, b, z0 + 2), _table(over), 'south'), ((x1 - 1, b, z0), STOVE, 'south'), ((x0, b, z0), FRIDGE, 'south'), ((x1, b, z1), BOOKS, 'north')]
        else:
            things = [((x0 + 1, b, z0), STOVE, 'south'), ((x0 + 3, b, z0), FRIDGE, 'south'), ((x0, b, z1), BATH, 'north')]
        for p, blocks, facing in things:
            n += a.thing(shard, p, blocks, facing)
        if not over:
            n += a.thing(shard, ((x0 + x1) // 2, b, z0 + 1), RUG, 'south')
        n += lamp(a, shard, ((x0 + x1) // 2, b + 2, (z0 + z1) // 2))
    for x in (4, 12, 18):                                                     # and in the hall
        n += lamp(a, shard, (x, b + 2, 8))
    return n


RUG = [((x, 0, z), of('red_carpet' if x else 'brown_carpet')) for x in (-1, 0, 1) for z in (0, 1)]


def lamp(a: Air, shard: str, p) -> bool:
    """A lamp on its chain, from the ceiling or from where there was one."""
    c = a.at(shard, p)
    up = -1 if a.shards[shard].turn.over else 1
    while a.holds(add(c, (0, up, 0))) and a.empty(add(c, (0, up, 0))) and a.of.get(add(c, (0, up, 0)), ('',))[0] == shard:
        c = add(c, (0, up, 0))
    low = add(c, (0, -up, 0))
    if not all(a.holds(q) and a.empty(q) and q not in a.keep for q in (c, low, add(low, (0, -up, 0)))):
        return False
    a.put(c, of('chain', axis='y'))
    a.put(low, of('lantern', hanging=up > 0))
    return True


def debris(m: Model, a: Air, n: int, where, key: str, most: int = 4) -> int:
    """Up to ``n`` pieces out of the house, hung where ``where`` says."""
    hung = 0
    for i in range(n * 6):
        if hung >= n:
            break
        size = [1 + int(most * h01(a.seed, key, i, 'size', j) ** 1.3) for j in range(3)]
        at = [int(h01(a.seed, key, i, 'at', j) * v) for j, v in enumerate((W, TOP + 2, D))]
        got = {(x, y, z): m.cells[(at[0] + x, at[1] + y, at[2] + z)] for x in range(size[0]) for y in range(size[1]) for z in range(size[2])
               if m.solid((at[0] + x, at[1] + y, at[2] + z)) and m.cells[(at[0] + x, at[1] + y, at[2] + z)][0] not in LOOSE}
        got = _whole(got)
        if len(got) < 2 or len(got) > 60:
            continue
        p = where(i)
        if p and a.drift(p, got, (key, i)):
            hung += 1
    return hung


LOOSE = {'minecraft:lantern', 'minecraft:hanging_roots', 'minecraft:sea_lantern'}


def _whole(cells: dict) -> dict:
    """The largest part of them that hangs together."""
    left, best = set(cells), set()
    while left:
        todo, part = [left.pop()], set()
        while todo:
            c = todo.pop()
            part.add(c)
            for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                q = add(c, d)
                if q in left:
                    left.remove(q)
                    todo.append(q)
        best = max(best, part, key=lambda s: (len(s), sorted(s)))
    return {c: cells[c] for c in best}


STUBS = {BRICK: ('brick_stairs', 'brick_slab', 'brick_wall'), SLAB: ('andesite_slab', 'andesite_stairs', 'cobblestone', 'andesite'), HALL: ('polished_andesite_slab', 'andesite'),
         BAND: ('smooth_quartz_slab', 'diorite_wall', 'smooth_quartz_stairs'), PLASTER: ('smooth_quartz_slab', 'diorite')}
FLOORS = {SLAB, HALL, 'minecraft:gray_concrete'} | {'minecraft:' + b for b in BOARDS}


def rubble(c) -> tuple:
    return of(pick(['light_gray_concrete', 'andesite', 'cobblestone', 'stone'], 'rubble', c))


# What the pieces between are of: whole, half, and what hangs under them.
FLOOR, ROUGH = (of(HALL), of('polished_andesite_slab'), rubble), (of(SLAB), of('andesite_slab'), rubble)


def plate(a: Air, shard: str, p, facing: str, text: str) -> None:
    """A number on a wall, if it still has one."""
    c, f = a.at(shard, p), a.shards[shard].turn.flat(facing)
    back = add(c, WAYS[BACK[f]])
    if a.holds(c) and a.empty(c) and c not in a.keep and a.name(back) in (PLASTER, DADO, BRICK, BAND, 'minecraft:polished_diorite'):
        a.put(c, of('dark_oak_wall_sign', facing=f), {'id': 'minecraft:sign', 'is_waxed': 1, 'front_text': {'has_glowing_text': 0, 'color': 'white', 'messages': ['""', f'"{text}"', '""', '""']}})


def numbers(a: Air, shard: str, storey: int, first: int) -> None:
    b = storey * RISE + 3
    for i, (k, (_, _, (x, z))) in enumerate(FLATS.items()):
        plate(a, shard, (x + (1 if k in ('sw', 'nw') else -1), b, 7 if z == 6 else 9), 'south' if z == 6 else 'north', str(first * 100 + i + 1))


def hang(a: Air, shards: list[Shard]) -> None:
    for s in shards:
        a.hang(s)
        a.torn(s, FLOORS, 0.16, STUBS if s.rough else None)
        (x0, y0, z0), (x1, y1, z1) = s.box
        if s.rough:
            for b in range(0, TOP, RISE):
                feet = b + (4 if s.turn.over else 2)
                if not y0 <= b + 2 < y1:
                    continue
                for _, _, (x, z) in FLATS.values():
                    if x0 < x < x1 and z0 < z < z1:
                        a.through(s.name, (x, feet, z - 2), (x, feet, z + 2))
                for x, on in ((-1, x0 <= 0), (W, x1 >= W - 1)):                # out at either end of the hall
                    if on and b and z0 < 8 < z1:
                        a.through(s.name, (x, feet, 8), (2 if x < 0 else W - 3, feet, 8))
        print(f'  {s.name}: {sum(1 for c, (n, _) in a.of.items() if n == s.name and not a.empty(c))} blocks, {s.lost} in the way')


def but(m: Model, *changes) -> Model:
    """The same house with some of it otherwise: ``(from, to, block)`` each."""
    other = Model()
    other.cells = dict(m.cells)
    for lo, hi, block in changes:
        other.fill(lo, hi, block)
    return other


def swarm(a: Air, at, near: float, far: float, tall: float, key: str):
    """Round ``at``, the nearer the more of it."""
    def where(i: int):
        way, out = h01(a.seed, key, i, 'way') * math.tau, near + (far - near) * h01(a.seed, key, i, 'out') ** 1.4
        return (at[0] + math.cos(way) * out, at[1] + tall * (2 * h01(a.seed, key, i, 'up') - 1), at[2] + math.sin(way) * out)
    return where


def filled(a: Air, m: Model, what: dict) -> None:
    """What there is to be had in it, and who is about; then what people had, where there is still room for that."""
    for shard, p, chance in what['relics']:
        a.relic(a.foot(shard, p), chance)
    for shard, p, least, most in what['monsters']:
        a.monsters(a.level(a.at(shard, p)), least, most)
    for shard, p, kind, look, facing in what['chests']:
        a.chest(shard, p, container(kind), look, facing)
    for shard, storey, flats in what['flats']:
        # Which storey is which nobody can tell any more: the numbers on the doors do not go up.
        print(f'  {shard}: {furnish(a, shard, storey, flats)} things')
        numbers(a, shard, storey, [5, 2, 3, 1][storey])


# ---- The first: the storeys drawn apart, one over the other, round the shaft of the lift that stayed as it was.

def apart(seed: int, number: str) -> Air:
    m, a = house(seed, number), Air(seed)
    crusher = (36.5, 26.0, 18.5)
    a.pulls.append(Pull(crusher, 12, 5, 2.8))
    lift = (24, 20)                                                            # the middle of the shaft, x and z
    a.shaft(*lift, 8, 40, 1.5)
    closed = but(m, ((2, 17, 0), (6, 19, 1), BRICK), ((3, 18, 0), (5, 19, 1), 'minecraft:glass'), ((4, 17, 6), (4, 18, 6), PLASTER))
    open_ = but(m, ((16, 12, 6), (19, 14, 6), AIR))
    hang(a, [
        Shard('lift', m, ((8, 4, 0), (14, 12, 8)), Turn((11.5, 8, 4.5), (24.5, 17.5, 20.5), 4), seed=seed, rough=1.3),
        Shard('lift2', m, ((8, 9, 0), (14, 14, 8)), Turn((11.5, 12, 4.5), (24.5, 28.5, 20.5), -8, (0, 3)), seed=seed, rough=1.3),
        Shard('ground', m, ((-3, -9, -2), (26, 6, 23)), Turn((11.5, 1, 4.5), (24.5, 7, 20.5), -3, (1.5, 2)), seed=seed, rough=1.6),
        Shard('top', m, ((0, 15, 0), (22, 28, 19)), Turn((11.5, 16, 4.5), (24.5, 36.5, 20.5), -13, (3, -4)), seed=seed,
              without=[((15, 14, 11), (24, 40, 20)), ((-1, 14, -1), (6, 40, 6)), ((-1, 17, 7), (1, 19, 9)), ((21, 17, 7), (23, 19, 9))]),
        Shard('vault', closed, ((0, 15, 0), (7, 20, 6)), Turn((4, 17, 3), (6, 41, 9), -36, (6, 9)), seed=seed, rough=0),
        Shard('west', m, ((0, 5, 0), (12, 11, 19)), Turn((6, 6, 8.5), (10.5, 18.5, 25), -20, (-6, 8)), seed=seed),
        Shard('east', m, ((13, 5, 0), (22, 11, 19)), Turn((18, 6, 8.5), (38, 15.5, 29), 27, (6, -9)), seed=seed),
        Shard('over', m, ((0, 9, 9), (9, 16, 19)), Turn((4.5, 13, 13), (12, 29, 40), 14, (7, -6), over=True), seed=seed),
        Shard('third_ne', open_, ((13, 10, 0), (22, 14, 8)), Turn((18, 12, 4), (40, 26, 8), 35, (17, 11)), seed=seed, rough=1.2),
        Shard('third_se', m, ((14, 10, 9), (22, 15, 19)), Turn((18, 12, 13), (39, 29, 33), -28, (-26, 12)), seed=seed, rough=1.5),
    ])

    ground, west, east, top = a.foot('ground', (11, 2, 8)), a.foot('west', (4, 7, 8)), a.foot('east', (18, 7, 8)), a.foot('top', (8, 17, 8))
    attic, roof = a.foot('ground', (17, 7, 5)), a.foot('top', (12, 22, 6))
    se, ne, over = a.foot('third_se', (18, 12, 12)), a.foot('third_ne', (18, 12, 4)), a.foot('over', (5, 14, 12))
    # Up from the ground: before the front door; into the hall of the west half, by the door that led onto a fire escape;
    # the same in the east half; and all the way to the top, where the corner is gone.
    a.raise_to(ground, (30, 41))
    a.raise_to(west, (3, 24), most=30)
    a.raise_to(east, (44, 27))
    corner = (13, top[1], 13)
    a.tread(*corner, (3, 2), *FLOOR, 'north')
    a.join(corner, top, *FLOOR)
    a.raise_to(corner, (13, 10))
    # From one to another: the lift; the stairs of the ground floor to what is left of its ceiling, and on from there.
    a.column(*lift, top[1], 1.5, ground[1])
    a.join(ground, attic, *ROUGH)
    a.raise_to(west, (20, 26), attic)
    a.raise_to(east, (32, 28), attic)
    a.raise_to(se, (40, 28), east)
    by = (41, 28, 18)                                                          # past the death zone, on what is left between the two flats
    a.tread(*by, (3, 3), *FLOOR, 'by')
    a.join(se, by, *FLOOR, gap=1.8)
    a.join(by, ne, *FLOOR, gap=1.8)
    a.lift(west, over, (17, 20, 34), *FLOOR)
    a.lift(top, roof, (32, 37, 27), *ROUGH)
    # The flat that was bricked up, and hangs by itself: a black cloud on the roof, one in it.
    vault, inside, on_roof, by_it = a.foot('vault', (5, 17, 2)), a.foot('vault', (3, 17, 4)), a.foot('top', (3, 22, 13)), a.foot('top', (6, 22, 12))
    a.clouds_between(on_roof, vault, by_it, inside)
    a.anomaly((36, 24, 18), 'crusher', at=(0, 2, 0))
    a.relic((40, 28, 18), 0.6)
    filled(a, m, {
        'relics': [('vault', (2, 17, 2), 1), ('over', (3, 14, 13), 0.4), ('top', (18, 22, 1), 0.3)],
        'monsters': [('ground', (17, 2, 12), 1, 3), ('west', (5, 7, 12), 1, 2), ('top', (5, 17, 12), 1, 3)],
        'chests': [('ground', (14, 2, 11), 'file_cabinet', 'file_cabinet', 'south'), ('ground', (4, 2, 3), 'junk', 'crate', 'south'), ('west', (7, 7, 11), 'suitcase', 'suitcase', 'south'),
                   ('west', (2, 7, 14), 'locker', 'locker', 'north'), ('east', (19, 7, 12), 'medical_cabinet', 'locker', 'south'), ('third_ne', (17, 12, 3), 'sack', 'sack', 'south'),
                   ('third_se', (17, 12, 12), 'suitcase', 'suitcase', 'south'), ('over', (6, 14, 13), 'junk', 'sack', 'south'), ('top', (6, 17, 11), 'weapon_crate', 'weapon_crate', 'south'),
                   ('vault', (3, 17, 2), 'safe', 'safe', 'south')],
        'flats': [('ground', 0, 'sw nw ne'), ('west', 1, 'sw nw'), ('east', 1, 'se ne'), ('third_ne', 2, 'ne'), ('third_se', 2, 'se'), ('over', 2, 'sw'), ('top', 3, 'sw ne'), ('vault', 3, '')]})
    a.lightning((26, 42, 23), [(38, 30, 26), (43, 30, 19), (40, 29, 10), (24, 33, 7), (8, 36, 16), (9, 36, 30), (24, 34, 38)])
    a.check_ways({'hall': ground, 'west': west, 'east': east, 'top': top, 'roof': roof, 'over': over, 'se': se, 'ne': ne, 'vault': vault})
    debris(m, a, 14, swarm(a, crusher, 4, 9, 6, 'near'), 'near', 3)
    debris(m, a, 26, swarm(a, (24, 26, 24), 9, 23, 18, 'round'), 'round', 5)
    return a


# ---- The second: the house has opened like a book, along the lift and the stairs, and what was in the middle is still pulling at it.

def opened(seed: int, number: str) -> Air:
    m, a = house(seed, number), Air(seed)
    crusher = (24.0, 29.0, 22.0)
    a.pulls.append(Pull(crusher, 13, 5.5, 2.8))
    closed = but(m, ((2, 17, 0), (6, 19, 1), BRICK), ((3, 18, 0), (5, 19, 1), 'minecraft:glass'), ((4, 17, 6), (4, 18, 6), PLASTER))

    def leaf(name: str, box, up: float, way: int, more: float = 0, lean=(0, 0), yaw: float = 0, over: bool = False) -> Shard:
        """A part of the west leaf (``way`` -1) or the east one (1): ``up`` further along it than it was, and ``more`` further out."""
        tilt = 15 * -way
        t = math.radians(tilt)
        mid = ((box[0][0] + box[1][0] + 1) / 2, (max(0, box[0][1]) + box[1][1]) / 2, 8.5)
        along, out = mid[1] + up, (mid[0] - 13.5) + way * more
        return Shard(name, m, box, Turn(mid, (24.2 + way * 0.8 + out * math.cos(t) - along * math.sin(t), 8.5 + along * math.cos(t) + out * math.sin(t), 23), -way * 9 + yaw, (lean[0], tilt + lean[1]), over), seed=seed, rough=0.6)

    hang(a, [
        leaf('w0', ((-3, -9, -2), (13, 6, 23)), 0, -1),
        leaf('w1', ((0, 6, 0), (13, 11, 19)), 1.5, -1, 0, (3, 0), 4),
        leaf('w2', ((0, 11, 0), (13, 16, 19)), 3.5, -1, 1, (-4, 0), -5),
        leaf('w3', ((0, 16, 0), (13, 28, 19)), 6, -1, 0, (2, 3), 6),
        leaf('e0', ((14, -9, -2), (26, 6, 23)), 0, 1),
        leaf('e1', ((14, 6, 0), (22, 11, 19)), 2, 1, 1, (-3, 0), -6),
        leaf('e2', ((14, 11, 0), (22, 16, 19)), 4.5, 1, 0, (4, 0), 5, over=True),
        leaf('e3', ((14, 16, 0), (22, 28, 19)), 7, 1, 1, (-2, -4), -8),
        Shard('vault', closed, ((0, 15, 0), (7, 20, 6)), Turn((4, 17, 3), (24, 42, 6), 10, (-8, 7)), seed=seed, rough=0),
    ])
    hall, w1, w2, w3, west_roof = a.foot('w0', (11, 2, 8)), a.foot('w1', (5, 7, 8)), a.foot('w2', (5, 12, 8)), a.foot('w3', (5, 17, 8)), a.foot('w3', (6, 22, 8))
    e1, e2, e3, east_roof = a.foot('e1', (18, 7, 8)), a.foot('e2', (18, 14, 8)), a.foot('e3', (18, 17, 8)), a.foot('e3', (15, 22, 12))
    a.raise_to(hall, (27, 44))
    a.raise_to(w2, (3, 23), most=30)
    a.raise_to(e3, (46, 23), most=30)
    a.link(hall, w1, (24, 10, 30), *FLOOR)
    a.link(hall, e1, (26, 10, 14), *FLOOR)
    a.join(w1, e1, *FLOOR, near=(24, 17, 32))
    a.link(w1, w2, (20, 20, 32), *FLOOR)
    a.link(e1, e2, (29, 20, 14), *FLOOR)
    a.link(w2, w3, (18, 27, 14), *FLOOR)
    a.link(e2, e3, (30, 27, 32), *FLOOR)
    a.link(w3, west_roof, (18, 34, 32), *ROUGH)
    a.link(w3, e3, (24, 34, 14), *FLOOR)
    a.link(e3, east_roof, (31, 34, 14), *ROUGH)
    # Across under the death zone, on what has been drawn to it from both sides.
    by = (24, 26, 26)
    a.tread(*by, (3, 3), *FLOOR, 'by')
    a.join(w2, by, *FLOOR, near=(20, 25, 26))
    a.join(by, e2, *FLOOR, near=(29, 25, 26))
    a.anomaly((24, 28, 22), 'crusher', at=(0, 1.4, 0))
    a.relic((24, 26, 25), 0.6)
    vault, inside, on_roof, by_it = a.foot('vault', (5, 17, 2)), a.foot('vault', (3, 17, 4)), a.foot('w3', (3, 22, 12)), a.foot('w3', (6, 22, 11))
    a.clouds_between(on_roof, vault, by_it, inside)
    filled(a, m, {
        'relics': [('vault', (2, 17, 2), 1), ('e2', (19, 14, 13), 0.4), ('e3', (18, 22, 1), 0.3)],
        'monsters': [('e0', (17, 2, 12), 1, 3), ('w1', (5, 7, 12), 1, 2), ('w3', (5, 17, 12), 1, 3)],
        'chests': [('e0', (15, 2, 11), 'file_cabinet', 'file_cabinet', 'south'), ('w0', (4, 2, 3), 'junk', 'crate', 'south'), ('w1', (3, 7, 12), 'suitcase', 'suitcase', 'south'),
                   ('w2', (7, 12, 12), 'locker', 'locker', 'south'), ('w3', (6, 17, 11), 'weapon_crate', 'weapon_crate', 'south'), ('e1', (19, 7, 12), 'medical_cabinet', 'locker', 'south'),
                   ('e2', (17, 14, 13), 'sack', 'sack', 'south'), ('e3', (19, 17, 12), 'suitcase', 'suitcase', 'south'), ('vault', (3, 17, 2), 'safe', 'safe', 'south')],
        'flats': [('w0', 0, 'sw nw'), ('e0', 0, 'ne'), ('w1', 1, 'sw nw'), ('w2', 2, 'sw nw'), ('w3', 3, 'sw nw'), ('e1', 1, 'se ne'), ('e2', 2, 'se ne'), ('e3', 3, 'se ne')]})
    # Up the gap, over it and down it again, all day long.
    a.lightning((24, 36, 24), [(24, 18, 33), (24, 26, 36), (24, 35, 32), (24, 39, 22), (24, 33, 12), (24, 20, 11)])
    a.check_ways({'hall': hall, 'w1': w1, 'w2': w2, 'w3': w3, 'west roof': west_roof, 'e1': e1, 'e2': e2, 'e3': e3, 'east roof': east_roof, 'vault': vault})
    debris(m, a, 18, swarm(a, crusher, 4, 10, 7, 'near'), 'near', 3)
    debris(m, a, 20, swarm(a, (24, 28, 23), 12, 23, 17, 'round'), 'round', 5)
    return a


# ---- The third: upside down, its roof the lowest and its garden over everything, and each storey swung further round the lift.

def swung(seed: int, number: str) -> Air:
    m, a = house(seed, number), Air(seed)
    crusher = (10.5, 28.0, 16.5)
    a.pulls.append(Pull(crusher, 12, 5, 2.8))
    closed = but(m, ((2, 17, 0), (6, 19, 1), BRICK), ((3, 18, 0), (5, 19, 1), 'minecraft:glass'), ((4, 17, 6), (4, 18, 6), PLASTER))
    axis = (23, 23)

    def swing(name: str, box, y: float, yaw: float, lean=(0, 0), over: bool = True, **more) -> Shard:
        """Hung with the middle of its height at ``y``, round the shaft of the lift."""
        return Shard(name, m, box, Turn((11.5, (box[0][1] + box[1][1] + 1) / 2, 4.5), (axis[0] + 0.5, y, axis[1] + 0.5), yaw, lean, over), seed=seed, **more)

    a.shaft(*axis, 0, 47, 1.5)
    hang(a, [
        swing('fourth', ((0, 15, 0), (22, 28, 19)), 9, 20, (2, -3)),
        swing('second', ((8, 5, 0), (22, 11, 19)), 20.5, 255, (-3, 3), over=False),
        swing('third', ((0, 9, 0), (14, 15, 19)), 29, 130, (3, 2)),
        swing('ground', ((-3, -9, -2), (26, 5, 23)), 41, 185, (-2, 2), rough=1.6),
        Shard('vault', closed, ((0, 15, 0), (7, 20, 6)), Turn((4, 17, 3), (6, 40, 23), 70, (7, 8)), seed=seed, rough=0),
    ])
    # In those upside down one stands on what was the ceiling, or outside on the bottom of what was the floor.
    fourth, deck, second, third = a.foot('fourth', (5, 19, 8)), a.foot('fourth', (6, 14, 8)), a.foot('second', (17, 7, 8)), a.foot('third', (5, 14, 8))
    ground, soil = a.foot('ground', (17, 4, 8)), a.foot('ground', (12, -5, 9), 4)
    a.raise_at(soil, *axis)
    a.raise_to(fourth, (2, 23), most=30)
    a.raise_to(second, (23, 46), most=30)
    a.raise_to(third, (46, 23), most=30)
    a.link(fourth, deck, (36, 11, 36), *ROUGH)
    a.link(deck, second, (12, 16, 36), *FLOOR)
    a.link(second, third, (12, 24, 12), *FLOOR)
    # Out at the end of the hall and round the corner to under the front door, which is over it.
    corner = (28, 28, 38)
    a.tread(*corner, (2, 2), *FLOOR, 'corner')
    a.join(third, corner, *FLOOR)
    a.lift(corner, ground, (20, 29, 41), *FLOOR)
    a.link(ground, soil, (12, 38, 12), *ROUGH)
    # Out from under the garden to what the death zone has drawn together.
    by = (13, 25, 18)
    a.tread(*by, (3, 3), *FLOOR, 'by')
    a.join(third, by, *FLOOR, near=(12, 26, 27))
    a.anomaly((10, 26, 16), 'crusher', at=(0, 2, 0))
    a.relic(by, 0.6)
    vault, inside, on_soil, by_it = a.foot('vault', (5, 17, 2)), a.foot('vault', (3, 17, 4)), a.stand((13, 44, 24), 5), a.stand((17, 44, 27), 5)
    a.clouds_between(on_soil, vault, by_it, inside)
    filled(a, m, {
        'relics': [('vault', (2, 17, 2), 1), ('fourth', (4, 19, 13), 0.4), ('ground', (19, 4, 3), 0.3)],
        'monsters': [('fourth', (17, 19, 12), 1, 3), ('second', (17, 7, 12), 1, 2), ('ground', (17, 4, 12), 1, 3)],
        'chests': [('fourth', (18, 19, 13), 'weapon_crate', 'weapon_crate', 'south'), ('fourth', (4, 19, 3), 'locker', 'locker', 'south'), ('second', (19, 7, 12), 'suitcase', 'suitcase', 'south'),
                   ('second', (18, 7, 3), 'medical_cabinet', 'locker', 'south'), ('third', (4, 14, 12), 'sack', 'sack', 'south'), ('third', (4, 14, 3), 'suitcase', 'suitcase', 'south'),
                   ('ground', (14, 4, 11), 'file_cabinet', 'file_cabinet', 'south'), ('ground', (4, 4, 12), 'junk', 'crate', 'south'), ('vault', (3, 17, 2), 'safe', 'safe', 'south')],
        'flats': [('fourth', 3, 'sw se nw ne'), ('second', 1, 'se ne'), ('third', 2, 'sw nw'), ('ground', 0, 'sw nw ne')]})
    # Round under the garden, between the storeys.
    a.lightning((23, 30, 40), [(13, 27, 19), (22, 28, 11), (38, 29, 16), (41, 29, 30), (30, 27, 40), (12, 28, 38), (7, 28, 27)])
    a.check_ways({'fourth': fourth, 'deck': deck, 'second': second, 'third': third, 'ground': ground, 'soil': soil, 'vault': vault})
    debris(m, a, 16, swarm(a, crusher, 4, 9, 6, 'near'), 'near', 3)
    debris(m, a, 24, swarm(a, (24, 25, 24), 12, 23, 16, 'round'), 'round', 5)
    return a


VARIANTS = {'apart': (apart, 1, '7'), 'opened': (opened, 2, '4'), 'swung': (swung, 3, '9')}


def main() -> None:
    only = sys.argv[1:]
    for i, (name, (build, seed, number)) in enumerate(VARIANTS.items()):
        if only and name not in only:
            continue
        a = build(seed, number)
        a.settle()
        a.clear_round(1)
        a.check_blocks()
        a.check_grounded()
        a.write(f'floating_tower_{i}')


if __name__ == '__main__':
    main()
