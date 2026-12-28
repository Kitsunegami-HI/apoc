"""What stands in the icebreaker's house, from the main deck up: the mess and the changing room, the hospital, the frozen storey, the officers, the captain, the
bridge (build_icebreaker.py; the rooms and what each is to tell are in icebreaker_lines.DECKS). What is under it, aft and on deck is icebreaker_below.py's.

Whoever could walk packed, and left by the boats with what he could drag. Seven stayed, for the sake of four who could not get up, and lived on the hospital's storey,
where the mess is under them and the stove's pipe came by. Everything is where it was put: they had time, and were tidy. Since then it froze.

To be counted, and nothing else in here: seven chairs at the one table laid, and six bowls (MESS); the seventh bowl, by the bedding on the bridge (NEST); four beds, four
glasses of water (WARD). ``check`` counts them. No other chair of that kind is left in her, nor another bowl, and no other table wears any crockery.

She has no power: no lamp burns, and by day the light comes in at the windows. So what tells something stands where there is one. All her radiators are cold but the one
on the bridge (HOT): that is fed by what is left in the port plant, and gives its heat and a little of the rest; round it lies no frost, as everywhere where a dose is.
"""
from __future__ import annotations

import icebreaker_lines as L
from icebreaker_rooms import A, AIR, CLEAR, DECK, DRIFT, IVORY, NEXT, RED, STORES, Yard, dice, noise
from nbt_writer import FULL_CUBE_BLOCKS, boxes_of, collides, loot_marks, nbt_byte
from room_kit import BARE, SHELF, Rooms

# Boxes in open rooms and behind locks, counted by build_icebreaker.check; where people and infected stand.
BOXES, LOCKED = 29, 4

PLANK, SIDING, TILE, DADO = A + "town_wood_slab", A + "town_wood_siding", A + "clinical_tile", A + "hospital_dado_tile"
ICE, WHITE, SNOW = "minecraft:packed_ice", A + "shore_ice", A + "snow_ground"
HOOK = "minecraft:tripwire_hook"
RACK = "hardware_shelf {} condition=empty"
OUT = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}

# ---- what is counted
MESS = dict(chairs=[(43, 7, "south"), (44, 7, "south"), (45, 7, "south"), (43, 10, "north"), (44, 10, "north"), (45, 10, "north"), (41, 8, "east")],
            bowls=[(x, z) for z in (8, 9) for x in (43, 44, 45)])
WARD = (52, 55, 58, 61)                                         # the beds, and over the head of each its porthole with the glass on the sill
NEST = (41, 29, 7)                                              # the seventh bowl
# ---- the one radiator that is hot: how far its dose goes, and what that is a second right at it. Not up to the roof: there snow lies.
HOT, HOT_RADIUS, HOT_DOSE = (40, 29, 5), 4.4, 0.8
# ---- the hospital's own bed (apoc_medical's, where that is): its head
SURGERY_BEDS = [(43, 13, -8, "west", "apoc_medical:surgery_bed")]
# ---- the locker in the changing room in which a counter was left on. raid's own container, for it always holds that; without raid the locker is one like the others.
COUNTER = (50, 9, -3)
OTHER_MODS = [(*COUNTER, {"Name": "apoc_raid:loot_container", "Properties": {"facing": "east", "look": "locker"}},
               {"type": "apoc_facility:counter_locker", "components": {"apoc_raid:loot": {"base": 12}}})]

# Who holds the fore half: two epochs in three what is infected, one in three eight bandits (raid's occupation apoc_facility:icebreaker). Aft of the waist it does not matter.
SHIP = A + "icebreaker"
INFECTED = {"occupation": SHIP, "side": "infected"}
BANDIT = {"pool": "apoc_mobs:bandits/strongpoint", "count": 1, "occupation": SHIP, "side": "bandits"}
PATIENTS = [(x + 1, 13, -12, {**INFECTED, "count": 1, "radius": 1}) for x in WARD]
SENTRIES = [(58, 9, 0), (47, 9, 5), (68, 13, -3), (48, 21, -1), (47, 29, 1),   # the passage by the door, the mess, the hospital, the ice room, the bridge
            (37, 9, -8), (24, 9, 1),                                # on the foredeck, where doors and steps keep the snow off
            (39, -1, 0)]                                            # in the fore hold, by its door
STRAY = [(72, 9, -3, {**INFECTED, "count": [1, 2], "radius": 3, "chance": 0.4})]   # at the after end of the main deck's passage, sometimes
MARKERS: list = PATIENTS + STRAY + [(*at, BANDIT) for at in SENTRIES]


# ------------------------------------------------------------------------------------------------------------------------ walls and floors

def storey(key: str):
    return next(s for s in L.HOUSE if s[0] == key)


def lining(w: Yard) -> None:
    """Her outer walls are red all through: inside they are faced with what the other walls are, a block thick. Before a window and a door it is left out, so that every
    porthole stands in a deep sill."""
    for key, x0, x1, half, floor, roof in L.HOUSE[:-1]:
        # There is no room for it on the stairs: on the captain's storey they are as red as outside.
        wells = {(x, z) for a, b, stops in L.STAIRS.values() if stops[-1][0] > floor for x in range(a, a + 5) for z in range(b, b + 5)}
        for x, z in ((x, z) for x in range(x0 + 1, x1) for z in range(-half + 1, half) if (x, z) not in wells):
            out = [(x + a, z + b) for a, b in NEXT if x + a in (x0, x1) or abs(z + b) == half]
            for y in range(floor + 1, roof) if out else ():
                if w.at(x, y, z) == AIR and all(w.at(a, y, b) in (RED, IVORY) for a, b in out):
                    w.set(x, y, z, IVORY)


def clad(w: Yard, x0: int, x1: int, z0: int, z1: int, y: int, *names: str) -> None:
    """The walls round a room, whose inside this is, of something else than ivory: ``names`` from the floor up, the last as high as it goes."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            for k in range(4):
                if w.at(x, y + k, z) in FULL_CUBE_BLOCKS:
                    break
                for a, b in NEXT:
                    if w.at(x + a, y + k, z + b) == IVORY:
                        w.set(x + a, y + k, z + b, names[min(k, len(names) - 1)])


def floor(w: Yard, x0: int, x1: int, z0: int, z1: int, y: int, name: str, **props) -> None:
    """Lays ``name`` where one stands at ``y``."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if w.at(x, y, z) not in FULL_CUBE_BLOCKS:
                w.set(x, y - 1, z, name if ":" in name else A + name, props)


def faces(w: Yard) -> None:
    """Each storey is told by its walls: the main deck plain, the hospital's green and white tiles, wooden wainscot where the officers were, and the crew's plain again."""
    clad(w, 40, 48, -12, -2, 9, TILE)
    clad(w, 61, 65, 3, 12, 9, TILE)
    for x0, x1, z0, z1 in ((40, 47, -12, -3), (51, 62, -12, -6), (64, 74, -12, -6), (49, 73, -4, -2), (49, 50, -4, 9), (72, 73, -4, 7), (61, 65, 0, 7)):
        clad(w, x0, x1, z0, z1, 13, DADO, TILE)
    for x0, x1, z0, z1 in ((40, 47, -1, 12), (52, 74, 9, 12)):
        clad(w, x0, x1, z0, z1, 13, SIDING, IVORY)
    for x0, x1, z0, z1 in ((54, 60, -9, -3), (62, 67, -9, -3), (54, 68, -1, 1)):
        clad(w, x0, x1, z0, z1, 21, SIDING, IVORY)
    for x0, x1, z0, z1 in ((41, 53, 3, 9), (41, 59, 0, 1)):
        clad(w, x0, x1, z0, z1, 25, SIDING, IVORY)
    # Linoleum where one lived and worked, boards where one could afford them. The hull's own plate is left where one went in boots.
    for x0, x1, z0, z1, y in ((40, 53, 0, 12, 9), (40, 47, -1, 12, 13), (52, 58, -9, -2, 25)):
        floor(w, x0, x1, z0, z1, y, "cleanroom_floor_tile")
    # Over the central control, shut in as that is, the galley and the changing room have the same hard floor all through.
    for x0, x1, z0, z1 in ((40, 48, -12, -2), (50, 62, -12, -3)):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                w.set(x, 8, z, A + "reinforced_architectural_floor")
    for x0, x1, z0, z1, y in ((41, 46, -9, -3, 17), (48, 51, -9, -3, 17), (56, 63, -9, -6, 17), (65, 71, -9, -6, 17), (41, 53, 3, 9, 17), (61, 71, 0, 9, 17)):
        floor(w, x0, x1, z0, z1, y, "deck_plate")
    for x0, x1, z0, z1, y in ((52, 74, 9, 12, 13), (54, 60, -9, -3, 21), (62, 67, -9, -3, 21), (41, 53, 3, 9, 25)):
        floor(w, x0, x1, z0, z1, y, PLANK, type="double")
    # And under the officers' walls, or the crew's ceilings are pieced together.
    for x in range(56, 69):
        for z in range(-9, -5):
            if w.at(x, 20, z) != PLANK:
                w.set(x, 20, z, PLANK, {"type": "double"})


def sills(w: Yard) -> None:
    """Frost on the sills, where nothing stands on them."""
    for key, x0, x1, half, floor, _ in L.HOUSE[:-1]:
        for x in range(x0 + 1, x1):
            for z in range(-half + 1, half):
                if (x in (x0 + 1, x1 - 1) or abs(z) == half - 1) and w.at(x, floor + 2, z) == AIR and w.at(x, floor + 1, z) in FULL_CUBE_BLOCKS and not near_hot(x, floor + 2, z) and dice(x, floor, z, 61).random() < 0.6:
                    w.put(DRIFT, x, floor + 2, z, layers="2" if dice(x, floor, z, 62).random() < 0.25 else "1")


