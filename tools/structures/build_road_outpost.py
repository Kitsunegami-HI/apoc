"""Generates Structure #2: Road Outpost (woodland + desert variants).

Design:
- East-West checkpoint road (Z=2..6, Y=0 flush with ground) with tapering gravel/mud/sand wheel ruts fading naturally
  into native terrain on both ends using sparse structure_void.
- Guard duty room + rooftop HMG nest under biome-matched camo canopy, and 6-sided locked supply vault + roof searchlight.
Dimensions: 31 x 13 x 19 (X=0..30, Y=0..12, Z=0..18).
"""
from __future__ import annotations

from pathlib import Path
from nbt_writer import StructureBuilder, THEMES, long_bed
from room_kit import EMPTY, RACK, SHELF, Rooms, assert_all_in_reach

ROOT = Path(__file__).resolve().parents[2]
OUT_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/road_outpost"


def build_variant(theme_name: str) -> StructureBuilder:
    t = THEMES[theme_name]
    b = StructureBuilder(31, 13, 19)

    # --- 1. Clear air & build naturally tapering East-West road (Y=0 flush with ground) -------------------------------
    b.clear_air(0, 1, 1, 30, 5, 7)

    # Solid checkpoint asphalt core (X=7..23, Z=2..6)
    b.fill(7, 0, 2, 23, 0, 6, "apoc_facility:asphalt_road")
    b.fill(8, 0, 4, 22, 0, 4, "apoc_facility:road_line_dashed", {"facing": "east"})

    # West taper (X=6 -> X=0) & East taper (X=24 -> X=30): asphalt -> gravel/mud fracture -> staggered wheel ruts
    b.set(6, 0, 2, t["gravel"])
    b.fill(6, 0, 3, 6, 0, 5, "apoc_facility:asphalt_road")
    b.set(6, 0, 6, t["path_edge"])
    b.set(24, 0, 2, t["path_edge"])
    b.fill(24, 0, 3, 24, 0, 5, "apoc_facility:asphalt_road")
    b.set(24, 0, 6, t["gravel"])

    b.set(5, 0, 3, t["gravel"])
    b.set(5, 0, 4, "apoc_facility:asphalt_road")
    b.set(5, 0, 5, t["path_main"])
    b.set(5, 0, 6, t["path_edge"])
    b.set(25, 0, 2, t["path_edge"])
    b.set(25, 0, 3, t["path_main"])
    b.set(25, 0, 4, "apoc_facility:asphalt_road")
    b.set(25, 0, 5, t["gravel"])

    b.set(4, 0, 3, t["path_main"])
    b.set(4, 0, 4, t["gravel"])
    b.set(4, 0, 5, t["path_main"])
    b.set(26, 0, 3, t["path_main"])
    b.set(26, 0, 4, t["path_edge"])
    b.set(26, 0, 5, t["gravel"])

    b.set(3, 0, 3, t["path_edge"])
    b.set(3, 0, 5, t["path_main"])
    b.set(2, 0, 3, t["gravel"])
    b.set(2, 0, 5, t["path_edge"])
    b.set(1, 0, 3, t["path_edge"])

    b.set(27, 0, 3, t["gravel"])
    b.set(27, 0, 5, t["path_main"])
    b.set(28, 0, 3, t["path_edge"])
    b.set(28, 0, 5, t["gravel"])
    b.set(29, 0, 5, t["path_edge"])

    # Building apron & irregular outer clearing (X=6..26, Z=7..17, margins remain structure_void)
    b.fill(7, 0, 7, 24, 0, 16, "apoc_facility:weathered_concrete")
    b.set(7, 0, 17, t["path_edge"])
    b.set(6, 0, 16, t["path_edge"])
    b.set(6, 0, 17, t["path_edge"])
    for z in range(8, 16):
        b.set(6, 0, z, t["path_edge"])
        b.set(25, 0, z, t["gravel"] if z % 2 == 0 else t["path_edge"])
    for x in range(8, 26):
        b.set(x, 0, 17, t["path_edge"] if x % 2 == 0 else t["gravel"])
    b.clear_air(6, 1, 7, 26, 12, 17)

    # --- 2. Checkpoint road barriers & perimeter fortifications -------------------------------------------------------
    for x in (9, 10):
        b.set(x, 1, 2, "apoc_facility:jersey_barrier", {"facing": "north"})
    for x in (20, 21):
        b.set(x, 1, 6, "apoc_facility:jersey_barrier", {"facing": "south"})
    b.set(8, 1, 2, "apoc_facility:warning_post", {"facing": "north"})
    b.set(22, 1, 6, "apoc_facility:warning_post", {"facing": "south"})
    b.set(7, 1, 3, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(26, 1, 5, "apoc_facility:czech_hedgehog", {"facing": "north"})
    b.set(11, 1, 6, "apoc_facility:traffic_barrier", {"facing": "north"})
    b.set(26, 1, 3, "apoc_facility:traffic_barrier", {"facing": "east"})

    # Mount warning signs directly on solid 2-tall walls (no floating sign stubs)
    b.set(9, 3, 7, "apoc_facility:military_sign", {"facing": "north", "symbol": "restricted"})
    b.set(21, 3, 7, "apoc_facility:military_sign", {"facing": "north", "symbol": "hazard"})

    # Barrier gate (X=15, Z=6 facing west -> pole across Z=5..2, to the right of the way it faces)
    b.set(15, 1, 6, "apoc_facility:barrier_gate", {"facing": "west", "open": "false", "powered": "false"})
    for pz in (5, 4, 3, 2):
        b.set(15, 1, pz, "apoc_facility:barrier_gate_pole", {"facing": "west", "open": "false"})

    b.set(16, 1, 6, "apoc_facility:floodlight", {"facing": "north", "state": "on"})
    b.set(8, 1, 7, "apoc_facility:gabion_barrier", {"facing": "north"})
    b.set(15, 1, 7, "apoc_facility:gabion_barrier", {"facing": "north"})
    for sx in (9, 10, 13, 14):
        b.set(sx, 1, 7, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(13, 1, 6, "apoc_facility:ammo_crate", {"facing": "north"})

    # Continuous 2-tall wire-mesh screen with corner piers along side/rear apron (X=25 & Z=17)
    for px, pz in ((25, 9), (25, 17), (8, 17)):
        b.fill(px, 1, pz, px, 2, pz, t["wall_accent"])
    for z in range(10, 17):
        b.fill(25, 1, z, 25, 2, z, "apoc_facility:wire_mesh_fence")
    for x in range(9, 25):
        b.fill(x, 1, 17, x, 2, 17, "apoc_facility:wire_mesh_fence")
    b.set(25, 1, 8, "apoc_facility:razor_wire", {"facing": "north"})

    # --- 3. Guard Duty Room (X=8..14, Y=1..5, Z=8..16, interior floor at Y=2) ---------------------------------------
    b.fill(8, 1, 8, 14, 5, 16, "apoc_facility:weathered_concrete")
    # Biome-matched exterior corner quoins / accent trim
    for cx, cz in ((8, 8), (8, 16), (14, 8), (14, 16)):
        b.fill(cx, 1, cz, cx, 5, cz, t["wall_accent"])
    b.clear_air(9, 2, 9, 13, 4, 15)

    # 2-wide open North entrance doorway (X=11..12, Y=2..3, Z=8) + step
    b.clear_air(11, 2, 8, 12, 3, 8)
    b.set(11, 1, 7, t["path_edge"])
    b.set(12, 1, 7, t["path_edge"])
    b.set(13, 3, 7, "apoc_facility:security_camera", {"facing": "north", "state": "on"})
    b.set(10, 4, 7, "apoc_facility:exit_sign", {"facing": "north", "state": "on"})

    # Boarded windows
    b.set(10, 3, 16, "apoc_facility:boarded_window", {"facing": "south", "broken": "false"})
    b.set(8, 3, 11, "apoc_facility:boarded_window", {"facing": "west", "broken": "false"})

    # Guard room interior props
    b.set(9, 2, 12, "apoc_facility:folding_table", {"facing": "east"})
    b.set(10, 2, 12, "apoc_facility:folding_chair", {"facing": "west"})
    b.set(9, 2, 14, "apoc_facility:ration_box", {"facing": "east"})
    long_bed(b, "bunk_bed_frame", 11, 2, 15, "south")
    b.set(12, 2, 15, "apoc_facility:sleeping_bag", {"facing": "north"})
    b.set(13, 2, 15, "apoc_facility:steel_footlocker", {"facing": "north"})
    b.set(13, 2, 11, "apoc_facility:tall_locker_bottom", {"facing": "west"})
    b.set(13, 3, 11, "apoc_facility:tall_locker_top", {"facing": "west"})
    b.set(9, 3, 15, "apoc_facility:military_bulletin_board", {"facing": "north"})
    b.set(13, 2, 9, "apoc_facility:fire_extinguisher", {"facing": "west"})
    b.set(13, 3, 14, "apoc_facility:electric_breaker", {"facing": "west", "state": "on"})
    b.set(11, 4, 12, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # Exterior stairs on West side (X=7, Z=16..12) climbing to solid top landing (7, 5, 11) -> step East onto roof (8, 6, 11)
    for idx, z_pos in enumerate((16, 15, 14, 13, 12)):
        sy = 1 + idx
        if sy > 1:
            b.fill(7, 1, z_pos, 7, sy - 1, z_pos, t["wall_accent"])
        b.set(7, sy, z_pos, t["stairs"], {"facing": "north", "half": "bottom", "shape": "straight"})
    b.fill(7, 1, 11, 7, 5, 11, t["wall_accent"])

    # --- 4. Locked Supply Vault (X=15..22, Y=0..6, Z=8..16, 6-sided 2-layer indestructible) --------------------------
    b.build_locked_vault(15, 0, 8, 22, 6, 16)

    b.set(18, 3, 8, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(18, 3, 9, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(20, 4, 8, "apoc_facility:reinforced_vent_seal", {"facing": "north"})
    b.set(20, 4, 9, "apoc_facility:reinforced_armor_lining")

    # Doorway from Guard Room into Vault at Z=12 (door at X=16)
    b.clear_air(14, 2, 12, 15, 3, 12)
    b.set(16, 2, 11, "apoc_facility:reinforced_door_frame")
    b.set(16, 3, 11, "apoc_facility:reinforced_door_frame")
    b.set(16, 2, 13, "apoc_facility:reinforced_door_frame")
    b.set(16, 3, 13, "apoc_facility:reinforced_door_frame")
    b.set(16, 4, 12, "apoc_facility:reinforced_door_frame")
    b.place_door(16, 2, 12, "apoc_facility:armory_grate_door", "west", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    b.set(17, 3, 11, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})

    # Vault interior (3 searchable containers total across structure!)
    b.set(20, 2, 14, "apoc_facility:equipment_crate", {"facing": "west"})       # searchable #2
    b.set(20, 2, 10, "apoc_facility:medicine_cabinet", {"facing": "west"})
    b.set(19, 2, 10, "apoc_facility:first_aid_kit", {"facing": "south"})        # searchable #3
    b.set(18, 2, 14, "apoc_facility:weapon_rack", {"facing": "north", "display": "rifle"})
    b.set(18, 4, 12, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # --- 5. Rooftop Overwatch & Gun Nest (Guard Roof Y=6, Vault Roof Y=7) ---------------------------------------------
    # Guard Roof outer-rim railings (pointing inward; corners filled cleanly) & front sandbag parapet
    b.set(8, 6, 8, t["wall_accent"])
    b.set(8, 6, 16, t["wall_accent"])
    for x in range(9, 15):
        b.set(x, 6, 16, "apoc_facility:catwalk_railing", {"facing": "north"})
    for z in range(9, 16):
        if z != 11:  # stair access gap at Z=11
            b.set(8, 6, z, "apoc_facility:catwalk_railing", {"facing": "east"})
    for x in range(10, 13):
        b.set(x, 6, 8, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})

    b.set(11, 6, 9, "apoc_facility:heavy_machine_gun", {"facing": "north", "broken": "false"})
    b.set(12, 6, 9, "apoc_facility:ammo_shelf", {"facing": "west"})

    # Canopy Y=9 supported by 4 continuous iron_bars posts extending from roof deck Y=6 straight into Y=9!
    b.fill(9, 9, 8, 13, 9, 12, t["camo"], {"facing": "north"})
    for px, pz in ((9, 8), (13, 8), (9, 12), (13, 12)):
        b.fill(px, 6, pz, px, 9, pz, "minecraft:iron_bars")

    # Vault Roof outer-rim railings (leaving West Z=10..12 open for Guard Roof -> Vault Roof transition)
    b.add_roof_railing(15, 7, 8, 22, 16, t["wall_accent"], skip_cells={(15, 10), (15, 11), (15, 12)})
    b.set(16, 7, 8, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(17, 7, 8, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(16, 7, 9, "apoc_facility:recoilless_rifle", {"facing": "north", "broken": "false"})
    b.set(18, 7, 9, "apoc_facility:searchlight", {"facing": "north", "state": "on"})
    b.set(21, 7, 14, "apoc_facility:comms_antenna", {"facing": "north"})

    # --- 6. Side Utility Alcove (X=23..24, Z=10..13) ------------------------------------------------------------------
    b.set(23, 1, 10, "apoc_facility:field_generator", {"facing": "north", "state": "off"})
    b.set(24, 1, 10, "apoc_facility:fuel_jerrycan", {"facing": "north"})
    b.set(23, 1, 12, "apoc_facility:supply_pallet", {"facing": "east"})
    b.set(24, 1, 12, "apoc_facility:oil_drum", {"facing": "north"})
    b.set(23, 1, 13, "apoc_facility:crate_stack", {"facing": "west"})

    # --- 7. The last night: a truck that was stopped at the gate, and the men who stopped it -----------------------------
    # The guard's booth stands across the road, on a pad of its own.
    b.fill(13, 0, 0, 18, 0, 1, "apoc_facility:weathered_concrete")
    r = Rooms(b)
    r.things(1, ("guard_booth south", 16, 1), ("jersey_barrier south", 13, 1), ("jersey_barrier south", 18, 1), ("army_truck west", 17, 5), ("traffic_cone north", 14, 1), ("traffic_cone west", 24, 2),
             ("fuel_jerrycan west", 24, 5), ("body_bag east", 24, 8))
    r.put("checkpoint_sign north", 16, 5, 7)
    for x, z in ((16, 3), (16, 4), (17, 2)):
        r.set("blood_decal", x, 1, z, None)
    # The guards' room: a desk with the radio, a table to eat at, and a bed for whoever was off.
    r.things(2, ("office_desk east + radio_station east state=on", 9, 9), ("office_desk east + rugged_terminal east state=on", 9, 10), ("swivel_chair west", 10, 10), ("folding_chair north", 9, 13),
             ("weapon_rack west display=empty", 13, 10), ("crate_stack east", 9, 11), (SHELF.format("west"), 13, 13), ("scattered_papers east", 10, 11), ("scattered_papers north", 12, 10))
    r.set("blood_decal", 12, 2, 13, None)
    # The store.
    r.things(2, (RACK.format("west") + " x2", 20, 11), (EMPTY.format("west") + " x2", 20, 12), ("crate_stack north", 19, 14), ("crate_stack north", 17, 14), ("scattered_papers north", 19, 12))
    r.done()

    b.audit(
        locked_seeds=[(18, 2, 12)],
        entrance_seed=(11, 1, 2),
        unlocked_targets=[
            (11, 2, 11),  # Guard room interior
            (14, 2, 12),  # Outside locked vault door
            (11, 6, 10),  # Behind rooftop HMG
            (16, 7, 10),  # Behind Vault Roof recoilless rifle
            (18, 7, 11),  # Vault roof by searchlight
            (24, 1, 13),  # Side generator alcove
        ],
        allow_weapons=True,
    )
    assert_all_in_reach(b.cells, b.get, [(11, 1, 2)], b._has_support)
    return b


def main() -> None:
    for variant in ("woodland", "desert"):
        builder = build_variant(variant)
        builder.write_nbt(OUT_DIR / f"{variant}.nbt")
    print("Road outpost woodland & desert variants audited and written.")


if __name__ == "__main__":
    main()
