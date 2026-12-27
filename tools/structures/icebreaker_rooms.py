"""The inside of the icebreaker (build_icebreaker.py, icebreaker_lines.py): her decks cut out of the hull and the house, stairs, doors, locked rooms, what the
walls and floors are faced with; and what stands in the rooms that are finished.

Finished: the reactor hall, the sanitary pass before it, the two long passages, the pump room, the diving bell, the diver's stage, the crane's cab, the
crow's nest. The others are bare still: what each is to tell is in ``DECKS``. Below the main deck there is no light but the core's.

The line the dose reaches is drawn inside as on deck: outside it icicles and blown snow, inside it bare plate that drips. Nothing else tells of it but the
signs that hung there before.
"""
from __future__ import annotations

import math
import random

import icebreaker_lines as L
from jigsaw_writer import VoxelWorld
from nbt_writer import FULL_CUBE_BLOCKS, NON_COLLIDING_PASSABLE, big, loot_marks, nbt_compound, nbt_string
from room_kit import SHELF, Rooms
from sea_kit import water_does

A, AIR, WATER, VOID = "apoc_facility:", "minecraft:air", "minecraft:water", "minecraft:structure_void"
# What she is made of. HULL cannot be dug.
HULL, PLATE, GRATING, WALL = A + "reinforced_armor_lining", A + "deck_plate", A + "metal_catwalk", A + "hull_plating"
RED, IVORY, YELLOW, TANK, TRUSS = A + "mall_cladding_red", A + "mall_cladding_ivory", A + "mall_cladding_yellow", A + "tank_shell", A + "gantry_steel_truss"
LATTICE, HOT_STONE, CLEAR, DRIFT = A + "fuel_lattice", A + "spring_stone", A + "clear_ice", A + "snow_drift"
NEXT = ((1, 0), (-1, 0), (0, 1), (0, -1))
SIX_WAYS = ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))
STORES, CUSTOMS, DIRECTOR = A + "ship_stores", A + "industrial_customs", A + "industrial_director"
DECK = {d["key"]: d for d in L.DECKS}


class Yard(VoxelWorld):
    """The world she is built in, with what is said often."""
    afloat = True

    def at(self, x: int, y: int, z: int) -> str:
        return self.get(x, y, z)[0]

    def free(self, x: int, y: int, z: int) -> bool:
        return self.at(x, y, z) in (VOID, AIR)

    def put(self, name: str, x: int, y: int, z: int, facing: str | None = None, nbt: dict | None = None, **props) -> None:
        """A block of ours; under water it is told so."""
        name = name if ":" in name else A + name
        if self.at(x, y, z) == WATER and name != WATER and name not in FULL_CUBE_BLOCKS and water_does(name) == "holds":
            props["waterlogged"] = "true"
        self.set(x, y, z, name, {**({"facing": facing} if facing else {}), **props}, nbt)

    def sunk(self, name: str, x: int, y: int, z: int, facing: str | None = None, nbt: dict | None = None, **props) -> None:
        """The same out in the sea, where nothing is written."""
        self.set(x, y, z, WATER)
        self.put(name, x, y, z, facing, nbt, **props)

    def railing(self, x: int, y: int, z: int, facing: str) -> None:
        """At the edge of a floor, its back to the drop; not where something stands or nothing bears it."""
        if self.free(x, y, z) and not self.free(x, y - 1, z) and self.at(x, y - 1, z) != WATER:
            self.put("catwalk_railing", x, y, z, facing)

    def text(self, y: int, x0: int, x1: int, z0: int, z1: int) -> str:
        """A layer to look at while one builds."""
        def sign(name: str) -> str:
            return "." if name == AIR else " " if name == VOID else "~" if name == WATER else "D" if name.endswith("_door") else "#" if name in FULL_CUBE_BLOCKS else name.split(":")[1][0]
        return "\n".join(f"{z:4d} " + "".join(sign(self.at(x, y, z)) for x in range(x0, x1 + 1)) for z in range(z0, z1 + 1))


def dice(*of: int) -> random.Random:
    """The same for the same numbers, whatever else is changed."""
    n = 0
    for k in of:
        n = (n * 1000003) ^ (k * 73856093 + 19349663)
    return random.Random(n & 0xFFFFFFFF)


# ------------------------------------------------------------------------------------------------------------ cut out of the hull

