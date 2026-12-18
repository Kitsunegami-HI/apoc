"""Generates Structure #7: Abandoned Soviet Underground Bunker (64 x 59 x 64 multi-tile Jigsaw, Woodland + Desert).

Vertical architecture (preserved 64x59x64 envelope across 13 Jigsaw tiles <= 48^3):
- Surface (tile_0_3_0, Y=-2..15, walk=1, ground_level=2):
  Brutalist entry headhouse (3x3 heavy_bulkhead_door), guard duty booth, electrical alcove,
  inner airlock (2x3 hermetic_blast_door), camo canopy & comms mast, down stair to B1.
- B1 (ty=2 upper, walk=-8, floor=-9): Security Pass Office, Decon Washroom w/ rusted_iron_grate drain,
  Medical Triage Bay, Cold Storage, Electrical Substation, Vault #1 (STORAGE key), down stair to B2.
- B2 (ty=2 lower, walk=-15, floor=-16): Tight 3-high Soviet dado corridors, Conscript Barracks,
  Underground Canteen, Political Officer Archive, Drainage Sump Room, down stair to B3.
- B3 (ty=1 upper, walk=-22, floor=-23): Radio Interception & Crypto, Containment Medical Isolation,
  Munitions Quartermaster, Vault #2 (ARMORY key), down stair to B4.
- B4 (ty=1 lower, walk=-30, floor=-31): 5-high Diesel Power & Turbine Hall (3x3 bulkhead + catwalk),
  Pump & Control Room, Red Emergency Corridor, Vault #3 (RED keycard), down stair to B5.
- B5 (ty=0, walk=-40, floor=-41): Deep Containment Spine (3x3 bulkhead + 2x3 blast door),
  Cryo-Bio Lab, Hazmat Equipment Bunker, Deep Security Control,
  6-high Vault #4 (PURPLE keycard + central radiation_source r=11).

Outputs intact templates only. Each template pool is written twice, as built and ruined (ruined/, with the
apoc_facility:ruin processor and the #apoc_facility:ruin/* tags); the structure's pool_aliases pick one or the other for
the whole bunker. Raid's spawn markers (SPAWN_MARKERS) are put in by apoc_facility:other_mods in both, from the processor
lists written to worldgen/processor_list/bunker/.
"""
from __future__ import annotations

from collections import deque
import gzip
import json
from pathlib import Path
from nbt_writer import (
    DATA_VERSION,
    FORBIDDEN_BLOCKS,
    FULL_CUBE_BLOCKS,
    INDESTRUCTIBLE_BLOCKS,
    NON_COLLIDING_PASSABLE,
    OPEN_DELTA,
    THEMES,
    audit_blockstates,
    auto_connect_cells,
    encode_root_compound,
    loot_marks,
    nbt_compound,
    nbt_int,
    nbt_list,
    nbt_string,
)

ROOT = Path(__file__).resolve().parents[2]
STRUCT_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/bunker"
POOL_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/bunker"
PROCESSOR_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/processor_list/bunker"

# Where raid's spawn markers go, in the bunker's frame: apoc_facility:other_mods puts them in the air the template has
# there, on the floor of a corridor or room, 3-4 a level (plus Andrei outdoors at the north entry).
SPAWN_MARKERS = [
    (15, 1, 3, {"pool": "apoc_mobs:bosses/andrei", "count": 1, "radius": 2, "chance": 0.5, "reach": 96}),  # Outdoor north approach: boss Andrei
    (10, -8, 32), (26, -8, 24), (43, -8, 20), (46, -8, 44),      # B1
    (14, -15, 38), (29, -15, 26), (46, -15, 39), (45, -15, 23),  # B2
    (24, -22, 17), (38, -22, 18), (52, -22, 44),                 # B3
    (15, -30, 44), (27, -30, 28), (48, -30, 40),                 # B4
    (12, -40, 36), (22, -40, 39), (44, -40, 18), (13, -40, 54),  # B5
]
# How many holes a ruin knocks in each tile's walls.
RUIN_BREACHES = 3

MIN_X, MAX_X = 0, 63
MIN_Y, MAX_Y = -43, 15
MIN_Z, MAX_Z = 0, 63

# Clockwise horizontal perpendicular (matches Minecraft Direction.getClockWise())
CW_DELTA = {
    "north": (1, 0),
    "east": (0, 1),
    "south": (-1, 0),
    "west": (0, -1),
}

CCW_DELTA = {d: (-dx, -dz) for d, (dx, dz) in CW_DELTA.items()}

SEARCHABLE_CONTAINERS = {
    "apoc_facility:equipment_crate",
    "apoc_facility:ammo_crate",
    "apoc_facility:weapon_case_left",
    "apoc_facility:transit_case",
    "apoc_facility:tall_locker_bottom",
    "apoc_facility:steel_footlocker",
    "apoc_facility:first_aid_kit",
    "apoc_facility:industrial_shelf",
    "apoc_facility:ration_box",
    "apoc_facility:ammo_shelf",
    "apoc_facility:medicine_cabinet",
    "apoc_facility:steel_wardrobe",
}

UNLOCKED_BUNKER_DOORS = {
    "apoc_facility:heavy_bunker_door",
    "apoc_facility:hermetic_blast_door",
    "apoc_facility:heavy_bulkhead_door",
}


class BunkerWorld:
    def __init__(self) -> None:
        self.cells: dict[tuple[int, int, int], tuple[str, dict[str, str], dict | None]] = {}

    def set(self, x: int, y: int, z: int, name: str, props: dict[str, str] | None = None, nbt: dict | None = None) -> None:
        if not (MIN_X <= x <= MAX_X and MIN_Y <= y <= MAX_Y and MIN_Z <= z <= MAX_Z):
            raise IndexError(f"Out of bunker bounds {(x, y, z)}")
        norm_props = {str(k): str(v) for k, v in (props or {}).items()}
        if name == "minecraft:structure_void":
            self.cells.pop((x, y, z), None)
        else:
            self.cells[(x, y, z)] = (name, norm_props, nbt)

    def get(self, x: int, y: int, z: int) -> tuple[str, dict[str, str], dict | None]:
        return self.cells.get((x, y, z), ("minecraft:structure_void", {}, None))

    def fill(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int, name: str,
             props: dict[str, str] | None = None, nbt: dict | None = None) -> None:
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                for x in range(min(x0, x1), max(x0, x1) + 1):
                    self.set(x, y, z, name, props, nbt)

    def clear_air(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int) -> None:
        self.fill(x0, y0, z0, x1, y1, z1, "minecraft:air")

    def carve_space(self, x0: int, z0: int, x1: int, z1: int, walk_y: int, height: int = 3,
                    floor_block: str = "minecraft:gray_concrete", dado_walls: bool = True) -> None:
        """Carves a Soviet underground room/corridor with lower dado concrete walls and concrete upper walls."""
        lx0, lx1 = min(x0, x1), max(x0, x1)
        lz0, lz1 = min(z0, z1), max(z0, z1)
        # Floor
        for z in range(lz0, lz1 + 1):
            for x in range(lx0, lx1 + 1):
                cur = self.get(x, walk_y - 1, z)[0]
                if cur not in INDESTRUCTIBLE_BLOCKS:
                    self.set(x, walk_y - 1, z, floor_block)
        # Interior air
        self.clear_air(lx0, walk_y, lz0, lx1, walk_y + height - 1, lz1)
        # Perimeter walls: dado concrete at walk_y, weathered_concrete above (without overwriting air or indestructible)
        if dado_walls:
            for z in range(lz0 - 1, lz1 + 2):
                for x in range(lx0 - 1, lx1 + 2):
                    if lx0 <= x <= lx1 and lz0 <= z <= lz1:
                        continue
                    for dy in range(height):
                        wy = walk_y + dy
                        cur = self.get(x, wy, z)[0]
                        if cur in ("minecraft:air", "minecraft:structure_void") or cur in INDESTRUCTIBLE_BLOCKS:
                            continue
                        self.set(x, wy, z, "apoc_facility:bunker_dado_concrete" if dy == 0 else "apoc_facility:weathered_concrete")

    def carve_stair(self, x0: int, x1: int, z_start: int, y_start_floor: int, steps: int,
                    z_dir: int = 1, headroom: int = 4) -> None:
        """Carves an underground concrete & dado staircase descending along +Z or -Z."""
        facing = "north" if z_dir > 0 else "south"
        stair_props = {"facing": facing, "half": "bottom", "shape": "straight"}
        lx0, lx1 = min(x0, x1), max(x0, x1)
        for s in range(steps):
            z = z_start + s * z_dir
            y_step = y_start_floor - s
            # Side dado & concrete cheeks
            for x in (lx0 - 1, lx1 + 1):
                for dy in range(headroom + 2):
                    wy = y_step + dy
                    if wy > MAX_Y:
                        continue
                    cur = self.get(x, wy, z)[0]
                    if cur not in ("minecraft:air", "minecraft:structure_void") and cur not in INDESTRUCTIBLE_BLOCKS:
                        self.set(x, wy, z, "apoc_facility:bunker_dado_concrete" if dy <= 1 else "apoc_facility:weathered_concrete")
            # Solid step backing & stair block & generous headroom
            for x in range(lx0, lx1 + 1):
                for by in range(y_step - 2, y_step):
                    if by >= MIN_Y and self.get(x, by, z)[0] not in INDESTRUCTIBLE_BLOCKS:
                        self.set(x, by, z, "apoc_facility:weathered_concrete")
                self.set(x, y_step, z, "apoc_facility:bunker_dado_concrete_stairs", stair_props)
                self.clear_air(x, y_step + 1, z, x, min(MAX_Y, y_step + headroom), z)

    def place_door(self, x: int, y: int, z: int, name: str, facing: str, hinge: str = "left",
                   lock_categories: list[str] | None = None, lock_mode: str = "key") -> None:
        lower_nbt = None
        if lock_categories is not None:
            lower_nbt = {
                "id": "apoc_facility:security_lock",
                "lock": {
                    "categories": list(lock_categories),
                    "mode": lock_mode,
                    "auto_close_seconds": 0,
                },
            }
        self.set(x, y, z, name, {
            "facing": facing, "half": "lower", "hinge": hinge, "open": "false", "powered": "false",
        }, lower_nbt)
        self.set(x, y + 1, z, name, {
            "facing": facing, "half": "upper", "hinge": hinge, "open": "false", "powered": "false",
        })

    def place_heavy_door_1x2(self, x: int, y: int, z: int, facing: str, hinge: str = "left") -> None:
        self.place_door(x, y, z, "apoc_facility:heavy_bunker_door", facing, hinge=hinge)

    def place_heavy_door_2x2(self, x: int, y: int, z: int, facing: str) -> None:
        dx, dz = CW_DELTA[facing]
        self.place_heavy_door_1x2(x, y, z, facing, hinge="left")
        self.place_heavy_door_1x2(x + dx, y, z + dz, facing, hinge="right")

    def place_hermetic_2x3(self, x: int, y: int, z: int, facing: str) -> None:
        dx, dz = CW_DELTA[facing]
        rows = ("bottom", "middle", "top")
        for col, hinge in enumerate(("left", "right")):
            cx, cz = x + dx * col, z + dz * col
            for dy, rname in enumerate(rows):
                self.set(cx, y + dy, cz, "apoc_facility:hermetic_blast_door", {
                    "facing": facing, "open": "false", "hinge": hinge, "row": rname,
                })

    def place_bulkhead_3x3(self, x: int, y: int, z: int, facing: str) -> None:
        dx, dz = CW_DELTA[facing]
        rows = ("bottom", "middle", "top")
        cols = ("left", "center", "right")
        for col, cname in enumerate(cols):
            cx, cz = x + dx * col, z + dz * col
            for dy, rname in enumerate(rows):
                self.set(cx, y + dy, cz, "apoc_facility:heavy_bulkhead_door", {
                    "facing": facing, "open": "false", "col": cname, "row": rname,
                })

    def place_tall_locker(self, x: int, y: int, z: int, facing: str, nbt: dict) -> None:
        self.set(x, y, z, "apoc_facility:tall_locker_bottom", {"facing": facing}, nbt)
        self.set(x, y + 1, z, "apoc_facility:tall_locker_top", {"facing": facing})

    def place_weapon_case(self, x: int, y: int, z: int, facing: str, nbt: dict) -> None:
        dx, dz = CCW_DELTA[facing]
        self.set(x, y, z, "apoc_facility:weapon_case_left", {"facing": facing}, nbt)
        self.set(x + dx, y, z + dz, "apoc_facility:weapon_case_right", {"facing": facing})

    def place_hospital_bed(self, x: int, y: int, z: int, facing: str) -> None:
        dx, _, dz = OPEN_DELTA[facing]
        self.set(x, y, z, "apoc_facility:military_hospital_bed_head", {"facing": facing})
        self.set(x - dx, y, z - dz, "apoc_facility:military_hospital_bed_foot", {"facing": facing})

    def place_reader(self, x: int, y: int, z: int, facing: str, lock_categories: list[str]) -> None:
        nbt = {
            "id": "apoc_facility:security_lock",
            "lock": {
                "categories": list(lock_categories),
                "mode": "keycard",
                "auto_close_seconds": 0,
            },
        }
        self.set(x, y, z, "apoc_facility:keycard_reader", {"facing": facing, "status": "locked"}, nbt)

    def build_locked_vault(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int) -> None:
        self.fill(x0, y0, z0, x1, y1, z1, "apoc_facility:reinforced_bunker_concrete")
        self.fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, "apoc_facility:reinforced_armor_lining")
        self.fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y0 + 1, z1 - 1, "apoc_facility:reinforced_floor_plate")
        self.fill(x0 + 1, y1 - 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, "apoc_facility:reinforced_ceiling_beam")
        self.fill(x0 + 2, y0 + 2, z0 + 2, x1 - 2, y1 - 2, z1 - 2, "minecraft:air")

    def auto_connect_blocks(self) -> None:
        auto_connect_cells(
            self.cells,
            lambda px, py, pz: MIN_X <= px <= MAX_X and MIN_Y <= py <= MAX_Y and MIN_Z <= pz <= MAX_Z,
        )

    def _is_walkable_space(self, x: int, y: int, z: int) -> bool:
        if not (MIN_X <= x <= MAX_X and MIN_Y <= y <= MAX_Y and MIN_Z <= z <= MAX_Z):
            return False
        name, props, _ = self.get(x, y, z)
        if name in NON_COLLIDING_PASSABLE or name in UNLOCKED_BUNKER_DOORS:
            return True
        if name == "apoc_facility:barrier_gate_pole" and props.get("open") == "true":
            return True
        return False

    def _has_support(self, x: int, y: int, z: int) -> bool:
        if not (MIN_X <= x <= MAX_X and MIN_Z <= z <= MAX_Z) or y - 1 < MIN_Y:
            return False
        name, _, _ = self.get(x, y - 1, z)
        if y == 1 and name == "minecraft:structure_void":
            return True
        return name not in NON_COLLIDING_PASSABLE


