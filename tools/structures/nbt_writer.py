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
    "apoc_facility:reinforced_security_glass",
    "apoc_facility:reinforced_architectural_wall",
    "apoc_facility:reinforced_architectural_panel",
    "apoc_facility:reinforced_architectural_floor",
    "apoc_facility:reinforced_architectural_ceiling",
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
    "apoc_facility:bunker_wall_pipes",
    "apoc_facility:bunker_cable_tray",
    "apoc_facility:bunker_wall_clock",
    "apoc_facility:ward_curtain",
    "apoc_facility:decon_shower_frame",
    "apoc_facility:quarantine_strip_curtain",
    "apoc_facility:blood_decal",
    "apoc_facility:security_eas_gate",
    "apoc_facility:ceiling_rail",
}

OPEN_DELTA = {
    "north": (0, 0, -1),
    "south": (0, 0, 1),
    "east": (1, 0, 0),
    "west": (-1, 0, 0),
}

DIR_VEC = OPEN_DELTA
OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}
CW = {"north": "east", "east": "south", "south": "west", "west": "north"}
CCW = {"north": "west", "west": "south", "south": "east", "east": "north"}
# Model X=0 direction in world space for horizontal_y rotations (north=0, east=90, south=180, west=270)
MODEL_X0_DIR = {"north": (-1, 0, 0), "east": (0, 0, -1), "south": (1, 0, 0), "west": (0, 0, 1)}

AIR_LIKE = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air", "minecraft:structure_void"}
PANE_BLOCKS = {
    "apoc_facility:wire_mesh_fence",
    "apoc_facility:rusted_iron_grate",
    "apoc_facility:mall_storefront_glass",
    "minecraft:iron_bars",
    "minecraft:glass_pane",
}
FENCE_BLOCKS = {"minecraft:spruce_fence", "minecraft:birch_fence", "minecraft:oak_fence"}
WALL_BLOCKS = {"apoc_facility:weathered_concrete_wall", "minecraft:sandstone_wall"}

FULL_CUBE_BLOCKS = {
    "apoc_facility:weathered_concrete",
    "apoc_facility:bunker_dado_concrete",
    "apoc_facility:blast_vent_cluster",
    "apoc_facility:reinforced_bunker_concrete",
    "apoc_facility:reinforced_armor_lining",
    "apoc_facility:reinforced_floor_plate",
    "apoc_facility:reinforced_ceiling_beam",
    "apoc_facility:reinforced_door_frame",
    "apoc_facility:reinforced_viewport",
    "apoc_facility:reinforced_vent_seal",
    "apoc_facility:reinforced_security_glass",
    "apoc_facility:reinforced_architectural_wall",
    "apoc_facility:reinforced_architectural_panel",
    "apoc_facility:reinforced_architectural_floor",
    "apoc_facility:reinforced_architectural_ceiling",
    "apoc_facility:gabion_barrier",
    "apoc_facility:warning_block",
    "apoc_facility:vent_duct",
    "apoc_facility:trailer_generator",
    "apoc_facility:equipment_crate",
    "apoc_facility:canteen_counter",
    "apoc_facility:gun_workbench",
    "apoc_facility:ammo_shelf",
    "apoc_facility:server_rack",
    "apoc_facility:hospital_dado_tile",
    "apoc_facility:clinical_tile",
    "apoc_facility:acoustic_ceiling_tile",
    "apoc_facility:reception_counter",
    "apoc_facility:morgue_locker",
    "apoc_facility:cleanroom_wall_panel",
    "apoc_facility:cleanroom_dado_panel",
    "apoc_facility:cleanroom_floor_tile",
    "apoc_facility:mall_terrazzo_tile",
    "apoc_facility:asphalt_road",
    "apoc_facility:asphalt_yellow_line",
    "apoc_facility:parking_bumper_column",
    "apoc_facility:mall_cladding_ivory",
    "apoc_facility:mall_cladding_blue",
    "apoc_facility:mall_cladding_yellow",
    "apoc_facility:mall_cladding_red",
    "apoc_facility:mall_cladding_green",
    "apoc_facility:pallet_cargo",
    "apoc_facility:shipping_container_red",
    "apoc_facility:shipping_container_blue",
    "apoc_facility:shipping_container_green",
    "apoc_facility:shipping_container_yellow",
    "apoc_facility:shipping_container_roof",
    "apoc_facility:quay_concrete",
    "apoc_facility:quay_hazard_curb",
    "apoc_facility:pier_timber_planks",
    "apoc_facility:pier_piling",
    "apoc_facility:shipping_crate",
    "apoc_facility:export_supply_pallet",
    "minecraft:gray_concrete",
    "minecraft:black_concrete",
    "minecraft:light_gray_concrete",
    "minecraft:white_concrete",
    "minecraft:orange_concrete",
    "minecraft:smooth_sandstone",
    "minecraft:sandstone",
    "minecraft:cut_sandstone",
    "minecraft:cobblestone",
    "minecraft:polished_deepslate",
    "minecraft:deepslate_bricks",
    "minecraft:spruce_planks",
    "minecraft:birch_planks",
    "minecraft:green_terracotta",
    "minecraft:lime_terracotta",
    "minecraft:orange_wool",
    "minecraft:white_wool",
    "minecraft:lime_wool",
    "minecraft:green_wool",
    "minecraft:light_gray_wool",
    "minecraft:dirt",
    "minecraft:coarse_dirt",
    "minecraft:packed_mud",
    "minecraft:gravel",
    "minecraft:stone_bricks",
    "minecraft:red_concrete",
    "minecraft:blue_concrete",
    "minecraft:yellow_concrete",
    "minecraft:iron_block",
    "minecraft:oak_planks",
    "minecraft:dark_oak_planks",
    "minecraft:sand",
    "minecraft:grass_block",
}

