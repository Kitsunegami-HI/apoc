"""Generate the chemical plant (chemical_plant, T4, 128x44x128 in 16 tiles), one intact, weathered version.

What it is and what happened: twelve were on the night shift when the main of the third reactor went, in the pit of the hall. The gas is
heavy and has lain in the low places ever since: the pit and the floor round it, the tanks' bund, the siding, the sump under the ground,
the strong room's door in the warehouse. Eleven got out and left their boots before the gate; the twelfth stayed in the master control
room, over the hall, and shut the valves. What is seven blocks up or more is clean, and that room is entered from there. Four ways: straight
through the gas by the hall's only stairs; round by the office, the columns and the pipe walk; round by the warehouse and its bridge; or up
the ladder on the hall's front, over the roof and down through its broken glass, which costs a fall or two.

    X   4..60  Z   6..28   the siding, two tank cars under the loading rack; the loaders' duty room
    X  68..88  Z   9..29   the cooling tower; the chimney (95, 9); the transformers and the boiler house X92..122
    X   6..41  Z  35..66   the tanks in their bund; X22..40 Z70..88 the columns in their frame, the flare beside them
    X  43..46  Z  21..76   the pipe walk over the lane
    X  48..92  Z  36..92   the hall: pit, galleries at 7, strong rooms at 7 (worker) and 12 (director)
    X  97..122 Z  36..82   the warehouse: strong room (customs), high racks, loft at 7; the docks south of it, the park
    X  10..42  Z  96..116  office, sick bay, laboratory, strong room (worker)
    X  36..117 Z  79..110  the pipe level at -5

The outside is in chemical_plant_shell.py, floors, stairs and strong rooms in chemical_plant_floors.py, what stands in the open in
chemical_plant_yard.py, and the rooms in chemical_plant_rooms.py. Containers: 108 open, 20 behind doors.
"""
from __future__ import annotations

from collections import deque
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import chemical_plant_floors as floors  # noqa: E402
import chemical_plant_rooms as rooms  # noqa: E402
import chemical_plant_shell as outside  # noqa: E402
import chemical_plant_yard as yard  # noqa: E402
from jigsaw_writer import VoxelWorld, export_jigsaw_tiles  # noqa: E402
from nbt_writer import AIR_LIKE, BIG_SPECS, is_searchable_container, loot_marks  # noqa: E402
from chemical_plant_ways import Gas, beside, doors_that_open_on_nothing, everywhere, least_gas  # noqa: E402
from room_kit import Rooms, assert_all_in_reach  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "apoc-facility/src/main/resources/data/apoc_facility"
STRUCT_DIR = DATA / "structure/chemical_plant"
POOL_DIR = DATA / "worldgen/template_pool/chemical_plant"
PROC_DIR = DATA / "worldgen/processor_list/chemical_plant"

Y_MIN, Y_MAX = -6, 37
GROUND_LEVEL = 6
ACTIVE_TILES = [(tx, 0, tz) for tz in range(4) for tx in range(4)]
OPEN, LOCKED = 108, 20

# (x, y, z, radius, height, strength): each beside the thing it comes from.
TOXIC_GAS = [
    (34, 1, 14, 7.0, 3.0, 1.5),    # between the tank cars: the torn-off loading arm
    (26, 0, 63, 9.0, 3.0, 1.6),    # the bund: the small tank whose foot gave way
    (66, -1, 54, 12.0, 4.5, 1.8),  # the pit: the third reactor, out of its torn side; it lies on the floor and stands to a man's chest at the rim
    (58, -1, 46, 9.0, 4.0, 1.8),   # the pit's west: the main's own end
    (64, 1, 61, 14.0, 4.8, 1.8),   # the foot of the stairs: the feed line, torn right over it
    (86, -5, 88, 7.0, 3.0, 1.7),   # the sump under the hall
    (101, 1, 46, 7.0, 3.0, 1.5),   # the warehouse: drums rusted through before the strong room
]

