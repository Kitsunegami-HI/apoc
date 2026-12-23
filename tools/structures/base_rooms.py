"""The rooms of the military base: build_military_base.py makes its blocks, its vaults and its stairs, and calls these.

``partition()`` puts up the walls within the headquarters and the underground command post, ``furnish()`` what stands in the rooms.
Coordinates are the base's own: walk level Y=1 in the open buildings, 2 in the vaults above ground, -12 in the one below.
The searched containers stand here with the props; how many there are is pinned by the builder and the GameTests (45: 28 open,
3 behind the green door, 3 behind the storeroom's key, 2 behind the yellow door, 4 behind the armoury's key, 5 behind the blue one).
"""
from __future__ import annotations

from room_kit import EMPTY, RACK, SHELF, STOCKED, Rooms

WALL, SKIRT = "apoc_facility:weathered_concrete", "apoc_facility:bunker_dado_concrete"
DOOR = "apoc_facility:hospital_swing_door"
GLASS = "apoc_facility:mall_storefront_glass"
DEEP = -12


def partition(b) -> None:
    # The headquarters: the hall with the guard and the stairs down, the operations room to the east, two offices to the south.
    b.fill(50, 1, 52, 57, 4, 52, WALL)
    b.fill(50, 1, 53, 50, 4, 65, WALL)
    b.fill(39, 1, 66, 57, 4, 66, WALL)
    b.fill(48, 1, 67, 48, 4, 73, WALL)
    for z in (55, 56, 57):  # the guard sees the maps, and the maps the guard
        b.fill(50, 2, z, 50, 3, z, GLASS)
    b.place_door(53, 1, 52, DOOR, "south", hinge="left")
    b.place_door(50, 1, 63, DOOR, "east", hinge="left")
    b.place_door(53, 1, 66, DOOR, "south", hinge="right")
    b.place_door(45, 1, 66, DOOR, "south", hinge="left")
    b.place_door(48, 1, 71, DOOR, "west", hinge="left")
    # The barracks' washroom.
    b.fill(20, 1, 23, 20, 4, 24, WALL)
    b.fill(20, 1, 26, 25, 4, 26, WALL)

    # Under the ground: the war room to the west and the reserve to the east keep the whole height; between them, under a lower
    # ceiling, the medical bay, the crew's quarters and the plant, along a passage two wide.
    b.fill(57, DEEP + 4, 34, 70, -5, 53, WALL)
    for x in (56, 71):
        b.fill(x, DEEP, 34, x, -5, 53, WALL)
        b.clear_air(x, DEEP, 45, x, DEEP + 2, 46)
        b.clear_air(x, DEEP, 51, x, DEEP + 1, 51)
    for z in (44, 47):
        b.fill(57, DEEP, z, 70, DEEP + 3, z, WALL)
    b.fill(64, DEEP, 48, 64, DEEP + 3, 53, WALL)
    b.clear_air(60, DEEP, 44, 61, DEEP + 2, 44)
    b.clear_air(68, DEEP, 44, 68, DEEP + 1, 44)
    b.clear_air(60, DEEP, 47, 60, DEEP + 1, 47)
    b.clear_air(67, DEEP, 47, 67, DEEP + 1, 47)
    # The computers, behind glass.
    b.fill(46, DEEP, 34, 46, DEEP + 2, 41, GLASS)
    b.fill(46, DEEP, 41, 55, DEEP + 2, 41, GLASS)
    b.fill(46, DEEP + 3, 34, 46, DEEP + 3, 41, WALL)
    b.fill(46, DEEP + 3, 41, 55, DEEP + 3, 41, WALL)
    b.clear_air(50, DEEP, 41, 51, DEEP + 1, 41)

    # A painted skirt round every open building, and along the walls within.
    for x0, y, z0, x1, z1 in ((38, 1, 48, 58, 74), (12, 1, 22, 26, 43), (12, 1, 56, 26, 68), (70, 1, 22, 84, 35), (46, DEEP, 34, 71, 53)):
        for z in range(z0, z1 + 1):
            for x in range(x0, x1 + 1):
                if b.get(x, y, z)[0] == WALL and b.get(x, y + 1, z)[0] != "minecraft:air":
                    b.set(x, y, z, SKIRT)


