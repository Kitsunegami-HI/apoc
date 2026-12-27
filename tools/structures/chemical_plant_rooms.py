"""What stands in the rooms of the chemical plant (build_chemical_plant.py). Each room begins with what it is and what was last done in it.

Twelve came on that night. In the locker room stand twelve pairs of street shoes; before the gate eleven pairs of boots in a row; the
twelfth is in the master control room. No notes, no bodies: whoever counts will find it.
"""
from __future__ import annotations

from chemical_plant_shell import CONCRETE, GIRDER, GRATE, QUAY, RAIL, SHELL, TRUSS, Plant
from fitter import A, AIR
from nbt_writer import DIR_VEC
from room_kit import BARE, EMPTY, FALLEN, RACK, SHELF, Rooms, count

# Cells one has to get through that no door marks: stair heads and feet, curtains, shutters, gaps in walls.
WAYS = [
    *((x, 1, z) for x in range(68, 74) for z in (91, 90)), (61, 1, 62), (62, 1, 62), (61, 7, 70), (62, 7, 70), (62, 7, 73), (63, 7, 73), (64, 12, 80),
    (57, 1, 83), (57, 1, 84), (59, 1, 83), (59, 1, 84), (53, 1, 90), (61, 1, 78), (62, 1, 78), (61, -5, 85), (62, -5, 85),
    (59, -1, 57), (60, -1, 57), (83, -1, 45), (84, -1, 45), (59, 1, 61), (60, 1, 61), (83, 1, 41), (84, 1, 41),
    (99, 1, 81), (100, 1, 81), (101, 1, 81), (102, 1, 81), (110, 1, 61), (111, 1, 61), (110, 7, 69), (111, 7, 69), (100, 1, 72), (101, 1, 72),
    (100, -5, 79), (101, -5, 79), (98, 7, 72), (98, 7, 73), (90, 7, 72), (90, 7, 73), (49, 7, 44), (49, 7, 45), (50, 7, 44), (50, 7, 45),
    (15, 1, 104), (15, 1, 106), (35, 1, 105), (36, 1, 105), (37, 1, 104), (38, 1, 104), (40, -5, 104), (41, -5, 104), (37, 7, 97), (38, 7, 97), (36, 7, 97),
    (36, 7, 103), (37, 7, 103), (36, 7, 105), (37, 7, 105), (40, 7, 97), (41, 7, 97), (40, 12, 103), (41, 12, 103),
    (115, 1, 87), (116, 1, 87), (115, -5, 94), (116, -5, 94), *((x, 1, 30) for x in range(112, 116)), *((x, 1, z) for x in range(112, 116) for z in (22, 24)),
]
# On top of a tank and at the head of the first column: one climbs there.
UP_A_LADDER = [(9, 12, 43), (13, 12, 61), (26, 31, 78)]


def shoes(r: Rooms, y: int, cells, facing: str) -> None:
    for k, (x, z) in enumerate(cells):
        r.set("left_behind", x, y, z, facing, thing=("trainers", "sandals", "indoor_shoes", "trainers")[k % 4])


# --------------------------------------------------------------------------------------------------------- the office, ground floor

def lockers(p: Plant, r: Rooms, box) -> None:
    """The changing room (X11..19, Z106..115): twelve lockers, twelve pairs of street shoes. Nobody came back to change."""
    p.fill("mall_terrazzo_tile", 11, 0, 106, 19, 0, 115)
    for x in range(13, 19):
        box("locker north", x, 1, 109, 16)
        box("locker south", x, 1, 110, 16)
    shoes(r, 1, [(x, 108) for x in range(13, 19)], "south")
    shoes(r, 1, [(x, 111) for x in range(13, 19)], "north")
    r.plan(11, 1, 106, """
        k . . . . . . . .
        b . . . . . . . .
        b . . . . . . . .
        b . # # # # # # .
        b . # # # # # # .
        . . . . . . . . w
        c . . . . . . . w
        c . . . . . . . .
        . . . . . . . . t
        h h . n n n . q q
    """, {"k": "laundry_rack east", "b": "mess_bench east", "c": "clothing_rack east", "w": "barracks_washbasin west", "h": "paper_box_stack north",
          "n": "mess_bench north", "q": "water_dispenser_military north", "t": "mall_trash_bin west"})
    r.set("bunker_wall_clock", 14, 4, 106, "south", state="broken")
    r.set("factory_safety_sign", 17, 3, 106, "south", symbol="hard_hat")
    r.set("exit_sign", 19, 4, 108, "west", state="on")
    r.set("fire_extinguisher", 19, 2, 110, "west")
    r.set("vent_grate", 19, 4, 113, "west")
    r.tray(5, 113, 11, 19)
    r.lamps(5, [(14, 112), (18, 114)], broken=[(18, 114)])
    r.lamps(4, [(14, 107)])


def showers(p: Plant, r: Rooms, box) -> None:
    """The showers (X11..19, Z97..104): somebody heard it with the water running; the trolley of towels stands across the way."""
    p.fill("clinical_tile", 11, 0, 97, 19, 0, 104)
    for x0, y0, z0, x1, y1, z1 in ((11, 1, 105, 19, 4, 105), (20, 1, 97, 20, 4, 104)):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    if not p.is_air(x, y, z):
                        p.set("hospital_dado_tile" if y == 1 else "clinical_tile", x, y, z)
    for x in (13, 16):
        p.fill("clinical_tile", x, 1, 97, x, 3, 99)
    for y in (2, 3):
        for x in range(12, 17):
            if x not in (13, 16):
                p.set("window_frosted", x, y, 96, "north", condition="broken" if x == 14 else "whole")
        for z in range(98, 102):
            p.set("window_frosted", 10, y, z, "west", condition="broken" if z == 100 else "whole")
    r.plan(11, 1, 97, """
        . . # . . # . . .
        s s # s s # . . b
        . . # . . # . . b
        . . . . . . . . b
        . . . . . . . . .
        m . . m m m . . c
        m . . . . . . . .
        . . . . . . t . t
    """, {"s": "decon_shower_frame south", "b": "barracks_washbasin west", "m": "mess_bench east", "c": "wheeled_gurney west", "t": "barracks_toilet north"}
           | {"m": "mess_bench south"})
    r.set("cubicle_partition", 18, 1, 104, "west")
    r.set("vent_grate", 18, 4, 97, "south")
    r.set("exhaust_fan", 15, 4, 97, "south", state="off")
    r.set("rust_stain_decal", 12, 1, 99, "north", face="floor")
    r.set("rust_stain_decal", 15, 1, 100, "north", face="floor")
    r.set("broken_glass_debris", 14, 1, 97)
    r.set("bunker_wall_pipes", 14, 4, 97, "south")
    r.set("bunker_wall_pipes", 12, 4, 97, "south")
    r.lamps(4, [(13, 101), (18, 101)], broken=[(13, 101)], name="mall_ceiling_light")


def sick_bay(p: Plant, r: Rooms, box) -> None:
    """The sick bay (X21..32, Z97..103): one was brought in and laid on the table; a second stretcher is made up, and nobody came on it."""
    p.fill("clinical_tile", 21, 0, 97, 32, 0, 103)
    for x in range(21, 34):
        for y in range(1, 6):
            for z in range(97, 105):
                if p.w.get(x, y, z)[0] == A + "town_plaster_white" and (x == 33 or z == 104):
                    p.set("hospital_dado_tile" if y == 1 else "clinical_tile", x, y, z)
    r.set("military_hospital_bed_head", 22, 1, 98, "north")
    r.set("military_hospital_bed_foot", 22, 1, 99, "north")
    r.put("vital_monitor east state=broken", 21, 1, 97)
    r.put("iv_stand south", 23, 1, 98)
    r.set("surgical_lamp", 22, 4, 99, "north", state="off")
    box("medicine_cabinet south", 25, 1, 97, 24)
    box("medical_refrigerator south", 26, 1, 97, 26)
    box("crash_cart west", 24, 1, 100, 24)
    box("first_aid_kit west", 32, 1, 101, 22)
    r.put("ward north", 29, 1, 97)
    r.put("ward north", 31, 1, 97)
    r.put("ward_curtain east", 30, 1, 97)
    r.put("ward_curtain east", 30, 1, 98)
    r.put("stretcher west", 28, 1, 101)
    r.put("wheelchair south", 32, 1, 99)
    r.put("desk south", 22, 1, 102)
    r.put("scrub_sink east", 21, 1, 101)
    r.put("pharmacy_glass_cabinet north condition=empty", 29, 1, 103)
    r.put("pharmacy_glass_cabinet north condition=empty", 30, 1, 103)
    r.put("biohazard_bin west", 32, 1, 103)
    r.put("medical_screen east", 24, 1, 98)
    r.set("blood_decal", 23, 1, 100, None)
    r.set("blood_decal", 24, 1, 101, None)
    r.set("blood_decal", 25, 1, 102, None)
    r.set("xray_lightbox", 32, 3, 100, "west", state="off")
    r.set("hospital_wayfinding_sign", 24, 3, 103, "north", symbol="clinic")
    r.set("bunker_wall_clock", 29, 4, 103, "north", state="off")
    r.set("vent_grate", 21, 4, 100, "east")
    r.lamps(5, [(25, 100), (30, 100)], broken=[(30, 100)], name="cleanroom_light_panel")


def dispatchers(p: Plant, r: Rooms, box) -> None:
    """The dispatchers' room (X21..30, Z109..115): the board stands at the way out, the chairs lie as they were pushed back."""
    p.fill("mall_terrazzo_tile", 21, 0, 109, 30, 0, 115)
    r.plan(21, 1, 109, """
        s s . . . . . . p .
        . . . . . . . . . .
        . . T T . T T . . r
        . . . . . . . . . r
        g . c . . . c . . .
        g . . . . . . . . b
        d d . e . e . . f f
    """, {"s": SHELF.format("south") + " x2", "p": "photocopier south", "T": "folding_table north", "r": SHELF.format("west"), "g": "clothing_rack east",
          "b": "mall_trash_bin west", "d": "paper_box_stack north", "e": "waiting_bench north", "c": "swivel_chair south"} | {"f": "cargo_rack north condition=empty"})
    r.set("radio_station", 23, 2, 111, "south", state="broken")
    r.set("scattered_papers", 27, 2, 111)
    r.set("briefing_board", 21, 3, 111, "east")
    box("customs_file_cabinet west", 30, 1, 110, 20)
    r.set("scattered_papers", 24, 1, 112)
    r.set("bunker_wall_clock", 26, 4, 109, "south", state="off")
    r.set("factory_safety_sign", 21, 3, 113, "east", symbol="toxic_gas")
    r.set("broadcast_speaker", 30, 4, 113, "west", state="off")
    r.set("electric_breaker", 30, 3, 109, "west", state="off")
    r.tray(5, 110, 21, 30)
    r.lamps(5, [(24, 112), (29, 112)], broken=[(29, 112)])