SPAWN_MARKERS = [
    (90, 1, 105),    # the yard, behind the freight boxes
    (25, 1, 6),      # the siding, along the fence
    (61, 1, 9),      # beyond the buffer stop
    (22, 1, 30),     # the road between the siding and the bund
    (78, 0, 23),     # in the cooling tower
    (90, 1, 33),     # behind the hall
    (22, 0, 43),     # the bund, between the big tanks and the bedded ones
    (38, 0, 54),     # the bund, by the small tanks
    (25, 1, 88),     # under the columns
    (80, -1, 51),    # the pit, behind the reactor's fallen head
    (81, -1, 49),    # the pit's far corner
    (54, 1, 63),     # the hall, by the presses
    (86, 1, 82),     # the hall, the pump shop
    (64, 1, 77),     # the hall, under the first strong room's landing
    (101, 1, 40),    # the warehouse, the way in from the north
    (118, 1, 53),    # the warehouse, behind the racks
    (105, 1, 80),    # the warehouse, the packers
    (116, 1, 12),    # behind the second boiler
    (107, 1, 28),    # the switch room
    (25, 1, 106),    # the office's passage
    (30, 7, 106),    # its upper passage
    (50, -5, 95),    # the south gallery
    (92, -5, 95),    # the south gallery, past the second link
    (108, -5, 87),   # the den, behind their sheets
]

SURGERY_BEDS = [(22, 1, 98, "north", "apoc_medical:surgery_bed")]

ENTRANCE = (64, 1, 122)
TARGETS = {
    "the yard": (64, 1, 104), "the blue box": (50, 1, 101), "the siding": (30, 1, 11), "the loading rack": (30, 6, 18), "the bund": (23, 0, 50),
    "the first deck": (30, 7, 86), "the second deck": (28, 13, 80), "the pipe walk": (44, 7, 30), "its way into the hall": (47, 7, 44),
    "the cooling tower": (72, 0, 20), "the boiler house": (112, 1, 20), "the switch room": (106, 1, 26), "the duty room": (53, 1, 23),
    "the pit": (75, -1, 54), "the hall": (70, 1, 80), "the wash-down room": (53, 1, 85), "the dosing booth": (84, 1, 89),
    "the west gallery": (50, 7, 62), "the north gallery": (78, 7, 38), "the east gallery": (90, 7, 60), "the cross": (69, 7, 50),
    "the store": (59, 7, 83), "the master control room": (65, 12, 80), "the strong room": (103, 1, 45), "the racks": (112, 1, 60),
    "the forwarding office": (116, 1, 75), "the loft": (108, 7, 72), "the balance room": (116, 7, 75), "the warehouse's gallery": (99, 7, 50),
    "the sky bridge": (94, 7, 72), "the docks": (103, 0, 95), "the pump well": (113, 1, 88),
    "the lobby": (36, 1, 107), "the lockers": (15, 1, 107), "the showers": (15, 1, 100), "the sick bay": (26, 1, 100), "the dispatchers": (26, 1, 112),
    "the laboratory": (28, 7, 100), "the archive": (14, 7, 112), "the cold room": (30, 7, 112), "quality": (38, 7, 110), "the office's store": (23, 7, 106),
    "the office's roof": (30, 12, 104), "the cables": (40, -5, 107), "the south gallery": (50, -5, 95), "the pumps": (64, -5, 90), "the sump": (86, -5, 90),
    "the clean way round": (84, -5, 95), "the den": (105, -5, 88),
}
LOCKED_SEEDS = [(16, 7, 101), (54, 7, 83), (112, 1, 45), (76, 12, 80)]


class Boxes:
    """Puts the searched containers, and counts those that are and what they are worth."""

    def __init__(self, r: Rooms) -> None:
        self.r, self.open, self.locked = r, 0, 0

    def __call__(self, what: str, x: int, y: int, z: int, base: int, wall: str | None = None) -> None:
        self.open += 1
        self._put(what, x, y, z, base, wall)

    def behind(self, what: str, x: int, y: int, z: int, base: int) -> None:
        self.locked += 1
        self._put(what, x, y, z, base, None)

    def _put(self, what: str, x: int, y: int, z: int, base: int, wall: str | None) -> None:
        if wall:
            self.r.set(what, x, y, z, wall, loot_marks(base=base))
        else:
            self.r.put(what, x, y, z, loot_marks(base=base))


