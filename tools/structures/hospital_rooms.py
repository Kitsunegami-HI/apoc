"""What stands in the General Hospital's rooms (build_general_hospital.py makes the walls, stairs and vaults first).

It is told floor by floor. B1: the dead outgrew the morgue and lie behind tarps where the stores were. First floor: the day the
queue did not stop. Second: the wards, and the one that was nailed shut. Third: where the staff held out, and lost. Roof: those
who waited for a helicopter.
"""
from __future__ import annotations

from jigsaw_writer import VoxelWorld
from nbt_writer import big, loot_marks
from room_plans import MEDICAL, glaze, lamps, lay, partition, put, spill

TILE_FOOT, TILE_WALL = "apoc_facility:hospital_dado_tile", "apoc_facility:clinical_tile"
CELLAR_FOOT, CELLAR_WALL = "apoc_facility:bunker_dado_concrete", "apoc_facility:weathered_concrete"


def cellar(w: VoxelWorld) -> None:
    """B1: where the dead went when the morgue was full, and what kept the house running."""
    y = -4

    def wall(x0: int, z0: int, x1: int, z1: int) -> None:
        partition(w, x0, z0, x1, z1, y, -1, CELLAR_FOOT, CELLAR_WALL)

    # Tiled up to the ceiling, the rooms that are washed: morgue, sterile supply, kitchen and laundry
    for x0, z0, x1, z1 in ((7, 7, 19, 18), (7, 23, 23, 30), (39, 21, 56, 30), (49, 7, 56, 18)):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                for up in range(4):
                    plain = {CELLAR_FOOT: TILE_FOOT, CELLAR_WALL: TILE_WALL}.get(w.get(x, y + up, z)[0])
                    if plain:
                        w.set(x, y + up, z, plain)

    # Morgue (X=8..18, Z=8..17)
    lay(w, 8, y, 8, """
        .LLLLL.RSST
        L.........T
        L..........
        L.....t....
        L..........
        L..........
        .......g...
        ...........
        d.........B
        d..d..d..d.
    """, {**MEDICAL, "L": "morgue_locker east + morgue_locker east", "R": "reception_counter south", "S": "scrub_sink south",
          "T": "folding_table west", "t": "field_operating_table west"})
    for x in range(9, 14):
        w.set(x, y, 8, "apoc_facility:morgue_locker", {"facing": "south"})
        w.set(x, y + 1, 8, "apoc_facility:morgue_locker", {"facing": "south"})
    put(w, 14, y, 8, "medical_refrigerator south", loot_marks(base=20))                                 # Unlocked #4
    put(w, 18, y, 11, "medical_file_cabinet west", loot_marks(base=18))                                 # Unlocked #5
    lamps(w, -1, [(14, 11)], "surgical_lamp", "west")
    lamps(w, -1, [(11, 15), (16, 14, "broken")], "industrial_lamp")
    spill(w, y, [(13, 11, 2), (13, 12, 1), (14, 13, 2), (15, 13, 1)])

    # The passage to it (X=8..19, Z=19..22), a door from the stairs' hall
    wall(20, 19, 20, 22)
    w.place_double_swing_door(20, y, 20, "east")
    lay(w, 8, y, 19, """
        ..bb..G..b..
        ............
        ............
        CC.p....rr..
    """, {**MEDICAL, "C": "crate_stack", "p": "pallet_jack east", "r": "industrial_shelf north condition=empty"})
    big(w, "switchgear_cabinet", 8, y, 20, "east")
    lamps(w, -1, [(12, 20), (18, 21, "broken")], "industrial_lamp")
    spill(w, y, [(12, 20, 1), (13, 20, 2), (16, 20, 1)])

    # Sterile supply (X=8..22, Z=24..29): what the theatre was sent every morning
    partition(w, 23, 23, 23, 29, y, -1, TILE_FOOT, TILE_WALL)
    w.place_double_swing_door(23, y, 26, "east")
    lay(w, 8, y, 24, """
        r.rrr...rr.HH..
        ...............
        ..TTT...TTT....
        ...............
        ...............
        AAA.SSS.AA.xVBB
    """, {**MEDICAL, "r": "industrial_shelf south condition=empty", "H": "hazmat_rack south", "T": "folding_table south", "A": "autoclave_sterilizer north",
          "S": "scrub_sink north", "x": "hepa_air_scrubber north state=on", "V": "vent_duct west", "B": "biohazard_bin north"})
    put(w, 9, y, 24, "industrial_shelf south condition=stocked", loot_marks(base=18))                   # Unlocked #6
    put(w, 11, y + 1, 26, "lab_microscope_set south")
    put(w, 17, y + 1, 26, "water_jerrycan south")
    put(w, 13, y, 27, "scattered_papers south")
    lamps(w, -1, [(12, 27), (18, 27)], "industrial_lamp", "east")

    # The stairs' hall (X=20..39, Z=8..20): stores along the wall, the bearers' gurneys, a guard at the armoury
    for px, pz in ((30, 11), (35, 11), (30, 17)):
        wall(px, pz, px, pz)
    lay(w, 20, y, 8, """
        Gf.oo...RRR...RrR.CC
        ...........j......C.
        ....................
        ....................
        ........w...........
        ....................
        .........g..........
        ....................
        ..k.........g...ss..
        ..k.............Tc..
        ........b...........
    """, {**MEDICAL, "G": "trailer_generator south state=off", "f": "fuel_jerrycan south", "o": "oil_drum south", "j": "pallet_jack south",
          "R": "pallet_rack south condition=loaded + pallet_rack south condition=empty", "r": "pallet_rack south condition=empty",
          "C": "crate_stack", "s": "sandbag north layers=2 damaged=false", "T": "folding_table north", "c": "folding_chair west",
          "k": "paper_box_stack east"})
    put(w, 22, y + 1, 8, "electric_breaker south state=broken", floor=False)
    for px in (24, 32):
        w.set(px, -2, 8, "apoc_facility:bunker_wall_pipes", {"facing": "south"})
    lamps(w, -1, [(23, 11, "broken"), (33, 13), (28, 19)], "industrial_lamp")
    for x, z, spec in ((29, 13, "crate_stack"), (37, 19, "supply_pallet north"), (24, 23, "wheeled_gurney south"), (24, 12, "body_bag east")):
        put(w, x, y, z, spec)
    put(w, 39, y + 1, 15, "military_sign west symbol=restricted", floor=False)
    spill(w, y, [(28, 14, 1), (29, 15, 3), (31, 16, 2), (32, 18, 2), (32, 19, 3), (33, 20, 2)])

    # The overflow morgue (X=27..38, Z=22..29), hung with tarps
    for z in range(21, 30):
        for up in range(4):
            w.set(26, y + up, z, "apoc_facility:quarantine_tarp", {"facing": "west", "open": "false"})
    for x in range(27, 39):
        for up in range(4):
            flap = x in (32, 33) and up < 2
            w.set(x, y + up, 21, "apoc_facility:quarantine_tarp", {"facing": "north", "open": "true" if flap else "false"})
    partition(w, 39, 21, 39, 29, y, -1, TILE_FOOT, TILE_WALL)
    lay(w, 27, y, 22, """
        B.........HH
        .b.b...b.b..
        ............
        .b.b.b...b.x
        ............
        .b...b.b.b..
        G...........
        .b.b.b.b.b.B
    """, {**MEDICAL, "H": "hazmat_rack south", "x": "hepa_air_scrubber west state=off"})
    lamps(w, -1, [(30, 25, "broken"), (36, 27, "off")], "industrial_lamp")
    spill(w, y, [(33, 22, 2), (32, 23, 1), (34, 26, 1)])

    # Kitchen (X=40..55, Z=22..29), a hatch to the corridor for the trolleys
    partition(w, 40, 21, 55, 21, y, -1, TILE_FOOT, TILE_WALL)
    w.place_double_swing_door(46, y, 21, "north")
    for x in (50, 51, 52):
        w.set(x, y, 21, "apoc_facility:canteen_counter", {"facing": "north"})
        w.clear_air(x, y + 1, 21, x, y + 2, 21)
    lay(w, 40, y, 22, """
        r..............h
        r..............h
        ...PPP..NNNN...h
        ...QQQ..QQQQ....
        p..............C
        p..............C
        ................
        KK.FFFFKKSS.KK.W
    """, {**MEDICAL, "r": "industrial_shelf east condition=empty", "h": "industrial_shelf west condition=empty", "P": "canteen_counter north",
          "N": "canteen_counter north", "Q": "canteen_counter south", "p": "supply_pallet east", "C": "crate_stack",
          "K": "kitchen_counter north", "F": "kitchen_stove north", "S": "kitchen_sink north", "W": "water_dispenser_military north"})
    put(w, 55, y + 1, 26, "crate_stack", floor=False)
    put(w, 45, y, 28, "ash_scorch_decal north")
    put(w, 47, y, 24, "caution_a_frame east")
    for x in (44, 46):
        put(w, x, -2, 29, "exhaust_fan north state=off", floor=False)
    lamps(w, -1, [(44, 27), (51, 24), (53, 28, "broken")], "industrial_lamp", "east")

    # The corridor past them (X=40..55, Z=18..20), behind a strip curtain
    for z in (18, 19, 20):
        for up in range(4):
            w.set(40, y + up, z, "apoc_facility:quarantine_strip_curtain" if up < 3 else CELLAR_WALL, {"facing": "west"} if up < 3 else {})
    lay(w, 41, y, 18, """
        .w....G........
        ...............
        p.............B
    """, {**MEDICAL, "p": "paper_box_stack north"})
    lamps(w, -1, [(43, 19), (52, 19, "broken")], "industrial_lamp", "east")

    # Laundry (X=49..55, Z=8..17), also reached behind the armoury
    partition(w, 49, 18, 55, 18, y, -1, TILE_FOOT, TILE_WALL)
    w.clear_air(52, y, 18, 52, y + 1, 18)
    w.place_door(52, y, 18, "apoc_facility:hospital_swing_door", "south")
    lay(w, 49, y, 8, """
        ..SSSS.
        .......
        ..HHH..
        ......c
        ..HHH.c
        k......
        k.HHH.T
        ......T
        p.....B
        p......
    """, {**MEDICAL, "S": "scrub_sink south", "H": "laundry_rack south", "c": "clothing_rack west", "k": "wheeled_gurney south", "p": "paper_box_stack east",
          "T": "folding_table west", "B": "mall_trash_bin west"})
    put(w, 55, y, 10, "steel_wardrobe west", loot_marks(base=18))                                       # Unlocked #7
    put(w, 43, y, 9, "wheeled_gurney east")
    put(w, 46, y, 8, "paper_box_stack south")
    lamps(w, -1, [(52, 11), (44, 8, "broken"), (53, 16)], "industrial_lamp", "east")


