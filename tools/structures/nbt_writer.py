"""Pure-Python StructureTemplate NBT writer and structural audit toolkit for apoc-facility blueprints.

Produces sparse gzip-compressed Minecraft 1.21.1 (DataVersion 3955) StructureTemplate ``.nbt`` files, wherever
``StructureBuilder.write_nbt`` is told to or, with ``StructureBuilder.save("mountain_shrine", 0, module="land")``, where a
module of ours has its own: ``apoc-land/src/main/resources/data/apoc_land/structure/mountain_shrine/0.nbt``.

Sparse ``minecraft:structure_void`` support:
  Cells left as ``minecraft:structure_void`` are omitted from the exported NBT ``blocks`` list so native terrain and
  natural surroundings remain undisturbed when generated with ``start_height: -1`` and ``terrain_adaptation: beard_thin``.
  Interior cavities and approaches that should carve out terrain must explicitly place ``minecraft:air``.
"""
from __future__ import annotations

from collections import deque
from dataclasses import dataclass
from functools import lru_cache
import gzip
import json
from pathlib import Path
import re
import struct

DATA_VERSION = 3955
ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "apoc-facility/src/main/resources/assets/apoc_facility"


def structure_file(place: str, variant: str | int, module: str = "facility", namespace: str | None = None) -> Path:
    """Where a module keeps the template ``<namespace>:<place>/<variant>``; its namespace is ``apoc_<module>`` unless said."""
    namespace = namespace or f"apoc_{module}"
    return ROOT / f"apoc-{module}/src/main/resources/data/{namespace}/structure/{place}/{variant}.nbt"


def _wild() -> dict[str, dict[str, tuple[int, ...]]]:
    """The blocks of the open country and the sea as they are registered (dev.apoc.facility.wild.WildBlocks, land.LandBlocks, sea.SeaBlocks, manor.ManorBlocks, stop.StopBlocks), so that nobody types them
    twice: by what they are made with (``cube``, ``loose``, ``big`` …) their ids, and of the big ones the numbers after it:
    how wide, high and deep, and of a ``bigContainer`` the cell that is searched."""
    out: dict[str, dict[str, tuple[int, ...]]] = {}
    for of, file in (("WILD", "wild/WildBlocks"), ("LAND", "land/LandBlocks"), ("SEA", "sea/SeaBlocks"), ("MANOR", "manor/ManorBlocks"), ("STOP", "stop/StopBlocks")):
        path = ROOT / f"apoc-facility/src/main/java/dev/apoc/facility/{file}.java"
        if not path.exists():
            continue
        for made, name, rest in re.findall(of + r'\s*\.(\w+)\(\s*"([a-z0-9_]+)"([^;]*);', path.read_text(encoding="utf-8")):
            if made == "add":
                made = re.search(r"new (\w+)\(", rest)[1]
            numbers = re.match(r"\s*((?:,\s*\d+\s*)+)", rest)
            out.setdefault(made, {})[f"apoc_facility:{name}"] = tuple(map(int, re.findall(r"\d+", numbers[1]))) if numbers else ()
    return out


WILD = _wild()
WILD_BLOCKS = {name for made in WILD.values() for name in made}

INDESTRUCTIBLE_BLOCKS = {
    "apoc_facility:radiation_source",
    "apoc_facility:toxic_gas_source",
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
    "minecraft:light",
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
    # the town's and the rooms': what grows, what is painted or drips on a wall, wires, a shop's curtain, bent rods
    "apoc_facility:ivy",
    "apoc_facility:ivy_hanging",
    "apoc_facility:moss_carpet_patch",
    "apoc_facility:leaf_litter",
    "apoc_facility:weeds",
    "apoc_facility:shrub",
    "apoc_facility:silver_grass",
    "apoc_facility:tall_dry_grass",
    "apoc_facility:stencil_decal",
    "apoc_facility:rust_stain_decal",
    "apoc_facility:overhead_wires",
    "apoc_facility:service_drop",
    "apoc_facility:wall_advert_ironworks",
    "apoc_facility:transformer_leads",
    "apoc_facility:noren",
    "apoc_facility:rebar_burst",
    "apoc_facility:toxic_gas_source",
    "apoc_facility:factory_safety_sign",
}

NON_COLLIDING_PASSABLE.update(*(WILD.get(made, {}) for made in ("loose", "plant", "decal", "PlantBlock", "DecalBlock")))

