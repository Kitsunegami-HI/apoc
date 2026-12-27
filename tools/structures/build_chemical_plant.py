"""Generate the intact-weathered T4 Tarkov-scale Magitech-Chemical Synthesis Plant (chemical_plant, 128x44x128, 16 Jigsaw tiles).

Dense multi-layered raid map matching approved T4 references & scene-content.md rules:
  - North rail siding with 2 searchable rail_tank_car units under loading canopy (Toxic Gas Zone #1)
  - NE hyperboloid cooling tower (Y=0..30) & faded red-white banded smokestack (Y=0..37) + overhead pipe portals
  - West recessed Y=-1 tank farm bund with 4 vertical storage tanks (Toxic Gas Zone #2) + Y=6 pipe-rack skybridge
  - Central Synthesis & Distillation Hall (X=48..92, Z=36..92):
      * 4 multi-story cylindrical process/fractionation towers (2 pit catalyst + 2 1F scrub silos) linked at Y=14
      * Criss-crossing 2F steel grate catwalk web: Mid-Hall E-W Cross-Bridge, Central N-S Spine Bridge,
        tower inspection collars, second west-center 1F->2F stair, and East 2F Enclosed Sky-Bridge to Warehouse
      * 3 enclosed 1F process sub-rooms (SW Decon Airlock, Under-Vault-#4 Wire-Mesh Pump Crib, SE Glazed Dosing Booth),
        wall pilasters, staggered concrete blast baffles, sunken pit (Gas Zone #3 + low-radius radiation_source),
        Vault #2 (industrial_ops), and cantilevered 3F warm-lit panoramic Master Control Vault #4 (industrial_director)
  - East High-Bay Hazmat Packaging Warehouse (X=95..122, Z=36..82):
      * 3-tier structural steel racking canyons (Y=1..8), enclosed 1F Glazed Shipping & Manifest Office,
        wire-mesh quarantine conveyor cage, half-open south truck loading shutter, L-shaped 2F mezzanine catwalk,
        and Vault #3 (industrial_customs, guarded by Toxic Gas Zone #5)
  - SE Transformer Blast-Bay Powerhouse (X=95..122, Z=86..112):
      * 3 concrete blast-firewall transformer bays over recessed cable trenches, Glazed Electrical Dispatch Booth,
        twin-diesel generator hall with through-roof exhaust stacks
  - 4-Stairwell B1 Underground Pipe & Smuggler Labyrinth (walk_y=-5, X=34..113):
      * Connects SW Admin, Reactor Hall, East Warehouse, and SE Powerhouse with 3 bulkhead doors, wire-mesh tool
        chamber, enlarged Toxic Sump Chamber (Gas Zone #4), and continuous overhead pipe/cable runs
  - SW 2-Story Admin, Decon Infirmary & Magitech-Pharma QC Wing (X=10..42, Z=96..116):
      * 1F Reception/B1 Stair Lobby, Decon Infirmary (surgery_bed), Briefing Room, Shower/Locker Room
      * 2F Cleanroom Corridor, Wet Chemistry Lab with dual peninsula islands & fume-hood ducts, Specimen/Cryo Cold Room,
        QA Supervisor Office, and Vault #1 (industrial_ops)
  - South Logistics Courtyard with walk-through/walk-in ISO containers, box truck, forklift & overhead pipe portals

No desert variant, no procedural ruin breaches. Exact containers: 108 unlocked + 20 locked = 128.
"""
from __future__ import annotations

import math
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from chemical_plant_rooms import furnish  # noqa: E402
from jigsaw_writer import VoxelWorld, export_jigsaw_tiles  # noqa: E402
from nbt_writer import OPP, big, loot_marks  # noqa: E402
from room_kit import assert_all_in_reach  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/chemical_plant"
POOL_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/chemical_plant"
PROC_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/chemical_plant"

Y_MIN, Y_MAX = -6, 37
GROUND_LEVEL = 6  # local y=6 corresponds to global y=0
ACTIVE_TILES = [(tx, 0, tz) for tz in range(4) for tx in range(4)]

TOXIC_GAS_ZONES = [
    (30, 1, 14, 8.0, 3.5, 1.5),   # #1 Rail tank-car loading manifold leak
    (24, 0, 60, 10.0, 3.5, 1.6),  # #2 West tank-farm containment bund sump
    (68, -1, 51, 9.0, 4.0, 1.8),  # #3 Reactor hall sunken pit ruptured header
    (88, -5, 90, 7.5, 3.5, 1.7),  # #4 B1 underground sump & pipe tunnel
    (101, 1, 49, 7.0, 3.5, 1.5),  # #5 East warehouse corrosive drum leak outside Vault #3
]
RADIATION_CORE = (79, -1, 51, 7.0, 6.0)

SPAWN_MARKERS = [
    (64, 1, 106),  # South decon courtyard
    (14, 1, 22),   # Rail siding west
    (52, 1, 22),   # Rail siding east
    (66, 1, 18),   # Cooling tower yard west (clear of V-leg ring)
    (108, 1, 24),  # Smokestack yard
    (24, 0, 46),   # Tank farm bund north
    (24, 0, 76),   # Tank farm bund south
    (60, -1, 51),  # Reactor pit west
    (74, -1, 51),  # Reactor pit east
    (56, 1, 72),   # Reactor 1F west
    (72, 1, 72),   # Reactor 1F center
    (84, 1, 74),   # Reactor 1F east
    (65, 7, 38),   # Reactor 2F catwalk north (concrete splice pad)
    (90, 7, 58),   # Reactor 2F catwalk east (concrete column-capital pad)
    (100, 1, 68),  # Warehouse 1F west
    (112, 1, 64),  # Warehouse 1F center
    (116, 1, 68),  # Warehouse 1F north of manifest office
    (102, 7, 74),  # Warehouse 2F mezzanine (concrete pad)
    (104, 1, 96),  # Powerhouse transformer bays
    (114, 1, 96),  # Powerhouse diesel hall
    (78, -5, 90),  # B1 pipe tunnel west sump approach
    (98, -5, 90),  # B1 pipe tunnel east bulkhead
    (36, 1, 109),  # Admin 1F reception lobby
    (32, 7, 111),  # Admin 2F QA supervisor office
]

SURGERY_BEDS = [
    (23, 1, 100, "west", "apoc_medical:surgery_bed"),
]


