"""Generate the intact T4 Tarkov-scale International Container Port raid map (container_port, 160x38x160, 25 Jigsaw tiles).

Layout (X=0..159, Y=-7..30, Z=0..159 -> 5x5 grid of 32x38x32 tiles, root_tile=(2,0,2), start_ground_level=7):
  - Sector 1 (Z=0..29): North customs perimeter wall, NW & NE watchtowers, West Boat & Vehicle Maintenance Garage
      (dry fishing_skiff_wreck + forklift), 4-Lane Customs Toll Canopy, Weighbridge & Office, East Security Gatehouse
      & Barracks, Quarantine Bio-Inspection Canopy, and Bunded Twin Fuel Silos with upper catwalk.
  - Sector 2 (Y=-6..-1, walk=-5): B1 Underground Port Utility, Electrical Substation & Smuggler Tunnel linking 4 stairwells
      (West Customs, Central Substation Blockhouse, East Bonded Warehouse, South Seawall Pump Room).
  - Sector 3 (X=4..29, Z=34..86): West 4-Story International Customs & Port Authority Tower + South 2-Story X-Ray Annex,
      exterior fire escape, East 2F Skybridge, Vault #1 (industrial_ops, blue card), Port Infirmary (surgery_bed),
      and 4F Panoramic Master Control Tower Vault #4 (industrial_director, gold card, 2-layer reinforced_security_glass,
      6 jackpot containers marked base=50).
  - Sector 4 (X=33..121, Z=27..88): Dense multi-tier Intermodal Container Labyrinth (walk-in, tunnel, and L-breach
      containers, tactical jersey/sandbag barricades, 2 mid-yard container-top ramps onto the 2F steel skybridge,
      Central Substation Blockhouse, and fortified B1 seawall stairwell headhouse) designed for Boss cover combat.
  - Sector 5 (X=123..155, Z=34..86): Freight Rail Spur with 2 flatbed railcars, East High-Bay Bonded Warehouse with
      2F mezzanine & Vault #3 (industrial_customs, purple card, 5 containers base=38..42), and SE Cold-Chain Reefer Terminal.
  - Sector 6 (Z=88..103): West Pilot Boat Slip (2 waterlogged fishing_skiff_wreck pilot boats), Deep-Water Concrete Quay
      with staging cover, and 2 structurally-complete STS Megacranes with face-connected diagonal stays & hoist spreaders
      placed after ship clearing (Crane #1 hosts Vault #2 industrial_ops, blue card, 3 locked containers).
  - Sector 7 (X=32..147, Z=107..143): Moored 116-Block Ocean Container Freighter (matching Y=0 red waterline & keel Y=-5,
      2 dry gangways, CF Transport Ship / 运输船 multi-lane container arena with angled center stacks, walk-through
      tunnels, overhead plank bridges, bow/stern sniper balconies, 4 under-deck flank stairs, Forward/Midship Cargo Holds
      & Engine Room, 4-Deck Aft Superstructure, red/black funnel & bridge wings).
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, export_jigsaw_tiles  # noqa: E402
from nbt_writer import loot_marks  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
STRUCT_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/container_port"
POOL_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/container_port"
PROC_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/container_port"

ACTIVE_TILES = [(tx, 0, tz) for tz in range(5) for tx in range(5)]

SPAWN_MARKERS = [
    (74, 1, 7),     # North customs plaza
    (18, 1, 20),    # Maintenance garage
    (52, 1, 22),    # Weigh-station office
    (112, 1, 18),   # East gatehouse barracks
    (142, 1, 22),   # Fuel tank farm bund
    (16, 1, 46),    # Customs 1F hall
    (12, 6, 46),    # Customs 2F dispatch
    (18, 11, 50),   # Customs 3F terrace
    (16, 1, 76),    # X-Ray annex 1F
    (58, -5, 45),   # B1 electrical substation
    (106, -5, 45),  # B1 smuggler stash
    (82, -5, 68),   # B1 utility tunnel
    (49, 1, 42),    # Container maze NW aisle
    (78, 1, 43),    # Container maze center north
    (104, 1, 42),   # Container maze NE aisle
    (50, 1, 72),    # Container maze SW aisle
    (106, 1, 76),   # Container maze SE aisle
    (140, 1, 50),   # Bonded warehouse floor
    (140, 1, 76),   # Reefer terminal aisle
    (56, 2, 95),    # Quay west
    (118, 2, 95),   # Quay east
    (72, 2, 112),   # Freighter main deck west
    (60, -3, 125),  # Freighter forward cargo hold
    (112, -3, 125), # Freighter engine room
    (134, 2, 124),  # Freighter aft crew mess
    (62, 1, 77),    # South container canyon
    (70, 1, 63),    # Central Boss arena courtyard
    (47, 2, 125),   # CF Transport Ship West spawn plaza
    (86, 2, 125),   # CF Transport Ship Central diagonal crossfire plaza
    (126, 2, 125),  # CF Transport Ship East spawn plaza
]

SURGERY_BEDS = [
    (7, 6, 54, "east", "apoc_medical:surgery_bed"),
]


def _stair_line_connected(w: VoxelWorld, x: int, y0: int, z0: int, y1: int, z1: int, block: str) -> None:
    """Draw a strictly 6-neighbor face-connected steel cable/stay line in the YZ plane (zero floating diagonals)."""
    steps = max(abs(y1 - y0), abs(z1 - z0), 1)
    py, pz = y0, z0
    w.set(x, py, pz, block)
    for i in range(1, steps + 1):
        ny = round(y0 + (y1 - y0) * i / steps)
        nz = round(z0 + (z1 - z0) * i / steps)
        while py != ny:
            py += 1 if ny > py else -1
            w.set(x, py, pz, block)
        while pz != nz:
            pz += 1 if nz > pz else -1
            w.set(x, py, pz, block)


def _container(w: VoxelWorld, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int,
               wall: str, door_side: str | None = None) -> None:
    w.fill(x0, y0, z0, x1, y1, z1, wall)
    w.fill(x0, y1, z0, x1, y1, z1, "apoc_facility:shipping_container_roof")
    if door_side is not None:
        w.clear_air(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1)
        ym = y0 + 1
        if door_side == "east":
            zm = (z0 + z1) // 2
            w.place_door(x1, ym, zm, "apoc_facility:shipping_container_door", "east", hinge="right")
            w.place_door(x1, ym, zm + 1, "apoc_facility:shipping_container_door", "east", hinge="left")
        elif door_side == "west":
            zm = (z0 + z1) // 2
            w.place_door(x0, ym, zm, "apoc_facility:shipping_container_door", "west", hinge="left")
            w.place_door(x0, ym, zm + 1, "apoc_facility:shipping_container_door", "west", hinge="right")
        elif door_side == "south":
            xm = (x0 + x1) // 2
            w.place_door(xm, ym, z1, "apoc_facility:shipping_container_door", "south", hinge="left")
            w.place_door(xm + 1, ym, z1, "apoc_facility:shipping_container_door", "south", hinge="right")
        elif door_side == "north":
            xm = (x0 + x1) // 2
            w.place_door(xm, ym, z0, "apoc_facility:shipping_container_door", "north", hinge="right")
            w.place_door(xm + 1, ym, z0, "apoc_facility:shipping_container_door", "north", hinge="left")


def _tunnel_container(w: VoxelWorld, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int,
                      wall: str, axis: str) -> None:
    """Open-ended walk-through shipping container with floor flush at y0."""
    w.fill(x0, y0, z0, x1, y1, z1, wall)
    w.fill(x0, y1, z0, x1, y1, z1, "apoc_facility:shipping_container_roof")
    if axis == "x":
        w.clear_air(x0, y0 + 1, z0 + 1, x1, y1 - 1, z1 - 1)
    elif axis == "z":
        w.clear_air(x0 + 1, y0 + 1, z0, x1 - 1, y1 - 1, z1)
    else:
        raise ValueError(f"Unsupported tunnel axis: {axis}")


def _l_breach_container(w: VoxelWorld, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int,
                        wall: str, end_side: str, flank_side: str) -> None:
    """Hollow CQB shipping container with a 2x3 end portal and a 2x3 side breach."""
    w.fill(x0, y0, z0, x1, y1, z1, wall)
    w.fill(x0, y1, z0, x1, y1, z1, "apoc_facility:shipping_container_roof")
    w.clear_air(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1)
    ym0, ym1 = y0 + 1, min(y0 + 3, y1 - 1)
    for side in (end_side, flank_side):
        if side == "east":
            zm = (z0 + z1) // 2
            w.clear_air(x1, ym0, zm, x1, ym1, zm + 1)
        elif side == "west":
            zm = (z0 + z1) // 2
            w.clear_air(x0, ym0, zm, x0, ym1, zm + 1)
        elif side == "south":
            xm = (x0 + x1) // 2
            w.clear_air(xm, ym0, z1, xm + 1, ym1, z1)
        elif side == "north":
            xm = (x0 + x1) // 2
            w.clear_air(xm, ym0, z0, xm + 1, ym1, z0)
        else:
            raise ValueError(f"Unsupported breach side: {side}")


def _barricade_ew(w: VoxelWorld, x: int, y: int, z: int, facing: str = "south") -> None:
    """Waist-high east-west hard cover cluster (jersey barrier flanked by sandbags)."""
    w.set(x - 1, y, z, "apoc_facility:sandbag", {"facing": facing, "layers": "3", "damaged": "false"})
    w.set(x, y, z, "apoc_facility:jersey_barrier", {"facing": facing})
    w.set(x + 1, y, z, "apoc_facility:sandbag", {"facing": facing, "layers": "3", "damaged": "false"})


def _barricade_ns(w: VoxelWorld, x: int, y: int, z: int, facing: str = "east") -> None:
    """Waist-high north-south hard cover cluster (jersey barrier flanked by sandbags)."""
    w.set(x, y, z - 1, "apoc_facility:sandbag", {"facing": facing, "layers": "3", "damaged": "false"})
    w.set(x, y, z, "apoc_facility:jersey_barrier", {"facing": facing})
    w.set(x, y, z + 1, "apoc_facility:sandbag", {"facing": facing, "layers": "3", "damaged": "false"})


def _mast(w: VoxelWorld, x: int, y: int, z: int, height: int, facing: str) -> None:
    w.set(x, y, z, "apoc_facility:mast_pole", {"facing": facing, "foot": "true"})
    for dy in range(1, height):
        w.set(x, y + dy, z, "apoc_facility:mast_pole", {"facing": facing, "foot": "false"})
    w.set(x, y + height, z, "apoc_facility:mast_head", {"facing": facing, "state": "on"})


def _watchtower(w: VoxelWorld, x0: int, z0: int, facing: str, stair_side: str) -> None:
    """Walkable 8x8 concrete/truss perimeter watchtower rising to sniper deck Y=9 (walk=10)."""
    x1, z1 = x0 + 7, z0 + 7
    for lx in (x0, x1):
        for lz in (z0, z1):
            w.fill(lx, 1, lz, lx, 12, lz, "apoc_facility:gantry_steel_truss")
    w.fill(x0, 9, z0, x1, 9, z1, "apoc_facility:quay_concrete")
    w.fill(x0, 13, z0, x1, 13, z1, "apoc_facility:quay_concrete")
    w.clear_air(x0 + 1, 10, z0 + 1, x1 - 1, 12, z1 - 1)
    for x in range(x0, x1 + 1):
        w.set(x, 10, z0, "apoc_facility:catwalk_railing", {"facing": "south"})
        w.set(x, 10, z1, "apoc_facility:catwalk_railing", {"facing": "north"})
    for z in range(z0, z1 + 1):
        w.set(x0, 10, z, "apoc_facility:catwalk_railing", {"facing": "east"})
        w.set(x1, 10, z, "apoc_facility:catwalk_railing", {"facing": "west"})
    w.set(x0 + 3, 12, z0 + 3, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(x0 + 3, 14, z0 + 3, "apoc_facility:searchlight", {"facing": facing, "state": "on"})
    w.set(x0 + 2, 10, z0 + 2, "apoc_facility:equipment_crate", {"facing": "south"}, loot_marks(base=24))
    w.set(x0 + 5, 10, z0 + 2, "apoc_facility:ammo_crate", {"facing": "south"}, loot_marks(base=24))
    # Exterior stair hugging the open perimeter corridor (Z=z0+2..z0+3) clear of south buildings
    for step in range(9):
        sy = 1 + step
        sx = (x1 + 9 - step) if stair_side == "east" else (x0 - 9 + step)
        w.fill(sx, 1, z0 + 2, sx, sy, z0 + 3, "apoc_facility:gantry_steel_truss")
        w.fill(sx, sy, z0 + 2, sx, sy, z0 + 3, "apoc_facility:quay_concrete")
        w.clear_air(sx, sy + 1, z0 + 2, sx, sy + 3, z0 + 3)
    gate_x = x1 if stair_side == "east" else x0
    w.clear_air(gate_x, 10, z0 + 2, gate_x, 12, z0 + 3)


def _sts_gantry_crane(w: VoxelWorld, x0: int, z_back: int, z_front: int, boom_sea_z: int, has_vault: bool) -> None:
    """Structurally complete, zero-floating-block STS container gantry crane rising to Y=27."""
    x1 = x0 + 14  # 15 wide: legs at x0..x0+1 and x1-1..x1
    # Rail bogie beams on quay (Y=2)
    w.fill(x0, 2, z_back - 1, x0 + 1, 2, z_front + 1, "minecraft:gray_concrete")
    w.fill(x1 - 1, 2, z_back - 1, x1, 2, z_front + 1, "minecraft:gray_concrete")
    # Four heavy 2x1 orange steel truss legs rising continuously from Y=2 to Y=27
    for lx in (x0, x1 - 1):
        for lz in (z_back, z_front):
            w.fill(lx, 2, lz, lx + 1, 27, lz, "apoc_facility:gantry_steel_truss")
    # Lower portal beams (Y=8) & cross-bracing
    w.fill(x0, 8, z_back, x1, 8, z_back, "apoc_facility:gantry_steel_truss")
    w.fill(x0, 8, z_front, x1, 8, z_front, "apoc_facility:gantry_steel_truss")
    w.fill(x0, 8, z_back, x0 + 1, 8, z_front, "apoc_facility:gantry_steel_truss")
    w.fill(x1 - 1, 8, z_back, x1, 8, z_front, "apoc_facility:gantry_steel_truss")
    # Main machinery deck (Y=15, walk=16) connecting all 4 legs and extending slightly seaward (z_front+2)
    w.fill(x0, 15, z_back, x1, 15, z_front + 2, "apoc_facility:quay_concrete")
    # Full A-frame top cross-header at Y=27 joining ALL 4 legs seamlessly!
    w.fill(x0, 27, z_back, x1, 27, z_back, "apoc_facility:gantry_steel_truss")
    w.fill(x0, 27, z_front, x1, 27, z_front, "apoc_facility:gantry_steel_truss")
    w.fill(x0 + 5, 27, z_back, x0 + 9, 27, z_front, "apoc_facility:gantry_steel_truss")
    # Twin horizontal boom girders seaward (z_front -> boom_sea_z) & landward counterweight boom (81 -> z_back)
    for bx in (x0 + 5, x0 + 9):
        w.fill(bx, 15, 81, bx, 15, boom_sea_z, "apoc_facility:gantry_steel_truss")
        # Face-connected diagonal forestays & backstays directly from Y=27 apex down to boom!
        _stair_line_connected(w, bx, 27, z_front, 15, boom_sea_z - 2, "apoc_facility:gantry_steel_truss")
        _stair_line_connected(w, bx, 27, z_front, 15, z_front + 14, "apoc_facility:gantry_steel_truss")
        _stair_line_connected(w, bx, 27, z_back, 15, 82, "apoc_facility:gantry_steel_truss")
    # Cross-ties between boom girders + landward counterweight block
    for cz in range(82, boom_sea_z + 1, 6):
        w.fill(x0 + 5, 15, cz, x0 + 9, 15, cz, "apoc_facility:gantry_steel_truss")
    w.fill(x0 + 5, 15, boom_sea_z, x0 + 9, 15, boom_sea_z, "apoc_facility:gantry_steel_truss")
    w.fill(x0 + 4, 15, 80, x0 + 10, 17, 83, "minecraft:gray_concrete")
    # Suspended trolley & 4 continuous iron_bars hoist cables lifting a corrugated container over the ship
    tz = boom_sea_z - 8
    w.fill(x0 + 5, 15, tz - 1, x0 + 9, 15, tz + 1, "minecraft:gray_concrete")
    for hx in (x0 + 5, x0 + 9):
        for hz in (tz - 1, tz + 1):
            w.fill(hx, 13, hz, hx, 14, hz, "minecraft:iron_bars")
    w.fill(x0 + 5, 13, tz - 1, x0 + 9, 13, tz + 1, "apoc_facility:gantry_steel_truss")
    w.fill(x0 + 5, 10, tz - 2, x0 + 9, 12, tz + 2,
           "apoc_facility:shipping_container_yellow" if has_vault else "apoc_facility:shipping_container_green")
    # Warning strobe mounted directly on front top header
    w.set(x0 + 7, 27, z_front + 1, "apoc_facility:port_warning_strobe", {"facing": "south", "state": "on"})
    # Climbable stair from quay east of crane (x1+1..x1+14, Z=z_back+1) up to Y=15
    for step in range(14):
        sx = x1 + 14 - step
        sy = 2 + step
        w.fill(sx, 2, z_back + 1, sx, sy, z_back + 1, "apoc_facility:gantry_steel_truss")
        w.set(sx, sy, z_back + 1, "apoc_facility:quay_concrete")
        w.clear_air(sx, sy + 1, z_back + 1, sx, sy + 3, z_back + 1)
    w.fill(x1 - 1, 15, z_back + 1, x1 + 1, 15, z_back + 2, "apoc_facility:quay_concrete")
    w.clear_air(x1 - 1, 16, z_back + 1, x1, 18, z_back + 2)
    if has_vault:
        # Vault #2: industrial_ops elevated machinery vault STRICTLY inside tile (1,0,3) (X=38..46, Z=96..103)
        # Interior air: X=40..44, Y=16..19, Z=98..101
        w.build_architectural_vault(38, 14, 96, 46, 21, 103)
        w.carve_security_glass_window(40, 17, 102, 44, 18, 103)
        w.place_door(46, 16, 99, "apoc_facility:vault_steel_door", "east")
        w.clear_air(45, 16, 99, 45, 17, 99)
        w.place_reader(47, 17, 100, "east", ["apoc_facility:industrial_ops"])
        w.set(44, 17, 100, "apoc_facility:emergency_exit_button", {"facing": "west"})
        w.set(42, 19, 99, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
        w.set(40, 16, 98, "apoc_facility:industrial_toolbox", {"facing": "south"},
              loot_marks(base=28, lock="apoc_facility:industrial_ops"))
        w.set(42, 16, 98, "apoc_facility:marine_junction_cabinet", {"facing": "south"},
              loot_marks(base=30, lock="apoc_facility:industrial_ops"))
        w.set(40, 16, 101, "apoc_facility:mechanical_parts_crate", {"facing": "north"},
              loot_marks(base=28, lock="apoc_facility:industrial_ops"))
    else:
        # Open searchlight operator cab
        w.fill(x0 + 3, 16, z_back + 2, x0 + 10, 19, z_front, "apoc_facility:gantry_steel_truss")
        w.clear_air(x0 + 4, 16, z_back + 3, x0 + 9, 18, z_front - 1)
        w.clear_air(x0 + 10, 16, z_back + 4, x0 + 10, 17, z_back + 5)
        w.set(x0 + 7, 16, z_front, "minecraft:glass_pane")
        w.set(x0 + 7, 16, z_front + 1, "apoc_facility:searchlight", {"facing": "south", "state": "on"})
        w.set(x0 + 5, 16, z_back + 3, "apoc_facility:industrial_toolbox", {"facing": "east"}, loot_marks(base=24))
        w.set(x0 + 8, 16, z_back + 3, "apoc_facility:marine_junction_cabinet", {"facing": "west"}, loot_marks(base=24))


def build_container_port() -> VoxelWorld:
    w = VoxelWorld(0, 159, -7, 30, 0, 159)

    # --- Base landward apron (Z=0..89, Y=-7..0, walk=1) ---
    w.fill(0, -7, 0, 159, 0, 89, "minecraft:stone")
    w.fill(0, 0, 0, 159, 0, 89, "apoc_facility:asphalt_road")
    w.fill(0, 1, 0, 159, 28, 89, "minecraft:air")
    # Highway lane markings
    for z in range(2, 88, 4):
        w.set(33, 0, z, "apoc_facility:asphalt_yellow_line")
        w.set(121, 0, z, "apoc_facility:asphalt_yellow_line")
    # Concrete perimeter customs wall with iron_bars crest (4 highway lanes open at X=64..95)
    for x in range(1, 159):
        if not (64 <= x <= 95):
            w.fill(x, 1, 1, x, 3, 1, "apoc_facility:weathered_concrete")
            w.set(x, 4, 1, "minecraft:iron_bars")
    for z in range(1, 90):
        w.fill(1, 1, z, 1, 3, z, "apoc_facility:weathered_concrete")
        w.set(1, 4, z, "minecraft:iron_bars")
        w.fill(158, 1, z, 158, 3, z, "apoc_facility:weathered_concrete")
        w.set(158, 4, z, "minecraft:iron_bars")

    # ========================================================================
    # SECTOR 1: North Perimeter, Watchtowers, Garage, Customs Toll, Weighbridge & Fuel Farm
    # ========================================================================
    _watchtower(w, 4, 3, "south", "east")
    _watchtower(w, 148, 3, "south", "west")

    # West Boat & Vehicle Maintenance Garage (X=6..29, Z=13..29, inside tile 0,0,0)
    w.fill(6, 0, 13, 29, 0, 29, "apoc_facility:quay_concrete")
    w.fill(6, 1, 13, 29, 7, 29, "apoc_facility:weathered_concrete")
    w.clear_air(7, 1, 14, 28, 6, 28)
    for tx in (12, 18, 24):
        w.fill(tx, 6, 14, tx, 6, 28, "apoc_facility:gantry_steel_truss")
    w.set(15, 6, 21, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(22, 6, 21, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.clear_air(29, 1, 16, 29, 4, 20)
    w.clear_air(29, 1, 23, 29, 4, 26)
    w.set(30, 5, 18, "apoc_facility:port_wayfinding_sign", {"facing": "east", "symbol": "cargo"})
    # Dry fishing skiff on wooden repair cradle + forklift
    w.fill(10, 1, 16, 13, 1, 16, "apoc_facility:pier_timber_planks")
    w.fill(10, 1, 20, 13, 1, 20, "apoc_facility:pier_timber_planks")
    w.place_fishing_skiff_wreck(11, 2, 19, "north", waterlogged=False)
    w.place_forklift_wreck(22, 1, 22, "west")
    w.set(8, 1, 27, "apoc_facility:industrial_toolbox", {"facing": "east"}, loot_marks(base=20))
    w.set(10, 1, 27, "apoc_facility:mechanical_parts_crate", {"facing": "north"}, loot_marks(base=20))
    w.set(12, 1, 27, "apoc_facility:cargo_rack", {"facing": "north", "condition": "stocked"}, loot_marks(base=18))
    w.set(14, 1, 27, "apoc_facility:marine_junction_cabinet", {"facing": "north"}, loot_marks(base=20))
    w.set(8, 1, 14, "apoc_facility:crew_locker", {"facing": "south"}, loot_marks(base=18))

    # Central 4-Lane Customs Toll Canopy (X=64..95, Z=8..15, tile 2,0,0)
    for px in (65, 73, 81, 89, 95):
        w.fill(px, 1, 9, px, 4, 9, "apoc_facility:quay_concrete")
        w.fill(px, 1, 14, px, 4, 14, "apoc_facility:quay_concrete")
    w.fill(64, 5, 9, 95, 5, 14, "apoc_facility:quay_concrete")
    for x in range(64, 96):
        w.set(x, 5, 9, "apoc_facility:shipping_container_blue")
        w.set(x, 5, 14, "apoc_facility:shipping_container_blue")
    for lx in (69, 77, 85, 92):
        w.set(lx, 4, 11, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(66, 6, 9, "apoc_facility:searchlight", {"facing": "north", "state": "on"})
    w.set(93, 6, 9, "apoc_facility:searchlight", {"facing": "north", "state": "on"})
    # Toll booths & queued vehicles
    for bx in (72, 84):
        w.fill(bx, 1, 10, bx + 3, 4, 13, "apoc_facility:quay_concrete")
        w.clear_air(bx + 1, 1, 11, bx + 2, 3, 12)
        w.set(bx, 2, 11, "minecraft:glass_pane")
        w.set(bx + 3, 2, 11, "minecraft:glass_pane")
        w.place_door(bx + 1, 1, 13, "apoc_facility:heavy_bunker_door", "south")
        w.set(bx + 2, 1, 11, "apoc_facility:customs_file_cabinet", {"facing": "south"}, loot_marks(base=18))
        w.set(bx + 1, 3, 9, "apoc_facility:port_wayfinding_sign", {"facing": "north", "symbol": "customs"})
    w.place_box_truck_wreck(78, 1, 22, "south")
    w.place_sedan_wreck(68, 1, 22, "south")
    w.place_ambulance(90, 1, 22, "south")

    # Truck Weighbridge & Weigh-Station Office (X=44..60, Z=14..26, tile 1,0,0)
    w.fill(44, 0, 14, 58, 0, 18, "apoc_facility:reinforced_floor_plate")
    w.fill(46, 1, 20, 58, 5, 26, "apoc_facility:weathered_concrete")
    w.clear_air(47, 1, 21, 57, 4, 25)
    w.place_door(52, 1, 20, "apoc_facility:heavy_bunker_door", "north")
    w.set(49, 2, 20, "minecraft:glass_pane")
    w.set(55, 2, 20, "minecraft:glass_pane")
    w.set(52, 4, 23, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(48, 1, 24, "apoc_facility:customs_file_cabinet", {"facing": "north"}, loot_marks(base=20))
    w.set(56, 1, 24, "apoc_facility:industrial_toolbox", {"facing": "north"}, loot_marks(base=18))

    # East Security Gatehouse, Barracks & Quarantine Bio-Inspection Canopy (X=100..124, Z=12..26, tile 3,0,0)
    w.fill(104, 1, 12, 122, 5, 25, "apoc_facility:weathered_concrete")
    w.clear_air(105, 1, 13, 121, 4, 24)
    w.place_door(104, 1, 18, "apoc_facility:heavy_bunker_door", "west")
    w.place_door(113, 1, 25, "apoc_facility:heavy_bunker_door", "south")
    w.set(112, 4, 18, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(118, 1, 14, "apoc_facility:crew_locker", {"facing": "west"}, loot_marks(base=20))
    w.set(120, 1, 14, "apoc_facility:crew_locker", {"facing": "west"}, loot_marks(base=20))
    w.set(118, 1, 22, "apoc_facility:ration_box", {"facing": "north"}, loot_marks(base=18))
    w.set(106, 1, 14, "apoc_facility:first_aid_kit", {"facing": "east"}, loot_marks(base=20))
    w.set(106, 1, 22, "apoc_facility:equipment_crate", {"facing": "east"}, loot_marks(base=24))
    # Quarantine bio-inspection tent strip west of barracks (X=97..102, Z=14..24)
    for cz in (14, 24):
        w.fill(97, 1, cz, 97, 4, cz, "apoc_facility:gantry_steel_truss")
        w.fill(102, 1, cz, 102, 4, cz, "apoc_facility:gantry_steel_truss")
    w.fill(97, 4, 14, 102, 4, 24, "apoc_facility:quarantine_tarp", {"facing": "south", "open": "false"})
    w.set(99, 1, 19, "apoc_facility:decon_shower_gantry", {"facing": "south"})

    # Bunded Twin Cylindrical Fuel Silos (X=131..154, Z=13..29, tile 4,0,0) with upper connecting catwalk & stair
    for fx0 in (133, 145):
        w.fill(fx0, 1, 17, fx0 + 7, 10, 24, "minecraft:light_gray_concrete")
        w.fill(fx0 + 1, 1, 16, fx0 + 6, 10, 25, "minecraft:light_gray_concrete")
        w.fill(fx0, 4, 17, fx0 + 7, 4, 24, "apoc_facility:shipping_container_yellow")
        w.fill(fx0, 8, 17, fx0 + 7, 8, 24, "apoc_facility:shipping_container_red")
    w.fill(140, 10, 19, 145, 10, 22, "apoc_facility:quay_concrete")
    w.set(142, 11, 19, "apoc_facility:catwalk_railing", {"facing": "south"})
    w.set(142, 11, 22, "apoc_facility:catwalk_railing", {"facing": "north"})
    w.set(136, 11, 20, "apoc_facility:fuel_pipe_manifold", {"facing": "south"})
    w.set(148, 11, 20, "apoc_facility:fuel_pipe_manifold", {"facing": "south"})
    w.set(136, 1, 27, "apoc_facility:fuel_pipe_manifold", {"facing": "south"})
    w.set(148, 1, 27, "apoc_facility:fuel_pipe_manifold", {"facing": "south"})
    _mast(w, 36, 1, 12, 9, "east")
    _mast(w, 124, 1, 10, 9, "west")

    # North staging & toll exit tactical chicanes (Z=27..33)
    _tunnel_container(w, 33, 0, 27, 41, 4, 30, "apoc_facility:shipping_container_blue", "x")
    _l_breach_container(w, 62, 0, 28, 70, 4, 31, "apoc_facility:shipping_container_yellow", "east", "south")
    _tunnel_container(w, 85, 0, 28, 93, 4, 31, "apoc_facility:shipping_container_red", "x")
    _barricade_ew(w, 75, 1, 30, "north")
    _container(w, 110, 0, 27, 119, 4, 30, "apoc_facility:shipping_container_green")
    _container(w, 110, 5, 27, 119, 8, 30, "apoc_facility:shipping_container_yellow")

    # ========================================================================
    # SECTOR 2: B1 Underground Port Utility, Substation & Smuggler Tunnel (Y=-6..-1, walk=-5)
    # ========================================================================
    # Main east-west spine corridor (X=21..136, Z=50..53)
    w.fill(21, -6, 49, 136, -1, 54, "apoc_facility:bunker_dado_concrete")
    w.clear_air(22, -5, 50, 135, -2, 53)
    w.fill(22, -6, 50, 135, -6, 53, "apoc_facility:quay_concrete")
    # South seawall spur corridor (X=80..85, Z=53..82)
    w.fill(79, -6, 53, 86, -1, 82, "apoc_facility:bunker_dado_concrete")
    w.clear_air(80, -5, 53, 85, -2, 81)
    w.fill(80, -6, 53, 85, -6, 81, "apoc_facility:quay_concrete")
    # Underground ceiling lights along spine & spur
    for lx in range(28, 134, 14):
        w.set(lx, -2, 51, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    for lz in (60, 70, 78):
        w.set(82, -2, lz, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    # B1 Electrical Substation Room (X=52..62, Z=41..49)
    w.fill(51, -6, 40, 63, -1, 49, "apoc_facility:bunker_dado_concrete")
    w.clear_air(52, -5, 41, 62, -2, 49)
    w.fill(52, -6, 41, 62, -6, 49, "apoc_facility:quay_concrete")
    w.clear_air(56, -5, 49, 58, -3, 50)
    w.set(57, -2, 44, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(54, -5, 42, "apoc_facility:field_generator", {"facing": "south", "state": "on"})
    w.set(60, -5, 42, "apoc_facility:marine_junction_cabinet", {"facing": "south"}, loot_marks(base=26))
    w.set(53, -5, 46, "apoc_facility:industrial_toolbox", {"facing": "east"}, loot_marks(base=24))
    w.set(61, -5, 46, "apoc_facility:mechanical_parts_crate", {"facing": "west"}, loot_marks(base=24))
    # B1 Smuggler Contraband Stash Room (X=100..112, Z=41..49)
    w.fill(99, -6, 40, 113, -1, 49, "apoc_facility:bunker_dado_concrete")
    w.clear_air(100, -5, 41, 112, -2, 49)
    w.fill(100, -6, 41, 112, -6, 49, "apoc_facility:quay_concrete")
    w.clear_air(105, -5, 49, 107, -3, 50)
    w.set(106, -2, 44, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(101, -5, 42, "apoc_facility:contraband_case", {"facing": "south"}, loot_marks(base=30))
    w.set(103, -5, 42, "apoc_facility:contraband_case", {"facing": "south"}, loot_marks(base=30))
    w.set(110, -5, 42, "apoc_facility:shipping_crate", {"facing": "south"}, loot_marks(base=26))
    w.set(111, -5, 46, "apoc_facility:export_supply_pallet", {"facing": "west"}, loot_marks(base=26))

    # 4 B1 <-> 1F Stairwells (6 steps climbing south from Y=-5 to Y=0)
    for sx0, sz0 in ((22, 54), (76, 54), (134, 54), (82, 82)):
        for s in range(6):
            sy = -5 + s
            sz = sz0 + s
            w.fill(sx0, -6, sz, sx0 + 1, sy, sz, "apoc_facility:quay_concrete")
            w.fill(sx0, sy, sz, sx0 + 1, sy, sz, "apoc_facility:quay_concrete_stairs",
                   {"facing": "south", "half": "bottom", "shape": "straight"})
            w.clear_air(sx0, sy + 1, sz, sx0 + 1, 3, sz)
        # Clear entry landing below bottom step
        w.clear_air(sx0, -5, sz0 - 1, sx0 + 1, -2, sz0 - 1)

    # ========================================================================
    # SECTOR 3: West 4F Customs Tower (Z=34..62) + South X-Ray Annex (Z=65..86)
    # ========================================================================
    w.fill(4, 0, 34, 29, 0, 62, "apoc_facility:quay_concrete")
    w.fill(4, 1, 34, 29, 15, 62, "apoc_facility:weathered_concrete")
    w.clear_air(5, 1, 35, 28, 14, 61)
    # Keep B1 stair opening inside Customs 1F clear (X=22..23, Z=54..59)
    w.clear_air(22, 0, 54, 23, 3, 59)
    w.fill(5, 5, 35, 28, 5, 61, "apoc_facility:quay_concrete")
    w.fill(5, 10, 35, 28, 10, 61, "apoc_facility:quay_concrete")
    w.fill(4, 15, 34, 29, 15, 62, "apoc_facility:quay_concrete")
    for y_trim in (5, 10, 15):
        for x in range(4, 30):
            w.set(x, y_trim, 34, "apoc_facility:shipping_container_blue")
            w.set(x, y_trim, 62, "apoc_facility:shipping_container_blue")
        for z in range(34, 63):
            w.set(4, y_trim, z, "apoc_facility:shipping_container_blue")
            w.set(29, y_trim, z, "apoc_facility:shipping_container_blue")
    for fy in (2, 3, 7, 8, 12, 13):
        for x in (8, 9, 10, 11, 21, 22, 23):
            w.set(x, fy, 34, "apoc_facility:mall_storefront_glass")
    w.clear_air(15, 1, 34, 18, 3, 34)
    w.clear_air(29, 1, 46, 29, 3, 49)
    w.set(16, 4, 33, "apoc_facility:port_wayfinding_sign", {"facing": "north", "symbol": "customs"})
    # Enclosed skyway joining Customs Tower (Z=62) <-> South X-Ray Annex (Z=65) at 1F & 2F
    w.fill(12, 0, 62, 20, 9, 65, "apoc_facility:weathered_concrete")
    w.clear_air(13, 1, 62, 19, 4, 65)
    w.clear_air(13, 6, 62, 19, 8, 65)
    w.fill(13, 5, 62, 19, 5, 65, "apoc_facility:quay_concrete")
    # South 2-Story Cargo X-Ray Screening Annex (X=4..29, Z=65..86, tile 0,0,2)
    w.fill(4, 0, 65, 29, 0, 86, "apoc_facility:quay_concrete")
    w.fill(4, 1, 65, 29, 9, 86, "apoc_facility:weathered_concrete")
    w.clear_air(5, 1, 66, 28, 8, 85)
    w.fill(5, 5, 66, 28, 5, 85, "apoc_facility:quay_concrete")
    w.clear_air(13, 1, 65, 19, 4, 65)
    w.clear_air(13, 6, 65, 19, 8, 65)
    w.clear_air(14, 1, 86, 18, 3, 86)
    w.clear_air(29, 1, 74, 29, 3, 77)
    w.set(16, 4, 87, "apoc_facility:port_wayfinding_sign", {"facing": "south", "symbol": "anchor"})
    for lx in (10, 22):
        for lz in (72, 80):
            w.set(lx, 4, lz, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
            w.set(lx, 8, lz, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(7, 1, 74, "apoc_facility:shipping_crate", {"facing": "east"}, loot_marks(base=22))
    w.set(7, 1, 76, "apoc_facility:export_supply_pallet", {"facing": "east"}, loot_marks(base=22))
    w.set(7, 1, 78, "apoc_facility:contraband_case", {"facing": "east"}, loot_marks(base=26))
    w.set(25, 1, 70, "apoc_facility:customs_file_cabinet", {"facing": "west"}, loot_marks(base=22))
    w.set(25, 1, 72, "apoc_facility:customs_file_cabinet", {"facing": "west"}, loot_marks(base=22))
    w.set(25, 6, 72, "apoc_facility:crew_locker", {"facing": "west"}, loot_marks(base=22))
    w.set(25, 6, 76, "apoc_facility:cargo_rack", {"facing": "west", "condition": "stocked"}, loot_marks(base=22))
    w.set(8, 6, 78, "apoc_facility:industrial_toolbox", {"facing": "east"}, loot_marks(base=22))

    # Customs Tower Stairwells (interior main + exterior west fire-escape)
    for step in range(5):
        sy, sz = 1 + step, 50 - step
        w.fill(26, 1, sz, 27, sy, sz, "apoc_facility:quay_concrete")
        w.fill(26, sy, sz, 27, sy, sz, "apoc_facility:quay_concrete_stairs",
               {"facing": "north", "half": "bottom", "shape": "straight"})
        if step < 4:
            w.clear_air(26, 5, sz, 27, 5, sz)
        w.clear_air(26, sy + 1, sz, 27, sy + 3, sz)
    for step in range(5):
        sy, sz = 6 + step, 44 - step
        w.fill(26, 6, sz, 27, sy, sz, "apoc_facility:quay_concrete")
        w.fill(26, sy, sz, 27, sy, sz, "apoc_facility:quay_concrete_stairs",
               {"facing": "north", "half": "bottom", "shape": "straight"})
        if step < 4:
            w.clear_air(26, 10, sz, 27, 10, sz)
        w.clear_air(26, sy + 1, sz, 27, sy + 3, sz)
    for step in range(5):
        sy, sz = 11 + step, 36 + step
        w.fill(24, 11, sz, 25, sy, sz, "apoc_facility:quay_concrete")
        w.fill(24, sy, sz, 25, sy, sz, "apoc_facility:quay_concrete_stairs",
               {"facing": "south", "half": "bottom", "shape": "straight"})
        if step < 4:
            w.clear_air(24, 15, sz, 25, 15, sz)
        w.clear_air(24, sy + 1, sz, 25, sy + 3, sz)
    # Exterior west fire-escape stair 1F -> 2F (X=2..3, Z=40..44)
    for step in range(5):
        sy, sz = 1 + step, 40 + step
        w.fill(2, 1, sz, 3, sy, sz, "apoc_facility:gantry_steel_truss")
        w.fill(2, sy, sz, 3, sy, sz, "apoc_facility:quay_concrete")
        w.clear_air(2, sy + 1, sz, 3, sy + 3, sz)
    w.fill(2, 5, 45, 4, 5, 46, "apoc_facility:quay_concrete")
    w.clear_air(4, 6, 45, 4, 8, 46)

    # Customs 1F Hall containers (10)
    for lx in (10, 20):
        for lz in (40, 52):
            w.set(lx, 4, lz, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.fill(6, 1, 41, 14, 1, 41, "apoc_facility:reception_counter", {"facing": "north"})
    for cx in (6, 8, 10, 12):
        w.set(cx, 1, 36, "apoc_facility:customs_file_cabinet", {"facing": "south"}, loot_marks(base=18))
    w.set(6, 1, 52, "apoc_facility:crew_locker", {"facing": "east"}, loot_marks(base=18))
    w.set(6, 1, 54, "apoc_facility:crew_locker", {"facing": "east"}, loot_marks(base=18))
    w.set(6, 1, 58, "apoc_facility:contraband_case", {"facing": "north"}, loot_marks(base=22))
    w.set(8, 1, 58, "apoc_facility:contraband_case", {"facing": "north"}, loot_marks(base=22))
    w.set(16, 1, 58, "apoc_facility:cargo_rack", {"facing": "north", "condition": "stocked"}, loot_marks(base=18))
    w.set(18, 1, 58, "apoc_facility:shipping_crate", {"facing": "north"}, loot_marks(base=20))

    # Customs 2F Dispatch, Server Room & Port Infirmary
    for lx in (10, 20):
        for lz in (40, 52):
            w.set(lx, 9, lz, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.fill(5, 6, 48, 18, 9, 48, "apoc_facility:weathered_concrete")
    w.clear_air(14, 6, 48, 16, 8, 48)
    for sx in (6, 8, 10):
        w.set(sx, 6, 36, "apoc_facility:server_rack", {"facing": "south"})
    w.set(13, 6, 36, "apoc_facility:customs_file_cabinet", {"facing": "south"}, loot_marks(base=22))
    w.set(15, 6, 36, "apoc_facility:customs_file_cabinet", {"facing": "south"}, loot_marks(base=22))
    w.set(6, 6, 40, "apoc_facility:marine_junction_cabinet", {"facing": "east"}, loot_marks(base=20))
    w.set(6, 6, 42, "apoc_facility:marine_junction_cabinet", {"facing": "east"}, loot_marks(base=20))
    w.set(18, 6, 36, "apoc_facility:crew_locker", {"facing": "south"}, loot_marks(base=20))
    w.set(20, 6, 36, "apoc_facility:crew_locker", {"facing": "south"}, loot_marks(base=20))
    w.set(12, 6, 42, "apoc_facility:radio_station", {"facing": "south"})
    w.place_military_bed(7, 6, 54, "east")
    w.set(6, 6, 53, "apoc_facility:vital_monitor", {"facing": "east", "state": "on"})
    w.set(6, 6, 59, "apoc_facility:medicine_cabinet", {"facing": "north"}, loot_marks(base=22))
    w.set(8, 6, 59, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=22))
    w.set(10, 6, 59, "apoc_facility:medical_refrigerator", {"facing": "north"}, loot_marks(base=24))

    # Customs 3F Radar Terrace & Vault #1 (industrial_ops, blue card, tile 0,0,1, 4 locked)
    w.build_architectural_vault(5, 9, 35, 16, 15, 45)
    w.carve_security_glass_window(15, 12, 39, 16, 12, 41)
    w.carve_security_glass_window(9, 12, 44, 12, 12, 45)
    w.place_door(11, 11, 45, "apoc_facility:vault_steel_door", "south")
    w.clear_air(11, 11, 44, 11, 12, 44)
    w.place_reader(12, 12, 46, "south", ["apoc_facility:industrial_ops"])
    w.set(10, 12, 43, "apoc_facility:emergency_exit_button", {"facing": "north"})
    w.set(10, 13, 40, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(7, 11, 37, "apoc_facility:customs_file_cabinet", {"facing": "south"},
          loot_marks(base=28, lock="apoc_facility:industrial_ops"))
    w.set(9, 11, 37, "apoc_facility:industrial_toolbox", {"facing": "south"},
          loot_marks(base=28, lock="apoc_facility:industrial_ops"))
    w.set(11, 11, 37, "apoc_facility:mechanical_parts_crate", {"facing": "south"},
          loot_marks(base=30, lock="apoc_facility:industrial_ops"))
    w.set(13, 11, 37, "apoc_facility:contraband_case", {"facing": "south"},
          loot_marks(base=32, lock="apoc_facility:industrial_ops"))
    w.set(7, 11, 58, "apoc_facility:shipping_crate", {"facing": "north"}, loot_marks(base=24))
    w.set(10, 11, 58, "apoc_facility:export_supply_pallet", {"facing": "north"}, loot_marks(base=24))
    w.set(13, 11, 58, "apoc_facility:crew_locker", {"facing": "north"}, loot_marks(base=22))
    w.set(20, 14, 52, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})

    # Customs 4F Panoramic Port Master Control Tower — Vault #4 (industrial_director, gold card, tile 0,0,1, 6 jackpot base=50)
    for x in range(4, 30):
        w.set(x, 16, 34, "apoc_facility:catwalk_railing", {"facing": "south"})
        w.set(x, 16, 62, "apoc_facility:catwalk_railing", {"facing": "north"})
    for z in range(34, 63):
        w.set(4, 16, z, "apoc_facility:catwalk_railing", {"facing": "east"})
        w.set(29, 16, z, "apoc_facility:catwalk_railing", {"facing": "west"})
    w.build_architectural_vault(7, 14, 46, 22, 22, 60)
    w.carve_security_glass_window(11, 17, 59, 18, 19, 60)  # south harbor view
    w.carve_security_glass_window(21, 17, 50, 22, 19, 56)  # east container maze & cranes
    w.carve_security_glass_window(7, 17, 50, 8, 19, 56)    # west sea horizon
    w.place_door(14, 16, 46, "apoc_facility:blast_airlock_door", "north")
    w.clear_air(14, 16, 47, 14, 17, 47)
    w.place_reader(15, 17, 45, "north", ["apoc_facility:industrial_director"])
    w.set(13, 17, 48, "apoc_facility:emergency_exit_button", {"facing": "south"})
    w.set(14, 20, 52, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(18, 20, 55, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(11, 20, 55, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.fill(12, 16, 57, 17, 16, 57, "apoc_facility:rugged_terminal", {"facing": "north"})
    w.set(9, 16, 49, "apoc_facility:contraband_case", {"facing": "east"},
          loot_marks(base=50, lock="apoc_facility:industrial_director"))
    w.set(9, 16, 51, "apoc_facility:contraband_case", {"facing": "east"},
          loot_marks(base=50, lock="apoc_facility:industrial_director"))
    w.set(9, 16, 54, "apoc_facility:commercial_safe", {"facing": "east"},
          loot_marks(base=50, lock="apoc_facility:industrial_director"))
    w.set(9, 16, 57, "apoc_facility:equipment_crate", {"facing": "east"},
          loot_marks(base=50, lock="apoc_facility:industrial_director"))
    w.set(19, 16, 49, "apoc_facility:weapon_case_left", {"facing": "west"},
          loot_marks(base=50, lock="apoc_facility:industrial_director"))
    w.set(19, 16, 50, "apoc_facility:weapon_case_right", {"facing": "west"})
    w.set(19, 16, 57, "apoc_facility:customs_file_cabinet", {"facing": "west"},
          loot_marks(base=50, lock="apoc_facility:industrial_director"))
    w.set(14, 23, 53, "apoc_facility:comms_antenna", {"facing": "south"})
    w.set(15, 23, 53, "apoc_facility:comms_antenna", {"facing": "south"})
    w.set(22, 22, 61, "apoc_facility:port_warning_strobe", {"facing": "south", "state": "on"})

    # ========================================================================
    # SECTOR 4: Central 3-Tier Container Labyrinth, Substation & Elevated Catwalk
    # ========================================================================
    # 8 ground walk-in containers (well clear of seams X=31|32,63|64,95|96,127|128 and Z=31|32,63|64,95|96)
    _container(w, 38, 0, 36, 47, 4, 40, "apoc_facility:shipping_container_red", "east")
    w.set(40, 1, 37, "apoc_facility:shipping_crate", {"facing": "east"}, loot_marks(base=22))
    w.set(40, 1, 39, "apoc_facility:export_supply_pallet", {"facing": "east"}, loot_marks(base=22))

    _container(w, 38, 0, 52, 47, 4, 56, "apoc_facility:shipping_container_blue", "east")
    w.set(40, 1, 53, "apoc_facility:mechanical_parts_crate", {"facing": "east"}, loot_marks(base=22))
    w.set(40, 1, 55, "apoc_facility:industrial_toolbox", {"facing": "east"}, loot_marks(base=22))

    _container(w, 38, 0, 68, 47, 4, 72, "apoc_facility:shipping_container_green", "east")
    w.set(40, 1, 69, "apoc_facility:contraband_case", {"facing": "east"}, loot_marks(base=26))
    w.set(40, 1, 71, "apoc_facility:cargo_rack", {"facing": "east", "condition": "stocked"}, loot_marks(base=20))

    _container(w, 51, 0, 36, 60, 4, 40, "apoc_facility:shipping_container_yellow", "south")
    w.set(53, 1, 37, "apoc_facility:shipping_crate", {"facing": "south"}, loot_marks(base=22))
    w.set(57, 1, 37, "apoc_facility:marine_junction_cabinet", {"facing": "south"}, loot_marks(base=22))

    _container(w, 51, 0, 74, 60, 4, 78, "apoc_facility:shipping_container_red", "north")
    w.set(53, 1, 77, "apoc_facility:export_supply_pallet", {"facing": "north"}, loot_marks(base=22))
    w.set(57, 1, 77, "apoc_facility:ration_box", {"facing": "north"}, loot_marks(base=18))

    _container(w, 99, 0, 36, 108, 4, 40, "apoc_facility:shipping_container_blue", "south")
    w.set(101, 1, 37, "apoc_facility:mechanical_parts_crate", {"facing": "south"}, loot_marks(base=22))
    w.set(105, 1, 37, "apoc_facility:medicine_cabinet", {"facing": "south"}, loot_marks(base=20))

    _container(w, 99, 0, 68, 108, 4, 72, "apoc_facility:shipping_container_yellow", "west")
    w.set(106, 1, 69, "apoc_facility:contraband_case", {"facing": "west"}, loot_marks(base=26))
    w.set(106, 1, 71, "apoc_facility:customs_file_cabinet", {"facing": "west"}, loot_marks(base=22))

    _container(w, 111, 0, 52, 120, 4, 56, "apoc_facility:shipping_container_green", "west")
    w.set(118, 1, 53, "apoc_facility:shipping_crate", {"facing": "west"}, loot_marks(base=22))
    w.set(118, 1, 55, "apoc_facility:industrial_toolbox", {"facing": "west"}, loot_marks(base=22))

    # 2nd-tier walk-in containers (accessible directly from elevated catwalk Y=5!)
    _container(w, 38, 5, 52, 47, 9, 56, "apoc_facility:shipping_container_yellow", "north")
    w.set(42, 6, 55, "apoc_facility:contraband_case", {"facing": "north"}, loot_marks(base=28))
    _container(w, 111, 5, 52, 120, 9, 56, "apoc_facility:shipping_container_red", "north")
    w.set(115, 6, 55, "apoc_facility:export_supply_pallet", {"facing": "north"}, loot_marks(base=26))
    # 2nd & 3rd-tier stacked solid containers creating vertical labyrinth cover
    _container(w, 38, 5, 36, 47, 9, 40, "apoc_facility:shipping_container_green")
    _container(w, 38, 10, 36, 47, 13, 40, "apoc_facility:shipping_container_yellow")
    _container(w, 51, 5, 36, 60, 9, 40, "apoc_facility:shipping_container_blue")
    _container(w, 99, 5, 36, 108, 9, 40, "apoc_facility:shipping_container_red")
    _container(w, 99, 10, 36, 108, 13, 40, "apoc_facility:shipping_container_green")
    _container(w, 38, 5, 68, 47, 9, 72, "apoc_facility:shipping_container_red")
    _container(w, 99, 5, 68, 108, 9, 72, "apoc_facility:shipping_container_blue")

    # Central Substation Blockhouse (X=72..83, Z=52..61) linking B1 <-> 1F <-> 2F Skybridge
    w.fill(72, 0, 52, 83, 5, 61, "apoc_facility:weathered_concrete")
    w.clear_air(73, 1, 53, 82, 4, 60)
    w.clear_air(76, 0, 54, 77, 4, 59)  # B1 stair well opening
    w.clear_air(76, 1, 52, 77, 3, 52)
    w.clear_air(76, 1, 61, 77, 3, 61)
    w.set(74, 4, 56, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(73, 1, 55, "apoc_facility:marine_junction_cabinet", {"facing": "east"}, loot_marks(base=22))
    w.set(82, 1, 55, "apoc_facility:industrial_toolbox", {"facing": "west"}, loot_marks(base=22))

    # Elevated 2F Steel Skybridge Catwalk (X=29..130, Z=48..50, Y=5, walk=6)
    w.clear_air(29, 6, 48, 29, 8, 50)
    w.fill(29, 5, 48, 130, 5, 50, "apoc_facility:quay_concrete")
    for px in range(36, 128, 10):
        w.fill(px, 1, 48, px, 4, 48, "apoc_facility:gantry_steel_truss")
        w.fill(px, 1, 50, px, 4, 50, "apoc_facility:gantry_steel_truss")
    # Branches to 2nd-tier walk-in containers at X=42..43, Z=50..52 and X=115..116, Z=50..52
    w.fill(41, 5, 50, 44, 5, 51, "apoc_facility:quay_concrete")
    w.fill(114, 5, 50, 117, 5, 51, "apoc_facility:quay_concrete")
    # Yard vehicles & loose cover pallets
    w.place_forklift_wreck(65, 1, 66, "east")
    w.place_forklift_wreck(90, 1, 66, "west")
    w.place_box_truck_wreck(68, 1, 82, "east")
    w.set(55, 1, 62, "apoc_facility:shipping_crate", {"facing": "south"}, loot_marks(base=20))
    w.set(57, 1, 62, "apoc_facility:export_supply_pallet", {"facing": "south"}, loot_marks(base=20))
    w.set(92, 1, 44, "apoc_facility:cargo_rack", {"facing": "west", "condition": "stocked"}, loot_marks(base=20))
    w.set(92, 1, 76, "apoc_facility:mechanical_parts_crate", {"facing": "north"}, loot_marks(base=22))
    _mast(w, 88, 1, 85, 9, "north")

    # --- Boss-ready tactical container canyons, skybridge ramps & fortified B1 headhouse ---
    # North-central container maze & Mid-Yard Skybridge Ramp #1 (X=62..97, Z=35..47)
    _l_breach_container(w, 63, 0, 36, 67, 4, 45, "apoc_facility:shipping_container_green", "south", "east")
    _container(w, 63, 5, 36, 67, 8, 45, "apoc_facility:shipping_container_yellow")
    _container(w, 70, 0, 35, 75, 4, 39, "apoc_facility:shipping_container_red")
    for step in range(4):
        sy, sz = 1 + step, 31 + step
        w.fill(71, 1, sz, 72, sy, sz, "apoc_facility:gantry_steel_truss")
        w.fill(71, sy, sz, 72, sy, sz, "apoc_facility:quay_concrete_stairs",
               {"facing": "south", "half": "bottom", "shape": "straight"})
        w.clear_air(71, sy + 1, sz, 72, sy + 3, sz)
    w.fill(70, 5, 39, 72, 5, 39, "apoc_facility:quay_concrete_stairs",
           {"facing": "south", "half": "bottom", "shape": "straight"})
    w.fill(70, 5, 40, 72, 5, 47, "apoc_facility:quay_concrete")
    for sx in (70, 72):
        w.fill(sx, 1, 41, sx, 4, 41, "apoc_facility:gantry_steel_truss")
        w.fill(sx, 1, 46, sx, 4, 46, "apoc_facility:gantry_steel_truss")
    for z in range(41, 48):
        w.set(70, 6, z, "apoc_facility:catwalk_railing", {"facing": "east"})
        w.set(72, 6, z, "apoc_facility:catwalk_railing", {"facing": "west"})
    _tunnel_container(w, 82, 0, 36, 86, 4, 45, "apoc_facility:shipping_container_blue", "z")
    _container(w, 82, 5, 36, 86, 8, 45, "apoc_facility:shipping_container_red")
    _container(w, 89, 0, 36, 97, 4, 40, "apoc_facility:shipping_container_yellow", "south")
    w.set(91, 1, 37, "apoc_facility:shipping_crate", {"facing": "south"}, loot_marks(base=22))
    w.set(95, 1, 37, "apoc_facility:ammo_crate", {"facing": "south"}, loot_marks(base=24))
    _barricade_ew(w, 75, 1, 45, "north")

    # West-central container canyons (X=49..70, Z=43..72)
    _tunnel_container(w, 51, 0, 43, 60, 4, 46, "apoc_facility:shipping_container_green", "x")
    _tunnel_container(w, 51, 0, 53, 55, 4, 61, "apoc_facility:shipping_container_red", "z")
    _container(w, 51, 5, 53, 55, 8, 61, "apoc_facility:shipping_container_blue")
    _container(w, 64, 0, 53, 68, 4, 61, "apoc_facility:shipping_container_yellow", "west")
    w.set(67, 1, 55, "apoc_facility:industrial_toolbox", {"facing": "west"}, loot_marks(base=22))
    w.set(67, 1, 59, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=24))
    _l_breach_container(w, 51, 0, 65, 60, 4, 69, "apoc_facility:shipping_container_blue", "west", "north")
    _container(w, 51, 5, 65, 60, 8, 69, "apoc_facility:shipping_container_green")
    _barricade_ns(w, 59, 1, 57, "east")
    w.set(49, 1, 61, "apoc_facility:ballistic_shield_wall", {"facing": "east"})

    # East-central container canyons & Mid-Yard Skybridge Ramp #2 (X=85..110, Z=43..73)
    _tunnel_container(w, 86, 0, 53, 90, 4, 61, "apoc_facility:shipping_container_green", "z")
    _container(w, 86, 5, 53, 90, 8, 61, "apoc_facility:shipping_container_yellow")
    _container(w, 93, 0, 53, 97, 4, 61, "apoc_facility:shipping_container_red")
    for step in range(4):
        sy, sz = 1 + step, 65 - step
        w.fill(94, 1, sz, 95, sy, sz, "apoc_facility:gantry_steel_truss")
        w.fill(94, sy, sz, 95, sy, sz, "apoc_facility:quay_concrete_stairs",
               {"facing": "north", "half": "bottom", "shape": "straight"})
        w.clear_air(94, sy + 1, sz, 95, sy + 3, sz)
    w.fill(94, 5, 53, 96, 5, 53, "apoc_facility:quay_concrete_stairs",
           {"facing": "north", "half": "bottom", "shape": "straight"})
    w.fill(94, 5, 51, 96, 5, 52, "apoc_facility:quay_concrete")
    w.fill(94, 1, 51, 94, 4, 51, "apoc_facility:gantry_steel_truss")
    w.fill(96, 1, 51, 96, 4, 51, "apoc_facility:gantry_steel_truss")
    _tunnel_container(w, 99, 0, 53, 108, 4, 57, "apoc_facility:shipping_container_blue", "x")
    _container(w, 99, 5, 53, 108, 8, 57, "apoc_facility:shipping_container_yellow")
    _container(w, 99, 0, 43, 108, 4, 46, "apoc_facility:shipping_container_green")
    _container(w, 84, 0, 68, 93, 4, 72, "apoc_facility:shipping_container_blue", "south")
    w.set(86, 1, 69, "apoc_facility:mechanical_parts_crate", {"facing": "south"}, loot_marks(base=22))
    w.set(91, 1, 69, "apoc_facility:first_aid_kit", {"facing": "south"}, loot_marks(base=22))

    # South seawall container canyons & fortified B1 south stairwell headhouse (X=34..121, Z=66..88)
    _container(w, 34, 0, 76, 38, 4, 85, "apoc_facility:shipping_container_yellow")
    _container(w, 34, 5, 76, 38, 8, 85, "apoc_facility:shipping_container_red")
    _tunnel_container(w, 49, 0, 81, 58, 4, 85, "apoc_facility:shipping_container_green", "x")
    _container(w, 49, 5, 81, 58, 8, 85, "apoc_facility:shipping_container_blue")
    _barricade_ns(w, 61, 1, 82, "west")
    _container(w, 63, 0, 70, 71, 4, 74, "apoc_facility:shipping_container_red", "north")
    w.set(67, 1, 73, "apoc_facility:contraband_case", {"facing": "north"}, loot_marks(base=26))
    _container(w, 63, 5, 70, 71, 8, 74, "apoc_facility:shipping_container_yellow")
    _tunnel_container(w, 74, 0, 65, 78, 4, 74, "apoc_facility:shipping_container_blue", "z")
    # Fortified B1 south stairwell headhouse (X=80..85, Z=80..88) keeping stair trench (82..83, -5..3, 82..87) intact
    w.fill(80, 1, 80, 85, 4, 88, "apoc_facility:weathered_concrete")
    w.fill(80, 4, 80, 85, 4, 88, "apoc_facility:quay_concrete")
    w.clear_air(81, 1, 81, 84, 3, 87)
    w.clear_air(82, 1, 80, 83, 3, 80)
    w.clear_air(81, 1, 88, 84, 3, 88)
    w.set(81, 3, 84, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    for x in range(80, 86):
        w.set(x, 5, 80, "apoc_facility:catwalk_railing", {"facing": "south"})
        w.set(x, 5, 88, "apoc_facility:catwalk_railing", {"facing": "north"})
    for z in range(81, 88):
        w.set(80, 5, z, "apoc_facility:catwalk_railing", {"facing": "east"})
        w.set(85, 5, z, "apoc_facility:catwalk_railing", {"facing": "west"})
    _l_breach_container(w, 91, 0, 79, 100, 4, 83, "apoc_facility:shipping_container_red", "west", "north")
    _container(w, 91, 5, 79, 100, 8, 83, "apoc_facility:shipping_container_green")
    _container(w, 112, 0, 66, 120, 4, 70, "apoc_facility:shipping_container_red")
    _container(w, 112, 5, 66, 120, 8, 70, "apoc_facility:shipping_container_blue")
    _container(w, 112, 0, 79, 120, 4, 83, "apoc_facility:shipping_container_green", "north")
    w.set(114, 1, 82, "apoc_facility:shipping_crate", {"facing": "north"}, loot_marks(base=22))
    w.set(118, 1, 82, "apoc_facility:export_supply_pallet", {"facing": "north"}, loot_marks(base=22))

    # ========================================================================
    # SECTOR 5: Freight Rail Spur, East High-Bay Bonded Warehouse & Reefer Terminal
    # ========================================================================
    # Rail spur bed + 2 flatbed railcars carrying corrugated containers (X=123..126, Z=34..84)
    for z in range(34, 85):
        w.set(123, 0, z, "minecraft:gravel")
        w.set(124, 0, z, "minecraft:cobblestone")
        w.set(125, 0, z, "minecraft:cobblestone")
        w.set(126, 0, z, "minecraft:gravel")
    for rz0 in (38, 66):
        w.fill(123, 1, rz0, 126, 1, rz0 + 11, "minecraft:gray_concrete")
        _container(w, 123, 2, rz0 + 1, 126, 5, rz0 + 10,
                   "apoc_facility:shipping_container_blue" if rz0 == 38 else "apoc_facility:shipping_container_red")

    # East High-Bay Bonded Warehouse (X=130..155, Z=34..62, tile 4,0,1)
    w.fill(130, 0, 34, 155, 0, 62, "apoc_facility:quay_concrete")
    w.fill(130, 1, 34, 155, 11, 62, "apoc_facility:weathered_concrete")
    w.clear_air(131, 1, 35, 154, 10, 61)
    w.clear_air(134, 0, 54, 135, 3, 59)  # B1 stair opening
    for tx in (136, 142, 148):
        w.fill(tx, 10, 35, tx, 10, 61, "apoc_facility:gantry_steel_truss")
    for lx in (137, 147):
        for lz in (48, 56):
            w.set(lx, 10, lz, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.clear_air(130, 1, 47, 130, 4, 51)
    w.clear_air(130, 6, 48, 130, 8, 50)  # Skybridge doorway onto 2F mezzanine!
    w.clear_air(142, 1, 62, 146, 4, 62)
    w.set(129, 5, 46, "apoc_facility:port_wayfinding_sign", {"facing": "west", "symbol": "cargo"})
    # 2F Broker Mezzanine (X=131..140, Z=47..52, Y=5, walk=6) + stair landing X=138..139, Z=53..55 (clear of B1 stair X=134..135)
    w.fill(131, 5, 47, 140, 5, 52, "apoc_facility:quay_concrete")
    w.fill(138, 5, 53, 139, 5, 55, "apoc_facility:quay_concrete")
    for step in range(5):
        sy, sz = 1 + step, 60 - step
        w.fill(138, 1, sz, 139, sy, sz, "apoc_facility:quay_concrete")
        w.fill(138, sy, sz, 139, sy, sz, "apoc_facility:quay_concrete_stairs",
               {"facing": "north", "half": "bottom", "shape": "straight"})
        if step < 4:
            w.clear_air(138, 5, sz, 139, 5, sz)
        w.clear_air(138, sy + 1, sz, 139, sy + 3, sz)
    w.set(132, 6, 51, "apoc_facility:customs_file_cabinet", {"facing": "north"}, loot_marks(base=24))
    # Bonded warehouse floor racks & cold-chain goods (8 unlocked)
    for z_pos in (42, 44, 52, 54):
        w.set(131, 1, z_pos, "apoc_facility:cargo_rack", {"facing": "east", "condition": "stocked"}, loot_marks(base=22))
        w.set(131, 2, z_pos, "apoc_facility:cargo_rack", {"facing": "east", "condition": "empty"})
    w.set(145, 1, 56, "apoc_facility:hardware_shelf", {"facing": "north", "condition": "stocked"}, loot_marks(base=24))
    w.set(147, 1, 56, "apoc_facility:electronics_shelf", {"facing": "north", "condition": "stocked"}, loot_marks(base=26))
    w.set(151, 1, 56, "apoc_facility:pallet_cargo", {"facing": "north"}, loot_marks(base=24))
    w.set(153, 1, 54, "apoc_facility:display_cooler", {"facing": "west", "state": "on"}, loot_marks(base=24))

    # Vault #3: Bonded Seizure Vault (industrial_customs, purple card, tile 4,0,1, 5 locked base=38..42)
    w.build_architectural_vault(141, -1, 35, 154, 6, 46)
    w.carve_security_glass_window(141, 2, 40, 142, 3, 43)
    w.place_door(141, 1, 38, "apoc_facility:blast_airlock_door", "west")
    w.clear_air(142, 1, 38, 142, 2, 38)
    w.place_reader(140, 2, 37, "west", ["apoc_facility:industrial_customs"])
    w.set(143, 2, 37, "apoc_facility:emergency_exit_button", {"facing": "east"})
    w.set(147, 4, 40, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(150, 1, 37, "apoc_facility:contraband_case", {"facing": "west"},
          loot_marks(base=40, lock="apoc_facility:industrial_customs"))
    w.set(150, 1, 39, "apoc_facility:contraband_case", {"facing": "west"},
          loot_marks(base=42, lock="apoc_facility:industrial_customs"))
    w.set(150, 1, 41, "apoc_facility:commercial_safe", {"facing": "west"},
          loot_marks(base=42, lock="apoc_facility:industrial_customs"))
    w.set(150, 1, 43, "apoc_facility:customs_file_cabinet", {"facing": "west"},
          loot_marks(base=38, lock="apoc_facility:industrial_customs"))
    w.set(145, 1, 43, "apoc_facility:export_supply_pallet", {"facing": "north"},
          loot_marks(base=38, lock="apoc_facility:industrial_customs"))

    # SE Cold-Chain Reefer Terminal (X=130..155, Z=66..86, tile 4,0,2)
    w.fill(130, 0, 66, 155, 0, 86, "apoc_facility:quay_concrete")
    _container(w, 134, 0, 68, 143, 4, 72, "minecraft:white_concrete", "south")
    w.set(136, 1, 70, "apoc_facility:medical_refrigerator", {"facing": "east"}, loot_marks(base=26))
    w.set(141, 1, 70, "apoc_facility:display_cooler", {"facing": "west", "state": "on"}, loot_marks(base=24))
    _container(w, 145, 0, 68, 154, 4, 72, "minecraft:white_concrete", "south")
    w.set(147, 1, 70, "apoc_facility:export_supply_pallet", {"facing": "east"}, loot_marks(base=24))
    w.set(152, 1, 70, "apoc_facility:shipping_crate", {"facing": "west"}, loot_marks(base=24))
    # Overhead steel service gantry spanning reefer units
    for gx in (134, 154):
        w.fill(gx, 1, 67, gx, 6, 67, "apoc_facility:gantry_steel_truss")
    w.fill(134, 6, 67, 154, 6, 67, "apoc_facility:gantry_steel_truss")

    # ========================================================================
    # SECTOR 6: West Pilot Boat Slip, Deep-Water Quay & 2 Complete STS Megacranes
    # ========================================================================
    # West Pilot Boat Slip concrete steps & floating timber dock extending to harbor entrance beacon (Z=98..136)
    w.fill(14, -7, 90, 23, 0, 97, "apoc_facility:quay_concrete")
    w.fill(14, 0, 98, 23, 0, 136, "apoc_facility:pier_timber_planks")
    w.fill(14, 1, 90, 23, 6, 136, "minecraft:air")
    for px in (14, 23):
        for pz in (100, 108, 116, 122, 128, 136):
            w.fill(px, -7, pz, px, -1, pz, "apoc_facility:pier_piling", {"axis": "y"})
    w.fill(14, 1, 136, 14, 3, 136, "apoc_facility:pier_piling", {"axis": "y"})
    w.set(14, 3, 137, "apoc_facility:port_warning_strobe", {"facing": "south", "state": "on"})
    w.set(22, 1, 134, "apoc_facility:mooring_bollard", {"facing": "south"})
    w.set(15, 1, 104, "apoc_facility:mooring_bollard", {"facing": "west"})
    w.set(15, 1, 116, "apoc_facility:mooring_bollard", {"facing": "west"})
    w.set(22, 1, 118, "apoc_facility:coiled_mooring_rope", {"facing": "east"})
    w.set(18, 1, 132, "apoc_facility:export_supply_pallet", {"facing": "north"}, loot_marks(base=22))
    # Two waterlogged harbor pilot fishing skiffs moored strictly at Z>=100 in tile (0,0,3)
    w.place_fishing_skiff_wreck(10, 0, 102, "north", waterlogged=True)
    w.place_fishing_skiff_wreck(10, 0, 114, "south", waterlogged=True)

    # Deep-Water Concrete Quay (X=26..157, Z=90..101, deck Y=1, walk=2)
    w.fill(26, -7, 90, 157, 1, 101, "apoc_facility:quay_concrete")
    w.fill(26, 2, 90, 157, 29, 101, "minecraft:air")
    for x in list(range(28, 35)) + list(range(60, 74)) + list(range(92, 100)) + list(range(134, 148)):
        w.set(x, 1, 89, "apoc_facility:quay_concrete_stairs", {"facing": "south", "half": "bottom", "shape": "straight"})
    for x in range(26, 158):
        w.set(x, 1, 101, "apoc_facility:quay_hazard_curb", {"facing": "south"})
    for bx in range(30, 156, 12):
        w.set(bx, 2, 101, "apoc_facility:mooring_bollard", {"facing": "south"})
        w.set(bx + 4, 1, 102, "apoc_facility:dock_rubber_fender", {"facing": "south"})
    w.place_forklift_wreck(82, 2, 95, "east")
    w.set(30, 2, 95, "apoc_facility:dock_cargo_winch", {"facing": "south"})
    w.set(126, 2, 95, "apoc_facility:fuel_pipe_manifold", {"facing": "south"})
    w.set(130, 2, 95, "apoc_facility:coiled_mooring_rope", {"facing": "west"})
    w.set(60, 2, 94, "apoc_facility:shipping_crate", {"facing": "south"}, loot_marks(base=22))
    w.set(122, 2, 94, "apoc_facility:industrial_toolbox", {"facing": "south"}, loot_marks(base=22))
    w.set(152, 2, 94, "apoc_facility:mechanical_parts_crate", {"facing": "west"}, loot_marks(base=24))

    # Quay apron tactical staging cover (Z=93..98, deck Y=1, walk=2)
    _tunnel_container(w, 70, 1, 94, 78, 5, 97, "apoc_facility:shipping_container_blue", "x")
    _barricade_ew(w, 89, 2, 95, "south")
    _container(w, 136, 1, 93, 145, 5, 97, "apoc_facility:shipping_container_yellow", "west")
    w.set(143, 2, 95, "apoc_facility:shipping_crate", {"facing": "west"}, loot_marks(base=22))
    _container(w, 136, 6, 93, 145, 9, 97, "apoc_facility:shipping_container_red")

    # ========================================================================
    # SECTOR 7: Moored 116-Block Ocean Container Freighter — CF 运输船 Arena (X=32..147, Z=107..143)
    # ========================================================================
    # Full matching Y=0 red waterline & keel Y=-5 (2 layers of pure water beneath keel!)
    w.fill(36, -5, 107, 143, -1, 143, "minecraft:gray_concrete")
    w.fill(36, 0, 107, 143, 0, 143, "minecraft:red_concrete")
    w.fill(32, 0, 112, 147, 0, 138, "minecraft:red_concrete")
    w.fill(36, 1, 107, 143, 1, 143, "minecraft:deepslate_bricks")
    w.fill(32, 1, 112, 147, 1, 138, "minecraft:gray_concrete")
    w.fill(32, 2, 107, 147, 18, 143, "minecraft:air")
    # Hollow below-deck Hold #1, Hold #2 & Aft Engine Room (X=46..124, Y=-4..0, walk=-3)
    w.clear_air(46, -3, 110, 124, 0, 140)
    w.fill(46, -4, 110, 124, -4, 140, "apoc_facility:quay_concrete")
    for bx in (73, 103):
        w.fill(bx, -3, 110, bx, 0, 140, "minecraft:gray_concrete")
        w.clear_air(bx, -3, 123, bx, -1, 127)
        # Port & starboard CF under-deck flank tunnel doorways
        w.clear_air(bx, -3, 113, bx, -1, 115)
        w.clear_air(bx, -3, 135, bx, -1, 137)
    # North & South underpass stairs (4-corner flank access between main deck & holds)
    for st_x in (60, 94):
        for step in range(5):
            sy, sz = 1 - step, 110 + step
            if sy > -4:
                w.fill(st_x, -4, sz, st_x + 1, sy - 1, sz, "apoc_facility:quay_concrete")
            w.clear_air(st_x, 1, sz, st_x + 1, 1, sz)
            w.clear_air(st_x, sy + 1, sz, st_x + 1, sy + 3, sz)
            w.fill(st_x, sy, sz, st_x + 1, sy, sz, "apoc_facility:quay_concrete_stairs",
                   {"facing": "north", "half": "bottom", "shape": "straight"})
    for st_x in (60, 106):
        for step in range(5):
            sy, sz = 1 - step, 140 - step
            if sy > -4:
                w.fill(st_x, -4, sz, st_x + 1, sy - 1, sz, "apoc_facility:quay_concrete")
            w.clear_air(st_x, 1, sz, st_x + 1, 1, sz)
            w.clear_air(st_x, sy + 1, sz, st_x + 1, sy + 3, sz)
            w.fill(st_x, sy, sz, st_x + 1, sy, sz, "apoc_facility:quay_concrete_stairs",
                   {"facing": "south", "half": "bottom", "shape": "straight"})
        w.clear_air(st_x, 2, 141, st_x + 1, 4, 141)
    for lx in (56, 68, 84, 96, 110, 118):
        w.set(lx, 0, 125, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(50, -3, 118, "apoc_facility:shipping_crate", {"facing": "east"}, loot_marks(base=28))
    w.set(50, -3, 120, "apoc_facility:export_supply_pallet", {"facing": "east"}, loot_marks(base=28))
    w.set(50, -3, 134, "apoc_facility:contraband_case", {"facing": "north"}, loot_marks(base=32))
    w.set(82, -3, 134, "apoc_facility:cargo_rack", {"facing": "north", "condition": "stocked"}, loot_marks(base=28))
    w.set(86, -3, 134, "apoc_facility:export_supply_pallet", {"facing": "north"}, loot_marks(base=28))
    w.set(114, -3, 116, "apoc_facility:field_generator", {"facing": "west", "state": "on"})
    w.set(118, -3, 116, "apoc_facility:fuel_pipe_manifold", {"facing": "west"})
    w.set(112, -3, 134, "apoc_facility:mechanical_parts_crate", {"facing": "north"}, loot_marks(base=28))
    w.set(116, -3, 134, "apoc_facility:marine_junction_cabinet", {"facing": "north"}, loot_marks(base=28))
    w.set(120, -3, 134, "apoc_facility:industrial_toolbox", {"facing": "north"}, loot_marks(base=28))

    # 3-block high arena side coamings (open at 2 wide gangways X=64..67 and X=116..119)
    for x in range(36, 144):
        if not (64 <= x <= 67 or 116 <= x <= 119):
            w.fill(x, 2, 107, x, 3, 107, "minecraft:gray_concrete")
            w.set(x, 4, 107, "apoc_facility:shipping_container_roof")
        w.fill(x, 2, 143, x, 3, 143, "minecraft:gray_concrete")
        w.set(x, 4, 143, "apoc_facility:shipping_container_roof")
    for gx0 in (64, 116):
        w.fill(gx0, 1, 101, gx0 + 3, 1, 107, "apoc_facility:pier_timber_planks")
        w.fill(gx0, 2, 101, gx0 + 3, 5, 107, "minecraft:air")

    # West Bow Team Base & Forecastle Sniper Overlook (X=32..56)
    w.fill(32, 2, 112, 43, 3, 138, "minecraft:gray_concrete")
    for z in range(113, 138):
        if z not in (116, 117, 125, 133, 134):
            w.set(43, 4, z, "apoc_facility:catwalk_railing", {"facing": "west"})
    for z in (116, 117, 125, 133, 134):
        w.set(45, 2, z, "apoc_facility:quay_concrete_stairs", {"facing": "west", "half": "bottom", "shape": "straight"})
        w.set(44, 2, z, "minecraft:gray_concrete")
        w.set(44, 3, z, "apoc_facility:quay_concrete_stairs", {"facing": "west", "half": "bottom", "shape": "straight"})
    w.set(36, 4, 125, "apoc_facility:dock_cargo_winch", {"facing": "east"})
    w.set(38, 4, 116, "apoc_facility:coiled_mooring_rope", {"facing": "south"})
    _container(w, 50, 1, 119, 54, 5, 131, "apoc_facility:shipping_container_blue", "west")
    w.set(52, 2, 122, "apoc_facility:ammo_crate", {"facing": "west"}, loot_marks(base=26))
    w.set(52, 2, 128, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=26))
    _container(w, 50, 6, 119, 54, 9, 131, "apoc_facility:shipping_container_yellow")
    _container(w, 49, 1, 109, 55, 5, 113, "apoc_facility:shipping_container_red")
    w.set(52, 2, 115, "apoc_facility:shipping_crate", {"facing": "east"}, loot_marks(base=24))
    _container(w, 50, 1, 136, 56, 5, 140, "apoc_facility:shipping_container_green")
    for step in range(4):
        sx, sy = 46 + step, 2 + step
        w.fill(sx, 2, 137, sx, sy, 138, "apoc_facility:gantry_steel_truss")
        w.fill(sx, sy, 137, sx, sy, 138, "apoc_facility:quay_concrete_stairs",
               {"facing": "east", "half": "bottom", "shape": "straight"})
        w.clear_air(sx, sy + 1, 137, sx, sy + 3, 138)
    for z in range(136, 141):
        w.set(56, 6, z, "apoc_facility:catwalk_railing", {"facing": "west"})

    # East Stern Team Base (X=118..129) — 2-tier spawn shield & 2F sniper balcony built after aft shell
    _container(w, 119, 1, 119, 123, 5, 131, "apoc_facility:shipping_container_red", "east")
    w.set(121, 2, 122, "apoc_facility:ammo_crate", {"facing": "east"}, loot_marks(base=26))
    w.set(121, 2, 128, "apoc_facility:contraband_case", {"facing": "east"}, loot_marks(base=30))
    _container(w, 119, 6, 119, 123, 9, 131, "apoc_facility:shipping_container_green")

    # CF 运输船 4-Quadrant Mid-Deck Container Arena (X=58..116, Z=108..142)
    w.set(68, 2, 112, "apoc_facility:export_supply_pallet", {"facing": "south"}, loot_marks(base=26))
    w.set(87, 2, 112, "apoc_facility:industrial_toolbox", {"facing": "south"}, loot_marks(base=26))
    # West-Mid pair
    _l_breach_container(w, 62, 1, 116, 70, 5, 120, "apoc_facility:shipping_container_red", "west", "south")
    _container(w, 62, 6, 116, 70, 9, 120, "apoc_facility:shipping_container_blue")
    _tunnel_container(w, 62, 1, 127, 70, 5, 131, "apoc_facility:shipping_container_yellow", "x")
    for step in range(4):
        sx, sy = 58 + step, 2 + step
        w.fill(sx, 2, 132, sx, sy, 133, "apoc_facility:gantry_steel_truss")
        w.fill(sx, sy, 132, sx, sy, 133, "apoc_facility:quay_concrete_stairs",
               {"facing": "east", "half": "bottom", "shape": "straight"})
        w.clear_air(sx, sy + 1, 132, sx, sy + 3, 133)
    w.fill(62, 5, 132, 64, 5, 133, "apoc_facility:quay_concrete")
    w.fill(64, 2, 133, 64, 4, 133, "apoc_facility:gantry_steel_truss")
    # North & South gunwale lane chicanes
    _tunnel_container(w, 76, 1, 109, 85, 5, 113, "apoc_facility:shipping_container_green", "x")
    _container(w, 100, 1, 109, 108, 5, 113, "apoc_facility:shipping_container_blue", "east")
    w.set(103, 2, 111, "apoc_facility:shipping_crate", {"facing": "east"}, loot_marks(base=26))
    _container(w, 65, 1, 136, 73, 5, 140, "apoc_facility:shipping_container_blue", "west")
    w.set(69, 2, 138, "apoc_facility:mechanical_parts_crate", {"facing": "west"}, loot_marks(base=26))
    _tunnel_container(w, 88, 1, 136, 97, 5, 140, "apoc_facility:shipping_container_red", "x")
    # Dead-center 4-quadrant CF angled crossfire complex (centered on 86,125)
    _container(w, 74, 1, 116, 80, 5, 120, "apoc_facility:shipping_container_yellow")
    _container(w, 74, 6, 116, 80, 9, 120, "apoc_facility:shipping_container_green")
    _container(w, 78, 1, 119, 84, 5, 123, "apoc_facility:shipping_container_yellow")
    _container(w, 78, 6, 119, 84, 9, 123, "apoc_facility:shipping_container_green")
    _container(w, 89, 1, 127, 95, 5, 131, "apoc_facility:shipping_container_blue")
    _container(w, 89, 6, 127, 95, 9, 131, "apoc_facility:shipping_container_red")
    _container(w, 93, 1, 130, 99, 5, 134, "apoc_facility:shipping_container_blue")
    _container(w, 93, 6, 130, 99, 9, 134, "apoc_facility:shipping_container_red")
    _tunnel_container(w, 75, 1, 125, 79, 5, 133, "apoc_facility:shipping_container_red", "z")
    w.fill(71, 5, 128, 74, 5, 130, "apoc_facility:pier_timber_planks")
    _tunnel_container(w, 94, 1, 117, 98, 5, 125, "apoc_facility:shipping_container_yellow", "z")
    w.fill(99, 5, 120, 102, 5, 122, "apoc_facility:pier_timber_planks")
    _barricade_ns(w, 85, 2, 121, "east")
    _barricade_ns(w, 88, 2, 129, "west")
    w.set(84, 2, 125, "apoc_facility:contraband_case", {"facing": "east"}, loot_marks(base=32))
    # East-Mid pair
    _tunnel_container(w, 103, 1, 119, 111, 5, 123, "apoc_facility:shipping_container_green", "x")
    for step in range(4):
        sx, sy = 115 - step, 2 + step
        w.fill(sx, 2, 117, sx, sy, 118, "apoc_facility:gantry_steel_truss")
        w.fill(sx, sy, 117, sx, sy, 118, "apoc_facility:quay_concrete_stairs",
               {"facing": "west", "half": "bottom", "shape": "straight"})
        w.clear_air(sx, sy + 1, 117, sx, sy + 3, 118)
    w.fill(109, 5, 117, 111, 5, 118, "apoc_facility:quay_concrete")
    w.fill(109, 2, 117, 109, 4, 117, "apoc_facility:gantry_steel_truss")
    _l_breach_container(w, 103, 1, 129, 111, 5, 133, "apoc_facility:shipping_container_yellow", "east", "north")
    _container(w, 103, 6, 129, 111, 9, 133, "apoc_facility:shipping_container_red")

    # 4-Deck Aft Crew Superstructure, Red/Black Funnel & Panoramic Bridge Wings (X=130..143, Z=110..140)
    w.fill(130, 2, 110, 143, 21, 140, "minecraft:white_concrete")
    w.clear_air(131, 2, 111, 142, 20, 139)
    for dy in (6, 11, 16):
        w.fill(131, dy, 111, 142, dy, 139, "minecraft:white_concrete")
    w.place_door(130, 2, 116, "apoc_facility:heavy_bulkhead_door", "west")
    # 3 Internal deck stairs (climbing north)
    for y_base, z_start, floor_y in ((2, 134, 6), (7, 126, 11), (12, 119, 16)):
        for step in range(5):
            sy, sz = y_base + step, z_start - step
            w.fill(140, y_base, sz, 141, sy, sz, "minecraft:gray_concrete")
            if step < 4:
                w.clear_air(140, floor_y, sz, 141, floor_y, sz)
            w.clear_air(140, sy + 1, sz, 141, sy + 3, sz)
    # Full-width wrap-around Bridge Wings & windows at Deck 4 (floor=16, walk=17)
    w.fill(130, 16, 108, 136, 16, 142, "minecraft:white_concrete")
    w.set(130, 17, 108, "apoc_facility:catwalk_railing", {"facing": "south"})
    w.set(130, 17, 142, "apoc_facility:catwalk_railing", {"facing": "north"})
    for z in range(113, 138):
        w.set(130, 18, z, "minecraft:glass_pane")
        w.set(130, 19, z, "minecraft:glass_pane")
    # Red/Black Ship Funnel rising on aft roof to Y=25 + radar mast to Y=29
    w.fill(135, 22, 128, 140, 24, 134, "minecraft:red_concrete")
    w.fill(135, 25, 128, 140, 25, 134, "minecraft:black_concrete")
    w.fill(137, 26, 131, 137, 29, 131, "minecraft:iron_bars")
    w.set(129, 21, 124, "apoc_facility:port_warning_strobe", {"facing": "west", "state": "on"})
    w.set(134, 22, 118, "apoc_facility:comms_antenna", {"facing": "west"})
    w.set(132, 17, 124, "apoc_facility:radio_station", {"facing": "east"})
    w.set(132, 17, 121, "apoc_facility:rugged_terminal", {"facing": "east"})
    # Aft deck lamps & unlocked crew containers (8)
    for ly in (5, 10, 15, 20):
        w.set(135, ly, 120, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    w.set(132, 2, 112, "apoc_facility:crew_locker", {"facing": "south"}, loot_marks(base=24))
    w.set(134, 2, 112, "apoc_facility:crew_locker", {"facing": "south"}, loot_marks(base=24))
    w.set(136, 2, 112, "apoc_facility:ration_box", {"facing": "south"}, loot_marks(base=22))
    w.set(132, 7, 113, "apoc_facility:customs_file_cabinet", {"facing": "east"}, loot_marks(base=28))
    w.set(132, 7, 115, "apoc_facility:contraband_case", {"facing": "east"}, loot_marks(base=30))
    w.set(132, 12, 113, "apoc_facility:medicine_cabinet", {"facing": "east"}, loot_marks(base=28))
    w.set(132, 12, 135, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=26))
    w.set(136, 17, 135, "apoc_facility:contraband_case", {"facing": "north"}, loot_marks(base=34))

    # East 2F Stern Sniper Balcony (X=127..129, Y=5, Z=120..137) + Aft 2F door at (130, 7, 124)
    w.fill(127, 5, 120, 129, 5, 137, "apoc_facility:quay_concrete")
    for pz in (120, 129, 137):
        w.fill(127, 2, pz, 127, 4, pz, "apoc_facility:gantry_steel_truss")
    for z in range(120, 135):
        w.set(127, 6, z, "apoc_facility:catwalk_railing", {"facing": "east"})
    for step in range(4):
        sy, sz = 2 + step, 141 - step
        w.fill(127, 2, sz, 128, sy, sz, "apoc_facility:gantry_steel_truss")
        w.fill(127, sy, sz, 128, sy, sz, "apoc_facility:quay_concrete_stairs",
               {"facing": "north", "half": "bottom", "shape": "straight"})
        w.clear_air(127, sy + 1, sz, 128, sy + 3, sz)
    w.set(129, 6, 124, "apoc_facility:quay_concrete_stairs",
          {"facing": "east", "half": "bottom", "shape": "straight"})
    w.clear_air(129, 7, 124, 130, 8, 124)

    # Place 2 Monumental Complete STS Megacranes AFTER Sector 7 air clear so seaward booms & loads stay intact
    _sts_gantry_crane(w, 36, 91, 100, 134, has_vault=True)
    _sts_gantry_crane(w, 100, 91, 100, 134, has_vault=False)

    unlocked, locked = w.audit(
        locked_seeds=[
            (10, 11, 40),   # Vault #1 industrial_ops (Customs 3F)
            (42, 16, 99),   # Vault #2 industrial_ops (Crane #1)
            (147, 1, 40),   # Vault #3 industrial_customs (Bonded Warehouse)
            (14, 16, 53),   # Vault #4 industrial_director (Customs 4F Control Tower)
        ],
        entrance_seed=(74, 1, 2),
        unlocked_targets=[
            (74, 1, 7),     # North customs plaza
            (18, 1, 20),    # Maintenance garage
            (7, 10, 6),     # NW watchtower sniper deck
            (151, 10, 6),   # NE watchtower sniper deck
            (52, 1, 22),    # Weigh-station office
            (112, 1, 18),   # East gatehouse barracks
            (16, 1, 46),    # Customs 1F hall
            (12, 6, 46),    # Customs 2F dispatch
            (12, 6, 54),    # Customs 2F infirmary
            (18, 11, 50),   # Customs 3F terrace
            (19, 16, 44),   # Outside 4F Master Control Vault
            (16, 1, 76),    # X-Ray annex 1F
            (58, -5, 45),   # B1 electrical substation
            (106, -5, 45),  # B1 smuggler stash
            (82, -5, 68),   # B1 utility tunnel
            (42, 1, 38),    # Walk-in container #1
            (42, 6, 54),    # Upper 2nd-tier walk-in container
            (115, 6, 54),   # East upper walk-in container
            (140, 1, 50),   # Bonded warehouse aisle
            (134, 6, 49),   # Bonded warehouse 2F mezzanine
            (139, 1, 70),   # SE reefer #1
            (149, 1, 70),   # SE reefer #2
            (18, 1, 110),   # West pilot boat floating dock
            (48, 16, 99),   # Outside Crane #1 Vault reader
            (110, 16, 96),  # Crane #2 open cab
            (56, 2, 95),    # Quay west
            (72, 2, 112),   # Freighter main deck
            (60, -3, 125),  # Forward cargo hold #1
            (84, -3, 125),  # Midship cargo hold #2
            (112, -3, 125), # Engine room
            (134, 2, 124),  # Aft deck 1
            (134, 7, 124),  # Aft deck 2
            (134, 12, 124), # Aft deck 3
            (134, 17, 124), # Aft deck 4 bridge
            (71, 6, 43),    # Mid-yard container-top bridge to 2F Skybridge
            (86, 2, 125),   # CF Transport Ship Central diagonal crossfire plaza
            (73, 6, 129),   # CF Transport Ship container-top plank bridge
            (128, 6, 126),  # CF Transport Ship East 2F sniper balcony
        ],
    )
    print(f"container_port audited: unlocked={unlocked}, locked={locked}")
    assert locked == 18, f"Expected 18 locked containers (4+3+5+6), got {locked}"

    meta = export_jigsaw_tiles(
        w,
        active_tiles=ACTIVE_TILES,
        root_tile=(2, 0, 2),
        tile_bounds_fn=lambda tx, ty, tz: (tx * 32, -7, tz * 32, 32, 38, 32),
        tile_of_fn=lambda x, y, z: (x // 32, 0, z // 32),
        anchor_name="port_anchor",
        anchor_local_pos=(16, 7, 16),
        start_ground_level=7,
        struct_dir=STRUCT_DIR,
        pool_dir=POOL_DIR,
        processor_dir=PROC_DIR,
        pool_prefix="apoc_facility:container_port",
        processor_prefix="apoc_facility:container_port",
        spawn_markers=SPAWN_MARKERS,
        surgery_beds=SURGERY_BEDS,
        ruin_breaches=0,
        include_ruined=False,
    )
    print(f"container_port exported {len(meta)} Jigsaw tiles (unlocked={unlocked}, locked={locked})")
    return w


if __name__ == "__main__":
    build_container_port()
