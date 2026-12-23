"""Generate woodland and desert variants of the Quarantined Building (quarantined_building, T3, 1 rare key room).

Layout (36x19x34, <= 48x48x48, Y=0 ground-flush, 3-layer encased architecture):
  - Outer Galvanized Steel Scaffolding Cage (X=6/29, Z=4/25, Y=1..13) with catwalk ties;
  - Middle Yellow Quarantine Tarp Shroud (X=7/28, Z=5/24, Y=1..12) + biohazard_banner_tarp bands
    & quarantine_tarp_roof overhang;
  - South Decontamination Tunnel Entrance (X=15..20, Z=24..31, walk Y=2): quarantine_strip_curtain
    airlock ends, dual decon_shower_frame spray arches, external negative-pressure hepa_air_scrubbers
    with vent_duct feeds, field_generator (state=off), floodlights, wheeled_gurney, body_bags, blood_decal.
  - 1F of a small block of flats, made a triage post (walk Y=2..5): lobby & reception, sampling lab, triage ward, the
    stairs' hall with its meters and bicycle, and a ground-floor flat whose tatami hold the futons of those who waited.
  - 2F: the flats that were sealed with people in them, & Rare Isolation Vault (walk Y=8..11):
      * 1 rare 6-sided 2-layer vault (X=9..16, Y=6..12, Z=7..13) with armory_grate_door (military_storage,
        70% converted to plain wooden door by plain_doors processor), bio_specimen_tank, and 2 containers.
      * The landing, where the team put on its suits; a strip curtain; a passage with a flat on each hand: 201, where they
        operated on the tatami (folding_surgery_bed, fallback military_hospital_bed), and 202, boarded up from without
        and broken open from within; a desk behind 201 from which the tank was watched.
  - Roof Deck (walk Y=13): perimeter catwalk_railing, rooftop HVAC, comms_antenna, transit_case.
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from nbt_writer import StructureBuilder, THEMES, loot_marks  # noqa: E402
from room_plans import MEDICAL, lamps, lay, partition, put, spill  # noqa: E402

SX, SY, SZ = 36, 19, 34
PLASTER, BARE = "apoc_facility:town_plaster_white", "apoc_facility:town_plaster_white_worn"
SKIRTING = "apoc_facility:town_wood_siding"
TILE_FOOT, TILE = "apoc_facility:hospital_dado_tile", "apoc_facility:clinical_tile"
OUT_DIR = Path(__file__).resolve().parents[2] / "apoc-facility/src/main/resources/data/apoc_facility/structure/quarantined_building"


def mats(b: StructureBuilder, x0: int, y: int, z0: int, x1: int, z1: int) -> None:
    """Tatami, two mats one way and two the other."""
    for z in range(z0, z1 + 1):
        for x in range(x0, x1 + 1):
            b.set(x, y, z, "apoc_facility:tatami", {"facing": "north" if (x // 2 + z // 2) % 2 else "east"})


def age(b: StructureBuilder, spots: list[tuple[int, int, int, int, int, int]]) -> None:
    """Patches where the plaster has come off, each a box; only plaster is touched."""
    for x0, y0, z0, x1, y1, z1 in spots:
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                for x in range(x0, x1 + 1):
                    if b.get(x, y, z)[0] == PLASTER:
                        b.set(x, y, z, BARE)


def ground_floor(b: StructureBuilder, planks: str, concrete: str) -> None:
    """What the health office made of the ground floor, and what it left as it found it."""
    y = 2
    # A dropped ceiling over the rooms the office fitted out
    b.fill(9, 6, 14, 26, 6, 22, "apoc_facility:acoustic_ceiling_tile")
    # Lobby: one queue, one counter, and nobody let past it
    lay(b, 15, y, 14, """
        ..q...
        ......
        ......
        ......
        .....k
        .q..R.
        e.....
        .....P
        B....W
    """, {**MEDICAL, "k": "folding_chair west", "R": "reception_counter west", "P": "planter west", "W": "water_dispenser_military north",
          "q": "retractable_belt_post north"})
    put(b, 19, y + 1, 19, "paper_box_stack west", floor=False)
    put(b, 15, y, 21, "waiting_bench east")
    put(b, 16, y, 18, "scattered_papers east")
    put(b, 16, y + 1, 14, "military_bulletin_board south", floor=False)
    put(b, 20, y + 1, 20, "quarantine_notice_board west", floor=False)
    # Sampling lab: swabs in at the door, tubes along the wall
    lay(b, 9, y, 15, """
        .....
        I....
        C..;.
        T...B
        T....
        T...p
        .....
    """, {**MEDICAL, "I": "bio_incubator east state=on", "C": "cryo_dewar east", "T": "reception_counter east", "p": "paper_box_stack west"})
    for z, what in ((18, "lab_microscope_set east"), (19, "rugged_terminal east state=off"), (20, "lab_centrifuge east")):
        put(b, 9, y + 1, z, what, floor=False)
    put(b, 10, y, 19, "swivel_chair west")
    put(b, 11, y, 22, "cryo_dewar north")
    put(b, 12, y + 1, 22, "xray_lightbox north state=on", floor=False)
    # Triage ward: beds against the windows, and a futon from upstairs when the beds ran out
    partition(b, 22, 13, 23, 13, y, 5, TILE_FOOT, TILE)
    partition(b, 26, 13, 26, 13, y, 5, TILE_FOOT, TILE)
    lay(b, 22, y, 17, """
        F...i
        ....>
        .;...
        e..--
        ....>
        ....m
    """, {**MEDICAL, "F": "futon north", "m": "vital_monitor north state=off"})
    spill(b, y, [(24, 19, 2), (24, 21, 1)])
    # The stairs' hall is still the block's own: its meters, its bicycle, its notices
    b.fill(19, 1, 7, 26, 1, 12, concrete)
    for x in (19, 20, 21):
        put(b, x, y + 1, 7, "electric_meter south", floor=False)
    put(b, 22, y, 7, "bicycle south")
    put(b, 23, y, 12, "body_bag east")
    put(b, 21, y, 12, "caution_a_frame south")
    put(b, 19, y, 9, "scattered_papers south")
    put(b, 22, y + 1, 12, "wall_vent north", floor=False)
    lamps(b, 5, [(22, 8, "broken")], "industrial_lamp")
    # The ground-floor flat: four who had been near a case, on the mats, for as long as it took
    b.fill(8, y, 7, 8, 5, 12, PLASTER)
    b.fill(9, y, 6, 17, 5, 6, PLASTER)
    for x in (11, 12):
        b.fill(x, y + 1, 6, x, y + 2, 6, "minecraft:glass_pane")
    b.fill(9, 1, 7, 18, 1, 12, planks)
    mats(b, 9, 1, 7, 16, 10)
    for z in range(7, 11):
        put(b, 18, y, z, "shoji_screen west")
        put(b, 18, y + 1, z, "shoji_screen west", floor=False)
    partition(b, 18, 7, 18, 12, y + 2, 5, PLASTER, PLASTER)
    lay(b, 9, y, 7, """
        ........p
        F.F.F.F.j
        ........,
        t...lc...
        .........
        ....SKHK.
    """, {**MEDICAL, "F": "futon south", "p": "paper_box_stack south", "j": "water_jerrycan west", "t": "tv_old east", "l": "low_table north",
          "c": "floor_cushion west", "S": "kitchen_sink north", "K": "kitchen_counter north", "H": "kitchen_stove north"})
    put(b, 14, y, 9, "floor_cushion south")
    put(b, 14, y + 1, 12, "water_jerrycan north", floor=False)
    age(b, [(13, 3, 6, 15, 5, 6), (8, 2, 9, 8, 3, 11), (18, 4, 9, 18, 5, 12)])


def upper_floor(b: StructureBuilder, planks: str) -> None:
    """The landing, and the two flats that were sealed."""
    y = 8
    for x0, z0, x1, z1 in ((17, 6, 27, 6), (27, 6, 27, 23), (8, 23, 27, 23), (8, 14, 8, 23)):
        for z in range(z0, z1 + 1):
            for x in range(x0, x1 + 1):
                for up in range(4):
                    if b.get(x, y + up, z)[0] in (TILE, TILE_FOOT):
                        b.set(x, y + up, z, PLASTER if up else SKIRTING)
    b.fill(9, 7, 14, 26, 7, 22, planks)
    # The landing: suits by the stairs, and a rail so that nobody in one walks into the well
    for x in range(20, 24):
        put(b, x, y, 9, "catwalk_railing north")
    lay(b, 17, y, 7, """
        .hhhBa.
    """, {**MEDICAL, "h": "hazmat_rack south", "a": "autoclave_sterilizer south"})
    put(b, 17, y, 7, "pharmacy_glass_cabinet south condition=stocked", loot_marks(base=20))          # Unlocked #9
    put(b, 17, y, 13, "crate_stack")
    put(b, 17, y, 12, "paper_box_stack east")
    put(b, 18, y, 9, "scattered_papers west")
    # The passage: a curtain, a door on each hand, and what was carried out this far
    partition(b, 20, 13, 26, 13, y, 11, SKIRTING, PLASTER)
    partition(b, 20, 14, 20, 22, y, 11, SKIRTING, PLASTER)
    b.fill(17, y, 14, 17, y, 22, SKIRTING)
    b.fill(17, y + 1, 14, 17, 11, 22, PLASTER)
    partition(b, 18, 14, 19, 14, y + 2, 11, PLASTER, PLASTER)
    for x in (18, 19):
        for up in (0, 1):
            put(b, x, y + up, 14, "quarantine_strip_curtain south", floor=False)
    b.place_door(17, y, 17, "apoc_facility:apartment_door", "west", hinge="left")
    put(b, 19, y, 21, "body_bag north")
    put(b, 18, y, 20, "scattered_papers north")
    put(b, 18, y + 1, 22, "quarantine_notice_board north", floor=False)
    lamps(b, 11, [(18, 9, "on"), (19, 18, "broken")])

    # Flat 201: the mats became a theatre. The family's chest of drawers stayed where it was
    b.fill(9, y, 15, 14, y, 15, SKIRTING)
    b.fill(9, y + 1, 15, 14, 11, 15, PLASTER)
    mats(b, 9, 7, 17, 14, 22)
    b.place_military_bed(11, y, 22, "south")  # Fallback swapped to apoc_medical:folding_surgery_bed via other_mods
    put(b, 10, y, 16, "locker south", loot_marks(base=20))                                           # Unlocked #6
    put(b, 9, y, 18, "tansu east", loot_marks(base=18))                                              # Unlocked #7
    put(b, 16, y, 22, "ration_box north", loot_marks(base=15))                                       # Unlocked #8
    lay(b, 9, y, 16, """
        p.......
        ........
        ........
        t.......
        ...*....
        .f......
        .M.il.j.
    """, {**MEDICAL, "p": "paper_box_stack east", "t": "tv_old east", "f": "biohazard_bin east", "M": "vital_monitor north state=on",
          "i": "iv_stand north", "l": "low_table north", "j": "water_jerrycan north"})
    put(b, 13, y + 1, 22, "lab_microscope_set north", floor=False)
    spill(b, y, [(12, 21, 3), (11, 19, 2), (13, 20, 1), (15, 17, 1)])
    lamps(b, 11, [(11, 20)], "surgical_lamp", "south")
    lamps(b, 11, [(14, 18, "on")])
    # Behind it, the desk from which the tank was watched
    put(b, 9, y, 14, "office_desk east + crt_monitor east")
    put(b, 10, y, 14, "swivel_chair west")
    put(b, 11, y, 14, "scattered_papers west")
    put(b, 14, y, 14, "scattered_papers north")
    lamps(b, 11, [(11, 14, "broken")])

    # Flat 202: planks across the door from the passage's side, and the door on the floor on this side
    for up in (0, 1):
        b.set(20, y + up, 16, "minecraft:air")
    put(b, 19, y, 17, "wood_debris east")
    put(b, 21, y, 15, "fallen_door east")
    mats(b, 21, 7, 17, 26, 22)
    put(b, 21, y, 22, "first_aid_kit north", loot_marks(base=18))                                    # Unlocked #10
    lay(b, 21, y, 14, """
        pKSKHK
        ......
        ......
        .....F
        ......
        .....,
        .....t
        ..>l<.
        ...^.p
    """, {"p": "paper_box_stack south", "K": "kitchen_counter south", "S": "kitchen_sink south", "H": "kitchen_stove south",
          "F": "futon north", "t": "tv_old west", "l": "low_table north", ">": "floor_cushion east", "<": "floor_cushion west",
          "^": "floor_cushion north", ",": "scattered_papers east"})
    put(b, 24, y + 1, 14, "water_jerrycan south", floor=False)
    put(b, 21, y, 19, "futon north")
    lamps(b, 11, [(24, 16, "on")])
    age(b, [(19, 9, 6, 22, 10, 6), (27, 9, 8, 27, 11, 11), (22, 10, 13, 24, 11, 13), (27, 9, 21, 27, 11, 23), (20, 9, 19, 20, 10, 22),
            (8, 10, 17, 8, 11, 19), (10, 9, 23, 10, 11, 23), (13, 9, 23, 15, 10, 23), (11, 9, 15, 13, 11, 15), (17, 10, 18, 17, 11, 21),
            (17, 9, 14, 17, 9, 16)])
    # Spawn markers #2 and #3 left as air at (13, 8, 17) and (23, 8, 18)


def roof(b: StructureBuilder) -> None:
    """The one place with air: washing, a bed for warm nights, and a watch on the street."""
    y = 13
    for x, z in ((15, 9), (15, 11), (12, 9)):
        put(b, x, y, z, "laundry_rack east")
    put(b, 22, y, 20, "rooftop_water_tank south")
    put(b, 10, y, 21, "ac_outdoor_unit north")
    put(b, 11, y, 21, "ac_outdoor_unit north")
    put(b, 17, y, 21, "roof_vent south")
    put(b, 25, y, 17, "tv_antenna south")
    put(b, 11, y, 17, "sleeping_bag south")
    put(b, 13, y, 17, "paper_box_stack south")
    put(b, 14, y, 18, "floor_cushion west")
    put(b, 12, y, 20, "low_table north")
    put(b, 24, y, 22, "sandbag south")
    put(b, 25, y, 22, "sandbag south")
    put(b, 21, y, 15, "crate_stack")
    put(b, 18, y, 17, "scattered_papers east")


def build_variant(variant: str) -> StructureBuilder:
    t = THEMES[variant]
    b = StructureBuilder(SX, SY, SZ)

    # --- 1. Terrain-blended yard clearing & ground apron (Y=0) ---------------------------------------------------------
    b.clear_air(2, 1, 2, 33, 18, 32)
    for z in range(2, 32):
        for x in range(2, 33):
            ax = abs(x - 17.5) / 16.0
            az = abs(z - 17.0) / 15.0
            if ax + az <= 1.84:
                tile = t["gravel"] if (x + z) % 6 == 0 else (t["path_edge"] if ax > 0.84 or az > 0.84 else t["path_main"])
                b.set(x, 0, z, tile)
    b.fill(15, 0, 24, 20, 0, 32, "minecraft:gray_concrete")
    b.fill(16, 0, 33, 19, 0, 33, t["path_main"])
    b.clear_air(15, 1, 33, 20, 6, 33)

    # --- 2. Inner 2-Story Building Shell (X=8..27, Z=6..23; 1F walk=2, 2F walk=8, Roof walk=13) ----------------------
    b.fill(8, 0, 6, 27, 1, 23, t["wall_accent"])
    b.fill(9, 1, 7, 26, 1, 22, "apoc_facility:clinical_tile")
    b.fill(9, 1, 13, 13, 1, 22, "apoc_facility:cleanroom_floor_tile")

    # 1F walls (Y=2..5)
    for y in range(2, 6):
        wb = "apoc_facility:hospital_dado_tile" if y == 2 else "apoc_facility:clinical_tile"
        b.fill(8, y, 6, 27, y, 6, wb)
        b.fill(8, y, 23, 27, y, 23, wb)
        b.fill(8, y, 6, 8, y, 23, wb)
        b.fill(27, y, 6, 27, y, 23, wb)

    # 2F floor deck (Y=6..7 flush with 2F vault bottom Y=6..7)
    b.fill(8, 6, 6, 27, 7, 23, t["wall_accent"])
    b.fill(9, 7, 7, 26, 7, 22, "apoc_facility:clinical_tile")

    # 2F walls (Y=8..11) & Roof slab (Y=12)
    for y in range(8, 12):
        wb = "apoc_facility:hospital_dado_tile" if y == 8 else "apoc_facility:clinical_tile"
        b.fill(8, y, 6, 27, y, 6, wb)
        b.fill(8, y, 23, 27, y, 23, wb)
        b.fill(8, y, 6, 8, y, 23, wb)
        b.fill(27, y, 6, 27, y, 23, wb)
    b.fill(8, 12, 6, 27, 12, 23, t["wall_accent"])

    # Corner structural columns (Y=2..12)
    for px, pz in ((8, 6), (27, 6), (8, 23), (27, 23)):
        b.fill(px, 2, pz, px, 12, pz, t["wall_accent"])

    # Inner building glass windows (behind outer yellow tarp shroud)
    for wx in (11, 12, 23, 24):
        b.fill(wx, 3, 23, wx, 4, 23, "minecraft:glass_pane")
        b.fill(wx, 9, 23, wx, 10, 23, "minecraft:glass_pane")
        b.fill(wx, 3, 6, wx, 4, 6, "minecraft:glass_pane")
        b.fill(wx, 9, 6, wx, 10, 6, "minecraft:glass_pane")
    for wz in (16, 17, 19, 20):
        b.fill(8, 3, wz, 8, 4, wz, "minecraft:glass_pane")
        b.fill(27, 3, wz, 27, 4, wz, "minecraft:glass_pane")
        b.fill(8, 9, wz, 8, 10, wz, "minecraft:glass_pane")
        b.fill(27, 9, wz, 27, 10, wz, "minecraft:glass_pane")

    # --- 3. Yellow Containment Tarp Shroud (X=7/28, Z=5/24) & Steel Scaffolding Cage (X=6/29, Z=4/25) ----------------
    # Tarp walls covering all 4 building faces (Y=1..12)
    for x in range(7, 29):
        b.fill(x, 1, 5, x, 12, 5, "apoc_facility:quarantine_tarp", {"facing": "north", "open": "false"})
        b.fill(x, 1, 24, x, 12, 24, "apoc_facility:quarantine_tarp", {"facing": "south", "open": "false"})
    for z in range(6, 24):
        b.fill(7, 1, z, 7, 12, z, "apoc_facility:quarantine_tarp", {"facing": "west", "open": "false"})
        b.fill(28, 1, z, 28, 12, z, "apoc_facility:quarantine_tarp", {"facing": "east", "open": "false"})

    # Biohazard banner bands on 2F facades
    for bx in (10, 11, 12, 23, 24, 25):
        b.set(bx, 9, 24, "apoc_facility:biohazard_banner_tarp", {"facing": "south"})
        b.set(bx, 9, 5, "apoc_facility:biohazard_banner_tarp", {"facing": "north"})
    for bz in (9, 10, 19, 20):
        b.set(7, 9, bz, "apoc_facility:biohazard_banner_tarp", {"facing": "west"})
        b.set(28, 9, bz, "apoc_facility:biohazard_banner_tarp", {"facing": "east"})

    # Outer galvanized steel scaffolding towers + catwalk rings (Y=1..13)
    for sx in (6, 10, 14, 21, 25, 29):
        b.fill(sx, 1, 4, sx, 13, 4, "apoc_facility:steel_scaffolding")
        if sx not in (14, 21):
            b.fill(sx, 1, 25, sx, 13, 25, "apoc_facility:steel_scaffolding")
    for sz in (8, 13, 17, 21):
        b.fill(6, 1, sz, 6, 13, sz, "apoc_facility:steel_scaffolding")
        b.fill(29, 1, sz, 29, 13, sz, "apoc_facility:steel_scaffolding")
    # Horizontal scaffolding work platforms at Y=7 and Y=12 on West/East faces
    for wy in (7, 12):
        b.fill(6, wy, 4, 6, wy, 25, "apoc_facility:steel_scaffolding")
        b.fill(29, wy, 4, 29, wy, 25, "apoc_facility:steel_scaffolding")
        b.fill(6, wy, 4, 29, wy, 4, "apoc_facility:steel_scaffolding")

    # --- 4. South Decontamination Tunnel & Negative-Pressure Exterior Yard (Z=24..31) ---------------------------------
    b.fill(15, 0, 24, 20, 0, 30, t["wall_accent"])
    b.fill(16, 1, 24, 19, 1, 30, "apoc_facility:cleanroom_floor_tile")
    for step_x in (17, 18):
        b.set(step_x, 1, 31, t["stairs"], {"facing": "north", "half": "bottom", "shape": "straight"})

    # Tunnel enclosure & strip curtains / spray arches (pierces Z=24 tarp into 1F X=17..18)
    b.clear_air(16, 2, 24, 19, 4, 30)
    b.clear_air(17, 2, 23, 18, 3, 23)
    b.place_double_swing_door(17, 2, 23, "north")

    for tx in (15, 20):
        for tz in (25, 28, 30):
            b.fill(tx, 1, tz, tx, 4, tz, "apoc_facility:steel_scaffolding")
        for tz in (26, 27, 29):
            b.fill(tx, 2, tz, tx, 4, tz, "apoc_facility:quarantine_tarp",
                   {"facing": "west" if tx == 15 else "east", "open": "false"})
    b.fill(15, 5, 24, 20, 5, 30, "apoc_facility:quarantine_tarp_roof", {"facing": "south"})
    b.fill(16, 4, 30, 19, 4, 30, "apoc_facility:biohazard_banner_tarp", {"facing": "south"})
    for cz in (25, 30):
        b.fill(17, 2, cz, 18, 3, cz, "apoc_facility:quarantine_strip_curtain", {"facing": "south"})
    for dz in (26, 28):
        b.fill(17, 2, dz, 18, 2, dz, "apoc_facility:decon_shower_frame", {"facing": "south"})

    # Sturdy entry piers with wayfinding & notice board
    b.fill(14, 1, 30, 14, 4, 30, t["wall_accent"])
    b.fill(21, 1, 30, 21, 4, 30, t["wall_accent"])
    b.set(14, 3, 31, "apoc_facility:quarantine_notice_board", {"facing": "south"})
    b.set(21, 3, 31, "apoc_facility:hospital_wayfinding_sign", {"facing": "south", "symbol": "biohazard"})
    b.set(16, 1, 31, "apoc_facility:retractable_belt_post", {"facing": "east"})
    b.set(19, 1, 31, "apoc_facility:retractable_belt_post", {"facing": "west"})
    b.set(15, 1, 32, "apoc_facility:caution_a_frame", {"facing": "south"})

    # Dual exterior HEPA air scrubbers hooked into the yellow tarp via vent_duct
    b.set(13, 1, 27, "apoc_facility:hepa_air_scrubber", {"facing": "west", "state": "on"})
    b.set(14, 1, 27, "apoc_facility:vent_duct", {"facing": "east"})
    b.set(22, 1, 27, "apoc_facility:hepa_air_scrubber", {"facing": "east", "state": "on"})
    b.set(21, 1, 27, "apoc_facility:vent_duct", {"facing": "west"})

    # Exterior generator pad, floodlights, casualties & Unlocked Container #1
    b.fill(2, 0, 10, 4, 0, 14, t["wall_accent"])
    b.set(3, 1, 12, "apoc_facility:field_generator", {"facing": "west", "state": "off"})
    b.set(3, 1, 10, "apoc_facility:fuel_jerrycan", {"facing": "west"})
    b.assert_generator_clearance(3, 1, 12, "west")
    b.set(10, 1, 28, "apoc_facility:floodlight", {"facing": "north", "state": "on"})
    b.set(26, 1, 28, "apoc_facility:floodlight", {"facing": "north", "state": "on"})
    b.set(23, 1, 29, "apoc_facility:wheeled_gurney", {"facing": "west"})
    b.set(25, 1, 29, "apoc_facility:body_bag", {"facing": "north"})
    b.set(26, 1, 29, "apoc_facility:body_bag", {"facing": "north"})
    b.set(24, 1, 27, "apoc_facility:first_aid_kit", {"facing": "north"}, loot_marks(base=15))  # Unlocked #1
    b.set(24, 1, 28, "apoc_facility:blood_decal", {"amount": "2"})
    b.set(25, 1, 28, "apoc_facility:blood_decal", {"amount": "3"})

    # --- 5. 1F Interior (walk Y=2..5): Lobby, Rapid Lab, Triage Ward & Stairwell to 2F ------------------------------
    for y in range(2, 6):
        wb = "apoc_facility:hospital_dado_tile" if y == 2 else "apoc_facility:clinical_tile"
        b.fill(14, y, 13, 14, y, 22, wb)
        b.fill(21, y, 13, 21, y, 22, wb)
        b.fill(9, y, 13, 18, y, 13, wb)
    b.clear_air(14, 2, 16, 14, 3, 16)
    b.place_door(14, 2, 16, "apoc_facility:hospital_swing_door", "west", hinge="left")
    b.clear_air(21, 2, 16, 21, 3, 16)
    b.place_door(21, 2, 16, "apoc_facility:hospital_swing_door", "east", hinge="left")

    # 1F Reception Lobby (X=15..20, Z=14..22)
    b.set(19, 2, 18, "apoc_facility:reception_counter", {"facing": "west"})
    b.set(19, 3, 18, "apoc_facility:rugged_terminal", {"facing": "east", "state": "on"})
    b.set(15, 2, 18, "apoc_facility:wheelchair", {"facing": "east"})
    b.set(20, 2, 14, "apoc_facility:medical_file_cabinet", {"facing": "south"}, loot_marks(base=16))  # Unlocked #2
    b.set(17, 5, 18, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})

    # 1F West Rapid Sampling Lab (X=9..13, Z=14..22)
    b.set(9, 2, 14, "apoc_facility:biosafety_cabinet", {"facing": "south", "state": "on"})
    b.set(10, 2, 14, "apoc_facility:reception_counter", {"facing": "south"})
    b.set(11, 2, 14, "apoc_facility:reception_counter", {"facing": "south"})
    b.set(10, 3, 14, "apoc_facility:lab_microscope_set", {"facing": "south"})
    b.set(11, 3, 14, "apoc_facility:lab_centrifuge", {"facing": "south"})
    b.set(11, 2, 15, "apoc_facility:folding_chair", {"facing": "north"})
    b.set(9, 2, 22, "apoc_facility:scrub_sink", {"facing": "north"})
    b.set(13, 2, 22, "apoc_facility:pharmacy_glass_cabinet", {"facing": "north", "condition": "stocked"},
          loot_marks(base=18))                                                                        # Unlocked #3
    b.set(11, 5, 18, "apoc_facility:cleanroom_light_panel", {"facing": "north", "state": "on"})

    # 1F East Triage Ward (X=22..26, Z=14..22)
    b.set(22, 2, 22, "apoc_facility:crash_cart", {"facing": "north"}, loot_marks(base=18))           # Unlocked #4
    b.set(26, 2, 14, "apoc_facility:medicine_cabinet", {"facing": "west"}, loot_marks(base=18))       # Unlocked #5
    b.set(24, 5, 18, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
    # Spawn marker #1 left as air at (24, 2, 15)

    # Interior stairwell 1F -> 2F (X=20..25, Z=10; climbs West from (25,2,10) to (20,7,10) -> landing (19,7,10))
    b.clear_air(20, 2, 10, 25, 11, 10)
    b.clear_air(19, 2, 8, 19, 5, 11)
    b.clear_air(18, 8, 9, 19, 11, 11)
    for s in range(6):
        sx = 25 - s
        sy = 2 + s
        if sy > 2:
            b.fill(sx, 2, 10, sx, sy - 1, 10, t["wall_accent"])
        b.set(sx, sy, 10, t["stairs"], {"facing": "west", "half": "bottom", "shape": "straight"})
    b.set(16, 5, 9, "apoc_facility:industrial_lamp", {"facing": "south", "state": "on"})

    ground_floor(b, t["planks"], t["wall_accent"])

    # --- 6. 2F Interior (walk Y=8..11): Rare Locked Isolation Room & Open Containment Apartments --------------------
    # 1 rare 6-sided 2-layer vault (X=9..16, Y=6..12, Z=7..13; interior X=11..14, Y=8..10, Z=9..11)
    # 70% converted to ordinary room with spruce/acacia door by plain_doors processor!
    b.build_locked_vault(9, 6, 7, 16, 12, 13)
    b.set(12, 9, 13, "apoc_facility:reinforced_viewport", {"facing": "south"})
    b.set(12, 9, 12, "apoc_facility:reinforced_viewport", {"facing": "south"})
    b.clear_air(16, 8, 10, 16, 9, 10)
    b.set(15, 8, 9, "apoc_facility:reinforced_door_frame")
    b.set(15, 9, 9, "apoc_facility:reinforced_door_frame")
    b.set(15, 8, 11, "apoc_facility:reinforced_door_frame")
    b.set(15, 9, 11, "apoc_facility:reinforced_door_frame")
    b.set(15, 10, 10, "apoc_facility:reinforced_door_frame")
    b.place_door(15, 8, 10, "apoc_facility:armory_grate_door", "east", hinge="left",
                 lock_categories=["apoc_facility:military_storage"], lock_mode="key")
    b.set(14, 9, 9, "apoc_facility:emergency_exit_button", {"facing": "west", "powered": "false"})
    b.set(12, 10, 10, "apoc_facility:cleanroom_light_panel", {"facing": "south", "state": "on"})
    b.place_specimen_tank(11, 8, 11, "east", state="on")
    b.set(11, 8, 9, "apoc_facility:medical_refrigerator", {"facing": "south"},
          loot_marks(base=26))                                 # Locked #1
    b.set(13, 8, 11, "apoc_facility:transit_case", {"facing": "north"},
          loot_marks(base=26))                                 # Locked #2

    upper_floor(b, t["planks"])

    # Interior stairwell 2F -> Roof (X=21..25, Z=12; climbs West from (25,8,12) to (21,12,12) -> landing (20,12,12))
    b.clear_air(21, 8, 12, 25, 16, 12)
    b.clear_air(20, 8, 12, 20, 11, 12)
    b.clear_air(20, 13, 12, 20, 16, 12)
    for s in range(5):
        sx = 25 - s
        sy = 8 + s
        if sy > 8:
            b.fill(sx, 8, 12, sx, sy - 1, 12, t["wall_accent"])
        b.set(sx, sy, 12, t["stairs"], {"facing": "west", "half": "bottom", "shape": "straight"})

    # --- 7. Penthouse Roof Deck (walk Y=13) ---------------------------------------------------------------------------
    b.add_roof_railing(8, 13, 6, 27, 23, t["wall_accent"])
    # Guard railings around 2F->Roof stair hatch (X=21..25, Z=12), open at West exit X=20
    for rx in range(21, 26):
        b.set(rx, 13, 11, "apoc_facility:catwalk_railing", {"facing": "north"})
        b.set(rx, 13, 13, "apoc_facility:catwalk_railing", {"facing": "south"})
    b.set(26, 13, 12, "apoc_facility:catwalk_railing", {"facing": "east"})

    b.set(18, 13, 9, "apoc_facility:hepa_air_scrubber", {"facing": "south", "state": "on"})
    b.set(19, 13, 9, "apoc_facility:vent_duct", {"facing": "east"})
    b.set(24, 13, 8, "apoc_facility:comms_antenna", {"facing": "south"})
    b.set(12, 13, 17, "apoc_facility:transit_case", {"facing": "south"}, loot_marks(base=22))         # Unlocked #11
    roof(b)

    # --- 8. Audit & Verify --------------------------------------------------------------------------------------------
    b.audit(
        locked_seeds=[(12, 8, 10)],
        entrance_seed=(17, 1, 32),
        unlocked_targets=[
            (17, 2, 27),   # Inside decon shower tunnel
            (17, 2, 18),   # 1F lobby
            (11, 2, 11), (25, 2, 8), (25, 8, 8), (15, 8, 20),  # Where a nest may sit (nest_marker, quarantined_building_nest)
            (11, 2, 17),   # 1F rapid sampling lab
            (24, 2, 15),   # 1F triage ward (spawn_marker #1)
            (17, 8, 10),   # 2F outside rare isolation vault door
            (13, 8, 17),   # 2F SW apartment by surgery bed fallback (spawn_marker #2)
            (23, 8, 18),   # 2F SE hazmat wing (spawn_marker #3)
            (2, 1, 12),    # Outside West generator
            (15, 13, 18),  # Flat roof deck by transit case
        ],
        allow_weapons=False,
    )
    return b


def main() -> None:
    for variant in ("woodland", "desert"):
        builder = build_variant(variant)
        builder.write_nbt(OUT_DIR / f"{variant}.nbt")
    print("Quarantined building woodland & desert variants audited and written.")


if __name__ == "__main__":
    main()