WALL_MOUNTED_BLOCKS = {
    "apoc_facility:keycard_reader",
    "apoc_facility:emergency_exit_button",
    "apoc_facility:military_sign",
    "apoc_facility:briefing_board",
    "apoc_facility:military_bulletin_board",
    "apoc_facility:exit_sign",
    "apoc_facility:electric_breaker",
    "apoc_facility:security_camera",
    "apoc_facility:infrared_sensor",
    "apoc_facility:broadcast_speaker",
    "apoc_facility:vent_grate",
    "apoc_facility:exhaust_fan",
    "apoc_facility:emergency_beacon",
    "apoc_facility:weapon_rack",
    "apoc_facility:ordnance_rack",
    "apoc_facility:hazmat_rack",
    "apoc_facility:bunker_wall_pipes",
    "apoc_facility:soviet_gauge_panel",
    "apoc_facility:bunker_wall_clock",
    "apoc_facility:xray_lightbox",
    "apoc_facility:hospital_wayfinding_sign",
    "apoc_facility:quarantine_notice_board",
    "apoc_facility:mall_wayfinding_sign",
    "apoc_facility:mall_neon_sign",
    "apoc_facility:dock_rubber_fender",
    "apoc_facility:life_ring_cabinet",
    "apoc_facility:port_warning_strobe",
    "apoc_facility:port_wayfinding_sign",
}

FRONT_FACING_FURNITURE = {
    "apoc_facility:tall_locker_bottom",
    "apoc_facility:tall_locker_top",
    "apoc_facility:steel_wardrobe",
    "apoc_facility:medicine_cabinet",
    "apoc_facility:barracks_toilet",
    "apoc_facility:barracks_washbasin",
    "apoc_facility:radio_station",
    "apoc_facility:rugged_terminal",
    "apoc_facility:vital_monitor",
    "apoc_facility:water_dispenser_military",
    "apoc_facility:field_stove",
    "apoc_facility:autoclave_sterilizer",
    "apoc_facility:steel_footlocker",
    "apoc_facility:server_rack",
    "apoc_facility:medical_refrigerator",
    "apoc_facility:medical_file_cabinet",
    "apoc_facility:biosafety_cabinet",
    "apoc_facility:bio_incubator",
    "apoc_facility:morgue_locker",
    "apoc_facility:scrub_sink",
    "apoc_facility:marine_junction_cabinet",
    "apoc_facility:crew_locker",
    "apoc_facility:customs_file_cabinet",
    "apoc_facility:industrial_toolbox",
}

TABLE_BLOCKS = {
    "apoc_facility:folding_table",
    "apoc_facility:tactical_map_table",
    "apoc_facility:mess_table",
    "apoc_facility:radio_station",
    "apoc_facility:rugged_terminal",
    "apoc_facility:gun_workbench",
    "apoc_facility:reception_counter",
    "apoc_facility:food_court_table",
    "apoc_facility:cash_register_counter",
}

VEHICLE_SPECS = {
    "apoc_facility:ambulance": (2, 3, 5),
    "apoc_facility:sedan_wreck": (2, 2, 4),
    "apoc_facility:box_truck_wreck": (2, 3, 5),
    "apoc_facility:forklift_wreck": (2, 2, 3),
    "apoc_facility:fishing_skiff_wreck": (2, 2, 4),
}


def is_sturdy_face(name: str, props: dict[str, str], side_towards_target: str) -> bool:
    """Whether the face of ``name`` pointing toward ``side_towards_target`` is a full sturdy square."""
    if name in FULL_CUBE_BLOCKS:
        return True
    if name in (
        "apoc_facility:industrial_shelf",
        "apoc_facility:pharmacy_glass_cabinet",
        "apoc_facility:supermarket_shelf",
        "apoc_facility:hardware_shelf",
        "apoc_facility:electronics_shelf",
    ):
        return props.get("condition", "stocked") != "collapsed"
    if name.endswith("_slab"):
        return props.get("type") == "double"
    if name.endswith("_stairs"):
        return props.get("facing") == OPP[side_towards_target]
    return False


def _compute_stair_shape(cells: dict, in_bounds_fn, x: int, y: int, z: int, props: dict[str, str]) -> str:
    """Compute vanilla StairBlock shape (straight / inner_* / outer_*) from neighboring stairs."""
    facing = props.get("facing", "north")
    half = props.get("half", "bottom")

    def get_cell(px: int, py: int, pz: int) -> tuple[str, dict[str, str]]:
        if not in_bounds_fn(px, py, pz):
            return ("minecraft:air", {})
        c = cells.get((px, py, pz))
        return (c[0], c[1]) if c is not None else ("minecraft:air", {})

    dx, _, dz = DIR_VEC[facing]
    bn, bp = get_cell(x + dx, y, z + dz)
    if bn.endswith("_stairs") and bp.get("half", "bottom") == half:
        bf = bp.get("facing", "north")
        if bf in (CCW[facing], CW[facing]):
            odx, _, odz = DIR_VEC[OPP[bf]]
            cn, cp = get_cell(x + odx, y, z + odz)
            if not (cn.endswith("_stairs") and cp.get("facing") == facing and cp.get("half", "bottom") == half):
                return "outer_left" if bf == CCW[facing] else "outer_right"

    fn, fp = get_cell(x - dx, y, z - dz)
    if fn.endswith("_stairs") and fp.get("half", "bottom") == half:
        ff = fp.get("facing", "north")
        if ff in (CCW[facing], CW[facing]):
            odx, _, odz = DIR_VEC[ff]
            cn, cp = get_cell(x + odx, y, z + odz)
            if not (cn.endswith("_stairs") and cp.get("facing") == facing and cp.get("half", "bottom") == half):
                return "inner_left" if ff == CCW[facing] else "inner_right"

    return "straight"


