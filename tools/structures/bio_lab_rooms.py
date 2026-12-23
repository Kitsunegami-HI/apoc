"""What stands in the bio-lab's rooms (build_bio_lab.py makes the walls, stairs and vaults first).

Above ground a clinic that never saw a patient. Below it the clean tier: suits, showers, sequencing, microscopes, a bed with
straps, and past a torn airlock the rooms they kept people in. Below that the gallery, where the guards made their stand
between the tanks and the stairs.
"""
from __future__ import annotations

from jigsaw_writer import VoxelWorld
from nbt_writer import loot_marks
from room_plans import MEDICAL, glaze, lamps, lay, partition, put, spill

FOOT, WALL, FLOOR = "apoc_facility:cleanroom_dado_panel", "apoc_facility:cleanroom_wall_panel", "apoc_facility:cleanroom_floor_tile"
LAB = {
    **MEDICAL,
    "R": "reception_counter north", "U": "reception_counter south", "h": "swivel_chair north", "H": "swivel_chair south",
    "S": "scrub_sink south", "I": "bio_incubator south state=on", "C": "biosafety_cabinet south state=on",
    "z": "hazmat_rack south", "Z": "hazmat_rack north", "x": "hepa_air_scrubber north state=on", "y": "hepa_air_scrubber north state=off",
    "K": "crate_stack", "k": "paper_box_stack north", "D": "cryo_dewar south",
}


def panel_the_rock(w: VoxelWorld) -> None:
    """Bare rock that shows in a room below ground is faced with panels, the lowest course with the dado."""
    rock = [at for at, (name, _, _) in w.cells.items() if name == "minecraft:stone" and at[1] < -2]
    for x, y, z in rock:
        if any(w.get(x + dx, y + dy, z + dz)[0] == "minecraft:air" for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))):
            w.set(x, y, z, FLOOR if w.get(x, y + 1, z)[0] == "minecraft:air" else FOOT if y in (-10, -26) else WALL)


def cover_clinic(w: VoxelWorld) -> None:
    """The clinic on top (X=7..18, Z=6..19), and behind its airlock the room where they changed (X=20..23)."""
    y = 2
    lay(w, 7, y, 6, """
        i^|m^|...S..
        ............
        ............
        B...........
        ............
        ............
        e...........
        e...........
        e...........
        ............
        ............
        ...P........
        ...P.....w..
        k..P.....nnn
    """, {**LAB, "P": "reception_counter east", "k": "planter north"})
    put(w, 14, y, 6, "pharmacy_glass_cabinet south condition=stocked", loot_marks(base=18))             # Unlocked #3
    put(w, 13, y, 6, "crash_cart south", loot_marks(base=16))                                           # Unlocked #4
    put(w, 17, y, 6, "steel_wardrobe south", loot_marks(base=16))                                       # Unlocked #5
    put(w, 7, y, 17, "medical_file_cabinet east", loot_marks(base=16))                                  # Unlocked #2
    put(w, 10, y + 1, 18, "rugged_terminal west state=on")
    put(w, 10, y + 1, 19, "paper_box_stack east")
    put(w, 9, y, 18, "swivel_chair east")
    put(w, 7, y, 18, "photocopier east")
    put(w, 9, y, 16, "scattered_papers north")
    put(w, 18, y, 11, "sandbag west layers=2 damaged=false")
    put(w, 18, y, 12, "sandbag west layers=2 damaged=false")
    put(w, 17, y, 10, "crate_stack")
    put(w, 18, y, 9, "wheeled_gurney north")
    put(w, 16, y, 17, "body_bag east")
    put(w, 7, y + 2, 11, "quarantine_notice_board east", floor=False)
    put(w, 11, y + 2, 19, "bunker_wall_clock north state=broken", floor=False)
    lamps(w, 5, [(10, 9, "broken"), (14, 16)])
    spill(w, y, [(15, 14, 1), (16, 15, 2), (15, 16, 2), (12, 9, 1)])

    lay(w, 20, y, 6, """
        zzzz
        ....
        ....
        s...
        s...
        ....
        ...c
    """, {**LAB, "s": "waiting_bench east", "c": "clothing_rack west"})
    put(w, 23, y, 9, "biohazard_bin west")
    put(w, 23, y, 14, "hepa_air_scrubber west state=broken")
    lamps(w, 5, [(21, 9)])
    for x, z, spec in ((18, 28, "body_bag east"), (24, 24, "crate_stack"), (12, 27, "traffic_cone"), (17, 27, "traffic_cone"), (11, 26, "body_bag north"), (23, 24, "folding_table south"),
                       (22, 24, "water_jerrycan south"), (26, 23, "biohazard_bin west")):
        put(w, x, 1, z, spec)


