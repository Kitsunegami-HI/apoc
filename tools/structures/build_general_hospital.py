"""Generate woodland and desert variants of the General Hospital (general_hospital, T4 flagship, 4-tile Jigsaw).

Global Bounds: 64 x 28 x 64 (X=0..63, Y=-6..21, Z=0..63), sliced into 4 tiles 32x28x32 (<= 48^3):
  - Start tile tile_0_0_1 (SW, sunk_pool_element, ground_level=6)
  - B1 (walk Y=-4): Underground Morgue, Autopsy, Central Sterilization, Vault #1 (ARMORY key)
  - 1F (walk Y=2):  South Forecourt w/ 2x 30-cell ambulances, Grand Atrium, Radiology, ER Trauma,
                    Outpatient Clinic, Vault #2 (STORAGE key)
  - 2F (walk Y=8):  Inpatient Wards, Sterile Operating Theater w/ 2x apoc_medical:surgery_bed,
                    Vault #3 (Yellow Keycard: military_hospital)
  - 3F (walk Y=14): ICU, Pathology Lab, Director Office, Vault #4 (Blue Keycard: modern_base)
  - Roof (walk Y=19): Medevac 'H' Helipad, HVAC HEPA Scrubber bank, Searchlights, Transit Cases
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, export_jigsaw_tiles  # noqa: E402
from nbt_writer import THEMES, loot_marks  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/general_hospital"
POOL_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/general_hospital"
PROCESSOR_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/general_hospital"

ACTIVE_TILES = [(0, 0, 1), (1, 0, 1), (0, 0, 0), (1, 0, 0)]
SPAWN_MARKERS = [
    (12, -4, 15),   # B1 Morgue
    (14, 2, 37),    # 1F West Radiology
    (44, 2, 37),    # 1F East ER Trauma
    (52, 2, 16),    # 1F NE Outpatient Clinic
    (22, 8, 38),    # 2F West Ward
    (19, 8, 12),    # 2F North Ward
    (52, 8, 38),    # 2F SE Surgical Corridor
    (50, 14, 20),   # 3F NE Pathology
]
# Where an infected building's nest may sit, one of these at a time or none (raid's occupation, even odds of none):
NEST_MARKERS = [
    (10, -4, 10, {"when": {"apoc_facility:general_hospital_nest": "morgue"}}),  # B1 Morgue
    (44, 2, 40, {"when": {"apoc_facility:general_hospital_nest": "trauma"}}),  # 1F East ER Trauma
    (14, 8, 40, {"when": {"apoc_facility:general_hospital_nest": "ward"}}),  # 2F West Ward
    (54, 14, 23, {"when": {"apoc_facility:general_hospital_nest": "pathology"}}),  # 3F NE Pathology
]
SURGERY_BEDS = [
    (44, 8, 36, "south", "apoc_medical:surgery_bed"),
    (48, 8, 36, "south", "apoc_medical:surgery_bed"),
]


def _tile_bounds(tx: int, _ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    return tx * 32, -6, tz * 32, 32, 28, 32


def _tile_of(x: int, _y: int, z: int) -> tuple[int, int, int]:
    return x // 32, 0, z // 32


def _add_stair_flight(w: VoxelWorld, x: int, z_start: int, y_start: int, steps: int,
                      direction: str, stair_block: str, support_block: str, head_clear_top: int) -> None:
    """Build a straight 1-wide stair climbing along north (-Z) or south (+Z) with solid support underneath."""
    dz = -1 if direction == "north" else 1
    for s in range(steps):
        sz = z_start + s * dz
        sy = y_start + s
        w.clear_air(x, y_start, sz, x, head_clear_top, sz)
        if sy > y_start:
            w.fill(x, y_start, sz, x, sy - 1, sz, support_block)
        w.set(x, sy, sz, stair_block, {"facing": direction, "half": "bottom", "shape": "straight"})


def build_variant(variant: str) -> tuple[VoxelWorld, tuple[int, int]]:
    t = THEMES[variant]
    w = VoxelWorld(0, 63, -6, 21, 0, 63)

    # --- 1. Terrain-blended Site Yard & ER Forecourt (Y=0 ground flush, Y=-1..-6 earth) ----------------------------
    w.clear_air(1, 1, 1, 62, 21, 62)
    for z in range(2, 62):
        for x in range(2, 62):
            ax = abs(x - 31.5) / 30.0
            az = abs(z - 31.5) / 30.0
            if ax + az <= 1.88:
                tile = t["gravel"] if (x + z) % 7 == 0 else (t["path_edge"] if ax > 0.88 or az > 0.88 else t["path_main"])
                w.set(x, 0, z, tile)
                w.fill(x, -6, z, x, -1, z, t["ground_native"] if variant == "desert" else "minecraft:dirt")
    # South asphalt ER forecourt (Z=44..61, X=5..58) + driveway entrance (X=22..41, Z=62)
    w.fill(5, 0, 44, 58, 0, 60, "minecraft:gray_concrete")
    w.fill(7, 0, 48, 56, 0, 48, "minecraft:black_concrete")
    w.fill(7, 0, 56, 56, 0, 56, "minecraft:black_concrete")
    w.fill(22, 0, 61, 41, 0, 62, t["path_main"])

    # --- 2. Hospital Superstructure (X=6..57, Z=6..43; B1=-6..-1, 1F=0..5, 2F=6..11, 3F=12..17, Roof=18..21) ---
    for floor_base, walk_y, ceil_top in ((0, 2, 5), (6, 8, 11), (12, 14, 17)):
        w.fill(6, floor_base, 6, 57, floor_base + 1, 43, t["wall_accent"])
        w.fill(7, floor_base + 1, 7, 56, floor_base + 1, 42, "apoc_facility:clinical_tile")
        w.clear_air(7, walk_y, 7, 56, ceil_top, 42)
        for y in range(walk_y, ceil_top + 1):
            wb = "apoc_facility:hospital_dado_tile" if y == walk_y else "apoc_facility:clinical_tile"
            w.fill(6, y, 6, 57, y, 6, wb)
            w.fill(6, y, 43, 57, y, 43, wb)
            w.fill(6, y, 6, 6, y, 43, wb)
            w.fill(57, y, 6, 57, y, 43, wb)
    w.fill(6, 18, 6, 57, 18, 43, t["wall_accent"])

    # Exterior structural pilasters & glazed windows
    for px in (6, 17, 26, 31, 36, 46, 57):
        for pz in (6, 43):
            w.fill(px, 0, pz, px, 18, pz, t["wall_accent"])
    for pz in (15, 25, 34):
        for px in (6, 57):
            w.fill(px, 0, pz, px, 18, pz, t["wall_accent"])

    for walk_y in (2, 8, 14):
        for wx in (10, 11, 12, 20, 21, 39, 40, 50, 51, 52):
            w.fill(wx, walk_y + 1, 43, wx, walk_y + 2, 43, "minecraft:glass_pane")
            w.fill(wx, walk_y + 1, 6, wx, walk_y + 2, 6, "minecraft:glass_pane")
        for wz in (10, 11, 19, 20, 37, 38):
            w.fill(6, walk_y + 1, wz, 6, walk_y + 2, wz, "minecraft:glass_pane")
            w.fill(57, walk_y + 1, wz, 57, walk_y + 2, wz, "minecraft:glass_pane")

    # Main Entrance Porch, Canopy, Forecourt Ambulances & Power Pad
    w.fill(25, 0, 44, 31, 0, 44, t["wall_accent"])
    w.fill(25, 1, 44, 31, 1, 44, "apoc_facility:clinical_tile")
    for sx in range(27, 31):
        w.set(sx, 1, 45, t["stairs"], {"facing": "north", "half": "bottom", "shape": "straight"})
    for px in (25, 31):
        w.fill(px, 2, 44, px, 5, 44, "apoc_facility:steel_scaffolding")
        w.fill(px, 1, 47, px, 5, 47, "apoc_facility:steel_scaffolding")
    w.fill(25, 6, 44, 31, 6, 47, "apoc_facility:quarantine_tarp_roof", {"facing": "south"})
    w.fill(27, 5, 47, 30, 5, 47, "apoc_facility:biohazard_banner_tarp", {"facing": "south"})
    w.clear_air(28, 2, 43, 29, 3, 43)
    w.place_double_swing_door(28, 2, 43, "north")
    w.set(27, 4, 44, "apoc_facility:hospital_wayfinding_sign", {"facing": "south", "symbol": "clinic"})
    w.set(30, 4, 44, "apoc_facility:quarantine_notice_board", {"facing": "south"})

    # Dual 30-cell Wrecked Ambulances (strictly in tile_0_0_1 and tile_1_0_1)
    w.place_ambulance(12, 1, 52, "east")
    w.set(6, 1, 52, "apoc_facility:wheeled_gurney", {"facing": "east"})
    w.set(6, 1, 54, "apoc_facility:body_bag", {"facing": "north"})
    w.set(7, 1, 54, "apoc_facility:body_bag", {"facing": "north"})
    w.set(7, 1, 52, "apoc_facility:blood_decal", {"amount": "3"})
    w.set(7, 1, 53, "apoc_facility:blood_decal", {"amount": "2"})
    w.set(14, 1, 54, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=14))       # Unlocked #1

    w.place_ambulance(49, 1, 52, "east")
    w.set(43, 1, 52, "apoc_facility:wheeled_gurney", {"facing": "east"})
    w.set(51, 1, 52, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=15))         # Unlocked #2
    w.set(41, 1, 54, "apoc_facility:caution_a_frame", {"facing": "south"})
    w.set(35, 1, 47, "apoc_facility:retractable_belt_post", {"facing": "west"})
    w.set(22, 1, 47, "apoc_facility:retractable_belt_post", {"facing": "east"})

    # SW Emergency Power Station (X=5..10, Z=46..50, tile_0_0_1)
    w.fill(5, 0, 46, 10, 0, 50, t["wall_accent"])
    w.set(6, 1, 47, "apoc_facility:field_generator", {"facing": "south", "state": "off"})
    w.set(8, 1, 47, "apoc_facility:trailer_generator", {"facing": "south", "state": "off"})
    w.set(5, 1, 47, "apoc_facility:fuel_jerrycan", {"facing": "south"})
    w.set(10, 1, 47, "apoc_facility:oil_drum", {"facing": "west"})
    w.set(9, 1, 49, "apoc_facility:equipment_crate", {"facing": "north"}, loot_marks(base=15))      # Unlocked #3
    w.assert_generator_clearance(6, 1, 47, "south")
    for fx in (18, 40):
        w.set(fx, 1, 50, "apoc_facility:floodlight", {"facing": "north", "state": "on"})

    # --- 3. Floor Spines, Partitions & 4 Vaults (avoiding tile seams X=31/32, Z=31/32) ---------------------------
    for floor_base, walk_y, ceil_top in ((0, 2, 5), (6, 8, 11), (12, 14, 17)):
        for y in range(walk_y, ceil_top + 1):
            wb = "apoc_facility:hospital_dado_tile" if y == walk_y else "apoc_facility:clinical_tile"
            # North & South wing walls flanking EW Spine Z=27..30
            w.fill(7, y, 26, 56, y, 26, wb)
            w.fill(7, y, 31, 56, y, 31, wb)
            # Vertical wing dividers (at X=17, X=36, X=43 away from X=31/32)
            w.fill(17, y, 32, 17, y, 42, wb)
            w.fill(42, y, 32, 42, y, 42, wb)
            w.fill(34, y, 7, 34, y, 25, wb)
        # Clear open cross-seam circulation (Z=27..30 across X=31/32, and Z=31..32 across X=21..29 & 35..41)
        w.clear_air(7, walk_y, 27, 56, ceil_top, 30)
        w.clear_air(21, walk_y, 26, 29, walk_y + 2, 31)
        w.clear_air(35, walk_y, 26, 40, walk_y + 2, 31)
        # Wing doorways (always clear of seams)
        w.clear_air(17, walk_y, 35, 17, walk_y + 1, 36)
        w.place_double_swing_door(17, walk_y, 36, "west")
        w.clear_air(42, walk_y, 35, 42, walk_y + 1, 36)
        w.place_double_swing_door(42, walk_y, 35, "east")
        w.clear_air(34, walk_y, 16, 34, walk_y + 1, 17)
        w.place_double_swing_door(34, walk_y, 16, "east")
        # Cleanroom ceiling lights along spine
        for lx in (11, 20, 30, 39, 48, 54):
            w.set(lx, ceil_top, 28, "apoc_facility:cleanroom_light_panel", {"facing": "east", "state": "on"})

    # --- 4. Basement B1 (X=7..56, Z=7..30, walk Y=-4, ceiling Y=0..1) --------------------------------------------
    w.fill(7, -6, 7, 56, -5, 30, t["wall_accent"])
    w.fill(8, -5, 8, 55, -5, 29, "minecraft:gray_concrete")
    w.clear_air(8, -4, 8, 55, -1, 29)
    for y in range(-4, 0):
        wb = "apoc_facility:bunker_dado_concrete" if y == -4 else "apoc_facility:weathered_concrete"
        w.fill(7, y, 7, 56, y, 7, wb)
        w.fill(7, y, 30, 56, y, 30, wb)
        w.fill(7, y, 7, 7, y, 30, wb)
        w.fill(56, y, 7, 56, y, 30, wb)
        # B1 dividers (Morgue X=8..19 Z=8..18; Mech X=8..22 Z=23..29)
        w.fill(19, y, 8, 19, y, 18, wb)
        w.fill(8, y, 18, 19, y, 18, wb)
        w.fill(8, y, 23, 22, y, 23, wb)
    w.clear_air(19, -4, 13, 19, -3, 14)
    w.place_double_swing_door(19, -4, 13, "east")
    w.clear_air(14, -4, 23, 14, -3, 23)
    w.place_door(14, -4, 23, "apoc_facility:heavy_bunker_door", "south", hinge="left")

    # B1 Morgue props & containers
    for mz in (9, 10, 11, 12):
        w.set(8, -4, mz, "apoc_facility:morgue_locker", {"facing": "east"})
    w.set(14, -4, 11, "apoc_facility:field_operating_table", {"facing": "west"})
    w.set(14, -1, 11, "apoc_facility:surgical_lamp", {"facing": "west", "state": "on"})
    w.set(10, -4, 16, "apoc_facility:body_bag", {"facing": "east"})
    w.set(15, -4, 9, "apoc_facility:medical_refrigerator", {"facing": "south"}, loot_marks(base=20))    # Unlocked #4
    w.set(18, -4, 10, "apoc_facility:medical_file_cabinet", {"facing": "west"}, loot_marks(base=18))   # Unlocked #5
    w.set(13, -1, 14, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    # B1 Mechanical & Sterilization
    for ax in (9, 11, 13):
        w.set(ax, -4, 28, "apoc_facility:autoclave_sterilizer", {"facing": "north"})
    w.set(18, -4, 28, "apoc_facility:hepa_air_scrubber", {"facing": "north", "state": "on"})
    w.set(19, -4, 28, "apoc_facility:vent_duct", {"facing": "west"})
    w.set(9, -4, 24, "apoc_facility:industrial_shelf", {"facing": "south", "condition": "stocked"}, loot_marks(base=18))  # #6
    w.set(21, -4, 27, "apoc_facility:steel_wardrobe", {"facing": "west"}, loot_marks(base=18))          # Unlocked #7
    for lx in (12, 24, 36, 48):
        w.set(lx, -1, 20, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    for px in (24, 32, 36):
        w.set(px, -2, 8, "apoc_facility:bunker_wall_pipes", {"facing": "south"})

    # Vault #1: B1 Hospital Security Armory (tile_1_0_0: X=40..48, Y=-6..0, Z=10..17, ARMORY key)
    w.build_locked_vault(40, -6, 10, 48, 0, 17)
    w.clear_air(40, -4, 13, 40, -3, 13)
    for dy in (-4, -3):
        w.set(41, dy, 12, "apoc_facility:reinforced_door_frame")
        w.set(41, dy, 14, "apoc_facility:reinforced_door_frame")
    w.set(41, -2, 13, "apoc_facility:reinforced_door_frame")
    w.place_door(41, -4, 13, "apoc_facility:vault_steel_door", "west", hinge="left",
                 lock_categories=["apoc_facility:military_armory"], lock_mode="key")
    w.set(42, -3, 12, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    w.set(44, -2, 13, "apoc_facility:cleanroom_light_panel", {"facing": "west", "state": "on"})
    w.set(45, -4, 12, "apoc_facility:weapon_case_left", {"facing": "south"}, loot_marks(base=25, lock="apoc_facility:military_armory"))   # L1
    w.set(46, -4, 12, "apoc_facility:weapon_case_right", {"facing": "south"})
    w.set(46, -4, 15, "apoc_facility:equipment_crate", {"facing": "north"}, loot_marks(base=25, lock="apoc_facility:military_armory"))    # L2
    w.set(44, -4, 15, "apoc_facility:ammo_crate", {"facing": "north"}, loot_marks(base=24, lock="apoc_facility:military_armory"))         # L3
    w.place_tall_locker(42, -4, 15, "north", loot_marks(base=24, lock="apoc_facility:military_armory"))                                   # L4

    # --- 5. All Interior Stair Flights (strictly away from tile boundaries!) ----------------------------------
    # B1 (-4) -> 1F (2): X=25, Z=14..19 south, lands on (25, 1, 20)
    w.clear_air(25, -4, 13, 25, 5, 13)
    _add_stair_flight(w, 25, 14, -4, 6, "south", t["stairs"], t["wall_accent"], head_clear_top=5)
    # 1F (2) -> 2F (8): X=27, Z=38..33 north, lands on (27, 7, 32)
    w.clear_air(27, 2, 39, 27, 11, 39)
    _add_stair_flight(w, 27, 38, 2, 6, "north", t["stairs"], t["wall_accent"], head_clear_top=11)
    w.fill(26, 6, 32, 28, 7, 32, "apoc_facility:clinical_tile")
    w.clear_air(26, 8, 32, 28, 11, 32)
    # 2F (8) -> 3F (14): X=26, Z=23..28 south, lands on (26, 13, 29)
    w.clear_air(26, 8, 22, 26, 17, 22)
    _add_stair_flight(w, 26, 23, 8, 6, "south", t["stairs"], t["wall_accent"], head_clear_top=17)
    w.fill(25, 12, 29, 27, 13, 29, "apoc_facility:clinical_tile")
    w.clear_air(25, 14, 29, 27, 17, 29)
    # 3F (14) -> Roof (19): X=27, Z=16..20 south, lands on (27, 18, 21)
    w.clear_air(27, 14, 15, 27, 17, 15)
    _add_stair_flight(w, 27, 16, 14, 5, "south", t["stairs"], t["wall_accent"], head_clear_top=21)
    w.set(27, 18, 21, t["wall_accent"])

    # --- 6. 1F Rooms + Vault #2 (walk Y=2..5) ------------------------------------------------------------------
    # Atrium & Registration
    w.set(31, 2, 39, "apoc_facility:reception_counter", {"facing": "south"})
    w.set(32, 2, 39, "apoc_facility:reception_counter", {"facing": "south"})
    w.set(33, 2, 39, "apoc_facility:reception_counter", {"facing": "south"})
    w.set(32, 3, 39, "apoc_facility:rugged_terminal", {"facing": "north", "state": "on"})
    w.set(32, 2, 38, "apoc_facility:folding_chair", {"facing": "south"})
    w.set(21, 2, 40, "apoc_facility:waiting_bench", {"facing": "north"})
    w.set(23, 2, 40, "apoc_facility:waiting_bench", {"facing": "north"})
    w.set(20, 2, 38, "apoc_facility:wheelchair", {"facing": "east"})
    w.set(35, 2, 39, "apoc_facility:medical_file_cabinet", {"facing": "south"}, loot_marks(base=16))     # Unlocked #8
    w.set(36, 2, 39, "apoc_facility:medical_file_cabinet", {"facing": "south"}, loot_marks(base=16))     # Unlocked #9
    w.set(22, 2, 34, "apoc_facility:first_aid_kit", {"facing": "east"}, loot_marks(base=16))             # Unlocked #10

    # 1F West Radiology (X=7..16, Z=32..42)
    for rx in (9, 11, 13):
        w.set(rx, 3, 42, "apoc_facility:xray_lightbox", {"facing": "north", "state": "on"})
    w.place_ward_bed(8, 2, 33, "south")
    w.set(7, 2, 42, "apoc_facility:scrub_sink", {"facing": "north"})
    w.set(15, 2, 33, "apoc_facility:medicine_cabinet", {"facing": "south"}, loot_marks(base=18))         # Unlocked #11
    w.set(15, 2, 42, "apoc_facility:medical_file_cabinet", {"facing": "north"}, loot_marks(base=16))     # Unlocked #12

    # 1F East ER Trauma & Side Decon Intake (X=43..56, Z=32..42)
    w.fill(43, 1, 32, 56, 1, 42, "apoc_facility:cleanroom_floor_tile")
    w.clear_air(46, 2, 43, 47, 3, 43)
    w.place_double_swing_door(46, 2, 43, "north")
    w.set(46, 2, 42, "apoc_facility:decon_shower_frame", {"facing": "north"})
    w.set(47, 2, 42, "apoc_facility:decon_shower_frame", {"facing": "north"})
    w.set(49, 2, 35, "apoc_facility:field_operating_table", {"facing": "west"})
    w.set(49, 5, 35, "apoc_facility:surgical_lamp", {"facing": "west", "state": "on"})
    w.set(53, 2, 35, "apoc_facility:field_operating_table", {"facing": "west"})
    w.set(53, 5, 35, "apoc_facility:surgical_lamp", {"facing": "west", "state": "on"})
    w.set(50, 2, 35, "apoc_facility:crash_cart", {"facing": "west"}, loot_marks(base=18))                # Unlocked #13
    w.set(54, 2, 35, "apoc_facility:crash_cart", {"facing": "west"}, loot_marks(base=18))                # Unlocked #14
    w.set(56, 2, 41, "apoc_facility:first_aid_kit", {"facing": "west"}, loot_marks(base=18))             # Unlocked #15
    w.set(46, 2, 37, "apoc_facility:blood_decal", {"amount": "3"})

    # 1F NE Outpatient Clinic (X=35..56, Z=7..25)
    w.set(48, 2, 9, "apoc_facility:reception_counter", {"facing": "south"})
    w.set(49, 2, 9, "apoc_facility:reception_counter", {"facing": "south"})
    w.set(48, 3, 9, "apoc_facility:lab_microscope_set", {"facing": "south"})
    w.set(49, 3, 9, "apoc_facility:lab_centrifuge", {"facing": "south"})
    w.set(40, 2, 9, "apoc_facility:waiting_bench", {"facing": "south"})
    w.set(55, 2, 12, "apoc_facility:medicine_cabinet", {"facing": "west"}, loot_marks(base=18))          # Unlocked #16
    w.set(55, 2, 20, "apoc_facility:pharmacy_glass_cabinet", {"facing": "west", "condition": "stocked"}, loot_marks(base=18))  # #17
    w.set(36, 2, 23, "apoc_facility:medicine_cabinet", {"facing": "east"}, loot_marks(base=18))          # Unlocked #18

    # Vault #2: 1F Logistics Storeroom (tile_0_0_0: X=8..16, Y=0..6, Z=8..15, STORAGE key)
    w.build_locked_vault(8, 0, 8, 16, 6, 15)
    w.set(12, 3, 15, "apoc_facility:reinforced_viewport", {"facing": "south"})
    w.set(12, 3, 14, "apoc_facility:reinforced_viewport", {"facing": "south"})
    w.clear_air(16, 2, 11, 16, 3, 11)
    for dy in (2, 3):
        w.set(15, dy, 10, "apoc_facility:reinforced_door_frame")
        w.set(15, dy, 12, "apoc_facility:reinforced_door_frame")
    w.set(15, 4, 11, "apoc_facility:reinforced_door_frame")
    w.place_door(15, 2, 11, "apoc_facility:armory_grate_door", "east", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    w.set(14, 3, 10, "apoc_facility:emergency_exit_button", {"facing": "west", "powered": "false"})
    w.set(12, 4, 11, "apoc_facility:cleanroom_light_panel", {"facing": "east", "state": "on"})
    w.set(10, 2, 10, "apoc_facility:industrial_shelf", {"facing": "south", "condition": "stocked"}, loot_marks(base=22, lock="apoc_facility:military_storage"))     # L5
    w.set(11, 2, 10, "apoc_facility:pharmacy_glass_cabinet", {"facing": "south", "condition": "stocked"}, loot_marks(base=24, lock="apoc_facility:military_storage")) # L6
    w.set(10, 2, 13, "apoc_facility:medical_refrigerator", {"facing": "north"}, loot_marks(base=24, lock="apoc_facility:military_storage"))                       # L7
    w.set(13, 2, 13, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=22, lock="apoc_facility:military_storage"))                               # L8

    # --- 7. 2F Wards, Surgery Suite (apoc_medical:surgery_bed) & Vault #3 (walk Y=8..11) -----------------------
    # 2F West Inpatient Ward (X=7..16, Z=32..42)
    w.place_ward_bed(8, 8, 33, "south")
    w.place_ward_bed(11, 8, 33, "south")
    w.set(10, 8, 33, "apoc_facility:ward_curtain", {"facing": "east"})
    w.set(10, 9, 33, "apoc_facility:ward_curtain", {"facing": "east"})
    w.set(9, 8, 33, "apoc_facility:vital_monitor", {"facing": "south", "state": "on"})
    w.set(12, 8, 33, "apoc_facility:iv_stand", {"facing": "south"})
    w.set(8, 8, 42, "apoc_facility:crash_cart", {"facing": "north"}, loot_marks(base=20))              # Unlocked #19
    w.set(15, 8, 42, "apoc_facility:medicine_cabinet", {"facing": "north"}, loot_marks(base=20))        # Unlocked #20

    # 2F North Ward (tile_0_0_0: X=18..33, Z=7..16)
    w.place_ward_bed(20, 8, 8, "north")
    w.place_ward_bed(23, 8, 8, "north")
    w.set(22, 8, 8, "apoc_facility:ward_curtain", {"facing": "east"})
    w.set(22, 9, 8, "apoc_facility:ward_curtain", {"facing": "east"})
    w.set(32, 8, 9, "apoc_facility:medicine_cabinet", {"facing": "west"}, loot_marks(base=20))          # Unlocked #21
    w.set(20, 8, 15, "apoc_facility:crash_cart", {"facing": "east"}, loot_marks(base=20))               # Unlocked #22

    # 2F SE Sterile Surgical Operating Theater (tile_1_0_1: X=43..56, Z=32..42)
    w.fill(43, 7, 32, 56, 7, 42, "apoc_facility:cleanroom_floor_tile")
    w.place_military_bed(44, 8, 36, "south")  # -> apoc_medical:surgery_bed
    w.place_military_bed(48, 8, 36, "south")  # -> apoc_medical:surgery_bed
    w.set(44, 11, 36, "apoc_facility:surgical_lamp", {"facing": "south", "state": "on"})
    w.set(48, 11, 36, "apoc_facility:surgical_lamp", {"facing": "south", "state": "on"})
    w.set(43, 8, 42, "apoc_facility:scrub_sink", {"facing": "north"})
    w.set(44, 8, 42, "apoc_facility:scrub_sink", {"facing": "north"})
    w.set(46, 8, 36, "apoc_facility:vital_monitor", {"facing": "south", "state": "on"})
    w.set(55, 8, 36, "apoc_facility:crash_cart", {"facing": "west"}, loot_marks(base=20))               # Unlocked #23
    w.set(55, 8, 41, "apoc_facility:autoclave_sterilizer", {"facing": "west"})

    # Vault #3: 2F Central Pharmacy & Blood Bank (tile_0_0_0: X=8..16, Y=6..12, Z=18..25, Yellow Keycard)
    w.build_locked_vault(8, 6, 18, 16, 12, 25)
    w.set(12, 9, 25, "apoc_facility:reinforced_viewport", {"facing": "south"})
    w.set(12, 9, 24, "apoc_facility:reinforced_viewport", {"facing": "south"})
    w.clear_air(16, 8, 21, 16, 9, 21)
    for dy in (8, 9):
        w.set(15, dy, 20, "apoc_facility:reinforced_door_frame")
        w.set(15, dy, 22, "apoc_facility:reinforced_door_frame")
    w.set(15, 10, 21, "apoc_facility:reinforced_door_frame")
    w.place_door(15, 8, 21, "apoc_facility:vault_steel_door", "east", hinge="left",
                 lock_categories=["apoc_facility:military_hospital"], lock_mode="keycard")
    w.place_reader(16, 9, 20, "east", ["apoc_facility:military_hospital"])
    w.set(14, 9, 20, "apoc_facility:emergency_exit_button", {"facing": "west", "powered": "false"})
    w.set(12, 10, 21, "apoc_facility:cleanroom_light_panel", {"facing": "east", "state": "on"})
    w.set(10, 8, 20, "apoc_facility:pharmacy_glass_cabinet", {"facing": "south", "condition": "stocked"}, loot_marks(base=28, lock="apoc_facility:military_hospital"))  # L9
    w.set(11, 8, 20, "apoc_facility:pharmacy_glass_cabinet", {"facing": "south", "condition": "stocked"}, loot_marks(base=30, lock="apoc_facility:military_hospital"))  # L10
    w.set(10, 8, 23, "apoc_facility:medical_refrigerator", {"facing": "north"}, loot_marks(base=30, lock="apoc_facility:military_hospital"))                        # L11
    w.set(11, 8, 23, "apoc_facility:medical_refrigerator", {"facing": "north"}, loot_marks(base=32, lock="apoc_facility:military_hospital"))                        # L12
    w.set(13, 8, 23, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=28, lock="apoc_facility:military_hospital"))                               # L13

    # --- 8. 3F ICU, Pathology Lab, Director Office & Vault #4 (walk Y=14..17) ----------------------------------
    # 3F West ICU & Lab (tile_0_0_1: X=7..16, Z=32..42)
    w.set(8, 14, 33, "apoc_facility:biosafety_cabinet", {"facing": "south", "state": "on"})
    w.set(10, 14, 33, "apoc_facility:bio_incubator", {"facing": "south", "state": "on"})
    w.set(12, 14, 33, "apoc_facility:reception_counter", {"facing": "south"})
    w.set(13, 14, 33, "apoc_facility:reception_counter", {"facing": "south"})
    w.set(12, 15, 33, "apoc_facility:lab_microscope_set", {"facing": "south"})
    w.set(13, 15, 33, "apoc_facility:lab_centrifuge", {"facing": "south"})
    w.set(8, 14, 41, "apoc_facility:cryo_dewar", {"facing": "north"})
    w.set(10, 14, 41, "apoc_facility:medical_refrigerator", {"facing": "north"}, loot_marks(base=24))    # Unlocked #24
    w.set(15, 14, 41, "apoc_facility:pharmacy_glass_cabinet", {"facing": "north", "condition": "stocked"}, loot_marks(base=22))  # #25

    # 3F Chief Medical Director Office (tile_1_0_1: X=43..56, Z=32..42)
    w.set(49, 14, 38, "apoc_facility:tactical_map_table", {"facing": "south"})
    w.set(49, 14, 37, "apoc_facility:folding_chair", {"facing": "south"})
    w.set(55, 14, 33, "apoc_facility:medical_file_cabinet", {"facing": "west"}, loot_marks(base=22))    # Unlocked #26
    w.place_tall_locker(55, 14, 35, "west", loot_marks(base=22))                                        # Unlocked #27
    w.set(55, 14, 41, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=24))           # Unlocked #28
    w.set(52, 14, 20, "apoc_facility:first_aid_kit", {"facing": "west"}, loot_marks(base=20))          # Unlocked #29

    # Vault #4: 3F Epidemic Research & Serum Vault (tile_1_0_0: X=40..48, Y=12..18, Z=10..17, Blue Keycard)
    w.build_locked_vault(40, 12, 10, 48, 18, 17)
    w.clear_air(40, 14, 13, 40, 15, 13)
    for dy in (14, 15):
        w.set(41, dy, 12, "apoc_facility:reinforced_door_frame")
        w.set(41, dy, 14, "apoc_facility:reinforced_door_frame")
    w.set(41, 16, 13, "apoc_facility:reinforced_door_frame")
    w.place_door(41, 14, 13, "apoc_facility:vault_steel_door", "west", hinge="left",
                 lock_categories=["apoc_facility:modern_base"], lock_mode="keycard")
    w.place_reader(40, 15, 14, "west", ["apoc_facility:modern_base"])
    w.set(42, 15, 12, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    w.set(44, 16, 13, "apoc_facility:cleanroom_light_panel", {"facing": "west", "state": "on"})
    w.place_specimen_tank(46, 14, 12, "west", state="on")
    w.set(42, 14, 15, "apoc_facility:medical_refrigerator", {"facing": "north"}, loot_marks(base=34, lock="apoc_facility:modern_base"))          # L14
    w.set(44, 14, 15, "apoc_facility:pharmacy_glass_cabinet", {"facing": "north", "condition": "stocked"}, loot_marks(base=32, lock="apoc_facility:modern_base"))  # L15
    w.set(46, 14, 15, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=36, lock="apoc_facility:modern_base"))                  # L16
    w.set(43, 14, 12, "apoc_facility:medical_refrigerator", {"facing": "south"}, loot_marks(base=32, lock="apoc_facility:modern_base"))          # L17

    # --- 9. Roof Helipad & HVAC Bank (Y=19) ---------------------------------------------------------------------
    w.add_roof_railing(6, 19, 6, 57, 43, t["wall_accent"])
    w.set(27, 19, 15, "apoc_facility:catwalk_railing", {"facing": "north"})
    for rz in range(16, 21):
        w.set(26, 19, rz, "apoc_facility:catwalk_railing", {"facing": "west"})
        w.set(28, 19, rz, "apoc_facility:catwalk_railing", {"facing": "east"})
    # Helipad 'H' marking on East Roof (X=38..50, Z=19..31, avoid Z=31/32 seam by placing in tile_1_0_0 Z=18..29)
    w.fill(38, 18, 18, 50, 18, 29, "minecraft:gray_concrete")
    for z in range(20, 28):
        w.set(41, 18, z, "minecraft:white_concrete")
        w.set(47, 18, z, "minecraft:white_concrete")
    w.fill(42, 18, 23, 46, 18, 24, "minecraft:white_concrete")
    # Rooftop HEPA Scrubber bank & equipment
    for hx in (12, 14, 16):
        w.set(hx, 19, 10, "apoc_facility:hepa_air_scrubber", {"facing": "south", "state": "on"})
    w.fill(12, 19, 9, 16, 19, 9, "apoc_facility:vent_duct", {"facing": "north"})
    w.set(12, 19, 39, "apoc_facility:searchlight", {"facing": "south", "state": "on"})
    w.set(48, 19, 39, "apoc_facility:searchlight", {"facing": "south", "state": "on"})
    w.set(20, 19, 10, "apoc_facility:comms_antenna", {"facing": "south"})
    w.set(12, 19, 35, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=22))          # Unlocked #30

    # --- 10. Audit Whole 64x28x64 Hospital Before Jigsaw Slicing ------------------------------------------------
    unlocked_cnt, locked_cnt = w.audit(
        locked_seeds=[(44, -4, 13), (12, 2, 11), (12, 8, 21), (44, 14, 13)],
        entrance_seed=(28, 1, 58),
        unlocked_targets=[
            (28, 2, 37),    # 1F Grand Atrium
            (14, 2, 37),    # 1F West Radiology (spawn_marker)
            (44, 2, 37),    # 1F East ER Trauma (spawn_marker)
            (52, 2, 16),    # 1F NE Outpatient Clinic (spawn_marker)
            (18, 2, 11),    # Outside 1F Vault #2
            (12, -4, 15),   # B1 Morgue (spawn_marker)
            (38, -4, 13),   # Outside B1 Vault #1
            (22, 8, 38),    # 2F West Ward (spawn_marker)
            (19, 8, 12),    # 2F North Ward (spawn_marker)
            (52, 8, 38),    # 2F SE Operating Theater (spawn_marker)
            (18, 8, 21),    # Outside 2F Vault #3
            (12, 14, 36),   # 3F Pathology Lab
            (50, 14, 20),   # 3F NE Wing (spawn_marker)
            (38, 14, 13),   # Outside 3F Vault #4
            (44, 19, 24),   # Roof Helipad
        ],
        allow_weapons=False,
    )
    return w, (unlocked_cnt, locked_cnt)


def main() -> None:
    for idx, variant in enumerate(("woodland", "desert")):
        world, counts = build_variant(variant)
        meta = export_jigsaw_tiles(
            world=world,
            active_tiles=ACTIVE_TILES,
            root_tile=(0, 0, 1),
            tile_bounds_fn=_tile_bounds,
            tile_of_fn=_tile_of,
            anchor_name="hospital_anchor",
            anchor_local_pos=(15, 6, 15),  # global (15, 0, 47) ground flush at Forecourt Y=0
            start_ground_level=6,
            struct_dir=STRUCT_BASE / variant,
            pool_dir=POOL_BASE / variant,
            processor_dir=PROCESSOR_BASE,
            pool_prefix=f"apoc_facility:general_hospital/{variant}",
            processor_prefix="apoc_facility:general_hospital",
            spawn_markers=SPAWN_MARKERS,
            nest_markers=NEST_MARKERS,
            surgery_beds=SURGERY_BEDS,
            ruin_breaches=4,
            write_pools_and_processors=True,
        )
        # Keep existing shared processor files; update pools cleanly for this variant
        print(f"General hospital ({variant}): {len(meta)} tiles, containers={counts}")


if __name__ == "__main__":
    main()
