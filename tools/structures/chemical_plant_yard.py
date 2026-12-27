"""What stands in the open at the chemical plant, and what the years have done to it.

Twelve were on that night. Eleven came out through the wash-down room, through the tent before the gate, and left their boots there in a
row; their cars and bicycles are still in the park, for the keys hang in the lockers on the wrong side of the tent. The bus that was to
fetch them stands before the boom, which nobody raised.
"""
from __future__ import annotations

import math
import random

from chemical_plant_shell import BLOCKS, CONCRETE, GIRDER, GRATE, HOLE, QUAY, RAIL, SHELL, TRUSS, Face, Plant
from fitter import A, AIR
from nbt_writer import DIR_VEC, OPP, big, light_mast
from room_kit import Rooms


def container(p: Plant, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int, wall: str, through: str | None = None) -> None:
    p.fill(wall, x0, y0, z0, x1, y1, z1)
    p.fill("shipping_container_roof", x0, y1, z0, x1, y1, z1)
    if through == "x":
        p.air(x0, y0 + 1, z0 + 1, x1, y1 - 1, z1 - 1)
    elif through == "z":
        p.air(x0 + 1, y0 + 1, z0, x1 - 1, y1 - 1, z1)


def gate_yard(p: Plant, r: Rooms, box) -> None:
    """The last wash before the gate, eleven pairs of boots in a row, and the bus that came for them."""
    # The tent: tarpaulin over two showers, a curtain at each end
    for x in (60, 65):
        for z in (107, 113):
            p.fill("steel_scaffolding", x, 1, z, x, 3, z)
    p.fill("quarantine_tarp_roof", 60, 4, 107, 65, 4, 113, "south")
    p.fill("quay_concrete", 60, 0, 107, 65, 0, 113)
    for z in range(108, 113):
        for x, way in ((60, "west"), (65, "east")):
            for y in (1, 2, 3):
                if not (x == 65 and z in (109, 110)):
                    p.set("quarantine_tarp", x, y, z, way, open="false")
    for x in (61, 62, 63, 64):
        for z in (107, 113):
            p.set("quarantine_strip_curtain", x, 3, z, "south")
    r.put("decon_shower_frame south", 62, 1, 110)
    r.put("decon_shower_frame south", 63, 1, 110)
    r.put("biohazard_bin east", 61, 1, 112)
    r.put("water_jerrycan east", 61, 1, 109)
    r.put("hepa_air_scrubber west state=broken", 64, 1, 112)
    r.set("rust_stain_decal", 62, 1, 111, "north", face="floor")
    for x in range(59, 70):
        r.set("left_behind", x, 1, 114, "south", thing="work_boots")
    # The boom, down on one side; the guard's box; the bus
    big(p.w, "guard_booth", 55, 1, 117, "south")
    p.set("barrier_gate", 59, 1, 118, "north", open="false", powered="false")
    for x in (60, 61, 62, 63):
        p.set("barrier_gate_pole", x, 1, 118, "north", open="false")
    box("bus_wreck west", 73, 1, 113, 20)
    r.put("traffic_cone north", 72, 1, 110)
    r.put("traffic_cone north", 70, 1, 112)
    r.put("traffic_barrier south", 66, 1, 117)
    r.put("traffic_barrier south", 67, 1, 117)
    r.put("retractable_belt_post south", 59, 1, 113)
    r.put("retractable_belt_post south", 66, 1, 113)
    r.set("factory_safety_sign", 60, 2, 106, "north", symbol="toxic_gas") if not p.is_air(60, 2, 107) else None
    light_mast(p.w, 46, 1, 116, 8, "north")
    light_mast(p.w, 90, 1, 116, 8, "north")