# Doors one opens by hand (StructureTestHelper.isPassable). Those of several cells only if they are whole: see walks_through.
HAND_PASSABLE_DOORS = {
    "apoc_facility:hospital_swing_door",
    "apoc_facility:heavy_bunker_door",
    "apoc_facility:shipping_container_door",
    "apoc_facility:cleanroom_airlock_door",
    "apoc_facility:hermetic_blast_door",
    "apoc_facility:heavy_bulkhead_door",
    "apoc_facility:apartment_door",
    "apoc_facility:shop_door_glass",
    "apoc_facility:sliding_door_wood",
    "apoc_facility:ship_door",
    "minecraft:spruce_door",
    "minecraft:acacia_door",
    "minecraft:oak_door",
    "minecraft:birch_door",
    "minecraft:dark_oak_door",
}
# Doors three high, by what tells their columns apart, from left to right as one faces them (BulkheadDoorBlock).
BULKHEAD_DOORS = {
    "apoc_facility:hermetic_blast_door": ("hinge", ("left", "right")),
    "apoc_facility:cleanroom_airlock_door": ("hinge", ("left", "right")),
    "apoc_facility:heavy_bulkhead_door": ("col", ("left", "center", "right")),
}
# Walls of cloth, open if their state says so.
CLOTH_WALLS = {"apoc_facility:military_tent_wall", "apoc_facility:desert_tent_wall", "apoc_facility:quarantine_tarp"}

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
    # the town's and the rooms'
    "apoc_facility:town_plaster_grey",
    "apoc_facility:town_plaster_grey_worn",
    "apoc_facility:town_plaster_ochre",
    "apoc_facility:town_plaster_ochre_worn",
    "apoc_facility:town_plaster_white",
    "apoc_facility:town_plaster_white_worn",
    "apoc_facility:town_tile_white",
    "apoc_facility:town_tile_brown",
    "apoc_facility:town_block_wall",
    "apoc_facility:town_wood_siding",
    "apoc_facility:town_corrugated_rust",
    "apoc_facility:town_corrugated_blue",
    "apoc_facility:town_roof_felt",
    "apoc_facility:town_fascia_stripes",
    "apoc_facility:town_fascia_red",
    "apoc_facility:snowed_road_line",
    "apoc_facility:barn_boards_gaps",
    "apoc_facility:roof_tile_grey",
    "apoc_facility:roof_tin_red",
    "apoc_facility:sidewalk_paver",
    "apoc_facility:highway_girder",
    "apoc_facility:highway_soffit",
    "apoc_facility:road_cracked",
    "apoc_facility:road_patched",
    "apoc_facility:road_manhole",
    "apoc_facility:road_gravel_shoulder",
    "apoc_facility:road_line_white",
    "apoc_facility:road_line_dashed",
    "apoc_facility:road_line_edge",
    "apoc_facility:road_line_yellow",
    "apoc_facility:road_crossing",
    "apoc_facility:road_stop_line",
    "apoc_facility:gutter_grate",
    "apoc_facility:tactile_bars",
    "apoc_facility:tactile_dots",
    "apoc_facility:tatami",
    "apoc_facility:crate_stack",
    "apoc_facility:tank_shell",
    "apoc_facility:reefer_wall",
    "apoc_facility:hull_plating",
    "apoc_facility:deck_plate",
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
    "minecraft:ice",
    "minecraft:packed_ice",
    "minecraft:blue_ice",
    "minecraft:snow_block",
    *(name for made in ("cube", "face", "TownGroundBlock", "SpringStoneBlock") for name in WILD.get(made, {})), "apoc_facility:shore_ice", "apoc_facility:clear_ice", "apoc_facility:fuel_lattice",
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
    "apoc_facility:concrete_pilaster",
    "apoc_facility:cornice",
    "apoc_facility:awning_red",
    "apoc_facility:awning_green",
    "apoc_facility:awning_blue",
    "apoc_facility:downpipe",
    "apoc_facility:wall_vent",
    "apoc_facility:gas_meter",
    "apoc_facility:electric_meter",
    "apoc_facility:mailbox_bank",
    "apoc_facility:window_box_ac",
    "apoc_facility:caged_ladder",
    "apoc_facility:factory_safety_sign",
    "apoc_facility:substation_plate",
    "apoc_facility:wall_advert_ironworks",
    "apoc_facility:radiator",
    "apoc_facility:ship_name",
}

