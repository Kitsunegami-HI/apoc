"""Generates Structure #3: Safehouse (woodland + desert variants).

Design (what has to stay as it is: tools/structures/README.md, "怪、武器、辐射", the paragraph on the safehouse):
- Recognizable to humans from 100+ blocks away AND up close WITHOUT emitting bright exterior light or loud beacon noise
  that would lure infected: high-altitude tethered orange/white rescue balloon, tall fluttering lime/white safe-zone
  flag, unlit safe-green exterior fascia & shield gatehouse, and rooftop 'H' drop/extraction helipad.
- Full destructible perimeter enclosure (wire_mesh_fence + wire_mesh_top + destructible piers + outer gabions).
- Barred compound gate and mesh fence run by the generator: the gate stands open and the fence is dead until it is started
  (gate and fence are in #apoc:breakable); an infected repeller on the vault's roof.
- 1st-floor unlocked hall (floor flush at Y=1) housing apoc_facility:safehouse_generator at (8, 1, 11) with full front &
  lateral clearance and ZERO indestructible obstacles on two breachable entrances (wooden main door + stacked boarded_window).
- Separate 6-sided 2-layer indestructible sanctuary & infirmary vault locked by military_storage key + exit button.
- Zero fixed weapons; 10 searchable containers (5 inside the locked vault).
Dimensions: 23 x 26 x 21 (X=0..22, Y=0..25, Z=0..20). Flush ground at Y=0.
"""
from __future__ import annotations

from pathlib import Path
from nbt_writer import StructureBuilder, THEMES, long_bed

ROOT = Path(__file__).resolve().parents[2]
OUT_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/safehouse"