def rime(w: Yard, x0: int, x1: int, z0: int, z1: int, y: int, thick: float, hang: float = 0.12) -> None:
    """Frost on a floor along its walls and icicles from its ceiling, both in lumps; neither near what is hot."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if near_hot(x, y, z) or w.at(x, y, z) in FULL_CUBE_BLOCKS or (x, y, z) in BY_ICE or any(abs(x - a) < 2 and y == b and abs(z - c) < 2 for a, b, c, *_ in MARKERS):
                continue
            by_wall = any(w.at(x + a, y, z + b) in FULL_CUBE_BLOCKS for a, b in NEXT)
            deep = noise(x, z, 4, y) + (0.08 if by_wall else -0.12)
            if thick and w.at(x, y, z) == AIR and w.at(x, y - 1, z) != PLANK and w.at(x, y - 1, z) in FULL_CUBE_BLOCKS and deep > 1 - thick:
                w.put(DRIFT, x, y, z, layers="2" if deep > 1.25 - thick else "1")
            top = y + 1
            while w.at(x, top + 1, z) == AIR:
                top += 1
            if w.at(x, top, z) == AIR and w.at(x, top + 1, z) in FULL_CUBE_BLOCKS and dice(x, y, z, 63).random() < hang * (2 if by_wall else 1):
                w.put("icicles", x, top, z, dice(x, y, z, 64).choice(("north", "east")), size=dice(x, y, z, 65).choice(("small", "small", "medium")))


# Before and behind the doors that stand in ice: whoever cut his way in has to get in.
BY_ICE = {(x, 17, z + k) for x, z, kind in DECK["H3"]["doors"] if kind == "ice" for k in (-1, 1)}


def near_hot(x: int, y: int, z: int, more: float = 0.8) -> bool:
    return sum((a - b) ** 2 for a, b in zip((x, y, z), HOT)) <= (HOT_RADIUS + more) ** 2


# ------------------------------------------------------------------------------------------------------------------------ what comes again

def bench(r: Rooms, y: int, x0: int, z0: int, x1: int, z1: int, ends: str = "x") -> None:
    """A ship's table: thick boards on two solid ends, made fast to the deck. Whatever stands on it stands on it, not a hand over it."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            end = x in (x0, x1) if ends == "x" else z in (z0, z1) if ends == "z" else True
            r.set(PLANK, x, y, z, None, type="double" if end else "top")


def berth(r: Rooms, y: int, x: int, z: int, head: str, bedding: str | None = "futon") -> None:
    """A built-in bunk with drawers under it, its head to ``head`` at (x, z); with its bedding, or bare."""
    a, b = OUT[head]
    for k in (0, 1):
        r.set(PLANK, x - k * a, y, z - k * b, None, type="double")
    if bedding:
        r.put(f"{bedding} {OPPOSITE[head]}", x - a, y + 1, z - b)


OPPOSITE = {"north": "south", "south": "north", "east": "west", "west": "east"}


def left(r: Rooms, y: int, *things: tuple) -> None:
    """Small things that were left: (what, x, z, facing)."""
    for thing, x, z, facing in things:
        r.set("left_behind", x, y, z, facing, thing=thing)


def dark(r: Rooms, y: int, places, name: str = "industrial_lamp") -> None:
    """Lamps nobody can turn on any more."""
    r.lamps(y, places, off=places, name=name)


def cold(r: Rooms, y: int, *places: tuple) -> None:
    """Radiators nothing comes to: (x, z, facing), or with "broken" behind it one the frost burst."""
    for x, z, facing, *burst in places:
        r.set("radiator", x, y, z, facing, state=burst[0] if burst else "off")


# ------------------------------------------------------------------------------------------------------------------------ the main deck

def changing_room(w: Yard, r: Rooms) -> None:
    """X 50..62, Z -12..-3, feet at 9: in from the gangway. Everybody's boots stood on these racks, his coat over them on its hook; all that is left is what one wore
    indoors, put off in rows where they sat down to lace up. In the corner locker somebody forgot to turn a counter off."""
    y = 9
    r.plan(50, y, -12, """
        h . h h . . . . . . . . h
        . . . . . . . . . . b . h
        h . b b . . . . . . b . h
        h . b b . . . . . . b . h
        . . . . . . . . . . b . h
        . . . . . . . . . . . . h
        k . b b . . . . . e e . .
        k . b b . . . . . e e . L
        k . . . . . . . . e e . M
        G . c c . . . . . . . . .
    """, {"h": "hardware_shelf east condition=empty", "k": "hardware_shelf east condition=empty", "b": "mess_bench east", "e": "industrial_shelf east condition=empty x2", "c": "clothing_rack north",
          "L": ("crew_locker west", loot_marks(base=13)), "M": ("crew_locker west", loot_marks(base=15)), "G": ("crew_locker east", loot_marks(base=12))})
    for z in (-10, -9, -6, -5, -4):
        r.set(HOOK, 50, y + 1, z, "east")
    for z in range(-12, -6):
        r.set(HOOK, 62, y + 1, z, "west")
    for x in (52, 53):
        r.set(HOOK, x, y + 1, -12, "south")
    left(r, y, *(("indoor_shoes", x, z, f) for x, z, f in ((51, -10, "west"), (51, -9, "west"), (54, -10, "east"), (54, -9, "west"), (54, -5, "east"), (61, -11, "east"), (61, -9, "west"),
                                                             (61, -8, "east"), (59, -10, "west"), (51, -5, "west"))), ("glove", 53, -11, "north"), ("umbrella", 61, -3, "north"))
    r.set("bunker_wall_clock", 59, y + 2, -3, "north", state="off")
    r.set("military_bulletin_board", 54, y + 1, -3, "north")
    r.set("fire_extinguisher", 60, y + 1, -3, "north")
    r.set("life_ring_cabinet", 59, y + 1, -12, "south")
    r.set("wall_vent", 62, y + 2, -4, "west")
    dark(r, y + 2, [(53, -7), (57, -9), (57, -5), (61, -10)])
    r.tray(y + 2, 56, -12, -3, along="z")
    # Blown in at the door each time it opened.
    for x, z, n in ((56, -12, 2), (58, -12, 3), (55, -12, 1), (56, -11, 1), (57, -11, 1), (58, -11, 2), (59, -11, 1), (57, -10, 1), (58, -10, 1), (56, -9, 1)):
        r.put(f"snow_drift layers={n}", x, y, z)


def mess(w: Yard, r: Rooms) -> None:
    """X 40..53, Z 0..12, feet at 9: long tables made fast to the deck, and not a chair at them but at the one by the window, where seven still ate."""
    y = 9
    bench(r, y, 42, 2, 45, 3)
    bench(r, y, 49, 5, 52, 6)
    bench(r, y, 48, 10, 51, 11)
    bench(r, y, 42, 8, 45, 9)
    for x, z, facing in MESS["chairs"]:
        r.set("folding_chair", x, y, z, facing, mark="none")
    for x, z in MESS["bowls"]:
        r.set("left_behind", x, y + 1, z, "south" if z == 8 else "north", thing="bowl")
    # Where one took one's food, and gave back the tray; the bill of the day it was last written.
    for x in (47, 48):
        r.put("canteen_counter south", x, y, 0)
    r.put("water_dispenser_military south", 49, y, 0)
    r.put("standing_board south text=0", 46, y, 1)
    for x, what in ((51, SHELF), (52, SHELF)):
        r.put(what.format("south"), x, y, 0)
    r.put("mall_trash_bin west", 53, y, 3)
    r.put("tv_old west", 53, y, 9)
    r.put("cubicle_partition west", 53, y, 12)
    r.put("photocopier west", 53, y, 11)
    cold(r, y, (40, 3, "east"), (40, 9, "east"), (44, 12, "north"), (50, 12, "north"))
    r.set("bunker_wall_clock", 41, y + 2, 0, "south", state="off")
    r.set("mall_wayfinding_sign", 53, y + 1, 2, "west", symbol="food")
    r.set("military_bulletin_board", 53, y + 1, 5, "west")
    r.set("broadcast_speaker", 53, y + 2, 7, "west", state="off")
    r.set("fire_extinguisher", 40, y + 1, 0, "south")
    dark(r, y + 2, [(43, 2), (44, 8), (50, 5), (49, 10)], "mall_ceiling_light")
    for x in (47,):
        r.tray(y + 2, x, 0, 12, along="z")


def galley(w: Yard, r: Rooms) -> None:
    """X 40..48, Z -12..-2, feet at 9: scrubbed and put away. On the range is a black ring where the big pot stood; that was taken along."""
    y = 9
    r.plan(40, y, -12, """
        k k s s k k k . F
        k . . . . . . . F
        . . . . . . . . H
        . . . . . . . . H
        . . . . . . . . .
        . . v P P v . . .
        . . n n n n . . H
        H . . . . . . . H
        H . . . . . . . H
        H . . . . . . . .
        . . . . . . . . w
    """.replace("F", ".", 0).replace("k . . . . . . . F", "k . . . . . . . ."), {
        "k": "kitchen_counter south", "s": "kitchen_sink south", "F": ("home_fridge west", loot_marks(base=12)), "H": "supermarket_shelf west condition=empty x2",
        "v": "kitchen_stove north", "P": "canteen_counter north", "n": "kitchen_counter south", "w": "mall_trash_bin west"})
    for x in (43, 44):
        r.set("ash_scorch_decal", x, y + 1, -7, "north", face="floor")
    for x in range(42, 46):
        for z in (-7, -6):
            r.set("vent_duct", x, y + 2, z, "east")
    for x in (42, 45):
        r.set("vent_grate", x, y + 2, -8, "north")
    r.set("bunker_wall_clock", 45, y + 2, -12, "south", state="off")
    r.set("fire_extinguisher", 48, y + 1, -3, "west")
    r.set("electric_breaker", 40, y + 1, -10, "east", state="off")
    r.set("bunker_wall_pipes", 42, y + 2, -12, "south")
    r.set("bunker_wall_pipes", 43, y + 2, -12, "south")
    r.put("bath_bucket north", 40, y, -10)
    r.put("rice_sack east layers=1", 40, y, -2)
    dark(r, y + 2, [(43, -10), (43, -4), (47, -5)])