def auto_connect_cells(cells: dict, in_bounds_fn) -> None:
    """Compute baked connection blockstate properties for panes, fences, masonry walls, and stair corner shapes."""
    dirs = (("north", 0, -1), ("east", 1, 0), ("south", 0, 1), ("west", -1, 0))

    def nb_cell(px: int, py: int, pz: int) -> tuple[str, dict[str, str]]:
        if not in_bounds_fn(px, py, pz):
            return ("minecraft:air", {})
        c = cells.get((px, py, pz))
        return (c[0], c[1]) if c is not None else ("minecraft:air", {})

    for (x, y, z), (name, props, nbt) in list(cells.items()):
        if name in PANE_BLOCKS:
            new_props = dict(props)
            new_props["waterlogged"] = new_props.get("waterlogged", "false")
            for dname, dx, dz in dirs:
                nb, nbp = nb_cell(x + dx, y, z + dz)
                connects = nb in PANE_BLOCKS or nb in WALL_BLOCKS or is_sturdy_face(nb, nbp, OPP[dname])
                new_props[dname] = "true" if connects else "false"
            cells[(x, y, z)] = (name, new_props, nbt)
        elif name in FENCE_BLOCKS:
            new_props = dict(props)
            new_props["waterlogged"] = new_props.get("waterlogged", "false")
            for dname, dx, dz in dirs:
                nb, nbp = nb_cell(x + dx, y, z + dz)
                connects = nb in FENCE_BLOCKS or is_sturdy_face(nb, nbp, OPP[dname])
                new_props[dname] = "true" if connects else "false"
            cells[(x, y, z)] = (name, new_props, nbt)
        elif name in WALL_BLOCKS:
            new_props = dict(props)
            new_props["waterlogged"] = new_props.get("waterlogged", "false")
            above_n, above_p = nb_cell(x, y + 1, z)
            above_is_solid = (
                above_n in WALL_BLOCKS or above_n in PANE_BLOCKS or is_sturdy_face(above_n, above_p, "north")
            )
            conn = {}
            for dname, dx, dz in dirs:
                nb, nbp = nb_cell(x + dx, y, z + dz)
                connects = nb in WALL_BLOCKS or nb in PANE_BLOCKS or is_sturdy_face(nb, nbp, OPP[dname])
                if not connects:
                    conn[dname] = "none"
                else:
                    conn[dname] = "tall" if above_is_solid else "low"
            straight_ns = conn["north"] != "none" and conn["south"] != "none" and conn["east"] == "none" and conn["west"] == "none"
            straight_ew = conn["east"] != "none" and conn["west"] != "none" and conn["north"] == "none" and conn["south"] == "none"
            up_needed = not (above_n in ("minecraft:air", "minecraft:structure_void") and (straight_ns or straight_ew))
            new_props["up"] = "true" if up_needed else "false"
            new_props.update(conn)
            cells[(x, y, z)] = (name, new_props, nbt)
        elif name.endswith("_stairs"):
            new_props = dict(props)
            new_props["half"] = new_props.get("half", "bottom")
            new_props["shape"] = _compute_stair_shape(cells, in_bounds_fn, x, y, z, new_props)
            cells[(x, y, z)] = (name, new_props, nbt)
        elif name == "apoc_facility:blood_decal":
            new_props = dict(props)
            new_props["amount"] = new_props.get("amount", "1")
            for dname, dx, dz in dirs:
                nb, _ = nb_cell(x + dx, y, z + dz)
                new_props[dname] = "true" if nb == "apoc_facility:blood_decal" else "false"
            cells[(x, y, z)] = (name, new_props, nbt)
        elif name == "apoc_facility:rail_motor":
            new_props = dict(props)
            facing = new_props.get("facing", "north")
            new_props["facing"] = facing
            new_props["powered"] = new_props.get("powered", "true")
            new_props["broken"] = new_props.get("broken", "false")
            odx, _, odz = DIR_VEC[OPP[facing]]
            bn, bp = nb_cell(x + odx, y, z + odz)
            new_props["wall"] = "true" if is_sturdy_face(bn, bp, facing) else "false"
            cells[(x, y, z)] = (name, new_props, nbt)

    # Second pass: compute ceiling_rail connections, mount mode, and BFS powered state matching CeilingRailBlock/Network.
    rail_nodes = {"apoc_facility:ceiling_rail", "apoc_facility:rail_motor"}

    def _is_empty_col(px: int, py: int, pz: int) -> bool:
        n, _ = nb_cell(px, py, pz)
        return n in NON_COLLIDING_PASSABLE

    def _find_rail_nb(px: int, py: int, pz: int, dx: int, dz: int):
        sn, _ = nb_cell(px + dx, py, pz + dz)
        if sn in rail_nodes:
            return (px + dx, py, pz + dz)
        an, _ = nb_cell(px, py + 1, pz)
        un, _ = nb_cell(px + dx, py + 1, pz + dz)
        if an not in rail_nodes and _is_empty_col(px + dx, py, pz + dz) and un in rail_nodes:
            return (px + dx, py + 1, pz + dz)
        bn, _ = nb_cell(px, py - 1, pz)
        dn, _ = nb_cell(px + dx, py - 1, pz + dz)
        if bn not in rail_nodes and sn not in rail_nodes and _is_empty_col(px, py - 1, pz) and dn in rail_nodes:
            return (px + dx, py - 1, pz + dz)
        return None

    rail_positions: list[tuple[int, int, int]] = []
    for (x, y, z), (name, props, nbt) in list(cells.items()):
        if name != "apoc_facility:ceiling_rail":
            continue
        rail_positions.append((x, y, z))
        new_props = dict(props)
        new_props["broken"] = new_props.get("broken", "false")
        new_props["powered"] = "false"
        for dname, dx, dz in dirs:
            new_props[dname] = "true" if _find_rail_nb(x, y, z, dx, dz) is not None else "false"
        an, ap = nb_cell(x, y + 1, z)
        if not is_sturdy_face(an, ap, "north"):
            a2n, a2p = nb_cell(x, y + 2, z)
            new_props["mount"] = "suspended" if is_sturdy_face(a2n, a2p, "north") else "flush"
        else:
            f4n, f4p = nb_cell(x, y - 4, z)
            if (
                _is_empty_col(x, y - 1, z)
                and _is_empty_col(x, y - 2, z)
                and _is_empty_col(x, y - 3, z)
                and is_sturdy_face(f4n, f4p, "north")
            ):
                new_props["mount"] = "drop"
            else:
                new_props["mount"] = "flush"
        cells[(x, y, z)] = (name, new_props, nbt)

    if rail_positions:
        visited: set[tuple[int, int, int]] = set()
        for start in rail_positions:
            if start in visited:
                continue
            _, sp, _ = cells[start]
            if sp.get("broken") == "true":
                continue
            comp: list[tuple[int, int, int]] = []
            q = deque([start])
            visited.add(start)
            powered = False
            while q:
                cx, cy, cz = q.popleft()
                comp.append((cx, cy, cz))
                for dname, dx, dz in dirs:
                    nb_pos = _find_rail_nb(cx, cy, cz, dx, dz)
                    if nb_pos is None:
                        continue
                    nb_name, nb_props, _ = cells[nb_pos]
                    if nb_name == "apoc_facility:rail_motor":
                        if nb_props.get("broken") != "true" and nb_props.get("powered") == "true":
                            powered = True
                    elif nb_name == "apoc_facility:ceiling_rail" and nb_props.get("broken") != "true":
                        odx, _, odz = DIR_VEC[OPP[dname]]
                        if _find_rail_nb(nb_pos[0], nb_pos[1], nb_pos[2], odx, odz) == (cx, cy, cz):
                            if nb_pos not in visited:
                                visited.add(nb_pos)
                                q.append(nb_pos)
            if powered:
                for p in comp:
                    rn, rp, rnbt = cells[p]
                    rp = dict(rp)
                    rp["powered"] = "true"
                    cells[p] = (rn, rp, rnbt)