def shell(ins: set, x: int, y: int, z: int) -> bool:
    """Her outer plates: what is behind them has the sea before it."""
    return y <= L.KEEL or (x, y - 1, z) not in ins or any((x + a, y, z + b) not in ins for a, b in NEXT)


def rooms_of(key: str, *kinds: str):
    return [r for r in DECK[key]["rooms"] if not kinds or r[5] in kinds]


def carve_hull(w: Yard, ins: set) -> None:
    """The three decks under the main deck, and the platforms and catwalks that hang in what is higher than one of them."""
    def carve(x0, x1, y0, y1, z0, z1) -> None:
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                for z in range(z0, z1 + 1):
                    if (x, y, z) in ins and not shell(ins, x, y, z):
                        w.set(x, y, z, AIR)

    for key in ("D0", "D1", "D2"):
        d = DECK[key]
        low, top = d["stand"], d["stand"] + d["high"] - 1
        for name, x0, x1, z0, z1, kind, _ in d["rooms"]:
            if kind in ("void", "lock", "lock1", "wet"):
                continue
            carve(x0, x1, low, 7 if name.startswith("前货舱（") else 2 if name.startswith("主汽轮机") else top, z0, z1)
    carve(84, 107, -6, 7, -9, 9)                                # the reactor hall, from the inner bottom up to the deck
    for key in ("D1", "D2"):
        for _, x0, x1, z0, z1, kind, _ in DECK[key]["rooms"]:
            for x in range(x0, x1 + 1) if kind == "way" else ():
                for z in range(z0, z1 + 1):
                    if w.at(x, DECK[key]["plate"], z) == AIR:
                        w.put(GRATING, x, DECK[key]["plate"], z, "north")
    # The clean passage has the hull's own steel over it, too: the deck can be dug, and it is shut from aft.
    w.fill(72, 7, -13, 109, 7, -11, HULL)
    # The pump room is walled off from the turbine hall: its air is what keeps the sea down in the well.
    _, x0, x1, z0, z1, *_ = rooms_of("D0", "lock1")[0]
    w.fill(x0, -6, z0 - 1, x1 + 1, -2, z1 + 1, WALL)
    w.fill(x0, -7, z0, x1, -7, z1, PLATE)
    carve(x0, x1, -6, -3, z0, z1)
    a, b, c, e = L.WELL
    w.fill(a, L.KEEL, c, b, -7, e, WATER)
    # The duty room hangs in the turbine hall like a box, with a window on it.
    _, x0, x1, z0, z1, *_ = next(r for r in rooms_of("D1") if r[0] == "值班室")
    w.fill(x0 - 1, -2, z0 - 1, x1 + 1, 2, z1, WALL)
    w.fill(x0 - 1, -2, z0 - 1, x1 + 1, -2, z1, PLATE)
    carve(x0, x1, -1, 2, z0, z1)


def cut_house(w: Yard, storeys: list, inner: str = IVORY) -> None:
    """Rooms and passages of the storeys over her deck, out of the solid block each is put up as."""
    for key, x0, x1, half, floor, roof in storeys:
        for _, a, b, c, e, kind, _ in DECK[key]["rooms"]:
            if a >= x0 and b <= x1 and kind not in ("void", "lock"):
                w.clear_air(a, floor + 1, max(c, -half + 1), b, roof - 1, min(e, half - 1))


# ------------------------------------------------------------------------------------------------------------------------- stairs