def lobby(p: Plant, r: Rooms, box) -> None:
    """The lobby (X32..41, Z105..115): the visitors' book is open at that afternoon; the last line has no time of leaving."""
    p.fill("mall_terrazzo_tile", 21, 0, 105, 41, 0, 107)
    p.fill("mall_terrazzo_tile", 32, 0, 105, 41, 0, 115)
    p.fill("mall_terrazzo_tile", 34, 0, 97, 39, 0, 104)
    r.plan(32, 1, 108, """
        . . C C C C . . . .
        . . . . . C . . . .
        . . a . . C . . . w
        . . . . . . . . . w
        s . . . . . . . . w
        s . . . . . . . . .
        . . . . . . . . . t
        g . m . . p . v v .
    """, {"C": "reception_counter north", "a": "swivel_chair north", "w": "waiting_bench west", "s": SHELF.format("east"), "g": "planter north", "m": "photocopier north",
          "p": "planter north", "v": "waiting_bench north", "t": "mall_trash_bin west"})
    box("customs_file_cabinet north", 33, 1, 115, 20)
    r.set("scattered_papers", 35, 2, 108, "north")
    r.set("crt_monitor", 36, 2, 108, "south")
    r.set("left_behind", 34, 2, 108, "north", thing="satchel")
    r.set("standing_board", 41, 1, 109, "west", text="1")
    r.set("bunker_wall_clock", 32, 4, 111, "east", state="off")
    r.set("factory_safety_sign", 40, 3, 105, "south", symbol="hard_hat")
    r.set("exit_sign", 41, 4, 106, "west", state="on")
    r.set("security_camera", 32, 5, 109, "east", state="broken")
    r.set("fire_extinguisher", 32, 2, 114, "east")
    r.set("scattered_papers", 38, 1, 111)
    r.set("leaf_litter", 40, 1, 108)
    r.set("hospital_wayfinding_sign", 27, 3, 105, "south", symbol="clinic")
    # The passage
    r.put("waiting_bench south", 22, 1, 105)
    r.put("waiting_bench south", 23, 1, 105)
    r.put("wheeled_gurney east", 30, 1, 105)
    r.put("water_dispenser_military south", 29, 1, 105)
    r.set("fire_extinguisher", 28, 2, 107, "north")
    r.set("bunker_wall_pipes", 31, 4, 105, "south")
    r.set("scattered_papers", 28, 1, 107)
    r.lamps(5, [(24, 106), (30, 106), (36, 106), (36, 112), (40, 113)], broken=[(24, 106), (40, 113)])
    # Under and round the stairs
    r.put("paper_box_stack east", 34, 1, 102)
    r.put("crate_stack", 34, 1, 101)
    r.put("cable_reel east", 34, 1, 99)
    r.set("fire_extinguisher", 34, 2, 100, "east")
    r.set("exit_sign", 36, 3, 97, "south", state="on")
    r.lamps(5, [(35, 100)])


# ---------------------------------------------------------------------------------------------------------- the office, upper floor

def laboratory(p: Plant, r: Rooms, box) -> None:
    """The wet laboratory (X23..32, Z97..103): two runs half done on the islands, under hoods that sucked until they broke."""
    for x0, x1 in ((24, 26), (29, 31)):
        for x in range(x0, x1 + 1):
            r.put("canteen_counter south", x, 7, 99)
            r.put("canteen_counter north", x, 7, 100)
        p.set("vent_duct", x0 + 1, 10, 99, "north")
        p.set("vent_duct", x0 + 1, 10, 100, "north")
        p.set("vent_duct", x0 + 1, 10, 98, "north")
        p.set("vent_duct", x0 + 1, 10, 97, "north")
    r.set("lab_centrifuge", 24, 8, 99, "south")
    r.set("lab_microscope_set", 26, 8, 99, "south")
    r.set("lab_microscope_set", 25, 8, 100, "north")
    r.set("scattered_papers", 24, 8, 100)
    r.set("lab_centrifuge", 31, 8, 100, "north")
    r.set("lab_microscope_set", 29, 8, 99, "south")
    r.set("crt_monitor", 30, 8, 100, "north")
    r.plan(23, 7, 97, """
        . . B B . A H . h .
        . . . . . . . . . .
        . # # # . . # # # .
        . # # # . . # # # .
        . . o . . . . o . .
        k . . . . . . . . j
        k q . . . . . e e j
    """, {"B": "biosafety_cabinet south state=broken", "A": "autoclave_sterilizer south", "H": "hepa_air_scrubber south state=off", "h": "hazmat_rack south",
          "o": "bar_stool north", "k": "scrub_sink east", "q": "biohazard_bin north", "e": "paper_box_stack north", "j": "cryo_dewar west"})
    box("hardware_shelf south condition=stocked", 23, 7, 97, 24)
    box("industrial_shelf south condition=stocked", 24, 7, 97, 24)
    r.set("factory_safety_sign", 32, 9, 99, "west", symbol="corrosive")
    r.set("bunker_wall_clock", 29, 9, 103, "north", state="broken")
    r.set("rust_stain_decal", 27, 7, 101, "north", face="floor")
    r.set("broken_glass_debris", 28, 7, 98)
    r.set("vent_grate", 32, 9, 101, "west")
    r.lamps(10, [(27, 101), (28, 98), (31, 102)], broken=[(31, 102)], name="cleanroom_light_panel")


def upper_passage(p: Plant, r: Rooms, box) -> None:
    """The passage between the glass walls (X23..41, Z105..107): one set of prints goes up, many came down."""
    r.put("waiting_bench south", 33, 7, 105)
    r.put("waiting_bench south", 34, 7, 105)
    r.put("biohazard_bin south", 27, 7, 105)
    r.put("hepa_air_scrubber north state=broken", 26, 7, 107)
    r.put("wheeled_gurney west", 35, 7, 107)
    r.put("paper_box_stack north", 40, 7, 107)
    r.put("cryo_dewar south", 24, 7, 105)
    r.set("scattered_papers", 29, 7, 107)
    r.set("scattered_papers", 33, 7, 106)
    r.set("hospital_wayfinding_sign", 27, 9, 107, "north", symbol="biolab")
    r.set("fire_extinguisher", 41, 8, 105, "west")
    r.set("factory_safety_sign", 41, 9, 106, "west", symbol="corrosive")
    r.set("exit_sign", 35, 9, 105, "south", state="on")
    r.tray(10, 105, 23, 41)
    r.lamps(10, [(25, 106), (31, 106), (38, 106)], broken=[(25, 106)], name="cleanroom_light_panel")
    # The landing, and the hut over it on the roof
    r.put("crate_stack", 34, 7, 97)
    r.put("paper_box_stack east", 34, 7, 98)
    r.set("fire_extinguisher", 34, 8, 101, "east")
    r.set("factory_safety_sign", 35, 9, 97, "south", symbol="hard_hat")
    r.lamps(10, [(35, 101)])
    box("industrial_toolbox east", 34, 12, 98, 24)
    r.put("crate_stack x2", 34, 12, 97)
    r.put("folding_table north", 36, 12, 98)
    r.put("folding_chair north", 36, 12, 99)
    r.put("sleeping_bag east", 35, 12, 103)
    r.set("left_behind", 36, 13, 98, "south", thing="flask")
    r.lamps(15, [(37, 100)], broken=[(37, 100)])


def archive(p: Plant, r: Rooms, box) -> None:
    """The archive (X11..26, Z110..115): every drawer has been pulled, and one file is gone; nothing else was touched."""
    p.fill("mall_terrazzo_tile", 11, 6, 110, 26, 6, 115)
    p.fill("mall_terrazzo_tile", 23, 6, 109, 26, 6, 109)
    for x in (13, 15, 17, 19, 21):
        for z in (111, 112, 113):
            r.put(SHELF.format("west" if x % 4 == 1 else "east") + " x2", x, 7, z)
    r.put("industrial_shelf east condition=collapsed", 11, 7, 111)
    for z in (112, 113):
        r.put(SHELF.format("east") + " x2", 11, 7, z)
    box("medical_file_cabinet north", 18, 7, 115, 24)
    box("customs_file_cabinet north", 19, 7, 115, 24)
    box("steel_bookshelf north condition=stocked", 26, 7, 115, 22)
    r.put("desk west", 24, 7, 112)
    r.put("paper_box_stack north", 25, 7, 115)
    r.put("paper_box_stack west", 26, 7, 111)
    r.put("paper_box_stack east", 11, 7, 115)
    r.put("photocopier north", 17, 7, 115)
    for x, z in ((14, 112), (16, 114), (18, 114), (20, 113), (22, 113), (23, 113)):
        r.set("scattered_papers", x, 7, z)
    r.set("bunker_wall_clock", 16, 9, 110, "south", state="broken")
    r.set("vent_grate", 20, 9, 110, "south")
    r.set("bunker_wall_pipes", 12, 9, 110, "south")
    r.set("bunker_wall_pipes", 13, 9, 110, "south")
    r.tray(10, 111, 11, 26)
    r.lamps(10, [(12, 114), (18, 110), (24, 113)], broken=[(12, 114)])


def cold_room(p: Plant, r: Rooms, box) -> None:
    """The cold room (X28..33, Z109..115): it thawed when the current went; one column burst, and what was in it dried in a ring."""
    r.put("tank east state=on", 28, 7, 110)
    r.put("tank east state=broken", 28, 7, 112)
    r.put("tank east state=off", 28, 7, 114)
    r.set("broken_glass_debris", 29, 7, 112, "east")
    r.set("rust_stain_decal", 30, 7, 112, "east", face="floor")
    r.put("cryo_dewar west", 33, 7, 110)
    r.put("cryo_dewar west", 33, 7, 111)
    r.put("bio_incubator west state=broken", 33, 7, 112)
    r.put("bio_incubator west state=off", 33, 7, 113)
    box("medical_refrigerator north", 30, 7, 115, 28)
    box("pharmacy_glass_cabinet north condition=stocked", 31, 7, 115, 26)
    box("medicine_cabinet north", 32, 7, 115, 26)
    r.put("biohazard_bin west", 33, 7, 115)
    r.set("vent_grate", 33, 9, 111, "west")
    r.set("exhaust_fan", 33, 9, 114, "west", state="broken")
    r.set("factory_safety_sign", 28, 9, 109, "east", symbol="corrosive")
    r.lamps(10, [(30, 111), (31, 114)], broken=[(31, 114)], name="cleanroom_light_panel")


