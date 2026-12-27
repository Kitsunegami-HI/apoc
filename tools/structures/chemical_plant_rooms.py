"""What stands in the rooms of the chemical plant (build_chemical_plant.py). Each room begins with what it is and what was last done in it.

Twelve came on that night. In the locker room stand twelve pairs of street shoes; before the gate eleven pairs of boots in a row; the
twelfth is in the master control room. No notes, no bodies: whoever counts will find it.
"""
from __future__ import annotations

import math
import random

from chemical_plant_floors import inner_windows
from chemical_plant_shell import CONCRETE, GIRDER, GRATE, QUAY, SHELL, TRUSS, Plant
from fitter import A, AIR
from nbt_writer import CW, DIR_VEC, OPP
from room_kit import BARE, EMPTY, FALLEN, RACK, SHELF, Rooms, _built, count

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
UP_A_LADDER = [(9, 12, 43), (13, 12, 61), (26, 31, 78), (76, 12, 14)]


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
    """, {"s": "decon_shower_frame south", "b": "barracks_washbasin west", "m": "mess_bench south", "c": "wheeled_gurney west", "t": "barracks_toilet north"})
    r.set("cubicle_partition", 18, 1, 104, "west")
    r.set("vent_grate", 18, 4, 97, "south")
    r.set("exhaust_fan", 15, 4, 97, "south", state="off")
    for y in (1, 2):
        r.set("quarantine_strip_curtain", 15, y, 105, "north")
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
    r.set("rust_stain_decal", 23, 1, 100, "north", face="floor")
    r.set("xray_lightbox", 32, 3, 100, "west", state="off")
    r.set("bunker_wall_clock", 29, 4, 103, "north", state="off")
    r.set("vent_grate", 21, 4, 100, "east")
    r.lamps(5, [(25, 100), (30, 100)], broken=[(30, 100)], name="cleanroom_light_panel")


def dispatchers(p: Plant, r: Rooms, box) -> None:
    """The dispatchers' room (X21..30, Z109..115): the radio is broken, the sheets lie where they fell."""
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
          "b": "mall_trash_bin west", "d": "paper_box_stack north", "e": "waiting_bench north", "c": "swivel_chair south",
          "f": "cargo_rack north condition=empty"})
    r.set("radio_station", 23, 2, 111, "south", state="broken")
    r.set("scattered_papers", 27, 2, 111)
    r.set("soviet_gauge_panel", 21, 3, 111, "east", state="off")
    r.set("soviet_gauge_panel", 21, 3, 112, "east", state="broken")
    box("customs_file_cabinet west", 30, 1, 110, 20)
    r.set("scattered_papers", 24, 1, 112)
    r.set("bunker_wall_clock", 26, 4, 109, "south", state="off")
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
        . . . . . D . . . .
        . . a . . D . . . w
        . . . . . . . . . w
        s . . . . . . . . w
        s . . . . . . . . .
        . . . . . . . . . t
        g . m . . p . v v .
    """, {"C": "reception_counter north", "D": "reception_counter east", "a": "swivel_chair north", "w": "waiting_bench west", "s": SHELF.format("east"), "g": "paper_box_stack north",
          "m": "photocopier north", "p": "mall_trash_bin north", "v": "waiting_bench north", "t": "mall_trash_bin west"})
    box("customs_file_cabinet north", 33, 1, 115, 20)
    r.set("scattered_papers", 35, 2, 108, "north")
    r.set("crt_monitor", 36, 2, 108, "south")
    r.set("left_behind", 34, 2, 108, "north", thing="satchel")
    r.put("folding_chair west", 41, 1, 109)
    r.set("factory_safety_sign", 40, 3, 105, "south", symbol="hard_hat")
    r.set("exit_sign", 41, 4, 106, "west", state="on")
    r.set("security_camera", 32, 5, 109, "east", state="broken")
    r.set("bunker_wall_clock", 32, 3, 111, "east", state="off")
    r.set("wall_vent", 32, 4, 113, "east")
    r.set("scattered_papers", 38, 1, 111)
    r.set("leaf_litter", 40, 1, 108)
    r.set("hospital_wayfinding_sign", 25, 3, 105, "south", symbol="clinic")
    # The passage
    r.put("waiting_bench south", 22, 1, 105)
    r.put("waiting_bench south", 23, 1, 105)
    r.put("wheeled_gurney east", 30, 1, 105)
    r.put("water_dispenser_military south", 29, 1, 105)
    r.set("bunker_wall_pipes", 24, 4, 107, "north")
    r.set("scattered_papers", 28, 1, 107)
    r.lamps(5, [(24, 106), (30, 106), (36, 106), (36, 112), (40, 113)], broken=[(24, 106), (40, 113)])
    # Under and round the stairs
    r.put("paper_box_stack east", 34, 1, 102)
    r.put("crate_stack", 34, 1, 101)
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
    r.set("rust_stain_decal", 27, 7, 101, "north", face="floor")
    r.set("broken_glass_debris", 28, 7, 98)
    r.set("vent_grate", 32, 9, 101, "west")
    r.lamps(10, [(27, 101), (28, 98), (31, 102)], broken=[(31, 102)], name="cleanroom_light_panel")


def upper_passage(p: Plant, r: Rooms, box) -> None:
    """The passage between the glass walls (X23..41, Z105..107): a trolley left across it, sheets on the floor."""
    r.put("waiting_bench south", 33, 7, 105)
    r.put("waiting_bench south", 34, 7, 105)
    r.put("biohazard_bin south", 27, 7, 105)
    r.put("hepa_air_scrubber north state=broken", 26, 7, 107)
    r.put("wheeled_gurney west", 35, 7, 107)
    r.put("paper_box_stack north", 40, 7, 107)
    r.put("cryo_dewar south", 24, 7, 105)
    r.set("scattered_papers", 29, 7, 107)
    r.set("scattered_papers", 33, 7, 106)
    r.set("hospital_wayfinding_sign", 27, 9, 105, "south", symbol="biolab")
    r.set("exit_sign", 38, 9, 105, "south", state="on")
    r.tray(10, 105, 23, 41)
    r.lamps(10, [(25, 106), (31, 106), (38, 106)], broken=[(25, 106)], name="cleanroom_light_panel")
    # The landing, and the hut over it on the roof
    r.put("crate_stack", 34, 7, 97)
    r.put("paper_box_stack east", 34, 7, 98)
    r.lamps(10, [(35, 101)])
    box("industrial_toolbox east", 34, 12, 98, 24)
    r.put("crate_stack x2", 34, 12, 97)
    r.put("folding_table north", 36, 12, 98)
    r.put("folding_chair north", 36, 12, 99)
    r.put("sleeping_bag east", 35, 12, 103)
    r.put("radio_station east state=off", 34, 12, 100)
    r.put("fuel_jerrycan east", 34, 12, 103)
    r.set("electric_breaker", 34, 14, 99, "east", state="off")
    r.set("scattered_papers", 37, 12, 102)
    r.put("folding_chair west", 38, 12, 98)
    r.set("bunker_wall_clock", 36, 14, 103, "north", state="off") if not p.is_air(36, 14, 104) else None
    r.set("wall_vent", 38, 13, 103, "north") if not p.is_air(38, 13, 104) else None
    r.put("paper_box_stack north", 38, 12, 97)
    r.set("left_behind", 36, 13, 98, "south", thing="flask")
    r.lamps(15, [(37, 100)], broken=[(37, 100)])


def archive(p: Plant, r: Rooms, box) -> None:
    """The archive (X11..26, Z110..115): every drawer has been pulled, and one file is gone; nothing else was touched."""
    p.fill("mall_terrazzo_tile", 11, 6, 110, 26, 6, 115)
    p.fill("mall_terrazzo_tile", 23, 6, 109, 26, 6, 109)
    for x in (13, 15, 17, 19, 21):
        for z in (111, 112, 113):
            way = "west" if x % 4 == 1 else "east"
            r.put((BARE if (x * 5 + z) % 7 < 2 else SHELF).format(way), x, 7, z)
            r.put((BARE if (x * 3 + z) % 7 < 3 else SHELF).format(way), x, 8, z)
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
    r.tray(10, 111, 11, 26)
    r.lamps(10, [(12, 114), (18, 110), (24, 113)], broken=[(12, 114)])


def cold_room(p: Plant, r: Rooms, box) -> None:
    """The cold room (X28..33, Z109..115): it thawed when the current went; a rack gave way, and what ran out of it dried in a ring."""
    # Lined in white panels, no daylight; the machine at the far end, a strip curtain at the door
    p.fill("reefer_wall", 27, 7, 109, 27, 9, 115)
    p.fill("reefer_wall", 34, 7, 109, 34, 9, 115)
    r.set("quarantine_strip_curtain", 31, 8, 109, "north")
    r.set("quarantine_strip_curtain", 31, 7, 109, "north")
    r.put("reefer_unit north", 29, 7, 115)
    box("medical_refrigerator east", 28, 7, 111, 28)
    box("medical_refrigerator east", 28, 7, 112, 26)
    r.put("cryo_dewar east", 28, 7, 113)
    box("medical_refrigerator west", 33, 7, 111, 26)
    r.put("cargo_rack west condition=collapsed", 33, 7, 113)
    r.put("cargo_rack west condition=empty x2", 33, 7, 114)
    r.put("cryo_dewar west", 33, 7, 112)
    r.put("cryo_dewar north", 32, 7, 115)
    r.put("cryo_dewar north", 33, 7, 115)
    r.set("broken_glass_debris", 32, 7, 113, "east")
    r.set("rust_stain_decal", 30, 7, 112, "east", face="floor")
    r.set("rust_stain_decal", 31, 7, 113, "east", face="floor")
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
    """, {"s": SHELF.format("east"), "t": SHELF.format("west"), "p": "photocopier east", "b": "mall_trash_bin north", "g": "paper_box_stack north", "h": "paper_box_stack west"})
    r.put("desk north", 37, 7, 112)
    r.put("office_desk north", 38, 7, 112)
    r.put("desk west", 41, 7, 112)
    r.put("cubicle_partition south", 39, 7, 112)
    box("medical_file_cabinet north", 35, 7, 115, 26)
    box("customs_file_cabinet north", 36, 7, 115, 26)
    r.set("scattered_papers", 38, 8, 112)
    r.set("scattered_papers", 38, 7, 114)
    r.set("electric_breaker", 35, 9, 113, "east", state="off")
    r.lamps(10, [(38, 111), (38, 114)], broken=[(38, 114)])