def stairs(w: Yard) -> None:
    """In each well two flights beside a wall, over one another from the bottom up: two steps wide, up to a landing at the far end and back. Where a landing
    is at the other end (``s``) the flight goes on round the corner of the well."""
    for x0, z0, stops in L.STAIRS.values():
        bottom, top = stops[0][0], stops[-1][0]
        house = max(f for f, _ in stops) + 2
        w.clear_air(x0, bottom, z0, x0 + 4, house, z0 + 4)
        high = {}                                               # over which cell one stands how high, of the last flight

        def plate(xs, zs, feet) -> None:
            for x in xs:
                for z in zs:
                    w.set(x, feet - 1, z, PLATE)
                    high[x, z] = feet

        def step(xs, zs, base, facing, closed=False) -> None:
            back = {"north": "south", "south": "north", "east": "west", "west": "east"}[facing]
            for x in xs:
                for z in zs:
                    w.put("steel_stairs", x, base, z, facing, half="bottom", shape="straight")
                    high[x, z] = base + 1
                    if closed and w.at(x, base - 1, z) == AIR:       # its underside, where that leaves headroom: in the open it holds the flight together
                        w.put("steel_stairs", x, base - 1, z, back, half="top", shape="straight")

        west, east = (x0, x0 + 1), (x0 + 3, x0 + 4)
        for y in range(bottom, top):                            # the wall between them
            w.fill(x0 + 2, y, z0 + 1, x0 + 2, y, z0 + 3, WALL if y < L.DECK else IVORY)
        plate(range(x0, x0 + 5), range(z0, z0 + 1), bottom)
        for (at, _), (to, end) in zip(stops, stops[1:]):
            high.clear()
            rise = to - at
            if stops[stops.index((at, _))][1] == "s":           # up from the south landing: north by the east side, and round the corner to the west
                for k in range(3):
                    step(east, [z0 + 3 - k], at + k, "north")
                plate(east, [z0], at + 3)
                step([x0 + 2], [z0], at + 3, "west")
                plate(west, [z0], to)
                continue
            first = 3 if rise == 5 or end == "s" else 2
            for k in range(first):
                step(west, [z0 + 4 - first + k], at + k, "south", k > 0 and rise == 5)
            if end == "s":
                plate(west, [z0 + 4], at + 3)
                step([x0 + 2], [z0 + 4], at + 3, "east")
                plate(east, [z0 + 4], to)
                continue
            if first == 2:
                plate(west, [z0 + 1], at)
            plate(range(x0, x0 + 5), [z0 + 4], at + first)
            for k in range(rise - first):
                step(east, [z0 + 3 - k], at + first + k, "north", rise == 5)
            plate(east, range(z0 + 1, z0 + 4 - (rise - first)), to)
            plate(range(x0, x0 + 5), [z0], to)
        # The last floor covers what of the well nobody has his head in.
        for x in range(x0, x0 + 5):
            for z in range(z0, z0 + 5):
                if w.at(x, top - 1, z) in (AIR, WALL, IVORY) and top - 1 - high.get((x, z), -99) >= 3:
                    w.set(x, top - 1, z, PLATE)
        for x in range(x0, x0 + 5):
            for z in range(z0, z0 + 5):
                for (a, b), f in zip(NEXT, ("west", "east", "north", "south")):
                    # Beside the hole, but not at the head of a stair.
                    if w.at(x, top - 1, z) == PLATE and x0 <= x + a <= x0 + 4 and z0 <= z + b <= z0 + 4 and w.at(x + a, top - 1, z + b) not in (PLATE, A + "steel_stairs"):
                        w.railing(x, top, z, f)


# --------------------------------------------------------------------------------------------------------------- locked rooms, doors

def vaults(w: Yard) -> None:
    """Two layers nobody breaks round each locked room. Over and under a room on the next deck that costs it a layer; under the bridge it is a step up instead."""
    for key, x0, x1, y0, y1, z0, z1 in (("D2", 43, 60, 2, 8, -13, -3), ("D2", 123, 131, 2, 8, -11, -3), ("D2", 101, 108, 2, 8, -10, -3)):
        w.fill(x0, y0, z0, x1, y1, z1, HULL)
        w.fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y0 + 1, z1 - 1, A + "reinforced_floor_plate")
        w.clear_air(x0 + 2, y0 + 2, z0 + 2, x1 - 2, y1 - 2, z1 - 2)
    # The central control room is no store: what they stood before all day was panelled.
    civil = {k: A + f"reinforced_architectural_{k}" for k in ("wall", "panel", "floor", "ceiling")}
    x0, x1, z0, z1 = 45, 58, -11, -5
    w.fill(x0 - 1, 4, z0 - 1, x1 + 1, 6, z1 + 1, civil["panel"])
    w.fill(x0, 3, z0, x1, 3, z1, civil["floor"])
    w.fill(x0, 7, z0, x1, 7, z1, civil["ceiling"])
    w.clear_air(x0, 4, z0, x1, 6, z1)
    # The captain's cabin, between the ice room's ceiling and the step on the bridge.
    x0, x1, z0, z1 = 42, 48, -8, -4
    w.fill(x0 - 2, 25, z0 - 2, x1 + 2, 27, z1 + 2, civil["wall"])
    w.fill(x0 - 1, 25, z0 - 1, x1 + 1, 27, z1 + 1, civil["panel"])
    for y, name in ((23, civil["wall"]), (24, civil["floor"]), (28, civil["ceiling"]), (29, A + "reinforced_floor_plate")):
        w.fill(x0 - 1, y, z0 - 1, x1 + 1, y, z1 + 1, name)
    w.clear_air(x0, 25, z0, x1, 27, z1)


