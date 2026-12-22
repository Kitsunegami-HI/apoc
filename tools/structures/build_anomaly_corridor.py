"""Generates apoc-anomaly's corridor (回廊, ``corridor_hut_{0,1}``), which apoc-ark puts into the landing area and moves with each
map (``data/apoc_anomaly/apoc_ark/moving_structure/corridor_hut.json``): a hut as plain as they come, and under it more stairs
and doors than anybody has walked to the end of. 24 across, 41 deep.

What there is to it, from the top:

  the hut      ten blocks of house on a lawn that somebody has mown. The door stands open and the light is on. In it a chair,
               a telephone on the chair, and a door that leads down. It is cleaner than anything for miles.
  the corridor winds down round a square, eight blocks a loop: carpet, wainscot, wall lamps, a door every few steps with its
               number over it, and always a corner, so that nobody sees how it goes on. Behind the doors are bricks. The first
               loop is 101 to 112 and nothing is wrong with it. The second is 113 to 124. The third is 113 to 124.
  the line     (走不完的走廊) is in the third: over it one is a loop further up, where it looks the same, so there is no way to the
               bottom of it, and one gets out by turning round: a loop or two up, and there is the hut. What follows one down
               there gets out no more than they do. An echo (回声) has each step again, some time after, from across the
               shaft: nobody's.
  the odd one  one door is not like the others: the light is on over it and under it, the carpet before it is new, and its number,
               116, hangs upside down: 911. Behind it is a room, made up for the night, with a black cloud (黑云) in it. Its
               window looks at bare concrete.
  the bottom   is where the cloud goes: under and inside of all this, what the corridor is wound round. From here one sees its
               back, a band of concrete winding up a shaft, light under the doors.
               {0}: a hall of what got lost up there: that chair again, three dozen of it, that telephone, all turned to the
               middle, where a death zone (死亡区) has pressed those in front flat. The best relic is at its edge. The second
               cloud, back to the hut, is in a corner.
               {1}: doors that stand by themselves, one behind another, all about the hall, a ball lightning (球状闪电) going its
               rounds between them, and the corridor as it was before anybody papered it: a bare ledge up the inside of the
               shaft. This one has an end, and at the end is the cloud back to the hut, and the window of the room one came by.

Ways: {0} is a hostel's, green and white, and winds down to the left; {1} is a hotel's, brown and yellow with a carpet that
hurts the eyes, and winds down to the right; and what is at the bottom, as above.

How it is laid out. All of it is written as {0} is and mirrored for {1}. The corridor is three wide and three high, and goes round
against the clock as a map has it: up the east side to the north, along the north to the west, and so on; each
side is ``i`` 0 to 13 between two corners, goes two steps down at 6 and 7, and is ``o`` 0 to 2 across, from inside to outside.
A side is what it is by (side, i, o) and by how high over its floor, never by which loop it is in: so the second loop and what
there is of the third are one and the same, which is checked block by block. Everything is of blocks which look the same
wherever they are: no stone, dirt, sand (see docs/anomaly-content.md, 走不完的走廊怎么摆).

Run from the repository root: python tools/structures/build_anomaly_corridor.py [--show]
"""
from __future__ import annotations

import json
import math
import sys
from dataclasses import dataclass
from pathlib import Path
from typing import Callable

sys.path.insert(0, str(Path(__file__).resolve().parent))

from anomaly_dug import FACING, OPPOSITE, Place, check_anomalies_free, check_closed, check_names, grounds, loot, monsters, show, through  # noqa: E402
from anomaly_parts import AIR, OUT, VOID, anomaly_marker, h01, piece, relic_marker  # noqa: E402
from nbt_writer import StructureBuilder  # noqa: E402

SIZE, HIGH, SURFACE = 24, 48, 40
"""``SURFACE``: the layer the ground's own topmost blocks are in, and the hut's floor."""
TOP, LOOP = 30, 8
"""The floor the corridor begins at, and how far down once round takes one."""
M = 'minecraft:'
Look = str | tuple[str, dict[str, str]]
SIDES = ('east', 'north', 'west', 'south')
FORWARD = {'east': 'north', 'north': 'west', 'west': 'south', 'south': 'east'}
LINE = 10
"""The first ``i`` on the third loop's east side that is past the line."""
DOORS = ((2, 'in'), (4, 'out'), (11, 'out'))
ODD = 3
"""Which of a loop's doors is the odd one: the first of the north side, on the inside of the bend."""
LAMPS = ((2, 'out'), (12, 'in'))


def at(side: str, i: int, o: int) -> tuple[int, int]:
    return {'east': (19 + o, 18 - i), 'north': (18 - i, 4 - o), 'west': (4 - o, 5 + i), 'south': (5 + i, 19 + o)}[side]


def stairs(name: str, up: str, half: str = 'bottom') -> Look:
    return M + name + '_stairs', {'facing': up, 'half': half, 'shape': 'straight', 'waterlogged': 'false'}


def slab(name: str, kind: str) -> Look:
    return M + name + '_slab', {'type': kind, 'waterlogged': 'false'}


def light(level: int) -> Look:
    return M + 'light', {'level': str(level), 'waterlogged': 'false'}


def lantern(hanging: bool = True) -> Look:
    return M + 'lantern', {'hanging': str(hanging).lower(), 'waterlogged': 'false'}


def pane(*to: str) -> Look:
    return M + 'glass_pane', {w: str(w in to).lower() for w in FACING} | {'waterlogged': 'false'}


