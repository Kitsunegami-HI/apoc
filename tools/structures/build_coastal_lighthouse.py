"""Generate the intact T2 Coastal Lighthouse Outpost (coastal_lighthouse, no desert variant, 1 storeroom_key room).

Bounds: X=0..39, Y=-6..31, Z=0..45 (40x38x46 <= 48^3), ground_level=6 (local Y=0 aligns with waterline seaLevel-1).
  - Headland compound (Z=0..23): perimeter stone wall, red-and-white striped Lighthouse Tower (walkable spiral stair to
    Y=24 gallery & glass Fresnel lighthouse_beacon_lamp room), West Keeper's House, East Diesel Generator & Maintenance
    Building with 1 sealed 2-layer architectural storeroom_key room (3 containers inside).
  - Seaward concrete supply jetty (Z=24..44): quay_concrete caissons reaching Y=-6, hazard curb, winch, bollards, fenders,
    and 1 moored fishing_skiff_wreck at waterline Y=0.
"""
from __future__ import annotations

import json
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, _write_sparse_nbt  # noqa: E402
from nbt_writer import FULL_CUBE_BLOCKS, INDESTRUCTIBLE_BLOCKS, loot_marks  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/coastal_lighthouse/main.nbt"
POOL_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/coastal_lighthouse/start.json"
PROC_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/coastal_lighthouse.json"

SPAWN_MARKERS = [
    (8, 1, 9),    # Keeper's house living room
    (28, 1, 14),  # Diesel generator bay
    (19, 2, 36),  # Concrete supply jetty
]


