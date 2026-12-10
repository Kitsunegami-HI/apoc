"""Generates Structure #7: Soviet-Style Multi-Level Underground Bunker (Woodland + Desert, 13 Jigsaw tiles).

Architecture (64 x 59 x 64 across 4 vertical tiers, X=0..63, Y=-43..15, Z=0..63):
- Surface Entry Blockhouse & Vertical Spiral Shaft (ty=3, tile_0_3_0, Y=-11..15):
  Camouflaged concrete pavilion with reinforced blast hood, radio post, barred freight core,
  perimetral fortifications (sandbags, jersey barriers, hedgehogs, razor wire), ZERO HMG/mortar.
- Level B1 (ty=2, 4 tiles, Y=-21..-12, walk Y=-18):
  Narrow 3-wide ribbed Soviet spine corridors, Blast Checkpoint, NBC Decontamination,
  Duty Officer Room, Garrison Barracks, Field Infirmary, Canteen & Kitchen,
  Vault #1 (Food & Ration Reserve, armory_grate_door + key apoc_facility:military_storage),
  Quartermaster & Air Filtration, B1->B2 U-turn staircase.
- Level B2 (ty=1, 4 tiles, Y=-31..-22, walk Y=-28):
  Diesel Generator Hall & Fuel Depot, Large Underground Warehouse, Tactical War Room,
  Gunsmith Maintenance Bay, Vault #2 (Heavy Weapons Armory, vault_steel_door + key apoc_facility:military_armory),
  B2->B3 U-turn staircase.
- Level B3 (ty=0, 4 tiles, Y=-43..-32, walk Y=-40, 8-block vault height):
  Deep Security Checkpoint, Hazmat Prep & Observation Gallery,
  Vault #3 (Bunker Core, blast_airlock_door + Red Keycard apoc_facility:bunker_core),
  Vault #4 (Deep Magitech Containment, blast_airlock_door + Purple Keycard apoc_facility:magitech_containment).
"""
from __future__ import annotations

from collections import deque
import gzip
import json
from pathlib import Path
from nbt_writer import (
    DATA_VERSION,
    FORBIDDEN_BLOCKS,
    INDESTRUCTIBLE_BLOCKS,
    NON_COLLIDING_PASSABLE,
    OPEN_DELTA,
    THEMES,
    encode_root_compound,
    nbt_compound,
    nbt_int,
    nbt_list,
    nbt_string,
)

ROOT = Path(__file__).resolve().parents[2]
STRUCT_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/bunker"
POOL_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/bunker"