def build_variant(theme_name: str) -> StructureBuilder:
    t = THEMES[theme_name]
    b = StructureBuilder(23, 26, 21)

    # --- 1. Native ground blending + full courtyard pad ---------------------------------------------------------------
    b.set(7, 0, 0, t["path_edge"])
    b.set(8, 0, 0, t["gravel"])
    b.set(7, 0, 1, t["path_main"])
    b.set(8, 0, 1, t["path_main"])
    b.set(6, 0, 1, t["path_edge"])
    b.set(9, 0, 1, t["path_edge"])
    b.clear_air(6, 1, 0, 9, 4, 1)

    for z in range(2, 20):
        for x in range(1, 22):
            if 6 <= x <= 9 and 2 <= z <= 5:
                tile = t["path_main"]
            elif (x + z) % 6 == 0:
                tile = t["gravel"]
            elif 3 <= x <= 19 and 4 <= z <= 17:
                tile = t["path_edge"]
            else:
                tile = t["gravel"]
            b.set(x, 0, z, tile)
    b.clear_air(1, 1, 2, 21, 25, 19)

    # --- 2. Full Destructible Perimeter Enclosure (X=1..21, Z=2..19) --------------------------------------------------
    for cx, cz in ((1, 2), (21, 2), (1, 19), (21, 19)):
        b.fill(cx, 1, cz, cx, 3, cz, t["wall_accent"])

    # North wall Z=2 (compound gate at X=7..8, quiet unlit green/white lintel + twin shield placards)
    for x in range(2, 21):
        if x in (7, 8):
            continue
        if x in (6, 9):
            b.fill(x, 1, 2, x, 3, 2, t["wall_accent"])
        elif x in (13, 17):
            b.fill(x, 1, 2, x, 2, 2, t["wall_accent"])
            b.set(x, 3, 2, "apoc_facility:wire_mesh_top", {"facing": "north"})
        else:
            b.set(x, 1, 2, "apoc_facility:wire_mesh_fence")
            b.set(x, 2, 2, "apoc_facility:wire_mesh_fence")
            b.set(x, 3, 2, "apoc_facility:wire_mesh_top", {"facing": "north"})

    for x in (1, 4, 5, 11, 12, 21):
        b.set(x, 0, 1, t["gravel"])
    b.set(4, 1, 1, "apoc_facility:gabion_barrier", {"facing": "north"})
    b.set(5, 1, 1, "apoc_facility:gabion_barrier", {"facing": "north"})
    b.set(11, 1, 1, "apoc_facility:gabion_barrier", {"facing": "north"})
    b.set(12, 1, 1, "apoc_facility:gabion_barrier", {"facing": "north"})

    # Quiet safe-green & white gate lintel + twin unlit shield placards (NO bright exterior floodlights)
    b.set(6, 3, 2, "minecraft:green_terracotta")
    b.set(9, 3, 2, "minecraft:green_terracotta")
    b.set(7, 3, 2, "minecraft:white_concrete")
    b.set(8, 3, 2, "minecraft:white_concrete")
    for gx in (7, 8):
        b.set(gx, 1, 2, "apoc_facility:safehouse_gate", {"facing": "north", "open": "true", "top": "false"})
        b.set(gx, 2, 2, "apoc_facility:safehouse_gate", {"facing": "north", "open": "true", "top": "true"})
    b.set(6, 2, 1, "apoc_facility:military_sign", {"facing": "north", "symbol": "shield"})
    b.set(9, 2, 1, "apoc_facility:military_sign", {"facing": "north", "symbol": "shield"})
    b.set(1, 1, 1, "apoc_facility:razor_wire", {"facing": "north"})
    b.set(21, 1, 1, "apoc_facility:razor_wire", {"facing": "north"})

    # South wall Z=19
    for x in range(2, 21):
        if x in (6, 11, 16):
            b.fill(x, 1, 19, x, 2, 19, t["wall_accent"])
        else:
            b.set(x, 1, 19, "apoc_facility:wire_mesh_fence")
            b.set(x, 2, 19, "apoc_facility:wire_mesh_fence")
        b.set(x, 3, 19, "apoc_facility:wire_mesh_top", {"facing": "south"})

    # West & East perimeter walls (X=1, X=21, Z=3..18)
    for z in range(3, 19):
        for px, facing in ((1, "west"), (21, "east")):
            if z in (7, 12, 16):
                b.fill(px, 1, z, px, 2, z, t["wall_accent"])
            else:
                b.set(px, 1, z, "apoc_facility:wire_mesh_fence")
                b.set(px, 2, z, "apoc_facility:wire_mesh_fence")
            b.set(px, 3, z, "apoc_facility:wire_mesh_top", {"facing": facing})

    # --- 3. 1st-Floor Living / Defense / Generator Hall (X=3..11, Y=0..6, Z=6..16, floor flush at Y=1) -------------
    b.fill(3, 0, 6, 11, 0, 16, "apoc_facility:weathered_concrete")
    b.fill(3, 1, 6, 11, 6, 16, "apoc_facility:weathered_concrete")
    for cx, cz in ((3, 6), (3, 16), (11, 6), (11, 16)):
        b.fill(cx, 1, cz, cx, 6, cz, t["wall_accent"])
    # Unlit safe-green exterior fascia band along Y=5 on outer hall walls
    b.fill(4, 5, 6, 10, 5, 6, "minecraft:green_terracotta")
    b.fill(3, 5, 7, 3, 5, 15, "minecraft:green_terracotta")
    b.fill(4, 5, 16, 10, 5, 16, "minecraft:green_terracotta")
    b.clear_air(4, 1, 7, 10, 4, 15)

    # Breachable Entry #1: Wooden main door at (7, 1..2, 6) + silent porch awning (exit_sign kept indoors!)
    b.place_wood_door(7, 1, 6, t["door"], "north", hinge="left")
    b.set(7, 3, 7, "apoc_facility:exit_sign", {"facing": "south", "state": "on"})
    b.set(8, 3, 5, "apoc_facility:security_camera", {"facing": "north", "state": "off"})
    b.fill(5, 4, 4, 9, 4, 5, t["camo"], {"facing": "north"})
    b.fill(5, 1, 4, 5, 4, 4, t["fence"])
    b.fill(9, 1, 4, 9, 4, 4, t["fence"])

    # Breachable Entry #2: Stacked boarded windows on West wall (3, 1..2, 10) -> breaks to 1x2 walkable breachway!
    b.set(3, 1, 10, "apoc_facility:boarded_window", {"facing": "west", "broken": "false"})
    b.set(3, 2, 10, "apoc_facility:boarded_window", {"facing": "west", "broken": "false"})

    # Waist-high defensive window lookouts
    b.set(9, 2, 6, "apoc_facility:boarded_window", {"facing": "north", "broken": "false"})
    b.set(3, 2, 8, "apoc_facility:boarded_window", {"facing": "west", "broken": "false"})
    b.set(3, 2, 13, "apoc_facility:boarded_window", {"facing": "west", "broken": "false"})
    b.set(7, 2, 16, "apoc_facility:boarded_window", {"facing": "south", "broken": "false"})

    # Safehouse Generator on 1st floor at (8, 1, 11)
    b.set(8, 1, 11, "apoc_facility:safehouse_generator", {"facing": "west", "state": "off"})

    # Hall props (keeping (7, 1..2, 7..11), (4..8, 1..2, 10), east-wall bed (9..10, 1..2, 9..10), and south-wall ark (7..8, 1..2, 14..15) clear)
    b.set(4, 1, 7, "apoc_facility:field_stove", {"facing": "east", "state": "on"})
    b.set(4, 1, 8, "apoc_facility:water_dispenser_military", {"facing": "east"})
    b.set(4, 1, 11, "apoc_facility:first_aid_kit", {"facing": "east"})
    b.set(4, 1, 12, "apoc_facility:radio_station", {"facing": "east", "state": "on"})
    b.set(4, 2, 13, "apoc_facility:military_bulletin_board", {"facing": "east"})
    b.set(4, 1, 14, "apoc_facility:ration_box", {"facing": "east"})             # searchable #1
    b.set(4, 1, 15, "apoc_facility:fire_extinguisher", {"facing": "east"})
    b.set(10, 1, 7, "apoc_facility:mess_table", {"facing": "west"})
    b.set(9, 1, 7, "apoc_facility:mess_bench", {"facing": "east"})
    b.set(10, 1, 8, "apoc_facility:tall_locker_bottom", {"facing": "west"})
    b.set(10, 2, 8, "apoc_facility:tall_locker_top", {"facing": "west"})
    b.set(10, 2, 11, "apoc_facility:electric_breaker", {"facing": "west", "state": "on"})
    b.set(10, 1, 12, "apoc_facility:steel_footlocker", {"facing": "west"})
    b.set(10, 1, 15, "apoc_facility:transit_case", {"facing": "north"})
    b.set(6, 4, 8, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(8, 4, 13, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # --- 4. Locked Sanctuary / Field-Infirmary / Storage Vault (X=12..19, Y=0..6, Z=6..16) ----------------------------
    b.build_locked_vault(12, 0, 6, 19, 6, 16)

    # Hermetic 2-layer exterior viewports & vent seal
    b.set(15, 3, 6, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(15, 3, 7, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(16, 3, 6, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(16, 3, 7, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(17, 4, 6, "apoc_facility:reinforced_vent_seal", {"facing": "north"})
    b.set(17, 4, 7, "apoc_facility:reinforced_armor_lining")
    b.set(18, 3, 11, "apoc_facility:reinforced_viewport", {"facing": "east"})
    b.set(19, 3, 11, "apoc_facility:reinforced_viewport", {"facing": "east"})

    # Interior viewport between 1st-floor Hall & Vault at Z=8
    b.set(11, 3, 8, "minecraft:air")
    b.set(12, 3, 8, "apoc_facility:reinforced_viewport", {"facing": "west"})
    b.set(13, 3, 8, "apoc_facility:reinforced_viewport", {"facing": "west"})

    # Doorway from 1st-floor Hall into Vault at Z=13
    b.set(11, 1, 13, t["wall_accent"])
    b.clear_air(11, 2, 13, 12, 3, 13)
    b.set(13, 2, 12, "apoc_facility:reinforced_door_frame")
    b.set(13, 3, 12, "apoc_facility:reinforced_door_frame")
    b.set(13, 2, 14, "apoc_facility:reinforced_door_frame")
    b.set(13, 3, 14, "apoc_facility:reinforced_door_frame")
    b.set(13, 4, 13, "apoc_facility:reinforced_door_frame")
    b.place_door(13, 2, 13, "apoc_facility:armory_grate_door", "west", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    b.set(14, 3, 12, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})

    # Inside Locked Vault (X=14..17, Y=2..4, Z=8..14)
    b.set(17, 2, 8, "apoc_facility:military_hospital_bed_head", {"facing": "east"})
    b.set(16, 2, 8, "apoc_facility:military_hospital_bed_foot", {"facing": "east"})
    b.set(17, 2, 9, "apoc_facility:iv_stand", {"facing": "west"})
    b.set(16, 2, 9, "apoc_facility:vital_monitor", {"facing": "west", "state": "on"})
    b.set(15, 2, 9, "apoc_facility:medical_screen", {"facing": "north"})
    b.set(17, 2, 10, "apoc_facility:medicine_cabinet", {"facing": "west"})
    b.set(14, 2, 8, "apoc_facility:first_aid_kit", {"facing": "south"})          # searchable #2

    long_bed(b, "bunk_bed_frame", 17, 2, 11, "north")
    b.set(16, 2, 12, "apoc_facility:steel_footlocker", {"facing": "west"})       # searchable #3
    b.set(17, 2, 14, "apoc_facility:equipment_crate", {"facing": "west"})        # searchable #4
    b.set(15, 2, 14, "apoc_facility:weapon_rack", {"facing": "north", "display": "rifle"})
    b.set(14, 2, 10, "apoc_facility:steel_wardrobe", {"facing": "east"})
    b.set(17, 2, 13, "apoc_facility:barracks_washbasin", {"facing": "west"})
    b.set(16, 2, 14, "apoc_facility:barracks_toilet", {"facing": "north"})

    b.set(15, 4, 9, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(16, 4, 13, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # --- 5. Unified Rooftop (Y=6, walking Y=7): Drop/Extraction 'H' Helipad + Silent Flag + Tethered Balloon -------
    # Exterior rear staircase along Z=17 (X=18..13) climbing smoothly up to top landing (12, 6, 17) -> roof (12, 7, 16)
    stair_props = {"facing": "west", "half": "bottom", "shape": "straight"}
    for idx, sx in enumerate((18, 17, 16, 15, 14, 13)):
        sy = 1 + idx
        if sy > 1:
            b.fill(sx, 1, 17, sx, sy - 1, 17, t["wall_accent"])
        b.set(sx, sy, 17, t["stairs"], stair_props)
    b.fill(12, 1, 17, 12, 6, 17, t["wall_accent"])

    # Rooftop 7x7 'H' Helipad centered at (7, 6, 11) (X=4..10, Z=8..14, purely over Hall roof!)
    for z in range(8, 15):
        for x in range(4, 11):
            is_edge = x in (4, 10) or z in (8, 14)
            is_corner = x in (4, 10) and z in (8, 14)
            if is_corner:
                b.set(x, 6, z, "minecraft:white_concrete")
            elif is_edge:
                b.set(x, 6, z, "apoc_facility:warning_block")
            else:
                b.set(x, 6, z, "minecraft:gray_concrete")
    for z in range(9, 14):
        b.set(6, 6, z, "minecraft:white_concrete")
        b.set(8, 6, z, "minecraft:white_concrete")
    b.set(7, 6, 11, "minecraft:white_concrete")

    # Unified outer-rim perimeter railing at Y=7 (stair landing opening at (12, 7, 16))
    b.add_roof_railing(3, 7, 6, 19, 16, t["wall_accent"], skip_cells={(12, 16), (13, 16)})

    # Infected repeller on the vault's roof, dead until the generator is started
    b.set(14, 7, 8, "apoc_facility:infected_repeller", {"facing": "north", "powered": "false"})

    # Quiet comms antenna at SE roof corner (18, 7, 15)
    b.set(18, 7, 15, "apoc_facility:comms_antenna", {"facing": "north"})

    # Tall fluttering green/white Safe-Zone Flagpole at NE roof (18, 7..16, 7), flag waving Westward at Y=13..15
    b.set(18, 7, 7, t["wall_trim"])
    for y in range(8, 17):
        b.set(18, y, 7, "minecraft:iron_bars")
    for fx in (17, 16):
        b.set(fx, 15, 7, "minecraft:lime_wool")
        b.set(fx, 14, 7, "minecraft:white_wool")
        b.set(fx, 13, 7, "minecraft:lime_wool")
    for fx in (15, 14):
        b.set(fx, 15, 8, "minecraft:lime_wool")
        b.set(fx, 14, 8, "minecraft:white_wool")
        b.set(fx, 13, 8, "minecraft:lime_wool")
    b.set(13, 14, 8, "minecraft:white_wool")

    # High-altitude tethered Rescue Marker Balloon anchored on intact Vault roof at (16, 7..24, 11) (ZERO light/noise)
    b.set(16, 7, 11, "apoc_facility:warning_block")
    b.set(15, 7, 11, "apoc_facility:supply_pallet", {"facing": "east"})
    for cy in range(8, 18):
        b.set(16, cy, 11, "minecraft:chain", {"axis": "y", "waterlogged": "false"})
    b.set(16, 18, 11, "minecraft:light_gray_wool")
    b.fill(15, 19, 10, 17, 19, 12, "minecraft:orange_wool")
    for by, bblock in ((20, "minecraft:orange_concrete"), (21, "minecraft:white_concrete"), (22, "minecraft:orange_concrete")):
        for bz in range(9, 14):
            for bx in range(14, 19):
                if (bx in (14, 18)) and (bz in (9, 13)):
                    continue
                b.set(bx, by, bz, bblock)
    b.fill(15, 23, 10, 17, 23, 12, "minecraft:orange_wool")
    b.set(16, 24, 11, "minecraft:white_wool")

    # Courtyard outdoor supply corner (East yard X=16..19, Z=3..4)
    b.set(17, 1, 4, "apoc_facility:supply_pallet", {"facing": "north"})
    b.set(18, 1, 4, "apoc_facility:water_jerrycan", {"facing": "north"})
    b.set(19, 1, 4, "apoc_facility:fuel_jerrycan", {"facing": "north"})

    # Structural & clearance audits
    b.assert_generator_clearance(8, 1, 11, "west")
    b.audit(
        locked_seeds=[(15, 2, 11)],
        entrance_seed=(10, 1, 4),
        unlocked_targets=[
            (7, 1, 4),     # Inside front yard outside hall door
            (19, 1, 17),   # Foot of rear staircase to helipad roof
            (7, 7, 11),    # Rooftop 'H' helipad center!
            (2, 1, 10),    # Outside West boarded window breachway
        ],
        allow_weapons=False,
    )
    # Also verify clear breachable route with wooden doors + boarded windows opened, then restore closed state
    breach_cells = ((7, 1, 2), (7, 2, 2), (8, 1, 2), (8, 2, 2), (7, 1, 6), (7, 2, 6), (3, 1, 10), (3, 2, 10))
    saved = {pos: b.get(*pos) for pos in breach_cells}
    for pos in breach_cells:
        b.set(*pos, "minecraft:air")
    b.audit(
        locked_seeds=[(15, 2, 11)],
        entrance_seed=(7, 1, 0),
        unlocked_targets=[
            (7, 1, 11),    # Generator front
            (8, 1, 10),    # Generator North lateral side
            (8, 1, 12),    # Generator South lateral side
            (10, 1, 13),   # Step before locked vault door
        ],
        allow_weapons=False,
    )
    for pos, cell in saved.items():
        b.set(*pos, *cell)
    return b


def main() -> None:
    for variant in ("woodland", "desert"):
        builder = build_variant(variant)
        builder.write_nbt(OUT_DIR / f"{variant}.nbt")
    print("Safehouse woodland & desert variants audited and written.")


if __name__ == "__main__":
    main()
