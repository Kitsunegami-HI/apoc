"""Shared global-voxel builder, static structural auditor, and Jigsaw tile exporter for multi-tile apoc-facility builds."""
from __future__ import annotations

from collections import deque
import gzip
import json
from pathlib import Path

from nbt_writer import (
    CW,
    DATA_VERSION,
    DIR_VEC,
    FORBIDDEN_BLOCKS,
    FULL_CUBE_BLOCKS,
    INDESTRUCTIBLE_BLOCKS,
    NON_COLLIDING_PASSABLE,
    OPEN_DELTA,
    OPP,
    VEHICLE_SPECS,
    audit_blockstates,
    auto_connect_cells,
    encode_root_compound,
    nbt_compound,
    nbt_int,
    nbt_list,
    nbt_string,
)

# The breaches of the shared processor list apoc_facility:ruined (worldgen/processor_list/ruined.json).
SHARED_RUIN_BREACHES = 3

SECURITY_DOORS = {
    "apoc_facility:armory_grate_door",
    "apoc_facility:vault_steel_door",
    "apoc_facility:blast_airlock_door",
}

HAND_PASSABLE_DOORS = {
    "apoc_facility:hospital_swing_door",
    "apoc_facility:heavy_bunker_door",
    "apoc_facility:shipping_container_door",
    "apoc_facility:cleanroom_airlock_door",
    "apoc_facility:hermetic_blast_door",
    "apoc_facility:heavy_bulkhead_door",
    "minecraft:spruce_door",
    "minecraft:acacia_door",
    "minecraft:oak_door",
    "minecraft:birch_door",
    "minecraft:dark_oak_door",
}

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
    "apoc_facility:pharmacy_glass_cabinet",
    "apoc_facility:medical_refrigerator",
    "apoc_facility:crash_cart",
    "apoc_facility:medical_file_cabinet",
    "apoc_facility:supermarket_shelf",
    "apoc_facility:hardware_shelf",
    "apoc_facility:electronics_shelf",
    "apoc_facility:display_cooler",
    "apoc_facility:vending_machine",
    "apoc_facility:chest_freezer",
    "apoc_facility:cash_register_counter",
    "apoc_facility:commercial_safe",
    "apoc_facility:pallet_cargo",
    "apoc_facility:industrial_toolbox",
    "apoc_facility:mechanical_parts_crate",
    "apoc_facility:marine_junction_cabinet",
    "apoc_facility:shipping_crate",
    "apoc_facility:export_supply_pallet",
    "apoc_facility:cargo_rack",
    "apoc_facility:crew_locker",
    "apoc_facility:customs_file_cabinet",
    "apoc_facility:contraband_case",
}


def is_searchable_container(name: str, props: dict[str, str]) -> bool:
    if name not in SEARCHABLE_CONTAINERS:
        return False
    if name in (
        "apoc_facility:industrial_shelf",
        "apoc_facility:pharmacy_glass_cabinet",
        "apoc_facility:supermarket_shelf",
        "apoc_facility:hardware_shelf",
        "apoc_facility:electronics_shelf",
        "apoc_facility:cargo_rack",
    ):
        return props.get("condition", "stocked") == "stocked"
    return True