def furnish(b) -> None:
    r = Rooms(b)
    headquarters(r)
    west_wing(r)
    infirmary(r)
    vaults(r)
    war_room(r)
    below(r)
    reserve(r)
    yard(r)
    r.done()


def headquarters(r: Rooms) -> None:
    y = 1
    # The hall: who came in stood before the guard's counter; the stairs down were behind him, and sandbags before them at the end.
    r.plan(39, y, 49, """
        T g . . . . . . . . . . . w w w . v x
        f . . . . . . . . . . . . . . . . . .
        f . . . . . . . . . . . . . . . . . p
        . . . . . c c c . . . # # # # # # # #
        . . . . . . h . . . . #
        . . . . . . . . . . . #
        s s . . . . . . . . . #
        . . . . . z z z . . . #
        . . . . . . . . . . . #
        # . . # . . . . . . . #
        # . . # . e . e . . . #
        # . . # . e . e . . . #
        # . . # . . . . . . . #
        # . . # # # # # # . . #
        # . . . . . . . . # . #
        . # # # # # # # # . . #
        o . . . . . . . . . . #
    """, {"T": "transit_case south", "g": "armor_stand_military south", "w": "waiting_bench south", "v": "water_dispenser_military south",
          "f": SHELF.format("east") + " x2", "p": "paper_box_stack west", "x": "crate_stack south", "c": "reception_counter north", "h": "swivel_chair north",
          "s": "sandbag north layers=2 damaged=false", "z": "sandbag north layers=2 damaged=true", "e": "folding_chair east", "o": "oil_drum east"})
    r.set("military_bulletin_board", 39, y + 1, 53, "east")
    r.set("briefing_board", 49, y + 1, 59, "west")
    r.set("briefing_board", 49, y + 1, 60, "west")
    for what, x, z in (("scattered_papers north", 47, 53), ("scattered_papers west", 44, 57), ("mall_trash_bin south", 51, 49), ("caution_a_frame north", 43, 61),
                       ("fire_extinguisher west", 49, 52)):
        r.put(what, x, y, z)
    for x, z in ((46, 57), (45, 58), (42, 57), (46, 55)):
        r.set("blood_decal", x, y, z, None)
    r.stencil("stripes", 40, y, 57)
    r.stencil("stripes", 41, y, 57)
    r.lamps(4, [(42, 52), (53, 50), (48, 56), (44, 60), (49, 62), (45, 65)], broken=[(48, 56), (45, 65)])

    # Operations: maps in the middle, wireless along the wall, the watch officers' desks across from it.
    r.plan(51, y, 53, """
        F . . . . p S
        . . . . . . .
        . . . . . w R
        . . m m . . t
        . . m m . w R
        . . h . . . .
        . . . . . w C
        D . . . . . C
        . . . . . w C
        D . . . . . .
        . . . . . . k
        . . . . . . k
        x . . . f f k
    """, {"F": SHELF.format("south") + " x2", "f": SHELF.format("north") + " x2", "p": "paper_box_stack south", "S": STOCKED.format("west"), "R": "radio_station west state=on", "t": "rugged_terminal west state=on",
          "w": "swivel_chair east", "m": "tactical_map_table north", "h": "folding_chair north", "C": "cctv_console west", "D": "desk east", "k": "server_rack west state=on x2", "x": "crate_stack north"})
    r.set("briefing_board", 57, y + 1, 58, "west")
    r.set("bunker_wall_clock", 57, y + 2, 60, "west", state="off")
    for what, x, z in (("scattered_papers west", 55, 57), ("scattered_papers north", 53, 61), ("scattered_papers south", 52, 55)):
        r.put(what, x, y, z)
    r.lamps(4, [(54, 55), (54, 61)], broken=[(54, 61)])

    # The commander's office: the desk looks at both doors.
    r.plan(39, y, 67, """
        P . . . . . . . F
        . . . . . . . . .
        . . . . . . . . .
        t . . D b . . . .
        . . . . . . . . .
        . . . . . . . . a
        f f T . . f f p .
    """, {"P": "photocopier south", "F": SHELF.format("south") + " x2", "D": "desk south", "b": "office_desk south", "f": SHELF.format("north") + " x2", "t": "tactical_map_table east", "a": "armor_stand_military west",
          "T": "transit_case north", "p": "paper_box_stack north"})
    r.set("briefing_board", 39, y + 1, 71, "east")
    r.put("scattered_papers west", 43, y, 71)
    r.put("scattered_papers west", 42, y, 69)
    r.set("blood_decal", 41, y, 71, None)
    r.lamps(4, [(43, 70)])

    # Signals: the racks, and the two who slept beside them.
    r.plan(49, y, 67, """
        k k k . . . . . B
        . . . . . . . . .
        . . . . . . . . .
        . . . . . . . . F
        . . . . . . . . .
        . . . . . . . . .
        g u . C C R . j c
    """, {"k": "server_rack south state=on x2", "B": "bunk north x2", "F": "steel_footlocker west", "g": "field_generator north state=off", "u": "fuel_jerrycan north",
          "C": "cctv_console north", "R": "radio_station north state=broken", "j": "crate_stack north", "c": "cable_reel north"})
    r.put("swivel_chair south", 53, y, 72)
    r.put("desk east", 54, y, 69)
    r.put("cubicle_partition north", 54, y, 68)
    r.put("scattered_papers east", 51, y, 70)
    r.set("soviet_gauge_panel", 49, y + 2, 73, "north", state="on")
    r.lamps(4, [(53, 70)], broken=[(53, 70)])