@dataclass
class Style:
    seed: int
    mirrored: bool
    carpet: Callable[[str, int, int], str]
    """What is on the floor at (side, i, o), and ``new`` instead of it before the odd door."""
    new: str
    tread: tuple[str, str]
    """The stairs in the middle, and at either side."""
    wainscot: str
    paper: Callable[[int], str]
    ceiling: str
    door: str
    lintel: str
    plate: tuple[int, str]
    hut: tuple[str, str]
    """What the hut's walls are of, and the lowest row of them."""
    roof: str
    planks: str
    bottom: str


class Corridor:
    def __init__(self, style: Style):
        self.style = style
        self.b = StructureBuilder(SIZE, HIGH, SIZE)
        self.leaps: dict[tuple[int, int, int], list[tuple[int, float, int]]] = {}
        self.relics: list[tuple[int, int, int]] = []

    # ---- Everything that is put anywhere goes through these, which turn it over for the mirrored one.

    def x(self, x: float) -> float:
        return x if not self.style.mirrored else SIZE - 1 - x if isinstance(x, int) else SIZE - x

    def way(self, way: str) -> str:
        return OPPOSITE[way] if self.style.mirrored and way in ('east', 'west') else way

    def put(self, x: int, y: int, z: int, look: Look) -> None:
        name, props = look if isinstance(look, tuple) else (look, {})
        props = dict(props)
        if self.style.mirrored:
            if 'facing' in props:
                props['facing'] = self.way(props['facing'])
            if 'east' in props:
                props['east'], props['west'] = props['west'], props['east']
            if 'hinge' in props:
                props['hinge'] = {'left': 'right', 'right': 'left'}[props['hinge']]
        self.b.set(self.x(x), y, z, name, props)

    def get(self, x: int, y: int, z: int) -> str:
        return self.b.get(self.x(x), y, z)[0]

    def fill(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int, look: Look) -> None:
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.put(x, y, z, look)

    def door(self, x: int, y: int, z: int, facing: str, open_: bool = False, hinge: str = 'left', name: str | None = None) -> None:
        for k, half in enumerate(('lower', 'upper')):
            self.put(x, y + k, z, (M + (name or self.style.door), {'facing': facing, 'half': half, 'hinge': hinge, 'open': str(open_).lower(), 'powered': 'false'}))

    def box(self, x: float, y: float, z: float, size: tuple[float, float, float], facing: str, block: str, bright: bool = False) -> None:
        """A block no bigger than ``size`` (across, up, along) with its middle at (x, y, z)."""
        dx, dz = FACING[self.way(facing)]
        a = math.atan2(dx, dz)
        half = [v / 2 for v in size]
        data = {'id': 'minecraft:block_display', 'block_state': {'Name': M + block}, 'billboard': 'fixed', 'transformation': {
            'translation': [-(half[0] * math.cos(a) + half[2] * math.sin(a)), -half[1], half[0] * math.sin(a) - half[2] * math.cos(a)], 'scale': [float(v) for v in size],
            'left_rotation': [0.0, math.sin(a / 2), 0.0, math.cos(a / 2)], 'right_rotation': [0.0, 0.0, 0.0, 1.0]}}
        if bright:
            data['brightness'] = {'sky': 0, 'block': 15}
        self.b.entity(self.x(float(x)), y, z, data)

    def text(self, x: float, y: float, z: float, facing: str, text: str, scale: float, *, over: bool = False, colour: str = '#e8d9a8', plate: int = 0) -> None:
        """Written on what is behind (x, y, z), which is the middle of it; ``over``: upside down."""
        dx, dz = FACING[self.way(facing)]
        a = math.atan2(dx, dz) / 2
        turned = [math.sin(a), 0.0, math.cos(a), 0.0] if over else [0.0, math.sin(a), 0.0, math.cos(a)]
        self.b.entity(self.x(float(x)), y + (0.125 if over else -0.125) * scale, z, {
            'id': 'minecraft:text_display', 'text': json.dumps({'text': text, 'color': colour}), 'background': plate, 'billboard': 'fixed', 'alignment': 'center', 'line_width': 200,
            'transformation': {'translation': [0.0, 0.0, 0.0], 'scale': [scale, scale, scale], 'left_rotation': turned, 'right_rotation': [0.0, 0.0, 0.0, 1.0]}})

    def relic(self, x: int, y: int, z: int, chance: float) -> None:
        relic_marker(self.b, self.x(x), y, z, chance=chance)
        self.relics.append((self.x(x), y, z))

    def cloud(self, x: int, y: int, z: int, to: tuple[int, int, int], up: int = 0) -> None:
        """A black cloud somebody walks into who stands at (x, y, z), and is at ``to`` then. ``up``: how far over the floor its
        marker is, where something lies on that."""
        x, there = self.x(x), (self.x(to[0]), to[1], to[2])
        anomaly_marker(self.b, x, y + up, z, 'apoc_anomaly:black_cloud', at=(0, 1.35 - up, 0), exit_at=(there[0] - x, there[1] - y - up, there[2] - z))
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                self.leaps[x + dx, y, z + dz] = [(there[0], float(there[1]), there[2])]

    # ---- The corridor.

    @staticmethod
    def floor(loop: int, side: str, i: int) -> int:
        """The y of what one walks on there."""
        upper = TOP - LOOP * loop - 2 * SIDES.index(side)
        return upper if i <= 6 else upper - 1 if i == 7 else upper - 2

    @classmethod
    def ceiling(cls, loop: int, side: str, i: int) -> int:
        return cls.floor(loop, side, i) + 4

    def walls(self, side: str, i: int, o: int, floor: int, ceiling: int) -> None:
        for y in range(floor, ceiling + 1):
            self.put(*self.cell(side, i, o, y), M + (self.style.wainscot if y <= floor + 1 else self.style.paper(i)))

    @staticmethod
    def cell(side: str, i: int, o: int, y: int) -> tuple[int, int, int]:
        x, z = at(side, i, o)
        return x, y, z

    def side(self, loop: int, side: str) -> None:
        st, back, out = self.style, OPPOSITE[FORWARD[side]], side
        for i in range(-3, 14):
            floor, ceiling = self.floor(loop, side, i), self.ceiling(loop, side, i)
            for o in range(3):
                self.put(*self.cell(side, i, o, floor), stairs(st.tread[o != 1], back) if i in (6, 7) else M + st.carpet(side, i, o))
                for y in range(floor + 1, ceiling):
                    self.put(*self.cell(side, i, o, y), AIR)
                self.put(*self.cell(side, i, o, ceiling), M + st.ceiling)
            self.walls(side, i, 3, floor, ceiling)
            if i >= 0:
                self.walls(side, i, -1, floor, ceiling)
        # The far wall of the corner it begins in: the side before this one's outer wall.
        for o in range(3):
            self.walls(side, -4, o, self.floor(loop, side, 0), self.ceiling(loop, side, 0))
        first = 101 + 12 * min(loop, 1) + 3 * SIDES.index(side)
        for n, (i, where) in enumerate(DOORS):
            self.doorway(side, i, where, self.floor(loop, side, i), str(first + n), odd=loop > 0 and 3 * SIDES.index(side) + n == ODD)
        for i, where in LAMPS:
            self.sconce(side, i, where, self.floor(loop, side, i))
        self.standing(side, self.floor(loop, side, 0))

    def doorway(self, side: str, i: int, where: str, floor: int, number: str, odd: bool = False) -> None:
        """A door, and bricks. ``odd``: what is different about the one that is."""
        o, sign, away = (3, 1, side) if where == 'out' else (-1, -1, OPPOSITE[side])
        x, z = at(side, i, o)
        self.door(x, floor + 1, z, OPPOSITE[away])
        self.put(x, floor + 3, z, M + (('yellow_stained_glass' if odd else 'gray_stained_glass')))
        bx, bz = at(side, i, o + sign)
        for h in (1, 2):
            self.put(bx, floor + h, bz, M + 'bricks')
        self.put(bx, floor + 3, bz, M + ('ochre_froglight' if odd else 'gray_concrete'))
        # On the wall next to it, a hand's breadth out of the way.
        px, pz = self.on(side, i + 1, where, 0.02)
        self.text(px, floor + 2.75, pz, OPPOSITE[away], number, 1.1, over=odd, colour=self.style.plate[1], plate=self.style.plate[0])
        if odd:
            sx, sz = self.on(side, i, where, 0.03)
            self.box(sx, floor + 1.03, sz, (0.86, 0.05, 0.05), OPPOSITE[away], 'ochre_froglight', bright=True)
            for di in (-1, 0, 1):
                for across in ((0, 1) if where == 'in' else (1, 2)):
                    self.put(*self.cell(side, i + di, across, floor), M + self.style.new)

    @staticmethod
    def on(side: str, i: float, where: str, off: float) -> tuple[float, float]:
        """The place on the wall, ``off`` it, half way along the block ``i``."""
        x, z = at(side, i, 0 if where == 'in' else 2)
        dx, dz = FACING[side if where == 'out' else OPPOSITE[side]]
        return x + 0.5 + dx * (0.5 - off), z + 0.5 + dz * (0.5 - off)

    def sconce(self, side: str, i: int, where: str, floor: int) -> None:
        away = side if where == 'out' else OPPOSITE[side]
        x, z = self.on(side, i, where, 0.06)
        self.box(x, floor + 2.85, z, (0.16, 0.34, 0.1), OPPOSITE[away], 'gold_block')
        x, z = self.on(side, i, where, 0.2)
        self.box(x, floor + 3.0, z, (0.24, 0.3, 0.22), OPPOSITE[away], 'ochre_froglight', bright=True)
        self.put(*self.cell(side, i, 0 if where == 'in' else 2, floor + 3), light(13))

    def standing(self, side: str, floor: int) -> None:
        """Something in each corner, always the same in the same one: how else would anybody notice."""
        x, z = at(side, -3, 2)
        of = {'east': (M + 'barrel', {'facing': 'up', 'open': 'false'}), 'north': M + 'potted_fern', 'west': (M + 'cauldron', {}), 'south': M + 'potted_dead_bush'}[side]
        self.put(x, floor + 1, z, of)

    def line(self) -> None:
        """It is before the line, on the floor; what is past the line goes a loop up."""
        side, loop = 'east', 2
        x, z = at(side, LINE - 1, 1)
        y = self.floor(loop, side, LINE - 1) + 1
        near, far = at(side, LINE, 0), at(side, LINE + 2, 2)
        xs = sorted((self.x(near[0]) - self.x(x), self.x(far[0]) - self.x(x)))
        anomaly_marker(self.b, self.x(x), y, z, 'apoc_anomaly:endless_corridor', area=((xs[0], 0, far[1] - z), (xs[1], 2, near[1] - z)), exit_at=(0, LOOP, 0))
        for o in range(3):
            px, pz = at(side, LINE - 1, o)
            self.leaps[self.x(px), y, pz] = [(self.x(px), float(y + LOOP), pz)]
        self.past = {(self.x(at(side, LINE, o)[0]), y, at(side, LINE, o)[1]) for o in range(3)}

    def end(self) -> None:
        """Nobody gets this far."""
        for o in range(3):
            self.walls('north', 14, o, self.floor(2, 'north', 13), self.ceiling(2, 'north', 13))

    # ---- What it is wound round.

    def shaft(self) -> None:
        """The corridor's back: bare concrete, on which one sees how it goes down, and which of its doors have a light on."""
        self.fill(7, 2, 7, 16, 32, 16, AIR)
        for side in SIDES:
            for i in range(1, 13):
                x, z = at(side, i, -2)
                for y in range(8, 34):
                    of = 'light_gray_concrete' if i % 4 else 'gray_concrete'
                    for loop in range(3):
                        floor = self.floor(loop, side, i)
                        if y in (floor, floor + 4):
                            of = 'smooth_stone' if y == floor else 'gray_concrete'
                    self.put(x, y, z, M + of)
        self.fill(6, 33, 6, 17, 33, 17, M + 'gray_concrete')
        for x, z in ((9, 9), (14, 9), (9, 14), (14, 14)):
            self.put(x, 33, z, M + 'sea_lantern')

    def ribs(self, lowest: int) -> None:
        """The edge of the corridor's floor sticks out of the wall all the way up."""
        for loop in range(3):
            for side in SIDES:
                for i in range(2, 12):
                    y = self.floor(loop, side, i)
                    x, z = at(side, i, -3)
                    if y >= lowest and self.get(x, y, z) == AIR:
                        self.put(x, y, z, slab('smooth_stone', 'top'))

    def door_backs(self, loops: int) -> None:
        for loop in range(loops):
            for side in SIDES if loop < 2 else SIDES[:2]:
                i = DOORS[0][0]
                floor = self.floor(loop, side, i)
                if loop == 1 and side == 'north':
                    continue
                x, z = at(side, i, -2)
                for h in (1, 2):
                    self.put(x, floor + h, z, M + 'stripped_dark_oak_wood')
                dx, dz = FACING[OPPOSITE[side]]
                for up in (0.03, 1.98):
                    self.box(x + 0.5 + dx * 0.52, floor + 1 + up, z + 0.5 + dz * 0.52, (0.94, 0.05, 0.06), OPPOSITE[side], 'ochre_froglight', bright=True)

    # ---- The room behind the odd door: x 11 to 16, z 7 to 12.

    def room(self, to: tuple[int, int, int]) -> None:
        st = self.style
        floor = self.floor(1, 'north', DOORS[0][0])
        self.inside = floor + 1
        self.fill(9, floor, 7, 16, floor + 5, 14, M + 'light_gray_concrete')
        self.fill(11, floor + 1, 7, 16, floor + 3, 12, AIR)
        for x in range(10, 18):
            for z in range(6, 14):
                edge = x in (10, 17) or z in (6, 13)
                for y in range(floor + 1, floor + 4):
                    if edge:
                        self.put(x, y, z, M + (st.wainscot if y == floor + 1 else st.paper(x + z)))
                if not edge:
                    self.put(x, floor, z, M + 'light_gray_concrete')
                    self.put(x, floor + 4, z, M + st.ceiling)
                    if not (x == 16 and z == 7):
                        self.put(x, floor + 1, z, M + 'red_carpet')
        # In by the door, whose own bricks are not there.
        x, z = at('north', DOORS[0][0], -2)
        for h in (1, 2):
            self.put(x, floor + h, z, AIR)
        self.put(x, floor + 3, z, M + 'ochre_froglight')
        self.put(x, floor, z, M + st.new)
        self.put(16, floor + 1, 7, M + 'red_carpet')
        # A bed made up, a lamp on, a window with its curtains half drawn; outside is what is outside.
        for z, part in ((12, 'head'), (11, 'foot')):
            self.b.set(self.x(11), floor + 1, z, M + 'white_bed', {'facing': 'south', 'part': part, 'occupied': 'false'}, {'id': 'minecraft:bed'})
        self.put(12, floor + 1, 12, (M + 'barrel', {'facing': 'up', 'open': 'false'}))
        self.relic(12, floor + 2, 12, 0.4)
        self.put(16, floor + 1, 12, stairs('dark_oak', 'south'))
        self.put(16, floor + 1, 10, (M + 'chiseled_bookshelf', {'facing': 'west'} | {f'slot_{n}_occupied': str(n in (0, 1, 4)).lower() for n in range(6)}))
        self.put(16, floor + 2, 10, lantern(False))
        for x in (13, 14):
            for y in (floor + 2, floor + 3):
                self.put(x, y, 13, light(14))
                self.put(x, y, 14, pane('east', 'west'))
        for x in (12, 15):
            self.put(x, floor + 3, 12, stairs('mangrove', 'south', 'top'))
        self.put(13, floor + 3, 9, light(12))
        self.cloud(12, floor + 1, 8, to, up=1)

    # ---- The hall under it all.

    def hall(self) -> None:
        for x in range(1, 23):
            for z in range(1, 23):
                self.put(x, 1, z, M + ('smooth_stone' if x % 6 and z % 6 else 'gray_concrete'))
                inside = 7 <= x <= 16 and 7 <= z <= 16
                for y in range(2, 8):
                    self.put(x, y, z, AIR)
                if not inside:
                    self.put(x, 8, z, M + ('gray_concrete' if x % 6 == 0 or z % 6 == 0 else 'light_gray_concrete'))
        for x in range(24):
            for y in range(1, 9):
                for edge in (0, 23):
                    for p in ((x, edge), (edge, x)):
                        self.put(p[0], y, p[1], M + ('light_gray_concrete' if x % 6 else 'gray_concrete'))
        for x in (6, 17):
            for z in (6, 17):
                self.fill(x, 2, z, x, 7, z, M + 'gray_concrete')

    def chair(self, x: int, y: int, z: int, back: str, phone: bool = False) -> None:
        self.put(x, y, z, stairs('dark_oak', back))
        if phone:
            self.telephone(x, y + 0.5, z, OPPOSITE[back])

    def telephone(self, x: int, y: float, z: int, facing: str) -> None:
        """On the seat of the chair at (x, z)."""
        dx, dz = FACING[facing]
        put = lambda along, up, size, of: self.box(x + 0.5 + dx * (0.22 + along), y + up, z + 0.5 + dz * (0.22 + along), size, facing, of)  # noqa: E731
        put(0, 0.06, (0.44, 0.12, 0.36), 'black_concrete')
        put(-0.06, 0.16, (0.3, 0.1, 0.2), 'black_concrete')
        put(-0.06, 0.27, (0.52, 0.09, 0.1), 'gray_concrete')
        put(0.09, 0.13, (0.17, 0.04, 0.15), 'white_concrete')

    def chairs(self) -> None:
        """All of them turned to the middle."""
        st, middle = self.style, (11, 11)
        keep = ((19, 4), (4, 19))                                              # where one comes in, and the cloud
        many = 0
        for x in range(3, 22, 3):
            for z in range(3, 22, 3):
                dx, dz = x - middle[0], z - middle[1]
                if math.hypot(dx, dz) < 4.2 or any(math.dist((x, z), k) < 2.6 for k in keep) or self.get(x, 2, z) != AIR:
                    continue
                back = ('east' if dx > 0 else 'west') if abs(dx) > abs(dz) else ('south' if dz > 0 else 'north')
                self.chair(x, 2, z, back, phone=h01(st.seed, 'phone', x, z) < 0.42)
                many += 1
        assert many >= 30, many
        # What has pressed those in front flat, and the floor under them.
        for x in range(7, 17):
            for z in range(7, 17):
                out = math.hypot(x - middle[0], z - middle[1]) + 0.5 * (h01(st.seed, 'press', x, z) - 0.5)
                if out < 4.4:
                    self.put(x, 1, z, M + ('gray_concrete' if out > 2.6 else 'black_concrete') if out < 3.3 else M + 'cracked_stone_bricks')
        for k in range(9):
            a = math.tau * k / 9 + 0.3
            r = 1.6 + 1.7 * h01(st.seed, 'flat', k)
            x, z = middle[0] + round(r * math.cos(a)), middle[1] + round(r * math.sin(a))
            if (x, z) != middle:
                self.put(x, 2, z, (M + 'dark_oak_trapdoor', {'facing': ('north', 'east', 'south', 'west')[k % 4], 'half': 'bottom', 'open': 'false', 'powered': 'false', 'waterlogged': 'false'}))
        anomaly_marker(self.b, self.x(middle[0]), 2, middle[1], 'apoc_anomaly:crusher', at=(0, 1.5, 0))
        self.crushes = (self.x(middle[0]) + 0.5, 3.5, middle[1] + 0.5)
        self.chair(14, 2, 10, 'east')
        self.relic(14, 3, 10, 1.0)
        self.relic(21, 3, 21, 0.45)
        # Those which are still on their way.
        for k in range(11):
            y = 9.5 + 2.05 * k
            a, r = 2.4 * k, 1.5 + 2.2 * h01(st.seed, 'fall', k)
            x, z = 12 + r * math.cos(a), 12 + r * math.sin(a)
            if self.get(int(x), int(y), int(z)) == AIR:
                piece(self.b, self.x(x), y, z, {(0, 0, 0): stairs('dark_oak', 'east')}, turn=2 + 3 * h01(st.seed, 'turn', k), lean=(170 * h01(st.seed, 'a', k) - 85, 170 * h01(st.seed, 'b', k) - 85),
                      bob=0.1, period=11)
        for x, z in ((4, 4), (4, 12), (12, 4), (19, 12), (12, 19), (19, 19), (19, 4), (4, 19)):
            self.put(x, 7, z, light(12))
        self.put(19, 7, 4, lantern())
        self.put(4, 7, 21, lantern())
        self.put(14, 5, 12, light(13))
        for y in (11, 17, 24, 30):
            self.put(8, y, 8, light(13))
            self.put(15, y, 15, light(13))
        self.cloud(4, 2, 19, (13, SURFACE + 1, 14))
        self.marker_monsters(12, 2, 20, 1, 3)
        self.box_of(21, 2, 12, 'suitcase', 'west')

    def doors(self) -> None:
        """One behind another, all about; the odd one is among them, and here it is open."""
        st = self.style
        n = 0
        for side in SIDES:
            for i in (2, 5, 8, 11):
                x, z = at(side, i, 1)
                along = FACING[OPPOSITE[side]]
                for a in (-1, 0, 1):
                    for h in range(3):
                        self.put(x + along[0] * a, 2 + h, z + along[1] * a, M + st.lintel)
                number = str(113 + n)
                odd = number == '116'
                facing = OPPOSITE[FORWARD[side]] if n % 3 else FORWARD[side]
                self.door(x, 2, z, facing, open_=odd)
                for f in (facing, OPPOSITE[facing]):
                    dx, dz = FACING[f]
                    self.text(x + 0.5 + dx * 0.52, 4.45, z + 0.5 + dz * 0.52, f, number, 1.3, over=odd, colour=st.plate[1], plate=st.plate[0])
                if odd:
                    bx, bz = at(side, i + 1, 1)
                    self.relic(bx, 2, bz, 1.0)
                    self.put(x, 5, z, lantern(False))
                elif n % 5 == 1:
                    self.put(x, 5, z, lantern(False))
                n += 1
        self.relic(4, 2, 4, 0.35)
        for x, z in ((4, 4), (4, 12), (12, 4), (19, 12), (12, 19), (19, 19), (19, 4), (4, 19)):
            self.put(x, 7, z, light(12))
        ring = [(18, 5), (5, 5), (5, 18), (18, 18)]
        x0, z0 = ring[0]
        points = [(self.x(x) - self.x(x0), 1.6, z - z0) for x, z in ring]
        anomaly_marker(self.b, self.x(x0), 2, z0, 'apoc_anomaly:ball_lightning', at=points[0], route=points[1:])
        self.marker_monsters(12, 2, 21, 1, 3)
        self.box_of(22, 2, 22, 'suitcase', 'west')
        self.box_of(1, 2, 12, 'crate', 'east')

    def original(self) -> None:
        """The corridor before anybody papered it: a ledge up the inside of the shaft, twice round, and there it ends."""
        y = 1
        for k in range(8):
            side = ('south', 'west', 'north', 'east')[k % 4]
            up = OPPOSITE[FORWARD[side]]
            cell = lambda i, o, s=side: {'south': (16 - i, 16 - o), 'west': (7 + o, 16 - i), 'north': (7 + i, 7 + o), 'east': (16 - o, 7 + i)}[s]  # noqa: E731
            for i in range(0, 10):
                for o in (0, 1):
                    x, z = cell(i, o)
                    if i < 2 and k == 0:
                        continue
                    of: Look = M + ('light_gray_concrete' if (i + o) % 5 else 'gray_concrete')
                    at_y = y if i < 4 else y + 2
                    if i in (4, 5):
                        at_y, of = y + 1 + (i - 4), stairs('polished_andesite', up)
                    if self.get(x, at_y, z) == AIR or i < 2:
                        self.put(x, at_y, z, of)
                    if i in (4, 5):
                        self.put(x, at_y - 1, z, stairs('polished_andesite', OPPOSITE[up], 'top') if self.get(x, at_y - 1, z) == AIR else self.look(x, at_y - 1, z))
            # What is stencilled on the wall by it, where the doors will be.
            if k >= 4:
                for i, n in ((3, 0), (7, 1)):
                    x, z = cell(i, 0)
                    dx, dz = FACING[side]
                    self.text(x + 0.5 + dx * 0.48, (y if i < 4 else y + 2) + 2.6, z + 0.5 + dz * 0.48, OPPOSITE[side], str(124 - 3 * (k - 4) - n * 2), 1.6, colour='#d6d0c2')
            y += 2
        self.top = y
        # Where it ends one sees up into the room one came by.
        self.fill(11, y, 15, 14, y, 16, M + 'light_gray_concrete')
        self.cloud(11, y + 1, 15, (13, SURFACE + 1, 14))
        for h in (4, 10, 15, 22, 28):
            self.put(11, h, 12, light(13))
        self.put(16, y + 4, 16, light(13))

    def look(self, x: int, y: int, z: int) -> Look:
        name, props, _ = self.b.get(self.x(x), y, z)
        return name, props

    def marker_monsters(self, x: int, y: int, z: int, least: int, most: int) -> None:
        monsters(self.b, self.x(x), y, z, least, most)

    def box_of(self, x: int, y: int, z: int, look: str, facing: str) -> None:
        loot(self.b, self.x(x), y, z, look, self.way(facing))

    # ---- The way down from the hut, and the hut.

    def stairway(self) -> None:
        st = self.style
        for x in range(8, 19):
            i = x - 5
            floor = SURFACE if x == 8 else 49 - x
            ceiling = min(44, 53 - x)
            for o in range(3):
                self.put(x, floor, 19 + o, stairs(st.tread[o != 1], 'west') if x > 8 else M + st.carpet('south', i, o))
                for y in range(floor + 1, ceiling):
                    self.put(x, y, 19 + o, AIR)
                for y in range(ceiling, 45 if x <= 15 else ceiling + 1):
                    self.put(x, y, 19 + o, M + st.ceiling)
            for z in (18, 22):
                for y in range(floor, min(ceiling, SURFACE) + 1):
                    self.put(x, y, z, M + (st.wainscot if y <= floor + 1 else st.paper(i)))
        for x, where in ((12, 'out'), (16, 'in')):
            self.sconce('south', x - 5, where, 49 - x)

    def hut(self) -> None:
        st = self.style
        wall, base = st.hut
        for x in range(7, 17):
            for z in range(11, 23):
                self.fill(x, 36, z, x, 39, z, M + 'stone_bricks') if z < 18 or x < 9 else None
                edge = x in (7, 16) or z in (11, 22)
                if edge:
                    self.put(x, SURFACE, z, M + base)
                    for y in range(SURFACE + 1, 45):
                        self.put(x, y, z, M + (base if y == SURFACE + 1 else wall))
                elif z < 18:
                    self.put(x, SURFACE, z, M + st.planks)
                    self.fill(x, SURFACE + 1, z, x, 43, z, AIR)
                    self.put(x, 44, z, M + 'white_concrete')
        for x in range(8, 16):
            for y in range(SURFACE + 1, 44):
                self.put(x, y, 18, M + wall)
        # A flat roof with a ridge along the middle.
        for z in range(10, 24):
            gable = z in (11, 22)
            for x in range(6, 18):
                up = min(x - 6, 17 - x)                                        # half a block for each
                y = 44 + up // 2
                whole = up == 1 and 11 <= z <= 22 or gable and up % 2 == 1
                self.put(x, y, z, slab(st.roof, 'double' if whole else 'top' if up % 2 else 'bottom'))
                if gable:
                    self.fill(x, 45, z, x, y - 1, z, M + wall)
        # In at the front, the door open, the light on.
        self.door(12, SURFACE + 1, 11, 'south', open_=True, name='spruce_door')
        for x in (9, 14):
            for y in (SURFACE + 2, SURFACE + 3):
                self.put(x, y, 11, pane('east', 'west'))
        for x in (7, 16):
            for y in (SURFACE + 2, SURFACE + 3):
                self.put(x, y, 14, pane('north', 'south'))
        self.put(12, 43, 14, lantern())
        self.put(13, 43, 10, lantern())
        self.chair(10, SURFACE + 1, 15, 'south', phone=True)
        self.door(8, SURFACE + 1, 18, 'south')
        self.put(8, 43, 20, light(10))

    def garden(self) -> None:
        """A lawn, as level as a table, with a path; beyond it the ground is filled up to a step down a block and cut to a step up a
        block, and what is between the two stays as it is."""
        for x in range(SIZE):
            for z in range(SIZE):
                off = max(5 - x, x - 18, 5 - z, z - 22, 0)
                house = 7 <= x <= 16 and 11 <= z <= 22
                if house:
                    continue
                for y in range(36, SURFACE + 1 - off):
                    if self.get(x, y, z) == VOID:
                        self.put(x, y, z, M + ('grass_block' if y == SURFACE - off else 'dirt'))
                for y in range(SURFACE + 1 + off, HIGH):
                    if self.get(x, y, z) == VOID:
                        self.put(x, y, z, AIR)
        for z in range(5, 11):
            self.put(12, SURFACE, z, M + 'polished_andesite')
        for z in range(0, 5):
            self.put(12, SURFACE - (5 - z), z, M + 'polished_andesite')
        for x in (9, 15):
            self.put(x, SURFACE + 1, 10, M + 'potted_azalea_bush')

    def wrap(self) -> None:
        """Whatever is hollow, or seen from where it is hollow, has something solid round it: there may be water, or a cave."""
        hollow = [p for p, (name, _, _) in self.b.cells.items() if name != VOID and through(name) and p[1] < 37]
        for x, y, z in hollow:
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    for dz in (-1, 0, 1):
                        q = (x + dx, y + dy, z + dz)
                        if q in self.b.cells and q[1] < 37 and self.b.get(*q)[0] == VOID:
                            self.b.set(*q, M + 'gray_concrete')