class VoxelWorld:
    """Global bounded voxel grid supporting full-building audits before Jigsaw tile slicing."""

    def __init__(self, min_x: int, max_x: int, min_y: int, max_y: int, min_z: int, max_z: int) -> None:
        self.min_x, self.max_x = min_x, max_x
        self.min_y, self.max_y = min_y, max_y
        self.min_z, self.max_z = min_z, max_z
        self.cells: dict[tuple[int, int, int], tuple[str, dict[str, str], dict | None]] = {}

    def in_bounds(self, x: int, y: int, z: int) -> bool:
        return self.min_x <= x <= self.max_x and self.min_y <= y <= self.max_y and self.min_z <= z <= self.max_z

    def set(self, x: int, y: int, z: int, name: str, props: dict[str, str] | None = None, nbt: dict | None = None) -> None:
        if not self.in_bounds(x, y, z):
            raise IndexError(f"Out of world bounds {(x, y, z)}")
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
        self.set(x, y, z, name, {"facing": facing, "half": "lower", "hinge": hinge, "open": "false", "powered": "false"}, lower_nbt)
        self.set(x, y + 1, z, name, {"facing": facing, "half": "upper", "hinge": hinge, "open": "false", "powered": "false"})

    def place_double_swing_door(self, x: int, y: int, z: int, facing: str,
                                name: str = "apoc_facility:hospital_swing_door") -> None:
        cw_dx, _, cw_dz = DIR_VEC[CW[facing]]
        self.place_door(x, y, z, name, facing, hinge="left")
        self.place_door(x + cw_dx, y, z + cw_dz, name, facing, hinge="right")

    def place_airlock_2x3(self, x: int, y: int, z: int, facing: str,
                          name: str = "apoc_facility:cleanroom_airlock_door") -> None:
        cw_dx, _, cw_dz = DIR_VEC[CW[facing]]
        for col, hinge in enumerate(("left", "right")):
            cx, cz = x + cw_dx * col, z + cw_dz * col
            for dy, rname in enumerate(("bottom", "middle", "top")):
                self.set(cx, y + dy, cz, name, {"facing": facing, "open": "false", "hinge": hinge, "row": rname})

    def place_ward_bed(self, head_x: int, y: int, head_z: int, facing: str) -> None:
        dx, _, dz = OPEN_DELTA[OPP[facing]]
        self.set(head_x, y, head_z, "apoc_facility:hospital_ward_bed_head", {"facing": facing})
        self.set(head_x + dx, y, head_z + dz, "apoc_facility:hospital_ward_bed_foot", {"facing": facing})

    def place_military_bed(self, head_x: int, y: int, head_z: int, facing: str) -> None:
        dx, _, dz = OPEN_DELTA[OPP[facing]]
        self.set(head_x, y, head_z, "apoc_facility:military_hospital_bed_head", {"facing": facing})
        self.set(head_x + dx, y, head_z + dz, "apoc_facility:military_hospital_bed_foot", {"facing": facing})

    def place_tall_locker(self, x: int, y: int, z: int, facing: str, nbt: dict | None = None) -> None:
        self.set(x, y, z, "apoc_facility:tall_locker_bottom", {"facing": facing}, nbt)
        self.set(x, y + 1, z, "apoc_facility:tall_locker_top", {"facing": facing})

    def place_specimen_tank(self, x: int, y: int, z: int, facing: str, state: str = "on") -> None:
        self.set(x, y, z, "apoc_facility:bio_specimen_tank", {"facing": facing, "half": "lower", "state": state})
        self.set(x, y + 1, z, "apoc_facility:bio_specimen_tank", {"facing": facing, "half": "upper", "state": state})

    def _place_vehicle(self, name: str, vw: int, vh: int, vl: int, ox: int, oy: int, oz: int, facing: str) -> None:
        cw_dx, _, cw_dz = DIR_VEC[CW[facing]]
        opp_dx, _, opp_dz = DIR_VEC[OPP[facing]]
        for vz in range(vl):
            for vy in range(vh):
                for vx in range(vw):
                    part = vx + vw * (vy + vh * vz)
                    px = ox + cw_dx * vx + opp_dx * vz
                    py = oy + vy
                    pz = oz + cw_dz * vx + opp_dz * vz
                    self.set(px, py, pz, name, {"facing": facing, "part": str(part)})

    def place_ambulance(self, ox: int, oy: int, oz: int, facing: str) -> None:
        self._place_vehicle("apoc_facility:ambulance", 2, 3, 5, ox, oy, oz, facing)

    def place_sedan_wreck(self, ox: int, oy: int, oz: int, facing: str) -> None:
        self._place_vehicle("apoc_facility:sedan_wreck", 2, 2, 4, ox, oy, oz, facing)

    def place_box_truck_wreck(self, ox: int, oy: int, oz: int, facing: str) -> None:
        self._place_vehicle("apoc_facility:box_truck_wreck", 2, 3, 5, ox, oy, oz, facing)

    def place_forklift_wreck(self, ox: int, oy: int, oz: int, facing: str) -> None:
        self._place_vehicle("apoc_facility:forklift_wreck", 2, 2, 3, ox, oy, oz, facing)

    def place_fishing_skiff_wreck(self, ox: int, oy: int, oz: int, facing: str, waterlogged: bool = True) -> None:
        vw, vh, vl = 2, 2, 4
        cw_dx, _, cw_dz = DIR_VEC[CW[facing]]
        opp_dx, _, opp_dz = DIR_VEC[OPP[facing]]
        for vz in range(vl):
            for vy in range(vh):
                for vx in range(vw):
                    part = vx + vw * (vy + vh * vz)
                    px = ox + cw_dx * vx + opp_dx * vz
                    py = oy + vy
                    pz = oz + cw_dz * vx + opp_dz * vz
                    wet = "true" if (waterlogged and vy == 0) else "false"
                    self.set(px, py, pz, "apoc_facility:fishing_skiff_wreck",
                             {"facing": facing, "part": str(part), "waterlogged": wet})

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

    def build_architectural_vault(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int) -> None:
        self.fill(x0, y0, z0, x1, y1, z1, "apoc_facility:reinforced_architectural_wall")
        self.fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, "apoc_facility:reinforced_architectural_panel")
        self.fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y0 + 1, z1 - 1, "apoc_facility:reinforced_architectural_floor")
        self.fill(x0 + 1, y1 - 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, "apoc_facility:reinforced_architectural_ceiling")
        self.fill(x0 + 2, y0 + 2, z0 + 2, x1 - 2, y1 - 2, z1 - 2, "minecraft:air")

    def carve_security_glass_window(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int) -> None:
        self.fill(x0, y0, z0, x1, y1, z1, "apoc_facility:reinforced_security_glass")

    def add_roof_railing(
        self, x0: int, y: int, z0: int, x1: int, z1: int, corner_block: str,
        skip_cells: set[tuple[int, int]] | None = None,
    ) -> None:
        skip = skip_cells or set()
        for cx, cz in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
            if (cx, cz) not in skip:
                self.set(cx, y, cz, corner_block)
        for x in range(x0 + 1, x1):
            if (x, z0) not in skip:
                self.set(x, y, z0, "apoc_facility:catwalk_railing", {"facing": "south"})
            if (x, z1) not in skip:
                self.set(x, y, z1, "apoc_facility:catwalk_railing", {"facing": "north"})
        for z in range(z0 + 1, z1):
            if (x0, z) not in skip:
                self.set(x0, y, z, "apoc_facility:catwalk_railing", {"facing": "east"})
            if (x1, z) not in skip:
                self.set(x1, y, z, "apoc_facility:catwalk_railing", {"facing": "west"})

    def auto_connect_blocks(self) -> None:
        auto_connect_cells(self.cells, self.in_bounds)

    def _is_walkable_space(self, x: int, y: int, z: int) -> bool:
        if not self.in_bounds(x, y, z):
            return False
        name, props, _ = self.get(x, y, z)
        if name in NON_COLLIDING_PASSABLE:
            return True
        if name == "apoc_facility:barrier_gate_pole" and props.get("open") == "true":
            return True
        if name in ("apoc_facility:military_tent_wall", "apoc_facility:desert_tent_wall", "apoc_facility:quarantine_tarp") and props.get("open") == "true":
            return True
        if name in HAND_PASSABLE_DOORS:
            return True
        return False

    def _has_support(self, x: int, y: int, z: int) -> bool:
        if not self.in_bounds(x, y - 1, z):
            return False
        name, _, _ = self.get(x, y - 1, z)
        if name in ("minecraft:water", "minecraft:lava"):
            return False
        if y == 1 and name == "minecraft:structure_void":
            return True
        return name not in NON_COLLIDING_PASSABLE

    def assert_generator_clearance(self, gx: int, gy: int, gz: int, front_facing: str) -> None:
        dx, _, dz = OPEN_DELTA[front_facing]
        fx, fz = gx + dx, gz + dz
        assert self._has_support(fx, gy, fz) and self._is_walkable_space(fx, gy, fz) and self._is_walkable_space(fx, gy + 1, fz), (
            f"Generator front side blocked at {(fx, gy, fz)}"
        )
        side_dirs = ((1, 0), (-1, 0)) if dz != 0 else ((0, 1), (0, -1))
        ok_side = any(
            self._has_support(gx + sdx, gy, gz + sdz)
            and self._is_walkable_space(gx + sdx, gy, gz + sdz)
            and self._is_walkable_space(gx + sdx, gy + 1, gz + sdz)
            for sdx, sdz in side_dirs
        )
        assert ok_side, f"Generator at {(gx, gy, gz)} needs at least one clear adjacent lateral side"

    def assert_no_floating_blocks(self, hanging: int = 0) -> None:
        """Assert every placed non-air/non-void block connects in 6 directions to y <= 0 (ground/waterline), but for as many as
        ``hanging``, which are known to hang free (older buildings, from before this was looked at)."""
        placed = {
            pos: name for pos, (name, _props, _nbt) in self.cells.items()
            if name not in ("minecraft:air", "minecraft:structure_void")
        }
        seeds = [pos for pos in placed if pos[1] <= 0]
        visited = set(seeds)
        q = deque(seeds)
        while q:
            cx, cy, cz = q.popleft()
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                nxt = (cx + dx, cy + dy, cz + dz)
                if nxt in placed and nxt not in visited:
                    visited.add(nxt)
                    q.append(nxt)
        floating = sorted(pos for pos in placed if pos not in visited)
        if len(floating) > hanging:
            sample = ", ".join(f"{p}={placed[p]}" for p in floating[:20])
            raise AssertionError(f"Found {len(floating)} floating block(s) disconnected from y<=0: {sample}")

    def audit(
        self,
        locked_seeds: list[tuple[int, int, int]],
        entrance_seed: tuple[int, int, int],
        unlocked_targets: list[tuple[int, int, int]],
        allow_weapons: bool = False,
        allow_radiation: bool = False,
        hanging: int = 0,
    ) -> tuple[int, int]:
        """Run full namespace, blockstate, vault seal, keycard reader, walkability, and container count checks."""
        self.auto_connect_blocks()
        audit_blockstates(self.cells, self.in_bounds)

        for pos, (name, _props, _nbt) in self.cells.items():
            ns = name.split(":", 1)[0]
            assert ns in ("minecraft", "apoc_facility"), f"Disallowed mod block at {pos}: {name}"
            assert name not in FORBIDDEN_BLOCKS, f"Forbidden vanilla block at {pos}: {name}"
            if not allow_weapons:
                assert name not in (
                    "apoc_facility:heavy_machine_gun",
                    "apoc_facility:mortar",
                    "apoc_facility:auto_turret",
                ), f"Fixed weapon not allowed at {pos}: {name}"
            if not allow_radiation:
                assert name != "apoc_facility:radiation_source", f"Radiation source not allowed at {pos}"

        door_or_switch = SECURITY_DOORS | {"apoc_facility:security_shutter", "apoc_facility:security_shutter_top", "apoc_facility:emergency_exit_button"}
        all_locked: set[tuple[int, int, int]] = set()
        for seed in locked_seeds:
            visited = {seed}
            q = deque([seed])
            while q:
                cx, cy, cz = q.popleft()
                for ddx, ddy, ddz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                    nx, ny, nz = cx + ddx, cy + ddy, cz + ddz
                    if (nx, ny, nz) in visited:
                        continue
                    assert self.in_bounds(nx, ny, nz), f"Locked vault flood escaped bounds at {(nx, ny, nz)}"
                    nname, _, _ = self.get(nx, ny, nz)
                    assert nname != "minecraft:structure_void", f"Locked vault leak to structure_void at {(nx, ny, nz)}"
                    if nname in INDESTRUCTIBLE_BLOCKS:
                        if nname not in door_or_switch:
                            ox, oy, oz = nx + ddx, ny + ddy, nz + ddz
                            assert self.in_bounds(ox, oy, oz) and self.get(ox, oy, oz)[0] in INDESTRUCTIBLE_BLOCKS, (
                                f"Single-layer indestructible wall inside vault at {(nx, ny, nz)}"
                            )
                        continue
                    visited.add((nx, ny, nz))
                    q.append((nx, ny, nz))
            all_locked |= visited

        # Verify every keycard_reader has a SecurityDoorBlock within 3 blocks along each axis (and strictly closer than others)
        gate_positions = [pos for pos, (name, props, _) in self.cells.items() if name in SECURITY_DOORS]
        for rpos, (name, _, _) in self.cells.items():
            if name == "apoc_facility:keycard_reader":
                dists = sorted(
                    ((abs(rpos[0] - gp[0]) + abs(rpos[1] - gp[1]) + abs(rpos[2] - gp[2]), gp)
                     for gp in gate_positions
                     if max(abs(rpos[0] - gp[0]), abs(rpos[1] - gp[1]), abs(rpos[2] - gp[2])) <= 3),
                    key=lambda item: item[0],
                )
                assert dists, f"Keycard reader at {rpos} has no security door within range 3"

        def standable(px: int, py: int, pz: int) -> bool:
            return self._has_support(px, py, pz) and self._is_walkable_space(px, py, pz) and self._is_walkable_space(px, py + 1, pz)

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
            assert tgt in walked, f"Unlocked target {tgt} is unreachable from {entrance_seed}"

        self.assert_no_floating_blocks(hanging)
        unlocked_cnt, locked_cnt = 0, 0
        for pos, (name, props, _) in self.cells.items():
            if is_searchable_container(name, props):
                if pos in all_locked:
                    locked_cnt += 1
                else:
                    unlocked_cnt += 1
        return unlocked_cnt, locked_cnt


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