def corridor_walls(w: VoxelWorld, y: int, *what: tuple[int, int, int, str]) -> None:
    """What hangs on the corridors' walls (Z=26 and 31): each ``(x, z, blocks above the floor, what)``."""
    for x, z, up, one in what:
        put(w, x, y + up, z, one, floor=False)


def first_floor(w: VoxelWorld) -> None:
    """1F: the day the queue did not stop."""
    y = 2

    def wall(x0: int, z0: int, x1: int, z1: int) -> None:
        partition(w, x0, z0, x1, z1, y, 5, TILE_FOOT, TILE_WALL)

    # Atrium (X=18..41, Z=32..42): benches on the left, registration ahead, and on the right those who could not wait
    lay(w, 18, y, 32, """
        P..............Y........
        D...........C,.;........
        ............C.h.........
        ............CRRR........
        ........................
        ........................
        ..ssssss........S.......
        ........w.......S.ui.ui.
        ................S......T
        ..nn.nnn...............T
        P.....t..........B.d.d..
    """, {**MEDICAL, "P": "planter south", "D": "water_dispenser_military east", "Y": "photocopier south", "C": "reception_counter west",
          "R": "reception_counter south", "h": "swivel_chair south", "S": "medical_screen east", "u": "stretcher north",
          "T": "folding_table west", "t": "mall_trash_bin north"})
    put(w, 32, y + 1, 35, "rugged_terminal north state=on")
    put(w, 31, y + 1, 35, "paper_box_stack north")
    put(w, 41, y + 1, 40, "lab_microscope_set west")
    put(w, 31, y, 32, "medical_file_cabinet south", loot_marks(base=16))                                # Unlocked #8
    put(w, 32, y, 32, "medical_file_cabinet south", loot_marks(base=16))                                # Unlocked #9
    put(w, 41, y, 42, "first_aid_kit west", loot_marks(base=16))                                        # Unlocked #10
    for x, z in ((30, 37), (32, 37), (34, 37)):
        put(w, x, y, z, "retractable_belt_post east")
    put(w, 23, y, 40, "scattered_papers east")
    put(w, 37, y + 2, 42, "quarantine_notice_board north", floor=False)
    put(w, 34, y + 2, 32, "hospital_wayfinding_sign south symbol=clinic", floor=False)
    put(w, 24, y + 2, 42, "military_bulletin_board north", floor=False)
    lamps(w, 5, [(22, 39), (22, 33, "broken"), (32, 34), (30, 40), (38, 40)])
    spill(w, y, [(29, 41, 1), (30, 40, 2), (32, 40, 1), (35, 40, 3), (35, 39, 2), (38, 41, 2)])

    # The spine (Z=27..30), its fire doors at X=19 and X=43
    for x, z, spec in (
        (9, 30, "waiting_bench north"), (10, 30, "waiting_bench north"), (11, 30, "waiting_bench north"), (13, 27, "wheeled_gurney east"),
        (15, 27, "iv_stand south"), (15, 30, "wheelchair north"), (7, 28, "planter east"), (17, 27, "biohazard_bin south"),
        (25, 28, "wheeled_gurney east"), (31, 30, "waiting_bench north"), (32, 30, "waiting_bench north"), (33, 30, "waiting_bench north"),
        (31, 27, "wheeled_gurney east"), (33, 27, "body_bag east"), (37, 29, "caution_a_frame west"), (41, 27, "wheelchair south"),
        (46, 27, "wheeled_gurney east"), (48, 27, "iv_stand south"), (49, 27, "wheeled_gurney west"), (50, 30, "waiting_bench north"),
        (51, 30, "waiting_bench north"), (52, 30, "waiting_bench north"), (54, 30, "biohazard_bin north"), (56, 29, "planter west"),
        (53, 28, "scattered_papers north"), (22, 30, "scattered_papers east"),
        (22, 27, "planter south"), (23, 31, "mall_trash_bin south"), (28, 31, "planter south"), (27, 26, "planter north"), (36, 26, "planter north"),
        (37, 31, "planter south"), (39, 26, "planter north"), (38, 30, "wheeled_gurney north"),
    ):
        put(w, x, y, z, spec)
    for x, state in ((11, "on"), (16, "broken"), (24, "on"), (33, "broken"), (38, "on"), (47, "on"), (54, "off")):
        lamps(w, 5, [(x, 28, state)])
    for x, facing in ((20, "east"), (42, "west"), (44, "east")):
        put(w, x, y + 2, 28, f"exit_sign {facing} state=on", floor=False)
    put(w, 18, y + 2, 27, "hospital_wayfinding_sign west symbol=clinic", floor=False)
    spill(w, y, [(12, 28, 2), (26, 29, 2), (27, 29, 1), (32, 28, 3), (45, 28, 1), (47, 28, 2)])

    # X-ray (X=7..16, Z=32..42)
    lay(w, 7, y, 32, """
        .^.....p..
        ....l.....
        ....l.R...
        ..........
        ..........
        ..........
        ..........
        w.........
        ..........
        ...hh.....
        .B.DDD.r..
    """, {**MEDICAL, "l": "ballistic_shield_wall west", "R": "reception_counter east", "p": "clothing_rack south", "h": "swivel_chair south",
          "D": "office_desk north", "r": "steel_bookshelf north condition=empty", "S": "scrub_sink north"})
    put(w, 7, y, 42, "scrub_sink north")
    put(w, 13, y + 1, 34, "rugged_terminal east state=off")
    put(w, 11, y + 1, 42, "crt_monitor north")
    put(w, 12, y + 1, 42, "paper_box_stack north")
    lamps(w, 5, [(8, 33)], "surgical_lamp", "south")
    lamps(w, 5, [(13, 35, "broken"), (11, 40)])
    for rx in (9, 11, 13):
        w.set(rx, 4, 42, "apoc_facility:xray_lightbox", {"facing": "north", "state": "on" if rx != 13 else "broken"})
    put(w, 15, y, 32, "medicine_cabinet south", loot_marks(base=18))                                    # Unlocked #11
    put(w, 16, y, 42, "medical_file_cabinet north", loot_marks(base=16))                                # Unlocked #12
    put(w, 15, y, 41, "scattered_papers east")

    # CT (X=7..16, Z=16..25) and its control room (X=18..20, Z=20..25), a window between them
    wall(17, 16, 17, 25)
    w.place_double_swing_door(17, y, 17, "east")
    wall(18, 19, 21, 19)
    wall(21, 20, 21, 26)
    w.clear_air(21, y, 23, 21, y + 1, 23)
    w.place_door(21, y, 23, "apoc_facility:hospital_swing_door", "east")
    glaze(w, [(17, 21), (17, 22), (17, 23)], y + 1, y + 2, gone=((17, 23),))
    big(w, "ct_scanner", 13, y, 19, "east")
    lay(w, 7, y, 16, """
        p.........
        p.........
        ..........
        ..........
        i.........
        ..........
        ..........
        .........*
        ..........
        SB..G.d..w
    """, {**MEDICAL, "p": "clothing_rack east", "S": "scrub_sink north"})
    lay(w, 18, y, 20, """
        r..
        D..
        Dh.
        D..
        c..
        k.B
    """, {**MEDICAL, "r": "server_rack east state=on", "D": "office_desk east", "h": "swivel_chair west", "c": "server_rack east state=broken",
          "k": "paper_box_stack north"})
    put(w, 18, y + 1, 21, "crt_monitor east")
    put(w, 18, y + 1, 22, "crt_monitor east")
    put(w, 18, y + 1, 23, "rugged_terminal east state=on")
    put(w, 20, y + 1, 20, "xray_lightbox south state=on", floor=False)
    put(w, 19, y, 24, "scattered_papers north")
    put(w, 18, y + 2, 17, "military_sign east symbol=radiation", floor=False)
    lamps(w, 5, [(10, 17), (14, 23, "broken"), (19, 22)])
    spill(w, y, [(15, 21, 2), (14, 22, 3), (14, 23, 2), (15, 24, 1)])

    # Vaccination hall (X=18..33, Z=7..25): belts to three booths on the right, a place to sit after it
    lay(w, 18, y, 7, """
        .ssssss..ssss.TT
        ................
        .............-.c
        .............-.B
        .............-TT
        ................
        ...P.........-.c
        .............-B.
        ................
        ...P..........,.
        ................
        ............R...
        ............R...
    """, {**MEDICAL, "T": "folding_table south", "c": "folding_chair north", "P": "retractable_belt_post south", "R": "reception_counter west", "-": "medical_screen east"})
    lay(w, 22, y, 20, """
        .......nnnn.
        ............
        .......ssss.
        ............
        ...........C
        ........P.CC
    """, {**MEDICAL, "C": "crate_stack", "P": "planter north"})
    put(w, 32, y + 1, 7, "lab_centrifuge south")
    put(w, 33, y + 1, 11, "lab_microscope_set south")
    put(w, 30, y + 1, 18, "rugged_terminal east state=off")
    put(w, 31, y, 18, "swivel_chair west")
    put(w, 33, y, 18, "biohazard_bin west")
    put(w, 29, y, 15, "wheelchair east")
    put(w, 27, y, 9, "scattered_papers south")
    put(w, 22, y + 2, 7, "quarantine_notice_board south", floor=False)
    put(w, 22, y + 2, 21, "hospital_wayfinding_sign east symbol=pharmacy", floor=False)
    lamps(w, 5, [(21, 10), (29, 10, "broken"), (32, 13), (29, 22), (23, 23, "broken")])

    # Outpatients (X=35..56, Z=7..25): two consulting rooms and the blood room, benches before them
    wall(41, 7, 41, 11)
    wall(47, 7, 47, 11)
    lay(w, 35, y, 7, """
        PD.i^..D.i^B.RRRR.SS.r
        .h......h.............
        ......................
        ......................
        ---..-.-..--.---...--.
        ......................
    """, {**MEDICAL, "P": "planter south", "D": "office_desk south", "h": "swivel_chair north", "R": "reception_counter south", "S": "scrub_sink south",
          "r": "steel_bookshelf west condition=empty"})
    put(w, 36, y + 1, 7, "crt_monitor south")
    put(w, 42, y + 1, 7, "paper_box_stack south")
    put(w, 48, y + 1, 7, "lab_microscope_set south")
    put(w, 49, y + 1, 7, "lab_centrifuge south")
    put(w, 50, y, 9, "folding_chair south")
    put(w, 40, y + 1, 9, "xray_lightbox west state=on", floor=False)
    put(w, 46, y + 1, 9, "xray_lightbox west state=off", floor=False)
    put(w, 43, y, 10, "scattered_papers north")
    put(w, 56, y, 9, "medicine_cabinet west", loot_marks(base=18))                                      # Unlocked #16
    lay(w, 38, y, 14, """
        nnn.nn
        ss.sss
        ......
        ......
        ......
        w.nnnn
        ..ssss
    """, MEDICAL)
    for x, z, spec in ((47, 13, "wheeled_gurney east"), (40, 12, "wheelchair south"), (45, 16, "planter west"), (45, 17, "planter west"), (39, 18, "wheelchair north"),
                       (55, 17, "waiting_bench west"), (55, 18, "waiting_bench west"), (45, 23, "mall_trash_bin west")):
        put(w, x, y, z, spec)
    put(w, 35, y, 22, "photocopier east")
    put(w, 35, y, 20, "paper_box_stack east")
    lamps(w, 5, [(37, 9), (44, 9, "broken"), (52, 9), (41, 17), (38, 23, "broken"), (53, 14)])

    # Pharmacy (X=48..56, Z=20..25) behind its counter, picked over
    wall(47, 19, 47, 25)
    w.clear_air(47, y, 22, 47, y + 1, 22)
    w.place_door(47, y, 22, "apoc_facility:hospital_swing_door", "west")
    wall(48, 19, 48, 19)
    wall(55, 19, 56, 19)
    for x in range(49, 55):
        w.set(x, y, 19, "apoc_facility:reception_counter", {"facing": "north"})
        w.set(x, y + 2, 19, TILE_WALL)
        w.set(x, y + 3, 19, TILE_WALL)
    glaze(w, [(49, 19), (50, 19)], y + 1, y + 1)
    lay(w, 48, y, 20, """
        .........
        ........E
        ..EE.CE..
        ........E
        .........
        CEE..EECB
    """, {**MEDICAL, "E": "pharmacy_glass_cabinet north condition=empty", "C": "pharmacy_glass_cabinet north condition=collapsed"})
    put(w, 52, y, 24, "scattered_papers west")
    put(w, 54, y, 23, "broken_glass_debris north")
    put(w, 52, y, 25, "pharmacy_glass_cabinet north condition=stocked", loot_marks(base=18))          # Unlocked #17
    put(w, 56, y, 22, "medicine_cabinet west", loot_marks(base=18))                                     # Unlocked #18
    put(w, 52, y + 2, 18, "hospital_wayfinding_sign north symbol=pharmacy", floor=False)
    lamps(w, 5, [(51, 23, "broken"), (55, 21)])

    # ER Trauma (X=43..56, Z=32..42): two bays under their lamps, a queue of gurneys behind
    lay(w, 43, y, 32, """
        SRRR...M...M..
        .....|i..|i..|
        .....|...|...|
        ..............
        ..............
        ..............
        ..............
        ..............
        .......G..G..B
        ..............
        ......wd.dG...
    """, {**MEDICAL, "S": "scrub_sink south", "R": "reception_counter south"})
    for x, state in ((50, "on"), (54, "broken")):
        put(w, x, y, 34, "field_operating_table west")
        put(w, x, 5, 34, f"surgical_lamp west state={state}", floor=False)
        put(w, x + 1, y, 33, "crash_cart south", loot_marks(base=18))                                   # Unlocked #13, #14
    put(w, 56, y, 41, "first_aid_kit west", loot_marks(base=18))                                        # Unlocked #15
    put(w, 45, y + 1, 32, "vital_monitor south state=broken")
    put(w, 46, y + 1, 32, "paper_box_stack south")
    put(w, 56, y + 1, 37, "xray_lightbox west state=on", floor=False)
    put(w, 46, y, 42, "decon_shower_frame north")
    put(w, 47, y, 42, "decon_shower_frame north")
    corridor_walls(w, y, (9, 27, 1, "quarantine_notice_board south"), (15, 27, 2, "hospital_wayfinding_sign south symbol=pharmacy"),
                   (14, 30, 1, "fire_extinguisher north"), (12, 30, 2, "bunker_wall_clock north state=broken"),
                   (47, 27, 1, "quarantine_notice_board south"), (49, 30, 2, "hospital_wayfinding_sign north symbol=biohazard"),
                   (56, 30, 1, "fire_extinguisher north"), (53, 27, 2, "broadcast_speaker south state=broken"))
    lamps(w, 5, [(46, 36), (52, 38), (54, 41, "broken")])
    spill(w, y, [(47, 40, 1), (48, 39, 2), (48, 38, 2), (49, 36, 3), (50, 35, 3), (50, 36, 2), (54, 35, 2), (53, 36, 1), (52, 41, 2)])