def hatch(w: Yard) -> None:
    """Between the galley and the mess, a counter to hand things over."""
    for x in range(42, 46):
        w.put("canteen_counter", x, 9, -1, "south")
        w.set(x, 10, -1, AIR)


def baggage(w: Yard, r: Rooms) -> None:
    """X 64..74, Z -12..-6, feet at 9: everybody was let take what he could drag. What he could not he stood here, against his coming back for it."""
    y = 9
    r.plan(64, y, -12, """
        p p p p p p . p p p p
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        . c c . t . . . q . p
        . . . . . . . . . . p
        F X . . . . . . . . p
    """, {"p": PLANK + " type=double", "c": "crate_stack south", "t": "tv_old south", "q": "paper_box_stack west",
          "F": ("steel_footlocker north", loot_marks(base=15)), "X": ("cardboard_boxes north", loot_marks(base=13))})
    r.put("bicycle south", 66, y, -10)
    r.put("low_table south", 69, y, -10)
    r.put("milk_can south lies=standing", 72, y, -10)
    r.put("left_suitcase south", 73, y, -10, loot_marks(base=17))
    # On the shelves and on the floor, in rows, each man's things together.
    left(r, y + 1, *((t, 64 + k, -12, "south") for k, t in enumerate(("bedding", "travel_bag", "sewing_box", "rucksack", "satchel", "travel_bag")) if t),
         *((t, 71 + k, -12, "south") for k, t in enumerate(("rucksack", "blanket", "doll", "travel_bag"))), ("satchel", 74, -8, "west"), ("bedding", 74, -7, "west"), ("travel_bag", 74, -6, "west"))
    left(r, y + 1, ("rucksack", 65, -8, "south"), ("photograph", 66, -8, "south"))
    left(r, y, ("travel_bag", 64, -10, "south"), ("satchel", 68, -10, "south"), ("trainers", 64, -11, "north"), ("bedding", 71, -10, "south"), ("lantern", 70, -10, "south"),
         ("travel_bag", 64, -8, "south"), ("umbrella", 67, -8, "south"), ("sun_hat", 70, -8, "south"), ("rucksack", 71, -8, "south"), ("travel_bag", 69, -8, "south"), ("yellow_cap", 73, -8, "south"),
         ("sandals", 66, -6, "north"), ("sewing_box", 67, -6, "north"))
    r.set("port_wayfinding_sign", 72, y + 1, -6, "north", symbol="cargo")
    r.set("wall_vent", 68, y + 2, -6, "north")
    r.set("bunker_wall_clock", 66, y + 1, -6, "north", state="off")
    dark(r, y + 2, [(66, -9), (72, -9)])


def washroom(w: Yard, r: Rooms) -> None:
    """X 61..65, Z 3..12, feet at 9: every tap was left open a little, so that the pipes should not burst. They ran till they stood still."""
    y = 9
    for z in (5, 7):                                            # between the closets
        for x in (64, 65):
            r.set(TILE, x, y, z, None)
            r.set(TILE, x, y + 1, z, None)
    for x in (61, 62, 64, 65):                                  # the showers are behind a wall
        for k in range(3):
            r.set(TILE, x, y + k, 9, None)
    r.set(TILE, 63, y + 2, 9, None)
    for z in (4, 6, 8):
        r.put("toilet_home west", 65, y, z)
    for z in (4, 5, 6, 7):
        r.put("barracks_washbasin east", 61, y, z)
        r.set("bunker_wall_pipes", 61, y + 2, z, "east")
        r.set("icicles", 61, y + 1, z, "east", size=("medium", "large", "medium", "large")[z - 4])
    for x in (61, 65):
        for z in (10, 11, 12):
            r.set("bunker_wall_pipes", x, y + 2, z, "east" if x == 61 else "west")
            r.set("icicles", x, y + 1, z, "east", size="large" if z != 11 else "medium")
    r.put("bathtub_home north", 63, y, 12)
    r.put("bath_bucket north", 61, y, 12)
    r.put("snow_drift layers=2", 61, y, 11)
    r.put("snow_drift layers=1", 65, y, 12)
    r.put("caution_a_frame north", 62, y, 8)
    dark(r, y + 2, [(63, 6), (63, 11)])


def main_passage(w: Yard, r: Rooms) -> None:
    """X 55..74, feet at 9, round the two stairs: buckets, rope and boards at hand, as for a fire."""
    y = 9
    r.put("mess_bench south", 60, y, -1)
    r.put("mess_bench south", 61, y, -1)
    r.put(BARE.format("north") + " x2", 60, y, 1)
    r.put("bath_bucket north", 61, y, 1)
    r.put("bath_bucket east", 65, y, 1)
    r.put("water_jerrycan north", 64, y, 1)
    for x, z, f in ((59, -1, "south"), (62, -1, "south"), (58, 1, "north"), (67, -2, "north"), (72, -4, "south")):
        r.set("bunker_wall_pipes", x, y + 2, z, f)
    r.put("crate_stack south x2", 66, y, -4)
    r.put("coiled_mooring_rope south", 67, y, -4)
    r.put("coiled_mooring_rope north", 69, y, -2)
    r.put("fishing_net_pile north", 70, y, -2)
    r.put(SHELF.format("north") + " x2", 68, y, -2)
    r.put("stretcher west", 68, y, -4)
    r.set("fire_extinguisher", 64, y + 1, -4, "south")
    r.set("life_ring_cabinet", 67, y + 1, -4, "south")
    r.set("mall_wayfinding_sign", 55, y + 1, 1, "north", symbol="food")
    r.set("hospital_wayfinding_sign", 71, y + 1, 1, "west", symbol="clinic")
    r.set("bunker_wall_clock", 65, y + 1, -1, "west", state="off") if w.at(66, 10, -1) in FULL_CUBE_BLOCKS else None
    r.tray(y + 2, 0, 56, 65)
    r.tray(y + 2, -3, 64, 74)
    dark(r, y + 2, [(58, -1), (69, -4)])


# ------------------------------------------------------------------------------------------------------------------------ the hospital's storey

def theatre(w: Yard, r: Rooms) -> None:
    """X 40..47, Z -12..-3, feet at 13: covered up and in order; the table has only to be swept."""
    y = 13
    r.put("bed west", 43, y, -8)
    r.set("surgical_lamp", 43, y + 2, -8, "north", state="off")
    r.set("surgical_lamp", 44, y + 2, -8, "north", state="off")
    r.plan(40, y, -12, """
        a a . g g . s s
        . . . . . . . .
        . . . . . . . .
        g . m . i . . .
        g . . # # . . f
        . . . . . . . c
        o . . . . . . .
        o . . . . . . .
        . . . . . . . .
        . S S . . B d .
    """, {"a": "autoclave_sterilizer south", "g": "pharmacy_glass_cabinet south condition=empty", "s": "scrub_sink south", "m": "vital_monitor south state=off", "i": "iv_stand south",
          "f": "cryo_dewar west", "c": ("crash_cart west", loot_marks(base=18)), "o": "wheeled_gurney east", "S": SHELF.format("north") + " x2", "B": "biohazard_bin north", "d": "clothing_rack north"})
    r.set("xray_lightbox", 47, y + 1, -6, "west", state="off")
    r.set("xray_lightbox", 47, y + 1, -5, "west", state="off")
    r.set("bunker_wall_clock", 43, y + 1, -3, "north", state="off")
    cold(r, y, (45, -12, "south")) if w.free(45, y, -12) else None
    r.put("medical_screen east", 45, y, -5)


def ward(w: Yard, r: Rooms) -> None:
    """X 51..62, Z -12..-6, feet at 13: four who could not be carried. Each has a window, and on its sill his water and his tablets. They are still here, each by his bed."""
    y = 13
    for x in WARD:
        r.put("ward north", x, y, -12)
        r.set("offering_set", x, y + 1, -13, "south", kind="cup")
    r.put("iv_stand south", 54, y, -11)
    r.put("iv_stand south", 57, y, -11)
    # Where whoever had the watch sat, with a lamp and a blanket; what was washed and dried again each day.
    r.plan(51, y, -9, """
        . . . . . . . . . . . w
        S . . . . . . . . . . .
        S . D . . . . . . . . L
        S . . . . . . . . l . L
    """, {"S": SHELF.format("east") + " x2", "D": "office_desk north", "w": "wheelchair west", "L": SHELF.format("west") + " x2", "l": "laundry_rack north"})
    r.put("swivel_chair south", 53, y, -8)
    r.put("medicine_cabinet north", 54, y, -6, loot_marks(base=16))
    r.put("bath_bucket north", 58, y, -6)
    r.put("water_jerrycan north", 59, y, -6)
    r.put("water_jerrycan east", 53, y, -6)
    r.set("left_behind", 52, y, -7, "east", thing="blanket")
    r.set("bunker_wall_clock", 54, y + 1, -6, "north", state="off")
    r.set("military_bulletin_board", 53, y + 1, -6, "north")
    r.set("hospital_wayfinding_sign", 58, y + 1, -6, "north", symbol="clinic")
    dark(r, y + 2, [(54, -9), (60, -9)], "mall_ceiling_light")


