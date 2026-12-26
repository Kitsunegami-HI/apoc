"""Dense multi-layered interior, sub-room, racking, lab, powerhouse, yard, and B1 furnishing for T4 Chemical Plant.

Called by build_chemical_plant.py after structural shells, 4 synthesis/distillation towers, criss-crossing 2F catwalks,
3-tier warehouse rack supports, blast-bay powerhouse, 4-stairwell B1 pipe labyrinth, and hazards are built.
Exact target: 108 unlocked + 20 locked (8 industrial_ops + 6 industrial_customs + 6 industrial_director) = 128 containers.
"""
from __future__ import annotations

from nbt_writer import loot_marks
from room_kit import BARE, EMPTY, RACK, SHELF, Rooms, count


def _highbay_rack(w, x0: int, z: int, length: int, facing: str) -> None:
    """Non-searchable 3-tier structural steel pallet-racking canyon (Y=1..8) with steel catwalk shelves at Y=3 & Y=6."""
    for dx in range(length):
        x = x0 + dx
        if dx == 0 or dx == length - 1:
            for y in range(1, 9):
                w.set(x, y, z, "apoc_facility:steel_post", {"axis": "y"})
        else:
            w.set(x, 1, z, "apoc_facility:pallet_rack", {"facing": facing, "condition": "loaded" if dx % 2 else "empty"})
            w.set(x, 2, z, "apoc_facility:pallet_rack", {"facing": facing, "condition": "empty"})
            w.set(x, 3, z, "apoc_facility:metal_catwalk", {"facing": facing})
            w.set(x, 4, z, "apoc_facility:crate_stack" if dx % 2 else "apoc_facility:oil_drum",
                  None if dx % 2 else {"facing": facing})
            w.set(x, 5, z, "apoc_facility:supply_pallet" if dx % 2 else "apoc_facility:paper_box_stack", {"facing": facing})
            w.set(x, 6, z, "apoc_facility:metal_catwalk", {"facing": facing})
            w.set(x, 7, z, "apoc_facility:crate_stack", None)
            if dx % 2 == 0:
                w.set(x, 8, z, "apoc_facility:oil_drum", {"facing": facing})