def _tile_bounds(tx: int, ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    return tx * 32, Y_MIN, tz * 32, 32, Y_MAX - Y_MIN + 1, 32


def _tile_of(x: int, y: int, z: int) -> tuple[int, int, int]:
    return x // 32, 0, z // 32


def raise_plant(furnished: bool = True) -> tuple[VoxelWorld, Boxes]:
    w = VoxelWorld(0, 127, Y_MIN, Y_MAX, 0, 127)
    p = outside.Plant(w, SPAWN_MARKERS)
    for stage in outside.stages(p) + floors.stages(p):
        stage(p)
    for x, y, z in SPAWN_MARKERS:
        if w.get(x, y - 1, z)[0].endswith("_catwalk"):
            p.set("weathered_concrete", x, y - 1, z)
    p.f.done()
    r = Rooms(w, markers=SPAWN_MARKERS, keep=rooms.WAYS)
    box = Boxes(r)
    if furnished:
        for stage in yard.stages() + rooms.stages():
            stage(p, r, box)
        yard.overgrown(p)
    for x, y, z, radius, height, strength in TOXIC_GAS:
        assert w.get(x, y, z)[0] == "minecraft:air", f"Gas would come out of {w.get(x, y, z)[0]} at {(x, y, z)}"
        w.set(x, y, z, "apoc_facility:toxic_gas_source", None,
              {"id": "apoc_facility:toxic_gas_source", "radius": radius, "height": height, "strength": strength})
    r.done()
    p.f.done()
    return w, box


def check(w: VoxelWorld) -> int:
    """What the shared audit does not look at. Gives how many blocks hold on by a flight of stairs alone, or are
    a source of gas in mid air, which it would call loose."""
    wrong = []
    for (x, y, z), (name, props, _) in w.cells.items():
        short = name.split(":", 1)[1]
        # The box is written to its edge, so that the land round it meets turf and no wall of soil
        if short == "town_soil" and any(w.get(x + dx, y, z + dz)[0] == "minecraft:air" for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            wrong.append(f"bare soil at {(x, y, z)}")
        if short == "steel_post" and props.get("axis") == "y" and w.get(x, y - 1, z)[0] == "minecraft:air":
            wrong.append(f"a post on nothing at {(x, y, z)}")
        if short in ("industrial_lamp", "high_bay_lamp") and w.get(x, y + 1, z)[0].split(":", 1)[1] in ("air", "metal_catwalk", "concrete_canopy"):
            wrong.append(f"a lamp at {(x, y, z)} that nothing holds: {w.get(x, y + 1, z)[0]} over it")
        # What joins on in a row lies across the way it faces
        if short in ("cable_trench_grate", "conveyor_belt") and props.get("variant", "0") in ("0", "1") and not (short == "conveyor_belt" and props.get("variant") == "1"):
            along = ((1, 0), (-1, 0)) if props["facing"] in ("north", "south") else ((0, 1), (0, -1))
            across = ((0, 1), (0, -1)) if along[0][0] else ((1, 0), (-1, 0))
            same = lambda ways: any(w.get(x + dx, y, z + dz)[0] == name for dx, dz in ways)
            if same(across) and not same(along):
                wrong.append(f"{short} at {(x, y, z)} lies across its row")
        if name in BIG_SPECS:
            part = int(props["part"])
            if part and _tile_of(x, y, z) != _tile_of(*_origin(name, props, (x, y, z))):
                wrong.append(f"{short} at {(x, y, z)} goes over the edge of a tile")
    # The glass of the roof has the hall behind it
    for (x, y, z), (name, _, _) in w.cells.items():
        if y > 10 and name.endswith("sawtooth_skylight") and w.get(x, y, z + 1)[0] != "minecraft:air" and not w.get(x, y, z + 1)[0].endswith("_stairs"):
            wrong.append(f"a skylight at {(x, y, z)} with {w.get(x, y, z + 1)[0]} behind it")
    missing = 128 * 128 * (Y_MAX - Y_MIN + 1) - len(w.cells)
    if missing:
        wrong.append(f"{missing} cells not written")
    placed = {k for k, (name, _, _) in w.cells.items() if name not in AIR_LIKE and not name.endswith("_source")}
    sides = ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))
    steps = tuple((dx, dy, dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)) for dy in (1, -1))

    def held(by_stairs: bool) -> set:
        seen = {k for k in placed if k[1] <= 0}
        todo = deque(seen)
        while todo:
            x, y, z = todo.popleft()
            stairs = by_stairs and w.get(x, y, z)[0].endswith("_stairs")
            for dx, dy, dz in sides + (steps if stairs else ()):
                k = (x + dx, y + dy, z + dz)
                if k in placed and k not in seen and ((dx, dy, dz) in sides or w.get(*k)[0].endswith("_stairs")):
                    seen.add(k)
                    todo.append(k)
        return seen
    held_by_stairs = held(True)
    wrong += [f"{w.get(*k)[0]} at {k} hangs on nothing" for k in sorted(placed - held_by_stairs)]
    assert not wrong, f"{len(wrong)} wrong:\n  " + "\n  ".join(wrong[:40])
    beside_nothing = lambda k: all((k[0] + d[0], k[1] + d[1], k[2] + d[2]) not in placed for d in sides)
    return len(held_by_stairs) - len(held(False)) + sum(name.endswith("_source") and k[1] > 0 and beside_nothing(k) for k, (name, _, _) in w.cells.items())


