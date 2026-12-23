"""Generates apoc-anomaly's anomaly spots (异象点), which apoc-ark puts into the landing area, two at a time, and moves with
each map (``data/apoc_anomaly/apoc_ark/moving_structure/anomaly_spot.json``). Each is some ten blocks across: an anomaly, what
it has done to what was there, and now and then a relic. What was there is told apart from afar by what has become of it:

  spot/crusher_{0,1,2}  a death zone over the bowl it has pressed into the ground, a ring of stones that lean in on it, and
                        lumps of the ground hanging over it
  spot/lightning_0      sand struck so hard that it splashed, and froze as glass as it did: a crown of it round a bowl, and a
                        drop over the middle. The ball goes round inside the crown, the relic is in the middle of its way
  spot/lightning_1      a great dead tree, split to the root and still glowing within, those round it thrown down away from
                        it. The ball goes round the tree, the relic is in the split
  spot/cloud_0          a torn cloud in the round hole it has left: half a tree hangs over it with no trunk under it, half a
                        boulder lies beside it, all cut as with a knife. What it had elsewhere lies about in rounds of its own
  spot/cloud_1          the same through the wall of a house that is not there, two floors of it, cut off aslant
  spot/column_0         a tree upside down: its crown hangs under a clod of turf, its roots stand up on it, and the relic is
                        among them. Up the column beside it, out of the pit the clod came from
  spot/column_1         the ground taken apart: turf, earth and rock, one slice over another, over the pit they fit, and the
                        column up through the middle of them. A corner of a wall went up with the turf, the relic is in it
  spot/bubble_0         a wall falling down on whoever is under it, and not getting there. Where the bubble ends it has fallen
  spot/bubble_1         a tree that is falling, all its splinters in the air; the relic is under it
  spot/echo_0           a camp with nobody in it between four slabs of rock, and across the fire from it the same camp again,
                        pale: what is on one side of the middle is on the other, as with what is heard here
  spot/echo_1           somebody's fire, and rock standing up on both sides of it in ever lower waves

Things that only look as if they were in the way (what hangs, what falls) are pieces, and nobody is held up by them; what is
to be walked on is of blocks. The three lowest layers are in the ground, the third its top: "footing": "dug", "depth": 3. What
is not written stays as it is, and the ground there may be some blocks higher or lower: see ``scar``.

What is asserted of each: its relic can be walked to from outside, a step up or down at a time (by the column, where there is
one), without touching what does harm; ball lightning has its way clear; the column is clear to over its top, and what one
gets out on is where one hangs; nothing that falls has nothing under it.

Run from the repository root: python tools/structures/build_anomaly_spots.py
"""
from __future__ import annotations

import json
import math
import sys
from collections import deque
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from anomaly_parts import AIR, MOST_IN_A_PIECE, OUT, ROOT, VOID, anomaly_marker, h01, lump, noise, pick, piece, relic_marker  # noqa: E402
from nbt_writer import StructureBuilder  # noqa: E402

GROUND = 2  # the top of the ground
UP = GROUND + 1  # where one stands on it
BURNT = {'minecraft:coal_block', 'minecraft:black_concrete', 'minecraft:blackstone'}
LEAF = {'persistent': 'true', 'distance': '1', 'waterlogged': 'false'}
SIDES = ((1, 0), (-1, 0), (0, 1), (0, -1))
ELSEWHERE = ROOT / 'apoc-facility/src/main/resources/assets/apoc_facility/blockstates'


# ---- What they are made with.

def put(b: StructureBuilder, x: int, y: int, z: int, of) -> None:
    """``of``: a block's name, with its properties if it has any: ``(name, {…})``. What is outside the template is left out."""
    if not (0 <= x < b.sx and 0 <= y < b.sy and 0 <= z < b.sz):
        return
    name, props = of if isinstance(of, tuple) else (of, {})
    if name.startswith('apoc_facility:'):
        # Not there in this mod's own tests, so nothing else looks: in the game a wrong one would be air.
        file = json.loads((ELSEWHERE / f'{name.split(":")[1]}.json').read_text(encoding='utf-8'))
        assert any(set(f'{k}={v}' for k, v in props.items()) == set(filter(None, key.split(','))) for key in file['variants']), of
    b.set(x, y, z, name, props)


def of_axis(name: str, axis: str) -> tuple[str, dict[str, str]]:
    return f'minecraft:{name}', {'axis': axis}


def scar(b: StructureBuilder, seed, middle: tuple[int, int], reach: float, down, of, clear: int = 5) -> None:
    """Lays the ground within ``reach`` of ``middle`` bare: ``down(x, z, out)`` blocks lower than it was, of ``of(x, z, out)``.
    The ground round it may be up to 3 blocks higher or lower. So the outermost of it leaves that as it is unless it is more
    than 2 off, and the next more than 1: a slope down or up to it, and neither a wall nor a ledge."""
    for x in range(b.sx):
        for z in range(b.sz):
            out = math.hypot(x - middle[0], z - middle[1]) + 0.7 * noise((seed, 'edge'), x, 0, z, 2.5)
            if out > reach:
                continue
            give = 2 if out > reach - 1 else 1 if out > reach - 2 else 0
            floor = GROUND if give else GROUND - down(x, z, out)
            for y in range(0, GROUND - give + 1 if give else floor):
                b.set(x, y, z, 'minecraft:coarse_dirt' if give else 'minecraft:dirt')
            on_top = of(x, z, out)
            if on_top and (not give or give == 1 and h01(seed, 'rim', x, z) < 0.6 or on_top in BURNT):
                put(b, x, floor, z, on_top)
            for y in range(floor + give + 1, GROUND + clear + 1):
                b.set(x, y, z, AIR)


def rays(seed, many: int, short: float, far: float) -> list[tuple[float, float]]:
    """Burns going out from the middle: which way each, and how far."""
    return [((i + 0.6 * h01(seed, 'ray', i)) / many * math.tau, short + (far - short) * h01(seed, 'far', i)) for i in range(many)]


def on_a_ray(burns: list[tuple[float, float]], dx: float, dz: float, wide: float = 0.8) -> bool:
    out = math.hypot(dx, dz)
    return any(out < far and math.cos(math.atan2(dz, dx) - way) > 0 and abs(out * math.sin(math.atan2(dz, dx) - way)) < wide * (1 - 0.6 * out / far) for way, far in burns)


def along(points: list[tuple[float, float, float]]) -> list[tuple[int, int, int]]:
    """The blocks along a line from point to point, each on a face of the one before it."""
    cells = [tuple(round(v) for v in points[0])]
    for a, c in zip(points, points[1:]):
        steps = 4 * max(1, math.ceil(math.dist(a, c)))
        for t in range(1, steps + 1):
            to = [round(a[k] + (c[k] - a[k]) * t / steps) for k in range(3)]
            for k in (0, 2, 1):
                if to[k] != cells[-1][k]:
                    cells.append(tuple(to[k] if j == k else cells[-1][j] for j in range(3)))
    return cells