def furnish(
    w,
    spawn_markers: list[tuple[int, int, int]],
    surgery_bed_head: tuple[int, int, int, str],
) -> tuple[int, int]:
    """Furnish every sector, sub-room, tower deck, vault, courtyard, and B1 chamber. Returns (108, 20)."""
    bx, by, bz, bface = surgery_bed_head
    keep = (
        [(64, 1, 64), (64, 2, 64)]
        + [(x, 1, 114) for x in range(59, 68)]
        + [(x, 1, 108) for x in range(59, 68)]
        + [(59, 1, 83), (58, 1, 83), (53, 1, 77), (54, 1, 77)]
        + [(69, 1, 75), (70, 1, 75), (71, 1, 75), (65, 1, 82), (65, 1, 83)]
        + [(79, 1, 88), (78, 1, 88), (84, 1, 84), (85, 1, 84)]
        + [(52, 1, 65), (53, 1, 65), (52, 1, 66), (53, 1, 66)]
        + [(104, 1, 45), (103, 1, 45), (102, 1, 45)]
        + [(100, 1, 81), (101, 1, 81), (112, 1, 78), (115, 1, 71)]
        + [(100, 1, 52), (101, 1, 52), (100, 1, 66), (101, 1, 66), (104, 1, 58), (104, 1, 59)]
        + [(65, 12, 80), (64, 12, 80), (63, 12, 80)]
        + [(62, 7, 79), (63, 7, 79), (58, 7, 83), (59, 7, 83)]
        + [(102, 1, 90), (103, 1, 90), (110, 1, 78), (110, -5, 78), (64, -5, 90), (102, -5, 90)]
        + [(35, 1, 97), (35, -5, 89), (50, -5, 90), (73, -5, 90), (96, -5, 91)]
        + [(104, 1, 95), (105, 1, 95), (115, 1, 95), (116, 1, 95), (111, 1, 92), (113, 1, 92)]
        + [(110, 1, 101), (110, 1, 102), (109, 1, 101), (111, 1, 101)]
        + [(24, 1, 87), (24, 0, 87), (24, 1, 37), (24, 0, 37), (41, 0, 60), (42, 1, 60)]
        + [(22, 7, 103), (23, 7, 103), (24, 7, 103)]
        + [(29, 7, 105), (29, 7, 103), (26, 7, 107), (26, 7, 109), (34, 7, 107), (34, 7, 109)]
        + [(26, 1, 105), (26, 1, 107), (26, 1, 109), (26, 1, 111)]
        + [(32, 1, 107), (32, 1, 108), (32, 1, 109), (21, 1, 108)]
        + [(38, 1, 105), (39, 1, 105), (38, 7, 98), (39, 7, 98)]
        + [(68, -1, 50), (68, -1, 51)]
    )
    r = Rooms(w, markers=spawn_markers, keep=keep)

    u = 0

    def u_put(what: str, x: int, y: int, z: int, base: int) -> None:
        nonlocal u
        u += 1
        r.put(what, x, y, z, loot_marks(base=base))

    def u_set(name: str, x: int, y: int, z: int, facing: str, base: int, **props) -> None:
        nonlocal u
        u += 1
        r.set(name, x, y, z, facing, loot_marks(base=base), **props)

    # 2 rail_tank_car units placed in build_chemical_plant.py count as 2 unlocked containers
    u += 2

    # --- 1. North Rail Siding & Landmark Yard (X=6..120, Z=6..34) ---
    u_put("shipping_crate south", 12, 1, 10, 26)
    u_put("export_supply_pallet south", 14, 1, 10, 28)
    u_put("industrial_toolbox south", 18, 1, 8, 24)
    u_put("mechanical_parts_crate south", 48, 1, 10, 26)
    u_put("shipping_crate south", 50, 1, 10, 26)
    u_put("equipment_crate south", 52, 1, 10, 28)
    u_put("shipping_crate west", 56, 1, 20, 24)
    u_put("export_supply_pallet west", 56, 1, 22, 26)
    u_put("industrial_toolbox south", 66, 1, 12, 22)
    r.put("paper_box_stack south", 68, 1, 12)
    u_put("mechanical_parts_crate east", 66, 1, 24, 24)
    u_put("shipping_crate north", 96, 1, 10, 26)
    r.put("supply_pallet north", 98, 1, 10)
    u_put("industrial_toolbox north", 100, 1, 10, 22)
    r.put("crate_stack south x2", 10, 1, 10)
    r.put("supply_pallet south", 16, 1, 10)
    r.put("oil_drum south", 46, 1, 10)
    r.put("oil_drum south", 47, 1, 10)
    r.put("cable_reel south", 54, 1, 24)
    r.put("crate_stack north x2", 94, 1, 10)
    r.put("oil_drum west", 118, 1, 26)
    r.put("oil_drum west", 118, 1, 27)
    r.set("factory_safety_sign", 16, 3, 18, "south", symbol="toxic_gas")
    r.set("factory_safety_sign", 46, 3, 18, "south", symbol="flammable")

    # --- 2. West Tank Farm Containment Bund (walk_y=0, Toxic Gas Zone #2) ---
    u_put("shipping_crate east", 8, 0, 56, 30)
    u_put("export_supply_pallet east", 8, 0, 58, 32)
    u_put("contraband_case east", 8, 0, 62, 34)
    u_put("equipment_crate east", 8, 0, 64, 34)
    u_put("mechanical_parts_crate north", 22, 0, 42, 30)
    u_put("industrial_toolbox north", 24, 0, 42, 28)
    u_put("shipping_crate north", 26, 0, 42, 30)
    u_put("shipping_crate south", 20, 0, 82, 28)
    u_put("transit_case south", 22, 0, 82, 34)
    u_put("export_supply_pallet south", 26, 0, 82, 30)
    u_put("mechanical_parts_crate west", 39, 0, 56, 28)
    u_put("industrial_toolbox west", 39, 0, 64, 28)
    r.put("oil_drum south", 10, 0, 40)
    r.put("oil_drum south", 11, 0, 40)
    r.put("oil_drum north", 36, 0, 84)
    r.put("oil_drum north", 37, 0, 84)
    r.put("crate_stack south", 22, 0, 52)
    r.put("crate_stack south", 26, 0, 68)
    r.put("sump_pump east", 20, 0, 60)
    r.put("fuel_pipe_manifold west", 28, 0, 60)
    r.set("factory_safety_sign", 22, 2, 89, "south", symbol="toxic_gas")
    r.set("factory_safety_sign", 26, 2, 89, "south", symbol="corrosive")
    r.set("factory_safety_sign", 43, 2, 58, "east", symbol="toxic_gas")

    # --- 3. Central Synthesis Hall: Sunken Pit (walk_y=-1, Gas Zone #3 + Catalyst Core Radiation) ---
    # 4 pale-cyan catalyst chemical_reactor units clear of the 2 giant Pit Catalyst Towers (59,48) & (76,48)
    r.put("chemical_reactor south variant=1", 55, -1, 44)
    r.put("chemical_reactor south variant=1", 66, -1, 44)
    r.put("chemical_reactor north variant=1", 55, -1, 56)
    r.put("chemical_reactor north variant=1", 82, -1, 55)
    # Ruptured horizontal steel pipe header flanked by 2 clinical pale-cyan conduit nodes
    w.set(61, -1, 52, "apoc_facility:magitech_conduit", {"facing": "east", "state": "on"})
    w.set(70, -1, 52, "apoc_facility:magitech_conduit", {"facing": "west", "state": "on"})
    for x in (62, 63, 67, 68, 69):
        w.set(x, -1, 52, "apoc_facility:pipe_large", {"axis": "x"})
    w.set(64, -1, 52, "apoc_facility:pipe_valve", {"facing": "east"})
    w.set(66, -1, 52, "apoc_facility:pipe_valve", {"facing": "west"})
    u_put("contraband_case east", 54, -1, 49, 36)
    u_put("transit_case east", 54, -1, 51, 36)
    u_put("equipment_crate east", 54, -1, 53, 34)
    u_put("shipping_crate south", 64, -1, 43, 34)
    u_put("export_supply_pallet south", 68, -1, 43, 32)
    u_put("mechanical_parts_crate south", 74, -1, 43, 32)
    u_put("industrial_toolbox west", 83, -1, 46, 30)
    u_put("contraband_case west", 83, -1, 53, 36)
    r.put("sump_pump west", 83, -1, 50)
    r.put("oil_drum north", 74, -1, 58)
    r.put("oil_drum north", 73, -1, 58)
    w.fill(76, -1, 51, 76, 1, 51, "apoc_facility:weathered_concrete")
    r.set("military_sign", 77, 1, 51, "east", symbol="radiation")
    r.set("factory_safety_sign", 62, 0, 61, "north", symbol="toxic_gas")

    # --- 4. Central Synthesis Hall 1F Ground Floor + 3 Process Sub-Rooms (X=49..91, Z=62..91) ---
    # Open synthesis floor around the 2 Silos (57,69) & (82,69)
    r.put("chemical_reactor north variant=0", 52, 1, 69)
    r.put("chemical_reactor north variant=0", 72, 1, 69)
    r.put("chemical_reactor north variant=0", 78, 1, 69)
    r.put("chemical_reactor north variant=0", 86, 1, 69)
    r.put("industrial_lathe south", 76, 1, 65)
    u_put("industrial_shelf south condition=stocked", 50, 1, 66, 24)
    u_put("hardware_shelf south condition=stocked", 51, 1, 66, 24)
    u_put("mechanical_parts_crate east", 50, 1, 74, 24)
    u_put("industrial_toolbox east", 50, 1, 76, 24)
    u_put("shipping_crate west", 89, 1, 66, 26)
    u_put("mechanical_parts_crate west", 89, 1, 74, 24)
    u_put("industrial_toolbox west", 89, 1, 76, 24)
    r.put("cargo_rack east condition=empty", 53, 1, 74)
    r.put("crate_stack south x2", 62, 1, 72)
    r.put("crate_stack south x2", 63, 1, 72)
    r.put("supply_pallet south", 62, 1, 73)
    for px in (66, 67):
        r.put("crate_stack south x2", px, 1, 70)
    r.put("fuel_pipe_manifold east", 50, 1, 69)
    r.put("sump_pump west", 88, 1, 68)
    r.put("sump_pump east", 66, 1, 65)
    r.put("cable_reel south", 85, 1, 65)
    r.put("oil_drum west", 88, 1, 70)
    r.put("oil_drum west", 88, 1, 71)
    r.put("crate_stack south x2", 74, 1, 72)
    r.put("supply_pallet south", 75, 1, 72)
    r.put("supply_pallet south", 60, 1, 65)
    r.put("crate_stack south x2", 79, 1, 72)
    r.put("crate_stack south x2", 80, 1, 72)
    r.put("crate_stack north x2", 59, 1, 78)
    r.put("crate_stack north x2", 60, 1, 78)
    r.put("supply_pallet north", 61, 1, 78)
    r.put("crate_stack south x2", 82, 1, 80)
    r.put("supply_pallet south", 83, 1, 80)
    r.put("crate_stack north x2", 85, 1, 81)
    r.put("oil_drum south", 86, 1, 74)
    r.put("oil_drum south", 87, 1, 74)
    # Extra non-searchable 1F cover racks, cable reels, barrels & baffles (Reactor 1F -> 14-18/100, straight <= 18)
    for fx in (53, 62, 74, 84):
        r.put("crate_stack south x2", fx, 1, 67)
    for cx, cz in (
        (51, 63), (54, 63), (59, 63), (69, 63), (71, 63), (81, 63), (87, 63),
        (51, 64), (54, 64), (60, 64), (69, 64), (79, 64), (86, 64),
        (59, 68), (60, 68), (70, 68), (71, 68), (75, 68), (85, 68),
        (59, 71), (60, 71), (68, 71), (75, 71), (86, 71),
        (60, 74), (61, 74), (64, 74), (65, 74), (77, 74), (78, 74),
        (60, 76), (61, 76), (62, 76), (63, 76), (79, 76), (80, 76), (81, 76),
        (60, 80), (61, 80), (79, 80), (80, 80), (85, 77), (86, 77),
        (60, 83), (61, 83), (62, 83), (79, 83), (80, 83), (84, 83),
        (60, 88), (61, 88), (62, 88), (60, 90), (61, 90),
    ):
        if (cx, cz) in ((56, 72), (72, 72), (84, 74), (64, 64)):
            continue
        kind = "oil_drum east" if (cx + cz) % 5 == 0 else ("supply_pallet south" if (cx + cz) % 3 == 0 else "crate_stack south x2")
        r.put(kind, cx, 1, cz)
    for rx in (59, 60, 61):
        r.put(RACK.format("south") + " x2", rx, 1, 79)
    for rx in (81, 82, 83):
        r.put(EMPTY.format("south") + " x2", rx, 1, 77)
    r.put("cable_reel south", 62, 1, 89)
    r.put("cable_reel north", 86, 1, 78)
    r.put("pallet_jack north", 62, 1, 68)
    r.put("pallet_jack west", 79, 1, 78)
    r.put("workbench_vise east", 50, 1, 71)
    r.put("workbench_vise west", 90, 1, 71)
    r.put("oil_drum south", 62, 1, 65)
    r.put("oil_drum north", 78, 1, 82)
    r.put("oil_drum north", 79, 1, 82)
    # Break remaining >20 straight sightlines in Reactor 1F
    r.put("crate_stack south x2", 78, 1, 66)
    r.put("crate_stack north x2", 78, 1, 73)

    # Sub-Room 1: SW 1F Decon & Hazmat Airlock (X=49..57, Z=79..91, ceiling Y=5)
    r.put("decon_shower_frame south", 52, 1, 81)
    r.put("decon_shower_frame south", 55, 1, 81)
    r.put("hazmat_rack east", 49, 1, 82)
    r.put("scrub_sink east", 49, 1, 85)
    r.put("hepa_air_scrubber east", 49, 1, 88)
    r.put("medical_screen north", 54, 1, 86)
    r.put("mess_bench north", 53, 1, 90)
    r.put("crate_stack east", 49, 1, 80)
    u_put("export_supply_pallet north", 51, 1, 90, 26)
    r.put("paper_box_stack north", 55, 1, 90)
    r.put("biohazard_bin west", 57, 1, 88)
    r.put("crate_stack south", 54, 1, 82)
    r.set("factory_safety_sign", 49, 3, 84, "east", symbol="corrosive")
    r.lamps(4, [(53, 83), (53, 88)], broken=((53, 88),), name="cleanroom_light_panel")

    # Sub-Room 2: Under-Vault-#4 Wire-Mesh Pump & Maintenance Crib (X=67..76, Z=76..91)
    r.put("stamping_press north state=off", 73, 1, 86)
    r.put("industrial_lathe east", 68, 1, 87)
    r.put("workbench_vise north", 75, 1, 90)
    r.put("sump_pump south", 74, 1, 77)
    r.put("oil_drum north", 71, 1, 90)
    u_put("industrial_shelf north condition=stocked", 68, 1, 91, 24)
    u_put("hardware_shelf north condition=stocked", 72, 1, 91, 24)
    r.put(BARE.format("north") + " x2", 69, 1, 91)
    r.put("crate_stack south x2", 75, 1, 79)
    r.put("supply_pallet south", 75, 1, 81)
    r.put("cable_reel south", 68, 1, 81)
    r.put("oil_drum north", 69, 1, 84)
    r.put("oil_drum north", 71, 1, 84)
    r.set("factory_safety_sign", 64, 3, 91, "north", symbol="overhead_crane")

    # Sub-Room 3: SE 1F Glazed Reagent Dosing & Valve Control Booth (X=80..87, Z=86..91, ceiling Y=5)
    r.put("cctv_console south", 82, 1, 86)
    r.put("cctv_console south", 86, 1, 86)
    r.put("switchgear_cabinet west", 87, 1, 87)
    r.put("server_rack west", 87, 1, 89)
    r.put("desk north", 86, 1, 91)
    u_put("customs_file_cabinet north", 81, 1, 91, 26)
    u_set("first_aid_kit", 80, 2, 91, "north", 24)
    r.put("paper_box_stack west", 87, 1, 91)
    r.put("cargo_rack north condition=empty", 83, 1, 91)
    r.set("soviet_gauge_panel", 87, 3, 88, "west", state="off")
    r.set("soviet_gauge_panel", 87, 3, 90, "west", state="on")
    r.set("bunker_wall_clock", 84, 3, 91, "north", state="off")
    r.lamps(4, [(82, 88), (86, 88)], broken=((86, 88),), name="industrial_lamp")

    # Hall wall props & decals
    r.set("factory_safety_sign", 49, 3, 68, "east", symbol="corrosive")
    r.set("factory_safety_sign", 91, 3, 72, "west", symbol="overhead_crane")
    r.set("factory_safety_sign", 67, 3, 91, "north", symbol="toxic_gas")
    r.set("soviet_gauge_panel", 49, 3, 75, "east", state="on")
    r.set("soviet_gauge_panel", 91, 3, 75, "west", state="off")
    r.set("exit_sign", 70, 3, 91, "north", state="on")
    r.set("broken_glass_debris", 58, 1, 65, "north")
    r.set("scattered_papers", 68, 1, 76, "east")
    r.set("leaf_litter", 72, 1, 62, "north")
    r.set("moss_carpet_patch", 71, 1, 62, "north")
    # High-bay lamps suspended beneath Y=16 trusses
    for lx, lz, lstate in (
        (56, 44, "on"), (68, 44, "broken"), (82, 44, "on"),
        (58, 50, "broken"), (76, 50, "on"),
        (56, 58, "on"), (68, 58, "off"), (82, 58, "broken"),
        (56, 65, "on"), (76, 65, "on"), (86, 65, "broken"),
        (56, 70, "on"), (68, 70, "broken"), (82, 70, "on"),
        (58, 76, "off"), (62, 76, "broken"),
        (58, 82, "on"),
        (60, 88, "on"), (72, 88, "broken"), (84, 88, "on"),
    ):
        r.set("high_bay_lamp", lx, 15, lz, "north", state=lstate)
    r.lamps(9, [(72, 78), (80, 78), (74, 86)], broken=((80, 78),), name="industrial_lamp")
    r.set("chain_hoist", 66, 15, 52, "south")

    # --- 5. Reactor Hall 2F Catwalk Web & Vault #2 (4 LOCKED industrial_ops) ---
    r.put("equipment_crate south", 51, 7, 80, loot_marks(base=34))       # L1
    r.put("transit_case south", 52, 7, 80, loot_marks(base=32))          # L2
    r.put("industrial_shelf south condition=stocked", 54, 7, 80, loot_marks(base=30))  # L3
    r.put("customs_file_cabinet south", 56, 7, 80, loot_marks(base=32))  # L4
    r.put("desk north", 54, 7, 85)
    r.put(SHELF.format("east") + " x2", 51, 7, 83)
    r.lamps(9, [(53, 83)], name="industrial_lamp")

    u_put("industrial_toolbox south", 51, 7, 39, 26)
    u_put("mechanical_parts_crate south", 53, 7, 39, 26)
    r.put("paper_box_stack south", 70, 7, 39)
    u_put("customs_file_cabinet south", 84, 7, 39, 26)
    u_put("hardware_shelf west condition=stocked", 89, 7, 50, 26)
    u_put("shipping_crate west", 89, 7, 54, 28)
    u_put("ration_box west", 89, 7, 74, 22)
    r.put("crate_stack south", 62, 7, 39)
    r.put("paper_box_stack west", 89, 7, 66)
    r.set("factory_safety_sign", 49, 9, 44, "east", symbol="toxic_gas")
    r.set("factory_safety_sign", 91, 9, 44, "west", symbol="hard_hat")
    r.set("factory_safety_sign", 59, 8, 50, "south", symbol="toxic_gas")

    # --- 6. Reactor Hall 3F Warm-Lit Panoramic Master Control Vault #4 (6 LOCKED industrial_director) ---
    r.put("commercial_safe north", 80, 12, 83, loot_marks(base=50))       # L5
    r.put("equipment_crate north", 82, 12, 83, loot_marks(base=50))       # L6
    r.put("transit_case north", 78, 12, 83, loot_marks(base=48))          # L7
    r.put("contraband_case west", 84, 12, 80, loot_marks(base=50))        # L8
    r.put("customs_file_cabinet north", 72, 12, 83, loot_marks(base=48))  # L9
    r.put("industrial_shelf north condition=stocked", 74, 12, 83, loot_marks(base=48))  # L10
    r.put("cctv_console north", 72, 12, 77)
    r.put("cctv_console north", 74, 12, 77)
    r.put("cctv_console north", 78, 12, 77)
    r.put("cctv_console north", 80, 12, 77)
    r.put("desk east", 70, 12, 80)
    r.put("server_rack north", 70, 12, 83)
    r.put("server_rack north", 71, 12, 83)
    r.put("radio_station west", 84, 12, 78)
    r.set("bunker_wall_clock", 76, 14, 84, "north", state="on")
    r.set("scattered_papers", 75, 12, 80, "east")
    r.lamps(14, [(72, 79), (76, 79), (80, 79), (76, 82)], name="industrial_lamp")

    # --- 7. East High-Bay Hazmat Packaging Warehouse (X=96..121, Z=37..81) & Vault #3 (6 LOCKED customs) ---
    r.put("contraband_case south", 107, 1, 41, loot_marks(base=42))       # L11
    r.put("contraband_case south", 108, 1, 41, loot_marks(base=42))       # L12
    r.put("commercial_safe south", 110, 1, 41, loot_marks(base=40))       # L13
    r.put("equipment_crate south", 112, 1, 41, loot_marks(base=40))       # L14
    r.put("export_supply_pallet south", 114, 1, 41, loot_marks(base=38))  # L15
    r.put("shipping_crate south", 116, 1, 41, loot_marks(base=38))        # L16
    r.put(RACK.format("north") + " x2", 110, 1, 48)
    r.put(RACK.format("north") + " x2", 111, 1, 48)
    r.put("crate_stack north x2", 114, 1, 48)
    r.put("biohazard_bin west", 118, 1, 46)
    r.put("hazmat_rack west", 118, 1, 45)
    r.lamps(3, [(109, 45), (115, 45)], name="cleanroom_light_panel")

    # 3-Tier Structural High-Bay Racking Canyons (Y=1..8)
    _highbay_rack(w, 105, 56, 5, "south")
    _highbay_rack(w, 113, 56, 5, "south")
    _highbay_rack(w, 105, 63, 4, "north")
    _highbay_rack(w, 114, 63, 5, "north")
    # Under-mezzanine dense lower-tier shelving (Y=1..5)
    for px in (105, 106, 107, 108):
        r.put(RACK.format("south") + " x2", px, 1, 70)
    for px in (100, 101, 102, 103):
        r.put(EMPTY.format("south") + " x2", px, 1, 74)

    # Wire-Mesh Conveyor Cage (X=97..102, Z=54..64)
    for z in range(55, 63):
        r.put("conveyor_belt south", 100, 1, z)
    r.put("crate_stack south", 100, 2, 57)
    r.put("crate_stack south", 100, 2, 60)
    r.put("biohazard_bin east", 97, 1, 42)
    r.put("biohazard_bin east", 97, 1, 56)
    r.put("oil_drum east", 98, 1, 61)
    r.put("oil_drum east", 98, 1, 62)

    # Warehouse 1F Glazed Shipping & Manifest Office (X=114..121, Z=71..81)
    r.put("desk south", 118, 1, 72)
    r.put("desk west", 120, 1, 76)
    r.put("photocopier north", 119, 1, 80)
    r.put(SHELF.format("west") + " x2", 121, 1, 73)
    r.put("paper_box_stack north", 121, 1, 80)
    r.put("mall_trash_bin east", 114, 1, 80)
    r.set("bunker_wall_clock", 117, 3, 81, "north", state="off")
    r.lamps(5, [(117, 74), (117, 79)], broken=((117, 79),), name="industrial_lamp")

    # Warehouse 1F searchable containers (exact 18 unlocked)
    u_put("shipping_crate east", 97, 1, 44, 28)
    u_put("export_supply_pallet east", 97, 1, 58, 28)
    u_put("shipping_crate east", 97, 1, 60, 26)
    u_put("cargo_rack east condition=stocked", 97, 1, 66, 26)
    u_put("industrial_shelf east condition=stocked", 97, 1, 68, 24)
    u_put("hardware_shelf east condition=stocked", 97, 1, 72, 24)
    r.put("paper_box_stack east", 97, 1, 75)
    u_put("mechanical_parts_crate north", 104, 1, 79, 24)
    u_put("industrial_toolbox north", 106, 1, 79, 24)
    u_put("shipping_crate north", 110, 1, 79, 26)
    u_put("export_supply_pallet north", 116, 1, 80, 26)
    u_put("pallet_cargo west", 119, 1, 60, 26)
    u_put("shipping_crate west", 119, 1, 66, 26)
    u_put("cargo_rack west condition=stocked", 119, 1, 62, 24)
    u_put("industrial_shelf west condition=stocked", 119, 1, 58, 24)
    u_put("transit_case west", 119, 1, 54, 30)
    u_put("equipment_crate north", 116, 1, 53, 28)
    u_put("customs_file_cabinet east", 114, 1, 74, 26)
    # Extra warehouse non-searchable forklift, pallet jack & staging
    r.put("pallet_jack north", 109, 1, 59)
    r.put("forklift_wreck east", 104, 1, 67)
    r.put("crate_stack south x2", 116, 1, 60)
    r.put("supply_pallet south", 117, 1, 60)
    r.put("oil_drum west", 120, 1, 56)
    r.put("oil_drum west", 120, 1, 64)
    r.put("crate_stack north x2", 102, 1, 78)
    # Break Warehouse 1F N-S lanes (X=112, 104, 120) & lift density to ~15-18/100
    for wx, wz, wt in (
        (112, 56, "crate_stack south x2"), (112, 74, "crate_stack south x2"), (112, 75, "supply_pallet south"),
        (112, 53, "oil_drum south"), (112, 59, "supply_pallet north"), (112, 67, "oil_drum south"),
        (104, 53, "crate_stack south x2"), (104, 60, "crate_stack south x2"), (104, 63, "supply_pallet east"),
        (104, 72, "crate_stack east x2"), (104, 76, "supply_pallet east"),
        (120, 53, "crate_stack west x2"), (120, 59, "oil_drum west"), (120, 63, "crate_stack west x2"),
        (120, 67, "supply_pallet west"), (107, 53, "supply_pallet south"), (108, 53, "crate_stack south x2"),
        (110, 53, "oil_drum south"), (111, 53, "oil_drum south"), (114, 53, "crate_stack south x2"),
        (106, 60, "supply_pallet south"), (107, 60, "crate_stack south x2"), (108, 60, "supply_pallet south"),
        (114, 60, "oil_drum north"), (115, 60, "oil_drum north"), (119, 68, "crate_stack north x2"),
        (107, 76, "crate_stack north x2"), (108, 76, "supply_pallet north"),
        (109, 52, "crate_stack south x2"), (108, 66, "oil_drum south"),
        (106, 69, "oil_drum south"), (101, 62, "crate_stack south"),
        (109, 71, "supply_pallet south"),
    ):
        r.put(wt, wx, 1, wz)
    r.set("factory_safety_sign", 96, 3, 49, "east", symbol="toxic_gas")
    r.set("factory_safety_sign", 96, 3, 54, "east", symbol="corrosive")
    r.set("factory_safety_sign", 121, 3, 62, "west", symbol="overhead_crane")
    for lx, lz, lstate in (
        (100, 44, "on"), (100, 54, "broken"), (110, 54, "on"), (118, 54, "on"),
        (102, 60, "on"), (114, 60, "broken"),
        (100, 66, "off"), (110, 66, "on"), (118, 66, "broken"),
        (108, 74, "off"),
    ):
        r.set("high_bay_lamp", lx, 10, lz, "north", state=lstate)
    r.lamps(5, [(100, 72), (108, 76)], broken=((108, 76),), name="industrial_lamp")

    # Warehouse L-shaped 2F Mezzanine & West Gallery Arm
    u_put("industrial_toolbox north", 98, 7, 79, 26)
    r.put("paper_box_stack north", 100, 7, 79)
    u_put("shipping_crate north", 116, 7, 79, 28)
    u_put("hardware_shelf north condition=stocked", 118, 7, 79, 26)
    r.put("crate_stack north", 106, 7, 79)
    r.put("paper_box_stack north", 107, 7, 79)
    r.put("crate_stack east", 96, 7, 56)
    r.put("paper_box_stack east", 96, 7, 50)
    r.lamps(11, [(106, 76), (114, 76)], broken=((114, 76),), name="industrial_lamp")

    # --- 8. SE Transformer Blast-Bay Powerhouse (X=96..121, Z=87..111) ---
    # 3 blast-walled transformer bays (X=96..102)
    r.put("transformer_unit south", 98, 1, 98)
    r.put("transformer_unit south", 98, 1, 103)
    r.put("transformer_unit south", 98, 1, 109)
    r.set("electric_breaker", 101, 2, 95, "south", state="on")
    r.set("electric_breaker", 101, 2, 101, "south", state="off")
    r.set("electric_breaker", 101, 2, 107, "south", state="off")
    # Glazed Electrical Dispatch Booth (X=113..121, Z=87..93)
    r.put("switchgear_cabinet west", 120, 1, 89)
    r.put("switchgear_cabinet west", 120, 1, 91)
    r.put("cctv_console north", 115, 1, 88)
    r.put("desk south", 118, 1, 88)
    r.put("server_rack west", 120, 1, 93)
    # Twin-Diesel Generator & Pump Hall (X=111..121, Z=95..111)
    r.put("field_generator west state=off", 118, 1, 100)
    r.put("field_generator west state=off", 118, 1, 104)
    r.put("switchgear_cabinet south", 111, 1, 95)
    r.put("switchgear_cabinet south", 112, 1, 95)
    r.put("sump_pump east", 111, 1, 108)
    r.put("fuel_pipe_manifold west", 120, 1, 108)
    u_put("industrial_toolbox south", 98, 1, 88, 24)
    u_put("mechanical_parts_crate south", 100, 1, 88, 26)
    u_put("shipping_crate south", 109, 1, 88, 26)
    u_put("equipment_crate south", 110, 1, 88, 28)
    u_put("hardware_shelf west condition=stocked", 120, 1, 98, 24)
    u_put("industrial_shelf west condition=stocked", 120, 1, 99, 24)
    u_put("cargo_rack north condition=stocked", 114, 1, 110, 24)
    r.put("cable_reel north", 108, 1, 109)
    r.put("cable_reel south", 106, 1, 107)
    r.put("cable_reel north", 116, 1, 109)
    r.put("oil_drum west", 108, 1, 97)
    r.put("oil_drum west", 108, 1, 98)
    r.put("oil_drum north", 117, 1, 108)
    r.put("oil_drum north", 118, 1, 108)
    r.put("crate_stack south x2", 107, 1, 101)
    r.put("supply_pallet south", 108, 1, 101)
    r.put("crate_stack south x2", 106, 1, 104)
    r.put("crate_stack north x2", 114, 1, 103)
    r.put("crate_stack east x2", 111, 1, 98)
    r.put("workbench_vise south", 106, 1, 95)
    r.put("workbench_vise south", 118, 1, 95)
    for px in (97, 98):
        r.put(EMPTY.format("south") + " x2", px, 1, 89)
    r.put(RACK.format("north") + " x2", 105, 1, 93)
    r.put(RACK.format("north") + " x2", 106, 1, 93)
    # Break Powerhouse E-W lane (Z=102) & lift density to ~14-18/100 (non-searchable props only)
    for px, pz, pt in (
        (105, 102, "crate_stack south x2"), (107, 102, "supply_pallet south"),
        (104, 99, "crate_stack east x2"), (104, 105, "crate_stack east x2"), (104, 109, "cable_reel east"),
        (108, 99, "oil_drum west"), (108, 105, "crate_stack west x2"), (108, 107, "supply_pallet west"),
        (103, 107, "oil_drum east"), (103, 108, "oil_drum east"), (103, 110, "crate_stack north x2"),
        (105, 110, "supply_pallet north"), (106, 110, "crate_stack north x2"),
        (97, 96, "oil_drum south"), (99, 96, "supply_pallet south"), (102, 96, "oil_drum west"),
        (97, 101, "cable_reel east"), (99, 101, "supply_pallet south"), (102, 101, "crate_stack west x2"),
        (97, 107, "cable_reel east"), (99, 107, "supply_pallet south"), (102, 107, "crate_stack west x2"),
        (102, 88, "crate_stack south x2"), (103, 88, "supply_pallet south"), (106, 88, "crate_stack south x2"),
        (107, 88, "oil_drum south"), (104, 93, "oil_drum north"), (108, 93, "crate_stack north x2"),
        (114, 93, "paper_box_stack north"), (116, 93, "desk north"), (118, 93, "crate_stack north"),
        (111, 104, "cable_reel east"), (112, 104, "oil_drum east"), (111, 106, "crate_stack east x2"),
        (112, 106, "supply_pallet east"), (112, 109, "oil_drum north"), (118, 109, "crate_stack north x2"),
        (119, 109, "supply_pallet north"), (116, 101, "cable_reel south"), (116, 103, "oil_drum south"),
        (119, 96, "oil_drum west"), (120, 96, "crate_stack west x2"), (120, 105, "oil_drum west"),
        (120, 106, "crate_stack west x2"),
    ):
        r.put(pt, px, 1, pz)
    r.set("factory_safety_sign", 121, 3, 95, "west", symbol="high_voltage")
    r.set("factory_safety_sign", 106, 3, 93, "north", symbol="high_voltage")
    r.set("soviet_gauge_panel", 121, 3, 88, "west", state="off")
    r.set("soviet_gauge_panel", 121, 3, 90, "west", state="on")
    r.lamps(6, [(100, 90), (108, 90), (117, 90), (100, 97), (100, 102), (105, 107), (115, 99), (115, 107)],
            broken=((100, 102), (117, 90), (115, 107)), name="industrial_lamp")

    # --- 9. 4-Stairwell B1 Underground Pipe & Smuggler Labyrinth (walk_y=-5, Gas Zone #4 at (88, -5, 90)) ---
    u_put("contraband_case south", 84, -5, 86, 34)
    u_put("transit_case south", 86, -5, 86, 34)
    u_put("equipment_crate north", 90, -5, 93, 32)
    u_put("mechanical_parts_crate north", 65, -5, 92, 28)
    u_put("industrial_toolbox north", 67, -5, 92, 26)
    u_put("shipping_crate south", 92, -5, 86, 28)
    u_put("cardboard_boxes east", 109, -5, 82, 24)
    r.put("sump_pump east", 56, -5, 88)
    r.put("workbench_vise south", 58, -5, 85)
    r.put("crate_stack north x2", 42, -5, 92)
    r.put("crate_stack south x2", 46, -5, 89)
    r.put("oil_drum south", 68, -5, 89)
    r.put("oil_drum south", 71, -5, 89)
    r.put("oil_drum north", 82, -5, 93)
    r.put("oil_drum north", 83, -5, 93)
    r.set("emergency_beacon", 88, -3, 94, "north", state="on")
    r.set("factory_safety_sign", 48, -3, 88, "south", symbol="toxic_gas")
    r.set("factory_safety_sign", 82, -3, 86, "south", symbol="toxic_gas")
    r.set("factory_safety_sign", 100, -3, 88, "south", symbol="toxic_gas")
    r.lamps(-2, [(42, 90), (58, 90), (68, 90), (84, 90), (92, 90), (104, 90), (110, 84)],
            broken=((58, 90), (84, 90)), name="industrial_lamp")

    # --- 10. SW 2-Story Admin, Decon Infirmary & Magitech-Pharma QC Wing (X=11..41, Z=97..115) ---
    # 1F Locker & Decon Shower (X=11..19)
    r.put("tall_locker_bottom south", 12, 1, 98, loot_marks(base=18))  # +1
    u += 1
    r.set("tall_locker_top", 12, 2, 98, "south")
    r.put("tall_locker_bottom south", 13, 1, 98, loot_marks(base=18))  # +1
    u += 1
    r.set("tall_locker_top", 13, 2, 98, "south")
    r.set("left_behind", 12, 1, 99, "south", thing="work_boots")
    r.set("left_behind", 13, 1, 99, "south", thing="work_boots")
    r.put("decon_shower_frame south", 17, 1, 100)
    u_put("steel_wardrobe south", 15, 1, 98, 20)
    u_put("medical_file_cabinet east", 12, 1, 112, 22)
    u_set("first_aid_kit", 14, 2, 115, "north", 22)
    r.put("mess_bench east", 12, 1, 104)
    r.lamps(5, [(12, 112), (18, 112)], broken=((12, 112),), name="industrial_lamp")

    # 1F Decon Infirmary (X=21..31, Z=97..105, surgery_bed placeholder)
    r.set("military_hospital_bed_head", bx, by, bz, bface)
    r.set("military_hospital_bed_foot", bx + 1, by, bz, bface)
    u_set("medicine_cabinet", 26, 2, 97, "south", 24)
    u_put("medical_refrigerator south", 27, 1, 98, 26)
    u_put("crash_cart south", 29, 1, 98, 24)
    r.put("vital_monitor south", 25, 1, 98)
    r.put("scrub_sink west", 31, 1, 100)
    r.put("iv_stand east", 22, 1, 103)
    r.put("medical_screen east", 24, 1, 103)
    r.set("hospital_wayfinding_sign", 26, 3, 105, "north", symbol="clinic")
    r.lamps(5, [(26, 101)], name="cleanroom_light_panel")

    # 1F Dispatch & Safety Briefing Room (X=21..31, Z=111..115)
    r.put("folding_table north", 24, 1, 113)
    r.put("folding_table north", 25, 1, 113)
    r.put("folding_chair north", 24, 1, 114)
    r.put("radio_station east", 21, 1, 113)
    r.set("briefing_board", 28, 2, 115, "north")
    r.put("paper_box_stack north", 30, 1, 114)
    r.lamps(5, [(26, 113)], name="industrial_lamp")

    # 1F East Reception & Security Lobby (X=33..41, Z=97..115)
    r.put("reception_counter south", 34, 1, 102)
    r.put("reception_counter south", 35, 1, 102)
    r.put("waiting_bench west", 40, 1, 106)
    r.put("waiting_bench west", 40, 1, 107)
    u_put("customs_file_cabinet north", 36, 1, 114, 22)
    u_put("ration_box north", 38, 1, 114, 20)
    r.put("paper_box_stack north", 40, 1, 114)
    r.put("mall_trash_bin north", 33, 1, 114)
    r.put("planter south", 40, 1, 98)
    r.set("bunker_wall_clock", 33, 3, 97, "south", state="off")
    r.set("exit_sign", 34, 3, 115, "north", state="on")
    r.lamps(5, [(36, 107), (36, 113)], name="industrial_lamp")

    # 2F Vault #1 (industrial_ops, inner X=12..20, Z=99..107, 4 LOCKED)
    r.put("equipment_crate south", 12, 7, 99, loot_marks(base=34))        # L17
    r.put("transit_case south", 13, 7, 99, loot_marks(base=32))           # L18
    r.put("medical_refrigerator south", 15, 7, 99, loot_marks(base=30))   # L19
    r.put("customs_file_cabinet south", 18, 7, 99, loot_marks(base=28))   # L20
    r.put("tank south state=on", 19, 7, 99)
    r.put("desk north", 15, 7, 106)
    r.lamps(9, [(15, 103), (18, 103)], name="cleanroom_light_panel")

    # 2F North Wet Chemistry & Catalyst Lab (X=23..37, Z=97..103) — Dual Stainless Peninsula Islands + Fume Hoods
    r.put("canteen_counter south", 27, 7, 100)
    r.put("canteen_counter south", 28, 7, 100)
    r.put("canteen_counter south", 29, 7, 100)
    r.set("lab_centrifuge", 27, 8, 100, "south")
    r.set("lab_microscope_set", 29, 8, 100, "south")
    w.set(28, 10, 100, "apoc_facility:vent_duct", {"axis": "y"})
    r.put("canteen_counter south", 32, 7, 100)
    r.put("canteen_counter south", 33, 7, 100)
    r.put("canteen_counter south", 34, 7, 100)
    r.set("lab_microscope_set", 32, 8, 100, "south")
    r.set("lab_centrifuge", 34, 8, 100, "south")
    w.set(33, 10, 100, "apoc_facility:vent_duct", {"axis": "y"})
    r.put("biosafety_cabinet south state=on", 26, 7, 97)
    r.put("autoclave_sterilizer south", 28, 7, 97)
    r.put("hepa_air_scrubber south", 31, 7, 97)
    r.put("hazmat_rack south", 36, 7, 97)
    u_put("hardware_shelf south condition=stocked", 24, 7, 97, 24)
    u_put("industrial_shelf south condition=stocked", 25, 7, 97, 24)
    r.set("factory_safety_sign", 24, 9, 97, "south", symbol="corrosive")
    r.lamps(10, [(27, 100), (35, 100), (38, 101)], broken=((35, 100),), name="cleanroom_light_panel")

    # 2F SW Specimen & Cryo Cold Room (X=23..29, Z=109..115)
    r.put("tank east state=on", 23, 7, 110)
    r.put("tank east state=broken", 23, 7, 112)
    r.put("tank east state=on", 23, 7, 114)
    r.set("broken_glass_debris", 24, 7, 112, "east")
    r.put("cryo_dewar west", 29, 7, 110)
    r.put("cryo_dewar west", 29, 7, 111)
    r.put("bio_incubator west", 29, 7, 113)
    u_put("equipment_crate north", 25, 7, 115, 28)
    u_put("industrial_toolbox north", 26, 7, 115, 24)
    u_put("pharmacy_glass_cabinet north condition=stocked", 27, 7, 115, 28)
    u_put("medicine_cabinet north", 28, 7, 115, 26)
    r.lamps(10, [(26, 112)], broken=((26, 112),), name="cleanroom_light_panel")

    # 2F SE QA Supervisor Office (X=31..41, Z=109..115)
    u_put("medical_file_cabinet north", 32, 7, 115, 26)
    u_put("first_aid_kit north", 34, 7, 115, 24)
    u_put("customs_file_cabinet north", 36, 7, 115, 26)
    u_put("transit_case west", 40, 7, 112, 30)
    u_put("shipping_crate east", 31, 7, 113, 26)
    u_put("mechanical_parts_crate east", 31, 7, 114, 26)
    r.put("desk west", 40, 7, 110)
    r.put("desk south", 36, 7, 109)
    r.put(BARE.format("north") + " x2", 38, 7, 115)
    r.put(SHELF.format("north") + " x2", 39, 7, 115)
    r.put("paper_box_stack west", 40, 7, 114)
    # Extra non-searchable lab/corridor/office props so QC Lab 2F hits ~16-19/100 & >=82% within 2
    for qx, qz, qt in (
        (25, 102, "folding_table north"), (25, 103, "folding_chair north"),
        (36, 101, "biohazard_bin west"), (36, 102, "canteen_counter west"),
        (37, 98, "paper_box_stack west"), (37, 99, "crate_stack west"),
        (24, 106, "waiting_bench south"), (25, 106, "waiting_bench south"),
        (31, 106, "biohazard_bin south"), (35, 106, "paper_box_stack north"),
        (27, 112, "folding_table east"), (27, 113, "folding_chair north"),
        (28, 112, "crate_stack west"), (28, 113, "paper_box_stack west"),
        (36, 112, "cubicle_partition south"), (37, 112, "cubicle_partition south"),
        (37, 113, "folding_table north"), (37, 114, "folding_chair north"),
        (34, 110, "paper_box_stack south"), (38, 109, "crate_stack south"),
        (39, 109, "supply_pallet south"),
    ):
        r.put(qt, qx, 7, qz)
    r.set("scattered_papers", 35, 7, 111, "east")
    r.set("hospital_wayfinding_sign", 35, 9, 115, "north", symbol="biolab")
    r.lamps(10, [(34, 111), (39, 111)], name="cleanroom_light_panel")

    # --- 11. South Logistics Courtyard Props (X=46..90, Z=97..112) ---
    r.put("crate_stack south x2", 46, 1, 108)
    r.put("supply_pallet south", 48, 1, 108)
    r.put("oil_drum north", 74, 1, 104)
    r.put("oil_drum north", 75, 1, 104)
    r.put("crate_stack north x2", 86, 1, 108)
    r.put("cable_reel south", 54, 1, 108)
    r.put("crate_stack south", 78, 1, 102)
    r.put("supply_pallet east", 79, 1, 102)

    print(f"chemical_plant furnish planned unlocked={u}, locked=20")
    assert u == 108, f"Expected exact 108 unlocked containers, planned {u}"

    r.done()

    print("Reactor 1F:", count(w, 49, 1, 62, 91, 91))
    print("Warehouse 1F:", count(w, 96, 1, 52, 121, 80))
    print("Powerhouse:", count(w, 96, 1, 87, 121, 111))
    print("QC Lab 2F:", count(w, 23, 7, 97, 41, 115))
    return u, 20