def check_ways(w: VoxelWorld) -> None:
    """Gas is worth a mask: to the master control room one goes through some of it whichever way one comes to the hall's stairs, or a long way round, west or
    east, through none; and none of what lies in the pit is had without some. This walk climbs no ladders: the fourth way, over the roof, it does not see."""
    gas, door = Gas(w, TOXIC_GAS), TARGETS["the master control room"]
    west, east = (lambda x, y, z: 43 <= x <= 48 and y >= 6), (lambda x, y, z: 92 <= x <= 97 and y >= 6)
    through = least_gas(w, gas, ENTRANCE, [door], lambda *at: west(*at) or east(*at))
    ways = {"west": least_gas(w, gas, ENTRANCE, [door], east), "east": least_gas(w, gas, ENTRANCE, [door], west)}
    print("to the control room, blocks of gas and of way: by the stairs", through, ways)
    assert through[0] >= 7 and least_gas(w, lambda *at: False, ENTRANCE, [door], lambda *at: west(*at) or east(*at))[1] < 100, f"By the hall's stairs it is {through}"
    assert all(way[0] == 0 and way[1] > 140 for way in ways.values()), f"Round it is {ways}"
    for (x, y, z), (name, props, _) in w.cells.items():
        if y == -1 and 57 <= x <= 87 and 43 <= z <= 59 and is_searchable_container(name, props):
            least = least_gas(w, gas, ENTRANCE, beside(w, x, y, z))
            print(f"  {name} at {(x, y, z)}: {least}")
            assert least[0] >= 4, f"{name} at {(x, y, z)} is had for {least}"
    wrong = doors_that_open_on_nothing(w, everywhere(w, ENTRANCE))
    assert not wrong, "\n  ".join(wrong)


def _origin(name: str, props: dict, at: tuple[int, int, int]) -> tuple[int, int, int]:
    from nbt_writer import big_cell
    dx, dy, dz = big_cell(name, 0, 0, 0, props["facing"], int(props["part"]))
    return at[0] - dx, at[1] - dy, at[2] - dz


def build_chemical_plant() -> VoxelWorld:
    w, box = raise_plant()
    w.auto_connect_blocks()
    by_stairs = check(w)
    unlocked, locked = w.audit(locked_seeds=LOCKED_SEEDS, entrance_seed=ENTRANCE, unlocked_targets=list(TARGETS.values()), hanging=by_stairs)
    assert_all_in_reach(w.cells, w.get, [ENTRANCE], w._has_support, but=rooms.UP_A_LADDER)
    check_ways(w)
    rooms.count_all(w)
    assert (unlocked, locked) == (box.open, box.locked) == (OPEN, LOCKED), f"{unlocked} open and {locked} locked, {box.open} and {box.locked} put, {OPEN} and {LOCKED} wanted"
    print(f"chemical_plant: {unlocked} open, {locked} behind doors")
    return w


def main() -> None:
    w = build_chemical_plant()
    meta = export_jigsaw_tiles(
        world=w,
        active_tiles=ACTIVE_TILES,
        root_tile=(2, 0, 2),
        tile_bounds_fn=_tile_bounds,
        tile_of_fn=_tile_of,
        anchor_name="chemical_plant_anchor",
        anchor_local_pos=(0, GROUND_LEVEL, 0),
        start_ground_level=GROUND_LEVEL,
        struct_dir=STRUCT_DIR,
        pool_dir=POOL_DIR,
        processor_dir=PROC_DIR,
        pool_prefix="apoc_facility:chemical_plant",
        processor_prefix="apoc_facility:chemical_plant",
        spawn_markers=SPAWN_MARKERS,
        surgery_beds=SURGERY_BEDS,
        ruin_breaches=0,
        include_ruined=False,
        write_pools_and_processors=True,
    )
    print(f"Exported chemical_plant: {len(meta)} tiles")


if __name__ == "__main__":
    main()
