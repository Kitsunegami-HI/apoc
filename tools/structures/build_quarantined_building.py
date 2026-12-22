"""Generate woodland and desert variants of the Quarantined Building (quarantined_building, T3, 1 rare key room).

Layout (36x19x34, <= 48x48x48, Y=0 ground-flush, 3-layer encased architecture):
  - Outer Galvanized Steel Scaffolding Cage (X=6/29, Z=4/25, Y=1..13) with catwalk ties;
  - Middle Yellow Quarantine Tarp Shroud (X=7/28, Z=5/24, Y=1..12) + biohazard_banner_tarp bands
    & quarantine_tarp_roof overhang;
  - South Decontamination Tunnel Entrance (X=15..20, Z=24..31, walk Y=2): quarantine_strip_curtain
    airlock ends, dual decon_shower_frame spray arches, external negative-pressure hepa_air_scrubbers
    with vent_duct feeds, field_generator (state=off), floodlights, wheeled_gurney, body_bags, blood_decal.
  - 1F Converted Neighbourhood Triage & Sampling (walk Y=2..5): lobby & reception, rapid biosafety
    sampling lab (biosafety_cabinet, lab_microscope_set, lab_centrifuge, scrub_sink), triage ward
    (hospital_ward_bed x2, crash_cart, medicine_cabinet), and wide interior stairwell up to 2F.
  - 2F Evacuated Quarantine Apartments & Rare Isolation Vault (walk Y=8..11):
      * 1 rare 6-sided 2-layer vault (X=9..16, Y=6..12, Z=7..13) with armory_grate_door (military_storage,
        70% converted to plain wooden door by plain_doors processor), bio_specimen_tank, and 2 containers.
      * Open quarantine ward & hazmat prep rooms with folding_surgery_bed fallback (military_hospital_bed),
        hazmat_rack, autoclave_sterilizer, tall_locker, steel_wardrobe, ration_box, pharmacy_glass_cabinet.
  - Roof Deck (walk Y=13): perimeter catwalk_railing, rooftop HVAC, comms_antenna, transit_case.
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from nbt_writer import StructureBuilder, THEMES, loot_marks  # noqa: E402

SX, SY, SZ = 36, 19, 34
OUT_DIR = Path(__file__).resolve().parents[2] / "apoc-facility/src/main/resources/data/apoc_facility/structure/quarantined_building"


def build_variant(variant: str) -> StructureBuilder:
    t = THEMES[variant]
    b = StructureBuilder(SX, SY, SZ)

    # --- 1. Terrain-blended yard clearing & ground apron (Y=0) ---------------------------------------------------------
    b.clear_air(2, 1, 2, 33, 18, 32)
    for z in range(2, 32):
        for x in range(2, 33):
            ax = abs(x - 17.5) / 16.0
            az = abs(z - 17.0) / 15.0
            if ax + az <= 1.84:
                tile = t["gravel"] if (x + z) % 6 == 0 else (t["path_edge"] if ax > 0.84 or az > 0.84 else t["path_main"])
                b.set(x, 0, z, tile)
    b.fill(15, 0, 24, 20, 0, 32, "minecraft:gray_concrete")
    b.fill(16, 0, 33, 19, 0, 33, t["path_main"])
    b.clear_air(15, 1, 33, 20, 6, 33)

    # --- 2. Inner 2-Story Building Shell (X=8..27, Z=6..23; 1F walk=2, 2F walk=8, Roof walk=13) ----------------------
    b.fill(8, 0, 6, 27, 1, 23, t["wall_accent"])
    b.fill(9, 1, 7, 26, 1, 22, "apoc_facility:clinical_tile")
    b.fill(9, 1, 13, 13, 1, 22, "apoc_facility:cleanroom_floor_tile")

    # 1F walls (Y=2..5)
    for y in range(2, 6):
        wb = "apoc_facility:hospital_dado_tile" if y == 2 else "apoc_facility:clinical_tile"
        b.fill(8, y, 6, 27, y, 6, wb)
        b.fill(8, y, 23, 27, y, 23, wb)
        b.fill(8, y, 6, 8, y, 23, wb)
        b.fill(27, y, 6, 27, y, 23, wb)

    # 2F floor deck (Y=6..7 flush with 2F vault bottom Y=6..7)
    b.fill(8, 6, 6, 27, 7, 23, t["wall_accent"])
    b.fill(9, 7, 7, 26, 7, 22, "apoc_facility:clinical_tile")

    # 2F walls (Y=8..11) & Roof slab (Y=12)
    for y in range(8, 12):
        wb = "apoc_facility:hospital_dado_tile" if y == 8 else "apoc_facility:clinical_tile"
        b.fill(8, y, 6, 27, y, 6, wb)
        b.fill(8, y, 23, 27, y, 23, wb)
        b.fill(8, y, 6, 8, y, 23, wb)
        b.fill(27, y, 6, 27, y, 23, wb)
    b.fill(8, 12, 6, 27, 12, 23, t["wall_accent"])

    # Corner structural columns (Y=2..12)
    for px, pz in ((8, 6), (27, 6), (8, 23), (27, 23)):
        b.fill(px, 2, pz, px, 12, pz, t["wall_accent"])

    # Inner building glass windows (behind outer yellow tarp shroud)
    for wx in (11, 12, 23, 24):
        b.fill(wx, 3, 23, wx, 4, 23, "minecraft:glass_pane")
        b.fill(wx, 9, 23, wx, 10, 23, "minecraft:glass_pane")
        b.fill(wx, 3, 6, wx, 4, 6, "minecraft:glass_pane")
        b.fill(wx, 9, 6, wx, 10, 6, "minecraft:glass_pane")
    for wz in (16, 17, 19, 20):
        b.fill(8, 3, wz, 8, 4, wz, "minecraft:glass_pane")
        b.fill(27, 3, wz, 27, 4, wz, "minecraft:glass_pane")
        b.fill(8, 9, wz, 8, 10, wz, "minecraft:glass_pane")
        b.fill(27, 9, wz, 27, 10, wz, "minecraft:glass_pane")

    # --- 3. Yellow Containment Tarp Shroud (X=7/28, Z=5/24) & Steel Scaffolding Cage (X=6/29, Z=4/25) ----------------
    # Tarp walls covering all 4 building faces (Y=1..12)
    for x in range(7, 29):
        b.fill(x, 1, 5, x, 12, 5, "apoc_facility:quarantine_tarp", {"facing": "north", "open": "false"})
        b.fill(x, 1, 24, x, 12, 24, "apoc_facility:quarantine_tarp", {"facing": "south", "open": "false"})
    for z in range(6, 24):
        b.fill(7, 1, z, 7, 12, z, "apoc_facility:quarantine_tarp", {"facing": "west", "open": "false"})
        b.fill(28, 1, z, 28, 12, z, "apoc_facility:quarantine_tarp", {"facing": "east", "open": "false"})

    # Biohazard banner bands on 2F facades
    for bx in (10, 11, 12, 23, 24, 25):
        b.set(bx, 9, 24, "apoc_facility:biohazard_banner_tarp", {"facing": "south"})
        b.set(bx, 9, 5, "apoc_facility:biohazard_banner_tarp", {"facing": "north"})
    for bz in (9, 10, 19, 20):
        b.set(7, 9, bz, "apoc_facility:biohazard_banner_tarp", {"facing": "west"})
        b.set(28, 9, bz, "apoc_facility:biohazard_banner_tarp", {"facing": "east"})

    # Outer galvanized steel scaffolding towers + catwalk rings (Y=1..13)
    for sx in (6, 10, 14, 21, 25, 29):
        b.fill(sx, 1, 4, sx, 13, 4, "apoc_facility:steel_scaffolding")
        if sx not in (14, 21):
            b.fill(sx, 1, 25, sx, 13, 25, "apoc_facility:steel_scaffolding")
    for sz in (8, 13, 17, 21):
        b.fill(6, 1, sz, 6, 13, sz, "apoc_facility:steel_scaffolding")
        b.fill(29, 1, sz, 29, 13, sz, "apoc_facility:steel_scaffolding")
    # Horizontal scaffolding work platforms at Y=7 and Y=12 on West/East faces
    for wy in (7, 12):
        b.fill(6, wy, 4, 6, wy, 25, "apoc_facility:steel_scaffolding")
        b.fill(29, wy, 4, 29, wy, 25, "apoc_facility:steel_scaffolding")
        b.fill(6, wy, 4, 29, wy, 4, "apoc_facility:steel_scaffolding")

    # --- 4. South Decontamination Tunnel & Negative-Pressure Exterior Yard (Z=24..31) ---------------------------------
    b.fill(15, 0, 24, 20, 0, 30, t["wall_accent"])
    b.fill(16, 1, 24, 19, 1, 30, "apoc_facility:cleanroom_floor_tile")
    for step_x in (17, 18):
        b.set(step_x, 1, 31, t["stairs"], {"facing": "north", "half": "bottom", "shape": "straight"})

    # Tunnel enclosure & strip curtains / spray arches (pierces Z=24 tarp into 1F X=17..18)
    b.clear_air(16, 2, 24, 19, 4, 30)
    b.clear_air(17, 2, 23, 18, 3, 23)
    b.place_double_swing_door(17, 2, 23, "north")

    for tx in (15, 20):
        for tz in (25, 28, 30):
            b.fill(tx, 1, tz, tx, 4, tz, "apoc_facility:steel_scaffolding")
        for tz in (26, 27, 29):
            b.fill(tx, 2, tz, tx, 4, tz, "apoc_facility:quarantine_tarp",
                   {"facing": "west" if tx == 15 else "east", "open": "false"})
    b.fill(15, 5, 24, 20, 5, 30, "apoc_facility:quarantine_tarp_roof", {"facing": "south"})
    b.fill(16, 4, 30, 19, 4, 30, "apoc_facility:biohazard_banner_tarp", {"facing": "south"})
    for cz in (25, 30):
        b.fill(17, 2, cz, 18, 3, cz, "apoc_facility:quarantine_strip_curtain", {"facing": "south"})
    for dz in (26, 28):
        b.fill(17, 2, dz, 18, 2, dz, "apoc_facility:decon_shower_frame", {"facing": "south"})

    # Sturdy entry piers with wayfinding & notice board
    b.fill(14, 1, 30, 14, 4, 30, t["wall_accent"])
    b.fill(21, 1, 30, 21, 4, 30, t["wall_accent"])
    b.set(14, 3, 31, "apoc_facility:quarantine_notice_board", {"facing": "south"})
    b.set(21, 3, 31, "apoc_facility:hospital_wayfinding_sign", {"facing": "south", "symbol": "biohazard"})
    b.set(16, 1, 31, "apoc_facility:retractable_belt_post", {"facing": "east"})
    b.set(19, 1, 31, "apoc_facility:retractable_belt_post", {"facing": "west"})
    b.set(15, 1, 32, "apoc_facility:caution_a_frame", {"facing": "south"})

    # Dual exterior HEPA air scrubbers hooked into the yellow tarp via vent_duct
    b.set(13, 1, 27, "apoc_facility:hepa_air_scrubber", {"facing": "west", "state": "on"})
    b.set(14, 1, 27, "apoc_facility:vent_duct", {"facing": "east"})
    b.set(22, 1, 27, "apoc_facility:hepa_air_scrubber", {"facing": "east", "state": "on"})
    b.set(21, 1, 27, "apoc_facility:vent_duct", {"facing": "west"})

    # Exterior generator pad, floodlights, casualties & Unlocked Container #1
    b.fill(2, 0, 10, 4, 0, 14, t["wall_accent"])
    b.set(3, 1, 12, "apoc_facility:field_generator", {"facing": "west", "state": "off"})
    b.set(3, 1, 10, "apoc_facility:fuel_jerrycan", {"facing": "west"})
    b.assert_generator_clearance(3, 1, 12, "west")
    b.set(10, 1, 28, "apoc_facility:floodlight", {"facing": "north", "state": "on"})
    b.set(26, 1, 28, "apoc_facility:floodlight", {"facing": "north", "state": "on"})
    b.set(23, 1, 29, "apoc_facility:wheeled_gurney", {"facing": "west"})
    b.set(25, 1, 29, "apoc_facility:body_bag", {"facing": "north"})
    b.set(26, 1, 29, "apoc_facility:body_bag", {"facing": "north"})
    b.set(24, 1, 27, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=15))  # Unlocked #1
    b.set(24, 1, 28, "apoc_facility:blood_decal", {"amount": "2"})
    b.set(25, 1, 28, "apoc_facility:blood_decal", {"amount": "3"})

    # --- 5. 1F Interior (walk Y=2..5): Lobby, Rapid Lab, Triage Ward & Stairwell to 2F ------------------------------
    for y in range(2, 6):
        wb = "apoc_facility:hospital_dado_tile" if y == 2 else "apoc_facility:clinical_tile"
        b.fill(14, y, 13, 14, y, 22, wb)
        b.fill(21, y, 13, 21, y, 22, wb)
        b.fill(9, y, 13, 18, y, 13, wb)
    b.clear_air(14, 2, 16, 14, 3, 16)
    b.place_door(14, 2, 16, "apoc_facility:hospital_swing_door", "west", hinge="left")
    b.clear_air(21, 2, 16, 21, 3, 16)
    b.place_door(21, 2, 16, "apoc_facility:hospital_swing_door", "east", hinge="left")

    # 1F Reception Lobby (X=15..20, Z=14..22)
    b.set(19, 2, 18, "apoc_facility:reception_counter", {"facing": "west"})
    b.set(19, 2, 19, "apoc_facility:reception_counter", {"facing": "west"})
    b.set(19, 3, 18, "apoc_facility:rugged_terminal", {"facing": "east", "state": "on"})
    b.set(20, 2, 18, "apoc_facility:folding_chair", {"facing": "west"})
    b.set(15, 2, 20, "apoc_facility:waiting_bench", {"facing": "east"})
    b.set(15, 2, 18, "apoc_facility:wheelchair", {"facing": "east"})
    b.set(20, 2, 14, "apoc_facility:medical_file_cabinet", {"facing": "south"}, loot_marks(base=16))  # Unlocked #2
    b.set(17, 5, 18, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})

    # 1F West Rapid Sampling Lab (X=9..13, Z=14..22)
    b.set(9, 2, 14, "apoc_facility:biosafety_cabinet", {"facing": "south", "state": "on"})
    b.set(10, 2, 14, "apoc_facility:reception_counter", {"facing": "south"})
    b.set(11, 2, 14, "apoc_facility:reception_counter", {"facing": "south"})
    b.set(10, 3, 14, "apoc_facility:lab_microscope_set", {"facing": "south"})
    b.set(11, 3, 14, "apoc_facility:lab_centrifuge", {"facing": "south"})
    b.set(11, 2, 15, "apoc_facility:folding_chair", {"facing": "north"})
    b.set(9, 2, 22, "apoc_facility:scrub_sink", {"facing": "north"})
    b.set(13, 2, 22, "apoc_facility:pharmacy_glass_cabinet", {"facing": "north", "condition": "stocked"},
          loot_marks(base=18))                                                                        # Unlocked #3
    b.set(11, 5, 18, "apoc_facility:cleanroom_light_panel", {"facing": "north", "state": "on"})

    # 1F East Triage Ward (X=22..26, Z=14..22)
    b.place_ward_bed(26, 2, 22, "south")
    b.place_ward_bed(26, 2, 19, "south")
    b.set(24, 2, 20, "apoc_facility:ward_curtain", {"facing": "north"})
    b.set(24, 3, 20, "apoc_facility:ward_curtain", {"facing": "north"})
    b.set(25, 2, 18, "apoc_facility:iv_stand", {"facing": "west"})
    b.set(22, 2, 22, "apoc_facility:crash_cart", {"facing": "north"}, loot_marks(base=18))           # Unlocked #4
    b.set(26, 2, 14, "apoc_facility:medicine_cabinet", {"facing": "west"}, loot_marks(base=18))       # Unlocked #5
    b.set(24, 5, 18, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
    b.set(23, 2, 16, "apoc_facility:blood_decal", {"amount": "2"})
    # Spawn marker #1 left as air at (24, 2, 15)

    # Interior stairwell 1F -> 2F (X=20..25, Z=10; climbs West from (25,2,10) to (20,7,10) -> landing (19,7,10))
    b.clear_air(20, 2, 10, 25, 11, 10)
    b.clear_air(19, 2, 8, 19, 5, 11)
    b.clear_air(18, 8, 9, 19, 11, 11)
    for s in range(6):
        sx = 25 - s
        sy = 2 + s
        if sy > 2:
            b.fill(sx, 2, 10, sx, sy - 1, 10, t["wall_accent"])
        b.set(sx, sy, 10, t["stairs"], {"facing": "west", "half": "bottom", "shape": "straight"})
    b.set(16, 5, 9, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})

    # --- 6. 2F Interior (walk Y=8..11): Rare Locked Isolation Room & Open Containment Apartments --------------------
    # 1 rare 6-sided 2-layer vault (X=9..16, Y=6..12, Z=7..13; interior X=11..14, Y=8..10, Z=9..11)
    # 70% converted to ordinary room with spruce/acacia door by plain_doors processor!
    b.build_locked_vault(9, 6, 7, 16, 12, 13)
    b.set(12, 9, 13, "apoc_facility:reinforced_viewport", {"facing": "south"})
    b.set(12, 9, 12, "apoc_facility:reinforced_viewport", {"facing": "south"})
    b.clear_air(16, 8, 10, 16, 9, 10)
    b.set(15, 8, 9, "apoc_facility:reinforced_door_frame")
    b.set(15, 9, 9, "apoc_facility:reinforced_door_frame")
    b.set(15, 8, 11, "apoc_facility:reinforced_door_frame")
    b.set(15, 9, 11, "apoc_facility:reinforced_door_frame")
    b.set(15, 10, 10, "apoc_facility:reinforced_door_frame")
    b.place_door(15, 8, 10, "apoc_facility:armory_grate_door", "east", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    b.set(14, 9, 9, "apoc_facility:emergency_exit_button", {"facing": "west", "powered": "false"})
    b.set(12, 10, 10, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
    b.place_specimen_tank(11, 8, 11, "east", state="on")
    b.set(11, 8, 9, "apoc_facility:medical_refrigerator", {"facing": "south"},
          loot_marks(base=26))                                 # Locked #1
    b.set(13, 8, 11, "apoc_facility:transit_case", {"facing": "north"},
          loot_marks(base=26))                                 # Locked #2

    # 2F dividers
    for y in range(8, 12):
        wb = "apoc_facility:hospital_dado_tile" if y == 8 else "apoc_facility:clinical_tile"
        b.fill(17, y, 14, 17, y, 22, wb)
        b.fill(9, y, 15, 14, y, 15, wb)
    b.clear_air(17, 8, 17, 17, 9, 17)
    b.place_door(17, 8, 17, "apoc_facility:hospital_swing_door", "west", hinge="left")

    # 2F SW Apartment / Field Operating Suite (X=9..16, Z=16..22)
    b.place_military_bed(11, 8, 22, "south")  # Fallback swapped to apoc_medical:folding_surgery_bed via other_mods
    b.set(10, 8, 22, "apoc_facility:vital_monitor", {"facing": "north", "state": "on"})
    b.set(12, 8, 22, "apoc_facility:iv_stand", {"facing": "north"})
    b.place_tall_locker(9, 8, 16, "east", loot_marks(base=20))                                        # Unlocked #6
    b.set(9, 8, 18, "apoc_facility:steel_wardrobe", {"facing": "east"}, loot_marks(base=18))          # Unlocked #7
    b.set(16, 8, 22, "apoc_facility:ration_box", {"facing": "north"}, loot_marks(base=15))            # Unlocked #8
    b.set(13, 11, 19, "apoc_facility:cleanroom_light_panel", {"facing": "north", "state": "on"})
    # Spawn marker #2 left as air at (13, 8, 17)

    # 2F SE Hazmat & Sterilization Wing (X=18..26, Z=14..22)
    b.set(26, 8, 16, "apoc_facility:hazmat_rack", {"facing": "west"})
    b.set(26, 8, 19, "apoc_facility:autoclave_sterilizer", {"facing": "west"})
    b.set(26, 8, 20, "apoc_facility:bio_incubator", {"facing": "west", "state": "on"})
    b.set(25, 9, 22, "apoc_facility:xray_lightbox", {"facing": "north", "state": "on"})
    b.set(19, 8, 22, "apoc_facility:pharmacy_glass_cabinet", {"facing": "north", "condition": "stocked"},
          loot_marks(base=20))                                                                        # Unlocked #9
    b.set(21, 8, 22, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=18))         # Unlocked #10
    b.set(22, 11, 18, "apoc_facility:cleanroom_light_panel", {"facing": "west", "state": "on"})
    # Spawn marker #3 left as air at (23, 8, 18)

    # Interior stairwell 2F -> Roof (X=21..25, Z=12; climbs West from (25,8,12) to (21,12,12) -> landing (20,12,12))
    b.clear_air(21, 8, 12, 25, 16, 12)
    b.clear_air(20, 8, 12, 20, 11, 12)
    b.clear_air(20, 13, 12, 20, 16, 12)
    for s in range(5):
        sx = 25 - s
        sy = 8 + s
        if sy > 8:
            b.fill(sx, 8, 12, sx, sy - 1, 12, t["wall_accent"])
        b.set(sx, sy, 12, t["stairs"], {"facing": "west", "half": "bottom", "shape": "straight"})

    # --- 7. Penthouse Roof Deck (walk Y=13) ---------------------------------------------------------------------------
    b.add_roof_railing(8, 13, 6, 27, 23, t["wall_accent"])
    # Guard railings around 2F->Roof stair hatch (X=21..25, Z=12), open at West exit X=20
    for rx in range(21, 26):
        b.set(rx, 13, 11, "apoc_facility:catwalk_railing", {"facing": "north"})
        b.set(rx, 13, 13, "apoc_facility:catwalk_railing", {"facing": "south"})
    b.set(26, 13, 12, "apoc_facility:catwalk_railing", {"facing": "east"})

    b.set(18, 13, 9, "apoc_facility:hepa_air_scrubber", {"facing": "south", "state": "on"})
    b.set(19, 13, 9, "apoc_facility:vent_duct", {"facing": "east"})
    b.set(24, 13, 8, "apoc_facility:comms_antenna", {"facing": "south"})
    b.set(12, 13, 17, "apoc_facility:transit_case", {"facing": "south"}, loot_marks(base=22))         # Unlocked #11

    # --- 8. Audit & Verify --------------------------------------------------------------------------------------------
    b.audit(
        locked_seeds=[(12, 8, 10)],
        entrance_seed=(17, 1, 32),
        unlocked_targets=[
            (17, 2, 27),   # Inside decon shower tunnel
            (17, 2, 18),   # 1F lobby
            (11, 2, 11), (25, 2, 8), (25, 8, 8), (15, 8, 20),  # Where a nest may sit (nest_marker, quarantined_building_nest)
            (11, 2, 17),   # 1F rapid sampling lab
            (24, 2, 15),   # 1F triage ward (spawn_marker #1)
            (17, 8, 10),   # 2F outside rare isolation vault door
            (13, 8, 17),   # 2F SW apartment by surgery bed fallback (spawn_marker #2)
            (23, 8, 18),   # 2F SE hazmat wing (spawn_marker #3)
            (2, 1, 12),    # Outside West generator
            (15, 13, 18),  # Flat roof deck by transit case
        ],
        allow_weapons=False,
    )
    return b


def main() -> None:
    for variant in ("woodland", "desert"):
        builder = build_variant(variant)
        builder.write_nbt(OUT_DIR / f"{variant}.nbt")
    print("Quarantined building woodland & desert variants audited and written.")


if __name__ == "__main__":
    main()