def front_yard(p: Plant, r: Rooms, box) -> None:
    """Between the gate and the hall: two freight boxes to hide in, the pipe for a line that was never laid, planters by the office."""
    container(p, 47, 0, 100, 53, 3, 103, "shipping_container_blue", "x")
    r.put("crate_stack", 48, 1, 101)
    r.put("supply_pallet south", 50, 1, 102)
    box("industrial_toolbox south", 49, 1, 101, 20)
    r.set("scattered_papers", 52, 1, 101)
    container(p, 76, 0, 101, 83, 3, 104, "shipping_container_green")
    p.air(77, 1, 102, 82, 2, 103)
    p.air(76, 1, 102, 76, 2, 103)
    box("export_supply_pallet west", 82, 1, 102, 24)
    box("shipping_crate west", 82, 1, 103, 22)
    r.put("pallet_rack north condition=empty", 80, 1, 103)
    r.set("fallen_door", 74, 1, 103, "west")
    container(p, 76, 4, 101, 83, 7, 104, "shipping_container_red")
    # Pipe in two layers on its bearers, and what else lay ready for the fitters
    for y, z0, z1 in ((1, 95, 98), (2, 96, 97)):
        p.fill("pipe_large", 80, y, z0, 87, y, z1, axis="x")
    p.set("pipe_large_elbow", 89, 1, 96, "west")
    r.put("pipe_valve south", 89, 1, 98)
    r.put("cable_reel south", 90, 1, 100)
    r.put("cable_reel east", 91, 1, 101)
    box("pallet_cargo south", 60, 1, 96, 22)
    r.put("crate_stack x2", 62, 1, 95)
    r.put("supply_pallet south", 61, 1, 95)
    r.put("oil_drum south", 63, 1, 96)
    r.put("jersey_barrier north", 57, 1, 101)
    r.put("jersey_barrier north", 58, 1, 101)
    r.put("jersey_barrier east", 71, 1, 104)
    r.put("jersey_barrier east", 71, 1, 105)
    p.w.place_forklift_wreck(56, 1, 104, "east")
    # Before the office
    r.put("street_bench east", 45, 1, 112)
    r.put("mall_trash_bin east", 45, 1, 113)
    big(p.w, "phone_booth", 44, 1, 115, "east")
    r.put("planter south", 46, 1, 99)
    r.put("planter south", 47, 1, 97)


def lorries(p: Plant, r: Rooms, box) -> None:
    """The docks and the park: one lorry half loaded, the other berth empty; five cars and seven bicycles, twelve in all."""
    p.w.place_box_truck_wreck(102, 0, 90, "south")
    r.put("supply_pallet south", 104, 0, 88)
    r.put("crate_stack", 105, 0, 87)
    r.put("traffic_cone south", 107, 0, 94)
    r.put("traffic_cone south", 104, 0, 95)
    r.put("pallet_jack north", 107, 0, 88)
    box("pallet_cargo west", 111, 1, 85, 24)
    for x, z, what in ((98, 88, "concrete_rubble north size=small"), (109, 96, "oil_drum north"), (108, 97, "oil_drum north")):
        r.put(what, x, 0, z)
    for x, what in ((99, "kei_car north paint=1"), (103, "kei_van north paint=0"), (107, "kei_car north paint=3"), (111, "kei_truck north paint=2"),
                    (119, "kei_car north paint=0")):
        box(what, x, 1, 111, 16)
    # The shed for the bicycles, along the fence
    for z in (103, 107, 111):
        p.fill("steel_post", 121, 1, z, 121, 2, z, axis="y") if z < 111 else None
        p.fill("steel_post", 125, 1, z, 125, 2, z, axis="y") if z < 111 else None
    for x in range(121, 126):
        for z in range(102, 109):
            p.set("roof_tin_red_slab", x, 3, z, type="bottom")
    for z in range(102, 109):
        if z not in (103, 107):
            r.put(f"bicycle {'north' if z % 2 else 'south'}", 123 if z % 2 else 124, 1, z)
    r.put("bicycle west", 119, 1, 107)
    r.put("bicycle north", 122, 1, 100)


