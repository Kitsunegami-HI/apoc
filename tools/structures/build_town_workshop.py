"""Generate the intact-weathered T1 Suburban Town Workshop (town_workshop, 36x16x32, single tile).

Matches ref_t1_town_workshop_1798277486330.jpg: a blue/rust corrugated-steel roadside machine shop with a low-pitch
red tin gable roof, lean-to peeling plaster office, bent west roller shutter & open east bay, roadside utility pole,
and parked kei_truck. Zero locked rooms, zero desert variants, zero procedural ruin breaches.

Matching-count narrative (no blood, no notes): 1 parked kei_truck, 2 worker lockers with 2 pairs of work_boots, and
1 half-eaten lunch_box left by the desk.

Outputs:
  - apoc-facility/src/main/resources/data/apoc_facility/structure/town_workshop/main.nbt
  - apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/town_workshop/start.json
  - apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/town_workshop.json
"""
from __future__ import annotations

import json
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, _write_sparse_nbt  # noqa: E402
from nbt_writer import big, loot_marks  # noqa: E402
from room_kit import BARE, FALLEN, Rooms, assert_all_in_reach, count  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/town_workshop/main.nbt"
POOL_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/town_workshop/start.json"
PROC_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/town_workshop.json"

SPAWN_MARKERS = [
    (11, 1, 16),  # Inside west machine bay, out of direct east-bay sightline
    (22, 1, 3),   # Rear service yard beside generator
]