def quality(p: Plant, r: Rooms, box) -> None:
    """Quality (X35..41, Z109..115): all of that afternoon's samples had passed; the stamp still lies on the last sheet."""
    p.fill("mall_terrazzo_tile", 35, 6, 109, 41, 6, 115)
    r.plan(35, 7, 109, """
        s . . . . . t
        s . . . . . t
        . . . . . . .
        . . . . . . .
        p . . . . . .
        . . . . . . h
        . . b . . g h
    """, {"s": SHELF.format("east"), "t": SHELF.format("west"), "p": "photocopier east", "b": "mall_trash_bin north", "g": "planter north", "h": "paper_box_stack west"})
    r.put("desk north", 37, 7, 112)
    r.put("office_desk north", 38, 7, 112)
    r.put("desk west", 41, 7, 112)
    r.put("cubicle_partition south", 39, 7, 112)
    box("medical_file_cabinet north", 35, 7, 115, 26)
    box("customs_file_cabinet north", 36, 7, 115, 26)
    r.set("scattered_papers", 38, 8, 112)
    r.set("scattered_papers", 38, 7, 114)
    r.set("bunker_wall_clock", 35, 9, 111, "east", state="off")
    r.set("electric_breaker", 35, 9, 113, "east", state="off")
    r.lamps(10, [(38, 111), (38, 114)], broken=[(38, 114)])


def office_store(p: Plant, r: Rooms, box) -> None:
    """The keep of samples (X13..20, Z99..106), behind the worker's badge: a day to a shelf, and the last shelf is empty."""
    box.behind("equipment_crate south", 13, 7, 99, 34)
    box.behind("transit_case south", 14, 7, 99, 32)
    box.behind("medical_refrigerator south", 17, 7, 99, 30)
    box.behind("customs_file_cabinet south", 19, 7, 99, 28)
    r.plan(13, 7, 99, """
        # # . s # s # .
        . . . . . . . .
        w . . . . . . .
        w . n n n n . .
        w . e e e e . .
        . . . . . . . .
        . . . . . . . .
        t . d . c c . .
    """, {"s": SHELF.format("south") + " x2", "w": SHELF.format("east") + " x2", "n": SHELF.format("north") + " x2", "e": "pharmacy_glass_cabinet south condition=empty", "t": "hazmat_rack east", "d": "office_desk north", "c": "cryo_dewar north"})
    r.put("tank south state=on", 20, 7, 99)
    r.set("factory_safety_sign", 13, 8, 105, "east", symbol="corrosive")
    r.lamps(9, [(15, 100), (18, 104)], name="cleanroom_light_panel")


# ------------------------------------------------------------------------------------------------------------------------ the hall

def pit(p: Plant, r: Rooms, box) -> None:
    """The reactor pit (X57..87, Z43..59, a man deep): where it went. The third reactor is a stump; the washing column that stood on it lies
    across the floor; rain comes in by the hole over it, and this is the one green place in the building."""
    # Reactors in two rows, of them the third (62, 50) gone
    for x, z, v in ((58, 45, 1), (66, 44, 0), (73, 44, 1), (79, 56, 1), (72, 56, 0)):
        r.put(f"chemical_reactor {'south' if z < 50 else 'north'} variant={v}", x + (1 if z < 50 else 0), -1, z)
    # The stump: its foot, torn plates, the main it was on
    for x, z in p.disc(62, 51, 2) - p.disc(62, 51, 1):
        high = {61: 1, 62: 0, 63: 0, 64: -1, 60: 2}[x] if z != 53 else 0
        for y in range(-1, high + 1):
            p.set(GIRDER if y == -1 else SHELL, x, y, z)
    for x, y, z in ((62, -1, 51), (61, -1, 51)):
        p.set("burnt_drum", x, y, z, "north")
    # The column, on its side from the stump to the east: a round of three by three with its bands
    for x in range(67, 77):
        for y in (-1, 0, 1):
            for z in (50, 51, 52):
                if y == 1 and z != 51 and x > 74:
                    continue
                if y != 0 and z != 51:
                    p.set("pipe_large", x, y, z, axis="x")
                else:
                    p.set(GIRDER if x in (67, 71, 75) else SHELL, x, y, z)
    p.air(76, 0, 51, 76, 0, 51)
    # The main: along the west wall, up, and torn off over the stump
    p.fill("pipe_large", 57, -1, 47, 57, -1, 50, axis="z")
    p.set("pipe_valve", 57, -1, 49, "east")
    p.fill("pipe_large", 58, -1, 51, 59, -1, 51, axis="x")
    p.fill("pipe_large", 65, -1, 54, 65, -1, 57, axis="z")
    p.set("pipe_valve", 65, -1, 55, "east")
    # What came down with the roof
    for x, y, z in ((64, -1, 48), (65, -1, 49), (66, -1, 48)):
        p.set(TRUSS, x, y, z)
    for x, z, what in ((63, 46, "roof_debris north"), (61, 47, "roof_debris east"), (67, 54, "roof_debris south"), (60, 55, "roof_debris west"), (69, 48, "concrete_rubble north size=medium"),
                       (62, 56, "concrete_rubble east size=large"), (70, 55, "roof_debris north"), (59, 48, "concrete_rubble south size=small")):
        r.put(what, x, -1, z)
    for x, z in ((64, 46), (62, 45), (68, 47), (66, 55), (63, 57), (70, 47), (61, 57)):
        r.set("broken_glass_debris", x, -1, z)
    for x, z, n in ((65, 47, 0), (67, 48, 1), (64, 53, 2), (69, 53, 0), (68, 55, 3), (66, 46, 2), (63, 55, 1), (71, 48, 0)):
        if p.is_air(x, -1, z):
            r.set("weeds", x, -1, z, variant=n)
    for x, z in ((67, 53), (70, 53), (71, 53)):
        r.set("moss_carpet_patch", x, -1, z)
    # The best that is not behind a door, all of it in the thick of the gas
    box("contraband_case north", 60, -1, 53, 36)
    box("transit_case west", 65, -1, 52, 36)
    box("equipment_crate south", 68, -1, 49, 36)
    for x in range(57, 68):
        for z in range(46, 58):
            if p.is_air(x, -1, z) and (x - 62) ** 2 + (z - 51) ** 2 < 27 and (x * 7 + z * 3) % 4:
                r.set("ash_scorch_decal", x, -1, z)
    # The catalyst that cracked, fenced off long before
    p.set(SHELL, 85, -1, 54)
    p.set("magitech_conduit", 85, 0, 54, "north", state="on")
    for x, z, way in ((84, 52, "north"), (85, 51, "north"), (86, 52, "east")):
        r.put(f"retractable_belt_post {way}", x, -1, z)
    r.put("sump_pump west", 86, -1, 48)
    r.put("fuel_pipe_manifold west", 86, -1, 50)
    r.put("oil_drum north", 76, -1, 58)
    r.put("oil_drum north", 77, -1, 58)
    r.put("cable_reel south", 78, -1, 44)
    for x, z, what in ((71, 58, "steel_scaffolding"), (71, 59, "steel_scaffolding"), (80, 46, "crate_stack x2"), (81, 46, "crate_stack"), (77, 53, "oil_drum east"), (82, 53, "burnt_drum east"), (68, 58, "roof_debris north"),
                       (85, 57, "sump_pump west"), (86, 57, "crate_stack x2"), (57, 56, "crate_stack x2"), (57, 45, "oil_drum north"), (74, 47, "concrete_rubble north size=small") , (81, 58, "supply_pallet north")):
        r.put(what, x, -1, z) if what != "concrete_rubble north size=small" else None


def hall_floor(p: Plant, r: Rooms, box) -> None:
    """The hall's floor south of the pit. Feed: one bag of the pallet is slit open, the truck beside it still has its fork up.
    Presses: one is open, the cake in it gone to dust. Manifold: every valve shut but the furthest, which is half way."""
    lines = "road_line_yellow"
    for z in range(61, 92):
        for x in (67, 74):
            if p.w.get(x, 0, z)[0] == A + QUAY:
                p.set("asphalt_yellow_line", x, 0, z)
    # Feed (X58..66, Z63..77)
    for x, z, what in ((64, 64, "supply_pallet north"), (65, 64, "supply_pallet north"), (64, 66, "crate_stack x2"), (65, 66, "crate_stack"), (59, 65, "gabion_barrier"),
                       (59, 69, "conveyor_belt east"), (59, 70, "conveyor_belt east"), (59, 71, "conveyor_belt east"), (59, 72, "conveyor_belt east"), (64, 70, "pallet_jack south"),
                       (65, 72, "oil_drum north"), (66, 72, "oil_drum north"), (66, 71, "oil_drum west"), (59, 74, "folding_table north"), (60, 74, "folding_table north"), (59, 76, "crate_stack x2")):
        r.put(what, x, 1, z)
    p.w.place_forklift_wreck(65, 1, 75, "west")
    box("pallet_cargo north", 64, 1, 68, 24)
    box("mechanical_parts_crate north", 61, 1, 76, 24)
    r.set("scattered_papers", 60, 2, 74)
    r.set("crt_monitor", 59, 2, 74, "south")
    # Presses (X49..57, Z63..77)
    for z in (66, 71):
        for k in range(4):
            p.set("steel_scaffolding" if k in (0, 3) else "autoclave_sterilizer", 52 + k, 1, z, None if k in (0, 3) else "north")
    for x, z, what in ((50, 62, "switchgear_cabinet east"), (50, 65, "sump_pump east"), (50, 70, "sump_pump east"), (56, 74, "oil_drum north"), (55, 74, "oil_drum north"), (50, 76, "fuel_pipe_manifold east"),
                       (53, 76, "cargo_rack north condition=empty"), (54, 76, "cargo_rack north condition=empty"), (56, 68, "supply_pallet north")):
        r.put(what, x, 1, z)
    box("industrial_toolbox north", 55, 1, 76, 24)
    # The washing column that still stands, and the manifold round it (X75..90, Z62..74)
    p.drum(SHELL, 82, 68, 2, 1, 13, bands=(1, 6, 13))
    for x, z, what in ((77, 64, "fuel_pipe_manifold south"), (79, 64, "fuel_pipe_manifold south"), (77, 71, "sump_pump south"), (79, 72, "sump_pump south"), (89, 63, "switchgear_cabinet west"),
                       (89, 65, "switchgear_cabinet west"), (87, 72, "cable_reel south"), (76, 74, "oil_drum north"), (89, 70, "workbench_vise west"), (86, 64, "jersey_barrier north"),
                       (76, 68, "industrial_lathe west")):
        r.put(what, x, 1, z)
    for x in range(77, 87):
        p.set("pipe_valve" if x in (78, 81, 85) else "pipe_large", x, 1, 62, *(("north",) if x in (78, 81, 85) else ()), **({} if x in (78, 81, 85) else {"axis": "x"}))
    box("industrial_toolbox west", 89, 1, 74, 24)
    box("mechanical_parts_crate west", 89, 1, 67, 24)
    # The way in from the yard
    for x, z, what in ((66, 90, "jersey_barrier east"), (65, 87, "crate_stack x2"), (66, 87, "supply_pallet north"), (75, 90, "oil_drum north"), (76, 90, "oil_drum north"), (64, 85, "cable_reel south"),
                       (66, 79, "gabion_barrier x2"), (66, 80, "gabion_barrier"), (71, 73, "gabion_barrier x2"), (72, 73, "gabion_barrier")):
        r.put(what, x, 1, z)
    r.set("exit_sign", 70, 6, 91, "north", state="on")
    # Shut valves under the first strong room's landing, and lamps low enough to light the floor
    for x, z, how in ((60, 66, "on"), (54, 70, "broken"), (70, 68, "on"), (78, 66, "on"), (86, 70, "broken"), (70, 77, "on"), (80, 79, "on"), (70, 87, "broken"), (62, 88, "on"), (56, 63, "on")):
        top = next(y for y in range(2, 25) if not p.is_air(x, y, z))
        y = min(top - 1, 8)
        p.fill("steel_post", x, y + 1, z, x, top - 1, z, axis="y") if top > y + 1 else None
        p.set("high_bay_lamp", x, y, z, "north", state=how)


