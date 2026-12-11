"""Pure-Python StructureTemplate NBT writer and structural audit toolkit for apoc-facility blueprints.

Produces sparse gzip-compressed Minecraft 1.21.1 (DataVersion 3955) StructureTemplate ``.nbt`` files directly under
``apoc-facility/src/main/resources/data/apoc_facility/structure/<name>/<variant>.nbt``.

Sparse ``minecraft:structure_void`` support:
  Cells left as ``minecraft:structure_void`` are omitted from the exported NBT ``blocks`` list so native terrain and
  natural surroundings remain undisturbed when generated with ``start_height: -1`` and ``terrain_adaptation: beard_thin``.
  Interior cavities and approaches that should carve out terrain must explicitly place ``minecraft:air``.
"""
from __future__ import annotations

from collections import deque
from dataclasses import dataclass
import gzip
from pathlib import Path
import struct

DATA_VERSION = 3955

INDESTRUCTIBLE_BLOCKS = {
    "apoc_facility:radiation_source",
    "apoc_facility:reinforced_bunker_concrete",
    "apoc_facility:reinforced_armor_lining",
    "apoc_facility:reinforced_floor_plate",
    "apoc_facility:reinforced_ceiling_beam",
    "apoc_facility:reinforced_door_frame",
    "apoc_facility:reinforced_viewport",
    "apoc_facility:reinforced_vent_seal",
    "apoc_facility:armory_grate_door",
    "apoc_facility:vault_steel_door",
    "apoc_facility:blast_airlock_door",
    "apoc_facility:security_shutter_top",
    "apoc_facility:security_shutter",
    "apoc_facility:keycard_reader",
    "apoc_facility:emergency_exit_button",
}

FORBIDDEN_BLOCKS = {
    "minecraft:spawner",
    "minecraft:trial_spawner",
    "minecraft:chest",
    "minecraft:trapped_chest",
    "minecraft:barrel",
    "minecraft:oak_sign",
    "minecraft:oak_wall_sign",
    "minecraft:spruce_sign",
    "minecraft:birch_sign",
    "minecraft:dark_oak_sign",
    "minecraft:iron_door",
}

NON_COLLIDING_PASSABLE = {
    "minecraft:air",
    "minecraft:cave_air",
    "minecraft:void_air",
    "minecraft:structure_void",
    "apoc_facility:razor_wire",
    "apoc_facility:bullet_holes",
    "apoc_facility:surface_cracks",
    "apoc_facility:broken_glass_debris",
    "apoc_facility:scattered_papers",
    "apoc_facility:ash_scorch_decal",
}

OPEN_DELTA = {
    "north": (0, 0, -1),
    "south": (0, 0, 1),
    "east": (1, 0, 0),
    "west": (-1, 0, 0),
}

THEMES: dict[str, dict[str, str]] = {
    "woodland": {
        "camo": "apoc_facility:camouflage_net",
        "tent_roof": "apoc_facility:military_tent_roof",
        "tent_wall": "apoc_facility:military_tent_wall",
        "wall_accent": "apoc_facility:weathered_concrete",
        "wall_trim": "apoc_facility:weathered_concrete_wall",
        "trim_block": "minecraft:cobblestone",
        "path_main": "minecraft:dirt_path",
        "path_edge": "minecraft:coarse_dirt",
        "gravel": "minecraft:gravel",
        "door": "minecraft:spruce_door",
        "fence": "minecraft:spruce_fence",
        "planks": "minecraft:spruce_planks",
        "slab": "apoc_facility:weathered_concrete_slab",
        "stairs": "apoc_facility:weathered_concrete_stairs",
        "ground_native": "minecraft:grass_block",
    },
    "desert": {
        "camo": "apoc_facility:desert_camouflage_net",
        "tent_roof": "apoc_facility:desert_tent_roof",
        "tent_wall": "apoc_facility:desert_tent_wall",
        "wall_accent": "minecraft:smooth_sandstone",
        "wall_trim": "minecraft:sandstone_wall",
        "trim_block": "minecraft:cut_sandstone",
        "path_main": "minecraft:packed_mud",
        "path_edge": "minecraft:sandstone",
        "gravel": "minecraft:sand",
        "door": "minecraft:acacia_door",
        "fence": "minecraft:sandstone_wall",
        "planks": "minecraft:birch_planks",
        "slab": "minecraft:smooth_sandstone_slab",
        "stairs": "minecraft:smooth_sandstone_stairs",
        "ground_native": "minecraft:sand",
    },
}


@dataclass(frozen=True)
class NbtTyped:
    tag_type: int
    value: object


def nbt_byte(v: int) -> NbtTyped:
    return NbtTyped(1, int(v))


def nbt_int(v: int) -> NbtTyped:
    return NbtTyped(3, int(v))