def pharmacy(w: Yard, r: Rooms) -> None:
    """X 64..74, Z -12..-6, feet at 13: one was seen to at the desk aft, and given his iodine over the counter. The glass cabinets were gone through long ago, drawer by
    drawer; what is left is in the four behind the counter."""
    y = 13
    r.plan(64, y, -12, """
        b g C g n . . D . s s
        w . . . n . . . . . .
        w . . . n . . . . . .
        M . . . n . . . . . u
        m . . . n . . . . . u
        w . . . n . . . . . .
        . R G . . . . . . h .
    """, {"C": ("medicine_cabinet south", loot_marks(base=18)), "m": ("medicine_cabinet east", loot_marks(base=18)), "b": "paper_box_stack south",
          "w": "pharmacy_glass_cabinet east condition=empty", "G": "pharmacy_glass_cabinet north condition=empty", "M": ("pharmacy_glass_cabinet east condition=stocked", loot_marks(base=20)), "R": ("medical_refrigerator north", loot_marks(base=20)),
          "g": "pharmacy_glass_cabinet south condition=empty", "n": "reception_counter east", "D": "office_desk south", "s": "scrub_sink south", "u": "wheeled_gurney west", "h": "medical_screen north"})
    r.put("swivel_chair north", 71, y, -11)
    r.put("lab_microscope_set east", 68, y + 1, -10)
    r.put("vital_monitor west state=off", 74, y, -7)
    r.set("hospital_wayfinding_sign", 68, y + 2, -6, "north", symbol="pharmacy") if w.free(68, y + 2, -6) else None
    r.set("xray_lightbox", 73, y + 1, -6, "north", state="off")
    r.set("bunker_wall_clock", 66, y + 2, -6, "north", state="off")
    r.set("biohazard_bin", 74, y, -6, "west")
    r.set("scattered_papers", 71, y, -10, "north")
    dark(r, y + 2, [(66, -9), (72, -9)], "mall_ceiling_light")


def video_room(w: Yard, r: Rooms) -> None:
    """X 40..47, Z -1..12, feet at 13: the evening's film, half seen. A corner of mats to sit on, a low table, tangerines."""
    y = 13
    for x in range(40, 45):
        for z in range(-1, 4):
            r.set("tatami", x, y, z, None)
    r.put("tv_old south", 42, y + 1, -1)
    r.put("low_table south", 42, y + 1, 1)
    for x, z, f in ((41, 1, "east"), (43, 1, "west"), (41, 3, "north"), (43, 3, "north")):
        r.set("floor_cushion", x, y + 1, z, f)
    r.set("offering_set", 44, y + 1, 0, "west", kind="tangerines")
    left(r, y + 1, ("blanket", 40, 3, "east"))
    left(r, y, ("indoor_shoes", 45, 1, "west"), ("indoor_shoes", 45, 2, "west"), ("indoor_shoes", 43, 4, "north"))
    r.plan(40, y, 5, """
        S . . . . . . .
        S . m m m . . .
        S . . . . . . .
        . . . . . . . V
        . . m m m . . .
        c . . . . . . P
        c . . . . . . P
        . . . t . . . .
    """, {"S": SHELF.format("east") + " x2", "m": "waiting_bench north", "V": ("vending_machine west state=off", loot_marks(base=12)), "c": "crate_stack east", "P": "pachinko_machine west state=off", "t": "barber_chair north"})
    r.put("planter west", 47, y, 3)
    r.set("bunker_wall_clock", 45, y + 1, -1, "south", state="off")
    r.set("broadcast_speaker", 40, y + 2, 4, "east", state="off")
    r.set("military_bulletin_board", 47, y + 1, 0, "west")
    cold(r, y, (40, 8, "east"), (42, 12, "north"))
    dark(r, y + 2, [(44, 6), (44, 10)], "mall_ceiling_light")


def library(w: Yard, r: Rooms) -> None:
    """X 52..74, Z 9..12, feet at 13: a long row of windows and the ship's books between them. Every shelf has its ledge; not one has come down in all that ice."""
    y = 13
    def case(x: int, *zs: int) -> None:
        for z in zs:
            for k in (0, 1):
                r.set("minecraft:bookshelf", x, y + k, z, None)
            r.set(PLANK, x, y + 2, z, None, type="bottom")
    case(56, 9, 10)
    case(59, 11, 12)
    case(61, 9)
    case(66, 11, 12)
    case(67, 9, 10)
    case(74, 9, 10)
    r.put("steel_bookshelf west condition=stocked", 74, y, 11, loot_marks(base=14))
    for x0, x1 in ((53, 54), (62, 64), (69, 71)):                # benches under the windows
        for x in range(x0, x1 + 1):
            r.set(PLANK, x, y, 12, None, type="bottom")
    r.put("office_desk north", 64, y, 10)
    r.put("swivel_chair south", 64, y, 9)
    r.put("tactical_map_table east", 54, y, 10)
    left(r, y, ("notebook", 60, 9, "south"), ("photograph", 68, 9, "south"))
    r.set("bunker_wall_clock", 66, y + 1, 9, "south", state="off")
    cold(r, y, (57, 12, "north"), (68, 12, "north"))
    dark(r, y + 2, [(54, 11), (63, 10), (70, 11)], "mall_ceiling_light")


def laundry(w: Yard, r: Rooms) -> None:
    """X 61..65, Z 0..7, feet at 13: overalls hung up to dry over the passage's warm pipes, and dry they are."""
    y = 13
    for z in (1, 3, 5):
        r.put("laundry_rack east", 61, y, z)
    r.put("laundry_rack west", 65, y, 2)
    for z in (4, 6):
        r.put("clothing_rack west", 65, y, z)
    r.put("scrub_sink south", 65, y, 0)
    r.put("bathtub_home south", 61, y, 0)
    r.put("bath_bucket east", 61, y, 6)
    r.put("folding_table west", 65, y, 7)
    for x in range(61, 66):
        r.set("steel_cable", x, y + 2, 4, "east", height="2", rise="0")
    for z in (1, 2, 6):
        r.set("bunker_wall_pipes", 61, y + 2, z, "east")
        r.set("bunker_wall_pipes", 65, y + 2, z, "west")
    dark(r, y + 2, [(63, 2), (63, 6)])


def hospital_passage(w: Yard, r: Rooms) -> None:
    """X 49..73, Z -4..-2, and the two legs down to the library, feet at 13. The ward's door is tied from outside, not so that it would hold anybody who can think."""
    y = 13
    r.put("medical_screen south", 54, y, -4)
    r.put("medical_screen south", 58, y, -4)
    for x, facing, rise in ((55, "west", 2), (56, "east", 0), (57, "east", 2)):
        w.put("steel_cable", x, y + 1, -4, facing, height="0", rise=str(rise))
    r.put("waiting_bench south", 59, y, -4)
    r.put("water_jerrycan south", 53, y, -4)
    r.put("bath_bucket south", 52, y, -4)
    r.put("wheelchair west", 51, y, -4)
    r.put("waiting_bench north", 53, y, -2)
    r.put("waiting_bench north", 54, y, -2)
    r.put(BARE.format("north") + " x2", 57, y, -2)
    r.put("stretcher west", 64, y, -2)
    r.put("crate_stack south", 65, y, -4)
    r.put("paper_box_stack south", 64, y, -4)
    r.put("waiting_bench south", 72, y, -4)
    r.put("medical_screen south", 73, y, -4)
    r.put("water_dispenser_military west", 73, y, 0)
    r.put(SHELF.format("west") + " x2", 73, y, 4)
    r.put("planter east", 49, y, 0)
    r.put("waiting_bench east", 49, y, 2)
    r.put("waiting_bench east", 49, y, 3)
    r.put(SHELF.format("west") + " x2", 50, y, 7)
    r.set("hospital_wayfinding_sign", 61, y + 1, -4, "south", symbol="clinic")
    r.set("hospital_wayfinding_sign", 66, y + 1, -4, "south", symbol="pharmacy")
    r.set("fire_extinguisher", 59, y + 1, -2, "north")
    r.set("bunker_wall_clock", 73, y + 1, 2, "west", state="off")
    r.set("military_bulletin_board", 49, y + 1, 3, "east")
    for x in (52, 60, 69):
        r.set("bunker_wall_pipes", x, y + 2, -2, "north")
    r.tray(y + 2, -3, 50, 72)
    r.tray(y + 2, 49, -1, 9, along="z")
    dark(r, y + 2, [(55, -4), (65, -2), (73, 3)], "mall_ceiling_light")


# ------------------------------------------------------------------------------------------------------------------------ the frozen storey

def daylight(w: Yard) -> None:
    """What of the passages would else be as black at noon as the holds: a porthole at an end, and panes between rooms that have windows and what has none."""
    for x, y, z, inwards, deep in ((39, 18, 0, "east", 1), (73, 18, -4, "west", 1), (76, 10, -4, "west", 1), (69, 22, 1, "west", 1), (39, 26, 1, "east", 1), (76, 14, -3, "west", 2)):
        a, b = OUT[inwards]
        w.put("porthole", x, y, z, inwards, lid="open")
        for k in range(1, deep + 1):
            w.set(x + k * a, y, z + k * b, AIR)
    w.put("porthole", 62, 10, 14, "north", lid="open")           # the washroom's
    for x in (59, 60):                                          # whoever had the watch looked in on the four from outside
        w.put("window_sliding", x, 14, -5, "south", condition="whole")
    for x in (64, 65):                                          # and the laundry has its light from the library
        w.put("window_sliding", x, 14, 8, "south", condition="whole")