def back_yard(p: Plant, r: Rooms, box) -> None:
    """The north: the loading rack over the cars, drums that were never sent, the chimney's head on the fence."""
    box("rail_tank_car east", 27, 1, 13, 28)
    box("rail_tank_car east", 43, 1, 13, 30)
    # An arm over each car; the second was wrenched off its joint, and its hose lies between the two
    for x in (24, 40):
        p.set("pipe_large", x, 6, 17, axis="y") if x == 24 else p.set("pipe_valve", x, 6, 17, "east")
    p.set("pipe_large_elbow", 24, 7, 17, "north")
    p.fill("pipe_large", 24, 7, 15, 24, 7, 16, axis="z")
    p.set("pipe_large_elbow", 24, 7, 14, "south")
    p.fill("pipe_large", 24, 4, 14, 24, 6, 14, axis="y")
    p.set("pipe_large", 34, 1, 16, axis="x")
    p.set("pipe_large", 35, 1, 16, axis="x")
    box("industrial_toolbox north", 17, 6, 19, 22)
    box("transit_case north", 34, 6, 19, 28)
    r.put("fuel_jerrycan south", 28, 6, 18)
    r.set("left_behind", 38, 6, 19, "south", thing="glove")
    r.set("factory_safety_sign", 23, 2, 9, "north", symbol="flammable")
    r.set("factory_safety_sign", 39, 2, 9, "north", symbol="toxic_gas")
    r.set("factory_safety_sign", 14, 2, 21, "west", symbol="toxic_gas")
    for x, z, what in ((8, 25, "oil_drum north"), (9, 25, "oil_drum east"), (9, 26, "oil_drum north"), (10, 26, "burnt_drum north"), (12, 24, "supply_pallet north"),
                       (13, 24, "supply_pallet east"), (18, 27, "crate_stack x2"), (19, 27, "crate_stack"), (19, 26, "supply_pallet north"), (27, 26, "cable_reel south"),
                       (33, 28, "gabion_barrier"), (34, 28, "gabion_barrier x2"), (38, 25, "fuel_pipe_manifold south"), (21, 7, "crate_stack"), (22, 7, "supply_pallet south"),
                       (33, 7, "oil_drum south"), (34, 7, "oil_drum south"), (45, 7, "cable_reel south"), (56, 11, "oil_drum north"), (57, 11, "oil_drum north"), (57, 12, "oil_drum west")):
        r.put(what, x, 1, z)
    for z, x0, x1, y in ((31, 24, 31, 1), (32, 24, 31, 1), (31, 25, 30, 2)):
        p.fill("pipe_large", x0, y, z, x1, y, z, axis="x")
    # What the chimney lost: a piece of its ring still in one, the rest in blocks, over the fence and out
    rng = random.Random("chemical_plant chimney")
    big(p.w, "broken_slab", 92, 1, 1, "north")
    for x in range(89, 100):
        for z in range(0, 6):
            far = abs(x - 94) / 5 + abs(z - 3) / 5
            if p.is_air(x, 1, z) and rng.random() > far:
                p.loose("concrete_rubble", x, 1, z, rng.choice(tuple(DIR_VEC)), size=rng.choice(("small", "medium", "large")))
    p.loose("wire_mesh_fence", 98, 1, 2, None)
    # Between the tower and the hall: the cold water's pipes on their feet, and one of them split
    for z in (31, 33):
        p.fill("pipe_large", 60, 1, z, 88, 1, z, axis="x")
        for x in (66, 78):
            p.air(x, 1, z, x + 3, 1, z)
            p.fill("pipe_large", x, 1, z, x, 3, z, axis="y")
            p.fill("pipe_large", x + 3, 1, z, x + 3, 3, z, axis="y")
            p.fill("pipe_large", x + 1, 4, z, x + 2, 4, z, axis="x")
            p.set("pipe_large_elbow", x, 4, z, "east")
            p.set("pipe_large_elbow", x + 3, 4, z, "west")
        p.set("pipe_valve", 72, 1, z, "north")
        p.set("pipe_large_elbow", 59, 1, z, "east")
        p.set("pipe_large_elbow", 89, 1, z, "west")