def _tile_bounds(tx: int, ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    return tx * 32, Y_MIN, tz * 32, 32, Y_MAX - Y_MIN + 1, 32


def _tile_of(x: int, y: int, z: int) -> tuple[int, int, int]:
    return x // 32, 0, z // 32


def _build_vault_with_door(
    w: VoxelWorld,
    x0: int, y0: int, z0: int, x1: int, y1: int, z1: int,
    door_pos: tuple[int, int, int],
    door_block: str,
    door_facing: str,
    lock_category: str,
    reader_pos: tuple[int, int, int, str],
    exit_pos: tuple[int, int, int, str],
    glass_box: tuple[int, int, int, int, int, int] | None = None,
) -> None:
    w.build_architectural_vault(x0, y0, z0, x1, y1, z1)
    if glass_box is not None:
        w.carve_security_glass_window(*glass_box)
    dx, dy, dz = door_pos
    opp = {"north": (0, 0, 1), "south": (0, 0, -1), "east": (-1, 0, 0), "west": (1, 0, 0)}[door_facing]
    ax, ay, az = dx + opp[0], dy, dz + opp[2]
    for fx in range(min(dx, ax) - (1 if opp[0] == 0 else 0), max(dx, ax) + (1 if opp[0] == 0 else 0) + 1):
        for fz in range(min(dz, az) - (1 if opp[2] == 0 else 0), max(dz, az) + (1 if opp[2] == 0 else 0) + 1):
            for fy in (dy - 1, dy, dy + 1, dy + 2):
                if (fx, fz) in ((dx, dz), (ax, az)) and fy in (dy, dy + 1):
                    continue
                if w.get(fx, fy, fz)[0] in (
                    "apoc_facility:reinforced_architectural_wall",
                    "apoc_facility:reinforced_architectural_panel",
                ):
                    w.set(fx, fy, fz, "apoc_facility:reinforced_door_frame")
    w.set(ax, ay, az, "minecraft:air")
    w.set(ax, ay + 1, az, "minecraft:air")
    w.place_door(dx, dy, dz, door_block, door_facing, lock_categories=[lock_category], lock_mode="keycard")
    rx, ry, rz, rface = reader_pos
    w.place_reader(rx, ry, rz, rface, [lock_category])
    ex, ey, ez, eface = exit_pos
    w.set(ex, ey, ez, "apoc_facility:emergency_exit_button", {"facing": eface, "powered": "false"})


def _container(
    w: VoxelWorld, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int,
    wall: str, door_side: str | None = None, tunnel_axis: str | None = None,
) -> None:
    """ISO shipping container shell (either open-ended walk-through tunnel or single-ended walk-in)."""
    w.fill(x0, y0, z0, x1, y1, z1, wall)
    w.fill(x0, y1, z0, x1, y1, z1, "apoc_facility:shipping_container_roof")
    if tunnel_axis == "x":
        w.clear_air(x0, y0 + 1, z0 + 1, x1, y1 - 1, z1 - 1)
    elif tunnel_axis == "z":
        w.clear_air(x0 + 1, y0 + 1, z0, x1 - 1, y1 - 1, z1)
    elif door_side is not None:
        w.clear_air(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1)
        ym = y0 + 1
        xm, zm = (x0 + x1) // 2, (z0 + z1) // 2
        if door_side == "east":
            w.clear_air(x1, ym, zm, x1, ym + 1, zm + 1)
        elif door_side == "west":
            w.clear_air(x0, ym, zm, x0, ym + 1, zm + 1)
        elif door_side == "south":
            w.clear_air(xm, ym, z1, xm + 1, ym + 1, z1)
        else:
            w.clear_air(xm, ym, z0, xm + 1, ym + 1, z0)


def _build_process_tower(
    w: VoxelWorld, cx: int, cz: int, y0: int, y1: int, ladder_face: str = "east", catalyst: bool = False,
) -> None:
    """3x3 cylindrical fractionation/synthesis tower with flanged plinth rings, valve dome, and caged ladder."""
    for y in range(y0, y1 + 1):
        is_ring = y in (y0, y0 + 4, y0 + 8, y1)
        block = "apoc_facility:quay_concrete" if is_ring else "apoc_facility:tank_shell"
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if is_ring or (abs(dx) + abs(dz) < 2) or (y == y0):
                    w.set(cx + dx, y, cz + dz, block)
                elif not (y == y1):
                    # Chamfered outer corners hold steel_post ribs for rich cylindrical silhouette
                    w.set(cx + dx, y, cz + dz, "apoc_facility:steel_post", {"axis": "y"})
    w.set(cx, y1 + 1, cz, "apoc_facility:pipe_large", {"axis": "y"})
    ldx, _, ldz = {"east": (2, 0, 0), "west": (-2, 0, 0), "south": (0, 0, 2), "north": (0, 0, -2)}[ladder_face]
    for y in range(y0, min(y1, 11)):
        w.set(cx + ldx, y, cz + ldz, "apoc_facility:caged_ladder", {"facing": ladder_face})
    if catalyst:
        # Subtle clinical pale-cyan catalyst node strips at base corner ribs (not a picket fence)
        w.set(cx + 1, y0 + 1, cz + 1, "apoc_facility:magitech_conduit", {"facing": "south", "state": "on"})
        w.set(cx - 1, y0 + 1, cz + 1, "apoc_facility:magitech_conduit", {"facing": "south", "state": "on"})


def _build_cooling_tower(w: VoxelWorld, cx: int, cz: int) -> None:
    """Hyperboloid concrete cooling tower centered at (cx, cz), Y=0..30, staying inside tile (2,0,0)."""
    for y in range(1, 31):
        t = (y - 22.0) / 22.0
        r = 6.2 + 3.6 * (t * t)
        for dx in range(-11, 12):
            for dz in range(-11, 12):
                d = math.hypot(dx, dz)
                if r - 0.8 <= d <= r + 0.35:
                    if y <= 3 and ((int(math.degrees(math.atan2(dz, dx))) + 180) // 22) % 2 == 0:
                        continue
                    block = "apoc_facility:weathered_concrete"
                    if y in (1, 10, 20, 30):
                        block = "apoc_facility:quay_concrete"
                    elif (dx + dz + y) % 13 == 0:
                        block = "apoc_facility:town_plaster_grey_worn"
                    w.set(cx + dx, y, cz + dz, block)
    for dx in range(-11, 12):
        for dz in range(-11, 12):
            if math.hypot(dx, dz) <= 10.6:
                w.set(cx + dx, 0, cz + dz, "apoc_facility:quay_concrete")


def _build_smokestack(w: VoxelWorld, cx: int, cz: int) -> None:
    """Tall faded red-and-white banded chimney centered at (cx, cz), Y=0..37, inside tile (3,0,0)."""
    for y in range(1, 37):
        r = 3.5 - 1.1 * (y / 36.0)
        band_red = y >= 18 and ((y - 18) // 4) % 2 == 0
        block = "apoc_facility:town_fascia_red" if band_red else (
            "apoc_facility:town_plaster_grey_worn" if y % 9 == 0 else "apoc_facility:town_plaster_white"
        )
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                d = math.hypot(dx, dz)
                if r - 0.9 <= d <= r + 0.15:
                    w.set(cx + dx, y, cz + dz, block)
    for dx in range(-4, 5):
        for dz in range(-4, 5):
            if math.hypot(dx, dz) <= 4.1:
                w.set(cx + dx, 0, cz + dz, "apoc_facility:quay_concrete")


def _build_tank(w: VoxelWorld, cx: int, cz: int, y0: int, y1: int) -> None:
    """Cylindrical chemical storage tank (radius 4) with steel ladder up to domed top."""
    for y in range(y0, y1 + 1):
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                d = math.hypot(dx, dz)
                if y == y1 and d <= 4.0:
                    w.set(cx + dx, y, cz + dz, "apoc_facility:quay_concrete")
                elif 3.0 <= d <= 4.1:
                    w.set(cx + dx, y, cz + dz, "apoc_facility:quay_concrete" if y in (y0, y0 + 5, y1 - 1) else "apoc_facility:tank_shell")
    for y in range(y0, y1):
        w.set(cx + 4, y, cz, "apoc_facility:caged_ladder", {"facing": "east"})
    w.set(cx, y1 + 1, cz, "apoc_facility:pipe_valve", {"facing": "north"})


def _build_reactor_sawtooth(w: VoxelWorld) -> None:
    """3 north-light sawtooth bays over Central Reactor Hall X=48..92, Z=36..92."""
    bays = [(36, 54), (55, 73), (74, 92)]
    for b_idx, (z0, z1) in enumerate(bays):
        span = z1 - z0
        for x in range(49, 92):
            for y in range(18, 22):
                broken = b_idx == 1 and x in (71, 72) and y == 19
                w.set(x, y, z0, "apoc_facility:sawtooth_skylight",
                      {"facing": "north", "condition": "broken" if broken else "whole"})
        for ex in (48, 92):
            w.fill(ex, 18, z0, ex, 21, z0, "apoc_facility:town_corrugated_blue")
        for dz in range(1, span + 1):
            z = z0 + dz
            frac = 1.0 - dz / span
            y_top = 17 + int(round(frac * 4.0))
            for x in range(48, 93):
                w.set(x, y_top, z, "apoc_facility:roof_tin_red")
            for gy in range(17, y_top + 1):
                w.set(48, gy, z, "apoc_facility:town_corrugated_blue")
                w.set(92, gy, z, "apoc_facility:town_corrugated_rust" if (b_idx + dz) % 7 == 0 else "apoc_facility:town_corrugated_blue")


def _light_mast(w: VoxelWorld, x: int, z: int, height: int = 8) -> None:
    w.set(x, 0, z, "apoc_facility:weathered_concrete")
    for y in range(1, height + 1):
        w.set(x, y, z, "apoc_facility:mast_pole", {"foot": "true" if y == 1 else "false"})
    w.set(x, height + 1, z, "apoc_facility:mast_head", {"facing": "south", "state": "on"})


def _pipe_portal(
    w: VoxelWorld, x0: int, z0: int, x1: int, z1: int, y: int, support_pts: list[tuple[int, int]],
) -> None:
    """Elevated steel truss pipe-rack portal connecting exterior buildings."""
    if z0 == z1:
        for x in range(min(x0, x1), max(x0, x1) + 1):
            w.set(x, y, z0, "apoc_facility:gantry_steel_truss")
            w.set(x, y + 1, z0, "apoc_facility:pipe_large", {"axis": "x"})
    else:
        for z in range(min(z0, z1), max(z0, z1) + 1):
            w.set(x0, y, z, "apoc_facility:gantry_steel_truss")
            w.set(x0, y + 1, z, "apoc_facility:pipe_large", {"axis": "z"})
    for sx, sz in support_pts:
        w.fill(sx, 1, sz, sx, y - 1, sz, "apoc_facility:gantry_steel_truss")


def build_chemical_plant() -> VoxelWorld:
    w = VoxelWorld(0, 127, Y_MIN, Y_MAX, 0, 127)

    # --- 1. Ground slab, sub-base, perimeter fence, road & decon entrance ---
    w.fill(1, 0, 1, 126, 0, 126, "apoc_facility:town_turf")
    w.fill(2, -6, 2, 125, -1, 120, "apoc_facility:town_soil")
    w.clear_air(1, 1, 1, 126, Y_MAX, 126)

    # Public cracked asphalt road (Z=121..125)
    for x in range(1, 127):
        for z in range(121, 126):
            w.set(x, 0, z, "apoc_facility:road_cracked" if (x * 5 + z) % 19 == 0 else "apoc_facility:asphalt_road")
        if x % 3 != 0:
            w.set(x, 0, 123, "apoc_facility:road_line_dashed", {"facing": "east"})
        w.set(x, 0, 121, "apoc_facility:road_line_edge", {"facing": "north"})
        w.set(x, 0, 120, "apoc_facility:gutter_grate" if x % 2 == 0 else "apoc_facility:road_curb",
              {"facing": "north"} if x % 2 else None)

    # Compound asphalt roads & concrete yards
    w.fill(4, 0, 4, 123, 0, 118, "apoc_facility:asphalt_road")
    for px, pz in ((18, 32), (45, 32), (62, 102), (92, 32), (46, 94), (78, 98), (110, 114)):
        w.set(px, 0, pz, "apoc_facility:road_cracked")
    w.fill(4, 0, 6, 60, 0, 28, "apoc_facility:quay_concrete")
    w.fill(48, 0, 36, 122, 0, 112, "apoc_facility:quay_concrete")

    # Perimeter concrete base + chain-link fence (south gate X=59..68, Z=119)
    for x in range(3, 125):
        w.set(x, 1, 3, "apoc_facility:town_block_wall")
        w.set(x, 2, 3, "apoc_facility:wire_mesh_fence")
        w.set(x, 3, 3, "apoc_facility:wire_mesh_top", {"facing": "north"})
        if not (59 <= x <= 68):
            w.set(x, 1, 119, "apoc_facility:town_block_wall")
            w.set(x, 2, 119, "apoc_facility:wire_mesh_fence")
            w.set(x, 3, 119, "apoc_facility:wire_mesh_top", {"facing": "south"})
    for z in range(4, 119):
        w.set(3, 1, z, "apoc_facility:town_block_wall")
        w.set(3, 2, z, "apoc_facility:wire_mesh_fence")
        w.set(3, 3, z, "apoc_facility:wire_mesh_top", {"facing": "west"})
        w.set(124, 1, z, "apoc_facility:town_block_wall")
        w.set(124, 2, z, "apoc_facility:wire_mesh_fence")
        w.set(124, 3, z, "apoc_facility:wire_mesh_top", {"facing": "east"})
    for gx in (58, 69):
        w.fill(gx, 1, 119, gx, 3, 119, "apoc_facility:weathered_concrete")

    # South gatehouse, barrier gate, light masts & quarantine decon tunnel
    big(w, "guard_booth", 55, 1, 117, "south")
    w.set(59, 1, 118, "apoc_facility:barrier_gate", {"facing": "north", "open": "false", "powered": "false"})
    for px in (60, 61, 62, 63):
        w.set(px, 1, 118, "apoc_facility:barrier_gate_pole", {"facing": "north", "open": "false"})
    _light_mast(w, 46, 115, 8)
    _light_mast(w, 92, 115, 8)
    for x in (61, 66):
        w.fill(x, 1, 109, x, 3, 114, "apoc_facility:steel_scaffolding")
    w.fill(61, 4, 109, 66, 4, 114, "apoc_facility:quarantine_tarp_roof")
    w.set(63, 1, 111, "apoc_facility:decon_shower_frame", {"facing": "south"})
    w.set(64, 1, 111, "apoc_facility:decon_shower_frame", {"facing": "south"})
    w.set(63, 1, 113, "apoc_facility:quarantine_strip_curtain", {"facing": "south"})
    w.set(64, 1, 113, "apoc_facility:quarantine_strip_curtain", {"facing": "south"})
    w.set(60, 1, 113, "apoc_facility:weathered_concrete")
    w.set(60, 2, 113, "apoc_facility:weathered_concrete")
    w.set(60, 2, 114, "apoc_facility:factory_safety_sign", {"facing": "south", "symbol": "toxic_gas"})

    # --- 2. Sector 1: North Rail Siding & 2 Tank Cars (X=6..54, Z=13..15) ---
    w.fill(6, -1, 13, 55, -1, 15, "apoc_facility:road_gravel_shoulder")
    w.clear_air(6, 0, 13, 55, 0, 15)
    for x in range(7, 55):
        big(w, "rail_track", x, 0, 13, "east")
    w.set(6, 0, 14, "apoc_facility:buffer_stop", {"facing": "west"})
    for x in range(16, 47):
        for z in range(11, 18):
            w.set(x, 6, z, "apoc_facility:roof_tin_red_slab", {"type": "bottom", "waterlogged": "false"})
    for px in (16, 28, 34, 46):
        w.fill(px, 1, 11, px, 5, 11, "apoc_facility:steel_post", {"axis": "y"})
        w.fill(px, 1, 17, px, 5, 17, "apoc_facility:steel_post", {"axis": "y"})
    big(w, "rail_tank_car", 26, 1, 13, "east", loot_marks(base=28))
    big(w, "rail_tank_car", 42, 1, 13, "east", loot_marks(base=30))

    # --- 3. Sector 2: NE Cooling Tower & Red-White Smokestack Landmarks ---
    _build_cooling_tower(w, 80, 20)
    _build_smokestack(w, 109, 19)

    # --- 4. Sector 3: West Recessed Tank Farm Bund (X=6..42, Z=36..88, walk_y=0) ---
    w.fill(6, -1, 36, 42, -1, 88, "apoc_facility:weathered_concrete")
    w.clear_air(7, 0, 37, 41, 3, 87)
    for x in range(6, 43):
        w.fill(x, 0, 36, x, 2, 36, "apoc_facility:weathered_concrete")
        w.fill(x, 0, 88, x, 2, 88, "apoc_facility:weathered_concrete")
    for z in range(36, 89):
        w.fill(6, 0, z, 6, 2, z, "apoc_facility:weathered_concrete")
        w.fill(42, 0, z, 42, 2, z, "apoc_facility:weathered_concrete")
    for ex, ez in ((24, 88), (24, 36), (42, 60)):
        w.clear_air(ex, 0, ez, ex, 2, ez)
    for tx, tz in ((15, 48), (32, 48), (15, 72), (32, 72)):
        _build_tank(w, tx, tz, 0, 10)
    # West->East Y=6 pipe-rack skybridge crossing into Reactor Hall 2F catwalk
    for x in range(7, 49):
        w.set(x, 6, 60, "apoc_facility:metal_catwalk", {"facing": "east"})
        w.set(x, 6, 61, "apoc_facility:metal_catwalk", {"facing": "east"})
        w.set(x, 7, 59, "apoc_facility:pipe_large", {"axis": "x"})
        w.set(x, 7, 62, "apoc_facility:pipe_large", {"axis": "x"})
        w.set(x, 7, 60, "apoc_facility:catwalk_railing", {"facing": "south"})
        w.set(x, 7, 61, "apoc_facility:catwalk_railing", {"facing": "north"})
    for sx in (14, 24, 34, 45):
        w.fill(sx, 0, 59, sx, 6, 59, "apoc_facility:gantry_steel_truss")
        w.fill(sx, 0, 62, sx, 6, 62, "apoc_facility:gantry_steel_truss")
    # North branch of Y=6 pipe-rack skybridge (X=44..45, Z=19..59)
    for z in range(19, 60):
        w.set(44, 6, z, "apoc_facility:metal_catwalk", {"facing": "north"})
        w.set(45, 6, z, "apoc_facility:metal_catwalk", {"facing": "north"})
        w.set(44, 7, z, "apoc_facility:catwalk_railing", {"facing": "east"})
        w.set(45, 7, z, "apoc_facility:catwalk_railing", {"facing": "west"})
    for sz in (20, 32, 46):
        w.fill(43, 1, sz, 43, 6, sz, "apoc_facility:gantry_steel_truss")
        w.fill(46, 1, sz, 46, 6, sz, "apoc_facility:gantry_steel_truss")
    w.clear_air(45, 7, 19, 45, 7, 20)
    w.fill(44, 1, 18, 45, 6, 18, "apoc_facility:steel_post", {"axis": "y"})
    for i in range(6):
        w.set(46 + i, 6 - i, 19, "apoc_facility:steel_stairs", {"facing": "west", "half": "bottom"})
        w.set(46 + i, 6 - i, 20, "apoc_facility:steel_stairs", {"facing": "west", "half": "bottom"})
        if i < 5:
            w.fill(46 + i, 1, 19, 46 + i, 5 - i, 19, "apoc_facility:steel_post", {"axis": "y"})
            w.fill(46 + i, 1, 20, 46 + i, 5 - i, 20, "apoc_facility:steel_post", {"axis": "y"})

    # --- 5. Sector 4: Central Multi-Story Synthesis & Distillation Hall (X=48..92, Z=36..92) ---
    w.fill(48, 1, 36, 92, 17, 92, "apoc_facility:town_corrugated_blue")
    for x in range(48, 93):
        w.fill(x, 1, 36, x, 2, 36, "apoc_facility:town_block_wall")
        w.fill(x, 1, 92, x, 2, 92, "apoc_facility:town_block_wall")
    for z in range(36, 93):
        w.fill(48, 1, z, 48, 2, z, "apoc_facility:town_block_wall")
        w.fill(92, 1, z, 92, 2, z, "apoc_facility:town_block_wall")
    w.clear_air(49, 1, 37, 91, 16, 91)

    # Sunken reactor pit (X=52..88, Z=42..61, floor Y=-2, walk_y=-1)
    w.fill(51, -2, 41, 89, -2, 62, "apoc_facility:weathered_concrete")
    w.clear_air(52, -1, 42, 88, 0, 61)
    # Clean solid quay_concrete spine strip along Z=62..65 so anchor (64, 0, 64) sits on solid BE-free floor
    w.fill(49, 0, 62, 91, 0, 65, "apoc_facility:quay_concrete")
    # Sawtooth roof & overhead crane trusses (skip Vault #4 footprint X=66..86, Z=74..86)
    _build_reactor_sawtooth(w)
    for z in (44, 50, 52, 58, 65, 70, 76, 82, 88):
        for x in range(49, 92):
            if not (66 <= x <= 86 and 74 <= z <= 86):
                w.set(x, 16, z, "apoc_facility:gantry_steel_truss")

    # Four towering multi-story cylindrical synthesis / distillation towers + Y=14 overhead pipe headers
    _build_process_tower(w, 59, 48, -1, 13, ladder_face="west", catalyst=True)   # NW Pit Catalyst Tower
    _build_process_tower(w, 76, 48, -1, 13, ladder_face="east", catalyst=True)   # NE Pit Catalyst Tower
    _build_process_tower(w, 57, 69, 1, 12, ladder_face="west", catalyst=False)   # SW 1F Scrubbing Silo
    _build_process_tower(w, 82, 69, 1, 12, ladder_face="east", catalyst=False)   # SE 1F Condensation Silo
    for x in range(49, 92):
        w.set(x, 14, 48, "apoc_facility:pipe_large", {"axis": "x"})
    for x in range(58, 82):
        w.set(x, 14, 69, "apoc_facility:pipe_large", {"axis": "x"})
    for z in range(49, 69):
        w.set(58, 14, z, "apoc_facility:pipe_large", {"axis": "z"})
        w.set(76, 14, z, "apoc_facility:pipe_large", {"axis": "z"})
    for x in range(77, 83):
        w.set(x, 14, 68, "apoc_facility:pipe_large", {"axis": "x"})
    w.set(57, 13, 69, "apoc_facility:pipe_large", {"axis": "y"})
    w.set(82, 13, 69, "apoc_facility:pipe_large", {"axis": "y"})

    # Hall exterior doors
    for gx, gz, gf in ((70, 92, "south"), (70, 36, "north"), (48, 72, "west"), (92, 60, "east")):
        w.clear_air(gx, 1, gz, gx, 2, gz)
        w.place_door(gx, 1, gz, "apoc_facility:heavy_bunker_door", gf)
    w.clear_air(48, 7, 60, 48, 9, 61)

    # Pit stairs (down from 1F walkway Z=62 -> Y=-1) at X=64..65 & X=78..79
    for sx in (64, 78):
        w.set(sx, 0, 61, "apoc_facility:steel_stairs", {"facing": "south", "half": "bottom"})
        w.set(sx, -1, 60, "apoc_facility:steel_stairs", {"facing": "south", "half": "bottom"})
        w.set(sx + 1, 0, 61, "apoc_facility:steel_stairs", {"facing": "south", "half": "bottom"})
        w.set(sx + 1, -1, 60, "apoc_facility:steel_stairs", {"facing": "south", "half": "bottom"})

    # 2F Gas-Free Perimeter Steel Grate Catwalk (Y=6, walk_y=7)
    for x in range(49, 92):
        for z in (37, 38, 39, 40):
            w.set(x, 6, z, "apoc_facility:metal_catwalk", {"facing": "south"})
        w.set(x, 7, 40, "apoc_facility:catwalk_railing", {"facing": "north"})
    for z in range(41, 88):
        for x in (49, 50, 51):
            w.set(x, 6, z, "apoc_facility:metal_catwalk", {"facing": "east"})
        for x in (88, 89, 90, 91):
            w.set(x, 6, z, "apoc_facility:metal_catwalk", {"facing": "west"})
        w.set(51, 7, z, "apoc_facility:catwalk_railing", {"facing": "west"})
        w.set(88, 7, z, "apoc_facility:catwalk_railing", {"facing": "east"})
    w.clear_air(51, 7, 60, 51, 7, 61)
    w.clear_air(48, 7, 60, 48, 8, 61)

    # Criss-crossing 2F Catwalk Web: 4-wide Mid-Hall Cross-Bridge (Z=57..60, inner Z=58..59 walkable!) + 4-wide Spine (X=67..70, inner X=68..69 walkable!)
    for x in range(52, 88):
        for z in (57, 58, 59, 60):
            w.set(x, 6, z, "apoc_facility:metal_catwalk", {"facing": "east"})
        w.set(x, 7, 57, "apoc_facility:catwalk_railing", {"facing": "south"})
        w.set(x, 7, 60, "apoc_facility:catwalk_railing", {"facing": "north"})
    w.clear_air(51, 7, 58, 51, 7, 59)
    w.clear_air(88, 7, 58, 88, 7, 59)
    for z in range(40, 74):
        for x in (67, 68, 69, 70):
            w.set(x, 6, z, "apoc_facility:metal_catwalk", {"facing": "south"})
        if z not in (40, 48, 49, 57, 58, 59, 60, 73):
            w.set(67, 7, z, "apoc_facility:catwalk_railing", {"facing": "east"})
            w.set(70, 7, z, "apoc_facility:catwalk_railing", {"facing": "west"})
    w.clear_air(68, 7, 40, 69, 7, 40)
    w.clear_air(68, 7, 57, 69, 7, 60)
    w.clear_air(68, 7, 73, 69, 7, 73)
    # Tower inspection collars linking N-S Spine straight to NW & NE Pit Catalyst Towers (Z=48 walkable, Z=49 railing)
    w.fill(61, 6, 48, 66, 6, 49, "apoc_facility:metal_catwalk", {"facing": "east"})
    w.fill(71, 6, 48, 74, 6, 49, "apoc_facility:metal_catwalk", {"facing": "east"})
    for cx in (61, 62, 63, 64, 65, 66):
        w.set(cx, 7, 49, "apoc_facility:catwalk_railing", {"facing": "north"})
    for cx in (71, 72, 73, 74):
        w.set(cx, 7, 49, "apoc_facility:catwalk_railing", {"facing": "north"})
    w.set(60, 7, 48, "apoc_facility:soviet_gauge_panel", {"facing": "east", "state": "on"})
    w.set(75, 7, 48, "apoc_facility:soviet_gauge_panel", {"facing": "west", "state": "off"})
    # Steel support legs beneath Cross-Bridge & Spine Bridge
    for px, pz in ((60, 57), (67, 46), (70, 53), (75, 57), (83, 57), (67, 66), (70, 72)):
        y_bot = -1 if 42 <= pz <= 61 else 1
        w.fill(px, y_bot, pz, px, 5, pz, "apoc_facility:steel_post", {"axis": "y"})

    # 1F->2F Stair #1: East side (X=89..90, Z=84..79 climbing north)
    w.clear_air(89, 6, 78, 90, 9, 85)
    for i in range(6):
        w.set(89, 1 + i, 84 - i, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
        w.set(90, 1 + i, 84 - i, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
        if i > 0:
            w.set(89, i, 84 - i, "apoc_facility:steel_post", {"axis": "y"})
            w.set(90, i, 84 - i, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(89, 6, 78, 90, 6, 78, "apoc_facility:metal_catwalk", {"facing": "north"})

    # 1F->2F Stair #2: West-Center (X=52..53, Z=65..60 climbing north onto Mid-Hall Cross-Bridge Z=59)
    w.clear_air(52, 6, 60, 53, 9, 65)
    w.clear_air(52, 7, 59, 53, 8, 60)
    for i in range(6):
        w.set(52, 1 + i, 65 - i, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
        w.set(53, 1 + i, 65 - i, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
        if i > 0:
            w.fill(52, 1, 65 - i, 52, i, 65 - i, "apoc_facility:steel_post", {"axis": "y"})
            w.fill(53, 1, 65 - i, 53, i, 65 - i, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(52, 6, 59, 53, 6, 59, "apoc_facility:metal_catwalk", {"facing": "north"})

    # Catwalk outer support columns
    for px, pz in ((52, 40), (70, 40), (88, 40), (52, 60), (88, 60), (52, 74), (88, 74)):
        y_bot = -1 if 41 <= pz <= 61 else 1
        w.fill(px, y_bot, pz, px, 5, pz, "apoc_facility:steel_post", {"axis": "y"})

    # Concrete splice/column-capital landing pads on 2F catwalk for spawn markers (FULL_CUBE_BLOCKS)
    w.fill(64, 6, 38, 66, 6, 39, "apoc_facility:weathered_concrete")
    w.fill(89, 6, 57, 91, 6, 59, "apoc_facility:weathered_concrete")

    # 3 Enclosed 1F Sub-Rooms inside Reactor Hall (Y=1..5)
    # Sub-Room 1: SW 1F Decon & Hazmat Airlock (X=49..58, Z=78..91, directly below Vault #2)
    w.fill(49, 0, 78, 58, 0, 91, "apoc_facility:cleanroom_floor_tile")
    w.fill(58, 1, 78, 58, 5, 91, "apoc_facility:cleanroom_wall_panel")
    w.fill(49, 1, 78, 58, 5, 78, "apoc_facility:cleanroom_wall_panel")
    w.fill(58, 1, 78, 58, 1, 91, "apoc_facility:cleanroom_dado_panel")
    w.fill(49, 1, 78, 58, 1, 78, "apoc_facility:cleanroom_dado_panel")
    w.fill(49, 5, 78, 58, 5, 91, "apoc_facility:weathered_concrete")
    for z in (80, 81, 85, 86):
        w.set(58, 2, z, "apoc_facility:window_frosted", {"facing": "east", "condition": "whole"})
        w.set(58, 3, z, "apoc_facility:window_frosted", {"facing": "east", "condition": "whole"})
    w.clear_air(58, 1, 83, 58, 2, 83)
    w.place_door(58, 1, 83, "apoc_facility:heavy_bunker_door", "east")
    w.clear_air(53, 1, 78, 54, 3, 78)
    w.set(53, 1, 78, "apoc_facility:quarantine_strip_curtain", {"facing": "north"})
    w.set(54, 1, 78, "apoc_facility:quarantine_strip_curtain", {"facing": "north"})

    # Sub-Room 2: Under-Vault-#4 Wire-Mesh Pump & Maintenance Crib (X=66..77, Z=75..91)
    for z in range(75, 92):
        for cx in (66, 77):
            w.set(cx, 1, z, "apoc_facility:town_block_wall")
            w.fill(cx, 2, z, cx, 4, z, "apoc_facility:wire_mesh_fence")
            w.set(cx, 5, z, "apoc_facility:gantry_steel_truss")
    for x in range(66, 78):
        w.set(x, 1, 75, "apoc_facility:town_block_wall")
        w.fill(x, 2, 75, x, 4, 75, "apoc_facility:wire_mesh_fence")
        w.set(x, 5, 75, "apoc_facility:gantry_steel_truss")
    w.clear_air(69, 1, 75, 71, 3, 75)   # North doorway aligned with South exterior door (70, 1, 92)
    w.clear_air(66, 1, 82, 66, 3, 83)   # West doorway leading to B1 stairwell (64, 0..-5, 82..87)

    # Sub-Room 3: SE 1F Glazed Reagent Dosing & Valve Control Booth (X=79..88, Z=85..91; keeps East Stairs X=89..90 clear!)
    w.fill(79, 1, 85, 79, 5, 91, "apoc_facility:town_plaster_grey")
    w.fill(88, 1, 85, 88, 5, 91, "apoc_facility:town_plaster_grey")
    w.fill(79, 1, 85, 88, 5, 85, "apoc_facility:town_plaster_grey")
    w.fill(79, 1, 85, 79, 1, 91, "apoc_facility:bunker_dado_concrete")
    w.fill(88, 1, 85, 88, 1, 91, "apoc_facility:bunker_dado_concrete")
    w.fill(79, 5, 85, 88, 5, 91, "apoc_facility:weathered_concrete")
    for x in range(81, 87):
        w.set(x, 2, 85, "apoc_facility:mall_storefront_glass")
        w.set(x, 3, 85, "apoc_facility:mall_storefront_glass")
    w.clear_air(79, 1, 88, 79, 2, 88)
    w.place_door(79, 1, 88, "apoc_facility:heavy_bunker_door", "west")
    w.clear_air(84, 1, 85, 85, 2, 85)

    # Reactor 1F perimeter pilasters & staggered concrete blast baffles (break Z=62 sightline <= 16)
    for pz in (45, 53, 66, 73):
        w.fill(49, 1, pz, 49, 5, pz, "apoc_facility:weathered_concrete")
        w.fill(91, 1, pz, 91, 5, pz, "apoc_facility:weathered_concrete")
    for bx in (57, 73, 85):
        w.fill(bx, 1, 62, bx + 1, 2, 62, "apoc_facility:town_block_wall")
        w.set(bx, 1, 63, "apoc_facility:quay_hazard_curb", {"facing": "south"})

    # Reactor Hall Vault #2 (industrial_ops, 2F walk_y=7, tile (1,0,2): X=49..58, Y=5..11, Z=78..88)
    _build_vault_with_door(
        w, 49, 5, 78, 58, 11, 88,
        door_pos=(58, 7, 83), door_block="apoc_facility:vault_steel_door", door_facing="east",
        lock_category="apoc_facility:industrial_ops",
        reader_pos=(59, 8, 82, "east"), exit_pos=(56, 8, 84, "west"),
    )
    w.fill(59, 6, 81, 61, 6, 86, "apoc_facility:metal_catwalk", {"facing": "east"})
    w.fill(50, 6, 75, 58, 6, 77, "apoc_facility:metal_catwalk", {"facing": "north"})

    # Reactor Hall Vault #4 (industrial_director, 3F panoramic control room, tile (2,0,2): X=66..86, Y=10..16, Z=74..86)
    _build_vault_with_door(
        w, 66, 10, 74, 86, 16, 86,
        door_pos=(66, 12, 80), door_block="apoc_facility:blast_airlock_door", door_facing="west",
        lock_category="apoc_facility:industrial_director",
        reader_pos=(65, 13, 79, "west"), exit_pos=(68, 13, 81, "east"),
        glass_box=(69, 13, 74, 83, 14, 75),
    )
    for px in (67, 76, 85):
        w.fill(px, 1, 75, px, 9, 75, "apoc_facility:steel_post", {"axis": "y"})
        w.fill(px, 1, 85, px, 9, 85, "apoc_facility:steel_post", {"axis": "y"})

    # 2F->3F stair & landing accessing Vault #4 (linked to west catwalk & central spine bridge)
    w.fill(52, 6, 73, 70, 6, 73, "apoc_facility:metal_catwalk", {"facing": "east"})
    w.fill(62, 6, 74, 65, 6, 83, "apoc_facility:metal_catwalk", {"facing": "south"})
    w.fill(62, 11, 79, 65, 11, 82, "apoc_facility:metal_catwalk", {"facing": "west"})
    for i in range(5):
        w.set(62, 7 + i, 74 + i, "apoc_facility:steel_stairs", {"facing": "south", "half": "bottom"})
        w.set(63, 7 + i, 74 + i, "apoc_facility:steel_stairs", {"facing": "south", "half": "bottom"})
        w.fill(62, 6, 74 + i, 62, 6 + i, 74 + i, "apoc_facility:steel_post", {"axis": "y"})
        w.fill(63, 6, 74 + i, 63, 6 + i, 74 + i, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(59, 6, 81, 61, 6, 81, "apoc_facility:metal_catwalk", {"facing": "east"})
    w.fill(62, 1, 74, 62, 5, 74, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(65, 1, 82, 65, 10, 82, "apoc_facility:steel_post", {"axis": "y"})

    # Exterior ribbon windows high on reactor hall east/west walls
    for z in range(44, 88):
        if z % 6 == 0:
            continue
        w.set(48, 13, z, "apoc_facility:window_ribbon", {"facing": "west", "condition": "whole"})
        w.set(92, 13, z, "apoc_facility:window_ribbon", {"facing": "east", "condition": "broken" if z == 67 else "whole"})

    # --- 6. Sector 5: East High-Bay Hazmat Packaging Warehouse (X=95..122, Z=36..82) ---
    w.fill(95, 1, 36, 122, 12, 82, "apoc_facility:town_corrugated_rust")
    for x in range(95, 123):
        w.fill(x, 1, 36, x, 2, 36, "apoc_facility:town_block_wall")
        w.fill(x, 1, 82, x, 2, 82, "apoc_facility:town_block_wall")
    w.clear_air(96, 1, 37, 121, 11, 81)
    w.fill(96, 12, 37, 121, 12, 81, "apoc_facility:town_roof_felt")
    for z in (44, 54, 60, 66, 74):
        for x in range(96, 122):
            w.set(x, 11, z, "apoc_facility:gantry_steel_truss")

    # L-shaped 2F mezzanine overlook (south deck Z=68..81 + west gallery arm X=96..99, Z=43..68)
    w.fill(96, 6, 68, 121, 6, 81, "apoc_facility:metal_catwalk", {"facing": "south"})
    w.fill(96, 6, 43, 99, 6, 67, "apoc_facility:metal_catwalk", {"facing": "east"})
    w.fill(101, 6, 73, 103, 6, 75, "apoc_facility:weathered_concrete")
    for x in range(100, 122):
        if x in (110, 111):
            continue
        w.set(x, 7, 68, "apoc_facility:catwalk_railing", {"facing": "south"})
    for z in range(43, 68):
        w.set(99, 7, z, "apoc_facility:catwalk_railing", {"facing": "west"})
    w.set(99, 7, 68, "apoc_facility:catwalk_railing", {"facing": "west"})
    for i in range(6):
        w.set(110, 1 + i, 62 + i, "apoc_facility:steel_stairs", {"facing": "south", "half": "bottom"})
        w.set(111, 1 + i, 62 + i, "apoc_facility:steel_stairs", {"facing": "south", "half": "bottom"})
        if i > 0:
            w.set(110, i, 62 + i, "apoc_facility:steel_post", {"axis": "y"})
            w.set(111, i, 62 + i, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(99, 1, 43, 99, 5, 43, "apoc_facility:steel_post", {"axis": "y"})

    # East 2F Enclosed Sky-Bridge linking Reactor Hall 2F <-> Warehouse 2F Mezzanine (X=92..95, Z=71..74)
    w.fill(92, 6, 71, 95, 10, 74, "apoc_facility:town_corrugated_blue")
    w.clear_air(92, 7, 72, 95, 9, 73)
    w.fill(92, 6, 72, 95, 6, 73, "apoc_facility:metal_catwalk", {"facing": "east"})
    for x in (93, 94):
        w.set(x, 8, 71, "apoc_facility:window_ribbon", {"facing": "north", "condition": "whole"})
        w.set(x, 8, 74, "apoc_facility:window_ribbon", {"facing": "south", "condition": "whole"})
    w.clear_air(92, 7, 72, 92, 8, 73)
    w.clear_air(95, 7, 72, 95, 8, 73)
    w.clear_air(88, 7, 72, 88, 7, 73)

    # Warehouse 1F Glazed Shipping & Manifest Office (X=113..121, Z=70..81, under mezzanine)
    w.fill(113, 0, 70, 121, 0, 81, "apoc_facility:weathered_concrete")
    w.fill(113, 1, 70, 113, 5, 81, "apoc_facility:town_plaster_ochre")
    w.fill(113, 1, 70, 121, 5, 70, "apoc_facility:town_plaster_ochre")
    w.fill(113, 1, 70, 113, 1, 81, "apoc_facility:town_block_wall")
    w.fill(113, 1, 70, 121, 1, 70, "apoc_facility:town_block_wall")
    for z in (73, 74, 75, 76):
        w.set(113, 2, z, "apoc_facility:mall_storefront_glass")
        w.set(113, 3, z, "apoc_facility:mall_storefront_glass")
    for x in (116, 117, 118, 119):
        w.set(x, 2, 70, "apoc_facility:mall_storefront_glass")
        w.set(x, 3, 70, "apoc_facility:mall_storefront_glass")
    w.clear_air(113, 1, 78, 113, 2, 78)
    w.place_door(113, 1, 78, "apoc_facility:apartment_door", "west")
    w.clear_air(115, 1, 70, 115, 2, 70)
    w.place_door(115, 1, 70, "apoc_facility:apartment_door", "north")

    # Wire-Mesh Quarantine & Automated Conveyor Cage (X=97..103, Z=53..65, Y=1..3)
    for z in range(53, 66):
        w.fill(103, 1, z, 103, 3, z, "apoc_facility:wire_mesh_fence")
    for x in range(97, 104):
        w.fill(x, 1, 53, x, 3, 53, "apoc_facility:wire_mesh_fence")
        w.fill(x, 1, 65, x, 3, 65, "apoc_facility:wire_mesh_fence")
    w.clear_air(103, 1, 58, 103, 2, 59)
    w.clear_air(100, 1, 53, 101, 2, 53)
    w.clear_air(100, 1, 65, 101, 2, 65)

    # Warehouse west-wall pilasters breaking long X=96 edge line
    for pz in (46, 55, 63, 71, 78):
        w.fill(96, 1, pz, 96, 4, pz, "apoc_facility:weathered_concrete")

    # Warehouse doors & half-open south truck loading shutter
    w.clear_air(95, 1, 60, 95, 2, 60)
    w.place_door(95, 1, 60, "apoc_facility:heavy_bunker_door", "west")
    w.clear_air(108, 1, 82, 108, 2, 82)
    w.place_door(108, 1, 82, "apoc_facility:heavy_bunker_door", "south")
    w.clear_air(99, 1, 82, 102, 4, 82)
    for x in range(99, 103):
        w.set(x, 3, 82, "apoc_facility:roller_shutter", {"facing": "south", "state": "half"})
        w.set(x, 4, 82, "apoc_facility:roller_shutter", {"facing": "south", "state": "closed"})
    w.fill(98, 5, 83, 103, 5, 83, "apoc_facility:concrete_canopy", {"facing": "south"})

    # Warehouse Vault #3 (industrial_customs, tile (3,0,1): X=104..120, Y=-1..5, Z=39..51)
    _build_vault_with_door(
        w, 104, -1, 39, 120, 5, 51,
        door_pos=(104, 1, 45), door_block="apoc_facility:blast_airlock_door", door_facing="west",
        lock_category="apoc_facility:industrial_customs",
        reader_pos=(103, 2, 44, "west"), exit_pos=(106, 2, 46, "east"),
    )

    # --- 7. SE Transformer Blast-Bay Powerhouse (X=95..122, Z=86..112) & 4-Stairwell B1 Pipe Labyrinth ---
    w.fill(95, 1, 86, 122, 7, 112, "apoc_facility:town_plaster_grey")
    w.clear_air(96, 1, 87, 121, 6, 111)
    w.fill(96, 7, 87, 121, 7, 111, "apoc_facility:town_roof_felt")
    for x in range(98, 116, 2):
        w.set(x, 8, 96, "apoc_facility:insulator_frame", {"facing": "north"})
        w.set(x, 8, 102, "apoc_facility:insulator_frame", {"facing": "north"})
    # Powerhouse interior walls: north corridor Z=94, dispatch booth X=112, generator hall X=110
    w.fill(96, 1, 94, 121, 6, 94, "apoc_facility:town_plaster_grey")
    w.fill(96, 1, 94, 121, 1, 94, "apoc_facility:town_block_wall")
    w.clear_air(104, 1, 94, 105, 3, 94)
    w.clear_air(115, 1, 94, 116, 3, 94)
    w.fill(112, 1, 87, 112, 6, 93, "apoc_facility:town_plaster_grey")
    for z in (89, 90, 91):
        w.set(112, 2, z, "apoc_facility:mall_storefront_glass")
        w.set(112, 3, z, "apoc_facility:mall_storefront_glass")
    w.clear_air(112, 1, 92, 112, 2, 92)
    w.place_door(112, 1, 92, "apoc_facility:apartment_door", "west")
    w.fill(110, 1, 95, 110, 6, 111, "apoc_facility:town_plaster_grey")
    w.fill(110, 1, 95, 110, 1, 111, "apoc_facility:town_block_wall")
    w.clear_air(110, 1, 101, 110, 3, 102)
    # 3 concrete blast-firewall transformer bays (X=96..102) + recessed cable trench grates (Y=0)
    for bz in (100, 106):
        w.fill(96, 1, bz, 102, 5, bz, "apoc_facility:weathered_concrete")
        w.fill(96, 1, bz, 102, 1, bz, "apoc_facility:town_block_wall")
    for gz in (97, 103, 109):
        for gx in range(97, 109):
            w.set(gx, 0, gz, "apoc_facility:cable_trench_grate", {"facing": "east", "variant": "1" if gx == 103 else "0"})
    # Generator hall baffle wall & through-roof exhaust pipes
    w.fill(113, 1, 105, 117, 3, 105, "apoc_facility:weathered_concrete")
    for ex_z in (100, 104):
        for ey in range(2, 10):
            w.set(118, ey, ex_z, "apoc_facility:pipe_large", {"axis": "y"})
    # North corridor pilasters breaking Z=87 straight sightline
    for px in (103, 107):
        w.fill(px, 1, 87, px, 6, 87, "apoc_facility:weathered_concrete")
    # Overhead insulator busbars & cable trays mounted solidly beneath Powerhouse ceiling (Y=7)
    for x in range(97, 109):
        w.set(x, 6, 98, "apoc_facility:bunker_cable_tray", {"facing": "east"})
        w.set(x, 6, 103, "apoc_facility:pipe_large", {"axis": "x"})
    for z in (97, 103, 108):
        w.set(105, 6, z, "apoc_facility:insulator_frame", {"facing": "north"})

    w.clear_air(95, 1, 95, 95, 2, 95)
    w.place_door(95, 1, 95, "apoc_facility:heavy_bunker_door", "west")
    w.clear_air(108, 1, 86, 108, 2, 86)
    w.place_door(108, 1, 86, "apoc_facility:heavy_bunker_door", "north")

    # 4-Stairwell B1 Underground Pipe & Smuggler Labyrinth (floor Y=-6, walk_y=-5, ceiling Y=-1)
    w.fill(34, -6, 87, 113, -1, 94, "apoc_facility:weathered_concrete")
    # Enlarge Central pump/tool chamber & Toxic Sump Chamber BEFORE carving the continuous main tunnel!
    w.fill(54, -6, 84, 70, -1, 94, "apoc_facility:weathered_concrete")
    w.fill(80, -6, 85, 94, -1, 95, "apoc_facility:weathered_concrete")
    w.fill(107, -6, 76, 113, -1, 88, "apoc_facility:weathered_concrete")
    # Carve main tunnel & both chambers + north warehouse branch cleanly
    w.clear_air(35, -5, 88, 112, -2, 93)
    w.clear_air(55, -5, 85, 69, -2, 93)
    w.clear_air(81, -5, 86, 93, -2, 94)
    w.clear_air(108, -5, 77, 112, -2, 87)
    for gx in range(83, 92):
        w.set(gx, -6, 90, "apoc_facility:cable_trench_grate", {"facing": "east", "variant": "1" if gx == 88 else "0"})
    # Concrete bulkhead doors dividing B1 into tactical doglegs (X=96 door at Z=91 aligns with Powerhouse stair!)
    for bx, dz in ((50, 90), (73, 90), (96, 91)):
        w.fill(bx, -5, 88, bx, -2, 93, "apoc_facility:weathered_concrete")
        w.clear_air(bx, -5, dz, bx, -4, dz)
        w.place_door(bx, -5, dz, "apoc_facility:heavy_bunker_door", "east")
    # Overhead pipe & cable tray runs inside B1
    for x in range(36, 112):
        if x not in (50, 73, 96):
            w.set(x, -2, 88, "apoc_facility:pipe_large", {"axis": "x"})
            w.set(x, -2, 93, "apoc_facility:bunker_cable_tray", {"facing": "east"})
    # B1 wire-mesh maintenance alcove inside central chamber
    for z in (85, 86, 87):
        w.fill(60, -5, z, 60, -3, z, "apoc_facility:wire_mesh_fence")
    # 4 stairwells descending cleanly from 1F (Y=0) to B1 (Y=-5)
    for sx, z_top in ((64, 82), (110, 71)):
        for i in range(6):
            w.set(sx, 0 - i, z_top + i, "apoc_facility:weathered_concrete_stairs", {"facing": "north", "half": "bottom"})
            w.clear_air(sx, 1 - i, z_top + i, sx, 3 - i, z_top + i)
    for i in range(6):
        w.set(97 + i, 0 - i, 91, "apoc_facility:weathered_concrete_stairs", {"facing": "west", "half": "bottom"})
        w.clear_air(97 + i, 1 - i, 91, 97 + i, 3 - i, 91)
    # 4th stairwell: SW Admin North Entry (X=35, Z=90..95 descending north from Y=0 -> Y=-5)
    for i in range(6):
        w.set(35, 0 - i, 95 - i, "apoc_facility:weathered_concrete_stairs", {"facing": "south", "half": "bottom"})
        w.clear_air(35, 1 - i, 95 - i, 35, 3 - i, 95 - i)
    w.clear_air(35, -5, 89, 35, -2, 89)
    w.clear_air(64, -5, 88, 64, -2, 89)
    w.clear_air(103, -5, 91, 104, -2, 91)
    w.clear_air(110, -5, 77, 110, -2, 78)
    w.set(96, 0, 91, "apoc_facility:quay_concrete")
    w.set(35, 0, 96, "apoc_facility:quay_concrete")
    w.fill(103, -6, 91, 103, -6, 91, "apoc_facility:weathered_concrete")

    # --- 8. SW 2-Story Admin, Decon Infirmary & Magitech-Pharma QC Wing (X=10..42, Z=96..116) ---
    w.fill(10, 1, 96, 42, 11, 116, "apoc_facility:town_plaster_white")
    w.fill(11, 0, 97, 41, 0, 115, "apoc_facility:weathered_concrete")
    w.fill(21, 0, 97, 31, 0, 106, "apoc_facility:clinical_tile")
    w.clear_air(11, 1, 97, 41, 5, 115)
    w.fill(11, 6, 97, 41, 6, 115, "apoc_facility:weathered_concrete")
    w.fill(23, 6, 97, 41, 6, 115, "apoc_facility:cleanroom_floor_tile")
    w.clear_air(11, 7, 97, 41, 10, 115)
    w.fill(11, 11, 97, 41, 11, 115, "apoc_facility:town_roof_felt")
    for px, py, pz in ((15, 8, 116), (16, 9, 116), (31, 4, 116), (32, 3, 116), (10, 7, 105), (42, 8, 108)):
        w.set(px, py, pz, "apoc_facility:town_plaster_white_worn")

    # 1F rooms off central corridor Z=107..109: Lockers (X=11..19), Infirmary (21..31 N), Briefing (21..31 S), Lobby (33..41)
    w.fill(20, 1, 97, 20, 5, 115, "apoc_facility:town_plaster_white")
    w.clear_air(20, 1, 108, 20, 2, 108)
    w.place_door(20, 1, 108, "apoc_facility:apartment_door", "east")
    w.fill(32, 1, 97, 32, 5, 115, "apoc_facility:town_plaster_white")
    w.clear_air(32, 1, 107, 32, 2, 109)  # Wide lobby archway (keeps spawn marker (32,1,109) clear? Moved to (36,1,109))
    w.fill(21, 1, 106, 31, 5, 106, "apoc_facility:town_plaster_white")
    w.fill(21, 1, 106, 31, 1, 106, "apoc_facility:hospital_dado_tile")
    w.clear_air(26, 1, 106, 26, 2, 106)
    w.place_door(26, 1, 106, "apoc_facility:hospital_swing_door", "south")
    w.fill(21, 1, 110, 31, 5, 110, "apoc_facility:town_plaster_white")
    for x in (22, 23, 24, 28, 29, 30):
        w.set(x, 2, 110, "apoc_facility:mall_storefront_glass")
        w.set(x, 3, 110, "apoc_facility:mall_storefront_glass")
    w.clear_air(26, 1, 110, 26, 2, 110)
    w.place_door(26, 1, 110, "apoc_facility:apartment_door", "north")
    # Admin exterior entry doors + north B1 stairwell door (X=35, Z=96)
    w.clear_air(42, 1, 110, 42, 2, 110)
    w.place_door(42, 1, 110, "apoc_facility:shop_door_glass", "east")
    w.clear_air(34, 1, 116, 34, 2, 116)
    w.place_door(34, 1, 116, "apoc_facility:shop_door_glass", "south")
    w.clear_air(35, 1, 96, 35, 2, 96)  # Open concrete archway to B1 stairwell (clear stair top landing)

    # Interior stair 1F->2F (east side X=38..39, climbing north Z=104->99)
    w.clear_air(38, 6, 99, 39, 9, 105)
    for i in range(6):
        w.set(38, 1 + i, 104 - i, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
        w.set(39, 1 + i, 104 - i, "apoc_facility:steel_stairs", {"facing": "north", "half": "bottom"})
        if i > 0:
            w.set(38, i, 104 - i, "apoc_facility:steel_post", {"axis": "y"})
            w.set(39, i, 104 - i, "apoc_facility:steel_post", {"axis": "y"})
    w.fill(38, 6, 98, 39, 6, 98, "apoc_facility:cleanroom_floor_tile")

    # 2F Cleanroom Wing (Z=104..107 glazed corridor separating North Wet Lab, SW Specimen Room, SE QA Office)
    for x in range(23, 38):
        w.set(x, 7, 104, "apoc_facility:cleanroom_dado_panel")
        w.fill(x, 8, 104, x, 10, 104, "apoc_facility:cleanroom_wall_panel")
        w.set(x, 7, 108, "apoc_facility:cleanroom_dado_panel")
        w.fill(x, 8, 108, x, 10, 108, "apoc_facility:cleanroom_wall_panel")
    for x in (25, 26, 27, 31, 32, 33, 35, 36):
        w.set(x, 8, 104, "apoc_facility:mall_storefront_glass")
        w.set(x, 9, 104, "apoc_facility:mall_storefront_glass")
    for x in (24, 25, 28, 31, 32, 36, 37):
        w.set(x, 8, 108, "apoc_facility:mall_storefront_glass")
        w.set(x, 9, 108, "apoc_facility:mall_storefront_glass")
    w.clear_air(29, 7, 104, 29, 8, 104)
    w.place_door(29, 7, 104, "apoc_facility:hospital_swing_door", "south")
    w.fill(30, 7, 109, 30, 10, 115, "apoc_facility:cleanroom_wall_panel")
    w.set(30, 7, 109, "apoc_facility:cleanroom_dado_panel")
    w.clear_air(26, 7, 108, 26, 8, 108)
    w.place_door(26, 7, 108, "apoc_facility:hospital_swing_door", "north")
    w.clear_air(34, 7, 108, 34, 8, 108)
    w.place_door(34, 7, 108, "apoc_facility:hospital_swing_door", "north")

    # Vault #1 (industrial_ops, SW 2F QC Lab, tile (0,0,3): X=10..22, Y=5..11, Z=97..109)
    _build_vault_with_door(
        w, 10, 5, 97, 22, 11, 109,
        door_pos=(22, 7, 103), door_block="apoc_facility:vault_steel_door", door_facing="east",
        lock_category="apoc_facility:industrial_ops",
        reader_pos=(23, 8, 102, "east"), exit_pos=(20, 8, 104, "west"),
    )
    for x in range(13, 39):
        if x in (20, 30, 32, 34):
            continue
        if x % 3 != 0:
            w.set(x, 2, 116, "apoc_facility:window_ribbon", {"facing": "south", "condition": "broken" if x == 26 else "whole"})
            w.set(x, 8, 116, "apoc_facility:window_ribbon", {"facing": "south", "condition": "whole"})
    big(w, "rooftop_ac_unit", 18, 12, 106, "south")
    big(w, "rooftop_ac_unit", 30, 12, 106, "east")

    # --- 9. Outdoor Inter-Building Pipe-Rack Portals & South Logistics Courtyard ISO Containers ---
    _pipe_portal(w, 92, 89, 95, 89, 6, [])
    _pipe_portal(w, 42, 101, 48, 101, 6, [(45, 101)])
    _pipe_portal(w, 76, 27, 76, 36, 6, [(76, 31)])
    _pipe_portal(w, 108, 23, 108, 36, 6, [(108, 29)])

    # South courtyard tactical cover: flush walk-through blue ISO tunnel, walk-in green hazmat ISO, box truck & forklift
    _container(w, 47, 0, 100, 53, 3, 103, "apoc_facility:shipping_container_blue", tunnel_axis="x")
    _container(w, 76, 0, 100, 83, 3, 104, "apoc_facility:shipping_container_green", door_side="east")
    w.place_box_truck_wreck(67, 1, 103, "west")   # occupies X=67..71, Z=103..104 (tile (2,0,3), clear of decon)
    w.place_forklift_wreck(56, 1, 103, "east")    # occupies X=56..58, Z=103..104 (tile (1,0,3))
    w.fill(46, 1, 97, 48, 1, 97, "apoc_facility:gabion_barrier")
    w.fill(86, 1, 102, 88, 1, 102, "apoc_facility:gabion_barrier")

    # Natural reclamation along outer fences and shaded bases
    for ix, iy, iz, face in (
        (4, 1, 110, "east"), (4, 2, 110, "east"), (123, 1, 70, "west"), (123, 2, 70, "west"),
        (94, 1, 45, "west"), (47, 1, 50, "east"),
    ):
        w.set(ix, iy, iz, "apoc_facility:ivy", {face: "true"})
    for wx, wz in ((8, 118), (50, 118), (74, 118), (116, 118), (6, 30), (54, 32), (96, 32), (120, 12)):
        w.set(wx, 1, wz, "apoc_facility:weeds", {"facing": "north", "variant": str((wx + wz) % 3)})
    for gx, gz in ((4, 120), (5, 120), (122, 120), (123, 120)):
        w.set(gx, 1, gz, "apoc_facility:silver_grass", {"facing": "north", "part": "0"})
        w.set(gx, 2, gz, "apoc_facility:silver_grass", {"facing": "north", "part": "1"})

    # --- 10. Place all 5 persistent toxic_gas_source blocks & 1 low-radius radiation_source ---
    for tx, ty, tz, rad, ht, strength in TOXIC_GAS_ZONES:
        w.set(tx, ty, tz, "apoc_facility:toxic_gas_source", None, {
            "id": "apoc_facility:toxic_gas_source",
            "radius": float(rad),
            "height": float(ht),
            "strength": float(strength),
        })
    rx, ry, rz, rrad, rstr = RADIATION_CORE
    w.set(rx, ry, rz, "apoc_facility:radiation_source", None, {
        "id": "apoc_facility:radiation_source",
        "radius": float(rrad),
        "strength": float(rstr),
    })

    # --- 11. Furnish every wing, sub-room, tower & underground chamber and audit ---
    hx, hy, hz, hface, _bed_id = SURGERY_BEDS[0]
    unlocked_target, locked_target = furnish(w, SPAWN_MARKERS, (hx, hy, hz, hface))

    unlocked, locked = w.audit(
        locked_seeds=[
            (16, 7, 103),  # Vault #1 (industrial_ops)
            (54, 7, 83),   # Vault #2 (industrial_ops)
            (112, 1, 45),  # Vault #3 (industrial_customs)
            (76, 12, 80),  # Vault #4 (industrial_director)
        ],
        entrance_seed=(64, 1, 122),
        unlocked_targets=[
            (64, 1, 106),  # Courtyard north of decon
            (50, 1, 101),  # Inside south courtyard blue walk-through ISO container
            (31, 1, 18),   # Rail siding beside tank cars
            (24, 0, 60),   # Tank farm bund sump
            (66, -1, 51),  # Reactor pit
            (64, 1, 70),   # Reactor 1F
            (54, 1, 83),   # Reactor 1F SW Decon Airlock
            (71, 1, 80),   # Reactor 1F Pump & Maintenance Crib
            (84, 1, 88),   # Reactor 1F Glazed Dosing Booth
            (62, 7, 58),   # Reactor 2F Mid-Hall Cross-Bridge
            (69, 7, 50),   # Reactor 2F Central N-S Spine Bridge
            (94, 7, 72),   # 2F Reactor-to-Warehouse Sky-Bridge
            (59, 7, 83),   # Outside Vault #2
            (65, 12, 80),  # Outside Vault #4
            (103, 1, 45),  # Outside Vault #3
            (112, 1, 68),  # Warehouse 1F
            (117, 1, 75),  # Warehouse 1F Manifest Office
            (106, 7, 74),  # Warehouse 2F mezzanine
            (97, 7, 50),   # Warehouse 2F west gallery arm
            (104, 1, 96),  # Powerhouse transformer bays
            (116, 1, 90),  # Powerhouse glazed dispatch booth
            (116, 1, 102), # Powerhouse diesel hall
            (40, -5, 90),  # B1 west tunnel (Admin stairwell wing)
            (63, -5, 90),  # B1 central pump chamber
            (88, -5, 90),  # B1 toxic sump chamber
            (108, -5, 84), # B1 warehouse branch
            (36, 1, 109),  # Admin 1F lobby
            (26, 1, 102),  # Admin 1F infirmary
            (26, 1, 113),  # Admin 1F briefing room
            (29, 7, 101),  # Admin 2F wet chemistry lab
            (23, 7, 103),  # Outside Vault #1
            (26, 7, 112),  # Admin 2F specimen/cryo cold room
            (35, 7, 112),  # Admin 2F QA supervisor office
        ],
        allow_weapons=False,
        allow_radiation=True,
    )
    assert_all_in_reach(w.cells, w.get, [(64, 1, 122)], w._has_support)
    print(f"chemical_plant audited: unlocked={unlocked}, locked={locked} (furnish={unlocked_target}/{locked_target})")
    assert unlocked == 108 and locked == 20, f"Expected 108/20 containers, got {unlocked}/{locked}"
    return w


def main() -> None:
    w = build_chemical_plant()
    meta = export_jigsaw_tiles(
        world=w,
        active_tiles=ACTIVE_TILES,
        root_tile=(2, 0, 2),
        tile_bounds_fn=_tile_bounds,
        tile_of_fn=_tile_of,
        anchor_name="chemical_plant_anchor",
        anchor_local_pos=(0, GROUND_LEVEL, 0),
        start_ground_level=GROUND_LEVEL,
        struct_dir=STRUCT_DIR,
        pool_dir=POOL_DIR,
        processor_dir=PROC_DIR,
        pool_prefix="apoc_facility:chemical_plant",
        processor_prefix="apoc_facility:chemical_plant",
        spawn_markers=SPAWN_MARKERS,
        surgery_beds=SURGERY_BEDS,
        ruin_breaches=0,
        include_ruined=False,
        write_pools_and_processors=True,
    )
    print(f"Exported chemical_plant: {len(meta)} tiles")


if __name__ == "__main__":
    main()