# The bolt opens to nothing one can carry, and no key is made for it: a badge for a place there is not, and no room named.
BOLT = {"id": A + "security_lock", "lock": nbt_compound({"facility_id": nbt_string(A + "icebreaker_bolt"), "mode": nbt_string("keycard")})}


def doors(w: Yard) -> None:
    """Every door of ``DECKS`` that is not in the house's outer walls; those are hung with the walls."""
    outer = {(x, z, y) for key, x0, x1, half, floor, _ in L.HOUSE + L.AFT for x, z, _ in DECK[key]["doors"] for y in (floor + 1,) if x0 <= x <= x1 and (x in (x0, x1) or abs(z) == half)}
    for d in L.DECKS:
        y = d["stand"]
        # First all the holes, so that each door finds which way it goes.
        here = [(x, z, kind) for x, z, kind in d["doors"] if (x, z, y) not in outer]
        for x, z, kind in here:
            if kind != "gate":
                w.clear_air(x, y, z, x, y + 1, z)
        for x, z, kind in here:
            facing = "east" if w.at(x - 1, y, z) == AIR and w.at(x + 1, y, z) == AIR else "south"
            if kind == "door":
                w.place_door(x, y, z, A + "ship_door", facing)
            elif kind == "ice":
                w.fill(x, y, z, x, y + 1, z, CLEAR)
            elif kind == "gate":                                # three wide and three high; through both layers of the bulkhead
                w.clear_air(x - 1, y, z - 1, x, y + 2, z + 1)
                w.place_bulkhead_3x3(x, y, z - 1, "east")
            elif kind == "bolt":
                w.fill(x, y, z - 1, x, y + 3, z + 1, HULL)
                w.place_door(x, y, z, A + "vault_steel_door", "east")
                w.set(x, y, z, *w.get(x, y, z)[:2], BOLT)
                w.put("emergency_exit_button", x + 1, y + 1, z - 1, "south", powered="false")
    # The locked rooms': at the outer end of each way in, the reader beside it and the button to get out inside.
    y = DECK["D2"]["stand"]
    w.place_door(52, y, -2, A + "vault_steel_door", "south")
    w.place_reader(53, y + 1, -1, "south", [CUSTOMS])
    w.put("emergency_exit_button", 53, y + 1, -5, "north", powered="false")
    w.place_door(104, y, -3, A + "vault_steel_door", "south")
    w.place_reader(105, y + 1, -2, "south", [DIRECTOR])
    w.put("emergency_exit_button", 105, y + 1, -5, "north", powered="false")
    w.place_door(127, y, -3, A + "vault_steel_door", "south", lock_categories=[STORES])
    w.put("emergency_exit_button", 128, y + 1, -5, "north", powered="false")
    y = DECK["H5"]["stand"]
    w.place_door(45, y, -2, A + "vault_steel_door", "south", lock_categories=[STORES])
    w.put("emergency_exit_button", 46, y + 1, -4, "north", powered="false")


# ----------------------------------------------------------------------------------------------------------- what walls and floors are

TILED = {"大浴场": "clinical_tile", "厨房": "clinical_tile", "洗手间": "clinical_tile", "手术室": "clinical_tile", "病房": "clinical_tile", "药房（连诊室）": "clinical_tile", "洗衣间": "clinical_tile",
         "大食堂": "mall_terrazzo_tile", "录像室": "mall_terrazzo_tile", "图书廊": "mall_terrazzo_tile", "通信室": "mall_terrazzo_tile", "大副室": "mall_terrazzo_tile", "没走成的": "mall_terrazzo_tile",
         "早就空着的": "mall_terrazzo_tile", "收拾到一半": "mall_terrazzo_tile", "教英语的": "mall_terrazzo_tile", "两个人合住的": "mall_terrazzo_tile", "大通铺": "mall_terrazzo_tile", "士官室": "mall_terrazzo_tile"}