def build(style: Style) -> Corridor:
    c = Corridor(style)
    c.hall()
    c.shaft()
    for loop in range(3):
        for side in SIDES if loop < 2 else SIDES[:2]:
            c.side(loop, side)
    c.end()
    c.stairway()
    c.door_backs(3)
    if style.bottom == 'chairs':
        c.room((19, 2, 4))
        c.ribs(9)
        c.chairs()
    else:
        c.room((21, 2, 2))
        c.ribs(20)
        c.doors()
        c.original()
    c.line()
    # It walks the second loop, and gets no further than anybody.
    x, z = at('west', 10, 1)
    c.marker_monsters(x, c.floor(1, 'west', 10) + 1, z, 1, 2)
    anomaly_marker(c.b, 11, 13, 11, 'apoc_anomaly:echo', at=(0.5, 0.5, 0.5), radius=13)
    c.hut()
    c.garden()
    c.wrap()
    check(c)
    return c


RANDOM = {M + n for n in ('stone', 'deepslate', 'dirt', 'grass_block', 'podzol', 'mycelium', 'dirt_path', 'sand', 'red_sand', 'netherrack', 'bedrock', 'sculk', 'lily_pad')}


def check(c: Corridor) -> None:
    b = c.b
    if '--show' in sys.argv:
        show(b)
    used = [name for name, _, _ in b.cells.values() if name != VOID]
    print(f'  {len(used)} blocks, {len(b.entities)} entities, {sum(n == "apoc_anomaly:anomaly_marker" for n in used)} anomalies, {len(c.relics)} relics, '
          f'{sum(n == "apoc_raid:spawn_marker" for n in used)} spawn markers, {sum(n == "apoc_raid:loot_container" for n in used)} boxes')
    assert len(used) <= 30000
    check_names(b)
    check_closed(b, 36)
    check_anomalies_free(b)

    # What is about the line is what is a loop further up, as far as one sees: its own side, both corners, and into the next sides.
    alike = 0
    for side, along in (('south', range(12, 14)), ('east', range(-4, 14)), ('north', range(-4, 13))):
        loop = 1 if side == 'south' else 2
        for i in along:
            for o in range(-1, 4):
                x, z = at(side, i, o)
                floor = c.floor(loop, side, i)
                for y in range(floor, floor + 5):
                    here, up = b.get(c.x(x), y, z), b.get(c.x(x), y + LOOP, z)
                    names = [AIR if n[0] in ('apoc_anomaly:anomaly_marker', 'apoc_raid:spawn_marker') else n[0] for n in (here, up)]
                    assert names[0] == names[1] and (here[1] == up[1] or names[0] == AIR), f'{side} {i}, {o}: {here[:2]} at {y} and {up[:2]} a loop up'
                    assert names[0] not in RANDOM and not names[0].endswith('_powder'), f'{names[0]} looks different elsewhere'
                    alike += 1
    low = c.floor(2, 'east', LINE)
    walls = [sorted((round(p[0], 3), round(p[1] - up, 3), round(p[2], 3), json.dumps(data, sort_keys=True)) for p, data in b.entities
                    if low + up < p[1] < low + up + 7 and c.x(float(p[0])) > 18 and p[2] < 19) for up in (0, LOOP)]
    assert walls[0] and walls[0] == walls[1], f'what hangs on the walls about the line is not what hangs there a loop up: {set(walls[0]) ^ set(walls[1])}'

    place = Place(b)
    start = (c.x(12), SURFACE + 1.0, 8)
    crush = getattr(c, 'crushes', None)
    crushed = lambda x, y, z: crush is not None and math.dist((x + 0.5, min(max(crush[1], y), y + 1.8), z + 0.5), crush) < 1.6 + 0.3 + 0.3  # noqa: E731
    shut = lambda x, y, z: (x, math.floor(y), z) in c.past or crushed(x, y, z)  # noqa: E731
    line_only = {p: to for p, to in c.leaps.items() if to[0][1] == p[1] + LOOP and to[0][0] == p[0]}
    walked = place.reach([start], shut=shut, leaps=line_only)
    for loop in range(2):
        for side in SIDES:
            x, z = at(side, 3, 1)
            assert (c.x(x), c.floor(loop, side, 3) + 1.0, z) in walked, f'nobody gets to the {side} side of loop {loop}'
    assert min(p[1] for p in walked) > c.floor(2, 'east', LINE), 'there is a way past the line'
    everywhere = place.reach([start], shut=shut, leaps=c.leaps)
    down = [p for p in everywhere if p[1] == 2]
    assert len(down) > 150, f'only {len(down)} blocks of the hall are to be got to'
    beside = lambda p, where: any((p[0] + dx, h, p[2] + dz) in where for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)) for h in (p[1], p[1] - 0.5, p[1] + 0.5, p[1] - 1, p[1] + 1))  # noqa: E731
    for r in c.relics:
        assert beside(r, everywhere), f'the relic at {r} is not to be got to'
    assert sum(beside(r, walked) for r in c.relics) == 1, 'the bottom is not for the cloud alone'
    for (x, y, z), (name, _, _) in b.cells.items():
        if name == 'apoc_raid:loot_container':
            assert beside((x, y, z), everywhere), f'the box at {(x, y, z)} is not to be got to'
    # And back: from the hall on foot to the second cloud, and from there it is the hut again.
    home = (c.x(13), float(SURFACE + 1), 14)
    assert home in walked
    came = c.leaps[next(p for p in c.leaps if p[1] == c.inside)][0]
    back = place.reach([came], shut=shut, leaps={p: to for p, to in c.leaps.items() if to[0] == home})
    assert home in back and start in back, 'there is no way out of the bottom'
    # On any ground it may be put into.
    for name, ground in grounds(SIZE, SURFACE).items():
        world = Place(b, ground, 3)
        edge = world.edge()
        assert start in world.reach(edge, shut=lambda x, y, z: y < SURFACE - 6), f'nobody gets to the hut on ground that is {name}'
        assert any(p in world.reach([start], shut=lambda x, y, z: y < SURFACE - 6) for p in edge), f'nobody gets away from the hut on ground that is {name}'
    c.alike = alike