def about(r: float, y: float, many: int = 10, uneven=lambda i: 0.0) -> list[tuple[float, float, float]]:
    """A way round, for ball lightning."""
    return [((r + uneven(i)) * math.cos(i / many * math.tau), y, (r + uneven(i)) * math.sin(i / many * math.tau)) for i in range(many)]


def turned(p, lean: tuple[float, float], yaw: float):
    """``p`` as ``FloatingPieceRenderer`` turns what is in a piece."""
    x, y, z = p
    a, c, s = math.radians(lean[1]), math.cos(math.radians(lean[1])), math.sin(math.radians(lean[1]))
    x, y = x * c - y * s, x * s + y * c
    a = math.radians(lean[0])
    y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
    a = math.radians(-yaw)
    return x * math.cos(a) + z * math.sin(a), y, -x * math.sin(a) + z * math.cos(a)


def still(b: StructureBuilder, at, blocks: dict, lean: tuple[float, float] = (0, 0), yaw: float = 0, pivot=(0.0, 0.0, 0.0)) -> None:
    """Something that hangs where it is and does not stir, leaning and turned any way: ``pivot``, a point among ``blocks``, is
    at ``at``. Of as many pieces as it takes."""
    cells = sorted(blocks, key=lambda c: (c[1], c[0], c[2]))
    for i in range(0, len(cells), MOST_IN_A_PIECE):
        part = {c: blocks[c] for c in cells[i:i + MOST_IN_A_PIECE]}
        middle = [(min(c[k] for c in part) + max(c[k] for c in part) + 1) / 2 for k in range(3)]
        there = turned([middle[k] - pivot[k] for k in range(3)], lean, yaw)
        piece(b, *(at[k] + there[k] for k in range(3)), part, lean=lean)
        b.entities[-1][1]['Rotation'] = [float(yaw), 0.0]


def chips(b: StructureBuilder, seed, many: int, where, of: list) -> None:
    """Single bits in the air, each turned its own way: ``where(i)`` says where."""
    for i in range(many):
        x, y, z = where(i)
        still(b, (x, y, z), {(0, 0, 0): pick(of, seed, 'chip', i)}, (360 * h01(seed, 'x', i) - 180, 360 * h01(seed, 'z', i) - 180), 360 * h01(seed, 'yaw', i), (0.5, 0.5, 0.5))


# ---- What is asserted.

OPEN = {AIR, 'minecraft:short_grass', 'minecraft:fern', 'minecraft:hanging_roots', 'minecraft:snow', 'minecraft:poppy', 'minecraft:spruce_sapling',
        'apoc_anomaly:anomaly_marker', 'apoc_anomaly:relic_marker', 'apoc_facility:scattered_papers'}
FALLS = {'minecraft:sand', 'minecraft:gravel'}


def solid(b: StructureBuilder, x: int, y: int, z: int) -> bool:
    name = b.get(x, y, z)[0] if 0 <= x < b.sx and 0 <= y < b.sy and 0 <= z < b.sz else VOID
    return y <= GROUND if name == VOID else name not in OPEN and not name.endswith(('_carpet', '_button'))


def check(b: StructureBuilder, harm: tuple[tuple[float, float, float], float] | None = None, column: tuple[int, int, int, int] | None = None,
          route: list[tuple[float, float, float]] = ()) -> None:
    """Asserts what the head of this file says. ``harm``: a ball not to be touched on the way; ``column``: x, y, z of its foot,
    and its height; ``route``: that of ball lightning."""
    def stands(x: int, y: int, z: int) -> bool:
        if not (solid(b, x, y - 1, z) and not solid(b, x, y, z) and not solid(b, x, y + 1, z)):
            return False
        # Of somebody 0.6 wide and 1.8 high in the middle of it.
        return not harm or math.dist((x + 0.5, min(max(harm[0][1], y), y + 1.8), z + 0.5), harm[0]) > harm[1] + 0.3

    todo = deque((x, UP, z) for x in range(-1, b.sx + 1) for z in range(-1, b.sz + 1) if x in (-1, b.sx) or z in (-1, b.sz))
    been = set(todo)
    while todo:
        x, y, z = todo.popleft()
        ways = [(x + dx, y + dy, z + dz) for dx, dz in SIDES for dy in (0, 1, -1) if not (dy == 1 and solid(b, x, y + 2, z) or dy == -1 and solid(b, x + dx, y + 1, z + dz))]
        if column and y == column[1] and math.hypot(x - column[0], z - column[2]) < 1.5:
            top = column[1] + column[3] - 1
            ways += [(cx, top, cz) for cx in range(b.sx) for cz in range(b.sz) if 1.5 <= math.hypot(cx - column[0], cz - column[2]) <= 2.3]
        for p in ways:
            if p not in been and -2 <= p[0] <= b.sx + 1 and -2 <= p[2] <= b.sz + 1 and stands(*p):
                been.add(p)
                todo.append(p)
    relics = [p for p, c in b.cells.items() if c[0] == 'apoc_anomaly:relic_marker']
    assert len(relics) == 1 and relics[0] in been, f'nobody gets to the relic at {relics}'
    if column:
        x, y, z, high = column
        shut = [(cx, cy, cz) for cx in range(x - 1, x + 2) for cz in range(z - 1, z + 2) for cy in range(y, y + high + 2) if solid(b, cx, cy, cz)]
        assert not shut and solid(b, x, y - 1, z), f'the column is not clear: {shut}'
    for i, a in enumerate(route):
        c = route[(i + 1) % len(route)]
        for k in range(8):
            p = [a[j] + (c[j] - a[j]) * k / 8 for j in range(3)]
            for cell in ((x, y, z) for x in range(b.sx) for y in range(UP - 1, b.sy) for z in range(b.sz)):
                near = [min(max(p[j], cell[j]), cell[j] + 1) for j in range(3)]
                assert math.dist(near, p) > 0.45 or not solid(b, *cell), f'the ball goes through {b.get(*cell)[0]} at {cell}'
        assert math.dist((relics[0][0] + 0.5, a[1], relics[0][2] + 0.5), a) > 1.8, 'the relic is in the way of the ball'
    for (x, y, z), (name, _, _) in b.cells.items():
        assert name not in FALLS or y == 0 or solid(b, x, y - 1, z), f'{name} at {(x, y, z)} would fall'
    rim = [(x, y, z) for (x, y, z), c in b.cells.items() if (x in (0, b.sx - 1) or z in (0, b.sz - 1)) and y > GROUND and c[0] not in (VOID, AIR)]
    assert len(rim) < 12, f'it ends where the template does: {rim}'


