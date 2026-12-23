"""Generates Structure #1: Watch Outpost (woodland + desert variants).

Design:
- Elevated watchtower (locked supply pillbox base + wrap-around exterior stairs + roof HMG & searchlight under camo net).
- Adjacent open small military field camp (tent + sleeping bags + radio + field stove + portable generator).
- Zero outer perimeter wall or fence; blends seamlessly into surrounding terrain via sparse structure_void.
Dimensions: 21 x 15 x 19 (X=0..20, Y=0..14, Z=0..18). Flush ground at Y=0.
"""
from __future__ import annotations

from pathlib import Path
from nbt_writer import StructureBuilder, THEMES

ROOT = Path(__file__).resolve().parents[2]
OUT_DIR = ROOT / "apoc-facility/src/main/resources/data/apoc_facility/structure/watch_outpost"


def build_variant(theme_name: str) -> StructureBuilder:
    t = THEMES[theme_name]
    b = StructureBuilder(21, 15, 19)

    # --- 1. Organic ground clearing (Y=0) & clear air envelope (preserve outside terrain via structure_void) ----------
    # Tapering dirt/mud foot-track from North edge (X=8..9, Z=0..4) into camp clearing
    b.set(8, 0, 0, t["path_edge"])
    b.set(9, 0, 1, t["path_main"])
    b.set(8, 0, 1, t["path_edge"])
    b.set(8, 0, 2, t["path_main"])
    b.set(9, 0, 2, t["path_main"])
    b.fill(8, 0, 3, 9, 0, 4, t["path_main"])
    b.set(7, 0, 3, t["path_edge"])
    b.set(10, 0, 4, t["path_edge"])
    b.clear_air(7, 1, 0, 10, 4, 4)

    # Irregular oval camp clearing X=2..17, Z=4..16 (omitting outer corners as structure_void)
    for z in range(4, 17):
        for x in range(2, 18):
            dx = (x - 9.5) / 8.0
            dz = (z - 10.0) / 6.3
            r2 = dx * dx + dz * dz
            if r2 <= 1.05:
                if (x + z) % 7 == 0:
                    tile = t["gravel"]
                elif r2 > 0.72:
                    tile = t["path_edge"]
                else:
                    tile = t["path_main"]
                b.set(x, 0, z, tile)
                b.clear_air(x, 1, z, x, 5, z)

    # Tactile concrete/sandstone pad under watchtower stairs & camp stove
    b.fill(3, 0, 12, 8, 0, 14, t["path_edge"])
    b.fill(10, 0, 13, 16, 0, 14, t["wall_accent"])
    b.fill(8, 0, 5, 10, 0, 10, t["path_main"])

    # --- 2. Low tactical forward cover & signage (no perimeter walls!) ------------------------------------------------
    b.fill(4, 0, 4, 6, 0, 4, t["path_edge"])
    b.set(4, 1, 4, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(5, 1, 4, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
    b.set(6, 1, 4, "apoc_facility:sandbag", {"facing": "north", "layers": "1", "damaged": "false"})
    b.set(6, 1, 5, "apoc_facility:ammo_crate", {"facing": "south"})
    b.fill(11, 1, 5, 11, 2, 5, t["wall_trim"])
    b.set(11, 2, 4, "apoc_facility:military_sign", {"facing": "north", "symbol": "restricted"})
    b.set(7, 1, 5, "apoc_facility:floodlight", {"facing": "north", "state": "on"})

    # --- 3. Open Small Field Camp (West side X=3..8, Z=5..15) ---------------------------------------------------------
    # Field tent (X=3..6, Z=6..10): roof at Y=3, walls at Y=1..2
    b.fill(3, 3, 6, 6, 3, 10, t["tent_roof"], {"facing": "east"})
    for z in (7, 8, 9):
        b.fill(3, 1, z, 3, 2, z, t["tent_wall"], {"facing": "west", "open": "false"})
    for x in (4, 5):
        b.fill(x, 1, 6, x, 2, 6, t["tent_wall"], {"facing": "north", "open": "false"})
        b.fill(x, 1, 10, x, 2, 10, t["tent_wall"], {"facing": "south", "open": "false"})
    # East entry curtain (Z=8 open, Z=7/9 closed)
    b.fill(6, 1, 7, 6, 2, 7, t["tent_wall"], {"facing": "east", "open": "false"})
    b.fill(6, 1, 8, 6, 2, 8, t["tent_wall"], {"facing": "east", "open": "true"})
    b.fill(6, 1, 9, 6, 2, 9, t["tent_wall"], {"facing": "east", "open": "false"})
    # Interior props inside tent (walkable spine at Z=8)
    b.set(4, 1, 7, "apoc_facility:sleeping_bag", {"facing": "east"})
    b.set(4, 1, 9, "apoc_facility:steel_footlocker", {"facing": "east"})
    b.set(5, 1, 7, "apoc_facility:ration_box", {"facing": "south"})             # searchable #1
    b.set(4, 1, 8, "apoc_facility:radio_station", {"facing": "east", "state": "on"})
    b.set(5, 1, 9, "apoc_facility:first_aid_kit", {"facing": "north"})

    # Open camp hearth, seating, fuel & generator (South-West camp Z=12..14)
    b.set(4, 1, 13, "apoc_facility:field_stove", {"facing": "east", "state": "on"})
    b.set(5, 1, 12, "apoc_facility:mess_bench", {"facing": "south"})
    b.set(6, 1, 14, "apoc_facility:field_generator", {"facing": "north", "state": "off"})
    b.set(7, 1, 14, "apoc_facility:fuel_jerrycan", {"facing": "north"})
    b.set(5, 1, 14, "apoc_facility:water_jerrycan", {"facing": "north"})
    b.set(3, 1, 12, "apoc_facility:supply_pallet", {"facing": "east"})
    b.set(3, 1, 13, "apoc_facility:transit_case", {"facing": "east"})

    # --- 4. Watchtower Pillbox Base (Locked vault X=10..16, Y=0..6, Z=6..12) ------------------------------------------
    b.build_locked_vault(10, 0, 6, 16, 6, 12)

    # Doorway on West face Z=9 (X=10..11 opened, door at X=11, step at X=9)
    b.set(9, 1, 9, t["wall_accent"])
    b.clear_air(10, 2, 9, 11, 3, 9)
    b.set(11, 2, 8, "apoc_facility:reinforced_door_frame")
    b.set(11, 3, 8, "apoc_facility:reinforced_door_frame")
    b.set(11, 2, 10, "apoc_facility:reinforced_door_frame")
    b.set(11, 3, 10, "apoc_facility:reinforced_door_frame")
    b.set(11, 4, 9, "apoc_facility:reinforced_door_frame")
    b.place_door(11, 2, 9, "apoc_facility:armory_grate_door", "west", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    b.set(12, 3, 8, "apoc_facility:emergency_exit_button", {"facing": "east", "powered": "false"})

    # Hermetic 2-layer viewports & vent seal
    b.set(13, 3, 6, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(13, 3, 7, "apoc_facility:reinforced_viewport", {"facing": "north"})
    b.set(16, 3, 9, "apoc_facility:reinforced_viewport", {"facing": "east"})
    b.set(15, 3, 9, "apoc_facility:reinforced_viewport", {"facing": "east"})
    b.set(14, 4, 6, "apoc_facility:reinforced_vent_seal", {"facing": "north"})
    b.set(14, 4, 7, "apoc_facility:reinforced_armor_lining")

    # Inside Watchtower Pillbox (X=12..14, Y=2..4, Z=8..10)
    b.set(14, 2, 8, "apoc_facility:first_aid_kit", {"facing": "west"})
    b.set(14, 2, 10, "apoc_facility:ammo_crate", {"facing": "west"})
    b.set(12, 2, 10, "apoc_facility:equipment_crate", {"facing": "north"})
    b.set(13, 2, 10, "apoc_facility:weapon_rack", {"facing": "north", "display": "rifle"})
    b.set(13, 4, 9, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})

    # --- 5. Elevated Watchtower Deck (Y=9, feet at Y=10) & Wrap-Around Staircase --------------------------------------
    # Preserve Y=6 vault outer ceiling layer completely intact! Clear air above Y=7 and in stair path only.
    b.clear_air(9, 7, 5, 17, 14, 14)
    b.clear_air(9, 6, 9, 9, 6, 13)

    # Four support columns rising from solid vault roof corners (Y=6) across Y=7..8 up to deck Y=9
    for cx, cz in ((10, 6), (16, 6), (10, 12), (16, 12)):
        b.fill(cx, 7, cz, cx, 8, cz, t["wall_accent"])

    # Observation deck floor at Y=9 (feet at Y=10)
    b.fill(10, 9, 6, 16, 9, 12, t["planks"])
    for x in range(10, 17):
        b.set(x, 9, 6, t["wall_accent"])
        b.set(x, 9, 12, t["wall_accent"])
    for z in range(7, 12):
        b.set(10, 9, z, t["wall_accent"])
        b.set(16, 9, z, t["wall_accent"])

    # Between the vault's roof and the deck: where the watch slept, behind a row of sandbags
    for x in range(11, 16):
        b.set(x, 7, 6, "apoc_facility:sandbag", {"facing": "north", "layers": "3" if x != 13 else "2", "damaged": "true" if x == 13 else "false"})
    b.set(16, 7, 8, "apoc_facility:sandbag", {"facing": "east", "layers": "3", "damaged": "false"})
    b.set(16, 7, 9, "apoc_facility:sandbag", {"facing": "east", "layers": "3", "damaged": "false"})
    b.set(15, 7, 11, "apoc_facility:sleeping_bag", {"facing": "south"})
    b.set(13, 7, 11, "apoc_facility:sleeping_bag", {"facing": "south"})
    b.set(14, 7, 11, "apoc_facility:bar_stool", {"facing": "north"})
    b.set(15, 7, 7, "apoc_facility:crate_stack")
    b.set(14, 7, 7, "apoc_facility:supply_pallet", {"facing": "south"})
    b.set(11, 7, 11, "apoc_facility:mall_trash_bin", {"facing": "north"})
    b.set(12, 7, 8, "apoc_facility:scattered_papers", {"facing": "west"})
    b.set(13, 8, 9, "apoc_facility:industrial_lamp", {"facing": "north", "state": "broken"})

    # Exterior wrap-around staircase: South flight (Z=13, X=16->10) climbing Y=1..5, then West flight (X=9, Z=12->8) Y=6..9
    stair_props_w = {"facing": "west", "half": "bottom", "shape": "straight"}
    stair_props_n = {"facing": "north", "half": "bottom", "shape": "straight"}
    b.set(15, 1, 13, t["stairs"], stair_props_w)                                # feet Y=2
    for idx, sx in enumerate((14, 13, 12, 11)):
        sy = 2 + idx
        b.fill(sx, 1, 13, sx, sy - 1, 13, t["wall_accent"])
        b.set(sx, sy, 13, t["stairs"], stair_props_w)                           # feet Y=3..6
    b.fill(10, 1, 13, 10, 5, 13, t["wall_accent"])                               # landing top Y=5 (feet Y=6)
    b.fill(9, 1, 13, 9, 5, 13, t["wall_accent"])                                 # corner landing (feet Y=6)
    # Grounded piers support West flight without blocking vault doorway at Z=9
    b.fill(9, 1, 12, 9, 5, 12, t["wall_accent"])
    b.set(9, 6, 12, t["stairs"], stair_props_n)                                  # feet Y=7
    b.set(9, 6, 11, t["wall_accent"])
    b.set(9, 7, 11, t["stairs"], stair_props_n)                                  # feet Y=8
    b.set(9, 7, 10, t["wall_accent"])
    b.set(9, 8, 10, t["stairs"], stair_props_n)                                  # feet Y=9
    b.set(9, 8, 9, t["wall_accent"])
    b.set(9, 9, 9, t["stairs"], stair_props_n)                                   # feet Y=10
    b.fill(9, 6, 8, 9, 9, 8, t["wall_accent"])                                   # deck threshold landing (feet Y=10)

    # Parapet railings (pointing inward so rail hugs outer roof rim!) & sandbags on Watchtower Deck (Y=10)
    for x in range(11, 16):
        b.set(x, 10, 6, "apoc_facility:sandbag", {"facing": "north", "layers": "2", "damaged": "false"})
        b.set(x, 10, 12, "apoc_facility:catwalk_railing", {"facing": "north"})
    for z in range(7, 12):
        b.set(16, 10, z, "apoc_facility:catwalk_railing", {"facing": "west"})
        if z != 8:  # leave stair entry open at Z=8
            b.set(10, 10, z, "apoc_facility:catwalk_railing", {"facing": "east"})

    # Tower Overwatch Weapons & Comms (Y=10..14)
    b.set(13, 10, 7, "apoc_facility:heavy_machine_gun", {"facing": "north", "broken": "false"})
    b.set(15, 10, 7, "apoc_facility:searchlight", {"facing": "north", "state": "on"})
    b.set(11, 10, 11, "apoc_facility:folding_table", {"facing": "north"})
    b.set(14, 10, 11, "apoc_facility:ammo_shelf", {"facing": "north"})

    # Overhead camo canopy (Y=13) with 4 corner iron_bars posts extending continuously from deck Y=10 into Y=13!
    b.fill(10, 13, 6, 16, 13, 12, t["camo"], {"facing": "north"})
    for px, pz in ((10, 6), (16, 6), (10, 12), (16, 12)):
        b.fill(px, 10, pz, px, 13, pz, "minecraft:iron_bars")
    b.set(16, 14, 12, "apoc_facility:comms_antenna", {"facing": "north"})

    b.audit(
        locked_seeds=[(13, 2, 9)],
        entrance_seed=(8, 1, 1),
        unlocked_targets=[
            (5, 1, 8),     # Inside open camp tent
            (8, 1, 9),     # Outside locked watchtower pillbox door
            (5, 1, 13),    # Open camp utility & generator area
            (13, 10, 8),   # Watchtower gunner spot behind HMG
            (15, 10, 8),   # Watchtower searchlight deck
        ],
        allow_weapons=True,
    )
    return b


def main() -> None:
    for variant in ("woodland", "desert"):
        builder = build_variant(variant)
        builder.write_nbt(OUT_DIR / f"{variant}.nbt")
    print("Watch outpost woodland & desert variants audited and written.")


if __name__ == "__main__":
    main()