def west_wing(r: Rooms) -> None:
    y = 1
    # The barracks: beds along the wall, a card game under the lamp, the washroom behind its own wall.
    r.plan(13, y, 23, """
        . . . . . . . # w w . t .
        B . . . . . . # . . . . .
        . . . . . . . . . . . . .
        B . . . . . . # # # # # #
        . . . . . . . . . . . . .
        B . G . . . . . . . . . .
        . . . . c m n . . . . . .
        B . . . . . . . . . . . C
        . . . . . . . . . . . . .
        . L e W . . . . . x . . C
    """, {"B": "bunk west x2", "C": "bunk east x2", "G": "steel_footlocker east", "w": "barracks_washbasin south", "t": "barracks_toilet south", "c": "folding_chair east",
          "m": "folding_table north", "n": "folding_chair west", "L": "locker north", "W": "steel_wardrobe north", "e": "armor_stand_military north", "x": "crate_stack north"})
    r.put("sleeping_bag south", 18, y, 23)
    r.put("scattered_papers east", 17, y, 26)
    r.put("scattered_papers east", 21, y, 30)
    r.lamps(4, [(17, 25), (16, 30), (23, 29), (23, 24)], broken=[(16, 30)])

    # The mess: the counter with the stove behind it, long tables, a bench gone for firewood.
    r.plan(13, y, 34, """
        V . . . . . . . . . . . I
        V . c . . . . . . . . . .
        D . c . . e e . . . . . .
        . . c . . m m m . . . . .
        R . . . . e e e . . . . .
        . . c . . . . . . . . . .
        . . c . . e e e . e e e .
        R . c . . m m m . m m m .
        . . . . . e . e . e e e .
    """, {"V": "field_stove east state=on", "I": STOCKED.format("west"), "c": "canteen_counter east", "D": "water_dispenser_military east", "R": "ration_box east",
          "m": "mess_table north", "e": "mess_bench north"})
    r.put("wood_debris north", 22, y, 35)
    r.put("mall_trash_bin west", 25, y, 40)
    r.set("blood_decal", 20, y, 39, None)
    r.set("blood_decal", 21, y, 39, None)
    r.lamps(4, [(14, 38), (19, 39), (23, 36), (23, 40)], broken=[(23, 40)])

    # The quartermaster's store: racks in rows, most of them picked over, the bench under the lamp.
    r.plan(13, y, 57, """
        S r r e . S e r . . . j j
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        r e r . e r r x . . . . .
        . . . . . . . . . . . . .
        . . . . . . . . . . . . .
        . . . e r e x . . p p . .
        d . . . . . . . . . . . .
        d . . . . . . . . . . . w
        . . . . . . . . . . . . .
        T n . Q n m . K . c c . o
    """, {"S": STOCKED.format("south"), "r": RACK.format("south") + " x2", "e": EMPTY.format("south") + " x2", "x": "crate_stack south", "j": "crate_stack south x2", "p": "supply_pallet south",
          "d": "oil_drum east", "w": "workbench_vise west", "T": STOCKED.format("north"), "n": RACK.format("north") + " x2", "m": EMPTY.format("north") + " x2", "Q": "equipment_crate north",
          "K": "transit_case north", "c": "cable_reel north", "o": "fuel_jerrycan north"})
    r.put("pallet_jack north", 20, y, 65)
    r.put("scattered_papers east", 23, y, 60)
    r.lamps(4, [(15, 59), (22, 59), (15, 65), (22, 65)], broken=[(15, 65)])