def nbt_string(v: str) -> NbtTyped:
    return NbtTyped(8, str(v))


def nbt_list(elem_type: int, items: list) -> NbtTyped:
    return NbtTyped(9, (elem_type, items))


def nbt_compound(d: dict) -> NbtTyped:
    return NbtTyped(10, d)


def _infer_tag(val) -> tuple[int, object]:
    if isinstance(val, NbtTyped):
        return val.tag_type, val.value
    if isinstance(val, bool):
        return 1, 1 if val else 0
    if isinstance(val, int):
        return 3, val
    if isinstance(val, str):
        return 8, val
    if isinstance(val, dict):
        return 10, val
    if isinstance(val, list):
        if not val:
            return 9, (10, [])
        elem_type = _infer_tag(val[0])[0]
        return 9, (elem_type, [_infer_tag(x)[1] for x in val])
    raise TypeError(f"Unsupported NBT value type: {type(val)}")


def _encode_str(s: str) -> bytes:
    raw = s.encode("utf-8")
    return struct.pack(">H", len(raw)) + raw


def _encode_payload(tag_type: int, val) -> bytes:
    if tag_type == 1:
        return struct.pack(">b", int(val))
    if tag_type == 2:
        return struct.pack(">h", int(val))
    if tag_type == 3:
        return struct.pack(">i", int(val))
    if tag_type == 4:
        return struct.pack(">q", int(val))
    if tag_type == 8:
        return _encode_str(str(val))
    if tag_type == 9:
        elem_type, items = val
        out = bytearray([elem_type])
        out.extend(struct.pack(">i", len(items)))
        for it in items:
            if isinstance(it, NbtTyped):
                out.extend(_encode_payload(elem_type, it.value))
            else:
                out.extend(_encode_payload(elem_type, it))
        return bytes(out)
    if tag_type == 10:
        out = bytearray()
        for k, v in val.items():
            t, pv = _infer_tag(v)
            out.append(t)
            out.extend(_encode_str(str(k)))
            out.extend(_encode_payload(t, pv))
        out.append(0)
        return bytes(out)
    raise ValueError(f"Unsupported tag type {tag_type}")


def encode_root_compound(root_dict: dict) -> bytes:
    buf = bytearray([10])
    buf.extend(_encode_str(""))
    buf.extend(_encode_payload(10, root_dict))
    return bytes(buf)


def light_mast(b, x: int, y: int, z: int, poles: int, facing: str) -> None:
    """A light mast from (x, y, z) up: its poles, the lowest on a footing with its cabinet to ``facing``, and its head."""
    for k in range(poles):
        b.set(x, y + k, z, "apoc_facility:mast_pole", {"facing": facing, "foot": "true" if k == 0 else "false"})
    b.set(x, y + poles, z, "apoc_facility:mast_head", {"facing": facing, "state": "on"})


