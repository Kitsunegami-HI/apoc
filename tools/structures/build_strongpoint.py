"""Generates Structure #5: Strongpoint (woodland + desert variants, expanded 47 x 14 x 43 layout).

Design:
- Tactically fortified medium compound (47 x 14 x 43, <= 48^3) with wide perimeter setbacks from internal buildings
  (6-block front plaza Z=6..11, 11-15 block wide open central courtyard X=19..29/33, 3-block W/E patrol lanes,
  5-block rear yard Z=35..39), tapering North vehicle approach, gatehouse with barrier gate + pedestrian sally port,
  continuous wire-mesh perimeter + outer gabions/sandbags/razor wire, and forward hedgehogs.
- West Main Wing (X=6..18, Z=12..33, 3 connected unlocked rooms): Command & Mess Hall, Barracks Bunks & Sanitation,
  Field Surgery Wing (ceiling-mounted surgical_lamp over field_operating_table). Grounded exterior South stairs to
  West Rooftop HMG Nest #1.
- East Locked Reinforced Armory Vault (X=30..40, Z=23..33) locked ONLY by key (vault_steel_door +
  apoc_facility:military_armory + exit button, ZERO keycards/readers), 6-sided 2-layer indestructible, plus grounded
  stairs onto Armory roof -> East Overwatch Tower housing HMG Nest #2, Searchlight, and continuous-post camo canopy;
  Utility Bay with trailer_generator north of Armory under/beside tower.
- 2 heavy_machine_guns, 1 searchlight, 1 light mast, 19 searchable containers.
Dimensions: 47 x 14 x 43 (X=0..46, Y=0..13, Z=0..42). Flush ground at Y=0.
"""
from __future__ import annotations

from pathlib import Path
from nbt_writer import StructureBuilder, THEMES, is_searchable_container, light_mast, long_bed
from room_kit import EMPTY, RACK, SHELF, Rooms, assert_all_in_reach

ROOT = Path(__file__).resolve().parents[2]
OUT_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/strongpoint"