def infirmary(r: Rooms) -> None:
    y = 1
    r.floor(71, 0, 23, 83, 34, "clinical_tile")
    r.plan(71, y, 23, """
        . . . f f . . . . . . . .
        M . . . . . . . . . . b i
        . . . . . . . . . s . . .
        D . . . . . . . . . . b v
        . . . . . . . . . s . . .
        . . . . . . . . . . . b i
        . . . . . . . . . . . . .
        . . . . . . . . . . . . E
        . . . t . . . s . . . . .
        . . . . . O V . . . . . E
        . . . . . . . . . . . . .
        u u . A . . F . . L n n z
    """, {"f": SHELF.format("south"), "n": SHELF.format("north"), "M": "medicine_cabinet east", "b": "bed east", "i": "iv_stand west", "s": "medical_screen north", "D": "desk east", "v": "vital_monitor west state=on",
          "E": "stretcher east", "O": "field_operating_table north", "V": "vital_monitor west state=on", "t": "iv_stand east", "u": "scrub_sink north", "A": "autoclave_sterilizer north", "F": "first_aid_kit north",
          "L": "steel_footlocker north", "z": "biohazard_bin north"})
    for x, z in ((76, 33), (77, 33), (78, 32), (79, 31), (80, 30)):
        r.set("blood_decal", x, y, z, None)
    r.put("body_bag west", 73, y, 30)
    r.put("wheeled_gurney east", 76, y, 27)
    r.put("scattered_papers east", 73, y, 27)
    r.lamps(4, [(74, 26), (79, 26), (73, 31), (80, 31)], broken=[(73, 31)])


