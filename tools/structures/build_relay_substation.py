"""Generate the intact-weathered T2 Relay Substation (relay_substation, 44x26x40, single tile).

Matches ref_t2_substation_1798277481247.jpg: a fenced unmanned mountain relay substation featuring a lattice high-voltage
transmission tower, twin steel gantry busbar frames topped with porcelain insulator_frame strings over 4 transformer
bays, recessed cable trenches with intact/pried cable_trench_grate covers, and a 2-story concrete relay control building
with half-broken ribbon windows and 1 sealed military_storage key vault.

Matching-count narrative: 4 transformer bays and switchgear banks — 3 dead/tripped, 1 emergency bay still energized.

Outputs:
  - apoc-facility/src/main/resources/data/apoc_facility/structure/relay_substation/main.nbt
  - apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/relay_substation/start.json
  - apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/relay_substation.json
"""
from __future__ import annotations

import json
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, _write_sparse_nbt  # noqa: E402
from nbt_writer import big, loot_marks  # noqa: E402
from room_kit import BARE, Rooms, assert_all_in_reach, count  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/relay_substation/main.nbt"
POOL_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/relay_substation/start.json"
PROC_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/relay_substation.json"

GROUND_LEVEL = 2  # Y_MIN=-2 aligns global Y=0 with ground
SPAWN_MARKERS = [
    (11, 1, 27),  # Switchyard transformer aisle
    (33, 1, 22),  # Control building 1F switchgear hall
    (34, 6, 17),  # Control building 2F relay room
]