def river(w: Yard) -> None:
    """The crew's passage, X 41..72, feet at 17. The pipe over the bend burst, and ran for a day: down the wall there, both ways along the deck, and against three doors till
    they stood in it up to the lintel. Through the deck, too: from the hospital's ceiling it hangs."""
    y = 17
    for x, z in crew_way(w):
        n = noise(x, z, 4, 171)
        w.set(x, y - 1, z, WHITE if n > 0.6 or n > 0.42 and any(w.at(x + a, y, z + b) in FULL_CUBE_BLOCKS for a, b in NEXT) else ICE)
    for x in (53, 54, 55):
        for k in range(3):
            w.put("ice_fall", x, y + k, -4, "south")


def crew_way(w: Yard) -> list[tuple[int, int]]:
    return sorted({(x, z) for _, x0, x1, z0, z1, kind, _ in DECK["H3"]["rooms"] if kind == "way" for x in range(x0, x1 + 1) for z in range(z0, z1 + 1) if w.at(x, 17, z) not in FULL_CUBE_BLOCKS})


def banks(w: Yard) -> None:
    """Under where it came down it lies deepest, and falls off to both sides, deeper along the walls; one can go over all of it. None before a door that is used."""
    y = 17
    used = {(x + a, z + b) for x, z, kind in DECK["H3"]["doors"] if kind == "door" for a, b in ((0, 0), *NEXT)} | {(x, z) for x in (55, 56, 57) for z in (1, 2)}
    for x, z in crew_way(w):
        if w.at(x, y, z) != AIR or (x, z) in used or (x, y, z) in BY_ICE:
            continue
        far = min(abs(x - a) + abs(z - b) for a, b in ((53, -3), (54, -3), (55, -3)))
        by_wall = any(w.at(x + a, y, z + b) in FULL_CUBE_BLOCKS for a, b in NEXT)
        high = round(9.5 - 1.9 * far + (2.5 if by_wall else -0.5) + 5 * (noise(x, z, 3, 172) - 0.5)) if far < 7 else round(4.5 * noise(x, z, 3, 172)) if by_wall else 0
        if high >= 8:
            w.set(x, y, z, ICE)
        elif high > 0:
            w.put(DRIFT, x, y, z, layers=str(high))


def crew_passage(w: Yard, r: Rooms) -> None:
    """What stands frozen into it."""
    y = 17
    for x, z, f in ((42, 1, "north"), (43, 1, "north"), (56, -2, "north"), (58, -2, "north"), (60, -2, "north"), (62, -2, "north"), (65, -4, "south"), (66, -4, "south"), (70, -4, "south"), (71, -4, "south"),
                    (47, -1, "south"), (48, -1, "south")):
        r.set("bunker_wall_pipes", x, y + 2, z, f)
    r.put("mess_bench north", 65, y, -2)
    r.put("mess_bench north", 66, y, -2)
    r.put(SHELF.format("south") + " x2", 70, y, -4)
    r.put("crate_stack north", 71, y, -2)
    r.put("bath_bucket south", 41, y, 0)
    r.put("bath_bucket north", 41, y, 1)
    cold(r, y, (68, -2, "north", "broken"), (54, 1, "north", "broken"))
    r.set("fire_extinguisher", 64, y + 1, -4, "south")
    r.set("life_ring_cabinet", 51, y + 1, 1, "north")
    dark(r, y + 2, [(44, 0), (50, 0), (62, -3), (69, -3)])


def packed(w: Yard, r: Rooms) -> None:
    """X 41..46, Z -9..-3, feet at 17: he had everything tied up and stood it on his bunk, ready. Then his door froze shut from outside; whether he was in or out by then, who
    knows. Through the ice of it one looks straight at the bags."""
    y = 17
    for x in (42, 43, 44, 45):
        r.set(PLANK, x, y, -9, None, type="double")
    left(r, y + 1, ("bedding", 42, -9, "south"), ("travel_bag", 44, -9, "south"), ("rucksack", 45, -9, "south"))
    r.put("left_suitcase south", 43, y + 1, -9, loot_marks(base=20))
    left(r, y, ("work_boots", 43, -8, "south"), ("glove", 44, -8, "south"), ("lantern", 42, -8, "south"))
    r.put("office_desk west", 46, y, -6)
    r.put("swivel_chair east", 45, y, -6)
    r.put(SHELF.format("west") + " x2", 46, y, -4)
    r.put(SHELF.format("west") + " x2", 46, y, -3)
    r.put("clothing_rack east", 41, y, -5)
    r.put("low_table east", 41, y, -3)
    cold(r, y, (41, -7, "east", "broken"))
    r.set("bunker_wall_clock", 46, y + 1, -7, "west", state="off")
    dark(r, y + 2, [(43, -6)])


def unlet(w: Yard, r: Rooms) -> None:
    """X 48..51, Z -9..-3, feet at 17: nobody had this one, that voyage. Boards, and frost on them."""
    y = 17
    for z in (-9, -8, -6, -5):
        r.set(PLANK, 48, y, z, None, type="top")
        r.set(PLANK, 48, y + 2, z, None, type="bottom")
    for k in range(3):
        r.set(SIDING, 48, y + k, -7, None)
    for z, n in ((-9, 2), (-8, 1), (-5, 1)):
        r.put(f"snow_drift layers={n}", 48, y + 1, z)
    cold(r, y, (51, -7, "west", "broken"))
    dark(r, y + 2, [(50, -6)])


def half_packed(w: Yard, r: Rooms) -> None:
    """X 56..63, Z -9..-6, feet at 17: the cupboards are empty and the pictures still up. Whoever it was got no further."""
    y = 17
    berth(r, y, 63, -8, "east", None)
    r.put("tansu south", 59, y, -9, loot_marks(base=20))
    for x in (60, 61):
        r.put(SHELF.format("south"), x, y, -9)
    left(r, y + 1, ("photograph", 60, -9, "south"), ("photograph", 61, -9, "south"), ("blanket", 62, -8, "west"), ("satchel", 63, -8, "west"))
    r.set("briefing_board", 58, y + 1, -9, "south")
    r.set("military_bulletin_board", 63, y + 1, -7, "west")
    r.put("paper_box_stack south", 58, y, -9)
    r.put("office_desk east", 56, y, -8)
    r.put("swivel_chair west", 57, y, -8)
    r.put("steel_bookshelf north condition=empty", 57, y, -6)
    r.put("steel_bookshelf north condition=empty", 56, y, -6)
    left(r, y + 1, ("photograph", 56, -6, "north"))
    left(r, y, ("travel_bag", 61, -8, "south"), ("indoor_shoes", 62, -6, "north"), ("sewing_box", 59, -8, "south"))
    cold(r, y, (63, -6, "west", "broken"))
    dark(r, y + 2, [(60, -7)])


def teacher(w: Yard, r: Rooms) -> None:
    """X 65..71, Z -9..-6, feet at 17: he taught whoever wanted it English, in the evenings, by pictures: whatever aboard had one on it he took down and hung up here, all round."""
    y = 17
    cards = iter((("mall", "food"), ("port", "anchor"), ("port", "crane"), ("mall", "electronics"), ("hospital", "clinic"), ("port", "pier"), ("mall", "anchor_blue"), ("port", "cargo"), ("mall", "parking"),
                  ("hospital", "pharmacy"), ("mall", "anchor_green"), ("port", "customs"), ("mall", "anchor_red")))
    for x, up, z, f in ((66, 2, -9, "south"), (68, 1, -9, "south"), (68, 2, -9, "south"), (69, 1, -9, "south"), (70, 2, -9, "south"), (65, 2, -7, "east"), (65, 1, -7, "east"), (71, 2, -8, "west"),
                        (71, 1, -7, "west"), (71, 2, -7, "west"), (66, 1, -6, "north"), (67, 2, -6, "north"), (70, 2, -6, "north")):
        of, what = next(cards)
        r.set(f"{of}_wayfinding_sign", x, y + up, z, f, symbol=what)
    r.set("military_bulletin_board", 66, y + 1, -9, "south")
    r.put("standing_board south text=1", 67, y, -9)
    r.put("office_desk west", 71, y, -9)
    r.put("steel_footlocker west", 71, y, -6, loot_marks(base=20))
    berth(r, y, 65, -9, "north")
    for x, z in ((67, -7), (69, -7), (70, -8)):
        r.put("bar_stool north", x, y, z)
    left(r, y, ("notebook", 68, -8, "south"))
    r.set("scattered_papers", 69, y, -8, "north")