def vaults(r: Rooms) -> None:
    y = 2
    # Behind the green door, the officers' store: signed for at the desk.
    r.plan(14, y, 46, """
        W . f f . a . r e r .
        . . . . . . . . . . .
        . . . . . . . . . . .
        Q . . D . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        T . n m . . g . x x .
    """, {"W": "steel_wardrobe east", "f": SHELF.format("south"), "a": "armor_stand_military south", "r": RACK.format("south") + " x2", "e": EMPTY.format("south") + " x2", "Q": "equipment_crate east", "D": "desk west",
          "T": "transit_case east", "n": RACK.format("north") + " x2", "m": EMPTY.format("north") + " x2", "g": "weapon_rack north display=smg", "x": "crate_stack north"})
    r.put("scattered_papers east", 19, y, 50)
    r.lamps(4, [(17, 50), (22, 49)])

    # Behind the storeroom's key.
    r.plan(14, y, 72, """
        Q r e r . e r . x x .
        . . . . . . . . . . .
        . . . . . . . . . . .
        R . . p p . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . .
        A n m . n n . m . o .
    """, {"Q": "equipment_crate east", "r": RACK.format("south") + " x2", "e": EMPTY.format("south") + " x2", "x": "crate_stack south", "R": "ration_box east", "p": "supply_pallet north", "A": "ammo_crate east",
          "n": RACK.format("north") + " x2", "m": EMPTY.format("north") + " x2", "o": "oil_drum north"})
    r.lamps(4, [(17, 75), (22, 75)], broken=[(17, 75)])

    # Behind the yellow door, the pharmacy: what was drawn up, and what it was drawn from.
    r.plan(72, y, 38, """
        f f . q q . K . d d M
        . . . . . . . . . . .
        . . . . . . . . . . F
        . . . . . . . . . . .
        . . . . . . . . . . .
        . . . . . . . . . . H
        u . c . t C . . z z .
    """, {"f": SHELF.format("south"), "q": "biosafety_cabinet south state=on", "K": "autoclave_sterilizer south", "d": "cryo_dewar south", "M": "medicine_cabinet west", "F": "first_aid_kit west",
          "H": "hazmat_rack west", "u": "scrub_sink north", "c": "lab_centrifuge north", "t": "rugged_terminal north state=on", "C": "vital_monitor north state=on", "z": "biohazard_bin north"})
    r.put("broken_glass_debris east", 76, y, 41)
    r.lamps(4, [(75, 41), (80, 41)])

    # Behind the armoury's key, two rooms: the guns, and what they fire.
    r.plan(70, y, 68, """
        h . . r s . m . w
        . . . . . . . . .
        . . . . . . . . a
        . . . . . . . . A
        x . n n . c . . Q
    """, {"h": "ordnance_rack south", "r": "weapon_rack south display=rifle", "s": "weapon_rack south display=shotgun", "m": "weapon_rack south display=smg", "w": "gun_workbench west", "a": "armor_stand_military west",
          "A": "ammo_crate west", "Q": "equipment_crate west", "x": "crate_stack north", "n": "weapon_rack north display=empty", "c": "supply_pallet north"})
    r.lamps(4, [(74, 70)])
    r.plan(70, y, 77, """
        r e . x . r r . O
        . . . . . . . . .
        . . . . . . . . a
        . . . . . . . . .
        d . . . C . n n S
    """, {"r": RACK.format("south") + " x2", "e": EMPTY.format("south") + " x2", "x": "crate_stack south", "O": "ordnance_rack west", "a": "armor_stand_military west", "d": "supply_pallet north", "C": "case north",
          "n": RACK.format("north") + " x2", "S": "ammo_shelf west"})
    r.lamps(4, [(74, 79)], broken=[(74, 79)])