def pump_shop(p: Plant, r: Rooms, box) -> None:
    """The pump shop (X76..87, Z76..84), fenced: the old pump lies in pieces on the bench, the new one is still in its crate. So that
    night they ran on the spare main."""
    for x in range(75, 89):
        for z in (75, 85):
            if p.is_air(x, 1, z):
                p.set("town_block_wall", x, 1, z)
                p.fill("wire_mesh_fence", x, 2, z, x, 3, z)
    for z in range(76, 85):
        p.set("town_block_wall", 75, 1, z)
        p.fill("wire_mesh_fence", 75, 2, z, 75, 3, z)
        p.set("town_block_wall", 88, 1, z)
        p.fill("wire_mesh_fence", 88, 2, z, 88, 3, z)
    p.air(75, 1, 80, 75, 3, 81)
    r.plan(76, 1, 76, """
        b b . f f . s s s . . .
        . . . . . . . . . . . c
        . . . . . . . . . . . c
        . . . P . . . w . . . .
        . . . . . . . . . . . .
        . . . p p . . . . . . .
        o . . . . . . . . . . .
        o . . . . . . . . . . .
        . k k . h h . m m . r r
    """, {"b": "workbench_vise south", "f": BARE.format("south") + " x2", "s": "cargo_rack south condition=empty", "c": "crate_stack x2", "P": "sump_pump south",
          "w": "fuel_pipe_manifold south", "p": "supply_pallet north", "o": "oil_drum east", "k": "cable_reel north", "h": "crate_stack", "m": "steel_scaffolding",
          "r": "pallet_rack north condition=loaded"})
    box("industrial_shelf south condition=stocked", 78, 1, 76, 24)
    box("hardware_shelf south condition=stocked", 81, 1, 76, 24)
    r.set("chain_hoist", 79, 9, 79, "south")
    r.set("left_behind", 78, 1, 79, "south", thing="glove")
    r.set("rust_stain_decal", 80, 1, 80, "north", face="floor")
    r.lamps(9, [(79, 82), (84, 79)], broken=[(84, 79)])


def dosing(p: Plant, r: Rooms, box) -> None:
    """The dosing booth (X79..90, Z87..91): the third reactor's charge stands weighed on the bench and was never sent; the dials stopped
    at the alarm."""
    p.air(78, 1, 88, 78, 3, 89)
    for x in (80, 81, 82, 83, 85, 86, 87, 88):
        for y in (2, 3):
            p.set("mall_storefront_glass", x, y, 86)
    r.plan(79, 1, 87, """
        c c . . . . v v . . . . s
        . . . . . . . . . . . . s
        . . . . . . . . . . . . .
        g . . . . . . . . . . . .
        g d d . r r . . b b . f #
    """, {"c": "canteen_counter south", "v": "cctv_console south", "s": "switchgear_cabinet west", "g": "cryo_dewar east", "d": "canteen_counter north", "r": "cargo_rack north condition=empty",
          "b": SHELF.format("north") + " x2", "f": "biohazard_bin west"} | {"s": "server_rack west state=off"})
    r.set("lab_centrifuge", 80, 2, 91, "north")
    r.set("scattered_papers", 81, 2, 91)
    r.set("swivel_chair", 86, 1, 89, "north")
    box("customs_file_cabinet north", 85, 1, 91, 24)
    box("first_aid_kit north", 86, 1, 91, 22)
    r.set("soviet_gauge_panel", 91, 3, 89, "west", state="broken")
    r.set("soviet_gauge_panel", 91, 3, 90, "west", state="off")
    r.set("bunker_wall_clock", 84, 4, 91, "north", state="off")
    r.set("factory_safety_sign", 79, 3, 91, "east", symbol="corrosive")
    r.lamps(4, [(82, 89), (87, 89)], broken=[(87, 89)])


def wash_down(p: Plant, r: Rooms, box) -> None:
    """The wash-down room (X49..57, Z79..91): they all came through here at once. Suits on the floor, both showers bent, the outer door
    left as it swung."""
    p.fill("quarantine_strip_curtain", 58, 3, 83, 58, 3, 84, "east")
    for z in (80, 81, 87, 88):
        for y in (2, 3):
            p.set("window_frosted", 58, y, z, "east", condition="broken" if z == 87 else "whole")
    r.plan(49, 1, 79, """
        h . h . h . . n n
        . . . . . . . . .
        s . . D . D . . .
        . . . . . . . . .
        # . . . . . . . .
        b . . D . D . . .
        b . . . . . . . .
        . . . . . . . . q
        p . . m m m . . q
        p . . . . . . . .
        . . . . . . . . a
        c . . . . . . . a
        # c . . . . . t .
    """, {"h": "hazmat_rack south", "n": "biohazard_bin south", "s": "scrub_sink east", "D": "decon_shower_frame south", "b": "mess_bench east", "p": "hepa_air_scrubber east state=broken",
          "m": "mess_bench south", "q": "water_jerrycan west", "a": SHELF.format("west"), "c": "crate_stack", "t": "mall_trash_bin north"})
    box("equipment_crate east", 49, 1, 82, 26)
    box("steel_wardrobe north", 55, 1, 91, 20)
    for x, z, thing in ((52, 88, "glove"), (54, 85, "glove"), (56, 85, "work_boots"), (51, 83, "rucksack"), (54, 89, "blanket")):
        r.set("left_behind", x, 1, z, "south", thing=thing)
    r.set("rust_stain_decal", 53, 1, 82, "north", face="floor")
    r.set("rust_stain_decal", 53, 1, 86, "north", face="floor")
    r.set("factory_safety_sign", 49, 3, 86, "east", symbol="corrosive")
    r.set("exit_sign", 53, 4, 91, "north", state="broken")
    r.set("bunker_wall_pipes", 49, 3, 82, "east")
    r.set("bunker_wall_pipes", 49, 3, 81, "east")
    r.lamps(4, [(53, 81), (53, 88)], broken=[(53, 88)], name="cleanroom_light_panel")


def north_side(p: Plant, r: Rooms, box) -> None:
    """The strip behind the pit (X49..91, Z37..41): cables and dials. Those towards the pit are smashed; those by the door still read."""
    for x, z, what in ((52, 37, "switchgear_cabinet south"), (53, 37, "switchgear_cabinet south"), (54, 37, "switchgear_cabinet south"), (58, 37, "oil_drum south"), (59, 37, "oil_drum south"),
                       (63, 37, "server_rack south state=broken"), (64, 37, "server_rack south state=off"), (75, 37, "switchgear_cabinet south"), (76, 37, "switchgear_cabinet south"),
                       (79, 37, "cable_reel south"), (81, 37, "engine_control_panel south"), (82, 37, "engine_control_panel south"), (87, 38, "gabion_barrier x2"), (55, 40, "gabion_barrier x2"),
                       (56, 40, "gabion_barrier"), (73, 40, "crate_stack x2"), (74, 40, "supply_pallet north"), (66, 40, "jersey_barrier east"), (90, 40, "oil_drum west"), (90, 41, "oil_drum west")):
        r.put(what, x, 1, z)
    box("mechanical_parts_crate south", 61, 1, 37, 24)
    box("industrial_toolbox south", 85, 1, 37, 24)
    for x, how in ((56, "broken"), (61, "broken"), (64, "broken"), (77, "off"), (80, "on")):
        r.set("soviet_gauge_panel", x, 4, 37, "south", state=how)
    for x in range(57, 67):
        if (x * 5) % 3 == 0:
            p.loose("broken_glass_debris", x, 1, 39)
    r.set("factory_safety_sign", 78, 3, 37, "south", symbol="high_voltage")
    r.lamps(5, [(54, 38), (72, 38), (86, 38)], broken=[(54, 38)])


def galleries(p: Plant, r: Rooms, box) -> None:
    """The galleries at 7: the rail to the west is bent out over the pit, a glove lies there, and further on the other one."""
    for x, z, what in ((50, 47, "crate_stack"), (49, 54, "fuel_pipe_manifold east"), (49, 62, "switchgear_cabinet east"), (49, 66, "oil_drum east"), (49, 70, "crate_stack x2"),
                       (55, 37, "crate_stack"), (56, 37, "paper_box_stack south"), (64, 37, "switchgear_cabinet south"), (74, 37, "cable_reel south"), (80, 37, "oil_drum south"),
                       (86, 37, "gabion_barrier x2"), (91, 46, "gabion_barrier x2"), (91, 55, "switchgear_cabinet west"), (91, 63, "crate_stack"), (91, 69, "oil_drum west"), (91, 76, "crate_stack x2"),
                       (53, 77, "crate_stack"), (56, 76, "supply_pallet north"), (60, 85, "crate_stack")):
        r.put(what, x, 7, z)
    box("industrial_toolbox south", 60, 7, 37, 24)
    box("ration_box west", 91, 7, 50, 22)
    box("mechanical_parts_crate west", 91, 7, 66, 24)
    box("equipment_crate north", 61, 7, 85, 28)
    r.set("left_behind", 50, 7, 57, "east", thing="glove")
    r.set("left_behind", 50, 7, 65, "south", thing="glove")
    for x, z in ((57, 58), (60, 59), (63, 58), (58, 59)):
        r.set("roof_debris", x, 7, z) if x == 60 else r.set("broken_glass_debris", x, 7, z)
    r.set("factory_safety_sign", 59, 8, 79, "east", symbol="hard_hat")
    r.set("chain_hoist", 74, 15, 51, "south")
    for x, z, how in ((56, 43, "on"), (74, 43, "broken"), (86, 43, "on"), (82, 51, "on"), (56, 67, "broken"), (64, 75, "on"), (88, 67, "on"), (88, 83, "broken"), (76, 59, "on"), (54, 75, "on")):
        if not p.is_air(x, 16, z):
            p.set("high_bay_lamp", x, 15, z, "north", state=how)


