"""What stands in the icebreaker under her main deck, but for the reactor hall and what icebreaker_rooms.py does beside it: the holds, the engines, the crew that
slept there, the central control; and aft the workshop, the hangar and what lies on deck (build_icebreaker.py; the rooms and what each is to tell are in
icebreaker_lines.DECKS). The house is icebreaker_house.py's.

She was laid up by people who had time: what could be drained, stowed or made fast was. What they needed at the last is gone from here (the rice, the batteries, the
mattresses, most of the suits), and where it went is to be seen elsewhere in her. Nothing here stands in sixes or sevens as chairs, bowls or beds do in the house.
There is no power: every lamp is off, every hand at nought.
"""
from __future__ import annotations

import icebreaker_lines as L
from icebreaker_rooms import A, AIR, CLEAR, CUSTOMS, NEXT, IVORY, STORES, TANK, TRUSS, WALL, YELLOW, Yard, dice, drips, frames, frost, noise
from nbt_writer import FULL_CUBE_BLOCKS, is_searchable_container, loot_marks
from room_kit import BARE, EMPTY, RACK, SHELF, Rooms, count

# Boxes in open rooms and behind locks, counted by build_icebreaker.check; where people and infected stand.
BOXES, LOCKED = 33, 9

# Some of her hull's rooms have one or two in them, or nobody; those forward only while no bandits hold her (apoc_raid/occupation/icebreaker.json).
FORE = {"count": [1, 2], "radius": 3, "chance": 0.5, "occupation": A + "icebreaker", "side": "infected"}
AFT = {"count": [1, 2], "radius": 3, "chance": 0.5}
MARKERS: list = [
    (30, -1, 0, FORE),                                          # the fore hold, under the catwalk
    (58, -1, 0, FORE),                                          # the foot of the fore stair, on the lower deck
    (67, 4, 0, FORE),                                           # the middle deck's passage
    (128, -6, 0, AFT),                                          # the turbine hall
    (135, -1, 4, AFT),                                          # the motors
    (116, 4, 5, AFT),                                           # the after crew's room
    (119, 9, 1, AFT),                                           # the workshop
]


# Machines are painted green, like her engines; what steam goes through is lagged and plated over.
GREEN, LAGGED = A + "mall_cladding_green", A + "vent_duct"


def rooms(w: Yard, keep=()) -> Rooms:
    return Rooms(w, markers=[m[:3] for m in MARKERS], keep=keep)


def casing(w: Yard, x0: int, x1: int, z: int, y: int, name: str, wide: int = 1, high: int = 3) -> None:
    """A casing that lies along her, its upper edges taken off: ``wide`` to either side of ``z``, ``high`` layers from ``y``."""
    for k in range(high):
        a = wide - (k == high - 1)
        w.fill(x0, y + k, z - a, x1, y + k, z + a, name, {"facing": "north"} if name == LAGGED else None)


def pipe(w: Yard, axis: str, *cells) -> None:
    for x, y, z in cells:
        assert w.free(x, y, z), f"A pipe at {(x, y, z)}: {w.at(x, y, z)} is there"
        w.put("pipe_large", x, y, z, None, axis=axis)