MIN_X, MAX_X = 0, 63
MIN_Y, MAX_Y = -43, 15
MIN_Z, MAX_Z = 0, 63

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
        pane_blocks = {"apoc_facility:wire_mesh_fence", "minecraft:iron_bars"}
        fence_blocks = {"minecraft:spruce_fence", "minecraft:birch_fence", "minecraft:oak_fence"}
        wall_blocks = {"apoc_facility:weathered_concrete_wall", "minecraft:sandstone_wall"}
        solid_blocks = {
            "apoc_facility:weathered_concrete",
            "apoc_facility:reinforced_bunker_concrete",
            "apoc_facility:reinforced_armor_lining",
            "apoc_facility:reinforced_floor_plate",
            "apoc_facility:reinforced_ceiling_beam",
            "apoc_facility:reinforced_door_frame",
            "apoc_facility:reinforced_viewport",
            "apoc_facility:reinforced_vent_seal",
            "apoc_facility:gabion_barrier",
            "apoc_facility:warning_block",
            "apoc_facility:vent_duct",
            "minecraft:gray_concrete",
            "minecraft:light_gray_concrete",
            "minecraft:smooth_sandstone",
            "minecraft:sandstone",
            "minecraft:cut_sandstone",
            "minecraft:cobblestone",
            "minecraft:polished_deepslate",
            "minecraft:deepslate_bricks",
        }
        dirs = (("north", 0, -1), ("east", 1, 0), ("south", 0, 1), ("west", -1, 0))

        def nb_name(px: int, py: int, pz: int) -> str:
            if not (MIN_X <= px <= MAX_X and MIN_Y <= py <= MAX_Y and MIN_Z <= pz <= MAX_Z):
                return "minecraft:structure_void"
            return self.get(px, py, pz)[0]

        for (x, y, z), (name, props, nbt) in list(self.cells.items()):
            if name in pane_blocks:
                new_props = dict(props)
                new_props["waterlogged"] = new_props.get("waterlogged", "false")
                for dname, dx, dz in dirs:
                    nb = nb_name(x + dx, y, z + dz)
                    new_props[dname] = "true" if (nb in pane_blocks or nb in solid_blocks or nb in wall_blocks) else "false"
                self.cells[(x, y, z)] = (name, new_props, nbt)
            elif name in fence_blocks:
                new_props = dict(props)
                new_props["waterlogged"] = new_props.get("waterlogged", "false")
                for dname, dx, dz in dirs:
                    nb = nb_name(x + dx, y, z + dz)
                    new_props[dname] = "true" if (nb in fence_blocks or nb in solid_blocks or nb in wall_blocks) else "false"
                self.cells[(x, y, z)] = (name, new_props, nbt)
            elif name in wall_blocks:
                new_props = dict(props)
                new_props["waterlogged"] = new_props.get("waterlogged", "false")
                above = nb_name(x, y + 1, z)
                conn = {}
                for dname, dx, dz in dirs:
                    nb = nb_name(x + dx, y, z + dz)
                    connects = nb in wall_blocks or nb in pane_blocks or nb in solid_blocks
                    if not connects:
                        conn[dname] = "none"
                    else:
                        above_is_solid = above in solid_blocks or above in wall_blocks
                        conn[dname] = "tall" if above_is_solid else "low"
                straight_ns = conn["north"] != "none" and conn["south"] != "none" and conn["east"] == "none" and conn["west"] == "none"
                straight_ew = conn["east"] != "none" and conn["west"] != "none" and conn["north"] == "none" and conn["south"] == "none"
                up_needed = not (above in ("minecraft:air", "minecraft:structure_void") and (straight_ns or straight_ew))
                new_props["up"] = "true" if up_needed else "false"
                new_props.update(conn)
                self.cells[(x, y, z)] = (name, new_props, nbt)

    def _is_walkable_space(self, x: int, y: int, z: int) -> bool:
        if not (MIN_X <= x <= MAX_X and MIN_Y <= y <= MAX_Y and MIN_Z <= z <= MAX_Z):
            return False
        name, props, _ = self.get(x, y, z)
        if name in NON_COLLIDING_PASSABLE:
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

    stair_n = {"facing": "north", "half": "bottom", "shape": "straight"}
    stair_s = {"facing": "south", "half": "bottom", "shape": "straight"}
    stair_e = {"facing": "east", "half": "bottom", "shape": "straight"}
    stair_w = {"facing": "west", "half": "bottom", "shape": "straight"}
    sub_wall = t["wall_accent"]

    # ==============================================================================================================
    # 1. Surface Entry Blockhouse & Perimeter (tile_0_3_0: X=0..31, Y=-11..15, Z=0..31, Y=0 ground flush)
    # ==============================================================================================================
    # Buried foundation apron + full 11-block skirt beneath blockhouse so slopes never expose air gaps
    b.fill(7, -11, 7, 24, -1, 24, "apoc_facility:weathered_concrete")
    b.fill(11, -3, 2, 19, -1, 6, "apoc_facility:weathered_concrete")
    for z in range(1, 7):
        for x in range(12, 19):
            b.set(x, 0, z, "minecraft:gray_concrete" if 13 <= x <= 17 else t["path_edge"])
    b.clear_air(11, 1, 1, 19, 10, 6)

    # Surface concrete entry blockhouse X=7..24, Y=0..6, Z=7..24
    b.fill(7, 0, 7, 24, 0, 24, "minecraft:gray_concrete")
    b.fill(7, 1, 7, 24, 6, 24, "apoc_facility:weathered_concrete")
    b.clear_air(8, 1, 8, 23, 4, 23)
    for cx, cz in ((7, 7), (24, 7), (7, 24), (24, 24)):
        b.fill(cx, 1, cz, cx, 6, cz, "minecraft:gray_concrete")
    # Sloped concrete blast hood over North doorway (X=13..17, Z=6..7) + sally checkpoint
    b.fill(13, 4, 6, 17, 5, 7, "apoc_facility:weathered_concrete")
    b.clear_air(14, 1, 7, 16, 3, 7)
    b.set(13, 3, 6, "apoc_facility:emergency_beacon", {"facing": "north", "state": "on"})
    b.set(17, 3, 6, "apoc_facility:emergency_beacon", {"facing": "north", "state": "on"})
    b.set(15, 4, 6, "apoc_facility:military_sign", {"facing": "north", "symbol": "radiation"})
    b.set(14, 4, 6, "apoc_facility:security_camera", {"facing": "north", "state": "on"})

    # Surface perimeter defenses round entry pavilion (NO HMG / NO Mortar)
    for x in (8, 9, 10, 11, 19, 20, 21, 22):
        b.set(x, 1, 5, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    for x in (6, 25):
        b.fill(x, 1, 6, x, 2, 6, "apoc_facility:gabion_barrier", {"facing": "north"})
    b.set(12, 1, 3, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(18, 1, 3, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(12, 1, 5, "apoc_facility:jersey_barrier", {"facing": "north"})
    b.set(18, 1, 5, "apoc_facility:jersey_barrier", {"facing": "north"})
    b.set(13, 1, 2, "apoc_facility:warning_post", {"facing": "north"})
    b.set(17, 1, 2, "apoc_facility:warning_post", {"facing": "north"})
    for rx in (7, 8, 9, 21, 22, 23):
        b.set(rx, 1, 4, "apoc_facility:razor_wire", {"facing": "north"})

    # Camouflage canopy & brutalist comms mast atop surface roof (X=8..23, Y=7..15, Z=8..23)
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
    b.set(15, 7, 8, "apoc_facility:floodlight", {"facing": "north", "state": "on"})

    # Guard post room inside North-West & North-East of entry pavilion (Y=1 walk surface)
    b.set(9, 1, 8, "apoc_facility:radio_station", {"facing": "south", "state": "on"})
    b.set(10, 1, 8, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    b.set(9, 1, 10, "apoc_facility:folding_chair", {"facing": "north"})
    b.set(8, 1, 12, "apoc_facility:steel_footlocker", {"facing": "east"})           # unlocked container #1
    b.set(23, 1, 9, "apoc_facility:tall_locker_bottom", {"facing": "west"})          # unlocked container #2
    b.set(23, 2, 9, "apoc_facility:tall_locker_top", {"facing": "west"})
    b.set(21, 2, 8, "apoc_facility:military_bulletin_board", {"facing": "south"})
    b.set(22, 1, 8, "apoc_facility:fire_extinguisher", {"facing": "south"})
    b.set(9, 4, 9, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(21, 4, 10, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(15, 4, 8, "apoc_facility:exit_sign", {"facing": "south", "state": "on"})
    b.set(15, 4, 22, "apoc_facility:vent_duct", {"facing": "north"})

    # ==============================================================================================================
    # 2. Monolithic 2-Layer Indestructible Subterranean Hull (X=0..63, Y=-43..-12, Z=0..63)
    # ==============================================================================================================
    # Outer shell concrete across the entire subterranean cuboid, then structural floors separating tiers
    b.fill(0, -43, 0, 63, -12, 63, "apoc_facility:reinforced_bunker_concrete")
    # Inner 2nd lining layer on outer perimeter walls & ceilings/floors of subterranean hull
    b.fill(1, -42, 1, 62, -13, 62, "apoc_facility:reinforced_armor_lining")
    # Inter-tier structural concrete interiors carved tier by tier below

    # ==============================================================================================================
    # 3. Pre-carve B1 structural shell + Shaft Collar, then carve Continuous Entry Spiral Shaft (Y=1 down to -18)
    # ==============================================================================================================
    b.fill(2, -19, 2, 61, -19, 61, "apoc_facility:weathered_concrete")
    b.fill(2, -18, 2, 61, -14, 61, "apoc_facility:weathered_concrete")

    # Reinforce shaft collar Y=-19..0 around X=10..21, Z=10..21 (open East at B1 level only at X=20..21, Z=12..13, Y=-18..-16)
    b.fill(10, -19, 10, 21, -1, 21, "apoc_facility:reinforced_bunker_concrete")
    b.fill(11, -19, 11, 20, 0, 20, "apoc_facility:reinforced_armor_lining")
    b.clear_air(12, -18, 12, 19, 4, 19)
    b.fill(12, -19, 12, 19, -19, 19, "apoc_facility:reinforced_floor_plate")
    b.fill(14, -18, 14, 17, 3, 17, "minecraft:iron_bars")
    b.fill(15, -18, 15, 16, 3, 16, "minecraft:air")
    b.set(15, -18, 15, "apoc_facility:metal_catwalk", {"facing": "north"})
    b.set(16, -18, 15, "apoc_facility:metal_catwalk", {"facing": "north"})
    b.set(15, -18, 16, "apoc_facility:metal_catwalk", {"facing": "north"})
    b.set(16, -18, 16, "apoc_facility:metal_catwalk", {"facing": "north"})
    b.fill(15, -17, 15, 16, 3, 16, "minecraft:chain", {"axis": "y"})
    # North-West entry archway from guard room Y=1 into stair landing (12..13, 1, 12..13)
    b.clear_air(12, 1, 10, 13, 4, 11)
    b.fill(12, 0, 12, 13, 0, 13, "apoc_facility:weathered_concrete")
    b.set(14, 0, 11, "apoc_facility:exit_sign", {"facing": "west", "state": "on"})
    b.set(13, 3, 10, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    # 19-step wide spiral concrete flight from feet Y=1 down to B1 feet Y=-18 (stairs at Y=feet-1):
    # Flight A (North Z=12..13, Eastbound X=14..17: feet 0..-3 -> stairs at -1..-4)
    for i, sx in enumerate((14, 15, 16, 17)):
        st_y = -1 - i
        b.fill(sx, st_y, 12, sx, st_y, 13, "apoc_facility:weathered_concrete_stairs", stair_w)
    b.fill(18, -4, 12, 19, -4, 13, "apoc_facility:weathered_concrete")
    # Flight B (East X=18..19, Southbound Z=14..17: feet -4..-7 -> stairs at -5..-8)
    for i, sz in enumerate((14, 15, 16, 17)):
        st_y = -5 - i
        b.fill(18, st_y, sz, 19, st_y, sz, "apoc_facility:weathered_concrete_stairs", stair_n)
    b.fill(18, -8, 18, 19, -8, 19, "apoc_facility:weathered_concrete")
    # Flight C (South Z=18..19, Westbound X=17..14: feet -8..-11 -> stairs at -9..-12)
    for i, sx in enumerate((17, 16, 15, 14)):
        st_y = -9 - i
        b.fill(sx, st_y, 18, sx, st_y, 19, "apoc_facility:weathered_concrete_stairs", stair_e)
    b.fill(12, -12, 18, 13, -12, 19, "apoc_facility:weathered_concrete")
    # Flight D (West X=12..13, Northbound Z=17..14: feet -12..-15 -> stairs at -13..-16)
    for i, sz in enumerate((17, 16, 15, 14)):
        st_y = -13 - i
        b.fill(12, st_y, sz, 13, st_y, sz, "apoc_facility:weathered_concrete_stairs", stair_s)
    b.fill(12, -16, 12, 13, -16, 13, "apoc_facility:weathered_concrete")
    # Flight E (North Z=12..13, X=14..16: feet -16..-18 -> stairs at -17, -18, bottom landing X=16..19)
    b.fill(14, -17, 12, 14, -17, 13, "apoc_facility:weathered_concrete_stairs", stair_w)
    b.fill(15, -18, 12, 15, -18, 13, "apoc_facility:weathered_concrete_stairs", stair_w)
    # Landing lamps in shaft walls
    for ly in (-2, -8, -14):
        b.set(19, ly, 15, "apoc_facility:industrial_lamp", {"facing": "west", "state": "on"})
        b.set(12, ly, 16, "apoc_facility:emergency_beacon", {"facing": "east", "state": "on"})
    # East exit archway from shaft into B1 checkpoint
    b.clear_air(20, -18, 12, 21, -16, 13)

    # ==============================================================================================================
    # 4. LEVEL B1 (Y=-21..-12, floor Y=-19, walk Y=-18, ceiling Y=-14/-13)
    # ==============================================================================================================

    # --- B1 Spine Corridors (narrow 3-wide Soviet brutalist corridors) ---
    # N-S Spine along X=29..31 (tile seam 31<->32 sits right beside E-W connectors!) -> let's span X=14..16 Z=22..45 & X=29..32 Z=14..35 & Z=15..17 X=20..56
    b.clear_air(22, -18, 15, 58, -14, 17)   # North main E-W corridor (passes cleanly across X=31<->32 at Z=15..17)
    b.clear_air(22, -18, 11, 29, -14, 18)   # B1 Reception & Blast Checkpoint hall
    b.clear_air(14, -18, 18, 16, -14, 46)   # West N-S narrow spine corridor (crosses Z=31<->32 cleanly at X=14..16 -> straight to Food Reserve!)
    b.clear_air(15, -18, 33, 56, -14, 35)   # South E-W narrow spine corridor (crosses X=31<->32 cleanly at Z=33..35 -> SE Stairwell!)
    b.clear_air(45, -18, 16, 47, -14, 35)   # East N-S connector corridor (crosses Z=31<->32 at X=45..47)

    # B1 Ribbed Archway Pillars & Ducts every 4 blocks along main corridors
    for ax in (24, 30, 36, 42, 48, 54):
        b.set(ax, -14, 15, "apoc_facility:vent_duct", {"facing": "north"})
        b.set(ax, -14, 17, "apoc_facility:vent_duct", {"facing": "south"})
        b.set(ax, -14, 16, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    for az in (20, 26, 32, 38, 44):
        b.set(14, -14, az, "apoc_facility:vent_duct", {"facing": "west"})
        b.set(16, -14, az, "apoc_facility:vent_duct", {"facing": "east"})
        b.set(15, -14, az, "apoc_facility:industrial_lamp", {"facing": "west", "state": "on"})
    for ax in (18, 25, 32, 39, 46, 52):
        b.set(ax, -14, 33, "apoc_facility:vent_duct", {"facing": "north"})
        b.set(ax, -14, 35, "apoc_facility:vent_duct", {"facing": "south"})
        b.set(ax, -14, 34, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    for az in (21, 27, 31):
        b.set(46, -14, az, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 Checkpoint Room (tile_0_2_0, X=22..29, Z=11..18) + NBC Decontamination (X=3..9, Z=11..28) + Duty Officer (X=18..29, Z=3..10)
    b.clear_air(20, -18, 12, 23, -15, 13)
    b.set(24, -18, 12, "apoc_facility:ballistic_shield_wall", {"facing": "west"})
    b.set(24, -18, 13, "apoc_facility:sandbag", {"facing": "west", "layers": "2", "damaged": "false"})
    b.set(22, -16, 11, "apoc_facility:exit_sign", {"facing": "south", "state": "on"})
    b.set(28, -16, 15, "apoc_facility:military_sign", {"facing": "west", "symbol": "hazard"})
    b.set(28, -18, 11, "apoc_facility:fire_extinguisher", {"facing": "south"})

    # B1 NBC Decontamination (X=3..9, Z=12..28) connected to spine at X=14 via narrow passage Z=24..25
    b.clear_air(3, -18, 12, 9, -14, 28)
    b.clear_air(10, -18, 24, 13, -16, 25)
    b.set(3, -18, 13, "apoc_facility:hazmat_rack", {"facing": "east"})
    b.set(3, -18, 15, "apoc_facility:hazmat_rack", {"facing": "east"})
    b.set(3, -18, 18, "apoc_facility:barracks_washbasin", {"facing": "east"})
    b.set(3, -18, 20, "apoc_facility:barracks_washbasin", {"facing": "east"})
    b.set(8, -18, 13, "apoc_facility:autoclave_sterilizer", {"facing": "west"})
    b.set(9, -16, 15, "apoc_facility:exhaust_fan", {"facing": "west", "state": "off"})
    b.set(6, -18, 27, "apoc_facility:water_jerrycan", {"facing": "north"})
    b.set(4, -16, 24, "apoc_facility:military_sign", {"facing": "east", "symbol": "radiation"})
    b.set(6, -14, 16, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(6, -14, 23, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 Duty Officer & Comms Post (tile_0_2_0, X=18..29, Z=3..10, door South to checkpoint at X=25..26, Z=10)
    b.clear_air(18, -18, 3, 29, -14, 9)
    b.clear_air(25, -18, 10, 26, -16, 10)
    b.set(18, -18, 3, "apoc_facility:radio_station", {"facing": "east", "state": "on"})
    b.set(18, -18, 5, "apoc_facility:rugged_terminal", {"facing": "east", "state": "on"})
    b.set(22, -18, 5, "apoc_facility:folding_table", {"facing": "north"})
    b.set(22, -18, 6, "apoc_facility:folding_chair", {"facing": "north"})
    b.set(28, -18, 4, "apoc_facility:steel_wardrobe", {"facing": "west"})               # unlocked container #3
    b.set(24, -17, 3, "apoc_facility:briefing_board", {"facing": "south"})
    b.set(23, -14, 6, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 Garrison Barracks (tile_1_2_0, X=34..43, Z=3..13, open South to N E-W corridor at X=38..39)
    b.clear_air(34, -18, 3, 43, -14, 13)
    b.clear_air(38, -18, 14, 39, -16, 14)
    for bz in (3, 7, 11):
        b.set(34, -18, bz, "apoc_facility:bunk_bed_frame", {"facing": "east"})
    b.set(34, -18, 5, "apoc_facility:steel_footlocker", {"facing": "east"})           # unlocked container #4
    b.set(34, -18, 9, "apoc_facility:sleeping_bag", {"facing": "east"})
    b.set(42, -18, 4, "apoc_facility:tall_locker_bottom", {"facing": "west"})         # unlocked container #5
    b.set(42, -17, 4, "apoc_facility:tall_locker_top", {"facing": "west"})
    b.set(43, -18, 7, "apoc_facility:barracks_washbasin", {"facing": "west"})
    b.set(43, -18, 9, "apoc_facility:barracks_toilet", {"facing": "west"})
    b.set(38, -14, 7, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 Field Infirmary (tile_1_2_0, X=49..60, Z=3..29, West doorway into East N-S connector at Z=20..21)
    b.clear_air(49, -18, 3, 60, -14, 29)
    b.clear_air(48, -18, 20, 48, -16, 21)
    b.set(55, -18, 6, "apoc_facility:military_hospital_bed_head", {"facing": "west"})
    b.set(54, -18, 6, "apoc_facility:military_hospital_bed_foot", {"facing": "west"})
    b.set(55, -18, 10, "apoc_facility:military_hospital_bed_head", {"facing": "west"})
    b.set(54, -18, 10, "apoc_facility:military_hospital_bed_foot", {"facing": "west"})
    b.set(53, -18, 8, "apoc_facility:medical_screen", {"facing": "north"})
    b.set(54, -18, 16, "apoc_facility:field_operating_table", {"facing": "north"})
    b.set(54, -14, 16, "apoc_facility:surgical_lamp", {"facing": "north", "state": "on"})
    b.set(56, -18, 16, "apoc_facility:vital_monitor", {"facing": "west", "state": "on"})
    b.set(52, -18, 16, "apoc_facility:iv_stand", {"facing": "east"})
    b.set(59, -18, 4, "apoc_facility:medicine_cabinet", {"facing": "south"})          # unlocked container #6
    b.set(59, -18, 27, "apoc_facility:first_aid_kit", {"facing": "north"})            # unlocked container #7
    b.set(57, -18, 27, "apoc_facility:autoclave_sterilizer", {"facing": "north"})
    b.set(51, -14, 8, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(51, -14, 24, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 Canteen & Kitchen (tile_0_2_1, X=3..29, Z=36..44, open North from S E-W spine)
    b.clear_air(3, -18, 36, 29, -14, 45)
    for cx in (6, 7, 10, 11):
        b.set(cx, -18, 38, "apoc_facility:mess_table", {"facing": "north"})
        b.set(cx, -18, 39, "apoc_facility:mess_bench", {"facing": "north"})
    b.set(3, -18, 43, "apoc_facility:field_stove", {"facing": "east", "state": "on"})
    b.set(3, -18, 44, "apoc_facility:water_dispenser_military", {"facing": "east"})
    b.fill(5, -18, 44, 8, -18, 44, "apoc_facility:canteen_counter", {"facing": "north"})
    b.set(9, -18, 44, "apoc_facility:ration_box", {"facing": "north"})                # unlocked container #8
    b.set(22, -18, 38, "apoc_facility:folding_table", {"facing": "north"})
    b.set(25, -18, 43, "apoc_facility:supply_pallet", {"facing": "north"})
    b.set(7, -14, 40, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(21, -14, 40, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 VAULT #1: Cold Food & Ration Reserve (strictly inside tile_0_2_1: X=3..27, Y=-20..-12, Z=47..60)
    b.build_locked_vault(3, -20, 47, 27, -12, 60)
    b.clear_air(15, -18, 46, 15, -17, 47)
    b.set(14, -18, 48, "apoc_facility:reinforced_door_frame")
    b.set(14, -17, 48, "apoc_facility:reinforced_door_frame")
    b.set(16, -18, 48, "apoc_facility:reinforced_door_frame")
    b.set(16, -17, 48, "apoc_facility:reinforced_door_frame")
    b.set(15, -16, 48, "apoc_facility:reinforced_door_frame")
    b.place_door(15, -18, 48, "apoc_facility:armory_grate_door", "north", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    b.set(14, -17, 49, "apoc_facility:emergency_exit_button", {"facing": "south", "powered": "false"})
    # Interior food racks, pallets, cooling fans & stocked ration boxes
    for fx in (5, 7, 10, 12, 18, 21, 24):
        b.set(fx, -18, 57, "apoc_facility:industrial_shelf", {"facing": "north", "condition": "stocked"})  # incl. searchable inside
    b.set(6, -18, 51, "apoc_facility:ration_box", {"facing": "east"})                 # locked container #9
    b.set(6, -18, 53, "apoc_facility:ration_box", {"facing": "east"})                 # locked container #10
    b.set(24, -18, 51, "apoc_facility:supply_pallet", {"facing": "west"})
    b.set(24, -18, 53, "apoc_facility:water_jerrycan", {"facing": "west"})
    b.set(20, -18, 51, "apoc_facility:equipment_crate", {"facing": "north"})          # locked container #11
    b.set(15, -18, 56, "apoc_facility:transit_case", {"facing": "north"})             # locked container #12
    b.set(26, -16, 53, "apoc_facility:reinforced_vent_seal", {"facing": "west"})
    b.set(8, -14, 53, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(15, -14, 53, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(22, -14, 53, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B1 SE Quartermaster + Air Filtration (tile_1_2_1) + B1->B2 Stairwell (X=48..57, Z=37..44)
    b.clear_air(34, -18, 49, 46, -14, 59)
    b.clear_air(39, -18, 36, 41, -16, 48)
    b.set(34, -18, 50, "apoc_facility:oil_drum", {"facing": "east"})
    b.set(34, -18, 52, "apoc_facility:oil_drum", {"facing": "east"})
    b.set(45, -18, 55, "apoc_facility:exhaust_fan", {"facing": "west", "state": "off"})
    b.set(45, -17, 50, "apoc_facility:electric_breaker", {"facing": "west", "state": "on"})
    b.set(36, -18, 58, "apoc_facility:transit_case", {"facing": "north"})             # unlocked container #13
    b.set(40, -14, 54, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # ==============================================================================================================
    # 5. LEVEL B2 (Y=-31..-22, floor Y=-29, walk Y=-28, ceiling Y=-24/-23)
    # ==============================================================================================================
    b.fill(2, -29, 2, 61, -29, 61, "apoc_facility:weathered_concrete")
    b.fill(2, -28, 2, 61, -24, 61, "apoc_facility:weathered_concrete")

    # Staircase #2 (B1 -> B2 U-turn inside tile_1_2_1 -> tile_1_1_1: X=47..58, Z=38..43)
    # Top approach from B1 S corridor (47..48, -18, 36..39) -> Eastbound 5 steps -> Landing (54..55, -23) -> Westbound 5 steps -> Bottom landing (47..48, -28, 41..42)
    b.clear_air(47, -18, 36, 48, -14, 37)
    b.clear_air(47, -28, 38, 56, -14, 43)
    b.fill(47, -19, 38, 48, -19, 39, "apoc_facility:weathered_concrete")
    for i, sx in enumerate((49, 50, 51, 52, 53)):
        st_y = -19 - i
        b.fill(sx, st_y, 38, sx, st_y, 39, "apoc_facility:weathered_concrete_stairs", stair_w)
    b.fill(54, -24, 38, 55, -24, 42, "apoc_facility:weathered_concrete")
    b.fill(49, -24, 40, 53, -15, 40, "apoc_facility:weathered_concrete")            # divider wall leaving clean >6 headroom on both lanes!
    for i, sx in enumerate((53, 52, 51, 50, 49)):
        st_y = -24 - i
        b.fill(sx, st_y, 41, sx, st_y, 42, "apoc_facility:weathered_concrete_stairs", stair_e)
    b.fill(47, -29, 41, 48, -29, 42, "apoc_facility:weathered_concrete")
    b.set(47, -16, 38, "apoc_facility:exit_sign", {"facing": "west", "state": "on"})
    b.set(55, -20, 40, "apoc_facility:industrial_lamp", {"facing": "west", "state": "on"})
    b.set(48, -24, 41, "apoc_facility:industrial_lamp", {"facing": "east", "state": "on"})

    # --- B2 Spine Corridors (cross seams cleanly at X=31<->32 Z=34..36, Z=31<->32 X=45..47, Z=31<->32 X=22..24, X=31<->32 Z=15..17) ---
    b.clear_air(14, -28, 34, 48, -24, 36)   # South E-W B2 corridor (joins stair bottom landing X=47..48, Z=41..42 via Z=37..42!)
    b.clear_air(46, -28, 37, 48, -26, 42)   # Join B1->B2 bottom landing cleanly into SE Diesel Hall & S E-W corridor
    b.clear_air(45, -28, 15, 47, -24, 36)   # East N-S corridor straight North into Large Underground Warehouse!
    b.clear_air(22, -28, 15, 24, -24, 36)   # West N-S corridor North into Gunsmith Maintenance & B2->B3 stairwell
    b.clear_air(24, -28, 15, 45, -24, 17)   # North E-W connector corridor

    for ax in (18, 25, 32, 39, 46):
        b.set(ax, -24, 35, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
        b.set(ax, -24, 16, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    for az in (20, 26, 31):
        b.set(23, -24, az, "apoc_facility:industrial_lamp", {"facing": "east", "state": "on"})
        b.set(46, -24, az, "apoc_facility:industrial_lamp", {"facing": "west", "state": "on"})

    # B2 SE: Diesel Generator & Fuel Power Hall (tile_1_1_1, X=34..59, Z=45..60, connected at X=41..46, Z=37..44)
    b.clear_air(34, -28, 45, 59, -24, 60)
    b.clear_air(41, -28, 37, 46, -24, 44)
    b.set(36, -28, 52, "apoc_facility:trailer_generator", {"facing": "east", "state": "on"})
    b.set(36, -28, 56, "apoc_facility:trailer_generator", {"facing": "east", "state": "on"})
    b.set(42, -28, 56, "apoc_facility:field_generator", {"facing": "north", "state": "on"})
    for ox in (52, 54, 56, 58):
        b.set(ox, -28, 58, "apoc_facility:oil_drum", {"facing": "north"})
        b.set(ox, -28, 55, "apoc_facility:fuel_jerrycan", {"facing": "north"})
    b.set(59, -27, 50, "apoc_facility:electric_breaker", {"facing": "west", "state": "on"})
    b.set(59, -27, 48, "apoc_facility:electric_breaker", {"facing": "west", "state": "on"})
    b.set(40, -28, 48, "apoc_facility:floodlight", {"facing": "south", "state": "on"})
    b.set(44, -24, 52, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(54, -24, 52, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B2 NE: Large Underground Warehouse (地下仓库, tile_1_1_0, X=35..60, Z=3..29)
    b.clear_air(35, -28, 3, 60, -24, 29)
    b.clear_air(45, -28, 29, 47, -25, 30)   # wide warehouse doorway off East N-S spine
    # Soviet high-density logistics shelf rows with clear 2-wide walkable aisles (X=38..39, X=46..47, X=54..55)
    # Looted: one shelf in ten has anything on it yet, and only those can be searched.
    shelves = [(sx, sy, sz) for sx in (40, 44, 49, 53, 58) for sz in (6, 7, 8, 12, 13, 14, 18, 19, 20, 24, 25) for sy in (-28, -27)]
    for i, (sx, sy, sz) in enumerate(shelves):
        b.set(sx, sy, sz, "apoc_facility:industrial_shelf", {"facing": "west", "condition": "stocked" if i % 10 == 3 else "empty"})
    b.set(36, -28, 10, "apoc_facility:supply_pallet", {"facing": "east"})
    b.set(36, -28, 15, "apoc_facility:transit_case", {"facing": "east"})             # unlocked container #14
    b.set(36, -28, 22, "apoc_facility:equipment_crate", {"facing": "east"})          # unlocked container #15
    b.set(36, -28, 27, "apoc_facility:ration_box", {"facing": "east"})               # unlocked container #16
    b.set(46, -28, 5, "apoc_facility:ammo_crate", {"facing": "south"})               # unlocked container #17
    for lx in (38, 46, 55):
        for lz in (8, 16, 24):
            b.set(lx, -24, lz, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(45, -26, 29, "apoc_facility:exit_sign", {"facing": "north", "state": "on"})

    # B2 SW: Tactical War Room (X=3..29, Z=37..45) + VAULT #2 Heavy Armory (tile_0_1_1, X=3..27, Y=-30..-22, Z=47..60)
    b.clear_air(3, -28, 37, 29, -24, 45)
    b.clear_air(14, -28, 36, 16, -25, 37)
    b.fill(7, -28, 40, 8, -28, 41, "apoc_facility:tactical_map_table", {"facing": "north"})
    b.set(3, -28, 38, "apoc_facility:server_rack", {"facing": "east", "state": "on"})
    b.set(3, -28, 39, "apoc_facility:server_rack", {"facing": "east", "state": "on"})
    b.set(3, -28, 42, "apoc_facility:rugged_terminal", {"facing": "east", "state": "on"})
    b.set(3, -28, 43, "apoc_facility:radio_station", {"facing": "east", "state": "on"})
    b.set(10, -27, 45, "apoc_facility:briefing_board", {"facing": "north"})
    b.set(8, -24, 41, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(20, -24, 41, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # VAULT #2: Heavy Weapons Armory & Weapon Reserve (key: apoc_facility:military_armory)
    b.build_locked_vault(3, -30, 47, 27, -22, 60)
    b.clear_air(15, -28, 46, 15, -27, 47)
    b.set(14, -28, 48, "apoc_facility:reinforced_door_frame")
    b.set(14, -27, 48, "apoc_facility:reinforced_door_frame")
    b.set(16, -28, 48, "apoc_facility:reinforced_door_frame")
    b.set(16, -27, 48, "apoc_facility:reinforced_door_frame")
    b.set(15, -26, 48, "apoc_facility:reinforced_door_frame")
    b.place_door(15, -28, 48, "apoc_facility:vault_steel_door", "north", hinge="left",
                 lock_categories=["apoc_facility:military_armory"], lock_mode="key")
    b.set(14, -27, 49, "apoc_facility:emergency_exit_button", {"facing": "south", "powered": "false"})
    # Armory interior: rifle/shotgun/smg racks, ordnance racks, gun workbenches, armor stands, weapon cases & ammo crates
    for wx, disp in ((6, "rifle"), (8, "shotgun"), (10, "smg"), (20, "rifle"), (22, "shotgun"), (24, "smg")):
        b.set(wx, -28, 57, "apoc_facility:weapon_rack", {"facing": "north", "display": disp})
    b.set(5, -28, 51, "apoc_facility:ordnance_rack", {"facing": "east"})
    b.set(5, -28, 53, "apoc_facility:ordnance_rack", {"facing": "east"})
    b.set(5, -28, 55, "apoc_facility:armor_stand_military", {"facing": "east"})
    b.set(24, -28, 51, "apoc_facility:gun_workbench", {"facing": "west"})
    b.set(24, -28, 53, "apoc_facility:armor_stand_military", {"facing": "west"})
    b.set(11, -28, 53, "apoc_facility:weapon_case_left", {"facing": "north"})          # locked container #18
    b.set(12, -28, 53, "apoc_facility:weapon_case_right", {"facing": "north"})
    b.set(18, -28, 53, "apoc_facility:ammo_shelf", {"facing": "north"})                # locked container #19
    b.set(20, -28, 53, "apoc_facility:ammo_crate", {"facing": "north"})                # locked container #20
    b.set(15, -28, 57, "apoc_facility:equipment_crate", {"facing": "north"})           # locked container #21
    b.set(18, -28, 50, "apoc_facility:floodlight", {"facing": "west", "state": "on"})
    for lx in (7, 13, 19, 24):
        for lz in (51, 56):
            b.set(lx, -24, lz, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B2 NW: Gunsmith Maintenance Bay (tile_0_1_0, X=4..29, Z=3..14) + B2->B3 U-Turn Stairwell (X=4..17, Z=18..23)
    b.clear_air(4, -28, 3, 29, -24, 14)
    b.clear_air(22, -28, 14, 24, -25, 15)
    b.clear_air(18, -28, 17, 21, -24, 24)
    b.set(5, -28, 4, "apoc_facility:gun_workbench", {"facing": "south"})
    b.set(7, -28, 4, "apoc_facility:ordnance_rack", {"facing": "south"})
    b.set(9, -28, 4, "apoc_facility:weapon_rack", {"facing": "south", "display": "rifle"})
    b.set(12, -28, 4, "apoc_facility:ammo_crate", {"facing": "south"})                 # unlocked container #22
    b.set(16, -24, 9, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # ==============================================================================================================
    # 6. LEVEL B3 (Y=-43..-32, floor Y=-41, walk Y=-40, ceiling Y=-33/-32, bottom hull -43..-42)
    # ==============================================================================================================
    b.fill(2, -41, 2, 61, -41, 61, "apoc_facility:weathered_concrete")
    b.fill(2, -40, 2, 61, -34, 61, "apoc_facility:weathered_concrete")

    # Staircase #3 (B2 -> B3 U-turn inside tile_0_1_0 -> tile_0_0_0: X=7..18, Z=18..23)
    # North lane (Z=18..19): X=17 (-28) -> X=16..11 (6 steps down -29..-34) -> W landing (9..10, -34, 18..22)
    # South lane (Z=21..22): X=11..16 (6 steps down -35..-40) -> E bottom landing (17..19, -40, 21..22)
    b.clear_air(8, -40, 18, 18, -24, 23)
    b.fill(17, -29, 18, 18, -29, 19, "apoc_facility:weathered_concrete")
    for i, sx in enumerate((16, 15, 14, 13, 12, 11)):
        st_y = -29 - i
        b.fill(sx, st_y, 18, sx, st_y, 19, "apoc_facility:weathered_concrete_stairs", stair_e)
    b.fill(9, -35, 18, 10, -35, 22, "apoc_facility:weathered_concrete")
    b.fill(11, -35, 20, 16, -25, 20, "apoc_facility:weathered_concrete")             # divider wall
    for i, sx in enumerate((11, 12, 13, 14, 15, 16)):
        st_y = -35 - i
        b.fill(sx, st_y, 21, sx, st_y, 22, "apoc_facility:weathered_concrete_stairs", stair_w)
    b.fill(17, -41, 21, 19, -41, 22, "apoc_facility:weathered_concrete")
    b.set(17, -26, 18, "apoc_facility:exit_sign", {"facing": "east", "state": "on"})
    b.set(9, -31, 20, "apoc_facility:industrial_lamp", {"facing": "east", "state": "on"})
    b.set(16, -37, 21, "apoc_facility:industrial_lamp", {"facing": "west", "state": "on"})

    # --- B3 Security Checkpoints & Corridors (West halves tile_0_0_0 & tile_0_0_1 + airlock vestibules in tile_1_0_*) ---
    b.clear_air(19, -40, 10, 33, -34, 28)   # B3 NW Security Checkpoint Anteroom (extends East to X=33 in front of Red-Card Vault #3)
    b.clear_air(19, -40, 29, 25, -34, 34)   # N-S connector crossing Z=31<->32 cleanly
    b.clear_air(19, -40, 35, 33, -34, 56)   # B3 SW Deep Hazmat Prep & Observation Gallery (extends East to X=33 in front of Purple-Card Vault #4)

    # B3 Anteroom props & checkpoint
    b.set(22, -40, 14, "apoc_facility:ballistic_shield_wall", {"facing": "east"})
    b.set(22, -40, 15, "apoc_facility:sandbag", {"facing": "east", "layers": "2", "damaged": "false"})
    b.set(29, -37, 13, "apoc_facility:military_sign", {"facing": "west", "symbol": "restricted"})
    b.set(29, -37, 19, "apoc_facility:military_sign", {"facing": "west", "symbol": "hazard"})
    b.set(30, -40, 12, "apoc_facility:infrared_sensor", {"facing": "east", "state": "on"})
    b.set(32, -36, 16, "apoc_facility:security_camera", {"facing": "west", "state": "on"})
    b.set(26, -34, 16, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(31, -34, 16, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(22, -34, 31, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # B3 SW Hazmat Prep & Observation Gallery
    b.set(21, -40, 39, "apoc_facility:hazmat_rack", {"facing": "east"})
    b.set(21, -40, 41, "apoc_facility:hazmat_rack", {"facing": "east"})
    b.set(21, -40, 45, "apoc_facility:autoclave_sterilizer", {"facing": "east"})
    b.set(21, -40, 48, "apoc_facility:vital_monitor", {"facing": "east", "state": "on"})
    b.set(29, -37, 44, "apoc_facility:military_sign", {"facing": "west", "symbol": "radiation"})
    b.set(29, -37, 50, "apoc_facility:military_sign", {"facing": "west", "symbol": "restricted"})
    b.set(26, -34, 46, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(31, -34, 46, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(31, -40, 39, "apoc_facility:floodlight", {"facing": "east", "state": "on"})

    # --- VAULT #3: B3 Red-Card Bunker Core (tile_1_0_0: X=34..60, Y=-42..-32, Z=3..29) ---
    b.build_locked_vault(34, -42, 3, 60, -32, 29)
    b.clear_air(34, -40, 16, 34, -39, 16)
    for fy, fz in ((-40, 15), (-39, 15), (-40, 17), (-39, 17), (-38, 16)):
        b.set(35, fy, fz, "apoc_facility:reinforced_door_frame")
    b.place_door(35, -40, 16, "apoc_facility:blast_airlock_door", "west", hinge="left", lock_categories=None)
    b.place_reader(33, -39, 15, "west", ["apoc_facility:bunker_core"])
    b.set(36, -39, 15, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    # Double-layer indestructible observation viewport windows along West wall Z=10..12 & Z=20..22
    for vz in (10, 11, 21, 22):
        for vy in (-39, -38):
            b.set(34, vy, vz, "apoc_facility:reinforced_viewport", {"facing": "west"})
            b.set(35, vy, vz, "apoc_facility:reinforced_viewport", {"facing": "west"})
    # Core interior: strategic war table, server racks, heavy strategic ordnance & containers + bright lighting
    b.fill(44, -40, 15, 45, -40, 17, "apoc_facility:tactical_map_table", {"facing": "west"})
    for sz in (7, 8, 9, 23, 24, 25):
        b.set(41, -40, sz, "apoc_facility:server_rack", {"facing": "east", "state": "on"})
        b.set(49, -40, sz, "apoc_facility:server_rack", {"facing": "west", "state": "on"})
    b.set(55, -40, 8, "apoc_facility:ordnance_rack", {"facing": "west"})
    b.set(55, -40, 10, "apoc_facility:weapon_rack", {"facing": "west", "display": "rifle"})
    b.set(55, -40, 12, "apoc_facility:armor_stand_military", {"facing": "west"})
    b.set(55, -40, 20, "apoc_facility:weapon_case_left", {"facing": "west"})               # locked container #23
    b.set(55, -40, 21, "apoc_facility:weapon_case_right", {"facing": "west"})
    b.set(55, -40, 24, "apoc_facility:ammo_crate", {"facing": "west"})                     # locked container #24
    b.set(55, -40, 26, "apoc_facility:transit_case", {"facing": "west"})                   # locked container #25
    b.set(47, -40, 26, "apoc_facility:equipment_crate", {"facing": "north"})               # locked container #26
    b.set(39, -40, 19, "apoc_facility:floodlight", {"facing": "east", "state": "on"})
    b.set(52, -40, 10, "apoc_facility:floodlight", {"facing": "east", "state": "on"})
    for lx in (39, 46, 54):
        for lz in (7, 16, 25):
            b.set(lx, -34, lz, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # --- VAULT #4: B3 Purple-Card Deep Magitech Containment Sanctum (tile_1_0_1: X=34..60, Y=-42..-32, Z=34..60) ---
    b.build_locked_vault(34, -42, 34, 60, -32, 60)
    b.clear_air(34, -40, 47, 34, -39, 47)
    for fy, fz in ((-40, 46), (-39, 46), (-40, 48), (-39, 48), (-38, 47)):
        b.set(35, fy, fz, "apoc_facility:reinforced_door_frame")
    b.place_door(35, -40, 47, "apoc_facility:blast_airlock_door", "west", hinge="left", lock_categories=None)
    b.place_reader(33, -39, 46, "west", ["apoc_facility:magitech_containment"])
    b.set(36, -39, 46, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    # Double-layer indestructible observation viewport windows along West wall
    for vz in (40, 41, 52, 53):
        for vy in (-39, -38):
            b.set(34, vy, vz, "apoc_facility:reinforced_viewport", {"facing": "west"})
            b.set(35, vy, vz, "apoc_facility:reinforced_viewport", {"facing": "west"})
    # What it contains: radiation, from under the floor, which reaches all of the vault and no floor above it.
    b.set(48, -42, 47, "apoc_facility:radiation_source", {"waterlogged": "false"}, {"id": "apoc_facility:radiation_source", "radius": nbt_int(13)})
    # Monumental glowing containment chamber ringed by magitech_conduit columns, diagnostic gear, & top-tier vault crates
    for cx, cz in ((44, 43), (52, 43), (44, 51), (52, 51)):
        for cy in range(-40, -34):
            b.set(cx, cy, cz, "apoc_facility:magitech_conduit", {"facing": "north", "state": "on"})
    b.fill(47, -40, 46, 49, -40, 48, "apoc_facility:warning_block")
    b.set(48, -39, 47, "apoc_facility:magitech_conduit", {"facing": "north", "state": "on"})
    b.set(48, -34, 47, "apoc_facility:surgical_lamp", {"facing": "north", "state": "on"})
    b.set(40, -40, 40, "apoc_facility:vital_monitor", {"facing": "east", "state": "on"})
    b.set(40, -40, 54, "apoc_facility:autoclave_sterilizer", {"facing": "east"})
    b.set(57, -40, 41, "apoc_facility:weapon_case_left", {"facing": "west"})               # locked container #27
    b.set(57, -40, 42, "apoc_facility:weapon_case_right", {"facing": "west"})
    b.set(57, -40, 52, "apoc_facility:transit_case", {"facing": "west"})                   # locked container #28
    b.set(57, -40, 55, "apoc_facility:equipment_crate", {"facing": "west"})                # locked container #29
    b.set(40, -40, 51, "apoc_facility:floodlight", {"facing": "east", "state": "on"})
    b.set(55, -40, 47, "apoc_facility:floodlight", {"facing": "west", "state": "on"})
    for lx in (39, 47, 55):
        for lz in (39, 47, 55):
            b.set(lx, -34, lz, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Bake wall/fence/iron_bar connections globally BEFORE auditing & slicing
    b.auto_connect_blocks()
    _audit_bunker(b)
    tiles = export_jigsaw_tiles(b, theme_name)
    return b, tiles


def _audit_bunker(b: BunkerWorld) -> None:
    containers = 0
    unlocked_containers = 0
    readers = []
    doors = []

    for pos, (name, props, nbt) in b.cells.items():
        ns = name.split(":", 1)[0]
        assert ns in ("minecraft", "apoc_facility"), f"Disallowed block at {pos}: {name}"
        assert name not in FORBIDDEN_BLOCKS, f"Forbidden vanilla block at {pos}: {name}"
        assert name not in ("apoc_facility:heavy_machine_gun", "apoc_facility:mortar"), (
            f"Bunker must not place heavy_machine_gun or mortar at {pos}: {name}"
        )
        if name in SEARCHABLE_CONTAINERS and props.get("condition") in (None, "stocked"):
            containers += 1
        if name == "apoc_facility:keycard_reader":
            readers.append((pos, nbt))
        if name in ("apoc_facility:armory_grate_door", "apoc_facility:vault_steel_door", "apoc_facility:blast_airlock_door") and props.get("half") == "lower":
            doors.append(pos)

    assert containers >= 18, f"Expected >= 18 searchable containers, got {containers}"

    door_or_switch = {
        "apoc_facility:armory_grate_door",
        "apoc_facility:vault_steel_door",
        "apoc_facility:blast_airlock_door",
        "apoc_facility:security_shutter",
        "apoc_facility:security_shutter_top",
        "apoc_facility:emergency_exit_button",
    }
    vault_seeds = (
        (15, -18, 52),   # Vault #1: B1 Food Reserve
        (15, -28, 52),   # Vault #2: B2 Heavy Armory
        (42, -40, 16),   # Vault #3: B3 Red-Card Bunker Core
        (42, -40, 47),   # Vault #4: B3 Purple-Card Containment
    )
    all_vault_cells: set[tuple[int, int, int]] = set()
    for seed in vault_seeds:
        assert b.get(*seed)[0] not in INDESTRUCTIBLE_BLOCKS, f"Vault seed inside solid wall: {seed}"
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
        all_vault_cells.update(visited)

    for pos, (name, props, _nbt) in b.cells.items():
        if name in SEARCHABLE_CONTAINERS and props.get("condition") in (None, "stocked") and pos not in all_vault_cells:
            unlocked_containers += 1
    assert unlocked_containers >= 6, f"Need >= 6 unlocked exterior containers for key drops, got {unlocked_containers}"

    # Verify each keycard_reader <= 3 blocks along every axis and uniquely closest to its airlock door
    for rpos, _rnbt in readers:
        dists = sorted((max(abs(rpos[0] - dp[0]), abs(rpos[1] - dp[1]), abs(rpos[2] - dp[2])),
                        (rpos[0] - dp[0]) ** 2 + (rpos[1] - dp[1]) ** 2 + (rpos[2] - dp[2]) ** 2, dp)
                       for dp in doors)
        assert dists[0][0] <= 3, f"Keycard reader {rpos} too far from nearest door {dists[0][2]}"
        if len(dists) > 1:
            assert dists[0][1] < dists[1][1], f"Keycard reader {rpos} ambiguous door distances: {dists[:2]}"

    # Global 2-block-tall walkability BFS from North surface approach across all 4 tiers!
    def standable(px: int, py: int, pz: int) -> bool:
        return b._has_support(px, py, pz) and b._is_walkable_space(px, py, pz) and b._is_walkable_space(px, py + 1, pz)

    entrance = (15, 1, 1)
    assert standable(*entrance), f"Entrance {entrance} not standable"
    walked = {entrance}
    wq = deque([entrance])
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

    targets = [
        (15, 1, 8),     # surface entry guard hall
        (26, -18, 13),  # B1 checkpoint landing
        (6, -18, 22),   # B1 NBC decon
        (25, -18, 7),   # B1 duty officer
        (38, -18, 8),   # B1 barracks
        (53, -18, 16),  # B1 infirmary
        (15, -18, 40),  # B1 canteen
        (15, -18, 47),  # Vault #1 outer door
        (40, -18, 53),  # B1 quartermaster
        (46, -28, 36),  # B2 stair landing
        (42, -28, 52),  # B2 diesel power hall
        (46, -28, 16),  # B2 underground warehouse
        (15, -28, 40),  # B2 tactical war room
        (15, -28, 47),  # Vault #2 outer door
        (12, -28, 8),   # B2 gunsmith bay
        (24, -40, 16),  # B3 security anteroom
        (32, -40, 15),  # Vault #3 Red-card reader approach
        (33, -40, 16),  # Vault #3 Red-card airlock threshold
        (25, -40, 46),  # B3 hazmat observation gallery
        (32, -40, 46),  # Vault #4 Purple-card reader approach
        (33, -40, 47),  # Vault #4 Purple-card airlock threshold
    ]
    for tgt in targets:
        assert tgt in walked, f"Bunker target {tgt} unreachable from surface entrance {entrance}"


def _tile_bounds(tx: int, ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    y_ranges = {
        0: (-43, 12),
        1: (-31, 10),
        2: (-21, 10),
        3: (-11, 27),
    }
    oy, sy = y_ranges[ty]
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


def _write_pool(variant: str, pool_name: str, templates: list[str]) -> None:
    path = POOL_BASE / variant / f"{pool_name}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    # The start piece's floor is Y=0, eleven layers up from its bottom: the land comes up to that.
    kind = {"element_type": "apoc_facility:sunk_pool_element", "ground_level": 11} if pool_name == "start" else {"element_type": "minecraft:single_pool_element"}
    elements = []
    for tpl in templates:
        # 2:1 ruined vs intact via apoc_facility:ruined (all 4 locked vaults sit sealed inside their single tile)
        elements.append({
            "weight": 2,
            "element": {
                **kind,
                "location": f"apoc_facility:bunker/{variant}/{tpl}",
                "projection": "rigid",
                "processors": "apoc_facility:ruined",
            },
        })
        elements.append({
            "weight": 1,
            "element": {
                **kind,
                "location": f"apoc_facility:bunker/{variant}/{tpl}",
                "projection": "rigid",
                "processors": "minecraft:empty",
            },
        })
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
        if y >= -11:
            ty = 3
        elif y >= -21:
            ty = 2
        elif y >= -31:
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
        # Prefer interior corridor air first so final_state stays simple air!
        if face == "east":
            for ly in (3, 4, 2):
                for lz in range(4, 28):
                    cands.append(((31, ly, lz), (0, ly, lz)))
        elif face == "west":
            for ly in (3, 4, 2):
                for lz in range(4, 28):
                    cands.append(((0, ly, lz), (31, ly, lz)))
        elif face == "south":
            for ly in (3, 4, 2):
                for lx in range(4, 28):
                    cands.append(((lx, ly, 31), (lx, ly, 0)))
        elif face == "north":
            for ly in (3, 4, 2):
                for lx in range(4, 28):
                    cands.append(((lx, ly, 0), (lx, ly, 31)))
        elif face == "down":
            for lx in range(6, 26):
                for lz in range(6, 26):
                    cands.append(((lx, 0, lz), (lx, csy - 1, lz)))
        # First pass: clean air/concrete avoiding stairs/indestructible/entities
        for prefer_air in (True, False):
            for ppos, cpos in cands:
                if ppos in pe or cpos in ce:
                    continue
                pname = pc.get(ppos, ("minecraft:structure_void", {}))[0]
                cname = cc.get(cpos, ("minecraft:structure_void", {}))[0]
                if pname == "minecraft:structure_void" or cname == "minecraft:structure_void":
                    continue
                if "stairs" in pname or "stairs" in cname:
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

    # Root bunker anchor at local (15, 11, 15) = global (15, 0, 15) flush with Y=0 under central shaft!
    put_jigsaw(raw[root][0], raw[root][1], (15, 11, 15), "up", "bunker_anchor", "none", "empty")

    out_dir = STRUCT_BASE / variant
    pool_dir = POOL_BASE / variant
    if out_dir.exists():
        for f in out_dir.glob("*.nbt"):
            f.unlink()
    if pool_dir.exists():
        for f in pool_dir.glob("*.json"):
            f.unlink()

    meta = []
    for tk in order:
        cells_d, ent_d, (sx, sy, sz) = raw[tk]
        tname = f"tile_{tk[0]}_{tk[1]}_{tk[2]}"
        n_blocks = _write_sparse_nbt(out_dir / f"{tname}.nbt", sx, sy, sz, cells_d, ent_d)
        _write_pool(variant, tname, [tname])
        ox, oy, oz, _, _, _ = _tile_bounds(*tk)
        meta.append({"tile": tname, "offset": [ox, oy, oz], "size": [sx, sy, sz], "blocks": n_blocks})
    _write_pool(variant, "start", ["tile_0_3_0"])
    return meta


def main() -> None:
    for variant in ("woodland", "desert"):
        _world, tiles = build_variant(variant)
        total = sum(m["blocks"] for m in tiles)
        print(f"Wrote {variant}: {len(tiles)} jigsaw tiles, {total} total non-void blocks.")


if __name__ == "__main__":
    main()