# Below deck the hull's own steel is faced where people lived; elsewhere it is plated.
LIVED_IN = {"船员室", "靠堆的船员室", "后船员室", "防护库", "卫生通过间", "值班室"}


def faces(w: Yard, ins: set) -> None:
    """In the hull plate on the floors and the ceilings, and on the walls, instead of the steel she is cut out of: not on her sides, nor round what is to stay
    shut: the hall, the two passages beside it, the locked rooms. In the house the floors people lived on."""
    def stays(x: int, y: int, z: int) -> bool:
        return shell(ins, x, y, z) or 82 <= x <= 110 or 71 <= x <= 111 and y >= 3 and (z <= -10 or z >= 11) or w.at(x, y, z) != HULL or y >= L.DECK

    locked = {(x, y, z) for x0, x1, z0, z1 in ((43, 60, -13, -3), (123, 131, -11, -3)) for x in range(x0, x1 + 1) for y in range(2, 9) for z in range(z0, z1 + 1)}
    for key in ("D0", "D1", "D2"):
        d = DECK[key]
        for name, x0, x1, z0, z1, kind, _ in d["rooms"]:
            if kind in ("lock", "void", "wet"):
                continue
            wall = A + "clinical_tile" if name in ("大浴场", "卫生通过间") else IVORY if name in LIVED_IN or kind == "way" and x1 < 82 else WALL
            for x in range(x0, x1 + 1):
                for z in range(z0, z1 + 1):
                    for y in range(d["stand"], 8):
                        if w.at(x, y, z) in FULL_CUBE_BLOCKS or (x, y, z) not in ins or shell(ins, x, y, z):
                            break
                        for a, b, c in SIX_WAYS:
                            n = (x + a, y + b, z + c)
                            if not stays(*n) and n not in locked:
                                w.set(*n, PLATE if b else wall)
    for d in L.DECKS:
        for name, x0, x1, z0, z1, kind, _ in d["rooms"]:
            for x in range(x0, x1 + 1) if name in TILED else ():
                for z in range(z0, z1 + 1):
                    if w.at(x, d["plate"], z) == PLATE:
                        w.put(TILED[name], x, d["plate"], z)


# ------------------------------------------------------------------------------------------------------------- the rooms that are finished

def noise(x: float, z: float, wide: float = 9.0, k: int = 0) -> float:
    """0 to 1, in smooth lumps ``wide`` blocks across."""
    def knot(i: int, j: int) -> float:
        return dice(i, j, k, 77).random()
    a, b = x / wide, z / wide
    i, j = math.floor(a), math.floor(b)
    u, v = a - i, b - j
    u, v = u * u * (3 - 2 * u), v * v * (3 - 2 * v)
    return (knot(i, j) * (1 - u) + knot(i + 1, j) * u) * (1 - v) + (knot(i, j + 1) * (1 - u) + knot(i + 1, j + 1) * u) * v