def hall_store(p: Plant, r: Rooms, box) -> None:
    """The process store (X51..56, Z80..86), behind the worker's badge: one box of spares is open, and what is missing are the third
    reactor's gaskets."""
    box.behind("equipment_crate south", 51, 7, 80, 34)
    box.behind("transit_case south", 52, 7, 80, 32)
    box.behind("industrial_shelf south condition=stocked", 54, 7, 80, 30)
    box.behind("customs_file_cabinet south", 56, 7, 80, 32)
    r.plan(51, 7, 80, """
        # # f # . #
        . . . . . .
        s . . . . .
        s . t t . .
        s . . . . .
        . . . . . .
        w w . b b c
    """, {"f": BARE.format("south") + " x2", "s": SHELF.format("east") + " x2", "t": "folding_table north", "w": "workbench_vise north", "b": BARE.format("north") + " x2", "c": "mechanical_parts_crate north"}
           | {"c": "crate_stack"})
    r.set("scattered_papers", 53, 8, 83)
    r.lamps(9, [(53, 82), (55, 85)], broken=[(55, 85)])


def control_room(p: Plant, r: Rooms, box) -> None:
    """The master control room (X68..84, Z76..84), behind the director's badge. He stayed. One chair stands away from the desk, one dial is
    still lit, the twelfth pair of boots is under the chair."""
    # The long desk under the window, looking out over the hall
    for x in (71, 72, 73, 77, 78, 79):
        r.put("ship_console south", x, 12, 76)
    for x in (75, 76):
        r.put("cctv_console south", x, 12, 76)
    for x in (71, 73, 77, 79):
        r.set("swivel_chair", x, 12, 77, "north")
    r.set("swivel_chair", 75, 12, 78, "east")
    r.set("left_behind", 76, 12, 78, "north", thing="work_boots")
    # The flow table in the middle, the wall of dials behind
    r.put("tactical_map_table south", 75, 12, 80)
    r.put("tactical_map_table south", 76, 12, 80)
    r.set("scattered_papers", 77, 12, 80)
    for x in (72, 73, 74, 77, 78, 79):
        r.put("engine_control_panel north", x, 12, 84)
        r.set("soviet_gauge_panel", x, 14, 84, "north", state="on" if x == 77 else "off" if x % 2 else "broken")
    box.behind("commercial_safe north", 82, 12, 84, 50)
    box.behind("equipment_crate north", 81, 12, 84, 50)
    box.behind("transit_case north", 76, 12, 84, 48)
    box.behind("contraband_case west", 84, 12, 81, 50)
    box.behind("customs_file_cabinet north", 70, 12, 84, 48)
    box.behind("industrial_shelf north condition=stocked", 75, 12, 84, 48)
    for z in (76, 77, 78):
        r.put("server_rack west state=off", 84, 12, z)
    r.put("radio_station west state=off", 84, 12, 79)
    r.put(SHELF.format("east") + " x2", 68, 12, 83)
    r.put(SHELF.format("east") + " x2", 68, 12, 82)
    r.put("water_dispenser_military east", 68, 12, 77)
    r.put("clothing_rack south", 69, 12, 76)
    r.set("bunker_wall_clock", 75, 14, 84, "north", state="off")
    r.set("factory_safety_sign", 68, 14, 83, "east", symbol="toxic_gas")
    r.set("fire_extinguisher", 68, 13, 78, "east")
    r.set("soviet_gauge_panel", 84, 14, 82, "west", state="off")
    r.set("electric_breaker", 84, 13, 83, "west", state="off")
    r.lamps(14, [(72, 79), (80, 79), (76, 82)], broken=[(80, 79)])


# ------------------------------------------------------------------------------------------------------------------- the warehouse

def strong_store(p: Plant, r: Rooms, box) -> None:
    """The bonded store (X106..118, Z41..49), behind the customs badge: whoever dealt in it since had the best stacked by the door, for a
    lorry that did not come."""
    box.behind("contraband_case south", 108, 1, 41, 42)
    box.behind("contraband_case south", 109, 1, 41, 42)
    box.behind("commercial_safe south", 112, 1, 41, 40)
    box.behind("equipment_crate east", 106, 1, 48, 40)
    box.behind("export_supply_pallet east", 106, 1, 49, 38)
    box.behind("shipping_crate north", 116, 1, 49, 38)
    r.plan(106, 1, 41, """
        . . # # . . # . r r r r s
        . . . . . . . . . . . . s
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . . . R R R . . . . h
        . . . . . Q Q Q . . . . .
        . . . . . . . . . . . . .
        # . c . . . . . . . . . b
        # . c c . . t t . . # . b
    """, {"r": RACK.format("south") + " x2", "s": SHELF.format("west") + " x2", "R": RACK.format("north") + " x2", "Q": EMPTY.format("south") + " x2", "h": "hazmat_rack west",
          "c": "crate_stack x2", "t": "folding_table north", "b": "biohazard_bin west"})
    r.set("scattered_papers", 112, 2, 49)
    r.set("factory_safety_sign", 118, 2, 44, "west", symbol="corrosive")
    r.lamps(3, [(109, 45), (116, 45)], name="cleanroom_light_panel")


def receiving(p: Plant, r: Rooms, box) -> None:
    """Goods in (X98..103, Z37..52): four drums went over before the strong room and have been running out for decades; the floor is rust."""
    for x, z, what in ((99, 45, "oil_drum north"), (100, 47, "oil_drum east"), (102, 48, "oil_drum south"), (99, 48, "burnt_drum north"), (98, 41, "oil_drum east"), (98, 42, "oil_drum east"),
                       (99, 41, "oil_drum south"), (103, 38, "crate_stack x2"), (102, 38, "supply_pallet north"), (98, 38, "supply_pallet east"), (98, 51, "crate_stack x2"), (99, 51, "supply_pallet south"),
                       (103, 49, "biohazard_bin west"), (103, 41, "hepa_air_scrubber west state=broken")):
        r.put(what, x, 1, z)
    for x, z in ((100, 45), (101, 47), (100, 46), (101, 48), (99, 46), (102, 46)):
        r.set("rust_stain_decal", x, 1, z, face="floor")
    box("contraband_case east", 98, 1, 47, 32)
    box("shipping_crate east", 98, 1, 39, 26)
    r.set("factory_safety_sign", 103, 3, 42, "west", symbol="toxic_gas")
    r.set("factory_safety_sign", 103, 3, 46, "west", symbol="corrosive")
    # Before the strong room's north and east sides runs a way one block wide: ladders and lengths of pipe
    for x in range(106, 119, 4):
        r.set("bunker_wall_pipes", x, 3, 38, "north")
    r.put("cable_reel south", 113, 1, 38)
    r.put("oil_drum south", 119, 1, 37)


def racks(p: Plant, r: Rooms, box) -> None:
    """The high racks (X104..121, Z52..67): above, the goods lie as they were put; below, everything has been gone through, and one bay has
    come down."""
    def bay(x0: int, z: int, length: int, facing: str, gone: tuple = ()) -> None:
        for k in range(length):
            x = x0 + k
            if k in (0, length - 1):
                for y in range(1, 9):
                    p.set("steel_post", x, y, z, axis="y")
                continue
            low = "empty" if (x + z) % 3 else "loaded"
            r.put(f"pallet_rack {facing} condition={low}", x, 1, z)
            r.put(f"pallet_rack {facing} condition=empty", x, 2, z)
            for y in (3, 6):
                p.set(GRATE, x, y, z, facing)
            if k in gone:
                continue
            r.put(("crate_stack x2", f"oil_drum {facing}", f"supply_pallet {facing}", "crate_stack")[(x * 3 + z) % 4], x, 4, z)
            r.put(("crate_stack", f"paper_box_stack {facing}", f"oil_drum {facing}", "crate_stack x2")[(x + z * 2) % 4], x, 7, z)
    bay(105, 55, 6, "south", (3,))
    bay(114, 56, 6, "south")
    bay(104, 59, 5, "north", (2,))
    bay(113, 61, 7, "north", (4,))
    bay(105, 64, 4, "south")
    bay(114, 65, 5, "south")
    for x, z, what in ((110, 59, "cargo_rack south condition=collapsed"), (111, 58, "wood_debris north"), (110, 57, "crate_stack"), (120, 58, "crate_stack x2"), (121, 58, "oil_drum west"),
                       (120, 64, "supply_pallet west"), (112, 53, "pallet_jack south"), (107, 61, "supply_pallet south"), (108, 61, "crate_stack x2"), (121, 53, "oil_drum west"), (105, 53, "crate_stack x2"),
                       (112, 65, "crate_stack x2") , (104, 66, "oil_drum north"), (109, 66, "oil_drum north")):
        r.put(what, x, 1, z)
    box("shipping_crate west", 121, 1, 62, 26)
    box("cargo_rack west condition=stocked", 121, 1, 60, 24)
    box("pallet_cargo south", 116, 1, 53, 24)
    box("transit_case west", 121, 1, 55, 30)
    r.set("factory_safety_sign", 121, 4, 57, "west", symbol="overhead_crane")
    for x, z, how in ((102, 40, "on"), (102, 48, "on"), (107, 56, "on"), (112, 56, "broken"), (119, 56, "on"), (102, 56, "broken"), (108, 64, "on"), (112, 64, "on"), (119, 64, "broken"), (105, 72, "on"), (108, 80, "broken"), (101, 80, "on")):
        if p.is_air(x, 10, z) and not p.is_air(x, 11, z):
            p.set("high_bay_lamp", x, 10, z, "north", state=how)