def cold(w: Yard, x0: int, x1: int, z0: int, z1: int, y: int, much: float = 1.0) -> None:
    """Icicles under a room's ceiling, more of them along its walls; none where the dose reaches. Down here no snow blows in."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            top = y
            while w.at(x, top + 1, z) == AIR:
                top += 1
            if w.at(x, top, z) != AIR or top < y + 2 or w.at(x, top + 1, z) not in FULL_CUBE_BLOCKS or L.hot((x, top, z)) or L.hot((x, y, z)):
                continue
            by_wall = any(w.at(x + a, top, z + b) in FULL_CUBE_BLOCKS for a, b in NEXT)
            if dice(x, y, z, 5).random() < much * (0.42 if by_wall else 0.12):
                w.put("icicles", x, top, z, "north", size=dice(x, y, z, 6).choice(("small", "medium", "large")))


def cable(w: Yard, y: int, cells, way: str) -> None:
    """Laid on a floor, along ``way``."""
    for x, z in cells:
        if w.at(x, y, z) == AIR and w.at(x, y - 1, z) in FULL_CUBE_BLOCKS:
            w.put("steel_cable", x, y, z, way, height="0", rise="0")


def rime(w: Yard, x0: int, x1: int, zs, y: int, high: int, thick: float) -> None:
    """Seeps that have frozen on the inside of her sides, from the floor up; ``zs``: the layers of wall they take. None where the dose reaches."""
    for x in range(x0, x1 + 1):
        for z in zs:
            into = 1 if z < 0 else -1
            top = round((noise(x * 2, z, 5, 57) - 1 + thick) * 2 * high + dice(x, z, 58).random() * 1.4)
            for k in range(top):
                if w.at(x, y + k, z) != WALL or not w.free(x, y + k, z + into) or L.hot((x, y + k, z)) or L.hot((x, y + k, z + into)):
                    break
                w.put("ice_fall", x, y + k, z, "south" if z < 0 else "north")


# --------------------------------------------------------------------------------------------------------------------- the inner bottom

def diesels(w: Yard) -> None:
    """X 44..60, Z -10..10, feet at -6: two engines to keep her warm while the plant is down. They ran them until there was nothing left to run them on: both day tanks
    read empty, and the drums beside them are tipped out to the last."""
    y = -6
    r = rooms(w)
    r.put("marine_engine west", 45, y, -5)
    r.put("marine_engine west", 45, y, 8)
    for z in (-6, 7):
        pipe(w, "y", (48, y + 3, z))
    # Between them the day tanks, their gauges to the way in.
    for z0 in (-2, 1):
        w.fill(45, y, z0, 47, y + 2, z0 + 1, TANK)
    for z in (-2, 2):
        r.set("soviet_gauge_panel", 48, y + 1, z, "east", state="off")
        r.set("pipe_valve", 48, y, z, "north")
    r.put("sump_pump east", 48, y, 0)
    # The board stands across the room, its back to the store side.
    r.plan(51, y, -10, """
        . . p . s . . c c c
        . . p . s . . . . .
        . . . . . . . . . .
        . . . . . . . . . t
        . . e a . . . . . w
        . . e a . . . . . w
        . . e a . o o . . .
        . . e a . o o . . .
        . . . . . . . . . s
        . . . . . . j . . s
        . j . . . . . . . .
        . j . . p . . . . .
    """, {"e": "engine_control_panel west", "a": BARE.format("east") + " x2", "c": "switchgear_cabinet south", "o": "oil_drum south",
          "t": ("industrial_toolbox west", loot_marks(base=14)),
          "w": "workbench_vise west", "j": "fuel_jerrycan south", "p": "sump_pump west", "s": BARE.format("west")})
    pipe(w, "x", *[(x, y, -9) for x in range(46, 52)])
    w.put("pipe_valve", 52, y, -9, "south")
    for z in (-3, 3):                                           # the tanks' own pipes to the engines
        pipe(w, "z", (46, y + 2, z), (46, y + 2, z + (-1 if z < 0 else 1)))
    r.plan(45, y, 8, """
        . . . . . . . . . . . . . . . .
        . . . . . . . . o . . . . . . s
        . . l l . . o o o o . k k . m s
    """, {"o": "oil_drum north", "k": "crate_stack x2", "m": ("mechanical_parts_crate north", loot_marks(base=14)), "s": BARE.format("west"), "l": "pipe_large axis=y"})
    r.set("bunker_wall_clock", 57, y + 2, -10, "south", state="off")
    r.set("fire_extinguisher", 60, y + 1, 2, "west")
    r.set("electric_breaker", 60, y + 1, -3, "west", state="off")
    r.set("soviet_gauge_panel", 60, y + 2, -6, "west", state="off")
    for x in range(51, 60):
        if x % 4:
            r.set("bunker_wall_pipes", x, y + 2, 10, "north")
    r.tray(y + 3, -3, 44, 60)
    r.lamps(y + 3, [(52, -5), (52, 5), (58, -1)], off=[(52, -5), (52, 5), (58, -1)])
    r.done()
    cold(w, 44, 60, -10, 10, y)


def ballast(w: Yard) -> None:
    """X 62..80, Z -10..10, feet at -6: the pumps that shift her trim, and every valve shut. Rime on the pipes and the walls as far as the dose does not reach; from there on
    the plate is wet."""
    y = -6
    r = rooms(w)
    # The main runs athwart her before the after bulkhead, with a leg to each pump.
    pipe(w, "z", *[(76, y + 2, z) for z in range(-10, 11)])
    for z in (-9, -3, 4, 9):
        r.put("sump_pump west", 74, y, z)
        r.set("pipe_valve", 75, y, z, "north")
        pipe(w, "y", (76, y, z), (76, y + 1, z))
    for z in (-6, 7):
        w.fill(78, y, z - 1, 80, y + 2, z + 1, TANK)
        r.set("soviet_gauge_panel", 77, y + 1, z, "west", state="off")
    # Amidships the chest: two ranks of valves, back to back, and the pipe that feeds it from forward.
    r.plan(62, y, -10, """
        c c c . . o o . . .
        . . . . . . o . . .
        . . . . . . . . . .
        . . . . . . . . . .
        o . . v v v v v . .
        o . . u u u u u . .
        . . . . . . . . . .
        s . . . . . . . k .
        s . . p . p . . k k
    """, {"c": "switchgear_cabinet south", "v": "fuel_pipe_manifold north", "u": "fuel_pipe_manifold south", "o": "oil_drum east", "k": "crate_stack",
          "s": BARE.format("east"), "p": "sump_pump south"})
    pipe(w, "x", *[(x, y + 2, -6) for x in range(62, 76) if x != 69])
    w.put("pipe_valve", 69, y + 2, -6, "south")
    r.plan(62, y, 3, """
        e . . . .
        e . . . .
        . . . . .
        b . . . .
        . . . . .
        . . . . .
        r . . . .
        . t p p p
    """, {"e": "engine_control_panel east", "b": "workbench_vise east", "r": "coiled_mooring_rope east", "t": ("industrial_toolbox north", loot_marks(base=16)),
          "p": "fuel_pipe_manifold north"})
    r.plan(69, y, 9, "l l", {"l": "pipe_large axis=x"})
    r.plan(72, y, 0, """
        k . . . . k
        k k . . . .
    """, {"k": "crate_stack x2"})
    r.set("electric_breaker", 62, y + 1, -4, "east", state="off")
    for x in range(63, 75):
        if x % 5:
            r.set("bunker_wall_pipes", x, y + 2, -10, "south")
            r.set("bunker_wall_pipes", x, y + 2, 10, "north")
    r.lamps(y + 3, [(65, -4), (72, -1), (65, 8)], off=[(65, -4), (72, -1), (65, 8)])
    r.done()
    rime(w, 62, 80, (-11, 11), y, 2, 0.52)
    cold(w, 62, 80, -10, 10, y, 1.5)
    drips(w, [(80, y + k, z, "west") for k in range(4) for z in range(-10, 11)] + [(x, y + k, z, f) for x in (78, 79, 80) for k in range(3) for z, f in ((-10, "south"), (10, "north"))]
          + [(x, y, z, None) for x in (78, 79, 80) for z in range(-10, 11)], 0.5)


def turbines(w: Yard) -> None:
    """X 111..132, Z -10..10, feet at -6, two decks high, with a catwalk through it over one's head: the two sets that drove her, steam in at the small end, over to the
    large one, the dynamo behind. Nothing is broken here. The steam stopped, and every hand went back to nought."""
    y = -6
    r = rooms(w, keep=[(119, y, -8), (120, y, -7)])

    def set_of(x: int, z: int, run: int, gen: int) -> None:
        """A bed; on it from ``x`` aft the high pressure end, the low, and the dynamo; and the pipe that crosses over between the first two."""
        lp = x + 3
        end = lp + run
        w.fill(x, y, z - 2, end + gen, y, z + 2, WALL)
        casing(w, x, x + 1, z, y + 1, TANK, 1, 2)
        casing(w, lp, end - 1, z, y + 1, TANK, 2, 3)
        casing(w, lp + 1, end - 2, z, y + 1, LAGGED, 2, 3)      # between whole ends: the plates' own ends are open
        casing(w, end + 1, end + gen, z, y + 1, GREEN, 1, 2)
        pipe(w, "x", (x + 2, y + 1, z), (end, y + 1, z), (x + 2, y + 5, z), (lp, y + 5, z))
        pipe(w, "y", (x + 1, y + 3, z), (x + 1, y + 4, z), (lp + 1, y + 4, z))
        w.put("pipe_large_elbow", x + 1, y + 5, z, "east")
        w.put("pipe_large_elbow", lp + 1, y + 5, z, "west")
        for s, f in ((-2, "north"), (2, "south")):
            for k in range(end + 1, end + gen + 1):
                if w.free(k, y + 1, z + s + s // 2):
                    w.put("vent_grate", k, y + 1, z + s, f)
    set_of(121, -7, 4, 3)
    set_of(111, 6, 3, 3)
    # Steam came from forward, over the pump room's roof and under the deck head.
    pipe(w, "x", *[(x, 1, -7) for x in range(111, 121) if x != 115])
    w.put("pipe_valve", 115, 1, -7, "south")
    for x, z in ((121, -7), (111, 6)):
        w.put("pipe_large_elbow", x, 1, z, "west")
        pipe(w, "y", *[(x, k, z) for k in range(-3, 1)])
    # On the pump room's roof the feed tank and what stood about it.
    w.fill(113, -1, -10, 117, 0, -9, TANK)
    r.put("sump_pump south", 112, -1, -5)
    r.put("crate_stack x2", 111, -1, -10)
    r.put("coiled_mooring_rope north", 117, -1, -4)
    r.set("soviet_gauge_panel", 115, 0, -8, "south", state="off")
    # Where they stood their watch: the hands of all these lie on their pins.
    for x in (122, 123, 126, 127):
        r.put("engine_control_panel south", x, y, -4)
    for x in (112, 113, 115, 116):
        r.put("engine_control_panel north", x, y, 3)
    for x in (112, 113, 115, 116, 117):
        r.set("soviet_gauge_panel", x, y + 1, -1, "south", state="off")
    r.plan(118, y, 3, """
        . w w . . . . . .
        . . . . . . . . .
        . . . . . . . . .
        . . . . . . . . .
        . . . . . . p p .
        . . . . . . . . .
        . . . . . . . . .
        k k T . . . . . .
    """, {"w": "workbench_vise north", "p": "sump_pump west", "k": "crate_stack x2", "c": "switchgear_cabinet north", "o": "oil_drum north",
          "T": ("mechanical_parts_crate north", loot_marks(base=24))})
    r.plan(119, y, -1, """
        c . . . . . . . . .
        c . . . . . . . . .
        . . . . . . k . . .
        . . . . . . k . . .
    """, {"c": "switchgear_cabinet east", "k": "crate_stack x2"})
    r.plan(121, y, 8, """
        . . . . . . . s
        . . o . .
        c c
    """, {"s": EMPTY.format("west"), "o": "oil_drum north", "c": "switchgear_cabinet north"})
    r.put("cable_reel west", 132, y, -4)
    r.put("industrial_toolbox south", 119, y, -10, loot_marks(base=24))
    r.set("fire_extinguisher", 132, y + 1, 1, "west")
    r.set("bunker_wall_clock", 132, y + 2, -1, "west", state="off")
    for x in (123, 129):
        r.set("chain_hoist", x, 1, -7, "west")
    for x in range(112, 133):
        z = -10 if 117 <= x <= 126 else 10
        if x % 5:
            r.set("bunker_wall_pipes", x, 1, z, "north" if z > 0 else "south")
    r.done()
    # The catwalk: a rail on either hand; and it is not to be looked down from end to end.
    y = -1
    r = rooms(w)
    r.plan(116, y, -1, """
        . . . . . . . . . . k . . . . . .
        c . . . . . . . . . k . . . . . .
        c . . . . . . . . . . . . . . r .
    """, {"c": "switchgear_cabinet east", "k": "crate_stack x2", "r": "coiled_mooring_rope north"})
    r.set("life_ring_cabinet", 132, y + 1, -2, "west")
    r.set("soviet_gauge_panel", 132, y + 1, 2, "west", state="off")
    r.lamps(2, [(114, 0), (121, 0), (129, 0)], off=[(114, 0), (121, 0), (129, 0)])
    r.done()
    for x in range(111, 133):
        if x > 118:
            w.railing(x, y, -2, "south")
        if not 117 <= x <= 126:
            w.railing(x, y, 2, "north")
    cold(w, 111, 132, -10, 10, -6, 0.8)


# --------------------------------------------------------------------------------------------------------------------------- the lower deck

def fore_hold(w: Yard) -> None:
    """X 24..41, Z -12..12, feet at -1, two decks high under its hatch, a catwalk through it: all that was to go ashore at the observation station, lashed as it was in port.
    A hut, its bed and its stove already in it; the station's water tank, dynamo and drums, its dish, its mast in lengths; crate upon crate."""
    y = -1
    for x in (27, 33, 38):
        for z in (-1, 1):
            w.fill(x, y, z, x, y + 3, z, A + "steel_post", {"axis": "y"})
    # The hut, seven by four outside; one looks down on its roof from the catwalk.
    x0, x1, z0, z1 = 34, 40, -11, -8
    w.fill(x0, y, z0, x1, y + 2, z1, A + "shipping_container_green")
    w.fill(x0, y + 3, z0, x1, y + 3, z1, A + "shipping_container_roof")
    w.clear_air(x0 + 1, y + 1, z0 + 1, x1 - 1, y + 2, z1 - 1)
    w.place_double_swing_door(x0, y + 1, z0 + 1, "east", A + "shipping_container_door")
    r = rooms(w, keep=[(x, y, 0) for x in range(24, 42)] + [(33, y, z) for z in (-10, -9)] + [(35, y + 1, z) for z in (-10, -9)])
    r.put("bed east", 37, y + 1, -10)
    r.put("field_stove west state=off", 39, y + 1, -10)
    r.put("transit_case west", 39, y + 1, -9, loot_marks(base=20))
    # To starboard forward the crates, four high in the middle; one on each side can be got at.
    r.plan(24, y, -9, """
        . . . . . . o o .
        . . 3 3 3 3 . . .
        . . 3 4 4 3 . . .
        r . 2 4 4 c . . .
        r . b 3 3 2 . . .
        r . . . . . . . .
    """, {"2": "crate_stack x2", "3": "crate_stack x3", "4": "crate_stack x4", "c": ("shipping_crate east", loot_marks(base=14)),
          "b": ("shipping_crate west", loot_marks(base=16)),
          "r": BARE.format("east") + " + coiled_mooring_rope east", "o": "oil_drum south"})
    for x in (27, 28, 29):
        for k in range(2):
            r.set("cargo_net", x, y + k, -4, "south")
    r.plan(34, y, -7, """
        . . . . . . . 2
        . . . . . . . c
        . . 2 2 . . . k
        . . 2 k . r . .
    """, {"2": "crate_stack x2", "c": ("shipping_crate west", loot_marks(base=14)), "k": "crate_stack", "r": "cable_reel west"})
    # To port forward what was to make light and heat: drums in two ranks, the dynamo, reels of cable; and the mast.
    r.plan(24, y, 3, """
        . . . r r . . . . .
        . . . . . . . . . .
        . . o o o o . g . 2
        . . o o o o . . . 2
        . . . . . . . . . e
        . . . . . . . . . .
        . . . T T T T T T T
        . . . . . . . p p p
    """, {"o": "oil_drum north", "g": "trailer_generator north state=off", "r": "cable_reel north", "e": ("export_supply_pallet south", loot_marks(base=14)),
          "T": "gantry_steel_truss",
          "p": "steel_post axis=x", "2": "crate_stack x2"})
    for x in range(28, 33):
        w.set(x, y + 1, 9, TRUSS)
    # By the door the last of it, as it came down the hatch.
    r.put("rooftop_water_tank north", 38, y, 8)
    r.plan(34, y, 3, """
        . . . . . . . .
        s . . . . j . .
        d k . 2 k . . .
        k k . 2 . . . .
        . . . . . . . q
        . . . . . . . q
        . . . . . . . k
        p p . . . . . 2
        . p . . . . . .
        . . c k 2 2 . .
    """, {"s": "supply_pallet north", "j": "pallet_jack west", "k": "crate_stack", "2": "crate_stack x2", "d": "crate_stack + satellite_dish west", "q": RACK.format("west"),
          "p": "paper_box_stack west", "c": ("pallet_cargo north", loot_marks(base=18))})
    # The hook they lifted with hangs over the port side, under the hatch.
    w.fill(31, 4, 4, 31, 7, 4, "minecraft:chain", {"axis": "y"})
    r.set("chain_hoist", 31, 3, 4, "west")
    r.set("fire_extinguisher", 41, y + 1, -3, "west")
    r.set("electric_breaker", 41, y + 1, 5, "west", state="off")
    r.lamps(7, [(28, -7), (37, 6), (28, 7)], off=[(28, -7), (37, 6), (28, 7)])
    r.put("crate_stack x2", 32, 4, 0)
    r.done()
    # Up to the catwalk, and its rails.
    for k in range(6):
        w.put("caged_ladder", 41, y + k, 2, "west")
    for x in range(24, 42):
        w.railing(x, 4, -1, "south")
        if x != 41:
            w.railing(x, 4, 1, "north")
    cold(w, 24, 33, -12, 12, y)
    cold(w, 34, 41, -7, 12, y)


