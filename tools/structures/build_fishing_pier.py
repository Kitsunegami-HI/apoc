"""Generate the intact T1 Coastal Fishing Village Pier (fishing_pier, no desert variant, 0 locked rooms).

Bounds: X=0..35, Y=-6..15, Z=0..43 (36x22x44 <= 48^3), ground_level=6 (local Y=0 aligns with waterline seaLevel-1).
  - Landward village (Z=0..15): cobblestone lane, West Fisherman's Cottage, East Fishmonger Stall & Tackle Repair Shed,
    fish drying racks, nets, coiled rope, sign, life-ring cabinet.
  - Seaward wooden T-pier (Z=16..43): timber boardwalk & T-head on pier_piling reaching Y=-6, winch, bollards, fenders,
    warning strobe, lower side landing stage, and 2 moored fishing_skiff_wreck boats. East of the T-head, now and then, the
    cooperative's cabin boat with a hole in her side (apoc-ark's entity; without it there is none).
"""
from __future__ import annotations

import json
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, _write_sparse_nbt  # noqa: E402
from coast_rooms import pier  # noqa: E402
from nbt_writer import FULL_CUBE_BLOCKS, INDESTRUCTIBLE_BLOCKS, nbt_list  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/fishing_pier/main.nbt"
POOL_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/fishing_pier/start.json"
PROC_PATH = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/fishing_pier.json"

SPAWN_MARKERS = [
    (28, 1, 9),   # inside tackle repair shed
    (17, 2, 37),  # pier T-head platform
]

# Her middle, on the waterline (the water stands 8/9 high): beside the T-head, her bow to the shore, the side it stove in towards it.
WRECK = (30.95, 6 + 8 / 9, 36.8), {
    "id": "apoc_ark:cabin_boat", "heading": 180.0, "Rotation": nbt_list(5, [180.0, 0.0]),
    "derelict": True, "hull": 11.0, "chance": 0.5,
}