def shared(w: Yard, r: Rooms) -> None:
    """X 41..53, Z 3..9, feet at 17: two men, one cord across from wall to wall. Forward of it a bunk made up and a desk with nothing on it; aft of it everything the other ever
    brought back from anywhere."""
    y = 17
    for z in range(3, 10):
        r.set("steel_cable", 47, y + 2, z, "south", height="2", rise="0")
    berth(r, y, 42, 9, "west")
    r.put("office_desk east", 41, y, 4)
    r.put("swivel_chair west", 42, y, 4)
    r.put("steel_wardrobe north", 45, y, 9, loot_marks(base=20))
    r.put(SHELF.format("south"), 44, y, 3)
    left(r, y, ("indoor_shoes", 43, 8, "south"))
    cold(r, y, (41, 6, "east", "broken"))
    # And the other's.
    berth(r, y, 53, 8, "east")
    r.plan(48, y, 3, """
        . . S S . c
        . . . . . c
        . . . . . B
        t . . . . B
        . . . . . .
        . . . . # #
        g . q L . .
    """, {"S": SHELF.format("south") + " x2", "c": "crate_stack west", "B": SHELF.format("west") + " x2", "t": "tv_old east", "g": "barber_chair north", "q": "paper_box_stack north", "L": ("steel_footlocker north", loot_marks(base=20))})
    r.put("low_table north", 51, y, 6)
    left(r, y, ("sewing_box", 50, 5, "south"), ("lunch_box", 49, 7, "south"), ("trainers", 51, 7, "west"), ("sun_hat", 52, 4, "west"), ("umbrella", 49, 9, "north"), ("yellow_cap", 49, 4, "south"), ("doll", 52, 9, "north"))
    dark(r, y + 2, [(44, 6), (50, 6)])


# The heap under the broken window of the crew's big room: how many eighths of a block lie there.
WINDOW = (73, 4)


def dormitory(w: Yard, r: Rooms) -> None:
    """X 61..71, Z 0..9, feet at 17: a dozen slept here in one row. The window went, some winter; the snow has come in as far as the edge of the bedding, and stopped."""
    y = 17
    for x in range(61, 72):
        for z in (8, 9):
            r.set(PLANK, x, y, z, None, type="double")
    for x in (62, 64, 65, 67, 68):
        r.put("futon north", x, y + 1, 8)
    left(r, y + 1, ("bedding", 61, 9, "north"), ("bedding", 66, 9, "north"), ("blanket", 70, 9, "north"))
    r.plan(61, y, 0, """
        F S . . h h . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        k . . b b b . . . . .
        k . . . . . . . . . .
    """, {"F": ("steel_footlocker south", loot_marks(base=20)), "S": SHELF.format("south") + " x2", "h": RACK.format("south"), "k": BARE.format("east") + " x2", "b": "mess_bench north"})
    left(r, y, ("sandals", 63, 7, "south"), ("indoor_shoes", 65, 7, "south"), ("trainers", 61, 7, "south"))
    r.set("military_bulletin_board", 61, y + 1, 6, "east")
    r.set("bunker_wall_clock", 65, y + 2, 0, "south", state="off")
    cold(r, y, (68, 0, "south", "broken"))
    dark(r, y + 2, [(64, 2), (68, 6)])


def snowed_in(w: Yard) -> None:
    y = 17
    x, z = WINDOW
    w.put("window_sliding", x, y + 1, z, "east", condition="broken")
    for a in range(66, 73):
        for b in range(0, 8):
            if w.at(a, y, b) != AIR:
                continue
            high = 15 - 2.6 * (72 - a) - 1.7 * abs(b - z) + 4 * (noise(a, b, 3, 173) - 0.5)
            full, part = divmod(max(0, round(high)), 8)
            if full:
                w.set(a, y, b, SNOW)
            if part and w.at(a, y + full, b) == AIR and a < 72:
                w.put(DRIFT, a, y + full, b, layers=str(part))
    if w.at(72, y + 1, z) == AIR:
        w.put(DRIFT, 72, y + 1, z, layers="4")


# ------------------------------------------------------------------------------------------------------------------------ the officers'

CORES = ((51, 6, 0, 5), (49, 6, 1, 2), (47, 6, 1, 6), (45, 6, 2, 2), (43, 6, 2, 6))


def ice_room(w: Yard, r: Rooms) -> None:
    """X 41..52, Z -9..9, feet at 21: here they watched the ice, forward and to both sides, and here they kept some of each month's: sawn out, stood up in the order of how
    thick it had got. The last is taller than whoever sawed it."""
    y = 21
    for x, z, full, part in CORES:
        for k in range(full):
            r.set(ICE, x, y + k, z, None)
        r.put(f"snow_drift layers={part}", x, y + full, z)
    r.plan(41, y, -9, """
        . . k k k . . . w w . S
        . . . . . . . . . . . S
        . . . . . . . . . . . .
        v . . T T . . . D . . .
        v . . T T . . . . . . C
        . . . T T . . . . . . .
        . . . . . . . . . . . .
        . . . . . . . . . . . .
        . . . . . . . . . . . .
    """, {"k": "canteen_counter south", "w": "workbench_vise south", "S": SHELF.format("west") + " x2", "v": "ship_console east", "T": "tactical_map_table south", "D": "cryo_dewar south",
          "C": ("customs_file_cabinet west", loot_marks(base=15))})
    r.put("lab_microscope_set south", 43, y + 1, -9)
    r.put("lab_centrifuge south", 45, y + 1, -9)
    r.put("crane_seat west", 42, y, -6)
    r.put("crane_seat west", 42, y, 1)
    for z in (0, 1, 2):
        r.put("ship_console east", 41, y, z)
    r.plan(41, y, 3, """
        . . . . . . . . . . . B
        . . . . . . . . . . . B
        . . . . . . . . . . . .
    """, {"B": SHELF.format("west") + " x2"})
    r.put("transit_case north", 45, y, 9, loot_marks(base=17))
    r.put("industrial_shelf north condition=empty", 46, y, 9)
    r.put("industrial_shelf north condition=empty", 47, y, 9)
    r.put("cable_reel north", 50, y, 9)
    r.put("crate_stack north", 51, y, 9)
    r.put("cargo_rack west condition=empty", 52, y, 7)
    r.put("cargo_rack west condition=empty", 52, y, 8)
    r.put("office_desk east", 41, y, 7)
    r.put("swivel_chair west", 42, y, 7)
    r.put("lab_microscope_set west", 48, y + 1, 1)
    r.put("reception_counter west", 48, y, 1)
    r.put("office_desk west", 48, y, 2)
    r.put("swivel_chair east", 47, y, 2)
    r.set("bunker_wall_clock", 52, y + 1, 2, "west", state="off")
    r.set("briefing_board", 52, y + 1, -2, "west")
    r.set("military_bulletin_board", 52, y + 1, 5, "west")
    r.set("scattered_papers", 47, y, 3, "north")
    cold(r, y, (41, 5, "east"), (41, -2, "east"), (49, -9, "south")) if w.free(49, y, -9) else cold(r, y, (41, 5, "east"), (41, -2, "east"))
    dark(r, y + 2, [(44, 1), (44, 5), (50, 3)], "mall_ceiling_light")
    r.tray(y + 2, 47, -1, 9, along="z")


def upright(w: Yard, r: Rooms) -> None:
    """X 54..60, Z -9..-3, feet at 21: the one who did everything by the book. His uniform hangs so that one could walk him out in it."""
    y = 21
    berth(r, y, 54, -8, "west")
    r.put("clothing_rack south", 57, y, -9)
    left(r, y, ("work_boots", 57, -8, "south"))
    r.put(SHELF.format("south") + " x2", 59, y, -9)
    r.put(SHELF.format("south") + " x2", 60, y, -9)
    r.put("office_desk west", 60, y, -6)
    r.put("swivel_chair east", 59, y, -6)
    r.put("steel_wardrobe east", 54, y, -5, loot_marks(base=15))
    r.put("low_table east", 54, y, -3)
    r.put("planter west", 60, y, -3)
    r.set("bunker_wall_clock", 60, y + 1, -7, "west", state="off")
    r.set("port_wayfinding_sign", 60, y + 1, -4, "west", symbol="anchor")
    r.set("left_behind", 60, y, -8, "west", thing="photograph")
    dark(r, y + 2, [(57, -6)], "mall_ceiling_light")


def chess(w: Yard, r: Rooms) -> None:
    """X 62..67, Z -9..-3, feet at 21: a game half played. It is white's move."""
    y = 21
    bench(r, y, 64, -6, 65, -6, "all")
    for x, z, colour, n in ((64, -6, "white", 3), (65, -6, "black", 4)):
        r.set(f"minecraft:{colour}_candle", x, y + 1, z, None, candles=str(n), lit="false")
    r.put("swivel_chair east", 63, y, -6)
    r.put("swivel_chair west", 66, y, -6)
    berth(r, y, 67, -9, "east")
    r.put("steel_footlocker south", 62, y, -9, loot_marks(base=14))
    r.put(SHELF.format("east"), 62, y, -7)
    r.put(SHELF.format("east") + " x2", 62, y, -4)
    r.put("office_desk north", 67, y, -3)
    r.put("tv_old south", 64, y, -9)
    r.set("bunker_wall_clock", 62, y + 1, -6, "east", state="off")
    r.set("military_bulletin_board", 67, y + 1, -5, "west")
    left(r, y, ("indoor_shoes", 65, -8, "east"), ("flask", 66, -4, "north"))
    cold(r, y, (67, -7, "west"))
    dark(r, y + 2, [(64, -5)], "mall_ceiling_light")