def office_store(p: Plant, r: Rooms, box) -> None:
    """The guarded store (X13..20, Z99..106), behind the worker's badge: the good suits, all on their stands. There was no time to come up for them."""
    box.behind("equipment_crate south", 13, 7, 99, 34)
    box.behind("transit_case south", 14, 7, 99, 32)
    box.behind("medical_refrigerator south", 17, 7, 99, 30)
    box.behind("customs_file_cabinet south", 19, 7, 99, 28)
    r.plan(13, 7, 99, """
        # # . b # b # .
        h . . . . . . .
        h . . . . . . .
        . . k k k k . .
        h . . . . . . .
        h . r . . r . .
        . . . . . . . .
        w . d . p p . .
    """, {"h": "hazmat_rack east", "b": BARE.format("south") + " x2", "w": SHELF.format("east") + " x2", "k": "mess_bench north", "r": "clothing_rack north", "p": "paper_box_stack north",
          "d": "office_desk north"})
    r.put("water_jerrycan south", 20, 7, 99)
    r.set("left_behind", 15, 7, 103, "north", thing="glove")
    r.lamps(9, [(15, 100), (18, 104)], name="cleanroom_light_panel")


# ------------------------------------------------------------------------------------------------------------------------ the hall

def pit(p: Plant, r: Rooms, box) -> None:
    """The reactor pit (X57..87, Z43..59, a man deep): where it went. The third reactor stands burst open to the south-east, black inside, its
    lid thrown clear; what fell of the roof lies beyond. Rain comes in by the hole, and this is the one green place in the building."""
    for x, z, v in ((67, 44, 0), (74, 44, 1), (80, 56, 3), (73, 56, 2)):
        r.put(f"chemical_reactor {'south' if z < 50 else 'north'} variant={v}", x + (1 if z < 50 else 0), -1, z)
    # What goes in at the shoulder comes up out of the floor; what runs off at the foot goes along the wall, and down again
    for x, z, way in ((66, 43, "east"), (73, 43, "east"), (75, 57, "west"), (82, 57, "west")):
        p.set("pipe_large", x, -1, z, axis="y")
        p.set("pipe_large_elbow", x, 0, z, way)
    for z, run, valve in ((43, range(69, 73), 71), (43, range(76, 79), 77), (57, range(70, 73), 71), (57, range(78, 80), 78)):
        for x in run:
            p.set("pipe_valve", x, -1, z, "north") if x == valve else p.set("pipe_large", x, -1, z, axis="x")
    for x, z, way in ((79, 43, "west"), (69, 57, "east"), (77, 57, "east")):
        p.set("pipe_large_elbow", x, -1, z, way)
    # The third: seven across, whole to the height of the floor above at its back, torn down to the skirt in front
    cx, cz = 62, 51
    # From the torn side its rim climbs step by step to either hand; black within, the plates outside only stained
    side = lambda x, z: abs((math.degrees(math.atan2(z - cz, x - cx)) - 45 + 180) % 360 - 180)
    for x, z in p.disc(cx, cz, 3) - p.disc(cx, cz, 2):
        off = side(x, z)
        high = -1 if off < 35 else 0 if off < 62 else 1 if off < 80 else 2 if off < 100 else (4 if x > cx else 3) if off < 125 else 4 if off < 150 else 5
        for y in range(-1, high + 1):
            if (x, z) == (cx, cz - 3) and 1 <= y:
                continue  # and split behind, one plate wide, down from the rim
            p.set(GIRDER if y in (-1, 3) else "hull_plating" if off < 100 else SHELL, x, y, z)
    for x, z in p.disc(cx, cz, 2) - p.disc(cx, cz, 1):
        off = side(x, z)
        for y in range(-1, 4 if off > 125 else 0):  # the bands' plates behind only where one looks at them from outside
            p.set(GIRDER if y == -1 or y == 3 and off > 160 else "burnt_siding", x, y, z)
    p.set("burnt_drum", cx - 1, -1, cz, "north")
    p.set("roof_debris", cx, -1, cz + 1, "east")
    # Streaks down the plates to either side of the tear
    for x, z in p.disc(cx, cz, 3) - p.disc(cx, cz, 2):
        for way, (dx, _, dz) in DIR_VEC.items():
            if way in ("north", "south", "east", "west") and p.is_air(x + dx, 0, z + dz) and (x + dx, z + dz) not in p.disc(cx, cz, 3):
                for y in range(0, 6):
                    if 60 < side(x, z) < 150 and p.w.get(x, y, z)[0] == A + SHELL and p.is_air(x + dx, y, z + dz) and p.is_air(x, y + 1, z):
                        p.set("rust_stain_decal", x + dx, y, z + dz, way, face="wall")
    # Its head, thrown eleven blocks and stove in on the side it came down on; plates that were its front, flung out flat
    p.f.big("silo_dome", 73, -1, 53, "west", variant=3)
    for x, z, way in ((67, 55, "north"), (69, 53, "east"), (66, 58, "east")):
        r.put(f"corrugated_sheet {way}", x, -1, z)
    # The main: in from the west wall to the reactor's foot, and the piece that is gone
    p.fill("pipe_large", 57, -1, 46, 57, -1, 49, axis="z")
    p.set("pipe_valve", 57, -1, 48, "east")
    p.fill("pipe_large", 57, -1, 51, 58, -1, 51, axis="x")
    # What came down with the roof: a truss across, sheets of tin, a frame of its glass
    for x, y, z in ((67, -1, 47), (68, -1, 47), (69, -1, 47), (70, -1, 48), (70, 0, 48), (71, 0, 48), (71, -1, 48), (72, 0, 48), (72, 1, 48), (72, -1, 48)):
        p.set(TRUSS, x, y, z)
    for x, y, z in ((68, -1, 49), (69, -1, 49), (69, -1, 50), (70, -1, 49), (68, -1, 50), (70, -1, 50), (71, -1, 49)):
        p.set("roof_tin_red", x, y, z) if z < 50 else p.set("roof_tin_red_slab", x, y, z, type="bottom")
    for x, y, z, way in ((69, 0, 49, "west"), (70, 0, 49, "west"), (68, 0, 49, "west")):
        p.set("roof_tin_red_stairs", x, y, z, way)
    for x in (64, 65, 66):
        p.set("sawtooth_skylight", x, -1, 46, "south", condition="broken")
    for x, z, what in ((63, 45, "roof_debris north"), (61, 46, "roof_debris east"), (66, 49, "roof_debris south"), (67, 57, "roof_debris west"), (59, 55, "roof_debris west"),
                       (71, 52, "concrete_rubble north size=medium"), (63, 57, "concrete_rubble east size=large"), (70, 55, "roof_debris north"), (59, 47, "concrete_rubble south size=small"),
                       (68, 52, "wood_debris south")):
        r.put(what, x, -1, z)
    for x, z in ((65, 47), (66, 55), (62, 45)):
        p.loose("broken_glass_debris", x, -1, z, "east" if x == 66 else "north")
    # Where the other two leaks are: the main's torn end, a line crushed by the roof
    p.set("pipe_large", 72, -1, 50, axis="z") if p.is_air(72, -1, 50) else None
    for x, z, n in ((66, 46, 0), (67, 48, 1), (69, 51, 2), (68, 55, 3), (71, 47, 2), (66, 52, 1), (73, 48, 0), (70, 53, 1)):
        p.loose("weeds", x, -1, z, variant=n)
    for x, z in ((67, 53), (70, 54), (71, 53), (68, 51)):
        p.loose("moss_carpet_patch", x, -1, z)
    for x, z, what in ((74, 54, "concrete_rubble north size=medium"), (79, 54, "concrete_rubble west size=small"), (80, 47, "concrete_rubble east size=large"), (77, 46, "roof_debris south"), (76, 55, "roof_debris east")):
        r.put(what, x, -1, z) if p.is_air(x, -1, z) else None
    for x, z in ((75, 46), (78, 55), (73, 55), (80, 50), (74, 46), (80, 53), (77, 56), (82, 48), (79, 45)):
        p.loose("ash_scorch_decal", x, -1, z)
    for x, z in ((76, 46), (75, 54), (80, 49)):
        p.loose("broken_glass_debris", x, -1, z)
    # The best that is not behind a door, all of it in the thick of the gas
    box("contraband_case east", 57, -1, 57, 40)
    box("transit_case east", 57, -1, 54, 40)
    box("equipment_crate east", 57, -1, 44, 40)
    # Black all round it, thinning out
    rng = random.Random("chemical_plant soot")
    clump = {(a, b): rng.uniform(-1.6, 1.6) for a in range(18, 30) for b in range(13, 21)}
    for x in range(57, 76):
        for z in range(43, 60):
            far = math.hypot(x - 63.5, z - 52.5) + clump[x // 3, z // 3]
            if p.is_air(x, -1, z) and far < 6.4 and (x, z) not in ((63, 44), (62, 59), (58, 46), (66, 54)):
                r.set("ash_scorch_decal", x, -1, z)
    r.put("sump_pump west", 86, -1, 48)
    r.put("fuel_pipe_manifold west", 86, -1, 50)
    r.put("oil_drum north", 76, -1, 58)
    r.put("oil_drum north", 77, -1, 58)
    r.put("concrete_rubble south size=medium", 78, -1, 44)
    for x, z, what in ((72, 59, "steel_scaffolding"), (80, 46, "engine_control_panel north"), (81, 46, "cryo_dewar north"), (82, 53, "burnt_drum east"),
                       (85, 57, "sump_pump west"), (82, 58, "supply_pallet north")):
        r.put(what, x, -1, z)


def hall_floor(p: Plant, r: Rooms, box) -> None:
    """The hall's floor south of the pit. Feed: pallets down the way in, the hand truck left before the next one. Presses: two of them,
    between their stands. Manifold: the valves in a row before the washing column, all of them shut."""
    for z in range(61, 92):
        for x in (67, 74):
            if p.w.get(x, 0, z)[0] == A + QUAY:
                p.set("asphalt_yellow_line", x, 0, z)
    # Feed (X58..66, Z63..77)
    for x, z, what in ((64, 64, "fuel_pipe_manifold north"), (65, 64, "supply_pallet north"), (64, 66, "pallet_rack north condition=loaded x2"), (65, 66, "pallet_rack north condition=loaded x2"), (59, 65, "oil_drum north"),
                       (59, 69, "conveyor_belt east"), (59, 70, "conveyor_belt east"), (59, 71, "conveyor_belt east"), (59, 72, "conveyor_belt east"), (64, 70, "pallet_jack south"),
                       (65, 72, "sump_pump north"), (66, 72, "supply_pallet north"), (66, 71, "fuel_pipe_manifold west"), (59, 74, "folding_table north"), (60, 74, "folding_table north"), (59, 76, "cryo_dewar north")):
        r.put(what, x, 1, z)
    for x, z, what in ((65, 75, "pallet_jack west"), (66, 75, "supply_pallet west"), (66, 74, "crate_stack x2"), (67, 74, "crate_stack")):
        r.put(what, x, 1, z)
    # The feed line, from the pit over to the presses; right over the foot of the stairs it has torn, and drips there
    p.fill("pipe_large", 66, 1, 61, 66, 3, 61, axis="y")
    p.set("pipe_large_elbow", 66, 4, 61, "west")
    p.fill("pipe_large", 63, 4, 61, 65, 4, 61, axis="x")
    p.set("pipe_valve", 65, 4, 61, "north")
    p.fill("pipe_large", 59, 4, 61, 60, 4, 61, axis="x")
    p.set("pipe_large_elbow", 58, 4, 61, "east")
    p.fill("pipe_large", 58, 1, 61, 58, 3, 61, axis="y")
    p.set("pipe_large", 64, 1, 62, axis="x")
    for x, z in ((61, 61), (62, 61), (62, 62), (61, 60), (63, 61), (60, 62), (63, 62)):
        r.set("rust_stain_decal", x, 1, z, "north", face="floor")
    box("pallet_cargo north", 64, 1, 68, 24)
    box("export_supply_pallet north", 61, 1, 76, 26)
    r.set("scattered_papers", 60, 2, 74)
    r.set("crt_monitor", 59, 2, 74, "south")
    # Presses (X49..57, Z63..77)
    for z in (66, 71):
        for k in range(4):
            p.set("steel_scaffolding" if k in (0, 3) else "autoclave_sterilizer", 52 + k, 1, z, None if k in (0, 3) else "north")
    for x, z, what in ((50, 62, "switchgear_cabinet east"), (50, 64, "sump_pump east"), (50, 70, "sump_pump east"), (56, 74, "oil_drum north"), (55, 74, "field_generator north state=broken"), (50, 76, "fuel_pipe_manifold east"),
                       (53, 76, "cargo_rack north condition=empty"), (54, 76, "cargo_rack north condition=empty"), (56, 68, "supply_pallet north")):
        r.put(what, x, 1, z)
    box("industrial_toolbox north", 55, 1, 76, 24)
    # The washing column that still stands, and the manifold round it (X75..90, Z62..74)
    p.drum(SHELL, 82, 68, 2, 1, 13, bands=(1, 6, 13))
    for x, z, what in ((77, 64, "fuel_pipe_manifold south"), (79, 64, "fuel_pipe_manifold south"), (77, 71, "sump_pump south"), (79, 72, "sump_pump south"), (89, 63, "switchgear_cabinet west"),
                       (76, 74, "paper_box_stack north"), (89, 70, "workbench_vise west"), (86, 64, "oil_drum north"),
                       (76, 68, "industrial_lathe west")):
        r.put(what, x, 1, z)
    for x in range(77, 87):
        p.set("pipe_valve" if x in (78, 81, 85) else "pipe_large", x, 1, 62, *(("north",) if x in (78, 81, 85) else ()), **({} if x in (78, 81, 85) else {"axis": "x"}))
    p.set("pipe_large_elbow", 76, 1, 62, "east")
    p.set("pipe_large_elbow", 87, 1, 62, "west")
    box("industrial_toolbox west", 89, 1, 74, 24)
    r.put("sump_pump west", 89, 1, 67)
    # The way in from the yard
    for x, z, what in ((66, 90, "crate_stack"), (65, 87, "cargo_rack north condition=empty x2"), (66, 87, "supply_pallet north"), (75, 90, "cryo_dewar north"), (76, 90, "hepa_air_scrubber north state=off")):
        r.put(what, x, 1, z)
    # Two new vessels, set down where the truck left them that afternoon
    r.put("chemical_reactor north variant=0", 68, 1, 64)
    r.put("chemical_reactor east variant=0", 72, 1, 72)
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
    """The dosing booth (X79..90, Z87..91): scale, measuring vessel, bottles; the third reactor's charge stands weighed in its drums and was
    never sent. The dials stopped at the alarm."""
    p.air(78, 1, 88, 78, 3, 89)
    inner_windows(p, "north", 86, (82, 83, 85, 86, 87, 88), 2, broken=(83, 87))
    # The measuring vessel in the corner, lagged, on its pipes; the scale before it with the three drums
    r.put("chemical_reactor south variant=2", 81, 1, 88)
    p.set("pipe_large", 79, 1, 87, axis="y")
    p.set("pipe_large_elbow", 79, 2, 87, "east")
    p.set("pipe_large", 82, 1, 87, axis="x")
    p.set("pipe_valve", 83, 1, 87, "north")
    p.set("pipe_large_elbow", 84, 1, 87, "west")
    for x in (82, 83):
        for z in (88, 89):
            p.set("deck_plate", x, 0, z)
    r.put("oil_drum north", 82, 1, 88)
    r.put("oil_drum north", 83, 1, 88)
    r.put("fuel_jerrycan east", 83, 1, 89)
    for x, z, what in ((85, 87, "cctv_console south"), (86, 87, "cctv_console south"), (90, 87, "switchgear_cabinet west"), (90, 88, "switchgear_cabinet west"), (81, 91, "canteen_counter north"),
                       (82, 91, "canteen_counter north"), (83, 91, "cargo_rack north condition=empty"), (88, 91, "cryo_dewar north"), (89, 91, "cryo_dewar north"), (90, 91, "biohazard_bin north"),
                       (87, 91, "fuel_pipe_manifold north"), (79, 91, "crate_stack")):
        r.put(what, x, 1, z)
    r.set("lab_centrifuge", 81, 2, 91, "north")
    r.set("scattered_papers", 82, 2, 91)
    r.set("swivel_chair", 86, 1, 89, "north")
    box("customs_file_cabinet north", 85, 1, 91, 24)
    box("first_aid_kit north", 86, 1, 91, 22)
    r.set("soviet_gauge_panel", 90, 3, 89, "west", state="broken")
    r.set("soviet_gauge_panel", 90, 3, 90, "west", state="off")
    r.set("bunker_wall_pipes", 86, 4, 90, "north")
    r.set("bunker_wall_pipes", 87, 4, 90, "north")
    r.set("factory_safety_sign", 84, 3, 87, "south", symbol="corrosive")
    r.lamps(4, [(82, 89), (87, 89)], broken=[(87, 89)])


def wash_down(p: Plant, r: Rooms, box) -> None:
    """The wash-down room (X50..57, Z79..91): they all came through here at once. Suits left hanging; gloves, a rucksack and a blanket on the
    floor."""
    p.fill("quarantine_strip_curtain", 58, 3, 83, 58, 3, 84, "east")
    for z in (80, 81, 87, 88):
        for y in (2, 3):
            p.set("window_frosted", 58, y, z, "east", condition="broken" if z == 87 else "whole")
    r.plan(50, 1, 79, """
        h . h . h . n n
        . . . . . . . .
        s . D . D . . .
        s . . . . . . .
        . . . . . . . .
        b . D . D . . .
        b . . . . . . .
        . . . . . . . q
        p . m m m . . q
        p . . . . . . .
        . . . . . . . a
        c . . . . . . a
        c c . . . . . .
    """, {"h": "hazmat_rack south", "n": "biohazard_bin south", "s": "scrub_sink east", "D": "decon_shower_frame south", "b": "mess_bench east", "p": "hepa_air_scrubber east state=broken",
          "m": "mess_bench south", "q": "water_jerrycan west", "a": SHELF.format("west"), "c": "paper_box_stack east"})
    box("equipment_crate east", 50, 1, 83, 26)
    box("steel_wardrobe north", 55, 1, 91, 20)
    for x, z, thing in ((52, 88, "glove"), (54, 85, "glove"), (56, 85, "glove"), (51, 82, "rucksack"), (54, 89, "blanket")):
        r.set("left_behind", x, 1, z, "south", thing=thing)
    r.set("rust_stain_decal", 53, 1, 82, "north", face="floor")
    r.set("rust_stain_decal", 53, 1, 86, "north", face="floor")
    r.set("exit_sign", 53, 4, 90, "north", state="broken")
    r.set("bunker_wall_pipes", 50, 3, 82, "east")
    r.set("bunker_wall_pipes", 50, 3, 81, "east")
    r.set("vent_grate", 50, 4, 87, "east")
    r.lamps(4, [(53, 81), (53, 88)], broken=[(53, 88)], name="cleanroom_light_panel")


def north_side(p: Plant, r: Rooms, box) -> None:
    """The strip behind the pit (X49..91, Z37..41): cables and dials. Those towards the pit are smashed; those by the door still read."""
    for x, z, what in ((52, 37, "switchgear_cabinet south"), (53, 37, "switchgear_cabinet south"), (58, 37, "sump_pump south"), (59, 37, "supply_pallet south"),
                       (63, 37, "server_rack south state=broken"), (64, 37, "server_rack south state=off"), (76, 37, "switchgear_cabinet south"),
                       (81, 37, "engine_control_panel south"), (82, 37, "engine_control_panel south"), (87, 38, "server_rack north state=broken"), (55, 40, "oil_drum north x2"),
                       (56, 40, "fuel_pipe_manifold north"), (73, 40, "cryo_dewar north"), (74, 40, "supply_pallet north"), (66, 40, "crate_stack"), (90, 40, "oil_drum west"), (90, 41, "field_generator west state=broken")):
        r.put(what, x, 1, z)
    box("shipping_crate south", 61, 1, 37, 26)
    box("industrial_toolbox south", 85, 1, 37, 24)
    for x, how in ((56, "broken"), (61, "broken"), (64, "broken"), (77, "off"), (80, "on")):
        r.set("soviet_gauge_panel", x, 4, 37, "south", state=how)
    for x in range(57, 67):
        if (x * 5) % 3 == 0:
            p.loose("broken_glass_debris", x, 1, 39)
    r.set("factory_safety_sign", 78, 3, 37, "south", symbol="high_voltage")
    r.lamps(5, [(54, 38), (72, 38), (86, 38)], broken=[(54, 38)])


def galleries(p: Plant, r: Rooms, box) -> None:
    """The galleries at 7: over the pit to the west lies a glove, and further on the other one."""
    for x, z, what in ((49, 54, "fuel_pipe_manifold east"), (49, 62, "switchgear_cabinet east"), (49, 66, "paper_box_stack north"), (49, 70, "server_rack east state=off"),
                       (55, 37, "cryo_dewar south"), (56, 37, "paper_box_stack south"), (64, 37, "switchgear_cabinet south"), (80, 37, "cryo_dewar south"),
                       (86, 37, "engine_control_panel south"), (91, 46, "pallet_rack west condition=loaded x2"), (91, 63, "sump_pump west"), (91, 69, "hepa_air_scrubber west state=off"), (91, 76, "switchgear_cabinet west"),
                       (53, 77, "cryo_dewar north"), (56, 76, "supply_pallet north"), (60, 85, "fuel_jerrycan north")):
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
    """, {"f": BARE.format("south") + " x2", "s": SHELF.format("east") + " x2", "t": "folding_table north", "w": "workbench_vise north", "b": BARE.format("north") + " x2", "c": "crate_stack"})
    r.set("scattered_papers", 53, 8, 83)
    r.lamps(9, [(53, 82), (55, 85)], broken=[(55, 85)])


def control_room(p: Plant, r: Rooms, box) -> None:
    """The master control room (X68..84, Z76..84), behind the director's badge. He stayed. He sat by the window over the pit, slept there, and
    turned the wheels on the west wall one by one; one dial is still lit, and the twelfth pair of boots stands by his chair."""
    # His place, the first one sees from the door: the chair turned to the pit, bed, lamp, tins, boots
    r.put("engine_control_panel south", 71, 12, 76)
    r.put("engine_control_panel south", 72, 12, 76)
    r.set("swivel_chair", 72, 12, 77, "north")
    r.set("left_behind", 71, 12, 79, "north", thing="work_boots")
    r.put("sleeping_bag east", 70, 12, 77)
    r.set("left_behind", 70, 12, 78, "east", thing="lantern")
    r.set("left_behind", 71, 12, 78, "south", thing="lunch_box")
    r.set("left_behind", 73, 12, 78, "east", thing="flask")
    r.set("left_behind", 74, 12, 78, "east", thing="notebook")
    r.put("water_jerrycan east", 69, 12, 76)
    r.set("left_behind", 73, 12, 77, "north", thing="blanket")
    # The rest of the long desk, as the shift left it
    for x in (74, 75, 78, 79):
        r.put("cctv_console south", x, 12, 76)
    for x in (76, 77):
        r.put("engine_control_panel south", x, 12, 76)
    for x, z, way in ((75, 78, "south"), (77, 77, "north"), (79, 78, "west")):
        r.set("swivel_chair", x, 12, z, way)
    # The wheels he turned
    for z in (82, 83):
        r.put("fuel_pipe_manifold east", 68, 12, z)
    for z in (77, 78):
        r.put("fuel_pipe_manifold east", 68, 12, z)
    # Cabinets part the room: before them the desk, behind them the records and the safe
    for x in (74, 75, 76, 77, 79, 80):
        r.put("switchgear_cabinet north", x, 12, 81)
    for x in (73, 74):
        r.put("folding_table south", x, 12, 79)
    r.set("scattered_papers", 73, 13, 79)
    r.set("scattered_papers", 72, 12, 81)
    r.set("scattered_papers", 77, 12, 79)
    for x in (70, 71, 72, 73):
        r.put("engine_control_panel north", x, 12, 84)
    for x in (70, 71, 72, 73, 75, 76, 78, 79):
        r.set("soviet_gauge_panel", x, 14, 84, "north", state="on" if x == 72 else "off" if x % 2 else "broken")
    box.behind("commercial_safe north", 82, 12, 84, 50)
    box.behind("equipment_crate north", 81, 12, 84, 50)
    box.behind("transit_case north", 76, 12, 84, 48)
    box.behind("contraband_case west", 84, 12, 82, 50)
    box.behind("customs_file_cabinet north", 78, 12, 84, 48)
    box.behind("industrial_shelf north condition=stocked", 75, 12, 84, 48)
    for z in (76, 77, 78):
        r.put("server_rack west state=off", 84, 12, z)
    r.put("office_desk west", 81, 12, 79)
    r.set("crt_monitor", 81, 13, 79, "west")
    r.set("swivel_chair", 80, 12, 79, "east")
    r.put("paper_box_stack west", 83, 12, 80)
    r.set("scattered_papers", 81, 12, 82)
    r.set("scattered_papers", 82, 12, 80)
    r.put("radio_station west state=off", 84, 12, 79)
    r.put(SHELF.format("north") + " x2", 77, 12, 84)
    r.put(SHELF.format("north") + " x2", 79, 12, 84)
    r.put("clothing_rack west", 84, 12, 81)
    r.set("factory_safety_sign", 68, 14, 82, "east", symbol="toxic_gas")
    r.set("electric_breaker", 84, 14, 82, "west", state="off")
    r.lamps(14, [(72, 79), (80, 79), (76, 83)], broken=[(80, 79)])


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
    """Goods in (X98..103, Z37..52): four drums rusted through before the strong room and have been running out for decades. The floor
    under them is eaten away, up to the strong room's door."""
    for z, along in ((44, (100, 101)), (45, (99, 100, 101, 102, 103)), (46, (99, 100, 101, 102)), (47, (98, 99, 100, 101, 102)), (48, (99, 100, 101)), (49, (100,))):
        for x in along:
            p.set("cracked_mud", x, 0, z)
    for x, z, what in ((99, 45, "oil_drum north"), (100, 47, "oil_drum east"), (102, 48, "oil_drum south"), (99, 48, "oil_drum north"), (98, 41, "oil_drum east"), (98, 42, "oil_drum east"),
                       (99, 41, "oil_drum south"), (103, 38, "crate_stack x2"), (102, 38, "supply_pallet north"), (98, 38, "supply_pallet east"), (98, 51, "crate_stack x2"),
                       (103, 49, "biohazard_bin west"), (103, 41, "hepa_air_scrubber west state=broken")):
        r.put(what, x, 1, z)
    for x, z in ((100, 45), (101, 47), (100, 46), (101, 48), (99, 46), (102, 46)):
        r.set("rust_stain_decal", x, 1, z, face="floor")
    box("contraband_case east", 98, 1, 47, 32)
    box("shipping_crate east", 98, 1, 39, 26)
    r.set("factory_safety_sign", 103, 3, 42, "west", symbol="toxic_gas")
    r.set("factory_safety_sign", 103, 3, 46, "west", symbol="corrosive")
    for x in (100, 101):
        for z in (40, 41, 42):
            p.set("deck_plate", x, 0, z)
    for z in (39, 43):
        for x in (100, 101):
            p.set("quay_hazard_curb", x, 0, z, "north" if z == 39 else "south")
    r.put("reception_counter east", 99, 1, 50)
    r.put(SHELF.format("south"), 99, 1, 37)
    r.put(SHELF.format("south"), 100, 1, 37)
    r.set("scattered_papers", 99, 2, 50, "east")
    r.set("bunker_wall_pipes", 103, 4, 47, "west")
    r.set("bunker_wall_pipes", 103, 4, 48, "west")
    r.set("bunker_wall_clock", 103, 4, 41, "west", state="broken")
    for z in range(37, 53):
        if p.is_air(103, 5, z) and not p.is_air(104, 5, z):
            p.set("pipe_large", 103, 5, z, axis="z")
    for z, way in ((39, "south"), (51, "north")):
        p.set("pipe_large_elbow", 103, 5, z, way)
        p.fill("pipe_large", 103, 1, z, 103, 4, z, axis="y")
    for z, y, what, more in ((38, 3, "wall_vent", {}), (49, 3, "soviet_gauge_panel", {"state": "off"}), (50, 3, "soviet_gauge_panel", {"state": "broken"}), (50, 2, "gas_meter", {}), (40, 3, "electric_breaker", {"state": "broken"})):
        if p.is_air(103, y, z) and not p.is_air(104, y, z):
            r.set(what, 103, y, z, "west", **more)
    # Round the strong room's north and east runs a way one block wide, with its pipes
    for x in range(106, 119, 4):
        r.set("bunker_wall_pipes", x, 3, 38, "north")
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
            r.put(("crate_stack", f"paper_box_stack {facing}", f"supply_pallet {facing}", "crate_stack x2")[(x + z * 2) % 4], x, 7, z)
    bay(105, 55, 6, "south", (3,))
    bay(114, 56, 6, "south")
    bay(104, 59, 5, "north", (2,))
    bay(113, 61, 7, "north", (4,))
    bay(105, 64, 4, "south")
    bay(114, 65, 5, "south")
    for x, z, what in ((110, 59, "cargo_rack south condition=collapsed"), (111, 58, "wood_debris north"), (110, 57, "crate_stack"), (120, 58, "crate_stack x2"), (121, 58, "paper_box_stack west"),
                       (120, 64, "supply_pallet west"), (112, 53, "pallet_jack south"), (107, 61, "supply_pallet south"), (108, 61, "crate_stack x2"), (121, 53, "oil_drum west"), (105, 53, "crate_stack x2"),
                       (112, 65, "crate_stack x2") , (104, 66, "supply_pallet east"), ):
        r.put(what, x, 1, z)
    box("shipping_crate west", 121, 1, 62, 26)
    box("shipping_crate west", 121, 1, 60, 26)
    box("pallet_cargo south", 116, 1, 53, 24)
    box("transit_case west", 120, 1, 38, 30)
    r.set("factory_safety_sign", 121, 4, 57, "west", symbol="hard_hat")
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
    r.set("paper_box_stack", 101, 2, 63, "south")
    r.set("paper_box_stack", 101, 2, 60, "east")
    box("export_supply_pallet east", 98, 1, 57, 26)
    for x, z, what in ((98, 54, "paper_box_stack east"), (98, 55, "oil_drum east"), (98, 61, "crate_stack x2"), (98, 62, "crate_stack"), (99, 64, "supply_pallet east"), (98, 65, "biohazard_bin east")):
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
    box("shipping_crate west", 111, 1, 74, 26)
    box("shipping_crate north", 108, 1, 81, 26)
    box("export_supply_pallet east", 98, 1, 79, 26)
    for x, z in ((104, 72), (103, 70)):
        r.set("scattered_papers", x, 1, z)
    r.set("electric_breaker", 98, 3, 78, "east", state="off")
    r.lamps(5, [(102, 70), (108, 72), (100, 79), (108, 79)], broken=[(108, 72)])


def forwarding(p: Plant, r: Rooms, box) -> None:
    """The forwarding office (X113..120, Z71..81): the notes are laid out by lorry; the first two are loaded, the third never came."""
    r.plan(113, 1, 71, """
        . . . . . s s s
        . . . . . . . .
        . . . . . . . p
        . . d . . d . .
        . . . . . . . .
        . . . . . . . b
        . . . . . . . b
        . . d . . d . .
        . . . . . . . g
        t . . . . . . .
        . r r . w w . .
    """, {"s": SHELF.format("south"), "p": "photocopier west", "d": "desk south", "b": SHELF.format("west") + " x2", "t": "mall_trash_bin east", "g": "water_dispenser_military west",
          "r": "paper_box_stack north", "w": "waiting_bench north"})
    box("customs_file_cabinet west", 120, 1, 75, 24)
    box("customs_file_cabinet north", 120, 1, 81, 24)
    r.set("scattered_papers", 116, 1, 78)
    r.set("bunker_wall_clock", 116, 4, 80, "north", state="broken")
    r.set("electric_breaker", 120, 3, 79, "west", state="off")
    r.tray(5, 76, 113, 120)
    r.lamps(5, [(116, 74), (116, 79), (119, 78)], broken=[(116, 79)])


def loft(p: Plant, r: Rooms, box) -> None:
    """The loft (X98..111, Z68..81): an order half picked, three crates for it, one full."""
    for x, z, what in ((104, 80, RACK.format("north") + " x2"), (105, 80, EMPTY.format("north") + " x2"), (106, 80, RACK.format("north") + " x2"), (107, 80, EMPTY.format("north") + " x2"),
                       (104, 74, BARE.format("south") + " x2"), (105, 74, BARE.format("south") + " x2"), (106, 74, FALLEN.format("south")), (104, 75, "crate_stack"), (106, 76, "crate_stack x2"),
                       (101, 77, "supply_pallet north"), (101, 78, "crate_stack"), (102, 78, "paper_box_stack north"), (99, 80, "crate_stack x2"), (98, 79, "crate_stack"), (110, 80, "supply_pallet north"),
                       (111, 74, "folding_table west"), (103, 70, "supply_pallet west"), (104, 70, "crate_stack"), (106, 70, "crate_stack x2"),
                       (98, 62, "crate_stack"), (98, 55, "paper_box_stack east"), (98, 54, "crate_stack x2"), (98, 47, "oil_drum east"), (98, 44, "crate_stack")):
        r.put(what, x, 7, z)
    box("shipping_crate north", 102, 7, 81, 26)
    box("industrial_toolbox east", 98, 7, 50, 26)
    box("transit_case south", 99, 7, 44, 28)
    r.set("scattered_papers", 111, 8, 74)
    r.set("scattered_papers", 103, 7, 77)


def balance_room(p: Plant, r: Rooms, box) -> None:
    """The balance room (X113..120, Z71..81): the weights are still on one pan, and the other is empty."""
    p.fill("cleanroom_floor_tile", 113, 6, 71, 121, 6, 81)
    r.plan(113, 7, 71, """
        . . . . . s s s
        . . . . . . . .
        . . c c . c c .
        . . . . . . . h
        . . . . . . . .
        . . . . . . . k
        . . c c . c c .
        . . o . . . o k
        b . . . . . . r
        b e . . f f . r
    """, {"s": SHELF.format("south") + " x2", "c": "canteen_counter south", "h": "hepa_air_scrubber west state=off", "k": "scrub_sink west", "o": "bar_stool north", "b": "paper_box_stack east",
          "e": "biohazard_bin north", "f": "biosafety_cabinet north state=off", "r": BARE.format("west")})
    r.set("lab_centrifuge", 115, 8, 73, "south")
    r.set("lab_microscope_set", 119, 8, 73, "south")
    r.set("crt_monitor", 116, 8, 77, "north")
    r.set("lab_microscope_set", 118, 8, 77, "north")
    box("medicine_cabinet west", 120, 7, 75, 26)
    r.set("scattered_papers", 115, 7, 79)
    r.set("vent_grate", 114, 9, 80, "north")
    r.set("vent_grate", 120, 9, 73, "west")
    r.set("electric_breaker", 120, 9, 79, "west", state="off")
    r.lamps(10, [(116, 74), (118, 79)], broken=[(118, 79)], name="cleanroom_light_panel")


# ---------------------------------------------------------------------------------------------------- the boiler house, the duty room

def boilers(p: Plant, r: Rooms, box) -> None:
    """The boilers (X102..121, Z9..22): one is down for repair, its front off; the other burned until there was nothing left to burn."""
    for x0, stripped in ((103, True), (110, False)):
        # Set in brick, five wide and eight long; the steam drum along its top; in front two round doors, a burner to each, the dials over them
        p.fill("town_tile_brown", x0, 1, 11, x0 + 4, 5, 18)
        p.fill(GIRDER, x0, 6, 11, x0 + 4, 6, 18)
        p.fill(SHELL, x0 + 1, 7, 12, x0 + 3, 7, 17)
        p.fill("pipe_large", x0 + 2, 8, 13, x0 + 2, 8, 13, axis="y")
        if stripped:
            p.air(x0 + 1, 1, 15, x0 + 3, 4, 18)
            for x in (x0 + 1, x0 + 2, x0 + 3):
                for y in (2, 4):
                    p.fill("pipe_large", x, y, 12, x, y, 16 if y == 4 else 15, axis="z")
            r.set("ash_scorch_decal", x0 + 1, 1, 17)
            r.set("ash_scorch_decal", x0 + 3, 1, 16)
            continue
        for x in (x0 + 1, x0 + 3):
            p.set("autoclave_sterilizer", x, 2, 18, "south")
            p.set("autoclave_sterilizer", x, 3, 18, "south")
            p.set("fuel_pipe_manifold", x, 1, 19, "south")
        for x in (x0 + 1, x0 + 2, x0 + 3):
            p.set("soviet_gauge_panel", x, 5, 19, "south", state="off")
        p.fill("pipe_large", x0 + 2, 1, 19, x0 + 2, 1, 19, axis="y")
        p.set("pipe_large_elbow", x0 + 2, 2, 19, "north")
        p.set("rust_stain_decal", x0, 4, 19, "south", face="wall")
    # The flue from both, across to the west wall and the chimney beyond it
    p.fill("vent_duct", 102, 6, 10, 114, 6, 10, "east")
    p.fill("vent_duct", 105, 6, 10, 105, 6, 10, "north")
    for x, up, what, more in ((104, 3, "vent_grate", {}), (106, 3, "wall_number", {"face": "wall", "number": 1}), (112, 3, "vent_grate", {}), (114, 3, "wall_number", {"face": "wall", "number": 2})):
        if p.is_air(x, up, 10):
            r.set(what, x, up, 10, "north", **more)
    # The front of the one that is down: its two doors on the floor, staging before it
    r.set("fallen_door", 105, 1, 20, "south")
    r.put("autoclave_sterilizer south", 107, 1, 20)
    r.put("steel_scaffolding", 103, 1, 19)
    r.put("steel_scaffolding", 104, 1, 19)
    for x, z, what in ((117, 10, "field_generator west state=broken"), (120, 10, "switchgear_cabinet west"), (120, 11, "switchgear_cabinet west"), (120, 14, "sump_pump west"), (120, 16, "sump_pump west"),
                       (120, 19, "engine_control_panel west"), (120, 20, "engine_control_panel west"), (117, 14, "trailer_generator west state=off"), (117, 17, "fuel_pipe_manifold west"),
                       (102, 21, "cable_reel south"), (108, 20, "crate_stack"), (109, 21, "supply_pallet north"), (108, 10, "sump_pump south"), (109, 10, "oil_drum south"), (109, 9, "oil_drum south"),
                       (102, 9, "crate_stack x2"), (116, 21, "fuel_pipe_manifold north"), (117, 21, "engine_control_panel north")):
        r.put(what, x, 1, z)
    box("mechanical_parts_crate north", 106, 1, 21, 24)
    box("industrial_toolbox south", 104, 1, 20, 24)
    box("equipment_crate west", 121, 1, 22, 26)
    for x, z in ((107, 19), (105, 19)):
        r.set("ash_scorch_decal", x, 1, z)
    p.fill("pipe_large", 116, 7, 9, 116, 7, 22, axis="z")
    p.fill("pipe_large", 113, 7, 9, 115, 7, 9, axis="x")
    p.set("pipe_large_elbow", 112, 7, 9, "east")
    p.fill("pipe_large", 112, 1, 9, 112, 6, 9, axis="y")
    r.lamps(8, [(108, 13), (116, 12), (108, 21), (116, 19)], broken=[(108, 13)])


def switch_room(p: Plant, r: Rooms, box) -> None:
    """The switch room (X102..109, Z24..30): of twelve circuits, a cabinet and a breaker to each, eleven have tripped."""
    for k, x in enumerate(range(102, 110)):
        if x != 102:
            r.put("switchgear_cabinet south", x, 1, 24)
    for k in range(5):
        r.put("switchgear_cabinet north", 103 + k, 1, 30)
    for z in (24, 25, 26, 27):
        for y in (3, 4, 5):
            r.set("electric_breaker", 102, y, z, "east", state="on" if (y, z) == (4, 26) else "off")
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
    r.put("pallet_jack west", 116, 1, 27)
    for x, up, what, more in ((118, 4, "wall_vent", {}), (120, 4, "factory_safety_sign", {"symbol": "hard_hat"}), (119, 6, "bunker_wall_pipes", {}), (117, 3, "soviet_gauge_panel", {"state": "off"})):
        if not p.is_air(x, up, 23) and p.is_air(x, up, 24):
            r.set(what, x, up, 24, "south", **more)
    r.put("supply_pallet north", 114, 1, 26)
    r.set("left_behind", 119, 2, 28, "south", thing="lunch_box")
    for z in range(24, 31):
        if not p.is_air(110, 6, z) and p.is_air(111, 6, z):
            p.set("pipe_large", 111, 6, z, axis="z")
    for y, z, what, more in ((4, 25, "electric_breaker", {"state": "off"}), (4, 26, "electric_breaker", {"state": "broken"}), (5, 28, "bunker_wall_pipes", {}),
                             (3, 25, "soviet_gauge_panel", {"state": "broken"}), (3, 26, "soviet_gauge_panel", {"state": "off"})):
        if not p.is_air(110, y, z):
            r.set(what, 111, y, z, "east", **more)
    box("steel_wardrobe west", 121, 1, 27, 20)
    box("transit_case west", 121, 1, 28, 26)
    box("first_aid_kit south", 120, 1, 24, 20)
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
    for x, z0, z1 in ((68, 88, 90), (98, 88, 90), (80, 90, 90)):
        for z in range(z0, z1 + 1):
            if p.is_air(x, -2, z):
                p.set(CONCRETE, x, -2, z)
    # Cables (X36..44, Z97..109)
    for x, z, what in ((44, 106, "switchgear_cabinet west"), (44, 107, "switchgear_cabinet west"), (44, 108, "switchgear_cabinet west"), (36, 107, "cable_reel south"),
                       (38, 109, "supply_pallet north"), (42, 109, "cable_reel north"), (36, 100, "crate_stack"), ):
        r.put(what, x, y, z)
    for x in range(38, 44):
        p.set("cable_trench_grate", x, -6, 107, "north", variant=1 if x == 40 else 0)
    for z in range(98, 109):
        for x in (36, 38) if z < 104 else (36, 40, 44):
            if p.is_air(x, -2, z) and not (x == 40 and z > 106):
                p.set("bunker_cable_tray", x, -2, z, "north")
    for z in (105, 106, 107):
        for up in (-3, -4):
            if p.is_air(44, up, z):
                r.set("electric_breaker" if up == -3 else "bunker_wall_pipes", 44, up, z, "west", **({"state": "broken" if z == 106 else "off"} if up == -3 else {}))
    for z in (99, 101, 104, 107):
        r.set("bunker_wall_pipes", 36, -4, z, "east")
    # The south gallery's west half: valves to squeeze past, and arrows somebody painted
    for x, z, way in ((47, 94, "south"), (48, 94, "south"), (53, 94, "south"), (54, 94, "south")):
        r.put(f"switchgear_cabinet {way}", x, y, z)
    for x in (49, 50, 53):
        if p.w.get(x, -2, 96)[0] == A + "bunker_cable_tray":
            p.air(x, -2, 96, x, -2, 96)
            p.set("bunker_cable_tray", x, y, 96, "east") if p.is_air(x, y, 96) else None
    for x, z in ((49, 95), (53, 95), (47, 95)):
        r.set("ash_scorch_decal", x, y, z)
    for x in (39, 40, 41, 43, 44, 46, 56, 58, 59):
        if p.is_air(x, -4, 96) and not p.is_air(x, -4, 97):
            r.set("electric_breaker" if x in (43, 44, 58) else "bunker_wall_pipes", x, -4, 96, "north", **({"state": "broken" if x == 44 else "off"} if x in (43, 44, 58) else {}))
    for x in (58, 80, 95):  # to the den
        r.set("stencil_decal", x, -3, 94, "south", face="wall", kind=1)
    r.set("emergency_beacon", 52, -3, 94, "south", state="broken") if not p.is_air(52, -3, 93) else None
    for x, z, what in ((46, 94, "supply_pallet north"), (52, 96, "pallet_rack north condition=loaded x2"), (57, 94, "engine_control_panel south"), (64, 95, "concrete_rubble north size=large"),
                       (64, 96, "concrete_rubble east size=medium"), (63, 96, "concrete_rubble south size=medium"), (64, 94, "concrete_rubble south size=large"), (41, 96, "sump_pump north"), (55, 96, "sump_pump north")):
        r.put(what, x, y, z)
    # The pumps (X56..68, Z85..91): five in a row under their main, one in pieces; the water stood here to the waist
    p.fill("pipe_large", 56, y + 2, 91, 68, y + 2, 91, axis="x")
    for x in (57, 59, 63, 65):
        r.put("sump_pump north", x, y, 91)
        p.set("pipe_large", x, y + 1, 91, axis="y")
    p.set("pipe_valve", 67, y + 2, 91, "north")
    r.put("supply_pallet north", 61, y, 91)
    r.set("sump_pump", 64, y, 88, "south")
    for x, z, what in ((60, 91, "fuel_pipe_manifold north"), (56, 88, "switchgear_cabinet east"), (56, 87, "switchgear_cabinet east"), (68, 86, "workbench_vise west"), (68, 85, "switchgear_cabinet west"), (57, 85, "oil_drum south"), (58, 85, "concrete_rubble south size=medium")):
        r.put(what, x, y, z)
    box("mechanical_parts_crate north", 66, y, 91, 28)
    for x, z in ((60, 88), (63, 90), (58, 89), (66, 88)):
        r.set("rust_stain_decal", x, y, z, face="floor")
    # The valves (X69..79, Z88..90): a low place in the middle
    p.fill("pipe_large", 69, y + 3, 90, 79, y + 3, 90, axis="x")
    for x in (71, 72, 73, 77, 78):
        p.fill("pipe_large", x, y, 90, x, y + 2, 90, axis="y") if x != 77 else None
    r.put("pipe_valve east", 74, y, 88)
    r.put("fuel_pipe_manifold south", 70, y, 88)
    p.fill(CONCRETE, 74, y + 2, 88, 75, y + 3, 90)
    # The sump (X80..92, Z84..91): its floor a grating over what has run here
    for x in range(82, 91):
        for z in (87, 88):
            p.set("cable_trench_grate", x, -6, z, "north", variant=1 if (x + z) % 5 == 0 else 0)
    for x, z, what in ((81, 85, "fuel_pipe_manifold north"), (81, 86, "oil_drum north"), (91, 85, "sump_pump west"), (91, 87, "sump_pump west"), (85, 84, "fuel_pipe_manifold south"),
                       (88, 91, "concrete_rubble north size=medium")):
        r.put(what, x, y, z)
    # Mud on its floor, rust under the pipes and beside the pumps, and the pumps' own pipes up into the roof
    rng = random.Random("chemical_plant mud")
    for x in range(80, 93):
        for z in range(84, 92):
            if p.w.get(x, -6, z)[0] != A + "cable_trench_grate" and p.is_air(x, y, z) and rng.random() < 1.2 - abs(z - 87.5) / 4:
                p.set("cracked_mud", x, -6, z)
    for x, up, z, way in ((92, -4, 85, "west"), (92, -4, 87, "west"), (84, -4, 91, "north"), (81, -4, 84, "south"), (89, -3, 84, "south")):
        r.set("rust_stain_decal", x, up, z, way, face="wall")
    for z in (85, 87):
        p.fill("pipe_large", 91, y + 1, z, 91, y + 3, z, axis="y")
    p.set("pipe_valve", 86, y, 86, "south")
    p.set("pipe_large", 87, y, 86, axis="x")
    p.set("pipe_large", 84, y, 86, axis="x")
    for x, z in ((85, 87), (87, 89), (84, 89), (88, 86), (86, 90)):
        r.set("rust_stain_decal", x, y, z, face="floor")
    box("contraband_case south", 87, y, 84, 38)
    r.set("factory_safety_sign", 80, -3, 87, "east", symbol="toxic_gas") if not p.is_air(79, -3, 87) else None
    # The clean way round, along the south
    for x, z in ((83, 95), (85, 94), (86, 96), (89, 95), (91, 94), (93, 96), (96, 95), (98, 94), (101, 95), (103, 96), (107, 95), (88, 96)):
        r.set("rust_stain_decal", x, y, z, face="floor")
    for x, z in ((84, 96), (90, 95), (95, 94), (102, 94), (99, 95), (88, 94)):
        r.set("moss_carpet_patch", x, y, z)
    for x, z, way in ((85, 94, "south"), (92, 94, "south"), (99, 96, "north"), (90, 96, "north"), (104, 94, "south")):
        for up in (-3, -4):
            r.set("rust_stain_decal", x, up, z, way, face="wall") if not p.is_air(x, up, z + (1 if way == "north" else -1)) else None
    for x0, x1, up, side in ((82, 86, -4, 94), (100, 105, -4, 96), (106, 112, -3, 94), (86, 90, -3, 96)):  # runs of small pipe along both walls
        for x in range(x0, x1 + 1):
            wall = side + (1 if side == 96 else -1)
            if p.is_air(x, up, side) and not p.is_air(x, up, wall):
                r.set("bunker_wall_pipes", x, up, side, "north" if side == 96 else "south")
    for x, up, side, what, more in ((94, -4, 94, "soviet_gauge_panel", {"state": "broken"}), (108, -4, 96, "vent_grate", {}), (96, -4, 96, "electric_breaker", {"state": "broken"}), (113, -4, 94, "vent_grate", {})):
        if p.is_air(x, up, side) and not p.is_air(x, up, side + (1 if side == 96 else -1)):
            r.set(what, x, up, side, "north" if side == 96 else "south", **more)
    for x, z, what in ((80, 96, "sump_pump north"), (81, 96, "supply_pallet north"), (87, 94, "switchgear_cabinet south"), (94, 96, "pallet_rack north condition=loaded x2"), (96, 94, "pallet_rack south condition=loaded x2"), (105, 94, "supply_pallet south"),
                       (109, 96, "sump_pump north"), (110, 96, "oil_drum north")):
        r.put(what, x, y, z)
    # The den (X98..111, Z79..90)
    r.plan(98, y, 80, """
        . . . . . . . . r r r . . .
        . . . . . . . . . . . . . .
        . . . . . . t t . . . . . m
        . . . . . . . . . . . . . m
        . . . . . . . . . . . . . .
        . . . . . . . . . . . . . .
        . . . . . . . . . . . . . c
        . . . . . . . . . . . . . c
        . . . . . . . . . . . . . .
        . . . . . k . . . s s . . .
    """, {"r": RACK.format("south") + " x2", "t": "folding_table south", "m": BARE.format("west") + " x2", "c": "crate_stack x2", "k": "crate_stack", "s": SHELF.format("north")})
    r.put("sleeping_bag south", 101, y, 84)
    r.put("sleeping_bag south", 103, y, 84)
    r.put("sleeping_bag east", 104, y, 87)
    r.put("water_jerrycan east", 98, y, 83)
    r.put("water_jerrycan east", 98, y, 84)
    r.set("clothing_rack", 99, y, 82, "south")
    r.set("left_behind", 102, y, 84, "south", thing="lantern")
    r.set("left_behind", 101, y, 86, "south", thing="lunch_box")
    r.set("left_behind", 104, y, 85, "west", thing="rucksack")
    r.put("folding_chair north", 104, y, 83)
    r.set("radio_station", 104, y + 1, 82, "south", state="on")
    r.set("left_behind", 105, y + 1, 82, "south", thing="notebook")
    box("transit_case south", 109, y, 80, 30)
    box("equipment_crate north", 101, y, 89, 32)
    box("contraband_case west", 111, y, 85, 30)
    r.set("scattered_papers", 105, y, 83)
    r.lamps(-2, [(41, 105), (42, 95), (54, 95), (60, 88), (66, 90), (73, 89), (83, 89), (90, 86), (84, 95), (96, 95), (110, 95), (104, 85), (109, 88)],
            broken=[(42, 95), (73, 89), (90, 86), (96, 95)])


def cover(p: Plant, r: Rooms, box) -> None:
    """What stands two high, set left and right by turns, so that nowhere one sees further than twenty blocks along a floor."""
    cabinet, crates, drums, poles = "switchgear_cabinet {}", "crate_stack x2", "oil_drum north x2", "steel_scaffolding x2"
    for y, places in {
        1: [(74, 74, "cable_reel east"), (69, 78, "supply_pallet north"), (79, 61, "fuel_pipe_manifold north"), (75, 63, "crate_stack"), (65, 84, "supply_pallet north"), (60, 67, "supply_pallet north"), (71, 80, "crate_stack"), (73, 79, "wood_debris north"),
            
            (68, 77, "crate_stack"), (73, 66, drums), (73, 67, "oil_drum north"),
            (74, 88, "cargo_rack west condition=empty x2"), (74, 89, "cargo_rack west condition=empty x2"), (90, 73, cabinet.format("west")),
            (57, 77, "engine_control_panel north"), (60, 41, "supply_pallet north"), (74, 41, cabinet.format("north")), (60, 38, "server_rack south state=broken"),
            (73, 38, poles), (73, 37, poles), (87, 65, "sump_pump north"), (80, 74, "supply_pallet north"), (81, 74, "cryo_dewar north"), (85, 73, "fuel_pipe_manifold north"), (51, 68, "sump_pump south"),
            (51, 63, "cargo_rack south condition=empty"), (52, 63, "cargo_rack south condition=empty"), (71, 69, "supply_pallet north"),
            (82, 80, poles), (77, 73, "pipe_valve north"), (79, 66, "fuel_pipe_manifold north"), (80, 66, "oil_drum north"), (87, 68, "supply_pallet west"), (87, 69, "cryo_dewar west"), (63, 72, "supply_pallet north"),
            (54, 65, "bar_stool north"), (53, 74, "supply_pallet east"), (52, 75, "paper_box_stack north"), (77, 88, "sump_pump west"), (76, 87, "supply_pallet west"),
            (59, 81, "field_generator north state=broken"), (59, 82, "paper_box_stack north"), (64, 80, "biohazard_bin west"), (60, 89, "supply_pallet north"), (59, 90, "paper_box_stack north"),
            (90, 80, "supply_pallet west"), (90, 77, "cryo_dewar west"), (90, 84, "cargo_rack west condition=empty"), (90, 83, "cargo_rack west condition=empty"),
            (67, 38, "hepa_air_scrubber south state=off"), (50, 38, "cryo_dewar south"), (50, 39, "supply_pallet east"), (84, 38, "paper_box_stack south"), (78, 40, "fuel_pipe_manifold north"), (63, 40, "sump_pump north")],
        7: [(55, 58, "cryo_dewar north"), (75, 58, cabinet.format("south")), (65, 59, poles), (83, 59, "crate_stack"), (58, 38, "oil_drum south"), (77, 38, "cable_reel north"), (90, 52, drums), (90, 68, "engine_control_panel east"),
            (68, 50, "supply_pallet east"), (68, 65, poles), (69, 68, "supply_pallet north"), (57, 73, "paper_box_stack south"), (99, 57, crates),
            (71, 37, "oil_drum south"), (84, 38, "supply_pallet north"), (50, 52, "sump_pump west"), (50, 69, "supply_pallet east"), (64, 77, "fuel_pipe_manifold west"), (54, 76, "cable_reel north"), (69, 55, poles), (54, 58, "supply_pallet south"), (71, 59, "fuel_pipe_manifold north"), (72, 59, "oil_drum north"),
            (80, 58, "fuel_pipe_manifold south"), (86, 58, "supply_pallet south"), (87, 59, "field_generator north state=broken"), (91, 60, "workbench_vise west"), (91, 44, "supply_pallet west"),
            (62, 38, "supply_pallet south"), (66, 37, "paper_box_stack south"), (82, 37, "cryo_dewar south"), (89, 38, "paper_box_stack west"), (50, 56, "supply_pallet east"), (50, 67, "fuel_pipe_manifold east"), (58, 77, "crate_stack"),
            (61, 82, "supply_pallet east"), (60, 79, "cryo_dewar east"), (66, 73, "supply_pallet north"),
            # The loft and its gallery
            (101, 75, "cargo_rack south condition=empty x2"), (102, 75, "cargo_rack south condition=empty x2"), (108, 77, "supply_pallet north"), (109, 77, "crate_stack"), (109, 74, "swivel_chair east"), (107, 70, "crate_stack"),
            (100, 71, "paper_box_stack north"), (103, 80, "paper_box_stack north"), (108, 80, "crate_stack"), (111, 80, "oil_drum north"), (109, 71, "supply_pallet west"), (106, 78, "pallet_jack south")],
        -1: [(87, 46, "switchgear_cabinet west"), (62, 59, "oil_drum north")],
        -5: [(79, 89, "switchgear_cabinet west"), (79, 88, "concrete_rubble north size=medium"), (94, 88, "switchgear_cabinet west"), (95, 89, "crate_stack x2"), (57, 95, "pallet_rack north condition=loaded x2"), (88, 95, crates), (103, 95, cabinet.format("south")), (113, 95, "sump_pump west"), (99, 94, "pallet_rack south condition=empty x2"), (72, 88, "fuel_pipe_manifold south"), (107, 96, "paper_box_stack north"), (48, 96, "sump_pump north"),
             (60, 85, "oil_drum south"), (63, 87, "sump_pump north"), (86, 91, "concrete_rubble north size=medium"), (91, 90, "fuel_pipe_manifold west"),
             (106, 84, "corrugated_sheet west x2"), (106, 86, "corrugated_sheet west x2"), (103, 80, "corrugated_sheet east x2"), (102, 86, "field_stove south state=off"), (107, 81, "crate_stack"),
             (99, 86, "supply_pallet east"), (99, 85, "crate_stack")],
    }.items():
        for x, z, what in places:
            r.put(what, x, y, z)
    # The boilers, the packers, the pump well
    for x, z, what in ((102, 13, "sump_pump north"), (102, 14, "crate_stack"), (108, 17, "supply_pallet south"), (116, 9, "crate_stack x2"), (114, 21, "fuel_pipe_manifold north"),
                       (113, 21, "sump_pump north"), (118, 19, "supply_pallet west"), (118, 20, "crate_stack"), (103, 9, "supply_pallet south"), (111, 21, "oil_drum north"),
                       (111, 69, "cargo_rack west condition=empty x2"), (110, 73, "supply_pallet west"), (105, 71, "bar_stool north"), (107, 71, "bar_stool north"), (104, 77, "supply_pallet north"), (104, 78, "crate_stack"),
                       (108, 75, "crate_stack x2"), (109, 75, "paper_box_stack north"), (102, 72, "supply_pallet north"), (103, 74, "paper_box_stack east"), (109, 79, "supply_pallet north"), (99, 69, "crate_stack"),
                       (113, 91, "sump_pump east"), (118, 88, "crate_stack x2"), (113, 92, "paper_box_stack east")):
        r.put(what, x, 1, z)
    r.lamps(4, [(114, 88)], broken=[(114, 88)])


def on_strong_rooms(p: Plant, r: Rooms, box) -> None:
    """What hangs on the strong rooms' outer walls. They are the largest bare faces under a roof here, and one looks at them all the way."""
    for facing, plane, things in (
            # The master control room: over the pit, to the east gallery, to the front
            ("north", 73, ((67, 14, "exhaust_fan", {"state": "off"}), (67, 12, "electric_breaker", {"state": "off"}), (68, 12, "electric_breaker", {"state": "broken"}),
                           (72, 12, "factory_safety_sign", {"symbol": "hard_hat"}), (71, 15, "vent_grate", {}), (76, 15, "emergency_beacon", {"state": "broken"}), (81, 15, "vent_grate", {}),
                           (78, 12, "broadcast_speaker", {"state": "off"}), (82, 12, "wall_vent", {}), (76, 11, "bunker_wall_pipes", {}))),
            ("east", 87, ((78, 14, "exhaust_fan", {"state": "off"}), (84, 15, "wall_vent", {}), (75, 15, "vent_grate", {}), (81, 12, "factory_safety_sign", {"symbol": "high_voltage"}),
                          (83, 12, "electric_breaker", {"state": "off"}), (84, 12, "electric_breaker", {"state": "off"}), (80, 11, "bunker_wall_pipes", {}))),
            ("south", 87, ((75, 14, "exhaust_fan", {"state": "broken"}), (69, 15, "vent_grate", {}), (81, 15, "vent_grate", {}), (84, 13, "wall_vent", {}), (71, 12, "electric_meter", {}),
                           (76, 11, "bunker_wall_pipes", {}))),
            ("west", 65, ((77, 15, "vent_grate", {}), (85, 14, "exhaust_fan", {"state": "off"}))),
            # The process store beside it, where the main stairs arrive
            ("north", 77, ((51, 9, "electric_breaker", {"state": "off"}), (52, 9, "electric_breaker", {"state": "broken"}), (55, 9, "factory_safety_sign", {"symbol": "corrosive"}),
                           (57, 8, "wall_vent", {}), (53, 10, "bunker_wall_pipes", {}))),
            # The bonded store, to the racks
            ("south", 52, ((107, 3, "wall_vent", {}), (110, 3, "electric_breaker", {"state": "off"}), (111, 3, "electric_breaker", {"state": "off"}), (114, 3, "soviet_gauge_panel", {"state": "off"}),
                           (115, 3, "soviet_gauge_panel", {"state": "broken"}), (118, 3, "factory_safety_sign", {"symbol": "corrosive"}), (112, 4, "bunker_wall_pipes", {})))):
        for along, y, what, more in things:
            r.set(what, *((along, y, plane) if facing in ("north", "south") else (plane, y, along)), facing, **more)
    # Hot water, up out of the hall's floor and in at the control room's corner
    p.fill("pipe_large", 86, 1, 73, 86, 14, 73, axis="y")
    p.set("pipe_large_elbow", 86, 15, 73, "south")


def join_pipes(p: Plant, r: Rooms, box) -> None:
    """Small pipe on a wall goes on from wherever it was hung to the next corner, or to what is in its way: no lone lengths of it."""
    hung = [(at, props["facing"]) for at, (name, props, _) in p.w.cells.items() if name == A + "bunker_wall_pipes"]
    for (x, y, z), facing in hung:
        dx, _, dz = DIR_VEC[OPP[facing]]
        for ax, _, az in (DIR_VEC[CW[facing]], DIR_VEC[OPP[CW[facing]]]):
            for k in range(1, 16):
                cx, cz = x + ax * k, z + az * k
                if not p.is_air(cx, y, cz) or not _built(p.w.get(cx + dx, y, cz + dz)[0]) or "window" in p.w.get(cx + dx, y, cz + dz)[0]:
                    break
                p.set("bunker_wall_pipes", cx, y, cz, facing)


def stages() -> list:
    return [lockers, showers, sick_bay, dispatchers, lobby, laboratory, upper_passage, archive, cold_room, quality, office_store, pit, hall_floor, pump_shop, dosing, wash_down, north_side,
            galleries, hall_store, control_room, strong_store, receiving, racks, quarantine_cage, packers, forwarding, loft, balance_room, boilers, switch_room, boiler_entry, duty_room, under, cover, on_strong_rooms, join_pipes]


# Every room, by its inside corners and where one stands: count() tells how full each is, none left out.
ROOMS = {
    "lockers": (11, 1, 106, 19, 115), "showers": (11, 1, 97, 19, 104), "sick bay": (21, 1, 97, 32, 103), "dispatchers": (21, 1, 109, 30, 115), "lobby": (32, 1, 105, 41, 115),
    "office passage": (21, 1, 105, 31, 107), "laboratory": (23, 7, 97, 32, 103), "upper passage": (23, 7, 105, 41, 107), "archive": (11, 7, 110, 26, 115), "cold room": (28, 7, 109, 33, 115),
    "quality": (35, 7, 109, 41, 115), "office store": (13, 7, 99, 20, 106), "roof hut": (34, 12, 97, 41, 103),
    "pit": (57, -1, 43, 87, 59), "hall floor": (49, 1, 60, 91, 91), "pump shop": (76, 1, 76, 87, 84), "dosing": (79, 1, 87, 90, 91), "wash-down": (50, 1, 79, 57, 91), "north side": (49, 1, 37, 91, 41),
    "galleries": (49, 7, 37, 91, 77), "hall store": (51, 7, 80, 56, 86), "control room": (68, 12, 76, 84, 84),
    "strong store": (106, 1, 41, 118, 49), "goods in": (98, 1, 37, 103, 52), "racks": (104, 1, 52, 121, 67), "cage": (98, 1, 53, 102, 66), "packers": (98, 1, 68, 111, 81), "forwarding": (113, 1, 71, 120, 81),
    "loft": (98, 7, 68, 111, 81), "loft gallery": (98, 7, 43, 99, 67), "balance room": (113, 7, 71, 120, 81),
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