def quarantine_cage(p: Plant, r: Rooms, box) -> None:
    """The cage (X98..103, Z53..66): the belt stopped, and the last case is still in the way out of it."""
    for z in range(53, 67):
        if z not in (58, 59):
            p.fill("wire_mesh_fence", 103, 1, z, 103, 3, z) if p.is_air(103, 1, z) else None
    for x in range(98, 103):
        for z in (53, 66):
            if x not in (100, 101) and p.is_air(x, 1, z):
                p.fill("wire_mesh_fence", x, 1, z, x, 3, z)
    for z in range(55, 64):
        r.put("conveyor_belt east", 101, 1, z)
    r.set("paper_box_stack", 101, 2, 56, "east")
    r.set("crate_stack", 101, 2, 63, None)
    r.set("paper_box_stack", 101, 2, 60, "east")
    box("export_supply_pallet east", 98, 1, 57, 26)
    for x, z, what in ((98, 54, "oil_drum east"), (98, 55, "oil_drum east"), (98, 61, "crate_stack x2"), (98, 62, "crate_stack"), (99, 64, "supply_pallet east"), (98, 65, "biohazard_bin east")):
        r.put(what, x, 1, z)
    r.set("factory_safety_sign", 98, 3, 59, "east", symbol="corrosive")


def packers(p: Plant, r: Rooms, box) -> None:
    """The packers (X98..111, Z68..81), under the loft: flat boxes by the bench, the tape pulled out half an arm's length."""
    r.plan(98, 1, 68, """
        . . . . . . # . . . . . . .
        . . . . . . . . . . . . . .
        . . . . . . . t t t . . . .
        k . . . . . . . . . . . . f
        # . . . . . . . . . . . . f
        . . . . . . . e e e . . . .
        . . . . . . . . . . . . . .
        . . . . . . # . . . . . . #
        b . . . . . . . . . . . . .
        b . . . . . . . r r . . . .
        . . . . . . . . . . . . . s
        . . . . . . . . . . . . . s
        . . . . . . . . . . . . . .
        . . . . . . . . . p . . c c
    """, {"t": "folding_table south", "k": "crate_stack x2", "f": "pallet_rack west condition=loaded", "e": "conveyor_belt north", "b": "paper_box_stack east", "r": EMPTY.format("north") + " x2",
          "s": "pallet_rack west condition=empty", "p": "pallet_jack north", "c": "crate_stack x2"})
    r.set("paper_box_stack", 105, 2, 70, "south")
    r.set("scattered_papers", 107, 2, 70)
    r.set("paper_box_stack", 106, 2, 73, "south")
    box("mechanical_parts_crate west", 111, 1, 74, 24)
    box("shipping_crate north", 108, 1, 81, 26)
    box("industrial_shelf east condition=stocked", 98, 1, 79, 24)
    for x, z in ((104, 72), (103, 70)):
        r.set("scattered_papers", x, 1, z)
    r.set("electric_breaker", 98, 3, 78, "east", state="off")
    r.lamps(5, [(102, 70), (108, 72), (100, 79), (108, 79)], broken=[(108, 72)])


def forwarding(p: Plant, r: Rooms, box) -> None:
    """The forwarding office (X113..121, Z71..81): the notes are laid out by lorry; the first two are loaded, the third never came."""
    r.plan(113, 1, 71, """
        . . . . . s s s .
        . . . . . . . . .
        . . . . . . . . p
        . . d . . d . . .
        . . . . . . . . .
        . . . . . . . . b
        . . . . . . . . b
        . . d . . d . . .
        . . . . . . . . g
        t . . . . . . . #
        . r r . w w . . .
    """, {"s": SHELF.format("south"), "p": "photocopier west", "d": "desk south", "b": SHELF.format("west"), "t": "mall_trash_bin east", "g": "water_dispenser_military west", "r": "paper_box_stack north",
          "w": "waiting_bench north"})
    box("customs_file_cabinet west", 121, 1, 73 + 1, 24)
    box("customs_file_cabinet north", 121, 1, 81, 24)
    r.set("scattered_papers", 116, 1, 78)
    r.set("bunker_wall_clock", 116, 4, 81, "north", state="broken")
    r.set("fire_extinguisher", 113, 2, 80, "east")
    r.lamps(5, [(116, 74), (116, 79), (120, 77)], broken=[(116, 79)])


def loft(p: Plant, r: Rooms, box) -> None:
    """The loft (X98..111, Z68..81): an order half picked, three crates for it, one full."""
    for x, z, what in ((104, 80, RACK.format("north") + " x2"), (105, 80, EMPTY.format("north") + " x2"), (106, 80, RACK.format("north") + " x2"), (107, 80, EMPTY.format("north") + " x2"),
                       (104, 74, BARE.format("south") + " x2"), (105, 74, BARE.format("south") + " x2"), (106, 74, FALLEN.format("south")), (104, 75, "crate_stack"), (106, 76, "crate_stack x2"),
                       (101, 77, "supply_pallet north"), (101, 78, "crate_stack"), (102, 78, "paper_box_stack north"), (99, 80, "crate_stack x2"), (98, 79, "crate_stack"), (110, 80, "oil_drum north"),
                       (109, 80, "oil_drum north"), (111, 74, "folding_table west"), (98, 76, "cable_reel east"), (103, 70, "supply_pallet west"), (104, 70, "crate_stack"), (106, 70, "gabion_barrier x2"),
                       (98, 62, "crate_stack"), (98, 55, "paper_box_stack east"), (98, 54, "crate_stack x2"), (98, 47, "oil_drum east"), (98, 44, "crate_stack")):
        r.put(what, x, 7, z)
    box("hardware_shelf north condition=stocked", 102, 7, 81, 24)
    box("industrial_toolbox east", 98, 7, 50, 26)
    box("transit_case south", 99, 7, 44, 28)
    r.set("scattered_papers", 111, 8, 74)
    r.set("scattered_papers", 103, 7, 77)


def balance_room(p: Plant, r: Rooms, box) -> None:
    """The balance room (X113..121, Z71..81): the weights are still on one pan, and the other is empty."""
    p.fill("cleanroom_floor_tile", 113, 6, 71, 121, 6, 81)
    r.plan(113, 7, 71, """
        . . . . . s s s .
        . . . . . . . . .
        . . c c . c c . h
        . . . . . . . . .
        . . . . . . . . .
        . . . . . . . . k
        . . c c . c c . k
        . . o . . . o . .
        . . . . . . . . .
        b . . . . . . . #
        b e . . f f . r r
    """, {"s": SHELF.format("south") + " x2", "c": "canteen_counter south", "h": "hepa_air_scrubber west state=off", "k": "scrub_sink west", "o": "bar_stool north", "b": "paper_box_stack east",
          "e": "biohazard_bin north", "f": "biosafety_cabinet north state=off", "r": BARE.format("west")})
    r.set("lab_centrifuge", 115, 8, 73, "south")
    r.set("lab_microscope_set", 119, 8, 73, "south")
    r.set("crt_monitor", 116, 8, 77, "north")
    r.set("lab_microscope_set", 118, 8, 77, "north")
    box("medicine_cabinet west", 121, 7, 74, 26)
    r.set("bunker_wall_clock", 113, 9, 79, "east", state="off")
    r.set("scattered_papers", 115, 7, 80)
    r.lamps(10, [(116, 74), (118, 79)], broken=[(118, 79)], name="cleanroom_light_panel")


# ---------------------------------------------------------------------------------------------------- the boiler house, the duty room

def boilers(p: Plant, r: Rooms, box) -> None:
    """The boilers (X102..121, Z9..22): one is down for repair, its front off; the other burned until there was nothing left to burn."""
    for x0, open_front in ((103, True), (110, False)):
        # A drum on its side, five round and eight long, bricked in at the foot
        for z in range(11, 19):
            for dx in range(5):
                for dy in range(5):
                    if (dx in (0, 4)) and (dy in (0, 4)):
                        p.set("pipe_large", x0 + dx, 2 + dy, z, axis="z")
                        continue
                    edge = dx in (0, 4) or dy in (0, 4)
                    if edge or z in (11, 18):
                        if open_front and z == 18 and 1 <= dx <= 3 and 1 <= dy <= 3:
                            continue
                        p.set(GIRDER if z in (12, 17) and edge else SHELL, x0 + dx, 2 + dy, z)
        p.fill("town_tile_brown", x0, 1, 11, x0 + 4, 1, 18)
        p.fill("pipe_large", x0 + 2, 7, 13, x0 + 2, 8, 13, axis="y")
    # The one that is open: tubes, and its door on the floor
    p.fill("pipe_large", 104, 3, 14, 104, 3, 17, axis="z")
    p.fill("pipe_large", 106, 3, 14, 106, 3, 17, axis="z")
    p.fill("pipe_large", 105, 5, 14, 105, 5, 17, axis="z")
    r.set("fallen_door", 105, 1, 20, "south")
    r.put("steel_scaffolding", 103, 1, 19)
    p.set("soviet_gauge_panel", 112, 4, 19, "south", state="off")
    p.set("pipe_valve", 111, 3, 19, "south")
    p.set("rust_stain_decal", 113, 3, 19, "south", face="wall")
    for x, z, what in ((117, 10, "field_generator west state=broken"), (120, 10, "switchgear_cabinet west"), (120, 11, "switchgear_cabinet west"), (120, 14, "sump_pump west"), (120, 16, "sump_pump west"),
                       (120, 19, "engine_control_panel west"), (120, 20, "engine_control_panel west"), (117, 14, "trailer_generator west state=off"), (117, 17, "fuel_pipe_manifold west"),
                       (102, 21, "cable_reel south"), (108, 20, "crate_stack"), (109, 21, "supply_pallet north"), (108, 10, "oil_drum south"), (109, 10, "oil_drum south"), (109, 9, "burnt_drum south"),
                       (102, 9, "crate_stack x2"), (116, 21, "oil_drum north"), (117, 21, "oil_drum north")):
        r.put(what, x, 1, z)
    box("mechanical_parts_crate north", 106, 1, 21, 24)
    box("industrial_toolbox south", 104, 1, 20, 24)
    box("cargo_rack west condition=stocked", 121, 1, 22, 24)
    for x, z in ((107, 19), (105, 19)):
        r.set("ash_scorch_decal", x, 1, z)
    p.fill("pipe_large", 115, 6, 9, 115, 6, 22, axis="z")
    r.lamps(8, [(108, 13), (116, 12), (108, 21), (116, 19)], broken=[(108, 13)])