def war_room(r: Rooms) -> None:
    y = DEEP
    # The last staff held out here: the wireless and the screens to the north, the maps in the middle, sandbags before the door.
    r.plan(38, y, 34, """
        R t R . C C C . # . . . . . . . . .
        . . v . v . v . # . k . k . k . k .
        . . . . . . . . # . k . k . k . k .
        . . . . . . . . # . k . k . k . k .
        . . . . . . . . # . k . k . k . k .
        . . . . . . . . # . . . . . . . . .
        . . . . . . . . # . . . . . . . . .
        l . . . n . n . # # # # . . # # # #
        . . . . m m m . . . . . . . . . . .
        . . . . m m m x . . . . D G . . . .
        f . . . . . . . . . . . D G . . . #
        f . . . e . e . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . .
        p . . q i . . . . . . . . . . . . #
        p . . . . . . . . . . . . . . . . .
        . . . . s s . . . . . s s s . . . .
        b . . . . . . . . . . . . . . . j j
        b . . . . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . . . . j
        o d . q . . . . . . . . a a . T . j
    """, {"R": "radio_station south state=on", "t": "rugged_terminal south state=on", "C": "cctv_console south", "v": "swivel_chair north", "k": "server_rack west state=on x2", "l": "floodlight east state=on",
          "n": "folding_chair south", "m": "tactical_map_table north", "x": "folding_chair west", "e": "folding_chair north", "D": "desk west", "G": "desk east", "f": SHELF.format("east") + " x2",
          "p": "paper_box_stack east", "s": "sandbag south layers=2 damaged=false", "b": "sleeping_bag east", "o": "water_dispenser_military north", "d": "field_stove north state=off", "q": "crate_stack north", "i": "supply_pallet north",
          "j": "crate_stack west", "a": "armor_stand_military north", "T": "transit_case north"})
    for z in (42, 43):
        r.set("briefing_board", 38, y + 1, z, "east")
    r.set("bunker_wall_clock", 38, y + 2, 45, "east", state="off")
    r.set("soviet_gauge_panel", 55, y + 1, 40, "west", state="on")
    r.set("military_sign", 48, y + 1, 53, "north", symbol="restricted")
    for z in (49, 50):
        r.stencil("stripes", 47, y, z)
    for what, x, z in (("scattered_papers west", 43, 46), ("scattered_papers north", 40, 40), ("scattered_papers south", 48, 44), ("scattered_papers north", 50, 48), ("broken_glass_debris east", 47, 42),
                       ("ballistic_shield_wall south", 44, 49)):
        r.put(what, x, y, z)
    for x, z in ((45, 51), (45, 50), (46, 47), (51, 46), (52, 46), (54, 45)):
        r.set("blood_decal", x, y, z, None)
    r.lamps(-5, [(x, z) for x in (41, 47, 53) for z in (37, 44, 50)], broken=[(47, 37), (53, 50)], off=[(41, 50)])


def below(r: Rooms) -> None:
    y = DEEP
    # The passage, and the blood along it.
    r.lamps(y + 3, [(60, 45), (67, 45)], broken=[(67, 45)])
    for x, z in ((57, 45), (58, 46), (60, 45), (61, 43), (61, 41)):
        r.set("blood_decal", x, y, z, None)
    r.stencil("ahead", 65, y, 46, "east")
    r.tray(y + 3, 46, 57, 70)
    for x in (58, 64):
        r.set("bunker_wall_pipes", x, y + 1, 45, "south")

    # The medical bay: whoever was carried here lies by the wall.
    r.plan(57, y, 34, """
        h h h . u u . A . M . f f .
        . . . . . . . . . . . . . .
        . . . . . . . . . . . . . b
        . . . . . O v . . . . . . i
        . . . . . . . . . . s . . b
        . . . . . . . . . . . . . v
        . . . . . . . . . . s . . b
        d . . . . . . . . . . . . .
        d . . . . . . . . . . . . g
        . . . . . . . z z . . . . g
    """, {"h": "hazmat_rack south", "u": "scrub_sink south", "A": "autoclave_sterilizer south", "M": "medicine_cabinet south", "f": SHELF.format("south"), "b": "bed east", "i": "iv_stand west",
          "O": "field_operating_table north", "v": "vital_monitor west state=on", "s": "medical_screen north", "d": "cryo_dewar east", "g": "body_bag west", "z": "biohazard_bin north"})
    r.put("wheeled_gurney east", 64, y, 41)
    r.set("surgical_lamp", 62, y + 3, 37, "north", state="on")
    for x, z in ((62, 38), (61, 38), (62, 40)):
        r.set("blood_decal", x, y, z, None)
    r.lamps(y + 3, [(59, 36), (59, 41), (66, 36), (66, 41)], broken=[(59, 41)])

    # The crew's quarters.
    r.plan(57, y, 48, """
        B . x . . . C
        . . . . . . .
        . . . . . . C
        . . . . . . .
        . . . . . . C
        B . . c t . .
    """, {"B": "bunk west x2", "C": "bunk east x2", "x": "crate_stack south", "t": "folding_table north", "c": "folding_chair east"})
    r.set("military_bulletin_board", 61, y + 1, 48, "south")
    r.put("scattered_papers east", 59, y, 50)
    r.lamps(y + 3, [(60, 50)])

    # The plant: the air and the current of the command post.
    r.plan(65, y, 48, """
        g . . . s s
        . . . . . .
        P . . . . .
        . . . . . .
        P . . . . .
        . . o k . w
    """, {"g": "safehouse_generator east state=off", "s": "switchgear_cabinet south", "P": "sump_pump east + pipe_large axis=y x3", "k": "trailer_generator north state=on", "o": "fuel_jerrycan north", "w": "workbench_vise north"})
    r.set("soviet_gauge_panel", 70, y + 1, 49, "west", state="on")
    r.lamps(y + 3, [(68, 51)], broken=[(68, 51)])


