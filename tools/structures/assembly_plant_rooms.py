"""Interior furnishing for the T3 Precision Machining & Assembly Plant (assembly_plant, 64x24x64).

Called by build_assembly_plant.py after the sawtooth hall, office annex, stairs, vault, doors, and windows are in place.
Coordinates are global: X=0..63, Z=0..63, ground=0, 1F walk=1, 2F annex/mezzanine walk=7.
Counts: 40 unlocked + 6 locked (industrial_ops) = 46 searchable containers, 1 folding_surgery_bed placeholder.
"""
from __future__ import annotations

from nbt_writer import loot_marks
from room_kit import BARE, EMPTY, FALLEN, RACK, SHELF, Rooms, count

OPS = "apoc_facility:industrial_ops"


def furnish(w, spawn_markers, surgery_bed_head: tuple[int, int, int, str]) -> tuple[int, int]:
    """Furnish all halls, bays, annex rooms, vault, and yard. Returns (unlocked_target, locked_target)."""
    bx, by, bz, bface = surgery_bed_head
    keep = (
        # Loading bay roll-up clearances
        [(x, 1, 40) for x in range(28, 32)]
        + [(x, 1, 39) for x in range(28, 32)]
        + [(x, 1, 40) for x in range(36, 40)]
        + [(x, 1, 39) for x in range(36, 40)]
        # Under chain hoist & stair landings
        + [(38, 1, 26), (39, 1, 26), (52, 1, 22), (53, 1, 22), (52, 7, 15), (53, 7, 15)]
        + [(10, 7, 38), (11, 7, 38), (39, 7, 15), (39, 7, 14)]
        # Main central tactical walkway break clearances
        + [(33, 1, z) for z in range(17, 40)]
    )
    r = Rooms(w, markers=spawn_markers, keep=keep)

    # --- 1. South Loading Dock & Yard (X=4..59, Z=42..51) ---
    # Forklift and delivery box truck stopped before the open shutter; crates waiting to be tallied.
    r.put("supply_pallet south", 45, 1, 44)
    r.put("crate_stack south x2", 46, 1, 44)
    r.put("shipping_crate south", 48, 1, 44, loot_marks(base=20))  # U1
    r.put("shipping_crate west", 54, 1, 44, loot_marks(base=22))   # U2
    r.put("export_supply_pallet south", 50, 1, 44, loot_marks(base=24))  # U3
    r.put("oil_drum north", 48, 1, 49)
    r.put("oil_drum north", 49, 1, 49)
    r.put("cable_reel south", 19, 1, 45)
    r.put("industrial_toolbox east", 21, 1, 44, loot_marks(base=20))  # U4
    r.put("cardboard_boxes south", 52, 1, 49, loot_marks(base=16))    # U5
    r.put("paper_box_stack west", 56, 1, 49)
    r.put("concrete_rubble north size=small", 35, 1, 49)
    r.set("factory_safety_sign", 27, 3, 42, "south", symbol="hard_hat")
    r.set("factory_safety_sign", 40, 3, 42, "south", symbol="overhead_crane")

    # --- 2. Main Hall 1F: Heavy Stamping Line (X=20..41, Z=16..40) ---
    # Four stamping presses and two stopped roller conveyors halted mid-run under the sawtooth skylights.
    r.put("stamping_press south state=off", 24, 1, 21)     # 2x3x2 -> x=23..24, z=21..22
    r.put("stamping_press south state=on", 24, 1, 28)      # x=23..24, z=28..29
    r.put("stamping_press south state=broken", 29, 1, 21)  # x=28..29, z=21..22
    r.put("stamping_press south state=off", 29, 1, 28)     # x=28..29, z=28..29
    # Stopped roller conveyors with 3 unfinished casings (matching-count narrative)
    for z in (23, 24, 25, 26, 27):
        r.put("conveyor_belt south", 26, 1, z)
    r.put("mechanical_parts_crate south", 26, 2, 24, loot_marks(base=22))  # U6
    r.put("crate_stack south", 26, 2, 26)
    r.put("crate_stack south", 26, 2, 27)
    for z in (23, 24, 25, 26):
        r.put("conveyor_belt south", 31, 1, z)
    # Central divider shelving & crates breaking sightlines <= 20 across the stamping floor
    r.put("crate_stack south x2", 35, 1, 23)
    r.put("crate_stack south x2", 35, 1, 24)
    r.put("pallet_rack south condition=loaded", 36, 1, 23)
    r.put("pallet_rack south condition=empty", 37, 1, 23)
    r.put("supply_pallet south", 35, 1, 31)
    r.put("crate_stack south x2", 35, 1, 32)
    r.put("shipping_crate south", 36, 1, 32, loot_marks(base=22))  # U7
    # Extra non-searchable heavy stamping-die staging, pallet racks & crates (sightline <= 20, density ~16/100)
    for px in (22, 23, 24, 25):
        r.put(RACK.format("south") + " x2", px, 1, 17)
    for px in (27, 28, 29):
        r.put(EMPTY.format("south") + " x2", px, 1, 17)
    r.put("crate_stack south x2", 26, 1, 33)
    r.put("crate_stack south x2", 27, 1, 33)
    r.put("crate_stack south x2", 26, 1, 15)
    r.put("crate_stack south x2", 41, 1, 15)
    r.put("crate_stack south x2", 34, 1, 27)
    r.put("crate_stack south x2", 32, 1, 20)
    r.put("supply_pallet south", 26, 1, 34)
    r.put("crate_stack south x2", 36, 1, 25)
    r.put("supply_pallet south", 37, 1, 25)
    r.put("crate_stack south x2", 37, 1, 24)
    r.put("cable_reel south", 39, 1, 29)
    r.put("oil_drum north", 39, 1, 30)
    r.put("oil_drum north", 39, 1, 31)
    r.put("crate_stack north x2", 23, 1, 37)
    r.put("crate_stack north x2", 24, 1, 37)
    r.put("paper_box_stack north", 25, 1, 37)
    r.put("supply_pallet north", 35, 1, 36)
    r.put("crate_stack north x2", 35, 1, 35)
    r.put("supply_pallet south", 38, 1, 18)
    r.put("crate_stack south x2", 39, 1, 18)
    r.put("crate_stack south x2", 40, 1, 18)
    r.put("oil_drum east", 21, 1, 25)
    r.put("oil_drum east", 21, 1, 26)
    r.put("supply_pallet east", 21, 1, 36)
    r.put("crate_stack east x2", 21, 1, 37)
    r.put("industrial_toolbox east", 21, 1, 22, loot_marks(base=20))  # U8
    r.put("industrial_toolbox east", 21, 1, 29, loot_marks(base=21))  # U9
    r.put("oil_drum east", 21, 1, 33)
    r.put("oil_drum east", 21, 1, 34)
    r.put("hardware_shelf east condition=stocked", 20, 1, 35, loot_marks(base=20))  # U10
    r.put(BARE.format("east") + " x2", 20, 1, 36)
    r.put("industrial_shelf east condition=stocked", 20, 1, 37, loot_marks(base=19))  # U11
    r.put("workbench_vise east", 20, 1, 18)
    r.put("paper_box_stack east", 20, 1, 19)
    r.put("cardboard_boxes east", 20, 1, 24, loot_marks(base=16))  # U12
    r.put("pallet_jack north", 24, 1, 35)
    r.put("pallet_jack north", 37, 1, 36)
    r.set("leaf_litter", 36, 1, 21, "north")
    r.set("moss_carpet_patch", 37, 1, 21, "north")
    r.set("broken_glass_debris", 36, 1, 20, "south")
    r.set("rust_stain_decal", 25, 1, 28, "north", face="floor")
    r.set("scattered_papers", 30, 1, 34, "west")
    r.set("chain_hoist", 38, 8, 26, "south")
    r.set("high_bay_lamp", 26, 9, 20, "north", state="on")
    r.set("high_bay_lamp", 26, 9, 32, "north", state="broken")
    r.set("high_bay_lamp", 36, 9, 20, "north", state="off")
    r.set("high_bay_lamp", 36, 9, 32, "north", state="on")
    r.set("factory_safety_sign", 20, 3, 25, "east", symbol="overhead_crane")
    r.set("factory_safety_sign", 20, 3, 33, "east", symbol="hard_hat")
    r.set("stencil_decal", 33, 1, 36, "north", face="floor", kind="0")
    r.set("stencil_decal", 33, 1, 26, "north", face="floor", kind="0")

    # --- 3. Main Hall 1F: East CNC & Lathe Bay (X=42..56, Z=16..40) ---
    # Precision turning bay tucked against the east daylight windows and high-bay pallet racks.
    r.put("industrial_lathe west", 53, 1, 26)  # x=53, z=26..27
    r.put("industrial_lathe west", 53, 1, 30)  # x=53, z=30..31
    r.put("industrial_lathe west", 53, 1, 34)  # x=53, z=34..35
    r.put("industrial_lathe east", 44, 1, 26)  # x=44, z=26..27
    r.put("workbench_vise west", 56, 1, 25)
    r.put("industrial_toolbox west", 56, 1, 28, loot_marks(base=21))  # U13
    r.put("mechanical_parts_crate west", 56, 1, 32, loot_marks(base=22))  # U14
    r.put("industrial_shelf west condition=stocked", 56, 1, 37, loot_marks(base=20))  # U15
    r.put(BARE.format("west") + " x2", 56, 1, 38)
    r.put(FALLEN.format("west"), 56, 1, 39)
    r.put("hardware_shelf north condition=stocked", 45, 1, 39, loot_marks(base=21))  # U16
    r.put("hardware_shelf north condition=stocked", 46, 1, 39, loot_marks(base=20))  # U17
    r.put(RACK.format("north") + " x2", 42, 1, 39)
    r.put(EMPTY.format("north") + " x2", 43, 1, 39)
    r.put("crate_stack south x2", 48, 1, 30)
    r.put("crate_stack south x2", 48, 1, 31)
    r.put("supply_pallet west", 48, 1, 32)
    r.put("crate_stack south x2", 47, 1, 35)
    r.put("crate_stack south x2", 51, 1, 29)
    r.put("crate_stack south x2", 46, 1, 15)
    # Extra lathe-bay stock racks, scrap crates & workbenches breaking all sightlines <= 20
    for pz in (18, 19, 20):
        r.put(RACK.format("west") + " x2", 56, 1, pz)
    r.put("crate_stack west x2", 49, 1, 18)
    r.put("crate_stack west x2", 49, 1, 19)
    r.put("supply_pallet west", 49, 1, 20)
    r.put("crate_stack south x2", 43, 1, 33)
    r.put("crate_stack south x2", 44, 1, 33)
    r.put("supply_pallet south", 45, 1, 33)
    r.put("crate_stack south x2", 43, 1, 18)
    r.put("supply_pallet south", 44, 1, 18)
    r.put("crate_stack south x2", 45, 1, 18)
    r.put("workbench_vise west", 56, 1, 22)
    r.put("oil_drum west", 55, 1, 21)
    r.put("paper_box_stack south", 49, 1, 38)
    r.put("crate_stack south x2", 50, 1, 38)
    r.put("supply_pallet north", 52, 1, 38)
    r.put("crate_stack north x2", 49, 1, 34)
    r.put("cable_reel west", 50, 1, 27)
    r.put("cable_reel north", 48, 1, 36)
    r.put("oil_drum west", 55, 1, 24)
    r.put("oil_drum west", 55, 1, 39)
    r.put("paper_box_stack west", 45, 1, 22)
    r.put("cardboard_boxes south", 46, 1, 22, loot_marks(base=17))  # U18
    r.put("pallet_cargo north", 42, 1, 22, loot_marks(base=24))    # U19
    r.set("bunker_wall_pipes", 56, 3, 27, "west")
    r.set("bunker_wall_pipes", 56, 3, 28, "west")
    r.set("soviet_gauge_panel", 56, 3, 29, "west", state="off")
    r.set("electric_breaker", 56, 2, 33, "west", state="on")
    r.set("factory_safety_sign", 56, 3, 35, "west", symbol="high_voltage")
    r.set("fire_extinguisher", 50, 1, 39, "north")
    r.set("high_bay_lamp", 48, 9, 20, "north", state="broken")
    r.set("high_bay_lamp", 48, 9, 35, "north", state="on")
    r.set("broken_glass_debris", 55, 1, 29, "west")

    # --- 4. Main Hall 1F Under-Mezzanine Bays (X=20..56, Z=7..15) ---
    # Deep shipping racks, wire-mesh tool crib, and compressor corner beneath the warm-lit dispatch floor.
    r.put(RACK.format("south") + " x2", 21, 1, 7)
    r.put(RACK.format("south") + " x2", 22, 1, 7)
    r.put(EMPTY.format("south") + " x2", 23, 1, 7)
    r.put("shipping_crate south", 25, 1, 7, loot_marks(base=22))       # U20
    r.put("export_supply_pallet south", 27, 1, 7, loot_marks(base=24))  # U21
    r.put("cargo_rack south condition=stocked", 29, 1, 7, loot_marks(base=20))  # U22
    r.put("cargo_rack south condition=empty", 30, 1, 7)
    r.put("crate_stack south x2", 34, 1, 7)
    r.put("supply_pallet south", 35, 1, 7)
    r.put("crate_stack south x2", 45, 1, 10)
    r.put("crate_stack south x2", 28, 1, 10)
    r.put("crate_stack south x2", 52, 1, 29)
    r.put("pallet_cargo south", 36, 1, 7, loot_marks(base=23))   # U23
    r.put("industrial_shelf south condition=stocked", 38, 1, 7, loot_marks(base=19))  # U24
    r.put(BARE.format("south") + " x2", 39, 1, 7)
    r.put("switchgear_cabinet south", 43, 1, 7)
    r.put("switchgear_cabinet south", 44, 1, 7)
    r.put("sump_pump south", 46, 1, 8)
    r.put("field_generator south state=off", 50, 1, 8)
    r.put("fuel_jerrycan south", 52, 1, 8)
    r.put("industrial_toolbox west", 55, 1, 8, loot_marks(base=22))  # U25
    r.put("mechanical_parts_crate west", 55, 1, 9, loot_marks(base=21))  # U26
    r.put("crate_stack north", 22, 1, 13)
    r.put("paper_box_stack north", 23, 1, 13)
    r.put("cardboard_boxes north", 24, 1, 13, loot_marks(base=17))  # U27
    r.put("crate_stack north", 36, 1, 13)
    r.put("cable_reel north", 37, 1, 13)
    r.put("supply_pallet north", 27, 1, 13)
    r.put("crate_stack north x2", 28, 1, 13)
    r.put("supply_pallet north", 29, 1, 13)
    r.put("crate_stack south x2", 40, 1, 7)
    r.put("supply_pallet north", 46, 1, 13)
    r.put("crate_stack north x2", 47, 1, 13)
    r.put("cable_reel north", 49, 1, 13)
    r.put("oil_drum south", 53, 1, 7)
    r.put("oil_drum south", 54, 1, 7)
    r.set("emergency_beacon", 40, 4, 7, "south", state="on")  # Warm/amber point deep under mezzanine
    r.set("factory_safety_sign", 45, 3, 7, "south", symbol="high_voltage")
    r.set("factory_safety_sign", 50, 3, 7, "south", symbol="flammable")
    r.set("bunker_wall_pipes", 47, 3, 7, "south")
    r.set("bunker_wall_pipes", 48, 3, 7, "south")
    r.lamps(5, [(25, 11), (32, 11), (48, 11)], broken=((32, 11),), off=((25, 11),), name="industrial_lamp")

    # --- 5. Main Hall 2F Mezzanine Catwalk & Blue-Badge Vault (X=20..56, Z=7..14, walk_y=7) ---
    # Vault (industrial_ops, inner X=36..44, Z=9..12, walk_y=7): 6 LOCKED containers (base=28..34).
    r.put("equipment_crate south", 36, 7, 9, loot_marks(base=34))       # L1
    r.put("transit_case south", 37, 7, 9, loot_marks(base=32))          # L2
    r.put("commercial_safe south", 38, 7, 9, loot_marks(base=34))       # L3
    r.put("industrial_shelf south condition=stocked", 40, 7, 9, loot_marks(base=28))  # L4
    r.put("customs_file_cabinet south", 42, 7, 9, loot_marks(base=30))  # L5
    r.put("hardware_shelf south condition=stocked", 44, 7, 9, loot_marks(base=30))    # L6
    r.put("desk north", 40, 7, 12)
    r.set("scattered_papers", 41, 7, 11, "east")
    r.lamps(9, [(38, 10), (42, 10)], name="industrial_lamp")

    # Open 2F catwalk east & west of vault
    r.put("desk south", 23, 7, 8)
    r.put("customs_file_cabinet south", 25, 7, 8, loot_marks(base=22))  # U28
    r.put(SHELF.format("south") + " x2", 26, 7, 8)
    r.put("tall_locker_bottom south", 28, 7, 8, loot_marks(base=18))    # U29
    r.set("tall_locker_top", 28, 8, 8, "south")
    r.put("crate_stack north", 30, 7, 12)
    r.put("paper_box_stack west", 49, 7, 8)
    r.put("cardboard_boxes south", 50, 7, 8, loot_marks(base=18))       # U30
    r.put("industrial_toolbox west", 55, 7, 9, loot_marks(base=22))     # U31
    r.put("crate_stack west", 55, 7, 11)
    r.set("factory_safety_sign", 33, 9, 11, "west", symbol="hard_hat")
    r.set("factory_safety_sign", 47, 9, 11, "east", symbol="overhead_crane")
    r.lamps(10, [(25, 11), (51, 11)], broken=(), name="industrial_lamp")

    # --- 6. West 2-Story Office Annex 1F (X=6..18, Z=9..38, walk_y=1) ---
    # Lobby (Z=29..38)
    r.put("reception_counter south", 9, 1, 32)
    r.put("reception_counter south", 10, 1, 32)
    r.put("waiting_bench east", 6, 1, 35)
    r.put("waiting_bench east", 6, 1, 36)
    r.put("mall_trash_bin north", 17, 1, 37)
    r.put("planter south", 17, 1, 30)
    r.put("customs_file_cabinet north", 13, 1, 37, loot_marks(base=20))  # U32
    r.set("bunker_wall_clock", 11, 3, 29, "south", state="off")
    r.set("exit_sign", 12, 3, 38, "north", state="on")
    r.put("waiting_bench west", 17, 1, 33)
    r.put("waiting_bench west", 17, 1, 34)
    r.put("crate_stack north", 6, 1, 37)
    r.put("paper_box_stack north", 7, 1, 37)
    r.put("folding_table north", 14, 1, 30)
    r.put("folding_chair north", 14, 1, 31)
    r.set("scattered_papers", 10, 1, 35, "east")
    r.lamps(5, [(11, 34)], name="industrial_lamp")

    # Locker & Washroom (Z=21..28) — 1 searchable locker + 2 empty gear racks matching the 2 pairs of work boots
    r.put("tall_locker_bottom south", 6, 1, 21, loot_marks(base=17))  # U33
    r.set("tall_locker_top", 6, 2, 21, "south")
    r.put(BARE.format("south") + " x2", 7, 1, 21)
    r.put(BARE.format("south") + " x2", 8, 1, 21)
    r.set("left_behind", 6, 1, 22, "south", thing="work_boots")
    r.set("left_behind", 7, 1, 22, "south", thing="work_boots")
    r.put("barracks_washbasin west", 17, 1, 22)
    r.put("barracks_washbasin west", 17, 1, 23)
    r.put("barracks_toilet west", 17, 1, 26)
    r.put("mess_bench north", 8, 1, 25)
    r.put("crate_stack north", 12, 1, 27)
    r.put("cardboard_boxes north", 13, 1, 27, loot_marks(base=16))  # U34
    r.lamps(5, [(11, 24)], broken=((11, 24),), name="industrial_lamp")

    # First-Aid Infirmary (Z=14..20, 1 folding_surgery_bed placeholder)
    r.set("military_hospital_bed_head", bx, by, bz, bface)
    r.set("military_hospital_bed_foot", bx + 1, by, bz, bface)
    r.put("medicine_cabinet south", 8, 2, 14, loot_marks(base=22))     # U35
    r.put("first_aid_kit south", 9, 2, 14, loot_marks(base=21))        # U36
    r.put("medical_file_cabinet south", 13, 1, 14, loot_marks(base=20))  # U37
    r.put("iv_stand east", 6, 1, 17)
    r.put("medical_screen east", 9, 1, 17)
    r.put("folding_table north", 13, 1, 19)
    r.put("folding_chair west", 14, 1, 19)
    r.set("hospital_wayfinding_sign", 11, 3, 19, "north", symbol="clinic")
    r.lamps(5, [(11, 17)], name="cleanroom_light_panel")

    # North Annex Breaker & Utility Room (Z=9..13)
    r.put("switchgear_cabinet south", 7, 1, 9)
    r.put("industrial_toolbox south", 10, 1, 9, loot_marks(base=20))  # U38
    r.put("crate_stack south", 12, 1, 9)
    r.put("oil_drum north", 16, 1, 12)
    r.set("soviet_gauge_panel", 8, 3, 9, "south", state="off")
    r.set("factory_safety_sign", 11, 3, 9, "south", symbol="high_voltage")
    r.lamps(5, [(12, 11)], off=((12, 11),), name="industrial_lamp")

    # --- 7. West 2-Story Office Annex 2F (X=6..18, Z=9..38, walk_y=7) ---
    # Engineering Drafting Office (Z=21..38)
    r.put("desk east", 7, 7, 25)
    r.put("desk east", 7, 7, 30)
    r.put("desk east", 7, 7, 34)
    r.put("desk west", 16, 7, 26)
    r.put("desk west", 16, 7, 31)
    r.put("cubicle_partition south", 11, 7, 25)
    r.put("cubicle_partition south", 12, 7, 25)
    r.put("cubicle_partition south", 11, 7, 35)
    r.put("cubicle_partition south", 12, 7, 35)
    r.put("tactical_map_table north", 11, 7, 31)
    r.put("photocopier west", 17, 7, 35)
    r.put(SHELF.format("east") + " x2", 6, 7, 35)
    r.put("customs_file_cabinet east", 6, 7, 36, loot_marks(base=22))  # U39
    r.put("paper_box_stack west", 17, 7, 23)
    r.put("crate_stack south", 13, 7, 21)
    r.put("supply_pallet south", 14, 7, 21)
    r.put("desk east", 7, 7, 22)
    r.put("desk west", 16, 7, 28)
    r.put("cubicle_partition south", 9, 7, 28)
    r.put("cubicle_partition south", 9, 7, 29)
    r.put("folding_table north", 12, 7, 33)
    r.put("folding_chair north", 12, 7, 34)
    r.put(BARE.format("east") + " x2", 6, 7, 33)
    r.put(SHELF.format("west") + " x2", 17, 7, 33)
    r.put("paper_box_stack west", 17, 7, 27)
    r.put("mall_trash_bin north", 16, 7, 37)
    r.put("planter north", 8, 7, 37)
    r.set("bunker_wall_clock", 11, 9, 21, "south", state="off")
    r.set("broken_glass_debris", 6, 7, 28, "east")
    r.set("scattered_papers", 11, 7, 29, "north")
    r.lamps(10, [(11, 25), (11, 33)], broken=((11, 33),), name="industrial_lamp")

    # 2F Staff Canteen & Breakroom (Z=9..20)
    r.put("food_court_table north", 9, 7, 13)
    r.put("food_court_table north", 9, 7, 16)
    r.put("food_court_table north", 13, 7, 13)
    r.put("food_court_table north", 13, 7, 16)
    r.put("kitchen_counter south", 14, 7, 9)
    r.put("kitchen_sink south", 15, 7, 9)
    r.put("kitchen_stove south", 16, 7, 9)
    r.put("ration_box west", 17, 7, 15, loot_marks(base=18))  # U40
    r.put("crate_stack south", 6, 7, 9)
    r.put("paper_box_stack south", 7, 7, 9)
    r.put("mess_bench east", 6, 7, 14)
    r.put("mess_bench east", 6, 7, 15)
    r.put("supply_pallet east", 6, 7, 17)
    r.put("planter west", 17, 7, 19)
    r.put("canteen_counter south", 17, 7, 9)
    r.set("left_behind", 9, 8, 13, "north", thing="lunch_box")
    r.set("left_behind", 9, 8, 16, "south", thing="paper_cup")
    r.put("mall_trash_bin east", 6, 7, 19)
    r.lamps(10, [(12, 14)], name="industrial_lamp")

    r.done()

    print("1F stamping hall:", count(w, 20, 1, 16, 41, 40))
    print("1F lathe bay:", count(w, 42, 1, 16, 56, 40))
    print("1F under-mezz:", count(w, 20, 1, 7, 56, 15))
    print("2F annex office:", count(w, 6, 7, 21, 18, 38))
    print("2F annex canteen:", count(w, 6, 7, 9, 18, 20))
    return 40, 6