def build_variant(theme_name: str) -> StructureBuilder:
    t = THEMES[theme_name]
    b = StructureBuilder(47, 14, 43)

    # --- 1. Tapering North vehicle approach (Z=0..4) + wide compound ground pad (X=2..44, Z=5..40) -------------------
    b.set(22, 0, 0, t["path_edge"])
    b.set(24, 0, 0, t["gravel"])
    b.set(21, 0, 1, t["gravel"])
    b.set(22, 0, 1, t["path_main"])
    b.set(23, 0, 1, t["path_edge"])
    b.set(24, 0, 1, t["path_main"])
    b.set(25, 0, 1, t["path_edge"])
    b.set(26, 0, 1, t["gravel"])
    b.set(20, 0, 2, t["path_edge"])
    b.set(21, 0, 2, t["path_main"])
    b.fill(22, 0, 2, 24, 0, 2, "apoc_facility:asphalt_road")
    b.set(25, 0, 2, t["gravel"])
    b.set(26, 0, 2, t["path_edge"])
    b.fill(19, 0, 3, 27, 0, 3, t["path_edge"])
    b.fill(21, 0, 3, 25, 0, 4, "apoc_facility:asphalt_road")
    b.fill(23, 0, 2, 23, 0, 4, "apoc_facility:road_line_dashed", {"facing": "north"})

    # Outer flank pad along Z=4 under gabions/sandbags/razor wire
    for x in range(3, 44):
        if not (21 <= x <= 25):
            b.set(x, 0, 4, t["gravel"] if x % 3 == 0 else t["path_edge"])
    b.clear_air(3, 1, 0, 43, 6, 4)

    # Wide compound pad X=2..44, Z=5..40 (outer X=0..1, 45..46 and Z=41..42 stay sparse structure_void)
    for z in range(5, 41):
        for x in range(2, 45):
            if 21 <= x <= 25 and z <= 35:
                tile = t["path_main"]
            elif 19 <= x <= 29 and 7 <= z <= 34:
                tile = t["path_edge"] if (x + z) % 5 != 0 else t["path_main"]
            elif (x + z) % 7 == 0:
                tile = t["gravel"]
            elif 4 <= x <= 42 and 7 <= z <= 38:
                tile = t["path_edge"]
            else:
                tile = t["gravel"]
            b.set(x, 0, z, tile)
    b.clear_air(2, 1, 5, 44, 13, 40)

    # --- 2. Wide Fortified Perimeter Enclosure (X=2..44, Z=5..40) ----------------------------------------------------
    for cx, cz in ((2, 5), (44, 5), (2, 40), (44, 40)):
        b.fill(cx, 1, cz, cx, 3, cz, t["wall_accent"])

    # North perimeter Z=5 + Centered Gatehouse (X=20..26, Z=5)
    for x in range(3, 44):
        if 20 <= x <= 26:
            continue
        if x in (8, 14, 32, 38):
            b.fill(x, 1, 5, x, 2, 5, t["wall_accent"])
        else:
            b.set(x, 1, 5, "apoc_facility:wire_mesh_fence")
            b.set(x, 2, 5, "apoc_facility:wire_mesh_fence")
        b.set(x, 3, 5, "apoc_facility:wire_mesh_top", {"facing": "north"})

    b.fill(20, 1, 5, 20, 4, 5, t["wall_accent"])
    b.fill(26, 1, 5, 26, 4, 5, t["wall_accent"])
    b.fill(21, 4, 5, 25, 4, 5, t["wall_accent"])
    b.set(23, 4, 5, "apoc_facility:warning_block")
    b.set(20, 5, 5, "apoc_facility:floodlight", {"facing": "north", "state": "on"})
    b.set(26, 5, 5, "apoc_facility:floodlight", {"facing": "north", "state": "on"})
    b.set(20, 2, 4, "apoc_facility:military_sign", {"facing": "north", "symbol": "shield"})
    b.set(26, 2, 4, "apoc_facility:military_sign", {"facing": "north", "symbol": "restricted"})
    b.set(21, 4, 4, "apoc_facility:security_camera", {"facing": "north", "state": "on"})
    b.set(18, 1, 6, "apoc_facility:ammo_crate", {"facing": "south"})

    # Barrier gate (X=21, pole X=22..24) + clear 1-wide pedestrian sally port at X=25
    b.set(21, 1, 5, "apoc_facility:barrier_gate", {"facing": "north", "open": "false", "powered": "false"})
    for px in (22, 23, 24):
        b.set(px, 1, 5, "apoc_facility:barrier_gate_pole", {"facing": "north", "open": "false"})

    # Outer North flank cover along Z=4 & forward chicane along Z=1..3
    for gx in (5, 6, 7, 15, 16, 29, 30, 39, 40, 41):
        b.set(gx, 1, 4, "apoc_facility:gabion_barrier", {"facing": "north"})
    for sx in (10, 11, 12, 17, 18, 33, 34, 35, 36):
        b.set(sx, 1, 4, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    for rx in (3, 4, 42, 43):
        b.set(rx, 1, 4, "apoc_facility:razor_wire", {"facing": "north"})
    b.set(19, 1, 3, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(27, 1, 3, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(20, 1, 2, "apoc_facility:jersey_barrier", {"facing": "north"})
    b.set(26, 1, 2, "apoc_facility:traffic_barrier", {"facing": "north"})
    b.set(21, 1, 3, "apoc_facility:warning_post", {"facing": "north"})
    b.set(26, 1, 1, "apoc_facility:warning_post", {"facing": "north"})

    # South perimeter Z=40
    for x in range(3, 44):
        if x in (8, 14, 20, 26, 32, 38):
            b.fill(x, 1, 40, x, 2, 40, t["wall_accent"])
        else:
            b.set(x, 1, 40, "apoc_facility:wire_mesh_fence")
            b.set(x, 2, 40, "apoc_facility:wire_mesh_fence")
        b.set(x, 3, 40, "apoc_facility:wire_mesh_top", {"facing": "south"})

    # West & East perimeters (X=2, X=44, Z=6..39)
    for z in range(6, 40):
        for px, facing in ((2, "west"), (44, "east")):
            if z in (11, 17, 23, 29, 35):
                b.fill(px, 1, z, px, 2, z, t["wall_accent"])
            else:
                b.set(px, 1, z, "apoc_facility:wire_mesh_fence")
                b.set(px, 2, z, "apoc_facility:wire_mesh_fence")
            b.set(px, 3, z, "apoc_facility:wire_mesh_top", {"facing": facing})

    # Courtyard perimeter floodlights (keep wide central courtyard completely open!)
    b.set(19, 1, 11, "apoc_facility:floodlight", {"facing": "east", "state": "on"})
    b.set(29, 1, 23, "apoc_facility:floodlight", {"facing": "west", "state": "on"})
    light_mast(b, 27, 1, 19, 8, "west")

    # --- 3. West Main Wing: Command & Mess / Barracks / Field Surgery (X=6..18, Y=0..6, Z=12..33) --------------------
    b.fill(6, 0, 12, 18, 0, 33, "apoc_facility:weathered_concrete")
    b.fill(6, 1, 12, 18, 6, 33, "apoc_facility:weathered_concrete")
    for cx, cz in ((6, 12), (18, 12), (6, 33), (18, 33)):
        b.fill(cx, 1, cz, cx, 6, cz, t["wall_accent"])

    # Three interior bays + partition walls at Z=19 and Z=26
    b.clear_air(7, 1, 13, 17, 4, 18)
    b.clear_air(7, 1, 20, 17, 4, 25)
    b.clear_air(7, 1, 27, 17, 4, 32)

    # 2-wide doorways (Courtyard E into Command & Barracks, interior partitions Z=19 & Z=26)
    b.clear_air(18, 1, 15, 18, 2, 16)
    b.clear_air(18, 1, 22, 18, 2, 23)
    b.clear_air(12, 1, 19, 13, 2, 19)
    b.clear_air(12, 1, 26, 13, 2, 26)

    b.set(17, 3, 15, "apoc_facility:exit_sign", {"facing": "west", "state": "on"})
    b.set(19, 3, 15, "apoc_facility:security_camera", {"facing": "east", "state": "on"})

    # Waist-high boarded windows on outer walls
    b.set(13, 2, 12, "apoc_facility:boarded_window", {"facing": "north", "broken": "false"})
    b.set(6, 2, 15, "apoc_facility:boarded_window", {"facing": "west", "broken": "false"})
    b.set(6, 2, 22, "apoc_facility:boarded_window", {"facing": "west", "broken": "false"})
    b.set(6, 2, 30, "apoc_facility:boarded_window", {"facing": "west", "broken": "false"})

    # Room 1: Command & Mess Hall (X=7..17, Z=13..18)
    b.set(10, 1, 14, "apoc_facility:tactical_map_table", {"facing": "north"})
    b.set(11, 2, 13, "apoc_facility:briefing_board", {"facing": "south"})
    b.set(13, 1, 13, "apoc_facility:transit_case", {"facing": "south"})
    b.set(7, 1, 17, "apoc_facility:field_stove", {"facing": "east", "state": "on"})
    b.set(7, 1, 18, "apoc_facility:canteen_counter", {"facing": "north"})
    b.set(8, 1, 18, "apoc_facility:water_dispenser_military", {"facing": "north"})
    b.set(9, 1, 18, "apoc_facility:ration_box", {"facing": "north"})
    b.set(16, 1, 18, "apoc_facility:industrial_shelf", {"facing": "north", "condition": "stocked"})
    b.set(14, 1, 14, "apoc_facility:mess_table", {"facing": "north"})
    b.set(15, 1, 14, "apoc_facility:mess_table", {"facing": "north"})
    b.set(14, 1, 15, "apoc_facility:mess_bench", {"facing": "north"})
    b.set(15, 1, 15, "apoc_facility:mess_bench", {"facing": "north"})
    b.set(16, 1, 13, "apoc_facility:fire_extinguisher", {"facing": "west"})
    b.set(17, 2, 17, "apoc_facility:electric_breaker", {"facing": "west", "state": "on"})
    b.set(10, 4, 15, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(15, 4, 16, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Room 2: Barracks Bunks & Sanitation (X=7..17, Z=20..25)
    long_bed(b, "bunk_bed_frame", 7, 1, 20, "west", high=2)
    b.set(7, 1, 21, "apoc_facility:steel_footlocker", {"facing": "east"})          # searchable #3
    long_bed(b, "bunk_bed_frame", 7, 1, 24, "west", high=2)
    b.set(7, 1, 25, "apoc_facility:sleeping_bag", {"facing": "east"})
    b.set(9, 1, 20, "apoc_facility:sleeping_bag", {"facing": "east"})
    b.set(7, 1, 23, "apoc_facility:steel_footlocker", {"facing": "east"})
    b.set(10, 1, 25, "apoc_facility:tall_locker_bottom", {"facing": "north"})
    b.set(10, 2, 25, "apoc_facility:tall_locker_top", {"facing": "north"})
    b.set(9, 1, 25, "apoc_facility:steel_wardrobe", {"facing": "north"})
    b.set(15, 1, 20, "apoc_facility:barracks_washbasin", {"facing": "south"})
    b.set(16, 1, 20, "apoc_facility:barracks_toilet", {"facing": "south"})
    b.set(10, 2, 20, "apoc_facility:military_bulletin_board", {"facing": "south"})
    b.set(10, 4, 22, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(15, 4, 23, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Room 3: Field Surgery Wing (X=7..17, Z=27..32)
    b.set(11, 1, 30, "apoc_facility:field_operating_table", {"facing": "north"})
    b.set(11, 4, 30, "apoc_facility:surgical_lamp", {"facing": "north", "state": "on"})
    b.set(12, 1, 30, "apoc_facility:vital_monitor", {"facing": "west", "state": "on"})
    b.set(10, 1, 30, "apoc_facility:iv_stand", {"facing": "east"})
    b.set(7, 1, 32, "apoc_facility:autoclave_sterilizer", {"facing": "north"})
    b.set(7, 1, 28, "apoc_facility:medicine_cabinet", {"facing": "east"})
    b.set(7, 1, 29, "apoc_facility:first_aid_kit", {"facing": "east"})
    b.set(13, 1, 32, "apoc_facility:first_aid_kit", {"facing": "north"})
    b.set(17, 1, 28, "apoc_facility:military_hospital_bed_head", {"facing": "east"})
    b.set(16, 1, 28, "apoc_facility:military_hospital_bed_foot", {"facing": "east"})
    b.set(14, 1, 29, "apoc_facility:medical_screen", {"facing": "north"})
    long_bed(b, "field_stretcher", 17, 1, 32, "east")
    b.set(8, 4, 29, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(15, 4, 30, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Grounded exterior West Roof staircase along Z=34 (X=18..13 -> solid landing (12, 6, 34) -> roof (12, 7, 33))
    stair_w = {"facing": "west", "half": "bottom", "shape": "straight"}
    for idx, sx in enumerate((18, 17, 16, 15, 14, 13)):
        sy = 1 + idx
        if sy > 1:
            b.fill(sx, 1, 34, sx, sy - 1, 34, t["wall_accent"])
        b.set(sx, sy, 34, t["stairs"], stair_w)
    b.fill(12, 1, 34, 12, 6, 34, t["wall_accent"])

    # West Rooftop Y=7 perimeter railing + Front-West HMG Nest #1
    b.add_roof_railing(
        6, 7, 12, 18, 33, t["wall_accent"],
        skip_cells={(12, 33), (13, 33), (7, 12), (8, 12), (9, 12), (10, 12), (11, 12), (12, 12)},
    )
    for sx in (8, 9, 10, 11):
        b.set(sx, 7, 12, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(9, 7, 13, "apoc_facility:heavy_machine_gun", {"facing": "north", "broken": "false"})
    b.set(11, 7, 13, "apoc_facility:ammo_shelf", {"facing": "west"})                 # searchable #1
    b.fill(7, 10, 12, 12, 10, 16, t["camo"], {"facing": "north"})
    for px, pz in ((7, 12), (12, 12), (7, 16), (12, 16)):
        b.fill(px, 7, pz, px, 10, pz, "minecraft:iron_bars")

    # --- 4. East Locked Reinforced Armory Vault (X=30..40, Y=0..6, Z=23..33, Key-Only, NO keycards) -----------------
    b.build_locked_vault(30, 0, 23, 40, 6, 33)

    # West doorway at Z=28 (step X=29, vault_steel_door at X=31, military_armory key only)
    b.set(29, 1, 28, t["wall_accent"])
    b.clear_air(30, 2, 28, 31, 3, 28)
    b.set(31, 2, 27, "apoc_facility:reinforced_door_frame")
    b.set(31, 3, 27, "apoc_facility:reinforced_door_frame")
    b.set(31, 2, 29, "apoc_facility:reinforced_door_frame")
    b.set(31, 3, 29, "apoc_facility:reinforced_door_frame")
    b.set(31, 4, 28, "apoc_facility:reinforced_door_frame")
    b.place_door(31, 2, 28, "apoc_facility:vault_steel_door", "west", hinge="left",
                 lock_categories=["apoc_facility:military_armory"], lock_mode="key")
    b.set(32, 3, 27, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    b.set(29, 3, 27, "apoc_facility:military_sign", {"facing": "west", "symbol": "restricted"})

    # Hermetic 2-layer North viewport & vent seal
    b.set(35, 3, 23, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(35, 3, 24, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(37, 4, 23, "apoc_facility:reinforced_vent_seal", {"facing": "north"})
    b.set(37, 4, 24, "apoc_facility:reinforced_armor_lining")

    # Locked Armory Interior (X=32..38, Y=2..4, Z=25..31)
    b.set(33, 2, 25, "apoc_facility:weapon_rack", {"facing": "south", "display": "rifle"})
    b.set(34, 2, 25, "apoc_facility:weapon_rack", {"facing": "south", "display": "shotgun"})
    b.set(36, 2, 25, "apoc_facility:weapon_rack", {"facing": "south", "display": "smg"})
    b.set(38, 2, 26, "apoc_facility:gun_workbench", {"facing": "west"})
    b.set(38, 2, 28, "apoc_facility:ordnance_rack", {"facing": "west"})
    b.set(38, 2, 30, "apoc_facility:armor_stand_military", {"facing": "west"})
    b.set(38, 2, 31, "apoc_facility:equipment_crate", {"facing": "west"})
    b.set(36, 2, 31, "apoc_facility:ammo_crate", {"facing": "north"})
    b.set(33, 2, 31, "apoc_facility:weapon_case_right", {"facing": "north"})
    b.set(34, 2, 31, "apoc_facility:weapon_case_left", {"facing": "north"})
    b.set(32, 2, 31, "apoc_facility:transit_case", {"facing": "north"})
    b.set(32, 2, 26, "apoc_facility:ammo_shelf", {"facing": "east"})
    b.set(34, 4, 28, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(37, 4, 28, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Grounded South Armory Roof staircase along Z=34 (X=30..35 -> solid landing (36, 6, 34) -> roof (36, 7, 33))
    stair_e = {"facing": "east", "half": "bottom", "shape": "straight"}
    for idx, sx in enumerate((30, 31, 32, 33, 34, 35)):
        sy = 1 + idx
        if sy > 1:
            b.fill(sx, 1, 34, sx, sy - 1, 34, t["wall_accent"])
        b.set(sx, sy, 34, t["stairs"], stair_e)
    b.fill(36, 1, 34, 36, 6, 34, t["wall_accent"])

    b.add_roof_railing(
        30, 7, 23, 40, 33, t["wall_accent"],
        skip_cells={(35, 33), (36, 33), (32, 23), (33, 23), (34, 23), (35, 23), (36, 23), (37, 23)},
    )
    for sx in (32, 33, 34):
        b.set(sx, 7, 23, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(33, 7, 24, "apoc_facility:recoilless_rifle", {"facing": "north", "broken": "false"})

    # --- 5. East Overwatch Tower (X=34..40, Y=0..13, Z=13..19, Deck Y=8 -> feet Y=9) & Utility Bay --------------------
    b.fill(30, 0, 13, 40, 0, 19, t["wall_accent"])
    b.set(31, 1, 14, "apoc_facility:trailer_generator", {"facing": "west", "state": "off"})
    b.set(31, 1, 16, "apoc_facility:oil_drum", {"facing": "north"})
    b.set(32, 1, 16, "apoc_facility:oil_drum", {"facing": "north"})
    b.set(31, 1, 17, "apoc_facility:fuel_jerrycan", {"facing": "north"})
    b.set(32, 1, 17, "apoc_facility:water_jerrycan", {"facing": "north"})
    b.set(36, 1, 16, "apoc_facility:supply_pallet", {"facing": "east"})
    b.set(37, 1, 16, "apoc_facility:supply_pallet", {"facing": "east"})
    b.set(35, 1, 16, "apoc_facility:crate_stack", {"facing": "west"})
    b.set(30, 1, 12, "apoc_facility:floodlight", {"facing": "north", "state": "on"})

    # 4 corner tower columns + deck floor Y=8
    for cx, cz in ((34, 13), (40, 13), (34, 19), (40, 19)):
        b.fill(cx, 1, cz, cx, 7, cz, t["wall_accent"])
    b.fill(34, 8, 13, 40, 8, 19, t["planks"])
    for x in range(34, 41):
        b.set(x, 8, 13, t["wall_accent"])
        b.set(x, 8, 19, t["wall_accent"])
    for z in range(14, 19):
        b.set(34, 8, z, t["wall_accent"])
        b.set(40, 8, z, t["wall_accent"])

    # Grounded overpass bridge from Armory Roof (Y=7 at Z=23) -> Tower Deck (Y=9 at Z=19) along X=36
    stair_n = {"facing": "north", "half": "bottom", "shape": "straight"}
    b.fill(36, 1, 22, 36, 6, 22, t["wall_accent"])                                # level bridge pier (feet Y=7)
    b.set(36, 6, 21, t["wall_accent"])                                             # beam keeping Z=21 walkable below
    b.set(36, 7, 21, t["stairs"], stair_n)                                         # feet Y=8
    b.fill(36, 1, 20, 36, 7, 20, t["wall_accent"])
    b.set(36, 8, 20, t["stairs"], stair_n)                                         # feet Y=9 onto Tower Deck

    # Tower Deck Y=9 railings, sandbag parapet, HMG #2 & Searchlight
    b.add_roof_railing(
        34, 9, 13, 40, 19, t["wall_accent"],
        skip_cells={(35, 13), (36, 13), (37, 13), (38, 13), (39, 13), (36, 19)},
    )
    for sx in (35, 36, 37, 38, 39):
        b.set(sx, 9, 13, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(35, 9, 14, "apoc_facility:grenade_launcher", {"facing": "north", "broken": "false"})
    b.set(37, 9, 14, "apoc_facility:heavy_machine_gun", {"facing": "north", "broken": "false"})
    b.set(39, 9, 14, "apoc_facility:searchlight", {"facing": "north", "state": "on"})
    b.set(39, 9, 17, "apoc_facility:ammo_shelf", {"facing": "west"})

    # Overhead camo canopy Y=12 with continuous iron_bars posts Y=9..12 anchored onto deck Y=8
    b.fill(34, 12, 13, 40, 12, 19, t["camo"], {"facing": "north"})
    for px, pz in ((34, 13), (40, 13), (34, 19), (40, 19)):
        b.fill(px, 9, pz, px, 12, pz, "minecraft:iron_bars")
    b.set(40, 13, 19, "apoc_facility:comms_antenna", {"facing": "north"})

    # --- 6. What the garrison left ------------------------------------------------------------------------------------
    # The lavatory, behind a wall of its own.
    b.fill(14, 1, 20, 14, 4, 21, "apoc_facility:weathered_concrete")
    r = Rooms(b)
    # Command and mess: the map, the wireless, and supper still on the table.
    r.things(1, ("office_desk east + radio_station east state=on", 7, 13), ("office_desk east + rugged_terminal east state=on", 7, 14), ("swivel_chair west", 8, 14), (SHELF.format("south"), 8, 13), (SHELF.format("south"), 9, 13),
             ("folding_chair north", 10, 15), ("crate_stack east", 7, 16), ("mess_bench south", 14, 13), ("mess_bench south", 15, 13), ("crate_stack north", 10, 18), (RACK.format("north") + " x3", 14, 18), (EMPTY.format("north") + " x3", 15, 18),
             ("crate_stack north", 17, 18), ("paper_box_stack west", 17, 13))
    for x, z in ((9, 15), (11, 14), (12, 16)):
        r.put("scattered_papers east", x, 1, z)
    # Quarters: five bunks to the walls, a table for cards.
    r.things(1, ("bunk west x2", 7, 22), ("bunk east x2", 17, 25), ("folding_table north", 14, 25), ("folding_chair west", 15, 25), ("barracks_washbasin south", 17, 20), ("crate_stack south", 11, 20), ("water_jerrycan north", 11, 25))
    r.put("scattered_papers west", 13, 1, 24)
    # The surgery: it was full on the last day.
    r.things(1, ("scrub_sink north", 8, 32), (SHELF.format("north"), 9, 32), ("biohazard_bin north", 10, 32), ("crate_stack south", 7, 27), ("bed east", 17, 30), ("iv_stand west", 17, 29), (SHELF.format("south"), 17, 27), (SHELF.format("south"), 16, 27),
             ("body_bag west", 9, 27), ("body_bag west", 9, 28), ("crate_stack east", 7, 30))
    for x, z in ((11, 29), (12, 29), (10, 29), (13, 28), (12, 23), (16, 31)):
        r.set("blood_decal", x, 1, z, None)
    # The armoury.
    r.things(2, (RACK.format("west") + " x2", 35, 28), (RACK.format("west") + " x2", 35, 29), ("crate_stack east", 32, 30), ("scattered_papers west", 34, 27))
    # The yard: a truck drawn up inside the gate, and what they fell back behind.
    r.things(1, ("army_truck north", 26, 8), ("oil_drum west", 25, 12), ("supply_pallet north", 28, 16), ("crate_stack north", 29, 16), ("broken_slab north", 38, 8), ("concrete_rubble north", 41, 9))
    for x0, z0, x1, z1, facing in ((19, 27, 21, 27, "north"), (25, 30, 27, 30, "north"), (12, 37, 14, 37, "south"), (30, 37, 32, 37, "south"), (12, 8, 14, 8, "north"), (33, 9, 35, 9, "north")):
        r.row(f"sandbag {facing} layers=2 damaged=false", x0, 1, z0, x1, z1)
    r.things(1, ("crate_stack north", 13, 9), ("crate_stack north", 31, 36), ("supply_pallet east", 6, 37), ("oil_drum east", 3, 25), ("oil_drum east", 3, 26), ("crate_stack west", 43, 26), ("cable_reel south", 38, 18), ("crate_stack south", 37, 18))
    # The lanes along the fence and the yard behind: held one after another, and each left behind in its turn.
    for x0, z0, x1, z1, facing in ((3, 14, 4, 14, "north"), (4, 31, 5, 31, "south"), (42, 15, 43, 15, "north"), (41, 31, 42, 31, "south"), (20, 38, 20, 39, "west"), (36, 35, 36, 36, "east")):
        r.row(f"sandbag {facing} layers=3 damaged=false", x0, 1, z0, x1, z1)
    r.things(1, ("crate_stack east", 3, 15), ("jersey_barrier west", 5, 19), ("body_bag north", 4, 29), ("gabion_barrier east", 3, 34), ("concrete_rubble north", 9, 36), ("cable_reel east", 16, 36), ("oil_drum north", 17, 36),
             ("czech_hedgehog north", 24, 39), ("crate_stack north", 21, 39), ("folding_table south + rugged_terminal south state=broken", 27, 35), ("folding_chair north", 27, 36), ("oil_drum west", 43, 16), ("gabion_barrier west", 43, 20), ("crate_stack west", 41, 30),
             ("body_bag west", 40, 36), ("jersey_barrier north", 41, 39), ("field_generator west", 43, 34), ("fuel_jerrycan west", 43, 35))
    for x, z in ((24, 28), (22, 25), (20, 28), (23, 33)):
        r.set("blood_decal", x, 1, z, None)
    r.done()

    # --- 7. Structural, Walkability, Weapon, Container & Keycard Audits -----------------------------------------------
    b.audit(
        locked_seeds=[(35, 2, 28)],
        entrance_seed=(25, 1, 1),
        unlocked_targets=[
            (23, 1, 10),   # Open front plaza
            (23, 1, 22),   # Spacious open central courtyard
            (4, 1, 22),    # West perimeter patrol lane
            (42, 1, 22),   # East perimeter patrol lane
            (23, 1, 37),   # Rear compound yard
            (16, 1, 15),   # Command & Mess Hall
            (13, 1, 22),   # Barracks Bunks & Sanitation
            (13, 1, 29),   # Field Surgery Wing
            (29, 2, 28),   # Step outside locked Armory vault door
            (9, 7, 14),    # West Roof gunner position behind HMG #1
            (36, 7, 26),   # Armory roof landing
            (37, 9, 15),   # East Overwatch Tower behind HMG #2
            (39, 9, 15),   # East Overwatch Tower beside Searchlight
            (34, 1, 16),   # East Utility Bay beside trailer_generator
        ],
        allow_weapons=True,
    )

    container_count = sum(is_searchable_container(name, props) for name, props, _ in b.cells.values())
    assert container_count == 19, f"Expected 19 searchable containers in strongpoint, found {container_count}"
    hmg_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:heavy_machine_gun")
    assert hmg_count == 2, f"Expected 2 heavy_machine_guns in strongpoint, found {hmg_count}"
    gl_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:grenade_launcher")
    assert gl_count == 1, f"Expected 1 grenade_launcher in strongpoint, found {gl_count}"
    rr_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:recoilless_rifle")
    assert rr_count == 1, f"Expected 1 recoilless_rifle in strongpoint, found {rr_count}"
    searchlight_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:searchlight")
    assert searchlight_count == 1, f"Expected 1 searchlight in strongpoint, found {searchlight_count}"
    reader_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:keycard_reader")
    assert reader_count == 0, f"Unexpected keycard_reader in strongpoint: {reader_count}"
    assert_all_in_reach(b.cells, b.get, [(25, 1, 1)], b._has_support)
    return b


def main() -> None:
    for variant in ("woodland", "desert"):
        builder = build_variant(variant)
        builder.write_nbt(OUT_DIR / f"{variant}.nbt")
    print("Strongpoint woodland & desert variants audited and written.")


if __name__ == "__main__":
    main()