# ---- The spots.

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


GLASS = [f'minecraft:{n}stained_glass' for n in ('black_', 'gray_', 'light_gray_', 'white_')]


def lightning_crown(seed: int = 21) -> StructureBuilder:
    size, mid = 15, 7
    b = StructureBuilder(size, 17, size)
    burns = rays(seed, 7, 6.2, 8.2)

    def of(x: int, z: int, out: float):
        if on_a_ray(burns, x - mid, z - mid):
            return pick(['minecraft:coal_block', ('minecraft:black_concrete', 2), 'minecraft:blackstone'], seed, x, z)
        if out < 4.6:
            return GLASS[0 if out < 2.2 else 1 if out < 3.5 else 2]
        return pick([('minecraft:sand', 3), 'minecraft:smooth_sandstone'], seed, x, z) if out < 6 else None

    # A bowl, and what stood up again in the middle of it.
    scar(b, seed, (mid, mid), 8, lambda x, z, out: 0 if (x, z) == (mid, mid) else 1 if math.hypot(x - mid, z - mid) < 4.6 else 0, of)
    for x in range(size):
        for z in range(size):
            if math.hypot(x - mid, z - mid) < 4.6:  # what is under the glass shows through it
                b.set(x, GROUND - 2, z, 'minecraft:black_concrete' if math.hypot(x - mid, z - mid) < 3 else 'minecraft:smooth_basalt')
    b.set(mid, GROUND, mid, GLASS[0])
    b.set(mid, GROUND - 1, mid, 'minecraft:black_concrete')

    # The crown: tongues that lean out and thin away, low glass between them, and three ways in.
    many, gaps = 11, {2, 6, 9}
    for i in range(many):
        if i in gaps:
            continue
        way, tall = (i + 0.3 * h01(seed, 'way', i)) / many * math.tau, 4 + round(4 * h01(seed, 'tall', i))
        for up in range(tall):
            part = up / tall
            out = 5.05 + 0.2 * up + 0.035 * up * up
            for side in ((-0.8, 0, 0.8) if part < 0.35 else (0, 0.7) if part < 0.6 else (0,)):
                x, z = mid + math.cos(way) * out - math.sin(way) * side, mid + math.sin(way) * out + math.cos(way) * side
                put(b, round(x), UP + up, round(z), GLASS[min(3, int(part * 3.2 + 0.6 * h01(seed, i, up, side)))])
        # What flew off its tip.
        for k in range(1 + (tall > 5)):
            out, y = 5.6 + 0.2 * tall + 0.035 * tall * tall + 0.6 * k, UP + tall + 0.9 + 1.5 * k
            still(b, (min(max(mid + 0.5 + math.cos(way) * out, 0.3), size - 0.3), y, min(max(mid + 0.5 + math.sin(way) * out, 0.3), size - 0.3)), {(0, 0, 0): 'minecraft:glass'},
                  (50 * h01(seed, 'dx', i, k), 50 * h01(seed, 'dz', i, k)), 90 * h01(seed, 'dy', i, k), (0.5, 0.5, 0.5))
    # The drop over the middle, come off what stood up there.
    for y, r in ((UP + 3.4, 1.15), (UP + 5.6, 0.7), (UP + 7.1, 0.4)):
        blocks = lump((seed, y), (r, r * 1.15, r), lambda x, y, z, depth: 'minecraft:glass')
        piece(b, mid + 0.5, y, mid + 0.5, blocks, turn=5, bob=0.08, period=9)
    relic_marker(b, mid, UP, mid, chance=0.5)
    height = GROUND + 1.3
    way = about(3.3, height - (UP + 1), uneven=lambda i: 0.35 * (h01(seed, 'round', i) - 0.5))
    anomaly_marker(b, mid, UP + 1, mid, 'apoc_anomaly:ball_lightning', at=way[0], route=way)
    check(b, route=[(mid + 0.5 + x, height, mid + 0.5 + z) for x, _, z in way])
    return b


def lightning_tree(seed: int = 22) -> StructureBuilder:
    size, mid = 15, 7
    b = StructureBuilder(size, 18, size)
    burns = rays(seed, 11, 5, 7.4)

    def of(x: int, z: int, out: float):
        if on_a_ray(burns, x - mid, z - mid, 0.9):
            return pick([('minecraft:coal_block', 2), 'minecraft:black_concrete', GLASS[0]], seed, x, z)
        if out < 3.4:
            return pick([('minecraft:gray_concrete_powder', 2), 'minecraft:smooth_basalt', 'minecraft:black_concrete_powder'], seed, x, z)
        return pick([('minecraft:coarse_dirt', 3), 'minecraft:gray_concrete_powder', 'minecraft:gravel', 'minecraft:rooted_dirt'], seed, x, z)

    scar(b, seed, (mid, mid), 7.4, lambda x, z, out: 0, of, clear=4)
    bark = [('minecraft:dark_oak_wood', 3), 'minecraft:coal_block', (of_axis('basalt', 'y'), 1), 'minecraft:black_concrete']
    # Two halves that lean apart, the split between them right through, north to south, and as wide as somebody.
    for way, tall in ((1, 12), (-1, 8)):
        for up in range(tall):
            left = 1 - up / tall
            near = 1 + 0.12 * up + 0.024 * up * up
            half = round(1.35 * left ** 0.7)
            for i in range(round(near), round(near + 1.25 * left) + 1):
                for z in range(-half, half + 1):
                    if i > round(near) and abs(z) == half and half and up > 1:
                        continue
                    inner = i == round(near) and up < tall - 2
                    glows = inner and h01(seed, 'ember', way, up, z) < 0.85 - 0.5 * abs(z)
                    put(b, mid + way * i, UP + up, mid + z, pick([('minecraft:magma_block', 2), 'minecraft:shroomlight'], seed, 'glow', way, up, z) if glows else of_axis('stripped_dark_oak_log', 'y') if inner else pick(bark, seed, way, up, i, z))
        x = mid + way * round(1 + 0.12 * tall + 0.024 * tall * tall)
        put(b, x, UP + tall, mid, 'minecraft:dark_oak_fence')
        # What is left of its boughs.
        for k, (up, side) in enumerate(((tall - 6, 1), (tall - 4, -1), (tall - 2, 1))):
            near = round(1 + 0.12 * up + 0.024 * up * up)
            bough = along([(mid + way * near, UP + up, mid), (mid + way * (near + 1), UP + up, mid + side), (mid + way * (near + 1.6), UP + up + 2, mid + 2.6 * side)])
            for p in bough:
                put(b, *p, 'minecraft:dark_oak_fence' if p == bough[-1] else 'minecraft:dark_oak_wood')
    # The others, thrown down away from it, and their stumps.
    for k, (dx, dz) in enumerate(((1, 0), (-1, 0), (0, -1))):
        aside = round(3 * h01(seed, 'aside', k)) - 1
        for far in range(5, 8):
            x, z = mid + dx * far + dz * aside, mid + dz * far + dx * aside
            put(b, x, UP, z, 'minecraft:coal_block' if far == 5 else of_axis('dark_oak_log', 'x' if dx else 'z') if far < 7 else of_axis('stripped_dark_oak_log', 'x' if dx else 'z'))
            put(b, x, GROUND, z, 'minecraft:coarse_dirt')
    for k in range(4):
        way = (k + 0.5 + 0.3 * (h01(seed, 'stump', k) - 0.5)) / 4 * math.tau
        x, z, tall = round(mid + 5.4 * math.cos(way)), round(mid + 5.4 * math.sin(way)), 1 + round(2.6 * h01(seed, 'high', k))
        for up in range(-1, tall):
            put(b, x, UP + up, z, 'minecraft:coal_block' if up == tall - 1 else pick(bark, seed, k, up))
        if tall > 2:
            put(b, x, UP + tall, z, 'minecraft:dark_oak_fence')
    relic_marker(b, mid, UP, mid, chance=0.5)
    height = UP + 1.3
    way = about(3.75, height - (UP + 1), uneven=lambda i: 0.3 * (h01(seed, 'round', i) - 0.5))
    anomaly_marker(b, mid, UP + 1, mid, 'apoc_anomaly:ball_lightning', at=way[0], route=way)
    check(b, route=[(mid + 0.5 + x, height, mid + 0.5 + z) for x, _, z in way])
    return b