def fan_room(w: Yard, r: Rooms) -> None:
    """X 61..67, Z 3..9, feet at 21: what the whole house breathed came down the tower and through these filters. They are one sheet of ice."""
    y = 21
    for x in range(62, 67):
        for z in (6, 7):
            for k in range(3):
                front = z == 6 and k < 2 and x in (63, 64, 65)
                r.set("ice_fall" if front and (x + k) % 2 else "vent_duct", x, y + k, z, "north")
    for x, k in ((62, 1), (64, 1), (66, 1), (63, 0), (65, 0), (62, 0), (66, 0)):
        if w.at(x, y + k, 6) == A + "vent_duct":
            r.set("vent_grate", x, y + k, 5, "north")
    for x in (63, 64, 65):
        r.set("icicles", x, y + 2, 5, "north", size="large" if x == 64 else "medium")
    for x, n in ((62, 1), (63, 2), (64, 4), (65, 3), (66, 1)):
        if w.free(x, y, 5):
            r.put(f"snow_drift layers={n}", x, y, 5)
    r.put("snow_drift layers=2", 64, y, 4)
    r.put("snow_drift layers=1", 63, y, 4)
    r.put("hepa_air_scrubber east state=off", 61, y, 4)
    r.put("switchgear_cabinet west", 67, y, 3)
    r.put("hepa_air_scrubber north state=broken", 64, y, 9)
    r.put("sump_pump north", 66, y, 9)
    r.put("paper_box_stack north", 61, y, 9)
    r.set("soviet_gauge_panel", 67, y + 1, 5, "west", state="off")
    r.set("exhaust_fan", 67, y + 1, 9, "west", state="off")
    r.set("electric_breaker", 61, y + 1, 5, "east", state="off")
    dark(r, y + 2, [(63, 4)])


def officers_passage(w: Yard, r: Rooms) -> None:
    """X 54..68, Z -1..1, feet at 21."""
    y = 21
    r.put(SHELF.format("north") + " x2", 61, y, 1)
    r.put("planter south", 60, y, -1)
    r.put("waiting_bench south", 62, y, -1)
    r.put("cryo_dewar north", 67, y, 1)
    r.put("cryo_dewar north", 66, y, 1)
    r.put("paper_box_stack south", 55, y, -1)
    r.put("crate_stack north", 62, y, 1)
    r.set("fire_extinguisher", 59, y + 1, -1, "south")
    r.set("life_ring_cabinet", 55, y + 1, 1, "north")
    r.set("bunker_wall_clock", 63, y + 1, -1, "south", state="off")
    r.set("port_wayfinding_sign", 60, y + 1, 1, "north", symbol="anchor")
    r.tray(y + 2, 0, 54, 67)
    dark(r, y + 2, [(58, 1), (66, -1)], "mall_ceiling_light")


# ------------------------------------------------------------------------------------------------------------------------ the captain's

def captain(w: Yard, r: Rooms) -> None:
    """X 42..48, Z -8..-4, feet at 25, behind her own key: thirty years of harbours, and a safe. His portholes are screwed down: bring a light."""
    y = 25
    berth(r, y, 42, -8, "west")
    r.put("commercial_safe west", 48, y, -8, loot_marks(base=40, lock=STORES))
    r.put("transit_case west", 48, y, -6, loot_marks(base=40, lock=STORES))
    r.put("customs_file_cabinet west", 48, y, -4, loot_marks(base=40, lock=STORES))
    r.put("tansu east", 42, y, -5, loot_marks(base=40, lock=STORES))
    r.put("office_desk south", 45, y, -8)
    r.put("swivel_chair north", 45, y, -7)
    r.put("helm_wheel east", 42, y, -6)
    r.put("tactical_map_table south", 46, y, -8)
    r.set("life_ring_cabinet", 48, y + 1, -5, "west")
    r.set("port_wayfinding_sign", 44, y + 1, -8, "south", symbol="pier")
    r.set("port_wayfinding_sign", 42, y + 1, -4, "east", symbol="anchor")
    r.set("bunker_wall_clock", 46, y + 1, -8, "south", state="off")
    dark(r, y + 2, [(45, -6)], "mall_ceiling_light")


def radio_room(w: Yard, r: Rooms) -> None:
    """X 52..58, Z -9..-2, feet at 25: called out for as long as there was anybody to do it, then shut down set by set in the right order, and the chair pushed in."""
    y = 25
    for x in (52, 53, 54, 55, 56):
        r.put("reception_counter south", x, y, -9)
    for x, what in ((52, "radio_station south state=off"), (53, "rugged_terminal south state=off"), (55, "radio_station south state=off"), (56, "crt_monitor south")):
        r.put(what, x, y + 1, -9)
    r.put("swivel_chair north", 54, y, -8)
    for z in (-6, -5, -4):
        r.put("server_rack east state=off x2", 52, y, z)
    r.put("transit_case west", 58, y, -5, loot_marks(base=15))
    r.put(SHELF.format("west") + " x2", 58, y, -6)
    r.put("switchgear_cabinet west", 58, y, -3)
    r.put("cable_reel north", 57, y, -2)
    for x in (52, 53, 55, 56):
        r.set("soviet_gauge_panel", x, y + 2, -9, "south", state="off")
    r.set(HOOK, 57, y + 1, -9, "south")
    r.set("bunker_wall_clock", 54, y + 2, -9, "south", state="off")
    r.set("electric_breaker", 58, y + 1, -4, "west", state="off")
    r.set("military_bulletin_board", 53, y + 1, -2, "north")
    r.tray(y + 2, 53, -8, -2, along="z")
    cold(r, y, (58, -8, "west")) if w.at(59, 25, -8) in FULL_CUBE_BLOCKS else None
    dark(r, y + 2, [(56, -5)])


def mate(w: Yard, r: Rooms) -> None:
    """X 41..53, Z 3..9, feet at 25: his bed was never slept in. He had a chair, a table full of papers and a great many cups."""
    y = 25
    berth(r, y, 42, 9, "west")
    r.put("steel_wardrobe west", 53, y, 9, loot_marks(base=16))
    bench(r, y, 49, 6, 51, 7)
    r.put("swivel_chair south", 50, y, 5)
    left(r, y + 1, ("notebook", 49, 6, "south"), ("paper_cup", 50, 7, "north"), ("paper_cup", 51, 6, "east"))
    r.put("rugged_terminal north state=off", 50, y + 1, 6)
    left(r, y, ("paper_cup", 48, 5, "south"), ("paper_cup", 52, 5, "west"), ("flask", 48, 7, "east"), ("paper_cup", 51, 8, "north"))
    for x, z in ((49, 5), (51, 5), (52, 7), (49, 8)):
        r.set("scattered_papers", x, y, z, "north")
    r.put("office_desk south", 49, y, 3)
    r.put("paper_box_stack south", 50, y, 3)
    r.put(SHELF.format("south") + " x2", 51, y, 3)
    r.put(SHELF.format("south") + " x2", 52, y, 3)
    r.put(SHELF.format("south") + " x2", 44, y, 3)
    r.put("waiting_bench east", 41, y, 4)
    r.put("planter east", 41, y, 3)
    r.put("clothing_rack north", 44, y, 9)
    r.set("tactical_map_table", 53, y, 6, "west")
    r.set("briefing_board", 53, y + 1, 5, "west")
    r.set("bunker_wall_clock", 53, y + 1, 4, "west", state="off")
    r.set("port_wayfinding_sign", 45, y + 1, 3, "south", symbol="anchor")
    cold(r, y, (41, 6, "east"), (47, 9, "north"))
    dark(r, y + 2, [(43, 6), (50, 6)], "mall_ceiling_light")


def upper_passage(w: Yard, r: Rooms) -> None:
    """X 41..59, Z 0..1, feet at 25."""
    y = 25
    r.put("planter east", 41, y, 0)
    r.put("waiting_bench north", 50, y, 1)
    r.put("waiting_bench north", 51, y, 1)
    r.put(SHELF.format("south") + " x2", 53, y, 0)
    r.put("crate_stack north", 42, y, 1)
    r.put("cable_reel north", 54, y, 1)
    r.put("paper_box_stack south", 47, y, 0)
    r.set("fire_extinguisher", 50, y + 1, 0, "south")
    r.set("port_wayfinding_sign", 43, y + 1, 0, "south", symbol="anchor")
    r.set("life_ring_cabinet", 58, y + 1, 0, "south")
    r.tray(y + 2, 1, 41, 58)
    dark(r, y + 2, [(48, 0), (56, 0)], "mall_ceiling_light")


# ------------------------------------------------------------------------------------------------------------------------ the bridge