# Drawn higher than their block: no full block over them.
TALL_DRAWN = {
    "apoc_facility:medical_screen",
    "apoc_facility:field_stove",
    "apoc_facility:decon_shower_frame",
    "apoc_facility:road_sign",
    "apoc_facility:bus_stop_sign",
    "apoc_facility:post_box",
    "apoc_facility:tv_antenna",
    "apoc_facility:laundry_rack",
    "apoc_facility:helm_wheel",
    "apoc_facility:crane_seat",
    "apoc_facility:engine_control_panel",
    "apoc_facility:izakaya_counter",
    "apoc_facility:workbench_vise",
}
# What hangs from the block over it.
HANGING_BLOCKS = {
    "apoc_facility:chain_hoist",
    "apoc_facility:lantern_red",
    "apoc_facility:high_bay_lamp",
    "apoc_facility:ivy_hanging",
    "apoc_facility:icicles",
}
# Two in line, facing the same way, are one bed; its pillow is on the side they face.
LONG_BEDS = {"apoc_facility:bunk_bed_frame", "apoc_facility:field_stretcher"}
# Machines two blocks high: half=lower is what is searched, and has the loot marks.
TALL_MACHINES = {"apoc_facility:display_cooler", "apoc_facility:vending_machine"}
# Lamps of two halves, lower and upper (TallLampBlock).
TALL_LAMPS = {name for name in WILD.get("TallLampBlock", {})}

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
    "apoc_facility:display_cooler",
    "apoc_facility:vending_machine",
    "apoc_facility:drink_machine_red",
    "apoc_facility:drink_machine_white",
    "apoc_facility:drink_machine_blue",
    "apoc_facility:home_fridge",
    "apoc_facility:switchgear_cabinet",
    "apoc_facility:steel_bookshelf",
    "apoc_facility:tansu",
    "apoc_facility:shoe_rack",
    "apoc_facility:washing_machine",
    "apoc_facility:magazine_rack",
    "apoc_facility:photocopier",
    "apoc_facility:cctv_console",
    "apoc_facility:tv_old",
    "apoc_facility:kitchen_counter",
    "apoc_facility:kitchen_sink",
    "apoc_facility:kitchen_stove",
    "apoc_facility:toilet_home",
    "apoc_facility:ship_console",
    "apoc_facility:engine_control_panel",
    "apoc_facility:sump_pump",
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
    "apoc_facility:office_desk",
}

VEHICLE_SPECS = {
    "apoc_facility:ambulance": (2, 3, 5),
    "apoc_facility:sedan_wreck": (2, 2, 4),
    "apoc_facility:box_truck_wreck": (2, 3, 5),
    "apoc_facility:forklift_wreck": (2, 2, 3),
    "apoc_facility:fishing_skiff_wreck": (2, 2, 4),
}


# Things of several cells: (wide, high, deep), their front to the side they face (BigBlock, WreckVehicleBlock).
BIG_SPECS = {
    **VEHICLE_SPECS,
    **{f"apoc_facility:{name}": size for name, size in {
        "rooftop_water_tank": (2, 2, 2), "rooftop_ac_unit": (2, 2, 2), "tetrapod": (2, 2, 2),
        **{f"shop_sign_{kind}": (3, 1, 1) for kind in (
            "cleaning", "izakaya", "books", "pharmacy", "ramen", "liquor", "electric", "cafe", "conbini", "gas", "barber", "greengrocer", "ironmonger", "clothes",
            "butcher", "bath")},
        **{f"blade_sign_{kind}": (1, 3, 1) for kind in ("snack", "clinic", "hotel", "pachinko", "cleaning", "izakaya", "pharmacy", "books", "trade")}, "name_board": (3, 1, 1),
        "wall_advert_ironworks": (9, 2, 1), "substation_plate": (1, 2, 1), "transformer_leads": (2, 1, 1),
        "nobori": (1, 2, 1),
        "gantry_sign_green": (3, 2, 1), "gantry_sign_blue": (3, 2, 1), "checkpoint_sign": (2, 1, 1),
        "drink_machine_red": (1, 2, 1), "drink_machine_white": (1, 2, 1), "drink_machine_blue": (1, 2, 1),
        "fuel_pump": (1, 2, 1), "phone_booth": (1, 3, 1), "village_speaker": (1, 2, 1), "price_sign": (1, 3, 1), "guard_booth": (2, 3, 2),
        "bicycle": (2, 1, 1), "level_crossing_signal": (3, 3, 1), "rail_track": (3, 1, 1), "greenhouse_hoop": (5, 3, 1),
        "kei_car": (2, 2, 4), "kei_van": (2, 2, 4), "kei_truck": (2, 2, 4), "army_truck": (3, 3, 7), "bus_wreck": (3, 3, 9),
        "silver_grass": (1, 2, 1), "broken_slab": (3, 2, 3), "futon": (1, 1, 2), "home_fridge": (1, 2, 1),
        "xray_tunnel": (3, 3, 3), "transformer_unit": (2, 2, 1), "switchgear_cabinet": (1, 2, 1), "reefer_unit": (3, 3, 1),
        "marine_engine": (3, 3, 6), "ct_scanner": (3, 3, 3),
        "industrial_lathe": (2, 2, 1), "stamping_press": (2, 3, 2), "chemical_reactor": (2, 3, 2), "rail_tank_car": (3, 3, 7),
    }.items()},
    **{name: size[:3] for made in ("big", "bigContainer", "BigBlock", "BigContainerBlock") for name, size in WILD.get(made, {}).items()},
}
# Which cell of those that are searched is the container.
BIG_MAIN = {
    "apoc_facility:drink_machine_red": 0,
    "apoc_facility:drink_machine_white": 0,
    "apoc_facility:drink_machine_blue": 0,
    "apoc_facility:home_fridge": 0,
    "apoc_facility:kei_car": 12,
    "apoc_facility:kei_van": 12,
    "apoc_facility:kei_truck": 12,
    "apoc_facility:army_truck": 58,
    "apoc_facility:bus_wreck": 40,
    "apoc_facility:rail_tank_car": 31,
    **{name: size[3] for name, size in WILD.get("bigContainer", {}).items()},
}