# What is cut shows how it is within.
WITHIN = {'minecraft:oak_log': 'minecraft:stripped_oak_log', 'minecraft:andesite': 'minecraft:stone', 'minecraft:cobblestone': 'minecraft:stone', 'minecraft:mossy_cobblestone': 'minecraft:stone'}


class Cut:
    """Things that were whole, of which some has gone: put them in with ``add``, take away with ``take``, and ``write``."""

    def __init__(self, b: StructureBuilder):
        self.b, self.things, self.gone = b, {}, set()

    def add(self, cell, of) -> None:
        self.things[cell] = of

    def take(self, which, to_see: bool = True) -> None:
        """What of it ``which(x, y, z)`` holds of (of the middle of each block) goes; ``to_see``: what is next to it is cut."""
        gone = {c for c in self.things if which(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5)}
        for c in gone:
            del self.things[c]
        for c, of in list(self.things.items()):
            name, props = of if isinstance(of, tuple) else (of, {})
            if to_see and name in WITHIN and any((c[0] + d[0], c[1] + d[1], c[2] + d[2]) in gone for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))):
                self.things[c] = (WITHIN[name], props)

    def hole(self, centre, r: float) -> None:
        """Round, through the ground and all."""
        inside = lambda x, y, z: math.dist((x, y, z), centre) < r  # noqa: E731
        self.take(inside)
        self.gone |= {(x, y, z) for x in range(self.b.sx) for y in range(self.b.sy) for z in range(self.b.sz) if inside(x + 0.5, y + 0.5, z + 0.5)}

    def round(self, x: int, z: int, r: float, of) -> None:
        """Something from elsewhere, as much of it as goes into a ball: ``of(dx, up, dz)`` says what is there, ``up`` 0 on the ground."""
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                for up in range(-3, 4):
                    if math.dist((dx, up + 0.2, dz), (0, 0, 0)) < r:
                        self.things[(x + dx, UP + up, z + dz)] = of(dx, up, dz) or AIR

    def write(self) -> None:
        for c in self.gone:
            put(self.b, *c, AIR)
        for c, of in self.things.items():
            put(self.b, *c, of)


def ward(dx: int, up: int, dz: int):
    """A corner of a hospital: its floor, its wall, a bed that stands against it."""
    if up < 0:
        return 'minecraft:gray_concrete' if up < -1 else 'minecraft:white_concrete' if (dx + dz) % 2 else 'minecraft:light_gray_concrete'
    if dz == -1:
        return 'minecraft:cyan_terracotta' if up == 0 else 'minecraft:white_concrete'
    if (dx, up) == (0, 0) and dz in (0, 1):
        return f'apoc_facility:hospital_ward_bed_{"head" if dz == 0 else "foot"}', {'facing': 'north'}
    return None


def winter(dx: int, up: int, dz: int):
    if up < 0:
        return 'minecraft:snow_block' if up == -1 else 'minecraft:packed_ice'
    if (dx, up, dz) == (0, 0, 0):
        return 'minecraft:spruce_sapling'
    return ('minecraft:snow', {'layers': str(1 + (dx * 3 + dz * 5) % 3)}) if up == 0 else None


def desert(dx: int, up: int, dz: int):
    if up < 0:
        return 'minecraft:red_sand' if up == -1 else 'minecraft:red_sandstone'
    return 'minecraft:cactus' if (dx, dz) == (0, 0) else None


def cloud_tree(seed: int = 31) -> StructureBuilder:
    size, mid = 15, 7
    b = StructureBuilder(size, 19, size)
    cut = Cut(b)
    tx, tz = 9, 6  # the trunk is two by two from here
    for y in range(0, UP + 11):
        for dx in (0, 1):
            for dz in (0, 1):
                cut.add((tx + dx, y, tz + dz), of_axis('oak_log', 'y'))
    for i, (dx, dz) in enumerate(((2, 0), (0, 2), (2, 2), (1, -1))):
        cut.add((tx + dx, UP, tz + dz), 'minecraft:oak_wood')
    for x in range(size):
        for y in range(UP + 6, b.sy):
            for z in range(size):
                p = ((x - tx - 0.5) / 4.7, (y - UP - 10.4) / 3.7, (z - tz - 0.5) / 4.9)
                if (x, y, z) not in cut.things and math.hypot(*p) + 0.22 * noise((seed, 'crown'), x, y, z, 2.2) < 1:
                    cut.add((x, y, z), ('minecraft:oak_leaves', LEAF))
    for k, way in enumerate((0.4, 2.3, 4.4)):  # boughs, to be seen where it is cut
        for p in along([(tx + 0.5, UP + 7 + k, tz + 0.5), (tx + 0.5 + 3.2 * math.cos(way), UP + 9 + k, tz + 0.5 + 3.2 * math.sin(way))]):
            if p not in cut.things or cut.things[p][0] != 'minecraft:oak_log':
                cut.add(p, 'minecraft:oak_wood')
    # A boulder on the other side.
    for x in range(0, 7):
        for y in range(0, UP + 5):
            for z in range(5, 14):
                p = ((x - 3.2) / 2.7, (y - UP - 0.6) / 2.9, (z - 8.6) / 2.8)
                if math.hypot(*p) + 0.2 * noise((seed, 'boulder'), x, y, z, 2) < 1:
                    cut.add((x, y, z), pick(['minecraft:andesite', ('minecraft:cobblestone', 2), 'minecraft:mossy_cobblestone'], seed, x, y, z))
    # Half of each is gone, flat; and what was about the cloud is, round.
    cut.take(lambda x, y, z: x < tx + 1 and y > UP + (2 if x > 6 else 5.5))
    cut.take(lambda x, y, z: x < 7 and (z - 8.6) > 0.9 + 0.35 * (x - 3))
    centre = (mid + 0.5, UP + 1.4, mid + 0.5)
    cut.hole(centre, 3.35)
    cut.round(3, 3, 2.35, ward)
    cut.round(11, 12, 1.9, winter)
    cut.write()
    anomaly_marker(b, mid, UP, mid, 'apoc_anomaly:torn_cloud', at=(0, 1.4, 0))
    relic_marker(b, mid - 1, GROUND, mid + 2, chance=0.35)
    check(b, harm=(centre, 1.5))
    return b