def tower_basin(p: Plant, r: Rooms, box) -> None:
    """Under the cooling tower: a dry basin a step down, the slats overhead half gone, and somebody's box behind the middle pier."""
    box("equipment_crate south", 76, 12, 14, 30)
    r.put("steel_scaffolding", 77, 12, 15)
    r.put("cable_reel south", 82, 12, 14)
    r.put("fuel_jerrycan south", 75, 12, 14)
    r.set("left_behind", 74, 12, 15, "south", thing="glove")
    r.put("sump_pump east", 68, 12, 24)
    r.put("sump_pump west", 88, 0, 22)
    r.put("sump_pump west", 88, 0, 24)
    for x, z in ((68, 15), (72, 22), (80, 15), (84, 23), (87, 14), (76, 21)):
        r.set("moss_carpet_patch", x, 0, z)
    for x, z in ((69, 24), (80, 22), (85, 16)):
        r.set("leaf_litter", x, 0, z)
    for x, z, what in ((71, 15, "wood_debris north"), (70, 23, "wood_debris east"), (80, 25, "wood_debris south"), (85, 20, "concrete_rubble north size=small"), (68, 20, "oil_drum north"),
                       (76, 14, "steel_scaffolding"), (77, 14, "steel_scaffolding"), (87, 17, "supply_pallet north")):
        r.put(what, x, 0, z)
    # The middle fan's drum, where it was set down when they came to mend it
    rim = p.disc(78, 8, 3) - p.disc(78, 8, 2)
    for x, z in rim:
        for y in (1, 2):
            if not (x == 78 and z > 8):
                p.set(SHELL if y == 2 else GIRDER, x, y, z)
    r.put("cable_reel south", 83, 1, 7)
    r.put("fuel_jerrycan south", 74, 1, 9)


def bund(p: Plant, r: Rooms, box) -> None:
    """The bund: the valves at the foot of the two small tanks gave way, and what they held has lain here since."""
    # The three in their bed: gas that was made and never sent
    for z, base in ((38, 28), (42, 24), (46, 24)):
        box("rail_tank_car east", 31, 0, z, base)
    # The near one is open at the bottom
    for x, z in ((25, 62), (26, 62), (27, 62), (25, 56)):
        p.air(x, 1, z, x, 2, z) if (x, z) != (25, 56) else None
    p.set("rust_stain_decal", 26, 3, 63, "south", face="wall")
    # Pumps and lines between the tanks
    p.fill("pipe_large", 20, 0, 60, 22, 0, 60, axis="x")
    p.set("pipe_valve", 21, 0, 60, "north")
    p.fill("pipe_large", 30, 0, 58, 32, 0, 58, axis="x")
    p.fill("pipe_large", 26, 0, 51, 26, 0, 55, axis="z")
    p.set("pipe_valve", 26, 0, 53, "east")
    p.set("pipe_large_elbow", 26, 0, 50, "south")
    r.put("sump_pump west", 27, 0, 51)
    r.put("fuel_pipe_manifold west", 22, 0, 46)
    r.put("fuel_pipe_manifold north", 33, 0, 65)
    box("contraband_case north", 25, 0, 65, 38)
    box("transit_case north", 28, 0, 65, 38)
    box("equipment_crate west", 30, 0, 63, 38)
    r.put("cable_reel west", 39, 0, 63)
    r.put("oil_drum north", 34, 0, 64)
    r.put("burnt_drum north", 35, 0, 64)
    r.put("oil_drum west", 39, 0, 46)
    r.put("oil_drum west", 39, 0, 47)
    for x, z in ((22, 40), (23, 43), (40, 42), (34, 38), (24, 55), (32, 63), (22, 58), (40, 62), (35, 48), (36, 44)):
        r.set("moss_carpet_patch", x, 0, z)
    for x, z in ((30, 63), (33, 64), (22, 61), (40, 56), (21, 45), (31, 55)):
        p.loose("leaf_litter", x, 0, z)
    for x, z, what in ((22, 38, "sump_pump south"), (23, 38, "fuel_pipe_manifold south"), (40, 40, "cable_reel west"), (22, 64, "concrete_rubble north size=small"), (30, 55, "oil_drum north"),
                       (31, 57, "supply_pallet north"), (23, 65, "concrete_rubble east size=small"), (39, 38, "burnt_drum south")):
        r.put(what, x, 0, z)
    # What ran out of the near one set hard on the floor; numbers and a gauge on the two
    rng = random.Random("chemical_plant spill")
    for x in range(20, 34):
        for z in range(56, 66):
            far = math.hypot((x - 26) / 6, (z - 63) / 4)
            if p.w.get(x, -1, z)[0] == A + CONCRETE and rng.random() > far - .1:
                p.set("ash_ground", x, -1, z)
    for x, y, z, way, n in ((26, 4, 55, "north", 3), (36, 5, 55, "north", 4)):
        p.set("wall_number", x, y, z, way, face="wall", number=n)
    for x, y, z in ((25, 2, 55), (35, 2, 55)):
        r.set("soviet_gauge_panel", x, y, z, "north", state="broken")
    for x, z in ((34, 53), (35, 53), (38, 45), (39, 44), (36, 41), (23, 53), (39, 53), (37, 50)):
        r.set("rust_stain_decal", x, 0, z, "north", face="floor")
    for x, z, what in ((38, 39, "pipe_valve north"), (37, 44, "fuel_pipe_manifold west"), (36, 48, "supply_pallet north"), (35, 43, "sump_pump west"), (39, 50, "jersey_barrier north")):
        r.put(what, x, 0, z)
    for x, y, z, way in ((26, 5, 63, "south"), (36, 5, 63, "south"), (36, 2, 63, "south"), (13, 6, 65, "south"), (20, 7, 58, "east"), (19, 3, 40, "east")):
        if p.is_air(x, y, z):
            p.set("rust_stain_decal", x, y, z, way, face="wall")
    for x, z, way, n in ((20, 45, "east", 1), (20, 60, "east", 2)):
        p.set("wall_number", x, 8, z, way, face="wall", number=n)
    for x, z in ((24, 63), (26, 64), (30, 61), (23, 57), (29, 57)):
        r.set("rust_stain_decal", x, 0, z, "north", face="floor")
    for x, z, way in ((24, 34, "north"), (42, 49, "east"), (29, 67, "south")):
        r.set("factory_safety_sign", x + (way == "north") * 2, 2, z, way, symbol="toxic_gas")
    # The first tank's top: a watcher's place
    box("equipment_crate east", 9, 12, 43, 30)
    r.put("sleeping_bag south", 11, 12, 41)
    r.put("sandbag west layers=3 damaged=false", 9, 12, 45)
    box("transit_case north", 13, 12, 61, 28)
    r.put("fuel_jerrycan south", 12, 12, 45)
    r.put("roof_vent north", 13, 12, 58)