def clean_tier(w: VoxelWorld) -> None:
    """B1 (walk Y=-10)."""
    y, top = -10, -6

    # Decontamination (X=8..24, Z=22..26): suits at the end, showers, then the strip curtain
    lay(w, 8, y, 22, """
        BSSS......A..x...
        e................
        e...............,
        e................
        cZZZZ............
    """, {**LAB, "c": "clothing_rack north", "A": "autoclave_sterilizer south"})
    put(w, 20, y, 25, "body_bag north")
    lamps(w, top, [(11, 24), (16, 24, "broken"), (19, 24)])
    spill(w, y, [(19, 24, 2), (20, 24, 3), (22, 24, 1)])

    # The guard at the foot of the stairs (X=18..26, Z=27..30)
    lay(w, 18, y, 27, """
        K........
        .........
        k.....h..
        K...KTTT.
    """, {**LAB, "h": "swivel_chair south", "T": "cctv_console north", "s": "sandbag west layers=2 damaged=false"})
    put(w, 26, y, 30, "server_rack west state=on")
    put(w, 26, y, 27, "sandbag east layers=2 damaged=true")
    put(w, 18, y + 2, 29, "military_bulletin_board east", floor=False)
    put(w, 23, y + 2, 30, "military_sign north symbol=restricted", floor=False)
    put(w, 24, y, 28, "scattered_papers north")
    lamps(w, top, [(23, 28)])
    spill(w, y, [(22, 28, 2)])

    # Where the halls cross (X=27..39, Z=22..26)
    for x, z, spec in ((28, 23, "wheeled_gurney east"), (30, 26, "sandbag south layers=2 damaged=true"), (31, 26, "sandbag south layers=2 damaged=false"), (34, 26, "sandbag south layers=2 damaged=true"),
                       (35, 26, "sandbag south layers=1 damaged=true"), (37, 22, "planter west"), (36, 24, "scattered_papers east"), (39, 26, "biohazard_bin north"), (28, 26, "crate_stack")):
        put(w, x, y, z, spec)
    lamps(w, top, [(32, 24, "broken"), (37, 24)])
    spill(w, y, [(32, 26, 3), (33, 27, 3), (33, 25, 1), (32, 28, 2)])

    # Sequencing (X=27..37, Z=8..20), behind glass
    partition(w, 27, 21, 37, 21, y, top, FOOT, WALL)
    glaze(w, [(x, 21) for x in (28, 29, 30, 31, 36)], y + 1, y + 2, gone=((36, 21),))
    w.clear_air(33, y, 21, 34, y + 2, 21)
    w.place_airlock_2x3(33, y, 21, "north")
    lay(w, 27, y, 8, """
        rrrr..CCCID
        ...........
        ...........
        ..HH.H....c
        ..UUUUUU..c
        ..RRRRRR..c
        q.h..h.h...
        q..........
        ...H..H....
        ..UUUUUU...
        ..RRRRRR..x
        q..h.......
        qk........B
    """, {**LAB, "r": "server_rack south state=on", "c": "pharmacy_glass_cabinet west condition=empty", "q": "bio_incubator east state=off"})
    w.set(29, y, 8, "apoc_facility:server_rack", {"facing": "south", "state": "broken"})
    for x, z, spec in ((29, 12, "rugged_terminal south state=on"), (31, 12, "lab_centrifuge south"), (33, 12, "lab_microscope_set south"), (30, 13, "lab_microscope_set north"), (33, 13, "paper_box_stack north"),
                       (34, 13, "rugged_terminal north state=broken"), (30, 17, "lab_microscope_set south"), (33, 17, "rugged_terminal south state=off"), (31, 18, "lab_centrifuge north"),
                       (34, 18, "lab_centrifuge north"), (29, 18, "paper_box_stack north")):
        put(w, x, y + 1, z, spec)
    for x, z, spec in ((31, 10, "scattered_papers north"), (33, 15, "body_bag east"), (36, 16, "broken_glass_debris west"), (29, 15, "scattered_papers east"), (31, 9, "ash_scorch_decal north")):
        put(w, x, y, z, spec)
    lamps(w, top, [(30, 10), (34, 14, "broken"), (31, 18)])
    spill(w, y, [(32, 15, 2), (34, 15, 2), (35, 19, 1), (34, 20, 1)])

    # The hall of suits (X=27..37, Z=27..44): out of the lab on one side, into the cells on the other
    lay(w, 27, y, 28, """
        ..........x
        ...........
        ..........K
        s.........K
        s...ee.....
        s...oo.....
        s..........
        ...........
        ...........
        ...........
        ..TT...G...
        ..T........
        ...........
        ...........
        .........b.
        B........by
    """, {**LAB, "s": "hazmat_rack east", "e": "waiting_bench north", "o": "waiting_bench south", "T": "folding_table south"})
    put(w, 29, y + 1, 38, "water_jerrycan south")
    put(w, 30, y + 1, 38, "paper_box_stack south")
    for x, z, spec in ((33, 40, "wheelchair south"), (30, 41, "scattered_papers west"), (35, 33, "medical_screen west"), (35, 34, "medical_screen west"), (28, 43, "cryo_dewar east"), (31, 36, "clothing_rack south")):
        put(w, x, y, z, spec)
    lamps(w, top, [(32, 31), (30, 37, "broken"), (34, 42, "broken")])
    spill(w, y, [(33, 30, 2), (32, 35, 1), (33, 38, 2), (32, 42, 3), (33, 43, 3), (31, 43, 2)])

    # The torn airlock (Z=45) and the cells (X=27..37, Z=46..55)
    partition(w, 27, 45, 37, 45, y, top, FOOT, WALL)
    w.clear_air(31, y, 45, 33, y + 2, 45)
    for up in (0, 1, 2):
        w.set(31, y + up, 45, "apoc_facility:quarantine_strip_curtain", {"facing": "north"})
    put(w, 32, y, 44, "fallen_door north")
    put(w, 34, y, 44, "concrete_rubble north size=medium")
    put(w, 30, y, 44, "broken_glass_debris north")
    put(w, 34, y + 3, 44, "emergency_beacon north state=on", floor=False)
    for z in (49, 53):
        partition(w, 27, z, 30, z, y, top, FOOT, WALL)
    partition(w, 34, 49, 37, 49, y, top, FOOT, WALL)
    for x, zs, door in ((30, (46, 47, 48), 47), (30, (50, 51, 52), 51), (30, (54, 55), 54), (34, (46, 47, 48), 47)):
        facing = "east" if x == 30 else "west"
        for z in zs:
            for up in (3, 4):
                w.set(x, y + up, z, WALL)
        glaze(w, [(x, z) for z in zs if z != door], y, y + 2, gone=((30, 52),))
        w.set(x, y + 2, door, WALL)
        w.place_door(x, y, door, "apoc_facility:heavy_bunker_door", facing)
    glaze(w, [(33, 50)], y, y + 2)
    lay(w, 27, y, 46, """
        t.......u.T
        ...........
        .........pc
        ...........
        c..........
        .p.........
        t..........
        ...........
        ...........
        t.......*..
    """, {**LAB, "t": "barracks_toilet east", "T": "barracks_toilet west", "u": "floor_cushion north", "p": "scattered_papers north", "c": "floor_cushion east"})
    put(w, 28, y, 48, "bunk west")
    put(w, 37, y, 47, "body_bag north")
    put(w, 28, y, 50, "bunk west")
    put(w, 28, y, 55, "body_bag east")
    put(w, 37, y, 50, "wood_debris west")
    put(w, 33, y, 48, "caution_a_frame south")
    put(w, 31, y, 55, "biohazard_bin north")
    lamps(w, top, [(28, 47), (28, 51, "broken"), (32, 50), (36, 47, "off"), (35, 53, "broken")])
    spill(w, y, [(32, 46, 3), (32, 47, 2), (32, 49, 2), (33, 53, 3), (32, 52, 2), (29, 51, 2), (28, 52, 3), (29, 54, 2), (35, 47, 1), (37, 55, 2)])

    # Microscopy and culture (X=7..25, Z=33..44)
    lay(w, 7, y, 33, """
        SII.UUUUU.UUUU.CCCB
        ...................
        D..................
        D..UUUUU...UUUU....
        ...RRRRR...RRRR...q
        ....h..h....h.....q
        x.................q
        ...................
        ...................
        ...................
        ................T..
        ................T..
    """, {**LAB, "D": "cryo_dewar east", "q": "pharmacy_glass_cabinet west condition=empty", "T": "folding_table west"})
    for x, z, spec in ((11, 33, "lab_microscope_set south"), (13, 33, "lab_microscope_set south"), (15, 33, "rugged_terminal south state=on"), (17, 33, "lab_centrifuge south"), (19, 33, "lab_centrifuge south"),
                       (10, 36, "lab_microscope_set south"), (12, 36, "paper_box_stack south"), (14, 36, "lab_microscope_set south"), (18, 36, "lab_centrifuge south"), (20, 36, "rugged_terminal south state=broken"),
                       (11, 37, "lab_centrifuge north"), (13, 37, "lab_microscope_set north"), (19, 37, "lab_microscope_set north"), (21, 37, "paper_box_stack north"), (23, 43, "water_jerrycan west")):
        put(w, x, y + 1, z, spec)
    put(w, 7, y, 43, "medical_refrigerator east", loot_marks(base=22))                                  # Unlocked #7
    for x, z, spec in ((8, 41, "wheeled_gurney east"), (12, 42, "scattered_papers north"), (16, 38, "broken_glass_debris west"), (13, 41, "swivel_chair east"), (15, 43, "crate_stack"), (14, 43, "crate_stack"),
                       (21, 41, "body_bag north"), (12, 34, "swivel_chair north"), (18, 34, "swivel_chair north")):
        put(w, x, y, z, spec)
    lamps(w, top, [(10, 36, "broken"), (15, 39), (21, 35)])
    spill(w, y, [(20, 42, 2), (21, 40, 1), (22, 40, 2), (24, 40, 2)])

    # Its office (X=17..25, Z=45..55)
    lay(w, 17, y, 45, """
        rrr......
        .........
        .........
        .........
        .........
        .........
        .........
        ...DDD...
        ...h.h...
        .........
        Pk.....BP
    """, {**LAB, "r": "steel_bookshelf south condition=empty", "D": "office_desk south", "h": "swivel_chair north", "P": "planter north"})
    put(w, 25, y, 48, "pharmacy_glass_cabinet west condition=stocked", loot_marks(base=22))             # Unlocked #8
    put(w, 25, y, 51, "medical_file_cabinet west", loot_marks(base=20))                                 # Unlocked #9
    put(w, 21, y, 55, "first_aid_kit north", loot_marks(base=20))                                       # Unlocked #10
    put(w, 20, y + 1, 52, "crt_monitor south")
    put(w, 22, y + 1, 52, "crt_monitor south")
    put(w, 21, y + 1, 52, "paper_box_stack south")
    put(w, 23, y, 51, "scattered_papers east")
    put(w, 19, y, 54, "scattered_papers south")
    put(w, 21, y, 48, "swivel_chair east")
    lamps(w, top, [(20, 49), (22, 53, "broken")])

    # The bed with straps (X=7..15, Z=46..55), watched through the wall
    glaze(w, [(16, 51), (16, 52), (16, 53)], y + 1, y + 2)
    w.place_military_bed(10, y, 49, "east")                                                             # -> apoc_medical:surgery_bed
    put(w, 10, top, 49, "surgical_lamp east state=on", floor=False)
    lay(w, 7, y, 50, """
        .i.m.T...
        .........
        ........U
        x........
        ........C
        SS.EE...B
    """, {**LAB, "m": "vital_monitor north state=on", "T": "folding_table north", "S": "scrub_sink north", "E": "pharmacy_glass_cabinet north condition=collapsed", "U": "wheelchair west",
          "x": "hepa_air_scrubber east state=broken", "C": "hazmat_rack west"})
    put(w, 13, y, 55, "crash_cart north", loot_marks(base=22))                                          # Unlocked #6
    put(w, 12, y + 1, 50, "lab_centrifuge north")
    put(w, 7, y, 46, "biohazard_bin east")
    put(w, 14, y, 46, "medical_screen south")
    put(w, 15, y, 46, "medical_screen south")
    lamps(w, top, [(13, 53, "broken")])
    spill(w, y, [(11, 50, 2), (11, 51, 3), (9, 51, 1), (12, 52, 2)])

    # Reagents (X=41..55, Z=22..26, and X=42..50, Z=17..21 before the storeroom)
    lay(w, 42, y, 17, """
        DD....zzD
        D.......D
        q........
        q.......K
        ........k
    """, {**LAB, "q": "industrial_shelf east condition=empty"})
    lay(w, 41, y, 22, """
        ..............r
        ..............r
        ..............r
        ..............x
        .CCC.UU..PP.KKK
    """, {**LAB, "C": "biosafety_cabinet north state=on", "U": "reception_counter north", "P": "reception_counter north", "r": "pharmacy_glass_cabinet west condition=empty"})
    put(w, 46, y + 1, 26, "lab_centrifuge north")
    put(w, 50, y + 1, 26, "paper_box_stack north")
    put(w, 54, y + 1, 26, "crate_stack")
    for x, z, spec in ((52, 22, "pallet_jack south"), (43, 23, "wheeled_gurney north"), (52, 25, "broken_glass_debris north"), (45, 25, "scattered_papers east")):
        put(w, x, y, z, spec)
    lamps(w, top, [(44, 24), (52, 24, "broken")])
    lamps(w, -7, [(46, 19)])
    spill(w, y, [(44, 22, 1), (46, 23, 1), (51, 24, 2)])

    # Serum (X=39..55, Z=33..40), its shelves cleared for the vault
    lay(w, 39, y, 33, """
        BI.EEEE.....CCC.k
        .................
        .................
        ....h............
        ...UUU......O...x
        ...RRR...........
        k................
        kO.O........O.OD.
    """, {**LAB, "E": "pharmacy_glass_cabinet south condition=empty", "O": "tank north state=on"})
    put(w, 55, y, 34, "medical_refrigerator west", loot_marks(base=22))                                 # Unlocked #11
    put(w, 55, y, 39, "transit_case west", loot_marks(base=22))                                         # Unlocked #12
    put(w, 42, y + 1, 37, "lab_microscope_set south")
    put(w, 44, y + 1, 38, "lab_centrifuge north")
    for x, z, spec in ((52, 35, "wheeled_gurney north"), (50, 38, "scattered_papers north"), (43, 39, "broken_glass_debris south"), (42, 41, "crate_stack"), (50, 41, "sandbag north layers=2 damaged=false"),
                       (49, 41, "sandbag north layers=2 damaged=false")):
        put(w, x, y, z, spec)
    lamps(w, top, [(43, 35, "broken"), (48, 36), (53, 38)])
    spill(w, y, [(40, 36, 1), (41, 35, 1), (46, 37, 2)])