def bridge(w: Yard, r: Rooms) -> None:
    """X 40..50, Z -10..10, and its wings; feet at 29. Everything is shut down and covered; forward to port somebody lived for a while, on the deck, by the one radiator that is
    warm: bedding, a lamp, a bowl."""
    y = 29
    # To starboard one stands a step higher, over the captain's strong room: from there she was conned.
    w.fill(40, y, -9, 40, y, -3, A + "deck_plate")
    for z in (-8, -7, -5, -4):
        r.put("ship_console east", 40, y + 1, z)
    r.put("crane_seat west", 42, y + 1, -6)
    r.put("cctv_console south", 43, y + 1, -9)
    r.put("cctv_console south", 44, y + 1, -9)
    r.put("engine_control_panel south", 45, y + 1, -9)
    r.put(SHELF.format("south") + " x2", 48, y + 1, -9)
    r.put("office_desk west", 48, y + 1, -5)
    r.put("swivel_chair east", 47, y + 1, -5)
    for zz in (-6, -5):
        r.put("tactical_map_table east", 45, y + 1, zz)
    for z in (-10, -2, -1, 1, 2, 3, 9, 10):
        r.put("ship_console east", 40, y, z)
    r.put("helm_wheel east", 42, y, 0)
    r.put("engine_control_panel east", 42, y, 2)
    # The hot one, and who sat by it.
    x, _, z = HOT
    r.set("radiator", x, y, z, "east", state="on")
    r.set("radiation_source", x, y + 1, z, "north", {"id": A + "radiation_source", "radius": HOT_RADIUS, "strength": HOT_DOSE, "radiator": nbt_byte(1)}, waterlogged="false")
    r.put("futon east", 41, y, 6)
    r.set("left_behind", NEST[0], y, NEST[2], "north", thing="bowl")
    left(r, y, ("lantern", 40, 7, "east"), ("work_boots", 42, 6, "east"), ("notebook", 41, 4, "north"), ("blanket", 42, 5, "west"))
    r.put("steel_footlocker east", 40, y, 8, loot_marks(base=16))
    r.put("water_jerrycan north", 42, y, 8)
    r.plan(46, y, -10, """
        . . . . .
        . . . . .
        . . . . .
        . . . . .
        . . . . .
        . . . . .
        . . . . .
        . . . . .
        . . . . .
        . . . . n
        . . . . n
        . . . . n
        . . . . .
        . . . . .
        T T . . .
        T T . . .
        . . . . .
        . . . . e
        . . . . e
        . . . . .
        . . S S .
    """, {"S": SHELF.format("north") + " x2", "e": "switchgear_cabinet west", "T": "tactical_map_table east", "n": "reception_counter west"})
    for zz, what in ((-1, "radio_station west state=off"), (0, "rugged_terminal west state=off"), (1, "crt_monitor west")):
        r.put(what, 50, y + 1, zz)
    for zz in (-7, -2, 2, 6):
        r.set("soviet_gauge_panel", 50, y + 2, zz, "west", state="off")
    r.set("bunker_wall_clock", 50, y + 2, 0, "west", state="off")
    r.set("broadcast_speaker", 50, y + 2, 4, "west", state="off")
    r.set("fire_extinguisher", 50, y + 1, -4, "west")
    # In the wings a set of controls each, to see down her side by; and at their mouths a cupboard.
    for s in (-1, 1):
        r.put("ship_console " + ("south" if s < 0 else "north"), 42, y, s * 14)
        r.put("engine_control_panel east", 40, y, s * 13)
        r.put(BARE.format("west") + " x2", 45, y, s * 12)
        r.put("coiled_mooring_rope north", 45, y, s * 14)
        r.set("life_ring_cabinet", 45, y + 1, s * 11, "west")
    dark(r, y + 3, [(43, -6), (43, 6), (47, -6), (47, 0), (47, 6)])


def chart_room(w: Yard, r: Rooms) -> None:
    """X 52..59, Z -10..0, feet at 29: sheet after sheet of the course on one long table, and then the table goes on and there is no sheet."""
    y = 29
    for z in (-8, -7, -6):
        for x in (54, 55):
            r.put("tactical_map_table south", x, y, z)
    bench(r, y, 54, -5, 55, -3, "z")
    left(r, y + 1, ("notebook", 55, -5, "east"))
    r.put("swivel_chair west", 56, y, -5)
    for z in (-9, -8):
        r.put(SHELF.format("west") + " x2", 59, y, z)
    r.put("customs_file_cabinet west", 59, y, -6, loot_marks(base=16))
    r.put(SHELF.format("west"), 59, y, -5)
    r.put(SHELF.format("west") + " x2", 59, y, -2)
    r.put(SHELF.format("west") + " x2", 59, y, -1)
    r.put(SHELF.format("south") + " x2", 53, y, -10)
    r.put("office_desk south", 57, y, -10)
    r.put("paper_box_stack north", 57, y, 0)
    r.put("planter north", 59, y, 0)
    r.set("briefing_board", 52, y + 1, -3, "east")
    r.set("bunker_wall_clock", 52, y + 2, -8, "east", state="off")
    r.set("military_bulletin_board", 56, y + 1, 0, "north")
    dark(r, y + 3, [(55, -7), (55, -3)])


def head_of_stairs(w: Yard, r: Rooms) -> None:
    """X 52..59, Z 2..10, feet at 29, between the bridge and the way out aft."""
    y = 29
    r.put("clothing_rack east", 52, y, 8)
    r.put("crate_stack east x2", 52, y, 6)
    r.put("coiled_mooring_rope north", 58, y, 10)
    r.put("planter north", 59, y, 10)
    r.put(BARE.format("east") + " x2", 52, y, 10)
    r.put("mess_bench north", 55, y, 10)
    r.put("mess_bench north", 56, y, 10)
    r.set("life_ring_cabinet", 58, y + 1, 10, "north")
    r.set("fire_extinguisher", 52, y + 1, 3, "east")
    dark(r, y + 3, [(53, 7), (57, 9)])


# ------------------------------------------------------------------------------------------------------------------------ put together

def furnish(w: Yard) -> None:
    lining(w)
    faces(w)
    # The ward's windows, each over a bed, their lids up; and one over the word slips.
    for x in range(51, 63):
        if w.at(x, 14, -14) == A + "porthole":
            w.set(x, 14, -14, RED)
            w.set(x, 14, -13, TILE)
    for x in WARD:
        w.put("porthole", x, 14, -14, "south", lid="open")
        w.set(x, 14, -13, AIR)
    w.put("porthole", 67, 18, -11, "south", lid="open")
    for x, y, z in SENTRIES:
        if x < 38 and y > L.DECK:                               # out on the foredeck nothing is written over the deck
            w.set(x, y + 1, z, AIR)
    hatch(w)
    daylight(w)
    river(w)
    snowed_in(w)
    r = Rooms(w, markers=[at for at in SENTRIES if at[1] >= 9 and at[0] >= 38] + [s[:3] for s in STRAY])
    for room in (changing_room, mess, galley, baggage, washroom, main_passage, theatre, ward, pharmacy, video_room, library, laundry, hospital_passage, crew_passage, packed, unlet, half_packed, teacher,
                 shared, dormitory, ice_room, upright, chess, fan_room, officers_passage, captain, radio_room, mate, upper_passage, bridge, chart_room, head_of_stairs):
        room(w, r)
    r.done()
    banks(w)
    sills(w)
    for x0, x1, z0, z1, y, thick, hang in ((55, 74, -4, 1, 9, 0, 0.06), (40, 48, -12, -2, 9, 0, 0.05), (64, 74, -12, -6, 9, 0, 0.05), (54, 72, -4, -2, 13, 0, 0.4), (40, 47, -1, 1, 13, 0, 0.3), (41, 72, -4, 1, 17, 0.2, 0.16),
                                           (41, 46, -9, -3, 17, 0.3, 0.14), (48, 51, -9, -3, 17, 0.36, 0.14), (56, 63, -9, -6, 17, 0.24, 0.14), (65, 71, -9, -6, 17, 0.2, 0.12), (41, 53, 3, 9, 17, 0.2, 0.12),
                                           (61, 71, 0, 9, 17, 0.22, 0.14), (41, 52, -9, 9, 21, 0, 0.05), (61, 67, 3, 9, 21, 0.25, 0.15), (40, 50, -14, 14, 29, 0, 0.05), (52, 59, -10, 10, 29, 0, 0.05)):
        rime(w, x0, x1, z0, z1, y, thick, hang)


# ------------------------------------------------------------------------------------------------------------------------ what has to be so

def check(w: Yard, reached) -> None:
    """What is counted is as many as it is to be, and nowhere aboard is there another; no frost where the warm radiator's dose reaches; both sides of every door are free, and
    nothing stands two high before a window that gives light."""
    def there(name: str, **props) -> set[tuple[int, int, int]]:
        return {at for at, (n, p, _) in w.cells.items() if n == A + name and all(p.get(k) == v for k, v in props.items())}
    assert there("folding_chair") == {(x, 9, z) for x, z, _ in MESS["chairs"]} and len(MESS["chairs"]) == 7, f"chairs: {sorted(there('folding_chair'))}"
    bowls = there("left_behind", thing="bowl")
    assert bowls == {(x, 10, z) for x, z in MESS["bowls"]} | {NEST} and len(bowls) == 7, f"bowls: {sorted(bowls)}"
    assert not there("mess_table") and not there("food_court_table"), "a table with a bowl drawn on it"
    assert there("hospital_ward_bed_head") == {(x, 13, -12) for x in WARD} and there("offering_set", kind="cup") == {(x, 14, -13) for x in WARD} and len(WARD) == 4, "not four beds and four glasses"
    assert [at for at in there("radiator") if w.get(*at)[1].get("state") == "on"] == [HOT], "another radiator is on"
    for x, y, z in there("snow_drift") | there("icicles"):
        assert y > 32 or not near_hot(x, y, z, 0), f"frost at {(x, y, z)}, by the warm radiator"
    for key, x0, x1, half, floor, _ in L.HOUSE:
        y = floor + 1
        for x, z, kind in DECK[key]["doors"]:
            if x0 <= x <= x1 and w.at(x, y, z).endswith("ship_door"):
                a, b = OUT[w.get(x, y, z)[1]["facing"]]
                for k in (-1, 1):
                    side = (x + k * a, y, z + k * b)
                    assert side in reached or (side[0], y + 1, side[2]) in reached, f"the door at {(x, y, z)} on {key} is blocked at {side}"
        for at, (name, props, _) in w.cells.items():
            if floor < at[1] <= floor + 3 and x0 <= at[0] <= x1 and (name == A + "porthole" and props["lid"] == "open" or name == A + "window_ribbon"):
                a, b = OUT[props["facing"]]
                k = 1 if name == A + "porthole" else -1             # a porthole looks into the room, a pane out of it
                for far in (1, 2):
                    n, p, _ = w.get(at[0] + k * a * far, at[1], at[2] + k * b * far)
                    low = max((box[4] for box in boxes_of(n, p) or ()), default=16) <= 10
                    assert not (collides(n, p) and not low and n != DRIFT and n not in SMALL), f"{n} before the window at {at}"


# What stands at a window's height, on something, and hides nothing of it.
SMALL = {A + name for name in ("lab_microscope_set", "lab_centrifuge", "radio_station", "rugged_terminal", "crt_monitor", "left_suitcase", "engine_control_panel", "ship_console")}