def rice_store(w: Yard) -> None:
    """X 43..53, Z 3..12, feet at -1: rice in the one half and meat in the other, for ninety people and a winter. Bare pallets now, and bare hooks: the sacks lie before the
    reactor hall's gate."""
    y = -1
    w.fill(50, y, 3, 50, y + 3, 12, A + "reefer_wall")          # the cold store's wall, and a curtain in it
    w.clear_air(50, y, 5, 50, y + 1, 5)
    w.fill(51, y - 1, 3, 53, y - 1, 12, A + "clinical_tile")
    r = rooms(w)
    for k in (0, 1):
        r.set("quarantine_strip_curtain", 50, y + k, 5, "east")
    r.plan(43, y, 3, """
        s . . . . . t
        . . . . . . .
        . . . . j . .
        p p . . . p p
        p p . . . p p
        . . . . . . .
        p p . . . p p
        p p . . . p p
        . . . . . . .
        p p . p . p p
    """, {"p": "supply_pallet north", "j": "pallet_jack south", "s": BARE.format("east") + " x2", "t": BARE.format("west") + " x2"})
    for z in (4, 7, 9, 11):
        for x in (51, 53):
            r.set("chain_hoist", x, y + 3, z, "west")
    r.plan(51, y, 12, "s e s", {"s": BARE.format("north") + " x2", "e": BARE.format("north")})
    r.put("scrub_sink west", 53, y, 3)
    r.set("military_bulletin_board", 43, y + 1, 5, "east")
    r.set("bunker_wall_clock", 45, y + 2, 3, "south", state="off")
    for z in range(4, 12):
        if z % 4:
            r.set("bunker_wall_pipes", 43, y + 2, z, "east")
    r.lamps(y + 3, [(46, 5)], off=[(46, 5)])
    r.done()
    cold(w, 43, 53, 3, 12, y)