def switch_room(p: Plant, r: Rooms, box) -> None:
    """The switch room (X102..109, Z24..30): of twelve circuits eleven have tripped."""
    for k, x in enumerate(range(102, 110)):
        if x != 102:
            r.put("switchgear_cabinet south", x, 1, 24)
    for k in range(5):
        r.put("switchgear_cabinet north", 103 + k, 1, 30)
    for k, z in enumerate((25, 26, 27, 28)):
        r.set("electric_breaker", 102, 3, z, "east", state="off")
    r.put("cable_reel west", 109, 1, 30)
    r.put("folding_table east", 102, 1, 26)
    r.set("scattered_papers", 102, 2, 26)
    box("industrial_shelf east condition=stocked", 102, 1, 28, 24)
    box("industrial_toolbox east", 102, 1, 29, 24)
    for x in range(103, 109):
        p.set("cable_trench_grate", x, 0, 27, "north", variant=1 if x == 105 else 0)
    r.set("factory_safety_sign", 109, 3, 26, "west", symbol="high_voltage")
    r.set("bunker_wall_clock", 109, 4, 25, "west", state="off")
    r.tray(8, 27, 102, 109)
    r.lamps(8, [(104, 26), (107, 28)], broken=[(107, 28)])


def boiler_entry(p: Plant, r: Rooms, box) -> None:
    """The way in to the boilers (X111..121, Z24..30): coal scoops, a watch's table, the shutter that stuck."""
    r.plan(111, 1, 24, """
        . . . . . . s s s . b
        . . . . . . . . . . b
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . t t . .
        c . . . . . . . . . .
        c . . . . . o o . w w
    """, {"s": SHELF.format("south"), "b": "workbench_vise west", "t": "folding_table north", "c": "crate_stack x2", "o": "oil_drum north", "w": "crate_stack"})
    r.put("folding_chair north", 118, 1, 29)
    r.set("left_behind", 119, 2, 28, "south", thing="lunch_box")
    box("steel_wardrobe west", 121, 1, 27, 20)
    box("hardware_shelf west condition=stocked", 121, 1, 28, 24)
    box("first_aid_kit south", 120, 1, 24, 20)
    r.set("fire_extinguisher", 111, 2, 27, "east")
    r.lamps(8, [(116, 27)])


def duty_room(p: Plant, r: Rooms, box) -> None:
    """The loaders' duty room (X51..57, Z21..26): a stranger slept here a few nights, his window to the railway gate, and left in a hurry."""
    r.plan(51, 1, 21, """
        . . . . . t l
        . . . . . . .
        . . . . . . .
        c . . . . . .
        c . . . . . .
        . . b b . s .
    """, {"t": "folding_table south", "l": "clothing_rack west", "c": "waiting_bench east", "b": "waiting_bench north", "s": "field_stove north state=off"})
    r.put("sleeping_bag east", 52, 1, 22)
    box("ration_box east", 51, 1, 21, 18)
    box("steel_footlocker south", 53, 1, 21, 20)
    box("first_aid_kit north", 57, 1, 26, 20)
    box("transit_case east", 51, 1, 26, 26)
    r.set("left_behind", 56, 2, 21, "south", thing="lantern")
    r.set("left_behind", 54, 1, 23, "south", thing="bowl")
    r.set("scattered_papers", 55, 1, 24)
    r.set("broken_glass_debris", 52, 1, 24)
    r.set("bunker_wall_clock", 57, 3, 22, "west", state="off")
    r.lamps(4, [(54, 23)], broken=[(54, 23)])


# -------------------------------------------------------------------------------------------------------------------- underground

def under(p: Plant, r: Rooms, box) -> None:
    """The pipe level. Cables come in under the office; three pumps have stood in water to the waist; everything that leaked has run to
    the sump; and past it the ones who dealt in the plant's stock had their den, and left the lamp on."""
    y = -5
    # Blue to the breast, as the whole of the plant's underside was once painted
    for name in ("cables", "south gallery west", "pumps", "valves", "sump", "south gallery east", "den"):
        x0, _, z0, x1, z1 = ROOMS[name]
        for x in range(x0 - 1, x1 + 2):
            for z in range(z0 - 1, z1 + 2):
                if p.w.get(x, y, z)[0] == A + CONCRETE and any(p.is_air(x + dx, y, z + dz) for dx, _, dz in DIR_VEC.values()):
                    p.set("bunker_dado_concrete", x, y, z)
    # The two galleries' pipes and trays
    for x in range(37, 117):
        for z, what in ((94, "pipe_large"), (96, "bunker_cable_tray")):
            if p.is_air(x, -2, z) and not p.is_air(x, -1, z):
                p.set(what, x, -2, z, *(() if what == "pipe_large" else ("east",)), **({"axis": "x"} if what == "pipe_large" else {}))
    for x in range(69, 98):
        if p.is_air(x, -2, 88):
            p.set("pipe_large", x, -2, 88, axis="x")
    # Cables (X36..44, Z97..109)
    for x, z, what in ((44, 106, "switchgear_cabinet west"), (44, 107, "switchgear_cabinet west"), (44, 108, "switchgear_cabinet west"), (36, 105, "cable_reel east"), (36, 107, "cable_reel south"),
                       (37, 109, "crate_stack x2"), (38, 109, "supply_pallet north"), (42, 109, "cable_reel north"), (36, 100, "crate_stack"), (36, 101, "oil_drum east")):
        r.put(what, x, y, z)
    for x in range(38, 44):
        p.set("cable_trench_grate", x, -6, 107, "north", variant=1 if x == 40 else 0)
    # The south gallery's west half: valves to squeeze past, and arrows somebody painted
    for x, z, what in ((45, 94, "crate_stack x2"), (46, 94, "supply_pallet north"), (52, 96, "gabion_barrier x2"), (57, 94, "crate_stack x2"), (64, 95, "concrete_rubble north size=large"),
                       (64, 96, "concrete_rubble east size=medium"), (63, 96, "concrete_rubble south size=medium"), (64, 94, "concrete_rubble south size=large"), (41, 96, "oil_drum north"), (55, 96, "sump_pump north")):
        r.put(what, x, y, z)
    # The pumps (X56..68, Z85..91): the water stood here to the waist
    for x in (57, 59, 65):
        r.put("sump_pump north", x, y, 91) if x == 57 else None
        r.put("fuel_pipe_manifold south", x, y, 87)
    for x, z, what in ((58, 91, "sump_pump north"), (56, 88, "pipe_valve east"), (56, 89, "oil_drum east"), (67, 91, "workbench_vise north"), (68, 86, "switchgear_cabinet west"), (68, 85, "switchgear_cabinet west"),
                       (64, 89, "sump_pump west"), (59, 91, "crate_stack")):
        r.put(what, x, y, z) if p.is_air(x, y, z) else None
    box("mechanical_parts_crate north", 66, y, 91, 28)
    for x, z in ((60, 88), (63, 90), (58, 89), (66, 88)):
        r.set("rust_stain_decal", x, y, z, face="floor")
    # The valves (X69..79, Z88..90): a low place in the middle
    for x in (72, 73, 76):
        p.fill("pipe_large", x, y, 90, x, y + 2, 90, axis="y")
    r.put("pipe_valve east", 74, y, 88)
    r.put("fuel_pipe_manifold south", 70, y, 88)
    p.fill(CONCRETE, 74, y + 2, 88, 75, y + 3, 90)
    # The sump (X80..92, Z84..91): its floor a grating over what has run here
    for x in range(82, 91):
        for z in (87, 88):
            p.set("cable_trench_grate", x, -6, z, "north", variant=1 if (x + z) % 5 == 0 else 0)
    for x, z, what in ((81, 85, "oil_drum north"), (82, 85, "oil_drum east"), (81, 86, "burnt_drum north"), (91, 85, "sump_pump west"), (91, 87, "sump_pump west"), (85, 84, "fuel_pipe_manifold south"),
                       (88, 91, "concrete_rubble north size=medium"), (83, 91, "crate_stack")):
        r.put(what, x, y, z)
    p.set("pipe_valve", 86, y, 86, "south")
    p.set("pipe_large", 87, y, 86, axis="x")
    p.set("pipe_large", 84, y, 86, axis="x")
    for x, z in ((85, 87), (87, 89), (84, 89), (88, 86), (86, 90)):
        r.set("rust_stain_decal", x, y, z, face="floor")
    box("contraband_case south", 87, y, 84, 34)
    r.set("factory_safety_sign", 80, -3, 87, "east", symbol="toxic_gas") if not p.is_air(79, -3, 87) else None
    # The clean way round, along the south
    for x, z, what in ((80, 96, "crate_stack x2"), (81, 96, "supply_pallet north"), (87, 94, "gabion_barrier x2"), (94, 96, "crate_stack x2"), (104, 94, "crate_stack x2"), (105, 94, "supply_pallet south"),
                       (109, 96, "oil_drum north"), (110, 96, "oil_drum north")):
        r.put(what, x, y, z)
    # The den (X98..111, Z79..90)
    r.plan(98, y, 80, """
        . . . . . . . . r r r . . .
        . . . . . . . . . . . . . .
        . . . . . . t t . . . . . m
        . . . . . . . . . . . . . m
        c . . . . . . . . . . . . .
        c . . . . . . . . . . . . .
        c . . . . . . . . . . . . o
        . . . . . . . . . . . . . o
        . . . . . . . . . . . . . .
        . . . . . k k . . s s . w w
    """, {"r": RACK.format("south") + " x2", "t": "folding_table south", "m": BARE.format("west") + " x2", "c": "crate_stack x2", "k": "crate_stack", "s": SHELF.format("north"), "o": "oil_drum west",
          "w": "water_jerrycan north"})
    r.put("sleeping_bag south", 108, y, 84)
    r.put("sleeping_bag east", 109, y, 87)
    r.put("folding_chair north", 104, y, 83)
    r.set("radio_station", 104, y + 1, 82, "south", state="on")
    r.set("left_behind", 105, y + 1, 82, "south", thing="notebook")
    box("transit_case south", 109, y, 80, 32)
    box("equipment_crate north", 101, y, 89, 30)
    box("contraband_case west", 111, y, 85, 34)
    r.set("scattered_papers", 103, y, 84)
    r.lamps(-2, [(40, 106), (42, 95), (54, 95), (60, 88), (66, 90), (73, 89), (83, 89), (90, 86), (84, 95), (96, 95), (110, 95), (104, 85), (109, 88)],
            broken=[(42, 95), (73, 89), (90, 86), (96, 95)])