def cloud_wall(seed: int = 32) -> StructureBuilder:
    size, mid = 15, 7
    b = StructureBuilder(size, 16, size)
    cut = Cut(b)
    for x in range(2, 13):
        for y in range(0, UP + 13):
            up = y - UP
            window = x in (4, 5, 9, 10) and up in (6, 7) or x in (3, 4) and up in (1, 2)
            door = x == 11 and up in (0, 1)
            if window:
                cut.add((x, y, mid), 'minecraft:glass_pane')
            elif not door:
                cut.add((x, y, mid), 'minecraft:polished_andesite' if up in (0, 4) or up < 0 else pick([('minecraft:bricks', 6), 'minecraft:granite'], seed, x, y))
            if not window and not door:
                cut.add((x, y, mid - 1), 'minecraft:stone_bricks' if up < 0 else 'minecraft:green_terracotta' if up in (0, 1, 5) else 'minecraft:white_terracotta')
        # Its floors, on the north side.
        for z in range(2, mid):
            cut.add((x, GROUND, z), 'minecraft:oak_planks' if z < mid - 1 or x != 11 else 'minecraft:polished_andesite')
            cut.add((x, GROUND - 1, z), 'minecraft:cobblestone')
            if z > 3:
                cut.add((x, UP + 4, z), 'minecraft:oak_planks')
    cut.add((11, GROUND, mid), 'minecraft:polished_andesite')
    for up in range(2):
        cut.add((8 + up, UP + 5, mid - 2), 'minecraft:bookshelf')
        cut.add((3, UP + up, mid - 2), 'minecraft:bookshelf')
    cut.add((4, UP, mid - 2), 'minecraft:bookshelf')
    # Cut off aslant, and its ends as straight.
    cut.take(lambda x, y, z: y - UP > 11.5 - 0.6 * (x - 2))
    cut.take(lambda x, y, z: z < 7 and y < UP and (z - 2) < 0.45 * (x - 4) or y > UP and z < 6 and (z - 3) < 0.4 * (x - 2))
    centre = (mid + 0.5, UP + 1.5, mid + 0.5)
    cut.hole(centre, 3.1)
    # A bit of a street: the lamp over it has lost what held it up.
    for x in range(2, 8):
        for z in range(11, 14):
            if abs(x - 4.7) + 0.8 * abs(z - 12) < 3.2:
                cut.add((x, GROUND, z), 'minecraft:white_concrete' if z == 12 and x % 3 else 'minecraft:gray_concrete')
                cut.add((x, GROUND - 1, z), 'minecraft:gravel')
                cut.add((x, GROUND - 2, z), 'minecraft:stone')
    for up in (0, 3, 4, 5):
        cut.add((3, UP + up, 11), 'minecraft:andesite_wall')
    cut.add((3, UP + 6, 11), 'minecraft:polished_andesite')
    cut.add((4, UP + 6, 11), 'minecraft:polished_andesite_slab')
    cut.add((4, UP + 5, 11), ('minecraft:lantern', {'hanging': 'true'}))
    cut.round(12, 11, 2.05, desert)
    for up in range(3):
        cut.add((12, UP + up, 11), 'minecraft:cactus')
    cut.write()
    anomaly_marker(b, mid, UP, mid, 'apoc_anomaly:torn_cloud', at=(0, 1.5, 0))
    relic_marker(b, mid - 1, UP, mid - 4, chance=0.35)
    check(b, harm=(centre, 1.5))
    return b


def sod(r: float, seed) -> dict:
    """A flat bit of turf, some of the earth under it."""
    out = {(x, z): math.hypot(x, z) + 0.5 * noise(seed, x, 0, z, 1.6) for x in range(-3, 4) for z in range(-3, 4)}
    return {(x, 0, z): 'minecraft:grass_block' for (x, z), d in out.items() if d < r} | {(x, -1, z): 'minecraft:dirt' for (x, z), d in out.items() if d < r - 0.6} | {(0, 0, 0): 'minecraft:grass_block'}


def risen(b: StructureBuilder, seed, axis: tuple[int, int], many: int, near: float, far: float, low: float, high: float) -> None:
    """What of the ground has come loose and hangs about the column: turf and stones, the smaller the higher."""
    for i in range(many):
        part = (i + 0.5) / many
        way, out = i * 2.4 + h01(seed, 'way', i), near + (far - near) * h01(seed, 'out', i)
        at = axis[0] + 0.5 + math.cos(way) * out, low + (high - low) * part, axis[1] + 0.5 + math.sin(way) * out
        r = 1.5 - 1.1 * part
        blocks = sod(r, (seed, 'sod', i)) if i % 3 == 0 else lump((seed, 'lump', i), (r * 0.7, r * 0.6, r * 0.7), lambda x, y, z, depth, i=i: pick(
            ['minecraft:coarse_dirt', 'minecraft:dirt', 'minecraft:rooted_dirt'] if i % 3 == 1 else ['minecraft:cobblestone', 'minecraft:stone', 'minecraft:gravel'], seed, i, x, y, z))
        piece(b, *at, blocks, turn=(4 + 7 * h01(seed, 'turn', i)) * (1 if i % 2 else -1), lean=(36 * h01(seed, 'x', i) - 18, 36 * h01(seed, 'z', i) - 18),
              bob=0.15 + 0.25 * h01(seed, 'bob', i), period=5 + 5 * h01(seed, 'period', i))