def build_coastal_lighthouse() -> VoxelWorld:
    w = VoxelWorld(0, 39, -6, 31, 0, 45)

    # --- 1. Headland ground & perimeter wall (Z=0..23) ---
    w.fill(1, -6, 1, 38, 0, 22, "minecraft:stone")
    w.fill(1, 0, 1, 38, 0, 22, "minecraft:grass_block")
    w.fill(0, -6, 22, 39, 0, 23, "minecraft:cobblestone")
    # Compound courtyard paving & jetty approach
    w.fill(13, 0, 0, 25, 0, 23, "minecraft:cobblestone")
    w.fill(3, 0, 18, 36, 0, 22, "apoc_facility:quay_concrete")
    w.fill(1, 1, 1, 38, 20, 22, "minecraft:air")
    # Perimeter wall with north gate (X=17..21)
    for x in range(1, 39):
        if not (17 <= x <= 21):
            w.fill(x, 1, 1, x, 2, 1, "minecraft:stone_bricks")
    for z in range(1, 22):
        w.fill(1, 1, z, 1, 2, z, "minecraft:stone_bricks")
        w.fill(38, 1, z, 38, 2, z, "minecraft:stone_bricks")
    w.set(16, 3, 1, "minecraft:lantern", {"hanging": "false", "waterlogged": "false"})
    w.set(22, 3, 1, "minecraft:lantern", {"hanging": "false", "waterlogged": "false"})

    # --- 2. Central Red-and-White Striped Lighthouse Tower (X=15..23, Z=10..18, Y=0..31) ---
    w.fill(15, -6, 10, 23, 0, 18, "minecraft:stone_bricks")
    for y in range(1, 23):
        band = "minecraft:white_concrete" if ((y - 1) // 4) % 2 == 0 else "minecraft:red_concrete"
        w.fill(15, y, 10, 23, y, 18, band)
        # Chamfered corners for round lighthouse silhouette
        for cx, cz in ((15, 10), (23, 10), (15, 18), (23, 18)):
            w.set(cx, y, cz, "minecraft:air")
    w.clear_air(16, 1, 11, 22, 22, 17)
    # Entrance door facing north toward courtyard gate
    w.place_door(19, 1, 10, "apoc_facility:heavy_bunker_door", "north")
    # Walkable inner spiral stair climbing around center column (19, 1..22, 14)
    w.fill(19, 1, 14, 19, 23, 14, "minecraft:stone_bricks")
    ring_path = [
        (17, 12), (18, 12), (19, 12), (20, 12), (21, 12),
        (21, 13), (21, 14), (21, 15), (21, 16),
        (20, 16), (19, 16), (18, 16), (17, 16),
        (17, 15), (17, 14), (17, 13),
    ]
    # Build solid stair steps hugging the inner 5x5 ring from Y=1 up to Y=23
    # Start landing at (18, 1, 11) -> step east to (19, 1, 12) then clockwise spiral up 1 block per cell
    # Wait: keep floor at Y=1 solid from door (19, 1, 11) to step 0 (20, 1, 12)
    step_y = 1
    idx = 3  # (20, 12)
    while step_y <= 22:
        sx, sz = ring_path[idx % len(ring_path)]
        w.fill(sx, step_y, sz, sx, step_y, sz, "minecraft:stone_bricks")
        if step_y > 1:
            # Support block directly below each step so there are no awkward gaps
            w.set(sx, step_y - 1, sz, "minecraft:stone_bricks")
        # Clear 3 blocks headroom directly above each step
        for hy in range(step_y + 1, min(step_y + 4, 24)):
            w.set(sx, hy, sz, "minecraft:air")
        step_y += 1
        idx += 1
    # Ensure top landing at Y=23 floor (walk=24) connects from last step to lantern room & exterior gallery
    last_x, last_z = ring_path[(idx - 1) % len(ring_path)]
    w.fill(14, 23, 9, 24, 23, 19, "apoc_facility:quay_concrete")
    # Punch stairwell hatch open right over last 3 steps so player climbs cleanly up onto Y=24!
    for back in range(1, 4):
        bx, bz = ring_path[(idx - back) % len(ring_path)]
        w.set(bx, 23, bz, "minecraft:air")
    w.fill(14, 24, 9, 24, 30, 19, "minecraft:air")
    # Gallery perimeter iron railings
    for x in range(14, 25):
        w.set(x, 24, 9, "minecraft:iron_bars")
        w.set(x, 24, 19, "minecraft:iron_bars")
    for z in range(9, 20):
        w.set(14, 24, z, "minecraft:iron_bars")
        w.set(24, 24, z, "minecraft:iron_bars")
    # Glass-enclosed Fresnel Lantern Room (X=16..22, Z=11..17, Y=24..27)
    for y in (24, 25, 26, 27):
        for x in range(16, 23):
            for z in (11, 17):
                if not (y in (24, 25) and x == 19 and z == 17):
                    w.set(x, y, z, "minecraft:glass_pane" if y in (25, 26) else "minecraft:red_concrete")
        for z in range(12, 17):
            for x in (16, 22):
                w.set(x, y, z, "minecraft:glass_pane" if y in (25, 26) else "minecraft:red_concrete")
    # Bright 3-tall Fresnel Beacon Lamp Core
    for ly in (24, 25, 26):
        w.set(19, ly, 14, "apoc_facility:lighthouse_beacon_lamp", {"facing": "south", "state": "on"})
    # Red cupola dome roof & lightning spire
    w.fill(16, 28, 11, 22, 28, 17, "minecraft:red_concrete")
    w.fill(17, 29, 12, 21, 29, 16, "minecraft:red_concrete")
    w.fill(18, 30, 13, 20, 30, 15, "minecraft:red_concrete")
    w.set(19, 31, 14, "minecraft:iron_bars")
    # Tower doorway lintel sign
    w.set(19, 3, 9, "apoc_facility:port_wayfinding_sign", {"facing": "north", "symbol": "anchor"})

    # --- 3. West Keeper's House (X=3..12, Z=5..16) ---
    w.fill(3, -6, 5, 12, 0, 16, "minecraft:stone_bricks")
    w.fill(4, 0, 6, 11, 0, 15, "minecraft:spruce_planks")
    w.fill(3, 1, 5, 12, 4, 16, "minecraft:white_concrete")
    w.fill(3, 1, 5, 12, 1, 16, "minecraft:stone_bricks")
    w.clear_air(4, 1, 6, 11, 4, 15)
    # Pitched dark oak roof
    for step in range(5):
        y = 5 + step
        w.fill(2 + step, y, 4, 2 + step, y, 17, "minecraft:dark_oak_planks")
        w.fill(13 - step, y, 4, 13 - step, y, 17, "minecraft:dark_oak_planks")
        if step < 4:
            w.fill(3 + step, y, 5, 12 - step, y, 5, "minecraft:white_concrete")
            w.fill(3 + step, y, 16, 12 - step, y, 16, "minecraft:white_concrete")
    w.fill(4, 5, 6, 11, 5, 15, "minecraft:spruce_planks")
    w.set(8, 4, 10, "minecraft:lantern", {"hanging": "true", "waterlogged": "false"})
    w.place_door(12, 1, 10, "minecraft:spruce_door", "east")
    w.set(3, 2, 10, "minecraft:glass_pane")
    w.set(8, 2, 16, "minecraft:glass_pane")
    w.set(8, 2, 5, "minecraft:glass_pane")
    # Partition wall splitting quarters & duty office
    w.fill(4, 1, 11, 11, 4, 11, "minecraft:spruce_planks")
    w.clear_air(7, 1, 11, 8, 2, 11)
    # Unlocked containers in Keeper's House (5)
    w.set(4, 1, 6, "apoc_facility:crew_locker", {"facing": "south"}, loot_marks(base=16))
    w.set(6, 1, 6, "apoc_facility:ration_box", {"facing": "south"}, loot_marks(base=14))
    w.set(10, 1, 6, "apoc_facility:customs_file_cabinet", {"facing": "south"}, loot_marks(base=18))
    w.set(4, 1, 14, "apoc_facility:first_aid_kit", {"facing": "east"}, loot_marks(base=16))
    w.set(10, 1, 14, "apoc_facility:shipping_crate", {"facing": "north"}, loot_marks(base=18))
    w.set(6, 1, 14, "apoc_facility:mess_table", {"facing": "north"})

    # --- 4. East Diesel Generator & Maintenance Building (X=26..36, Z=4..18) ---
    w.fill(26, -6, 4, 36, 0, 18, "apoc_facility:quay_concrete")
    w.fill(26, 1, 4, 36, 6, 18, "apoc_facility:quay_concrete")
    w.clear_air(27, 1, 11, 35, 5, 17)
    w.set(27, 5, 14, "apoc_facility:industrial_lamp", {"facing": "east", "state": "on"})
    w.set(32, 5, 14, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.place_door(26, 1, 14, "apoc_facility:heavy_bunker_door", "west")
    # Generator bay props & unlocked containers (4)
    w.set(34, 1, 16, "apoc_facility:field_generator", {"facing": "west", "state": "on"})
    w.set(35, 1, 14, "apoc_facility:fuel_pipe_manifold", {"facing": "west"})
    w.set(35, 1, 12, "apoc_facility:marine_junction_cabinet", {"facing": "west"}, loot_marks(base=18))
    w.set(32, 1, 17, "apoc_facility:industrial_toolbox", {"facing": "north"}, loot_marks(base=18))
    w.set(29, 1, 17, "apoc_facility:mechanical_parts_crate", {"facing": "north"}, loot_marks(base=18))
    w.set(27, 1, 16, "apoc_facility:cargo_rack", {"facing": "east", "condition": "stocked"}, loot_marks(base=16))

    # Sealed 2-layer Architectural storeroom_key Room (X=27..35, Y=-1..6, Z=4..10)
    # Interior air: X=29..33, Y=1..4, Z=6..8
    w.build_architectural_vault(27, -1, 4, 35, 6, 10)
    # 2-layer security glass window overlooking generator bay
    w.carve_security_glass_window(32, 2, 9, 33, 3, 10)
    # Locked armory_grate_door opening south into generator bay
    w.place_door(30, 1, 10, "apoc_facility:armory_grate_door", "south",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    w.set(30, 1, 9, "minecraft:air")
    w.set(30, 2, 9, "minecraft:air")
    # Emergency exit button mounted on inner south wall (Z=9 is sturdy) facing north
    w.set(29, 2, 8, "apoc_facility:emergency_exit_button", {"facing": "north"})
    w.set(31, 4, 7, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    # Locked containers inside storeroom (3)
    w.set(29, 1, 6, "apoc_facility:export_supply_pallet", {"facing": "south"},
          loot_marks(base=22, lock="apoc_facility:military_storage"))
    w.set(31, 1, 6, "apoc_facility:mechanical_parts_crate", {"facing": "south"},
          loot_marks(base=24, lock="apoc_facility:military_storage"))
    w.set(33, 1, 6, "apoc_facility:contraband_case", {"facing": "south"},
          loot_marks(base=25, lock="apoc_facility:military_storage"))

    # Courtyard unlocked containers (2)
    w.set(10, 1, 20, "apoc_facility:shipping_crate", {"facing": "south"}, loot_marks(base=16))
    w.set(25, 1, 20, "apoc_facility:export_supply_pallet", {"facing": "south"}, loot_marks(base=16))
    w.set(26, 2, 19, "apoc_facility:life_ring_cabinet", {"facing": "south"})

    # --- 5. Seaward Concrete Supply Jetty (Z=24..43, X=16..22, deck Y=1, walk=2) ---
    w.fill(16, 1, 24, 22, 1, 43, "apoc_facility:quay_concrete")
    w.fill(16, 2, 24, 22, 7, 43, "minecraft:air")
    # Concrete caisson supports reaching Y=-6
    for pz in (26, 32, 38, 42):
        w.fill(16, -6, pz, 22, 0, pz, "apoc_facility:quay_concrete")
    # Ramp step from courtyard (Y=0) onto jetty (Y=1)
    w.fill(17, 1, 23, 21, 1, 23, "apoc_facility:quay_concrete_stairs", {"facing": "south", "half": "bottom", "shape": "straight"})
    # Hazard curbs on jetty edges
    for z in range(25, 43):
        w.set(16, 1, z, "apoc_facility:quay_hazard_curb", {"facing": "west"})
        w.set(22, 1, z, "apoc_facility:quay_hazard_curb", {"facing": "east"})
    # Jetty bollards, fenders, winch, warning strobe & sign
    for bz in (28, 35, 42):
        w.set(16, 2, bz, "apoc_facility:mooring_bollard", {"facing": "west"})
        w.set(22, 2, bz, "apoc_facility:mooring_bollard", {"facing": "east"})
    for fz in (30, 38):
        w.set(23, 1, fz, "apoc_facility:dock_rubber_fender", {"facing": "east"})
    w.set(19, 2, 41, "apoc_facility:dock_cargo_winch", {"facing": "north"})
    w.fill(16, 2, 43, 16, 4, 43, "apoc_facility:pier_piling", {"axis": "y"})
    w.set(16, 4, 44, "apoc_facility:port_warning_strobe", {"facing": "south", "state": "on"})
    w.set(16, 5, 43, "minecraft:lantern", {"hanging": "false", "waterlogged": "false"})
    # Jetty unlocked containers (2) -> 16 total (13 unlocked + 3 locked)
    w.set(18, 2, 32, "apoc_facility:shipping_crate", {"facing": "east"}, loot_marks(base=18))
    w.set(20, 2, 39, "apoc_facility:industrial_toolbox", {"facing": "west"}, loot_marks(base=18))

    # --- 6. Moored fishing skiff alongside east jetty face at waterline Y=0 ---
    w.place_fishing_skiff_wreck(25, 0, 32, "north")

    for mx, my, mz in SPAWN_MARKERS:
        assert w.get(mx, my, mz)[0] == "minecraft:air", f"Marker {(mx, my, mz)} blocked"
        assert w.get(mx, my + 1, mz)[0] == "minecraft:air", f"Marker {(mx, my, mz)} no headroom"
        floor = w.get(mx, my - 1, mz)[0]
        assert floor in FULL_CUBE_BLOCKS and floor not in INDESTRUCTIBLE_BLOCKS, f"Bad marker floor {floor}"

    unlocked, locked = w.audit(
        locked_seeds=[(31, 1, 7)],
        entrance_seed=(19, 1, 2),
        unlocked_targets=[
            (8, 1, 9),    # Keeper's house
            (8, 1, 14),   # Keeper's back room
            (28, 1, 14),  # Generator bay
            (19, 1, 11),  # Lighthouse ground entry
            (19, 24, 18), # Lighthouse top exterior gallery
            (19, 2, 36),  # Concrete supply jetty
        ],
    )
    print(f"coastal_lighthouse audited: unlocked={unlocked}, locked={locked}")
    assert unlocked == 13 and locked == 3, f"Unexpected counts: unlocked={unlocked}, locked={locked}"
    return w


def export_single(w: VoxelWorld) -> None:
    sx = w.max_x - w.min_x + 1
    sy = w.max_y - w.min_y + 1
    sz = w.max_z - w.min_z + 1
    assert sx <= 48 and sy <= 48 and sz <= 48
    cells_d = {}
    ent_d = {}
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
                "ground_level": -w.min_y,
                "location": "apoc_facility:coastal_lighthouse/main",
                "projection": "rigid",
                "processors": "apoc_facility:coastal_lighthouse",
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
    export_single(build_coastal_lighthouse())