class StructureBuilder:
    """Grid builder for MC 1.21.1 sparse StructureTemplate files with security, walkability, and clearance audits."""

    def __init__(self, sx: int, sy: int, sz: int):
        assert 1 <= sx <= 48 and 1 <= sy <= 48 and 1 <= sz <= 48, f"Size exceeds 48^3: {(sx, sy, sz)}"
        self.sx = sx
        self.sy = sy
        self.sz = sz
        self.cells: dict[tuple[int, int, int], tuple[str, dict[str, str], dict | None]] = {}
        self.fill(0, 0, 0, sx - 1, sy - 1, sz - 1, "minecraft:structure_void")

    def set(self, x: int, y: int, z: int, name: str, props: dict[str, str] | None = None, nbt: dict | None = None) -> None:
        if not (0 <= x < self.sx and 0 <= y < self.sy and 0 <= z < self.sz):
            raise IndexError(f"Out of structure bounds {(x, y, z)} in {(self.sx, self.sy, self.sz)}")
        norm_props = {str(k): str(v) for k, v in (props or {}).items()}
        self.cells[(x, y, z)] = (name, norm_props, nbt)

    def get(self, x: int, y: int, z: int) -> tuple[str, dict[str, str], dict | None]:
        return self.cells[(x, y, z)]

    def fill(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int, name: str,
             props: dict[str, str] | None = None, nbt: dict | None = None) -> None:
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                for x in range(min(x0, x1), max(x0, x1) + 1):
                    self.set(x, y, z, name, props, nbt)

    def clear_air(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int) -> None:
        self.fill(x0, y0, z0, x1, y1, z1, "minecraft:air")

    def place_door(self, x: int, y: int, z: int, name: str, facing: str, hinge: str = "left",
                   lock_categories: list[str] | None = None, lock_mode: str = "key",
                   powered: str = "false") -> None:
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
            "facing": facing,
            "half": "lower",
            "hinge": hinge,
            "open": "false",
            "powered": powered,
        }, lower_nbt)
        self.set(x, y + 1, z, name, {
            "facing": facing,
            "half": "upper",
            "hinge": hinge,
            "open": "false",
            "powered": powered,
        })

    def place_wood_door(self, x: int, y: int, z: int, name: str, facing: str, hinge: str = "left") -> None:
        self.place_door(x, y, z, name, facing, hinge=hinge, lock_categories=None, powered="false")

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
        """Build a solid 6-sided double-layer indestructible vault box (outer concrete + inner armor/floor/ceiling)."""
        self.fill(x0, y0, z0, x1, y1, z1, "apoc_facility:reinforced_bunker_concrete")
        self.fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, "apoc_facility:reinforced_armor_lining")
        self.fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y0 + 1, z1 - 1, "apoc_facility:reinforced_floor_plate")
        self.fill(x0 + 1, y1 - 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, "apoc_facility:reinforced_ceiling_beam")
        self.fill(x0 + 2, y0 + 2, z0 + 2, x1 - 2, y1 - 2, z1 - 2, "minecraft:air")

    def add_roof_railing(
        self,
        x0: int,
        y: int,
        z0: int,
        x1: int,
        z1: int,
        corner_block: str,
        open_sides: tuple[str, ...] = (),
        skip_cells: set[tuple[int, int]] | None = None,
    ) -> None:
        """Place perimeter catwalk railings pointing inward so rails hug the outer roof rim, plus solid corner posts."""
        skip = skip_cells or set()
        open_set = set(open_sides)
        corners = {(x0, z0), (x1, z0), (x0, z1), (x1, z1)}
        for cx, cz in corners:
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
        """Compute baked connection blockstate properties for fences, iron bars, and masonry walls."""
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
            "apoc_facility:safehouse_generator",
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
            "minecraft:orange_concrete",
            "minecraft:white_concrete",
            "minecraft:green_terracotta",
            "minecraft:lime_terracotta",
            "minecraft:orange_wool",
            "minecraft:white_wool",
            "minecraft:lime_wool",
            "minecraft:green_wool",
            "minecraft:light_gray_wool",
        }
        dirs = (("north", 0, -1), ("east", 1, 0), ("south", 0, 1), ("west", -1, 0))

        def nb_name(px: int, py: int, pz: int) -> str:
            if not (0 <= px < self.sx and 0 <= py < self.sy and 0 <= pz < self.sz):
                return "minecraft:air"
            return self.cells[(px, py, pz)][0]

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
        if not (0 <= x < self.sx and 0 <= y < self.sy and 0 <= z < self.sz):
            return False
        name, props, _ = self.cells[(x, y, z)]
        if name in NON_COLLIDING_PASSABLE:
            return True
        if name == "apoc_facility:barrier_gate_pole" and props.get("open") == "true":
            return True
        if name in ("apoc_facility:military_tent_wall", "apoc_facility:desert_tent_wall") and props.get("open") == "true":
            return True
        return False

    def _has_support(self, x: int, y: int, z: int) -> bool:
        if not (0 <= x < self.sx and 0 <= z < self.sz) or y - 1 < 0:
            return False
        name, _, _ = self.cells[(x, y - 1, z)]
        # Native terrain at Y=0 left as structure_void supports standing at Y=1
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

    def audit(
        self,
        locked_seeds: list[tuple[int, int, int]],
        entrance_seed: tuple[int, int, int],
        unlocked_targets: list[tuple[int, int, int]],
        allow_weapons: bool = True,
    ) -> None:
        # 1. Namespace & forbidden blocks check
        for pos, (name, props, _nbt) in self.cells.items():
            ns = name.split(":", 1)[0]
            assert ns in ("minecraft", "apoc_facility"), f"Disallowed mod block at {pos}: {name}"
            assert name not in FORBIDDEN_BLOCKS, f"Forbidden vanilla block at {pos}: {name}"
            if not allow_weapons:
                assert name not in (
                    "apoc_facility:heavy_machine_gun",
                    "apoc_facility:mortar",
                    "apoc_facility:auto_turret",
                ), f"Fixed weapon not allowed in this structure at {pos}: {name}"

        # 2. Hermetic 2-layer locked-room seal check (stops ONLY on INDESTRUCTIBLE_BLOCKS, enforces thickness >= 2)
        door_or_switch = {
            "apoc_facility:armory_grate_door",
            "apoc_facility:vault_steel_door",
            "apoc_facility:blast_airlock_door",
            "apoc_facility:security_shutter",
            "apoc_facility:security_shutter_top",
            "apoc_facility:emergency_exit_button",
        }
        for seed in locked_seeds:
            assert self.cells[seed][0] not in INDESTRUCTIBLE_BLOCKS, f"Locked seed is inside wall: {seed}"
            visited = {seed}
            q = deque([seed])
            while q:
                cx, cy, cz = q.popleft()
                for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                    nx, ny, nz = cx + dx, cy + dy, cz + dz
                    if not (0 <= nx < self.sx and 0 <= ny < self.sy and 0 <= nz < self.sz):
                        raise AssertionError(f"Locked room leaked out of bounds from seed {seed} at {(cx, cy, cz)}")
                    if (nx, ny, nz) in visited:
                        continue
                    nb_name = self.cells[(nx, ny, nz)][0]
                    if nb_name in INDESTRUCTIBLE_BLOCKS:
                        if nb_name not in door_or_switch:
                            ox, oy, oz = cx + 2 * dx, cy + 2 * dy, cz + 2 * dz
                            assert (
                                0 <= ox < self.sx
                                and 0 <= oy < self.sy
                                and 0 <= oz < self.sz
                                and self.cells[(ox, oy, oz)][0] in INDESTRUCTIBLE_BLOCKS
                            ), f"Single-layer indestructible wall inside locked room at {(nx, ny, nz)} (backing {(ox, oy, oz)})"
                        continue
                    visited.add((nx, ny, nz))
                    q.append((nx, ny, nz))
            for vx, vy, vz in visited:
                assert 1 <= vx < self.sx - 1 and 1 <= vy < self.sy - 1 and 1 <= vz < self.sz - 1, (
                    f"Locked flood reached structure shell edge at {(vx, vy, vz)}"
                )

        # 3. 2-block-tall player walkability BFS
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
            assert tgt in walked, f"Unlocked target {tgt} is unreachable from entrance {entrance_seed}"

        # 4. Fixed weapon placement checks
        for (wx, wy, wz), (name, props, _) in self.cells.items():
            if name == "apoc_facility:heavy_machine_gun":
                f = props["facing"]
                dx, _, dz = OPEN_DELTA[f]
                fx, fz = wx + dx, wz + dz
                front_name, front_props, _ = self.cells[(fx, wy, fz)]
                if front_name == "apoc_facility:sandbag":
                    assert int(front_props.get("layers", "3")) <= 2, f"HMG muzzle blocked at {(fx, wy, fz)}"
                bx, bz = wx - dx, wz - dz
                assert self._is_walkable_space(bx, wy, bz) and self._is_walkable_space(bx, wy + 1, bz), (
                    f"HMG missing gunner standing space at {(bx, wy, bz)}"
                )
            elif name == "apoc_facility:mortar":
                for sky_y in range(wy + 1, self.sy):
                    assert self.cells[(wx, sky_y, wz)][0] in ("minecraft:air", "minecraft:structure_void"), (
                        f"Mortar obstructed overhead at {(wx, sky_y, wz)}"
                    )

    def write_nbt(self, out_path: Path) -> None:
        self.auto_connect_blocks()
        out_path.parent.mkdir(parents=True, exist_ok=True)
        palette: list[tuple[str, tuple[tuple[str, str], ...]]] = []
        palette_idx: dict[tuple[str, tuple[tuple[str, str], ...]], int] = {}
        blocks = []

        for (x, y, z) in sorted(self.cells):
            name, props, nbt = self.cells[(x, y, z)]
            # Sparse export: omit structure_void so native terrain/blocks are preserved untouched
            if name == "minecraft:structure_void":
                continue
            key = (name, tuple(sorted(props.items())))
            idx = palette_idx.get(key)
            if idx is None:
                idx = len(palette)
                palette_idx[key] = idx
                palette.append(key)
            entry = {
                "pos": nbt_list(3, [x, y, z]),
                "state": nbt_int(idx),
            }
            if nbt is not None:
                entry["nbt"] = nbt_compound(nbt)
            blocks.append(entry)

        palette_tags = []
        for name, prop_items in palette:
            p_tag = {"Name": nbt_string(name)}
            if prop_items:
                p_tag["Properties"] = nbt_compound({k: nbt_string(v) for k, v in prop_items})
            palette_tags.append(p_tag)

        root = {
            "DataVersion": nbt_int(DATA_VERSION),
            "size": nbt_list(3, [self.sx, self.sy, self.sz]),
            "palette": nbt_list(10, palette_tags),
            "blocks": nbt_list(10, blocks),
            "entities": nbt_list(10, []),
        }
        raw = encode_root_compound(root)
        with gzip.GzipFile(filename=out_path, mode="wb", mtime=0) as f:
            f.write(raw)
        print(f"Wrote {out_path} ({self.sx}x{self.sy}x{self.sz}, {len(blocks)} blocks, {len(palette)} palette states)")