def batteries(w: Yard) -> None:
    """X 43..56, Z -12..-3, feet at -1: rank upon rank of racks, and not a battery on them. They ran the pumps at the plant with them; the cables they brought them out by
    still lie to the door. Behind the mesh is the switchboard."""
    y = -1
    w.fill(52, y, -12, 52, y + 2, -7, A + "wire_mesh_fence")
    r = rooms(w)
    r.plan(43, y, -12, """
        s s s s s s s . . . . u m .
        . . . . . . . . . . . . . c
        n n n n n n . . . . . . . c
        s s s s s s . . . . . . . c
        . . . . . . . . . . . . . c
        n n n n n n . . . . . . . .
        s s s s . . . . . . . . . i
        . . . . . . . . . . . . . i
        . . . . . . . . . . . . . .
        r . . . . . . j . . . k k o
    """, {"n": BARE.format("north"), "s": BARE.format("south"), "u": "transformer_unit south", "c": "switchgear_cabinet west", "i": "insulator_frame west variant=0",
          "m": ("marine_junction_cabinet south", loot_marks(base=16)), "r": "cable_reel east", "j": "pallet_jack west", "k": "crate_stack", "o": "oil_drum west"})
    cable(w, y, [(49, z) for z in range(-10, -3)], "north")
    cable(w, y, [(50, z) for z in range(-7, -3)], "north")
    r.set("electric_breaker", 43, y + 1, -8, "east", state="off")
    r.set("bunker_wall_clock", 46, y + 2, -3, "north", state="off")
    r.set("fire_extinguisher", 51, y + 1, -3, "north")
    for x in range(43, 52):
        if x % 4:
            r.set("bunker_wall_pipes", x, y + 2, -12, "south")
    r.lamps(y + 2, [(46, -8), (54, -7)], off=[(46, -8), (54, -7)])
    r.done()
    cold(w, 43, 56, -12, -3, y)


def crew_room(w: Yard) -> None:
    """X 61..71, Z -12..-8, feet at -1: they had an hour before they left with the boats. Bunks made, shelves cleared, the floor swept."""
    y = -1
    r = rooms(w)
    r.plan(61, y, -12, """
        B e W . B e B . B s B
        # . . . # . # . # . #
        . . . . . . . . . . .
        . . . t . . . t . . .
        u v . m . . . m . . X
    """, {"B": "bunk north x2", "e": BARE.format("south"), "s": BARE.format("south") + " x2", "v": BARE.format("north"), "u": BARE.format("north") + " x2",
          "t": "folding_table north",
          "m": "mess_bench north", "W": ("steel_wardrobe south", loot_marks(base=12)), "X": ("steel_wardrobe north", loot_marks(base=14))})
    r.set("radiator", 64, y, -12, "south", state="off")
    r.set("radiator", 68, y, -12, "south", state="off")
    r.set("military_bulletin_board", 67, y + 1, -8, "north")
    r.set("bunker_wall_clock", 63, y + 2, -8, "north", state="off")
    for x in range(61, 72):
        if x % 4:
            r.set("bunker_wall_pipes", x, y + 2, -12, "south")
    r.lamps(y + 3, [(63, -10), (69, -10)], off=[(63, -10), (69, -10)])
    r.done()
    cold(w, 61, 71, -12, -8, y, 0.7)


def hot_crew_room(w: Yard) -> None:
    """X 73..80, Z -2..10, feet at -1, against the plant: they carried every mattress out of here. What is left is springs; and by the after wall the rime ends."""
    y = -1
    r = rooms(w)
    r.plan(73, y, -2, """
        L . . . . . b b
        . . . . . . . .
        l . . . . . s s
        l . . . . . b b
        . . . . . . . .
        . . . . . . s s
        . . . . . . b b
        . . . . . . . .
        . r . . . . . .
        l . . . . . b b
        l . . t . . . .
        . . . m . . s s
        . . F . . . b b
    """, {"r": "left_behind south thing=bedding", "b": "cargo_rack north condition=empty", "s": "cargo_rack north condition=empty",
          "L": ("crew_locker south", loot_marks(base=18)), "l": BARE.format("east") + " x2", "t": "folding_table north",
          "m": "mess_bench north", "F": ("steel_footlocker north", loot_marks(base=20))})
    r.set("radiator", 75, y, -2, "south", state="off")
    r.set("bunker_wall_clock", 73, y + 2, 2, "east", state="off")
    r.set("electric_breaker", 73, y + 1, 9, "east", state="off")
    for z in range(-2, 11):
        if z % 4:
            r.set("bunker_wall_pipes", 80, y + 2, z, "west")
    r.lamps(y + 3, [(76, 0), (76, 7)], off=[(76, 0), (76, 7)])
    r.done()
    cold(w, 73, 80, -2, 10, y, 1.4)
    drips(w, [(80, y + k, z, "west") for k in range(4) for z in range(-1, 11)] + [(x, y, z, None) for x in (78, 79, 80) for z in range(-1, 11)], 0.5)


def lower_passages(w: Yard) -> None:
    """X 43..77, feet at -1, three wide, with its corners at X 58..60 and 64..66."""
    y = -1
    r = rooms(w)
    r.plan(43, y, -1, """
        . . r . . . . . . . k k . .
        . . . . . . . . . . . . . .
        s s . . . . . o o . . . . .
    """, {"r": "coiled_mooring_rope south", "k": "crate_stack x2", "o": "oil_drum north", "s": BARE.format("north")})
    r.plan(61, y, -6, """
        . . . . . . . . . k . . . . . c c
        . . . . . . . . . . . . . . . . .
        . s . . . . . . b . . . . r . . .
    """, {"k": "crate_stack x2", "c": "crate_stack", "s": BARE.format("north"), "b": "mess_bench north", "r": "coiled_mooring_rope north"})
    r.plan(64, y, 2, """
        . . .
        s . .
        s . .
        . . .
        . . k
        k . k
    """, {"s": BARE.format("east") + " x2", "k": "crate_stack"})
    for x, z, f in ((46, 1, "north"), (74, -6, "south")):
        r.set("fire_extinguisher", x, y + 1, z, f)
    r.set("life_ring_cabinet", 55, y + 1, -1, "south")
    r.set("life_ring_cabinet", 71, y + 1, -4, "north")
    r.set("electric_breaker", 59, y + 1, -6, "south", state="off")
    r.set("bunker_wall_clock", 60, y + 2, -1, "west", state="off")
    for x in range(43, 58):
        if x % 5:
            r.set("bunker_wall_pipes", x, y + 2, -1, "south")
    for x in range(61, 78):
        if x % 5:
            r.set("bunker_wall_pipes", x, y + 2, -6, "south")
    r.tray(y + 3, 0, 43, 60)
    r.lamps(y + 3, [(46, 1), (54, 1), (63, -5), (73, -5), (65, 4)], off=[(46, 1), (54, 1), (63, -5), (73, -5), (65, 4)])
    r.done()
    cold(w, 43, 57, -1, 1, y)
    cold(w, 58, 60, -6, 1, y)
    cold(w, 61, 77, -6, -4, y)
    cold(w, 64, 66, -3, 7, y)