@lru_cache(maxsize=None)
def big_cells(name: str) -> tuple[int, ...]:
    """The numbers of the cells a big thing has: all of its box, or of a hollow one (a gate, a mast) those its shape file
    names. What it has not is free for others."""
    w, h, d = BIG_SPECS[name]
    path = ASSETS / "shapes" / f"{name.split(':', 1)[1]}.json"
    doc = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {}
    if "cells" not in doc:
        return tuple(range(w * h * d))
    assert doc["size"] == [w, h, d], f"{name} is {(w, h, d)}, its shape file is of one of {doc['size']}"
    return tuple(doc["cells"])


def big_part(name: str, x: int, y: int, z: int) -> int:
    """The number of the cell ``x`` to the right (as the thing itself looks), ``y`` up and ``z`` back from its front."""
    w, h, d = BIG_SPECS[name if ":" in name else f"apoc_facility:{name}"]
    assert 0 <= x < w and 0 <= y < h and 0 <= z < d, f"{name} is {(w, h, d)} and has no cell {(x, y, z)}"
    return x + w * (y + h * z)


def big_cell(name: str, x: int, y: int, z: int, facing: str, part: int) -> tuple[int, int, int]:
    """Where cell ``part`` of a big thing stands that has its lower front left one at (x, y, z)."""
    w, h, _ = BIG_SPECS[name]
    px, py, pz = part % w, part // w % h, part // (w * h)
    side, back = DIR_VEC[CW[facing]], DIR_VEC[OPP[facing]]
    return x + side[0] * px + back[0] * pz, y + py, z + side[2] * px + back[2] * pz


# What raid's data has players search (data/apoc_facility/apoc_raid/searchable_block).
SEARCHABLE_CONTAINERS = {
    "apoc_facility:equipment_crate",
    "apoc_facility:ammo_crate",
    "apoc_facility:weapon_case_left",
    "apoc_facility:transit_case",
    "apoc_facility:left_suitcase",
    "apoc_facility:clothes_basket",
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
    "apoc_facility:rail_tank_car",
    # the town's and the rooms'
    "apoc_facility:mailbox_bank",
    "apoc_facility:trash_bags",
    "apoc_facility:trash_cage",
    "apoc_facility:steel_bookshelf",
    "apoc_facility:tansu",
    "apoc_facility:shoe_rack",
    "apoc_facility:washing_machine",
    "apoc_facility:cardboard_boxes",
    "apoc_facility:magazine_rack",
    *BIG_MAIN,
    *WILD.get("container", {}),
}


def is_searchable_container(name: str, props: dict[str, str]) -> bool:
    """Whether raid's data has players search this cell: of a thing of several cells only the one it calls the main one."""
    if name not in SEARCHABLE_CONTAINERS:
        return False
    if name in TALL_MACHINES:
        return props.get("half", "lower") == "lower"
    if name in ("apoc_facility:manor_sideboard", "apoc_facility:manor_bookcase") and props.get("condition") == "empty":
        return False
    if name in BIG_MAIN:
        return int(props.get("part", "0")) == BIG_MAIN[name]
    if name in (
        "apoc_facility:industrial_shelf",
        "apoc_facility:pharmacy_glass_cabinet",
        "apoc_facility:supermarket_shelf",
        "apoc_facility:hardware_shelf",
        "apoc_facility:electronics_shelf",
        "apoc_facility:cargo_rack",
        "apoc_facility:steel_bookshelf",
    ):
        return props.get("condition", "stocked") == "stocked"
    return True


@lru_cache(maxsize=None)
def _shape(name: str) -> tuple | None:
    """What the town's or the rooms' block ``name`` is made of, as the game reads it (dev.apoc.facility.kit.Shapes)."""
    path = ASSETS / "shapes" / f"{name.split(':', 1)[1]}.json"
    if not name.startswith("apoc_facility:") or not path.exists():
        return None
    return tuple((dict(pair.split("=") for pair in key.split(",") if pair), boxes)
                 for key, boxes in json.loads(path.read_text(encoding="utf-8")).items() if key not in ("size", "cells"))