def second_floor(w: VoxelWorld) -> None:
    """2F: the wards, and the one they nailed shut."""
    y = 8

    def wall(x0: int, z0: int, x1: int, z1: int) -> None:
        partition(w, x0, z0, x1, z1, y, 11, TILE_FOOT, TILE_WALL)

    # The spine
    for x, z, spec in (
        (10, 27, "wheeled_gurney east"), (12, 27, "iv_stand south"), (8, 30, "wheelchair east"), (15, 30, "waiting_bench north"), (16, 30, "waiting_bench north"),
        (22, 29, "wheeled_gurney east"), (31, 27, "waiting_bench south"), (32, 27, "waiting_bench south"), (33, 27, "waiting_bench south"),
        (30, 30, "clothing_rack north"), (32, 30, "wheeled_gurney west"), (37, 28, "wheelchair west"), (41, 30, "biohazard_bin north"), (41, 27, "planter south"),
        (47, 30, "wheeled_gurney east"), (49, 30, "body_bag east"), (51, 27, "sandbag south layers=2 damaged=true"), (51, 28, "sandbag south layers=1 damaged=true"),
        (55, 27, "hepa_air_scrubber west state=off"), (56, 29, "planter west"), (28, 28, "scattered_papers north"), (46, 28, "scattered_papers west"),
        (22, 26, "planter north"), (24, 31, "planter south"), (25, 31, "planter south"), (28, 31, "mall_trash_bin south"), (36, 26, "planter north"),
        (39, 31, "planter south"), (40, 26, "planter north"), (38, 26, "wheeled_gurney north"),
    ):
        put(w, x, y, z, spec)
    for x, state in ((11, "broken"), (16, "on"), (24, "on"), (33, "on"), (38, "broken"), (47, "on"), (54, "off")):
        lamps(w, 11, [(x, 28, state)])
    for x, facing in ((20, "east"), (42, "west"), (44, "east")):
        put(w, x, y + 2, 28, f"exit_sign {facing} state=on", floor=False)
    spill(w, y, [(48, 29, 2), (49, 29, 3), (50, 29, 2), (23, 28, 1)])

    # West ward (X=7..16, Z=32..42)
    lay(w, 7, y, 32, """
        m^i|^m|^i.
        ...|..|...
        ..........
        ..........
        ..........
        ..........
        B.........
        G.........
        ..........
        ....|.....
        ..iv|vu...
    """, {**MEDICAL, "u": "vital_monitor north state=on"})
    put(w, 7, y, 42, "crash_cart north", loot_marks(base=20))                                           # Unlocked #19
    put(w, 9, y, 37, "scattered_papers north")
    put(w, 10, y + 2, 42, "bunker_wall_clock north state=broken", floor=False)
    lamps(w, 11, [(9, 35), (13, 38, "broken")])
    spill(w, y, [(11, 35, 2), (12, 36, 1)])

    # Day room (X=18..25, Z=32..42), and beyond the stairs the families who would not go home (X=29..35)
    lay(w, 18, y, 32, """
        PTr.........gg...
        .................
        nnn..............
        ..............H..
        ...........S..lH.
        ...........S..H..
        D..........S.....
        ................C
        .bbb..w.......z..
        .ttt.......K...z.
        .bbb..P....KzCz.K
    """, {**MEDICAL, "P": "planter north", "T": "tv_old south", "r": "steel_bookshelf south condition=empty",
          "D": "water_dispenser_military east", "t": "mess_table south", "b": "mess_bench south", "H": "floor_cushion north", "l": "low_table north",
          "S": "medical_screen west", "z": "sleeping_bag south", "K": "crate_stack", "C": "paper_box_stack north", "g": "clothing_rack south"})
    put(w, 32, y + 2, 42, "quarantine_notice_board north", floor=False)
    put(w, 21, y + 2, 42, "military_bulletin_board north", floor=False)
    put(w, 33, y, 40, "scattered_papers east")
    put(w, 22, y, 35, "scattered_papers north")
    lamps(w, 11, [(20, 36), (23, 41, "broken"), (32, 35), (34, 40, "off")])
    spill(w, y, [(24, 34, 1), (30, 38, 2), (30, 37, 1)])

    # Lavatories (X=37..41, Z=39..42)
    wall(36, 38, 41, 38)
    wall(36, 39, 36, 42)
    w.clear_air(38, y, 38, 38, y + 1, 38)
    w.place_door(38, y, 38, "apoc_facility:hospital_swing_door", "north")
    lay(w, 37, y, 39, """
        ...SS
        .....
        .....
        t|t|t
    """, {**MEDICAL, "S": "scrub_sink south", "t": "toilet_home north", "|": "cubicle_partition east + cubicle_partition east"})
    put(w, 40, y, 41, "body_bag east")
    lamps(w, 11, [(39, 40, "broken")])
    spill(w, y, [(39, 40, 2), (39, 41, 3)])
    put(w, 37, y + 2, 37, "hospital_wayfinding_sign north symbol=clinic", floor=False)

    # The ward nailed shut (X=7..16, Z=7..17): its door blocked from outside, and a hole beside it from within
    wall(17, 7, 17, 17)
    w.place_double_swing_door(17, y, 8, "east")
    w.clear_air(17, y, 15, 17, y + 1, 16)
    lay(w, 7, y, 7, """
        i^m|^i|^m.
        ...|..|...
        ........*.
        ..........
        .....b....
        ..........
        G.........
        ..........
        ..........
        ..|..|....
        Bv|iv|u...
    """, {**MEDICAL, "u": "vital_monitor north state=broken"})
    put(w, 16, y, 13, "crash_cart west", loot_marks(base=20))                                           # Unlocked #22
    put(w, 16, y, 10, "wood_debris west")
    put(w, 15, y, 14, "concrete_rubble east size=medium")
    put(w, 18, y, 14, "concrete_rubble west size=large")
    put(w, 18, y, 8, "crate_stack")
    put(w, 18, y + 1, 8, "crate_stack", floor=False)
    put(w, 18, y, 9, "steel_bookshelf east condition=empty")
    put(w, 18, y, 10, "sandbag west layers=2 damaged=true")
    put(w, 18, y + 2, 7, "military_sign east symbol=hazard", floor=False)
    lamps(w, 11, [(11, 12, "broken")])
    spill(w, y, [(9, 10, 2), (10, 10, 3), (11, 10, 2), (12, 12, 3), (13, 13, 2), (14, 15, 3), (15, 15, 2), (16, 15, 3), (18, 15, 2), (14, 9, 2)])

    # North ward (X=18..33, Z=7..25)
    lay(w, 19, y, 7, """
        ^i|^m|^i|^m|^ir
        ..|..|..|..|...
    """, {**MEDICAL, "r": "industrial_shelf west condition=empty"})
    lay(w, 23, y, 13, """
        RRRRR
        Rh.hR
        R...R
    """, {"R": "reception_counter north", "h": "swivel_chair north"})
    for z in (14, 15):
        w.set(23, y, z, "apoc_facility:reception_counter", {"facing": "west"})
        w.set(27, y, z, "apoc_facility:reception_counter", {"facing": "east"})
    put(w, 25, y + 1, 13, "rugged_terminal south state=on")
    put(w, 24, y + 1, 13, "paper_box_stack south")
    put(w, 27, y + 1, 14, "vital_monitor west state=on")
    put(w, 33, y, 12, "medicine_cabinet west", loot_marks(base=20))                                     # Unlocked #21
    lay(w, 17, y, 19, """
        ................>
        ...............i.
        ...............--
        ................>
        ...............m.
        g..............--
        g............w..>
    """, {**MEDICAL, "m": "vital_monitor north state=broken"})
    for x, z, spec in ((21, 18, "wheeled_gurney east"), (23, 18, "clothing_rack south"), (30, 12, "wheeled_gurney south"), (29, 17, "folding_table south"),
                       (22, 20, "scattered_papers north"), (28, 11, "scattered_papers west"), (24, 17, "medical_screen south"), (20, 22, "waiting_bench east"),
                       (20, 23, "waiting_bench east"), (20, 24, "waiting_bench east"), (27, 18, "paper_box_stack south"), (23, 23, "wheeled_gurney north"), (30, 23, "clothing_rack west"),
                       (30, 22, "clothing_rack west")):
        put(w, x, y, z, spec)
    put(w, 29, y + 1, 17, "water_jerrycan south")
    lamps(w, 11, [(20, 10), (25, 11), (31, 10, "broken"), (21, 20, "broken"), (30, 21)])
    spill(w, y, [(19, 15, 2), (20, 16, 1), (29, 14, 2), (30, 15, 3), (31, 16, 2)])

    # Intensive care (X=35..56, Z=7..18): five glass fronts round the station that watched them
    for x in (38, 42, 46, 53):
        wall(x, 7, x, 11)
    for x0, x1, door in ((35, 37, (36,)), (39, 41, (40,)), (43, 45, (44,)), (47, 52, (49, 50)), (54, 56, (55,))):
        for x in range(x0, x1 + 1):
            w.set(x, 11, 11, TILE_WALL)
            if x in door:
                continue
            w.set(x, y, 11, TILE_FOOT)
            glaze(w, [(x, 11)], y + 1, y + 2, gone=((45, 11), (47, 11), (48, 11)))
    w.place_door(55, y, 11, "apoc_facility:hospital_swing_door", "south")
    w.set(55, y + 2, 11, TILE_WALL)
    lay(w, 35, y, 7, """
        i^M.i^m.M^i.m^i|^m.rrr
        ...............|......
        x.......x............h
        ..............g.......
    """, {**MEDICAL, "r": "industrial_shelf south condition=empty", "h": "hazmat_rack west", "x": "hepa_air_scrubber east state=off"})
    lay(w, 42, y, 14, """
        CRRRRRRC
        C.h..h.E
        C......E
        CSSSSSSC
    """.replace("E", "."), {"R": "reception_counter north", "S": "reception_counter south", "C": "reception_counter west", "h": "swivel_chair north"})
    for x, spec in ((44, "rugged_terminal south state=on"), (45, "vital_monitor south state=on"), (47, "rugged_terminal south state=broken"), (48, "paper_box_stack south")):
        put(w, x, y + 1, 14, spec)
    put(w, 44, y + 1, 17, "paper_box_stack north")
    for x, z, spec in ((46, 16, "scattered_papers east"), (46, 12, "wheeled_gurney east"), (39, 13, "wheelchair west"), (43, 18, "body_bag east"), (44, 18, "wheeled_gurney west"),
                       (51, 15, "hepa_air_scrubber west state=broken"), (52, 16, "crate_stack")):
        put(w, x, y, z, spec)
    put(w, 56, y, 15, "medicine_cabinet west", loot_marks(base=20))                                     # Unlocked #20
    lay(w, 35, y, 18, """
        .....................B
        d.........gx..........
        .......S..............
        d.....wS..............
        ......................
        d.....................
        .........|............
        ......TBv|vi..........
    """, {**MEDICAL, "x": "hepa_air_scrubber north state=on", "T": "folding_table north", "S": "medical_screen west"})
    put(w, 41, y + 1, 25, "water_jerrycan north")
    lamps(w, 11, [(36, 9), (40, 9, "broken"), (44, 9), (49, 9, "broken"), (40, 14), (51, 14, "broken"), (38, 22), (44, 22, "broken")])
    spill(w, y, [(44, 10, 2), (44, 12, 3), (45, 12, 1), (47, 12, 2), (49, 12, 2), (50, 13, 1), (52, 13, 2), (43, 23, 2), (36, 21, 2)])

    # The doctors on call (X=48..56, Z=20..25)
    wall(47, 19, 56, 19)
    wall(47, 20, 47, 25)
    w.clear_air(47, y, 22, 47, y + 1, 22)
    w.place_door(47, y, 22, "apoc_facility:hospital_swing_door", "west")
    lay(w, 48, y, 20, """
        cc.Tq...B
        .........
        .........
        ....l...B
        ...H.....
        Dr..zz.k.
    """, {**MEDICAL, "c": "clothing_rack south", "T": "tv_old south", "q": "water_jerrycan south", "B": "bunk2 east", "l": "low_table north",
          "H": "floor_cushion north", "D": "water_dispenser_military north", "r": "steel_bookshelf north condition=empty", "z": "sleeping_bag south", "k": "paper_box_stack north"})
    put(w, 51, y + 2, 25, "bunker_wall_clock north state=broken", floor=False)
    put(w, 50, y, 23, "scattered_papers south")
    lamps(w, 11, [(51, 22)])

    # Operating theatre (X=43..56, Z=32..42): wash on the left of the glass, cut on the right
    w.fill(43, 7, 32, 56, 7, 42, "apoc_facility:cleanroom_floor_tile")
    wall(47, 32, 47, 42)
    glaze(w, [(47, z) for z in (33, 34, 35, 36)], y + 1, y + 2, gone=((47, 36),))
    w.clear_air(47, y, 39, 47, y + 1, 40)
    w.place_double_swing_door(47, y, 39, "east")
    lay(w, 43, y, 32, """
        SSS.....|...|.
        .......M|i.M|i
        ......T....T..
        ..............
        ..............
        c.............
        c.............
        c.............
        ..............
        .........d...A
        HH.B.EEC.EEA.B
    """, {**MEDICAL, "S": "scrub_sink south", "c": "clothing_rack east", "H": "hazmat_rack north", "T": "folding_table south", "A": "autoclave_sterilizer north",
          "E": "pharmacy_glass_cabinet north condition=empty", "C": "pharmacy_glass_cabinet north condition=collapsed"})
    for x, state in ((50, "on"), (54, "broken")):
        w.place_military_bed(x, y, 34, "south")                                                         # -> apoc_medical:surgery_bed
        put(w, x, 11, 34, f"surgical_lamp south state={state}", floor=False)
    put(w, 56, y, 37, "crash_cart west", loot_marks(base=20))                                           # Unlocked #23
    put(w, 56, y + 2, 35, "xray_lightbox west state=on", floor=False)
    put(w, 45, y + 2, 31 + 1, "bunker_wall_clock south state=broken", floor=False)
    corridor_walls(w, y, (8, 27, 2, "hospital_wayfinding_sign south symbol=clinic"), (13, 27, 1, "fire_extinguisher south"),
                   (10, 30, 1, "quarantine_notice_board north"), (46, 27, 1, "quarantine_notice_board south"),
                   (50, 27, 2, "bunker_wall_clock south state=broken"), (54, 30, 2, "hospital_wayfinding_sign north symbol=biohazard"))
    lamps(w, 11, [(45, 37), (52, 40, "broken")])
    spill(w, y, [(50, 35, 3), (51, 35, 3), (50, 36, 2), (49, 37, 2), (48, 38, 1), (54, 35, 2), (45, 39, 1), (51, 41, 2)])