def build_fishing_pier() -> VoxelWorld:
    w = VoxelWorld(0, 35, -6, 15, 0, 43)

    # --- 1. Landward village ground & foundations (Z=0..15, waterline Y=0, walk=1) ---
    w.fill(2, -6, 2, 33, 0, 14, "minecraft:dirt")
    w.fill(2, 0, 2, 33, 0, 14, "minecraft:grass_block")
    # Sandy shoreline strip bordering the water at Z=13..15
    w.fill(0, -6, 14, 35, 0, 15, "minecraft:sand")
    # Cobblestone/gravel village lane running south to the pier
    for z in range(0, 16):
        for x in range(14, 21):
            w.set(x, 0, z, "minecraft:gravel" if x in (14, 20) and (x + z) % 3 else "apoc_facility:sidewalk_paver")
        w.fill(14, 1, z, 20, 12, z, "minecraft:air")
    # Shore path branches to cottage & market stall
    w.fill(12, 0, 7, 14, 0, 10, "minecraft:gravel")
    w.fill(20, 0, 6, 25, 0, 10, "minecraft:gravel")
    w.fill(2, 1, 2, 33, 14, 14, "minecraft:air")
    w.fill(0, 1, 15, 35, 10, 15, "minecraft:air")

    # --- 2. West Fisherman's Cottage (X=3..12, Z=3..12, Y=0..9) ---
    w.fill(3, -6, 3, 12, 0, 12, "apoc_facility:town_block_wall")
    w.fill(4, 0, 4, 11, 0, 11, "minecraft:spruce_planks")
    # Block plinth, boarded walls
    w.fill(3, 1, 3, 12, 1, 12, "apoc_facility:town_block_wall")
    w.fill(3, 2, 3, 12, 4, 12, "apoc_facility:town_wood_siding")
    w.clear_air(4, 1, 4, 11, 4, 11)
    # Corner log pillars
    for cx in (3, 12):
        for cz in (3, 12):
            w.fill(cx, 1, cz, cx, 4, cz, "minecraft:spruce_log", {"axis": "y"})
    # Gables; the tiles are laid with the rooms
    for step in range(5):
        y = 5 + step
        if step < 4:
            w.fill(3 + step, y, 3, 12 - step, y, 3, "apoc_facility:town_wood_siding")
            w.fill(3 + step, y, 12, 12 - step, y, 12, "apoc_facility:town_wood_siding")
    # Ceiling planks & warm hanging lantern
    w.fill(4, 5, 4, 11, 5, 11, "minecraft:spruce_planks")
    w.set(8, 4, 8, "minecraft:lantern", {"hanging": "true", "waterlogged": "false"})
    # Front door facing east onto the lane
    w.place_door(12, 1, 8, "minecraft:spruce_door", "east")
    w.set(13, 0, 8, "apoc_facility:sidewalk_paver")
    # Brick chimney hearth
    w.fill(4, 1, 4, 5, 9, 5, "apoc_facility:town_block_wall")
    w.set(5, 1, 5, "minecraft:campfire", {"facing": "east", "lit": "true", "signal_fire": "false", "waterlogged": "false"})
    w.set(5, 2, 5, "minecraft:air")
    # Exterior signage & life ring on south cottage wall (Z=12)
    w.set(10, 3, 13, "apoc_facility:port_wayfinding_sign", {"facing": "south", "symbol": "pier"})
    w.set(5, 2, 13, "apoc_facility:life_ring_cabinet", {"facing": "south"})

    # --- 3. East Fishmonger Stall & Tackle Repair Shed (X=22..32, Z=3..13) ---
    w.fill(22, -6, 3, 32, 0, 13, "apoc_facility:quay_concrete")
    w.fill(26, 0, 4, 31, 0, 12, "apoc_facility:pier_timber_planks")
    # Open market stall (X=22..25, Z=4..12) with spruce posts & slab awning
    for pz in (4, 8, 12):
        w.fill(22, 1, pz, 22, 3, pz, "minecraft:spruce_fence")
    w.fill(22, 4, 3, 25, 4, 13, "apoc_facility:pier_timber_slab", {"type": "bottom"})
    w.set(23, 3, 8, "minecraft:lantern", {"hanging": "true", "waterlogged": "false"})
    # Enclosed Tackle & Repair Shed (X=25..32, Z=3..13)
    w.fill(25, 1, 3, 32, 1, 13, "apoc_facility:town_block_wall")
    w.fill(25, 2, 3, 32, 5, 13, "apoc_facility:town_corrugated_rust")
    w.clear_air(26, 1, 4, 31, 4, 12)
    # A tin roof that falls to the west, over a boarded ceiling
    for i in range(10):
        y = 6 + i // 4
        w.fill(24 + i, y, 2, 24 + i, y, 14, "apoc_facility:roof_tin_red")
        for z in (3, 13):
            w.fill(24 + i, 6, z, 24 + i, y, z, "apoc_facility:town_corrugated_rust" if y > 6 else "apoc_facility:roof_tin_red")
        w.set(24 + i, y, 3, "apoc_facility:roof_tin_red")
        w.set(24 + i, y, 13, "apoc_facility:roof_tin_red")
        if i % 4 == 0 and i:
            w.fill(24 + i, y - 1, 2, 24 + i, y - 1, 14, "apoc_facility:roof_tin_red")
    w.fill(26, 5, 4, 31, 5, 12, "minecraft:spruce_planks")
    w.set(28, 4, 8, "minecraft:lantern", {"hanging": "true", "waterlogged": "false"})
    w.place_door(25, 1, 8, "minecraft:spruce_door", "west")

    # --- 4. Seaward Wooden T-Pier (Z=16..42) ---
    # Shore ramp transitioning from walk=1 (Y=0) to pier deck walk=2 (Y=1)
    w.fill(15, -6, 15, 20, 0, 16, "apoc_facility:quay_concrete")
    w.fill(16, 1, 16, 19, 1, 16, "apoc_facility:pier_timber_slab", {"type": "bottom"})
    w.fill(15, 1, 17, 20, 1, 33, "apoc_facility:pier_timber_planks")
    # Clear air above pier deck
    w.fill(15, 2, 16, 20, 6, 33, "minecraft:air")
    # Pilings underneath main pier reaching Y=-6
    for pz in (18, 22, 26, 30, 34):
        for px in (15, 20):
            w.fill(px, -6, pz, px, 0, pz, "apoc_facility:pier_piling", {"axis": "y"})
    # Side railings on main pier, leaving west opening at Z=26..28 for lower boat stage
    for pz in range(17, 34):
        if pz not in (26, 27, 28):
            w.set(15, 2, pz, "minecraft:spruce_fence")
        w.set(20, 2, pz, "minecraft:spruce_fence")
    # Tall lamp posts along the pier
    for pz in (20, 29):
        w.fill(20, 2, pz, 20, 4, pz, "apoc_facility:pier_piling", {"axis": "y"})
        w.set(20, 5, pz, "minecraft:lantern", {"hanging": "false", "waterlogged": "false"})

    # Lower West Boat Landing Stage (X=11..14, Z=24..30, deck Y=0, walk=1)
    w.fill(11, 0, 24, 14, 0, 30, "apoc_facility:pier_timber_planks")
    w.fill(11, 1, 24, 14, 4, 30, "minecraft:air")
    for px in (11, 14):
        for pz in (24, 30):
            w.fill(px, -6, pz, px, -1, pz, "apoc_facility:pier_piling", {"axis": "y"})
    # Step down from main pier Y=1 to stage Y=0
    w.set(15, 1, 27, "apoc_facility:pier_timber_slab", {"type": "bottom"})
    w.set(14, 1, 24, "apoc_facility:mooring_bollard", {"facing": "south"})
    w.set(11, 1, 29, "apoc_facility:coiled_mooring_rope", {"facing": "west"})

    # Pier T-head Platform (X=8..27, Z=34..40, deck Y=1, walk=2)
    w.fill(8, 1, 34, 27, 1, 40, "apoc_facility:pier_timber_planks")
    w.fill(8, 2, 34, 27, 7, 40, "minecraft:air")
    for px in (8, 13, 18, 23, 27):
        for pz in (34, 40):
            w.fill(px, -6, pz, px, 0, pz, "apoc_facility:pier_piling", {"axis": "y"})
    # Bollards, fenders, winch, rope & warning strobe
    for bx in (8, 15, 20, 27):
        w.set(bx, 2, 40, "apoc_facility:mooring_bollard", {"facing": "south"})
    for fx in (11, 17, 24):
        w.set(fx, 1, 41, "apoc_facility:dock_rubber_fender", {"facing": "south"})
    w.set(11, 2, 38, "apoc_facility:dock_cargo_winch", {"facing": "north"})
    w.set(25, 2, 38, "apoc_facility:coiled_mooring_rope", {"facing": "north"})
    # End strobe piling on SE corner
    w.fill(27, 2, 34, 27, 4, 34, "apoc_facility:pier_piling", {"axis": "y"})
    w.set(27, 4, 35, "apoc_facility:port_warning_strobe", {"facing": "south", "state": "on"})
    w.set(27, 5, 34, "minecraft:lantern", {"hanging": "false", "waterlogged": "false"})

    # --- 5. Two moored fishing skiffs floating at waterline Y=0 ---
    # West skiff beside lower stage (X=7..8, Z=25..28)
    w.place_fishing_skiff_wreck(8, 0, 28, "south")
    # East skiff alongside main pier (X=23..24, Z=28..31)
    w.place_fishing_skiff_wreck(23, 0, 28, "north")

    pier(w, SPAWN_MARKERS)

    # Verify spawn markers sit on full-cube solid blocks with 2 air headroom
    for mx, my, mz in SPAWN_MARKERS:
        assert w.get(mx, my, mz)[0] == "minecraft:air", f"Marker {(mx, my, mz)} blocked"
        assert w.get(mx, my + 1, mz)[0] == "minecraft:air", f"Marker {(mx, my, mz)} no headroom"
        floor = w.get(mx, my - 1, mz)[0]
        assert floor in FULL_CUBE_BLOCKS and floor not in INDESTRUCTIBLE_BLOCKS, f"Bad marker floor {floor}"

    unlocked, locked = w.audit(
        locked_seeds=[],
        entrance_seed=(17, 1, 1),
        unlocked_targets=[
            (8, 1, 8),    # Cottage interior
            (28, 1, 9),   # Tackle shed interior (spawn marker)
            (13, 1, 27),  # Lower west boat landing stage
            (17, 2, 37),  # Pier T-head (spawn marker)
            (10, 2, 37),  # T-head west winch area
            (25, 2, 37),  # T-head east crate area
            (23, 1, 9),   # Behind the stall's counters
        ],
    )
    print(f"fishing_pier audited: unlocked={unlocked}, locked={locked}")
    assert unlocked == 11 and locked == 0, f"Unexpected counts: unlocked={unlocked}, locked={locked}"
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
    n = _write_sparse_nbt(STRUCT_PATH, sx, sy, sz, cells_d, ent_d, [WRECK])

    POOL_PATH.parent.mkdir(parents=True, exist_ok=True)
    POOL_PATH.write_text(json.dumps({
        "fallback": "minecraft:empty",
        "elements": [{
            "weight": 1,
            "element": {
                "element_type": "apoc_facility:sunk_pool_element",
                "ground_level": -w.min_y,
                "location": "apoc_facility:fishing_pier/main",
                "projection": "rigid",
                "processors": "apoc_facility:fishing_pier",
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
    export_single(build_fishing_pier())