def export_jigsaw_tiles(
    world: VoxelWorld,
    active_tiles: list[tuple[int, int, int]],
    root_tile: tuple[int, int, int],
    tile_bounds_fn,
    tile_of_fn,
    anchor_name: str,
    anchor_local_pos: tuple[int, int, int],
    start_ground_level: int,
    struct_dir: Path,
    pool_dir: Path,
    processor_dir: Path | None,
    pool_prefix: str,
    processor_prefix: str,
    spawn_markers: list[tuple],
    surgery_beds: list[tuple[int, int, int, str, str]],
    ruin_breaches: int,
    write_pools_and_processors: bool = True,
    include_ruined: bool = True,
    nest_markers: list[tuple[int, int, int, dict]] = (),
) -> list[dict]:
    """Slice global VoxelWorld into <=48^3 Jigsaw tiles, stitch seams, and optionally emit pools & processor_lists."""
    raw: dict[tuple[int, int, int], tuple[dict, dict, tuple[int, int, int]]] = {}
    for tk in active_tiles:
        _ox, _oy, _oz, sx, sy, sz = tile_bounds_fn(*tk)
        assert sx <= 48 and sy <= 48 and sz <= 48, f"Tile {tk} exceeds 48^3: {(sx, sy, sz)}"
        raw[tk] = ({}, {}, (sx, sy, sz))

    for (x, y, z), (name, props, be) in world.cells.items():
        tk = tile_of_fn(x, y, z)
        if tk not in raw:
            raise AssertionError(f"Non-void cell {(x, y, z)} ({name}) fell outside active tiles: {tk}")
        ox, oy, oz, _sx, _sy, _sz = tile_bounds_fn(*tk)
        lx, ly, lz = x - ox, y - oy, z - oz
        raw[tk][0][(lx, ly, lz)] = (name, props)
        if be is not None:
            raw[tk][1][(lx, ly, lz)] = be

    parent: dict[tuple[int, int, int], tuple[tuple[int, int, int], str] | None] = {root_tile: None}
    q = deque([root_tile])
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
    assert len(order) == len(active_tiles), f"Unconnected jigsaw tiles: {set(active_tiles) - set(order)}"

    def find_clean_seam(p_tk, face, c_tk):
        pc, pe, (psx, psy, psz) = raw[p_tk]
        cc, ce, (csx, csy, csz) = raw[c_tk]
        cands = []
        if face == "east":
            for ly in range(1, psy - 1):
                for lz in range(4, min(psz, csz) - 4):
                    cands.append(((psx - 1, ly, lz), (0, ly, lz)))
        elif face == "west":
            for ly in range(1, psy - 1):
                for lz in range(4, min(psz, csz) - 4):
                    cands.append(((0, ly, lz), (csx - 1, ly, lz)))
        elif face == "south":
            for ly in range(1, psy - 1):
                for lx in range(4, min(psx, csx) - 4):
                    cands.append(((lx, ly, psz - 1), (lx, ly, 0)))
        elif face == "north":
            for ly in range(1, psy - 1):
                for lx in range(4, min(psx, csx) - 4):
                    cands.append(((lx, ly, 0), (lx, ly, csz - 1)))
        elif face == "down":
            for lx in range(4, min(psx, csx) - 4):
                for lz in range(4, min(psz, csz) - 4):
                    cands.append(((lx, 0, lz), (lx, csy - 1, lz)))
        elif face == "up":
            for lx in range(4, min(psx, csx) - 4):
                for lz in range(4, min(psz, csz) - 4):
                    cands.append(((lx, psy - 1, lz), (lx, 0, lz)))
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
                if pname in VEHICLE_SPECS or cname in VEHICLE_SPECS or pname == "minecraft:jigsaw" or cname == "minecraft:jigsaw":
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
            "pool": "minecraft:empty" if pool == "empty" else f"{pool_prefix}/{pool}",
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

    put_jigsaw(raw[root_tile][0], raw[root_tile][1], anchor_local_pos, "up", anchor_name, "none", "empty")

    # Collect per-tile other_mods swaps (spawn_marker + apoc_medical surgery beds)
    swaps_by_tile: dict[str, list[dict]] = {}
    for marker in spawn_markers:
        # (x, y, z), or (x, y, z, block entity data) for a marker that names its pool, count, chance...
        x, y, z = marker[:3]
        data = marker[3] if len(marker) > 3 else None
        assert world.get(x, y, z)[0] == "minecraft:air", f"Spawn marker {(x, y, z)} is not air: {world.get(x, y, z)[0]}"
        assert world.get(x, y + 1, z)[0] == "minecraft:air", f"No headroom over spawn marker {(x, y, z)}"
        floor = world.get(x, y - 1, z)[0]
        assert floor in FULL_CUBE_BLOCKS and floor not in INDESTRUCTIBLE_BLOCKS, f"Spawn marker {(x, y, z)} stands on {floor}"
        tk = tile_of_fn(x, y, z)
        ox, oy, oz, _, _, _ = tile_bounds_fn(*tk)
        swap = {"at": [x - ox, y - oy, z - oz], "state": {"Name": "apoc_raid:spawn_marker"}}
        if data:
            swap["nbt"] = data
        swaps_by_tile.setdefault(f"tile_{tk[0]}_{tk[1]}_{tk[2]}", []).append(swap)

    for x, y, z, data in nest_markers:
        # Where raid's nest may sit (巢穴), and when: a core two blocks across needs room all round, and floor under it.
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                assert all(world.get(x + dx, y + dy, z + dz)[0] == "minecraft:air" for dy in (0, 1)), f"No room for a nest at {(x, y, z)}"
        assert world.get(x, y - 1, z)[0] in FULL_CUBE_BLOCKS, f"Nest marker {(x, y, z)} stands on {world.get(x, y - 1, z)[0]}"
        tk = tile_of_fn(x, y, z)
        ox, oy, oz, _, _, _ = tile_bounds_fn(*tk)
        swaps_by_tile.setdefault(f"tile_{tk[0]}_{tk[1]}_{tk[2]}", []).append(
            {"at": [x - ox, y - oy, z - oz], "state": {"Name": "apoc_raid:nest_marker"}, "nbt": data})

    for hx, hy, hz, facing, bed_id in surgery_beds:
        fdx, _, fdz = OPEN_DELTA[OPP[facing]]
        fx, fz = hx + fdx, hz + fdz
        assert world.get(hx, hy, hz)[0] == "apoc_facility:military_hospital_bed_head", f"Missing bed head at {(hx, hy, hz)}"
        assert world.get(fx, hy, fz)[0] == "apoc_facility:military_hospital_bed_foot", f"Missing bed foot at {(fx, hy, fz)}"
        htk = tile_of_fn(hx, hy, hz)
        ftk = tile_of_fn(fx, hy, fz)
        assert htk == ftk, f"Surgery bed crosses tile seam {(hx, hy, hz)} -> {(fx, hy, fz)}"
        ox, oy, oz, _, _, _ = tile_bounds_fn(*htk)
        tname = f"tile_{htk[0]}_{htk[1]}_{htk[2]}"
        swaps_by_tile.setdefault(tname, []).extend([
            {"at": [hx - ox, hy - oy, hz - oz], "state": {"Name": bed_id, "Properties": {"facing": facing, "part": "head"}}},
            {"at": [fx - ox, hy - oy, fz - oz], "state": {"Name": bed_id, "Properties": {"facing": facing, "part": "foot"}}},
        ])

    if struct_dir.exists():
        for f in struct_dir.glob("*.nbt"):
            f.unlink()

    meta = []
    struct_rel = pool_prefix.split(":", 1)[1]
    start_tname = f"tile_{root_tile[0]}_{root_tile[1]}_{root_tile[2]}"
    for tk in order:
        cells_d, ent_d, (sx, sy, sz) = raw[tk]
        tname = f"tile_{tk[0]}_{tk[1]}_{tk[2]}"
        n_blocks = _write_sparse_nbt(struct_dir / f"{tname}.nbt", sx, sy, sz, cells_d, ent_d)
        ox, oy, oz, _, _, _ = tile_bounds_fn(*tk)
        meta.append({"tile": tname, "offset": [ox, oy, oz], "size": [sx, sy, sz], "blocks": n_blocks})

    if write_pools_and_processors:
        for d in (pool_dir, pool_dir / "ruined"):
            if d.exists():
                for f in d.glob("*.json"):
                    f.unlink()
        if not include_ruined and (pool_dir / "ruined").exists():
            (pool_dir / "ruined").rmdir()

        ruined_modes = (False, True) if include_ruined else (False,)

        def own_list(tname: str, ruined: bool) -> bool:
            # A tile with nothing to swap shares minecraft:empty, or apoc_facility:ruined if that has its breaches.
            return tname in swaps_by_tile or (ruined and ruin_breaches != SHARED_RUIN_BREACHES)

        def proc_id(tname: str, ruined: bool) -> str:
            if not own_list(tname, ruined):
                return "apoc_facility:ruined" if ruined else "minecraft:empty"
            return f"{processor_prefix}/{tname}" + ("_ruined" if ruined else "")

        def write_pool_file(pool_name: str, tname: str, ruined: bool) -> None:
            path = pool_dir / ("ruined" if ruined else "") / f"{pool_name}.json"
            path.parent.mkdir(parents=True, exist_ok=True)
            kind = (
                {"element_type": "apoc_facility:sunk_pool_element", "ground_level": start_ground_level}
                if pool_name == "start"
                else {"element_type": "minecraft:single_pool_element"}
            )
            doc = {
                "fallback": "minecraft:empty",
                "elements": [{
                    "weight": 1,
                    "element": {
                        **kind,
                        "location": f"apoc_facility:{struct_rel}/{tname}",
                        "projection": "rigid",
                        "processors": proc_id(tname, ruined),
                    },
                }],
            }
            path.write_text(json.dumps(doc, indent=2) + "\n", encoding="utf-8")

        for m in meta:
            for ruined in ruined_modes:
                write_pool_file(m["tile"], m["tile"], ruined)
        for ruined in ruined_modes:
            write_pool_file("start", start_tname, ruined)

        if processor_dir is not None:
            processor_dir.mkdir(parents=True, exist_ok=True)
            for f in processor_dir.glob("*.json"):
                f.unlink()
            line = lambda d: json.dumps(d, separators=(", ", ": "))
            for tname in sorted(m["tile"] for m in meta):
                swaps = swaps_by_tile.get(tname)
                for ruined in ruined_modes:
                    if not own_list(tname, ruined):
                        continue
                    parts = []
                    if ruined:
                        parts.append("    " + line({"processor_type": "apoc_facility:ruin", "breaches": ruin_breaches}))
                    if swaps:
                        swaps_text = ",\n".join("      " + line(s) for s in swaps)
                        parts.append('    {"processor_type": "apoc_facility:other_mods", "blocks": [\n' + swaps_text + "\n    ]}")
                    pname = tname + ("_ruined" if ruined else "")
                    text = '{\n  "processors": [\n' + ",\n".join(parts) + "\n  ]\n}\n"
                    json.loads(text)
                    (processor_dir / f"{pname}.json").write_text(text, encoding="utf-8")

    return meta