def third_floor(w: VoxelWorld) -> None:
    """3F: the last who stayed, and what they built against the stairs."""
    y = 14

    def wall(x0: int, z0: int, x1: int, z1: int) -> None:
        partition(w, x0, z0, x1, z1, y, 16, TILE_FOOT, TILE_WALL)

    # The spine, a barricade at each end of the stairs' landing
    for x, z, spec in (
        (8, 27, "crate_stack"), (8, 28, "paper_box_stack east"), (12, 30, "waiting_bench north"), (13, 30, "waiting_bench north"), (15, 27, "wheeled_gurney east"),
        (22, 29, "sandbag west layers=2 damaged=false"), (22, 30, "sandbag west layers=2 damaged=true"), (22, 27, "sandbag west layers=1 damaged=true"),
        (31, 27, "sandbag east layers=2 damaged=false"), (31, 28, "sandbag east layers=2 damaged=true"), (32, 30, "ballistic_shield_wall east"),
        (33, 29, "fallen_door north"), (34, 27, "body_bag east"), (36, 28, "wood_debris north"), (41, 27, "photocopier south"), (40, 30, "body_bag north"),
        (46, 30, "wheeled_gurney east"), (48, 27, "paper_box_stack south"), (49, 27, "paper_box_stack south"), (52, 30, "crate_stack"), (53, 30, "crate_stack"),
        (55, 28, "planter west"), (24, 30, "ash_scorch_decal north"), (30, 29, "ash_scorch_decal east"), (51, 28, "scattered_papers north"),
        (28, 31, "crate_stack"), (24, 31, "sandbag south layers=2 damaged=true"), (37, 31, "planter south"), (38, 26, "crate_stack"), (39, 31, "planter south"), (36, 26, "planter north"),
    ):
        put(w, x, y, z, spec)
    for x, state in ((11, "on"), (16, "broken"), (24, "broken"), (33, "on"), (38, "broken"), (47, "on"), (54, "off")):
        lamps(w, 16, [(x, 28, state)])
    for x, facing in ((20, "east"), (42, "west"), (44, "east")):
        put(w, x, y + 2, 28, f"exit_sign {facing} state={'broken' if x == 42 else 'on'}", floor=False)
    spill(w, y, [(23, 29, 2), (28, 29, 3), (29, 28, 2), (32, 28, 3), (33, 28, 2), (35, 28, 2), (37, 29, 1)])

    # The last camp (X=7..17, Z=7..25)
    wall(18, 7, 18, 25)
    w.place_double_swing_door(18, y, 16, "east")
    lay(w, 7, y, 7, """
        cB.B.B.B..k
        ..........k
        .......|...
        -----..|...
        W.......T..
        W......HlH.
        ...bb...H..
        ...tt......
        ...bb......
        R..........
        h..........
        ...........
        ....kk.....
        ....k.....K
        .....F....K
        ...z...z..K
        ...........
        ...........
        Czz.zz.z..g
    """, {**MEDICAL, "c": "clothing_rack south", "B": "bunk2 north", "k": "crate_stack", "W": "water_jerrycan east", "T": "folding_table south + paper_box_stack south",
          "H": "floor_cushion north", "l": "low_table north", "t": "mess_table south", "b": "mess_bench south", "R": "radio_station east", "h": "swivel_chair north",
          "K": "supply_pallet west", "F": "field_stove north state=off", "z": "sleeping_bag south", "C": "crate_stack"})
    put(w, 7, y, 22, "transit_case east", loot_marks(base=24))                                          # Unlocked #28
    put(w, 17, y + 1, 12, "military_bulletin_board west", floor=False)
    put(w, 12, y + 2, 25, "quarantine_notice_board north", floor=False)
    put(w, 13, y, 22, "scattered_papers east")
    put(w, 11, y, 21, "ash_scorch_decal north")
    lamps(w, 16, [(12, 11), (10, 20, "broken"), (15, 22)])
    spill(w, y, [(15, 17, 2), (16, 16, 3), (14, 18, 1)])

    # Where they fought for the stairs (X=19..33, Z=7..25)
    lay(w, 19, y, 7, """
        i^m|^i.....m^i.
        ...|...........
        ...............
        ...............
        .......bbb.....
        ...............
        S..............
        SS.............
        ............SS.
        ...............
        ...............
        B..............
        ...............
        t..........d...
        ss.ss......s.ss
        ............x..
    """, {**MEDICAL, "S": "medical_screen south", "t": "folding_table west", "s": "sandbag south layers=2 damaged=false", "x": "wood_debris south", "B": "biohazard_bin west"})
    put(w, 21, y, 20, "crate_stack")
    put(w, 33, y, 20, "crate_stack")
    put(w, 29, y, 23, "fallen_door west")
    put(w, 24, y, 19, "ballistic_shield_wall south")
    put(w, 22, y, 24, "body_bag east")
    lay(w, 21, y, 12, """
        RRR.
        R...
        ....
        ..d.
    """, {"R": "reception_counter south", "d": "body_bag east"})
    put(w, 21, y + 1, 12, "paper_box_stack south")
    put(w, 23, y + 1, 12, "vital_monitor south state=broken")
    for x, z, spec in ((28, 9, "scattered_papers west"), (30, 10, "wheeled_gurney south"), (24, 10, "wheelchair east"), (29, 18, "crate_stack"), (22, 16, "swivel_chair east"),
                       (30, 16, "wood_debris west"), (20, 10, "scattered_papers north")):
        put(w, x, y, z, spec)
    for x, z in ((20, 19), (29, 20), (31, 24)):
        put(w, x, y, z, "ash_scorch_decal north")
    for x, facing in ((33, "west"),):
        put(w, x, y + 1, 21, f"bullet_holes {facing} face=wall", floor=False)
    lamps(w, 16, [(22, 10), (30, 12, "broken"), (21, 18, "broken"), (31, 22)])
    spill(w, y, [(23, 23, 3), (22, 22, 2), (30, 22, 3), (30, 23, 2), (32, 19, 2), (27, 12, 2), (25, 12, 1)])

    # Laboratory (X=7..16, Z=32..42)
    lay(w, 7, y, 32, """
        CIIRRRRT..
        ..........
        ..........
        ..........
        ..........
        ..........
        .RRRRR...x
        .UUUUU...x
        ..........
        ..........
        DD......SB
    """, {**MEDICAL, "C": "biosafety_cabinet south state=on", "I": "bio_incubator south state=on", "R": "reception_counter north", "U": "reception_counter south",
          "T": "tank south state=broken", "x": "industrial_shelf west condition=empty", "D": "cryo_dewar north", "S": "scrub_sink north"})
    for x in range(10, 14):
        w.set(x, y, 32, "apoc_facility:reception_counter", {"facing": "south"})
    for x, z, spec in ((10, 32, "lab_microscope_set south"), (11, 32, "lab_centrifuge south"), (13, 32, "rugged_terminal south state=on"),
                       (8, 38, "lab_microscope_set north"), (10, 38, "paper_box_stack north"), (12, 38, "lab_centrifuge north"), (11, 39, "lab_microscope_set south")):
        put(w, x, y + 1, z, spec)
    put(w, 10, y, 42, "medical_refrigerator north", loot_marks(base=24))                                # Unlocked #24
    put(w, 12, y, 42, "pharmacy_glass_cabinet north condition=stocked", loot_marks(base=22))            # Unlocked #25
    put(w, 11, y, 34, "swivel_chair north")
    put(w, 14, y, 33, "broken_glass_debris south")
    put(w, 13, y, 40, "scattered_papers west")
    lamps(w, 16, [(10, 35), (14, 37), (11, 40, "broken")])
    spill(w, y, [(14, 34, 2), (13, 35, 1)])

    # The meeting room they ran it from (X=18..29, Z=32..42)
    wall(30, 32, 30, 42)
    w.clear_air(30, y, 36, 30, y + 1, 36)
    w.place_door(30, y, 36, "apoc_facility:hospital_swing_door", "east")
    lay(w, 18, y, 32, """
        P...........
        ............
        ............
        ............
        ....v.v.....
        ...>TTTT....
        ...>MTTT....
        ....^...^...
        ............
        K...........
        Kr....w..s.P
    """, {"P": "planter north", "v": "folding_chair south", "^": "folding_chair north", ">": "folding_chair east", "T": "mess_table south", "M": "mess_table south",
          "K": "paper_box_stack east", "r": "radio_station north", "w": "wheelchair north", "s": "steel_bookshelf north condition=empty"})
    put(w, 23, y + 1, 37, "rugged_terminal north state=off")
    put(w, 25, y + 1, 38, "paper_box_stack west")
    put(w, 22, y + 2, 42, "briefing_board north", floor=False)
    put(w, 25, y + 2, 42, "military_bulletin_board north", floor=False)
    for x, z, facing in ((24, 40, "north"), (27, 37, "east"), (21, 35, "west")):
        put(w, x, y, z, f"scattered_papers {facing}")
    lamps(w, 16, [(24, 37), (20, 41, "broken"), (27, 34)])

    # Before the director's door (X=31..41, Z=32..42)
    lay(w, 31, y, 32, """
        PsssP......
        ...........
        ...........
        ...........
        ...........
        c..........
        ...........
        ...........
        .|.|.|....r
        h|h|.|....r
        D|D|D|...kr
    """, {**MEDICAL, "P": "planter south", "c": "photocopier east", "|": "cubicle_partition east", "h": "swivel_chair south", "D": "office_desk north",
          "r": "steel_bookshelf west condition=empty", "k": "paper_box_stack north"})
    put(w, 31, y + 1, 42, "crt_monitor north")
    put(w, 33, y + 1, 42, "crt_monitor north")
    put(w, 35, y + 1, 42, "paper_box_stack north")
    lay(w, 35, y, 35, "nnn\nsss", MEDICAL)
    put(w, 35, y, 39, "swivel_chair west")
    put(w, 38, y, 38, "body_bag east")
    for x, z in ((33, 38), (36, 34), (39, 40)):
        put(w, x, y, z, "scattered_papers east")
    lamps(w, 16, [(34, 38, "broken"), (38, 34)])
    spill(w, y, [(37, 38, 2), (37, 37, 1)])

    # The director's office (X=43..56, Z=32..42)
    lay(w, 43, y, 32, """
        P.rrrrr......P
        ..............
        ..............
        .......g.D....
        .........Dh...
        .......g.D....
        ...n..........
        ..HlH.........
        ...s..........
        ..............
        Pc..T...zk...P
    """, {**MEDICAL, "P": "planter north", "r": "steel_bookshelf south condition=empty", "g": "swivel_chair east", "D": "office_desk east", "h": "swivel_chair west",
          "n": "waiting_bench south", "s": "waiting_bench north", "c": "clothing_rack north", "l": "low_table north", "H": "floor_cushion north", "T": "tv_old north", "z": "sleeping_bag south", "k": "water_jerrycan north"})
    put(w, 52, y + 1, 36, "crt_monitor east")
    put(w, 52, y + 1, 37, "paper_box_stack east")
    put(w, 56, y, 34, "medical_file_cabinet west", loot_marks(base=22))                                 # Unlocked #26
    put(w, 56, y, 36, "locker west", loot_marks(base=22))                                               # Unlocked #27
    put(w, 56, y, 38, "steel_bookshelf west condition=empty")
    put(w, 53, y + 2, 32, "bunker_wall_clock south state=broken", floor=False)
    put(w, 48, y + 2, 42, "briefing_board north", floor=False)
    for x, z, facing in ((51, 38, "north"), (54, 34, "east"), (47, 34, "south")):
        put(w, x, y, z, f"scattered_papers {facing}")
    lamps(w, 16, [(46, 36), (53, 36, "broken"), (53, 41)])
    spill(w, y, [(54, 37, 3), (54, 38, 2)])

    # Pathology (X=35..56, Z=7..25, round the serum vault): suits first, jars behind, benches in front
    lay(w, 35, y, 7, """
        HH.xrrrrrrrrr.TOTOTB
        ....................
        ....................
        w...................
        B...................
    """.replace("O", "."), {**MEDICAL, "H": "hazmat_rack south", "x": "decon_shower_frame south", "r": "pharmacy_glass_cabinet south condition=empty",
          "T": "tank south state=on", "B": "biohazard_bin west"})
    lay(w, 49, y, 11, """
        ..T.T...
        ........
        ........
        ......RR
        ......RR
    """.replace("RR", ".R"), {"T": "tank north state=broken", "R": "reception_counter west"})
    put(w, 56, y + 1, 14, "lab_microscope_set west")
    put(w, 56, y + 1, 15, "lab_centrifuge west")
    put(w, 52, y, 12, "broken_glass_debris north")
    put(w, 54, y, 10, "broken_glass_debris east")
    lay(w, 53, y, 17, "RRR\nUUU", {"R": "reception_counter north", "U": "reception_counter south"})
    put(w, 54, y + 1, 17, "lab_microscope_set north")
    put(w, 53, y + 1, 18, "lab_centrifuge south")
    put(w, 55, y + 1, 18, "paper_box_stack south")
    for x, z, spec in ((35, 20, "photocopier east"), (42, 9, "crate_stack"), (45, 8, "wheeled_gurney east"), (47, 19, "wheeled_gurney east"), (43, 18, "folding_table north"),
                       (38, 18, "planter west"), (38, 23, "wheeled_gurney east"), (49, 23, "cryo_dewar west"), (49, 16, "cryo_dewar west")):
        put(w, x, y, z, spec)
    put(w, 43, y + 1, 18, "water_jerrycan north")
    lay(w, 41, y, 20, """
        CRRRC.
        .UUU..
        ......
        t....t
        ......
        LLLLL.
    """, {"C": "reception_counter west", "R": "reception_counter north", "U": "reception_counter south", "t": "field_operating_table west",
          "L": "morgue_locker north + morgue_locker north"})
    put(w, 43, y + 1, 20, "lab_microscope_set north")
    put(w, 44, y + 1, 21, "lab_centrifuge south")
    put(w, 41, y + 1, 20, "paper_box_stack west")
    put(w, 41, 16, 23, "surgical_lamp west state=on", floor=False)
    put(w, 46, 16, 23, "surgical_lamp west state=broken", floor=False)
    put(w, 56, y, 20, "first_aid_kit west", loot_marks(base=20))                                        # Unlocked #29
    lay(w, 48, y, 25, "ISS..B.CC", {"I": "bio_incubator north state=on", "S": "scrub_sink north", "B": "biohazard_bin north", "C": "biosafety_cabinet north state=on"})
    put(w, 36, y, 22, "body_bag east")
    put(w, 43, y, 23, "scattered_papers north")
    corridor_walls(w, y, (11, 27, 2, "hospital_wayfinding_sign south symbol=biolab"), (16, 27, 1, "quarantine_notice_board south"),
                   (8, 30, 1, "fire_extinguisher north"), (16, 30, 2, "broadcast_speaker north state=broken"),
                   (45, 27, 1, "quarantine_notice_board south"), (52, 27, 2, "hospital_wayfinding_sign south symbol=biohazard"),
                   (49, 30, 1, "fire_extinguisher north"))
    lamps(w, 16, [(37, 10), (44, 8, "broken"), (53, 9), (37, 21, "broken"), (52, 18), (54, 24, "broken")])
    spill(w, y, [(41, 24, 2), (42, 24, 1), (46, 24, 2), (52, 13, 2), (37, 22, 1)])