def pit(b: StructureBuilder, seed, axis: tuple[int, int], reach: float) -> None:
    """Where the ground has been taken from: two deep about the column."""
    scar(b, seed, axis, reach, lambda x, z, out: 2 if math.hypot(x - axis[0], z - axis[1]) < 2.3 or out < reach - 3.2 else 1,
         lambda x, z, out: pick(['minecraft:stone', 'minecraft:cobblestone', 'minecraft:tuff'] if out < reach - 3.2 else ['minecraft:dirt', ('minecraft:coarse_dirt', 2), 'minecraft:rooted_dirt'], seed, x, z))


def column_tree(seed: int = 41) -> StructureBuilder:
    size = 15
    axis, high = (4, 7), 20
    foot = GROUND - 1
    top = foot + high - 1  # where one stands on the clod
    b = StructureBuilder(size, top + 8, size)
    pit(b, seed, axis, 5.4)
    ix, iz = 9.6, 7.0
    trunk = [(9, 6), (10, 6), (9, 7), (10, 7)]
    for x in range(axis[0] + 2, size):
        for z in range(size):
            d = math.hypot((x - ix) / 3.9, (z - iz) / 3.6) + 0.16 * noise((seed, 'clod'), x, 0, z, 2.4)
            if x == axis[0] + 2 and abs(z - axis[1]) <= 1:
                d = min(d, 0.85)
            if d > 1:
                continue
            thick = 1 + round(3.6 * (1 - d) ** 0.75)
            for k in range(thick):
                put(b, x, top - 1 - k, z, 'minecraft:grass_block' if k == 0 else pick(['minecraft:dirt', 'minecraft:rooted_dirt'] if k < 3 else ['minecraft:stone', 'minecraft:coarse_dirt'], seed, x, k, z))
            put(b, x, top - 1 - thick, z, 'minecraft:hanging_roots' if h01(seed, 'root', x, z) < 0.3 else AIR)
            if h01(seed, 'grass', x, z) < 0.35:
                put(b, x, top, z, 'minecraft:short_grass')
    # The tree: down from the clod, its crown at the bottom.
    for x, z in trunk:
        for y in range(UP + 6, top + 2):
            put(b, x, y, z, of_axis('oak_log', 'y'))
    for x in range(axis[0] + 2, size):
        for y in range(UP + 2, UP + 11):
            for z in range(size):
                p = ((x - ix) / 3.6, (y - UP - 5.4) / 3.0, (z - 6.5) / 4.0)
                if b.get(x, y, z)[0] in (VOID, AIR) and math.hypot(*p) + 0.24 * noise((seed, 'crown'), x, y, z, 2.2) < 1:
                    put(b, x, y, z, ('minecraft:oak_leaves', LEAF))
    # And its roots, up in the air.
    for i in range(7):
        way = (i + 0.5 * h01(seed, 'arm', i)) / 7 * math.tau
        long, cos, sin = 2.2 + 1.6 * h01(seed, 'long', i), math.cos(way), math.sin(way)
        arm = along([(9.5 + 0.8 * cos, top + 2, 6.5 + 0.8 * sin), (9.5 + long * 0.75 * cos, top + 2.4, 6.5 + long * 0.75 * sin), (9.5 + long * cos, top + 3.2 + 3 * h01(seed, 'up', i), 6.5 + long * sin)])
        for k, p in enumerate(arm):
            if p[0] > axis[0] + 1:
                put(b, *p, 'minecraft:oak_wood' if k < len(arm) - 3 else 'minecraft:mangrove_roots' if k < len(arm) - 1 else 'minecraft:oak_fence')
    for x, z in trunk:
        put(b, x, top + 2, z, 'minecraft:rooted_dirt' if (x + z) % 2 else 'minecraft:oak_wood')
    for x in range(axis[0] - 1, axis[0] + 2):
        for z in range(axis[1] - 1, axis[1] + 2):
            for y in range(foot, b.sy):
                b.set(x, y, z, AIR)
    risen(b, seed, axis, 9, 2.2, 3.6, UP + 0.4, UP + 11)
    relic_marker(b, 12, top, 7, chance=0.5)
    anomaly_marker(b, axis[0], foot, axis[1], 'apoc_anomaly:inverted_column', at=(0, 0, 0), radius=1.5, height=high)
    check(b, column=(axis[0], foot, axis[1], high))
    return b


def column_slices(seed: int = 42) -> StructureBuilder:
    size, mid = 15, 7
    foot, high = GROUND - 1, 19
    top = foot + high - 1
    b = StructureBuilder(size, top + 7, size)
    pit(b, seed, (mid, mid), 7.2)

    def edge(x: int, z: int) -> float:
        """How far in it is: the same for the pit and for each slice, as they fit."""
        return 5.2 - math.hypot(x - mid, z - mid) - 0.6 * noise((seed, 'edge'), x, 0, z, 2.5)

    wall = {(x, 3) for x in range(4, 10)} | {(4, z) for z in range(3, 7)}
    slices = [(UP + 3, 1, lambda x, k, z: pick([('minecraft:stone', 3), 'minecraft:tuff', 'minecraft:andesite', 'minecraft:coal_ore'], seed, x, k, z)),
              (UP + 9, 1, lambda x, k, z: 'minecraft:stone_bricks' if (x, z) in wall else pick([('minecraft:dirt', 3), 'minecraft:coarse_dirt', 'minecraft:rooted_dirt'], seed, x, k, z)),
              (top - 1, 2, lambda x, k, z: 'minecraft:grass_block' if k == 0 else 'minecraft:stone_bricks' if (x, z) in wall else 'minecraft:dirt')]
    for i, (y, thick, of) in enumerate(slices):
        for x in range(size):
            for z in range(size):
                if max(abs(x - mid), abs(z - mid)) <= 1 or edge(x, z) < 0:
                    continue
                # The lower ones have lost some of it.
                if i < 2 and noise((seed, 'lost', i), x, 0, z, 3.4) > 0.5:
                    continue
                for k in range(thick if edge(x, z) > 0.9 else 1):
                    put(b, x, y - k, z, of(x, k, z))
                if i == 2 and h01(seed, 'roots', i, x, z) < 0.25:
                    below = y - (thick if edge(x, z) > 0.9 else 1)
                    if b.get(x, below, z)[0] in (VOID, AIR):
                        put(b, x, below, z, 'minecraft:hanging_roots')
                if i == 2 and (x, z) not in wall and h01(seed, 'grass', x, z) < 0.4:
                    put(b, x, top, z, pick([('minecraft:short_grass', 4), 'minecraft:poppy'], seed, x, z))
    # What stood on it: a corner of a house, no higher than it was.
    for x, z in wall:
        tall = 2 + round(3 * (0.5 + 0.5 * noise((seed, 'wall'), x, 0, z, 2)) + (1.2 if (x, z) == (4, 3) else 0))
        for up in range(tall):
            if edge(x, z) >= 0 and not ((x, z) in ((6, 3), (7, 3)) and up in (1, 2)):
                put(b, x, top + up, z, pick([('minecraft:bricks', 4), 'minecraft:cracked_stone_bricks'], seed, x, up, z))
    for x in range(mid - 1, mid + 2):
        for z in range(mid - 1, mid + 2):
            for y in range(foot, b.sy):
                b.set(x, y, z, AIR)
    risen(b, seed, (mid, mid), 8, 2.4, 4.4, UP + 0.8, UP + 14)
    relic_marker(b, 5, top, 4, chance=0.5)
    anomaly_marker(b, mid, foot, mid, 'apoc_anomaly:inverted_column', at=(0, 0, 0), radius=1.5, height=high)
    check(b, column=(mid, foot, mid, high))
    return b


