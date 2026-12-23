"""Generate woodland and desert variants of the Quarantine Triage Camp (triage_camp, T2, 0 locks).

Layout (32x10x30, <= 48x48x48, Y=0 ground-flush, zero locked rooms):
  - Perimeter & South Entry Checkpoint (Z=3..27):
      Wire-mesh compound anchored by concrete/sandstone piers, raised barrier_gate entrance,
      retractable_belt_post queue, caution_a_frame, and quarantine_notice_board.
  - Decontamination Shower Tunnel (X=14..17, Z=20..24):
      Galvanized steel_scaffolding ribs, yellow quarantine_tarp & quarantine_tarp_roof,
      quarantine_strip_curtain ends, decon_shower_frame spray arches, external
      hepa_air_scrubber (state=on) and vent_duct.
  - West Quarantine Ward Tent (X=4..11, Z=9..17, roof Y=4):
      Two hospital_ward_bed pairs separated by walk-through ward_curtain, vital_monitor,
      iv_stand, crash_cart, medicine_cabinet, first_aid_kit, and military_hospital_bed
      fallback swapped to apoc_medical:folding_surgery_bed by other_mods.
  - East Field Pathology & Lab Tent (X=20..27, Z=9..17, roof Y=4):
      Counter with lab_microscope_set & lab_centrifuge, bio_incubator, autoclave_sterilizer,
      scrub_sink, medical_refrigerator, medical_file_cabinet.
  - North Ambulance, Morgue Canopy & Power Staging (Z=4..7):
      2x3x5 30-cell wrecked ambulance, wheeled_gurney, body_bag row, blood_decal trail,
      field_generator (state=off), stocked pharmacy_glass_cabinet, transit_case, ration_box.
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from nbt_writer import StructureBuilder, THEMES, loot_marks  # noqa: E402
from room_plans import MEDICAL, lay, put, spill, strewn  # noqa: E402

SX, SY, SZ = 32, 10, 30
OUT_DIR = Path(__file__).resolve().parents[2] / "apoc-facility/src/main/resources/data/apoc_facility/structure/triage_camp"


def _build_tent_shell(b: StructureBuilder, x0: int, z0: int, x1: int, z1: int, roof_y: int,
                      door_west: tuple[int, ...] = (), door_east: tuple[int, ...] = (),
                      door_south: tuple[int, ...] = ()) -> None:
    """Build a 3-high yellow quarantine tent with steel scaffolding corners and openable doorway flaps."""
    for cx, cz in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
        b.fill(cx, 1, cz, cx, roof_y - 1, cz, "apoc_facility:steel_scaffolding")
    b.fill(x0, roof_y, z0, x1, roof_y, z1, "apoc_facility:quarantine_tarp_roof", {"facing": "north"})
    for z in range(z0 + 1, z1):
        b.fill(x0, 1, z, x0, roof_y - 1, z, "apoc_facility:quarantine_tarp",
               {"facing": "west", "open": "true" if z in door_west else "false"})
        b.fill(x1, 1, z, x1, roof_y - 1, z, "apoc_facility:quarantine_tarp",
               {"facing": "east", "open": "true" if z in door_east else "false"})
        if z in door_west:
            b.set(x0, roof_y - 1, z, "apoc_facility:quarantine_tarp", {"facing": "west", "open": "false"})
        if z in door_east:
            b.set(x1, roof_y - 1, z, "apoc_facility:quarantine_tarp", {"facing": "east", "open": "false"})
    for x in range(x0 + 1, x1):
        b.fill(x, 1, z0, x, roof_y - 1, z0, "apoc_facility:quarantine_tarp", {"facing": "north", "open": "false"})
        b.fill(x, 1, z1, x, roof_y - 1, z1, "apoc_facility:quarantine_tarp",
               {"facing": "south", "open": "true" if x in door_south else "false"})
        if x in door_south:
            b.set(x, roof_y - 1, z1, "apoc_facility:quarantine_tarp", {"facing": "south", "open": "false"})


def build_variant(variant: str) -> StructureBuilder:
    t = THEMES[variant]
    b = StructureBuilder(SX, SY, SZ)

    # --- 1. Terrain-blended compound clearing & ground pads (Y=0) -----------------------------------------------------
    b.clear_air(1, 1, 1, 30, 9, 28)
    for z in range(2, 27):
        for x in range(1, 31):
            ax = abs(x - 15.5) / 14.5
            az = abs(z - 14.0) / 12.5
            if ax + az <= 1.80:
                tile = t["gravel"] if strewn(x, z) else (t["path_edge"] if ax > 0.82 or az > 0.82 else t["path_main"])
                b.set(x, 0, z, tile)
    b.fill(13, 0, 27, 18, 0, 28, t["path_main"])
    b.fill(14, 0, 29, 17, 0, 29, t["gravel"])

    # Tactile concrete/tile pads under tents, decon tunnel, ambulance, and generator
    b.fill(4, 0, 9, 11, 0, 17, "apoc_facility:clinical_tile")
    b.fill(20, 0, 9, 27, 0, 17, "apoc_facility:cleanroom_floor_tile")
    b.fill(14, 0, 20, 17, 0, 24, "apoc_facility:cleanroom_floor_tile")
    b.fill(6, 0, 4, 14, 0, 7, "apoc_facility:asphalt_road")
    b.fill(20, 0, 4, 27, 0, 6, t["wall_accent"])

    # --- 2. Wire-Mesh Quarantine Perimeter & Raised Barrier Gate (Z=25) -----------------------------------------------
    for px, pz in (
        (2, 3), (9, 3), (16, 3), (23, 3), (29, 3),
        (2, 10), (2, 18), (2, 25), (8, 25), (13, 25), (18, 25), (23, 25), (29, 25),
        (29, 10), (29, 18),
    ):
        b.fill(px, 1, pz, px, 2, pz, t["wall_accent"])

    for x in range(3, 29):
        if x not in (9, 16, 23):
            b.fill(x, 1, 3, x, 2, 3, "apoc_facility:wire_mesh_fence")
        if x < 13 or x > 18:
            if x not in (8, 23):
                b.fill(x, 1, 25, x, 2, 25, "apoc_facility:wire_mesh_fence")
    for z in range(4, 25):
        if z not in (10, 18):
            b.fill(2, 1, z, 2, 2, z, "apoc_facility:wire_mesh_fence")
            b.fill(29, 1, z, 29, 2, z, "apoc_facility:wire_mesh_fence")

    # Open South barrier gate & triage signage
    b.set(13, 1, 25, "apoc_facility:barrier_gate", {"facing": "north", "open": "true", "powered": "false"})
    for gx in range(14, 18):
        b.set(gx, 1, 25, "apoc_facility:barrier_gate_pole", {"facing": "north", "open": "true"})
    b.set(18, 2, 26, "apoc_facility:quarantine_notice_board", {"facing": "south"})
    b.set(8, 2, 26, "apoc_facility:hospital_wayfinding_sign", {"facing": "south", "symbol": "biohazard"})
    b.set(13, 1, 27, "apoc_facility:retractable_belt_post", {"facing": "east"})
    b.set(18, 1, 27, "apoc_facility:caution_a_frame", {"facing": "south"})

    # --- 3. South-Central Decontamination Shower Tunnel (X=14..17, Z=20..24) ------------------------------------------
    for cx, cz in ((14, 20), (17, 20), (14, 24), (17, 24)):
        b.fill(cx, 1, cz, cx, 3, cz, "apoc_facility:steel_scaffolding")
    for z in range(21, 24):
        b.fill(14, 1, z, 14, 3, z, "apoc_facility:quarantine_tarp", {"facing": "west", "open": "false"})
        b.fill(17, 1, z, 17, 3, z, "apoc_facility:quarantine_tarp", {"facing": "east", "open": "false"})
    b.fill(14, 4, 20, 17, 4, 24, "apoc_facility:quarantine_tarp_roof", {"facing": "south"})
    b.fill(15, 3, 24, 16, 3, 24, "apoc_facility:biohazard_banner_tarp", {"facing": "south"})
    b.fill(15, 3, 20, 16, 3, 20, "apoc_facility:biohazard_banner_tarp", {"facing": "north"})
    for sz in (20, 24):
        b.fill(15, 1, sz, 16, 2, sz, "apoc_facility:quarantine_strip_curtain", {"facing": "south"})
    b.fill(15, 1, 22, 16, 1, 22, "apoc_facility:decon_shower_frame", {"facing": "south"})
    b.set(18, 1, 22, "apoc_facility:hepa_air_scrubber", {"facing": "east", "state": "on"})
    b.set(18, 1, 21, "apoc_facility:vent_duct", {"facing": "south"})

    # --- 4. West Quarantine Ward Tent (X=4..11, Z=9..17, roof Y=4) ----------------------------------------------------
    _build_tent_shell(b, 4, 9, 11, 17, roof_y=4, door_east=(12, 13), door_south=(7, 8))
    b.set(7, 3, 13, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.place_ward_bed(5, 1, 10, "north")
    b.set(6, 1, 10, "apoc_facility:vital_monitor", {"facing": "south", "state": "on"})
    # Fallback military_hospital_bed swapped to apoc_medical:folding_surgery_bed via other_mods
    b.place_military_bed(8, 1, 10, "north")
    b.set(9, 1, 10, "apoc_facility:iv_stand", {"facing": "south"})
    for cy in (1, 2):
        for cz in (10, 11):
            b.set(7, cy, cz, "apoc_facility:ward_curtain", {"facing": "east"})
    b.place_ward_bed(5, 1, 16, "south")
    # Unlocked Containers #1..#3
    b.set(6, 1, 16, "apoc_facility:crash_cart", {"facing": "north"}, loot_marks(base=18))
    b.set(10, 1, 10, "apoc_facility:medicine_cabinet", {"facing": "south"}, loot_marks(base=18))
    b.set(10, 1, 16, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=16))
    b.set(9, 1, 16, "apoc_facility:biohazard_bin", {"facing": "north"})
    put(b, 5, 1, 13, "stretcher west")
    put(b, 6, 1, 14, "scattered_papers east")
    spill(b, 1, [(8, 12, 2), (9, 12, 1), (7, 13, 1)])

    # --- 5. East Field Pathology & Lab Tent (X=20..27, Z=9..17, roof Y=4) ---------------------------------------------
    _build_tent_shell(b, 20, 9, 27, 17, roof_y=4, door_west=(12, 13), door_south=(23, 24))
    b.set(23, 3, 13, "apoc_facility:industrial_lamp", {"facing": "north", "state": "on"})
    b.set(22, 1, 10, "apoc_facility:reception_counter", {"facing": "south"})
    b.set(23, 1, 10, "apoc_facility:reception_counter", {"facing": "south"})
    b.set(22, 2, 10, "apoc_facility:lab_microscope_set", {"facing": "south"})
    b.set(23, 2, 10, "apoc_facility:lab_centrifuge", {"facing": "south"})
    b.set(23, 1, 11, "apoc_facility:folding_chair", {"facing": "north"})
    b.set(25, 1, 10, "apoc_facility:bio_incubator", {"facing": "south", "state": "on"})
    b.set(26, 1, 10, "apoc_facility:autoclave_sterilizer", {"facing": "south"})
    b.set(26, 1, 12, "apoc_facility:scrub_sink", {"facing": "west"})
    put(b, 24, 1, 10, "reception_counter south + paper_box_stack south")
    put(b, 21, 1, 10, "cryo_dewar south")
    put(b, 26, 1, 13, "cryo_dewar west")
    put(b, 26, 1, 16, "biohazard_bin west")
    put(b, 24, 1, 12, "folding_table south + rugged_terminal south state=off")
    put(b, 24, 1, 13, "folding_chair north")
    put(b, 22, 1, 13, "scattered_papers south")
    # Unlocked Containers #4..#5
    b.set(26, 1, 14, "apoc_facility:medical_refrigerator", {"facing": "west"}, loot_marks(base=20))
    b.set(26, 1, 15, "apoc_facility:medical_file_cabinet", {"facing": "west"}, loot_marks(base=18))
    # Spawn marker #1 left as air at (21, 1, 15)

    # --- 6. North Ambulance, Morgue Awning & Supply / Power Pad (Z=4..7) ----------------------------------------------
    b.place_ambulance(12, 1, 5, "east")
    b.set(6, 1, 5, "apoc_facility:wheeled_gurney", {"facing": "east"})
    b.set(4, 1, 5, "apoc_facility:blood_decal", {"amount": "2"})
    b.set(5, 1, 5, "apoc_facility:blood_decal", {"amount": "3"})
    b.set(7, 1, 6, "apoc_facility:blood_decal", {"amount": "2"})

    # Morgue awning (X=4..7, Z=6..7)
    for cx, cz in ((4, 6), (7, 7)):
        b.fill(cx, 1, cz, cx, 2, cz, "apoc_facility:steel_scaffolding")
    b.fill(4, 3, 6, 7, 3, 7, t["camo"], {"facing": "north"})
    b.set(5, 1, 7, "apoc_facility:body_bag", {"facing": "north"})
    b.set(6, 1, 7, "apoc_facility:body_bag", {"facing": "north"})
    # Unlocked Container #6
    b.set(4, 1, 7, "apoc_facility:transit_case", {"facing": "west"}, loot_marks(base=18))

    # North-East supply & generator bay
    b.set(21, 1, 5, "apoc_facility:field_generator", {"facing": "south", "state": "off"})
    b.set(20, 1, 5, "apoc_facility:fuel_jerrycan", {"facing": "south"})
    b.set(23, 1, 5, "apoc_facility:oil_drum", {"facing": "south"})
    b.assert_generator_clearance(21, 1, 5, "south")
    # Unlocked Containers #7..#8
    b.set(25, 1, 5, "apoc_facility:pharmacy_glass_cabinet", {"facing": "south", "condition": "stocked"},
          loot_marks(base=20))
    b.set(26, 1, 5, "apoc_facility:ration_box", {"facing": "south"}, loot_marks(base=15))
    b.set(27, 1, 6, "apoc_facility:biohazard_bin", {"facing": "west"})
    # Spawn marker #2 left as air at (18, 1, 6)

    # --- 7. The yard: a queue between the tents, the dead on one side of the gate, and families on the other ----------
    lay(b, 12, 1, 9, """
        ........
        .......o
        .....C.o
        ........
        ........
        .e......
        .e..S...
        ....,...
        .g......
        .......a
        .....T..
    """, {**MEDICAL, "C": "crate_stack", "S": "medical_screen north", "g": "stretcher north", "a": "caution_a_frame west",
          "T": "folding_table north + paper_box_stack north"})
    lay(b, 4, 1, 19, """
        B.......
        .bbbb...
        ........
        .bb.b..L
        .......s
        P......s
    """, {**MEDICAL, "B": "biohazard_bin east", "L": "floodlight north state=on", "s": "sandbag west", "P": "supply_pallet north"})
    spill(b, 1, [(7, 22, 2), (9, 19, 1)])
    lay(b, 20, 1, 19, """
        ....W..R
        z.z.....
        ........
        ...t...K
        z.c.c...
        ......pK
    """, {"W": "water_dispenser_military south", "R": "laundry_rack west", "z": "sleeping_bag north", "t": "folding_table north",
          "c": "floor_cushion north", "p": "paper_box_stack north", "K": "crate_stack"})

    # --- 8. Audit & Verify --------------------------------------------------------------------------------------------
    b.audit(
        locked_seeds=[],
        entrance_seed=(15, 1, 28),
        unlocked_targets=[
            (15, 1, 22),   # Inside decon shower tunnel
            (15, 1, 18),   # Central compound plaza
            (8, 1, 13),    # West quarantine ward tent (by surgery bed fallback)
            (21, 1, 15),   # East pathology lab tent (spawn_marker #1)
            (18, 1, 6),    # North staging beside ambulance (spawn_marker #2)
            (21, 1, 6),    # Front of field_generator
            (24, 1, 15), (9, 1, 14),  # Where a nest may sit (nest_marker, triage_camp_nest)
            (6, 1, 4),     # North morgue / gurney area
        ],
        allow_weapons=False,
    )
    return b


def main() -> None:
    for variant in ("woodland", "desert"):
        builder = build_variant(variant)
        builder.write_nbt(OUT_DIR / f"{variant}.nbt")
    print("Triage camp woodland & desert variants audited and written.")


if __name__ == "__main__":
    main()