def roof(w: VoxelWorld) -> None:
    """The roof: they were told to wait by the letter H."""
    y = 19
    for x, z, spec in (
        (36, 20, "stretcher west"), (36, 22, "stretcher west"), (36, 25, "stretcher west"), (36, 21, "iv_stand east"), (34, 28, "body_bag north"), (36, 28, "body_bag north"),
        (38, 31, "body_bag north"), (40, 31, "body_bag north"), (42, 31, "body_bag north"), (52, 20, "wheelchair west"), (52, 26, "wheeled_gurney north"),
        (45, 26, "ash_scorch_decal north"), (51, 30, "floodlight west state=broken"), (37, 17, "floodlight east state=off"), (44, 32, "crate_stack"),
        (33, 23, "crate_stack"), (33, 24, "crate_stack"), (32, 24, "water_jerrycan west"), (10, 35, "crate_stack"), (13, 35, "paper_box_stack north"),
        (14, 37, "sleeping_bag east"), (14, 39, "folding_table north"), (15, 39, "folding_chair west"), (22, 13, "satellite_dish south"),
    ):
        put(w, x, y, z, spec)
    for x, z in ((10, 16), (10, 20), (16, 25), (50, 9), (53, 9)):
        big(w, "rooftop_ac_unit", x, y, z, "south")
    big(w, "rooftop_water_tank", 21, y, 33, "south")
    big(w, "rooftop_water_tank", 24, y, 33, "south")
    for x, z in ((33, 10), (36, 10), (39, 10), (20, 25), (32, 36), (38, 38), (53, 36)):
        put(w, x, y, z, "roof_vent south")
    spill(w, y, [(39, 26, 1), (37, 23, 2), (43, 30, 2)])