def hostel(side: str, i: int, o: int) -> str:
    return 'red_terracotta' if o == 1 or i < 0 and (i, o) in ((-3, 1), (-2, 1), (-1, 1), (-2, 0), (-2, 2)) else 'spruce_planks'


def hotel(side: str, i: int, o: int) -> str:
    return ('orange_terracotta', 'brown_terracotta', 'red_terracotta', 'brown_terracotta')[(i + 2 * (o % 2)) % 4]


WAYS = [
    Style(seed=11, mirrored=False, carpet=hostel, new='red_wool', tread=('mangrove', 'spruce'), wainscot='green_concrete', paper=lambda i: 'white_concrete', ceiling='white_concrete',
          door='spruce_door', lintel='spruce_planks', plate=(0xff7a1712 - (1 << 32), '#f4e7c3'), hut=('white_concrete', 'bricks'), roof='brick', planks='birch_planks', bottom='chairs'),
    Style(seed=12, mirrored=True, carpet=hotel, new='orange_wool', tread=('brick', 'dark_oak'), wainscot='dark_oak_planks', paper=lambda i: 'yellow_terracotta' if i % 2 else 'white_terracotta',
          ceiling='smooth_quartz', door='dark_oak_door', lintel='dark_oak_planks', plate=(0xffb08d3c - (1 << 32), '#2a1c08'), hut=('birch_planks', 'stone_bricks'), roof='deepslate_tile',
          planks='oak_planks', bottom='doors'),
]


if __name__ == '__main__':
    for n, way in enumerate(WAYS):
        print(f'corridor_hut_{n}')
        build(way).b.write_nbt(OUT / f'corridor_hut_{n}.nbt')