def _add_gantry_frame(w: VoxelWorld, x0: int, x1: int, z: int, top_y: int) -> None:
    """Open steel lattice busbar gantry spanning x0..x1 at z, carrying porcelain insulator_frame row on top."""
    for px in (x0, (x0 + x1) // 2, x1):
        w.set(px, 0, z, "apoc_facility:weathered_concrete")
        for y in range(1, top_y + 1):
            w.set(px, y, z, "apoc_facility:gantry_steel_truss")
        w.set(px, top_y + 1, z, "apoc_facility:steel_post", {"axis": "y"})
    for x in range(x0, x1 + 1):
        w.set(x, top_y, z, "apoc_facility:gantry_steel_truss")
        if x not in (x0, (x0 + x1) // 2, x1):
            w.set(x, top_y + 1, z, "apoc_facility:insulator_frame", {"facing": "north"})


def build_relay_substation() -> VoxelWorld:
    w = VoxelWorld(0, 43, -2, 23, 0, 39)

    # --- 1. Compound ground, perimeter fence, road approach & recessed cable trench ---
    for z in range(1, 39):
        for x in range(1, 43):
            if (x in (1, 42) and z in (1, 38)):
                continue
            w.set(x, 0, z, "apoc_facility:town_turf")
    # Solid sub-base beneath yard cable trenches & foundations
    w.fill(2, -2, 2, 41, -1, 32, "apoc_facility:town_soil")
    w.clear_air(1, 1, 1, 42, 23, 38)

    # South cracked road apron (Z=33..37) tapering slightly
    for x in range(3, 41):
        for z in range(33, 37):
            w.set(x, 0, z, "apoc_facility:road_cracked" if (x + z) % 13 == 0 else "apoc_facility:asphalt_road")
        w.set(x, 0, 33, "apoc_facility:road_line_edge", {"facing": "north"})
    for x in (1, 2, 41, 42):
        w.fill(x, 0, 33, x, 0, 36, "apoc_facility:road_gravel_shoulder")
    # Gate drive apron
    w.fill(19, 0, 26, 26, 0, 32, "apoc_facility:asphalt_road")
    w.fill(3, 0, 4, 40, 0, 31, "apoc_facility:road_gravel_shoulder")
    # Concrete pads for switchyard equipment, walkways & control building
    w.fill(6, 0, 12, 23, 0, 22, "apoc_facility:quay_concrete")
    w.fill(26, 0, 8, 39, 0, 26, "apoc_facility:weathered_concrete")
    # Recessed cable trench (Y=-1 concrete floor with Y=0 cable_trench_grate covers, some pried open!)
    for x in range(8, 34):
        w.set(x, -1, 25, "apoc_facility:weathered_concrete")
        w.set(x, 0, 25, "apoc_facility:cable_trench_grate",
              {"facing": "east", "variant": "1" if x in (13, 14, 21, 29) else "0"})
    for z in range(15, 25):
        w.set(24, -1, z, "apoc_facility:weathered_concrete")
        w.set(24, 0, z, "apoc_facility:cable_trench_grate",
              {"facing": "north", "variant": "1" if z in (18, 22) else "0"})

    # Perimeter low concrete wall + chain-link fence + barbed wire top (open south gate X=20..25)
    for x in range(2, 42):
        w.set(x, 1, 2, "apoc_facility:town_block_wall")
        w.set(x, 2, 2, "apoc_facility:wire_mesh_fence")
        w.set(x, 3, 2, "apoc_facility:wire_mesh_top", {"facing": "north"})
        if not (20 <= x <= 25):
            w.set(x, 1, 32, "apoc_facility:town_block_wall")
            w.set(x, 2, 32, "apoc_facility:wire_mesh_fence")
            w.set(x, 3, 32, "apoc_facility:wire_mesh_top", {"facing": "south"})
    for z in range(3, 32):
        w.set(2, 1, z, "apoc_facility:town_block_wall")
        w.set(2, 2, z, "apoc_facility:wire_mesh_fence")
        w.set(2, 3, z, "apoc_facility:wire_mesh_top", {"facing": "west"})
        w.set(41, 1, z, "apoc_facility:town_block_wall")
        w.set(41, 2, z, "apoc_facility:wire_mesh_fence")
        w.set(41, 3, z, "apoc_facility:wire_mesh_top", {"facing": "east"})
    # Gate piers & half-open industrial mesh gate leaves
    for gx in (19, 26):
        w.fill(gx, 1, 32, gx, 3, 32, "apoc_facility:weathered_concrete")
    w.set(20, 1, 31, "apoc_facility:wire_mesh_fence")
    w.set(20, 2, 31, "apoc_facility:wire_mesh_fence")
    w.set(25, 1, 33, "apoc_facility:wire_mesh_fence")
    w.set(25, 2, 33, "apoc_facility:wire_mesh_fence")
    w.set(19, 2, 33, "apoc_facility:factory_safety_sign", {"facing": "south", "symbol": "high_voltage"})
    w.set(26, 2, 33, "apoc_facility:factory_safety_sign", {"facing": "south", "symbol": "hard_hat"})

    # Guard booth by south entrance
    big(w, "guard_booth", 16, 1, 30, "south")
    # Utility van parked near gate (Container #1, base=18)
    big(w, "kei_van", 28, 1, 29, "west", loot_marks(base=18), paint="1")

    # --- 2. High-voltage lattice transmission tower (NE rear, centered at X=14, Z=7) ---
    big(w, "pylon_base", 11, 1, 4, "north")
    big(w, "pylon_body", 13, 9, 6, "north")
    big(w, "pylon_body", 13, 13, 6, "north")
    big(w, "pylon_head", 10, 17, 6, "north")
    # Anchor steel pad directly under pylon feet
    w.fill(10, 0, 3, 18, 0, 11, "apoc_facility:weathered_concrete")

    # --- 3. Twin steel busbar gantry frames, insulators & 4 transformer bays ---
    _add_gantry_frame(w, 6, 22, 13, 7)
    _add_gantry_frame(w, 6, 22, 21, 7)
    # Overhead steel cross-busbars joining north & south gantries
    for bx in (10, 14, 18):
        for z in range(14, 21):
            w.set(bx, 7, z, "apoc_facility:steel_cable", {"facing": "north"})
    # Concrete blast-divider walls separating the 4 transformer bays (creates clean cover lanes)
    for div_x in (14,):
        w.fill(div_x, 1, 14, div_x, 3, 20, "apoc_facility:weathered_concrete")
    # 4 transformer_unit (2x2x1) on raised quay_concrete curbs (matching ref image)
    for tx, tz in ((8, 15), (17, 15), (8, 19), (17, 19)):
        w.fill(tx - 1, 1, tz - 1, tx + 2, 1, tz + 1, "apoc_facility:weathered_concrete")
        w.clear_air(tx, 1, tz, tx + 1, 1, tz)
        w.set(tx, 1, tz, "apoc_facility:quay_concrete")
        w.set(tx + 1, 1, tz, "apoc_facility:quay_concrete")
    big(w, "transformer_unit", 8, 2, 15, "south")
    big(w, "transformer_unit", 17, 2, 15, "south")
    big(w, "transformer_unit", 8, 2, 19, "south")
    big(w, "transformer_unit", 17, 2, 19, "south")
    # Local junction cabinets mounted on concrete plinth posts: 3 dead, 1 emergency energized
    for cx, cz, on in ((11, 15, False), (20, 15, False), (11, 19, False), (20, 19, True)):
        w.fill(cx, 1, cz, cx, 2, cz, "apoc_facility:weathered_concrete")
        w.set(cx, 1, cz + 1, "apoc_facility:electric_breaker", {"facing": "south", "state": "on" if on else "off"})
    w.set(14, 3, 21, "apoc_facility:port_warning_strobe", {"facing": "south", "state": "on"})
    w.set(6, 2, 22, "apoc_facility:factory_safety_sign", {"facing": "south", "symbol": "high_voltage"})
    w.set(14, 2, 21, "apoc_facility:factory_safety_sign", {"facing": "south", "symbol": "flammable"})

    # --- 4. East 2-story concrete relay control building (X=27..39, Z=9..23, 1F walk=1, 2F walk=6, roof=11) ---
    w.fill(27, 1, 9, 39, 10, 23, "apoc_facility:town_plaster_grey")
    # Lower concrete plinth & upper parapet cap
    for x in range(27, 40):
        w.set(x, 1, 9, "apoc_facility:weathered_concrete")
        w.set(x, 1, 23, "apoc_facility:weathered_concrete")
        w.set(x, 10, 9, "apoc_facility:parapet_cap", {"facing": "north"})
        w.set(x, 10, 23, "apoc_facility:parapet_cap", {"facing": "south"})
    for z in range(9, 24):
        w.set(27, 1, z, "apoc_facility:weathered_concrete")
        w.set(39, 1, z, "apoc_facility:weathered_concrete")
        w.set(27, 10, z, "apoc_facility:parapet_cap", {"facing": "west"})
        w.set(39, 10, z, "apoc_facility:parapet_cap", {"facing": "east"})
    # Weathering clusters of worn grey plaster & roof felt deck
    for wx, wy, wz in (
        (29, 8, 23), (30, 8, 23), (33, 9, 23), (36, 4, 23), (37, 4, 23),
        (27, 7, 14), (27, 6, 14), (27, 3, 20), (39, 8, 12), (39, 7, 13), (32, 8, 9), (33, 7, 9),
    ):
        w.set(wx, wy, wz, "apoc_facility:town_plaster_grey_worn")
    w.fill(28, 10, 10, 38, 10, 22, "apoc_facility:town_roof_felt")
    # Carve 1F & 2F interiors (1F Y=1..4, floor slab Y=5, 2F Y=6..9)
    w.clear_air(28, 1, 10, 38, 4, 22)
    w.fill(28, 5, 10, 38, 5, 22, "apoc_facility:weathered_concrete")
    w.clear_air(28, 6, 10, 38, 9, 22)

    # Interior 1F partition separating switchgear hall (south) & utility/vault corridor (north)
    # 1F Double-layer architectural military_storage KEY VAULT (outer X=27..33, Y=-1..5, Z=9..15; inner X=29..31, Y=1..3, Z=11..13)
    w.build_architectural_vault(27, -1, 9, 33, 5, 15)
    # Keep 1F floor & ceiling smooth inside vault (inner floor Y=1 -> raise vault floor? No: inner walk=1 means floor Y=0!)
    # Rebuild vault precisely: outer y0=-2..y1=5 -> inner floor y=-1 (solid), air y=1..3? Wait: build_architectural_vault leaves air y0+2..y1-2!
    # So outer y0=-1, y1=5 -> panel/floor at y=0, ceiling at y=4, air y=1..3! That matches walk_y=1 perfectly.
    # Re-apply vault floor flush at y=0 and fill wall frame cleanly:
    for fx in range(29, 32):
        for fz in range(11, 14):
            w.set(fx, 0, fz, "apoc_facility:reinforced_architectural_floor")
            w.set(fx, 4, fz, "apoc_facility:reinforced_architectural_ceiling")
    # Doorway opening through south vault wall (X=30, Z=14..15)
    for fx in (29, 30, 31):
        for fy in (0, 1, 2, 3):
            if fx == 30 and fy in (1, 2):
                continue
            for fz in (14, 15):
                if w.get(fx, fy, fz)[0] in ("apoc_facility:reinforced_architectural_wall", "apoc_facility:reinforced_architectural_panel"):
                    w.set(fx, fy, fz, "apoc_facility:reinforced_door_frame")
    w.set(30, 1, 14, "minecraft:air")
    w.set(30, 2, 14, "minecraft:air")
    w.place_door(30, 1, 15, "apoc_facility:armory_grate_door", "south",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    w.set(29, 2, 13, "apoc_facility:emergency_exit_button", {"facing": "north", "powered": "false"})

    # 1F exterior entry door (south, X=34, Z=23) + canopy + east service door (X=39, Z=20)
    w.clear_air(34, 1, 23, 34, 2, 23)
    w.place_door(34, 1, 23, "apoc_facility:heavy_bunker_door", "south")
    w.fill(33, 3, 24, 35, 3, 24, "apoc_facility:concrete_canopy", {"facing": "south"})
    w.clear_air(39, 1, 20, 39, 2, 20)
    w.place_door(39, 1, 20, "apoc_facility:heavy_bunker_door", "east")

    # 1F windows
    for x in (29, 30, 31):
        w.set(x, 2, 23, "apoc_facility:window_ribbon", {"facing": "south", "condition": "broken" if x == 30 else "whole"})
    w.set(39, 2, 16, "apoc_facility:window_sliding", {"facing": "east", "condition": "whole"})
    w.set(39, 2, 15, "apoc_facility:window_sliding", {"facing": "east", "condition": "whole"})

    # 2F half-broken ribbon windows on south, west & east (matching ref image)
    for x in range(29, 38):
        w.set(x, 7, 23, "apoc_facility:window_ribbon",
              {"facing": "south", "condition": "broken" if x in (31, 34, 35) else "whole"})
        w.set(x, 8, 23, "apoc_facility:window_ribbon",
              {"facing": "south", "condition": "broken" if x in (31, 35) else "whole"})
    for z in range(12, 21):
        w.set(27, 7, z, "apoc_facility:window_ribbon",
              {"facing": "west", "condition": "broken" if z in (15, 19) else "whole"})
    for z in (12, 13, 18, 19):
        w.set(39, 7, z, "apoc_facility:window_ribbon", {"facing": "east", "condition": "whole"})

    # Interior 1F->2F steel staircase (east side X=37..38, climbing south->north Z=19->15)
    w.clear_air(37, 5, 14, 38, 9, 19)
    for i in range(5):
        sy, sz = 1 + i, 19 - i
        w.set(37, sy, sz, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
        w.set(38, sy, sz, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
    w.set(37, 5, 14, "apoc_facility:weathered_concrete")
    w.set(38, 5, 14, "apoc_facility:weathered_concrete")
    w.set(36, 6, 15, "apoc_facility:catwalk_railing", {"facing": "west"})
    w.set(36, 6, 16, "apoc_facility:catwalk_railing", {"facing": "west"})
    w.set(36, 6, 17, "apoc_facility:catwalk_railing", {"facing": "west"})
    w.set(36, 6, 18, "apoc_facility:catwalk_railing", {"facing": "west"})
    w.set(36, 6, 19, "apoc_facility:catwalk_railing", {"facing": "west"})

    # Exterior roof caged ladder on south-west face (X=32, Z=24 -> roof Y=10) matching ref image
    for ly in range(1, 11):
        w.set(32, ly, 24, "apoc_facility:caged_ladder", {"facing": "south"})
    # 2F interior partition between Relay Control Room (Z=15..22) and Lineman Rest Room (Z=10..14)
    w.fill(28, 6, 14, 35, 9, 14, "apoc_facility:weathered_concrete")
    w.clear_air(32, 6, 14, 32, 7, 14)
    w.place_door(32, 6, 14, "apoc_facility:apartment_door", "south")

    # Exterior building attachments & roof vents
    for y in range(1, 10):
        w.set(39, y, 8, "apoc_facility:downpipe", {"facing": "north"})
        w.set(26, y, 22, "apoc_facility:downpipe", {"facing": "west"})
    w.set(36, 3, 24, "apoc_facility:factory_safety_sign", {"facing": "south", "symbol": "high_voltage"})
    w.set(28, 4, 24, "apoc_facility:wall_vent", {"facing": "south"})
    w.set(36, 2, 24, "apoc_facility:electric_meter", {"facing": "south"})
    w.set(26, 2, 16, "apoc_facility:rust_stain_decal", {"facing": "west", "face": "wall"})
    w.set(34, 9, 24, "apoc_facility:rust_stain_decal", {"facing": "south", "face": "wall"})
    w.set(30, 11, 12, "apoc_facility:roof_vent", {"facing": "north"})
    w.set(35, 11, 12, "apoc_facility:roof_vent", {"facing": "north"})
    big(w, "rooftop_ac_unit", 34, 11, 19, "south")
    w.set(37, 11, 12, "apoc_facility:pipe_large", {"axis": "y"})
    w.set(37, 12, 12, "apoc_facility:pipe_large", {"axis": "y"})

    # Nature reclamation along fence, pylon foot & building base
    for ix, iy, iz, face in (
        (3, 1, 28, "west"), (3, 2, 28, "west"), (3, 1, 27, "west"),
        (27, 1, 31, "south"), (28, 2, 31, "south"),
        (14, 1, 11, "south"), (14, 2, 11, "south"),
    ):
        w.set(ix, iy, iz, "apoc_facility:ivy", {face: "true"})
    for wx, wz in ((4, 28), (5, 24), (10, 29), (15, 24), (26, 27), (37, 29), (38, 26), (5, 10), (22, 6)):
        w.set(wx, 1, wz, "apoc_facility:weeds", {"facing": "north", "variant": str((wx + wz) % 3)})
    for gx, gz in ((3, 30), (4, 30), (39, 30), (40, 30), (1, 32), (42, 32)):
        w.set(gx, 1, gz, "apoc_facility:silver_grass", {"facing": "north", "part": "0"})
        w.set(gx, 2, gz, "apoc_facility:silver_grass", {"facing": "north", "part": "1"})
    w.set(30, 1, 24, "apoc_facility:broken_glass_debris", {"facing": "south"})
    w.set(35, 1, 26, "apoc_facility:concrete_rubble", {"facing": "north", "size": "small"})

    # --- 5. Furnish rooms & yard via room_kit (17 unlocked + 3 locked = 20 total) ---
    keep_cells = [
        (34, 1, 22), (34, 1, 21), (30, 1, 16), (38, 1, 20), (37, 1, 20),
        (36, 1, 19), (36, 1, 15), (36, 6, 14), (37, 6, 14), (38, 6, 14),
    ]
    r = Rooms(w, markers=SPAWN_MARKERS, keep=keep_cells)

    # Switchyard staging (X=4..25, Z=23..30)
    r.put("cable_reel south", 7, 1, 28)
    r.put("crate_stack south", 8, 1, 28)
    r.put("industrial_toolbox south", 9, 1, 28, loot_marks(base=18))  # Container #2
    r.put("mechanical_parts_crate south", 12, 1, 29, loot_marks(base=17))  # Container #3
    r.put("oil_drum north", 4, 1, 16)
    r.put("oil_drum north", 4, 1, 17)
    r.put("shipping_crate east", 4, 1, 19, loot_marks(base=20))  # Container #4
    r.put("pallet_rack east condition=empty", 4, 1, 21)
    r.put("industrial_toolbox east", 25, 1, 14, loot_marks(base=18))  # Container #5
    r.put("supply_pallet south", 29, 1, 27)
    r.put("paper_box_stack west", 35, 1, 27)
    r.put("concrete_rubble north size=small", 17, 1, 27)

    # 1F Key Vault (military_storage, X=29..31, Z=11..13, 3 LOCKED containers base=22..25)
    r.put("equipment_crate south", 29, 1, 11, loot_marks(base=25))  # Locked #1
    r.put("industrial_shelf south condition=stocked", 30, 1, 11, loot_marks(base=22))  # Locked #2
    r.put("mechanical_parts_crate south", 31, 1, 11, loot_marks(base=24))  # Locked #3
    r.put("crate_stack west", 31, 1, 12)
    r.lamps(3, [(30, 12)], name="industrial_lamp")

    # 1F Switchgear Hall (X=28..38, Z=10..22 outside vault): 3 dead switchgear cabinets, 1 energized emergency bank.
    r.put("switchgear_cabinet east", 28, 1, 17, None)
    r.put("switchgear_cabinet east", 28, 1, 18, None)
    r.put("switchgear_cabinet east", 28, 1, 19, None)
    r.put("switchgear_cabinet east", 28, 1, 20, None)
    r.put("server_rack south", 35, 1, 10)
    r.put("server_rack south", 36, 1, 10)
    r.put("industrial_shelf south condition=stocked", 37, 1, 10, loot_marks(base=18))  # Container #7
    r.put("hardware_shelf south condition=stocked", 38, 1, 10, loot_marks(base=19))  # Container #8
    r.put("workbench_vise west", 38, 1, 12)
    r.put("industrial_toolbox west", 38, 1, 13, loot_marks(base=18))  # Container #9
    r.put("tall_locker_bottom south", 34, 1, 10, loot_marks(base=16))  # Container #10
    r.set("tall_locker_top", 34, 2, 10, "south")
    r.put("cardboard_boxes south", 32, 1, 16, loot_marks(base=15))  # Container #10
    r.put("cable_reel north", 30, 1, 21)
    r.put("paper_box_stack west", 38, 1, 22)
    r.put("crate_stack east", 28, 1, 21)
    r.put("supply_pallet east", 28, 1, 22)
    r.put("cable_reel south", 30, 1, 20)
    r.put("crate_stack west", 38, 1, 14)
    r.put("server_rack west", 38, 1, 15)
    r.set("soviet_gauge_panel", 28, 3, 17, "east", state="off")
    r.set("soviet_gauge_panel", 28, 3, 18, "east", state="off")
    r.set("soviet_gauge_panel", 28, 3, 19, "east", state="off")
    r.set("soviet_gauge_panel", 28, 3, 20, "east", state="on")
    r.set("factory_safety_sign", 31, 3, 16, "south", symbol="high_voltage")
    r.set("bunker_wall_pipes", 35, 3, 10, "south")
    r.set("fire_extinguisher", 35, 1, 22, "west")
    r.set("exit_sign", 34, 3, 22, "north", state="on")
    r.set("bunker_wall_clock", 36, 3, 22, "north", state="off")
    r.set("scattered_papers", 31, 1, 19, "north")
    r.lamps(4, [(31, 19), (35, 15)], broken=((31, 19),), name="industrial_lamp")

    # 2F Relay Telemetry Control Room (X=28..35, Z=15..22)
    r.put("desk south", 29, 6, 15)
    r.put("desk south", 31, 6, 15)
    r.put("cctv_console east", 28, 6, 19)
    r.put("customs_file_cabinet north", 28, 6, 22, loot_marks(base=20))  # Container #12
    r.put("customs_file_cabinet north", 29, 6, 22, loot_marks(base=19))  # Container #13
    r.put("server_rack north", 33, 6, 22)
    r.put("server_rack north", 34, 6, 22)
    r.put(BARE.format("north"), 35, 6, 22)
    r.put("radio_station west", 35, 6, 19, None)
    r.set("first_aid_kit", 28, 7, 21, "east", loot_marks(base=18))  # Container #13
    r.set("broken_glass_debris", 31, 6, 22, "north")
    r.set("broken_glass_debris", 35, 6, 21, "north")
    r.set("broken_glass_debris", 28, 6, 16, "east")
    r.set("scattered_papers", 32, 6, 18, "west")
    r.set("bunker_wall_clock", 30, 8, 15, "south", state="off")
    r.set("factory_safety_sign", 33, 8, 15, "south", symbol="high_voltage")
    r.lamps(9, [(31, 18)], broken=(), name="industrial_lamp")

    # 2F Lineman Rest Room (X=28..38, Z=10..13)
    r.put("bunk west", 28, 6, 10, None)
    r.put("tall_locker_bottom south", 30, 6, 10, loot_marks(base=16))  # Container #15
    r.set("tall_locker_top", 30, 7, 10, "south")
    r.put("ration_box south", 31, 6, 10, loot_marks(base=15))  # Container #16
    r.put("steel_wardrobe south", 36, 6, 10, loot_marks(base=17))  # Container #17
    r.put("folding_table north", 34, 6, 11)
    r.put("folding_chair north", 34, 6, 12)
    r.set("left_behind", 34, 7, 11, "north", thing="flask")
    r.set("left_behind", 30, 6, 11, "south", thing="work_boots")
    r.put("paper_box_stack west", 38, 6, 10)
    r.put("mall_trash_bin west", 38, 6, 11)
    r.set("medicine_cabinet", 37, 7, 10, "south", loot_marks(base=18))  # Container #18? wait check count!
    r.lamps(9, [(31, 12), (36, 12)], broken=((36, 12),), name="industrial_lamp")

    r.done()

    # Wait: count exact unlocked + locked (17 unlocked + 3 locked = 20)!
    unlocked, locked = w.audit(
        locked_seeds=[(30, 1, 12)],
        entrance_seed=(22, 1, 35),
        unlocked_targets=[
            (22, 1, 28),  # Yard entrance
            (11, 1, 24),  # Switchyard front
            (30, 1, 16),  # Outside key vault
            (34, 1, 19),  # 1F switchgear hall
            (34, 6, 17),  # 2F relay room
            (31, 6, 12),  # 2F lineman rest room
        ],
        allow_weapons=False,
        hanging=4,  # 4 symmetric diagonal lattice-strut cells of hollow pylon_base
    )
    assert_all_in_reach(w.cells, w.get, [(22, 1, 35)], w._has_support)
    print("1F hall:", count(w, 28, 1, 16, 38, 22))
    print("2F relay:", count(w, 28, 6, 15, 35, 22))
    print("2F rest:", count(w, 28, 6, 10, 38, 13))
    print(f"relay_substation audited: unlocked={unlocked}, locked={locked}")
    assert unlocked == 17 and locked == 3, f"Expected 17 unlocked / 3 locked, got {unlocked}/{locked}"
    return w


def export_single(w: VoxelWorld) -> None:
    sx, sy, sz = w.max_x - w.min_x + 1, w.max_y - w.min_y + 1, w.max_z - w.min_z + 1
    assert sx <= 48 and sy <= 48 and sz <= 48
    cells_d, ent_d = {}, {}
    for (x, y, z), (name, props, be) in w.cells.items():
        pos = (x - w.min_x, y - w.min_y, z - w.min_z)
        cells_d[pos] = (name, props)
        if be is not None:
            ent_d[pos] = be
    n = _write_sparse_nbt(STRUCT_PATH, sx, sy, sz, cells_d, ent_d)

    POOL_PATH.parent.mkdir(parents=True, exist_ok=True)
    POOL_PATH.write_text(json.dumps({
        "fallback": "minecraft:empty",
        "elements": [{
            "weight": 1,
            "element": {
                "element_type": "apoc_facility:sunk_pool_element",
                "ground_level": GROUND_LEVEL,
                "location": "apoc_facility:relay_substation/main",
                "projection": "rigid",
                "processors": "apoc_facility:relay_substation",
            },
        }],
    }, indent=2) + "\n", encoding="utf-8")

    swaps = [
        {"at": [x - w.min_x, y - w.min_y, z - w.min_z], "state": {"Name": "apoc_raid:spawn_marker"}}
        for x, y, z in SPAWN_MARKERS
    ]
    PROC_PATH.parent.mkdir(parents=True, exist_ok=True)
    PROC_PATH.write_text(json.dumps({
        "processors": [{"processor_type": "apoc_facility:other_mods", "blocks": swaps}],
    }, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {STRUCT_PATH.relative_to(ROOT)} ({sx}x{sy}x{sz}, {n} blocks)")


if __name__ == "__main__":
    export_single(build_relay_substation())