def _set_gable_roof(w: VoxelWorld) -> None:
    """Shallow low-pitch roof_tin_red gable over X=5..24, Z=5..20 (ridge Z=12..13, eaves Y=7, peak Y=10)."""
    # Walls under slope rise to meet the roof solidly (zero underside stair teeth exposed)
    for x in range(6, 24):
        for z in range(6, 20):
            dist = min(z - 6, 19 - z)
            # Ridge at Z=12..13 reaches dist=6; shallow rise: 0..1 -> Y=7, 2..3 -> Y=8, 4..5 -> Y=9, 6 -> Y=10
            if x in (6, 23):
                top_y = 7 + (dist // 2)
                for y in range(7, top_y + 1):
                    w.set(x, y, z, "apoc_facility:town_corrugated_blue")
    for z in range(5, 21):
        # Symmetric shallow pitch from eaves Z=5,20 (Y=7.5) to ridge Z=12,13 (Y=10.5)
        if z in (5, 20):
            y, kind, t = 7, "slab", "top"
        elif z in (6, 19):
            y, kind, t = 8, "slab", "bottom"
        elif z in (7, 18):
            y, kind, t = 8, "slab", "top"
        elif z in (8, 17):
            y, kind, t = 9, "slab", "bottom"
        elif z in (9, 16):
            y, kind, t = 9, "slab", "top"
        elif z in (10, 15):
            y, kind, t = 10, "slab", "bottom"
        elif z in (11, 14):
            y, kind, t = 10, "slab", "top"
        else:
            y, kind, t = 10, "full", "top"
        for x in range(5, 25):
            if kind == "full":
                w.set(x, y, z, "apoc_facility:roof_tin_red")
            else:
                w.set(x, y, z, "apoc_facility:roof_tin_red_slab", {"type": t, "waterlogged": "false"})
    # Solid fascia cap closing the east/west overhanging barge ends so nothing floats visually
    for x in (5, 24):
        for z in (6, 19):
            w.set(x, 7, z, "apoc_facility:roof_tin_red_slab", {"type": "top", "waterlogged": "false"})


def build_town_workshop() -> VoxelWorld:
    w = VoxelWorld(0, 35, 0, 15, 0, 31)

    # --- 1. Ground apron, tapering roadside asphalt, gutters & rear yard (Y=0) ---
    # Natural soil/turf base inside the active footprint (outer margins remain structure_void)
    for z in range(1, 31):
        for x in range(1, 35):
            if (x in (1, 34) and z in (1, 2, 29, 30)) or (x in (2, 33) and z in (1, 30)):
                continue
            w.set(x, 0, z, "apoc_facility:town_turf")
    w.clear_air(2, 1, 2, 33, 14, 29)

    # South cracked asphalt road (Z=24..28) tapering to gravel ruts at X=1..3 & X=32..34
    for x in range(4, 32):
        for z in range(25, 29):
            block = "apoc_facility:asphalt_road"
            if (x, z) in ((7, 27), (14, 26), (19, 28), (27, 26)):
                block = "apoc_facility:road_cracked"
            elif (x, z) in ((11, 25), (23, 27)):
                block = "apoc_facility:road_patched"
            w.set(x, 0, z, block)
        if x % 3 != 0:
            w.set(x, 0, 27, "apoc_facility:road_line_dashed", {"facing": "east"})
        w.set(x, 0, 25, "apoc_facility:road_line_edge", {"facing": "north"})
        w.set(x, 0, 24, "apoc_facility:gutter_grate" if x % 2 == 0 else "apoc_facility:road_curb",
              {"facing": "north"} if x % 2 else None)
    for x in (1, 2, 3, 32, 33, 34):
        w.set(x, 0, 26, "apoc_facility:road_gravel_shoulder")
        w.set(x, 0, 27, "apoc_facility:asphalt_road" if x in (3, 32) else "apoc_facility:road_gravel_shoulder")
        w.set(x, 0, 28, "apoc_facility:town_soil" if x in (1, 34) else "apoc_facility:road_gravel_shoulder")

    # Forecourt concrete apron (Z=19..23) & workshop concrete slab (X=6..23, Z=6..19)
    w.fill(4, 0, 19, 31, 0, 23, "apoc_facility:quay_concrete")
    for px, pz in ((4, 22), (5, 23), (30, 22), (31, 23), (14, 23), (25, 20)):
        w.set(px, 0, pz, "apoc_facility:road_cracked")
    w.fill(6, 0, 6, 23, 0, 19, "apoc_facility:quay_concrete")
    # Recessed cable/drain trench inside workshop floor (safe solid collision)
    for x in range(8, 17):
        w.set(x, 0, 14, "apoc_facility:cable_trench_grate", {"facing": "east", "variant": "1" if x in (12, 13) else "0"})
    # Rear yard gravel + concrete pad for generator
    w.fill(6, 0, 2, 30, 0, 5, "apoc_facility:road_gravel_shoulder")
    w.fill(18, 0, 2, 24, 0, 4, "apoc_facility:weathered_concrete")
    # Office floor (X=24..30, Z=8..18)
    w.fill(24, 0, 8, 30, 0, 18, "apoc_facility:quay_concrete")

    # --- 2. Main corrugated-steel workshop shell (X=6..23, Z=6..19, Y=1..7) ---
    w.fill(6, 1, 6, 23, 7, 19, "apoc_facility:town_corrugated_blue")
    # Concrete block plinth course along bottom meter (matching ref image)
    for x in range(6, 24):
        w.set(x, 1, 6, "apoc_facility:town_block_wall")
        w.set(x, 1, 19, "apoc_facility:town_block_wall")
    for z in range(6, 20):
        w.set(6, 1, z, "apoc_facility:town_block_wall")
        w.set(23, 1, z, "apoc_facility:town_block_wall")
    # Hand-authored weathered rust patches in small vertical clusters (under eaves & near corners)
    for rx, ry, rz in (
        (6, 6, 8), (6, 5, 8), (6, 6, 15), (6, 5, 16), (6, 2, 18),
        (8, 6, 19), (14, 6, 19), (21, 6, 19), (21, 5, 19), (22, 2, 19),
        (10, 6, 6), (11, 5, 6), (17, 6, 6), (23, 6, 10), (23, 6, 16),
    ):
        w.set(rx, ry, rz, "apoc_facility:town_corrugated_rust")
    # Carve workshop interior up to shallow roof underside
    w.clear_air(7, 1, 7, 22, 7, 18)
    for z in range(8, 18):
        dist = min(z - 6, 19 - z)
        top_air = 7 + (dist // 2) - 1
        if top_air >= 8:
            w.clear_air(7, 8, z, 22, top_air, z)

    # Roof & eaves
    _set_gable_roof(w)

    # Clerestory sawtooth skylight ribbons on north upper wall & east gable above office lean-to
    for x in range(8, 21):
        w.set(x, 5, 6, "apoc_facility:sawtooth_skylight", {"facing": "north", "condition": "broken" if x == 14 else "whole"})
    for z in range(9, 17):
        w.set(23, 6, z, "apoc_facility:sawtooth_skylight", {"facing": "east", "condition": "broken" if z == 13 else "whole"})

    # South roller-shutter bays (west bent X=9..12, east open X=16..19) + projecting hoods
    w.clear_air(9, 1, 19, 12, 4, 19)
    w.clear_air(16, 1, 19, 19, 4, 19)
    for x in range(9, 13):
        w.set(x, 3, 19, "apoc_facility:roller_shutter", {"facing": "south", "state": "bent"})
        w.set(x, 4, 19, "apoc_facility:roller_shutter", {"facing": "south", "state": "closed"})
        w.set(x, 5, 20, "apoc_facility:weathered_concrete_slab", {"type": "bottom", "waterlogged": "false"})
    for x in range(16, 20):
        w.set(x, 4, 19, "apoc_facility:roller_shutter", {"facing": "south", "state": "open"})
        w.set(x, 5, 20, "apoc_facility:weathered_concrete_slab", {"type": "bottom", "waterlogged": "false"})
    # Guard pipes at open bay jambs
    for gx in (8, 13, 15, 20):
        w.set(gx, 1, 20, "apoc_facility:guard_pipe", {"facing": "south"})

    # Workshop side/back openings & doors
    w.fill(6, 2, 13, 6, 3, 15, "apoc_facility:window_sliding", {"facing": "west", "condition": "whole"})
    w.set(6, 2, 14, "apoc_facility:window_sliding", {"facing": "west", "condition": "broken"})
    w.fill(10, 2, 6, 12, 3, 6, "apoc_facility:window_sliding", {"facing": "north", "condition": "whole"})
    w.set(11, 2, 6, "apoc_facility:window_sliding", {"facing": "north", "condition": "broken"})
    w.clear_air(19, 1, 6, 19, 2, 6)
    w.place_door(19, 1, 6, "apoc_facility:heavy_bunker_door", "north")
    w.clear_air(23, 1, 12, 23, 2, 12)
    w.place_door(23, 1, 12, "apoc_facility:sliding_door_wood", "east")

    # Overhead steel beam carrying chain hoist across main bay + purlins supporting high-bay lamps
    for x in range(7, 23):
        w.set(x, 6, 13, "apoc_facility:gantry_steel_truss")
        w.set(x, 7, 9, "apoc_facility:gantry_steel_truss")
        w.set(x, 7, 16, "apoc_facility:gantry_steel_truss")

    # --- 3. East lean-to peeling plaster office & locker annex (X=24..30, Z=8..18, Y=1..4) ---
    w.fill(24, 1, 8, 30, 4, 18, "apoc_facility:town_plaster_white")
    w.clear_air(24, 1, 9, 29, 3, 17)
    # Peeling plaster clusters along wall base & window edges
    for px, py, pz in (
        (25, 1, 18), (26, 1, 18), (28, 1, 18), (29, 2, 18), (29, 1, 18),
        (30, 1, 16), (30, 2, 16), (30, 1, 10), (30, 3, 9), (26, 2, 8), (27, 1, 8),
    ):
        w.set(px, py, pz, "apoc_facility:town_plaster_white_worn")
    # Lean-to shallow roof sloping west->east (Y=5 -> Y=4)
    for x in range(24, 32):
        if x <= 26:
            y, t = 5, "bottom"
        elif x <= 28:
            y, t = 4, "top"
        else:
            y, t = 4, "top"
        for z in range(7, 20):
            w.set(x, y, z, "apoc_facility:roof_tin_red_slab", {"type": t, "waterlogged": "false"})
    # Keep head height inside office comfortable (Y=1..3 clear, Y=4 ceiling slab at top)
    w.fill(24, 4, 9, 29, 4, 17, "apoc_facility:acoustic_ceiling_tile")
    # Office windows & east entry door
    w.set(26, 2, 18, "apoc_facility:window_sliding", {"facing": "south", "condition": "whole"})
    w.set(27, 2, 18, "apoc_facility:window_sliding", {"facing": "south", "condition": "broken"})
    w.set(26, 3, 18, "apoc_facility:window_sliding", {"facing": "south", "condition": "whole"})
    w.set(27, 3, 18, "apoc_facility:window_sliding", {"facing": "south", "condition": "whole"})
    w.set(30, 2, 14, "apoc_facility:window_sliding", {"facing": "east", "condition": "whole"})
    w.set(30, 2, 15, "apoc_facility:window_sliding", {"facing": "east", "condition": "whole"})
    w.clear_air(30, 1, 11, 30, 2, 11)
    w.place_door(30, 1, 11, "apoc_facility:apartment_door", "east")

    # --- 4. Rear yard fence & utility pole ---
    for x in range(6, 31):
        w.set(x, 1, 1, "apoc_facility:wire_mesh_fence")
        w.set(x, 2, 1, "apoc_facility:wire_mesh_top", {"facing": "north"})
    for z in range(2, 6):
        w.set(6, 1, z, "apoc_facility:wire_mesh_fence")
        w.set(30, 1, z, "apoc_facility:wire_mesh_fence")
    w.set(30, 1, 6, "apoc_facility:wire_mesh_fence")
    w.set(30, 1, 7, "apoc_facility:wire_mesh_fence")

    # Roadside concrete utility pole + transformer (matching ref image left side)
    w.set(3, 1, 23, "apoc_facility:utility_pole_base", {"facing": "east", "band": "true"})
    for y in range(2, 11):
        w.set(3, y, 23, "apoc_facility:utility_pole", {"facing": "east", "sheet": "1" if y == 3 else "0"})
    w.set(3, 11, 23, "apoc_facility:utility_pole_arms", {"facing": "east"})
    w.set(3, 9, 22, "apoc_facility:utility_pole_transformer", {"facing": "north"})
    w.set(4, 10, 23, "apoc_facility:service_drop", {"facing": "east"})
    w.set(5, 10, 23, "apoc_facility:service_drop", {"facing": "east"})

    # Parked kei_truck (Container #1, base=16) right outside bent west bay
    big(w, "kei_truck", 8, 1, 22, "west", loot_marks(base=16), paint="0")

    # --- 5. Exterior wall details, rust stains, downpipes & natural reclamation ---
    for y in range(1, 7):
        w.set(5, y, 19, "apoc_facility:downpipe", {"facing": "west"})
        w.set(24, y, 6, "apoc_facility:downpipe", {"facing": "east"})
    w.set(23, 2, 19, "apoc_facility:electric_meter", {"facing": "south"})
    w.set(31, 1, 15, "apoc_facility:window_box_ac", {"facing": "east"})
    w.set(31, 1, 10, "apoc_facility:gas_meter", {"facing": "east"})
    w.set(5, 4, 11, "apoc_facility:wall_vent", {"facing": "west"})
    w.set(14, 4, 20, "apoc_facility:factory_safety_sign", {"facing": "south", "symbol": "hard_hat"})
    w.set(21, 3, 20, "apoc_facility:factory_safety_sign", {"facing": "south", "symbol": "high_voltage"})
    w.set(29, 3, 19, "apoc_facility:rust_stain_decal", {"facing": "south", "face": "wall"})
    w.set(7, 3, 20, "apoc_facility:rust_stain_decal", {"facing": "south", "face": "wall"})
    w.set(5, 2, 10, "apoc_facility:wall_vent", {"facing": "west"})
    w.set(16, 4, 5, "apoc_facility:wall_vent", {"facing": "north"})

    # Exterior nature reclamation along foundations & shoulders (never on asphalt lane)
    for ix, iy, iz, face in (
        (5, 1, 18, "east"), (5, 2, 18, "east"), (5, 3, 17, "east"), (5, 1, 17, "east"),
        (22, 1, 20, "north"), (22, 2, 20, "north"),
        (10, 1, 5, "south"), (11, 2, 5, "south"),
    ):
        w.set(ix, iy, iz, "apoc_facility:ivy", {face: "true"})
    for hx, hz, face in ((7, 20, "south"), (21, 20, "south"), (24, 5, "north")):
        w.set(hx, 6, hz, "apoc_facility:ivy_hanging", {"facing": face})
    for gx, gz in ((2, 24), (3, 24), (32, 24), (33, 24), (4, 15), (4, 9), (32, 12)):
        w.set(gx, 1, gz, "apoc_facility:silver_grass", {"facing": "north", "part": "0"})
        w.set(gx, 2, gz, "apoc_facility:silver_grass", {"facing": "north", "part": "1"})
    for wx, wz in ((5, 15), (5, 12), (25, 23), (28, 22), (31, 19), (7, 4), (15, 2), (28, 3)):
        w.set(wx, 1, wz, "apoc_facility:weeds", {"facing": "north", "variant": str((wx + wz) % 3)})
    w.set(27, 1, 19, "apoc_facility:broken_glass_debris", {"facing": "south"})
    w.set(31, 1, 18, "apoc_facility:concrete_rubble", {"facing": "east", "size": "small"})
    w.set(14, 1, 24, "apoc_facility:leaf_litter", {"facing": "north"})
    w.set(22, 1, 22, "apoc_facility:moss_carpet_patch", {"facing": "north"})

    # --- 6. Furnish interior rooms & rear yard via room_kit (exact 12 searchable containers total) ---
    keep_cells = (
        [(x, 1, 18) for x in range(9, 13)]
        + [(x, 1, 18) for x in range(16, 20)]
        + [(x, 1, 17) for x in range(16, 20)]
        + [(17, 1, 13), (18, 1, 13)]  # open clearance beneath chain hoist
    )
    r = Rooms(w, markers=SPAWN_MARKERS, keep=keep_cells)

    # Workshop main bay (X=7..22, Z=7..18): family machine shop mid-shift, lathe facing the daylight.
    r.put("industrial_lathe south", 12, 1, 8)            # occupies (11..12, 1..2, 8)
    r.put("industrial_lathe east", 8, 1, 10)             # occupies (8, 1..2, 10..11)
    r.put("industrial_toolbox south", 14, 1, 7, loot_marks(base=18))  # Container #2
    r.put("workbench_vise east", 7, 1, 12)
    r.put("mechanical_parts_crate east", 7, 1, 13, loot_marks(base=17))  # Container #3
    r.put("conveyor_belt east", 15, 1, 10)
    r.put("conveyor_belt east", 16, 1, 10)
    r.put("conveyor_belt east", 17, 1, 10)
    r.put("crate_stack south", 17, 1, 11)                # half-finished casing staging
    r.put("industrial_shelf south condition=stocked", 16, 1, 7, loot_marks(base=15))  # Container #4
    r.put(BARE.format("south") + " x2", 17, 1, 7)
    r.put(FALLEN.format("north"), 15, 1, 18)
    r.put("hardware_shelf east condition=stocked", 7, 1, 16, loot_marks(base=16))  # Container #5
    r.put("cable_reel north", 8, 1, 17)
    r.put("cardboard_boxes east", 7, 1, 18, loot_marks(base=14))  # Container #6
    r.put("oil_drum north", 22, 1, 7)
    r.put("oil_drum north", 21, 1, 7)
    r.put("shipping_crate west", 22, 1, 9, loot_marks(base=19))  # Container #7
    r.put("supply_pallet west", 22, 1, 10)
    r.put("crate_stack west x2", 22, 1, 16)
    r.put("paper_box_stack west", 22, 1, 17)
    r.put("crate_stack east", 10, 1, 7)
    r.put("oil_drum north", 11, 1, 7)
    r.put("supply_pallet south", 12, 1, 7)
    r.put("crate_stack south", 13, 1, 11)
    r.put("supply_pallet north", 21, 1, 12)
    r.put("paper_box_stack south", 8, 1, 7)
    r.put("crate_stack west", 22, 1, 11)
    r.put("folding_table north", 20, 1, 17)
    r.put("folding_chair north", 20, 1, 18)
    r.put("fuel_jerrycan west", 22, 1, 14)
    # Chain hoist hanging from steel truss
    r.set("chain_hoist", 17, 5, 13, "south")
    # Wall props & upper-wall clutter (nothing on windows)
    r.set("factory_safety_sign", 18, 3, 7, "south", symbol="overhead_crane")
    r.set("factory_safety_sign", 22, 3, 14, "west", symbol="high_voltage")
    r.set("electric_breaker", 22, 2, 15, "west", state="off")
    r.set("bunker_wall_pipes", 13, 3, 7, "south")
    r.set("bunker_wall_pipes", 14, 3, 7, "south")
    r.set("bunker_wall_clock", 15, 4, 7, "south", state="off")
    r.set("fire_extinguisher", 21, 1, 18, "north")
    r.set("soviet_gauge_panel", 7, 3, 9, "east", state="off")
    r.set("bunker_wall_pipes", 7, 3, 8, "east")
    # Ground clutter sourced from broken skylights & rolling shutter dirt
    r.set("leaf_litter", 14, 1, 8, "north")
    r.set("moss_carpet_patch", 13, 1, 8, "north")
    r.set("broken_glass_debris", 11, 1, 9, "south")
    r.set("broken_glass_debris", 7, 1, 14, "east")
    r.set("scattered_papers", 19, 1, 16, "north")
    r.set("rust_stain_decal", 12, 1, 11, "north", face="floor")
    # Overhead workshop lighting (front warm-lit, mid broken, far bay off)
    r.set("high_bay_lamp", 18, 6, 16, "north", state="on")
    r.set("high_bay_lamp", 11, 6, 16, "north", state="broken")
    r.set("high_bay_lamp", 11, 6, 9, "north", state="off")
    r.set("high_bay_lamp", 18, 6, 9, "north", state="broken")

    # East lean-to office & locker nook (X=24..29, Z=9..17): 2 lockers, 2 pairs of work boots, 1 lunch box left behind.
    r.put("tall_locker_bottom south", 24, 1, 9, loot_marks(base=15))  # Container #9
    r.set("tall_locker_top", 24, 2, 9, "south")
    r.put("tall_locker_bottom south", 25, 1, 9, loot_marks(base=16))  # Container #10
    r.set("tall_locker_top", 25, 2, 9, "south")
    r.set("left_behind", 24, 1, 10, "south", thing="work_boots")
    r.set("left_behind", 25, 1, 10, "south", thing="work_boots")
    r.put("customs_file_cabinet south", 27, 1, 9, loot_marks(base=20))  # Container #11
    r.set("first_aid_kit", 28, 2, 9, "south", loot_marks(base=18))  # Container #12
    r.put("desk west", 28, 1, 14)
    r.set("left_behind", 28, 2, 15, "west", thing="lunch_box")
    r.set("folding_table", 25, 1, 16, "north")
    r.set("left_behind", 25, 2, 16, "north", thing="paper_cup")
    r.set("swivel_chair", 26, 1, 16, "west")
    r.set("steel_bookshelf", 24, 1, 17, "east", condition="empty")
    r.set("mall_trash_bin", 29, 1, 17, "west")
    r.set("bunker_wall_clock", 26, 3, 9, "south", state="off")
    r.set("exit_sign", 29, 3, 11, "west", state="off")
    r.set("scattered_papers", 27, 1, 12, "east")
    r.lamps(3, [(26, 13)], broken=(), off=(), name="industrial_lamp")

    # Rear yard (X=7..29, Z=2..5)
    r.put("trailer_generator south state=off", 20, 1, 3)
    r.put("industrial_toolbox south", 16, 1, 3, loot_marks(base=17))  # Container #8
    r.put("cable_reel south", 14, 1, 3)
    r.put("oil_drum south", 12, 1, 2)
    r.put("oil_drum south", 13, 1, 2)
    r.put("crate_stack south", 9, 1, 3)
    r.set("concrete_rubble", 27, 1, 4, "north", size="small")

    r.done()

    # --- 7. Audit & density printout ---
    unlocked, locked = w.audit(
        locked_seeds=[],
        entrance_seed=(18, 1, 26),
        unlocked_targets=[
            (18, 1, 17),  # East open bay inside
            (10, 1, 16),  # West bent bay inside
            (13, 1, 10),  # Between lathes
            (26, 1, 13),  # Office center
            (20, 1, 4),   # Rear yard generator
        ],
        allow_weapons=False,
    )
    assert_all_in_reach(w.cells, w.get, [(18, 1, 26)], w._has_support)
    print("Workshop bay:", count(w, 7, 1, 7, 22, 18))
    print("Office nook:", count(w, 24, 1, 9, 29, 17))
    print(f"town_workshop audited: unlocked={unlocked}, locked={locked}")
    assert unlocked == 12 and locked == 0, f"Expected 12 unlocked / 0 locked, got {unlocked}/{locked}"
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
                "element_type": "minecraft:single_pool_element",
                "location": "apoc_facility:town_workshop/main",
                "projection": "rigid",
                "processors": "apoc_facility:town_workshop",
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
    export_single(build_town_workshop())
