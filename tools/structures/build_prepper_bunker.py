"""Generates the Doomsday Prepper Bunker (prepper_bunker & prepper_bunker_desert, 64x28x64, 4 Jigsaw tiles):
an unassuming civilian homestead cabin on the surface with a concealed closet hatch descending into a brightly lit,
fully operational underground survivalist shelter stocked with food, medical supplies, munitions, 3 locked vaults,
and an extensive powered ceiling_rail + rail_motor monorail network for the Bunker Juggernaut boss.

Outputs (intact-only; operational shelter):
  - apoc-facility/src/main/resources/data/apoc_facility/structure/prepper_bunker/{woodland,desert}/tile_*.nbt
  - apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/prepper_bunker/{woodland,desert}/*.json
  - apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/prepper_bunker/*.json
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, export_jigsaw_tiles  # noqa: E402
from nbt_writer import loot_marks  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/prepper_bunker"
POOL_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/prepper_bunker"
PROCESSOR_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/prepper_bunker"

X_SIZE, Y_MIN, Y_MAX, Z_SIZE = 64, -15, 12, 64
GROUND_LEVEL = 15  # local y=15 corresponds to global y=0
ACTIVE_TILES = [(0, 0, 0), (1, 0, 0), (0, 0, 1), (1, 0, 1)]

# 5 underground raid spawn markers (open air with headroom & solid floor, away from entry airlock sightline).
# (31, -10, 30) directly under the Central Arena powered ceiling_rail crossroad spawns "Rail-Hung" Old Greg
# with radius=0 so he always lands directly beneath the overhead rail hub, and reach=96 so he spawns as players approach.
SPAWN_MARKERS = [
    (31, -10, 30, {"pool": "apoc_mobs:bosses/greg", "count": 1, "radius": 0, "chance": 1.0, "reach": 96}),
    (12, -10, 29),  # West Bulk Food & Cold Storage Warehouse
    (50, -10, 30),  # East Heavy Munitions & Reloading Magazine
    (15, -10, 48),  # South-West Prepper Living Quarters & Diner
    (47, -10, 12),  # North-East Diesel Power & Water Filtration Plant
]

# 1 apoc_medical:folding_surgery_bed swapped onto a template military_hospital_bed in the Medical Dispensary
SURGERY_BEDS = [
    (36, -10, 54, "west", "apoc_medical:folding_surgery_bed"),
]


def _tile_bounds(tx: int, ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    return tx * 32, Y_MIN, tz * 32, 32, Y_MAX - Y_MIN + 1, 32


def _tile_of(x: int, y: int, z: int) -> tuple[int, int, int]:
    return x // 32, 0, z // 32


def _build_vault(
    w: VoxelWorld,
    x0: int,
    z0: int,
    x1: int,
    z1: int,
    door_pos: tuple[int, int, int],
    door_block: str,
    door_facing: str,
    lock_categories: list[str] | None,
    lock_mode: str,
    exit_btn: tuple[int, int, int, str],
    alcove_pos: tuple[int, int, int],
    reader_pos: tuple[int, int, int, str, list[str]] | None = None,
) -> None:
    """Build a 6-sided double-layer indestructible vault (outer x0..x1, z0..z1, y=-12..-6; inner y=-10..-8)."""
    w.build_locked_vault(x0, -12, z0, x1, -6, z1)

    # Door opening & frame through the 2-block-thick wall
    dx, dy, dz = door_pos
    ax, ay, az = alcove_pos
    for fx in range(min(dx, ax) - 1, max(dx, ax) + 2):
        for fz in range(min(dz, az) - 1, max(dz, az) + 2):
            for fy in (dy - 1, dy, dy + 1, dy + 2):
                if (fx, fz) in ((dx, dz), (ax, az)):
                    continue
                if w.get(fx, fy, fz)[0] in (
                    "apoc_facility:reinforced_bunker_concrete",
                    "apoc_facility:reinforced_armor_lining",
                ):
                    w.set(fx, fy, fz, "apoc_facility:reinforced_door_frame")
    w.set(ax, ay, az, "minecraft:air")
    w.set(ax, ay + 1, az, "minecraft:air")
    w.place_door(dx, dy, dz, door_block, door_facing, hinge="left", lock_categories=lock_categories, lock_mode=lock_mode)

    bx, by, bz, bface = exit_btn
    w.set(bx, by, bz, "apoc_facility:emergency_exit_button", {"facing": bface, "powered": "false"})

    if reader_pos is not None:
        rx, ry, rz, rface, rcats = reader_pos
        w.place_reader(rx, ry, rz, rface, rcats)


def _place_doorway_3tall(w: VoxelWorld, x0: int, z0: int, x1: int, z1: int) -> None:
    """Carve an open 3-block-tall passage (y=-10..-8) through an underground partition wall."""
    w.fill(x0, -10, z0, x1, -8, z1, "minecraft:air")


def _place_lamp_grid(w: VoxelWorld, x0: int, z0: int, x1: int, z1: int, y: int, block: str, step: int = 5) -> None:
    for lx in range(x0, x1 + 1, step):
        for lz in range(z0, z1 + 1, step):
            if w.get(lx, y, lz)[0] == "minecraft:air":
                w.set(lx, y, lz, block, {"facing": "north", "state": "on"})


def _place_wooden_door(w: VoxelWorld, x: int, y: int, z: int, door: str, facing: str, hinge: str = "left") -> None:
    # Stored open=true so surface cabin traversal works smoothly for players, companions, and GameTest walkability BFS.
    w.set(x, y, z, door, {"facing": facing, "half": "lower", "hinge": hinge, "open": "true", "powered": "false"})
    w.set(x, y + 1, z, door, {"facing": facing, "half": "upper", "hinge": hinge, "open": "true", "powered": "false"})


def build_variant(variant: str) -> tuple[VoxelWorld, tuple[int, int], int, int]:
    desert = variant == "desert"
    ground = "minecraft:sand" if desert else "minecraft:grass_block"
    subsoil = "minecraft:sandstone" if desert else "minecraft:dirt"
    cabin_wall = "minecraft:smooth_sandstone" if desert else "minecraft:spruce_planks"
    cabin_corner = "minecraft:cut_sandstone" if desert else "minecraft:spruce_log"
    cabin_trim = "minecraft:birch_planks" if desert else "minecraft:oak_planks"
    cabin_door = "minecraft:acacia_door" if desert else "minecraft:spruce_door"
    cabin_fence = "minecraft:birch_fence" if desert else "minecraft:spruce_fence"
    cabin_stair = "minecraft:smooth_sandstone_stairs" if desert else "minecraft:spruce_stairs"
    cabin_slab = "minecraft:smooth_sandstone_slab" if desert else "minecraft:spruce_slab"
    path_block = "minecraft:packed_mud" if desert else "minecraft:gravel"

    w = VoxelWorld(0, X_SIZE - 1, Y_MIN, Y_MAX, 0, Z_SIZE - 1)

    # --- 1. Underground Earth Mass & Natural Surface Pad --------------------------------------------------------
    # Solid rock foundation below B1, concrete/earth envelope around the bunker, and seamless surface ground at y=0.
    w.fill(0, -15, 0, 63, -12, 63, "minecraft:stone")
    w.fill(0, -11, 0, 63, -4, 63, "minecraft:stone")
    w.fill(0, -3, 0, 63, -1, 63, subsoil)
    w.fill(0, 0, 0, 63, 0, 63, ground)

    # Clear air above the cabin yard only; outer perimeter (y=1..12) stays structure_void so wild terrain blends in.
    w.fill(18, 1, 15, 43, 12, 40, "minecraft:air")

    # Outer reinforced bunker perimeter shell (x=4..59, z=4..59, y=-12..-5)
    w.fill(4, -12, 4, 59, -5, 59, "minecraft:gray_concrete")
    w.fill(5, -11, 5, 58, -6, 58, "minecraft:light_gray_concrete")

    # --- 2. Surface Homestead Cabin (x=21..38, z=19..33) & Yard -------------------------------------------------
    # Gravel walkway from south yard gate to front porch
    w.fill(27, 0, 34, 29, 0, 39, path_block)
    w.fill(23, 0, 33, 35, 0, 34, "minecraft:cobblestone" if not desert else "minecraft:cut_sandstone")

    # Rustic perimeter yard fence with south entry opening (x=27..29)
    for fx in range(19, 42):
        if not (27 <= fx <= 29):
            w.set(fx, 1, 38, cabin_fence)
        w.set(fx, 1, 16, cabin_fence)
    for fz in range(17, 38):
        w.set(19, 1, fz, cabin_fence)
        w.set(41, 1, fz, cabin_fence)
    for gx, gz in ((26, 38), (30, 38)):
        w.set(gx, 1, gz, cabin_corner)
        w.set(gx, 2, gz, "minecraft:lantern", {"hanging": "false", "waterlogged": "false"})

    # Small side vegetable garden (west yard) & firewood lean-to (east yard)
    w.fill(20, 0, 22, 20, 0, 29, "minecraft:farmland" if not desert else "minecraft:coarse_dirt")
    for gz in range(22, 30):
        w.set(20, 1, gz, "minecraft:wheat" if not desert else "minecraft:dead_bush")
    for lz in range(22, 28):
        w.set(39, 1, lz, "minecraft:spruce_log", {"axis": "z"})
        w.set(40, 1, lz, "minecraft:spruce_log", {"axis": "z"})
    w.fill(39, 3, 21, 40, 3, 28, cabin_slab, {"type": "bottom"})
    w.set(40, 1, 21, cabin_fence)
    w.set(40, 2, 21, cabin_fence)
    w.set(40, 1, 28, cabin_fence)
    w.set(40, 2, 28, cabin_fence)

    # Discreet bunker exhaust riser tucked behind north-east yard corner
    w.set(42, 1, 14, "apoc_facility:vent_duct", {"facing": "north"})
    w.set(42, 2, 14, "apoc_facility:vent_duct", {"facing": "north"})
    w.set(42, 2, 13, "apoc_facility:vent_grate", {"facing": "north"})
    w.set(41, 1, 14, "minecraft:oak_leaves" if not desert else "minecraft:dead_bush")
    w.set(43, 1, 14, "minecraft:oak_leaves" if not desert else "minecraft:dead_bush")

    # Cabin foundation & floor (x=21..38, z=19..33)
    w.fill(21, 0, 19, 38, 0, 33, "minecraft:cobblestone" if not desert else "minecraft:cut_sandstone")
    w.fill(22, 0, 20, 37, 0, 32, cabin_trim)

    # Cabin exterior walls (y=1..4)
    w.fill(21, 1, 19, 38, 4, 33, cabin_wall)
    w.fill(22, 1, 20, 37, 4, 32, "minecraft:air")
    for cx in (21, 38):
        for cz in (19, 33):
            w.fill(cx, 1, cz, cx, 5, cz, cabin_corner)

    # Cabin windows (glass panes)
    for wx in (23, 24, 32, 33, 35, 36):
        w.fill(wx, 2, 33, wx, 3, 33, "minecraft:glass_pane")
    for wx in (23, 24, 26, 27):
        w.fill(wx, 2, 19, wx, 3, 19, "minecraft:glass_pane")
    for wz in (22, 23, 29, 30):
        w.fill(38, 2, wz, 38, 3, wz, "minecraft:glass_pane")
    for wz in (22, 23):
        w.fill(21, 2, wz, 21, 3, wz, "minecraft:glass_pane")

    # Cabin ceiling & roof
    w.fill(21, 5, 19, 38, 5, 33, cabin_trim)
    if desert:
        # Flat desert adobe parapet roof
        w.fill(21, 6, 19, 38, 6, 19, "minecraft:cut_sandstone")
        w.fill(21, 6, 33, 38, 6, 33, "minecraft:cut_sandstone")
        w.fill(21, 6, 20, 21, 6, 32, "minecraft:cut_sandstone")
        w.fill(38, 6, 20, 38, 6, 32, "minecraft:cut_sandstone")
        w.fill(23, 4, 34, 35, 4, 34, cabin_slab, {"type": "top"})
    else:
        # Pitched woodland gable roof (layered planks + slabs, ridge along X at z=26)
        for step in range(7):
            ry = 5 + step // 2
            zs = 33 - step
            zn = 19 + step
            if zn > zs:
                break
            roof_blk = cabin_slab if step % 2 == 0 else cabin_wall
            roof_props = {"type": "bottom"} if step % 2 == 0 else {}
            w.fill(20, ry, zs, 39, ry, zs, roof_blk, roof_props)
            w.fill(20, ry, zn, 39, ry, zn, roof_blk, roof_props)
            if step > 0 and zn < zs:
                w.fill(21, ry, zn + 1, 21, ry, zs - 1, cabin_wall)
                w.fill(38, ry, zn + 1, 38, ry, zs - 1, cabin_wall)
        w.fill(20, 8, 26, 39, 8, 26, cabin_wall)
        w.fill(20, 9, 26, 39, 9, 26, cabin_slab, {"type": "bottom"})
        # Porch awning
        w.fill(23, 4, 34, 35, 4, 34, cabin_slab, {"type": "bottom"})
        for px in (23, 26, 30, 35):
            w.fill(px, 1, 34, px, 3, 34, cabin_fence)

    # Cobblestone hearth & chimney on West cabin wall (x=21, z=27..29)
    w.fill(21, 1, 27, 21, 11, 29, "minecraft:cobblestone" if not desert else "minecraft:bricks")
    w.set(22, 1, 28, "minecraft:campfire", {"lit": "true", "signal_fire": "false", "waterlogged": "false"})

    # Cabin interior partition walls
    w.fill(22, 1, 26, 37, 4, 26, cabin_wall)  # Separates front Living/Kitchen from back Bedroom/Hatch Room
    w.fill(30, 1, 20, 30, 4, 32, cabin_wall)  # Separates West (Living/Bedroom) from East (Kitchen/Hatch Room)

    # Cabin doors (open=true for seamless traversal)
    _place_wooden_door(w, 27, 1, 33, cabin_door, "north", "left")
    _place_wooden_door(w, 28, 1, 33, cabin_door, "north", "right")
    w.fill(30, 1, 28, 30, 3, 29, "minecraft:air")  # Living <-> Kitchen archway
    _place_wooden_door(w, 25, 1, 26, cabin_door, "north", "left")  # Living -> Bedroom
    _place_wooden_door(w, 31, 1, 26, cabin_door, "north", "left")  # Kitchen -> Back Hatch Storage Room

    # Cabin furnishings & low-base surface loot
    w.set(24, 1, 28, "apoc_facility:mess_bench", {"facing": "west"})
    w.set(24, 1, 29, "apoc_facility:mess_bench", {"facing": "west"})
    w.set(26, 1, 28, "apoc_facility:folding_table", {"facing": "north"})
    w.fill(22, 1, 31, 24, 2, 31, "minecraft:bookshelf")
    w.set(26, 1, 32, "apoc_facility:ration_box", {"facing": "north"}, loot_marks(base=12))  # Unlocked #1

    # Kitchenette
    w.set(35, 1, 27, "minecraft:smoker", {"facing": "west", "lit": "false"})
    w.set(36, 1, 28, "apoc_facility:chest_freezer", {"facing": "west"}, loot_marks(base=12))  # Unlocked #2
    w.set(36, 1, 30, "apoc_facility:ration_box", {"facing": "west"}, loot_marks(base=12))     # Unlocked #3
    w.set(33, 1, 30, "apoc_facility:folding_table", {"facing": "north"})
    w.set(32, 1, 30, "apoc_facility:folding_chair", {"facing": "east"})

    # Bedroom
    w.set(23, 1, 21, "minecraft:red_bed", {"facing": "north", "part": "head", "occupied": "false"})
    w.set(23, 1, 22, "minecraft:red_bed", {"facing": "north", "part": "foot", "occupied": "false"})
    w.set(28, 1, 21, "apoc_facility:steel_wardrobe", {"facing": "west"}, loot_marks(base=14))  # Unlocked #4
    w.set(28, 1, 24, "apoc_facility:steel_footlocker", {"facing": "west"}, loot_marks(base=12))  # Unlocked #5

    # Back Storage & Concealed Hatch Room (x=31..37, z=20..25)
    w.set(36, 1, 24, "apoc_facility:hardware_shelf", {"facing": "west", "condition": "empty"})
    w.set(36, 1, 21, "apoc_facility:ration_box", {"facing": "west"}, loot_marks(base=14))  # Unlocked #6
    w.set(31, 1, 21, "apoc_facility:steel_footlocker", {"facing": "east"}, loot_marks(base=14))  # Unlocked #7

    # Cabin lighting (all ON)
    for lx, lz in ((26, 29), (34, 29), (26, 23), (34, 23)):
        w.set(lx, 4, lz, "apoc_facility:mall_ceiling_light", {"facing": "north", "state": "on"})

    # --- 3. Underground Rooms & Corridors (Walkable y=-10, Floor y=-11) -----------------------------------------
    # Helper to carve an underground room cleanly with dado lower walls & clean light concrete upper walls
    def carve_room(x0: int, z0: int, x1: int, z1: int, height: int, floor_blk: str, dado: bool = True) -> None:
        w.fill(x0 - 1, -11, z0 - 1, x1 + 1, -11, z1 + 1, floor_blk)
        w.fill(x0, -10, z0, x1, -10 + height - 1, z1, "minecraft:air")
        # Ceiling slab
        w.fill(x0, -10 + height, z0, x1, -10 + height, z1, "minecraft:light_gray_concrete")
        if dado:
            for wx in range(x0 - 1, x1 + 2):
                for wz in (z0 - 1, z1 + 1):
                    if w.get(wx, -10, wz)[0] not in ("minecraft:air",):
                        w.set(wx, -10, wz, "apoc_facility:bunker_dado_concrete")
            for wz in range(z0 - 1, z1 + 2):
                for wx in (x0 - 1, x1 + 1):
                    if w.get(wx, -10, wz)[0] not in ("minecraft:air",):
                        w.set(wx, -10, wz, "apoc_facility:bunker_dado_concrete")

    # 3a. Main 3-Tall Corridor Ring (floor y=-11, air y=-10..-8, ceiling y=-7)
    carve_room(19, 18, 42, 20, 3, "minecraft:polished_andesite")  # North Main Corridor (rail z=19)
    carve_room(19, 40, 42, 42, 3, "minecraft:polished_andesite")  # South Main Corridor (rail z=41)
    carve_room(19, 21, 21, 39, 3, "minecraft:polished_andesite")  # West Main Corridor (rail x=20)
    carve_room(40, 21, 42, 39, 3, "minecraft:polished_andesite")  # East Main Corridor (rail x=41)
    carve_room(40, 43, 42, 55, 3, "minecraft:polished_andesite")  # South-East Vault Access Hallway (rail x=41)

    # 3b. North-Center Hatch Airlock & Mudroom (x=29..37, z=7..16, 3-tall, off-rail entry zone)
    carve_room(29, 7, 37, 16, 3, "minecraft:stone_bricks")
    # Heavy bunker door airlock opening south into North Main Corridor (at x=30, well clear of stair casing x=32..35)
    w.fill(29, -10, 17, 31, -8, 17, "minecraft:light_gray_concrete")
    w.set(30, -10, 17, "apoc_facility:heavy_bunker_door", {"facing": "south", "half": "lower", "hinge": "left", "open": "false"})
    w.set(30, -9, 17, "apoc_facility:heavy_bunker_door", {"facing": "south", "half": "upper", "hinge": "left", "open": "false"})
    w.set(30, -8, 17, "minecraft:light_gray_concrete")

    # 3c. North-West Security, CCTV & Shortwave Radio Hub (x=17..27, z=6..16, 3-tall)
    carve_room(17, 6, 27, 16, 3, "minecraft:polished_andesite")
    _place_doorway_3tall(w, 21, 17, 23, 17)

    # 3d. North-East Diesel Generator & Water Filtration Plant (x=39..57, z=6..16, 4-tall hall!)
    carve_room(39, 6, 57, 16, 4, "minecraft:gray_concrete")
    _place_doorway_3tall(w, 40, 17, 42, 17)  # Entry from North Corridor
    _place_doorway_3tall(w, 49, 17, 51, 18)  # Direct north-south link to East Munitions Magazine

    # 3e. West Bulk Food, Water & Cold-Storage Warehouse (x=6..17, z=19..39, 4-tall hall!)
    carve_room(6, 19, 17, 39, 4, "minecraft:light_gray_concrete")
    _place_doorway_3tall(w, 18, 23, 18, 25)  # North doorway to West Corridor
    _place_doorway_3tall(w, 18, 34, 18, 36)  # South doorway to West Corridor
    # Small vestibule corridor at z=18, x=10..12 in front of Vault #1 door
    w.fill(10, -10, 18, 12, -8, 18, "minecraft:air")
    w.fill(10, -11, 18, 12, -11, 18, "minecraft:light_gray_concrete")

    # 3f. Central Juggernaut Heavy Welding & Maintenance Arena (x=23..38, z=22..38, 4-tall centerpiece!)
    carve_room(23, 22, 38, 38, 4, "minecraft:gray_concrete")
    _place_doorway_3tall(w, 30, 21, 32, 21)  # North arena gate
    _place_doorway_3tall(w, 30, 39, 32, 39)  # South arena gate
    _place_doorway_3tall(w, 22, 29, 22, 31)  # West arena gate
    _place_doorway_3tall(w, 39, 29, 39, 31)  # East arena gate

    # 3g. East Heavy Munitions, Reloading & Gunsmithing Magazine (x=44..57, z=19..40, 4-tall hall!)
    carve_room(44, 19, 57, 40, 4, "minecraft:gray_concrete")
    _place_doorway_3tall(w, 43, 23, 43, 25)  # North doorway to East Corridor
    _place_doorway_3tall(w, 43, 35, 43, 37)  # South doorway to East Corridor

    # 3h. South-West Prepper Living Quarters, Diner & Hydroponics Bay (x=6..25, z=44..57, 3-tall)
    carve_room(6, 44, 25, 57, 3, "minecraft:spruce_planks", dado=False)
    # Interior partition separating Hydroponics Grow Bay (x=6..13, z=44..57) from Living/Diner (x=15..25, z=44..57)
    w.fill(14, -10, 44, 14, -8, 57, "minecraft:light_gray_concrete")
    w.fill(14, -10, 49, 14, -8, 51, "minecraft:air")  # Open 3-wide archway into Hydroponics
    w.fill(6, -11, 44, 13, -11, 57, "minecraft:light_gray_concrete")  # Clean wet floor in Hydroponics
    _place_doorway_3tall(w, 19, 43, 21, 43)  # Entry from South Corridor

    # 3i. South-Center Medical & Trauma Dispensary (x=27..38, z=44..57, 3-tall)
    carve_room(27, 44, 38, 57, 3, "minecraft:light_gray_concrete")
    _place_doorway_3tall(w, 31, 43, 33, 43)  # Entry from South Corridor

    # --- 4. Concealed Cabin Hatch Stairwell (Descending North z=24 -> z=14, y=0 -> y=-10) -----------------------
    # Carve after underground rooms so stairwell joins cleanly into Hatch Airlock (x=33..34, z=13, y=-10).
    # Concrete hatch collar inside Back Storage Room (x=32..35, z=21..24)
    w.fill(32, 0, 21, 35, 0, 24, "minecraft:stone_bricks")
    for k in range(11):
        sy = 0 - k
        sz = 24 - k
        # Staircase side casing
        for cy in range(sy - 1, min(sy + 4, 1)):
            w.set(32, cy, sz, "minecraft:stone_bricks")
            w.set(35, cy, sz, "minecraft:stone_bricks")
        # 2-wide concrete stairs & generous 3-block headroom (up to y=4 inside cabin hatch collar)
        top_clear = 4 if sz >= 21 else sy + 3
        for sx in (33, 34):
            w.set(sx, sy - 1, sz, "minecraft:stone_bricks")
            w.set(sx, sy, sz, "minecraft:stone_brick_stairs", {"facing": "south", "half": "bottom"})
            w.fill(sx, sy + 1, sz, sx, top_clear, sz, "minecraft:air")
            if sz < 21:
                w.set(sx, sy + 4, sz, "minecraft:gray_concrete")
    # Open iron trapdoors framing the sides of the hatch collar (leaving the top landing z=25 completely clear)
    w.set(32, 1, 24, "minecraft:iron_trapdoor", {"facing": "east", "half": "bottom", "open": "true", "powered": "false", "waterlogged": "false"})
    w.set(35, 1, 24, "minecraft:iron_trapdoor", {"facing": "west", "half": "bottom", "open": "true", "powered": "false", "waterlogged": "false"})
    # Ensure bottom landing into Hatch Airlock (z=11..13, x=32..35) is clear & stairwell ceiling brightly lit
    w.fill(32, -10, 12, 35, -8, 13, "minecraft:air")
    w.set(33, -5, 15, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    w.set(33, -1, 19, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    w.set(34, 4, 23, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # --- 5. Three 6-Sided Double-Layer Indestructible Locked Vaults -----------------------------------------------
    # Vault #1: Emergency Survival & Ration Reserve (KEY_ONLY, military_storage)
    _build_vault(
        w,
        x0=5, z0=5, x1=15, z1=17,
        door_pos=(11, -10, 16),
        door_block="apoc_facility:armory_grate_door",
        door_facing="south",
        lock_categories=["apoc_facility:military_storage"],
        lock_mode="key",
        exit_btn=(10, -9, 15, "north"),
        alcove_pos=(11, -10, 17),
    )
    w.set(11, -8, 11, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    w.set(8, -10, 8, "apoc_facility:ration_box", {"facing": "south"}, loot_marks(base=26))                   # Locked #1
    w.set(10, -10, 8, "apoc_facility:ration_box", {"facing": "south"}, loot_marks(base=26))                  # Locked #2
    w.set(13, -10, 8, "apoc_facility:medical_refrigerator", {"facing": "west", "state": "on"}, loot_marks(base=28))  # Locked #3
    w.set(13, -10, 11, "apoc_facility:pharmacy_glass_cabinet", {"facing": "west", "condition": "stocked"}, loot_marks(base=28))  # Locked #4
    w.set(8, -10, 13, "apoc_facility:first_aid_kit", {"facing": "east"}, loot_marks(base=26))                # Locked #5

    # Vault #2: Prepper Heavy Munitions Armory (KEY_ONLY, military_armory)
    _build_vault(
        w,
        x0=43, z0=42, x1=58, z1=50,
        door_pos=(44, -10, 46),
        door_block="apoc_facility:vault_steel_door",
        door_facing="west",
        lock_categories=["apoc_facility:military_armory"],
        lock_mode="key",
        exit_btn=(45, -9, 45, "east"),
        alcove_pos=(43, -10, 46),
    )
    w.set(49, -8, 46, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    w.set(54, -8, 46, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    w.set(48, -10, 44, "apoc_facility:weapon_case_left", {"facing": "south"}, loot_marks(base=30))           # Locked #6
    w.set(49, -10, 44, "apoc_facility:weapon_case_right", {"facing": "south"})
    w.set(52, -10, 44, "apoc_facility:weapon_case_left", {"facing": "south"}, loot_marks(base=32))           # Locked #7
    w.set(53, -10, 44, "apoc_facility:weapon_case_right", {"facing": "south"})
    w.set(56, -10, 45, "apoc_facility:ammo_shelf", {"facing": "west"}, loot_marks(base=30))                  # Locked #8
    w.set(56, -10, 47, "apoc_facility:ammo_crate", {"facing": "west"}, loot_marks(base=30))                  # Locked #9
    w.set(51, -10, 48, "apoc_facility:equipment_crate", {"facing": "north"}, loot_marks(base=30))            # Locked #10

    # Vault #3: Prepper Inner Doomsday Panic Vault (KEYCARD_ONLY, bunker_core Red Keycard)
    _build_vault(
        w,
        x0=43, z0=51, x1=58, z1=58,
        door_pos=(44, -10, 54),
        door_block="apoc_facility:blast_airlock_door",
        door_facing="west",
        lock_categories=None,
        lock_mode="keycard",
        exit_btn=(45, -9, 53, "east"),
        alcove_pos=(43, -10, 54),
        reader_pos=(42, -9, 53, "west", ["apoc_facility:bunker_core"]),
    )
    w.set(49, -8, 54, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    w.set(54, -8, 54, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    w.set(56, -10, 53, "apoc_facility:commercial_safe", {"facing": "west"}, loot_marks(base=42))             # Locked #11
    w.set(56, -10, 56, "apoc_facility:commercial_safe", {"facing": "west"}, loot_marks(base=40))             # Locked #12
    w.set(48, -10, 53, "apoc_facility:weapon_case_left", {"facing": "south"}, loot_marks(base=38))           # Locked #13
    w.set(49, -10, 53, "apoc_facility:weapon_case_right", {"facing": "south"})
    w.set(52, -10, 53, "apoc_facility:weapon_case_left", {"facing": "south"}, loot_marks(base=40))           # Locked #14
    w.set(53, -10, 53, "apoc_facility:weapon_case_right", {"facing": "south"})
    w.set(48, -10, 56, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=38))               # Locked #15
    w.set(52, -10, 56, "apoc_facility:ammo_crate", {"facing": "north"}, loot_marks(base=36))                 # Locked #16

    # --- 6. Furnishings, Stockpiles & Equipment Across All Operational Underground Wings ------------------------
    # 6a. Hatch Airlock & Mudroom (x=29..37, z=7..16)
    w.set(29, -10, 8, "apoc_facility:tall_locker_bottom", {"facing": "east"}, loot_marks(base=16))           # Unlocked #8
    w.set(29, -9, 8, "apoc_facility:tall_locker_top", {"facing": "east"})
    w.set(29, -10, 10, "apoc_facility:tall_locker_bottom", {"facing": "east"}, loot_marks(base=16))          # Unlocked #9
    w.set(29, -9, 10, "apoc_facility:tall_locker_top", {"facing": "east"})
    w.set(29, -10, 13, "apoc_facility:steel_wardrobe", {"facing": "east"}, loot_marks(base=18))              # Unlocked #10
    w.set(37, -10, 8, "apoc_facility:first_aid_kit", {"facing": "west"}, loot_marks(base=18))                # Unlocked #11
    w.set(37, -9, 11, "apoc_facility:hazmat_rack", {"facing": "west"})
    w.set(37, -9, 14, "apoc_facility:bunker_wall_clock", {"facing": "west", "state": "on"})
    w.set(29, -10, 15, "apoc_facility:fire_extinguisher", {"facing": "east"})

    # 6b. North-West Security, CCTV & Shortwave Radio Room (x=17..27, z=6..16)
    w.set(18, -10, 6, "apoc_facility:radio_station", {"facing": "south", "state": "on"})
    w.set(20, -10, 6, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    w.set(24, -10, 6, "apoc_facility:server_rack", {"facing": "south", "state": "on"})
    w.set(26, -10, 6, "apoc_facility:server_rack", {"facing": "south", "state": "on"})
    w.set(17, -9, 9, "apoc_facility:soviet_gauge_panel", {"facing": "east", "state": "on"})
    w.set(17, -10, 11, "apoc_facility:electronics_shelf", {"facing": "east", "condition": "stocked"}, loot_marks(base=22))  # Unlocked #12
    w.set(17, -10, 13, "apoc_facility:medical_file_cabinet", {"facing": "east"}, loot_marks(base=20))        # Unlocked #13
    w.set(27, -10, 10, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=22))                # Unlocked #14
    w.set(27, -10, 13, "apoc_facility:steel_footlocker", {"facing": "west"}, loot_marks(base=20))            # Unlocked #15
    w.set(20, -10, 8, "apoc_facility:folding_chair", {"facing": "north"})

    # 6c. North-East Diesel Generator & Water Filtration Plant (x=39..57, z=6..16, 4-tall)
    w.set(42, -10, 7, "apoc_facility:field_generator", {"facing": "south", "state": "on"})
    w.set(46, -10, 7, "apoc_facility:field_generator", {"facing": "south", "state": "on"})
    w.set(39, -10, 10, "apoc_facility:oil_drum", {"facing": "east"})
    w.set(39, -10, 11, "apoc_facility:oil_drum", {"facing": "east"})
    w.set(39, -10, 12, "apoc_facility:fuel_jerrycan", {"facing": "east"})
    w.set(57, -10, 8, "apoc_facility:oil_drum", {"facing": "west"})
    w.set(57, -10, 9, "apoc_facility:fuel_jerrycan", {"facing": "west"})
    w.set(57, -10, 11, "apoc_facility:water_jerrycan", {"facing": "west"})
    w.set(57, -10, 12, "apoc_facility:water_jerrycan", {"facing": "west"})
    w.set(57, -10, 14, "apoc_facility:hardware_shelf", {"facing": "west", "condition": "stocked"}, loot_marks(base=22))  # Unlocked #16
    w.set(57, -10, 15, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=22))             # Unlocked #17
    w.set(44, -10, 15, "apoc_facility:industrial_shelf", {"facing": "north", "condition": "stocked"}, loot_marks(base=20))  # Unlocked #18
    w.set(46, -10, 15, "apoc_facility:pallet_cargo", {"facing": "north"}, loot_marks(base=20))               # Unlocked #19
    w.set(50, -9, 6, "apoc_facility:electric_breaker", {"facing": "south", "state": "on"})
    w.set(52, -9, 6, "apoc_facility:soviet_gauge_panel", {"facing": "south", "state": "on"})
    for px in range(40, 56):
        w.set(px, -8, 6, "apoc_facility:bunker_wall_pipes", {"facing": "south"})

    # 6d. West Bulk Food, Water & Cold-Storage Warehouse (x=6..17, z=19..39, 4-tall)
    # West wall bulk shelves & cold storage (x=6)
    for sz in (21, 22, 23, 26, 27, 28, 31, 32):
        w.set(6, -10, sz, "apoc_facility:supermarket_shelf", {"facing": "east", "condition": "stocked"}, loot_marks(base=18))  # Unlocked #20..27
    w.set(6, -10, 34, "apoc_facility:display_cooler", {"facing": "east", "state": "on"}, loot_marks(base=20))  # Unlocked #28
    w.set(6, -10, 35, "apoc_facility:display_cooler", {"facing": "east", "state": "on"}, loot_marks(base=20))  # Unlocked #29
    w.set(6, -10, 39, "apoc_facility:chest_freezer", {"facing": "north"}, loot_marks(base=20))                 # Unlocked #30
    w.set(8, -10, 39, "apoc_facility:chest_freezer", {"facing": "north"}, loot_marks(base=20))                 # Unlocked #31
    w.set(10, -10, 39, "apoc_facility:chest_freezer", {"facing": "north"}, loot_marks(base=20))                # Unlocked #32
    # Center island food & ration stacks (x=11..12, leaving aisles at x=8..10 and x=13..16 clear!)
    for rz in (26, 28, 30, 32):
        w.set(11, -10, rz, "apoc_facility:ration_box", {"facing": "west"}, loot_marks(base=18))                # Unlocked #33..36
        w.set(12, -10, rz, "apoc_facility:industrial_shelf", {"facing": "east", "condition": "stocked"}, loot_marks(base=20))  # Unlocked #37..40
    # East warehouse wall pallets & water reserve (x=17, clear of doorways z=23..25 & z=34..36)
    w.set(17, -10, 20, "apoc_facility:pallet_cargo", {"facing": "west"}, loot_marks(base=18))                  # Unlocked #41
    w.set(17, -10, 21, "apoc_facility:water_jerrycan", {"facing": "west"})
    w.set(17, -10, 28, "apoc_facility:pallet_cargo", {"facing": "west"}, loot_marks(base=20))                  # Unlocked #42
    w.set(17, -10, 30, "apoc_facility:ration_box", {"facing": "west"}, loot_marks(base=18))                    # Unlocked #43
    w.set(17, -10, 31, "apoc_facility:ration_box", {"facing": "west"}, loot_marks(base=18))                    # Unlocked #44
    w.set(17, -10, 38, "apoc_facility:display_cooler", {"facing": "west", "state": "on"}, loot_marks(base=20))  # Unlocked #45
    w.set(14, -10, 39, "apoc_facility:pallet_cargo", {"facing": "north"}, loot_marks(base=20))                 # Unlocked #46

    # 6e. Central Juggernaut Heavy Welding & Maintenance Arena (x=23..38, z=22..38, 4-tall)
    # Four industrial steel gantry pillars framing the inner boss rail loop (clear of rail lines x=25,31,36 & z=25,30,35)
    for px, pz in ((27, 27), (34, 27), (27, 33), (34, 33)):
        w.fill(px, -10, pz, px, -7, pz, "minecraft:iron_block")
        w.set(px, -10, pz, "apoc_facility:bunker_dado_concrete")
    # Arena perimeter workbenches, armor stands, crates, and floodlights (kept tight to outer arena walls)
    w.set(23, -10, 22, "apoc_facility:gun_workbench", {"facing": "south"})
    w.set(25, -10, 22, "apoc_facility:hardware_shelf", {"facing": "south", "condition": "stocked"}, loot_marks(base=24))  # Unlocked #47
    w.set(27, -10, 22, "apoc_facility:ammo_crate", {"facing": "south"}, loot_marks(base=24))                  # Unlocked #48
    w.set(35, -10, 22, "apoc_facility:armor_stand_military", {"facing": "south"})
    w.set(38, -10, 22, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=24))              # Unlocked #49
    w.set(23, -10, 38, "apoc_facility:oil_drum", {"facing": "north"})
    w.set(25, -10, 38, "apoc_facility:equipment_crate", {"facing": "north"}, loot_marks(base=24))             # Unlocked #50
    w.set(35, -10, 38, "apoc_facility:ammo_crate", {"facing": "north"}, loot_marks(base=24))                  # Unlocked #51
    w.set(38, -10, 38, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=26))                 # Unlocked #52
    w.set(23, -10, 25, "apoc_facility:floodlight", {"facing": "east", "state": "on"})
    w.set(38, -10, 34, "apoc_facility:floodlight", {"facing": "west", "state": "on"})

    # 6f. East Heavy Munitions, Reloading & Gunsmithing Magazine (x=44..57, z=19..40, 4-tall)
    # East wall ordnance & ammo racks (x=57)
    for az in (21, 22, 24, 25):
        w.set(57, -10, az, "apoc_facility:ammo_shelf", {"facing": "west"}, loot_marks(base=24))               # Unlocked #53..56
    w.set(57, -10, 27, "apoc_facility:ordnance_rack", {"facing": "west"})
    w.set(57, -10, 29, "apoc_facility:ordnance_rack", {"facing": "west"})
    for az in (31, 32, 34, 35):
        w.set(57, -10, az, "apoc_facility:ammo_crate", {"facing": "west"}, loot_marks(base=24))               # Unlocked #57..60
    # Center-east reloading benches & ammo islands (x=53, leaving aisles at x=46, x=50, x=55 clear!)
    w.set(53, -10, 23, "apoc_facility:gun_workbench", {"facing": "west"})
    w.set(53, -10, 25, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=26))              # Unlocked #61
    w.set(53, -10, 29, "apoc_facility:ammo_crate", {"facing": "west"}, loot_marks(base=24))                   # Unlocked #62
    w.set(53, -10, 31, "apoc_facility:ammo_crate", {"facing": "west"}, loot_marks(base=24))                   # Unlocked #63
    w.set(53, -10, 34, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=26))                 # Unlocked #64
    # West side of munitions hall (x=44, clear of doorways z=23..25 & z=35..37)
    w.set(44, -10, 20, "apoc_facility:equipment_crate", {"facing": "east"}, loot_marks(base=24))              # Unlocked #65
    w.set(44, -10, 28, "apoc_facility:weapon_rack", {"facing": "east", "state": "loaded"})
    w.set(44, -10, 30, "apoc_facility:weapon_rack", {"facing": "east", "state": "loaded"})
    w.set(44, -10, 32, "apoc_facility:equipment_crate", {"facing": "east"}, loot_marks(base=26))              # Unlocked #66
    w.set(47, -10, 40, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=26))                # Unlocked #67

    # 6g. South-West Prepper Living Quarters, Diner & Hydroponics Bay (x=6..25, z=44..57, 3-tall)
    # Diner & Lounge (x=15..25, z=44..57)
    w.set(25, -10, 45, "apoc_facility:vending_machine", {"facing": "west", "state": "on"}, loot_marks(base=18))  # Unlocked #68
    w.set(25, -10, 47, "apoc_facility:display_cooler", {"facing": "west", "state": "on"}, loot_marks(base=18))   # Unlocked #69
    w.set(25, -10, 49, "apoc_facility:field_stove", {"facing": "west"})
    w.set(25, -10, 51, "apoc_facility:water_dispenser_military", {"facing": "west"})
    w.set(22, -10, 53, "apoc_facility:mess_table", {"facing": "north"})
    w.set(23, -10, 53, "apoc_facility:mess_table", {"facing": "north"})
    w.set(22, -10, 52, "apoc_facility:mess_bench", {"facing": "south"})
    w.set(23, -10, 54, "apoc_facility:mess_bench", {"facing": "north"})
    # Bunk sleeping area (x=15..19, z=54..57)
    w.set(16, -10, 56, "minecraft:blue_bed", {"facing": "south", "part": "head", "occupied": "false"})
    w.set(16, -10, 55, "minecraft:blue_bed", {"facing": "south", "part": "foot", "occupied": "false"})
    w.set(18, -10, 57, "apoc_facility:steel_wardrobe", {"facing": "north"}, loot_marks(base=20))              # Unlocked #70
    w.set(20, -10, 57, "apoc_facility:steel_footlocker", {"facing": "north"}, loot_marks(base=18))            # Unlocked #71
    w.set(25, -10, 56, "apoc_facility:ration_box", {"facing": "west"}, loot_marks(base=18))                   # Unlocked #72
    # Hydroponics Grow Bay (x=6..13, z=44..57)
    for gx in (7, 10):
        w.fill(gx, -10, 45, gx + 1, -10, 48, "minecraft:farmland")
        w.fill(gx, -9, 45, gx + 1, -9, 48, "minecraft:wheat")
        w.fill(gx, -10, 52, gx + 1, -10, 55, "minecraft:farmland")
        w.fill(gx, -9, 52, gx + 1, -9, 55, "minecraft:carrots")
    w.set(6, -10, 50, "apoc_facility:water_jerrycan", {"facing": "east"})
    w.set(6, -10, 51, "apoc_facility:pallet_cargo", {"facing": "east"}, loot_marks(base=18))                  # Unlocked #73
    w.set(13, -10, 56, "apoc_facility:ration_box", {"facing": "west"}, loot_marks(base=18))                   # Unlocked #74

    # 6h. South-Center Medical & Trauma Dispensary (x=27..38, z=44..57, 3-tall)
    for mz in (46, 48, 50):
        w.set(27, -10, mz, "apoc_facility:pharmacy_glass_cabinet", {"facing": "east", "condition": "stocked"}, loot_marks(base=22))  # Unlocked #75..77
    w.set(27, -10, 53, "apoc_facility:medical_refrigerator", {"facing": "east", "state": "on"}, loot_marks(base=22))  # Unlocked #78
    w.set(27, -10, 55, "apoc_facility:medical_refrigerator", {"facing": "east", "state": "on"}, loot_marks(base=22))  # Unlocked #79
    w.set(29, -10, 57, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=22))               # Unlocked #80
    w.set(31, -10, 57, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=22))               # Unlocked #81
    w.set(38, -10, 46, "apoc_facility:medicine_cabinet", {"facing": "west"}, loot_marks(base=22))             # Unlocked #82
    w.set(38, -10, 48, "apoc_facility:medicine_cabinet", {"facing": "west"}, loot_marks(base=22))             # Unlocked #83
    w.set(38, -10, 50, "apoc_facility:crash_cart", {"facing": "west"}, loot_marks(base=24))                   # Unlocked #84
    w.set(38, -10, 52, "apoc_facility:scrub_sink", {"facing": "west"})
    w.set(35, -10, 52, "apoc_facility:iv_stand", {"facing": "west"})
    # Template military_hospital_bed swapped to apoc_medical:folding_surgery_bed by other_mods processor
    w.set(36, -10, 54, "apoc_facility:military_hospital_bed_head", {"facing": "west"})
    w.set(37, -10, 54, "apoc_facility:military_hospital_bed_foot", {"facing": "west"})

    # Corridor industrial wall pipes (on side walls, never blocking doorways or rails)
    for cx in range(25, 30):
        w.set(cx, -9, 20, "apoc_facility:bunker_wall_pipes", {"facing": "north"})
    for cx in range(34, 39):
        w.set(cx, -9, 40, "apoc_facility:bunker_wall_pipes", {"facing": "south"})

    # --- 7. Overhead Boss Traversal Network (apoc_facility:ceiling_rail + 4 apoc_facility:rail_motor) -----------
    def rail_line_x(x0: int, x1: int, y: int, z: int) -> None:
        for rx in range(min(x0, x1), max(x0, x1) + 1):
            w.set(rx, y, z, "apoc_facility:ceiling_rail")

    def rail_line_z(x: int, y: int, z0: int, z1: int) -> None:
        for rz in range(min(z0, z1), max(z0, z1) + 1):
            w.set(x, y, rz, "apoc_facility:ceiling_rail")

    # 7a. Main 3-Tall Corridor Loop (y=-8, mount=flush)
    rail_line_x(20, 41, -8, 19)  # North Corridor
    rail_line_x(20, 41, -8, 41)  # South Corridor
    rail_line_z(20, -8, 19, 41)  # West Corridor
    rail_line_z(41, -8, 19, 41)  # East Corridor

    # 7b. Central Juggernaut Welding Arena (4-tall hall, y=-7, mount=drop)
    # Doorway connectors from 3-tall corridor ring (y=-8) stepping cleanly up dy=+1 into 4-tall arena (y=-7)
    rail_line_z(31, -8, 20, 21)   # North doorway -> steps up to (31, -7, 22)
    rail_line_z(31, -8, 39, 40)   # South doorway -> steps up to (31, -7, 38)
    rail_line_x(21, 22, -8, 30)   # West doorway  -> steps up to (23, -7, 30)
    rail_line_x(39, 40, -8, 30)   # East doorway  -> steps up to (38, -7, 30)
    # Central crossroad & inner arena gantry loop at y=-7
    rail_line_x(23, 38, -7, 30)
    rail_line_z(31, -7, 22, 38)
    rail_line_x(25, 36, -7, 25)
    rail_line_x(25, 36, -7, 35)
    rail_line_z(25, -7, 25, 35)
    rail_line_z(36, -7, 25, 35)
    # Rail Motor #3: Arena gantry service motor (ceiling-mounted on NE gantry spur)
    w.set(36, -7, 24, "apoc_facility:rail_motor", {"facing": "south", "powered": "true", "broken": "false"})

    # 7c. North-East Diesel Power & Water Plant (4-tall hall, y=-7, mount=drop)
    rail_line_z(41, -8, 17, 18)   # North Corridor -> Power Plant doorway -> steps up to (41, -7, 16)
    rail_line_z(41, -7, 13, 16)
    rail_line_x(41, 54, -7, 13)
    rail_line_z(50, -7, 13, 16)   # Link south to Munitions Hall
    rail_line_z(50, -8, 17, 18)   # 3-tall doorway tunnel between Power Plant & Munitions Hall
    rail_line_z(54, -7, 7, 13)    # Spur to Motor #1 on North generator wall
    # Rail Motor #1: Power Plant wall-mounted breaker motor
    w.set(54, -7, 6, "apoc_facility:rail_motor", {"facing": "south", "powered": "true", "broken": "false"})

    # 7d. West Bulk Food & Cold Storage Warehouse (4-tall hall, y=-7, mount=drop)
    rail_line_x(18, 19, -8, 24)   # North Food doorway -> steps up to (17, -7, 24)
    rail_line_x(18, 19, -8, 35)   # South Food doorway -> steps up to (17, -7, 35)
    rail_line_x(9, 17, -7, 24)
    rail_line_x(9, 17, -7, 35)
    rail_line_z(9, -7, 22, 37)
    rail_line_z(14, -7, 22, 35)
    rail_line_x(7, 9, -7, 37)     # Spur to Motor #2 on West cold-storage wall
    # Rail Motor #2: Food Warehouse cold-storage wall breaker motor
    w.set(6, -7, 37, "apoc_facility:rail_motor", {"facing": "east", "powered": "true", "broken": "false"})

    # 7e. East Heavy Munitions & Reloading Magazine (4-tall hall, y=-7, mount=drop)
    rail_line_x(42, 43, -8, 24)   # North Munitions doorway -> steps up to (44, -7, 24)
    rail_line_x(42, 43, -8, 36)   # South Munitions doorway -> steps up to (44, -7, 36)
    rail_line_x(44, 50, -7, 24)
    rail_line_x(44, 50, -7, 36)
    rail_line_z(46, -7, 24, 36)
    rail_line_z(50, -7, 19, 38)
    rail_line_x(50, 56, -7, 38)   # Spur to Motor #4 on East magazine wall
    # Rail Motor #4: Munitions Magazine wall breaker motor
    w.set(57, -7, 38, "apoc_facility:rail_motor", {"facing": "west", "powered": "true", "broken": "false"})

    # 7f. 3-Tall Wing Spurs (y=-8, mount=flush)
    rail_line_z(22, -8, 10, 18)   # Security & Shortwave Radio Room spur
    rail_line_z(20, -8, 42, 50)   # Living Quarters & Diner spur
    rail_line_x(15, 20, -8, 50)   # Diner cross-track (Hydroponics & bunk corner remain off-rail cover)
    rail_line_z(32, -8, 42, 53)   # Medical & Trauma Dispensary spur
    rail_line_z(41, -8, 42, 54)   # Vault Access Hallway spur (patrols outside Vault #2 and Vault #3)

    # --- 8. Bright Operational Lighting Across Every Underground Room & Corridor (ALL state="on") ---------------
    # Place lamps on clear ceiling-adjacent cells (never overwriting ceiling_rail or rail_motor!)
    # Corridors (offset 1 block beside rail centerline)
    for lx in (21, 25, 29, 35, 39):
        if w.get(lx, -8, 18)[0] == "minecraft:air":
            w.set(lx, -8, 18, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
        if w.get(lx, -8, 42)[0] == "minecraft:air":
            w.set(lx, -8, 42, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    for lz in (22, 26, 33, 38):
        if w.get(19, -8, lz)[0] == "minecraft:air":
            w.set(19, -8, lz, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
        if w.get(42, -8, lz)[0] == "minecraft:air":
            w.set(42, -8, lz, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    for lz in (45, 49, 53):
        if w.get(40, -8, lz)[0] == "minecraft:air":
            w.set(40, -8, lz, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # 3-tall rooms (y=-8)
    _place_lamp_grid(w, 30, 8, 36, 15, -8, "apoc_facility:industrial_lamp", step=4)       # Airlock Mudroom
    _place_lamp_grid(w, 18, 8, 26, 15, -8, "apoc_facility:industrial_lamp", step=4)       # Security Hub
    _place_lamp_grid(w, 16, 46, 24, 55, -8, "apoc_facility:mall_ceiling_light", step=4)   # Cozy Living/Diner
    _place_lamp_grid(w, 7, 46, 12, 55, -8, "apoc_facility:cleanroom_light_panel", step=4) # Bright Hydroponics Grow Lights
    _place_lamp_grid(w, 29, 46, 37, 55, -8, "apoc_facility:cleanroom_light_panel", step=4)  # Bright Medical Dispensary

    # 4-tall halls (y=-7, skipping any rail/motor cells)
    _place_lamp_grid(w, 40, 8, 56, 15, -7, "apoc_facility:industrial_lamp", step=4)       # Power Plant
    _place_lamp_grid(w, 7, 20, 16, 38, -7, "apoc_facility:mall_ceiling_light", step=4)    # Food Warehouse
    _place_lamp_grid(w, 24, 23, 37, 37, -7, "apoc_facility:industrial_lamp", step=4)      # Central Arena
    _place_lamp_grid(w, 45, 20, 56, 39, -7, "apoc_facility:industrial_lamp", step=4)      # Munitions Hall

    # --- 9. Full Structural Audit Before Jigsaw Slicing ---------------------------------------------------------
    unlocked_cnt, locked_cnt = w.audit(
        locked_seeds=[(11, -10, 11), (50, -10, 46), (50, -10, 54)],
        entrance_seed=(28, 1, 38),
        unlocked_targets=[
            (27, 1, 30),    # Surface Cabin Living Room
            (34, 1, 29),    # Surface Cabin Kitchenette
            (25, 1, 23),    # Surface Cabin Bedroom
            (32, 1, 25),    # Surface Cabin Back Hatch Closet
            (33, -10, 12),  # Underground Hatch Airlock Mudroom
            (22, -10, 12),  # NW Security & Radio Hub
            (47, -10, 12),  # NE Diesel Power Plant
            (12, -10, 29),  # West Bulk Food Warehouse
            (11, -10, 18),  # Outside Vault #1 (military_storage)
            (31, -10, 30),  # Central Juggernaut Welding Arena
            (50, -10, 30),  # East Heavy Munitions Magazine
            (18, -10, 50),  # SW Prepper Living & Diner
            (10, -10, 50),  # SW Hydroponics Grow Bay
            (32, -10, 50),  # South Medical Dispensary
            (41, -10, 46),  # Outside Vault #2 (military_armory)
            (41, -10, 54),  # Outside Vault #3 (bunker_core Red Keycard)
        ],
        allow_weapons=False,
    )

    # Audit baked ceiling_rail + rail_motor network integrity
    rails = [(pos, props) for pos, (name, props, _) in w.cells.items() if name == "apoc_facility:ceiling_rail"]
    motors = [(pos, props) for pos, (name, props, _) in w.cells.items() if name == "apoc_facility:rail_motor"]
    assert len(motors) == 4, f"Expected 4 rail motors, found {len(motors)}"
    assert len(rails) >= 150, f"Expected >= 150 ceiling rails, found {len(rails)}"
    unpowered = [pos for pos, props in rails if props.get("powered") != "true" or props.get("broken") == "true"]
    assert not unpowered, f"Unpowered/broken ceiling rails in intact prepper_bunker: {unpowered[:10]}"
    flush_cnt = sum(1 for _, p in rails if p.get("mount") == "flush")
    drop_cnt = sum(1 for _, p in rails if p.get("mount") == "drop")
    assert flush_cnt > 40 and drop_cnt > 40, f"Expected both flush ({flush_cnt}) and drop ({drop_cnt}) rail mounts"

    return w, (unlocked_cnt, locked_cnt), len(rails), len(motors)


def main() -> None:
    for variant in ("woodland", "desert"):
        world, counts, rail_cnt, motor_cnt = build_variant(variant)
        meta = export_jigsaw_tiles(
            world=world,
            active_tiles=ACTIVE_TILES,
            root_tile=(0, 0, 0),
            tile_bounds_fn=_tile_bounds,
            tile_of_fn=_tile_of,
            anchor_name="prepper_bunker_anchor",
            anchor_local_pos=(15, GROUND_LEVEL, 15),  # global (15, 0, 15) -> max reach 48 in all 4 rotations
            start_ground_level=GROUND_LEVEL,
            struct_dir=STRUCT_BASE / variant,
            pool_dir=POOL_BASE / variant,
            processor_dir=PROCESSOR_BASE,
            pool_prefix=f"apoc_facility:prepper_bunker/{variant}",
            processor_prefix="apoc_facility:prepper_bunker",
            spawn_markers=SPAWN_MARKERS,
            surgery_beds=SURGERY_BEDS,
            ruin_breaches=0,
            include_ruined=False,
            write_pools_and_processors=True,
        )
        print(
            f"Prepper bunker ({variant}): {len(meta)} tiles, containers={counts} "
            f"(total={sum(counts)}), rails={rail_cnt}, motors={motor_cnt}"
        )


if __name__ == "__main__":
    main()