def bubble_wall(seed: int = 51) -> StructureBuilder:
    size, mid = 15, 7
    b = StructureBuilder(size, 16, size)
    scar(b, seed, (mid, mid), 7.0, lambda x, z, out: 0, lambda x, z, out: pick([('minecraft:coarse_dirt', 2), 'minecraft:gravel', 'minecraft:cobblestone', 'minecraft:dirt'], seed, x, z))
    zw = 3
    centre, r = (mid + 0.5, UP + 2.2, mid + 0.5), 4.8

    def of(x: int, up: int):
        """The wall as it was: ``x`` across the template, ``up`` from the ground."""
        if up in (1, 2) and x in (4, 5, 8, 9) or up in (5, 6) and x in (4, 5, 8, 9):
            return 'minecraft:glass_pane', {'east': 'true', 'west': 'true', 'north': 'false', 'south': 'false', 'waterlogged': 'false'}
        return 'minecraft:polished_andesite' if up in (0, 4) else 'minecraft:bricks'

    def broken(x: int) -> int:
        """How much of it still stands: all of it, where the bubble does not reach on that side."""
        return {1: 9, 2: 8, 3: 5}.get(x) or max(1, round(2.4 + 0.45 * abs(x - 6.5) + 1.3 * noise((seed, 'break'), x, 0, 0, 1.3)))

    for x in range(1, 11):
        for up in range(-3, broken(x)):
            put(b, x, UP + up, zw, of(x, max(up, 0)))
    # Past the bubble it has come down.
    for x in range(10, 15):
        for z in range(2, 9):
            heap = 2.1 - 0.75 * math.hypot(x - 11.8, 0.8 * (z - 4.4)) + 0.8 * noise((seed, 'heap'), x, 0, z, 1.6)
            if (x, z) != (10, zw):
                for up in range(0, max(0, round(heap))):
                    put(b, x, UP + up, z, pick([('minecraft:bricks', 3), 'minecraft:cobblestone', 'minecraft:polished_andesite', 'minecraft:gravel'] if up == 0 or solid(b, x, UP + up - 1, z) else ['minecraft:bricks'], seed, x, up, z))
    # The rest is on its way: the higher it was, the further over.
    for half, (x0, x1, more) in enumerate(((3, 6, 0), (7, 11, 9))):
        y, z = 2.2, 0.0  # where it hinges on what is under it
        for row, lean in enumerate((20, 55, 96, 138)):
            low, way = 2 + 2 * row, math.radians(lean + more)
            blocks = {(x, up, 0): of(x, low + up) for x in range(x0, x1 + 1) for up in (0, 1)
                      if h01(seed, 'lost', half, row, x, up) > (0.5 if x in (x0, x1) or row == 3 and up else 0.04)}
            still(b, ((x0 + x1 + 1) / 2 + (0.12 * row if half else -0.12 * row), UP + y + 1.1 * math.cos(way), zw + 0.5 + z + 1.1 * math.sin(way)), blocks,
                  (lean + more, (-1 if half else 1) * 2.5 * row), 0, ((x0 + x1 + 1) / 2, 1, 0.5))
            y, z = y + 2.45 * math.cos(way), z + 2.45 * math.sin(way)
    chips(b, seed, 34, lambda i: (2.8 + 9 * h01(seed, 'cx', i), UP + 0.4 + 5.6 * h01(seed, 'cy', i) ** 1.4, zw + 1.4 + 8 * h01(seed, 'cz', i)),
          [('minecraft:brick_slab', 2), 'minecraft:brick_stairs', ('minecraft:mangrove_button', 6), ('minecraft:stone_button', 5), 'minecraft:flower_pot', ('minecraft:glass_pane', 1)])
    relic_marker(b, mid, UP, mid + 1, chance=0.4)
    anomaly_marker(b, mid, UP, mid, 'apoc_anomaly:slow_bubble', at=(0, 2.2, 0), radius=r)
    check(b)
    return b


def bubble_tree(seed: int = 52) -> StructureBuilder:
    size, mid = 15, 7
    b = StructureBuilder(size, 18, size)
    scar(b, seed, (mid, mid), 6.4, lambda x, z, out: 0, lambda x, z, out: pick([('minecraft:podzol', 3), 'minecraft:coarse_dirt', 'minecraft:rooted_dirt', 'minecraft:dirt'], seed, x, z))
    # The stump, and the tree off it.
    sx, sz = 2, 3
    for dx in (0, 1):
        for dz in (0, 1):
            for up in range(-1, 1 + round(1.8 * h01(seed, 'stump', dx, dz))):
                put(b, sx + dx, UP + up, sz + dz, of_axis('dark_oak_log', 'y'))
    for dx, dz in ((2, 0), (-1, 1), (0, 2), (1, -1)):
        put(b, sx + dx, UP, sz + dz, 'minecraft:dark_oak_wood')
    tree: dict = {}
    for y in range(0, 8):
        for dx in (0, 1):
            for dz in (0, 1):
                if y or h01(seed, 'torn', dx, dz) > 0.4:
                    tree[(dx, y, dz)] = of_axis('dark_oak_log', 'y') if y else of_axis('stripped_dark_oak_log', 'y')
    crown = {}
    for x in range(-5, 7):
        for y in range(4, 13):
            for z in range(-5, 7):
                d = math.hypot((x - 0.5) / 3.9, (y - 8.2) / 2.9, (z - 0.5) / 3.9) + 0.24 * noise((seed, 'crown'), x, y, z, 2.2)
                if d < 1 and (x, y, z) not in tree:
                    crown[(x, y, z)] = d
    # Only what of it can be seen.
    for c in crown:
        if any((c[0] + d[0], c[1] + d[1], c[2] + d[2]) not in crown for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))):
            tree[c] = ('minecraft:dark_oak_leaves', LEAF)
    still(b, (sx + 2.1, UP + 2.3, sz + 1.8), tree, (0, -56), 38, (1, 0, 1))
    chips(b, seed, 16, lambda i: (sx + 1.0 + 2.6 * h01(seed, 'cx', i), UP + 1.0 + 2.4 * h01(seed, 'cy', i), sz + 1.0 + 2.4 * h01(seed, 'cz', i)),
          [('minecraft:dark_oak_button', 4), ('minecraft:oak_button', 4), 'minecraft:dark_oak_fence', 'minecraft:stripped_dark_oak_log'])
    chips(b, seed + 1, 22, lambda i: (4 + 9 * h01(seed, 'lx', i), UP + 0.5 + 8 * h01(seed, 'ly', i), 3 + 10 * h01(seed, 'lz', i)), [('minecraft:lily_pad', 3), 'minecraft:dark_oak_button'])
    relic_marker(b, 8, UP, 8, chance=0.4)
    anomaly_marker(b, mid, UP, mid, 'apoc_anomaly:slow_bubble', at=(0.5, 3.4, 0.5), radius=6)
    check(b)
    return b


