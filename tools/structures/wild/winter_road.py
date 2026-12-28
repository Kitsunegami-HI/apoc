"""Where the snowplough stopped. 46 x 21, level; the plan's coordinates: the road runs through the middle, from east to west, and west is where it was going.

Was: the road to a hot spring village in the hills, shut from the first big snow until spring.
What happened: that winter somebody set out all the same to open it, two cars behind him. For a good way one still sees what he did: the road lies between two walls of snow. Then it ends, at his blade; before
it the snow is as deep as it fell, and only the poles with their arrows say where the road goes on. The plough has not come free. They sat in the cars for a night; then they went on, on foot, along the arrows.
How long ago: the last car is under the snow but for its roof, and in the cutting the snow lies again.

Dressings: 0 as told. 1 the cars stand otherwise, and one has tried to turn. 2 a single car, and a fire was made in the lee of the plough.
"""
from __future__ import annotations

from .wild_kit import *

PLACE = {
    "size": "middle",
    "weights": {"#apoc_land:snow_field": 2, "#apoc_land:snow_wood": 1},
    "site": {"type": "level", "slope": 4},
    "parts": [{}],
    "lead": [{"way": "apoc_land:snow_road", "from": [45, 10], "side": "east", "straight": 8, "turn": "east", "long": [40, 72], "beside": "apoc_land:road_poles"},
             {"way": "apoc_land:buried_road", "from": [0, 10], "side": "west", "straight": 8, "turn": "west", "long": [40, 72], "beside": "apoc_land:road_poles"}],
    "heralds": [{"piece": "apoc_land:pieces/umbrella_in_snow", "side": "west", "off": [24, 40]}],
    "quiet": True,
}
SHOTS = {"behind": {"eye": (44, 2.6, 10.5), "look": (20, 2.6, 10.5), "wide": 24, "fov": 70},
         "plough": {"eye": (27.5, 2.6, 13), "look": (19, 2.4, 10), "fov": 78},
         "before": {"eye": (6, 4.2, 12.5), "look": (17, 2.6, 10.4), "fov": 70},
         "on": {"eye": (14, 4.4, 10.5), "look": (-20, 2, 10.5), "wide": 30, "fov": 65},
         "cars": {"eye": (25.6, 2.6, 8), "look": (34, 1.6, 11), "fov": 78},
         "sign": {"eye": (52, 2.6, 11.5), "look": (40, 2.4, 9), "wide": 14, "fov": 70}}
WAY_IN = [(44, 1, 10)]
DRESSINGS = 3
LOOK = "snow_field"
LEAD = [[(x, 10) for x in range(46, 72)], [(x, 10) for x in range(-24, 0)]]

W, D, LOW, TOP_ = 46, 21, -3, 14
SNOW = F + "snow_ground"                                                # what is heaped; the ground itself is the land's own
ROAD, BLADE = 10, 14                                                    # the row of its middle; where the plough's blade stands


def depth(x: int, z: int) -> float:
    """How deep the snow lies on the land and on the road before the plough, in blocks: up to two before the blade, less the further one is from where the wind heaps it, none at the rim."""
    rim = min(x, W - 1 - x, z, D - 1 - z)
    bank = 1.75 - .16 * max(0, abs(z - ROAD) - 4)
    ahead = 1.95 if x < BLADE else bank
    fade = min(1, .22 + rim / 7, (W + 1 - x) / 8) if x > 6 or rim < x else min(1, .1 + x / 12)
    return max(0, ahead * fade + .5 * (waves(61, x, z, 5) - .5)) if rim else 0


def ground(b: Wild) -> None:
    b.ground(lambda x, z: 0, air=10)
    for x in range(W):
        for z in range(D):
            off = abs(z - ROAD)
            if BLADE - 1 <= x < W - 1 and off <= 3:                             # what he has opened: the road with what blew in since
                again = waves(62, x, z, 5) + (.25 if x > 36 else 0)
                b.set(x, 0, z, "snowed_road" if off == 3 or off == 2 and again > .35 or again > .72 else "snowed_road_line[axis=x]" if off == 0 else "snowed_road_bare")
                continue
            high = depth(x, z)
            whole, left = int(high), round(8 * (high - int(high)))
            if left == 8:
                whole, left = whole + 1, 0
            for y in range(1, whole + 1):
                b.set(x, y, z, SNOW)
            if left:
                b.set(x, whole + 1, z, "snow_drift", {"layers": left})
    for x in range(BLADE + 8, W):                                       # along the foot of both walls, loose
        for z in (ROAD - 3, ROAD + 3):
            if b.roll(x, z, 3) < .7:
                b.set(x, 1, z, "snow_drift", {"layers": 1 + int(4 * waves(63, x, z, 3))})