def frame_decks(p: Plant, r: Rooms, box) -> None:
    """The columns' decks: scaffolding still up round the third, that was being mended when the night began."""
    for x, z in ((25, 80), (29, 80), (25, 86), (29, 86), (24, 83)):
        p.fill("steel_scaffolding", x, 7, z, x, 9, z)
    box("industrial_toolbox south", 31, 7, 72, 24)
    box("transit_case west", 38, 13, 72, 28)
    box("equipment_crate north", 26, 31, 78, 32)
    r.put("pipe_valve south", 31, 7, 78)
    r.put("fuel_pipe_manifold north", 36, 7, 79)
    r.put("oil_drum north", 24, 7, 72)
    r.put("cable_reel south", 30, 13, 84)
    r.put("fuel_jerrycan east", 24, 13, 84)
    r.set("left_behind", 31, 7, 85, "south", thing="lunch_box")
    r.put("sump_pump south", 32, 1, 73)
    r.put("fuel_pipe_manifold south", 24, 1, 79)
    r.put("sump_pump east", 31, 1, 83)
    r.put("oil_drum north", 36, 1, 84)
    r.put("oil_drum north", 36, 1, 85)
    p.fill("pipe_large", 30, 1, 75, 32, 1, 75, axis="x")
    p.fill("pipe_large", 27, 1, 78, 27, 1, 80, axis="z")
    p.set("pipe_valve", 27, 1, 79, "east")
    r.put("concrete_rubble north size=medium", 23, 1, 86)
    # The scrap behind it, by the flare
    for x, z, what in ((6, 72, "oil_drum north"), (7, 72, "burnt_drum north"), (6, 73, "crate_stack"), (17, 86, "cable_reel south"), (18, 86, "supply_pallet south"),
                       (6, 90, "roof_debris north"), (7, 91, "roof_debris east"), (6, 92, "wood_debris north"), (8, 92, "roof_debris south"), (17, 73, "gabion_barrier"),
                       (17, 74, "gabion_barrier"), (28, 92, "crate_stack x2"), (29, 92, "supply_pallet north"), (15, 92, "oil_drum north"), (16, 92, "oil_drum north")):
        r.put(what, x, 1, z)
    r.put("burnt_drum south", 18, 1, 72)
    p.fill("pipe_large", 8, 1, 86, 14, 1, 86, axis="x")
    p.fill("pipe_large", 8, 1, 87, 14, 1, 87, axis="x")