def duty_room(w: Yard) -> None:
    """X 118..125, Z 4..10, feet at -1, hung in the turbine hall: the watch sat here in the warm and looked out at the sets through the glass."""
    y = -1
    for x in (118, 119, 120, 121, 123, 124, 125):
        for k in (1, 2):
            w.put("window_ribbon", x, y + k, 3, "north", condition="whole")
    r = rooms(w)
    r.plan(118, y, 4, """
        e c c c . . d .
        . . h . . . . .
        . . . . . . . .
        s . . . . . . .
        s . . t . . . w
        . . . . . . . .
        v . B B f a . L
    """, {"f": "left_behind north thing=flask", "e": "engine_control_panel south", "c": "ship_console south", "h": "swivel_chair north",
          "d": "office_desk south + radio_station south state=off", "s": SHELF.format("east") + " x2",
          "t": "folding_table north", "w": "water_dispenser_military west", "v": "field_stove north state=off", "a": SHELF.format("north") + " x2",
          "L": ("crew_locker north", loot_marks(base=22)), "B": "mess_bench north"})
    r.set("bunker_wall_clock", 121, y + 2, 10, "north", state="off")
    r.set("military_bulletin_board", 125, y + 1, 6, "west")
    r.set("soviet_gauge_panel", 118, y + 1, 5, "east", state="off")
    r.lamps(y + 3, [(121, 7)], off=[(121, 7)])
    r.done()
    cold(w, 118, 125, 4, 10, y, 0.4)


def motors(w: Yard) -> None:
    """X 134..145, Z -11..11, feet at -1: three motors, and from each a shaft that goes out through the after bulkhead to a screw of its own."""
    y = -1
    r = rooms(w)
    for z in (-7, 0, 7):
        casing(w, 136, 140, z, y, GREEN)
        r.set("exhaust_fan", 135, y + 1, z, "west", state="off")
        pipe(w, "x", *[(x, y + 1, z) for x in range(141, 146)])
        for x in (142, 144):
            w.set(x, y, z, TANK)
        for s, f in ((-2, "north"), (2, "south")):
            for x in (137, 138, 139):
                w.put("vent_grate", x, y + 1, z + s, f)
    for z in (-7, 7):
        r.set("chain_hoist", 138, y + 3, z, "west")
    r.plan(134, y, -11, """
        s s . . P .
        c . . . . . . .
    """, {"s": BARE.format("south"), "c": "switchgear_cabinet east", "P": ("mechanical_parts_crate south", loot_marks(base=26))})
    r.plan(141, y, -5, """
        . . . . k
        k . . . k
        k . w w .
    """, {"k": "crate_stack x2", "w": "workbench_vise north"})
    r.put(BARE.format("east") + " x2", 134, y, -4)
    r.put(BARE.format("east") + " x2", 134, y, -5)
    r.put("crate_stack x2", 135, y, -3)
    r.plan(141, y, 2, """
        . . . . .
        . . . . o
        . . . . o
        . . . . T
    """, {"o": "oil_drum west", "T": ("industrial_toolbox west", loot_marks(base=24))})
    r.plan(134, y, 9, """
        . . . . . . . .
        c . . . . r . .
        c . e e . .
    """, {"c": "switchgear_cabinet east", "r": "coiled_mooring_rope north", "e": "engine_control_panel north"})
    r.set("soviet_gauge_panel", 134, y + 1, -2, "east", state="off")
    r.set("fire_extinguisher", 134, y + 1, 2, "east")
    r.set("bunker_wall_clock", 134, y + 2, -1, "east", state="off")
    for z in range(-9, 10):
        if z % 4 and w.free(145, y + 2, z):
            r.set("bunker_wall_pipes", 145, y + 2, z, "west")
    r.lamps(y + 3, [(135, -4), (143, -3), (143, 3)], off=[(135, -4), (143, -3), (143, 3)])
    r.done()
    cold(w, 134, 145, -11, 11, y)


# -------------------------------------------------------------------------------------------------------------------------- the middle deck

def bosun(w: Yard) -> None:
    """X 14..22, Z -9..9, feet at 4: every line aboard coiled down, the big ones in ranks on the floor, the small ones on their racks."""
    y = 4
    r = rooms(w)
    r.plan(14, y, -8, """
        . . . . . . C C .
        . . . . C C . . .
        . . C C . . . . T
        R C . . . . . . b
        R . . . . . . . b
        . . . W R . . . .
        R . . W R . . . f
        R . . . . . . . .
        w . . . . . . . .
        R . . . . . . . .
        R . . W R . . . f
        . . . W R . . . .
        R . . . . . . . W
        R C . . . . . . W
        . . C C o . . . .
        . . . . o o . . .
        . . . . . . n M .
    """, {"C": "coiled_mooring_rope north", "R": BARE.format("east") + " + coiled_mooring_rope east", "W": BARE.format("west") + " + coiled_mooring_rope west",
          "w": "dock_cargo_winch east",
          "b": "workbench_vise west", "o": "oil_drum north", "T": ("industrial_toolbox west", loot_marks(base=14)), "f": "dock_rubber_fender west",
          "n": "fishing_net_pile north",
          "M": ("mechanical_parts_crate north", loot_marks(base=16))})
    for x, z in ((20, -4), (20, 4), (16, 0)):
        r.set("chain_hoist", x, y + 3, z, "west")
    r.set("life_ring_cabinet", 22, y + 1, 1, "west")
    r.set("bunker_wall_clock", 22, y + 2, -1, "west", state="off")
    r.lamps(y + 3, [(19, 0)], off=[(19, 0)])
    r.done()
    cold(w, 14, 22, -9, 9, y, 1.4)


def central_control(w: Yard) -> None:
    """X 45..58, Z -11..-5, feet at 4, behind the purple badge: one board from wall to wall, the left half for the port plant and the right for the other. Of the left every glass is
    burst, and lies on the floor under it; on the right not one."""
    y = 4
    r = rooms(w, keep=[(52, y, z) for z in (-7, -6, -5)])
    for x in range(45, 59):
        for k in range(3):
            r.set("soviet_gauge_panel", x, y + k, -11, "south", state="broken" if x <= 51 else "off")
    r.plan(45, y, -10, """
        g g g g g g g . . . . . . .
        . g . v v v . . . v v v . .
        R . . . . . . . . . . . . Q
        R . . c . . . . . . . c . Q
        C . . . . . . . . . . . . T
        . . b b . s s . . . F F . .
    """, {"g": "broken_glass_debris south", "v": "cctv_console south", "c": "swivel_chair north", "b": "mess_bench north", "s": SHELF.format("north") + " x2",
          "R": "server_rack east state=off",
          "Q": "server_rack west state=off", "C": ("contraband_case east", loot_marks(base=30, lock=CUSTOMS)), "T": ("transit_case west", loot_marks(base=30, lock=CUSTOMS)),
          "F": ("customs_file_cabinet north", loot_marks(base=30, lock=CUSTOMS))})
    r.set("military_bulletin_board", 47, y + 1, -5, "north")
    r.set("bunker_wall_clock", 54, y + 2, -5, "north", state="off")
    r.lamps(y + 2, [(48, -8), (55, -8)], off=[(48, -8), (55, -8)], name="cleanroom_light_panel")
    r.done()


def bath(w: Yard) -> None:
    """X 43..53, Z 3..12, feet at 4: their bath, to be known by the curtain at its door. Nobody let the water out, and it froze from edge to edge, clear as glass, a bucket in it."""
    y = 4
    w.put("noren", 48, y + 2, 1, "north", text="2")
    w.fill(43, y, 5, 53, y + 3, 5, A + "clinical_tile")
    w.clear_air(51, y, 5, 52, y + 1, 5)
    # The pool, let into the deck: its bottom shows under the rice store's ceiling.
    w.fill(43, y, 7, 49, y, 12, A + "clinical_tile")
    w.fill(43, y - 2, 7, 49, y - 2, 12, A + "clinical_tile")
    w.fill(44, y - 1, 8, 48, y, 11, CLEAR)
    w.put("bath_bucket", 46, y, 10, "north")
    w.put("bath_bucket", 45, y - 1, 8, "west")
    r = rooms(w, keep=[(51, y, 4), (51, y, 6), (52, y, 6)])
    r.plan(43, y, 3, """
        s s s . . . . . . . K
        . m m . . . . . . . .
        # # # # # # # # . . #
        . . . . . . . . . . .
        # # # # # # # . . . B
        # # # # # # # . . b .
        # # # # # # # . . . B
        # # # # # # # . . b .
        # # # # # # # . . . B
        # # # # # # # . . . .
    """, {"s": BARE.format("south") + " x2", "m": "mess_bench north", "K": ("clothes_basket west", loot_marks(base=12)), "B": "barracks_washbasin west",
          "b": "bath_bucket west"})
    r.put("bath_bucket east", 43, y + 1, 12)
    r.set("bunker_wall_clock", 49, y + 2, 3, "south", state="off")

    r.lamps(y + 3, [(47, 9), (51, 4)], off=[(47, 9), (51, 4)])
    for z in range(6, 13):
        if z % 4:
            r.set("bunker_wall_pipes", 53, y + 2, z, "west")
    r.done()
    cold(w, 43, 53, 3, 12, y, 1.4)