def audit_blockstates(cells: dict, in_bounds_fn) -> None:
    """Assert zero orientation, pairing, wall-mounting, railing, or stair-walkability errors across all cells."""
    def nb_cell(px: int, py: int, pz: int) -> tuple[str, dict[str, str]]:
        if not in_bounds_fn(px, py, pz):
            return ("minecraft:structure_void", {})
        c = cells.get((px, py, pz))
        return (c[0], c[1]) if c is not None else ("minecraft:structure_void", {})

    errors: list[str] = []

    for pos, (name, props, _nbt) in sorted(cells.items()):
        x, y, z = pos
        f = props.get("facing", "north")

        # 1. Two-part hospital beds
        if name == "apoc_facility:military_hospital_bed_head":
            dx, _, dz = DIR_VEC[OPP[f]]
            fn, fp = nb_cell(x + dx, y, z + dz)
            if fn != "apoc_facility:military_hospital_bed_foot" or fp.get("facing") != f:
                errors.append(f"Bed head@{pos} facing={f} missing matching foot at {(x+dx, y, z+dz)} (got {fn} {fp})")
        elif name == "apoc_facility:military_hospital_bed_foot":
            dx, _, dz = DIR_VEC[f]
            hn, hp = nb_cell(x + dx, y, z + dz)
            if hn != "apoc_facility:military_hospital_bed_head" or hp.get("facing") != f:
                errors.append(f"Bed foot@{pos} facing={f} missing matching head at {(x+dx, y, z+dz)} (got {hn} {hp})")
        elif name == "apoc_facility:hospital_ward_bed_head":
            dx, _, dz = DIR_VEC[OPP[f]]
            fn, fp = nb_cell(x + dx, y, z + dz)
            if fn != "apoc_facility:hospital_ward_bed_foot" or fp.get("facing") != f:
                errors.append(f"Ward bed head@{pos} facing={f} missing matching foot at {(x+dx, y, z+dz)} (got {fn} {fp})")
        elif name == "apoc_facility:hospital_ward_bed_foot":
            dx, _, dz = DIR_VEC[f]
            hn, hp = nb_cell(x + dx, y, z + dz)
            if hn != "apoc_facility:hospital_ward_bed_head" or hp.get("facing") != f:
                errors.append(f"Ward bed foot@{pos} facing={f} missing matching head at {(x+dx, y, z+dz)} (got {hn} {hp})")

        # 1b. Multi-cell wrecked vehicles (WreckVehicleBlock)
        elif name in VEHICLE_SPECS:
            vw, vh, vl = VEHICLE_SPECS[name]
            cw_dx, _, cw_dz = DIR_VEC[CW[f]]
            opp_dx, _, opp_dz = DIR_VEC[OPP[f]]
            part = int(props.get("part", "0"))
            if part == 0:
                for vz in range(vl):
                    for vy in range(vh):
                        for vx in range(vw):
                            ep = vx + vw * (vy + vh * vz)
                            px = x + cw_dx * vx + opp_dx * vz
                            py = y + vy
                            pz = z + cw_dz * vx + opp_dz * vz
                            cn, cp = nb_cell(px, py, pz)
                            if cn != name or cp.get("facing") != f or cp.get("part") != str(ep):
                                errors.append(f"{name}@{pos} f={f} cell {ep} mismatch at {(px, py, pz)}: got {cn} {cp}")
            else:
                vx = part % vw
                vy = (part // vw) % vh
                vz = part // (vw * vh)
                ox = x - cw_dx * vx - opp_dx * vz
                oy = y - vy
                oz = z - cw_dz * vx - opp_dz * vz
                on, op = nb_cell(ox, oy, oz)
                if on != name or op.get("facing") != f or op.get("part") != "0":
                    errors.append(f"Orphan {name} cell@{pos} part={part} f={f}: missing origin at {(ox, oy, oz)} (got {on} {op})")

        # 2. Two-part weapon cases
        elif name == "apoc_facility:weapon_case_left":
            dx, dy, dz = MODEL_X0_DIR[f]
            rn, rp = nb_cell(x + dx, y + dy, z + dz)
            if rn != "apoc_facility:weapon_case_right" or rp.get("facing") != f:
                errors.append(f"Weapon case left@{pos} facing={f} missing right at {(x+dx, y+dy, z+dz)} (got {rn} {rp})")
        elif name == "apoc_facility:weapon_case_right":
            dx, dy, dz = MODEL_X0_DIR[OPP[f]]
            ln, lp = nb_cell(x + dx, y + dy, z + dz)
            if ln != "apoc_facility:weapon_case_left" or lp.get("facing") != f:
                errors.append(f"Weapon case right@{pos} facing={f} missing left at {(x+dx, y+dy, z+dz)} (got {ln} {lp})")

        # 3. Two-tall lockers
        elif name == "apoc_facility:tall_locker_bottom":
            tn, tp = nb_cell(x, y + 1, z)
            if tn != "apoc_facility:tall_locker_top" or tp.get("facing") != f:
                errors.append(f"Tall locker bottom@{pos} facing={f} missing top above (got {tn} {tp})")
        elif name == "apoc_facility:tall_locker_top":
            bn, bp = nb_cell(x, y - 1, z)
            if bn != "apoc_facility:tall_locker_bottom" or bp.get("facing") != f:
                errors.append(f"Tall locker top@{pos} facing={f} missing bottom below (got {bn} {bp})")
        elif name == "apoc_facility:bio_specimen_tank":
            lower = props.get("half", "lower") == "lower"
            on, op = nb_cell(x, y + 1 if lower else y - 1, z)
            if (on != name or op.get("half", "lower") != ("upper" if lower else "lower") or op.get("facing", "north") != f
                    or op.get("state", "on") != props.get("state", "on")):
                errors.append(f"Specimen tank@{pos} half={props.get('half', 'lower')} facing={f} has no matching other half (got {on} {op})")

        # 4. Doors & double-door hinge symmetry (1x2) + multi-block bulkhead doors (2x3, 3x3)
        elif name in ("apoc_facility:hermetic_blast_door", "apoc_facility:cleanroom_airlock_door"):
            if props.get("hinge") == "left" and props.get("row") == "bottom":
                dx, _, dz = DIR_VEC[CW[f]]
                op = props.get("open", "false")
                for r, rname in enumerate(("bottom", "middle", "top")):
                    for c, hname in enumerate(("left", "right")):
                        pn, pp = nb_cell(x + dx * c, y + r, z + dz * c)
                        if (pn != name or pp.get("facing") != f or pp.get("hinge") != hname
                                or pp.get("row") != rname or pp.get("open", "false") != op):
                            errors.append(f"2x3 door {name}@{pos} f={f} mismatch at col={c},row={r}: got {pn} {pp}")
        elif name == "apoc_facility:heavy_bulkhead_door":
            if props.get("col") == "left" and props.get("row") == "bottom":
                dx, _, dz = DIR_VEC[CW[f]]
                op = props.get("open", "false")
                for r, rname in enumerate(("bottom", "middle", "top")):
                    for c, cname in enumerate(("left", "center", "right")):
                        pn, pp = nb_cell(x + dx * c, y + r, z + dz * c)
                        if (pn != name or pp.get("facing") != f or pp.get("col") != cname
                                or pp.get("row") != rname or pp.get("open", "false") != op):
                            errors.append(f"Heavy bulkhead door@{pos} f={f} mismatch at col={c},row={r}: got {pn} {pp}")
        elif name.endswith("_door") and name != "apoc_facility:fallen_door":
            if props.get("half") == "lower":
                un, up = nb_cell(x, y + 1, z)
                if un != name or up.get("half") != "upper" or up.get("facing") != f or up.get("hinge") != props.get("hinge"):
                    errors.append(f"Door pair mismatch@{pos}: lower={props}, upper={un} {up}")
                for sdir in (CCW[f], CW[f]):
                    sdx, _, sdz = DIR_VEC[sdir]
                    sn, sp = nb_cell(x + sdx, y, z + sdz)
                    if sn == name and sp.get("half") == "lower" and sp.get("facing") == f:
                        if sp.get("hinge") == props.get("hinge"):
                            errors.append(f"Double door@{pos} and {(x+sdx, y, z+sdz)} share same hinge={props.get('hinge')}")

        # 5. Walkable bottom stairs
        elif name.endswith("_stairs") and props.get("half", "bottom") == "bottom":
            dx, _, dz = DIR_VEC[f]
            if nb_cell(x, y + 1, z)[0] not in NON_COLLIDING_PASSABLE or nb_cell(x, y + 2, z)[0] not in NON_COLLIDING_PASSABLE:
                errors.append(f"Stair@{pos} f={f} lacks 2-block headroom")
            en, ep = nb_cell(x - dx, y, z - dz)
            en_up, _ = nb_cell(x - dx, y + 1, z - dz)
            en_dn, _ = nb_cell(x - dx, y - 1, z - dz)
            if props.get("shape", "straight") == "straight":
                if en not in NON_COLLIDING_PASSABLE or en_up not in NON_COLLIDING_PASSABLE:
                    errors.append(f"Stair@{pos} f={f} entry blocked by {en}/{en_up} at {(x-dx, y, z-dz)}")
                if en_dn in NON_COLLIDING_PASSABLE and not (y == 1 and en_dn == "minecraft:structure_void"):
                    errors.append(f"Stair@{pos} f={f} entry lacks floor support at {(x-dx, y-1, z-dz)} (got {en_dn})")
            nxt_up_n, _ = nb_cell(x + dx, y + 1, z + dz)
            nxt_same_n, _ = nb_cell(x + dx, y, z + dz)
            if nxt_up_n.endswith("_stairs"):
                if nb_cell(x, y + 3, z)[0] not in NON_COLLIDING_PASSABLE or nb_cell(x + dx, y + 2, z + dz)[0] not in NON_COLLIDING_PASSABLE or nb_cell(x + dx, y + 3, z + dz)[0] not in NON_COLLIDING_PASSABLE:
                    errors.append(f"Stair@{pos} f={f} lacks climbing headroom into {(x+dx, y+1, z+dz)}")
            elif nxt_same_n not in NON_COLLIDING_PASSABLE and not nxt_same_n.endswith("_stairs"):
                if nxt_up_n not in NON_COLLIDING_PASSABLE or nb_cell(x + dx, y + 2, z + dz)[0] not in NON_COLLIDING_PASSABLE:
                    errors.append(f"Stair@{pos} f={f} top landing blocked at {(x+dx, y+1, z+dz)}..{(x+dx, y+2, z+dz)}")
            else:
                errors.append(f"Stair@{pos} f={f} leads into air/void at {(x+dx, y, z+dz)} (fwd y+1={nxt_up_n}, y={nxt_same_n})")

        # 6. Wall-mounted props
        if name in WALL_MOUNTED_BLOCKS:
            bdx, _, bdz = DIR_VEC[OPP[f]]
            fdx, _, fdz = DIR_VEC[f]
            bn, _ = nb_cell(x + bdx, y, z + bdz)
            fn, fp = nb_cell(x + fdx, y, z + fdz)
            if bn in AIR_LIKE:
                errors.append(f"Wall prop {name}@{pos} f={f} floating: back {(x+bdx, y, z+bdz)} is {bn}")
            if name == "apoc_facility:hazmat_rack":
                if nb_cell(x, y + 1, z)[0] not in AIR_LIKE:
                    errors.append(f"Hazmat rack@{pos} upper half blocked at {(x, y+1, z)}")
                if nb_cell(x + bdx, y + 1, z + bdz)[0] in AIR_LIKE:
                    errors.append(f"Hazmat rack@{pos} f={f} upper back floating at {(x+bdx, y+1, z+bdz)}")
            if is_sturdy_face(fn, fp, OPP[f]) or fn.endswith("_stairs"):
                errors.append(f"Wall prop {name}@{pos} f={f} front blocked by {fn} at {(x+fdx, y, z+fdz)}")

        # 7. Front-facing furniture / appliances
        if name in FRONT_FACING_FURNITURE:
            fdx, _, fdz = DIR_VEC[f]
            fn, fp = nb_cell(x + fdx, y, z + fdz)
            if is_sturdy_face(fn, fp, OPP[f]):
                errors.append(f"Furniture {name}@{pos} f={f} faces directly into solid {fn} at {(x+fdx, y, z+fdz)}")

        # 8. Folding chair facing adjacent table/console
        if name == "apoc_facility:folding_chair":
            adj_tables = [d for d, (dx, _, dz) in DIR_VEC.items() if nb_cell(x + dx, y, z + dz)[0] in TABLE_BLOCKS]
            if adj_tables and f not in adj_tables:
                errors.append(f"Folding chair@{pos} f={f} not facing adjacent table(s) {adj_tables}")

        # 9. Mess bench parallel to adjacent mess_table
        if name == "apoc_facility:mess_bench":
            adj_t = [d for d, (dx, _, dz) in DIR_VEC.items() if nb_cell(x + dx, y, z + dz)[0] == "apoc_facility:mess_table"]
            if adj_t:
                along_x = f in ("north", "south")
                if along_x and not any(d in ("north", "south") for d in adj_t):
                    errors.append(f"Mess bench@{pos} f={f} perpendicular to mess_table at {adj_t}")
                if not along_x and not any(d in ("east", "west") for d in adj_t):
                    errors.append(f"Mess bench@{pos} f={f} perpendicular to mess_table at {adj_t}")

        # 10. Catwalk railing support & rim orientation
        if name == "apoc_facility:catwalk_railing":
            if nb_cell(x, y - 1, z)[0] in AIR_LIKE:
                errors.append(f"Catwalk railing@{pos} floating over air/void")
            bdx, _, bdz = DIR_VEC[OPP[f]]
            fdx, _, fdz = DIR_VEC[f]
            rim_same_n, rim_same_p = nb_cell(x + bdx, y, z + bdz)
            if is_sturdy_face(rim_same_n, rim_same_p, f):
                errors.append(f"Catwalk railing@{pos} f={f} pressed against solid wall {rim_same_n} at {(x+bdx, y, z+bdz)}")
            rim_dn_n, _ = nb_cell(x + bdx, y - 1, z + bdz)
            in_dn_n, _ = nb_cell(x + fdx, y - 1, z + fdz)
            if rim_dn_n not in AIR_LIKE and in_dn_n in AIR_LIKE:
                errors.append(f"Catwalk railing@{pos} f={f} reversed: rim floor={rim_dn_n}, inner floor={in_dn_n}")

    assert not errors, "Blockstate audit failed:\n  " + "\n  ".join(errors)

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
    if isinstance(val, float):
        return 6, val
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
    if tag_type == 6:
        return struct.pack(">d", float(val))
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


LOOT_LOCKS = {
    "none",
    "apoc_facility:military_storage",
    "apoc_facility:military_armory",
    "apoc_facility:military_common",
    "apoc_facility:military_hospital",
    "apoc_facility:modern_base",
    "apoc_facility:bunker_core",
    "apoc_facility:magitech_containment",
    "apoc_facility:industrial_ops",
    "apoc_facility:industrial_customs",
    "apoc_facility:industrial_director",
}


def loot_marks(base: int | None = None, lock: str | None = None) -> dict:
    """The block-entity nbt that marks a searchable container for apoc-raid's loot budget (design doc, raid: "标记").

    ``base``: the budget's base, a whole number 10-50; None leaves raid's config ``lootBudget`` (20).
    ``lock``: the lock the container counts as behind, one of ``LOOT_LOCKS`` (``"none"``: behind none, even in a locked
    room); None leaves it to the room it is in (apoc-facility's ``LockQuery``), as before.
    Any block of a container more than one block big will do; raid reads the first that is marked. For example:

        b.set(23, 1, 9, "apoc_facility:tall_locker_bottom", {"facing": "west"}, loot_marks(base=35, lock="apoc_facility:bunker_core"))

    which writes ``{components: {"apoc_raid:loot": {base: 35, lock: "apoc_facility:bunker_core"}}}``.
    """
    marks: dict = {}
    if base is not None:
        assert isinstance(base, int) and 10 <= base <= 50, f"loot base {base!r} is not a whole number from 10 to 50"
        marks["base"] = nbt_int(base)
    if lock is not None:
        assert lock in LOOT_LOCKS, f"loot lock {lock!r} is none of {sorted(LOOT_LOCKS)}"
        marks["lock"] = nbt_string(lock)
    assert marks, "loot_marks() with neither a base nor a lock marks nothing"
    return {"components": nbt_compound({"apoc_raid:loot": nbt_compound(marks)})}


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
        self.entities: list[tuple[tuple[float, float, float], dict]] = []
        self.fill(0, 0, 0, sx - 1, sy - 1, sz - 1, "minecraft:structure_void")

    def entity(self, x: float, y: float, z: float, nbt: dict) -> None:
        """An entity with its feet at (x, y, z), in blocks from the structure's corner; nbt with its id, without Pos."""
        if not (0 <= x < self.sx and 0 <= y < self.sy and 0 <= z < self.sz):
            raise IndexError(f"Entity out of structure bounds {(x, y, z)} in {(self.sx, self.sy, self.sz)}")
        self.entities.append(((x, y, z), nbt))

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

    def place_double_swing_door(self, x: int, y: int, z: int, facing: str,
                                name: str = "apoc_facility:hospital_swing_door") -> None:
        """Place a 2x2 double door aligned along CW[facing] with hinges anchored on the outer doorframes."""
        cw_dx, _, cw_dz = DIR_VEC[CW[facing]]
        self.place_door(x, y, z, name, facing, hinge="left", lock_categories=None, powered="false")
        self.place_door(x + cw_dx, y, z + cw_dz, name, facing, hinge="right", lock_categories=None, powered="false")

    def place_ward_bed(self, head_x: int, y: int, head_z: int, facing: str) -> None:
        """Place a 2-block hospital_ward_bed pair from its head position."""
        dx, _, dz = OPEN_DELTA[OPP[facing]]
        self.set(head_x, y, head_z, "apoc_facility:hospital_ward_bed_head", {"facing": facing})
        self.set(head_x + dx, y, head_z + dz, "apoc_facility:hospital_ward_bed_foot", {"facing": facing})

    def place_military_bed(self, head_x: int, y: int, head_z: int, facing: str) -> None:
        """Place a 2-block military_hospital_bed pair (standalone fallback for apoc_medical surgery beds)."""
        dx, _, dz = OPEN_DELTA[OPP[facing]]
        self.set(head_x, y, head_z, "apoc_facility:military_hospital_bed_head", {"facing": facing})
        self.set(head_x + dx, y, head_z + dz, "apoc_facility:military_hospital_bed_foot", {"facing": facing})

    def place_tall_locker(self, x: int, y: int, z: int, facing: str, nbt: dict | None = None) -> None:
        """Place a 2-tall locker pair with optional loot NBT on the bottom cell."""
        self.set(x, y, z, "apoc_facility:tall_locker_bottom", {"facing": facing}, nbt)
        self.set(x, y + 1, z, "apoc_facility:tall_locker_top", {"facing": facing})

    def place_specimen_tank(self, x: int, y: int, z: int, facing: str, state: str = "on") -> None:
        """Place a 2-block-tall bio_specimen_tank pair."""
        self.set(x, y, z, "apoc_facility:bio_specimen_tank", {"facing": facing, "half": "lower", "state": state})
        self.set(x, y + 1, z, "apoc_facility:bio_specimen_tank", {"facing": facing, "half": "upper", "state": state})

    def place_airlock_2x3(self, x: int, y: int, z: int, facing: str,
                          name: str = "apoc_facility:cleanroom_airlock_door") -> None:
        """Place a 2x3 unlocked heavy airlock door anchored at its left bottom cell along CW[facing]."""
        cw_dx, _, cw_dz = DIR_VEC[CW[facing]]
        for col, hinge in enumerate(("left", "right")):
            cx, cz = x + cw_dx * col, z + cw_dz * col
            for dy, rname in enumerate(("bottom", "middle", "top")):
                self.set(cx, y + dy, cz, name, {
                    "facing": facing, "open": "false", "hinge": hinge, "row": rname,
                })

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
        """Place all 30 cells (2x3x5) of apoc_facility:ambulance anchored at its nose-left-bottom origin."""
        self._place_vehicle("apoc_facility:ambulance", 2, 3, 5, ox, oy, oz, facing)

    def place_sedan_wreck(self, ox: int, oy: int, oz: int, facing: str) -> None:
        """Place all 16 cells (2x2x4) of apoc_facility:sedan_wreck anchored at its nose-left-bottom origin."""
        self._place_vehicle("apoc_facility:sedan_wreck", 2, 2, 4, ox, oy, oz, facing)

    def place_box_truck_wreck(self, ox: int, oy: int, oz: int, facing: str) -> None:
        """Place all 30 cells (2x3x5) of apoc_facility:box_truck_wreck anchored at its nose-left-bottom origin."""
        self._place_vehicle("apoc_facility:box_truck_wreck", 2, 3, 5, ox, oy, oz, facing)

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
        """Compute baked connection blockstate properties for fences, iron bars, masonry walls, and stairs."""
        auto_connect_cells(self.cells, lambda px, py, pz: 0 <= px < self.sx and 0 <= py < self.sy and 0 <= pz < self.sz)

    def _is_walkable_space(self, x: int, y: int, z: int) -> bool:
        if not (0 <= x < self.sx and 0 <= y < self.sy and 0 <= z < self.sz):
            return False
        name, props, _ = self.cells[(x, y, z)]
        if name in NON_COLLIDING_PASSABLE:
            return True
        if name == "apoc_facility:barrier_gate_pole" and props.get("open") == "true":
            return True
        if name in ("apoc_facility:military_tent_wall", "apoc_facility:desert_tent_wall", "apoc_facility:quarantine_tarp") and props.get("open") == "true":
            return True
        if name in (
            "apoc_facility:hospital_swing_door",
            "apoc_facility:heavy_bunker_door",
            "apoc_facility:cleanroom_airlock_door",
            "apoc_facility:hermetic_blast_door",
            "apoc_facility:heavy_bulkhead_door",
            "minecraft:spruce_door",
            "minecraft:acacia_door",
            "minecraft:oak_door",
            "minecraft:birch_door",
            "minecraft:dark_oak_door",
        ):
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
        self.auto_connect_blocks()
        audit_blockstates(self.cells, lambda px, py, pz: 0 <= px < self.sx and 0 <= py < self.sy and 0 <= pz < self.sz)

        # 1. Namespace & forbidden blocks check
        for pos, (name, props, _nbt) in self.cells.items():
            ns = name.split(":", 1)[0]
            assert ns in ("minecraft", "apoc_facility"), f"Disallowed mod block at {pos}: {name}"
            assert name not in FORBIDDEN_BLOCKS, f"Forbidden vanilla block at {pos}: {name}"
            if not allow_weapons:
                assert name not in (
                    "apoc_facility:heavy_machine_gun",
                    "apoc_facility:grenade_launcher",
                    "apoc_facility:mortar",
                    "apoc_facility:recoilless_rifle",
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
            if name in ("apoc_facility:heavy_machine_gun", "apoc_facility:grenade_launcher", "apoc_facility:recoilless_rifle"):
                f = props["facing"]
                dx, _, dz = OPEN_DELTA[f]
                fx, fz = wx + dx, wz + dz
                front_name, front_props, _ = self.cells[(fx, wy, fz)]
                if front_name == "apoc_facility:sandbag":
                    assert int(front_props.get("layers", "3")) <= 2, f"Weapon muzzle blocked at {(fx, wy, fz)}"
                bx, bz = wx - dx, wz - dz
                assert self._is_walkable_space(bx, wy, bz) and self._is_walkable_space(bx, wy + 1, bz), (
                    f"{name} missing gunner standing space at {(bx, wy, bz)}"
                )
                if name == "apoc_facility:recoilless_rifle":
                    for k in (1, 2, 3):
                        rx, rz = wx - k * dx, wz - k * dz
                        assert self._is_walkable_space(rx, wy, rz), (
                            f"Recoilless rifle backblast obstructed at {(rx, wy, rz)}"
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
            "entities": nbt_list(10, [{
                "pos": nbt_list(6, [float(v) for v in at]),
                "blockPos": nbt_list(3, [int(v) for v in at]),
                "nbt": nbt_compound(nbt),
            } for at, nbt in self.entities]),
        }
        raw = encode_root_compound(root)
        with gzip.GzipFile(filename=out_path, mode="wb", mtime=0) as f:
            f.write(raw)
        print(f"Wrote {out_path} ({self.sx}x{self.sy}x{self.sz}, {len(blocks)} blocks, {len(palette)} palette states)")