def frost(w: Yard, x0: int, x1: int, z0: int, z1: int, y: int, thick: float) -> None:
    """Icicles under the ceiling of a passage and snow blown in on its floor, in drifts along its walls; none of either where the dose reaches."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if L.hot((x, y, z)):
                continue
            by_wall = any(w.at(x + a, y, z + b) in FULL_CUBE_BLOCKS for a, b in NEXT)
            deep = noise(x, z, 7, 91) + (0.18 if by_wall else 0)
            if w.at(x, y, z) == AIR and w.at(x, y - 1, z) in FULL_CUBE_BLOCKS and deep > 1 - thick:
                w.put(DRIFT, x, y, z, layers="2" if deep > 1.2 - thick else "1")
            top = y
            while w.at(x, top + 1, z) == AIR:
                top += 1
            if top > y + 1 and w.at(x, top + 1, z) in FULL_CUBE_BLOCKS and w.at(x, top, z) == AIR and dice(x, y, z, 5).random() < (0.5 if by_wall else 0.2):
                w.put("icicles", x, top, z, "north", size=dice(x, y, z, 6).choice(("small", "medium", "large")))


def drips(w: Yard, cells, chance: float) -> None:
    """Rust that has run down a wall, or stands on a floor: ``cells``: (x, y, z, the way the wall faces, or None for the floor)."""
    for x, y, z, facing in cells:
        if w.at(x, y, z) == AIR and dice(x, y, z, 9).random() < chance:
            w.put("rust_stain_decal", x, y, z, facing or "north", face="wall" if facing else "floor")


def sanitary_pass(w: Yard) -> None:
    """X 73..81, Z -8..10, feet at 4. They went in to the plant through here: clean clothes off at the west wall, a hood and a suit on, and out again under the showers.
    At the last they threw all they could find before the gate, and the way past it is a block wide."""
    r = Rooms(w)
    y = 4
    # The wall between clean and foul, with the showers in it, and further along a way that was only ever hung with strips.
    for z in range(-8, 11):
        if z not in (-1, 0, 1, 7):
            w.fill(77, y, z, 77, y + 3, z, A + "clinical_tile")
    w.fill(77, y + 3, -1, 77, y + 3, 1, A + "clinical_tile")
    w.fill(77, y + 2, 7, 77, y + 3, 7, A + "clinical_tile")
    for z in (-1, 0, 1):
        r.set("decon_shower_frame", 77, y, z, "east")
    for k in (0, 1):
        r.set("quarantine_strip_curtain", 77, y + k, 7, "east")
    # Clean: x 73..76
    r.plan(73, y, -8, """
        L L L .
        . . . .
        . . . .
        . . . b
        W . . b
        W . . .
        S . . .
        . . . .
        . . . .
        . . . .
        S . . .
        W . . b
        W . . b
        B . . .
        B . . .
        C . . .
        k . . g
        . . . .
        . . . .
    """, {"L": SHELF.format("south") + " x2", "b": "mess_bench west", "W": SHELF.format("east") + " x2", "S": "scrub_sink east", "B": "laundry_rack east", "k": "crate_stack east", "g": "biohazard_bin west",
          "C": ("crew_locker east", loot_marks(base=18))})
    for z in (-3, 2, 5):
        r.set("hazmat_rack", 76, y, z, "west")
    r.set("bunker_wall_clock", 73, y + 2, -4, "east", state="off")
    r.set("military_bulletin_board", 73, y + 2, 1, "east")
    # Foul: x 78..81. The sacks, two high, from wall to wall round the gate but for one block.
    for x, z in [(79, z) for z in range(-3, 4)] + [(80, -3), (81, -3), (81, 3)]:
        r.put("rice_sack " + ("west" if x == 79 else "north" if z < 0 else "south") + " layers=3 x2", x, y, z)
    r.plan(78, y, -8, """
        g . s .
        . . . .
        . . . k
        . . . k
    """, {"g": "biohazard_bin south", "s": "scrub_sink south", "k": "crate_stack west"})
    r.plan(78, y, 5, """
        . . . .
        . . . o
        . . . o
        . . . .
        . . . B
        p . . B
    """, {"o": "oil_drum west", "B": "laundry_rack west", "p": "sump_pump north"})
    for z in (-2, 2):
        r.set("military_sign", 81, y + 2, z, "west", symbol="radiation")
    for z in (-7, -5, 6, 9):
        r.set("bunker_wall_pipes", 81, y + 2, z, "west")
    r.lamps(y + 3, [(75, -5), (75, 4), (79, -6), (79, 7)], off=[(75, -5), (79, -6), (79, 7)], broken=[(75, 4)])
    r.tray(y + 3, 74, -8, 10, along="z")
    r.done()
    w.set(75, y + 3, 4, A + "industrial_lamp", {"facing": "north", "state": "off"})
    drips(w, [(81, y + k, z, "west") for k in (0, 1) for z in range(4, 11)] + [(x, y, z, None) for x in (78, 79, 80) for z in range(4, 11)], 0.3)
    frost(w, 73, 76, -8, 10, y, 0.4)


def port_passage(w: Yard) -> None:
    """X 74..109, Z 12..13, feet at 4: along the port plant, hot from end to end, not a crystal of frost in it. The pipes it was for run on both walls."""
    y = 4
    frames(w, 86, (12, 13), 12, y)
    frames(w, 98, (12, 13), 13, y)
    r = Rooms(w)
    for x in range(75, 110):
        if x not in (86, 98) and x % 3:
            r.set("bunker_wall_pipes", x, y + 2, 13, "north")
    r.put("industrial_toolbox north", 81, y, 13, loot_marks(base=25))
    r.put("mechanical_parts_crate south", 104, y, 12, loot_marks(base=25))
    r.put("pipe_valve north", 78, y, 13)
    r.put("oil_drum west x2", 91, y, 13)
    r.put("crate_stack south x2", 94, y, 12)
    r.put("sump_pump south", 89, y, 12)
    r.put("pipe_valve south", 101, y, 12)
    r.put("coiled_mooring_rope north", 107, y, 13)
    for x in (80, 92, 105):
        r.set("electric_breaker" if x == 92 else "soviet_gauge_panel", x, y + 1, 12, "south", state="broken" if x == 92 else "off")
    r.done()
    drips(w, [(x, y + k, z, f) for x in range(74, 110) for k in (0, 1) for z, f in ((13, "north"), (12, "south"))] + [(x, y, z, None) for x in range(74, 110) for z in (12, 13)], 0.34)
    # A decal on a wall of glass or door would hang in the air.
    for x in range(74, 110):
        for k in (0, 1, 2):
            for z, back in ((13, 14), (12, 11)):
                if w.at(x, y + k, z) == A + "rust_stain_decal" and w.get(x, y + k, z)[1]["face"] == "wall" and w.at(x, y + k, back) not in FULL_CUBE_BLOCKS:
                    w.set(x, y + k, z, AIR)


def frames(w: Yard, x: int, zs, door: int, y: int) -> None:
    """A watertight frame that breaks a long passage, its door to one side."""
    for z in zs:
        w.fill(x, y, z, x, y + 3, z, HULL)
    w.place_door(x, y, door, A + "ship_door", "east")


def starboard_passage(w: Yard) -> None:
    """X 72..109, Z -13..-11, feet at 4: the clean way aft, white with frost all along, shut from its after end."""
    y = 4
    frames(w, 86, (-13, -12, -11), -13, y)
    frames(w, 98, (-13, -12, -11), -11, y)
    r = Rooms(w)
    for x in range(73, 109):
        if x not in (85, 86, 87, 97, 98, 99) and x % 4:
            r.set("bunker_wall_pipes", x, y + 2, -13, "south")
    r.tray(y + 2, -11, 72, 108, but=(86, 98))
    r.put("crate_stack south x2", 77, y, -13)
    r.put("crate_stack south", 78, y, -13)
    r.put("coiled_mooring_rope north", 82, y, -11)
    r.put("oil_drum south", 91, y, -13)
    r.put("oil_drum south x2", 92, y, -13)
    r.put(SHELF.format("north"), 94, y, -11)
    r.put("mess_bench north", 90, y, -11)
    r.put("crate_stack south x2", 103, y, -13)
    r.put("coiled_mooring_rope north", 105, y, -11)
    r.set("life_ring_cabinet", 80, y + 1, -11, "north")
    r.set("fire_extinguisher", 101, y + 1, -11, "north")
    r.set("electric_breaker", 107, y + 1, -11, "north", state="off")
    r.done()
    frost(w, 72, 109, -13, -11, y, 0.62)


def pump_room(w: Yard) -> None:
    """X 111..117, Z -10..-3, feet at -6: he went down through the well in its floor, and came up here to warm his hands."""
    y = -6
    r = Rooms(w, keep=[(x, y, z) for x in (111, 114) for z in (-5, -4)] + [(112, y, -3), (113, y, -3)])
    r.plan(111, y, -10, """
        P . P . P . T
        . . . . . . .
        . . . . . . .
        v . . . . . .
        . . . . . . .
        . . . . . . .
        . . . . . . r
        o . . . b . o
    """, {"P": "sump_pump south", "T": ("industrial_toolbox west", loot_marks(base=26)), "v": "pipe_valve east", "r": "coiled_mooring_rope west", "o": "oil_drum west", "b": "mess_bench north"})
    for x in (112, 114, 116):
        r.set("pipe_large", x, y, -10, None, axis="y")
        r.set("pipe_large", x, y + 1, -10, None, axis="y")
        r.set("pipe_large", x, y + 2, -10, None, axis="y")
    r.set("soviet_gauge_panel", 111, y + 1, -8, "east", state="off")
    r.set("electric_breaker", 111, y + 1, -9, "east", state="off")
    r.set("life_ring_cabinet", 117, y + 1, -5, "west")
    r.lamps(y + 3, [(114, -7)], off=[(114, -7)])
    r.done()
    for x in (112, 113):
        w.railing(x, y, -6, "north")
    drips(w, [(x, y, z, None) for x in range(111, 118) for z in range(-7, -2) if w.at(x, y - 1, z) != WATER], 0.3)


def bell(w: Yard) -> None:
    """The diving bell under the ice to starboard, dry: a ledge to climb onto, a bench, the shovel he scraped the intake with, and air."""
    x0, x1, z0, z1, y0, y1 = L.BELL
    w.fill(x0, y0, z0, x1, y1, z1, TANK)
    w.clear_air(x0 + 1, y0, z0 + 1, x1 - 1, y1 - 1, z1 - 1)
    for x in range(x0 + 1, x1):
        for z in (z0 + 1, z0 + 2):
            w.sunk(GRATING, x, y0 - 1, z, "north")
    w.put("industrial_toolbox", x0 + 1, y0, z0 + 1, "south", loot_marks(base=30))
    w.put("mess_bench", x0 + 3, y0, z0 + 1, "south")
    w.put("soviet_gauge_panel", x0 + 2, y0 + 1, z0 + 1, "south", state="off")
    mid = ((x0 + x1) // 2, (z0 + z1) // 2 + 1)
    for y in range(y1 + 1, 0):
        w.sunk("minecraft:chain", mid[0], y, mid[1], None, axis="y")


def fuel_store(w: Yard) -> None:
    """X 103..106, Z -8..-5, feet at 4, behind the gold badge. At its door the dose still reaches; before the lockers in its far corner it does not."""
    y = 4
    r = Rooms(w, keep=[(105, y, -7), (105, y, -8), (104, y, -5), (104, y, -6)])
    for z in (-8, -7, -6):
        r.put("locker west", 106, y, z, loot_marks(base=48, lock=DIRECTOR))
    r.put("locker south", 104, y, -8, loot_marks(base=48, lock=DIRECTOR))
    r.set("military_sign", 103, y + 1, -7, "east", symbol="radiation")
    r.done()


def waist_platforms(w: Yard) -> None:
    """What stands on the hall's two platforms and the gangway between the pits, feet at 4. On the front one they shut the plant down; aft one could not get
    any further from it than this."""
    y = 4
    r = Rooms(w, keep=[(x, y, z) for x in range(84, 108) for z in (-1, 0)] + [(84, y, 1), (107, y, 8), (107, y, 9), (106, y, 9)])
    for z in (-7, -6, 5):
        r.put("engine_control_panel east", 84, y, z)
    r.put("switchgear_cabinet east", 84, y, -9)
    r.put("switchgear_cabinet east", 84, y, 8)
    r.put("crate_stack south x2", 86, y, -9)
    for z, state in ((-5, "off"), (-4, "off"), (3, "broken"), (4, "broken"), (6, "broken")):
        r.set("soviet_gauge_panel", 84, y + 1, z, "east", state=state)
    r.put("equipment_crate west", 86, y, 6, loot_marks(base=22))
    r.put("oil_drum north", 85, y, 9)
    r.put("coiled_mooring_rope north", 87, y, 8)
    r.put("pipe_valve west", 87, y, -7)
    r.put("swivel_chair west", 85, y, -6)
    r.set("military_sign", 84, y + 2, -2, "east", symbol="radiation")
    r.set("military_sign", 84, y + 2, 2, "east", symbol="radiation")
    r.set("bunker_wall_clock", 84, y + 2, -5, "east", state="off")
    # The far end of the gangway, and by the pit on the after platform: each a step further in, each worth more.
    r.put("equipment_crate west", 103, y, 1, loot_marks(base=25))
    r.put("transit_case west", 107, y, 6, loot_marks(base=45))
    r.put("switchgear_cabinet west", 107, y, 3)
    r.put("sump_pump west", 107, y, 1)
    r.set("fire_extinguisher", 107, y + 1, 2, "west")
    r.done()


def crane_cab(w: Yard, x: int, y: int, z: int) -> None:
    """The cab of the crane that still stands; ``x``, ``y``, ``z``: the seat."""
    w.put("crane_seat", x, y, z, "west")
    w.put("industrial_toolbox", x + 1, y, z + 1, "north", loot_marks(base=24))


def crows_nest(w: Yard) -> None:
    """On the vent tower: from here one looks down on the round black patch amidships."""
    y = L.TOWER[5] + 1
    w.put("steel_footlocker", 67, y, 3, "north", loot_marks(base=14))
    w.put("bar_stool", 68, y, 1, "east")
    w.put("coiled_mooring_rope", 62, y, 3, "north")