def hazmat_store(w: Yard) -> None:
    """X 61..65, Z 3..12, feet at 4: racks for forty suits. A few hang there yet."""
    y = 4
    r = rooms(w)
    r.plan(61, y, 3, """
        . . . . .
        s . . . L
        s . . . t
        s . . . t
        . . . . t
        s . k . .
        s . . . t
        . . . . t
        H . . . G
        g . h . F
    """, {"t": BARE.format("west") + " x2", "G": "hazmat_rack west", "s": BARE.format("east") + " x2", "L": ("crew_locker west", loot_marks(base=16)), "k": "crate_stack",
          "H": "hazmat_rack east", "g": "biohazard_bin north", "h": "hepa_air_scrubber north state=off",
          "F": ("steel_footlocker north", loot_marks(base=18))})
    r.set("bunker_wall_clock", 65, y + 2, 3, "west", state="off")
    r.lamps(y + 3, [(63, 5), (63, 10)], off=[(63, 5), (63, 10)])
    r.done()
    cold(w, 61, 65, 3, 12, y)


def middle_passages(w: Yard) -> None:
    """X 43..71, feet at 4: from the hold's catwalk to the plant, broken by a watertight door; and the lobby before the clean way aft."""
    y = 4
    frames(w, 60, (-1, 0, 1), -1, y)
    r = rooms(w)
    r.plan(43, y, -1, """
        . . k . . . . . . . . . . o . . .
        . . . . . . . . . . . . . . . . .
        . . . . . . . s . . . r . . . . .
    """, {"k": "crate_stack x2", "o": "oil_drum south", "s": BARE.format("north") + " x2", "r": "coiled_mooring_rope north"})
    r.plan(61, y, -8, """
        . . . . k . . . . . .
        . . . . . . . . . . .
        . . . . . . . b . . c
        b . .
        k . .
        . . .
        . . .
        . . . s . . . . . . k
        . . . . . . . . . . .
        . . . . o . . . . . r
    """, {"k": "crate_stack x2", "c": "crate_stack", "b": "mess_bench east", "s": BARE.format("south"), "o": "oil_drum north", "r": "coiled_mooring_rope north"})
    r.plan(65, y, -13, """
        . r . s s . .
        k . . . . . .
        . . . . . . .
        o . . . . . b
    """, {"r": "coiled_mooring_rope south", "s": BARE.format("south") + " x2", "k": "crate_stack x2", "o": "oil_drum east", "b": "mess_bench north"})
    r.set("fire_extinguisher", 47, y + 1, -1, "south")
    r.set("life_ring_cabinet", 56, y + 1, 1, "north")
    r.set("electric_breaker", 63, y + 1, -3, "west", state="off")
    r.set("bunker_wall_clock", 70, y + 2, -6, "north", state="off")
    r.set("fire_extinguisher", 70, y + 1, -13, "south")
    for x in [*range(43, 60), *range(65, 71)]:
        if x % 5:
            r.set("bunker_wall_pipes", x, y + 2, -1, "south")
    r.tray(y + 3, 0, 43, 59)
    r.lamps(y + 3, [(46, 1), (55, 1), (62, -4), (69, 0), (68, -12)], off=[(46, 1), (55, 1), (62, -4), (69, 0), (68, -12)])
    r.done()
    cold(w, 43, 59, -1, 1, y)
    cold(w, 61, 71, -8, 1, y)
    frost(w, 65, 71, -13, -10, y, 0.3)


def dive_store(w: Yard) -> None:
    """X 113..121, Z -12..-4, feet at 4: the suits hang in a row, one hook of it empty; before that the floor is ice, where wet things dripped."""
    y = 4
    for x, z in ((115, -12), (115, -11), (114, -11), (115, -10), (116, -10)):
        w.set(x, y - 1, z, A + "shore_ice")
    r = rooms(w)
    r.plan(113, y, -12, """
        H H . H . d d T .
        . . . . . . . . .
        . . . . . . . . .
        . . . . . . . . r
        . . . . . . . . r
        . . . . . b b . g
        L . . . . . . . v
        s . . . . . . . .
        s . p . . . j k k
    """, {"H": "hazmat_rack south", "d": "cryo_dewar south", "T": ("transit_case south", loot_marks(base=24)), "r": "cable_reel west", "b": "mess_bench north",
          "g": "field_generator west state=off",
          "L": ("crew_locker east", loot_marks(base=22)), "v": "workbench_vise west", "s": BARE.format("east") + " x2", "p": "supply_pallet north",
          "j": "coiled_mooring_rope north", "k": "crate_stack"})
    r.set("life_ring_cabinet", 113, y + 1, -9, "east")
    r.set("soviet_gauge_panel", 121, y + 1, -10, "west", state="off")
    r.set("bunker_wall_clock", 119, y + 2, -4, "north", state="off")
    for x in range(113, 122):
        r.set("bunker_wall_pipes", x, y + 2, -12, "south")
    r.lamps(y + 3, [(117, -8)], off=[(117, -8)])
    r.done()
    cold(w, 113, 121, -12, -4, y)


def ship_store(w: Yard) -> None:
    """X 125..129, Z -9..-5, feet at 4, to her own key: what the station was to have before all else, fuel among it."""
    y = 4
    r = rooms(w, keep=[(127, y, -6), (127, y, -7)])
    r.plan(125, y, -9, """
        X q P q q
        . . . . T
        L . . . .
        j . . . E
        o . . . p
    """, {"X": ("shipping_crate south", loot_marks(base=30, lock=STORES)), "P": ("export_supply_pallet south", loot_marks(base=35, lock=STORES)),
          "E": ("export_supply_pallet west", loot_marks(base=30, lock=STORES)),
          "T": ("transit_case west", loot_marks(base=32, lock=STORES)), "L": ("crew_locker east", loot_marks(base=30, lock=STORES)), "q": "crate_stack x2",
          "j": "fuel_jerrycan east", "o": "oil_drum north",
          "p": "paper_box_stack west"})
    r.done()


def after_crew(w: Yard) -> None:
    """X 113..118, Z 2..11, feet at 4: the black gang's, by their engines. Every bunk still has its bedding."""
    y = 4
    r = rooms(w)
    r.plan(113, y, 2, """
        L . . . . r
        B # w . . .
        . . . . . s
        B # . . . s
        . . . . . .
        B # . . . t
        . . . . . m
        B # i . . E
        . . . . . .
        F . e e . c
    """, {"w": "left_behind west thing=work_boots", "i": "left_behind west thing=indoor_shoes", "E": "bunk east x2", "L": ("crew_locker south", loot_marks(base=22)),
          "B": "bunk west x2", "s": BARE.format("west") + " x2", "t": "folding_table north", "m": "mess_bench north", "r": "laundry_rack west",
          "F": ("steel_footlocker north", loot_marks(base=22)), "e": BARE.format("north"), "c": "crate_stack"})
    r.done()