def cover(p: Plant, r: Rooms, box) -> None:
    """Across the long views of the yard, one thing two high at a time, with room to pass on one side."""
    # The big yard in the south-east: a box set down where the lorry left it, a flat trailer's load, a dead lorry
    container(p, 112, 0, 97, 118, 3, 100, "shipping_container_yellow", "x")
    r.put("crate_stack", 113, 1, 98)
    p.w.place_box_truck_wreck(94, 1, 104, "south")
    r.put("pallet_rack west condition=loaded x2", 90, 1, 108)
    r.put("crate_stack x2", 90, 1, 109)
    r.put("oil_drum north x2", 103, 1, 104)
    r.put("oil_drum north", 104, 1, 104)
    r.put("cable_reel south", 88, 1, 104)
    for x, z, what in ((22, 23, "crate_stack x2"), (21, 23, "supply_pallet north"), (20, 90, "pallet_rack south condition=loaded x2"), (22, 89, "cable_reel south"), (52, 95, "cable_reel south"), (53, 96, "supply_pallet north")):
        r.put(what, x, 1, z)
    # The north field: pipe that was to be laid, and the box it came in
    for y, zs in ((1, (8, 9, 10)), (2, (8, 9))):
        for z in zs:
            p.fill("pipe_large", 49, y, z, 55, y, z, axis="x")
    container(p, 64, 0, 4, 70, 3, 7, "shipping_container_blue", "x")
    r.put("cable_reel south", 57, 1, 8)
    r.put("supply_pallet south", 58, 1, 6)
    # Along the north fence, the west one, the back road and the foot of the hall's front
    for x, z, what in ((18, 5, "pallet_rack south condition=loaded x2"), (19, 5, "oil_drum north"), (18, 4, "pallet_rack south condition=loaded x2"), (38, 6, "crate_stack x2"), (38, 5, "crate_stack x2"), (39, 5, "supply_pallet north"),
                       (103, 5, "cargo_rack north condition=empty x2"), (104, 5, "cargo_rack north condition=empty x2"), (117, 6, "oil_drum north x2"), (117, 5, "oil_drum north"),
                       (4, 31, "crate_stack x2"), (5, 31, "crate_stack x2"), (5, 69, "crate_stack x2"), (4, 69, "pallet_rack south condition=loaded x2"), (4, 95, "pallet_rack south condition=loaded x2"), (5, 95, "pallet_rack south condition=loaded x2"),
                       (58, 34, "pallet_rack north condition=loaded x2"), (59, 34, "pallet_rack north condition=loaded x2"), (62, 32, "crate_stack x2"), (92, 33, "crate_stack x2"), (92, 34, "crate_stack x2"), (26, 33, "oil_drum north x2"), (124, 60, "pallet_rack west condition=loaded x2"), (124, 61, "crate_stack"),
                       (44, 66, "pallet_rack west condition=loaded x2"), (45, 66, "crate_stack x2"), (20, 33, "pallet_rack south condition=loaded x2"),
                       (59, 94, "pallet_rack south condition=loaded x2"), (60, 94, "pallet_rack south condition=loaded x2"), (77, 94, "crate_stack x2"), (46, 94, "cargo_rack north condition=empty x2"), (90, 95, "crate_stack x2")):
        r.put(what, x, 1, z)