# What each thing of the camp is on the other side.
PALE = {'minecraft:campfire': 'minecraft:soul_campfire', 'minecraft:spruce_log': 'minecraft:bone_block', 'minecraft:green_carpet': 'minecraft:light_gray_carpet',
        'minecraft:brown_carpet': 'minecraft:white_carpet', 'minecraft:spruce_planks': 'minecraft:quartz_bricks', 'minecraft:lantern': 'minecraft:soul_lantern',
        'minecraft:smooth_basalt': 'minecraft:calcite', 'minecraft:coarse_dirt': 'minecraft:light_gray_concrete_powder'}
ACROSS = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}


def echo_twice(seed: int = 61) -> StructureBuilder:
    size, mid = 15, 7
    b = StructureBuilder(size, 13, size)

    def both(dx: int, up: int, dz: int, of) -> None:
        """Here, and pale across the middle."""
        put(b, mid + dx, UP + up, mid + dz, of)
        name, props = of if isinstance(of, tuple) else (of, {})
        put(b, mid - dx, UP + up, mid - dz, (PALE[name], {k: ACROSS.get(v, v) for k, v in props.items()}))

    scar(b, seed, (mid, mid), 5.6, lambda x, z, out: 0, lambda x, z, out: 'minecraft:coarse_dirt')
    for x in range(size):
        for z in range(size):
            if b.get(x, GROUND, z)[0] == 'minecraft:coarse_dirt' and (x - mid) + 0.6 * (z - mid) > 0:
                b.set(x, GROUND, z, PALE['minecraft:coarse_dirt'])
    # The slabs: two and, across from each, itself.
    for i, (sx, sz, across) in enumerate(((-6, 0, (0, 1)), (0, 6, (1, 0)))):
        for k in range(-1, 2):
            for up in range(-3, 7 + (k if i else -k)):
                both(sx + across[0] * k, up, sz + across[1] * k, 'minecraft:smooth_basalt')
    both(-3, 0, 1, ('minecraft:campfire', {'facing': 'north', 'lit': 'true', 'signal_fire': 'false', 'waterlogged': 'false'}))
    for k in (0, 1):
        both(-4 + k, 0, 3, of_axis('spruce_log', 'x'))
        both(-3 + k, 0, -1, 'minecraft:green_carpet' if k else 'minecraft:brown_carpet')
        both(-3 + k, 0, -3, 'minecraft:green_carpet' if k else 'minecraft:brown_carpet')
    both(-5, 0, 0, 'minecraft:spruce_planks')
    both(-5, 1, 0, ('minecraft:lantern', {'hanging': 'false', 'waterlogged': 'false'}))
    relic_marker(b, mid + 2, UP, mid - 1, chance=0.25)
    anomaly_marker(b, mid, UP, mid, 'apoc_anomaly:echo', at=(0, 1, 0))
    check(b)
    return b


def echo_waves(seed: int = 62) -> StructureBuilder:
    size, mid = 15, 7
    b = StructureBuilder(size, 12, size)
    scar(b, seed, (mid, mid), 7.4, lambda x, z, out: 0, lambda x, z, out: pick([('minecraft:coarse_dirt', 3), 'minecraft:gravel', 'minecraft:dirt'], seed, x, z), clear=6)
    waves = ((3.3, 6, 1.0, 'minecraft:smooth_basalt', 'cobbled_deepslate'), (4.9, 4, 0.85, 'minecraft:tuff', 'tuff'), (6.4, 2, 0.75, 'minecraft:calcite', 'diorite'))
    for x in range(size):
        for z in range(size):
            out, way = math.hypot(x - mid, z - mid), abs(math.atan2(z - mid, abs(x - mid)))
            for r, tall, wide, of, slab in waves:
                if abs(out - r) < 0.52 and way < wide:
                    for up in range(-3, max(1, round(tall - 1.3 * (way / wide) ** 2))):
                        put(b, x, UP + up, z, of)
                elif abs(out - r) < 0.52 and h01(seed, 'ripple', x, z) < 0.85:
                    put(b, x, UP, z, (f'minecraft:{slab}_slab', {'type': 'bottom', 'waterlogged': 'false'}))
                    for down in (1, 2):  # where the ground is lower
                        put(b, x, UP - down, z, of)
    put(b, mid, UP, mid, ('minecraft:campfire', {'facing': 'north', 'lit': 'true', 'signal_fire': 'false', 'waterlogged': 'false'}))
    for k in (0, 1):
        put(b, mid - 1 + k, UP, mid - 2, of_axis('spruce_log', 'x'))
        put(b, mid - 1 + 2 * k, UP, mid + 2 - k, ('apoc_facility:sleeping_bag', {'facing': 'south' if not k else 'east'}))
    put(b, mid + 2, UP, mid - 1, 'minecraft:cauldron')
    put(b, mid - 2, UP, mid + 1, ('apoc_facility:ration_box', {'facing': 'east'}))
    relic_marker(b, mid - 1, UP, mid - 1, chance=0.25)
    anomaly_marker(b, mid, UP + 1, mid, 'apoc_anomaly:echo', at=(0, 0, 0))
    check(b)
    return b


if __name__ == '__main__':
    for n in range(3):
        crusher(n + 11).write_nbt(OUT / f'spot/crusher_{n}.nbt')
    for name, spots in {'lightning': (lightning_crown, lightning_tree), 'cloud': (cloud_tree, cloud_wall), 'column': (column_tree, column_slices),
                        'bubble': (bubble_wall, bubble_tree), 'echo': (echo_twice, echo_waves)}.items():
        for n, spot in enumerate(spots):
            b = spot()
            b.write_nbt(OUT / f'spot/{name}_{n}.nbt')
            print(f'spot/{name}_{n}: {b.sx}x{b.sy}x{b.sz}, {sum(c[0] not in (VOID, AIR) for c in b.cells.values())} blocks, {len(b.entities)} pieces')