def steering(w: Yard) -> None:
    """X 135..149, Z -9..9, feet at 4: the rudder's head, the tiller on it, and to either hand a ram to push it over. It lies in the middle to a hair: she was going straight on."""
    y = 4
    r = rooms(w)
    casing(w, 146, 148, 0, y, TANK, 1, 2)
    w.set(147, y + 2, 0, TANK)
    for x in range(141, 146):
        w.set(x, y + 1, 0, YELLOW)
    w.set(141, y, 0, TANK)
    for s, f in ((-1, "south"), (1, "north")):
        for z in (5, 6, 7):
            w.fill(140, y, s * z, 142, y + 1, s * z, GREEN)
        w.fill(141, y + 2, s * 5, 141, y + 2, s * 7, GREEN)
        pipe(w, "z", *[(141, y + 1, s * z) for z in (1, 2, 3, 4)])
        w.set(141, y, s * 3, TANK)
        r.set("soviet_gauge_panel", 139, y + 1, s * 6, "west", state="off")
        pipe(w, "x", (143, y, s * 6), (144, y, s * 6))
        r.put("sump_pump west", 145, y, s * 6)
        r.put("switchgear_cabinet west", 149, y, s * 6)
        r.put("switchgear_cabinet west", 149, y, s * 5)
        r.put(BARE.format("west"), 149, y, s * 3)
    r.set("soviet_gauge_panel", 140, y + 1, 0, "west", state="off")
    r.put("helm_wheel west", 138, y, 0)
    r.plan(135, y, -9, """
        c c . s s . . . . o o . . . .
        . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . .
        k . . . . . . . . . . . . . .
        k . . . . . . . . . . . . . .
    """, {"c": "switchgear_cabinet south", "s": BARE.format("south"), "o": "oil_drum south", "k": "crate_stack x2"})
    r.plan(135, y, 5, """
        r . . . . . . . . . . . . . .
        r . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . .
        w w . . k k . . o . . . . . T
    """, {"r": "coiled_mooring_rope east", "w": "workbench_vise north", "k": "crate_stack", "o": "oil_drum north", "T": ("industrial_toolbox west", loot_marks(base=26))})
    r.set("bunker_wall_clock", 135, y + 2, -2, "east", state="off")
    r.set("fire_extinguisher", 135, y + 1, 3, "east")
    for x in range(136, 149):
        if x % 5:
            r.set("bunker_wall_pipes", x, y + 2, 9, "north")
            r.set("bunker_wall_pipes", x, y + 2, -9, "south")
    r.lamps(y + 3, [(138, -4), (138, 4), (144, 0)], off=[(138, -4), (138, 4), (144, 0)])
    r.done()
    cold(w, 135, 149, -9, 9, y)


def after_passages(w: Yard) -> None:
    """X 110..133, feet at 4: athwart her behind the plant, and aft from there past the stores to the steering gear."""
    y = 4
    r = rooms(w, keep=[(111, y, z) for z in range(-13, -10)] + [(110, y, z) for z in (11, 12, 13)])
    r.plan(110, y, -10, """
        . .
        k .
        . .
        . o
        . .
        . .
        . r
        . .
        . .
        . .
        . .
        . .
        . b
        . b
        . .
        s .
        s .
        . .
        . .
        . k
    """, {"k": "crate_stack x2", "o": "oil_drum west", "r": "coiled_mooring_rope north", "b": "mess_bench west", "s": BARE.format("east") + " x2"})
    r.plan(112, y, -2, """
        . . . . . . . . k . .
        . . . . . . . . . . .
        . . b . . . . . . . .
    """, {"k": "crate_stack x2", "b": "mess_bench north"})
    r.set("life_ring_cabinet", 110, y + 1, -4, "east")
    r.set("fire_extinguisher", 111, y + 1, 8, "west")
    r.set("electric_breaker", 115, y + 1, -2, "south", state="off")
    r.set("bunker_wall_clock", 122, y + 2, -2, "west", state="off")
    for z in range(-9, 11):
        if z % 4 and not -3 <= z <= 1:
            r.set("bunker_wall_pipes", 111, y + 2, z, "west")
    r.set("fire_extinguisher", 126, y + 1, 1, "south")
    r.put("switchgear_cabinet north", 124, y, 2)
    for x in range(124, 133):
        if x % 4:
            r.set("bunker_wall_pipes", x, y + 2, 1, "south")
    r.tray(y + 3, 1, 122, 133)
    r.lamps(y + 3, [(110, -6), (110, 6), (118, -1), (126, 2)], off=[(110, -6), (110, 6), (118, -1), (126, 2)])
    r.done()
    cold(w, 110, 111, -13, 13, y)
    cold(w, 112, 122, -2, 2, y)
    cold(w, 122, 133, 1, 2, y, 0.6)


# ------------------------------------------------------------------------------------------------------------ the after house and the deck

def workshop(w: Yard) -> None:
    """X 114..125, Z -9..9, feet at 9, three high, daylight through its portholes: whatever she needed was made here, and what is in the lathe is half made. To port, behind the
    mesh, the slings and hooks for the cranes."""
    y = 9
    lined(w, 113, 125, 10, y, y + 2, IVORY)
    w.fill(114, y, 5, 121, y + 2, 5, A + "wire_mesh_fence")
    r = rooms(w, keep=[(x, y, 5) for x in (122, 123, 124, 125)])
    r.put("industrial_lathe west variant=0", 117, y, -5)
    r.put("stamping_press east variant=1 state=off", 115, y, -3)
    r.plan(114, y, -9, """
        w w . p . s s s . o o k
        . . . . . . . . . . . k
        . . . . . . . . . . . .
        . . . # . . t . . . . .
        . . . # . . t . . . . H
        . . . . . . . . . l . c
        # # . . . . . . . l . c
        # # . . b b . . . . . .
        . . . . . . . . . . . .
        a . . . . . . . . . . .
        a . . . . . . . v . . .
        a . . . . . . . v . . .
        . . . . . . . . . . . .
        k k . g g . M . . . . .
    """, {"w": "workbench_vise south", "p": "sump_pump south", "s": BARE.format("south"), "o": "oil_drum south", "k": "crate_stack", "t": "workbench_vise west",
          "b": "folding_table north",
          "H": ("hardware_shelf west condition=stocked", loot_marks(base=22)), "c": "switchgear_cabinet west", "l": "pipe_large axis=z", "a": BARE.format("east") + " x2",
          "v": "crate_stack x2", "M": ("mechanical_parts_crate north", loot_marks(base=24)), "g": "field_generator north state=off"})
    # The slings: hung up by their hooks, or on the shelves.
    r.plan(114, y, 6, """
        C . . . . . . . . . . r
        C . . . . . . . . . . r
        X . . . . . . . . . . .
        . s s . r r r . n . s s
    """, {"C": BARE.format("east") + " + coiled_mooring_rope east", "r": "coiled_mooring_rope north", "X": ("industrial_toolbox east", loot_marks(base=26)),
          "n": "fishing_net_pile north",
          "s": BARE.format("north")})
    for x in (116, 118, 120, 122):
        r.set("chain_hoist", x, y + 2, 7, "west")
    r.set("fire_extinguisher", 125, y + 1, 1, "west")
    r.set("bunker_wall_clock", 125, y + 2, -7, "west", state="off")
    r.set("electric_breaker", 125, y + 1, -2, "west", state="off")
    r.lamps(y + 2, [(116, -7), (122, -7), (118, 3)], off=[(116, -7), (122, -7), (118, 3)])
    r.done()


