"""Generate the intact T3 Coastal Cargo Wharf (cargo_wharf, 64x28x64, 4 Jigsaw tiles, no desert variant).

Layout (X=0..63, Y=-6..21, Z=0..63 -> 2x2 grid of 32x28x32 tiles, root_tile=(0,0,0), start_ground_level=6):
  - Landward industrial yard & factory-style transit warehouse (Z=0..30):
      gatehouse booth, box_truck_wreck + forklift_wreck, 2-story steel-truss Transit Warehouse with mezzanine
      and sealed 2-layer architectural industrial_ops Vault (blue worker card, reinforced_security_glass window,
      5 locked containers), East 2-tier corrugated container yard with 2 walk-in shipping_container_door boxes.
  - Seaward concrete quay, orange portal jib crane & moored freight barge (Z=31..63):
      quay_concrete seawall reaching Y=-6, hazard curb, fenders, bollards, winches, fuel manifold,
      climbable gantry_steel_truss crane, 2 dry gangways onto the moored freight barge with cargo hold & wheelhouse.
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, export_jigsaw_tiles  # noqa: E402
from nbt_writer import loot_marks  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/cargo_wharf"
POOL_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/cargo_wharf"
PROC_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/cargo_wharf"

ACTIVE_TILES = [(0, 0, 0), (1, 0, 0), (0, 0, 1), (1, 0, 1)]

SPAWN_MARKERS = [
    (20, 1, 20),  # Transit warehouse floor
    (16, 5, 11),  # Warehouse mezzanine
    (44, 1, 14),  # Container yard aisle
    (24, 2, 35),  # Concrete quay
    (28, 2, 48),  # Moored freight barge deck
]


def _container_box(w: VoxelWorld, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int,
                   wall: str, door_side: str | None = None) -> None:
    w.fill(x0, y0, z0, x1, y1, z1, wall)
    w.fill(x0, y1, z0, x1, y1, z1, "apoc_facility:shipping_container_roof")
    if door_side is not None:
        w.clear_air(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1)
        ym = y0 + 1
        if door_side == "west":
            zm = (z0 + z1) // 2
            w.place_door(x0, ym, zm, "apoc_facility:shipping_container_door", "west", hinge="left")
            w.place_door(x0, ym, zm + 1, "apoc_facility:shipping_container_door", "west", hinge="right")
        elif door_side == "east":
            zm = (z0 + z1) // 2
            w.place_door(x1, ym, zm, "apoc_facility:shipping_container_door", "east", hinge="right")
            w.place_door(x1, ym, zm + 1, "apoc_facility:shipping_container_door", "east", hinge="left")


def build_cargo_wharf() -> VoxelWorld:
    w = VoxelWorld(0, 63, -6, 21, 0, 63)

    # --- 1. Landward industrial yard ground & seawall quay (Z=0..38) ---
    w.fill(0, -6, 0, 63, 0, 30, "minecraft:stone")
    w.fill(0, 0, 0, 63, 0, 30, "apoc_facility:asphalt_road")
    w.fill(0, 1, 0, 63, 18, 30, "minecraft:air")
    # Perimeter fence/walls on N, W, E with wide central truck gate (X=26..37)
    for x in range(1, 63):
        if not (26 <= x <= 37):
            w.fill(x, 1, 1, x, 3, 1, "apoc_facility:wire_mesh_fence")
    for z in range(1, 31):
        w.fill(1, 1, z, 1, 3, z, "apoc_facility:wire_mesh_fence")
        w.fill(62, 1, z, 62, 3, z, "apoc_facility:wire_mesh_fence")
    # Truck road lane stripes
    for z in range(1, 30, 3):
        w.set(31, 0, z, "apoc_facility:asphalt_yellow_line")
        w.set(32, 0, z, "apoc_facility:asphalt_yellow_line")

    # NW Gatehouse Booth (X=19..24, Z=2..6)
    w.fill(19, 1, 2, 24, 4, 6, "apoc_facility:quay_concrete")
    w.clear_air(20, 1, 3, 23, 3, 5)
    w.set(24, 2, 4, "minecraft:glass_pane")
    w.set(22, 2, 6, "minecraft:glass_pane")
    w.place_door(21, 1, 6, "apoc_facility:heavy_bunker_door", "south")
    w.set(20, 1, 3, "apoc_facility:customs_file_cabinet", {"facing": "south"}, loot_marks(base=18))
    w.set(23, 1, 3, "apoc_facility:industrial_toolbox", {"facing": "west"}, loot_marks(base=16))
    w.set(24, 3, 2, "apoc_facility:port_wayfinding_sign", {"facing": "east", "symbol": "customs"})
    w.set(21, 3, 4, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})

    # Parked yard vehicles (well clear of X=31,32 and Z=31,32 seams)
    w.place_box_truck_wreck(36, 1, 9, "south")    # X=35..36, Z=5..9
    w.place_forklift_wreck(43, 1, 21, "west")     # X=43..45, Z=21..22

    # --- 2. West 2-Story Steel-Truss Transit Warehouse (X=3..29, Z=8..29) ---
    w.fill(3, 0, 8, 29, 0, 29, "apoc_facility:quay_concrete")
    w.fill(3, 1, 8, 29, 10, 29, "apoc_facility:weathered_concrete")
    w.clear_air(4, 1, 9, 28, 9, 28)
    # Corrugated industrial trim band & roof steel trusses
    for x in range(4, 29):
        w.set(x, 10, 8, "apoc_facility:shipping_container_blue")
        w.set(x, 10, 29, "apoc_facility:shipping_container_blue")
    for tx in (8, 14, 20, 26):
        w.fill(tx, 9, 9, tx, 9, 28, "apoc_facility:gantry_steel_truss")
    # Ceiling industrial lamps mounted flush against Y=10 roof slab
    for lx in (10, 18, 25):
        for lz in (14, 23):
            w.set(lx, 9, lz, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    # Wide roll-up bay openings (east onto yard road, south onto quay ramp)
    w.clear_air(29, 1, 15, 29, 4, 18)
    w.clear_air(14, 1, 29, 17, 4, 29)
    w.set(30, 5, 16, "apoc_facility:port_wayfinding_sign", {"facing": "east", "symbol": "cargo"})
    w.set(15, 5, 30, "apoc_facility:port_wayfinding_sign", {"facing": "south", "symbol": "cargo"})
    # High clerestory windows
    for x in (6, 12, 18, 24):
        w.set(x, 7, 29, "minecraft:glass_pane")
        w.set(x, 7, 8, "minecraft:glass_pane")

    # Steel mezzanine catwalk (X=4..28, Z=9..12, Y=4, walk=5) + interior stair along east wall (X=26..27)
    w.fill(13, 4, 9, 28, 4, 12, "apoc_facility:quay_concrete")
    for x in range(13, 26):
        w.set(x, 5, 12, "apoc_facility:catwalk_railing", {"facing": "north"})
    # Solid stair climbing north from (26..27, 1, 16) up to mezzanine (26..27, 4, 13)
    for step in range(4):
        sy = 1 + step
        sz = 16 - step
        w.fill(26, 1, sz, 27, sy, sz, "apoc_facility:quay_concrete")
        w.fill(26, sy, sz, 27, sy, sz, "apoc_facility:quay_concrete_stairs",
               {"facing": "north", "half": "bottom", "shape": "straight"})
    # Mezzanine unlocked containers (3)
    w.set(15, 5, 9, "apoc_facility:customs_file_cabinet", {"facing": "south"}, loot_marks(base=22))
    w.set(20, 5, 9, "apoc_facility:crew_locker", {"facing": "south"}, loot_marks(base=20))
    w.set(23, 5, 9, "apoc_facility:contraband_case", {"facing": "south"}, loot_marks(base=24))

    # Warehouse ground unlocked industrial containers (10)
    w.set(5, 1, 20, "apoc_facility:cargo_rack", {"facing": "east", "condition": "stocked"}, loot_marks(base=18))
    w.set(5, 1, 22, "apoc_facility:cargo_rack", {"facing": "east", "condition": "stocked"}, loot_marks(base=18))
    w.set(5, 1, 25, "apoc_facility:industrial_toolbox", {"facing": "east"}, loot_marks(base=18))
    w.set(5, 1, 27, "apoc_facility:mechanical_parts_crate", {"facing": "east"}, loot_marks(base=18))
    w.set(10, 1, 24, "apoc_facility:shipping_crate", {"facing": "east"}, loot_marks(base=18))
    w.set(10, 1, 25, "apoc_facility:export_supply_pallet", {"facing": "east"}, loot_marks(base=18))
    w.set(21, 1, 24, "apoc_facility:shipping_crate", {"facing": "west"}, loot_marks(base=20))
    w.set(21, 1, 25, "apoc_facility:export_supply_pallet", {"facing": "west"}, loot_marks(base=20))
    w.set(24, 1, 27, "apoc_facility:marine_junction_cabinet", {"facing": "north"}, loot_marks(base=20))
    w.set(27, 1, 27, "apoc_facility:crew_locker", {"facing": "north"}, loot_marks(base=18))

    # --- Vault #1: Sealed 2-layer Architectural industrial_ops Dispatch/Machine Shop (X=4..12, Y=-1..6, Z=9..17) ---
    # Interior air: X=6..10, Y=1..4, Z=11..15
    w.build_architectural_vault(4, -1, 9, 12, 6, 17)
    w.carve_security_glass_window(11, 2, 12, 12, 3, 14)  # panoramic east window overlooking warehouse
    w.place_door(8, 1, 17, "apoc_facility:vault_steel_door", "south")
    w.set(8, 1, 16, "minecraft:air")
    w.set(8, 2, 16, "minecraft:air")
    w.place_reader(9, 2, 18, "south", ["apoc_facility:industrial_ops"])
    w.set(7, 2, 15, "apoc_facility:emergency_exit_button", {"facing": "north"})
    w.set(8, 4, 13, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    # 5 locked containers inside industrial_ops vault (base=26..30)
    w.set(6, 1, 11, "apoc_facility:industrial_toolbox", {"facing": "south"},
          loot_marks(base=26, lock="apoc_facility:industrial_ops"))
    w.set(8, 1, 11, "apoc_facility:mechanical_parts_crate", {"facing": "south"},
          loot_marks(base=28, lock="apoc_facility:industrial_ops"))
    w.set(10, 1, 11, "apoc_facility:marine_junction_cabinet", {"facing": "south"},
          loot_marks(base=28, lock="apoc_facility:industrial_ops"))
    w.set(6, 1, 13, "apoc_facility:customs_file_cabinet", {"facing": "east"},
          loot_marks(base=28, lock="apoc_facility:industrial_ops"))
    w.set(10, 1, 15, "apoc_facility:contraband_case", {"facing": "north"},
          loot_marks(base=30, lock="apoc_facility:industrial_ops"))

    # --- 3. East 2-Tier Corrugated Container Yard (X=41..59, Z=6..28) ---
    # Red walk-in container #1 (X=48..57, Y=0..4, Z=7..11) -> door west
    _container_box(w, 48, 0, 7, 57, 4, 11, "apoc_facility:shipping_container_red", "west")
    w.set(55, 1, 8, "apoc_facility:shipping_crate", {"facing": "west"}, loot_marks(base=20))
    w.set(55, 1, 10, "apoc_facility:export_supply_pallet", {"facing": "west"}, loot_marks(base=20))
    w.set(52, 1, 8, "apoc_facility:ration_box", {"facing": "south"}, loot_marks(base=16))
    # Yellow container stacked on top
    _container_box(w, 48, 5, 7, 57, 8, 11, "apoc_facility:shipping_container_yellow")

    # Blue walk-in container #2 (X=48..57, Y=0..4, Z=15..19) -> door west (mixed cargo!)
    _container_box(w, 48, 0, 15, 57, 4, 19, "apoc_facility:shipping_container_blue", "west")
    w.set(55, 1, 16, "apoc_facility:contraband_case", {"facing": "west"}, loot_marks(base=24))
    w.set(55, 1, 18, "apoc_facility:mechanical_parts_crate", {"facing": "west"}, loot_marks(base=20))
    w.set(52, 1, 18, "apoc_facility:medicine_cabinet", {"facing": "north"}, loot_marks(base=18))
    # Green container stacked on top
    _container_box(w, 48, 5, 15, 57, 8, 19, "apoc_facility:shipping_container_green")

    # Extra yard container props & pallet (2 unlocked)
    w.set(42, 1, 10, "apoc_facility:export_supply_pallet", {"facing": "south"}, loot_marks(base=18))
    w.set(42, 1, 27, "apoc_facility:shipping_crate", {"facing": "north"}, loot_marks(base=18))
    # High-mast floodlight (8 poles + head)
    w.set(59, 1, 27, "apoc_facility:mast_pole", {"facing": "west", "foot": "true"})
    for my in range(2, 9):
        w.set(59, my, 27, "apoc_facility:mast_pole", {"facing": "west", "foot": "false"})
    w.set(59, 9, 27, "apoc_facility:mast_head", {"facing": "west", "state": "on"})

    # --- 4. Seaward Concrete Seawall Quay (Z=30..38, X=0..63, deck Y=1, walk=2) ---
    # Transition ramp at Z=30 (just north of Z=31|32 tile seam), aligned with openings
    w.fill(1, 0, 30, 62, 0, 30, "apoc_facility:quay_concrete")
    for x in range(14, 18):
        w.set(x, 1, 30, "apoc_facility:quay_concrete_stairs", {"facing": "south", "half": "bottom", "shape": "straight"})
    for x in range(30, 38):
        w.set(x, 1, 30, "apoc_facility:quay_concrete_stairs", {"facing": "south", "half": "bottom", "shape": "straight"})
    for x in range(44, 52):
        w.set(x, 1, 30, "apoc_facility:quay_concrete_stairs", {"facing": "south", "half": "bottom", "shape": "straight"})
    w.fill(1, -6, 31, 62, 1, 38, "apoc_facility:quay_concrete")
    w.fill(1, 2, 31, 62, 18, 38, "minecraft:air")
    for x in range(1, 63):
        w.set(x, 1, 38, "apoc_facility:quay_hazard_curb", {"facing": "south"})
    for bx in (6, 14, 24, 34, 46, 56):
        w.set(bx, 2, 38, "apoc_facility:mooring_bollard", {"facing": "south"})
    for fx in (10, 22, 30, 42, 52):
        w.set(fx, 1, 39, "apoc_facility:dock_rubber_fender", {"facing": "south"})
    w.set(8, 2, 35, "apoc_facility:dock_cargo_winch", {"facing": "south"})
    w.set(52, 2, 35, "apoc_facility:fuel_pipe_manifold", {"facing": "south"})
    w.set(56, 2, 35, "apoc_facility:coiled_mooring_rope", {"facing": "west"})
    # Quay unlocked containers (3)
    w.set(4, 2, 34, "apoc_facility:shipping_crate", {"facing": "east"}, loot_marks(base=20))
    w.set(54, 2, 33, "apoc_facility:industrial_toolbox", {"facing": "north"}, loot_marks(base=18))
    w.set(58, 2, 34, "apoc_facility:marine_junction_cabinet", {"facing": "west"}, loot_marks(base=20))

    # --- 5. Orange Portal Jib Crane (X=40..45, Z=33..37, Y=2..18) ---
    for cx in (40, 45):
        for cz in (33, 37):
            w.fill(cx, 2, cz, cx, 10, cz, "apoc_facility:gantry_steel_truss")
    # Crane upper machinery platform & glass cab (Y=10, walk=11)
    w.fill(40, 10, 33, 45, 10, 37, "apoc_facility:quay_concrete")
    w.fill(40, 11, 33, 45, 14, 37, "apoc_facility:gantry_steel_truss")
    w.clear_air(41, 11, 34, 44, 13, 36)
    w.fill(40, 14, 33, 45, 14, 37, "apoc_facility:quay_concrete")
    w.set(45, 11, 35, "minecraft:air")
    w.set(45, 12, 35, "minecraft:air")
    w.set(42, 11, 37, "minecraft:glass_pane")
    w.set(43, 11, 37, "minecraft:glass_pane")
    w.set(42, 15, 36, "apoc_facility:port_warning_strobe", {"facing": "south", "state": "on"})
    w.set(41, 11, 34, "apoc_facility:industrial_toolbox", {"facing": "east"}, loot_marks(base=22))
    # Horizontal jib boom cantilevered south over the barge with diagonal truss ties
    w.fill(42, 15, 33, 43, 15, 49, "apoc_facility:gantry_steel_truss")
    w.fill(42, 16, 35, 43, 18, 35, "apoc_facility:gantry_steel_truss")
    w.fill(42, 16, 36, 43, 16, 40, "apoc_facility:gantry_steel_truss")
    w.fill(42, 17, 36, 43, 17, 38, "apoc_facility:gantry_steel_truss")
    w.set(42, 12, 48, "minecraft:iron_bars")
    w.set(42, 13, 48, "minecraft:iron_bars")
    w.set(42, 14, 48, "minecraft:iron_bars")
    # Walkable steel stairs climbing from (46..54, 2, 35) west up to crane deck (45, 10, 35)
    for step in range(9):
        sx = 54 - step
        sy = 2 + step
        w.fill(sx, 2, 34, sx, sy, 34, "apoc_facility:gantry_steel_truss")
        w.fill(sx, sy, 34, sx, sy, 34, "apoc_facility:quay_concrete")
        if step < 8:
            w.set(sx, sy + 1, 34, "minecraft:air")
            w.set(sx, sy + 2, 34, "minecraft:air")
    w.fill(45, 10, 34, 46, 10, 35, "apoc_facility:quay_concrete")

    # --- 6. Moored Coastal Freight Barge (X=8..54, Z=41..58, hull Y=-3..1, deck Y=1, walk=2) ---
    # Leave water around barge as structure_void so ocean stays intact!
    w.fill(10, -3, 41, 52, 0, 58, "minecraft:gray_concrete")
    w.fill(10, 0, 41, 52, 0, 58, "minecraft:red_concrete")
    w.fill(8, 0, 43, 54, 0, 56, "minecraft:red_concrete")
    # Bow & stern tapered ends
    w.fill(8, 1, 43, 54, 1, 56, "minecraft:gray_concrete")
    w.fill(10, 1, 41, 52, 1, 58, "apoc_facility:pier_timber_planks")
    w.fill(8, 2, 41, 54, 10, 58, "minecraft:air")
    # Low steel gunwale bulwarks around barge deck (openings for 2 gangways)
    for x in range(10, 53):
        if x not in (16, 17, 18, 36, 37, 38):
            w.set(x, 2, 41, "minecraft:gray_concrete")
        w.set(x, 2, 58, "minecraft:gray_concrete")
    for z in range(42, 58):
        w.set(10, 2, z, "minecraft:gray_concrete")
        w.set(52, 2, z, "minecraft:gray_concrete")
    # 2 dry walkable timber boarding gangways from quay (Z=38, Y=1) onto barge (Z=41, Y=1)
    for gx0 in (16, 36):
        w.fill(gx0, 1, 38, gx0 + 2, 1, 41, "apoc_facility:pier_timber_planks")
        w.fill(gx0, 2, 38, gx0 + 2, 5, 41, "minecraft:air")
    # Strapped barge cargo containers (non-overlapping, keeping wide walkways)
    _container_box(w, 13, 1, 44, 21, 5, 48, "apoc_facility:shipping_container_green")
    _container_box(w, 24, 1, 49, 32, 5, 53, "apoc_facility:shipping_container_yellow")
    # Barge deck unlocked containers (5)
    w.set(23, 2, 44, "apoc_facility:shipping_crate", {"facing": "south"}, loot_marks(base=22))
    w.set(25, 2, 44, "apoc_facility:export_supply_pallet", {"facing": "south"}, loot_marks(base=22))
    w.set(34, 2, 45, "apoc_facility:cargo_rack", {"facing": "east", "condition": "stocked"}, loot_marks(base=20))
    w.set(14, 2, 52, "apoc_facility:mechanical_parts_crate", {"facing": "east"}, loot_marks(base=22))
    w.set(14, 2, 54, "apoc_facility:industrial_toolbox", {"facing": "east"}, loot_marks(base=22))
    # Barge stern wheelhouse (X=41..50, Z=44..55, Y=2..7)
    w.fill(41, 2, 44, 50, 6, 55, "minecraft:white_concrete")
    w.clear_air(42, 2, 45, 49, 5, 54)
    w.place_door(41, 2, 49, "apoc_facility:heavy_bulkhead_door", "west")
    w.set(41, 3, 47, "minecraft:glass_pane")
    w.set(41, 3, 52, "minecraft:glass_pane")
    w.set(50, 3, 49, "minecraft:glass_pane")
    w.set(46, 5, 49, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(47, 7, 49, "apoc_facility:comms_antenna", {"facing": "west"})
    w.set(40, 6, 49, "apoc_facility:port_warning_strobe", {"facing": "west", "state": "on"})
    # Wheelhouse unlocked containers (3) -> total 33 unlocked + 5 locked = 38!
    w.set(48, 2, 46, "apoc_facility:crew_locker", {"facing": "west"}, loot_marks(base=22))
    w.set(48, 2, 52, "apoc_facility:customs_file_cabinet", {"facing": "west"}, loot_marks(base=24))
    w.set(45, 2, 54, "apoc_facility:contraband_case", {"facing": "north"}, loot_marks(base=26))

    # Extra check: total container count & audit
    unlocked, locked = w.audit(
        locked_seeds=[(8, 1, 13)],
        entrance_seed=(31, 1, 1),
        unlocked_targets=[
            (21, 1, 4),   # Gatehouse
            (20, 1, 20),  # Warehouse floor
            (16, 5, 11),  # Warehouse mezzanine
            (51, 1, 9),   # Red walk-in container
            (51, 1, 17),  # Blue walk-in container
            (44, 1, 14),  # Container yard aisle
            (24, 2, 35),  # Concrete quay
            (43, 11, 35), # Portal crane cab
            (28, 2, 48),  # Barge deck
            (44, 2, 49),  # Barge wheelhouse
        ],
    )
    print(f"cargo_wharf audited: unlocked={unlocked}, locked={locked}")
    assert locked == 5, f"Expected 5 locked containers, got {locked}"

    # Export 2x2 Jigsaw tiles
    meta = export_jigsaw_tiles(
        w,
        active_tiles=ACTIVE_TILES,
        root_tile=(0, 0, 0),
        tile_bounds_fn=lambda tx, ty, tz: (tx * 32, -6, tz * 32, 32, 28, 32),
        tile_of_fn=lambda x, y, z: (x // 32, 0, z // 32),
        struct_dir=STRUCT_DIR,
        pool_dir=POOL_DIR,
        pool_prefix="apoc_facility:cargo_wharf",
        processor_dir=PROC_DIR,
        processor_prefix="apoc_facility:cargo_wharf",
        anchor_name="wharf_anchor",
        anchor_local_pos=(16, 6, 16),
        start_ground_level=6,
        spawn_markers=SPAWN_MARKERS,
        surgery_beds=[],
        ruin_breaches=0,
        include_ruined=False,
    )
    print(f"cargo_wharf exported {len(meta)} Jigsaw tiles (unlocked={unlocked}, locked={locked})")
    return w


if __name__ == "__main__":
    build_cargo_wharf()
