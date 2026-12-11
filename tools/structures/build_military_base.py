"""Generates Structure #6: Military Base (96 x 48 x 96 multi-tile Jigsaw, Woodland + Desert variants).

Pipeline (following large-structure 32^3 Jigsaw pattern):
1. Unified global voxel world X=0..95, Y=-16..31, Z=0..95 (ty=1 surface Y=0..31 in 9 tiles 32x32x32;
   ty=0 underground blast complex Y=-16..-1 in 2 tiles 32x16x32).
2. Global auto_connect_blocks() for fences, iron bars, and masonry walls BEFORE tile slicing.
3. Static audits before slicing:
   - 6-sided 2-layer indestructible seal on all 5 surface vaults AND the giant underground monolith;
   - Every keycard_reader <= 3 blocks along each axis from its target door and strictly closer than any other door;
   - Global 2-tall walkability BFS from North highway into all buildings, towers, mortar pit, and down U-turn
     stairwell (enforcing >= 3 headroom clearance on every stair step) to the underground airlock;
   - 4 heavy_machine_guns (sandbag layers <= 2, gunner tile clear), 2 open-sky mortars, 4 searchlights,
     5 light masts, 2 decorative auto_turrets, and 24 searchable containers.
4. BFS spanning-tree Jigsaw stitching across all 11 non-empty tiles + sparse DataVersion 3955 NBT export &
   template_pool JSON emission.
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
    light_mast,
    nbt_compound,
    nbt_int,
    nbt_list,
    nbt_string,
)

ROOT = Path(__file__).resolve().parents[2]
STRUCT_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/military_base"
POOL_BASE = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/worldgen/template_pool/military_base"

# The lowest layer of the tiles above ground: the foundations' bottom.
TILE_BOTTOM = -4
# Those with other mods' blocks in them: each has a processor list of its own name, which says which and where.
TILES_PROCESSED = {"tile_0_1_1", "tile_1_1_0", "tile_2_1_1"}
MIN_X, MAX_X = 0, 95
MIN_Y, MAX_Y = -16, 31
MIN_Z, MAX_Z = 0, 95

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


class BaseWorld:
    def __init__(self) -> None:
        self.cells: dict[tuple[int, int, int], tuple[str, dict[str, str], dict | None]] = {}

    def set(self, x: int, y: int, z: int, name: str, props: dict[str, str] | None = None, nbt: dict | None = None) -> None:
        if not (MIN_X <= x <= MAX_X and MIN_Y <= y <= MAX_Y and MIN_Z <= z <= MAX_Z):
            raise IndexError(f"Out of base bounds {(x, y, z)}")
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

    def add_roof_railing(
        self, x0: int, y: int, z0: int, x1: int, z1: int, corner_block: str,
        open_sides: tuple[str, ...] = (), skip_cells: set[tuple[int, int]] | None = None,
    ) -> None:
        skip = skip_cells or set()
        open_set = set(open_sides)
        for cx, cz in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
            if (cx, cz) not in skip:
                self.set(cx, y, cz, corner_block)
        if "north" not in open_set:
            for x in range(x0 + 1, x1):
                if (x, z0) not in skip:
                    self.set(x, y, z0, "apoc_facility:catwalk_railing", {"facing": "south"})
        if "south" not in open_set:
            for x in range(x0 + 1, x1):
                if (x, z1) not in skip:
                    self.set(x, y, z1, "apoc_facility:catwalk_railing", {"facing": "north"})
        if "west" not in open_set:
            for z in range(z0 + 1, z1):
                if (x0, z) not in skip:
                    self.set(x0, y, z, "apoc_facility:catwalk_railing", {"facing": "east"})
        if "east" not in open_set:
            for z in range(z0 + 1, z1):
                if (x1, z) not in skip:
                    self.set(x1, y, z, "apoc_facility:catwalk_railing", {"facing": "west"})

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
            "apoc_facility:trailer_generator",
            "apoc_facility:equipment_crate",
            "apoc_facility:canteen_counter",
            "apoc_facility:gun_workbench",
            "apoc_facility:ammo_shelf",
            "minecraft:gray_concrete",
            "minecraft:light_gray_concrete",
            "minecraft:smooth_sandstone",
            "minecraft:sandstone",
            "minecraft:cut_sandstone",
            "minecraft:cobblestone",
            "minecraft:spruce_planks",
            "minecraft:birch_planks",
        }
        dirs = (("north", 0, -1), ("east", 1, 0), ("south", 0, 1), ("west", -1, 0))

        for (x, y, z), (name, props, nbt) in list(self.cells.items()):
            if name in pane_blocks:
                new_props = dict(props)
                new_props["waterlogged"] = new_props.get("waterlogged", "false")
                for dname, dx, dz in dirs:
                    nb = self.get(x + dx, y, z + dz)[0]
                    new_props[dname] = "true" if (nb in pane_blocks or nb in solid_blocks or nb in wall_blocks) else "false"
                self.cells[(x, y, z)] = (name, new_props, nbt)
            elif name in fence_blocks:
                new_props = dict(props)
                new_props["waterlogged"] = new_props.get("waterlogged", "false")
                for dname, dx, dz in dirs:
                    nb = self.get(x + dx, y, z + dz)[0]
                    new_props[dname] = "true" if (nb in fence_blocks or nb in solid_blocks or nb in wall_blocks) else "false"
                self.cells[(x, y, z)] = (name, new_props, nbt)
            elif name in wall_blocks:
                new_props = dict(props)
                new_props["waterlogged"] = new_props.get("waterlogged", "false")
                above = self.get(x, y + 1, z)[0]
                conn = {}
                for dname, dx, dz in dirs:
                    nb = self.get(x + dx, y, z + dz)[0]
                    if not (nb in wall_blocks or nb in pane_blocks or nb in solid_blocks):
                        conn[dname] = "none"
                    else:
                        conn[dname] = "tall" if (above in solid_blocks or above in wall_blocks) else "low"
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
        if name in ("apoc_facility:military_tent_wall", "apoc_facility:desert_tent_wall") and props.get("open") == "true":
            return True
        return False

    def _has_support(self, x: int, y: int, z: int) -> bool:
        if not (MIN_X <= x <= MAX_X and MIN_Y <= y - 1 <= MAX_Y and MIN_Z <= z <= MAX_Z):
            return False
        name = self.get(x, y - 1, z)[0]
        if y == 1 and name == "minecraft:structure_void":
            return True
        return name not in NON_COLLIDING_PASSABLE

    def audit(
        self,
        locked_seeds: list[tuple[int, int, int]],
        entrance_seed: tuple[int, int, int],
        unlocked_targets: list[tuple[int, int, int]],
        reader_door_pairs: list[tuple[tuple[int, int, int], tuple[int, int, int]]],
        stair_headroom_checks: list[tuple[int, int, int]],
    ) -> None:
        # 1. Namespace & forbidden blocks
        for pos, (name, _p, _n) in self.cells.items():
            ns = name.split(":", 1)[0]
            assert ns in ("minecraft", "apoc_facility"), f"Disallowed block at {pos}: {name}"
            assert name not in FORBIDDEN_BLOCKS, f"Forbidden vanilla block at {pos}: {name}"

        # 2. Hermetic 2-layer locked-room seal checks (surface vaults + underground monolith)
        door_or_switch = {
            "apoc_facility:armory_grate_door",
            "apoc_facility:vault_steel_door",
            "apoc_facility:blast_airlock_door",
            "apoc_facility:security_shutter",
            "apoc_facility:security_shutter_top",
            "apoc_facility:emergency_exit_button",
        }
        for seed in locked_seeds:
            assert self.get(*seed)[0] not in INDESTRUCTIBLE_BLOCKS, f"Locked seed inside wall: {seed}"
            visited = {seed}
            q = deque([seed])
            while q:
                cx, cy, cz = q.popleft()
                for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                    nx, ny, nz = cx + dx, cy + dy, cz + dz
                    if not (MIN_X <= nx <= MAX_X and MIN_Y <= ny <= MAX_Y and MIN_Z <= nz <= MAX_Z):
                        raise AssertionError(f"Locked room leaked out of bounds from {seed} at {(cx, cy, cz)}")
                    if (nx, ny, nz) in visited:
                        continue
                    nb_name = self.get(nx, ny, nz)[0]
                    if nb_name in INDESTRUCTIBLE_BLOCKS:
                        if nb_name not in door_or_switch:
                            ox, oy, oz = cx + 2 * dx, cy + 2 * dy, cz + 2 * dz
                            assert (
                                MIN_X <= ox <= MAX_X
                                and MIN_Y <= oy <= MAX_Y
                                and MIN_Z <= oz <= MAX_Z
                                and self.get(ox, oy, oz)[0] in INDESTRUCTIBLE_BLOCKS
                            ), f"Single-layer indestructible wall from {seed} at {(nx, ny, nz)} (backing {(ox, oy, oz)})"
                        continue
                    visited.add((nx, ny, nz))
                    q.append((nx, ny, nz))

        # 3. Walkability BFS (surface + underground stairwell)
        def standable(px: int, py: int, pz: int) -> bool:
            return (
                self._has_support(px, py, pz)
                and self._is_walkable_space(px, py, pz)
                and self._is_walkable_space(px, py + 1, pz)
            )

        assert standable(*entrance_seed), f"Entrance seed not standable: {entrance_seed}"
        walked = {entrance_seed}
        wq = deque([entrance_seed])
        while wq:
            cx, cy, cz = wq.popleft()
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for dy in (0, 1, -1):
                    nx, ny, nz = cx + dx, cy + dy, cz + dz
                    if (nx, ny, nz) in walked or not standable(nx, ny, nz):
                        continue
                    if dy == 1 and not self._is_walkable_space(cx, cy + 2, cz):
                        continue
                    if dy == -1 and not self._is_walkable_space(nx, cy + 1, nz):
                        continue
                    walked.add((nx, ny, nz))
                    wq.append((nx, ny, nz))

        for tgt in unlocked_targets:
            assert tgt in walked, f"Unlocked target {tgt} unreachable from {entrance_seed}"

        # Underground stairwell headroom check (>= 3 air blocks above step)
        for sx, sy, sz in stair_headroom_checks:
            for hy in (sy, sy + 1, sy + 2):
                assert self._is_walkable_space(sx, hy, sz), f"Stairwell headroom blocked at {(sx, hy, sz)}"

        # 4. Weapons & open-sky mortar checks
        for (wx, wy, wz), (name, props, _) in self.cells.items():
            if name == "apoc_facility:heavy_machine_gun":
                f = props["facing"]
                dx, _, dz = OPEN_DELTA[f]
                fx, fz = wx + dx, wz + dz
                front_name, front_props, _ = self.get(fx, wy, fz)
                if front_name == "apoc_facility:sandbag":
                    assert int(front_props.get("layers", "3")) <= 2, f"HMG muzzle blocked at {(fx, wy, fz)}"
                bx, bz = wx - dx, wz - dz
                assert self._is_walkable_space(bx, wy, bz) and self._is_walkable_space(bx, wy + 1, bz), (
                    f"HMG missing gunner standing space at {(bx, wy, bz)}"
                )
            elif name == "apoc_facility:mortar":
                for sky_y in range(wy + 1, MAX_Y + 1):
                    assert self.get(wx, sky_y, wz)[0] in ("minecraft:air", "minecraft:structure_void"), (
                        f"Mortar obstructed overhead at {(wx, sky_y, wz)}"
                    )

        # 5. Reader proximity check: reader must be <= 3 on each axis and strictly closer to target door than any other door
        all_doors = [
            pos for pos, (name, props, _) in self.cells.items()
            if name in ("apoc_facility:armory_grate_door", "apoc_facility:vault_steel_door", "apoc_facility:blast_airlock_door")
            and props.get("half") == "lower"
        ]
        for rpos, dpos in reader_door_pairs:
            assert all(abs(rpos[i] - dpos[i]) <= 3 for i in range(3)), f"Reader {rpos} > 3 from {dpos}"
            dist_target = sum((rpos[i] - dpos[i]) ** 2 for i in range(3))
            for other in all_doors:
                if other == dpos:
                    continue
                dist_other = sum((rpos[i] - other[i]) ** 2 for i in range(3))
                assert dist_target < dist_other, f"Reader {rpos} is not strictly closest to {dpos} (tied/closer {other})"


def _format_final_state(name: str, props: dict[str, str]) -> str:
    if name == "minecraft:structure_void":
        return "minecraft:structure_void"
    if not props:
        return name
    kv = ",".join(f"{k}={v}" for k, v in sorted(props.items()))
    return f"{name}[{kv}]"


def _add_stair_flight(b: BaseWorld, coords_y: list[tuple[int, int, int, str]], wall_mat: str, ceiling_y: int) -> list[tuple[int, int, int]]:
    """Build staircase steps (stair at fy-1 -> player stands at fy) with >= 3-4 clear air blocks overhead."""
    checks = []
    for sx, fy, sz, facing in coords_y:
        b.fill(sx, fy - 2, sz, sx, fy - 2, sz, wall_mat)
        b.set(sx, fy - 1, sz, "apoc_facility:weathered_concrete_stairs", {"facing": facing, "half": "bottom", "shape": "straight"})
        top_air = max(ceiling_y, fy + 3)
        b.clear_air(sx, fy, sz, sx, top_air, sz)
        checks.append((sx, fy, sz))
    return checks


def _build_stair_to_tower(b: BaseWorld, steps: list[tuple[int, int, int]], facing: str, t: dict[str, str]) -> None:
    stair_props = {"facing": facing, "half": "bottom", "shape": "straight"}
    for idx, (sx, sy, sz) in enumerate(steps):
        if sy > 1:
            b.fill(sx, 1, sz, sx, sy - 1, sz, t["wall_accent"])
        b.set(sx, sy, sz, t["stairs"], stair_props)


def build_variant(theme_name: str) -> tuple[BaseWorld, list[dict]]:
    t = THEMES[theme_name]
    b = BaseWorld()
    sub_fill = "minecraft:dirt" if theme_name == "woodland" else "minecraft:sandstone"

    # --- 1. Surface Foundation Skirt (Y=-4..-1), Tapering Highway (Z=0..9) & Compound Pad (X=3..92, Z=9..92) --------
    # Deep foundation skirt Y=-4..-1; the land is shaped to meet Y=0 (terrain_adaptation=beard_thin)
    b.fill(3, -4, 9, 92, -1, 92, sub_fill)
    b.fill(42, -3, 3, 53, -1, 8, sub_fill)

    # Clear air above compound surface Y=1..31 (excluding edges kept structure_void)
    b.clear_air(3, 1, 9, 92, 31, 92)
    b.clear_air(38, 1, 0, 57, 15, 8)

    # Tapering North Highway (X=43..52, Z=0..9) fading organically into native terrain
    b.set(46, 0, 0, t["path_edge"])
    b.set(49, 0, 0, t["gravel"])
    b.set(45, 0, 1, t["gravel"])
    b.set(46, 0, 1, t["path_main"])
    b.set(47, 0, 1, t["path_edge"])
    b.set(48, 0, 1, t["path_main"])
    b.set(49, 0, 1, t["path_main"])
    b.set(50, 0, 1, t["path_edge"])
    for x in range(44, 52):
        b.set(x, 0, 2, "minecraft:gray_concrete" if 46 <= x <= 49 else t["path_main"])
    b.fill(43, 0, 3, 52, 0, 9, t["path_edge"])
    b.fill(44, 0, 3, 51, 0, 9, "minecraft:gray_concrete")
    for z in range(3, 9, 3):
        b.set(47, 0, z, "minecraft:light_gray_concrete")
        b.set(48, 0, z, "minecraft:light_gray_concrete")

    # Outer flank pad along Z=8..9
    for x in range(5, 91):
        if not (44 <= x <= 51):
            b.set(x, 0, 9, t["gravel"] if x % 3 == 0 else t["path_edge"])
            b.set(x, 0, 8, t["path_edge"] if x % 2 == 0 else t["gravel"])

    # Compound ground paving (X=4..91, Z=10..91)
    for z in range(10, 92):
        for x in range(4, 92):
            if 44 <= x <= 51 and z <= 45:
                tile = "minecraft:gray_concrete"
            elif 34 <= x <= 61 and 20 <= z <= 43:
                tile = "minecraft:gray_concrete" if (x + z) % 9 != 0 else t["path_edge"]
            elif 6 <= x <= 89 and (z in (17, 18, 84, 85) or x in (8, 9, 86, 87)):
                tile = t["path_main"]  # inner perimeter patrol road
            elif (x + z) % 8 == 0:
                tile = t["gravel"]
            else:
                tile = t["path_edge"]
            b.set(x, 0, z, tile)

    # --- 2. Outer Perimeter Wall (X=4..91, Z=10..91) & Main Gatehouse (X=42..53, Z=10..15) ---------------------------
    for cx, cz in ((4, 10), (91, 10), (4, 91), (91, 91)):
        b.fill(cx, 1, cz, cx, 4, cz, t["wall_accent"])

    # North wall Z=10 (piers spaced every 6 blocks)
    for x in range(5, 91):
        if 42 <= x <= 53:
            continue
        if x % 6 == 4 or x in (41, 54):
            b.fill(x, 1, 10, x, 3, 10, t["wall_accent"])
        else:
            b.fill(x, 1, 10, x, 3, 10, "apoc_facility:wire_mesh_fence")
        b.set(x, 4, 10, "apoc_facility:wire_mesh_top", {"facing": "north"})

    # Outer North flank cover at Z=9
    for x in range(6, 41, 6):
        for gx in range(x, min(x + 3, 41)):
            b.set(gx, 1, 9, "apoc_facility:gabion_barrier", {"facing": "north"})
        if x + 3 < 41:
            b.set(x + 3, 1, 9, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
            b.set(x + 4, 1, 9, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    for x in range(55, 89, 6):
        for gx in range(x, min(x + 3, 89)):
            b.set(gx, 1, 9, "apoc_facility:gabion_barrier", {"facing": "north"})
        if x + 3 < 89:
            b.set(x + 3, 1, 9, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
            b.set(x + 4, 1, 9, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(5, 1, 9, "apoc_facility:razor_wire", {"facing": "north"})
    b.set(90, 1, 9, "apoc_facility:razor_wire", {"facing": "north"})

    # South Z=91, West X=4, East X=91 perimeter fence lines (3-tall mesh + wire_mesh_top)
    for x in range(5, 91):
        if x % 6 == 4:
            b.fill(x, 1, 91, x, 3, 91, t["wall_accent"])
        else:
            b.fill(x, 1, 91, x, 3, 91, "apoc_facility:wire_mesh_fence")
        b.set(x, 4, 91, "apoc_facility:wire_mesh_top", {"facing": "south"})

    for z in range(11, 91):
        for px, facing in ((4, "west"), (91, "east")):
            if z % 6 == 4:
                b.fill(px, 1, z, px, 3, z, t["wall_accent"])
            else:
                b.fill(px, 1, z, px, 3, z, "apoc_facility:wire_mesh_fence")
            b.set(px, 4, z, "apoc_facility:wire_mesh_top", {"facing": facing})

    # Main Gatehouse & 2-Story Overwatch Bridge (X=42..53, Z=10..14)
    b.fill(42, 1, 10, 43, 6, 14, t["wall_accent"])
    b.fill(52, 1, 10, 53, 6, 14, t["wall_accent"])
    b.fill(44, 5, 10, 51, 6, 14, "apoc_facility:weathered_concrete")
    b.fill(45, 5, 10, 50, 5, 10, "apoc_facility:warning_block")
    b.set(43, 2, 9, "apoc_facility:military_sign", {"facing": "north", "symbol": "shield"})
    b.set(52, 2, 9, "apoc_facility:military_sign", {"facing": "north", "symbol": "restricted"})
    b.set(44, 4, 9, "apoc_facility:security_camera", {"facing": "north", "state": "on"})
    b.set(51, 4, 9, "apoc_facility:security_camera", {"facing": "north", "state": "on"})

    # Barrier gates across central road (Z=10) with twin pedestrian sally ports at X=44 and X=51
    b.set(45, 1, 10, "apoc_facility:barrier_gate", {"facing": "north", "open": "false", "powered": "false"})
    for px in (46, 47):
        b.set(px, 1, 10, "apoc_facility:barrier_gate_pole", {"facing": "north", "open": "false"})
    b.set(50, 1, 10, "apoc_facility:barrier_gate", {"facing": "south", "open": "false", "powered": "false"})
    for px in (48, 49):
        b.set(px, 1, 10, "apoc_facility:barrier_gate_pole", {"facing": "north", "open": "false"})
    # Approach chicane (keeping X=51, Z=1..10 line cleanly passable!)
    b.set(43, 1, 5, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(52, 1, 5, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(44, 1, 3, "apoc_facility:jersey_barrier", {"facing": "north"})
    b.set(45, 1, 3, "apoc_facility:jersey_barrier", {"facing": "north"})
    b.set(50, 1, 3, "apoc_facility:traffic_barrier", {"facing": "north"})
    b.set(43, 1, 7, "apoc_facility:warning_post", {"facing": "north"})
    b.set(52, 1, 1, "apoc_facility:warning_post", {"facing": "north"})

    # Gatehouse Overwatch Deck Y=7 (HMG #3 + Searchlight #3) & East Stair
    for sx, sy, sz in [(41, 1, 15), (41, 2, 14), (41, 3, 13), (41, 4, 12), (41, 5, 11), (41, 6, 10)]:
        if sy > 1:
            b.fill(sx, 1, sz, sx, sy - 1, sz, t["wall_accent"])
        b.set(sx, sy, sz, t["stairs"], {"facing": "north", "half": "bottom", "shape": "straight"})
    b.add_roof_railing(42, 7, 10, 53, 14, t["wall_accent"], skip_cells={(42, 10), (46, 10), (47, 10), (48, 10), (49, 10)})
    for sx in (46, 47, 48, 49):
        b.set(sx, 7, 10, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(47, 7, 11, "apoc_facility:heavy_machine_gun", {"facing": "north", "broken": "false"})   # HMG #3
    b.set(49, 7, 11, "apoc_facility:searchlight", {"facing": "north", "state": "on"})              # Searchlight #3
    b.fill(44, 10, 10, 51, 10, 14, t["camo"], {"facing": "north"})
    for px, pz in ((44, 10), (51, 10), (44, 14), (51, 14)):
        b.fill(px, 7, pz, px, 10, pz, "minecraft:iron_bars")

    # --- 3. Four Perimeter Watchtowers & Radar Mast -------------------------------------------------------------------
    # Tower builder helper (7x7 deck at Y=7, walking Y=8; stairs grounded cleanly)
    def build_corner_tower(tx0: int, tz0: int, hmg_facing: str, hmg_pos: tuple[int, int], sl_pos: tuple[int, int], stair_cfg: list[tuple[int, int, int]], stair_facing: str, open_xy: tuple[int, int], has_weapon: bool = True) -> None:
        tx1, tz1 = tx0 + 6, tz0 + 6
        for cx, cz in ((tx0, tz0), (tx1, tz0), (tx0, tz1), (tx1, tz1)):
            b.fill(cx, 1, cz, cx, 6, cz, t["wall_accent"])
        b.fill(tx0, 7, tz0, tx1, 7, tz1, t["planks"])
        for x in range(tx0, tx1 + 1):
            b.set(x, 7, tz0, t["wall_accent"])
            b.set(x, 7, tz1, t["wall_accent"])
        for z in range(tz0 + 1, tz1):
            b.set(tx0, 7, z, t["wall_accent"])
            b.set(tx1, 7, z, t["wall_accent"])
        _build_stair_to_tower(b, stair_cfg, stair_facing, t)

        skip = {open_xy}
        sb_z = tz0 if hmg_facing == "north" else tz1
        if has_weapon:
            for sx in range(tx0 + 1, tx1):
                skip.add((sx, sb_z))
            b.add_roof_railing(tx0, 8, tz0, tx1, tz1, t["wall_accent"], skip_cells=skip)
            for sx in range(tx0 + 1, tx1):
                b.set(sx, 8, sb_z, "apoc_facility:sandbag", {"facing": hmg_facing, "layers": "2", "damaged": "false"})
            b.set(hmg_pos[0], 8, hmg_pos[1], "apoc_facility:heavy_machine_gun", {"facing": hmg_facing, "broken": "false"})
            b.set(sl_pos[0], 8, sl_pos[1], "apoc_facility:searchlight", {"facing": hmg_facing, "state": "on"})
            b.fill(tx0, 11, tz0, tx1, 11, tz1, t["camo"], {"facing": hmg_facing})
            for px, pz in ((tx0, tz0), (tx1, tz0), (tx0, tz1), (tx1, tz1)):
                b.fill(px, 8, pz, px, 11, pz, "minecraft:iron_bars")
        else:
            b.add_roof_railing(tx0, 8, tz0, tx1, tz1, t["wall_accent"], skip_cells=skip)
            # SE Radar & Tapered Comms Mast reaching Y=22 (wall_trim base Y=8..14 -> iron_bars Y=15..21)
            b.set(tx0 + 3, 8, tz0 + 3, "apoc_facility:tactical_map_table", {"facing": "north"})
            b.set(tx0 + 2, 8, tz0 + 4, "apoc_facility:radio_station", {"facing": "north", "state": "on"})
            b.fill(tx1 - 1, 8, tz1 - 1, tx1 - 1, 14, tz1 - 1, t["wall_trim"])
            b.fill(tx1 - 1, 15, tz1 - 1, tx1 - 1, 21, tz1 - 1, "minecraft:iron_bars")
            b.set(tx1 - 1, 22, tz1 - 1, "apoc_facility:comms_antenna", {"facing": "north"})
            b.fill(tx1 - 3, 18, tz1 - 1, tx1, 18, tz1 - 1, "minecraft:iron_bars")
            b.set(tx1 - 1, 19, tz1 - 2, "minecraft:iron_bars")
            b.set(tx1 - 1, 19, tz1, "minecraft:iron_bars")

    # NW Tower (6..12, 12..18): HMG #1 + Searchlight #1, stairs along X=13 climbing North Z=19..14? Let's climb South->North along X=13, Z=21..15 -> step West onto (12, 8, 15)
    build_corner_tower(
        6, 12, "north", (9, 13), (11, 13),
        [(13, 1, 21), (13, 2, 20), (13, 3, 19), (13, 4, 18), (13, 5, 17), (13, 6, 16), (13, 7, 15)],
        "north", (12, 15), has_weapon=True,
    )
    # NE Tower (83..89, 12..18): HMG #2 + Searchlight #2, stairs along X=82, Z=21..15 -> step East onto (83, 8, 15)
    build_corner_tower(
        83, 12, "north", (86, 13), (84, 13),
        [(82, 1, 21), (82, 2, 20), (82, 3, 19), (82, 4, 18), (82, 5, 17), (82, 6, 16), (82, 7, 15)],
        "north", (83, 15), has_weapon=True,
    )
    # SW Tower (6..12, 83..89): HMG #4 + Searchlight #4, stairs along Z=82 climbing West X=14..8 -> step South onto (8, 8, 83)
    build_corner_tower(
        6, 83, "south", (9, 88), (11, 88),
        [(14, 1, 82), (13, 2, 82), (12, 3, 82), (11, 4, 82), (10, 5, 82), (9, 6, 82), (8, 7, 82)],
        "west", (8, 83), has_weapon=True,
    )
    # SE Tall Radar & Comms Tower (83..89, 83..89): stairs along X=82 climbing South Z=81..87 -> step East onto (83, 8, 87)
    build_corner_tower(
        83, 83, "south", (86, 88), (84, 88),
        [(82, 1, 81), (82, 2, 82), (82, 3, 83), (82, 4, 84), (82, 5, 85), (82, 6, 86), (82, 7, 87)],
        "south", (83, 87), has_weapon=False,
    )

    # --- 4. Central Parade Ground, 11x11 Helipad & Outdoor Power Yard (X=34..61, Z=20..43) ---------------------------
    # 11x11 Helipad centered at (48, 0, 29) (X=43..53, Z=24..34)
    for z in range(24, 35):
        for x in range(43, 54):
            edge = x in (43, 53) or z in (24, 34)
            corner = x in (43, 53) and z in (24, 34)
            if corner:
                b.set(x, 0, z, "minecraft:white_concrete")
            elif edge:
                b.set(x, 0, z, "apoc_facility:warning_block")
            else:
                b.set(x, 0, z, "minecraft:gray_concrete")
    for z in range(26, 33):
        b.set(46, 0, z, "minecraft:white_concrete")
        b.set(50, 0, z, "minecraft:white_concrete")
    for x in range(46, 51):
        b.set(x, 0, 29, "minecraft:white_concrete")

    # Outdoor Trailer Generator & Fuel Yard (X=56..60, Z=24..34)
    b.set(57, 1, 25, "apoc_facility:trailer_generator", {"facing": "west", "state": "off"})
    b.set(57, 1, 27, "apoc_facility:trailer_generator", {"facing": "west", "state": "off"})
    b.set(58, 1, 29, "apoc_facility:oil_drum", {"facing": "west"})
    b.set(58, 1, 30, "apoc_facility:fuel_jerrycan", {"facing": "west"})
    b.set(57, 1, 32, "apoc_facility:supply_pallet", {"facing": "north"})
    b.set(36, 1, 22, "apoc_facility:floodlight", {"facing": "east", "state": "on"})
    b.set(59, 1, 22, "apoc_facility:floodlight", {"facing": "west", "state": "on"})
    b.set(36, 1, 41, "apoc_facility:floodlight", {"facing": "east", "state": "on"})
    b.set(59, 1, 41, "apoc_facility:floodlight", {"facing": "west", "state": "on"})

    # Light masts: the four corners of the yard between the wings, and the helipad's west side
    for mx, mz, facing in ((30, 18, "east"), (66, 18, "west"), (30, 45, "east"), (66, 45, "west"), (41, 29, "east")):
        light_mast(b, mx, 1, mz, 10, facing)

    # --- 5. West Wing: Barracks / Mess / Green-Card Vault / Logistics / Key Storage (X=12..26, Z=22..80) -------------
    # North Wing: Unlocked Barracks + Mess (X=12..26, Y=0..6, Z=22..43)
    b.fill(12, 0, 22, 26, 0, 43, "apoc_facility:weathered_concrete")
    b.fill(12, 1, 22, 26, 6, 43, "apoc_facility:weathered_concrete")
    for cx, cz in ((12, 22), (26, 22), (12, 43), (26, 43)):
        b.fill(cx, 1, cz, cx, 6, cz, t["wall_accent"])
    b.clear_air(13, 1, 23, 25, 4, 32)  # Barracks north room
    b.clear_air(13, 1, 34, 25, 4, 42)  # Mess hall south room
    b.clear_air(26, 1, 27, 26, 2, 28)  # Courtyard doorway 1
    b.clear_air(26, 1, 37, 26, 2, 38)  # Courtyard doorway 2
    b.clear_air(18, 1, 33, 19, 2, 33)  # Partition doorway
    for z in (25, 30, 36, 40):
        b.set(12, 2, z, "apoc_facility:boarded_window", {"facing": "west", "broken": "false"})
    b.set(25, 3, 27, "apoc_facility:exit_sign", {"facing": "west", "state": "on"})
    b.set(25, 3, 37, "apoc_facility:exit_sign", {"facing": "west", "state": "on"})

    # Barracks interior (Z=23..32)
    b.set(14, 1, 24, "apoc_facility:bunk_bed_frame", {"facing": "east"})
    b.set(14, 1, 25, "apoc_facility:sleeping_bag", {"facing": "east"})
    b.set(14, 1, 27, "apoc_facility:bunk_bed_frame", {"facing": "east"})
    b.set(14, 1, 28, "apoc_facility:steel_footlocker", {"facing": "east"})           # searchable #1
    b.set(14, 1, 31, "apoc_facility:tall_locker_bottom", {"facing": "north"})        # searchable #2
    b.set(14, 2, 31, "apoc_facility:tall_locker_top", {"facing": "north"})
    b.set(22, 1, 23, "apoc_facility:barracks_washbasin", {"facing": "south"})
    b.set(24, 1, 23, "apoc_facility:barracks_toilet", {"facing": "south"})
    b.set(18, 4, 28, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(22, 4, 28, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Mess Hall interior (Z=34..42)
    b.set(14, 1, 35, "apoc_facility:field_stove", {"facing": "east", "state": "on"})
    b.set(14, 1, 36, "apoc_facility:water_dispenser_military", {"facing": "east"})
    b.set(14, 1, 37, "apoc_facility:canteen_counter", {"facing": "east"})
    b.set(14, 1, 39, "apoc_facility:ration_box", {"facing": "east"})                  # searchable #3
    b.set(20, 1, 36, "apoc_facility:mess_table", {"facing": "north"})
    b.set(21, 1, 36, "apoc_facility:mess_table", {"facing": "north"})
    b.set(20, 1, 37, "apoc_facility:mess_bench", {"facing": "north"})
    b.set(21, 1, 37, "apoc_facility:mess_bench", {"facing": "north"})
    b.set(17, 2, 34, "apoc_facility:military_bulletin_board", {"facing": "south"})
    b.set(18, 4, 38, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(23, 4, 38, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Vault #1: Green-Card Officer Supply Vault (X=12..26, Y=0..6, Z=44..54, 6-sided 2-layer)
    b.build_locked_vault(12, 0, 44, 26, 6, 54)
    b.set(27, 1, 49, t["wall_accent"])
    b.clear_air(25, 2, 49, 26, 3, 49)
    b.set(25, 2, 48, "apoc_facility:reinforced_door_frame")
    b.set(25, 3, 48, "apoc_facility:reinforced_door_frame")
    b.set(25, 2, 50, "apoc_facility:reinforced_door_frame")
    b.set(25, 3, 50, "apoc_facility:reinforced_door_frame")
    b.set(25, 4, 49, "apoc_facility:reinforced_door_frame")
    b.place_door(25, 2, 49, "apoc_facility:vault_steel_door", "east", hinge="left", lock_categories=None)
    b.place_reader(27, 3, 48, "east", ["apoc_facility:military_common"])             # GREEN KEYCARD
    b.set(24, 3, 48, "apoc_facility:emergency_exit_button", {"facing": "west", "powered": "false"})
    b.set(25, 3, 46, "apoc_facility:reinforced_viewport", {"facing": "east"})
    b.set(26, 3, 46, "apoc_facility:reinforced_viewport", {"facing": "east"})
    b.set(14, 2, 46, "apoc_facility:steel_wardrobe", {"facing": "east"})              # searchable #4
    b.set(14, 2, 49, "apoc_facility:equipment_crate", {"facing": "east"})             # searchable #5
    b.set(14, 2, 52, "apoc_facility:transit_case", {"facing": "east"})                # searchable #6
    b.set(20, 2, 52, "apoc_facility:weapon_rack", {"facing": "north", "display": "smg"})
    b.set(19, 4, 49, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Unlocked Logistics Warehouse (X=12..26, Y=0..6, Z=56..68)
    b.fill(12, 0, 56, 26, 0, 68, "apoc_facility:weathered_concrete")
    b.fill(12, 1, 56, 26, 6, 68, "apoc_facility:weathered_concrete")
    b.clear_air(13, 1, 57, 25, 4, 67)
    b.clear_air(26, 1, 61, 26, 2, 62)
    b.set(14, 1, 58, "apoc_facility:industrial_shelf", {"facing": "east", "condition": "stocked"})  # searchable #7
    b.set(14, 1, 60, "apoc_facility:supply_pallet", {"facing": "east"})
    b.set(14, 1, 62, "apoc_facility:oil_drum", {"facing": "east"})
    b.set(14, 1, 65, "apoc_facility:oil_drum", {"facing": "east"})
    b.set(19, 4, 62, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Vault #2: Key-Locked West Storage Vault (X=12..26, Y=0..6, Z=70..80, armory_grate_door + military_storage)
    b.build_locked_vault(12, 0, 70, 26, 6, 80)
    b.set(27, 1, 75, t["wall_accent"])
    b.clear_air(25, 2, 75, 26, 3, 75)
    b.set(25, 2, 74, "apoc_facility:reinforced_door_frame")
    b.set(25, 3, 74, "apoc_facility:reinforced_door_frame")
    b.set(25, 2, 76, "apoc_facility:reinforced_door_frame")
    b.set(25, 3, 76, "apoc_facility:reinforced_door_frame")
    b.set(25, 4, 75, "apoc_facility:reinforced_door_frame")
    b.place_door(25, 2, 75, "apoc_facility:armory_grate_door", "east", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    b.set(24, 3, 74, "apoc_facility:emergency_exit_button", {"facing": "west", "powered": "false"})
    b.set(14, 2, 72, "apoc_facility:equipment_crate", {"facing": "east"})             # searchable #8
    b.set(14, 2, 75, "apoc_facility:ration_box", {"facing": "east"})                  # searchable #9
    b.set(14, 2, 78, "apoc_facility:ammo_crate", {"facing": "east"})                  # searchable #10
    b.set(19, 4, 75, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # West Wing continuous rooftop railing + antenna (skip over vault/barracks roof stairs not needed or add stairs at Z=21)
    b.add_roof_railing(12, 7, 22, 26, 80, t["wall_accent"])

    # --- 6. North-East Wing: Field Hospital & Yellow-Card Pharmacy/Lab Vault (X=70..84, Z=22..46) -----------------
    b.fill(70, 0, 22, 84, 0, 35, "apoc_facility:weathered_concrete")
    b.fill(70, 1, 22, 84, 6, 35, "apoc_facility:weathered_concrete")
    b.clear_air(71, 1, 23, 83, 4, 34)
    b.clear_air(70, 1, 28, 70, 2, 29)  # Courtyard doorway from West
    b.set(71, 3, 28, "apoc_facility:exit_sign", {"facing": "east", "state": "on"})
    b.set(82, 1, 24, "apoc_facility:military_hospital_bed_head", {"facing": "west"})
    b.set(81, 1, 24, "apoc_facility:military_hospital_bed_foot", {"facing": "west"})
    b.set(82, 1, 26, "apoc_facility:military_hospital_bed_head", {"facing": "west"})
    b.set(81, 1, 26, "apoc_facility:military_hospital_bed_foot", {"facing": "west"})
    b.set(82, 1, 28, "apoc_facility:iv_stand", {"facing": "west"})
    b.set(80, 1, 28, "apoc_facility:medical_screen", {"facing": "north"})
    b.set(82, 1, 30, "apoc_facility:field_stretcher", {"facing": "west"})
    b.set(74, 1, 24, "apoc_facility:first_aid_kit", {"facing": "south"})              # searchable #11
    b.set(76, 1, 32, "apoc_facility:field_operating_table", {"facing": "north"})
    b.set(76, 4, 32, "apoc_facility:surgical_lamp", {"facing": "north", "state": "on"})
    b.set(77, 1, 32, "apoc_facility:vital_monitor", {"facing": "west", "state": "on"})
    b.set(74, 1, 33, "apoc_facility:autoclave_sterilizer", {"facing": "north"})
    b.set(75, 4, 26, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(80, 4, 31, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Vault #3: Yellow-Card Pharmacy & Lab Vault (X=70..84, Y=0..6, Z=36..46, 6-sided 2-layer)
    b.build_locked_vault(70, 0, 36, 84, 6, 46)
    b.set(69, 1, 41, t["wall_accent"])
    b.clear_air(70, 2, 41, 71, 3, 41)
    b.set(71, 2, 40, "apoc_facility:reinforced_door_frame")
    b.set(71, 3, 40, "apoc_facility:reinforced_door_frame")
    b.set(71, 2, 42, "apoc_facility:reinforced_door_frame")
    b.set(71, 3, 42, "apoc_facility:reinforced_door_frame")
    b.set(71, 4, 41, "apoc_facility:reinforced_door_frame")
    b.place_door(71, 2, 41, "apoc_facility:vault_steel_door", "west", hinge="left", lock_categories=None)
    b.place_reader(69, 3, 40, "west", ["apoc_facility:military_hospital"])           # YELLOW KEYCARD
    b.set(72, 3, 40, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    b.set(70, 3, 38, "apoc_facility:reinforced_viewport", {"facing": "west"})
    b.set(71, 3, 38, "apoc_facility:reinforced_viewport", {"facing": "west"})
    b.set(82, 2, 38, "apoc_facility:medicine_cabinet", {"facing": "west"})            # searchable #12
    b.set(82, 2, 40, "apoc_facility:first_aid_kit", {"facing": "west"})               # searchable #13
    b.set(82, 2, 43, "apoc_facility:hazmat_rack", {"facing": "west"})
    b.set(76, 2, 44, "apoc_facility:rugged_terminal", {"facing": "north", "state": "on"})
    b.set(77, 4, 41, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.add_roof_railing(70, 7, 22, 84, 46, t["wall_accent"])

    # --- 7. East-Central Open-Sky Mortar Artillery Revetment (X=70..84, Z=50..62, zero roof overhead!) -------------
    for z in range(50, 63):
        b.set(84, 1, z, "apoc_facility:sandbag", {"facing": "east", "layers": "2", "damaged": "false"})
        if z not in (55, 56):
            b.set(70, 1, z, "apoc_facility:sandbag", {"facing": "west", "layers": "2", "damaged": "false"})
    for x in range(70, 85):
        b.set(x, 1, 50, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
        b.set(x, 1, 62, "apoc_facility:sandbag", {"facing": "south", "layers": "2", "damaged": "false"})
    b.set(75, 1, 55, "apoc_facility:mortar", {"facing": "east", "broken": "false"})  # Mortar #1 (open sky!)
    b.set(79, 1, 58, "apoc_facility:mortar", {"facing": "east", "broken": "false"})  # Mortar #2 (open sky!)
    b.set(72, 1, 52, "apoc_facility:ammo_shelf", {"facing": "south"})                # searchable #14
    b.set(73, 1, 59, "apoc_facility:tactical_map_table", {"facing": "east"})
    b.set(82, 1, 52, "apoc_facility:supply_pallet", {"facing": "west"})

    # --- 8. South-East Wing: Key Armory + Ground Blast-Walled Munitions Bunker (X=68..80, Z=66..83) ------------------
    # Vault #4: Key Armory (vault_steel_door + military_armory)
    b.build_locked_vault(68, 0, 66, 80, 6, 74)
    b.set(67, 1, 70, t["wall_accent"])
    b.clear_air(68, 2, 70, 69, 3, 70)
    b.set(69, 2, 69, "apoc_facility:reinforced_door_frame")
    b.set(69, 3, 69, "apoc_facility:reinforced_door_frame")
    b.set(69, 2, 71, "apoc_facility:reinforced_door_frame")
    b.set(69, 3, 71, "apoc_facility:reinforced_door_frame")
    b.set(69, 4, 70, "apoc_facility:reinforced_door_frame")
    b.place_door(69, 2, 70, "apoc_facility:vault_steel_door", "west", hinge="left",
                 lock_categories=["apoc_facility:military_armory"], lock_mode="key")
    b.set(70, 3, 69, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    b.set(78, 2, 68, "apoc_facility:gun_workbench", {"facing": "west"})
    b.set(73, 2, 68, "apoc_facility:weapon_rack", {"facing": "south", "display": "rifle"})
    b.set(74, 2, 68, "apoc_facility:weapon_rack", {"facing": "south", "display": "shotgun"})
    b.set(76, 2, 68, "apoc_facility:weapon_rack", {"facing": "south", "display": "smg"})
    b.set(78, 2, 71, "apoc_facility:ammo_crate", {"facing": "west"})                  # searchable #15
    b.set(78, 2, 72, "apoc_facility:equipment_crate", {"facing": "west"})             # searchable #16
    b.set(74, 4, 70, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Vault #5: Ground Blast-Walled Munitions Bunker (blast_airlock_door + key military_armory!)
    b.build_locked_vault(68, 0, 75, 80, 6, 83)
    b.set(67, 1, 79, t["wall_accent"])
    b.clear_air(68, 2, 79, 69, 3, 79)
    b.set(69, 2, 78, "apoc_facility:reinforced_door_frame")
    b.set(69, 3, 78, "apoc_facility:reinforced_door_frame")
    b.set(69, 2, 80, "apoc_facility:reinforced_door_frame")
    b.set(69, 3, 80, "apoc_facility:reinforced_door_frame")
    b.set(69, 4, 79, "apoc_facility:reinforced_door_frame")
    b.place_door(69, 2, 79, "apoc_facility:vault_steel_door", "west", hinge="left",
                 lock_categories=["apoc_facility:military_armory"], lock_mode="key")
    b.set(70, 3, 78, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})
    b.set(67, 3, 78, "apoc_facility:military_sign", {"facing": "west", "symbol": "hazard"})
    b.set(68, 3, 77, "apoc_facility:reinforced_vent_seal", {"facing": "west"})
    b.set(69, 3, 77, "apoc_facility:reinforced_armor_lining")
    b.set(78, 2, 77, "apoc_facility:ordnance_rack", {"facing": "west"})
    b.set(78, 2, 79, "apoc_facility:armor_stand_military", {"facing": "west"})
    b.set(73, 2, 81, "apoc_facility:weapon_case_right", {"facing": "north"})
    b.set(74, 2, 81, "apoc_facility:weapon_case_left", {"facing": "north"})         # searchable #17
    b.set(78, 2, 81, "apoc_facility:ammo_shelf", {"facing": "west"})                  # searchable #18
    b.set(74, 4, 79, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.add_roof_railing(68, 7, 66, 80, 83, t["wall_accent"])

    # --- 9. Center-South Command HQ (X=38..58, Y=0..7, Z=48..74) + U-Turn Underground Stairwell ------------------
    b.fill(38, 0, 48, 58, 0, 74, "apoc_facility:weathered_concrete")
    b.fill(38, 1, 48, 58, 6, 74, "apoc_facility:weathered_concrete")
    for cx, cz in ((38, 48), (58, 48), (38, 74), (58, 74)):
        b.fill(cx, 1, cz, cx, 6, cz, t["wall_accent"])
    b.clear_air(39, 1, 49, 57, 4, 73)
    b.clear_air(47, 1, 48, 49, 3, 48)  # wide 3x3 North HQ entrance
    b.set(47, 4, 47, "apoc_facility:exit_sign", {"facing": "north", "state": "on"})
    b.set(45, 2, 47, "apoc_facility:military_sign", {"facing": "north", "symbol": "shield"})
    b.set(51, 2, 47, "apoc_facility:military_sign", {"facing": "north", "symbol": "restricted"})
    # twin exterior sentinel auto_turret props flanking HQ main doors
    b.set(43, 1, 47, "apoc_facility:auto_turret", {"facing": "north", "broken": "false"})
    b.set(53, 1, 47, "apoc_facility:auto_turret", {"facing": "north", "broken": "false"})

    # Command HQ Interior
    b.set(52, 1, 52, "apoc_facility:tactical_map_table", {"facing": "west"})
    b.set(57, 2, 52, "apoc_facility:briefing_board", {"facing": "west"})
    b.set(56, 1, 56, "apoc_facility:radio_station", {"facing": "west", "state": "on"})
    b.set(56, 1, 57, "apoc_facility:rugged_terminal", {"facing": "west", "state": "on"})
    b.set(56, 1, 60, "apoc_facility:industrial_shelf", {"facing": "west", "condition": "stocked"})  # searchable #19
    b.set(56, 1, 65, "apoc_facility:folding_table", {"facing": "west"})
    b.set(54, 1, 65, "apoc_facility:folding_chair", {"facing": "east"})
    b.set(44, 4, 53, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(53, 4, 58, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(53, 4, 67, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Exterior East stairs climbing to HQ Command Roof Y=7 (X=59, Z=66..60 -> (58, 7, 60))
    for idx, sz in enumerate((66, 65, 64, 63, 62, 61)):
        sy = 1 + idx
        if sy > 1:
            b.fill(59, 1, sz, 59, sy - 1, sz, t["wall_accent"])
        b.set(59, sy, sz, t["stairs"], {"facing": "north", "half": "bottom", "shape": "straight"})
    b.add_roof_railing(38, 7, 48, 58, 74, t["wall_accent"], skip_cells={(58, 60), (58, 61)})
    b.set(48, 7, 62, "apoc_facility:comms_antenna", {"facing": "north"})

    # --- 10. Giant Underground 2-Layer Blast-Walled Command Bunker Monolith (X=36..88, Y=-14..-3, Z=32..55) ----------
    # Entire underground block enclosed by 6-sided double indestructible walls! Interior Y=-12..-5 (8 blocks tall)
    b.build_locked_vault(36, -14, 32, 88, -3, 55)

    # U-turn Stairwell inside X=40..48, Z=56..63 descending from HQ Floor (41, 1, 57) down to Vestibule (47, -12, 56)
    b.fill(39, -14, 56, 49, -1, 63, "apoc_facility:weathered_concrete")
    b.clear_air(40, 1, 58, 48, 4, 63)  # Open HQ ground-floor stairwell opening (railing around edge on Y=1!)
    for rx in range(42, 49):
        b.set(rx, 1, 58, "apoc_facility:catwalk_railing", {"facing": "south"})
    b.set(39, 1, 63, "apoc_facility:catwalk_railing", {"facing": "east"})
    for rz in range(59, 64):
        b.set(48, 1, rz, "apoc_facility:catwalk_railing", {"facing": "west"})

    stair_steps = [
        (41, 0, 58, "south"), (40, 0, 58, "south"),
        (41, -1, 59, "south"), (40, -1, 59, "south"),
        (41, -2, 60, "south"), (40, -2, 60, "south"),
        (41, -3, 61, "south"), (40, -3, 61, "south"),
        (41, -4, 62, "south"), (40, -4, 62, "south"),
    ]
    stair_checks = _add_stair_flight(b, stair_steps, "apoc_facility:weathered_concrete", 4)
    # Bottom turn landing at Z=63 (feet Y=-4) + step East X=45 -> Flight 2 X=46..47 going North
    for lx in range(40, 45):
        b.fill(lx, -6, 63, lx, -5, 63, "apoc_facility:weathered_concrete")
        b.clear_air(lx, -4, 63, lx, 4, 63)
    stair_checks += _add_stair_flight(b, [(45, -5, 63, "east")], "apoc_facility:weathered_concrete", 4)
    # East bottom turn landing at Z=63, X=46..47 (feet Y=-5) before Flight 2 descends North
    for lx in (46, 47):
        b.fill(lx, -7, 63, lx, -6, 63, "apoc_facility:weathered_concrete")
        b.clear_air(lx, -5, 63, lx, 4, 63)
        stair_checks.append((lx, -5, 63))
    flight2 = [
        (46, -6, 62, "north"), (47, -6, 62, "north"),
        (46, -7, 61, "north"), (47, -7, 61, "north"),
        (46, -8, 60, "north"), (47, -8, 60, "north"),
        (46, -9, 59, "north"), (47, -9, 59, "north"),
        (46, -10, 58, "north"), (47, -10, 58, "north"),
        (46, -11, 57, "north"), (47, -11, 57, "north"),
    ]
    # Use ceiling capped cleanly at Y=-3 inside shaft under HQ solid Y=0 floor slab where below -6
    for sx, fy, sz, facing in flight2:
        b.fill(sx, fy - 2, sz, sx, fy - 2, sz, "apoc_facility:weathered_concrete")
        b.set(sx, fy - 1, sz, "apoc_facility:weathered_concrete_stairs", {"facing": facing, "half": "bottom", "shape": "straight"})
        b.clear_air(sx, fy, sz, sx, -1 if fy <= -6 else 4, sz)
        stair_checks.append((sx, fy, sz))
    # Underground Airlock Vestibule Z=56, X=45..48 (floor Y=-13, feet Y=-12, ceiling concrete Y=-8)
    b.fill(44, -14, 56, 48, -13, 56, "apoc_facility:weathered_concrete")
    b.clear_air(45, -12, 56, 48, -9, 56)
    b.set(46, -10, 56, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    stair_checks.append((47, -12, 56))

    # Blue-Card Blast Airlock Entrance into Underground Monolith at Z=54 (X=47)
    b.set(47, -13, 55, "apoc_facility:reinforced_door_frame")
    b.clear_air(47, -12, 55, 47, -11, 55)
    b.set(46, -12, 54, "apoc_facility:reinforced_door_frame")
    b.set(46, -11, 54, "apoc_facility:reinforced_door_frame")
    b.set(48, -12, 54, "apoc_facility:reinforced_door_frame")
    b.set(48, -11, 54, "apoc_facility:reinforced_door_frame")
    b.set(47, -10, 54, "apoc_facility:reinforced_door_frame")
    b.place_door(47, -12, 54, "apoc_facility:blast_airlock_door", "south", hinge="left", lock_categories=None)
    b.place_reader(46, -11, 56, "south", ["apoc_facility:modern_base"])                # BLUE KEYCARD
    b.set(46, -11, 53, "apoc_facility:emergency_exit_button", {"facing": "north", "powered": "false"})

    # Rich Multi-Zone Underground Command Bunker Interior (X=38..86, Y=-12..-3, Z=34..53)
    # 1) Tactical War Room & Server Core (X=38..56, Z=34..53)
    b.set(43, -12, 43, "apoc_facility:tactical_map_table", {"facing": "north"})
    b.set(44, -12, 43, "apoc_facility:tactical_map_table", {"facing": "north"})
    b.set(39, -11, 43, "apoc_facility:briefing_board", {"facing": "east"})
    b.set(39, -12, 36, "apoc_facility:radio_station", {"facing": "south", "state": "on"})
    b.set(40, -12, 36, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    b.set(41, -12, 36, "apoc_facility:rugged_terminal", {"facing": "south", "state": "on"})
    for sx in (48, 50, 52):
        for sz in (36, 37, 38):
            b.set(sx, -12, sz, "apoc_facility:server_rack", {"facing": "west", "state": "on"})
            b.set(sx, -11, sz, "apoc_facility:server_rack", {"facing": "west", "state": "on"})
    b.set(55, -12, 44, "apoc_facility:magitech_conduit", {"facing": "north", "state": "on"})
    b.set(55, -11, 44, "apoc_facility:magitech_conduit", {"facing": "north", "state": "on"})
    b.set(55, -12, 47, "apoc_facility:magitech_conduit", {"facing": "north", "state": "on"})
    b.set(55, -11, 47, "apoc_facility:magitech_conduit", {"facing": "north", "state": "on"})

    # 2) Subterranean Medical & Decon Bay (X=58..70, Z=34..53)
    b.set(62, -12, 37, "apoc_facility:field_operating_table", {"facing": "north"})
    b.set(62, -5, 37, "apoc_facility:surgical_lamp", {"facing": "north", "state": "on"})
    b.set(63, -12, 37, "apoc_facility:vital_monitor", {"facing": "west", "state": "on"})
    b.set(60, -12, 35, "apoc_facility:hazmat_rack", {"facing": "south"})
    b.set(61, -12, 35, "apoc_facility:hazmat_rack", {"facing": "south"})
    b.set(66, -12, 35, "apoc_facility:medicine_cabinet", {"facing": "south"})           # searchable #20

    # 3) Subterranean Strategic Reserve Vault Gallery (X=72..86, Z=34..53)
    for z in (36, 38, 40):
        b.set(86, -12, z, "apoc_facility:weapon_rack", {"facing": "west", "display": "rifle" if z == 36 else "smg"})
    b.set(85, -12, 43, "apoc_facility:gun_workbench", {"facing": "west"})
    b.set(85, -12, 45, "apoc_facility:ordnance_rack", {"facing": "west"})
    b.set(85, -12, 47, "apoc_facility:armor_stand_military", {"facing": "west"})
    b.set(85, -12, 50, "apoc_facility:equipment_crate", {"facing": "west"})            # searchable #21
    b.set(82, -12, 52, "apoc_facility:ammo_crate", {"facing": "north"})                # searchable #22
    b.set(78, -12, 52, "apoc_facility:weapon_case_right", {"facing": "north"})
    b.set(79, -12, 52, "apoc_facility:weapon_case_left", {"facing": "north"})          # searchable #23
    b.set(75, -12, 52, "apoc_facility:transit_case", {"facing": "north"})              # searchable #24

    # Bright ceiling industrial lamp grid, tactical floor floodlights & concrete pillars inside bunker (Y=-5)
    for cx in (41, 47, 53, 59, 65, 71, 77, 83):
        for cz in (37, 44, 50):
            b.set(cx, -5, cz, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(41, -12, 41, "apoc_facility:floodlight", {"facing": "east", "state": "on"})
    b.set(73, -12, 44, "apoc_facility:floodlight", {"facing": "east", "state": "on"})
    for px, pz in ((56, 40), (56, 49), (71, 40), (71, 49)):
        b.fill(px, -12, pz, px, -5, pz, "apoc_facility:weathered_concrete")

    # --- 11. Global Auto-Connect & Strict Audits BEFORE Jigsaw Slicing ------------------------------------------------
    b.auto_connect_blocks()
    b.audit(
        locked_seeds=[
            (18, 2, 49),    # Vault #1: Green-Card Barracks Officer Vault
            (18, 2, 75),    # Vault #2: Key-Locked West Storage Vault
            (77, 2, 41),    # Vault #3: Yellow-Card Hospital Pharmacy/Lab Vault
            (74, 2, 70),    # Vault #4: Key-Locked SE Armory Vault
            (74, 2, 79),    # Vault #5: Key-Locked SE Ground Blast Munitions Bunker
            (50, -12, 43),  # Vault #6: Giant Underground 2-Layer Blast Command Monolith
        ],
        entrance_seed=(51, 1, 1),
        unlocked_targets=[
            (48, 1, 29),    # Central Helipad
            (55, 1, 27),    # Power Yard beside trailer_generators
            (10, 8, 14),    # NW Tower HMG #1 gunner deck
            (85, 8, 14),    # NE Tower HMG #2 gunner deck
            (47, 7, 12),    # Gatehouse Overwatch HMG #3
            (10, 8, 87),    # SW Tower HMG #4 gunner deck
            (85, 8, 86),    # SE Radar Tower deck
            (18, 1, 28),    # West Barracks
            (18, 1, 38),    # West Mess Hall
            (27, 2, 49),    # Step outside Green-Card Vault #1
            (18, 1, 62),    # West Logistics Warehouse
            (27, 2, 75),    # Step outside Key Storage Vault #2
            (78, 1, 28),    # NE Field Hospital Triage
            (69, 2, 41),    # Step outside Yellow-Card Vault #3
            (76, 1, 56),    # Open-Sky Mortar Artillery Pit
            (67, 2, 70),    # Step outside Key Armory Vault #4
            (67, 2, 79),    # Step outside Key Blast Munitions Bunker Vault #5
            (48, 1, 54),    # Command HQ Ground Floor
            (55, 7, 62),    # Command HQ Roof
            (47, -12, 56),  # Underground Airlock Vestibule outside Blue-Card Reader!
        ],
        reader_door_pairs=[
            ((27, 3, 48), (25, 2, 49)),
            ((69, 3, 40), (71, 2, 41)),
            ((46, -11, 56), (47, -12, 54)),
        ],
        stair_headroom_checks=stair_checks,
    )

    container_count = sum(1 for (name, _p, _n) in b.cells.values() if name in SEARCHABLE_CONTAINERS)
    assert container_count == 24, f"Expected 24 searchable containers in military_base, found {container_count}"
    hmg_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:heavy_machine_gun")
    assert hmg_count == 4, f"Expected 4 heavy_machine_guns, found {hmg_count}"
    mortar_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:mortar")
    assert mortar_count == 2, f"Expected 2 mortars, found {mortar_count}"
    sl_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:searchlight")
    assert sl_count == 4, f"Expected 4 searchlights, found {sl_count}"
    mast_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:mast_head")
    assert mast_count == 5, f"Expected 5 light masts, found {mast_count}"
    turret_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:auto_turret")
    assert turret_count == 2, f"Expected 2 auto_turrets, found {turret_count}"

    tiles_meta = export_jigsaw_tiles(b, theme_name)
    return b, tiles_meta


def _tile_bounds(tx: int, ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    """Return (ox, oy, oz, sx, sy, sz) in global base coords (9 surface 32x36x32 Y=-4..31, 2 deep 32x12x32 Y=-16..-5)."""
    ox = tx * 32
    oz = tz * 32
    if ty == 1:
        return ox, -4, oz, 32, 36, 32
    return ox, -16, oz, 32, 12, 32


def _write_sparse_nbt(path: Path, sx: int, sy: int, sz: int, cells: dict, block_entities: dict) -> int:
    path.parent.mkdir(parents=True, exist_ok=True)
    palette: list[tuple[str, tuple[tuple[str, str], ...]]] = []
    palette_idx: dict[tuple[str, tuple[tuple[str, str], ...]], int] = {}
    blocks = []

    for (x, y, z) in sorted(cells):
        name, props = cells[(x, y, z)]
        if name == "minecraft:structure_void":
            continue
        key = (name, tuple(sorted(props.items())))
        idx = palette_idx.get(key)
        if idx is None:
            idx = len(palette)
            palette_idx[key] = idx
            palette.append(key)
        entry = {"pos": nbt_list(3, [x, y, z]), "state": nbt_int(idx)}
        if (x, y, z) in block_entities:
            entry["nbt"] = nbt_compound(block_entities[(x, y, z)])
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
    with gzip.GzipFile(filename=path, mode="wb", mtime=0) as f:
        f.write(raw)
    return len(blocks)


def _write_pool(variant: str, name: str, templates: list[str]) -> None:
    path = POOL_BASE / variant / f"{name}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    doc = {
        "fallback": "minecraft:empty",
        "elements": [
            {
                "weight": 1,
                "element": {
                    # The start piece's floor is Y=0, four layers up from its bottom: the land comes up to that.
                    **({"element_type": "apoc_facility:sunk_pool_element", "ground_level": -TILE_BOTTOM} if name == "start"
                       else {"element_type": "minecraft:single_pool_element"}),
                    "location": f"apoc_facility:military_base/{variant}/{tpl}",
                    "projection": "rigid",
                    "processors": f"apoc_facility:military_base/{tpl}" if tpl in TILES_PROCESSED else "minecraft:empty",
                },
            }
            for tpl in templates
        ],
    }
    path.write_text(json.dumps(doc, indent=2) + "\n", encoding="utf-8")


def export_jigsaw_tiles(b: BaseWorld, variant: str) -> list[dict]:
    active_tiles = [
        (0, 1, 0), (1, 1, 0), (2, 1, 0),
        (0, 1, 1), (1, 1, 1), (2, 1, 1),
        (0, 1, 2), (1, 1, 2), (2, 1, 2),
        (1, 0, 1), (2, 0, 1),
    ]
    raw: dict[tuple[int, int, int], tuple[dict, dict, tuple[int, int, int]]] = {}
    for tk in active_tiles:
        ox, oy, oz, sx, sy, sz = _tile_bounds(*tk)
        raw[tk] = ({}, {}, (sx, sy, sz))

    for (x, y, z), (name, props, be) in b.cells.items():
        tx = x // 32
        ty = 1 if y >= -4 else 0
        tz = z // 32
        tk = (tx, ty, tz)
        if tk not in raw:
            raise AssertionError(f"Non-void cell {(x, y, z)} ({name}) fell outside active jigsaw tiles: {tk}")
        ox, oy, oz, sx, sy, sz = _tile_bounds(*tk)
        lx, ly, lz = x - ox, y - oy, z - oz
        raw[tk][0][(lx, ly, lz)] = (name, props)
        if be is not None:
            raw[tk][1][(lx, ly, lz)] = be

    # BFS spanning tree from root (1, 1, 1)
    root = (1, 1, 1)
    parent: dict[tuple[int, int, int], tuple[tuple[int, int, int], str] | None] = {root: None}
    q = deque([root])
    order = []
    dirs = [
        ((1, 0, 0), "east"), ((-1, 0, 0), "west"),
        ((0, 0, 1), "south"), ((0, 0, -1), "north"),
        ((0, 1, 0), "up"), ((0, -1, 0), "down"),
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
    assert len(order) == len(active_tiles), "Unconnected jigsaw tile in spanning tree"

    def find_clean_seam(p_tk, face, c_tk):
        pc, pe, (psx, psy, psz) = raw[p_tk]
        cc, ce, (csx, csy, csz) = raw[c_tk]
        # Candidate points: prioritize non-BE air or concrete at surface Y=0 (ly=4) or seam faces
        cands = []
        if face == "east":
            for lz in range(4, 28):
                for ly in (4, 5, 6, 3):
                    cands.append(((31, ly, lz), (0, ly, lz)))
        elif face == "west":
            for lz in range(4, 28):
                for ly in (4, 5, 6, 3):
                    cands.append(((0, ly, lz), (31, ly, lz)))
        elif face == "south":
            for lx in range(4, 28):
                for ly in (4, 5, 6, 3):
                    cands.append(((lx, ly, 31), (lx, ly, 0)))
        elif face == "north":
            for lx in range(4, 28):
                for ly in (4, 5, 6, 3):
                    cands.append(((lx, ly, 0), (lx, ly, 31)))
        elif face == "down":
            for lx in range(4, 28):
                for lz in range(4, 28):
                    cands.append(((lx, 0, lz), (lx, csy - 1, lz)))
        for ppos, cpos in cands:
            if ppos in pe or cpos in ce:
                continue
            pname = pc.get(ppos, ("minecraft:structure_void", {}))[0]
            cname = cc.get(cpos, ("minecraft:structure_void", {}))[0]
            if pname != "minecraft:structure_void" and cname != "minecraft:structure_void":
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
            "pool": "minecraft:empty" if pool == "empty" else f"apoc_facility:military_base/{variant}/{pool}",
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

    # Root start anchor at local (16, 4, 16) = global (48, 0, 48) flush at Y=0 inside Parade Ground!
    put_jigsaw(raw[root][0], raw[root][1], (16, 4, 16), "up", "base_anchor", "none", "empty")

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
    _write_pool(variant, "start", ["tile_1_1_1"])
    return meta


def main() -> None:
    for variant in ("woodland", "desert"):
        _world, tiles = build_variant(variant)
        total = sum(m["blocks"] for m in tiles)
        print(f"Wrote {variant}: {len(tiles)} jigsaw tiles, {total} total non-void blocks.")


if __name__ == "__main__":
    main()