def cover(p: Plant, r: Rooms, box) -> None:
    """What stands two high, set left and right by turns, so that nowhere one sees further than twenty blocks along a floor."""
    cabinet, crates, stones, poles = "switchgear_cabinet {}", "crate_stack x2", "gabion_barrier x2", "steel_scaffolding x2"
    for y, places in {
        1: [(56, 61, cabinet.format("south")), (55, 61, cabinet.format("south")), (88, 61, stones), (58, 62, stones), (75, 61, "pallet_rack west condition=loaded x2"),
            *((75, z, f"pallet_rack west condition={'empty' if z == 65 else 'loaded'} x2") for z in (63, 64, 65, 66, 67)), (68, 77, stones), (69, 77, "gabion_barrier"), (73, 66, crates), (73, 67, "crate_stack"),
            (74, 71, cabinet.format("west")), (74, 88, "cargo_rack west condition=empty x2"), (74, 89, "cargo_rack west condition=empty x2"), (90, 73, cabinet.format("west")), (65, 84, crates), (66, 84, "crate_stack"),
            (57, 77, stones), (59, 41, crates), (60, 41, "supply_pallet north"), (74, 41, cabinet.format("north")), (75, 41, cabinet.format("north")), (60, 38, "server_rack south state=broken"),
            (73, 38, poles), (73, 37, poles), (87, 65, "sump_pump north"), (80, 74, "supply_pallet north"), (81, 74, "crate_stack"), (85, 73, "fuel_pipe_manifold north"), (51, 68, "oil_drum south"),
            (51, 63, "cargo_rack south condition=empty"), (52, 63, "cargo_rack south condition=empty"), (73, 85, stones), (60, 67, crates),
            (82, 80, crates), (77, 73, "pipe_valve north"), (79, 66, "oil_drum north"), (80, 66, "oil_drum north"), (87, 68, "supply_pallet west"), (87, 69, "crate_stack"), (63, 72, "supply_pallet north"),
            (63, 73, "crate_stack x2"), (54, 65, "bar_stool north"), (53, 74, "supply_pallet east"), (52, 75, "paper_box_stack north"), (69, 70, "cable_reel south"), (77, 88, "sump_pump west"), (76, 87, "supply_pallet west"),
            (59, 81, "oil_drum north"), (59, 82, "oil_drum north"), (64, 80, "biohazard_bin west"), (66, 89, "cable_reel east"), (59, 89, "crate_stack x2"), (60, 89, "supply_pallet north"), (59, 90, "paper_box_stack north"),
            (90, 79, "crate_stack x2"), (90, 80, "supply_pallet west"), (90, 77, "oil_drum west"), (90, 84, "cargo_rack west condition=empty"), (90, 83, "cargo_rack west condition=empty"),
            (67, 38, "oil_drum south"), (69, 37, "cable_reel south"), (50, 38, "crate_stack"), (50, 39, "supply_pallet east"), (84, 38, "paper_box_stack south"), (78, 40, "fuel_pipe_manifold north"), (63, 40, "sump_pump north")],
        7: [(56, 58, crates), (55, 58, "crate_stack"), (75, 58, cabinet.format("south")), (65, 59, poles), (83, 59, crates), (58, 38, crates), (77, 38, stones), (90, 52, stones), (90, 68, crates), (69, 44, "crate_stack x2"),
            (68, 51, cabinet.format("east")), (68, 65, crates), (69, 68, "supply_pallet north"), (50, 60, stones), (56, 73, crates), (57, 73, "paper_box_stack south"), (99, 57, crates), (53, 38, "oil_drum south"),
            (71, 37, "oil_drum south"), (84, 38, "supply_pallet north"), (91, 41, "cable_reel west"), (50, 52, "oil_drum east"), (50, 69, "supply_pallet east"), (64, 77, "fuel_pipe_manifold west"), (54, 76, "oil_drum north"), (69, 55, poles), (54, 58, "supply_pallet south"), (62, 58, "cable_reel south"), (71, 59, "oil_drum north"), (72, 59, "oil_drum north"),
            (80, 58, "fuel_pipe_manifold south"), (86, 58, "supply_pallet south"), (87, 59, "oil_drum north"), (91, 60, "server_rack west state=broken"), (91, 44, "supply_pallet west"),
            (62, 38, "supply_pallet south"), (66, 37, "paper_box_stack south"), (82, 37, "crate_stack"), (89, 38, "oil_drum west"), (50, 56, "supply_pallet east"), (50, 67, "fuel_pipe_manifold east"), (58, 77, "supply_pallet north"),
            (61, 82, "supply_pallet east"), (60, 79, "oil_drum east"), (66, 73, "supply_pallet north"),
            # The loft and its gallery
            (101, 75, "cargo_rack south condition=empty x2"), (102, 75, "cargo_rack south condition=empty x2"), (108, 77, "supply_pallet north"), (109, 77, "crate_stack"), (109, 74, "swivel_chair east"), (107, 70, "gabion_barrier"),
            (100, 71, "oil_drum north"), (103, 80, "paper_box_stack north"), (108, 80, "crate_stack"), (111, 80, "oil_drum north"), (109, 71, "supply_pallet west"), (106, 78, "pallet_jack south")],
        -1: [(78, 47, poles), (77, 47, poles), (63, 44, "supply_pallet north"), (70, 43, "fuel_pipe_manifold south"), (76, 43, "oil_drum south"), (87, 46, "switchgear_cabinet west"), (74, 58, "crate_stack"), (62, 58, "oil_drum north")],
        -5: [(57, 95, stones), (88, 95, crates), (103, 95, cabinet.format("south")), (113, 95, "sump_pump west"), (99, 94, "pallet_rack south condition=empty x2"), (72, 88, "oil_drum south"), (79, 94, "cable_reel south"), (97, 94, "oil_drum south"), (107, 96, "paper_box_stack north"), (48, 96, "oil_drum north"), (42, 96, "cable_reel north"),
             (60, 85, "crate_stack"), (63, 87, "sump_pump north"), (90, 91, "crate_stack x2"), (89, 91, "supply_pallet north"), (86, 91, "oil_drum north"), (91, 90, "oil_drum west"), (80, 89, "gabion_barrier"),
             (102, 80, "corrugated_sheet east x2"), (102, 81, "corrugated_sheet east x2"), (102, 82, "corrugated_sheet east x2"), (102, 83, "corrugated_sheet east x2"), (110, 86, "field_stove west state=off"), (107, 81, "crate_stack"),
             (105, 87, "folding_table north"), (99, 86, "supply_pallet east"), (99, 85, "crate_stack")],
    }.items():
        for x, z, what in places:
            r.put(what, x, y, z)
    # The boilers, the packers, the pump well
    for x, z, what in ((102, 13, "oil_drum east"), (102, 14, "crate_stack"), (108, 17, "supply_pallet south"), (109, 16, "cable_reel south"), (116, 9, "crate_stack x2"), (114, 21, "fuel_pipe_manifold north"),
                       (113, 21, "sump_pump north"), (120, 13, "switchgear_cabinet west"), (118, 19, "supply_pallet west"), (118, 20, "crate_stack"), (103, 9, "supply_pallet south"), (112, 21, "steel_scaffolding x2"),
                       (111, 69, "cargo_rack west condition=empty x2"), (110, 73, "supply_pallet west"), (105, 71, "bar_stool north"), (107, 71, "bar_stool north"), (104, 77, "supply_pallet north"), (104, 78, "crate_stack"),
                       (108, 75, "crate_stack x2"), (109, 75, "paper_box_stack north"), (102, 72, "oil_drum north"), (103, 74, "paper_box_stack east"), (109, 79, "supply_pallet north"), (99, 69, "crate_stack"),
                       (113, 91, "sump_pump east"), (113, 90, "cable_reel east"), (118, 88, "crate_stack x2"), (118, 89, "oil_drum west"), (113, 92, "oil_drum north")):
        r.put(what, x, 1, z)
    r.set("factory_safety_sign", 118, 3, 90, "west", symbol="high_voltage")
    r.lamps(5, [(114, 88)], broken=[(114, 88)])


def stages() -> list:
    return [lockers, showers, sick_bay, dispatchers, lobby, laboratory, upper_passage, archive, cold_room, quality, office_store, pit, hall_floor, pump_shop, dosing, wash_down, north_side,
            galleries, hall_store, control_room, strong_store, receiving, racks, quarantine_cage, packers, forwarding, loft, balance_room, boilers, switch_room, boiler_entry, duty_room, under, cover]


# Every room, by its inside corners and where one stands: count() tells how full each is, none left out.
ROOMS = {
    "lockers": (11, 1, 106, 19, 115), "showers": (11, 1, 97, 19, 104), "sick bay": (21, 1, 97, 32, 103), "dispatchers": (21, 1, 109, 30, 115), "lobby": (32, 1, 105, 41, 115),
    "office passage": (21, 1, 105, 31, 107), "laboratory": (23, 7, 97, 32, 103), "upper passage": (23, 7, 105, 41, 107), "archive": (11, 7, 110, 26, 115), "cold room": (28, 7, 109, 33, 115),
    "quality": (35, 7, 109, 41, 115), "office store": (13, 7, 99, 20, 106), "roof hut": (34, 12, 97, 41, 103),
    "pit": (57, -1, 43, 87, 59), "hall floor": (49, 1, 60, 91, 91), "pump shop": (76, 1, 76, 87, 84), "dosing": (79, 1, 87, 91, 91), "wash-down": (49, 1, 79, 57, 91), "north side": (49, 1, 37, 91, 41),
    "galleries": (49, 7, 37, 91, 77), "hall store": (51, 7, 80, 56, 86), "control room": (68, 12, 76, 84, 84),
    "strong store": (106, 1, 41, 118, 49), "goods in": (98, 1, 37, 103, 52), "racks": (104, 1, 52, 121, 67), "cage": (98, 1, 53, 102, 66), "packers": (98, 1, 68, 111, 81), "forwarding": (113, 1, 71, 121, 81),
    "loft": (98, 7, 68, 111, 81), "loft gallery": (98, 7, 43, 99, 67), "balance room": (113, 7, 71, 121, 81),
    "boilers": (102, 1, 9, 121, 22), "switch room": (102, 1, 24, 109, 30), "boiler entry": (111, 1, 24, 121, 30), "duty room": (51, 1, 21, 57, 26),
    "cables": (36, -5, 97, 44, 109), "south gallery west": (37, -5, 94, 64, 96), "pumps": (56, -5, 85, 68, 91), "valves": (69, -5, 88, 79, 90), "sump": (80, -5, 84, 92, 91),
    "south gallery east": (76, -5, 94, 116, 96), "den": (98, -5, 79, 111, 90), "well": (113, 1, 87, 118, 92),
}


class _Floor:
    """The plant with what has no floor under it at ``y`` taken for wall: a gallery is not the room it looks down into."""

    def __init__(self, w, y: int) -> None:
        self.w, self.y = w, y

    def get(self, x: int, y: int, z: int):
        if y == self.y and self.w.get(x, y - 1, z)[0] == AIR:
            return A + QUAY, {}, None
        return self.w.get(x, y, z)


def count_all(w) -> None:
    for name, (x0, y, z0, x1, z1) in ROOMS.items():
        print(f"{name:20}", count(_Floor(w, y), x0, y, z0, x1, z1))