def gallery_tier(w: VoxelWorld) -> None:
    """B2 (walk Y=-26)."""
    y = -26
    # The passage behind the stairs (X=12..14, Z=11..20): they left the last gurney there, and the light never stopped turning
    put(w, 12, y, 19, "wheeled_gurney north")
    put(w, 12, y, 17, "crate_stack")
    put(w, 14, y, 18, "biohazard_bin west")
    put(w, 14, y, 20, "fallen_door north")
    put(w, 12, y + 2, 16, "emergency_beacon east state=broken", floor=False)
    put(w, 14, y + 2, 17, "hospital_wayfinding_sign west symbol=biohazard", floor=False)
    spill(w, y, [(13, 20, 2), (13, 18, 2), (13, 16, 1), (13, 15, 3)])

    # The foot of the stairs, and the long room that looks into the gallery (X=12..54, Z=22..25)
    lamps(w, -13, [(15, 12, "broken")])
    lay(w, 12, y, 22, """
        .......K..OOOh...s..........PP...........K.
        .......s..h.....................d..........
        .............................w........G....
        kF...B..s..s...................D.D.......kK
    """, {**LAB, "O": "cctv_console south", "h": "swivel_chair north", "s": "sandbag west layers=2 damaged=true", "P": "server_rack south state=on", "F": "crate_stack", "D": "cryo_dewar north"})
    put(w, 16, y, 25, "first_aid_kit north", loot_marks(base=24))                                       # Unlocked #17
    for x, z, spec in ((25, 25, "body_bag east"), (26, 23, "scattered_papers north"), (31, 22, "hepa_air_scrubber south state=on"), (33, 22, "hepa_air_scrubber south state=broken"), (39, 23, "wheeled_gurney east")):
        put(w, x, y, z, spec)
    for x in range(20, 42):
        put(w, x, -21, 22, "bunker_cable_tray south", floor=False)
    lamps(w, -21, [(17, 24), (26, 24, "broken"), (33, 24), (43, 24, "broken"), (51, 24)])
    spill(w, y, [(20, 24, 3), (21, 24, 2), (22, 25, 3), (19, 25, 2), (40, 24, 2), (32, 25, 2)])

    # The stand they made between the gallery and the stairs (X=28..38, Z=26..33)
    lay(w, 28, y, 26, """
        K.........K
        K..........
        ...........
        ssss..sssk.
        ..........K
        ...d.......
        .......G...
        ...........
    """, {**LAB, "s": "sandbag south layers=2 damaged=true"})
    for x, z, spec in ((33, 31, "ash_scorch_decal north"), (30, 28, "folding_table south"), (36, 28, "ballistic_shield_wall south"), (34, 33, "wood_debris west"), (37, 32, "body_bag north")):
        put(w, x, y, z, spec)
    put(w, 30, y + 1, 28, "radio_station south")
    lamps(w, -20, [(33, 29, "broken")])
    spill(w, y, [(32, 30, 3), (33, 30, 2), (33, 33, 3), (32, 32, 2), (36, 31, 2), (32, 28, 1)])

    # Before the cryo vault (X=42..50, Z=17..21)
    lay(w, 42, y, 17, """
        DD....zzD
        D.......D
        D........
        .........
        s........
    """, {**LAB, "s": "sandbag south layers=2 damaged=false"})
    put(w, 50, y, 20, "crate_stack")
    lamps(w, -22, [(46, 19)])

    # The gallery (X=21..54, Z=34..54)
    for tx in (25, 30, 36, 42):
        w.place_specimen_tank(tx, y, 39, "south", state="off" if tx == 36 else "on")
        w.place_specimen_tank(tx, y, 49, "north", state="broken" if tx == 42 else "on")
        put(w, tx + 1, y, 39, "cryo_dewar south")
        put(w, tx + 2 if tx == 25 else tx - 1, y, 49, f"rugged_terminal north state={'broken' if tx == 42 else 'on'}")
        put(w, tx + 1, y, 49, "hepa_air_scrubber north state=" + ("on" if tx < 36 else "off"))
    for x, z in ((29, 43), (29, 45), (37, 43), (37, 45), (46, 43), (46, 45)):
        w.fill(x, y, z, x, -23, z, "apoc_facility:steel_scaffolding")
    lay(w, 30, y, 44, "OOOrRrr", {"O": "cctv_console south", "r": "server_rack south state=on", "R": "server_rack south state=broken"})
    put(w, 31, y, 45, "swivel_chair north")
    lay(w, 38, y, 34, "BUUUUUU.CCII.zz", {**LAB, "B": "biohazard_bin south"})
    for x, spec in ((39, "lab_microscope_set south"), (41, "lab_centrifuge south"), (43, "rugged_terminal south state=on"), (44, "paper_box_stack south")):
        put(w, x, y + 1, 34, spec)
    lay(w, 21, y, 34, """
        zz.EEE..
        C.......
        ........
        ........
    """, {**LAB, "C": "biosafety_cabinet east state=on", "E": "pharmacy_glass_cabinet south condition=collapsed"})
    put(w, 21, y, 37, "crash_cart east", loot_marks(base=26))                                           # Unlocked #16
    put(w, 54, y, 36, "medical_refrigerator west", loot_marks(base=26))                                 # Unlocked #13
    put(w, 54, y, 38, "pharmacy_glass_cabinet west condition=stocked", loot_marks(base=25))             # Unlocked #14
    put(w, 21, y, 54, "transit_case north", loot_marks(base=28))                                        # Unlocked #15
    for x, z, spec in ((28, 41, "wheeled_gurney east"), (34, 41, "body_bag east"), (39, 41, "crate_stack"), (45, 37, "wheeled_gurney north"), (34, 37, "medical_screen west"), (34, 36, "medical_screen west"),
                       (24, 41, "crate_stack"), (31, 47, "body_bag north"), (38, 47, "wheeled_gurney east"), (44, 47, "medical_screen south"), (45, 47, "medical_screen south"), (28, 47, "folding_table south"),
                       (21, 41, "biohazard_bin east"), (21, 42, "hepa_air_scrubber east state=on"), (53, 41, "crate_stack"), (54, 41, "crate_stack"), (54, 42, "paper_box_stack west"), (51, 38, "folding_table west"),
                       (28, 37, "scattered_papers north"), (43, 36, "scattered_papers east"), (33, 47, "scattered_papers south"), (52, 45, "wheelchair west"), (50, 43, "body_bag east"),
                       (31, 35, "wheeled_gurney west"), (50, 35, "crate_stack"), (38, 38, "cryo_dewar west"), (33, 42, "crate_stack"), (41, 42, "paper_box_stack south"), (32, 40, "medical_screen north"),
                       (36, 46, "wheelchair north"), (27, 46, "crate_stack"), (34, 48, "crate_stack"), (35, 50, "wheeled_gurney east"), (40, 50, "crate_stack"), (31, 51, "body_bag east")):
        put(w, x, y, z, spec)
    put(w, 28, y + 1, 47, "lab_centrifuge south")
    put(w, 51, y + 1, 38, "lab_microscope_set west")
    for z in (48, 49, 50):
        put(w, 21, y, z, "decon_shower_frame west")
    put(w, 19, y, 46, "hazmat_rack south")
    put(w, 20, y, 46, "hazmat_rack south")
    put(w, 19, y, 52, "biohazard_bin north")

    # Cells along the south wall (Z=53..54), the last one broken from within
    for x in (23, 27, 31, 35, 39, 43):
        partition(w, x, 52, x, 54, y, -20, FOOT, WALL)
    for x0 in (24, 28, 32, 36, 40):
        for x in (x0, x0 + 1, x0 + 2):
            for up in range(3, 7):
                w.set(x, y + up, 52, WALL)
        glaze(w, [(x0, 52), (x0 + 2, 52)], y, y + 2, gone=((40, 52), (24, 52)))
        if x0 == 40:
            continue
        w.set(x0 + 1, y + 2, 52, WALL)
        w.place_door(x0 + 1, y, 52, "apoc_facility:heavy_bunker_door", "north")
    lay(w, 24, y, 53, """
        ....b.......t.t.*..
        t...t...u...d......
    """, {**LAB, "t": "barracks_toilet north", "u": "floor_cushion north"})
    put(w, 41, y, 51, "fallen_door north")
    put(w, 43, y, 51, "broken_glass_debris west")
    lamps(w, -20, [(24, 37), (32, 38, "broken"), (41, 37), (50, 37, "broken"), (26, 50), (34, 50, "broken"), (43, 47), (51, 49, "broken")])
    lamps(w, -20, [(29, 53, "broken"), (37, 53)])
    spill(w, y, [(41, 53, 3), (41, 52, 3), (42, 51, 2), (44, 50, 3), (46, 50, 2), (48, 49, 3), (25, 53, 2), (33, 40, 1), (35, 41, 2), (30, 47, 2), (30, 53, 2)])

    # Where it came out (X=49..54, Z=46..54)
    w.place_specimen_tank(52, y, 52, "west", state="broken")
    for x, z, spec in ((50, 52, "broken_glass_debris west"), (51, 53, "broken_glass_debris north"), (51, 50, "body_bag north"), (53, 48, "body_bag east"), (54, 54, "concrete_rubble north size=large"),
                       (53, 54, "concrete_rubble east size=medium"), (47, 52, "sandbag west layers=2 damaged=true"), (47, 53, "sandbag west layers=1 damaged=true"), (54, 46, "hepa_air_scrubber west state=broken")):
        put(w, x, y, z, spec)
    put(w, 54, y + 2, 50, "emergency_beacon west state=on", floor=False)
    spill(w, y, [(50, 49, 3), (49, 49, 2), (51, 51, 2), (52, 47, 2), (49, 51, 3)])