def convoy(b: Wild, n: int) -> None:
    b.find(BLADE + 3, ROAD, 2, "snowplough[main]", "vehicle", 25, "west", "in its cab")
    if n == 0:
        cars = ((26, 9, "west", "windows"), (33, 10, "west", "roof"))
    elif n == 1:
        cars = ((27, 10, "west", "roof"), (35, 9, "north", "windows"))
    else:
        cars = ((30, 9, "west", "windows"),)
    for x, z, way, deep in cars:
        w, d = (4, 2) if way in ("west", "east") else (2, 4)
        for i in range(w):
            for k in range(d):
                b.set(x + i, 1, z + k, AIR), b.set(x + i, 2, z + k, AIR)
        b.thing("snowed_car", x, 1, z, way, snow=deep)
        mark(b, x, z, w, d, "sits")
        for i in range(-1, w + 1):                                      # the wind has laid a heap round each
            for k in range(-1, d + 1):
                at = x + i, 1, z + k
                if b.free(*at) and b.inside(x + i, z + k) and b.roll(x + i, z + k, 4) < .8 and abs(z + k - ROAD) <= 3:
                    beside = (0 <= i < w) + (0 <= k < d)
                    b.set(*at, "snow_drift", {"layers": 1 + int(2 * b.roll(x + i, z + k, 5)) + (2 if beside else 0)})


def mark(b: Wild, x: int, z: int, w: int, d: int, note: str) -> None:
    """A car that stands there already: the one of its cells that is searched."""
    for i in range(w):
        for k in range(d):
            for y in (1, 2):
                name, props, _ = b.get(x + i, y, z + k)
                if is_searchable(name, props):
                    b.find(x + i, z + k, y, "snowed_car[main]", "vehicle", 15, "west", note, put=False)
                    return
    raise AssertionError(f"no cell of the car at {(x, z)} is searched")


def is_searchable(name: str, props: dict) -> bool:
    from tools.structures.nbt_writer import is_searchable_container
    return is_searchable_container(name, props)


def things(b: Wild, n: int) -> None:
    b.set(24, 1, 13, "left_behind[facing=south,thing=flask]") if n != 2 else None
    b.set(23, 1, 8, "left_behind[facing=west,thing=lunch_box]")
    if n == 2:
        b.set(24, 1, 12, "burnt_drum[facing=north]")
        b.set(25, 1, 12, "left_behind[facing=north,thing=blanket]")
        b.set(25, 1, 11, "left_behind[facing=north,thing=flask]")
    b.find(*((26, 12) if n == 2 else (25, 12)), 1, "left_suitcase", "suitcase", 15, "south", "too heavy to carry on")
    # The way they went: what they lost lies on top of the snow
    for x, z, thing, way in ((11, 12, "glove", "west"), (4, 9, "yellow_cap", "west")):
        y = max(y for y in range(0, 5) if not b.free(x, y, z))
        if b.get(x, y, z)[0].endswith("snow_drift"):
            b.set(x, y, z, SNOW if int(b.get(x, y, z)[1]["layers"]) > 4 else AIR)
            y = max(y for y in range(0, 5) if not b.free(x, y, z))
        b.set(x, y + 1, z, "left_behind", {"facing": way, "thing": thing})


def beside(b: Wild, n: int) -> None:
    top = lambda x, z: max(y for y in range(0, 5) if not b.free(x, y, z)) + 1
    for x, z, way in ((3, 5, "south"), (10, 15, "north"), (16, 5, "south"), (29, 5, "south"), (23, 15, "north"), (36, 15, "north")):
        foot = 1 + sum(b.get(x, y, z)[0] == SNOW for y in range(1, 4))    # on the snow: whoever stands in a hole of it is as dark as the hole
        for i in range(4):
            b.set(x, foot + i, z, "snow_pole", {"facing": way, "part": i})
    for x in range(8, 34, 2):                                           # the fence that was to keep the snow off the road
        for i in (0, 1):
            clear(b, x + i, 1)
        b.thing("snow_fence", x, 1, 1, "south", variant=1 if b.roll(x, 1, 6) < .2 else 0)
    for z, says in ((4, "closed"), (14, "route")):                      # at the beginning, where the snow beside the road is not deep yet
        for k in range(3):
            clear(b, 44, z + k)
        b.thing("winter_sign", 44, 1, z, "east", says=says)


def clear(b: Wild, x: int, z: int) -> None:
    for y in range(1, 5):
        if b.get(x, y, z)[0].endswith("snow_drift") or b.get(x, y, z)[0] == SNOW:
            b.set(x, y, z, AIR)


def build(n: int) -> Wild:
    b = Wild(W, D, TOP_, LOW, dice=23 + 40 * n)
    ground(b), convoy(b, n), beside(b, n), things(b, n)
    return b


MORE = {"air": {"yaw": 180 - 35, "pitch": 32, "cut": [[-3, -4, -3], [48, 12, 23]]}}
