"""The substation in the hills, ``relay_substation`` (T2, 44 x 26 x 40, one template): a pylon, two gantries with four transformers
between them, and the house of two storeys they are run from, in a fence.

**What happened.** The line came down in a storm: it hangs from the pylon, and one of the two wires over the yard snapped and lies across
the gravel. Three of the four bays are dead. Two men were putting up a new wire: their van, the reel and the tools stand where it lies.
The third ran the last bay from a trailer in the yard, for the town below, and sat up with its panel: it is lit still, his chair before it,
his bedding and a stove behind. Three bunks, three lockers, one pair of boots; his car stands where he left it.

One comes in by the gate, half of which stands open, or over the fence where it is down on the east side; the house has two doors and a ladder to its roof.
One storeroom is locked (its key, 3 to search); 17 more. y 0 is the ground, two layers up in the template.

    uv run --no-project --python 3.14 python -B -X utf8 tools/structures/build_relay_substation.py
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from factory_kit import AIR, Site, dice, export  # noqa: E402
from nbt_writer import loot_marks  # noqa: E402
from room_kit import Rooms, assert_all_in_reach, count  # noqa: E402

PLASTER, CONCRETE, GRAVEL, SOIL = "town_plaster_white", "weathered_concrete", "road_gravel_shoulder", "town_soil"
SPAWN_MARKERS = [
    (8, 1, 9),     # beside the pylon, behind the transformers
    (38, 1, 6),    # behind the house
    (32, 6, 16),   # the control room, away from the stairs
]
UNLOCKED, LOCKED = 17, 3
WEST, EAST = 10, 18                                                     # the two wires, under the ends of the pylon's lower arms


def rope(w: Site, x: int, z: int, heights: list[int]) -> None:
    """A wire along z over ``x``: how high its underside is where cell ``z`` begins, where the next does ..., in eighths of a block."""
    for k, (a, b) in enumerate(zip(heights, heights[1:])):
        y = min(a, b) // 8
        assert max(a, b) <= 8 * y + 8, f"The wire leaves its cell at {(x, y, z + k)}: {a} to {b}"
        w.put(x, y, z + k, f"steel_cable {'north' if a >= b else 'south'} height={min(a, b) - 8 * y} rise={abs(a - b)}")


def hangs(w: Site, x: int, y0: int, y1: int, z: int, side: str) -> None:
    """A wire straight down, on that side of the cells."""
    w.box(x, y0, z, x, y1, z, f"steel_cable {side} height=0 rise=9")


def ground(w: Site) -> None:
    w.box(2, -2, 2, 42, -1, 32, SOIL)
    w.box(2, 0, 2, 42, 0, 32, GRAVEL)
    for x, z, n in ((5, 6, 5), (21, 5, 4), (24, 9, 5), (4, 25, 6), (12, 30, 4), (32, 28, 6), (38, 5, 5), (31, 4, 4)):
        for k in range(n):
            at = (x + k % 3, 0, z + k // 3 + (k % 2 and dice(x, k) > .5))
            w.put(*at, SOIL)
    # The road before the gate, which comes from nowhere any more, and the way in.
    for x in range(1, 43):
        for z in range(33, 38):
            end = min(x, 43 - x) - (z == 37) * 3
            if end < 6 and dice(x // 2, z, 7) * 6 > end:
                continue
            w.put(x, 0, z, GRAVEL if end < 6 and dice(x, z, 8) < .5 or z == 37 and dice(x, 9) < .5 else "asphalt_road")
    w.box(19, 0, 26, 26, 0, 32, "asphalt_road")
    for at in ((21, 0, 28), (22, 0, 28), (22, 0, 29), (21, 0, 29), (23, 0, 29), (24, 0, 34), (25, 0, 34), (25, 0, 35), (26, 0, 35), (15, 0, 35), (16, 0, 35), (16, 0, 36), (33, 0, 34), (34, 0, 34)):
        w.patch("road_cracked", at, of="asphalt_road")
    # What stands on concrete, and the ditch the cables lie in: from between the bays to the house.
    w.box(5, 0, 12, 23, 0, 24, CONCRETE), w.box(10, 0, 3, 18, 0, 11, CONCRETE), w.box(26, 0, 8, 40, 0, 24, CONCRETE)
    for x in range(8, 34):
        w.put(x, 0, 25, f"cable_trench_grate north variant={int(x in (12, 21, 29))}")
    for x in range(28, 37):
        w.put(x, 0, 18, f"cable_trench_grate north variant={int(x == 34)}")
    for z in range(15, 25):
        w.put(24, 0, z, f"cable_trench_grate east variant={int(z == 21)}")
    for x in range(25, 28):                                             # under the shutter and into the house
        w.put(x, 0, 18, "cable_trench_grate north variant=0")
    w.put(24, 0, 25, "cable_trench_grate north variant=3"), w.put(24, 0, 18, "cable_trench_grate east variant=3")    # where one ditch comes out of another


def fence(w: Site) -> None:
    """A foot of blocks, mesh and barbed wire over it. On the east it is down: one gets in there too."""
    down = {(42, z): high for z, high in ((24, 2), (25, 1), (26, 0), (27, 0), (28, 0), (29, 2))}    # how much of it still stands there
    for side, line in (("north", [(x, 2) for x in range(2, 43)]), ("south", [(x, 32) for x in (*range(2, 19), *range(27, 43))]),
                       ("west", [(2, z) for z in range(3, 32)]), ("east", [(42, z) for z in range(3, 32)])):
        for x, z in line:
            for y, what in enumerate(("town_block_wall", "wire_mesh_fence", f"wire_mesh_top {side}")[:down.get((x, z), 3)]):
                w.put(x, y + 1, z, what)
    w.put(42, 1, 26, "concrete_rubble west size=medium"), w.put(42, 1, 28, "concrete_rubble north size=large"), w.put(41, 1, 26, "concrete_rubble north size=small"), w.put(41, 1, 28, "concrete_rubble east size=medium"), w.put(43, 1, 26, "concrete_rubble south size=small"), w.put(43, 0, 26, SOIL), w.put(43, 0, 27, SOIL)
    # The gate: one leaf swung in, the other never opened.
    for x in (19, 26):
        w.box(x, 1, 32, x, 3, 32, CONCRETE), w.put(x, 4, 32, "parapet_cap south")
    w.box(19, 1, 29, 19, 2, 31, "wire_mesh_fence"), w.box(23, 1, 32, 25, 2, 32, "wire_mesh_fence")
    w.big(26, 2, 33, "substation_plate south"), w.put(19, 2, 33, "factory_safety_sign south symbol=high_voltage")
    w.big(16, 1, 30, "guard_booth south")


def switchyard(w: Site) -> None:
    w.big(11, 1, 4, "pylon_base north"), w.big(13, 9, 6, "pylon_body north"), w.big(10, 13, 6, "pylon_head north")
    for z in (13, 23):
        for x in (6, 14, 22):
            w.box(x, 1, z, x, 7, z, "gantry_steel_truss")
        w.box(6, 7, z, 22, 7, z, "gantry_steel_truss")
        for x in (WEST, EAST):
            w.box(x - 1, 8, z, x + 1, 8, z, "insulator_frame north")
    # Four transformers, each on its foot in a bed of gravel that would take its oil, with a low kerb round it; a wall between that is to stop a fire.
    w.box(14, 1, 15, 14, 3, 21, CONCRETE)
    for x, side in ((WEST, "west"), (EAST, "east")):
        for z in (14, 19):
            for k in range(-1, 5):
                w.put(x - 2, 1, z + k, "parapet_cap west"), w.put(x + 2, 1, z + k, "parapet_cap east")
            w.box(x - 1, 1, z - 1, x + 1, 1, z - 1, "parapet_cap north"), w.box(x - 1, 1, z + 4, x + 1, 1, z + 4, "parapet_cap south")
            w.box(x - 1, 0, z, x + 1, 0, z + 3, GRAVEL), w.box(x, 1, z + 1, x, 1, z + 2, CONCRETE)
            w.big(x, 2, z + 2 if side == "west" else z + 1, f"transformer_unit {side}")
            if (x, z) != (WEST, 19):                                    # its wire tore the leads off with it
                w.big(x, 4, z + 2 if side == "west" else z + 1, f"transformer_leads {side}")
    # The wires: down from the pylon's arms onto the first gantry, along to the second, and down to each transformer on the way.
    for x in (WEST, EAST):
        rope(w, x, 8, [104, 96, 88, 80, 75, 72, 72])
        rope(w, x, 14, [72, 68, 64]), hangs(w, x, 5, 7, 15, "south")
    rope(w, EAST, 16, [64, 62, 60, 60, 62, 64, 68, 72, 72]), hangs(w, EAST, 5, 7, 21, "north"), hangs(w, EAST, 8, 8, 24, "north")
    # The one to the west snapped: from the second gantry it hangs to the ground and lies across the yard.
    rope(w, WEST, 23, [72, 72]), hangs(w, WEST, 2, 8, 24, "north"), rope(w, WEST, 24, [16, 8, 8, 8, 8, 8])
    w.put(WEST, 1, 29, "ash_scorch_decal north")
    # The line over the hills is down too.
    hangs(w, WEST, 3, 12, 6, "south"), rope(w, WEST, 3, [8, 8, 8, 16, 24]), hangs(w, EAST, 7, 12, 6, "south")
    # Each has its switch on the wall between: one is live.
    for z in (15, 20):
        w.put(13, 2, z, "electric_breaker west state=off"), w.put(15, 2, z, f"electric_breaker east state={'on' if z == 20 else 'off'}")
    w.put(14, 2, 22, "factory_safety_sign south symbol=flammable"), w.put(14, 3, 22, "port_warning_strobe south state=off")
    w.put(6, 2, 24, "factory_safety_sign south symbol=high_voltage"), w.put(22, 2, 24, "factory_safety_sign south symbol=hard_hat")


def house(w: Site) -> None:
    """Two storeys, x 28..38 and z 10..22 inside: one stands at y 1 and y 6, on the roof at 11."""
    w.box(27, 1, 9, 39, 11, 23, PLASTER)
    w.ring(27, 1, 9, 39, 1, 23, CONCRETE), w.ring(27, 5, 9, 39, 5, 23, CONCRETE), w.ring(27, 10, 9, 39, 10, 23, CONCRETE)
    for x, z in ((27, 9), (39, 9), (27, 23), (39, 23)):
        w.box(x, 1, z, x, 11, z, CONCRETE)
    w.clear_air(28, 1, 10, 38, 4, 22), w.clear_air(28, 6, 10, 38, 9, 22), w.clear_air(28, 11, 10, 38, 11, 22)
    w.box(28, 5, 10, 38, 5, 22, CONCRETE), w.box(28, 10, 10, 38, 10, 22, "town_roof_felt")
    for x in range(27, 40):
        w.put(x, 12, 9, "parapet_cap north"), w.put(x, 12, 23, "parapet_cap south")
    for z in range(10, 23):
        w.put(27, 12, z, "parapet_cap west"), w.put(39, 12, z, "parapet_cap east")
    w.patch(f"{PLASTER}_worn", (28, 9, 23), (29, 9, 23), (29, 8, 23), (30, 9, 23), (38, 3, 23), (38, 2, 23), (37, 3, 23), (27, 8, 22), (27, 9, 22), (27, 8, 21), (27, 9, 21), (27, 3, 12), (27, 2, 12), (27, 2, 13), (27, 3, 13),
            (39, 8, 15), (39, 7, 15), (39, 7, 16), (39, 6, 16), (39, 3, 12), (39, 3, 13), (39, 2, 12), (36, 7, 9), (37, 7, 9), (37, 8, 9), (31, 2, 9), (31, 3, 9), (32, 3, 9), (32, 4, 9), of=PLASTER)
    # The storeroom, inside the plaster: the walls nobody breaks are not to be seen from the yard.
    w.build_architectural_vault(28, -1, 10, 34, 5, 16)
    # Its lid is the floor upstairs. The same tile goes on from wall to stairs, or it would show where the storeroom is.
    w.box(28, 5, 10, 38, 5, 17, "mall_terrazzo_tile"), w.box(28, 5, 10, 35, 5, 15, "reinforced_architectural_floor")
    for x in (30, 31, 32):
        for y in (0, 1, 2, 3):
            for z in (15, 16):
                w.put(x, y, z, "reinforced_door_frame")
    w.clear_air(31, 1, 15, 31, 2, 15)
    w.place_door(31, 1, 16, "apoc_facility:armory_grate_door", "south", lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    w.put(30, 2, 14, "emergency_exit_button north powered=false")
    # Ways in, up and out.
    w.clear_air(34, 1, 23, 35, 2, 23), w.place_double_swing_door(35, 1, 23, "south")
    w.box(33, 3, 24, 36, 3, 24, "concrete_canopy south")
    w.clear_air(39, 1, 18, 39, 2, 18), w.place_door(39, 1, 18, "apoc_facility:hospital_swing_door", "east")
    w.clear_air(27, 1, 17, 27, 3, 19), w.box(27, 3, 17, 27, 3, 19, "roller_shutter west state=half")
    w.box(28, 5, 19, 34, 5, 22, "town_wood_slab type=double waterlogged=false"), w.box(36, 5, 19, 38, 5, 22, "clinical_tile")
    w.box(28, 4, 19, 38, 4, 22, CONCRETE)    # so that neither shows from below
    w.clear_air(37, 5, 12, 38, 5, 16)
    for i in range(5):
        for x in (37, 38):
            w.put(x, 1 + i, 16 - i, "steel_stairs north half=bottom shape=straight")
    w.box(36, 6, 12, 36, 6, 16, "catwalk_railing west"), w.box(37, 6, 17, 38, 6, 17, "catwalk_railing south")
    w.box(40, 1, 22, 40, 12, 22, "caged_ladder east")
    # Upstairs, the wall between the control room and where they slept, and theirs from the wash place.
    w.box(28, 6, 18, 38, 9, 18, PLASTER), w.box(35, 6, 19, 35, 9, 22, PLASTER)
    w.clear_air(33, 6, 18, 33, 7, 18), w.place_door(33, 6, 18, "apoc_facility:hospital_swing_door", "south")
    w.clear_air(35, 6, 20, 35, 7, 20), w.place_door(35, 6, 20, "apoc_facility:sliding_door_wood", "east")
    # Windows: the control room looks out over the yard, the others are small.
    w.windows(27, (7, 8), (10, 14), "window_ribbon west", "wbwwb"), w.windows(27, 7, (21, 22), "window_sliding west", "wn")
    w.windows((28, 30), (7, 8), 23, "window_ribbon south", "wbw"), w.windows((32, 34), (7, 8), 23, "window_ribbon south", "wnb"), w.windows((36, 38), 8, 23, "window_frosted south", "wbw")
    w.windows((28, 30), (2, 3), 23, "window_ribbon south", "wbw"), w.windows((37, 38), 3, 23, "window_ribbon south", "nw")
    w.windows((28, 30), 9, 9, "window_ribbon north", "wwb"), w.windows((32, 33), 9, 9, "window_ribbon north", "nw"), w.windows((36, 37), (2, 3), 9, "window_sliding north", "bw")
    w.windows(39, (7, 8), (11, 13), "window_ribbon east", "wbw"), w.windows(39, 8, (20, 21), "window_frosted east", "wb"), w.windows(39, (2, 3), (20, 21), "window_sliding east", "wn")


def dress(w: Site) -> None:
    """What hangs on the house, what has grown, what lies about outside."""
    w.box(31, 1, 24, 31, 11, 24, "concrete_pilaster south"), w.box(26, 1, 16, 26, 11, 16, "concrete_pilaster west"), w.box(26, 1, 20, 26, 11, 20, "concrete_pilaster west")
    for x in (31, 35):
        w.box(x, 1, 8, x, 11, 8, "concrete_pilaster north")
    for z in (14, 19):
        w.box(40, 1, z, 40, 11, z, "concrete_pilaster east")
    # By the shutter, where the cabinets give off their heat.
    w.put(26, 2, 21, "vent_grate west"), w.put(26, 2, 22, "vent_grate west"), w.put(26, 3, 21, "vent_grate west"), w.put(26, 3, 22, "vent_grate west")
    # The back: its cooling, the pipes from the ditch up to the second floor, a flue.
    w.put(29, 1, 8, "ac_outdoor_unit north"), w.put(30, 1, 8, "ac_outdoor_unit north"), w.put(33, 2, 8, "exhaust_fan north state=off"), w.put(33, 1, 8, "rust_stain_decal north face=wall")
    w.box(34, 1, 8, 34, 10, 8, "downpipe north"), w.put(28, 7, 8, "exhaust_fan north state=broken"), w.put(29, 7, 8, "wall_vent north")
    w.put(38, 6, 8, "rust_stain_decal north face=wall"), w.put(38, 7, 8, "wall_vent north"), w.put(37, 1, 8, "gas_meter north")
    w.box(40, 1, 10, 40, 10, 10, "downpipe east"), w.put(40, 6, 18, "window_box_ac east"), w.put(40, 3, 16, "wall_vent east")
    w.put(37, 1, 24, "ac_outdoor_unit south"), w.put(38, 2, 24, "electric_meter south"), w.put(34, 9, 24, "rust_stain_decal south face=wall"), w.put(34, 10, 24, "wall_vent south")
    w.box(26, 1, 15, 26, 10, 15, "downpipe west"), w.put(26, 1, 21, "rust_stain_decal west face=wall"), w.put(26, 6, 12, "rust_stain_decal west face=wall")
    w.put(28, 11, 11, "roof_vent north"), w.put(31, 11, 11, "roof_vent north")
    # On the east it reaches up to the broken pane of the control room: one gets in there.
    w.climb("west", (40, 1, 12), (40, 2, 12), (40, 3, 12), (40, 4, 12), (40, 5, 12), (40, 6, 12), (40, 1, 13), (40, 2, 13), (40, 3, 13), (40, 4, 11), (40, 5, 11), (40, 6, 11), (40, 1, 11), (40, 2, 11), (40, 3, 11))
    w.climb("east", (26, 1, 10), (26, 2, 10), (26, 3, 10), (26, 4, 10), (26, 1, 11), (26, 2, 11), (26, 1, 22), (26, 1, 23), (26, 2, 23), (26, 3, 23), (26, 4, 23), (26, 5, 23))
    w.climb("south", (36, 1, 8), (36, 4, 8), (36, 5, 8)), w.climb("north", (29, 1, 24), (28, 1, 24), (27, 1, 24), (27, 2, 24), (27, 3, 24), (27, 4, 24), (27, 5, 24), (28, 4, 24))
    w.climb("west", (3, 1, 24), (3, 1, 25), (3, 2, 25), (3, 1, 9)), w.climb("south", (27, 1, 31), (28, 1, 31), (28, 2, 31), (34, 1, 31), (35, 1, 31), (35, 2, 31)), w.climb("north", (20, 1, 3), (21, 1, 3), (21, 2, 3), (36, 1, 3))
    w.climb("east", (41, 1, 5), (41, 1, 6), (41, 2, 6), (41, 1, 24), (41, 2, 24))
    w.grass((3, 29), (3, 30), (4, 30), (4, 4), (3, 5), (25, 4), (26, 3), (39, 3), (40, 4), (39, 30), (40, 30), (40, 29), (31, 31), (36, 27), (24, 11), (8, 4), (20, 9), (1, 31), (1, 30), (41, 31), (28, 34), (17, 33))
    w.weeds((5, 27), (4, 22), (3, 18), (4, 13), (6, 10), (9, 5), (21, 7), (25, 7), (25, 14), (25, 21), (33, 27), (38, 28), (34, 5), (37, 5), (24, 27), (18, 29), (8, 30), (20, 34), (31, 36))
    for x, z in ((5, 29), (38, 4), (29, 29), (7, 6), (23, 4)):
        w.put(x, 1, z, "shrub north")
    w.put(28, 1, 27, "utility_pole_base west band=false"), w.box(28, 2, 27, 28, 5, 27, "utility_pole west sheet=0"), w.put(28, 6, 27, "street_lamp_head west")
    w.put(27, 1, 28, "leaf_litter north"), w.put(34, 1, 25, "leaf_litter east"), w.put(30, 1, 26, "moss_carpet_patch south"), w.put(25, 1, 13, "broken_glass_debris south")
    w.put(23, 1, 35, "moss_carpet_patch north"), w.put(9, 1, 12, "moss_carpet_patch north")


def furnish(w: Site) -> None:
    keep = [(27, 1, 17), (27, 1, 18), (27, 1, 19), (28, 1, 17), (28, 1, 18), (28, 1, 19), (31, 1, 17), (34, 1, 22), (35, 1, 22), (34, 1, 24), (35, 1, 24), (38, 1, 18), (38, 1, 17), (37, 1, 17), (40, 1, 18), (37, 6, 10), (38, 6, 10), (37, 6, 11), (38, 6, 11), (36, 6, 11), (40, 1, 22), (40, 1, 23), (38, 11, 22)]
    r = Rooms(w, markers=SPAWN_MARKERS, keep=keep)

    # The yard: the two with the van, where the wire lies.
    r.put("kei_van west paint=1", 13, 1, 27, loot_marks(base=18))
    r.put("cable_reel east", 8, 1, 27), r.put("industrial_toolbox east", 9, 1, 26, loot_marks(base=18)), r.put("fuel_jerrycan north", 12, 1, 26)
    for x, z in ((11, 30), (7, 29), (12, 27)):
        r.put("traffic_cone north", x, 1, z)
    r.put("paper_box_stack south", 6, 1, 26), r.put("supply_pallet north", 5, 1, 26), r.put("marine_junction_cabinet south", 22, 1, 20, loot_marks(base=17))
    r.set("left_behind", 11, 1, 27, "south", thing="glove"), r.set("left_behind", 9, 1, 28, "south", thing="flask")
    # The third with his trailer, wired to the last bay.
    r.put("trailer_generator west state=on", 23, 1, 20), r.put("fuel_jerrycan west", 23, 1, 19), r.put("fuel_jerrycan south", 23, 1, 18), r.put("oil_drum north", 23, 1, 17)
    # By the west fence, what is kept for repairs.
    r.put("pallet_rack east condition=loaded", 3, 1, 14), r.put("pallet_rack east condition=loaded", 3, 1, 15), r.put("pallet_rack east condition=empty", 3, 1, 16)
    r.put("shipping_crate east", 3, 1, 19, loot_marks(base=16)), r.put("supply_pallet east", 3, 1, 20), r.put("supply_pallet north", 3, 1, 21)
    r.put("insulator_frame north", 3, 1, 11), r.put("insulator_frame north", 4, 1, 11)

    # Behind the house: an old transformer they never sent back, and its oil.
    r.put("transformer_unit north", 32, 1, 4), r.row("oil_drum north", 29, 1, 5, 30, 5), r.put("cable_reel west", 35, 1, 4), r.put("concrete_rubble north size=small", 22, 1, 6)
    r.put("pallet_rack south condition=empty", 24, 1, 5)
    # The third's car, where it has stood since; covers left over from the ditch.
    r.put("sedan_wreck west paint=1", 33, 1, 30), r.put("crate_stack north", 29, 1, 30), r.put("crate_stack east", 30, 1, 30), r.put("supply_pallet east", 30, 1, 28), r.put("supply_pallet north", 38, 1, 26)
    # The storeroom.
    r.put("equipment_crate south", 30, 1, 12, loot_marks(base=25)), r.put("industrial_shelf south condition=stocked", 31, 1, 12, loot_marks(base=22)), r.put("mechanical_parts_crate south", 32, 1, 12, loot_marks(base=24))
    r.put("supply_pallet west", 32, 1, 14)
    r.lamps(3, [(31, 13)])

    # Below: the switchgear in two rows back to back, one walks round it. The row to the door is the one the storm got.
    for x in range(29, 34):
        r.put("switchgear_cabinet north", x, 1, 20), r.put("switchgear_cabinet south", x, 1, 21)
    for x, on in ((28, False), (29, False), (33, False), (34, True)):
        r.set("soviet_gauge_panel", x, 3, 17, "south", state="on" if on else "off")
    r.set("electric_breaker", 34, 2, 17, "south", state="on"), r.set("factory_safety_sign", 32, 3, 17, "south", symbol="high_voltage")
    r.tray(3, 20, 28, 38), r.tray(3, 21, 28, 38)
    r.put("desk west bare", 38, 1, 20), r.put("steel_bookshelf west condition=empty", 38, 1, 21), r.put("customs_file_cabinet west", 38, 1, 22, loot_marks(base=19))
    r.set("fire_extinguisher", 36, 1, 22, "north"), r.put("crate_stack east", 35, 1, 14), r.set("first_aid_kit", 35, 2, 14, "east", loot_marks(base=18)), r.set("exit_sign", 36, 3, 22, "north", state="on"), r.set("bunker_wall_clock", 38, 3, 19, "west", state="off")
    r.set("ash_scorch_decal", 30, 1, 22, "north"), r.set("scattered_papers", 36, 1, 20, "east")
    # Round the corner, under the stairs: stores.
    r.put("industrial_shelf east condition=stocked", 35, 1, 12, loot_marks(base=18))
    r.put("hardware_shelf east condition=stocked", 35, 1, 13, loot_marks(base=19)), r.put("industrial_shelf east condition=empty x2", 35, 1, 11), r.put("workbench_vise south", 36, 1, 10), r.put("industrial_toolbox south", 37, 1, 10, loot_marks(base=18))
    r.put("steel_wardrobe south", 38, 1, 10, loot_marks(base=16)), r.put("cardboard_boxes east", 35, 1, 15, loot_marks(base=15)), r.put("cable_reel west", 38, 1, 12), r.put("paper_box_stack west", 38, 1, 13)
    r.set("electric_breaker", 35, 3, 13, "east", state="off")
    r.lamps(4, [(30, 17), (36, 17), (36, 11)], broken=[(30, 17)])

    # Above, the control room: a wall of dials, one of them alive, and his chair before it.
    for x in range(28, 36):
        r.put("switchgear_cabinet south", x, 6, 10)
    for x, on in ((28, False), (30, False), (32, False), (34, True)):
        r.set("soviet_gauge_panel", x, 8, 10, "south", state="on" if on else "off")
    for x in (29, 31, 33, 35):
        r.set("electric_breaker", x, 8, 10, "south", state="on" if x == 33 else "off")
    r.put("desk south", 29, 6, 13), r.put("office_desk south", 30, 6, 13), r.put("radio_station south state=off", 31, 6, 13), r.put("office_desk south", 28, 6, 13)
    r.set("swivel_chair", 34, 6, 12, "north"), r.set("left_behind", 35, 6, 12, "north", thing="blanket"), r.set("left_behind", 33, 6, 12, "west", thing="flask"), r.set("left_behind", 35, 6, 13, "north", thing="lantern")
    r.put("customs_file_cabinet north", 28, 6, 17, loot_marks(base=20)), r.put("steel_bookshelf north condition=empty", 29, 6, 17), r.put("steel_bookshelf north condition=empty", 30, 6, 17), r.put("server_rack north state=off", 35, 6, 17), r.put("server_rack north state=broken", 36, 6, 17)
    r.set("bunker_wall_clock", 31, 8, 17, "north", state="off")
    r.put("folding_table north", 29, 6, 15), r.put("folding_table north", 30, 6, 15)
    r.put("futon west", 34, 6, 14), r.put("field_stove north state=off", 33, 6, 13), r.put("paper_box_stack east", 28, 6, 15)
    r.set("broken_glass_debris", 28, 6, 12, "east"), r.set("scattered_papers", 30, 6, 14, "west"), r.set("scattered_papers", 31, 6, 15, "north")
    r.set("soviet_gauge_panel", 34, 8, 17, "north", state="off"), r.set("electric_breaker", 35, 8, 17, "north", state="off"), r.set("factory_safety_sign", 32, 8, 17, "north", symbol="high_voltage")
    r.tray(9, 12, 28, 36)
    r.lamps(9, [(31, 14), (36, 14)], broken=[(31, 14)])

    # Where they slept, three of them, and ate.
    r.put("bunk west x2", 28, 6, 22), r.put("bunk west", 28, 6, 19)
    r.put("locker north", 31, 6, 22, loot_marks(base=16)), r.put("locker north", 32, 6, 22, loot_marks(base=16)), r.put("steel_wardrobe north", 33, 6, 22, loot_marks(base=17))
    r.put("ration_box west", 34, 6, 22, loot_marks(base=15)), r.put("folding_table south", 31, 6, 19), r.put("tv_old south", 30, 6, 19), r.put("folding_chair north", 31, 6, 20)
    r.set("left_behind", 30, 6, 21, "east", thing="work_boots"), r.set("bunker_wall_clock", 32, 8, 19, "south", state="broken"), r.set("scattered_papers", 32, 6, 20, "south"), r.set("electric_breaker", 34, 8, 21, "west", state="off")
    for x in range(28, 35):
        r.set("bunker_wall_pipes", x, 9, 19, "south")
    r.lamps(9, [(31, 21)])
    # And cooked.
    r.put("kitchen_stove south", 36, 6, 19), r.put("kitchen_sink south", 37, 6, 19), r.put("kitchen_counter south", 38, 6, 19), r.put("folding_table north", 37, 6, 22), r.put("folding_chair west", 38, 6, 22), r.put("mall_trash_bin north", 36, 6, 22)
    r.put("water_dispenser_military west", 38, 6, 20), r.lamps(9, [(37, 21)], broken=[(37, 21)])

    # The roof: somebody was at the cooling, and could see both roads from up there.
    r.put("rooftop_ac_unit south", 34, 11, 14), r.put("transit_case south", 34, 11, 16, loot_marks(base=22)), r.put("tv_antenna south", 37, 11, 11), r.put("folding_chair west", 29, 11, 20), r.put("supply_pallet north", 36, 11, 16)
    r.set("left_behind", 30, 11, 20, "south", thing="paper_cup")
    r.done()


def build() -> Site:
    w = Site(0, 43, -2, 23, 0, 39)
    ground(w)
    w.clear_air(2, 1, 2, 42, 23, 36)
    fence(w), switchyard(w), house(w), dress(w), furnish(w)
    w.check()
    way_in = (22, 1, 35)
    unlocked, locked = w.audit(locked_seeds=[(31, 1, 13)], entrance_seed=way_in, unlocked_targets=[
        (22, 1, 28), (14, 1, 25), (13, 1, 18), (41, 1, 27),             # the yard, between the bays, where the fence is down
        (31, 1, 17), (30, 1, 22), (36, 1, 12),                          # before the storeroom, both sides of the switchgear, the stores
        (34, 6, 13), (33, 6, 20), (36, 6, 21)], hanging=4 + 12)         # the control room, the bunks, the kitchen; hanging: struts of the pylon's foot, and wires from cell to cell aslant
    assert_all_in_reach(w.cells, w.get, [way_in], w._has_support, but=[(34, 11, 16)])    # that one is up the ladder
    for name, room in {"switchgear": (28, 1, 17, 38, 22), "stores": (35, 1, 10, 38, 16), "control room": (28, 6, 10, 38, 17), "bunks": (28, 6, 19, 34, 22), "kitchen": (36, 6, 19, 38, 22)}.items():
        print(f"  {name}: {count(w, *room)}")
    assert (unlocked, locked) == (UNLOCKED, LOCKED), f"{unlocked} to search and {locked} locked, not {UNLOCKED} and {LOCKED}"
    return w


if __name__ == "__main__":
    export(build(), "relay_substation", SPAWN_MARKERS, ground_level=2)
