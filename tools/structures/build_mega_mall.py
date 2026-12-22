"""Generate intact woodland and desert variants of the 160x32x128 20-piece Jigsaw Mega Mall (mega_mall, T4).

Its template pools come intact and ruined (ruined/, a light apoc_facility:ruin with no breaches); the structure's
pool_aliases pick one or the other for the whole mall.

Layout (X=0..159, Y=-7..24, Z=0..127 -> 5x4 grid of 32x32x32 tiles, root_tile=(2, 0, 2), anchor at (80, 0, 80)):
  - Exterior & South Forecourt (Z=105..127):
      Asphalt parking lot, yellow lane bays, 2 cart corrals, bus shelter, 2 high-mast lamps,
      entrance airlock vestibule, 2 sedans, 1 box truck, 1 ambulance, field generator pad.
  - B1 Underground Parking Garage (Y=-7..-1, walk=-5):
      3 color-coded sectors separated by concrete shear walls (X=50, X=120) with drive portals & heavy fire doors,
      parking lane grid, 2x1 banded pillars, ceiling cable trays/vent ducts, Security CCTV Booth, Pump Room,
      Wire-Mesh Freight Cage, Cold-Chain Staging Room, East Switchgear Room, Maintenance Workshop,
      3 sedans + 1 box truck + 1 ambulance, 4 stairs to 1F, plus Vault #1 (Red Card) & Vault #2 (Storeroom Key).
  - 1F Three Partitioned Hypermarkets & Two-Row Individual Shop Arcade (Y=0..7, walk=1):
      * Central Mall Galleria (X=50..109, Z=42..102): 8 enclosed glass-front individual shops (Apparel, Outdoor,
        Jewelry/Safe, Bookstore Cafe, Convenience Mini-Mart, Texho Telecom, Bank Branch, Mantis Clinic) with backrooms,
        Concierge pillar & North Espresso Kiosk breaking sightlines, and Vault #3 (KIBA Arms, Blue Card).
      * West Anchor (IDEA, X=8..49, Z=42..102): South Checkout Hall, 5-room winding Showroom Maze, enclosed
        Loading Dock + Supervisor Office, double-height High-Bay Self-Serve Warehouse (4-high racks), Vault #4 (Armory Key).
      * North Anchor (Goshan, X=8..151, Z=8..41): Partitioned Fresh/Butcher/Walk-in Cold Storage wing,
        double-height Central Grocery Canyon (truss hall, multi-tier gondolas, cross-aisle, central service booth),
        East Bulk Warehouse (4-high pallet racks) + Supervisor Office & Staff Breakroom.
      * East Anchor (OLI, X=110..151, Z=42..102): South Checkout + Tool Rental Shop, double-height Hardware Hall
        with central Computer Cubicle Island, 3-to-4-high tool/lumber racks, Hazmat Mesh Cage, North Logistics Offices.
  - 2F Upper Shop Arcade, Food Court, Overlooks & Admin Suite (Y=8..15, walk=9):
      * 8 walled 2F Central Mall shops (Bakery/Cafe, Fashion, OTC Pharmacy -> Vault #5 Yellow Card + surgery_bed,
        Cyber Gaming Cafe, Techlight Electronics, Rasmussen Appliances, Precision Tools, Optics/Radio) + Central Bridge Kiosk.
      * South Food Court (3 kitchen stalls + dining area), North Goshan Overlook + 2 Diner kitchens + Roof Stair,
        IDEA 2F Restaurant + NW Admin/CCTV/Restroom suite, OLI 2F IT Server Room/Executive Offices + Logi Mezzanine.
  - Roof Deck (Y=16..24, walk=17): Parapets, 5 tinted-glass atrium skylights, HVAC chiller banks, comms antenna, searchlights.
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, export_jigsaw_tiles  # noqa: E402
from nbt_writer import FULL_CUBE_BLOCKS, INDESTRUCTIBLE_BLOCKS, OPP, THEMES, loot_marks  # noqa: E402

STRUCT_BASE = Path(__file__).resolve().parents[2] / "apoc-facility/src/main/resources/data/apoc_facility/structure/mega_mall"
POOL_BASE = Path(__file__).resolve().parents[2] / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/mega_mall"
PROCESSOR_BASE = Path(__file__).resolve().parents[2] / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/mega_mall"

ACTIVE_TILES = [(tx, 0, tz) for tz in range(4) for tx in range(5)]

# The 20 places the infected are, tucked into rooms, aisles and shops across B1/1F/2F.
INFECTED_AT = [
    # B1 Underground Garage (walk -5)
    (28, -5, 80), (62, -5, 68), (82, -5, 62), (132, -5, 76), (36, -5, 24),
    # 1F West IDEA, North Goshan, East OLI, Central Shops & Forecourt (walk 1)
    (18, 1, 72), (40, 1, 52), (56, 1, 96),
    (22, 1, 28), (64, 1, 20), (96, 1, 20), (128, 1, 20),
    (124, 1, 72), (136, 1, 48),
    (102, 1, 78), (56, 1, 51), (60, 1, 114),
    # 2F Upper Shops, Food Court & Admin (walk 9)
    (76, 9, 95), (101, 9, 66), (22, 9, 24),
]

# Who holds the mall (lead, 2026-12-17): each epoch afresh, as the map is made new, the infected or the bandits, even odds
# (raid's occupation apoc_facility:mega_mall). The infected's markers bring the region's infected, as before; beside each
# of them is a bandits' one, one bandit and half the time another. The boss 绮良 is there whenever the bandits are: in the
# 1F galleria at the middle, as soon as someone on a sortie comes within 96 blocks; one at a time, as one still about
# counts. Within 3 blocks of her marker, each way: open floor all round, and too little up or down to reach B1 or a kiosk's
# roof, for her home is about where she comes.
MALL = "apoc_facility:mega_mall"
BOSS_AT = (80, 1, 54)
BOSS = {"pool": "apoc_mobs:bosses/kirara", "count": 1, "radius": 3, "reach": 96, "occupation": MALL, "side": "bandits"}
BANDITS = {"pool": "apoc_mobs:bandits/mall", "count": [1, 2], "occupation": MALL, "side": "bandits"}
INFECTED = {"occupation": MALL, "side": "infected"}
# Where its nest may sit while the infected hold it, one of these at a time or none, even odds (apoc_facility:mega_mall_nest).
NEST_MARKERS = [
    (31, 1, 64, {"when": {MALL: "infected", "apoc_facility:mega_mall_nest": "west"}}),  # 1F West IDEA
    (116, 1, 10, {"when": {MALL: "infected", "apoc_facility:mega_mall_nest": "north"}}),  # 1F East, north side
    (149, 9, 83, {"when": {MALL: "infected", "apoc_facility:mega_mall_nest": "upstairs"}}),  # 2F East
    (70, -5, 10, {"when": {MALL: "infected", "apoc_facility:mega_mall_nest": "garage"}}),  # B1 garage, north end
]
BESIDE = [(1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, 1), (1, -1), (-1, -1), (2, 0), (-2, 0), (0, 2), (0, -2)]


def _open_floor(world, x: int, y: int, z: int) -> bool:
    """Whether a marker may stand at (x, y, z): air with air over it, on a whole block that can be broken."""
    return (world.get(x, y, z)[0] == "minecraft:air" and world.get(x, y + 1, z)[0] == "minecraft:air"
            and world.get(x, y - 1, z)[0] in FULL_CUBE_BLOCKS and world.get(x, y - 1, z)[0] not in INDESTRUCTIBLE_BLOCKS)


def spawn_markers(world) -> list:
    """The mall's markers: the infected's, a bandits' beside each (the nearest open floor), and the boss's."""
    taken = set(INFECTED_AT) | {BOSS_AT}
    bandits = []
    for x, y, z in INFECTED_AT:
        spot = next((x + dx, y, z + dz) for dx, dz in BESIDE if (x + dx, y, z + dz) not in taken and _open_floor(world, x + dx, y, z + dz))
        taken.add(spot)
        bandits.append((*spot, BANDITS))
    return [(x, y, z, INFECTED) for x, y, z in INFECTED_AT] + bandits + [(*BOSS_AT, BOSS)]

# Vault #5 2F Pharmacy medical surgery bed swapped to apoc_medical:surgery_bed
SURGERY_BEDS = [
    (44, 9, 72, "west", "apoc_medical:surgery_bed"),
]


def _tile_bounds(tx: int, ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    return tx * 32, -7, tz * 32, 32, 32, 32


def _tile_of(x: int, _y: int, z: int) -> tuple[int, int, int]:
    return x // 32, 0, z // 32


def _stair_z(w: VoxelWorld, x0: int, x1: int, z_start: int, y_start: int, steps: int,
             climb_dir: str, stair_block: str, under_block: str, head_ceil: int) -> None:
    """Build a multi-wide straight staircase along Z climbing +1 Y per step toward climb_dir."""
    dz = -1 if climb_dir == "north" else 1
    for s in range(steps):
        sz = z_start + s * dz
        sy = y_start + s
        w.clear_air(x0, sy, sz, x1, head_ceil, sz)
        w.fill(x0, y_start - 1, sz, x1, max(y_start - 1, sy - 1), sz, under_block)
        for sx in range(x0, x1 + 1):
            w.set(sx, sy, sz, stair_block, {"facing": climb_dir, "half": "bottom", "shape": "straight"})


def _place_mast(w: VoxelWorld, x: int, y: int, z: int, poles: int, facing: str) -> None:
    for k in range(poles):
        w.set(x, y + k, z, "apoc_facility:mast_pole", {"facing": facing, "foot": "true" if k == 0 else "false"})
    w.set(x, y + poles, z, "apoc_facility:mast_head", {"facing": facing, "state": "on"})


def _shelf_row_z(
    w: VoxelWorld, x: int, z0: int, z1: int, y_base: int, height: int,
    facing: str, shelf_block: str, stocked_zs: set[int], loot_base: int,
) -> None:
    """Build a multi-tier retail gondola along Z with structural empty tiers and stocked eye/hand-level loot cells."""
    for z in range(z0, z1 + 1):
        for dy in range(height):
            if dy == 0 and z in stocked_zs:
                w.set(x, y_base + dy, z, shelf_block, {"facing": facing, "condition": "stocked"}, loot_marks(base=loot_base))
            else:
                w.set(x, y_base + dy, z, shelf_block, {"facing": facing, "condition": "empty"})


def _shelf_row_x(
    w: VoxelWorld, x0: int, x1: int, z: int, y_base: int, height: int,
    facing: str, shelf_block: str, stocked_xs: set[int], loot_base: int,
) -> None:
    """Build a multi-tier retail gondola along X with structural empty tiers and stocked eye/hand-level loot cells."""
    for x in range(x0, x1 + 1):
        for dy in range(height):
            if dy == 0 and x in stocked_xs:
                w.set(x, y_base + dy, z, shelf_block, {"facing": facing, "condition": "stocked"}, loot_marks(base=loot_base))
            else:
                w.set(x, y_base + dy, z, shelf_block, {"facing": facing, "condition": "empty"})


def _build_shop_shell(
    w: VoxelWorld,
    x0: int, x1: int, z0: int, z1: int,
    y_walk: int, y_ceil: int,
    front_side: str,
    door_span: tuple[int, int],
    brand_block: str,
    wall_block: str = "apoc_facility:mall_cladding_ivory",
    skip_west: bool = False,
    sign_block: str | None = None,
    sign_symbol: str | None = None,
) -> None:
    """Construct an enclosed single mall shop with party walls, glazed storefront, EAS doorway, and signage."""
    # Back, north, and south solid walls
    if front_side != "west" and not skip_west:
        w.fill(x0, y_walk, z0, x0, y_ceil, z1, wall_block)
    if front_side != "east":
        w.fill(x1, y_walk, z0, x1, y_ceil, z1, wall_block)
    if front_side != "north":
        w.fill(x0, y_walk, z0, x1, y_ceil, z0, wall_block)
    if front_side != "south":
        w.fill(x0, y_walk, z1, x1, y_ceil, z1, wall_block)

    # Glazed storefront on front_side with solid corner piers, brand lintel, and open 3-wide portal
    fx = x1 if front_side == "east" else x0
    d0, d1 = door_span
    for z in range(z0, z1 + 1):
        w.set(fx, y_walk, z, wall_block)
        w.fill(fx, y_walk + 4, z, fx, y_ceil, z, brand_block)
        if z in (z0, z1):
            w.fill(fx, y_walk, z, fx, y_ceil, z, wall_block)
        elif d0 <= z <= d1:
            w.clear_air(fx, y_walk, z, fx, y_walk + 3, z)
        else:
            w.fill(fx, y_walk + 1, z, fx, y_walk + 3, z, "apoc_facility:mall_storefront_glass")
    # EAS gates flanking portal inside shop
    in_dx = -1 if front_side == "east" else 1
    w.set(fx + in_dx, y_walk, d0, "apoc_facility:security_eas_gate", {"facing": front_side})
    w.set(fx + in_dx, y_walk, d1, "apoc_facility:security_eas_gate", {"facing": front_side})

    # Outward-facing brand sign mounted on the solid lintel
    out_dx = 1 if front_side == "east" else -1
    mid_z = (d0 + d1) // 2
    if sign_block == "neon":
        w.set(fx + out_dx, y_walk + 4, mid_z, "apoc_facility:mall_neon_sign", {"facing": front_side, "state": "on"})
    elif sign_block == "wayfinding" and sign_symbol:
        w.set(fx + out_dx, y_walk + 4, mid_z, "apoc_facility:mall_wayfinding_sign", {"facing": front_side, "symbol": sign_symbol})

    # Interior shop lighting
    cx = (x0 + x1) // 2
    w.set(cx, y_ceil, mid_z, "apoc_facility:mall_ceiling_light", {"facing": "south", "state": "on"})


def _build_b1(w: VoxelWorld) -> None:
    """Build B1 underground parking garage partitioned into 3 color sectors, utility rooms, cages, and vaults."""
    w.fill(6, -7, 6, 153, 0, 104, "apoc_facility:weathered_concrete")
    w.fill(8, -6, 8, 151, -6, 102, "apoc_facility:asphalt_road")
    w.clear_air(8, -5, 8, 151, -1, 102)
    w.fill(8, -1, 8, 151, 0, 102, "apoc_facility:weathered_concrete")

    # Driving lanes & yellow markings (avoiding tile seams X=31/32,63/64,95/96,127/128, Z=31/32,63/64,95/96)
    for lx in range(14, 148):
        if lx not in (50, 120):
            w.set(lx, -6, 56, "apoc_facility:asphalt_yellow_line", {"facing": "east"})
            w.set(lx, -6, 86, "apoc_facility:asphalt_yellow_line", {"facing": "east"})
    for lz in range(12, 98):
        w.set(36, -6, lz, "apoc_facility:asphalt_yellow_line", {"facing": "north"})
        w.set(92, -6, lz, "apoc_facility:asphalt_yellow_line", {"facing": "north"})

    # B1 Concrete Sector Walls at X=50 (Blue<->Center) and X=120 (Center<->Green), pierced by vehicle portals & fire doors
    for sx, band in ((50, "apoc_facility:mall_cladding_blue"), (120, "apoc_facility:mall_cladding_green")):
        w.fill(sx, -5, 8, sx, -1, 102, "apoc_facility:weathered_concrete")
        w.fill(sx, -3, 8, sx, -3, 102, band)
        for pz0, pz1 in ((24, 29), (54, 59), (84, 89)):
            w.clear_air(sx, -5, pz0, sx, -2, pz1)
        w.clear_air(sx, -5, 68, sx, -4, 68)
        w.place_door(sx, -5, 68, "apoc_facility:heavy_bunker_door", "east", hinge="left")

    # Thick 2x1 color-banded structural pillars + parking wayfinding signs + overhead cable trays & ducts
    pillar_zones = [
        ((24, 38), (34, 68), "apoc_facility:mall_cladding_blue"),
        ((60, 74, 90, 102), (34, 66, 92), "apoc_facility:mall_cladding_red"),
        ((130, 142), (34, 68, 92), "apoc_facility:mall_cladding_green"),
    ]
    for xs, zs, band in pillar_zones:
        for px in xs:
            for pz in zs:
                w.fill(px, -5, pz, px + 1, -1, pz, "apoc_facility:parking_bumper_column")
                w.fill(px, -3, pz, px + 1, -3, pz, band)
    w.set(60, -3, 65, "apoc_facility:mall_wayfinding_sign", {"facing": "north", "symbol": "parking"})
    w.set(130, -3, 67, "apoc_facility:mall_wayfinding_sign", {"facing": "north", "symbol": "parking"})

    for x in range(12, 149):
        if x % 16 == 0:
            w.fill(x, -1, 12, x, -1, 98, "apoc_facility:vent_duct", {"facing": "north"})
        elif x % 8 == 0:
            w.fill(x, -2, 12, x, -2, 98, "apoc_facility:bunker_cable_tray", {"facing": "north"})

    # 1) B1 Security & CCTV Booth (X=58..64, Z=82..90)
    w.fill(58, -5, 82, 64, -2, 90, "apoc_facility:weathered_concrete")
    w.clear_air(59, -5, 83, 63, -2, 89)
    w.fill(64, -4, 84, 64, -3, 88, "apoc_facility:mall_storefront_glass")
    w.clear_air(61, -5, 82, 61, -4, 82)
    w.place_door(61, -5, 82, "apoc_facility:heavy_bunker_door", "north", hinge="left")
    w.set(60, -5, 88, "apoc_facility:rugged_terminal", {"facing": "north", "state": "on"})
    w.set(62, -5, 88, "apoc_facility:radio_station", {"facing": "north", "state": "on"})
    w.place_tall_locker(59, -5, 85, "east", loot_marks(base=16))
    w.set(63, -5, 84, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=16))

    # 2) B1 West Mechanical Pump & Pipe Room (X=10..22, Z=84..98)
    w.fill(10, -5, 84, 22, -2, 98, "apoc_facility:bunker_dado_concrete")
    w.fill(10, -3, 84, 22, -2, 98, "apoc_facility:weathered_concrete")
    w.clear_air(11, -5, 85, 21, -2, 97)
    w.clear_air(22, -5, 91, 22, -4, 91)
    w.place_door(22, -5, 91, "apoc_facility:heavy_bunker_door", "east", hinge="left")
    w.set(14, -4, 85, "apoc_facility:soviet_gauge_panel", {"facing": "south", "state": "on"})
    w.set(16, -4, 85, "apoc_facility:bunker_wall_pipes", {"facing": "south"})
    w.set(18, -4, 85, "apoc_facility:bunker_wall_pipes", {"facing": "south"})
    w.set(12, -5, 96, "apoc_facility:hepa_air_scrubber", {"facing": "north", "state": "on"})
    w.set(14, -5, 96, "apoc_facility:oil_drum", {"facing": "north"})
    _shelf_row_z(w, 12, 88, 93, -5, 2, "east", "apoc_facility:industrial_shelf", {89, 92}, 15)

    # 3) B1 West Wire-Mesh Freight Cage (X=10..22, Z=46..58)
    w.fill(10, -5, 46, 22, -2, 58, "apoc_facility:wire_mesh_fence")
    w.clear_air(11, -5, 47, 21, -2, 57)
    w.clear_air(22, -5, 51, 22, -4, 53)
    w.set(12, -5, 48, "apoc_facility:pallet_cargo", {"facing": "east"}, loot_marks(base=16))
    w.set(12, -5, 52, "apoc_facility:pallet_cargo", {"facing": "east"}, loot_marks(base=16))
    w.set(14, -5, 50, "apoc_facility:pallet_jack", {"facing": "west"})
    _shelf_row_x(w, 13, 19, 56, -5, 2, "north", "apoc_facility:industrial_shelf", {14, 18}, 16)

    # 4) B1 North Cold-Chain Staging Room (X=56..68, Z=10..20)
    w.fill(56, -5, 10, 68, -2, 20, "apoc_facility:clinical_tile")
    w.clear_air(57, -5, 11, 67, -2, 19)
    w.clear_air(62, -5, 20, 62, -4, 20)
    w.place_door(62, -5, 20, "apoc_facility:hospital_swing_door", "south", hinge="left")
    w.set(58, -5, 12, "apoc_facility:chest_freezer", {"facing": "south"}, loot_marks(base=16))
    w.set(60, -5, 12, "apoc_facility:chest_freezer", {"facing": "south"}, loot_marks(base=16))
    w.set(65, -5, 12, "apoc_facility:pallet_cargo", {"facing": "west"}, loot_marks(base=16))
    w.set(65, -5, 16, "apoc_facility:pallet_cargo", {"facing": "west"}, loot_marks(base=16))

    # 5) B1 East Switchgear & Maintenance Rooms (X=138..150, Z=46..60 & Z=14..28)
    w.fill(138, -5, 46, 150, -2, 60, "apoc_facility:weathered_concrete")
    w.clear_air(139, -5, 47, 149, -2, 59)
    w.clear_air(138, -5, 53, 138, -4, 53)
    w.place_door(138, -5, 53, "apoc_facility:heavy_bunker_door", "west", hinge="left")
    w.set(149, -4, 49, "apoc_facility:electric_breaker", {"facing": "west", "state": "on"})
    w.set(149, -4, 52, "apoc_facility:electric_breaker", {"facing": "west", "state": "on"})
    w.set(148, -5, 57, "apoc_facility:server_rack", {"facing": "west", "state": "on"})
    w.set(142, -5, 48, "apoc_facility:transit_case", {"facing": "south"}, loot_marks(base=18))

    w.fill(138, -5, 14, 150, -2, 28, "apoc_facility:wire_mesh_fence")
    w.clear_air(139, -5, 15, 149, -2, 27)
    w.clear_air(138, -5, 20, 138, -4, 22)
    w.set(148, -5, 17, "apoc_facility:gun_workbench", {"facing": "west"})
    w.set(148, -5, 23, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=18))
    _shelf_row_x(w, 141, 146, 26, -5, 2, "north", "apoc_facility:hardware_shelf", {142, 145}, 16)

    # Jersey chicanes along main drive lanes
    for jx in (54, 96, 126):
        w.set(jx, -5, 70, "apoc_facility:jersey_barrier", {"facing": "north"})

    for lx in range(16, 148, 14):
        for lz in range(14, 98, 14):
            if w.get(lx, -1, lz)[0] == "apoc_facility:weathered_concrete" and w.get(lx, -2, lz)[0] == "minecraft:air":
                w.set(lx, -1, lz, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})


def _build_central_mall_1f(w: VoxelWorld) -> None:
    """Build 1F Central Mall Galleria (X=50..109, Z=42..102) with 8 individual enclosed shops & central kiosks."""
    # North Goshan facade wall at Z=42..43, West corridor entrance framing & East framing
    w.fill(50, 1, 42, 109, 6, 42, "apoc_facility:mall_cladding_red")
    for px0, px1 in ((54, 57), (76, 83), (102, 105)):
        w.clear_air(px0, 1, 42, px1, 5, 42)
    w.set(78, 6, 43, "apoc_facility:mall_wayfinding_sign", {"facing": "south", "symbol": "anchor_red"})

    # --- West Shop Row (X=50..62), opening East into West Promenade (X=63..72) ---
    # 1W: Apparel & Streetwear (Z=89..101)
    _build_shop_shell(w, 50, 62, 89, 101, 1, 6, "east", (94, 96),
                      "apoc_facility:mall_cladding_blue", sign_block="neon")
    w.fill(54, 1, 90, 54, 5, 100, "apoc_facility:mall_cladding_ivory")
    w.clear_air(54, 1, 94, 54, 2, 95)
    w.place_door(54, 1, 94, "apoc_facility:hospital_swing_door", "east", hinge="left")
    w.set(57, 1, 91, "apoc_facility:clothing_rack", {"facing": "south"})
    w.set(59, 1, 91, "apoc_facility:clothing_rack", {"facing": "south"})
    w.set(57, 1, 98, "apoc_facility:clothing_rack", {"facing": "north"})
    w.set(59, 1, 98, "apoc_facility:display_showcase", {"facing": "north"})
    w.set(56, 1, 95, "apoc_facility:cash_register_counter", {"facing": "east"}, loot_marks(base=18))
    w.set(55, 1, 99, "apoc_facility:ward_curtain", {"facing": "north"})
    w.set(55, 2, 99, "apoc_facility:ward_curtain", {"facing": "north"})
    w.place_tall_locker(51, 1, 99, "east", loot_marks(base=18))
    _shelf_row_z(w, 51, 91, 96, 1, 2, "east", "apoc_facility:supermarket_shelf", {92, 95}, 16)

    # Connector Passage #1 into IDEA (X=50..62, Z=85..88)
    w.clear_air(50, 1, 85, 62, 5, 88)
    w.fill(50, 6, 85, 62, 6, 88, "apoc_facility:mall_cladding_blue")
    w.set(63, 6, 86, "apoc_facility:mall_wayfinding_sign", {"facing": "east", "symbol": "anchor_blue"})

    # 2W: Outdoor & Sporting Goods (Z=73..84)
    _build_shop_shell(w, 50, 62, 73, 84, 1, 6, "east", (77, 79),
                      "apoc_facility:mall_cladding_green")
    w.fill(54, 1, 74, 54, 5, 83, "apoc_facility:mall_cladding_ivory")
    w.clear_air(54, 1, 78, 54, 2, 79)
    w.place_door(54, 1, 78, "apoc_facility:hospital_swing_door", "east", hinge="left")
    w.set(58, 1, 75, "apoc_facility:sleeping_bag", {"facing": "south"})
    w.set(60, 1, 75, "apoc_facility:sleeping_bag", {"facing": "south"})
    w.set(58, 1, 82, "apoc_facility:clothing_rack", {"facing": "north"})
    w.set(56, 1, 81, "apoc_facility:cash_register_counter", {"facing": "east"}, loot_marks(base=18))
    w.set(60, 1, 82, "apoc_facility:water_jerrycan", {"facing": "north"})
    w.set(51, 1, 75, "apoc_facility:ration_box", {"facing": "east"}, loot_marks(base=18))
    w.set(51, 1, 77, "apoc_facility:equipment_crate", {"facing": "east"}, loot_marks(base=20))
    w.set(51, 1, 81, "apoc_facility:transit_case", {"facing": "east"}, loot_marks(base=20))

    # 3W: Jewelry, Watches & Optics (Z=62..72)
    _build_shop_shell(w, 50, 62, 62, 72, 1, 6, "east", (66, 68),
                      "apoc_facility:mall_cladding_yellow")
    w.fill(54, 1, 63, 54, 5, 71, "apoc_facility:mall_cladding_ivory")
    w.clear_air(54, 1, 67, 54, 2, 67)
    w.place_door(54, 1, 67, "apoc_facility:hospital_swing_door", "east", hinge="left")
    for dz in (64, 65, 69, 70):
        w.set(58, 1, dz, "apoc_facility:display_showcase", {"facing": "east"})
    w.set(56, 1, 64, "apoc_facility:cash_register_counter", {"facing": "east"}, loot_marks(base=20))
    w.set(51, 1, 64, "apoc_facility:commercial_safe", {"facing": "east"}, loot_marks(base=24))
    w.set(51, 1, 70, "apoc_facility:medical_file_cabinet", {"facing": "east"}, loot_marks(base=18))

    # Connector Passage #2 into IDEA (X=50..62, Z=58..61)
    w.clear_air(50, 1, 58, 62, 5, 61)
    w.fill(50, 6, 58, 62, 6, 61, "apoc_facility:mall_cladding_blue")

    # 4W: Bookstore & Reading Cafe (Z=43..57)
    _build_shop_shell(w, 50, 62, 43, 57, 1, 6, "east", (49, 51),
                      "apoc_facility:mall_cladding_yellow")
    _shelf_row_x(w, 52, 57, 45, 1, 2, "south", "apoc_facility:supermarket_shelf", {53, 56}, 15)
    _shelf_row_x(w, 52, 57, 49, 1, 2, "north", "apoc_facility:supermarket_shelf", {54}, 15)
    _shelf_row_x(w, 52, 57, 54, 1, 2, "north", "apoc_facility:supermarket_shelf", {52, 56}, 15)
    w.set(59, 1, 45, "apoc_facility:folding_table", {"facing": "south"})
    w.set(59, 1, 46, "apoc_facility:folding_chair", {"facing": "north"})
    w.set(59, 1, 55, "apoc_facility:cash_register_counter", {"facing": "west"}, loot_marks(base=16))
    w.set(51, 1, 55, "apoc_facility:vending_machine", {"facing": "east", "state": "on"}, loot_marks(base=15))

    # --- East Shop Row (X=97..109), opening West into East Promenade (X=87..96) ---
    # 1E: Convenience Mini-Mart (Z=89..101)
    _build_shop_shell(w, 97, 109, 89, 101, 1, 6, "west", (94, 96),
                      "apoc_facility:mall_cladding_red")
    for cz in (91, 93, 95, 97, 99):
        w.set(108, 1, cz, "apoc_facility:display_cooler", {"facing": "west", "state": "on"}, loot_marks(base=16))
    _shelf_row_z(w, 103, 91, 98, 1, 2, "east", "apoc_facility:supermarket_shelf", {92, 96}, 15)
    w.set(100, 1, 91, "apoc_facility:chest_freezer", {"facing": "south"}, loot_marks(base=16))
    w.set(100, 1, 99, "apoc_facility:cash_register_counter", {"facing": "west"}, loot_marks(base=18))
    w.set(99, 1, 90, "apoc_facility:atm_kiosk", {"facing": "south", "state": "on"})

    # Connector Passage #1 into OLI (X=97..109, Z=85..88)
    w.clear_air(97, 1, 85, 109, 5, 88)
    w.fill(97, 6, 85, 109, 6, 88, "apoc_facility:mall_cladding_green")
    w.set(96, 6, 86, "apoc_facility:mall_wayfinding_sign", {"facing": "west", "symbol": "anchor_green"})

    # 2E: "Texho" Telecom & Mobile (Z=73..84)
    _build_shop_shell(w, 97, 109, 73, 84, 1, 6, "west", (77, 79),
                      "apoc_facility:mall_cladding_blue", sign_block="neon")
    w.fill(105, 1, 74, 105, 5, 83, "apoc_facility:mall_cladding_ivory")
    w.clear_air(105, 1, 78, 105, 2, 79)
    w.place_door(105, 1, 78, "apoc_facility:hospital_swing_door", "west", hinge="left")
    _shelf_row_z(w, 101, 75, 82, 1, 2, "east", "apoc_facility:electronics_shelf", {76, 80}, 22)
    w.set(99, 1, 75, "apoc_facility:display_showcase", {"facing": "south"})
    w.set(103, 1, 82, "apoc_facility:cash_register_counter", {"facing": "west"}, loot_marks(base=20))
    w.set(108, 1, 75, "apoc_facility:rugged_terminal", {"facing": "west", "state": "on"})
    w.set(108, 1, 79, "apoc_facility:server_rack", {"facing": "west", "state": "on"})
    w.set(108, 1, 82, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=22))

    # 3E: Mall Bank Branch (Z=62..72)
    _build_shop_shell(w, 97, 109, 62, 72, 1, 6, "west", (66, 68),
                      "apoc_facility:mall_cladding_green")
    w.fill(104, 1, 63, 104, 5, 71, "apoc_facility:mall_cladding_ivory")
    w.fill(104, 2, 64, 104, 3, 66, "apoc_facility:mall_storefront_glass")
    w.clear_air(104, 1, 69, 104, 2, 70)
    w.place_door(104, 1, 69, "apoc_facility:hospital_swing_door", "west", hinge="left")
    w.set(99, 1, 63, "apoc_facility:atm_kiosk", {"facing": "south", "state": "on"})
    w.set(101, 1, 63, "apoc_facility:atm_kiosk", {"facing": "south", "state": "on"})
    w.set(100, 1, 70, "apoc_facility:waiting_bench", {"facing": "north"})
    w.set(103, 1, 65, "apoc_facility:reception_counter", {"facing": "west"})
    w.set(108, 1, 64, "apoc_facility:commercial_safe", {"facing": "west"}, loot_marks(base=26))
    w.set(108, 1, 70, "apoc_facility:medical_file_cabinet", {"facing": "west"}, loot_marks(base=18))

    # Connector Passage #2 into OLI (X=97..109, Z=58..61)
    w.clear_air(97, 1, 58, 109, 5, 61)
    w.fill(97, 6, 58, 109, 6, 61, "apoc_facility:mall_cladding_green")

    # 4E: "Mantis" Urgent Care Clinic (Z=43..57)
    _build_shop_shell(w, 97, 109, 43, 57, 1, 6, "west", (49, 51),
                      "apoc_facility:hospital_dado_tile", wall_block="apoc_facility:clinical_tile")
    w.fill(104, 1, 44, 104, 5, 56, "apoc_facility:clinical_tile")
    w.clear_air(104, 1, 49, 104, 2, 50)
    w.place_door(104, 1, 49, "apoc_facility:hospital_swing_door", "west", hinge="left")
    w.set(99, 1, 54, "apoc_facility:reception_counter", {"facing": "north"})
    w.set(100, 1, 45, "apoc_facility:waiting_bench", {"facing": "south"})
    w.place_ward_bed(108, 1, 45, "west")
    w.set(106, 1, 47, "apoc_facility:ward_curtain", {"facing": "north"})
    w.set(106, 2, 47, "apoc_facility:ward_curtain", {"facing": "north"})
    w.set(108, 1, 46, "apoc_facility:vital_monitor", {"facing": "west", "state": "on"})
    w.set(108, 1, 51, "apoc_facility:scrub_sink", {"facing": "west"})
    w.set(108, 1, 53, "apoc_facility:pharmacy_glass_cabinet", {"facing": "west", "condition": "stocked"}, loot_marks(base=20))
    w.set(108, 1, 55, "apoc_facility:medicine_cabinet", {"facing": "west"}, loot_marks(base=20))
    w.set(106, 1, 55, "apoc_facility:crash_cart", {"facing": "north"}, loot_marks(base=20))
    w.set(105, 1, 52, "apoc_facility:first_aid_kit", {"facing": "east"}, loot_marks(base=20))

    # --- Central Promenade Spine Sightline Breakers (X=73..86) ---
    # South Concierge Info Ring + Illuminated Brand Pillar (Z=93..98; (80,0,80) anchor stays open!)
    w.fill(79, 1, 95, 80, 5, 96, "apoc_facility:mall_cladding_ivory")
    w.set(79, 3, 97, "apoc_facility:mall_neon_sign", {"facing": "south", "state": "on"})
    w.set(80, 3, 94, "apoc_facility:mall_neon_sign", {"facing": "north", "state": "on"})
    for rx in (77, 78, 81, 82):
        w.set(rx, 1, 94, "apoc_facility:reception_counter", {"facing": "north"})
        w.set(rx, 1, 97, "apoc_facility:reception_counter", {"facing": "south"})
    w.set(77, 1, 95, "apoc_facility:cash_register_counter", {"facing": "west"}, loot_marks(base=16))
    w.set(82, 1, 96, "apoc_facility:atm_kiosk", {"facing": "east", "state": "on"})

    # North Espresso & Pastry Kiosk (Z=46..50, screening Goshan central mouth)
    w.fill(76, 1, 46, 76, 5, 46, "apoc_facility:mall_cladding_red")
    w.fill(83, 1, 46, 83, 5, 46, "apoc_facility:mall_cladding_red")
    w.fill(76, 5, 46, 83, 5, 49, "apoc_facility:mall_cladding_red")
    for kx in range(77, 83):
        w.set(kx, 1, 47, "apoc_facility:canteen_counter", {"facing": "south"})
    w.set(79, 1, 49, "apoc_facility:cash_register_counter", {"facing": "south"}, loot_marks(base=16))
    w.set(77, 1, 49, "apoc_facility:display_cooler", {"facing": "south", "state": "on"}, loot_marks(base=15))
    w.set(82, 1, 49, "apoc_facility:vending_machine", {"facing": "south", "state": "on"}, loot_marks(base=15))

    # Promenade Planters, Benches, Trash Bins & Structural Pilasters (keeping X=63..66 & X=93..96 wide open!)
    for px in (73, 86):
        for pz in (63, 79, 99):
            w.set(px, 1, pz, "minecraft:green_terracotta")
            w.set(px, 2, pz, "minecraft:green_wool")
        for pz in (64, 80):
            w.set(px, 1, pz, "apoc_facility:waiting_bench", {"facing": "east" if px == 73 else "west"})
        w.set(px, 1, 100, "apoc_facility:mall_trash_bin", {"facing": "south"})


def _build_hypermarkets_1f(w: VoxelWorld) -> None:
    """Build 1F partitioned IDEA (West), Goshan (North), and OLI (East) with dense racks, mazes & offices."""
    # ------------------------------------------------------------------
    # A. WEST ANCHOR: IDEA (X=8..49, Z=42..102)
    # ------------------------------------------------------------------
    # Outer enclosure partitions inside IDEA
    w.fill(49, 1, 42, 49, 6, 102, "apoc_facility:mall_cladding_blue")
    for pz0, pz1 in ((58, 61), (85, 88)):
        w.clear_air(49, 1, pz0, 49, 5, pz1)

    # 1. IDEA South Checkout & Returns Hall (Z=92..102)
    w.fill(8, 1, 91, 48, 6, 91, "apoc_facility:mall_cladding_yellow")
    for px0, px1 in ((18, 22), (34, 38)):
        w.clear_air(px0, 1, 91, px1, 5, 91)
    for kx in (12, 19, 29, 36, 41):
        w.set(kx, 1, 96, "apoc_facility:cash_register_counter", {"facing": "south"}, loot_marks(base=16))
        w.set(kx + 1, 1, 96, "apoc_facility:canteen_counter", {"facing": "south"})
        w.set(kx, 1, 98, "apoc_facility:security_eas_gate", {"facing": "south"})
    w.set(14, 1, 100, "apoc_facility:shopping_cart", {"facing": "east"})
    w.set(16, 1, 100, "apoc_facility:shopping_cart", {"facing": "east"})
    w.set(31, 1, 99, "apoc_facility:reception_counter", {"facing": "south"})

    # 2. IDEA Enclosed West Loading Dock & Supervisor Office (X=8..20, Z=76..90)
    # Keeps box_truck_wreck(16, 1, 86, "north") -> X=16..17, Z=86..90 cleanly inside dock bay!
    w.fill(20, 1, 76, 20, 6, 90, "apoc_facility:weathered_concrete")
    w.clear_air(20, 1, 80, 20, 3, 83)
    w.fill(8, 1, 76, 20, 6, 76, "apoc_facility:weathered_concrete")
    w.clear_air(12, 1, 76, 15, 3, 76)
    w.set(10, 1, 88, "apoc_facility:pallet_cargo", {"facing": "east"}, loot_marks(base=18))
    w.set(10, 1, 85, "apoc_facility:pallet_cargo", {"facing": "east"}, loot_marks(base=18))
    w.set(12, 1, 83, "apoc_facility:pallet_jack", {"facing": "east"})
    # Dock Supervisor Office (X=8..14, Z=77..82)
    w.fill(14, 1, 77, 14, 5, 82, "apoc_facility:mall_cladding_ivory")
    w.clear_air(14, 1, 79, 14, 2, 79)
    w.place_door(14, 1, 79, "apoc_facility:hospital_swing_door", "east", hinge="left")
    w.set(10, 1, 78, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    w.set(10, 1, 81, "apoc_facility:medical_file_cabinet", {"facing": "east"}, loot_marks(base=18))

    # 3. IDEA Winding 4-Room Showroom Maze (X=21..48, Z=62..90) + West Showroom wing (X=8..20, Z=62..75)
    w.fill(8, 1, 61, 48, 6, 61, "apoc_facility:mall_cladding_blue")
    for px0, px1 in ((24, 28), (38, 42)):
        w.clear_air(px0, 1, 61, px1, 5, 61)
    # Cross walls creating IKEA showroom winding circuit
    w.fill(21, 1, 75, 48, 5, 75, "apoc_facility:mall_cladding_ivory")
    w.clear_air(27, 1, 75, 30, 3, 75)
    w.clear_air(42, 1, 75, 45, 3, 75)
    w.fill(34, 1, 62, 34, 5, 90, "apoc_facility:mall_cladding_ivory")
    w.clear_air(34, 1, 66, 34, 3, 69)
    w.clear_air(34, 1, 80, 34, 3, 83)
    # Living room display (X=22..33, Z=76..90)
    w.set(25, 1, 80, "apoc_facility:food_court_table", {"facing": "north"})
    w.set(25, 1, 79, "apoc_facility:waiting_bench", {"facing": "south"})
    w.set(23, 1, 87, "apoc_facility:display_showcase", {"facing": "east"})
    _shelf_row_z(w, 32, 77, 81, 1, 2, "west", "apoc_facility:supermarket_shelf", {79}, 16)
    # Kitchen & Dining display (X=35..48, Z=76..90)
    w.set(38, 1, 80, "apoc_facility:canteen_counter", {"facing": "south"})
    w.set(39, 1, 80, "apoc_facility:canteen_counter", {"facing": "south"})
    w.set(42, 1, 84, "apoc_facility:food_court_table", {"facing": "north"})
    w.set(46, 1, 78, "apoc_facility:chest_freezer", {"facing": "west"}, loot_marks(base=16))
    # Bedroom & Wardrobe display (X=8..33, Z=62..74)
    w.place_ward_bed(11, 1, 65, "east")
    w.place_tall_locker(11, 1, 72, "east", loot_marks(base=16))
    w.set(24, 1, 65, "apoc_facility:clothing_rack", {"facing": "south"})
    _shelf_row_x(w, 24, 30, 71, 1, 2, "north", "apoc_facility:hardware_shelf", {26, 29}, 16)
    # Study & Lighting display (X=35..48, Z=62..74)
    w.set(40, 1, 65, "apoc_facility:folding_table", {"facing": "north"})
    w.set(40, 1, 66, "apoc_facility:folding_chair", {"facing": "north"})
    _shelf_row_z(w, 46, 64, 71, 1, 2, "west", "apoc_facility:hardware_shelf", {66, 69}, 16)

    # 4. IDEA North High-Bay Self-Serve Warehouse (X=8..48, Z=42..60; Double-Height well X=23..45, Z=44..59)
    # Leave Vault #4 (X=10..20, Z=46..54, door at 19,1,50, outside clear X=21..22, Z=49..51) clear!
    for rx in (25, 31, 37, 43):
        _shelf_row_z(w, rx, 45, 57, 1, 4, "west", "apoc_facility:hardware_shelf", {47, 51, 55}, 18)
        _shelf_row_z(w, rx + 1, 45, 57, 1, 4, "east", "apoc_facility:industrial_shelf", {49, 53}, 18)
    w.set(28, 1, 45, "apoc_facility:pallet_jack", {"facing": "south"})
    w.set(40, 1, 59, "apoc_facility:pallet_cargo", {"facing": "north"}, loot_marks(base=18))

    # ------------------------------------------------------------------
    # B. NORTH ANCHOR: GOSHAN GROCERY (X=8..151, Z=8..41)
    # ------------------------------------------------------------------
    # Sector partition walls at X=45 (West Cold/Fresh) and X=114 (East Bulk Warehouse)
    w.fill(45, 1, 8, 45, 6, 41, "apoc_facility:mall_cladding_red")
    for pz0, pz1 in ((16, 20), (31, 35)):
        w.clear_air(45, 1, pz0, 45, 4, pz1)

    w.fill(114, 1, 8, 114, 6, 41, "apoc_facility:weathered_concrete")
    for pz0, pz1 in ((16, 20), (31, 35)):
        w.clear_air(114, 1, pz0, 114, 4, pz1)
        w.set(114, 1, pz0 - 1, "apoc_facility:warning_block")
        w.set(114, 1, pz1 + 1, "apoc_facility:warning_block")

    # 1. Goshan West Fresh, Butcher & Walk-in Cold Storage (X=8..44, Z=8..41)
    # Walk-in Freezer (X=8..24, Z=8..21)
    w.fill(8, 1, 8, 24, 6, 21, "apoc_facility:cleanroom_wall_panel")
    w.clear_air(9, 1, 9, 23, 5, 20)
    w.clear_air(24, 1, 15, 24, 2, 16)
    w.fill(24, 1, 15, 24, 2, 16, "apoc_facility:quarantine_strip_curtain", {"facing": "east"})
    w.clear_air(16, 1, 21, 16, 2, 21)
    w.place_door(16, 1, 21, "apoc_facility:hospital_swing_door", "south", hinge="left")
    for cz in (10, 13, 16):
        w.set(10, 1, cz, "apoc_facility:chest_freezer", {"facing": "east"}, loot_marks(base=17))
    _shelf_row_x(w, 12, 20, 10, 1, 2, "south", "apoc_facility:industrial_shelf", {13, 17}, 16)
    w.set(22, 1, 10, "apoc_facility:cryo_dewar", {"facing": "west"})

    # Butcher & Deli Counter Room (X=25..44, Z=8..20)
    w.fill(25, 1, 20, 44, 5, 20, "apoc_facility:clinical_tile")
    w.clear_air(34, 1, 20, 38, 3, 20)
    for dx in range(27, 34, 2):
        w.set(dx, 1, 15, "apoc_facility:canteen_counter", {"facing": "south"})
    w.set(28, 1, 10, "apoc_facility:display_cooler", {"facing": "south", "state": "on"}, loot_marks(base=16))
    w.set(32, 1, 10, "apoc_facility:display_cooler", {"facing": "south", "state": "on"}, loot_marks(base=16))
    w.set(42, 1, 10, "apoc_facility:scrub_sink", {"facing": "west"})

    # Bakery & Produce Island Hall (X=8..44, Z=22..41)
    for bx in (14, 24, 34):
        _shelf_row_z(w, bx, 26, 33, 1, 2, "west", "apoc_facility:supermarket_shelf", {27, 31}, 14)
        _shelf_row_z(w, bx + 1, 26, 33, 1, 2, "east", "apoc_facility:supermarket_shelf", {29}, 14)
    w.set(18, 1, 38, "apoc_facility:cash_register_counter", {"facing": "south"}, loot_marks(base=16))
    w.set(38, 1, 38, "apoc_facility:cash_register_counter", {"facing": "south"}, loot_marks(base=16))

    # 2. Goshan Central Double-Height Grocery Canyon (X=46..113, Z=8..41; Well X=49..110, Z=12..31)
    # Wall at Z=34..35 screening checkouts & creating Sightline-Blocked Entry Vestibule + Customer Service Booth (X=76..83, Z=33..37)
    w.fill(75, 1, 33, 84, 4, 37, "apoc_facility:mall_cladding_red")
    w.clear_air(76, 1, 34, 83, 3, 36)
    w.fill(77, 2, 33, 82, 3, 33, "apoc_facility:mall_storefront_glass")
    w.clear_air(75, 1, 35, 75, 2, 35)
    w.place_door(75, 1, 35, "apoc_facility:hospital_swing_door", "west", hinge="left")
    w.set(78, 1, 35, "apoc_facility:cash_register_counter", {"facing": "north"}, loot_marks(base=18))
    w.set(82, 1, 35, "apoc_facility:commercial_safe", {"facing": "west"}, loot_marks(base=22))

    # 8 Checkout Lanes flanking the central booth (Z=38..40)
    for kx in (52, 59, 66, 72, 87, 93, 100, 107):
        w.set(kx, 1, 39, "apoc_facility:cash_register_counter", {"facing": "south"}, loot_marks(base=16))
        w.set(kx + 2, 1, 40, "apoc_facility:security_eas_gate", {"facing": "south"})

    # North & South 2-to-3-block-tall Grocery Gondolas separated by Cross-Promenade (Z=21..24) & B1 Stair (X=74..76, Z=14..22)
    for ax in (51, 58, 65, 84, 91, 98, 105):
        _shelf_row_z(w, ax, 14, 19, 1, 3, "west", "apoc_facility:supermarket_shelf", {15, 18}, 15)
        _shelf_row_z(w, ax + 1, 14, 19, 1, 3, "east", "apoc_facility:supermarket_shelf", {16}, 15)
        _shelf_row_z(w, ax, 25, 31, 1, 2, "west", "apoc_facility:supermarket_shelf", {26, 30}, 15)
        _shelf_row_z(w, ax + 1, 25, 31, 1, 2, "east", "apoc_facility:supermarket_shelf", {28}, 15)
    # Tall 2x2 red structural columns & cross-aisle freezer islands
    for cx in (61, 95):
        for cz in (22, 23):
            w.fill(cx, 1, cz, cx + 1, 14, cz, "apoc_facility:mall_cladding_red")
    for fx in (54, 68, 86, 102):
        w.set(fx, 1, 23, "apoc_facility:chest_freezer", {"facing": "south"}, loot_marks(base=15))
    # Rear Dairy & Beverage Cooler Wall (Z=9)
    for cx in range(50, 111, 3):
        w.set(cx, 1, 9, "apoc_facility:display_cooler", {"facing": "south", "state": "on"}, loot_marks(base=16))
        w.set(cx, 2, 9, "apoc_facility:mall_cladding_ivory")

    # 3. Goshan East Bulk Warehouse & Staff Block (X=115..151, Z=8..41)
    for rx in (118, 125, 132):
        _shelf_row_z(w, rx, 12, 21, 1, 4, "west", "apoc_facility:industrial_shelf", {15, 20}, 17)
        _shelf_row_z(w, rx + 1, 12, 21, 1, 4, "east", "apoc_facility:hardware_shelf", {18}, 17)
        _shelf_row_z(w, rx, 25, 34, 1, 4, "west", "apoc_facility:industrial_shelf", {26, 31}, 17)
        _shelf_row_z(w, rx + 1, 25, 34, 1, 4, "east", "apoc_facility:hardware_shelf", {28, 33}, 17)
    w.set(122, 1, 23, "apoc_facility:pallet_jack", {"facing": "north"})
    w.set(129, 1, 38, "apoc_facility:pallet_cargo", {"facing": "north"}, loot_marks(base=18))
    # Enclosed Warehouse Supervisor Office (X=138..151, Z=26..40) & Staff Breakroom (X=138..151, Z=9..25)
    w.fill(138, 1, 9, 138, 6, 40, "apoc_facility:weathered_concrete")
    w.fill(138, 1, 25, 151, 6, 25, "apoc_facility:weathered_concrete")
    w.clear_air(138, 1, 32, 138, 2, 32)
    w.place_door(138, 1, 32, "apoc_facility:hospital_swing_door", "west", hinge="left")
    w.clear_air(138, 1, 16, 138, 2, 16)
    w.place_door(138, 1, 16, "apoc_facility:hospital_swing_door", "west", hinge="left")
    w.set(148, 1, 37, "apoc_facility:rugged_terminal", {"facing": "west", "state": "on"})
    w.set(148, 1, 28, "apoc_facility:commercial_safe", {"facing": "west"}, loot_marks(base=24))
    w.set(144, 1, 28, "apoc_facility:medical_file_cabinet", {"facing": "south"}, loot_marks(base=18))
    w.set(144, 1, 14, "apoc_facility:mess_table", {"facing": "east"})
    w.set(143, 1, 14, "apoc_facility:mess_bench", {"facing": "east"})
    w.set(149, 1, 11, "apoc_facility:vending_machine", {"facing": "west", "state": "on"}, loot_marks(base=15))
    w.place_tall_locker(149, 1, 19, "west", loot_marks(base=16))
    w.place_tall_locker(149, 1, 21, "west", loot_marks(base=16))

    # ------------------------------------------------------------------
    # C. EAST ANCHOR: OLI HARDWARE & DIY (X=110..151, Z=42..102)
    # ------------------------------------------------------------------
    w.fill(110, 1, 42, 110, 6, 102, "apoc_facility:mall_cladding_green")
    for pz0, pz1 in ((58, 61), (85, 88)):
        w.clear_air(110, 1, pz0, 110, 5, pz1)

    # 1. OLI South Checkout & Enclosed Tool Rental Shop (Z=88..102)
    w.fill(111, 1, 88, 151, 6, 88, "apoc_facility:mall_cladding_green")
    for px0, px1 in ((121, 125), (137, 141)):
        w.clear_air(px0, 1, 88, px1, 5, 88)
    # Tool Rental Shop (X=111..120, Z=89..101)
    w.fill(120, 1, 89, 120, 6, 101, "apoc_facility:mall_cladding_ivory")
    w.clear_air(120, 1, 93, 120, 2, 95)
    w.set(114, 1, 93, "apoc_facility:canteen_counter", {"facing": "east"})
    w.set(112, 1, 91, "apoc_facility:gun_workbench", {"facing": "south"})
    w.set(112, 1, 99, "apoc_facility:equipment_crate", {"facing": "north"}, loot_marks(base=18))
    _shelf_row_x(w, 113, 118, 99, 1, 2, "north", "apoc_facility:hardware_shelf", {114, 117}, 17)
    for kx in (124, 130, 140, 146):
        w.set(kx, 1, 96, "apoc_facility:cash_register_counter", {"facing": "south"}, loot_marks(base=17))
        w.set(kx + 1, 1, 98, "apoc_facility:security_eas_gate", {"facing": "south"})

    # 2. OLI Central High-Bay Hardware Canyon & Green Computer Cubicle Island (Z=56..87; Well X=118..143, Z=58..83)
    # Green Cubicle Office Island (X=126..134, Z=69..75) breaking the center floor!
    w.fill(126, 1, 69, 134, 2, 75, "apoc_facility:mall_cladding_green")
    w.clear_air(127, 1, 70, 133, 2, 74)
    w.clear_air(126, 1, 72, 126, 2, 72)
    w.clear_air(134, 1, 72, 134, 2, 72)
    w.set(128, 1, 70, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    w.set(132, 1, 70, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    w.set(128, 1, 74, "apoc_facility:folding_table", {"facing": "north"})
    w.set(132, 1, 74, "apoc_facility:commercial_safe", {"facing": "north"}, loot_marks(base=22))
    # Tall 3-to-4-high hardware & lumber canyons around the island
    for hx in (118, 123, 137):
        _shelf_row_z(w, hx, 58, 66, 1, 4, "west", "apoc_facility:hardware_shelf", {59, 64}, 17)
        _shelf_row_z(w, hx + 1, 58, 66, 1, 4, "east", "apoc_facility:hardware_shelf", {61}, 17)
        _shelf_row_z(w, hx, 78, 85, 1, 3, "west", "apoc_facility:hardware_shelf", {80, 83}, 17)
        _shelf_row_z(w, hx + 1, 78, 85, 1, 3, "east", "apoc_facility:hardware_shelf", {82}, 17)
    # East Wire-Mesh Hazmat / Generator Storage Cage (X=143..151, Z=62..74)
    w.fill(143, 1, 62, 151, 5, 74, "apoc_facility:wire_mesh_fence")
    w.clear_air(144, 1, 63, 150, 4, 73)
    w.clear_air(143, 1, 67, 143, 2, 69)
    w.set(148, 1, 64, "apoc_facility:pallet_cargo", {"facing": "west"}, loot_marks(base=18))
    w.set(148, 1, 70, "apoc_facility:fuel_jerrycan", {"facing": "west"})
    w.set(148, 1, 72, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=18))

    # 3. OLI North Logistics & Accounting Offices (Z=42..55; keeps X=113..115 Z=46..53 clear for 1F->2F stair!)
    w.fill(111, 1, 55, 151, 6, 55, "apoc_facility:mall_cladding_green")
    w.clear_air(113, 1, 55, 115, 3, 55)  # Entry to OLI 1F->2F stair
    w.clear_air(123, 1, 55, 125, 3, 55)  # Corridor into North OLI Offices
    w.fill(118, 1, 43, 118, 6, 54, "apoc_facility:mall_cladding_ivory")
    w.clear_air(118, 1, 45, 118, 2, 46)
    # 3 Partitioned Office Suites along Z=43..54 (corridor Z=52..54)
    w.fill(119, 1, 51, 150, 5, 51, "apoc_facility:mall_cladding_ivory")
    w.fill(130, 1, 43, 130, 5, 50, "apoc_facility:mall_cladding_ivory")
    w.fill(141, 1, 43, 141, 5, 50, "apoc_facility:mall_cladding_ivory")
    for dx in (122, 134, 145):
        w.clear_air(dx, 1, 51, dx, 2, 51)
        w.place_door(dx, 1, 51, "apoc_facility:hospital_swing_door", "south", hinge="left")
    w.set(126, 1, 44, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    w.set(136, 1, 44, "apoc_facility:medical_file_cabinet", {"facing": "south"}, loot_marks(base=18))
    w.set(148, 1, 44, "apoc_facility:commercial_safe", {"facing": "west"}, loot_marks(base=24))
    w.place_tall_locker(148, 1, 48, "west", loot_marks(base=18))


def _build_2f_and_roof(w: VoxelWorld) -> None:
    """Build 2F upper shop arcade, food court, Goshan overlook diner, IDEA restaurant, NW Admin/CCTV/WC, OLI IT, and Roof."""
    # Cut & frame the 5 double-height skylights & wells (Y=7..14 open air; roof skylight tinted_glass at Y=16)
    wells = [
        (74, 85, 83, 89),    # 1. Central South Atrium
        (74, 85, 52, 59),    # 2. Central North Atrium
        (23, 45, 44, 59),    # 3. IDEA Warehouse Well
        (49, 110, 12, 31),   # 4. Central Goshan Truss Hall Well
        (118, 143, 58, 83),  # 5. East OLI Hardware Well
    ]
    for wx0, wx1, wz0, wz1 in wells:
        w.clear_air(wx0, 7, wz0, wx1, 16, wz1)
        w.fill(wx0, 16, wz0, wx1, 16, wz1, "minecraft:tinted_glass")
        for gx in range(wx0, wx1 + 1):
            w.set(gx, 9, wz0 - 1, "apoc_facility:mall_glass_railing", {"facing": "south"})
            w.set(gx, 9, wz1 + 1, "apoc_facility:mall_glass_railing", {"facing": "north"})
        for gz in range(wz0, wz1 + 1):
            w.set(wx0 - 1, 9, gz, "apoc_facility:mall_glass_railing", {"facing": "east"})
            w.set(wx1 + 1, 9, gz, "apoc_facility:mall_glass_railing", {"facing": "west"})

    # Steel ceiling trusses spanning Central Goshan Well (Y=13)
    for tx in (58, 72, 86, 100):
        w.fill(tx, 13, 12, tx, 13, 31, "apoc_facility:weathered_concrete")

    # ------------------------------------------------------------------
    # 1. 2F Central Mall Shops (X=50..109, Z=44..102)
    # ------------------------------------------------------------------
    # West 2F Shop Row (X=50..62) -> NOTE skip_west=True for Pharmacy shop touching Vault #5 (Z=68..80)!
    # 2F-1W: Coffee & Pastry Cafe (Z=89..101)
    _build_shop_shell(w, 50, 62, 89, 101, 9, 14, "east", (94, 96), "apoc_facility:mall_cladding_yellow")
    w.set(53, 9, 91, "apoc_facility:canteen_counter", {"facing": "east"})
    w.set(53, 9, 92, "apoc_facility:canteen_counter", {"facing": "east"})
    w.set(53, 9, 95, "apoc_facility:cash_register_counter", {"facing": "east"}, loot_marks(base=18))
    w.set(58, 9, 91, "apoc_facility:food_court_table", {"facing": "south"})
    w.set(58, 9, 99, "apoc_facility:food_court_table", {"facing": "north"})
    w.set(52, 9, 99, "apoc_facility:display_cooler", {"facing": "east", "state": "on"}, loot_marks(base=17))

    # 2F-2W: Fashion Boutique (Z=81..88; keeps X=50..52, Z=73..75 open beside Vault #5!)
    _build_shop_shell(w, 50, 62, 81, 88, 9, 14, "east", (84, 86), "apoc_facility:mall_cladding_blue")
    w.set(53, 9, 83, "apoc_facility:clothing_rack", {"facing": "east"})
    w.set(55, 9, 86, "apoc_facility:clothing_rack", {"facing": "north"})
    w.set(58, 9, 83, "apoc_facility:display_showcase", {"facing": "south"})
    w.set(53, 9, 86, "apoc_facility:cash_register_counter", {"facing": "east"}, loot_marks(base=18))

    # 2F-3W: Pharmacy Waiting & OTC Shop (X=50..62, Z=67..80) — connects directly to Vault #5 Yellow Card door at (49,9,74)!
    _build_shop_shell(w, 50, 62, 67, 80, 9, 14, "east", (73, 75),
                      "apoc_facility:hospital_dado_tile", wall_block="apoc_facility:clinical_tile", skip_west=True)
    # Close west corners outside Vault #5 (Z=67 and Z=80? Vault #5 is Z=68..80!)
    w.set(53, 9, 69, "apoc_facility:pharmacy_glass_cabinet", {"facing": "south", "condition": "stocked"}, loot_marks(base=22))
    w.set(56, 9, 69, "apoc_facility:pharmacy_glass_cabinet", {"facing": "south", "condition": "stocked"}, loot_marks(base=22))
    w.set(56, 9, 78, "apoc_facility:waiting_bench", {"facing": "north"})
    w.set(54, 9, 78, "apoc_facility:crash_cart", {"facing": "north"}, loot_marks(base=20))
    w.set(59, 9, 69, "apoc_facility:cash_register_counter", {"facing": "west"}, loot_marks(base=18))

    # 2F-4W: Cyber PC Gaming Cafe (Z=45..66)
    _build_shop_shell(w, 50, 62, 45, 66, 9, 14, "east", (54, 56),
                      "apoc_facility:mall_cladding_blue", sign_block="neon")
    for gz in (48, 52, 58, 62):
        w.set(53, 9, gz, "apoc_facility:rugged_terminal", {"facing": "east", "state": "on"})
        w.set(57, 9, gz, "apoc_facility:folding_table", {"facing": "west"})
        w.set(58, 9, gz, "apoc_facility:folding_chair", {"facing": "west"})
    w.set(53, 9, 64, "apoc_facility:server_rack", {"facing": "east", "state": "on"})
    w.set(59, 9, 47, "apoc_facility:vending_machine", {"facing": "west", "state": "on"}, loot_marks(base=17))
    w.set(59, 9, 64, "apoc_facility:cash_register_counter", {"facing": "west"}, loot_marks(base=18))

    # East 2F Shop Row (X=97..109)
    # 2F-1E: "Techlight" Flagship Electronics (Z=89..101)
    _build_shop_shell(w, 97, 109, 89, 101, 9, 14, "west", (94, 96),
                      "apoc_facility:mall_cladding_blue", sign_block="neon")
    _shelf_row_z(w, 103, 91, 99, 9, 2, "west", "apoc_facility:electronics_shelf", {92, 95, 98}, 24)
    _shelf_row_z(w, 107, 91, 99, 9, 2, "west", "apoc_facility:electronics_shelf", {93, 97}, 24)
    w.set(100, 9, 91, "apoc_facility:display_showcase", {"facing": "south"})
    w.set(100, 9, 99, "apoc_facility:cash_register_counter", {"facing": "west"}, loot_marks(base=22))

    # 2F-2E: "Rasmussen" Appliances & Audio (Z=75..88)
    _build_shop_shell(w, 97, 109, 75, 88, 9, 14, "west", (81, 83),
                      "apoc_facility:mall_cladding_red")
    _shelf_row_z(w, 106, 77, 86, 9, 2, "west", "apoc_facility:electronics_shelf", {78, 82, 85}, 24)
    w.set(101, 9, 77, "apoc_facility:display_showcase", {"facing": "south"})
    w.set(101, 9, 86, "apoc_facility:cash_register_counter", {"facing": "west"}, loot_marks(base=20))
    w.set(108, 9, 77, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=22))

    # 2F-3E: Precision Power Tools & Hardware (Z=60..74)
    _build_shop_shell(w, 97, 109, 60, 74, 9, 14, "west", (66, 68),
                      "apoc_facility:mall_cladding_green", sign_block="wayfinding", sign_symbol="electronics")
    _shelf_row_z(w, 103, 62, 72, 9, 2, "east", "apoc_facility:hardware_shelf", {63, 68, 71}, 20)
    w.set(107, 9, 63, "apoc_facility:gun_workbench", {"facing": "west"})
    w.set(107, 9, 71, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=20))
    w.set(100, 9, 72, "apoc_facility:cash_register_counter", {"facing": "west"}, loot_marks(base=18))

    # 2F-4E: Security, Optics & Radio Store (Z=45..59)
    _build_shop_shell(w, 97, 109, 45, 59, 9, 14, "west", (51, 53),
                      "apoc_facility:mall_cladding_yellow")
    w.fill(105, 9, 46, 105, 13, 58, "apoc_facility:mall_cladding_ivory")
    w.clear_air(105, 9, 52, 105, 10, 52)
    w.place_door(105, 9, 52, "apoc_facility:hospital_swing_door", "west", hinge="left")
    w.set(101, 9, 47, "apoc_facility:display_showcase", {"facing": "south"})
    w.set(101, 9, 56, "apoc_facility:cash_register_counter", {"facing": "west"}, loot_marks(base=20))
    w.set(108, 9, 48, "apoc_facility:radio_station", {"facing": "west", "state": "on"})
    w.set(108, 9, 56, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=22))

    # Central 2F Bridge Plaza Kiosk (X=76..83, Z=67..74, over Vault #3)
    w.fill(77, 9, 68, 77, 13, 68, "apoc_facility:mall_cladding_yellow")
    w.fill(82, 9, 73, 82, 13, 73, "apoc_facility:mall_cladding_yellow")
    w.set(78, 9, 69, "apoc_facility:canteen_counter", {"facing": "north"})
    w.set(81, 9, 69, "apoc_facility:cash_register_counter", {"facing": "north"}, loot_marks(base=18))
    w.set(78, 9, 72, "apoc_facility:food_court_table", {"facing": "south"})
    w.set(81, 9, 72, "apoc_facility:vending_machine", {"facing": "south", "state": "on"}, loot_marks(base=17))

    # 2F South Food Court (X=63..96, Z=91..102): 3 walled fast-food kitchens + dining plaza
    for kx0, kx1, accent in ((64, 73, "apoc_facility:mall_cladding_red"),
                             (75, 84, "apoc_facility:mall_cladding_yellow"),
                             (86, 95, "apoc_facility:mall_cladding_green")):
        w.fill(kx0, 9, 98, kx1, 14, 102, "apoc_facility:mall_cladding_ivory")
        w.clear_air(kx0 + 1, 9, 98, kx1 - 1, 13, 101)
        w.fill(kx0, 12, 98, kx1, 14, 98, accent)
        for cx in range(kx0 + 1, kx1):
            w.set(cx, 9, 98, "apoc_facility:canteen_counter", {"facing": "north"})
        w.set(kx0 + 3, 9, 99, "apoc_facility:cash_register_counter", {"facing": "north"}, loot_marks(base=18))
        w.set(kx0 + 5, 9, 101, "apoc_facility:display_cooler", {"facing": "north", "state": "on"}, loot_marks(base=17))
    w.set(80, 12, 97, "apoc_facility:mall_wayfinding_sign", {"facing": "north", "symbol": "food"})
    for fx in (67, 74, 82, 90):
        w.set(fx, 9, 94, "apoc_facility:food_court_table", {"facing": "south"})
        w.set(fx + 2, 9, 94, "apoc_facility:mall_trash_bin", {"facing": "north"})

    # ------------------------------------------------------------------
    # 2. 2F North Overlook Gallery & Diner (X=48..111, Z=32..43) + Roof Stair Penthouse
    # ------------------------------------------------------------------
    w.fill(49, 9, 43, 110, 14, 43, "apoc_facility:mall_cladding_ivory")
    for px0, px1 in ((54, 58), (76, 83), (101, 105)):
        w.clear_air(px0, 9, 43, px1, 12, 43)
    # West Diner Kitchen (X=49..66, Z=36..42) & East Burger Kitchen (X=93..110, Z=36..42)
    for dx0, dx1 in ((49, 66), (93, 110)):
        w.fill(dx0, 9, 36, dx1, 14, 42, "apoc_facility:mall_cladding_ivory")
        w.clear_air(dx0 + 1, 9, 37, dx1 - 1, 13, 41)
        w.fill(dx0 + 2, 9, 36, dx1 - 2, 9, 36, "apoc_facility:canteen_counter", {"facing": "north"})
        w.clear_air(dx0 + 2, 10, 36, dx1 - 2, 11, 36)
        w.set(dx0 + 4, 9, 38, "apoc_facility:cash_register_counter", {"facing": "north"}, loot_marks(base=18))
        w.set(dx1 - 4, 9, 40, "apoc_facility:chest_freezer", {"facing": "north"}, loot_marks(base=17))
    for fx in (76, 82, 88):
        w.set(fx, 9, 37, "apoc_facility:food_court_table", {"facing": "north"})

    # ------------------------------------------------------------------
    # 3. 2F West Wing: IDEA Restaurant + NW Mall Admin, CCTV & Restrooms (X=8..48)
    # ------------------------------------------------------------------
    # IDEA 2F Restaurant (X=8..35, Z=68..101) — partitioned from Stair Foyer (X=36..48, Z=82..101)
    w.fill(35, 9, 82, 35, 14, 101, "apoc_facility:mall_cladding_blue")
    w.clear_air(35, 9, 86, 35, 12, 89)
    w.clear_air(35, 9, 94, 35, 12, 97)
    w.fill(8, 9, 88, 34, 14, 88, "apoc_facility:clinical_tile")
    w.clear_air(22, 9, 88, 26, 12, 88)
    # Commercial Kitchen (Z=89..101)
    for kx in (12, 16, 20, 24, 28):
        w.set(kx, 9, 92, "apoc_facility:canteen_counter", {"facing": "north"})
    w.set(12, 9, 99, "apoc_facility:chest_freezer", {"facing": "south"}, loot_marks(base=18))
    w.set(16, 9, 99, "apoc_facility:display_cooler", {"facing": "south", "state": "on"}, loot_marks(base=18))
    w.set(28, 9, 99, "apoc_facility:field_stove", {"facing": "north", "state": "on"})
    # Restaurant Dining Room (X=8..34, Z=68..87)
    for dx in (13, 21, 29):
        for dz in (72, 79):
            w.set(dx, 9, dz, "apoc_facility:food_court_table", {"facing": "south"})
            w.set(dx + 2, 9, dz, "apoc_facility:waiting_bench", {"facing": "south"})
    # IDEA Gallery Bridge (X=8..21, Z=43..67) clear of IDEA Well X=23..45, Z=44..59
    w.fill(8, 9, 67, 34, 14, 67, "apoc_facility:mall_cladding_ivory")
    w.clear_air(12, 9, 67, 16, 12, 67)
    w.set(10, 9, 54, "apoc_facility:vending_machine", {"facing": "east", "state": "on"}, loot_marks(base=16))

    # NW Mall Administration, CCTV Security Control & Public Restrooms (X=8..47, Z=8..41)
    w.fill(8, 9, 41, 47, 14, 41, "apoc_facility:mall_cladding_ivory")
    w.clear_air(13, 9, 41, 16, 12, 41)   # From IDEA 2F Gallery
    w.clear_air(47, 9, 34, 47, 12, 37)   # From North 2F Goshan Overlook!
    # Interior Central Hallway Z=22..25 separating North Admin Suite (Z=9..21) from South Utility/Restrooms (Z=26..40)
    w.fill(9, 9, 21, 47, 14, 21, "apoc_facility:mall_cladding_ivory")
    w.fill(9, 9, 26, 46, 14, 26, "apoc_facility:mall_cladding_ivory")
    w.fill(24, 9, 9, 24, 14, 20, "apoc_facility:mall_cladding_ivory")
    w.fill(28, 9, 27, 28, 14, 40, "apoc_facility:clinical_tile")
    # Doors into 4 Admin/Restroom rooms
    for dx, dz, df in ((16, 21, "south"), (34, 21, "south"), (18, 26, "north"), (38, 26, "north")):
        w.clear_air(dx, 9, dz, dx, 10, dz)
        w.place_door(dx, 9, dz, "apoc_facility:hospital_swing_door", df, hinge="left")
    # Room 1: CCTV Security Control & Server Room (X=9..23, Z=9..20)
    w.set(11, 9, 11, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    w.set(13, 9, 11, "apoc_facility:radio_station", {"facing": "south", "state": "on"})
    w.set(19, 9, 11, "apoc_facility:server_rack", {"facing": "west", "state": "on"})
    w.set(19, 9, 13, "apoc_facility:server_rack", {"facing": "west", "state": "on"})
    w.set(11, 9, 18, "apoc_facility:transit_case", {"facing": "east"}, loot_marks(base=24))
    # Room 2: Mall Director Office (X=25..47, Z=9..20)
    w.set(40, 9, 11, "apoc_facility:folding_table", {"facing": "south"})
    w.set(40, 9, 12, "apoc_facility:folding_chair", {"facing": "north"})
    w.set(44, 9, 11, "apoc_facility:commercial_safe", {"facing": "west"}, loot_marks(base=26))
    w.set(27, 9, 11, "apoc_facility:medical_file_cabinet", {"facing": "south"}, loot_marks(base=18))
    w.place_tall_locker(44, 9, 17, "west", loot_marks(base=18))
    # Room 3: First-Aid & Lost-and-Found (X=9..27, Z=27..40)
    w.place_ward_bed(11, 9, 30, "east")
    w.set(24, 9, 29, "apoc_facility:first_aid_kit", {"facing": "west"}, loot_marks(base=18))
    w.set(24, 9, 34, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=20))
    # Room 4: Public Restrooms (X=29..46, Z=27..40)
    for tx in (32, 36, 40):
        w.set(tx, 9, 38, "apoc_facility:barracks_toilet", {"facing": "north"})
        w.set(tx, 9, 29, "apoc_facility:barracks_washbasin", {"facing": "south"})

    # ------------------------------------------------------------------
    # 4. 2F East Wing: OLI 2F IT Suite & Logistics Mezzanine (X=110..151)
    # ------------------------------------------------------------------
    # South East IT & Executive Offices (X=110..150, Z=85..101)
    w.fill(110, 9, 85, 150, 14, 85, "apoc_facility:mall_cladding_green")
    w.clear_air(112, 9, 85, 115, 12, 85)
    w.fill(130, 9, 86, 130, 14, 101, "apoc_facility:mall_cladding_ivory")
    w.clear_air(130, 9, 92, 130, 10, 92)
    w.place_door(130, 9, 92, "apoc_facility:hospital_swing_door", "east", hinge="left")
    w.set(122, 9, 99, "apoc_facility:server_rack", {"facing": "north", "state": "on"})
    w.set(124, 9, 99, "apoc_facility:server_rack", {"facing": "north", "state": "on"})
    w.set(118, 9, 90, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    w.set(146, 9, 90, "apoc_facility:commercial_safe", {"facing": "west"}, loot_marks(base=24))
    w.set(146, 9, 98, "apoc_facility:medical_file_cabinet", {"facing": "west"}, loot_marks(base=18))

    # North East Logistics Mezzanine & Archive (X=112..150, Z=8..43)
    w.fill(111, 9, 43, 150, 14, 43, "apoc_facility:weathered_concrete")
    w.clear_air(111, 9, 34, 111, 12, 37)  # Entry from 2F North Goshan Overlook
    w.clear_air(113, 9, 43, 116, 12, 43)  # Entry from OLI 1F->2F Stair landing
    _shelf_row_z(w, 124, 14, 28, 9, 2, "west", "apoc_facility:industrial_shelf", {15, 20, 26}, 18)
    _shelf_row_z(w, 132, 14, 28, 9, 2, "west", "apoc_facility:industrial_shelf", {17, 23}, 18)
    w.fill(140, 9, 10, 140, 14, 42, "apoc_facility:mall_cladding_ivory")
    w.clear_air(140, 9, 22, 140, 10, 22)
    w.place_door(140, 9, 22, "apoc_facility:hospital_swing_door", "east", hinge="left")
    w.set(148, 9, 14, "apoc_facility:medical_file_cabinet", {"facing": "west"}, loot_marks(base=19))
    w.set(148, 9, 18, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=20))

    # 2F & 1F Ceiling Lights on non-well ceiling tiles
    for lx in range(16, 150, 14):
        for lz in range(14, 100, 14):
            if w.get(lx, 7, lz)[0] == "apoc_facility:weathered_concrete" and w.get(lx, 5, lz)[0] == "minecraft:air":
                w.set(lx, 6, lz, "apoc_facility:mall_ceiling_light", {"facing": "south", "state": "on"})
            if w.get(lx, 15, lz)[0] == "apoc_facility:weathered_concrete" and w.get(lx, 13, lz)[0] == "minecraft:air":
                w.set(lx, 14, lz, "apoc_facility:mall_ceiling_light", {"facing": "south", "state": "on"})

    # ------------------------------------------------------------------
    # 5. Roof Deck Parapets, Penthouse, HVAC & Searchlights (Y=17)
    # ------------------------------------------------------------------
    w.add_roof_railing(6, 17, 6, 153, 104, "apoc_facility:weathered_concrete")
    for hx in range(18, 42, 6):
        w.set(hx, 17, 18, "apoc_facility:hepa_air_scrubber", {"facing": "south", "state": "on"})
        w.fill(hx, 17, 15, hx, 17, 17, "apoc_facility:vent_duct", {"facing": "north"})
    for hx in range(120, 144, 6):
        w.set(hx, 17, 18, "apoc_facility:hepa_air_scrubber", {"facing": "south", "state": "on"})
    for sx in (14, 144):
        w.set(sx, 17, 98, "apoc_facility:searchlight", {"facing": "south", "state": "on"})
    w.set(78, 17, 10, "apoc_facility:comms_antenna", {"facing": "south"})


def _build_locked_vaults(w: VoxelWorld) -> None:
    """Place all 5 sealed 6-sided 2-layer indestructible key/keycard vaults at canonical single-tile coordinates."""
    # Vault #1 (tile 2,0,1): B1 Armored Cash Vault (bunker_core Red Keycard) -> X=74..86, Y=-7..-1, Z=40..50
    w.build_locked_vault(74, -7, 40, 86, -1, 50)
    w.clear_air(79, -5, 51, 81, -2, 52)
    w.clear_air(80, -5, 50, 80, -4, 50)
    for dx in (79, 81):
        w.fill(dx, -5, 49, dx, -4, 49, "apoc_facility:reinforced_door_frame")
    w.set(80, -3, 49, "apoc_facility:reinforced_door_frame")
    w.place_door(80, -5, 49, "apoc_facility:blast_airlock_door", "south", hinge="left",
                 lock_categories=["apoc_facility:bunker_core"], lock_mode="keycard")
    w.place_reader(81, -4, 50, "south", ["apoc_facility:bunker_core"])
    w.set(79, -4, 48, "apoc_facility:emergency_exit_button", {"facing": "north", "powered": "false"})
    w.set(80, -3, 45, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})
    for sx in (76, 78, 82, 84):
        w.set(sx, -5, 42, "apoc_facility:commercial_safe", {"facing": "south"}, loot_marks(base=42, lock="apoc_facility:bunker_core"))
    w.set(76, -5, 46, "apoc_facility:transit_case", {"facing": "east"}, loot_marks(base=40, lock="apoc_facility:bunker_core"))
    w.set(84, -5, 46, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=40, lock="apoc_facility:bunker_core"))

    # Vault #2 (tile 3,0,2): B1 Substation Maintenance Storeroom (military_storage Key) -> X=104..116, Y=-7..-1, Z=72..82
    w.build_locked_vault(104, -7, 72, 116, -1, 82)
    w.clear_air(102, -5, 76, 103, -2, 78)
    w.clear_air(104, -5, 77, 104, -4, 77)
    for dz in (76, 78):
        w.fill(105, -5, dz, 105, -4, dz, "apoc_facility:reinforced_door_frame")
    w.set(105, -3, 77, "apoc_facility:reinforced_door_frame")
    w.place_door(105, -5, 77, "apoc_facility:armory_grate_door", "west", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    w.set(106, -4, 76, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    w.set(110, -3, 77, "apoc_facility:industrial_lamp", {"facing": "west", "state": "on"})
    w.set(113, -5, 74, "apoc_facility:pallet_cargo", {"facing": "west"}, loot_marks(base=26, lock="apoc_facility:military_storage"))
    w.set(113, -5, 76, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=28, lock="apoc_facility:military_storage"))
    w.set(113, -5, 79, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=28, lock="apoc_facility:military_storage"))

    # Vault #3 (tile 2,0,2): 1F Central "KIBA Arms" Boutique (modern_base Blue Keycard) -> X=74..86, Y=-1..6, Z=66..75
    w.build_locked_vault(74, -1, 66, 86, 6, 75)
    w.clear_air(78, 1, 76, 82, 4, 77)
    for vx in (77, 83):
        w.set(vx, 2, 75, "apoc_facility:reinforced_viewport", {"facing": "south"})
        w.set(vx, 2, 74, "apoc_facility:reinforced_viewport", {"facing": "south"})
    w.set(74, 2, 70, "apoc_facility:reinforced_viewport", {"facing": "west"})
    w.set(75, 2, 70, "apoc_facility:reinforced_viewport", {"facing": "west"})
    w.set(86, 2, 70, "apoc_facility:reinforced_viewport", {"facing": "east"})
    w.set(85, 2, 70, "apoc_facility:reinforced_viewport", {"facing": "east"})
    w.clear_air(80, 1, 75, 80, 2, 75)
    for dx in (79, 81):
        w.fill(dx, 1, 74, dx, 2, 74, "apoc_facility:reinforced_door_frame")
    w.set(80, 3, 74, "apoc_facility:reinforced_door_frame")
    w.place_door(80, 1, 74, "apoc_facility:vault_steel_door", "south", hinge="left",
                 lock_categories=["apoc_facility:modern_base"], lock_mode="keycard")
    w.place_reader(81, 2, 75, "south", ["apoc_facility:modern_base"])
    w.set(79, 2, 73, "apoc_facility:emergency_exit_button", {"facing": "north", "powered": "false"})
    w.set(80, 4, 70, "apoc_facility:mall_ceiling_light", {"facing": "south", "state": "on"})
    wc_nbt = loot_marks(base=36, lock="apoc_facility:modern_base")
    w.set(76, 1, 68, "apoc_facility:weapon_case_left", {"facing": "south"}, wc_nbt)
    w.set(77, 1, 68, "apoc_facility:weapon_case_right", {"facing": "south"}, wc_nbt)
    w.set(84, 1, 68, "apoc_facility:ammo_crate", {"facing": "south"}, loot_marks(base=36, lock="apoc_facility:modern_base"))
    w.set(84, 1, 71, "apoc_facility:ammo_shelf", {"facing": "west"}, loot_marks(base=34, lock="apoc_facility:modern_base"))
    w.set(76, 1, 71, "apoc_facility:transit_case", {"facing": "east"}, loot_marks(base=36, lock="apoc_facility:modern_base"))
    w.set(80, 1, 68, "apoc_facility:gun_workbench", {"facing": "south"})
    w.set(80, 2, 68, "apoc_facility:weapon_rack", {"facing": "south"})
    w.set(82, 1, 68, "apoc_facility:armor_stand_military", {"facing": "south"})

    # Vault #4 (tile 0,0,1): 1F IDEA Manager Safe Office (military_armory Key) -> X=10..20, Y=-1..6, Z=46..54
    w.build_locked_vault(10, -1, 46, 20, 6, 54)
    w.clear_air(21, 1, 49, 22, 4, 51)
    w.clear_air(20, 1, 50, 20, 2, 50)
    for dz in (49, 51):
        w.fill(19, 1, dz, 19, 2, dz, "apoc_facility:reinforced_door_frame")
    w.set(19, 3, 50, "apoc_facility:reinforced_door_frame")
    w.place_door(19, 1, 50, "apoc_facility:armory_grate_door", "east", hinge="left",
                 lock_categories=["apoc_facility:military_armory"], lock_mode="key")
    w.set(18, 2, 49, "apoc_facility:emergency_exit_button", {"facing": "west", "powered": "false"})
    w.set(15, 4, 50, "apoc_facility:industrial_lamp", {"facing": "east", "state": "on"})
    w.set(12, 1, 48, "apoc_facility:commercial_safe", {"facing": "east"}, loot_marks(base=32, lock="apoc_facility:military_armory"))
    w.set(12, 1, 52, "apoc_facility:commercial_safe", {"facing": "east"}, loot_marks(base=32, lock="apoc_facility:military_armory"))
    w.set(16, 1, 48, "apoc_facility:transit_case", {"facing": "south"}, loot_marks(base=30, lock="apoc_facility:military_armory"))

    # Vault #5 (tile 1,0,2): 2F Chain Pharmacy & Triage Storeroom (military_hospital Yellow Keycard) -> X=36..50, Y=7..14, Z=68..80
    w.build_locked_vault(36, 7, 68, 50, 14, 80)
    w.clear_air(51, 9, 73, 52, 12, 75)
    w.set(50, 10, 71, "apoc_facility:reinforced_viewport", {"facing": "east"})
    w.set(49, 10, 71, "apoc_facility:reinforced_viewport", {"facing": "east"})
    w.clear_air(50, 9, 74, 50, 10, 74)
    for dz in (73, 75):
        w.fill(49, 9, dz, 49, 10, dz, "apoc_facility:reinforced_door_frame")
    w.set(49, 11, 74, "apoc_facility:reinforced_door_frame")
    w.place_door(49, 9, 74, "apoc_facility:vault_steel_door", "east", hinge="left",
                 lock_categories=["apoc_facility:military_hospital"], lock_mode="keycard")
    w.place_reader(50, 10, 75, "east", ["apoc_facility:military_hospital"])
    w.set(48, 10, 73, "apoc_facility:emergency_exit_button", {"facing": "west", "powered": "false"})
    w.set(43, 12, 74, "apoc_facility:cleanroom_light_panel", {"facing": "east", "state": "on"})
    w.place_military_bed(44, 9, 72, "west")  # Swapped to apoc_medical:surgery_bed
    w.set(38, 9, 70, "apoc_facility:pharmacy_glass_cabinet", {"facing": "east", "condition": "stocked"}, loot_marks(base=32, lock="apoc_facility:military_hospital"))
    w.set(38, 9, 72, "apoc_facility:medical_refrigerator", {"facing": "east"}, loot_marks(base=32, lock="apoc_facility:military_hospital"))
    w.set(38, 9, 76, "apoc_facility:crash_cart", {"facing": "east"}, loot_marks(base=30, lock="apoc_facility:military_hospital"))
    w.set(38, 9, 78, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=30, lock="apoc_facility:military_hospital"))


def build_variant(variant: str) -> tuple[VoxelWorld, tuple[int, int]]:
    t = THEMES[variant]
    w = VoxelWorld(0, 159, -7, 24, 0, 127)

    # 1. Exterior ground & South Forecourt (Z=105..127)
    w.clear_air(0, 1, 0, 159, 24, 127)
    w.fill(0, -7, 0, 159, 0, 127, t["ground_native"])
    w.fill(4, 0, 4, 155, 0, 125, "apoc_facility:asphalt_road")
    for z in range(106, 126):
        for x in range(4, 156):
            if (x in (58, 62, 97, 101) or z == 112) and (x + z) % 2 == 0:
                w.set(x, 0, z, "apoc_facility:asphalt_yellow_line", {"facing": "east" if z == 112 else "north"})
    for x in (36, 52, 66, 92, 106, 124):
        w.set(x, 0, 120, "apoc_facility:asphalt_yellow_line", {"facing": "north"})
    for x in range(10, 150, 8):
        if x < 70 or x > 90:
            w.set(x, 1, 124, "apoc_facility:traffic_barrier", {"facing": "north"})
    # Two South Forecourt Shopping Cart Corrals, Bus Shelter & Two 8-tall High-Mast Lamps
    for cx in (56, 100):
        w.set(cx, 1, 108, "apoc_facility:mall_glass_railing", {"facing": "east"})
        w.set(cx + 3, 1, 108, "apoc_facility:mall_glass_railing", {"facing": "west"})
        w.set(cx + 1, 1, 108, "apoc_facility:shopping_cart", {"facing": "north"})
        w.set(cx + 2, 1, 108, "apoc_facility:shopping_cart", {"facing": "north"})
    w.fill(64, 1, 121, 64, 2, 121, "apoc_facility:weathered_concrete_wall")
    w.fill(68, 1, 121, 68, 2, 121, "apoc_facility:weathered_concrete_wall")
    w.fill(64, 3, 120, 68, 3, 122, "apoc_facility:weathered_concrete_slab", {"type": "bottom"})
    w.set(66, 1, 121, "apoc_facility:waiting_bench", {"facing": "north"})
    w.set(69, 1, 121, "apoc_facility:mall_trash_bin", {"facing": "north"})
    _place_mast(w, 24, 1, 118, 8, "south")
    _place_mast(w, 136, 1, 118, 8, "south")

    # 2. Main Building Shell (X=6..153, Z=6..104): B1, 1F, 2F, Roof
    _build_b1(w)

    # 1F Floor & Exterior Shell (walk 1..6)
    w.fill(8, 0, 8, 151, 0, 102, "apoc_facility:mall_terrazzo_tile")
    w.clear_air(8, 1, 8, 151, 6, 102)
    for y in range(1, 7):
        w.fill(6, y, 6, 153, y, 7, "apoc_facility:mall_cladding_ivory")
        w.fill(6, y, 103, 153, y, 104, "apoc_facility:mall_cladding_ivory")
        w.fill(6, y, 6, 7, y, 104, "apoc_facility:mall_cladding_ivory")
        w.fill(152, y, 6, 153, y, 104, "apoc_facility:mall_cladding_ivory")

    # 2F Floor Slab (Y=7 concrete, Y=8 terrazzo) & 2F Outer Wall + Roof (Y=15..16)
    w.fill(6, 7, 6, 153, 7, 104, "apoc_facility:weathered_concrete")
    w.fill(8, 8, 8, 151, 8, 102, "apoc_facility:mall_terrazzo_tile")
    w.clear_air(8, 9, 8, 151, 14, 102)
    for y in range(7, 15):
        w.fill(6, y, 6, 153, y, 7, "apoc_facility:mall_cladding_ivory")
        w.fill(6, y, 103, 153, y, 104, "apoc_facility:mall_cladding_ivory")
        w.fill(6, y, 6, 7, y, 104, "apoc_facility:mall_cladding_ivory")
        w.fill(152, y, 6, 153, y, 104, "apoc_facility:mall_cladding_ivory")
    # Anchor Wing Exterior Cladding Stripes (IDEA Blue/Yellow, Goshan Red, OLI Green)
    w.fill(6, 2, 42, 7, 14, 42, "apoc_facility:mall_cladding_yellow")
    for y in (3, 4, 10, 11, 12):
        w.fill(6, y, 43, 7, y, 102, "apoc_facility:mall_cladding_blue")
        w.fill(8, y, 103, 49, y, 104, "apoc_facility:mall_cladding_blue")
        w.fill(24, y, 6, 135, y, 7, "apoc_facility:mall_cladding_red")
        w.fill(152, y, 43, 153, y, 102, "apoc_facility:mall_cladding_green")
        w.fill(110, y, 103, 151, y, 104, "apoc_facility:mall_cladding_green")
    w.fill(8, 5, 103, 49, 6, 104, "apoc_facility:mall_cladding_yellow")
    w.fill(6, 15, 6, 153, 16, 104, "apoc_facility:weathered_concrete")

    # Grand South Entrance Airlock Vestibule (X=73..86, Z=100..104) & Side Logistics Doors
    w.clear_air(73, 1, 103, 86, 5, 104)
    w.fill(72, 1, 103, 72, 5, 104, "apoc_facility:mall_storefront_glass")
    w.fill(87, 1, 103, 87, 5, 104, "apoc_facility:mall_storefront_glass")
    w.fill(73, 1, 100, 76, 4, 100, "apoc_facility:mall_storefront_glass")
    w.fill(83, 1, 100, 86, 4, 100, "apoc_facility:mall_storefront_glass")
    for ex in (75, 79, 83):
        w.set(ex, 1, 102, "apoc_facility:security_eas_gate", {"facing": "south"})
    w.place_tall_locker(74, 1, 101, "east", loot_marks(base=14))
    w.set(85, 1, 101, "apoc_facility:atm_kiosk", {"facing": "west", "state": "on"})
    w.set(80, 6, 105, "apoc_facility:mall_wayfinding_sign", {"facing": "south", "symbol": "anchor_red"})
    w.clear_air(6, 1, 86, 7, 4, 90)
    w.clear_air(152, 1, 86, 153, 4, 90)

    # 3. Interiors: 1F Central Shops, 1F Three Partitioned Hypermarkets, 2F Shops/Food Court/Admin/IT & Roof
    _build_central_mall_1f(w)
    _build_hypermarkets_1f(w)
    _build_2f_and_roof(w)

    # 4. Vertical Circulation (carved cleanly AFTER floor/wall construction so landings are 100% open!)
    # 4a. B1 (-5) -> 1F (1): 4 broad staircases
    _stair_z(w, 70, 71, 84, -5, 6, "south", "apoc_facility:mall_terrazzo_stairs", "apoc_facility:weathered_concrete", 0)
    w.fill(70, 0, 90, 71, 0, 91, "apoc_facility:mall_terrazzo_tile")
    w.clear_air(70, 1, 90, 71, 4, 91)
    _stair_z(w, 25, 27, 99, -5, 6, "north", "apoc_facility:mall_terrazzo_stairs", "apoc_facility:weathered_concrete", 0)
    w.fill(25, 0, 92, 27, 0, 93, "apoc_facility:mall_terrazzo_tile")
    w.clear_air(25, 1, 92, 27, 4, 93)
    _stair_z(w, 74, 76, 14, -5, 6, "south", "apoc_facility:mall_terrazzo_stairs", "apoc_facility:weathered_concrete", 0)
    w.fill(74, 0, 20, 76, 0, 22, "apoc_facility:mall_terrazzo_tile")
    w.clear_air(74, 1, 20, 76, 4, 22)
    _stair_z(w, 133, 135, 99, -5, 6, "north", "apoc_facility:mall_terrazzo_stairs", "apoc_facility:weathered_concrete", 0)
    w.fill(133, 0, 92, 135, 0, 93, "apoc_facility:mall_terrazzo_tile")
    w.clear_air(133, 1, 92, 135, 4, 93)

    # 4b. 1F (1) -> 2F (9): 4 Twin Escalator Banks + West IDEA & East OLI Wing Stairs
    for ex0, ex1 in ((67, 68), (91, 92)):
        _stair_z(w, ex0, ex1, 90, 1, 8, "north", "apoc_facility:escalator_stairs", "apoc_facility:mall_cladding_ivory", 14)
        w.fill(ex0, 8, 81, ex1, 8, 82, "apoc_facility:mall_terrazzo_tile")
        w.clear_air(ex0, 9, 81, ex1, 14, 82)
        _stair_z(w, ex0, ex1, 51, 1, 8, "south", "apoc_facility:escalator_stairs", "apoc_facility:mall_cladding_ivory", 14)
        w.fill(ex0, 8, 59, ex1, 8, 60, "apoc_facility:mall_terrazzo_tile")
        w.clear_air(ex0, 9, 59, ex1, 14, 60)

    _stair_z(w, 43, 45, 99, 1, 8, "north", "apoc_facility:mall_terrazzo_stairs", "apoc_facility:mall_cladding_ivory", 14)
    w.fill(43, 8, 90, 45, 8, 91, "apoc_facility:mall_terrazzo_tile")
    w.clear_air(43, 9, 90, 45, 14, 91)

    _stair_z(w, 113, 115, 53, 1, 8, "north", "apoc_facility:mall_terrazzo_stairs", "apoc_facility:mall_cladding_ivory", 14)
    w.fill(113, 8, 44, 115, 8, 45, "apoc_facility:mall_terrazzo_tile")
    w.clear_air(113, 9, 44, 115, 14, 45)

    # 4c. 2F (9) -> Roof (17) Stair Penthouse (X=69..72, Z=34..44, Y=17..20)
    _stair_z(w, 70, 71, 35, 9, 8, "south", "apoc_facility:escalator_stairs", "apoc_facility:weathered_concrete", 20)
    w.fill(69, 17, 34, 72, 20, 44, "apoc_facility:weathered_concrete")
    w.clear_air(70, 17, 35, 71, 19, 44)
    w.fill(70, 16, 43, 71, 16, 44, "apoc_facility:weathered_concrete")

    # 5. Five Locked Vaults (placed after floor/wall sweeps so double-layer indestructible envelope is inviolate)
    _build_locked_vaults(w)

    # 6. Ten Multi-Cell Wrecked Vehicles & Generator Pad
    w.place_sedan_wreck(20, -5, 72, "east")       # tile 0,0,2
    w.place_sedan_wreck(45, -5, 42, "north")      # tile 1,0,1
    w.place_sedan_wreck(112, -5, 44, "west")      # tile 3,0,1
    w.place_box_truck_wreck(16, -5, 22, "east")   # tile 0,0,0
    w.place_ambulance(82, -5, 22, "west")         # tile 2,0,0

    w.place_box_truck_wreck(16, 1, 86, "north")   # tile 0,0,2 (inside IDEA Loading Dock)
    w.place_sedan_wreck(48, 1, 114, "east")       # tile 1,0,3
    w.place_sedan_wreck(108, 1, 114, "west")      # tile 3,0,3
    w.place_box_truck_wreck(140, 1, 116, "north") # tile 4,0,3
    w.place_ambulance(72, 1, 114, "east")         # tile 2,0,3

    w.fill(87, 0, 115, 90, 0, 118, t["wall_accent"])
    w.set(88, 1, 116, "apoc_facility:field_generator", {"facing": "north", "state": "off"})
    w.set(90, 1, 116, "apoc_facility:fuel_jerrycan", {"facing": "north"})
    w.assert_generator_clearance(88, 1, 116, "north")

    # Guarantee mall_anchor cell (80, 0, 80) is terrazzo tile (open boulevard)
    w.set(80, 0, 80, "apoc_facility:mall_terrazzo_tile")

    # 7. Static Structural, Vault Seal, Blockstate & Full-Mall Walkability Audit
    unlocked_cnt, locked_cnt = w.audit(
        locked_seeds=[
            (80, -5, 45),   # Vault #1 B1 Armored Cash Vault
            (110, -5, 77),  # Vault #2 B1 Substation Storeroom
            (80, 1, 70),    # Vault #3 1F Tactical Arms Boutique (KIBA)
            (15, 1, 50),    # Vault #4 1F IDEA Manager Safe Office
            (43, 9, 74),    # Vault #5 2F Chain Pharmacy
        ],
        entrance_seed=(80, 1, 108),
        hanging=80,
        unlocked_targets=[
            # 1F Central Promenade & inside 1F Shops + backrooms
            (74, 1, 84), (86, 1, 58), (80, 1, 77),
            (58, 1, 95), (52, 1, 95),     # 1W Apparel + backroom
            (58, 1, 78), (52, 1, 78),     # 2W Outdoor + backroom
            (58, 1, 67), (52, 1, 67),     # 3W Jewelry + safe room
            (56, 1, 50),                  # 4W Bookstore
            (102, 1, 95),                 # 1E Mini-Mart
            (100, 1, 78), (107, 1, 78),   # 2E Texho + backroom
            (100, 1, 67), (107, 1, 67),   # 3E Bank + safe office
            (100, 1, 50), (107, 1, 50),   # 4E Mantis Clinic + treatment
            # 1F Hypermarkets (partitioned wings, maze, backrooms, cold storage, offices)
            (28, 1, 96), (26, 1, 80), (40, 1, 80), (18, 1, 68), (11, 1, 79), (22, 1, 50), (35, 1, 52),
            (16, 1, 14), (34, 1, 14), (24, 1, 34), (66, 1, 20), (79, 1, 35), (96, 1, 24), (126, 1, 24), (144, 1, 32), (144, 1, 16),
            (116, 1, 96), (126, 1, 66), (130, 1, 72), (147, 1, 68), (126, 1, 48), (146, 1, 48),
            # B1 Underground Garage sectors & rooms
            (28, -5, 80), (61, -5, 85), (16, -5, 91), (16, -5, 52), (62, -5, 15),
            (80, -5, 52), (102, -5, 77), (144, -5, 53), (144, -5, 21),
            # 2F Upper Shops, Food Court, Overlook, Restaurant, Admin/CCTV, IT & Roof
            (76, 9, 95), (56, 9, 95), (56, 9, 85), (52, 9, 74), (56, 9, 55),
            (102, 9, 95), (102, 9, 82), (102, 9, 67), (102, 9, 52),
            (24, 9, 76), (16, 9, 95), (16, 9, 15), (36, 9, 15), (36, 9, 34), (78, 9, 35),
            (122, 9, 92), (142, 9, 92), (126, 9, 24), (145, 9, 22),
            (70, 17, 45),
        ],
        allow_weapons=False,
    )
    return w, (unlocked_cnt, locked_cnt)


def main() -> None:
    markers = None
    for variant in ("woodland", "desert"):
        world, counts = build_variant(variant)
        # Found in the first and kept for the other: the processor lists are the same for both (export checks them in each).
        markers = markers or spawn_markers(world)
        meta = export_jigsaw_tiles(
            world=world,
            active_tiles=ACTIVE_TILES,
            root_tile=(2, 0, 2),
            tile_bounds_fn=_tile_bounds,
            tile_of_fn=_tile_of,
            anchor_name="mall_anchor",
            anchor_local_pos=(16, 7, 16),  # global (80, 0, 80), Y=0 ground flush -> 7 layers from min_y=-7
            start_ground_level=7,
            struct_dir=STRUCT_BASE / variant,
            pool_dir=POOL_BASE / variant,
            processor_dir=PROCESSOR_BASE,
            pool_prefix=f"apoc_facility:mega_mall/{variant}",
            processor_prefix="apoc_facility:mega_mall",
            spawn_markers=markers,
            nest_markers=NEST_MARKERS,
            surgery_beds=SURGERY_BEDS,
            # A light ruin (lead, 2026-12-17): no holes in the walls, only what the ruin does to the rest.
            ruin_breaches=0,
            write_pools_and_processors=True,
            include_ruined=True,
        )
        print(f"Mega-mall ({variant}): {len(meta)} tiles, containers={counts}")


if __name__ == "__main__":
    main()