def lane(p: Plant, r: Rooms, box) -> None:
    """The lane under the pipes: the blast blew the panes of three bays out here, and they have not been swept up."""
    rng = random.Random("chemical_plant lane")
    for z0 in (48, 54, 58):  # a heap under each bay that lost its glass, the shards fewer the further out
        for z in range(z0, z0 + 3):
            for x in range(43, 48):
                if rng.random() < (.05, .1, .35, .75, .95)[x - 43]:
                    p.loose("broken_glass_debris", x, 1, z, rng.choice(tuple(DIR_VEC)))
    for x, z in ((46, 50), (45, 55), (46, 58)):
        p.loose("roof_debris", x, 1, z, "east")
    r.put("oil_drum west", 47, 1, 72)
    r.put("oil_drum west", 47, 1, 74)
    r.put("supply_pallet east", 42, 1, 68)
    r.put("crate_stack", 42, 1, 69)
    # The alley to the warehouse
    for x, z, what in ((93, 80, "crate_stack"), (96, 57, "supply_pallet west"), (96, 61, "oil_drum west"), (93, 48, "cable_reel east"), (95, 88, "trash_bags north")):
        r.put(what, x, 1, z) if what != "trash_bags north" else None
    p.fill("wire_mesh_fence", 93, 1, 37, 94, 2, 37)


def overgrown(p: Plant) -> None:
    """Where nobody walks the green has come up: along the fence, the feet of the walls, the kerbs; and leaves in the corners."""
    rng = random.Random("chemical_plant weeds")
    solid = lambda x, y, z: p.w.get(x, y, z)[0] not in (AIR, "minecraft:structure_void")
    ground = {A + n for n in ("asphalt_road", "road_cracked", "road_patched", "town_turf", "road_gravel_shoulder", "town_soil")}
    keep_free = lambda x, z: 57 <= x <= 71 and 104 <= z <= 122 or 0 <= x <= 10 and 11 <= z <= 17
    for x in range(0, 128):
        for z in range(0, 128):
            if p.w.get(x, 0, z)[0] not in ground or not p.is_air(x, 1, z) or keep_free(x, z):
                continue
            turf = p.w.get(x, 0, z)[0] == A + "town_turf"
            beside = any(solid(x + dx, 1, z + dz) and p.w.get(x + dx, 1, z + dz)[0] not in (A + "weeds", A + "silver_grass") for dx, _, dz in DIR_VEC.values()
                         if 0 <= x + dx < 128 and 0 <= z + dz < 128)
            cracked = p.w.get(x, 0, z)[0] == A + "road_cracked"
            chance = .30 if turf else .20 if beside else .22 if cracked else .008
            if rng.random() > chance:
                continue
            way = rng.choice(tuple(DIR_VEC))
            if turf and rng.random() < .28 and p.is_air(x, 2, z):
                p.set("silver_grass", x, 1, z, way, part=0)
                p.set("silver_grass", x, 2, z, way, part=1)
            elif rng.random() < .16 and beside:
                p.set("leaf_litter", x, 1, z, way)
            elif turf and rng.random() < .1:
                p.set("shrub", x, 1, z, way)
            else:
                p.set("weeds", x, 1, z, way, variant=rng.randrange(4))
    # Ivy on the fence's blocks, in runs
    for x in range(4, 126):
        for z, way in ((4, "north"), (118, "south")):
            if (x // 5 * 7 + z) % 4 == 0 and solid(x, 1, z - 1 if way == "north" else z + 1) and p.is_air(x, 1, z):
                p.set("ivy", x, 1, z, **{way: "true"})
    for z in range(5, 118):
        for x, way in ((4, "west"), (125, "east")):
            if (z // 6 * 5 + x) % 4 == 0 and solid(x - 1 if way == "west" else x + 1, 1, z) and p.is_air(x, 1, z):
                p.set("ivy", x, 1, z, **{way: "true"})


def stages() -> list:
    return [gate_yard, front_yard, lorries, back_yard, tower_basin, bund, frame_decks, lane, cover]
