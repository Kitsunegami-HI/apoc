"""Generate the intact-weathered T3 Precision Machining & Assembly Plant (assembly_plant, 64x24x64, 4 Jigsaw tiles).

Matches ref_t3_assembly_plant_exterior_1798280561157.jpg and ref_t3_assembly_plant_1798277489872.jpg:
  - 4-bay north-light sawtooth roof with vertical sawtooth_skylight ribbons & red rusted tin slopes
  - External dust-collector pipework & cyclone hopper, concrete loading dock canopy with twin roller shutters
  - West 2-story peeling plaster office annex with exterior steel fire escape & infirmary (folding_surgery_bed)
  - 4 stamping_press units, 4 industrial_lathe units, overhead crane gantry, 2F cantilevered dispatch mezzanine,
    and 1 sealed double-layer architectural industrial_ops Blue Worker Badge vault (6 locked containers)

No desert variant, no procedural ruin breaches.

Outputs:
  - apoc-facility/src/main/resources/data/apoc_facility/structure/assembly_plant/tile_*.nbt
  - apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/assembly_plant/*.json
  - apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/assembly_plant/*.json
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from assembly_plant_rooms import furnish  # noqa: E402
from jigsaw_writer import VoxelWorld, export_jigsaw_tiles  # noqa: E402
from nbt_writer import big  # noqa: E402
from room_kit import assert_all_in_reach  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/assembly_plant"
POOL_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/assembly_plant"
PROC_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/assembly_plant"

Y_MIN, Y_MAX = -2, 21
GROUND_LEVEL = 2  # local y=2 corresponds to global y=0
ACTIVE_TILES = [(0, 0, 0), (1, 0, 0), (0, 0, 1), (1, 0, 1)]

SPAWN_MARKERS = [
    (33, 1, 46),  # Forecourt loading apron
    (33, 1, 30),  # 1F stamping floor aisle
    (49, 1, 24),  # 1F lathe bay north
    (31, 1, 11),  # 1F under-mezzanine corridor
    (12, 7, 27),  # 2F drafting office
    (51, 7, 13),  # 2F dispatch catwalk east
]

SURGERY_BEDS = [
    (7, 1, 16, "west", "apoc_medical:folding_surgery_bed"),
]


def _tile_bounds(tx: int, ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    return tx * 32, Y_MIN, tz * 32, 32, Y_MAX - Y_MIN + 1, 32


def _tile_of(x: int, y: int, z: int) -> tuple[int, int, int]:
    return x // 32, 0, z // 32


def _build_sawtooth_roof(w: VoxelWorld) -> None:
    """4 north-light sawtooth bays across X=19..57, Z=6..41 (9 blocks per bay: Z=6..14, 15..23, 24..32, 33..41)."""
    for bay_idx, z0 in enumerate((6, 15, 24, 33)):
        # Vertical north-facing skylight clerestory at z=z0, Y=12..14
        for x in range(20, 57):
            for y in (12, 13, 14):
                broken = bay_idx == 1 and x in (36, 37) and y == 13
                w.set(x, y, z0, "apoc_facility:sawtooth_skylight",
                      {"facing": "north", "condition": "broken" if broken else "whole"})
        # End steel posts closing the skylight ends
        for ex in (19, 57):
            for y in range(12, 15):
                w.set(ex, y, z0, "apoc_facility:town_corrugated_blue")
        # Southward sloping red tin roof from ridge (z0, Y=14.5) down to trough (z0+8, Y=11.5)
        for dz in range(1, 9):
            z = z0 + dz
            if dz == 1:
                y, t = 14, "top"
            elif dz == 2:
                y, t = 14, "bottom"
            elif dz == 3:
                y, t = 13, "top"
            elif dz == 4:
                y, t = 13, "bottom"
            elif dz == 5:
                y, t = 12, "top"
            elif dz == 6:
                y, t = 12, "bottom"
            elif dz == 7:
                y, t = 11, "top"
            else:
                y, t = 11, "top"
            for x in range(19, 58):
                w.set(x, y, z, "apoc_facility:roof_tin_red_slab", {"type": t, "waterlogged": "false"})
            # Solid side gable triangles filling X=19 and X=57 beneath slope
            for gy in range(11, y + 1):
                w.set(19, gy, z, "apoc_facility:town_corrugated_rust" if (bay_idx + dz) % 5 == 0 else "apoc_facility:town_corrugated_blue")
                w.set(57, gy, z, "apoc_facility:town_corrugated_rust" if (bay_idx + dz + 1) % 6 == 0 else "apoc_facility:town_corrugated_blue")
        # Steel gutter beam closing trough between bays
        for x in range(19, 58):
            w.set(x, 11, z0 + 8, "apoc_facility:weathered_concrete")


def build_assembly_plant() -> VoxelWorld:
    w = VoxelWorld(0, 63, Y_MIN, Y_MAX, 0, 63)

    # --- 1. Compound ground, cracked asphalt apron & perimeter fencing ---
    for z in range(1, 63):
        for x in range(1, 63):
            if (x in (1, 62) and z in (1, 2, 61, 62)) or (x in (2, 61) and z in (1, 62)):
                continue
            w.set(x, 0, z, "apoc_facility:town_turf")
    w.fill(2, -2, 2, 61, -1, 55, "apoc_facility:town_soil")
    w.clear_air(1, 1, 1, 62, Y_MAX, 62)

    # South public road (Z=55..60) + compound gate drive + concrete work yard
    for x in range(2, 62):
        for z in range(55, 60):
            w.set(x, 0, z, "apoc_facility:road_cracked" if (x * 3 + z) % 17 == 0 else "apoc_facility:asphalt_road")
        if x % 3 != 0:
            w.set(x, 0, 57, "apoc_facility:road_line_dashed", {"facing": "east"})
        w.set(x, 0, 55, "apoc_facility:road_line_edge", {"facing": "north"})
        w.set(x, 0, 54, "apoc_facility:gutter_grate" if x % 2 == 0 else "apoc_facility:road_curb",
              {"facing": "north"} if x % 2 else None)
    w.fill(4, 0, 4, 59, 0, 52, "apoc_facility:asphalt_road")
    for px, pz in ((12, 48), (29, 49), (38, 46), (51, 47), (43, 50), (16, 44)):
        w.set(px, 0, pz, "apoc_facility:road_cracked")
    w.fill(5, 0, 6, 57, 0, 42, "apoc_facility:quay_concrete")
    # Recessed cable trench runs inside workshop floor (solid 16x16x16 collision)
    for z in range(18, 39):
        w.set(41, -1, z, "apoc_facility:weathered_concrete")
        w.set(41, 0, z, "apoc_facility:cable_trench_grate", {"facing": "north", "variant": "1" if z in (24, 33) else "0"})

    # Perimeter low concrete wall & chain-link fence (south gate opening X=29..36, Z=53)
    for x in range(3, 61):
        w.set(x, 1, 3, "apoc_facility:town_block_wall")
        w.set(x, 2, 3, "apoc_facility:wire_mesh_fence")
        w.set(x, 3, 3, "apoc_facility:wire_mesh_top", {"facing": "north"})
        if not (29 <= x <= 36):
            w.set(x, 1, 53, "apoc_facility:town_block_wall")
            w.set(x, 2, 53, "apoc_facility:wire_mesh_fence")
            w.set(x, 3, 53, "apoc_facility:wire_mesh_top", {"facing": "south"})
    for z in range(4, 53):
        w.set(3, 1, z, "apoc_facility:town_block_wall")
        w.set(3, 2, z, "apoc_facility:wire_mesh_fence")
        w.set(3, 3, z, "apoc_facility:wire_mesh_top", {"facing": "west"})
        w.set(60, 1, z, "apoc_facility:town_block_wall")
        w.set(60, 2, z, "apoc_facility:wire_mesh_fence")
        w.set(60, 3, z, "apoc_facility:wire_mesh_top", {"facing": "east"})
    for gx in (28, 37):
        w.fill(gx, 1, 53, gx, 3, 53, "apoc_facility:weathered_concrete")
    # South gatehouse & matching barrier gate + pole (looking north, gate sits at X=28 left of poles X=29..32)
    big(w, "guard_booth", 26, 1, 51, "south")
    w.set(28, 1, 52, "apoc_facility:barrier_gate", {"facing": "north", "open": "false", "powered": "false"})
    for px in (29, 30, 31, 32):
        w.set(px, 1, 52, "apoc_facility:barrier_gate_pole", {"facing": "north", "open": "false"})
    # Forecourt wrecks (non-searchable commercial wrecks matching ref exterior)
    w.place_box_truck_wreck(18, 1, 47, "south")
    w.place_forklift_wreck(42, 1, 45, "north")

    # --- 2. Main 4-Bay Sawtooth Plant Hall (X=19..57, Z=6..41, walk_y=1, eaves Y=11) ---
    w.fill(19, 1, 6, 57, 11, 41, "apoc_facility:town_corrugated_blue")
    for x in range(19, 58):
        w.set(x, 1, 6, "apoc_facility:town_block_wall")
        w.set(x, 2, 6, "apoc_facility:town_block_wall")
        w.set(x, 1, 41, "apoc_facility:town_block_wall")
        w.set(x, 2, 41, "apoc_facility:town_block_wall")
    for z in range(6, 42):
        w.set(57, 1, z, "apoc_facility:town_block_wall")
        w.set(57, 2, z, "apoc_facility:town_block_wall")
    # Weathering rust clusters along eaves and downspouts
    for rx, ry, rz in (
        (22, 10, 41), (23, 9, 41), (33, 10, 41), (44, 10, 41), (44, 9, 41), (53, 8, 41),
        (57, 10, 14), (57, 9, 14), (57, 10, 23), (57, 9, 32), (57, 3, 27), (57, 10, 38),
        (26, 9, 6), (40, 10, 6), (51, 9, 6),
    ):
        w.set(rx, ry, rz, "apoc_facility:town_corrugated_rust")

    w.clear_air(20, 1, 7, 56, 10, 40)
    # 2F Cantilevered north mezzanine deck (X=20..56, Z=7..14, floor slab Y=6, walk_y=7)
    w.fill(20, 6, 7, 56, 6, 14, "apoc_facility:weathered_concrete")
    # Columns supporting mezzanine front edge (never across aisle X=33)
    for cx in (24, 30, 44, 49, 55):
        w.fill(cx, 1, 14, cx, 5, 14, "apoc_facility:steel_post", {"axis": "y"})
    # Mezzanine catwalk railing along Z=14 (facing north = inward over mezzanine deck)
    for x in range(20, 57):
        if x in (52, 53):
            continue
        w.set(x, 7, 14, "apoc_facility:catwalk_railing", {"facing": "north"})

    # Sawtooth roof & skylight clerestories
    _build_sawtooth_roof(w)

    # Roof trusses spanning the main hall & overhead crane bridge (Z=26, Y=9)
    for z in (20, 26, 32, 35):
        for x in range(20, 57):
            w.set(x, 10, z, "apoc_facility:gantry_steel_truss")
    for x in range(20, 57):
        w.set(x, 9, 26, "apoc_facility:gantry_steel_truss")

    # Twin South Loading Dock Roller Shutters & Projecting Concrete Canopy
    w.clear_air(28, 1, 41, 31, 4, 41)
    w.clear_air(36, 1, 41, 39, 4, 41)
    for x in range(28, 32):
        w.set(x, 4, 41, "apoc_facility:roller_shutter", {"facing": "south", "state": "open"})
    for x in range(36, 40):
        w.set(x, 3, 41, "apoc_facility:roller_shutter", {"facing": "south", "state": "half"})
        w.set(x, 4, 41, "apoc_facility:roller_shutter", {"facing": "south", "state": "closed"})
    for x in range(26, 42):
        w.set(x, 6, 42, "apoc_facility:weathered_concrete")
        w.set(x, 6, 43, "apoc_facility:concrete_canopy", {"facing": "south"})
    for px in (26, 33, 41):
        w.fill(px, 1, 42, px, 5, 42, "apoc_facility:steel_post", {"axis": "y"})

    # East hall ribbon windows + personnel door + external dust-collector pipework (matching ref exterior)
    for z in range(18, 38):
        if z in (24, 32):
            continue
        w.set(57, 8, z, "apoc_facility:window_ribbon", {"facing": "east", "condition": "broken" if z == 29 else "whole"})
        w.set(57, 3, z, "apoc_facility:window_ribbon", {"facing": "east", "condition": "broken" if z == 21 else "whole"})
    w.clear_air(57, 1, 13, 57, 2, 13)
    w.place_door(57, 1, 13, "apoc_facility:heavy_bunker_door", "east")
    # External dust-collector cyclone + large duct pipes on east face
    w.fill(58, 1, 20, 58, 3, 21, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(58, 4, 20, 58, 6, 21, "apoc_facility:tank_shell")
    w.set(58, 7, 20, "apoc_facility:pipe_large_elbow", {"facing": "west"})
    for y in range(4, 9):
        w.set(58, y, 28, "apoc_facility:pipe_large", {"axis": "y"})
    w.set(58, 9, 28, "apoc_facility:pipe_large_elbow", {"facing": "west"})
    w.set(58, 4, 36, "apoc_facility:wall_vent", {"facing": "east"})
    w.set(58, 8, 14, "apoc_facility:wall_vent", {"facing": "east"})
    for z in (14, 23, 32, 41):
        for y in range(1, 11):
            w.set(58, y, z, "apoc_facility:downpipe", {"facing": "east"})
    # North rear exit door & ribbon windows
    w.clear_air(47, 1, 6, 47, 2, 6)
    w.place_door(47, 1, 6, "apoc_facility:heavy_bunker_door", "north")
    for x in (23, 24, 25, 49, 50, 51):
        w.set(x, 8, 6, "apoc_facility:window_ribbon", {"facing": "north", "condition": "whole"})

    # East Interior Steel Stair (1F walk=1 -> 2F walk=7 at X=52..53, climbing south->north Z=21..16) with stringer supports
    for i in range(6):
        sy, sz = 1 + i, 21 - i
        w.set(52, sy, sz, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
        w.set(53, sy, sz, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
        if i > 0:
            w.set(52, sy - 1, sz, "apoc_facility:steel_post", {"axis": "y"})
            w.set(53, sy - 1, sz, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(52, 1, 16, 52, 4, 16, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(53, 1, 16, 53, 4, 16, "apoc_facility:steel_post", {"axis": "y"})
    # Ensure solid backing floor under upper stair riser transition
    w.fill(52, 6, 15, 53, 6, 15, "apoc_facility:weathered_concrete")

    # 2F Double-Layer Architectural BLUE-BADGE Vault (industrial_ops, strictly inside tile (1,0,0): X=34..46, Y=5..11, Z=7..14)
    # Inner floor y=6, air y=7..9, ceiling y=10; X=36..44, Z=9..12 (9x3x4=108 blocks)
    w.build_architectural_vault(34, 5, 7, 46, 11, 14)
    # Panoramic 2-layer reinforced_security_glass overlooking shop floor on south wall (X=36..42, Y=8..9, Z=13..14)
    w.carve_security_glass_window(36, 8, 13, 42, 9, 14)
    # Vault door & keycard reader on east face (X=45..46, Z=11, facing east towards catwalk stair landing!)
    # Wait: east face X=45..46 is clean, doorway through X=45..46 at Z=11:
    for fz in (10, 11, 12):
        for fy in (6, 7, 8, 9):
            if fz == 11 and fy in (7, 8):
                continue
            for fx in (45, 46):
                if w.get(fx, fy, fz)[0] in ("apoc_facility:reinforced_architectural_wall", "apoc_facility:reinforced_architectural_panel"):
                    w.set(fx, fy, fz, "apoc_facility:reinforced_door_frame")
    w.set(45, 7, 11, "minecraft:air")
    w.set(45, 8, 11, "minecraft:air")
    w.place_door(46, 7, 11, "apoc_facility:vault_steel_door", "east",
                 lock_categories=["apoc_facility:industrial_ops"], lock_mode="keycard")
    w.place_reader(47, 8, 10, "east", ["apoc_facility:industrial_ops"])
    w.set(44, 8, 12, "apoc_facility:emergency_exit_button", {"facing": "west", "powered": "false"})
    # Ensure vault north/west outer shell sits inside plant hall solidly and keep 2F catwalk slab intact around vault
    w.fill(46, 6, 10, 48, 6, 13, "apoc_facility:weathered_concrete")

    # --- 3. West 2-Story Plaster Office Annex (X=5..19, Z=8..39, 1F walk=1, 2F walk=7, roof=11) ---
    w.fill(5, 1, 8, 19, 11, 39, "apoc_facility:town_plaster_white")
    w.clear_air(6, 1, 9, 18, 5, 38)
    w.fill(6, 6, 9, 18, 6, 38, "apoc_facility:weathered_concrete")
    w.clear_air(6, 7, 9, 18, 10, 38)
    # Roof felt & parapet caps
    w.fill(6, 11, 9, 18, 11, 38, "apoc_facility:town_roof_felt")
    for x in range(5, 20):
        w.set(x, 11, 8, "apoc_facility:parapet_cap", {"facing": "north"})
        w.set(x, 11, 39, "apoc_facility:parapet_cap", {"facing": "south"})
    for z in range(8, 40):
        w.set(5, 11, z, "apoc_facility:parapet_cap", {"facing": "west"})
    # Peeling plaster patches along outer walls
    for px, py, pz in (
        (5, 8, 34), (5, 7, 34), (5, 3, 25), (5, 2, 26), (5, 9, 15),
        (8, 9, 39), (9, 8, 39), (14, 3, 39), (15, 2, 39), (11, 9, 8), (12, 8, 8),
    ):
        w.set(px, py, pz, "apoc_facility:town_plaster_white_worn")
    # Partition walls (1F & 2F)
    for z in (13, 20, 28):
        w.fill(6, 1, z, 18, 5, z, "apoc_facility:town_plaster_white")
        w.clear_air(11, 1, z, 11, 2, z)
        w.place_door(11, 1, z, "apoc_facility:apartment_door", "south")
    w.fill(6, 7, 20, 18, 10, 20, "apoc_facility:town_plaster_white")
    w.clear_air(11, 7, 20, 11, 8, 20)
    w.place_door(11, 7, 20, "apoc_facility:apartment_door", "south")
    # Annex connecting doorways to Main Hall (1F at Z=34 & Z=11, 2F at Z=11 straight onto mezzanine!)
    w.clear_air(19, 1, 34, 19, 2, 34)
    w.place_door(19, 1, 34, "apoc_facility:heavy_bunker_door", "east")
    w.clear_air(19, 1, 11, 19, 2, 11)
    w.place_door(19, 1, 11, "apoc_facility:heavy_bunker_door", "east")
    w.clear_air(19, 7, 11, 19, 8, 11)
    w.place_door(19, 7, 11, "apoc_facility:heavy_bunker_door", "east")
    # Annex exterior 1F front entry door (south, X=12, Z=39) + 2F fire-escape door (X=10, Z=39)
    w.clear_air(12, 1, 39, 12, 2, 39)
    w.place_door(12, 1, 39, "apoc_facility:shop_door_glass", "south")
    w.clear_air(10, 7, 39, 10, 8, 39)
    w.place_door(10, 7, 39, "apoc_facility:heavy_bunker_door", "south")
    # Exterior steel fire-escape stair landing (X=9..11, Z=40, Y=6) + stairs climbing north Z=46..41 (Y=1..6)
    w.fill(4, 1, 40, 11, 7, 46, "minecraft:air")
    for i in range(6):
        w.set(10, 1 + i, 46 - i, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
        if i < 5:
            w.fill(10, 1, 46 - i, 10, i, 46 - i, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(9, 6, 40, 11, 6, 40, "apoc_facility:metal_catwalk", {"facing": "south"})
    w.set(9, 7, 40, "apoc_facility:catwalk_railing", {"facing": "east"})
    w.set(11, 7, 40, "apoc_facility:catwalk_railing", {"facing": "west"})
    w.fill(9, 1, 40, 9, 5, 40, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(11, 1, 40, 11, 5, 40, "apoc_facility:steel_post", {"axis": "y"})
    # Annex windows (ribbon & sliding, some broken)
    for z in (15, 16, 17, 23, 24, 25, 31, 32, 33, 34):
        w.set(5, 2, z, "apoc_facility:window_ribbon", {"facing": "west", "condition": "broken" if z in (24, 33) else "whole"})
        w.set(5, 8, z, "apoc_facility:window_ribbon", {"facing": "west", "condition": "broken" if z in (16, 31) else "whole"})
        w.set(5, 9, z, "apoc_facility:window_ribbon", {"facing": "west", "condition": "whole"})
    for x in (14, 15, 16):
        w.set(x, 8, 39, "apoc_facility:window_ribbon", {"facing": "south", "condition": "broken" if x == 15 else "whole"})
        w.set(x, 9, 39, "apoc_facility:window_ribbon", {"facing": "south", "condition": "whole"})
    # Annex roof AC units & vents
    big(w, "rooftop_ac_unit", 8, 12, 16, "south")
    big(w, "rooftop_ac_unit", 13, 12, 27, "east")
    w.set(9, 12, 33, "apoc_facility:roof_vent", {"facing": "north"})
    w.set(15, 12, 12, "apoc_facility:roof_vent", {"facing": "north"})
    # Under-mezzanine transverse sightline-breaker walls (staggered 2-wide doorways; stop at Y=4 so vault Y=5 outer floor stays intact)
    w.fill(33, 1, 7, 33, 4, 13, "apoc_facility:weathered_concrete")
    w.clear_air(33, 1, 8, 33, 2, 9)
    w.fill(42, 1, 7, 42, 4, 13, "apoc_facility:weathered_concrete")
    w.clear_air(42, 1, 12, 42, 2, 13)
    for y in range(1, 11):
        w.set(5, y, 7, "apoc_facility:downpipe", {"facing": "north"})
        w.set(18, y, 40, "apoc_facility:downpipe", {"facing": "south"})
    w.set(17, 2, 40, "apoc_facility:electric_meter", {"facing": "south"})
    w.set(16, 3, 40, "apoc_facility:rust_stain_decal", {"facing": "south", "face": "wall"})
    # Nature reclamation along fence & shaded bases
    for ix, iy, iz, face in (
        (4, 1, 52, "east"), (4, 2, 52, "east"), (59, 1, 40, "west"), (59, 2, 40, "west"),
        (58, 1, 18, "west"), (58, 2, 18, "west"), (4, 1, 20, "east"),
    ):
        w.set(ix, iy, iz, "apoc_facility:ivy", {face: "true"})
    for wx, wz in ((4, 48), (6, 45), (55, 51), (58, 44), (58, 7), (10, 5), (25, 5), (41, 5)):
        w.set(wx, 1, wz, "apoc_facility:weeds", {"facing": "north", "variant": str((wx + wz) % 3)})
    for gx, gz in ((4, 54), (5, 54), (58, 54), (59, 54), (1, 46), (62, 46)):
        w.set(gx, 1, gz, "apoc_facility:silver_grass", {"facing": "north", "part": "0"})
        w.set(gx, 2, gz, "apoc_facility:silver_grass", {"facing": "north", "part": "1"})

    # --- 4. Furnish interiors & verify counts / reach ---
    hx, hy, hz, hface, _bed_id = SURGERY_BEDS[0]
    unlocked_target, locked_target = furnish(w, SPAWN_MARKERS, (hx, hy, hz, hface))

    unlocked, locked = w.audit(
        locked_seeds=[(40, 7, 10)],
        entrance_seed=(33, 1, 57),
        unlocked_targets=[
            (33, 1, 46),  # Forecourt apron
            (30, 1, 37),  # Open shutter inside hall
            (33, 1, 25),  # Stamping floor aisle
            (49, 1, 30),  # Lathe bay
            (35, 1, 11),  # Under-mezzanine corridor
            (49, 7, 12),  # 2F catwalk east of vault
            (47, 7, 11),  # Outside blue-badge vault door
            (25, 7, 11),  # 2F catwalk west of vault
            (12, 1, 35),  # Annex 1F lobby
            (12, 1, 17),  # Annex 1F infirmary
            (12, 7, 27),  # Annex 2F drafting office
            (12, 7, 15),  # Annex 2F canteen
        ],
        allow_weapons=False,
    )
    assert_all_in_reach(w.cells, w.get, [(33, 1, 57)], w._has_support)
    print(f"assembly_plant audited: unlocked={unlocked}, locked={locked} (target {unlocked_target}/{locked_target})")
    assert unlocked == unlocked_target and locked == locked_target, (
        f"Expected {unlocked_target}/{locked_target}, got {unlocked}/{locked}"
    )
    return w


def main() -> None:
    w = build_assembly_plant()
    meta = export_jigsaw_tiles(
        world=w,
        active_tiles=ACTIVE_TILES,
        root_tile=(0, 0, 0),
        tile_bounds_fn=_tile_bounds,
        tile_of_fn=_tile_of,
        anchor_name="assembly_plant_anchor",
        anchor_local_pos=(16, GROUND_LEVEL, 16),  # global (16, 0, 16): max reach 47 <= 48 in all 4 rotations
        start_ground_level=GROUND_LEVEL,
        struct_dir=STRUCT_DIR,
        pool_dir=POOL_DIR,
        processor_dir=PROC_DIR,
        pool_prefix="apoc_facility:assembly_plant",
        processor_prefix="apoc_facility:assembly_plant",
        spawn_markers=SPAWN_MARKERS,
        surgery_beds=SURGERY_BEDS,
        ruin_breaches=0,
        include_ruined=False,
        write_pools_and_processors=True,
    )
    print(f"Exported assembly_plant: {len(meta)} tiles")


if __name__ == "__main__":
    main()
