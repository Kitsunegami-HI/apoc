"""Generate woodland and desert variants of the Underground Bio-Lab (bio_lab, T4 flagship, 9-tile Jigsaw).

Global Bounds: 64 x 46 x 64 (X=0..63, Y=-33..12, Z=0..63), sliced into 9 tiles <= 48^3:
  - Surface Start Tile tile_0_2_0 (X=0..31, Y=-2..12, Z=0..31, sunk_pool_element ground_level=2):
      Quarantined CDC cover clinic wrapped in yellow quarantine_tarp & steel_scaffolding, decon entry,
      2x3x5 wrecked ambulance, field_generator (state=off), cover lab & cleanroom_airlock_door stair down.
  - B1 Sterile Cleanroom Lab Tier (ty=1, Y=-17..-3, 4 tiles, walk Y=-10):
      Gleaming cleanroom_wall_panel & cleanroom_floor_tile corridors, BSL-3 decon shower spine, microscopy
      & sequencing labs (lab_microscope_set, lab_centrifuge, biosafety_cabinet, bio_incubator), medical bay
      w/ apoc_medical:surgery_bed, Vault #1 (STORAGE key), Vault #2 (Yellow Keycard: military_hospital).
  - B2 Deep Bio-Specimen Gallery & Containment Core (ty=0, Y=-33..-18, 4 tiles, walk Y=-26):
      Grand 7-high cleanroom specimen gallery lined w/ glowing bio_specimen_tanks + breached outbreak bay +
      inspection catwalk, Vault #3 (Red Keycard: bunker_core), Vault #4 (Purple Keycard: magitech_containment
      with central radiation_source radius=10).
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, export_jigsaw_tiles  # noqa: E402
from nbt_writer import THEMES, loot_marks  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/bio_lab"
POOL_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/bio_lab"
PROCESSOR_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/bio_lab"

ACTIVE_TILES = [
    (0, 2, 0),
    (0, 1, 0), (1, 1, 0), (0, 1, 1), (1, 1, 1),
    (0, 0, 0), (1, 0, 0), (0, 0, 1), (1, 0, 1),
]
SPAWN_MARKERS = [
    (11, 2, 13),    # Surface cover clinic lab
    (15, 1, 27, {"pool": "apoc_mobs:bosses/andrei", "count": 1, "radius": 2, "chance": 0.5, "reach": 96}),  # Outdoor south apron: boss Andrei
    (16, -10, 24),  # B1 decon corridor
    (18, -10, 40),  # B1 microscopy & incubator hall
    (12, -10, 48),  # B1 medical isolation bay
    (48, -10, 24),  # B1 reagent storage approach
    (48, -10, 36),  # B1 serum archive hall
    (26, -26, 44),  # B2 specimen gallery west
    (40, -26, 44),  # B2 specimen gallery east
    (48, -26, 22),  # B2 cryo synthesis approach
    (23, -26, 48),  # B2 purple containment approach
]
# Where an infected building's nest may sit, one of these at a time or none (raid's occupation, even odds of none):
NEST_MARKERS = [
    (9, -10, 47, {"when": {"apoc_facility:bio_lab_nest": "isolation"}}),  # B1 medical isolation bay
    (35, -10, 53, {"when": {"apoc_facility:bio_lab_nest": "incubators"}}),  # B1 south hall
    (13, -26, 12, {"when": {"apoc_facility:bio_lab_nest": "synthesis"}}),  # B2 northwest hall
    (36, -26, 24, {"when": {"apoc_facility:bio_lab_nest": "specimens"}}),  # B2 middle hall
]
SURGERY_BEDS = [
    (10, -10, 49, "east", "apoc_medical:surgery_bed"),
]


def _tile_bounds(tx: int, ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    if ty == 2:
        oy, sy = -2, 15   # Y=-2..12 (ground Y=0 at local y=2)
    elif ty == 1:
        oy, sy = -17, 15  # Y=-17..-3
    else:
        oy, sy = -33, 16  # Y=-33..-18
    return tx * 32, oy, tz * 32, 32, sy, 32


def _tile_of(x: int, y: int, z: int) -> tuple[int, int, int]:
    ty = 2 if y >= -2 else (1 if y >= -17 else 0)
    return x // 32, ty, z // 32


def _carve_cleanroom(w: VoxelWorld, x0: int, z0: int, x1: int, z1: int, walk_y: int, height: int = 4,
                     wall_block: str = "apoc_facility:cleanroom_wall_panel",
                     dado_block: str = "apoc_facility:cleanroom_dado_panel",
                     floor_block: str = "apoc_facility:cleanroom_floor_tile") -> None:
    lx0, lx1 = min(x0, x1), max(x0, x1)
    lz0, lz1 = min(z0, z1), max(z0, z1)
    w.fill(lx0 - 1, walk_y - 1, lz0 - 1, lx1 + 1, walk_y + height, lz1 + 1, wall_block)
    w.fill(lx0, walk_y - 1, lz0, lx1, walk_y - 1, lz1, floor_block)
    w.clear_air(lx0, walk_y, lz0, lx1, walk_y + height - 1, lz1)
    for x in range(lx0 - 1, lx1 + 2):
        w.set(x, walk_y, lz0 - 1, dado_block)
        w.set(x, walk_y, lz1 + 1, dado_block)
    for z in range(lz0 - 1, lz1 + 2):
        w.set(lx0 - 1, walk_y, z, dado_block)
        w.set(lx1 + 1, walk_y, z, dado_block)


def _add_stair_z(w: VoxelWorld, x: int, z_start: int, y_start: int, steps: int,
                 climb_dir: str, stair_block: str, support_block: str, head_top: int) -> None:
    """Place a walkable Z-stair climbing by +1 Y per step toward climb_dir (north=-Z, south=+Z)."""
    dz = -1 if climb_dir == "north" else 1
    for s in range(steps):
        sz = z_start + s * dz
        sy = y_start + s
        w.clear_air(x, sy, sz, x, min(head_top, sy + 5), sz)
        if sy > y_start:
            w.fill(x, y_start, sz, x, sy - 1, sz, support_block)
        w.set(x, sy, sz, stair_block, {"facing": climb_dir, "half": "bottom", "shape": "straight"})


def build_variant(variant: str) -> tuple[VoxelWorld, tuple[int, int]]:
    t = THEMES[variant]
    w = VoxelWorld(0, 63, -33, 12, 0, 63)

    # Solid underground bedrock/earth backfill around B1/B2 rooms (leaves Surface exterior outside tile_0_2_0 as void!)
    w.fill(0, -33, 0, 63, -3, 63, "minecraft:stone")

    # --- 1. Surface Quarantined Cover Clinic (tile_0_2_0: X=0..31, Y=-2..12, Z=0..31) ------------------------
    w.clear_air(1, 1, 1, 30, 12, 30)
    for z in range(2, 30):
        for x in range(2, 30):
            ax = abs(x - 15.5) / 14.5
            az = abs(z - 15.5) / 14.5
            if ax + az <= 1.85:
                tile = t["gravel"] if (x + z) % 6 == 0 else (t["path_edge"] if ax > 0.84 or az > 0.84 else t["path_main"])
                w.set(x, 0, z, tile)
                w.fill(x, -2, z, x, -1, z, t["ground_native"] if variant == "desert" else "minecraft:dirt")
    w.fill(10, 0, 22, 27, 0, 29, "minecraft:gray_concrete")

    # Cover Clinic shell (X=6..24, Z=5..20, walk Y=2..5, roof Y=6)
    w.fill(6, 0, 5, 24, 1, 20, t["wall_accent"])
    w.fill(7, 1, 6, 23, 1, 19, "apoc_facility:cleanroom_floor_tile")
    w.clear_air(7, 2, 6, 23, 5, 19)
    for y in range(2, 6):
        wb = "apoc_facility:hospital_dado_tile" if y == 2 else "apoc_facility:clinical_tile"
        w.fill(6, y, 5, 24, y, 5, wb)
        w.fill(6, y, 20, 24, y, 20, wb)
        w.fill(6, y, 5, 6, y, 20, wb)
        w.fill(24, y, 5, 24, y, 20, wb)
    w.fill(6, 6, 5, 24, 6, 20, t["wall_accent"])

    # Quarantine yellow shroud & outer steel scaffolding around cover building
    for x in range(5, 26):
        w.fill(x, 1, 4, x, 6, 4, "apoc_facility:quarantine_tarp", {"facing": "north", "open": "false"})
        if x < 12 or x > 15:
            w.fill(x, 1, 21, x, 6, 21, "apoc_facility:quarantine_tarp", {"facing": "south", "open": "false"})
    for z in range(5, 21):
        w.fill(5, 1, z, 5, 6, z, "apoc_facility:quarantine_tarp", {"facing": "west", "open": "false"})
        w.fill(25, 1, z, 25, 6, z, "apoc_facility:quarantine_tarp", {"facing": "east", "open": "false"})
    for sx in (4, 10, 17, 26):
        w.fill(sx, 1, 3, sx, 7, 3, "apoc_facility:steel_scaffolding")
        w.fill(sx, 1, 22, sx, 7, 22, "apoc_facility:steel_scaffolding")
    for sz in (7, 12, 17):
        w.fill(4, 1, sz, 4, 7, sz, "apoc_facility:steel_scaffolding")
        w.fill(26, 1, sz, 26, 7, sz, "apoc_facility:steel_scaffolding")

    # Decon entry tunnel (X=12..15, Z=20..25)
    w.fill(12, 0, 20, 15, 0, 24, t["wall_accent"])
    w.fill(12, 1, 20, 15, 1, 24, "apoc_facility:cleanroom_floor_tile")
    w.clear_air(12, 2, 21, 15, 4, 24)  # outside the cover building's south wall (Z=20)
    w.clear_air(13, 2, 20, 14, 3, 20)
    w.place_double_swing_door(13, 2, 20, "north")
    for sx in (13, 14):
        w.set(sx, 1, 25, t["stairs"], {"facing": "north", "half": "bottom", "shape": "straight"})
    for tz in (21, 24):
        w.fill(12, 1, tz, 12, 4, tz, "apoc_facility:steel_scaffolding")
        w.fill(15, 1, tz, 15, 4, tz, "apoc_facility:steel_scaffolding")
    w.fill(12, 5, 21, 15, 5, 24, "apoc_facility:quarantine_tarp_roof", {"facing": "south"})
    w.fill(13, 4, 24, 14, 4, 24, "apoc_facility:biohazard_banner_tarp", {"facing": "south"})
    w.fill(13, 2, 24, 14, 3, 24, "apoc_facility:quarantine_strip_curtain", {"facing": "south"})
    w.fill(13, 2, 22, 14, 2, 22, "apoc_facility:decon_shower_frame", {"facing": "south"})
    w.set(16, 1, 23, "apoc_facility:hepa_air_scrubber", {"facing": "east", "state": "on"})
    w.set(17, 1, 25, "apoc_facility:caution_a_frame", {"facing": "south"})

    # 30-cell Ambulance & Generator Pad on Surface (strictly inside tile_0_2_0, clear of stair shaft)
    w.place_ambulance(28, 1, 26, "east")
    w.set(22, 1, 27, "apoc_facility:wheeled_gurney", {"facing": "east"})
    w.set(20, 1, 28, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=14))       # Unlocked #1
    w.fill(2, 0, 12, 4, 0, 16, t["wall_accent"])
    w.set(3, 1, 14, "apoc_facility:field_generator", {"facing": "west", "state": "off"})
    w.set(3, 1, 12, "apoc_facility:fuel_jerrycan", {"facing": "west"})
    w.assert_generator_clearance(3, 1, 14, "west")

    # Cover Clinic interior & Cleanroom Airlock Entry to Underground Stair
    w.set(9, 2, 18, "apoc_facility:reception_counter", {"facing": "east"})
    w.set(9, 3, 18, "apoc_facility:rugged_terminal", {"facing": "east", "state": "on"})
    w.set(7, 2, 18, "apoc_facility:medical_file_cabinet", {"facing": "east"}, loot_marks(base=16))   # Unlocked #2
    w.set(8, 2, 8, "apoc_facility:pharmacy_glass_cabinet", {"facing": "south", "condition": "stocked"}, loot_marks(base=18))  # #3
    w.set(9, 2, 8, "apoc_facility:crash_cart", {"facing": "south"}, loot_marks(base=16))              # Unlocked #4
    w.set(18, 2, 8, "apoc_facility:steel_wardrobe", {"facing": "south"}, loot_marks(base=16))         # Unlocked #5
    w.set(14, 5, 14, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
    w.set(18, 4, 13, "apoc_facility:hospital_wayfinding_sign", {"facing": "west", "symbol": "biolab"})

    # Surface -> B1 Cleanroom Airlock Entry Wall (stairs placed after B1 spine carving below)
    for y in range(2, 6):
        w.fill(19, y, 6, 19, y, 19, "apoc_facility:cleanroom_wall_panel")
    w.clear_air(19, 2, 14, 19, 4, 15)
    # 2x3 airlock facing west at (19, 2, 15) -> CW[west]=north -> covers Z=15 (left) and Z=14 (right)!
    w.place_airlock_2x3(19, 2, 15, "west")

    # --- 2. B1 Sterile Underground Cleanroom Lab Tier (walk Y=-10, ceil Y=-6..-5) -----------------------------
    # Central B1 EW Spine & NS Hall across seams (X=8..55 Z=22..26, X=26..38 Z=8..55)
    _carve_cleanroom(w, 8, 22, 55, 26, walk_y=-10, height=5)
    _carve_cleanroom(w, 27, 8, 37, 55, walk_y=-10, height=5)
    # Re-open EW spine junctions where the NS spine walls crossed X=26 and X=38
    for jx in (26, 38):
        w.fill(jx, -11, 22, jx, -11, 26, "apoc_facility:cleanroom_floor_tile")
        w.clear_air(jx, -10, 22, jx, -6, 26)
    # Fix stair arrival chamber X=18..26, Z=27..30 linking cleanly to B1 Spine at Z=26
    w.fill(18, -11, 26, 26, -11, 30, "apoc_facility:cleanroom_floor_tile")
    w.clear_air(18, -10, 26, 26, -6, 30)

    # Stair descending South from landing (20, 2, 15) -> (21, 1, 15) down to B1 (21, -10, 26) -> landing (21, -10, 27)
    w.set(20, 1, 15, "apoc_facility:cleanroom_floor_tile")
    w.clear_air(20, 2, 15, 20, 5, 15)
    for s in range(12):
        sz = 15 + s
        sy = 1 - s
        head_top = min(5 if sz <= 19 else -1, sy + 4)
        w.clear_air(21, sy, sz, 21, head_top, sz)
        w.set(21, sy - 1, sz, "apoc_facility:cleanroom_floor_tile")
        w.set(21, sy, sz, "apoc_facility:clinical_tile_stairs", {"facing": "north", "half": "bottom", "shape": "straight"})
    w.clear_air(21, -10, 27, 21, -6, 27)

    # Cleanroom airlock doors separating BSL zones (away from seams X=31/32, Z=31/32)
    for ax in (25, 40):
        w.fill(ax, -10, 22, ax, -6, 26, "apoc_facility:cleanroom_wall_panel")
        w.clear_air(ax, -10, 23, ax, -8, 24)
        w.place_airlock_2x3(ax, -10, 24, "west")
    # Decon Spine along X=12..24 Z=22..26
    for dx in (14, 18):
        w.fill(dx, -10, 23, dx, -10, 25, "apoc_facility:decon_shower_frame", {"facing": "east"})
    w.fill(23, -10, 23, 23, -9, 25, "apoc_facility:quarantine_strip_curtain", {"facing": "east"})
    w.set(10, -10, 26, "apoc_facility:hazmat_rack", {"facing": "north"})
    w.set(12, -10, 26, "apoc_facility:hazmat_rack", {"facing": "north"})
    w.set(10, -10, 22, "apoc_facility:scrub_sink", {"facing": "south"})
    w.set(18, -10, 22, "apoc_facility:autoclave_sterilizer", {"facing": "south"})

    for lx in (11, 16, 30, 44, 52):
        w.set(lx, -6, 24, "apoc_facility:cleanroom_light_panel", {"facing": "east", "state": "on"})
    for lz in (12, 20, 36, 48):
        w.set(30, -6, lz, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})

    # B1 SW Microscopy, Culture & Medical Surgery Wing (tile_0_1_1: X=7..25, Z=33..55)
    _carve_cleanroom(w, 7, 33, 25, 55, walk_y=-10, height=5)
    w.clear_air(26, -10, 40, 26, -8, 41)
    w.place_airlock_2x3(26, -10, 40, "east")
    # Microscopy lab island (Z=35..41)
    for mx in (10, 12, 14):
        w.set(mx, -10, 35, "apoc_facility:reception_counter", {"facing": "south"})
        w.set(mx, -9, 35, "apoc_facility:lab_microscope_set", {"facing": "south"})
    for cx in (16, 18):
        w.set(cx, -10, 35, "apoc_facility:reception_counter", {"facing": "south"})
        w.set(cx, -9, 35, "apoc_facility:lab_centrifuge", {"facing": "south"})
    w.set(22, -10, 34, "apoc_facility:biosafety_cabinet", {"facing": "south", "state": "on"})
    w.set(24, -10, 34, "apoc_facility:biosafety_cabinet", {"facing": "south", "state": "on"})
    w.set(8, -10, 34, "apoc_facility:bio_incubator", {"facing": "south", "state": "on"})
    w.set(8, -10, 37, "apoc_facility:cryo_dewar", {"facing": "east"})
    w.set(8, -10, 39, "apoc_facility:cryo_dewar", {"facing": "east"})
    # Surgery & containment observation bay (X=8..16, Z=46..54)
    for y in range(-10, -5):
        w.fill(16, y, 45, 16, y, 55, "apoc_facility:cleanroom_wall_panel")
        w.fill(7, y, 45, 16, y, 45, "apoc_facility:cleanroom_wall_panel")
    w.clear_air(16, -10, 48, 16, -9, 49)
    w.place_double_swing_door(16, -10, 49, "west")
    w.place_military_bed(10, -10, 49, "east")  # -> apoc_medical:surgery_bed
    w.set(10, -6, 49, "apoc_facility:surgical_lamp", {"facing": "east", "state": "on"})
    w.set(10, -10, 51, "apoc_facility:vital_monitor", {"facing": "north", "state": "on"})
    w.set(8, -10, 54, "apoc_facility:scrub_sink", {"facing": "north"})
    # B1 Unlocked Containers #6..#12
    w.set(13, -10, 54, "apoc_facility:crash_cart", {"facing": "north"}, loot_marks(base=22))               # #6
    w.set(8, -10, 43, "apoc_facility:medical_refrigerator", {"facing": "east"}, loot_marks(base=22))      # #7
    w.set(24, -10, 48, "apoc_facility:pharmacy_glass_cabinet", {"facing": "west", "condition": "stocked"}, loot_marks(base=22))  # #8
    w.set(24, -10, 51, "apoc_facility:medical_file_cabinet", {"facing": "west"}, loot_marks(base=20))     # #9
    w.set(20, -10, 54, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=20))           # #10
    w.set(18, -10, 54, "apoc_facility:biohazard_bin", {"facing": "north"})
    w.set(15, -6, 39, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
    w.set(20, -6, 48, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})

    # B1 SE Cryo & Culture Wing (tile_1_1_1: X=39..55, Z=33..40)
    _carve_cleanroom(w, 39, 33, 55, 40, walk_y=-10, height=5)
    w.clear_air(38, -10, 35, 38, -9, 36)
    w.place_double_swing_door(38, -10, 35, "east")
    w.set(42, -10, 34, "apoc_facility:bio_incubator", {"facing": "south", "state": "on"})
    w.set(44, -10, 34, "apoc_facility:biosafety_cabinet", {"facing": "south", "state": "on"})
    w.set(53, -10, 34, "apoc_facility:medical_refrigerator", {"facing": "west"}, loot_marks(base=22))     # #11
    w.set(53, -10, 38, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=22))             # #12
    w.set(46, -6, 36, "apoc_facility:cleanroom_light_panel", {"facing": "east", "state": "on"})

    # Vault #1: B1 Reagent Storeroom (tile_1_1_0: X=42..50, Y=-12..-6, Z=8..15, STORAGE key)
    w.build_locked_vault(42, -12, 8, 50, -6, 15)
    w.clear_air(42, -10, 17, 50, -7, 21)  # Approach alcove North of B1 Spine Z=22..26
    w.clear_air(46, -10, 15, 46, -9, 16)
    for dx in (45, 47):
        w.fill(dx, -10, 14, dx, -9, 14, "apoc_facility:reinforced_door_frame")
    w.set(46, -8, 14, "apoc_facility:reinforced_door_frame")
    w.place_door(46, -10, 14, "apoc_facility:armory_grate_door", "south", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    w.set(45, -9, 13, "apoc_facility:emergency_exit_button", {"facing": "north", "powered": "false"})
    w.set(46, -8, 11, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
    w.set(44, -10, 10, "apoc_facility:pharmacy_glass_cabinet", {"facing": "south", "condition": "stocked"}, loot_marks(base=24, lock="apoc_facility:military_storage"))  # L1
    w.set(45, -10, 10, "apoc_facility:medical_refrigerator", {"facing": "south"}, loot_marks(base=25, lock="apoc_facility:military_storage"))                        # L2
    w.set(48, -10, 10, "apoc_facility:industrial_shelf", {"facing": "south", "condition": "stocked"}, loot_marks(base=22, lock="apoc_facility:military_storage"))       # L3
    w.set(48, -10, 13, "apoc_facility:first_aid_kit", {"facing": "west"}, loot_marks(base=22, lock="apoc_facility:military_storage"))                                   # L4

    # Vault #2: B1 BSL-2 Serum Archive (tile_1_1_1: X=42..50, Y=-12..-6, Z=42..49, Yellow Keycard)
    w.build_locked_vault(42, -12, 42, 50, -6, 49)
    w.clear_air(42, -10, 41, 50, -7, 41)
    w.set(44, -9, 42, "apoc_facility:reinforced_viewport", {"facing": "north"})
    w.set(44, -9, 43, "apoc_facility:reinforced_viewport", {"facing": "north"})
    w.clear_air(46, -10, 42, 46, -9, 42)
    for dx in (45, 47):
        w.fill(dx, -10, 43, dx, -9, 43, "apoc_facility:reinforced_door_frame")
    w.set(46, -8, 43, "apoc_facility:reinforced_door_frame")
    w.place_door(46, -10, 43, "apoc_facility:vault_steel_door", "north", hinge="left",
                 lock_categories=["apoc_facility:military_hospital"], lock_mode="keycard")
    w.place_reader(47, -9, 42, "north", ["apoc_facility:military_hospital"])
    w.set(45, -9, 44, "apoc_facility:emergency_exit_button", {"facing": "south", "powered": "false"})
    w.set(46, -8, 46, "apoc_facility:cleanroom_light_panel", {"facing": "north", "state": "on"})
    w.place_specimen_tank(48, -10, 44, "west", state="on")
    w.set(44, -10, 47, "apoc_facility:medical_refrigerator", {"facing": "north"}, loot_marks(base=30, lock="apoc_facility:military_hospital"))                         # L5
    w.set(46, -10, 47, "apoc_facility:pharmacy_glass_cabinet", {"facing": "north", "condition": "stocked"}, loot_marks(base=30, lock="apoc_facility:military_hospital"))  # L6
    w.set(48, -10, 47, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=32, lock="apoc_facility:military_hospital"))                                 # L7
    w.set(44, -10, 45, "apoc_facility:medical_refrigerator", {"facing": "east"}, loot_marks(base=28, lock="apoc_facility:military_hospital"))                          # L8
    w.set(45, -10, 47, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=28, lock="apoc_facility:military_hospital"))                                # L9

    # --- 3. B1 (-10) -> B2 (-26) U-Turn Cleanroom Stairwell (tile_0_1_0 -> tile_0_0_0, X=12..16, Z=10..21) -------
    # Stair shaft cleared from B2 (-26) up to B1 (-6), framed with cleanroom_wall_panel
    w.fill(11, -28, 10, 17, -12, 22, "apoc_facility:cleanroom_wall_panel")
    w.clear_air(12, -26, 11, 16, -11, 21)
    # B1 entry apron at Z=20..22 (floor=-11, walk=-10) connecting seamlessly to B1 Spine Z=22..26
    w.fill(12, -11, 20, 16, -11, 22, "apoc_facility:cleanroom_floor_tile")
    w.clear_air(12, -10, 20, 16, -6, 22)
    # Flight 1 (X=13, Z=19..13 descending North -11..-17; facing="south" climbs South up to (13,-11,20))
    _add_stair_z(w, 13, 13, -17, 7, "south", "apoc_facility:clinical_tile_stairs", "apoc_facility:cleanroom_wall_panel", head_top=-6)
    # Mid landing at Y=-18 (walk -17) across X=13..15, Z=11..12
    w.fill(12, -18, 11, 16, -18, 12, "apoc_facility:cleanroom_floor_tile")
    w.clear_air(12, -17, 11, 16, -13, 12)
    # --- 4. B2 Grand Bio-Specimen Gallery, Breach Wing & Cores (ty=0: Y=-33..-18, walk Y=-26) ---------------
    # Stair Arrival Hall -> EW Observation Spine (X=12..54, Z=22..25) & Specimen Gallery (X=21..54, Z=34..54)
    _carve_cleanroom(w, 12, 22, 54, 25, walk_y=-26, height=6)
    w.clear_air(14, -26, 21, 16, -21, 22)
    w.fill(14, -27, 21, 16, -27, 22, "apoc_facility:cleanroom_floor_tile")
    _add_stair_z(w, 15, 21, -26, 9, "north", "apoc_facility:clinical_tile_stairs", "apoc_facility:cleanroom_wall_panel", head_top=-14)
    # Wide NS Spine X=28..38 Z=25..34 linking Spine to Grand Specimen Gallery cleanly across X=31/32 & Z=31/32
    _carve_cleanroom(w, 28, 25, 38, 35, walk_y=-26, height=7)
    _carve_cleanroom(w, 21, 34, 54, 54, walk_y=-26, height=7)
    # Re-open B2 spine -> NS connector -> Specimen Gallery junctions at Z=24..25 and Z=33..34
    for jz in (24, 25, 33, 34):
        w.fill(29, -27, jz, 37, -27, jz, "apoc_facility:cleanroom_floor_tile")
        w.clear_air(29, -26, jz, 37, -20, jz)

    # 8 Towering Bio-Specimen Tanks down Grand Specimen Gallery + Inspection Catwalk + Breached Containment Bay!
    for tx in (25, 30, 36, 42):
        w.place_specimen_tank(tx, -26, 39, "south", state="on")
        w.place_specimen_tank(tx, -26, 49, "north", state="on")
        w.set(tx + 1, -26, 39, "apoc_facility:cryo_dewar", {"facing": "south"})
        w.set(tx - 1, -26, 49, "apoc_facility:rugged_terminal", {"facing": "north", "state": "on"})
    # Overhead Specimen Gallery Inspection Catwalk (Y=-22 deck walk=-21, stairs on East X=48..52)
    w.fill(24, -22, 43, 47, -22, 45, "minecraft:iron_block")
    w.add_roof_railing(24, -21, 43, 47, 45, "apoc_facility:cleanroom_wall_panel", skip_cells={(47, 44)})
    _add_stair_z(w, 48, 39, -26, 5, "south", "apoc_facility:clinical_tile_stairs", "apoc_facility:cleanroom_wall_panel", head_top=-19)
    w.fill(47, -22, 44, 48, -22, 44, "apoc_facility:cleanroom_floor_tile")

    # Breached Containment Bay (X=49..54, Z=46..53): broken glass, body bags, blood trail, red beacon
    w.place_specimen_tank(52, -26, 52, "west", state="broken")
    w.set(50, -26, 52, "apoc_facility:broken_glass_debris", {"facing": "west"})
    w.set(51, -26, 50, "apoc_facility:body_bag", {"facing": "north"})
    w.set(50, -26, 49, "apoc_facility:blood_decal", {"amount": "3"})
    w.set(49, -26, 49, "apoc_facility:blood_decal", {"amount": "2"})
    w.set(54, -24, 50, "apoc_facility:emergency_beacon", {"facing": "west", "state": "on"})
    # B2 Unlocked Containers #13..#17
    w.set(53, -26, 36, "apoc_facility:medical_refrigerator", {"facing": "west"}, loot_marks(base=26))       # #13
    w.set(53, -26, 38, "apoc_facility:pharmacy_glass_cabinet", {"facing": "west", "condition": "stocked"}, loot_marks(base=25))  # #14
    w.set(22, -26, 53, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=28))              # #15
    w.set(22, -26, 35, "apoc_facility:biosafety_cabinet", {"facing": "east", "state": "on"})
    w.set(22, -26, 37, "apoc_facility:crash_cart", {"facing": "east"}, loot_marks(base=26))                 # #16
    w.set(14, -26, 23, "apoc_facility:first_aid_kit", {"facing": "south"}, loot_marks(base=24))             # #17
    for lx in (24, 30, 36, 42, 48):
        w.set(lx, -20, 38, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
        w.set(lx, -20, 50, "apoc_facility:cleanroom_light_panel", {"facing": "north", "state": "on"})

    # Vault #3: B2 Cryo Pathogen Synthesis Vault (tile_1_0_0: X=42..50, Y=-28..-21, Z=8..16, Red Keycard)
    w.build_locked_vault(42, -28, 8, 50, -21, 16)
    w.fill(42, -27, 17, 50, -27, 21, "apoc_facility:cleanroom_floor_tile")
    w.clear_air(42, -26, 17, 50, -22, 21)
    w.set(44, -25, 16, "apoc_facility:reinforced_viewport", {"facing": "south"})
    w.set(44, -25, 15, "apoc_facility:reinforced_viewport", {"facing": "south"})
    w.clear_air(46, -26, 16, 46, -25, 16)
    for dx in (45, 47):
        w.fill(dx, -26, 15, dx, -25, 15, "apoc_facility:reinforced_door_frame")
    w.set(46, -24, 15, "apoc_facility:reinforced_door_frame")
    w.place_door(46, -26, 15, "apoc_facility:blast_airlock_door", "south", hinge="left",
                 lock_categories=["apoc_facility:bunker_core"], lock_mode="keycard")
    w.place_reader(47, -25, 16, "south", ["apoc_facility:bunker_core"])
    w.set(45, -25, 14, "apoc_facility:emergency_exit_button", {"facing": "north", "powered": "false"})
    w.set(46, -23, 12, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
    w.set(44, -26, 10, "apoc_facility:medical_refrigerator", {"facing": "south"}, loot_marks(base=38, lock="apoc_facility:bunker_core"))  # L10
    w.set(45, -26, 10, "apoc_facility:pharmacy_glass_cabinet", {"facing": "south", "condition": "stocked"}, loot_marks(base=38, lock="apoc_facility:bunker_core"))  # L11
    w.set(48, -26, 10, "apoc_facility:transit_case", {"facing": "south"}, loot_marks(base=40, lock="apoc_facility:bunker_core"))          # L12
    w.set(48, -26, 13, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=36, lock="apoc_facility:bunker_core"))        # L13
    w.set(44, -26, 12, "apoc_facility:medical_refrigerator", {"facing": "east"}, loot_marks(base=38, lock="apoc_facility:bunker_core"))   # L14

    # Vault #4: B2 Zero-Point Bio-Containment Core (tile_0_0_1: X=8..18, Y=-28..-21, Z=44..54, Purple Keycard + Radiation)
    w.build_locked_vault(8, -28, 44, 18, -21, 54)
    w.fill(19, -27, 46, 20, -27, 52, "apoc_facility:cleanroom_floor_tile")
    w.clear_air(19, -26, 46, 20, -22, 52)
    w.set(18, -25, 47, "apoc_facility:reinforced_viewport", {"facing": "east"})
    w.set(17, -25, 47, "apoc_facility:reinforced_viewport", {"facing": "east"})
    w.set(19, -24, 48, "apoc_facility:military_sign", {"facing": "east", "symbol": "radiation"})
    w.set(19, -24, 50, "apoc_facility:hospital_wayfinding_sign", {"facing": "east", "symbol": "biohazard"})
    w.clear_air(18, -26, 49, 18, -25, 49)
    for dz in (48, 50):
        w.fill(17, -26, dz, 17, -25, dz, "apoc_facility:reinforced_door_frame")
    w.set(17, -24, 49, "apoc_facility:reinforced_door_frame")
    w.place_door(17, -26, 49, "apoc_facility:blast_airlock_door", "east", hinge="left",
                 lock_categories=["apoc_facility:magitech_containment"], lock_mode="keycard")
    w.place_reader(18, -25, 50, "east", ["apoc_facility:magitech_containment"])
    w.set(16, -25, 48, "apoc_facility:emergency_exit_button", {"facing": "west", "powered": "false"})
    w.set(13, -23, 49, "apoc_facility:cleanroom_light_panel", {"facing": "east", "state": "on"})
    w.place_specimen_tank(11, -26, 46, "south", state="on")
    w.place_specimen_tank(11, -26, 52, "north", state="on")
    # Invisible radiation zone embedded under inner floor slab (radius=10 covers Vault #4 cleanly)
    w.set(13, -29, 49, "apoc_facility:reinforced_bunker_concrete")
    w.set(13, -28, 49, "apoc_facility:radiation_source", {"waterlogged": "false"},
          {"id": "apoc_facility:radiation_source", "radius": 10, "strength": 10})
    w.set(10, -26, 49, "apoc_facility:transit_case", {"facing": "east"}, loot_marks(base=48, lock="apoc_facility:magitech_containment"))    # L15
    w.set(10, -26, 47, "apoc_facility:medical_refrigerator", {"facing": "east"}, loot_marks(base=46, lock="apoc_facility:magitech_containment"))  # L16
    w.set(10, -26, 51, "apoc_facility:pharmacy_glass_cabinet", {"facing": "east", "condition": "stocked"}, loot_marks(base=45, lock="apoc_facility:magitech_containment"))  # L17
    w.set(15, -26, 46, "apoc_facility:equipment_crate", {"facing": "south"}, loot_marks(base=48, lock="apoc_facility:magitech_containment"))  # L18
    w.set(15, -26, 52, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=50, lock="apoc_facility:magitech_containment"))     # L19

    # --- 5. Audit Global 64x46x64 World Before Jigsaw Slicing ------------------------------------------------
    unlocked_cnt, locked_cnt = w.audit(
        locked_seeds=[(46, -10, 11), (46, -10, 45), (46, -26, 12), (13, -26, 48)],
        entrance_seed=(13, 1, 27),
        unlocked_targets=[
            (11, 2, 13),    # Surface cover clinic
            (21, -10, 27),  # B1 stair base landing
            (16, -10, 24),  # B1 decon corridor
            (18, -10, 40),  # B1 microscopy lab
            (12, -10, 48),  # B1 medical isolation bay
            (48, -10, 24),  # B1 reagent storage approach
            (48, -10, 36),  # B1 serum wing
            (46, -10, 41),  # Outside B1 Vault #2
            (26, -26, 44),  # B2 specimen gallery west
            (40, -26, 44),  # B2 specimen gallery east
            (44, -21, 44),  # B2 overhead catwalk
            (48, -26, 22),  # B2 cryo synthesis approach
            (23, -26, 48),  # Outside B2 Vault #4
        ],
        allow_weapons=False,
        allow_radiation=True,
        hanging=2,
    )
    return w, (unlocked_cnt, locked_cnt)


def main() -> None:
    for variant in ("woodland", "desert"):
        world, counts = build_variant(variant)
        meta = export_jigsaw_tiles(
            world=world,
            active_tiles=ACTIVE_TILES,
            root_tile=(0, 2, 0),
            tile_bounds_fn=_tile_bounds,
            tile_of_fn=_tile_of,
            anchor_name="biolab_anchor",
            anchor_local_pos=(15, 2, 15),
            start_ground_level=2,
            struct_dir=STRUCT_BASE / variant,
            pool_dir=POOL_BASE / variant,
            processor_dir=PROCESSOR_BASE,
            pool_prefix=f"apoc_facility:bio_lab/{variant}",
            processor_prefix="apoc_facility:bio_lab",
            spawn_markers=SPAWN_MARKERS,
            nest_markers=NEST_MARKERS,
            surgery_beds=SURGERY_BEDS,
            ruin_breaches=3,
            write_pools_and_processors=True,
        )
        print(f"Bio-lab ({variant}): {len(meta)} tiles, containers={counts}")


if __name__ == "__main__":
    main()