def reserve(r: Rooms) -> None:
    y = DEEP
    # The strategic reserve: racks to the ceiling, and almost nothing left on them.
    r.plan(72, y, 34, """
        x x . e r e e r e . e e . . .
        x . . . . . . . . . . . . . .
        . . . . . . . . . . . . . . a
        . . . . . . . . . . . . . . .
        . . . n m m n . m n m . . . b
        . . . e r e e . r e e . . . .
        . . . . . . . . . . . . . . c
        . . . . . . . . . . . . . . .
        l . . . . . . . . . . . . . .
        . . s . . p p . . . d d . . w
        . . s . . . . . . . . . . . .
        . . . . . . . . . . . . . . o
        . . . . . . . . . . . . . . .
        . . s . . . . . . . . . . . v
        . . . . . . . . . . . . . . .
        . . . m n m m . m m n . . . .
        . . . e e r e . e r e . . . Q
        . . . . . . . . . . . . . . .
        x . . . . . . . . . . . . . .
        x x . j j . . C . . A . q q q
    """, {"x": "crate_stack south", "e": EMPTY.format("south") + " x3", "r": RACK.format("south") + " x3", "m": EMPTY.format("north") + " x3", "n": RACK.format("north") + " x3",
          "a": "weapon_rack west display=rifle", "b": "weapon_rack west display=empty", "c": "weapon_rack west display=smg", "l": "floodlight east state=on", "s": "sandbag west layers=2 damaged=false",
          "p": "supply_pallet west", "d": "oil_drum west", "w": "gun_workbench west", "o": "ordnance_rack west", "v": "armor_stand_military west", "Q": "equipment_crate west", "j": "supply_pallet north",
          "C": "case north", "A": "ammo_crate north", "q": "crate_stack north x2"})
    r.put("pallet_jack west", 81, y, 46)
    r.put("body_bag south", 74, y, 45)
    for what, x, z in (("scattered_papers west", 78, 41), ("scattered_papers north", 83, 41), ("ballistic_shield_wall west", 74, 42)):
        r.put(what, x, y, z)
    for x, z in ((75, 44), (75, 45), (76, 46), (73, 46)):
        r.set("blood_decal", x, y, z, None)
    for x in (77, 82):
        r.stencil("ahead", x, y, 45, "east")
    r.lamps(-5, [(x, z) for x in (74, 79, 84) for z in (36, 42, 47, 52)], broken=[(79, 42), (84, 52)], off=[(74, 36), (79, 52)], name="high_bay_lamp")


def yard(r: Rooms) -> None:
    # A truck between the headquarters and the store, still being loaded when it was left.
    r.put("army_truck south", 36, 1, 74)
    for what, x, z in (("supply_pallet north", 35, 66), ("crate_stack north", 34, 66), ("oil_drum west", 37, 66), ("fuel_jerrycan west", 37, 67)):
        r.put(what, x, 1, z)
