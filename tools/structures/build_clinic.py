"""Generate woodland and desert variants of the Roadside Clinic (clinic).

Layout (33x12x28, <= 48x48x48, terrain-blended Y=0 flush):
  - South Emergency Pull-In Driveway & Quarantine Triage Awning (Z=16..27):
      Asphalt parking apron tapering into dirt/sand shoulders with sparse structure_void outer edges;
      parked 2x3x5 30-cell wrecked ambulance (apoc_facility:ambulance) facing east with rear doors
      opening onto a wheeled_gurney, body_bag, blood_decal trail, and exterior first_aid_kit;
      steel_scaffolding + quarantine_tarp_roof + biohazard_banner_tarp canopy over the 2x2 double
      hospital_swing_door entrance, flanked by caution_a_frame, retractable_belt_post, and
      quarantine_notice_board / hospital_wayfinding_sign.
  - Interior Floor Y=2 (walls Y=2..5, roof deck Y=6):
      * Triage Lobby & Registration (X=13..19, Z=10..14): waiting_bench, wheelchair, biohazard_bin,
        water_dispenser_military, L-shaped reception_counter with rugged_terminal & medical_file_cabinet.
      * Open Pharmacy & Dispensing Window (X=13..19, Z=3..8): unlocked hospital_swing_door from
        NW corridor, reception_counter & glazed dispensing window facing the Lobby, holding
        stocked pharmacy_glass_cabinet, medical_refrigerator, and first_aid_kit (T1: zero locks).
      * West Consultation, X-Ray & Staff Sterilization Wing (X=4..11, Z=3..14): exam counter with
        lab_microscope_set & lab_centrifuge, xray_lightbox, scrub_sink, medicine_cabinet,
        autoclave_sterilizer, hazmat_rack, steel_wardrobe, and north service exit.
      * East Trauma Bay & 2-Bed Observation Ward (X=21..28, Z=3..14): cleanroom_floor_tile surgery
        bay with field_operating_table, overhead surgical_lamp, blood_decal, crash_cart; north ward
        with 2 hospital_ward_bed pairs separated by ward_curtain, iv_stand, vital_monitor, and
        stocked pharmacy_glass_cabinet.
  - Exterior East Generator Pad & Walkable Roof (Y=7):
      field_generator (state=off), exterior west stairs to flat roof with catwalk_railing perimeter,
      hepa_air_scrubber, vent_duct, comms_antenna, and transit_case.
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from nbt_writer import StructureBuilder, THEMES, loot_marks  # noqa: E402
from room_plans import MEDICAL, lay, put, spill  # noqa: E402

GLASS = "apoc_facility:mall_storefront_glass"
SX, SY, SZ = 33, 12, 28
OUT_DIR = Path(__file__).resolve().parents[2] / "apoc-facility/src/main/resources/data/apoc_facility/structure/clinic"


def build_variant(variant: str) -> StructureBuilder:
    t = THEMES[variant]
    b = StructureBuilder(SX, SY, SZ)

    # --- 1. Terrain-blended clearing & ground apron (Y=0) -------------------------------------------------------------
    # Carve Y=1..11 above engineered yard, building, and driveway footprint while leaving jagged outer corners as void
    b.clear_air(1, 1, 1, 31, 11, 16)
    b.clear_air(2, 1, 17, 30, 11, 25)
    b.clear_air(6, 1, 26, 26, 11, 26)

    # Organic outer dirt/sand shoulder around yard (leaves corners Y=0 as structure_void)
    b.fill(3, 0, 1, 29, 0, 25, t["path_edge"])
    b.fill(5, 0, 26, 27, 0, 26, t["gravel"])
    b.fill(1, 0, 3, 2, 0, 14, t["path_main"])
    b.fill(30, 0, 3, 31, 0, 14, t["path_main"])
    # Chamfer outer ground corners back to structure_void for irregular perimeter blending
    for vx, vz in (
        (3, 1), (3, 25), (4, 25), (29, 1), (28, 25), (29, 25),
        (5, 26), (6, 26), (26, 26), (27, 26),
        (1, 3), (1, 14), (31, 3), (31, 14),
    ):
        b.set(vx, 0, vz, "minecraft:structure_void")

    # Main asphalt emergency driveway (Z=17..25, X=4..28)
    b.fill(4, 0, 17, 28, 0, 25, "apoc_facility:asphalt_road")
    b.fill(5, 0, 24, 27, 0, 24, "apoc_facility:road_line_dashed", {"facing": "east"})
    b.fill(5, 0, 19, 27, 0, 19, "apoc_facility:road_line_white", {"facing": "east"})
    for x, z in ((17, 21), (24, 22), (9, 18)):
        b.set(x, 0, z, "apoc_facility:road_cracked")
    # Recessed hazard bay striping around ambulance slot
    b.fill(7, 0, 20, 13, 0, 20, "apoc_facility:warning_block")
    b.fill(7, 0, 23, 13, 0, 23, "apoc_facility:warning_block")
    # Road lip transition at South apron
    b.fill(8, 0, 26, 24, 0, 26, t["path_main"])

    # --- 2. Clinic Foundation Plinth, Interior Floor & Exterior Walls (X=3..29, Z=2..15) ------------------------------
    b.fill(3, 0, 2, 29, 1, 15, t["wall_accent"])
    b.fill(4, 1, 3, 28, 1, 14, "apoc_facility:clinical_tile")
    b.fill(21, 1, 9, 28, 1, 14, "apoc_facility:cleanroom_floor_tile")

    # Exterior shell walls: Y=2 hospital_dado_tile, Y=3..5 clinical_tile, roof deck Y=6 wall_accent
    for y in range(2, 6):
        wall_block = "apoc_facility:hospital_dado_tile" if y == 2 else "apoc_facility:clinical_tile"
        b.fill(3, y, 2, 29, y, 2, wall_block)
        b.fill(3, y, 15, 29, y, 15, wall_block)
        b.fill(3, y, 2, 3, y, 15, wall_block)
        b.fill(29, y, 2, 29, y, 15, wall_block)
    b.fill(3, 6, 2, 29, 6, 15, t["wall_accent"])

    # Structural corner & wing divider pilasters (Y=2..6)
    for px, pz in (
        (3, 2), (12, 2), (20, 2), (29, 2),
        (3, 15), (12, 15), (20, 15), (29, 15),
    ):
        b.fill(px, 2, pz, px, 6, pz, t["wall_accent"])

    # Clinic windows (auto-connected by audit/write_nbt)
    for wx in (6, 7, 8, 13, 18, 19, 23, 24, 25, 26):
        b.fill(wx, 3, 15, wx, 4, 15, GLASS)
    for wx in (6, 7, 8, 23, 24, 25, 26):
        b.fill(wx, 3, 2, wx, 4, 2, GLASS)
    for wz in (11, 12):
        b.fill(3, 3, wz, 3, 4, wz, GLASS)
        b.fill(29, 3, wz, 29, 4, wz, GLASS)
    for wz in (4, 5, 6):
        b.fill(29, 3, wz, 29, 4, wz, GLASS)

    # --- 3. Front Porch, Quarantine Triage Canopy & Wrecked Ambulance (South Yard) ------------------------------------
    # Foundation porch (X=13..19, Z=16..17, walking height Y=2) + front steps (Z=18, X=15..16)
    b.fill(13, 0, 16, 19, 0, 17, t["wall_accent"])
    b.fill(13, 1, 16, 19, 1, 17, "apoc_facility:clinical_tile")
    for sx in (15, 16):
        b.set(sx, 1, 18, t["stairs"], {"facing": "north", "half": "bottom", "shape": "straight"})

    # Scaffolding & quarantine tarp triage canopy over entrance porch
    for sx in (13, 19):
        b.fill(sx, 2, 16, sx, 5, 16, "apoc_facility:steel_scaffolding")
        b.fill(sx, 1, 18, sx, 5, 18, "apoc_facility:steel_scaffolding")
    b.fill(13, 6, 16, 19, 6, 18, "apoc_facility:quarantine_tarp_roof", {"facing": "south"})
    b.fill(14, 5, 18, 18, 5, 18, "apoc_facility:biohazard_banner_tarp", {"facing": "south"})

    # Front facade signs & notice board (backed against solid wall columns X=14 and X=17)
    b.set(14, 4, 16, "apoc_facility:hospital_wayfinding_sign", {"facing": "south", "symbol": "biohazard"})
    b.set(17, 4, 16, "apoc_facility:hospital_wayfinding_sign", {"facing": "south", "symbol": "clinic"})
    b.set(14, 3, 16, "apoc_facility:quarantine_notice_board", {"facing": "south"})
    b.set(18, 2, 16, "apoc_facility:biohazard_bin", {"facing": "south"})
    b.set(14, 1, 19, "apoc_facility:retractable_belt_post", {"facing": "east"})
    b.set(17, 1, 19, "apoc_facility:retractable_belt_post", {"facing": "west"})
    b.set(18, 1, 20, "apoc_facility:caution_a_frame", {"facing": "south"})

    # 2x3x5 30-cell Wrecked Ambulance (nose at X=12 facing east, rear doors at X=8 facing west)
    b.place_ambulance(12, 1, 21, "east")
    b.set(12, 1, 20, "apoc_facility:retractable_belt_post", {"facing": "south"})
    b.set(6, 1, 21, "apoc_facility:wheeled_gurney", {"facing": "east"})
    b.set(5, 1, 23, "apoc_facility:body_bag", {"facing": "north"})
    # Unlocked Container #1 (obvious roadside first aid kit beside wrecked ambulance)
    b.set(7, 1, 23, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=15))
    # Dried blood trail from rear ambulance doors toward clinic front steps
    for bx, bz, amt in (
        (7, 21, "3"), (7, 22, "2"), (8, 20, "3"), (9, 20, "2"),
        (10, 20, "1"), (14, 20, "1"), (15, 20, "2"), (15, 19, "2"),
    ):
        b.set(bx, 1, bz, "apoc_facility:blood_decal", {"amount": amt})

    # East driveway triage staging
    b.set(22, 1, 20, "apoc_facility:wheeled_gurney", {"facing": "west"})
    b.set(24, 1, 19, "apoc_facility:biohazard_bin", {"facing": "south"})
    b.set(21, 1, 22, "apoc_facility:caution_a_frame", {"facing": "west"})

    # --- 4. Interior Room Partitions & Locked Pharmacy Vault (X=12..20, Y=0..6, Z=2..9) ---------------------------------
    # Lobby / Pharmacy & Wing dividers
    for y in range(2, 6):
        wb = "apoc_facility:hospital_dado_tile" if y == 2 else "apoc_facility:clinical_tile"
        b.fill(12, y, 3, 12, y, 14, wb)
        b.fill(20, y, 3, 20, y, 14, wb)
        b.fill(13, y, 9, 19, y, 9, wb)
        # West Exam / Staff Corridor partial partition (X=4..9, Z=8; open X=10..11)
        b.fill(4, y, 8, 9, y, 8, wb)
        # East Observation Ward / Trauma Bay partial partition (X=23..28, Z=8; open X=21..22)
        b.fill(23, y, 8, 28, y, 8, wb)

    # Exterior north window for unlocked pharmacy
    for wx in (15, 16, 17):
        b.fill(wx, 3, 2, wx, 4, 2, GLASS)

    # Interior & main doors (all unlocked in T1 clinic)
    # Main clinic 2x2 double entrance door (X=15..16, Z=15)
    b.clear_air(15, 2, 15, 16, 3, 15)
    b.place_double_swing_door(15, 2, 15, "north")
    # Lobby -> West Exam Room hospital door (X=12, Z=12)
    b.clear_air(12, 2, 12, 12, 3, 12)
    b.place_door(12, 2, 12, "apoc_facility:hospital_swing_door", "west", hinge="left")
    # NW Corridor -> Open Pharmacy hospital door (X=12, Z=6)
    b.clear_air(12, 2, 6, 12, 3, 6)
    b.place_door(12, 2, 6, "apoc_facility:hospital_swing_door", "west", hinge="left")
    # Lobby -> East Trauma Bay 2x2 double door (X=20, Z=11..12)
    b.clear_air(20, 2, 11, 20, 3, 12)
    b.place_double_swing_door(20, 2, 11, "east")
    # NW Staff Corridor -> North exterior service deck (X=5, Z=2)
    b.clear_air(5, 2, 2, 5, 3, 2)
    b.place_door(5, 2, 2, "apoc_facility:hospital_swing_door", "north", hinge="left")

    # Open Pharmacy dispensing window into Lobby (Z=9, X=15..17) & pharmacy interior
    b.fill(15, 2, 9, 17, 2, 9, "apoc_facility:reception_counter", {"facing": "south"})
    b.fill(15, 3, 9, 17, 3, 9, GLASS)
    b.set(16, 5, 5, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
    b.set(15, 2, 3, "apoc_facility:first_aid_kit", {"facing": "south"}, loot_marks(base=20))
    b.set(17, 2, 3, "apoc_facility:pharmacy_glass_cabinet", {"facing": "south", "condition": "stocked"}, loot_marks(base=22))
    b.set(19, 2, 6, "apoc_facility:medical_refrigerator", {"facing": "west"}, loot_marks(base=22))
    # Shelves pulled empty from the window inward; the fridge and one cabinet were left for last
    lay(b, 13, 2, 3, """
        EC.c.EE
        .......
        .,..*..
        ..EE...
        .......
        p..h..B
    """, {**MEDICAL, "E": "steel_bookshelf south condition=empty", "C": "pharmacy_glass_cabinet south condition=collapsed",
          "c": "pharmacy_glass_cabinet south condition=empty", "h": "swivel_chair south", "p": "paper_box_stack east", "B": "biohazard_bin west"})

    # --- 5. Room Interiors (Unlocked Containers #2..#6 & Environmental Props) -----------------------------------------
    # Room 1: Triage Lobby & Registration (X=13..19, Z=10..14)
    b.set(13, 2, 13, "apoc_facility:waiting_bench", {"facing": "east"})
    b.set(13, 2, 11, "apoc_facility:wheelchair", {"facing": "east"})
    b.set(14, 2, 10, "apoc_facility:biohazard_bin", {"facing": "south"})
    b.set(15, 2, 10, "apoc_facility:water_dispenser_military", {"facing": "south"})
    b.set(15, 4, 10, "apoc_facility:hospital_wayfinding_sign", {"facing": "south", "symbol": "pharmacy"})
    b.set(15, 2, 12, "apoc_facility:scattered_papers", {"facing": "north"})
    b.set(17, 2, 13, "apoc_facility:reception_counter", {"facing": "west"})
    b.set(17, 2, 14, "apoc_facility:reception_counter", {"facing": "west"})
    b.set(17, 3, 14, "apoc_facility:rugged_terminal", {"facing": "east", "state": "on"})
    b.set(18, 2, 14, "apoc_facility:folding_chair", {"facing": "west"})
    # Unlocked Container #2: medical file cabinet behind reception
    b.set(18, 2, 10, "apoc_facility:medical_file_cabinet", {"facing": "south"}, loot_marks(base=15))
    b.set(16, 5, 12, "apoc_facility:cleanroom_light_panel", {"facing": "north", "state": "on"})
    put(b, 13, 2, 14, "waiting_bench east")
    put(b, 13, 2, 10, "planter south")
    put(b, 17, 3, 13, "paper_box_stack west", floor=False)
    put(b, 19, 2, 14, "paper_box_stack west")
    put(b, 17, 2, 10, "caution_a_frame south")
    put(b, 19, 3, 13, "military_bulletin_board west", floor=False)
    # What came in at the front door went straight through to the bay
    spill(b, 2, [(16, 14, 2), (16, 13, 1), (18, 12, 2), (19, 11, 1), (21, 12, 2)])

    # Room 3A: SW Consultation & X-Ray Lab (X=4..11, Z=9..14)
    b.set(5, 2, 9, "apoc_facility:reception_counter", {"facing": "south"})
    b.set(6, 2, 9, "apoc_facility:reception_counter", {"facing": "south"})
    b.set(5, 3, 9, "apoc_facility:lab_microscope_set", {"facing": "south"})
    b.set(6, 3, 9, "apoc_facility:lab_centrifuge", {"facing": "south"})
    b.set(6, 2, 10, "apoc_facility:folding_chair", {"facing": "north"})
    b.set(4, 3, 10, "apoc_facility:xray_lightbox", {"facing": "east", "state": "on"})
    b.set(4, 2, 14, "apoc_facility:scrub_sink", {"facing": "east"})
    # Unlocked Container #3: medicine cabinet in exam room
    b.set(9, 2, 14, "apoc_facility:medicine_cabinet", {"facing": "north"}, loot_marks(base=18))
    b.set(10, 2, 14, "apoc_facility:biohazard_bin", {"facing": "north"})
    b.set(8, 5, 11, "apoc_facility:cleanroom_light_panel", {"facing": "north", "state": "on"})
    lay(b, 4, 2, 11, """
        ........
        <.|.....
        ...h....
        .pmo...P
    """, {**MEDICAL, "h": "swivel_chair south", "p": "paper_box_stack north", "m": "vital_monitor north state=off", "o": "office_desk north",
          "P": "planter north"})
    put(b, 7, 3, 14, "crt_monitor north", floor=False)
    put(b, 8, 2, 14, "steel_bookshelf north condition=empty")
    put(b, 7, 2, 9, "scattered_papers east")

    # Room 3B: NW Staff Duty & Autoclave Sterilization Corridor (X=4..11, Z=3..7)
    # Unlocked Container #4: staff steel wardrobe
    b.set(6, 2, 3, "apoc_facility:steel_wardrobe", {"facing": "south"}, loot_marks(base=18))
    b.set(8, 2, 3, "apoc_facility:autoclave_sterilizer", {"facing": "south"})
    b.set(4, 2, 4, "apoc_facility:hazmat_rack", {"facing": "east"})
    b.set(11, 4, 4, "apoc_facility:hospital_wayfinding_sign", {"facing": "west", "symbol": "pharmacy"})
    b.set(8, 5, 5, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    put(b, 5, 2, 7, "bunk2 east")
    put(b, 4, 2, 5, "hazmat_rack east")
    put(b, 7, 2, 3, "fire_extinguisher south")
    put(b, 9, 2, 3, "kitchen_sink south")
    put(b, 10, 2, 3, "kitchen_counter south")
    put(b, 11, 2, 3, "water_dispenser_military south")
    put(b, 11, 2, 7, "folding_table north")
    put(b, 6, 2, 5, "scattered_papers south")
    # Note: (8, 2, 5) left explicitly as air for other_mods spawn_marker #2

    # Room 4A: NE 2-Bed Observation Ward (X=21..28, Z=3..7)
    b.place_ward_bed(22, 2, 3, "north")
    b.set(21, 2, 3, "apoc_facility:vital_monitor", {"facing": "south", "state": "on"})
    for cy in (2, 3):
        for cz in (3, 4):
            b.set(23, cy, cz, "apoc_facility:ward_curtain", {"facing": "east"})
    b.place_ward_bed(24, 2, 3, "north")
    lay(b, 21, 2, 3, """
        ....iBws
        ........
        ,.......
        .......h
        ..pS...o
    """, {**MEDICAL, "h": "swivel_chair south", "o": "office_desk north", "p": "paper_box_stack north", "S": "medical_screen north",
          "w": "wheelchair south"})
    put(b, 28, 3, 7, "crt_monitor north", floor=False)
    # Unlocked Container #5: stocked ward pharmacy cabinet + decorative empty cabinet
    b.set(28, 2, 4, "apoc_facility:pharmacy_glass_cabinet", {"facing": "west", "condition": "stocked"},
          loot_marks(base=18))
    b.set(28, 2, 5, "apoc_facility:pharmacy_glass_cabinet", {"facing": "west", "condition": "empty"})
    b.set(24, 5, 5, "apoc_facility:cleanroom_light_panel", {"facing": "east", "state": "on"})
    # Note: (26, 2, 5) left explicitly as air for other_mods spawn_marker #1

    # Room 4B: SE Trauma / Minor Surgery Bay (X=21..28, Z=9..14)
    b.set(24, 2, 12, "apoc_facility:field_operating_table", {"facing": "west"})
    b.set(24, 5, 12, "apoc_facility:surgical_lamp", {"facing": "west", "state": "on"})
    for bx, bz, amt in ((23, 12, "2"), (23, 11, "1"), (24, 11, "1")):
        b.set(bx, 2, bz, "apoc_facility:blood_decal", {"amount": amt})
    # Unlocked Container #6: crash cart beside operating table
    b.set(26, 2, 12, "apoc_facility:crash_cart", {"facing": "west"}, loot_marks(base=18))
    b.set(28, 2, 14, "apoc_facility:biohazard_bin", {"facing": "north"})
    b.set(22, 2, 14, "apoc_facility:scrub_sink", {"facing": "north"})
    b.set(28, 3, 9, "apoc_facility:xray_lightbox", {"facing": "west", "state": "on"})
    b.set(25, 5, 10, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
    lay(b, 21, 2, 9, """
        .bb....G
        ........
        ........
        .......S
        ...i....
        ..aMpd..
    """, {**MEDICAL, "a": "autoclave_sterilizer north", "M": "vital_monitor north state=on", "p": "paper_box_stack north",
          "G": "cryo_dewar west", "S": "medical_screen west"})

    # --- 6. North Staff Landing, East Generator Pad & West Exterior Roof Stairs ---------------------------------------
    # North staff exit landing (X=4..6, Z=1, Y=1) stepping east down onto ground at (7, 1, 1) -> (8, 1, 1)
    b.fill(4, 0, 1, 7, 0, 1, t["wall_accent"])
    b.fill(4, 1, 1, 6, 1, 1, t["wall_accent"])
    b.set(7, 1, 1, t["stairs"], {"facing": "west", "half": "bottom", "shape": "straight"})
    b.fill(8, 0, 1, 31, 0, 1, t["path_main"])

    # East utility pad: field_generator (state=off) + fuel supplies
    b.fill(30, 0, 7, 31, 0, 13, t["wall_accent"])
    b.set(30, 1, 10, "apoc_facility:field_generator", {"facing": "east", "state": "off"})
    b.set(30, 1, 8, "apoc_facility:fuel_jerrycan", {"facing": "east"})
    b.set(30, 1, 12, "apoc_facility:oil_drum", {"facing": "east"})
    b.assert_generator_clearance(30, 1, 10, "east")

    # West exterior staircase climbing from (2, 1, 12) Northward to roof landing (2, 6, 6) -> (3, 6, 6)
    b.fill(2, 0, 6, 2, 0, 14, t["wall_accent"])
    b.fill(2, 1, 6, 2, 6, 6, t["wall_accent"])
    for step in range(6):
        sy = 1 + step
        sz = 12 - step
        if sy > 1:
            b.fill(2, 1, sz, 2, sy - 1, sz, t["wall_accent"])
        b.set(2, sy, sz, t["stairs"], {"facing": "north", "half": "bottom", "shape": "straight"})

    # --- 7. Flat Roof Deck (Y=7): Perimeter Railings, HVAC Equipment & Unlocked Container #7 --------------------------
    b.add_roof_railing(3, 7, 2, 29, 15, t["wall_accent"], skip_cells={(3, 6)})
    b.set(21, 7, 5, "apoc_facility:hepa_air_scrubber", {"facing": "south", "state": "on"})
    b.set(21, 7, 4, "apoc_facility:vent_duct", {"facing": "north"})
    b.set(21, 7, 3, "apoc_facility:vent_duct", {"facing": "north"})
    b.set(26, 7, 4, "apoc_facility:comms_antenna", {"facing": "south"})
    # Unlocked Container #7: rooftop transit case
    b.set(24, 7, 5, "apoc_facility:transit_case", {"facing": "south"}, loot_marks(base=18))

    # --- 8. Audit & Verify --------------------------------------------------------------------------------------------
    b.audit(
        locked_seeds=[],
        entrance_seed=(15, 1, 22),
        unlocked_targets=[
            (15, 2, 13),   # Triage lobby interior
            (8, 2, 11),    # SW exam & X-ray lab
            (10, 2, 10), (26, 2, 10), (9, 2, 6),  # Where a nest may sit (nest_marker, clinic_nest)
            (8, 2, 5),     # NW staff corridor (spawn_marker #2)
            (16, 2, 5),    # Unlocked pharmacy interior
            (26, 2, 5),    # NE observation ward (spawn_marker #1)
            (24, 2, 10),   # SE trauma surgery bay
            (31, 1, 10),   # Outside East generator pad
            (5, 2, 1),     # Outside North staff exit landing
            (23, 7, 6),    # Flat roof deck by HEPA scrubber & transit case
        ],
        allow_weapons=False,
    )
    return b


def main() -> None:
    for variant in ("woodland", "desert"):
        builder = build_variant(variant)
        builder.write_nbt(OUT_DIR / f"{variant}.nbt")
    print("Roadside clinic woodland & desert variants audited and written.")


if __name__ == "__main__":
    main()
