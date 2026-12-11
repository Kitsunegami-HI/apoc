"""Generates Structure #4: Small Camp (woodland + desert variants).

Design:
- Semi-open military field bivouac with sandbag entry arcs, Czech hedgehogs, razor wire corners, and light partial
  wire-mesh perimeter screening (distinct from bare Watch Outpost and full fortress Strongpoint).
- Three biome-matched field tents: Command & Comms tent, Field Medical tent, and Barracks Sleeping tent.
- Central open mess hearth + camo-covered field generator alcove (posts anchored continuously into canopy Y=4).
- Separate 6-sided 2-layer indestructible satellite storeroom locked by military_storage key + exit button (NO keycards).
- Zero fixed weapons; exactly 4 searchable containers.
Dimensions: 27 x 10 x 25 (X=0..26, Y=0..9, Z=0..24). Flush ground at Y=0.
"""
from __future__ import annotations

from pathlib import Path
from nbt_writer import StructureBuilder, THEMES

ROOT = Path(__file__).resolve().parents[2]
OUT_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/small_camp"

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


def build_variant(theme_name: str) -> StructureBuilder:
    t = THEMES[theme_name]
    b = StructureBuilder(27, 10, 25)

    # --- 1. Organic ground blending (Y=0) & sparse structure_void perimeter --------------------------------------------
    # North tapering foot-track (X=11..14, Z=0..4)
    b.set(12, 0, 0, t["path_edge"])
    b.set(13, 0, 0, t["gravel"])
    b.set(11, 0, 1, t["path_edge"])
    b.set(12, 0, 1, t["path_main"])
    b.set(13, 0, 1, t["path_main"])
    b.set(11, 0, 2, t["gravel"])
    b.set(12, 0, 2, t["path_main"])
    b.set(13, 0, 2, t["path_main"])
    b.set(14, 0, 2, t["path_edge"])
    b.fill(11, 0, 3, 14, 0, 4, t["path_main"])
    b.set(10, 0, 3, t["path_edge"])
    b.clear_air(10, 1, 0, 15, 5, 4)

    # Chamfered octagonal camp clearing (X=2..24, Z=4..22); corners remain natural structure_void
    for z in range(4, 23):
        for x in range(2, 25):
            ax = abs(x - 13.0) / 11.5
            az = abs(z - 13.0) / 9.5
            if ax <= 1.0 and az <= 1.0 and (ax + az) <= 1.78:
                if (x + z) % 7 == 0:
                    tile = t["gravel"]
                elif ax > 0.80 or az > 0.80:
                    tile = t["path_edge"]
                else:
                    tile = t["path_main"]
                b.set(x, 0, z, tile)
                b.clear_air(x, 1, z, x, 9, z)

    # Tactile tent floors & utility/vault pads at Y=0
    b.fill(4, 0, 7, 7, 0, 10, t["planks"])
    b.fill(18, 0, 7, 21, 0, 10, t["planks"])
    b.fill(4, 0, 15, 7, 0, 18, t["planks"])
    b.fill(10, 0, 17, 14, 0, 20, t["wall_accent"])
    b.fill(16, 0, 14, 16, 0, 20, t["path_edge"])

    # --- 2. Semi-open field camp perimeter (sandbags, hedgehogs, light partial mesh screening) -------------------------
    for sx in (6, 7, 8, 9):
        b.set(sx, 1, 4, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(10, 1, 4, "apoc_facility:sandbag", {"facing": "north", "layers": "1", "damaged": "false"})
    for sx in (16, 17, 18, 19):
        b.set(sx, 1, 4, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.fill(15, 1, 5, 15, 2, 5, t["wall_trim"])
    b.set(15, 2, 4, "apoc_facility:military_sign", {"facing": "north", "symbol": "restricted"})
    b.set(5, 1, 4, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(20, 1, 4, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(3, 1, 5, "apoc_facility:razor_wire", {"facing": "north"})
    b.set(22, 1, 5, "apoc_facility:razor_wire", {"facing": "north"})

    # Continuous partial wire-mesh screening around SW utility edge and East camp margin (cleanly pier-anchored)
    for px, pz in ((2, 14), (2, 21), (9, 21), (15, 21)):
        b.fill(px, 1, pz, px, 2, pz, t["wall_accent"])
    for z in range(15, 21):
        b.fill(2, 1, z, 2, 2, z, "apoc_facility:wire_mesh_fence")
    for x in range(3, 15):
        if x != 9:
            b.fill(x, 1, 21, x, 2, 21, "apoc_facility:wire_mesh_fence")

    for px, pz in ((24, 6), (24, 13), (24, 20)):
        b.fill(px, 1, pz, px, 2, pz, t["wall_accent"])
    for z in range(7, 20):
        if z != 13:
            b.fill(24, 1, z, 24, 2, z, "apoc_facility:wire_mesh_fence")

    # --- 3. Three Biome-Matched Field Tents ---------------------------------------------------------------------------
    # Tent #1: NW Command & Comms Tent (X=3..8, Z=6..11, East entry open at Z=8..9)
    b.fill(3, 3, 6, 8, 3, 11, t["tent_roof"], {"facing": "east"})
    for z in range(7, 11):
        b.fill(3, 1, z, 3, 2, z, t["tent_wall"], {"facing": "west", "open": "false"})
        b.fill(8, 1, z, 8, 2, z, t["tent_wall"], {"facing": "east", "open": "true" if z in (8, 9) else "false"})
    for x in range(4, 8):
        b.fill(x, 1, 6, x, 2, 6, t["tent_wall"], {"facing": "north", "open": "false"})
        b.fill(x, 1, 11, x, 2, 11, t["tent_wall"], {"facing": "south", "open": "false"})

    b.set(4, 1, 7, "apoc_facility:radio_station", {"facing": "east", "state": "on"})
    b.set(4, 1, 8, "apoc_facility:rugged_terminal", {"facing": "east", "state": "on"})
    b.set(7, 1, 7, "apoc_facility:transit_case", {"facing": "south"})
    b.set(4, 1, 10, "apoc_facility:tactical_map_table", {"facing": "north"})
    b.set(5, 1, 10, "apoc_facility:folding_table", {"facing": "north"})
    b.set(6, 1, 10, "apoc_facility:folding_chair", {"facing": "west"})
    b.set(5, 1, 9, "apoc_facility:folding_chair", {"facing": "south"})

    # Tent #2: NE Field Medical Tent (X=17..22, Z=6..11, West entry open at Z=8..9)
    b.fill(17, 3, 6, 22, 3, 11, t["tent_roof"], {"facing": "west"})
    for z in range(7, 11):
        b.fill(22, 1, z, 22, 2, z, t["tent_wall"], {"facing": "east", "open": "false"})
        b.fill(17, 1, z, 17, 2, z, t["tent_wall"], {"facing": "west", "open": "true" if z in (8, 9) else "false"})
    for x in range(18, 22):
        b.fill(x, 1, 6, x, 2, 6, t["tent_wall"], {"facing": "north", "open": "false"})
        b.fill(x, 1, 11, x, 2, 11, t["tent_wall"], {"facing": "south", "open": "false"})

    b.set(21, 1, 7, "apoc_facility:military_hospital_bed_head", {"facing": "east"})
    b.set(20, 1, 7, "apoc_facility:military_hospital_bed_foot", {"facing": "east"})
    b.set(21, 1, 8, "apoc_facility:iv_stand", {"facing": "west"})
    b.set(19, 1, 7, "apoc_facility:first_aid_kit", {"facing": "south"})
    b.set(18, 1, 7, "apoc_facility:medicine_cabinet", {"facing": "south"})
    b.set(21, 1, 10, "apoc_facility:field_stretcher", {"facing": "north"})
    b.set(20, 1, 10, "apoc_facility:medical_screen", {"facing": "north"})
    b.set(18, 1, 10, "apoc_facility:folding_chair", {"facing": "north"})

    # Tent #3: SW Barracks Sleeping Tent (X=3..8, Z=14..19, East entry open at Z=16..17)
    b.fill(3, 3, 14, 8, 3, 19, t["tent_roof"], {"facing": "east"})
    for z in range(15, 19):
        b.fill(3, 1, z, 3, 2, z, t["tent_wall"], {"facing": "west", "open": "false"})
        b.fill(8, 1, z, 8, 2, z, t["tent_wall"], {"facing": "east", "open": "true" if z in (16, 17) else "false"})
    for x in range(4, 8):
        b.fill(x, 1, 14, x, 2, 14, t["tent_wall"], {"facing": "north", "open": "false"})
        b.fill(x, 1, 19, x, 2, 19, t["tent_wall"], {"facing": "south", "open": "false"})

    b.set(4, 1, 15, "apoc_facility:bunk_bed_frame", {"facing": "east"})
    b.set(5, 1, 15, "apoc_facility:steel_footlocker", {"facing": "south"})
    b.set(6, 1, 15, "apoc_facility:tall_locker_bottom", {"facing": "south"})
    b.set(6, 2, 15, "apoc_facility:tall_locker_top", {"facing": "south"})
    b.set(4, 1, 17, "apoc_facility:sleeping_bag", {"facing": "east"})
    b.set(4, 1, 18, "apoc_facility:sleeping_bag", {"facing": "east"})
    b.set(6, 1, 18, "apoc_facility:water_jerrycan", {"facing": "north"})
    b.set(7, 1, 18, "apoc_facility:folding_chair", {"facing": "north"})

    # --- 4. Central Open Mess & Covered Generator Alcove --------------------------------------------------------------
    b.set(13, 1, 8, "apoc_facility:field_stove", {"facing": "south", "state": "on"})
    b.set(14, 1, 8, "apoc_facility:water_dispenser_military", {"facing": "south"})
    b.set(11, 1, 10, "apoc_facility:mess_table", {"facing": "north"})
    b.set(12, 1, 10, "apoc_facility:mess_table", {"facing": "north"})
    b.set(11, 1, 11, "apoc_facility:mess_bench", {"facing": "north"})
    b.set(12, 1, 11, "apoc_facility:mess_bench", {"facing": "north"})
    b.set(13, 1, 10, "apoc_facility:ration_box", {"facing": "west"})                # searchable #3
    b.set(10, 1, 6, "apoc_facility:floodlight", {"facing": "south", "state": "on"})
    b.set(14, 1, 15, "apoc_facility:floodlight", {"facing": "north", "state": "on"})

    # Covered camo generator/fuel alcove (X=10..14, Z=17..20), continuous posts Y=1..4 into Y=4 canopy
    b.fill(10, 4, 17, 14, 4, 20, t["camo"], {"facing": "north"})
    for px, pz in ((10, 17), (14, 17), (10, 20), (14, 20)):
        b.fill(px, 1, pz, px, 4, pz, "minecraft:iron_bars")
    b.set(11, 1, 19, "apoc_facility:field_generator", {"facing": "north", "state": "off"})
    b.set(12, 1, 19, "apoc_facility:fuel_jerrycan", {"facing": "north"})
    b.set(13, 1, 19, "apoc_facility:oil_drum", {"facing": "north"})
    b.set(13, 1, 18, "apoc_facility:ammo_crate", {"facing": "north"})
    b.set(11, 1, 18, "apoc_facility:supply_pallet", {"facing": "east"})

    # --- 5. Locked Satellite Storeroom Vault (X=17..23, Y=0..6, Z=14..20, Key-Only, NO keycards) ----------------------
    b.build_locked_vault(17, 0, 14, 23, 6, 20)

    # Doorway on West wall Z=17 (step at X=16, door at X=18)
    b.set(16, 1, 17, t["wall_accent"])
    b.clear_air(17, 2, 17, 18, 3, 17)
    b.set(18, 2, 16, "apoc_facility:reinforced_door_frame")
    b.set(18, 3, 16, "apoc_facility:reinforced_door_frame")
    b.set(18, 2, 18, "apoc_facility:reinforced_door_frame")
    b.set(18, 3, 18, "apoc_facility:reinforced_door_frame")
    b.set(18, 4, 17, "apoc_facility:reinforced_door_frame")
    b.place_door(18, 2, 17, "apoc_facility:armory_grate_door", "west", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    b.set(19, 3, 16, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})

    # Exterior notice board on solid West vault wall + hermetic 2-layer North viewport & vent seal
    b.set(16, 2, 15, "apoc_facility:military_bulletin_board", {"facing": "west"})
    b.set(20, 3, 14, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(20, 3, 15, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(21, 4, 14, "apoc_facility:reinforced_vent_seal", {"facing": "north"})
    b.set(21, 4, 15, "apoc_facility:reinforced_armor_lining")

    # Vault interior (X=19..21, Y=2..4, Z=16..18)
    b.set(21, 2, 16, "apoc_facility:equipment_crate", {"facing": "west"})
    b.set(19, 2, 16, "apoc_facility:ammo_crate", {"facing": "south"})
    b.set(20, 2, 16, "apoc_facility:transit_case", {"facing": "south"})
    b.set(21, 2, 18, "apoc_facility:weapon_rack", {"facing": "west", "display": "rifle"})
    b.set(19, 2, 18, "apoc_facility:fire_extinguisher", {"facing": "east"})
    b.set(20, 4, 17, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(22, 7, 19, "apoc_facility:comms_antenna", {"facing": "north"})

    # --- 6. Structural, Walkability, Container & Keycard Audits -------------------------------------------------------
    b.audit(
        locked_seeds=[(20, 2, 17)],
        entrance_seed=(12, 1, 1),
        unlocked_targets=[
            (6, 1, 8),     # Command & Comms tent interior
            (19, 1, 8),    # Field Medical tent interior
            (6, 1, 16),    # Barracks Sleeping tent interior
            (13, 1, 11),   # Central mess courtyard
            (12, 1, 18),   # Generator alcove
            (16, 2, 17),   # Step before locked satellite storeroom door
        ],
        allow_weapons=False,
    )

    container_count = sum(1 for (name, _p, _n) in b.cells.values() if name in SEARCHABLE_CONTAINERS)
    assert container_count == 10, f"Expected 10 searchable containers in small_camp, found {container_count}"
    reader_count = sum(1 for (name, _p, _n) in b.cells.values() if name == "apoc_facility:keycard_reader")
    assert reader_count == 0, f"Unexpected keycard_reader in small_camp: {reader_count}"
    return b


def main() -> None:
    for variant in ("woodland", "desert"):
        builder = build_variant(variant)
        builder.write_nbt(OUT_DIR / f"{variant}.nbt")
    print("Small camp woodland & desert variants audited and written.")


if __name__ == "__main__":
    main()