def build_variant(theme_name: str) -> tuple[BunkerWorld, list[dict]]:
    t = THEMES[theme_name]
    b = BunkerWorld()

    # ==============================================================================================================
    # 0. Monolithic Underground Concrete Mass (Y=-43..-3, X=3..60, Z=3..60)
    # ==============================================================================================================
    b.fill(3, -43, 3, 60, -3, 60, "apoc_facility:weathered_concrete")

    # ==============================================================================================================
    # 1. Surface Entry Headhouse & Perimeter (tile_0_3_0: X=0..31, Y=-2..15, Z=0..31, Y=0 ground flush)
    # ==============================================================================================================
    b.fill(6, -2, 6, 25, -1, 25, "apoc_facility:weathered_concrete")
    b.fill(11, -2, 1, 19, -1, 6, "apoc_facility:weathered_concrete")
    for z in range(1, 7):
        for x in range(12, 19):
            b.set(x, 0, z, "minecraft:gray_concrete" if 13 <= x <= 17 else t["path_edge"])
    b.clear_air(11, 1, 1, 19, 10, 6)

    # Brutalist Headhouse X=7..24, Y=0..6, Z=7..24
    b.fill(7, 0, 7, 24, 0, 24, "minecraft:gray_concrete")
    b.fill(7, 1, 7, 24, 6, 24, "apoc_facility:weathered_concrete")
    # Partition rooms with interior concrete/dado walls
    b.carve_space(13, 8, 18, 12, 1, height=4, floor_block="minecraft:gray_concrete")  # Entry Vestibule
    b.carve_space(8, 8, 11, 13, 1, height=3, floor_block="minecraft:gray_concrete")   # Guard Booth
    b.carve_space(20, 8, 23, 12, 1, height=3, floor_block="minecraft:gray_concrete")  # Switchboard Alcove
    b.carve_space(13, 14, 18, 14, 1, height=4, floor_block="minecraft:gray_concrete") # Stair Landing Head

    # North Main 3x3 Heavy Bulkhead Entrance (Z=7, X=14..16, Y=1..3)
    b.clear_air(14, 1, 7, 16, 3, 7)
    b.place_bulkhead_3x3(14, 1, 7, "north")
    b.set(13, 3, 6, "apoc_facility:emergency_beacon", {"facing": "north", "state": "on"})
    b.set(17, 3, 6, "apoc_facility:emergency_beacon", {"facing": "north", "state": "on"})
    b.set(15, 4, 6, "apoc_facility:military_sign", {"facing": "north", "symbol": "radiation"})
    b.set(14, 4, 6, "apoc_facility:security_camera", {"facing": "north", "state": "on"})

    # Doors into Guard Booth & Switchboard + Airlock into Stair Head
    b.clear_air(12, 1, 10, 12, 2, 10)
    b.place_heavy_door_1x2(12, 1, 10, "east", hinge="left")
    b.set(12, 2, 9, "apoc_facility:boarded_window", {"facing": "east"})
    b.clear_air(19, 1, 10, 19, 2, 10)
    b.place_heavy_door_1x2(19, 1, 10, "west", hinge="right")

    # Inner Airlock 2x3 Hermetic Blast Door + Blast Vent Cluster over it
    b.clear_air(15, 1, 13, 16, 3, 13)
    b.place_hermetic_2x3(15, 1, 13, "north")
    b.set(15, 4, 13, "apoc_facility:blast_vent_cluster", {"facing": "north"})
    b.set(16, 4, 13, "apoc_facility:blast_vent_cluster", {"facing": "north"})
    b.set(17, 3, 12, "apoc_facility:soviet_gauge_panel", {"facing": "north", "state": "on"})
    b.set(14, 3, 12, "apoc_facility:bunker_wall_clock", {"facing": "north", "state": "off"})
    b.set(15, 4, 10, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(16, 4, 10, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Surface Guard Booth & Switchboard furnishings + Surface Containers (base=10)
    b.set(8, 1, 8, "apoc_facility:radio_station", {"facing": "south", "state": "on"})
    b.set(9, 1, 8, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    b.set(8, 2, 10, "apoc_facility:soviet_gauge_panel", {"facing": "east", "state": "on"})
    b.set(8, 1, 12, "apoc_facility:steel_footlocker", {"facing": "east"}, loot_marks(base=10))
    b.set(10, 1, 13, "apoc_facility:ration_box", {"facing": "north"}, loot_marks(base=10))
    b.set(23, 1, 8, "apoc_facility:electric_breaker", {"facing": "west", "state": "on"})
    b.set(23, 2, 10, "apoc_facility:soviet_gauge_panel", {"facing": "west", "state": "on"})
    b.set(22, 1, 12, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=12))
    b.set(21, 1, 9, "apoc_facility:scattered_papers", {"facing": "south"})

    # Surface perimeter defenses & brutalist vent tower/camo net (NO HMG / NO Mortar)
    for x in (8, 9, 10, 11, 19, 20, 21, 22):
        b.set(x, 1, 5, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    for x in (6, 25):
        b.fill(x, 1, 6, x, 2, 6, "apoc_facility:gabion_barrier", {"facing": "north"})
    b.set(12, 1, 3, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(18, 1, 3, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(12, 1, 5, "apoc_facility:jersey_barrier", {"facing": "north"})
    b.set(18, 1, 5, "apoc_facility:jersey_barrier", {"facing": "north"})
    for rx in (7, 8, 9, 21, 22, 23):
        b.set(rx, 1, 4, "apoc_facility:razor_wire", {"facing": "north"})
    for rx in (8, 15, 23):
        for rz in (8, 15, 23):
            b.fill(rx, 7, rz, rx, 9, rz, "minecraft:iron_bars")
    b.fill(8, 10, 8, 23, 10, 23, t["camo"], {"facing": "north"})
    b.fill(20, 7, 19, 22, 7, 21, "apoc_facility:weathered_concrete")
    b.fill(21, 8, 20, 21, 12, 20, t["wall_trim"])
    b.fill(21, 13, 20, 21, 14, 20, "minecraft:iron_bars")
    b.set(21, 15, 20, "apoc_facility:comms_antenna", {"facing": "north"})
    b.set(20, 12, 20, "apoc_facility:broadcast_speaker", {"facing": "west", "state": "off"})
    b.set(22, 12, 20, "apoc_facility:broadcast_speaker", {"facing": "east", "state": "off"})
    b.set(20, 8, 19, "apoc_facility:blast_vent_cluster", {"facing": "north"})

    # Surface -> B1 Stairwell (X=15..17, Z=15..23, y_step = 0..-8, drops into B1 walk=-8)
    b.carve_stair(15, 17, 15, 0, 9, z_dir=1, headroom=5)

    # ==============================================================================================================
    # 2. Level B1 (walk=-8, floor=-9, ty=2 upper) — Airlock, Security, Decon, Triage, Logistics, Substation, Vault #1
    # ==============================================================================================================
    # B1 Arrival Foyer (4 high for blast_vent_cluster over 2x3 hermetic blast door)
    b.carve_space(13, 24, 19, 29, -8, height=4)
    b.set(13, -6, 25, "apoc_facility:soviet_gauge_panel", {"facing": "east", "state": "on"})
    b.set(19, -6, 25, "apoc_facility:bunker_wall_clock", {"facing": "west", "state": "off"})
    b.set(16, -5, 27, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 West-East Spine Corridor (3 wide Z=31..33, 3 high Y=-8..-6)
    b.carve_space(6, 31, 55, 33, -8, height=3)
    # 2x3 Hermetic Blast Door between Foyer and B1 Spine (X=15..16, Z=30, Y=-8..-6)
    b.clear_air(15, -8, 30, 16, -6, 30)
    b.place_hermetic_2x3(15, -8, 30, "north")
    b.set(15, -5, 29, "apoc_facility:blast_vent_cluster", {"facing": "south"})
    b.set(16, -5, 29, "apoc_facility:blast_vent_cluster", {"facing": "south"})

    # Partition bulkhead double door along B1 Spine at X=29 (stays clear of seam X=31/32)
    b.fill(29, -8, 31, 29, -6, 33, "apoc_facility:weathered_concrete")
    b.clear_air(29, -8, 31, 29, -7, 32)
    b.place_heavy_door_2x2(29, -8, 32, "west")  # west cw is north -> places at Z=32 (left) and Z=31 (right)
    b.fill(40, -8, 31, 40, -6, 33, "apoc_facility:weathered_concrete")
    b.clear_air(40, -8, 31, 40, -7, 32)
    b.place_heavy_door_2x2(40, -8, 32, "west")

    # Conduit pipes & cable trays along B1 Spine
    for x in (8, 12, 18, 22, 26, 34, 38, 44, 48, 52):
        b.set(x, -7, 31, "apoc_facility:bunker_wall_pipes", {"facing": "south"})
        b.set(x, -6, 32, "apoc_facility:bunker_cable_tray", {"facing": "north"})
    for lx in (9, 17, 25, 35, 45, 53):
        b.set(lx, -6, 33, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on" if lx != 35 else "broken"})

    # B1 Room 1: Security Pass Office (X=6..11, Z=15..28) + link to Arrival Foyer
    b.carve_space(6, 15, 11, 28, -8, height=3)
    b.clear_air(12, -8, 25, 12, -7, 25)
    b.place_heavy_door_1x2(12, -8, 25, "east", hinge="left")
    b.set(6, -8, 16, "apoc_facility:folding_table", {"facing": "south"})
    b.set(7, -8, 16, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    b.set(6, -7, 20, "apoc_facility:soviet_gauge_panel", {"facing": "east", "state": "on"})
    b.set(6, -7, 24, "apoc_facility:bunker_wall_clock", {"facing": "east", "state": "broken"})
    b.set(8, -8, 16, "apoc_facility:steel_wardrobe", {"facing": "south"}, loot_marks(base=16))
    b.set(10, -8, 16, "apoc_facility:ration_box", {"facing": "west"}, loot_marks(base=14))
    b.set(9, -6, 22, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 Room 2: Decontamination Washroom (X=21..30, Z=15..28) w/ rusted_iron_grate drain
    b.carve_space(21, 15, 30, 28, -8, height=3)
    b.carve_space(25, 29, 26, 30, -8, height=3)
    b.clear_air(25, -8, 29, 26, -7, 29)
    b.place_heavy_door_2x2(25, -8, 29, "north")
    for gz in range(17, 27):
        b.set(25, -10, gz, "apoc_facility:weathered_concrete")
        b.set(25, -9, gz, "apoc_facility:rusted_iron_grate")
    b.set(21, -8, 16, "apoc_facility:hazmat_rack", {"facing": "east"})
    b.set(21, -8, 20, "apoc_facility:barracks_washbasin", {"facing": "east"})
    b.set(29, -8, 16, "apoc_facility:first_aid_kit", {"facing": "west"}, loot_marks(base=16))
    b.place_tall_locker(29, -8, 18, "west", loot_marks(base=16))
    b.set(29, -8, 22, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=16))
    b.set(26, -6, 21, "apoc_facility:industrial_lamp", {"facing": "north", "state": "broken"})

    # B1 North-East Branch & Triage + Logistics (tile_1_2_0)
    b.carve_space(42, 10, 44, 30, -8, height=3)
    b.carve_space(34, 10, 40, 24, -8, height=3)  # Triage
    b.clear_air(41, -8, 16, 41, -7, 16)
    b.place_heavy_door_1x2(41, -8, 16, "east", hinge="left")
    b.place_hospital_bed(35, -8, 13, "south")
    b.place_hospital_bed(38, -8, 13, "south")
    b.set(36, -6, 13, "apoc_facility:surgical_lamp", {"facing": "north", "state": "on"})
    b.set(35, -8, 20, "apoc_facility:medicine_cabinet", {"facing": "east"}, loot_marks(base=18))
    b.set(35, -8, 22, "apoc_facility:first_aid_kit", {"facing": "east"}, loot_marks(base=16))

    b.carve_space(47, 10, 56, 26, -8, height=3)  # Cold Storage Logistics
    b.clear_air(45, -8, 17, 46, -6, 18)
    b.place_hermetic_2x3(45, -8, 17, "east")
    b.set(55, -8, 12, "apoc_facility:industrial_shelf", {"facing": "west", "condition": "stocked"}, loot_marks(base=16))
    b.set(55, -8, 14, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=16))
    b.set(55, -8, 18, "apoc_facility:ration_box", {"facing": "west"}, loot_marks(base=14))
    b.set(51, -8, 12, "apoc_facility:oil_drum", {"facing": "south"})
    b.set(51, -6, 18, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 South-East Electrical Substation (tile_1_2_1, X=38..54, Z=36..52, 4 high)
    b.carve_space(38, 36, 54, 52, -8, height=4)
    b.carve_space(44, 34, 45, 35, -8, height=3)
    b.clear_air(44, -8, 35, 45, -6, 35)
    b.place_hermetic_2x3(44, -8, 35, "north")
    b.set(44, -5, 36, "apoc_facility:blast_vent_cluster", {"facing": "south"})
    b.set(38, -8, 38, "apoc_facility:electric_breaker", {"facing": "east", "state": "on"})
    b.set(38, -7, 42, "apoc_facility:soviet_gauge_panel", {"facing": "east", "state": "on"})
    b.set(52, -8, 38, "apoc_facility:server_rack", {"facing": "west", "state": "on"})
    b.set(52, -8, 44, "apoc_facility:field_generator", {"facing": "west", "state": "on"})
    b.set(41, -8, 50, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=18))
    b.set(45, -8, 50, "apoc_facility:equipment_crate", {"facing": "north"}, loot_marks(base=18))
    b.set(46, -5, 44, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 Vault #1 Corridor & SEALED STORAGE VAULT (wholly inside tile_0_2_1: X=6..22, Y=-10..-4, Z=46..60)
    b.carve_space(13, 34, 15, 45, -8, height=3)
    b.build_locked_vault(6, -10, 46, 22, -4, 60)
    for fy in (-8, -7, -6):
        for fx in (13, 14, 15):
            b.set(fx, fy, 46, "apoc_facility:reinforced_door_frame")
            b.set(fx, fy, 47, "apoc_facility:reinforced_door_frame")
    b.clear_air(14, -8, 46, 14, -7, 47)
    b.place_door(14, -8, 47, "apoc_facility:armory_grate_door", "north", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    b.set(13, -7, 48, "apoc_facility:emergency_exit_button", {"facing": "south", "powered": "false"})
    # 6 Storeroom containers inside Vault #1
    b.set(9, -8, 56, "apoc_facility:industrial_shelf", {"facing": "east", "condition": "stocked"},
          loot_marks(base=20, lock="apoc_facility:military_storage"))
    b.set(9, -8, 53, "apoc_facility:industrial_shelf", {"facing": "east", "condition": "stocked"},
          loot_marks(base=20, lock="apoc_facility:military_storage"))
    b.set(19, -8, 56, "apoc_facility:equipment_crate", {"facing": "west"},
          loot_marks(base=22, lock="apoc_facility:military_storage"))
    b.set(19, -8, 53, "apoc_facility:transit_case", {"facing": "west"},
          loot_marks(base=22, lock="apoc_facility:military_storage"))
    b.set(14, -8, 57, "apoc_facility:ration_box", {"facing": "north"},
          loot_marks(base=18, lock="apoc_facility:military_storage"))
    b.place_tall_locker(19, -8, 50, "west", loot_marks(base=20, lock="apoc_facility:military_storage"))
    b.set(14, -6, 52, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 -> B2 Stairwell (X=25..27, Z=36..42, wholly in tile_0_2_1, drops -9..-15 into B2 walk=-15)
    b.carve_space(25, 34, 27, 35, -8, height=3)
    b.carve_stair(25, 27, 36, -9, 7, z_dir=1, headroom=4)

    # ==============================================================================================================
    # 3. Level B2 (walk=-15, floor=-16, ty=2 lower) — Barracks, Canteen, Officer Quarters & Archive, Pump Room
    # ==============================================================================================================
    b.carve_space(25, 43, 27, 45, -15, height=3)
    # B2 West-East Spine (Z=45..47, X=6..55) & North-South Spine (X=28..30, Z=8..46)
    b.carve_space(6, 45, 55, 47, -15, height=3)
    b.carve_space(28, 8, 30, 46, -15, height=3)
    # East Wing North corridor (Z=14..16, X=31..55) crossing into tile_1_2_0
    b.carve_space(31, 14, 55, 16, -15, height=3)
    # West Wing North corridor to B2->B3 stairwell (Z=11..13, X=15..27)
    b.carve_space(15, 11, 27, 13, -15, height=3)

    # Heavy bunker doors splitting B2 corridors
    b.fill(20, -15, 45, 20, -13, 47, "apoc_facility:weathered_concrete")
    b.clear_air(20, -15, 45, 20, -14, 46)
    b.place_heavy_door_2x2(20, -15, 46, "west")
    b.fill(34, -15, 14, 34, -13, 16, "apoc_facility:weathered_concrete")
    b.clear_air(34, -15, 14, 34, -14, 15)
    b.place_heavy_door_2x2(34, -15, 15, "west")
    for x in (10, 16, 24, 36, 44, 52):
        b.set(x, -14, 45, "apoc_facility:bunker_wall_pipes", {"facing": "south"})
        b.set(x, -13, 46, "apoc_facility:bunker_cable_tray", {"facing": "north"})
    for z in (18, 28, 37, 41):
        b.set(30, -14, z, "apoc_facility:bunker_wall_pipes", {"facing": "west"})
        b.set(29, -13, z, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on" if z != 28 else "broken"})

    # B2 Room 1: Conscript Barracks (X=6..21, Z=34..43, Y=-15..-13)
    b.carve_space(6, 34, 21, 43, -15, height=3)
    b.clear_air(13, -15, 44, 14, -14, 44)
    b.place_heavy_door_2x2(13, -15, 44, "north")
    for bx in (8, 12, 16):
        b.set(bx, -15, 35, "apoc_facility:bunk_bed_frame", {"facing": "south"})
    b.set(8, -15, 39, "apoc_facility:steel_footlocker", {"facing": "north"}, loot_marks(base=22))
    b.set(12, -15, 39, "apoc_facility:steel_footlocker", {"facing": "north"}, loot_marks(base=22))
    b.place_tall_locker(19, -15, 36, "west", loot_marks(base=22))
    b.place_tall_locker(19, -15, 39, "west", loot_marks(base=22))
    b.set(6, -14, 41, "apoc_facility:bunker_wall_clock", {"facing": "east", "state": "off"})
    b.set(10, -15, 41, "apoc_facility:scattered_papers", {"facing": "north"})
    b.set(14, -13, 39, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B2 Room 2: Underground Canteen & Kitchenette (X=35..56, Z=33..43, Y=-15..-12)
    b.carve_space(35, 33, 56, 43, -15, height=4)
    b.clear_air(44, -15, 44, 45, -13, 44)
    b.place_hermetic_2x3(44, -15, 44, "north")
    b.set(44, -12, 43, "apoc_facility:blast_vent_cluster", {"facing": "south"})
    b.set(37, -15, 35, "apoc_facility:canteen_counter", {"facing": "south"})
    b.set(38, -15, 35, "apoc_facility:field_stove", {"facing": "south", "state": "off"})
    b.set(46, -15, 37, "apoc_facility:mess_table", {"facing": "east"})
    b.set(52, -15, 35, "apoc_facility:ration_box", {"facing": "south"}, loot_marks(base=22))
    b.set(54, -15, 35, "apoc_facility:ration_box", {"facing": "south"}, loot_marks(base=22))
    b.set(54, -15, 39, "apoc_facility:industrial_shelf", {"facing": "west", "condition": "stocked"}, loot_marks(base=24))
    b.set(46, -12, 38, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B2 Room 3: Political Officer Quarters & Archive (X=35..56, Z=19..28, Y=-15..-12)
    b.carve_space(35, 19, 56, 28, -15, height=4)
    b.carve_space(31, 22, 34, 24, -15, height=3)
    b.clear_air(34, -15, 23, 34, -14, 23)
    b.place_heavy_door_1x2(34, -15, 23, "east", hinge="left")
    b.set(43, -15, 23, "apoc_facility:tactical_map_table", {"facing": "north"})
    b.set(56, -14, 23, "apoc_facility:briefing_board", {"facing": "west"})
    b.set(54, -15, 20, "apoc_facility:steel_wardrobe", {"facing": "west"}, loot_marks(base=25))
    b.place_tall_locker(54, -15, 26, "west", loot_marks(base=24))
    b.set(38, -15, 20, "apoc_facility:transit_case", {"facing": "south"}, loot_marks(base=25))
    b.set(41, -15, 25, "apoc_facility:scattered_papers", {"facing": "west"})
    b.set(45, -12, 23, "apoc_facility:industrial_lamp", {"facing": "north", "state": "broken"})

    # B2 Room 4: Drainage Sump & Tool Alcove (X=36..54, Z=6..12, Y=-15..-13)
    b.carve_space(36, 6, 54, 12, -15, height=3)
    b.clear_air(44, -15, 13, 45, -14, 13)
    b.place_heavy_door_2x2(44, -15, 13, "north")
    for gx in range(38, 52):
        b.set(gx, -17, 9, "apoc_facility:weathered_concrete")
        b.set(gx, -16, 9, "apoc_facility:rusted_iron_grate")
    b.set(36, -14, 6, "apoc_facility:soviet_gauge_panel", {"facing": "south", "state": "on"})
    b.set(52, -15, 7, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=25))
    b.set(52, -15, 11, "apoc_facility:ammo_crate", {"facing": "west"}, loot_marks(base=25))
    b.set(45, -13, 9, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B2 Guard Alcove by Stairwell Head & B2->B3 Stairway (X=15..17, Z=14..20, drops -16..-22 into B3 walk=-22)
    b.carve_space(7, 7, 13, 13, -15, height=3)
    b.clear_air(14, -15, 12, 14, -14, 12)
    b.place_heavy_door_1x2(14, -15, 12, "west", hinge="left")
    b.set(8, -15, 8, "apoc_facility:steel_footlocker", {"facing": "south"}, loot_marks(base=22))
    b.set(11, -15, 8, "apoc_facility:ammo_crate", {"facing": "south"}, loot_marks(base=24))
    b.carve_stair(15, 17, 14, -16, 7, z_dir=1, headroom=4)

    # ==============================================================================================================
    # 4. Level B3 (walk=-22, floor=-23, ty=1 upper) — Crypto, Med Isolation, Quartermaster, Vault #2 ARMORY
    # ==============================================================================================================
    b.carve_space(15, 21, 17, 24, -22, height=3)
    # B3 Main Spine (Z=25..27, X=7..55), West Armory Approach (X=13..15, Z=28..45), East Branch (X=44..46, Z=10..52)
    b.carve_space(7, 25, 55, 27, -22, height=3)
    b.carve_space(13, 28, 15, 45, -22, height=3)
    b.carve_space(44, 10, 46, 52, -22, height=3)

    # 2x3 Hermetic Blast Door along B3 Spine at X=29 (avoiding seam X=31/32)
    b.fill(29, -22, 25, 29, -20, 27, "apoc_facility:weathered_concrete")
    b.clear_air(29, -22, 25, 29, -20, 26)
    b.place_hermetic_2x3(29, -22, 26, "west")
    for x in (9, 19, 25, 35, 41, 51):
        b.set(x, -21, 25, "apoc_facility:bunker_wall_pipes", {"facing": "south"})
        b.set(x, -20, 26, "apoc_facility:bunker_cable_tray", {"facing": "north"})
        b.set(x, -20, 27, "apoc_facility:industrial_lamp", {"facing": "north", "state": "broken" if x in (19, 41) else "on"})

    # B3 Room 1: Radio Interception & Cryptography (X=20..28, Z=10..23, Y=-22..-19)
    b.carve_space(20, 10, 28, 23, -22, height=4)
    b.clear_air(23, -22, 24, 24, -21, 24)
    b.place_heavy_door_2x2(23, -22, 24, "north")
    b.set(21, -22, 11, "apoc_facility:radio_station", {"facing": "south", "state": "on"})
    b.set(23, -22, 11, "apoc_facility:server_rack", {"facing": "south", "state": "on"})
    b.set(25, -22, 11, "apoc_facility:server_rack", {"facing": "south", "state": "on"})
    b.set(28, -21, 14, "apoc_facility:soviet_gauge_panel", {"facing": "west", "state": "on"})
    b.set(28, -21, 18, "apoc_facility:bunker_wall_clock", {"facing": "west", "state": "broken"})
    b.set(21, -22, 18, "apoc_facility:transit_case", {"facing": "east"}, loot_marks(base=28))
    b.place_tall_locker(27, -22, 21, "west", loot_marks(base=28))
    b.set(24, -19, 17, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B3 Room 2: Containment Medical Isolation & Morgue (X=34..42, Z=10..22, Y=-22..-19)
    b.carve_space(34, 10, 42, 22, -22, height=4)
    b.clear_air(43, -22, 16, 43, -21, 16)
    b.place_heavy_door_1x2(43, -22, 16, "east", hinge="left")
    b.set(37, -22, 14, "apoc_facility:field_operating_table", {"facing": "south"})
    b.set(37, -19, 14, "apoc_facility:surgical_lamp", {"facing": "north", "state": "on"})
    b.set(35, -22, 14, "apoc_facility:vital_monitor", {"facing": "east", "state": "broken"})
    b.set(35, -22, 19, "apoc_facility:autoclave_sterilizer", {"facing": "east"})
    b.set(35, -22, 21, "apoc_facility:medicine_cabinet", {"facing": "east"}, loot_marks(base=28))
    b.set(40, -22, 11, "apoc_facility:first_aid_kit", {"facing": "south"}, loot_marks(base=26))
    b.set(39, -22, 21, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=26))

    # B3 Room 3: Munitions Inspection & Quartermaster (X=48..56, Z=34..52, Y=-22..-19)
    b.carve_space(48, 34, 56, 52, -22, height=4)
    b.clear_air(47, -22, 41, 47, -21, 42)
    b.place_heavy_door_2x2(47, -22, 42, "west")
    b.set(55, -22, 36, "apoc_facility:gun_workbench", {"facing": "west"})
    b.set(56, -22, 39, "apoc_facility:weapon_rack", {"facing": "west"})
    b.set(55, -22, 43, "apoc_facility:ammo_shelf", {"facing": "west"}, loot_marks(base=30))
    b.set(55, -22, 46, "apoc_facility:ammo_crate", {"facing": "west"}, loot_marks(base=30))
    b.set(55, -22, 49, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=28))
    b.set(51, -22, 36, "apoc_facility:transit_case", {"facing": "south"}, loot_marks(base=28))
    b.set(52, -19, 43, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B3 Vault #2: SEALED ARMORY VAULT (wholly in tile_0_1_1: X=6..24, Y=-24..-18, Z=46..60)
    b.build_locked_vault(6, -24, 46, 24, -18, 60)
    for fy in (-22, -21, -20):
        for fx in (13, 14, 15):
            b.set(fx, fy, 46, "apoc_facility:reinforced_door_frame")
            b.set(fx, fy, 47, "apoc_facility:reinforced_door_frame")
    b.clear_air(14, -22, 46, 14, -21, 47)
    b.place_door(14, -22, 47, "apoc_facility:vault_steel_door", "north", hinge="left",
                 lock_categories=["apoc_facility:military_armory"], lock_mode="key")
    b.set(13, -21, 48, "apoc_facility:emergency_exit_button", {"facing": "south", "powered": "false"})
    # 5 Armory containers inside Vault #2
    b.place_weapon_case(12, -22, 53, "north", loot_marks(base=32, lock="apoc_facility:military_armory"))
    b.place_weapon_case(18, -22, 53, "north", loot_marks(base=32, lock="apoc_facility:military_armory"))
    b.set(9, -22, 56, "apoc_facility:ammo_shelf", {"facing": "east"}, loot_marks(base=32, lock="apoc_facility:military_armory"))
    b.set(21, -22, 56, "apoc_facility:ammo_crate", {"facing": "west"}, loot_marks(base=34, lock="apoc_facility:military_armory"))
    b.set(15, -22, 57, "apoc_facility:equipment_crate", {"facing": "north"}, loot_marks(base=34, lock="apoc_facility:military_armory"))
    b.set(15, -20, 52, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B3 -> B4 Stairwell (X=35..37, Z=35..42, wholly in tile_1_1_1, drops -23..-30 into B4 walk=-30)
    b.carve_space(35, 28, 37, 34, -22, height=3)
    b.clear_air(35, -22, 31, 36, -21, 31)
    b.place_heavy_door_2x2(35, -22, 31, "north")
    b.carve_stair(35, 37, 35, -23, 8, z_dir=1, headroom=4)

    # ==============================================================================================================
    # 5. Level B4 (walk=-30, floor=-31, ty=1 lower) — 5-high Diesel Power Hall, Control, Vault #3 RED KEYCARD
    # ==============================================================================================================
    b.carve_space(35, 43, 37, 45, -30, height=3)
    # B4 Main Loop Corridors (walk=-30, 3 high -30..-28)
    b.carve_space(18, 46, 52, 48, -30, height=3)  # South Spine
    b.carve_space(26, 11, 28, 45, -30, height=3)  # North-South Spine
    b.carve_space(11, 11, 35, 13, -30, height=3)  # North Approach toward Vault #3 & B4->B5 stair

    # 3x3 Bulkhead Door into B4 Power Hall (at X=24, Z=39..41? Let's place directly on Power Hall East wall Z=46..48, X=25)
    # Wait: let's connect Power Hall (X=6..23, Z=34..54, 5 high Y=-30..-26) East wall X=24 via Z=46..48 facing east!
    b.carve_space(6, 34, 23, 54, -30, height=5)
    b.clear_air(24, -30, 46, 25, -28, 48)
    b.place_bulkhead_3x3(24, -30, 46, "east")
    b.set(23, -27, 47, "apoc_facility:blast_vent_cluster", {"facing": "west"})

    # B4 Diesel Power Hall interior: raised steel catwalk at Y=-27, twin safehouse/trailer generators, gauges & pipes
    for cx in range(8, 22):
        b.set(cx, -27, 37, "apoc_facility:metal_catwalk", {"waterlogged": "false"})
        b.set(cx, -27, 38, "apoc_facility:metal_catwalk", {"waterlogged": "false"})
        b.set(cx, -26, 38, "apoc_facility:catwalk_railing", {"facing": "north"})
    b.set(7, -30, 36, "apoc_facility:trailer_generator", {"facing": "east", "state": "on"})
    b.set(7, -30, 42, "apoc_facility:safehouse_generator", {"facing": "east"})
    b.set(7, -30, 50, "apoc_facility:safehouse_generator", {"facing": "east"})
    b.set(16, -30, 35, "apoc_facility:oil_drum", {"facing": "south"})
    b.set(18, -30, 35, "apoc_facility:oil_drum", {"facing": "south"})
    b.set(11, -29, 34, "apoc_facility:soviet_gauge_panel", {"facing": "south", "state": "on"})
    b.set(13, -29, 34, "apoc_facility:soviet_gauge_panel", {"facing": "south", "state": "on"})
    b.set(18, -30, 52, "apoc_facility:equipment_crate", {"facing": "north"}, loot_marks(base=34))
    b.set(14, -30, 52, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=34))
    b.set(9, -30, 52, "apoc_facility:ammo_crate", {"facing": "north"}, loot_marks(base=34))
    b.set(10, -26, 44, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(19, -26, 44, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # 2x3 Hermetic Blast Door along B4 North Corridor guarding Red Zone (X=30, Z=11..12, facing west)
    b.fill(30, -30, 11, 30, -28, 13, "apoc_facility:weathered_concrete")
    b.clear_air(30, -30, 11, 30, -28, 12)
    b.place_hermetic_2x3(30, -30, 12, "west")
    for x in (31, 33, 35):
        b.set(x, -28, 13, "apoc_facility:emergency_beacon", {"facing": "north", "state": "on"})
    for z in (16, 24, 34, 42):
        b.set(26, -29, z, "apoc_facility:bunker_wall_pipes", {"facing": "east"})
        b.set(27, -28, z, "apoc_facility:bunker_cable_tray", {"facing": "north"})

    # B4 Control & Pump Monitoring Room (X=40..55, Z=34..44, Y=-30..-27)
    b.carve_space(40, 34, 55, 44, -30, height=4)
    b.clear_air(47, -30, 45, 48, -29, 45)
    b.place_heavy_door_2x2(47, -30, 45, "north")
    for gz in range(36, 43):
        b.set(42, -32, gz, "apoc_facility:weathered_concrete")
        b.set(42, -31, gz, "apoc_facility:rusted_iron_grate")
    b.set(53, -30, 35, "apoc_facility:server_rack", {"facing": "south", "state": "on"})
    b.set(50, -30, 35, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    b.set(55, -29, 39, "apoc_facility:soviet_gauge_panel", {"facing": "west", "state": "on"})
    b.set(55, -29, 41, "apoc_facility:bunker_wall_clock", {"facing": "west", "state": "off"})
    b.set(45, -30, 35, "apoc_facility:equipment_crate", {"facing": "south"}, loot_marks(base=34))
    b.set(48, -30, 35, "apoc_facility:ration_box", {"facing": "south"}, loot_marks(base=32))
    b.set(52, -30, 42, "apoc_facility:steel_footlocker", {"facing": "west"}, loot_marks(base=34))
    b.set(48, -27, 39, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B4 Vault #3: SEALED RED KEYCARD COMMAND VAULT (wholly inside tile_1_1_0: X=36..58, Y=-32..-25, Z=5..21)
    # Approach vestibule outside Vault #3 West wall (X=34..35, Z=11..15) so keycard_reader has open corridor access
    b.carve_space(34, 11, 35, 15, -30, height=3)
    b.build_locked_vault(36, -32, 5, 58, -25, 21)
    for fy in (-30, -29, -28):
        for fz in (12, 13, 14):
            b.set(36, fy, fz, "apoc_facility:reinforced_door_frame")
            b.set(37, fy, fz, "apoc_facility:reinforced_door_frame")
    b.clear_air(36, -30, 13, 37, -29, 13)
    b.place_door(37, -30, 13, "apoc_facility:blast_airlock_door", "west", hinge="left", lock_categories=None)
    b.place_reader(35, -29, 12, "west", ["apoc_facility:bunker_core"])
    b.set(38, -29, 12, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    # Vault #3 Furnishings + 5 RED keycard containers (base=38..40)
    b.set(45, -30, 13, "apoc_facility:tactical_map_table", {"facing": "east"})
    b.set(56, -29, 13, "apoc_facility:briefing_board", {"facing": "west"})
    b.set(55, -30, 9, "apoc_facility:radio_station", {"facing": "west", "state": "on"})
    b.set(42, -29, 7, "apoc_facility:soviet_gauge_panel", {"facing": "south", "state": "on"})
    b.set(44, -29, 7, "apoc_facility:bunker_wall_clock", {"facing": "south", "state": "on"})
    b.place_weapon_case(55, -30, 17, "west", loot_marks(base=40, lock="apoc_facility:bunker_core"))
    b.set(51, -30, 18, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=40, lock="apoc_facility:bunker_core"))
    b.set(47, -30, 18, "apoc_facility:equipment_crate", {"facing": "north"}, loot_marks(base=38, lock="apoc_facility:bunker_core"))
    b.set(41, -30, 18, "apoc_facility:steel_wardrobe", {"facing": "north"}, loot_marks(base=38, lock="apoc_facility:bunker_core"))
    b.place_tall_locker(40, -30, 8, "south", loot_marks(base=38, lock="apoc_facility:bunker_core"))
    b.set(46, -27, 13, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B4 -> B5 Stairwell (X=11..13, Z=14..23, drops -31..-40 into B5 walk=-40)
    b.carve_stair(11, 13, 14, -31, 10, z_dir=1, headroom=4)

    # ==============================================================================================================
    # 6. Level B5 (walk=-40, floor=-41, ty=0) — Deep Containment Wing & 6-high Vault #4 PURPLE + RADIATION
    # ==============================================================================================================
    b.carve_space(11, 24, 13, 27, -40, height=3)
    # West Containment Corridor (X=11..13, Z=29..46) & Main B5 Spine (Z=44..46, X=11..36) + N Branch (X=27..29, Z=15..43)
    b.carve_space(11, 29, 13, 46, -40, height=3)
    b.carve_space(11, 44, 36, 46, -40, height=3)
    b.carve_space(27, 15, 29, 43, -40, height=3)

    # 3x3 Heavy Bulkhead Door leaving B5 Stair Arrival
    b.fill(11, -40, 28, 13, -38, 28, "apoc_facility:weathered_concrete")
    b.clear_air(11, -40, 28, 13, -38, 28)
    b.place_bulkhead_3x3(11, -40, 28, "north")

    # 2x3 Hermetic Blast Door along B5 South Spine at X=24 (strictly west of radiation radius 11!)
    b.fill(24, -40, 44, 24, -38, 46, "apoc_facility:weathered_concrete")
    b.clear_air(24, -40, 44, 24, -38, 45)
    b.place_hermetic_2x3(24, -40, 45, "west")
    for x in (16, 20, 31, 34):
        b.set(x, -39, 44, "apoc_facility:bunker_wall_pipes", {"facing": "south"})
        b.set(x, -38, 45, "apoc_facility:bunker_cable_tray", {"facing": "north"})
        b.set(x, -38, 46, "apoc_facility:emergency_beacon", {"facing": "north", "state": "on" if x >= 29 else "broken"})

    # B5 Room 1: Cryo-Bio Observation Lab (X=18..26, Z=34..42, Y=-40..-37)
    b.carve_space(18, 34, 26, 42, -40, height=4)
    b.clear_air(21, -40, 43, 21, -39, 43)
    b.place_heavy_door_1x2(21, -40, 43, "north", hinge="left")
    b.set(19, -40, 36, "apoc_facility:autoclave_sterilizer", {"facing": "east"})
    b.set(19, -40, 39, "apoc_facility:vital_monitor", {"facing": "east", "state": "on"})
    b.set(25, -40, 36, "apoc_facility:medicine_cabinet", {"facing": "west"}, loot_marks(base=42))
    b.set(25, -40, 39, "apoc_facility:first_aid_kit", {"facing": "west"}, loot_marks(base=40))
    b.set(22, -40, 35, "apoc_facility:transit_case", {"facing": "south"}, loot_marks(base=42))
    b.set(22, -39, 34, "apoc_facility:soviet_gauge_panel", {"facing": "south", "state": "on"})
    b.set(22, -37, 38, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B5 Room 2: Sub-Basement Hazmat Equipment Bunker (X=34..54, Z=10..26, Y=-40..-37)
    b.carve_space(34, 10, 54, 26, -40, height=4)
    b.carve_space(30, 16, 33, 18, -40, height=3)
    b.clear_air(33, -40, 16, 33, -38, 17)
    b.place_hermetic_2x3(33, -40, 17, "west")
    for gz in range(12, 24):
        b.set(42, -42, gz, "apoc_facility:weathered_concrete")
        b.set(42, -41, gz, "apoc_facility:rusted_iron_grate")
    b.set(36, -40, 10, "apoc_facility:hazmat_rack", {"facing": "south"})
    b.set(38, -40, 10, "apoc_facility:hazmat_rack", {"facing": "south"})
    b.set(51, -40, 12, "apoc_facility:safehouse_generator", {"facing": "west"})
    b.set(52, -40, 22, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=42))
    b.set(52, -40, 24, "apoc_facility:ammo_crate", {"facing": "west"}, loot_marks(base=42))
    b.set(46, -40, 24, "apoc_facility:industrial_shelf", {"facing": "north", "condition": "stocked"}, loot_marks(base=40))
    b.set(44, -37, 18, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B5 Room 3: Deep Security Control Room (X=5..22, Z=49..58, Y=-40..-37)
    b.carve_space(5, 49, 22, 58, -40, height=4)
    b.clear_air(12, -40, 47, 13, -39, 48)
    b.place_heavy_door_2x2(12, -40, 48, "north")
    b.set(6, -40, 50, "apoc_facility:server_rack", {"facing": "east", "state": "on"})
    b.set(13, -40, 53, "apoc_facility:tactical_map_table", {"facing": "north"})
    b.set(22, -39, 53, "apoc_facility:bunker_wall_clock", {"facing": "west", "state": "broken"})
    b.place_tall_locker(20, -40, 56, "west", loot_marks(base=42))
    b.set(9, -40, 57, "apoc_facility:steel_footlocker", {"facing": "north"}, loot_marks(base=40))
    b.set(15, -40, 57, "apoc_facility:transit_case", {"facing": "north"}, loot_marks(base=42))
    b.set(13, -37, 53, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B5 Vault #4: 6-HIGH PURPLE KEYCARD CONTAINMENT VAULT (wholly in tile_1_0_1: X=37..55, Y=-42..-33, Z=38..56)
    b.carve_space(34, 44, 36, 49, -40, height=3)
    b.build_locked_vault(37, -42, 38, 55, -33, 56)
    for fy in (-40, -39, -38):
        for fz in (46, 47, 48):
            b.set(37, fy, fz, "apoc_facility:reinforced_door_frame")
            b.set(38, fy, fz, "apoc_facility:reinforced_door_frame")
    b.clear_air(37, -40, 47, 38, -39, 47)
    b.place_door(38, -40, 47, "apoc_facility:blast_airlock_door", "west", hinge="left", lock_categories=None)
    b.place_reader(36, -39, 46, "west", ["apoc_facility:magitech_containment"])
    b.set(39, -39, 46, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    b.set(36, -38, 47, "apoc_facility:military_sign", {"facing": "west", "symbol": "radiation"})

    # Double-layer indestructible observation viewport windows along West wall
    for vz in (42, 43, 51, 52):
        for vy in (-39, -38):
            b.set(37, vy, vz, "apoc_facility:reinforced_viewport", {"facing": "west"})
            b.set(38, vy, vz, "apoc_facility:reinforced_viewport", {"facing": "west"})

    # Deep radiation source under containment core (r=11 covers entire vault floor <=10.10, misses B4 dy=12 and west hall)
    b.set(46, -42, 47, "apoc_facility:radiation_source", {"waterlogged": "false"},
          {"id": "apoc_facility:radiation_source", "radius": nbt_int(11)})

    # 6-high glowing containment interior: magitech_conduit pillars, hazard grate plinth, catwalk balcony & top gear
    for cx, cz in ((43, 44), (49, 44), (43, 50), (49, 50)):
        for cy in range(-40, -34):
            b.set(cx, cy, cz, "apoc_facility:magitech_conduit", {"facing": "north", "state": "on"})
    b.fill(45, -40, 46, 47, -40, 48, "apoc_facility:warning_block")
    b.set(46, -39, 47, "apoc_facility:magitech_conduit", {"facing": "north", "state": "on"})
    b.set(46, -35, 47, "apoc_facility:surgical_lamp", {"facing": "north", "state": "on"})
    for mx in range(41, 52):
        b.set(mx, -37, 40, "apoc_facility:metal_catwalk", {"waterlogged": "false"})
        b.set(mx, -37, 41, "apoc_facility:metal_catwalk", {"waterlogged": "false"})
        b.set(mx, -36, 41, "apoc_facility:catwalk_railing", {"facing": "north"})
    b.set(40, -40, 41, "apoc_facility:vital_monitor", {"facing": "east", "state": "on"})
    b.set(40, -40, 53, "apoc_facility:autoclave_sterilizer", {"facing": "east"})
    # 4 Purple Containment containers (base=46..50)
    b.place_weapon_case(52, -40, 42, "west", loot_marks(base=50, lock="apoc_facility:magitech_containment"))
    b.set(52, -40, 46, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=48, lock="apoc_facility:magitech_containment"))
    b.set(52, -40, 50, "apoc_facility:equipment_crate", {"facing": "west"}, loot_marks(base=48, lock="apoc_facility:magitech_containment"))
    b.place_tall_locker(52, -40, 53, "west", loot_marks(base=46, lock="apoc_facility:magitech_containment"))
    for lx in (40, 46, 52):
        for lz in (40, 47, 53):
            b.set(lx, -35, lz, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Global auto-connect + structural audits BEFORE slicing
    b.auto_connect_blocks()
    counts = _audit_bunker(b)
    tiles = export_jigsaw_tiles(b, theme_name)
    return b, tiles, counts


def _audit_bunker(b: BunkerWorld) -> dict[str, int]:
    audit_blockstates(
        b.cells,
        lambda px, py, pz: MIN_X <= px <= MAX_X and MIN_Y <= py <= MAX_Y and MIN_Z <= pz <= MAX_Z,
    )
    readers = []
    doors = []

    for pos, (name, props, nbt) in b.cells.items():
        ns = name.split(":", 1)[0]
        assert ns in ("minecraft", "apoc_facility"), f"Disallowed block at {pos}: {name}"
        assert name not in FORBIDDEN_BLOCKS, f"Forbidden vanilla block at {pos}: {name}"
        assert name not in (
            "apoc_facility:heavy_machine_gun",
            "apoc_facility:grenade_launcher",
            "apoc_facility:mortar",
            "apoc_facility:recoilless_rifle",
        ), f"Bunker must not place fixed weapon at {pos}: {name}"
        if name == "apoc_facility:keycard_reader":
            readers.append((pos, nbt))
        if name in ("apoc_facility:armory_grate_door", "apoc_facility:vault_steel_door", "apoc_facility:blast_airlock_door") and props.get("half") == "lower":
            doors.append(pos)

    door_or_switch = {
        "apoc_facility:armory_grate_door",
        "apoc_facility:vault_steel_door",
        "apoc_facility:blast_airlock_door",
        "apoc_facility:security_shutter",
        "apoc_facility:security_shutter_top",
        "apoc_facility:emergency_exit_button",
    }
    vault_specs = (
        ("STORAGE", (14, -8, 52)),
        ("ARMORY", (14, -22, 52)),
        ("RED", (44, -30, 13)),
        ("PURPLE", (46, -40, 47)),
    )
    vault_room_sets: dict[str, set[tuple[int, int, int]]] = {}
    all_vault_cells: set[tuple[int, int, int]] = set()
    for label, seed in vault_specs:
        assert b.get(*seed)[0] not in INDESTRUCTIBLE_BLOCKS, f"Vault seed inside solid wall: {label} {seed}"
        visited = {seed}
        q = deque([seed])
        while q:
            cx, cy, cz = q.popleft()
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                nx, ny, nz = cx + dx, cy + dy, cz + dz
                assert MIN_X <= nx <= MAX_X and MIN_Y <= ny <= MAX_Y and MIN_Z <= nz <= MAX_Z, (
                    f"Vault escaped bunker bounds from {seed} at {(cx, cy, cz)}"
                )
                if (nx, ny, nz) in visited:
                    continue
                nb_name = b.get(nx, ny, nz)[0]
                if nb_name in INDESTRUCTIBLE_BLOCKS:
                    if nb_name not in door_or_switch:
                        ox, oy, oz = cx + 2 * dx, cy + 2 * dy, cz + 2 * dz
                        assert (
                            MIN_X <= ox <= MAX_X and MIN_Y <= oy <= MAX_Y and MIN_Z <= oz <= MAX_Z
                            and b.get(ox, oy, oz)[0] in INDESTRUCTIBLE_BLOCKS
                        ), f"Single-layer indestructible wall at {(nx, ny, nz)} (backing {(ox, oy, oz)})"
                    continue
                visited.add((nx, ny, nz))
                q.append((nx, ny, nz))
        vault_room_sets[label] = visited
        all_vault_cells.update(visited)

    counts: dict[str, int] = {"NONE": 0, "STORAGE": 0, "ARMORY": 0, "RED": 0, "PURPLE": 0}
    for pos, (name, props, _nbt) in b.cells.items():
        if name in SEARCHABLE_CONTAINERS and props.get("condition") in (None, "stocked"):
            assigned = "NONE"
            for label, cells in vault_room_sets.items():
                if pos in cells:
                    assigned = label
                    break
            counts[assigned] += 1
    assert counts["NONE"] >= 20, f"Need ample exterior containers across 5 levels, got {counts['NONE']}"

    for rpos, _rnbt in readers:
        dists = sorted((max(abs(rpos[0] - dp[0]), abs(rpos[1] - dp[1]), abs(rpos[2] - dp[2])),
                        (rpos[0] - dp[0]) ** 2 + (rpos[1] - dp[1]) ** 2 + (rpos[2] - dp[2]) ** 2, dp)
                       for dp in doors)
        assert dists[0][0] <= 3, f"Keycard reader {rpos} too far from nearest door {dists[0][2]}"
        if len(dists) > 1:
            assert dists[0][1] < dists[1][1], f"Ambiguous reader distance at {rpos}"

    # Stair headroom audit (require >= 3 blocks of air/passable directly above every stair step)
    for (sx, sy, sz), (sname, _sprops, _snbt) in b.cells.items():
        if "stairs" in sname:
            for dy in range(1, 4):
                assert b._is_walkable_space(sx, sy + dy, sz), (
                    f"Insufficient stair headroom above {(sx, sy, sz)} at y={sy + dy} ({b.get(sx, sy + dy, sz)[0]})"
                )

    # Full 2-tall player walkability BFS from North entrance across Surface & all 5 underground levels
    def standable(px: int, py: int, pz: int) -> bool:
        return b._has_support(px, py, pz) and b._is_walkable_space(px, py, pz) and b._is_walkable_space(px, py + 1, pz)

    entrance_seed = (15, 1, 2)
    assert standable(*entrance_seed), f"Bunker entrance seed not standable: {entrance_seed}"
    walked = {entrance_seed}
    wq = deque([entrance_seed])
    while wq:
        cx, cy, cz = wq.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            for dy in (0, 1, -1):
                nx, ny, nz = cx + dx, cy + dy, cz + dz
                if (nx, ny, nz) in walked or not standable(nx, ny, nz):
                    continue
                if dy == 1 and not b._is_walkable_space(cx, cy + 2, cz):
                    continue
                if dy == -1 and not b._is_walkable_space(nx, cy + 1, nz):
                    continue
                walked.add((nx, ny, nz))
                wq.append((nx, ny, nz))

    required_targets = [
        (15, 1, 10),   # Surface Vestibule
        (10, 1, 10),   # Surface Guard Booth
        (21, 1, 10),   # Surface Switchboard
        (16, -8, 27),  # B1 Foyer
        (9, -8, 20),   # B1 Pass Office
        (26, -8, 22),  # B1 Decon Washroom
        (38, -8, 17),  # B1 Triage
        (50, -8, 18),  # B1 Cold Storage
        (45, -8, 42),  # B1 Substation
        (14, -8, 44),  # B1 Vault #1 approach
        (14, -15, 40), # B2 Barracks
        (44, -15, 39), # B2 Canteen
        (44, -15, 23), # B2 Officer Archive
        (44, -15, 10), # B2 Sump Pump
        (11, -15, 10), # B2 Guard Alcove
        (24, -22, 18), # B3 Crypto
        (38, -22, 16), # B3 Med Isolation
        (51, -22, 42), # B3 Quartermaster
        (14, -22, 44), # B3 Vault #2 approach
        (15, -30, 44), # B4 Diesel Power Hall
        (48, -30, 39), # B4 Control Room
        (35, -30, 13), # B4 Vault #3 approach
        (22, -40, 39), # B5 Cryo-Bio Lab
        (44, -40, 18), # B5 Hazmat Bunker
        (11, -40, 53), # B5 Security Control
        (35, -40, 47), # B5 Vault #4 approach
    ]
    for tgt in required_targets:
        assert tgt in walked, f"Bunker target {tgt} is unreachable from {entrance_seed}"
    return counts


def _tile_bounds(tx: int, ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    if ty == 3:
        oy, sy = -2, 18    # Y=-2..15 (ground Y=0 at local y=2 -> ground_level=2)
    elif ty == 2:
        oy, sy = -17, 15   # Y=-17..-3 (B1 & B2)
    elif ty == 1:
        oy, sy = -32, 15   # Y=-32..-18 (B3 & B4)
    else:
        oy, sy = -43, 11   # Y=-43..-33 (B5)
    return tx * 32, oy, tz * 32, 32, sy, 32


def _format_final_state(name: str, props: dict[str, str]) -> str:
    if not props:
        return name
    parts = ",".join(f"{k}={v}" for k, v in sorted(props.items()))
    return f"{name}[{parts}]"


def _write_sparse_nbt(out_path: Path, sx: int, sy: int, sz: int, cells: dict, entities: dict) -> int:
    out_path.parent.mkdir(parents=True, exist_ok=True)
    palette: list[tuple[str, tuple[tuple[str, str], ...]]] = []
    palette_idx: dict[tuple[str, tuple[tuple[str, str], ...]], int] = {}
    blocks = []

    for pos in sorted(cells):
        name, props = cells[pos]
        if name == "minecraft:structure_void" and pos not in entities:
            continue
        key = (name, tuple(sorted(props.items())))
        idx = palette_idx.get(key)
        if idx is None:
            idx = len(palette)
            palette_idx[key] = idx
            palette.append(key)
        entry = {
            "pos": nbt_list(3, [pos[0], pos[1], pos[2]]),
            "state": nbt_int(idx),
        }
        if pos in entities:
            entry["nbt"] = nbt_compound(entities[pos])
        blocks.append(entry)

    palette_tags = []
    for name, prop_items in palette:
        p_tag = {"Name": nbt_string(name)}
        if prop_items:
            p_tag["Properties"] = nbt_compound({k: nbt_string(v) for k, v in prop_items})
        palette_tags.append(p_tag)

    root = {
        "DataVersion": nbt_int(DATA_VERSION),
        "size": nbt_list(3, [sx, sy, sz]),
        "palette": nbt_list(10, palette_tags),
        "blocks": nbt_list(10, blocks),
        "entities": nbt_list(10, []),
    }
    raw = encode_root_compound(root)
    with gzip.GzipFile(filename=out_path, mode="wb", mtime=0) as f:
        f.write(raw)
    return len(blocks)


def _tile_of(x: int, y: int, z: int) -> tuple[int, int, int]:
    if y >= -2:
        ty = 3
    elif y >= -17:
        ty = 2
    elif y >= -32:
        ty = 1
    else:
        ty = 0
    return x // 32, ty, z // 32


def _spawn_markers(b: BunkerWorld) -> dict[str, list[dict]]:
    """The markers by tile, where each tile has them: on a floor, with room to stand."""
    by_tile: dict[str, list[dict]] = {}
    for entry in SPAWN_MARKERS:
        x, y, z = entry[:3]
        data = entry[3] if len(entry) > 3 else None
        assert b.get(x, y, z)[0] == "minecraft:air", f"Spawn marker {(x, y, z)} is not in the air: {b.get(x, y, z)[0]}"
        assert b.get(x, y + 1, z)[0] == "minecraft:air", f"No headroom over spawn marker {(x, y, z)}: {b.get(x, y + 1, z)[0]}"
        floor = b.get(x, y - 1, z)[0]
        assert floor in FULL_CUBE_BLOCKS and floor not in INDESTRUCTIBLE_BLOCKS, f"Spawn marker {(x, y, z)} stands on {floor}"
        tk = _tile_of(x, y, z)
        ox, oy, oz, _, _, _ = _tile_bounds(*tk)
        swap: dict = {"at": [x - ox, y - oy, z - oz], "state": {"Name": "apoc_raid:spawn_marker"}}
        if data:
            swap["nbt"] = data
        by_tile.setdefault(f"tile_{tk[0]}_{tk[1]}_{tk[2]}", []).append(swap)
    return by_tile


def _processors(tile: str, markers: dict[str, list[dict]], ruined: bool) -> str:
    """The processor list a tile's pool uses: the ruin, if it is the ruined one, and its spawn markers, if it has any."""
    if tile not in markers:
        return "apoc_facility:ruined" if ruined else "minecraft:empty"
    return f"apoc_facility:bunker/{tile}" + ("_ruined" if ruined else "")


def _write_processor_lists(markers: dict[str, list[dict]]) -> None:
    PROCESSOR_BASE.mkdir(parents=True, exist_ok=True)
    for f in PROCESSOR_BASE.glob("*.json"):
        f.unlink()
    # Laid out as the hand-written lists are: a line for each block.
    line = lambda d: json.dumps(d, separators=(", ", ": "))
    for tile, swaps_list in sorted(markers.items()):
        swaps = ",\n".join("      " + line(s) for s in swaps_list)
        other_mods = '    {"processor_type": "apoc_facility:other_mods", "blocks": [\n' + swaps + "\n    ]}"
        for ruined in (False, True):
            ruin = "    " + line({"processor_type": "apoc_facility:ruin", "breaches": RUIN_BREACHES}) + ",\n" if ruined else ""
            name = tile + ("_ruined" if ruined else "")
            text = '{\n  "processors": [\n' + ruin + other_mods + "\n  ]\n}\n"
            json.loads(text)
            (PROCESSOR_BASE / f"{name}.json").write_text(text, encoding="utf-8")


def _write_pool(variant: str, pool_name: str, templates: list[str], processors: str, ruined: bool = False) -> None:
    path = POOL_BASE / variant / ("ruined" if ruined else "") / f"{pool_name}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    # Start tile bottom is Y=-2; ground Y=0 sits at local y=2 (ground_level=2).
    kind = (
        {"element_type": "apoc_facility:sunk_pool_element", "ground_level": 2}
        if pool_name == "start"
        else {"element_type": "minecraft:single_pool_element"}
    )
    elements = [
        {
            "weight": 1,
            "element": {
                **kind,
                "location": f"apoc_facility:bunker/{variant}/{tpl}",
                "projection": "rigid",
                "processors": processors,
            },
        }
        for tpl in templates
    ]
    doc = {
        "fallback": "minecraft:empty",
        "elements": elements,
    }
    path.write_text(json.dumps(doc, indent=2) + "\n", encoding="utf-8")


def export_jigsaw_tiles(b: BunkerWorld, variant: str) -> list[dict]:
    active_tiles = [
        (0, 3, 0),
        (0, 2, 0), (1, 2, 0), (0, 2, 1), (1, 2, 1),
        (0, 1, 0), (1, 1, 0), (0, 1, 1), (1, 1, 1),
        (0, 0, 0), (1, 0, 0), (0, 0, 1), (1, 0, 1),
    ]
    raw: dict[tuple[int, int, int], tuple[dict, dict, tuple[int, int, int]]] = {}
    for tk in active_tiles:
        ox, oy, oz, sx, sy, sz = _tile_bounds(*tk)
        raw[tk] = ({}, {}, (sx, sy, sz))

    for (x, y, z), (name, props, be) in b.cells.items():
        tx = x // 32
        tz = z // 32
        if y >= -2:
            ty = 3
        elif y >= -17:
            ty = 2
        elif y >= -32:
            ty = 1
        else:
            ty = 0
        tk = (tx, ty, tz)
        if tk not in raw:
            raise AssertionError(f"Non-void cell {(x, y, z)} ({name}) fell outside active bunker tiles: {tk}")
        ox, oy, oz, sx, sy, sz = _tile_bounds(*tk)
        lx, ly, lz = x - ox, y - oy, z - oz
        raw[tk][0][(lx, ly, lz)] = (name, props)
        if be is not None:
            raw[tk][1][(lx, ly, lz)] = be

    root = (0, 3, 0)
    parent: dict[tuple[int, int, int], tuple[tuple[int, int, int], str] | None] = {root: None}
    q = deque([root])
    order = []
    dirs = [
        ((0, -1, 0), "down"),
        ((1, 0, 0), "east"), ((-1, 0, 0), "west"),
        ((0, 0, 1), "south"), ((0, 0, -1), "north"),
        ((0, 1, 0), "up"),
    ]
    opposite = {"east": "west", "west": "east", "north": "south", "south": "north", "up": "down", "down": "up"}
    while q:
        p = q.popleft()
        order.append(p)
        for (dx, dy, dz), face in dirs:
            n = (p[0] + dx, p[1] + dy, p[2] + dz)
            if n in raw and n not in parent:
                parent[n] = (p, face)
                q.append(n)
    assert len(order) == len(active_tiles), "Unconnected jigsaw tile in bunker spanning tree"

    def find_clean_seam(p_tk, face, c_tk):
        pc, pe, (psx, psy, psz) = raw[p_tk]
        cc, ce, (csx, csy, csz) = raw[c_tk]
        cands = []
        if face == "east":
            for ly in range(1, psy - 1):
                for lz in range(4, 28):
                    cands.append(((31, ly, lz), (0, ly, lz)))
        elif face == "west":
            for ly in range(1, psy - 1):
                for lz in range(4, 28):
                    cands.append(((0, ly, lz), (31, ly, lz)))
        elif face == "south":
            for ly in range(1, psy - 1):
                for lx in range(4, 28):
                    cands.append(((lx, ly, 31), (lx, ly, 0)))
        elif face == "north":
            for ly in range(1, psy - 1):
                for lx in range(4, 28):
                    cands.append(((lx, ly, 0), (lx, ly, 31)))
        elif face == "down":
            for lx in range(6, 26):
                for lz in range(6, 26):
                    cands.append(((lx, 0, lz), (lx, csy - 1, lz)))
        for prefer_air in (True, False):
            for ppos, cpos in cands:
                if ppos in pe or cpos in ce:
                    continue
                pname = pc.get(ppos, ("minecraft:structure_void", {}))[0]
                cname = cc.get(cpos, ("minecraft:structure_void", {}))[0]
                if pname == "minecraft:structure_void" or cname == "minecraft:structure_void":
                    continue
                if "stairs" in pname or "stairs" in cname or pname in INDESTRUCTIBLE_BLOCKS or cname in INDESTRUCTIBLE_BLOCKS:
                    continue
                if prefer_air and (pname != "minecraft:air" or cname != "minecraft:air"):
                    continue
                return ppos, cpos
        raise AssertionError(f"No clean BE-free seam cell between {p_tk} -> {c_tk} ({face})")

    def put_jigsaw(cells_d, entities_d, pos, front, name, target, pool):
        old_name, old_props = cells_d.get(pos, ("minecraft:structure_void", {}))
        assert pos not in entities_d, f"Jigsaw overwriting block entity at {pos}"
        orientation = front + ("_north" if front in ("up", "down") else "_up")
        cells_d[pos] = ("minecraft:jigsaw", {"orientation": orientation})
        entities_d[pos] = {
            "id": "minecraft:jigsaw",
            "name": f"apoc_facility:{name}",
            "target": target if ":" in target else f"apoc_facility:{target}",
            "pool": "minecraft:empty" if pool == "empty" else f"apoc_facility:bunker/{variant}/{pool}",
            "joint": "aligned",
            "final_state": _format_final_state(old_name, old_props),
        }

    for child, rel in parent.items():
        if rel is None:
            continue
        par, face = rel
        cname = f"tile_{child[0]}_{child[1]}_{child[2]}"
        ppos, cpos = find_clean_seam(par, face, child)
        put_jigsaw(raw[par][0], raw[par][1], ppos, face, f"out_{cname}", f"in_{cname}", cname)
        put_jigsaw(raw[child][0], raw[child][1], cpos, opposite[face], f"in_{cname}", "none", "empty")

    # Root anchor at local (15, 2, 15) = global (15, 0, 15) flush at Y=0 concrete floor under stairwell head
    put_jigsaw(raw[root][0], raw[root][1], (15, 2, 15), "up", "bunker_anchor", "none", "empty")

    markers = _spawn_markers(b)
    for tile, swaps_list in markers.items():
        tk = tuple(int(n) for n in tile.split("_")[1:])
        for swap in swaps_list:
            p = tuple(swap["at"])
            assert raw[tk][0].get(p, ("minecraft:structure_void", {}))[0] == "minecraft:air", f"Spawn marker {tile} {p} is not air in the tile"

    out_dir = STRUCT_BASE / variant
    pool_dir = POOL_BASE / variant
    if out_dir.exists():
        for f in out_dir.glob("*.nbt"):
            f.unlink()
    for d in (pool_dir, pool_dir / "ruined"):
        if d.exists():
            for f in d.glob("*.json"):
                f.unlink()

    # Each pool twice: as built, and ruined. The structure picks one or the other for all of them at once (its
    # pool_aliases), so a bunker is whole or a ruin throughout.
    meta = []
    for tk in order:
        cells_d, ent_d, (sx, sy, sz) = raw[tk]
        tname = f"tile_{tk[0]}_{tk[1]}_{tk[2]}"
        n_blocks = _write_sparse_nbt(out_dir / f"{tname}.nbt", sx, sy, sz, cells_d, ent_d)
        for ruined in (False, True):
            _write_pool(variant, tname, [tname], _processors(tname, markers, ruined), ruined)
        ox, oy, oz, _, _, _ = _tile_bounds(*tk)
        meta.append({"tile": tname, "offset": [ox, oy, oz], "size": [sx, sy, sz], "blocks": n_blocks})
    for ruined in (False, True):
        _write_pool(variant, "start", ["tile_0_3_0"], _processors("tile_0_3_0", markers, ruined), ruined)
    return meta


def main() -> None:
    for variant in ("woodland", "desert"):
        world, tiles, counts = build_variant(variant)
        total = sum(m["blocks"] for m in tiles)
        print(f"Wrote {variant}: {len(tiles)} jigsaw tiles, {total} total non-void blocks. Containers={counts}")
    # The two have one plan, so the markers are in the same places and both use the same lists.
    _write_processor_lists(_spawn_markers(world))


if __name__ == "__main__":
    main()