@lru_cache(maxsize=None)
def _boxes(name: str, props: tuple) -> tuple | None:
    shape, state = _shape(name), dict(props)
    if shape is None:
        return None
    fits = [(when, boxes) for when, boxes in shape if all(state.get(k) == v for k, v in when.items())]
    if not fits:
        return ((0, 0, 0, 16, 16, 16),)
    boxes = max(fits, key=lambda e: len(e[0]))[1]
    if name in BIG_SPECS:
        w, h, _ = BIG_SPECS[name]
        part = int(state.get("part", 0))
        at = (16 * (part % w), 16 * (part // w % h), 16 * (part // (w * h)))
        boxes = [[max(0, b[i] - at[i]) for i in range(3)] + [min(16, b[i + 3] - at[i]) for i in range(3)] for b in boxes]
        boxes = [b for b in boxes if all(b[i] < b[i + 3] for i in range(3))]
    turn = {
        "east": lambda b: (16 - b[5], b[1], b[0], 16 - b[2], b[4], b[3]),
        "south": lambda b: (16 - b[3], b[1], 16 - b[5], 16 - b[0], b[4], 16 - b[2]),
        "west": lambda b: (b[2], b[1], 16 - b[3], b[5], b[4], 16 - b[0]),
    }.get(state.get("facing", "north"), tuple)
    return tuple(tuple(turn(b)) for b in boxes)


def boxes_of(name: str, props: dict[str, str]) -> tuple | None:
    """The boxes one bumps into in a cell of the town's or the rooms' blocks, in sixteenths, as it stands; None for a block
    whose shape is not told in a file (the older ones, and whole blocks)."""
    return None if _shape(name) is None else _boxes(name, tuple(sorted(props.items())))


def collides(name: str, props: dict[str, str]) -> bool:
    """Whether there is anything in the cell to bump into, or to stand on: not under a big sign, or in an open shutter."""
    if name in NON_COLLIDING_PASSABLE:
        return False
    boxes = boxes_of(name, props)
    return boxes is None or bool(boxes)


def bulkhead_door_errors(get, x: int, y: int, z: int) -> list[str]:
    """What the door three high that the cell at (x, y, z) is of lacks to be whole. ``get``: a cell's name and properties."""
    name, props = get(x, y, z)[:2]
    key, cols = BULKHEAD_DOORS[name]
    rows, facing = ("bottom", "middle", "top"), props.get("facing", "north")
    if props.get(key) not in cols or props.get("row") not in rows:
        return [f"{name}@{(x, y, z)} is no cell of a door: {props}"]
    dx, _, dz = DIR_VEC[CW[facing]]
    col, row = cols.index(props[key]), rows.index(props["row"])
    errors = []
    for r, rname in enumerate(rows):
        for c, cname in enumerate(cols):
            at = (x + dx * (c - col), y + r - row, z + dz * (c - col))
            pn, pp = get(*at)[:2]
            if (pn != name or pp.get("facing") != facing or pp.get(key) != cname or pp.get("row") != rname
                    or pp.get("open", "false") != props.get("open", "false")):
                errors.append(f"{name}@{(x, y, z)} f={facing} has no {cname} {rname} at {at}: got {pn} {pp}")
    return errors


def walks_through(get, x: int, y: int, z: int) -> bool:
    """Whether a player gets through the cell at (x, y, z), opening what opens by hand (StructureTestHelper.isPassable).
    ``get``: a cell's name and properties."""
    name, props = get(x, y, z)[:2]
    if not collides(name, props):
        return True
    if name in CLOTH_WALLS or name == "apoc_facility:barrier_gate_pole":
        return props.get("open") == "true"
    if name in BULKHEAD_DOORS:
        return not bulkhead_door_errors(get, x, y, z)
    return name in HAND_PASSABLE_DOORS


def is_sturdy_face(name: str, props: dict[str, str], side_towards_target: str) -> bool:
    """Whether the face of ``name`` pointing toward ``side_towards_target`` is a full sturdy square."""
    if name in FULL_CUBE_BLOCKS:
        return True
    boxes = boxes_of(name, props)
    if boxes is not None:
        axis, low = {"west": (0, True), "east": (0, False), "north": (2, True), "south": (2, False)}[side_towards_target]
        return any(b[axis if low else axis + 3] == (0 if low else 16)
                   and all(b[i] <= 0 and b[i + 3] >= 16 for i in range(3) if i != axis) for b in boxes)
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


@lru_cache(maxsize=None)
def _states(name: str) -> dict[str, set[str]] | None:
    """The properties a block of ours is drawn by, with their values; None if there is no such block. One that is registered
    but not drawn yet has none that are known."""
    path = ASSETS / "blockstates" / f"{name.split(':', 1)[1]}.json"
    if not path.exists():
        return {} if name in WILD_BLOCKS else None
    doc, known = json.loads(path.read_text(encoding="utf-8")), {}

    def add(when: dict) -> None:
        for key, value in when.items():
            if key in ("AND", "OR"):
                for one in value:
                    add(one)
            else:
                known.setdefault(key, set()).update(str(value).split("|"))
    for key in doc.get("variants", {}):
        add(dict(pair.split("=") for pair in key.split(",") if pair))
    # A multipart file may leave out values that show nothing, so it tells only which properties there are.
    for part in doc.get("multipart", []):
        add(part.get("when", {}))
    return {k: (v if "variants" in doc else set()) for k, v in known.items()}


# Stairs that are the slope of a roof: nobody has to get up them.
ROOFS = ("roof_", "thatch_", "town_corrugated_")


def audit_blockstates(cells: dict, in_bounds_fn) -> None:
    """Assert zero orientation, pairing, wall-mounting, railing, or stair-walkability errors across all cells."""
    def nb_cell(px: int, py: int, pz: int) -> tuple[str, dict[str, str]]:
        if not in_bounds_fn(px, py, pz):
            return ("minecraft:structure_void", {})
        c = cells.get((px, py, pz))
        return (c[0], c[1]) if c is not None else ("minecraft:structure_void", {})

    def blocked(px: int, py: int, pz: int) -> bool:
        # Not by water: in a flooded hold one swims up the stairs.
        there = nb_cell(px, py, pz)
        return there[0] != "minecraft:water" and collides(*there)

    errors: list[str] = []

    for pos, (name, props, _nbt) in sorted(cells.items()):
        x, y, z = pos
        f = props.get("facing", "north")

        # 0. A block there is, in states it has
        if name.startswith("apoc_facility:"):
            known = _states(name)
            if known is None:
                errors.append(f"There is no block {name} (at {pos})")
                continue
            for key, value in props.items():
                if known.get(key) and value not in known[key]:
                    errors.append(f"{name}@{pos} has no {key}={value}, only {sorted(known[key])}")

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

        # 1b. Things of several cells
        elif name in BIG_SPECS:
            part = int(props.get("part", "0"))
            (cx, cy, cz) = big_cell(name, 0, 0, 0, f, part)
            origin = (x - cx, y - cy, z - cz)
            missing = [] if part in big_cells(name) else [f"{part}, it has none of that number"]
            for n in big_cells(name):
                at = big_cell(name, *origin, f, n)
                cn, cp = nb_cell(*at)
                if cn != name or cp.get("facing") != f or cp.get("part") != str(n):
                    missing.append(f"{n} at {at} (got {cn} {cp})")
            if missing:
                errors.append(f"{name}@{pos} f={f} part={part} is not whole: no cell {missing[0]}" + (f" and {len(missing) - 1} more" if missing[1:] else ""))

        # 1c. Bunks and stretchers: two in line, facing the same way
        elif name in LONG_BEDS:
            fdx, _, fdz = DIR_VEC[f]
            row = [k for k in (-2, -1, 1, 2) if nb_cell(x + k * fdx, y, z + k * fdz)[0] == name and nb_cell(x + k * fdx, y, z + k * fdz)[1].get("facing") == f]
            if len([k for k in row if abs(k) == 1]) != 1 or (-2 in row and -1 in row) or (1 in row and 2 in row):
                errors.append(f"{name}@{pos} f={f} is not one of two in line")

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
        elif name == "apoc_facility:bio_specimen_tank" or name in TALL_MACHINES or name in TALL_LAMPS:
            lower = props.get("half", "lower") == "lower"
            on, op = nb_cell(x, y + 1 if lower else y - 1, z)
            if (on != name or op.get("half", "lower") != ("upper" if lower else "lower") or op.get("facing", "north") != f
                    or op.get("state", "on") != props.get("state", "on")):
                errors.append(f"{name}@{pos} half={props.get('half', 'lower')} facing={f} has no matching other half (got {on} {op})")
            if name in TALL_MACHINES and not lower and _nbt:
                errors.append(f"{name}@{pos} has its marks on the upper half")

        # 4. Doors & double-door hinge symmetry (1x2) + multi-block bulkhead doors (2x3, 3x3)
        elif name in BULKHEAD_DOORS:
            errors.extend(bulkhead_door_errors(nb_cell, x, y, z)[:1])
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
        elif name.endswith("_stairs") and props.get("half", "bottom") == "bottom" and not any(roof in name for roof in ROOFS):
            dx, _, dz = DIR_VEC[f]
            if blocked(x, y + 1, z) or blocked(x, y + 2, z):
                errors.append(f"Stair@{pos} f={f} lacks 2-block headroom")
            en, _ = nb_cell(x - dx, y, z - dz)
            en_up, _ = nb_cell(x - dx, y + 1, z - dz)
            en_dn, _ = nb_cell(x - dx, y - 1, z - dz)
            if props.get("shape", "straight") == "straight":
                if blocked(x - dx, y, z - dz) or blocked(x - dx, y + 1, z - dz):
                    errors.append(f"Stair@{pos} f={f} entry blocked by {en}/{en_up} at {(x-dx, y, z-dz)}")
                if not blocked(x - dx, y - 1, z - dz) and not (y == 1 and en_dn == "minecraft:structure_void"):
                    errors.append(f"Stair@{pos} f={f} entry lacks floor support at {(x-dx, y-1, z-dz)} (got {en_dn})")
            nxt_up_n, _ = nb_cell(x + dx, y + 1, z + dz)
            nxt_same_n, _ = nb_cell(x + dx, y, z + dz)
            if nxt_up_n.endswith("_stairs"):
                if blocked(x, y + 3, z) or blocked(x + dx, y + 2, z + dz) or blocked(x + dx, y + 3, z + dz):
                    errors.append(f"Stair@{pos} f={f} lacks climbing headroom into {(x+dx, y+1, z+dz)}")
            elif blocked(x + dx, y, z + dz) and not nxt_same_n.endswith("_stairs"):
                if blocked(x + dx, y + 1, z + dz) or blocked(x + dx, y + 2, z + dz):
                    errors.append(f"Stair@{pos} f={f} top landing blocked at {(x+dx, y+1, z+dz)}..{(x+dx, y+2, z+dz)}")
            else:
                errors.append(f"Stair@{pos} f={f} leads into air/void at {(x+dx, y, z+dz)} (fwd y+1={nxt_up_n}, y={nxt_same_n})")

        # 6. Wall-mounted props
        if name in WALL_MOUNTED_BLOCKS:
            bdx, _, bdz = DIR_VEC[OPP[f]]
            fdx, _, fdz = DIR_VEC[f]
            bn, _ = nb_cell(x + bdx, y, z + bdz)
            fn, fp = nb_cell(x + fdx, y, z + fdz)
            # A ladder is one thing: it is held where something is behind it, a few blocks above or below too (a tower's frame).
            held = name == "apoc_facility:caged_ladder" and any(
                all(nb_cell(x, y + way * k, z)[0] == name for k in range(1, far + 1)) and nb_cell(x + bdx, y + way * far, z + bdz)[0] not in AIR_LIKE
                for way in (-1, 1) for far in (1, 2, 3))
            if bn in AIR_LIKE and not held:
                errors.append(f"Wall prop {name}@{pos} f={f} floating: back {(x+bdx, y, z+bdz)} is {bn}")
            if name == "apoc_facility:hazmat_rack":
                if nb_cell(x, y + 1, z)[0] not in AIR_LIKE:
                    errors.append(f"Hazmat rack@{pos} upper half blocked at {(x, y+1, z)}")
                if nb_cell(x + bdx, y + 1, z + bdz)[0] in AIR_LIKE:
                    errors.append(f"Hazmat rack@{pos} f={f} upper back floating at {(x+bdx, y+1, z+bdz)}")
            if is_sturdy_face(fn, fp, OPP[f]) or fn.endswith("_stairs"):
                errors.append(f"Wall prop {name}@{pos} f={f} front blocked by {fn} at {(x+fdx, y, z+fdz)}")

        # 6b. What hangs, what is drawn higher than its block, what stands on the floor
        above, below = nb_cell(x, y + 1, z)[0], nb_cell(x, y - 1, z)[0]
        if name in HANGING_BLOCKS and above in AIR_LIKE:
            errors.append(f"{name}@{pos} hangs from nothing")
        if name in ("apoc_facility:noren", "apoc_facility:cargo_net") and above in AIR_LIKE and nb_cell(x + DIR_VEC[OPP[f]][0], y, z + DIR_VEC[OPP[f]][2])[0] in AIR_LIKE:
            errors.append(f"{name}@{pos} f={f} hangs from nothing over or behind it")
        if name in TALL_DRAWN and above in FULL_CUBE_BLOCKS:
            errors.append(f"{name}@{pos} is drawn higher than its block, into {above}")
        if name == "apoc_facility:decon_shower_frame" and (below in AIR_LIKE or below == name or above not in AIR_LIKE):
            errors.append(f"{name}@{pos} stands on {below} with {above} over it: it is two blocks high and stands on the floor")
        if name == "apoc_facility:barrier_gate_pole":
            dx, _, dz = DIR_VEC[CCW[f]]
            k = 1
            while nb_cell(x + k * dx, y, z + k * dz) == (name, props):
                k += 1
            gn, gp = nb_cell(x + k * dx, y, z + k * dz)
            if gn != "apoc_facility:barrier_gate" or gp.get("facing") != f or gp.get("open") != props.get("open") or k > 4:
                errors.append(f"{name}@{pos} f={f} has no gate facing the same way within 4 on its left (got {gn} {gp} at {k})")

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
    if tag_type == 5:
        return struct.pack(">f", float(val))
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
    "apoc_facility:ship_stores",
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


def _free(b, name: str, cells: list[tuple[int, int, int]]) -> None:
    """Asks that nothing stands in the ``cells`` that ``name`` is to have: a box there would be lost without a word."""
    taken = [f"{b.get(*at)[0]} at {at}" for at in cells if collides(*b.get(*at)[:2]) and b.get(*at)[0] != "minecraft:water"]
    assert not taken, f"{name} at {cells[0]} runs into {', '.join(taken[:4])}"


def big(b, name: str, x: int, y: int, z: int, facing: str, loot: dict | None = None, over: bool = False, **props) -> None:
    """Every cell of a thing of ``BIG_SPECS`` (``name`` with or without ``apoc_facility:``), front to ``facing``.

    (x, y, z) is the lower front left cell of its box, left as one looks the way it faces: the rest goes to the right of that
    (north: +x, east: +z, south: -x, west: -z), up, and back. A hollow thing (``big_cells``) leaves the cells it has not as they
    are, perhaps that one too. ``loot``: its marks (loot_marks), put on the cell that is searched. What stands in water is told
    so. It asks for free room; ``over`` lets it take the place of what is there.
    """
    name = name if ":" in name else f"apoc_facility:{name}"
    assert loot is None or name in BIG_MAIN, f"{name} is not searched: no loot marks on it"
    parts = big_cells(name)
    cells = [big_cell(name, x, y, z, facing, part) for part in parts]
    if not over:
        _free(b, name, cells)
    for part, at in zip(parts, cells):
        state = {"facing": facing, "part": str(part), **props}
        if name not in VEHICLE_SPECS and b.get(*at)[0] == "minecraft:water":
            state["waterlogged"] = "true"
        b.set(*at, name, state, loot if part == BIG_MAIN.get(name) else None)


def tall_machine(b, name: str, x: int, y: int, z: int, facing: str, loot: dict | None = None, state: str = "on") -> None:
    """A display_cooler or vending_machine, two blocks up from (x, y, z), with its loot marks on the lower half."""
    name = name if ":" in name else f"apoc_facility:{name}"
    assert name in TALL_MACHINES, f"{name} is none of {sorted(TALL_MACHINES)}"
    _free(b, name, [(x, y, z), (x, y + 1, z)])
    b.set(x, y, z, name, {"facing": facing, "half": "lower", "state": state}, loot)
    b.set(x, y + 1, z, name, {"facing": facing, "half": "upper", "state": state})


def long_bed(b, name: str, x: int, y: int, z: int, facing: str, high: int = 1) -> None:
    """A bunk_bed_frame or field_stretcher of two blocks: its pillow at (x, y, z), its foot behind that, away from ``facing``.
    ``high``: 2 for a bunk with two beds."""
    name = name if ":" in name else f"apoc_facility:{name}"
    assert name in LONG_BEDS, f"{name} is none of {sorted(LONG_BEDS)}"
    dx, _, dz = DIR_VEC[OPP[facing]]
    cells = [(x + k * dx, y + up, z + k * dz) for up in range(high) for k in (0, 1)]
    _free(b, name, cells)
    for at in cells:
        b.set(*at, name, {"facing": facing})


def light_mast(b, x: int, y: int, z: int, poles: int, facing: str) -> None:
    """A light mast from (x, y, z) up: its poles, the lowest on a footing with its cabinet to ``facing``, and its head."""
    for k in range(poles):
        b.set(x, y + k, z, "apoc_facility:mast_pole", {"facing": facing, "foot": "true" if k == 0 else "false"})
    b.set(x, y + poles, z, "apoc_facility:mast_head", {"facing": facing, "state": "on"})


class StructureBuilder:
    """Grid builder for MC 1.21.1 sparse StructureTemplate files with security, walkability, and clearance audits."""
    LARGEST = 48    # what a structure block saves; a template that the game only reads may be larger (Wild)

    def __init__(self, sx: int, sy: int, sz: int):
        assert all(1 <= side <= self.LARGEST for side in (sx, sy, sz)), f"Size exceeds {self.LARGEST}^3: {(sx, sy, sz)}"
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
        return walks_through(self.get, x, y, z)

    def _has_support(self, x: int, y: int, z: int) -> bool:
        if not (0 <= x < self.sx and 0 <= z < self.sz) or y - 1 < 0:
            return False
        name, props, _ = self.cells[(x, y - 1, z)]
        # Native terrain at Y=0 left as structure_void supports standing at Y=1
        if y == 1 and name == "minecraft:structure_void":
            return True
        return collides(name, props)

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
        namespaces: tuple[str, ...] = ("minecraft", "apoc_facility"),
    ) -> None:
        self.auto_connect_blocks()
        audit_blockstates(self.cells, lambda px, py, pz: 0 <= px < self.sx and 0 <= py < self.sy and 0 <= pz < self.sz)

        # 1. Namespace & forbidden blocks check
        for pos, (name, props, _nbt) in self.cells.items():
            ns = name.split(":", 1)[0]
            assert ns in namespaces, f"Disallowed mod block at {pos}: {name}"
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

    def save(self, place: str, variant: str | int, module: str = "facility", namespace: str | None = None) -> Path:
        """Writes the template ``<namespace>:<place>/<variant>`` where ``module`` keeps it (structure_file)."""
        path = structure_file(place, variant, module, namespace)
        self.write_nbt(path)
        return path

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
        if Path(out_path).exists() and gzip.decompress(Path(out_path).read_bytes()) == raw:
            return print(f"{out_path} is as it was")        # another Python packs the same otherwise
        with gzip.GzipFile(filename=out_path, mode="wb", mtime=0) as f:
            f.write(raw)
        print(f"Wrote {out_path} ({self.sx}x{self.sy}x{self.sz}, {len(blocks)} blocks, {len(palette)} palette states)")