def hangar(w: Yard) -> None:
    """X 114..132, Z -6..6, feet at 13, open to the helicopter deck: nothing in it. The chains it was lashed with are laid out straight on the deck, as they came off it."""
    y = 13
    lined(w, 113, 125, 7, y, y + 4, WALL)
    lined(w, 126, 132, 7, y, y + 4, WALL, sides=(-1,))          # to port the stair comes up
    r = rooms(w)
    for x in (116, 117, 118, 122, 123, 124):
        r.set("chain_post", x, y, 0, "north", piece="chain")
    for z in (-4, -3, -2, 2, 3, 4):
        r.set("chain_post", 120, y, z, "east", piece="chain")
    for z in range(-5, 6):
        r.stencil("stripes", 132, y, z, "east")
    r.plan(114, y, -6, """
        T s s . o o . . . . w w . . . c . . .
    """, {"T": ("transit_case south", loot_marks(base=26)), "s": BARE.format("south"), "o": "oil_drum south", "w": "workbench_vise south", "c": "crate_stack"})
    r.plan(114, y, 5, """
        . . . . . . . . . . . .
        g . j j . f . . s s . k
    """, {"g": "trailer_generator east state=off", "j": "fuel_jerrycan north", "f": "floodlight north state=off", "s": BARE.format("north"), "k": "crate_stack"})
    r.put("dock_cargo_winch east", 114, y, 0)
    r.put("cable_reel east", 114, y, 2)
    for z in (-3, 4):
        r.set("fire_extinguisher", 114, y + 1, z, "east")
    r.set("bunker_wall_clock", 114, y + 3, 0, "east", state="off")
    r.set("military_bulletin_board", 114, y + 1, -2, "east")
    r.lamps(y + 4, [(118, -3), (118, 3), (127, -3)], off=[(118, -3), (118, 3), (127, -3)], name="high_bay_lamp")
    r.done()


def after_deck(w: Yard) -> None:
    """What lies on the mooring deck under the helicopter deck, made fast against the sea, and beside the helicopter deck's door what one wants when something lands."""
    r = rooms(w)
    r.plan(135, 9, -9, """
        . . k k . .
        . . . . . .
        c . . . . .
        c . . . . .
    """, {"k": "crate_stack", "c": "cable_reel east"})
    r.plan(135, 9, 7, """
        o . . . . .
        o . . . . .
        . . . . s s
    """, {"o": "oil_drum east", "s": "supply_pallet north"})
    r.put("fishing_net_pile north", 142, 9, -9)

    for z, facing in ((-11, "south"), (11, "north")):
        r.put(f"floodlight {facing} state=off", 135, 13, z)
    r.put("cable_reel west", 135, 13, 9)
    r.put("fuel_jerrycan west", 135, 13, -9)
    r.put("fuel_jerrycan west", 136, 13, -10)
    r.done()


def lined(w: Yard, x0: int, x1: int, half: int, y0: int, y1: int, name: str, sides=(-1, 1)) -> None:
    """Faces the after house's outer walls within, one block, forward (``x0``) and at ``half`` on its ``sides``: outside they are clad in red. Before a porthole and a door the
    facing is left open."""
    for x in range(x0, x1 + 1):
        for z in range(-half, half + 1):
            for y in range(y0, y1 + 1):
                out = [(x - 1, z)] if x == 113 else []
                out += [(x, z + (1 if z > 0 else -1))] if abs(z) == half and (z > 0) * 2 - 1 in sides else []
                if out and not any(w.at(a, y, b) == A + "porthole" or w.at(a, y, b).endswith("_door") for a, b in out):
                    w.set(x, y, z, name)


# What her boxes are worth before their place, their lock and their kind count, by room (deck, name): forward 10 to 20, aft 20 to 30, behind locks what the plan says.
WORTH = {
    ("D0", "备用柴油机室"): [14, 14], ("D0", "压载泵舱"): [16], ("D0", "主汽轮机舱（两层高）"): [24, 24],
    ("D1", "前货舱（两层高）"): [14, 14, 14, 16, 18, 20], ("D1", "米库（连冷库）"): [], ("D1", "蓄电池间（连配电）"): [16], ("D1", "船员室"): [12, 14], ("D1", "靠堆的船员室"): [18, 20],
    ("D1", "值班室"): [22], ("D1", "推进电机舱"): [24, 26],
    ("D2", "水手长库"): [14, 16], ("D2", "中央操作室"): [30, 30, 30, 30], ("D2", "大浴场"): [12], ("D2", "防护库"): [16, 18], ("D2", "潜水库"): [22, 24], ("D2", "船货库"): [30, 30, 30, 32, 35],
    ("D2", "后船员室"): [22, 22], ("D2", "舵机舱"): [26],
    ("M", "机修间（连吊索库）"): [22, 24, 26], ("H2", "机库"): [26]}
LOCKS = {"中央操作室": CUSTOMS, "船货库": STORES}


def check(w: Yard, walked: set) -> None:
    """What the plan says of these rooms: how many boxes each has and what they are worth; that who is two blocks tall gets into every one of them and through every door; nothing in
    them that burns; no line through them longer than twenty; where infected are to come up, room for them."""
    decks = {d["key"]: d for d in L.DECKS}
    boxes = locked = 0
    for (key, name), worth in WORTH.items():
        d = decks[key]
        _, x0, x1, z0, z1, kind, _ = next(r for r in d["rooms"] if r[0] == name)
        y0, y1 = d["stand"], {"前货舱（两层高）": 7, "主汽轮机舱（两层高）": -3, "机库": 17}.get(name, d["stand"] + d["high"] - 1)
        cells = {(x, y, z): w.get(x, y, z) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1) for z in range(z0, z1 + 1)}
        if name.startswith("主汽轮机舱"):                         # the pump room stands in it, and is not one of these
            cells = {at: c for at, c in cells.items() if at[0] > 118 or at[2] > -2}
        marks = [c[2]["components"].value["apoc_raid:loot"].value for c in cells.values() if is_searchable_container(*c[:2])]
        found = sorted(m["base"].value for m in marks)
        assert found == sorted(worth), f"The boxes of {name} are worth {found}, not {worth}"
        assert {m["lock"].value if "lock" in m else None for m in marks} <= {LOCKS.get(name)}, f"The boxes of {name} are behind {marks}"
        boxes, locked = boxes + len(found) * (name not in LOCKS), locked + len(found) * (name in LOCKS)
        on = [at for at, c in cells.items() if c[1].get("state") == "on"]
        assert not on, f"There is power in {name}: {on}"
        assert not any(c[0] == A + "folding_chair" for c in cells.values()), f"A chair in {name}: there are seven aboard, in the mess"
        assert any(at in cells for at in walked if at[1] == y0) or name in LOCKS, f"Nobody walks into {name}"
        straight = int(count(w, x0, y0, z0, x1, z1).rsplit(" ", 1)[1])
        assert straight <= 20, f"One looks {straight} blocks through {name}"
    assert (boxes, locked) == (BOXES, LOCKED), f"{boxes} boxes and {locked} behind locks"
    for key in ("D0", "D1", "D2"):
        for x, z, kind in decks[key]["doors"]:
            at = (x, decks[key]["stand"], z)
            assert at in walked or kind in ("purple", "gold", "key") or (key, x, z) == ("D2", 83, 0), f"Nobody gets through the door at {at}"
    for x, y, z, *_ in MARKERS:
        assert all(w.at(x + a, y + k, z + b) == AIR for a in (-1, 0, 1) for b in (-1, 0, 1) for k in (0, 1)), f"No room round the marker at {(x, y, z)}"


def furnish(w: Yard) -> None:
    diesels(w)
    ballast(w)
    turbines(w)
    fore_hold(w)
    rice_store(w)
    batteries(w)
    crew_room(w)
    hot_crew_room(w)
    lower_passages(w)
    duty_room(w)
    motors(w)
    bosun(w)
    central_control(w)
    bath(w)
    hazmat_store(w)
    middle_passages(w)
    dive_store(w)
    ship_store(w)
    after_crew(w)
    steering(w)
    after_passages(w)
    workshop(w)
    hangar(w)
    after_deck(w)
